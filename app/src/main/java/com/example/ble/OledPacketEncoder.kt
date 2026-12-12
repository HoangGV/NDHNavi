package com.example.ble

import com.example.model.HudSettings
import com.example.model.NavigationState
import com.example.model.PacketFormat
import com.example.parser.GoogleMapsNotificationParser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object OledPacketEncoder {

    fun formatCurrentClock(nowMillis: Long = System.currentTimeMillis()): String {
        val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        return sdf.format(Date(nowMillis))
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
                    "NAV|IDLE|0m|Waiting for Maps|--|0m|--|--:--|0|$speed|0|$clock\n"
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
                val streetVal = if (state.isNavigating) street else "Waiting for Maps"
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
