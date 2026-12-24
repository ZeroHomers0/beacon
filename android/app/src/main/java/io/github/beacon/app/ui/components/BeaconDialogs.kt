@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package io.github.beacon.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.beacon.app.R

/**
 * Dialog action pairs always share one row equally; settings-card actions stay adaptive.
 * Body content scrolls independently so actions remain reachable with a keyboard or large text.
 */
@Composable
fun BeaconAlertDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
) {
    val screenHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp
    val actions: @Composable () -> Unit = {
        if (dismissButton == null) {
            CompositionLocalProvider(LocalDialogActionLabel provides true, LocalPrimaryAction provides true) { SettingsActions { confirmButton() } }
        } else {
            CompositionLocalProvider(LocalActionFillWidth provides true, LocalDialogActionLabel provides true) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap12)) {
                    Box(Modifier.weight(1f).fillMaxHeight(), propagateMinConstraints = true) {
                        CompositionLocalProvider(LocalPrimaryAction provides false) { dismissButton() }
                    }
                    Box(Modifier.weight(1f).fillMaxHeight(), propagateMinConstraints = true) {
                        CompositionLocalProvider(LocalPrimaryAction provides true) { confirmButton() }
                    }
                }
            }
        }
    }

    if (miuix()) {
        val body: @Composable () -> Unit = {
            Column(
                Modifier.heightIn(max = screenHeight * .85f),
                verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap16),
            ) {
                androidx.compose.material3.ProvideTextStyle(MaterialTheme.typography.titleLarge) {
                    title()
                }
                Box(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    text()
                }
                actions()
            }
        }
        val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
        if (glassEnabled()) {
            top.yukonga.miuix.kmp.glass.GlassDialog(onDismissRequest, true, LocalOverlayLayer.current,
                maxWidth = 560.dp, largeScreen = wide, cornerRadius = 32.dp, content = body)
        } else top.yukonga.miuix.kmp.window.WindowDialog(show = true, onDismissRequest = onDismissRequest,
            maxWidth = 560.dp, largeScreen = wide, cornerRadius = 32.dp, content = body)
    } else
        androidx.compose.material3.AlertDialog(
            onDismissRequest,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            confirmButton = actions,
            title = title,
            text = {
                Box(Modifier.heightIn(max = screenHeight * .55f).verticalScroll(rememberScrollState())) { text() }
            },
        )
}

@Composable
fun BeaconActionPair(dismiss: @Composable () -> Unit, confirm: @Composable () -> Unit) {
    SettingsActions {
        Box(propagateMinConstraints = true) { CompositionLocalProvider(LocalPrimaryAction provides false) { dismiss() } }
        Box(propagateMinConstraints = true) { CompositionLocalProvider(LocalPrimaryAction provides true) { confirm() } }
    }
}

/**
 * The confirmation dialog the whole app shares: a title, one line of explanation and a
 * cancel/confirm pair. The confirm label defaults to 「确认」 because repeating the title produced
 * 「删除设备 / 删除设备」; a caller that knows the verb (删除、解绑、清理) passes it explicitly.
 *
 * [danger] gives the shared button an error-colored fill and is reserved for actions that
 * cannot be undone. [enabled] and [dismissEnabled] stay separate because a dialog that keeps the
 * user inside while a call is in flight disables both, while one whose confirm is simply not
 * applicable yet still allows a plain dismissal. Anything richer than a single sentence still
 * builds on [BeaconAlertDialog] directly — a two-stage confirmation must not be flattened into one
 * step.
 */
@Composable
fun BeaconConfirmDialog(
    title: String,
    description: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    confirmText: String = stringResource(R.string.action_confirm),
    danger: Boolean = true,
    enabled: Boolean = true,
    dismissEnabled: Boolean = true,
    dismissText: String = stringResource(R.string.action_cancel),
    errorText: String? = null,
    statusText: String? = null,
) {
    BeaconAlertDialog(
        onDismissRequest = onDismiss,
        title = { BeaconText(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap8)) {
                SettingsHint(description)
                if (statusText != null || errorText != null)
                    SettingsOverviewField(stringResource(R.string.settings_validation_title),
                        errorText ?: statusText.orEmpty(), error = errorText != null, stackValue = !miuix())

            }
        },
        confirmButton = {
            if (danger) BeaconDangerButton(onConfirm, enabled = enabled) { BeaconText(confirmText) }
            else BeaconButton(onConfirm, enabled = enabled) { BeaconText(confirmText) }
        },
        dismissButton = {
            BeaconTextButton(onDismiss, enabled = dismissEnabled) { BeaconText(dismissText) }
        },
    )
}

/** The cancel half of [BeaconConfirmDialog], for dialogs that need a custom body. */
@Composable
fun BeaconCancelButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    BeaconTextButton(onClick, modifier, enabled) {
        BeaconText(stringResource(R.string.action_cancel))
    }
}

/**
 * Glass menus use the root overlay layer. Other styles retain the window menu.
 */
@Composable
fun BeaconDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val rows: @Composable ColumnScope.() -> Unit = {
        Column(Modifier.width(BeaconUiMetrics.MenuWidth).padding(horizontal = BeaconUiMetrics.Gap8),
            content = content)
    }
    if (!miuix()) {
        androidx.compose.material3.DropdownMenu(expanded, onDismissRequest,
            shape = MaterialTheme.shapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainer, content = rows)
        return
    }
    if (glassEnabled()) {
        BeaconGlassMenu(expanded, onDismissRequest, rows)
        return
    }
    top.yukonga.miuix.kmp.window.WindowListPopup(
        show = expanded,
        popupPositionProvider =
            top.yukonga.miuix.kmp.basic.ListPopupDefaults.ContextMenuPositionProvider,
        alignment = top.yukonga.miuix.kmp.basic.PopupPositionProvider.Align.TopEnd,
        enableWindowDim = true,
        onDismissRequest = onDismissRequest,
        maxHeight = 420.dp,
    ) {
        top.yukonga.miuix.kmp.basic.ListPopupColumn {
            Column(Modifier.padding(vertical = BeaconUiMetrics.Gap8), content = rows)
        }
    }
}

@Composable
fun BeaconDropdownMenuItem(text: @Composable () -> Unit, onClick: () -> Unit) {
    if (miuix()) {
        BeaconMenuRow(onClick = onClick) { text() }
    } else {
        androidx.compose.material3.DropdownMenuItem(
            text = { androidx.compose.material3.ProvideTextStyle(MaterialTheme.typography.bodyMedium, text) },
            onClick = onClick,
            modifier = Modifier.clip(MaterialTheme.shapes.medium),
            contentPadding = PaddingValues(horizontal = BeaconUiMetrics.Gap12, vertical = BeaconUiMetrics.Gap8),
        )
    }
}

@Composable
internal fun BeaconMenuRow(
    onClick: () -> Unit,
    selected: Boolean? = null,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val highlight = if (miuix()) colors.primary.copy(alpha = .10f) else colors.secondaryContainer
    val interaction = if (selected == null) {
        Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    } else {
        Modifier.selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    }
    androidx.compose.material3.ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
        Row(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                .then(if (selected == true) Modifier.background(highlight) else Modifier)
                .then(interaction)
                .heightIn(min = BeaconUiMetrics.ControlMinHeight)
                .padding(horizontal = BeaconUiMetrics.Gap12, vertical = BeaconUiMetrics.Gap8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BeaconUiMetrics.Gap12),
            content = content,
        )
    }
}
