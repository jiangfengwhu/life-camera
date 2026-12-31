package com.lifecamera.app.ui.camera

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.shaders.PicoAnodizedChassisShader
import com.lifecamera.app.shaders.PicoSapphireOpticsShader
import com.lifecamera.app.ui.accessibility.AccessibilitySemanticsContract
import com.lifecamera.app.ui.accessibility.AppAccessibilityLabelSpec
import com.lifecamera.app.ui.perf.CraftRenderTier
import kotlinx.coroutines.launch
import java.io.File

/**
 * 形态 A：顶部下拉半屏（~52% H）Pico Cam 朱红便携机身精细动效组件库（纯摄影无文字输入）：
 * - 左键：透光橄榄亚克力闪光灯（Ø 46dp），支持快门联动 #FFE082 放电闪亮 → #9E3121 暗红冷却 → #54461D
 * - 中键：3D 橘橙球冠快门，支持 33–50ms 下沉 0.935×/+2.5dp 与 #FFCE6B 径向暖白频闪
 * - 右键：翻转镜头扁平丝印环（Ø 48dp）
 * - 底沿：极简纯净无 Logo 机身底沿与正中微小拉手横条
 *
 * 注：主容器已统一收拢至 `DualFormCameraHost.kt`，保留此入口用于向后兼容。
 */
@Composable
fun PicoCamPortableOverlay(
    openProgress: Float,
    session: CameraHardwareSession,
    memories: List<MemoryRecord>,
    tactile: TactileEngine,
    onClose: () -> Unit,
    onExpandToPro: () -> Unit,
    onPhotoCaptured: (photoFile: File) -> Unit,
    modifier: Modifier = Modifier,
) {
    val picoAnim = remember { Animatable(openProgress.coerceIn(0f, 1f)) }
    val proAnim = remember { Animatable(0f) }
    LaunchedEffect(openProgress) {
        picoAnim.snapTo(openProgress.coerceIn(0f, 1f))
    }
    DualFormCameraHost(
        cameraMode = CameraFormMode.PICO_PORTABLE,
        picoOpenAnim = picoAnim,
        proExpandAnim = proAnim,
        session = session,
        memories = memories,
        tactile = tactile,
        onClose = onClose,
        onExpandToPro = onExpandToPro,
        onCollapseToPico = {},
        onPhotoCaptured = onPhotoCaptured,
        modifier = modifier,
    )
}

/**
 * 左键：半透明橄榄绿亚克力圆顶闪光灯，支持常驻/开启态、电容充能暖光微脉冲与快门放电冷却三段变色：
 * - 圆顶材质恒定为 `#54461D`（中心）→ `#3B3113`（边缘）半透明橄榄绿亚克力，外圈带 `#7A6A30` / `#9E8C44` 柔光高光环与同色深红落影
 * - 切换闪光灯状态时通过 [chargePulseProvider] 驱动纯数学电容充能暖光微脉冲（零渐隐、零提示文字、零每帧堆分配）
 * - 快门放电联动：`dischargePhase ∈ (0.5f, 1.0f]` 闪亮 `#FFE082` → `(0f, 0.5f]` 暗红冷却 `#9E3121` → 缓回 `#54461D`
 */
@Composable
internal fun PicoOliveFlashButton(
    enabled: Boolean,
    interactive: Boolean = true,
    dischargePhaseProvider: () -> Float = { 0f },
    chargePulseProvider: () -> Float = { 0f },
    buttonSize: Dp = 35.dp,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val press = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val domeShader = remember { PicoAnodizedChassisShader.createDomeButtonRuntimeShader() }
    val domeBrush = remember(domeShader) { domeShader?.let(::ShaderBrush) }

    val flashSemantic = remember(enabled) {
        AppAccessibilityLabelSpec.cameraFlashSemantics(enabled = enabled, isProMode = false)
    }
    val touchBoxSize = maxOf(
        buttonSize,
        AccessibilitySemanticsContract.MIN_TOUCH_TARGET_DP.dp,
        PicoPortableChassisCraftContract.MIN_CONTROL_TOUCH_TARGET_DP.dp,
    )

    // 外层 >=48dp 隐形热区包裹精确 buttonSize 视觉圆顶，严守 Pico 零可见提示文字红线
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(touchBoxSize)
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                role = Role.Switch
                contentDescription = AccessibilitySemanticsContract.buildCameraControlDescription(
                    controlName = "随身相机闪光灯",
                    stateLabel = flashSemantic.stateDescription.orEmpty(),
                )
                flashSemantic.stateDescription?.let { stateDescription = it }
                if (interactive) {
                    onClick(label = flashSemantic.clickActionLabel ?: if (enabled) "关闭闪光灯" else "开启闪光灯") {
                        onClick()
                        true
                    }
                }
            }
            .pointerInput(enabled, interactive) {
                if (!interactive) return@pointerInput
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            press.animateTo(1f, spring(stiffness = Spring.StiffnessHigh, dampingRatio = 0.76f))
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            press.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.58f))
                        }
                        if (released) onClick()
                    },
                )
            },
    ) {
        Box(
            modifier = Modifier
                .size(buttonSize)
                .graphicsLayer {
                    val capSpec = PicoPortableChassisCraftContract.computePicoFlashCapacitorSpec(
                        isEnabled = enabled,
                        chargeProgress = chargePulseProvider(),
                        dischargePulse = dischargePhaseProvider(),
                        pressProgress = press.value,
                        renderTier = renderTier,
                    )
                    scaleX = capSpec.pressScale
                    scaleY = capSpec.pressScale
                    translationY = capSpec.pressSinkDp.dp.toPx()
                }
                .drawWithCache {
                    val r = size.minDimension * 0.5f
                    val center = Offset(size.width * 0.5f, size.height * 0.5f)
                    val glowRadius = r * 1.48f
                    val rimStroke = Stroke(width = 1.25.dp.toPx())
                    val tirRimStroke = Stroke(width = 0.85.dp.toPx())
                    val fallbackShadowCenter = Offset(center.x, center.y + 3.dp.toPx())

                    // 预缓存亚克力内部透光柔和微辉、全内反射微亮边与金属倒角环（onDrawBehind 零每帧分配）
                    val internalGlowBrush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.00f to PicoPalette.FlashDischargeGold,
                            0.46f to PicoPalette.OliveRimHighlight.copy(alpha = 0.58f),
                            1.00f to Color.Transparent,
                        ),
                        center = center,
                        radius = glowRadius.coerceAtLeast(1f),
                    )
                    val tirRimBrush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFFFF4CC),
                            PicoPalette.FlashDischargeGold.copy(alpha = 0.52f),
                            PicoPalette.OliveRimHighlight.copy(alpha = 0.78f),
                        ),
                    )
                    val bevelRimActiveBrush = Brush.verticalGradient(
                        colors = listOf(
                            PicoPalette.FlashDischargeGold.copy(alpha = 0.84f),
                            PicoPalette.OliveRimOuter,
                        ),
                    )
                    val bevelRimIdleBrush = Brush.verticalGradient(
                        colors = listOf(
                            PicoPalette.OliveRimHighlight.copy(alpha = 0.78f),
                            PicoPalette.OliveRimOuter.copy(alpha = 0.85f),
                        ),
                    )
                    val fallbackIdleDomeBrush = Brush.radialGradient(
                        colors = listOf(
                            PicoPalette.OliveRimOuter.copy(alpha = 0.62f),
                            PicoPalette.OliveCore,
                            PicoPalette.OliveEdge,
                        ),
                        center = Offset(center.x - r * 0.22f, center.y - r * 0.26f),
                        radius = (r * 1.18f).coerceAtLeast(1f),
                    )
                    val fallbackEnabledDomeBrush = Brush.radialGradient(
                        colors = listOf(
                            PicoPalette.OliveRimHighlight.copy(alpha = 0.84f),
                            lerpColor(PicoPalette.OliveCore, PicoPalette.OliveRimHighlight, 0.22f),
                            PicoPalette.OliveEdge,
                        ),
                        center = Offset(center.x - r * 0.22f, center.y - r * 0.26f),
                        radius = (r * 1.18f).coerceAtLeast(1f),
                    )
                    val fallbackDischargeBrush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.86f),
                            PicoPalette.FlashDischargeGold.copy(alpha = 0.72f),
                            PicoPalette.FlashCooldownCrimson.copy(alpha = 0.36f),
                        ),
                        center = center,
                        radius = r.coerceAtLeast(1f),
                    )

                    val w = size.width
                    val h = size.height
                    val cachedBoltPath = Path().apply {
                        moveTo(w * 0.55f, h * 0.23f)
                        lineTo(w * 0.35f, h * 0.53f)
                        lineTo(w * 0.50f, h * 0.53f)
                        lineTo(w * 0.44f, h * 0.77f)
                        lineTo(w * 0.66f, h * 0.47f)
                        lineTo(w * 0.51f, h * 0.47f)
                        close()
                    }

                    onDrawBehind {
                        val discharge = dischargePhaseProvider().coerceIn(0f, 1f)
                        val chargePulse = chargePulseProvider().coerceIn(0f, 1f)
                        val pressValue = press.value.coerceIn(0f, 1f)
                        val capSpec = PicoPortableChassisCraftContract.computePicoFlashCapacitorSpec(
                            isEnabled = enabled,
                            chargeProgress = chargePulse,
                            dischargePulse = discharge,
                            pressProgress = pressValue,
                            renderTier = renderTier,
                        )

                        // 1. 橄榄亚克力内部柔和透光微辉（严格 <= 0.35f，零每帧分配，零 fadeIn/fadeOut）
                        if (capSpec.internalGlowAlpha > 0.004f) {
                            drawCircle(
                                brush = internalGlowBrush,
                                radius = glowRadius,
                                center = center,
                                alpha = capSpec.internalGlowAlpha,
                            )
                        }

                        // 2. 橄榄亚克力圆顶本体（Android 13+ AGSL PBR 球冠 / API < 33 零分配 Canvas 安全回退）
                        if (domeShader != null && domeBrush != null) {
                            val effectiveTiltX = if (capSpec.isThermalStatic) 0f else tiltX.coerceIn(-1f, 1f)
                            val effectiveTiltY = if (capSpec.isThermalStatic) 0f else tiltY.coerceIn(-1f, 1f)
                            domeShader.setFloatUniform(
                                "uResolution",
                                size.width.coerceAtLeast(1f),
                                size.height.coerceAtLeast(1f),
                            )
                            domeShader.setFloatUniform("uButtonKind", PicoAnodizedChassisShader.BUTTON_KIND_FLASH)
                            domeShader.setFloatUniform("uPressed", pressValue)
                            domeShader.setFloatUniform("uActive", if (enabled) 1f else 0f)
                            domeShader.setFloatUniform("uPulse", if (capSpec.isThermalStatic) 0f else discharge)
                            domeShader.setFloatUniform("uChargePulse", if (capSpec.isThermalStatic) 0f else chargePulse)
                            domeShader.setFloatUniform("uSpecularShift", 0f, 0f)
                            domeShader.setFloatUniform("uTiltX", effectiveTiltX)
                            domeShader.setFloatUniform("uTiltY", effectiveTiltY)
                            drawRect(brush = domeBrush)
                        } else {
                            drawCircle(
                                color = PicoPalette.DeepShadowRed.copy(alpha = 0.62f),
                                radius = r,
                                center = fallbackShadowCenter,
                            )
                            drawCircle(
                                brush = if (enabled) fallbackEnabledDomeBrush else fallbackIdleDomeBrush,
                                radius = r,
                                center = center,
                            )
                            if (capSpec.internalGlowAlpha > 0.01f && !capSpec.isThermalStatic) {
                                drawCircle(
                                    brush = fallbackDischargeBrush,
                                    radius = r * 0.94f,
                                    center = center,
                                    alpha = capSpec.internalGlowAlpha,
                                )
                            }
                        }

                        // 3. 外圈精密金属倒角高光环
                        drawCircle(
                            brush = if (capSpec.isEnergized) bevelRimActiveBrush else bevelRimIdleBrush,
                            radius = r * 0.91f,
                            center = center,
                            style = rimStroke,
                        )

                        // 4. 亚克力圆顶边缘全内反射微亮边（Total Internal Reflection Rim）
                        if (capSpec.tirRimAlpha > 0.004f) {
                            drawCircle(
                                brush = tirRimBrush,
                                radius = r * 0.84f,
                                center = center,
                                alpha = capSpec.tirRimAlpha,
                                style = tirRimStroke,
                            )
                        }

                        // 5. 内部清晰闪电图标（默认深橄榄蚀刻；开启/充能脉冲时亮 #FFE082 暖金高光）
                        val boltColor = when {
                            enabled && discharge > 0.5f && !capSpec.isThermalStatic -> Color.White
                            enabled && chargePulse > 0.25f && !capSpec.isThermalStatic -> lerpColor(
                                PicoPalette.FlashDischargeGold,
                                Color.White,
                                ((chargePulse - 0.25f) * 0.65f).coerceIn(0f, 0.45f),
                            )
                            enabled -> PicoPalette.FlashDischargeGold
                            chargePulse > 0.05f && !capSpec.isThermalStatic -> lerpColor(
                                PicoPalette.OliveBoltEtch,
                                PicoPalette.FlashDischargeGold,
                                (chargePulse * 0.55f).coerceIn(0f, 0.55f),
                            )
                            else -> PicoPalette.OliveBoltEtch
                        }
                        drawPath(path = cachedBoltPath, color = boltColor)
                    }
                },
        )
    }
}

/**
 * 中键：3D 橘橙釉面球冠快门帽（用于 Pico 形态与 180° Coin-Flip 正面）：
 * - 接入 [PicoCameraPhysicsContract.computeShutterTravelMetrics] 与 `PicoAnodizedChassisShader.DOME_BUTTON_SOURCE`
 * - 按压产生真实 `2.5.dp` 物理下陷行程、`1.0× -> 0.935×` 压缩、底座阴影收窄与球冠清漆高光偏移
 * - +33ms 键帽内部爆出 #FFCE6B 径向暖白频闪核心（峰值 0.85f → 110ms 衰减）
 */
@Composable
internal fun PicoOrangeShutterCap(
    pressProgressProvider: () -> Float,
    strobeIntensityProvider: () -> Float,
    baseRingScaleProvider: () -> Float = { 1f },
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    modifier: Modifier = Modifier,
) {
    val domeShader = remember { PicoAnodizedChassisShader.createDomeButtonRuntimeShader() }
    val domeBrush = remember(domeShader) { domeShader?.let(::ShaderBrush) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier,
    ) {
        // 外凸红塑料底座环 + 同色深红落影 #961D1A（按压时随 shadowCompression 阴影收窄贴底）
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val s = baseRingScaleProvider().coerceIn(0f, 1.05f)
                    scaleX = s
                    scaleY = s
                },
        ) {
            val r = size.minDimension * 0.5f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val travel = PicoCameraPhysicsContract.computeShutterTravelMetrics(pressProgressProvider())
            val shadowOffsetY = 5.dp.toPx() * travel.shadowCompression
            val shadowAlpha = (0.72f + 0.14f * travel.travelRatio).coerceIn(0f, 0.88f)
            drawCircle(
                color = PicoPalette.DeepShadowRed.copy(alpha = shadowAlpha),
                radius = r * (0.97f + 0.03f * travel.shadowCompression),
                center = Offset(center.x, center.y + shadowOffsetY),
            )
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        PicoPalette.HighlightRed,
                        PicoPalette.BaseMidRed,
                        PicoPalette.BaseBottomRed,
                    ),
                ),
                radius = r,
                center = center,
            )
        }

        // 橘橙釉面球冠穹顶（Ø 77dp / 90dp ≈ 0.855f）+ 精密暗金属 CNC 外环 + 物理 PBR 球冠着色器
        Canvas(
            modifier = Modifier
                .fillMaxSize(0.855f)
                .graphicsLayer {
                    val travel = PicoCameraPhysicsContract.computeShutterTravelMetrics(pressProgressProvider())
                    scaleX = travel.scale
                    scaleY = travel.scale
                    translationY = travel.sinkDp.dp.toPx()
                },
        ) {
            val r = size.minDimension * 0.5f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val travel = PicoCameraPhysicsContract.computeShutterTravelMetrics(pressProgressProvider())
            val press = travel.travelRatio
            val strobe = strobeIntensityProvider().coerceIn(0f, 1f)

            // 1. 精密暗金属 CNC 外环（含顶部冷暖金属微倒角与按压收窄装配缝）
            val bezelRingW = (2.6f - 0.55f * press).coerceAtLeast(1.4f).dp.toPx()
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF6B4C30),
                        Color(0xFF3E2816),
                        Color(0xFF211409),
                    ),
                ),
                radius = r,
                center = center,
            )
            // 精密金属外环顶沿 0.5dp 高光微棱
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFFFD8A8).copy(alpha = 0.50f),
                        Color.Transparent,
                        Color(0xFF140B04).copy(alpha = 0.58f),
                    ),
                ),
                radius = r - 0.7.dp.toPx(),
                center = center,
                style = Stroke(width = 1.0.dp.toPx()),
            )

            // 2. 橘橙釉面立体穹顶（Android 13+ AGSL GGX Clearcoat + 高光物理位移 + 次表面暖光边缘；API < 33 Canvas 安全回退）
            if (domeShader != null && domeBrush != null) {
                domeShader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                domeShader.setFloatUniform("uButtonKind", PicoAnodizedChassisShader.BUTTON_KIND_SHUTTER)
                domeShader.setFloatUniform("uPressed", press)
                domeShader.setFloatUniform("uActive", 1f)
                domeShader.setFloatUniform("uPulse", strobe)
                domeShader.setFloatUniform("uChargePulse", 0f)
                domeShader.setFloatUniform("uSpecularShift", travel.specularShiftX, travel.specularShiftY)
                domeShader.setFloatUniform("uTiltX", tiltX.coerceIn(-1f, 1f))
                domeShader.setFloatUniform("uTiltY", tiltY.coerceIn(-1f, 1f))
                drawRect(brush = domeBrush)
            } else {
                val domeR = (r - bezelRingW).coerceAtLeast(1f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0xFFFFB24A),
                            0.34f to PicoPalette.ShutterOrangeTop,
                            0.72f to PicoPalette.ShutterOrange,
                            0.94f to Color(0xFFC84D00),
                            1.0f to Color(0xFF9F3900),
                        ),
                        center = Offset(
                            center.x - domeR * (0.20f - travel.specularShiftX),
                            center.y - domeR * (0.28f - travel.specularShiftY),
                        ),
                        radius = domeR * 1.24f,
                    ),
                    radius = domeR,
                    center = center,
                )
                val crescentAlpha = (0.48f - 0.14f * press).coerceIn(0.24f, 0.52f)
                drawArc(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFFFF5DC).copy(alpha = crescentAlpha),
                            Color(0xFFFFD99B).copy(alpha = crescentAlpha * 0.22f),
                            Color.Transparent,
                        ),
                        startY = center.y - domeR,
                        endY = center.y - domeR * 0.12f,
                    ),
                    startAngle = 212f + travel.specularShiftX * 40f,
                    sweepAngle = 116f,
                    useCenter = false,
                    topLeft = Offset(
                        center.x - domeR + 4.dp.toPx() + domeR * travel.specularShiftX * 0.5f,
                        center.y - domeR + 3.2.dp.toPx() + domeR * travel.specularShiftY * 0.5f,
                    ),
                    size = Size((domeR - 4.dp.toPx()) * 2f, (domeR - 3.2.dp.toPx()) * 1.55f),
                    style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round),
                )
                if (strobe > 0.01f) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = (strobe * 0.92f).coerceIn(0f, 0.92f)),
                                PicoPalette.ShutterStrobeWarmGold.copy(alpha = strobe.coerceIn(0f, 0.88f)),
                                Color.Transparent,
                            ),
                            center = center,
                            radius = domeR * 0.92f,
                        ),
                        radius = domeR,
                        center = center,
                    )
                }
            }
        }
    }
}

/**
 * 右键：精密激光微丝印翻转按钮（CNC Recessed Flip Ring）：
 * - 与朱红缎面机身融为一体的微凹圆槽，顶部槽壁承接深红 AO 阴影，下沿自带 0.5dp 受光微高光
 * - 中央精准细线激光微丝印双旋转镜头符号，按压时呈现微凹沉降与触觉回弹
 */
@Composable
internal fun PicoSilkscreenFlipButton(
    interactive: Boolean = true,
    buttonSize: Dp = 35.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val press = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    val flipSemantic = remember { AppAccessibilityLabelSpec.cameraFlipLensSemantics(useFrontCamera = false) }
    val touchBoxSize = maxOf(buttonSize, AccessibilitySemanticsContract.MIN_TOUCH_TARGET_DP.dp)

    // 外层 >=48dp 隐形热区包裹精确 buttonSize 视觉丝印圆环，严守 Pico 零可见提示文字红线
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(touchBoxSize)
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = flipSemantic.contentDescription
                flipSemantic.stateDescription?.let { stateDescription = it }
                if (interactive) {
                    onClick(label = flipSemantic.clickActionLabel ?: "翻转镜头") {
                        onClick()
                        true
                    }
                }
            }
            .pointerInput(interactive) {
                if (!interactive) return@pointerInput
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            press.animateTo(1f, spring(stiffness = Spring.StiffnessHigh, dampingRatio = 0.76f))
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            press.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.58f))
                        }
                        if (released) onClick()
                    },
                )
            },
    ) {
        Canvas(
            modifier = Modifier
                .size(buttonSize)
                .graphicsLayer {
                    val p = press.value.coerceIn(0f, 1f)
                    val s = 1f - 0.065f * p
                    scaleX = s
                    scaleY = s
                    translationY = p * 1.4.dp.toPx()
                },
        ) {
            val r = size.minDimension * 0.5f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val p = press.value.coerceIn(0f, 1f)

            // 1. 与朱红机身同源的精密 CNC 微凹圆槽基底（上深下浅形成真实内陷感）
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF9E1813),
                        PicoPalette.ToggleRecessRed,
                        Color(0xFFEB2F28),
                    ),
                    startY = center.y - r,
                    endY = center.y + r,
                ),
                radius = r,
                center = center,
            )

            // 2. 上沿深红槽壁 AO 阴影弧（按压时微幅加深）
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0xFF560A06).copy(alpha = 0.34f + 0.16f * p),
                    ),
                    center = Offset(center.x, center.y + r * 0.24f),
                    radius = r * 1.05f,
                ),
                radius = r,
                center = center,
            )

            // 3. CNC 微凹圆环外圈：上沿装配暗影 + 下沿 0.5dp 细腻受光微高光唇
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF5C0B06).copy(alpha = 0.76f),
                        Color(0xFFA81D16).copy(alpha = 0.32f),
                        Color(0xFFFFDDD0).copy(alpha = 0.56f * (1f - 0.25f * p)),
                    ),
                    startY = center.y - r,
                    endY = center.y + r,
                ),
                radius = r - 0.7.dp.toPx(),
                center = center,
                style = Stroke(width = 1.25.dp.toPx()),
            )
            // 下沿 0.5dp 精准捕光弧（CNC Recessed Catch-Light）
            drawArc(
                color = Color(0xFFFFE7DC).copy(alpha = 0.58f * (1f - 0.2f * p)),
                startAngle = 36f,
                sweepAngle = 108f,
                useCenter = false,
                topLeft = Offset(1.0.dp.toPx(), 1.0.dp.toPx()),
                size = Size(size.width - 2.0.dp.toPx(), size.height - 2.0.dp.toPx()),
                style = Stroke(width = 0.5.dp.toPx(), cap = StrokeCap.Round),
            )

            // 4. 精准细线激光微丝印双旋转镜头箭头（暖奶白丝印 + 底部极细凹印微影）
            val stroke = 1.45.dp.toPx()
            val arcInset = size.minDimension * 0.28f
            val arcSize = Size(size.width - arcInset * 2f, size.height - arcInset * 2f)
            val arcTopLeft = Offset(arcInset, arcInset)
            val glyphColor = Color(0xFFFFEFE6).copy(alpha = 0.94f)
            val arrowLen = 3.4.dp.toPx()
            val topTip = Offset(arcTopLeft.x + arcSize.width * 0.90f, arcTopLeft.y + arcSize.height * 0.26f)
            val bottomTip = Offset(arcTopLeft.x + arcSize.width * 0.10f, arcTopLeft.y + arcSize.height * 0.74f)

            drawArc(
                color = glyphColor,
                startAngle = 205f,
                sweepAngle = 135f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawArc(
                color = glyphColor,
                startAngle = 25f,
                sweepAngle = 135f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawLine(
                glyphColor,
                topTip,
                Offset(topTip.x - arrowLen, topTip.y - arrowLen * 0.25f),
                stroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                glyphColor,
                topTip,
                Offset(topTip.x + arrowLen * 0.2f, topTip.y - arrowLen),
                stroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                glyphColor,
                bottomTip,
                Offset(bottomTip.x + arrowLen, bottomTip.y + arrowLen * 0.25f),
                stroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                glyphColor,
                bottomTip,
                Offset(bottomTip.x - arrowLen * 0.2f, bottomTip.y + arrowLen),
                stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * 半屏朱红机身底沿正中拉丝金属微反光指示条（无任何提示文字，支持继续向下拖拽无缝展开为全屏专业机身）。
 */
@Composable
internal fun PicoBottomPullBar(
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(width = 40.dp, height = 4.dp)) {
        val r = size.height * 0.5f
        // 槽底微阴影
        drawRoundRect(
            color = PicoPalette.DebossMaroon.copy(alpha = 0.52f),
            topLeft = Offset(0f, 0.5.dp.toPx()),
            size = Size(size.width, size.height),
            cornerRadius = CornerRadius(r, r),
        )
        // 横向拉丝金属质感指示条
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFFFFD8CC).copy(alpha = 0.36f),
                    Color(0xFFFFF5EE).copy(alpha = 0.68f),
                    Color(0xFFFFD8CC).copy(alpha = 0.36f),
                ),
            ),
            cornerRadius = CornerRadius(r, r),
        )
        // 顶沿 0.5dp 极细拉丝反光
        drawLine(
            color = Color.White.copy(alpha = 0.45f),
            start = Offset(r, 0.5.dp.toPx()),
            end = Offset(size.width - r, 0.5.dp.toPx()),
            strokeWidth = 0.5.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

/**
 * Pico 1:1 蓝宝石光学取景窗微工艺覆层（120fps 零每帧分配，严守 Pico 常规拍摄零可见文字红线）：
 * - 使用 `drawWithCache` 一次性预缓存 AGSL `RuntimeShader`/`ShaderBrush`（API 33+）与回退 `Brush`/`Stroke`，
 *   `onDrawBehind` 热路径零 `Path`/`Brush`/`RuntimeShader` 堆分配；
 * - 1) 极克制光学四角暗角：中心 70% 完全通透零偏色，仅作用于极边缘；
 * - 2) 陀螺仪联动 `0.75dp` 蓝宝石倒角镀膜微反光（冷蓝 ↔ 琥珀微镀膜光泽）与内槽 `2dp` 接触压影；
 * - 3) 快门按下瞬间微光学压感回弹反馈（零 `fadeIn`/`fadeOut`/`Crossfade`），与 2.5dp 快门压感、320ms 闪光充能共振。
 */
@Composable
internal fun PicoSapphireViewfinderOverlay(
    visibilityProvider: () -> Float,
    glassWidthPxProvider: () -> Float,
    glassHeightPxProvider: () -> Float,
    cornerRadiusPxProvider: () -> Float,
    tiltXProvider: () -> Float,
    tiltYProvider: () -> Float,
    shutterPressProvider: () -> Float,
    flashChargePulseProvider: () -> Float,
    modifier: Modifier = Modifier,
    aspectRatio: CameraAspectRatio = CameraAspectRatioContract.DEFAULT_PICO_RATIO,
) {
    val sapphireShader = remember { PicoSapphireOpticsShader.createRuntimeShaderOrNull() }
    val sapphireBrush = remember(sapphireShader) { sapphireShader?.let(::ShaderBrush) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val vis = visibilityProvider().coerceIn(0f, 1f)
                val opticalScale = if (vis > 0.005f) {
                    PicoSapphireOpticsContract.computeShutterOpticalScale(shutterPressProvider())
                } else {
                    1f
                }
                scaleX = opticalScale
                scaleY = opticalScale
            }
            .drawWithCache {
                val bevelStrokePx = PicoSapphireOpticsContract.SAPPHIRE_BEVEL_STROKE_DP.dp.toPx()
                val innerShadowPx = PicoSapphireOpticsContract.INNER_BEVEL_SHADOW_DP.dp.toPx()
                val bevelStroke = Stroke(width = bevelStrokePx)
                val innerShadowStroke = Stroke(width = innerShadowPx)
                val maxDim = size.maxDimension.coerceAtLeast(1f)
                val minDim = size.minDimension.coerceAtLeast(1f)
                val fallbackCenter = Offset(size.width * 0.5f, size.height * 0.5f)
                val fallbackVignetteBrush = Brush.radialGradient(
                    0.00f to Color.Transparent,
                    PicoSapphireOpticsContract.VIGNETTE_CLEAR_CENTER_RATIO to Color.Transparent,
                    0.90f to Color(0xFF040508).copy(alpha = 0.52f),
                    1.00f to Color(0xFF040508),
                    center = fallbackCenter,
                    radius = (maxDim * 0.72f).coerceAtLeast(1f),
                )
                val fallbackInnerShadowBrush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF020306),
                        Color(0xFF040508).copy(alpha = 0.62f),
                        Color(0xFF040508).copy(alpha = 0.45f),
                    ),
                    startY = 0f,
                    endY = size.height.coerceAtLeast(1f),
                )
                val fallbackCoolBevelBrush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFC8E4FF),
                        Color(0xFF8CC4FF).copy(alpha = 0.28f),
                        Color.Transparent,
                        Color(0xFFBBD8FF).copy(alpha = 0.45f),
                    ),
                    start = Offset.Zero,
                    end = Offset(minDim, minDim),
                )
                val fallbackWarmBevelBrush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFFFE5B8),
                        Color(0xFFFFD094).copy(alpha = 0.28f),
                        Color.Transparent,
                        Color(0xFFFFDCA8).copy(alpha = 0.45f),
                    ),
                    start = Offset.Zero,
                    end = Offset(minDim, minDim),
                )

                onDrawBehind {
                    val vis = visibilityProvider().coerceIn(0f, 1f)
                    if (vis <= 0.005f) return@onDrawBehind

                    val glassW = glassWidthPxProvider().coerceAtLeast(1f)
                    val glassH = glassHeightPxProvider().coerceAtLeast(1f)
                    val glassCorner = cornerRadiusPxProvider().coerceAtLeast(1f)
                    val gLeft = (size.width - glassW) * 0.5f
                    val gTop = (size.height - glassH) * 0.5f
                    val pressProgress = shutterPressProvider().coerceIn(0f, 1f)
                    val optics = PicoSapphireOpticsContract.computeSapphireOptics(
                        tiltX = tiltXProvider(),
                        tiltY = tiltYProvider(),
                        isShutterPressed = pressProgress > 0.15f,
                        flashChargePulse = flashChargePulseProvider(),
                    )
                    // 随多画幅比例平衡四角暗角强度，保证 16:9 与 1:1 光学通透度一致
                    val aspectVignetteRatio = (
                        CameraOpticalFramingCraftContract.aspectRatioVignetteStrength(aspectRatio) /
                            CameraOpticalFramingCraftContract.aspectRatioVignetteStrength(CameraAspectRatio.RATIO_1_1)
                        ).coerceIn(0.75f, 1.05f)
                    val balancedVignetteAlpha = (optics.vignetteEdgeAlpha * aspectVignetteRatio)
                        .coerceIn(
                            PicoSapphireOpticsContract.VIGNETTE_EDGE_ALPHA_MIN,
                            PicoSapphireOpticsContract.VIGNETTE_EDGE_ALPHA_MAX,
                        )

                    if (sapphireShader != null && sapphireBrush != null) {
                        sapphireShader.setFloatUniform("uResolution", glassW, glassH)
                        sapphireShader.setFloatUniform("uCornerRadius", glassCorner)
                        sapphireShader.setFloatUniform("uBevelStrokePx", bevelStrokePx)
                        sapphireShader.setFloatUniform("uInnerShadowPx", innerShadowPx)
                        sapphireShader.setFloatUniform("uGlintOriginX", optics.glintOriginX)
                        sapphireShader.setFloatUniform("uGlintOriginY", optics.glintOriginY)
                        sapphireShader.setFloatUniform("uGlintAlpha", optics.glintAlpha)
                        sapphireShader.setFloatUniform("uVignetteEdgeAlpha", balancedVignetteAlpha)
                        sapphireShader.setFloatUniform("uInnerBevelShadowAlpha", optics.innerBevelShadowAlpha)
                        sapphireShader.setFloatUniform("uCoatingTintPhase", optics.coatingTintPhase)
                        sapphireShader.setFloatUniform("uVisibility", vis)
                        translate(left = gLeft, top = gTop) {
                            drawRect(
                                brush = sapphireBrush,
                                size = Size(glassW, glassH),
                            )
                        }
                    } else {
                        // API < 33 零分配 Canvas 安全回退（全部 Brush/Stroke 已在 drawWithCache 预缓存）
                        val glassSize = Size(glassW, glassH)
                        val glassTopLeft = Offset(gLeft, gTop)
                        val glassCornerRadius = CornerRadius(glassCorner, glassCorner)
                        drawRoundRect(
                            brush = fallbackVignetteBrush,
                            topLeft = glassTopLeft,
                            size = glassSize,
                            cornerRadius = glassCornerRadius,
                            alpha = (balancedVignetteAlpha * vis).coerceIn(0f, 1f),
                        )
                        val shadowInset = innerShadowPx * 0.5f
                        drawRoundRect(
                            brush = fallbackInnerShadowBrush,
                            topLeft = Offset(gLeft + shadowInset, gTop + shadowInset),
                            size = Size(
                                (glassW - innerShadowPx).coerceAtLeast(1f),
                                (glassH - innerShadowPx).coerceAtLeast(1f),
                            ),
                            cornerRadius = CornerRadius(
                                (glassCorner - shadowInset).coerceAtLeast(1f),
                                (glassCorner - shadowInset).coerceAtLeast(1f),
                            ),
                            alpha = (optics.innerBevelShadowAlpha * vis).coerceIn(0f, 1f),
                            style = innerShadowStroke,
                        )
                        val strokeInset = bevelStrokePx * 0.5f
                        val bevelTopLeft = Offset(gLeft + strokeInset, gTop + strokeInset)
                        val bevelSize = Size(
                            (glassW - bevelStrokePx).coerceAtLeast(1f),
                            (glassH - bevelStrokePx).coerceAtLeast(1f),
                        )
                        val bevelCorner = CornerRadius(
                            (glassCorner - strokeInset).coerceAtLeast(1f),
                            (glassCorner - strokeInset).coerceAtLeast(1f),
                        )
                        val coolAlpha = (optics.glintAlpha * (1f - optics.coatingTintPhase) * vis).coerceIn(0f, 1f)
                        val warmAlpha = (optics.glintAlpha * optics.coatingTintPhase * vis).coerceIn(0f, 1f)
                        if (coolAlpha > 0.003f) {
                            drawRoundRect(
                                brush = fallbackCoolBevelBrush,
                                topLeft = bevelTopLeft,
                                size = bevelSize,
                                cornerRadius = bevelCorner,
                                alpha = coolAlpha,
                                style = bevelStroke,
                            )
                        }
                        if (warmAlpha > 0.003f) {
                            drawRoundRect(
                                brush = fallbackWarmBevelBrush,
                                topLeft = bevelTopLeft,
                                size = bevelSize,
                                cornerRadius = bevelCorner,
                                alpha = warmAlpha,
                                style = bevelStroke,
                            )
                        }
                    }
                }
            },
    )
}

/**
 * Pico 便携机身镜间机械快门瞬暗与取景微压缩脉冲（由 [CameraShutterCeremonyContract.PICO_PROFILE] 驱动：
 * 全程 110ms，0..30ms 轻巧干脆收合至 0.68f 深邃曜石黑暗度，30..110ms 丝滑回弹至 0f，严禁纯白屏闪光）。
 */
internal suspend fun playPicoShutterPulse(
    shutterCurtainAlpha: Animatable<Float, *>,
    viewfinderPulseAlpha: Animatable<Float, *>? = null,
    renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    onCeremonyFrame: ((elapsedMs: Float, blackoutAlpha: Float, viewfinderScale: Float) -> Unit)? = null,
) {
    val profile = CameraShutterCeremonyContract.PICO_PROFILE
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
 * Pico Cam 韩系奶油精工色板（银白奶油喷砂机身 + 活力珊瑚橘球冠快门 + 奶黄亚克力闪光灯）。
 */
internal object PicoPalette {
    val BodyVermilion = Color(0xFFF4F0E9)
    val HighlightRed = Color(0xFFFFFDF9)
    val SoftShadowRed = Color(0xFFE6DFD4)
    val DeepShadowRed = Color(0xFFD6CEC2)
    val LipBottomRed = Color(0xFFEAE3D7)
    val BaseMidRed = Color(0xFFF2EDE4)
    val BaseBottomRed = Color(0xFFE3DCD0)
    val ToggleRecessRed = Color(0xFFEAE3D8)
    val DebossMaroon = Color(0xFF4A453F)

    val OpticalBlack = Color(0xFF141517)

    val OliveCore = Color(0xFFF6D76B)
    val OliveEdge = Color(0xFFD9B643)
    val OliveRimOuter = Color(0xFFFFEA99)
    val OliveRimHighlight = Color(0xFFFFF5CC)
    val OliveBoltEtch = Color(0xFF5A4918)
    val FlashDischargeGold = Color(0xFFFFE066)
    val FlashCooldownCrimson = Color(0xFFFF7E6B)

    val AssemblySeam = Color(0xFFD4CBBF)
    val ShutterOrange = Color(0xFFFF7E6B)
    val ShutterOrangeTop = Color(0xFFFF9B87)
    val ShutterOrangeBottom = Color(0xFFE8604C)
    val ShutterStrobeWarmGold = Color(0xFFFFE066)

    val PlumTrayDark = Color(0xFFF8F4EC)
    val PlumTrayInnerShadow = Color(0xFFE5DDD0)
    val PolaroidPaper = Color(0xFFFFFDF9)
}
