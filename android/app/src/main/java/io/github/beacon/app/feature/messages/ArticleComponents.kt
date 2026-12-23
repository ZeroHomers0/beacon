package io.github.beacon.app.feature.messages

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import io.github.beacon.app.ui.components.miuix
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.beacon.app.R
import io.github.beacon.app.domain.model.IncomingMessage
import io.github.beacon.app.ui.components.*
import io.github.beacon.app.ui.icons.BeaconIcons
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
private fun articleTime(time: Long, sent: Boolean): String {
    val date = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
    val today = LocalDate.now()
    val day = when (date.toLocalDate()) {
        today -> stringResource(R.string.detail_today)
        today.minusDays(1) -> stringResource(R.string.detail_yesterday)
        else -> date.toLocalDate().toString()
    }
    val clock = date.format(DateTimeFormatter.ofPattern("HH:mm"))
    return stringResource(if (sent) R.string.detail_sent else R.string.detail_received, "$day $clock")
}

@Composable
internal fun ArticleSource(message: IncomingMessage, expanded: Boolean, toggle: () -> Unit) {
    val source = message.applicationName.trim().ifBlank {
        if (message.applicationId.isNotBlank()) stringResource(R.string.message_application_short, message.applicationId.take(8))
        else stringResource(R.string.msg_detail_raw_heading)
    }
    val timestamp = message.createdAtMs.takeIf { it > 0 } ?: message.receivedAtMs
    val angle by animateFloatAsState(if (expanded) 270f else 90f, label = "article disclosure")
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().testTag("message-detail-raw-header")
        .clip(if (miuix()) RoundedCornerShape(16.dp) else MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = toggle)
        .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap12)) {
        SourceAvatar(source, message.applicationId, 36)
        Column(Modifier.weight(1f)) {
            BeaconText(source, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (timestamp > 0) BeaconText(articleTime(timestamp, message.createdAtMs > 0),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = BeaconDetailText.MetadataSize,
                    lineHeight = BeaconDetailText.MetadataLineHeight), color = colors.onSurfaceVariant)
        }
        Icon(BeaconIcons.Arrow, stringResource(if (expanded) R.string.msg_detail_collapse_raw_action
            else R.string.msg_detail_expand_raw_action), Modifier.size(20.dp).rotate(angle), tint = colors.onSurfaceVariant)
    }
}

private val codePattern = Regex("""(?:验证码|校验码|动态码|\bOTP\b|\bverification code\b)[\s:：为是-]{0,8}([0-9]{4,8})(?![A-Za-z0-9])""", RegexOption.IGNORE_CASE)

internal fun verificationCode(title: String, body: String): String? {
    if (body.length > 512 || title.length > 160) return null
    return codePattern.findAll("$title\n$body").map { it.groupValues[1] }.distinct().singleOrNull()
}

@Composable
internal fun ArticleCode(code: String) {
    val context = LocalContext.current
    val label = stringResource(R.string.detail_code)
    var result by remember(code) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(result) {
        if (result != null) {
            kotlinx.coroutines.delay(2200)
            result = null
        }
    }
    androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer, articleBlockShape())
        .padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        BeaconText(code, Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.onPrimaryContainer,
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Monospace))
        BeaconCopyAction(
            description = stringResource(when (result) {
                true -> R.string.settings_copied_hint
                false -> R.string.notification_copy_failed
                null -> R.string.detail_copy_code
            }),
            completed = result == true,
        ) { result = copyToClipboard(context, label, code, sensitive = true) }
    }
}

internal fun isJsonDocument(body: String): Boolean {
    if (body.length !in 2..65536) return false
    val text = body.trim()
    if (!(text.startsWith('{') && text.endsWith('}') || text.startsWith('[') && text.endsWith(']'))) return false
    return runCatching {
        android.util.JsonReader(text.reader()).use { reader ->
            reader.skipValue()
            reader.peek() == android.util.JsonToken.END_DOCUMENT
        }
    }.getOrDefault(false)
}


private fun Modifier.copyOnHold(label: String, copy: () -> Unit): Modifier =
    pointerInput(copy) { detectTapGestures(onLongPress = { copy() }) }
        .semantics(mergeDescendants = true) { onLongClick("复制$label") { copy(); true } }

@Composable
internal fun CopyField(label: String, value: String, modifier: Modifier = Modifier, showLabel: Boolean = true) {
    val context = LocalContext.current
    BeaconText(if (showLabel) "$label：$value" else value,
        modifier.fillMaxWidth().copyOnHold(label) { copyToClipboard(context, label, value) }
            .padding(vertical = 8.dp),
        style = MaterialTheme.typography.bodySmall)
}

// Preserve number literals, duplicate keys and string escapes. Input has already passed JsonReader.
internal fun prettyJson(source: String): String {
    val output = StringBuilder()
    var depth = 0
    var quoted = false
    var escaped = false
    fun indent() { output.append('\n').append("  ".repeat(depth)) }
    for (ch in source) {
        if (output.length > 196608 || depth > 48) return source
        if (quoted) {
            output.append(ch)
            if (escaped) escaped = false else if (ch == '\\') escaped = true else if (ch == '"') quoted = false
            continue
        }
        when (ch) {
            '"' -> { quoted = true; output.append(ch) }
            '{', '[' -> { output.append(ch); depth++; indent() }
            '}', ']' -> {
                depth--
                if (depth < 0) return source
                while (output.lastOrNull()?.isWhitespace() == true) output.setLength(output.length - 1)
                if (output.lastOrNull() !in listOf('{', '[')) indent()
                output.append(ch)
            }
            ',' -> { output.append(ch); indent() }
            ':' -> output.append(": ")
            else -> if (!ch.isWhitespace()) output.append(ch)
        }
    }
    return output.toString()
}

@Composable
internal fun ArticleJson(body: String, copy: () -> Unit) {
    var formatted by remember(body) { mutableStateOf(true) }
    var expanded by remember(body) { mutableStateOf(false) }
    val pretty by produceState(body, body) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { prettyJson(body) }
    }
    var inspect by remember(body) { mutableStateOf(false) }
    val text = if (formatted) pretty else body
    val short = remember(text) { text.lineSequence().take(16).joinToString("\n").take(1200) }
    val shown = if (expanded) text else short
    val colors = MaterialTheme.colorScheme
    val styled = remember(shown, colors) {
        buildAnnotatedString {
            shown.split('\n').forEachIndexed { index, line ->
                if (index > 0) append('\n')
                val end = line.indexOf("\": ")
                if (end >= 0 && index < 600) {
                    withStyle(SpanStyle(color = if (colors.surface.luminance() < .5f) androidx.compose.ui.graphics.lerp(colors.primary, colors.onSurface, .48f) else colors.primary, fontWeight = FontWeight.SemiBold)) {
                        append(line.take(end + 1))
                    }
                    append(line.drop(end + 1))
                } else append(line)
            }
        }
    }
    Column(Modifier.fillMaxWidth().background(colors.surfaceContainerHigh, articleBlockShape())
        .padding(horizontal = 16.dp, vertical = 12.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            BeaconText("JSON", Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.labelLarge)
            BeaconTextButton({ inspect = false; formatted = !formatted }) { BeaconText(if (formatted) "原文" else "格式化") }
            if (pretty != body && pretty.length < 32000) BeaconTextButton({ inspect = !inspect }) {
                BeaconText(if (inspect) "文本" else "字段")
            }
            BeaconCopyAction(onClick = copy)
        }
        if (inspect && pretty != body) {
            BeaconText("长按字段复制", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            JsonFields(pretty)
            return@Column
        }
        SelectionContainer {
            androidx.compose.material3.Text(styled, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
        }
        if (short.length < text.length) BeaconTextButton({ expanded = !expanded }) {
            BeaconText(if (expanded) "收起" else "展开全文")
        }
    }
}

@Composable
internal fun articleBlockShape() =
    if (miuix()) RoundedCornerShape(BeaconUiMetrics.CardRadius) else MaterialTheme.shapes.medium

@Composable
internal fun CodeBlock(code: String, language: String) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, articleBlockShape())
        .padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BeaconText(language.ifBlank { "代码" }, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            BeaconCopyAction { copyToClipboard(context, "代码", code) }
        }
        SelectionContainer {
            BeaconText(code.trimEnd('\n'), Modifier.horizontalScroll(rememberScrollState()),
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
        }
    }
}

/** Index the formatted source, keeping exact number and escape spellings on copy. */
@Composable
private fun JsonFields(pretty: String) {
    val lines = remember(pretty) { pretty.lines() }
    val ends = remember(lines) {
        val stack = ArrayDeque<Int>()
        val result = mutableMapOf<Int, Int>()
        lines.forEachIndexed { i, line ->
            val value = line.trim().removeSuffix(",")
            if (value.endsWith("{") || value.endsWith("[")) stack.addLast(i)
            else if ((value == "}" || value == "]") && stack.isNotEmpty()) result[stack.removeLast()] = i
        }
        result
    }
    val context = LocalContext.current
    var closed by remember(pretty) { mutableStateOf(ends.keys.filter { it != 0 }.toSet()) }
    var limit by remember { mutableStateOf(40) }
    var index = 0
    var visible = 0
    while (index < lines.size && visible < limit) {
        val i = index++
        val line = lines[i].trim().removeSuffix(",")
        if (line == "}" || line == "]") continue
        val depth = (lines[i].length - lines[i].trimStart().length) / 2
        val split = if (line.startsWith('"')) line.indexOf("\": ") else -1
        val key = if (split >= 0) line.substring(1, split) else if (i == 0) "JSON" else ""
        val value = if (split >= 0) line.drop(split + 3) else line
        val end = ends[i]
        val colors = MaterialTheme.colorScheme
        val copyField: () -> Unit = {
            val data = if (end == null) value else value + "\n" +
                lines.subList(i + 1, end + 1).joinToString("\n").removeSuffix(",")
            copyToClipboard(context, key, data)
        }
        val gesture = if (end == null) Modifier.copyOnHold(key, copyField)
            else Modifier.combinedClickable(onLongClickLabel = "复制$key", onLongClick = copyField,
                onClick = { closed = if (i in closed) closed - i else closed + i })
        Column(Modifier.fillMaxWidth().padding(start = (depth.coerceAtMost(4) * 8).dp)
            .then(gesture).padding(vertical = 8.dp)) {
            if (key.isNotBlank()) BeaconText(key, style = MaterialTheme.typography.labelMedium)
            val label = if (end == null) value else (if (i in closed) "▸ " else "▾ ") +
                (if (value == "[") "数组" else "对象")
            BeaconText(label, color = when {
                end != null -> colors.onSurface
                value.startsWith('"') -> colors.onSurfaceVariant
                value.toDoubleOrNull() != null -> colors.primary
                else -> colors.tertiary
            }, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
        }
        visible++
        if (end != null && i in closed) index = end + 1
    }
    if (index < lines.size) BeaconTextButton({ limit += 40 }) { BeaconText("更多字段") }
}
