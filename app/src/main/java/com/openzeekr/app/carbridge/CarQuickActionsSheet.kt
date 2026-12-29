package com.openzeekr.app.carbridge

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.AirlineSeatReclineExtra
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.EvStation
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Theaters
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openzeekr.app.R
import com.openzeekr.app.ui.StudioCard
import com.openzeekr.app.ui.StudioCardTitle
import com.openzeekr.app.ui.StudioIconDot
import com.openzeekr.app.ui.StudioNote
import com.openzeekr.app.ui.StudioSheet
import com.openzeekr.app.ui.theme.Brand
import kotlinx.coroutines.launch

private data class QuickActionItem(
    val wireKey: String,
    val labelRes: Int,
    val tint: Color,
    val icon: ImageVector,
)

/**
 * Local-first Quick Car Actions bottom sheet backed by `zeekr-shortcut-car`'s ECARX APIs
 * (Classic BT RFCOMM first, automatic `ntfy` fallback). Cleanly grouped into Modes, Exterior,
 * and Climate & Seats so both Studio and Classic users stay 1 tap away from car-native toggles.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CarQuickActionsSheet(
    onDismiss: () -> Unit,
    onResult: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var runningKey by remember { mutableStateOf<String?>(null) }
    var lastMessage by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    val modes = listOf(
        QuickActionItem("camp_toggle", R.string.car_qa_camp, Brand.accent, Icons.Filled.NightsStay),
        QuickActionItem("park_comfort_toggle", R.string.car_qa_park_comfort, Brand.accent, Icons.Filled.LocalParking),
        QuickActionItem("theater_toggle", R.string.car_qa_theater, Brand.accent, Icons.Filled.Theaters),
        QuickActionItem("smart_comfort", R.string.car_qa_smart_comfort, Brand.good, Icons.Filled.AutoAwesome),
    )
    val exterior = listOf(
        QuickActionItem("mirror_fold", R.string.car_qa_mirror_fold, Brand.accent, Icons.Filled.Flip),
        QuickActionItem("charge_port", R.string.car_qa_charge_port, Brand.energy, Icons.Filled.EvStation),
        QuickActionItem("close_doors", R.string.car_qa_close_doors, Brand.good, Icons.Filled.Lock),
    )
    val climateSeats = listOf(
        QuickActionItem("defrost_front", R.string.car_qa_defrost_front, Brand.energy, Icons.Filled.AcUnit),
        QuickActionItem("defrost_rear", R.string.car_qa_defrost_rear, Brand.energy, Icons.Filled.Whatshot),
        QuickActionItem("recirc_toggle", R.string.car_qa_recirc_toggle, Brand.good, Icons.Filled.Sync),
        QuickActionItem("massage_driver", R.string.car_qa_massage_driver, Brand.accent, Icons.Filled.AirlineSeatReclineExtra),
        QuickActionItem("massage_passenger", R.string.car_qa_massage_passenger, Brand.accent, Icons.Filled.AirlineSeatReclineExtra),
    )

    fun trigger(item: QuickActionItem) {
        if (runningKey != null) return
        val label = ctx.getString(item.labelRes)
        runningKey = item.wireKey
        scope.launch {
            val out = CarRemoteActions.sendCarAction(ctx, item.wireKey, label)
            runningKey = null
            lastMessage = out.ok to out.summary
            onResult(out.summary)
        }
    }

    if (Brand.isStudio) {
        StudioSheet(
            onDismiss = onDismiss,
            title = stringResource(R.string.car_quick_actions_title),
            subtitle = stringResource(R.string.car_quick_actions_sub),
            wide = true,
        ) {
            StudioQuickActionsBody(
                modes = modes,
                exterior = exterior,
                climateSeats = climateSeats,
                runningKey = runningKey,
                lastMessage = lastMessage,
                onTap = ::trigger,
            )
        }
    } else {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            sheetMaxWidth = 540.dp,
            containerColor = Brand.surface,
            contentColor = Brand.text,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = stringResource(R.string.car_quick_actions_title),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Brand.text,
                    )
                    Text(
                        text = stringResource(R.string.car_quick_actions_sub),
                        fontSize = 12.sp,
                        color = Brand.muted,
                    )
                }

                lastMessage?.let { (ok, msg) ->
                    val tone = if (ok) Brand.good else Brand.energy
                    Text(
                        text = msg,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = tone,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(tone.copy(alpha = 0.13f))
                            .border(0.5.dp, tone.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }

                QuickActionGroup(
                    title = stringResource(R.string.car_quick_actions_grp_modes),
                    items = modes,
                    runningKey = runningKey,
                    onTap = ::trigger,
                )
                QuickActionGroup(
                    title = stringResource(R.string.car_quick_actions_grp_exterior),
                    items = exterior,
                    runningKey = runningKey,
                    onTap = ::trigger,
                )
                QuickActionGroup(
                    title = stringResource(R.string.car_quick_actions_grp_climate),
                    items = climateSeats,
                    runningKey = runningKey,
                    onTap = ::trigger,
                )
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
internal fun CarQuickActionsPreviewContent() {
    val modes = listOf(
        QuickActionItem("camp_toggle", R.string.car_qa_camp, Brand.accent, Icons.Filled.NightsStay),
        QuickActionItem("park_comfort_toggle", R.string.car_qa_park_comfort, Brand.accent, Icons.Filled.LocalParking),
        QuickActionItem("theater_toggle", R.string.car_qa_theater, Brand.accent, Icons.Filled.Theaters),
        QuickActionItem("smart_comfort", R.string.car_qa_smart_comfort, Brand.good, Icons.Filled.AutoAwesome),
    )
    val exterior = listOf(
        QuickActionItem("mirror_fold", R.string.car_qa_mirror_fold, Brand.accent, Icons.Filled.Flip),
        QuickActionItem("charge_port", R.string.car_qa_charge_port, Brand.energy, Icons.Filled.EvStation),
        QuickActionItem("close_doors", R.string.car_qa_close_doors, Brand.good, Icons.Filled.Lock),
    )
    val climateSeats = listOf(
        QuickActionItem("defrost_front", R.string.car_qa_defrost_front, Brand.energy, Icons.Filled.AcUnit),
        QuickActionItem("defrost_rear", R.string.car_qa_defrost_rear, Brand.energy, Icons.Filled.Whatshot),
        QuickActionItem("recirc_toggle", R.string.car_qa_recirc_toggle, Brand.good, Icons.Filled.Sync),
        QuickActionItem("massage_driver", R.string.car_qa_massage_driver, Brand.accent, Icons.Filled.AirlineSeatReclineExtra),
        QuickActionItem("massage_passenger", R.string.car_qa_massage_passenger, Brand.accent, Icons.Filled.AirlineSeatReclineExtra),
    )
    Column(
        Modifier
            .fillMaxWidth()
            .background(Brand.bg)
            .padding(horizontal = 12.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        com.openzeekr.app.ui.StudioSheetHeader(
            title = stringResource(R.string.car_quick_actions_title),
            subtitle = stringResource(R.string.car_quick_actions_sub),
        )
        StudioQuickActionsBody(
            modes = modes,
            exterior = exterior,
            climateSeats = climateSeats,
            runningKey = null,
            lastMessage = null,
            onTap = {},
        )
    }
}

@Composable
private fun StudioQuickActionsBody(
    modes: List<QuickActionItem>,
    exterior: List<QuickActionItem>,
    climateSeats: List<QuickActionItem>,
    runningKey: String?,
    lastMessage: Pair<Boolean, String>?,
    onTap: (QuickActionItem) -> Unit,
) {
    lastMessage?.let { (ok, msg) ->
        StudioNote(
            text = msg,
            color = if (ok) Brand.good else Brand.energy,
            icon = if (ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
        )
    }
    com.openzeekr.app.foldable.AdaptiveTwoColumns(
        left = listOf(
            {
                StudioQuickActionCard(
                    title = stringResource(R.string.car_quick_actions_grp_modes),
                    items = modes,
                    runningKey = runningKey,
                    onTap = onTap,
                )
            },
            {
                StudioQuickActionCard(
                    title = stringResource(R.string.car_quick_actions_grp_exterior),
                    items = exterior,
                    runningKey = runningKey,
                    onTap = onTap,
                )
            },
        ),
        right = listOf(
            {
                StudioQuickActionCard(
                    title = stringResource(R.string.car_quick_actions_grp_climate),
                    items = climateSeats,
                    runningKey = runningKey,
                    onTap = onTap,
                )
            },
        ),
        spacing = 12.dp,
    )
}

@Composable
private fun StudioQuickActionCard(
    title: String,
    items: List<QuickActionItem>,
    runningKey: String?,
    onTap: (QuickActionItem) -> Unit,
) {
    StudioCard(spacing = 10.dp) {
        StudioCardTitle(title)
        items.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(androidx.compose.foundation.layout.IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pair.forEach { item ->
                    val busy = runningKey == item.wireKey
                    val enabled = runningKey == null
                    val shape = RoundedCornerShape(16.dp)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(shape)
                            .background(if (busy) Brand.tint(item.tint) else Brand.surface2)
                            .clickable(enabled = enabled, role = Role.Button) { onTap(item) }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = item.tint,
                            )
                        } else {
                            StudioIconDot(
                                icon = item.icon,
                                tint = Brand.tint(item.tint),
                                onTint = item.tint,
                                size = 30.dp,
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(item.labelRes),
                                fontSize = 12.5.sp,
                                lineHeight = 15.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Brand.text,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(
                                    if (CarRemoteActions.hasCloudFallback(item.wireKey)) {
                                        R.string.car_qa_tag_cloud_fallback
                                    } else {
                                        R.string.car_qa_tag_car_app_only
                                    },
                                ),
                                fontSize = 10.sp,
                                color = Brand.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun QuickActionGroup(
    title: String,
    items: List<QuickActionItem>,
    runningKey: String?,
    onTap: (QuickActionItem) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title.uppercase(),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = Brand.muted,
            letterSpacing = 0.6.sp,
        )
        items.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pair.forEach { item ->
                    val busy = runningKey == item.wireKey
                    val enabled = runningKey == null
                    val shape = RoundedCornerShape(14.dp)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .background(item.tint.copy(alpha = if (busy) 0.22f else 0.12f))
                            .border(1.dp, item.tint.copy(alpha = 0.32f), shape)
                            .clickable(enabled = enabled) { onTap(item) }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = item.tint,
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = stringResource(item.labelRes),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Brand.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(
                                    if (CarRemoteActions.hasCloudFallback(item.wireKey)) {
                                        R.string.car_qa_tag_cloud_fallback
                                    } else {
                                        R.string.car_qa_tag_car_app_only
                                    },
                                ),
                                fontSize = 9.5.sp,
                                color = Brand.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
