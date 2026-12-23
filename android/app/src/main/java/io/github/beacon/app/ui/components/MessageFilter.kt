package io.github.beacon.app.ui.components

import androidx.compose.foundation.layout.*
import io.github.beacon.app.ui.BeaconUiState
import io.github.beacon.app.domain.model.RuntimeState
import io.github.beacon.app.ipc.RuntimeActions
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import io.github.beacon.app.domain.model.MessageReadFilter
import io.github.beacon.app.domain.model.MessageScope
import io.github.beacon.app.ui.icons.BeaconIcons

@Composable
internal fun MessageFilter(
    selected: MessageReadFilter, total: Long, unread: Long, enabled: Boolean,
    advanced: (@Composable (MessageReadFilter, () -> Unit) -> Unit)? = null,
    scoped: Boolean = false,
    onChange: (MessageReadFilter) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var draftRead by remember { mutableStateOf(selected) }
    var more by remember { mutableStateOf(false) }
    // The repository counts rows after applying the read filter.
    fun label(filter: MessageReadFilter, text: String, count: Long) =
        if (selected == MessageReadFilter.ALL || selected == filter) "$text · $count" else text
    val items = listOf(
        MessageReadFilter.ALL to label(MessageReadFilter.ALL, "全部", total),
        MessageReadFilter.UNREAD to label(MessageReadFilter.UNREAD, "未读", unread),
        MessageReadFilter.READ to label(MessageReadFilter.READ, "已读", (total - unread).coerceAtLeast(0)),
    )
    fun choose(filter: MessageReadFilter) {
        open = false
        if (selected != filter && enabled) onChange(filter)
    }
    Box {
        BeaconActionIcon(BeaconIcons.Filter, "筛选消息", enabled, scoped || selected != MessageReadFilter.ALL) { draftRead = selected; more = false; open = true }
        BeaconDropdownMenu(open, { open = false }) {
            FilterHeading("阅读状态")
            for ((filter, label) in items) FilterChoice(label, (if (more) draftRead else selected) == filter) {
                if (more) draftRead = filter else choose(filter)
            }
            if (advanced != null) {
                if (more) advanced(draftRead) { open = false }
                else BeaconDropdownMenuItem({
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        BeaconText("应用、分组与时间", Modifier.weight(1f))
                        androidx.compose.material3.Icon(BeaconIcons.Arrow, null, Modifier.size(BeaconUiMetrics.MessageCardActionIconSize))
                    }
                }) { more = true }
            }
        }
    }
}

@Composable
internal fun MessageScopeOptions(state: RuntimeState, ui: BeaconUiState, actions: RuntimeActions, read: MessageReadFilter, close: () -> Unit) {
    var scopes by remember { mutableStateOf(emptyList<MessageScope>()) }
    var offset by remember { mutableIntStateOf(0) }
    var retry by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(false) }
    LaunchedEffect(offset, retry, state.runtimeConnected) {
        if (!state.runtimeConnected) { loading = false; failed = true; return@LaunchedEffect }
        loading = true
        actions.messageScopes(offset) { page ->
            loading = false
            failed = page == null
            if (page != null) {
                scopes = scopes.take(offset) + page.take(MessageScope.PAGE_SIZE)
                hasMore = page.size > MessageScope.PAGE_SIZE
            }
        }
    }
    val apps = buildList<MessageScope> {
        if (ui.appId.isNotEmpty()) add(MessageScope(true, ui.appId, ui.appLabel))
        addAll(scopes.filter { it.application })
        state.messages.filter { it.applicationId.isNotBlank() }.forEach {
            add(MessageScope(true, it.applicationId, it.applicationName))
        }
    }.distinctBy { it.key }
    val groups = (listOf(ui.group) + scopes.filterNot { it.application }.map { it.key } +
        state.messages.map { it.group }).filter { it.isNotBlank() }.distinct()
    val names = apps.groupingBy { it.label }.eachCount()
    var app by remember { mutableStateOf(ui.appId) }
    var group by remember { mutableStateOf(ui.group) }
    var since by remember { mutableLongStateOf(ui.since) }
    val gap = Arrangement.spacedBy(BeaconUiMetrics.Gap8)
    @Composable fun options(title: String, content: @Composable FlowRowScope.() -> Unit) {
        Column(verticalArrangement = gap) {
            BeaconText(title, style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = gap, verticalArrangement = gap, content = content)
        }
    }
    Box(Modifier.padding(BeaconUiMetrics.Gap8)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap12)) {
            val count = listOf(since != 0L, app.isNotEmpty(), group.isNotEmpty()).count { it }
            if (count > 0) BeaconTextButton(onClick = { since = 0L; app = ""; group = "" }) {
                BeaconText("清除时间与来源（$count）")
            }
            options("接收时间") {
                val today = java.time.LocalDate.now()
                val zone = java.time.ZoneId.systemDefault()
                listOf(0 to "不限", 1 to "今天", 7 to "近 7 天", 30 to "近 30 天").forEach { (days, label) ->
                    val start = if (days == 0) 0L else today.minusDays(days.toLong() - 1).atStartOfDay(zone).toInstant().toEpochMilli()
                    FilterPill(label, since == start) { since = start }
                }
            }
            if (apps.isNotEmpty() || app.isNotEmpty()) {
                options("应用") {
                    FilterPill("全部", app.isEmpty()) { app = "" }
                    apps.forEach { m ->
                        val name = m.label
                        val label = if (name.isEmpty()) m.key.take(12)
                            else if ((names[name] ?: 0) > 1) "$name · ${m.key.takeLast(6)}" else name
                        FilterPill(label, app == m.key) { app = m.key }
                    }
                }
            }
            if (groups.isNotEmpty() || group.isNotEmpty()) {
                options("分组") {
                    (listOf("") + groups).forEach { name ->
                        FilterPill(name.ifEmpty { "全部" }, group == name) { group = name }
                    }
                }
            }
            when {
                loading -> SettingsHint("正在加载筛选项…")
                !state.runtimeConnected -> SettingsHint("接收服务未连接，仅显示当前列表选项")
                failed -> BeaconTextButton(onClick = { retry++ }) { BeaconText("重试加载筛选项") }
                hasMore -> BeaconTextButton(onClick = { loading = true; offset += MessageScope.PAGE_SIZE }) { BeaconText("加载更多选项") }
            }
            BeaconButton({
                ui.appId = app
                ui.appLabel = apps.find { it.key == app }?.label.orEmpty()
                ui.group = group
                ui.since = since
                ui.applyFilter(actions, ui.search, read)
                close()
            }, modifier = Modifier.fillMaxWidth(), enabled = !state.messageBusy) { BeaconText("应用筛选") }
        }
    }
}
