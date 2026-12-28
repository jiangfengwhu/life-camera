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
 * 顶部克莱因钴蓝 (#2563EB) 立体滚花变焦拨轮 + 电光橙刻度指示标。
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
                finish = MetalFinish.KLEIN_COBALT,
                lightOffset = scrollPhase * 0.08f,
                tiltX = tiltX,
                tiltY = tiltY,
            )
            .border(
                width = 1.2.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF93C5FD), Color(0xFF1D4ED8)),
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
                val cylindrical = (1f - norm * norm * 0.78f).coerceIn(0.18f, 1f)
                drawLine(
                    color = Color(0xFF102A70).copy(alpha = 0.52f * cylindrical),
                    start = Offset(x, 4.dp.toPx()),
                    end = Offset(x, size.height - 4.dp.toPx()),
                    strokeWidth = 2.dp.toPx(),
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.36f * cylindrical),
                    start = Offset(x + 2.dp.toPx(), 4.dp.toPx()),
                    end = Offset(x + 2.dp.toPx(), size.height - 4.dp.toPx()),
                    strokeWidth = 1.dp.toPx(),
                )
            }

            // 圆柱两侧柔和立体明暗
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xFF172554).copy(alpha = 0.48f),
                        Color.Transparent,
                        Color.Transparent,
                        Color(0xFF172554).copy(alpha = 0.48f),
                    )
                )
            )
            // 电光爱马仕橙 (#FF5A1F) 中心刻度指示标
            drawLine(
                color = LifeColors.ElectricOrange,
                start = Offset(size.width * 0.5f, 0f),
                end = Offset(size.width * 0.5f, 9.dp.toPx()),
                strokeWidth = 3.dp.toPx(),
            )
            drawCircle(
                color = Color.White,
                radius = 1.5.dp.toPx(),
                center = Offset(size.width * 0.5f, 9.dp.toPx()),
            )
        }
    }
}

/**
 * 右下向日葵明黄 / 蜜橘 (#FF9F1C) 立体滚花曝光拨轮。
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
    val shape = RoundedCornerShape(12.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xFFE07A00),
                        LifeColors.TangerineWheel,
                        LifeColors.SunflowerBright,
                        LifeColors.TangerineWheel,
                        Color(0xFFE07A00),
                    )
                )
            )
            .border(
                width = 1.2.dp,
                color = Color(0xFFD97706),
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
                val cylindrical = (1f - norm * norm * 0.72f).coerceIn(0.22f, 1f)
                val highlight = (0.5f + 0.5f * sin(norm * 1.57f)).coerceIn(0.25f, 1f)
                drawLine(
                    color = Color(0xFFB45309).copy(alpha = 0.52f * cylindrical),
                    start = Offset(3.dp.toPx(), y),
                    end = Offset(size.width - 3.dp.toPx(), y),
                    strokeWidth = 2.dp.toPx(),
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.58f * highlight),
                    start = Offset(4.dp.toPx(), y + 2.dp.toPx()),
                    end = Offset(size.width - 4.dp.toPx(), y + 2.dp.toPx()),
                    strokeWidth = 1.dp.toPx(),
                )
            }

            // 垂直滚轮上下柔和立体收影
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF9A3412).copy(alpha = 0.36f),
                        Color.Transparent,
                        Color.Transparent,
                        Color(0xFF9A3412).copy(alpha = 0.36f),
                    )
                )
            )
        }
    }
}
