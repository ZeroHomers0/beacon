@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package io.github.beacon.app.feature.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import io.github.beacon.app.R
import io.github.beacon.app.domain.model.BeaconThemeMode
import io.github.beacon.app.domain.model.BeaconUiStyle
import io.github.beacon.app.domain.model.ReceivePlan
import io.github.beacon.app.domain.model.RuntimeState
import io.github.beacon.app.ipc.RuntimeActions
import io.github.beacon.app.ui.components.BeaconDropdownPreference
import io.github.beacon.app.ui.components.BeaconSettingsList
import io.github.beacon.app.ui.components.NotificationPermissionState
import io.github.beacon.app.ui.components.SettingsGroup
import io.github.beacon.app.ui.components.SettingsRow
import io.github.beacon.app.ui.components.SettingsScreen
import io.github.beacon.app.ui.components.receiveModeIcon
import io.github.beacon.app.ui.components.receiveModeTitle
import io.github.beacon.app.ui.icons.BeaconIcons

@Composable
fun SettingsPage(
    screen: SettingsScreen,
    scroll: androidx.compose.foundation.lazy.LazyListState,
    modifier: Modifier,
    padding: PaddingValues,
    runtimeState: RuntimeState,
    actions: RuntimeActions,
    connectionForm: ConnectionFormState,
    connectionDirty: Boolean,
    notificationPermission: NotificationPermissionState,
    notificationHint: Int?,
    uiStyle: BeaconUiStyle,
    themeMode: BeaconThemeMode,
    onNavigate: (SettingsScreen) -> Unit,
    receivePlan: ReceivePlan,
    receptionForm: ReceptionFormState,
    onSelectReceiveMode: (io.github.beacon.app.domain.model.ReceiveMode) -> Unit,
    onUiStyleChange: (BeaconUiStyle) -> Unit,
    onThemeModeChange: (BeaconThemeMode) -> Unit,
    onOperationDetails: (String) -> Unit,
    onFeedback: (String) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onNotificationSettingsUnavailable: () -> Unit,
    updateState: UpdateCheckState,
    onCheckUpdate: () -> Unit,
    onOpenData: (() -> Unit)? = null,
    adminLoggedIn: Boolean = false,
    search: String = "",
    onClearSearch: () -> Unit = {},
    storageSettings: StorageSettingsState = androidx.compose.runtime.remember { StorageSettingsState() },
    notificationForm: NotificationFormState =
        androidx.compose.runtime.remember { NotificationFormState() },
    quietHoursForm: QuietHoursFormState =
        androidx.compose.runtime.remember { QuietHoursFormState() },
) {
    val resources = androidx.compose.ui.platform.LocalResources.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val focus = LocalFocusManager.current
    val busy = runtimeState.messageBusy
    val polling = runtimeState.pollingState
    var pendingReminderCount by
        androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Long?>(null) }
    var reminderLoading by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var reminderFailed by
        androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var reminderAttempt by
        androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val reminderLifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(reminderLifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START) reminderAttempt++
        }
        reminderLifecycle.addObserver(observer)
        onDispose { reminderLifecycle.removeObserver(observer) }
    }
    var reminderRequested by androidx.compose.runtime.remember(screen, runtimeState.runtimeConnected, reminderAttempt) {
        androidx.compose.runtime.mutableStateOf(false)
    }
    androidx.compose.runtime.LaunchedEffect(
        reminderAttempt,
        screen,
        runtimeState.runtimeConnected,
        runtimeState.messageBusy,
    ) {
        if (
            screen == SettingsScreen.NOTIFICATIONS &&
                runtimeState.runtimeConnected &&
                !runtimeState.messageBusy && !reminderRequested
        ) {
            reminderRequested = true
            reminderFailed = false
            reminderLoading = true
            actions.pendingReminders(onFailure = { reminderFailed = true; reminderLoading = false }) {
                reminderLoading = false
                pendingReminderCount = it
            }
        } else if (!runtimeState.runtimeConnected) { pendingReminderCount = null; reminderLoading = false }
    }
    androidx.compose.runtime.LaunchedEffect(
        screen,
        runtimeState.runtimeConnected,
        notificationForm.attempt,
    ) {
        if (
            screen in setOf(SettingsScreen.NOTIFICATION_RULES, SettingsScreen.QUIET_HOURS) &&
                runtimeState.runtimeConnected &&
                !notificationForm.loaded &&
                !notificationForm.loading
        ) {
            notificationForm.failed = false
            notificationForm.loading = true
            val generation = notificationForm.loadGeneration
            actions.notificationSettings(
                onFailure = {
                    if (generation == notificationForm.loadGeneration) {
                        notificationForm.failed = true
                        notificationForm.loading = false
                    }
                }
            ) {
                if (generation == notificationForm.loadGeneration) {
                    notificationForm.reset(it)
                    notificationForm.loaded = true
                    notificationForm.loading = false
                }
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(
        runtimeState.configuredEndpoint,
        runtimeState.connectionSummaryLoaded,
    ) {
        if (runtimeState.connectionSummaryLoaded)
            syncFirstUseGuideBinding(context, runtimeState.configuredEndpoint)
    }
    // Resolved here because its only use site is a non-composable callback.
    val bindingFormatHint = stringResource(R.string.binding_format_hint)
    if (
        screen in
            setOf(
                SettingsScreen.SERVER_ADMIN,
                SettingsScreen.SERVER_DEVICES,
                SettingsScreen.SERVER_APPLICATIONS,
                SettingsScreen.SERVER_TOPICS,
                SettingsScreen.SERVER_TEST,
            )
    ) {
        ServerAdminPage(
            runtimeState.configuredEndpoint,
            scroll,
            modifier,
            padding,
            screen = screen,
            binding = runtimeState.connectionSummary.takeIf { runtimeState.connectionSummaryLoaded && it.endpoint == runtimeState.configuredEndpoint },
            onNavigate = onNavigate,
            onUseBinding = { endpoint, code, name ->
                val current = actions.state.value
                if (
                    current.configuredEndpoint.isBlank() &&
                        current.connectionSummaryLoaded &&
                        current.runtimeConnected &&
                        !current.messageBusy
                ) {
                    actions.bindDevice(
                        io.github.beacon.app.domain.model.BindingRequest(endpoint, code, name)
                    ) {
                        resetFirstUseGuideProgress(context)
                        connectionForm.endpoint = endpoint
                        connectionForm.bindingCode = ""
                        connectionForm.deviceName = name
                        connectionForm.connectionEdited = false
                        connectionForm.connectionError = ""
                    }
                }
            },
            canBindCurrent =
                runtimeState.connectionSummaryLoaded && runtimeState.runtimeConnected && !busy,
            localBindingResult = runtimeState.status.text,
            onFeedback = onFeedback,
        )
        return
    }
    if(screen==SettingsScreen.WIDGETS){
        io.github.beacon.app.widget.WidgetManagerPage(modifier,scroll,padding)
        return
    }
    val needsRuntime = screen in setOf(SettingsScreen.CONNECTION, SettingsScreen.RECEPTION,
        SettingsScreen.NOTIFICATIONS, SettingsScreen.NOTIFICATION_RULES, SettingsScreen.QUIET_HOURS,
        SettingsScreen.STORAGE, SettingsScreen.BACKUP, SettingsScreen.GUIDE)
    var runtimeUnavailable by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(runtimeState.runtimeConnected, screen) {
        runtimeUnavailable = false
        if (needsRuntime && !runtimeState.runtimeConnected) {
            kotlinx.coroutines.delay(1500)
            runtimeUnavailable = true
        }
    }
    io.github.beacon.app.ui.components.SettingsRetryFeedback(
        stringResource(R.string.settings_runtime_disconnected), runtimeUnavailable,
        onRetry = { runtimeUnavailable = false; actions.start(context) })
    if (screen in setOf(SettingsScreen.NOTIFICATION_RULES, SettingsScreen.QUIET_HOURS)) {
        io.github.beacon.app.ui.components.SettingsOperationFeedback(
            stringResource(R.string.settings_data_failed),
            notificationForm.rulesFailure?.let { stringResource(it) }.orEmpty(), failed = true)
    }
    var backgroundChecks by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Int?>(null) }
    var widgetCount by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Int?>(null) }
    if (screen == SettingsScreen.HOME) {
        androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
            widgetCount = runCatching { io.github.beacon.app.widget.WidgetInstances.ids(context).size }.getOrNull()
            backgroundChecks = runCatching {
                val restricted = requireNotNull(context.getSystemService(android.app.ActivityManager::class.java)).isBackgroundRestricted
                val optimized = !requireNotNull(context.getSystemService(android.os.PowerManager::class.java))
                    .isIgnoringBatteryOptimizations(context.packageName)
                listOf(restricted, optimized).count { it }
            }.getOrNull()
        }
    }
    val settingsTerm = search.trim().takeIf { screen == SettingsScreen.HOME }.orEmpty()
    androidx.compose.runtime.LaunchedEffect(settingsTerm) {
        if (settingsTerm.isNotEmpty()) scroll.scrollToItem(0)
    }
    BeaconSettingsList(state = scroll, modifier = modifier, contentPadding = padding) {
        when (screen) {
            SettingsScreen.HOME,
            SettingsScreen.APPEARANCE -> {
                if (settingsTerm.isNotEmpty()) {
                    item {
                        val destinations = SettingsScreen.entries.filter {
                            it != SettingsScreen.HOME && it != SettingsScreen.APPEARANCE &&
                                (resources.getString(it.titleRes).contains(settingsTerm, true) ||
                                    when (it) {
                                        SettingsScreen.RECEPTION -> "即时 省电 规则 轮询 间隔 心跳 充电 网络"
                                        SettingsScreen.CONNECTION -> "地址 绑定 设备 服务器"
                                        SettingsScreen.STORAGE -> "历史 清理 清理天数 删除 存储 保留"
                                        SettingsScreen.BACKUP -> "导入 导出 恢复"
                                        SettingsScreen.NOTIFICATIONS -> "系统通知 通知渠道 状态通知 状态更新 状态首次提醒 通知权限"
                                        SettingsScreen.QUIET_HOURS -> "免打扰 静音 勿扰"
                                        SettingsScreen.DEVELOPER -> "Bark 加密 API 示例 密钥"
                                        SettingsScreen.ABOUT -> "检查更新 版本 文档"
                                        SettingsScreen.WIDGETS -> "桌面 小部件 小组件设置 桌面组件"
                                        else -> ""
                                    }.contains(settingsTerm, true))
                        }
                        val data = onOpenData != null && "本机数据".contains(settingsTerm)
                        val appearance = listOf(
                            resources.getString(R.string.appearance_style), resources.getString(R.string.appearance_theme),
                            resources.getString(R.string.ui_v2_style_material3), resources.getString(R.string.ui_v2_style_miuix),
                            "外观与主题", "浅色模式", "跟随系统", "MIUIX", "Material 3", "M3", "暗色模式"
                        ).any { it.contains(settingsTerm, true) }
                        SettingsGroup(if (destinations.isEmpty() && !data && !appearance) "未找到相关设置" else "搜索结果") {
                            destinations.forEach { target ->
                                val category = when (target) {
                                    SettingsScreen.CONNECTION, SettingsScreen.RECEPTION, SettingsScreen.BACKGROUND -> "连接与接收"
                                    SettingsScreen.NOTIFICATIONS, SettingsScreen.NOTIFICATION_RULES, SettingsScreen.QUIET_HOURS -> "通知"
                                    SettingsScreen.STORAGE, SettingsScreen.BACKUP, SettingsScreen.WIDGETS -> "数据与存储"
                                    SettingsScreen.GUIDE, SettingsScreen.ABOUT -> "帮助与关于"
                                    else -> "高级功能"
                                }
                                SettingsRow(stringResource(target.titleRes), category, BeaconIcons.Search) {
                                    focus.clearFocus()
                                    onNavigate(target)
                                }
                            }
                            if (data) SettingsRow("本机数据", "", BeaconIcons.Topics) { onOpenData() }
                            if (appearance) SettingsRow("外观与主题", "界面风格与深色模式", BeaconIcons.ThemeMode) {
                                onClearSearch()
                                scroll.requestScrollToItem(3)
                                focus.clearFocus()
                            }
                        }
                    }
                    return@BeaconSettingsList
                }
                item {
                    val issue = runtimeState.configuredEndpoint.isBlank() || runtimeState.serverReachable == false
                    val summary = when {
                        runtimeState.configuredEndpoint.isBlank() -> "尚未绑定服务器"
                        runtimeState.serverReachable == false -> "服务器连接异常"
                        !polling.config.enabled -> "接收已暂停"
                        runtimeState.serverReachable == true -> "服务器已连接"
                        else -> "等待连接检查"
                    }
                    SettingsGroup("") {
                        val last = if (polling.lastSuccessMs > 0)
                            " · 上次同步 " + io.github.beacon.app.domain.policy.DisplayTime.compact(polling.lastSuccessMs) else ""
                        SettingsRow(summary, stringResource(receiveModeTitle(receivePlan.mode)) + last,
                            if (issue) BeaconIcons.Warning else BeaconIcons.Sync,
                            iconTint = when {
                                issue -> androidx.compose.material3.MaterialTheme.colorScheme.error
                                polling.config.enabled && runtimeState.serverReachable == true -> io.github.beacon.app.ui.theme.beaconSuccessColor()
                                else -> androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            onClick = { onNavigate(if (issue) SettingsScreen.CONNECTION else SettingsScreen.RECEPTION) })

                    }
                }
                item {
                    SettingsGroup("连接与接收") {
                        SettingsRow(
                            stringResource(R.string.ui_v2_server_config_title),
                            runtimeState.configuredEndpoint.ifBlank { stringResource(R.string.settings_first_setup_hint) },
                            BeaconIcons.Server,
                        ) {
                            onNavigate(SettingsScreen.CONNECTION)
                        }
                        SettingsRow(
                            stringResource(R.string.settings_reception_page_title),
                            if (runtimeState.receivePlanLoaded && !polling.config.enabled) "接收已暂停" else stringResource(receiveModeTitle(receivePlan.mode)),
                            receiveModeIcon(receivePlan.mode),
                            iconTint =
                                io.github.beacon.app.ui.components.receiveModeColor(
                                    receivePlan.mode
                                ),
                            onClick = { onNavigate(SettingsScreen.RECEPTION) },
                        )
                        SettingsRow(
                            stringResource(R.string.settings_background_permissions_title),
                            backgroundChecks?.takeIf { it > 0 }?.let { "$it 项建议检查" }
                                ?: stringResource(R.string.settings_background_permissions_desc),
                            BeaconIcons.BackgroundTasks,
                        ) {
                            onNavigate(SettingsScreen.BACKGROUND)
                        }
                    }
                }
                item {
                    SettingsGroup("通知") {
                        SettingsRow(
                            stringResource(R.string.settings_notifications_section_title),
                            notificationHint?.let { stringResource(it) }
                                ?: when (notificationPermission) {
                                    NotificationPermissionState.ALLOWED ->
                                        stringResource(
                                            R.string.settings_notifications_allowed_label
                                        )
                                    NotificationPermissionState.DENIED ->
                                        stringResource(R.string.app_system_notification_denied_hint)
                                    NotificationPermissionState.UNKNOWN ->
                                        stringResource(R.string.diag_not_read_label)
                                },
                            BeaconIcons.Notifications,
                        ) {
                            onNavigate(SettingsScreen.NOTIFICATIONS)
                        }
                        SettingsRow(
                            stringResource(R.string.quiet_title),
                            stringResource(R.string.quiet_description),
                            BeaconIcons.ReceiveRules,
                        ) {
                            onNavigate(SettingsScreen.NOTIFICATION_RULES)
                        }
                        SettingsRow("免打扰时段", when {
                            !quietHoursForm.loaded -> "重复日期与起止时间"
                            !quietHoursForm.saved.enabled -> "已关闭"
                            else -> quietHoursForm.start + " – " + quietHoursForm.end
                        }, BeaconIcons.QuietHours) {
                            onNavigate(SettingsScreen.QUIET_HOURS)
                        }

                    }
                }
                item {
                    SettingsGroup(stringResource(R.string.settings_interface_section_title)) {
                        BeaconDropdownPreference(
                            stringResource(R.string.appearance_style),
                            listOf(
                                stringResource(R.string.ui_v2_style_material3),
                                stringResource(R.string.ui_v2_style_miuix),
                            ),
                            uiStyle.ordinal,
                            icon = BeaconIcons.Palette,
                            settingsRow = true,
                        ) {
                            onUiStyleChange(BeaconUiStyle.entries[it])
                        }
                        BeaconDropdownPreference(
                            stringResource(R.string.appearance_theme),
                            listOf(
                                stringResource(R.string.settings_style_system_label),
                                stringResource(R.string.settings_style_light_label),
                                stringResource(R.string.settings_style_dark_label),
                            ),
                            themeMode.ordinal,
                            icon = BeaconIcons.ThemeMode,
                            settingsRow = true,
                        ) {
                            onThemeModeChange(BeaconThemeMode.entries[it])
                        }
                    }
                }
                item {
                    SettingsGroup("数据与存储") {
                        SettingsRow(stringResource(R.string.settings_widgets_title),widgetCount?.let { if (it == 0) "尚未添加" else "已添加 $it 个" }.orEmpty(),BeaconIcons.Widget){onNavigate(SettingsScreen.WIDGETS)}
                        SettingsRow(
                            stringResource(R.string.settings_storage_title),
                            runtimeState.cleanupPreview?.databaseBytes?.let { "本机数据库 · " + io.github.beacon.app.ui.components.formatStorageSize(context, it) }
                                ?: stringResource(R.string.settings_storage_menu_description),
                            BeaconIcons.Storage,
                        ) {
                            onNavigate(SettingsScreen.STORAGE)
                        }
                        SettingsRow(
                            stringResource(R.string.settings_backup_title),
                            stringResource(R.string.settings_backup_menu_description),
                            BeaconIcons.Backup,
                        ) {
                            onNavigate(SettingsScreen.BACKUP)
                        }
                    }
                }
                item {
                    SettingsGroup("高级功能") {
                        SettingsRow("开发者工具", "API 示例与 Bark 加密", BeaconIcons.Tune) {
                            onNavigate(SettingsScreen.DEVELOPER)
                        }
                        SettingsRow(
                            stringResource(R.string.admin_title),
                            if (adminLoggedIn) "已登录" else stringResource(R.string.settings_admin_menu_description),
                            BeaconIcons.Tune,
                        ) {
                            onNavigate(SettingsScreen.SERVER_ADMIN)
                        }
                    }
                }
                item {
                    SettingsGroup("帮助与关于") {
                        SettingsRow(
                            stringResource(R.string.settings_guide_title), "", BeaconIcons.Guide,
                            iconTint=MaterialTheme.colorScheme.onSurface, compact=true,
                            onClick={onNavigate(SettingsScreen.GUIDE)},
                        )
                        SettingsRow(
                            stringResource(R.string.settings_about_title), "", BeaconIcons.Info,
                            iconTint=MaterialTheme.colorScheme.onSurface, compact=true, badge=updateState.hasUnreadUpdate,
                            onClick={onNavigate(SettingsScreen.ABOUT)},
                        )

                    }
                }
            }
            SettingsScreen.QUIET_HOURS -> {
                item {
                    QuietHoursPanel(
                        runtimeState,
                        actions,
                        quietHoursForm,
                        scheduleOnly = true,
                        editorSaving = notificationForm.rulesSaving,
                        failureMessage = notificationForm.rulesFailure,
                        onRetrySave = { notificationForm.saveRules(actions, quietHoursForm) },
                    )
                }
                if (notificationForm.failed && notificationForm.rulesFailure == null) item {
                    io.github.beacon.app.ui.components.SettingsRetryFeedback(
                        stringResource(R.string.settings_data_failed), true,
                        onRetry = if (runtimeState.runtimeConnected) {
                            { if (notificationForm.loaded) notificationForm.saveRules(actions, quietHoursForm)
                                else notificationForm.attempt++ }
                        } else null)
                }
            }

            SettingsScreen.SERVER_ADMIN,
            SettingsScreen.SERVER_DEVICES,
            SettingsScreen.SERVER_APPLICATIONS,
            SettingsScreen.SERVER_TOPICS,
            SettingsScreen.SERVER_TEST -> Unit
            SettingsScreen.GUIDE -> {
                item {
                    FirstUseGuidePanel(
                        runtimeState,
                        notificationPermission == NotificationPermissionState.ALLOWED,
                        actions,
                        onNavigate,
                    )
                }
            }
            SettingsScreen.BACKUP -> {
                item {
                    SettingsGroup(stringResource(R.string.settings_backup_settings_title)) {
                        val backupBusy =
                            busy || runtimeState.transportBusy || !runtimeState.runtimeConnected
                        SettingsBackupPanel(actions, backupBusy, grouped = false)
                    }
                }
                item { HistoryArchivePanel(actions, busy || runtimeState.transportBusy || !runtimeState.runtimeConnected) }
            }
            SettingsScreen.RECEPTION -> {
                receptionSettingsItems(
                    runtimeState,
                    actions,
                    receivePlan,
                    receptionForm,
                    onSelectReceiveMode,
                    onOperationDetails,
                    busy,
                    polling,
                )
            }
            SettingsScreen.STORAGE -> {
                item { StorageSettingsPanel(runtimeState, actions, storageSettings) }
            }
            SettingsScreen.CONNECTION -> {
                connectionSettingsItems(
                    resources,
                    runtimeState,
                    actions,
                    connectionForm,
                    connectionDirty,
                    busy,
                    context,
                    focus,
                    bindingFormatHint,
                    onFeedback,
                )
            }
            SettingsScreen.BACKGROUND -> {
                item {
                    BackgroundPermissionPanel()
                }
            }
            SettingsScreen.NOTIFICATION_RULES -> {
                item {
                    SettingsGroup(stringResource(R.string.mute_group)) {
                        TemporaryMuteAction(io.github.beacon.app.domain.model.MuteScope.GLOBAL,
                            enabled = runtimeState.runtimeConnected && !notificationForm.saving && !notificationForm.rulesSaving)
                    }
                }

                item {
                    QuietHoursPanel(
                        runtimeState,
                        actions,
                        quietHoursForm,
                        onSchedule = { onNavigate(SettingsScreen.QUIET_HOURS) },
                        editorSaving = notificationForm.rulesSaving,
                        failureMessage = notificationForm.rulesFailure,
                        onRetrySave = { notificationForm.saveRules(actions, quietHoursForm) },
                    )
                }
                item {
                    NotificationSettingsPanel(
                        runtimeState,
                        actions,
                        notificationForm,
                        onRetrySave = { notificationForm.saveRules(actions, quietHoursForm) },
                    )
                }
                item {
                    SettingsGroup(stringResource(R.string.settings_sound_title)) {
                        SettingsRow(stringResource(R.string.settings_open_channels),
                            stringResource(R.string.settings_open_channels_hint), BeaconIcons.Notifications) {
                            onNavigate(SettingsScreen.NOTIFICATIONS)
                        }
                    }
                }
            }
            SettingsScreen.NOTIFICATIONS -> {
                notificationPermissionSettingsItems(
                    resources,
                    actions,
                    notificationPermission,
                    pendingReminderCount,
                    onRequestNotificationPermission,
                    onNotificationSettingsUnavailable,
                    busy,
                    context,
                    runtimeState.runtimeConnected,
                    reminderFailed,
                    onRetry = { reminderAttempt++ },
                    loading = reminderLoading,
                )
            }
            SettingsScreen.DEVELOPER -> {
                item { PushExamplesPanel(actions, runtimeState.runtimeConnected && !busy && runtimeState.configuredEndpoint.isNotBlank(),
                    runtimeState.configuredEndpoint, onFeedback) }
                item { BarkEncryptionPanel(runtimeState, actions, onFeedback) }
            }
            SettingsScreen.ABOUT -> {
                aboutSettingsItems(resources, context, onOperationDetails)
                item { SettingsGroup("版本更新") {
                        SettingsRow(
                            title = stringResource(R.string.settings_update_title),
                            compact = true,
                            subtitle = when {
                                updateState.checking -> stringResource(R.string.settings_update_checking)
                                else -> updateState.release?.let { "发现新版本 · ${it.version}" }.orEmpty()
                            },
                            icon = BeaconIcons.Update,
                            iconTint = MaterialTheme.colorScheme.onSurface,
                            onClick = {
                                updateState.acknowledge()
                                if (updateState.release != null) updateState.openDialog() else onCheckUpdate()
                            },
                            command = true, enabled = !updateState.checking,
                            badge = updateState.hasUnreadUpdate,
                        )
                } }
            }
            SettingsScreen.WIDGETS -> Unit
        }
    }
}
