package com.lifecamera.app.ui.darkroom

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.shaders.DarkroomDevelopShader
import com.lifecamera.app.shaders.cottonPaperBackground
import com.lifecamera.app.ui.components.BrassIngotButton
import com.lifecamera.app.ui.components.MedallionCoin
import com.lifecamera.app.ui.theme.LifeColors
import kotlinx.coroutines.launch
import java.io.File

/**
 * Darkroom safelight chemical development & 3D brass stamp reveal ceremony.
 * Stages:
 * 1. AGSL red-light chemical bath immersion (uProgress 0 -> 1)
 * 2. Tap 3D brass stamp to imprint (brass_stamp_thud.wav + heavy haptic)
 * 3. 1:1 circular AGSL MedallionCoin pops out physically from center
 * 4. Tap riveted brass ingot 「收入画册」 to persist locally
 */
@Composable
fun DarkroomDevelopOverlay(
    photoFile: File,
    note: String,
    matchedMoment: MomentDefinition,
    tactile: TactileEngine,
    tiltX: Float,
    tiltY: Float,
    onDiscard: () -> Unit,
    onCollectToAlbum: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density

    val entryAnim = remember { Animatable(0f) }
    val developProgress = remember { Animatable(0f) }
    val stampPresence = remember { Animatable(0f) }
    val stampPress = remember { Animatable(0f) }
    val medallionPop = remember { Animatable(0f) }

    var stamped by remember(photoFile.absolutePath) { mutableStateOf(false) }
    var isDismissing by remember(photoFile.absolutePath) { mutableStateOf(false) }

    fun dismissWithAnimation() {
        if (isDismissing) return
        isDismissing = true
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
        scope.launch {
            entryAnim.animateTo(
                0f,
                spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
            )
            onDiscard()
        }
    }

    BackHandler(enabled = !isDismissing) {
        dismissWithAnimation()
    }

    val darkroomShader = remember { DarkroomDevelopShader.createRuntimeShader() }
    val darkroomBrush = remember(darkroomShader) { ShaderBrush(darkroomShader) }
    val infinite = rememberInfiniteTransition(label = "darkroom_wave")
    val waveTime by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 62.83f,
        animationSpec = infiniteRepeatable(tween(12000, easing = LinearEasing), RepeatMode.Restart),
        label = "wave_phase",
    )

    LaunchedEffect(photoFile.absolutePath) {
        entryAnim.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow))
        developProgress.animateTo(1f, tween(durationMillis = 1900, easing = LinearEasing))
        stampPresence.animateTo(1f, spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow))
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // 严格消费暗房全屏触摸事件，防止穿透到底层相机与工作台
                detectTapGestures { }
            }
            .graphicsLayer {
                cameraDistance = 14f * density
                val p = entryAnim.value
                translationY = (1f - p) * size.height
                rotationX = (1f - p) * 14f
            }
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF1A0908), Color(0xFF0E0605), Color(0xFF140B08))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp, vertical = 14.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxSize(),
        ) {
            // Top bar: Return / Retake
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "重拍",
                    color = LifeColors.WarmIvoryMuted,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF231311))
                        .border(1.dp, Color(0xFF472521), RoundedCornerShape(8.dp))
                        .pointerInput(Unit) {
                            detectTapGestures {
                                dismissWithAnimation()
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )

                Text(
                    text = when {
                        developProgress.value < 0.98f -> "显影中"
                        !stamped -> "轻触落印"
                        else -> matchedMoment.title
                    },
                    color = LifeColors.WarmIvory,
                    fontFamily = FontFamily.Serif,
                    fontSize = 16.sp,
                    letterSpacing = 1.5.sp,
                )

                Spacer(modifier = Modifier.size(56.dp, 1.dp))
            }

            // Center silver-halide photo print inside darkroom tray + AGSL chemical immersion + 3D stamp / medallion
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                // Cotton paper print card
                Column(
                    modifier = Modifier
                        .widthIn(max = 304.dp)
                        .fillMaxWidth()
                        .aspectRatio(0.78f)
                        .graphicsLayer {
                            val impact = stampPress.value
                            scaleX = 1f - impact * 0.035f
                            scaleY = 1f - impact * 0.035f
                        }
                        .shadow(24.dp, RoundedCornerShape(4.dp))
                        .clip(RoundedCornerShape(4.dp))
                        .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.42f, deboss = 0.9f)
                        .border(1.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(4.dp))
                        .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 18.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0xFF140807)),
                    ) {
                        AsyncImage(
                            model = photoFile,
                            contentDescription = "显影相片",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )

                        // AGSL Darkroom safelight chemical immersion wave
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            darkroomShader.setFloatUniform(
                                "uResolution",
                                size.width.coerceAtLeast(1f),
                                size.height.coerceAtLeast(1f),
                            )
                            darkroomShader.setFloatUniform("uTime", waveTime)
                            darkroomShader.setFloatUniform("uProgress", developProgress.value)
                            darkroomShader.setFloatUniform("uExposure", 0f)
                            darkroomShader.setFloatUniform("uMode", 1f)
                            drawRect(brush = darkroomBrush)
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = note.ifBlank { "人生相机" },
                        color = LifeColors.InkCharcoal,
                        fontFamily = FontFamily.Serif,
                        fontSize = 14.sp,
                        maxLines = 1,
                    )
                }

                // 3D Brass Stamp awaiting user tap after development completes
                if (!stamped && stampPresence.value > 0.02f) {
                    val presence = stampPresence.value
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(116.dp)
                            .graphicsLayer {
                                cameraDistance = 12f * density
                                val s = 0.25f + 0.75f * presence - stampPress.value * 0.14f
                                scaleX = s
                                scaleY = s
                                translationY = (1f - presence) * -140f + stampPress.value * 18f
                                rotationX = (1f - presence) * 32f
                            }
                            .shadow(18.dp, CircleShape)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(Color(0xFFF0D497), LifeColors.BrassMid, LifeColors.BrassDark)
                                )
                            )
                            .border(2.dp, Color(0xFFF7E4B6), CircleShape)
                            .pointerInput(Unit) {
                                detectTapGestures {
                                    if (!stamped) {
                                        scope.launch {
                                            stampPress.animateTo(1f, spring(stiffness = Spring.StiffnessHigh))
                                            tactile.feedback(
                                                MechanicalSound.BRASS_STAMP_THUD,
                                                HapticCue.HEAVY_THUD,
                                                volume = 1f,
                                            )
                                            stampPress.animateTo(0f, spring(stiffness = Spring.StiffnessMedium))
                                            stamped = true
                                            medallionPop.animateTo(
                                                1f,
                                                spring(dampingRatio = 0.56f, stiffness = Spring.StiffnessMediumLow),
                                            )
                                        }
                                    }
                                }
                            }
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(
                                color = Color(0xFF4B3312),
                                radius = size.minDimension * 0.39f,
                                style = Stroke(width = 1.6.dp.toPx()),
                            )
                            drawCircle(
                                color = Color(0xFFF7E4B6).copy(alpha = 0.55f),
                                radius = size.minDimension * 0.45f,
                                style = Stroke(width = 1.dp.toPx()),
                            )
                        }
                        Text(
                            text = "落印",
                            color = Color(0xFF281907),
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp,
                            letterSpacing = 2.sp,
                        )
                    }
                }

                // 1:1 Circular AGSL Medallion popping out from center after stamping
                if (stamped && medallionPop.value > 0.01f) {
                    val pop = medallionPop.value
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.graphicsLayer {
                            cameraDistance = 12f * density
                            scaleX = pop
                            scaleY = pop
                            translationY = (1f - pop) * 90f
                            rotationY = (1f - pop) * 55f
                        },
                    ) {
                        MedallionCoin(
                            moment = matchedMoment,
                            tiltX = tiltX,
                            tiltY = tiltY,
                            elevationDp = 22f,
                            modifier = Modifier.size(164.dp),
                        )
                    }
                }
            }

            // Bottom riveted antique brass ingot CTA once medallion is unveiled
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp),
            ) {
                if (stamped) {
                    BrassIngotButton(
                        label = "收入画册",
                        tiltX = tiltX,
                        tiltY = tiltY,
                        onClick = {
                            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                            onCollectToAlbum()
                        },
                        modifier = Modifier.graphicsLayer {
                            val pop = medallionPop.value
                            scaleX = 0.8f + 0.2f * pop
                            scaleY = 0.8f + 0.2f * pop
                            translationY = (1f - pop) * 80f
                        },
                    )
                }
            }
        }
    }
}
