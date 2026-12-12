package com.example.osm

import com.example.model.GeoPoint
import com.example.model.ManeuverType
import com.example.model.OsmRoute
import com.example.model.OsmRouteStep
import com.example.model.PlaceSearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 100% free, zero-API-key, zero-hosting OpenStreetMap client:
 * - Geocoding: Photon (Komoot) with OSM Nominatim fallback
 * - Turn-by-turn routing: OSRM public driving server
 */
object OsmApiService {

    private const val USER_AGENT = "NDH-Navi-Android/1.0 (OpenStreetMap Navigation)"

    suspend fun searchPlaces(
        query: String,
        biasLocation: GeoPoint? = null
    ): List<PlaceSearchResult> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext emptyList()

        val photonResults = runCatching { searchWithPhoton(trimmed, biasLocation) }
            .getOrDefault(emptyList())
        if (photonResults.isNotEmpty()) {
            return@withContext photonResults
        }

        runCatching { searchWithNominatim(trimmed) }.getOrDefault(emptyList())
    }

    suspend fun reverseGeocode(point: GeoPoint): String? = withContext(Dispatchers.IO) {
        runCatching {
            val urlStr = String.format(
                Locale.US,
                "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=%.6f&lon=%.6f&zoom=17&accept-language=vi,en",
                point.lat,
                point.lon
            )
            val body = httpGet(urlStr) ?: return@runCatching null
            val obj = JSONObject(body)
            val name = obj.optString("name").trim()
            val display = obj.optString("display_name").trim()
            val parts = display.split(",").map { it.trim() }.filter { it.isNotBlank() }
            when {
                name.isNotBlank() && parts.size > 1 -> {
                    val rest = parts.filterNot { it.equals(name, ignoreCase = true) }.take(2)
                    if (rest.isNotEmpty()) "$name, ${rest.joinToString(", ")}" else name
                }
                name.isNotBlank() -> name
                parts.isNotEmpty() -> parts.take(3).joinToString(", ")
                else -> null
            }
        }.getOrNull()
    }

    suspend fun fetchRoute(
        origin: GeoPoint,
        destination: GeoPoint,
        destinationName: String
    ): OsmRoute? = withContext(Dispatchers.IO) {
        runCatching {
            val urlStr = String.format(
                Locale.US,
                "https://router.project-osrm.org/route/v1/driving/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson&steps=true",
                origin.lon,
                origin.lat,
                destination.lon,
                destination.lat
            )
            val body = httpGet(urlStr) ?: return@runCatching null
            val root = JSONObject(body)
            if (root.optString("code") != "Ok") return@runCatching null

            val routes = root.optJSONArray("routes") ?: return@runCatching null
            if (routes.length() == 0) return@runCatching null
            val routeObj = routes.getJSONObject(0)

            val totalDistance = routeObj.optDouble("distance", 0.0).roundToInt()
            val totalDuration = routeObj.optDouble("duration", 0.0).roundToInt()

            val geometryObj = routeObj.optJSONObject("geometry") ?: return@runCatching null
            val coords = geometryObj.optJSONArray("coordinates") ?: return@runCatching null
            val polyline = ArrayList<GeoPoint>(coords.length())
            for (i in 0 until coords.length()) {
                val pair = coords.getJSONArray(i)
                val lon = pair.getDouble(0)
                val lat = pair.getDouble(1)
                polyline.add(GeoPoint(lat = lat, lon = lon))
            }
            if (polyline.size < 2) return@runCatching null

            val steps = mutableListOf<OsmRouteStep>()
            val rawSideRoads = mutableListOf<com.example.model.OsmIntersectionBranch>()
            val roundaboutAnchors = mutableListOf<GeoPoint>()
            val legs = routeObj.optJSONArray("legs")
            if (legs != null && legs.length() > 0) {
                for (l in 0 until legs.length()) {
                    val legSteps = legs.getJSONObject(l).optJSONArray("steps") ?: continue
                    for (s in 0 until legSteps.length()) {
                        val stepObj = legSteps.getJSONObject(s)
                        val maneuverObj = stepObj.optJSONObject("maneuver") ?: continue
                        val mType = maneuverObj.optString("type", "")
                        val modifier = maneuverObj.optString("modifier", "")
                        val exitNum = if (maneuverObj.has("exit")) maneuverObj.optInt("exit") else null
                        val locArr = maneuverObj.optJSONArray("location")
                        val stepLoc = if (locArr != null && locArr.length() >= 2) {
                            GeoPoint(lat = locArr.getDouble(1), lon = locArr.getDouble(0))
                        } else {
                            polyline.first()
                        }

                        val street = stepObj.optString("name", "").trim()
                            .ifBlank { stepObj.optString("ref", "").trim() }
                        val distM = stepObj.optDouble("distance", 0.0).roundToInt()
                        val durS = stepObj.optDouble("duration", 0.0).roundToInt()
                        val maneuver = mapOsrmManeuver(mType, modifier)
                        val nearestIdx = OsmMiniMapProjector.findNearestPolylineIndex(polyline, stepLoc)
                        val isRoundaboutStep = maneuver == ManeuverType.ROUNDABOUT ||
                            mType.lowercase(Locale.ROOT).contains("roundabout") ||
                            mType.lowercase(Locale.ROOT).contains("rotary")

                        if (isRoundaboutStep) {
                            roundaboutAnchors.add(stepLoc)
                        }

                        // Parse every intersection's unchosen ENTERABLE road branches (entry == true)
                        // Skipping entry == false eliminates incoming halves of divided 2-way roads both at roundabouts and boulevards!
                        val intersections = stepObj.optJSONArray("intersections")
                        if (intersections != null) {
                            for (k in 0 until intersections.length()) {
                                val interObj = intersections.optJSONObject(k) ?: continue
                                val interLocArr = interObj.optJSONArray("location") ?: continue
                                val bearingsArr = interObj.optJSONArray("bearings") ?: continue
                                val entryArr = interObj.optJSONArray("entry")
                                if (interLocArr.length() < 2 || bearingsArr.length() < 2) continue
                                val junction = GeoPoint(
                                    lat = interLocArr.getDouble(1),
                                    lon = interLocArr.getDouble(0)
                                )
                                if (isRoundaboutStep) {
                                    roundaboutAnchors.add(junction)
                                }
                                val inIdx = interObj.optInt("in", -1)
                                val outIdx = interObj.optInt("out", -1)
                                val isExitRoundaboutNode = mType.lowercase(Locale.ROOT).startsWith("exit") && k == 0
                                for (b in 0 until bearingsArr.length()) {
                                    if (b == inIdx || b == outIdx) continue
                                    // Skip non-enterable one-way incoming carriageways (eliminates duplicate 2-way pairs!)
                                    if (entryArr != null && b < entryArr.length() && !entryArr.optBoolean(b, true)) {
                                        continue
                                    }
                                    // At roundabout exit node, the unchosen branch is the continuing roundabout ring which curves back across the circle
                                    if (isExitRoundaboutNode) continue
                                    val bearingDeg = bearingsArr.optDouble(b, Double.NaN)
                                    if (!bearingDeg.isNaN()) {
                                        val branchEnd = OsmMiniMapProjector.destinationPoint(
                                            origin = junction,
                                            bearingDeg = bearingDeg,
                                            distanceMeters = 70.0
                                        )
                                        rawSideRoads.add(
                                            com.example.model.OsmIntersectionBranch(
                                                origin = junction,
                                                endPoint = branchEnd
                                            )
                                        )
                                    }
                                }
                            }
                        }

                        val instruction = buildStepInstruction(maneuver, street, exitNum, destinationName)
                        steps.add(
                            OsmRouteStep(
                                maneuver = maneuver,
                                roundaboutExit = exitNum,
                                instruction = instruction,
                                streetName = street.ifBlank {
                                    if (maneuver == ManeuverType.ARRIVE) destinationName else maneuver.labelVi
                                },
                                distanceMeters = distM,
                                durationSeconds = durS,
                                location = stepLoc,
                                polylineIndex = nearestIdx
                            )
                        )
                    }
                }
            }

            val consolidatedSideRoads = OsmMiniMapProjector.consolidateSideRoads(
                rawBranches = rawSideRoads,
                routePolyline = polyline,
                roundaboutAnchors = roundaboutAnchors
            )

            OsmRoute(
                origin = origin,
                destination = destination,
                destinationName = destinationName,
                polyline = polyline,
                steps = steps,
                totalDistanceMeters = totalDistance,
                totalDurationSeconds = totalDuration,
                sideRoads = consolidatedSideRoads
            )
        }.getOrNull()
    }

    private fun searchWithPhoton(query: String, bias: GeoPoint?): List<PlaceSearchResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val biasParams = bias?.let {
            String.format(Locale.US, "&lat=%.5f&lon=%.5f", it.lat, it.lon)
        }.orEmpty()
        val urlStr = "https://photon.komoot.io/api/?q=$encoded&limit=6$biasParams"
        val body = httpGet(urlStr) ?: return emptyList()
        val root = JSONObject(body)
        val features = root.optJSONArray("features") ?: return emptyList()

        val results = mutableListOf<PlaceSearchResult>()
        for (i in 0 until features.length()) {
            val feat = features.getJSONObject(i)
            val geom = feat.optJSONObject("geometry") ?: continue
            val coords = geom.optJSONArray("coordinates") ?: continue
            if (coords.length() < 2) continue
            val lon = coords.getDouble(0)
            val lat = coords.getDouble(1)

            val props = feat.optJSONObject("properties") ?: JSONObject()
            val name = props.optString("name").trim()
            val street = props.optString("street").trim()
            val district = props.optString("district").trim()
            val city = props.optString("city").trim()
            val state = props.optString("state").trim()
            val country = props.optString("country").trim()

            val shortName = name.ifBlank { street }.ifBlank { city }.ifBlank { query }
            val subParts = listOf(street, district, city, state, country)
                .filter { it.isNotBlank() && !it.equals(shortName, ignoreCase = true) }
                .distinct()
            val subtitle = subParts.joinToString(", ")
            val fullDisplay = if (subtitle.isNotBlank()) "$shortName, $subtitle" else shortName

            results.add(
                PlaceSearchResult(
                    displayName = fullDisplay,
                    shortName = shortName,
                    subtitle = subtitle,
                    point = GeoPoint(lat = lat, lon = lon)
                )
            )
        }
        return results
    }

    private fun searchWithNominatim(query: String): List<PlaceSearchResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val urlStr = "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=6&accept-language=vi,en&q=$encoded"
        val body = httpGet(urlStr) ?: return emptyList()
        val arr = JSONArray(body)
        val results = mutableListOf<PlaceSearchResult>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val lat = obj.optString("lat").toDoubleOrNull() ?: continue
            val lon = obj.optString("lon").toDoubleOrNull() ?: continue
            val display = obj.optString("display_name").trim()
            val name = obj.optString("name").trim()
            val parts = display.split(",").map { it.trim() }.filter { it.isNotBlank() }
            val shortName = name.ifBlank { parts.firstOrNull().orEmpty() }.ifBlank { query }
            val subtitle = parts.drop(1).take(3).joinToString(", ")
            results.add(
                PlaceSearchResult(
                    displayName = display.ifBlank { shortName },
                    shortName = shortName,
                    subtitle = subtitle,
                    point = GeoPoint(lat = lat, lon = lon)
                )
            )
        }
        return results
    }

    private fun mapOsrmManeuver(type: String, modifier: String): ManeuverType {
        val t = type.lowercase(Locale.ROOT)
        val m = modifier.lowercase(Locale.ROOT)
        return when (t) {
            "arrive" -> ManeuverType.ARRIVE
            "roundabout", "rotary", "exit roundabout", "exit rotary" -> ManeuverType.ROUNDABOUT
            "merge" -> ManeuverType.MERGE
            "depart" -> ManeuverType.STRAIGHT
            "fork", "off ramp", "on ramp" -> when {
                m.contains("left") -> ManeuverType.KEEP_LEFT
                m.contains("right") -> ManeuverType.KEEP_RIGHT
                else -> ManeuverType.STRAIGHT
            }
            else -> when (m) {
                "left" -> ManeuverType.TURN_LEFT
                "right" -> ManeuverType.TURN_RIGHT
                "slight left" -> ManeuverType.SLIGHT_LEFT
                "slight right" -> ManeuverType.SLIGHT_RIGHT
                "sharp left" -> ManeuverType.SHARP_LEFT
                "sharp right" -> ManeuverType.SHARP_RIGHT
                "uturn" -> ManeuverType.UTURN_LEFT
                else -> ManeuverType.STRAIGHT
            }
        }
    }

    private fun buildStepInstruction(
        maneuver: ManeuverType,
        street: String,
        exitNum: Int?,
        destinationName: String
    ): String {
        return when {
            maneuver == ManeuverType.ARRIVE -> "Đến $destinationName"
            maneuver == ManeuverType.ROUNDABOUT && exitNum != null ->
                if (street.isNotBlank()) "Vòng xuyến, lối ra $exitNum vào $street"
                else "Vòng xuyến, ra lối ra thứ $exitNum"
            street.isNotBlank() -> "${maneuver.labelVi} vào $street"
            else -> maneuver.labelVi
        }
    }

    private fun httpGet(urlStr: String): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (conn.responseCode in 200..299) {
                BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            } else {
                null
            }
        } finally {
            conn.disconnect()
        }
    }
}
