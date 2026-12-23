package io.github.beacon.app.ui.components

import androidx.compose.foundation.layout.*
import io.github.beacon.app.ui.BeaconUiState
import io.github.beacon.app.domain.model.RuntimeState
import io.github.beacon.app.ipc.RuntimeActions
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.beacon.app.domain.model.MessageReadFilter
import io.github.beacon.app.ui.icons.BeaconIcons

@Composable
internal fun MessageFilter(
    selected: MessageReadFilter, total: Long, unread: Long, enabled: Boolean,
    onAdvanced: (() -> Unit)? = null,
    scoped: Boolean = false,
    onChange: (MessageReadFilter) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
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
        BeaconActionIcon(BeaconIcons.Filter, "筛选消息", enabled, scoped || selected != MessageReadFilter.ALL) { open = true }
        BeaconDropdownMenu(open, { open = false }) {
            FilterOptions {
                FilterHeading("阅读状态")
                for ((filter, label) in items) FilterChoice(label, selected == filter) { choose(filter) }
                if (onAdvanced != null) {
                    FilterHeading("更多条件")
                    BeaconDropdownMenuItem({
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            BeaconText("应用、分组与时间", Modifier.weight(1f), style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
                            androidx.compose.material3.Icon(BeaconIcons.Arrow, null, Modifier.size(20.dp))
                        }
                    }) { open = false; onAdvanced() }
                }
            }
        }
    }
}

@Composable
internal fun MessageScopeDialog(state: RuntimeState, ui: BeaconUiState, actions: RuntimeActions, close: () -> Unit) {
    val apps = remember(state.messages) { state.messages.filter { it.applicationId.isNotBlank() }.distinctBy { it.applicationId } }
    val groups = remember(state.messages) { state.messages.map { it.group }.filter { it.isNotBlank() }.distinct() }
    val names = remember(apps) { apps.groupingBy { it.applicationName }.eachCount() }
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
    BeaconAlertDialog(onDismissRequest = close, title = { BeaconText("筛选消息") }, text = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap12)) {
            val count = listOf(since != 0L, app.isNotEmpty(), group.isNotEmpty()).count { it }
            if (count > 0) BeaconTextButton(onClick = { since = 0L; app = ""; group = "" }) {
                BeaconText("重置筛选（$count）")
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
                options("当前列表中的应用") {
                    FilterPill("全部", app.isEmpty()) { app = "" }
                    apps.forEach { m ->
                        val name = m.applicationName
                        val label = if (name.isEmpty()) m.applicationId.take(12)
                            else if ((names[name] ?: 0) > 1) "$name · ${m.applicationId.takeLast(6)}" else name
                        FilterPill(label, app == m.applicationId) { app = m.applicationId }
                    }
                }
            }
            if (groups.isNotEmpty() || group.isNotEmpty()) {
                options("当前列表中的分组") {
                    (listOf("") + groups).forEach { name ->
                        FilterPill(name.ifEmpty { "全部" }, group == name) { group = name }
                    }
                }
            }
        }
    }, confirmButton = {
        BeaconButton({
            ui.appId = app
            ui.appLabel = apps.find { it.applicationId == app }?.applicationName.orEmpty()
            ui.group = group
            ui.since = since
            ui.applyFilter(actions, ui.search, ui.readFilter)
            close()
        }, enabled = !state.messageBusy) { BeaconText("应用") }
    }, dismissButton = { BeaconCancelButton(onClick = close) })
}
