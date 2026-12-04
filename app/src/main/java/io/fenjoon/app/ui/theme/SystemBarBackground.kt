package io.fenjoon.app.ui.theme

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.unit.dp

internal fun Modifier.systemBarGradients(insets: WindowInsets, color: Color): Modifier = drawWithCache {
    // Carry the fade just past the inset so scrolling content dissolves into the
    // bars instead of stopping at a hard edge. The bottom fade stops exactly at the
    // inset: the web app's own opaque bottom bar sits there, so a carry would wash
    // over it like a shadow.
    val overlap = 12.dp.toPx()
    fun extent(pixels: Int, limit: Float) = if (pixels > 0) minOf(pixels + overlap, limit) else 0f
    val top = extent(insets.getTop(this), size.height)
    val bottom = if (insets.getBottom(this) > 0) minOf(insets.getBottom(this).toFloat(), size.height) else 0f
    val left = extent(insets.getLeft(this, layoutDirection), size.width)
    val right = extent(insets.getRight(this, layoutDirection), size.width)
    val stops = listOf(color, color.copy(alpha = 0f))
    val topBrush = Brush.verticalGradient(stops)
    val bottomBrush = Brush.verticalGradient(stops.reversed())
    val leftBrush = Brush.horizontalGradient(stops)
    val rightBrush = Brush.horizontalGradient(stops.reversed())

    onDrawWithContent {
        drawContent()
        if (top > 0) inset(0f, 0f, 0f, size.height - top) { drawRect(topBrush) }
        if (bottom > 0) inset(0f, size.height - bottom, 0f, 0f) { drawRect(bottomBrush) }
        if (left > 0) inset(0f, 0f, size.width - left, 0f) { drawRect(leftBrush) }
        if (right > 0) inset(size.width - right, 0f, 0f, 0f) { drawRect(rightBrush) }
    }
}
