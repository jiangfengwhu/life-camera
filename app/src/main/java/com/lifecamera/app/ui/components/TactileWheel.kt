package com.lifecamera.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.lifecamera.app.shaders.MetalFinish
import com.lifecamera.app.shaders.brushedMetalBackground
import com.lifecamera.app.ui.theme.LifeColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * 下沉嵌入机身的内凹银铝滚花变焦轮（HorizontalKnurledWheel）：
 * - 彻底移除覆盖着色器的半透明遮罩，直接显露高对比度 AGSL 银铝金属光泽
 * - 锐利金属竖脊 + 凹槽顶底内阴影 + 单道电光橙中心刻度条
 * - 驱动 CameraX 实时变焦并触发棘轮微触觉反馈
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
                finish = MetalFinish.OBSIDIAN_STEEL,
                lightOffset = scrollPhase * 0.10f,
                tiltX = tiltX,
                tiltY = tiltY,
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        LifeColors.InkCharcoal.copy(alpha = 0.28f),
                        Color.White.copy(alpha = 0.85f),
                    )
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
            val ridgeCount = 21
            val step = size.width / ridgeCount
            val phasePx = (scrollPhase * 12f) % step

            // 锐利金属竖脊（深沟槽 + 亮白反光棱线）
            for (i in -1..ridgeCount + 1) {
                val x = i * step + phasePx
                if (x < -4f || x > size.width + 4f) continue
                val norm = ((x / size.width) - 0.5f) * 2f
                val cylindrical = (1f - norm * norm * 0.65f).coerceIn(0.26f, 1f)
                drawLine(
                    color = Color(0xFF4A4E57).copy(alpha = 0.58f * cylindrical),
                    start = Offset(x, 4.dp.toPx()),
                    end = Offset(x, size.height - 4.dp.toPx()),
                    strokeWidth = 1.4.dp.toPx(),
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.82f * cylindrical),
                    start = Offset(x + 1.5.dp.toPx(), 4.dp.toPx()),
                    end = Offset(x + 1.5.dp.toPx(), size.height - 4.dp.toPx()),
                    strokeWidth = 0.95.dp.toPx(),
                )
            }

            // 圆柱左右曲率收暗影
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        LifeColors.InkCharcoal.copy(alpha = 0.32f),
                        Color.Transparent,
                        Color.Transparent,
                        LifeColors.InkCharcoal.copy(alpha = 0.32f),
                    )
                )
            )

            // 凹槽顶底内阴影，凸显真正下沉嵌入机身
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        LifeColors.InkCharcoal.copy(alpha = 0.28f),
                        Color.Transparent,
                    ),
                    startY = 0f,
                    endY = size.height * 0.34f,
                ),
                size = Size(size.width, size.height * 0.34f),
            )
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        LifeColors.InkCharcoal.copy(alpha = 0.22f),
                    ),
                    startY = size.height * 0.70f,
                    endY = size.height,
                ),
                topLeft = Offset(0f, size.height * 0.70f),
                size = Size(size.width, size.height * 0.30f),
            )

            // 单道电光橘红中心精密刻度条
            drawLine(
                color = LifeColors.ElectricOrange,
                start = Offset(size.width * 0.5f, 2.5.dp.toPx()),
                end = Offset(size.width * 0.5f, size.height - 2.5.dp.toPx()),
                strokeWidth = 2.2.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * 3D 立体向日葵金黄（#FFB703）圆形滚花曝光旋钮（CircularExposureDial）：
 * - 锯齿金属外环 + 立体微凸金盘 + 随曝光值真实旋转的深炭墨刻度圆点
 * - 上下滑动即可顺滑旋转调节 EV，并伴随清脆棘轮音效与触觉反馈
 */
@Composable
fun CircularExposureDial(
    index: Int,
    indexRange: IntRange,
    onIndexChange: (Int) -> Unit,
    onDetentTick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var accumulatedPx by remember { mutableFloatStateOf(0f) }
    val span = (indexRange.last - indexRange.first).coerceAtLeast(1)
    val normalized = ((index - indexRange.first).toFloat() / span.toFloat()).coerceIn(0f, 1f)
    // 从 -135° 到 +135° 旋转映射
    val dialAngleRad = ((-135f + normalized * 270f) * PI / 180.0) - PI / 2.0

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .shadow(
                elevation = 10.dp,
                shape = CircleShape,
                ambientColor = LifeColors.WarmShadow.copy(alpha = 0.45f),
                spotColor = LifeColors.InkCharcoal.copy(alpha = 0.36f),
            )
            .clip(CircleShape)
            .drawBehind {
                // 底部金属厚度底座
                drawCircle(color = LifeColors.SunflowerWall)
            }
            .pointerInput(indexRange, index) {
                detectVerticalDragGestures { change, dragAmount ->
                    change.consume()
                    accumulatedPx -= dragAmount
                    val stepPx = 16f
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
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val outerR = size.minDimension * 0.5f

            // 外圈精密锯齿滚花金属环
            val toothCount = 32
            for (i in 0 until toothCount) {
                val a = dialAngleRad + i * (2.0 * PI / toothCount)
                val p1 = Offset(cx + (cos(a) * (outerR * 0.80f)).toFloat(), cy + (sin(a) * (outerR * 0.80f)).toFloat())
                val p2 = Offset(cx + (cos(a) * (outerR * 0.99f)).toFloat(), cy + (sin(a) * (outerR * 0.99f)).toFloat())
                val lightFactor = ((cos(a + PI * 0.75) + 1.0) * 0.5).toFloat()
                val toothColor = if (i % 2 == 0) {
                    Color(0xFFFFE082).copy(alpha = 0.45f + lightFactor * 0.5f)
                } else {
                    Color(0xFF9C5D00).copy(alpha = 0.55f + (1f - lightFactor) * 0.35f)
                }
                drawLine(
                    color = toothColor,
                    start = p1,
                    end = p2,
                    strokeWidth = 2.0.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            // 中央立体微凸向日葵金盘（左上 40° 主光球面渐变）
            val diskR = outerR * 0.82f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFE58F),
                        LifeColors.SunflowerYellow,
                        LifeColors.SunflowerDeep,
                    ),
                    center = Offset(cx - diskR * 0.28f, cy - diskR * 0.28f),
                    radius = diskR * 1.45f,
                ),
                radius = diskR,
                center = Offset(cx, cy),
            )

            // 顶部弧形金属倒角高光边
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.82f),
                        Color.Transparent,
                        Color(0xFF8C5200).copy(alpha = 0.48f),
                    ),
                    start = Offset(cx - diskR, cy - diskR),
                    end = Offset(cx + diskR, cy + diskR),
                ),
                radius = diskR - 0.8.dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = 1.6.dp.toPx()),
            )

            // 随曝光值真实旋转的深炭墨指示刻度圆点
            val dotDist = diskR * 0.56f
            val dotCenter = Offset(
                cx + (cos(dialAngleRad) * dotDist).toFloat(),
                cy + (sin(dialAngleRad) * dotDist).toFloat(),
            )
            // 凹陷圆点亮边与深炭墨点芯
            drawCircle(
                color = Color.White.copy(alpha = 0.55f),
                radius = 4.2.dp.toPx(),
                center = Offset(dotCenter.x + 0.6.dp.toPx(), dotCenter.y + 0.8.dp.toPx()),
            )
            drawCircle(
                color = LifeColors.InkCharcoal,
                radius = 3.8.dp.toPx(),
                center = dotCenter,
            )

            // 中央精密轴心微环
            drawCircle(
                color = Color(0xFFB56E00).copy(alpha = 0.42f),
                radius = diskR * 0.22f,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
    }
}
