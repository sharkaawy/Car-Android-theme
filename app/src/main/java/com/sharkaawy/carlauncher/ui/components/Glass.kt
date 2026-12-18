package com.sharkaawy.carlauncher.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.sharkaawy.carlauncher.ui.BandColors

/** Size of the screen-wide stepped background, so glass panels can sample the same colours. */
val LocalBackdropSize = compositionLocalOf { IntSize.Zero }

/** The background bands of the chosen look (see Looks); panels sample the same colours. */
val LocalBands = compositionLocalOf { BandColors }

/** Lite mode: panels are plain translucent rectangles and nothing animates, so a slow unit has less to draw. */
val LocalLite = compositionLocalOf { false }

/** The main background: [BandColors] blended smoothly from side to side (the glass panels sample the very same gradient). */
@Composable
fun StepBackground(modifier: Modifier = Modifier) {
    val lite = LocalLite.current
    val bands = LocalBands.current
    Canvas(modifier.fillMaxSize()) {
        val stops = Array(bands.size) { i -> (i + 0.5f) / bands.size to bands[i] }
        drawRect(Brush.horizontalGradient(*stops))
        // Soft vignette keeps the bottom calmer behind the gauges.
        if (!lite) drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0x55000000))))
    }
}

/**
 * Frosted-glass surface. Instead of an expensive real-time backdrop blur, it paints a *smoothed*
 * version of the stepped background (exactly what a blur of vertical bands looks like), then adds
 * a white frost layer, a top highlight and a thin light border. Cheap enough for low-end head units.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Glass(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    if (LocalLite.current) {
        Box(
            modifier
                .clip(shape)
                .background(Color(0x30FFFFFF))
                .then(
                    if (onClick != null) Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
                    else Modifier
                )
                .border(1.dp, Color.White.copy(alpha = 0.25f), shape),
            contentAlignment = contentAlignment,
            content = content,
        )
        return
    }
    val backdrop = LocalBackdropSize.current
    var x by remember { mutableFloatStateOf(0f) }
    val bands = LocalBands.current
    val stops = remember(bands) {
        Array(bands.size) { i -> (i + 0.5f) / bands.size to bands[i] }
    }
    Box(
        modifier
            .clip(shape)
            .then(
                if (onClick != null) Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
                else Modifier
            )
            .onGloballyPositioned { x = it.positionInRoot().x }
            .frost(backdrop.width.toFloat(), { x }, stops)
            .border(1.dp, Color.White.copy(alpha = 0.30f), shape),
        contentAlignment = contentAlignment,
        content = content,
    )
}

private fun Modifier.frost(
    backdropWidth: Float,
    x: () -> Float,
    stops: Array<Pair<Float, Color>>,
): Modifier = this.then(
    Modifier.drawBehind {
        if (backdropWidth > 0f) {
            val left = -x()
            drawRect(Brush.horizontalGradient(*stops, startX = left, endX = left + backdropWidth))
        }
        drawRect(Color.White.copy(alpha = 0.14f))
        drawRect(
            Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.20f), Color.Transparent),
                endY = size.height * 0.55f,
            )
        )
    }
)

/** Pill/button that is solid accent when selected and glass otherwise. */
@Composable
fun GlassChip(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    if (selected) {
        Box(
            modifier.clip(shape).background(MaterialTheme.colorScheme.primary)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
            content = content,
        )
    } else {
        Glass(modifier, shape, onClick = onClick, contentAlignment = Alignment.Center, content = content)
    }
}
