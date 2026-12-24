package io.github.beacon.app.feature.messages

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.beacon.app.R
import io.github.beacon.app.domain.model.MessageLinkAction
import io.github.beacon.app.ui.components.*
import io.github.beacon.app.ui.icons.BeaconIcons

/**
 * Explicit user clicks open destinations; receiving or displaying a message never executes them.
 */
@Composable
fun MessageActionsPanel(actions: List<MessageLinkAction>, legacyUrl: String = "", grouped: Boolean = true) {
    val context = LocalContext.current
    val defaultTitle = stringResource(R.string.message_action_open)
    val available =
        remember(actions, legacyUrl, defaultTitle) {
            val supplied = actions.ifEmpty {
                if (legacyUrl.isBlank()) emptyList()
                else listOf(MessageLinkAction(defaultTitle, legacyUrl))
            }
            runCatching {
                    io.github.beacon.app.domain.policy.MessageActionValidation.validate(supplied)
                    supplied.take(1)
                }
                .getOrDefault(emptyList())
        }
    var failed by remember(available) { mutableStateOf(false) }
    if (available.isNotEmpty()) {
        val content: @Composable () -> Unit = {
            available.forEach { action ->
                BeaconOutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        failed =
                            runCatching {
                                context.startActivity(
                                    Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse(action.url).normalizeScheme(),
                                        )
                                        .addCategory(Intent.CATEGORY_BROWSABLE)
                                )
                            }
                                .isFailure
                    },
                ) {
                    Icon(BeaconIcons.OpenWeb, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    BeaconText(action.displayTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                BeaconText(
                    if (grouped) action.url else Uri.parse(action.url).host.orEmpty(),
                    maxLines = if (grouped) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (grouped) UiSection(stringResource(R.string.message_actions)) { content() }
        else Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp),
            contentAlignment = androidx.compose.ui.Alignment.Center) {
            androidx.compose.material3.Surface(shape = if (miuix()) androidx.compose.foundation.shape.RoundedCornerShape(24.dp) else MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerLow, shadowElevation = 4.dp) {
                Column(Modifier.widthIn(max = BeaconDetailText.MaxWidth).fillMaxWidth().padding(10.dp),
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap4)) { content() }
            }
        }
        if (failed) BeaconFailureDialog(stringResource(R.string.message_link_failed)) { failed = false }
    }
}
