@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package io.github.beacon.app.feature.messages

import androidx.compose.foundation.layout.*
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import io.github.beacon.app.R
import io.github.beacon.app.domain.model.IncomingMessage
import io.github.beacon.app.domain.model.MessageKey
import io.github.beacon.app.ui.components.*
import io.github.beacon.app.ui.icons.BeaconIcons
import java.time.ZoneId

internal fun detailTime(
    time: Long,
    missing: String,
    zone: ZoneId = ZoneId.systemDefault(),
): String =
    if (time <= 0) missing
    else
        io.github.beacon.app.domain.policy.DisplayTime.format(time, zone)

internal val LocalArticleTitle = compositionLocalOf<String?> { null }

@Composable
fun MessageDetailScreen(
    message: IncomingMessage,
    modifier: Modifier,
    onCopy: (Boolean) -> Unit,
    onDelete: () -> Unit,
    busy: Boolean,
    onToggleRead: () -> Unit,
    onShare: (() -> Unit)? = null,
    onRemind: (() -> Unit)? = null,
    offsets: android.util.LruCache<MessageKey, Int>? = null,
    topBar: @Composable (@Composable () -> Unit) -> Unit = { menu ->
        BeaconTopBar(LocalArticleTitle.current ?: stringResource(R.string.ui_message_detail_title), compact = true,
            behavior = rememberBeaconBarBehavior(), navigationIcon = {}, actions = { menu() })
    },
) {
    key(MessageKey(message.server, message.id)) {
        var raw by rememberSaveable { mutableStateOf(false) }
        var rawInfo by rememberSaveable { mutableStateOf(false) }
        var menu by remember { mutableStateOf(false) }
        var muteApplication by rememberSaveable { mutableStateOf(false) }
        var shareFailed by remember { mutableStateOf(false) }
        if(muteApplication&&message.applicationId.isNotBlank())io.github.beacon.app.feature.settings.TemporaryMuteDialog(
            io.github.beacon.app.domain.model.MuteScope(io.github.beacon.app.domain.model.MuteKind.APPLICATION,message.server,message.applicationId),
            stringResource(R.string.mute_application)){muteApplication=false}
        val missing = stringResource(R.string.msg_detail_not_provided_label)
        val menuContent: @Composable () -> Unit = {
            Box {
                BeaconIconButton(
                    enabled = !busy,
                    modifier = Modifier.size(BeaconUiMetrics.ControlMinHeight),
                    onClick = { menu = true },
                ) {
                    Icon(
                        BeaconIcons.More,
                        stringResource(R.string.msg_detail_more_action),
                        Modifier.size(BeaconUiMetrics.IconMedium),
                        tint =
                            MaterialTheme.colorScheme.onSurface.copy(
                                alpha = if (busy) 0.38f else 1f
                            ),
                    )
                }
                BeaconDropdownMenu(menu && !busy, { menu = false }) {
                    if (message.body.isNotBlank()) BeaconDropdownMenuItem({
                        BeaconText(stringResource(if (raw) R.string.detail_view_rendered else R.string.detail_view_source))
                    }) { menu = false; raw = !raw }
                    if(message.applicationId.isNotBlank())BeaconDropdownMenuItem(
                        {BeaconText(stringResource(R.string.mute_application))}){menu=false;muteApplication=true}
                    MessageMenuItems(
                        message.isRead,
                        onToggleRead = {
                            menu = false
                            onToggleRead()
                        },
                        onCopy = { body ->
                            menu = false
                            onCopy(body)
                        },
                        onShare =
                            onShare?.let { action ->
                                {
                                    menu = false
                                    shareFailed =
                                        runCatching { action() }.isFailure
                                }
                            },
                        onRemind =
                            onRemind?.let { action ->
                                {
                                    menu = false
                                    action()
                                }
                            },
                        onDelete = {
                            menu = false
                            onDelete()
                        },
                    )
                }
            }
        }
        Box(modifier) {
            var collapsed by remember { mutableStateOf(false) }
            val title = message.title.ifBlank { stringResource(R.string.msg_untitled_message) }
            val barkUrl = remember(message.bark) {
                runCatching { org.json.JSONObject(message.bark).optString("url") }.getOrDefault("")
            }
            BeaconScaffold(glassHeader = true, topBar = {
                CompositionLocalProvider(LocalArticleTitle provides title.takeIf { collapsed }) {
                    topBar(menuContent)
                }
            }, bottomBar = {
                MessageActionsPanel(message.actions, barkUrl, grouped = false)
            }) { contentInsets ->
                val readingKey = MessageKey(message.server, message.id)
                val reading = rememberScrollState(offsets?.get(readingKey) ?: 0)
                DisposableEffect(readingKey, reading) {
                    onDispose { offsets?.put(readingKey, reading.value) }
                }
                val scope = rememberCoroutineScope()
                val longArticle by remember { derivedStateOf {
                    reading.viewportSize > 0 && reading.maxValue > reading.viewportSize && reading.value > 0
                } }
                val barBottom = with(LocalDensity.current) { contentInsets.calculateTopPadding().toPx() }
                Column(
                    Modifier.fillMaxSize().readingScroll(reading).verticalScroll(reading).padding(contentInsets),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        Modifier.widthIn(max = BeaconDetailText.MaxWidth).fillMaxWidth()
                            .padding(horizontal = BeaconDetailText.PageInset,
                                vertical = BeaconUiMetrics.Gap12)
                            .padding(bottom = BeaconDetailText.PageBottom - BeaconUiMetrics.Gap12),
                        verticalArrangement = Arrangement.spacedBy(if (message.body.length < 100) BeaconUiMetrics.Gap12 else BeaconDetailText.SectionGap),
                    ) {
                        Column(
                            Modifier.fillMaxWidth().testTag("message-detail-header"),
                            verticalArrangement = Arrangement.spacedBy(BeaconDetailText.ParagraphGap),
                        ) {
                            SelectionContainer {
                                BeaconText(title,
                                    modifier = Modifier.onGloballyPositioned {
                                        collapsed = it.positionInRoot().y + it.size.height <= barBottom
                                    },
                                    style = MaterialTheme.typography.headlineSmall.copy(
                                        fontSize = BeaconDetailText.TitleSize,
                                        lineHeight = BeaconDetailText.TitleLineHeight,
                                        fontWeight = FontWeight.SemiBold))
                            }
                            if (message.subtitle.isNotBlank()) SelectionContainer {
                                BeaconText(message.subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = BeaconDetailText.SubtitleSize,
                                        lineHeight = BeaconDetailText.SubtitleLineHeight))
                            }
                        }
                        ArticleSource(message, rawInfo) { rawInfo = !rawInfo }
                        AnimatedVisibility(rawInfo) { ArticleInfoCard(message, missing) }
                        val code = remember(message.title, message.body) { verificationCode(message.title, message.body) }
                        if (!raw && code != null) ArticleCode(code)
                        val hasBlocks = remember(message.structuredBlocks) {
                            runCatching { org.json.JSONArray(message.structuredBlocks).length() > 0 }.getOrDefault(false)
                        }
                        if (message.body.isNotBlank() || !hasBlocks) Column(
                            Modifier.fillMaxWidth().testTag("message-detail-body"),
                        ) {
                            if (!raw && remember(message.body) { isJsonDocument(message.body) }) ArticleJson(message.body) { onCopy(true) }
                            else if (raw || code == null || message.body.trim() != code) {
                                val plain = !raw && code != null && !message.body.contains("http") && !message.body.contains("`")
                                MessageMarkdownBody(if (plain) message.body.replace(Regex("(?<![0-9])$code(?![0-9])"), "••••") else message.body, raw)
                            }
                        }
                        if (hasBlocks) BeaconCard(Modifier.fillMaxWidth().testTag("message-detail-data"),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                            Column(Modifier.padding(BeaconUiMetrics.CardInset)) {
                                StructuredBlocksPanel(message.structuredBlocks)
                            }
                        }
                        val hasMedia = remember(message.bark) {
                            runCatching { org.json.JSONObject(message.bark) }.getOrNull()?.let {
                                it.optString("image").isNotBlank() || it.optString("icon").isNotBlank()
                            } == true
                        }
                        if (hasMedia) {
                            MessageMediaPanel(message.bark)
                        }
                        if (shareFailed) BeaconFailureDialog(stringResource(R.string.message_share_failed)) { shareFailed = false }
                    }
                }
                if (longArticle) Box(Modifier.fillMaxSize().padding(contentInsets)) {
                    LinearProgressIndicator(progress = { reading.value.toFloat() / reading.maxValue.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter))
                    val showTop by remember { derivedStateOf { reading.value > reading.viewportSize } }
                    if (showTop) SmallFloatingActionButton(
                        { scope.launch { reading.animateScrollTo(0) } },
                        Modifier.align(Alignment.BottomEnd).padding(BeaconUiMetrics.PageInset),
                    ) { Icon(BeaconIcons.Arrow, "回到顶部", Modifier.rotate(-90f)) }
                }
            }
        }
    }
}

/** Full delivery metadata, collapsed by default at the end of the article. */
@Composable
private fun ArticleInfoCard(message: IncomingMessage, missing: String) {
    BeaconCard(
        Modifier.fillMaxWidth().testTag("message-detail-raw-content"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            Modifier.padding(BeaconUiMetrics.CardInset),
            verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.SectionGap),
        ) {
            if (message.group.isNotBlank()) DiagnosticRow(stringResource(R.string.detail_group), message.group)
            var help by remember { mutableStateOf(false) }
            BeaconTextButton({ help = !help }) { BeaconText(if (help) "收起说明" else "时间与提醒说明") }
            if (help) {
                SettingsHint(stringResource(R.string.msg_detail_reminder_hint))
                SettingsHint(stringResource(R.string.msg_detail_timezone_hint))
            }
            SettingsFieldGroup(
                {
                    DiagnosticRow(stringResource(R.string.ui_v2_priority), message.priority.toString())
                },
                {
                    DiagnosticRow(stringResource(R.string.ui_v2_read_state),
                        stringResource(if (message.isRead) R.string.msg_read_label else R.string.msg_unread_label))
                },
                {
                    DiagnosticRow(stringResource(R.string.ui_v2_expiry), detailTime(message.expiresAtMs, missing))
                },
                {
                    DiagnosticRow(
                        stringResource(R.string.msg_detail_reminder_state_label),
                        stringResource(
                            if (message.reminderPending) R.string.msg_detail_reminder_pending
                            else R.string.msg_detail_reminder_none
                        ),
                    )
                },
                {
                    DiagnosticRow(
                        stringResource(R.string.msg_detail_sent_time_label),
                        detailTime(message.createdAtMs, missing),
                    )
                },
                {
                    DiagnosticRow(
                        stringResource(R.string.msg_detail_received_time_label),
                        detailTime(message.receivedAtMs, missing),
                    )
                },
            )
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap8)) {
                    CopyField("消息 ID", message.id)
                    CopyField("服务器标识", message.server)
                }
            }
        }
    }
}
