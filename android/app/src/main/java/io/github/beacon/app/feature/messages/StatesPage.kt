package io.github.beacon.app.feature.messages

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import io.github.beacon.app.data.repository.StateListRepository
import io.github.beacon.app.domain.model.AsyncPageState
import io.github.beacon.app.ui.components.*
import io.github.beacon.app.ui.icons.BeaconIcons
import io.github.beacon.app.widget.StateWidgetActivity
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import io.github.beacon.app.data.remote.topicSnapshot
import io.github.beacon.app.core.labelResource

@Composable
internal fun StatesFilterAction(showHidden: Boolean, onChange: (Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        BeaconActionIcon(BeaconIcons.Filter, "筛选数据", showBadge=showHidden) { open=true }
        BeaconDropdownMenu(open, { open=false }) {
            FilterOptions {
                FilterHeading("显示范围")
                listOf(false to "仅显示未隐藏主题", true to "包含已隐藏主题").forEach { (value, title) ->
                    FilterChoice(title, showHidden == value) {
                        onChange(value)
                        open = false
                    }
                }
            }
        }
    }
}

@Composable
internal fun StatesPage(
    modifier: Modifier=Modifier,
    busy: Boolean=false,
    connected: Boolean=true,
    showHidden: Boolean=false,
    onRefresh: ()->Unit={},
    scroll: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
    search: String = "",
    onClearSearch: () -> Unit = {},
    onClearHidden: (() -> Unit)? = null,
    topInset: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val context=LocalContext.current
    val repository=remember(context) { StateListRepository(context) }
    var rows by remember { mutableStateOf(emptyList<JSONObject>()) }
    var version by remember { mutableIntStateOf(0) }
    var loaded by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    io.github.beacon.app.widget.ObserveStateChanges { version++ }
    io.github.beacon.app.widget.ObserveStateDeadline(rows) { version++ }
    LaunchedEffect(showHidden,version) {
        loading=true
        failed=false
        try {
            rows=repository.load(showHidden)
            loaded=true
            failed=false
        } catch(cancelled: CancellationException) {
            throw cancelled
        } catch(_: Exception) {
            failed=true
        } finally {
            loading=false
        }
    }
    LaunchedEffect(refreshing,busy) {
        if(refreshing&&!busy) { version++;refreshing=false }
    }
    val pins = remember(context) { context.getSharedPreferences("topic_pins", 0) }
    var pinned by remember { mutableStateOf(pins.getStringSet("ids", emptySet()).orEmpty().toSet()) }
    fun identity(row: JSONObject) = row.optString("local_source") + ":" + row.optString("local_identity")
    val visible=remember(rows,search,pinned) {
        rows.sortedWith(compareByDescending<JSONObject> { identity(it) in pinned }.thenByDescending { it.optLong("accepted_at_ms") }).filter {
            search.isBlank() || listOf("title","topic_key","application_name").any { key -> it.optString(key).contains(search,true) }
        }
    }
    val resultScroll = rememberScopedListState("$showHidden:$search", scroll)
    SettingsRetryFeedback("数据加载失败",failed&&loaded,onRetry={version++})
    Column(modifier) {
        BeaconPullToRefresh(refreshing,{if(!busy){refreshing=true;onRefresh();version++}},Modifier.fillMaxWidth().weight(1f),enabled=connected, indicatorPadding=PaddingValues(top=topInset)) {
            PageStateHost(AsyncPageState.resolve(loaded,loading,failed,visible.isEmpty()),Modifier.fillMaxSize(),
                empty = {
                    Column(Modifier.fillMaxSize().padding(top = topInset).verticalScroll(rememberScrollState())) {
                        if (search.isNotBlank()) {
                            BeaconEmptyState(BeaconIcons.Search, "没有匹配的数据主题", "试试主题名称、标识或发送应用。") {
                                BeaconTextButton(onClick = onClearSearch) { BeaconText("清除搜索") }
                            }
                        } else BeaconEmptyState(BeaconIcons.Topics, "暂无数据主题", "在服务器管理中创建主题后，下拉同步最新数据。")
                    }
                },
                error={Column(Modifier.fillMaxSize().padding(top=topInset).verticalScroll(rememberScrollState()).padding(BeaconUiMetrics.PageInset)){SettingsHint("数据加载失败，请重试。");BeaconButton(onClick={version++}){BeaconText("重试")}}},
            ) {
                BeaconSettingsList(resultScroll,Modifier.fillMaxSize().testTag("states-list"),
                    contentPadding=PaddingValues(start=BeaconUiMetrics.PageInset,end=BeaconUiMetrics.PageInset,top=topInset + BeaconUiMetrics.Gap4,bottom=BeaconUiMetrics.PageBottomInset + io.github.beacon.app.ui.HomeClearance),
                    itemSpacing=BeaconUiMetrics.MessageCardGap,
                ) {
                    if (showHidden && onClearHidden != null) item(key = "visibility-filter") {
                        AppliedFilters(listOf(ActiveFilter("包含已隐藏主题", onClearHidden)), true)
                    }
                    items(visible,key={it.optString("local_source")+":"+it.optString("local_identity")}) { row ->
                        val id = identity(row)
                        StateListCard(row, id in pinned, {
                            pinned = if (id in pinned) pinned - id else pinned + id
                            pins.edit().putStringSet("ids", pinned).apply()
                        }) {
                            context.startActivity(Intent(context,StateWidgetActivity::class.java)
                                .putExtra("source",row.optString("local_source")).putExtra("identity",row.optString("local_identity")).putExtra("detail",true))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun StateListCard(row: JSONObject, pinned: Boolean = false, onPin: (() -> Unit)? = null, onOpen: () -> Unit) {
    val now = System.currentTimeMillis()
    val dataStatus = row.topicSnapshot().status(now)
    val status = androidx.compose.ui.res.stringResource(dataStatus.labelResource)
    val preview = remember(row.toString(), dataStatus) { topicListPreview(row, dataStatus) }
    val hasPreview = preview.summary.isNotBlank()
    var menu by remember { mutableStateOf(false) }
    val appName = row.optString("application_name")
    val time = row.optLong("accepted_at_ms").takeIf { it > 0 }?.let { formatMessageTime(it) }.orEmpty()
    BeaconFeedSurface(Modifier.fillMaxWidth().clip(beaconFeedShape()).clickable(onClick = onOpen)) {
        BeaconListCardColumn {
            Row(verticalAlignment = androidx.compose.ui.Alignment.Top) {
                BeaconText(row.optString("title").ifBlank { row.optString("topic_key") },
                    Modifier.weight(1f), style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = BeaconListText.TitleSize, lineHeight = BeaconListText.TitleLineHeight,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (onPin != null) FirstLineSlot(BeaconListText.TitleLineHeight) {
                    Box {
                        BeaconCardMoreAction("主题操作") { menu = true }
                        BeaconDropdownMenu(menu, { menu = false }) {
                            BeaconDropdownMenuItem({ BeaconText(if (pinned) "取消置顶" else "置顶") }) {
                                menu = false
                                onPin()
                            }
                        }
                    }
                }
            }
            val colors = MaterialTheme.colorScheme
            if (preview.metricValue != null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap8)) {
                    BeaconText(preview.metricValue, Modifier.testTag("state-preview").weight(1f, fill = false),
                        style = MaterialTheme.typography.titleLarge, color = colors.primary,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (preview.metricLabel.isNotBlank()) BeaconText(preview.metricLabel,
                        Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            } else if (hasPreview) {
                BeaconText(preview.summary, Modifier.testTag("state-preview"),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = BeaconListText.PreviewSize),
                    color = colors.onSurfaceVariant, maxLines = BeaconListText.PreviewLines,
                    overflow = TextOverflow.Ellipsis)
            }
            preview.progress?.let { progress ->
                LinearProgressIndicator(progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(BeaconUiMetrics.Gap4))
            }
            Row(Modifier.fillMaxWidth().padding(top = BeaconUiMetrics.Gap4),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap8)) {
                if (appName.isNotBlank()) SourceAvatar(appName, row.optString("application_id"), 20)
                BeaconText(listOf(appName, time).filter { it.isNotBlank() }.joinToString(" · "),
                    Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (pinned) MessageFilterTag("已置顶")
                MessageFilterTag(if(row.optBoolean("local_imported"))"离线数据"else status,
                    tone=if(row.optBoolean("local_imported")) BeaconTagTone.NEUTRAL else when(dataStatus) {
                        io.github.beacon.app.domain.model.DataStatus.ACTIVE -> BeaconTagTone.SUCCESS
                        io.github.beacon.app.domain.model.DataStatus.STALE -> BeaconTagTone.WARNING
                        else -> BeaconTagTone.NEUTRAL
                    })
            }
        }
    }
}
