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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.lifecamera.app.shaders.MetalFinish
import com.lifecamera.app.shaders.brushedMetalBackground
import com.lifecamera.app.ui.theme.LifeColors
import kotlin.math.floor
import kotlin.math.sin

/**
 * 顶部精密哑光银灰铝制滚花变焦轮（#E5E2DC 金属脊线 + 仅中心 1 道电光爱马仕橙 #FF4D1A 精密刻度线）。
 * 驱动 CameraX 实时变焦并触发棘轮微触觉反馈。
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
    val shape = RoundedCornerShape(12.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .brushedMetalBackground(
                finish = MetalFinish.OBSIDIAN_STEEL,
                lightOffset = scrollPhase * 0.08f,
                tiltX = tiltX,
                tiltY = tiltY,
            )
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFECE9E3).copy(alpha = 0.72f),
                        Color(0xFFE5E2DC).copy(alpha = 0.65f),
                        Color(0xFFDAD6CE).copy(alpha = 0.78f),
                    )
                )
            )
            .border(
                width = 1.dp,
                color = LifeColors.HardwareBorder,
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
            val ridgeCount = 19
            val step = size.width / ridgeCount
            val phasePx = (scrollPhase * 12f) % step

            for (i in -1..ridgeCount + 1) {
                val x = i * step + phasePx
                if (x < -4f || x > size.width + 4f) continue
                val norm = ((x / size.width) - 0.5f) * 2f
                val cylindrical = (1f - norm * norm * 0.72f).coerceIn(0.22f, 1f)
                drawLine(
                    color = Color(0xFF9C978E).copy(alpha = 0.55f * cylindrical),
                    start = Offset(x, 6.dp.toPx()),
                    end = Offset(x, size.height - 6.dp.toPx()),
                    strokeWidth = 1.4.dp.toPx(),
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.72f * cylindrical),
                    start = Offset(x + 1.5.dp.toPx(), 6.dp.toPx()),
                    end = Offset(x + 1.5.dp.toPx(), size.height - 6.dp.toPx()),
                    strokeWidth = 0.9.dp.toPx(),
                )
            }

            // 圆柱两侧柔和立体明暗
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xFF8E8A82).copy(alpha = 0.24f),
                        Color.Transparent,
                        Color.Transparent,
                        Color(0xFF8E8A82).copy(alpha = 0.24f),
                    )
                )
            )

            // 仅中心 1 道电光爱马仕橙 (#FF4D1A) 精密刻度线
            drawLine(
                color = LifeColors.ElectricOrange,
                start = Offset(size.width * 0.5f, 3.dp.toPx()),
                end = Offset(size.width * 0.5f, size.height - 3.dp.toPx()),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * 右下暖金琥珀/向日葵黄精密微滚轮（体量克制、金属质感锐利）。
 * 驱动 CameraX 实时曝光补偿并触发棘轮微触觉反馈。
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
                        Color(0xFFD68D18),
                        Color(0xFFF3B335),
                        Color(0xFFFFD670),
                        Color(0xFFE8A225),
                        Color(0xFFC87D0E),
                    )
                )
            )
            .border(
                width = 1.dp,
                color = Color(0xFFC88618).copy(alpha = 0.72f),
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
                val cylindrical = (1f - norm * norm * 0.72f).coerceIn(0.24f, 1f)
                val highlight = (0.5f + 0.5f * sin(norm * 1.57f)).coerceIn(0.25f, 1f)
                drawLine(
                    color = Color(0xFF9C5D08).copy(alpha = 0.48f * cylindrical),
                    start = Offset(4.dp.toPx(), y),
                    end = Offset(size.width - 4.dp.toPx(), y),
                    strokeWidth = 1.4.dp.toPx(),
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.62f * highlight),
                    start = Offset(5.dp.toPx(), y + 1.5.dp.toPx()),
                    end = Offset(size.width - 5.dp.toPx(), y + 1.5.dp.toPx()),
                    strokeWidth = 0.9.dp.toPx(),
                )
            }

            // 垂直滚轮上下柔和立体收影
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF7A4404).copy(alpha = 0.28f),
                        Color.Transparent,
                        Color.Transparent,
                        Color(0xFF7A4404).copy(alpha = 0.28f),
                    )
                )
            )
        }
    }
}
