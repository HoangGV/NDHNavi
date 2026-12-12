package com.example.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.model.BleConnectionState
import com.example.model.BleDeviceItem
import com.example.model.HudSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Pure Bluetooth Low Energy (BLE GATT) manager tailored for ESP32-C3 SuperMini
 * using Nordic UART Service (NUS) with MTU negotiation, write-queue watchdog,
 * latest-frame coalescing, RSSI telemetry, and automatic reconnection.
 */
class Esp32BleManager(
    private val context: Context,
    private val onLog: (String, String) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    private val _connectionState = MutableStateFlow<BleConnectionState>(BleConnectionState.Disconnected)
    val connectionState: StateFlow<BleConnectionState> = _connectionState.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<BleDeviceItem>>(emptyList())
    val discoveredDevices: StateFlow<List<BleDeviceItem>> = _discoveredDevices.asStateFlow()

    private val _packetsSent = MutableStateFlow(0)
    val packetsSent: StateFlow<Int> = _packetsSent.asStateFlow()

    private val _lastTxPayload = MutableStateFlow("")
    val lastTxPayload: StateFlow<String> = _lastTxPayload.asStateFlow()

    private val _lastTxTimestamp = MutableStateFlow(0L)
    val lastTxTimestamp: StateFlow<Long> = _lastTxTimestamp.asStateFlow()

    private var activeGatt: BluetoothGatt? = null
    private var rxCharacteristic: BluetoothGattCharacteristic? = null
    private var currentMtu: Int = 23
    private var activeSettings: HudSettings = HudSettings()
    private var scanJob: Job? = null
    private var rssiJob: Job? = null
    private var reconnectJob: Job? = null
    private var mtuFallbackJob: Job? = null
    private var writeWatchdogJob: Job? = null
    private var servicesDiscoveryStarted = false
    private var manualDisconnect = false
    private var lastTargetAddress: String? = null
    private var lastTargetName: String = "ESP32-C3"

    private val writeQueue = ConcurrentLinkedQueue<ByteArray>()
    @Volatile
    private var isWriting = false

    private val scanMap = linkedMapOf<String, BleDeviceItem>()

    fun updateSettings(settings: HudSettings) {
        activeSettings = settings
    }

    fun isBluetoothSupported(): Boolean = bluetoothAdapter != null

    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    fun hasScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun requiredBlePermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    private fun handleScanResult(result: ScanResult) {
        val device = result.device ?: return
        val address = device.address ?: return
        val rawName = if (hasConnectPermission()) {
            @SuppressLint("MissingPermission")
            val btName = runCatching { device.name }.getOrNull()
            result.scanRecord?.deviceName ?: btName
        } else {
            result.scanRecord?.deviceName
        }
        val displayName = rawName?.takeIf { it.isNotBlank() } ?: "BLE Device"
        val serviceUuids = result.scanRecord?.serviceUuids?.map { it.uuid.toString().uppercase() }.orEmpty()
        val targetUuid = activeSettings.serviceUuid.uppercase()
        val likelyEsp = displayName.contains("NDH", ignoreCase = true) ||
            displayName.contains("ESP32", ignoreCase = true) ||
            displayName.contains("NAVI", ignoreCase = true) ||
            displayName.contains("TFT", ignoreCase = true) ||
            displayName.contains("ST7735", ignoreCase = true) ||
            displayName.contains("MAP", ignoreCase = true) ||
            displayName.contains("HUD", ignoreCase = true) ||
            displayName.contains("UART", ignoreCase = true) ||
            serviceUuids.contains(targetUuid)

        val item = BleDeviceItem(
            name = displayName,
            address = address,
            rssi = result.rssi,
            isLikelyEsp32 = likelyEsp,
            lastSeenMillis = System.currentTimeMillis()
        )
        scanMap[address] = item
        val sorted = scanMap.values.sortedWith(
            compareByDescending<BleDeviceItem> { it.isLikelyEsp32 }
                .thenByDescending { it.rssi }
        )
        _discoveredDevices.value = sorted
        if (_connectionState.value is BleConnectionState.Scanning) {
            _connectionState.value = BleConnectionState.Scanning(sorted.size)
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handleScanResult(result)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            results.forEach { handleScanResult(it) }
        }

        override fun onScanFailed(errorCode: Int) {
            onLog("BLE", "BLE scan failed (code $errorCode)")
            _connectionState.value = BleConnectionState.Error("BLE scan failed (code $errorCode)")
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan(durationMillis: Long = 12_000L) {
        if (!isBluetoothSupported()) {
            _connectionState.value = BleConnectionState.Error("Bluetooth BLE is not supported")
            return
        }
        if (!isBluetoothEnabled()) {
            _connectionState.value = BleConnectionState.Error("Bluetooth is turned off")
            return
        }
        if (!hasScanPermission() || !hasConnectPermission()) {
            _connectionState.value = BleConnectionState.Error("Missing Bluetooth BLE permissions")
            return
        }
        val scanner: BluetoothLeScanner? = bluetoothAdapter?.bluetoothLeScanner
        if (scanner == null) {
            _connectionState.value = BleConnectionState.Error("Bluetooth LE Scanner unavailable")
            return
        }

        stopScanInternal(keepState = true)
        scanMap.clear()
        _discoveredDevices.value = emptyList()
        _connectionState.value = BleConnectionState.Scanning(0)
        onLog("BLE", "Scanning for ESP32-C3 BLE peripherals...")

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        try {
            scanner.startScan(null, settings, scanCallback)
            scanJob = scope.launch {
                delay(durationMillis)
                stopScan()
            }
        } catch (se: SecurityException) {
            _connectionState.value = BleConnectionState.Error("Bluetooth permission error: ${se.message}")
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        stopScanInternal(keepState = false)
    }

    @SuppressLint("MissingPermission")
    private fun stopScanInternal(keepState: Boolean) {
        scanJob?.cancel()
        scanJob = null
        if (hasScanPermission()) {
            runCatching { bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback) }
        }
        if (!keepState && _connectionState.value is BleConnectionState.Scanning) {
            _connectionState.value = BleConnectionState.Disconnected
            onLog("BLE", "Scan finished (${_discoveredDevices.value.size} devices)")
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(address: String, displayName: String = "ESP32-C3") {
        if (!isBluetoothEnabled()) {
            _connectionState.value = BleConnectionState.Error("Bluetooth is turned off")
            return
        }
        if (!hasConnectPermission()) {
            _connectionState.value = BleConnectionState.Error("Missing Bluetooth connect permission")
            return
        }
        stopScanInternal(keepState = true)
        reconnectJob?.cancel()
        manualDisconnect = false
        lastTargetAddress = address
        lastTargetName = displayName

        closeGattInternal()
        val device = runCatching { bluetoothAdapter?.getRemoteDevice(address) }.getOrNull()
        if (device == null) {
            _connectionState.value = BleConnectionState.Error("Invalid BLE address: $address")
            return
        }

        val resolvedName = runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: displayName
        lastTargetName = resolvedName
        _connectionState.value = BleConnectionState.Connecting(resolvedName, address)
        onLog("BLE", "Connecting BLE GATT to $resolvedName ($address)...")

        activeGatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } else {
            device.connectGatt(context, false, gattCallback)
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        manualDisconnect = true
        reconnectJob?.cancel()
        closeGattInternal()
        _connectionState.value = BleConnectionState.Disconnected
        onLog("BLE", "Disconnected from ESP32-C3")
    }

    @SuppressLint("MissingPermission")
    private fun closeGattInternal() {
        rssiJob?.cancel()
        rssiJob = null
        mtuFallbackJob?.cancel()
        mtuFallbackJob = null
        writeWatchdogJob?.cancel()
        writeWatchdogJob = null
        servicesDiscoveryStarted = false
        rxCharacteristic = null
        writeQueue.clear()
        isWriting = false
        currentMtu = 23
        activeGatt?.let { gatt ->
            runCatching {
                gatt.disconnect()
                gatt.close()
            }
        }
        activeGatt = null
    }

    @SuppressLint("MissingPermission")
    private fun triggerDiscoverServicesOnce(gatt: BluetoothGatt) {
        if (servicesDiscoveryStarted) return
        servicesDiscoveryStarted = true
        mtuFallbackJob?.cancel()
        mtuFallbackJob = null
        gatt.discoverServices()
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            val deviceName = runCatching { gatt.device.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: lastTargetName
            val address = gatt.device.address
            mainHandler.post {
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    onLog("BLE", "GATT connected, negotiating MTU 247...")
                    currentMtu = 23
                    servicesDiscoveryStarted = false
                    val mtuRequested = runCatching { gatt.requestMtu(247) }.getOrDefault(false)
                    if (!mtuRequested) {
                        triggerDiscoverServicesOnce(gatt)
                    } else {
                        mtuFallbackJob?.cancel()
                        mtuFallbackJob = scope.launch {
                            delay(1500L)
                            if (activeGatt == gatt && !servicesDiscoveryStarted) {
                                onLog("BLE", "MTU timeout fallback -> discovering GATT services")
                                triggerDiscoverServicesOnce(gatt)
                            }
                        }
                    }
                } else {
                    closeGattInternal()
                    if (!manualDisconnect && activeSettings.autoReconnect && lastTargetAddress == address) {
                        _connectionState.value = BleConnectionState.Disconnected
                        onLog("BLE", "Link dropped (status=$status), auto-reconnecting in 3.5s...")
                        scheduleReconnect(address, deviceName)
                    } else {
                        _connectionState.value = if (status != BluetoothGatt.GATT_SUCCESS && !manualDisconnect) {
                            BleConnectionState.Error("BLE disconnected (status $status)")
                        } else {
                            BleConnectionState.Disconnected
                        }
                    }
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            mainHandler.post {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    currentMtu = mtu
                    onLog("BLE", "MTU negotiated: $mtu bytes")
                }
                triggerDiscoverServicesOnce(gatt)
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            mainHandler.post {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    _connectionState.value = BleConnectionState.Error("GATT discovery failed ($status)")
                    return@post
                }

                val targetServiceUuid = runCatching { UUID.fromString(activeSettings.serviceUuid) }.getOrNull()
                val targetRxUuid = runCatching { UUID.fromString(activeSettings.rxCharacteristicUuid) }.getOrNull()

                val targetService = targetServiceUuid?.let { gatt.getService(it) }
                val foundChar = targetService?.let { service ->
                    targetRxUuid?.let { service.getCharacteristic(it) }
                        ?: service.characteristics.firstOrNull { isWritable(it) }
                } ?: gatt.services.flatMap { it.characteristics }.firstOrNull { char ->
                    targetRxUuid != null && char.uuid == targetRxUuid && isWritable(char)
                }

                if (foundChar == null) {
                    onLog("BLE", "BLE UART RX characteristic not found (${activeSettings.rxCharacteristicUuid})")
                    _connectionState.value = BleConnectionState.Error(
                        "BLE UART RX characteristic not found on device"
                    )
                    return@post
                }

                rxCharacteristic = foundChar
                runCatching { gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH) }

                val name = runCatching { gatt.device.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: lastTargetName
                val addr = gatt.device.address
                _connectionState.value = BleConnectionState.Connected(
                    deviceName = name,
                    address = addr,
                    mtu = currentMtu
                )
                onLog("BLE", "Ready to stream to $name (MTU=$currentMtu)")
                startRssiPolling()
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            mainHandler.post {
                writeWatchdogJob?.cancel()
                writeWatchdogJob = null
                isWriting = false
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    onLog("BLE", "BLE write error (status=$status)")
                }
                drainWriteQueue()
            }
        }

        override fun onReadRemoteRssi(gatt: BluetoothGatt, rssi: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                mainHandler.post {
                    val cur = _connectionState.value
                    if (cur is BleConnectionState.Connected) {
                        _connectionState.value = cur.copy(rssi = rssi)
                    }
                }
            }
        }
    }

    private fun isWritable(char: BluetoothGattCharacteristic): Boolean {
        val props = char.properties
        return (props and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
            (props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
    }

    @SuppressLint("MissingPermission")
    private fun startRssiPolling() {
        rssiJob?.cancel()
        rssiJob = scope.launch {
            while (_connectionState.value is BleConnectionState.Connected) {
                if (hasConnectPermission()) {
                    runCatching { activeGatt?.readRemoteRssi() }
                }
                delay(4000)
            }
        }
    }

    private fun scheduleReconnect(address: String, name: String) {
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(3500)
            if (!manualDisconnect && _connectionState.value !is BleConnectionState.Connected) {
                connect(address, name)
            }
        }
    }

    fun sendPayload(payload: String): Boolean {
        val gatt = activeGatt
        val char = rxCharacteristic
        if (gatt == null || char == null || _connectionState.value !is BleConnectionState.Connected) {
            return false
        }
        if (!hasConnectPermission()) return false

        // Coalesce stale pending frames so the ST7735S TFT always gets the freshest telemetry
        if (!isWriting) {
            writeQueue.clear()
        } else if (writeQueue.size > 6) {
            writeQueue.clear()
        }

        val bytes = payload.toByteArray(Charsets.UTF_8)
        val maxChunk = (currentMtu - 3).coerceAtLeast(20)
        var offset = 0
        while (offset < bytes.size) {
            val end = minOf(offset + maxChunk, bytes.size)
            writeQueue.offer(bytes.copyOfRange(offset, end))
            offset = end
        }
        _lastTxPayload.value = payload.trim()
        _lastTxTimestamp.value = System.currentTimeMillis()
        _packetsSent.value = _packetsSent.value + 1
        drainWriteQueue()
        return true
    }

    @SuppressLint("MissingPermission")
    private fun drainWriteQueue() {
        if (isWriting) return
        val next = writeQueue.poll() ?: return
        val gatt = activeGatt ?: return
        val char = rxCharacteristic ?: return
        if (!hasConnectPermission()) return

        isWriting = true
        val useNoResp = (char.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
        val writeType = if (useNoResp) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }

        val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(char, next, writeType) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            char.value = next
            @Suppress("DEPRECATION")
            char.writeType = writeType
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(char)
        }

        if (!started) {
            isWriting = false
            onLog("BLE", "Failed to start BLE chunk write")
        } else {
            writeWatchdogJob?.cancel()
            writeWatchdogJob = scope.launch {
                delay(1800L)
                if (isWriting) {
                    isWriting = false
                    drainWriteQueue()
                }
            }
        }
    }
}
