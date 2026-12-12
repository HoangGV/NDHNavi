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
    val snackFirmwareDownloaded: String,
    val snackFirmwareDownloadFailed: String,

    // Home Screen — Built-in Free OSM Search & Map
    val osmSearchPlaceholder: String,
    val osmSearchAction: String,
    val osmTapMapHint: String,
    val osmSearching: String,
    val osmCalculatingRoute: String,
    val osmNotFound: String,
    val osmRouteError: String,
    val btnStartNavigation: String,
    val btnStopNavigation: String,
    val btnStopCompact: String,
    val btnSimulateRoute: String,
    val btnStopSimulate: String,
    val btnSimPause: String,
    val btnSimResume: String,
    val btnSimPrev10m: String,
    val btnSimNext10m: String,
    val btnRefreshMaps: String,
    val osmRouteSummary: (String, String) -> String,

    // Telemetry Labels
    val tftSpeedUnit: String,
    val sectionDirection: String,
    val sectionTelemetry: String,
    val homeIdleTitle: String,
    val homeIdleHintOsm: String,
    val homeIdleHintMaps: String,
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
    val settingsSectionNavMode: String,
    val settingsSectionOffline: String,
    val settingsSectionMap: String,
    val settingsSectionBle: String,
    val settingsSectionDemo: String,
    val settingsSectionSpeed: String,
    val settingsSectionGeneral: String,

    // Offline Maps & Pre-downloaded Routes
    val offlineIntroSub: String,
    val offlineSearchPlaceholder: String,
    val btnSaveCurrentRoute: String,
    val offlineDownloadingLabel: (String) -> String,
    val offlineSavedEmpty: String,
    val btnLaunchOffline: String,
    val btnDeleteOffline: String,
    val offlineStorageLabel: (String) -> String,
    val btnClearTileCache: String,
    val snackOfflineSaved: String,
    val snackOfflineStarted: (String) -> String,
    val snackOfflineCacheCleared: String,

    // Navigation Mode Switch (OSM Portrait default vs Google Maps Landscape)
    val osmModeTitle: String,
    val osmModeSubOn: String,
    val osmModeSubOff: String,

    // Connect Google Maps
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
    val btnDownloadCode: String,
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
    snackNeedLocationPermission = "Cần cấp quyền vị trí để định vị và đo tốc độ GPS",
    snackOpenNotificationSettingsHelp = "Mở Cài đặt → Quyền truy cập thông báo → Bật NDH Navi",
    snackFirmwareCopied = "Đã sao chép mã nguồn ESP32-C3 ST7735S",
    snackFirmwareDownloaded = "Đã tải xuống mã ESP32-C3 (.ino)",
    snackFirmwareDownloadFailed = "Không thể lưu tệp mã nguồn ESP32",

    osmSearchPlaceholder = "Nhập điểm đến (vd: Chợ Bến Thành)...",
    osmSearchAction = "Tìm",
    osmTapMapHint = "Chạm lên bản đồ để chọn điểm đến hoặc nhập địa chỉ ở trên",
    osmSearching = "Đang tìm địa điểm...",
    osmCalculatingRoute = "Đang tính lộ trình miễn phí...",
    osmNotFound = "Không tìm thấy địa điểm. Hãy thử gõ rõ hơn hoặc chạm trực tiếp lên bản đồ.",
    osmRouteError = "Không tính được tuyến đường. Vui lòng kiểm tra mạng và thử lại.",
    btnStartNavigation = "Xuất phát",
    btnStopNavigation = "Dừng dẫn đường",
    btnStopCompact = "Dừng",
    btnSimulateRoute = "Chạy thử",
    btnStopSimulate = "Dừng thử",
    btnSimPause = "Tạm dừng chạy thử",
    btnSimResume = "Tiếp tục chạy thử",
    btnSimPrev10m = "Lùi lại 10 m",
    btnSimNext10m = "Tiến thêm 10 m",
    btnRefreshMaps = "Đọc lại thông báo Maps",
    osmRouteSummary = { dist, time -> "$dist · $time" },

    tftSpeedUnit = "km/h",
    sectionDirection = "HƯỚNG DI CHUYỂN",
    sectionTelemetry = "THÔNG SỐ HÀNH TRÌNH",
    homeIdleTitle = "Sẵn sàng dẫn đường",
    homeIdleHintOsm = "Nhập điểm đến hoặc chạm lên bản đồ rồi bấm Xuất phát để hiển thị mini-map.",
    homeIdleHintMaps = "Mở Google Maps và bắt đầu chỉ đường (không cần kết nối ESP32 vẫn xem được trực tiếp).",
    roundAboutExitLabel = { exit -> "Lối ra thứ $exit" },

    metricSpeed = "Tốc độ",
    metricRemainingDist = "Quãng đường còn lại",
    metricTravelTime = "Thời gian di chuyển",
    metricEta = "Dự kiến đến",
    metricNextTurn = "Ngã rẽ tiếp theo",
    metricTraveled = "Đã di chuyển",
    metricProgress = "Tiến độ lộ trình",
    metricClock = "Giờ hiện tại",

    settingsSectionNavMode = "CHẾ ĐỘ DẪN ĐƯỜNG",
    settingsSectionOffline = "BẢN ĐỒ & TUYẾN OFFLINE",
    settingsSectionMap = "KẾT NỐI GOOGLE MAPS",
    settingsSectionBle = "BLUETOOTH BLE · ESP32-C3 SUPERMINI",
    settingsSectionDemo = "CHẾ ĐỘ DEMO MÀN HÌNH TFT",
    settingsSectionSpeed = "ĐỌC TỐC ĐỘ DI CHUYỂN",
    settingsSectionGeneral = "NGÔN NGỮ & GIAO DIỆN",

    offlineIntroSub = "Tải trước tuyến đường + mảnh bản đồ hành lang khi ở nhà (~300 KB/tuyến, không làm nặng app). Tuyến đang chạy tự lưu để tiếp tục khi tắt/mở lại không mạng.",
    offlineSearchPlaceholder = "Tìm điểm đến để tải trước offline...",
    btnSaveCurrentRoute = "Lưu tuyến đang xem về máy",
    offlineDownloadingLabel = { progress -> "Đang tải tuyến & mảnh bản đồ: $progress" },
    offlineSavedEmpty = "Chưa có tuyến offline nào. Hãy tìm điểm đến ở trên khi có Wi-Fi để tải sẵn.",
    btnLaunchOffline = "Dẫn đường",
    btnDeleteOffline = "Xóa tuyến offline",
    offlineStorageLabel = { size -> "Dung lượng bản đồ offline: $size" },
    btnClearTileCache = "Xóa đệm bản đồ",
    snackOfflineSaved = "Đang tải tuyến đường & bản đồ về máy...",
    snackOfflineStarted = { dest -> "Đang dẫn đường offline tới $dest" },
    snackOfflineCacheCleared = "Đã dọn dẹp bộ nhớ đệm mảnh bản đồ",

    osmModeTitle = "Dẫn đường bản đồ OSM (Mặc định)",
    osmModeSubOn = "Miễn phí hoàn toàn · TFT dọc 128×160 hiển thị mini-map & vị trí xe",
    osmModeSubOff = "Đã tắt · Đọc thông báo Google Maps trên TFT xoay ngang 160×128",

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
    firmwareDialogSubtitle = "Tự xoay dọc 128×160 (OSM Mini-Map) & ngang 160×128 (Google Maps)",
    btnCopyCode = "Sao chép mã",
    btnDownloadCode = "Tải xuống",
    btnClose = "Đóng",

    demoModeTitle = "Mô phỏng hoạt động màn hình TFT",
    demoModeSub = "Tự chạy tuyến mẫu lên màn TFT (cả OSM mini-map dọc & Google Maps ngang)",
    btnNextManeuver = "Bước tiếp",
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
    snackNeedLocationPermission = "Location permission is required for GPS position and speed",
    snackOpenNotificationSettingsHelp = "Open Settings → Notification access → Enable NDH Navi",
    snackFirmwareCopied = "Copied ESP32-C3 ST7735S firmware sketch",
    snackFirmwareDownloaded = "Downloaded ESP32-C3 sketch (.ino)",
    snackFirmwareDownloadFailed = "Failed to save ESP32 firmware file",

    osmSearchPlaceholder = "Enter destination...",
    osmSearchAction = "Search",
    osmTapMapHint = "Tap the map to pick a destination or search above",
    osmSearching = "Searching places...",
    osmCalculatingRoute = "Calculating free OSM route...",
    osmNotFound = "Place not found. Try another keyword or tap directly on the map.",
    osmRouteError = "Could not calculate route. Check internet connection and retry.",
    btnStartNavigation = "Start",
    btnStopNavigation = "Stop",
    btnStopCompact = "Stop",
    btnSimulateRoute = "Simulate",
    btnStopSimulate = "Stop Demo",
    btnSimPause = "Pause simulation",
    btnSimResume = "Resume simulation",
    btnSimPrev10m = "Step back 10 m",
    btnSimNext10m = "Step forward 10 m",
    btnRefreshMaps = "Refresh Maps Notification",
    osmRouteSummary = { dist, time -> "$dist · $time" },

    tftSpeedUnit = "km/h",
    sectionDirection = "DIRECTION",
    sectionTelemetry = "TRIP TELEMETRY",
    homeIdleTitle = "Ready to navigate",
    homeIdleHintOsm = "Search a destination or tap the map, then tap Start to display the mini-map.",
    homeIdleHintMaps = "Start navigation in Google Maps — live preview works even without ESP32 connected.",
    roundAboutExitLabel = { exit -> "Exit #$exit" },

    metricSpeed = "Speed",
    metricRemainingDist = "Remaining distance",
    metricTravelTime = "Travel time",
    metricEta = "Estimated arrival",
    metricNextTurn = "Next turn",
    metricTraveled = "Distance traveled",
    metricProgress = "Route progress",
    metricClock = "Current time",

    settingsSectionNavMode = "NAVIGATION MODE",
    settingsSectionOffline = "OFFLINE ROUTES & MAP CACHE",
    settingsSectionMap = "GOOGLE MAPS CONNECTION",
    settingsSectionBle = "BLUETOOTH BLE · ESP32-C3 SUPERMINI",
    settingsSectionDemo = "TFT DISPLAY DEMO MODE",
    settingsSectionSpeed = "SPEED READING",
    settingsSectionGeneral = "LANGUAGE & APPEARANCE",

    offlineIntroSub = "Pre-download route + corridor map tiles on Wi-Fi (~300 KB/trip, zero app bloat). Active trips auto-resume even if you reopen offline.",
    offlineSearchPlaceholder = "Search destination to download offline...",
    btnSaveCurrentRoute = "Save current route for offline",
    offlineDownloadingLabel = { progress -> "Downloading route & map tiles: $progress" },
    offlineSavedEmpty = "No offline trips yet. Search a destination above on Wi-Fi to save it.",
    btnLaunchOffline = "Navigate",
    btnDeleteOffline = "Delete offline route",
    offlineStorageLabel = { size -> "Offline map storage: $size" },
    btnClearTileCache = "Clear Map Cache",
    snackOfflineSaved = "Downloading route & corridor map tiles...",
    snackOfflineStarted = { dest -> "Starting offline navigation to $dest" },
    snackOfflineCacheCleared = "Cleared cached map tiles",

    osmModeTitle = "Built-in OSM Mini-Map (Default)",
    osmModeSubOn = "100% free · Portrait 128×160 TFT with live road mini-map & vehicle position",
    osmModeSubOff = "Off · Reads Google Maps notifications on Landscape 160×128 TFT",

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
    firmwareDialogSubtitle = "Auto-rotates Portrait 128×160 (OSM Mini-Map) & Landscape 160×128 (Google Maps)",
    btnCopyCode = "Copy Sketch",
    btnDownloadCode = "Download",
    btnClose = "Close",

    demoModeTitle = "TFT Display Demo Mode",
    demoModeSub = "Simulates a live route on TFT (Portrait OSM Mini-Map or Landscape Google Maps)",
    btnNextManeuver = "Next Step",
    btnResetOdometer = "Reset Distance",

    gpsSpeedTitle = "GPS Speedometer (km/h)",
    gpsSpeedSubGranted = "Shows real-time speed on Home & TFT display",
    gpsSpeedSubNeedPerm = "Enable to request location permission for speed",

    languageTitle = "Language",
    darkModeTitle = "Dark Mode",
    darkModeSub = "Switch between Light and Dark editorial themes"
)
