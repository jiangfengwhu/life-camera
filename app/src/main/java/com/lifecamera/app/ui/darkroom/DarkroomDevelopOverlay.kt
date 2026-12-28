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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.shaders.DarkroomDevelopShader
import com.lifecamera.app.shaders.MetalFinish
import com.lifecamera.app.shaders.brushedMetalBackground
import com.lifecamera.app.shaders.cottonPaperBackground
import com.lifecamera.app.ui.components.BrassIngotButton
import com.lifecamera.app.ui.components.MedallionCoin
import com.lifecamera.app.ui.theme.LifeColors
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 阳光显影与落印仪式浮层（对标 Apple Fitness + Any Distance）：
 * - 极净暖瓷白画廊 (#FAF8F4) 背景 + 柔和阳光径向微晕
 * - 显影完成后弹出哑光银铝 + 电光橙圆环立体印章
 * - 落印瞬间弹出真实 1:1 3D PBR 金属徽章 (MedallionCoin) + 极克制的彩色纸屑微光
 * - 底部极净深炭墨立体胶囊主钮「收入画册」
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
                // 严格消费全屏触摸事件，防止穿透到底层相机与工作台
                detectTapGestures { }
            }
            .graphicsLayer {
                cameraDistance = 14f * density
                val p = entryAnim.value
                translationY = (1f - p) * size.height
                rotationX = (1f - p) * 14f
            }
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFFBF4),
                        LifeColors.PorcelainWhite,
                        LifeColors.WarmLinen,
                    ),
                    radius = 1600f,
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 14.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxSize(),
        ) {
            // 顶栏：清爽白瓷胶囊「重拍」+ 居中状态标题
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "重拍",
                    color = LifeColors.InkCharcoal,
                    fontFamily = LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(LifeColors.PureGalleryWhite)
                        .border(1.dp, LifeColors.HardwareBorder, RoundedCornerShape(999.dp))
                        .pointerInput(Unit) {
                            detectTapGestures {
                                dismissWithAnimation()
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )

                Text(
                    text = when {
                        developProgress.value < 0.98f -> "显影中"
                        !stamped -> "轻触落印"
                        else -> matchedMoment.title
                    },
                    color = LifeColors.InkCharcoal,
                    fontFamily = LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.Normal,
                    fontSize = 18.sp,
                    letterSpacing = 1.6.sp,
                )

                Spacer(modifier = Modifier.size(62.dp, 1.dp))
            }

            // 中央拍立得相纸 + 哑光银铝电光橙圆环立体印章 / 真实 1:1 PBR 金属徽章
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                // 棉纸实体拍立得相纸
                Column(
                    modifier = Modifier
                        .widthIn(max = 304.dp)
                        .fillMaxWidth()
                        .aspectRatio(0.79f)
                        .graphicsLayer {
                            val impact = stampPress.value
                            scaleX = 1f - impact * 0.035f
                            scaleY = 1f - impact * 0.035f
                        }
                        .shadow(
                            elevation = 16.dp,
                            shape = RoundedCornerShape(6.dp),
                            ambientColor = LifeColors.WarmShadow.copy(alpha = 0.42f),
                            spotColor = LifeColors.WarmShadow.copy(alpha = 0.42f),
                        )
                        .clip(RoundedCornerShape(6.dp))
                        .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.24f, deboss = 0.85f)
                        .border(1.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(6.dp))
                        .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 18.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(RoundedCornerShape(3.dp))
                            .background(LifeColors.WarmLinen),
                    ) {
                        AsyncImage(
                            model = photoFile,
                            contentDescription = "显影相片",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )

                        // AGSL 阳光显影乳剂波纹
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
                        fontFamily = LifeFonts.DisplaySerif,
                        fontWeight = FontWeight.Normal,
                        fontSize = 15.sp,
                        letterSpacing = 0.6.sp,
                        maxLines = 1,
                    )
                }

                // 哑光银铝 + 电光橙圆环立体印章
                if (!stamped && stampPresence.value > 0.02f) {
                    val presence = stampPresence.value
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(112.dp)
                            .graphicsLayer {
                                cameraDistance = 12f * density
                                val s = 0.25f + 0.75f * presence - stampPress.value * 0.14f
                                scaleX = s
                                scaleY = s
                                translationY = (1f - presence) * -130f + stampPress.value * 16f
                                rotationX = (1f - presence) * 30f
                            }
                            .shadow(
                                elevation = 16.dp,
                                shape = CircleShape,
                                ambientColor = LifeColors.WarmShadow.copy(alpha = 0.45f),
                                spotColor = LifeColors.WarmShadow.copy(alpha = 0.45f),
                            )
                            .clip(CircleShape)
                            .brushedMetalBackground(
                                finish = MetalFinish.CREAM_ANODIZED,
                                lightOffset = 0.16f,
                                tiltX = tiltX,
                                tiltY = tiltY,
                            )
                            .border(3.dp, LifeColors.ElectricOrange, CircleShape)
                            .padding(8.dp)
                            .clip(CircleShape)
                            .background(LifeColors.PureGalleryWhite.copy(alpha = 0.92f))
                            .border(1.dp, LifeColors.StoneHairline, CircleShape)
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
                                color = LifeColors.ElectricOrange.copy(alpha = 0.26f),
                                radius = size.minDimension * 0.42f,
                                style = Stroke(width = 1.dp.toPx()),
                            )
                        }
                        Text(
                            text = "落印",
                            color = LifeColors.InkCharcoal,
                            fontFamily = LifeFonts.DisplaySerif,
                            fontWeight = FontWeight.Medium,
                            fontSize = 18.sp,
                            letterSpacing = 2.5.sp,
                        )
                    }
                }

                // 真实 1:1 3D PBR 金属徽章弹性弹出 + 极克制的彩色纸屑微光（对标 Any Distance）
                if (stamped && medallionPop.value > 0.01f) {
                    val pop = medallionPop.value
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(272.dp),
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            val confettiColors = listOf(
                                LifeColors.ElectricOrange,
                                LifeColors.SunflowerYellow,
                                Color(0xFFD6C3A5),
                                LifeColors.KleinBlue,
                            )
                            // 极克制的暖阳柔光底晕
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFFFFE4C4).copy(alpha = 0.26f * pop),
                                        Color.Transparent,
                                    ),
                                    center = Offset(cx, cy),
                                    radius = size.minDimension * 0.48f * pop.coerceAtLeast(0.1f),
                                ),
                                radius = size.minDimension * 0.48f * pop.coerceAtLeast(0.1f),
                                center = Offset(cx, cy),
                            )
                            // 克制精致的金属微光纸屑粒子
                            val particleCount = 14
                            for (i in 0 until particleCount) {
                                val angle = i * (2.0 * PI / particleCount) + waveTime * 0.03
                                val distFactor = if (i % 2 == 0) 0.44f else 0.37f
                                val r = size.minDimension * distFactor * pop
                                val px = cx + (cos(angle) * r).toFloat()
                                val py = cy + (sin(angle) * r).toFloat()
                                val dotRadius = (if (i % 3 == 0) 3.0.dp else 1.8.dp).toPx() * pop
                                drawCircle(
                                    color = confettiColors[i % confettiColors.size].copy(
                                        alpha = (0.72f * pop).coerceIn(0f, 1f)
                                    ),
                                    radius = dotRadius,
                                    center = Offset(px, py),
                                )
                            }
                        }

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
                                elevationDp = 18f,
                                modifier = Modifier.size(168.dp),
                            )
                        }
                    }
                }
            }

            // 底部极净深炭墨立体胶囊主钮「收入画册」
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
                            scaleX = 0.82f + 0.18f * pop
                            scaleY = 0.82f + 0.18f * pop
                            translationY = (1f - pop) * 76f
                        },
                    )
                }
            }
        }
    }
}
