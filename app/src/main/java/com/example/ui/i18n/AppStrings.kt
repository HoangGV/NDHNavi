package com.example.ui.i18n

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.model.AppLanguage

@Immutable
data class AppStrings(
    val language: AppLanguage,
    // Navigation tabs
    val tabHome: String,
    val tabSettings: String,

    // Top bar status
    val statusBleConnected: String,
    val statusDemo: String,
    val statusStandby: String,

    // Snackbars
    val snackNeedBlePermission: String,
    val snackNeedLocationPermission: String,
    val snackOpenNotificationSettingsHelp: String,
    val snackFirmwareCopied: String,

    // Home Screen — Landscape TFT & Map Telemetry
    val tftSpecLabel: String,
    val tftBadgeLive: String,
    val tftBadgeDemo: String,
    val tftBadgeStandby: String,
    val tftWaitingMaps: String,
    val tftWaitingBle: String,
    val tftSpeedUnit: String,
    val tftColSpeed: String,
    val tftColRemaining: String,
    val tftColTime: String,

    val sectionDirection: String,
    val sectionTelemetry: String,
    val homeIdleTitle: String,
    val homeIdleHint: String,
    val roundAboutExitLabel: (Int) -> String,

    val metricSpeed: String,
    val metricRemainingDist: String,
    val metricTravelTime: String,
    val metricEta: String,
    val metricNextTurn: String,
    val metricTraveled: String,
    val metricProgress: String,
    val metricClock: String,

    // Settings Screen Sections
    val settingsSectionMap: String,
    val settingsSectionBle: String,
    val settingsSectionDemo: String,
    val settingsSectionSpeed: String,
    val settingsSectionGeneral: String,

    // Connect Map
    val mapsNotifTitle: String,
    val mapsNotifActive: String,
    val mapsNotifReady: String,
    val mapsNotifOff: String,
    val btnOpenSettings: String,
    val btnManage: String,
    val stripDiacriticsTitle: String,
    val stripDiacriticsSub: String,

    // Bluetooth BLE
    val needBlePermTitle: String,
    val needBlePermBody: String,
    val bleOffTitle: String,
    val bleOffBody: String,
    val btnGrantPerm: String,
    val btnTurnOnNow: String,
    val bleDisconnectedTitle: String,
    val bleConnectingTo: (String) -> String,
    val bleScanningFound: (Int) -> String,
    val bleErrorTitle: String,
    val bleConnectedSignal: (Int, Int) -> String,
    val bleSelectHint: String,
    val btnDisconnect: String,
    val btnReconnectLast: (String) -> String,
    val btnStopScan: String,
    val btnScanBle: String,
    val chipEspOnly: String,
    val noDevicesTitle: String,
    val noDevicesBody: String,
    val btnConnected: String,
    val btnConnect: String,
    val autoReconnectTitle: String,
    val autoReconnectSub: String,
    val btnFirmwareCode: String,
    val firmwareDialogTitle: String,
    val firmwareDialogSubtitle: String,
    val btnCopyCode: String,
    val btnClose: String,

    // Demo Mode
    val demoModeTitle: String,
    val demoModeSub: String,
    val btnNextManeuver: String,
    val btnResetOdometer: String,

    // GPS Speed
    val gpsSpeedTitle: String,
    val gpsSpeedSubGranted: String,
    val gpsSpeedSubNeedPerm: String,

    // Language & Appearance
    val languageTitle: String,
    val darkModeTitle: String,
    val darkModeSub: String
)

fun stringsFor(language: AppLanguage): AppStrings = when (language) {
    AppLanguage.VIETNAMESE -> VietnameseStrings
    AppLanguage.ENGLISH -> EnglishStrings
}

val LocalAppStrings = staticCompositionLocalOf { VietnameseStrings }

private val VietnameseStrings = AppStrings(
    language = AppLanguage.VIETNAMESE,
    tabHome = "Trang chủ",
    tabSettings = "Cài đặt",

    statusBleConnected = "BLE",
    statusDemo = "DEMO",
    statusStandby = "CHỜ",

    snackNeedBlePermission = "Cần cấp quyền Bluetooth BLE để kết nối ESP32-C3",
    snackNeedLocationPermission = "Cần cấp quyền vị trí để đọc tốc độ di chuyển GPS",
    snackOpenNotificationSettingsHelp = "Mở Cài đặt → Quyền truy cập thông báo → Bật NDH Navi",
    snackFirmwareCopied = "Đã sao chép mã nguồn ESP32-C3 ST7735S",

    tftSpecLabel = "TFT 1.8\" ST7735S · 160×128 NGANG",
    tftBadgeLive = "TRỰC TIẾP",
    tftBadgeDemo = "DEMO",
    tftBadgeStandby = "CHỜ",
    tftWaitingMaps = "Đang chờ Google Maps...",
    tftWaitingBle = "Đang chờ kết nối BLE...",
    tftSpeedUnit = "km/h",
    tftColSpeed = "TỐC ĐỘ",
    tftColRemaining = "CÒN LẠI",
    tftColTime = "THỜI GIAN",

    sectionDirection = "HƯỚNG DI CHUYỂN",
    sectionTelemetry = "THÔNG SỐ HÀNH TRÌNH",
    homeIdleTitle = "Sẵn sàng dẫn đường",
    homeIdleHint = "Bắt đầu chỉ đường trên Google Maps hoặc bật chế độ Demo trong Cài đặt.",
    roundAboutExitLabel = { exit -> "Lối ra thứ $exit" },

    metricSpeed = "Tốc độ",
    metricRemainingDist = "Quãng đường còn lại",
    metricTravelTime = "Thời gian di chuyển",
    metricEta = "Dự kiến đến",
    metricNextTurn = "Ngã rẽ tiếp theo",
    metricTraveled = "Đã di chuyển",
    metricProgress = "Tiến độ lộ trình",
    metricClock = "Giờ hiện tại",

    settingsSectionMap = "KẾT NỐI GOOGLE MAPS",
    settingsSectionBle = "BLUETOOTH BLE · ESP32-C3 SUPERMINI",
    settingsSectionDemo = "CHẾ ĐỘ DEMO MÀN HÌNH TFT",
    settingsSectionSpeed = "ĐỌC TỐC ĐỘ DI CHUYỂN",
    settingsSectionGeneral = "NGÔN NGỮ & GIAO DIỆN",

    mapsNotifTitle = "Đọc thông báo dẫn đường",
    mapsNotifActive = "Đang lắng nghe Google Maps",
    mapsNotifReady = "Đã cấp quyền · Chờ Google Maps",
    mapsNotifOff = "Chưa cấp quyền truy cập thông báo",
    btnOpenSettings = "Cấp quyền",
    btnManage = "Quản lý",
    stripDiacriticsTitle = "Hiển thị không dấu trên TFT",
    stripDiacriticsSub = "Tránh lỗi phông chữ ASCII trên màn ST7735S",

    needBlePermTitle = "Cần quyền Bluetooth BLE",
    needBlePermBody = "Cấp quyền quét và kết nối để tìm ESP32-C3 SuperMini.",
    bleOffTitle = "Bluetooth đang tắt",
    bleOffBody = "Bật Bluetooth trên điện thoại để kết nối mạch ESP32-C3.",
    btnGrantPerm = "Cấp quyền",
    btnTurnOnNow = "Bật ngay",
    bleDisconnectedTitle = "Chưa kết nối ESP32-C3",
    bleConnectingTo = { name -> "Đang kết nối $name..." },
    bleScanningFound = { count -> "Đang quét BLE ($count thiết bị)..." },
    bleErrorTitle = "Lỗi kết nối BLE",
    bleConnectedSignal = { rssi, mtu ->
        val quality = when {
            rssi >= -65 -> "Mạnh"
            rssi >= -80 -> "Ổn định"
            else -> "Yếu"
        }
        "Đã kết nối · $quality ($rssi dBm) · MTU $mtu"
    },
    bleSelectHint = "Quét BLE (Nordic UART) để ghép nối ESP32-C3",
    btnDisconnect = "Ngắt",
    btnReconnectLast = { dev -> "Kết nối lại $dev" },
    btnStopScan = "Dừng quét",
    btnScanBle = "Quét thiết bị BLE",
    chipEspOnly = "Chỉ ESP32 / HUD",
    noDevicesTitle = "Chưa tìm thấy thiết bị BLE",
    noDevicesBody = "Cấp nguồn ESP32-C3 SuperMini rồi bấm Quét thiết bị BLE.",
    btnConnected = "Đã nối",
    btnConnect = "Kết nối",
    autoReconnectTitle = "Tự động kết nối lại BLE",
    autoReconnectSub = "Tự nối lại khi mất tín hiệu tạm thời",
    btnFirmwareCode = "Mã Arduino ESP32-C3 + ST7735S",
    firmwareDialogTitle = "ESP32-C3 SuperMini + TFT ST7735S",
    firmwareDialogSubtitle = "Cấu hình ngang 160×128 (RGB 65K) · SPI + BLE UART",
    btnCopyCode = "Sao chép mã",
    btnClose = "Đóng",

    demoModeTitle = "Mô phỏng hoạt động màn hình TFT",
    demoModeSub = "Tự động chạy lộ trình mẫu lên màn TFT 160×128 & truyền BLE",
    btnNextManeuver = "Ngã rẽ tiếp",
    btnResetOdometer = "Đặt lại quãng đường",

    gpsSpeedTitle = "Đo tốc độ di chuyển (GPS)",
    gpsSpeedSubGranted = "Hiển thị tốc độ thực (km/h) trên Trang chủ & TFT",
    gpsSpeedSubNeedPerm = "Bật để cấp quyền vị trí đo tốc độ km/h",

    languageTitle = "Ngôn ngữ",
    darkModeTitle = "Chế độ tối (Dark Mode)",
    darkModeSub = "Chuyển đổi giữa giao diện Sáng và Tối"
)

private val EnglishStrings = AppStrings(
    language = AppLanguage.ENGLISH,
    tabHome = "Home",
    tabSettings = "Settings",

    statusBleConnected = "BLE",
    statusDemo = "DEMO",
    statusStandby = "IDLE",

    snackNeedBlePermission = "Bluetooth BLE permission is required to connect to ESP32-C3",
    snackNeedLocationPermission = "Location permission is required to read live GPS speed",
    snackOpenNotificationSettingsHelp = "Open Settings → Notification access → Enable NDH Navi",
    snackFirmwareCopied = "Copied ESP32-C3 ST7735S firmware sketch",

    tftSpecLabel = "TFT 1.8\" ST7735S · 160×128 LANDSCAPE",
    tftBadgeLive = "LIVE",
    tftBadgeDemo = "DEMO",
    tftBadgeStandby = "STANDBY",
    tftWaitingMaps = "Waiting for Google Maps...",
    tftWaitingBle = "Waiting for BLE link...",
    tftSpeedUnit = "km/h",
    tftColSpeed = "SPEED",
    tftColRemaining = "LEFT",
    tftColTime = "TIME",

    sectionDirection = "DIRECTION",
    sectionTelemetry = "TRIP TELEMETRY",
    homeIdleTitle = "Ready to navigate",
    homeIdleHint = "Start turn-by-turn navigation in Google Maps or enable Demo Mode in Settings.",
    roundAboutExitLabel = { exit -> "Exit #$exit" },

    metricSpeed = "Speed",
    metricRemainingDist = "Remaining distance",
    metricTravelTime = "Travel time",
    metricEta = "Estimated arrival",
    metricNextTurn = "Next turn",
    metricTraveled = "Distance traveled",
    metricProgress = "Route progress",
    metricClock = "Current time",

    settingsSectionMap = "GOOGLE MAPS CONNECTION",
    settingsSectionBle = "BLUETOOTH BLE · ESP32-C3 SUPERMINI",
    settingsSectionDemo = "TFT DISPLAY DEMO MODE",
    settingsSectionSpeed = "SPEED READING",
    settingsSectionGeneral = "LANGUAGE & APPEARANCE",

    mapsNotifTitle = "Read Google Maps notifications",
    mapsNotifActive = "Listening to Google Maps",
    mapsNotifReady = "Granted · Waiting for route",
    mapsNotifOff = "Notification access disabled",
    btnOpenSettings = "Enable",
    btnManage = "Manage",
    stripDiacriticsTitle = "ASCII text on TFT",
    stripDiacriticsSub = "Removes accents for built-in ST7735S bitmap fonts",

    needBlePermTitle = "Bluetooth BLE permission needed",
    needBlePermBody = "Grant scan and connect permissions to pair ESP32-C3 SuperMini.",
    bleOffTitle = "Bluetooth is turned off",
    bleOffBody = "Turn on Bluetooth to connect your ESP32-C3 display.",
    btnGrantPerm = "Grant",
    btnTurnOnNow = "Turn On",
    bleDisconnectedTitle = "ESP32-C3 not connected",
    bleConnectingTo = { name -> "Connecting to $name..." },
    bleScanningFound = { count -> "Scanning BLE ($count found)..." },
    bleErrorTitle = "BLE connection error",
    bleConnectedSignal = { rssi, mtu ->
        val quality = when {
            rssi >= -65 -> "Strong"
            rssi >= -80 -> "Good"
            else -> "Weak"
        }
        "Connected · $quality ($rssi dBm) · MTU $mtu"
    },
    bleSelectHint = "Scan BLE (Nordic UART) to pair ESP32-C3",
    btnDisconnect = "Disconnect",
    btnReconnectLast = { dev -> "Reconnect $dev" },
    btnStopScan = "Stop Scan",
    btnScanBle = "Scan BLE Devices",
    chipEspOnly = "ESP32 / HUD only",
    noDevicesTitle = "No BLE devices found",
    noDevicesBody = "Power on your ESP32-C3 SuperMini and tap Scan BLE Devices.",
    btnConnected = "Connected",
    btnConnect = "Connect",
    autoReconnectTitle = "Auto-reconnect BLE",
    autoReconnectSub = "Automatically restores connection after brief drops",
    btnFirmwareCode = "ESP32-C3 + ST7735S Arduino Code",
    firmwareDialogTitle = "ESP32-C3 SuperMini + TFT ST7735S",
    firmwareDialogSubtitle = "Landscape 160×128 (RGB 65K) · SPI + BLE UART",
    btnCopyCode = "Copy Sketch",
    btnClose = "Close",

    demoModeTitle = "TFT Display Demo Mode",
    demoModeSub = "Simulates a live route on the 160×128 TFT & streams over BLE",
    btnNextManeuver = "Next Turn",
    btnResetOdometer = "Reset Distance",

    gpsSpeedTitle = "GPS Speedometer (km/h)",
    gpsSpeedSubGranted = "Shows real-time speed on Home & TFT display",
    gpsSpeedSubNeedPerm = "Enable to request location permission for speed",

    languageTitle = "Language",
    darkModeTitle = "Dark Mode",
    darkModeSub = "Switch between Light and Dark editorial themes"
)
