package com.lifecamera.app.ui.darkroom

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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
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
import com.lifecamera.app.shaders.DarkroomDevelopShader
import com.lifecamera.app.shaders.cottonPaperBackground
import com.lifecamera.app.ui.camera.motion.CameraMotionTokens
import com.lifecamera.app.ui.motion.LifeCameraMotion
import com.lifecamera.app.ui.theme.LifeColors
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * 拍立得日光显影自动挂墙契约（零多余点击，支持 JVM 单元测试校验）：
 * - 显影波时长：950ms（`正在显影…` → `冲印好啦 ✨`）
 * - 成品展示驻留：`550ms`
 * - 驻留结束后自动顺滑退场并挂上主照片墙，零手动确认按钮与零重拍打断
 */
internal object DarkroomAutoMountContract {
    const val DEVELOP_WAVE_DURATION_MS: Int = DarkroomDevelopShader.SILVER_HALIDE_DEVELOP_DURATION_MS
    const val POST_DEVELOP_SHOWCASE_DELAY_MS: Long = 550L
    const val EXIT_ANIM_DURATION_MS: Int = 260
    const val AUTO_MOUNT_ENABLED: Boolean = true
    const val SHOW_MANUAL_CONFIRM_BUTTON: Boolean = false
    const val SHOW_RETAKE_BUTTON: Boolean = false

    fun headerTitle(isReadyToMount: Boolean): String =
        if (isReadyToMount) "冲印好啦 ✨" else "正在显影…"

    fun shouldTriggerAutoMount(developProgress: Float, elapsedAfterDevelopMs: Long): Boolean =
        AUTO_MOUNT_ENABLED &&
            DarkroomDevelopShader.clampProgress(developProgress) >= 0.999f &&
            elapsedAfterDevelopMs >= POST_DEVELOP_SHOWCASE_DELAY_MS
}

/**
 * 拍立得/富士胶片日光显影浮层（零多余点击、显影完成自动挂上主照片墙）：
 * - 背景：清爽现代日光奶油白棉纸底纹（cottonPaperBackground）+ 柔和日光柔晕
 * - 显影仪式：相片吐片后在 950ms 内执行 AGSL 日光胶片显影波（`正在显影…` → `冲印好啦 ✨`）
 * - 自动挂墙：显影波完成后短暂展示约 550ms 成品美感，随即自动顺滑退场并直接挂上主照片墙
 */
@Composable
fun DarkroomDevelopOverlay(
    photoFile: File,
    stampText: String,
    tactile: TactileEngine,
    tiltX: Float,
    tiltY: Float,
    onAutoMountToWall: () -> Unit,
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
    var isCollecting by remember(photoFile.absolutePath) { mutableStateOf(false) }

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
                    durationMillis = DarkroomAutoMountContract.DEVELOP_WAVE_DURATION_MS,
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

        // 阶段 4：显影完成，短暂展示 550ms 成品美感后自动顺滑挂上主照片墙（零多余点击）
        isReadyToMount = true
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.TICK, volume = 0.72f)
        launch {
            actionPresence.animateTo(1f, LifeCameraMotion.BadgeHeroScaleSpring)
        }
        delay(DarkroomAutoMountContract.POST_DEVELOP_SHOWCASE_DELAY_MS)

        if (!isCollecting) {
            isCollecting = true
            entryAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = DarkroomAutoMountContract.EXIT_ANIM_DURATION_MS,
                    easing = FastOutSlowInEasing,
                ),
            )
            onAutoMountToWall()
        }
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
            // 清爽现代日光奶油白棉纸底纹（不发黄不陈旧）
            .cottonPaperBackground(
                tiltX = tiltX,
                tiltY = tiltY,
                warmth = 0.08f,
                deboss = 0.08f,
            )
            // 顶部清透日光柔光晕（轻盈呼吸感）
            .drawBehind {
                val sunCenter = Offset(
                    x = size.width * (0.50f + tiltX * 0.06f),
                    y = size.height * (0.08f + tiltY * 0.03f),
                )
                val sunGlow = 0.20f + (1f - developPhase) * 0.10f
                drawRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0xFFFFF8EE).copy(alpha = sunGlow),
                            0.45f to Color(0xFFF3F8FA).copy(alpha = sunGlow * 0.45f),
                            1.0f to Color.Transparent,
                        ),
                        center = sunCenter,
                        radius = size.maxDimension * 0.80f,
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
            // 顶栏：居中极简现代胶片显影标题（无重拍按钮，零打断）
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
            ) {
                Text(
                    text = DarkroomAutoMountContract.headerTitle(isReadyToMount),
                    color = Color(0xFF1D1D1F),
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    letterSpacing = 0.6.sp,
                )
                Text(
                    text = if (isReadyToMount) "INSTANT FILM · DONE" else "INSTANT FILM · 35MM",
                    color = Color(0xFF8C8A84),
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.Medium,
                    fontSize = 9.sp,
                    letterSpacing = 1.0.sp,
                )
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
                            .pointerInput(isDetached, isCollecting) {
                                if (!isDetached || isCollecting) return@pointerInput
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
                                shape = RoundedCornerShape(10.dp),
                                ambientColor = Color(0xFF1F2226).copy(alpha = 0.18f),
                                spotColor = Color(0xFF1F2226).copy(alpha = 0.14f),
                            )
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFFFFFFF))
                            .border(1.dp, Color(0xFFEAE6DF), RoundedCornerShape(10.dp))
                            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 16.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFFEAF2F0)),
                        ) {
                            AsyncImage(
                                model = photoFile,
                                contentDescription = "拍立得照片",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )

                            // AGSL 拍立得/富士胶片日光显影波（950ms 自上而下柔和显影，完成态严格全透明零残留）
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

                        // 相纸底部极简拍立得胶片参数行（日期 · 焦段 · 状态点，零文本输入）
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Canvas(modifier = Modifier.size(6.dp)) {
                                    drawCircle(
                                        color = if (isReadyToMount) Color(0xFF2EC4B6) else Color(0xFFFF7A45),
                                        radius = size.minDimension * 0.5f,
                                    )
                                }
                                Text(
                                    text = stampText.ifBlank { "2026.12.29 · 35MM" },
                                    color = Color(0xFF3A3A3C),
                                    fontFamily = LifeFonts.TechMono,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 11.sp,
                                    letterSpacing = 0.8.sp,
                                    maxLines = 1,
                                    style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
                                )
                            }
                            Text(
                                text = if (isReadyToMount) "READY" else "DEVELOPING",
                                color = Color(0xFF9A9892),
                                fontFamily = LifeFonts.TechMono,
                                fontWeight = FontWeight.Medium,
                                fontSize = 9.sp,
                                letterSpacing = 0.9.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // 底部极简自动挂墙微提示（无手动确认按钮，零多余点击）
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                if (isReadyToMount && actionPresence.value > 0.02f) {
                    Text(
                        text = "正在挂上照片墙 ✨",
                        color = Color(0xFF7B7872),
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        letterSpacing = 0.6.sp,
                        modifier = Modifier.graphicsLayer {
                            val pop = actionPresence.value.coerceIn(0f, 1.12f)
                            scaleX = 0.90f + 0.10f * pop
                            scaleY = 0.90f + 0.10f * pop
                            translationY = (1f - pop) * 18f
                            alpha = pop.coerceIn(0f, 1f)
                        },
                    )
                }
            }
        }
    }
}
