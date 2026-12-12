package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.BleConnectionState
import com.example.model.HudSettings
import com.example.model.NavigationState
import com.example.ui.components.GocKyThuatChannelCard
import com.example.ui.components.OledDisplayPreviewCard
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.JetBrainsMonoFamily

@Composable
fun HudDashboardScreen(
    navigationState: NavigationState,
    bleState: BleConnectionState,
    settings: HudSettings,
    currentClock: String,
    hasNotificationAccess: Boolean,
    isListenerConnected: Boolean,
    isSimulating: Boolean,
    onOpenNotificationSettings: () -> Unit,
    onNavigateToBluetooth: () -> Unit,
    onToggleSimulation: () -> Unit,
    onStepSimulation: () -> Unit,
    onResetTraveled: () -> Unit,
    onCycleOledTheme: () -> Unit,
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
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Clean Quick Status Pills
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val mapsOk = hasNotificationAccess && isListenerConnected
                    SimpleStatusPill(
                        title = if (hasNotificationAccess) {
                            if (isListenerConnected) strings.mapsActive else strings.mapsWaiting
                        } else {
                            strings.mapsEnable
                        },
                        isOk = mapsOk,
                        icon = if (hasNotificationAccess) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsOff,
                        onClick = onOpenNotificationSettings,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("status_maps_listener_chip")
                    )

                    val bleOk = bleState is BleConnectionState.Connected
                    val bleLabel = when (bleState) {
                        is BleConnectionState.Connected -> bleState.deviceName
                        is BleConnectionState.Connecting -> strings.bleConnectingShort
                        is BleConnectionState.Scanning -> strings.bleScanningShort
                        else -> strings.bleConnectPrompt
                    }
                    SimpleStatusPill(
                        title = bleLabel,
                        isOk = bleOk,
                        icon = if (bleOk) Icons.Filled.BluetoothConnected else Icons.Filled.BluetoothDisabled,
                        onClick = onNavigateToBluetooth,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("status_ble_chip")
                    )
                }
            }

            // 2. Notification permission prompt (only visible when needed)
            if (!hasNotificationAccess) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer
                        ),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = strings.notifBannerTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Text(
                                    text = strings.notifBannerBody,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = onOpenNotificationSettings,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.tertiary,
                                    contentColor = MaterialTheme.colorScheme.onTertiary
                                ),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("grant_notification_access_button")
                            ) {
                                Text(strings.btnEnable)
                            }
                        }
                    }
                }
            }

            // 3. Central 128x64 OLED Live Screen
            item {
                OledDisplayPreviewCard(
                    navigationState = navigationState,
                    bleState = bleState,
                    currentClock = currentClock,
                    previewTheme = settings.oledPreviewTheme,
                    stripDiacritics = settings.stripVietnameseDiacritics,
                    onCycleTheme = onCycleOledTheme
                )
            }

            // 4. Primary Consumer Controls
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onToggleSimulation,
                        colors = if (isSimulating) {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        } else {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("toggle_simulation_button")
                    ) {
                        Icon(
                            imageVector = if (isSimulating) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isSimulating) strings.btnStopDemo else strings.btnDemoOled, maxLines = 1)
                    }

                    FilledTonalButton(
                        onClick = onStepSimulation,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("step_simulation_button")
                    ) {
                        Icon(Icons.Filled.SkipNext, contentDescription = strings.cdNextTurn, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(strings.btnNextStep, maxLines = 1)
                    }

                    FilledTonalIconButton(
                        onClick = onResetTraveled,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("reset_traveled_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = strings.cdResetDistance)
                    }
                }
            }

            // 5. Modern 2x2 Trip Telemetry Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (navigationState.isNavigating) {
                                    "${navigationState.maneuver.label(settings.language)}: ${navigationState.streetName.ifBlank { navigationState.instruction }}"
                                } else {
                                    strings.summaryEmptyHint
                                },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = currentClock,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MiniStatBox(
                                label = strings.statNextTurn,
                                value = navigationState.nextTurnDistance,
                                modifier = Modifier.weight(1f)
                            )
                            MiniStatBox(
                                label = strings.statTraveled,
                                value = "${navigationState.traveledDistance} (${navigationState.progressPercent}%)",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MiniStatBox(
                                label = strings.statRemaining,
                                value = "${navigationState.remainingDistance} • ${navigationState.remainingTime}",
                                modifier = Modifier.weight(1f)
                            )
                            MiniStatBox(
                                label = strings.statEtaSpeed,
                                value = navigationState.speedKmh?.let { "${navigationState.eta} • $it km/h" }
                                    ?: navigationState.eta,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // 6. Góc Kỹ Thuật Brand & Channel Link
            item {
                GocKyThuatChannelCard()
            }
        }
    }
}

@Composable
private fun SimpleStatusPill(
    title: String,
    isOk: Boolean,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (isOk) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant
    val fgColor = if (isOk) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (isOk) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary)
            )
            Icon(imageVector = icon, contentDescription = null, tint = fgColor, modifier = Modifier.size(18.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = fgColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MiniStatBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
