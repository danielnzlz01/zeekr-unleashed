package com.openzeekr.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openzeekr.app.Deps
import com.openzeekr.app.R
import com.openzeekr.app.ui.theme.Brand

internal enum class SmartSubTab(val labelRes: Int) {
    AUTOMATIONS(R.string.smart_tab_automations),
    SCHEDULE(R.string.smart_tab_schedule),
    TRACKERS(R.string.smart_tab_trackers),
}

/**
 * Unified **Smart** destination combining Automations, Charging/Departure Schedules, and
 * Energy/Trip Trackers behind a calm 3-segment switcher so all three stay 1 tap away without
 * crowding the bottom bar or navigation rail.
 */
@Composable
internal fun SmartHubScreen(
    deps: Deps,
    selected: SmartSubTab,
    onSelect: (SmartSubTab) -> Unit,
    automationsAttention: Boolean,
    snackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        SmartSegmentBar(
            selected = selected,
            automationsAttention = automationsAttention,
            onSelect = onSelect,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        )
        AnimatedContent(
            targetState = selected,
            transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
            label = "smart_hub",
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { sub ->
            when (sub) {
                SmartSubTab.AUTOMATIONS -> AutomationsScreen(
                    deps = deps,
                    snackbar = snackbar,
                    modifier = Modifier.fillMaxSize(),
                    showPageHeader = false,
                )
                SmartSubTab.SCHEDULE -> ScheduleScreen(
                    deps = deps,
                    snackbar = snackbar,
                    modifier = Modifier.fillMaxSize(),
                )
                SmartSubTab.TRACKERS -> TrackersScreen(
                    deps = deps,
                    snackbar = snackbar,
                    modifier = Modifier.fillMaxSize(),
                    showPageHeader = false,
                )
            }
        }
    }
}

@Composable
internal fun SmartSegmentBar(
    selected: SmartSubTab,
    automationsAttention: Boolean,
    onSelect: (SmartSubTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Brand.surface)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        SmartSubTab.entries.forEach { tab ->
            val on = tab == selected
            val shape = RoundedCornerShape(11.dp)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 36.dp)
                    .clip(shape)
                    .background(if (on) Brand.surface2 else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(tab) }
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
            ) {
                Text(
                    text = stringResource(tab.labelRes),
                    fontSize = 13.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (on) Brand.text else Brand.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (tab == SmartSubTab.AUTOMATIONS && automationsAttention) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(Brand.accent))
                }
            }
        }
    }
}
