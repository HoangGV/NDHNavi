package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.AppLanguage
import com.example.model.BleConnectionState
import com.example.model.BleDeviceItem
import com.example.model.HudSettings
import com.example.model.NavigationSourceMode
import com.example.model.PlaceSearchResult
import com.example.model.SavedOfflineRoute
import com.example.ui.components.BleSettingsSection
import com.example.ui.components.OfflineMapsSettingsSection
import com.example.ui.i18n.LocalAppStrings

@Composable
fun SettingsScreen(
    settings: HudSettings,
    bleState: BleConnectionState,
    discoveredDevices: List<BleDeviceItem>,
    isSimulating: Boolean,
    hasNotificationAccess: Boolean,
    isListenerConnected: Boolean,
    hasBlePermissions: Boolean,
    isBluetoothEnabled: Boolean,
    hasLocationPermission: Boolean,
    savedOfflineRoutes: List<SavedOfflineRoute>,
    hasCurrentRoute: Boolean,
    offlineSearchResults: List<PlaceSearchResult>,
    isSearchingOfflinePlaces: Boolean,
    isDownloadingOffline: Boolean,
    offlineDownloadProgress: String?,
    offlineStorageBytes: Long,
    onNavigationSourceModeChange: (NavigationSourceMode) -> Unit,
    onSearchOfflinePlaces: (String) -> Unit,
    onDownloadOfflinePlace: (PlaceSearchResult) -> Unit,
    onDownloadCurrentRouteOffline: () -> Unit,
    onStartSavedOfflineRoute: (SavedOfflineRoute) -> Unit,
    onDeleteSavedOfflineRoute: (String) -> Unit,
    onClearOfflineTileCache: () -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onDarkThemeChange: (Boolean) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onStripDiacriticsChange: (Boolean) -> Unit,
    onToggleGpsTelemetry: (Boolean) -> Unit,
    onToggleDemoMode: (Boolean) -> Unit,
    onStepSimulation: () -> Unit,
    onResetTraveled: () -> Unit,
    onRequestBlePermissions: () -> Unit,
    onEnableBluetoothPrompt: () -> Unit,
    onStartBleScan: () -> Unit,
    onStopBleScan: () -> Unit,
    onConnectBleDevice: (BleDeviceItem) -> Unit,
    onReconnectLastBle: () -> Unit,
    onDisconnectBle: () -> Unit,
    onAutoReconnectChange: (Boolean) -> Unit,
    onGetFirmwareSketch: () -> String,
    onFirmwareCopied: () -> Unit,
    onFirmwareDownloaded: () -> Unit,
    onFirmwareDownloadFailed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .testTag("settings_screen_list"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // 1. Navigation Mode: Built-in Free OSM Mini-Map (Default Portrait 128x160) vs Google Maps (Landscape 160x128)
            item {
                SettingsSectionHeader(text = strings.settingsSectionNavMode)
                Spacer(modifier = Modifier.height(8.dp))
                EditorialSettingsCard {
                    SettingsSwitchRow(
                        title = strings.osmModeTitle,
                        subtitle = if (settings.isOsmMiniMapDefault) {
                            strings.osmModeSubOn
                        } else {
                            strings.osmModeSubOff
                        },
                        checked = settings.isOsmMiniMapDefault,
                        onCheckedChange = { enabled ->
                            onNavigationSourceModeChange(
                                if (enabled) NavigationSourceMode.OSM_MINIMAP
                                else NavigationSourceMode.GOOGLE_MAPS
                            )
                        },
                        testTag = "osm_navigation_mode_switch"
                    )
                }
            }

            // 2. Offline Pre-Downloaded Routes & Corridor Map Cache
            item {
                SettingsSectionHeader(text = strings.settingsSectionOffline)
                Spacer(modifier = Modifier.height(8.dp))
                OfflineMapsSettingsSection(
                    savedRoutes = savedOfflineRoutes,
                    hasCurrentRoute = hasCurrentRoute,
                    offlineSearchResults = offlineSearchResults,
                    isSearchingPlaces = isSearchingOfflinePlaces,
                    isDownloading = isDownloadingOffline,
                    downloadProgress = offlineDownloadProgress,
                    storageBytes = offlineStorageBytes,
                    onSearchPlaces = onSearchOfflinePlaces,
                    onDownloadPlace = onDownloadOfflinePlace,
                    onDownloadCurrentRoute = onDownloadCurrentRouteOffline,
                    onStartSavedRoute = onStartSavedOfflineRoute,
                    onDeleteSavedRoute = onDeleteSavedOfflineRoute,
                    onClearTileCache = onClearOfflineTileCache
                )
            }

            // 3. Connect Google Maps (for when OSM mode is turned OFF)
            item {
                SettingsSectionHeader(text = strings.settingsSectionMap)
                Spacer(modifier = Modifier.height(8.dp))
                EditorialSettingsCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.mapsNotifTitle,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = when {
                                    hasNotificationAccess && isListenerConnected -> strings.mapsNotifActive
                                    hasNotificationAccess -> strings.mapsNotifReady
                                    else -> strings.mapsNotifOff
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (hasNotificationAccess) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.tertiary
                                }
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        OutlinedButton(
                            onClick = onOpenNotificationSettings,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("open_notification_listener_settings_button")
                        ) {
                            Text(if (hasNotificationAccess) strings.btnManage else strings.btnOpenSettings)
                        }
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )

                    SettingsSwitchRow(
                        title = strings.stripDiacriticsTitle,
                        subtitle = strings.stripDiacriticsSub,
                        checked = settings.stripVietnameseDiacritics,
                        onCheckedChange = onStripDiacriticsChange,
                        testTag = "strip_diacritics_switch"
                    )
                }
            }

            // 3. Bluetooth BLE (ESP32-C3 SuperMini)
            item {
                SettingsSectionHeader(text = strings.settingsSectionBle)
                Spacer(modifier = Modifier.height(8.dp))
                BleSettingsSection(
                    bleState = bleState,
                    discoveredDevices = discoveredDevices,
                    settings = settings,
                    hasBlePermissions = hasBlePermissions,
                    isBluetoothEnabled = isBluetoothEnabled,
                    onRequestBlePermissions = onRequestBlePermissions,
                    onEnableBluetoothPrompt = onEnableBluetoothPrompt,
                    onStartScan = onStartBleScan,
                    onStopScan = onStopBleScan,
                    onConnectDevice = onConnectBleDevice,
                    onReconnectLast = onReconnectLastBle,
                    onDisconnect = onDisconnectBle,
                    onAutoReconnectChange = onAutoReconnectChange,
                    onGetFirmwareSketch = onGetFirmwareSketch,
                    onFirmwareCopied = onFirmwareCopied,
                    onFirmwareDownloaded = onFirmwareDownloaded,
                    onFirmwareDownloadFailed = onFirmwareDownloadFailed
                )
            }

            // 4. TFT Display Demo Mode
            item {
                SettingsSectionHeader(text = strings.settingsSectionDemo)
                Spacer(modifier = Modifier.height(8.dp))
                EditorialSettingsCard {
                    SettingsSwitchRow(
                        title = strings.demoModeTitle,
                        subtitle = strings.demoModeSub,
                        checked = isSimulating,
                        onCheckedChange = onToggleDemoMode,
                        testTag = "tft_demo_mode_switch"
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onStepSimulation,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("step_simulation_button")
                        ) {
                            Icon(Icons.Filled.SkipNext, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.btnNextManeuver, maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = onResetTraveled,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("reset_traveled_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.btnResetOdometer, maxLines = 1)
                        }
                    }
                }
            }

            // 5. Speed Reading (GPS)
            item {
                SettingsSectionHeader(text = strings.settingsSectionSpeed)
                Spacer(modifier = Modifier.height(8.dp))
                EditorialSettingsCard {
                    SettingsSwitchRow(
                        title = strings.gpsSpeedTitle,
                        subtitle = if (hasLocationPermission) {
                            strings.gpsSpeedSubGranted
                        } else {
                            strings.gpsSpeedSubNeedPerm
                        },
                        checked = settings.gpsTelemetryEnabled,
                        onCheckedChange = onToggleGpsTelemetry,
                        testTag = "gps_telemetry_switch"
                    )
                }
            }

            // 6. Language & Appearance (Light default / Dark toggle)
            item {
                SettingsSectionHeader(text = strings.settingsSectionGeneral)
                Spacer(modifier = Modifier.height(8.dp))
                EditorialSettingsCard {
                    Text(
                        text = strings.languageTitle,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AppLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = settings.language == lang,
                                onClick = { onLanguageChange(lang) },
                                label = {
                                    Text(
                                        text = lang.nativeLabel,
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("language_chip_${lang.code}")
                            )
                        }
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )

                    SettingsSwitchRow(
                        title = strings.darkModeTitle,
                        subtitle = strings.darkModeSub,
                        checked = settings.darkTheme,
                        onCheckedChange = onDarkThemeChange,
                        testTag = "dark_theme_switch"
                    )
                }
            }

            // Clean empty bottom spacing (no footer)
            item {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SettingsSectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 2.dp)
    )
}

@Composable
private fun EditorialSettingsCard(
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(16.dp)
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
