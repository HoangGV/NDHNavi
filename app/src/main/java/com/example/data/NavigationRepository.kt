package com.example.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import com.example.ble.Esp32BleManager
import com.example.ble.OledPacketEncoder
import com.example.model.BleConnectionState
import com.example.model.GeoPoint
import com.example.model.HudSettings
import com.example.model.ManeuverType
import com.example.model.NavigationSourceMode
import com.example.model.NavigationState
import com.example.model.OsmRoute
import com.example.model.PlaceSearchResult
import com.example.model.TransmissionLogEntry
import com.example.osm.OsmApiService
import com.example.osm.OsmMiniMapProjector
import com.example.parser.GoogleMapsNotificationParser
import com.example.service.BleBridgeForegroundService
import com.example.service.MapsNavigationListenerService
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
    val offlineRouteStore = com.example.osm.OfflineRouteStore(appContext)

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

    private val _isSimulationPaused = MutableStateFlow(false)
    val isSimulationPaused: StateFlow<Boolean> = _isSimulationPaused.asStateFlow()

    private val _currentClock = MutableStateFlow(OledPacketEncoder.formatCurrentClock())
    val currentClock: StateFlow<String> = _currentClock.asStateFlow()

    // Built-in free OSM routing & search states
    private val _searchResults = MutableStateFlow<List<PlaceSearchResult>>(emptyList())
    val searchResults: StateFlow<List<PlaceSearchResult>> = _searchResults.asStateFlow()

    private val _isSearchingPlaces = MutableStateFlow(false)
    val isSearchingPlaces: StateFlow<Boolean> = _isSearchingPlaces.asStateFlow()

    private val _selectedDestination = MutableStateFlow<PlaceSearchResult?>(null)
    val selectedDestination: StateFlow<PlaceSearchResult?> = _selectedDestination.asStateFlow()

    private val _previewRoute = MutableStateFlow<OsmRoute?>(null)
    val previewRoute: StateFlow<OsmRoute?> = _previewRoute.asStateFlow()

    private val _isCalculatingRoute = MutableStateFlow(false)
    val isCalculatingRoute: StateFlow<Boolean> = _isCalculatingRoute.asStateFlow()

    private val _osmErrorMessage = MutableStateFlow<String?>(null)
    val osmErrorMessage: StateFlow<String?> = _osmErrorMessage.asStateFlow()

    private val _activeOsmRoute = MutableStateFlow<OsmRoute?>(null)
    val activeOsmRoute: StateFlow<OsmRoute?> = _activeOsmRoute.asStateFlow()

    // Offline trips & tile storage management
    private val _savedOfflineRoutes = MutableStateFlow<List<com.example.model.SavedOfflineRoute>>(emptyList())
    val savedOfflineRoutes: StateFlow<List<com.example.model.SavedOfflineRoute>> = _savedOfflineRoutes.asStateFlow()

    private val _isDownloadingOffline = MutableStateFlow(false)
    val isDownloadingOffline: StateFlow<Boolean> = _isDownloadingOffline.asStateFlow()

    private val _offlineDownloadProgress = MutableStateFlow<String?>(null)
    val offlineDownloadProgress: StateFlow<String?> = _offlineDownloadProgress.asStateFlow()

    private val _offlineStorageBytes = MutableStateFlow(0L)
    val offlineStorageBytes: StateFlow<Long> = _offlineStorageBytes.asStateFlow()

    private var simulationJob: Job? = null
    private var simulationStepIndex = 0
    private var simulationDistanceMeters = 0.0
    private var heartbeatJob: Job? = null
    private var clockJob: Job? = null
    private var rerouteJob: Job? = null
    private var lastRerouteAttemptMillis = 0L
    private var lastSentPacket: String = ""
    private var lastSentMiniMap: String = ""
    private var lastGoogleMapsState: NavigationState? = null

    private val demoGoogleMapsSteps: List<NavigationState> = listOf(
        NavigationState(
            isNavigating = true,
            isOsmMode = false,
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
            isOsmMode = false,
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
            isOsmMode = false,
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
            isOsmMode = false,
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
            isOsmMode = false,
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
        appendLog("SYS", "NDH Navi sẵn sàng.")
        restorePersistedActiveRoute()
        refreshOfflineRoutes()

        scope.launch {
            var prevMode: NavigationSourceMode? = null
            settingsRepository.settingsFlow.collect { newSettings ->
                _settings.value = newSettings
                bleManager.updateSettings(newSettings)

                val needGps = newSettings.gpsTelemetryEnabled ||
                    newSettings.navigationSourceMode == NavigationSourceMode.OSM_MINIMAP
                if (needGps && gpsTracker.hasLocationPermission()) {
                    gpsTracker.start()
                } else if (!newSettings.gpsTelemetryEnabled && _activeOsmRoute.value == null) {
                    gpsTracker.stop()
                }

                if (prevMode != null && prevMode != newSettings.navigationSourceMode) {
                    onNavigationModeChanged(newSettings.navigationSourceMode)
                }
                prevMode = newSettings.navigationSourceMode
            }
        }

        // Persist last connected BLE device & manage ForegroundService
        scope.launch {
            bleManager.connectionState.collect { state ->
                when (state) {
                    is BleConnectionState.Connected -> {
                        settingsRepository.saveLastConnectedDevice(state.address, state.deviceName)
                        startBridgeForegroundService()
                        sendOrientationPacket()
                        transmitCurrentState(force = true)
                    }
                    is BleConnectionState.Disconnected, is BleConnectionState.Error -> {
                        stopBridgeForegroundService()
                    }
                    else -> Unit
                }
            }
        }

        // Live GPS position & speed updates -> drive active OSM navigation OR Google Maps speed
        scope.launch {
            combine(
                gpsTracker.currentLocation,
                gpsTracker.bearingDegrees,
                gpsTracker.speedKmh,
                gpsTracker.traveledMeters
            ) { loc, bearing, spd, dist ->
                GpsSnapshot(loc, bearing, spd, dist)
            }.collect { gps ->
                val activeRoute = _activeOsmRoute.value
                if (_settings.value.isOsmMiniMapDefault && activeRoute != null && !_isSimulating.value) {
                    val pos = gps.location ?: activeRoute.origin
                    val updated = OsmMiniMapProjector.computeNavigationState(
                        route = activeRoute,
                        vehiclePos = pos,
                        gpsBearingDeg = gps.bearing,
                        speedKmh = gps.speedKmh,
                        isSimulation = false
                    )
                    _navigationState.value = updated
                    transmitCurrentState(force = false)
                    if (updated.isOffRoute) {
                        tryOnlineReroute(pos, activeRoute)
                    }
                } else if (!_isSimulating.value) {
                    val cur = _navigationState.value
                    if (cur.isNavigating && !cur.isOsmMode) {
                        val effectiveTraveled = maxOf(cur.traveledDistanceMeters, gps.traveledMeters)
                        _navigationState.value = cur.copy(
                            speedKmh = gps.speedKmh,
                            traveledDistanceMeters = effectiveTraveled,
                            traveledDistance = GoogleMapsNotificationParser.formatMeters(effectiveTraveled)
                        )
                    } else if (!cur.isNavigating) {
                        _navigationState.value = cur.copy(
                            speedKmh = gps.speedKmh,
                            vehiclePosition = gps.location
                        )
                    }
                }
            }
        }

        startClockLoop()
        startHeartbeatLoop()
    }

    private data class GpsSnapshot(
        val location: GeoPoint?,
        val bearing: Float?,
        val speedKmh: Int?,
        val traveledMeters: Int
    )

    private fun onNavigationModeChanged(newMode: NavigationSourceMode) {
        if (_isSimulating.value) {
            stopSimulation()
        }
        sendOrientationPacket()
        if (newMode == NavigationSourceMode.GOOGLE_MAPS) {
            _activeOsmRoute.value = null
            // Immediately display any active Google Maps notification even without ESP32
            val cached = lastGoogleMapsState
            if (cached != null && cached.isNavigating) {
                _navigationState.value = cached
            } else {
                _navigationState.value = NavigationState(isNavigating = false, isOsmMode = false)
            }
            MapsNavigationListenerService.pullActiveMapsNotifications()
        } else {
            // Switched to OSM Mini-Map mode
            val route = _activeOsmRoute.value
            if (route != null) {
                val pos = gpsTracker.currentLocation.value ?: route.origin
                _navigationState.value = OsmMiniMapProjector.computeNavigationState(
                    route = route,
                    vehiclePos = pos,
                    gpsBearingDeg = gpsTracker.bearingDegrees.value,
                    speedKmh = gpsTracker.speedKmh.value
                )
            } else {
                _navigationState.value = NavigationState(
                    isNavigating = false,
                    isOsmMode = true,
                    speedKmh = gpsTracker.speedKmh.value,
                    vehiclePosition = gpsTracker.currentLocation.value
                )
            }
        }
        transmitCurrentState(force = true)
    }

    fun setNotificationListenerConnected(connected: Boolean) {
        if (_isNotificationListenerConnected.value != connected) {
            _isNotificationListenerConnected.value = connected
        }
    }

    fun pullActiveGoogleMapsNotification() {
        MapsNavigationListenerService.pullActiveMapsNotifications()
    }

    // --- Built-in Free OSM Search & Turn-by-Turn Navigation ---

    fun searchOsmPlaces(query: String) {
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _searchResults.value = emptyList()
            _osmErrorMessage.value = null
            return
        }
        scope.launch {
            _isSearchingPlaces.value = true
            _osmErrorMessage.value = null
            val bias = gpsTracker.currentLocation.value ?: gpsTracker.seedLastKnownLocation()
                ?: DEFAULT_FALLBACK_ORIGIN
            val results = OsmApiService.searchPlaces(trimmed, bias)
            _searchResults.value = results
            if (results.isEmpty()) {
                _osmErrorMessage.value = "NOT_FOUND"
            }
            _isSearchingPlaces.value = false
        }
    }

    fun clearOsmSearchResults() {
        _searchResults.value = emptyList()
    }

    fun selectOsmDestination(place: PlaceSearchResult) {
        _selectedDestination.value = place
        _searchResults.value = emptyList()
        _osmErrorMessage.value = null
        calculatePreviewRoute(place.point, place.shortName)
    }

    fun selectDestinationByMapTap(point: GeoPoint) {
        scope.launch {
            val fallbackName = String.format(java.util.Locale.US, "%.4f, %.4f", point.lat, point.lon)
            val resolvedName = OsmApiService.reverseGeocode(point) ?: fallbackName
            val place = PlaceSearchResult(
                displayName = resolvedName,
                shortName = resolvedName,
                subtitle = fallbackName,
                point = point
            )
            _selectedDestination.value = place
            _searchResults.value = emptyList()
            calculatePreviewRoute(point, resolvedName)
        }
    }

    private fun calculatePreviewRoute(destination: GeoPoint, destName: String) {
        scope.launch {
            _isCalculatingRoute.value = true
            _osmErrorMessage.value = null
            val origin = gpsTracker.currentLocation.value
                ?: gpsTracker.seedLastKnownLocation()
                ?: DEFAULT_FALLBACK_ORIGIN
            val route = OsmApiService.fetchRoute(origin, destination, destName)
            if (route != null) {
                _previewRoute.value = route
            } else {
                _previewRoute.value = null
                _osmErrorMessage.value = "ROUTE_ERROR"
            }
            _isCalculatingRoute.value = false
        }
    }

    private fun restorePersistedActiveRoute() {
        val restored = offlineRouteStore.loadActiveRoute() ?: return
        _activeOsmRoute.value = restored
        _previewRoute.value = restored
        val startPos = gpsTracker.currentLocation.value
            ?: gpsTracker.seedLastKnownLocation()
            ?: restored.origin
        val state = OsmMiniMapProjector.computeNavigationState(
            route = restored,
            vehiclePos = startPos,
            gpsBearingDeg = gpsTracker.bearingDegrees.value,
            speedKmh = gpsTracker.speedKmh.value,
            isSimulation = false
        )
        _navigationState.value = state
        appendLog("SYS", "Đã khôi phục tuyến đang đi: ${restored.destinationName}")
    }

    private fun tryOnlineReroute(currentPos: GeoPoint, currentRoute: OsmRoute) {
        val now = System.currentTimeMillis()
        if (rerouteJob?.isActive == true || now - lastRerouteAttemptMillis < 12_000L) return
        lastRerouteAttemptMillis = now
        rerouteJob = scope.launch {
            val newRoute = OsmApiService.fetchRoute(
                origin = currentPos,
                destination = currentRoute.destination,
                destinationName = currentRoute.destinationName
            )
            if (newRoute != null && _activeOsmRoute.value != null) {
                _activeOsmRoute.value = newRoute
                _previewRoute.value = newRoute
                offlineRouteStore.saveActiveRoute(newRoute)
                val refreshed = OsmMiniMapProjector.computeNavigationState(
                    route = newRoute,
                    vehiclePos = currentPos,
                    gpsBearingDeg = gpsTracker.bearingDegrees.value,
                    speedKmh = gpsTracker.speedKmh.value,
                    isSimulation = false
                )
                _navigationState.value = refreshed
                transmitCurrentState(force = true)
                appendLog("MAP", "Đã tự tính lại tuyến mới tới ${newRoute.destinationName}")
            }
            // If offline (newRoute == null), live Offline Rejoin Guidance remains active automatically!
        }
    }

    fun startOsmNavigation(routeOverride: OsmRoute? = null) {
        val route = routeOverride ?: _previewRoute.value ?: return
        if (_isSimulating.value) stopSimulation()
        _previewRoute.value = route
        _activeOsmRoute.value = route
        offlineRouteStore.saveActiveRoute(route)
        if (gpsTracker.hasLocationPermission()) {
            gpsTracker.start()
        }
        val currentLoc = gpsTracker.currentLocation.value
        val startPos = if (currentLoc != null && OsmMiniMapProjector.isPointNearPolyline(route.polyline, currentLoc, 500.0)) {
            currentLoc
        } else {
            route.origin
        }
        val state = OsmMiniMapProjector.computeNavigationState(
            route = route,
            vehiclePos = startPos,
            gpsBearingDeg = gpsTracker.bearingDegrees.value,
            speedKmh = gpsTracker.speedKmh.value,
            isSimulation = false
        )
        _navigationState.value = state
        sendOrientationPacket()
        transmitCurrentState(force = true)
    }

    fun stopOsmNavigation() {
        if (_isSimulating.value) stopSimulation()
        rerouteJob?.cancel()
        _activeOsmRoute.value = null
        offlineRouteStore.clearActiveRoute()
        _navigationState.value = NavigationState(
            isNavigating = false,
            isOsmMode = true,
            speedKmh = gpsTracker.speedKmh.value,
            vehiclePosition = gpsTracker.currentLocation.value
        )
        transmitCurrentState(force = true)
    }

    fun clearSelectedDestination() {
        stopOsmNavigation()
        _selectedDestination.value = null
        _previewRoute.value = null
        _osmErrorMessage.value = null
    }

    // --- Offline Pre-Downloaded Routes & Tile Cache ---

    fun refreshOfflineRoutes() {
        _savedOfflineRoutes.value = offlineRouteStore.listSavedRoutes()
        _offlineStorageBytes.value = offlineRouteStore.totalOfflineStorageBytes()
    }

    fun downloadOfflineRouteForPlace(place: PlaceSearchResult) {
        if (_isDownloadingOffline.value) return
        scope.launch {
            _isDownloadingOffline.value = true
            _offlineDownloadProgress.value = "0%"
            val origin = gpsTracker.currentLocation.value
                ?: gpsTracker.seedLastKnownLocation()
                ?: DEFAULT_FALLBACK_ORIGIN
            val route = OsmApiService.fetchRoute(origin, place.point, place.shortName)
            if (route != null) {
                offlineRouteStore.downloadAndSaveOfflineRoute(route) { done, total ->
                    val pct = if (total > 0) (done * 100 / total) else 100
                    _offlineDownloadProgress.value = "$pct% ($done/$total)"
                }
                refreshOfflineRoutes()
            }
            _offlineDownloadProgress.value = null
            _isDownloadingOffline.value = false
        }
    }

    fun downloadCurrentPreviewRouteOffline() {
        val route = _previewRoute.value ?: _activeOsmRoute.value ?: return
        if (_isDownloadingOffline.value) return
        scope.launch {
            _isDownloadingOffline.value = true
            _offlineDownloadProgress.value = "0%"
            offlineRouteStore.downloadAndSaveOfflineRoute(route) { done, total ->
                val pct = if (total > 0) (done * 100 / total) else 100
                _offlineDownloadProgress.value = "$pct% ($done/$total)"
            }
            refreshOfflineRoutes()
            _offlineDownloadProgress.value = null
            _isDownloadingOffline.value = false
        }
    }

    fun startSavedOfflineRoute(saved: com.example.model.SavedOfflineRoute) {
        scope.launch {
            if (_settings.value.navigationSourceMode != NavigationSourceMode.OSM_MINIMAP) {
                settingsRepository.updateNavigationSourceMode(NavigationSourceMode.OSM_MINIMAP)
            }
            startOsmNavigation(saved.route)
        }
    }

    fun deleteSavedOfflineRoute(id: String) {
        offlineRouteStore.deleteSavedRoute(id)
        refreshOfflineRoutes()
    }

    fun clearOfflineTileCache() {
        offlineRouteStore.clearTileCache()
        refreshOfflineRoutes()
    }

    // --- Google Maps Notification Listener (works WITHOUT ESP32 connected!) ---

    fun onGoogleMapsNotification(
        packageName: String,
        title: String,
        text: String,
        subText: String,
        bigText: String,
        extraLines: List<String> = emptyList(),
        largeIcon: Bitmap?
    ) {
        val parsed = GoogleMapsNotificationParser.parse(
            packageName = packageName,
            title = title,
            text = text,
            subText = subText,
            bigText = bigText,
            extraLines = extraLines,
            largeIcon = largeIcon,
            previousState = lastGoogleMapsState ?: _navigationState.value,
            gpsTraveledMeters = if (_settings.value.gpsTelemetryEnabled) gpsTracker.traveledMeters.value else null,
            gpsSpeedKmh = if (_settings.value.gpsTelemetryEnabled) gpsTracker.speedKmh.value else null
        ) ?: return

        lastGoogleMapsState = parsed

        // Only push to UI if Google Maps mode is active (when OSM mode is OFF in Settings)
        if (_settings.value.navigationSourceMode != NavigationSourceMode.GOOGLE_MAPS) {
            return
        }

        if (_isSimulating.value) {
            stopSimulation()
        }

        val prev = _navigationState.value
        val changed = !prev.isNavigating ||
            prev.maneuver != parsed.maneuver ||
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
        lastGoogleMapsState = null
        if (_isSimulating.value) return
        if (_settings.value.navigationSourceMode != NavigationSourceMode.GOOGLE_MAPS) return
        if (_navigationState.value.isNavigating) {
            _navigationState.value = NavigationState(
                isNavigating = false,
                isOsmMode = false,
                updatedAtMillis = System.currentTimeMillis()
            )
            appendLog("MAP", "Google Maps đã kết thúc dẫn đường")
            transmitCurrentState(force = true)
        }
    }

    // --- Demo Simulation (supports BOTH OSM Mini-Map Portrait & Google Maps Landscape!) ---

    fun startSimulation() {
        if (_isSimulating.value) {
            _isSimulationPaused.value = false
            return
        }
        _isSimulating.value = true
        _isSimulationPaused.value = false
        simulationStepIndex = 0
        simulationDistanceMeters = 0.0
        simulationJob?.cancel()

        if (_settings.value.isOsmMiniMapDefault) {
            val demoRoute = _activeOsmRoute.value ?: _previewRoute.value ?: OsmMiniMapProjector.buildDefaultDemoRoute()
            _activeOsmRoute.value = demoRoute
            if (_previewRoute.value == null) _previewRoute.value = demoRoute
            val totalM = OsmMiniMapProjector.totalPolylineMeters(demoRoute.polyline).coerceAtLeast(10.0)
            simulationJob = scope.launch {
                while (_isSimulating.value && _settings.value.isOsmMiniMapDefault) {
                    if (_isSimulationPaused.value) {
                        delay(150L)
                        continue
                    }
                    emitOsmSimulationAtDistance(demoRoute, simulationDistanceMeters, totalM)
                    delay(1000L)
                    if (!_isSimulationPaused.value) {
                        val nextDist = simulationDistanceMeters + 12.0
                        simulationDistanceMeters = if (nextDist > totalM) 0.0 else nextDist
                    }
                }
            }
        } else {
            simulationJob = scope.launch {
                while (_isSimulating.value && !_settings.value.isOsmMiniMapDefault) {
                    if (_isSimulationPaused.value) {
                        delay(150L)
                        continue
                    }
                    val step = demoGoogleMapsSteps[simulationStepIndex].copy(updatedAtMillis = System.currentTimeMillis())
                    _navigationState.value = step
                    transmitCurrentState(force = true)
                    delay(4000L)
                    if (!_isSimulationPaused.value) {
                        simulationStepIndex = (simulationStepIndex + 1) % demoGoogleMapsSteps.size
                    }
                }
            }
        }
    }

    private fun emitOsmSimulationAtDistance(route: OsmRoute, distanceMeters: Double, totalMeters: Double) {
        val clamped = distanceMeters.coerceIn(0.0, totalMeters)
        val (pos, _) = OsmMiniMapProjector.interpolateAlongPolyline(route.polyline, clamped)
        val progressSteps = ((clamped / totalMeters.coerceAtLeast(1.0)) * 100.0).toInt().coerceIn(0, 100)
        val spd = OsmMiniMapProjector.interpolateSpeedDemo(progressSteps, 100)
        val state = OsmMiniMapProjector.computeNavigationState(
            route = route,
            vehiclePos = pos,
            speedKmh = spd,
            forcedDistanceMeters = clamped,
            isSimulation = true
        )
        _navigationState.value = state
        transmitCurrentState(force = true)
    }

    fun toggleSimulationPause() {
        if (!_isSimulating.value) {
            startSimulation()
            return
        }
        _isSimulationPaused.value = !_isSimulationPaused.value
    }

    fun stepSimulationByMeters(deltaMeters: Double) {
        if (_settings.value.isOsmMiniMapDefault) {
            val demoRoute = _activeOsmRoute.value ?: _previewRoute.value ?: OsmMiniMapProjector.buildDefaultDemoRoute()
            _activeOsmRoute.value = demoRoute
            if (_previewRoute.value == null) _previewRoute.value = demoRoute
            val totalM = OsmMiniMapProjector.totalPolylineMeters(demoRoute.polyline).coerceAtLeast(10.0)
            if (!_isSimulating.value) {
                startSimulation()
            }
            _isSimulationPaused.value = true
            simulationDistanceMeters = (simulationDistanceMeters + deltaMeters).coerceIn(0.0, totalM)
            emitOsmSimulationAtDistance(demoRoute, simulationDistanceMeters, totalM)
        } else {
            if (!_isSimulating.value) {
                startSimulation()
            }
            _isSimulationPaused.value = true
            val dir = if (deltaMeters >= 0.0) 1 else -1
            simulationStepIndex = (simulationStepIndex + dir + demoGoogleMapsSteps.size) % demoGoogleMapsSteps.size
            val step = demoGoogleMapsSteps[simulationStepIndex].copy(updatedAtMillis = System.currentTimeMillis())
            _navigationState.value = step
            transmitCurrentState(force = true)
        }
    }

    fun stopSimulation() {
        if (!_isSimulating.value) return
        _isSimulating.value = false
        _isSimulationPaused.value = false
        simulationDistanceMeters = 0.0
        simulationJob?.cancel()
        simulationJob = null
        val isOsm = _settings.value.isOsmMiniMapDefault
        if (isOsm && _previewRoute.value == null) {
            _activeOsmRoute.value = null
        }
        _navigationState.value = NavigationState(
            isNavigating = false,
            isOsmMode = isOsm,
            speedKmh = gpsTracker.speedKmh.value,
            vehiclePosition = gpsTracker.currentLocation.value,
            updatedAtMillis = System.currentTimeMillis()
        )
        transmitCurrentState(force = true)
    }

    fun stepSimulationNext() {
        stepSimulationByMeters(10.0)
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
        transmitCurrentState(force = true)
    }

    private fun sendOrientationPacket() {
        if (bleManager.connectionState.value is BleConnectionState.Connected) {
            bleManager.sendPayload(OledPacketEncoder.encodeOrientationPacket(_settings.value.navigationSourceMode))
        }
    }

    fun transmitCurrentState(force: Boolean = true): String {
        val state = _navigationState.value
        val cfg = _settings.value
        val packet = OledPacketEncoder.encode(state, cfg, _currentClock.value)
        if (bleManager.connectionState.value is BleConnectionState.Connected) {
            if (force || packet != lastSentPacket) {
                val ok = bleManager.sendPayload(packet)
                if (ok) {
                    lastSentPacket = packet
                }
            }
            if (cfg.isOsmMiniMapDefault && state.isNavigating) {
                val mapPacket = OledPacketEncoder.encodeMiniMapPacket(state)
                if (mapPacket != null && (force || mapPacket != lastSentMiniMap)) {
                    if (bleManager.sendPayload(mapPacket)) {
                        lastSentMiniMap = mapPacket
                    }
                }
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
                    transmitCurrentState(force = true)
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

    companion object {
        // Default fallback origin (Ho Chi Minh City center) if GPS fix is not yet available
        val DEFAULT_FALLBACK_ORIGIN = GeoPoint(10.7769, 106.7009)
    }
}
