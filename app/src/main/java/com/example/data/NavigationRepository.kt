package com.example.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import com.example.ble.Esp32BleManager
import com.example.ble.OledPacketEncoder
import com.example.model.BleConnectionState
import com.example.model.HudSettings
import com.example.model.ManeuverType
import com.example.model.NavigationState
import com.example.model.TransmissionLogEntry
import com.example.parser.GoogleMapsNotificationParser
import com.example.service.BleBridgeForegroundService
import com.example.telemetry.GpsTelemetryTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class NavigationRepository(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val settingsRepository = SettingsRepository(appContext)
    val gpsTracker = GpsTelemetryTracker(appContext)

    private val _logs = MutableStateFlow<List<TransmissionLogEntry>>(emptyList())
    val logs: StateFlow<List<TransmissionLogEntry>> = _logs.asStateFlow()

    val bleManager: Esp32BleManager = Esp32BleManager(appContext) { tag, msg ->
        appendLog(tag, msg)
    }

    private val _navigationState = MutableStateFlow(NavigationState())
    val navigationState: StateFlow<NavigationState> = _navigationState.asStateFlow()

    private val _isNotificationListenerConnected = MutableStateFlow(false)
    val isNotificationListenerConnected: StateFlow<Boolean> = _isNotificationListenerConnected.asStateFlow()

    private val _settings = MutableStateFlow(HudSettings())
    val settings: StateFlow<HudSettings> = _settings.asStateFlow()

    private val _isSimulating = MutableStateFlow(false)
    val isSimulating: StateFlow<Boolean> = _isSimulating.asStateFlow()

    private val _currentClock = MutableStateFlow(OledPacketEncoder.formatCurrentClock())
    val currentClock: StateFlow<String> = _currentClock.asStateFlow()

    private var simulationJob: Job? = null
    private var simulationStepIndex = 0
    private var heartbeatJob: Job? = null
    private var clockJob: Job? = null
    private var lastSentPacket: String = ""

    private val demoRouteSteps: List<NavigationState> = listOf(
        NavigationState(
            isNavigating = true,
            maneuver = ManeuverType.STRAIGHT,
            nextTurnDistance = "450 m",
            nextTurnDistanceMeters = 450,
            instruction = "Đi thẳng theo Đ. Lê Lợi",
            streetName = "Đ. Lê Lợi",
            remainingDistance = "4.8 km",
            remainingDistanceMeters = 4800,
            initialTotalDistanceMeters = 5200,
            traveledDistance = "400 m",
            traveledDistanceMeters = 400,
            progressPercent = 8,
            remainingTime = "14m",
            eta = "14:42",
            speedKmh = 36,
            isSimulation = true
        ),
        NavigationState(
            isNavigating = true,
            maneuver = ManeuverType.TURN_RIGHT,
            nextTurnDistance = "180 m",
            nextTurnDistanceMeters = 180,
            instruction = "Rẽ phải vào Đ. Nguyễn Huệ",
            streetName = "Đ. Nguyễn Huệ",
            remainingDistance = "3.9 km",
            remainingDistanceMeters = 3900,
            initialTotalDistanceMeters = 5200,
            traveledDistance = "1.3 km",
            traveledDistanceMeters = 1300,
            progressPercent = 25,
            remainingTime = "11m",
            eta = "14:42",
            speedKmh = 28,
            isSimulation = true
        ),
        NavigationState(
            isNavigating = true,
            maneuver = ManeuverType.ROUNDABOUT,
            roundaboutExit = 2,
            nextTurnDistance = "120 m",
            nextTurnDistanceMeters = 120,
            instruction = "Vào vòng xuyến, đi theo lối ra thứ 2 vào Đ. Tôn Đức Thắng",
            streetName = "Đ. Tôn Đức Thắng",
            remainingDistance = "2.6 km",
            remainingDistanceMeters = 2600,
            initialTotalDistanceMeters = 5200,
            traveledDistance = "2.6 km",
            traveledDistanceMeters = 2600,
            progressPercent = 50,
            remainingTime = "8m",
            eta = "14:43",
            speedKmh = 32,
            isSimulation = true
        ),
        NavigationState(
            isNavigating = true,
            maneuver = ManeuverType.SLIGHT_LEFT,
            nextTurnDistance = "300 m",
            nextTurnDistanceMeters = 300,
            instruction = "Chếch sang trái về hướng Cầu Thủ Thiêm",
            streetName = "Cầu Thủ Thiêm",
            remainingDistance = "1.4 km",
            remainingDistanceMeters = 1400,
            initialTotalDistanceMeters = 5200,
            traveledDistance = "3.8 km",
            traveledDistanceMeters = 3800,
            progressPercent = 73,
            remainingTime = "4m",
            eta = "14:43",
            speedKmh = 44,
            isSimulation = true
        ),
        NavigationState(
            isNavigating = true,
            maneuver = ManeuverType.SHARP_LEFT,
            nextTurnDistance = "90 m",
            nextTurnDistanceMeters = 90,
            instruction = "Quẹo gắt trái vào Đ. Trần Bạch Đằng",
            streetName = "Đ. Trần Bạch Đằng",
            remainingDistance = "500 m",
            remainingDistanceMeters = 500,
            initialTotalDistanceMeters = 5200,
            traveledDistance = "4.7 km",
            traveledDistanceMeters = 4700,
            progressPercent = 90,
            remainingTime = "2m",
            eta = "14:44",
            speedKmh = 22,
            isSimulation = true
        ),
        NavigationState(
            isNavigating = true,
            maneuver = ManeuverType.ARRIVE,
            nextTurnDistance = "20 m",
            nextTurnDistanceMeters = 20,
            instruction = "Điểm đến nằm bên phải",
            streetName = "Công viên Bến Bạch Đằng",
            remainingDistance = "0 m",
            remainingDistanceMeters = 0,
            initialTotalDistanceMeters = 5200,
            traveledDistance = "5.2 km",
            traveledDistanceMeters = 5200,
            progressPercent = 100,
            remainingTime = "0m",
            eta = "14:44",
            speedKmh = 5,
            isSimulation = true
        )
    )

    init {
        appendLog("SYS", "NDH Navi sẵn sàng. Cấp quyền Thông báo & kết nối ESP32-C3 BLE trong Cài đặt.")

        scope.launch {
            settingsRepository.settingsFlow.collect { newSettings ->
                _settings.value = newSettings
                bleManager.updateSettings(newSettings)
                if (newSettings.gpsTelemetryEnabled && gpsTracker.hasLocationPermission()) {
                    gpsTracker.start()
                } else {
                    gpsTracker.stop()
                }
            }
        }

        // Persist last connected BLE device & manage ForegroundService
        scope.launch {
            bleManager.connectionState.collect { state ->
                when (state) {
                    is BleConnectionState.Connected -> {
                        settingsRepository.saveLastConnectedDevice(state.address, state.deviceName)
                        startBridgeForegroundService()
                        transmitCurrentState(force = true)
                    }
                    is BleConnectionState.Disconnected, is BleConnectionState.Error -> {
                        stopBridgeForegroundService()
                    }
                    else -> Unit
                }
            }
        }

        // Update GPS speed / odometer into active real navigation or standby speed display
        scope.launch {
            combine(gpsTracker.speedKmh, gpsTracker.traveledMeters) { spd, dist ->
                spd to dist
            }.collect { (spd, dist) ->
                val cur = _navigationState.value
                if (!cur.isSimulation) {
                    if (cur.isNavigating) {
                        val effectiveTraveled = maxOf(cur.traveledDistanceMeters, dist)
                        _navigationState.value = cur.copy(
                            speedKmh = spd,
                            traveledDistanceMeters = effectiveTraveled,
                            traveledDistance = GoogleMapsNotificationParser.formatMeters(effectiveTraveled)
                        )
                    } else {
                        _navigationState.value = cur.copy(speedKmh = spd)
                    }
                }
            }
        }

        startClockLoop()
        startHeartbeatLoop()
    }

    fun setNotificationListenerConnected(connected: Boolean) {
        if (_isNotificationListenerConnected.value != connected) {
            _isNotificationListenerConnected.value = connected
            appendLog(
                "SYS",
                if (connected) "Đã kết nối lắng nghe thông báo Google Maps"
                else "Dịch vụ đọc thông báo đã ngắt"
            )
        }
    }

    fun onGoogleMapsNotification(
        packageName: String,
        title: String,
        text: String,
        subText: String,
        bigText: String,
        largeIcon: Bitmap?
    ) {
        val parsed = GoogleMapsNotificationParser.parse(
            packageName = packageName,
            title = title,
            text = text,
            subText = subText,
            bigText = bigText,
            largeIcon = largeIcon,
            previousState = _navigationState.value,
            gpsTraveledMeters = if (_settings.value.gpsTelemetryEnabled) gpsTracker.traveledMeters.value else null,
            gpsSpeedKmh = if (_settings.value.gpsTelemetryEnabled) gpsTracker.speedKmh.value else null
        ) ?: return

        if (_isSimulating.value) {
            stopSimulation()
        }

        val prev = _navigationState.value
        val changed = prev.maneuver != parsed.maneuver ||
            prev.nextTurnDistance != parsed.nextTurnDistance ||
            prev.streetName != parsed.streetName ||
            prev.remainingDistance != parsed.remainingDistance ||
            prev.remainingTime != parsed.remainingTime

        _navigationState.value = parsed
        if (changed) {
            appendLog(
                "MAP",
                "${parsed.maneuver.labelVi} (${parsed.nextTurnDistance}) -> ${parsed.streetName} | Còn ${parsed.remainingDistance}"
            )
            transmitCurrentState(force = false)
        }
    }

    fun onGoogleMapsNotificationRemoved() {
        if (_isSimulating.value) return
        if (_navigationState.value.isNavigating) {
            _navigationState.value = NavigationState(isNavigating = false, updatedAtMillis = System.currentTimeMillis())
            appendLog("MAP", "Google Maps đã kết thúc dẫn đường")
            transmitCurrentState(force = true)
        }
    }

    fun startSimulation() {
        if (_isSimulating.value) return
        _isSimulating.value = true
        simulationStepIndex = 0
        appendLog("SYS", "Bắt đầu mô phỏng lộ trình dẫn đường Google Maps")
        simulationJob?.cancel()
        simulationJob = scope.launch {
            while (_isSimulating.value) {
                val step = demoRouteSteps[simulationStepIndex].copy(updatedAtMillis = System.currentTimeMillis())
                _navigationState.value = step
                appendLog("MAP", "[Mô phỏng] ${step.maneuver.labelVi} ${step.nextTurnDistance} - ${step.streetName}")
                transmitCurrentState(force = true)
                delay(4500L)
                simulationStepIndex = (simulationStepIndex + 1) % demoRouteSteps.size
            }
        }
    }

    fun stopSimulation() {
        if (!_isSimulating.value) return
        _isSimulating.value = false
        simulationJob?.cancel()
        simulationJob = null
        _navigationState.value = NavigationState(isNavigating = false, updatedAtMillis = System.currentTimeMillis())
        appendLog("SYS", "Đã tắt chế độ mô phỏng")
        transmitCurrentState(force = true)
    }

    fun stepSimulationNext() {
        if (!_isSimulating.value) {
            _isSimulating.value = true
            simulationStepIndex = 0
        } else {
            simulationStepIndex = (simulationStepIndex + 1) % demoRouteSteps.size
        }
        simulationJob?.cancel()
        val step = demoRouteSteps[simulationStepIndex].copy(updatedAtMillis = System.currentTimeMillis())
        _navigationState.value = step
        appendLog("MAP", "[Bước ${simulationStepIndex + 1}/${demoRouteSteps.size}] ${step.maneuver.labelVi} ${step.nextTurnDistance}")
        transmitCurrentState(force = true)
    }

    fun resetTraveledDistance() {
        gpsTracker.resetOdometer()
        val cur = _navigationState.value
        _navigationState.value = cur.copy(
            initialTotalDistanceMeters = cur.remainingDistanceMeters,
            traveledDistanceMeters = 0,
            traveledDistance = "0 m",
            progressPercent = 0
        )
        appendLog("SYS", "Đã đặt lại quãng đường đã đi về 0 m")
        transmitCurrentState(force = true)
    }

    fun transmitCurrentState(force: Boolean = true): String {
        val packet = OledPacketEncoder.encode(_navigationState.value, _settings.value, _currentClock.value)
        if (!force && packet == lastSentPacket) return packet
        if (bleManager.connectionState.value is BleConnectionState.Connected) {
            val ok = bleManager.sendPayload(packet)
            if (ok) {
                lastSentPacket = packet
                appendLog("TX", packet.trim())
            }
        }
        return packet
    }

    private fun startClockLoop() {
        clockJob?.cancel()
        clockJob = scope.launch {
            while (true) {
                _currentClock.value = OledPacketEncoder.formatCurrentClock()
                delay(1000L)
            }
        }
    }

    private fun startHeartbeatLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (true) {
                val intervalSec = _settings.value.heartbeatSeconds.coerceIn(1, 30)
                delay(intervalSec * 1000L)
                if (bleManager.connectionState.value is BleConnectionState.Connected) {
                    val packet = OledPacketEncoder.encode(_navigationState.value, _settings.value, _currentClock.value)
                    bleManager.sendPayload(packet)
                    lastSentPacket = packet
                }
            }
        }
    }

    private fun startBridgeForegroundService() {
        if (!bleManager.hasConnectPermission()) return
        val intent = Intent(appContext, BleBridgeForegroundService::class.java)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appContext.startForegroundService(intent)
            } else {
                appContext.startService(intent)
            }
        }
    }

    private fun stopBridgeForegroundService() {
        val intent = Intent(appContext, BleBridgeForegroundService::class.java)
        runCatching { appContext.stopService(intent) }
    }

    fun appendLog(direction: String, message: String) {
        val entry = TransmissionLogEntry(
            timestampMillis = System.currentTimeMillis(),
            direction = direction,
            message = message
        )
        _logs.value = (listOf(entry) + _logs.value).take(60)
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }
}
