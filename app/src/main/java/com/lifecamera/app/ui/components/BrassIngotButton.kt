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
 * Riveted antique brass ingot button with AGSL brushed brass finish and Z-axis spring depression.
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
    val shape = RoundedCornerShape(10.dp)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(50.dp)
            .graphicsLayer {
                scaleX = pressScale.value
                scaleY = pressScale.value
                translationY = (1f - pressScale.value) * 32f
            }
            .shadow(
                elevation = (10f * pressScale.value).dp,
                shape = shape,
                ambientColor = Color.Black,
                spotColor = Color.Black,
            )
            .clip(shape)
            .brushedMetalBackground(
                finish = MetalFinish.ANTIQUE_BRASS,
                lightOffset = 0.15f,
                tiltX = tiltX,
                tiltY = tiltY,
            )
            .border(
                width = 1.2.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFF0D49B),
                        LifeColors.BrassDark,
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
            .padding(horizontal = 28.dp)
    ) {
        // 4 corner brass rivets
        Canvas(modifier = Modifier.matchParentSize()) {
            val inset = 8.dp.toPx()
            val radius = 2.4.dp.toPx()
            val corners = listOf(
                Offset(inset, inset),
                Offset(size.width - inset, inset),
                Offset(inset, size.height - inset),
                Offset(size.width - inset, size.height - inset),
            )
            for (c in corners) {
                drawCircle(color = Color(0xFF3E2A10), radius = radius + 0.8f, center = c + Offset(0f, 1f))
                drawCircle(color = Color(0xFFEBD097), radius = radius, center = c)
            }
        }

        Text(
            text = label,
            color = Color(0xFF1F1408),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.4.sp,
        )
    }
}
