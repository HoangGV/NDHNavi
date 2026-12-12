package com.example.osm

import android.content.Context
import com.example.model.GeoPoint
import com.example.model.ManeuverType
import com.example.model.OsmIntersectionBranch
import com.example.model.OsmRoute
import com.example.model.OsmRouteStep
import com.example.model.SavedOfflineRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.tan

/**
 * Feather-light local persistence for:
 * 1. Active navigation trip (auto-resumes after app kill even without internet)
 * 2. User pre-downloaded offline trips + corridor OSM map tiles (~200-600 KB per trip)
 */
class OfflineRouteStore(private val context: Context) {

    private val routesDir: File by lazy {
        File(context.filesDir, "offline_routes").apply { mkdirs() }
    }
    private val activeRouteFile: File by lazy {
        File(context.filesDir, "active_route.json")
    }
    val tileCacheDir: File by lazy {
        File(context.filesDir, "osm_tile_cache").apply { mkdirs() }
    }

    // --- Active Trip Auto-Resume ---

    fun saveActiveRoute(route: OsmRoute) {
        runCatching {
            val json = serializeRoute(route).toString()
            activeRouteFile.writeText(json, Charsets.UTF_8)
        }
    }

    fun loadActiveRoute(): OsmRoute? {
        return runCatching {
            if (!activeRouteFile.exists()) return null
            val raw = activeRouteFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) return null
            deserializeRoute(JSONObject(raw))
        }.getOrNull()
    }

    fun clearActiveRoute() {
        runCatching {
            if (activeRouteFile.exists()) activeRouteFile.delete()
        }
    }

    // --- Pre-Downloaded Offline Trips ---

    fun listSavedRoutes(): List<SavedOfflineRoute> {
        val files = routesDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?: return emptyList()
        return files.mapNotNull { file ->
            runCatching {
                val obj = JSONObject(file.readText(Charsets.UTF_8))
                val route = deserializeRoute(obj.getJSONObject("route")) ?: return@mapNotNull null
                SavedOfflineRoute(
                    id = obj.optString("id", file.nameWithoutExtension),
                    title = obj.optString("title", route.destinationName),
                    route = route,
                    tileCount = obj.optInt("tileCount", 0),
                    sizeBytes = obj.optLong("sizeBytes", file.length()),
                    savedAtMillis = obj.optLong("savedAtMillis", file.lastModified())
                )
            }.getOrNull()
        }.sortedByDescending { it.savedAtMillis }
    }

    suspend fun downloadAndSaveOfflineRoute(
        route: OsmRoute,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): SavedOfflineRoute = withContext(Dispatchers.IO) {
        val id = "route_${System.currentTimeMillis()}"
        val tileKeys = computeCorridorTiles(route.polyline, zooms = listOf(14, 15, 16), maxTiles = 42)
        var downloadedBytes = 0L
        var downloadedCount = 0

        tileKeys.forEachIndexed { idx, (z, x, y) ->
            val file = tileFile(z, x, y)
            if (file.exists() && file.length() > 0L) {
                downloadedBytes += file.length()
                downloadedCount++
            } else {
                val bytes = fetchTileBytes(z, x, y)
                if (bytes != null) {
                    file.parentFile?.mkdirs()
                    file.writeBytes(bytes)
                    downloadedBytes += bytes.size
                    downloadedCount++
                }
            }
            onProgress(idx + 1, tileKeys.size)
        }

        val routeJsonObj = serializeRoute(route)
        val routeBytes = routeJsonObj.toString().toByteArray(Charsets.UTF_8).size.toLong()
        val totalBytes = routeBytes + downloadedBytes
        val now = System.currentTimeMillis()

        val wrapper = JSONObject().apply {
            put("id", id)
            put("title", route.destinationName)
            put("tileCount", downloadedCount)
            put("sizeBytes", totalBytes)
            put("savedAtMillis", now)
            put("route", routeJsonObj)
        }
        File(routesDir, "$id.json").writeText(wrapper.toString(), Charsets.UTF_8)

        SavedOfflineRoute(
            id = id,
            title = route.destinationName,
            route = route,
            tileCount = downloadedCount,
            sizeBytes = totalBytes,
            savedAtMillis = now
        )
    }

    fun deleteSavedRoute(id: String) {
        runCatching {
            val file = File(routesDir, "$id.json")
            if (file.exists()) file.delete()
        }
    }

    fun clearTileCache() {
        runCatching {
            tileCacheDir.deleteRecursively()
            tileCacheDir.mkdirs()
        }
    }

    fun totalOfflineStorageBytes(): Long {
        val routesBytes = routesDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val tilesBytes = tileCacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        return routesBytes + tilesBytes
    }

    fun tileFile(z: Int, x: Int, y: Int): File {
        return File(tileCacheDir, "$z/$x/$y.png")
    }

    private fun fetchTileBytes(z: Int, x: Int, y: Int): ByteArray? {
        return runCatching {
            val conn = (URL("https://tile.openstreetmap.org/$z/$x/$y.png").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", "NDH-Navi-Android/1.0 (OpenStreetMap Navigation)")
            }
            try {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.use { it.readBytes() }
                } else {
                    null
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun computeCorridorTiles(
        polyline: List<GeoPoint>,
        zooms: List<Int>,
        maxTiles: Int
    ): List<Triple<Int, Int, Int>> {
        if (polyline.isEmpty()) return emptyList()
        val sampleStep = (polyline.size / 18).coerceAtLeast(1)
        val sampled = buildList {
            for (i in polyline.indices step sampleStep) add(polyline[i])
            if (lastOrNull() != polyline.last()) add(polyline.last())
        }

        val tiles = LinkedHashSet<Triple<Int, Int, Int>>()
        for (z in zooms) {
            val n = 2.0.pow(z)
            val maxIdx = (1 shl z) - 1
            for (pt in sampled) {
                val tx = floor(((pt.lon + 180.0) / 360.0) * n).toInt().coerceIn(0, maxIdx)
                val latRad = Math.toRadians(pt.lat.coerceIn(-85.0511, 85.0511))
                val ty = floor((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n)
                    .toInt()
                    .coerceIn(0, maxIdx)
                tiles.add(Triple(z, tx, ty))
                if (tiles.size >= maxTiles) return tiles.toList()
            }
        }
        return tiles.toList()
    }

    companion object {
        fun serializeRoute(route: OsmRoute): JSONObject {
            return JSONObject().apply {
                put("originLat", route.origin.lat)
                put("originLon", route.origin.lon)
                put("destLat", route.destination.lat)
                put("destLon", route.destination.lon)
                put("destName", route.destinationName)
                put("totalDist", route.totalDistanceMeters)
                put("totalDur", route.totalDurationSeconds)

                put("polyline", JSONArray().apply {
                    route.polyline.forEach { pt ->
                        put(JSONArray().apply {
                            put(pt.lat)
                            put(pt.lon)
                        })
                    }
                })

                put("steps", JSONArray().apply {
                    route.steps.forEach { s ->
                        put(JSONObject().apply {
                            put("m", s.maneuver.name)
                            if (s.roundaboutExit != null) put("rb", s.roundaboutExit)
                            put("ins", s.instruction)
                            put("st", s.streetName)
                            put("d", s.distanceMeters)
                            put("t", s.durationSeconds)
                            put("lat", s.location.lat)
                            put("lon", s.location.lon)
                            put("idx", s.polylineIndex)
                        })
                    }
                })

                put("sideRoads", JSONArray().apply {
                    route.sideRoads.forEach { b ->
                        put(JSONArray().apply {
                            put(b.origin.lat)
                            put(b.origin.lon)
                            put(b.endPoint.lat)
                            put(b.endPoint.lon)
                        })
                    }
                })
            }
        }

        fun deserializeRoute(obj: JSONObject): OsmRoute? {
            return runCatching {
                val polyArr = obj.getJSONArray("polyline")
                val polyline = ArrayList<GeoPoint>(polyArr.length())
                for (i in 0 until polyArr.length()) {
                    val p = polyArr.getJSONArray(i)
                    polyline.add(GeoPoint(p.getDouble(0), p.getDouble(1)))
                }
                if (polyline.size < 2) return null

                val stepsArr = obj.optJSONArray("steps") ?: JSONArray()
                val steps = ArrayList<OsmRouteStep>(stepsArr.length())
                for (i in 0 until stepsArr.length()) {
                    val s = stepsArr.getJSONObject(i)
                    val mType = runCatching { ManeuverType.valueOf(s.optString("m", "STRAIGHT")) }
                        .getOrDefault(ManeuverType.STRAIGHT)
                    steps.add(
                        OsmRouteStep(
                            maneuver = mType,
                            roundaboutExit = if (s.has("rb")) s.optInt("rb") else null,
                            instruction = s.optString("ins", ""),
                            streetName = s.optString("st", ""),
                            distanceMeters = s.optInt("d", 0),
                            durationSeconds = s.optInt("t", 0),
                            location = GeoPoint(s.getDouble("lat"), s.getDouble("lon")),
                            polylineIndex = s.optInt("idx", 0)
                        )
                    )
                }

                val sideArr = obj.optJSONArray("sideRoads") ?: JSONArray()
                val sideRoads = ArrayList<OsmIntersectionBranch>(sideArr.length())
                for (i in 0 until sideArr.length()) {
                    val b = sideArr.getJSONArray(i)
                    if (b.length() >= 4) {
                        sideRoads.add(
                            OsmIntersectionBranch(
                                origin = GeoPoint(b.getDouble(0), b.getDouble(1)),
                                endPoint = GeoPoint(b.getDouble(2), b.getDouble(3))
                            )
                        )
                    }
                }

                OsmRoute(
                    origin = GeoPoint(obj.getDouble("originLat"), obj.getDouble("originLon")),
                    destination = GeoPoint(obj.getDouble("destLat"), obj.getDouble("destLon")),
                    destinationName = obj.optString("destName", ""),
                    polyline = polyline,
                    steps = steps,
                    totalDistanceMeters = obj.optInt("totalDist", 0),
                    totalDurationSeconds = obj.optInt("totalDur", 0),
                    sideRoads = sideRoads
                )
            }.getOrNull()
        }

        fun formatStorageSize(bytes: Long): String {
            return when {
                bytes >= 1_048_576L -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1_048_576.0)
                bytes >= 1024L -> "${(bytes / 1024L).coerceAtLeast(1)} KB"
                else -> "$bytes B"
            }
        }
    }
}
