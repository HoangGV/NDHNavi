package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.NavigationRepository
import com.example.model.GeoPoint
import com.example.model.HudSettings
import com.example.model.NavigationState
import com.example.model.OsmRoute
import com.example.model.PlaceSearchResult
import com.example.parser.GoogleMapsNotificationParser
import com.example.ui.components.ManeuverCanvasIcon
import com.example.ui.components.OsmInteractiveMap
import com.example.ui.components.TftDisplayPreviewCard
import com.example.ui.i18n.LocalAppStrings

/**
 * Modern Editorial Minimalism Home Screen.
 * - Top: Pure TFT 1.8" ST7735S simulator (Portrait 128x160 in OSM Mini-Map mode, Landscape 160x128 in Google Maps mode)
 *        with zero decorative labels around the screen.
 * - Middle (OSM Mode): Free destination search, interactive OSM map verification, and Start ("Xuất phát") button.
 * - Bottom: Essential map direction & trip telemetry.
 */
@Composable
fun HudDashboardScreen(
    navigationState: NavigationState,
    settings: HudSettings,
    currentClock: String,
    isSimulating: Boolean,
    isSimulationPaused: Boolean,
    hasNotificationAccess: Boolean,
    searchResults: List<PlaceSearchResult>,
    isSearchingPlaces: Boolean,
    selectedDestination: PlaceSearchResult?,
    previewRoute: OsmRoute?,
    isCalculatingRoute: Boolean,
    osmErrorMessage: String?,
    activeOsmRoute: OsmRoute?,
    currentLocation: GeoPoint?,
    onSearchPlaces: (String) -> Unit,
    onSelectDestination: (PlaceSearchResult) -> Unit,
    onMapTap: (GeoPoint) -> Unit,
    onStartOsmNavigation: () -> Unit,
    onStopOsmNavigation: () -> Unit,
    onClearDestination: () -> Unit,
    onStartSimulation: () -> Unit,
    onToggleSimulationPause: () -> Unit,
    onStepSimulationBackward: () -> Unit,
    onStepSimulationForward: () -> Unit,
    onRefreshGoogleMaps: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val focusManager = LocalFocusManager.current
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val isOsmMode = settings.isOsmMiniMapDefault
    val displayedRoute = activeOsmRoute ?: previewRoute

    // Automatically show selected destination name/address in the input box (from search, map tap, or offline route)
    LaunchedEffect(selectedDestination, displayedRoute?.destinationName) {
        val resolvedLabel = when {
            selectedDestination != null -> selectedDestination.displayName.ifBlank { selectedDestination.shortName }
            displayedRoute != null -> displayedRoute.destinationName
            else -> null
        }
        if (!resolvedLabel.isNullOrBlank()) {
            searchQuery = resolvedLabel
        }
    }

    val mapCenter = navigationState.vehiclePosition
        ?: displayedRoute?.destination
        ?: selectedDestination?.point
        ?: currentLocation
        ?: NavigationRepository.DEFAULT_FALLBACK_ORIGIN

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .testTag("home_dashboard_list"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // 1. Pure TFT 1.8" ST7735S Display Simulator (ZERO decorative labels/branding around it)
            item {
                TftDisplayPreviewCard(
                    navigationState = navigationState,
                    currentClock = currentClock,
                    language = settings.language,
                    stripDiacritics = settings.stripVietnameseDiacritics,
                    isPortraitOsmMode = isOsmMode
                )
            }

            // 2. Built-in 100% Free OSM Destination Search, Map Check & "Xuất phát" (Start)
            if (isOsmMode) {
                item {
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
                            .testTag("osm_planner_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Search Bar Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    placeholder = {
                                        Text(
                                            text = strings.osmSearchPlaceholder,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    trailingIcon = {
                                        if (searchQuery.isNotEmpty() || selectedDestination != null) {
                                            IconButton(
                                                onClick = {
                                                    searchQuery = ""
                                                    onClearDestination()
                                                },
                                                modifier = Modifier.testTag("osm_clear_search_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Close,
                                                    contentDescription = "Clear"
                                                )
                                            }
                                        }
                                    },
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(
                                        onSearch = {
                                            focusManager.clearFocus()
                                            onSearchPlaces(searchQuery)
                                        }
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("osm_destination_input")
                                )

                                Button(
                                    onClick = {
                                        focusManager.clearFocus()
                                        onSearchPlaces(searchQuery)
                                    },
                                    enabled = searchQuery.trim().length >= 2 && !isSearchingPlaces,
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp),
                                    modifier = Modifier
                                        .height(54.dp)
                                        .testTag("osm_search_button")
                                ) {
                                    if (isSearchingPlaces) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.Search,
                                            contentDescription = strings.osmSearchAction,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }

                            // Search Results List
                            if (searchResults.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        searchResults.forEachIndexed { idx, place ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        searchQuery = place.displayName.ifBlank { place.shortName }
                                                        focusManager.clearFocus()
                                                        onSelectDestination(place)
                                                    }
                                                    .padding(horizontal = 12.dp, vertical = 12.dp)
                                                    .testTag("osm_search_result_$idx"),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Place,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = place.shortName,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    if (place.subtitle.isNotBlank()) {
                                                        Text(
                                                            text = place.subtitle,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                            if (idx < searchResults.lastIndex) {
                                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                            }
                                        }
                                    }
                                }
                            }

                            // Error / Status Banner
                            if (isCalculatingRoute) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(horizontal = 2.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Text(
                                        text = strings.osmCalculatingRoute,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            } else if (osmErrorMessage != null) {
                                Text(
                                    text = when (osmErrorMessage) {
                                        "NOT_FOUND" -> strings.osmNotFound
                                        else -> strings.osmRouteError
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(horizontal = 2.dp)
                                )
                            }

                            // Interactive Free OSM Map (verify destination & route or tap to pick)
                            OsmInteractiveMap(
                                centerPoint = mapCenter,
                                originPoint = displayedRoute?.origin ?: currentLocation,
                                destinationPoint = displayedRoute?.destination ?: selectedDestination?.point,
                                route = displayedRoute,
                                vehiclePoint = navigationState.vehiclePosition,
                                vehicleHeadingDeg = navigationState.vehicleHeadingDeg,
                                isNavigating = navigationState.isNavigating,
                                onMapTap = onMapTap
                            )

                            // Route Verification Bar & Start ("Xuất phát") / Stop / Simulate Controls
                            if (displayedRoute != null) {
                                val distLabel = GoogleMapsNotificationParser.formatMeters(displayedRoute.totalDistanceMeters)
                                val timeLabel = GoogleMapsNotificationParser.formatDurationSeconds(displayedRoute.totalDurationSeconds)

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = displayedRoute.destinationName,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = strings.osmRouteSummary(distLabel, timeLabel),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val isActivelyGuiding = activeOsmRoute != null && navigationState.isNavigating
                                    if (!isActivelyGuiding) {
                                        Button(
                                            onClick = onStartOsmNavigation,
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp),
                                            modifier = Modifier
                                                .weight(1.25f)
                                                .height(48.dp)
                                                .testTag("osm_start_navigation_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Navigation,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = strings.btnStartNavigation,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    } else {
                                        OutlinedButton(
                                            onClick = onStopOsmNavigation,
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = MaterialTheme.colorScheme.error
                                            ),
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("osm_stop_navigation_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Stop,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = if (isSimulating) strings.btnStopCompact else strings.btnStopNavigation,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    if (!isSimulating) {
                                        FilledTonalButton(
                                            onClick = onStartSimulation,
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("osm_simulate_route_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.PlayArrow,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = strings.btnSimulateRoute,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    } else {
                                        // (1) Pause / Resume at exact current position
                                        FilledTonalIconButton(
                                            onClick = onToggleSimulationPause,
                                            shape = RoundedCornerShape(12.dp),
                                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                                containerColor = if (isSimulationPaused) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.secondaryContainer
                                                },
                                                contentColor = if (isSimulationPaused) {
                                                    MaterialTheme.colorScheme.onPrimary
                                                } else {
                                                    MaterialTheme.colorScheme.onSecondaryContainer
                                                }
                                            ),
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("osm_sim_pause_resume_button")
                                        ) {
                                            Icon(
                                                imageVector = if (isSimulationPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                                contentDescription = if (isSimulationPaused) strings.btnSimResume else strings.btnSimPause,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }

                                        // (2) Previous (-10m) — icon only, active when paused
                                        FilledTonalIconButton(
                                            onClick = onStepSimulationBackward,
                                            enabled = isSimulationPaused,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("osm_sim_prev_10m_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.SkipPrevious,
                                                contentDescription = strings.btnSimPrev10m,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }

                                        // (3) Next (+10m) — icon only, active when paused
                                        FilledTonalIconButton(
                                            onClick = onStepSimulationForward,
                                            enabled = isSimulationPaused,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("osm_sim_next_10m_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.SkipNext,
                                                contentDescription = strings.btnSimNext10m,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = strings.osmTapMapHint,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // 3. Primary Direction & Street Editorial Card
            item {
                EditorialSectionLabel(text = strings.sectionDirection)
                Spacer(modifier = Modifier.height(8.dp))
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
                        .testTag("direction_summary_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                ManeuverCanvasIcon(
                                    maneuver = navigationState.maneuver,
                                    roundaboutExit = navigationState.roundaboutExit,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(34.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(16.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                if (navigationState.isNavigating) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = navigationState.maneuver.label(settings.language),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        navigationState.roundaboutExit?.let { exit ->
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Text(
                                                    text = strings.roundAboutExitLabel(exit),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = navigationState.streetName.ifBlank { navigationState.instruction },
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (navigationState.instruction.isNotBlank() &&
                                        navigationState.instruction != navigationState.streetName
                                    ) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = navigationState.instruction,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                } else {
                                    Text(
                                        text = strings.homeIdleTitle,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = if (isOsmMode) strings.homeIdleHintOsm else strings.homeIdleHintMaps,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        // In Google Maps mode when idle & permission granted, offer 1-tap refresh from active notifications
                        if (!isOsmMode && !navigationState.isNavigating && hasNotificationAccess) {
                            OutlinedButton(
                                onClick = onRefreshGoogleMaps,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("refresh_google_maps_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(strings.btnRefreshMaps)
                            }
                        }
                    }
                }
            }

            // 4. Essential Navigation Telemetry Grid
            item {
                EditorialSectionLabel(text = strings.sectionTelemetry)
                Spacer(modifier = Modifier.height(8.dp))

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
                        .testTag("telemetry_grid_card")
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Row 1: Speed & Remaining Distance
                        Row(modifier = Modifier.fillMaxWidth()) {
                            EditorialMetricCell(
                                icon = Icons.Outlined.Speed,
                                label = strings.metricSpeed,
                                value = navigationState.speedKmh?.let { "$it ${strings.tftSpeedUnit}" } ?: "-- ${strings.tftSpeedUnit}",
                                highlight = navigationState.speedKmh != null && navigationState.speedKmh > 0,
                                modifier = Modifier.weight(1f)
                            )
                            VerticalHairline()
                            EditorialMetricCell(
                                icon = Icons.Outlined.Route,
                                label = strings.metricRemainingDist,
                                value = navigationState.remainingDistance,
                                highlight = false,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // Row 2: Travel Time & ETA
                        Row(modifier = Modifier.fillMaxWidth()) {
                            EditorialMetricCell(
                                icon = Icons.Outlined.Timer,
                                label = strings.metricTravelTime,
                                value = navigationState.remainingTime,
                                highlight = false,
                                modifier = Modifier.weight(1f)
                            )
                            VerticalHairline()
                            EditorialMetricCell(
                                icon = Icons.Outlined.Schedule,
                                label = strings.metricEta,
                                value = navigationState.eta,
                                highlight = false,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // Row 3: Next Turn Distance & Traveled Distance
                        Row(modifier = Modifier.fillMaxWidth()) {
                            EditorialMetricCell(
                                icon = Icons.Outlined.NearMe,
                                label = strings.metricNextTurn,
                                value = navigationState.nextTurnDistance,
                                highlight = navigationState.isNavigating,
                                modifier = Modifier.weight(1f)
                            )
                            VerticalHairline()
                            EditorialMetricCell(
                                icon = Icons.Outlined.Flag,
                                label = strings.metricTraveled,
                                value = navigationState.traveledDistance,
                                highlight = false,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // Route Progress & Clock Bar
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${strings.metricProgress} · ${navigationState.progressPercent}%",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = currentClock,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                val fraction = (navigationState.progressPercent.coerceIn(0, 100)) / 100f
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun EditorialSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 2.dp)
    )
}

@Composable
private fun VerticalHairline() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(84.dp)
            .background(MaterialTheme.colorScheme.outlineVariant)
    )
}

@Composable
private fun EditorialMetricCell(
    icon: ImageVector,
    label: String,
    value: String,
    highlight: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum"
            ),
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
