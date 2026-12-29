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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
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
import com.lifecamera.app.shaders.DarkroomDevelopShader
import com.lifecamera.app.shaders.cottonPaperBackground
import com.lifecamera.app.shaders.walnutDeskBackground
import com.lifecamera.app.ui.camera.motion.CameraMotionTokens
import com.lifecamera.app.ui.components.BrassIngotButton
import com.lifecamera.app.ui.motion.LifeCameraMotion
import com.lifecamera.app.ui.theme.LifeColors
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * 纯摄影阳光显影与拍立得吐片浮层：
 * - 专注干脆的纯摄影出片反馈，绝不硬编码绑定或伪造场景徽章，零文本输入框
 * - 0–200ms：顶部出片口黑槽高度 0dp → 10dp + 内阴影展开（SlotOpenSpring）
 * - 200–1950ms：白边相纸 3D 梯形透视匀速吐出，同步 AGSL 阳光乳剂显影
 * - 脱槽拍平回弹后弹出「装裱入馆」主钮，交由宿主完成端侧场景决策与博物馆装裱
 */
@Composable
fun DarkroomDevelopOverlay(
    photoFile: File,
    stampText: String,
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
    val actionPresence = remember { Animatable(0f) }

    var isDetached by remember(photoFile.absolutePath) { mutableStateOf(false) }
    var isReadyToMount by remember(photoFile.absolutePath) { mutableStateOf(false) }
    var isDismissing by remember(photoFile.absolutePath) { mutableStateOf(false) }
    var isCollecting by remember(photoFile.absolutePath) { mutableStateOf(false) }

    fun dismissWithAnimation() {
        // 防重入锁：正在装裱入馆或正在退出时禁止重拍与重复删除文件
        if (isDismissing || isCollecting) return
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

    BackHandler(enabled = !isDismissing && !isCollecting) {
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
        isReadyToMount = false
        isDismissing = false
        isCollecting = false
        slotOpen.snapTo(0f)
        feedProgress.snapTo(0f)
        detachProgress.snapTo(0f)
        detachDropDp.snapTo(0f)
        developProgress.snapTo(0f)
        actionPresence.snapTo(0f)

        launch {
            entryAnim.animateTo(1f, LifeCameraMotion.SlotOpenSpring)
        }

        // 阶段 1（0–200ms）：顶部出片口黑槽弹性展开
        launch {
            slotOpen.animateTo(1f, LifeCameraMotion.SlotOpenSpring)
        }
        delay(LifeCameraMotion.SlotOpenDurationMs)

        // 阶段 2：马达匀速出纸 + 3D 梯形透视卷曲 + AGSL 乳剂显影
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

        // 阶段 3：脱槽拍平回弹，黑槽同步闭合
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

        // 显影定格完成：弹出「装裱入馆」主按钮
        isReadyToMount = true
        actionPresence.animateTo(1f, LifeCameraMotion.BadgeHeroScaleSpring)
    }

    val slotFraction = slotOpen.value.coerceIn(0f, 1.15f)
    val shadowElevDp = if (!isDetached) 4.dp else (4f + 10f * detachProgress.value.coerceIn(0f, 1f)).dp
    val milkyOverexposeAlpha = ((1f - developProgress.value) * 0.62f).coerceIn(0f, 0.62f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // 严格消费全屏触摸事件，防止穿透到底层相机与展厅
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
            // 顶栏：白瓷胶囊「重拍」+ 居中状态标题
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
                    text = if (isReadyToMount) "显影完成" else "出片显影",
                    color = LifeColors.InkCharcoal,
                    fontFamily = LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.Normal,
                    fontSize = 18.sp,
                    letterSpacing = 1.6.sp,
                )

                Spacer(modifier = Modifier.size(62.dp, 1.dp))
            }

            // 中央顶部出片口黑槽 + 纯摄影棉纸拍立得吐片区
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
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
                                val feed = feedProgress.value.coerceIn(0f, 1f)
                                val detach = detachProgress.value.coerceIn(0f, 1.2f)
                                if (!isDetached) {
                                    transformOrigin = TransformOrigin(0.5f, 0f)
                                    rotationX = CameraMotionTokens.polaroidFeedRotationX(feed)
                                    translationY = (-1.0f + 0.92f * feed) * size.height
                                    scaleX = 0.96f
                                    scaleY = 0.96f
                                } else {
                                    transformOrigin = TransformOrigin.Center
                                    rotationX = 6f * (1f - detach)
                                    val baseY = -0.08f * size.height * (1f - detach)
                                    translationY = baseY + detachDropDp.value.dp.toPx()
                                    val s = 0.96f + 0.04f * detach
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
            }

            // 底部极净深炭墨立体胶囊主钮「装裱入馆」
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp),
            ) {
                if (isReadyToMount && actionPresence.value > 0.02f) {
                    BrassIngotButton(
                        label = if (isCollecting) "装裱中…" else "装裱入馆",
                        tiltX = tiltX,
                        tiltY = tiltY,
                        onClick = {
                            if (isCollecting || isDismissing) return@BrassIngotButton
                            isCollecting = true
                            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                            onCollectToAlbum()
                        },
                        modifier = Modifier.graphicsLayer {
                            val pop = actionPresence.value.coerceIn(0f, 1.15f)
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
