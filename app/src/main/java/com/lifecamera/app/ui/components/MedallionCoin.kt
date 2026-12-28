package com.lifecamera.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.shaders.MedallionShader
import com.lifecamera.app.ui.theme.LifeColors

/**
 * Strictly 1:1 circular metallic medallion powered by AGSL MedallionShader.
 * Combines the sculpted badge albedo artwork with live PBR relief specular,
 * Fresnel edge reflection, and holographic foil refraction.
 */
@Composable
fun MedallionCoin(
    moment: MomentDefinition,
    modifier: Modifier = Modifier,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    elevationDp: Float = 10f,
) {
    val shader = remember { MedallionShader.createRuntimeShader() }
    val shaderBrush = remember(shader) { ShaderBrush(shader) }
    val infinite = rememberInfiniteTransition(label = "medallion_time")
    val time by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 62.83f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "medallion_phase",
    )

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .shadow(
                elevation = elevationDp.dp,
                shape = CircleShape,
                clip = false,
                ambientColor = LifeColors.WarmShadow,
                spotColor = LifeColors.WarmShadow,
            )
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFFFFF5E2), Color(0xFFE7D4B3)),
                )
            )
            .border(
                width = 1.6.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.92f),
                        LifeColors.SunflowerYellow.copy(alpha = 0.82f),
                        LifeColors.SunflowerBright.copy(alpha = 0.72f),
                    )
                ),
                shape = CircleShape,
            )
    ) {
        AsyncImage(
            model = moment.coilAssetUri(),
            contentDescription = moment.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape),
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
            shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
            shader.setFloatUniform("uTime", time)
            shader.setFloatUniform("uRarity", moment.rarityLevel())
            drawCircle(brush = shaderBrush)
        }
    }
}
