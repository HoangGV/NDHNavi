package com.example.osm

import com.example.model.GeoPoint
import com.example.model.ManeuverType
import com.example.model.MiniMapPoint
import com.example.model.MiniMapSegment
import com.example.model.NavigationState
import com.example.model.OsmIntersectionBranch
import com.example.model.OsmRoute
import com.example.model.OsmRouteStep
import com.example.parser.GoogleMapsNotificationParser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure geometry & navigation engine for OSM turn-by-turn routing and heading-up
 * vector mini-map projection tailored to the 128x160 vertical ST7735S TFT.
 * Includes non-route intersection branches (side roads) so riders see every fork clearly.
 */
object OsmMiniMapProjector {

    private const val EARTH_RADIUS_M = 6_371_000.0
    private const val VEHICLE_ANCHOR_X = 0.50f
    private const val VEHICLE_ANCHOR_Y = 0.72f
    const val OFF_ROUTE_THRESHOLD_METERS = 45.0

    fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val sinDLat = sin(dLat / 2.0)
        val sinDLon = sin(dLon / 2.0)
        val h = sinDLat * sinDLat + cos(lat1) * cos(lat2) * sinDLon * sinDLon
        return 2.0 * EARTH_RADIUS_M * atan2(sqrt(h), sqrt((1.0 - h).coerceAtLeast(0.0)))
    }

    fun bearingDegrees(from: GeoPoint, to: GeoPoint): Float {
        val lat1 = Math.toRadians(from.lat)
        val lat2 = Math.toRadians(to.lat)
        val dLon = Math.toRadians(to.lon - from.lon)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        val deg = Math.toDegrees(atan2(y, x))
        return ((deg + 360.0) % 360.0).toFloat()
    }

    fun destinationPoint(
        origin: GeoPoint,
        bearingDeg: Double,
        distanceMeters: Double
    ): GeoPoint {
        val rad = Math.toRadians(bearingDeg)
        val cosLat = cos(Math.toRadians(origin.lat)).coerceAtLeast(0.1)
        val dNorth = distanceMeters * cos(rad)
        val dEast = distanceMeters * sin(rad)
        return GeoPoint(
            lat = origin.lat + dNorth / 110_540.0,
            lon = origin.lon + dEast / (111_320.0 * cosLat)
        )
    }

    fun findNearestPolylineIndex(polyline: List<GeoPoint>, target: GeoPoint): Int {
        if (polyline.isEmpty()) return 0
        var bestIdx = 0
        var bestDist = Double.MAX_VALUE
        for (i in polyline.indices) {
            val d = distanceMeters(polyline[i], target)
            if (d < bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
        return bestIdx
    }

    fun angularDiffDegrees(a: Double, b: Double): Double {
        val diff = ((a - b) % 360.0 + 540.0) % 360.0 - 180.0
        return kotlin.math.abs(diff)
    }

    /**
     * Consolidates raw intersection branches so:
     * 1. Divided 2-way roads (both at roundabouts and along regular boulevards) merge into ONE clean gray line.
     * 2. Ghost opposite-lane branches parallel to the active route polyline are dropped.
     * 3. Inward-pointing roundabout ring tangents and crossing gray rays NEVER overlap in an X.
     */
    fun consolidateSideRoads(
        rawBranches: List<OsmIntersectionBranch>,
        routePolyline: List<GeoPoint> = emptyList(),
        roundaboutAnchors: List<GeoPoint> = emptyList()
    ): List<OsmIntersectionBranch> {
        if (rawBranches.isEmpty()) return emptyList()

        // Cluster roundabout anchor points into distinct roundabout centroids
        val roundaboutCenters = clusterRoundaboutCenters(roundaboutAnchors)

        data class BranchMeta(
            val origin: GeoPoint,
            val endPoint: GeoPoint,
            val bearingDeg: Double,
            val lengthM: Double,
            val isRoundabout: Boolean
        )

        val candidates = rawBranches.mapNotNull { b ->
            val len = distanceMeters(b.origin, b.endPoint).coerceAtLeast(1.0)
            val bearing = bearingDegrees(b.origin, b.endPoint).toDouble()
            val nearestRbCenter = roundaboutCenters.minByOrNull { distanceMeters(it, b.origin) }
            val nearRoundabout = nearestRbCenter != null && distanceMeters(nearestRbCenter, b.origin) <= 75.0

            // At a roundabout, drop rays that point INWARD across the roundabout ring (e.g., continuing ring chord)
            if (nearRoundabout && nearestRbCenter != null) {
                val distOriginToCenter = distanceMeters(b.origin, nearestRbCenter)
                val probePt = destinationPoint(b.origin, bearing, 28.0)
                val distProbeToCenter = distanceMeters(probePt, nearestRbCenter)
                if (distOriginToCenter >= 8.0 && distProbeToCenter < distOriginToCenter + 4.0) {
                    return@mapNotNull null
                }
            }

            // Drop ghost opposite-lane branch that parallels or cuts back across the active route polyline
            if (routePolyline.size >= 2) {
                val p1 = destinationPoint(b.origin, bearing, (len * 0.30).coerceAtMost(24.0))
                val p2 = destinationPoint(b.origin, bearing, (len * 0.60).coerceAtMost(45.0))
                val p3 = destinationPoint(b.origin, bearing, (len * 0.90).coerceAtMost(65.0))
                val d1 = distanceMeters(p1, routePolyline[findNearestPolylineIndex(routePolyline, p1)])
                val d2 = distanceMeters(p2, routePolyline[findNearestPolylineIndex(routePolyline, p2)])
                val d3 = distanceMeters(p3, routePolyline[findNearestPolylineIndex(routePolyline, p3)])
                val closeCount = listOf(d1 <= 24.0, d2 <= 26.0, d3 <= 28.0).count { it }
                if (closeCount >= 2) {
                    return@mapNotNull null
                }
            }

            BranchMeta(
                origin = b.origin,
                endPoint = b.endPoint,
                bearingDeg = bearing,
                lengthM = len,
                isRoundabout = nearRoundabout
            )
        }

        // Cluster nearby parallel branches (both at roundabouts AND at divided 2-way roads outside roundabouts)
        val used = BooleanArray(candidates.size)
        val merged = mutableListOf<BranchMeta>()

        for (i in candidates.indices) {
            if (used[i]) continue
            used[i] = true
            val seed = candidates[i]
            val group = mutableListOf(seed)

            val originDistThreshold = if (seed.isRoundabout) 56.0 else 42.0
            val angleThreshold = if (seed.isRoundabout) 44.0 else 32.0

            for (j in (i + 1) until candidates.size) {
                if (used[j]) continue
                val other = candidates[j]
                val dist = distanceMeters(seed.origin, other.origin)
                val angDiff = angularDiffDegrees(seed.bearingDeg, other.bearingDeg)
                if (dist <= originDistThreshold && angDiff <= angleThreshold) {
                    used[j] = true
                    group.add(other)
                }
            }

            val avgLat = group.map { it.origin.lat }.average()
            val avgLon = group.map { it.origin.lon }.average()
            val sinSum = group.sumOf { sin(Math.toRadians(it.bearingDeg)) }
            val cosSum = group.sumOf { cos(Math.toRadians(it.bearingDeg)) }
            val avgBearing = ((Math.toDegrees(atan2(sinSum, cosSum)) + 360.0) % 360.0)
            val avgLen = group.map { it.lengthM }.average().coerceIn(55.0, 80.0)
            val mergedOrigin = GeoPoint(avgLat, avgLon)
            val mergedEnd = destinationPoint(mergedOrigin, avgBearing, avgLen)

            merged.add(
                BranchMeta(
                    origin = mergedOrigin,
                    endPoint = mergedEnd,
                    bearingDeg = avgBearing,
                    lengthM = avgLen,
                    isRoundabout = group.any { it.isRoundabout }
                )
            )
        }

        // Final anti-crossing pass: prevent any two gray lines from overlapping/crossing each other in an X
        val nonCrossing = mutableListOf<BranchMeta>()
        for (candidate in merged) {
            val crossesExisting = nonCrossing.any { existing ->
                segmentsProperlyIntersect(
                    candidate.origin,
                    candidate.endPoint,
                    existing.origin,
                    existing.endPoint
                )
            }
            if (!crossesExisting) {
                nonCrossing.add(candidate)
            }
        }

        return nonCrossing.map {
            OsmIntersectionBranch(origin = it.origin, endPoint = it.endPoint)
        }
    }

    private fun clusterRoundaboutCenters(anchors: List<GeoPoint>): List<GeoPoint> {
        if (anchors.isEmpty()) return emptyList()
        val used = BooleanArray(anchors.size)
        val centers = mutableListOf<GeoPoint>()
        for (i in anchors.indices) {
            if (used[i]) continue
            used[i] = true
            val group = mutableListOf(anchors[i])
            for (j in (i + 1) until anchors.size) {
                if (used[j]) continue
                if (distanceMeters(anchors[i], anchors[j]) <= 110.0) {
                    used[j] = true
                    group.add(anchors[j])
                }
            }
            centers.add(GeoPoint(group.map { it.lat }.average(), group.map { it.lon }.average()))
        }
        return centers
    }

    /**
     * Checks whether two road segments properly cross each other in local meter space
     * (excluding shared endpoints within 3m so T/X junctions sharing one origin are unaffected).
     */
    private fun segmentsProperlyIntersect(
        a1: GeoPoint,
        a2: GeoPoint,
        b1: GeoPoint,
        b2: GeoPoint
    ): Boolean {
        if (distanceMeters(a1, b1) <= 3.0) return false
        val cosLat = cos(Math.toRadians(a1.lat)).coerceAtLeast(0.1)
        fun toXY(p: GeoPoint): Pair<Double, Double> =
            ((p.lon - a1.lon) * 111_320.0 * cosLat) to ((p.lat - a1.lat) * 110_540.0)

        val (ax1, ay1) = toXY(a1)
        val (ax2, ay2) = toXY(a2)
        val (bx1, by1) = toXY(b1)
        val (bx2, by2) = toXY(b2)

        val dAx = ax2 - ax1
        val dAy = ay2 - ay1
        val dBx = bx2 - bx1
        val dBy = by2 - by1
        val denom = dAx * dBy - dAy * dBx
        if (kotlin.math.abs(denom) < 1e-6) return false

        val t = ((bx1 - ax1) * dBy - (by1 - ay1) * dBx) / denom
        val u = ((bx1 - ax1) * dAy - (by1 - ay1) * dAx) / denom
        return t in 0.04..0.96 && u in 0.04..0.96
    }

    fun totalPolylineMeters(polyline: List<GeoPoint>): Double {
        if (polyline.size < 2) return 0.0
        var total = 0.0
        for (i in 0 until polyline.lastIndex) {
            total += distanceMeters(polyline[i], polyline[i + 1])
        }
        return total
    }

    /**
     * Returns the exact interpolated [GeoPoint] and segment start index at [targetMeters]
     * along [polyline], enabling precise ±10m manual simulation stepping on any road segment.
     */
    fun interpolateAlongPolyline(polyline: List<GeoPoint>, targetMeters: Double): Pair<GeoPoint, Int> {
        if (polyline.isEmpty()) return GeoPoint(0.0, 0.0) to 0
        if (polyline.size == 1 || targetMeters <= 0.0) return polyline.first() to 0

        var accum = 0.0
        for (i in 0 until polyline.lastIndex) {
            val a = polyline[i]
            val b = polyline[i + 1]
            val segLen = distanceMeters(a, b)
            if (accum + segLen >= targetMeters && segLen > 0.001) {
                val frac = ((targetMeters - accum) / segLen).coerceIn(0.0, 1.0)
                val interp = GeoPoint(
                    lat = a.lat + (b.lat - a.lat) * frac,
                    lon = a.lon + (b.lon - a.lon) * frac
                )
                return interp to i
            }
            accum += segLen
        }
        return polyline.last() to polyline.lastIndex
    }

    /**
     * Projects the vehicle at [vehiclePos] (or exact [forcedPolylineIndex] / [forcedDistanceMeters]
     * for simulation) onto [route] and produces a complete NavigationState including the heading-up
     * mini-map and non-route side roads at upcoming/nearby intersections.
     */
    fun computeNavigationState(
        route: OsmRoute,
        vehiclePos: GeoPoint,
        gpsBearingDeg: Float? = null,
        speedKmh: Int? = null,
        forcedPolylineIndex: Int? = null,
        forcedDistanceMeters: Double? = null,
        isSimulation: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): NavigationState {
        val poly = route.polyline
        if (poly.size < 2) return NavigationState(isNavigating = false, isOsmMode = true)

        val totalRouteM = totalPolylineMeters(poly).coerceAtLeast(1.0)
        val clampedForcedDist = forcedDistanceMeters?.coerceIn(0.0, totalRouteM)

        val idx: Int
        val snappedPos: GeoPoint
        if (clampedForcedDist != null) {
            val (interpPos, segIdx) = interpolateAlongPolyline(poly, clampedForcedDist)
            snappedPos = interpPos
            idx = segIdx.coerceIn(0, poly.lastIndex)
        } else {
            idx = (forcedPolylineIndex ?: findNearestPolylineIndex(poly, vehiclePos))
                .coerceIn(0, poly.lastIndex)
            snappedPos = poly[idx]
        }

        val distFromRouteM = if (forcedPolylineIndex != null || clampedForcedDist != null) {
            0.0
        } else {
            distanceMeters(vehiclePos, snappedPos)
        }
        val isOffRoute = !isSimulation && forcedPolylineIndex == null && clampedForcedDist == null &&
            distFromRouteM > OFF_ROUTE_THRESHOLD_METERS
        val anchorPos = if (isOffRoute) vehiclePos else snappedPos

        // Heading: use GPS bearing when moving briskly, otherwise local polyline tangent
        val tangentBearing = when {
            clampedForcedDist != null && idx < poly.lastIndex -> bearingDegrees(poly[idx], poly[idx + 1])
            idx < poly.lastIndex -> bearingDegrees(poly[idx], poly[(idx + 2).coerceAtMost(poly.lastIndex)])
            idx > 0 -> bearingDegrees(poly[idx - 1], poly[idx])
            else -> 0f
        }
        val heading = if (gpsBearingDeg != null && (speedKmh ?: 0) >= 6 && !isSimulation) {
            gpsBearingDeg
        } else if (isOffRoute && gpsBearingDeg != null) {
            gpsBearingDeg
        } else {
            tangentBearing
        }

        // Cumulative distance traveled & remaining along polyline
        val traveledM: Double
        val remainingM: Double
        if (clampedForcedDist != null) {
            traveledM = clampedForcedDist
            remainingM = (totalRouteM - clampedForcedDist).coerceAtLeast(0.0)
        } else {
            var t = 0.0
            for (i in 0 until idx) {
                t += distanceMeters(poly[i], poly[i + 1])
            }
            var r = 0.0
            for (i in idx until poly.lastIndex) {
                r += distanceMeters(poly[i], poly[i + 1])
            }
            traveledM = t
            remainingM = r
        }

        val totalM = (traveledM + remainingM).coerceAtLeast(1.0)
        val progressPct = ((traveledM / totalM) * 100.0).roundToInt().coerceIn(0, 100)

        // Find upcoming step (first step strictly ahead of current polyline index, or arrive)
        val nextStep: OsmRouteStep = route.steps.firstOrNull { it.polylineIndex > idx }
            ?: route.steps.lastOrNull()
            ?: OsmRouteStep(
                maneuver = ManeuverType.ARRIVE,
                instruction = route.destinationName,
                streetName = route.destinationName,
                distanceMeters = remainingM.roundToInt(),
                durationSeconds = 0,
                location = route.destination,
                polylineIndex = poly.lastIndex
            )

        // Distance along polyline from exact snappedPos to nextStep.polylineIndex
        var distToTurnM = 0.0
        val stepEnd = nextStep.polylineIndex.coerceIn(idx, poly.lastIndex)
        if (clampedForcedDist != null && stepEnd > idx) {
            distToTurnM += distanceMeters(snappedPos, poly[idx + 1])
            for (i in (idx + 1) until stepEnd) {
                distToTurnM += distanceMeters(poly[i], poly[i + 1])
            }
        } else {
            for (i in idx until stepEnd) {
                distToTurnM += distanceMeters(poly[i], poly[i + 1])
            }
        }
        val nextTurnMeters = if (isOffRoute) {
            distFromRouteM.roundToInt().coerceAtLeast(1)
        } else {
            distToTurnM.roundToInt().coerceAtLeast(0)
        }

        // Remaining time scaled cleanly from OSRM total duration (or speed)
        val effectiveRemainingM = if (isOffRoute) remainingM + distFromRouteM else remainingM
        val remainingDurationSec = if (route.totalDistanceMeters > 0) {
            ((effectiveRemainingM / route.totalDistanceMeters.toDouble()) * route.totalDurationSeconds)
                .roundToInt()
                .coerceAtLeast(0)
        } else {
            val effectiveSpeedMs = ((speedKmh ?: 30).coerceAtLeast(10)) / 3.6
            (effectiveRemainingM / effectiveSpeedMs).roundToInt()
        }

        val etaMillis = nowMillis + remainingDurationSec * 1000L
        val etaStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(etaMillis))

        // Dynamic zoom scale for mini-map: zoom out slightly when off-route so rejoin point stays visible
        val viewportHalfWidthMeters = when {
            isOffRoute -> (distFromRouteM * 1.45).coerceIn(160.0, 420.0)
            nextTurnMeters < 140 -> 130.0
            (speedKmh ?: 0) >= 55 -> 260.0
            else -> 185.0
        }

        val projectedPoints = projectHeadingUpMiniMap(
            polyline = poly,
            centerIndex = idx,
            vehicle = anchorPos,
            headingDeg = heading,
            halfWidthMeters = viewportHalfWidthMeters
        )
        val projectedSideRoads = projectNearbySideRoads(
            sideRoads = route.sideRoads,
            vehicle = anchorPos,
            headingDeg = heading,
            halfWidthMeters = viewportHalfWidthMeters
        )
        val turnMiniPt = projectPointHeadingUp(
            origin = anchorPos,
            target = nextStep.location,
            headingDeg = heading,
            halfWidthMeters = viewportHalfWidthMeters
        )
        val rejoinMiniPt = if (isOffRoute) {
            projectPointHeadingUp(
                origin = anchorPos,
                target = snappedPos,
                headingDeg = heading,
                halfWidthMeters = viewportHalfWidthMeters
            )
        } else {
            null
        }

        val effectiveManeuver = when {
            isOffRoute -> {
                val bearingToRoute = bearingDegrees(vehiclePos, snappedPos)
                val delta = ((bearingToRoute - heading + 540f) % 360f) - 180f
                when {
                    kotlin.math.abs(delta) >= 125f -> ManeuverType.UTURN_LEFT
                    delta < -28f -> ManeuverType.TURN_LEFT
                    delta > 28f -> ManeuverType.TURN_RIGHT
                    else -> ManeuverType.STRAIGHT
                }
            }
            remainingM <= 25.0 -> ManeuverType.ARRIVE
            else -> nextStep.maneuver
        }

        val effectiveStreet = if (isOffRoute) {
            val targetName = nextStep.streetName.ifBlank { route.destinationName }
            "Quay lại tuyến · $targetName"
        } else {
            nextStep.streetName.ifBlank { route.destinationName }
        }
        val effectiveInstruction = if (isOffRoute) {
            "Lệch tuyến ${GoogleMapsNotificationParser.formatMeters(nextTurnMeters)} — quay lại ngã rẽ"
        } else {
            nextStep.instruction
        }

        return NavigationState(
            isNavigating = true,
            isOsmMode = true,
            isOffRoute = isOffRoute,
            maneuver = effectiveManeuver,
            roundaboutExit = if (isOffRoute) null else nextStep.roundaboutExit,
            nextTurnDistance = GoogleMapsNotificationParser.formatMeters(nextTurnMeters),
            nextTurnDistanceMeters = nextTurnMeters,
            instruction = effectiveInstruction,
            streetName = effectiveStreet,
            destinationName = route.destinationName,
            remainingDistance = GoogleMapsNotificationParser.formatMeters(effectiveRemainingM.roundToInt()),
            remainingDistanceMeters = effectiveRemainingM.roundToInt(),
            initialTotalDistanceMeters = totalM.roundToInt(),
            traveledDistance = GoogleMapsNotificationParser.formatMeters(traveledM.roundToInt()),
            traveledDistanceMeters = traveledM.roundToInt(),
            progressPercent = progressPct,
            remainingTime = GoogleMapsNotificationParser.formatDurationSeconds(remainingDurationSec),
            eta = etaStr,
            speedKmh = speedKmh,
            miniMapPolyline = projectedPoints,
            miniMapSideRoads = projectedSideRoads,
            miniMapTurnPoint = if (isOffRoute) rejoinMiniPt else turnMiniPt,
            miniMapRejoinPoint = rejoinMiniPt,
            miniMapScaleMeters = (viewportHalfWidthMeters * 2.0).roundToInt(),
            vehiclePosition = anchorPos,
            vehicleHeadingDeg = heading,
            isSimulation = isSimulation,
            updatedAtMillis = nowMillis
        )
    }

    fun projectPointHeadingUp(
        origin: GeoPoint,
        target: GeoPoint,
        headingDeg: Float,
        halfWidthMeters: Double
    ): MiniMapPoint {
        val cosLat = cos(Math.toRadians(origin.lat)).coerceAtLeast(0.1)
        val dxEast = (target.lon - origin.lon) * 111_320.0 * cosLat
        val dyNorth = (target.lat - origin.lat) * 110_540.0

        val rad = Math.toRadians(headingDeg.toDouble())
        // Rotate by -heading so vehicle's forward vector aligns with +Y (screen UP)
        val localRight = dxEast * cos(rad) - dyNorth * sin(rad)
        val localForward = dxEast * sin(rad) + dyNorth * cos(rad)

        val normX = VEHICLE_ANCHOR_X + (localRight / (halfWidthMeters * 2.0)).toFloat()
        val normY = VEHICLE_ANCHOR_Y - (localForward / (halfWidthMeters * 2.0)).toFloat()
        return MiniMapPoint(x = normX, y = normY)
    }

    private fun projectNearbySideRoads(
        sideRoads: List<OsmIntersectionBranch>,
        vehicle: GeoPoint,
        headingDeg: Float,
        halfWidthMeters: Double
    ): List<MiniMapSegment> {
        if (sideRoads.isEmpty()) return emptyList()
        val maxSearchMeters = halfWidthMeters * 2.6
        return sideRoads
            .asSequence()
            .map { branch -> branch to distanceMeters(vehicle, branch.origin) }
            .filter { (_, dist) -> dist <= maxSearchMeters }
            .sortedBy { (_, dist) -> dist }
            .map { (branch, _) ->
                MiniMapSegment(
                    start = projectPointHeadingUp(vehicle, branch.origin, headingDeg, halfWidthMeters),
                    end = projectPointHeadingUp(vehicle, branch.endPoint, headingDeg, halfWidthMeters)
                )
            }
            .filter { seg ->
                val inRangeX = seg.start.x in -0.35f..1.35f || seg.end.x in -0.35f..1.35f
                val inRangeY = seg.start.y in -0.35f..1.35f || seg.end.y in -0.35f..1.35f
                inRangeX && inRangeY
            }
            .take(12)
            .toList()
    }

    private fun projectHeadingUpMiniMap(
        polyline: List<GeoPoint>,
        centerIndex: Int,
        vehicle: GeoPoint,
        headingDeg: Float,
        halfWidthMeters: Double
    ): List<MiniMapPoint> {
        val raw = mutableListOf<MiniMapPoint>()

        // Walk backward up to ~120m behind the vehicle
        var backDist = 0.0
        var startIdx = centerIndex
        while (startIdx > 0 && backDist < halfWidthMeters * 0.9) {
            backDist += distanceMeters(polyline[startIdx], polyline[startIdx - 1])
            startIdx--
        }

        // Walk forward up to ~2.4x halfWidthMeters ahead of vehicle
        var fwdDist = 0.0
        var endIdx = centerIndex
        while (endIdx < polyline.lastIndex && fwdDist < halfWidthMeters * 2.4) {
            fwdDist += distanceMeters(polyline[endIdx], polyline[endIdx + 1])
            endIdx++
        }

        for (i in startIdx..endIdx) {
            raw.add(projectPointHeadingUp(vehicle, polyline[i], headingDeg, halfWidthMeters))
        }

        return simplifyNormalizedPolyline(raw, maxPoints = 18)
    }

    private fun simplifyNormalizedPolyline(
        points: List<MiniMapPoint>,
        maxPoints: Int
    ): List<MiniMapPoint> {
        if (points.size <= maxPoints) return points
        val result = ArrayList<MiniMapPoint>(maxPoints)
        result.add(points.first())
        val step = (points.size - 1).toDouble() / (maxPoints - 1).toDouble()
        for (i in 1 until maxPoints - 1) {
            val idx = (i * step).roundToInt().coerceIn(1, points.lastIndex - 1)
            result.add(points[idx])
        }
        result.add(points.last())
        return result
    }

    /**
     * Built-in realistic demo OSM route including real-looking non-route intersection branches
     * (3-way forks, 4-way crossroads, roundabout exits) for testing TFT Demo Mode.
     */
    fun buildDefaultDemoRoute(): OsmRoute {
        val rawWaypoints = listOf(
            GeoPoint(10.7798, 106.6990), // Nha tho Duc Ba
            GeoPoint(10.7784, 106.7002),
            GeoPoint(10.7769, 106.7014), // Le Loi / Dong Khoi crossroads
            GeoPoint(10.7754, 106.7026), // Turn right onto Nguyen Hue
            GeoPoint(10.7741, 106.7012),
            GeoPoint(10.7729, 106.6998),
            GeoPoint(10.7720, 106.6982), // Cho Ben Thanh roundabout
            GeoPoint(10.7725, 106.7005), // Turn left toward Ton Duc Thang
            GeoPoint(10.7736, 106.7035),
            GeoPoint(10.7748, 106.7062), // Ben Bach Dang
            GeoPoint(10.7772, 106.7072), // Slight left along riverfront
            GeoPoint(10.7802, 106.7082)  // Cau Ba Son / Thu Thiem
        )

        // Subdivide into smooth dense polyline (~25m intervals)
        val polyline = mutableListOf<GeoPoint>()
        for (i in 0 until rawWaypoints.lastIndex) {
            val a = rawWaypoints[i]
            val b = rawWaypoints[i + 1]
            val segDist = distanceMeters(a, b)
            val subdivisions = (segDist / 28.0).roundToInt().coerceIn(2, 12)
            for (k in 0 until subdivisions) {
                val t = k.toDouble() / subdivisions.toDouble()
                polyline.add(
                    GeoPoint(
                        lat = a.lat + (b.lat - a.lat) * t,
                        lon = a.lon + (b.lon - a.lon) * t
                    )
                )
            }
        }
        polyline.add(rawWaypoints.last())

        // Build realistic non-route side roads at key intersections along the demo route
        val demoSideRoads = mutableListOf<OsmIntersectionBranch>()
        fun addBranch(junction: GeoPoint, bearingDeg: Double, lengthM: Double = 85.0) {
            demoSideRoads.add(
                OsmIntersectionBranch(
                    origin = junction,
                    endPoint = destinationPoint(junction, bearingDeg, lengthM)
                )
            )
        }
        // Crossroads at Dong Khoi / Le Thanh Ton (two cross branches left & right)
        addBranch(rawWaypoints[2], 50.0)
        addBranch(rawWaypoints[2], 230.0)
        // Junction where route turns right onto Nguyen Hue: straight ahead & left branch NOT taken
        addBranch(rawWaypoints[3], 140.0)
        addBranch(rawWaypoints[3], 50.0)
        // Mid-street T-junction along Nguyen Hue
        addBranch(rawWaypoints[4], 135.0)
        addBranch(rawWaypoints[4], 315.0)
        // Roundabout Quach Thi Trang (3 extra exits not taken)
        addBranch(rawWaypoints[6], 250.0)
        addBranch(rawWaypoints[6], 335.0)
        addBranch(rawWaypoints[6], 185.0)
        // Fork at Ton Duc Thang
        addBranch(rawWaypoints[7], 165.0)
        addBranch(rawWaypoints[8], 340.0)
        // Ben Bach Dang junction (road continuing straight right toward pier)
        addBranch(rawWaypoints[9], 95.0)
        addBranch(rawWaypoints[9], 290.0)

        val stepAnchors = listOf(
            Triple(0, ManeuverType.STRAIGHT, "Đường Đồng Khởi"),
            Triple(findNearestPolylineIndex(polyline, rawWaypoints[3]), ManeuverType.TURN_RIGHT, "Đường Nguyễn Huệ"),
            Triple(findNearestPolylineIndex(polyline, rawWaypoints[6]), ManeuverType.ROUNDABOUT, "Vòng xoay Quách Thị Trang"),
            Triple(findNearestPolylineIndex(polyline, rawWaypoints[7]), ManeuverType.TURN_LEFT, "Đường Tôn Đức Thắng"),
            Triple(findNearestPolylineIndex(polyline, rawWaypoints[9]), ManeuverType.SLIGHT_LEFT, "Công viên Bến Bạch Đằng"),
            Triple(polyline.lastIndex, ManeuverType.ARRIVE, "Cầu Ba Son")
        )

        var totalDist = 0.0
        for (i in 0 until polyline.lastIndex) {
            totalDist += distanceMeters(polyline[i], polyline[i + 1])
        }

        val steps = stepAnchors.map { (pIdx, mType, street) ->
            OsmRouteStep(
                maneuver = mType,
                roundaboutExit = if (mType == ManeuverType.ROUNDABOUT) 2 else null,
                instruction = if (mType == ManeuverType.ARRIVE) "Đã đến $street" else "${mType.labelVi} vào $street",
                streetName = street,
                distanceMeters = 350,
                durationSeconds = 45,
                location = polyline[pIdx.coerceIn(0, polyline.lastIndex)],
                polylineIndex = pIdx.coerceIn(0, polyline.lastIndex)
            )
        }

        return OsmRoute(
            origin = polyline.first(),
            destination = polyline.last(),
            destinationName = "Cầu Ba Son, TP.HCM",
            polyline = polyline,
            steps = steps,
            totalDistanceMeters = totalDist.roundToInt(),
            totalDurationSeconds = (totalDist / 8.5).roundToInt().coerceAtLeast(180),
            sideRoads = demoSideRoads
        )
    }

    fun isPointNearPolyline(polyline: List<GeoPoint>, pos: GeoPoint, thresholdMeters: Double = 90.0): Boolean {
        if (polyline.isEmpty()) return false
        val idx = findNearestPolylineIndex(polyline, pos)
        return distanceMeters(polyline[idx], pos) <= thresholdMeters
    }

    fun interpolateSpeedDemo(index: Int, total: Int): Int {
        if (total <= 1) return 30
        val ratio = index.toDouble() / total.toDouble()
        return when {
            ratio > 0.94 -> 12
            ratio < 0.08 -> 24
            else -> (30 + (10 * sin(ratio * Math.PI * 3.0))).roundToInt().coerceIn(18, 46)
        }
    }
}
