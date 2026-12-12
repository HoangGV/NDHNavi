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
        """(\d+\s*(?:giờ|tiếng|hr|hrs|h)\s*\d*\s*(?:phút|ph|min|mins|m)?|\d+\s*(?:phút|ph|min|mins|m))""",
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
        largeIcon: Bitmap? = null,
        previousState: NavigationState? = null,
        gpsTraveledMeters: Int? = null,
        gpsSpeedKmh: Int? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): NavigationState? {
        if (packageName != GOOGLE_MAPS_PACKAGE) return null

        val combinedTitle = title.trim()
        val combinedText = bigText.ifBlank { text }.trim()
        val combinedSub = subText.trim()

        if (combinedTitle.isBlank() && combinedText.isBlank() && combinedSub.isBlank()) {
            return null
        }

        // Ignore non-navigation Maps notifications (e.g. "Share your review", "Traffic nearby")
        val allJoined = listOf(combinedTitle, combinedText, combinedSub)
            .filter { it.isNotBlank() }
            .joinToString(" | ")
        if (!looksLikeTurnByTurnNavigation(combinedTitle, combinedText, combinedSub)) {
            return null
        }

        // 1. Extract next turn distance (usually in title, e.g. "250 m" or "250 m · Rẽ phải...")
        val titleDistanceMatch = distanceTokenRegex.find(combinedTitle)
        val nextTurnDistance = titleDistanceMatch?.let {
            formatCleanDistance(it.groupValues[1], it.groupValues[2])
        } ?: extractTurnDistanceFallback(combinedText) ?: "--"
        val nextTurnMeters = titleDistanceMatch?.let {
            parseDistanceToMeters(it.groupValues[1], it.groupValues[2])
        }

        // 2. Extract remaining time, remaining distance, ETA (usually in subText or text)
        val tripInfoSource = findTripSummaryLine(combinedSub, combinedText, combinedTitle)
        val parsedTrip = parseTripSummary(tripInfoSource)

        // 3. Extract instruction & street name
        val rawInstruction = extractInstruction(combinedTitle, combinedText, tripInfoSource)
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
        val prevInitial = previousState?.takeIf { it.isNavigating && !it.isSimulation }?.initialTotalDistanceMeters
        val initialTotal = when {
            remMeters == null -> prevInitial
            prevInitial == null -> remMeters
            // If new route started (remaining distance jumped up > 500m and > 20%), reset baseline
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

    private fun looksLikeTurnByTurnNavigation(title: String, text: String, subText: String): Boolean {
        val combined = "$title $text $subText".lowercase(Locale.ROOT)
        val hasDistance = distanceTokenRegex.containsMatchIn(title) ||
            subInfoParenRegex.containsMatchIn(text) ||
            subInfoParenRegex.containsMatchIn(subText)
        val hasNavKeywords = listOf(
            "rẽ", "ngoặt", "chếch", "quẹo", "vòng xuyến", "vòng xoay", "quay đầu",
            "đi thẳng", "tiếp tục", "nhập làn", "làn trái", "làn phải", "đến lúc",
            "phút", "turn", "head", "continue", "keep", "merge", "roundabout",
            "exit", "arrive", "destination", "eta", "min"
        ).any { combined.contains(it) }
        return hasDistance || hasNavKeywords
    }

    private fun findTripSummaryLine(subText: String, text: String, title: String): String {
        val candidates = listOf(subText, text, title)
        return candidates.firstOrNull { line ->
            subInfoParenRegex.containsMatchIn(line) ||
                (timeTokenRegex.containsMatchIn(line) && distanceTokenRegex.containsMatchIn(line)) ||
                etaClockRegex.containsMatchIn(line)
        } ?: subText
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
            .replace(Regex("""\s*(?:phút|mins?)""", RegexOption.IGNORE_CASE), "m")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun extractTurnDistanceFallback(text: String): String? {
        if (subInfoParenRegex.containsMatchIn(text)) return null
        return distanceTokenRegex.find(text)?.let {
            formatCleanDistance(it.groupValues[1], it.groupValues[2])
        }
    }

    private fun extractInstruction(title: String, text: String, tripLine: String): String {
        // Title might be "250 m · Rẽ phải vào Nguyễn Huệ" or just "250 m"
        val titleStripped = title
            .replace(distanceTokenRegex, "")
            .replace(Regex("""^[·•\-|:\s]+"""), "")
            .trim()

        val textCandidate = if (text == tripLine) "" else text
        return when {
            textCandidate.isNotBlank() -> textCandidate
            titleStripped.isNotBlank() -> titleStripped
            else -> ""
        }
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
            s.contains("đi thẳng") || s.contains("tiếp tục") || s.contains("go straight") || s.contains("head ") || s.contains("continue") ->
                ManeuverType.STRAIGHT
            else -> ManeuverType.UNKNOWN
        }
    }

    /**
     * Fallback: Analyze Google Maps notification largeIcon bitmap pixel balance when
     * the maneuver direction isn't stated in text.
     */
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
                // White or bright foreground arrow pixel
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

    fun stripVietnameseDiacritics(input: String): String {
        if (input.isBlank()) return input
        val preReplaced = input
            .replace('đ', 'd')
            .replace('Đ', 'D')
        val normalized = Normalizer.normalize(preReplaced, Normalizer.Form.NFD)
        return normalized.replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
    }
}
