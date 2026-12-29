package com.lifecamera.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.ui.theme.LifeColors
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.launch

/**
 * 博物馆同源「拉丝黄铜细边 + 暖黑曜石釉面」3D 实体主钮（用于暗房显影「装裱入馆」）：
 * - 真实 4.2dp 深黑曜石 3D 挤压前立面侧壁（按压时弹簧压缩至 1dp）
 * - 拉丝黄铜 1.2dp 渐变细边 + 顶部微弧釉面高光 + 暖香槟金衬线铭文
 */
@Composable
fun BrassIngotButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
) {
    val press = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val shape = RoundedCornerShape(20.dp)
    val restWall = 4.2f
    val pressedWall = 1.0f
    val dropDp = ((restWall - pressedWall) * press.value).dp

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier
            .height(56.dp)
            .pointerInput(onClick) {
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            press.animateTo(1f, spring(stiffness = Spring.StiffnessHigh, dampingRatio = 0.72f))
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            press.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.56f))
                        }
                        if (released) onClick()
                    }
                )
            }
    ) {
        // 底部实心 3D 暖黑曜石前立面侧壁 + 双层漫反射投影
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(top = restWall.dp)
                .drawBehind {
                    val cr = CornerRadius(20.dp.toPx())
                    drawRoundRect(
                        color = Color(0xFF1F1810).copy(alpha = 0.28f * (1f - press.value * 0.45f)),
                        topLeft = Offset(1.dp.toPx(), (4.5f - press.value * 2.2f).dp.toPx()),
                        size = size,
                        cornerRadius = cr,
                    )
                    drawRoundRect(
                        color = Color(0xFF15120F),
                        size = size,
                        cornerRadius = cr,
                    )
                }
        )

        // 顶面暖黑曜石釉面 + 拉丝黄铜细边键帽
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .offset(y = dropDp)
                .height(52.dp)
                .clip(shape)
                .drawBehind {
                    // 暖黑曜石深釉面渐变（随陀螺仪微微偏移受光重心）
                    val lightShiftX = (tiltX * 0.18f).coerceIn(-0.22f, 0.22f)
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF393129),
                                Color(0xFF27221D),
                                Color(0xFF191613),
                            ),
                            start = Offset(size.width * (0.35f + lightShiftX), 0f),
                            end = Offset(size.width * (0.65f - lightShiftX), size.height),
                        )
                    )
                    // 顶部柔和暖釉反光带
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFFFFF1CF).copy(alpha = 0.14f),
                                Color.Transparent,
                            ),
                            startY = 0f,
                            endY = size.height * 0.48f,
                        ),
                        cornerRadius = CornerRadius(20.dp.toPx()),
                    )
                }
                .border(
                    width = 1.2.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFFE7CA8C),
                            Color(0xFFC4A05C),
                            Color(0xFF8C6E37),
                            Color(0xFFD9BA78),
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(240f, 90f),
                    ),
                    shape = shape,
                )
                .padding(horizontal = 42.dp),
        ) {
            Text(
                text = label,
                color = Color(0xFFF6EAD0),
                fontFamily = LifeFonts.DisplaySerif,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.8.sp,
            )
        }
    }
}
