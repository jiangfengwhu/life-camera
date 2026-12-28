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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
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
import com.lifecamera.app.shaders.walnutDeskBackground
import com.lifecamera.app.ui.camera.motion.CameraMotionTokens
import com.lifecamera.app.ui.components.BrassIngotButton
import com.lifecamera.app.ui.components.MedallionCoin
import com.lifecamera.app.ui.motion.LifeCameraMotion
import com.lifecamera.app.ui.theme.LifeColors
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 阳光显影与拍立得吐片落印浮层（对标 Pico Cam + Apple Fitness + Any Distance）：
 * - 0–200ms：顶部出片口黑槽高度 0dp → 10dp + 内阴影展开（SlotOpenSpring）
 * - 200–1950ms（PrintFeedMs = 1750ms）：白边相纸以 TransformOrigin(0.5f, 0f) + cameraDistance = 14f*density
 *   保持 rotationX -22f → -16f 3D 梯形透视，沿 PrintFeedEasing 匀速吐出（translationY -100% → -8%），同步退去过曝乳白显影
 * - 1950–2350ms：脱离黑槽切至 TransformOrigin.Center，PrintDetachSpring 驱动 rotationX -16f → 0f、
 *   +6dp 物理下沉过冲回弹、scale 0.96f → 1.0f、底影 4dp → 14dp 加深，同时顶部黑槽弹性闭合
 * - 落印瞬间新解锁 3D 金属徽章执行 0° → 360° 翻转（BadgeRevealSpinSpring）+ 过冲扫光 + 英雄缩放（BadgeHeroScaleSpring）
 */
@Composable
fun DarkroomDevelopOverlay(
    photoFile: File,
    stampText: String,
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
    val slotOpen = remember { Animatable(0f) }
    val feedProgress = remember { Animatable(0f) }
    val detachProgress = remember { Animatable(0f) }
    val detachDropDp = remember { Animatable(0f) }
    val developProgress = remember { Animatable(0f) }
    val stampPresence = remember { Animatable(0f) }
    val stampPress = remember { Animatable(0f) }
    val medallionScale = remember { Animatable(0f) }
    val medallionSpinY = remember { Animatable(0f) }

    var isDetached by remember(photoFile.absolutePath) { mutableStateOf(false) }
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
        isDetached = false
        slotOpen.snapTo(0f)
        feedProgress.snapTo(0f)
        detachProgress.snapTo(0f)
        detachDropDp.snapTo(0f)
        developProgress.snapTo(0f)
        stampPresence.snapTo(0f)

        // 快速承接进入显影工作台
        launch {
            entryAnim.animateTo(1f, LifeCameraMotion.SlotOpenSpring)
        }

        // 阶段 1（0–200ms）：顶部出片口黑槽 0dp → 10dp 弹性展开
        launch {
            slotOpen.animateTo(1f, LifeCameraMotion.SlotOpenSpring)
        }
        delay(LifeCameraMotion.SlotOpenDurationMs)

        // 阶段 2（0–1750ms）：马达按 PolaroidMotorFeedEasing 匀速带阻尼出纸 + 3D 梯形透视卷曲（16° → 6°）
        // 每 140ms 触发一次轻触微震，同期 AGSL 乳剂显影 2200ms 完成显影
        val devJob = launch {
            developProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = CameraMotionTokens.POLAROID_EMULSION_DEVELOP_MS,
                    easing = LinearEasing,
                ),
            )
        }
        val motorHapticJob = launch {
            var elapsed = 0L
            while (elapsed + CameraMotionTokens.POLAROID_HAPTIC_TICK_INTERVAL_MS <= CameraMotionTokens.POLAROID_MOTOR_FEED_MS) {
                delay(CameraMotionTokens.POLAROID_HAPTIC_TICK_INTERVAL_MS)
                elapsed += CameraMotionTokens.POLAROID_HAPTIC_TICK_INTERVAL_MS
                tactile.haptic(HapticCue.TICK)
            }
        }
        feedProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = CameraMotionTokens.POLAROID_MOTOR_FEED_MS,
                easing = CameraMotionTokens.PolaroidMotorFeedEasing,
            ),
        )
        motorHapticJob.cancel()

        // 阶段 3（末 50ms 脱槽拍平回弹）：脱离黑槽瞬间切至 TransformOrigin.Center，
        // 按 PolaroidReleaseSnapSpring 拍平（rotationX → 0°）并 +6dp 重力回弹落位，黑槽同步闭合
        isDetached = true
        tactile.haptic(HapticCue.CLICK)
        launch {
            slotOpen.animateTo(0f, LifeCameraMotion.SlotOpenSpring)
        }
        launch {
            detachDropDp.animateTo(
                6f,
                tween(
                    durationMillis = CameraMotionTokens.POLAROID_RELEASE_SNAP_MS.toInt(),
                    easing = LinearEasing,
                ),
            )
            detachDropDp.animateTo(0f, CameraMotionTokens.PolaroidReleaseSnapSpring)
        }
        detachProgress.animateTo(1f, CameraMotionTokens.PolaroidReleaseSnapSpring)
        devJob.join()

        // 显影与定格完成后弹出立体落印章
        stampPresence.animateTo(1f, LifeCameraMotion.BadgeHeroScaleSpring)
    }

    val slotFraction = slotOpen.value.coerceIn(0f, 1.15f)
    val shadowElevDp = if (!isDetached) 4.dp else (4f + 10f * detachProgress.value.coerceIn(0f, 1f)).dp
    val milkyOverexposeAlpha = ((1f - developProgress.value) * 0.62f).coerceIn(0f, 0.62f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // 严格消费全屏触摸事件，防止穿透到底层相机与工作台
                detectTapGestures { }
            }
            .graphicsLayer {
                cameraDistance = 14f * density
                val p = entryAnim.value.coerceIn(0f, 1f)
                translationY = (1f - p) * size.height * 0.25f
                rotationX = (1f - p) * 10f
            }
            .walnutDeskBackground(tiltX = tiltX, tiltY = tiltY)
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
                        !isDetached -> "出片显影"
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

            // 中央顶部出片口黑槽 + 拍立得 3D 吐片区 + 立体印章 / 360° 翻转 3D PBR 金属徽章
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                // 顶部出片口黑槽（0–200ms 高度 0dp → 10dp + 内阴影展开，脱离后弹性闭合）
                if (slotFraction > 0.01f) {
                    val slotHeightDp = (10f * slotFraction).coerceAtLeast(0f).dp
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .widthIn(max = 316.dp)
                                .fillMaxWidth(0.92f)
                                .height(slotHeightDp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color(0xFF07080A),
                                            LifeColors.OpticalBlack,
                                            Color(0xFF23252A),
                                        )
                                    )
                                )
                                .border(0.8.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(5.dp)),
                        )
                        // 出片口下方柔和内阴影带
                        Box(
                            modifier = Modifier
                                .widthIn(max = 304.dp)
                                .fillMaxWidth(0.88f)
                                .height((14f * slotFraction).coerceAtLeast(0f).dp)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            LifeColors.OpticalBlack.copy(alpha = 0.34f * slotFraction.coerceIn(0f, 1f)),
                                            Color.Transparent,
                                        )
                                    )
                                ),
                        )
                    }
                }

                // 棉纸实体拍立得相纸（吐片期裁切于槽口下方，脱离后完整释放阴影与 3D 弹性定格）
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (!isDetached) Modifier.padding(top = 18.dp).clipToBounds() else Modifier),
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 304.dp)
                            .fillMaxWidth()
                            .aspectRatio(0.79f)
                            .graphicsLayer {
                                cameraDistance = 12f * density
                                val impact = stampPress.value
                                val feed = feedProgress.value.coerceIn(0f, 1f)
                                val detach = detachProgress.value.coerceIn(0f, 1.2f)
                                if (!isDetached) {
                                    // 阶段 2（0–1750ms）：顶部锚点 3D 梯形透视卷曲吐出（rotationX 16° → 6°，translationY -100% → -8%）
                                    transformOrigin = TransformOrigin(0.5f, 0f)
                                    rotationX = CameraMotionTokens.polaroidFeedRotationX(feed)
                                    translationY = (-1.0f + 0.92f * feed) * size.height
                                    scaleX = 0.96f
                                    scaleY = 0.96f
                                } else {
                                    // 阶段 3（末 50ms 脱槽拍平）：切至 TransformOrigin.Center，rotationX 6° → 0°，+6dp 重力回弹落位
                                    transformOrigin = TransformOrigin.Center
                                    rotationX = 6f * (1f - detach)
                                    val baseY = -0.08f * size.height * (1f - detach)
                                    translationY = baseY + detachDropDp.value.dp.toPx()
                                    val s = (0.96f + 0.04f * detach) - impact * 0.035f
                                    scaleX = s
                                    scaleY = s
                                }
                            }
                            .shadow(
                                elevation = shadowElevDp,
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

                            // 过曝乳白显影层随吐片进程自然退去
                            if (milkyOverexposeAlpha > 0.005f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color(0xFFFAF5EC).copy(alpha = milkyOverexposeAlpha)),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = stampText.ifBlank { "2026.12.28 · 35MM" },
                            color = LifeColors.InkMuted,
                            fontFamily = LifeFonts.TechMono,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            letterSpacing = 1.2.sp,
                            maxLines = 1,
                            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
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
                                            medallionScale.snapTo(0.2f)
                                            medallionSpinY.snapTo(0f)
                                            // 同步执行 0° → 360° Y 轴翻转 + 英雄缩放（交互 C 曲线）
                                            launch {
                                                medallionScale.animateTo(1f, LifeCameraMotion.BadgeHeroScaleSpring)
                                            }
                                            launch {
                                                medallionSpinY.animateTo(360f, LifeCameraMotion.BadgeRevealSpinSpring)
                                            }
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

                // 真实 1:1 3D PBR 金属徽章 360° 翻转弹出 + 过冲扫光 + 极克制纸屑微光（对标 Apple Fitness + Any Distance）
                if (stamped && medallionScale.value > 0.01f) {
                    val pop = medallionScale.value
                    val spinY = medallionSpinY.value
                    val sweepBoost = LifeCameraMotion.computeBadgeSweepBoost(spinY)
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
                            val clampedPop = pop.coerceIn(0f, 1.15f)
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFFFFE4C4).copy(alpha = (0.26f * clampedPop).coerceIn(0f, 1f)),
                                        Color.Transparent,
                                    ),
                                    center = Offset(cx, cy),
                                    radius = size.minDimension * 0.48f * clampedPop.coerceAtLeast(0.1f),
                                ),
                                radius = size.minDimension * 0.48f * clampedPop.coerceAtLeast(0.1f),
                                center = Offset(cx, cy),
                            )
                            val particleCount = 14
                            for (i in 0 until particleCount) {
                                val angle = i * (2.0 * PI / particleCount) + waveTime * 0.03
                                val distFactor = if (i % 2 == 0) 0.44f else 0.37f
                                val r = size.minDimension * distFactor * clampedPop
                                val px = cx + (cos(angle) * r).toFloat()
                                val py = cy + (sin(angle) * r).toFloat()
                                val dotRadius = (if (i % 3 == 0) 3.0.dp else 1.8.dp).toPx() * clampedPop
                                drawCircle(
                                    color = confettiColors[i % confettiColors.size].copy(
                                        alpha = (0.72f * clampedPop).coerceIn(0f, 1f)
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
                                translationY = (1f - pop) * 72f
                            },
                        ) {
                            MedallionCoin(
                                moment = matchedMoment,
                                tiltX = tiltX,
                                tiltY = tiltY,
                                elevationDp = 18f,
                                rotationYDeg = spinY,
                                sweepBoost = sweepBoost,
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
                            val pop = medallionScale.value.coerceIn(0f, 1.15f)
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
