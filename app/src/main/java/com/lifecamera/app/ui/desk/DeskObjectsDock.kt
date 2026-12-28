package com.lifecamera.app.ui.desk

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.lifecamera.app.ui.components.DomedCeramicKeycap
import com.lifecamera.app.ui.components.SculptedShutterAssembly
import com.lifecamera.app.ui.components.ShutterGlyphStyle
import com.lifecamera.app.ui.theme.LifeColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * R14–R16 底部雕塑感 3D 实体硬件坞（DeskObjectsDock）：
 * - 底座：宽幅圆角哑光白瓷/银铝硬件底盘（占屏宽约 88%，圆角 28.dp，顶部 1.5dp 亮白斜切高光 + 底部实体厚度影）
 * - 左（C1-C3）：DomedCeramicKeycap 薄荷绿 (#10B981) 3D 立体陶瓷键帽，纯白星芒图标 + 「徽章」
 * - 中（C4-C6）：SculptedShutterAssembly 高出底座一截的 74dp 车削银环 + 电光橘红 (#FF4F17) 3D 球冠机械快门
 * - 右（C7-C9）：DomedCeramicKeycap 向日葵黄 (#FFB703) 3D 立体陶瓷键帽，深炭墨调节滑杆图标 + 「设置」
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
    val chassisShape = RoundedCornerShape(28.dp)

    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 14.dp)
            .height(92.dp),
    ) {
        // 宽幅哑光白瓷/银铝硬件底盘（约 88% 屏宽，28dp 圆角 + 顶部 1.5dp 亮白斜切高光 + 实体厚度影）
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(0.88f)
                .height(74.dp)
                .shadow(
                    elevation = 18.dp,
                    shape = chassisShape,
                    ambientColor = LifeColors.WarmShadow.copy(alpha = 0.44f),
                    spotColor = LifeColors.InkCharcoal.copy(alpha = 0.28f),
                )
                .clip(chassisShape)
                .drawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFFFCFBF8),
                                Color(0xFFF3F0E9),
                                Color(0xFFE7E2D7),
                            ),
                            startY = 0f,
                            endY = size.height,
                        )
                    )
                    // 底部 3dp 实体微暗倒角厚度边
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                LifeColors.WarmShadow.copy(alpha = 0.20f),
                            ),
                            startY = size.height - 6.dp.toPx(),
                            endY = size.height,
                        ),
                        topLeft = Offset(0f, size.height - 6.dp.toPx()),
                        size = size.copy(height = 6.dp.toPx()),
                    )
                }
                .border(
                    width = 1.5.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.96f),
                            LifeColors.DockHairline,
                            Color(0xFFD0C8BC),
                        )
                    ),
                    shape = chassisShape,
                )
                .padding(horizontal = 14.dp),
        ) {
            // 左侧 C1-C3：薄荷绿 (#10B981) 3D 立体陶瓷键帽「徽章」
            DomedCeramicKeycap(
                topColor = LifeColors.MintKeycapTop,
                topHighlightColor = LifeColors.MintKeycapHighlight,
                sideWallColor = LifeColors.MintKeycapWall,
                contentColor = Color.White,
                label = "徽章",
                onClick = onOpenRelicBox,
                width = 76.dp,
                height = 50.dp,
                cornerRadius = 18.dp,
            ) {
                BadgeStarRingIcon(color = Color.White)
            }

            // 中央为高出底座的 74dp 球冠快门总成预留居中空间
            Spacer(modifier = Modifier.width(82.dp))

            // 右侧 C7-C9：向日葵黄 (#FFB703) 3D 立体陶瓷键帽「设置」
            DomedCeramicKeycap(
                topColor = LifeColors.SunflowerYellow,
                topHighlightColor = LifeColors.SunflowerBright,
                sideWallColor = LifeColors.SunflowerWall,
                contentColor = LifeColors.InkCharcoal,
                label = "设置",
                onClick = onOpenWatch,
                width = 76.dp,
                height = 50.dp,
                cornerRadius = 18.dp,
            ) {
                SliderSettingsIcon(color = LifeColors.InkCharcoal)
            }
        }

        // 中央 C4-C6 绝对视觉重心：高出底座一截的 74dp 车削银环 + 电光橘红球冠机械快门
        SculptedShutterAssembly(
            tiltX = tiltX,
            tiltY = tiltY,
            onClick = onOpenCamera,
            diameter = 74.dp,
            glyphStyle = ShutterGlyphStyle.APERTURE,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(y = (-12).dp),
        )
    }
}

/**
 * 徽章键帽顶部纯白星芒矢量图标。
 */
@Composable
private fun BadgeStarRingIcon(color: Color) {
    Canvas(modifier = Modifier.size(19.dp)) {
        val strokePx = 1.65.dp.toPx()
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val outerR = size.minDimension * 0.44f

        drawCircle(
            color = color,
            radius = outerR,
            center = Offset(cx, cy),
            style = Stroke(width = strokePx),
        )

        val starOuter = outerR * 0.62f
        val starInner = outerR * 0.22f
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
            color = color,
            style = Stroke(width = 1.4.dp.toPx(), join = StrokeJoin.Round),
        )
    }
}

/**
 * 设置键帽深炭墨调节滑杆矢量图标。
 */
@Composable
private fun SliderSettingsIcon(color: Color) {
    Canvas(modifier = Modifier.size(19.dp)) {
        val strokePx = 1.7.dp.toPx()
        val knobR = 2.4.dp.toPx()
        val left = size.width * 0.12f
        val right = size.width * 0.88f

        val rows = listOf(
            0.26f to 0.36f,
            0.52f to 0.68f,
            0.78f to 0.42f,
        )
        rows.forEach { (yFrac, knobFrac) ->
            val y = size.height * yFrac
            val kx = left + (right - left) * knobFrac
            drawLine(
                color = color,
                start = Offset(left, y),
                end = Offset(right, y),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
            drawCircle(
                color = LifeColors.SunflowerBright,
                radius = knobR,
                center = Offset(kx, y),
            )
            drawCircle(
                color = color,
                radius = knobR,
                center = Offset(kx, y),
                style = Stroke(width = strokePx),
            )
        }
    }
}
