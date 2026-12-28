package com.lifecamera.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.lifecamera.app.shaders.MetalFinish
import com.lifecamera.app.shaders.brushedMetalBackground
import com.lifecamera.app.ui.theme.LifeColors
import kotlin.math.floor
import kotlin.math.sin

/**
 * Horizontal 3D knurled gunmetal titanium scroll wheel (inspired by (Not Boring) Camera).
 * Drives real CameraX zoom ratio with detent ticks.
 */
@Composable
fun HorizontalKnurledWheel(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onDetentTick: () -> Unit,
    modifier: Modifier = Modifier,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
) {
    var scrollPhase by remember { mutableFloatStateOf(0f) }
    var lastDetent by remember { mutableFloatStateOf(0f) }
    val shape = RoundedCornerShape(10.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .brushedMetalBackground(
                finish = MetalFinish.GUNMETAL_TITANIUM,
                lightOffset = scrollPhase * 0.08f,
                tiltX = tiltX,
                tiltY = tiltY,
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF565B66), Color(0xFF101215)),
                ),
                shape = shape,
            )
            .pointerInput(valueRange) {
                detectHorizontalDragGestures { change, dragAmount ->
                    change.consume()
                    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.01f)
                    val delta = (dragAmount / size.width.coerceAtLeast(1)) * span * 1.45f
                    val next = (value + delta).coerceIn(valueRange.start, valueRange.endInclusive)
                    scrollPhase += dragAmount * 0.045f
                    val detent = floor(scrollPhase * 1.6f)
                    if (detent != lastDetent) {
                        lastDetent = detent
                        onDetentTick()
                    }
                    onValueChange(next)
                }
            }
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val ridgeCount = 15
            val step = size.width / ridgeCount
            val phasePx = (scrollPhase * 12f) % step

            for (i in -1..ridgeCount + 1) {
                val x = i * step + phasePx
                if (x < -4f || x > size.width + 4f) continue
                val norm = ((x / size.width) - 0.5f) * 2f
                val cylindrical = (1f - norm * norm * 0.78f).coerceIn(0.15f, 1f)
                drawLine(
                    color = Color.Black.copy(alpha = 0.62f * cylindrical),
                    start = Offset(x, 3.dp.toPx()),
                    end = Offset(x, size.height - 3.dp.toPx()),
                    strokeWidth = 2.dp.toPx(),
                )
                drawLine(
                    color = Color(0xFFB5BDCB).copy(alpha = 0.28f * cylindrical),
                    start = Offset(x + 2.dp.toPx(), 4.dp.toPx()),
                    end = Offset(x + 2.dp.toPx(), size.height - 4.dp.toPx()),
                    strokeWidth = 1.dp.toPx(),
                )
            }

            // Cylindrical edge falloff shadows
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.72f),
                        Color.Transparent,
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.72f),
                    )
                )
            )
            // Center brass alignment notch
            drawLine(
                color = LifeColors.BrassBright.copy(alpha = 0.9f),
                start = Offset(size.width * 0.5f, 0f),
                end = Offset(size.width * 0.5f, 7.dp.toPx()),
                strokeWidth = 2.dp.toPx(),
            )
        }
    }
}

/**
 * Vertical 3D amber knurled scroll wheel (inspired by (Not Boring) Camera's amber exposure drum).
 * Drives real CameraX exposure compensation index with tactile detent ticks.
 */
@Composable
fun VerticalAmberWheel(
    index: Int,
    indexRange: IntRange,
    onIndexChange: (Int) -> Unit,
    onDetentTick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var accumulatedPx by remember { mutableFloatStateOf(0f) }
    var scrollPhase by remember { mutableFloatStateOf(0f) }
    val shape = RoundedCornerShape(10.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        LifeColors.AmberWheelDark,
                        LifeColors.AmberWheel,
                        Color(0xFFF3B353),
                        LifeColors.AmberWheel,
                        LifeColors.AmberWheelDark,
                    )
                )
            )
            .border(
                width = 1.dp,
                color = Color(0xFF472705),
                shape = shape,
            )
            .pointerInput(indexRange) {
                detectVerticalDragGestures { change, dragAmount ->
                    change.consume()
                    scrollPhase += dragAmount * 0.06f
                    accumulatedPx -= dragAmount
                    val stepPx = 18f
                    if (accumulatedPx >= stepPx || accumulatedPx <= -stepPx) {
                        val deltaSteps = (accumulatedPx / stepPx).toInt()
                        accumulatedPx -= deltaSteps * stepPx
                        val next = (index + deltaSteps).coerceIn(indexRange.first, indexRange.last)
                        if (next != index) {
                            onDetentTick()
                            onIndexChange(next)
                        }
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val ridgeCount = 11
            val step = size.height / ridgeCount
            val phasePx = (scrollPhase * 12f) % step

            for (i in -1..ridgeCount + 1) {
                val y = i * step + phasePx
                if (y < -4f || y > size.height + 4f) continue
                val norm = ((y / size.height) - 0.5f) * 2f
                val cylindrical = (1f - norm * norm * 0.72f).coerceIn(0.2f, 1f)
                val highlight = (0.5f + 0.5f * sin(norm * 1.57f)).coerceIn(0.2f, 1f)
                drawLine(
                    color = Color(0xFF5A3005).copy(alpha = 0.65f * cylindrical),
                    start = Offset(2.dp.toPx(), y),
                    end = Offset(size.width - 2.dp.toPx(), y),
                    strokeWidth = 2.dp.toPx(),
                )
                drawLine(
                    color = Color(0xFFFFE1A8).copy(alpha = 0.45f * highlight),
                    start = Offset(3.dp.toPx(), y + 2.dp.toPx()),
                    end = Offset(size.width - 3.dp.toPx(), y + 2.dp.toPx()),
                    strokeWidth = 1.dp.toPx(),
                )
            }

            // Vertical drum top/bottom shadow
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.68f),
                        Color.Transparent,
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.68f),
                    )
                )
            )
        }
    }
}
