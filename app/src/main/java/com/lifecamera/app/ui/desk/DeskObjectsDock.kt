package com.lifecamera.app.ui.desk

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.shaders.MetalFinish
import com.lifecamera.app.shaders.brushedMetalBackground
import com.lifecamera.app.ui.theme.LifeColors
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 悬浮极简精密硬件胶囊坞（Floating Tactile Studio Dock）：
 * - 彻底摒弃廉价 Canvas 卡通简笔画器物
 * - 白瓷质感悬浮底座（#FFFFFF 92% 不透明 + 1dp #E8E4DC 精致描边 + 柔和暖灰弥散影，圆角 36.dp）
 * - 左「徽章」：2dp 精密几何圆环星芒矢量图标 + 11sp 小字
 * - 中「快门」：高出胶囊一截的 68dp 立体 Teenage Engineering / Pico Cam 电光爱马仕橙 (#FF4D1A) 实体机械快门键
 *   （外圈 AGSL 哑光银铝车削环 #EAE7E0 + 内芯高饱和电光橙立体凸面按键 + 顶部微妙高光弧 + 居中纯白精密光圈符号）
 * - 右「设置」：2dp 精密机械旋钮/星盘矢量图标 + 11sp 小字
 */
@Composable
fun DeskObjectsDock(
    tiltX: Float,
    tiltY: Float,
    onOpenRelicBox: () -> Unit,
    onOpenCamera: () -> Unit,
    onOpenWatch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 14.dp)
            .height(78.dp),
    ) {
        // 白瓷质感悬浮胶囊底座
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .width(284.dp)
                .height(62.dp)
                .shadow(
                    elevation = 14.dp,
                    shape = RoundedCornerShape(36.dp),
                    ambientColor = LifeColors.WarmShadow.copy(alpha = 0.36f),
                    spotColor = LifeColors.WarmShadow.copy(alpha = 0.36f),
                )
                .clip(RoundedCornerShape(36.dp))
                .background(LifeColors.PureGalleryWhite.copy(alpha = 0.92f))
                .border(1.dp, LifeColors.DockHairline, RoundedCornerShape(36.dp))
                .padding(horizontal = 26.dp),
        ) {
            // 左侧入口：「徽章」
            DockPrecisionAction(
                label = "徽章",
                onClick = onOpenRelicBox,
            ) {
                BadgeStarRingIcon()
            }

            // 中央为 68dp 悬浮立体快门键预留空间
            Spacer(modifier = Modifier.width(76.dp))

            // 右侧入口：「设置」
            DockPrecisionAction(
                label = "设置",
                onClick = onOpenWatch,
            ) {
                AstrolabeDialIcon()
            }
        }

        // 中央绝对主角：高出胶囊一截的 68dp TE / Pico Cam 电光爱马仕橙立体机械快门键
        StudioShutterButton(
            tiltX = tiltX,
            tiltY = tiltY,
            onClick = onOpenCamera,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(y = (-8).dp),
        )
    }
}

@Composable
private fun DockPrecisionAction(
    label: String,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    val press = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .size(width = 58.dp, height = 52.dp)
            .graphicsLayer {
                val s = 1f - press.value * 0.08f
                scaleX = s
                scaleY = s
            }
            .pointerInput(onClick) {
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            press.animateTo(1f, spring(stiffness = Spring.StiffnessHigh, dampingRatio = 0.72f))
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            press.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.58f))
                        }
                        if (released) onClick()
                    }
                )
            },
    ) {
        icon()
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            color = LifeColors.InkCharcoal.copy(alpha = 0.86f),
            fontFamily = LifeFonts.DisplaySerif,
            fontWeight = FontWeight.Normal,
            fontSize = 11.sp,
            letterSpacing = 0.8.sp,
        )
    }
}

/**
 * 干净精密的 2dp 几何圆环星芒矢量图标（徽章入口）。
 */
@Composable
private fun BadgeStarRingIcon() {
    Canvas(modifier = Modifier.size(22.dp)) {
        val strokePx = 1.8.dp.toPx()
        val ink = LifeColors.InkCharcoal
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val outerR = size.minDimension * 0.44f

        // 外几何圆环
        drawCircle(
            color = ink,
            radius = outerR,
            center = Offset(cx, cy),
            style = Stroke(width = strokePx),
        )

        // 中央精密四角星芒
        val starOuter = outerR * 0.58f
        val starInner = outerR * 0.20f
        val starPath = Path().apply {
            for (i in 0 until 8) {
                val angle = -PI / 2.0 + i * (PI / 4.0)
                val r = if (i % 2 == 0) starOuter else starInner
                val x = cx + (cos(angle) * r).toFloat()
                val y = cy + (sin(angle) * r).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        drawPath(
            path = starPath,
            color = ink,
            style = Stroke(width = 1.5.dp.toPx(), join = StrokeJoin.Round),
        )
    }
}

/**
 * 干净精密的 2dp 机械旋钮/星盘矢量图标（设置入口）。
 */
@Composable
private fun AstrolabeDialIcon() {
    Canvas(modifier = Modifier.size(22.dp)) {
        val strokePx = 1.8.dp.toPx()
        val ink = LifeColors.InkCharcoal
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val outerR = size.minDimension * 0.43f

        // 外精密旋钮环
        drawCircle(
            color = ink,
            radius = outerR,
            center = Offset(cx, cy),
            style = Stroke(width = strokePx),
        )
        // 四向精密刻度短线
        val tickInner = outerR * 0.66f
        for (i in 0 until 4) {
            val angle = i * (PI / 2.0)
            drawLine(
                color = ink,
                start = Offset(cx + (cos(angle) * tickInner).toFloat(), cy + (sin(angle) * tickInner).toFloat()),
                end = Offset(cx + (cos(angle) * outerR).toFloat(), cy + (sin(angle) * outerR).toFloat()),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        // 中央星盘指针对角针与轴心
        drawCircle(
            color = ink,
            radius = 2.2.dp.toPx(),
            center = Offset(cx, cy),
        )
        drawLine(
            color = ink,
            start = Offset(cx, cy),
            end = Offset(cx + outerR * 0.44f, cy - outerR * 0.44f),
            strokeWidth = 1.6.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

/**
 * 68dp 立体 Teenage Engineering / Pico Cam 电光爱马仕橙 (#FF4D1A) 实体机械快门键：
 * - 外圈：AGSL 哑光银铝车削环 (#EAE7E0)
 * - 内芯：高饱和电光橙立体凸面按键 + 顶部微妙高光弧 + 底部暖橙弥散投影 + 居中纯白精密光圈符号
 * - 按压时真实物理下沉回弹
 */
@Composable
private fun StudioShutterButton(
    tiltX: Float,
    tiltY: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val press = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(68.dp)
            .graphicsLayer {
                val s = 1f - press.value * 0.075f
                scaleX = s
                scaleY = s
                translationY = press.value * 4.5f
            }
            .shadow(
                elevation = (14f - press.value * 5f).dp,
                shape = CircleShape,
                ambientColor = LifeColors.ElectricOrange.copy(alpha = 0.62f),
                spotColor = LifeColors.ElectricOrange.copy(alpha = 0.62f),
            )
            .clip(CircleShape)
            .brushedMetalBackground(
                finish = MetalFinish.CREAM_ANODIZED,
                lightOffset = 0.14f,
                tiltX = tiltX,
                tiltY = tiltY,
            )
            .border(1.2.dp, Color.White.copy(alpha = 0.92f), CircleShape)
            .padding(5.5.dp)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFF6E42),
                        LifeColors.ElectricOrange,
                        LifeColors.ElectricOrangeDeep,
                    ),
                    center = Offset(34f, 24f),
                    radius = 120f,
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.32f), CircleShape)
            .pointerInput(onClick) {
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            press.animateTo(1f, spring(stiffness = Spring.StiffnessHigh, dampingRatio = 0.72f))
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            press.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.54f))
                        }
                        if (released) onClick()
                    }
                )
            },
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            // 顶部微妙物理凸面高光弧
            drawArc(
                color = Color.White.copy(alpha = 0.42f),
                startAngle = 218f,
                sweepAngle = 104f,
                useCenter = false,
                topLeft = Offset(4.dp.toPx(), 4.dp.toPx()),
                size = Size(size.width - 8.dp.toPx(), size.height - 8.dp.toPx()),
                style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
            )

            // 居中纯白精密光圈符号
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val outerR = 10.5.dp.toPx()
            val innerR = 4.6.dp.toPx()
            val white = Color.White.copy(alpha = 0.95f)
            val stroke = 1.6.dp.toPx()

            drawCircle(
                color = white,
                radius = outerR,
                center = Offset(cx, cy),
                style = Stroke(width = stroke),
            )
            drawCircle(
                color = white,
                radius = innerR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.3.dp.toPx()),
            )
            // 6 片精密光圈切线
            for (i in 0 until 6) {
                val a = i * (PI / 3.0) - PI / 6.0
                val p1 = Offset(cx + (cos(a) * innerR).toFloat(), cy + (sin(a) * innerR).toFloat())
                val tangent = a + PI / 2.2
                val p2 = Offset(
                    p1.x + (cos(tangent) * (outerR * 0.78f)).toFloat(),
                    p1.y + (sin(tangent) * (outerR * 0.78f)).toFloat(),
                )
                drawLine(
                    color = white.copy(alpha = 0.9f),
                    start = p1,
                    end = p2,
                    strokeWidth = 1.25.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
