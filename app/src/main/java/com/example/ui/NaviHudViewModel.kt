package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.NaviHudApplication
import com.example.ble.OledPacketEncoder
import com.example.firmware.Esp32FirmwareGenerator
import com.example.firmware.FirmwareTemplateMode
import com.example.model.AppLanguage
import com.example.model.BleConnectionState
import com.example.model.BleDeviceItem
import com.example.model.GeoPoint
import com.example.model.HudSettings
import com.example.model.NavigationSourceMode
import com.example.model.NavigationState
import com.example.model.OsmRoute
import com.example.model.PacketFormat
import com.example.model.PlaceSearchResult
import com.example.model.SavedOfflineRoute
import com.example.model.TransmissionLogEntry
import com.example.osm.OsmApiService
import com.example.service.MapsNavigationListenerService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class NaviHudViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = NaviHudApplication.from(application).navigationRepository
    private val bleManager = repo.bleManager
    private val settingsRepo = repo.settingsRepository

    val navigationState: StateFlow<NavigationState> = repo.navigationState
    val settings: StateFlow<HudSettings> = repo.settings
    val connectionState: StateFlow<BleConnectionState> = bleManager.connectionState
    val discoveredDevices: StateFlow<List<BleDeviceItem>> = bleManager.discoveredDevices
    val packetsSent: StateFlow<Int> = bleManager.packetsSent
    val lastTxPayload: StateFlow<String> = bleManager.lastTxPayload
    val lastTxTimestamp: StateFlow<Long> = bleManager.lastTxTimestamp
    val isSimulating: StateFlow<Boolean> = repo.isSimulating
    val isSimulationPaused: StateFlow<Boolean> = repo.isSimulationPaused
    val currentClock: StateFlow<String> = repo.currentClock
    val logs: StateFlow<List<TransmissionLogEntry>> = repo.logs

    // Built-in free OSM routing states
    val searchResults: StateFlow<List<PlaceSearchResult>> = repo.searchResults
    val isSearchingPlaces: StateFlow<Boolean> = repo.isSearchingPlaces
    val selectedDestination: StateFlow<PlaceSearchResult?> = repo.selectedDestination
    val previewRoute: StateFlow<OsmRoute?> = repo.previewRoute
    val isCalculatingRoute: StateFlow<Boolean> = repo.isCalculatingRoute
    val osmErrorMessage: StateFlow<String?> = repo.osmErrorMessage
    val activeOsmRoute: StateFlow<OsmRoute?> = repo.activeOsmRoute
    val currentLocation: StateFlow<GeoPoint?> = repo.gpsTracker.currentLocation

    // Offline routes & tile cache states
    val savedOfflineRoutes: StateFlow<List<SavedOfflineRoute>> = repo.savedOfflineRoutes
    val isDownloadingOffline: StateFlow<Boolean> = repo.isDownloadingOffline
    val offlineDownloadProgress: StateFlow<String?> = repo.offlineDownloadProgress
    val offlineStorageBytes: StateFlow<Long> = repo.offlineStorageBytes

    private val _offlineSearchResults = MutableStateFlow<List<PlaceSearchResult>>(emptyList())
    val offlineSearchResults: StateFlow<List<PlaceSearchResult>> = _offlineSearchResults.asStateFlow()

    private val _isSearchingOfflinePlaces = MutableStateFlow(false)
    val isSearchingOfflinePlaces: StateFlow<Boolean> = _isSearchingOfflinePlaces.asStateFlow()

    private val _hasNotificationAccess = MutableStateFlow(false)
    val hasNotificationAccess: StateFlow<Boolean> = _hasNotificationAccess.asStateFlow()

    private val _hasBlePermissions = MutableStateFlow(false)
    val hasBlePermissions: StateFlow<Boolean> = _hasBlePermissions.asStateFlow()

    private val _hasLocationPermission = MutableStateFlow(false)
    val hasLocationPermission: StateFlow<Boolean> = _hasLocationPermission.asStateFlow()

    private val _isBluetoothEnabled = MutableStateFlow(false)
    val isBluetoothEnabled: StateFlow<Boolean> = _isBluetoothEnabled.asStateFlow()

    val isListenerActive: StateFlow<Boolean> = combine(
        _hasNotificationAccess,
        repo.isNotificationListenerConnected
    ) { granted, connected -> granted && connected }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val previewPacket: StateFlow<String> = combine(
        navigationState,
        settings,
        currentClock
    ) { nav, cfg, clk ->
        OledPacketEncoder.encode(nav, cfg, clk).trim()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    init {
        refreshPermissionsState()
    }

    fun refreshPermissionsState() {
        val ctx = getApplication<Application>()
        val notifGranted = MapsNavigationListenerService.isPermissionGranted(ctx)
        _hasNotificationAccess.value = notifGranted
        _hasBlePermissions.value = bleManager.hasScanPermission() && bleManager.hasConnectPermission()
        val locGranted = repo.gpsTracker.hasLocationPermission()
        _hasLocationPermission.value = locGranted
        _isBluetoothEnabled.value = bleManager.isBluetoothEnabled()

        if (locGranted && (settings.value.gpsTelemetryEnabled || settings.value.isOsmMiniMapDefault)) {
            repo.gpsTracker.start()
        }
        if (notifGranted) {
            repo.pullActiveGoogleMapsNotification()
        }
    }

    fun requiredBlePermissions(): Array<String> = bleManager.requiredBlePermissions()

    fun startBleScan() {
        refreshPermissionsState()
        bleManager.startScan()
    }

    fun stopBleScan() {
        bleManager.stopScan()
    }

    fun connectToDevice(address: String, name: String) {
        bleManager.connect(address, name)
    }

    fun reconnectLastDevice() {
        val cfg = settings.value
        if (cfg.lastDeviceAddress.isNotBlank()) {
            bleManager.connect(cfg.lastDeviceAddress, cfg.lastDeviceName.ifBlank { "ESP32-C3" })
        }
    }

    fun disconnectBle() {
        bleManager.disconnect()
    }

    // --- OSM Navigation Actions ---

    fun setNavigationSourceMode(mode: NavigationSourceMode) {
        viewModelScope.launch { settingsRepo.updateNavigationSourceMode(mode) }
    }

    fun searchOsmPlaces(query: String) {
        repo.searchOsmPlaces(query)
    }

    fun clearOsmSearchResults() {
        repo.clearOsmSearchResults()
    }

    fun selectOsmDestination(place: PlaceSearchResult) {
        repo.selectOsmDestination(place)
    }

    fun selectDestinationByMapTap(point: GeoPoint) {
        repo.selectDestinationByMapTap(point)
    }

    fun startOsmNavigation() {
        repo.startOsmNavigation()
    }

    fun stopOsmNavigation() {
        repo.stopOsmNavigation()
    }

    fun clearSelectedDestination() {
        repo.clearSelectedDestination()
    }

    // --- Offline Pre-Downloaded Routes & Tile Cache Actions ---

    fun searchOfflinePlaces(query: String) {
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _offlineSearchResults.value = emptyList()
            return
        }
        viewModelScope.launch {
            _isSearchingOfflinePlaces.value = true
            val bias = repo.gpsTracker.currentLocation.value
                ?: repo.gpsTracker.seedLastKnownLocation()
                ?: com.example.data.NavigationRepository.DEFAULT_FALLBACK_ORIGIN
            _offlineSearchResults.value = OsmApiService.searchPlaces(trimmed, bias)
            _isSearchingOfflinePlaces.value = false
        }
    }

    fun downloadOfflineRouteForPlace(place: PlaceSearchResult) {
        _offlineSearchResults.value = emptyList()
        repo.downloadOfflineRouteForPlace(place)
    }

    fun downloadCurrentPreviewRouteOffline() {
        repo.downloadCurrentPreviewRouteOffline()
    }

    fun startSavedOfflineRoute(saved: SavedOfflineRoute) {
        repo.startSavedOfflineRoute(saved)
    }

    fun deleteSavedOfflineRoute(id: String) {
        repo.deleteSavedOfflineRoute(id)
    }

    fun clearOfflineTileCache() {
        repo.clearOfflineTileCache()
    }

    fun pullActiveGoogleMapsNotification() {
        repo.pullActiveGoogleMapsNotification()
    }

    // --- Demo & Telemetry Actions ---

    fun setSimulationEnabled(enabled: Boolean) {
        if (enabled) repo.startSimulation() else repo.stopSimulation()
    }

    fun toggleSimulation() {
        if (isSimulating.value) repo.stopSimulation() else repo.startSimulation()
    }

    fun toggleSimulationPause() {
        repo.toggleSimulationPause()
    }

    fun stepSimulationBackward10m() {
        repo.stepSimulationByMeters(-10.0)
    }

    fun stepSimulationForward10m() {
        repo.stepSimulationByMeters(10.0)
    }

    fun stepSimulationNext() {
        repo.stepSimulationNext()
    }

    fun resetTraveledDistance() {
        repo.resetTraveledDistance()
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { settingsRepo.updateLanguage(language) }
    }

    fun setPacketFormat(format: PacketFormat) {
        viewModelScope.launch { settingsRepo.updatePacketFormat(format) }
    }

    fun setStripDiacritics(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.updateStripDiacritics(enabled) }
    }

    fun setAutoReconnect(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.updateAutoReconnect(enabled) }
    }

    fun setGpsTelemetryEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateGpsTelemetryEnabled(enabled)
            refreshPermissionsState()
        }
    }

    fun setDarkTheme(dark: Boolean) {
        viewModelScope.launch { settingsRepo.updateDarkTheme(dark) }
    }

    fun generateEsp32Firmware(
        mode: FirmwareTemplateMode = FirmwareTemplateMode.ST7735_NIMBLE
    ): String {
        return Esp32FirmwareGenerator.generateSketch(settings.value, mode)
    }
}
