@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package io.github.beacon.app.feature.messages

import androidx.compose.foundation.background
import io.github.beacon.app.ui.components.readingScroll
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import top.yukonga.miuix.kmp.blur.layerBackdrop
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.semantics.disabled
import androidx.compose.foundation.shape.CircleShape
import kotlin.math.roundToInt
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.beacon.app.R
import io.github.beacon.app.domain.model.MessageAction
import io.github.beacon.app.domain.model.MessageKey
import io.github.beacon.app.domain.model.MessageReadFilter
import io.github.beacon.app.domain.model.RuntimeState
import io.github.beacon.app.domain.policy.MessagePresentation
import io.github.beacon.app.ipc.RuntimeActions
import io.github.beacon.app.ui.components.ActiveFilter
import io.github.beacon.app.ui.components.AppliedFilters
import io.github.beacon.app.ui.components.BeaconEmptyState
import io.github.beacon.app.ui.components.BeaconMotion
import io.github.beacon.app.ui.components.BeaconPullToRefresh
import io.github.beacon.app.ui.components.beaconFilterChange
import io.github.beacon.app.ui.components.BeaconText
import io.github.beacon.app.ui.components.BeaconTextButton
import io.github.beacon.app.ui.components.BeaconUiMetrics
import io.github.beacon.app.ui.components.MessageItem
import io.github.beacon.app.ui.icons.BeaconIcons
import io.github.beacon.app.ui.homeActionDiameter
import io.github.beacon.app.ui.LocalHomeSearchBounds
import io.github.beacon.app.ui.components.glassEnabled
import io.github.beacon.app.ui.HomeGlassButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first

/**
 * Tag for the message list itself. Tests used to find it by the surrounding copy, which meant any
 * wording change silently broke them; the tag is layout-independent.
 */
const val MESSAGE_LIST_TAG = "message-list"

@Composable
fun MessagesPage(
    scroll: androidx.compose.foundation.lazy.LazyListState,
    modifier: Modifier,
    padding: PaddingValues,
    runtimeState: RuntimeState,
    actions: RuntimeActions,
    search: String,
    readFilter: MessageReadFilter,
    selectionMode: Boolean,
    selectedKeys: List<MessageKey>,
    selectionHint: String,
    scrollModifier: Modifier = Modifier,
    topInset: androidx.compose.ui.unit.Dp = 0.dp,
    onSearch: (String) -> Unit,
    onApplyFilter: (String, MessageReadFilter) -> Unit,
    onConnectionSettings: () -> Unit,
    onEnterSelection: (MessageKey) -> Unit,
    onSelectionChange: (List<MessageKey>) -> Unit,
    onSelectionHint: (String) -> Unit,
    onRequestDelete: (List<MessageKey>) -> Unit,
    onCopyText: (String, Boolean) -> Unit,
    ui: io.github.beacon.app.ui.BeaconUiState? = null,
    restore: MessagePositionRestore = MessagePositionRestore(null, 0, false),
    onRestored: () -> Unit = {},
    onReadingAnchor: (MessageKey?, Int) -> Unit = { _, _ -> },
) {
    val zone = java.time.ZoneId.systemDefault()
    val today = java.time.LocalDate.now(zone)
    // Retain the previous date/zone refresh on parent updates without invalidating the list
    // for every runtime change. Both values are immutable and the pair retains its identity.
    val calendar = remember(zone, today) { zone to today }
    MessagesContent(
        scroll, modifier, padding, rememberMessageListState(runtimeState), actions,
        search, readFilter, selectionMode, selectedKeys, selectionHint, scrollModifier,
        topInset, onSearch, onApplyFilter, onConnectionSettings,
        onEnterSelection, onSelectionChange, onSelectionHint, onRequestDelete, onCopyText, calendar,
        restore, onRestored, onReadingAnchor, ui,
    )
}

/** One-shot request to put the list back on the row the user was reading. */
data class MessagePositionRestore(
    val key: MessageKey?,
    val offset: Int,
    val requested: Boolean,
)

// The remembered projection keeps the same identity for heartbeat/diagnostic updates, so
// Compose can skip this entire subtree even while the surrounding toolbar updates.
@Composable
private fun MessagesContent(
    defaultScroll: androidx.compose.foundation.lazy.LazyListState,
    modifier: Modifier,
    padding: PaddingValues,
    source: MessageListState,
    actions: RuntimeActions,
    search: String,
    readFilter: MessageReadFilter,
    selectionMode: Boolean,
    selectedKeys: List<MessageKey>,
    selectionHint: String,
    scrollModifier: Modifier,
    topInset: androidx.compose.ui.unit.Dp,
    onSearch: (String) -> Unit,
    onApplyFilter: (String, MessageReadFilter) -> Unit,
    onConnectionSettings: () -> Unit,
    onEnterSelection: (MessageKey) -> Unit,
    onSelectionChange: (List<MessageKey>) -> Unit,
    onSelectionHint: (String) -> Unit,
    onRequestDelete: (List<MessageKey>) -> Unit,
    onCopyText: (String, Boolean) -> Unit,
    calendar: Pair<java.time.ZoneId, java.time.LocalDate>,
    restore: MessagePositionRestore,
    onRestored: () -> Unit,
    onReadingAnchor: (MessageKey?, Int) -> Unit,
    ui: io.github.beacon.app.ui.BeaconUiState?,
) {
    val query = source.messageQuery
    val filtered = query.search.isNotBlank() || query.appId.isNotBlank() || query.group.isNotBlank() ||
        query.since > 0 || query.readFilter != MessageReadFilter.ALL
    val runtimeState = source
    val scroll = io.github.beacon.app.ui.components.rememberScopedListState(
        query.toString(), defaultScroll)
    // `rememberScopedListState` may hand back a fresh state after the composition is rebuilt, so
    // the restore has to run on the state the list actually uses, not on the one the shell holds.
    val dates =
        remember(runtimeState.messages, calendar.first) {
            runtimeState.messages.map { MessagePresentation.receivedDate(it, calendar.first) }
        }
    LaunchedEffect(scroll, restore.requested, runtimeState.messages, runtimeState.messageBusy, runtimeState.messagesLoaded) {
        if (!restore.requested || runtimeState.messageBusy || !runtimeState.messagesLoaded) return@LaunchedEffect
        if (runtimeState.messages.isEmpty()) {
            onRestored()
            return@LaunchedEffect
        }
        if (scroll.layoutInfo.totalItemsCount == 0) {
            snapshotFlow { scroll.layoutInfo.totalItemsCount }.first { it > 0 }
        }
        val index = runtimeState.messages.indexOfFirst { MessageKey(it.server, it.id) == restore.key }
        if (index >= 0) {
            val leading = (if (selectionHint.isNotBlank()) 1 else 0) + (if (filtered) 1 else 0)
            val headers = (0..index).count { it == 0 || dates[it] != dates[it - 1] }
            scroll.scrollToItem(leading + index + headers, restore.offset)
        }
        onRestored()
    }
    val record by androidx.compose.runtime.rememberUpdatedState(onReadingAnchor)
    val head = runtimeState.messages.firstOrNull()?.let { MessageKey(it.server, it.id) }
    LaunchedEffect(scroll, restore.requested, head, runtimeState.anchoredHistory) {
        if (restore.requested || runtimeState.messages.isEmpty()) return@LaunchedEffect
        snapshotFlow {
            val visible = scroll.layoutInfo.visibleItemsInfo.firstOrNull { it.key is MessageKey && it.offset + it.size > 0 }
            if (scroll.layoutInfo.totalItemsCount == 0) null
            else if (!scroll.canScrollBackward && !runtimeState.anchoredHistory) null to 0
            else visible?.let { (it.key as MessageKey) to -it.offset }
        }.distinctUntilChanged().collect { anchor ->
            anchor?.let { record(it.first, it.second) }
        }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val focus = LocalFocusManager.current
    val layoutDirection = LocalLayoutDirection.current
    val busy = runtimeState.messageBusy
    val deep by remember(scroll) { derivedStateOf { scroll.firstVisibleItemIndex >= 10 } }
    val hasNewMessages = ui?.homeSearchVisible != true && !selectionMode && runtimeState.messages.isNotEmpty() &&
        (runtimeState.newMessageCount > 0 || scroll.canScrollBackward &&
            (deep || runtimeState.anchoredHistory || runtimeState.messagePageIndex > 0))
    val density = androidx.compose.ui.platform.LocalDensity.current
    val actionDiameter = homeActionDiameter()
    val searchBounds = LocalHomeSearchBounds.current
    var viewport by remember { mutableStateOf(Rect.Zero) }
    val entryBottom = if (searchBounds != null && viewport != Rect.Zero)
        with(density) { (viewport.bottom - searchBounds.top).toDp() } + BeaconUiMetrics.Gap12
    else padding.calculateBottomPadding() + BeaconUiMetrics.Gap12
    val headerHeight = padding.calculateTopPadding() + topInset
    val drawUnderHeader = topInset > 0.dp && io.github.beacon.app.ui.components.blurEnabled()
    var jumpToLatest by remember { mutableStateOf(false) }
    LaunchedEffect(jumpToLatest,busy,runtimeState.newMessageCount,runtimeState.messageLoadFailed) {
        if(jumpToLatest && !busy) {
            if(!runtimeState.messageLoadFailed && runtimeState.newMessageCount==0L) {
                scroll.scrollToItem(0)
                jumpToLatest=false
            } else if(runtimeState.messageLoadFailed)jumpToLatest=false
        }
    }
    LaunchedEffect(scroll,actions) {
        snapshotFlow { scroll.firstVisibleItemIndex>0 || scroll.firstVisibleItemScrollOffset>0 }
            .distinctUntilChanged().collect(actions::setMessageReading)
    }
    DisposableEffect(actions) { onDispose { actions.setMessageReading(false) } }
    val applied = runtimeState.messageQuery
    val pageState = io.github.beacon.app.domain.model.AsyncPageState.resolve(
        loaded = runtimeState.messagesLoaded || runtimeState.messages.isNotEmpty(),
        loading = runtimeState.messageBusy || (!runtimeState.messagesLoaded && !runtimeState.messageLoadFailed),
        failed = runtimeState.messageLoadFailed,
        empty = runtimeState.messages.isEmpty(),
    )
    val awaitingMessages = pageState == io.github.beacon.app.domain.model.AsyncPageState.INITIAL_LOADING
    var showLoading by remember { mutableStateOf(false) }
    LaunchedEffect(awaitingMessages, busy, runtimeState.runtimeConnected) {
        showLoading = false
        if ((awaitingMessages && runtimeState.runtimeConnected) || busy) {
            delay(400)
            showLoading = true
        }
    }
    // `onSelection` runs outside a composable scope, so the hint is resolved here.
    val shareFailureHint = stringResource(R.string.message_share_failed)
    val maxSelectionHint = stringResource(R.string.msg_max_selection_hint)
    var refreshing by remember { mutableStateOf(false) }
    LaunchedEffect(refreshing, busy) {
        if (refreshing && !busy) {
            delay(200)
            refreshing = false
        }
    }
    val nearEnd by remember(scroll) {
        derivedStateOf {
            scroll.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let {
                it >= scroll.layoutInfo.totalItemsCount - 3
            } == true
        }
    }
    LaunchedEffect(
        nearEnd,
        runtimeState.nextMessageCursor,
        busy,
        runtimeState.messageLoadFailed,
        selectionMode,
    ) {
        if (
            nearEnd &&
                !busy &&
                !runtimeState.messageLoadFailed &&
                !selectionMode &&
                runtimeState.nextMessageCursor != null &&
                runtimeState.messages.isNotEmpty()
        )
            actions.nextMessages()
    }
    Box(modifier) {
        BeaconPullToRefresh(
            refreshing,
            {
                if (!busy) {
                    refreshing = true
                    actions.readMessages(showStatus = false)
                }
            },
            Modifier.fillMaxSize(),
            indicatorPadding = PaddingValues(top = headerHeight),
        ) {
            Box(Modifier.fillMaxSize().onGloballyPositioned { viewport = it.boundsInRoot() }) {
                val arrivalsLayer = if (hasNewMessages && io.github.beacon.app.ui.components.blurEnabled())
                    top.yukonga.miuix.kmp.blur.rememberLayerBackdrop(backgroundColor = MaterialTheme.colorScheme.background)
                else null
                LazyColumn(
                    state = scroll,
                    modifier =
                        Modifier.fillMaxSize().then(scrollModifier).beaconFilterChange(applied.readFilter.ordinal)
                            .then(if (arrivalsLayer != null) Modifier.layerBackdrop(arrivalsLayer) else Modifier)
                            .testTag(MESSAGE_LIST_TAG)
                            .padding(top = if (drawUnderHeader) 0.dp else headerHeight).readingScroll(scroll),
                    contentPadding =
                        PaddingValues(
                            start = padding.calculateStartPadding(layoutDirection),
                            end = padding.calculateEndPadding(layoutDirection),
                            top = (if (drawUnderHeader) headerHeight else 0.dp) + BeaconUiMetrics.Gap4,
                            bottom = if (hasNewMessages) entryBottom + actionDiameter + BeaconUiMetrics.Gap16
                                else padding.calculateBottomPadding(),
                        ),
                    verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.MessageCardGap),
                ) {
                    if (filtered) item(key = "result-count") {
                        val conditions = buildList {
                            if (ui != null) {
                                fun condition(label: String, change: () -> Unit) {
                                    add(ActiveFilter(label) {
                                        change()
                                        ui.applyFilter(actions, ui.search, ui.readFilter)
                                    })
                                }
                                if (query.readFilter != MessageReadFilter.ALL)
                                    condition(if (query.readFilter == MessageReadFilter.READ) "已读" else "未读") {
                                        ui.readFilter = MessageReadFilter.ALL
                                    }
                                if (query.appId.isNotEmpty()) condition("应用 · " + ui.appLabel.ifBlank { query.appId.take(12) }) {
                                    ui.appId = ""
                                    ui.appLabel = ""
                                }
                                if (query.group.isNotEmpty()) condition("分组 · " + query.group) { ui.group = "" }
                                if (query.since > 0) {
                                    val start = java.time.Instant.ofEpochMilli(query.since).atZone(calendar.first).toLocalDate()
                                    val label = when (start) {
                                        calendar.second -> "今天"
                                        calendar.second.minusDays(6) -> "近 7 天"
                                        calendar.second.minusDays(29) -> "近 30 天"
                                        else -> "$start 起"
                                    }
                                    condition(label) { ui.since = 0 }
                                }
                            }
                        }
                        AppliedFilters(conditions, !busy && !selectionMode, "匹配 ${runtimeState.messageTotal} 条消息") {
                            if (ui != null) {
                                ui.appId = ""
                                ui.appLabel = ""
                                ui.group = ""
                                ui.since = 0
                                ui.applyFilter(actions, ui.search, MessageReadFilter.ALL)
                            }
                        }
                    }
                    if (selectionHint.isNotBlank())
                        item(key = "selection-hint", contentType = "hint") {
                            io.github.beacon.app.ui.components.SettingsNotice(selectionHint)
                        }
                    if (runtimeState.messages.isEmpty())
                        item(key = "empty", contentType = "empty") {
                            // One key per visual state: loading, failure, and empty now fade into
                            // each other instead of swapping content inside a single item.
                            val emptyKey =
                                when {
                                    awaitingMessages && showLoading -> "loading"
                                    pageState ==
                                        io.github.beacon.app.domain.model.AsyncPageState
                                            .INITIAL_ERROR ||
                                        pageState ==
                                            io.github.beacon.app.domain.model.AsyncPageState
                                                .REFRESH_ERROR -> "failed"
                                    awaitingMessages ||
                                        pageState ==
                                            io.github.beacon.app.domain.model.AsyncPageState.IDLE -> "idle"
                                    else -> "empty"
                                }
                            Crossfade(
                                targetState = emptyKey,
                                animationSpec = tween(BeaconMotion.StandardMs),
                                label = "message-empty-state",
                            ) { key ->
                                when (key) {
                                    "loading" -> Column(verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.MessageCardGap)) {
                                        repeat(3) {
                                            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow,
                                                MaterialTheme.shapes.large).padding(BeaconUiMetrics.CardInset),
                                                verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap12)) {
                                                for (fraction in listOf(.5f, .9f, .3f))
                                                    Spacer(Modifier.fillMaxWidth(fraction).height(BeaconUiMetrics.Gap12)
                                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.small))
                                            }
                                        }
                                        BeaconEmptyState(
                                            BeaconIcons.Messages,
                                            stringResource(R.string.msg_loading),
                                            stringResource(R.string.msg_loading_local_list),
                                            loading = true,
                                        )
                                    }

                                    "failed" ->
                                        BeaconEmptyState(
                                            BeaconIcons.Warning,
                                            stringResource(R.string.ui_list_load_failed),
                                            stringResource(R.string.ui_list_load_failed_hint),
                                        ) {
                                            BeaconTextButton(onClick = { actions.readMessages() }) {
                                                BeaconText(stringResource(R.string.action_retry))
                                            }
                                        }

                                    "idle" -> Unit

                                    else -> {
                                        val filtered =
                                            filtered || search.isNotBlank() ||
                                                readFilter != MessageReadFilter.ALL ||
                                                runtimeState.messageQuery.serverId.isNotBlank()
                                        val unconfigured = runtimeState.configuredEndpoint.isBlank()
                                        BeaconEmptyState(
                                            BeaconIcons.Messages,
                                            stringResource(
                                                when {
                                                    filtered -> R.string.msg_empty_no_match
                                                    unconfigured -> R.string.msg_empty_unconfigured
                                                    else -> R.string.msg_empty_no_messages
                                                }
                                            ),
                                            stringResource(
                                                when {
                                                    filtered -> R.string.msg_empty_filter_hint
                                                    unconfigured ->
                                                        R.string.msg_empty_unconfigured_hint
                                                    else -> R.string.msg_empty_no_messages_hint
                                                }
                                            ),
                                        ) {
                                            if (search.isNotBlank() && readFilter != MessageReadFilter.ALL) {
                                                BeaconTextButton(onClick = { onApplyFilter("", readFilter) }) {
                                                    BeaconText("清除关键词")
                                                }
                                            }
                                            BeaconTextButton(onClick = {
                                                when {
                                                    filtered -> {
                                                        ui?.let { it.appId = ""; it.appLabel = ""; it.group = ""; it.since = 0 }
                                                        onApplyFilter("", MessageReadFilter.ALL)
                                                    }
                                                    unconfigured -> onConnectionSettings()
                                                    else -> actions.transport()
                                                }
                                            }) {
                                                BeaconText(
                                                    stringResource(
                                                        when {
                                                            filtered -> R.string.msg_clear_filters_action
                                                            unconfigured ->
                                                                R.string.ui_v2_server_config_title
                                                            else -> R.string.action_sync_now
                                                        }
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    runtimeState.messages.forEachIndexed { index, message ->
                        val date = dates[index]
                        if (index == 0 || date != dates[index - 1]) {
                            val dateKey = "date.${message.server.length}:${message.server}${message.id}"
                            item(key = dateKey, contentType = "date") {
                                BeaconText(
                                    when (date) {
                                        null -> stringResource(R.string.message_unknown_date)
                                        calendar.second -> "今天"
                                        calendar.second.minusDays(1) -> "昨天"
                                        else -> if (date.isAfter(calendar.second.minusDays(7)) && date.isBefore(calendar.second))
                                            date.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.CHINA)
                                            else date.toString()
                                    },
                                    Modifier.fillMaxWidth().padding(BeaconUiMetrics.Gap4)
                                        .semantics { heading() },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        item(key = MessageKey(message.server, message.id), contentType = "message") {
                            val key = MessageKey(message.server, message.id)
                            MessageItem(
                                message,
                                selectionMode,
                                key in selectedKeys,
                                highlight = applied.search,
                                // Arriving, read and selection changes settle into place instead of
                                // snapping, which is what made a synced batch look like a redraw.
                                modifier = Modifier.animateItem(placementSpec = null),
                                onSelect = { checked ->
                                    if (!checked) onSelectionChange(selectedKeys - key)
                                    else if (selectedKeys.size < 100) {
                                        onSelectionChange((selectedKeys + key).distinct())
                                        onSelectionHint("")
                                    } else onSelectionHint(maxSelectionHint)
                                },
                                onCopy = { body ->
                                    if (body)
                                        actions.loadDetail(message) { full ->
                                            onCopyText(full.body, true)
                                        }
                                    else onCopyText(message.title, false)
                                },
                                onDelete = { onRequestDelete(listOf(key)) },
                                busy = busy,
                                onOpen = { actions.loadDetail(message) },
                                onShare = {
                                    actions.loadDetail(message) { full ->
                                        runCatching { shareMessage(context, full) }
                                            .onFailure { onSelectionHint(shareFailureHint) }
                                    }
                                },
                                onRemind = { actions.remindMessage(key) },
                                onFilterGroup = {
                                    if (ui != null) {
                                        ui.group = message.group
                                        ui.applyFilter(actions, ui.search, readFilter)
                                        return@MessageItem
                                    }
                                    val value = "group:${message.group}"
                                    onSearch(value)
                                    onApplyFilter(value, readFilter)
                                },
                                onFilterApplication = {
                                    if (ui != null) {
                                        ui.appId = message.applicationId; ui.appLabel = message.applicationName
                                        ui.applyFilter(actions, ui.search, readFilter)
                                        return@MessageItem
                                    }
                                    val value = "app:${message.applicationId}"
                                    onSearch(value)
                                    onApplyFilter(value, readFilter)
                                },
                                onLongPress = { onEnterSelection(key) },
                                onToggleRead = {
                                    actions.manageMessages(
                                        if (message.isRead) MessageAction.MARK_UNREAD
                                        else MessageAction.MARK_READ,
                                        listOf(key),
                                        preservePage = true,
                                    )
                                },
                            )
                        }
                    }
                    item(key = "history-loading", contentType = "loading") {
                        Box(
                            Modifier.fillMaxWidth().padding(BeaconUiMetrics.SectionGap),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (runtimeState.dataBusy && runtimeState.messages.isNotEmpty())
                                CircularProgressIndicator(Modifier.size(BeaconUiMetrics.IconMedium), strokeWidth = 2.dp)
                            else if (runtimeState.nextMessageCursor != null)
                                BeaconTextButton(enabled = !busy, onClick = actions::nextMessages) {
                                    BeaconText(
                                        if (runtimeState.messageLoadFailed)
                                            stringResource(R.string.msg_history_retry)
                                        else stringResource(R.string.msg_history_more)
                                    )
                                }
                            else if (runtimeState.messages.isNotEmpty())
                                BeaconText(
                                    stringResource(R.string.msg_history_exhausted),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                        }
                    }
                }
                if (hasNewMessages) {
                    val count = runtimeState.newMessageCount
                    val label = if (count > 0) stringResource(R.string.msg_new_arrivals, count) else "回到最新"
                    val jump = {
                        focus.clearFocus()
                        jumpToLatest = true
                        actions.readMessages(showStatus = false)
                    }
                    val button = Modifier.testTag("message-new-arrivals").size(actionDiameter)
                    val arrow: @Composable () -> Unit = {
                        Icon(BeaconIcons.Arrow, label, Modifier.rotate(-90f))
                    }
                    Box(Modifier.align(Alignment.BottomCenter).padding(bottom = entryBottom)
                        .absoluteOffset {
                            val center = searchBounds?.center?.x
                            val dx = if (center != null && viewport != Rect.Zero)
                                center - viewport.center.x
                            else (viewport.width - actionDiameter.toPx()) / 2 - BeaconUiMetrics.PageInset.toPx()
                            IntOffset(dx.roundToInt(), 0)
                        }) {
                        when {
                            glassEnabled() -> HomeGlassButton(
                                onClick = { if (!busy) jump() },
                                modifier = button.semantics { if (busy) disabled() },
                                backdrop = arrivalsLayer,
                            ) {
                                androidx.compose.runtime.CompositionLocalProvider(
                                    androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface.copy(alpha = if (busy) .38f else 1f),
                                    content = arrow,
                                )
                            }
                            busy -> Surface(button.semantics(mergeDescendants = true) { disabled() },
                                shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .38f)) {
                                Box(contentAlignment = Alignment.Center) { arrow() }
                            }
                            else -> FloatingActionButton(jump, button, shape = CircleShape, content = arrow)
                        }
                        if (count > 0) Badge(Modifier.align(Alignment.TopEnd)) {
                            Text(if (count > 99) "99+" else count.toString())
                        }
                    }
                }
            }
        }

    }
}
