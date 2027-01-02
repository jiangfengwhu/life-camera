package com.lifecamera.app.ui.museum

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.lifecamera.app.R
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PhotoRarity
import com.lifecamera.app.shaders.PhotoDissolveRebuildShader
import com.lifecamera.app.ui.perf.SystemThermalObserver
import com.lifecamera.app.ui.theme.LifeFonts
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * 3D 四面旋转镀铬金属明信片架渲染参数与布局度量（供首页与详情页 1:1 共用）。
 */
internal object PostcardRack3DMetrics {
    /** 默认静止偏航角归正为 0°，呈现中心一点透视下左右对称的 3D 镀铬托篮与侧插明信片。 */
    const val SHOWCASE_BASE_YAW_OFFSET_DEG: Float = 0f

    /** 前景镀铬 U 形挡丝相对明信片高度的比例（轻巧护住下缘，不遮挡照片主体）。 */
    const val FRONT_RETAIN_BAR_HEIGHT_RATIO: Float = 0.18f

    /** 棱柱卡片层密度无关 3D 透视相机距常数（与骨架 cameraDistanceZPx 匹配，避免重复乘以 density 导致扁平化）。 */
    const val FACE_LAYER_CAMERA_DISTANCE: Float = 11.5f

    /** 暖白微米棉纸窄边框色（#F0E8DA）。 */
    val POSTCARD_PAPER_BORDER: Color = Color(0xFFF0E8DA)

    /** 显影期暖米纸底色（#E5D8C3）。 */
    val DEVELOP_WARM_PAPER_BASE: Color = Color(0xFFE5D8C3)

    /** 清晰利落的日光镀铬金属丝材质色（背光暗影 / 拉丝中亮本体 / 纤细镜面高光 / 暗铬焊点微影）。 */
    val CHROME_WIRE_SHADOW: Color = Color(0xFF352D24)
    val CHROME_WIRE_BODY: Color = Color(0xFF9E988E)
    val CHROME_WIRE_HIGHLIGHT: Color = Color(0xFFF4EFE6)
    val CHROME_WIRE_WELD_SHADOW: Color = Color(0xFF2E261E)
    /** 前景镀铬 U 形挡丝压卡接触微影色（暖褐 #2A1E12）、峰值透明度（0.14f）与高度（1.5.dp）。 */
    val FRONT_WIRE_CONTACT_AO_COLOR: Color = Color(0xFF2A1E12)
    const val FRONT_WIRE_CONTACT_AO_ALPHA: Float = 0.14f
    const val FRONT_WIRE_CONTACT_AO_HEIGHT_DP: Float = 1.5f

    /** 镀铬托篮底部左右拐角焊点镜面珠光半径（1.6.dp）与暖白珠光色（#FFFBF2）。 */
    const val BASKET_CORNER_WELD_GLINT_RADIUS_DP: Float = 1.6f
    val CHROME_WELD_PEARL_HIGHLIGHT: Color = Color(0xFFFFFBF2)

    /** 空槽 / 抽卡金属蚀刻槽位序号基础透明度（0.16f）与暖铬蚀刻墨色（#3D342B）。 */
    const val ETCHED_SLOT_INDEX_ALPHA: Float = 0.16f
    val ETCHED_SLOT_INDEX_COLOR: Color = Color(0xFF3D342B)

    /** 3D 书架原位试听态黑胶微章暖琥珀微光色（同源 #D89D58）与 45°/s 匀速慢转角速度。 */
    val VOICE_PREVIEW_AMBER_GLOW: Color = Color(0xFFD89D58)
    const val VOICE_PREVIEW_VINYL_SPIN_DEG_PER_SEC: Float = 45f

    /** 无障碍长按语义文案（原位试听 / 停止原位试听）。 */
    const val A11Y_LONG_PRESS_PLAY_VOICE: String = "原位试听明信片留声"
    const val A11Y_LONG_PRESS_STOP_VOICE: String = "停止原位试听"
    val CHROME_WIRE_SEGMENT_STOPS: List<Color> = listOf(
        Color(0xFF6B655D),
        Color(0xFF9E988E),
        Color(0xFF746E66),
        Color(0xFFB4AEA4),
    )
    val CHROME_CORNER_ROD_STOPS: List<Color> = listOf(
        Color(0xFF9C968E),
        Color(0xFF7A746C),
        Color(0xFFB5AFA6),
        Color(0xFF6E6860),
    )

    /**
     * 计算每层左右独立 U 形前景挡丝兜框的水平区间（中央严格让出主轴间距）：
     * - 左兜框：`[-halfPrismPx + inset, -centerGapPx / 2]`
     * - 右兜框：`[+centerGapPx / 2, +halfPrismPx - inset]`
     */
    fun computeDualPocketHorizontalSpans(
        halfPrismPx: Float,
        pocketInsetPx: Float,
        centerGapPx: Float,
    ): Pair<Pair<Float, Float>, Pair<Float, Float>> {
        val safeHalf = halfPrismPx.coerceAtLeast(1f)
        val halfGap = (centerGapPx * 0.5f).coerceIn(0f, safeHalf * 0.45f)
        val inset = pocketInsetPx.coerceIn(0f, (safeHalf - halfGap) * 0.4f)
        val leftSpan = (-safeHalf + inset) to (-halfGap)
        val rightSpan = halfGap to (safeHalf - inset)
        return leftSpan to rightSpan
    }

    /**
     * 计算单层高度步进与最大纵向滚动像素距离（超过 24 张时支持流畅上下惯性滚动）。
     */
    fun computeMaxScrollOffsetPx(tierCount: Int, tierStepPx: Float): Float {
        if (tierCount <= PostcardRackContract.DEFAULT_TIERS || tierStepPx <= 0f) return 0f
        return (tierCount - PostcardRackContract.DEFAULT_TIERS) * tierStepPx
    }

    /**
     * 计算 3D 旋转明信片槽位的连续兰伯特受光压暗透明度（暖褐阴影色 #5A4632，消除 42° 阶跃跳变）。
     */
    fun computeLambertShadeAlpha(absYawDeg: Float): Float {
        val absYaw = abs(absYawDeg)
        return ((1f - cos(Math.toRadians(absYaw.toDouble())).toFloat().coerceIn(0f, 1f)) * 0.22f)
            .coerceIn(0f, 0.17f)
    }

    /**
     * 计算侧视态（absYaw > 18° 且正面朝外）350gsm 厚卡纸迎光边缘 0.5dp 纸芯切面高光透明度。
     */
    fun computeSidePaperCoreHighlightAlpha(absYawDeg: Float): Float {
        val absYaw = abs(absYawDeg)
        if (absYaw <= 18f) return 0f
        return (0.38f * (absYaw / 90f)).coerceIn(0f, 0.38f)
    }

    /**
     * 计算 3D 镀铬金属丝/立杆随旋转角 `yawDegrees` 动态扫掠的镜面高光渐变中心节点（钳位在 `0.14f..0.86f`）。
     */
    fun computeChromeSpecularHighlightCenter(yawDegrees: Float): Float {
        val phaseShift = sin(Math.toRadians(yawDegrees.toDouble())).toFloat() * 0.16f
        return (0.5f + phaseShift).coerceIn(0.14f, 0.86f)
    }

    /**
     * 计算 3D 书架跨 `45°` 换面中点时的轴心透视纵深呼吸缩放：
     * - `0° / 90°` 严格回正 `1.0f`；
     * - `45°` 换面中点最低 `0.992f`（正负对称且 90° 周期一致）。
     */
    fun computeRackFaceTurnDepthScale(faceLocalAngleDeg: Float): Float {
        if (!faceLocalAngleDeg.isFinite()) return 1f
        val normalizedAngle = abs(faceLocalAngleDeg % 90f)
        val breathSin = sin(Math.toRadians((abs(normalizedAngle) * 2f).toDouble()))
            .toFloat()
            .coerceAtLeast(0f)
        return (1f - 0.008f * breathSin).coerceIn(0.992f, 1f)
    }

    /**
     * 计算 3D 明信片架后排背卡随 `zDepth` 变化的空气透视连续压暗透明度（`0.10f..0.19f`）：
     * - 越靠后（`zDepth -> -1f`）压暗越深（最高 `0.19f`），柔和融入暖阳墙氛围；
     * - 越靠近侧面过渡（`zDepth -> 0f`）压暗越轻（最低 `0.10f`）；
     * - 非有限浮点安全回退至基准 `0.14f`。
     */
    fun computeBackFacingDepthShadeAlpha(zDepth: Float): Float {
        if (!zDepth.isFinite()) return 0.14f
        val backDepthFraction = (-zDepth).coerceIn(0f, 1f)
        return (0.10f + 0.09f * backDepthFraction).coerceIn(0.10f, 0.19f)
    }

    /**
     * 计算前景镀铬 U 形横丝与已入架明信片交界下缘的接触微影起始纵坐标（px）：
     * 严格对齐 `FRONT_RETAIN_BAR_HEIGHT_RATIO`（距卡片底缘 18% 处），非有限或非正高度安全返回 `0f`。
     */
    fun computeFrontWireContactAoTopPx(cardHeightPx: Float): Float {
        if (!cardHeightPx.isFinite() || cardHeightPx <= 0f) return 0f
        return (cardHeightPx * (1f - FRONT_RETAIN_BAR_HEIGHT_RATIO)).coerceIn(0f, cardHeightPx)
    }

    /**
     * 计算 3D 镀铬托篮底部左右拐角焊点镜面珠光透明度，与既有 `yaw` 动态流光（`±0.16f`）平滑联动：
     * - `0°` 时左右拐角保持均衡珠光基准（`0.72f * depthAlpha`）；
     * - 随 `computeChromeSpecularHighlightCenter(yawDegrees)` 在 `±0.16f` 范围内左右扫掠，左右拐角珠光明暗对称联动；
     * - 非有限输入安全回退至 `0.72f`。
     */
    fun computeBasketCornerWeldGlintAlpha(
        yawDegrees: Float,
        isLeftCorner: Boolean,
        depthAlpha: Float = 1f,
    ): Float {
        if (!yawDegrees.isFinite() || !depthAlpha.isFinite()) return 0.72f
        val highlightCenter = computeChromeSpecularHighlightCenter(yawDegrees)
        val yawPhase = highlightCenter - 0.5f
        val directionalBias = if (isLeftCorner) -yawPhase else yawPhase
        val baseGlint = (0.72f + directionalBias * 1.25f).coerceIn(0.46f, 0.94f)
        return (baseGlint * depthAlpha.coerceIn(0f, 1f)).coerceIn(0f, 1f)
    }

    /**
     * 格式化 3D 展架单面空槽 / 抽卡槽位金属蚀刻等宽序号（默认 3×2 槽位为 `01`..`06`，超 3 层继续递增两位零填充）。
     */
    fun formatEtchedSlotIndex(tierIndex: Int, columnIndex: Int): String {
        val safeTier = tierIndex.coerceAtLeast(0)
        val safeCol = columnIndex.coerceIn(0, PostcardRackContract.COLUMNS_PER_SIDE - 1)
        val slotNumber = safeTier * PostcardRackContract.COLUMNS_PER_SIDE + safeCol + 1
        return slotNumber.toString().padStart(2, '0')
    }

    /**
     * 计算原位试听态黑胶微章在 `graphicsLayer { rotationZ }` 阶段的匀速旋转角（`45°/s`，归约至 `[0f, 360f)`）：
     * - 降动效态（`reduceMotion = true`）固定返回 `0f`，保持静态暖琥珀微光不旋转；
     * - 非有限或非正时长安全返回 `0f`。
     */
    fun computeInlineVoiceVinylRotationDeg(
        elapsedSeconds: Float,
        reduceMotion: Boolean = false,
    ): Float {
        if (reduceMotion || !elapsedSeconds.isFinite() || elapsedSeconds <= 0f) return 0f
        return (elapsedSeconds * VOICE_PREVIEW_VINYL_SPIN_DEG_PER_SEC) % 360f
    }
}

/**
 * 3D 书架槽位正面照片 350gsm 压裱内槽纯 Kotlin 工业材质契约（与 R54 详情页正面、R60 3:4 晒图卡同源）：
 * - 四边内槽线宽锁定 `0.65.dp`；
 * - 顶/左暗槽 `#2C1E12 @ 0.16f`，底/右亮边 `#FFFDF8 @ 0.38f`；
 * - 四角像素严格退让不叠暗，保障任意非负有限尺寸下交集面积恒为 `0`。
 */
internal object RackSlotMountBevelSpec {
    const val BEVEL_WIDTH_DP: Float = 0.65f
    const val TOP_LEFT_SHADOW_ARGB: Long = 0xFF2C1E12L
    const val TOP_LEFT_SHADOW_ALPHA: Float = 0.16f
    const val BOTTOM_RIGHT_HIGHLIGHT_ARGB: Long = 0xFFFFFDF8L
    const val BOTTOM_RIGHT_HIGHLIGHT_ALPHA: Float = 0.38f

    internal data class BevelEdgeRect(
        val left: Float,
        val top: Float,
        val width: Float,
        val height: Float,
    ) {
        val right: Float get() = left + width
        val bottom: Float get() = top + height
    }

    internal data class FourEdgeBevelGeometry(
        val top: BevelEdgeRect,
        val left: BevelEdgeRect,
        val bottom: BevelEdgeRect,
        val right: BevelEdgeRect,
    )

    /**
     * 计算四角零重叠的四边微距压裱内槽几何矩形（单位：px）：
     * - 顶边覆盖 `[0, W] × [0, b]`；
     * - 左边退让顶边，覆盖 `[0, b] × [b, H]`；
     * - 底边退让左边，覆盖 `[b, W] × [H - b, H]`；
     * - 右边退让顶边与底边，覆盖 `[W - b, W] × [b, H - b]`。
     */
    fun computeFourEdgeRects(
        widthPx: Float,
        heightPx: Float,
        bevelPx: Float,
    ): FourEdgeBevelGeometry? {
        if (!widthPx.isFinite() || !heightPx.isFinite() || !bevelPx.isFinite()) return null
        if (widthPx <= 0f || heightPx <= 0f || bevelPx <= 0f) return null
        val b = bevelPx.coerceAtMost(minOf(widthPx, heightPx) * 0.5f)
        val top = BevelEdgeRect(
            left = 0f,
            top = 0f,
            width = widthPx,
            height = b,
        )
        val left = BevelEdgeRect(
            left = 0f,
            top = b,
            width = b,
            height = (heightPx - b).coerceAtLeast(0f),
        )
        val bottom = BevelEdgeRect(
            left = b,
            top = (heightPx - b).coerceAtLeast(0f),
            width = (widthPx - b).coerceAtLeast(0f),
            height = b,
        )
        val right = BevelEdgeRect(
            left = (widthPx - b).coerceAtLeast(0f),
            top = b,
            width = b,
            height = (heightPx - b * 2f).coerceAtLeast(0f),
        )
        return FourEdgeBevelGeometry(
            top = top,
            left = left,
            bottom = bottom,
            right = right,
        )
    }
}

/**
 * 3D 书架卡片右上角深炭黑胶有声圆章阳极氧化微倒角纯 Kotlin 工业材质契约
 * （由 R17 漆面微倒角 `width = 0.5.dp` / `Color.White.copy(alpha = 0.32f)` → `Color.Black.copy(alpha = 0.42f)` 演进升级）：
 * - 阳极氧化微倒角线宽 `0.6.dp`（顶亮 `#FFFFFF @ 0.28f` → 底暗 `#000000 @ 0.44f`）；
 * - 底部 `0.8.dp` 暖褐接触底影（`#2B1C0E @ 0.34f`），经 `drawWithCache / onDrawBehind` 零重组绘制。
 */
internal object RackVoiceBadgeAnodizedBevelSpec {
    const val BEVEL_WIDTH_DP: Float = 0.6f
    const val BEVEL_TOP_HIGHLIGHT_ARGB: Long = 0xFFFFFFFFL
    const val BEVEL_TOP_HIGHLIGHT_ALPHA: Float = 0.28f
    const val BEVEL_BOTTOM_SHADOW_ARGB: Long = 0xFF000000L
    const val BEVEL_BOTTOM_SHADOW_ALPHA: Float = 0.44f
    const val CONTACT_SHADOW_OFFSET_Y_DP: Float = 0.8f
    const val CONTACT_SHADOW_COLOR_ARGB: Long = 0xFF2B1C0EL
    const val CONTACT_SHADOW_ALPHA: Float = 0.34f
    const val CONTACT_SHADOW_RADIUS_SCALE: Float = 0.58f
}

/**
 * 3D 镀铬明信片书架「中心主轴 & 底座法兰盘」纯 Kotlin 零 Android 依赖工业光学契约（Round 98）：
 * - 中心主轴纵向各向异性暖白高光带：`#FFFBF2 @ 0.20f -> 0f`，带宽 `0.34f * width`，顶部 `0%..14%` 柔和渐入；
 * - 主轴–法兰盘轴孔领口机械咬合接触暗影 AO：`#241B12 @ 0.34f -> 0f`，横向 `38%`、纵向 `22%`，严格裁剪在法兰盘内沿；
 * - 底座法兰盘顶沿 Yaw 联动倒角扫光：`0.7.dp`、`#FFFDF7 @ 0.30f -> 0f`，随 `effectiveYawDeg` 平滑扫掠；
 * - 底座法兰盘底部接地接触暗影：`2.2.dp`、`#2B1C0E @ 0.22f -> 0f`，压实底座于方形十字底架交汇处。
 */
internal object RackCenterPoleAndFlangeOpticsSpec {
    const val SPECULAR_CENTER_MIN_FRACTION: Float = 0.28f
    const val SPECULAR_CENTER_MAX_FRACTION: Float = 0.72f
    const val SPECULAR_CENTER_DEFAULT_FRACTION: Float = 0.50f
    const val SPECULAR_SWEEP_AMPLITUDE: Float = 0.22f

    // 1. 中心主轴圆柱面各向异性暖白高光带
    const val POLE_SPECULAR_COLOR_ARGB: Long = 0xFFFFFBF2L
    const val POLE_SPECULAR_ALPHA: Float = 0.20f
    const val POLE_SPECULAR_WIDTH_FRACTION: Float = 0.34f
    const val POLE_SPECULAR_TOP_FADE_START_FRACTION: Float = 0.0f
    const val POLE_SPECULAR_TOP_FADE_END_FRACTION: Float = 0.14f

    // 2. 主轴–法兰盘轴孔机械咬合接触暗影 AO（领口）
    const val COLLAR_CONTACT_AO_COLOR_ARGB: Long = 0xFF241B12L
    const val COLLAR_CONTACT_AO_ALPHA: Float = 0.34f
    const val COLLAR_CONTACT_AO_WIDTH_FRACTION: Float = 0.38f
    const val COLLAR_CONTACT_AO_HEIGHT_FRACTION: Float = 0.22f

    // 3. 底座法兰盘顶沿 Yaw 联动倒角扫光
    const val FLANGE_TOP_BEVEL_GLINT_STROKE_DP: Float = 0.7f
    const val FLANGE_TOP_BEVEL_GLINT_COLOR_ARGB: Long = 0xFFFFFDF7L
    const val FLANGE_TOP_BEVEL_GLINT_ALPHA: Float = 0.30f

    // 4. 底座法兰盘底部接地暗影
    const val FLANGE_GROUND_SHADOW_HEIGHT_DP: Float = 2.2f
    const val FLANGE_GROUND_SHADOW_COLOR_ARGB: Long = 0xFF2B1C0EL
    const val FLANGE_GROUND_SHADOW_ALPHA: Float = 0.22f

    // 法兰盘贴图内轮廓相对包围盒比例（严格对应 pbr_rack_base_flange.webp 实心金属盘面）
    internal const val FLANGE_DISC_LEFT_FRACTION: Float = 0.165f
    internal const val FLANGE_DISC_TOP_FRACTION: Float = 0.275f
    internal const val FLANGE_DISC_RIGHT_FRACTION: Float = 0.835f
    internal const val FLANGE_DISC_BOTTOM_FRACTION: Float = 0.765f
    internal const val FLANGE_CENTER_Y_FRACTION: Float = 0.52f

    /**
     * 将任意旋转角安全归一化至 `[0f, 360f)`；`NaN` / `±Infinity` 安全回退至 `0f`。
     */
    fun normalizeYawDegrees(yawDegrees: Float): Float {
        if (!yawDegrees.isFinite()) return 0f
        val mod = yawDegrees % 360f
        return if (mod < 0f) mod + 360f else if (mod == -0.0f) 0f else mod
    }

    /**
     * 计算中心主轴柱面各向异性暖白高光带的水平中心比例（`[0.28f, 0.72f]`）：
     * - 融合 `PostcardRack3DMetrics.SHOWCASE_BASE_YAW_OFFSET_DEG` 后经正弦相位平滑映射；
     * - `NaN` / `±Infinity` 安全回退至 `0.50f`。
     */
    fun computePoleSpecularCenterFraction(yawDegrees: Float): Float {
        if (!yawDegrees.isFinite()) return SPECULAR_CENTER_DEFAULT_FRACTION
        val effectiveYawDeg = normalizeYawDegrees(yawDegrees + PostcardRack3DMetrics.SHOWCASE_BASE_YAW_OFFSET_DEG)
        val phase = sin(Math.toRadians(effectiveYawDeg.toDouble())).toFloat()
        if (!phase.isFinite()) return SPECULAR_CENTER_DEFAULT_FRACTION
        return (SPECULAR_CENTER_DEFAULT_FRACTION + phase * SPECULAR_SWEEP_AMPLITUDE)
            .coerceIn(SPECULAR_CENTER_MIN_FRACTION, SPECULAR_CENTER_MAX_FRACTION)
    }

    /**
     * 计算底座法兰盘顶沿倒角扫光高光峰值的水平中心比例（`[0.28f, 0.72f]`）：
     * - 随 `effectiveYawDeg` 与中心主轴同源正弦相位平滑联动；
     * - `NaN` / `±Infinity` 安全回退至 `0.50f`。
     */
    fun computeFlangeGlintCenterFraction(yawDegrees: Float): Float {
        if (!yawDegrees.isFinite()) return SPECULAR_CENTER_DEFAULT_FRACTION
        val effectiveYawDeg = normalizeYawDegrees(yawDegrees + PostcardRack3DMetrics.SHOWCASE_BASE_YAW_OFFSET_DEG)
        val phase = sin(Math.toRadians(effectiveYawDeg.toDouble())).toFloat()
        if (!phase.isFinite()) return SPECULAR_CENTER_DEFAULT_FRACTION
        return (SPECULAR_CENTER_DEFAULT_FRACTION + phase * SPECULAR_SWEEP_AMPLITUDE)
            .coerceIn(SPECULAR_CENTER_MIN_FRACTION, SPECULAR_CENTER_MAX_FRACTION)
    }
}

/**
 * 1:1 复刻 `docs/书架.mp4` 的真 3D 四面旋转镀铬金属明信片架（零 Compose Canvas 组件，零渐隐切换）：
 * - 统一使用 `PostcardRackContract.projectRackPoint` 3D 透视投影数学绘制：
 *   4 根极细亮银垂直角丝（顶部柔和淡入雾中，底部与方形线框底架四角严丝合缝焊接）、
 *   带中心十字拉丝的 3D 方形底座、3 层水平镀铬框与左右外探的 3D U 形托篮；
 * - 严格按 Painter's Algorithm 分层绘制：
 *   背侧底框/背角丝/背托篮 → 背面明信片 → 中央拉丝铬钢主轴 → 侧面明信片与侧托篮 →
 *   前侧底框/前角丝 → 正面明信片 → 前景镀铬 U 形托篮挡丝；
 * - 照片数 > 24 张时支持流畅上下滚动，3 层可视窗口严格对齐并施加柔和羽化裁切；
 * - 支持原地 `PhotoDissolveRebuildShader` 像素针瀑布显影与 `pulledOutRecordId` 抽卡槽位空出。
 */
@Composable
fun PostcardRack3D(
    memories: List<MemoryRecord>,
    rackYawDegreesProvider: () -> Float,
    scrollOffsetPxProvider: () -> Float,
    modifier: Modifier = Modifier,
    pulledOutRecordId: String? = null,
    developingRecordId: String? = null,
    developingPhotoIds: List<String> = emptyList(),
    developProgressForId: (String) -> Float = { 1f },
    timeSecondsProvider: () -> Float = { 0f },
    enablePixelDevelop: Boolean = true,
    interactive: Boolean = true,
    tactile: TactileEngine? = null,
    playingVoiceRecordId: String? = null,
    reduceMotion: Boolean = false,
    onTierStepPxMeasured: (Float) -> Unit = {},
    onPulledOutSlotRectMeasured: ((Rect) -> Unit)? = null,
    onInteractiveSlotBoundsProviderChanged: ((String, (() -> Rect?)?) -> Unit)? = null,
    onLongPressVoiceCard: ((MemoryRecord) -> Unit)? = null,
    onSelectPostcard: (MemoryRecord, Rect?) -> Unit = { _, _ -> },
    enableCenterPoleAndFlangeOpticsOverride: Boolean? = null,
    enablePaperEdgeAndChromeOpticsOverride: Boolean? = null,
    enableRarityGyroSheenOverride: Boolean? = null,
    tiltXProvider: (() -> Float)? = null,
    tiltYProvider: (() -> Float)? = null,
    thermalLevelProvider: (() -> Int)? = null,
    onCompositionObserved: (() -> Unit)? = null,
) {
    if (onCompositionObserved != null) {
        SideEffect { onCompositionObserved() }
    }
    val enableCenterPoleAndFlangeOptics = enableCenterPoleAndFlangeOpticsOverride ?: true
    val enablePaperEdgeAndChromeOptics = enablePaperEdgeAndChromeOpticsOverride ?: true
    val enableRarityGyroSheen = enableRarityGyroSheenOverride ?: true
    val context = LocalContext.current
    val internalThermalObserver = remember(context, thermalLevelProvider) {
        if (thermalLevelProvider == null) SystemThermalObserver(context) else null
    }
    DisposableEffect(internalThermalObserver) {
        internalThermalObserver?.start()
        onDispose {
            internalThermalObserver?.dispose()
        }
    }
    val effectiveThermalBudgetProvider: () -> RackThermalRenderBudget = remember(
        thermalLevelProvider,
        internalThermalObserver,
    ) {
        {
            if (thermalLevelProvider != null) {
                RackThermalPerformanceContract.resolveBudget(thermalLevelProvider())
            } else {
                val craftBudget = internalThermalObserver?.renderBudget?.value
                if (craftBudget != null) {
                    RackThermalPerformanceContract.resolveBudgetFromCraftBudget(craftBudget)
                } else {
                    RackThermalPerformanceContract.FULL_BUDGET
                }
            }
        }
    }
    val density = LocalDensity.current
    val tierCount = remember(memories.size) { PostcardRackContract.computeTierCount(memories.size) }

    BoxWithConstraints(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier.fillMaxSize(),
    ) {
        val stageW = maxWidth
        val stageH = maxHeight

        // 1:1 复刻 docs/书架.mp4 比例：拉开两列明信片间距至 15.dp 以清晰透出中央 16.dp 哑光银灰主轴
        val faceWidthDp: Dp = (stageW * 0.56f).coerceIn(200.dp, 264.dp)
        val colGapDp: Dp = 15.dp
        val rodInsetDp: Dp = 6.dp
        val cardWidthDp: Dp = (faceWidthDp - colGapDp - rodInsetDp * 2) / 2f
        val cardHeightDp: Dp = cardWidthDp / PostcardRackContract.POSTCARD_ASPECT_RATIO
        val tierGapDp: Dp = 24.dp
        val tierStepDp: Dp = cardHeightDp + tierGapDp
        val visibleThreeTierHeightDp: Dp = cardHeightDp * 3 + tierGapDp * 2

        // 含 44.dp 舒展方形底框与 48.dp 顶部延伸角丝后，整座书架在首页垂直黄金居中并保留底部舒适留白
        val rackTopOffsetDp: Dp = ((stageH - visibleThreeTierHeightDp - 104.dp) * 0.36f).coerceIn(20.dp, 68.dp)
        val tierStepPx = with(density) { tierStepDp.toPx() }
        val maxScrollPx = PostcardRack3DMetrics.computeMaxScrollOffsetPx(tierCount, tierStepPx)
        onTierStepPxMeasured(tierStepPx)

        val faceWidthPx = with(density) { faceWidthDp.toPx() }
        val colGapPx = with(density) { colGapDp.toPx() }
        val rodInsetPx = with(density) { rodInsetDp.toPx() }
        val pocketInsetPx = rodInsetPx * 0.45f
        val cardHeightPx = with(density) { cardHeightDp.toPx() }
        val visibleThreeTierHeightPx = with(density) { visibleThreeTierHeightDp.toPx() }
        val rackTopOffsetPx = with(density) { rackTopOffsetDp.toPx() }
        val halfPrismPx = faceWidthPx * 0.5f
        val basketProtrudePx = faceWidthPx * 0.145f
        val cameraDistanceZPx = halfPrismPx * 8.6f
        val frontNormScale = (cameraDistanceZPx - halfPrismPx) / cameraDistanceZPx
        val stageCenterY = rackTopOffsetPx + visibleThreeTierHeightPx * 0.5f

        // 1. 背景层 3D 镀铬骨架（后半底框 + 背面垂直角丝 + 背面水平/双 U 托篮线框）
        // 延迟至 draw 阶段读取 rackYawDegreesProvider / scrollOffsetPxProvider，60fps 旋转零重组
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(PostcardRackContract.Z_INDEX_BACK_WIRES)
                .drawWithCache {
                    val strokeBase = 2.3.dp.toPx()
                    val strokeThin = 2.0.dp.toPx()
                    val yTopLocal = -visibleThreeTierHeightPx * 0.5f - 48.dp.toPx()
                    val yBaseLocal = visibleThreeTierHeightPx * 0.5f + 44.dp.toPx()
                    val yClipTop = -visibleThreeTierHeightPx * 0.5f - 6.dp.toPx()
                    val yClipBottom = visibleThreeTierHeightPx * 0.5f + 12.dp.toPx()
                    onDrawBehind {
                        val thermalBudget = effectiveThermalBudgetProvider()
                        val effectiveYawDeg = rackYawDegreesProvider() + PostcardRack3DMetrics.SHOWCASE_BASE_YAW_OFFSET_DEG
                        val scrollOffsetPx = scrollOffsetPxProvider()
                        val backWirePoses = PostcardRackContract.computeSortedSideRenderPoses(effectiveYawDeg)
                            .filter { it.isBackFacing }
                        val cx = size.width * 0.5f
                        if (enablePaperEdgeAndChromeOptics) {
                            drawRackSunlitWallCastShadow(
                                centerX = cx,
                                centerY = stageCenterY,
                                halfPrismPx = halfPrismPx,
                                visibleThreeTierHeightPx = visibleThreeTierHeightPx,
                                yTopLocal = yTopLocal,
                                yBaseLocal = yBaseLocal,
                                frontNormScale = frontNormScale,
                                yawDegrees = effectiveYawDeg,
                                thermalBudget = thermalBudget,
                            )
                        }
                        drawRackWireBaseHalf(
                            isFrontHalf = false,
                            halfPrismPx = halfPrismPx,
                            yBaseLocal = yBaseLocal,
                            yawDegrees = effectiveYawDeg,
                            centerX = cx,
                            centerY = stageCenterY,
                            cameraDistanceZ = cameraDistanceZPx,
                            frontNormScale = frontNormScale,
                            strokePx = strokeBase,
                            enableDynamicChromeSpecularSweep = thermalBudget.enableDynamicChromeSpecularSweep,
                            thermalBudget = thermalBudget,
                            enableDualFrequencyChromeOptics = enablePaperEdgeAndChromeOptics,
                        )
                        drawRackCornerRodsHalf(
                            isFrontHalf = false,
                            halfPrismPx = halfPrismPx,
                            yTopLocal = yTopLocal,
                            yBaseLocal = yBaseLocal,
                            yawDegrees = effectiveYawDeg,
                            centerX = cx,
                            centerY = stageCenterY,
                            cameraDistanceZ = cameraDistanceZPx,
                            frontNormScale = frontNormScale,
                            strokePx = strokeThin,
                            enableDynamicChromeSpecularSweep = thermalBudget.enableDynamicChromeSpecularSweep,
                        )
                        backWirePoses.forEach { pose ->
                            drawFaceWireBaskets(
                                sideIndex = pose.sideIndex,
                                halfPrismPx = halfPrismPx,
                                pocketInsetPx = pocketInsetPx,
                                centerGapPx = colGapPx,
                                basketProtrudePx = basketProtrudePx,
                                tierCount = tierCount,
                                tierStepPx = tierStepPx,
                                cardHeightPx = cardHeightPx,
                                visibleThreeTierHeightPx = visibleThreeTierHeightPx,
                                scrollOffsetPx = scrollOffsetPx,
                                yClipTop = yClipTop,
                                yClipBottom = yClipBottom,
                                yawDegrees = effectiveYawDeg,
                                centerX = cx,
                                centerY = stageCenterY,
                                cameraDistanceZ = cameraDistanceZPx,
                                frontNormScale = frontNormScale,
                                strokePx = strokeThin,
                                depthAlpha = 0.62f,
                                enableDynamicChromeSpecularSweep = thermalBudget.enableDynamicChromeSpecularSweep,
                                enableFrontRetainSoftSpreadShadow = thermalBudget.enableFrontRetainSoftSpreadShadow,
                                enableBasketWeldGlints = thermalBudget.enableBasketWeldGlints,
                                thermalBudget = thermalBudget,
                                enableDualFrequencyChromeOptics = enablePaperEdgeAndChromeOptics,
                            )
                        }
                    }
                },
        )

        // 2. 稳定四面明信片层：单一 key(sideIndex) 循环 + lambda provider 延迟至 graphicsLayer 读取，旋转零高频重组
        for (sideIndex in 0 until PostcardRackContract.SIDES) {
            key(sideIndex) {
                RackFacePrismLayer(
                    sideIndex = sideIndex,
                    rackYawDegreesProvider = rackYawDegreesProvider,
                    scrollOffsetPxProvider = scrollOffsetPxProvider,
                    memories = memories,
                    tierCount = tierCount,
                    faceWidthDp = faceWidthDp,
                    cardWidthDp = cardWidthDp,
                    cardHeightDp = cardHeightDp,
                    colGapDp = colGapDp,
                    rodInsetDp = rodInsetDp,
                    tierGapDp = tierGapDp,
                    visibleHeightDp = visibleThreeTierHeightDp,
                    rackTopOffsetDp = rackTopOffsetDp,
                    maxScrollPx = maxScrollPx,
                    prismRadiusPx = halfPrismPx,
                    cameraDistanceZPx = cameraDistanceZPx,
                    frontNormScale = frontNormScale,
                    pulledOutRecordId = pulledOutRecordId,
                    developingRecordId = developingRecordId,
                    developingPhotoIds = developingPhotoIds,
                    developProgressForId = developProgressForId,
                    timeSecondsProvider = timeSecondsProvider,
                    enablePixelDevelop = enablePixelDevelop,
                    rackInteractive = interactive,
                    tactile = tactile,
                    playingVoiceRecordId = playingVoiceRecordId,
                    reduceMotion = reduceMotion,
                    onPulledOutSlotRectMeasured = onPulledOutSlotRectMeasured,
                    onInteractiveSlotBoundsProviderChanged = onInteractiveSlotBoundsProviderChanged,
                    onLongPressVoiceCard = onLongPressVoiceCard,
                    onSelectPostcard = onSelectPostcard,
                    enablePaperEdgeAndChromeOptics = enablePaperEdgeAndChromeOptics,
                    enableRarityGyroSheen = enableRarityGyroSheen,
                    tiltXProvider = tiltXProvider,
                    tiltYProvider = tiltYProvider,
                    thermalBudgetProvider = effectiveThermalBudgetProvider,
                    onCompositionObserved = onCompositionObserved,
                )
            }
        }

        // 3. 中央竖直哑光深银灰金属主轴（宽度 16.dp，位于背面明信片之前、侧面与正面明信片之后）
        Image(
            painter = painterResource(id = R.drawable.pbr_rack_center_pole),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(PostcardRackContract.Z_INDEX_CENTER_POLE)
                .width(16.dp)
                .fillMaxHeight()
                .rackCenterPoleAnisotropicSpecular(
                    rackYawDegreesProvider = rackYawDegreesProvider,
                    reduceMotion = reduceMotion,
                    enabled = enableCenterPoleAndFlangeOptics,
                    thermalBudgetProvider = effectiveThermalBudgetProvider,
                ),
        )

        // 3b. 底座中心拉丝镀铬微倒角法兰盘 PBR 贴图（严格锁定中心轴与方形底座十字交汇点，scaleY = 0.62f 透视压扁贴合水平底架，零 Canvas）
        val baseFlangeCenterYPx = stageCenterY + (visibleThreeTierHeightPx * 0.5f + with(density) { 44.dp.toPx() }) * frontNormScale
        Image(
            painter = painterResource(id = R.drawable.pbr_rack_base_flange),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(PostcardRackContract.Z_INDEX_CENTER_POLE + 1f)
                .width(54.dp)
                .height(40.dp)
                .graphicsLayer {
                    scaleY = 0.62f
                    translationY = baseFlangeCenterYPx - size.height * 0.52f
                }
                .rackBaseFlangeOptics(
                    rackYawDegreesProvider = rackYawDegreesProvider,
                    reduceMotion = reduceMotion,
                    enabled = enableCenterPoleAndFlangeOptics,
                    thermalBudgetProvider = effectiveThermalBudgetProvider,
                ),
        )

        // 4. 前半底框 + 前侧垂直角丝 + 侧面外探 3D 镀铬双 U 形托篮（位于侧面明信片之前、正面明信片之后）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(PostcardRackContract.Z_INDEX_FRONT_BASE_AND_SIDE_WIRES)
                .drawWithCache {
                    val strokeBase = 2.3.dp.toPx()
                    val strokeThin = 2.0.dp.toPx()
                    val yTopLocal = -visibleThreeTierHeightPx * 0.5f - 48.dp.toPx()
                    val yBaseLocal = visibleThreeTierHeightPx * 0.5f + 44.dp.toPx()
                    val yClipTop = -visibleThreeTierHeightPx * 0.5f - 6.dp.toPx()
                    val yClipBottom = visibleThreeTierHeightPx * 0.5f + 12.dp.toPx()
                    onDrawBehind {
                        val thermalBudget = effectiveThermalBudgetProvider()
                        val effectiveYawDeg = rackYawDegreesProvider() + PostcardRack3DMetrics.SHOWCASE_BASE_YAW_OFFSET_DEG
                        val scrollOffsetPx = scrollOffsetPxProvider()
                        val sideWirePoses = PostcardRackContract.computeSortedSideRenderPoses(effectiveYawDeg)
                            .filter { !it.isBackFacing && abs(it.relativeYawDeg) >= 60f }
                        val cx = size.width * 0.5f
                        drawRackWireBaseHalf(
                            isFrontHalf = true,
                            halfPrismPx = halfPrismPx,
                            yBaseLocal = yBaseLocal,
                            yawDegrees = effectiveYawDeg,
                            centerX = cx,
                            centerY = stageCenterY,
                            cameraDistanceZ = cameraDistanceZPx,
                            frontNormScale = frontNormScale,
                            strokePx = strokeBase,
                            enableDynamicChromeSpecularSweep = thermalBudget.enableDynamicChromeSpecularSweep,
                            thermalBudget = thermalBudget,
                            enableDualFrequencyChromeOptics = enablePaperEdgeAndChromeOptics,
                        )
                        drawRackCornerRodsHalf(
                            isFrontHalf = true,
                            halfPrismPx = halfPrismPx,
                            yTopLocal = yTopLocal,
                            yBaseLocal = yBaseLocal,
                            yawDegrees = effectiveYawDeg,
                            centerX = cx,
                            centerY = stageCenterY,
                            cameraDistanceZ = cameraDistanceZPx,
                            frontNormScale = frontNormScale,
                            strokePx = strokeThin,
                            enableDynamicChromeSpecularSweep = thermalBudget.enableDynamicChromeSpecularSweep,
                        )
                        sideWirePoses.forEach { pose ->
                            drawFaceWireBaskets(
                                sideIndex = pose.sideIndex,
                                halfPrismPx = halfPrismPx,
                                pocketInsetPx = pocketInsetPx,
                                centerGapPx = colGapPx,
                                basketProtrudePx = basketProtrudePx,
                                tierCount = tierCount,
                                tierStepPx = tierStepPx,
                                cardHeightPx = cardHeightPx,
                                visibleThreeTierHeightPx = visibleThreeTierHeightPx,
                                scrollOffsetPx = scrollOffsetPx,
                                yClipTop = yClipTop,
                                yClipBottom = yClipBottom,
                                yawDegrees = effectiveYawDeg,
                                centerX = cx,
                                centerY = stageCenterY,
                                cameraDistanceZ = cameraDistanceZPx,
                                frontNormScale = frontNormScale,
                                strokePx = strokeThin,
                                depthAlpha = 0.88f,
                                enableDynamicChromeSpecularSweep = thermalBudget.enableDynamicChromeSpecularSweep,
                                enableFrontRetainSoftSpreadShadow = thermalBudget.enableFrontRetainSoftSpreadShadow,
                                enableBasketWeldGlints = thermalBudget.enableBasketWeldGlints,
                                thermalBudget = thermalBudget,
                                enableDualFrequencyChromeOptics = enablePaperEdgeAndChromeOptics,
                            )
                        }
                    }
                },
        )

        // 5. 前景正面镀铬双列独立 U 形托篮挡丝（中央让出主轴，真实压在左右明信片下沿前方）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(PostcardRackContract.Z_INDEX_FRONT_BASKETS)
                .drawWithCache {
                    val strokeFront = 2.1.dp.toPx()
                    val yClipTop = -visibleThreeTierHeightPx * 0.5f - 6.dp.toPx()
                    val yClipBottom = visibleThreeTierHeightPx * 0.5f + 12.dp.toPx()
                    onDrawBehind {
                        val thermalBudget = effectiveThermalBudgetProvider()
                        val effectiveYawDeg = rackYawDegreesProvider() + PostcardRack3DMetrics.SHOWCASE_BASE_YAW_OFFSET_DEG
                        val scrollOffsetPx = scrollOffsetPxProvider()
                        val frontWirePoses = PostcardRackContract.computeSortedSideRenderPoses(effectiveYawDeg)
                            .filter { !it.isBackFacing && abs(it.relativeYawDeg) < 60f }
                        val cx = size.width * 0.5f
                        frontWirePoses.forEach { pose ->
                            drawFaceWireBaskets(
                                sideIndex = pose.sideIndex,
                                halfPrismPx = halfPrismPx,
                                pocketInsetPx = pocketInsetPx,
                                centerGapPx = colGapPx,
                                basketProtrudePx = basketProtrudePx,
                                tierCount = tierCount,
                                tierStepPx = tierStepPx,
                                cardHeightPx = cardHeightPx,
                                visibleThreeTierHeightPx = visibleThreeTierHeightPx,
                                scrollOffsetPx = scrollOffsetPx,
                                yClipTop = yClipTop,
                                yClipBottom = yClipBottom,
                                yawDegrees = effectiveYawDeg,
                                centerX = cx,
                                centerY = stageCenterY,
                                cameraDistanceZ = cameraDistanceZPx,
                                frontNormScale = frontNormScale,
                                strokePx = strokeFront,
                                depthAlpha = 0.98f,
                                castFrontRetainBarShadow = true,
                                enableDynamicChromeSpecularSweep = thermalBudget.enableDynamicChromeSpecularSweep,
                                enableFrontRetainSoftSpreadShadow = thermalBudget.enableFrontRetainSoftSpreadShadow,
                                enableBasketWeldGlints = thermalBudget.enableBasketWeldGlints,
                                thermalBudget = thermalBudget,
                                enableDualFrequencyChromeOptics = enablePaperEdgeAndChromeOptics,
                            )
                        }
                    }
                },
        )
    }
}

/**
 * 绘制书架中轴、托篮主体与方形底座投射到暖阳背景墙的柔和漫反射方向软影（顺左上 38° 午后斜阳朝右下方极克制投射）：
 * - 100% 置于 `Z_INDEX_BACK_WIRES` 的 `drawWithCache / onDrawBehind` 阶段绘制，零额外重组、零 Compose 绘制画布；
 * - 严格受 R117 [RackThermalRenderBudget] 门控：`FULL` 三段柔和落影，`MODERATE_TRIMMED` 衰减单层，`SEVERE_GUARD` 完全跳过。
 */
private fun DrawScope.drawRackSunlitWallCastShadow(
    centerX: Float,
    centerY: Float,
    halfPrismPx: Float,
    visibleThreeTierHeightPx: Float,
    yTopLocal: Float,
    yBaseLocal: Float,
    frontNormScale: Float,
    yawDegrees: Float,
    thermalBudget: RackThermalRenderBudget,
) {
    val spec = RackPaperEdgeAndChromeOpticsSpec.computeWallCastShadowSpec(
        yawDegrees = yawDegrees,
        thermalBudget = thermalBudget,
    )
    if (!spec.enabled) return

    val shadowColor = Color(RackPaperEdgeAndChromeOpticsSpec.WALL_CAST_SHADOW_COLOR_ARGB)
    val offsetXPx = spec.offsetXDp.dp.toPx()
    val offsetYPx = spec.offsetYDp.dp.toPx()

    // 1. 中心主轴投射在暖阳墙面的竖向柔和漫反射软影
    if (spec.poleShadowAlpha > 0.002f) {
        val poleHalfW = (halfPrismPx * 0.22f).coerceAtLeast(14.dp.toPx())
        val poleShadowCx = centerX + offsetXPx * 0.85f
        val poleTopY = (centerY + yTopLocal * frontNormScale + offsetYPx * 0.45f).coerceAtLeast(0f)
        val poleBottomY = (centerY + yBaseLocal * frontNormScale + offsetYPx * 0.85f).coerceAtMost(size.height)
        if (poleBottomY > poleTopY) {
            val poleBrush = Brush.horizontalGradient(
                0.0f to Color.Transparent,
                0.35f to shadowColor.copy(alpha = spec.poleShadowAlpha * 0.65f),
                0.5f to shadowColor.copy(alpha = spec.poleShadowAlpha),
                0.65f to shadowColor.copy(alpha = spec.poleShadowAlpha * 0.65f),
                1.0f to Color.Transparent,
                startX = poleShadowCx - poleHalfW,
                endX = poleShadowCx + poleHalfW,
            )
            drawRect(
                brush = poleBrush,
                topLeft = Offset(poleShadowCx - poleHalfW, poleTopY),
                size = Size(poleHalfW * 2f, poleBottomY - poleTopY),
            )
        }
    }

    // 2. 书架三层托篮与明信片体投射在暖阳墙面的柔和漫反射洗影（FULL 态开启双层柔边，MODERATE 态单层收敛）
    if (spec.rackBodyWashAlpha > 0.002f) {
        val washCenter = Offset(centerX + offsetXPx, centerY + offsetYPx)
        val washRadiusX = (halfPrismPx * 1.38f).coerceAtLeast(48f)
        val washRadiusY = (visibleThreeTierHeightPx * 0.60f).coerceAtLeast(64f)
        val washScaleY = (washRadiusY / washRadiusX).coerceIn(0.6f, 2.6f)
        val bodyBrush = Brush.radialGradient(
            0.0f to shadowColor.copy(alpha = spec.rackBodyWashAlpha),
            0.55f to shadowColor.copy(alpha = spec.rackBodyWashAlpha * 0.48f),
            1.0f to Color.Transparent,
            center = washCenter,
            radius = washRadiusX,
        )
        withTransform({
            scale(
                scaleX = 1f,
                scaleY = washScaleY,
                pivot = washCenter,
            )
        }) {
            drawCircle(
                brush = bodyBrush,
                radius = washRadiusX,
                center = washCenter,
            )
        }
        if (spec.enableLayeredSoftWash) {
            val outerRadiusX = washRadiusX * 1.24f
            val outerBrush = Brush.radialGradient(
                0.0f to shadowColor.copy(alpha = spec.rackBodyWashAlpha * 0.42f),
                0.62f to shadowColor.copy(alpha = spec.rackBodyWashAlpha * 0.18f),
                1.0f to Color.Transparent,
                center = Offset(washCenter.x + 4.dp.toPx(), washCenter.y + 3.dp.toPx()),
                radius = outerRadiusX,
            )
            withTransform({
                scale(
                    scaleX = 1f,
                    scaleY = washScaleY,
                    pivot = washCenter,
                )
            }) {
                drawCircle(
                    brush = outerBrush,
                    radius = outerRadiusX,
                    center = Offset(washCenter.x + 4.dp.toPx(), washCenter.y + 3.dp.toPx()),
                )
            }
        }
    }

    // 3. 方形线框底座接地落墙椭圆柔影
    if (spec.baseGroundShadowAlpha > 0.002f) {
        val baseY = centerY + yBaseLocal * frontNormScale + offsetYPx * 0.55f
        val baseCenter = Offset(centerX + offsetXPx * 0.72f, baseY)
        val baseRadiusX = (halfPrismPx * 1.22f).coerceAtLeast(36f)
        val baseScaleY = 0.24f
        val baseBrush = Brush.radialGradient(
            0.0f to shadowColor.copy(alpha = spec.baseGroundShadowAlpha),
            0.58f to shadowColor.copy(alpha = spec.baseGroundShadowAlpha * 0.44f),
            1.0f to Color.Transparent,
            center = baseCenter,
            radius = baseRadiusX,
        )
        withTransform({
            scale(
                scaleX = 1f,
                scaleY = baseScaleY,
                pivot = baseCenter,
            )
        }) {
            drawCircle(
                brush = baseBrush,
                radius = baseRadiusX,
                center = baseCenter,
            )
        }
    }
}

/**
 * 绘制单段各向异性日光镀铬金属丝（基于线段法向量与左上 38° 主光点积计算背光暗边与高光偏移，
 * 并结合旋转角 `yawDegrees` 驱动沿线段方向的镜面高光渐变中心动态流光扫掠）。
 */
private fun DrawScope.drawChromeWireSegment(
    start: Offset,
    end: Offset,
    strokePx: Float,
    depthAlpha: Float,
    yawDegrees: Float,
    enableDynamicChromeSpecularSweep: Boolean = true,
    thermalBudget: RackThermalRenderBudget = RackThermalPerformanceContract.FULL_BUDGET,
    enableDualFrequencyChromeOptics: Boolean = true,
) {
    val dx = end.x - start.x
    val dy = end.y - start.y
    val len = hypot(dx, dy)
    if (len < 0.5f) return

    val a = depthAlpha.coerceIn(0.25f, 1f)
    // 线段单位法向量 (nx, ny) 与左上 38° 主光 (-0.62f, -0.78f) 点积
    val tx = dx / len
    val ty = dy / len
    val lightX = -0.62f
    val lightY = -0.78f
    val candDot = (-ty) * lightX + tx * lightY
    val nx: Float
    val ny: Float
    val lightDot: Float
    if (candDot >= 0f) {
        nx = -ty
        ny = tx
        lightDot = candDot.coerceIn(0f, 1f)
    } else {
        nx = ty
        ny = -tx
        lightDot = (-candDot).coerceIn(0f, 1f)
    }

    val shadowShift = 0.72f + 0.42f * lightDot
    val shadowOffX = -nx * shadowShift
    val shadowOffY = -ny * shadowShift + 0.35f
    val highlightShift = 0.36f + 0.24f * lightDot
    val highlightOffX = nx * highlightShift
    val highlightOffY = ny * highlightShift

    drawLine(
        color = PostcardRack3DMetrics.CHROME_WIRE_SHADOW.copy(alpha = 0.36f * a),
        start = Offset(start.x + shadowOffX, start.y + shadowOffY),
        end = Offset(end.x + shadowOffX, end.y + shadowOffY),
        strokeWidth = strokePx + 1.15f,
        cap = StrokeCap.Round,
    )
    val highlightStart = Offset(start.x + highlightOffX, start.y + highlightOffY)
    val highlightEnd = Offset(end.x + highlightOffX, end.y + highlightOffY)
    val baseHighlightAlpha = (0.64f + 0.28f * lightDot) * a
    if (!enableDynamicChromeSpecularSweep) {
        // SEVERE+ 热保帧档位：关闭动态流光渐变分配，保留清晰镀铬实体线与静谧镜面高光，视觉骨架零跳变
        drawLine(
            color = PostcardRack3DMetrics.CHROME_WIRE_BODY.copy(alpha = 0.95f * a),
            start = start,
            end = end,
            strokeWidth = strokePx,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = PostcardRack3DMetrics.CHROME_WIRE_HIGHLIGHT.copy(alpha = (baseHighlightAlpha * 0.78f).coerceAtMost(1f)),
            start = highlightStart,
            end = highlightEnd,
            strokeWidth = (strokePx * 0.36f).coerceAtLeast(0.75f),
            cap = StrokeCap.Round,
        )
        return
    }
    val highlightCenter = PostcardRack3DMetrics.computeChromeSpecularHighlightCenter(yawDegrees)
    val wireStops = PostcardRack3DMetrics.CHROME_WIRE_SEGMENT_STOPS
    val bodyStopLow = (highlightCenter - 0.14f).coerceIn(0.06f, 0.72f)
    val bodyStopHigh = (highlightCenter + 0.14f).coerceIn(bodyStopLow + 0.08f, 0.94f)
    val bodyBrush = Brush.linearGradient(
        0.0f to wireStops[0].copy(alpha = 0.95f * a),
        bodyStopLow to wireStops[1].copy(alpha = 0.95f * a),
        highlightCenter to wireStops[3].copy(alpha = 0.95f * a),
        bodyStopHigh to wireStops[2].copy(alpha = 0.95f * a),
        1.0f to wireStops[1].copy(alpha = 0.95f * a),
        start = start,
        end = end,
    )
    drawLine(
        brush = bodyBrush,
        start = start,
        end = end,
        strokeWidth = strokePx,
        cap = StrokeCap.Round,
    )
    val highlightBrush = Brush.linearGradient(
        0.0f to PostcardRack3DMetrics.CHROME_WIRE_HIGHLIGHT.copy(alpha = baseHighlightAlpha * 0.52f),
        highlightCenter to PostcardRack3DMetrics.CHROME_WIRE_HIGHLIGHT.copy(alpha = (baseHighlightAlpha * 1.12f).coerceAtMost(1f)),
        1.0f to PostcardRack3DMetrics.CHROME_WIRE_HIGHLIGHT.copy(alpha = baseHighlightAlpha * 0.52f),
        start = highlightStart,
        end = highlightEnd,
    )
    drawLine(
        brush = highlightBrush,
        start = highlightStart,
        end = highlightEnd,
        strokeWidth = (strokePx * 0.36f).coerceAtLeast(0.75f),
        cap = StrokeCap.Round,
    )
    if (enableDualFrequencyChromeOptics) {
        val dualFreq = RackPaperEdgeAndChromeOpticsSpec.computeChromeDualFrequencyHighlight(
            lightDot = lightDot,
            depthAlpha = a,
            thermalBudget = thermalBudget,
        )
        // 背侧暖金环境反光（承接暖阳墙与奶油白纸面次级漫反射，受 R117 热预算门控）
        if (dualFreq.enableWarmAmbientBounce) {
            val warmShift = strokePx * dualFreq.warmAmbientShiftScale
            val warmStart = Offset(start.x - nx * warmShift, start.y - ny * warmShift)
            val warmEnd = Offset(end.x - nx * warmShift, end.y - ny * warmShift)
            val warmColor = Color(RackPaperEdgeAndChromeOpticsSpec.CHROME_WARM_AMBIENT_COLOR_ARGB)
            val warmBrush = Brush.linearGradient(
                0.0f to warmColor.copy(alpha = dualFreq.warmAmbientAlpha * 0.45f),
                highlightCenter to warmColor.copy(alpha = dualFreq.warmAmbientAlpha),
                1.0f to warmColor.copy(alpha = dualFreq.warmAmbientAlpha * 0.45f),
                start = warmStart,
                end = warmEnd,
            )
            drawLine(
                brush = warmBrush,
                start = warmStart,
                end = warmEnd,
                strokeWidth = (strokePx * dualFreq.warmAmbientWidthScale).coerceAtLeast(0.7f),
                cap = StrokeCap.Round,
            )
        }
        // 核心锐白掠射丝光（高光中心峰锐利过渡）
        val sharpColor = Color(RackPaperEdgeAndChromeOpticsSpec.CHROME_SHARP_CORE_COLOR_ARGB)
        val sharpLow = (highlightCenter - 0.18f).coerceIn(0.02f, 0.78f)
        val sharpHigh = (highlightCenter + 0.18f).coerceIn(sharpLow + 0.06f, 0.98f)
        val sharpBrush = Brush.linearGradient(
            0.0f to Color.Transparent,
            sharpLow to sharpColor.copy(alpha = dualFreq.sharpCoreAlpha * 0.28f),
            highlightCenter to sharpColor.copy(alpha = dualFreq.sharpCoreAlpha),
            sharpHigh to sharpColor.copy(alpha = dualFreq.sharpCoreAlpha * 0.28f),
            1.0f to Color.Transparent,
            start = highlightStart,
            end = highlightEnd,
        )
        drawLine(
            brush = sharpBrush,
            start = highlightStart,
            end = highlightEnd,
            strokeWidth = (strokePx * dualFreq.sharpCoreWidthScale).coerceAtLeast(0.6f),
            cap = StrokeCap.Round,
        )
    }
}

/**
 * 绘制 3D 方形线框底座的前半或后半部分（含外方框 4 边与中心十字交叉拉丝，遵循 Painter's Algorithm）。
 */
private fun DrawScope.drawRackWireBaseHalf(
    isFrontHalf: Boolean,
    halfPrismPx: Float,
    yBaseLocal: Float,
    yawDegrees: Float,
    centerX: Float,
    centerY: Float,
    cameraDistanceZ: Float,
    frontNormScale: Float,
    strokePx: Float,
    enableDynamicChromeSpecularSweep: Boolean = true,
    thermalBudget: RackThermalRenderBudget = RackThermalPerformanceContract.FULL_BUDGET,
    enableDualFrequencyChromeOptics: Boolean = true,
) {
    fun proj(x: Float, y: Float, z: Float): RackProjectedPoint =
        PostcardRackContract.projectRackPoint(
            point = RackPoint3D(x, y, z),
            yawDegrees = yawDegrees,
            centerX = centerX,
            centerY = centerY,
            cameraDistanceZ = cameraDistanceZ,
            frontNormScale = frontNormScale,
        )

    val c0 = proj(-halfPrismPx, yBaseLocal, halfPrismPx)
    val c1 = proj(halfPrismPx, yBaseLocal, halfPrismPx)
    val c2 = proj(halfPrismPx, yBaseLocal, -halfPrismPx)
    val c3 = proj(-halfPrismPx, yBaseLocal, -halfPrismPx)

    val mFront = proj(0f, yBaseLocal, halfPrismPx)
    val mBack = proj(0f, yBaseLocal, -halfPrismPx)
    val mLeft = proj(-halfPrismPx, yBaseLocal, 0f)
    val mRight = proj(halfPrismPx, yBaseLocal, 0f)
    val center = proj(0f, yBaseLocal, 0f)

    val segments = listOf(
        c0 to c1,
        c1 to c2,
        c2 to c3,
        c3 to c0,
        mFront to center,
        mBack to center,
        mLeft to center,
        mRight to center,
    )

    segments.forEach { (p1, p2) ->
        val midZ = (p1.zRotated + p2.zRotated) * 0.5f
        val belongsToThisHalf = if (isFrontHalf) midZ >= 0f else midZ < 0f
        if (belongsToThisHalf) {
            val depthAlpha = if (isFrontHalf) 0.95f else 0.62f
            val avgScale = ((p1.scale + p2.scale) * 0.5f).coerceIn(0.75f, 1.12f)
            drawChromeWireSegment(
                start = Offset(p1.x, p1.y),
                end = Offset(p2.x, p2.y),
                strokePx = strokePx * avgScale,
                depthAlpha = depthAlpha,
                yawDegrees = yawDegrees,
                enableDynamicChromeSpecularSweep = enableDynamicChromeSpecularSweep,
                thermalBudget = thermalBudget,
                enableDualFrequencyChromeOptics = enableDualFrequencyChromeOptics,
            )
        }
    }
}

/**
 * 绘制 4 根垂直镀铬角丝（顶部柔和淡入雾中，底部精准焊接至方形底座的 4 个顶点）。
 */
private fun DrawScope.drawRackCornerRodsHalf(
    isFrontHalf: Boolean,
    halfPrismPx: Float,
    yTopLocal: Float,
    yBaseLocal: Float,
    yawDegrees: Float,
    centerX: Float,
    centerY: Float,
    cameraDistanceZ: Float,
    frontNormScale: Float,
    strokePx: Float,
    enableDynamicChromeSpecularSweep: Boolean = true,
) {
    val corners = listOf(
        -halfPrismPx to halfPrismPx,
        halfPrismPx to halfPrismPx,
        halfPrismPx to -halfPrismPx,
        -halfPrismPx to -halfPrismPx,
    )

    corners.forEach { (cxLocal, czLocal) ->
        val topP = PostcardRackContract.projectRackPoint(
            point = RackPoint3D(cxLocal, yTopLocal, czLocal),
            yawDegrees = yawDegrees,
            centerX = centerX,
            centerY = centerY,
            cameraDistanceZ = cameraDistanceZ,
            frontNormScale = frontNormScale,
        )
        val botP = PostcardRackContract.projectRackPoint(
            point = RackPoint3D(cxLocal, yBaseLocal, czLocal),
            yawDegrees = yawDegrees,
            centerX = centerX,
            centerY = centerY,
            cameraDistanceZ = cameraDistanceZ,
            frontNormScale = frontNormScale,
        )
        val belongsToThisHalf = if (isFrontHalf) botP.zRotated >= 0f else botP.zRotated < 0f
        if (!belongsToThisHalf) return@forEach

        val depthAlpha = if (isFrontHalf) 0.95f else 0.62f
        val rodWidth = strokePx * botP.scale.coerceIn(0.76f, 1.12f)
        val start = Offset(topP.x, topP.y)
        val end = Offset(botP.x, botP.y)

        // 顶部 24% 平滑羽化渐隐入空气雾中，中下段呈现多段金属反光带，底部精准焊接至方形底座顶点
        val shadowBrush = Brush.linearGradient(
            0.0f to Color.Transparent,
            0.24f to PostcardRack3DMetrics.CHROME_WIRE_SHADOW.copy(alpha = 0.34f * depthAlpha),
            1.0f to PostcardRack3DMetrics.CHROME_WIRE_SHADOW.copy(alpha = 0.36f * depthAlpha),
            start = start,
            end = end,
        )
        val rodStops = PostcardRack3DMetrics.CHROME_CORNER_ROD_STOPS
        val specularCenter = if (enableDynamicChromeSpecularSweep) {
            PostcardRack3DMetrics.computeChromeSpecularHighlightCenter(yawDegrees)
        } else {
            0.5f
        }
        val rodHighlightCenter = (0.24f + specularCenter * 0.76f).coerceIn(0.32f, 0.92f)
        val rodMidStop1 = (rodHighlightCenter - 0.14f).coerceIn(0.28f, 0.74f)
        val rodMidStop2 = (rodHighlightCenter + 0.12f).coerceIn(rodMidStop1 + 0.08f, 0.95f)
        val bodyBrush = Brush.linearGradient(
            0.0f to Color.Transparent,
            0.24f to rodStops[0].copy(alpha = 0.95f * depthAlpha),
            rodMidStop1 to rodStops[1].copy(alpha = 0.95f * depthAlpha),
            rodHighlightCenter to rodStops[2].copy(alpha = 0.95f * depthAlpha),
            rodMidStop2 to rodStops[3].copy(alpha = 0.95f * depthAlpha),
            1.0f to rodStops[3].copy(alpha = 0.95f * depthAlpha),
            start = start,
            end = end,
        )
        val highlightBrush = Brush.linearGradient(
            0.0f to Color.Transparent,
            0.24f to PostcardRack3DMetrics.CHROME_WIRE_HIGHLIGHT.copy(alpha = 0.58f * depthAlpha),
            rodHighlightCenter to PostcardRack3DMetrics.CHROME_WIRE_HIGHLIGHT.copy(alpha = 0.96f * depthAlpha),
            1.0f to PostcardRack3DMetrics.CHROME_WIRE_HIGHLIGHT.copy(alpha = 0.64f * depthAlpha),
            start = start,
            end = end,
        )

        drawLine(
            brush = shadowBrush,
            start = Offset(start.x + 0.7f, start.y),
            end = Offset(end.x + 0.7f, end.y),
            strokeWidth = rodWidth + 1.2f,
            cap = StrokeCap.Round,
        )
        drawLine(
            brush = bodyBrush,
            start = start,
            end = end,
            strokeWidth = rodWidth,
            cap = StrokeCap.Round,
        )
        drawLine(
            brush = highlightBrush,
            start = Offset(start.x - 0.4f, start.y),
            end = Offset(end.x - 0.4f, end.y),
            strokeWidth = (rodWidth * 0.36f).coerceAtLeast(0.75f),
            cap = StrokeCap.Round,
        )
        // 底座焊接点 botP 上方 1.5px 处绘制半径 2.2px 的暗铬焊点微影（#2E261E, alpha 0.32f）
        drawCircle(
            color = PostcardRack3DMetrics.CHROME_WIRE_WELD_SHADOW.copy(alpha = 0.32f * depthAlpha),
            radius = 2.2f,
            center = Offset(botP.x, botP.y - 1.5f),
        )
    }
}

/**
 * 将单个面局部坐标 `(u, y, w)` 变换至架体 3D 局部坐标并投影：
 * - `u ∈ [-halfPrism, +halfPrism]` 沿面宽方向；
 * - `w` 沿面外法线方向（`halfPrism` 为棱柱面，`halfPrism + basketProtrudePx` 为外探托篮前缘）。
 */
private fun faceLocalToRackPoint(
    sideIndex: Int,
    u: Float,
    y: Float,
    w: Float,
): RackPoint3D {
    return when (((sideIndex % 4) + 4) % 4) {
        0 -> RackPoint3D(x = u, y = y, z = w)      // 正面 (+z)
        1 -> RackPoint3D(x = w, y = y, z = -u)     // 右侧面 (+x)
        2 -> RackPoint3D(x = -u, y = y, z = -w)    // 背面 (-z)
        else -> RackPoint3D(x = -w, y = y, z = u)  // 左侧面 (-x)
    }
}

/**
 * 绘制指定面所有可见层的 3D 外探镀铬托篮：
 * - 底部承托横丝贯通左右并带外折回臂；
 * - 卡片底部 18% 高度的前景挡丝拆分为左右 2 个独立 U 形兜框，在中央主轴处各自向内折回，清晰露出中央主轴。
 */
private fun DrawScope.drawFaceWireBaskets(
    sideIndex: Int,
    halfPrismPx: Float,
    pocketInsetPx: Float,
    centerGapPx: Float,
    basketProtrudePx: Float,
    tierCount: Int,
    tierStepPx: Float,
    cardHeightPx: Float,
    visibleThreeTierHeightPx: Float,
    scrollOffsetPx: Float,
    yClipTop: Float,
    yClipBottom: Float,
    yawDegrees: Float,
    centerX: Float,
    centerY: Float,
    cameraDistanceZ: Float,
    frontNormScale: Float,
    strokePx: Float,
    depthAlpha: Float,
    castFrontRetainBarShadow: Boolean = false,
    enableDynamicChromeSpecularSweep: Boolean = true,
    enableFrontRetainSoftSpreadShadow: Boolean = true,
    enableBasketWeldGlints: Boolean = true,
    thermalBudget: RackThermalRenderBudget = RackThermalPerformanceContract.FULL_BUDGET,
    enableDualFrequencyChromeOptics: Boolean = true,
) {
    fun projFace(u: Float, y: Float, w: Float): RackProjectedPoint =
        PostcardRackContract.projectRackPoint(
            point = faceLocalToRackPoint(sideIndex, u, y, w),
            yawDegrees = yawDegrees,
            centerX = centerX,
            centerY = centerY,
            cameraDistanceZ = cameraDistanceZ,
            frontNormScale = frontNormScale,
        )

    val wInner = halfPrismPx
    val wOuter = halfPrismPx + basketProtrudePx
    val (leftSpan, rightSpan) = PostcardRack3DMetrics.computeDualPocketHorizontalSpans(
        halfPrismPx = halfPrismPx,
        pocketInsetPx = pocketInsetPx,
        centerGapPx = centerGapPx,
    )
    val (uLeftOuter, uLeftInner) = leftSpan
    val (uRightInner, uRightOuter) = rightSpan

    for (tierIndex in 0 until tierCount) {
        val yCardBottom = -visibleThreeTierHeightPx * 0.5f + tierIndex * tierStepPx + cardHeightPx - scrollOffsetPx
        if (yCardBottom < yClipTop || yCardBottom > yClipBottom) continue

        val yBottomBar = yCardBottom + 2.5f
        val yRetainBar = (yCardBottom - cardHeightPx * PostcardRack3DMetrics.FRONT_RETAIN_BAR_HEIGHT_RATIO).coerceAtLeast(yClipTop)

        // 视口边缘柔和渐隐，防止滚动时丝框生硬跳出
        val edgeFadeTop = ((yCardBottom - yClipTop) / (cardHeightPx * 0.35f)).coerceIn(0f, 1f)
        val edgeFadeBottom = ((yClipBottom - yCardBottom) / (cardHeightPx * 0.20f)).coerceIn(0f, 1f)
        val tierAlpha = depthAlpha * minOf(edgeFadeTop, edgeFadeBottom)
        if (tierAlpha <= 0.04f) continue

        // 贯通左右的底部承托横丝与两侧外折臂
        val bLeftIn = projFace(-halfPrismPx, yBottomBar, wInner)
        val bLeftOut = projFace(-halfPrismPx, yBottomBar, wOuter)
        val bRightOut = projFace(halfPrismPx, yBottomBar, wOuter)
        val bRightIn = projFace(halfPrismPx, yBottomBar, wInner)

        // 左列独立 U 形兜框（u ∈ [uLeftOuter, uLeftInner]，中轴侧向内折回）
        val blOuterOut = projFace(uLeftOuter, yBottomBar, wOuter)
        val blInnerOut = projFace(uLeftInner, yBottomBar, wOuter)
        val rlOuterIn = projFace(uLeftOuter, yRetainBar, wInner)
        val rlOuterOut = projFace(uLeftOuter, yRetainBar, wOuter)
        val rlInnerOut = projFace(uLeftInner, yRetainBar, wOuter)
        val rlInnerIn = projFace(uLeftInner, yRetainBar, wInner)

        // 右列独立 U 形兜框（u ∈ [uRightInner, uRightOuter]，中轴侧向内折回）
        val brInnerOut = projFace(uRightInner, yBottomBar, wOuter)
        val brOuterOut = projFace(uRightOuter, yBottomBar, wOuter)
        val rrInnerIn = projFace(uRightInner, yRetainBar, wInner)
        val rrInnerOut = projFace(uRightInner, yRetainBar, wOuter)
        val rrOuterOut = projFace(uRightOuter, yRetainBar, wOuter)
        val rrOuterIn = projFace(uRightOuter, yRetainBar, wInner)

        val wirePairs = listOf(
            // 贯通底部承托丝框
            bLeftIn to bLeftOut,
            bLeftOut to bRightOut,
            bRightOut to bRightIn,
            // 左列独立 U 形前景兜框（左右立柱 + 前挡丝 + 两侧回折臂）
            blOuterOut to rlOuterOut,
            blInnerOut to rlInnerOut,
            rlOuterIn to rlOuterOut,
            rlOuterOut to rlInnerOut,
            rlInnerOut to rlInnerIn,
            // 右列独立 U 形前景兜框（左右立柱 + 前挡丝 + 两侧回折臂）
            brInnerOut to rrInnerOut,
            brOuterOut to rrOuterOut,
            rrInnerIn to rrInnerOut,
            rrInnerOut to rrOuterOut,
            rrOuterOut to rrOuterIn,
        )

        // 正面可见层前挡丝投射在明信片表面的落纸接触影（正下方偏移 2.5dp，#2A1B0E @ 0.30f，柔和扩散 2.5dp），呈现卡片插在钢丝后方的真 3D 物理纵深
        if (castFrontRetainBarShadow) {
            val frontRetainSegments = listOf(
                rlOuterOut to rlInnerOut,
                rrInnerOut to rrOuterOut,
            )
            val castOffsetYPx = 2.5.dp.toPx()
            val castSpreadPx = 2.5.dp.toPx()
            frontRetainSegments.forEach { (p1, p2) ->
                val avgScale = ((p1.scale + p2.scale) * 0.5f).coerceIn(0.72f, 1.12f)
                val yOff = castOffsetYPx * avgScale
                // 外层 2.5dp 柔和扩散影（MODERATE / SEVERE+ 热降级收敛以减少重叠描边）
                if (enableFrontRetainSoftSpreadShadow) {
                    drawLine(
                        color = Color(0xFF2A1B0E).copy(alpha = 0.14f * tierAlpha),
                        start = Offset(p1.x + 0.6f, p1.y + yOff),
                        end = Offset(p2.x + 0.6f, p2.y + yOff),
                        strokeWidth = (strokePx + castSpreadPx * 2f) * avgScale,
                        cap = StrokeCap.Round,
                    )
                }
                // 核心暖褐落纸影（#2A1B0E @ 0.30f）
                drawLine(
                    color = Color(0xFF2A1B0E).copy(alpha = 0.30f * tierAlpha),
                    start = Offset(p1.x + 0.4f, p1.y + yOff),
                    end = Offset(p2.x + 0.4f, p2.y + yOff),
                    strokeWidth = (strokePx + castSpreadPx * 0.85f) * avgScale,
                    cap = StrokeCap.Round,
                )
                // 贴丝内层暖棕接触微影（+1.2px, +2.6px，兼容既有材质光影契约）
                if (enableFrontRetainSoftSpreadShadow) {
                    drawLine(
                        color = Color(0xFF281C10).copy(alpha = 0.24f * tierAlpha),
                        start = Offset(p1.x + 1.2f, p1.y + 2.6f),
                        end = Offset(p2.x + 1.2f, p2.y + 2.6f),
                        strokeWidth = strokePx * 1.55f * avgScale,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }

        wirePairs.forEach { (p1, p2) ->
            val avgScale = ((p1.scale + p2.scale) * 0.5f).coerceIn(0.72f, 1.12f)
            drawChromeWireSegment(
                start = Offset(p1.x, p1.y),
                end = Offset(p2.x, p2.y),
                strokePx = strokePx * avgScale,
                depthAlpha = tierAlpha,
                yawDegrees = yawDegrees,
                enableDynamicChromeSpecularSweep = enableDynamicChromeSpecularSweep,
                thermalBudget = thermalBudget,
                enableDualFrequencyChromeOptics = enableDualFrequencyChromeOptics,
            )
        }

        // 3D 镀铬托篮底部左右拐角焊点 1.6.dp 暖白镜面珠光（与 yaw 动态流光 ±0.16f 平滑联动；MODERATE / SEVERE+ 热降级收敛）
        if (enableBasketWeldGlints) {
            val weldGlintRadiusPx = PostcardRack3DMetrics.BASKET_CORNER_WELD_GLINT_RADIUS_DP.dp.toPx()
            val weldJoints = listOf(
                Triple(bLeftOut, true, 1.0f),
                Triple(bRightOut, false, 1.0f),
                Triple(blInnerOut, true, 0.78f),
                Triple(brInnerOut, false, 0.78f),
            )
            weldJoints.forEach { (joint, isLeftCorner, intensityScale) ->
                val jointScale = joint.scale.coerceIn(0.72f, 1.12f)
                val radius = (weldGlintRadiusPx * jointScale).coerceAtLeast(1.2f)
                val glintAlpha = PostcardRack3DMetrics.computeBasketCornerWeldGlintAlpha(
                    yawDegrees = yawDegrees,
                    isLeftCorner = isLeftCorner,
                    depthAlpha = tierAlpha * intensityScale,
                )
                if (glintAlpha > 0.02f) {
                    val center = Offset(joint.x - 0.35f, joint.y - 0.35f)
                    if (enableDualFrequencyChromeOptics) {
                        val warmRimAlpha = RackPaperEdgeAndChromeOpticsSpec.computeCornerWeldWarmGoldRimAlpha(
                            glintAlpha = glintAlpha,
                            thermalBudget = thermalBudget,
                        )
                        if (warmRimAlpha > 0.01f) {
                            val warmCenter = Offset(joint.x + 0.35f, joint.y + 0.35f)
                            val warmRadius = radius * 1.45f
                            val warmColor = Color(RackPaperEdgeAndChromeOpticsSpec.CHROME_WARM_AMBIENT_COLOR_ARGB)
                            drawCircle(
                                brush = Brush.radialGradient(
                                    0.0f to warmColor.copy(alpha = warmRimAlpha),
                                    0.55f to warmColor.copy(alpha = warmRimAlpha * 0.42f),
                                    1.0f to Color.Transparent,
                                    center = warmCenter,
                                    radius = warmRadius,
                                ),
                                radius = warmRadius,
                                center = warmCenter,
                            )
                        }
                    }
                    val glintBrush = Brush.radialGradient(
                        0.0f to PostcardRack3DMetrics.CHROME_WELD_PEARL_HIGHLIGHT.copy(alpha = glintAlpha),
                        0.48f to PostcardRack3DMetrics.CHROME_WIRE_HIGHLIGHT.copy(alpha = glintAlpha * 0.58f),
                        1.0f to Color.Transparent,
                        center = center,
                        radius = radius,
                    )
                    drawCircle(
                        brush = glintBrush,
                        radius = radius,
                        center = center,
                    )
                }
            }
        }
    }
}

/**
 * 3D 棱柱单个面的明信片网格层（与统一 3D 透视金属骨架严丝合缝对齐；高频旋转与滚动延迟至 graphicsLayer 读取，零重组）。
 */
@Composable
private fun RackFacePrismLayer(
    sideIndex: Int,
    rackYawDegreesProvider: () -> Float,
    scrollOffsetPxProvider: () -> Float,
    memories: List<MemoryRecord>,
    tierCount: Int,
    faceWidthDp: Dp,
    cardWidthDp: Dp,
    cardHeightDp: Dp,
    colGapDp: Dp,
    rodInsetDp: Dp,
    tierGapDp: Dp,
    visibleHeightDp: Dp,
    rackTopOffsetDp: Dp,
    maxScrollPx: Float,
    prismRadiusPx: Float,
    cameraDistanceZPx: Float,
    frontNormScale: Float,
    pulledOutRecordId: String?,
    developingRecordId: String?,
    developingPhotoIds: List<String>,
    developProgressForId: (String) -> Float,
    timeSecondsProvider: () -> Float,
    enablePixelDevelop: Boolean,
    rackInteractive: Boolean,
    tactile: TactileEngine? = null,
    playingVoiceRecordId: String? = null,
    reduceMotion: Boolean = false,
    onPulledOutSlotRectMeasured: ((Rect) -> Unit)? = null,
    onInteractiveSlotBoundsProviderChanged: ((String, (() -> Rect?)?) -> Unit)? = null,
    onLongPressVoiceCard: ((MemoryRecord) -> Unit)? = null,
    onSelectPostcard: (MemoryRecord, Rect?) -> Unit,
    enablePaperEdgeAndChromeOptics: Boolean = true,
    enableRarityGyroSheen: Boolean = true,
    tiltXProvider: (() -> Float)? = null,
    tiltYProvider: (() -> Float)? = null,
    thermalBudgetProvider: () -> RackThermalRenderBudget = { RackThermalPerformanceContract.FULL_BUDGET },
    onCompositionObserved: (() -> Unit)? = null,
) {
    if (onCompositionObserved != null) {
        SideEffect { onCompositionObserved() }
    }
    val density = LocalDensity.current

    fun computeCurrentPose(): RackSideRenderPose {
        val effectiveYaw = rackYawDegreesProvider() + PostcardRack3DMetrics.SHOWCASE_BASE_YAW_OFFSET_DEG
        val relativeYaw = PostcardRackContract.normalizeAngleSigned(sideIndex * 90f - effectiveYaw)
        val rad = Math.toRadians(relativeYaw.toDouble())
        return RackSideRenderPose(
            sideIndex = sideIndex,
            relativeYawDeg = relativeYaw,
            zDepth = cos(rad).toFloat(),
            horizontalSin = sin(rad).toFloat(),
            isBackFacing = abs(relativeYaw) > 90f,
        )
    }

    // 仅在离散阈值跨越（±90° 正反切换、±60° 分层桶、±42° 侧缘暗化、滚动跨越整层）时触发极少数重组
    val isBackFacing by remember(sideIndex, rackYawDegreesProvider) {
        derivedStateOf { computeCurrentPose().isBackFacing }
    }
    val isSideEdge by remember(sideIndex, rackYawDegreesProvider) {
        derivedStateOf {
            val p = computeCurrentPose()
            !p.isBackFacing && abs(p.relativeYawDeg) > 42f
        }
    }
    val sideCoreOnStartEdge by remember(sideIndex, rackYawDegreesProvider) {
        derivedStateOf {
            computeCurrentPose().relativeYawDeg >= 0f
        }
    }
    val relativeYawDegreesProvider = remember(sideIndex, rackYawDegreesProvider) {
        { computeCurrentPose().relativeYawDeg }
    }
    val zDepthProvider = remember(sideIndex, rackYawDegreesProvider) {
        { computeCurrentPose().zDepth }
    }
    val interactive by remember(sideIndex, rackInteractive, rackYawDegreesProvider) {
        derivedStateOf {
            val p = computeCurrentPose()
            rackInteractive && !p.isBackFacing && abs(p.relativeYawDeg) < 60f
        }
    }
    // 离散 zIndex 分层（背面 10 / 侧面 30 / 正面 50），避免每帧 zDepth 浮点微变触发重组
    val zIndexOrder by remember(sideIndex, rackYawDegreesProvider) {
        derivedStateOf {
            val p = computeCurrentPose()
            when {
                p.isBackFacing -> 10f
                abs(p.relativeYawDeg) >= 60f -> 30f
                else -> 50f
            }
        }
    }

    // 仅渲染当前视口附近的层（含上下各 1 层缓冲），保障百张以上藏品流畅滚动
    val tierStepPx = with(density) { (cardHeightDp + tierGapDp).toPx() }
    val firstVisibleTier by remember(tierStepPx) {
        derivedStateOf {
            if (tierStepPx > 1f) {
                (scrollOffsetPxProvider() / tierStepPx).toInt().coerceAtLeast(0)
            } else {
                0
            }
        }
    }
    val renderStartTier = (firstVisibleTier - 1).coerceAtLeast(0)
    val renderEndTier = (firstVisibleTier + PostcardRackContract.DEFAULT_TIERS + 1).coerceAtMost(tierCount - 1)

    val hasVerticalOverflow = tierCount > PostcardRackContract.DEFAULT_TIERS
    val needTopFeather by remember(hasVerticalOverflow) {
        derivedStateOf { hasVerticalOverflow && scrollOffsetPxProvider() > 1f }
    }
    val needBottomFeather by remember(hasVerticalOverflow, maxScrollPx) {
        derivedStateOf { hasVerticalOverflow && scrollOffsetPxProvider() < (maxScrollPx - 1f).coerceAtLeast(0f) }
    }
    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier
            .zIndex(zIndexOrder)
            .padding(top = rackTopOffsetDp)
            .fillMaxWidth()
            .height(visibleHeightDp)
            .graphicsLayer {
                val pose = computeCurrentPose()
                val z3d = prismRadiusPx * pose.zDepth
                val perspScale = (cameraDistanceZPx / (cameraDistanceZPx - z3d)) * frontNormScale
                val tx = prismRadiusPx * pose.horizontalSin * perspScale
                val tyPerspective = PostcardRackContract.computeFacePerspectiveOffsetY(
                    zDepth = pose.zDepth,
                    prismRadiusPx = prismRadiusPx,
                    perspScale = perspScale,
                )
                val faceAlpha = if (pose.isBackFacing) {
                    (0.60f + 0.16f * (1f + pose.zDepth)).coerceIn(0.54f, 0.76f)
                } else {
                    (0.86f + 0.14f * pose.zDepth).coerceIn(0.84f, 1f)
                }
                translationX = tx
                translationY = tyPerspective
                scaleX = perspScale
                scaleY = perspScale
                rotationY = PostcardRackContract.computeVisualRotationY(pose)
                cameraDistance = PostcardRackContract.computeFaceLayerCameraDistance(cameraDistanceZPx, z3d)
                alpha = faceAlpha
                clip = false
                if (needTopFeather || needBottomFeather) {
                    compositingStrategy = CompositingStrategy.Offscreen
                }
            }
            .then(if (hasVerticalOverflow) Modifier.clipToBounds() else Modifier)
            .then(
                if (needTopFeather || needBottomFeather) {
                    Modifier.drawWithContent {
                        drawContent()
                        val topStop = if (needTopFeather) 0.08f else 0.0f
                        val bottomStop = if (needBottomFeather) 0.92f else 1.0f
                        drawRect(
                            brush = Brush.verticalGradient(
                                0.0f to if (needTopFeather) Color.Transparent else Color.Black,
                                topStop to Color.Black,
                                bottomStop to Color.Black,
                                1.0f to if (needBottomFeather) Color.Transparent else Color.Black,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxWidth()
                .height((cardHeightDp + tierGapDp) * tierCount + 16.dp)
                .graphicsLayer {
                    translationY = -scrollOffsetPxProvider()
                    clip = false
                },
        ) {
            for (tierIndex in renderStartTier..renderEndTier) {
                val tierTopDp = (cardHeightDp + tierGapDp) * tierIndex
                Row(
                    horizontalArrangement = Arrangement.spacedBy(colGapDp),
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = tierTopDp)
                        .width(faceWidthDp)
                        .padding(horizontal = rodInsetDp),
                ) {
                    for (colIndex in 0 until PostcardRackContract.COLUMNS_PER_SIDE) {
                        val photoIndex = PostcardRackContract.photoIndexForSlot(
                            sideIndex = sideIndex,
                            tierIndex = tierIndex,
                            columnIndex = colIndex,
                        )
                        val record = memories.getOrNull(photoIndex)
                        val isPulledOut = record != null && record.id == pulledOutRecordId
                        // 显影进度与时钟 100% 下沉至 graphicsLayer 延迟读取，禁止在组合期解包 developProgressForId 触发全架重组
                        val isDeveloping = enablePixelDevelop &&
                            record != null &&
                            !isBackFacing &&
                            (record.id == developingRecordId || record.id in developingPhotoIds)
                        val slotRecordId = record?.id
                        val slotDevelopProgressProvider = remember(slotRecordId, developProgressForId) {
                            { if (slotRecordId != null) developProgressForId(slotRecordId) else 1f }
                        }

                        RackPostcardSlot(
                            record = if (isPulledOut) null else record,
                            photoIndex = photoIndex,
                            tierIndex = tierIndex,
                            columnIndex = colIndex,
                            cardWidthDp = cardWidthDp,
                            cardHeightDp = cardHeightDp,
                            isBackFacing = isBackFacing,
                            isSideEdge = isSideEdge,
                            sideCoreOnStartEdge = sideCoreOnStartEdge,
                            relativeYawDegreesProvider = relativeYawDegreesProvider,
                            zDepthProvider = zDepthProvider,
                            rackYawDegreesProvider = rackYawDegreesProvider,
                            scrollOffsetPxProvider = scrollOffsetPxProvider,
                            isPulledOut = isPulledOut,
                            isDeveloping = isDeveloping,
                            developProgressProvider = slotDevelopProgressProvider,
                            timeSecondsProvider = timeSecondsProvider,
                            interactive = interactive,
                            tactile = tactile,
                            playingVoiceRecordId = playingVoiceRecordId,
                            reduceMotion = reduceMotion,
                            enablePaperEdgeAndChromeOptics = enablePaperEdgeAndChromeOptics,
                            enableRarityGyroSheen = enableRarityGyroSheen,
                            tiltXProvider = tiltXProvider,
                            tiltYProvider = tiltYProvider,
                            thermalBudgetProvider = thermalBudgetProvider,
                            onPulledOutSlotRectMeasured = onPulledOutSlotRectMeasured,
                            onInteractiveSlotBoundsProviderChanged = onInteractiveSlotBoundsProviderChanged,
                            onLongPressVoiceCard = onLongPressVoiceCard,
                            onSelectPostcard = onSelectPostcard,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 单个明信片槽位：实体暖白窄纸边明信片（或背面牛皮卡纸 / 空槽），外侧由统一 3D 镀铬金属托篮承托。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RackPostcardSlot(
    record: MemoryRecord?,
    photoIndex: Int,
    tierIndex: Int = 0,
    columnIndex: Int = 0,
    cardWidthDp: Dp,
    cardHeightDp: Dp,
    isBackFacing: Boolean,
    isSideEdge: Boolean,
    sideCoreOnStartEdge: Boolean = true,
    relativeYawDegreesProvider: () -> Float = { 0f },
    zDepthProvider: () -> Float = { -1f },
    rackYawDegreesProvider: () -> Float = { 0f },
    scrollOffsetPxProvider: () -> Float = { 0f },
    isPulledOut: Boolean = false,
    isDeveloping: Boolean,
    developProgressProvider: () -> Float,
    timeSecondsProvider: () -> Float,
    interactive: Boolean,
    tactile: TactileEngine? = null,
    playingVoiceRecordId: String? = null,
    reduceMotion: Boolean = false,
    enablePaperEdgeAndChromeOptics: Boolean = true,
    enableRarityGyroSheen: Boolean = true,
    tiltXProvider: (() -> Float)? = null,
    tiltYProvider: (() -> Float)? = null,
    thermalBudgetProvider: () -> RackThermalRenderBudget = { RackThermalPerformanceContract.FULL_BUDGET },
    onPulledOutSlotRectMeasured: ((Rect) -> Unit)? = null,
    onInteractiveSlotBoundsProviderChanged: ((String, (() -> Rect?)?) -> Unit)? = null,
    onLongPressVoiceCard: ((MemoryRecord) -> Unit)? = null,
    onSelectPostcard: (MemoryRecord, Rect?) -> Unit,
) {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var wasPressed by remember { mutableStateOf(false) }
    LaunchedEffect(isPressed) {
        if (isPressed && !wasPressed && interactive && record != null) {
            tactile?.haptic(HapticCue.TICK)
        }
        wasPressed = isPressed
    }
    val isSlotPressed = isPressed && interactive && record != null
    val pressLiftDpState = animateFloatAsState(
        targetValue = if (isSlotPressed) -6f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 480f),
        label = "rackSlotPressLift",
    )
    val pressScaleState = animateFloatAsState(
        targetValue = if (isSlotPressed) 0.985f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 480f),
        label = "rackSlotPressScale",
    )
    var slotLayoutCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var cardLayoutCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    fun resolveLiveSlotBoundsInRoot(): Rect? {
        val fromSlot = slotLayoutCoordinates
            ?.takeIf { it.isAttached }
            ?.boundsInRoot()
            ?.takeIf { it.width > 10f }
        if (fromSlot != null) return fromSlot
        return cardLayoutCoordinates
            ?.takeIf { it.isAttached }
            ?.boundsInRoot()
            ?.takeIf { it.width > 10f }
    }

    // 当该槽位处于抽出态且面向前侧时，实时响应书架旋转归正与滚动偏移变化，现场通过 LayoutCoordinates.boundsInRoot() 精确回传终点矩形
    LaunchedEffect(isPulledOut, isBackFacing, slotLayoutCoordinates) {
        if (!isPulledOut || isBackFacing) return@LaunchedEffect
        snapshotFlow { rackYawDegreesProvider() to scrollOffsetPxProvider() }
            .collect {
                withFrameNanos { }
                val liveBounds = resolveLiveSlotBoundsInRoot()
                if (liveBounds != null) {
                    onPulledOutSlotRectMeasured?.invoke(liveBounds)
                }
            }
    }

    // 注册正面可交互槽位的按需根坐标查询闭包（零每帧重组，抬手瞬间实时读取最新 3D 变换矩阵投影矩形）
    DisposableEffect(record?.id, interactive, isBackFacing, isPulledOut, onInteractiveSlotBoundsProviderChanged) {
        val activeId = record?.id
        if (activeId != null && interactive && !isBackFacing && !isPulledOut) {
            onInteractiveSlotBoundsProviderChanged?.invoke(activeId) { resolveLiveSlotBoundsInRoot() }
        }
        onDispose {
            if (activeId != null) {
                onInteractiveSlotBoundsProviderChanged?.invoke(activeId, null)
            }
        }
    }

    val hasValidVoice = record?.voiceMemoPath?.isNotBlank() == true
    val isVoicePlaying = hasValidVoice && record?.id != null && record.id == playingVoiceRecordId
    val canLongPressVoice = hasValidVoice && onLongPressVoiceCard != null
    val voiceSpinDegState = remember(record?.id) { mutableFloatStateOf(0f) }
    LaunchedEffect(isVoicePlaying, reduceMotion) {
        if (!isVoicePlaying || reduceMotion) {
            voiceSpinDegState.floatValue = 0f
            return@LaunchedEffect
        }
        var elapsedSec = 0f
        var lastNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = now
                elapsedSec += dt
                voiceSpinDegState.floatValue = PostcardRack3DMetrics.computeInlineVoiceVinylRotationDeg(
                    elapsedSeconds = elapsedSec,
                    reduceMotion = false,
                )
            }
        }
    }

    val cardShape = RoundedCornerShape(1.5.dp)
    val a11yLabel = remember(photoIndex, record?.note) {
        val note = record?.note.orEmpty()
        if (note.isNotBlank()) {
            "第 ${photoIndex + 1} 张明信片：${note.take(20)}"
        } else {
            "第 ${photoIndex + 1} 张明信片"
        }
    }
    val longPressVoiceLabel = if (isVoicePlaying) {
        PostcardRack3DMetrics.A11Y_LONG_PRESS_STOP_VOICE
    } else {
        PostcardRack3DMetrics.A11Y_LONG_PRESS_PLAY_VOICE
    }
    // 点击与无障碍语义锚定在稳定槽位外层容器（位于 pressLiftDp 视觉上浮层之前），避免按压瞬间热区偏移取消点击
    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = Modifier
            .width(cardWidthDp)
            .height(cardHeightDp)
            .onGloballyPositioned { coords ->
                slotLayoutCoordinates = coords
                if (isPulledOut && !isBackFacing && coords.isAttached) {
                    val bounds = coords.boundsInRoot()
                    if (bounds.width > 10f) {
                        onPulledOutSlotRectMeasured?.invoke(bounds)
                    }
                }
            }
            .then(
                if (record != null && interactive && !isBackFacing) {
                    val triggerLongPressVoice: () -> Unit = {
                        tactile?.feedback(
                            MechanicalSound.VELVET_LATCH,
                            HapticCue.CLICK,
                            volume = 0.50f,
                        )
                        onLongPressVoiceCard?.invoke(record)
                    }
                    Modifier
                        .semantics(mergeDescendants = true) {
                            contentDescription = a11yLabel
                            role = Role.Button
                            onClick(label = "抽出查看明信片") {
                                onSelectPostcard(record, resolveLiveSlotBoundsInRoot())
                                true
                            }
                            if (canLongPressVoice) {
                                onLongClick(label = longPressVoiceLabel) {
                                    triggerLongPressVoice()
                                    true
                                }
                            }
                        }
                        .then(
                            if (canLongPressVoice) {
                                Modifier.combinedClickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                    onLongClickLabel = longPressVoiceLabel,
                                    onLongClick = triggerLongPressVoice,
                                    onClick = { onSelectPostcard(record, resolveLiveSlotBoundsInRoot()) },
                                )
                            } else {
                                Modifier.clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                    onClick = { onSelectPostcard(record, resolveLiveSlotBoundsInRoot()) },
                                )
                            },
                        )
                } else {
                    Modifier
                },
            ),
    ) {
        if (record != null) {
            if (isBackFacing) {
                // 背面视角：透过前排缝隙隐约可见温润暖米棉纸背面、复古邮票剪影与极细地址横线（同步施加统一 3D 梯形后仰与 35° 斜靠）
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .width(cardWidthDp)
                        .height(cardHeightDp)
                        .rackSlotPerspectiveTilt(relativeYawDegreesProvider)
                        .clip(cardShape)
                        .background(Color(0xFFE5DAC8)),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.pbr_postcard_kraft_back),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = 0.78f },
                    )
                    Image(
                        painter = painterResource(id = R.drawable.pbr_postcard_stamp_frame),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 7.dp, end = 5.dp)
                            .width(cardWidthDp * 0.42f)
                            .graphicsLayer { alpha = 0.62f },
                    )
                    Column(
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = cardHeightDp * 0.46f, end = 6.dp)
                            .width(cardWidthDp * 0.56f),
                    ) {
                        repeat(3) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(0.8.dp)
                                    .background(Color(0xFF7B6956).copy(alpha = 0.24f)),
                            )
                        }
                    }
                    // 随 zDepth 连续平滑衰减的后排空气透视压暗层（0.10f..0.19f，于 graphicsLayer 零重组驱动；SEVERE+ 热保帧关闭）
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                if (thermalBudgetProvider().enableSecondaryAmbientShading) {
                                    alpha = PostcardRack3DMetrics.computeBackFacingDepthShadeAlpha(zDepthProvider())
                                } else {
                                    alpha = 0f
                                }
                            }
                            .background(Color(0xFF5C4A36)),
                    )
                }
            } else {
                val dissolveShader = remember(isDeveloping) {
                    if (isDeveloping) PhotoDissolveRebuildShader.createRuntimeShaderOrNull() else null
                }
                val request = remember(record.photoPath) {
                    ImageRequest.Builder(context)
                        .data(File(record.photoPath))
                        .size(480)
                        .precision(Precision.INEXACT)
                        .crossfade(false)
                        .build()
                }

                // 外层绕底缘锚点施加统一 3D 透视后仰单应变换（0° 呈现 5% 上窄下宽梯形收窄，35° 呈现 7.2° 向中轴后仰夹角，底缘 100% 贴合水平底丝，零重组）
                Box(
                    contentAlignment = Alignment.TopCenter,
                    modifier = Modifier
                        .width(cardWidthDp)
                        .height(cardHeightDp)
                        .rackSlotPerspectiveTilt(relativeYawDegreesProvider),
                ) {
                // 1. 背靠接触 AO：卡背后侧投射 #24160A @ 0.28f（6dp 柔化）压实于背丝与中轴之间
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .width(cardWidthDp)
                        .height(cardHeightDp)
                        .drawWithContent {
                            val yawDeg = relativeYawDegreesProvider()
                            val towardPoleSign = if (yawDeg < 0f) 1f else if (yawDeg > 0f) -1f else 0.35f
                            val pressLiftDp = pressLiftDpState.value
                            val pressScale = pressScaleState.value
                            val pressLiftPx = pressLiftDp.dp.toPx()
                            val shiftXPx = towardPoleSign * 4.5.dp.toPx()
                            val shiftYPx = pressLiftPx + 3.2.dp.toPx()
                            withTransform({
                                translate(
                                    left = shiftXPx,
                                    top = shiftYPx,
                                )
                                scale(
                                    scaleX = pressScale * 1.04f,
                                    scaleY = pressScale * 1.02f,
                                    pivot = Offset(size.width * 0.5f, size.height),
                                )
                            }) {
                                this@drawWithContent.drawContent()
                            }
                        }
                        .drawWithCache {
                            val spreadPx = 6.dp.toPx()
                            val backAoCore = Color(0xFF24160A)
                            val backAoBrush = Brush.verticalGradient(
                                0.0f to backAoCore.copy(alpha = 0.22f),
                                0.45f to backAoCore.copy(alpha = 0.28f),
                                0.88f to backAoCore.copy(alpha = 0.28f),
                                1.0f to Color.Transparent,
                            )
                            val backAoHaloBrush = Brush.verticalGradient(
                                0.0f to backAoCore.copy(alpha = 0.10f),
                                0.55f to backAoCore.copy(alpha = 0.14f),
                                1.0f to Color.Transparent,
                            )
                            onDrawBehind {
                                if (thermalBudgetProvider().enableCardBackAoHalo) {
                                    drawRoundRect(
                                        brush = backAoHaloBrush,
                                        topLeft = Offset(-spreadPx * 0.5f, -spreadPx * 0.25f),
                                        size = Size(size.width + spreadPx, size.height + spreadPx * 0.5f),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(spreadPx),
                                    )
                                }
                                drawRoundRect(
                                    brush = backAoBrush,
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),
                                )
                            }
                        },
                )

                // 2. 高对比三层 350gsm 厚卡纸切面（0° 双棱厚顶边 2.6dp + 35° 三层牛皮纸芯侧缘切面 3.2~4.2dp，绝不与白边融色）
                val slabDepthPx = with(LocalDensity.current) { PostcardRackContract.SLOT_CARD_SLAB_DEPTH_DP.dp.toPx() }
                val restSlabOffsetXPx = with(LocalDensity.current) { PostcardRackContract.SLOT_CARD_REST_SLAB_OFFSET_X_DP.dp.toPx() }
                val restSlabOffsetYPx = with(LocalDensity.current) { PostcardRackContract.SLOT_CARD_REST_SLAB_OFFSET_Y_DP.dp.toPx() }
                val topBevelDepthPx = with(LocalDensity.current) { PostcardRackContract.SLOT_CARD_TOP_BEVEL_DEPTH_DP.dp.toPx() }
                // 0° 顶缘厚切面（2.6dp，#E6DAC7 切面底色 + 后棱 #A9957B @ 0.70f，衔接正面顶缘前棱 #FFFFFF @ 0.80f 形成清晰双棱）
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .width(cardWidthDp)
                        .height(cardHeightDp)
                        .drawWithContent {
                            val yawDeg = relativeYawDegreesProvider()
                            val edgeShiftPx = -PostcardRackContract.computePostcardSlabEdgeShiftPx(
                                rotationYDeg = yawDeg,
                                slabDepthPx = slabDepthPx * 0.55f,
                            )
                            val pressLiftDp = pressLiftDpState.value
                            val pressScale = pressScaleState.value
                            val topPx = pressLiftDp.dp.toPx() - topBevelDepthPx
                            withTransform({
                                translate(
                                    left = edgeShiftPx,
                                    top = topPx,
                                )
                                scale(
                                    scaleX = pressScale,
                                    scaleY = pressScale,
                                    pivot = Offset(size.width * 0.5f, size.height),
                                )
                            }) {
                                this@drawWithContent.drawContent()
                            }
                        }
                        .clip(cardShape)
                        .background(Color(0xFFE6DAC7))
                        .drawWithCache {
                            val ridgePx = 0.8.dp.toPx()
                            val seamPx = 0.55.dp.toPx()
                            val backRidgeColor = Color(0xFFA9957B).copy(alpha = 0.70f)
                            val midToneColor = Color(0xFFD4C4AE).copy(alpha = 0.45f)
                            val boostedBackRidgeBase = Color(RackPaperEdgeAndChromeOpticsSpec.TOP_BACK_RIDGE_COLOR_ARGB)
                            val boostedMidToneBase = Color(RackPaperEdgeAndChromeOpticsSpec.TOP_MID_TONE_COLOR_ARGB)
                            val microShadowBase = Color(RackPaperEdgeAndChromeOpticsSpec.PAPER_EDGE_MICRO_SHADOW_COLOR_ARGB)
                            onDrawBehind {
                                if (enablePaperEdgeAndChromeOptics) {
                                    val yawDeg = relativeYawDegreesProvider()
                                    val ridgeAlpha = RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeTopBackRidgeAlpha(yawDeg)
                                    val midAlpha = RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeTopMidToneAlpha(yawDeg)
                                    val microAlpha = RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeMicroContactShadowAlpha(
                                        yawDeg = yawDeg,
                                        thermalBudget = thermalBudgetProvider(),
                                    )
                                    // 后棱暖褐卡纸棱线（0°..18° 柔和加强，白底明信片清晰可辨）
                                    drawRect(
                                        color = boostedBackRidgeBase.copy(alpha = ridgeAlpha),
                                        topLeft = Offset.Zero,
                                        size = Size(size.width, ridgePx),
                                    )
                                    // 切面纤维暖牛皮中带
                                    drawRect(
                                        color = boostedMidToneBase.copy(alpha = midAlpha),
                                        topLeft = Offset(0f, ridgePx),
                                        size = Size(size.width, (topBevelDepthPx - ridgePx).coerceAtLeast(0.5f)),
                                    )
                                    // 顶缘切面与象牙白表层前棱间的微接触暗线（受热预算门控）
                                    if (microAlpha > 0.005f) {
                                        drawRect(
                                            color = microShadowBase.copy(alpha = microAlpha * 0.75f),
                                            topLeft = Offset(0f, (topBevelDepthPx - seamPx).coerceAtLeast(ridgePx)),
                                            size = Size(size.width, seamPx),
                                        )
                                    }
                                } else {
                                    // 后棱清晰暗暖边（#A9957B @ 0.70f）
                                    drawRect(
                                        color = backRidgeColor,
                                        topLeft = Offset.Zero,
                                        size = Size(size.width, ridgePx),
                                    )
                                    // 切面纤维微压暗带
                                    drawRect(
                                        color = midToneColor,
                                        topLeft = Offset(0f, ridgePx),
                                        size = Size(size.width, (topBevelDepthPx - ridgePx).coerceAtLeast(0.5f)),
                                    )
                                }
                            }
                        },
                )
                // 三层 350gsm 侧缘立体切面（随 |sin(effectiveYaw)| 朝中心主轴方向展开 3.2~4.2dp）：
                // 背面牛皮层 #8D765B（25%）→ 中层 350gsm 暖牛皮纸芯 #B59E82（55%，显著暗于白边）→ 外层暖棉纸 #DFD3C0（20%）
                val threePlySpecs = listOf(
                    1.00f to Color(0xFF8D765B), // 背面牛皮层（75%..100%，25%）
                    0.75f to Color(0xFFB59E82), // 中层 350gsm 暖牛皮纸芯（20%..75%，55%）
                    0.20f to Color(0xFFDFD3C0), // 外层暖棉纸（0%..20%，20%）
                )
                threePlySpecs.forEach { (layerFactor, plyColor) ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .width(cardWidthDp)
                            .height(cardHeightDp)
                            .drawWithContent {
                                val yawDeg = relativeYawDegreesProvider()
                                // 负号确保厚度沿卡片法线反方向（向中心主轴背侧）真实挤出
                                val edgeShiftPx = -PostcardRackContract.computePostcardSlabEdgeShiftPx(
                                    rotationYDeg = yawDeg,
                                    slabDepthPx = slabDepthPx,
                                )
                                val restFactor = abs(cos(Math.toRadians(yawDeg.toDouble())).toFloat())
                                val pressLiftDp = pressLiftDpState.value
                                val pressScale = pressScaleState.value
                                val shiftXPx = (edgeShiftPx + restSlabOffsetXPx * 0.65f * restFactor) * layerFactor
                                val shiftYPx = pressLiftDp.dp.toPx() + (restSlabOffsetYPx * 0.55f * restFactor) * layerFactor
                                withTransform({
                                    translate(
                                        left = shiftXPx,
                                        top = shiftYPx,
                                    )
                                    scale(
                                        scaleX = pressScale,
                                        scaleY = pressScale,
                                        pivot = Offset(size.width * 0.5f, size.height),
                                    )
                                }) {
                                    this@drawWithContent.drawContent()
                                    if (enablePaperEdgeAndChromeOptics) {
                                        val deepenAlpha = RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeKraftCoreDeepenAlpha(
                                            yawDeg = yawDeg,
                                            layerFactor = layerFactor,
                                        )
                                        if (deepenAlpha > 0.005f) {
                                            drawRect(
                                                color = Color(RackPaperEdgeAndChromeOpticsSpec.KRAFT_CORE_DEEPEN_COLOR_ARGB)
                                                    .copy(alpha = deepenAlpha),
                                            )
                                        }
                                    }
                                }
                            }
                            .clip(cardShape)
                            .background(plyColor),
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.pbr_postcard_edge_core),
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            alpha = 0.16f,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                // 正面与侧面实体明信片：冷压 350gsm 厚棉纸 PBR 相纸框 + 绕底缘支点真实透视后仰 + 柔和暖棕实体阴影
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .width(cardWidthDp)
                        .height(cardHeightDp)
                        .onGloballyPositioned { coords ->
                            cardLayoutCoordinates = coords
                        }
                        .drawWithContent {
                            val pressLiftDp = pressLiftDpState.value
                            val pressScale = pressScaleState.value
                            if (abs(pressLiftDp) > 0.01f || abs(pressScale - 1f) > 0.0005f) {
                                val pressLiftPx = pressLiftDp.dp.toPx()
                                withTransform({
                                    translate(top = pressLiftPx)
                                    scale(
                                        scaleX = pressScale,
                                        scaleY = pressScale,
                                        pivot = Offset(size.width * 0.5f, size.height),
                                    )
                                }) {
                                    this@drawWithContent.drawContent()
                                }
                            } else {
                                drawContent()
                            }
                        }
                        .clip(cardShape)
                        .border(
                            width = 0.75.dp,
                            brush = Brush.verticalGradient(
                                listOf(
                                    Color(0xFFFFFFFF).copy(alpha = 0.80f),
                                    Color(0xFFD6C7B2).copy(alpha = 0.42f),
                                    Color(0xFF7B6750).copy(alpha = 0.62f),
                                ),
                            ),
                            shape = cardShape,
                        ),
                ) {
                    // 冷压 350gsm 厚棉纸正面相纸框 PBR 贴图（全面替换平涂纯色纸边）
                    Image(
                        painter = painterResource(id = R.drawable.pbr_postcard_front_frame),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp),
                    ) {
                        // 显影态与静态态严格共用同一 AsyncImage 与裁剪几何，零视差跳变，叠加 0.65.dp 四边压裱内槽微影
                        var isImageLoadError by remember(record.photoPath) {
                            mutableStateOf(record.photoPath.isBlank())
                        }
                        val photoRarity = record.rating?.resolvedRarity() ?: PhotoRarity.COMMON
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(1.dp))
                                .clipToBounds()
                                .background(PostcardRack3DMetrics.DEVELOP_WARM_PAPER_BASE)
                                .rackSlotMountBevel()
                                .rackPostcardRarityGyroSheen(
                                    rarity = photoRarity,
                                    relativeYawDegreesProvider = relativeYawDegreesProvider,
                                    tiltXProvider = tiltXProvider,
                                    tiltYProvider = tiltYProvider,
                                    reduceMotion = reduceMotion,
                                    enabled = enableRarityGyroSheen,
                                    thermalBudgetProvider = thermalBudgetProvider,
                                ),
                        ) {
                            if (record.photoPath.isNotBlank()) {
                                AsyncImage(
                                    model = request,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    onSuccess = { isImageLoadError = false },
                                    onError = { isImageLoadError = true },
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .then(
                                            if (isDeveloping && dissolveShader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                Modifier.graphicsLayer {
                                                    val progress = developProgressProvider().coerceIn(0f, 1f)
                                                    if (PhotoDissolveRebuildShader.isCompleteAndZeroed(progress)) {
                                                        renderEffect = null
                                                    } else {
                                                        val thermalBudget = thermalBudgetProvider()
                                                        renderEffect = PhotoDissolveRebuildShader
                                                            .createRenderEffectOrNull(
                                                                shader = dissolveShader,
                                                                width = size.width,
                                                                height = size.height,
                                                                timeSeconds = timeSecondsProvider(),
                                                                progress = progress,
                                                                densityScale = thermalBudget.developShaderDensityScale,
                                                                enableColorDitherGuard = thermalBudget.enableDevelopColorDither,
                                                                warmPaperMode = true,
                                                            )
                                                            ?.asComposeRenderEffect()
                                                    }
                                                }
                                            } else {
                                                Modifier
                                            },
                                        ),
                                )
                            }
                            if (isImageLoadError) {
                                PostcardRackBrokenPhotoPlaceholder(
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            // 哈内姆勒艺术微喷丝绒相纸 38° 柔和斜向漫反射镀膜（alpha = 0.10f，立显纸面受光）
                            Image(
                                painter = painterResource(id = R.drawable.pbr_photo_matte_sheen),
                                contentDescription = null,
                                contentScale = ContentScale.FillBounds,
                                alpha = 0.10f,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        // 正展面且含语音留声：右上角叠加轻量化 11.5.dp 暖炭半透微章（0.6.dp 阳极氧化微倒角 + 0.8.dp 暖褐接触底影），
                        // 原位试听态点亮暖琥珀微光描边/底晕并在 graphicsLayer 中 45°/s 慢转
                        val vinylBevelBrush = Brush.verticalGradient(
                            listOf(
                                Color(RackVoiceBadgeAnodizedBevelSpec.BEVEL_TOP_HIGHLIGHT_ARGB)
                                    .copy(alpha = RackVoiceBadgeAnodizedBevelSpec.BEVEL_TOP_HIGHLIGHT_ALPHA),
                                Color(RackVoiceBadgeAnodizedBevelSpec.BEVEL_BOTTOM_SHADOW_ARGB)
                                    .copy(alpha = RackVoiceBadgeAnodizedBevelSpec.BEVEL_BOTTOM_SHADOW_ALPHA),
                            ),
                        )
                        val playingAmberBorderBrush = Brush.verticalGradient(
                            listOf(
                                Color(0xFFFFE7C2).copy(alpha = 0.92f),
                                PostcardRack3DMetrics.VOICE_PREVIEW_AMBER_GLOW.copy(alpha = 0.95f),
                            ),
                        )
                        val badgeBorderMod = if (isVoicePlaying) {
                            Modifier.border(width = 0.85.dp, brush = playingAmberBorderBrush, shape = CircleShape)
                        } else {
                            Modifier.border(
                                width = RackVoiceBadgeAnodizedBevelSpec.BEVEL_WIDTH_DP.dp,
                                brush = vinylBevelBrush,
                                shape = CircleShape,
                            )
                        }
                        val badgeIconTint = if (isVoicePlaying) Color(0xFFFFE7C2) else Color(0xFFF5EDE0)
                        if (!isSideEdge && !record.voiceMemoPath.isNullOrBlank()) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 5.dp, end = 5.dp)
                                    .size(11.5.dp)
                                    .rackVoiceBadgeContactShadow()
                                    .inlineVoiceAmberHalo(isVoicePlaying)
                                    .clip(CircleShape)
                                    .background(if (isVoicePlaying) Color(0xFF3A2816).copy(alpha = 0.92f) else Color(0xFF2B221B).copy(alpha = 0.86f))
                                    .then(badgeBorderMod),
                            ) {
                                Icon(
                                    imageVector = MuseumVectorIcons.MiniVinyl,
                                    contentDescription = null,
                                    tint = badgeIconTint,
                                    modifier = Modifier
                                        .size(7.dp)
                                        .graphicsLayer {
                                            rotationZ = if (isVoicePlaying && !reduceMotion) voiceSpinDegState.floatValue else 0f
                                        },
                                )
                            }
                        }
                    }

                    // 前景镀铬 U 形横丝压卡接触微影（1.5.dp 暖褐 #2A1E12 @ 0.14f，仅于 drawWithCache / onDrawBehind 零重组绘制）
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithCache {
                                val contactAoTopPx = PostcardRack3DMetrics.computeFrontWireContactAoTopPx(size.height)
                                val contactAoHeightPx = PostcardRack3DMetrics.FRONT_WIRE_CONTACT_AO_HEIGHT_DP.dp.toPx()
                                val contactAoBrush = Brush.verticalGradient(
                                    0.0f to PostcardRack3DMetrics.FRONT_WIRE_CONTACT_AO_COLOR.copy(
                                        alpha = PostcardRack3DMetrics.FRONT_WIRE_CONTACT_AO_ALPHA,
                                    ),
                                    0.72f to PostcardRack3DMetrics.FRONT_WIRE_CONTACT_AO_COLOR.copy(
                                        alpha = PostcardRack3DMetrics.FRONT_WIRE_CONTACT_AO_ALPHA * 0.65f,
                                    ),
                                    1.0f to Color.Transparent,
                                    startY = contactAoTopPx,
                                    endY = contactAoTopPx + contactAoHeightPx,
                                )
                                onDrawBehind {
                                    if (thermalBudgetProvider().enableSecondaryCardMicroShadows) {
                                        drawRect(
                                            brush = contactAoBrush,
                                            topLeft = Offset(0f, contactAoTopPx),
                                            size = Size(size.width, contactAoHeightPx),
                                        )
                                    }
                                }
                            },
                    )

                    // 后仰受光微渐变（上部迎向顶光略提亮 #FFFDF8 @ 0.06f，下部入篮压暗 #2B1C0E @ 0.10f，零重组）
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithCache {
                                val tiltLightBrush = Brush.verticalGradient(
                                    0.0f to Color(0xFFFFFDF8).copy(alpha = 0.06f),
                                    0.42f to Color.Transparent,
                                    0.74f to Color(0xFF2B1C0E).copy(alpha = 0.04f),
                                    1.0f to Color(0xFF2B1C0E).copy(alpha = 0.10f),
                                )
                                onDrawBehind {
                                    if (thermalBudgetProvider().enableSecondaryCardMicroShadows) {
                                        drawRect(brush = tiltLightBrush)
                                    }
                                }
                            },
                    )

                    // 顶缘前棱清晰受光亮线（#FFFFFF @ 0.80f，与上方 #E6DAC7 / #A9957B 厚切面形成清晰双棱厚顶边）
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(0.8.dp)
                            .background(Color(0xFFFFFFFF).copy(alpha = 0.80f)),
                    )

                    // 白底/小角度（0°..18°）右缘与底缘 350gsm 微接触影与暖褐外棱分割（零重组 drawWithCache / onDrawBehind，受热预算门控）
                    if (enablePaperEdgeAndChromeOptics) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .drawWithCache {
                                    val microShadowPx = RackPaperEdgeAndChromeOpticsSpec.PAPER_EDGE_MICRO_SHADOW_WIDTH_DP.dp.toPx()
                                    val rimPx = RackPaperEdgeAndChromeOpticsSpec.PAPER_EDGE_OUTER_RIM_STROKE_DP.dp.toPx()
                                    val microShadowColor = Color(RackPaperEdgeAndChromeOpticsSpec.PAPER_EDGE_MICRO_SHADOW_COLOR_ARGB)
                                    val outerRimColor = Color(RackPaperEdgeAndChromeOpticsSpec.PAPER_EDGE_OUTER_RIM_COLOR_ARGB)
                                    onDrawBehind {
                                        val yawDeg = relativeYawDegreesProvider()
                                        val microAlpha = RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeMicroContactShadowAlpha(
                                            yawDeg = yawDeg,
                                            thermalBudget = thermalBudgetProvider(),
                                        )
                                        if (microAlpha > 0.005f && size.width > microShadowPx && size.height > microShadowPx) {
                                            val rightBrush = Brush.horizontalGradient(
                                                0.0f to Color.Transparent,
                                                1.0f to microShadowColor.copy(alpha = microAlpha),
                                                startX = size.width - microShadowPx,
                                                endX = size.width,
                                            )
                                            drawRect(
                                                brush = rightBrush,
                                                topLeft = Offset(size.width - microShadowPx, 0f),
                                                size = Size(microShadowPx, size.height),
                                            )
                                            val bottomBrush = Brush.verticalGradient(
                                                0.0f to Color.Transparent,
                                                1.0f to microShadowColor.copy(alpha = microAlpha * 0.85f),
                                                startY = size.height - microShadowPx,
                                                endY = size.height,
                                            )
                                            drawRect(
                                                brush = bottomBrush,
                                                topLeft = Offset(0f, size.height - microShadowPx),
                                                size = Size(size.width, microShadowPx),
                                            )
                                        }
                                        val rimAlpha = RackPaperEdgeAndChromeOpticsSpec.computePaperEdgeOuterRimAlpha(yawDeg)
                                        if (rimAlpha > 0.005f && size.width > rimPx && size.height > rimPx) {
                                            drawRect(
                                                color = outerRimColor.copy(alpha = rimAlpha),
                                                topLeft = Offset(size.width - rimPx, 0f),
                                                size = Size(rimPx, size.height),
                                            )
                                            drawRect(
                                                color = outerRimColor.copy(alpha = rimAlpha * 0.90f),
                                                topLeft = Offset(0f, size.height - rimPx),
                                                size = Size(size.width, rimPx),
                                            )
                                        }
                                    }
                                },
                        )
                    }

                    // 连续兰伯特受光衰减微影（暖褐阴影 #5A4632，零重组绘制，消除 42° 阶跃跳变；SEVERE+ 热保帧关闭）
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithContent {
                                if (thermalBudgetProvider().enableSecondaryAmbientShading) {
                                    val absYaw = abs(relativeYawDegreesProvider())
                                    val a = PostcardRack3DMetrics.computeLambertShadeAlpha(absYaw)
                                    if (a > 0.001f) {
                                        drawRect(color = Color(0xFF5A4632).copy(alpha = a))
                                    }
                                }
                            },
                    )

                    // 正面与侧切面交界：0.7.dp 锐利受光棱线（#FFFDF8 @ 0.85f，清晰分割正面与三层牛皮厚纸侧壁）
                    Box(
                        modifier = Modifier
                            .align(if (sideCoreOnStartEdge) Alignment.CenterStart else Alignment.CenterEnd)
                            .width(0.7.dp)
                            .fillMaxHeight()
                            .drawWithContent {
                                val absYaw = abs(relativeYawDegreesProvider())
                                val sinYaw = sin(Math.toRadians(absYaw.toDouble())).toFloat()
                                val a = (sinYaw * 1.45f).coerceIn(0f, 0.85f)
                                if (a > 0.001f) {
                                    drawRect(color = Color(0xFFFFFDF8).copy(alpha = a))
                                }
                            },
                    )

                    // 侧视态（absYaw > 18° 且正面朝外）350gsm 厚卡纸迎光边缘 0.5.dp 暖白纸芯切面辅助微光（兼容既有材质契约）
                    Box(
                        modifier = Modifier
                            .align(if (sideCoreOnStartEdge) Alignment.CenterStart else Alignment.CenterEnd)
                            .width(0.5.dp)
                            .fillMaxHeight()
                            .drawWithContent {
                                val absYaw = abs(relativeYawDegreesProvider())
                                val a = PostcardRack3DMetrics.computeSidePaperCoreHighlightAlpha(absYaw)
                                if (a > 0.001f) {
                                    drawRect(color = Color(0xFFFFFDF7).copy(alpha = a))
                                }
                            },
                    )
                }
                }
            }
        } else if (!isBackFacing) {
            // 空槽或抽卡态（isPulledOut）：托篮中心背板淡现金属蚀刻等宽槽位序号（01~06，alpha = 0.16f，启用 tnum 与 includeFontPadding = false）
            val etchedSlotLabel = remember(tierIndex, columnIndex) {
                PostcardRack3DMetrics.formatEtchedSlotIndex(tierIndex, columnIndex)
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = cardHeightDp * (PostcardRack3DMetrics.FRONT_RETAIN_BAR_HEIGHT_RATIO * 0.5f))
                    .graphicsLayer {
                        alpha = PostcardRack3DMetrics.ETCHED_SLOT_INDEX_ALPHA
                    },
            ) {
                Text(
                    text = etchedSlotLabel,
                    color = PostcardRack3DMetrics.ETCHED_SLOT_INDEX_COLOR,
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.Medium,
                    fontSize = 18.sp,
                    letterSpacing = 2.4.sp,
                    maxLines = 1,
                    softWrap = false,
                    style = TextStyle(
                        fontFeatureSettings = "tnum",
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                )
            }
        }
    }
}

/**
 * 3D 书架槽位明信片绕底缘锚点的真实透视后仰单应变换（`drawWithContent` 零重组，零 Canvas）：
 * - 根治 Compose 嵌套 `graphicsLayer` 压平子层 `rotationX` 导致的 0° 正面无梯形收窄与 35° 斜视无后仰夹角缺陷；
 * - 严格保持底边 `[0, H] -> [W, H]` 100% 锁定于水平底丝；
 * - 0° 正面呈现由 `SLOT_CARD_REST_TILT_X_DEG (12.5°)` 与 `SLOT_CARD_TILT_CAMERA_HEIGHT_RATIO (4.1f)` 推导的
 *   约 `5.0%`（落在 `4% ~ 6%` 区间）上窄下宽梯形收窄；
 * - 35° 斜视叠加 `computeSlotCardYawLeanShearK` 后仰偏航斜切，呈现约 `7.2°`（落在 `6° ~ 9°` 区间）向中心主轴自然斜靠。
 */
private fun Modifier.rackSlotPerspectiveTilt(
    relativeYawDegreesProvider: () -> Float,
): Modifier = drawWithContent {
    val w = size.width
    val h = size.height
    if (w > 1f && h > 1f) {
        val tiltRad = Math.toRadians(PostcardRackContract.SLOT_CARD_REST_TILT_X_DEG.toDouble())
        val sinTilt = sin(tiltRad).toFloat()
        val cosTilt = cos(tiltRad).toFloat()
        val camRatio = PostcardRackContract.SLOT_CARD_TILT_CAMERA_HEIGHT_RATIO
        val topScale = (camRatio / (camRatio + sinTilt)).coerceIn(0.94f, 0.96f)
        val insetX = w * (1f - topScale) * 0.5f
        val topY = h * (1f - cosTilt)
        val shearK = PostcardRackContract.computeSlotCardYawLeanShearK(relativeYawDegreesProvider())
        val leanDx = shearK * h

        val src = floatArrayOf(
            0f, 0f,
            w, 0f,
            w, h,
            0f, h,
        )
        val dst = floatArrayOf(
            insetX + leanDx, topY,
            w - insetX + leanDx, topY,
            w, h,
            0f, h,
        )
        val androidMatrix = android.graphics.Matrix()
        if (androidMatrix.setPolyToPoly(src, 0, dst, 0, 4)) {
            val nativeCanvas = drawContext.canvas.nativeCanvas
            nativeCanvas.save()
            nativeCanvas.concat(androidMatrix)
            this@drawWithContent.drawContent()
            nativeCanvas.restore()
        } else {
            drawContent()
        }
    } else {
        drawContent()
    }
}

/**
 * 3D 书架正面明信片 7 阶稀有度 × 陀螺仪倾斜极克制相纸掠射光泽（零重组 `drawWithCache` + `onDrawWithContent`）：
 * - 全部读取（`tiltXProvider` / `tiltYProvider` / `relativeYawDegreesProvider` / `thermalBudgetProvider`）均在绘制阶段执行；
 * - 减弱动效态锁定静态 `0°` 无漂移；R117 `SEVERE_GUARD` 自动关闭、`MODERATE_TRIMMED` 衰减至 `0.5f`；
 * - 峰值透明度严格封顶 `<= 0.16f`，绝不遮挡原图主体、绝不破坏 350gsm 奶油白纸品感。
 */
private fun Modifier.rackPostcardRarityGyroSheen(
    rarity: PhotoRarity,
    relativeYawDegreesProvider: () -> Float,
    tiltXProvider: (() -> Float)?,
    tiltYProvider: (() -> Float)?,
    reduceMotion: Boolean,
    enabled: Boolean,
    thermalBudgetProvider: () -> RackThermalRenderBudget = { RackThermalPerformanceContract.FULL_BUDGET },
): Modifier =
    drawWithCache {
        val profile = RarityGyroSheenContract.profileFor(rarity)
        val primaryColor = Color(profile.primaryColorArgb)
        val leadingColor = Color(profile.leadingEdgeColorArgb)
        val trailingColor = Color(profile.trailingEdgeColorArgb)
        val secondaryColor = Color(profile.secondaryColorArgb)
        val diagonalPx = hypot(size.width, size.height).coerceAtLeast(1f)
        onDrawWithContent {
            drawContent()
            if (!enabled || size.width <= 1f || size.height <= 1f) return@onDrawWithContent

            val thermalTier = thermalBudgetProvider().tier
            if (thermalTier == RackThermalRenderTier.SEVERE_GUARD) return@onDrawWithContent

            val frame = RarityGyroSheenContract.computeSheenFrame(
                rarity = rarity,
                yawDeg = relativeYawDegreesProvider(),
                tiltX = tiltXProvider?.invoke() ?: 0f,
                tiltY = tiltYProvider?.invoke() ?: 0f,
                reduceMotion = reduceMotion,
                thermalTier = thermalTier,
            )
            if (!frame.enabled || frame.peakAlpha <= 0.001f) return@onDrawWithContent

            val angleRad = Math.toRadians(frame.incidenceAngleDeg.toDouble())
            val nx = cos(angleRad).toFloat()
            val ny = sin(angleRad).toFloat()
            val cx = size.width * frame.bandCenterX
            val cy = size.height * frame.bandCenterY
            val halfSpan = (diagonalPx * frame.bandWidthFraction * 0.5f).coerceAtLeast(12f)

            val primaryBrush = Brush.linearGradient(
                0.0f to Color.Transparent,
                0.26f to leadingColor.copy(alpha = frame.peakAlpha * 0.44f),
                0.50f to primaryColor.copy(alpha = frame.peakAlpha),
                0.74f to trailingColor.copy(alpha = frame.peakAlpha * 0.44f),
                1.0f to Color.Transparent,
                start = Offset(cx - nx * halfSpan, cy - ny * halfSpan),
                end = Offset(cx + nx * halfSpan, cy + ny * halfSpan),
            )
            drawRect(brush = primaryBrush)

            if (frame.secondaryAlpha > 0.001f && frame.secondaryOffsetFraction > 0f) {
                val shiftPx = diagonalPx * frame.secondaryOffsetFraction
                val scx = cx + nx * shiftPx
                val scy = cy + ny * shiftPx
                val secHalfSpan = (halfSpan * 0.62f).coerceAtLeast(8f)
                val secondaryBrush = Brush.linearGradient(
                    0.0f to Color.Transparent,
                    0.50f to secondaryColor.copy(alpha = frame.secondaryAlpha),
                    1.0f to Color.Transparent,
                    start = Offset(scx - nx * secHalfSpan, scy - ny * secHalfSpan),
                    end = Offset(scx + nx * secHalfSpan, scy + ny * secHalfSpan),
                )
                drawRect(brush = secondaryBrush)
            }
        }
    }

/**
 * 3D 书架槽位照片 0.65.dp 四边压裱内槽微影（零重组 `drawWithCache` + `onDrawWithContent`，四角像素严格退让不叠暗）。
 */
private fun Modifier.rackSlotMountBevel(): Modifier =
    drawWithCache {
        val bevelPx = RackSlotMountBevelSpec.BEVEL_WIDTH_DP.dp.toPx()
        val geometry = RackSlotMountBevelSpec.computeFourEdgeRects(
            widthPx = size.width,
            heightPx = size.height,
            bevelPx = bevelPx,
        )
        val topLeftShadowColor = Color(RackSlotMountBevelSpec.TOP_LEFT_SHADOW_ARGB)
            .copy(alpha = RackSlotMountBevelSpec.TOP_LEFT_SHADOW_ALPHA)
        val bottomRightHighlightColor = Color(RackSlotMountBevelSpec.BOTTOM_RIGHT_HIGHLIGHT_ARGB)
            .copy(alpha = RackSlotMountBevelSpec.BOTTOM_RIGHT_HIGHLIGHT_ALPHA)
        onDrawWithContent {
            drawContent()
            if (geometry != null) {
                drawRect(
                    color = topLeftShadowColor,
                    topLeft = Offset(geometry.top.left, geometry.top.top),
                    size = Size(geometry.top.width, geometry.top.height),
                )
                drawRect(
                    color = topLeftShadowColor,
                    topLeft = Offset(geometry.left.left, geometry.left.top),
                    size = Size(geometry.left.width, geometry.left.height),
                )
                drawRect(
                    color = bottomRightHighlightColor,
                    topLeft = Offset(geometry.bottom.left, geometry.bottom.top),
                    size = Size(geometry.bottom.width, geometry.bottom.height),
                )
                drawRect(
                    color = bottomRightHighlightColor,
                    topLeft = Offset(geometry.right.left, geometry.right.top),
                    size = Size(geometry.right.width, geometry.right.height),
                )
            }
        }
    }

/**
 * 3D 书架右上角有声圆章 `0.8.dp` 暖褐接触底影（经 `drawWithCache / onDrawBehind` 零重组绘制）。
 */
private fun Modifier.rackVoiceBadgeContactShadow(): Modifier =
    drawWithCache {
        val offsetYPx = RackVoiceBadgeAnodizedBevelSpec.CONTACT_SHADOW_OFFSET_Y_DP.dp.toPx()
        val shadowRadius = (size.minDimension * RackVoiceBadgeAnodizedBevelSpec.CONTACT_SHADOW_RADIUS_SCALE)
            .coerceAtLeast(1f)
        val shadowCenter = Offset(size.width * 0.5f, size.height * 0.5f + offsetYPx)
        val shadowColor = Color(RackVoiceBadgeAnodizedBevelSpec.CONTACT_SHADOW_COLOR_ARGB)
        val shadowBrush = Brush.radialGradient(
            0.0f to shadowColor.copy(alpha = RackVoiceBadgeAnodizedBevelSpec.CONTACT_SHADOW_ALPHA),
            0.62f to shadowColor.copy(alpha = RackVoiceBadgeAnodizedBevelSpec.CONTACT_SHADOW_ALPHA * 0.55f),
            1.0f to Color.Transparent,
            center = shadowCenter,
            radius = shadowRadius,
        )
        onDrawBehind {
            drawCircle(
                brush = shadowBrush,
                radius = shadowRadius,
                center = shadowCenter,
            )
        }
    }

/**
 * 原位试听态黑胶微章暖琥珀底晕（同源 `#D89D58`，经 `drawWithCache / onDrawBehind` 零重组绘制）。
 */
private fun Modifier.inlineVoiceAmberHalo(isPlaying: Boolean): Modifier =
    drawWithCache {
        val haloRadius = size.minDimension * 0.92f
        val haloBrush = Brush.radialGradient(
            0.0f to PostcardRack3DMetrics.VOICE_PREVIEW_AMBER_GLOW.copy(alpha = 0.56f),
            0.58f to PostcardRack3DMetrics.VOICE_PREVIEW_AMBER_GLOW.copy(alpha = 0.26f),
            1.0f to Color.Transparent,
            radius = haloRadius,
        )
        onDrawBehind {
            if (isPlaying) {
                drawCircle(
                    brush = haloBrush,
                    radius = haloRadius,
                )
            }
        }
    }

/**
 * 中心主轴（`pbr_rack_center_pole` 内沿）Yaw 联动纵向各向异性暖白高光带：
 * - 延迟在 `drawWithCache { onDrawWithContent { ... } }` 阶段读取 `rackYawDegreesProvider()`（降动效锁定 `0°`）；
 * - 带宽 `0.34f * width`，主色 `#FFFBF2 @ 0.20f -> 0f`，顶部 `0%..14%` 柔和渐入衔接顶框 AO。
 */
private fun Modifier.rackCenterPoleAnisotropicSpecular(
    rackYawDegreesProvider: () -> Float,
    reduceMotion: Boolean,
    enabled: Boolean,
    thermalBudgetProvider: () -> RackThermalRenderBudget = { RackThermalPerformanceContract.FULL_BUDGET },
): Modifier =
    drawWithCache {
        val specularColor = Color(RackCenterPoleAndFlangeOpticsSpec.POLE_SPECULAR_COLOR_ARGB)
        val bandHalfWidthPx = (size.width * RackCenterPoleAndFlangeOpticsSpec.POLE_SPECULAR_WIDTH_FRACTION * 0.5f)
            .coerceAtLeast(1f)
        val topFadeStartY = size.height * RackCenterPoleAndFlangeOpticsSpec.POLE_SPECULAR_TOP_FADE_START_FRACTION
        val topFadeEndY = size.height * RackCenterPoleAndFlangeOpticsSpec.POLE_SPECULAR_TOP_FADE_END_FRACTION
        val topFadeHeight = (topFadeEndY - topFadeStartY).coerceAtLeast(0f)
        val topFadeSteps = 8
        onDrawWithContent {
            drawContent()
            if (!enabled || !thermalBudgetProvider().enableCenterPoleAndFlangeOptics || size.width <= 0f || size.height <= 0f) {
                return@onDrawWithContent
            }

            val rawYaw = if (reduceMotion) 0f else rackYawDegreesProvider()
            val centerFraction = RackCenterPoleAndFlangeOpticsSpec.computePoleSpecularCenterFraction(rawYaw)
            val centerX = size.width * centerFraction
            val leftX = (centerX - bandHalfWidthPx).coerceAtLeast(0f)
            val rightX = (centerX + bandHalfWidthPx).coerceAtMost(size.width)
            if (rightX <= leftX) return@onDrawWithContent

            // 1. 顶部 0%..14% 柔和渐入衔接顶框 AO
            if (topFadeHeight > 0.5f) {
                val sliceH = topFadeHeight / topFadeSteps
                for (step in 0 until topFadeSteps) {
                    val progress = (step + 0.5f) / topFadeSteps
                    val sliceAlpha = RackCenterPoleAndFlangeOpticsSpec.POLE_SPECULAR_ALPHA * progress
                    val sliceBrush = Brush.horizontalGradient(
                        0.0f to Color.Transparent,
                        0.5f to specularColor.copy(alpha = sliceAlpha),
                        1.0f to Color.Transparent,
                        startX = leftX,
                        endX = rightX,
                    )
                    drawRect(
                        brush = sliceBrush,
                        topLeft = Offset(leftX, topFadeStartY + step * sliceH),
                        size = Size(rightX - leftX, sliceH + 0.5f),
                    )
                }
            }

            // 2. 主体柱面纵向各向异性暖白高光带（14%..100%）
            val bodyBrush = Brush.horizontalGradient(
                0.0f to Color.Transparent,
                0.5f to specularColor.copy(alpha = RackCenterPoleAndFlangeOpticsSpec.POLE_SPECULAR_ALPHA),
                1.0f to Color.Transparent,
                startX = leftX,
                endX = rightX,
            )
            drawRect(
                brush = bodyBrush,
                topLeft = Offset(leftX, topFadeEndY),
                size = Size(rightX - leftX, (size.height - topFadeEndY).coerceAtLeast(0f)),
            )
        }
    }

/**
 * 底座法兰盘（`pbr_rack_base_flange`）三层工业光学闭环（零重组 `drawWithCache / onDrawWithContent`）：
 * 1. 底部 `2.2.dp` 暖褐接地接触暗影（`#2B1C0E @ 0.22f -> 0f`），在主体绘制前压实于底架交汇处；
 * 2. 中心轴孔领口椭圆暖深褐接触暗影 AO（`#241B12 @ 0.34f -> 0f`，横向 `38%`、纵向 `22%`，严格裁剪在法兰盘内沿）；
 * 3. 顶沿 `0.7.dp` 倒角弧段 Yaw 联动暖白镜面反光（`#FFFDF7 @ 0.30f -> 0f`，降动效锁定 `0°`）。
 */
private fun Modifier.rackBaseFlangeOptics(
    rackYawDegreesProvider: () -> Float,
    reduceMotion: Boolean,
    enabled: Boolean,
    thermalBudgetProvider: () -> RackThermalRenderBudget = { RackThermalPerformanceContract.FULL_BUDGET },
): Modifier =
    drawWithCache {
        val discLeft = size.width * RackCenterPoleAndFlangeOpticsSpec.FLANGE_DISC_LEFT_FRACTION
        val discTop = size.height * RackCenterPoleAndFlangeOpticsSpec.FLANGE_DISC_TOP_FRACTION
        val discRight = size.width * RackCenterPoleAndFlangeOpticsSpec.FLANGE_DISC_RIGHT_FRACTION
        val discBottom = size.height * RackCenterPoleAndFlangeOpticsSpec.FLANGE_DISC_BOTTOM_FRACTION
        val discRect = Rect(discLeft, discTop, discRight, discBottom)
        val discClipPath = Path().apply {
            addOval(discRect)
        }

        // 1. 底部 2.2.dp 暖褐接地接触暗影缓存几何与画刷
        val groundShadowHeightPx = RackCenterPoleAndFlangeOpticsSpec.FLANGE_GROUND_SHADOW_HEIGHT_DP.dp.toPx()
            .coerceAtLeast(1f)
        val groundShadowWidthPx = (discRect.width * 0.96f).coerceAtLeast(2f)
        val groundShadowCenter = Offset(size.width * 0.5f, discBottom + groundShadowHeightPx * 0.25f)
        val groundShadowColor = Color(RackCenterPoleAndFlangeOpticsSpec.FLANGE_GROUND_SHADOW_COLOR_ARGB)
        val groundShadowRadius = (groundShadowWidthPx * 0.5f).coerceAtLeast(1f)
        val groundShadowScaleY = (groundShadowHeightPx / groundShadowWidthPx).coerceIn(0.05f, 1f)
        val groundShadowBrush = Brush.radialGradient(
            0.0f to groundShadowColor.copy(alpha = RackCenterPoleAndFlangeOpticsSpec.FLANGE_GROUND_SHADOW_ALPHA),
            0.62f to groundShadowColor.copy(alpha = RackCenterPoleAndFlangeOpticsSpec.FLANGE_GROUND_SHADOW_ALPHA * 0.52f),
            1.0f to Color.Transparent,
            center = groundShadowCenter,
            radius = groundShadowRadius,
        )

        // 2. 中心轴孔领口机械咬合接触暗影 AO 缓存几何与画刷（横向 38%、纵向 22%）
        val collarWidthPx = (size.width * RackCenterPoleAndFlangeOpticsSpec.COLLAR_CONTACT_AO_WIDTH_FRACTION)
            .coerceAtLeast(2f)
        val collarHeightPx = (size.height * RackCenterPoleAndFlangeOpticsSpec.COLLAR_CONTACT_AO_HEIGHT_FRACTION)
            .coerceAtLeast(2f)
        val collarCenter = Offset(
            size.width * 0.5f,
            size.height * RackCenterPoleAndFlangeOpticsSpec.FLANGE_CENTER_Y_FRACTION,
        )
        val collarRadius = (collarWidthPx * 0.5f).coerceAtLeast(1f)
        val collarScaleY = (collarHeightPx / collarWidthPx).coerceIn(0.1f, 2f)
        val collarAoColor = Color(RackCenterPoleAndFlangeOpticsSpec.COLLAR_CONTACT_AO_COLOR_ARGB)
        val collarAoBrush = Brush.radialGradient(
            0.0f to collarAoColor.copy(alpha = RackCenterPoleAndFlangeOpticsSpec.COLLAR_CONTACT_AO_ALPHA),
            0.55f to collarAoColor.copy(alpha = RackCenterPoleAndFlangeOpticsSpec.COLLAR_CONTACT_AO_ALPHA * 0.58f),
            1.0f to Color.Transparent,
            center = collarCenter,
            radius = collarRadius,
        )

        // 3. 法兰盘顶沿 0.7.dp 倒角扫光描边样式与色值
        val bevelGlintStrokePx = RackCenterPoleAndFlangeOpticsSpec.FLANGE_TOP_BEVEL_GLINT_STROKE_DP.dp.toPx()
            .coerceAtLeast(0.75f)
        val bevelGlintStroke = Stroke(width = bevelGlintStrokePx, cap = StrokeCap.Round)
        val bevelGlintColor = Color(RackCenterPoleAndFlangeOpticsSpec.FLANGE_TOP_BEVEL_GLINT_COLOR_ARGB)
        val bevelArcInset = bevelGlintStrokePx * 0.5f
        val bevelArcTopLeft = Offset(discRect.left + bevelArcInset, discRect.top + bevelArcInset)
        val bevelArcSize = Size(
            (discRect.width - bevelArcInset * 2f).coerceAtLeast(1f),
            (discRect.height - bevelArcInset * 2f).coerceAtLeast(1f),
        )
        val bevelGlintHalfSpanPx = (discRect.width * 0.36f).coerceAtLeast(4f)

        onDrawWithContent {
            val opticsActive = enabled && thermalBudgetProvider().enableCenterPoleAndFlangeOptics
            // 底部接地接触暗影在法兰盘本体之前落笔，将底座稳固压实在十字底架交汇处
            if (opticsActive && size.width > 0f && size.height > 0f) {
                withTransform({
                    scale(
                        scaleX = 1f,
                        scaleY = groundShadowScaleY,
                        pivot = groundShadowCenter,
                    )
                }) {
                    drawCircle(
                        brush = groundShadowBrush,
                        radius = groundShadowRadius,
                        center = groundShadowCenter,
                    )
                }
            }

            drawContent()
            if (!opticsActive || size.width <= 0f || size.height <= 0f) return@onDrawWithContent

            // 严格裁剪在法兰盘实心金属内沿，绘制轴孔领口 AO 与顶沿 Yaw 联动倒角扫光
            clipPath(discClipPath) {
                withTransform({
                    scale(
                        scaleX = 1f,
                        scaleY = collarScaleY,
                        pivot = collarCenter,
                    )
                }) {
                    drawCircle(
                        brush = collarAoBrush,
                        radius = collarRadius,
                        center = collarCenter,
                    )
                }

                val rawYaw = if (reduceMotion) 0f else rackYawDegreesProvider()
                val glintCenterFraction = RackCenterPoleAndFlangeOpticsSpec.computeFlangeGlintCenterFraction(rawYaw)
                val glintCenterX = size.width * glintCenterFraction
                val glintStartX = glintCenterX - bevelGlintHalfSpanPx
                val glintEndX = glintCenterX + bevelGlintHalfSpanPx
                val bevelGlintBrush = Brush.horizontalGradient(
                    0.0f to Color.Transparent,
                    0.5f to bevelGlintColor.copy(alpha = RackCenterPoleAndFlangeOpticsSpec.FLANGE_TOP_BEVEL_GLINT_ALPHA),
                    1.0f to Color.Transparent,
                    startX = glintStartX,
                    endX = glintEndX,
                )
                drawArc(
                    brush = bevelGlintBrush,
                    startAngle = 202f,
                    sweepAngle = 136f,
                    useCenter = false,
                    topLeft = bevelArcTopLeft,
                    size = bevelArcSize,
                    style = bevelGlintStroke,
                )
            }
        }
    }

/**
 * 详情页「放回架上 / 抽出」入槽阶段的目标槽位前景镀铬挡丝遮挡层（与 `PostcardRack3D` 100% 同源 3D 透视投影，零重组）：
 * - 挂载于详情页浮卡之上（`zIndex = 16f`），仅在 `overlayAlphaProvider() > 0f` 时于 `drawWithCache / onDrawBehind` 绘制目标槽位的
 *   前景镀铬 U 形挡丝、底部承托丝与压卡接触投影；
 * - 让明信片沿倾角滑入槽位口袋时，前景镀铬挡丝真实压在卡片下半部前方，彻底根治「浮在金属丝外淡出」的穿帮感。
 */
@Composable
internal fun PostcardRackSlotFrontWireOverlay(
    memories: List<MemoryRecord>,
    targetRecordId: String,
    rackYawDegreesProvider: () -> Float,
    scrollOffsetPxProvider: () -> Float,
    overlayAlphaProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val targetSlot = remember(memories, targetRecordId) {
        PostcardRackContract.findSlotForRecordId(memories, targetRecordId)
    } ?: return

    BoxWithConstraints(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier.fillMaxSize(),
    ) {
        val stageW = maxWidth
        val stageH = maxHeight

        val faceWidthDp: Dp = (stageW * 0.56f).coerceIn(200.dp, 264.dp)
        val colGapDp: Dp = 15.dp
        val rodInsetDp: Dp = 6.dp
        val cardWidthDp: Dp = (faceWidthDp - colGapDp - rodInsetDp * 2) / 2f
        val cardHeightDp: Dp = cardWidthDp / PostcardRackContract.POSTCARD_ASPECT_RATIO
        val tierGapDp: Dp = 24.dp
        val tierStepDp: Dp = cardHeightDp + tierGapDp
        val visibleThreeTierHeightDp: Dp = cardHeightDp * 3 + tierGapDp * 2
        val rackTopOffsetDp: Dp = ((stageH - visibleThreeTierHeightDp - 104.dp) * 0.36f).coerceIn(20.dp, 68.dp)

        val tierStepPx = with(density) { tierStepDp.toPx() }
        val faceWidthPx = with(density) { faceWidthDp.toPx() }
        val colGapPx = with(density) { colGapDp.toPx() }
        val rodInsetPx = with(density) { rodInsetDp.toPx() }
        val pocketInsetPx = rodInsetPx * 0.45f
        val cardHeightPx = with(density) { cardHeightDp.toPx() }
        val visibleThreeTierHeightPx = with(density) { visibleThreeTierHeightDp.toPx() }
        val rackTopOffsetPx = with(density) { rackTopOffsetDp.toPx() }
        val halfPrismPx = faceWidthPx * 0.5f
        val basketProtrudePx = faceWidthPx * 0.145f
        val cameraDistanceZPx = halfPrismPx * 8.6f
        val frontNormScale = (cameraDistanceZPx - halfPrismPx) / cameraDistanceZPx
        val stageCenterY = rackTopOffsetPx + visibleThreeTierHeightPx * 0.5f

        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val strokeFront = 2.1.dp.toPx()
                    val yClipTop = -visibleThreeTierHeightPx * 0.5f - 6.dp.toPx()
                    val yClipBottom = visibleThreeTierHeightPx * 0.5f + 12.dp.toPx()
                    val weldGlintRadiusPx = PostcardRack3DMetrics.BASKET_CORNER_WELD_GLINT_RADIUS_DP.dp.toPx()
                    onDrawBehind {
                        val overlayAlpha = overlayAlphaProvider().coerceIn(0f, 1f)
                        if (overlayAlpha <= 0.005f) return@onDrawBehind

                        val effectiveYawDeg = rackYawDegreesProvider() + PostcardRack3DMetrics.SHOWCASE_BASE_YAW_OFFSET_DEG
                        val scrollOffsetPx = scrollOffsetPxProvider()
                        val relativeYaw = PostcardRackContract.normalizeAngleSigned(
                            targetSlot.sideIndex * 90f - effectiveYawDeg,
                        )
                        if (abs(relativeYaw) >= 60f) return@onDrawBehind

                        val yCardBottom = -visibleThreeTierHeightPx * 0.5f +
                            targetSlot.tierIndex * tierStepPx + cardHeightPx - scrollOffsetPx
                        if (yCardBottom < yClipTop || yCardBottom > yClipBottom) return@onDrawBehind

                        val yBottomBar = yCardBottom + 2.5f
                        val yRetainBar = (yCardBottom - cardHeightPx * PostcardRack3DMetrics.FRONT_RETAIN_BAR_HEIGHT_RATIO)
                            .coerceAtLeast(yClipTop)

                        val edgeFadeTop = ((yCardBottom - yClipTop) / (cardHeightPx * 0.35f)).coerceIn(0f, 1f)
                        val edgeFadeBottom = ((yClipBottom - yCardBottom) / (cardHeightPx * 0.20f)).coerceIn(0f, 1f)
                        val tierAlpha = 0.98f * overlayAlpha * minOf(edgeFadeTop, edgeFadeBottom)
                        if (tierAlpha <= 0.02f) return@onDrawBehind

                        val cx = size.width * 0.5f
                        fun projFace(u: Float, y: Float, w: Float): RackProjectedPoint =
                            PostcardRackContract.projectRackPoint(
                                point = faceLocalToRackPoint(targetSlot.sideIndex, u, y, w),
                                yawDegrees = effectiveYawDeg,
                                centerX = cx,
                                centerY = stageCenterY,
                                cameraDistanceZ = cameraDistanceZPx,
                                frontNormScale = frontNormScale,
                            )

                        val wInner = halfPrismPx
                        val wOuter = halfPrismPx + basketProtrudePx
                        val (leftSpan, rightSpan) = PostcardRack3DMetrics.computeDualPocketHorizontalSpans(
                            halfPrismPx = halfPrismPx,
                            pocketInsetPx = pocketInsetPx,
                            centerGapPx = colGapPx,
                        )
                        val (uOuter, uInner) = if (targetSlot.columnIndex == 0) {
                            leftSpan.first to leftSpan.second
                        } else {
                            rightSpan.second to rightSpan.first
                        }
                        val uBarLeft = minOf(uOuter, uInner)
                        val uBarRight = maxOf(uOuter, uInner)

                        val bLeftOut = projFace(uBarLeft, yBottomBar, wOuter)
                        val bRightOut = projFace(uBarRight, yBottomBar, wOuter)
                        val rLeftOut = projFace(uBarLeft, yRetainBar, wOuter)
                        val rRightOut = projFace(uBarRight, yRetainBar, wOuter)
                        val rLeftIn = projFace(uBarLeft, yRetainBar, wInner)
                        val rRightIn = projFace(uBarRight, yRetainBar, wInner)

                        // 压在卡片表面的前挡丝落纸接触影（正下方偏移 2.5dp，#2A1B0E @ 0.30f，柔和扩散 2.5dp，与 PostcardRack3D 100% 一致）
                        val retainAvgScale = ((rLeftOut.scale + rRightOut.scale) * 0.5f).coerceIn(0.72f, 1.12f)
                        val castOffsetYPx = 2.5.dp.toPx() * retainAvgScale
                        val castSpreadPx = 2.5.dp.toPx()
                        drawLine(
                            color = Color(0xFF2A1B0E).copy(alpha = 0.14f * tierAlpha),
                            start = Offset(rLeftOut.x + 0.6f, rLeftOut.y + castOffsetYPx),
                            end = Offset(rRightOut.x + 0.6f, rRightOut.y + castOffsetYPx),
                            strokeWidth = (strokeFront + castSpreadPx * 2f) * retainAvgScale,
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = Color(0xFF2A1B0E).copy(alpha = 0.30f * tierAlpha),
                            start = Offset(rLeftOut.x + 0.4f, rLeftOut.y + castOffsetYPx),
                            end = Offset(rRightOut.x + 0.4f, rRightOut.y + castOffsetYPx),
                            strokeWidth = (strokeFront + castSpreadPx * 0.85f) * retainAvgScale,
                            cap = StrokeCap.Round,
                        )

                        val pocketWirePairs = listOf(
                            bLeftOut to bRightOut,
                            bLeftOut to rLeftOut,
                            bRightOut to rRightOut,
                            rLeftIn to rLeftOut,
                            rLeftOut to rRightOut,
                            rRightOut to rRightIn,
                        )
                        pocketWirePairs.forEach { (p1, p2) ->
                            val avgScale = ((p1.scale + p2.scale) * 0.5f).coerceIn(0.72f, 1.12f)
                            drawChromeWireSegment(
                                start = Offset(p1.x, p1.y),
                                end = Offset(p2.x, p2.y),
                                strokePx = strokeFront * avgScale,
                                depthAlpha = tierAlpha,
                                yawDegrees = effectiveYawDeg,
                            )
                        }

                        // 底部左右拐角焊点珠光同步补全
                        listOf(Triple(bLeftOut, true, 0.92f), Triple(bRightOut, false, 0.92f)).forEach { (joint, isLeft, scaleFactor) ->
                            val jointScale = joint.scale.coerceIn(0.72f, 1.12f)
                            val radius = (weldGlintRadiusPx * jointScale).coerceAtLeast(1.2f)
                            val glintAlpha = PostcardRack3DMetrics.computeBasketCornerWeldGlintAlpha(
                                yawDegrees = effectiveYawDeg,
                                isLeftCorner = isLeft,
                                depthAlpha = tierAlpha * scaleFactor,
                            )
                            if (glintAlpha > 0.02f) {
                                val center = Offset(joint.x - 0.35f, joint.y - 0.35f)
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        0.0f to PostcardRack3DMetrics.CHROME_WELD_PEARL_HIGHLIGHT.copy(alpha = glintAlpha),
                                        0.48f to PostcardRack3DMetrics.CHROME_WIRE_HIGHLIGHT.copy(alpha = glintAlpha * 0.58f),
                                        1.0f to Color.Transparent,
                                        center = center,
                                        radius = radius,
                                    ),
                                    radius = radius,
                                    center = center,
                                )
                            }
                        }
                    }
                },
        )
    }
}

/**
 * 3D 明信片架坏图 / 空图温和纸品店档案风降级占位（零绘制画布、正常有图态不参与组合）：
 * 暖棉纸柔光底色 + 0.6.dp 内框细线 + 纤细相框矢量图标 + 「相片暂缺」档案字样。
 */
@Composable
private fun PostcardRackBrokenPhotoPlaceholder(
    modifier: Modifier = Modifier,
) {
    val innerBorderShape = RoundedCornerShape(1.5.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFF3ECE0),
                        Color(0xFFEAE0CF),
                    ),
                ),
            )
            .semantics(mergeDescendants = true) {
                contentDescription = "相片暂缺"
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(5.dp)
                .border(
                    width = 0.6.dp,
                    color = Color(0xFF9E8D78).copy(alpha = 0.30f),
                    shape = innerBorderShape,
                ),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                modifier = Modifier.padding(horizontal = 4.dp),
            ) {
                Icon(
                    imageVector = MuseumVectorIcons.FrameMaterial,
                    contentDescription = null,
                    tint = Color(0xFF7A6A57).copy(alpha = 0.72f),
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "相片暂缺",
                    color = Color(0xFF756553).copy(alpha = 0.88f),
                    fontSize = 8.5.sp,
                    fontFamily = LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    style = TextStyle(
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                )
            }
        }
    }
}

