package com.example

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.NaviHudViewModel
import com.example.ui.components.CompactStatusIndicator
import com.example.ui.components.NdhNaviBrandMark
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.stringsFor
import com.example.ui.screens.HudDashboardScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.NaviHudTheme
import kotlinx.coroutines.launch

const val ROUTE_HOME = "home"
const val ROUTE_SETTINGS = "settings"

private data class NavDestinationItem(
    val route: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NdhNaviAppRoot()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NdhNaviAppRoot(viewModel: NaviHudViewModel = viewModel()) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val navigationState by viewModel.navigationState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val bleState by viewModel.connectionState.collectAsStateWithLifecycle()
    val discoveredDevices by viewModel.discoveredDevices.collectAsStateWithLifecycle()
    val isSimulating by viewModel.isSimulating.collectAsStateWithLifecycle()
    val isSimulationPaused by viewModel.isSimulationPaused.collectAsStateWithLifecycle()
    val currentClock by viewModel.currentClock.collectAsStateWithLifecycle()
    val hasNotificationAccess by viewModel.hasNotificationAccess.collectAsStateWithLifecycle()
    val isListenerActive by viewModel.isListenerActive.collectAsStateWithLifecycle()
    val hasBlePermissions by viewModel.hasBlePermissions.collectAsStateWithLifecycle()
    val hasLocationPermission by viewModel.hasLocationPermission.collectAsStateWithLifecycle()
    val isBluetoothEnabled by viewModel.isBluetoothEnabled.collectAsStateWithLifecycle()

    // OSM states
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val isSearchingPlaces by viewModel.isSearchingPlaces.collectAsStateWithLifecycle()
    val selectedDestination by viewModel.selectedDestination.collectAsStateWithLifecycle()
    val previewRoute by viewModel.previewRoute.collectAsStateWithLifecycle()
    val isCalculatingRoute by viewModel.isCalculatingRoute.collectAsStateWithLifecycle()
    val osmErrorMessage by viewModel.osmErrorMessage.collectAsStateWithLifecycle()
    val activeOsmRoute by viewModel.activeOsmRoute.collectAsStateWithLifecycle()
    val currentLocation by viewModel.currentLocation.collectAsStateWithLifecycle()

    // Offline pre-downloaded routes states
    val savedOfflineRoutes by viewModel.savedOfflineRoutes.collectAsStateWithLifecycle()
    val offlineSearchResults by viewModel.offlineSearchResults.collectAsStateWithLifecycle()
    val isSearchingOfflinePlaces by viewModel.isSearchingOfflinePlaces.collectAsStateWithLifecycle()
    val isDownloadingOffline by viewModel.isDownloadingOffline.collectAsStateWithLifecycle()
    val offlineDownloadProgress by viewModel.offlineDownloadProgress.collectAsStateWithLifecycle()
    val offlineStorageBytes by viewModel.offlineStorageBytes.collectAsStateWithLifecycle()

    val strings = remember(settings.language) { stringsFor(settings.language) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissionsState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val postNotificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissionsState()
    }

    val blePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        viewModel.refreshPermissionsState()
        if (results.values.all { it }) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                postNotificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            viewModel.startBleScan()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(strings.snackNeedBlePermission)
            }
        }
    }

    val enableBluetoothLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshPermissionsState()
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.setGpsTelemetryEnabled(granted)
        viewModel.refreshPermissionsState()
        if (!granted) {
            scope.launch {
                snackbarHostState.showSnackbar(strings.snackNeedLocationPermission)
            }
        }
    }

    val openNotificationListenerSettings = {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }.onFailure {
            scope.launch {
                snackbarHostState.showSnackbar(strings.snackOpenNotificationSettingsHelp)
            }
        }
        Unit
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: ROUTE_HOME

    val destinations = remember {
        listOf(
            NavDestinationItem(
                route = ROUTE_HOME,
                selectedIcon = Icons.Filled.Navigation,
                unselectedIcon = Icons.Outlined.Navigation,
                testTag = "nav_tab_home"
            ),
            NavDestinationItem(
                route = ROUTE_SETTINGS,
                selectedIcon = Icons.Filled.Settings,
                unselectedIcon = Icons.Outlined.Settings,
                testTag = "nav_tab_settings"
            )
        )
    }

    val tabLabel: (String) -> String = { route ->
        when (route) {
            ROUTE_HOME -> strings.tabHome
            ROUTE_SETTINGS -> strings.tabSettings
            else -> strings.tabHome
        }
    }

    val navigateToRoute: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    CompositionLocalProvider(LocalAppStrings provides strings) {
        NaviHudTheme(darkTheme = settings.darkTheme) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavRail = maxWidth >= 600.dp

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    topBar = {
                        Column(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                            TopAppBar(
                                title = { NdhNaviBrandMark() },
                                actions = {
                                    CompactStatusIndicator(
                                        bleState = bleState,
                                        isSimulating = isSimulating,
                                        onClick = { navigateToRoute(ROUTE_SETTINGS) },
                                        modifier = Modifier.padding(end = 12.dp)
                                    )
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.background,
                                    titleContentColor = MaterialTheme.colorScheme.onBackground
                                )
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    },
                    bottomBar = {
                        if (!useNavRail) {
                            Column {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 0.dp,
                                    windowInsets = WindowInsets.navigationBars
                                ) {
                                    destinations.forEach { dest ->
                                        val selected = currentRoute == dest.route
                                        val label = tabLabel(dest.route)
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { navigateToRoute(dest.route) },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                    contentDescription = label
                                                )
                                            },
                                            label = { Text(label, maxLines = 1) },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                            ),
                                            modifier = Modifier.testTag(dest.testTag)
                                        )
                                    }
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useNavRail) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                            ) {
                                destinations.forEach { dest ->
                                    val selected = currentRoute == dest.route
                                    val label = tabLabel(dest.route)
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { navigateToRoute(dest.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = label
                                            )
                                        },
                                        label = { Text(label) },
                                        modifier = Modifier.testTag(dest.testTag)
                                    )
                                }
                            }
                        }

                        Box(modifier = Modifier.weight(1f)) {
                            NavHost(
                                navController = navController,
                                startDestination = ROUTE_HOME
                            ) {
                                composable(ROUTE_HOME) {
                                    HudDashboardScreen(
                                        navigationState = navigationState,
                                        settings = settings,
                                        currentClock = currentClock,
                                        isSimulating = isSimulating,
                                        isSimulationPaused = isSimulationPaused,
                                        hasNotificationAccess = hasNotificationAccess,
                                        searchResults = searchResults,
                                        isSearchingPlaces = isSearchingPlaces,
                                        selectedDestination = selectedDestination,
                                        previewRoute = previewRoute,
                                        isCalculatingRoute = isCalculatingRoute,
                                        osmErrorMessage = osmErrorMessage,
                                        activeOsmRoute = activeOsmRoute,
                                        currentLocation = currentLocation,
                                        onSearchPlaces = { viewModel.searchOsmPlaces(it) },
                                        onSelectDestination = { viewModel.selectOsmDestination(it) },
                                        onMapTap = { viewModel.selectDestinationByMapTap(it) },
                                        onStartOsmNavigation = {
                                            if (!hasLocationPermission) {
                                                locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                                            }
                                            viewModel.startOsmNavigation()
                                        },
                                        onStopOsmNavigation = { viewModel.stopOsmNavigation() },
                                        onClearDestination = { viewModel.clearSelectedDestination() },
                                        onStartSimulation = { viewModel.setSimulationEnabled(true) },
                                        onToggleSimulationPause = { viewModel.toggleSimulationPause() },
                                        onStepSimulationBackward = { viewModel.stepSimulationBackward10m() },
                                        onStepSimulationForward = { viewModel.stepSimulationForward10m() },
                                        onRefreshGoogleMaps = { viewModel.pullActiveGoogleMapsNotification() }
                                    )
                                }

                                composable(ROUTE_SETTINGS) {
                                    SettingsScreen(
                                        settings = settings,
                                        bleState = bleState,
                                        discoveredDevices = discoveredDevices,
                                        isSimulating = isSimulating,
                                        hasNotificationAccess = hasNotificationAccess,
                                        isListenerConnected = isListenerActive,
                                        hasBlePermissions = hasBlePermissions,
                                        isBluetoothEnabled = isBluetoothEnabled,
                                        hasLocationPermission = hasLocationPermission,
                                        savedOfflineRoutes = savedOfflineRoutes,
                                        hasCurrentRoute = previewRoute != null || activeOsmRoute != null,
                                        offlineSearchResults = offlineSearchResults,
                                        isSearchingOfflinePlaces = isSearchingOfflinePlaces,
                                        isDownloadingOffline = isDownloadingOffline,
                                        offlineDownloadProgress = offlineDownloadProgress,
                                        offlineStorageBytes = offlineStorageBytes,
                                        onNavigationSourceModeChange = { viewModel.setNavigationSourceMode(it) },
                                        onSearchOfflinePlaces = { viewModel.searchOfflinePlaces(it) },
                                        onDownloadOfflinePlace = { place ->
                                            viewModel.downloadOfflineRouteForPlace(place)
                                            scope.launch {
                                                snackbarHostState.showSnackbar(strings.snackOfflineSaved)
                                            }
                                        },
                                        onDownloadCurrentRouteOffline = {
                                            viewModel.downloadCurrentPreviewRouteOffline()
                                            scope.launch {
                                                snackbarHostState.showSnackbar(strings.snackOfflineSaved)
                                            }
                                        },
                                        onStartSavedOfflineRoute = { saved ->
                                            viewModel.startSavedOfflineRoute(saved)
                                            navigateToRoute(ROUTE_HOME)
                                            scope.launch {
                                                snackbarHostState.showSnackbar(strings.snackOfflineStarted(saved.title))
                                            }
                                        },
                                        onDeleteSavedOfflineRoute = { id ->
                                            viewModel.deleteSavedOfflineRoute(id)
                                        },
                                        onClearOfflineTileCache = {
                                            viewModel.clearOfflineTileCache()
                                            scope.launch {
                                                snackbarHostState.showSnackbar(strings.snackOfflineCacheCleared)
                                            }
                                        },
                                        onLanguageChange = { viewModel.setLanguage(it) },
                                        onDarkThemeChange = { viewModel.setDarkTheme(it) },
                                        onOpenNotificationSettings = openNotificationListenerSettings,
                                        onStripDiacriticsChange = { viewModel.setStripDiacritics(it) },
                                        onToggleGpsTelemetry = { enable ->
                                            if (enable && !hasLocationPermission) {
                                                locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                                            } else {
                                                viewModel.setGpsTelemetryEnabled(enable)
                                            }
                                        },
                                        onToggleDemoMode = { enable ->
                                            viewModel.setSimulationEnabled(enable)
                                        },
                                        onStepSimulation = { viewModel.stepSimulationNext() },
                                        onResetTraveled = { viewModel.resetTraveledDistance() },
                                        onRequestBlePermissions = {
                                            blePermissionLauncher.launch(viewModel.requiredBlePermissions())
                                        },
                                        onEnableBluetoothPrompt = {
                                            enableBluetoothLauncher.launch(
                                                Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
                                            )
                                        },
                                        onStartBleScan = {
                                            if (!hasBlePermissions) {
                                                blePermissionLauncher.launch(viewModel.requiredBlePermissions())
                                            } else {
                                                viewModel.startBleScan()
                                            }
                                        },
                                        onStopBleScan = { viewModel.stopBleScan() },
                                        onConnectBleDevice = { device ->
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                postNotificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            }
                                            viewModel.connectToDevice(device.address, device.name)
                                        },
                                        onReconnectLastBle = { viewModel.reconnectLastDevice() },
                                        onDisconnectBle = { viewModel.disconnectBle() },
                                        onAutoReconnectChange = { viewModel.setAutoReconnect(it) },
                                        onGetFirmwareSketch = { viewModel.generateEsp32Firmware() },
                                        onFirmwareCopied = {
                                            scope.launch {
                                                snackbarHostState.showSnackbar(strings.snackFirmwareCopied)
                                            }
                                        },
                                        onFirmwareDownloaded = {
                                            scope.launch {
                                                snackbarHostState.showSnackbar(strings.snackFirmwareDownloaded)
                                            }
                                        },
                                        onFirmwareDownloadFailed = {
                                            scope.launch {
                                                snackbarHostState.showSnackbar(strings.snackFirmwareDownloadFailed)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
