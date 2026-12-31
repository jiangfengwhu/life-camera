package com.lifecamera.app.ui.museum

import android.os.Build
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.lifecamera.app.LifeCameraApplication
import com.lifecamera.app.camera.ViewfinderAspectContract
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PhotoAmbientColorExtractor
import com.lifecamera.app.data.PhotoNaturalDimensions
import com.lifecamera.app.data.PhotoRarity
import com.lifecamera.app.data.PhotoRating
import com.lifecamera.app.data.PhotoStorage
import com.lifecamera.app.shaders.MuseumFramePbrShader
import com.lifecamera.app.shaders.MuseumFrameWallShadowShader
import com.lifecamera.app.shaders.PaperFiberShader
import com.lifecamera.app.shaders.PbrGyroOpticsShader
import com.lifecamera.app.shaders.PhotoDissolveRebuildShader
import com.lifecamera.app.shaders.pbrGyroOpticsOverlay
import com.lifecamera.app.ui.journal.PaperJournalDocument
import com.lifecamera.app.ui.journal.PaperJournalReadOnlyOverlay
import com.lifecamera.app.ui.motion.SharedElementTransitionContract
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.theme.ContrastTypographyContract
import com.lifecamera.app.ui.theme.LifeFonts
import com.lifecamera.app.ui.theme.MuseumTypographyTokens
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * 3D 画框内窗孔径裁切几何（纯 Kotlin 不可变数据，单位 dp）：
 * 用于精确约束像素针瀑布显影与照片渲染严格落于卡纸 45° 斜切内窗孔径内，绝不向木质外框外侧溢出。
 */
data class InnerApertureBounds(
    val leftDp: Float,
    val topDp: Float,
    val widthDp: Float,
    val heightDp: Float,
    val cornerRadiusDp: Float,
)

/**
 * 3D 实体装裱画框紧凑比例契约（大幅收窄卡纸留白，让照片饱满撑满画框内部，同时完整保留 7 层 3D 雕刻框体与低眩玻璃）：
 * - 外框实体雕刻木框/金属框：15.0.dp
 * - 香槟金属极细内衬线：1.4.dp
 * - 极窄精致斜切卡纸边：左右/上 5.0.dp，下 6.0.dp（严格收窄于 4.dp–7.dp 紧凑区间）
 * - 45° 斜切卡纸内窗倒角：2.0.dp
 * - 内窗孔径精密裁切圆角：1.0.dp（紧贴斜切内窗，确保 AGSL 像素针瀑布 RenderEffect 零溢出）
 */
object ArtworkFrameProportions {
    const val OUTER_CORNER_DP: Float = 22.0f
    const val OUTER_FRAME_DP: Float = 8.0f
    const val BRASS_FILLET_DP: Float = 0.0f
    const val MAT_SIDE_DP: Float = 4.0f
    const val MAT_TOP_DP: Float = 4.0f
    const val MAT_BOTTOM_DP: Float = 18.0f
    const val POLAROID_EXTRA_CHIN_DP: Float = 18.0f
    const val BEVEL_DP: Float = 0.0f
    const val INNER_APERTURE_CORNER_DP: Float = 14.0f

    /** 计算水平方向单侧总装裱内缩（dp）。 */
    fun totalSideInsetDp(): Float = OUTER_FRAME_DP + BRASS_FILLET_DP + MAT_SIDE_DP + BEVEL_DP

    /** 计算顶部总装裱内缩（dp）。 */
    fun totalTopInsetDp(): Float = OUTER_FRAME_DP + BRASS_FILLET_DP + MAT_TOP_DP + BEVEL_DP

    /** 计算底部总装裱内缩（dp）。 */
    fun totalBottomInsetDp(): Float = OUTER_FRAME_DP + BRASS_FILLET_DP + MAT_BOTTOM_DP + BEVEL_DP

    /**
     * 计算给定 3D 画框外轮廓尺寸下的精确内窗照片孔径矩形（dp），
     * 供像素针瀑布显影裁切与单元测试校验（防御 0/负值/非有限值输入）。
     */
    fun computeInnerApertureBounds(
        frameWidthDp: Float,
        frameHeightDp: Float,
    ): InnerApertureBounds {
        val safeW = if (frameWidthDp.isFinite()) frameWidthDp.coerceAtLeast(0f) else 0f
        val safeH = if (frameHeightDp.isFinite()) frameHeightDp.coerceAtLeast(0f) else 0f
        val insetSide = totalSideInsetDp()
        val insetTop = totalTopInsetDp()
        val insetBottom = totalBottomInsetDp()
        val innerW = (safeW - insetSide * 2f).coerceAtLeast(0f)
        val innerH = (safeH - insetTop - insetBottom).coerceAtLeast(0f)
        return InnerApertureBounds(
            leftDp = insetSide.coerceAtMost(safeW * 0.5f),
            topDp = insetTop.coerceAtMost(safeH),
            widthDp = innerW,
            heightDp = innerH,
            cornerRadiusDp = INNER_APERTURE_CORNER_DP,
        )
    }

    /** 计算给定画框尺寸下照片实际可视面积占画框总面积的比例，确保画面饱满具视觉冲击力。 */
    fun computePhotoAreaRatio(frameWidthDp: Float = 320f, frameAspectRatio: Float = 0.79f): Float {
        val frameHeightDp = frameWidthDp / frameAspectRatio
        val bounds = computeInnerApertureBounds(frameWidthDp, frameHeightDp)
        return (bounds.widthDp * bounds.heightDp) / (frameWidthDp * frameHeightDp).coerceAtLeast(1f)
    }
}

/**
 * 从有界内存 LRU 缓存无阻塞解析本地照片安全画框宽高比（严格零主线程磁盘 IO）：
 * - 空路径返回 [ViewfinderAspectContract.DEFAULT_EMPTY_FRAME_ASPECT_RATIO]；
 * - 命中 [PhotoStorage.getCachedPhotoDimensions] 时通过 [MuseumFrameAspectContract.resolveSafeAspectRatio]
 *   映射至安全美学比例区间 `[0.66f, 1.45f]`。
 */
internal fun resolveArtworkFrameAspectRatio(photoPath: String?): Float {
    if (photoPath.isNullOrBlank()) {
        return ViewfinderAspectContract.DEFAULT_EMPTY_FRAME_ASPECT_RATIO
    }
    val cached = PhotoStorage.getCachedPhotoDimensions(photoPath)
    return if (cached != null && cached.isValid) {
        MuseumFrameAspectContract.resolveSafeAspectRatio(
            widthPx = cached.widthPx,
            heightPx = cached.heightPx,
            fallbackAspect = ViewfinderAspectContract.DEFAULT_EMPTY_FRAME_ASPECT_RATIO,
        )
    } else {
        ViewfinderAspectContract.DEFAULT_EMPTY_FRAME_ASPECT_RATIO
    }
}

/**
 * 异步非阻塞读取并记住本地照片经 EXIF 方向校正后的自然像素宽高（零位图解码、零主线程磁盘 IO）。
 */
@Composable
internal fun rememberPhotoNaturalDimensions(photoPath: String?): PhotoNaturalDimensions? {
    var dimensions by remember(photoPath) {
        mutableStateOf(PhotoStorage.getCachedPhotoDimensions(photoPath))
    }
    LaunchedEffect(photoPath) {
        if (photoPath.isNullOrBlank()) {
            dimensions = null
            return@LaunchedEffect
        }
        val cached = PhotoStorage.getCachedPhotoDimensions(photoPath)
        if (cached != null) {
            dimensions = cached
            return@LaunchedEffect
        }
        val probed = PhotoStorage.probePhotoDimensions(photoPath)
        if (probed != null) {
            dimensions = probed
        }
    }
    return dimensions
}

/**
 * 画框外围柔和环境投射阴影的多段平滑高斯/二次衰减参数：
 * 在触达绘制边界（1.0f）之前的 0.94f 处即完全衰减为纯透明 0f，
 * 配合椭圆比例变换彻底杜绝展墙上的任何生硬轮廓线。
 */
object ArtworkFrameShadowSpec {
    val ambientAlphaStops: List<Pair<Float, Float>> = listOf(
        0.00f to 0.18f,
        0.35f to 0.11f,
        0.62f to 0.045f,
        0.82f to 0.010f,
        0.94f to 0.0f,
        1.00f to 0.0f,
    )

    val ambientShadowBaseColor: Color = Color(0xFF4A423A)

    fun buildAmbientColorStops(): Array<Pair<Float, Color>> =
        ambientAlphaStops.map { (pos, alpha) ->
            pos to if (alpha <= 0f) Color.Transparent else ambientShadowBaseColor.copy(alpha = alpha)
        }.toTypedArray()
}

/**
 * 博物馆级实体画框材质变体（自然原木白橡 / 奶油烤漆拉丝银 / 柔和陶土香槟）。
 * 保持枚举名称向后兼容既有持久化数据。
 */
enum class MuseumFrameStyle(
    val pbrMaterialMode: Float,
    val litFace: Color,
    val midFace: Color,
    val shadeFace: Color,
    val sideWallColor: Color,
    val grainTint: Color,
    val miterSeam: Color,
    val ridgeHighlight: Color,
) {
    // 1. 奶油珠光拍立得厚卡（Cream Polaroid Card）
    WALNUT(
        pbrMaterialMode = MuseumFramePbrShader.MATERIAL_WALNUT,
        litFace = Color(0xFFFFFDF9),
        midFace = Color(0xFFFAF5EC),
        shadeFace = Color(0xFFF1E9DC),
        sideWallColor = Color(0xFFE6DDD0),
        grainTint = Color(0xFFECE4D7),
        miterSeam = Color(0xFFE0D7C8),
        ridgeHighlight = Color(0xFFFFFFFF),
    ),
    // 2. 首尔磨砂清透亚克力磁吸块（Seoul Frosted Acrylic Block）
    MATTE_EBONY(
        pbrMaterialMode = MuseumFramePbrShader.MATERIAL_EBONY,
        litFace = Color(0xF0F7FAFE),
        midFace = Color(0xE6EEF4FB),
        shadeFace = Color(0xD8E1EAF5),
        sideWallColor = Color(0xFFD0DCEB),
        grainTint = Color(0xFFE4ECF7),
        miterSeam = Color(0xFFC5D2E3),
        ridgeHighlight = Color(0xFFFFFFFF),
    ),
    // 3. 糖果奶油搪瓷圆角画卡（Seoul Pastel Enamel Frame）
    BRUSHED_BRONZE(
        pbrMaterialMode = MuseumFramePbrShader.MATERIAL_BRONZE,
        litFace = Color(0xFFFFF2C2),
        midFace = Color(0xFFFFE7CB),
        shadeFace = Color(0xFFFFDCD3),
        sideWallColor = Color(0xFFF5C9BC),
        grainTint = Color(0xFFFFEAD8),
        miterSeam = Color(0xFFEAC0B3),
        ridgeHighlight = Color(0xFFFFFDF8),
    ),
}

/**
 * 物理级 7 层 3D 实体装裱画框（悬挂于暗调环形展墙之上）：
 * 1. 随顶置射灯角度与陀螺仪联动的深沉墙面定向投影（Cast Shadow + 紧贴画框背缘的纯黑接触影 AO）
 * 2. 实体 3D 外框厚度立面（右侧与底侧实体厚度挤压面 + 顶部/左侧射灯切线高光脊）
 * 3. 多阶梯 45° 斜接实木/金属外框面（外斜倒角 + 主冠面木纹/拉丝质感 + 内折阶梯槽斜坡 + 45° 拼角微缝）
 * 4. 极细香槟金属内衬线（Gallery Inner Fillet）
 * 5. 博物馆级无酸棉纸卡纸（Passe-Partout Mat Board，AGSL 棉纸纤维 + 深陷卡槽投射至卡纸的内槽阴影 AO）
 * 6. 45° 斜切卡纸内窗倒角（清晰立体切口 + 投射到内嵌照片顶缘与左缘的深陷景深阴影）
 * 7. 低反射防眩光博物馆光学玻璃覆膜（双层微弱斜光反光随陀螺仪轻滑）+ 用户实拍照片
 *
 * 空展厅态严格零内置样片：内窗呈现深邃黑曜画布肌理与引导，点击画框可唤起半屏 Pico Cam。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MuseumArtworkFrame(
    record: MemoryRecord?,
    frameStyle: MuseumFrameStyle,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    onEmptyFrameClick: () -> Unit,
    modifier: Modifier = Modifier,
    widthFraction: Float = 0.84f,
    explicitWidthDp: Dp? = null,
    fittedGeometry: FittedFrameGeometry? = null,
    matTintColor: Color? = null,
    matWarmth: Float = 0.06f,
    developProgress: Float = 1f,
    developTimeSeconds: Float = 0f,
    onArtworkClick: ((MemoryRecord) -> Unit)? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    isSharedTransitionEntering: Boolean = false,
    cardRotationYDeg: Float = 0f,
    enableDynamicLight: Boolean = true,
    photoAmbientArgb: Int? = null,
    deckSlotOffset: Float = 0f,
    tiltXProvider: () -> Float = { tiltX },
    tiltYProvider: () -> Float = { tiltY },
    developTimeSecondsProvider: () -> Float = { developTimeSeconds },
    isCenterSlot: Boolean = true,
    journalDocument: PaperJournalDocument? = null,
    showJournalOverlay: Boolean = false,
    renderTier: CraftRenderTier = if (enableDynamicLight) CraftRenderTier.ULTRA else CraftRenderTier.THERMAL_GUARD,
    deckSlotOffsetProvider: () -> Float = { deckSlotOffset },
    developProgressProvider: () -> Float = { developProgress },
) {
    val outerFrameDp = ArtworkFrameProportions.OUTER_FRAME_DP.dp
    val brassFilletDp = ArtworkFrameProportions.BRASS_FILLET_DP.dp
    val matSideDp = ArtworkFrameProportions.MAT_SIDE_DP.dp
    val matTopDp = ArtworkFrameProportions.MAT_TOP_DP.dp
    val matBottomDp = ArtworkFrameProportions.MAT_BOTTOM_DP.dp
    val bevelDp = ArtworkFrameProportions.BEVEL_DP.dp

    val polaroidExtraChinDp = if (frameStyle == MuseumFrameStyle.WALNUT) {
        ArtworkFrameProportions.POLAROID_EXTRA_CHIN_DP.dp
    } else {
        0.dp
    }
    val innerInsetSide = outerFrameDp + brassFilletDp + matSideDp + bevelDp
    val innerInsetTop = outerFrameDp + brassFilletDp + matTopDp + bevelDp
    val innerInsetBottom = outerFrameDp + brassFilletDp + matBottomDp + bevelDp + polaroidExtraChinDp

    // 单一外层画框容器共享元素物理弹簧修饰符（由 SharedElementTransitionContract 统一键与无过冲物理弹簧，消除双层抖动与闪烁）
    val frameSharedModifier = if (record != null && sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedElement(
                state = rememberSharedContentState(
                    key = SharedElementTransitionContract.frameSharedKey(record.id),
                ),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = { _, _ ->
                    SharedElementTransitionContract.boundsSpring(isEntering = isSharedTransitionEntering)
                },
            )
        }
    } else {
        Modifier
    }

    // 物理 PBR 3D 实木/金属画框着色器与三级物理墙面投影着色器（API 33+ 启用 AGSL RuntimeShader，低版本安全回退）
    val framePbrShader = remember { MuseumFramePbrShader.createRuntimeShaderOrNull() }
    val framePbrBrush = remember(framePbrShader) {
        framePbrShader?.let { ShaderBrush(it) }
    }
    val wallShadowShader = remember { MuseumFrameWallShadowShader.createRuntimeShaderOrNull() }
    val wallShadowBrush = remember(wallShadowShader) {
        wallShadowShader?.let { ShaderBrush(it) }
    }

    // 轻量 AGSL 无酸棉纸纤维着色器 + 纯净像素针瀑布入框显影着色器（统一 API 33 安全回退与零每帧重编译缓存）
    val matPaperShader = remember { PaperFiberShader.createRuntimeShaderOrNull() }
    val matPaperBrush = remember(matPaperShader) { matPaperShader?.let(::ShaderBrush) }
    val dissolveRebuildShader = remember { PhotoDissolveRebuildShader.createRuntimeShaderOrNull() }
    val ambientShadowStops = remember { ArtworkFrameShadowSpec.buildAmbientColorStops() }
    val rightThicknessPath = remember { Path() }
    val bottomThicknessPath = remember { Path() }
    val topMiterPath = remember { Path() }
    val bottomMiterPath = remember { Path() }
    val leftMiterPath = remember { Path() }
    val rightMiterPath = remember { Path() }
    val bevelPath = remember { Path() }
    val glassGlareMainPath = remember { Path() }
    val glassGlareThinPath = remember { Path() }
    val clampedDevelop = PhotoDissolveRebuildShader.clampProgress(developProgress)
    val isDevelopActive = !PhotoDissolveRebuildShader.shouldSkipEffect(clampedDevelop)

    // 柔和光色插值：切换相框材质/氛围色与后台评分落定时平滑过渡（零突变、零弹窗）
    val frameColorSpec = remember { tween<Color>(durationMillis = 420, easing = FastOutSlowInEasing) }
    val ratingColorSpec = remember { tween<Color>(durationMillis = 640, easing = FastOutSlowInEasing) }
    val ratingFloatSpec = remember { tween<Float>(durationMillis = 640, easing = FastOutSlowInEasing) }
    val resolvedRarity = record?.rating?.resolvedRarity()
    val animatedRarityPrimary by animateColorAsState(
        targetValue = resolvedRarity?.primaryColor ?: PhotoRarity.PENDING_DOT_COLOR,
        animationSpec = ratingColorSpec,
        label = "rarity_primary_color",
    )
    val animatedRaritySecondary by animateColorAsState(
        targetValue = resolvedRarity?.secondaryColor ?: PhotoRarity.PENDING_DOT_COLOR,
        animationSpec = ratingColorSpec,
        label = "rarity_secondary_color",
    )
    val animatedRarityGlowAlpha by animateFloatAsState(
        targetValue = resolvedRarity?.ambientGlowAlpha ?: 0f,
        animationSpec = ratingFloatSpec,
        label = "rarity_ambient_glow_alpha",
    )
    val animatedRarityLinerAlpha by animateFloatAsState(
        targetValue = resolvedRarity?.innerLinerAlpha ?: 0f,
        animationSpec = ratingFloatSpec,
        label = "rarity_liner_alpha",
    )
    val animatedLitFace by animateColorAsState(frameStyle.litFace, frameColorSpec, label = "frame_lit_face")
    val animatedMidFace by animateColorAsState(frameStyle.midFace, frameColorSpec, label = "frame_mid_face")
    val animatedShadeFace by animateColorAsState(frameStyle.shadeFace, frameColorSpec, label = "frame_shade_face")
    val animatedSideWall by animateColorAsState(frameStyle.sideWallColor, frameColorSpec, label = "frame_side_wall")
    val animatedGrainTint by animateColorAsState(frameStyle.grainTint, frameColorSpec, label = "frame_grain_tint")
    val animatedMiterSeam by animateColorAsState(frameStyle.miterSeam, frameColorSpec, label = "frame_miter_seam")
    val animatedRidgeHighlight by animateColorAsState(frameStyle.ridgeHighlight, frameColorSpec, label = "frame_ridge_hl")

    val interactionSource = remember { MutableInteractionSource() }
    val frameClickModifier = when {
        record == null -> Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onEmptyFrameClick,
        )
        onArtworkClick != null -> Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = { onArtworkClick(record) },
        )
        else -> Modifier
    }

    val asyncPhotoDimensions = if (fittedGeometry == null && record != null) {
        rememberPhotoNaturalDimensions(record.photoPath)
    } else {
        null
    }
    val targetFrameAspectRatio = when {
        fittedGeometry != null -> fittedGeometry.contentAspectRatio
        record == null -> resolveArtworkFrameAspectRatio(null)
        asyncPhotoDimensions != null && asyncPhotoDimensions.isValid -> MuseumFrameAspectContract.resolveSafeAspectRatio(
            widthPx = asyncPhotoDimensions.widthPx,
            heightPx = asyncPhotoDimensions.heightPx,
            fallbackAspect = MuseumFrameAspectContract.inferDefaultAspectRatio(
                stampText = record.stampText,
                sourceMediaUri = record.sourceMediaUri,
            ),
        )
        else -> MuseumFrameAspectContract.resolveSafeAspectRatio(
            widthPx = 0,
            heightPx = 0,
            fallbackAspect = MuseumFrameAspectContract.inferDefaultAspectRatio(
                stampText = record.stampText,
                sourceMediaUri = record.sourceMediaUri,
            ),
        )
    }
    val frameAspectRatio by animateFloatAsState(
        targetValue = targetFrameAspectRatio,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f),
        label = "museum_artwork_frame_aspect",
    )

    // 陀螺仪与高频时间状态严格延迟至绘制阶段（drawWithCache / Canvas / graphicsLayer）读取，
    // 严禁在 Composable 顶层读取高频状态导致整棵画框子树每帧重组；非中心侧卡自动锁定静态光影并跳过重型阴影 Shader。
    val spotlightFocusSpec = remember(frameAspectRatio, deckSlotOffset) {
        MuseumArchitectureCraftContract.computeGalleryWallSpotlightFocus(
            photoAspectRatio = frameAspectRatio,
            slotOffset = deckSlotOffset,
        )
    }
    val latestSpotlightFocusSpec by rememberUpdatedState(spotlightFocusSpec)
    val lastShadowUniformKey = remember { FloatArray(6) { Float.NaN } }

    // 无酸卡纸微色温自适应（OKLab 色度衰减 < 4%，保留典藏暖象牙通透底色与 45° 斜切纸芯微光呼吸感）
    val resolvedAmbientArgb = photoAmbientArgb
        ?: record?.let { rec ->
            PhotoAmbientColorExtractor.getCached(rec.id)?.let { palette ->
                AmbientAuraInterpolationContract.fromPhotoAmbientPalette(palette).primaryArgb
            }
        }
    val archivalMatTint = remember(resolvedAmbientArgb) {
        ExhibitFrameHarmonyContract.computeArchivalMatTint(resolvedAmbientArgb)
    }
    val animatedArchivalMatSurface by animateColorAsState(
        targetValue = Color(archivalMatTint.matSurfaceArgb),
        animationSpec = frameColorSpec,
        label = "archival_mat_surface_color",
    )
    val animatedBevelCoreHighlight by animateColorAsState(
        targetValue = Color(archivalMatTint.bevelCoreHighlightArgb),
        animationSpec = frameColorSpec,
        label = "archival_bevel_core_highlight",
    )
    val animatedBevelCoreShadow by animateColorAsState(
        targetValue = Color(archivalMatTint.bevelCoreShadowArgb),
        animationSpec = frameColorSpec,
        label = "archival_bevel_core_shadow",
    )
    val latestBevelCoreHighlight by rememberUpdatedState(animatedBevelCoreHighlight)
    val latestBevelCoreShadow by rememberUpdatedState(animatedBevelCoreShadow)
    val latestFrameStyle by rememberUpdatedState(frameStyle)
    val latestRenderTier by rememberUpdatedState(renderTier)
    val latestDevelopProgressProvider by rememberUpdatedState(developProgressProvider)

    val resolvedWidthDp = explicitWidthDp ?: fittedGeometry?.widthDp?.takeIf { it > 0f }?.dp
    val widthModifier = if (resolvedWidthDp != null) {
        Modifier.width(resolvedWidthDp)
    } else {
        Modifier.fillMaxWidth(widthFraction)
    }

    val resolvedMatTheme = remember(frameStyle) {
        when (frameStyle) {
            MuseumFrameStyle.WALNUT -> ExhibitMatTheme.CREAM_OAK
            MuseumFrameStyle.MATTE_EBONY -> ExhibitMatTheme.PURE_MINIMAL
            MuseumFrameStyle.BRUSHED_BRONZE -> ExhibitMatTheme.MINT_SALT
        }
    }
    val photoWellRect = remember(resolvedMatTheme) {
        PbrAssetLayoutSpec.photoWellForTheme(resolvedMatTheme)
    }
    val gyroOpticsMode = remember(resolvedMatTheme) {
        when (resolvedMatTheme) {
            ExhibitMatTheme.CREAM_OAK -> PbrGyroOpticsShader.MODE_POLAROID_GLOSS
            ExhibitMatTheme.PURE_MINIMAL -> PbrGyroOpticsShader.MODE_ACRYLIC_PRISM
            ExhibitMatTheme.MINT_SALT -> PbrGyroOpticsShader.MODE_CERAMIC_GLAZE
        }
    }

    Box(
        modifier = modifier
            .then(frameSharedModifier)
            .then(widthModifier)
            .aspectRatio(frameAspectRatio)
            .graphicsLayer {
                // 克制的陀螺仪 3D 微倾，仅中心焦点卡在绘制阶段读取 provider，与实时 AGSL 光学流光形成物理闭环
                clip = false
                cameraDistance = 16f * density
                val activeDynamicLight = enableDynamicLight && isCenterSlot
                rotationX = if (activeDynamicLight) (-tiltYProvider() * 1.8f).coerceIn(-3.5f, 3.5f) else 0f
                rotationY = if (activeDynamicLight) (tiltXProvider() * 2.2f).coerceIn(-3.0f, 3.0f) else 0f
            }
            .then(frameClickModifier),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val wellPadStart = maxWidth * photoWellRect.left
            val wellPadEnd = maxWidth * (1f - photoWellRect.right)
            val wellPadTop = maxHeight * photoWellRect.top
            val wellPadBottom = maxHeight * (1f - photoWellRect.bottom)
            val innerApertureShape = remember(resolvedMatTheme) {
                RoundedCornerShape(
                    when (resolvedMatTheme) {
                        ExhibitMatTheme.CREAM_OAK -> 4.dp
                        ExhibitMatTheme.PURE_MINIMAL -> 10.dp
                        ExhibitMatTheme.MINT_SALT -> 12.dp
                    },
                )
            }

            // 层 0（动态物理墙面接触阴影）：中心焦点卡叠合陀螺仪×翻页物理光耦合，静止态通过 lastShadowUniformKey 零重复上传
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val wallShadowBrush = wallShadowShader?.let { ShaderBrush(it) }
                        onDrawBehind {
                            val activeDynamicLight = enableDynamicLight && isCenterSlot
                            val currentTiltX = if (activeDynamicLight) tiltXProvider() else 0f
                            val currentTiltY = if (activeDynamicLight) tiltYProvider() else 0f
                            val deckSlotOffset = deckSlotOffsetProvider()
                            val cardRotationYDeg = (deckSlotOffset * 14f).coerceIn(-22f, 22f)
                            val coupledLight = MuseumLightingPhysicsContract.computeCoupledLightVector(
                                gyroTiltX = currentTiltX,
                                gyroTiltY = currentTiltY,
                                cardRotationYDeg = cardRotationYDeg,
                                enableDynamicLight = activeDynamicLight,
                            )
                            val wallShadowSpec = MuseumWallLightingContract.computeFrameWallShadowSpec(
                                gyroTiltX = coupledLight.lightX,
                                gyroTiltY = coupledLight.lightY,
                                cardRotationYDeg = cardRotationYDeg,
                                enableDynamicLight = activeDynamicLight,
                            )
                            if (isCenterSlot && wallShadowShader != null && wallShadowBrush != null && activeDynamicLight) {
                                val physShadow = MuseumFramePhysicalShadowContract.computePhysicalWallShadowSpec(
                                    gyroTiltX = currentTiltX,
                                    gyroTiltY = currentTiltY,
                                    deckTiltDegrees = cardRotationYDeg,
                                    deckSlotOffset = deckSlotOffset,
                                    enableDynamicLight = activeDynamicLight,
                                )
                                val w = size.width.coerceAtLeast(2f)
                                val h = size.height.coerceAtLeast(2f)
                                val padH = physShadow.canvasPadHorizontalDp.dp.toPx()
                                val padTop = physShadow.canvasPadTopDp.dp.toPx()
                                val padBottom = physShadow.canvasPadBottomDp.dp.toPx()
                                val shadowCanvasW = (w + padH * 2f).coerceAtLeast(1f)
                                val shadowCanvasH = (h + padTop + padBottom).coerceAtLeast(1f)
                                val thermalFlag = if (physShadow.isThermalGuard) 1f else 0f
                                val uniformsChanged =
                                    lastShadowUniformKey[0] != shadowCanvasW ||
                                        lastShadowUniformKey[1] != shadowCanvasH ||
                                        lastShadowUniformKey[2] != currentTiltX ||
                                        lastShadowUniformKey[3] != currentTiltY ||
                                        lastShadowUniformKey[4] != cardRotationYDeg ||
                                        lastShadowUniformKey[5] != thermalFlag
                                if (uniformsChanged) {
                                    lastShadowUniformKey[0] = shadowCanvasW
                                    lastShadowUniformKey[1] = shadowCanvasH
                                    lastShadowUniformKey[2] = currentTiltX
                                    lastShadowUniformKey[3] = currentTiltY
                                    lastShadowUniformKey[4] = cardRotationYDeg
                                    lastShadowUniformKey[5] = thermalFlag
                                    wallShadowShader.setFloatUniform("uCanvasSize", shadowCanvasW, shadowCanvasH)
                                    wallShadowShader.setFloatUniform("uFrameOrigin", padH, padTop)
                                    wallShadowShader.setFloatUniform("uFrameSize", w, h)
                                    wallShadowShader.setFloatUniform(
                                        "uContactAoParams",
                                        physShadow.contactAoOffsetXDp.dp.toPx(),
                                        physShadow.contactAoOffsetYDp.dp.toPx(),
                                        physShadow.contactAoSpreadDp.dp.toPx(),
                                        physShadow.contactAoAlpha * 0.22f,
                                    )
                                    wallShadowShader.setFloatUniform(
                                        "uUmbraParams",
                                        (physShadow.umbraOffsetXDp + wallShadowSpec.castOffsetXDp * 0.05f).dp.toPx(),
                                        (physShadow.umbraOffsetYDp + wallShadowSpec.castOffsetYDp * 0.05f).dp.toPx(),
                                        physShadow.umbraBlurDp.dp.toPx(),
                                        physShadow.umbraAlpha * 0.20f,
                                    )
                                    wallShadowShader.setFloatUniform(
                                        "uPenumbraParams",
                                        physShadow.penumbraOffsetXDp.dp.toPx(),
                                        physShadow.penumbraOffsetYDp.dp.toPx(),
                                        physShadow.penumbraBlurDp.dp.toPx(),
                                        physShadow.penumbraAlpha * 0.20f,
                                    )
                                    wallShadowShader.setFloatUniform(
                                        "uShadowMeta",
                                        physShadow.contactTopEdgeRatio,
                                        physShadow.trapezoidPerspectiveSpread,
                                        physShadow.wallRoughnessModulation,
                                        thermalFlag,
                                    )
                                }
                                drawRect(brush = wallShadowBrush)
                            }
                        }
                    },
            )

            // 层 1（底层）：离线 3D PBR 摄影棚烘焙载体底板（含真实多层柔影、实体厚度边缘、微纹理与内凹卡槽）
            Image(
                painter = painterResource(id = PbrAssetLayoutSpec.carrierBaseDrawable(resolvedMatTheme)),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )

            // 层 2（中层）：严格对齐烘焙窗孔 UV 坐标的用户实拍照片 + 像素针显影 RenderEffect + 手账只读叠层
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = wellPadStart,
                        end = wellPadEnd,
                        top = wellPadTop,
                        bottom = wellPadBottom,
                    )
                    .clipToBounds()
                    .clip(innerApertureShape)
                    .background(Color(0xFFF4EFE6)),
            ) {
                if (record != null) {
                    val frameContext = LocalContext.current
                    val decodePx = LifeCameraApplication.activeCacheBudget.maxDisplayDecodePx
                    val artworkRequest = remember(record.photoPath, decodePx) {
                        ImageRequest.Builder(frameContext)
                            .data(File(record.photoPath))
                            .size(decodePx)
                            .precision(Precision.INEXACT)
                            .crossfade(false)
                            .build()
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val parallaxSpec = GalleryAndDarkroomFlowCohesionContract.computeFrameInnerDepthParallax(
                                    deckSlotOffset = deckSlotOffsetProvider(),
                                    gyroTiltX = tiltXProvider(),
                                    gyroTiltY = tiltYProvider(),
                                    isCenterSlot = isCenterSlot,
                                    isDeveloping = false,
                                    renderTier = latestRenderTier,
                                )
                                scaleX = parallaxSpec.overscanScale
                                scaleY = parallaxSpec.overscanScale
                                translationX = parallaxSpec.offsetXDp.dp.toPx()
                                translationY = parallaxSpec.offsetYDp.dp.toPx()
                            },
                    ) {
                        AsyncImage(
                            model = artworkRequest,
                            contentDescription = "相框照片",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clipToBounds()
                                .graphicsLayer {
                                    val choreography = PixelNeedleDevelopChoreographyContract.computeDevelopChoreographyFrame(
                                        progress = latestDevelopProgressProvider(),
                                        density = density,
                                        apertureWidthPx = size.width,
                                        apertureHeightPx = size.height,
                                    )
                                    val needleBudget = PixelNeedleDevelopChoreographyContract.resolvePixelNeedleRenderBudget(
                                        tier = latestRenderTier,
                                    )
                                    val safeInsetGuard = size.width > choreography.innerApertureSafeInsetPx * 2f &&
                                        size.height > choreography.innerApertureSafeInsetPx * 2f
                                    clip = true
                                    shape = RectangleShape
                                    renderEffect = if (choreography.isEffectActive && safeInsetGuard) {
                                        PhotoDissolveRebuildShader.createRenderEffectOrNull(
                                            shader = dissolveRebuildShader,
                                            width = size.width,
                                            height = size.height,
                                            timeSeconds = developTimeSecondsProvider(),
                                            progress = choreography.progress,
                                            densityScale = needleBudget.densityScale,
                                            enableColorDitherGuard = needleBudget.enableColorDitherGuard,
                                        )?.asComposeRenderEffect()
                                    } else {
                                        null
                                    }
                                },
                        )

                        if (showJournalOverlay &&
                            !isDevelopActive &&
                            journalDocument != null &&
                            journalDocument.hasJournalContent
                        ) {
                            val defaultJournalDateLabel = remember(record.id, record.stampText, record.timestampMillis) {
                                record.stampText.ifBlank {
                                    SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(record.timestampMillis))
                                }
                            }
                            PaperJournalReadOnlyOverlay(
                                document = journalDocument,
                                defaultDateLabel = defaultJournalDateLabel,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                } else {
                    EmptyLinenCanvas(modifier = Modifier.fillMaxSize())
                }

                // 层 2.5（照片与手账之上的 45° 卡纸内槽压合微阴影，随陀螺仪微调方向）
                Spacer(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val activeDynamicLight = enableDynamicLight && isCenterSlot
                            val rabbetSpec = MuseumFramePhysicalShadowContract.computeMatRabbetShadowSpec(
                                lightX = 0f,
                                lightY = 0f,
                                enableDynamicLight = activeDynamicLight,
                            )
                            val topDepthPx = rabbetSpec.topShadowDepthDp.dp.toPx().coerceAtLeast(1f)
                            val leftDepthPx = rabbetSpec.leftShadowDepthDp.dp.toPx().coerceAtLeast(1f)
                            val topBrush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF2B2218).copy(alpha = rabbetSpec.topShadowAlpha * 0.45f),
                                    Color.Transparent,
                                ),
                                startY = 0f,
                                endY = topDepthPx,
                            )
                            val leftBrush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xFF2B2218).copy(alpha = rabbetSpec.leftShadowAlpha * 0.38f),
                                    Color.Transparent,
                                ),
                                startX = 0f,
                                endX = leftDepthPx,
                            )
                            onDrawBehind {
                                drawRect(brush = topBrush, topLeft = Offset.Zero, size = Size(size.width, topDepthPx))
                                drawRect(brush = leftBrush, topLeft = Offset.Zero, size = Size(leftDepthPx, size.height))
                            }
                        },
                )
            }

            // 层 3（前景烘焙覆盖层）：凹槽阴影 AO / 亚克力四角钕磁铁扣与透明盖板 / 陶瓷釉面边缘高光
            Image(
                painter = painterResource(id = PbrAssetLayoutSpec.carrierOverlayDrawable(resolvedMatTheme)),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )

            // 层 4（实时 60fps 光学流光层）：轻量化 AGSL 陀螺仪折射/清漆掠射高光
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = maxWidth * 0.08f, vertical = maxHeight * 0.06f)
                    .pbrGyroOpticsOverlay(
                        mode = gyroOpticsMode,
                        tiltX = if (enableDynamicLight && isCenterSlot) tiltXProvider() else 0f,
                        tiltY = if (enableDynamicLight && isCenterSlot) tiltYProvider() else 0f,
                        intensity = if (isCenterSlot) 1.0f else 0.42f,
                        cornerRadiusPx = ArtworkFrameProportions.OUTER_CORNER_DP * 2.2f,
                    ),
            )
        }
    }
}

/**
 * 空展厅态深邃黑曜画布与极简取景引导（严格零内置样片）。
 */
@Composable
private fun EmptyLinenCanvas(modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.background(Color(0xFF0A0A0D)),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 14.dp.toPx()
            val dotColor = Color(0xFFEEF4FF).copy(alpha = 0.10f)
            var y = step
            while (y < size.height) {
                var x = step
                while (x < size.width) {
                    drawCircle(dotColor, radius = 0.7.dp.toPx(), center = Offset(x, y))
                    x += step
                }
                y += step
            }
            // 中央极简现代取景准星 + 电光珊瑚橙小圆点
            val cx = size.width * 0.5f
            val cy = size.height * 0.36f
            val arm = 10.dp.toPx()
            val stroke = 1.2.dp.toPx()
            val accent = Color(0xFFA0A4B0).copy(alpha = 0.52f)
            drawCircle(accent, radius = 19.dp.toPx(), center = Offset(cx, cy), style = Stroke(width = stroke))
            drawLine(accent, Offset(cx - arm * 0.5f, cy), Offset(cx + arm * 0.5f, cy), stroke, cap = StrokeCap.Round)
            drawLine(accent, Offset(cx, cy - arm * 0.5f), Offset(cx, cy + arm * 0.5f), stroke, cap = StrokeCap.Round)
            drawCircle(Color(0xFFFF6B3D), radius = 2.8.dp.toPx(), center = Offset(cx + 13.5.dp.toPx(), cy - 13.5.dp.toPx()))
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Spacer(modifier = Modifier.height(54.dp))
            Text(
                text = "照片墙还空着呢",
                color = ContrastTypographyContract.GalleryTextPrimary,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                letterSpacing = 0.6.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "下拉屏幕，马上拍一张吧 ✨",
                color = ContrastTypographyContract.GalleryTextSecondary,
                fontSize = 12.sp,
                letterSpacing = 0.3.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * 画框外底边正下方 10.dp 居中的极克制稀有度微色点：
 * - 后台评分尚未返回（`rating == null`）：银盐雾灰（`#8E929B`）柔和微呼吸，零弹窗、零转圈；
 * - 评分落定后平滑过渡至对应稀有度暗调矿物/贵金属色点（普通 3.dp / 高级 3.5.dp / 稀有以上 4.dp，神器为 45° 菱形微点）。
 */
@Composable
fun PhotoRarityMicroDot(
    rating: PhotoRating?,
    timeSeconds: Float = 0f,
    modifier: Modifier = Modifier,
    timeSecondsProvider: () -> Float = { timeSeconds },
) {
    val rarity = rating?.resolvedRarity()
    val targetColor = rarity?.primaryColor ?: PhotoRarity.PENDING_DOT_COLOR
    val settledAlpha = rarity?.dotAlpha ?: 0.42f
    val dotSizeDp = rarity?.dotDiameterDp ?: 3.0f

    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 620, easing = FastOutSlowInEasing),
        label = "rarity_micro_dot_color",
    )
    val animatedSettledAlpha by animateFloatAsState(
        targetValue = settledAlpha,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "rarity_micro_dot_alpha",
    )

    val hasSoftHalo = rarity != null && rarity.tierIndex >= PhotoRarity.RARE.tierIndex
    val isDiamond = rarity?.isDiamondDot == true
    val diamondPath = remember { Path() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(12.dp),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val animatedAlpha = if (rarity != null) {
                animatedSettledAlpha
            } else {
                0.30f + 0.24f * (0.5f + 0.5f * sin(timeSecondsProvider() * 2.4f))
            }
            val c = Offset(size.width * 0.5f, size.height * 0.5f)
            val radius = (dotSizeDp * 0.5f).dp.toPx()

            if (hasSoftHalo) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            animatedColor.copy(alpha = animatedAlpha * 0.36f),
                            Color.Transparent,
                        ),
                        center = c,
                        radius = radius * 2.6f,
                    ),
                    radius = radius * 2.6f,
                    center = c,
                )
            }

            if (isDiamond) {
                diamondPath.reset()
                diamondPath.moveTo(c.x, c.y - radius * 1.15f)
                diamondPath.lineTo(c.x + radius * 1.15f, c.y)
                diamondPath.lineTo(c.x, c.y + radius * 1.15f)
                diamondPath.lineTo(c.x - radius * 1.15f, c.y)
                diamondPath.close()
                drawPath(
                    path = diamondPath,
                    color = animatedColor.copy(alpha = animatedAlpha),
                )
            } else {
                drawCircle(
                    color = animatedColor.copy(alpha = animatedAlpha),
                    radius = radius,
                    center = c,
                )
            }
        }
    }
}

/**
 * 暗房策展级黑曜通透玻璃照片铭牌（MuseumBrassPlaque）：
 * - 参考 Glass / Darkroom 暗房策展排版：0.5dp 极细冷金属描边 + 柔和暗黑玻璃层次 + 等宽数字排印（tnum）+ 7 级克制微标点。
 */
@Composable
fun MuseumBrassPlaque(
    record: MemoryRecord?,
    tiltX: Float,
    tiltY: Float,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val plaqueText = remember(record?.id, record?.stampText, record?.timestampMillis) {
        if (record == null) {
            "PHOTO WALL · 等你来挂满"
        } else if (record.stampText.isNotBlank()) {
            record.stampText
        } else {
            val dateStr = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(record.timestampMillis))
            "$dateStr · 35MM"
        }
    }

    val resolvedRarity = record?.rating?.resolvedRarity()
    val rarityColor by animateColorAsState(
        targetValue = resolvedRarity?.primaryColor ?: PhotoRarity.PENDING_DOT_COLOR,
        animationSpec = tween(durationMillis = 560, easing = FastOutSlowInEasing),
        label = "plaque_rarity_dot",
    )
    val isDiamondDot = resolvedRarity?.isDiamondDot == true
    val hasSoftHalo = resolvedRarity != null && resolvedRarity.tierIndex >= PhotoRarity.RARE.tierIndex
    val microDotDp = (resolvedRarity?.dotDiameterDp ?: 3.2f).coerceIn(3.0f, 4.2f)

    val plaqueShape = RoundedCornerShape(11.dp)
    val plaqueInteraction = remember { MutableInteractionSource() }
    val plaqueClickMod = if (onClick != null) {
        Modifier.clickable(
            interactionSource = plaqueInteraction,
            indication = null,
            onClick = onClick,
        )
    } else {
        Modifier
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(plaqueShape)
            .then(plaqueClickMod)
            .drawBehind {
                val cornerPx = 11.dp.toPx()
                val sheenShift = (tiltX * size.width * 0.14f).coerceIn(-size.width * 0.18f, size.width * 0.18f)
                // 柔和暗黑悬浮投影
                drawRoundRect(
                    color = Color(0xFF000000).copy(alpha = 0.52f),
                    topLeft = Offset(0f, 1.5.dp.toPx()),
                    size = size,
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                )
                // 柔和暗黑玻璃层次底色
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF15171D).copy(alpha = 0.86f),
                            Color(0xFF0B0C10).copy(alpha = 0.92f),
                            Color(0xFF07080B).copy(alpha = 0.95f),
                        ),
                        startY = 0f,
                        endY = size.height,
                    ),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                )
                // 顶部极淡暗房玻璃冷光掠射层
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFFE4ECF8).copy(alpha = 0.055f),
                            Color.Transparent,
                        ),
                        startX = size.width * 0.12f + sheenShift,
                        endX = size.width * 0.88f + sheenShift,
                    ),
                    size = Size(size.width, size.height * 0.45f),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                )
                // 0.5dp 极细冷金属描边
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFDCE4F2).copy(alpha = 0.24f),
                            Color(0xFF4A505E).copy(alpha = 0.42f),
                            Color(0xFF252830).copy(alpha = 0.72f),
                        ),
                    ),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                    style = Stroke(width = 0.5.dp.toPx()),
                )
            }
            .padding(
                horizontal = 14.dp,
                vertical = 7.dp,
            ),
    ) {
        // 7 级克制微标点（神器为 45° 菱形微点，稀有以上附极克制微光晕）
        val plaqueDiamondPath = remember { Path() }
        Canvas(modifier = Modifier.size(8.dp)) {
            val c = Offset(size.width * 0.5f, size.height * 0.5f)
            val r = (microDotDp * 0.5f).dp.toPx()
            if (hasSoftHalo) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            rarityColor.copy(alpha = 0.34f),
                            Color.Transparent,
                        ),
                        center = c,
                        radius = r * 2.3f,
                    ),
                    radius = r * 2.3f,
                    center = c,
                )
            }
            if (isDiamondDot) {
                plaqueDiamondPath.reset()
                plaqueDiamondPath.moveTo(c.x, c.y - r * 1.15f)
                plaqueDiamondPath.lineTo(c.x + r * 1.15f, c.y)
                plaqueDiamondPath.lineTo(c.x, c.y + r * 1.15f)
                plaqueDiamondPath.lineTo(c.x - r * 1.15f, c.y)
                plaqueDiamondPath.close()
                drawPath(path = plaqueDiamondPath, color = rarityColor.copy(alpha = 0.88f))
            } else {
                drawCircle(
                    color = rarityColor.copy(alpha = 0.86f),
                    radius = r,
                    center = c,
                )
            }
        }
        Spacer(modifier = Modifier.width(9.dp))

        Column(
            horizontalAlignment = Alignment.Start,
        ) {
            Text(
                text = plaqueText,
                color = ContrastTypographyContract.BrassPlaqueText,
                style = MuseumTypographyTokens.plaqueMonoStyle.copy(
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val customTitle = record?.title?.trim().orEmpty()
            if (customTitle.isNotEmpty()) {
                Spacer(modifier = Modifier.height(1.5.dp))
                Text(
                    text = customTitle,
                    color = ContrastTypographyContract.GalleryTextSecondary,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    letterSpacing = 0.35.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
