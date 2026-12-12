package com.example.parser

import android.graphics.Bitmap
import com.example.model.ManeuverType
import com.example.model.NavigationState
import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

object GoogleMapsNotificationParser {

    const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"

    private val distanceTokenRegex = Regex(
        """\b(\d+(?:[.,]\d+)?)\s*(km|m|mi|ft|yd)\b""",
        RegexOption.IGNORE_CASE
    )

    private val subInfoParenRegex = Regex(
        """^(.*?)\s*\((\d+(?:[.,]\d+)?\s*(?:km|m|mi|ft|yd))\)\s*(?:[·•\-|]\s*(.*))?$""",
        RegexOption.IGNORE_CASE
    )

    private val timeTokenRegex = Regex(
        """\b(\d+\s*(?:giờ|tiếng|hrs?|h)\s*(?:\d+\s*(?:phút|ph|mins?|m))?|\d+\s*(?:phút|ph|mins?)|\d+m)\b""",
        RegexOption.IGNORE_CASE
    )

    private val etaClockRegex = Regex(
        """(\d{1,2}:\d{2}(?:\s*[AP]M)?)""",
        RegexOption.IGNORE_CASE
    )

    private val roundaboutExitRegex = Regex(
        """(?:lối ra thứ|ra ở lối|exit\s*(?:number|no\.?)?|take\s+the)\s*(\d+)""",
        RegexOption.IGNORE_CASE
    )

    private val ordinalExitRegex = Regex(
        """(\d+)(?:st|nd|rd|th)\s+exit""",
        RegexOption.IGNORE_CASE
    )

    fun parse(
        packageName: String,
        title: String,
        text: String,
        subText: String,
        bigText: String = "",
        extraLines: List<String> = emptyList(),
        largeIcon: Bitmap? = null,
        previousState: NavigationState? = null,
        gpsTraveledMeters: Int? = null,
        gpsSpeedKmh: Int? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): NavigationState? {
        if (packageName != GOOGLE_MAPS_PACKAGE) return null

        val cleanedExtras = extraLines.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val combinedTitle = title.trim().ifBlank { cleanedExtras.firstOrNull().orEmpty() }
        val combinedText = bigText.ifBlank { text }.trim().ifBlank {
            cleanedExtras.firstOrNull { it != combinedTitle }.orEmpty()
        }
        val combinedSub = subText.trim().ifBlank {
            cleanedExtras.lastOrNull { it != combinedTitle && it != combinedText }.orEmpty()
        }

        val allLines = buildList {
            if (combinedTitle.isNotBlank()) add(combinedTitle)
            if (combinedText.isNotBlank()) add(combinedText)
            if (combinedSub.isNotBlank()) add(combinedSub)
            addAll(cleanedExtras)
        }.distinct()

        if (allLines.isEmpty()) return null

        val allJoined = allLines.joinToString(" | ")
        if (!looksLikeTurnByTurnNavigation(allLines)) {
            return null
        }

        // 1. Identify trip summary line (time + remaining distance + optional ETA)
        val tripInfoSource = findTripSummaryLine(allLines, combinedSub)
        val parsedTrip = parseTripSummary(tripInfoSource)

        // 2. Extract next turn distance (from title first, then any non-summary line)
        val turnDistanceLine = allLines.firstOrNull { line ->
            line != tripInfoSource && distanceTokenRegex.containsMatchIn(line)
        } ?: combinedTitle
        val turnDistanceMatch = distanceTokenRegex.find(turnDistanceLine)
        val nextTurnDistance = turnDistanceMatch?.let {
            formatCleanDistance(it.groupValues[1], it.groupValues[2])
        } ?: "--"
        val nextTurnMeters = turnDistanceMatch?.let {
            parseDistanceToMeters(it.groupValues[1], it.groupValues[2])
        }

        // 3. Extract instruction & street name
        val rawInstruction = extractInstruction(combinedTitle, combinedText, allLines, tripInfoSource)
        val streetName = extractStreetName(rawInstruction)

        // 4. Detect maneuver type from text first, then bitmap fallback
        val exitNumber = extractRoundaboutExit(allJoined)
        val textManeuver = detectManeuverFromText(allJoined)
        val maneuver = if (textManeuver != ManeuverType.UNKNOWN) {
            textManeuver
        } else if (largeIcon != null) {
            detectManeuverFromBitmap(largeIcon)
        } else {
            ManeuverType.STRAIGHT
        }

        // 5. Calculate distance traveled & progress
        val remMeters = parsedTrip.remainingDistanceMeters
        val prevInitial = previousState
            ?.takeIf { it.isNavigating && !it.isSimulation && !it.isOsmMode }
            ?.initialTotalDistanceMeters
        val initialTotal = when {
            remMeters == null -> prevInitial
            prevInitial == null -> remMeters
            remMeters > prevInitial + 500 && remMeters > (prevInitial * 1.2f).roundToInt() -> remMeters
            else -> maxOf(prevInitial, remMeters)
        }

        val deltaTraveledMeters = if (initialTotal != null && remMeters != null) {
            (initialTotal - remMeters).coerceAtLeast(0)
        } else {
            0
        }

        val effectiveTraveledMeters = maxOf(deltaTraveledMeters, gpsTraveledMeters ?: 0)
        val effectiveTotal = if (initialTotal != null && remMeters != null) {
            maxOf(initialTotal, remMeters + effectiveTraveledMeters)
        } else {
            null
        }
        val progressPercent = if (effectiveTotal != null && effectiveTotal > 0 && remMeters != null) {
            (((effectiveTotal - remMeters).toFloat() / effectiveTotal.toFloat()) * 100f)
                .roundToInt()
                .coerceIn(0, 100)
        } else {
            0
        }

        return NavigationState(
            isNavigating = true,
            isOsmMode = false,
            maneuver = maneuver,
            roundaboutExit = exitNumber,
            nextTurnDistance = nextTurnDistance,
            nextTurnDistanceMeters = nextTurnMeters,
            instruction = rawInstruction.ifBlank { maneuver.labelVi },
            streetName = streetName.ifBlank { rawInstruction.ifBlank { maneuver.labelVi } },
            remainingDistance = parsedTrip.remainingDistanceText,
            remainingDistanceMeters = remMeters,
            initialTotalDistanceMeters = initialTotal,
            traveledDistance = formatMeters(effectiveTraveledMeters),
            traveledDistanceMeters = effectiveTraveledMeters,
            progressPercent = progressPercent,
            remainingTime = parsedTrip.remainingTimeText,
            eta = parsedTrip.etaText,
            speedKmh = gpsSpeedKmh,
            sourcePackage = packageName,
            rawTitle = combinedTitle,
            rawText = combinedText,
            rawSubText = combinedSub,
            isSimulation = false,
            updatedAtMillis = nowMillis
        )
    }

    private fun looksLikeTurnByTurnNavigation(lines: List<String>): Boolean {
        val combined = lines.joinToString(" ").lowercase(Locale.ROOT)
        val hasDistance = lines.any { distanceTokenRegex.containsMatchIn(it) }
        val hasTimeAndEta = lines.any { timeTokenRegex.containsMatchIn(it) || etaClockRegex.containsMatchIn(it) }
        val hasNavKeywords = listOf(
            "rẽ", "ngoặt", "chếch", "quẹo", "vòng xuyến", "vòng xoay", "quay đầu",
            "đi thẳng", "tiếp tục", "nhập làn", "làn trái", "làn phải", "đến lúc",
            "về hướng", "đi theo", "phút", "đang dẫn đường",
            "turn", "head", "continue", "keep", "merge", "roundabout",
            "exit", "arrive", "destination", "eta", "min", "toward"
        ).any { combined.contains(it) }
        return hasDistance || (hasTimeAndEta && hasNavKeywords) || hasNavKeywords
    }

    private fun findTripSummaryLine(lines: List<String>, fallback: String): String {
        return lines.firstOrNull { line ->
            !isPureDistance(line) && (
                subInfoParenRegex.containsMatchIn(line) ||
                    (timeTokenRegex.containsMatchIn(line) && distanceTokenRegex.containsMatchIn(line)) ||
                    (timeTokenRegex.containsMatchIn(line) && etaClockRegex.containsMatchIn(line)) ||
                    etaClockRegex.containsMatchIn(line)
                )
        } ?: fallback
    }

    data class ParsedTripSummary(
        val remainingTimeText: String = "--",
        val remainingDistanceText: String = "--",
        val remainingDistanceMeters: Int? = null,
        val etaText: String = "--:--"
    )

    fun parseTripSummary(line: String): ParsedTripSummary {
        if (line.isBlank()) return ParsedTripSummary()
        val parenMatch = subInfoParenRegex.find(line)
        if (parenMatch != null) {
            val timePart = parenMatch.groupValues[1].trim().ifBlank { "--" }
            val distRaw = parenMatch.groupValues[2].trim()
            val etaPart = parenMatch.groupValues[3].trim()

            val distMatch = distanceTokenRegex.find(distRaw)
            val distText = distMatch?.let { formatCleanDistance(it.groupValues[1], it.groupValues[2]) } ?: distRaw
            val distMeters = distMatch?.let { parseDistanceToMeters(it.groupValues[1], it.groupValues[2]) }
            val etaClean = etaClockRegex.find(etaPart)?.groupValues?.get(1)?.trim() ?: "--:--"

            return ParsedTripSummary(
                remainingTimeText = shortenTimeLabel(timePart),
                remainingDistanceText = distText,
                remainingDistanceMeters = distMeters,
                etaText = etaClean
            )
        }

        val timeMatch = timeTokenRegex.find(line)?.groupValues?.get(1)?.trim()
        val distMatch = distanceTokenRegex.find(line)
        val etaMatch = etaClockRegex.find(line)?.groupValues?.get(1)?.trim()
        return ParsedTripSummary(
            remainingTimeText = timeMatch?.let { shortenTimeLabel(it) } ?: "--",
            remainingDistanceText = distMatch?.let { formatCleanDistance(it.groupValues[1], it.groupValues[2]) } ?: "--",
            remainingDistanceMeters = distMatch?.let { parseDistanceToMeters(it.groupValues[1], it.groupValues[2]) },
            etaText = etaMatch ?: "--:--"
        )
    }

    private fun shortenTimeLabel(raw: String): String {
        return raw
            .replace(Regex("""\s*(?:giờ|tiếng|hrs?)""", RegexOption.IGNORE_CASE), "h ")
            .replace(Regex("""\s*(?:phút|ph|mins?)""", RegexOption.IGNORE_CASE), "m")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun extractInstruction(
        title: String,
        text: String,
        allLines: List<String>,
        tripLine: String
    ): String {
        val textCandidate = if (text == tripLine) "" else text
        val titleStripped = title
            .replace(distanceTokenRegex, "")
            .replace(Regex("""^[·•\-|:\s]+"""), "")
            .trim()

        if (textCandidate.isNotBlank() && !isPureDistance(textCandidate)) {
            return textCandidate
        }
        if (titleStripped.isNotBlank()) {
            return titleStripped
        }
        val otherLine = allLines.firstOrNull { line ->
            line != tripLine && !isPureDistance(line) && !timeTokenRegex.matches(line)
        }
        return otherLine ?: ""
    }

    private fun isPureDistance(text: String): Boolean {
        return distanceTokenRegex.matches(text.trim())
    }

    fun extractStreetName(instruction: String): String {
        if (instruction.isBlank()) return ""
        val patterns = listOf(
            Regex(""".*\b(?:vào|về hướng|theo hướng|lên|xuống|qua)\s+(.+)$""", RegexOption.IGNORE_CASE),
            Regex(""".*\b(?:onto|toward|towards|on|via|to)\s+(.+)$""", RegexOption.IGNORE_CASE)
        )
        for (regex in patterns) {
            val m = regex.find(instruction)
            if (m != null && m.groupValues[1].isNotBlank()) {
                return m.groupValues[1].trim()
            }
        }
        return instruction.trim()
    }

    fun extractRoundaboutExit(text: String): Int? {
        roundaboutExitRegex.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        ordinalExitRegex.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        return null
    }

    fun detectManeuverFromText(raw: String): ManeuverType {
        val s = raw.lowercase(Locale.ROOT)
        return when {
            s.contains("đã đến") || s.contains("điểm đến") || s.contains("arrive") || s.contains("destination") ->
                ManeuverType.ARRIVE
            s.contains("vòng xuyến") || s.contains("vòng xoay") || s.contains("bùng binh") || s.contains("roundabout") || s.contains("rotary") ->
                ManeuverType.ROUNDABOUT
            (s.contains("quay đầu") || s.contains("u-turn") || s.contains("uturn")) && (s.contains("phải") || s.contains("right")) ->
                ManeuverType.UTURN_RIGHT
            s.contains("quay đầu") || s.contains("u-turn") || s.contains("uturn") ->
                ManeuverType.UTURN_LEFT
            s.contains("ngoặt gắt trái") || s.contains("quẹo gắt trái") || s.contains("rẽ ngoặt sang trái") || s.contains("sharp left") ->
                ManeuverType.SHARP_LEFT
            s.contains("ngoặt gắt phải") || s.contains("quẹo gắt phải") || s.contains("rẽ ngoặt sang phải") || s.contains("sharp right") ->
                ManeuverType.SHARP_RIGHT
            s.contains("chếch sang trái") || s.contains("chếch trái") || s.contains("slight left") || s.contains("bear left") ->
                ManeuverType.SLIGHT_LEFT
            s.contains("chếch sang phải") || s.contains("chếch phải") || s.contains("slight right") || s.contains("bear right") ->
                ManeuverType.SLIGHT_RIGHT
            s.contains("làn bên trái") || s.contains("làn trái") || s.contains("keep left") ->
                ManeuverType.KEEP_LEFT
            s.contains("làn bên phải") || s.contains("làn phải") || s.contains("keep right") ->
                ManeuverType.KEEP_RIGHT
            s.contains("rẽ trái") || s.contains("ngoặt trái") || s.contains("quẹo trái") || s.contains("turn left") || s.contains("exit left") ->
                ManeuverType.TURN_LEFT
            s.contains("rẽ phải") || s.contains("ngoặt phải") || s.contains("quẹo phải") || s.contains("turn right") || s.contains("exit right") ->
                ManeuverType.TURN_RIGHT
            s.contains("nhập làn") || s.contains("merge") ->
                ManeuverType.MERGE
            s.contains("phà") || s.contains("ferry") ->
                ManeuverType.FERRY
            s.contains("đi thẳng") || s.contains("tiếp tục") || s.contains("về hướng") || s.contains("go straight") || s.contains("head ") || s.contains("continue") ->
                ManeuverType.STRAIGHT
            else -> ManeuverType.UNKNOWN
        }
    }

    fun detectManeuverFromBitmap(bitmap: Bitmap): ManeuverType {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 8 || h < 8) return ManeuverType.STRAIGHT

        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        var leftWeight = 0
        var rightWeight = 0
        var centerTopWeight = 0
        var bottomWeight = 0
        var totalForeground = 0

        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = pixels[y * w + x]
                val alpha = (c ushr 24) and 0xFF
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val luma = (r * 299 + g * 587 + b * 114) / 1000
                if (alpha > 128 && luma > 180) {
                    totalForeground++
                    if (x < w * 0.42f) leftWeight++
                    else if (x > w * 0.58f) rightWeight++
                    if (y < h * 0.40f && x in (w * 0.30f).toInt()..(w * 0.70f).toInt()) {
                        centerTopWeight++
                    }
                    if (y > h * 0.65f) bottomWeight++
                }
            }
        }

        if (totalForeground < 10) return ManeuverType.STRAIGHT
        val leftRatio = leftWeight.toFloat() / totalForeground
        val rightRatio = rightWeight.toFloat() / totalForeground

        return when {
            leftRatio > rightRatio + 0.18f -> ManeuverType.TURN_LEFT
            rightRatio > leftRatio + 0.18f -> ManeuverType.TURN_RIGHT
            centerTopWeight > bottomWeight -> ManeuverType.STRAIGHT
            else -> ManeuverType.STRAIGHT
        }
    }

    fun parseDistanceToMeters(numStr: String, unit: String): Int {
        val normalized = numStr.replace(",", ".").toDoubleOrNull() ?: return 0
        return when (unit.lowercase(Locale.ROOT)) {
            "km" -> (normalized * 1000.0).roundToInt()
            "m" -> normalized.roundToInt()
            "mi" -> (normalized * 1609.34).roundToInt()
            "yd" -> (normalized * 0.9144).roundToInt()
            "ft" -> (normalized * 0.3048).roundToInt()
            else -> normalized.roundToInt()
        }
    }

    fun formatCleanDistance(numStr: String, unit: String): String {
        val cleanNum = numStr.replace(",", ".")
        val cleanUnit = unit.lowercase(Locale.ROOT)
        return "$cleanNum $cleanUnit"
    }

    fun formatMeters(meters: Int): String {
        return if (meters >= 1000) {
            val km = meters / 1000.0
            String.format(Locale.US, "%.1f km", km)
        } else {
            "$meters m"
        }
    }

    fun formatDurationSeconds(seconds: Int): String {
        val clamped = seconds.coerceAtLeast(0)
        val totalMin = (clamped / 60).coerceAtLeast(if (clamped > 0) 1 else 0)
        val hours = totalMin / 60
        val mins = totalMin % 60
        return if (hours > 0) "${hours}h ${mins}m" else "${mins}m"
    }

    fun stripVietnameseDiacritics(input: String): String {
        if (input.isBlank()) return input
        val preReplaced = input
            .replace('đ', 'd')
            .replace('Đ', 'D')
        val normalized = Normalizer.normalize(preReplaced, Normalizer.Form.NFD)
        return normalized.replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
    }
}
