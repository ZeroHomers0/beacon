package io.github.beacon.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*

/** An opaque theme surface without background sampling. */
@Composable
internal fun BeaconSurface(
    fallback: Color,
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.background(fallback, shape), content = content)
}
