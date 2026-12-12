package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.MarqueeAnimationMode
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AppLanguage
import com.example.model.ManeuverType
import com.example.model.MiniMapPoint
import com.example.model.MiniMapSegment
import com.example.model.NavigationState
import com.example.parser.GoogleMapsNotificationParser
import com.example.ui.theme.SystemMonoFont
import com.example.ui.theme.SystemUiFont
import com.example.ui.theme.TftAmberAccent
import com.example.ui.theme.TftBezelBorder
import com.example.ui.theme.TftBgObsidian
import com.example.ui.theme.TftCyanAccent
import com.example.ui.theme.TftDividerSlate
import com.example.ui.theme.TftEmeraldAccent
import com.example.ui.theme.TftHeaderCobalt
import com.example.ui.theme.TftMutedLabel
import com.example.ui.theme.TftPanelNavy
import com.example.ui.theme.TftWhite

private val TftSideRoadStroke = Color(0xFF64748B)
private val TftSideRoadCasing = Color(0xFF1E293B)
private val TftOffRouteBanner = Color(0xFFB45309)

/**
 * Pure TFT 1.8" ST7735S display simulator — displays ONLY the screen content itself
 * with zero extraneous branding, headers, or hardware spec labels around it.
 *
 * - Portrait 128x160 (aspectRatio 0.8f) when OSM Mini-Map mode is active (default)
 * - Landscape 160x128 (aspectRatio 1.25f) when Google Maps Notification mode is active
 */
@Composable
fun TftDisplayPreviewCard(
    navigationState: NavigationState,
    currentClock: String,
    language: AppLanguage,
    stripDiacritics: Boolean,
    isPortraitOsmMode: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag("tft_display_preview_card"),
        contentAlignment = Alignment.Center
    ) {
        if (isPortraitOsmMode) {
            // Vertical 128x160 ST7735S Portrait (Default OSM Mini-Map Mode)
            BoxWithConstraints(
                modifier = Modifier
                    .widthIn(max = 260.dp)
                    .fillMaxWidth(0.76f)
                    .aspectRatio(128f / 160f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(TftBgObsidian)
                    .border(2.dp, TftBezelBorder, RoundedCornerShape(10.dp))
                    .testTag("tft_screen_portrait")
            ) {
                PortraitOsmMiniMapTftContent(
                    navigationState = navigationState,
                    currentClock = currentClock,
                    language = language,
                    stripDiacritics = stripDiacritics,
                    unitH = maxHeight.value / 160f
                )
            }
        } else {
            // Horizontal 160x128 ST7735S Landscape (Google Maps Notification Mode)
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(160f / 128f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(TftBgObsidian)
                    .border(2.dp, TftBezelBorder, RoundedCornerShape(10.dp))
                    .testTag("tft_screen_landscape")
            ) {
                LandscapeGoogleMapsTftContent(
                    navigationState = navigationState,
                    currentClock = currentClock,
                    language = language,
                    stripDiacritics = stripDiacritics,
                    unitH = maxHeight.value / 128f
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PortraitOsmMiniMapTftContent(
    navigationState: NavigationState,
    currentClock: String,
    language: AppLanguage,
    stripDiacritics: Boolean,
    unitH: Float
) {
    val microSp = (unitH * 5.2f).coerceIn(8.5f, 12f).sp
    val smallSp = (unitH * 6.5f).coerceIn(10f, 14f).sp
    val medSp = (unitH * 7.8f).coerceIn(11.5f, 16f).sp
    // Distance is compact & crisp; street name below it is LARGER like a dedicated LED ticker!
    val distSp = (unitH * 8.4f).coerceIn(11.5f, 16f).sp
    val streetSp = (unitH * 12.6f).coerceIn(17.5f, 25f).sp
    val clockSp = (unitH * 15f).coerceIn(20f, 32f).sp

    if (!navigationState.isNavigating) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(TftBgObsidian),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = currentClock,
                    style = TextStyle(
                        fontFamily = SystemMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = clockSp,
                        color = TftWhite,
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1
                )
                navigationState.speedKmh?.let { spd ->
                    Text(
                        text = "$spd km/h",
                        fontFamily = SystemMonoFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = medSp,
                        color = TftAmberAccent,
                        maxLines = 1
                    )
                }
            }
        }
        return
    }

    val rawStreet = navigationState.streetName
        .ifBlank { navigationState.instruction }
        .ifBlank { navigationState.maneuver.label(language) }
    val displayStreet = if (stripDiacritics) {
        GoogleMapsNotificationParser.stripVietnameseDiacritics(rawStreet)
    } else {
        rawStreet
    }

    val arrowColor = when {
        navigationState.isOffRoute -> TftAmberAccent
        navigationState.maneuver == ManeuverType.ARRIVE -> TftEmeraldAccent
        navigationState.maneuver in setOf(
            ManeuverType.SHARP_LEFT,
            ManeuverType.SHARP_RIGHT,
            ManeuverType.UTURN_LEFT,
            ManeuverType.UTURN_RIGHT
        ) -> TftAmberAccent
        else -> TftWhite
    }

    val bannerBg = if (navigationState.isOffRoute) TftOffRouteBanner else TftHeaderCobalt

    Column(modifier = Modifier.fillMaxSize()) {
        // 1. Top Turn Banner (46 / 160 px):
        // Left fixed arrow slot | Right clipped LED-signboard zone (Distance on top, LARGER marquee Street Name below)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(46f)
                .background(bannerBg)
                .clipToBounds()
                .padding(horizontal = 7.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            // Fixed Turn Arrow Slot (never overlapped by scrolling street name)
            Box(
                modifier = Modifier
                    .fillMaxHeight(0.84f)
                    .aspectRatio(1f),
                contentAlignment = Alignment.Center
            ) {
                ManeuverCanvasIcon(
                    maneuver = navigationState.maneuver,
                    roundaboutExit = navigationState.roundaboutExit,
                    tint = arrowColor,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Clipped Right Text Zone: compact m/km distance above + LARGER LED-marquee street name below
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clipToBounds(),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = navigationState.nextTurnDistance,
                    style = TextStyle(
                        fontFamily = SystemMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = distSp,
                        lineHeight = distSp * 1.02f,
                        color = TftWhite.copy(alpha = 0.90f),
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                // Dedicated LED-signboard infinite marquee clipped strictly inside this right box
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clipToBounds()
                ) {
                    Text(
                        text = displayStreet,
                        style = TextStyle(
                            fontFamily = SystemUiFont,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = streetSp,
                            lineHeight = streetSp * 1.04f,
                            color = TftWhite
                        ),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .basicMarquee(
                                iterations = Int.MAX_VALUE,
                                animationMode = MarqueeAnimationMode.Immediately,
                                repeatDelayMillis = 0,
                                initialDelayMillis = 200,
                                spacing = MarqueeSpacing(28.dp),
                                velocity = 34.dp
                            )
                            .testTag("tft_portrait_street_marquee")
                    )
                }
            }
        }

        // 2. Center Heading-Up Live Mini-Map Viewport (86 / 160 px) — STRICTLY CLIPPED TO BOUNDS
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(86f)
                .background(TftBgObsidian)
                .clipToBounds()
        ) {
            MiniMapVectorCanvas(
                polyline = navigationState.miniMapPolyline,
                sideRoads = navigationState.miniMapSideRoads,
                turnPoint = navigationState.miniMapTurnPoint,
                rejoinPoint = navigationState.miniMapRejoinPoint,
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
            )

            Text(
                text = "${navigationState.miniMapScaleMeters}m",
                fontFamily = SystemMonoFont,
                fontSize = microSp,
                color = TftMutedLabel.copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            )

            Text(
                text = navigationState.eta,
                fontFamily = SystemMonoFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = microSp,
                color = TftWhite.copy(alpha = 0.88f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }

        // 3. Bottom Compact Telemetry Strip (28 / 160 px): Speed | Remaining | Time
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(28f)
                .background(TftPanelNavy)
                .border(0.5.dp, TftDividerSlate)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CompactTftValue(
                text = navigationState.speedKmh?.let { "${it}km/h" } ?: "--",
                color = TftAmberAccent,
                fontSize = smallSp,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight(0.6f)
                    .background(TftDividerSlate)
            )
            CompactTftValue(
                text = navigationState.remainingDistance,
                color = TftWhite,
                fontSize = smallSp,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight(0.6f)
                    .background(TftDividerSlate)
            )
            CompactTftValue(
                text = navigationState.remainingTime,
                color = TftCyanAccent,
                fontSize = smallSp,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun MiniMapVectorCanvas(
    polyline: List<MiniMapPoint>,
    sideRoads: List<MiniMapSegment>,
    turnPoint: MiniMapPoint?,
    rejoinPoint: MiniMapPoint?,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.clipToBounds()) {
        val w = size.width
        val h = size.height

        // 1. Subtle tactical map grid lines
        val gridColor = TftDividerSlate.copy(alpha = 0.42f)
        for (i in 1..3) {
            val gx = w * (i / 4f)
            drawLine(gridColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
        }
        for (j in 1..3) {
            val gy = h * (j / 4f)
            drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
        }

        // 2. Non-route / unchosen intersection side roads (muted slate gray underneath active route)
        if (sideRoads.isNotEmpty()) {
            val sideCasingWidth = w * 0.072f
            val sideCoreWidth = w * 0.044f
            sideRoads.forEach { seg ->
                val p0 = Offset(seg.start.x * w, seg.start.y * h)
                val p1 = Offset(seg.end.x * w, seg.end.y * h)
                drawLine(
                    color = TftSideRoadCasing,
                    start = p0,
                    end = p1,
                    strokeWidth = sideCasingWidth,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = TftSideRoadStroke,
                    start = p0,
                    end = p1,
                    strokeWidth = sideCoreWidth,
                    cap = StrokeCap.Round
                )
            }
        }

        // 3. Active route polyline ON TOP (cobalt glow casing + bright cyan core)
        if (polyline.size >= 2) {
            val path = Path()
            polyline.forEachIndexed { idx, pt ->
                val sx = pt.x * w
                val sy = pt.y * h
                if (idx == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
            }
            drawPath(
                path = path,
                color = TftHeaderCobalt.copy(alpha = 0.55f),
                style = Stroke(width = w * 0.105f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = path,
                color = TftCyanAccent,
                style = Stroke(width = w * 0.056f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        // 4. Off-route offline return guide vector (dashed amber line from vehicle back to missed junction)
        val vx = w * 0.50f
        val vy = h * 0.72f
        if (rejoinPoint != null) {
            val rx = rejoinPoint.x * w
            val ry = rejoinPoint.y * h
            drawLine(
                color = TftAmberAccent,
                start = Offset(vx, vy),
                end = Offset(rx, ry),
                strokeWidth = w * 0.032f,
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
            )
        }

        // 5. Upcoming turn / rejoin junction highlight dot
        if (turnPoint != null && turnPoint.x in 0.0f..1.0f && turnPoint.y in 0.0f..1.0f) {
            val tx = turnPoint.x * w
            val ty = turnPoint.y * h
            drawCircle(TftAmberAccent.copy(alpha = 0.35f), radius = w * 0.062f, center = Offset(tx, ty))
            drawCircle(TftAmberAccent, radius = w * 0.030f, center = Offset(tx, ty))
        }

        // 6. Fixed heading-up vehicle chevron anchored at (0.50, 0.72) pointing UP
        val r = w * 0.065f
        drawCircle(TftHeaderCobalt.copy(alpha = 0.28f), radius = r * 1.9f, center = Offset(vx, vy))
        val chevron = Path().apply {
            moveTo(vx, vy - r * 1.25f)
            lineTo(vx + r * 0.95f, vy + r * 0.95f)
            lineTo(vx, vy + r * 0.42f)
            lineTo(vx - r * 0.95f, vy + r * 0.95f)
            close()
        }
        drawPath(chevron, color = TftBgObsidian, style = Stroke(width = 3f, join = StrokeJoin.Round))
        drawPath(chevron, color = TftWhite)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LandscapeGoogleMapsTftContent(
    navigationState: NavigationState,
    currentClock: String,
    language: AppLanguage,
    stripDiacritics: Boolean,
    unitH: Float
) {
    val microSp = (unitH * 5.2f).coerceIn(8.5f, 12f).sp
    val medSp = (unitH * 8.0f).coerceIn(11.5f, 17f).sp
    val streetSp = (unitH * 10.0f).coerceIn(14.5f, 22f).sp
    val heroSp = (unitH * 14.0f).coerceIn(19f, 32f).sp
    val clockSp = (unitH * 17.0f).coerceIn(22f, 38f).sp

    if (!navigationState.isNavigating) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(TftBgObsidian),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = currentClock,
                    style = TextStyle(
                        fontFamily = SystemMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = clockSp,
                        color = TftWhite,
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1
                )
                navigationState.speedKmh?.let { spd ->
                    Text(
                        text = "$spd km/h",
                        fontFamily = SystemMonoFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = medSp,
                        color = TftAmberAccent,
                        maxLines = 1
                    )
                }
            }
        }
        return
    }

    val rawStreet = navigationState.streetName
        .ifBlank { navigationState.instruction }
        .ifBlank { navigationState.maneuver.label(language) }
    val displayStreet = if (stripDiacritics) {
        GoogleMapsNotificationParser.stripVietnameseDiacritics(rawStreet)
    } else {
        rawStreet
    }
    val displayManeuverLabel = navigationState.maneuver.label(language).let {
        if (stripDiacritics) GoogleMapsNotificationParser.stripVietnameseDiacritics(it)
        else it
    }
    val arrowColor = when (navigationState.maneuver) {
        ManeuverType.ARRIVE -> TftEmeraldAccent
        ManeuverType.SHARP_LEFT,
        ManeuverType.SHARP_RIGHT,
        ManeuverType.UTURN_LEFT,
        ManeuverType.UTURN_RIGHT -> TftAmberAccent
        else -> TftCyanAccent
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Top minimal status bar: clock & ETA only
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(18f)
                .background(TftHeaderCobalt)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = currentClock,
                fontFamily = SystemMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = microSp,
                color = TftWhite,
                maxLines = 1
            )
            Text(
                text = navigationState.eta,
                fontFamily = SystemMonoFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = microSp,
                color = TftWhite.copy(alpha = 0.92f),
                maxLines = 1
            )
        }

        // Main Turn-by-Turn Area
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(76f)
                .padding(horizontal = 8.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(0.86f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(TftPanelNavy)
                    .border(1.dp, TftDividerSlate, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                ManeuverCanvasIcon(
                    maneuver = navigationState.maneuver,
                    roundaboutExit = navigationState.roundaboutExit,
                    tint = arrowColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = navigationState.nextTurnDistance,
                        style = TextStyle(
                            fontFamily = SystemUiFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = heroSp,
                            lineHeight = heroSp * 1.02f,
                            color = TftWhite,
                            fontFeatureSettings = "tnum"
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = displayManeuverLabel,
                        fontFamily = SystemUiFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = microSp,
                        color = arrowColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    // Large, bold, continuously scrolling street name
                    Text(
                        text = displayStreet,
                        style = TextStyle(
                            fontFamily = SystemUiFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = streetSp,
                            lineHeight = streetSp * 1.1f,
                            color = TftWhite
                        ),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .basicMarquee(
                                iterations = Int.MAX_VALUE,
                                repeatDelayMillis = 800,
                                initialDelayMillis = 500,
                                velocity = 34.dp
                            )
                            .testTag("tft_landscape_street_marquee")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(TftPanelNavy)
                    ) {
                        val fraction = (navigationState.progressPercent.coerceIn(0, 100)) / 100f
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fraction)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(3.dp))
                                .background(TftHeaderCobalt)
                        )
                    }
                    Text(
                        text = "${navigationState.progressPercent}%",
                        fontFamily = SystemMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = microSp,
                        color = TftMutedLabel,
                        maxLines = 1
                    )
                }
            }
        }

        // Bottom Telemetry Bar: Speed | Remaining | Time
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(34f)
                .background(TftPanelNavy)
                .border(0.5.dp, TftDividerSlate)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CompactTftValue(
                text = navigationState.speedKmh?.let { "$it km/h" } ?: "--",
                color = TftAmberAccent,
                fontSize = medSp,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight(0.65f)
                    .background(TftDividerSlate)
            )
            CompactTftValue(
                text = navigationState.remainingDistance,
                color = TftWhite,
                fontSize = medSp,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight(0.65f)
                    .background(TftDividerSlate)
            )
            CompactTftValue(
                text = navigationState.remainingTime,
                color = TftCyanAccent,
                fontSize = medSp,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun CompactTftValue(
    text: String,
    color: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = TextStyle(
                fontFamily = SystemMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = fontSize,
                color = color,
                fontFeatureSettings = "tnum"
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Crisp geometric navigation arrow matching drawNavArrow() in the ESP32-C3 ST7735S firmware.
 */
@Composable
fun ManeuverCanvasIcon(
    maneuver: ManeuverType,
    roundaboutExit: Int? = null,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            fun px(v48: Float) = w * (v48 / 48f)
            fun py(v48: Float) = h * (v48 / 48f)

            val diagStroke = Stroke(
                width = px(6f),
                cap = StrokeCap.Butt,
                join = StrokeJoin.Miter
            )

            when (maneuver) {
                ManeuverType.TURN_LEFT, ManeuverType.KEEP_LEFT -> {
                    drawRect(tint, Offset(px(28f), py(16f)), Size(px(8f), py(28f)))
                    drawRect(tint, Offset(px(16f), py(16f)), Size(px(20f), py(8f)))
                    val head = Path().apply {
                        moveTo(px(4f), py(20f))
                        lineTo(px(18f), py(8f))
                        lineTo(px(18f), py(32f))
                        close()
                    }
                    drawPath(head, tint)
                }

                ManeuverType.TURN_RIGHT, ManeuverType.KEEP_RIGHT -> {
                    drawRect(tint, Offset(px(12f), py(16f)), Size(px(8f), py(28f)))
                    drawRect(tint, Offset(px(12f), py(16f)), Size(px(20f), py(8f)))
                    val head = Path().apply {
                        moveTo(px(44f), py(20f))
                        lineTo(px(30f), py(8f))
                        lineTo(px(30f), py(32f))
                        close()
                    }
                    drawPath(head, tint)
                }

                ManeuverType.SLIGHT_LEFT -> {
                    drawRect(tint, Offset(px(26f), py(24f)), Size(px(8f), py(20f)))
                    drawLine(tint, Offset(px(30f), py(26f)), Offset(px(14f), py(10f)), strokeWidth = px(6f))
                    val head = Path().apply {
                        moveTo(px(8f), py(6f))
                        lineTo(px(22f), py(8f))
                        lineTo(px(10f), py(20f))
                        close()
                    }
                    drawPath(head, tint)
                }

                ManeuverType.SLIGHT_RIGHT, ManeuverType.MERGE -> {
                    drawRect(tint, Offset(px(14f), py(24f)), Size(px(8f), py(20f)))
                    drawLine(tint, Offset(px(18f), py(26f)), Offset(px(34f), py(10f)), strokeWidth = px(6f))
                    val head = Path().apply {
                        moveTo(px(40f), py(6f))
                        lineTo(px(26f), py(8f))
                        lineTo(px(38f), py(20f))
                        close()
                    }
                    drawPath(head, tint)
                }

                ManeuverType.SHARP_LEFT -> {
                    drawRect(tint, Offset(px(28f), py(10f)), Size(px(8f), py(34f)))
                    drawLine(tint, Offset(px(31f), py(12f)), Offset(px(13f), py(30f)), strokeWidth = px(6f))
                    val head = Path().apply {
                        moveTo(px(6f), py(36f))
                        lineTo(px(10f), py(20f))
                        lineTo(px(22f), py(32f))
                        close()
                    }
                    drawPath(head, tint)
                }

                ManeuverType.SHARP_RIGHT -> {
                    drawRect(tint, Offset(px(12f), py(10f)), Size(px(8f), py(34f)))
                    drawLine(tint, Offset(px(17f), py(12f)), Offset(px(35f), py(30f)), strokeWidth = px(6f))
                    val head = Path().apply {
                        moveTo(px(42f), py(36f))
                        lineTo(px(38f), py(20f))
                        lineTo(px(26f), py(32f))
                        close()
                    }
                    drawPath(head, tint)
                }

                ManeuverType.UTURN_LEFT -> {
                    val arc = Path().apply {
                        arcTo(
                            rect = Rect(px(12f), py(4f), px(36f), py(28f)),
                            startAngleDegrees = 180f,
                            sweepAngleDegrees = 180f,
                            forceMoveTo = true
                        )
                    }
                    drawPath(arc, tint, style = diagStroke)
                    drawRect(tint, Offset(px(32f), py(16f)), Size(px(6f), py(26f)))
                    drawRect(tint, Offset(px(11f), py(16f)), Size(px(6f), py(12f)))
                    val head = Path().apply {
                        moveTo(px(14f), py(36f))
                        lineTo(px(5f), py(24f))
                        lineTo(px(23f), py(24f))
                        close()
                    }
                    drawPath(head, tint)
                }

                ManeuverType.UTURN_RIGHT -> {
                    val arc = Path().apply {
                        arcTo(
                            rect = Rect(px(12f), py(4f), px(36f), py(28f)),
                            startAngleDegrees = 180f,
                            sweepAngleDegrees = 180f,
                            forceMoveTo = true
                        )
                    }
                    drawPath(arc, tint, style = diagStroke)
                    drawRect(tint, Offset(px(10f), py(16f)), Size(px(6f), py(26f)))
                    drawRect(tint, Offset(px(31f), py(16f)), Size(px(6f), py(12f)))
                    val head = Path().apply {
                        moveTo(px(34f), py(36f))
                        lineTo(px(25f), py(24f))
                        lineTo(px(43f), py(24f))
                        close()
                    }
                    drawPath(head, tint)
                }

                ManeuverType.ROUNDABOUT -> {
                    drawCircle(
                        color = tint,
                        radius = px(12f),
                        center = Offset(px(24f), py(24f)),
                        style = Stroke(width = px(4.5f))
                    )
                    drawRect(tint, Offset(px(21f), py(36f)), Size(px(6f), py(10f)))
                    val head = Path().apply {
                        moveTo(px(24f), py(2f))
                        lineTo(px(16f), py(12f))
                        lineTo(px(32f), py(12f))
                        close()
                    }
                    drawPath(head, tint)
                }

                ManeuverType.ARRIVE -> {
                    drawCircle(
                        color = tint,
                        radius = px(12f),
                        center = Offset(px(24f), py(18f)),
                        style = Stroke(width = px(4.5f))
                    )
                    drawCircle(
                        color = tint,
                        radius = px(5f),
                        center = Offset(px(24f), py(18f))
                    )
                    val pin = Path().apply {
                        moveTo(px(24f), py(42f))
                        lineTo(px(14f), py(26f))
                        lineTo(px(34f), py(26f))
                        close()
                    }
                    drawPath(pin, tint)
                }

                ManeuverType.FERRY -> {
                    val hull = Path().apply {
                        moveTo(px(8f), py(28f))
                        lineTo(px(40f), py(28f))
                        lineTo(px(34f), py(38f))
                        lineTo(px(14f), py(38f))
                        close()
                    }
                    drawPath(hull, tint, style = Stroke(width = px(4f), join = StrokeJoin.Miter))
                    drawRect(tint, Offset(px(16f), py(14f)), Size(px(16f), py(12f)))
                }

                ManeuverType.STRAIGHT, ManeuverType.UNKNOWN -> {
                    drawRect(tint, Offset(px(20f), py(16f)), Size(px(8f), py(28f)))
                    val head = Path().apply {
                        moveTo(px(24f), py(2f))
                        lineTo(px(10f), py(18f))
                        lineTo(px(38f), py(18f))
                        close()
                    }
                    drawPath(head, tint)
                }
            }
        }

        if (maneuver == ManeuverType.ROUNDABOUT && roundaboutExit != null) {
            Text(
                text = roundaboutExit.toString(),
                fontFamily = SystemMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = TftWhite
            )
        }
    }
}
