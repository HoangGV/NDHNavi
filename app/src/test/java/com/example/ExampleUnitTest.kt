package com.example

import com.example.ble.OledPacketEncoder
import com.example.firmware.Esp32FirmwareGenerator
import com.example.firmware.FirmwareTemplateMode
import com.example.model.AppLanguage
import com.example.model.HudSettings
import com.example.model.ManeuverType
import com.example.model.PacketFormat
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
    fun firmwareSketch_targetsEsp32C3AndSt7735Landscape() {
        val pipeSettings = HudSettings(packetFormat = PacketFormat.PIPE)
        val nimbleSketch = Esp32FirmwareGenerator.generateSketch(
            pipeSettings,
            FirmwareTemplateMode.ST7735_NIMBLE
        )
        assertTrue(nimbleSketch.contains("Adafruit_ST7735.h"))
        assertTrue(nimbleSketch.contains("tft.setRotation(1)"))
        assertTrue(nimbleSketch.contains("NimBLEDevice::init(\"NDH_NAVI_C3\")"))
        assertTrue(nimbleSketch.contains(HudSettings.DEFAULT_SERVICE_UUID))
        assertTrue(nimbleSketch.contains("renderTftLandscape()"))

        val jsonSettings = HudSettings(packetFormat = PacketFormat.JSON)
        val bleDeviceSketch = Esp32FirmwareGenerator.generateSketch(
            jsonSettings,
            FirmwareTemplateMode.ST7735_BLEDEVICE
        )
        assertTrue(bleDeviceSketch.contains("BLEDevice::init(\"NDH_NAVI_C3\")"))
        assertTrue(bleDeviceSketch.contains("ArduinoJson.h"))
    }

    @Test
    fun defaultSettings_areLightModeAndVietnamese() {
        val defaults = HudSettings()
        assertFalse(defaults.darkTheme)
        assertEquals(AppLanguage.VIETNAMESE, defaults.language)
        assertEquals("Turn right", ManeuverType.TURN_RIGHT.label(AppLanguage.ENGLISH))
        assertEquals("Rẽ phải", ManeuverType.TURN_RIGHT.label(AppLanguage.VIETNAMESE))
    }
}
