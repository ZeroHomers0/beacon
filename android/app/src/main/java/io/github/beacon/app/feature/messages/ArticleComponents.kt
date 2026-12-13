package io.github.beacon.app.feature.messages

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
        .clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = toggle)
        .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap12)) {
        Box(Modifier.size(42.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            BeaconText(source.substring(0, source.offsetByCodePoints(0, 1)),
                Modifier.clearAndSetSemantics {}, color = colors.onPrimaryContainer,
                style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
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
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(18.dp))
        .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        BeaconText(code, Modifier.weight(1f), color = MaterialTheme.colorScheme.onPrimaryContainer,
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Monospace))
        BeaconButton({ result = copyToClipboard(context, label, code, sensitive = true) }) {
            BeaconText(stringResource(when (result) {
                true -> R.string.settings_copied_hint
                false -> R.string.notification_copy_failed
                null -> R.string.detail_copy_code
            }))
        }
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

@Composable
internal fun ArticleJson(body: String, copy: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp))
        .padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BeaconText("JSON", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            BeaconTextButton(copy) { BeaconText(stringResource(R.string.admin_copy)) }
        }
        SelectionContainer {
            BeaconText(body, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
        }
    }
}
