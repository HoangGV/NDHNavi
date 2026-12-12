package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.NaviHudApplication
import com.example.ble.OledPacketEncoder
import com.example.firmware.Esp32FirmwareGenerator
import com.example.model.BleConnectionState
import com.example.model.BleDeviceItem
import com.example.model.HudSettings
import com.example.model.NavigationState
import com.example.model.OledPreviewTheme
import com.example.model.PacketFormat
import com.example.model.TransmissionLogEntry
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
    val currentClock: StateFlow<String> = repo.currentClock
    val logs: StateFlow<List<TransmissionLogEntry>> = repo.logs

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
        _hasLocationPermission.value = repo.gpsTracker.hasLocationPermission()
        _isBluetoothEnabled.value = bleManager.isBluetoothEnabled()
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

    fun toggleSimulation() {
        if (isSimulating.value) repo.stopSimulation() else repo.startSimulation()
    }

    fun stepSimulationNext() {
        repo.stepSimulationNext()
    }

    fun sendPacketNow() {
        val sent = repo.transmitCurrentState(force = true)
        if (connectionState.value !is BleConnectionState.Connected) {
            repo.appendLog("SYS", "Chưa kết nối ESP32-C3. Gói mẫu: ${sent.trim()}")
        }
    }

    fun resetTraveledDistance() {
        repo.resetTraveledDistance()
    }

    fun clearLogs() {
        repo.clearLogs()
    }

    fun setLanguage(language: com.example.model.AppLanguage) {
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

    fun setHeartbeatSeconds(seconds: Int) {
        viewModelScope.launch { settingsRepo.updateHeartbeatSeconds(seconds) }
    }

    fun saveUuids(service: String, rx: String, tx: String) {
        viewModelScope.launch { settingsRepo.updateUuids(service, rx, tx) }
    }

    fun resetUuids() {
        viewModelScope.launch { settingsRepo.resetUuidsToDefault() }
    }

    fun setOledPreviewTheme(theme: OledPreviewTheme) {
        viewModelScope.launch { settingsRepo.updateOledPreviewTheme(theme) }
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
        mode: com.example.firmware.FirmwareTemplateMode = com.example.firmware.FirmwareTemplateMode.CHRONOS_REPLACEMENT
    ): String {
        return Esp32FirmwareGenerator.generateSketch(settings.value, mode)
    }
}
