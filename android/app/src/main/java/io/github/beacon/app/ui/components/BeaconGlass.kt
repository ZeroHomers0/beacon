package io.github.beacon.app.ui.components

import android.app.ActivityManager
import android.content.Context
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.*
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.PopupLayout

/** Glass is no longer a user setting: it turns on where the runtime shader exists and steps back on low-end hardware. */
internal class GlassPreferences(context: Context) {
    private val runtimeShader = isRuntimeShaderSupported()
    private val lowRam = context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true

    /** Runtime shaders require Android 13, so older phones fall back to solid surfaces. */
    var enabled by mutableStateOf(runtimeShader)
        private set

    /** The backdrop blur keeps a full-screen layer alive, so low-RAM phones keep the tint without it. */
    var blur by mutableStateOf(runtimeShader && !lowRam)
        private set
}

internal val LocalGlassPreferences = staticCompositionLocalOf<GlassPreferences?> { null }
internal val LocalOverlayLayer = staticCompositionLocalOf<LayerBackdrop?> { null }
internal val LocalGlassHeader = staticCompositionLocalOf { false }
@Composable internal fun glassEnabled() = miuix() && LocalGlassPreferences.current?.enabled == true
@Composable internal fun blurEnabled() = glassEnabled() && LocalGlassPreferences.current?.blur == true

/** The popup host sits outside its source layer. A panel must never sample its own pixels. */
@Composable
internal fun BeaconGlassHost(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val preferences = remember(context) { GlassPreferences(context) }
    val background = MaterialTheme.colorScheme.background
    CompositionLocalProvider(LocalGlassPreferences provides preferences) {
        val layer = if (blurEnabled()) rememberLayerBackdrop(backgroundColor = background) else null
        top.yukonga.miuix.kmp.basic.Scaffold(containerColor = background) {
            CompositionLocalProvider(LocalOverlayLayer provides layer) {
                Box(if (layer == null) Modifier.fillMaxSize() else Modifier.fillMaxSize().layerBackdrop(layer)) {
                    content()
                }
            }
        }
    }
}

@Composable
internal fun GlassControlGroup(single: Boolean = false, content: @Composable () -> Unit) {
    val layer = LocalHeaderLayer.current
    val colors = MaterialTheme.colorScheme
    val radius = if (single) 22.dp else 24.dp
    Box {
        Box(Modifier.matchParentSize().padding(vertical = BeaconUiMetrics.Gap4, horizontal = BeaconUiMetrics.Gap4)
            .then(if (layer != null) Modifier.glass(layer, GlassShape(radius), tint = colors.surface.copy(alpha = .65f))
                else Modifier.background(colors.surface, CircleShape))
            .border(1.dp, colors.outlineVariant.copy(alpha = .32f), RoundedCornerShape(radius)))
        content()
    }
}

@Composable
internal fun BeaconGlassMenu(
    expanded: Boolean,
    dismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val layer = LocalOverlayLayer.current
    Spacer(Modifier.size(0.dp).onGloballyPositioned {
        bounds = it.parentLayoutCoordinates?.boundsInWindow() ?: it.boundsInWindow()
    })
    if (bounds == Rect.Zero) return
    GlassMenuHost(expanded) { show ->
        GlassDropdownPopup(show = show, onDismissRequest = dismiss, anchorBounds = bounds,
            backdrop = layer, sizing = GlassPopupSizing(maxHeight = 420.dp)) {
            Column(Modifier.padding(horizontal = BeaconUiMetrics.Gap8), content = content)
        }
    }
}

@Composable
internal fun GlassMenuHost(expanded: Boolean, content: @Composable BoxScope.(Boolean) -> Unit) {
    var mounted by remember { mutableStateOf(false) }
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        if (expanded) {
            mounted = true
            withFrameNanos { }
            show = true
        } else if (mounted) {
            show = false
            // Keep the scaffold slot alive through the official closing spring.
            androidx.compose.animation.core.Animatable(1f).animateTo(0f, GlassMotion.transformBounds(false))
            mounted = false
        }
    }
    if (!mounted) return
    val visible = remember { mutableStateOf(true) }
    PopupLayout(visible = visible, enableWindowDim = false, enableBackHandler = false,
        enterTransition = EnterTransition.None, exitTransition = ExitTransition.None,
        renderInRootScaffold = true) {
        Box(Modifier.fillMaxSize()) {
            content(show)
        }
    }
}
