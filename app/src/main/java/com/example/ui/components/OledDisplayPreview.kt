package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.BleConnectionState
import com.example.model.ManeuverType
import com.example.model.NavigationState
import com.example.model.OledPreviewTheme
import com.example.parser.GoogleMapsNotificationParser
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.OledPhosphorCyan
import com.example.ui.theme.OledPhosphorWhite
import com.example.ui.theme.OledPhosphorYellow
import com.example.ui.theme.OledScreenBlack

@Composable
fun OledDisplayPreviewCard(
    navigationState: NavigationState,
    bleState: BleConnectionState,
    currentClock: String,
    previewTheme: OledPreviewTheme,
    stripDiacritics: Boolean,
    onCycleTheme: () -> Unit,
    modifier: Modifier = Modifier
) {
    val topColor = when (previewTheme) {
        OledPreviewTheme.DUAL_YELLOW_CYAN -> OledPhosphorYellow
        OledPreviewTheme.MONO_CYAN -> OledPhosphorCyan
        OledPreviewTheme.MONO_WHITE -> OledPhosphorWhite
    }
    val mainColor = when (previewTheme) {
        OledPreviewTheme.DUAL_YELLOW_CYAN -> OledPhosphorCyan
        OledPreviewTheme.MONO_CYAN -> OledPhosphorCyan
        OledPreviewTheme.MONO_WHITE -> OledPhosphorWhite
    }

    val strings = LocalAppStrings.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF0B121E),
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
                .padding(12.dp)
        ) {
            // Minimal header above the 128x64 OLED glass
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (navigationState.isSimulation) {
                        strings.oledHeaderSim
                    } else if (navigationState.isNavigating) {
                        strings.oledHeaderNav
                    } else {
                        strings.oledHeaderStandby
                    },
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .testTag("oled_theme_cycle_chip")
                        .clickable(onClick = onCycleTheme)
                ) {
                    Text(
                        text = when (previewTheme) {
                            OledPreviewTheme.DUAL_YELLOW_CYAN -> strings.colorDualLabel
                            OledPreviewTheme.MONO_CYAN -> strings.colorCyanLabel
                            OledPreviewTheme.MONO_WHITE -> strings.colorWhiteLabel
                        },
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = mainColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 128x64 (2:1) SSD1306 OLED Preview synced pixel-for-pixel with 6.Map.ino layout
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(OledScreenBlack)
                    .border(1.5.dp, Color(0xFF1F2F46), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp)
            ) {
                // Scale typography cleanly from available OLED box height (64px equivalent)
                val unitH = maxHeight / 64f
                val smallFontSp = (unitH.value * 7.2f).coerceIn(9.5f, 14f).sp
                val largeFontSp = (unitH.value * 14.5f).coerceIn(18f, 30f).sp

                if (!navigationState.isNavigating) {
                    // Idle screen: MAP (top-left), BLE:OK/-- (top-right), Clock (center), Waiting message (bottom)
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "MAP",
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = largeFontSp * 0.72f,
                                color = topColor,
                                maxLines = 1
                            )
                            Text(
                                text = if (bleState is BleConnectionState.Connected) "BLE:OK" else "BLE:--",
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = smallFontSp,
                                color = topColor,
                                maxLines = 1
                            )
                        }

                        Text(
                            text = currentClock,
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = largeFontSp * 1.15f,
                            color = mainColor,
                            maxLines = 1
                        )

                        Text(
                            text = if (bleState is BleConnectionState.Connected) {
                                "Waiting for route..."
                            } else {
                                "Waiting for BLE..."
                            },
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = smallFontSp,
                            color = mainColor.copy(alpha = 0.9f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    val displayStreet = navigationState.streetName
                        .ifBlank { navigationState.instruction }
                        .ifBlank { navigationState.maneuver.labelEn }
                        .let {
                            if (stripDiacritics) GoogleMapsNotificationParser.stripVietnameseDiacritics(it)
                            else it
                        }
                    val displayDist = GoogleMapsNotificationParser
                        .stripVietnameseDiacritics(navigationState.nextTurnDistance)
                        .take(6)
                    val displayRemDist = GoogleMapsNotificationParser
                        .stripVietnameseDiacritics(navigationState.remainingDistance)
                    val displayTravDist = GoogleMapsNotificationParser
                        .stripVietnameseDiacritics(navigationState.traveledDistance)
                    val speedValue = navigationState.speedKmh?.takeIf { it > 0 }?.coerceIn(0, 999)
                    val speedText = speedValue?.let { "${it}km/h" }

                    val maxStreetChars = if (speedText != null) {
                        (21 - speedText.length - 1).coerceAtLeast(8)
                    } else {
                        21
                    }
                    val bottomStreet = if (displayStreet.length > maxStreetChars) {
                        displayStreet.take(maxStreetChars)
                    } else {
                        displayStreet
                    }

                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Top 48/64 section: 48x48 Arrow (left) + Clock / NextDist / L:rem / D:trav (right)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(48f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .aspectRatio(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                ManeuverCanvasIcon(
                                    maneuver = navigationState.maneuver,
                                    roundaboutExit = navigationState.roundaboutExit,
                                    tint = topColor,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                // Row 1: Real-time clock (HH:mm:ss)
                                Text(
                                    text = currentClock,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = smallFontSp,
                                    lineHeight = smallFontSp * 1.05f,
                                    color = topColor,
                                    maxLines = 1
                                )
                                // Row 2: Next maneuver distance (large)
                                Text(
                                    text = displayDist,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = largeFontSp,
                                    lineHeight = largeFontSp * 1.02f,
                                    color = topColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip
                                )
                                // Row 3: Remaining distance (L:...)
                                Text(
                                    text = "L:$displayRemDist".take(12),
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = smallFontSp,
                                    lineHeight = smallFontSp * 1.05f,
                                    color = mainColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip
                                )
                                // Row 4: Distance traveled (D:...)
                                Text(
                                    text = "D:$displayTravDist".take(12),
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = smallFontSp,
                                    lineHeight = smallFontSp * 1.05f,
                                    color = mainColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(3.dp))

                        // Progress bar (full width, 4px bordered rect)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .border(1.dp, mainColor.copy(alpha = 0.9f))
                                .padding(1.dp)
                        ) {
                            val fraction = (navigationState.progressPercent.coerceIn(0, 100)) / 100f
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .fillMaxHeight()
                                    .background(mainColor)
                            )
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        // Bottom row: Street name left + Speed (km/h) right-aligned
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = bottomStreet,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = smallFontSp,
                                lineHeight = smallFontSp * 1.1f,
                                color = mainColor,
                                maxLines = 1,
                                overflow = TextOverflow.Clip,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (speedText != null) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = speedText,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = smallFontSp,
                                    lineHeight = smallFontSp * 1.1f,
                                    color = mainColor,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Crisp geometric SSD1306-style maneuver icon matching drawNavArrow48() in 6.Map.ino.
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
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = tint
            )
        }
    }
}
