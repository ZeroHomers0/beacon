package io.github.beacon.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.remember
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.dynamiccolor.DynamicScheme
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.SchemeTonalSpot
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowInsetsControllerCompat
import io.github.beacon.app.domain.model.BeaconThemeMode
import io.github.beacon.app.domain.model.BeaconUiStyle

val LocalBeaconUiStyle = staticCompositionLocalOf { BeaconUiStyle.MATERIAL3 }

/** Success is legible in both palettes and reserved for a verified positive state. */
@Composable
fun beaconSuccessColor(): Color =
    if (MaterialTheme.colorScheme.background.luminance() < .5f) Color(0xFF6DDBA8)
    else Color(0xFF16754D)

@Composable
fun BeaconTheme(
    style: BeaconUiStyle,
    mode: BeaconThemeMode = BeaconThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val dark =
        when (mode) {
            BeaconThemeMode.SYSTEM -> isSystemInDarkTheme()
            BeaconThemeMode.LIGHT -> false
            BeaconThemeMode.DARK -> true
        }
    val context = LocalContext.current
    SideEffect {
        (context as? android.app.Activity)?.window?.let { window ->
            WindowInsetsControllerCompat(window, window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    val miuix = remember(dark) {
        if (dark) top.yukonga.miuix.kmp.theme.darkColorScheme()
        else top.yukonga.miuix.kmp.theme.lightColorScheme()
    }
    val bridge = if (style == BeaconUiStyle.MIUIX) {
        remember(miuix, dark) { miuix.asMaterialScheme(dark) }
    } else {
        val seed = colorResource(android.R.color.system_accent1_500).toArgb()
        remember(seed, dark) { materialPalette(seed, dark) }
    }
    val window = androidx.activity.compose.LocalActivity.current?.window
    if (style == BeaconUiStyle.MATERIAL3 && window != null) {
        // Keep system insets and activity transitions on the same surface as the scaffold.
        @Suppress("DEPRECATION")
        DisposableEffect(window, bridge.background) {
            val original = window.decorView.background
            val contrast = window.isNavigationBarContrastEnforced
            val divider = window.navigationBarDividerColor
            val navigation = window.navigationBarColor
            val status = window.statusBarColor
            window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(bridge.background.toArgb()))
            window.isNavigationBarContrastEnforced = false
            window.navigationBarDividerColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            onDispose {
                window.setBackgroundDrawable(original)
                window.isNavigationBarContrastEnforced = contrast
                window.navigationBarDividerColor = divider
                window.navigationBarColor = navigation
                window.statusBarColor = status
            }
        }
    }
    CompositionLocalProvider(LocalBeaconUiStyle provides style) {
        MaterialTheme(colorScheme = bridge, typography = Typography().let { base ->
            base.copy(
                displayLarge = base.displayLarge.copy(lineHeight = 1.4.em),
                displayMedium = base.displayMedium.copy(lineHeight = 1.4.em),
                displaySmall = base.displaySmall.copy(lineHeight = 1.4.em),
                headlineLarge = base.headlineLarge.copy(fontSize = 28.sp, lineHeight = 1.4.em),
                headlineMedium = base.headlineMedium.copy(lineHeight = 1.4.em),
                headlineSmall = base.headlineSmall.copy(fontSize = 22.sp, lineHeight = 1.4.em),
                titleLarge = base.titleLarge.copy(lineHeight = 1.4.em),
                titleMedium = base.titleMedium.copy(lineHeight = 1.4.em),
                titleSmall = base.titleSmall.copy(lineHeight = 1.4.em),
                bodyLarge = base.bodyLarge.copy(lineHeight = 1.4.em),
                bodyMedium = base.bodyMedium.copy(lineHeight = 1.4.em),
                bodySmall = base.bodySmall.copy(fontSize = 13.sp, lineHeight = 1.4.em),
                labelLarge = base.labelLarge.copy(lineHeight = 1.4.em),
                labelMedium = base.labelMedium.copy(lineHeight = 1.4.em),
                labelSmall = base.labelSmall.copy(lineHeight = 1.4.em),
            )
        }) {
            top.yukonga.miuix.kmp.theme.MiuixTheme(colors = miuix) {
                CompositionLocalProvider(
                    top.yukonga.miuix.kmp.theme.LocalContentColor provides bridge.onBackground,
                    androidx.compose.material3.LocalContentColor provides bridge.onBackground,
                    content = {
                        if (style == BeaconUiStyle.MIUIX) io.github.beacon.app.ui.components.BeaconGlassHost(content)
                        else content()
                    },
                )
            }
        }
    }
}

// Keep shared Material controls on the same HyperOS palette as the MIUIX components.
private fun top.yukonga.miuix.kmp.theme.Colors.asMaterialScheme(dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary, onPrimary = onPrimary, inversePrimary = primary,
        secondary = primary, onSecondary = onPrimary, tertiary = primary, onTertiary = onPrimary,
        primaryContainer = tertiaryContainer, onPrimaryContainer = onTertiaryContainer,
        secondaryContainer = tertiaryContainer, onSecondaryContainer = onTertiaryContainer,
        tertiaryContainer = tertiaryContainer, onTertiaryContainer = onTertiaryContainer,
        background = surface, onBackground = onBackground, surface = surface, onSurface = onSurface,
        surfaceVariant = surfaceVariant, onSurfaceVariant = onSurfaceVariantSummary,
        surfaceContainerLowest = surface, surfaceContainerLow = surfaceVariant,
        surfaceContainer = surfaceContainer, surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest, surfaceTint = primary,
        error = error, onError = onError, errorContainer = errorContainer, onErrorContainer = onErrorContainer,
        outline = outline, outlineVariant = dividerLine, scrim = windowDimming,
    )
}

// HyperGreeze defaults: wallpaper accent, Tonal Spot 2025, container pages and bright cards.
internal fun materialPalette(seed: Int, dark: Boolean): ColorScheme {
    val scheme = SchemeTonalSpot(Hct.fromInt(seed), dark, 0.0, ColorSpec.SpecVersion.SPEC_2025,
        DynamicScheme.Platform.PHONE)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        background = Color(scheme.surfaceContainer), onBackground = Color(scheme.onSurface),
        surfaceContainerLow = Color(scheme.surfaceBright),
        primary = Color(scheme.primary), onPrimary = Color(scheme.onPrimary),
        primaryContainer = Color(scheme.primaryContainer), onPrimaryContainer = Color(scheme.onPrimaryContainer),
        inversePrimary = Color(scheme.inversePrimary),
        secondary = Color(scheme.secondary), onSecondary = Color(scheme.onSecondary),
        secondaryContainer = Color(scheme.secondaryContainer), onSecondaryContainer = Color(scheme.onSecondaryContainer),
        tertiary = Color(scheme.tertiary), onTertiary = Color(scheme.onTertiary),
        tertiaryContainer = Color(scheme.tertiaryContainer), onTertiaryContainer = Color(scheme.onTertiaryContainer),
        surface = Color(scheme.surface), onSurface = Color(scheme.onSurface),
        surfaceVariant = Color(scheme.surfaceVariant), onSurfaceVariant = Color(scheme.onSurfaceVariant),
        surfaceTint = Color(scheme.surfaceTint), inverseSurface = Color(scheme.inverseSurface),
        inverseOnSurface = Color(scheme.inverseOnSurface),
        outline = Color(scheme.outline), outlineVariant = Color(scheme.outlineVariant),
        scrim = Color(scheme.scrim),
        error = Color(scheme.error), onError = Color(scheme.onError),
        errorContainer = Color(scheme.errorContainer), onErrorContainer = Color(scheme.onErrorContainer),
        surfaceBright = Color(scheme.surfaceBright), surfaceDim = Color(scheme.surfaceDim),
        surfaceContainerLowest = Color(scheme.surfaceContainerLowest), surfaceContainer = Color(scheme.surfaceContainer),
        surfaceContainerHigh = Color(scheme.surfaceContainerHigh), surfaceContainerHighest = Color(scheme.surfaceContainerHighest),
        primaryFixed = Color(scheme.primaryFixed), primaryFixedDim = Color(scheme.primaryFixedDim),
        onPrimaryFixed = Color(scheme.onPrimaryFixed), onPrimaryFixedVariant = Color(scheme.onPrimaryFixedVariant),
        secondaryFixed = Color(scheme.secondaryFixed), secondaryFixedDim = Color(scheme.secondaryFixedDim),
        onSecondaryFixed = Color(scheme.onSecondaryFixed), onSecondaryFixedVariant = Color(scheme.onSecondaryFixedVariant),
        tertiaryFixed = Color(scheme.tertiaryFixed), tertiaryFixedDim = Color(scheme.tertiaryFixedDim),
        onTertiaryFixed = Color(scheme.onTertiaryFixed), onTertiaryFixedVariant = Color(scheme.onTertiaryFixedVariant),
    )
}
