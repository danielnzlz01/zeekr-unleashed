package com.openzeekr.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TurnLeft
import androidx.compose.material.icons.filled.TurnRight
import androidx.compose.material.icons.filled.TurnSlightLeft
import androidx.compose.material.icons.filled.TurnSlightRight
import androidx.compose.material.icons.filled.UTurnLeft
import androidx.compose.material.icons.filled.UTurnRight
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openzeekr.app.R
import com.openzeekr.app.ble.rpa.RpaController
import com.openzeekr.app.ui.theme.Brand
import java.util.Locale

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalContext

import androidx.compose.material.icons.filled.Shield
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.style.TextOverflow

/*
 * The Location tab in the Studio look: the page title with freshness & manual refresh, a live vehicle
 * status/zone/weather strip, an interactive-capable map card with 3D turntable car heading marker,
 * phone "you are here" dot + Fit-Both, live/last-drive trail, floating Lock/Recenter/Style controls,
 * compact quick actions (incl. Watch Spot/Valet), Parking Spot Memo (note + 4-cam BT photo), and
 * Recent Stops history.
 */

/** Everything the Studio Location page draws, already resolved by ParkingScreen. */
internal class StudioLocationState(
    val lat: Double?,
    val lng: Double?,
    val headingDeg: Int?,
    val carMarkerBitmap: ImageBitmap?,
    val phonePos: Pair<Double, Double>?,
    val address: String?,
    val updated: String?,
    val refreshing: Boolean,
    val drivingStatus: String?,
    val drivingStatusActive: Boolean,
    val driveOriginLabel: String?,
    val drivingSinceLabel: String?,
    val hasDriveOrigin: Boolean,
    val parkedSinceLabel: String?,
    val zoneLabel: String?,
    val zoneIsTrusted: Boolean,
    val weatherLabel: String?,
    val weatherIsRainy: Boolean,
    val locked: Boolean?,
    val sentryArmed: Boolean,
    val valetActive: Boolean,
    val distanceFromYou: String?,
    val zoneOverlay: CarMapZoneOverlay?,
    val trailPoints: List<Pair<Double, Double>>,
    val fitTrailToken: Int,
    val showingLastDrive: Boolean,
    val loadingLastDrive: Boolean,
    val spotMemo: ParkingSpotMemo,
    val fetching4CamPhoto: Boolean,
    val recentStops: List<RecentStopItem>,
    val previewStop: RecentStopItem?,
    val canSaveAsTrustedArea: Boolean,
    val findingCar: Boolean,
    val devMode: Boolean,
    val rpa: RpaController.UiState,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudioLocationPage(
    s: StudioLocationState,
    onRefresh: () -> Unit,
    onNavigate: () -> Unit,
    onOpenInMaps: () -> Unit,
    onOpenDriveOriginInMaps: () -> Unit,
    onFindCar: () -> Unit,
    onToggleWatchSpot: () -> Unit,
    onShareLocation: () -> Unit,
    onCopyCoords: () -> Unit,
    onSaveTrustedArea: () -> Unit,
    onToggleLastDrive: () -> Unit,
    onSaveMemoNote: (String) -> Unit,
    onFetch4CamPhoto: () -> Unit,
    onTakePhonePhoto: () -> Unit,
    onClearMemo: () -> Unit,
    onSelectPreviewStop: (RecentStopItem) -> Unit,
    onClearPreviewStop: () -> Unit,
    onOpenStopInMaps: (RecentStopItem) -> Unit,
    onOpenRangeEstimator: (() -> Unit)?,
    rpa: RpaActions,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val lat = s.lat
    val lng = s.lng
    val known = lat != null && lng != null
    val coords = if (lat != null && lng != null) stringResource(R.string.location_coords_fmt, coordinate(lat), coordinate(lng)) else null
    val place = s.address ?: coords
    val placeDetail = listOfNotNull(s.distanceFromYou, if (s.address != null) coords else null)
        .joinToString(" · ")
        .ifBlank { null }

    var mapStyle by remember { mutableStateOf(loadSavedCarMapStyle(ctx)) }
    var recenterToken by remember { mutableIntStateOf(0) }
    var fitBothToken by remember { mutableIntStateOf(0) }

    val statusParts = buildList {
        s.drivingStatus?.let { add(it) }
        s.zoneLabel?.let { add(it) }
        s.weatherLabel?.let { add(it) }
        s.locked?.let { add(stringResource(if (it) R.string.location_pill_locked else R.string.location_pill_unlocked)) }
        if (s.sentryArmed) add(stringResource(R.string.location_pill_sentry))
        if (s.valetActive) add(stringResource(R.string.location_pill_valet))
    }
    val statusLine = statusParts.joinToString(" · ")
    val statusDotColor = when {
        s.valetActive || s.locked == false -> Brand.energy
        s.drivingStatusActive -> Brand.accent
        s.locked == true -> Brand.good
        else -> Brand.muted
    }

    val mapBox: @Composable (Modifier) -> Unit = { mapMod ->
        Box(mapMod.clip(RoundedCornerShape(20.dp)).background(Brand.surface2)) {
            CarMap(
                lat = s.lat,
                lng = s.lng,
                modifier = Modifier.matchParentSize(),
                interactive = true,
                style = mapStyle,
                recenterToken = recenterToken,
                fitBothToken = fitBothToken,
                fitTrailToken = s.fitTrailToken,
                zoneOverlay = s.zoneOverlay,
                carHeadingDeg = s.headingDeg,
                carMarkerBitmap = s.carMarkerBitmap,
                phonePos = s.phonePos,
                trailPoints = s.trailPoints,
                previewStopPos = s.previewStop?.let { it.lat to it.lng },
            )
            if (!known) {
                Box(Modifier.align(Alignment.Center).size(56.dp).clip(CircleShape).background(Brand.surface), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.LocationOff, null, tint = Brand.muted, modifier = Modifier.size(28.dp))
                }
            }
            // Quiet refresh pill overlaid top-left on the map
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brand.surface.copy(alpha = 0.88f))
                    .clickable(enabled = !s.refreshing, onClick = onRefresh)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (s.refreshing) {
                    CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 2.dp, color = Brand.accent)
                } else {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.location_refresh_cd),
                        tint = Brand.accent,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    text = s.updated ?: stringResource(R.string.nav_tab_location),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Brand.text,
                    maxLines = 1,
                )
            }
            CarMapOverlayControls(
                style = mapStyle,
                hasPosition = known,
                hasPhonePosition = s.phonePos != null,
                showingLastDrive = s.showingLastDrive,
                loadingLastDrive = s.loadingLastDrive,
                onRecenter = {
                    onClearPreviewStop()
                    recenterToken++
                },
                onFitBoth = {
                    onClearPreviewStop()
                    fitBothToken++
                },
                onToggleLastDrive = onToggleLastDrive,
                onCycleStyle = {
                    mapStyle = mapStyle.next()
                    saveCarMapStyle(ctx, mapStyle)
                },
                modifier = Modifier.align(Alignment.TopEnd),
            )
        }
    }

    val controlsPanel: @Composable () -> Unit = {
        StudioCard(padding = PaddingValues(14.dp), spacing = 10.dp, radius = 22.dp) {
            if (statusLine.isNotBlank()) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(statusDotColor))
                    Text(
                        text = statusLine,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Brand.muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            s.previewStop?.let { pv ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brand.energy.copy(alpha = 0.14f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.location_preview_banner_fmt, pv.label),
                        fontSize = 11.5.sp,
                        color = Brand.energy,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stringResource(R.string.location_preview_back_btn),
                        fontSize = 11.5.sp,
                        color = Brand.accent,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            onClearPreviewStop()
                            recenterToken++
                        },
                    )
                }
            }

            if (place != null) {
                StudioRow(
                    title = place,
                    subtitle = placeDetail,
                    icon = Icons.Filled.Place,
                    iconTint = Brand.accent,
                    trailing = {
                        if (known) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Brand.surface2)
                                    .clickable(onClick = onCopyCoords),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Filled.ContentCopy,
                                    contentDescription = stringResource(R.string.location_btn_copy),
                                    tint = Brand.muted,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    },
                )
            }

            LocationDriveOrParkSummaryRow(
                isDriving = s.drivingStatusActive,
                driveOriginLabel = s.driveOriginLabel,
                drivingSinceLabel = s.drivingSinceLabel,
                hasDriveOrigin = s.hasDriveOrigin,
                parkedSinceLabel = s.parkedSinceLabel,
                locked = s.locked,
                onOpenDriveOriginInMaps = onOpenDriveOriginInMaps,
            )

            // Primary row: Navigate (opens external app) + Find Car (instant 1-tap)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioButton(
                    stringResource(R.string.location_btn_navigate_short),
                    Modifier.weight(1f),
                    icon = Icons.Filled.Navigation,
                    trailingIcon = Icons.AutoMirrored.Filled.OpenInNew,
                    enabled = known,
                    onClick = onNavigate,
                )
                StudioButton(
                    stringResource(R.string.location_btn_find_car),
                    Modifier.weight(1f),
                    style = StudioButtonStyle.Tonal,
                    icon = Icons.Filled.Campaign,
                    enabled = !s.findingCar,
                    busy = s.findingCar,
                    onClick = onFindCar,
                )
            }

            // Compact utility action strip with subtle affordances (↗ external app, › opens sheet/dialog)
            data class LocationUtilSpec(
                val icon: ImageVector,
                val label: String,
                val cornerIcon: ImageVector?,
                val onClick: () -> Unit,
            )
            val utils = buildList {
                add(LocationUtilSpec(Icons.Filled.Place, stringResource(R.string.location_util_maps), Icons.AutoMirrored.Filled.OpenInNew, onOpenInMaps))
                add(LocationUtilSpec(Icons.Filled.Share, stringResource(R.string.location_util_share), null, onShareLocation))
                if (s.canSaveAsTrustedArea) {
                    add(LocationUtilSpec(Icons.Filled.AddLocationAlt, stringResource(R.string.location_util_zone), Icons.AutoMirrored.Filled.KeyboardArrowRight, onSaveTrustedArea))
                }
                if (onOpenRangeEstimator != null) {
                    add(LocationUtilSpec(Icons.Filled.Route, stringResource(R.string.location_util_range), Icons.AutoMirrored.Filled.KeyboardArrowRight, onOpenRangeEstimator))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                utils.forEach { u ->
                    LocationUtilityTile(
                        icon = u.icon,
                        label = u.label,
                        cornerIcon = u.cornerIcon,
                        enabled = known,
                        onClick = u.onClick,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Valet Mode quick toggle
            StudioSwitchRow(
                title = stringResource(R.string.location_btn_watch_spot),
                subtitle = stringResource(
                    if (s.valetActive) R.string.location_valet_sub_on else R.string.location_valet_sub_off,
                ),
                icon = Icons.Filled.Shield,
                checked = s.valetActive,
                enabled = known || s.valetActive,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (s.valetActive) Brand.tint(Brand.accent) else Brand.surface2)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                onCheckedChange = { onToggleWatchSpot() },
            )
        }

        StudioCard(spacing = 10.dp) {
            ParkingSpotMemoDrawer(
                memo = s.spotMemo,
                fetching4Cam = s.fetching4CamPhoto,
                onSaveNote = onSaveMemoNote,
                onFetch4CamPhoto = onFetch4CamPhoto,
                onTakePhonePhoto = onTakePhonePhoto,
                onClear = onClearMemo,
            )
            if (s.recentStops.isNotEmpty()) {
                StudioDivider()
                RecentStopsDrawer(
                    stops = s.recentStops,
                    previewedStopId = s.previewStop?.id,
                    onPreviewStop = onSelectPreviewStop,
                    onOpenStopInMaps = onOpenStopInMaps,
                )
            }
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val wideSplit = maxWidth.value.toInt() >= com.openzeekr.app.foldable.FoldableMetrics.DUAL_PANE_CONTENT_DP
        val cardWidth = (if (wideSplit) maxWidth * 0.45f else maxWidth) - 56.dp
        val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)

        if (wideSplit) {
            // Unfolded Z Fold: Full-height interactive Map (left 54%) | Controls, Valet, Memo & Stops (right 46%)
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(0.54f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(24.dp))
                        .background(Brand.surface)
                        .border(1.dp, Brand.cardBorder, RoundedCornerShape(24.dp))
                        .padding(8.dp),
                ) {
                    mapBox(Modifier.fillMaxSize())
                }
                Column(
                    modifier = Modifier
                        .weight(0.46f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    controlsPanel()
                    if (s.devMode) {
                        RemoteParkingCard(
                            state = s.rpa, a = rpa,
                            columns = if (cardWidth >= 264.dp * fontScale) 3 else 2,
                            stackButtons = cardWidth < 280.dp * fontScale,
                        )
                    }
                }
            }
        } else {
            // Cover Screen: Compact single-column with map hero + crisp action strip
            val mapHeight = if (s.devMode) (maxHeight * 0.34f).coerceIn(200.dp, 300.dp) else (maxHeight * 0.36f).coerceIn(230.dp, 320.dp)
            StudioPage {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(Brand.surface)
                        .border(1.dp, Brand.cardBorder, RoundedCornerShape(24.dp))
                        .padding(8.dp),
                ) {
                    mapBox(Modifier.fillMaxWidth().height(mapHeight))
                }
                controlsPanel()
                if (s.devMode) {
                    RemoteParkingCard(
                        state = s.rpa, a = rpa,
                        columns = if (cardWidth >= 264.dp * fontScale) 3 else 2,
                        stackButtons = cardWidth < 280.dp * fontScale,
                    )
                }
            }
        }
    }
}

@Composable
private fun LocationUtilityTile(
    icon: ImageVector,
    label: String,
    cornerIcon: ImageVector? = null,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    val tint = if (enabled) Brand.text else Brand.faint
    Box(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(Brand.surface2)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
        if (cornerIcon != null) {
            Icon(
                cornerIcon,
                contentDescription = null,
                tint = if (enabled) Brand.muted else Brand.faint,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 2.dp)
                    .size(12.dp),
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth().align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            Icon(icon, null, tint = if (enabled) Brand.accent else Brand.faint, modifier = Modifier.size(18.dp))
            AutoSizeText(
                text = label,
                color = tint,
                maxFontSize = 11.sp,
                minFontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** A coordinate the way maps write it: dot decimal, five places (about a metre). */
private fun coordinate(v: Double): String = String.format(Locale.US, "%.5f", v)

// -------------------------------------------------------------------------------------------- remote parking

/**
 * Remote parking (developer mode). Top to bottom: what the link is doing, connect and stop, the park-in steps,
 * the six ways out of a space, the hold-to-move pads, and last the debug probe with its warning.
 */
@Composable
private fun RemoteParkingCard(state: RpaController.UiState, a: RpaActions, columns: Int, stackButtons: Boolean) {
    StudioCard(spacing = 14.dp) {
        StudioCardTitle(stringResource(R.string.parking_title), stringResource(R.string.location_rpa_hint)) {
            StudioPill(stringResource(R.string.settings_dev_badge), Brand.energy)
        }
        RpaStatus(state)
        ButtonPair(
            stacked = stackButtons,
            first = { m ->
                StudioButton(
                    stringResource(if (state.connecting) R.string.parking_connecting else R.string.parking_connect), m,
                    icon = Icons.Filled.Bluetooth, enabled = state.canConnect, busy = state.connecting, onClick = a.connect,
                )
            },
            second = { m ->
                StudioButton(stringResource(R.string.parking_stop), m, StudioButtonStyle.Danger, icon = Icons.Filled.Stop,
                    enabled = state.active, onClick = a.stop)
            },
        )

        StudioDivider()
        SectionLabel(stringResource(R.string.parking_section_park_in))
        val paused = state.phase == RpaController.Phase.PAUSED
        TileRows(
            columns,
            listOf<@Composable (Modifier) -> Unit>(
                { m -> StudioChoiceTile(Icons.Filled.Search, stringResource(R.string.parking_search), false, m, onClick = a.searchSlot) },
                { m -> StudioChoiceTile(Icons.Filled.LocalParking, stringResource(R.string.parking_park_in), false, m, onClick = a.parkIn) },
                { m -> StudioChoiceTile(Icons.Filled.PlayArrow, stringResource(R.string.parking_continue), false, m, onClick = a.continueParking) },
                // Lit while the car reports the manoeuvre as paused (the status above says so in words).
                { m -> StudioChoiceTile(Icons.Filled.Pause, stringResource(R.string.parking_pause), paused, m, Brand.energy, onClick = a.pause) },
                { m -> StudioChoiceTile(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.parking_undo), false, m, onClick = a.undo) },
            ),
        )

        SectionLabel(stringResource(R.string.parking_section_park_out))
        // One row per kind of space, the exit to the left on the left of the screen and the exit to the right
        // on the right, whichever way the language reads.
        val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ParkOutKind.entries.forEach { kind ->
                val pair = ParkOutOptions.filter { it.kind == kind }.sortedBy { if (it.toRight == ltr) 1 else 0 }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { o ->
                        StudioChoiceTile(parkOutIcon(o), stringResource(o.labelRes), false, Modifier.weight(1f)) { a.parkOut(o.direction) }
                    }
                }
            }
        }

        SectionLabel(stringResource(R.string.parking_section_hold_to_move), stringResource(R.string.parking_hold_hint))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HoldPad(stringResource(R.string.parking_forward), Icons.Filled.ArrowUpward, Modifier.weight(1f),
                onHold = { a.holdMove(true) }, onRelease = a.releaseMove)
            HoldPad(stringResource(R.string.parking_backward), Icons.Filled.ArrowDownward, Modifier.weight(1f),
                onHold = { a.holdMove(false) }, onRelease = a.releaseMove)
        }

        // Debug: fires every manoeuvre opcode once, whatever the car's gate says. Kept apart from the real
        // controls, with its warning next to it.
        StudioDivider()
        StudioButton(stringResource(R.string.parking_blind_probe), Modifier.fillMaxWidth(), StudioButtonStyle.Outline,
            icon = Icons.Filled.BugReport, onClick = a.blindProbe)
        StudioNote(stringResource(R.string.parking_blind_probe_hint), color = Brand.energy, icon = Icons.Filled.WarningAmber)
    }
}

/** The phase as a word in its colour with an icon, and under it whatever the controller last said. */
@Composable
private fun RpaStatus(state: RpaController.UiState) {
    val (label, phaseColor) = rpaPhaseStyle(state.phase)
    // Idle is "nothing happening": secondary text colour rather than the faint dot colour, so the word stays readable.
    val color = if (state.phase == RpaController.Phase.IDLE) Brand.muted else phaseColor
    val icon = when (state.phase) {
        RpaController.Phase.READY -> Icons.Filled.CheckCircle
        RpaController.Phase.MOVING, RpaController.Phase.PARKING_IN, RpaController.Phase.PARKING_OUT -> Icons.Filled.DirectionsCar
        RpaController.Phase.PAUSED -> Icons.Filled.PauseCircle
        RpaController.Phase.DONE -> Icons.Filled.DoneAll
        RpaController.Phase.ERROR -> Icons.Filled.ErrorOutline
        else -> Icons.Filled.LocalParking
    }
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Brand.tint(color)).border(1.dp, color.copy(alpha = 0.45f), shape).padding(12.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            if (state.connecting) CircularProgressIndicator(Modifier.size(20.dp), color = color, strokeWidth = 2.dp)
            else Icon(icon, null, tint = color, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = color)
            state.message?.let { Text(it, fontSize = 12.5.sp, color = Brand.text) }
        }
    }
}

private fun parkOutIcon(o: ParkOutOption): ImageVector = when (o.kind) {
    ParkOutKind.PARALLEL -> if (o.toRight) Icons.Filled.TurnSlightRight else Icons.Filled.TurnSlightLeft
    ParkOutKind.HEAD_PERPENDICULAR -> if (o.toRight) Icons.Filled.TurnRight else Icons.Filled.TurnLeft
    ParkOutKind.TAIL_PERPENDICULAR -> if (o.toRight) Icons.Filled.UTurnRight else Icons.Filled.UTurnLeft
}

// -------------------------------------------------------------------------------------------- pieces

/** A quiet heading for a group of controls inside a card, with an optional explanation under it. */
@Composable
private fun SectionLabel(text: String, hint: String? = null) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Brand.muted)
        if (hint != null) Text(hint, fontSize = 12.5.sp, color = Brand.muted)
    }
}

/** Two buttons of equal weight: side by side, or one above the other where the labels would not fit. */
@Composable
private fun ButtonPair(stacked: Boolean, first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    if (stacked) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            first(Modifier.fillMaxWidth())
            second(Modifier.fillMaxWidth())
        }
    } else {
        // Same height for both even when one label wraps.
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            first(Modifier.weight(1f).fillMaxHeight())
            second(Modifier.weight(1f).fillMaxHeight())
        }
    }
}

/** Tiles laid out [columns] to a row; the tiles of a short last row share it, so nothing is left hanging. */
@Composable
private fun TileRows(columns: Int, tiles: List<@Composable (Modifier) -> Unit>) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { tile -> tile(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * A dead-man's pad: the car moves while a finger is on it and stops when the finger lifts. It lights up while
 * held. [onRelease] also runs when the press is cancelled (the page scrolled, the screen went away), so a hold
 * can never outlive the touch.
 */
@Composable
private fun HoldPad(label: String, icon: ImageVector, modifier: Modifier, onHold: () -> Unit, onRelease: () -> Unit) {
    var held by remember { mutableStateOf(false) }
    val hold by rememberUpdatedState(onHold)
    val release by rememberUpdatedState(onRelease)
    val shape = RoundedCornerShape(18.dp)
    val tint = if (held) Brand.accent else Brand.text
    Column(
        modifier.heightIn(min = 96.dp).clip(shape).background(if (held) Brand.tint(Brand.accent) else Brand.surface2)
            .border(1.dp, if (held) Brand.accent else Color.Transparent, shape)
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    held = true
                    hold()
                    try { tryAwaitRelease() } finally { held = false; release() }
                })
            }
            .padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(28.dp))
        AutoSizeText(label, color = tint, maxFontSize = 14.sp, minFontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth())
    }
}
