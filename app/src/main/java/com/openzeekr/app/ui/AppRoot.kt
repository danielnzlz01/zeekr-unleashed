package com.openzeekr.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.annotation.StringRes
import com.openzeekr.app.Deps
import com.openzeekr.app.R
import com.openzeekr.app.ble.DkBleManager
import com.openzeekr.app.ble.DkProvisioning
import com.openzeekr.app.ui.theme.Brand
import com.openzeekr.app.net.ReleaseInfo
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private enum class Tab(@StringRes val labelRes: Int, val icon: ImageVector) {
    VEHICLE(R.string.nav_tab_vehicle, Icons.Filled.DirectionsCar),
    LOCATION(R.string.nav_tab_location, Icons.Filled.LocationOn),
    SECURITY(R.string.nav_tab_security, Icons.Filled.Shield),
    SMART(R.string.nav_tab_smart, Icons.Filled.AutoAwesome),
    SYSTEM(R.string.nav_tab_system, Icons.Filled.Settings),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(deps: Deps) {
    val snackbarHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val accessibility = androidx.compose.ui.platform.LocalAccessibilityManager.current
    val snackbar: (String) -> Unit = { msg ->
        scope.launch {
            snackbarHost.currentSnackbarData?.dismiss()
            if (!Brand.isStudio) {
                snackbarHost.showSnackbar(msg)
            } else {
                val base = studioToastMillis(msg)
                val millis = accessibility?.calculateRecommendedTimeoutMillis(base, containsIcons = true, containsText = true) ?: base
                withTimeoutOrNull(millis) { snackbarHost.showSnackbar(msg, duration = SnackbarDuration.Indefinite) }
            }
        }
    }

    // Flow (mirrors the stock app): logged out -> Settings/login; logged in but no
    // key yet -> Key provisioning; once provisioned -> Controls, and the foreground
    // key service runs to keep BLE connected.
    val cfg by deps.config.config.collectAsState()
    val tabs = Tab.entries.toList()
    val prov by deps.provisioning.state.collectAsState()
    val loggedIn = cfg.accessToken.isNotBlank()
    val provisioned = remember(prov.step) { deps.dkIdentity.isProvisioned } ||
        prov.step == DkProvisioning.Step.DONE

    // First run: guided wizard (login → key). Skip straight to the app once done.
    if (!cfg.onboardingDone) {
        OnboardingScreen(deps, onDone = { deps.config.update { it.copy(onboardingDone = true) } })
        return
    }

    AppBootstrap(deps, serviceEnabled = loggedIn && provisioned)

    // Account taken over on another device (TSP 079021): the interceptor already cleared the
    // token (so we're now on the signed-out flow) - just explain why. Mirrors the stock app,
    // which also signs you out when the account goes active elsewhere.
    val loggedInElsewhere by com.openzeekr.app.net.SessionSignal.loggedInElsewhere.collectAsState()
    LaunchedEffect(loggedInElsewhere) {
        if (loggedInElsewhere) {
            snackbar(context.getString(R.string.nav_signed_out_elsewhere))
            com.openzeekr.app.net.SessionSignal.loggedInElsewhere.value = false
        }
    }
    // Token aged out (079012). The token is already cleared, so we're on the signed-out flow - explain why. (#22)
    val sessionExpired by com.openzeekr.app.net.SessionSignal.sessionExpired.collectAsState()
    LaunchedEffect(sessionExpired) {
        if (sessionExpired) {
            snackbar(context.getString(R.string.nav_session_expired))
            com.openzeekr.app.net.SessionSignal.sessionExpired.value = false
        }
    }

    // The moment a key is provisioned, push it to any paired watch so it's armed without the
    // user opening the watch app (the watch caches it; it also pulls on open as a fallback).
    val pushCtx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(prov.step) {
        if (prov.step == DkProvisioning.Step.DONE) com.openzeekr.app.wear.PhoneKeyPush.pushToWatches(pushCtx)
    }

    // New-version prompt. The Settings "update available" row is easy to miss, so surface a dialog when
    // a newer GitHub release than the installed build is found (deps.checkForUpdate runs at startup).
    // Persist the dismissed version so we prompt ONCE per new release, not on every launch - and prompt
    // again when an even newer one appears.
    val update by deps.updateAvailable.collectAsState()
    var updateDismissed by remember {
        mutableStateOf(runCatching {
            pushCtx.getSharedPreferences("oz_update", android.content.Context.MODE_PRIVATE)
                .getString("dismissed_version", "") ?: ""
        }.getOrDefault(""))
    }
    val dismissUpdate: (String) -> Unit = { v ->
        updateDismissed = v
        runCatching {
            pushCtx.getSharedPreferences("oz_update", android.content.Context.MODE_PRIVATE)
                .edit().putString("dismissed_version", v).apply()
        }
    }
    update?.let { rel ->
        if (rel.version != updateDismissed) {
            UpdateAvailableDialog(
                installed = deps.appVersion,
                rel = rel,
                onDownload = {
                    com.openzeekr.app.updater.InAppUpdater.startDownload(pushCtx, rel)
                    dismissUpdate(rel.version)
                },
                onDismiss = { dismissUpdate(rel.version) },
            )
        }
    }
    com.openzeekr.app.updater.InAppUpdateHost()

    val bleState by deps.ble.state.collectAsState()
    val bleReady = bleState == DkBleManager.State.SESSION_READY || bleState == DkBleManager.State.CONNECTED
    val defaultCarName = stringResource(R.string.nav_default_car_name)
    val carName = cfg.carNickname.ifBlank { defaultCarName }
    var renaming by remember { mutableStateOf(false) }
    var draftName by remember { mutableStateOf("") }
    var showCarMenu by remember { mutableStateOf(false) }   // car switcher + rename menu

    // Message center (charging done, abnormal parking, alarms, OTA, …) - a bell in the
    // top bar with an unread badge; opening it takes over the screen.
    var showInbox by remember { mutableStateOf(false) }
    var unread by remember { mutableIntStateOf(0) }
    val refreshUnread: () -> Unit = {
        if (loggedIn) deps.appScope.launch {
            when (val r = deps.inbox.unreadCount()) {
                is com.openzeekr.app.remote.CallResult.Ok -> unread = r.value
                is com.openzeekr.app.remote.CallResult.Err -> {}
            }
            deps.refreshInvites()   // cheap piggyback: catch an invite that arrived after login
        }
    }
    LaunchedEffect(loggedIn) { refreshUnread() }

    val invites by deps.pendingInvites.collectAsState()
    var inviteBusy by remember { mutableStateOf(false) }
    LaunchedEffect(loggedIn) { deps.refreshInvites() }

    if (showInbox) {
        InboxScreen(deps, onBack = { showInbox = false; refreshUnread() }, snackbar = snackbar)
        return
    }

    // Track selected tab + sub-section via rememberSaveable so folding/unfolding preserves exact place.
    val pendingSentryLink by com.openzeekr.app.sentryntfy.SentryDeepLink.pending.collectAsState()
    val pendingEstimateLink by com.openzeekr.app.energy.TripEstimateDeepLink.pending.collectAsState()
    var selectedTabName by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var smartSubName by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(SmartSubTab.AUTOMATIONS.name) }
    var systemCatName by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(SystemCategory.KEY.name) }
    var systemCoverDetail by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var lastAuthTabKey by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }

    val selectedTab = Tab.entries.firstOrNull { it.name == selectedTabName } ?: when {
        !loggedIn -> Tab.SYSTEM
        else -> Tab.VEHICLE
    }
    val selectedSmartSub = SmartSubTab.entries.firstOrNull { it.name == smartSubName } ?: SmartSubTab.AUTOMATIONS
    val selectedSystemCat = SystemCategory.entries.firstOrNull { it.name == systemCatName } ?: SystemCategory.KEY

    fun selectTab(t: Tab) {
        if (t == Tab.SYSTEM && selectedTab == Tab.SYSTEM) {
            systemCoverDetail = false
        }
        selectedTabName = t.name
    }
    fun openSmart(sub: SmartSubTab) {
        smartSubName = sub.name
        selectedTabName = Tab.SMART.name
    }
    fun openSystem(cat: SystemCategory, openDetailOnCover: Boolean = true) {
        systemCatName = cat.name
        systemCoverDetail = openDetailOnCover
        selectedTabName = Tab.SYSTEM.name
    }

    LaunchedEffect(loggedIn) {
        val authKey = "$loggedIn"
        if (pendingSentryLink != null) {
            selectTab(Tab.SECURITY)
            lastAuthTabKey = authKey
            return@LaunchedEffect
        }
        if (pendingEstimateLink != null) {
            openSmart(SmartSubTab.TRACKERS)
            lastAuthTabKey = authKey
            return@LaunchedEffect
        }
        if (selectedTabName.isEmpty() || lastAuthTabKey != authKey) {
            if (!loggedIn) {
                openSystem(SystemCategory.ACCOUNT, openDetailOnCover = true)
            } else {
                selectTab(Tab.VEHICLE)
            }
            lastAuthTabKey = authKey
        }
    }
    LaunchedEffect(pendingSentryLink) {
        val req = pendingSentryLink ?: return@LaunchedEffect
        if (req.openSecurityTab) {
            showInbox = false
            selectTab(Tab.SECURITY)
            com.openzeekr.app.sentryntfy.SentryDeepLink.markSecurityTabOpened(req.token)
        }
    }
    LaunchedEffect(pendingEstimateLink) {
        val req = pendingEstimateLink ?: return@LaunchedEffect
        if (req.openTrackersTab) {
            showInbox = false
            openSmart(SmartSubTab.TRACKERS)
            com.openzeekr.app.energy.TripEstimateDeepLink.markTrackersOpened(req.token)
        }
    }

    val foldable = com.openzeekr.app.foldable.rememberFoldableLayoutState()
    val foldableStore = remember(context) { com.openzeekr.app.foldable.FoldableUiStore.get(context) }
    val foldableCfg by foldableStore.state.collectAsState()
    val bridgeCfg by remember(context) { com.openzeekr.app.carbridge.CarBridgeStore.get(context).state }.collectAsState()
    val carBtConnected by remember(context) { com.openzeekr.app.btautosentry.BtAutoSentryStore.get(context).carBtConnected }.collectAsState()
    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.openzeekr.app.btautosentry.BtAutoSentryStore.get(context).refreshCarBtConnected(context)
        }
    }
    // Throttled zero-data BT-only auto-refresh when navigating tabs inside the car (20 s per surface).
    val btTabLastRefreshMs = remember { mutableMapOf<String, Long>() }
    LaunchedEffect(selectedTab, selectedSmartSub, carBtConnected) {
        if (!carBtConnected) return@LaunchedEffect
        val key = when {
            selectedTab == Tab.VEHICLE -> "vehicle"
            selectedTab == Tab.SMART && selectedSmartSub == SmartSubTab.TRACKERS -> "trackers"
            selectedTab == Tab.SMART && selectedSmartSub == SmartSubTab.AUTOMATIONS -> "automations"
            else -> return@LaunchedEffect
        }
        val nowMs = System.currentTimeMillis()
        val prevMs = btTabLastRefreshMs[key] ?: 0L
        if (nowMs - prevMs < 20_000L) return@LaunchedEffect
        btTabLastRefreshMs[key] = nowMs
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            when (key) {
                "vehicle" -> runCatching {
                    com.openzeekr.app.carlogs.CarLogsSyncWorker.refreshBtTelemetryIfConnected(context)
                }
                "trackers" -> runCatching {
                    com.openzeekr.app.carlogs.CarLogsSyncWorker.syncNow(context, allowNtfyFallback = false)
                }
                "automations" -> runCatching {
                    if (com.openzeekr.app.carbridge.CarBridgeStore.get(context).current().syncRequested) {
                        com.openzeekr.app.carbridge.CarBridgeSyncWorker.flushIfPendingOnCarAwake(context)
                    }
                }
            }
        }
    }
    val attentionTabs = buildSet {
        if (update != null) add(Tab.SYSTEM)
        if (bridgeCfg.pendingSync) add(Tab.SMART)
    }

    Scaffold(
        topBar = {
            val connText = when {
                carBtConnected -> stringResource(R.string.nav_conn_car_bt)
                bleReady && loggedIn -> stringResource(R.string.nav_conn_ble_cloud)
                bleReady -> stringResource(R.string.nav_conn_ble)
                loggedIn -> stringResource(R.string.nav_conn_cloud)
                else -> stringResource(R.string.nav_conn_offline)
            }
            val connColor = when {
                carBtConnected || bleReady -> Brand.good
                loggedIn -> Brand.accent
                else -> Brand.faint
            }
            val studio = Brand.isStudio
            val barColor = if (studio) Brand.bg else MaterialTheme.colorScheme.surface
            Row(
                Modifier.fillMaxWidth().background(barColor)
                    .statusBarsPadding().padding(start = if (studio) 18.dp else 16.dp, end = 12.dp, top = if (studio) 8.dp else 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!studio) {
                    BrandBadge(size = 34)
                    Spacer(Modifier.width(10.dp))
                }
                val multiCar = cfg.vehicles.size > 1
                Box(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showCarMenu = true }
                            .padding(vertical = 2.dp, horizontal = 2.dp),
                    ) {
                        Text(
                            carName,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (studio) 20.sp else 18.sp,
                            fontFamily = Brand.display,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Icon(
                            Icons.Filled.ArrowDropDown,
                            stringResource(R.string.nav_switch_car_cd),
                            tint = Brand.muted,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    DropdownMenu(expanded = showCarMenu, onDismissRequest = { showCarMenu = false }) {
                        if (multiCar) {
                            cfg.vehicles.forEach { v ->
                                val active = v.vin == cfg.vin
                                val label = v.name.ifBlank { stringResource(R.string.nav_vin_masked, v.vin.takeLast(4)) }
                                val prefix = if (active) stringResource(R.string.nav_active_prefix) else stringResource(R.string.nav_inactive_prefix)
                                DropdownMenuItem(
                                    text = { Text(prefix + label, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal) },
                                    onClick = {
                                        showCarMenu = false
                                        if (!active) {
                                            deps.config.setActiveVehicle(v.vin)
                                            deps.vehicleState.refreshAfterCommand()
                                            deps.capabilities.reload()
                                            snackbar(context.getString(R.string.nav_switched_to, label))
                                        }
                                    },
                                )
                            }
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.nav_rename_car_menu)) },
                            leadingIcon = { Icon(Icons.Filled.Edit, null, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                showCarMenu = false
                                draftName = carName
                                renaming = true
                            },
                        )
                    }
                }
                Box {
                    Icon(
                        Icons.Filled.NotificationsNone, stringResource(R.string.nav_messages_cd), tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(36.dp).clip(CircleShape).clickable { showInbox = true }.padding(6.dp),
                    )
                    if (unread > 0) {
                        Box(
                            Modifier.align(Alignment.TopEnd)
                                .offset(x = 2.dp, y = (-1).dp)
                                .defaultMinSize(minWidth = 17.dp, minHeight = 17.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(Brand.crit)
                                .border(1.5.dp, barColor, RoundedCornerShape(9.dp))
                                .padding(horizontal = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (unread > 99) stringResource(R.string.nav_unread_cap) else "$unread",
                                color = if (studio) Brand.onCrit else Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(6.dp))
                Row(
                    Modifier.clip(CircleShape).background(if (studio) Brand.surface else MaterialTheme.colorScheme.surfaceVariant)
                        .border(1.dp, if (studio) Brand.cardBorder else MaterialTheme.colorScheme.outline, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(connColor))
                    Text(connText, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }
            }
        },
        bottomBar = {
            if (!foldable.useExpandedChrome) {
                // The tab count grew past what fits on a phone (8 tabs), so the bar is now
                // HORIZONTALLY SCROLLABLE with fixed-width items and explicit left/right chevrons that
                // appear only when there is more off-screen in that direction (canScrollBackward /
                // canScrollForward). Tapping a chevron smoothly scrolls the row that way. On a wide
                // screen where every tab fits, the row is centered and the chevrons hide. Labels stay
                // under every icon now that it scrolls; selected = Brand.accent, unselected = Brand.muted.
                val navScroll = rememberScrollState()
                val navScope = rememberCoroutineScope()
                val density = LocalDensity.current
                val tabWidth = 78.dp
                if (Brand.isStudio) {
                    StudioTabBar(tabs, selectedTab, attention = attentionTabs) { selectTab(it) }
                } else Column {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.line))
                    BoxWithConstraints(
                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding(),
                    ) {
                        val fits = tabWidth * tabs.size.coerceAtLeast(1) <= maxWidth
                        val rowBase = if (fits) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().horizontalScroll(navScroll)
                        Row(
                            rowBase.padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = if (fits) Arrangement.Center else Arrangement.Start,
                        ) {
                            tabs.forEach { t ->
                                val selected = selectedTab == t
                                val tint = if (selected) Brand.accent else Brand.muted
                                Column(
                                    Modifier.width(tabWidth).clip(RoundedCornerShape(14.dp))
                                        .clickable { selectTab(t) }.padding(vertical = 6.dp, horizontal = 2.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Icon(t.icon, stringResource(t.labelRes), tint = tint, modifier = Modifier.size(24.dp))
                                    Text(
                                        stringResource(t.labelRes), color = tint, fontSize = 10.sp,
                                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                }
                            }
                        }

                        // Left / right scroll affordances: only drawn when the row can actually scroll
                        // that way. Each sits over a short surface->transparent fade so it reads as "more".
                        val surface = MaterialTheme.colorScheme.surface
                        val step = with(density) { (tabWidth * 2).toPx() }
                        // matchParentSize() overlays each affordance at the tab row's height WITHOUT
                        // forcing the bar to grow. A direct fillMaxHeight() child here fills the bottomBar's
                        // LOOSE height constraint (the whole screen), which stretched the nav to full height
                        // (tabs pinned top, chevron floating mid-screen, content squeezed to nothing). Only
                        // the chevron box inside is clickable, so taps on the tabs still register.
                        if (navScroll.canScrollBackward) {
                            Row(Modifier.matchParentSize(), horizontalArrangement = Arrangement.Start,
                                verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier.fillMaxHeight()
                                        .background(Brush.horizontalGradient(listOf(surface, Color.Transparent)))
                                        .clickable { navScope.launch { navScroll.animateScrollBy(-step) } }
                                        .padding(horizontal = 2.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Filled.ChevronLeft, stringResource(R.string.nav_scroll_left_cd),
                                        tint = Brand.accent, modifier = Modifier.size(26.dp))
                                }
                            }
                        }
                        if (navScroll.canScrollForward) {
                            Row(Modifier.matchParentSize(), horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier.fillMaxHeight()
                                        .background(Brush.horizontalGradient(listOf(Color.Transparent, surface)))
                                        .clickable { navScope.launch { navScroll.animateScrollBy(step) } }
                                        .padding(horizontal = 2.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Filled.ChevronRight, stringResource(R.string.nav_scroll_right_cd),
                                        tint = Brand.accent, modifier = Modifier.size(26.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        snackbarHost = {
            SnackbarHost(snackbarHost) { data ->
                if (Brand.isStudio) StudioToast(data.visuals.message)
                else Snackbar(
                    snackbarData = data,
                    shape = RoundedCornerShape(14.dp),
                    containerColor = Brand.surface2,
                    contentColor = Brand.text,
                    actionColor = Brand.accent,
                    dismissActionContentColor = Brand.muted,
                )
            }
        },
    ) { pad ->
        androidx.activity.compose.BackHandler(enabled = selectedTab == Tab.SYSTEM && systemCoverDetail) {
            systemCoverDetail = false
        }

        val themeShort = when (cfg.theme) {
            com.openzeekr.app.ui.theme.ThemeKeys.LIGHT -> stringResource(R.string.settings_theme_light)
            com.openzeekr.app.ui.theme.ThemeKeys.DARK -> stringResource(R.string.settings_theme_dark)
            com.openzeekr.app.ui.theme.ThemeKeys.CLASSIC -> stringResource(R.string.settings_theme_classic)
            else -> stringResource(R.string.settings_theme_auto)
        }
        val appearanceSummary = buildString {
            append(themeShort)
            append(" · ")
            append(cfg.distanceUnit)
            append(" · ")
            append(cfg.pressureUnit)
            append(" · ")
            append(if (cfg.tempUnit.equals("f", ignoreCase = true)) "°F" else "°C")
        }
        val systemCategories = buildList {
            add(
                SystemCategoryMeta(
                    category = SystemCategory.KEY,
                    subtitle = when {
                        bleReady -> stringResource(R.string.system_cat_key_ble_connected)
                        provisioned -> stringResource(R.string.system_cat_key_ble_ready)
                        else -> stringResource(R.string.system_cat_key_sub)
                    },
                ),
            )
            add(SystemCategoryMeta(SystemCategory.AR_HUD, stringResource(R.string.system_cat_ar_hud_sub)))
            add(SystemCategoryMeta(SystemCategory.ANDROID_AUTO, stringResource(R.string.system_cat_aa_sub)))
            if (cfg.isOwner) {
                add(SystemCategoryMeta(SystemCategory.UPDATES, stringResource(R.string.system_cat_updates_sub)))
            }
            add(
                SystemCategoryMeta(
                    category = SystemCategory.ACCOUNT,
                    subtitle = if (loggedIn) cfg.email.ifBlank { stringResource(R.string.settings_signed_in_fallback) }
                    else stringResource(R.string.settings_not_signed_in),
                ),
            )
            add(SystemCategoryMeta(SystemCategory.APPEARANCE, appearanceSummary))
            add(SystemCategoryMeta(SystemCategory.INTEGRATIONS, stringResource(R.string.system_cat_integrations_sub)))
            add(
                SystemCategoryMeta(
                    category = SystemCategory.DIAGNOSTICS,
                    subtitle = deps.appVersion.ifBlank { stringResource(R.string.settings_about) },
                    badgeDot = update != null,
                ),
            )
        }

        val renderSystemDetail: @Composable (SystemCategory, Modifier) -> Unit = { cat, detailMod ->
            when (cat) {
                SystemCategory.KEY -> Box(detailMod) {
                    SetupScreen(
                        provisioning = deps.provisioning,
                        ble = deps.ble,
                        lock = deps.lock,
                        config = deps.config,
                        calib = deps.calibTest,
                        sentryAutoArm = deps.sentryAutoArm,
                        isProvisioned = { deps.dkIdentity.isProvisioned },
                        dkId = remember(provisioned) { runCatching { deps.dkIdentity.credential()?.dkId }.getOrNull() },
                        onRemoveKey = {
                            scope.launch {
                                deps.provisioning.removeKey()
                                com.openzeekr.app.wear.PhoneKeyPush.purgeWatches(pushCtx)
                            }
                        },
                        snackbar = snackbar,
                    )
                }
                SystemCategory.AR_HUD -> com.openzeekr.app.hud.WindshieldHudTabScreen(detailMod, showPageHeader = false)
                SystemCategory.ANDROID_AUTO -> AndroidAutoScreen(deps, detailMod)
                SystemCategory.UPDATES -> OtaScreen(deps, detailMod)
                SystemCategory.ACCOUNT -> SettingsScreen(deps, detailMod, section = SettingsSection.ACCOUNT)
                SystemCategory.APPEARANCE -> SettingsScreen(deps, detailMod, section = SettingsSection.APPEARANCE)
                SystemCategory.INTEGRATIONS -> SettingsScreen(deps, detailMod, section = SettingsSection.INTEGRATIONS)
                SystemCategory.DIAGNOSTICS -> SettingsScreen(deps, detailMod, section = SettingsSection.DIAGNOSTICS)
            }
        }

        val renderTab: @Composable (Tab, Modifier) -> Unit = { tab, tabMod ->
            when (tab) {
                Tab.VEHICLE -> VehicleScreen(
                    deps = deps,
                    snackbar = snackbar,
                    modifier = tabMod,
                    onOpenTelemetry = {
                        foldableStore.setCompanionPane(com.openzeekr.app.foldable.CompanionPane.TELEMETRY)
                    },
                )
                Tab.LOCATION -> ParkingScreen(
                    deps = deps,
                    modifier = tabMod,
                    snackbar = snackbar,
                    onOpenRangeEstimator = { openSmart(SmartSubTab.TRACKERS) },
                )
                Tab.SECURITY -> SecurityScreen(deps, snackbar, tabMod)
                Tab.SMART -> SmartHubScreen(
                    deps = deps,
                    selected = selectedSmartSub,
                    onSelect = { smartSubName = it.name },
                    automationsAttention = bridgeCfg.pendingSync,
                    snackbar = snackbar,
                    modifier = tabMod,
                )
                Tab.SYSTEM -> SystemHubLayout(
                    items = systemCategories,
                    selected = selectedSystemCat,
                    coverShowingDetail = systemCoverDetail,
                    onSelect = { cat ->
                        systemCatName = cat.name
                        systemCoverDetail = true
                    },
                    onCoverBack = { systemCoverDetail = false },
                    detailContent = renderSystemDetail,
                    modifier = tabMod,
                )
            }
        }
        if (!foldable.useExpandedChrome) {
            renderTab(selectedTab, Modifier.padding(pad))
        } else {
            Row(Modifier.padding(pad).fillMaxSize()) {
                com.openzeekr.app.foldable.FoldableNavRail(
                    items = tabs.map { t ->
                        com.openzeekr.app.foldable.FoldableNavItem(
                            id = t,
                            label = stringResource(t.labelRes),
                            icon = t.icon,
                            attention = t in attentionTabs,
                            sectionBreakBefore = t == Tab.SYSTEM,
                        )
                    },
                    selected = selectedTab,
                    onSelect = { selectTab(it) },
                )
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    if (selectedTab == Tab.VEHICLE && foldable.useDualPaneVehicle) {
                        com.openzeekr.app.foldable.FoldableDualPaneVehicle(
                            companionPane = foldableCfg.companionPane,
                            onSelectCompanion = { foldableStore.setCompanionPane(it) },
                            onExpandCompanion = { pane ->
                                when (pane) {
                                    com.openzeekr.app.foldable.CompanionPane.TELEMETRY ->
                                        foldableStore.setCompanionPane(com.openzeekr.app.foldable.CompanionPane.TELEMETRY)
                                    com.openzeekr.app.foldable.CompanionPane.SECURITY -> selectTab(Tab.SECURITY)
                                    com.openzeekr.app.foldable.CompanionPane.PARKING -> selectTab(Tab.LOCATION)
                                    com.openzeekr.app.foldable.CompanionPane.AUTOMATIONS -> openSmart(SmartSubTab.AUTOMATIONS)
                                }
                            },
                            vehicleContent = { vMod ->
                                VehicleScreen(
                                    deps = deps,
                                    snackbar = snackbar,
                                    modifier = vMod,
                                    onOpenTelemetry = {
                                        foldableStore.setCompanionPane(com.openzeekr.app.foldable.CompanionPane.TELEMETRY)
                                    },
                                )
                            },
                            companionContent = { pane, cMod ->
                                when (pane) {
                                    com.openzeekr.app.foldable.CompanionPane.TELEMETRY ->
                                        com.openzeekr.app.carbridge.TelemetryScreen(snackbar = snackbar, modifier = cMod, showPageHeader = false)
                                    com.openzeekr.app.foldable.CompanionPane.SECURITY ->
                                        SecurityScreen(deps, snackbar, cMod)
                                    com.openzeekr.app.foldable.CompanionPane.PARKING ->
                                        ParkingScreen(
                                            deps = deps,
                                            modifier = cMod,
                                            snackbar = snackbar,
                                            onOpenRangeEstimator = { openSmart(SmartSubTab.TRACKERS) },
                                        )
                                    com.openzeekr.app.foldable.CompanionPane.AUTOMATIONS ->
                                        AutomationsScreen(deps, snackbar, cMod, showPageHeader = false)
                                }
                            },
                        )
                    } else {
                        renderTab(selectedTab, Modifier.fillMaxSize())
                    }
                }
            }
        }
    }

    if (renaming) {
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(stringResource(R.string.nav_name_car_title)) },
            text = {
                OutlinedTextField(
                    value = draftName, onValueChange = { draftName = it },
                    singleLine = true, label = { Text(stringResource(R.string.nav_car_name_label)) },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val n = draftName.trim()
                    // Rename the active car; also update its entry in the multi-car list so the name sticks per-car.
                    deps.config.update { c ->
                        c.copy(
                            carNickname = n,
                            vehicles = c.vehicles.map { if (it.vin == c.vin) it.copy(name = n) else it },
                        )
                    }
                    if (n.isNotBlank()) deps.appScope.launch { runCatching { deps.control.renameVehicle(n) } }
                    renaming = false
                }) { Text(stringResource(R.string.nav_save)) }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.nav_cancel)) } },
        )
    }

    // Pending car-share invitation - accept/decline the first one; the rest surface in turn.
    invites.firstOrNull()?.let { invite ->
        val respond: (Boolean) -> Unit = { accept ->
            inviteBusy = true
            deps.appScope.launch {
                when (val r = deps.share.respond(invite, accept)) {
                    is com.openzeekr.app.remote.CallResult.Ok -> {
                        snackbar(if (accept) context.getString(R.string.nav_car_added) else context.getString(R.string.nav_invite_declined))
                        deps.pendingInvites.value = deps.pendingInvites.value.drop(1)
                        if (accept) { deps.vehicleState.refresh(); deps.capabilities.reload() }
                        deps.refreshInvites()
                    }
                    is com.openzeekr.app.remote.CallResult.Err -> snackbar(context.getString(R.string.nav_couldnt_respond, r.message))
                }
                inviteBusy = false
            }
        }
        AlertDialog(
            onDismissRequest = { if (!inviteBusy) deps.pendingInvites.value = deps.pendingInvites.value.drop(1) },   // dismiss = decide later
            title = { Text(stringResource(R.string.nav_car_shared_title)) },
            text = {
                Column {
                    val modelName = invite.model ?: stringResource(R.string.nav_a_zeekr)
                    val vinSuffix = invite.vin?.let { stringResource(R.string.nav_vin_dots, it.takeLast(4)) } ?: ""
                    Text(
                        modelName + vinSuffix,
                        fontWeight = FontWeight.SemiBold,
                    )
                    invite.ownerName?.let { Text(stringResource(R.string.nav_shared_by, it), fontSize = 13.sp, color = Brand.muted) }
                    invite.functionNames?.takeIf { it.isNotBlank() }
                        ?.let { Text(stringResource(R.string.nav_access, it), fontSize = 13.sp, color = Brand.muted) }
                    invite.endTime?.let {
                        Text(stringResource(R.string.nav_until, formatShareDate(it)), fontSize = 13.sp, color = Brand.muted)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.nav_accept_explainer),
                        fontSize = 12.sp, color = Brand.muted,
                    )
                }
            },
            confirmButton = { TextButton(enabled = !inviteBusy, onClick = { respond(true) }) { Text(stringResource(R.string.nav_accept)) } },
            dismissButton = { TextButton(enabled = !inviteBusy, onClick = { respond(false) }) { Text(stringResource(R.string.nav_decline)) } },
        )
    }
}

/** Share end/expiry epoch (ms, or seconds) -> short local date. Tolerates seconds-precision values. */
private fun formatShareDate(epoch: Long): String {
    val ms = if (epoch < 100_000_000_000L) epoch * 1000 else epoch   // treat 10-digit values as seconds
    return java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(ms))
}

/** Prompt shown once per new release when a newer GitHub build than [installed] is available. */
/**
 * The Studio bottom bar. With more than four tabs it is a strip that slides under the finger (and flings):
 * four and a half tabs fit across, so the half tab at the edge shows there is more. A fade with a small arrow
 * marks each side that has tabs off screen (tapping it slides that way), and a short track under the tabs
 * shows where in the strip you are. The chosen tab is always brought into view. A dot marks a tab that wants
 * attention; when that tab is off screen the dot moves to the arrow that leads to it.
 */
@Composable
private fun StudioTabBar(tabs: List<Tab>, selected: Tab, attention: Set<Tab>, onSelect: (Tab) -> Unit) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column(Modifier.fillMaxWidth().background(Brand.surface)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.line))
        BoxWithConstraints(Modifier.fillMaxWidth().navigationBarsPadding()) {
            val fits = tabs.size <= 5
            val tabWidth = if (fits) maxWidth / tabs.size.coerceAtLeast(1) else maxWidth / 4.5f
            val tabPx = with(density) { tabWidth.toPx() }
            val viewPx = with(density) { maxWidth.toPx() }
            // Bring the chosen tab to the middle of the strip (as far as the ends allow).
            LaunchedEffect(selected, tabPx, scroll.maxValue) {
                val i = tabs.indexOf(selected)
                if (i >= 0 && !fits) scroll.animateScrollTo((i * tabPx - (viewPx - tabPx) / 2f).roundToInt().coerceIn(0, scroll.maxValue))
            }
            Column {
                Row(
                    (if (fits) Modifier.fillMaxWidth() else Modifier.horizontalScroll(scroll)).padding(top = 6.dp, bottom = if (fits) 6.dp else 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEach { t ->
                        val on = selected == t
                        val iconTint = if (on) Brand.accent else Brand.muted
                        val labelTint = if (on) Brand.text else Brand.muted
                        Column(
                            Modifier.width(tabWidth).clip(RoundedCornerShape(16.dp))
                                .selectable(selected = on, role = Role.Tab) { onSelect(t) }.padding(vertical = 4.dp, horizontal = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Box(
                                Modifier.size(width = 52.dp, height = 30.dp).clip(RoundedCornerShape(15.dp))
                                    .background(if (on) Brand.tint(Brand.accent) else Color.Transparent),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(t.icon, null, tint = iconTint, modifier = Modifier.size(22.dp))
                                if (t in attention) Box(Modifier.align(Alignment.TopEnd).padding(top = 3.dp, end = 10.dp).size(7.dp).clip(CircleShape).background(Brand.accent))
                            }
                            Text(stringResource(t.labelRes), color = labelTint, fontSize = 11.sp, maxLines = 1, softWrap = false,
                                overflow = TextOverflow.Ellipsis, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium)
                        }
                    }
                }
                if (!fits) {
                    // Where the visible part sits in the whole strip.
                    val trackColor = Brand.surface3
                    val thumbColor = Brand.muted
                    Canvas(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp).size(width = 36.dp, height = 4.dp)) {
                        val r = CornerRadius(size.height / 2f)
                        drawRoundRect(trackColor, cornerRadius = r)
                        val total = viewPx + scroll.maxValue
                        val w = (size.width * viewPx / total).coerceAtLeast(size.height * 2)
                        val f = if (scroll.maxValue > 0) scroll.value.toFloat() / scroll.maxValue else 0f
                        val x = (size.width - w) * (if (rtl) 1f - f else f)
                        drawRoundRect(thumbColor, topLeft = Offset(x, 0f), size = Size(w, size.height), cornerRadius = r)
                    }
                }
            }
            if (!fits) {
                val step = tabPx * 3f
                // A tab that wants attention but sits off screen is flagged on the arrow that leads to it.
                fun hidden(before: Boolean) = attention.any { t ->
                    val i = tabs.indexOf(t)
                    if (i < 0) false else if (before) (i + 0.5f) * tabPx < scroll.value else (i + 0.5f) * tabPx > scroll.value + viewPx
                }
                if (scroll.canScrollBackward) StudioTabEdge(back = true, rtl = rtl, dot = hidden(before = true), Modifier.align(Alignment.CenterStart)) {
                    scope.launch { scroll.animateScrollBy(-step) }
                }
                if (scroll.canScrollForward) StudioTabEdge(back = false, rtl = rtl, dot = hidden(before = false), Modifier.align(Alignment.CenterEnd)) {
                    scope.launch { scroll.animateScrollBy(step) }
                }
            }
        }
    }
}

/** The fade and arrow over one end of the tab strip. */
@Composable
private fun BoxScope.StudioTabEdge(back: Boolean, rtl: Boolean, dot: Boolean, modifier: Modifier, onClick: () -> Unit) {
    // The solid end of the fade is at the screen edge: the left edge for "back" in a left-to-right layout.
    val solidLeft = back != rtl
    val colors = if (solidLeft) listOf(Brand.surface, Brand.surface.copy(alpha = 0f)) else listOf(Brand.surface.copy(alpha = 0f), Brand.surface)
    Box(
        modifier.matchParentSize().wrapContentWidth(if (back) Alignment.Start else Alignment.End).width(34.dp)
            .background(Brush.horizontalGradient(colors))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = if (back) Alignment.CenterStart else Alignment.CenterEnd,
    ) {
        Icon(
            if (back) Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            stringResource(if (back) R.string.nav_scroll_left_cd else R.string.nav_scroll_right_cd),
            tint = Brand.text, modifier = Modifier.size(20.dp),
        )
        if (dot) Box(Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 3.dp).size(8.dp).clip(CircleShape).background(Brand.accent))
    }
}

@Composable
private fun UpdateAvailableDialog(installed: String, rel: ReleaseInfo, onDownload: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.nav_update_available_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.nav_update_available_body, rel.version, installed))
                if (rel.notes.isNotBlank()) Text(
                    rel.notes.trim().lines().filter { it.isNotBlank() }.take(8).joinToString("\n"),
                    fontSize = 12.sp, color = Brand.muted,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDownload) { Text(stringResource(R.string.nav_download)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.nav_later)) } },
    )
}
