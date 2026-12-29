package com.lifecamera.app.ui.camera

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.ui.motion.LifeCameraMotion
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.delay
import java.io.File

/**
 * 形态 A：Pico Cam 便携入口精细动效组件库（纯摄影无文字输入）：
 * - 左键：透光橄榄亚克力闪光灯（Ø 48dp），支持快门联动 #FFE082 放电闪亮 → #9E3121 暗红冷却 → #54461D
 * - 中键：3D 橘橙球冠快门（红底座 Ø 90dp + 装配缝 + 橘橙球顶 Ø 77dp），支持 33–50ms 下沉 0.935×/+2.5dp 与 #FFCE6B 径向暖白频闪
 * - 右键：翻转镜头扁平丝印环（Ø 51dp）
 * - 凹印机械展开拨片「专业机身 ⤢」（89×27dp）与底部暗梅黑即影托盘（#2D1C27）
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
 * 左键：半透明橄榄绿亚克力圆顶闪光灯（Ø 48dp），支持常驻/开启态与快门放电冷却三段变色：
 * - 圆顶材质恒定为 `#54461D`（中心）→ `#3B3113`（边缘）半透明橄榄绿亚克力，外圈带 `#7A6A30` / `#9E8C44` 柔光高光环与同色深红落影
 * - 关闭态内置清晰深橄榄/暗黑闪电标；开启态闪电标亮起 `#FFE082` 暖金高光并叠加内部暖光
 * - 快门放电联动：`dischargePhase ∈ (0.5f, 1.0f]` 闪亮 `#FFE082` → `(0f, 0.5f]` 暗红冷却 `#9E3121` → 缓回 `#54461D`
 */
@Composable
internal fun PicoOliveFlashButton(
    enabled: Boolean,
    interactive: Boolean = true,
    dischargePhaseProvider: () -> Float = { 0f },
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .pointerInput(enabled, interactive) {
                if (!interactive) return@pointerInput
                detectTapGestures { onClick() }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension * 0.5f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val discharge = dischargePhaseProvider().coerceIn(0f, 1f)

            // 同色相深红柔影（#961D1A）
            drawCircle(
                color = PicoPalette.DeepShadowRed.copy(alpha = 0.62f),
                radius = r,
                center = Offset(center.x, center.y + 3.dp.toPx()),
            )

            // 开启态或放电瞬态外圈柔光辉光
            if (enabled) {
                val glowAlpha = if (discharge > 0.35f) {
                    ((discharge - 0.35f) / 0.65f * 0.58f).coerceIn(0.18f, 0.58f)
                } else {
                    0.22f
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            PicoPalette.FlashDischargeGold.copy(alpha = glowAlpha),
                            Color.Transparent,
                        ),
                        center = center,
                        radius = r * 1.65f,
                    ),
                    radius = r * 1.65f,
                    center = center,
                )
            }

            // 半透明橄榄绿亚克力球顶：中心 #54461D → 边缘 #3B3113（开启放电时叠加三段变色）
            val coreColor = when {
                enabled && discharge > 0.5f -> lerpColor(
                    PicoPalette.FlashCooldownCrimson,
                    PicoPalette.FlashDischargeGold,
                    (discharge - 0.5f) * 2f,
                )
                enabled && discharge > 0.01f -> lerpColor(
                    PicoPalette.OliveCore,
                    PicoPalette.FlashCooldownCrimson,
                    discharge * 2f,
                )
                enabled -> lerpColor(PicoPalette.OliveCore, PicoPalette.OliveRimHighlight, 0.22f)
                else -> PicoPalette.OliveCore
            }
            val innerHighlight = if (enabled && discharge > 0.5f) {
                Color.White.copy(alpha = 0.90f)
            } else if (enabled) {
                PicoPalette.OliveRimHighlight.copy(alpha = 0.85f)
            } else {
                PicoPalette.OliveRimOuter.copy(alpha = 0.62f)
            }

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        innerHighlight,
                        coreColor,
                        PicoPalette.OliveEdge,
                    ),
                    center = Offset(center.x - r * 0.22f, center.y - r * 0.26f),
                    radius = r * 1.18f,
                ),
                radius = r,
                center = center,
            )

            // 半透明亚克力球冠柔和顶缘反光
            drawArc(
                color = if (enabled) {
                    PicoPalette.FlashDischargeGold.copy(alpha = 0.42f)
                } else {
                    PicoPalette.OliveRimHighlight.copy(alpha = 0.46f)
                },
                startAngle = 210f,
                sweepAngle = 120f,
                useCenter = false,
                topLeft = Offset(3.dp.toPx(), 3.dp.toPx()),
                size = Size(size.width - 6.dp.toPx(), size.height - 6.dp.toPx()),
                style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round),
            )

            // 外圈 #9E8C44 / #7A6A30 柔光高光环
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = if (enabled) {
                        listOf(PicoPalette.FlashDischargeGold.copy(alpha = 0.88f), PicoPalette.OliveRimOuter)
                    } else {
                        listOf(PicoPalette.OliveRimHighlight, PicoPalette.OliveRimOuter)
                    },
                ),
                radius = r - 0.9.dp.toPx(),
                center = center,
                style = Stroke(width = 1.7.dp.toPx()),
            )

            // 内部清晰闪电图标（默认深橄榄/暗黑；开启时亮 #FFE082 暖金高光）
            val boltColor = when {
                enabled && discharge > 0.5f -> Color.White
                enabled -> PicoPalette.FlashDischargeGold
                else -> PicoPalette.OliveBoltEtch
            }
            val w = size.width
            val h = size.height
            val bolt = Path().apply {
                moveTo(w * 0.55f, h * 0.23f)
                lineTo(w * 0.35f, h * 0.53f)
                lineTo(w * 0.50f, h * 0.53f)
                lineTo(w * 0.44f, h * 0.77f)
                lineTo(w * 0.66f, h * 0.47f)
                lineTo(w * 0.51f, h * 0.47f)
                close()
            }
            drawPath(path = bolt, color = boltColor)
        }
    }
}

/**
 * 中键：3D 橘橙球冠快门帽（用于 Pico 形态与 180° Coin-Flip 正面）：
 * - 按压 33–50ms 下沉至 0.935× + +2.5dp，装配缝隙收窄
 * - +33ms 键帽内部爆出 #FFCE6B 径向暖白频闪核心（峰值 0.85f → 110ms 衰减）
 */
@Composable
internal fun PicoOrangeShutterCap(
    pressProgressProvider: () -> Float,
    strobeIntensityProvider: () -> Float,
    baseRingScaleProvider: () -> Float = { 1f },
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier,
    ) {
        // 外凸红塑料底座环 + 同色深红落影 #961D1A（形变期随 baseRingScale 收敛）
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
            drawCircle(
                color = PicoPalette.DeepShadowRed.copy(alpha = 0.75f),
                radius = r,
                center = Offset(center.x, center.y + 5.dp.toPx()),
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

        // 橘橙球顶（Ø 77dp / 90dp ≈ 0.855f）+ 装配缝（按压时收窄）+ #FFCE6B 径向暖白频闪核心
        Canvas(
            modifier = Modifier
                .fillMaxSize(0.855f)
                .graphicsLayer {
                    val p = pressProgressProvider()
                    val s = 1f - 0.065f * p // 1.0 → 0.935×
                    scaleX = s
                    scaleY = s
                    translationY = p * 2.5.dp.toPx()
                },
        ) {
            val r = size.minDimension * 0.5f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val press = pressProgressProvider().coerceIn(0f, 1f)
            val strobe = strobeIntensityProvider().coerceIn(0f, 1f)

            // 物理装配缝 #42280C（按压下沉时收窄）
            val seamWidth = (1.3f - 0.65f * press).coerceAtLeast(0.5f).dp.toPx()
            drawCircle(
                color = PicoPalette.AssemblySeam,
                radius = r,
                center = center,
            )
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        PicoPalette.ShutterOrangeTop,
                        PicoPalette.ShutterOrange,
                        PicoPalette.ShutterOrangeBottom,
                    ),
                ),
                radius = (r - seamWidth).coerceAtLeast(1f),
                center = center,
            )

            // +33ms 键帽内部径向暖白频闪核心（#FFCE6B，峰值 0.85f）
            if (strobe > 0.01f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = (strobe * 0.92f).coerceIn(0f, 0.92f)),
                            PicoPalette.ShutterStrobeWarmGold.copy(alpha = strobe.coerceIn(0f, 0.88f)),
                            Color.Transparent,
                        ),
                        center = center,
                        radius = r * 0.92f,
                    ),
                    radius = (r - seamWidth).coerceAtLeast(1f),
                    center = center,
                )
            }

            // 顶缘克制球冠受光高光
            drawArc(
                color = Color.White.copy(alpha = 0.24f),
                startAngle = 215f,
                sweepAngle = 110f,
                useCenter = false,
                topLeft = Offset(3.dp.toPx(), 3.dp.toPx()),
                size = Size(size.width - 6.dp.toPx(), size.height - 6.dp.toPx()),
                style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
            )
        }
    }
}

/**
 * 右键：翻转镜头丝印环（Ø 51dp，完全扁平无凸起无投影，仅 1.5dp 深栗红 #4A0E06 细环 + 内部双旋转箭头）。
 */
@Composable
internal fun PicoSilkscreenFlipButton(
    interactive: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(51.dp)
            .pointerInput(interactive) {
                if (!interactive) return@pointerInput
                detectTapGestures { onClick() }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 1.5.dp.toPx()
            val radius = size.minDimension * 0.5f - stroke
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            drawCircle(
                color = PicoPalette.DebossMaroon,
                radius = radius,
                center = center,
                style = Stroke(width = stroke),
            )
            val arcInset = size.minDimension * 0.29f
            val arcSize = Size(size.width - arcInset * 2f, size.height - arcInset * 2f)
            val arcTopLeft = Offset(arcInset, arcInset)
            drawArc(
                color = PicoPalette.DebossMaroon,
                startAngle = 205f,
                sweepAngle = 135f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawArc(
                color = PicoPalette.DebossMaroon,
                startAngle = 25f,
                sweepAngle = 135f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            val arrowLen = 3.8.dp.toPx()
            val topTip = Offset(arcTopLeft.x + arcSize.width * 0.90f, arcTopLeft.y + arcSize.height * 0.26f)
            drawLine(
                PicoPalette.DebossMaroon,
                topTip,
                Offset(topTip.x - arrowLen, topTip.y - arrowLen * 0.25f),
                stroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                PicoPalette.DebossMaroon,
                topTip,
                Offset(topTip.x + arrowLen * 0.2f, topTip.y - arrowLen),
                stroke,
                cap = StrokeCap.Round,
            )
            val bottomTip = Offset(arcTopLeft.x + arcSize.width * 0.10f, arcTopLeft.y + arcSize.height * 0.74f)
            drawLine(
                PicoPalette.DebossMaroon,
                bottomTip,
                Offset(bottomTip.x + arrowLen, bottomTip.y + arrowLen * 0.25f),
                stroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                PicoPalette.DebossMaroon,
                bottomTip,
                Offset(bottomTip.x - arrowLen * 0.2f, bottomTip.y + arrowLen),
                stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * 右侧凹印机械展开拨片「专业机身 ⤢」（89×27dp 全圆角胶囊）。
 */
@Composable
internal fun PicoProExpandPill(
    interactive: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(width = 89.dp, height = 27.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(PicoPalette.ToggleRecessRed)
            .drawBehind {
                val strokePx = 1.dp.toPx()
                drawLine(
                    color = PicoPalette.BaseBottomRed,
                    start = Offset(10.dp.toPx(), strokePx * 1.4f),
                    end = Offset(size.width - 10.dp.toPx(), strokePx * 1.4f),
                    strokeWidth = strokePx,
                )
                drawLine(
                    color = PicoPalette.HighlightRed.copy(alpha = 0.85f),
                    start = Offset(10.dp.toPx(), size.height - strokePx * 1.1f),
                    end = Offset(size.width - 10.dp.toPx(), size.height - strokePx * 1.1f),
                    strokeWidth = strokePx,
                )
            }
            .border(1.4.dp, PicoPalette.DebossMaroon, RoundedCornerShape(999.dp))
            .pointerInput(interactive) {
                if (!interactive) return@pointerInput
                detectTapGestures { onClick() }
            },
    ) {
        Text(
            text = "专业机身 ⤢",
            color = PicoPalette.DebossMaroon,
            fontFamily = LifeFonts.DisplaySerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            letterSpacing = 0.4.sp,
        )
    }
}

/**
 * 底部暗梅黑即影托盘（#2D1C27，顶双圆角 9dp，3dp 内阴影，3 列纯拍立得相纸网格）。
 */
@Composable
internal fun PicoPolaroidTrayPanel(
    memories: List<MemoryRecord>,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(topStart = 9.dp, topEnd = 9.dp))
            .background(PicoPalette.PlumTrayDark)
            .drawBehind {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            PicoPalette.PlumTrayInnerShadow,
                            Color.Transparent,
                        ),
                        startY = 0f,
                        endY = 6.dp.toPx(),
                    ),
                    size = Size(size.width, 6.dp.toPx()),
                )
            }
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        if (memories.isEmpty()) {
            PicoEmptyTrayHint(modifier = Modifier.align(Alignment.Center))
        } else {
            PicoPolaroidTrayGrid(
                memories = memories.take(6),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun PicoPolaroidTrayGrid(
    memories: List<MemoryRecord>,
    modifier: Modifier = Modifier,
) {
    val rows = memories.chunked(3)
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier,
    ) {
        rows.forEach { rowItems ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                for (col in 0 until 3) {
                    val record = rowItems.getOrNull(col)
                    if (record != null) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(0.80f)
                                .clip(RoundedCornerShape(4.dp))
                                .background(PicoPalette.PolaroidPaper)
                                .padding(start = 5.dp, end = 5.dp, top = 5.dp, bottom = 14.dp),
                        ) {
                            AsyncImage(
                                model = File(record.photoPath),
                                contentDescription = "拍立得缩略图",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color(0xFF1F161D)),
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun PicoEmptyTrayHint(modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .size(width = 36.dp, height = 44.dp)
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.24f),
                    shape = RoundedCornerShape(4.dp),
                )
                .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 11.dp)
                .border(
                    width = 0.8.dp,
                    color = Color.White.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(2.dp),
                ),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "轻按快门，即刻显影",
            color = Color.White.copy(alpha = 0.56f),
            fontFamily = LifeFonts.DisplaySerif,
            fontSize = 12.sp,
            letterSpacing = 0.8.sp,
        )
    }
}

internal suspend fun playPicoShutterPulse(
    shutterCurtainAlpha: Animatable<Float, *>,
    viewfinderPulseAlpha: Animatable<Float, *>,
) {
    shutterCurtainAlpha.snapTo(0f)
    viewfinderPulseAlpha.snapTo(0f)
    shutterCurtainAlpha.animateTo(
        targetValue = 0.96f,
        animationSpec = tween(
            durationMillis = LifeCameraMotion.ShutterCurtainCloseMs,
            easing = FastOutLinearInEasing,
        ),
    )
    viewfinderPulseAlpha.snapTo(0.18f)
    delay(LifeCameraMotion.ShutterCurtainHoldMs.toLong())
    viewfinderPulseAlpha.snapTo(0f)
    shutterCurtainAlpha.animateTo(
        targetValue = 0f,
        animationSpec = tween(
            durationMillis = LifeCameraMotion.ShutterCurtainOpenMs,
            easing = FastOutSlowInEasing,
        ),
    )
}

/**
 * Pico Cam 实测像素色板（9×16 规范 + 频闪/放电色值）。
 */
internal object PicoPalette {
    val BodyVermilion = Color(0xFFEA2823)
    val HighlightRed = Color(0xFFF9322C)
    val SoftShadowRed = Color(0xFFB42220)
    val DeepShadowRed = Color(0xFF961D1A)
    val LipBottomRed = Color(0xFFC85052)
    val BaseMidRed = Color(0xFFE72A2B)
    val BaseBottomRed = Color(0xFFA3201C)
    val ToggleRecessRed = Color(0xFFDF2420)
    val DebossMaroon = Color(0xFF4A0E06)

    val OpticalBlack = Color(0xFF000000)

    val OliveCore = Color(0xFF54461D)
    val OliveEdge = Color(0xFF3B3113)
    val OliveRimOuter = Color(0xFF7A6A30)
    val OliveRimHighlight = Color(0xFF9E8C44)
    val OliveBoltEtch = Color(0xFF1D1708)
    val FlashDischargeGold = Color(0xFFFFE082)
    val FlashCooldownCrimson = Color(0xFF9E3121)

    val AssemblySeam = Color(0xFF42280C)
    val ShutterOrange = Color(0xFFF77602)
    val ShutterOrangeTop = Color(0xFFFF8E1A)
    val ShutterOrangeBottom = Color(0xFFE26700)
    val ShutterStrobeWarmGold = Color(0xFFFFCE6B)

    val PlumTrayDark = Color(0xFF2D1C27)
    val PlumTrayInnerShadow = Color(0xFF170D14)
    val PolaroidPaper = Color(0xFFF7F6F3)
}
