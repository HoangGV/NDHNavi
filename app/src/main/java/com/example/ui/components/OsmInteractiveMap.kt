package com.example.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.GeoPoint
import com.example.model.OsmRoute
import com.example.ui.theme.RoyalCobalt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlin.math.tan

private object OsmTileCache {
    private val cache = object : LruCache<String, ImageBitmap>(96) {}
    private val inFlight = mutableSetOf<String>()

    fun get(key: String): ImageBitmap? = synchronized(cache) { cache.get(key) }

    suspend fun fetchTile(context: Context, z: Int, x: Int, y: Int): ImageBitmap? {
        val key = "$z/$x/$y"
        get(key)?.let { return it }
        synchronized(inFlight) {
            if (!inFlight.add(key)) return null
        }
        return try {
            withContext(Dispatchers.IO) {
                val diskFile = File(File(context.filesDir, "osm_tile_cache"), "$z/$x/$y.png")
                // 1. Load from persistent offline disk cache first (works 100% without internet!)
                if (diskFile.exists() && diskFile.length() > 0L) {
                    val cachedBmp = BitmapFactory.decodeFile(diskFile.absolutePath)?.asImageBitmap()
                    if (cachedBmp != null) {
                        synchronized(cache) { cache.put(key, cachedBmp) }
                        return@withContext cachedBmp
                    }
                }

                // 2. Fetch from free OpenStreetMap tile server and save to disk cache
                val url = URL("https://tile.openstreetmap.org/$z/$x/$y.png")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 6_000
                    readTimeout = 8_000
                    setRequestProperty("User-Agent", "NDH-Navi-Android/1.0 (OpenStreetMap Navigation)")
                }
                try {
                    if (conn.responseCode in 200..299) {
                        val bytes = conn.inputStream.use { it.readBytes() }
                        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                        if (bmp != null) {
                            synchronized(cache) { cache.put(key, bmp) }
                            runCatching {
                                diskFile.parentFile?.mkdirs()
                                diskFile.writeBytes(bytes)
                            }
                        }
                        bmp
                    } else {
                        null
                    }
                } finally {
                    conn.disconnect()
                }
            }
        } catch (_: Throwable) {
            null
        } finally {
            synchronized(inFlight) { inFlight.remove(key) }
        }
    }
}

private const val TILE_SIZE_PX = 256.0

private fun lonToWorldX(lon: Double, zoom: Double): Double {
    val n = 2.0.pow(zoom)
    return ((lon + 180.0) / 360.0) * n * TILE_SIZE_PX
}

private fun latToWorldY(lat: Double, zoom: Double): Double {
    val clamped = lat.coerceIn(-85.0511, 85.0511)
    val rad = Math.toRadians(clamped)
    val n = 2.0.pow(zoom)
    return (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0 * n * TILE_SIZE_PX
}

private fun worldXToLon(worldX: Double, zoom: Double): Double {
    val n = 2.0.pow(zoom)
    return (worldX / (n * TILE_SIZE_PX)) * 360.0 - 180.0
}

private fun worldYToLat(worldY: Double, zoom: Double): Double {
    val n = 2.0.pow(zoom)
    val yNorm = PI * (1.0 - 2.0 * worldY / (n * TILE_SIZE_PX))
    return Math.toDegrees(atan(sinh(yNorm)))
}

/**
 * 1:1 Square interactive OpenStreetMap viewer with:
 * - Two-finger pinch-to-zoom anchored directly on finger centroid (no +/- buttons!)
 * - Single-finger smooth pan & single-tap destination picker
 * - Persistent offline disk tile cache
 * - Live route polyline, origin/destination pins, and rotating vehicle arrow
 */
@Composable
fun OsmInteractiveMap(
    centerPoint: GeoPoint,
    originPoint: GeoPoint?,
    destinationPoint: GeoPoint?,
    route: OsmRoute?,
    vehiclePoint: GeoPoint?,
    vehicleHeadingDeg: Float,
    isNavigating: Boolean,
    onMapTap: (GeoPoint) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var zoomFloat by remember { mutableDoubleStateOf(15.0) }
    var camLat by remember { mutableDoubleStateOf(centerPoint.lat) }
    var camLon by remember { mutableDoubleStateOf(centerPoint.lon) }
    var tileTick by remember { mutableIntStateOf(0) }
    var canvasWidthPx by remember { mutableFloatStateOf(720f) }
    var canvasHeightPx by remember { mutableFloatStateOf(720f) }

    LaunchedEffect(destinationPoint, route) {
        when {
            route != null && !isNavigating -> {
                camLat = (route.origin.lat + route.destination.lat) / 2.0
                camLon = (route.origin.lon + route.destination.lon) / 2.0
                zoomFloat = when {
                    route.totalDistanceMeters > 20_000 -> 11.2
                    route.totalDistanceMeters > 8_000 -> 13.0
                    route.totalDistanceMeters > 2_500 -> 14.2
                    else -> 15.2
                }
            }
            destinationPoint != null -> {
                camLat = destinationPoint.lat
                camLon = destinationPoint.lon
                zoomFloat = 15.4
            }
        }
    }

    LaunchedEffect(vehiclePoint, isNavigating) {
        if (isNavigating && vehiclePoint != null) {
            camLat = vehiclePoint.lat
            camLon = vehiclePoint.lon
            if (zoomFloat < 15.2) zoomFloat = 16.0
        }
    }

    val baseZoom = floor(zoomFloat).toInt().coerceIn(5, 18)
    val tileScale = 2.0.pow(zoomFloat - baseZoom)
    val scaledTilePx = TILE_SIZE_PX * tileScale
    val centerWorldX = lonToWorldX(camLon, zoomFloat)
    val centerWorldY = latToWorldY(camLat, zoomFloat)
    val maxTileIdx = (1 shl baseZoom) - 1

    val minTileX = floor((centerWorldX - canvasWidthPx / 2.0) / scaledTilePx).toInt().coerceIn(0, maxTileIdx)
    val maxTileX = ceil((centerWorldX + canvasWidthPx / 2.0) / scaledTilePx).toInt().coerceIn(0, maxTileIdx)
    val minTileY = floor((centerWorldY - canvasHeightPx / 2.0) / scaledTilePx).toInt().coerceIn(0, maxTileIdx)
    val maxTileY = ceil((centerWorldY + canvasHeightPx / 2.0) / scaledTilePx).toInt().coerceIn(0, maxTileIdx)

    LaunchedEffect(baseZoom, minTileX, maxTileX, minTileY, maxTileY) {
        for (tx in minTileX..maxTileX) {
            for (ty in minTileY..maxTileY) {
                if (OsmTileCache.get("$baseZoom/$tx/$ty") == null) {
                    val bmp = OsmTileCache.fetchTile(context, baseZoom, tx, ty)
                    if (bmp != null) {
                        tileTick++
                    }
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
            .testTag("osm_interactive_map")
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val downPos = firstDown.position
                        var movedPastSlop = false
                        var wasMultiTouch = false

                        do {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount == 0) break

                            if (pressedCount >= 2) {
                                wasMultiTouch = true
                                movedPastSlop = true
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)

                                if (centroid != Offset.Unspecified) {
                                    // Keep the exact geographic coordinate under the pinch centroid locked under fingers!
                                    val oldZoom = zoomFloat
                                    val newZoom = if (zoomChange > 0f) {
                                        (oldZoom + log2(zoomChange.toDouble())).coerceIn(5.0, 18.5)
                                    } else {
                                        oldZoom
                                    }

                                    val halfW = size.width / 2.0
                                    val halfH = size.height / 2.0
                                    val focusWorldX = lonToWorldX(camLon, oldZoom) + (centroid.x - halfW)
                                    val focusWorldY = latToWorldY(camLat, oldZoom) + (centroid.y - halfH)
                                    val focusLon = worldXToLon(focusWorldX, oldZoom)
                                    val focusLat = worldYToLat(focusWorldY, oldZoom)

                                    zoomFloat = newZoom
                                    val newCenterWorldX = lonToWorldX(focusLon, newZoom) - (centroid.x - halfW) - panChange.x
                                    val newCenterWorldY = latToWorldY(focusLat, newZoom) - (centroid.y - halfH) - panChange.y
                                    camLon = worldXToLon(newCenterWorldX, newZoom).coerceIn(-180.0, 180.0)
                                    camLat = worldYToLat(newCenterWorldY, newZoom).coerceIn(-85.0, 85.0)
                                }
                                event.changes.forEach { it.consume() }
                            } else {
                                val panChange = event.calculatePan()
                                val currentPos = event.changes.first().position
                                if (!movedPastSlop && (currentPos - downPos).getDistance() > touchSlop) {
                                    movedPastSlop = true
                                }
                                if (movedPastSlop) {
                                    val newWorldX = lonToWorldX(camLon, zoomFloat) - panChange.x
                                    val newWorldY = latToWorldY(camLat, zoomFloat) - panChange.y
                                    camLon = worldXToLon(newWorldX, zoomFloat).coerceIn(-180.0, 180.0)
                                    camLat = worldYToLat(newWorldY, zoomFloat).coerceIn(-85.0, 85.0)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })

                        // Clean single tap -> pick destination on map
                        if (!wasMultiTouch && !movedPastSlop) {
                            val wx = lonToWorldX(camLon, zoomFloat) + (downPos.x - size.width / 2.0)
                            val wy = latToWorldY(camLat, zoomFloat) + (downPos.y - size.height / 2.0)
                            onMapTap(
                                GeoPoint(
                                    lat = worldYToLat(wy, zoomFloat),
                                    lon = worldXToLon(wx, zoomFloat)
                                )
                            )
                        }
                    }
                }
        ) {
            val unusedTick = tileTick
            if (unusedTick < 0) return@Canvas

            canvasWidthPx = size.width
            canvasHeightPx = size.height

            val cx = lonToWorldX(camLon, zoomFloat)
            val cy = latToWorldY(camLat, zoomFloat)
            val halfW = size.width / 2f
            val halfH = size.height / 2f

            fun toScreen(pt: GeoPoint): Offset {
                val sx = (lonToWorldX(pt.lon, zoomFloat) - cx + halfW).toFloat()
                val sy = (latToWorldY(pt.lat, zoomFloat) - cy + halfH).toFloat()
                return Offset(sx, sy)
            }

            // 1. Draw loaded OSM tiles with smooth fractional pinch scale
            val drawTileInt = ceil(scaledTilePx).toInt() + 1
            val startX = floor((cx - halfW) / scaledTilePx).toInt().coerceIn(0, maxTileIdx)
            val endX = ceil((cx + halfW) / scaledTilePx).toInt().coerceIn(0, maxTileIdx)
            val startY = floor((cy - halfH) / scaledTilePx).toInt().coerceIn(0, maxTileIdx)
            val endY = ceil((cy + halfH) / scaledTilePx).toInt().coerceIn(0, maxTileIdx)

            for (tx in startX..endX) {
                for (ty in startY..endY) {
                    val left = (tx * scaledTilePx - cx + halfW).roundToInt()
                    val top = (ty * scaledTilePx - cy + halfH).roundToInt()
                    val bmp = OsmTileCache.get("$baseZoom/$tx/$ty")
                    if (bmp != null) {
                        drawImage(
                            image = bmp,
                            dstOffset = IntOffset(left, top),
                            dstSize = IntSize(drawTileInt, drawTileInt)
                        )
                    } else {
                        drawRect(
                            color = Color(0xFFE7ECF4),
                            topLeft = Offset(left.toFloat(), top.toFloat()),
                            size = Size(drawTileInt.toFloat(), drawTileInt.toFloat())
                        )
                    }
                }
            }

            // 2. Draw route polyline (white outline + cobalt #4168E1 core)
            if (route != null && route.polyline.size >= 2) {
                val path = Path()
                route.polyline.forEachIndexed { i, pt ->
                    val screenPt = toScreen(pt)
                    if (i == 0) path.moveTo(screenPt.x, screenPt.y)
                    else path.lineTo(screenPt.x, screenPt.y)
                }
                drawPath(
                    path = path,
                    color = Color.White,
                    style = Stroke(width = 11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                drawPath(
                    path = path,
                    color = RoyalCobalt,
                    style = Stroke(width = 7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            // 3. Draw origin dot
            if (originPoint != null) {
                val p = toScreen(originPoint)
                drawCircle(Color.White, radius = 12f, center = p)
                drawCircle(RoyalCobalt, radius = 8f, center = p)
            }

            // 4. Draw destination pin
            if (destinationPoint != null) {
                val p = toScreen(destinationPoint)
                drawCircle(Color.White, radius = 15f, center = p)
                drawCircle(Color(0xFFDC2626), radius = 10f, center = p)
                drawCircle(Color.White, radius = 4f, center = p)
            }

            // 5. Draw live vehicle directional chevron
            if (vehiclePoint != null && isNavigating) {
                val p = toScreen(vehiclePoint)
                drawCircle(RoyalCobalt.copy(alpha = 0.22f), radius = 24f, center = p)
                rotate(degrees = vehicleHeadingDeg, pivot = p) {
                    val chevron = Path().apply {
                        moveTo(p.x, p.y - 16f)
                        lineTo(p.x + 12f, p.y + 12f)
                        lineTo(p.x, p.y + 6f)
                        lineTo(p.x - 12f, p.y + 12f)
                        close()
                    }
                    drawPath(chevron, color = Color.White, style = Stroke(width = 4f, join = StrokeJoin.Round))
                    drawPath(chevron, color = RoyalCobalt)
                }
            }
        }

        // Single compact recenter button (bottom-right) — no +/- buttons occupying map space!
        Surface(
            onClick = {
                val target = vehiclePoint ?: destinationPoint ?: originPoint ?: centerPoint
                camLat = target.lat
                camLon = target.lon
            },
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(10.dp)
                .size(44.dp)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                .testTag("osm_map_recenter_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.MyLocation,
                    contentDescription = "Recenter",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Minimal OSM copyright credit (required by OSM Tile Usage Policy)
        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
            shape = RoundedCornerShape(4.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp)
        ) {
            Text(
                text = "© OpenStreetMap",
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
            )
        }
    }
}
