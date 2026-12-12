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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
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
import com.example.model.AppLanguage
import com.example.model.OledPreviewTheme
import com.example.ui.NaviHudViewModel
import com.example.ui.components.GktTopBarLeftBrand
import com.example.ui.components.LanguageQuickToggleChip
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.stringsFor
import com.example.ui.screens.BluetoothScreen
import com.example.ui.screens.HudDashboardScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.NaviHudTheme
import kotlinx.coroutines.launch

const val ROUTE_HUD = "hud_dashboard"
const val ROUTE_BLUETOOTH = "bluetooth"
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
            NaviHudAppRoot()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NaviHudAppRoot(viewModel: NaviHudViewModel = viewModel()) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val navigationState by viewModel.navigationState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val bleState by viewModel.connectionState.collectAsStateWithLifecycle()
    val discoveredDevices by viewModel.discoveredDevices.collectAsStateWithLifecycle()
    val isSimulating by viewModel.isSimulating.collectAsStateWithLifecycle()
    val currentClock by viewModel.currentClock.collectAsStateWithLifecycle()
    val hasNotificationAccess by viewModel.hasNotificationAccess.collectAsStateWithLifecycle()
    val isListenerActive by viewModel.isListenerActive.collectAsStateWithLifecycle()
    val hasBlePermissions by viewModel.hasBlePermissions.collectAsStateWithLifecycle()
    val hasLocationPermission by viewModel.hasLocationPermission.collectAsStateWithLifecycle()
    val isBluetoothEnabled by viewModel.isBluetoothEnabled.collectAsStateWithLifecycle()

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
    val currentRoute = navBackStackEntry?.destination?.route ?: ROUTE_HUD

    val destinations = remember {
        listOf(
            NavDestinationItem(
                route = ROUTE_HUD,
                selectedIcon = Icons.Filled.Navigation,
                unselectedIcon = Icons.Outlined.Navigation,
                testTag = "nav_tab_hud"
            ),
            NavDestinationItem(
                route = ROUTE_BLUETOOTH,
                selectedIcon = Icons.Filled.Bluetooth,
                unselectedIcon = Icons.Outlined.Bluetooth,
                testTag = "nav_tab_bluetooth"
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
            ROUTE_HUD -> strings.tabHud
            ROUTE_BLUETOOTH -> strings.tabBluetooth
            ROUTE_SETTINGS -> strings.tabSettings
            else -> strings.tabHud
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
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    topBar = {
                        TopAppBar(
                            title = {
                                val subtitle = when (currentRoute) {
                                    ROUTE_HUD -> strings.routeSubtitleHud
                                    ROUTE_BLUETOOTH -> strings.routeSubtitleBluetooth
                                    ROUTE_SETTINGS -> strings.routeSubtitleSettings
                                    else -> strings.routeSubtitleHud
                                }
                                GktTopBarLeftBrand(subtitle = subtitle)
                            },
                            actions = {
                                LanguageQuickToggleChip(
                                    currentLanguage = settings.language,
                                    onToggleLanguage = {
                                        val nextLang = if (settings.language == AppLanguage.ENGLISH) {
                                            AppLanguage.VIETNAMESE
                                        } else {
                                            AppLanguage.ENGLISH
                                        }
                                        viewModel.setLanguage(nextLang)
                                    },
                                    modifier = Modifier.padding(end = 8.dp)
                                )
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background,
                                titleContentColor = MaterialTheme.colorScheme.onBackground
                            ),
                            modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)
                        )
                    },
                    bottomBar = {
                        if (!useNavRail) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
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
                                        modifier = Modifier.testTag(dest.testTag)
                                    )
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
                                startDestination = ROUTE_HUD
                            ) {
                                composable(ROUTE_HUD) {
                                    HudDashboardScreen(
                                        navigationState = navigationState,
                                        bleState = bleState,
                                        settings = settings,
                                        currentClock = currentClock,
                                        hasNotificationAccess = hasNotificationAccess,
                                        isListenerConnected = isListenerActive,
                                        isSimulating = isSimulating,
                                        onOpenNotificationSettings = openNotificationListenerSettings,
                                        onNavigateToBluetooth = { navigateToRoute(ROUTE_BLUETOOTH) },
                                        onToggleSimulation = { viewModel.toggleSimulation() },
                                        onStepSimulation = { viewModel.stepSimulationNext() },
                                        onResetTraveled = { viewModel.resetTraveledDistance() },
                                        onCycleOledTheme = {
                                            val entries = OledPreviewTheme.entries
                                            val nextIdx = (entries.indexOf(settings.oledPreviewTheme) + 1) % entries.size
                                            viewModel.setOledPreviewTheme(entries[nextIdx])
                                        }
                                    )
                                }

                                composable(ROUTE_BLUETOOTH) {
                                    BluetoothScreen(
                                        bleState = bleState,
                                        discoveredDevices = discoveredDevices,
                                        settings = settings,
                                        hasBlePermissions = hasBlePermissions,
                                        isBluetoothEnabled = isBluetoothEnabled,
                                        onRequestBlePermissions = {
                                            blePermissionLauncher.launch(viewModel.requiredBlePermissions())
                                        },
                                        onEnableBluetoothPrompt = {
                                            enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                                        },
                                        onStartScan = {
                                            if (!hasBlePermissions) {
                                                blePermissionLauncher.launch(viewModel.requiredBlePermissions())
                                            } else {
                                                viewModel.startBleScan()
                                            }
                                        },
                                        onStopScan = { viewModel.stopBleScan() },
                                        onConnectDevice = { device ->
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                postNotificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            }
                                            viewModel.connectToDevice(device.address, device.name)
                                        },
                                        onReconnectLast = { viewModel.reconnectLastDevice() },
                                        onDisconnect = { viewModel.disconnectBle() }
                                    )
                                }

                                composable(ROUTE_SETTINGS) {
                                    SettingsScreen(
                                        settings = settings,
                                        hasNotificationAccess = hasNotificationAccess,
                                        hasLocationPermission = hasLocationPermission,
                                        onLanguageChange = { viewModel.setLanguage(it) },
                                        onOpenNotificationSettings = openNotificationListenerSettings,
                                        onToggleGpsTelemetry = { enable ->
                                            if (enable && !hasLocationPermission) {
                                                locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                                            } else {
                                                viewModel.setGpsTelemetryEnabled(enable)
                                            }
                                        },
                                        onAutoReconnectChange = { viewModel.setAutoReconnect(it) },
                                        onOledPreviewThemeChange = { viewModel.setOledPreviewTheme(it) },
                                        onDarkThemeChange = { viewModel.setDarkTheme(it) }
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
