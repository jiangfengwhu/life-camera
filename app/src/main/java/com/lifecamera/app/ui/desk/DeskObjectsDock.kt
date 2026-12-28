package com.lifecamera.app.ui.desk

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.ui.theme.LifeColors
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Bottom workbench dock holding 3 light-3D physical objects:
 * - Left: 徽章匣 (Walnut Relic Box)
 * - Center (primary): 人生相机 (Rangefinder Camera)
 * - Right: 星盘怀表 (Astrolabe Pocket Watch)
 * Each object depresses along the Z axis with tightening shadow on press.
 */
@Composable
fun DeskObjectsDock(
    onOpenRelicBox: () -> Unit,
    onOpenCamera: () -> Unit,
    onOpenWatch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.Bottom,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        TactileDeskObject(
            label = "徽章匣",
            width = 88.dp,
            height = 72.dp,
            onClick = onOpenRelicBox,
        ) { pressProgress ->
            RelicBoxMiniature(pressProgress = pressProgress)
        }

        TactileDeskObject(
            label = "人生相机",
            width = 132.dp,
            height = 92.dp,
            onClick = onOpenCamera,
        ) { pressProgress ->
            RangefinderCameraMiniature(pressProgress = pressProgress)
        }

        TactileDeskObject(
            label = "星盘怀表",
            width = 88.dp,
            height = 72.dp,
            onClick = onOpenWatch,
        ) { pressProgress ->
            AstrolabeWatchMiniature(pressProgress = pressProgress)
        }
    }
}

@Composable
private fun TactileDeskObject(
    label: String,
    width: Dp,
    height: Dp,
    onClick: () -> Unit,
    content: @Composable (pressProgress: Float) -> Unit,
) {
    val press = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .pointerInput(onClick) {
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            press.animateTo(
                                1f,
                                spring(stiffness = Spring.StiffnessHigh, dampingRatio = 0.72f),
                            )
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            press.animateTo(
                                0f,
                                spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.56f),
                            )
                        }
                        if (released) onClick()
                    }
                )
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = width, height = height)
                .graphicsLayer {
                    val s = 1f - press.value * 0.065f
                    scaleX = s
                    scaleY = s
                    translationY = press.value * 6f
                }
        ) {
            content(press.value)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            color = LifeColors.WarmIvoryMuted,
            fontSize = 12.sp,
            letterSpacing = 0.8.sp,
        )
    }
}

@Composable
private fun RelicBoxMiniature(pressProgress: Float) {
    Canvas(modifier = Modifier.size(width = 82.dp, height = 66.dp)) {
        val shadowOffset = (8f * (1f - pressProgress * 0.6f)).dp.toPx()
        // Contact shadow
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.55f - pressProgress * 0.12f),
            topLeft = Offset(6.dp.toPx(), 10.dp.toPx() + shadowOffset),
            size = Size(size.width - 12.dp.toPx(), size.height - 18.dp.toPx()),
            cornerRadius = CornerRadius(10.dp.toPx()),
        )
        // Walnut box body
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF4B3221), Color(0xFF281910), Color(0xFF1B100A))
            ),
            topLeft = Offset(6.dp.toPx(), 8.dp.toPx()),
            size = Size(size.width - 12.dp.toPx(), size.height - 16.dp.toPx()),
            cornerRadius = CornerRadius(9.dp.toPx()),
        )
        // Lid seam
        drawLine(
            color = Color(0xFF0E0805),
            start = Offset(8.dp.toPx(), size.height * 0.56f),
            end = Offset(size.width - 8.dp.toPx(), size.height * 0.56f),
            strokeWidth = 1.6.dp.toPx(),
        )
        // Brass clasp in center
        val claspW = 14.dp.toPx()
        val claspH = 11.dp.toPx()
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(LifeColors.BrassBright, LifeColors.BrassDark)),
            topLeft = Offset((size.width - claspW) / 2f, size.height * 0.46f),
            size = Size(claspW, claspH),
            cornerRadius = CornerRadius(2.5.dp.toPx()),
        )
        // Subtle bevel highlight
        drawRoundRect(
            color = Color(0xFF7D593D).copy(alpha = 0.45f),
            topLeft = Offset(6.dp.toPx(), 8.dp.toPx()),
            size = Size(size.width - 12.dp.toPx(), size.height - 16.dp.toPx()),
            cornerRadius = CornerRadius(9.dp.toPx()),
            style = Stroke(width = 1.dp.toPx()),
        )
    }
}

@Composable
private fun RangefinderCameraMiniature(pressProgress: Float) {
    Canvas(modifier = Modifier.size(width = 124.dp, height = 84.dp)) {
        val shadowOffset = (10f * (1f - pressProgress * 0.6f)).dp.toPx()
        // Ground shadow
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.62f - pressProgress * 0.14f),
            topLeft = Offset(8.dp.toPx(), 18.dp.toPx() + shadowOffset),
            size = Size(size.width - 16.dp.toPx(), size.height - 22.dp.toPx()),
            cornerRadius = CornerRadius(14.dp.toPx()),
        )

        // Brass shutter release button on top right
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(LifeColors.BrassBright, LifeColors.BrassDark)),
            topLeft = Offset(size.width - 34.dp.toPx(), 8.dp.toPx()),
            size = Size(16.dp.toPx(), 8.dp.toPx()),
            cornerRadius = CornerRadius(3.dp.toPx()),
        )
        // Top brushed titanium deck
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color(0xFF3E424A), Color(0xFF636873), Color(0xFF363940))
            ),
            topLeft = Offset(8.dp.toPx(), 14.dp.toPx()),
            size = Size(size.width - 16.dp.toPx(), 18.dp.toPx()),
            cornerRadius = CornerRadius(10.dp.toPx()),
        )
        // Leatherette obsidian chassis body
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF202227), Color(0xFF101114))
            ),
            topLeft = Offset(8.dp.toPx(), 26.dp.toPx()),
            size = Size(size.width - 16.dp.toPx(), size.height - 34.dp.toPx()),
            cornerRadius = CornerRadius(11.dp.toPx()),
        )
        // Rangefinder optical window (top left)
        drawRoundRect(
            color = Color(0xFF0A0C10),
            topLeft = Offset(20.dp.toPx(), 18.dp.toPx()),
            size = Size(16.dp.toPx(), 9.dp.toPx()),
            cornerRadius = CornerRadius(2.dp.toPx()),
        )
        // Machined 3D lens barrel
        val lensCenter = Offset(size.width * 0.54f, size.height * 0.58f)
        val outerR = 23.dp.toPx()
        drawCircle(
            color = Color.Black.copy(alpha = 0.6f),
            radius = outerR + 2.dp.toPx(),
            center = lensCenter + Offset(0f, 3.dp.toPx()),
        )
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF6B707B), Color(0xFF1D1F24), Color(0xFF474B54)),
                start = lensCenter - Offset(outerR, outerR),
                end = lensCenter + Offset(outerR, outerR),
            ),
            radius = outerR,
            center = lensCenter,
        )
        // Brass accent ring
        drawCircle(
            color = LifeColors.BrassMid,
            radius = outerR * 0.82f,
            center = lensCenter,
            style = Stroke(width = 1.6.dp.toPx()),
        )
        // Deep optical glass element
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF233042), Color(0xFF0B0E14), Color(0xFF050608)),
                center = lensCenter - Offset(4.dp.toPx(), 4.dp.toPx()),
                radius = outerR * 0.72f,
            ),
            radius = outerR * 0.72f,
            center = lensCenter,
        )
        // Lens specular glint
        drawCircle(
            color = Color(0xFFE7DFC9).copy(alpha = 0.75f),
            radius = 3.2.dp.toPx(),
            center = lensCenter - Offset(6.dp.toPx(), 6.dp.toPx()),
        )
    }
}

@Composable
private fun AstrolabeWatchMiniature(pressProgress: Float) {
    Canvas(modifier = Modifier.size(width = 72.dp, height = 66.dp)) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.56f
        val radius = 24.dp.toPx()
        val shadowOffset = (7f * (1f - pressProgress * 0.6f)).dp.toPx()

        // Contact shadow
        drawCircle(
            color = Color.Black.copy(alpha = 0.55f - pressProgress * 0.12f),
            radius = radius,
            center = Offset(cx, cy + shadowOffset),
        )
        // Top watch crown + bow
        drawRoundRect(
            brush = Brush.horizontalGradient(listOf(LifeColors.BrassDark, LifeColors.BrassBright, LifeColors.BrassDark)),
            topLeft = Offset(cx - 5.dp.toPx(), cy - radius - 8.dp.toPx()),
            size = Size(10.dp.toPx(), 9.dp.toPx()),
            cornerRadius = CornerRadius(3.dp.toPx()),
        )
        // Brass watch bezel
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFFE8C882), LifeColors.BrassMid, LifeColors.BrassDark),
                start = Offset(cx - radius, cy - radius),
                end = Offset(cx + radius, cy + radius),
            ),
            radius = radius,
            center = Offset(cx, cy),
        )
        // Deep dial face
        drawCircle(
            color = Color(0xFF141218),
            radius = radius * 0.82f,
            center = Offset(cx, cy),
        )
        // Astrolabe inner orbit ring & 8 ticks
        drawCircle(
            color = LifeColors.BrassMid.copy(alpha = 0.65f),
            radius = radius * 0.52f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.dp.toPx()),
        )
        for (i in 0 until 8) {
            val a = i * PI / 4.0
            val p1 = Offset(cx + (cos(a) * radius * 0.62f).toFloat(), cy + (sin(a) * radius * 0.62f).toFloat())
            val p2 = Offset(cx + (cos(a) * radius * 0.76f).toFloat(), cy + (sin(a) * radius * 0.76f).toFloat())
            drawLine(LifeColors.BrassBright, p1, p2, strokeWidth = 1.2.dp.toPx())
        }
        // Center star pivot
        drawCircle(color = LifeColors.BrassBright, radius = 2.6.dp.toPx(), center = Offset(cx, cy))
    }
}
