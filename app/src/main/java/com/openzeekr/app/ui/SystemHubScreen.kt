package com.openzeekr.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openzeekr.app.R
import com.openzeekr.app.foldable.FoldableMetrics
import com.openzeekr.app.ui.theme.Brand

internal enum class SystemCategory(
    val titleRes: Int,
    val icon: ImageVector,
    val isHardwareGroup: Boolean,
) {
    KEY(R.string.system_cat_key, Icons.Filled.VpnKey, true),
    AR_HUD(R.string.system_cat_ar_hud, Icons.Filled.Cast, true),
    ANDROID_AUTO(R.string.system_cat_aa, Icons.Filled.DirectionsCar, true),
    UPDATES(R.string.system_cat_updates, Icons.Filled.SystemUpdate, true),
    ACCOUNT(R.string.system_cat_account, Icons.Filled.Person, false),
    APPEARANCE(R.string.system_cat_appearance, Icons.Filled.Palette, false),
    INTEGRATIONS(R.string.system_cat_integrations, Icons.Filled.Extension, false),
    DIAGNOSTICS(R.string.system_cat_diagnostics, Icons.Filled.BugReport, false),
}

internal data class SystemCategoryMeta(
    val category: SystemCategory,
    val subtitle: String,
    val badgeDot: Boolean = false,
)

/**
 * Native One UI–inspired **System** hub:
 *  - **Cover screen (`< 560 dp`):** Clean categorized index list (Vehicle Hardware + App Preferences)
 *    with drill-down detail and a compact `← System` header bar — zero 12-card endless vertical scroll.
 *  - **Unfolded main screen (`>= 560 dp`):** True List-Detail (`34%` category rail | `12 dp` crease
 *    gutter | `66%` active category detail), retiring the generic `Car at a glance` sidebar.
 */
@Composable
internal fun SystemHubLayout(
    items: List<SystemCategoryMeta>,
    selected: SystemCategory,
    coverShowingDetail: Boolean,
    onSelect: (SystemCategory) -> Unit,
    onCoverBack: () -> Unit,
    detailContent: @Composable (SystemCategory, Modifier) -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = items.firstOrNull { it.category == selected }?.category ?: items.first().category
    BoxWithConstraints(modifier.fillMaxSize()) {
        val isWide = maxWidth.value.toInt() >= FoldableMetrics.DUAL_PANE_CONTENT_DP
        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 10.dp, end = 6.dp, top = 4.dp),
            ) {
                SystemCategoryListPane(
                    items = items,
                    selected = active,
                    highlightSelection = true,
                    onSelect = onSelect,
                    modifier = Modifier
                        .weight(0.38f)
                        .fillMaxHeight(),
                )
                Spacer(Modifier.width(10.dp))
                AnimatedContent(
                    targetState = active,
                    transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(110)) },
                    label = "system_detail",
                    modifier = Modifier
                        .weight(0.62f)
                        .fillMaxHeight(),
                ) { cat ->
                    detailContent(cat, Modifier.fillMaxSize())
                }
            }
        } else if (!coverShowingDetail) {
            SystemCategoryListPane(
                items = items,
                selected = null,
                highlightSelection = false,
                onSelect = onSelect,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
        } else {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Brand.surface)
                            .clickable(role = Role.Button, onClick = onCoverBack)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.system_hub_back),
                            tint = Brand.accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.system_hub_back),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Brand.accent,
                        )
                    }
                    Text(
                        text = stringResource(active.titleRes),
                        fontFamily = Brand.display,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Brand.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                detailContent(active, Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun SystemCategoryListPane(
    items: List<SystemCategoryMeta>,
    selected: SystemCategory?,
    highlightSelection: Boolean,
    onSelect: (SystemCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hwItems = items.filter { it.category.isHardwareGroup }
    val appItems = items.filter { !it.category.isHardwareGroup }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (hwItems.isNotEmpty()) {
            if (!highlightSelection) {
                StudioGroupLabel(stringResource(R.string.system_group_vehicle))
            }
            StudioCard(padding = PaddingValues(8.dp), spacing = 4.dp, radius = 20.dp) {
                hwItems.forEachIndexed { idx, meta ->
                    if (idx > 0 && !highlightSelection) {
                        StudioDivider(Modifier.padding(horizontal = 8.dp))
                    }
                    SystemCategoryRow(
                        meta = meta,
                        selected = highlightSelection && meta.category == selected,
                        showChevron = !highlightSelection,
                        onClick = { onSelect(meta.category) },
                    )
                }
            }
        }
        if (appItems.isNotEmpty()) {
            if (!highlightSelection) {
                StudioGroupLabel(stringResource(R.string.system_group_preferences))
            }
            StudioCard(padding = PaddingValues(8.dp), spacing = 4.dp, radius = 20.dp) {
                appItems.forEachIndexed { idx, meta ->
                    if (idx > 0 && !highlightSelection) {
                        StudioDivider(Modifier.padding(horizontal = 8.dp))
                    }
                    SystemCategoryRow(
                        meta = meta,
                        selected = highlightSelection && meta.category == selected,
                        showChevron = !highlightSelection,
                        onClick = { onSelect(meta.category) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SystemCategoryRow(
    meta: SystemCategoryMeta,
    selected: Boolean,
    showChevron: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(if (selected) Brand.tint(Brand.accent) else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (selected) Brand.accent else Brand.surface2),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = meta.category.icon,
                contentDescription = null,
                tint = if (selected) Brand.onAccent else Brand.text,
                modifier = Modifier.size(18.dp),
            )
            if (meta.badgeDot) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 2.dp, end = 2.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Brand.accent)
                        .border(1.dp, Brand.surface, CircleShape),
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = stringResource(meta.category.titleRes),
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (selected) Brand.accent else Brand.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (meta.subtitle.isNotBlank()) {
                Text(
                    text = meta.subtitle,
                    fontSize = 11.5.sp,
                    color = Brand.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (showChevron) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = Brand.faint,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
