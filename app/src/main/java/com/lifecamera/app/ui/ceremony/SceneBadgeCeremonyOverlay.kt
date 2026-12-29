package com.lifecamera.app.ui.ceremony

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.BadgeRarity
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.shaders.BadgeCeremonyAuraShader
import com.lifecamera.app.ui.components.MedallionCoin
import com.lifecamera.app.ui.motion.LifeCameraMotion
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * 场景徽章同构分色获取仪式浮层（严格 4 幕物理弹簧时间轴，全链路无跳变物理缩放与位移）：
 * - Phase 1（0–240ms）：AGSL 暗场聚光帘经 uStageReveal 径向光圈展开 + VELVET_LATCH 轻触反馈
 * - Phase 2（240–920ms）：3D PBR MedallionCoin 中心严格锁定于 (0.5W, 0.42H)，从 scale=0.16f → 1f、rotationY=-360f → 0f 过冲破壳旋转
 *   + 7 级稀有度阶梯冲击波与专属金属谐波音效/触觉
 * - Phase 3（920ms+）：铭牌与底部按钮始终常驻布局、仅通过 graphicsLayer 弹簧展开（零纵向跳变），
 *   开放陀螺仪微倾 + 手指拖拽 3D 正反面把玩（每次越过 180° 面界触发机械棘轮触觉）
 * - Phase 4（收束）：3D 徽章沿精确指向展墙右上角黄铜徽章锚点的二次贝塞尔弧线缩小至 0.04f 自旋落入，
 *   抵达瞬间回调 onArriveTarget() 触发黄铜胶囊微弹亮光脉冲。
 */
@Composable
fun SceneBadgeCeremonyOverlay(
    scene: MomentDefinition,
    rarity: BadgeRarity,
    tactile: TactileEngine,
    tiltX: Float,
    tiltY: Float,
    onComplete: () -> Unit,
    modifier: Modifier = Modifier,
    targetBadgeAnchor: Offset? = null,
    onArriveTarget: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density

    // 4 幕核心物理驱动 Animatable
    val stageRevealAnim = remember { Animatable(0f) }
    val shockwaveAnim = remember { Animatable(0f) }
    val auraAnim = remember { Animatable(0f) }
    val coinScaleAnim = remember { Animatable(0.16f) }
    val coinRotYAnim = remember { Animatable(-360f) }
    val coinRotXAnim = remember { Animatable(0f) }
    val plaqueAnim = remember { Animatable(0f) }
    val buttonAnim = remember { Animatable(0f) }
    val flyOutAnim = remember { Animatable(0f) }

    var interactiveReady by remember(scene.id) { mutableStateOf(false) }
    var isDismissing by remember(scene.id) { mutableStateOf(false) }
    var flyStartRotY by remember(scene.id) { mutableFloatStateOf(0f) }
    var overlayOriginInRoot by remember { mutableStateOf(Offset.Zero) }

    val auraShader = remember { BadgeCeremonyAuraShader.createRuntimeShader() }
    val auraBrush = remember(auraShader) { ShaderBrush(auraShader) }

    // 连续时钟驱动星芒与星尘呼吸
    var timeSeconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(scene.id) {
        val startNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                timeSeconds = ((now - startNanos) / 1_000_000_000.0).toFloat()
            }
        }
    }

    // 把玩阶段监测 180° 正反面翻转边界，每次翻面触发机械棘轮轻触反馈
    LaunchedEffect(scene.id) {
        snapshotFlow { floor((coinRotYAnim.value + 90f) / 180f).toInt() }
            .distinctUntilChanged()
            .collect {
                if (interactiveReady && !isDismissing) {
                    tactile.haptic(HapticCue.TICK)
                }
            }
    }

    // 严格 4 幕编排：Phase 1 (0–240ms) → Phase 2 (240–920ms) → Phase 3 (920ms+)
    LaunchedEffect(scene.id) {
        interactiveReady = false
        isDismissing = false
        stageRevealAnim.snapTo(0f)
        shockwaveAnim.snapTo(0f)
        auraAnim.snapTo(0f)
        coinScaleAnim.snapTo(0.16f)
        coinRotYAnim.snapTo(-360f)
        coinRotXAnim.snapTo(0f)
        plaqueAnim.snapTo(0f)
        buttonAnim.snapTo(0f)
        flyOutAnim.snapTo(0f)

        // Phase 1（0–240ms）：暗场聚光帘经 uStageReveal 径向展开 + VELVET_LATCH 轻触反馈
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.TICK, volume = 0.78f)
        stageRevealAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        )

        // Phase 2（240–920ms）：3D 徽章破壳过冲旋转 + AGSL 阶梯冲击波扩张 + 7 级稀有度金属谐波音效/触觉
        tactile.playRarityCeremonyCue(rarity)
        val scaleJob = launch {
            coinScaleAnim.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.62f, stiffness = 240f),
            )
        }
        val spinJob = launch {
            coinRotYAnim.animateTo(
                targetValue = 0f,
                animationSpec = LifeCameraMotion.BadgeRevealSpinSpring,
            )
        }
        launch {
            shockwaveAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 680, easing = FastOutSlowInEasing),
            )
        }
        launch {
            auraAnim.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 180f),
            )
        }

        delay(680L)

        // Phase 3（920ms+）：稀有度胶囊、场景说明与底部「收下这枚！」按钮错峰弹簧落位，开放 3D 把玩
        launch {
            plaqueAnim.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.74f, stiffness = 280f),
            )
        }
        delay(95L)
        launch {
            buttonAnim.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 320f),
            )
        }
        scaleJob.join()
        spinJob.join()
        interactiveReady = true
    }

    // Phase 4（收束）：铭牌收回 → 3D 徽章沿精确贝塞尔弧线缩小自旋落入展墙黄铜徽章锚点 → 光圈收缩退场
    fun collectIntoRelicBox() {
        if (isDismissing) return
        isDismissing = true
        interactiveReady = false
        flyStartRotY = coinRotYAnim.value
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.85f)

        scope.launch {
            launch {
                buttonAnim.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = 520f))
            }
            launch {
                plaqueAnim.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = 460f))
            }
            launch {
                auraAnim.animateTo(0f, tween(durationMillis = 280, easing = LinearEasing))
            }
            delay(80L)

            val flyJob = launch {
                flyOutAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
                )
            }
            val spinOutJob = launch {
                coinRotYAnim.animateTo(
                    targetValue = flyStartRotY + 540f,
                    animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
                )
            }
            delay(220L)
            stageRevealAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
            )
            flyJob.join()
            spinOutJob.join()
            tactile.haptic(HapticCue.TICK)
            onArriveTarget()
            onComplete()
        }
    }

    BackHandler(enabled = !isDismissing) {
        if (interactiveReady) {
            collectIntoRelicBox()
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                overlayOriginInRoot = coords.positionInRoot()
            }
            .pointerInput(Unit) {
                // 严格消费全屏触摸，避免事件穿透到底层博物馆展墙
                detectTapGestures { }
            },
    ) {
        val screenW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val screenH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val stageCenterX = screenW * 0.5f
        val stageCenterY = screenH * 0.42f
        val coinSizeDp = 228.dp
        val coinSizePx = with(LocalDensity.current) { coinSizeDp.toPx() }
        val plaqueTopGapPx = with(LocalDensity.current) { 22.dp.toPx() }

        // 1. AGSL 同构分色聚光暗场 + 7 级阶梯冲击波环 + 呼吸星芒与星尘舞台
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            auraShader.setFloatUniform("uResolution", w, h)
            auraShader.setFloatUniform("uTime", timeSeconds)
            auraShader.setFloatUniform("uStageReveal", stageRevealAnim.value.coerceIn(0f, 1f))
            auraShader.setFloatUniform("uShockwave", shockwaveAnim.value.coerceIn(0f, 1f))
            auraShader.setFloatUniform("uAuraIntensity", auraAnim.value.coerceIn(0f, 1f))
            auraShader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
            auraShader.setFloatUniform(
                "uPrimaryColor",
                rarity.auraPrimary.red,
                rarity.auraPrimary.green,
                rarity.auraPrimary.blue,
            )
            auraShader.setFloatUniform(
                "uSecondaryColor",
                rarity.auraSecondary.red,
                rarity.auraSecondary.green,
                rarity.auraSecondary.blue,
            )
            auraShader.setFloatUniform("uPrismFactor", rarity.prismFactor)
            auraShader.setFloatUniform("uTierNorm", rarity.ordinal / 6.0f)
            drawRect(brush = auraBrush)
        }

        // 2. 顶部稀有度仪式微标（始终常驻布局，零跳变）
        val pPlaque = plaqueAnim.value.coerceIn(0f, 1.15f)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 24.dp)
                .height(34.dp)
                .graphicsLayer {
                    val s = (0.4f + 0.6f * pPlaque).coerceAtLeast(0.01f)
                    scaleX = s
                    scaleY = s
                    translationY = (1f - pPlaque) * -42f
                    alpha = pPlaque.coerceIn(0f, 1f)
                },
        ) {
            Text(
                text = "解锁新徽章啦 ✨",
                color = rarity.sparkleColor.copy(alpha = 0.92f),
                fontFamily = LifeFonts.DisplaySerif,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                letterSpacing = 1.6.sp,
            )
        }

        // 3. 中央 3D PBR 徽章（绝对锚定于 (0.5W, 0.42H)，不受铭牌出现/消失影响）
        val flyT = flyOutAnim.value.coerceIn(0f, 1f)
        val startCenter = Offset(stageCenterX, stageCenterY)
        val targetLocal = if (targetBadgeAnchor != null) {
            targetBadgeAnchor - overlayOriginInRoot
        } else {
            Offset(screenW * 0.84f, screenH * 0.09f)
        }
        val p2x = targetLocal.x - startCenter.x
        val p2y = targetLocal.y - startCenter.y
        val p1x = p2x * 0.88f
        val p1y = p2y - screenH * 0.14f
        val invT = 1f - flyT
        val bezierX = 2f * invT * flyT * p1x + flyT * flyT * p2x
        val bezierY = 2f * invT * flyT * p1y + flyT * flyT * p2y

        val currentScale = coinScaleAnim.value * (1f - 0.96f * flyT)
        val currentRotY = coinRotYAnim.value
        val currentRotX = (coinRotXAnim.value - tiltY * 11f).coerceIn(-22f, 22f)
        // 任意 180°/360° 翻面过冲扫光
        val sweepBoost = LifeCameraMotion.computeBadgeSweepBoost(currentRotY)

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .offset {
                    IntOffset(
                        x = (stageCenterX - coinSizePx * 0.5f).roundToInt(),
                        y = (stageCenterY - coinSizePx * 0.5f).roundToInt(),
                    )
                }
                .size(coinSizeDp)
                .graphicsLayer {
                    cameraDistance = 12f * density
                    translationX = bezierX
                    translationY = bezierY
                    val s = currentScale.coerceAtLeast(0.01f)
                    scaleX = s
                    scaleY = s
                }
                .pointerInput(scene.id, interactiveReady) {
                    if (!interactiveReady) return@pointerInput
                    val velocityTracker = VelocityTracker()
                    detectDragGestures(
                        onDragStart = {
                            velocityTracker.resetTracking()
                            scope.launch {
                                coinRotYAnim.stop()
                                coinRotXAnim.stop()
                            }
                        },
                        onDragEnd = {
                            val velocityPx = velocityTracker.calculateVelocity().x
                            val velocityDp = velocityPx / density
                            val badgeWidthPx = size.width.coerceAtLeast(1).toFloat()
                            val angularVelocityDegPerSec = (velocityPx / badgeWidthPx) * 210f

                            scope.launch {
                                if (abs(velocityDp) > LifeCameraMotion.BadgeFlingThresholdDp) {
                                    tactile.haptic(HapticCue.TICK)
                                    coinRotYAnim.animateDecay(
                                        initialVelocity = angularVelocityDegPerSec,
                                        animationSpec = exponentialDecay(
                                            frictionMultiplier = LifeCameraMotion.BadgeFlingFriction,
                                        ),
                                    )
                                }
                                val snapped = LifeCameraMotion.snapBadgeAngleToNearestFace(coinRotYAnim.value)
                                coinRotYAnim.animateTo(
                                    targetValue = snapped,
                                    animationSpec = LifeCameraMotion.BadgeFlingSnapSpring,
                                )
                            }
                            scope.launch {
                                coinRotXAnim.animateTo(
                                    targetValue = 0f,
                                    animationSpec = LifeCameraMotion.BadgeFlingSnapSpring,
                                )
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                val snapped = LifeCameraMotion.snapBadgeAngleToNearestFace(coinRotYAnim.value)
                                coinRotYAnim.animateTo(snapped, LifeCameraMotion.BadgeFlingSnapSpring)
                            }
                            scope.launch {
                                coinRotXAnim.animateTo(0f, LifeCameraMotion.BadgeFlingSnapSpring)
                            }
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val badgeWidthPx = size.width.coerceAtLeast(1).toFloat()
                            val badgeHeightPx = size.height.coerceAtLeast(1).toFloat()
                            val deltaYDeg = (dragAmount.x / badgeWidthPx) * 210f
                            val deltaXDeg = (-dragAmount.y / badgeHeightPx) * 36f
                            scope.launch {
                                coinRotYAnim.snapTo(coinRotYAnim.value + deltaYDeg)
                                coinRotXAnim.snapTo((coinRotXAnim.value + deltaXDeg).coerceIn(-18f, 18f))
                            }
                        },
                    )
                },
        ) {
            if (stageRevealAnim.value > 0.02f) {
                MedallionCoin(
                    moment = scene,
                    tiltX = tiltX,
                    tiltY = tiltY,
                    elevationDp = 24f,
                    rotationYDeg = currentRotY,
                    rotationXDeg = currentRotX,
                    sweepBoost = sweepBoost,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // 4. Phase 3 三层铭牌（始终常驻布局，仅通过 graphicsLayer 物理展开，绝不挤压徽章位移）
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .offset {
                    IntOffset(
                        x = 0,
                        y = (stageCenterY + coinSizePx * 0.5f + plaqueTopGapPx).roundToInt(),
                    )
                }
                .padding(horizontal = 28.dp)
                .graphicsLayer {
                    val s = (0.72f + 0.28f * pPlaque).coerceAtLeast(0.01f)
                    scaleX = s
                    scaleY = s
                    translationY = (1f - pPlaque) * 48f
                    alpha = pPlaque.coerceIn(0f, 1f)
                },
        ) {
            // 1. 稀有度胶囊（如 `稀有 · RARE`）
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                rarity.shadowEdge.copy(alpha = 0.72f),
                                rarity.metalBase.copy(alpha = 0.42f),
                                rarity.shadowEdge.copy(alpha = 0.72f),
                            )
                        )
                    )
                    .border(1.2.dp, rarity.plaqueBorder, RoundedCornerShape(999.dp))
                    .padding(horizontal = 14.dp, vertical = 5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(rarity.highlightRim),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = rarity.capsuleLabel(),
                    color = rarity.sparkleColor,
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 1.4.sp,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 2. 中文场景名 + 英文副标
            Text(
                text = scene.title,
                color = Color(0xFFFAF6EE),
                fontFamily = LifeFonts.DisplaySerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 28.sp,
                letterSpacing = 3.0.sp,
                textAlign = TextAlign.Center,
            )
            if (scene.subtitle.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = scene.subtitle,
                    color = rarity.highlightRim.copy(alpha = 0.78f),
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    letterSpacing = 2.0.sp,
                    textAlign = TextAlign.Center,
                )
            }

            if (scene.poeticInscription.isNotBlank()) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = scene.poeticInscription,
                    color = Color(0xFFDCD5C9),
                    fontFamily = LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    lineHeight = 23.sp,
                    letterSpacing = 0.8.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "划一划可以 360° 转着看哦",
                color = Color(0xFFA6A096),
                fontFamily = LifeFonts.DisplaySerif,
                fontSize = 11.5.sp,
                letterSpacing = 0.6.sp,
            )
        }

        // 5. 底部「收下这枚！」稀有度镶边立体按钮（始终常驻布局，自适应深浅文字高对比度）
        val pBtn = buttonAnim.value.coerceIn(0f, 1.15f)
        val buttonTextColor = when (rarity) {
            BadgeRarity.UNCOMMON, BadgeRarity.RARE, BadgeRarity.ARTIFACT -> rarity.sparkleColor
            BadgeRarity.COMMON, BadgeRarity.EPIC, BadgeRarity.LEGENDARY, BadgeRarity.MYTHIC -> Color(0xFF191512)
        }
        val btnShape = RoundedCornerShape(999.dp)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 28.dp)
                .height(64.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .graphicsLayer {
                        val s = (0.70f + 0.30f * pBtn).coerceAtLeast(0.01f)
                        scaleX = s
                        scaleY = s
                        translationY = (1f - pBtn) * 64f
                        alpha = pBtn.coerceIn(0f, 1f)
                    }
                    .shadow(
                        elevation = 14.dp,
                        shape = btnShape,
                        ambientColor = rarity.auraPrimary.copy(alpha = 0.45f),
                        spotColor = rarity.auraPrimary.copy(alpha = 0.55f),
                    )
                    .clip(btnShape)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                rarity.shadowEdge,
                                rarity.metalBase,
                                rarity.shadowEdge,
                            )
                        )
                    )
                    .border(1.4.dp, rarity.highlightRim.copy(alpha = 0.88f), btnShape)
                    .pointerInput(isDismissing, interactiveReady) {
                        detectTapGestures {
                            if (pBtn > 0.25f && !isDismissing) {
                                collectIntoRelicBox()
                            }
                        }
                    }
                    .padding(horizontal = 36.dp, vertical = 14.dp),
            ) {
                Text(
                    text = "收下这枚！",
                    color = buttonTextColor,
                    fontFamily = LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    letterSpacing = 1.4.sp,
                )
            }
        }
    }
}
