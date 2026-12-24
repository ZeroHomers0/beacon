@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package io.github.beacon.app.ui.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import io.github.beacon.app.domain.model.BeaconUiStyle
import io.github.beacon.app.ui.theme.LocalBeaconUiStyle
import top.yukonga.miuix.kmp.glass.glassPress

internal val LocalCompactActions = staticCompositionLocalOf { false }

internal val LocalActionFillWidth = staticCompositionLocalOf { false }
internal val LocalButtonLabel = staticCompositionLocalOf { false }
internal val LocalDialogActionLabel = staticCompositionLocalOf { false }
internal val LocalPrimaryAction = staticCompositionLocalOf { false }

/**
 * MIUIX draws a field with a placeholder label taller than one without, so two fields in the same
 * card came out 51.8dp and 56.4dp high. Both now keep the Material 3 field height.
 */
internal val TEXT_FIELD_MIN_HEIGHT = 56.dp

/** Visual adapters share all screen state and callbacks; switching never restarts data work. */
@Composable internal fun miuix() = LocalBeaconUiStyle.current == BeaconUiStyle.MIUIX

@Composable
fun BeaconText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = androidx.compose.material3.LocalTextStyle.current,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    textAlign: androidx.compose.ui.text.style.TextAlign? = null,
    minLines: Int = 1,
) {
    // Relative line height stays consistent when font size or accessibility scale changes.
    val label = LocalButtonLabel.current
    val dialogLabel = label && LocalDialogActionLabel.current
    val resolvedMaxLines = if (label && !dialogLabel) 1 else maxLines
    val resolvedOverflow = if (label && !dialogLabel) TextOverflow.Ellipsis else overflow
    val textStyle = style.copy(fontSize = if (dialogLabel) BeaconUiMetrics.DialogActionTextSize else style.fontSize, lineHeight = 1.4.em,
        platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false))
    if (miuix())
        top.yukonga.miuix.kmp.basic.Text(
            text,
            modifier,
            color = color,
            style = if (textAlign == null) textStyle else textStyle.copy(textAlign = textAlign),
            maxLines = resolvedMaxLines,
            minLines = minLines.coerceAtMost(resolvedMaxLines),
            overflow = resolvedOverflow,
        )
    else
        androidx.compose.material3.Text(
            text,
            modifier,
            color = color,
            style = if (textAlign == null) textStyle else textStyle.copy(textAlign = textAlign),
            maxLines = resolvedMaxLines,
            minLines = minLines.coerceAtMost(resolvedMaxLines),
            overflow = resolvedOverflow,
        )
}

/** All text actions share one treatment; legacy names preserve existing call sites. */
@Composable
internal fun BeaconUnifiedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    selected: Boolean? = null,
    primary: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val emphasized = primary || LocalPrimaryAction.current
    val choiceColors = selected?.let { beaconChoiceColors(it) }
    val defaults = when {
        danger -> top.yukonga.miuix.kmp.basic.ButtonDefaults.buttonColorsPrimary(
            color = scheme.error, contentColor = scheme.onError)
        emphasized -> top.yukonga.miuix.kmp.basic.ButtonDefaults.buttonColorsPrimary()
        else -> top.yukonga.miuix.kmp.basic.ButtonDefaults.buttonColors()
    }
    val background = when {
        choiceColors != null -> choiceColors.container.copy(alpha = if (enabled) 1f else .38f)
        miuix() -> if (enabled) defaults.color else defaults.disabledColor
        !enabled -> scheme.onSurface.copy(alpha = .12f)
        danger -> scheme.error
        emphasized -> scheme.primary
        else -> scheme.surfaceContainerHigh
    }
    val foreground = when {
        choiceColors != null -> choiceColors.content.copy(alpha = if (enabled) 1f else .38f)
        miuix() -> if (enabled) defaults.contentColor else defaults.disabledContentColor
        !enabled -> scheme.onSurface.copy(alpha = .38f)
        danger -> scheme.onError
        emphasized -> scheme.onPrimary
        else -> scheme.onSurface
    }
    val actionModifier = (if (LocalActionFillWidth.current) modifier.fillMaxWidth() else modifier)
        .heightIn(min = BeaconUiMetrics.ControlMinHeight)
        .widthIn(min = BeaconUiMetrics.ActionMinWidth)
    val insets = PaddingValues(horizontal = BeaconUiMetrics.Gap12, vertical = BeaconUiMetrics.Gap4)
    if (miuix()) {
        val colors = top.yukonga.miuix.kmp.basic.ButtonDefaults.buttonColors(
            color = background, disabledColor = background, contentColor = foreground, disabledContentColor = foreground)
        val label: @Composable RowScope.() -> Unit = {
            CompositionLocalProvider(
                LocalButtonLabel provides true,
                androidx.compose.material3.LocalContentColor provides foreground,
                top.yukonga.miuix.kmp.theme.LocalContentColor provides foreground,
            ) {
                androidx.compose.material3.ProvideTextStyle(MaterialTheme.typography.labelLarge) { content() }
            }
        }
        if (glassEnabled() && LocalDialogActionLabel.current) {
            top.yukonga.miuix.kmp.glass.GlassDialogButton(
                onClick = onClick, modifier = actionModifier, enabled = enabled, colors = colors,
                minWidth = BeaconUiMetrics.ActionMinWidth, minHeight = BeaconUiMetrics.ControlMinHeight,
                insideMargin = insets, cornerRadius = BeaconUiMetrics.ActionRadius, content = label)
        } else top.yukonga.miuix.kmp.basic.Button(
            onClick, actionModifier, enabled, cornerRadius = BeaconUiMetrics.ActionRadius,
            minHeight = BeaconUiMetrics.ControlMinHeight, insideMargin = insets, colors = colors, content = label)
    } else androidx.compose.material3.Button(onClick, actionModifier, enabled,
        shape = androidx.compose.material3.ButtonDefaults.shape, contentPadding = insets,
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
            containerColor = background, disabledContainerColor = background,
            contentColor = foreground, disabledContentColor = foreground), content = {
                CompositionLocalProvider(LocalButtonLabel provides true) { content() }
            })
}

@Composable
fun BeaconButton(onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, content: @Composable RowScope.() -> Unit,
) = BeaconUnifiedButton(onClick, modifier, enabled, primary = true, content = content)

@Composable
fun BeaconTextButton(onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, content: @Composable RowScope.() -> Unit,
) = BeaconUnifiedButton(onClick, modifier, enabled, content = content)

@Composable
fun BeaconOutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, content: @Composable RowScope.() -> Unit,
) = BeaconUnifiedButton(onClick, modifier, enabled, content = content)

@Composable
fun BeaconIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val compact = LocalCompactActions.current
    val actionModifier = if (compact) modifier.size(BeaconUiMetrics.ControlMinHeight) else modifier
    if (miuix()) {
        if (LocalGlassHeader.current) {
            // GlassIconButton has no enabled parameter. Keep the top bar's shared
            // backdrop, shadow and scroll progress even while an action is unavailable.
            top.yukonga.miuix.kmp.glass.GlassIconButton(
                onClick = { if (enabled) onClick() },
                modifier = modifier.semantics(mergeDescendants = true) {
                    role = Role.Button
                    if (!enabled) disabled()
                },
                content = content,
            )
        } else if (compact) {
            // Inside a glass control group the circular MIUIX ripple reads as a grey disc that does
            // not match the pill, so the compact variant presses with the glass scale only.
            val interactions = remember { MutableInteractionSource() }
            val glass = glassEnabled()
            Box(
                actionModifier.clip(CircleShape)
                    .glassPress(interactions, enabled = enabled && glass)
                    .clickable(interactionSource = interactions,
                        indication = if (glass) null else LocalIndication.current, enabled = enabled,
                        role = Role.Button, onClick = onClick)
                    .semantics(mergeDescendants = true) { if (!enabled) disabled() },
                contentAlignment = Alignment.Center,
            ) { content() }
        } else {
            Box(actionModifier.semantics(mergeDescendants = true) { if (!enabled) disabled() }) {
                top.yukonga.miuix.kmp.basic.IconButton(
                    onClick, Modifier, enabled,
                    minHeight = 50.dp, minWidth = 50.dp,
                    content = content,
                )
            }
        }
    } else if (LocalMaterialHeader.current) {
        val scheme = MaterialTheme.colorScheme
        androidx.compose.material3.FilledIconButton(
            onClick = onClick, modifier = actionModifier, enabled = enabled,
            colors = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(
                containerColor = scheme.surfaceContainerHighest.copy(alpha = .6f),
                contentColor = scheme.onSurfaceVariant,
                disabledContainerColor = scheme.surfaceContainerHighest.copy(alpha = .6f),
            ),
            content = content,
        )
    } else androidx.compose.material3.IconButton(
        onClick, actionModifier.sizeIn(minWidth = 50.dp, minHeight = 50.dp), enabled, content = content,
    )
}

/** A control drawn beside its label owns no text, so the caller supplies the accessible name. */
internal fun Modifier.named(name: String): Modifier =
    if (name.isEmpty()) this else semantics { contentDescription = name }

@Composable
internal fun beaconCardShape(): Shape = if (miuix())
    androidx.compose.foundation.shape.RoundedCornerShape(BeaconUiMetrics.CardRadius)
else MaterialTheme.shapes.large

@Composable
fun BeaconCard(
    modifier: Modifier = Modifier,
    shape: Shape = beaconCardShape(),
    colors: androidx.compose.material3.CardColors =
        androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    content: @Composable ColumnScope.() -> Unit,
) {
    if (miuix())
        top.yukonga.miuix.kmp.basic.Card(
            modifier.clip(shape),
            cornerRadius = BeaconUiMetrics.CardRadius,
            colors =
                top.yukonga.miuix.kmp.basic.CardDefaults.defaultColors(
                    color = colors.containerColor
                ),
            content = content,
        )
    else androidx.compose.material3.Card(modifier, shape, colors, content = content)
}

@Composable
fun BeaconCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = beaconCardShape(),
    colors: androidx.compose.material3.CardColors =
        androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    content: @Composable ColumnScope.() -> Unit,
) {
    if (miuix()) {
        // The library has no enabled parameter; a passive Card preserves disabled semantics.
        if (enabled)
            top.yukonga.miuix.kmp.basic.Card(
                modifier.clip(shape),
                cornerRadius = BeaconUiMetrics.CardRadius,
                colors =
                    top.yukonga.miuix.kmp.basic.CardDefaults.defaultColors(
                        color = colors.containerColor
                    ),
                onClick = onClick,
                content = content,
            )
        else BeaconCard(modifier.semantics { disabled() }, shape, colors, content)
    } else
        androidx.compose.material3.Card(
            onClick,
            modifier,
            enabled,
            shape,
            colors,
            content = content,
        )
}

@Composable
fun BeaconActionButton(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    BoxWithConstraints(modifier) {
        val showIcon = maxWidth >= 100.dp * fontScale
        BeaconOutlinedButton(onClick, Modifier.fillMaxWidth(), enabled) {
            if (showIcon) {
                androidx.compose.material3.Icon(icon, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
            }
            BeaconText(
                label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Destructive actions keep the same geometry and background, with a red label. */
@Composable
fun BeaconDangerButton(onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, content: @Composable RowScope.() -> Unit,
) = BeaconUnifiedButton(onClick, modifier, enabled, danger = true, content = content)

@Composable
internal fun BeaconBadgedBox(showBadge: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (miuix()) top.yukonga.miuix.kmp.basic.BadgedBox(
        badge = { if (showBadge) top.yukonga.miuix.kmp.basic.Badge() }, modifier = modifier,
    ) { content() }
    else androidx.compose.material3.BadgedBox(
        badge = { if (showBadge) androidx.compose.material3.Badge() }, modifier = modifier,
    ) { content() }
}
