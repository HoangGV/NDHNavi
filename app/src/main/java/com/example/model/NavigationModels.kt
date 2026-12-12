package com.example.model

enum class AppLanguage(val code: String, val shortLabel: String, val nativeLabel: String) {
    VIETNAMESE("vi", "VI", "Tiếng Việt"),
    ENGLISH("en", "EN", "English")
}

enum class NavigationSourceMode {
    /** Built-in free OSM routing with heading-up mini-map on vertical 128x160 TFT (Default) */
    OSM_MINIMAP,
    /** Reads Google Maps turn-by-turn notifications and renders landscape 160x128 TFT */
    GOOGLE_MAPS
}

enum class ManeuverType(val code: String, val labelVi: String, val labelEn: String) {
    STRAIGHT("ST", "Đi thẳng", "Continue straight"),
    TURN_LEFT("TL", "Rẽ trái", "Turn left"),
    TURN_RIGHT("TR", "Rẽ phải", "Turn right"),
    SLIGHT_LEFT("SL", "Chếch trái", "Slight left"),
    SLIGHT_RIGHT("SR", "Chếch phải", "Slight right"),
    SHARP_LEFT("HL", "Quẹo gắt trái", "Sharp left"),
    SHARP_RIGHT("HR", "Quẹo gắt phải", "Sharp right"),
    UTURN_LEFT("UL", "Quay đầu trái", "U-turn left"),
    UTURN_RIGHT("UR", "Quay đầu phải", "U-turn right"),
    ROUNDABOUT("RB", "Vào vòng xuyến", "Enter roundabout"),
    MERGE("MG", "Nhập làn", "Merge"),
    KEEP_LEFT("KL", "Đi làn trái", "Keep left"),
    KEEP_RIGHT("KR", "Đi làn phải", "Keep right"),
    FERRY("FR", "Đi phà", "Take ferry"),
    ARRIVE("AR", "Đã đến nơi", "Arrived"),
    UNKNOWN("UN", "Đang dẫn đường", "Navigating");

    fun label(language: AppLanguage): String =
        if (language == AppLanguage.VIETNAMESE) labelVi else labelEn
}

enum class PacketFormat(val label: String, val description: String) {
    PIPE("Pipe (NAV|...)", "Nhẹ, tối ưu cho ESP32-C3 SuperMini"),
    JSON("JSON ({...})", "Dễ đọc, dùng ArduinoJson trên ESP32-C3")
}

data class GeoPoint(
    val lat: Double,
    val lon: Double
)

data class PlaceSearchResult(
    val displayName: String,
    val shortName: String,
    val subtitle: String,
    val point: GeoPoint
)

data class OsmRouteStep(
    val maneuver: ManeuverType,
    val roundaboutExit: Int? = null,
    val instruction: String,
    val streetName: String,
    val distanceMeters: Int,
    val durationSeconds: Int,
    val location: GeoPoint,
    val polylineIndex: Int
)

data class OsmIntersectionBranch(
    val origin: GeoPoint,
    val endPoint: GeoPoint
)

data class OsmRoute(
    val origin: GeoPoint,
    val destination: GeoPoint,
    val destinationName: String,
    val polyline: List<GeoPoint>,
    val steps: List<OsmRouteStep>,
    val totalDistanceMeters: Int,
    val totalDurationSeconds: Int,
    val sideRoads: List<OsmIntersectionBranch> = emptyList()
)

/**
 * Normalized point in the heading-up TFT mini-map viewport (x in 0..1, y in 0..1).
 * Vehicle is anchored at (0.50f, 0.72f) heading straight UP.
 */
data class MiniMapPoint(
    val x: Float,
    val y: Float
)

data class MiniMapSegment(
    val start: MiniMapPoint,
    val end: MiniMapPoint
)

data class SavedOfflineRoute(
    val id: String,
    val title: String,
    val route: OsmRoute,
    val tileCount: Int,
    val sizeBytes: Long,
    val savedAtMillis: Long
)

data class NavigationState(
    val isNavigating: Boolean = false,
    val isOsmMode: Boolean = false,
    val isOffRoute: Boolean = false,
    val maneuver: ManeuverType = ManeuverType.UNKNOWN,
    val roundaboutExit: Int? = null,
    val nextTurnDistance: String = "--",
    val nextTurnDistanceMeters: Int? = null,
    val instruction: String = "",
    val streetName: String = "",
    val destinationName: String = "",
    val remainingDistance: String = "--",
    val remainingDistanceMeters: Int? = null,
    val initialTotalDistanceMeters: Int? = null,
    val traveledDistance: String = "0 m",
    val traveledDistanceMeters: Int = 0,
    val progressPercent: Int = 0,
    val remainingTime: String = "--",
    val eta: String = "--:--",
    val speedKmh: Int? = null,
    val miniMapPolyline: List<MiniMapPoint> = emptyList(),
    val miniMapSideRoads: List<MiniMapSegment> = emptyList(),
    val miniMapTurnPoint: MiniMapPoint? = null,
    val miniMapRejoinPoint: MiniMapPoint? = null,
    val miniMapScaleMeters: Int = 250,
    val vehiclePosition: GeoPoint? = null,
    val vehicleHeadingDeg: Float = 0f,
    val sourcePackage: String = "",
    val rawTitle: String = "",
    val rawText: String = "",
    val rawSubText: String = "",
    val isSimulation: Boolean = false,
    val updatedAtMillis: Long = 0L
)

data class HudSettings(
    val language: AppLanguage = AppLanguage.VIETNAMESE,
    val navigationSourceMode: NavigationSourceMode = NavigationSourceMode.OSM_MINIMAP,
    val packetFormat: PacketFormat = PacketFormat.PIPE,
    val stripVietnameseDiacritics: Boolean = true,
    val autoReconnect: Boolean = true,
    val heartbeatSeconds: Int = 2,
    val serviceUuid: String = DEFAULT_SERVICE_UUID,
    val rxCharacteristicUuid: String = DEFAULT_RX_CHAR_UUID,
    val txCharacteristicUuid: String = DEFAULT_TX_CHAR_UUID,
    val lastDeviceAddress: String = "",
    val lastDeviceName: String = "",
    val gpsTelemetryEnabled: Boolean = false,
    val darkTheme: Boolean = false
) {
    val isOsmMiniMapDefault: Boolean
        get() = navigationSourceMode == NavigationSourceMode.OSM_MINIMAP

    companion object {
        const val DEFAULT_SERVICE_UUID = "6E400001-B5A3-F393-E0A9-E50E24DCCA9E"
        const val DEFAULT_RX_CHAR_UUID = "6E400002-B5A3-F393-E0A9-E50E24DCCA9E"
        const val DEFAULT_TX_CHAR_UUID = "6E400003-B5A3-F393-E0A9-E50E24DCCA9E"
    }
}

data class BleDeviceItem(
    val name: String,
    val address: String,
    val rssi: Int,
    val isLikelyEsp32: Boolean,
    val lastSeenMillis: Long = System.currentTimeMillis()
)

sealed class BleConnectionState {
    data object Disconnected : BleConnectionState()
    data class Scanning(val foundCount: Int = 0) : BleConnectionState()
    data class Connecting(val deviceName: String, val address: String) : BleConnectionState()
    data class Connected(
        val deviceName: String,
        val address: String,
        val mtu: Int = 23,
        val rssi: Int = -60
    ) : BleConnectionState()
    data class Error(val message: String) : BleConnectionState()
}

data class TransmissionLogEntry(
    val timestampMillis: Long,
    val direction: String,
    val message: String
)
