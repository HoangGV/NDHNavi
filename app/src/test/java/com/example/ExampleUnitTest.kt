package com.example

import com.example.ble.OledPacketEncoder
import com.example.firmware.Esp32FirmwareGenerator
import com.example.firmware.FirmwareTemplateMode
import com.example.model.AppLanguage
import com.example.model.HudSettings
import com.example.model.ManeuverType
import com.example.model.NavigationSourceMode
import com.example.model.PacketFormat
import com.example.osm.OsmMiniMapProjector
import com.example.parser.GoogleMapsNotificationParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun parseVietnameseMapsNotification_andComputeTraveledDistance() {
        val first = GoogleMapsNotificationParser.parse(
            packageName = GoogleMapsNotificationParser.GOOGLE_MAPS_PACKAGE,
            title = "450 m",
            text = "Rẽ phải vào Đ. Nguyễn Huệ",
            subText = "15 phút (5,0 km) · Đến lúc 14:42"
        )
        assertNotNull(first)
        assertEquals(ManeuverType.TURN_RIGHT, first!!.maneuver)
        assertEquals("450 m", first.nextTurnDistance)
        assertEquals("Đ. Nguyễn Huệ", first.streetName)
        assertEquals("5.0 km", first.remainingDistance)
        assertEquals("14:42", first.eta)
        assertEquals(0, first.traveledDistanceMeters)

        val second = GoogleMapsNotificationParser.parse(
            packageName = GoogleMapsNotificationParser.GOOGLE_MAPS_PACKAGE,
            title = "120 m",
            text = "Vào vòng xuyến, ra ở lối ra thứ 2 vào Lê Lợi",
            subText = "11 phút (3,5 km) · Đến lúc 14:42",
            previousState = first
        )
        assertNotNull(second)
        assertEquals(ManeuverType.ROUNDABOUT, second!!.maneuver)
        assertEquals(2, second.roundaboutExit)
        assertEquals(1500, second.traveledDistanceMeters)
        assertEquals("1.5 km", second.traveledDistance)
        assertEquals(30, second.progressPercent)

        val pipePacket = OledPacketEncoder.encode(
            state = second,
            settings = HudSettings(packetFormat = PacketFormat.PIPE),
            currentTime = "14:35:20"
        )
        assertEquals("NAV|RB|120 m|Le Loi|3.5 km|1.5 km|11m|14:42|30|0|2|14:35:20\n", pipePacket)

        val jsonPacket = OledPacketEncoder.encode(
            state = second,
            settings = HudSettings(packetFormat = PacketFormat.JSON),
            currentTime = "14:35:20"
        )
        assertTrue(jsonPacket.contains("\"m\":\"RB\""))
        assertTrue(jsonPacket.contains("\"rb\":2"))
        assertTrue(jsonPacket.contains("\"clk\":\"14:35:20\""))
    }

    @Test
    fun parseModernGoogleMapsRemoteViewsLines_andDotSeparatedSummary() {
        val parsed = GoogleMapsNotificationParser.parse(
            packageName = GoogleMapsNotificationParser.GOOGLE_MAPS_PACKAGE,
            title = "",
            text = "",
            subText = "",
            bigText = "",
            extraLines = listOf(
                "250 m",
                "Rẽ trái vào Võ Văn Kiệt",
                "12 phút · 3,4 km · 14:42"
            )
        )
        assertNotNull(parsed)
        assertEquals(ManeuverType.TURN_LEFT, parsed!!.maneuver)
        assertEquals("250 m", parsed.nextTurnDistance)
        assertEquals("Võ Văn Kiệt", parsed.streetName)
        assertEquals("3.4 km", parsed.remainingDistance)
        assertEquals("12m", parsed.remainingTime)
        assertEquals("14:42", parsed.eta)
    }

    @Test
    fun parseEnglishMapsNotification_detectsSharpLeftAndArrived() {
        val sharp = GoogleMapsNotificationParser.parse(
            packageName = GoogleMapsNotificationParser.GOOGLE_MAPS_PACKAGE,
            title = "200 m",
            text = "Sharp left onto Pasteur St",
            subText = "6 min (1.8 km) · 15:10 ETA"
        )
        assertNotNull(sharp)
        assertEquals(ManeuverType.SHARP_LEFT, sharp!!.maneuver)
        assertEquals("Pasteur St", sharp.streetName)
        assertEquals("15:10", sharp.eta)

        val arrive = GoogleMapsNotificationParser.parse(
            packageName = GoogleMapsNotificationParser.GOOGLE_MAPS_PACKAGE,
            title = "10 m",
            text = "Your destination is on the right",
            subText = "0 min (0 m)",
            previousState = sharp
        )
        assertNotNull(arrive)
        assertEquals(ManeuverType.ARRIVE, arrive!!.maneuver)
        assertEquals(100, arrive.progressPercent)
    }

    @Test
    fun osmMiniMapProjector_andBleMiniMapPacketEncoding() {
        val route = OsmMiniMapProjector.buildDefaultDemoRoute()
        assertTrue(route.polyline.size >= 10)
        assertTrue(route.sideRoads.isNotEmpty())

        val navState = OsmMiniMapProjector.computeNavigationState(
            route = route,
            vehiclePos = route.polyline[8],
            speedKmh = 35,
            forcedPolylineIndex = 8,
            isSimulation = true
        )
        assertTrue(navState.isNavigating)
        assertTrue(navState.isOsmMode)
        assertTrue(navState.miniMapPolyline.size >= 2)
        assertTrue(navState.miniMapSideRoads.isNotEmpty())
        assertEquals(35, navState.speedKmh)

        val mapPacket = OledPacketEncoder.encodeMiniMapPacket(navState)
        assertNotNull(mapPacket)
        assertTrue(mapPacket!!.startsWith("MAP|"))
        assertTrue(mapPacket.contains("-")) // side road segment x0,y0-x1,y1
        assertTrue(mapPacket.endsWith("\n"))

        assertEquals("ROT|0\n", OledPacketEncoder.encodeOrientationPacket(NavigationSourceMode.OSM_MINIMAP))
        assertEquals("ROT|1\n", OledPacketEncoder.encodeOrientationPacket(NavigationSourceMode.GOOGLE_MAPS))
    }

    @Test
    fun firmwareSketch_supportsBothPortraitOsmMiniMapAndLandscapeGoogleMaps() {
        val pipeSettings = HudSettings(packetFormat = PacketFormat.PIPE)
        val nimbleSketch = Esp32FirmwareGenerator.generateSketch(
            pipeSettings,
            FirmwareTemplateMode.ST7735_NIMBLE
        )
        assertTrue(nimbleSketch.contains("Adafruit_ST7735.h"))
        assertTrue(nimbleSketch.contains("tft.setRotation(0)"))
        assertTrue(nimbleSketch.contains("ROT|"))
        assertTrue(nimbleSketch.contains("MAP|"))
        assertTrue(nimbleSketch.contains("drawClippedLine"))
        assertTrue(nimbleSketch.contains("drawPortraitStreetMarquee"))
        assertTrue(nimbleSketch.contains("GFXcanvas16 streetCanvas"))
        assertTrue(nimbleSketch.contains("#define TFT_DC   1"))
        assertTrue(nimbleSketch.contains("portMUX_TYPE rxMux"))
        assertTrue(nimbleSketch.contains("NDH_NIMBLE_V2"))
        assertTrue(nimbleSketch.contains("updateLandscapeClockOnly()"))
        assertTrue(nimbleSketch.contains("COL_SIDEROAD"))
        assertTrue(nimbleSketch.contains("renderTftPortrait()"))
        assertTrue(nimbleSketch.contains("renderTftLandscape()"))
        assertTrue(nimbleSketch.contains("NimBLEDevice::init(\"NDH_NAVI_C3\")"))
        assertTrue(nimbleSketch.contains(HudSettings.DEFAULT_SERVICE_UUID))

        val jsonSettings = HudSettings(packetFormat = PacketFormat.JSON)
        val bleDeviceSketch = Esp32FirmwareGenerator.generateSketch(
            jsonSettings,
            FirmwareTemplateMode.ST7735_BLEDEVICE
        )
        assertTrue(bleDeviceSketch.contains("BLEDevice::init(\"NDH_NAVI_C3\")"))
        assertTrue(bleDeviceSketch.contains("BLEDevice::setMTU(247)"))
        assertTrue(bleDeviceSketch.contains("ArduinoJson.h"))
    }

    @Test
    fun osmMiniMapProjector_exact10mSimulationStepping() {
        val route = OsmMiniMapProjector.buildDefaultDemoRoute()
        val at100 = OsmMiniMapProjector.computeNavigationState(
            route = route,
            vehiclePos = route.origin,
            forcedDistanceMeters = 100.0,
            speedKmh = 30,
            isSimulation = true
        )
        val at110 = OsmMiniMapProjector.computeNavigationState(
            route = route,
            vehiclePos = route.origin,
            forcedDistanceMeters = 110.0,
            speedKmh = 30,
            isSimulation = true
        )
        assertEquals(100, at100.traveledDistanceMeters)
        assertEquals(110, at110.traveledDistanceMeters)
        assertEquals(10, at100.remainingDistanceMeters!! - at110.remainingDistanceMeters!!)
        val movedM = OsmMiniMapProjector.distanceMeters(at100.vehiclePosition!!, at110.vehiclePosition!!)
        assertTrue("Expected ~10m step, got $movedM", movedM in 9.0..11.0)
    }

    @Test
    fun osmMiniMapProjector_mergesDualCarriagewayRoundaboutBranches() {
        val center = com.example.model.GeoPoint(16.4637, 107.5909)
        // Simulate a 6-way roundabout (spokes every 60 deg), where each 2-way spoke has 2 parallel lanes ~16m apart
        val rawBranches = mutableListOf<com.example.model.OsmIntersectionBranch>()
        for (spoke in 0 until 6) {
            val baseAngle = spoke * 60.0
            val laneAOrigin = OsmMiniMapProjector.destinationPoint(center, baseAngle - 10.0, 22.0)
            val laneBOrigin = OsmMiniMapProjector.destinationPoint(center, baseAngle + 10.0, 22.0)
            rawBranches.add(
                com.example.model.OsmIntersectionBranch(
                    origin = laneAOrigin,
                    endPoint = OsmMiniMapProjector.destinationPoint(laneAOrigin, baseAngle - 4.0, 75.0)
                )
            )
            rawBranches.add(
                com.example.model.OsmIntersectionBranch(
                    origin = laneBOrigin,
                    endPoint = OsmMiniMapProjector.destinationPoint(laneBOrigin, baseAngle + 4.0, 75.0)
                )
            )
        }
        assertEquals(12, rawBranches.size)

        val consolidated = OsmMiniMapProjector.consolidateSideRoads(
            rawBranches = rawBranches,
            routePolyline = emptyList(),
            roundaboutAnchors = listOf(center)
        )
        assertEquals(6, consolidated.size)
    }

    @Test
    fun osmMiniMapProjector_dropsInwardRoundaboutChordsAndCrossingRays() {
        val center = com.example.model.GeoPoint(16.4637, 107.5909)
        val northNode = OsmMiniMapProjector.destinationPoint(center, 0.0, 24.0)
        val eastNode = OsmMiniMapProjector.destinationPoint(center, 90.0, 24.0)

        val validNorthSpoke = com.example.model.OsmIntersectionBranch(
            origin = northNode,
            endPoint = OsmMiniMapProjector.destinationPoint(northNode, 0.0, 75.0)
        )
        // Chord shooting inward across the roundabout center
        val inwardChord = com.example.model.OsmIntersectionBranch(
            origin = eastNode,
            endPoint = OsmMiniMapProjector.destinationPoint(eastNode, 260.0, 75.0)
        )
        // Two rays outside roundabout that cross each other in an X
        val originA = OsmMiniMapProjector.destinationPoint(center, 180.0, 180.0)
        val originB = OsmMiniMapProjector.destinationPoint(originA, 90.0, 20.0)
        val crossA = com.example.model.OsmIntersectionBranch(
            origin = originA,
            endPoint = OsmMiniMapProjector.destinationPoint(originA, 45.0, 70.0)
        )
        val crossB = com.example.model.OsmIntersectionBranch(
            origin = originB,
            endPoint = OsmMiniMapProjector.destinationPoint(originB, 315.0, 70.0)
        )

        val consolidated = OsmMiniMapProjector.consolidateSideRoads(
            rawBranches = listOf(validNorthSpoke, inwardChord, crossA, crossB),
            routePolyline = emptyList(),
            roundaboutAnchors = listOf(center)
        )
        // Expect validNorthSpoke + only ONE of the two crossing rays (inwardChord dropped, crossing pair deduplicated)
        assertEquals(2, consolidated.size)
    }

    @Test
    fun osmMiniMapProjector_mergesDualCarriagewayBoulevardOutsideRoundabout() {
        val junctionSouth = com.example.model.GeoPoint(16.4637, 107.5909)
        // Divided 2-way avenue crossing North-South route: second carriageway 24m north
        val junctionNorth = OsmMiniMapProjector.destinationPoint(junctionSouth, 0.0, 24.0)
        val route = listOf(
            OsmMiniMapProjector.destinationPoint(junctionSouth, 180.0, 80.0),
            junctionSouth,
            junctionNorth,
            OsmMiniMapProjector.destinationPoint(junctionNorth, 0.0, 80.0)
        )

        val rawBranches = listOf(
            // South carriageway West + East
            com.example.model.OsmIntersectionBranch(
                origin = junctionSouth,
                endPoint = OsmMiniMapProjector.destinationPoint(junctionSouth, 270.0, 70.0)
            ),
            com.example.model.OsmIntersectionBranch(
                origin = junctionSouth,
                endPoint = OsmMiniMapProjector.destinationPoint(junctionSouth, 90.0, 70.0)
            ),
            // North carriageway West + East (parallel 24m away)
            com.example.model.OsmIntersectionBranch(
                origin = junctionNorth,
                endPoint = OsmMiniMapProjector.destinationPoint(junctionNorth, 272.0, 70.0)
            ),
            com.example.model.OsmIntersectionBranch(
                origin = junctionNorth,
                endPoint = OsmMiniMapProjector.destinationPoint(junctionNorth, 88.0, 70.0)
            )
        )

        val consolidated = OsmMiniMapProjector.consolidateSideRoads(
            rawBranches = rawBranches,
            routePolyline = route,
            roundaboutAnchors = emptyList()
        )
        // 2 pairs (4 raw branches) of divided boulevard collapse to 2 single gray lines (1 West, 1 East)
        assertEquals(2, consolidated.size)
    }

    @Test
    fun osmMiniMapProjector_detectsOffRouteAndGuidesBackToMissedJunction() {
        val route = OsmMiniMapProjector.buildDefaultDemoRoute()
        val onRoutePoint = route.polyline[8]
        // Shift ~130 meters east of the route polyline (> 45m off-route threshold)
        val offRoutePos = com.example.model.GeoPoint(
            lat = onRoutePoint.lat,
            lon = onRoutePoint.lon + 0.0012
        )

        val state = OsmMiniMapProjector.computeNavigationState(
            route = route,
            vehiclePos = offRoutePos,
            gpsBearingDeg = 0f,
            speedKmh = 25,
            isSimulation = false
        )
        assertTrue(state.isNavigating)
        assertTrue(state.isOffRoute)
        assertNotNull(state.miniMapRejoinPoint)
        assertTrue(state.streetName.contains("Quay lại tuyến"))
        assertEquals("512 KB", com.example.osm.OfflineRouteStore.formatStorageSize(512L * 1024L))
        assertEquals("1.5 MB", com.example.osm.OfflineRouteStore.formatStorageSize(1_572_864L))
    }

    @Test
    fun defaultSettings_areLightModeVietnameseAndOsmMiniMap() {
        val defaults = HudSettings()
        assertFalse(defaults.darkTheme)
        assertEquals(AppLanguage.VIETNAMESE, defaults.language)
        assertEquals(NavigationSourceMode.OSM_MINIMAP, defaults.navigationSourceMode)
        assertTrue(defaults.isOsmMiniMapDefault)
        assertEquals("Turn right", ManeuverType.TURN_RIGHT.label(AppLanguage.ENGLISH))
        assertEquals("Rẽ phải", ManeuverType.TURN_RIGHT.label(AppLanguage.VIETNAMESE))
    }
}
