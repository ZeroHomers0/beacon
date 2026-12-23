package io.github.beacon.app.feature.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.beacon.app.R
import io.github.beacon.app.domain.model.CleanupPreview
import io.github.beacon.app.domain.model.CleanupSettings
import io.github.beacon.app.domain.model.RuntimeState
import io.github.beacon.app.domain.model.AsyncPageState
import io.github.beacon.app.ipc.RuntimeActions
import io.github.beacon.app.ui.components.*

@Composable
internal fun StorageSettingsPanel(
    state: RuntimeState, actions: RuntimeActions,
    cached: StorageSettingsState = remember { StorageSettingsState() },
) {
    val resources = androidx.compose.ui.platform.LocalResources.current
    val context = LocalContext.current
    var settings by remember { mutableStateOf(cached.snapshot ?: CleanupSettings()) }
    val policy = settings.policy
    var settingsLoaded by remember { mutableStateOf(cached.snapshot != null) }
    var settingsLoading by remember { mutableStateOf(state.runtimeConnected) }
    var loadFailed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    var pendingSave by remember { mutableStateOf<CleanupSettings?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.runtimeConnected, attempt) {
        settingsLoading = state.runtimeConnected
        loadFailed = false
        saving = false
        if (pendingSave == null) saveFailed = false
        if (state.runtimeConnected)
            actions.cleanupSettings(
                null,
                onFailure = { loadFailed = true; settingsLoading = false },
            ) {
                settings = it
                cached.snapshot = it
                settingsLoaded = true
                settingsLoading = false
                if (pendingSave != null) {
                    loadFailed = true
                    saveFailed = true
                }
            }
    }
    val pageState = AsyncPageState.resolve(settingsLoaded, settingsLoading, loadFailed)
    val editable = pageState.hasContent && !settingsLoading && !state.messageBusy && !saving && state.runtimeConnected
    fun save(value: CleanupSettings, onSaved: () -> Unit = {}) {
        if (saving || settingsLoading || !pageState.hasContent || !state.runtimeConnected || state.messageBusy) return
        pendingSave = value
        saving = true
        loadFailed = false
        saveFailed = false
        actions.cleanupSettings(
            value,
            onFailure = {
                loadFailed = false
                saving = false
                saveFailed = true
            },
        ) {
            settings = it
            cached.snapshot = it
            pendingSave = null
            saving = false
            onSaved()
        }
    }
    var confirmation by remember { mutableStateOf<CleanupPreview?>(null) }
    var clearAllStage by remember { mutableIntStateOf(0) }
    var custom by remember { mutableStateOf(false) }
    val days = (listOf(7, 30, 90, 0) + policy.days).distinct()
    val limits = (listOf(1000, 10000, 100000) + policy.maxMessages).distinct()
    val preview = state.cleanupPreview.takeIf { state.cleanupPolicy == policy }
    LaunchedEffect(policy, state.runtimeConnected, settingsLoaded) {
        confirmation = null
        if (state.runtimeConnected && settingsLoaded) actions.previewCleanup(policy)
    }
    Column(verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.SettingsGroupGap)) {
        // Without this the page rendered every control disabled with no explanation; a failed read
        // is now visible and recoverable instead of looking like a broken toggle.
        if ((loadFailed || saveFailed) && !custom) {
            SettingsRetryFeedback(
                title = stringResource(if (saveFailed) R.string.storage_save_failed_title else R.string.storage_load_failed_title),
                failed = true,
                onRetry = if (!state.messageBusy && state.runtimeConnected) {
                    {
                        val pending = pendingSave
                        if (saveFailed && settingsLoaded && pending != null) save(pending)
                        else attempt++
                    }
                } else null,
            )
        }

        SettingsGroup(stringResource(R.string.storage_local_database)) {
            Column(Modifier.fillMaxWidth().padding(BeaconUiMetrics.CardInset),
                verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap8)) {
                BeaconText(preview?.databaseBytes?.let { formatStorageSize(context, it) } ?: BeaconUnknownValue,
                    style = MaterialTheme.typography.headlineSmall)
                BeaconText(listOf(
                    "消息 " + formatCount(preview?.total),
                    "未读 " + formatCount(preview?.unread),
                    "待通知 " + formatCount(preview?.pendingNotifications),
                ).joinToString("  ·  "), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        SettingsPreferences(stringResource(R.string.storage_rules_title)) {
            val lastResult = if (settingsLoaded)
                io.github.beacon.app.domain.policy.CleanupResultPresentation.compact(settings.lastResult)
            else ""
            SettingsFieldGroup(
                {
                    BeaconPreferenceToggle(
                        resources.getString(R.string.settings_cleanup_auto_toggle),
                        if (lastResult.isBlank()) "" else "上次清理 · $lastResult",
                        settings.automatic,
                        enabled = editable,
                    ) {
                        save(settings.copy(automatic = it))
                    }
                },
                {
                    BeaconDropdownPreference(
                        stringResource(R.string.storage_retention),
                        days.map {
                            if (it == 0) resources.getString(R.string.settings_cleanup_forever)
                            else resources.getString(R.string.settings_cleanup_days, it)
                        },
                        days.indexOf(policy.days),
                        enabled = editable,
                    ) {
                        save(settings.copy(policy = policy.copy(days = days[it])))
                    }
                },
                {
                    BeaconDropdownPreference(
                        stringResource(R.string.storage_max_messages),
                        limits.map { resources.getString(R.string.settings_cleanup_count, it) },
                        limits.indexOf(policy.maxMessages),
                        enabled = editable,
                    ) {
                        save(settings.copy(policy = policy.copy(maxMessages = limits[it])))
                    }
                },
                {
                    BeaconPreferenceToggle(
                        stringResource(R.string.storage_keep_unread),
                        "",
                        policy.keepUnread,
                        enabled = editable,
                    ) {
                        save(settings.copy(policy = policy.copy(keepUnread = it)))
                    }
                },
            )
            SettingsActions {
                SettingsTextAction(stringResource(R.string.storage_custom),
                    io.github.beacon.app.ui.icons.BeaconIcons.Tune, enabled = editable) { custom = true }
            }

        }

        SettingsGroup(stringResource(R.string.storage_preview_title), action = {
            BeaconRefreshAction(stringResource(R.string.storage_preview_refresh), state.runtimeConnected && !state.messageBusy,
                state.messageBusy, onClick = { actions.previewCleanup(policy) })
        }) {
            Column(Modifier.fillMaxWidth().padding(BeaconUiMetrics.CardInset),
                verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap12)) {
                val summary = when {
                    !state.runtimeConnected -> stringResource(R.string.settings_runtime_disconnected)
                    preview == null && (state.messageBusy || (!settingsLoaded && !loadFailed)) ->
                        stringResource(R.string.settings_data_loading)
                    preview == null -> stringResource(R.string.settings_preview_unavailable)
                    preview.planned <= 0 -> stringResource(R.string.settings_preview_empty)
                    else -> "本次清理 " + formatCount(preview.planned) + " 条消息"
                }
                BeaconText(summary, style = MaterialTheme.typography.titleMedium)
                if (preview != null && state.runtimeConnected) {
                    val details = buildList {
                        if (preview.eligible > 0 && preview.eligible != preview.planned.toLong())
                            add("可清理 " + formatCount(preview.eligible) + " 条")
                        if (preview.protected > 0) add("受保护 " + formatCount(preview.protected) + " 条")
                    }
                    if (details.isNotEmpty()) SettingsHint(details.joinToString(" · "))
                }
                if (state.runtimeConnected && preview != null && preview.planned > 0) {
                    BeaconButton(onClick = { confirmation = preview }, modifier = Modifier.fillMaxWidth(),
                        enabled = !state.messageBusy && state.cleanupPreviewFresh && !saving && settingsLoaded) {
                        BeaconText(stringResource(R.string.storage_clean_action))
                    }
                }
            }
        }

        SettingsGroup(stringResource(R.string.settings_danger_section_title)) {
            SettingsCommandRow(stringResource(R.string.settings_cleanup_all_title),
                icon = io.github.beacon.app.ui.icons.BeaconIcons.Delete,
                enabled = state.runtimeConnected && !state.messageBusy, danger = true,
                onClick = { clearAllStage = 1 })
        }
    }

    if (clearAllStage > 0)
        BeaconAlertDialog(
            onDismissRequest = { clearAllStage = 0 },
            title = {
                BeaconText(
                    if (clearAllStage == 1)
                        resources.getString(R.string.settings_cleanup_all_confirm)
                    else resources.getString(R.string.settings_cleanup_all_final)
                )
            },
            text = {
                BeaconText(
                    if (clearAllStage == 1)
                        resources.getString(R.string.settings_cleanup_all_warning)
                    else resources.getString(R.string.settings_cleanup_all_final_warning)
                )
            },
            confirmButton = {
                BeaconDangerButton(
                    onClick = {
                        if (clearAllStage == 1) clearAllStage = 2
                        else {
                            clearAllStage = 0
                            actions.clearAllMessages()
                        }
                    },
                    enabled = !state.messageBusy,
                ) {
                    BeaconText(
                        if (clearAllStage == 1)
                            resources.getString(R.string.settings_cleanup_all_continue)
                        else resources.getString(R.string.settings_cleanup_all_apply)
                    )
                }
            },
            dismissButton = {
                BeaconCancelButton(onClick = { clearAllStage = 0 })
            },
        )
    if (custom)
        CustomCleanupDialog(
            policy,
            state.messageBusy || saving || !settingsLoaded || !state.runtimeConnected,
            { custom = false },
            onSave = { value -> save(settings.copy(policy = value)) { custom = false } },
            operationError = if (saveFailed) state.status.text else "",
        )
    confirmation?.let { snapshot ->
        BeaconConfirmDialog(
            title = stringResource(R.string.storage_confirm_title),
            description = stringResource(R.string.storage_confirm_message, snapshot.planned),
            confirmText = stringResource(R.string.storage_clean_action),
            danger = false,
            enabled = !state.messageBusy && settingsLoaded && !saving && state.cleanupPreviewFresh && preview?.token == snapshot.token,
            onDismiss = { confirmation = null },
            onConfirm = {
                confirmation = null
                actions.applyCleanup(snapshot.token)
            },
        )
    }
}
