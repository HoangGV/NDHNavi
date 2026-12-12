package com.example.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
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
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlin.math.tan

private object OsmTileCache {
    private val cache = object : LruCache<String, ImageBitmap>(64) {}
    private val inFlight = mutableSetOf<String>()

    fun get(key: String): ImageBitmap? = synchronized(cache) { cache.get(key) }

    suspend fun fetchTile(z: Int, x: Int, y: Int): ImageBitmap? {
        val key = "$z/$x/$y"
        get(key)?.let { return it }
        synchronized(inFlight) {
            if (!inFlight.add(key)) return null
        }
        return try {
            withContext(Dispatchers.IO) {
                val url = URL("https://tile.openstreetmap.org/$z/$x/$y.png")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 6_000
                    readTimeout = 8_000
                    setRequestProperty("User-Agent", "NDH-Navi-Android/1.0 (OpenStreetMap Navigation)")
                }
                try {
                    if (conn.responseCode in 200..299) {
                        val bmp = BitmapFactory.decodeStream(conn.inputStream)?.asImageBitmap()
                        if (bmp != null) {
                            synchronized(cache) { cache.put(key, bmp) }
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

private fun lonToWorldX(lon: Double, zoom: Int): Double {
    val n = 2.0.pow(zoom)
    return ((lon + 180.0) / 360.0) * n * TILE_SIZE_PX
}

private fun latToWorldY(lat: Double, zoom: Int): Double {
    val clamped = lat.coerceIn(-85.0511, 85.0511)
    val rad = Math.toRadians(clamped)
    val n = 2.0.pow(zoom)
    return (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0 * n * TILE_SIZE_PX
}

private fun worldXToLon(worldX: Double, zoom: Int): Double {
    val n = 2.0.pow(zoom)
    return (worldX / (n * TILE_SIZE_PX)) * 360.0 - 180.0
}

private fun worldYToLat(worldY: Double, zoom: Int): Double {
    val n = 2.0.pow(zoom)
    val yNorm = PI * (1.0 - 2.0 * worldY / (n * TILE_SIZE_PX))
    return Math.toDegrees(atan(sinh(yNorm)))
}

/**
 * Interactive 100% free OpenStreetMap tile viewer with route polyline overlay,
 * destination verification pin, live vehicle marker, drag pan, zoom, and tap-to-pick.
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
    var zoom by remember { mutableIntStateOf(15) }
    var camLat by remember { mutableDoubleStateOf(centerPoint.lat) }
    var camLon by remember { mutableDoubleStateOf(centerPoint.lon) }
    var tileTick by remember { mutableIntStateOf(0) }
    var canvasWidthPx by remember { mutableStateOf(600f) }
    var canvasHeightPx by remember { mutableStateOf(400f) }

    // Automatically re-center when destination changes or vehicle moves during navigation
    LaunchedEffect(destinationPoint, route) {
        when {
            route != null && !isNavigating -> {
                camLat = (route.origin.lat + route.destination.lat) / 2.0
                camLon = (route.origin.lon + route.destination.lon) / 2.0
                zoom = when {
                    route.totalDistanceMeters > 20_000 -> 11
                    route.totalDistanceMeters > 8_000 -> 13
                    route.totalDistanceMeters > 2_500 -> 14
                    else -> 15
                }
            }
            destinationPoint != null -> {
                camLat = destinationPoint.lat
                camLon = destinationPoint.lon
                zoom = 15
            }
        }
    }

    LaunchedEffect(vehiclePoint, isNavigating) {
        if (isNavigating && vehiclePoint != null) {
            camLat = vehiclePoint.lat
            camLon = vehiclePoint.lon
            if (zoom < 15) zoom = 16
        }
    }

    // Trigger asynchronous tile loading for visible tiles
    val centerWorldX = lonToWorldX(camLon, zoom)
    val centerWorldY = latToWorldY(camLat, zoom)
    val maxTileIdx = (1 shl zoom) - 1

    val minTileX = floor((centerWorldX - canvasWidthPx / 2.0) / TILE_SIZE_PX).toInt().coerceIn(0, maxTileIdx)
    val maxTileX = ceil((centerWorldX + canvasWidthPx / 2.0) / TILE_SIZE_PX).toInt().coerceIn(0, maxTileIdx)
    val minTileY = floor((centerWorldY - canvasHeightPx / 2.0) / TILE_SIZE_PX).toInt().coerceIn(0, maxTileIdx)
    val maxTileY = ceil((centerWorldY + canvasHeightPx / 2.0) / TILE_SIZE_PX).toInt().coerceIn(0, maxTileIdx)

    LaunchedEffect(zoom, minTileX, maxTileX, minTileY, maxTileY) {
        for (tx in minTileX..maxTileX) {
            for (ty in minTileY..maxTileY) {
                if (OsmTileCache.get("$zoom/$tx/$ty") == null) {
                    val bmp = OsmTileCache.fetchTile(zoom, tx, ty)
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
            .height(220.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
            .testTag("osm_interactive_map")
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(zoom) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val newWorldX = lonToWorldX(camLon, zoom) - dragAmount.x
                        val newWorldY = latToWorldY(camLat, zoom) - dragAmount.y
                        camLon = worldXToLon(newWorldX, zoom).coerceIn(-180.0, 180.0)
                        camLat = worldYToLat(newWorldY, zoom).coerceIn(-85.0, 85.0)
                    }
                }
                .pointerInput(zoom, camLat, camLon) {
                    detectTapGestures { offset ->
                        val wx = lonToWorldX(camLon, zoom) + (offset.x - size.width / 2f)
                        val wy = latToWorldY(camLat, zoom) + (offset.y - size.height / 2f)
                        val tappedPoint = GeoPoint(
                            lat = worldYToLat(wy, zoom),
                            lon = worldXToLon(wx, zoom)
                        )
                        onMapTap(tappedPoint)
                    }
                }
        ) {
            // Observe tileTick so Canvas redraws as tiles arrive
            val unusedTick = tileTick
            if (unusedTick < 0) return@Canvas

            canvasWidthPx = size.width
            canvasHeightPx = size.height

            val cx = lonToWorldX(camLon, zoom)
            val cy = latToWorldY(camLat, zoom)
            val halfW = size.width / 2f
            val halfH = size.height / 2f

            fun toScreen(pt: GeoPoint): Offset {
                val sx = (lonToWorldX(pt.lon, zoom) - cx + halfW).toFloat()
                val sy = (latToWorldY(pt.lat, zoom) - cy + halfH).toFloat()
                return Offset(sx, sy)
            }

            // 1. Draw loaded OSM tiles
            val startX = floor((cx - halfW) / TILE_SIZE_PX).toInt().coerceIn(0, maxTileIdx)
            val endX = ceil((cx + halfW) / TILE_SIZE_PX).toInt().coerceIn(0, maxTileIdx)
            val startY = floor((cy - halfH) / TILE_SIZE_PX).toInt().coerceIn(0, maxTileIdx)
            val endY = ceil((cy + halfH) / TILE_SIZE_PX).toInt().coerceIn(0, maxTileIdx)

            for (tx in startX..endX) {
                for (ty in startY..endY) {
                    val left = (tx * TILE_SIZE_PX - cx + halfW).roundToInt()
                    val top = (ty * TILE_SIZE_PX - cy + halfH).roundToInt()
                    val bmp = OsmTileCache.get("$zoom/$tx/$ty")
                    if (bmp != null) {
                        drawImage(
                            image = bmp,
                            dstOffset = IntOffset(left, top),
                            dstSize = IntSize(TILE_SIZE_PX.toInt() + 1, TILE_SIZE_PX.toInt() + 1)
                        )
                    } else {
                        // Subtle tile grid placeholder while fetching
                        drawRect(
                            color = Color(0xFFE7ECF4),
                            topLeft = Offset(left.toFloat(), top.toFloat()),
                            size = androidx.compose.ui.geometry.Size(TILE_SIZE_PX.toFloat(), TILE_SIZE_PX.toFloat())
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

            // 5. Draw live vehicle directional arrow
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

        // Compact map zoom & recenter controls (right side)
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MapOverlayControlButton(
                icon = Icons.Filled.Add,
                contentDescription = "Zoom in",
                onClick = { zoom = (zoom + 1).coerceAtMost(18) }
            )
            MapOverlayControlButton(
                icon = Icons.Filled.Remove,
                contentDescription = "Zoom out",
                onClick = { zoom = (zoom - 1).coerceAtLeast(5) }
            )
            MapOverlayControlButton(
                icon = Icons.Filled.MyLocation,
                contentDescription = "Recenter",
                onClick = {
                    val target = vehiclePoint ?: destinationPoint ?: originPoint ?: centerPoint
                    camLat = target.lat
                    camLon = target.lon
                }
            )
        }

        // Minimal OSM copyright credit (required by OSM Tile Usage Policy)
        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
            shape = RoundedCornerShape(4.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(6.dp)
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

@Composable
private fun MapOverlayControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        modifier = Modifier
            .size(36.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
