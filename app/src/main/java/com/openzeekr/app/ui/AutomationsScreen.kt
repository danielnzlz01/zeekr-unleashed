package com.openzeekr.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openzeekr.app.Deps
import com.openzeekr.app.R
import com.openzeekr.app.autosunshade.AutoSunshadeSection
import com.openzeekr.app.carbridge.CarBridgeConfig
import com.openzeekr.app.carbridge.CarBridgeStore
import com.openzeekr.app.carbridge.CarBridgeSyncWorker
import com.openzeekr.app.carbridge.MassagePickupZone
import com.openzeekr.app.carlogs.CarLogsStore
import com.openzeekr.app.config.ConfigStore
import com.openzeekr.app.energy.FrequentPlaceGeocoder
import com.openzeekr.app.energy.FrequentPlacesEngine
import com.openzeekr.app.overheat.CabinOverheatSection
import com.openzeekr.app.sentryntfy.SentryNtfyStore
import com.openzeekr.app.ui.theme.Brand
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Dedicated **Automations** tab grouping all car-synced and background routines:
 *  - Confirmed Car Bridge Sync status (with BT / wakeup catch-up)
 *  - Smart Ready-to-Drive (default Comfort drive mode + persistent Smart Heat/Cool HVAC handoff)
 *  - Auto Sunshade (Sunrise / Sunset + Cloudy daylight)
 *  - Safe-Zone Cabin Overheat Protection
 */
@Composable
fun AutomationsScreen(
    deps: Deps,
    snackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    showPageHeader: Boolean = true,
) {
    val gridSpacing = if (Brand.isStudio) 12.dp else 16.dp
    val balancedCards: @Composable () -> Unit = {
        com.openzeekr.app.foldable.AdaptiveTwoColumns(
            left = listOf(
                { SmartReadyToDriveSection(snackbar = snackbar) },
                { CabinOverheatSection(deps, snackbar) },
            ),
            right = listOf(
                { AutoSunshadeSection(deps, snackbar) },
            ),
            spacing = gridSpacing,
        )
    }
    if (Brand.isStudio) {
        StudioPage(modifier) {
            if (showPageHeader) {
                StudioPageHeader(
                    stringResource(R.string.nav_tab_automations),
                    stringResource(R.string.automations_subtitle),
                )
            }
            CarBridgeSyncCard(snackbar = snackbar)
            balancedCards()
        }
    } else {
        Column(
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CarBridgeSyncCard(snackbar = snackbar)
            balancedCards()
            Spacer(Modifier.size(8.dp))
        }
    }
}

@Composable
internal fun CarBridgeSyncCard(
    snackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val bridgeStore = remember(ctx) { CarBridgeStore.get(ctx) }
    val bridge by bridgeStore.state.collectAsState()
    val ntfyCfg by remember(ctx) { SentryNtfyStore.get(ctx).state }.collectAsState()

    androidx.compose.runtime.LaunchedEffect(Unit) {
        bridgeStore.recomputeDirtyState(ctx)
    }

    val (pillText, pillColor) = syncPillInfo(bridge)
    val detailLine = syncDetailLine(bridge)
    val detailColor = when {
        bridge.syncingNow -> Brand.accent
        bridge.isOutdated -> Brand.crit
        bridge.hasSyncWarning -> Brand.energy
        bridge.isSynced && bridge.lastSyncedAtMs > 0L -> Brand.good
        else -> Brand.muted
    }

    fun triggerSync() {
        bridgeStore.markDirty(requestSync = true)
        CarBridgeSyncWorker.syncNow(ctx, force = true)
        snackbar(ctx.getString(R.string.car_bridge_sync_triggered))
    }

    if (Brand.isStudio) {
        StudioCard(modifier) {
            StudioCardTitle(
                stringResource(R.string.car_bridge_sync_title),
                stringResource(R.string.car_bridge_sync_sub_short),
            ) {
                if (ntfyCfg.isConfigured) {
                    StudioPill(pillText, pillColor)
                }
            }
            if (!ntfyCfg.isConfigured) {
                StudioNote(stringResource(R.string.car_bridge_sync_not_configured), icon = Icons.Outlined.Info)
            } else {
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val inlineWide = maxWidth.value.toInt() >= com.openzeekr.app.foldable.FoldableMetrics.TWO_COLUMN_PANE_DP
                    if (inlineWide) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                detailLine,
                                fontSize = 12.5.sp,
                                color = detailColor,
                                fontWeight = if (bridge.isOutdated || bridge.hasSyncWarning) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.weight(1f),
                            )
                            StudioButton(
                                text = stringResource(R.string.car_bridge_sync_now_btn),
                                style = if (bridge.isOutdated || bridge.hasSyncWarning) StudioButtonStyle.Primary else StudioButtonStyle.Tonal,
                                busy = bridge.syncingNow,
                                onClick = ::triggerSync,
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                detailLine,
                                fontSize = 12.5.sp,
                                color = detailColor,
                                fontWeight = if (bridge.isOutdated || bridge.hasSyncWarning) FontWeight.SemiBold else FontWeight.Normal,
                            )
                            StudioButton(
                                text = stringResource(R.string.car_bridge_sync_now_btn),
                                modifier = Modifier.fillMaxWidth(),
                                style = if (bridge.isOutdated || bridge.hasSyncWarning) StudioButtonStyle.Primary else StudioButtonStyle.Tonal,
                                busy = bridge.syncingNow,
                                onClick = ::triggerSync,
                            )
                        }
                    }
                }
            }
        }
    } else {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeader(stringResource(R.string.car_bridge_sync_title))
            CockpitCard {
                if (!ntfyCfg.isConfigured) {
                    Text(stringResource(R.string.car_bridge_sync_not_configured), fontSize = 12.sp, color = Brand.muted)
                } else {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            detailLine,
                            fontSize = 12.sp,
                            color = detailColor,
                            fontWeight = if (bridge.isOutdated || bridge.hasSyncWarning) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                        )
                        Text(pillText, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = pillColor)
                    }
                    GhostButton(
                        text = if (bridge.syncingNow) stringResource(R.string.car_bridge_sync_pill_syncing)
                        else stringResource(R.string.car_bridge_sync_now_btn),
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !bridge.syncingNow,
                        onClick = ::triggerSync,
                    )
                }
            }
        }
    }
}

@Composable
internal fun SmartReadyToDriveSection(
    snackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val bridgeStore = remember(ctx) { CarBridgeStore.get(ctx) }
    val bridge by bridgeStore.state.collectAsState()

    val collapseStore = remember(ctx) { UiCollapseStore.get(ctx) }
    val (ventExpanded, toggleVentExpanded) = rememberPersistentExpanded(UiCollapseStore.KEY_AUTO_RTD_VENT, false)
    val (heatExpanded, toggleHeatExpanded) = rememberPersistentExpanded(UiCollapseStore.KEY_AUTO_RTD_HEAT, false)
    val (steerExpanded, toggleSteerExpanded) = rememberPersistentExpanded(UiCollapseStore.KEY_AUTO_RTD_STEER, false)
    val (massageExpanded, toggleMassageExpanded) = rememberPersistentExpanded(UiCollapseStore.KEY_AUTO_RTD_MASSAGE, false)

    fun updateLocal(transform: (CarBridgeConfig) -> CarBridgeConfig) {
        bridgeStore.updateCarSetting(transform = transform)
        bridgeStore.recomputeDirtyState(ctx)
    }

    val seatDrvShort = stringResource(R.string.rtd_seat_driver_short)
    val seatPasShort = stringResource(R.string.rtd_seat_passenger_short)
    val seatRearShort = stringResource(R.string.rtd_seat_rear_short)

    fun formatSeatsSummary(mask: Int, includeRear: Boolean): String {
        val parts = buildList {
            if ((mask and CarBridgeStore.SEAT_DRIVER) != 0) add(seatDrvShort)
            if ((mask and CarBridgeStore.SEAT_PASSENGER) != 0) add(seatPasShort)
            if (includeRear && (mask and CarBridgeStore.SEAT_REAR) != 0) add(seatRearShort)
        }
        return parts.joinToString(" + ").ifEmpty { seatDrvShort }
    }

    val autoSummaryLabel = stringResource(R.string.rtd_level_auto_summary)
    fun formatLevelSummary(level: Int): String = if (level <= 0) {
        autoSummaryLabel
    } else {
        ctx.getString(R.string.rtd_level_chip, level)
    }

    val ventSummary = stringResource(
        R.string.rtd_summary_vent_fmt,
        formatSeatsSummary(bridge.autoSeatVentSeats, includeRear = false),
        bridge.autoSeatVentMinC,
        formatLevelSummary(bridge.autoSeatVentLevel),
    )
    val heatSummary = stringResource(
        R.string.rtd_summary_heat_fmt,
        formatSeatsSummary(bridge.autoSeatHeatSeats, includeRear = true),
        bridge.autoSeatHeatMaxC,
        formatLevelSummary(bridge.autoSeatHeatLevel),
    )
    val steerSummary = stringResource(
        R.string.rtd_summary_steer_fmt,
        bridge.autoSeatHeatMaxC,
        formatLevelSummary(bridge.autoSteerHeatLevel),
    )
    val massageDelayStr = if (bridge.autoMassageDelayMin == 0) {
        stringResource(R.string.rtd_massage_immediate)
    } else {
        stringResource(R.string.rtd_massage_min_chip, bridge.autoMassageDelayMin)
    }
    val pickupZones = bridge.massagePickupZones
    val pickupCount = pickupZones.size
    val anyVipZone = pickupZones.any { it.isVip }
    val massageAnyActive = bridge.autoDriverMassageEnabled || pickupCount > 0
    val massageSummary = when {
        !bridge.autoDriverMassageEnabled && pickupCount == 0 ->
            stringResource(R.string.rtd_massage_status_off)
        !bridge.autoDriverMassageEnabled && pickupCount == 1 -> {
            val z = pickupZones.first()
            val modeLbl = if (z.isVip) {
                stringResource(R.string.rtd_massage_pickup_vip)
            } else {
                stringResource(R.string.rtd_massage_pickup_once)
            }
            stringResource(
                R.string.rtd_massage_pickup_only_named_fmt,
                modeLbl,
                z.name.ifBlank { "Zone" },
                bridge.autoMassageLevel,
            )
        }
        !bridge.autoDriverMassageEnabled ->
            stringResource(R.string.rtd_massage_pickup_only_fmt, bridge.autoMassageLevel, pickupCount)
        pickupCount > 0 ->
            stringResource(
                R.string.rtd_summary_massage_fmt,
                formatSeatsSummary(bridge.autoMassageSeats, includeRear = false),
                bridge.autoMassageLevel,
                massageDelayStr,
            ) + " · +$pickupCount"
        else ->
            stringResource(
                R.string.rtd_summary_massage_fmt,
                formatSeatsSummary(bridge.autoMassageSeats, includeRear = false),
                bridge.autoMassageLevel,
                massageDelayStr,
            )
    }
    val massageBadgeText = when {
        bridge.autoDriverMassageEnabled -> stringResource(R.string.rtd_massage_status_on)
        anyVipZone -> stringResource(R.string.rtd_massage_pickup_vip)
        pickupCount > 0 -> stringResource(R.string.rtd_massage_pickup_once)
        else -> stringResource(R.string.rtd_massage_status_off)
    }
    val massageBadgeColor = when {
        bridge.autoDriverMassageEnabled -> if (Brand.isStudio) Brand.accent else Brand.good
        anyVipZone -> Brand.energy
        pickupCount > 0 -> Brand.accent
        else -> Brand.muted
    }

    val ventTempOptions = CarBridgeStore.SEAT_VENT_PRESETS_C.map { c -> c to stringResource(R.string.rtd_temp_c_chip, c) }
    val heatTempOptions = CarBridgeStore.SEAT_HEAT_PRESETS_C.map { c -> c to stringResource(R.string.rtd_temp_c_chip, c) }
    val autoLevelOptions = CarBridgeStore.SEAT_LEVEL_PRESETS_AUTO.map { lvl ->
        lvl to if (lvl == 0) stringResource(R.string.rtd_level_auto) else stringResource(R.string.rtd_level_chip, lvl)
    }
    val massageLevelOptions = CarBridgeStore.MASSAGE_LEVEL_PRESETS.map { lvl ->
        lvl to stringResource(R.string.rtd_level_chip, lvl)
    }
    val massageDelayOptions = CarBridgeStore.MASSAGE_DELAY_PRESETS_MIN.map { min ->
        min to if (min == 0) {
            stringResource(R.string.rtd_massage_immediate)
        } else {
            stringResource(R.string.rtd_massage_min_chip, min)
        }
    }

    @Composable
    fun PresetChipRow(
        label: String,
        options: List<Pair<Int, String>>,
        selected: Int,
        onSelect: (Int) -> Unit,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 2.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(label, fontSize = 11.5.sp, color = Brand.muted, fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                options.forEach { (value, text) ->
                    ChoiceChipBox(
                        text = text,
                        selected = value == selected,
                        onClick = { onSelect(value) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    @Composable
    fun SeatMaskRow(
        mask: Int,
        includeRear: Boolean,
        onToggleBit: (Int) -> Unit,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 2.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(stringResource(R.string.rtd_seats_label), fontSize = 11.5.sp, color = Brand.muted, fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ChoiceChipBox(
                    text = stringResource(R.string.rtd_seat_driver),
                    selected = (mask and CarBridgeStore.SEAT_DRIVER) != 0,
                    onClick = { onToggleBit(CarBridgeStore.SEAT_DRIVER) },
                    modifier = Modifier.weight(1f),
                )
                ChoiceChipBox(
                    text = stringResource(R.string.rtd_seat_passenger),
                    selected = (mask and CarBridgeStore.SEAT_PASSENGER) != 0,
                    onClick = { onToggleBit(CarBridgeStore.SEAT_PASSENGER) },
                    modifier = Modifier.weight(1f),
                )
                if (includeRear) {
                    ChoiceChipBox(
                        text = stringResource(R.string.rtd_seat_rear),
                        selected = (mask and CarBridgeStore.SEAT_REAR) != 0,
                        onClick = { onToggleBit(CarBridgeStore.SEAT_REAR) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    @Composable
    fun ExpandableRuleRow(
        title: String,
        summary: String,
        checked: Boolean,
        expanded: Boolean,
        onToggleExpand: () -> Unit,
        onCheckedChange: (Boolean) -> Unit,
        drawerContent: @Composable () -> Unit,
    ) {
        val chevronDeg by animateFloatAsState(targetValue = if (expanded) 180f else 0f, label = "rtd_chevron")
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onToggleExpand)
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = title,
                            fontSize = if (Brand.isStudio) 13.5.sp else 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Brand.text,
                        )
                        Text(
                            text = summary,
                            fontSize = 11.5.sp,
                            color = if (checked) Brand.accent else Brand.muted,
                            lineHeight = 15.sp,
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.ExpandMore,
                        contentDescription = null,
                        tint = if (expanded) Brand.accent else Brand.muted,
                        modifier = Modifier
                            .size(18.dp)
                            .rotate(chevronDeg),
                    )
                }
                Switch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    colors = brandSwitchColors(if (Brand.isStudio) Brand.accent else Brand.good),
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brand.surface2.copy(alpha = 0.65f))
                        .border(1.dp, Brand.cardBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    drawerContent()
                }
            }
        }
    }

    @Composable
    fun SmartSeatRulesContent() {
        ExpandableRuleRow(
            title = stringResource(R.string.rtd_seat_vent_title),
            summary = ventSummary,
            checked = bridge.autoSeatVentEnabled,
            expanded = ventExpanded,
            onToggleExpand = toggleVentExpanded,
            onCheckedChange = { on ->
                updateLocal { it.copy(autoSeatVentEnabled = on) }
                collapseStore.setExpanded(UiCollapseStore.KEY_AUTO_RTD_VENT, on)
            },
        ) {
            SeatMaskRow(
                mask = bridge.autoSeatVentSeats,
                includeRear = false,
                onToggleBit = { bit ->
                    updateLocal {
                        it.copy(
                            autoSeatVentSeats = CarBridgeStore.toggleSeatBit(
                                it.autoSeatVentSeats,
                                bit,
                                CarBridgeStore.SEAT_DRIVER or CarBridgeStore.SEAT_PASSENGER,
                            ),
                        )
                    }
                },
            )
            PresetChipRow(
                label = stringResource(R.string.rtd_level_label),
                options = autoLevelOptions,
                selected = bridge.autoSeatVentLevel,
                onSelect = { lvl -> updateLocal { it.copy(autoSeatVentLevel = lvl) } },
            )
            PresetChipRow(
                label = stringResource(R.string.rtd_seat_vent_threshold),
                options = ventTempOptions,
                selected = bridge.autoSeatVentMinC,
                onSelect = { c -> updateLocal { it.copy(autoSeatVentMinC = c) } },
            )
            Text(
                text = stringResource(R.string.rtd_seat_occupancy_note),
                fontSize = 10.5.sp,
                color = Brand.muted,
            )
        }
        if (Brand.isStudio) StudioDivider()
        ExpandableRuleRow(
            title = stringResource(R.string.rtd_seat_heat_title),
            summary = heatSummary,
            checked = bridge.autoSeatHeatEnabled,
            expanded = heatExpanded,
            onToggleExpand = toggleHeatExpanded,
            onCheckedChange = { on ->
                updateLocal { it.copy(autoSeatHeatEnabled = on) }
                collapseStore.setExpanded(UiCollapseStore.KEY_AUTO_RTD_HEAT, on)
            },
        ) {
            SeatMaskRow(
                mask = bridge.autoSeatHeatSeats,
                includeRear = true,
                onToggleBit = { bit ->
                    updateLocal {
                        it.copy(
                            autoSeatHeatSeats = CarBridgeStore.toggleSeatBit(
                                it.autoSeatHeatSeats,
                                bit,
                                CarBridgeStore.SEAT_DRIVER or CarBridgeStore.SEAT_PASSENGER or CarBridgeStore.SEAT_REAR,
                            ),
                        )
                    }
                },
            )
            PresetChipRow(
                label = stringResource(R.string.rtd_level_label),
                options = autoLevelOptions,
                selected = bridge.autoSeatHeatLevel,
                onSelect = { lvl -> updateLocal { it.copy(autoSeatHeatLevel = lvl) } },
            )
            PresetChipRow(
                label = stringResource(R.string.rtd_seat_heat_threshold),
                options = heatTempOptions,
                selected = bridge.autoSeatHeatMaxC,
                onSelect = { c -> updateLocal { it.copy(autoSeatHeatMaxC = c) } },
            )
            Text(
                text = stringResource(R.string.rtd_seat_occupancy_note),
                fontSize = 10.5.sp,
                color = Brand.muted,
            )
        }
        if (Brand.isStudio) StudioDivider()
        ExpandableRuleRow(
            title = stringResource(R.string.rtd_steer_heat_title),
            summary = steerSummary,
            checked = bridge.autoSteerHeatEnabled,
            expanded = steerExpanded,
            onToggleExpand = toggleSteerExpanded,
            onCheckedChange = { on ->
                updateLocal { it.copy(autoSteerHeatEnabled = on) }
                collapseStore.setExpanded(UiCollapseStore.KEY_AUTO_RTD_STEER, on)
            },
        ) {
            PresetChipRow(
                label = stringResource(R.string.rtd_level_label),
                options = autoLevelOptions,
                selected = bridge.autoSteerHeatLevel,
                onSelect = { lvl -> updateLocal { it.copy(autoSteerHeatLevel = lvl) } },
            )
            PresetChipRow(
                label = stringResource(R.string.rtd_seat_heat_threshold),
                options = heatTempOptions,
                selected = bridge.autoSeatHeatMaxC,
                onSelect = { c -> updateLocal { it.copy(autoSeatHeatMaxC = c) } },
            )
        }
        if (Brand.isStudio) StudioDivider()
        val massageChevronDeg by animateFloatAsState(
            targetValue = if (massageExpanded) 180f else 0f,
            label = "massageChevron",
        )
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = toggleMassageExpanded)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.rtd_driver_massage_title),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Brand.text,
                    )
                    Text(
                        text = massageSummary,
                        fontSize = 11.5.sp,
                        color = if (massageAnyActive) massageBadgeColor else Brand.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val badgeShape = RoundedCornerShape(999.dp)
                Box(
                    modifier = Modifier
                        .clip(badgeShape)
                        .background(if (massageAnyActive) Brand.tint(massageBadgeColor) else Brand.surface2)
                        .border(
                            width = 0.8.dp,
                            color = if (massageAnyActive) massageBadgeColor else Brand.cardBorder,
                            shape = badgeShape,
                        )
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = massageBadgeText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = massageBadgeColor,
                        maxLines = 1,
                    )
                }
                Icon(
                    imageVector = Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = if (massageExpanded) Brand.accent else Brand.muted,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(massageChevronDeg),
                )
            }
            AnimatedVisibility(visible = massageExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brand.surface2.copy(alpha = 0.65f))
                        .border(1.dp, Brand.cardBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // 1) Shared Intensity (L1 / L2 / L3) for both Timed and Pickup/VIP
                    PresetChipRow(
                        label = stringResource(R.string.rtd_level_label),
                        options = massageLevelOptions,
                        selected = bridge.autoMassageLevel,
                        onSelect = { lvl -> updateLocal { it.copy(autoMassageLevel = lvl) } },
                    )

                    StudioDivider()

                    // 2) Timed Occupancy Massage (explicit toggle; collapses Seats & Delay when OFF)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.rtd_massage_timed_title),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Brand.text,
                                )
                                Text(
                                    text = stringResource(R.string.rtd_massage_timed_sub),
                                    fontSize = 10.5.sp,
                                    color = Brand.muted,
                                )
                            }
                            Switch(
                                checked = bridge.autoDriverMassageEnabled,
                                onCheckedChange = { on -> updateLocal { it.copy(autoDriverMassageEnabled = on) } },
                                colors = brandSwitchColors(if (Brand.isStudio) Brand.accent else Brand.good),
                            )
                        }
                        AnimatedVisibility(visible = bridge.autoDriverMassageEnabled) {
                            Column(
                                modifier = Modifier.padding(top = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                SeatMaskRow(
                                    mask = bridge.autoMassageSeats,
                                    includeRear = false,
                                    onToggleBit = { bit ->
                                        updateLocal {
                                            it.copy(
                                                autoMassageSeats = CarBridgeStore.toggleSeatBit(
                                                    it.autoMassageSeats,
                                                    bit,
                                                    CarBridgeStore.SEAT_DRIVER or CarBridgeStore.SEAT_PASSENGER,
                                                ),
                                            )
                                        }
                                    },
                                )
                                PresetChipRow(
                                    label = stringResource(R.string.rtd_massage_delay_label),
                                    options = massageDelayOptions,
                                    selected = bridge.autoMassageDelayMin,
                                    onSelect = { m -> updateLocal { it.copy(autoMassageDelayMin = m) } },
                                )
                                Text(
                                    text = stringResource(R.string.rtd_seat_occupancy_note),
                                    fontSize = 10.5.sp,
                                    color = Brand.muted,
                                )
                            }
                        }
                    }

                    StudioDivider()

                    // 3) Passenger Pickup & VIP Zones (Active-only list + Searchable Picker)
                    MassagePickupZonesEditor(
                        selectedZones = bridge.massagePickupZones,
                        onUpdateZones = { next -> updateLocal { it.copy(massagePickupZones = next) } },
                        snackbar = snackbar,
                    )
                }
            }
        }
    }

    val applyDefaultProfileOnStart =
        com.openzeekr.app.carbridge.CarBridgeStore.sanitizeDriveMode(bridge.defaultDriveMode) != "off"
    fun setApplyProfileOnStart(enabled: Boolean) {
        val targetMode = if (enabled) bridge.driveProfiles.defaultProfile.accel else "off"
        updateLocal {
            it.copy(
                defaultDriveMode = targetMode,
                defaultComfortOnConnect = targetMode == "comfort",
            )
        }
    }
    fun onUpdateDriveProfiles(next: com.openzeekr.app.carbridge.DriveProfilesConfig) {
        updateLocal { cur ->
            val enabled = com.openzeekr.app.carbridge.CarBridgeStore.sanitizeDriveMode(cur.defaultDriveMode) != "off"
            val syncedMode = if (enabled) next.defaultProfile.accel else "off"
            cur.copy(
                driveProfiles = next,
                defaultDriveMode = syncedMode,
                defaultComfortOnConnect = syncedMode == "comfort",
            )
        }
    }

    if (Brand.isStudio) {
        StudioCard(modifier) {
            StudioCardTitle(
                stringResource(R.string.rtd_title),
                stringResource(R.string.rtd_sub_short),
            )
            StudioSwitchRow(
                title = stringResource(R.string.rtd_drive_mode_title),
                checked = applyDefaultProfileOnStart,
                subtitle = stringResource(R.string.rtd_profile_sub_short),
                onCheckedChange = ::setApplyProfileOnStart,
            )
            StudioDivider()
            DriveProfilesEditor(
                profiles = bridge.driveProfiles,
                onUpdate = ::onUpdateDriveProfiles,
            )
            StudioDivider()
            StudioSwitchRow(
                title = stringResource(R.string.rtd_climate_handoff_title),
                checked = bridge.preserveSmartClimateHandoff,
                subtitle = stringResource(R.string.rtd_smart_hold_sub_short),
                onCheckedChange = { on -> updateLocal { it.copy(preserveSmartClimateHandoff = on) } },
            )
            StudioDivider()
            StudioSwitchRow(
                title = stringResource(R.string.rtd_keep_recirc_title),
                checked = bridge.keepRecircOnAcOff,
                subtitle = stringResource(R.string.rtd_recirc_sub_short),
                onCheckedChange = { on -> updateLocal { it.copy(keepRecircOnAcOff = on) } },
            )
            StudioDivider()
            SmartSeatRulesContent()
        }
    } else {
        @Composable
        fun ClassicToggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(subtitle, fontSize = 11.5.sp, color = Brand.muted)
                }
                Switch(
                    checked = checked,
                    onCheckedChange = onChange,
                    colors = brandSwitchColors(Brand.good),
                )
            }
        }
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeader(stringResource(R.string.rtd_title))
            CockpitCard {
                ClassicToggle(
                    title = stringResource(R.string.rtd_drive_mode_title),
                    subtitle = stringResource(R.string.rtd_drive_mode_sub),
                    checked = applyDefaultProfileOnStart,
                    onChange = ::setApplyProfileOnStart,
                )
                DriveProfilesEditor(
                    profiles = bridge.driveProfiles,
                    onUpdate = ::onUpdateDriveProfiles,
                )
                ClassicToggle(
                    title = stringResource(R.string.rtd_climate_handoff_title),
                    subtitle = stringResource(R.string.rtd_climate_handoff_sub),
                    checked = bridge.preserveSmartClimateHandoff,
                    onChange = { on -> updateLocal { it.copy(preserveSmartClimateHandoff = on) } },
                )
                ClassicToggle(
                    title = stringResource(R.string.rtd_keep_recirc_title),
                    subtitle = stringResource(R.string.rtd_keep_recirc_sub),
                    checked = bridge.keepRecircOnAcOff,
                    onChange = { on -> updateLocal { it.copy(keepRecircOnAcOff = on) } },
                )
                SmartSeatRulesContent()
            }
        }
    }
}

@Composable
private fun DriveProfilesEditor(
    profiles: com.openzeekr.app.carbridge.DriveProfilesConfig,
    onUpdate: (com.openzeekr.app.carbridge.DriveProfilesConfig) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var activeTab by remember { mutableStateOf("default") }

    val currentSpec = profiles.forKey(activeTab)
    fun cap(s: String): String = s.replaceFirstChar { it.uppercase() }
    val summary = "Default: ${cap(profiles.defaultProfile.accel)}/${cap(profiles.defaultProfile.steer)}/${cap(profiles.defaultProfile.damp)}"

    fun updateActive(transform: (com.openzeekr.app.carbridge.DriveProfileSpec) -> com.openzeekr.app.carbridge.DriveProfileSpec) {
        val next = when (activeTab) {
            "sport" -> profiles.copy(sportProfile = transform(profiles.sportProfile))
            "comfort" -> profiles.copy(comfortProfile = transform(profiles.comfortProfile))
            else -> profiles.copy(defaultProfile = transform(profiles.defaultProfile))
        }
        onUpdate(next)
    }

    @Composable
    fun LevelRow(label: String, selected: String, note: String? = null, onPick: (String) -> Unit) {
        val levels = listOf("comfort" to "Comfort", "standard" to "Standard", "sport" to "Sport")
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Brand.text)
                if (!note.isNullOrBlank()) {
                    Text(note, fontSize = 10.sp, color = Brand.muted)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                levels.forEach { (wire, txt) ->
                    val isSel = selected == wire
                    val shape = RoundedCornerShape(9.dp)
                    val tint = when (wire) {
                        "sport" -> Brand.energy
                        "comfort" -> Brand.good
                        else -> Brand.accent
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .background(if (isSel) Brand.tint(tint) else Brand.surface2)
                            .border(if (isSel) 1.2.dp else 0.7.dp, if (isSel) tint else Brand.cardBorder, shape)
                            .clickable { onPick(wire) }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = txt,
                            fontSize = 11.sp,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSel) tint else Brand.text,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    CollapsibleTuningDrawer(
        title = "Custom Drive Profiles (Jarvis & Start)",
        summary = summary,
        expanded = expanded,
        onToggle = { expanded = !expanded },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Synced to the car. Default applies automatically on fresh drives; say \"perfil sport\", \"perfil confort\", or \"perfil default\" to Jarvis anytime.",
                fontSize = 11.sp,
                color = Brand.muted,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("default" to "Default", "sport" to "Sport", "comfort" to "Comfort").forEach { (key, title) ->
                    val isSel = activeTab == key
                    val shape = RoundedCornerShape(10.dp)
                    val tint = when (key) {
                        "sport" -> Brand.energy
                        "comfort" -> Brand.good
                        else -> Brand.accent
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .background(if (isSel) Brand.tint(tint) else Brand.surface2)
                            .border(if (isSel) 1.2.dp else 0.7.dp, if (isSel) tint else Brand.cardBorder, shape)
                            .clickable { activeTab = key }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = title,
                            fontSize = 11.5.sp,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSel) tint else Brand.text,
                            maxLines = 1,
                        )
                    }
                }
            }
            LevelRow("Acceleration", currentSpec.accel) { v -> updateActive { it.copy(accel = v) } }
            LevelRow("Steering", currentSpec.steer) { v -> updateActive { it.copy(steer = v) } }
            LevelRow("Damping", currentSpec.damp) { v -> updateActive { it.copy(damp = v) } }
            LevelRow("Brake Assistance", currentSpec.brake, note = "(applies at 0 km/h in Drive)") { v ->
                updateActive { it.copy(brake = v) }
            }
        }
    }
}

private data class PickupZoneCandidate(
    val key: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val radiusM: Int,
    val tagRes: Int,
    val isTrusted: Boolean,
    val visitCount: Int = 0,
)

@Composable
private fun MassagePickupZonesEditor(
    selectedZones: List<MassagePickupZone>,
    onUpdateZones: (List<MassagePickupZone>) -> Unit,
    snackbar: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val configStore = remember(ctx) { ConfigStore.get(ctx) }
    val appCfg by configStore.config.collectAsState()
    val logsStore = remember(ctx) { CarLogsStore.get(ctx) }
    val logsState by logsStore.state.collectAsState()
    val bridgeStore = remember(ctx) { CarBridgeStore.get(ctx) }
    val liveCar by bridgeStore.liveStatus.collectAsState()

    val customLabels = remember(ctx, logsState.trips.size) { FrequentPlacesEngine.loadCustomLabels(ctx) }
    val spotOverrides = remember(ctx, logsState.trips.size) { FrequentPlacesEngine.loadSpotOverrides(ctx) }
    val hiddenSpots = remember(ctx, logsState.trips.size) { FrequentPlacesEngine.loadHiddenSpots(ctx) }
    val grandfatheredIds = remember(ctx, logsState.trips.size, appCfg.sentryExclusionZones, customLabels, spotOverrides, hiddenSpots) {
        FrequentPlacesEngine.loadOrMigrateGrandfatheredIds(
            context = ctx,
            trips = logsState.trips,
            trustedZones = appCfg.sentryExclusionZones,
            customLabels = customLabels,
            spotOverrides = spotOverrides,
            hiddenSpots = hiddenSpots,
        )
    }
    val geocodedLabels by FrequentPlaceGeocoder.labelsFlow.collectAsState()
    LaunchedEffect(ctx) { FrequentPlaceGeocoder.loadCachedLabels(ctx) }

    val discoveredPlaces = remember(
        logsState.trips,
        appCfg.sentryExclusionZones,
        logsState.tariffs.batteryCapacityKwh,
        customLabels,
        spotOverrides,
        hiddenSpots,
        grandfatheredIds,
        geocodedLabels,
    ) {
        FrequentPlacesEngine.analyze(
            trips = logsState.trips,
            trustedZones = appCfg.sentryExclusionZones,
            batteryCapacityKwh = logsState.tariffs.batteryCapacityKwh,
            customLabels = customLabels,
            spotOverrides = spotOverrides,
            hiddenSpots = hiddenSpots,
            grandfatheredIds = grandfatheredIds,
            resolvedLabels = geocodedLabels,
        ).first
    }
    LaunchedEffect(discoveredPlaces, customLabels) {
        FrequentPlaceGeocoder.resolveMissingAsync(ctx, discoveredPlaces, customLabels)
    }

    val trustedCandidates = remember(appCfg.sentryExclusionZones) {
        appCfg.sentryExclusionZones.mapNotNull { z ->
            if (!FrequentPlacesEngine.isValidCoord(z.lat, z.lng)) return@mapNotNull null
            val name = z.name.trim().ifBlank { "Trusted Area" }
            PickupZoneCandidate(
                key = "t:${name.lowercase(Locale.ROOT)}:${Math.round(z.lat * 1000)}",
                name = name,
                lat = z.lat,
                lon = z.lng,
                radiusM = z.radiusMeters.toInt().coerceIn(80, 1500),
                tagRes = R.string.rtd_massage_pickup_tag_trusted,
                isTrusted = true,
            )
        }
    }
    val frequentCandidates = remember(discoveredPlaces, trustedCandidates) {
        discoveredPlaces
            .filter { p ->
                !p.isTrustedArea &&
                    FrequentPlacesEngine.isValidCoord(p.lat, p.lon) &&
                    trustedCandidates.none { t ->
                        FrequentPlacesEngine.distanceMeters(t.lat, t.lon, p.lat, p.lon) <= 150.0
                    }
            }
            .sortedByDescending { it.visitCount }
            .map { p ->
                PickupZoneCandidate(
                    key = "f:${p.id}",
                    name = p.label,
                    lat = p.lat,
                    lon = p.lon,
                    radiusM = p.radiusMeters.toInt().coerceIn(80, 1500),
                    tagRes = R.string.rtd_massage_pickup_tag_frequent,
                    isTrusted = false,
                    visitCount = p.visitCount,
                )
            }
    }

    fun sourceTagResFor(zone: MassagePickupZone): Int = when {
        trustedCandidates.any {
            FrequentPlacesEngine.distanceMeters(it.lat, it.lon, zone.lat, zone.lon) <=
                maxOf(120.0, it.radiusM.toDouble() * 0.5)
        } -> R.string.rtd_massage_pickup_tag_trusted
        frequentCandidates.any {
            FrequentPlacesEngine.distanceMeters(it.lat, it.lon, zone.lat, zone.lon) <=
                maxOf(120.0, it.radiusM.toDouble() * 0.5)
        } -> R.string.rtd_massage_pickup_tag_frequent
        else -> R.string.rtd_massage_pickup_tag_custom
    }

    fun matchSelected(c: PickupZoneCandidate): MassagePickupZone? =
        selectedZones.firstOrNull { z ->
            FrequentPlacesEngine.distanceMeters(c.lat, c.lon, z.lat, z.lon) <=
                maxOf(120.0, c.radiusM.toDouble() * 0.5)
        }

    fun setCandidateMode(c: PickupZoneCandidate, modeOrNull: String?) {
        val filtered = selectedZones.filterNot { z ->
            FrequentPlacesEngine.distanceMeters(c.lat, c.lon, z.lat, z.lon) <=
                maxOf(120.0, c.radiusM.toDouble() * 0.5)
        }
        val next = if (modeOrNull == null) {
            filtered
        } else {
            filtered + MassagePickupZone(
                name = c.name,
                lat = c.lat,
                lon = c.lon,
                radiusM = c.radiusM,
                mode = modeOrNull,
            ).sanitized()
        }
        onUpdateZones(next.take(MassagePickupZone.MAX_ZONES))
    }

    fun updateZoneMode(zone: MassagePickupZone, newMode: String) {
        val next = selectedZones.map { z ->
            if (z == zone) z.copy(mode = newMode).sanitized() else z
        }
        onUpdateZones(next)
    }

    fun removeZone(zone: MassagePickupZone) {
        onUpdateZones(selectedZones.filterNot { it == zone })
    }

    var pickerOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var addDialogCoords by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var addDialogName by remember { mutableStateOf("") }

    @Suppress("MissingPermission")
    fun resolveCurrentGps(): Pair<Double, Double>? {
        val carLat = liveCar?.lat
        val carLon = liveCar?.lon
        if (carLat != null && carLon != null && FrequentPlacesEngine.isValidCoord(carLat, carLon)) {
            return carLat to carLon
        }
        return runCatching {
            val lm = ctx.getSystemService(android.location.LocationManager::class.java) ?: return@runCatching null
            val providers = listOf(
                android.location.LocationManager.GPS_PROVIDER,
                android.location.LocationManager.NETWORK_PROVIDER,
            )
            val loc = providers.mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
                .maxByOrNull { it.time }
            if (loc != null && FrequentPlacesEngine.isValidCoord(loc.latitude, loc.longitude)) {
                loc.latitude to loc.longitude
            } else {
                null
            }
        }.getOrNull()
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.rtd_massage_pickup_title),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Brand.text,
        )
        Text(
            text = stringResource(R.string.rtd_massage_pickup_sub),
            fontSize = 10.5.sp,
            color = Brand.muted,
        )

        // Inline: show ONLY active Pickup/VIP zones so the card stays clean & compact
        if (selectedZones.isEmpty()) {
            Text(
                text = stringResource(R.string.rtd_massage_pickup_empty),
                fontSize = 11.sp,
                color = Brand.muted,
            )
        } else {
            selectedZones.forEach { zone ->
                val tagRes = sourceTagResFor(zone)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Brand.surface)
                        .border(0.7.dp, Brand.cardBorder, RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = zone.name.ifBlank { "Custom Spot" },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Brand.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(tagRes),
                            fontSize = 9.5.sp,
                            color = Brand.muted,
                            maxLines = 1,
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val pills = listOf(
                            Triple(MassagePickupZone.MODE_ONCE, stringResource(R.string.rtd_massage_pickup_once), Brand.accent),
                            Triple(MassagePickupZone.MODE_UNTIL_RETURN, stringResource(R.string.rtd_massage_pickup_vip), Brand.energy),
                        )
                        pills.forEach { (mode, label, tint) ->
                            val isSel = zone.mode == mode
                            val shape = RoundedCornerShape(8.dp)
                            Box(
                                modifier = Modifier
                                    .clip(shape)
                                    .background(if (isSel) Brand.tint(tint) else Brand.surface2)
                                    .border(
                                        width = if (isSel) 1.1.dp else 0.6.dp,
                                        color = if (isSel) tint else Brand.cardBorder,
                                        shape = shape,
                                    )
                                    .clickable { updateZoneMode(zone, mode) }
                                    .padding(horizontal = 7.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 10.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSel) tint else Brand.muted,
                                    maxLines = 1,
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .clickable { removeZone(zone) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = null,
                                tint = Brand.muted,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
        }

        val addShape = RoundedCornerShape(9.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(addShape)
                .background(Brand.surface)
                .border(0.8.dp, Brand.accent.copy(alpha = 0.5f), addShape)
                .clickable {
                    searchQuery = ""
                    pickerOpen = true
                }
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.rtd_massage_pickup_add_btn),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Brand.accent,
            )
        }
    }

    // Searchable Picker Dialog (Trusted Areas -> Most Frequent Places -> Current GPS)
    if (pickerOpen) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        val filteredTrusted = remember(trustedCandidates, q) {
            if (q.isEmpty()) trustedCandidates
            else trustedCandidates.filter { it.name.lowercase(Locale.ROOT).contains(q) }
        }
        val filteredFrequent = remember(frequentCandidates, q) {
            if (q.isEmpty()) frequentCandidates
            else frequentCandidates.filter { it.name.lowercase(Locale.ROOT).contains(q) }
        }

        @Composable
        fun PickerCandidateRow(c: PickupZoneCandidate) {
            val activeZone = matchSelected(c)
            val activeMode = activeZone?.mode
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Brand.surface2.copy(alpha = 0.7f))
                    .border(0.7.dp, Brand.cardBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = c.name,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Brand.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val sub = if (c.isTrusted) {
                        stringResource(R.string.rtd_massage_pickup_tag_trusted)
                    } else if (c.visitCount > 0) {
                        stringResource(R.string.rtd_massage_pickup_visits_fmt, c.visitCount)
                    } else {
                        stringResource(R.string.rtd_massage_pickup_tag_frequent)
                    }
                    Text(
                        text = sub,
                        fontSize = 10.sp,
                        color = Brand.muted,
                        maxLines = 1,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val modes = listOf(
                        Triple(MassagePickupZone.MODE_ONCE, stringResource(R.string.rtd_massage_pickup_once), Brand.accent),
                        Triple(MassagePickupZone.MODE_UNTIL_RETURN, stringResource(R.string.rtd_massage_pickup_vip), Brand.energy),
                    )
                    modes.forEach { (mode, label, tint) ->
                        val isSel = activeMode == mode
                        val shape = RoundedCornerShape(8.dp)
                        Box(
                            modifier = Modifier
                                .clip(shape)
                                .background(if (isSel) Brand.tint(tint) else Brand.surface)
                                .border(
                                    width = if (isSel) 1.1.dp else 0.6.dp,
                                    color = if (isSel) tint else Brand.cardBorder,
                                    shape = shape,
                                )
                                .clickable {
                                    // Tapping an already-active mode toggles it off; otherwise selects it
                                    setCandidateMode(c, if (isSel) null else mode)
                                }
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                fontSize = 10.5.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSel) tint else Brand.muted,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        AlertDialog(
            onDismissRequest = { pickerOpen = false },
            title = {
                Text(
                    text = stringResource(R.string.rtd_massage_pickup_picker_title),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it.take(40) },
                        singleLine = true,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = null,
                                tint = Brand.muted,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = null,
                                    tint = Brand.muted,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { searchQuery = "" },
                                )
                            }
                        } else null,
                        placeholder = {
                            Text(
                                text = stringResource(R.string.rtd_massage_pickup_search_hint),
                                fontSize = 12.sp,
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (filteredTrusted.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.rtd_massage_pickup_section_trusted),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Brand.accent,
                            )
                            filteredTrusted.forEach { PickerCandidateRow(it) }
                        }
                        if (filteredFrequent.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.rtd_massage_pickup_section_frequent),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Brand.muted,
                                modifier = Modifier.padding(top = if (filteredTrusted.isNotEmpty()) 4.dp else 0.dp),
                            )
                            filteredFrequent.forEach { PickerCandidateRow(it) }
                        }
                        if (filteredTrusted.isEmpty() && filteredFrequent.isEmpty()) {
                            Text(
                                text = stringResource(R.string.rtd_massage_pickup_no_matches),
                                fontSize = 11.5.sp,
                                color = Brand.muted,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                    }

                    val gpsShape = RoundedCornerShape(9.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(gpsShape)
                            .background(Brand.surface2)
                            .border(0.7.dp, Brand.cardBorder, gpsShape)
                            .clickable {
                                val coords = resolveCurrentGps()
                                if (coords == null) {
                                    snackbar(ctx.getString(R.string.rtd_massage_pickup_no_gps))
                                } else {
                                    pickerOpen = false
                                    addDialogName = ""
                                    addDialogCoords = coords
                                }
                            }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.rtd_massage_pickup_add_current),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Brand.accent,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pickerOpen = false }) {
                    Text(stringResource(R.string.rtd_massage_pickup_done))
                }
            },
        )
    }

    val pendingCoords = addDialogCoords
    if (pendingCoords != null) {
        AlertDialog(
            onDismissRequest = { addDialogCoords = null },
            title = { Text(stringResource(R.string.rtd_massage_pickup_dialog_title)) },
            text = {
                OutlinedTextField(
                    value = addDialogName,
                    onValueChange = { addDialogName = it.take(36) },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.rtd_massage_pickup_dialog_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cleanName = addDialogName.trim().ifBlank { "Custom Spot" }
                        val next = (selectedZones + MassagePickupZone(
                            name = cleanName,
                            lat = pendingCoords.first,
                            lon = pendingCoords.second,
                            radiusM = 200,
                            mode = MassagePickupZone.MODE_ONCE,
                        ).sanitized()).take(MassagePickupZone.MAX_ZONES)
                        onUpdateZones(next)
                        snackbar(ctx.getString(R.string.rtd_massage_pickup_added, cleanName))
                        addDialogCoords = null
                    },
                ) {
                    Text(stringResource(R.string.rtd_massage_pickup_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { addDialogCoords = null }) {
                    Text(stringResource(R.string.rtd_massage_pickup_cancel))
                }
            },
        )
    }
}

/**
 * Reusable inline collapsible header + animated drawer for secondary tuning controls (sliders,
 * presets, offsets) so cards stay clean at a glance while keeping live values visible.
 */
@Composable
internal fun CollapsibleTuningDrawer(
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    CollapsibleDrawerShell(
        title = title,
        summary = summary,
        expanded = expanded,
        onToggle = onToggle,
        modifier = modifier,
        content = content,
    )
}

@Composable
private fun ChoiceChipBox(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    val bg = if (selected) Brand.accent.copy(alpha = 0.18f) else Brand.surface2
    val border = if (selected) Brand.accent else Brand.cardBorder
    val fg = if (selected) Brand.accent else Brand.muted
    Box(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun syncPillInfo(bridge: CarBridgeConfig): Pair<String, androidx.compose.ui.graphics.Color> = when {
    bridge.syncingNow -> stringResource(R.string.car_bridge_sync_pill_syncing) to Brand.accent
    bridge.isOutdated -> stringResource(R.string.car_bridge_sync_pill_outdated) to Brand.crit
    bridge.hasSyncWarning -> stringResource(R.string.car_bridge_sync_pill_pending) to Brand.energy
    bridge.isSynced && bridge.lastSyncedAtMs > 0L -> stringResource(R.string.car_bridge_sync_pill_synced) to Brand.good
    else -> stringResource(R.string.car_bridge_sync_pill_idle) to Brand.muted
}

@Composable
internal fun syncDetailLine(bridge: CarBridgeConfig): String {
    val ctx = LocalContext.current
    val bridgeStore = remember(ctx) { CarBridgeStore.get(ctx) }
    return when {
        bridge.syncingNow -> stringResource(R.string.car_bridge_sync_triggered)
        bridge.isOutdated -> {
            val sinceMs = if (bridge.outdatedSinceMs > 0L) bridge.outdatedSinceMs else bridge.lastSyncAttemptAtMs
            val timeStr = if (sinceMs > 0L) SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(sinceMs)) else "—"
            val changedNames = bridgeStore.changedSectionIds(ctx).map { id ->
                when (id) {
                    CarBridgeStore.SEC_SUNSHADE -> ctx.getString(R.string.car_bridge_sec_sunshade)
                    CarBridgeStore.SEC_RTD -> ctx.getString(R.string.car_bridge_sec_rtd)
                    CarBridgeStore.SEC_DETER -> ctx.getString(R.string.car_bridge_sec_deter)
                    CarBridgeStore.SEC_VALET -> ctx.getString(R.string.car_bridge_sec_valet)
                    CarBridgeStore.SEC_AUTOSENTRY -> ctx.getString(R.string.car_bridge_sec_autosentry)
                    else -> UiTokenFormat.humanizeToken(id, id)
                }
            }
            val base = if (changedNames.isNotEmpty()) {
                stringResource(R.string.car_bridge_sync_status_outdated_sections, timeStr, changedNames.joinToString(", "))
            } else {
                stringResource(R.string.car_bridge_sync_status_outdated, timeStr)
            }
            if (bridge.syncRequested && bridge.lastSyncError.isNotBlank()) {
                "$base · ${bridge.lastSyncError}"
            } else {
                base
            }
        }
        bridge.hasSyncWarning -> {
            val reason = bridge.lastSyncError.ifBlank { stringResource(R.string.car_bridge_sync_waiting_car) }
            if (bridge.lastSyncedAtMs > 0L) {
                val lastStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(bridge.lastSyncedAtMs))
                stringResource(R.string.car_bridge_sync_status_retry_failed, lastStr, reason)
            } else {
                stringResource(R.string.car_bridge_sync_status_pending, reason)
            }
        }
        bridge.lastSyncedAtMs > 0L -> {
            val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(bridge.lastSyncedAtMs))
            stringResource(R.string.car_bridge_sync_status_synced, timeStr)
        }
        else -> stringResource(R.string.car_bridge_sync_status_never)
    }
}
