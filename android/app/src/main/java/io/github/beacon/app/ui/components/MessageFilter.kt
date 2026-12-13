package io.github.beacon.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.glass.*
import io.github.beacon.app.domain.model.MessageReadFilter
import io.github.beacon.app.ui.icons.BeaconIcons

@Composable
internal fun MessageFilter(
    selected: MessageReadFilter, total: Long, unread: Long, enabled: Boolean,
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
    val button: @Composable () -> Unit = {
        BeaconActionIcon(BeaconIcons.Filter, "筛选消息", enabled, selected != MessageReadFilter.ALL) { open = true }
    }
    if (glassEnabled()) {
        var anchorBounds by remember { mutableStateOf(Rect.Zero) }
        val layer = LocalOverlayLayer.current
        Box(Modifier.onGloballyPositioned {
            anchorBounds = it.boundsInWindow()
        }) { button() }
        GlassMenuHost(open) { show ->
            GlassDropdownPopup(show, { open = false }, anchorBounds, layer,
                sizing = GlassPopupSizing(maxHeight = 360.dp)) {
                Column(Modifier.width(180.dp)) {
                    for ((filter, label) in items) {
                        BeaconDropdownMenuItem({ BeaconSelectableRow(label, selected == filter) }) { choose(filter) }
                    }
                }
            }
        }
        return
    }
    Box {
        button()
        BeaconDropdownMenu(open, { open = false }) {
            for ((filter, label) in items) {
                BeaconDropdownMenuItem({ BeaconSelectableRow(label, selected == filter) }) { choose(filter) }
            }
        }
    }
}
