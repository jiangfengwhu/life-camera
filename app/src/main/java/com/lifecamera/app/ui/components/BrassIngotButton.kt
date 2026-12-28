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
 * 3D 立体哑光炭黑实体键帽主钮（用于显影落印「收入画册」）：
 * - 真实 4dp 深色 3D 挤压前立面侧壁（按压时压缩至 1dp）
 * - 顶部 1.2dp 亮白高光边 + 底部双层投影 + 物理弹簧回弹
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
        // 底部实心 3D 前立面侧壁 + 双层投影
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(top = restWall.dp)
                .drawBehind {
                    val cr = CornerRadius(20.dp.toPx())
                    drawRoundRect(
                        color = LifeColors.InkCharcoal.copy(alpha = 0.24f * (1f - press.value * 0.45f)),
                        topLeft = Offset(1.dp.toPx(), (4f - press.value * 2f).dp.toPx()),
                        size = size,
                        cornerRadius = cr,
                    )
                    drawRoundRect(
                        color = Color(0xFF0A0B0D),
                        size = size,
                        cornerRadius = cr,
                    )
                }
        )

        // 顶面 3D 哑光炭黑键帽
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .offset(y = dropDp)
                .height(52.dp)
                .clip(shape)
                .drawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF32343A),
                                LifeColors.DarkKeycap,
                                Color(0xFF141518),
                            ),
                            startY = 0f,
                            endY = size.height,
                        )
                    )
                }
                .border(
                    width = 1.2.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.32f),
                            Color.White.copy(alpha = 0.05f),
                            Color.Transparent,
                        )
                    ),
                    shape = shape,
                )
                .padding(horizontal = 42.dp),
        ) {
            Text(
                text = label,
                color = Color.White,
                fontFamily = LifeFonts.DisplaySerif,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.8.sp,
            )
        }
    }
}
