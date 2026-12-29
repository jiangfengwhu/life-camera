package com.lifecamera.app.ui.darkroom

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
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
import com.lifecamera.app.ui.camera.motion.CameraMotionTokens
import com.lifecamera.app.ui.components.BrassIngotButton
import com.lifecamera.app.ui.motion.LifeCameraMotion
import com.lifecamera.app.ui.theme.LifeColors
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * 暗房银盐化学显影仪式浮层（零文本输入，保持纯粹拍照仪式）：
 * - 背景：AGSL 无酸棉纸纤维肌理（cottonPaperBackground）+ 顶部暗房暖琥珀聚光晕
 * - 显影仪式：相片进入暗房后在 950ms 内执行 AGSL 物理级银盐药液显影波（自上而下暖琥珀潜影渐进显影）
 * - 把玩手感：显影完成后的厚棉相纸支持手指轻拖 3D 倾角把玩，松手物理弹簧归位
 * - 按钮体系：顶栏「重拍」与底部「装裱入馆」统一采用博物馆同源拉丝黄铜细边 + 暖黑曜石釉面实体按钮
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

    // 显影后厚棉相纸手指拖拽 3D 把玩倾角与位移（松手物理弹簧归位）
    val inspectTiltX = remember { Animatable(0f) }
    val inspectTiltY = remember { Animatable(0f) }
    val inspectOffsetX = remember { Animatable(0f) }
    val inspectOffsetY = remember { Animatable(0f) }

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
        inspectTiltX.snapTo(0f)
        inspectTiltY.snapTo(0f)
        inspectOffsetX.snapTo(0f)
        inspectOffsetY.snapTo(0f)

        launch {
            entryAnim.animateTo(1f, LifeCameraMotion.SlotOpenSpring)
        }

        // 阶段 1：顶部出片口黑槽弹性展开，同时启动 950ms AGSL 银盐化学显影波
        launch {
            slotOpen.animateTo(1f, LifeCameraMotion.SlotOpenSpring)
        }
        val devJob = launch {
            developProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = DarkroomDevelopShader.SILVER_HALIDE_DEVELOP_DURATION_MS,
                    easing = FastOutSlowInEasing,
                ),
            )
        }
        delay(LifeCameraMotion.SlotOpenDurationMs)

        // 阶段 2：相纸顺滑吐入暗房并伴随细腻机械触觉节拍（与 950ms 银盐波同步完成）
        val feedDurationMs = 560
        val motorHapticJob = launch {
            var elapsed = 0L
            while (elapsed + CameraMotionTokens.POLAROID_HAPTIC_TICK_INTERVAL_MS <= feedDurationMs) {
                delay(CameraMotionTokens.POLAROID_HAPTIC_TICK_INTERVAL_MS)
                elapsed += CameraMotionTokens.POLAROID_HAPTIC_TICK_INTERVAL_MS
                tactile.haptic(HapticCue.TICK)
            }
        }
        feedProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = feedDurationMs,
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

        // 银盐显影定格完成：弹出博物馆黑曜石黄铜「装裱入馆」主钮
        isReadyToMount = true
        actionPresence.animateTo(1f, LifeCameraMotion.BadgeHeroScaleSpring)
    }

    val slotFraction = slotOpen.value.coerceIn(0f, 1.15f)
    val shadowElevDp = if (!isDetached) 6.dp else (6f + 12f * detachProgress.value.coerceIn(0f, 1f)).dp
    val developPhase = DarkroomDevelopShader.clampProgress(developProgress.value)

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
            // 暗房宣纸/棉纸纤维微纹理基底
            .cottonPaperBackground(
                tiltX = tiltX,
                tiltY = tiltY,
                warmth = 0.46f,
                deboss = 0.24f,
            )
            // 顶部暗房暖琥珀安全灯聚光晕 + 四周温润暗角
            .drawBehind {
                val lampCenter = Offset(
                    x = size.width * (0.50f + tiltX * 0.06f),
                    y = size.height * (0.06f + tiltY * 0.03f),
                )
                val amberGlowBoost = 0.24f + (1f - developPhase) * 0.16f
                drawRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0xFFD98B38).copy(alpha = amberGlowBoost),
                            0.38f to Color(0xFFC27A30).copy(alpha = amberGlowBoost * 0.45f),
                            0.72f to Color(0xFF7A5634).copy(alpha = 0.06f),
                            1.0f to Color.Transparent,
                        ),
                        center = lampCenter,
                        radius = size.maxDimension * 0.78f,
                    ),
                )
                // 边缘温润暗房压暗晕，聚焦中央厚棉相纸
                drawRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Transparent,
                            0.62f to Color.Transparent,
                            1.0f to Color(0xFF3E2D1D).copy(alpha = 0.18f),
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.48f),
                        radius = size.maxDimension * 0.72f,
                    ),
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 14.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxSize(),
        ) {
            // 顶栏：博物馆同源黑曜石黄铜「重拍」按钮 + 居中暗房显影状态标题
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                DarkroomObsidianBrassPillButton(
                    label = "重拍",
                    onClick = { dismissWithAnimation() },
                )

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (isReadyToMount) "定影完成" else "银盐显影",
                        color = LifeColors.InkCharcoal,
                        fontFamily = LifeFonts.DisplaySerif,
                        fontWeight = FontWeight.Medium,
                        fontSize = 18.sp,
                        letterSpacing = 2.0.sp,
                    )
                    Text(
                        text = if (isReadyToMount) "DARKROOM · ARCHIVAL PRINT" else "SILVER HALIDE · 950MS",
                        color = Color(0xFF7D6B54),
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        fontSize = 9.sp,
                        letterSpacing = 1.1.sp,
                    )
                }

                Spacer(modifier = Modifier.size(66.dp, 1.dp))
            }

            // 中央顶部出片口黑槽 + 厚棉纸银盐显影相纸（支持 3D 拖拽把玩并弹簧归位）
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
                                .border(0.8.dp, Color(0xFFD6B97D).copy(alpha = 0.36f), RoundedCornerShape(5.dp)),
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
                            .pointerInput(isDetached, isCollecting, isDismissing) {
                                if (!isDetached || isCollecting || isDismissing) return@pointerInput
                                detectDragGestures(
                                    onDragStart = {
                                        scope.launch {
                                            inspectTiltX.stop()
                                            inspectTiltY.stop()
                                            inspectOffsetX.stop()
                                            inspectOffsetY.stop()
                                        }
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        val nextTiltY = (inspectTiltY.value + dragAmount.x * 0.085f).coerceIn(-14f, 14f)
                                        val nextTiltX = (inspectTiltX.value - dragAmount.y * 0.075f).coerceIn(-12f, 12f)
                                        val nextOffX = (inspectOffsetX.value + dragAmount.x * 0.24f).coerceIn(-26f, 26f)
                                        val nextOffY = (inspectOffsetY.value + dragAmount.y * 0.24f).coerceIn(-22f, 22f)
                                        scope.launch {
                                            inspectTiltY.snapTo(nextTiltY)
                                            inspectTiltX.snapTo(nextTiltX)
                                            inspectOffsetX.snapTo(nextOffX)
                                            inspectOffsetY.snapTo(nextOffY)
                                        }
                                    },
                                    onDragEnd = {
                                        tactile.haptic(HapticCue.TICK)
                                        val releaseSpring = spring<Float>(dampingRatio = 0.58f, stiffness = 340f)
                                        scope.launch { inspectTiltX.animateTo(0f, releaseSpring) }
                                        scope.launch { inspectTiltY.animateTo(0f, releaseSpring) }
                                        scope.launch { inspectOffsetX.animateTo(0f, releaseSpring) }
                                        scope.launch { inspectOffsetY.animateTo(0f, releaseSpring) }
                                    },
                                    onDragCancel = {
                                        val releaseSpring = spring<Float>(dampingRatio = 0.62f, stiffness = 380f)
                                        scope.launch { inspectTiltX.animateTo(0f, releaseSpring) }
                                        scope.launch { inspectTiltY.animateTo(0f, releaseSpring) }
                                        scope.launch { inspectOffsetX.animateTo(0f, releaseSpring) }
                                        scope.launch { inspectOffsetY.animateTo(0f, releaseSpring) }
                                    },
                                )
                            }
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
                                    rotationX = (6f * (1f - detach) + inspectTiltX.value - tiltY * 2.2f).coerceIn(-16f, 16f)
                                    rotationY = (inspectTiltY.value + tiltX * 2.8f).coerceIn(-16f, 16f)
                                    val baseY = -0.08f * size.height * (1f - detach)
                                    translationX = inspectOffsetX.value.dp.toPx()
                                    translationY = baseY + (detachDropDp.value + inspectOffsetY.value).dp.toPx()
                                    val s = 0.96f + 0.04f * detach
                                    scaleX = s
                                    scaleY = s
                                }
                            }
                            .shadow(
                                elevation = shadowElevDp,
                                shape = RoundedCornerShape(6.dp),
                                ambientColor = Color(0xFF3A2918).copy(alpha = 0.44f),
                                spotColor = Color(0xFF281C11).copy(alpha = 0.36f),
                            )
                            .clip(RoundedCornerShape(6.dp))
                            .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.24f, deboss = 0.85f)
                            .border(1.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(6.dp))
                            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 16.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color(0xFF2A1D12)),
                        ) {
                            AsyncImage(
                                model = photoFile,
                                contentDescription = "显影相片",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )

                            // AGSL 物理级银盐药液化学显影波（950ms 自上而下渐进显影，完成态严格全透明零残留）
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                darkroomShader.setFloatUniform(
                                    "uResolution",
                                    size.width.coerceAtLeast(1f),
                                    size.height.coerceAtLeast(1f),
                                )
                                darkroomShader.setFloatUniform("uTime", waveTime)
                                darkroomShader.setFloatUniform("uProgress", developPhase)
                                darkroomShader.setFloatUniform("uExposure", 0f)
                                darkroomShader.setFloatUniform("uMode", 1f)
                                drawRect(brush = darkroomBrush)
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // 相纸底部微缩暗房冲印参数（日期 · 焦段 · 显影状态，零文本输入）
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stampText.ifBlank { "2026.12.28 · 35MM" },
                                color = Color(0xFF5D5040),
                                fontFamily = LifeFonts.TechMono,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp,
                                letterSpacing = 1.0.sp,
                                maxLines = 1,
                                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
                            )
                            Text(
                                text = if (isReadyToMount) "定影完成" else "银盐显影中",
                                color = Color(0xFF8C724A),
                                fontFamily = LifeFonts.DisplaySerif,
                                fontWeight = FontWeight.Medium,
                                fontSize = 10.sp,
                                letterSpacing = 0.8.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // 底部博物馆同源「拉丝黄铜细边 + 暖黑曜石釉面」实体主钮「装裱入馆」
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

/**
 * 暗房顶栏「重拍」实体胶囊按钮（与博物馆展厅/徽章匣同源：拉丝黄铜细边 + 暖黑曜石釉面 + 按压物理弹簧）。
 */
@Composable
private fun DarkroomObsidianBrassPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val press = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val shape = RoundedCornerShape(999.dp)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer {
                val s = 1f - press.value * 0.05f
                scaleX = s
                scaleY = s
                translationY = press.value * 2f
            }
            .shadow(
                elevation = (6f - press.value * 3f).dp,
                shape = shape,
                ambientColor = Color(0xFF281F15).copy(alpha = 0.34f),
                spotColor = Color(0xFF1F1810).copy(alpha = 0.38f),
            )
            .clip(shape)
            .drawBehind {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF383028),
                            Color(0xFF26211C),
                            Color(0xFF1A1714),
                        ),
                        startY = 0f,
                        endY = size.height,
                    ),
                )
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFFFF2D4).copy(alpha = 0.14f),
                            Color.Transparent,
                        ),
                        startY = 0f,
                        endY = size.height * 0.5f,
                    ),
                    cornerRadius = CornerRadius(size.height * 0.5f),
                )
            }
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xFFD9BA78),
                        Color(0xFFAF8E4E),
                        Color(0xFFE5C88B),
                    ),
                ),
                shape = shape,
            )
            .pointerInput(onClick) {
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            press.animateTo(1f, spring(stiffness = Spring.StiffnessHigh, dampingRatio = 0.72f))
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            press.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.58f))
                        }
                        if (released) onClick()
                    },
                )
            }
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            color = Color(0xFFF6EAD0),
            fontFamily = LifeFonts.DisplaySerif,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            letterSpacing = 1.2.sp,
        )
    }
}
