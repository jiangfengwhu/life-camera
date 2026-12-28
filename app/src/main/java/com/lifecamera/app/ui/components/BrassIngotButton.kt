package com.lifecamera.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.shaders.MetalFinish
import com.lifecamera.app.shaders.brushedMetalBackground
import com.lifecamera.app.ui.theme.LifeColors
import kotlinx.coroutines.launch

/**
 * 高饱和克莱因钴蓝 (#2563EB) 立体铆钉釉面铸锭按钮：
 * AGSL 彩色阳极氧化扫光 + 四角高光铆钉 + 纯白加粗文字 + Z 轴阻尼回弹。
 */
@Composable
fun BrassIngotButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
) {
    val pressScale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val shape = RoundedCornerShape(14.dp)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(52.dp)
            .graphicsLayer {
                scaleX = pressScale.value
                scaleY = pressScale.value
                translationY = (1f - pressScale.value) * 32f
            }
            .shadow(
                elevation = (12f * pressScale.value).dp,
                shape = shape,
                ambientColor = LifeColors.KleinBlue,
                spotColor = LifeColors.KleinBlue,
            )
            .clip(shape)
            .brushedMetalBackground(
                finish = MetalFinish.KLEIN_COBALT,
                lightOffset = 0.18f,
                tiltX = tiltX,
                tiltY = tiltY,
            )
            .border(
                width = 1.4.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.78f),
                        LifeColors.KleinBlueDeep,
                    )
                ),
                shape = shape,
            )
            .pointerInput(onClick) {
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            pressScale.animateTo(
                                0.94f,
                                spring(stiffness = Spring.StiffnessHigh, dampingRatio = 0.7f),
                            )
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            pressScale.animateTo(
                                1f,
                                spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.55f),
                            )
                        }
                        if (released) onClick()
                    }
                )
            }
            .padding(horizontal = 32.dp)
    ) {
        // 四角高光铆钉
        Canvas(modifier = Modifier.matchParentSize()) {
            val inset = 9.dp.toPx()
            val radius = 2.4.dp.toPx()
            val corners = listOf(
                Offset(inset, inset),
                Offset(size.width - inset, inset),
                Offset(inset, size.height - inset),
                Offset(size.width - inset, size.height - inset),
            )
            for (c in corners) {
                drawCircle(color = Color(0xFF102A70).copy(alpha = 0.55f), radius = radius + 0.8f, center = c + Offset(0f, 1f))
                drawCircle(color = LifeColors.SunflowerBright, radius = radius, center = c)
            }
        }

        Text(
            text = label,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.6.sp,
        )
    }
}
