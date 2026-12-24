package io.github.beacon.app.ui

import io.github.beacon.app.ui.components.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import io.github.beacon.app.R
import io.github.beacon.app.domain.model.IncomingMessage
import io.github.beacon.app.domain.model.MessageAction
import io.github.beacon.app.domain.model.MessageKey
import io.github.beacon.app.domain.model.RuntimeState
import io.github.beacon.app.feature.settings.AdminUiState
import io.github.beacon.app.feature.settings.ServerAdminViewModel
import io.github.beacon.app.ipc.RuntimeActions
import io.github.beacon.app.ui.components.BeaconActionIcon
import io.github.beacon.app.ui.components.BeaconBarBehavior
import io.github.beacon.app.ui.components.BeaconIconButton
import io.github.beacon.app.ui.components.BeaconTopBar
import io.github.beacon.app.ui.components.ReceiveModePicker
import io.github.beacon.app.domain.model.ReceiveMode
import io.github.beacon.app.ui.components.SettingsScreen
import io.github.beacon.app.ui.icons.BeaconIcons

/**
 * The whole top bar: title, navigation icon, and the per-page action row.
 *
 * It lives apart from [BeaconApp] because the action row is a wide, branchy `when` over page and
 * settings screen; keeping it in the same function as the pager and the back handlers made a
 * 1100-line composable where nothing could be read in isolation. The state is passed in rather
 * than remembered here, so [BeaconApp] still owns the single source of truth for navigation.
 */
@Composable
internal fun BeaconTopBarArea(
    ui: BeaconUiState,
    runtimeState: RuntimeState,
    actions: RuntimeActions,
    adminState: AdminUiState,
    adminModel: ServerAdminViewModel,
    displayedDetail: IncomingMessage? = null,
    detailActions: @Composable () -> Unit = {},
    pager: PagerState,
    barBehavior: BeaconBarBehavior,
    settingsBarBehaviors: Map<SettingsScreen, BeaconBarBehavior>,
    pageBarBehaviors: Map<Int, BeaconBarBehavior>,
    navigate: (Int) -> Unit,
    settingsScreenOverride: SettingsScreen? = null,
    pageOverride: Int,
) {
    // Both change per recomposition and are cheap to read, so deriving them here keeps the call
    // site from forwarding two more parameters.
    val busy = runtimeState.messageBusy
    val polling = runtimeState.pollingState

        val renderSettingsBar: @Composable (Int, SettingsScreen) -> Unit =
            { barPage, displayedSettingsScreen ->
                Box(Modifier.testTag("settings-header-$barPage-$displayedSettingsScreen")) {
                BeaconTopBar(
                    if (displayedDetail != null)
                        io.github.beacon.app.feature.messages.LocalArticleTitle.current ?: stringResource(R.string.ui_message_detail_title)
                    else if (barPage == 1)
                        stringResource(displayedSettingsScreen.titleRes)
                    else if (barPage == 0 && ui.selectionMode)
                        stringResource(
                            R.string.msg_selected_count_label,
                            ui.selectedKeys.size,
                        )
                    else if (barPage == 0) stringResource(R.string.ui_nav_messages_title)
                    else stringResource(ui.pages[barPage]),
                    displayedDetail != null || (barPage == 0 && ui.selectionMode),
                    when {
                        displayedDetail != null -> barBehavior
                        barPage == 1 -> settingsBarBehaviors.getValue(displayedSettingsScreen)
                        else -> pageBarBehaviors.getValue(barPage)
                    },
                    prioritizeTitle = barPage == 0 && displayedDetail == null && !ui.selectionMode,
                    navigationIcon = {
                        if (
                            displayedDetail == null &&
                                barPage == 0 &&
                                ui.selectionMode
                        )
                            BeaconActionIcon(
                                BeaconIcons.Close,
                                stringResource(
                                    R.string.ui_exit_multi_select_action
                                ),
                            ) {
                                ui.selectionMode = false
                                ui.selectedKeys = emptyList()
                                ui.selectionHint = ""
                            }
                        else if (displayedDetail != null)
                            BeaconIconButton(
                                onClick = { ui.closeDetail(actions) }
                            ) {
                                Icon(
                                    BeaconIcons.Back,
                                    stringResource(
                                        R.string.ui_back_to_messages_action
                                    ),
                                )
                            }
                        else if (barPage == 1 && displayedSettingsScreen != SettingsScreen.HOME)
                            BeaconIconButton(onClick = { navigate(1) }) {
                                Icon(BeaconIcons.Back, stringResource(R.string.ui_back_to_settings_action))
                            }
                        else if (barPage == 0) {
                            val unconfigured = runtimeState.connectionSummaryLoaded && runtimeState.configuredEndpoint.isBlank()
                            val issue = unconfigured || runtimeState.serverReachable == false || polling.blocked.isNotBlank()
                            val status = when {
                                unconfigured -> "服务器未配置"
                                runtimeState.serverChecking -> "正在检查服务器"
                                polling.blocked.isNotBlank() -> polling.blocked
                                runtimeState.serverReachable == false -> "服务器连接异常"
                                !runtimeState.runtimeConnected || !runtimeState.receivePlanLoaded -> "正在连接接收服务"
                                !polling.config.enabled -> "接收已暂停"
                                ui.receivePlan.mode == ReceiveMode.REALTIME && !runtimeState.realtimeRunning -> "即时连接未就绪"
                                runtimeState.serverReachable == null -> "等待服务器状态"
                                else -> "正在接收"
                            }
                            ReceiveModePicker(
                                mode = ui.receivePlan.mode, status = if (polling.lastSuccessMs > 0 && !issue)
                                    "$status · 上次同步 " + io.github.beacon.app.domain.policy.DisplayTime.compact(polling.lastSuccessMs)
                                    else status,
                                intervalMinutes = polling.config.intervalMinutes,
                                expanded = ui.receiveModesOpen && ui.page == 0 && pager.currentPage == 0,
                                enabled = runtimeState.runtimeConnected && runtimeState.receivePlanLoaded && !busy && !ui.savingSettings,
                                serverIssue = issue, paused = !polling.shouldSchedule,
                                connecting = runtimeState.serverChecking || !runtimeState.runtimeConnected ||
                                    !runtimeState.receivePlanLoaded || (polling.config.enabled &&
                                    ui.receivePlan.mode == ReceiveMode.REALTIME && !runtimeState.realtimeRunning),
                                onExpand = { ui.receiveModesOpen = it },
                                onSelect = { ui.selectReceiveMode(runtimeState, actions, it) },
                                onSettings = {
                                    ui.page = 1
                                    ui.navigateSettings(it)
                                },
                            )
                        }
                    },
                    actions = {
                        if (displayedDetail != null) detailActions()
                        else if (
                            barPage == 0 &&
                                ui.selectionMode
                        ) {
                            if (!io.github.beacon.app.ui.components.glassEnabled()) {
                                MessageSelectionActions(ui, runtimeState, actions)
                            }
                        } else if (barPage == 0) {
                            androidx.compose.runtime.CompositionLocalProvider(io.github.beacon.app.ui.components.LocalCompactActions provides true) {
                                MessageFilter(ui.readFilter, runtimeState.messageTotal, runtimeState.messageUnread,
                                    !busy, advanced = { read, close -> MessageScopeOptions(runtimeState, ui, actions, read, close) },
                                    scoped = ui.appId.isNotBlank() || ui.group.isNotBlank() || ui.since > 0) {
                                    ui.applyFilter(actions, ui.search, it)
                                }
                                var more by remember { mutableStateOf(false) }
                                var confirm by remember { mutableStateOf(false) }
                                Box {
                                    BeaconActionIcon(BeaconIcons.More, "消息操作", !busy) { more = true }
                                    BeaconDropdownMenu(more, { more = false }) {
                                        BeaconDropdownMenuItem({ BeaconText("立即同步") }) {
                                            more = false
                                            actions.transport()
                                        }
                                        if (runtimeState.messages.isNotEmpty()) {
                                            BeaconDropdownMenuItem({ BeaconText("多选消息") }) {
                                                more = false
                                                ui.selectionMode = true
                                            }
                                            BeaconDropdownMenuItem({ BeaconText("全部标为已读") }) {
                                                more = false
                                                confirm = true
                                            }
                                        }
                                        BeaconDropdownMenuItem({ BeaconText("存储与清理") }) {
                                            more = false
                                            ui.page = 1
                                            ui.navigateSettings(SettingsScreen.STORAGE)
                                        }
                                    }
                                }
                                if (confirm) BeaconAlertDialog(
                                    onDismissRequest = { confirm = false },
                                    title = { BeaconText("全部标为已读？") },
                                    text = { BeaconText("将本机所有未读消息标为已读，包括当前筛选范围以外的消息。") },
                                    confirmButton = { BeaconButton({ confirm = false; actions.markAllRead() }, enabled = !busy) { BeaconText("确认") } },
                                    dismissButton = { BeaconCancelButton(onClick = { confirm = false }) },
                                )
                            }
                        } else if (
                            barPage == 1 &&
                                displayedSettingsScreen ==
                                    SettingsScreen.SERVER_ADMIN
                        ) {
                            io.github.beacon.app.feature.settings.AdminOverviewActions(adminState, adminModel)
                        } else if (displayedDetail == null && barPage == 2) {
                            io.github.beacon.app.feature.messages.StatesFilterAction(ui.statesShowHidden) { ui.statesShowHidden = it }
                        } else if(displayedDetail==null&&barPage==1&&displayedSettingsScreen==SettingsScreen.SERVER_TOPICS){
                            io.github.beacon.app.feature.settings.AdminTopicFilterAction(adminModel.listFilters,adminState.devices,adminState.applications,adminState.loggedIn&&!adminState.busy,adminState.topicCatalog)
                            if(adminState.topicCatalog) io.github.beacon.app.ui.components.BeaconActionIcon(io.github.beacon.app.ui.icons.BeaconIcons.Add,"新建数据主题",adminState.loggedIn&&!adminState.busy,onClick=adminModel::showCreation)
                        } else if (
                            barPage == 1 &&
                                displayedSettingsScreen in
                                    setOf(
                                        SettingsScreen.SERVER_DEVICES,
                                        SettingsScreen.SERVER_APPLICATIONS,
                                    )
                        ) {
                            io.github.beacon.app.feature.settings.AdminManagementActions(
                                adminState, adminModel, displayedSettingsScreen == SettingsScreen.SERVER_APPLICATIONS)
                        } else if (
                            barPage == 1 &&
                                displayedSettingsScreen == SettingsScreen.CONNECTION
                        ) {
                            io.github.beacon.app.feature.settings.ConnectionRefreshAction(runtimeState, actions, busy)
                        } else if (
                            barPage == 1 &&
                                displayedSettingsScreen ==
                                    SettingsScreen.RECEPTION
                        ) {
                            val form = ui.receptionForm
                            io.github.beacon.app.ui.components.BeaconRefreshAction(
                                description = stringResource(R.string.action_sync_now),
                                enabled = runtimeState.runtimeConnected && runtimeState.receivePlanLoaded &&
                                    runtimeState.configuredEndpoint.isNotBlank() && runtimeState.pollingState.config.enabled &&
                                    !busy && !runtimeState.transportBusy,
                                loading = runtimeState.transportBusy,
                            ) { actions.transport() }
                            io.github.beacon.app.ui.components.BeaconSaveAction(
                                stringResource(R.string.action_save),
                                dirty = form.edited && form.differsFrom(
                                    runtimeState.pollingState.config,
                                    runtimeState.receivePlan,
                                ),
                                saving = busy,
                                enabled = runtimeState.runtimeConnected &&
                                    runtimeState.receivePlanLoaded &&
                                    !busy &&
                                    form.edited &&
                                    form.scheduleValid &&
                                    form.differsFrom(
                                        runtimeState.pollingState.config,
                                        runtimeState.receivePlan,
                                    ),
                            ) {
                                actions.saveReception(
                                    form.pendingPlan(),
                                    form.applyTo(
                                        runtimeState.pollingState.config
                                    ),
                                )
                            }
                        } else if (
                            barPage == 1 &&
                                displayedSettingsScreen in
                                    setOf(
                                        SettingsScreen.NOTIFICATION_RULES,
                                        SettingsScreen.QUIET_HOURS,
                                    )
                        ) {
                            io.github.beacon.app.ui.components.BeaconSaveAction(
                                stringResource(R.string.action_save),
                                dirty = ui.quietHoursForm.changed || ui.notificationForm.changed,
                                saving = busy || ui.quietHoursForm.saving ||
                                    ui.notificationForm.saving || ui.notificationForm.rulesSaving,
                                enabled = runtimeState.runtimeConnected &&
                                    !busy &&
                                    ui.quietHoursForm.loaded &&
                                    ui.quietHoursForm.valid &&
                                    !ui.quietHoursForm.saving &&
                                    ui.notificationForm.loaded &&
                                    !ui.notificationForm.saving &&
                                    !ui.notificationForm.rulesSaving &&
                                    (ui.quietHoursForm.changed ||
                                        ui.notificationForm.changed),
                            ) {
                                ui.notificationForm.saveRules(
                                    actions,
                                    ui.quietHoursForm,
                                )
                            }
                        }
                    },
                )
            }
        }
        renderSettingsBar(pageOverride, settingsScreenOverride ?: ui.settingsScreen)
}

@Composable
internal fun MessageSelectionActions(ui: BeaconUiState, runtimeState: RuntimeState, actions: RuntimeActions) {
    val busy = runtimeState.messageBusy
    CompositionLocalProvider(io.github.beacon.app.ui.components.LocalCompactActions provides true) {
        BeaconActionIcon(
            BeaconIcons.DoneAll,
            stringResource(R.string.ui_mark_read_action),
            !busy && ui.selectedKeys.isNotEmpty(),
        ) {
            actions.manageMessages(
                MessageAction.MARK_READ,
                ui.selectedKeys,
                onComplete = {
                    ui.selectedKeys = emptyList()
                },
            )
        }
        BeaconActionIcon(
            BeaconIcons.Messages,
            stringResource(R.string.ui_mark_unread_action),
            !busy && ui.selectedKeys.isNotEmpty(),
        ) {
            actions.manageMessages(
                MessageAction.MARK_UNREAD,
                ui.selectedKeys,
                onComplete = {
                    ui.selectedKeys = emptyList()
                },
            )
        }
        BeaconActionIcon(
            BeaconIcons.Delete,
            stringResource(
                R.string.ui_delete_selected_action
            ),
            !busy && ui.selectedKeys.isNotEmpty(),
        ) {
            ui.pendingDelete = ui.selectedKeys.toList()
        }
        val visibleKeys =
            runtimeState.messages.map {
                MessageKey(it.server, it.id)
            }
        val allSelected =
            visibleKeys.isNotEmpty() &&
                ui.selectedKeys.containsAll(visibleKeys)
        val maxSelectionWarning =
            stringResource(
                R.string.ui_max_selection_warning
            )
        BeaconActionIcon(
            if (allSelected) BeaconIcons.Close
            else BeaconIcons.Check,
            if (allSelected)
                stringResource(
                    R.string.ui_deselect_page_action
                )
            else
                stringResource(
                    R.string.ui_select_page_action
                ),
            !busy,
        ) {
            val merged =
                (ui.selectedKeys + visibleKeys).distinct()
            if (allSelected)
                ui.selectedKeys =
                    ui.selectedKeys - visibleKeys.toSet()
            else if (merged.size <= 100) {
                ui.selectedKeys = merged
                ui.selectionHint = ""
            } else ui.selectionHint = maxSelectionWarning
        }
    }
}
