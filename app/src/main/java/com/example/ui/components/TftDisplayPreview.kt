package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AppLanguage
import com.example.model.BleConnectionState
import com.example.model.ManeuverType
import com.example.model.NavigationState
import com.example.parser.GoogleMapsNotificationParser
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.SystemMonoFont
import com.example.ui.theme.SystemUiFont
import com.example.ui.theme.TftAmberAccent
import com.example.ui.theme.TftBezelBorder
import com.example.ui.theme.TftBezelFrame
import com.example.ui.theme.TftBgObsidian
import com.example.ui.theme.TftCyanAccent
import com.example.ui.theme.TftDividerSlate
import com.example.ui.theme.TftEmeraldAccent
import com.example.ui.theme.TftHeaderCobalt
import com.example.ui.theme.TftMutedLabel
import com.example.ui.theme.TftPanelNavy
import com.example.ui.theme.TftWhite

/**
 * High-fidelity landscape (160x128, 5:4) simulator for the 1.8" SPI ST7735S
 * 16-bit RGB 65K color TFT display mounted horizontally on ESP32-C3 SuperMini.
 */
@Composable
fun TftDisplayPreviewCard(
    navigationState: NavigationState,
    bleState: BleConnectionState,
    currentClock: String,
    language: AppLanguage,
    stripDiacritics: Boolean,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val isBleConnected = bleState is BleConnectionState.Connected

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("tft_display_preview_card")
    ) {
        // Editorial metadata strip above the physical TFT frame
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = strings.tftSpecLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            val badgeText = when {
                navigationState.isSimulation -> strings.tftBadgeDemo
                navigationState.isNavigating -> strings.tftBadgeLive
                else -> strings.tftBadgeStandby
            }
            val badgeBg = when {
                navigationState.isSimulation -> MaterialTheme.colorScheme.primaryContainer
                navigationState.isNavigating -> MaterialTheme.colorScheme.secondaryContainer
                else -> MaterialTheme.colorScheme.surfaceVariant
            }
            val badgeFg = when {
                navigationState.isSimulation -> MaterialTheme.colorScheme.onPrimaryContainer
                navigationState.isNavigating -> MaterialTheme.colorScheme.onSecondaryContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = badgeBg
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = badgeFg,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        // Precision matte hardware bezel framing the 160x128 (5:4) landscape ST7735S glass
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = TftBezelFrame,
            tonalElevation = 0.dp
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, TftBezelBorder, RoundedCornerShape(18.dp))
                    .padding(12.dp)
            ) {
                // True 160x128 landscape aspect ratio (5:4 = 1.25f)
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(160f / 128f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(TftBgObsidian)
                        .border(1.dp, TftDividerSlate, RoundedCornerShape(8.dp))
                ) {
                    val unitH = maxHeight / 128f
                    val microSp = (unitH.value * 5.2f).coerceIn(8.5f, 12f).sp
                    val smallSp = (unitH.value * 6.5f).coerceIn(10f, 15f).sp
                    val medSp = (unitH.value * 8.2f).coerceIn(12f, 18f).sp
                    val heroSp = (unitH.value * 14.2f).coerceIn(20f, 34f).sp
                    val standbyClockSp = (unitH.value * 16.5f).coerceIn(22f, 38f).sp

                    val statusBarHeight = maxHeight * (18f / 128f)
                    val bottomBarHeight = maxHeight * (34f / 128f)

                    Column(modifier = Modifier.fillMaxSize()) {
                        // 1. Top Cobalt Status Bar (160x18)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(statusBarHeight)
                                .background(TftHeaderCobalt)
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                isBleConnected -> TftEmeraldAccent
                                                navigationState.isSimulation -> TftAmberAccent
                                                else -> TftWhite.copy(alpha = 0.55f)
                                            }
                                        )
                                )
                                Text(
                                    text = when {
                                        isBleConnected -> "BLE"
                                        navigationState.isSimulation -> "DEMO"
                                        else -> "NDH"
                                    },
                                    fontFamily = SystemMonoFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = microSp,
                                    color = TftWhite,
                                    maxLines = 1
                                )
                            }

                            Text(
                                text = currentClock,
                                fontFamily = SystemMonoFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = microSp,
                                color = TftWhite,
                                maxLines = 1
                            )

                            Text(
                                text = if (navigationState.isNavigating) {
                                    "ETA ${navigationState.eta}"
                                } else {
                                    "160×128"
                                },
                                fontFamily = SystemMonoFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = microSp,
                                color = TftWhite.copy(alpha = 0.92f),
                                maxLines = 1
                            )
                        }

                        if (!navigationState.isNavigating) {
                            // Standby Screen on ST7735S Landscape
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = currentClock,
                                    style = TextStyle(
                                        fontFamily = SystemMonoFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = standbyClockSp,
                                        color = TftWhite,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    maxLines = 1
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = if (isBleConnected) strings.tftWaitingMaps else strings.tftWaitingBle,
                                    fontFamily = SystemUiFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = smallSp,
                                    color = TftCyanAccent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (navigationState.speedKmh != null) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Surface(
                                        color = TftPanelNavy,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = "${navigationState.speedKmh} ${strings.tftSpeedUnit}",
                                            fontFamily = SystemMonoFont,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = medSp,
                                            color = TftAmberAccent,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            // Bottom hardware footer strip inside standby TFT
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(bottomBarHeight * 0.72f)
                                    .background(TftPanelNavy)
                                    .border(0.5.dp, TftDividerSlate)
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "NDH NAVI",
                                    fontFamily = SystemMonoFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = microSp,
                                    color = TftMutedLabel
                                )
                                Text(
                                    text = "ESP32-C3 · ST7735S RGB",
                                    fontFamily = SystemMonoFont,
                                    fontSize = microSp,
                                    color = TftMutedLabel
                                )
                            }
                        } else {
                            // Active Navigation Layout on 160x128 ST7735S Landscape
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

                            // 2. Main Navigation Area (Left Arrow Tile + Right Distance/Street/Progress)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(horizontal = 8.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Left Maneuver Pane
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

                                // Right Turn Distance + Direction + Street + Progress Bar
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
                                                lineHeight = heroSp * 1.05f,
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
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = displayStreet,
                                            fontFamily = SystemUiFont,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = smallSp,
                                            lineHeight = smallSp * 1.18f,
                                            color = TftWhite.copy(alpha = 0.92f),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    // Compact Route Progress Strip
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(6.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(TftPanelNavy)
                                                .border(0.5.dp, TftDividerSlate, RoundedCornerShape(3.dp))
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

                            // 3. Bottom Telemetry Bar: SPEED | REMAINING | TRAVEL TIME
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(bottomBarHeight)
                                    .background(TftPanelNavy)
                                    .border(0.5.dp, TftDividerSlate)
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TftTelemetryCell(
                                    value = navigationState.speedKmh?.let { "$it ${strings.tftSpeedUnit}" } ?: "--",
                                    label = strings.tftColSpeed,
                                    valueColor = TftAmberAccent,
                                    valueSize = medSp,
                                    labelSize = microSp,
                                    modifier = Modifier.weight(1f)
                                )
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .fillMaxHeight(0.7f)
                                        .background(TftDividerSlate)
                                )
                                TftTelemetryCell(
                                    value = navigationState.remainingDistance,
                                    label = strings.tftColRemaining,
                                    valueColor = TftWhite,
                                    valueSize = medSp,
                                    labelSize = microSp,
                                    modifier = Modifier.weight(1f)
                                )
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .fillMaxHeight(0.7f)
                                        .background(TftDividerSlate)
                                )
                                TftTelemetryCell(
                                    value = navigationState.remainingTime,
                                    label = strings.tftColTime,
                                    valueColor = TftCyanAccent,
                                    valueSize = medSp,
                                    labelSize = microSp,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TftTelemetryCell(
    value: String,
    label: String,
    valueColor: Color,
    valueSize: androidx.compose.ui.unit.TextUnit,
    labelSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = value,
            style = TextStyle(
                fontFamily = SystemMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = valueSize,
                color = valueColor,
                fontFeatureSettings = "tnum"
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = label,
            fontFamily = SystemUiFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = labelSize,
            color = TftMutedLabel,
            maxLines = 1
        )
    }
}

/**
 * Crisp geometric navigation arrow matching drawNavArrow48() in the ESP32-C3 ST7735S firmware.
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
                fontSize = 12.sp,
                color = TftWhite
            )
        }
    }
}
