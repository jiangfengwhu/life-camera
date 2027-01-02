package com.lifecamera.app.ui.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RuntimeShader
import android.os.Build
import android.provider.Settings
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.shaders.AgslRuntimeGuard
import com.lifecamera.app.ui.accessibility.AccessibilitySemanticsContract
import com.lifecamera.app.ui.accessibility.AppAccessibilityLabelSpec
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.intellij.lang.annotations.Language
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private val DualObsidianBg = Color(0xFF151418)
private val DualObsidianPressed = Color(0xFF0C0B0E)
private val DualAmberLed = Color(0xFFFF9D3B)
private val DualAmberGlow = Color(0xFFFFB866)
private val DualMetalTop = Color(0xFFE8E2D8)
private val DualMetalBottom = Color(0xFF6E6A66)
private val DualCoolSilverRim = Color(0xFFE6ECF7)
private val DualCoolSilverMid = Color(0xFF9AA5B8)
private val DualOpticalInnerSeam = Color(0xFF060609)
private val DualAnodizedGold = Color(0xFFC8AE7E)
private const val DUAL_STAGE2_REDUCED_MOTION_PULSE_ALPHA = 0.78f
private val DualCapsulePillShape = RoundedCornerShape(999.dp)
private val DualCapsuleBarBackgroundBrush = Brush.verticalGradient(
    colors = listOf(
        Color(0xFF1D1E26).copy(alpha = 0.84f),
        Color(0xFF101116).copy(alpha = 0.88f),
    ),
)
private val DualCapsuleBarBorderBrush = Brush.verticalGradient(
    colors = listOf(
        DualCoolSilverRim.copy(alpha = 0.36f),
        DualCoolSilverMid.copy(alpha = 0.12f),
        Color(0xFF0A0A0D).copy(alpha = 0.50f),
    ),
)
private val DualCapsuleSliderBackgroundBrush = Brush.verticalGradient(
    colors = listOf(
        Color(0xFF333642).copy(alpha = 0.92f),
        Color(0xFF21232C).copy(alpha = 0.94f),
    ),
)
private val DualCapsuleSliderBorderBrush = Brush.verticalGradient(
    colors = listOf(
        DualCoolSilverRim.copy(alpha = 0.42f),
        Color.Transparent,
    ),
)
private val DualHintCapsuleBackgroundBrush = Brush.verticalGradient(
    colors = listOf(
        Color(0xFFF7F2E9).copy(alpha = 0.90f),
        Color(0xFFEBE3D5).copy(alpha = 0.86f),
    ),
)
private val DualHintCapsuleBorderBrush = Brush.verticalGradient(
    colors = listOf(
        Color.White.copy(alpha = 0.68f),
        Color(0xFFCBBBA4).copy(alpha = 0.36f),
    ),
)
private val DualHintCapsuleInkColor = Color(0xFF1B1917)

/** 仅用于单测观测组合与绘制/变换帧读值的零开销内部探针；生产环境恒为 null。 */
internal var dualOverlayComposeProbe: ((String) -> Unit)? = null
internal var dualOverlayStageTwoPulseProbe: ((Float) -> Unit)? = null
internal var dualOverlayPipTransformProbe: ((Float, Float, Float) -> Unit)? = null
internal var dualOverlayCapsuleRevealProbe: ((Float) -> Unit)? = null
internal var dualOverlayCapsuleSliderProbe: ((Float) -> Unit)? = null
internal var dualOverlayPipShadowProbe: ((Float, Float) -> Unit)? = null
internal var dualOverlayPipOpticsProbe: ((Float, Float, Float, Float) -> Unit)? = null
internal var dualOverlayPipSwapScaleProbe: ((Float) -> Unit)? = null
internal var dualOverlayPipAgslLensProbe: ((Float, Float, Boolean) -> Unit)? = null
internal var dualOverlayPipHintAlphaProbe: ((Float) -> Unit)? = null

/**
 * 双摄画中画副窗 AGSL 蓝宝石光学镜片单帧 Uniform 规格（纯 Kotlin，零 Android 运行时依赖）：
 * - [highlightAngleDeg]：陀螺仪驱动的蓝宝石高光角（减弱动效或热降级严格锁定 `0f` 度）；
 * - [highlightAngleRad]：高光角弧度值（直接写入 AGSL `uHighlightAngleRad`）；
 * - [glintOriginX] / [glintOriginY]：归一化蓝宝石镀膜反光锚点；
 * - [glintAlpha] / [refractionRimAlpha]：外缘微弧蓝宝石光学反光与折射边缘强度；
 * - [coatingTintPhase]：冷蓝蓝宝石镀膜（`0f`）与二段合拍暖琥珀镀膜（`1f`）平滑混色相位；
 * - [isStaticLocked]：是否处于减弱动效或热降级静态锁定态。
 */
internal data class DualPipAgslLensUniforms(
    val highlightAngleDeg: Float,
    val highlightAngleRad: Float,
    val glintOriginX: Float,
    val glintOriginY: Float,
    val glintAlpha: Float,
    val refractionRimAlpha: Float,
    val coatingTintPhase: Float,
    val isStaticLocked: Boolean,
)

/**
 * 双摄画中画副窗 AGSL 蓝宝石光学镜片纯 Kotlin 契约：
 * - 统一管理 API 33+ AGSL 启用门槛、陀螺仪高光角映射与减弱动效 `0°` 静态锁定；
 * - 全面防御 `NaN` / `Infinity` 与越界输入。
 */
internal object DualPipAgslLensContract {
    const val MIN_AGSL_SDK_INT: Int = AgslRuntimeGuard.MIN_AGSL_SDK_INT
    const val REDUCED_MOTION_HIGHLIGHT_ANGLE_DEG: Float = 0f
    const val MAX_GYRO_HIGHLIGHT_ANGLE_DEG: Float = 36f
    const val MAX_LENS_GLINT_ALPHA: Float = 0.24f
    const val MAX_REFRACTION_RIM_ALPHA: Float = 0.14f
    const val STATIC_GLINT_ORIGIN_X: Float = 0.26f
    const val STATIC_GLINT_ORIGIN_Y: Float = 0.20f

    fun computeLensUniforms(
        gyroTiltX: Float,
        gyroTiltY: Float,
        dragLiftProgress: Float = 0f,
        isCapturingStageTwo: Boolean = false,
        isThermalGuard: Boolean = false,
        isReducedMotion: Boolean = false,
    ): DualPipAgslLensUniforms {
        val staticLocked = isReducedMotion || isThermalGuard
        val safeLift = if (dragLiftProgress.isFinite()) dragLiftProgress.coerceIn(0f, 1f) else 0f
        val safeTiltX = if (staticLocked || !gyroTiltX.isFinite()) 0f else gyroTiltX.coerceIn(-1f, 1f)
        val safeTiltY = if (staticLocked || !gyroTiltY.isFinite()) 0f else gyroTiltY.coerceIn(-1f, 1f)

        val highlightAngleDeg = if (staticLocked) {
            REDUCED_MOTION_HIGHLIGHT_ANGLE_DEG
        } else {
            (safeTiltX * 26f - safeTiltY * 14f)
                .coerceIn(-MAX_GYRO_HIGHLIGHT_ANGLE_DEG, MAX_GYRO_HIGHLIGHT_ANGLE_DEG)
        }
        val highlightAngleRad = (highlightAngleDeg.toDouble() * PI / 180.0).toFloat()

        val glintOriginX = if (staticLocked) {
            STATIC_GLINT_ORIGIN_X
        } else {
            (STATIC_GLINT_ORIGIN_X + safeTiltX * 0.24f).coerceIn(0.14f, 0.86f)
        }
        val glintOriginY = if (staticLocked) {
            STATIC_GLINT_ORIGIN_Y
        } else {
            (STATIC_GLINT_ORIGIN_Y + safeTiltY * 0.20f).coerceIn(0.14f, 0.86f)
        }

        val tiltMag = (hypot(safeTiltX.toDouble(), safeTiltY.toDouble()).toFloat() / 1.4142135f)
            .coerceIn(0f, 1f)
        val baseGlint = if (staticLocked) 0.145f else (0.165f + safeLift * 0.042f + tiltMag * 0.025f)
        val glintAlpha = baseGlint.coerceIn(0f, MAX_LENS_GLINT_ALPHA)

        val baseRefraction = if (staticLocked) 0.088f else (0.102f + safeLift * 0.024f + tiltMag * 0.014f)
        val refractionRimAlpha = baseRefraction.coerceIn(0f, MAX_REFRACTION_RIM_ALPHA)

        val coatingTintPhase = when {
            isCapturingStageTwo -> 0.88f
            staticLocked -> 0.14f
            else -> (0.14f + safeLift * 0.18f + (safeTiltX * 0.5f + 0.5f) * 0.12f).coerceIn(0f, 0.65f)
        }

        return DualPipAgslLensUniforms(
            highlightAngleDeg = highlightAngleDeg,
            highlightAngleRad = highlightAngleRad,
            glintOriginX = glintOriginX,
            glintOriginY = glintOriginY,
            glintAlpha = glintAlpha,
            refractionRimAlpha = refractionRimAlpha,
            coatingTintPhase = coatingTintPhase,
            isStaticLocked = staticLocked,
        )
    }
}

/**
 * 双摄画中画副窗蓝宝石光学镜片轻量 AGSL 着色器（Android 13 / API 33+ 启用，低版本优雅静态光学降级）：
 * - 基于解析圆角矩形距离场，自动适配圆形 / 圆角方窗 / 胶囊五形态无缝微变形；
 * - 中心 70% 完全通透零偏色，仅在外缘微弧叠加蓝宝石光学微折射与陀螺仪联动高光角反光；
 * - 严格遵守零屏幕空间偏导、Premultiplied Alpha 输出与 `0.018` TPDF OLED 防色带抖动。
 */
internal object DualPipSapphireLensShader {
    const val OLED_TPDF_DITHER_AMPLITUDE: Float = AgslRuntimeGuard.OLED_TPDF_DITHER_AMPLITUDE
    const val MIN_AGSL_SDK_INT: Int = AgslRuntimeGuard.MIN_AGSL_SDK_INT

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uCornerRadius;
        uniform float uRimStrokePx;
        uniform float uHighlightAngleRad;
        uniform float uGlintOriginX;
        uniform float uGlintOriginY;
        uniform float uGlintAlpha;
        uniform float uRefractionRimAlpha;
        uniform float uCoatingTintPhase;

        float hash21(float2 p) {
            p = fract(p * float2(127.1, 311.7));
            p += dot(p, p + 34.53);
            return fract(p.x * p.y);
        }

        float tpdfDither(float2 fragCoord) {
            float n1 = hash21(fragCoord + float2(1.7, 9.3));
            float n2 = hash21(fragCoord + float2(17.1, 31.7));
            return (n1 - n2) * 0.018 * 0.25;
        }

        float sdRoundedBox(float2 p, float2 halfSize, float r) {
            float2 q = abs(p) - halfSize + float2(r);
            return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;
            float2 halfSize = res * 0.5;
            float minHalf = min(halfSize.x, halfSize.y);
            float cornerR = clamp(uCornerRadius, 1.0, minHalf);
            float2 p = fragCoord - halfSize;

            float distInner = -sdRoundedBox(p, halfSize, cornerR);
            float insideMask = smoothstep(-0.75, 0.75, distInner);
            if (insideMask < 0.001) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            // 中心 70% 清晰通透区掩码，仅在外缘微弧施展蓝宝石光学微折射与倒角镀膜反光
            float2 centered = (uv - float2(0.5, 0.5)) * 2.0;
            float radialNorm = length(centered) / 1.4142135;
            float rimWidthPx = max(minHalf * 0.22, 6.0);
            float outerArcMask = exp(-max(distInner, 0.0) / rimWidthPx);

            // 陀螺仪高光角方向矢量（uHighlightAngleRad == 0 时严格锁定左上 45 度基准静态光轴）
            float baseAngle = -2.3561945 + uHighlightAngleRad;
            float2 lightDir = float2(cos(baseAngle), sin(baseAngle));
            float2 normalDir = normalize(p + float2(0.0001, -0.0001));
            float directionalCatch = clamp(dot(normalDir, lightDir) * 0.5 + 0.5, 0.0, 1.0);
            float primaryArc = pow(directionalCatch, 3.2);
            float counterArc = pow(1.0 - directionalCatch, 4.0) * 0.36;

            // 1. 极细外缘蓝宝石微折射弧光带
            float strokePx = max(uRimStrokePx, 1.0);
            float bevelBand = smoothstep(strokePx * 2.4, 0.0, abs(distInner - strokePx * 1.15));
            float refractionAlpha = outerArcMask * (primaryArc + counterArc) * clamp(uRefractionRimAlpha, 0.0, 0.16);

            // 2. 蓝宝石倒角镀膜掠射高光（随 uGlintOrigin 轻微游动）
            float2 glintOrigin = float2(clamp(uGlintOriginX, 0.12, 0.88), clamp(uGlintOriginY, 0.12, 0.88));
            float glintSweep = exp(-length(uv - glintOrigin) * 2.45);
            float glintAlpha = bevelBand * (0.42 + 0.58 * primaryArc) * (0.45 + 0.55 * glintSweep) * clamp(uGlintAlpha, 0.0, 0.26);

            // 3. 镜片内嵌压边微暗影（增强金属装配层次，绝不污染中心画面）
            float edgeDepthBand = exp(-max(distInner, 0.0) / max(strokePx * 2.1, 2.0));
            float edgeShadowAlpha = edgeDepthBand * 0.22 * smoothstep(0.68, 1.0, radialNorm);
            float dither = tpdfDither(fragCoord);
            float darkAlpha = clamp(edgeShadowAlpha + dither * edgeDepthBand, 0.0, 0.30);
            float3 darkColor = float3(0.014, 0.017, 0.025);

            float tintPhase = clamp(uCoatingTintPhase, 0.0, 1.0);
            float3 coolSapphire = float3(0.76, 0.89, 1.00);
            float3 warmChampagne = float3(1.00, 0.87, 0.68);
            float3 lensColor = mix(coolSapphire, warmChampagne, tintPhase);
            float totalLightAlpha = clamp(refractionAlpha + glintAlpha, 0.0, 0.34);

            // Premultiplied Alpha 合成输出
            float outAlpha = clamp((darkAlpha + totalLightAlpha * (1.0 - darkAlpha)) * insideMask, 0.0, 1.0);
            float3 premulRgb = clamp((darkColor * darkAlpha * (1.0 - totalLightAlpha) + lensColor * totalLightAlpha) * insideMask, 0.0, 1.0);
            return half4(premulRgb, outAlpha);
        }
    """

    fun isAgslSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        AgslRuntimeGuard.isAgslSupported(sdkInt)

    fun createRuntimeShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? =
        AgslRuntimeGuard.createRuntimeShaderOrNull(SOURCE, sdkInt)
}

/**
 * 双摄副窗首次可发现微提示的容器内锚定坐标（纯 Kotlin，单位 px）。
 */
internal data class DualPipHintPlacement(
    val leftPx: Float,
    val topPx: Float,
    val placedBelowPip: Boolean,
)

/**
 * 双摄副窗首次轻量可发现微提示纯 Kotlin 契约：
 * - 统一定义文案、自动收起时长（`2800ms`）与防遮挡安全区避让算法。
 */
internal object DualPipHintContract {
    const val HINT_TEXT: String = "轻点互换 · 双击变形 · 拖拽停靠"
    const val AUTO_DISMISS_DELAY_MS: Long = 2_800L
    const val HINT_GAP_DP: Float = 8f

    fun computeHintPlacement(
        pipLeftPx: Float,
        pipTopPx: Float,
        pipWidthPx: Float,
        pipHeightPx: Float,
        hintWidthPx: Float,
        hintHeightPx: Float,
        containerWidthPx: Float,
        containerHeightPx: Float,
        safeTopPx: Float,
        safeBottomPx: Float,
        safeSidePx: Float,
        gapPx: Float,
    ): DualPipHintPlacement {
        val safeW = if (containerWidthPx.isFinite()) containerWidthPx.coerceAtLeast(1f) else 1f
        val safeH = if (containerHeightPx.isFinite()) containerHeightPx.coerceAtLeast(1f) else 1f
        val hw = if (hintWidthPx.isFinite()) hintWidthPx.coerceAtLeast(0f) else 0f
        val hh = if (hintHeightPx.isFinite()) hintHeightPx.coerceAtLeast(0f) else 0f
        val sSide = if (safeSidePx.isFinite()) safeSidePx.coerceIn(0f, safeW * 0.4f) else 0f
        val sTop = if (safeTopPx.isFinite()) safeTopPx.coerceIn(0f, safeH * 0.4f) else 0f
        val sBottom = if (safeBottomPx.isFinite()) safeBottomPx.coerceIn(0f, safeH * 0.4f) else 0f
        val g = if (gapPx.isFinite()) gapPx.coerceAtLeast(0f) else 0f

        val pLeft = if (pipLeftPx.isFinite()) pipLeftPx else sSide
        val pTop = if (pipTopPx.isFinite()) pipTopPx else sTop
        val pW = if (pipWidthPx.isFinite()) pipWidthPx.coerceAtLeast(0f) else 0f
        val pH = if (pipHeightPx.isFinite()) pipHeightPx.coerceAtLeast(0f) else 0f

        val maxLeft = (safeW - sSide - hw).coerceAtLeast(sSide)
        val idealLeft = pLeft + (pW - hw) * 0.5f
        val clampedLeft = idealLeft.coerceIn(sSide, maxLeft)

        val pipCenterY = pTop + pH * 0.5f
        val preferBelow = pipCenterY <= safeH * 0.5f
        val belowTop = pTop + pH + g
        val aboveTop = pTop - g - hh
        val maxTop = (safeH - sBottom - hh).coerceAtLeast(sTop)

        val (resolvedTop, placedBelow) = if (preferBelow && belowTop <= maxTop) {
            belowTop to true
        } else if (!preferBelow && aboveTop >= sTop) {
            aboveTop to false
        } else if (belowTop <= maxTop) {
            belowTop to true
        } else {
            aboveTop.coerceIn(sTop, maxTop) to false
        }

        return DualPipHintPlacement(
            leftPx = clampedLeft,
            topPx = resolvedTop.coerceIn(sTop, maxTop),
            placedBelowPip = placedBelow,
        )
    }
}

/**
 * 双摄画中画首次可发现微提示轻量持久化（SharedPreferences）：
 * - 首次进入双摄模式时展示一次，交互或 2.8s 后写入标记，后续不再打扰；
 * - 读写包裹 `runCatching` 并使用异步 `apply()`，零主线程阻塞。
 */
internal object DualPipDiscoverabilityHintStore {
    internal const val PREFS_NAME: String = "xiangsu_dual_camera_prefs"
    internal const val KEY_PIP_GESTURE_HINT_SEEN: String = "dual_pip_gesture_hint_seen_v1"

    fun hasSeenHint(context: Context): Boolean =
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_PIP_GESTURE_HINT_SEEN, false)
        }.getOrDefault(false)

    fun markHintSeen(context: Context) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_PIP_GESTURE_HINT_SEEN, true)
                .apply()
        }
    }

    internal fun clearForTests(context: Context) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_PIP_GESTURE_HINT_SEEN)
                .apply()
        }
    }
}

private fun readDualCameraSystemAnimatorDurationScale(context: Context): Float =
    runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE,
        )
    }.getOrDefault(ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE)

/**
 * 统一解析双摄取景层的减弱动效策略：
 * - 显式传入 [isReducedMotionOverride] 时优先采用覆写值；
 * - 否则融合 `tactile?.reducedMotionEnabled == true` 与系统 `Settings.Global.ANIMATOR_DURATION_SCALE`
 *   经 [ReducedMotionAdaptationSpec.resolveMotionPolicy] 解析结果，无权限/异常时安全回退 `1f`。
 */
@Composable
internal fun rememberDualCameraReducedMotion(
    tactile: TactileEngine? = null,
    isReducedMotionOverride: Boolean? = null,
): Boolean {
    if (isReducedMotionOverride != null) return isReducedMotionOverride
    if (tactile?.reducedMotionEnabled == true) return true
    val context = LocalContext.current
    val policy = remember(context) {
        ReducedMotionAdaptationSpec.resolveMotionPolicy(
            readDualCameraSystemAnimatorDurationScale(context),
        )
    }
    return policy.isReducedMotion
}

/**
 * 机械美学双矩形叠窗开关按键（支持 Pro 全屏机身与迷你 Pico Cam 极简微型版）：
 * - 激活时微凹下沉 + 琥珀橙 LED 指示点亮起 + `HapticCue.CLICK`；
 * - 零提示文字，不破坏取景器纯粹感。
 */
@Composable
internal fun DualViewfinderToggleButton(
    enabled: Boolean,
    compact: Boolean = false,
    interactive: Boolean = true,
    tactile: TactileEngine,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pressAnim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val btnSize = if (compact) 28.dp else 34.dp
    val touchTargetSize = maxOf(btnSize, AccessibilitySemanticsContract.MIN_TOUCH_TARGET_DP.dp)
    val cornerDp = if (compact) 8.dp else 10.dp
    val dualSemantic = remember(enabled, compact) {
        AppAccessibilityLabelSpec.cameraDualModeSemantics(enabled = enabled, isProMode = !compact)
    }

    // 外层 >= 48dp 隐形热区包裹精确视觉按键，保持安全区视觉紧凑且零误触
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(touchTargetSize)
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                role = Role.Switch
                contentDescription = dualSemantic.contentDescription
                dualSemantic.stateDescription?.let { stateDescription = it }
                if (interactive) {
                    onClick(label = dualSemantic.clickActionLabel ?: if (enabled) "关闭双摄同框" else "开启双摄同框") {
                        tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK, volume = 0.75f)
                        onToggle()
                        true
                    }
                }
            }
            .pointerInput(interactive, enabled) {
                if (!interactive) return@pointerInput
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            pressAnim.animateTo(1f, spring(dampingRatio = 0.76f, stiffness = 900f))
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            pressAnim.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 620f))
                        }
                        if (released) {
                            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK, volume = 0.75f)
                            onToggle()
                        }
                    },
                )
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(btnSize)
                .graphicsLayer {
                    val p = pressAnim.value.coerceIn(0f, 1f)
                    val activeRecess = if (enabled) 0.03f else 0f
                    val s = 1f - activeRecess - 0.06f * p
                    scaleX = s
                    scaleY = s
                    translationY = (if (enabled) 0.8.dp.toPx() else 0f) + p * 1.2.dp.toPx()
                }
                .clip(RoundedCornerShape(cornerDp))
                .background(if (enabled) DualObsidianPressed.copy(alpha = 0.86f) else DualObsidianBg.copy(alpha = 0.72f))
                .border(
                    width = 0.9.dp,
                    brush = Brush.verticalGradient(
                        colors = if (enabled) {
                            listOf(DualAmberLed.copy(alpha = 0.78f), DualMetalBottom.copy(alpha = 0.65f))
                        } else {
                            listOf(DualMetalTop.copy(alpha = 0.42f), DualMetalBottom.copy(alpha = 0.35f))
                        },
                    ),
                    shape = RoundedCornerShape(cornerDp),
                ),
        ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val stroke = (if (compact) 1.25f else 1.45f).dp.toPx()
            val iconColor = if (enabled) Color(0xFFF6EFE4) else Color(0xFFD4CEC5).copy(alpha = 0.86f)

            // 主取景外框
            val outerLeft = w * 0.22f
            val outerTop = h * 0.24f
            val outerW = w * 0.56f
            val outerH = h * 0.52f
            drawRoundRect(
                color = iconColor,
                topLeft = Offset(outerLeft, outerTop),
                size = Size(outerW, outerH),
                cornerRadius = CornerRadius(2.4.dp.toPx(), 2.4.dp.toPx()),
                style = Stroke(width = stroke),
            )

            // 右上叠窗小矩形（激活时实心暖白，未激活时细描边）
            val pipW = outerW * 0.44f
            val pipH = outerH * 0.48f
            val pipLeft = outerLeft + outerW - pipW - 1.5.dp.toPx()
            val pipTop = outerTop + 1.5.dp.toPx()
            if (enabled) {
                drawRoundRect(
                    color = DualAmberGlow,
                    topLeft = Offset(pipLeft, pipTop),
                    size = Size(pipW, pipH),
                    cornerRadius = CornerRadius(1.4.dp.toPx(), 1.4.dp.toPx()),
                )
            } else {
                drawRoundRect(
                    color = iconColor,
                    topLeft = Offset(pipLeft, pipTop),
                    size = Size(pipW, pipH),
                    cornerRadius = CornerRadius(1.4.dp.toPx(), 1.4.dp.toPx()),
                    style = Stroke(width = stroke * 0.85f),
                )
            }

            // 激活态左上微型琥珀橙 LED 指示点
            if (enabled) {
                val ledCenter = Offset(w * 0.21f, h * 0.21f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(DualAmberLed.copy(alpha = 0.55f), Color.Transparent),
                        center = ledCenter,
                        radius = 4.2.dp.toPx(),
                    ),
                    radius = 4.2.dp.toPx(),
                    center = ledCenter,
                )
                drawCircle(
                    color = DualAmberLed,
                    radius = (if (compact) 1.6f else 2.0f).dp.toPx(),
                    center = ledCenter,
                )
            }
        }
        }
    }
}

/**
 * 副镜头取景内容渲染器（支持并发真双摄 TextureView 与分时暗房微磨砂占位）：
 * - 显式采用 `PreviewView.ImplementationMode.COMPATIBLE`（TextureView）以支持 Compose 异形裁切与弹簧拖拽；
 * - 副摄未就绪或分时降级模式下不再水平镜像主摄画面冒充副摄，改为柔和的「副摄预热中」暗房微磨砂占位，
 *   并配克制微型铭牌 `SYNC · 分时双拍`（仅在足够空间且非 Pico 零文字态展示，配琥珀微 LED 点）；
 * - 两段式合拍第 2 阶段时点亮琥珀呼吸微光边。
 */
@Composable
internal fun DualSecondaryPreviewContent(
    captureMode: DualCaptureMode,
    @Suppress("UNUSED_PARAMETER")
    fallbackBitmap: Bitmap?,
    isCapturingStageTwo: Boolean,
    showSyncLabel: Boolean,
    onSecondaryPreviewReady: (PreviewView) -> Unit,
    modifier: Modifier = Modifier,
    filmRenderEffectProvider: () -> RenderEffect? = { null },
    isReducedMotion: Boolean? = null,
) {
    val composeProbe = dualOverlayComposeProbe
    if (composeProbe != null) {
        SideEffect { composeProbe("dualSecondaryPreview") }
    }
    val resolvedReducedMotion = rememberDualCameraReducedMotion(
        isReducedMotionOverride = isReducedMotion,
    )
    val stageTwoPulseState: State<Float>? = if (isCapturingStageTwo && !resolvedReducedMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "dual_stage2_breath")
        infiniteTransition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 420, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "dual_stage2_pulse",
        )
    } else {
        null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                renderEffect = filmRenderEffectProvider()
            }
            .background(Color(0xFF0E0E12)),
    ) {
        if (captureMode == DualCaptureMode.HARDWARE_CONCURRENT) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        isClickable = false
                        isFocusable = false
                        setOnTouchListener { _, _ -> false }
                        onSecondaryPreviewReady(this)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            // 仍挂载隐藏/就绪的 COMPATIBLE PreviewView 以便热切换或硬件重绑时立刻可用
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        isClickable = false
                        isFocusable = false
                        setOnTouchListener { _, _ -> false }
                        onSecondaryPreviewReady(this)
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0f },
            )

            // 柔和「副摄预热中」暗房微磨砂占位（彻底移除主摄水平镜像假画面）
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF232630),
                            Color(0xFF15171E),
                            Color(0xFF0B0C10),
                        ),
                        center = Offset(size.width * 0.48f, size.height * 0.38f),
                        radius = size.maxDimension * 0.78f,
                    ),
                )
                // 暗房微磨砂对角漫射柔雾层
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            DualCoolSilverRim.copy(alpha = 0.06f),
                            Color.Transparent,
                            Color(0xFF08090D).copy(alpha = 0.24f),
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height),
                    ),
                )
                val cx = size.width * 0.5f
                val cy = size.height * 0.41f
                val r = size.minDimension * 0.17f
                drawCircle(
                    color = DualCoolSilverRim.copy(alpha = 0.18f),
                    radius = r,
                    center = Offset(cx, cy),
                    style = Stroke(width = 0.9.dp.toPx()),
                )
                drawCircle(
                    color = DualCoolSilverRim.copy(alpha = 0.09f),
                    radius = r * 1.48f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 0.6.dp.toPx()),
                )
                drawCircle(
                    color = DualAmberLed.copy(alpha = 0.62f),
                    radius = 2.2.dp.toPx(),
                    center = Offset(cx, cy),
                )
            }

            Text(
                text = "副摄预热中",
                color = Color(0xFFEBE5DC).copy(alpha = 0.74f),
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.Medium,
                fontSize = 8.5.sp,
                letterSpacing = 0.5.sp,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(top = 28.dp),
            )

            // 极克制微型机械铭牌 `SYNC · 分时双拍`（配琥珀微 LED 点；Pico 极简模式下仅保留微 LED 点）
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp, start = 4.dp, end = 4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF09090C).copy(alpha = 0.68f))
                    .padding(horizontal = if (showSyncLabel) 6.dp else 4.dp, vertical = 2.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(4.5.dp)
                        .clip(CircleShape)
                        .drawBehind {
                            if (isCapturingStageTwo) {
                                val pulseAlpha = stageTwoPulseState?.value ?: DUAL_STAGE2_REDUCED_MOTION_PULSE_ALPHA
                                drawCircle(color = DualAmberGlow.copy(alpha = pulseAlpha))
                            } else {
                                drawCircle(color = DualAmberLed)
                            }
                        },
                )
                if (showSyncLabel) {
                    Text(
                        text = "SYNC · 分时双拍",
                        color = Color(0xFFEBE5DC).copy(alpha = 0.88f),
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        fontSize = 7.5.sp,
                        letterSpacing = 0.4.sp,
                        maxLines = 1,
                    )
                }
            }
        }

        // 两段式合拍第 2 阶段琥珀呼吸微光（减弱动效时停用无限帧唤醒并静态绘制 0.78f 柔和琥珀高亮）
        if (isCapturingStageTwo) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val pulseAlpha = stageTwoPulseState?.value ?: DUAL_STAGE2_REDUCED_MOTION_PULSE_ALPHA
                        dualOverlayStageTwoPulseProbe?.invoke(pulseAlpha)
                        drawRect(color = DualAmberLed.copy(alpha = 0.16f * pulseAlpha))
                    },
            )
        }
    }
}

/**
 * 可自由拖拽 + 四角安全区弹簧磁吸的 PiP 副取景窗：
 * - 支持 `CIRCLE` / `SQUIRCLE` / `CAPSULE` 异形裁切与 `1.5.dp` CNC 金属细边 + 柔和景深阴影；
 * - 轻点一键互换主副画面，双击循环切换 5 种取景框形状；
 * - 拖起时微放大 `1.04f` + 阴影加深，松手按速度预测落点并以弹簧（`0.72f / 380f`）吸附至四角安全区并触发 `HapticCue.TICK`。
 */
@Composable
internal fun DualSecondaryPipWindow(
    shape: DualLayoutShape,
    anchor: PipAnchor,
    captureMode: DualCaptureMode,
    fallbackBitmap: Bitmap?,
    isCapturingStageTwo: Boolean,
    swapGeneration: Int,
    showSyncLabel: Boolean,
    containerWidthPx: Float,
    containerHeightPx: Float,
    safeTopPx: Float,
    safeBottomPx: Float,
    safeSidePx: Float,
    tactile: TactileEngine,
    onSecondaryPreviewReady: (PreviewView) -> Unit,
    onSwapPrimarySecondary: () -> Unit,
    onCycleLayoutShape: () -> Unit,
    onAnchorCommitted: (PipAnchor) -> Unit,
    onPipBoundsInRootChanged: (Rect) -> Unit,
    modifier: Modifier = Modifier,
    aspectRatio: CameraAspectRatio = CameraAspectRatioContract.DEFAULT_PRO_RATIO,
    filmRenderEffectProvider: () -> RenderEffect? = { null },
    gyroTiltXProvider: () -> Float = { 0f },
    gyroTiltYProvider: () -> Float = { 0f },
    renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    isReducedMotion: Boolean? = null,
    showFirstUseHintOverride: Boolean? = null,
) {
    val composeProbe = dualOverlayComposeProbe
    if (composeProbe != null) {
        SideEffect { composeProbe("dualSecondaryPipWindow") }
    }
    val resolvedReducedMotion = rememberDualCameraReducedMotion(
        tactile = tactile,
        isReducedMotionOverride = isReducedMotion,
    )
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val lensShader = remember { DualPipSapphireLensShader.createRuntimeShaderOrNull() }
    val lensShaderBrush = remember(lensShader) { lensShader?.let(::ShaderBrush) }
    val hintState = remember(context, showFirstUseHintOverride) {
        DualPipDiscoverabilityHintState(
            initiallyVisible = showFirstUseHintOverride ?: !DualPipDiscoverabilityHintStore.hasSeenHint(context),
        )
    }
    val currentCorner = PipCorner.fromPipAnchor(anchor)
    val containerAspectRatio = containerWidthPx.coerceAtLeast(1f) / containerHeightPx.coerceAtLeast(1f)
    val targetGeometry = remember(shape, containerAspectRatio) {
        DualPipPhysicsContract.resolveShapeGeometry(
            shape = shape,
            containerAspectRatio = containerAspectRatio,
        )
    }

    val framingBounds = remember(
        shape,
        currentCorner,
        aspectRatio,
        containerWidthPx,
        containerHeightPx,
        safeTopPx,
        safeBottomPx,
        safeSidePx,
    ) {
        CameraOpticalFramingCraftContract.computePipBoundsForAspectRatio(
            viewfinderWidthPx = containerWidthPx,
            viewfinderHeightPx = containerHeightPx,
            pipCorner = currentCorner,
            pipShape = shape,
            safeStartPx = safeSidePx,
            safeEndPx = safeSidePx,
            safeTopPx = safeTopPx,
            safeBottomPx = safeBottomPx,
        )
    }
    val targetRect = framingBounds.safeRect
    val pipBounds = remember(
        containerWidthPx,
        containerHeightPx,
        targetRect.width,
        targetRect.height,
        framingBounds.bounds,
        safeTopPx,
        safeBottomPx,
        safeSidePx,
    ) {
        val effSide = safeSidePx.coerceAtMost(containerWidthPx * 0.35f)
        val effTop = safeTopPx.coerceAtMost(containerHeightPx * 0.35f)
        val effBottom = safeBottomPx.coerceAtMost(containerHeightPx * 0.35f)
        DualPipPhysicsContract.computePipBounds(
            containerWidthPx = containerWidthPx,
            containerHeightPx = containerHeightPx,
            pipWidthPx = targetRect.width,
            pipHeightPx = targetRect.height,
            safeStartPx = effSide,
            safeEndPx = effSide,
            safeTopPx = effTop,
            safeBottomPx = effBottom,
        )
    }
    val (targetX, targetY) = remember(currentCorner, pipBounds) {
        DualPipPhysicsContract.computeCornerPosition(currentCorner, pipBounds)
    }

    val latestPipBounds by rememberUpdatedState(pipBounds)
    val latestTargetX by rememberUpdatedState(targetX)
    val latestTargetY by rememberUpdatedState(targetY)
    val latestReducedMotion by rememberUpdatedState(resolvedReducedMotion)

    val offsetX = remember { Animatable(targetX) }
    val offsetY = remember { Animatable(targetY) }
    val swapProgressAnim = remember { Animatable(1f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragVelocityPxPerSec by remember { mutableFloatStateOf(0f) }
    var targetElevationScale by remember { mutableFloatStateOf(DualPipPhysicsContract.REST_ELEVATION_SCALE) }
    var targetTiltXDeg by remember { mutableFloatStateOf(0f) }
    var targetTiltYDeg by remember { mutableFloatStateOf(0f) }

    // 5 形态连续微变形弹簧插值（宽、高、圆角归一化系数升级为 State<Float> 延迟读取，减弱动效切换 snap()，零 fadeIn/fadeOut/Crossfade）
    val animatedWidthPxState: State<Float> = animateFloatAsState(
        targetValue = targetRect.width,
        animationSpec = if (resolvedReducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = DualPipPhysicsContract.MORPH_SPRING_DAMPING_RATIO,
                stiffness = DualPipPhysicsContract.MORPH_SPRING_STIFFNESS,
            )
        },
        label = "pip_morph_width",
    )
    val animatedHeightPxState: State<Float> = animateFloatAsState(
        targetValue = targetRect.height,
        animationSpec = if (resolvedReducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = DualPipPhysicsContract.MORPH_SPRING_DAMPING_RATIO,
                stiffness = DualPipPhysicsContract.MORPH_SPRING_STIFFNESS,
            )
        },
        label = "pip_morph_height",
    )
    val animatedCornerFractionState: State<Float> = animateFloatAsState(
        targetValue = targetGeometry.cornerRadiusFraction,
        animationSpec = if (resolvedReducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = DualPipPhysicsContract.MORPH_SPRING_DAMPING_RATIO,
                stiffness = DualPipPhysicsContract.MORPH_SPRING_STIFFNESS,
            )
        },
        label = "pip_morph_corner",
    )

    val dragScaleState: State<Float> = animateFloatAsState(
        targetValue = targetElevationScale,
        animationSpec = if (resolvedReducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = DualPipPhysicsContract.SNAP_SPRING_DAMPING_RATIO,
                stiffness = DualPipPhysicsContract.SNAP_SPRING_STIFFNESS,
            )
        },
        label = "pip_drag_scale",
    )
    val animatedTiltXDegState: State<Float> = animateFloatAsState(
        targetValue = targetTiltXDeg,
        animationSpec = if (resolvedReducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = 0.78f,
                stiffness = 520f,
            )
        },
        label = "pip_drag_tilt_x",
    )
    val animatedTiltYDegState: State<Float> = animateFloatAsState(
        targetValue = targetTiltYDeg,
        animationSpec = if (resolvedReducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = 0.78f,
                stiffness = 520f,
            )
        },
        label = "pip_drag_tilt_y",
    )
    val dragLiftProgressState: State<Float> = animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = if (resolvedReducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = DualPipPhysicsContract.SNAP_SPRING_DAMPING_RATIO,
                stiffness = DualPipPhysicsContract.SNAP_SPRING_STIFFNESS,
            )
        },
        label = "pip_drag_lift",
    )

    // 锚点、形态、画幅比例或容器尺寸变化时先将越界偏移安全钳位，再以临界欠阻尼物理弹簧平滑落位（减弱动效下直接 snapTo 瞬时落位）
    LaunchedEffect(targetX, targetY, pipBounds, aspectRatio) {
        if (!isDragging) {
            val (clampedX, clampedY) = CameraOpticalFramingCraftContract.clampPipOffsetForNewAspect(
                currentOffsetX = offsetX.value,
                currentOffsetY = offsetY.value,
                newBounds = pipBounds,
            )
            if (latestReducedMotion) {
                offsetX.snapTo(targetX)
                offsetY.snapTo(targetY)
            } else {
                if (clampedX != offsetX.value) {
                    offsetX.snapTo(clampedX)
                }
                if (clampedY != offsetY.value) {
                    offsetY.snapTo(clampedY)
                }
                launch {
                    offsetX.animateTo(
                        targetX,
                        spring(
                            dampingRatio = DualPipPhysicsContract.SNAP_SPRING_DAMPING_RATIO,
                            stiffness = DualPipPhysicsContract.SNAP_SPRING_STIFFNESS,
                        ),
                    )
                }
                launch {
                    offsetY.animateTo(
                        targetY,
                        spring(
                            dampingRatio = DualPipPhysicsContract.SNAP_SPRING_DAMPING_RATIO,
                            stiffness = DualPipPhysicsContract.SNAP_SPRING_STIFFNESS,
                        ),
                    )
                }
            }
        }
    }

    // 主副互换时触发物理弹簧呼吸回弹（dampingRatio = 0.78f, stiffness = 420f，零淡入淡出；减弱动效下直接 snapTo(1f) 无过冲）
    LaunchedEffect(swapGeneration) {
        if (swapGeneration > 0) {
            if (latestReducedMotion) {
                swapProgressAnim.snapTo(1f)
            } else {
                swapProgressAnim.snapTo(0f)
                swapProgressAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = DualCameraContract.SWAP_SPRING_DAMPING,
                        stiffness = DualCameraContract.SWAP_SPRING_STIFFNESS,
                    ),
                )
            }
        }
    }

    val isThermalGuard = renderTier == CraftRenderTier.THERMAL_GUARD

    Box(
        modifier = modifier
            .offset { IntOffset(offsetX.value.roundToInt(), offsetY.value.roundToInt()) }
            .minimumInteractiveComponentSize()
            .layout { measurable, constraints ->
                val rawWidthDp = animatedWidthPxState.value.coerceAtLeast(1f).toDp().value
                val rawHeightDp = animatedHeightPxState.value.coerceAtLeast(1f).toDp().value
                val targetWidthPx = DualCameraOpticalBezelContract.resolvePipTouchTargetSizeDp(rawWidthDp)
                    .dp.roundToPx()
                    .coerceIn(constraints.minWidth, constraints.maxWidth)
                val targetHeightPx = DualCameraOpticalBezelContract.resolvePipTouchTargetSizeDp(rawHeightDp)
                    .dp.roundToPx()
                    .coerceIn(constraints.minHeight, constraints.maxHeight)
                val placeable = measurable.measure(
                    Constraints.fixed(width = targetWidthPx, height = targetHeightPx),
                )
                layout(placeable.width, placeable.height) {
                    placeable.placeRelative(0, 0)
                }
            }
            .onGloballyPositioned { coords ->
                onPipBoundsInRootChanged(coords.boundsInRoot())
            }
            // 统一合成层变换 + 单层柔和硬件阴影（静止 6dp -> 拖拽 14dp）+ 动态圆角裁切，60fps 零重组
            .graphicsLayer {
                val swapSpec = DualSplitScreenCraftContract.evaluateSwapAnimation(swapProgressAnim.value)
                val dragScale = dragScaleState.value
                val tiltXDeg = animatedTiltXDegState.value
                val tiltYDeg = animatedTiltYDegState.value
                val lift = dragLiftProgressState.value.coerceIn(0f, 1f)
                val cornerFraction = animatedCornerFractionState.value.coerceAtLeast(0f)
                val cornerRadiusPx = (min(animatedWidthPxState.value, animatedHeightPxState.value) * cornerFraction)
                    .coerceAtLeast(0f)
                val s = dragScale * swapSpec.scaleDip
                scaleX = s
                scaleY = s
                rotationX = tiltXDeg
                rotationY = tiltYDeg
                cameraDistance = 12f * density.density
                val elevationPx = (6f + 8f * lift).dp.toPx()
                shadowElevation = elevationPx
                ambientShadowColor = Color.Black.copy(alpha = 0.36f + 0.08f * lift)
                spotShadowColor = Color.Black.copy(alpha = 0.40f + 0.08f * lift)
                this.shape = RoundedCornerShape(size = cornerRadiusPx)
                clip = true
                dualOverlayPipTransformProbe?.invoke(dragScale, tiltXDeg, tiltYDeg)
                dualOverlayPipShadowProbe?.invoke(elevationPx, lift)
                dualOverlayPipSwapScaleProbe?.invoke(swapSpec.scaleDip)
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = DualPipPhysicsContract.buildPipAccessibilityDescription(
                    corner = currentCorner,
                    shape = shape,
                )
                stateDescription = currentCorner.chineseLabel
                onClick(label = "互换主副镜头") {
                    hintState.dismiss(context)
                    tactile.playKnurledWheelTick(0.52f)
                    onSwapPrimarySecondary()
                    true
                }
            }
            .pointerInput(shape, containerWidthPx, containerHeightPx, safeTopPx, safeBottomPx, safeSidePx) {
                detectTapGestures(
                    onTap = {
                        hintState.dismiss(context)
                        tactile.playKnurledWheelTick(0.52f)
                        onSwapPrimarySecondary()
                    },
                    onDoubleTap = {
                        hintState.dismiss(context)
                        tactile.playKnurledWheelTick(0.68f)
                        onCycleLayoutShape()
                    },
                )
            }
            .pointerInput(shape, containerWidthPx, containerHeightPx, safeTopPx, safeBottomPx, safeSidePx) {
                val velocityTracker = VelocityTracker()
                var dragOriginX = 0f
                var dragOriginY = 0f
                var cumulativeDragX = 0f
                var cumulativeDragY = 0f
                detectDragGestures(
                    onDragStart = {
                        hintState.dismiss(context)
                        isDragging = true
                        dragVelocityPxPerSec = 0f
                        dragOriginX = offsetX.value
                        dragOriginY = offsetY.value
                        cumulativeDragX = 0f
                        cumulativeDragY = 0f
                        velocityTracker.resetTracking()
                        val startFeedback = DualPipPhysicsContract.computeDragFeedback(
                            rawX = dragOriginX,
                            rawY = dragOriginY,
                            velocityXPxPerSec = 0f,
                            velocityYPxPerSec = 0f,
                            bounds = latestPipBounds,
                            isDragging = true,
                        )
                        targetElevationScale = startFeedback.elevationScale
                        targetTiltXDeg = startFeedback.tiltXDeg
                        targetTiltYDeg = startFeedback.tiltYDeg
                        tactile.haptic(HapticCue.TICK)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        cumulativeDragX += dragAmount.x
                        cumulativeDragY += dragAmount.y
                        val containerSpaceX = dragOriginX + cumulativeDragX
                        val containerSpaceY = dragOriginY + cumulativeDragY
                        velocityTracker.addPosition(
                            change.uptimeMillis,
                            Offset(containerSpaceX, containerSpaceY),
                        )
                        val vel = velocityTracker.calculateVelocity()
                        dragVelocityPxPerSec = hypot(vel.x.toDouble(), vel.y.toDouble()).toFloat()
                        val feedback = DualPipPhysicsContract.computeDragFeedback(
                            rawX = containerSpaceX,
                            rawY = containerSpaceY,
                            velocityXPxPerSec = vel.x,
                            velocityYPxPerSec = vel.y,
                            bounds = latestPipBounds,
                            isDragging = true,
                        )
                        targetElevationScale = feedback.elevationScale
                        targetTiltXDeg = feedback.tiltXDeg
                        targetTiltYDeg = feedback.tiltYDeg
                        scope.launch {
                            offsetX.snapTo(feedback.xPx)
                            offsetY.snapTo(feedback.yPx)
                        }
                    },
                    onDragEnd = {
                        isDragging = false
                        dragVelocityPxPerSec = 0f
                        val bounds = latestPipBounds
                        val vel = velocityTracker.calculateVelocity()
                        val releaseFeedback = DualPipPhysicsContract.computeDragFeedback(
                            rawX = offsetX.value,
                            rawY = offsetY.value,
                            velocityXPxPerSec = vel.x,
                            velocityYPxPerSec = vel.y,
                            bounds = bounds,
                            isDragging = false,
                        )
                        targetElevationScale = releaseFeedback.elevationScale
                        targetTiltXDeg = releaseFeedback.tiltXDeg
                        targetTiltYDeg = releaseFeedback.tiltYDeg

                        val snapSpec = DualCameraSeamlessHandoffAndCompositeContract.computeSafePipSnapTarget(
                            containerWidthPx = containerWidthPx,
                            containerHeightPx = containerHeightPx,
                            pipWidthPx = targetRect.width,
                            pipHeightPx = targetRect.height,
                            currentXPx = offsetX.value,
                            currentYPx = offsetY.value,
                            velocityXPxPerSec = vel.x,
                            velocityYPxPerSec = vel.y,
                            topHudExclusionPx = safeTopPx,
                            bottomControlExclusionPx = safeBottomPx,
                            sideMarginPx = safeSidePx,
                        )
                        val predictedCorner = DualPipPhysicsContract.predictSnapCorner(
                            currentX = offsetX.value,
                            currentY = offsetY.value,
                            velocityXPxPerSec = snapSpec.clampedVelocityXPxPerSec,
                            velocityYPxPerSec = snapSpec.clampedVelocityYPxPerSec,
                            bounds = snapSpec.safeBounds,
                        )
                        val (snapX, snapY) = DualPipPhysicsContract.computeCornerPosition(
                            corner = predictedCorner,
                            bounds = snapSpec.safeBounds,
                        )
                        val clampedVx = snapSpec.clampedVelocityXPxPerSec
                        val clampedVy = snapSpec.clampedVelocityYPxPerSec
                        onAnchorCommitted(predictedCorner.toPipAnchor())
                        tactile.playMagneticCornerSnap()
                        scope.launch {
                            if (latestReducedMotion) {
                                offsetX.snapTo(snapX)
                                offsetY.snapTo(snapY)
                            } else {
                                launch {
                                    offsetX.animateTo(
                                        targetValue = snapX,
                                        animationSpec = spring(
                                            dampingRatio = DualPipPhysicsContract.SNAP_SPRING_DAMPING_RATIO,
                                            stiffness = DualPipPhysicsContract.SNAP_SPRING_STIFFNESS,
                                        ),
                                        initialVelocity = clampedVx * 0.35f,
                                    )
                                }
                                launch {
                                    offsetY.animateTo(
                                        targetValue = snapY,
                                        animationSpec = spring(
                                            dampingRatio = DualPipPhysicsContract.SNAP_SPRING_DAMPING_RATIO,
                                            stiffness = DualPipPhysicsContract.SNAP_SPRING_STIFFNESS,
                                        ),
                                        initialVelocity = clampedVy * 0.35f,
                                    )
                                }
                            }
                        }
                    },
                    onDragCancel = {
                        isDragging = false
                        dragVelocityPxPerSec = 0f
                        targetElevationScale = DualPipPhysicsContract.REST_ELEVATION_SCALE
                        targetTiltXDeg = 0f
                        targetTiltYDeg = 0f
                        scope.launch {
                            if (latestReducedMotion) {
                                offsetX.snapTo(latestTargetX)
                                offsetY.snapTo(latestTargetY)
                            } else {
                                launch {
                                    offsetX.animateTo(
                                        targetValue = latestTargetX,
                                        animationSpec = spring(
                                            dampingRatio = DualPipPhysicsContract.SNAP_SPRING_DAMPING_RATIO,
                                            stiffness = DualPipPhysicsContract.SNAP_SPRING_STIFFNESS,
                                        ),
                                    )
                                }
                                launch {
                                    offsetY.animateTo(
                                        targetValue = latestTargetY,
                                        animationSpec = spring(
                                            dampingRatio = DualPipPhysicsContract.SNAP_SPRING_DAMPING_RATIO,
                                            stiffness = DualPipPhysicsContract.SNAP_SPRING_STIFFNESS,
                                        ),
                                    )
                                }
                            }
                        }
                    },
                )
            },
    ) {
        DualSecondaryPreviewContent(
            captureMode = captureMode,
            fallbackBitmap = fallbackBitmap,
            isCapturingStageTwo = isCapturingStageTwo,
            showSyncLabel = showSyncLabel && shape != DualLayoutShape.CAPSULE,
            onSecondaryPreviewReady = onSecondaryPreviewReady,
            filmRenderEffectProvider = filmRenderEffectProvider,
            isReducedMotion = resolvedReducedMotion,
        )

        // drawWithCache 零每帧分配绘制：光学镜面掠射微光（<= 0.07f）+ 内层深暗装配缝 + 外层阳极钛灰 CNC 微倒角框
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val outerStrokePx = DualCameraContract.PIP_OUTER_RIM_DP.dp.toPx()
                    val innerStrokePx = DualCameraContract.PIP_INNER_SEAM_DP.dp.toPx()
                    val outerStroke = Stroke(width = outerStrokePx)
                    val innerStroke = Stroke(width = innerStrokePx)
                    val innerSeamColor = DualOpticalInnerSeam.copy(alpha = 0.90f)
                    val sheenBrush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color(DualCameraOpticalBezelContract.TITANIUM_BEZEL_HIGHLIGHT_HEX),
                            0.24f to Color(DualCameraOpticalBezelContract.TITANIUM_BEZEL_HIGHLIGHT_HEX).copy(alpha = 0.35f),
                            0.46f to Color.Transparent,
                            1.00f to Color.Transparent,
                        ),
                    )
                    val sapphireFallbackRimStroke = Stroke(width = 2.0.dp.toPx())
                    val sapphireFallbackRimBrush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.00f to Color(0xFFC2E2FF).copy(alpha = 0.56f),
                            0.28f to Color(0xFF8CC4FF).copy(alpha = 0.18f),
                            0.62f to Color.Transparent,
                            1.00f to Color(0xFFBFD9FF).copy(alpha = 0.30f),
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height),
                    )
                    val titaniumBezelBrush = Brush.linearGradient(
                        colors = listOf(
                            Color(DualCameraOpticalBezelContract.TITANIUM_BEZEL_HIGHLIGHT_HEX),
                            Color(DualCameraOpticalBezelContract.TITANIUM_BEZEL_MID_HEX).copy(alpha = 0.62f),
                            Color(DualCameraOpticalBezelContract.TITANIUM_BEZEL_DEEP_HEX).copy(alpha = 0.78f),
                            Color(DualCameraOpticalBezelContract.TITANIUM_BEZEL_MID_HEX).copy(alpha = 0.58f),
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height),
                    )
                    val stageTwoBezelBrush = Brush.linearGradient(
                        colors = listOf(DualAmberGlow, DualAmberLed, DualCoolSilverRim),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height),
                    )
                    val outerInset = outerStrokePx * 0.5f
                    val innerInset = outerStrokePx + innerStrokePx * 0.5f
                    val innerTopLeft = Offset(innerInset, innerInset)
                    val innerSize = Size(
                        (size.width - innerInset * 2f).coerceAtLeast(1f),
                        (size.height - innerInset * 2f).coerceAtLeast(1f),
                    )
                    val outerTopLeft = Offset(outerInset, outerInset)
                    val outerSize = Size(
                        (size.width - outerInset * 2f).coerceAtLeast(1f),
                        (size.height - outerInset * 2f).coerceAtLeast(1f),
                    )
                    onDrawWithContent {
                        drawContent()
                        val effectiveGyroTiltX = if (latestReducedMotion) 0f else gyroTiltXProvider()
                        val effectiveGyroTiltY = if (latestReducedMotion) 0f else gyroTiltYProvider()
                        val lift = dragLiftProgressState.value.coerceIn(0f, 1f)
                        val optics = DualCameraOpticalBezelContract.computePipFloatingOpticsSpec(
                            isDragging = isDragging,
                            velocityPxPerSec = dragVelocityPxPerSec,
                            gyroTiltX = effectiveGyroTiltX,
                            gyroTiltY = effectiveGyroTiltY,
                            isThermalGuard = isThermalGuard,
                            dragLiftProgress = lift,
                        )
                        dualOverlayPipOpticsProbe?.invoke(
                            optics.opticalGrazingSheenAlpha,
                            optics.sheenCenterOffsetX,
                            optics.sheenCenterOffsetY,
                            optics.bezelHighlightAlpha,
                        )
                        val cornerPx = (min(animatedWidthPxState.value, animatedHeightPxState.value) * animatedCornerFractionState.value)
                            .coerceAtLeast(0f)

                        // 1. AGSL 蓝宝石光学镜片微折射与陀螺仪高光角（API 33+ 启用，低版本优雅静态光学降级；减弱动效锁定 0°）
                        val lensUniforms = DualPipAgslLensContract.computeLensUniforms(
                            gyroTiltX = effectiveGyroTiltX,
                            gyroTiltY = effectiveGyroTiltY,
                            dragLiftProgress = lift,
                            isCapturingStageTwo = isCapturingStageTwo,
                            isThermalGuard = isThermalGuard,
                            isReducedMotion = latestReducedMotion,
                        )
                        val canRenderAgsl = lensShader != null &&
                            lensShaderBrush != null &&
                            drawContext.canvas.nativeCanvas.isHardwareAccelerated
                        dualOverlayPipAgslLensProbe?.invoke(
                            lensUniforms.highlightAngleDeg,
                            lensUniforms.glintAlpha,
                            canRenderAgsl,
                        )
                        if (canRenderAgsl) {
                            lensShader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                            lensShader.setFloatUniform("uCornerRadius", cornerPx.coerceAtLeast(1f))
                            lensShader.setFloatUniform("uRimStrokePx", outerStrokePx.coerceAtLeast(1f))
                            lensShader.setFloatUniform("uHighlightAngleRad", lensUniforms.highlightAngleRad)
                            lensShader.setFloatUniform("uGlintOriginX", lensUniforms.glintOriginX)
                            lensShader.setFloatUniform("uGlintOriginY", lensUniforms.glintOriginY)
                            lensShader.setFloatUniform("uGlintAlpha", lensUniforms.glintAlpha)
                            lensShader.setFloatUniform("uRefractionRimAlpha", lensUniforms.refractionRimAlpha)
                            lensShader.setFloatUniform("uCoatingTintPhase", lensUniforms.coatingTintPhase)
                            drawRoundRect(
                                brush = lensShaderBrush,
                                cornerRadius = CornerRadius(cornerPx, cornerPx),
                            )
                        } else {
                            // 低版本（API < 33）或软件画布优雅静态蓝宝石光学降级
                            val fallbackRimCorner = (cornerPx - innerInset).coerceAtLeast(0f)
                            drawRoundRect(
                                brush = sapphireFallbackRimBrush,
                                topLeft = innerTopLeft,
                                size = innerSize,
                                cornerRadius = CornerRadius(fallbackRimCorner, fallbackRimCorner),
                                alpha = (lensUniforms.glintAlpha * 2.2f).coerceIn(0.16f, 0.52f),
                                style = sapphireFallbackRimStroke,
                            )
                            val sheenAlpha = optics.opticalGrazingSheenAlpha.coerceIn(
                                0f,
                                DualCameraOpticalBezelContract.MAX_OPTICAL_GRAZING_SHEEN_ALPHA,
                            )
                            if (sheenAlpha > 0.001f) {
                                withTransform({
                                    translate(
                                        left = optics.sheenCenterOffsetX * size.width * 0.06f,
                                        top = optics.sheenCenterOffsetY * size.height * 0.04f,
                                    )
                                }) {
                                    drawRect(brush = sheenBrush, alpha = sheenAlpha)
                                }
                            }
                        }

                        // 2. 内层 1.0dp 深暗精密装配缝
                        val innerCorner = (cornerPx - innerInset).coerceAtLeast(0f)
                        drawRoundRect(
                            color = innerSeamColor,
                            topLeft = innerTopLeft,
                            size = innerSize,
                            cornerRadius = CornerRadius(innerCorner, innerCorner),
                            style = innerStroke,
                        )

                        // 3. 外层 0.75dp 阳极钛灰 CNC 微倒角高光框
                        val outerCorner = (cornerPx - outerInset).coerceAtLeast(0f)
                        drawRoundRect(
                            brush = if (isCapturingStageTwo) stageTwoBezelBrush else titaniumBezelBrush,
                            topLeft = outerTopLeft,
                            size = outerSize,
                            cornerRadius = CornerRadius(outerCorner, outerCorner),
                            alpha = if (isCapturingStageTwo) 0.96f else optics.bezelHighlightAlpha,
                            style = outerStroke,
                        )
                    }
                },
        )
    }

    // 首次进入双摄模式轻量可发现微提示（独立可组合项解耦，显隐与 2.8s 收起零触发副窗重组）
    DualPipDiscoverabilityHintCapsule(
        hintState = hintState,
        context = context,
        pipLeftProvider = { offsetX.value },
        pipTopProvider = { offsetY.value },
        pipWidthProvider = { animatedWidthPxState.value },
        pipHeightProvider = { animatedHeightPxState.value },
        containerWidthPx = containerWidthPx,
        containerHeightPx = containerHeightPx,
        safeTopPx = safeTopPx,
        safeBottomPx = safeBottomPx,
        safeSidePx = safeSidePx,
        isReducedMotion = resolvedReducedMotion,
    )
}

/**
 * 分屏模式下居中于 1.dp 精密金属倒角隔断条的微凹金属互换圆钮（`⇅` / `⇄`）：
 * - 外层保留 `>= 48.dp` 隐形触控热区，内层 `32.dp` 径向微凹暗黑金属腔底 + `0.5.dp` 上沿冷白高光 + 利落矢量互换箭头；
 * - 互换瞬间由 `DualSplitScreenCraftContract.evaluateSwapAnimation` 驱动顺时针 `0° -> 180°` 物理弹簧旋转与呼吸回弹，联动 `TactileEngine` 机械咔哒声与触觉反馈；
 * - 中文 TalkBack 语义明确播报当前主副画面位置。
 */
@Composable
internal fun DualSplitDividerSwapButton(
    isHorizontalSplit: Boolean,
    tactile: TactileEngine,
    onSwap: () -> Unit,
    modifier: Modifier = Modifier,
    primaryIsBack: Boolean = true,
    swapProgressProvider: () -> Float = { 1f },
    dividerSpec: SplitDividerSpec = DualSplitScreenCraftContract.resolveSplitDividerSpec(
        if (isHorizontalSplit) DualLayoutShape.SPLIT_HORIZONTAL else DualLayoutShape.SPLIT_VERTICAL,
    ),
    gyroTiltXProvider: () -> Float = { 0f },
    gyroTiltYProvider: () -> Float = { 0f },
    renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
) {
    val pressAnim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val isThermalGuard = renderTier == CraftRenderTier.THERMAL_GUARD
    val touchTargetDp = DualCameraOpticalBezelContract.resolvePipTouchTargetSizeDp(
        visualSizeDp = dividerSpec.swapButtonDiameterDp,
    ).dp
    val a11yDescription = DualSplitScreenCraftContract.buildSplitSwapAccessibilityDescription(
        isVerticalSplit = !isHorizontalSplit,
        primaryIsBack = primaryIsBack,
    )
    val a11yState = if (isHorizontalSplit) {
        if (primaryIsBack) "当前左侧为后置主摄" else "当前左侧为前置镜头"
    } else {
        if (primaryIsBack) "当前上方为后置主摄" else "当前上方为前置镜头"
    }

    // 外层 >= 48dp 隐形热区包裹 32dp 精密金属互换圆钮
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(touchTargetDp)
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = a11yDescription
                stateDescription = a11yState
                onClick(label = "互换前后画面") {
                    tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK, volume = 0.62f)
                    onSwap()
                    true
                }
            }
            .pointerInput(isHorizontalSplit, primaryIsBack) {
                detectTapGestures(
                    onPress = {
                        scope.launch { pressAnim.animateTo(1f, spring(dampingRatio = 0.76f, stiffness = 900f)) }
                        val released = tryAwaitRelease()
                        scope.launch { pressAnim.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 620f)) }
                        if (released) {
                            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK, volume = 0.62f)
                            onSwap()
                        }
                    },
                )
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(dividerSpec.swapButtonDiameterDp.dp)
                .graphicsLayer {
                    val p = pressAnim.value.coerceIn(0f, 1f)
                    val swapProgress = swapProgressProvider()
                    val swapSpec = DualSplitScreenCraftContract.evaluateSwapAnimation(swapProgress)
                    val septumSpec = DualCameraOpticalBezelContract.computeSplitSeptumCraftSpec(
                        isPressed = p > 0.01f,
                        pressProgress = p,
                        swapRotationProgress = swapProgress,
                        gyroTiltX = gyroTiltXProvider(),
                        gyroTiltY = gyroTiltYProvider(),
                        isThermalGuard = isThermalGuard,
                    )
                    val s = septumSpec.swapButtonScale * swapSpec.scaleDip
                    scaleX = s
                    scaleY = s
                    rotationZ = swapSpec.rotationDegrees
                }
                .shadow(
                    elevation = dividerSpec.swapButtonElevationDp.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.72f),
                    spotColor = Color.Black.copy(alpha = 0.86f),
                )
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF0A0A0E),
                            Color(0xFF15161B),
                            Color(0xFF22232B),
                        ),
                    ),
                )
                .border(
                    width = 0.5.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            DualCoolSilverRim.copy(alpha = 0.64f),
                            DualAnodizedGold.copy(alpha = 0.28f),
                            Color(0xFF09090C).copy(alpha = 0.85f),
                        ),
                    ),
                    shape = CircleShape,
                ),
        ) {
        val arrowPath1 = remember { Path() }
        val arrowPath2 = remember { Path() }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val cy = h * 0.5f

            // 内凹金属腔底微暗阴影环
            drawCircle(
                color = Color.Black.copy(alpha = 0.45f),
                radius = w * 0.41f,
                center = Offset(cx, cy),
                style = Stroke(width = 0.75.dp.toPx()),
            )
            // 顶部 0.5.dp CNC 金属微倒角掠射高光弧（耦合互换旋转进度微高光）
            val septumSpec = DualCameraOpticalBezelContract.computeSplitSeptumCraftSpec(
                isPressed = pressAnim.value > 0.01f,
                pressProgress = pressAnim.value,
                swapRotationProgress = swapProgressProvider(),
                gyroTiltX = gyroTiltXProvider(),
                gyroTiltY = gyroTiltYProvider(),
                isThermalGuard = isThermalGuard,
            )
            drawArc(
                color = Color(DualCameraOpticalBezelContract.TITANIUM_BEZEL_HIGHLIGHT_HEX)
                    .copy(alpha = septumSpec.swapButtonRimHighlightAlpha),
                startAngle = 215f,
                sweepAngle = 110f,
                useCenter = false,
                topLeft = Offset(1.dp.toPx(), 1.dp.toPx()),
                size = Size(w - 2.dp.toPx(), h - 2.dp.toPx()),
                style = Stroke(width = 0.5.dp.toPx(), cap = StrokeCap.Round),
            )
            if (septumSpec.swapCoupledHighlightAlpha > 0.001f) {
                drawCircle(
                    color = Color(DualCameraOpticalBezelContract.TITANIUM_BEZEL_HIGHLIGHT_HEX)
                        .copy(alpha = septumSpec.swapCoupledHighlightAlpha),
                    radius = w * 0.46f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 0.75.dp.toPx()),
                )
            }

            // 利落精密矢量双向互换箭头
            val arrowColor = Color(0xFFF2ECE2)
            val sw = 1.25.dp.toPx()
            val span = 4.6.dp.toPx()
            val offset = 2.6.dp.toPx()
            val head = 2.2.dp.toPx()
            if (isHorizontalSplit) {
                // 上排向右箭头
                val y1 = cy - offset
                drawLine(arrowColor, Offset(cx - span, y1), Offset(cx + span, y1), sw, StrokeCap.Round)
                arrowPath1.reset()
                arrowPath1.moveTo(cx + span - head, y1 - head)
                arrowPath1.lineTo(cx + span, y1)
                arrowPath1.lineTo(cx + span - head, y1 + head)
                drawPath(arrowPath1, arrowColor, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
                // 下排向左箭头
                val y2 = cy + offset
                drawLine(arrowColor, Offset(cx + span, y2), Offset(cx - span, y2), sw, StrokeCap.Round)
                arrowPath2.reset()
                arrowPath2.moveTo(cx - span + head, y2 - head)
                arrowPath2.lineTo(cx - span, y2)
                arrowPath2.lineTo(cx - span + head, y2 + head)
                drawPath(arrowPath2, arrowColor, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
            } else {
                // 左列向上箭头
                val x1 = cx - offset
                drawLine(arrowColor, Offset(x1, cy + span), Offset(x1, cy - span), sw, StrokeCap.Round)
                arrowPath1.reset()
                arrowPath1.moveTo(x1 - head, cy - span + head)
                arrowPath1.lineTo(x1, cy - span)
                arrowPath1.lineTo(x1 + head, cy - span + head)
                drawPath(arrowPath1, arrowColor, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
                // 右列向下箭头
                val x2 = cx + offset
                drawLine(arrowColor, Offset(x2, cy - span), Offset(x2, cy + span), sw, StrokeCap.Round)
                arrowPath2.reset()
                arrowPath2.moveTo(x2 - head, cy + span - head)
                arrowPath2.lineTo(x2, cy + span)
                arrowPath2.lineTo(x2 + head, cy + span - head)
                drawPath(arrowPath2, arrowColor, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        }
    }
}

/**
 * 首次可发现微提示状态持有者：通过独立 `@Stable` 状态容器隔离，
 * 确保交互收起或 2.8 秒自动收起时绝不触发 `DualSecondaryPipWindow` 重组。
 */
@Stable
private class DualPipDiscoverabilityHintState(
    initiallyVisible: Boolean,
) {
    var visible by mutableStateOf(initiallyVisible)
        private set

    fun dismiss(context: Context?) {
        if (!visible) return
        visible = false
        if (context != null) {
            DualPipDiscoverabilityHintStore.markHintSeen(context)
        }
    }
}

/**
 * 首次进入双摄模式极简暖白半透微胶囊提示：
 * - 锚定在副窗外缘安全区（绝不遮挡副窗与中心取景主体），2.8 秒或任意一次副窗交互后自动收起并持久化标记；
 * - 显隐动效采用 `State<Float>` 延迟读取 + `graphicsLayer` 合成层动画，零组合期委托且减弱动效下使用 `snap()`。
 */
@Composable
private fun DualPipDiscoverabilityHintCapsule(
    hintState: DualPipDiscoverabilityHintState,
    context: Context,
    pipLeftProvider: () -> Float,
    pipTopProvider: () -> Float,
    pipWidthProvider: () -> Float,
    pipHeightProvider: () -> Float,
    containerWidthPx: Float,
    containerHeightPx: Float,
    safeTopPx: Float,
    safeBottomPx: Float,
    safeSidePx: Float,
    isReducedMotion: Boolean,
) {
    val visible = hintState.visible
    LaunchedEffect(hintState) {
        if (hintState.visible) {
            delay(DualPipHintContract.AUTO_DISMISS_DELAY_MS)
            hintState.dismiss(context)
        }
    }

    val revealState: State<Float> = animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (isReducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = 0.82f,
                stiffness = 460f,
            )
        },
        label = "dual_pip_first_use_hint_reveal",
    )
    val latestVisible = rememberUpdatedState(visible)
    val shouldRender by remember {
        derivedStateOf { latestVisible.value || revealState.value > 0.01f }
    }
    if (!shouldRender) return

    val density = LocalDensity.current
    val gapPx = with(density) { DualPipHintContract.HINT_GAP_DP.dp.toPx() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(
                    constraints.copy(minWidth = 0, minHeight = 0),
                )
                val placement = DualPipHintContract.computeHintPlacement(
                    pipLeftPx = pipLeftProvider(),
                    pipTopPx = pipTopProvider(),
                    pipWidthPx = pipWidthProvider(),
                    pipHeightPx = pipHeightProvider(),
                    hintWidthPx = placeable.width.toFloat(),
                    hintHeightPx = placeable.height.toFloat(),
                    containerWidthPx = containerWidthPx,
                    containerHeightPx = containerHeightPx,
                    safeTopPx = safeTopPx,
                    safeBottomPx = safeBottomPx,
                    safeSidePx = safeSidePx,
                    gapPx = gapPx,
                )
                layout(placeable.width, placeable.height) {
                    placeable.placeRelative(
                        x = placement.leftPx.roundToInt(),
                        y = placement.topPx.roundToInt(),
                    )
                }
            }
            .graphicsLayer {
                val reveal = revealState.value.coerceIn(0f, 1f)
                val s = 0.92f + 0.08f * reveal
                scaleX = s
                scaleY = s
                translationY = (1f - reveal) * (-6.dp.toPx())
                alpha = reveal
                shadowElevation = 6.dp.toPx() * reveal
                ambientShadowColor = Color.Black.copy(alpha = 0.28f)
                spotShadowColor = Color.Black.copy(alpha = 0.36f)
                shape = DualCapsulePillShape
                clip = true
                dualOverlayPipHintAlphaProbe?.invoke(reveal)
            }
            .background(DualHintCapsuleBackgroundBrush)
            .border(
                width = 0.75.dp,
                brush = DualHintCapsuleBorderBrush,
                shape = DualCapsulePillShape,
            )
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = DualPipHintContract.HINT_TEXT,
            color = DualHintCapsuleInkColor,
            fontFamily = LifeFonts.TechMono,
            fontWeight = FontWeight.Medium,
            fontSize = 10.sp,
            letterSpacing = 0.2.sp,
            maxLines = 1,
        )
    }
}

/**
 * 双摄 5 形态直选暗黑磨砂玻璃胶囊条（对标 `chrisbanes/haze` 磨砂玻璃层次 + 平滑弹簧位移高亮指示器）：
 * 顺序：圆形 · 超椭圆方窗 · 胶囊 · 上下分屏 · 左右分屏（零设置页，纯弹簧位移缩放无 fadeIn/fadeOut）。
 */
@Composable
internal fun DualLayoutShapeCapsuleBar(
    visible: Boolean,
    selectedShape: DualLayoutShape,
    tactile: TactileEngine,
    onSelectShape: (DualLayoutShape) -> Unit,
    modifier: Modifier = Modifier,
    isReducedMotion: Boolean? = null,
) {
    val composeProbe = dualOverlayComposeProbe
    if (composeProbe != null) {
        SideEffect { composeProbe("dualShapeCapsuleBar") }
    }
    val resolvedReducedMotion = rememberDualCameraReducedMotion(
        tactile = tactile,
        isReducedMotionOverride = isReducedMotion,
    )
    val revealState: State<Float> = animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (resolvedReducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = DualCameraContract.SWAP_SPRING_DAMPING,
                stiffness = DualCameraContract.SWAP_SPRING_STIFFNESS,
            )
        },
        label = "dual_shape_capsule_reveal",
    )
    val latestVisible = rememberUpdatedState(visible)
    val shouldRender by remember {
        derivedStateOf { latestVisible.value || revealState.value > 0.01f }
    }
    if (!shouldRender) return

    val selectedIndex = DualLayoutShape.entries.indexOf(selectedShape).coerceAtLeast(0)
    val animatedSlotIndexState: State<Float> = animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = if (resolvedReducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = 0.76f,
                stiffness = 520f,
            )
        },
        label = "dual_shape_capsule_spring_indicator",
    )

    val density = LocalDensity.current
    val slotSizeDp = 28.dp
    val slotGapDp = 4.dp
    val slotStepPx = with(density) { (slotSizeDp + slotGapDp).toPx() }

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .graphicsLayer {
                val reveal = revealState.value
                val s = 0.86f + 0.14f * reveal
                scaleX = s
                scaleY = s
                translationY = (1f - reveal) * 18.dp.toPx()
                alpha = reveal.coerceIn(0f, 1f)
                dualOverlayCapsuleRevealProbe?.invoke(reveal)
            }
            .shadow(
                elevation = 10.dp,
                shape = DualCapsulePillShape,
                ambientColor = Color.Black.copy(alpha = 0.62f),
                spotColor = Color.Black.copy(alpha = 0.78f),
            )
            .height(36.dp)
            .clip(DualCapsulePillShape)
            // chrisbanes/haze 风格暗黑磨砂玻璃层：深炭黑半透基底 + 自上而下冷银漫射微光
            .background(DualCapsuleBarBackgroundBrush)
            .border(
                width = 0.75.dp,
                brush = DualCapsuleBarBorderBrush,
                shape = DualCapsulePillShape,
            )
            .padding(horizontal = 5.dp),
    ) {
        // 平滑弹簧位移高亮磨砂胶囊指示器（下沉至合成层 translationX，60fps 零重组且零额外布局）
        Box(
            modifier = Modifier
                .graphicsLayer {
                    val tx = animatedSlotIndexState.value * slotStepPx
                    translationX = tx
                    dualOverlayCapsuleSliderProbe?.invoke(tx)
                }
                .size(slotSizeDp)
                .clip(CircleShape)
                .background(DualCapsuleSliderBackgroundBrush)
                .border(
                    width = 0.5.dp,
                    brush = DualCapsuleSliderBorderBrush,
                    shape = CircleShape,
                ),
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(slotGapDp),
        ) {
            for (shape in DualLayoutShape.entries) {
                if (composeProbe != null) {
                    SideEffect { composeProbe("dualShapeCapsuleSlot:${shape.name}") }
                }
                val active = shape == selectedShape
                val shapeLabel = when (shape) {
                    DualLayoutShape.CIRCLE -> "圆形画中画"
                    DualLayoutShape.SQUIRCLE -> "圆角方窗画中画"
                    DualLayoutShape.CAPSULE -> "胶囊画中画"
                    DualLayoutShape.SPLIT_VERTICAL -> "上下分屏"
                    DualLayoutShape.SPLIT_HORIZONTAL -> "左右分屏"
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(slotSizeDp)
                        .clip(CircleShape)
                        .semantics(mergeDescendants = true) {
                            role = Role.RadioButton
                            selected = active
                            contentDescription = AccessibilitySemanticsContract.buildCameraControlDescription(
                                controlName = "双摄形态",
                                stateLabel = shapeLabel,
                                valueLabel = if (active) "当前已选中" else "点击切换",
                            )
                            onClick(label = "切换为$shapeLabel") {
                                tactile.playKnurledWheelTick(0.58f)
                                onSelectShape(shape)
                                true
                            }
                        }
                        .pointerInput(shape) {
                            detectTapGestures {
                                tactile.playKnurledWheelTick(0.58f)
                                onSelectShape(shape)
                            }
                        },
                ) {
                    Canvas(modifier = Modifier.size(15.dp)) {
                        val c = if (active) DualAmberGlow else Color(0xFFD6DCE8).copy(alpha = 0.72f)
                        val sw = (if (active) 1.35f else 1.2f).dp.toPx()
                        val w = size.width
                        val h = size.height
                        when (shape) {
                            DualLayoutShape.CIRCLE -> {
                                drawCircle(color = c, radius = w * 0.39f, style = Stroke(width = sw))
                            }
                            DualLayoutShape.SQUIRCLE -> {
                                drawRoundRect(
                                    color = c,
                                    topLeft = Offset(w * 0.16f, h * 0.10f),
                                    size = Size(w * 0.68f, h * 0.80f),
                                    cornerRadius = CornerRadius(3.4.dp.toPx(), 3.4.dp.toPx()),
                                    style = Stroke(width = sw),
                                )
                            }
                            DualLayoutShape.CAPSULE -> {
                                drawRoundRect(
                                    color = c,
                                    topLeft = Offset(w * 0.28f, h * 0.06f),
                                    size = Size(w * 0.44f, h * 0.88f),
                                    cornerRadius = CornerRadius(w * 0.22f, w * 0.22f),
                                    style = Stroke(width = sw),
                                )
                            }
                            DualLayoutShape.SPLIT_VERTICAL -> {
                                drawRoundRect(
                                    color = c,
                                    topLeft = Offset(w * 0.12f, h * 0.10f),
                                    size = Size(w * 0.76f, h * 0.80f),
                                    cornerRadius = CornerRadius(2.2.dp.toPx(), 2.2.dp.toPx()),
                                    style = Stroke(width = sw),
                                )
                                drawLine(
                                    color = c,
                                    start = Offset(w * 0.15f, h * 0.50f),
                                    end = Offset(w * 0.85f, h * 0.50f),
                                    strokeWidth = sw * 0.92f,
                                    cap = StrokeCap.Round,
                                )
                            }
                            DualLayoutShape.SPLIT_HORIZONTAL -> {
                                drawRoundRect(
                                    color = c,
                                    topLeft = Offset(w * 0.10f, h * 0.14f),
                                    size = Size(w * 0.80f, h * 0.72f),
                                    cornerRadius = CornerRadius(2.2.dp.toPx(), 2.2.dp.toPx()),
                                    style = Stroke(width = sw),
                                )
                                drawLine(
                                    color = c,
                                    start = Offset(w * 0.50f, h * 0.17f),
                                    end = Offset(w * 0.50f, h * 0.83f),
                                    strokeWidth = sw * 0.92f,
                                    cap = StrokeCap.Round,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
