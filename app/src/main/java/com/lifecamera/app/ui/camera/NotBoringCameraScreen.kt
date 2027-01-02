package com.lifecamera.app.ui.camera

import android.graphics.Color as AndroidColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.LocalVolumeShutterDispatcher
import com.lifecamera.app.VolumeShutterDispatcher
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileAcousticContract
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.shaders.FocusGearRingShader
import com.lifecamera.app.shaders.FocusOpticalScaleContract
import com.lifecamera.app.shaders.KnurledCylinderWheelShader
import com.lifecamera.app.shaders.ceramicShutterDome
import com.lifecamera.app.shaders.cncRecessedWell
import com.lifecamera.app.shaders.flameAcrylicFlashCavity
import com.lifecamera.app.shaders.machinedGraphiteCap
import com.lifecamera.app.ui.accessibility.AccessibilitySemanticsContract
import com.lifecamera.app.ui.accessibility.AppAccessibilityLabelSpec
import com.lifecamera.app.ui.camera.motion.CameraMotionTokens
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.theme.ContrastTypographyContract
import com.lifecamera.app.ui.theme.LifeFonts
import com.lifecamera.app.ui.theme.MuseumTypographyTokens
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 形态 B：(Not Boring) Camera 专业机身五大核心硬件控件与 AGSL 渲染组件库：
 * - 顶部电光紫 10 齿横向滚轮（AGSL KnurledCylinderWheelShader + WheelFlingDecay + WheelDetentSnapSpring）
 * - 顶部右侧烈焰橙红闪光拨杆（FlashToggleThrowSpring + >=0.12f 点亮 + 103% 机械止动过冲 + 过 0.5f 触觉）
 * - 底部左侧竖向焦段滑槽（ZoomTrackSlideSpring + 速度挤压形变 + 联动取景玻璃 OpticalLensBounceSpring）
 * - 底部居中陶瓷白 `+` 快门键（ProShutterPressSpring 0.92×/+3dp + 基坑内光衰减 40% + ProShutterReboundSpring）
 * - 底部右侧琥珀 12 齿竖向曝光滚轮（AGSL + 惯性滑行 + 磁吸落槽 + uAmbientGlow 0.28f→0.48f）
 * - M 模式 3D 珊瑚红 24 齿手动对焦环（FocusGearRingShader + 两段式 167ms 实体弹出 + 环形拖拽旋转）
 *
 * 注：主容器已统一收拢至 `DualFormCameraHost.kt`，保留此入口用于向后兼容。
 */
@Composable
fun NotBoringCameraScreen(
    openProgress: Float,
    session: CameraHardwareSession,
    tactile: TactileEngine,
    onCollapseToPico: () -> Unit,
    onPhotoCaptured: (photoFile: File) -> Unit,
    modifier: Modifier = Modifier,
    isFrontCamera: Boolean = session.useFrontCamera,
    onToggleLensFacing: () -> Unit = { session.toggleLens() },
    initialTimerMode: ProSelfTimerMode = ProSelfTimerMode.OFF,
    initialCountdownRemainingSeconds: Int? = null,
    volumeShutterDispatcher: VolumeShutterDispatcher = LocalVolumeShutterDispatcher.current,
    onShutterTriggerOverride: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 委派给统一共享取景器宿主，确保任何路径进入均遵守零黑帧、零渐隐红线
    val picoAnim = remember { Animatable(1f) }
    val proAnim = remember { Animatable(openProgress.coerceIn(0f, 1f)) }
    LaunchedEffect(openProgress) {
        proAnim.snapTo(openProgress.coerceIn(0f, 1f))
    }

    var timerMode by remember(initialTimerMode) { mutableStateOf(initialTimerMode) }
    var countdownRemainingSeconds by remember(initialCountdownRemainingSeconds) {
        mutableStateOf(initialCountdownRemainingSeconds)
    }
    var countdownJob by remember { mutableStateOf<Job?>(null) }
    var lastHapticSecond by remember { mutableStateOf<Int?>(null) }

    val latestOpenProgress by rememberUpdatedState(openProgress)
    val latestOnToggleLensFacing by rememberUpdatedState(onToggleLensFacing)
    val latestOnPhotoCaptured by rememberUpdatedState(onPhotoCaptured)
    val latestOnShutterOverride by rememberUpdatedState(onShutterTriggerOverride)

    fun cancelCountdown(withHaptic: Boolean) {
        countdownJob?.cancel()
        countdownJob = null
        val hadActive = countdownRemainingSeconds != null
        countdownRemainingSeconds = null
        lastHapticSecond = null
        if (withHaptic && hadActive) {
            tactile.haptic(HapticCue.TICK)
        }
    }

    fun triggerImmediateCapture() {
        val override = latestOnShutterOverride
        if (override != null) {
            override.invoke()
            return
        }
        if (session.isCapturing || !session.hasCameraPermission || !session.cameraAvailable) return
        tactile.feedback(MechanicalSound.SHUTTER_CLACK, HapticCue.HEAVY_THUD)
        session.takePicture(
            context = context,
            scope = scope,
            onSaved = { file -> latestOnPhotoCaptured(file) },
            onError = { session.finishCapture() },
            targetAspectRatio = session.proAspectRatio.ratioFloat,
            filmStyle = session.currentStyle,
        )
    }

    fun handleShutterCommand() {
        if (session.isCapturing) return
        when (ProSelfTimerContract.resolveShutterAction(timerMode, countdownRemainingSeconds)) {
            ProSelfTimerShutterAction.CANCEL_COUNTDOWN -> {
                cancelCountdown(withHaptic = true)
            }
            ProSelfTimerShutterAction.CAPTURE_IMMEDIATELY -> {
                triggerImmediateCapture()
            }
            ProSelfTimerShutterAction.START_COUNTDOWN -> {
                val sequence = ProSelfTimerContract.computeCountdownSequence(timerMode)
                if (sequence.isEmpty()) {
                    triggerImmediateCapture()
                    return
                }
                countdownJob?.cancel()
                lastHapticSecond = null
                countdownJob = scope.launch {
                    try {
                        for (sec in sequence) {
                            countdownRemainingSeconds = sec
                            if (ProSelfTimerContract.shouldTriggerCountdownTickHaptic(sec, lastHapticSecond)) {
                                lastHapticSecond = sec
                                tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.42f)
                            }
                            delay(ProSelfTimerContract.COUNTDOWN_TICK_INTERVAL_MS)
                        }
                        countdownRemainingSeconds = null
                        lastHapticSecond = null
                        countdownJob = null
                        triggerImmediateCapture()
                    } finally {
                        if (countdownJob?.isActive != true) {
                            countdownRemainingSeconds = null
                            lastHapticSecond = null
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(openProgress) {
        if (openProgress < 0.5f && countdownRemainingSeconds != null) {
            cancelCountdown(withHaptic = false)
        }
    }

    // 绑定实体音量键快门分发器（高优先级接入自拍倒计时状态机，退场自动注销并取消残余倒计时）
    DisposableEffect(volumeShutterDispatcher) {
        val unregister = volumeShutterDispatcher.registerListener(priority = 10) {
            if (latestOpenProgress < 0.5f) {
                return@registerListener false
            }
            handleShutterCommand()
            true
        }
        onDispose {
            unregister()
            countdownJob?.cancel()
            countdownJob = null
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val statusBarTopDp = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
        val navBarBottomDp = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
        val layoutMetrics = computeDualFormLayoutMetrics(
            screenW = maxWidth,
            screenH = maxHeight,
            statusBarTopDp = statusBarTopDp,
            navBarBottomDp = navBarBottomDp,
        )
        val isProOverlayInteractive = openProgress >= 0.5f

        DualFormCameraHost(
            cameraMode = CameraFormMode.PRO_FULLSCREEN,
            picoOpenAnim = picoAnim,
            proExpandAnim = proAnim,
            session = session,
            memories = emptyList(),
            tactile = tactile,
            onClose = onCollapseToPico,
            onExpandToPro = {},
            onCollapseToPico = onCollapseToPico,
            onPhotoCaptured = onPhotoCaptured,
            modifier = Modifier.fillMaxSize(),
        )

        // 在取景器顶部既有工业功能区周边克制融入前后镜头切换与 3s/10s 自拍倒计时微开关，
        // 并在倒计时激活时于取景器中央以大号等宽 TechMono 显示倒数（零新 Canvas、零渐隐原语）
        if (isProOverlayInteractive) {
            val vfCenterYDp = layoutMetrics.proViewfinderTopDp + layoutMetrics.proViewfinderMaxHeightDp * 0.5f
            val vfTopDp = (vfCenterYDp - layoutMetrics.proViewfinderHeightDp * 0.5f).coerceAtLeast(0.dp)
            val dualToggleVisible = session.hasCameraPermission && session.cameraAvailable
            val topEndInsetDp = if (dualToggleVisible) 48.dp else 10.dp

            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = vfTopDp)
                    .size(
                        width = layoutMetrics.proViewfinderActualWidthDp,
                        height = layoutMetrics.proViewfinderHeightDp,
                    ),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 4.dp, end = topEndInsetDp),
                ) {
                    ProLensFacingMicroSwitch(
                        isFrontCamera = isFrontCamera,
                        interactive = true,
                        tactile = tactile,
                        onToggleLensFacing = { latestOnToggleLensFacing() },
                        modifier = Modifier.testTag(ProSelfTimerContract.TEST_TAG_LENS_SWITCH),
                    )
                    ProSelfTimerMicroSwitch(
                        mode = timerMode,
                        isCountingDown = countdownRemainingSeconds != null,
                        interactive = true,
                        tactile = tactile,
                        onCycleMode = {
                            val nextMode = timerMode.next()
                            timerMode = nextMode
                            if (nextMode == ProSelfTimerMode.OFF && countdownRemainingSeconds != null) {
                                cancelCountdown(withHaptic = false)
                            }
                        },
                        modifier = Modifier.testTag(ProSelfTimerContract.TEST_TAG_TIMER_SWITCH),
                    )
                }

                val activeSec = countdownRemainingSeconds
                if (activeSec != null && activeSec > 0) {
                    ProSelfTimerCountdownOverlay(
                        remainingSeconds = activeSec,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .testTag(ProSelfTimerContract.TEST_TAG_COUNTDOWN_OVERLAY),
                    )
                }
            }

            // 当自拍倒计时已武装（3s/10s）或正在倒数时，轻量化接管居中陶瓷快门点击以启停倒计时；
            // 倒计时为 OFF 且未倒数时完全卸载，100% 透传给既有陶瓷快门原生交互。
            if (timerMode != ProSelfTimerMode.OFF || countdownRemainingSeconds != null) {
                val shutterDiameter = layoutMetrics.proShutterDiameterDp
                val shutterTopDp = (layoutMetrics.proShutterCenterYDp - shutterDiameter * 0.5f).coerceAtLeast(0.dp)
                val isCounting = countdownRemainingSeconds != null
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = shutterTopDp)
                        .size(shutterDiameter)
                        .clip(CircleShape)
                        .testTag(ProSelfTimerContract.TEST_TAG_TIMER_SHUTTER_INTERCEPTOR)
                        .semantics {
                            role = Role.Button
                            contentDescription = if (isCounting) {
                                "取消自拍倒计时"
                            } else {
                                "启动${timerMode.badgeLabel}自拍倒计时快门"
                            }
                            onClick(label = if (isCounting) "取消倒计时" else "倒计时拍照") {
                                handleShutterCommand()
                                true
                            }
                        }
                        .pointerInput(timerMode, countdownRemainingSeconds) {
                            detectTapGestures { handleShutterCommand() }
                        },
                )
            }
        }
    }
}

/**
 * 哑光石墨圆帽按键（嵌入 CNC 铣削深槽 `cncRecessedWell` + 精密车削石墨圆帽 `machinedGraphiteCap`）。
 */
@Composable
internal fun ProGraphiteCircleButton(
    size: Dp,
    highlighted: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    accessibilityLabel: String = "相机按键",
    accessibilityState: String = "",
    content: @Composable () -> Unit,
) {
    val pressAnim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val semanticDesc = remember(accessibilityLabel, accessibilityState) {
        AccessibilitySemanticsContract.buildCameraControlDescription(
            controlName = accessibilityLabel,
            stateLabel = accessibilityState,
        )
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .cncRecessedWell(isCircle = true, depth = 1.0f)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = semanticDesc
                if (accessibilityState.isNotBlank()) {
                    stateDescription = accessibilityState
                }
                if (enabled) {
                    onClick(label = accessibilityLabel) {
                        onClick()
                        true
                    }
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        scope.launch { pressAnim.animateTo(1f, CameraMotionTokens.ProShutterPressSpring) }
                        val released = tryAwaitRelease()
                        scope.launch { pressAnim.animateTo(0f, CameraMotionTokens.ProShutterReboundSpring) }
                        if (released) onClick()
                    },
                )
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize(0.92f)
                .graphicsLayer {
                    val p = pressAnim.value
                    val s = 1f - 0.055f * p
                    scaleX = s
                    scaleY = s
                    translationY = p * 1.4.dp.toPx()
                }
                .machinedGraphiteCap(
                    pressedProvider = { pressAnim.value },
                    highlighted = highlighted,
                    tiltX = tiltX,
                    tiltY = tiltY,
                ),
        ) {
            content()
        }
    }
}

/**
 * 顶部居中横向 3D 电光紫风格/LUT 滚轮（10 齿，AGSL KnurledCylinderWheelShader 实时着色）：
 * - 水平拖拽 + VelocityTracker 惯性滑行（WheelFlingDecay）+ 磁吸棘轮落槽（WheelDetentSnapSpring）
 * - 每越过一档触发触觉与棘轮音，并通知外部展开顶部 STYLE 刻度尺与柔隐 3×3 构图线
 */
@Composable
internal fun ProElectricPurpleLutWheel(
    width: Dp,
    height: Dp,
    enabled: Boolean,
    recessDepthProvider: () -> Float,
    seatSpinOffsetProvider: () -> Float,
    tactile: TactileEngine,
    onStepStyle: (Int) -> Unit,
    onScrollActiveChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
) {
    val scope = rememberCoroutineScope()
    val wheelAngleAnim = remember { Animatable(0f) }
    val activeGlowAnim = remember { Animatable(0.18f) }
    var lastDetentIndex by remember { mutableIntStateOf(0) }
    var lastFilmDetentTriggerMs by remember { mutableLongStateOf(Long.MIN_VALUE) }
    var instantAngularVelDegPerSec by remember { mutableFloatStateOf(0f) }

    val shader = remember { KnurledCylinderWheelShader.createRuntimeShaderOrNull() }
    val shaderBrush = remember(shader) { shader?.let(::ShaderBrush) }

    fun checkDetentCrossing(
        angleRad: Float,
        velocityNormalized: Float = 0.28f,
        angularVelocityDegPerSec: Float = instantAngularVelDegPerSec,
    ) {
        val nextIdx = CameraMotionTokens.wheelAngleToDetentIndex(
            angleRad = angleRad,
            detentStepRad = CameraMotionTokens.PURPLE_WHEEL_DETENT_RAD,
        )
        if (nextIdx != lastDetentIndex) {
            val delta = nextIdx - lastDetentIndex
            lastDetentIndex = nextIdx
            onStepStyle(if (delta > 0) 1 else -1)
            val nowMs = android.os.SystemClock.elapsedRealtime()
            val phaseError = ProMechanicalShutterAndDialContract.computeDetentPhaseError(
                angleRad = angleRad,
                detentStepRad = CameraMotionTokens.PURPLE_WHEEL_DETENT_RAD,
            )
            val feedbackSpec = ProMechanicalShutterAndDialContract.computeDialDetentFeedbackSpec(
                angularVelocityDegPerSec = angularVelocityDegPerSec,
                detentPhaseError = phaseError,
                renderTier = renderTier,
                isSilentMode = !tactile.soundEnabled,
            )
            if (ProViewfinderOpticalCraftContract.shouldTriggerFilmStockDetent(
                    nowMs = nowMs,
                    lastTriggerMs = lastFilmDetentTriggerMs,
                    isSilentMode = !tactile.soundEnabled,
                    hapticsEnabled = tactile.hapticsEnabled,
                    minIntervalMs = feedbackSpec.debounceIntervalMs,
                ) && ProMechanicalShutterAndDialContract.shouldAcceptDialDetentTrigger(
                    nowMs = nowMs,
                    lastTriggerMs = lastFilmDetentTriggerMs,
                    feedbackSpec = feedbackSpec,
                )
            ) {
                lastFilmDetentTriggerMs = nowMs
                tactile.playKnurledWheelTick(maxOf(velocityNormalized, feedbackSpec.normalizedVelocity))
            }
        }
    }

    Box(
        modifier = modifier
            .size(width = width, height = height)
            .cncRecessedWell(cornerRadius = 16.dp, depth = 1.05f)
            .semantics(mergeDescendants = true) {
                val filmWheelSemantic = AppAccessibilityLabelSpec.cameraFilmWheelSemantics()
                role = Role.Button
                contentDescription = filmWheelSemantic.contentDescription
                filmWheelSemantic.stateDescription?.let { stateDescription = it }
                if (enabled) {
                    onClick(label = filmWheelSemantic.clickActionLabel ?: "切换下一个胶片风格") {
                        onStepStyle(1)
                        true
                    }
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val velocityTracker = VelocityTracker()
                var dragAngle = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragAngle = wheelAngleAnim.value
                        velocityTracker.resetTracking()
                        onScrollActiveChanged(true)
                        scope.launch { activeGlowAnim.animateTo(0.46f, tween(80)) }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        val deltaRad = dragAmount * 0.018f
                        // 维护本地累计角度避免高刷下并发 snapTo 读取旧值导致竞态发涩
                        dragAngle += deltaRad
                        val targetAngle = dragAngle
                        val angVelDegPerSec = (deltaRad * 60f * (180f / PI.toFloat()))
                        instantAngularVelDegPerSec = angVelDegPerSec
                        val normVel = TactileAcousticContract.normalizeDragVelocity(
                            velocityMagnitude = dragAmount * 60f,
                            referenceMax = 1800f,
                        )
                        checkDetentCrossing(targetAngle, normVel, angVelDegPerSec)
                        scope.launch {
                            wheelAngleAnim.snapTo(targetAngle)
                        }
                    },
                    onDragEnd = {
                        val vxPx = velocityTracker.calculateVelocity().x
                        val initialRadVel = (vxPx * 0.015f).coerceIn(-18f, 18f)
                        scope.launch {
                            if (abs(initialRadVel) > 0.35f) {
                                wheelAngleAnim.animateDecay(
                                    initialVelocity = initialRadVel,
                                    animationSpec = CameraMotionTokens.WheelFlingDecay,
                                ) {
                                    val decayAngVelDeg = velocity * (180f / PI.toFloat())
                                    instantAngularVelDegPerSec = decayAngVelDeg
                                    val decayVelNorm = TactileAcousticContract.normalizeDragVelocity(
                                        velocityMagnitude = velocity,
                                        referenceMax = 14f,
                                    )
                                    checkDetentCrossing(value, decayVelNorm, decayAngVelDeg)
                                }
                            }
                            instantAngularVelDegPerSec = 0f
                            val snapped = CameraMotionTokens.snapWheelAngleToDetent(
                                angleRad = wheelAngleAnim.value,
                                detentStepRad = CameraMotionTokens.PURPLE_WHEEL_DETENT_RAD,
                            )
                            wheelAngleAnim.animateTo(
                                targetValue = snapped,
                                animationSpec = CameraMotionTokens.WheelDetentSnapSpring,
                            ) {
                                checkDetentCrossing(value, 0.22f, 0f)
                            }
                            activeGlowAnim.animateTo(0.18f, tween(180))
                            onScrollActiveChanged(false)
                        }
                    },
                    onDragCancel = {
                        instantAngularVelDegPerSec = 0f
                        scope.launch {
                            val snapped = CameraMotionTokens.snapWheelAngleToDetent(
                                angleRad = wheelAngleAnim.value,
                                detentStepRad = CameraMotionTokens.PURPLE_WHEEL_DETENT_RAD,
                            )
                            wheelAngleAnim.animateTo(snapped, CameraMotionTokens.WheelDetentSnapSpring)
                            activeGlowAnim.animateTo(0.18f, tween(180))
                            onScrollActiveChanged(false)
                        }
                    },
                )
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    val step = if (offset.x >= size.width * 0.5f) 1 else -1
                    onScrollActiveChanged(true)
                    scope.launch {
                        activeGlowAnim.animateTo(0.46f, tween(60))
                        val target = CameraMotionTokens.snapWheelAngleToDetent(
                            angleRad = wheelAngleAnim.value + step * CameraMotionTokens.PURPLE_WHEEL_DETENT_RAD,
                            detentStepRad = CameraMotionTokens.PURPLE_WHEEL_DETENT_RAD,
                        )
                        wheelAngleAnim.animateTo(target, CameraMotionTokens.WheelDetentSnapSpring) {
                            checkDetentCrossing(value)
                        }
                        activeGlowAnim.animateTo(0.18f, tween(180))
                        onScrollActiveChanged(false)
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val outerCorner = 16.dp.toPx()
            val recess = recessDepthProvider().coerceIn(0f, 1.2f)
            val glow = activeGlowAnim.value

            // 活跃态电紫微辉光溢出深井外沿
            if (glow > 0.20f) {
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            ProPalette.LutRidgeBright.copy(alpha = (glow * 0.42f).coerceIn(0f, 0.34f)),
                            Color.Transparent,
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.5f),
                        radius = size.maxDimension * 0.66f,
                    ),
                    topLeft = Offset(-3.dp.toPx(), -3.dp.toPx()),
                    size = Size(size.width + 6.dp.toPx(), size.height + 6.dp.toPx()),
                    cornerRadius = CornerRadius(outerCorner + 3.dp.toPx(), outerCorner + 3.dp.toPx()),
                )
            }

            // AGSL v3 3D 鼓形拱顶 + 10 道圆头凹槽电光紫罗兰滚轮（含 Filament GGX 各向异性拉丝与 API < 33 安全回退）
            val pad = 4.dp.toPx()
            val wheelW = (size.width - pad * 2f).coerceAtLeast(1f)
            val wheelH = (size.height - pad * 2f).coerceAtLeast(1f)
            if (shader != null && shaderBrush != null) {
                val renderPhaseError = ProMechanicalShutterAndDialContract.computeDetentPhaseError(
                    angleRad = wheelAngleAnim.value,
                    detentStepRad = CameraMotionTokens.PURPLE_WHEEL_DETENT_RAD,
                )
                val dialVisualSpec = ProMechanicalShutterAndDialContract.computeDialDetentFeedbackSpec(
                    angularVelocityDegPerSec = instantAngularVelDegPerSec,
                    detentPhaseError = renderPhaseError,
                    renderTier = renderTier,
                    isSilentMode = !tactile.soundEnabled,
                )
                val effectiveGlow = (glow + dialVisualSpec.knurlShadowBreath * 0.14f).coerceIn(0f, 0.72f)
                val effectiveTiltX = (tiltX + dialVisualSpec.highlightMicroShiftNormalized * 0.18f).coerceIn(-1f, 1f)
                shader.setFloatUniform("uResolution", wheelW, wheelH)
                shader.setFloatUniform("uWheelAngleRad", wheelAngleAnim.value + seatSpinOffsetProvider())
                shader.setFloatUniform("uOrientation", 0f)
                shader.setFloatUniform("uRibCount", 10f)
                shader.setFloatUniform("uRecessDepth", recess)
                shader.setFloatUniform("uAmbientGlow", effectiveGlow)
                shader.setFloatUniform("uColorRidge", 0.455f, 0.118f, 0.835f)  // #741ED5
                shader.setFloatUniform("uColorMid", 0.247f, 0.031f, 0.639f)    // #3F08A3
                shader.setFloatUniform("uColorValley", 0.106f, 0.008f, 0.459f) // #1B0275
                shader.setFloatUniform("uTilt", effectiveTiltX, tiltY.coerceIn(-1f, 1f))

                translate(left = pad, top = pad) {
                    drawRect(
                        brush = shaderBrush,
                        size = Size(wheelW, wheelH),
                    )
                }
            } else {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            ProPalette.LutValleyDeep,
                            ProPalette.LutRidgeBright,
                            ProPalette.LutValleyDeep,
                        ),
                        startX = pad,
                        endX = pad + wheelW,
                    ),
                    topLeft = Offset(pad, pad),
                    size = Size(wheelW, wheelH),
                    cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                )
            }
        }
    }
}

/**
 * 底部右侧竖向琥珀橙 3D 曝光/手动滚轮（12 齿，复用 AGSL KnurledCylinderWheelShader）：
 * - 竖向拖拽 + 惯性滑行 + 磁吸落槽至 exposureIndex
 * - 活跃态 uAmbientGlow 由 0.28f → 0.48f，联动底行 R12 HUD 琥珀金微脉冲与右侧竖向 EV 刻度尺
 */
@Composable
internal fun ProAmberVerticalExposureWheel(
    width: Dp,
    height: Dp,
    enabled: Boolean,
    recessDepthProvider: () -> Float,
    seatSpinOffsetProvider: () -> Float,
    ambientGlowFactorProvider: () -> Float,
    tactile: TactileEngine,
    onStepExposure: (Int) -> Boolean,
    onScrollActiveChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    currentExposureIndexProvider: () -> Int = { 0 },
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
) {
    val scope = rememberCoroutineScope()
    val wheelAngleAnim = remember { Animatable(0f) }
    val activeGlowAnim = remember { Animatable(0.36f) }
    var lastSettledAngleRad by remember { mutableFloatStateOf(0f) }
    var lastAmberDetentTriggerMs by remember { mutableLongStateOf(Long.MIN_VALUE) }
    var instantAngularVelDegPerSec by remember { mutableFloatStateOf(0f) }
    val hapticEvaluator = remember { DialDetentHapticEvaluator() }

    val shader = remember { KnurledCylinderWheelShader.createRuntimeShaderOrNull() }
    val shaderBrush = remember(shader) { shader?.let(::ShaderBrush) }

    fun checkDetentCrossing(
        angleRad: Float,
        velocityNormalized: Float = 0.30f,
        angularVelocityDegPerSec: Float = instantAngularVelDegPerSec,
    ) {
        val prevExposureIdx = currentExposureIndexProvider()
        val stepEv = ProFilmLutToneMappingAndExposureGuardContract.DEFAULT_EV_STEP_SIZE
        // 向上滑（angleRad 减小）增加曝光，向下滑（angleRad 增大）降低曝光，经 1/3 EV 滞回死区防边界抖动
        val continuousStepDelta = -(angleRad - lastSettledAngleRad) / CameraMotionTokens.AMBER_WHEEL_DETENT_RAD
        val microStep = ProFilmLutToneMappingAndExposureGuardContract.quantizeExposureStep(
            continuousEv = (prevExposureIdx + continuousStepDelta) * stepEv,
            previousStepIndex = prevExposureIdx,
        )
        if (microStep.didStepChange) {
            val step = if (microStep.stepIndex > prevExposureIdx) 1 else -1
            lastSettledAngleRad -= step * CameraMotionTokens.AMBER_WHEEL_DETENT_RAD
            if (onStepExposure(step)) {
                val nextExposureIdx = currentExposureIndexProvider()
                val nextEv = microStep.evValue
                val evSnap = ProOpticalDialAndHapticsContract.computeEvMagneticSnap(rawEv = nextEv)
                val nowMs = android.os.SystemClock.elapsedRealtime()
                val phaseError = ProMechanicalShutterAndDialContract.computeDetentPhaseError(
                    angleRad = angleRad,
                    detentStepRad = CameraMotionTokens.AMBER_WHEEL_DETENT_RAD,
                )
                val feedbackSpec = ProMechanicalShutterAndDialContract.computeDialDetentFeedbackSpec(
                    angularVelocityDegPerSec = angularVelocityDegPerSec,
                    detentPhaseError = phaseError,
                    renderTier = renderTier,
                    isSilentMode = !tactile.soundEnabled,
                )
                val decision = hapticEvaluator.evaluate(
                    snap = evSnap,
                    nowMs = nowMs,
                    velocityNormalized = velocityNormalized,
                    isMajorDetent = microStep.isMajorStop,
                )
                if (microStep.didCrossZeroDetent ||
                    decision.kind == DialDetentHapticKind.ZERO_CENTER_DOUBLE_CLICK ||
                    ExposureCompensationContract.didHitZeroDetent(prevExposureIdx, nextExposureIdx)
                ) {
                    // 跨过 0.0 EV 中心机械磁吸零点：清脆双击微触觉确认，便于盲操精准回零
                    lastAmberDetentTriggerMs = nowMs
                    tactile.playDialZeroCenterConfirm()
                } else if (decision.shouldTrigger &&
                    ProMechanicalShutterAndDialContract.shouldAcceptDialDetentTrigger(
                        nowMs = nowMs,
                        lastTriggerMs = lastAmberDetentTriggerMs,
                        feedbackSpec = feedbackSpec,
                    )
                ) {
                    lastAmberDetentTriggerMs = nowMs
                    tactile.playKnurledWheelTick(maxOf(decision.velocityNormalized, feedbackSpec.normalizedVelocity))
                }
            }
        }
    }

    Box(
        modifier = modifier
            .size(width = width, height = height)
            .cncRecessedWell(cornerRadius = 16.dp, depth = 1.05f, warmBounce = 0.9f)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = AccessibilitySemanticsContract.buildCameraControlDescription(
                    controlName = "曝光补偿滚轮",
                    stateLabel = "上下滑动调整曝光",
                )
                if (enabled) {
                    onClick(label = "调整曝光补偿") {
                        onStepExposure(1)
                        true
                    }
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val velocityTracker = VelocityTracker()
                var dragAngle = 0f
                detectVerticalDragGestures(
                    onDragStart = {
                        dragAngle = wheelAngleAnim.value
                        velocityTracker.resetTracking()
                        onScrollActiveChanged(true)
                        scope.launch { activeGlowAnim.animateTo(0.58f, tween(50)) }
                    },
                    onVerticalDrag = { change, dy ->
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        val deltaRad = dy * 0.022f
                        // 维护本地累计角度避免高刷下并发 snapTo 读取旧值导致竞态发涩
                        dragAngle += deltaRad
                        val targetAngle = dragAngle
                        val angVelDegPerSec = (deltaRad * 60f * (180f / PI.toFloat()))
                        instantAngularVelDegPerSec = angVelDegPerSec
                        val normVel = TactileAcousticContract.normalizeDragVelocity(
                            velocityMagnitude = dy * 60f,
                            referenceMax = 1600f,
                        )
                        checkDetentCrossing(targetAngle, normVel, angVelDegPerSec)
                        scope.launch {
                            wheelAngleAnim.snapTo(targetAngle)
                        }
                    },
                    onDragEnd = {
                        val vyPx = velocityTracker.calculateVelocity().y
                        val initialRadVel = (vyPx * 0.018f).coerceIn(-20f, 20f)
                        scope.launch {
                            if (abs(initialRadVel) > 0.35f) {
                                wheelAngleAnim.animateDecay(
                                    initialVelocity = initialRadVel,
                                    animationSpec = CameraMotionTokens.WheelFlingDecay,
                                ) {
                                    val decayAngVelDeg = velocity * (180f / PI.toFloat())
                                    instantAngularVelDegPerSec = decayAngVelDeg
                                    val decayVelNorm = TactileAcousticContract.normalizeDragVelocity(
                                        velocityMagnitude = velocity,
                                        referenceMax = 14f,
                                    )
                                    checkDetentCrossing(value, decayVelNorm, decayAngVelDeg)
                                }
                            }
                            instantAngularVelDegPerSec = 0f
                            val snapped = CameraMotionTokens.snapWheelAngleToDetent(
                                angleRad = wheelAngleAnim.value,
                                detentStepRad = CameraMotionTokens.AMBER_WHEEL_DETENT_RAD,
                            )
                            wheelAngleAnim.animateTo(
                                targetValue = snapped,
                                animationSpec = CameraMotionTokens.WheelDetentSnapSpring,
                            ) {
                                checkDetentCrossing(value, 0.24f, 0f)
                            }
                            activeGlowAnim.animateTo(0.36f, tween(180))
                            onScrollActiveChanged(false)
                        }
                    },
                    onDragCancel = {
                        instantAngularVelDegPerSec = 0f
                        scope.launch {
                            val snapped = CameraMotionTokens.snapWheelAngleToDetent(
                                angleRad = wheelAngleAnim.value,
                                detentStepRad = CameraMotionTokens.AMBER_WHEEL_DETENT_RAD,
                            )
                            wheelAngleAnim.animateTo(snapped, CameraMotionTokens.WheelDetentSnapSpring)
                            activeGlowAnim.animateTo(0.36f, tween(180))
                            onScrollActiveChanged(false)
                        }
                    },
                )
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val glowFactor = ambientGlowFactorProvider().coerceIn(0f, 1f)
            val ambientGlow = activeGlowAnim.value * glowFactor

            // AGSL v3 3D 竖向 12 齿发光琥珀橙滚轮（Filament GGX 各向异性拉丝 + 左侧锯齿剪影 + API < 33 安全回退）
            val pad = 3.5.dp.toPx()
            val wheelW = (size.width - pad * 2f).coerceAtLeast(1f)
            val wheelH = (size.height - pad * 2f).coerceAtLeast(1f)
            if (shader != null && shaderBrush != null) {
                val renderPhaseError = ProMechanicalShutterAndDialContract.computeDetentPhaseError(
                    angleRad = wheelAngleAnim.value,
                    detentStepRad = CameraMotionTokens.AMBER_WHEEL_DETENT_RAD,
                )
                val dialVisualSpec = ProMechanicalShutterAndDialContract.computeDialDetentFeedbackSpec(
                    angularVelocityDegPerSec = instantAngularVelDegPerSec,
                    detentPhaseError = renderPhaseError,
                    renderTier = renderTier,
                    isSilentMode = !tactile.soundEnabled,
                )
                val effectiveAmbientGlow = (ambientGlow + dialVisualSpec.knurlShadowBreath * 0.12f * glowFactor)
                    .coerceIn(0f, 0.78f)
                val effectiveTiltY = (tiltY + dialVisualSpec.highlightMicroShiftNormalized * 0.18f)
                    .coerceIn(-1f, 1f)
                shader.setFloatUniform("uResolution", wheelW, wheelH)
                shader.setFloatUniform("uWheelAngleRad", wheelAngleAnim.value + seatSpinOffsetProvider())
                shader.setFloatUniform("uOrientation", 1f)
                shader.setFloatUniform("uRibCount", 12f)
                shader.setFloatUniform("uRecessDepth", recessDepthProvider().coerceIn(0f, 1.2f))
                shader.setFloatUniform("uAmbientGlow", effectiveAmbientGlow)
                shader.setFloatUniform("uColorRidge", 1.000f, 0.722f, 0.141f)  // #FFB824
                shader.setFloatUniform("uColorMid", 1.000f, 0.541f, 0.031f)    // #FF8A08
                shader.setFloatUniform("uColorValley", 0.761f, 0.259f, 0.000f) // #C24200
                shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), effectiveTiltY)

                translate(left = pad, top = pad) {
                    drawRect(
                        brush = shaderBrush,
                        size = Size(wheelW, wheelH),
                    )
                }
            } else {
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            ProPalette.AmberValley,
                            ProPalette.AmberRidgeBright,
                            ProPalette.AmberValley,
                        ),
                        startY = pad,
                        endY = pad + wheelH,
                    ),
                    topLeft = Offset(pad, pad),
                    size = Size(wheelW, wheelH),
                    cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                )
            }
        }
    }
}

/**
 * 顶部右侧烈焰橙红机械闪光拨杆（167ms 实测轨迹）：
 * - FlashToggleThrowSpring 驱动滑块行程，带 +133ms 3% 机械止动过冲
 * - 进度 >= 0.12f 立即亮起 #FF4916 烈焰橙红光弧与纯白闪电
 * - 过 0.5f 触发机械拨片音与触觉
 */
@Composable
internal fun ProMechanicalFlashSwitch(
    width: Dp,
    height: Dp,
    enabled: Boolean,
    interactive: Boolean = true,
    tactile: TactileEngine,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
) {
    val knobAnim = remember { Animatable(if (enabled) 1f else 0f) }
    var lastPos by remember { mutableFloatStateOf(if (enabled) 1f else 0f) }

    LaunchedEffect(enabled) {
        val target = if (enabled) 1f else 0f
        knobAnim.animateTo(
            targetValue = target,
            animationSpec = CameraMotionTokens.FlashToggleThrowSpring,
        ) {
            if (CameraMotionTokens.didCrossThreshold(lastPos, value, CameraMotionTokens.FLASH_DETENT_CROSS_THRESHOLD)) {
                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
            }
            lastPos = value
        }
    }

    val knobDiameter = width - 8.dp

    val flashSemantic = remember(enabled) {
        AppAccessibilityLabelSpec.cameraFlashSemantics(enabled = enabled, isProMode = true)
    }
    Box(
        modifier = modifier
            .size(width = width, height = height)
            .cncRecessedWell(
                cornerRadius = width * 0.5f,
                depth = 1.12f,
                warmBounce = if (enabled) 0.42f else 0f,
            )
            .semantics(mergeDescendants = true) {
                role = Role.Switch
                contentDescription = flashSemantic.contentDescription
                flashSemantic.stateDescription?.let { stateDescription = it }
                if (interactive) {
                    onClick(label = flashSemantic.clickActionLabel ?: if (enabled) "关闭闪光灯" else "开启闪光灯") {
                        onToggle(!enabled)
                        true
                    }
                }
            }
            .pointerInput(enabled, interactive) {
                if (!interactive) return@pointerInput
                detectTapGestures { onToggle(!enabled) }
            }
            .pointerInput(enabled, interactive) {
                if (!interactive) return@pointerInput
                var accum = 0f
                detectVerticalDragGestures(
                    onDragStart = { accum = 0f },
                    onVerticalDrag = { _, dy ->
                        accum += dy
                        if (accum > 24f && !enabled) {
                            onToggle(true)
                            accum = 0f
                        } else if (accum < -24f && enabled) {
                            onToggle(false)
                            accum = 0f
                        }
                    },
                )
            },
    ) {
        // 烈焰橙亚克力次表面散射内腔 + 石墨滑钮实时方向投影 + 纯白锐利闪电标
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
                .flameAcrylicFlashCavity(
                    flashOnProgressProvider = {
                        val knobPos = knobAnim.value
                        if (knobPos >= CameraMotionTokens.FLASH_FLAME_IGNITE_THRESHOLD) {
                            CameraMotionTokens.segmentProgress(
                                knobPos,
                                CameraMotionTokens.FLASH_FLAME_IGNITE_THRESHOLD,
                                0.55f,
                            ).coerceIn(0.65f, 1f)
                        } else {
                            0f
                        }
                    },
                    puckCenterYFractionProvider = {
                        val pos = knobAnim.value.coerceIn(-0.04f, 1.04f)
                        0.26f + (0.74f - 0.26f) * pos
                    },
                ),
        ) {
            val flashBoltPath = remember { Path() }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val knobPos = knobAnim.value
                val bx = size.width * 0.5f
                flashBoltPath.reset()
                if (knobPos >= CameraMotionTokens.FLASH_FLAME_IGNITE_THRESHOLD) {
                    val by = size.height * 0.25f
                    flashBoltPath.moveTo(bx + 2.2.dp.toPx(), by - 9.5.dp.toPx())
                    flashBoltPath.lineTo(bx - 5.2.dp.toPx(), by + 1.2.dp.toPx())
                    flashBoltPath.lineTo(bx, by + 1.2.dp.toPx())
                    flashBoltPath.lineTo(bx - 2.2.dp.toPx(), by + 9.5.dp.toPx())
                    flashBoltPath.lineTo(bx + 5.2.dp.toPx(), by - 1.2.dp.toPx())
                    flashBoltPath.lineTo(bx, by - 1.2.dp.toPx())
                    flashBoltPath.close()
                    drawPath(path = flashBoltPath, color = Color.White)
                } else {
                    val by = size.height * 0.74f
                    flashBoltPath.moveTo(bx + 1.6.dp.toPx(), by - 6.5.dp.toPx())
                    flashBoltPath.lineTo(bx - 3.8.dp.toPx(), by + 0.6.dp.toPx())
                    flashBoltPath.lineTo(bx, by + 0.6.dp.toPx())
                    flashBoltPath.lineTo(bx - 1.6.dp.toPx(), by + 6.5.dp.toPx())
                    flashBoltPath.lineTo(bx + 3.8.dp.toPx(), by - 0.6.dp.toPx())
                    flashBoltPath.lineTo(bx, by - 0.6.dp.toPx())
                    flashBoltPath.close()
                    drawPath(path = flashBoltPath, color = Color.White.copy(alpha = 0.24f))
                }
            }
        }

        // 精密车削石墨滑钮（允许 103% 机械止动过冲 + 0.5.dp 哑光石墨顶沿捕光）
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .size(knobDiameter)
                .graphicsLayer {
                    val padPx = 4.dp.toPx()
                    val innerH = height.toPx() - padPx * 2f
                    val knobPx = knobDiameter.toPx()
                    val topY = padPx + 2.dp.toPx()
                    val bottomY = padPx + innerH - knobPx - 2.dp.toPx()
                    val pos = knobAnim.value.coerceIn(-0.04f, 1.04f)
                    translationY = topY + (bottomY - topY) * pos
                }
                .machinedGraphiteCap(
                    tiltX = tiltX,
                    tiltY = tiltY,
                ),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = size.minDimension * 0.435f
                val c = Offset(size.width * 0.5f, size.height * 0.5f)
                drawCircle(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color(0xFFF2F0F6).copy(alpha = 0.46f),
                            0.24f to Color(0xFFD2CFD8).copy(alpha = 0.12f),
                            0.55f to Color.Transparent,
                            1.00f to Color.Transparent,
                        ),
                        startY = c.y - r,
                        endY = c.y + r,
                    ),
                    radius = r,
                    center = c,
                    style = Stroke(width = 0.5.dp.toPx()),
                )
            }
        }
    }
}

/**
 * 专业相机竖向变焦滑槽纯数学映射与钳位契约（支持 JVM 单测校验）：
 * - 采用人眼感知均匀的对数映射（0.5× → 1× → 2× → 4× 等距感），避免高倍端过快、低倍端过慢；
 * - 拖拽位移 deltaY（向上为负 = 放大，向下为正 = 缩小）直接按滑轨有效行程线性映射至进度 [0, 1]；
 * - 兼容单镜头/模拟器退化区间（maxZoom <= minZoom + 0.05f 时自动安全钳位绝不 NaN 或卡死）。
 */
internal object ProZoomSliderContract {
    val KEY_DETENT_RATIOS: List<Float> = listOf(0.5f, 1.0f, 2.0f, 3.0f, 5.0f)

    /** 左侧变焦滑块向外扩宽的水平/垂直触摸热区（不改变 60dp 视觉滑槽宽度，也不侵入居中 `+` 快门区） */
    const val TOUCH_HOTZONE_EXTRA_START_DP: Float = 16f
    const val TOUCH_HOTZONE_EXTRA_END_DP: Float = 14f
    const val TOUCH_HOTZONE_EXTRA_VERTICAL_DP: Float = 8f

    /** 变焦浮显胶囊松手后柔和驻留时长（900ms）与纯缩放/位移收隐时长（严禁透明渐隐） */
    const val ZOOM_CAPSULE_HOLD_AFTER_STOP_MS: Long = 900L
    const val ZOOM_CAPSULE_HIDE_DURATION_MS: Int = 220

    /** CameraX 底层硬件变焦派发节流阈值：防止 120Hz 拖动高频抢占多摄切换管线导致预览闪暗 */
    const val HARDWARE_ZOOM_THROTTLE_MS: Long = 24L
    const val HARDWARE_ZOOM_MIN_DELTA: Float = 0.06f
    const val HARDWARE_ZOOM_EPSILON: Float = 0.004f

    fun shouldDispatchHardwareZoom(
        lastDispatchedRatio: Float,
        targetRatio: Float,
        elapsedMs: Long,
        force: Boolean = false,
    ): Boolean {
        if (lastDispatchedRatio.isNaN()) return true
        val delta = abs(targetRatio - lastDispatchedRatio)
        if (delta < HARDWARE_ZOOM_EPSILON) return false
        if (force) return true
        if (elapsedMs >= HARDWARE_ZOOM_THROTTLE_MS) return true
        return delta >= HARDWARE_ZOOM_MIN_DELTA && elapsedMs >= HARDWARE_ZOOM_THROTTLE_MS / 2L
    }

    fun progressFromRatio(
        ratio: Float,
        minZoom: Float,
        maxZoom: Float,
    ): Float {
        val safeMin = minZoom.coerceAtLeast(0.1f)
        val safeMax = maxZoom.coerceAtLeast(safeMin)
        if (safeMax <= safeMin + 0.01f) return 0f
        val clamped = ratio.coerceIn(safeMin, safeMax)
        val logSpan = ln((safeMax / safeMin).toDouble())
        if (logSpan <= 1e-6) return 0f
        return (ln((clamped / safeMin).toDouble()) / logSpan).toFloat().coerceIn(0f, 1f)
    }

    fun ratioFromProgress(
        progress: Float,
        minZoom: Float,
        maxZoom: Float,
    ): Float {
        val safeMin = minZoom.coerceAtLeast(0.1f)
        val safeMax = maxZoom.coerceAtLeast(safeMin)
        val t = progress.coerceIn(0f, 1f)
        if (safeMax <= safeMin + 0.01f) return safeMin
        val raw = safeMin * (safeMax / safeMin).toDouble().pow(t.toDouble()).toFloat()
        return raw.coerceIn(safeMin, safeMax)
    }

    fun applyVerticalDrag(
        startProgress: Float,
        totalDeltaYPx: Float,
        travelPx: Float,
        minZoom: Float,
        maxZoom: Float,
    ): Float {
        val safeTravel = travelPx.coerceAtLeast(1f)
        // 向上拖拽（totalDeltaYPx < 0）增大变焦倍数，向下拖拽减小变焦倍数
        val nextProgress = (startProgress - totalDeltaYPx / safeTravel).coerceIn(0f, 1f)
        return ratioFromProgress(nextProgress, minZoom, maxZoom)
    }

    fun didCrossKeyDetent(prevRatio: Float, currentRatio: Float): Boolean {
        return KEY_DETENT_RATIOS.any { detent ->
            (prevRatio < detent && currentRatio >= detent) ||
                (prevRatio > detent && currentRatio <= detent)
        }
    }

    fun didCrossTactileTick(prevRatio: Float, currentRatio: Float): Boolean {
        val prevBucket = (prevRatio * 10f).roundToInt()
        val curBucket = (currentRatio * 10f).roundToInt()
        if (prevBucket != curBucket) return true
        return didCrossKeyDetent(prevRatio, currentRatio)
    }

    /** 连续光学变焦倍率映射至 35mm 等效焦距（统一委托 [OpticalFocalLengthContract]，主摄 1.0× = 24mm） */
    fun continuousFocalLengthMm(zoomRatio: Float): Int {
        return OpticalFocalLengthContract.zoomRatioToFocalLengthMm(zoomRatio)
    }

    /** 实时悬浮变焦胶囊展示文案（例如 `2.4× · 58mm`，统一委托 [OpticalFocalLengthContract]） */
    fun formatFloatingZoomCapsule(zoomRatio: Float, zoomLabel: String): String {
        return OpticalFocalLengthContract.formatZoomAndFocalCapsule(zoomRatio, zoomLabel)
    }
}

/**
 * 底部左侧竖向焦段滑槽（连续跟手变焦 + 扩宽触摸热区 + 短按切档）：
 * - 外层透明热区容器在左右与上下额外拓宽触控容差，同时保持内层 60dp CNC 视觉滑槽与居中 `+` 快门安全隔离；
 * - 单一 `awaitEachGesture` 手势通道：超过微阈值的纵向拖拽立即 `change.consume()`，防止被外层容器吞噬；
 * - 实时按对数曲线连续映射变焦倍数（0.5× ~ 5.0× 或设备真实 `zoomRange`），1:1 驱动滑帽与 CameraX `setZoomRatio`；
 * - 拖拽时联动左侧瞬态变焦刻度尺、中央实时焦距胶囊与 0.1× 细腻触觉咔哒（关键档位触发清脆机械点击）。
 */
@Composable
internal fun ProVerticalZoomSlider(
    width: Dp,
    height: Dp,
    zoomRatio: Float,
    zoomRange: ClosedFloatingPointRange<Float>,
    zoomLabel: String,
    interactive: Boolean = true,
    tactile: TactileEngine,
    onZoomChange: (Float) -> Unit,
    onStep: (Int) -> Unit,
    onDragActiveChanged: (Boolean) -> Unit = {},
    extraTouchStart: Dp = ProZoomSliderContract.TOUCH_HOTZONE_EXTRA_START_DP.dp,
    extraTouchEnd: Dp = ProZoomSliderContract.TOUCH_HOTZONE_EXTRA_END_DP.dp,
    extraTouchVertical: Dp = ProZoomSliderContract.TOUCH_HOTZONE_EXTRA_VERTICAL_DP.dp,
    modifier: Modifier = Modifier,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val targetSlot = ProZoomSliderContract.progressFromRatio(
        ratio = zoomRatio,
        minZoom = zoomRange.start,
        maxZoom = zoomRange.endInclusive,
    )

    val slideAnim = remember { Animatable(targetSlot) }
    var isDragging by remember { mutableStateOf(false) }
    val hapticEvaluator = remember { DialDetentHapticEvaluator() }

    val latestZoomRatio by rememberUpdatedState(zoomRatio)
    val latestZoomRange by rememberUpdatedState(zoomRange)
    val latestOnZoomChange by rememberUpdatedState(onZoomChange)
    val latestOnStep by rememberUpdatedState(onStep)
    val latestOnDragActiveChanged by rememberUpdatedState(onDragActiveChanged)

    LaunchedEffect(targetSlot, isDragging) {
        if (!isDragging) {
            slideAnim.animateTo(
                targetValue = targetSlot,
                animationSpec = CameraMotionTokens.ZoomTrackSlideSpring,
            )
        }
    }

    val knobDiameter = width - 8.dp
    val travelPx = with(density) {
        val innerH = (height - 8.dp).toPx()
        val knobPx = knobDiameter.toPx()
        (innerH - knobPx - 4.dp.toPx()).coerceAtLeast(36.dp.toPx())
    }

    // 外层扩大触摸热区容器（吸收拇指边缘落点，完全不改变内部 CNC 物理槽体视觉宽度）
    Box(
        modifier = modifier
            .size(
                width = width + extraTouchStart + extraTouchEnd,
                height = height + extraTouchVertical * 2,
            )
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = AccessibilitySemanticsContract.buildCameraControlDescription(
                    controlName = "焦距滑块",
                    stateLabel = "上下滑动或点击切换倍率",
                    valueLabel = zoomLabel,
                )
                stateDescription = zoomLabel
                if (interactive) {
                    onClick(label = "切换变焦倍率") {
                        latestOnStep(1)
                        true
                    }
                }
            }
            .pointerInput(interactive, travelPx) {
                if (!interactive) return@pointerInput
                val dragThresholdPx = (viewConfiguration.touchSlop * 0.42f).coerceAtLeast(6f)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var totalDx = 0f
                    var totalDy = 0f
                    var lockedDrag = false
                    val range = latestZoomRange
                    val startProgress = ProZoomSliderContract.progressFromRatio(
                        ratio = latestZoomRatio,
                        minZoom = range.start,
                        maxZoom = range.endInclusive,
                    )
                    var lastAppliedRatio = latestZoomRatio
                    hapticEvaluator.reset(
                        ProOpticalDialAndHapticsContract.computeZoomMagneticSnap(
                            rawZoom = latestZoomRatio,
                            minZoom = range.start,
                            maxZoom = range.endInclusive,
                        ),
                    )

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) {
                            if (lockedDrag) {
                                isDragging = false
                                latestOnDragActiveChanged(false)
                            } else if (abs(totalDx) <= viewConfiguration.touchSlop &&
                                abs(totalDy) <= viewConfiguration.touchSlop
                            ) {
                                latestOnStep(1)
                            }
                            break
                        }

                        val delta = change.position - change.previousPosition
                        totalDx += delta.x
                        totalDy += delta.y

                        if (!lockedDrag) {
                            if (abs(totalDy) > dragThresholdPx && abs(totalDy) >= abs(totalDx) * 0.75f) {
                                lockedDrag = true
                                isDragging = true
                                latestOnDragActiveChanged(true)
                                change.consume()
                            } else if (abs(totalDx) > viewConfiguration.touchSlop && abs(totalDx) > abs(totalDy) * 1.35f) {
                                break
                            }
                        }

                        if (lockedDrag) {
                            change.consume()
                            val activeRange = latestZoomRange
                            val rawRatio = ProZoomSliderContract.applyVerticalDrag(
                                startProgress = startProgress,
                                totalDeltaYPx = totalDy,
                                travelPx = travelPx,
                                minZoom = activeRange.start,
                                maxZoom = activeRange.endInclusive,
                            )
                            val zoomSnap = ProOpticalDialAndHapticsContract.computeZoomMagneticSnap(
                                rawZoom = rawRatio,
                                minZoom = activeRange.start,
                                maxZoom = activeRange.endInclusive,
                            )
                            val nextRatio = zoomSnap.snappedValue
                            val nextProgress = ProZoomSliderContract.progressFromRatio(
                                ratio = nextRatio,
                                minZoom = activeRange.start,
                                maxZoom = activeRange.endInclusive,
                            )
                            scope.launch { slideAnim.snapTo(nextProgress) }
                            val zoomVelNorm = TactileAcousticContract.normalizeDragVelocity(
                                velocityMagnitude = delta.y * 60f,
                                referenceMax = 1400f,
                            )
                            val decision = hapticEvaluator.evaluate(
                                snap = zoomSnap,
                                nowMs = android.os.SystemClock.elapsedRealtime(),
                                velocityNormalized = zoomVelNorm,
                                isMajorDetent = ProZoomSliderContract.didCrossKeyDetent(lastAppliedRatio, nextRatio),
                            )
                            when (decision.kind) {
                                DialDetentHapticKind.ZERO_CENTER_DOUBLE_CLICK -> tactile.playDialZeroCenterConfirm()
                                DialDetentHapticKind.MAJOR_DETENT,
                                DialDetentHapticKind.FINE_TICK,
                                -> tactile.playKnurledWheelTick(decision.velocityNormalized)
                                DialDetentHapticKind.NONE -> Unit
                            }
                            lastAppliedRatio = nextRatio
                            latestOnZoomChange(nextRatio)
                        }
                    }
                }
            }
            .padding(
                start = extraTouchStart,
                end = extraTouchEnd,
                top = extraTouchVertical,
                bottom = extraTouchVertical,
            ),
    ) {
        // 内层 60dp 视觉 CNC 铣削跑道槽
        Box(
            modifier = Modifier
                .size(width = width, height = height)
                .cncRecessedWell(cornerRadius = width * 0.5f, depth = 1.0f),
        ) {
            // 跑道槽内腔精细刻度点（底部/中部/顶部清晰视觉导轨，提示可上下连续滑动）
            Canvas(modifier = Modifier.fillMaxSize()) {
                val dotX = size.width * 0.5f
                val fractions = floatArrayOf(0.20f, 0.38f, 0.56f, 0.74f)
                for (f in fractions) {
                    drawCircle(
                        color = ProPalette.ZoomDotLight.copy(alpha = if (isDragging) 0.86f else 0.55f),
                        radius = if (f == 0.20f) 2.0.dp.toPx() else 1.25.dp.toPx(),
                        center = Offset(dotX, size.height * f),
                    )
                }
            }

            // 精密车削石墨滑帽（独立 graphicsLayer 渲染期读取 slideAnim.value & slideAnim.velocity 叠加挤压形变）
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .size(knobDiameter)
                    .graphicsLayer {
                        val padPx = 4.dp.toPx()
                        val innerH = height.toPx() - padPx * 2f
                        val knobPx = knobDiameter.toPx()
                        val topY = padPx + 2.dp.toPx()
                        val bottomY = padPx + innerH - knobPx - 2.dp.toPx()
                        val slot = slideAnim.value.coerceIn(-0.04f, 1.04f)
                        translationY = bottomY - (bottomY - topY) * slot

                        // 速度驱动的轻微挤压形变（scaleX = 1 - 0.04*v, scaleY = 1 + 0.04*v）
                        val normVel = (slideAnim.velocity / 5.5f).coerceIn(-1.5f, 1.5f)
                        val (sx, sy) = CameraMotionTokens.computeZoomSquashScale(normVel)
                        scaleX = sx
                        scaleY = sy
                    }
                    .machinedGraphiteCap(
                        highlighted = isDragging,
                        tiltX = tiltX,
                        tiltY = tiltY,
                    ),
            ) {
                Text(
                    text = zoomLabel,
                    color = if (isDragging) ProPalette.AmberGoldHud else ContrastTypographyContract.GalleryTextPrimary,
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = if (zoomLabel.length >= 4) 15.sp else 17.sp,
                    letterSpacing = if (zoomLabel.length >= 4) (-0.3).sp else 0.4.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * 底部居中陶瓷白微拱 `+` 快门键帽内容（既可在专业机身单独使用，也可作为 180° Coin-Flip 背面无缝翻出）：
 * - 外圈采用 `cncRecessedWell(isCircle = true)` 铣削深坑，内部采用 `ceramicShutterDome` 瓷釉穹顶着色器
 * - 接入 [ProMechanicalShutterAndDialContract] 两段式按压深度（`0.0..2.8dp`）、微缩比（`0.93f..1.0f`）、
 *   捕获忙碌态防二次误触锁止，并以 `drawWithCache` 零每帧分配渲染外圈凹槽接触 AO 与顶光釉面高光位移
 */
@Composable
internal fun ProCeramicWhiteShutterCap(
    pressProgressProvider: () -> Float,
    modifier: Modifier = Modifier,
    amberGlowProvider: () -> Float = { 0.68f },
    isCapturingProvider: () -> Boolean = { false },
    renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
) {
    val isThermalGuard = renderTier == CraftRenderTier.THERMAL_GUARD
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .cncRecessedWell(isCircle = true, depth = 1.20f),
    ) {
        // 外圈 CNC 深槽接触 AO 暗影（drawWithCache 预缓存渐变，按压越深凹槽暗影越紧凑真实，零每帧分配）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val wellRadius = size.minDimension * 0.478f
                    val center = Offset(size.width * 0.5f, size.height * 0.5f)
                    val baseAoBrush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.72f to Color.Transparent,
                            0.90f to Color(0xFF030205).copy(alpha = 0.56f),
                            1.00f to Color(0xFF010002).copy(alpha = 0.86f),
                        ),
                        center = center,
                        radius = wellRadius,
                    )
                    val deepPressAoBrush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.64f to Color.Transparent,
                            0.84f to Color(0xFF020104).copy(alpha = 0.34f),
                            0.95f to Color(0xFF010002).copy(alpha = 0.54f),
                            1.00f to Color(0xFF010002).copy(alpha = 0.72f),
                        ),
                        center = center,
                        radius = wellRadius,
                    )
                    onDrawBehind {
                        val spec = ProMechanicalShutterAndDialContract.computeCeramicShutterPressSpecFromProgress(
                            pressProgress = pressProgressProvider(),
                            isCapturing = isCapturingProvider(),
                            isThermalGuard = isThermalGuard,
                        )
                        drawCircle(
                            brush = baseAoBrush,
                            radius = wellRadius,
                            center = center,
                        )
                        if (spec.recessContactAoDepth > 0.005f) {
                            drawCircle(
                                brush = deepPressAoBrush,
                                radius = wellRadius,
                                center = center,
                                alpha = spec.recessContactAoDepth.coerceIn(0f, 1f),
                            )
                        }
                    }
                },
        )

        // 陶瓷白微拱瓷釉穹顶（渲染期读取两段式按压规格：0.0..2.8dp 物理下陷 + 0.93f..1.0f 微缩 + 捕获忙碌锁止）
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize(0.91f)
                .graphicsLayer {
                    val spec = ProMechanicalShutterAndDialContract.computeCeramicShutterPressSpecFromProgress(
                        pressProgress = pressProgressProvider(),
                        isCapturing = isCapturingProvider(),
                        isThermalGuard = isThermalGuard,
                    )
                    scaleX = spec.buttonScale
                    scaleY = spec.buttonScale
                    translationY = spec.sinkDepthDp.dp.toPx()
                }
                .ceramicShutterDome(
                    pressedProvider = pressProgressProvider,
                    amberGlowProvider = amberGlowProvider,
                ),
        ) {
            // 0.5.dp 顶部瓷釉清漆捕光环 + 居中内嵌微雕感 `+` 十字准星（drawWithCache 零每帧分配 + 顶光高光物理位移）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val center = Offset(size.width * 0.5f, size.height * 0.5f)
                        val glazeRadius = size.minDimension * 0.456f
                        val glazeStroke = Stroke(width = 0.5.dp.toPx())
                        val topGlazeBrush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to Color.White.copy(alpha = 0.72f),
                                0.22f to Color(0xFFF3F4F6).copy(alpha = 0.22f),
                                0.52f to Color.Transparent,
                                1.00f to Color.Transparent,
                            ),
                            startY = center.y - glazeRadius,
                            endY = center.y + glazeRadius,
                        )
                        val arm = size.minDimension * 0.14f
                        val sw = 2.6.dp.toPx()
                        val bottomHighlightDy = 0.75.dp.toPx()
                        val topShadowDy = -0.35.dp.toPx()
                        val hBottomStart = Offset(center.x - arm, center.y + bottomHighlightDy)
                        val hBottomEnd = Offset(center.x + arm, center.y + bottomHighlightDy)
                        val vBottomStart = Offset(center.x, center.y - arm + bottomHighlightDy)
                        val vBottomEnd = Offset(center.x, center.y + arm + bottomHighlightDy)
                        val hTopStart = Offset(center.x - arm, center.y + topShadowDy)
                        val hTopEnd = Offset(center.x + arm, center.y + topShadowDy)
                        val hMainStart = Offset(center.x - arm, center.y)
                        val hMainEnd = Offset(center.x + arm, center.y)
                        val vMainStart = Offset(center.x, center.y - arm)
                        val vMainEnd = Offset(center.x, center.y + arm)
                        val glazeWhiteBottomA = Color.White.copy(alpha = 0.58f)
                        val glazeWhiteBottomB = Color.White.copy(alpha = 0.50f)
                        val carveTopShadow = Color(0xFF1A181D).copy(alpha = 0.28f)

                        onDrawBehind {
                            val spec = ProMechanicalShutterAndDialContract.computeCeramicShutterPressSpecFromProgress(
                                pressProgress = pressProgressProvider(),
                                isCapturing = isCapturingProvider(),
                                isThermalGuard = isThermalGuard,
                            )
                            val highlightAlpha = (1f - 0.34f * spec.recessContactAoDepth).coerceIn(0.45f, 1f)
                            val highlightShiftPx = spec.topHighlightShiftDp.dp.toPx()

                            // 0.5.dp 顶部清漆捕光弧（按压时随顶光偏移量微妙下移并柔和衰减）
                            translate(top = highlightShiftPx) {
                                drawCircle(
                                    brush = topGlazeBrush,
                                    radius = glazeRadius,
                                    center = center,
                                    alpha = highlightAlpha,
                                    style = glazeStroke,
                                )
                            }

                            // 雕刻槽底沿极淡瓷白反光（营造真实微雕内嵌深度）
                            drawLine(
                                color = glazeWhiteBottomA,
                                start = hBottomStart,
                                end = hBottomEnd,
                                strokeWidth = sw,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = glazeWhiteBottomB,
                                start = vBottomStart,
                                end = vBottomEnd,
                                strokeWidth = sw,
                                cap = StrokeCap.Round,
                            )
                            // 雕刻槽顶沿极淡内阴影
                            drawLine(
                                color = carveTopShadow,
                                start = hTopStart,
                                end = hTopEnd,
                                strokeWidth = sw,
                                cap = StrokeCap.Round,
                            )
                            // 居中主蚀刻深石墨十字准星 `+`（总臂长占键帽直径 28%，线宽 2.6dp，StrokeCap.Round）
                            drawLine(
                                color = ProPalette.CeramicCrosshair,
                                start = hMainStart,
                                end = hMainEnd,
                                strokeWidth = sw,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = ProPalette.CeramicCrosshair,
                                start = vMainStart,
                                end = vMainEnd,
                                strokeWidth = sw,
                                cap = StrokeCap.Round,
                            )
                        }
                    },
            )
        }
    }
}

/**
 * 取景器底部 R12 单行等宽 JetBrainsMono（tnum）参数 HUD（严格四段对齐）：
 * 1. 14 颗微点测光尺（常亮 #ECE9ED，当前 EV 偏移位点亮 #FCAF03 并微放大）
 * 2. 琥珀金 6dp 圆角矩形快门框 `◆ 1/60`（严禁 CircleShape 全圆角药丸）
 * 3. 双阶错位小方块琥珀 ISO 图标 + 等宽 ISO 数值
 * 4. 白色实心水滴色温图标 + 等宽 Kelvin 数值
 */
@Composable
internal fun ProViewfinderBottomHud(
    exposureIndex: Int,
    shutterSpeed: String,
    iso: String,
    kelvin: String,
    exposureActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val pulseAnim = remember { Animatable(1f) }
    LaunchedEffect(exposureActive, exposureIndex) {
        if (exposureActive) {
            pulseAnim.animateTo(1.06f, tween(50, easing = CameraMotionTokens.HudSnapInEasing))
            pulseAnim.animateTo(1.0f, tween(110, easing = CameraMotionTokens.HudFadeOutEasing))
        } else {
            pulseAnim.animateTo(1.0f, tween(100))
        }
    }

    val monoStyle = TextStyle(
        fontFamily = LifeFonts.TechMono,
        fontFeatureSettings = "tnum",
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
    )
    val isoNumericText = remember(iso) { iso.removePrefix("ISO").trim().ifEmpty { iso } }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier,
    ) {
        // 段 1：14 颗微点测光尺（常亮 #ECE9ED，当前 EV 偏移位点亮 #FCAF03 并微放大）
        Canvas(modifier = Modifier.size(width = 74.dp, height = 10.dp)) {
            val total = 14
            val activePos = (7 + exposureIndex).coerceIn(0, total - 1)
            val gap = size.width / (total - 1)
            val cy = size.height * 0.5f
            for (i in 0 until total) {
                val isLit = i == activePos
                drawCircle(
                    color = if (isLit) ProPalette.AmberGoldHud else ProPalette.TopIconLight.copy(alpha = 0.72f),
                    radius = if (isLit) 2.2.dp.toPx() else 1.25.dp.toPx(),
                    center = Offset(i * gap, cy),
                )
            }
        }

        // 段 2：琥珀金 6dp 圆角矩形快门框 `◆ 1/60`（严禁使用全圆角药丸）
        val shutterBoxShape = RoundedCornerShape(6.dp)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .graphicsLayer {
                    val s = pulseAnim.value
                    scaleX = s
                    scaleY = s
                }
                .clip(shutterBoxShape)
                .background(ProPalette.AmberGoldHud.copy(alpha = if (exposureActive) 0.24f else 0.14f))
                .border(
                    width = if (exposureActive) 1.3.dp else 1.dp,
                    color = ProPalette.AmberGoldHud,
                    shape = shutterBoxShape,
                )
                .padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            Canvas(modifier = Modifier.size(6.5.dp)) {
                val path = Path().apply {
                    moveTo(size.width * 0.5f, 0f)
                    lineTo(size.width, size.height * 0.5f)
                    lineTo(size.width * 0.5f, size.height)
                    lineTo(0f, size.height * 0.5f)
                    close()
                }
                drawPath(path = path, color = ProPalette.AmberGoldHud)
            }
            Text(
                text = shutterSpeed,
                color = ProPalette.AmberGoldHud,
                style = monoStyle,
            )
        }

        // 段 3：双阶错位小方块琥珀 ISO 图标 + 等宽 ISO 数值
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Canvas(modifier = Modifier.size(9.dp)) {
                val sq = size.minDimension * 0.54f
                val cr = CornerRadius(1.2.dp.toPx(), 1.2.dp.toPx())
                drawRoundRect(
                    color = ProPalette.AmberGoldHud.copy(alpha = 0.65f),
                    topLeft = Offset(0f, size.height - sq),
                    size = Size(sq, sq),
                    cornerRadius = cr,
                )
                drawRoundRect(
                    color = ProPalette.AmberGoldHud,
                    topLeft = Offset(size.width - sq, 0f),
                    size = Size(sq, sq),
                    cornerRadius = cr,
                )
            }
            Text(
                text = isoNumericText,
                color = if (exposureActive) ProPalette.AmberGoldHud else ProPalette.TopIconLight,
                style = monoStyle,
            )
        }

        // 段 4：白色实心水滴色温图标 + 等宽 Kelvin 数值（如 4536K）
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.5.dp),
        ) {
            Canvas(modifier = Modifier.size(width = 7.dp, height = 9.dp)) {
                val w = size.width
                val h = size.height
                val dropPath = Path().apply {
                    moveTo(w * 0.5f, 0f)
                    cubicTo(w * 0.88f, h * 0.36f, w, h * 0.58f, w * 0.5f, h)
                    cubicTo(0f, h * 0.58f, w * 0.12f, h * 0.36f, w * 0.5f, 0f)
                    close()
                }
                drawPath(path = dropPath, color = ProPalette.TopIconLight)
            }
            Text(
                text = kelvin,
                color = ProPalette.TopIconLight,
                style = monoStyle,
            )
        }
    }
}

/**
 * 顶部 R05 瞬态 STYLE 刻度尺（滚轮滚动时 0–67ms 弹显，停手 200ms 后 180ms 退隐）。
 */
@Composable
internal fun ProStyleRulerHud(
    style: FilmStyle,
    styleIndex: Int,
    progressProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .graphicsLayer {
                val p = progressProvider().coerceIn(0f, 1f)
                val s = 0.86f + 0.14f * p
                scaleX = s
                scaleY = s
                translationY = (1f - p) * -36f
                alpha = p
            }
            .clip(RoundedCornerShape(10.dp))
            .background(ProPalette.CncWellDeep.copy(alpha = 0.88f))
            .border(0.8.dp, ProPalette.LutRidgeBright.copy(alpha = 0.72f), RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(
            text = "STYLE · ${style.code} · ${style.label}",
            color = ContrastTypographyContract.GalleryTextPrimary,
            style = TextStyle(
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                letterSpacing = 1.sp,
                fontFeatureSettings = "tnum",
            ),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Canvas(modifier = Modifier.size(width = 124.dp, height = 8.dp)) {
            val totalStyles = FilmStyle.entries.size.coerceAtLeast(1)
            val subSteps = 3
            val count = (totalStyles * subSteps + 1).coerceAtLeast(2)
            val gap = size.width / (count - 1)
            val clampedStyleIdx = styleIndex.coerceIn(0, totalStyles - 1)
            val activeIndex = (clampedStyleIdx * subSteps + subSteps / 2).coerceIn(0, count - 1)
            for (i in 0 until count) {
                val x = i * gap
                val isMajor = i == activeIndex
                val h = if (isMajor) size.height else size.height * 0.45f
                drawLine(
                    color = if (isMajor) ProPalette.LutRidgeBright else Color.White.copy(alpha = 0.42f),
                    start = Offset(x, size.height - h),
                    end = Offset(x, size.height),
                    strokeWidth = if (isMajor) 2.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

/**
 * 右侧竖向瞬态 EV 刻度尺（琥珀曝光滚轮活跃时弹显，停手 200ms 后 180ms 退隐）。
 */
@Composable
internal fun ProVerticalEvRulerHud(
    exposureIndex: Int,
    exposureEv: Float,
    progressProvider: () -> Float,
    modifier: Modifier = Modifier,
    exposureRange: IntRange = -6..6,
) {
    val compactEvText = ExposureCompensationContract.formatCompactEv(exposureEv)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .graphicsLayer {
                val p = progressProvider().coerceIn(0f, 1f)
                val s = 0.88f + 0.12f * p
                scaleX = s
                scaleY = s
                translationX = (1f - p) * 28f
                alpha = p
            }
            .clip(RoundedCornerShape(10.dp))
            .background(ProPalette.CncWellDeep.copy(alpha = 0.88f))
            .border(0.8.dp, ProPalette.AmberGoldHud.copy(alpha = 0.72f), RoundedCornerShape(10.dp))
            .padding(horizontal = 7.dp, vertical = 8.dp),
    ) {
        Text(
            text = "EV",
            color = ProPalette.AmberGoldHud,
            fontFamily = LifeFonts.TechMono,
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Canvas(modifier = Modifier.size(width = 18.dp, height = 84.dp)) {
            val total = 13
            val span = (exposureRange.last - exposureRange.first).coerceAtLeast(1)
            val normPos = ((exposureIndex - exposureRange.first).toFloat() / span.toFloat()).coerceIn(0f, 1f)
            val active = ((1f - normPos) * (total - 1)).roundToInt().coerceIn(0, total - 1)
            val stepY = size.height / (total - 1)
            val halfSpan = ((total - 1) * 0.5f).coerceAtLeast(1f)
            for (i in 0 until total) {
                val y = i * stepY
                val tickKind = when {
                    i == 0 || i == 6 || i == total - 1 -> DialTickKind.MAJOR
                    i % 3 == 0 -> DialTickKind.HALF
                    else -> DialTickKind.FINE
                }
                val isActive = i == active
                val normDist = (i - active).toFloat() / halfSpan
                val emphasis = ProOpticalDialAndHapticsContract.computeTickEmphasis(
                    normalizedDistanceFromCenter = normDist,
                    tickKind = tickKind,
                    isActiveTick = isActive,
                )
                val w = size.width * emphasis.heightFraction
                drawLine(
                    color = if (isActive) ProPalette.AmberGoldHud else Color.White.copy(alpha = emphasis.alpha),
                    start = Offset(size.width - w, y),
                    end = Offset(size.width, y),
                    strokeWidth = (1.1.dp.toPx() * emphasis.strokeScale),
                    cap = StrokeCap.Round,
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = compactEvText,
            color = ProPalette.AmberGoldHud,
            fontFamily = LifeFonts.TechMono,
            fontWeight = FontWeight.SemiBold,
            fontSize = 9.sp,
            style = TextStyle(fontFeatureSettings = "tnum"),
        )
    }
}

/**
 * 转动琥珀 EV 滚轮时在取景器顶部浮现的极简物理弹簧 EV 读数微胶囊（视觉与第 16 轮焦段胶囊统一）：
 * - 纯黑曜石底 + 暖琥珀描边（归零 `0.0 EV` 时呈现清脆冷白零点微标）+ `tnum` 等宽数字；
 * - 停止操作后柔和驻留 900ms，全程采用纯缩放与位移物理弹簧收起（严禁 `fadeIn`/`fadeOut`/`Crossfade`）。
 */
@Composable
internal fun ProFloatingEvCapsuleHud(
    exposureEv: Float,
    progressProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val evText = ProOpticalDialAndHapticsContract.formatEvReadout(exposureEv)
    val isZeroDetent = evText == "0.0 EV"
    val accentColor = if (isZeroDetent) Color(0xFFEAF0FA) else ProPalette.AmberGoldHud

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        modifier = modifier
            .graphicsLayer {
                val p = progressProvider().coerceIn(0f, 1.08f)
                val clamped = p.coerceIn(0f, 1f)
                // 纯缩放/位移物理过渡：尾段自然收束至 0 比例彻底隐匿，严禁透明度渐隐
                val tailCollapse = (clamped / 0.16f).coerceIn(0f, 1f)
                val s = (0.74f + 0.26f * p) * tailCollapse
                scaleX = s
                scaleY = s
                translationY = (1f - clamped) * -14.dp.toPx()
            }
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xFF06070A).copy(alpha = 0.94f))
            .border(0.95.dp, accentColor.copy(alpha = if (isZeroDetent) 0.68f else 0.84f), RoundedCornerShape(999.dp))
            .padding(horizontal = 13.dp, vertical = 6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(accentColor),
        )
        Text(
            text = evText,
            color = ContrastTypographyContract.GalleryTextPrimary,
            style = MuseumTypographyTokens.cameraCapsuleNumberStyle.copy(
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Pro 取景器极克制 `0.5.dp` 蚀刻光学构图参考线（对标 Leica Q3 / Halide Mark II 取景玻璃蚀刻线）：
 * - 热路径严格使用 `drawWithCache` 零每帧堆分配；
 * - 极低透明度冷白细线 + 微弱暗边防止亮背景隐身；
 * - 仅在 Pro 模式可见，Pico Cam 1:1 便携取景器 100% 零侵入。
 */
@Composable
internal fun ProOpticalGridOverlay(
    mode: ViewfinderGridMode,
    visibilityProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    if (mode == ViewfinderGridMode.OFF) return
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val hairlinePx = ExposureCompensationContract.GRID_HAIRLINE_STROKE_DP.dp.toPx()
                val shadowPx = hairlinePx + 1.0.dp.toPx()
                val w = size.width
                val h = size.height
                val w3 = w / 3f
                val h3 = h / 3f
                val cx = w * 0.5f
                val cy = h * 0.5f
                val crossArm = minOf(w, h) * 0.085f
                val crossGap = 4.5.dp.toPx()
                val dotRadius = 1.05.dp.toPx()

                val v1Start = Offset(w3, 0f)
                val v1End = Offset(w3, h)
                val v2Start = Offset(w3 * 2f, 0f)
                val v2End = Offset(w3 * 2f, h)
                val h1Start = Offset(0f, h3)
                val h1End = Offset(w, h3)
                val h2Start = Offset(0f, h3 * 2f)
                val h2End = Offset(w, h3 * 2f)

                val leftStart = Offset(cx - crossArm, cy)
                val leftEnd = Offset(cx - crossGap, cy)
                val rightStart = Offset(cx + crossGap, cy)
                val rightEnd = Offset(cx + crossArm, cy)
                val topStart = Offset(cx, cy - crossArm)
                val topEnd = Offset(cx, cy - crossGap)
                val bottomStart = Offset(cx, cy + crossGap)
                val bottomEnd = Offset(cx, cy + crossArm)
                val centerPt = Offset(cx, cy)

                onDrawBehind {
                    val vis = visibilityProvider().coerceIn(0f, 1f)
                    if (vis <= 0.005f) return@onDrawBehind

                    val darkEdge = Color(0xFF040508).copy(alpha = 0.22f * vis)
                    val etchedLine = Color(0xFFEAF0FA).copy(alpha = 0.34f * vis)

                    when (mode) {
                        ViewfinderGridMode.OFF -> Unit
                        ViewfinderGridMode.RULE_OF_THIRDS -> {
                            drawLine(darkEdge, v1Start, v1End, shadowPx)
                            drawLine(darkEdge, v2Start, v2End, shadowPx)
                            drawLine(darkEdge, h1Start, h1End, shadowPx)
                            drawLine(darkEdge, h2Start, h2End, shadowPx)

                            drawLine(etchedLine, v1Start, v1End, hairlinePx)
                            drawLine(etchedLine, v2Start, v2End, hairlinePx)
                            drawLine(etchedLine, h1Start, h1End, hairlinePx)
                            drawLine(etchedLine, h2Start, h2End, hairlinePx)
                        }
                        ViewfinderGridMode.CENTER_CROSSHAIR -> {
                            drawLine(darkEdge, leftStart, leftEnd, shadowPx, cap = StrokeCap.Round)
                            drawLine(darkEdge, rightStart, rightEnd, shadowPx, cap = StrokeCap.Round)
                            drawLine(darkEdge, topStart, topEnd, shadowPx, cap = StrokeCap.Round)
                            drawLine(darkEdge, bottomStart, bottomEnd, shadowPx, cap = StrokeCap.Round)

                            drawLine(etchedLine, leftStart, leftEnd, hairlinePx, cap = StrokeCap.Round)
                            drawLine(etchedLine, rightStart, rightEnd, hairlinePx, cap = StrokeCap.Round)
                            drawLine(etchedLine, topStart, topEnd, hairlinePx, cap = StrokeCap.Round)
                            drawLine(etchedLine, bottomStart, bottomEnd, hairlinePx, cap = StrokeCap.Round)
                            drawCircle(color = etchedLine, radius = dotRadius, center = centerPt)
                        }
                    }
                }
            },
    )
}

/**
 * Pro 取景器隐形重力水平仪覆层（对标 Halide Mark II / Leica LUX / Apple Camera）：
 * - 热路径严格使用 `drawWithCache` 零每帧堆分配，线宽 `0.75.dp`；
 * - 严格零文字、零数值标签、零禁用淡入淡出原语；
 * - 超过 `±14°` 或平放时完全隐身，进入 `±14°` 平滑浮现为极克制暖银左右基准翼 + 中央旋转微线；
 * - 进入 `±1.2°` 水平对齐区时合二为一转为暖金微光一线，仅在 Pro 形态生效，Pico 取景框 100% 零侵入。
 */
@Composable
internal fun ProHorizonLevelOverlay(
    stateProvider: () -> HorizonLevelState,
    visibilityProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val strokePx = ProHorizonLevelContract.STROKE_WIDTH_DP.dp.toPx()
                val shadowPx = strokePx + 1.0.dp.toPx()
                val glowPx = strokePx + 2.6.dp.toPx()
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val halfSpan = (minOf(size.width, size.height) * 0.22f)
                    .coerceIn(48.dp.toPx(), 92.dp.toPx())
                val centerHalf = halfSpan * 0.54f
                val wingGap = 4.dp.toPx()

                val centerPt = Offset(cx, cy)
                val mergedStart = Offset(cx - halfSpan, cy)
                val mergedEnd = Offset(cx + halfSpan, cy)
                val leftWingStart = Offset(cx - halfSpan, cy)
                val leftWingEnd = Offset(cx - centerHalf - wingGap, cy)
                val rightWingStart = Offset(cx + centerHalf + wingGap, cy)
                val rightWingEnd = Offset(cx + halfSpan, cy)
                val centerBarStart = Offset(cx - centerHalf, cy)
                val centerBarEnd = Offset(cx + centerHalf, cy)

                onDrawBehind {
                    val state = stateProvider()
                    if (!state.isVisible || state.isFlat) return@onDrawBehind
                    val vis = (visibilityProvider().coerceIn(0f, 1f) * state.alpha).coerceIn(0f, 1f)
                    if (vis <= 0.005f) return@onDrawBehind

                    val darkEdge = Color(0xFF040508).copy(alpha = 0.24f * vis)
                    if (state.isAligned) {
                        val goldGlow = ProPalette.AmberGoldHud.copy(alpha = 0.26f * vis)
                        val goldLine = Color(0xFFFAD267).copy(alpha = 0.94f * vis)
                        drawLine(darkEdge, mergedStart, mergedEnd, shadowPx, cap = StrokeCap.Round)
                        drawLine(goldGlow, mergedStart, mergedEnd, glowPx, cap = StrokeCap.Round)
                        drawLine(goldLine, mergedStart, mergedEnd, strokePx, cap = StrokeCap.Round)
                    } else {
                        val warmSilverWing = Color(0xFFE7E2D8).copy(alpha = 0.54f * vis)
                        val warmSilverBar = Color(0xFFF4EFE6).copy(alpha = 0.80f * vis)

                        drawLine(darkEdge, leftWingStart, leftWingEnd, shadowPx, cap = StrokeCap.Round)
                        drawLine(darkEdge, rightWingStart, rightWingEnd, shadowPx, cap = StrokeCap.Round)
                        drawLine(warmSilverWing, leftWingStart, leftWingEnd, strokePx, cap = StrokeCap.Round)
                        drawLine(warmSilverWing, rightWingStart, rightWingEnd, strokePx, cap = StrokeCap.Round)

                        rotate(degrees = state.rollOffsetDeg, pivot = centerPt) {
                            drawLine(darkEdge, centerBarStart, centerBarEnd, shadowPx, cap = StrokeCap.Round)
                            drawLine(warmSilverBar, centerBarStart, centerBarEnd, strokePx, cap = StrokeCap.Round)
                        }
                    }
                }
            },
    )
}

/**
 * 极克制构图辅助线单键循环切换微标（关 → 三分法 → 十字准星，零 Settings 设置面板）：
 * - 视觉与 Pro 取景器左上角 `24mm` 光学焦段微标完全统一，仅 Pro 形态可见，绝不破坏既有物理按键布局。
 */
@Composable
internal fun ProGridModeToggleButton(
    mode: ViewfinderGridMode,
    interactive: Boolean,
    tactile: TactileEngine,
    onCycleMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isActive = mode != ViewfinderGridMode.OFF
    val borderColor = if (isActive) {
        ProPalette.AmberGoldHud.copy(alpha = 0.68f)
    } else {
        Color.White.copy(alpha = 0.16f)
    }
    val glyphColor = if (isActive) {
        ProPalette.AmberGoldHud
    } else {
        ProPalette.TopIconLight.copy(alpha = 0.56f)
    }
    val latestOnCycle by rememberUpdatedState(onCycleMode)
    val gridModeLabel = when (mode) {
        ViewfinderGridMode.OFF -> "已关闭"
        ViewfinderGridMode.RULE_OF_THIRDS -> "三分构图线"
        ViewfinderGridMode.CENTER_CROSSHAIR -> "中心十字准星"
    }

    // 外层 48dp 隐形热区包裹 24dp×20dp 精密光学图标，零视觉膨胀
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = AccessibilitySemanticsContract.buildCameraControlDescription(
                    controlName = "构图辅助线",
                    stateLabel = gridModeLabel,
                )
                stateDescription = gridModeLabel
                if (interactive) {
                    onClick(label = "切换构图辅助线") {
                        tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.45f)
                        latestOnCycle()
                        true
                    }
                }
            }
            .pointerInput(interactive) {
                if (!interactive) return@pointerInput
                detectTapGestures {
                    tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.45f)
                    latestOnCycle()
                }
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = 24.dp, height = 20.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF06070A).copy(alpha = 0.72f))
                .border(0.6.dp, borderColor, RoundedCornerShape(6.dp)),
        ) {
        Canvas(modifier = Modifier.size(11.dp)) {
            val sw = 0.85.dp.toPx()
            val w = size.width
            val h = size.height
            when (mode) {
                ViewfinderGridMode.OFF, ViewfinderGridMode.RULE_OF_THIRDS -> {
                    val x1 = w / 3f
                    val x2 = w * 2f / 3f
                    val y1 = h / 3f
                    val y2 = h * 2f / 3f
                    drawLine(glyphColor, Offset(x1, 0f), Offset(x1, h), sw, cap = StrokeCap.Round)
                    drawLine(glyphColor, Offset(x2, 0f), Offset(x2, h), sw, cap = StrokeCap.Round)
                    drawLine(glyphColor, Offset(0f, y1), Offset(w, y1), sw, cap = StrokeCap.Round)
                    drawLine(glyphColor, Offset(0f, y2), Offset(w, y2), sw, cap = StrokeCap.Round)
                }
                ViewfinderGridMode.CENTER_CROSSHAIR -> {
                    val cx = w * 0.5f
                    val cy = h * 0.5f
                    val gap = 1.8.dp.toPx()
                    drawLine(glyphColor, Offset(0f, cy), Offset(cx - gap, cy), sw, cap = StrokeCap.Round)
                    drawLine(glyphColor, Offset(cx + gap, cy), Offset(w, cy), sw, cap = StrokeCap.Round)
                    drawLine(glyphColor, Offset(cx, 0f), Offset(cx, cy - gap), sw, cap = StrokeCap.Round)
                    drawLine(glyphColor, Offset(cx, cy + gap), Offset(cx, h), sw, cap = StrokeCap.Round)
                }
            }
        }
        }
    }
}

/**
 * 左侧竖向瞬态变焦刻度尺（焦段滑槽滑动时弹显，停手 200ms 后 180ms 退隐）。
 */
@Composable
internal fun ProVerticalZoomRulerHud(
    zoomRatio: Float,
    zoomRange: ClosedFloatingPointRange<Float>,
    zoomLabel: String,
    progressProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val activeFrac = ProZoomSliderContract.progressFromRatio(
        ratio = zoomRatio,
        minZoom = zoomRange.start,
        maxZoom = zoomRange.endInclusive,
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .graphicsLayer {
                val p = progressProvider().coerceIn(0f, 1f)
                val s = 0.88f + 0.12f * p
                scaleX = s
                scaleY = s
                translationX = (1f - p) * -28f
                alpha = p
            }
            .clip(RoundedCornerShape(10.dp))
            .background(ProPalette.CncWellDeep.copy(alpha = 0.88f))
            .border(0.8.dp, ProPalette.AmberGoldHud.copy(alpha = 0.72f), RoundedCornerShape(10.dp))
            .padding(horizontal = 7.dp, vertical = 8.dp),
    ) {
        Text(
            text = "ZOOM",
            color = ProPalette.AmberGoldHud,
            fontFamily = LifeFonts.TechMono,
            fontWeight = FontWeight.Bold,
            fontSize = 8.5.sp,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Canvas(modifier = Modifier.size(width = 18.dp, height = 84.dp)) {
            val total = 13
            val activeIdx = ((1f - activeFrac) * (total - 1)).roundToInt().coerceIn(0, total - 1)
            val stepY = size.height / (total - 1)
            val halfSpan = ((total - 1) * 0.5f).coerceAtLeast(1f)
            for (i in 0 until total) {
                val y = i * stepY
                val tickKind = when {
                    i == 0 || i == total - 1 || i == total / 2 -> DialTickKind.MAJOR
                    i % 3 == 0 -> DialTickKind.HALF
                    else -> DialTickKind.FINE
                }
                val isActive = i == activeIdx
                val normDist = (i - activeIdx).toFloat() / halfSpan
                val emphasis = ProOpticalDialAndHapticsContract.computeTickEmphasis(
                    normalizedDistanceFromCenter = normDist,
                    tickKind = tickKind,
                    isActiveTick = isActive,
                )
                val w = size.width * emphasis.heightFraction
                drawLine(
                    color = if (isActive) ProPalette.AmberGoldHud else Color.White.copy(alpha = emphasis.alpha),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = (1.1.dp.toPx() * emphasis.strokeScale),
                    cap = StrokeCap.Round,
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = ProOpticalDialAndHapticsContract.formatZoomReadout(zoomRatio),
            color = ProPalette.AmberGoldHud,
            fontFamily = LifeFonts.TechMono,
            fontWeight = FontWeight.SemiBold,
            fontSize = 9.5.sp,
            style = TextStyle(fontFeatureSettings = "tnum"),
        )
    }
}

/**
 * 拖拽或点按变焦时浮现的高对比度实时变焦倍率与等效焦距胶囊（例如 `2.4× · 58mm`）：
 * - 纯黑曜石磨砂底色 + 暖琥珀金属微描边，确保在任意明暗取景画面下 100% 清晰可读；
 * - 停止操作后柔和驻留 900ms，全程由 `zoomCapsuleAnim` 直驱 `graphicsLayer` 纯缩放与位移物理进出场（零渐隐）。
 */
@Composable
internal fun ProFloatingZoomCapsuleHud(
    zoomRatio: Float,
    zoomLabel: String,
    progressProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val stableZoomLabel = ProOpticalDialAndHapticsContract.formatZoomReadout(zoomRatio).ifBlank { zoomLabel }
    val capsuleText = ProZoomSliderContract.formatFloatingZoomCapsule(zoomRatio, stableZoomLabel)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        modifier = modifier
            .graphicsLayer {
                val p = progressProvider().coerceIn(0f, 1f)
                // 纯缩放/位移物理过渡：尾段自然收束至 0 比例彻底隐匿，严禁透明度渐隐
                val tailCollapse = (p / 0.16f).coerceIn(0f, 1f)
                val s = (0.72f + 0.28f * p) * tailCollapse
                scaleX = s
                scaleY = s
                translationY = (1f - p) * 18.dp.toPx()
            }
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xFF06070A).copy(alpha = 0.94f))
            .border(0.95.dp, ProPalette.AmberGoldHud.copy(alpha = 0.84f), RoundedCornerShape(999.dp))
            .padding(horizontal = 14.dp, vertical = 6.5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(ProPalette.AmberGoldHud),
        )
        Text(
            text = capsuleText,
            color = ContrastTypographyContract.GalleryTextPrimary,
            style = MuseumTypographyTokens.cameraCapsuleNumberStyle.copy(
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * 转动珊瑚红手动对焦齿环时在取景器顶部浮现的 900ms 物理弹簧对焦距离微浮标（视觉与 EV / 焦段胶囊统一）：
 * - 深黑磨砂底 + 珊瑚红/超焦距高对比描边 + `tnum` 等宽数字（`MF · 0.42m` / `MF · ∞`）；
 * - 内置极细 `1.5dp` 光学景深区段线，实时反映微距窄景深与远景宽景深；
 * - 停止转动后柔和驻留 900ms，全程采用 `graphicsLayer` 纯缩放与位移物理弹簧进出场（严禁 `fadeIn`/`fadeOut`/`Crossfade`）。
 */
@Composable
internal fun ProFloatingManualFocusCapsuleHud(
    telemetry: FocusTelemetry,
    progressProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val capsuleText = ManualFocusOpticsContract.formatCapsuleLabel(telemetry)
    val (dofStart, dofEnd) = ManualFocusOpticsContract.computeDepthOfFieldBand(telemetry.normalizedPosition)
    val accentColor = when {
        telemetry.hyperfocalPulse -> Color(0xFFEAF0FA)
        telemetry.zone == FocusZone.MACRO -> ProPalette.CoralFocusRing
        else -> ProPalette.AmberGoldHud
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .graphicsLayer {
                val p = progressProvider().coerceIn(0f, 1.08f)
                val clamped = p.coerceIn(0f, 1f)
                // 纯缩放/位移物理过渡：尾段自然收束至 0 比例彻底隐匿，严禁透明度渐隐
                val tailCollapse = (clamped / 0.16f).coerceIn(0f, 1f)
                val s = (0.74f + 0.26f * p) * tailCollapse
                scaleX = s
                scaleY = s
                translationY = (1f - clamped) * -14.dp.toPx()
            }
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xFF06070A).copy(alpha = 0.94f))
            .border(
                width = 0.95.dp,
                color = accentColor.copy(alpha = if (telemetry.hyperfocalPulse) 0.78f else 0.88f),
                shape = RoundedCornerShape(999.dp),
            )
            .padding(horizontal = 13.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = telemetry.accessibilityLabel
                stateDescription = telemetry.displayLabel
            },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(accentColor),
            )
            Text(
                text = capsuleText,
                color = ContrastTypographyContract.GalleryTextPrimary,
                style = MuseumTypographyTokens.cameraCapsuleNumberStyle.copy(
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
        Canvas(
            modifier = Modifier
                .size(width = 72.dp, height = ManualFocusOpticsContract.DOF_RULER_STROKE_DP.dp),
        ) {
            val h = size.height
            val w = size.width.coerceAtLeast(1f)
            val radius = h * 0.5f
            drawRoundRect(
                color = Color.White.copy(alpha = 0.20f),
                cornerRadius = CornerRadius(radius, radius),
            )
            val bandLeft = (dofStart * w).coerceIn(0f, w)
            val bandWidth = ((dofEnd - dofStart) * w).coerceAtLeast(h)
            drawRoundRect(
                color = accentColor,
                topLeft = Offset(bandLeft, 0f),
                size = Size(bandWidth.coerceAtMost(w - bandLeft), h),
                cornerRadius = CornerRadius(radius, radius),
            )
        }
    }
}

/**
 * Pro 取景框底部极细 `1.5dp` 光学景深微标尺（对标 Halide Mark II 合焦景深标尺）：
 * - 仅在 Pro 手动对焦活跃与 900ms 驻留期呈现，Pico 模式零侵入；
 * - 全程 `graphicsLayer` 纯缩放位移驱动，零 `fadeIn`/`fadeOut`/`Crossfade`。
 */
@Composable
internal fun ProManualFocusDofRulerBar(
    telemetry: FocusTelemetry,
    progressProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val (dofStart, dofEnd) = ManualFocusOpticsContract.computeDepthOfFieldBand(telemetry.normalizedPosition)
    val accentColor = when {
        telemetry.hyperfocalPulse -> Color(0xFFEAF0FA)
        telemetry.zone == FocusZone.MACRO -> ProPalette.CoralFocusRing
        else -> ProPalette.AmberGoldHud
    }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(ManualFocusOpticsContract.DOF_RULER_STROKE_DP.dp)
            .graphicsLayer {
                val p = progressProvider().coerceIn(0f, 1f)
                val tailCollapse = (p / 0.16f).coerceIn(0f, 1f)
                scaleX = (0.82f + 0.18f * p) * tailCollapse
                scaleY = tailCollapse
            },
    ) {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height
        val radius = h * 0.5f
        // 暗底轨道确保亮场景下依然清晰可辨
        drawRoundRect(
            color = Color(0xFF06070A).copy(alpha = 0.58f),
            cornerRadius = CornerRadius(radius, radius),
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.22f),
            cornerRadius = CornerRadius(radius, radius),
        )
        val bandLeft = (dofStart * w).coerceIn(0f, w)
        val bandWidth = ((dofEnd - dofStart) * w).coerceAtLeast(h * 1.5f)
        drawRoundRect(
            color = accentColor.copy(alpha = 0.92f),
            topLeft = Offset(bandLeft, 0f),
            size = Size(bandWidth.coerceAtMost(w - bandLeft), h),
            cornerRadius = CornerRadius(radius, radius),
        )
        val focusX = (telemetry.normalizedPosition * w).coerceIn(radius, (w - radius).coerceAtLeast(radius))
        drawCircle(
            color = Color.White,
            radius = h * 0.9f,
            center = Offset(focusX, h * 0.5f),
        )
    }
}

/**
 * 3D 珊瑚红手动对焦环（M 模式下点击取景器对焦区呼出，AGSL FocusGearRingShader 驱动）：
 * - 两段式 167ms 实体弹出：
 *   1. 0–67ms：顶弧刻度 `0.15m — ∞` 显现
 *   2. 67–100ms：珊瑚红 `#F86E75` 圆环外扩至 0.96×（uToothExtrusion = 0.15f）
 *   3. 100–133ms：外沿 24 颗 3D 齿轮径向挤出（0.15f → 1.0f，FocusRingToothExtrudeSpring）并微过冲 1.02× 定格
 * - 接入 `ManualFocusOpticsContract` 非线性屈光度遥测、微距/超焦距机械限位微震与对焦呼吸回调
 */
@Composable
internal fun ProManualFocusGearOverlay(
    visible: Boolean,
    initialFocusNormalized: Float,
    tactile: TactileEngine,
    onFocusNormalizedChanged: (Float) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    minFocusDiopters: Float = ManualFocusOpticsContract.DEFAULT_MIN_FOCUS_DIOPTERS,
    onFocusDragStateChanged: (isDragging: Boolean, normalizedDelta: Float) -> Unit = { _, _ -> },
) {
    val scope = rememberCoroutineScope()
    val scaleLabelAnim = remember { Animatable(0f) }
    val ringScaleAnim = remember { Animatable(0f) }
    val toothExtrudeAnim = remember { Animatable(0f) }
    val ringAngleAnim = remember { Animatable(initialFocusNormalized * (4.0 * PI / 3.0).toFloat()) }
    var lastToothIndex by remember { mutableIntStateOf(0) }
    var currentTelemetry by remember(minFocusDiopters) {
        mutableStateOf(
            ManualFocusOpticsContract.resolveFocusTelemetry(
                normalized = initialFocusNormalized,
                minFocusDiopters = minFocusDiopters,
            ),
        )
    }
    var distanceLabel by remember(minFocusDiopters) {
        mutableStateOf(
            currentTelemetry.displayLabel.ifBlank {
                FocusOpticalScaleContract.formatDistanceLabel(initialFocusNormalized)
            },
        )
    }
    val latestOnFocusDragStateChanged by rememberUpdatedState(onFocusDragStateChanged)

    // 零每帧分配缓存复用 RuntimeShader 与 ShaderBrush，API < 33 安全回退至原生 Canvas 绘制
    val shader = remember { FocusGearRingShader.createRuntimeShaderOrNull() }
    val shaderBrush = remember(shader) { shader?.let(::ShaderBrush) }

    LaunchedEffect(visible) {
        if (visible) {
            scaleLabelAnim.snapTo(0f)
            ringScaleAnim.snapTo(0.2f)
            toothExtrudeAnim.snapTo(0.15f)

            // 阶段 1（0–67ms）：顶弧刻度 0.15m — ∞ 显现
            scaleLabelAnim.animateTo(
                1f,
                tween(CameraMotionTokens.FOCUS_RING_SCALE_PHASE_MS.toInt(), easing = CameraMotionTokens.HudSnapInEasing),
            )
            // 阶段 2（67–100ms）：珊瑚红圆环外扩至 0.96×（uToothExtrusion = 0.15f）
            ringScaleAnim.animateTo(0.96f, CameraMotionTokens.FocusRingScaleSpring)
            // 阶段 3（100–133ms）：外沿 24 颗 3D 齿轮径向挤出并微过冲 1.02× → 1.0× 定格
            launch {
                toothExtrudeAnim.animateTo(1.0f, CameraMotionTokens.FocusRingToothExtrudeSpring)
            }
            ringScaleAnim.animateTo(1.02f, tween(CameraMotionTokens.FOCUS_RING_TOOTH_PHASE_MS.toInt(), easing = LinearEasing))
            ringScaleAnim.animateTo(1.0f, CameraMotionTokens.FocusRingScaleSpring)
        } else {
            latestOnFocusDragStateChanged(false, 0f)
            launch { toothExtrudeAnim.animateTo(0f, tween(110)) }
            launch { scaleLabelAnim.animateTo(0f, tween(110)) }
            ringScaleAnim.animateTo(0f, tween(130, easing = CameraMotionTokens.HudFadeOutEasing))
        }
    }

    if (!visible && ringScaleAnim.value < 0.02f) return

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        // 顶弧光学对焦刻度 `0.15m — 实时读数 — ∞`（等宽数字 tnum 杜绝旋转抖动）
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .graphicsLayer {
                    val p = scaleLabelAnim.value.coerceIn(0f, 1f)
                    scaleX = 0.85f + 0.15f * p
                    scaleY = 0.85f + 0.15f * p
                    translationY = (1f - p) * 8f
                    alpha = p
                }
                .clip(RoundedCornerShape(999.dp))
                .background(ProPalette.CncWellDeep.copy(alpha = 0.88f))
                .border(0.8.dp, ProPalette.CoralFocusRing.copy(alpha = 0.85f), RoundedCornerShape(999.dp))
                .padding(horizontal = 10.dp, vertical = 3.dp),
        ) {
            Text(
                text = FocusOpticalScaleContract.MIN_DISTANCE_LABEL,
                color = ContrastTypographyContract.GalleryTextSecondary,
                fontFamily = LifeFonts.TechMono,
                fontSize = 9.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = distanceLabel,
                color = ProPalette.CoralFocusRing,
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = FocusOpticalScaleContract.INFINITY_LABEL,
                color = ContrastTypographyContract.GalleryTextSecondary,
                fontFamily = LifeFonts.TechMono,
                fontSize = 10.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
                maxLines = 1,
                softWrap = false,
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 3D 珊瑚红 24 齿环形拖拽区域
        Box(
            modifier = Modifier
                .size(132.dp)
                .semantics(mergeDescendants = true) {
                    val focusSemantic = AppAccessibilityLabelSpec.cameraManualFocusSemantics(
                        isManualMode = true,
                        distanceLabel = distanceLabel,
                    )
                    role = Role.Button
                    contentDescription = focusSemantic.contentDescription
                    focusSemantic.stateDescription?.let { stateDescription = it }
                    onClick(label = focusSemantic.clickActionLabel ?: "收起手动对焦环") {
                        onDismiss()
                        true
                    }
                }
                .pointerInput(visible, minFocusDiopters) {
                    if (!visible) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        var prevAngle = atan2(down.position.y - cy, down.position.x - cx)
                        var dragAngle = ringAngleAnim.value
                        var prevNorm = CameraMotionTokens.focusAngleToDistanceNormalized(dragAngle)
                        var prevTelemetry = currentTelemetry
                        var moved = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                val currAngle = atan2(change.position.y - cy, change.position.x - cx)
                                var delta = currAngle - prevAngle
                                if (delta > PI) delta -= (2.0 * PI).toFloat()
                                if (delta < -PI) delta += (2.0 * PI).toFloat()
                                if (abs(delta) > 0.004f) {
                                    moved = true
                                    change.consume()
                                    prevAngle = currAngle
                                    val maxSpan = (4.0 * PI / 3.0).toFloat()
                                    dragAngle = (dragAngle + delta).coerceIn(0f, maxSpan)
                                    val nextAngle = dragAngle
                                    scope.launch { ringAngleAnim.snapTo(nextAngle) }
                                    val rawNorm = CameraMotionTokens.focusAngleToDistanceNormalized(nextAngle)
                                    val focusStep = ProFilmLutToneMappingAndExposureGuardContract.quantizeFocusDistance(
                                        rawNormalized = rawNorm,
                                        previousNormalized = prevNorm,
                                        minFocusDiopters = minFocusDiopters,
                                    )
                                    val norm = focusStep.quantizedNormalized
                                    val normDelta = norm - prevNorm
                                    if (focusStep.didStepChange) {
                                        prevNorm = norm
                                        val nextTelemetry = ManualFocusOpticsContract.resolveFocusTelemetry(
                                            normalized = norm,
                                            minFocusDiopters = minFocusDiopters,
                                        )
                                        currentTelemetry = nextTelemetry
                                        distanceLabel = focusStep.displayLabel.ifBlank {
                                            FocusOpticalScaleContract.formatDistanceLabel(norm)
                                        }
                                        onFocusNormalizedChanged(norm)
                                        latestOnFocusDragStateChanged(true, normDelta)

                                        if (ManualFocusOpticsContract.didCrossMechanicalDetent(prevTelemetry, nextTelemetry)) {
                                            tactile.playMagneticCornerSnap()
                                        } else {
                                            val toothIdx = (nextAngle / (2.0 * PI / 24.0)).roundToInt()
                                            if (toothIdx != lastToothIndex) {
                                                lastToothIndex = toothIdx
                                                val focusVelNorm = TactileAcousticContract.normalizeDragVelocity(
                                                    velocityMagnitude = delta * 60f,
                                                    referenceMax = 12f,
                                                )
                                                tactile.playKnurledWheelTick(focusVelNorm)
                                            }
                                        }
                                        prevTelemetry = nextTelemetry
                                    }
                                }
                            }
                        } finally {
                            if (moved) {
                                latestOnFocusDragStateChanged(false, 0f)
                            }
                        }
                        if (!moved) {
                            onDismiss()
                        }
                    }
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val ringScale = ringScaleAnim.value
                if (ringScale > 0.01f) {
                    if (shader != null && shaderBrush != null) {
                        shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                        shader.setFloatUniform("uRingAngleRad", ringAngleAnim.value)
                        shader.setFloatUniform("uToothExtrusion", toothExtrudeAnim.value)
                        shader.setFloatUniform("uRingScale", ringScale)
                        shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
                        drawRect(brush = shaderBrush)
                    } else {
                        val ringRadius = size.minDimension * 0.37f * ringScale
                        drawCircle(
                            color = ProPalette.CoralFocusRing,
                            radius = ringRadius,
                            center = Offset(size.width * 0.5f, size.height * 0.5f),
                            style = Stroke(width = size.minDimension * 0.11f * ringScale),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 专业机身镜间机械快门瞬暗与取景微压缩脉冲（由 [CameraShutterCeremonyContract.PRO_PROFILE] 驱动：
 * 全程 135ms，0..36ms 极速收合至 0.82f 深邃曜石黑暗度，36..135ms 丝滑回弹至 0f，严禁纯白屏闪光）。
 */
internal suspend fun playProShutterPulse(
    shutterCurtainAlpha: Animatable<Float, *>,
    viewfinderPulseAlpha: Animatable<Float, *>? = null,
    renderTier: com.lifecamera.app.ui.perf.CraftRenderTier = com.lifecamera.app.ui.perf.CraftRenderTier.ULTRA,
    onCeremonyFrame: ((elapsedMs: Float, blackoutAlpha: Float, viewfinderScale: Float) -> Unit)? = null,
) {
    val profile = CameraShutterCeremonyContract.PRO_PROFILE
    val totalMs = profile.effectiveTotalDurationMs(renderTier)
    viewfinderPulseAlpha?.snapTo(0f)
    shutterCurtainAlpha.snapTo(0f)
    onCeremonyFrame?.invoke(0f, 0f, 1f)
    var startFrameNs = -1L
    try {
        while (true) {
            val elapsedMs = withFrameNanos { frameNs ->
                if (startFrameNs < 0L) startFrameNs = frameNs
                ((frameNs - startFrameNs) / 1_000_000f).coerceAtLeast(0f)
            }
            val blackoutAlpha = CameraShutterCeremonyContract.computeLeafShutterBlackoutAlpha(
                elapsedMs = elapsedMs,
                profile = profile,
                renderTier = renderTier,
            )
            val compressionScale = CameraShutterCeremonyContract.computeViewfinderCompressionScale(
                elapsedMs = elapsedMs,
                profile = profile,
                renderTier = renderTier,
            )
            shutterCurtainAlpha.snapTo(blackoutAlpha)
            onCeremonyFrame?.invoke(elapsedMs, blackoutAlpha, compressionScale)
            if (elapsedMs >= totalMs) break
        }
    } finally {
        viewfinderPulseAlpha?.snapTo(0f)
        shutterCurtainAlpha.snapTo(0f)
        onCeremonyFrame?.invoke(totalMs, 0f, 1f)
    }
}

/**
 * 徕卡 / 哈苏风格曜石黑镜间机械快门瞬暗覆层（`drawWithCache` 零每帧堆分配，严禁纯白闪光与任何文字渲染）：
 * - 静止态（`alpha <= 0.002f`）立即早退，零 GPU 绘制与零像素残留；
 * - 使用 `#06070A` 深邃曜石黑叠加微弱中心径向衰减，模拟真实镜间机械叶片合拢时的光学微暗质感。
 */
@Composable
internal fun LeafShutterBlackoutOverlay(
    blackoutAlphaProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val obsidianBase = Color(CameraShutterCeremonyContract.OBSIDIAN_BLACKOUT_COLOR_HEX)
                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                val vignetteRadius = (size.maxDimension * 0.78f).coerceAtLeast(1f)
                val bladeVignetteBrush = Brush.radialGradient(
                    0.00f to obsidianBase.copy(alpha = 0.88f),
                    0.62f to obsidianBase.copy(alpha = 0.96f),
                    1.00f to obsidianBase,
                    center = center,
                    radius = vignetteRadius,
                )
                onDrawBehind {
                    val alpha = blackoutAlphaProvider().coerceIn(0f, 1f)
                    if (alpha <= CameraShutterCeremonyContract.ZERO_RESIDUE_ALPHA_THRESHOLD) {
                        return@onDrawBehind
                    }
                    drawRect(brush = bladeVignetteBrush, alpha = alpha)
                }
            },
    )
}

/**
 * Halide / Leica 级点击光学对焦测光角标纯 Kotlin 契约（支持 JVM 单元测试）：
 * - 线宽精密锁定 `0.75.dp` 四折角光学细线（Pro 琥珀金 / Pico 冷银）；
 * - 触点触发时从 `1.32×` 经物理阻尼弹簧微缩锁焦至 `1.0×`，驻留 `1200ms` 后纯缩放收隐（严禁 `fadeIn`/`fadeOut`）；
 * - 严格零文字提示，确保 Pico 形态纯净无字。
 */
internal object OpticalFocusReticleContract {
    const val STROKE_WIDTH_DP: Float = 0.75f
    const val RETICLE_BOX_SIZE_DP: Float = 56f
    const val CORNER_ARM_FRACTION: Float = 0.24f
    const val ENTRY_START_SCALE: Float = 1.32f
    const val LOCKED_SCALE: Float = 1.0f
    const val HOLD_DURATION_MS: Long = 1200L
    const val RETRACT_DURATION_MS: Int = 220
    const val SHOW_HINT_TEXT: Boolean = false
}

/**
 * 精密四折角光学对焦测光角标（`0.75.dp` 四折角细线 + 物理阻尼微缩锁焦弹簧 + 1200ms 平滑缩放隐退）：
 * - 不消费任何触摸事件，不干扰下拉/上滑手势；
 * - 绝不使用 `fadeIn` / `fadeOut` / `Crossfade`，全链路依靠 `Animatable` + `spring()` 物理缩放入退场；
 * - 严禁渲染任何文字，严格守护 Pico 零提示文字红线。
 */
@Composable
internal fun OpticalFocusReticle(
    focusPoint: Offset?,
    focusGeneration: Int,
    isProMode: Boolean,
    onReticleDismissed: () -> Unit,
    modifier: Modifier = Modifier,
    evAdjustGeneration: Int = 0,
    exposureEv: Float = 0f,
    showEvBadge: Boolean = false,
    evBadgeProgressProvider: () -> Float = { 0f },
    isAeAfLocked: Boolean = false,
    aeAfLockTalkBackLabel: String = "",
) {
    val scaleAnim = remember { Animatable(0f) }
    var lastFocusGen by remember { mutableIntStateOf(-1) }
    val effectiveAeAfLocked = isProMode && isAeAfLocked
    val reticleColor = if (isProMode) ProPalette.AmberGoldHud else Color(0xFFE6ECF5)
    val latestOnDismiss by rememberUpdatedState(onReticleDismissed)

    // Pro 长按 AE/AF 锁定态：纯弹簧缩放驱动微标与 0.5.dp 暖金精密双角标脉冲（零 fadeIn/fadeOut/Crossfade）
    val lockBadgeScale by animateFloatAsState(
        targetValue = if (effectiveAeAfLocked && focusPoint != null) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.70f,
            stiffness = 620f,
        ),
        label = "ae_af_lock_badge_scale",
    )
    val lockPulseTransition = rememberInfiniteTransition(label = "ae_af_lock_pulse")
    val lockPulsePhase by lockPulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1280, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "ae_af_lock_pulse_phase",
    )

    LaunchedEffect(focusPoint, focusGeneration, evAdjustGeneration, effectiveAeAfLocked) {
        if (focusPoint != null) {
            if (focusGeneration != lastFocusGen) {
                lastFocusGen = focusGeneration
                scaleAnim.snapTo(OpticalFocusReticleContract.ENTRY_START_SCALE)
                scaleAnim.animateTo(
                    targetValue = OpticalFocusReticleContract.LOCKED_SCALE,
                    animationSpec = spring(
                        dampingRatio = 0.68f,
                        stiffness = 780f,
                    ),
                )
            } else if (scaleAnim.value < OpticalFocusReticleContract.LOCKED_SCALE * 0.96f) {
                scaleAnim.animateTo(
                    targetValue = OpticalFocusReticleContract.LOCKED_SCALE,
                    animationSpec = spring(
                        dampingRatio = 0.72f,
                        stiffness = 620f,
                    ),
                )
            }
            if (!effectiveAeAfLocked) {
                delay(OpticalFocusReticleContract.HOLD_DURATION_MS)
                scaleAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = OpticalFocusReticleContract.RETRACT_DURATION_MS,
                        easing = CameraMotionTokens.HudFadeOutEasing,
                    ),
                )
                latestOnDismiss()
            }
        } else {
            lastFocusGen = -1
            scaleAnim.snapTo(0f)
        }
    }

    val fp = focusPoint ?: return
    Box(
        modifier = modifier
            .fillMaxSize()
            .semantics {
                if (effectiveAeAfLocked && aeAfLockTalkBackLabel.isNotBlank()) {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = aeAfLockTalkBackLabel
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val currentScale = scaleAnim.value
            if (currentScale <= 0.01f) return@Canvas

            val half = (OpticalFocusReticleContract.RETICLE_BOX_SIZE_DP * 0.5f).dp.toPx() * currentScale
            val arm = half * 2f * OpticalFocusReticleContract.CORNER_ARM_FRACTION
            val strokePx = OpticalFocusReticleContract.STROKE_WIDTH_DP.dp.toPx()
            val left = fp.x - half
            val right = fp.x + half
            val top = fp.y - half
            val bottom = fp.y + half

            // 极轻外暗影底线提升亮背景可读性
            val shadowColor = Color(0xFF050508).copy(alpha = 0.42f)
            val shadowStroke = strokePx + 1.0.dp.toPx()

            fun drawFourCornersAt(
                l: Float,
                t: Float,
                r: Float,
                b: Float,
                cornerArm: Float,
                color: Color,
                width: Float,
            ) {
                // 左上折角
                drawLine(color, Offset(l, t + cornerArm), Offset(l, t), width, cap = StrokeCap.Square)
                drawLine(color, Offset(l, t), Offset(l + cornerArm, t), width, cap = StrokeCap.Square)
                // 右上折角
                drawLine(color, Offset(r - cornerArm, t), Offset(r, t), width, cap = StrokeCap.Square)
                drawLine(color, Offset(r, t), Offset(r, t + cornerArm), width, cap = StrokeCap.Square)
                // 左下折角
                drawLine(color, Offset(l, b - cornerArm), Offset(l, b), width, cap = StrokeCap.Square)
                drawLine(color, Offset(l, b), Offset(l + cornerArm, b), width, cap = StrokeCap.Square)
                // 右下折角
                drawLine(color, Offset(r - cornerArm, b), Offset(r, b), width, cap = StrokeCap.Square)
                drawLine(color, Offset(r, b), Offset(r, b - cornerArm), width, cap = StrokeCap.Square)
            }

            drawFourCornersAt(left, top, right, bottom, arm, shadowColor, shadowStroke)
            drawFourCornersAt(left, top, right, bottom, arm, reticleColor, strokePx)

            // Pro AE/AF 锁定态：0.5.dp 暖金精密双角标脉冲外框（仅 Pro 形态，零淡入淡出原语）
            if (effectiveAeAfLocked) {
                val pulseScale = 1f + CameraOpticalFramingCraftContract.AE_AF_LOCK_PULSE_MAX_SCALE_DELTA * lockPulsePhase
                val outerGapPx = CameraOpticalFramingCraftContract.AE_AF_LOCK_OUTER_BRACKET_GAP_DP.dp.toPx() * pulseScale
                val outerHalf = half + outerGapPx
                val outerArm = outerHalf * 2f * (OpticalFocusReticleContract.CORNER_ARM_FRACTION * 0.88f)
                val doubleBracketStrokePx = CameraOpticalFramingCraftContract.AE_AF_LOCK_DOUBLE_BRACKET_STROKE_DP.dp.toPx()
                val outerColor = ProPalette.AmberGoldHud.copy(alpha = 0.62f + 0.30f * lockPulsePhase)
                drawFourCornersAt(
                    l = fp.x - outerHalf,
                    t = fp.y - outerHalf,
                    r = fp.x + outerHalf,
                    b = fp.y + outerHalf,
                    cornerArm = outerArm,
                    color = outerColor,
                    width = doubleBracketStrokePx,
                )
            }

            // 中心微测光锚点（随缩放同步收束）
            val centerCross = 2.6.dp.toPx() * currentScale.coerceAtMost(1.05f)
            drawLine(
                color = reticleColor.copy(alpha = 0.88f),
                start = Offset(fp.x - centerCross, fp.y),
                end = Offset(fp.x + centerCross, fp.y),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = reticleColor.copy(alpha = 0.88f),
                start = Offset(fp.x, fp.y - centerCross),
                end = Offset(fp.x, fp.y + centerCross),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
        }

        // Pro 专属长按 AE/AF 锁定极克制 tnum 微标（纯 graphicsLayer 弹簧缩放，零 fadeIn/fadeOut/Crossfade，Pico 严格零文字）
        if (isProMode && lockBadgeScale > 0.01f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .graphicsLayer {
                        val reticleS = scaleAnim.value.coerceIn(0f, 1f)
                        val s = (lockBadgeScale * reticleS).coerceIn(0f, 1.06f)
                        scaleX = s
                        scaleY = s
                        val halfBoxPx = (OpticalFocusReticleContract.RETICLE_BOX_SIZE_DP * 0.5f).dp.toPx()
                        val gapPx = 8.dp.toPx()
                        translationX = (fp.x - size.width * 0.5f).coerceAtLeast(8.dp.toPx())
                        val preferAbove = fp.y - halfBoxPx - size.height - gapPx
                        translationY = if (preferAbove >= 42.dp.toPx()) {
                            preferAbove
                        } else {
                            fp.y + halfBoxPx + gapPx
                        }
                    }
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF06070A).copy(alpha = 0.88f))
                    .border(
                        CameraOpticalFramingCraftContract.AE_AF_LOCK_DOUBLE_BRACKET_STROKE_DP.dp,
                        ProPalette.AmberGoldHud.copy(alpha = 0.86f),
                        RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 7.dp, vertical = 2.5.dp),
            ) {
                Text(
                    text = CameraOpticalFramingCraftContract.AE_AF_LOCK_BADGE_LABEL,
                    color = ProPalette.AmberGoldHud,
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.5.sp,
                    letterSpacing = 0.4.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        // Pro 专属点击对焦-曝光分离微浮标：仅 Pro 态对焦框亮起且轻转 EV 滚轮时同步弹出，纯弹簧缩放收起，Pico 严格零文字
        if (isProMode && showEvBadge) {
            val evLabel = ExposureCompensationContract.formatEvLabel(exposureEv)
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .graphicsLayer {
                        val badgeP = evBadgeProgressProvider().coerceIn(0f, 1.08f)
                        val clamped = badgeP.coerceIn(0f, 1f)
                        val tail = (clamped / 0.16f).coerceIn(0f, 1f)
                        val reticleS = scaleAnim.value.coerceIn(0f, 1f)
                        val s = (0.76f + 0.24f * badgeP) * tail * reticleS
                        scaleX = s
                        scaleY = s
                        val halfBoxPx = (OpticalFocusReticleContract.RETICLE_BOX_SIZE_DP * 0.5f).dp.toPx()
                        val gapPx = 6.dp.toPx()
                        translationX = (fp.x - size.width * 0.5f).coerceAtLeast(8.dp.toPx())
                        val preferAbove = fp.y - halfBoxPx - size.height - gapPx
                        // 若上方已有 AE/AF 锁定微标则自动落位至对焦框下方，杜绝视觉重叠
                        translationY = if (!effectiveAeAfLocked && preferAbove >= 42.dp.toPx()) {
                            preferAbove
                        } else {
                            fp.y + halfBoxPx + gapPx
                        }
                    }
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF06070A).copy(alpha = 0.88f))
                    .border(0.75.dp, ProPalette.AmberGoldHud.copy(alpha = 0.78f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 7.dp, vertical = 2.5.dp),
            ) {
                Text(
                    text = evLabel,
                    color = ProPalette.AmberGoldHud,
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    letterSpacing = 0.4.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * (Not Boring) Camera 实测像素色板（9×16 规范）。
 */
internal object ProPalette {
    val ObsidianBody = Color(0xFF101114)
    val CncWellDeep = Color(0xFF020003)
    val CncWellShadow = Color(0xFF050004)

    val GraphiteBase = Color(0xFF49464A)
    val GraphiteTop = Color(0xFF4F4C50)
    val TopIconLight = Color(0xFFECE9ED)
    val ModeLetterLight = Color(0xFFEAE7EB)

    val LutWellDark = Color(0xFF020005)
    val LutRidgeMid = Color(0xFF4C0FA9)
    val LutRidgeBright = Color(0xFF6816C4)
    val LutValleyDeep = Color(0xFF160066)
    val LutValleyMid = Color(0xFF280086)
    val LutEdgeDark = Color(0xFF200084)

    val FlashTrackOff = Color(0xFF0B090D)
    val FlashFlameGlow = Color(0xFFFF4916)
    val FlashFlameWall = Color(0xFFFF4603)
    val FlashFlameHighlight = Color(0xFFFFD8BA)
    val KnobMatteDark = Color(0xFF3D3A3E)

    val GridLine = Color(0xFF5E5B5F)
    val AmberGoldHud = Color(0xFFFCAF03)
    val CoralFocusRing = Color(0xFFF86E75)

    val ZoomSlotBg = Color(0xFF1A171B)
    val ZoomDotLight = Color(0xFFB5B2B6)

    val CeramicHighlight = Color(0xFFF9F3F8)
    val CeramicMain = Color(0xFFE7E4E8)
    val CeramicBottom = Color(0xFFDAD7DB)
    val CeramicCrosshair = Color(0xFF4B484C)

    val AmberWellDark = Color(0xFF040001)
    val AmberRidgeBright = Color(0xFFFFBA03)
    val AmberMid = Color(0xFFFEB402)
    val AmberValley = Color(0xFFC44D00)
    val AmberAmbientGlow = Color(0x47FF8E0A) // rgba(255, 142, 10, 0.28)
}

/**
 * Pro 相机精密黑曜石机加工光学取景窗内框覆层（对标 Leica M11 / Halide Mark II）：
 * - 热路径严格使用 `drawWithCache` 零每帧堆分配；
 * - 绘制黑曜石 CNC 内倒角压影、四角 `0.5.dp` 蚀刻光学基准短角标，以及受陀螺仪微倾角驱动的极克制蓝宝石防眩镀膜掠射高光带；
 * - 蓝宝石防眩镀膜最大不透明度严格 `<= 0.065f`，中心 `75%` 构图区全通透零遮挡；
 * - 仅在 Pro 形态生效，绝不污染 Pico 取景框，且严格零文字渲染。
 */
@Composable
internal fun ProOpticalBezelOverlay(
    aspectRatio: CameraAspectRatio,
    tiltXProvider: () -> Float,
    tiltYProvider: () -> Float,
    renderTier: CraftRenderTier,
    visibilityProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width.coerceAtLeast(1f)
                val h = size.height.coerceAtLeast(1f)
                val baseSpec = ProViewfinderOpticalCraftContract.computeProBezelOpticalSpec(
                    aspectRatio = aspectRatio,
                    viewfinderWidthDp = w / density,
                    viewfinderHeightDp = h / density,
                    gyroTiltX = 0f,
                    gyroTiltY = 0f,
                    renderTier = renderTier,
                )

                val cornerRadiusPx = 9.dp.toPx()
                val innerShadowPx = baseSpec.innerShadowWidthDp.dp.toPx()
                val innerShadowHalf = innerShadowPx * 0.5f
                val innerShadowStroke = Stroke(width = innerShadowPx)
                val chamferStrokePx = 0.6.dp.toPx()
                val chamferStroke = Stroke(width = chamferStrokePx)
                val markStrokePx = baseSpec.cornerMarkStrokeDp.dp.toPx()
                val markShadowPx = markStrokePx + 1.0.dp.toPx()
                val armPx = baseSpec.cornerMarkArmLengthDp.dp.toPx()
                val insetPx = baseSpec.cornerMarkInsetDp.dp.toPx()

                val shadowTopLeft = Offset(innerShadowHalf, innerShadowHalf)
                val shadowSize = Size(
                    (w - innerShadowPx).coerceAtLeast(1f),
                    (h - innerShadowPx).coerceAtLeast(1f),
                )
                val shadowCorner = CornerRadius(
                    (cornerRadiusPx - innerShadowHalf).coerceAtLeast(1f),
                    (cornerRadiusPx - innerShadowHalf).coerceAtLeast(1f),
                )
                val chamferTopLeft = Offset(chamferStrokePx, chamferStrokePx)
                val chamferSize = Size(
                    (w - chamferStrokePx * 2f).coerceAtLeast(1f),
                    (h - chamferStrokePx * 2f).coerceAtLeast(1f),
                )
                val chamferCorner = CornerRadius(
                    (cornerRadiusPx - chamferStrokePx).coerceAtLeast(1f),
                    (cornerRadiusPx - chamferStrokePx).coerceAtLeast(1f),
                )

                // 黑曜石内槽压影与顶沿车削倒角高光（预缓存零每帧分配）
                val innerBevelShadowBrush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF010204),
                        Color(0xFF040508).copy(alpha = 0.72f),
                        Color(0xFF040508).copy(alpha = 0.52f),
                    ),
                    startY = 0f,
                    endY = h,
                )
                val chamferHighlightBrush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFE6EEFF),
                        Color(0xFFB4C2D8).copy(alpha = 0.28f),
                        Color.Transparent,
                        Color(0xFFDCE3F0).copy(alpha = 0.55f),
                    ),
                    start = Offset.Zero,
                    end = Offset(w, h),
                )

                // 蓝宝石防眩镀膜掠射高光带：严格锁定于外缘 <= 12.5% 带宽，中心 75% 构图区 100% 透明零遮挡
                val band = baseSpec.sheenBandWidthFraction.coerceIn(
                    0.05f,
                    ProViewfinderOpticalCraftContract.MAX_PERIMETER_BAND_FRACTION,
                )
                val sapphireCool = Color(0xFFA8D4FF)
                val sapphireMid = Color(0xFFC2DCFF).copy(alpha = 0.42f)
                val sapphireWarm = Color(0xFFD8E4FF).copy(alpha = 0.36f)
                val topSheenBrush = Brush.verticalGradient(
                    0.00f to sapphireCool,
                    (band * 0.45f) to sapphireMid,
                    band to Color.Transparent,
                    startY = 0f,
                    endY = h,
                )
                val bottomSheenBrush = Brush.verticalGradient(
                    (1f - band) to Color.Transparent,
                    (1f - band * 0.45f) to sapphireWarm,
                    1.00f to sapphireCool.copy(alpha = 0.80f),
                    startY = 0f,
                    endY = h,
                )
                val leftSheenBrush = Brush.horizontalGradient(
                    0.00f to sapphireCool,
                    (band * 0.45f) to sapphireMid,
                    band to Color.Transparent,
                    startX = 0f,
                    endX = w,
                )
                val rightSheenBrush = Brush.horizontalGradient(
                    (1f - band) to Color.Transparent,
                    (1f - band * 0.45f) to sapphireWarm,
                    1.00f to sapphireCool.copy(alpha = 0.80f),
                    startX = 0f,
                    endX = w,
                )

                // 四角 0.5dp 蚀刻光学基准短角标端点（预缓存零每帧分配）
                val tlCorner = Offset(insetPx, insetPx)
                val tlH = Offset(insetPx + armPx, insetPx)
                val tlV = Offset(insetPx, insetPx + armPx)

                val trCorner = Offset(w - insetPx, insetPx)
                val trH = Offset(w - insetPx - armPx, insetPx)
                val trV = Offset(w - insetPx, insetPx + armPx)

                val blCorner = Offset(insetPx, h - insetPx)
                val blH = Offset(insetPx + armPx, h - insetPx)
                val blV = Offset(insetPx, h - insetPx - armPx)

                val brCorner = Offset(w - insetPx, h - insetPx)
                val brH = Offset(w - insetPx - armPx, h - insetPx)
                val brV = Offset(w - insetPx, h - insetPx - armPx)

                onDrawBehind {
                    val vis = visibilityProvider().coerceIn(0f, 1f)
                    if (vis <= 0.005f) return@onDrawBehind

                    val spec = ProViewfinderOpticalCraftContract.computeProBezelOpticalSpec(
                        aspectRatio = aspectRatio,
                        viewfinderWidthDp = w / density,
                        viewfinderHeightDp = h / density,
                        gyroTiltX = tiltXProvider(),
                        gyroTiltY = tiltYProvider(),
                        renderTier = renderTier,
                    )

                    // 1. 蓝宝石防眩镀膜掠射高光带（严格 <= 0.065f，中心 75% 构图区全通透）
                    val maxSheen = spec.sheenMaxAlpha
                        .coerceIn(0f, ProViewfinderOpticalCraftContract.MAX_SAPPHIRE_SHEEN_ALPHA)
                    val topSheenAlpha = (maxSheen * (0.76f - spec.sheenCenterOffsetY * 0.24f))
                        .coerceIn(0f, ProViewfinderOpticalCraftContract.MAX_SAPPHIRE_SHEEN_ALPHA) * vis
                    val bottomSheenAlpha = (maxSheen * (0.48f + spec.sheenCenterOffsetY * 0.24f))
                        .coerceIn(0f, ProViewfinderOpticalCraftContract.MAX_SAPPHIRE_SHEEN_ALPHA) * vis
                    val leftSheenAlpha = (maxSheen * (0.68f - spec.sheenCenterOffsetX * 0.24f))
                        .coerceIn(0f, ProViewfinderOpticalCraftContract.MAX_SAPPHIRE_SHEEN_ALPHA) * vis
                    val rightSheenAlpha = (maxSheen * (0.44f + spec.sheenCenterOffsetX * 0.24f))
                        .coerceIn(0f, ProViewfinderOpticalCraftContract.MAX_SAPPHIRE_SHEEN_ALPHA) * vis

                    if (topSheenAlpha > 0.001f) {
                        drawRect(brush = topSheenBrush, alpha = topSheenAlpha)
                    }
                    if (bottomSheenAlpha > 0.001f) {
                        drawRect(brush = bottomSheenBrush, alpha = bottomSheenAlpha)
                    }
                    if (leftSheenAlpha > 0.001f) {
                        drawRect(brush = leftSheenBrush, alpha = leftSheenAlpha)
                    }
                    if (rightSheenAlpha > 0.001f) {
                        drawRect(brush = rightSheenBrush, alpha = rightSheenAlpha)
                    }

                    // 2. 黑曜石 CNC 机加工内倒角压影 + 极细车削微高光边
                    drawRoundRect(
                        brush = innerBevelShadowBrush,
                        topLeft = shadowTopLeft,
                        size = shadowSize,
                        cornerRadius = shadowCorner,
                        alpha = (spec.innerShadowAlpha * vis).coerceIn(0f, 1f),
                        style = innerShadowStroke,
                    )
                    drawRoundRect(
                        brush = chamferHighlightBrush,
                        topLeft = chamferTopLeft,
                        size = chamferSize,
                        cornerRadius = chamferCorner,
                        alpha = (spec.chamferHighlightAlpha * vis).coerceIn(0f, 1f),
                        style = chamferStroke,
                    )

                    // 3. 四角 0.5dp 蚀刻光学基准短角标（不干扰构图线、AE/AF 锁定角标与隐形水平仪）
                    val markShadow = Color(0xFF040508).copy(alpha = (0.20f * vis).coerceIn(0f, 1f))
                    val markEtched = Color(0xFFEAF0FA).copy(alpha = (spec.cornerMarkAlpha * vis).coerceIn(0f, 1f))

                    drawLine(markShadow, tlCorner, tlH, markShadowPx, cap = StrokeCap.Square)
                    drawLine(markShadow, tlCorner, tlV, markShadowPx, cap = StrokeCap.Square)
                    drawLine(markShadow, trCorner, trH, markShadowPx, cap = StrokeCap.Square)
                    drawLine(markShadow, trCorner, trV, markShadowPx, cap = StrokeCap.Square)
                    drawLine(markShadow, blCorner, blH, markShadowPx, cap = StrokeCap.Square)
                    drawLine(markShadow, blCorner, blV, markShadowPx, cap = StrokeCap.Square)
                    drawLine(markShadow, brCorner, brH, markShadowPx, cap = StrokeCap.Square)
                    drawLine(markShadow, brCorner, brV, markShadowPx, cap = StrokeCap.Square)

                    drawLine(markEtched, tlCorner, tlH, markStrokePx, cap = StrokeCap.Square)
                    drawLine(markEtched, tlCorner, tlV, markStrokePx, cap = StrokeCap.Square)
                    drawLine(markEtched, trCorner, trH, markStrokePx, cap = StrokeCap.Square)
                    drawLine(markEtched, trCorner, trV, markStrokePx, cap = StrokeCap.Square)
                    drawLine(markEtched, blCorner, blH, markStrokePx, cap = StrokeCap.Square)
                    drawLine(markEtched, blCorner, blV, markStrokePx, cap = StrokeCap.Square)
                    drawLine(markEtched, brCorner, brH, markStrokePx, cap = StrokeCap.Square)
                    drawLine(markEtched, brCorner, brV, markStrokePx, cap = StrokeCap.Square)
                }
            },
    )
}

/**
 * Pro 胶片色系切换瞬态光学微印章（`1100ms` 自动收起，单行 `tnum` 极简铭文）：
 * - 采用纯 `graphicsLayer { alpha }` 确定性缓动曲线驱动，连续快拨自动平滑续期防闪烁；
 * - 绝不常驻遮挡画面，仅在 Pro 形态生效。
 */
@Composable
internal fun ProFilmStockOpticalStamp(
    label: String,
    alphaProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    if (label.isBlank()) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .graphicsLayer {
                val a = alphaProvider().coerceIn(0f, 1f)
                alpha = a
                val s = 0.94f + 0.06f * a
                scaleX = s
                scaleY = s
                translationY = (1f - a) * 4.dp.toPx()
            }
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF06070A).copy(alpha = 0.84f))
            .border(0.5.dp, Color(0xFFEAF0FA).copy(alpha = 0.28f), RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(4.dp)
                .clip(CircleShape)
                .background(ProPalette.AmberGoldHud.copy(alpha = 0.90f)),
        )
        Text(
            text = label,
            color = ContrastTypographyContract.GalleryTextPrimary,
            style = TextStyle(
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                letterSpacing = 1.2.sp,
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * `(Not Boring) Camera` 自拍倒计时档位契约（OFF → 3s → 10s → OFF）。
 */
enum class ProSelfTimerMode(
    val seconds: Int,
    val badgeLabel: String,
    val talkBackLabel: String,
) {
    OFF(seconds = 0, badgeLabel = "OFF", talkBackLabel = "倒计时已关闭"),
    THREE_SECONDS(seconds = 3, badgeLabel = "3s", talkBackLabel = "3秒自拍倒计时"),
    TEN_SECONDS(seconds = 10, badgeLabel = "10s", talkBackLabel = "10秒自拍倒计时");

    fun next(): ProSelfTimerMode = when (this) {
        OFF -> THREE_SECONDS
        THREE_SECONDS -> TEN_SECONDS
        TEN_SECONDS -> OFF
    }
}

/**
 * 倒计时快门触发动作枚举（纯 Kotlin 契约）。
 */
enum class ProSelfTimerShutterAction {
    CAPTURE_IMMEDIATELY,
    START_COUNTDOWN,
    CANCEL_COUNTDOWN,
}

/**
 * `(Not Boring) Camera` 前后镜头切换与自拍倒计时纯 Kotlin 状态机契约（支持 JVM 单元测试）：
 * - 严格每秒最多触发一次轻柔单次触觉提示（绝不密集连震）；
 * - 倒计时进行中再次点击快门（含实体音量键快门）立即取消倒计时且不误拍。
 */
internal object ProSelfTimerContract {
    const val COUNTDOWN_TICK_INTERVAL_MS: Long = 1000L
    const val TEST_TAG_LENS_SWITCH: String = "pro_lens_facing_micro_switch"
    const val TEST_TAG_TIMER_SWITCH: String = "pro_self_timer_micro_switch"
    const val TEST_TAG_COUNTDOWN_OVERLAY: String = "pro_self_timer_countdown_overlay"
    const val TEST_TAG_TIMER_SHUTTER_INTERCEPTOR: String = "pro_self_timer_shutter_interceptor"

    fun resolveShutterAction(
        mode: ProSelfTimerMode,
        activeCountdownSeconds: Int?,
    ): ProSelfTimerShutterAction {
        if (activeCountdownSeconds != null && activeCountdownSeconds > 0) {
            return ProSelfTimerShutterAction.CANCEL_COUNTDOWN
        }
        return if (mode.seconds > 0) {
            ProSelfTimerShutterAction.START_COUNTDOWN
        } else {
            ProSelfTimerShutterAction.CAPTURE_IMMEDIATELY
        }
    }

    fun computeCountdownSequence(mode: ProSelfTimerMode): List<Int> {
        if (mode.seconds <= 0) return emptyList()
        return (mode.seconds downTo 1).toList()
    }

    fun shouldTriggerCountdownTickHaptic(
        remainingSeconds: Int,
        lastHapticSecond: Int?,
    ): Boolean = remainingSeconds > 0 && remainingSeconds != lastHapticSecond

    fun formatLensFacingBadge(isFrontCamera: Boolean): String = if (isFrontCamera) "FRNT" else "REAR"
}

/**
 * 极克制前后镜头切换工业微开关（`REAR` ↔ `FRNT`，零花哨图标、零新增 Canvas、零渐隐原语）：
 * - 与取景器顶部 `24mm` / 构图线 / `3:4` 微标保持完全统一的 `20.dp` 高度、`6.dp` 圆角与黑曜石描边语言；
 * - 配备 `48.dp` 隐形无障碍触控热区与单次机械点击反馈。
 */
@Composable
internal fun ProLensFacingMicroSwitch(
    isFrontCamera: Boolean,
    interactive: Boolean,
    tactile: TactileEngine,
    onToggleLensFacing: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnToggle by rememberUpdatedState(onToggleLensFacing)
    val badgeText = ProSelfTimerContract.formatLensFacingBadge(isFrontCamera)
    val borderColor = if (isFrontCamera) {
        ProPalette.AmberGoldHud.copy(alpha = 0.72f)
    } else {
        Color.White.copy(alpha = 0.16f)
    }
    val textColor = if (isFrontCamera) {
        ProPalette.AmberGoldHud
    } else {
        ProPalette.TopIconLight
    }
    val dotColor = if (isFrontCamera) {
        ProPalette.AmberGoldHud
    } else {
        ProPalette.TopIconLight.copy(alpha = 0.42f)
    }
    val lensSemantic = remember(isFrontCamera) {
        AppAccessibilityLabelSpec.cameraFlipLensSemantics(useFrontCamera = isFrontCamera)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = lensSemantic.contentDescription
                lensSemantic.stateDescription?.let { stateDescription = it }
                if (interactive) {
                    onClick(label = lensSemantic.clickActionLabel ?: "切换前后镜头") {
                        tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK, volume = 0.55f)
                        latestOnToggle()
                        true
                    }
                }
            }
            .pointerInput(interactive) {
                if (!interactive) return@pointerInput
                detectTapGestures {
                    tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK, volume = 0.55f)
                    latestOnToggle()
                }
            },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .height(20.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF06070A).copy(alpha = 0.72f))
                .border(0.6.dp, borderColor, RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = badgeText,
                color = textColor,
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                letterSpacing = 0.4.sp,
                style = TextStyle(
                    fontFeatureSettings = "tnum",
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * 极克制自拍倒计时档位微开关（`OFF → 3s → 10s → OFF`，零花哨图标、零新增 Canvas、零渐隐原语）：
 * - 激活 `3s` / `10s` 时点亮暖琥珀微点与描边，保持 `(Not Boring) Camera` 硬核工业秩序。
 */
@Composable
internal fun ProSelfTimerMicroSwitch(
    mode: ProSelfTimerMode,
    isCountingDown: Boolean,
    interactive: Boolean,
    tactile: TactileEngine,
    onCycleMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnCycle by rememberUpdatedState(onCycleMode)
    val isArmed = mode != ProSelfTimerMode.OFF || isCountingDown
    val borderColor = if (isArmed) {
        ProPalette.AmberGoldHud.copy(alpha = 0.76f)
    } else {
        Color.White.copy(alpha = 0.16f)
    }
    val textColor = if (isArmed) {
        ProPalette.AmberGoldHud
    } else {
        ProPalette.TopIconLight.copy(alpha = 0.76f)
    }
    val dotColor = if (isArmed) {
        ProPalette.AmberGoldHud
    } else {
        ProPalette.TopIconLight.copy(alpha = 0.30f)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = AccessibilitySemanticsContract.buildCameraControlDescription(
                    controlName = "自拍倒计时",
                    stateLabel = mode.talkBackLabel,
                )
                stateDescription = mode.talkBackLabel
                if (interactive) {
                    onClick(label = "切换自拍倒计时") {
                        tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.45f)
                        latestOnCycle()
                        true
                    }
                }
            }
            .pointerInput(interactive) {
                if (!interactive) return@pointerInput
                detectTapGestures {
                    tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.45f)
                    latestOnCycle()
                }
            },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .height(20.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF06070A).copy(alpha = 0.72f))
                .border(0.6.dp, borderColor, RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = mode.badgeLabel,
                color = textColor,
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                letterSpacing = 0.4.sp,
                style = TextStyle(
                    fontFeatureSettings = "tnum",
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * 取景器中央大号等宽 `TechMono` 自拍倒计时浮标（`tnum` + `includeFontPadding = false`）：
 * - 零新增 Canvas、零渐隐动画原语，仅通过克制弹簧微缩动效呈现每秒倒数脉冲。
 */
@Composable
internal fun ProSelfTimerCountdownOverlay(
    remainingSeconds: Int,
    modifier: Modifier = Modifier,
) {
    val popScaleAnim = remember { Animatable(1f) }
    LaunchedEffect(remainingSeconds) {
        popScaleAnim.snapTo(1.12f)
        popScaleAnim.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.72f,
                stiffness = 620f,
            ),
        )
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .graphicsLayer {
                val s = popScaleAnim.value
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF06070A).copy(alpha = 0.86f))
            .border(0.8.dp, ProPalette.AmberGoldHud.copy(alpha = 0.78f), RoundedCornerShape(18.dp))
            .padding(horizontal = 32.dp, vertical = 18.dp)
            .semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
                contentDescription = "自拍倒计时剩余${remainingSeconds}秒，再次点击快门取消"
            },
    ) {
        Text(
            text = remainingSeconds.toString(),
            color = ContrastTypographyContract.GalleryTextPrimary,
            fontFamily = LifeFonts.TechMono,
            fontWeight = FontWeight.Bold,
            fontSize = 84.sp,
            lineHeight = 84.sp,
            style = TextStyle(
                fontFeatureSettings = "tnum",
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
        )
        Text(
            text = "再按快门取消",
            color = ProPalette.AmberGoldHud.copy(alpha = 0.88f),
            fontFamily = LifeFonts.TechMono,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            letterSpacing = 0.8.sp,
            style = TextStyle(
                fontFeatureSettings = "tnum",
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
}

