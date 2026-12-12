package com.example.model

enum class AppLanguage(val code: String, val shortLabel: String, val nativeLabel: String) {
    ENGLISH("en", "EN", "English"),
    VIETNAMESE("vi", "VI", "Tiếng Việt")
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
    PIPE("Pipe (NAV|...)", "Nhẹ, không cần thư viện JSON trên ESP32-C3"),
    JSON("JSON ({...})", "Dễ đọc, dùng ArduinoJson trên ESP32-C3")
}

enum class OledPreviewTheme(val label: String) {
    DUAL_YELLOW_CYAN("OLED 2 màu (Vàng / Xanh)"),
    MONO_CYAN("Đơn sắc Xanh Cyan"),
    MONO_WHITE("Đơn sắc Trắng")
}

data class NavigationState(
    val isNavigating: Boolean = false,
    val maneuver: ManeuverType = ManeuverType.UNKNOWN,
    val roundaboutExit: Int? = null,
    val nextTurnDistance: String = "--",
    val nextTurnDistanceMeters: Int? = null,
    val instruction: String = "",
    val streetName: String = "",
    val remainingDistance: String = "--",
    val remainingDistanceMeters: Int? = null,
    val initialTotalDistanceMeters: Int? = null,
    val traveledDistance: String = "0 m",
    val traveledDistanceMeters: Int = 0,
    val progressPercent: Int = 0,
    val remainingTime: String = "--",
    val eta: String = "--:--",
    val speedKmh: Int? = null,
    val sourcePackage: String = "",
    val rawTitle: String = "",
    val rawText: String = "",
    val rawSubText: String = "",
    val isSimulation: Boolean = false,
    val updatedAtMillis: Long = 0L
)

data class HudSettings(
    val language: AppLanguage = AppLanguage.ENGLISH,
    val packetFormat: PacketFormat = PacketFormat.PIPE,
    val stripVietnameseDiacritics: Boolean = true,
    val autoReconnect: Boolean = true,
    val heartbeatSeconds: Int = 3,
    val serviceUuid: String = DEFAULT_SERVICE_UUID,
    val rxCharacteristicUuid: String = DEFAULT_RX_CHAR_UUID,
    val txCharacteristicUuid: String = DEFAULT_TX_CHAR_UUID,
    val lastDeviceAddress: String = "",
    val lastDeviceName: String = "",
    val oledPreviewTheme: OledPreviewTheme = OledPreviewTheme.DUAL_YELLOW_CYAN,
    val gpsTelemetryEnabled: Boolean = false,
    val darkTheme: Boolean = true
) {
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
    val direction: String, // "TX", "MAP", "BLE", "SYS"
    val message: String
)
