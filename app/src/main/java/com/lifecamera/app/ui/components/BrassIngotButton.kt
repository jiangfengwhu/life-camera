package com.lifecamera.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
 * 现代日韩风 3D 立体炭黑实体主胶囊按钮（用于显影页「挂上墙～」）：
 * - 真实 3.8dp 立体前立面侧壁（按压时弹簧压缩至 1dp，干脆利落机械触感）
 * - 极简炭黑顶面 + 多巴胺电光橙活力圆点点缀 + 顶部柔和白釉高光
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
    val shape = RoundedCornerShape(999.dp)
    val restWall = 3.8f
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
        // 底部实心 3D 炭黑前立面侧壁 + 柔和空气感投影
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(top = restWall.dp)
                .drawBehind {
                    val cr = CornerRadius(size.height * 0.5f)
                    drawRoundRect(
                        color = Color(0xFF1A1C20).copy(alpha = 0.22f * (1f - press.value * 0.45f)),
                        topLeft = Offset(0f, (4.0f - press.value * 2.0f).dp.toPx()),
                        size = size,
                        cornerRadius = cr,
                    )
                    drawRoundRect(
                        color = Color(0xFF121316),
                        size = size,
                        cornerRadius = cr,
                    )
                }
        )

        // 顶面现代炭黑胶囊键帽 + 电光橙活力点缀
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .offset(y = dropDp)
                .height(52.dp)
                .clip(shape)
                .drawBehind {
                    val lightShiftX = (tiltX * 0.16f).coerceIn(-0.20f, 0.20f)
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF33363C),
                                Color(0xFF23252A),
                                Color(0xFF1A1C20),
                            ),
                            start = Offset(size.width * (0.35f + lightShiftX), 0f),
                            end = Offset(size.width * (0.65f - lightShiftX), size.height),
                        )
                    )
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.14f),
                                Color.Transparent,
                            ),
                            startY = 0f,
                            endY = size.height * 0.48f,
                        ),
                        cornerRadius = CornerRadius(size.height * 0.5f),
                    )
                }
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.24f),
                            Color.Transparent,
                        ),
                    ),
                    shape = shape,
                )
                .padding(horizontal = 36.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(LifeColors.ElectricOrange),
            )
            Text(
                text = label,
                color = Color.White,
                fontFamily = LifeFonts.DisplaySerif,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.0.sp,
            )
        }
    }
}
