package com.example.ui.i18n

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.model.AppLanguage
import com.example.model.OledPreviewTheme

@Immutable
data class AppStrings(
    val language: AppLanguage,
    // Navigation tabs & TopBar subtitles
    val tabHud: String,
    val tabBluetooth: String,
    val tabSettings: String,
    val routeSubtitleHud: String,
    val routeSubtitleBluetooth: String,
    val routeSubtitleSettings: String,

    // Snackbars & permission messages
    val snackNeedBlePermission: String,
    val snackNeedLocationPermission: String,
    val snackOpenNotificationSettingsHelp: String,

    // HUD Dashboard
    val mapsActive: String,
    val mapsWaiting: String,
    val mapsEnable: String,
    val bleConnectingShort: String,
    val bleScanningShort: String,
    val bleConnectPrompt: String,
    val notifBannerTitle: String,
    val notifBannerBody: String,
    val btnEnable: String,
    val btnStopDemo: String,
    val btnDemoOled: String,
    val cdNextTurn: String,
    val btnNextStep: String,
    val cdResetDistance: String,
    val summaryEmptyHint: String,
    val statNextTurn: String,
    val statTraveled: String,
    val statRemaining: String,
    val statEtaSpeed: String,

    // OLED Preview
    val oledHeaderSim: String,
    val oledHeaderNav: String,
    val oledHeaderStandby: String,
    val colorDualLabel: String,
    val colorCyanLabel: String,
    val colorWhiteLabel: String,

    // Bluetooth Screen
    val needBlePermTitle: String,
    val bleOffTitle: String,
    val needBlePermBody: String,
    val bleOffBody: String,
    val btnGrantPerm: String,
    val btnTurnOnNow: String,
    val bleConnectingTo: (String) -> String,
    val bleScanningFound: (Int) -> String,
    val bleErrorTitle: String,
    val bleDisconnectedTitle: String,
    val bleConnectedSignal: (Int) -> String,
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
    val bleQuickTipTitle: String,
    val bleQuickTipStep1: String,
    val bleQuickTipStep2: String,

    // Settings Screen
    val settingsLanguageTitle: String,
    val settingsLanguageSubtitle: String,
    val settingsNavGpsTitle: String,
    val mapsNotifSettingTitle: String,
    val permGranted: String,
    val permNotGranted: String,
    val btnCheck: String,
    val btnOpenSettings: String,
    val gpsSpeedTitle: String,
    val gpsSpeedSubGranted: String,
    val gpsSpeedSubNeedPerm: String,
    val settingsDisplayConnTitle: String,
    val autoReconnectTitle: String,
    val autoReconnectSub: String,
    val darkThemeTitle: String,
    val darkThemeSub: String,
    val oledColorThemeTitle: String,

    // Channel Card & Version
    val youtubeChannelButton: (String, String) -> String,
    val appVersionLabel: (String, Int) -> String
) {
    fun oledThemeLabel(theme: OledPreviewTheme): String = when (language) {
        AppLanguage.ENGLISH -> when (theme) {
            OledPreviewTheme.DUAL_YELLOW_CYAN -> "Dual-Color OLED (Yellow / Cyan)"
            OledPreviewTheme.MONO_CYAN -> "Monochrome Cyan"
            OledPreviewTheme.MONO_WHITE -> "Monochrome White"
        }
        AppLanguage.VIETNAMESE -> theme.label
    }
}

fun stringsFor(language: AppLanguage): AppStrings = when (language) {
    AppLanguage.ENGLISH -> EnglishStrings
    AppLanguage.VIETNAMESE -> VietnameseStrings
}

val LocalAppStrings = staticCompositionLocalOf { EnglishStrings }

private val EnglishStrings = AppStrings(
    language = AppLanguage.ENGLISH,
    tabHud = "HUD",
    tabBluetooth = "Bluetooth",
    tabSettings = "Settings",
    routeSubtitleHud = "NAVI-GKT • HUD",
    routeSubtitleBluetooth = "NAVI-GKT • Device",
    routeSubtitleSettings = "NAVI-GKT • Settings",

    snackNeedBlePermission = "Bluetooth permission is required to connect to your HUD screen",
    snackNeedLocationPermission = "Location permission is needed to measure GPS speed",
    snackOpenNotificationSettingsHelp = "Open Settings -> Notification access -> Enable NAVI-GKT",

    mapsActive = "Maps: Active",
    mapsWaiting = "Maps: Ready",
    mapsEnable = "Enable Maps",
    bleConnectingShort = "Connecting...",
    bleScanningShort = "Scanning...",
    bleConnectPrompt = "Connect HUD",
    notifBannerTitle = "Google Maps notification access off",
    notifBannerBody = "Allow NAVI-GKT to read turn-by-turn directions and send them to your display.",
    btnEnable = "Enable",
    btnStopDemo = "Stop Demo",
    btnDemoOled = "Demo OLED",
    cdNextTurn = "Next turn",
    btnNextStep = "Next",
    cdResetDistance = "Reset traveled distance",
    summaryEmptyHint = "Start Google Maps navigation or tap 'Demo OLED'",
    statNextTurn = "Next turn",
    statTraveled = "Traveled",
    statRemaining = "Remaining",
    statEtaSpeed = "ETA / Speed",

    oledHeaderSim = "OLED 128×64 • SIMULATION",
    oledHeaderNav = "OLED 128×64 • NAVIGATING",
    oledHeaderStandby = "OLED 128×64 • STANDBY CLOCK",
    colorDualLabel = "Color: Dual Y/C",
    colorCyanLabel = "Color: Cyan",
    colorWhiteLabel = "Color: White",

    needBlePermTitle = "Bluetooth permission needed",
    bleOffTitle = "Bluetooth is turned off",
    needBlePermBody = "Grant permission to find your NAVI-GKT HUD display.",
    bleOffBody = "Turn on Bluetooth to connect to your HUD display.",
    btnGrantPerm = "Grant",
    btnTurnOnNow = "Turn On",
    bleConnectingTo = { name -> "Connecting to $name..." },
    bleScanningFound = { count -> "Scanning nearby ($count)..." },
    bleErrorTitle = "Connection error",
    bleDisconnectedTitle = "HUD display disconnected",
    bleConnectedSignal = { rssi ->
        val quality = when {
            rssi >= -65 -> "Strong"
            rssi >= -80 -> "Good"
            else -> "Weak"
        }
        "Connected • $quality signal ($rssi dBm)"
    },
    bleSelectHint = "Tap Scan below to connect your HUD display",
    btnDisconnect = "Disconnect",
    btnReconnectLast = { dev -> "Reconnect $dev" },
    btnStopScan = "Stop Scan",
    btnScanBle = "Scan Devices",
    chipEspOnly = "HUD only",
    noDevicesTitle = "No HUD devices found yet",
    noDevicesBody = "Turn on your HUD display and tap 'Scan Devices'.",
    btnConnected = "Connected",
    btnConnect = "Connect",
    bleQuickTipTitle = "Quick Connection Guide",
    bleQuickTipStep1 = "1. Power on your NAVI-GKT / ESP32_MAP display.",
    bleQuickTipStep2 = "2. Tap 'Scan Devices' and select your display from the list.",

    settingsLanguageTitle = "Language / Ngôn ngữ",
    settingsLanguageSubtitle = "Choose display language for the app",
    settingsNavGpsTitle = "Navigation & GPS Speed",
    mapsNotifSettingTitle = "Read Google Maps notifications",
    permGranted = "Enabled",
    permNotGranted = "Not enabled",
    btnCheck = "Check",
    btnOpenSettings = "Open Settings",
    gpsSpeedTitle = "GPS Speedometer (km/h)",
    gpsSpeedSubGranted = "Shows real-time speed on the HUD screen",
    gpsSpeedSubNeedPerm = "Enable to grant location permission for speed",
    settingsDisplayConnTitle = "Display & Connection",
    autoReconnectTitle = "Auto-reconnect HUD",
    autoReconnectSub = "Automatically reconnects after brief signal drops",
    darkThemeTitle = "Night Cockpit (Dark Mode)",
    darkThemeSub = "Easier on the eyes during night riding",
    oledColorThemeTitle = "OLED Preview Color",

    youtubeChannelButton = { name, handle -> "YouTube $name ($handle)" },
    appVersionLabel = { versionName, versionCode -> "NAVI-GKT • Version $versionName ($versionCode)" }
)

private val VietnameseStrings = AppStrings(
    language = AppLanguage.VIETNAMESE,
    tabHud = "Màn hình",
    tabBluetooth = "Bluetooth",
    tabSettings = "Cài đặt",
    routeSubtitleHud = "NAVI-GKT • Dẫn đường",
    routeSubtitleBluetooth = "NAVI-GKT • Thiết bị",
    routeSubtitleSettings = "NAVI-GKT • Cài đặt",

    snackNeedBlePermission = "Cần cấp quyền Bluetooth để kết nối màn hình HUD",
    snackNeedLocationPermission = "Chưa cấp quyền vị trí để đo tốc độ GPS",
    snackOpenNotificationSettingsHelp = "Hãy mở Cài đặt -> Quyền truy cập thông báo -> Bật NAVI-GKT",

    mapsActive = "Google Maps: Bật",
    mapsWaiting = "Maps: Chờ",
    mapsEnable = "Bật quyền Maps",
    bleConnectingShort = "Đang nối...",
    bleScanningShort = "Đang quét...",
    bleConnectPrompt = "Kết nối HUD",
    notifBannerTitle = "Chưa bật quyền đọc Google Maps",
    notifBannerBody = "Cho phép NAVI-GKT đọc chỉ đường từ Google Maps để gửi lên màn hình.",
    btnEnable = "Bật",
    btnStopDemo = "Dừng thử",
    btnDemoOled = "Chạy thử OLED",
    cdNextTurn = "Ngã rẽ tiếp",
    btnNextStep = "Bước tiếp",
    cdResetDistance = "Đặt lại quãng đường đã đi",
    summaryEmptyHint = "Mở Google Maps -> Dẫn đường hoặc bấm 'Chạy thử OLED'",
    statNextTurn = "Ngã rẽ tiếp",
    statTraveled = "Đã đi được",
    statRemaining = "Còn lại",
    statEtaSpeed = "Đến lúc / Tốc độ",

    oledHeaderSim = "OLED 128×64 • MÔ PHỎNG",
    oledHeaderNav = "OLED 128×64 • ĐANG DẪN ĐƯỜNG",
    oledHeaderStandby = "OLED 128×64 • ĐỒNG HỒ CHỜ",
    colorDualLabel = "Màu: Vàng/Xanh",
    colorCyanLabel = "Màu: Cyan",
    colorWhiteLabel = "Màu: Trắng",

    needBlePermTitle = "Cần quyền Bluetooth",
    bleOffTitle = "Bluetooth đang tắt",
    needBlePermBody = "Cấp quyền để tìm màn hình NAVI-GKT.",
    bleOffBody = "Bật Bluetooth để kết nối màn hình HUD.",
    btnGrantPerm = "Cấp quyền",
    btnTurnOnNow = "Bật ngay",
    bleConnectingTo = { name -> "Đang kết nối $name..." },
    bleScanningFound = { count -> "Đang quét ($count)..." },
    bleErrorTitle = "Lỗi kết nối",
    bleDisconnectedTitle = "Chưa kết nối màn hình HUD",
    bleConnectedSignal = { rssi ->
        val quality = when {
            rssi >= -65 -> "Mạnh"
            rssi >= -80 -> "Ổn định"
            else -> "Yếu"
        }
        "Đã kết nối • Tín hiệu $quality ($rssi dBm)"
    },
    bleSelectHint = "Bấm Quét thiết bị bên dưới để kết nối",
    btnDisconnect = "Ngắt",
    btnReconnectLast = { dev -> "Kết nối lại $dev" },
    btnStopScan = "Dừng quét",
    btnScanBle = "Quét thiết bị",
    chipEspOnly = "Chỉ HUD",
    noDevicesTitle = "Chưa tìm thấy thiết bị",
    noDevicesBody = "Bật nguồn màn hình HUD rồi bấm 'Quét thiết bị'.",
    btnConnected = "Đã nối",
    btnConnect = "Kết nối",
    bleQuickTipTitle = "Hướng dẫn kết nối nhanh",
    bleQuickTipStep1 = "1. Bật nguồn màn hình HUD NAVI-GKT / ESP32_MAP.",
    bleQuickTipStep2 = "2. Bấm 'Quét thiết bị' rồi chọn thiết bị trong danh sách.",

    settingsLanguageTitle = "Ngôn ngữ / Language",
    settingsLanguageSubtitle = "Chọn ngôn ngữ hiển thị cho ứng dụng",
    settingsNavGpsTitle = "Dẫn đường & Tốc độ GPS",
    mapsNotifSettingTitle = "Đọc thông báo Google Maps",
    permGranted = "Đã bật",
    permNotGranted = "Chưa bật",
    btnCheck = "Kiểm tra",
    btnOpenSettings = "Mở cài đặt",
    gpsSpeedTitle = "Đo tốc độ GPS (km/h)",
    gpsSpeedSubGranted = "Hiển thị tốc độ thực tế lên màn hình OLED",
    gpsSpeedSubNeedPerm = "Bật để cấp quyền vị trí đo tốc độ",
    settingsDisplayConnTitle = "Hiển thị & Kết nối",
    autoReconnectTitle = "Tự động kết nối lại",
    autoReconnectSub = "Tự nối lại nếu mất sóng Bluetooth tạm thời",
    darkThemeTitle = "Giao diện tối (Night Cockpit)",
    darkThemeSub = "Dễ nhìn khi chạy xe buổi tối",
    oledColorThemeTitle = "Màu mô phỏng OLED",

    youtubeChannelButton = { name, handle -> "Kênh YouTube $name ($handle)" },
    appVersionLabel = { versionName, versionCode -> "NAVI-GKT • Phiên bản $versionName ($versionCode)" }
)
