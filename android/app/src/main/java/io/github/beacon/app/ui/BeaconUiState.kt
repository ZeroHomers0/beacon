package io.github.beacon.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import io.github.beacon.app.R
import io.github.beacon.app.data.local.UiStyleStore
import io.github.beacon.app.domain.model.BeaconThemeMode
import io.github.beacon.app.domain.model.BeaconUiStyle
import io.github.beacon.app.domain.model.MessageKey
import io.github.beacon.app.domain.model.MessageReadFilter
import io.github.beacon.app.domain.model.ReceivePlan
import io.github.beacon.app.domain.model.RuntimeState
import io.github.beacon.app.feature.settings.ConnectionFormState
import io.github.beacon.app.ipc.RuntimeActions
import io.github.beacon.app.ui.components.SettingsScreen
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/**
 * Page state owned by [BeaconViewModel] instead of the composable.
 *
 * Fields the UI used to keep in `rememberSaveable` write through to [SavedStateHandle], so they
 * still survive process death. Transient dialog state stays ordinary Compose state. Appearance
 * settings are backed by [UiStyleStore] because they outlive the process on their own.
 */
class BeaconUiState(
    private val handle: SavedStateHandle,
    private val styleStore: UiStyleStore,
) {
    /** Page titles as resource ids; the composable that renders them resolves the text. */
    internal val detailOffsets = android.util.LruCache<MessageKey, Int>(24)
    val pages =
        listOf(
            R.string.ui_nav_messages_title,
            R.string.ui_nav_settings_title,
            R.string.ui_nav_states_title,
        )

    val storageSettings = io.github.beacon.app.feature.settings.StorageSettingsState()
    val connectionForm = ConnectionFormState()
    val receptionForm = io.github.beacon.app.feature.settings.ReceptionFormState()
    val notificationForm = io.github.beacon.app.feature.settings.NotificationFormState()
    var receiveModesOpen by mutableStateOf(false)
    fun selectReceiveMode(state: RuntimeState, actions: RuntimeActions,
        mode: io.github.beacon.app.domain.model.ReceiveMode) {
        if (!state.runtimeConnected || !state.receivePlanLoaded || state.messageBusy || savingSettings) return
        receiveModesOpen = false
        if (mode == receivePlan.mode) return
        val changeMode = {
            receptionForm.reset(state.pollingState.config, state.receivePlan.copy(mode = mode))
            actions.receivePlan(receivePlan.copy(mode = mode))
        }
        if (receptionForm.edited && receptionForm.differsFrom(state.pollingState.config, state.receivePlan))
            pendingNavigation = changeMode
        else changeMode()
    }
    var savingSettings by mutableStateOf(false)
    var pendingNavigation by mutableStateOf<(() -> Unit)?>(null)
    var shouldConfirmExit: (SettingsScreen) -> Boolean = { false }
    var discardDrafts: () -> Unit = {}

    fun requestNavigation(destination: SettingsScreen, action: () -> Unit) {
        if (savingSettings) return
        if (shouldConfirmExit(destination)) pendingNavigation = action else action()
    }

    fun discardAndContinue() {
        if (savingSettings) return
        val action = pendingNavigation
        pendingNavigation = null
        discardDrafts()
        action?.invoke()
    }

    val quietHoursForm = io.github.beacon.app.feature.settings.QuietHoursFormState()
    val updateState = io.github.beacon.app.feature.settings.UpdateCheckState()

    private val uiStyleState = mutableStateOf(styleStore.load())

    var uiStyle: BeaconUiStyle
        get() = uiStyleState.value
        set(value) {
            uiStyleState.value = value
            styleStore.save(value)
        }

    private val themeModeState = mutableStateOf(styleStore.loadMode())

    var themeMode: BeaconThemeMode
        get() = themeModeState.value
        set(value) {
            themeModeState.value = value
            styleStore.saveMode(value)
        }

    private val receivePlanState = mutableStateOf(ReceivePlan())
    var receivePlan: ReceivePlan
        get() = receivePlanState.value
        set(value) {
            receivePlanState.value = value
        }

    /** Last visible row of the message list, so a backgrounded process resumes where it was. */
    var readingKey: MessageKey?
        get() = handle.get<String>(READING_SERVER)?.let { server ->
            handle.get<String>(READING_ID)?.let { id -> MessageKey(server, id) }
        }
        set(value) {
            handle[READING_SERVER] = value?.server
            handle[READING_ID] = value?.id
        }
    // New arrivals are measured from the newest loaded row, independently of the row being read.
    var windowStart: MessageKey?
        get() = handle.get<String>("window_server")?.let { server ->
            handle.get<String>("window_id")?.let { MessageKey(server, it) }
        }
        set(value) {
            handle["window_server"] = value?.server
            handle["window_id"] = value?.id
        }
    var readingOffset: Int
        get() = handle.get<Int>(READING_OFFSET) ?: 0
        set(value) {
            handle[READING_OFFSET] = value
        }
    var restoreReadingPosition by mutableStateOf(false)

    private companion object {
        const val READING_SERVER = "reading_server"
        const val READING_ID = "reading_id"
        const val READING_OFFSET = "reading_offset"
    }

    init {
        handle["page"] = (handle.get<Int>("page") ?: 0).coerceIn(0, 2)
    }

    var page: Int by savedState(handle, "page", 0)
    private var searchText: String by savedState(handle, "search", "")
    var search: String
        get() = searchText
        set(value) {
            if (value != searchText) {
                readingKey = null
                readingOffset = 0
                restoreReadingPosition = false
            }
            searchText = value
        }
    var statesSearch by savedState(handle, "statesSearch", "")
    var settingsSearch by savedState(handle, "settingsSearch", "")
    var homeSearchVisible by mutableStateOf(false)
    var statesShowHidden: Boolean by savedState(handle, "statesShowHidden", false)
    var readFilter: MessageReadFilter by savedState(handle, "readFilter", MessageReadFilter.ALL)
    var selectionMode: Boolean by savedState(handle, "selectionMode", false)
    var selectedKeys: List<MessageKey> by savedState(handle, "selectedKeys", emptyList())
    var detailKey: MessageKey? by savedState(handle, "detailKey", null)
    var pendingNotification: MessageKey? by savedState(handle, "pendingNotification", null)
    var pendingDelete: List<MessageKey>? by savedState(handle, "pendingDelete", null)
    var selectionHint: String by savedState(handle, "selectionHint", "")
    var settingsScreen: SettingsScreen by savedState(handle, "settingsScreen", SettingsScreen.HOME)
    var settingsHistory: ArrayList<SettingsScreen> by
        savedState(handle, "settingsHistory", arrayListOf())
    var settingsNavigatingBack by mutableStateOf(false)
    val settingsBackTarget: SettingsScreen
        get() = settingsHistory.lastOrNull() ?: SettingsScreen.HOME

    fun navigateSettings(destination: SettingsScreen) {
        if (destination == settingsScreen) return
        requestNavigation(destination) {
            invalidateQuietHoursOnExit(destination)
            settingsNavigatingBack = destination == SettingsScreen.HOME
            settingsHistory =
                if (destination == SettingsScreen.HOME) arrayListOf()
                else ArrayList(settingsHistory + settingsScreen)
            settingsScreen = destination
        }
    }

    fun backSettings() {
        requestNavigation(settingsBackTarget) {
            settingsNavigatingBack = true
            invalidateQuietHoursOnExit(settingsBackTarget)
            settingsScreen = settingsBackTarget
            settingsHistory = ArrayList(settingsHistory.dropLast(1))
        }
    }

    fun finishNavigation(index: Int) {
        if (page == 1 && index == 1 && settingsScreen != SettingsScreen.HOME) backSettings()
        else
            requestNavigation(SettingsScreen.HOME) {
                invalidateQuietHoursOnExit(SettingsScreen.HOME)
                page = index
                settingsHistory = arrayListOf()
                settingsScreen = SettingsScreen.HOME
            }
    }

    private fun invalidateQuietHoursOnExit(destination: SettingsScreen) {
        val pages = setOf(SettingsScreen.NOTIFICATION_RULES, SettingsScreen.QUIET_HOURS)
        // Preserve the shared draft only within this editor. Re-entering from elsewhere rereads
        // the runtime, including policy changes made by importing a backup.
        if (settingsScreen in pages && destination !in pages) {
            quietHoursForm.invalidate()
            notificationForm.invalidate()
        }
    }

    var filtersOpen: Boolean by savedState(handle, "filtersOpen", false)

    init {
        if (pendingNotification == null && page == 0) pendingNotification = detailKey
    }

    fun closeDetail(actions: RuntimeActions) {
        detailKey = null
        pendingNotification = null
        actions.closeDetail()
    }

    var operationDetails by mutableStateOf<String?>(null)

    /**
     * Last text handed to the runtime, kept here so the debounce can tell "already submitted" from
     * "waiting for the reader" without racing the async [RuntimeState.messageQuery] echo.
     *
     * Both entry points (typing, and pressing enter) go through [applyFilter]; whoever gets there
     * first wins and the other sees nothing pending. It starts at the restored search so a process
     * death does not look like pending input and trigger a redundant read on every restore.
     */
    var appId: String by savedState(handle, "message_app", "")
    var appLabel: String by savedState(handle, "message_app_label", "")
    var group: String by savedState(handle, "message_group", "")
    var since: Long by savedState(handle, "message_since", 0L)
    var combineSources: Boolean by savedState(handle, "combine_sources", false)
    private var appliedScope = Triple(appId, group, since)
    private var appliedSearch: String = search
    private var appliedReadFilter = readFilter

    /** True while the text box holds text the runtime has not been asked for yet. */
    fun searchPending(): Boolean = search != appliedSearch || readFilter != appliedReadFilter || appliedScope != Triple(appId, group, since)

    fun applyFilter(
        actions: RuntimeActions,
        text: String,
        filter: MessageReadFilter,
    ) {
        selectedKeys = emptyList()
        selectionMode = false
        selectionHint = ""
        if (text != appliedSearch || filter != appliedReadFilter || appliedScope != Triple(appId, group, since)) {
            readingKey = null
            windowStart = null
            readingOffset = 0
            restoreReadingPosition = false
        }
        search = text
        readFilter = filter
        // loadPage ignores requests during an active read. Keep the new query pending for BeaconApp.
        if (actions.state.value.messageBusy) return
        appliedSearch = text
        appliedReadFilter = filter
        appliedScope = Triple(appId, group, since)
        actions.readFilteredMessages(actions.state.value.messageQuery.copy(search = text, readFilter = filter,
            appId = appId, group = group, since = since, before = Long.MAX_VALUE, anchor = null))
    }

    fun connectionDirty(runtime: RuntimeState): Boolean =
        connectionForm.connectionEdited &&
            (connectionForm.endpoint.trim() != runtime.configuredEndpoint ||
                connectionForm.bindingCode.isNotEmpty())

    fun navigate(actions: RuntimeActions, runtime: RuntimeState, index: Int) {
        closeDetail(actions)
        finishNavigation(index)
    }

    private class SavedStateProperty<T>(
        private val handle: SavedStateHandle,
        private val key: String,
        default: T,
    ) : ReadWriteProperty<Any?, T> {
        private val state = mutableStateOf(handle.get<T>(key) ?: default)

        override fun getValue(thisRef: Any?, property: KProperty<*>): T = state.value

        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            state.value = value
            handle[key] = value
        }
    }

    private fun <T> savedState(handle: SavedStateHandle, key: String, default: T) =
        SavedStateProperty(handle, key, default)
}
