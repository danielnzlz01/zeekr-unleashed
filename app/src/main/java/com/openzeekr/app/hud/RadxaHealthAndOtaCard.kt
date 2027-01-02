package com.openzeekr.app.hud

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openzeekr.app.R
import com.openzeekr.app.ui.CockpitCard
import com.openzeekr.app.ui.SectionHeader
import com.openzeekr.app.ui.StudioCard
import com.openzeekr.app.ui.StudioCardTitle
import com.openzeekr.app.ui.StudioDivider
import com.openzeekr.app.ui.StudioPill
import com.openzeekr.app.ui.theme.Brand
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Live Radxa Zero 3W Wi-Fi bridge health & offline-friendly 2-button OTA card on the AR-HUD tab:
 *  - Button 1: Download latest `radxa-bt-hud-arm64` to phone (while online on 5G/home Wi-Fi).
 *  - Button 2: Verify & transfer saved update to `http://10.0.0.1:8765/ota` in the car and auto-delete.
 */
@Composable
internal fun RadxaHealthAndOtaCard(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var status by remember { mutableStateOf<RadxaBridgeClient.RadxaStatus?>(null) }
    var savedUpdate by remember { mutableStateOf(RadxaOtaManager.getSavedUpdate(ctx)) }
    var savedLogs by remember { mutableStateOf(RadxaBridgeClient.loadSavedLogsSnapshot(ctx)) }
    var busyAction by remember { mutableStateOf<String?>(null) }
    var outputMessage by remember { mutableStateOf("") }
    var showShell by remember { mutableStateOf(false) }
    var shellCommand by remember { mutableStateOf("") }

    fun refreshStatus(showFailure: Boolean = false) {
        scope.launch {
            savedUpdate = RadxaOtaManager.getSavedUpdate(ctx)
            savedLogs = RadxaBridgeClient.loadSavedLogsSnapshot(ctx)
            val res = RadxaBridgeClient.fetchStatus(ctx)
            status = res.getOrNull()
            if (showFailure) {
                res.onSuccess { st ->
                    outputMessage = "Connected to Radxa v${st.version} (${st.gitSha}) at 10.0.0.1:8765."
                }.onFailure { err ->
                    outputMessage = "Radxa check failed: ${err.message ?: err.javaClass.simpleName}"
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        refreshStatus(showFailure = false)
    }

    val online = status != null
    val pillLabel = if (online) {
        stringResource(R.string.whud_radxa_online)
    } else {
        stringResource(R.string.whud_radxa_offline)
    }
    val pillColor = if (online) Brand.accent else Brand.muted

    val content: @Composable () -> Unit = {
        val st = status
        val errorColor = androidx.compose.material3.MaterialTheme.colorScheme.error
        if (st != null) {
            val tempText = st.cpuTempC?.let { String.format(Locale.US, "%.1f°C", it) } ?: "—"
            val tempColor = when {
                (st.cpuTempC ?: 0.0) >= 80.0 -> errorColor
                (st.cpuTempC ?: 0.0) >= 70.0 -> Brand.energy
                else -> Brand.text
            }
            val uptimeText = formatUptime(st.uptimeSec)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Brand.surface2)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "v${st.version} (${st.gitSha}) · sha ${st.shortBinarySha}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Brand.text,
                    )
                    Text(
                        text = "CPU $tempText",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = tempColor,
                    )
                }
                Text(
                    text = String.format(
                        Locale.US,
                        "BT: %s · %s @ %dk · %.1f fps · %d kbps · drops %d · up %s",
                        if (st.btConnected) "linked" else "idle",
                        st.mode.uppercase(Locale.US),
                        st.bitrateKbps,
                        st.fps,
                        st.kbps,
                        st.drops,
                        uptimeText,
                    ),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = Brand.muted,
                )
                if (st.usbState.isNotBlank()) {
                    val usbOk = st.usbState.equals("configured", ignoreCase = true)
                    Text(
                        text = if (usbOk) {
                            "USB: ${st.usbState}"
                        } else {
                            "USB: ${st.usbState} · tap Reset USB"
                        },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        fontWeight = if (usbOk) FontWeight.Normal else FontWeight.SemiBold,
                        color = if (usbOk) Brand.good else Brand.energy,
                    )
                }
                if (st.lastOtaStatus.isNotBlank()) {
                    Text(
                        text = "Last OTA: ${st.lastOtaStatus}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        color = if (st.lastOtaStatus.startsWith("rolled_back")) errorColor else Brand.muted,
                    )
                }
            }
        }
        val saved = savedUpdate
        val logsSnap = savedLogs
        if (logsSnap != null) {
            Text(
                text = stringResource(R.string.whud_radxa_logs_saved_fmt, logsSnap.lineCount),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = Brand.good,
            )
        }

        val toolsSummary = if (saved != null) {
            stringResource(R.string.whud_radxa_summary_ready_fmt, saved.releaseTag)
        } else {
            stringResource(R.string.whud_radxa_summary_none)
        }
        com.openzeekr.app.ui.PersistentCollapsibleDrawer(
            storageKey = com.openzeekr.app.ui.UiCollapseStore.KEY_AA_WHUD_RADXA,
            title = stringResource(R.string.whud_radxa_tools_title),
            summary = toolsSummary,
            defaultExpanded = online || saved != null,
            summaryColor = if (saved != null) Brand.accent else Brand.muted,
        ) {
            if (saved != null) {
                Text(
                    text = stringResource(R.string.whud_radxa_saved_fmt, saved.releaseTag, saved.shortSha, saved.sizeMbText),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = Brand.accent,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                com.openzeekr.app.ui.StudioButton(
                    text = if (busyAction == "download") stringResource(R.string.whud_radxa_btn_downloading)
                    else stringResource(R.string.whud_radxa_btn_download_short),
                    modifier = Modifier.weight(1f),
                    style = com.openzeekr.app.ui.StudioButtonStyle.Tonal,
                    enabled = busyAction == null,
                    busy = busyAction == "download",
                    onClick = {
                        if (busyAction != null) return@StudioButton
                        busyAction = "download"
                        outputMessage = "Checking GitHub for latest Radxa build…"
                        scope.launch {
                            val res = RadxaOtaManager.downloadLatestToPhone(ctx) { step ->
                                outputMessage = step
                            }
                            busyAction = null
                            savedUpdate = RadxaOtaManager.getSavedUpdate(ctx)
                            res.onSuccess { dl ->
                                outputMessage = if (dl.alreadyLatest) {
                                    "Phone already has latest Radxa build (${dl.saved.shortSha} · ${dl.saved.sizeMbText})."
                                } else {
                                    "Downloaded ${dl.saved.releaseName} (${dl.saved.shortSha} · ${dl.saved.sizeMbText}) to phone."
                                }
                            }.onFailure { err ->
                                outputMessage = "Download failed: ${err.message}"
                            }
                        }
                    },
                )
                com.openzeekr.app.ui.StudioButton(
                    text = if (busyAction == "transfer") stringResource(R.string.whud_radxa_btn_transferring)
                    else stringResource(R.string.whud_radxa_btn_transfer_short),
                    modifier = Modifier.weight(1f),
                    style = if (saved != null) com.openzeekr.app.ui.StudioButtonStyle.Primary else com.openzeekr.app.ui.StudioButtonStyle.Tonal,
                    enabled = busyAction == null,
                    busy = busyAction == "transfer",
                    onClick = {
                        if (busyAction != null) return@StudioButton
                        busyAction = "transfer"
                        outputMessage = "Preparing offline transfer to Radxa…"
                        scope.launch {
                            val res = RadxaOtaManager.transferSavedToRadxa(ctx) { step ->
                                outputMessage = step
                            }
                            busyAction = null
                            savedUpdate = RadxaOtaManager.getSavedUpdate(ctx)
                            status = RadxaBridgeClient.fetchStatus(ctx).getOrNull()
                            res.onSuccess { tr ->
                                outputMessage = tr.message
                            }.onFailure { err ->
                                outputMessage = "Transfer failed: ${err.message}"
                            }
                        }
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                com.openzeekr.app.ui.StudioButton(
                    text = if (busyAction == "pull_logs") stringResource(R.string.whud_radxa_btn_pulling_logs)
                    else stringResource(R.string.whud_radxa_btn_logs_short),
                    modifier = Modifier.weight(1f),
                    style = com.openzeekr.app.ui.StudioButtonStyle.Tonal,
                    enabled = busyAction == null,
                    busy = busyAction == "pull_logs",
                    onClick = {
                        if (busyAction != null) return@StudioButton
                        busyAction = "pull_logs"
                        outputMessage = "Pulling status & logs from Radxa (10.0.0.1:8765)…"
                        scope.launch {
                            val res = RadxaBridgeClient.pullAndSaveLogsToPhone(ctx)
                            busyAction = null
                            savedLogs = RadxaBridgeClient.loadSavedLogsSnapshot(ctx)
                            res.onSuccess { snap ->
                                status = snap.status
                                outputMessage = "Saved Radxa logs (${snap.lineCount} lines, v${snap.status.version}) to phone — will attach automatically on next Upload Debug Bundle."
                            }.onFailure { err ->
                                outputMessage = "Pull logs failed: ${err.message}"
                            }
                        }
                    },
                )
                com.openzeekr.app.ui.StudioButton(
                    text = stringResource(R.string.whud_radxa_btn_refresh_short),
                    modifier = Modifier.weight(1f),
                    style = com.openzeekr.app.ui.StudioButtonStyle.Tonal,
                    enabled = busyAction == null,
                    onClick = {
                        if (busyAction != null) return@StudioButton
                        refreshStatus(showFailure = true)
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                com.openzeekr.app.ui.StudioButton(
                    text = if (busyAction == "usb_reset") stringResource(R.string.whud_radxa_btn_usb_resetting)
                    else stringResource(R.string.whud_radxa_btn_usb_reset_short),
                    modifier = Modifier.weight(1f),
                    style = com.openzeekr.app.ui.StudioButtonStyle.Tonal,
                    enabled = busyAction == null,
                    busy = busyAction == "usb_reset",
                    onClick = {
                        if (busyAction != null) return@StudioButton
                        busyAction = "usb_reset"
                        outputMessage = "Soft-replugging Radxa USB gadget (10.0.0.1:8765)…"
                        scope.launch {
                            val res = RadxaBridgeClient.resetUsbGadget(ctx)
                            res.onSuccess {
                                outputMessage = "USB gadget soft-replugged — waiting for car to re-enumerate Android Auto…"
                                kotlinx.coroutines.delay(2_500L)
                                status = RadxaBridgeClient.fetchStatus(ctx).getOrNull() ?: status
                                outputMessage = "USB gadget soft-replugged — Android Auto should appear within ~5 s."
                            }.onFailure { err ->
                                outputMessage = "USB reset failed: ${err.message} (requires radxa-bt-hud v3.2+)"
                            }
                            busyAction = null
                        }
                    },
                )
                com.openzeekr.app.ui.StudioButton(
                    text = if (busyAction == "reboot") stringResource(R.string.whud_radxa_btn_rebooting)
                    else stringResource(R.string.whud_radxa_btn_reboot_short),
                    modifier = Modifier.weight(1f),
                    style = com.openzeekr.app.ui.StudioButtonStyle.Tonal,
                    enabled = busyAction == null,
                    busy = busyAction == "reboot",
                    onClick = {
                        if (busyAction != null) return@StudioButton
                        busyAction = "reboot"
                        outputMessage = "Requesting Radxa clean reboot (10.0.0.1:8765)…"
                        scope.launch {
                            val res = RadxaBridgeClient.rebootBoard(ctx)
                            busyAction = null
                            res.onSuccess {
                                status = null
                                outputMessage = "Radxa rebooting — wait ~20 s for Wi-Fi/BT HUD to reconnect."
                            }.onFailure { err ->
                                outputMessage = "Reboot failed: ${err.message} (requires radxa-bt-hud v3.1+)"
                            }
                        }
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                com.openzeekr.app.ui.StudioButton(
                    text = if (busyAction == "bt_repair") stringResource(R.string.whud_radxa_btn_bt_repairing)
                    else stringResource(R.string.whud_radxa_btn_bt_repair_short),
                    modifier = Modifier.weight(1f),
                    style = com.openzeekr.app.ui.StudioButtonStyle.Tonal,
                    enabled = busyAction == null,
                    busy = busyAction == "bt_repair",
                    onClick = {
                        if (busyAction != null) return@StudioButton
                        busyAction = "bt_repair"
                        outputMessage = "Cleaning stale BlueZ folders & re-pairing Zeekr BT (~18 s)… Keep Zeekr Bluetooth settings open and tap Pair if prompted."
                        scope.launch {
                            val res = RadxaBridgeClient.repairCarBluetooth(ctx)
                            res.onSuccess { r ->
                                val header = if (r.paired) {
                                    "BT paired OK (${r.controllerMac.ifBlank { "hci0" }} -> ${r.targetMac})."
                                } else {
                                    "BT repair ran (not yet paired — open Zeekr Bluetooth settings, forget old Radxa entries & tap Repair Car BT again)."
                                }
                                outputMessage = if (r.output.isNotBlank()) "$header\n${r.output}" else header
                                kotlinx.coroutines.delay(2_000L)
                                status = RadxaBridgeClient.fetchStatus(ctx).getOrNull() ?: status
                            }.onFailure { err ->
                                outputMessage = "BT repair failed: ${err.message} (requires radxa-bt-hud v3.2.1+)"
                            }
                            busyAction = null
                        }
                    },
                )
                com.openzeekr.app.ui.StudioButton(
                    text = stringResource(R.string.whud_radxa_btn_shell_short),
                    modifier = Modifier.weight(1f),
                    style = if (showShell) com.openzeekr.app.ui.StudioButtonStyle.Primary else com.openzeekr.app.ui.StudioButtonStyle.Tonal,
                    enabled = busyAction == null,
                    onClick = { showShell = !showShell },
                )
            }

            if (showShell) {
                OutlinedTextField(
                    value = shellCommand,
                    onValueChange = { shellCommand = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(
                            text = stringResource(R.string.whud_radxa_shell_hint),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                        )
                    },
                    textStyle = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        color = Brand.text,
                    ),
                    minLines = 2,
                    maxLines = 6,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    com.openzeekr.app.ui.StudioButton(
                        text = if (busyAction == "exec") stringResource(R.string.whud_radxa_btn_running)
                        else stringResource(R.string.whud_radxa_btn_run_short),
                        modifier = Modifier.weight(1f),
                        style = com.openzeekr.app.ui.StudioButtonStyle.Primary,
                        enabled = busyAction == null && shellCommand.isNotBlank(),
                        busy = busyAction == "exec",
                        onClick = {
                            val cmd = shellCommand.trim()
                            if (busyAction != null || cmd.isEmpty()) return@StudioButton
                            busyAction = "exec"
                            outputMessage = "$ $cmd\nRunning on Radxa (10.0.0.1:8765)…"
                            scope.launch {
                                val res = RadxaBridgeClient.execShellCommand(ctx, cmd)
                                res.onSuccess { r ->
                                    val statusTag = when {
                                        r.timedOut -> "timed out"
                                        else -> "exit ${r.exitCode}"
                                    }
                                    val outBody = r.output.ifBlank { "(no output)" }
                                    outputMessage = "$ $cmd\n[$statusTag]\n$outBody"
                                }.onFailure { err ->
                                    outputMessage = "Exec failed: ${err.message} (requires radxa-bt-hud v3.2.1+)"
                                }
                                busyAction = null
                            }
                        },
                    )
                    com.openzeekr.app.ui.StudioButton(
                        text = stringResource(R.string.whud_radxa_btn_clear_short),
                        modifier = Modifier.weight(1f),
                        style = com.openzeekr.app.ui.StudioButtonStyle.Tonal,
                        enabled = busyAction == null && (shellCommand.isNotBlank() || outputMessage.isNotBlank()),
                        onClick = {
                            shellCommand = ""
                            outputMessage = ""
                        },
                    )
                }
            }

            if (outputMessage.isNotBlank()) {
                SelectionContainer {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Brand.surface2)
                            .padding(10.dp),
                    ) {
                        Text(
                            text = outputMessage,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = Brand.muted,
                        )
                    }
                }
            }
        }
    }

    if (Brand.isStudio) {
        StudioCard(modifier = modifier) {
            StudioCardTitle(
                title = stringResource(R.string.whud_radxa_title_clean),
                hint = if (status == null) stringResource(R.string.whud_radxa_offline_short) else null,
                trailing = { StudioPill(text = pillLabel, color = pillColor) },
            )
            content()
        }
    } else {
        CockpitCard(modifier = modifier) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                SectionHeader(stringResource(R.string.whud_radxa_title_clean))
                StudioPill(text = pillLabel, color = pillColor)
            }
            if (status == null) {
                Text(
                    text = stringResource(R.string.whud_radxa_offline_short),
                    fontSize = 11.5.sp,
                    color = Brand.muted,
                )
            }
            content()
        }
    }
}

private fun formatUptime(sec: Long): String {
    if (sec < 60L) return "${sec}s"
    val mins = sec / 60L
    if (mins < 60L) return "${mins}m"
    val hrs = mins / 60L
    val remMins = mins % 60L
    return "${hrs}h${remMins}m"
}
