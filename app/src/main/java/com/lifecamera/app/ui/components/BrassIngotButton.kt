package com.lifecamera.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.ui.theme.LifeColors
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.launch

/**
 * 极净高级深炭墨 (#141413) 立体胶囊主钮（对标 Ben Journal / Canopi / Any Distance）：
 * 纯白 LXGWWenKai 排印 + 顶部微妙高光边 + 物理按压弹簧回弹。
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
    val shape = RoundedCornerShape(999.dp)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(52.dp)
            .graphicsLayer {
                scaleX = pressScale.value
                scaleY = pressScale.value
                translationY = (1f - pressScale.value) * 28f
            }
            .shadow(
                elevation = (12f * pressScale.value).dp,
                shape = shape,
                ambientColor = LifeColors.InkCharcoal.copy(alpha = 0.35f),
                spotColor = LifeColors.InkCharcoal.copy(alpha = 0.35f),
            )
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF232321),
                        LifeColors.InkCharcoal,
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.22f),
                        Color.Transparent,
                    )
                ),
                shape = shape,
            )
            .pointerInput(onClick) {
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            pressScale.animateTo(
                                0.95f,
                                spring(stiffness = Spring.StiffnessHigh, dampingRatio = 0.72f),
                            )
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            pressScale.animateTo(
                                1f,
                                spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.58f),
                            )
                        }
                        if (released) onClick()
                    }
                )
            }
            .padding(horizontal = 40.dp)
    ) {
        Text(
            text = label,
            color = Color.White,
            fontFamily = LifeFonts.DisplaySerif,
            fontSize = 16.sp,
            fontWeight = FontWeight.Normal,
            letterSpacing = 1.8.sp,
        )
    }
}
