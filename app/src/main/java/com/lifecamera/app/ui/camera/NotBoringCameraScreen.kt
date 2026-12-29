package com.lifecamera.app.ui.camera

import android.graphics.Color as AndroidColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.shaders.FocusGearRingShader
import com.lifecamera.app.shaders.KnurledCylinderWheelShader
import com.lifecamera.app.ui.camera.motion.CameraMotionTokens
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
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
) {
    // 委派给统一共享取景器宿主，确保任何路径进入均遵守零黑帧、零渐隐红线
    val picoAnim = remember { Animatable(1f) }
    val proAnim = remember { Animatable(openProgress.coerceIn(0f, 1f)) }
    LaunchedEffect(openProgress) {
        proAnim.snapTo(openProgress.coerceIn(0f, 1f))
    }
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
        modifier = modifier,
    )
}

/**
 * 哑光石墨圆帽按键（嵌入 #020003 CNC 深凹井槽 + 顶缘 1px 受光 + 底部落影）。
 */
@Composable
internal fun ProGraphiteCircleButton(
    size: Dp,
    highlighted: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val pressAnim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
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
            }
            .graphicsLayer {
                val p = pressAnim.value
                val s = 1f - 0.06f * p
                scaleX = s
                scaleY = s
                translationY = p * 1.5.dp.toPx()
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = this.size.minDimension * 0.5f
            val center = Offset(this.size.width * 0.5f, this.size.height * 0.5f)
            drawCircle(color = ProPalette.CncWellDeep, radius = r, center = center)
            drawCircle(
                color = Color.Black.copy(alpha = 0.85f),
                radius = r * 0.86f,
                center = Offset(center.x, center.y + 2.5.dp.toPx()),
            )
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(ProPalette.GraphiteTop, ProPalette.GraphiteBase),
                ),
                radius = r * 0.84f,
                center = center,
            )
            drawArc(
                color = if (highlighted) ProPalette.AmberGoldHud.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.24f),
                startAngle = 210f,
                sweepAngle = 120f,
                useCenter = false,
                topLeft = Offset(r * 0.18f, r * 0.18f),
                size = Size(r * 1.64f, r * 1.64f),
                style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        content()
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
) {
    val scope = rememberCoroutineScope()
    val wheelAngleAnim = remember { Animatable(0f) }
    val activeGlowAnim = remember { Animatable(0.18f) }
    var lastDetentIndex by remember { mutableIntStateOf(0) }

    val shader = remember { KnurledCylinderWheelShader.createRuntimeShader() }
    val shaderBrush = remember(shader) { ShaderBrush(shader) }

    fun checkDetentCrossing(angleRad: Float) {
        val nextIdx = CameraMotionTokens.wheelAngleToDetentIndex(
            angleRad = angleRad,
            detentStepRad = CameraMotionTokens.PURPLE_WHEEL_DETENT_RAD,
        )
        if (nextIdx != lastDetentIndex) {
            val delta = nextIdx - lastDetentIndex
            lastDetentIndex = nextIdx
            onStepStyle(if (delta > 0) 1 else -1)
            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.62f)
        }
    }

    Box(
        modifier = modifier
            .size(width = width, height = height)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val velocityTracker = VelocityTracker()
                detectHorizontalDragGestures(
                    onDragStart = {
                        velocityTracker.resetTracking()
                        onScrollActiveChanged(true)
                        scope.launch { activeGlowAnim.animateTo(0.46f, tween(80)) }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        val deltaRad = dragAmount * 0.018f
                        scope.launch {
                            val next = wheelAngleAnim.value + deltaRad
                            wheelAngleAnim.snapTo(next)
                            checkDetentCrossing(next)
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
                                    checkDetentCrossing(value)
                                }
                            }
                            val snapped = CameraMotionTokens.snapWheelAngleToDetent(
                                angleRad = wheelAngleAnim.value,
                                detentStepRad = CameraMotionTokens.PURPLE_WHEEL_DETENT_RAD,
                            )
                            wheelAngleAnim.animateTo(
                                targetValue = snapped,
                                animationSpec = CameraMotionTokens.WheelDetentSnapSpring,
                            ) {
                                checkDetentCrossing(value)
                            }
                            activeGlowAnim.animateTo(0.18f, tween(180))
                            onScrollActiveChanged(false)
                        }
                    },
                    onDragCancel = {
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
                            ProPalette.LutRidgeBright.copy(alpha = (glow * 0.45f).coerceIn(0f, 0.35f)),
                            Color.Transparent,
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.5f),
                        radius = size.maxDimension * 0.68f,
                    ),
                    topLeft = Offset(-3.dp.toPx(), -3.dp.toPx()),
                    size = Size(size.width + 6.dp.toPx(), size.height + 6.dp.toPx()),
                    cornerRadius = CornerRadius(outerCorner + 3.dp.toPx(), outerCorner + 3.dp.toPx()),
                )
            }

            // CNC 圆角矩形深井（#020005）
            drawRoundRect(
                color = ProPalette.LutWellDark,
                cornerRadius = CornerRadius(outerCorner, outerCorner),
            )

            val pad = 4.5.dp.toPx()
            val wheelRectW = (size.width - pad * 2f).coerceAtLeast(1f)
            val wheelRectH = (size.height - pad * 2f).coerceAtLeast(1f)
            val wheelCorner = 12.dp.toPx()

            // AGSL 实时 3D 圆柱滚花铣槽着色器（渲染期延迟读取 Animatable.value）
            shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
            shader.setFloatUniform("uWheelAngleRad", wheelAngleAnim.value + seatSpinOffsetProvider())
            shader.setFloatUniform("uOrientation", 0f)
            shader.setFloatUniform("uRibCount", 10f)
            shader.setFloatUniform("uRecessDepth", recess)
            shader.setFloatUniform("uAmbientGlow", glow)
            shader.setFloatUniform("uColorRidge", 0.408f, 0.086f, 0.769f)  // #6816C4
            shader.setFloatUniform("uColorMid", 0.298f, 0.059f, 0.663f)    // #4C0FA9
            shader.setFloatUniform("uColorValley", 0.086f, 0.000f, 0.400f) // #160066

            drawRoundRect(
                brush = shaderBrush,
                topLeft = Offset(pad, pad),
                size = Size(wheelRectW, wheelRectH),
                cornerRadius = CornerRadius(wheelCorner, wheelCorner),
            )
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
) {
    val scope = rememberCoroutineScope()
    val wheelAngleAnim = remember { Animatable(0f) }
    val activeGlowAnim = remember { Animatable(0.36f) }
    var lastDetentIndex by remember { mutableIntStateOf(0) }

    val shader = remember { KnurledCylinderWheelShader.createRuntimeShader() }
    val shaderBrush = remember(shader) { ShaderBrush(shader) }

    fun checkDetentCrossing(angleRad: Float) {
        val nextIdx = CameraMotionTokens.wheelAngleToDetentIndex(
            angleRad = angleRad,
            detentStepRad = CameraMotionTokens.AMBER_WHEEL_DETENT_RAD,
        )
        if (nextIdx != lastDetentIndex) {
            val delta = nextIdx - lastDetentIndex
            lastDetentIndex = nextIdx
            // 向上滑增加曝光，向下滑降低曝光
            val step = if (delta < 0) 1 else -1
            if (onStepExposure(step)) {
                tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.65f)
            }
        }
    }

    Box(
        modifier = modifier
            .size(width = width, height = height)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val velocityTracker = VelocityTracker()
                detectVerticalDragGestures(
                    onDragStart = {
                        velocityTracker.resetTracking()
                        onScrollActiveChanged(true)
                        scope.launch { activeGlowAnim.animateTo(0.58f, tween(50)) }
                    },
                    onVerticalDrag = { change, dy ->
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        val deltaRad = dy * 0.022f
                        scope.launch {
                            val next = wheelAngleAnim.value + deltaRad
                            wheelAngleAnim.snapTo(next)
                            checkDetentCrossing(next)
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
                                    checkDetentCrossing(value)
                                }
                            }
                            val snapped = CameraMotionTokens.snapWheelAngleToDetent(
                                angleRad = wheelAngleAnim.value,
                                detentStepRad = CameraMotionTokens.AMBER_WHEEL_DETENT_RAD,
                            )
                            wheelAngleAnim.animateTo(
                                targetValue = snapped,
                                animationSpec = CameraMotionTokens.WheelDetentSnapSpring,
                            ) {
                                checkDetentCrossing(value)
                            }
                            activeGlowAnim.animateTo(0.36f, tween(180))
                            onScrollActiveChanged(false)
                        }
                    },
                    onDragCancel = {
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
            val outerR = 16.dp.toPx()
            val glowFactor = ambientGlowFactorProvider().coerceIn(0f, 1f)
            val ambientGlow = activeGlowAnim.value * glowFactor

            // 向井壁与周边黑曜石甲板溢出的柔和暖橙环境漫反射光晕（常驻 0.36f → 活跃 0.58f）
            val glowSpread = 10.dp.toPx()
            drawRoundRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFF9514).copy(alpha = (ambientGlow * 1.15f).coerceIn(0f, 0.68f)),
                        Color(0xFFFF7A00).copy(alpha = (ambientGlow * 0.45f).coerceIn(0f, 0.32f)),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.5f),
                    radius = size.maxDimension * 0.94f,
                ),
                topLeft = Offset(-glowSpread, -glowSpread),
                size = Size(size.width + glowSpread * 2f, size.height + glowSpread * 2f),
                cornerRadius = CornerRadius(outerR + glowSpread, outerR + glowSpread),
            )

            // CNC 深槽 #040001
            drawRoundRect(
                color = ProPalette.AmberWellDark,
                cornerRadius = CornerRadius(outerR, outerR),
            )

            val pad = 4.5.dp.toPx()
            val wheelW = (size.width - pad * 2f).coerceAtLeast(1f)
            val wheelH = (size.height - pad * 2f).coerceAtLeast(1f)
            val wheelCorner = 12.dp.toPx()

            // AGSL 实时 3D 圆柱滚花铣槽着色器（uOrientation = 1.0 竖向，12 齿）
            shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
            shader.setFloatUniform("uWheelAngleRad", wheelAngleAnim.value + seatSpinOffsetProvider())
            shader.setFloatUniform("uOrientation", 1f)
            shader.setFloatUniform("uRibCount", 12f)
            shader.setFloatUniform("uRecessDepth", recessDepthProvider().coerceIn(0f, 1.2f))
            shader.setFloatUniform("uAmbientGlow", ambientGlow)
            shader.setFloatUniform("uColorRidge", 1.000f, 0.729f, 0.012f)  // #FFBA03
            shader.setFloatUniform("uColorMid", 0.996f, 0.706f, 0.008f)    // #FEB402
            shader.setFloatUniform("uColorValley", 0.769f, 0.302f, 0.000f) // #C44D00

            drawRoundRect(
                brush = shaderBrush,
                topLeft = Offset(pad, pad),
                size = Size(wheelW, wheelH),
                cornerRadius = CornerRadius(wheelCorner, wheelCorner),
            )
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

    Box(
        modifier = modifier
            .size(width = width, height = height)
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
        Canvas(modifier = Modifier.fillMaxSize()) {
            val knobPos = knobAnim.value
            val radius = size.width * 0.5f
            drawRoundRect(
                color = ProPalette.CncWellDeep,
                cornerRadius = CornerRadius(radius, radius),
            )

            val pad = 4.dp.toPx()
            val innerW = size.width - pad * 2f
            val innerH = size.height - pad * 2f
            val innerR = innerW * 0.5f

            // 进度 >= 0.12f 立即亮起 #FF4916 烈焰橙红光弧与纯白闪电
            if (knobPos >= CameraMotionTokens.FLASH_FLAME_IGNITE_THRESHOLD) {
                val glowAlpha = CameraMotionTokens.segmentProgress(
                    knobPos,
                    CameraMotionTokens.FLASH_FLAME_IGNITE_THRESHOLD,
                    0.55f,
                ).coerceIn(0.65f, 1f)
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            ProPalette.FlashFlameHighlight.copy(alpha = glowAlpha),
                            ProPalette.FlashFlameGlow.copy(alpha = glowAlpha),
                            ProPalette.FlashFlameWall.copy(alpha = glowAlpha),
                        ),
                    ),
                    topLeft = Offset(pad, pad),
                    size = Size(innerW, innerH),
                    cornerRadius = CornerRadius(innerR, innerR),
                )
                val bx = size.width * 0.5f
                val by = pad + innerH * 0.25f
                val bolt = Path().apply {
                    moveTo(bx + 2.dp.toPx(), by - 9.dp.toPx())
                    lineTo(bx - 5.dp.toPx(), by + 1.dp.toPx())
                    lineTo(bx, by + 1.dp.toPx())
                    lineTo(bx - 2.dp.toPx(), by + 9.dp.toPx())
                    lineTo(bx + 5.dp.toPx(), by - 1.dp.toPx())
                    lineTo(bx, by - 1.dp.toPx())
                    close()
                }
                drawPath(path = bolt, color = Color.White)
            } else {
                drawRoundRect(
                    color = ProPalette.FlashTrackOff,
                    topLeft = Offset(pad, pad),
                    size = Size(innerW, innerH),
                    cornerRadius = CornerRadius(innerR, innerR),
                )
                val bx = size.width * 0.5f
                val by = pad + innerH * 0.74f
                val bolt = Path().apply {
                    moveTo(bx + 1.5.dp.toPx(), by - 6.dp.toPx())
                    lineTo(bx - 3.5.dp.toPx(), by + 0.5.dp.toPx())
                    lineTo(bx, by + 0.5.dp.toPx())
                    lineTo(bx - 1.5.dp.toPx(), by + 6.dp.toPx())
                    lineTo(bx + 3.5.dp.toPx(), by - 0.5.dp.toPx())
                    lineTo(bx, by - 0.5.dp.toPx())
                    close()
                }
                drawPath(path = bolt, color = Color.White.copy(alpha = 0.22f))
            }

            // 机械圆钮（允许 103% 机械止动过冲，不提前硬截断）
            val knobR = innerW * 0.46f
            val topY = pad + knobR + 2.dp.toPx()
            val bottomY = pad + innerH - knobR - 2.dp.toPx()
            val knobCenterY = topY + (bottomY - topY) * knobPos.coerceIn(-0.04f, 1.04f)
            val knobCenter = Offset(size.width * 0.5f, knobCenterY)

            drawCircle(
                color = Color.Black.copy(alpha = 0.72f),
                radius = knobR,
                center = Offset(knobCenter.x, knobCenter.y + 3.dp.toPx()),
            )
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF4D4A4E), ProPalette.KnobMatteDark, Color(0xFF2B282C)),
                ),
                radius = knobR,
                center = knobCenter,
            )
            drawArc(
                color = Color.White.copy(alpha = 0.25f),
                startAngle = 210f,
                sweepAngle = 120f,
                useCenter = false,
                topLeft = Offset(knobCenter.x - knobR + 1.dp.toPx(), knobCenter.y - knobR + 1.dp.toPx()),
                size = Size((knobR - 1.dp.toPx()) * 2f, (knobR - 1.dp.toPx()) * 2f),
                style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round),
            )
        }
    }
}

/**
 * 底部左侧竖向焦段滑槽（0.5× / 1× / 2× / 5×，150–167ms）：
 * - 支持点击循环与槽内上下拖拽
 * - ZoomTrackSlideSpring 驱动滑帽移动并叠加速度驱动的轻微挤压形变（scaleX = 1 - 0.04*v, scaleY = 1 + 0.04*v）
 * - 回调方向（+1 放大 / -1 缩小）联动取景玻璃触发 OpticalLensBounceSpring
 */
@Composable
internal fun ProVerticalZoomSlider(
    width: Dp,
    height: Dp,
    zoomRatio: Float,
    zoomLabel: String,
    interactive: Boolean = true,
    onStep: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 将当前焦段映射为 4 档归一化槽位（0 = 底部 0.5×，1 = 顶部 5×）
    val targetSlot = remember(zoomRatio) {
        val presets = CameraHardwareSession.ZOOM_PRESETS
        var nearest = 1
        var best = Float.MAX_VALUE
        for (i in presets.indices) {
            val d = abs(presets[i] - zoomRatio)
            if (d < best) {
                best = d
                nearest = i
            }
        }
        nearest.toFloat() / (presets.size - 1).toFloat()
    }

    val slideAnim = remember { Animatable(targetSlot) }
    LaunchedEffect(targetSlot) {
        slideAnim.animateTo(
            targetValue = targetSlot,
            animationSpec = CameraMotionTokens.ZoomTrackSlideSpring,
        )
    }

    Box(
        modifier = modifier
            .size(width = width, height = height)
            .pointerInput(interactive) {
                if (!interactive) return@pointerInput
                detectTapGestures { onStep(1) }
            }
            .pointerInput(interactive) {
                if (!interactive) return@pointerInput
                var accum = 0f
                detectVerticalDragGestures(
                    onDragStart = { accum = 0f },
                    onVerticalDrag = { _, dy ->
                        accum += dy
                        if (accum < -24f) {
                            onStep(1)
                            accum = 0f
                        } else if (accum > 24f) {
                            onStep(-1)
                            accum = 0f
                        }
                    },
                )
            },
    ) {
        // 静态跑道槽与 4 档刻度圆点
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.width * 0.5f
            drawRoundRect(
                color = ProPalette.CncWellShadow,
                cornerRadius = CornerRadius(r, r),
            )
            val pad = 4.dp.toPx()
            val innerW = size.width - pad * 2f
            val innerH = size.height - pad * 2f
            val innerR = innerW * 0.5f
            drawRoundRect(
                color = ProPalette.ZoomSlotBg,
                topLeft = Offset(pad, pad),
                size = Size(innerW, innerH),
                cornerRadius = CornerRadius(innerR, innerR),
            )
            // 4 档浅灰微圆点（#B5B2B6）
            val dotX = size.width * 0.5f
            val knobR = innerW * 0.46f
            val topCenterY = pad + knobR + 3.dp.toPx()
            val bottomCenterY = pad + innerH - knobR - 3.dp.toPx()
            for (i in 0 until 4) {
                val frac = i / 3f
                val y = bottomCenterY - (bottomCenterY - topCenterY) * frac
                drawCircle(
                    color = ProPalette.ZoomDotLight.copy(alpha = 0.55f),
                    radius = 1.6.dp.toPx(),
                    center = Offset(dotX, y),
                )
            }
        }

        // 滑帽（独立 graphicsLayer 渲染期读取 slideAnim.value & slideAnim.velocity 叠加挤压形变）
        val knobDiameter = width - 8.dp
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
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = size.minDimension * 0.5f
                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                drawCircle(
                    color = Color.Black.copy(alpha = 0.72f),
                    radius = r,
                    center = Offset(center.x, center.y + 3.dp.toPx()),
                )
                drawCircle(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color(0xFF4C494D), ProPalette.KnobMatteDark, Color(0xFF2B282C)),
                    ),
                    radius = r,
                    center = center,
                )
                drawArc(
                    color = Color.White.copy(alpha = 0.24f),
                    startAngle = 210f,
                    sweepAngle = 120f,
                    useCenter = false,
                    topLeft = Offset(1.dp.toPx(), 1.dp.toPx()),
                    size = Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round),
                )
            }
            Text(
                text = zoomLabel,
                color = Color.White,
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.ExtraBold,
                fontSize = if (zoomLabel.length >= 4) 16.sp else 17.sp,
                letterSpacing = if (zoomLabel.length >= 4) (-0.6).sp else 0.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * 底部居中陶瓷白微拱 `+` 快门键帽内容（既可在专业机身单独使用，也可作为 180° Coin-Flip 背面无缝翻出）：
 * - 按压 0–50ms 下沉至 0.92× + +3dp，基坑内光衰减 40%
 */
@Composable
internal fun ProCeramicWhiteShutterCap(
    pressProgressProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier,
    ) {
        // 外圈深黑同心基坑（#050004）+ 按压时内光衰减 40%
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension * 0.5f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val press = pressProgressProvider().coerceIn(0f, 1f)
            val rimAlpha = 0.14f * (1f - 0.40f * press)

            drawCircle(color = ProPalette.CncWellShadow, radius = r, center = center)
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Black, Color.White.copy(alpha = rimAlpha)),
                ),
                radius = r - 0.5.dp.toPx(),
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )
        }

        // 陶瓷白微拱键帽（渲染期读取 pressProgress，0–50ms 下沉 0.92× + +3dp）
        Canvas(
            modifier = Modifier
                .fillMaxSize(0.90f)
                .graphicsLayer {
                    val p = pressProgressProvider()
                    val s = 1f - 0.08f * p
                    scaleX = s
                    scaleY = s
                    translationY = p * 3.dp.toPx()
                },
        ) {
            val r = size.minDimension * 0.5f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val press = pressProgressProvider().coerceIn(0f, 1f)

            drawCircle(
                color = Color.Black.copy(alpha = 0.78f * (1f - 0.35f * press)),
                radius = r,
                center = Offset(center.x, center.y + (6f - 3f * press).dp.toPx()),
            )
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        ProPalette.CeramicHighlight,
                        ProPalette.CeramicMain,
                        ProPalette.CeramicBottom,
                    ),
                ),
                radius = r,
                center = center,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.65f * (1f - 0.40f * press)),
                        Color.Transparent,
                    ),
                    center = Offset(center.x, center.y - r * 0.34f),
                    radius = r * 0.72f,
                ),
                radius = r,
                center = center,
            )

            // 居中蚀刻深石墨极简十字准星 `+`（总臂长约快门直径 29%，线宽 2.6dp）
            val arm = size.minDimension * 0.16f
            val sw = 2.6.dp.toPx()
            drawLine(
                color = ProPalette.CeramicCrosshair,
                start = Offset(center.x - arm, center.y),
                end = Offset(center.x + arm, center.y),
                strokeWidth = sw,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = ProPalette.CeramicCrosshair,
                start = Offset(center.x, center.y - arm),
                end = Offset(center.x, center.y + arm),
                strokeWidth = sw,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * 取景器底部 R12 单行等宽 JetBrainsMono（tnum）参数 HUD：
 * - 琥珀滚轮活跃时，对应参数胶囊边框与图标切换为琥珀金 #FCAF03 并微脉冲（1.0 → 1.06 → 1.0）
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

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier,
    ) {
        // 左侧 14 颗微米级测光圆点
        Canvas(modifier = Modifier.size(width = 74.dp, height = 10.dp)) {
            val total = 14
            val activePos = (7 + exposureIndex).coerceIn(0, total - 1)
            val gap = size.width / (total - 1)
            val cy = size.height * 0.5f
            for (i in 0 until total) {
                val isLit = i == activePos || (i == 7 && exposureIndex == 0)
                val inRange = if (exposureIndex >= 0) i in 7..activePos else i in activePos..7
                drawCircle(
                    color = when {
                        isLit -> ProPalette.AmberGoldHud
                        inRange -> ProPalette.AmberGoldHud.copy(alpha = if (exposureActive) 0.85f else 0.55f)
                        else -> Color.White.copy(alpha = 0.28f)
                    },
                    radius = if (isLit) 2.1.dp.toPx() else 1.25.dp.toPx(),
                    center = Offset(i * gap, cy),
                )
            }
        }

        // 中左琥珀金高亮胶囊框（#FCAF03，微脉冲 1.0 → 1.06 → 1.0）
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .graphicsLayer {
                    val s = pulseAnim.value
                    scaleX = s
                    scaleY = s
                }
                .clip(RoundedCornerShape(999.dp))
                .background(ProPalette.AmberGoldHud.copy(alpha = if (exposureActive) 0.28f else 0.16f))
                .border(
                    width = if (exposureActive) 1.3.dp else 1.dp,
                    color = ProPalette.AmberGoldHud,
                    shape = RoundedCornerShape(999.dp),
                )
                .padding(horizontal = 7.dp, vertical = 2.dp),
        ) {
            Canvas(modifier = Modifier.size(7.dp)) {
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

        // 中右 ISO
        Text(
            text = iso,
            color = if (exposureActive) ProPalette.AmberGoldHud else Color.White.copy(alpha = 0.86f),
            style = monoStyle,
        )

        // 右侧色温
        Text(
            text = kelvin,
            color = Color.White.copy(alpha = 0.86f),
            style = monoStyle,
        )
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
            color = Color.White,
            fontFamily = LifeFonts.TechMono,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            letterSpacing = 1.sp,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Canvas(modifier = Modifier.size(width = 124.dp, height = 8.dp)) {
            val count = 13
            val gap = size.width / (count - 1)
            val activeIndex = styleIndex * 3 + 2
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
) {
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
            val active = (6 - exposureIndex).coerceIn(0, total - 1)
            val stepY = size.height / (total - 1)
            for (i in 0 until total) {
                val y = i * stepY
                val isCenter = i == 6
                val isActive = i == active
                val w = when {
                    isActive -> size.width
                    isCenter -> size.width * 0.72f
                    else -> size.width * 0.42f
                }
                drawLine(
                    color = if (isActive) ProPalette.AmberGoldHud else Color.White.copy(alpha = 0.42f),
                    start = Offset(size.width - w, y),
                    end = Offset(size.width, y),
                    strokeWidth = if (isActive) 2.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = String.format(java.util.Locale.US, "%+.1f", exposureEv),
            color = ProPalette.AmberGoldHud,
            fontFamily = LifeFonts.TechMono,
            fontWeight = FontWeight.SemiBold,
            fontSize = 9.sp,
            style = TextStyle(fontFeatureSettings = "tnum"),
        )
    }
}

/**
 * 3D 珊瑚红手动对焦环（M 模式下点击取景器对焦区呼出，AGSL FocusGearRingShader 驱动）：
 * - 两段式 167ms 实体弹出：
 *   1. 0–67ms：顶弧刻度 `1.4m — ∞` 显现
 *   2. 67–100ms：珊瑚红 `#F86E75` 圆环外扩至 0.96×（uToothExtrusion = 0.15f）
 *   3. 100–133ms：外沿 24 颗 3D 齿轮径向挤出（0.15f → 1.0f，FocusRingToothExtrudeSpring）并微过冲 1.02× 定格
 * - 支持环形拖拽旋转并联动 CameraX 对焦
 */
@Composable
internal fun ProManualFocusGearOverlay(
    visible: Boolean,
    initialFocusNormalized: Float,
    tactile: TactileEngine,
    onFocusNormalizedChanged: (Float) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val scaleLabelAnim = remember { Animatable(0f) }
    val ringScaleAnim = remember { Animatable(0f) }
    val toothExtrudeAnim = remember { Animatable(0f) }
    val ringAngleAnim = remember { Animatable(initialFocusNormalized * (4.0 * PI / 3.0).toFloat()) }
    var lastToothIndex by remember { mutableIntStateOf(0) }
    var distanceLabel by remember {
        mutableStateOf(CameraMotionTokens.formatFocusDistanceLabel(initialFocusNormalized))
    }

    val shader = remember { FocusGearRingShader.createRuntimeShader() }
    val shaderBrush = remember(shader) { ShaderBrush(shader) }

    LaunchedEffect(visible) {
        if (visible) {
            scaleLabelAnim.snapTo(0f)
            ringScaleAnim.snapTo(0.2f)
            toothExtrudeAnim.snapTo(0.15f)

            // 阶段 1（0–67ms）：顶弧刻度 1.4m — ∞ 显现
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
        // 顶弧刻度 `1.4m — ∞`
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
                .background(ProPalette.CncWellDeep.copy(alpha = 0.85f))
                .border(0.8.dp, ProPalette.CoralFocusRing.copy(alpha = 0.85f), RoundedCornerShape(999.dp))
                .padding(horizontal = 10.dp, vertical = 3.dp),
        ) {
            Text(
                text = "1.4m",
                color = Color.White.copy(alpha = 0.55f),
                fontFamily = LifeFonts.TechMono,
                fontSize = 9.sp,
            )
            Text(
                text = distanceLabel,
                color = ProPalette.CoralFocusRing,
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
            )
            Text(
                text = "∞",
                color = Color.White.copy(alpha = 0.55f),
                fontFamily = LifeFonts.TechMono,
                fontSize = 10.sp,
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 3D 珊瑚红 24 齿环形拖拽区域
        Box(
            modifier = Modifier
                .size(132.dp)
                .pointerInput(visible) {
                    if (!visible) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        var prevAngle = atan2(down.position.y - cy, down.position.x - cx)
                        var moved = false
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
                                val nextAngle = (ringAngleAnim.value + delta).coerceIn(0f, maxSpan)
                                scope.launch { ringAngleAnim.snapTo(nextAngle) }
                                val norm = CameraMotionTokens.focusAngleToDistanceNormalized(nextAngle)
                                distanceLabel = CameraMotionTokens.formatFocusDistanceLabel(norm)
                                onFocusNormalizedChanged(norm)

                                val toothIdx = (nextAngle / (2.0 * PI / 24.0)).roundToInt()
                                if (toothIdx != lastToothIndex) {
                                    lastToothIndex = toothIdx
                                    tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.42f)
                                }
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
                    shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                    shader.setFloatUniform("uRingAngleRad", ringAngleAnim.value)
                    shader.setFloatUniform("uToothExtrusion", toothExtrudeAnim.value)
                    shader.setFloatUniform("uRingScale", ringScale)
                    drawRect(brush = shaderBrush)
                }
            }
        }
    }
}

/**
 * 专业机身机械黑幕快门脉冲（0–25ms 闭合 → 35ms 驻留 → 50ms 开启）。
 */
internal suspend fun playProShutterPulse(
    shutterCurtainAlpha: Animatable<Float, *>,
    viewfinderPulseAlpha: Animatable<Float, *>,
) {
    shutterCurtainAlpha.snapTo(0f)
    viewfinderPulseAlpha.snapTo(0f)
    shutterCurtainAlpha.animateTo(
        targetValue = 0.98f,
        animationSpec = tween(
            durationMillis = CameraMotionTokens.PRO_SHUTTER_CURTAIN_CLOSE_MS,
            easing = FastOutLinearInEasing,
        ),
    )
    viewfinderPulseAlpha.snapTo(0.16f)
    delay(CameraMotionTokens.PRO_SHUTTER_CURTAIN_HOLD_MS)
    viewfinderPulseAlpha.snapTo(0f)
    shutterCurtainAlpha.animateTo(
        targetValue = 0f,
        animationSpec = tween(
            durationMillis = CameraMotionTokens.PRO_SHUTTER_CURTAIN_OPEN_MS,
            easing = FastOutSlowInEasing,
        ),
    )
}

/**
 * (Not Boring) Camera 实测像素色板（9×16 规范）。
 */
internal object ProPalette {
    val ObsidianBody = Color(0xFF1F1C20)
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
