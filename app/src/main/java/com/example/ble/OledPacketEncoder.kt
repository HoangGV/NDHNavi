package com.example.ble

import com.example.model.HudSettings
import com.example.model.NavigationSourceMode
import com.example.model.NavigationState
import com.example.model.PacketFormat
import com.example.parser.GoogleMapsNotificationParser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

object OledPacketEncoder {

    fun formatCurrentClock(nowMillis: Long = System.currentTimeMillis()): String {
        val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        return sdf.format(Date(nowMillis))
    }

    /**
     * Tells ESP32-C3 ST7735S which screen orientation & rendering mode to use:
     * ROT|0 -> Portrait 128x160 (OSM Mini-Map mode, default)
     * ROT|1 -> Landscape 160x128 (Google Maps Notification mode)
     */
    fun encodeOrientationPacket(mode: NavigationSourceMode): String {
        val rot = if (mode == NavigationSourceMode.OSM_MINIMAP) 0 else 1
        return "ROT|$rot\n"
    }

    /**
     * Compact single-packet vector mini-map stream for ESP32-C3 ST7735S Portrait (128x86 canvas):
     * MAP|x0,y0;x1,y1;...|tx,ty|scaleMeters|sx0,sy0-sx1,sy1;...\n
     * Coordinates are integer pixels mapped directly to the 128x86 mini-map viewport (clipped in firmware).
     */
    fun encodeMiniMapPacket(state: NavigationState, canvasW: Int = 128, canvasH: Int = 86): String? {
        if (!state.isNavigating || state.miniMapPolyline.size < 2) return null
        val coordsStr = state.miniMapPolyline.take(16).joinToString(";") { pt ->
            val px = (pt.x * canvasW).roundToInt().coerceIn(-64, canvasW + 64)
            val py = (pt.y * canvasH).roundToInt().coerceIn(-64, canvasH + 64)
            "$px,$py"
        }
        val turnStr = state.miniMapTurnPoint?.let { pt ->
            val tx = (pt.x * canvasW).roundToInt().coerceIn(-32, canvasW + 32)
            val ty = (pt.y * canvasH).roundToInt().coerceIn(-32, canvasH + 32)
            "$tx,$ty"
        } ?: "-1,-1"
        val sideRoadsStr = state.miniMapSideRoads.take(6).joinToString(";") { seg ->
            val x0 = (seg.start.x * canvasW).roundToInt().coerceIn(-64, canvasW + 64)
            val y0 = (seg.start.y * canvasH).roundToInt().coerceIn(-64, canvasH + 64)
            val x1 = (seg.end.x * canvasW).roundToInt().coerceIn(-64, canvasW + 64)
            val y1 = (seg.end.y * canvasH).roundToInt().coerceIn(-64, canvasH + 64)
            "$x0,$y0-$x1,$y1"
        }
        return "MAP|$coordsStr|$turnStr|${state.miniMapScaleMeters}|$sideRoadsStr\n"
    }

    fun encode(
        state: NavigationState,
        settings: HudSettings,
        currentTime: String = formatCurrentClock()
    ): String {
        val rawStreet = state.streetName.ifBlank { state.instruction }.ifBlank { state.maneuver.labelEn }
        val street = sanitizeField(
            text = rawStreet,
            stripDiacritics = settings.stripVietnameseDiacritics,
            maxLength = 28
        )
        val nextDist = sanitizeCompact(state.nextTurnDistance, settings.stripVietnameseDiacritics)
        val remDist = sanitizeCompact(state.remainingDistance, settings.stripVietnameseDiacritics)
        val travDist = sanitizeCompact(state.traveledDistance, settings.stripVietnameseDiacritics)
        val remTime = sanitizeCompact(state.remainingTime, settings.stripVietnameseDiacritics)
        val eta = state.eta.ifBlank { "--:--" }
        val clock = currentTime.ifBlank { formatCurrentClock() }
        val speed = state.speedKmh ?: 0
        val exitNum = state.roundaboutExit ?: 0

        return when (settings.packetFormat) {
            PacketFormat.PIPE -> {
                if (!state.isNavigating) {
                    "NAV|IDLE|0m|Waiting|--|0m|--|--:--|0|$speed|0|$clock\n"
                } else {
                    listOf(
                        "NAV",
                        state.maneuver.code,
                        nextDist,
                        street.replace("|", " "),
                        remDist,
                        travDist,
                        remTime,
                        eta,
                        state.progressPercent.toString(),
                        speed.toString(),
                        exitNum.toString(),
                        clock
                    ).joinToString("|") + "\n"
                }
            }
            PacketFormat.JSON -> {
                val navFlag = if (state.isNavigating) 1 else 0
                val mCode = if (state.isNavigating) state.maneuver.code else "IDLE"
                val streetVal = if (state.isNavigating) street else "Waiting"
                buildString {
                    append('{')
                    append("\"nav\":").append(navFlag).append(',')
                    append("\"m\":\"").append(escapeJson(mCode)).append("\",")
                    append("\"d\":\"").append(escapeJson(nextDist)).append("\",")
                    append("\"s\":\"").append(escapeJson(streetVal)).append("\",")
                    append("\"rd\":\"").append(escapeJson(remDist)).append("\",")
                    append("\"td\":\"").append(escapeJson(travDist)).append("\",")
                    append("\"t\":\"").append(escapeJson(remTime)).append("\",")
                    append("\"e\":\"").append(escapeJson(eta)).append("\",")
                    append("\"p\":").append(state.progressPercent).append(',')
                    append("\"v\":").append(speed).append(',')
                    append("\"rb\":").append(exitNum).append(',')
                    append("\"clk\":\"").append(escapeJson(clock)).append('"')
                    append("}\n")
                }
            }
        }
    }

    private fun escapeJson(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
    }

    private fun sanitizeField(text: String, stripDiacritics: Boolean, maxLength: Int): String {
        val cleaned = text
            .replace("\n", " ")
            .replace("\r", " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        val finalStr = if (stripDiacritics) {
            GoogleMapsNotificationParser.stripVietnameseDiacritics(cleaned)
        } else {
            cleaned
        }
        return if (finalStr.length > maxLength) {
            finalStr.take(maxLength - 1).trimEnd() + "~"
        } else {
            finalStr
        }
    }

    private fun sanitizeCompact(text: String, stripDiacritics: Boolean): String {
        val cleaned = text.trim().ifBlank { "--" }
        return if (stripDiacritics) {
            GoogleMapsNotificationParser.stripVietnameseDiacritics(cleaned)
        } else {
            cleaned
        }
    }
}
