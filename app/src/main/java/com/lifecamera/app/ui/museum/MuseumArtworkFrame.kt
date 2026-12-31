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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import com.lifecamera.app.shaders.PhotoDissolveRebuildShader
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
    const val OUTER_FRAME_DP: Float = 15.0f
    const val BRASS_FILLET_DP: Float = 1.4f
    const val MAT_SIDE_DP: Float = 5.0f
    const val MAT_TOP_DP: Float = 5.0f
    const val MAT_BOTTOM_DP: Float = 6.0f
    const val BEVEL_DP: Float = 2.0f
    const val INNER_APERTURE_CORNER_DP: Float = 1.0f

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
    WALNUT(
        pbrMaterialMode = MuseumFramePbrShader.MATERIAL_WALNUT,
        litFace = Color(0xFFDFC19C),
        midFace = Color(0xFFC49E72),
        shadeFace = Color(0xFF97744E),
        sideWallColor = Color(0xFF7D5D3B),
        grainTint = Color(0xFF8B6944),
        miterSeam = Color(0xFF6B4F32),
        ridgeHighlight = Color(0xFFF6E6CF),
    ),
    MATTE_EBONY(
        pbrMaterialMode = MuseumFramePbrShader.MATERIAL_EBONY,
        litFace = Color(0xFFF8F5EF),
        midFace = Color(0xFFEAE5DC),
        shadeFace = Color(0xFFCFC8BC),
        sideWallColor = Color(0xFFB5AEA2),
        grainTint = Color(0xFFDAD4C9),
        miterSeam = Color(0xFF9F988C),
        ridgeHighlight = Color(0xFFFFFFFF),
    ),
    BRUSHED_BRONZE(
        pbrMaterialMode = MuseumFramePbrShader.MATERIAL_BRONZE,
        litFace = Color(0xFFE8BEA8),
        midFace = Color(0xFFD39D83),
        shadeFace = Color(0xFFA9755C),
        sideWallColor = Color(0xFF8C5D47),
        grainTint = Color(0xFF9D6B53),
        miterSeam = Color(0xFF754B38),
        ridgeHighlight = Color(0xFFFAE2D4),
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

    val innerInsetSide = outerFrameDp + brassFilletDp + matSideDp + bevelDp
    val innerInsetTop = outerFrameDp + brassFilletDp + matTopDp + bevelDp
    val innerInsetBottom = outerFrameDp + brassFilletDp + matBottomDp + bevelDp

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

    Box(
        modifier = modifier
            .then(frameSharedModifier)
            .then(widthModifier)
            .aspectRatio(frameAspectRatio)
            // 层 1 & 层 2A：置于外层无裁切画布的微水泥展墙双层物理投影（drawWithCache 零每帧分配）+ 实体 3D 外框厚度立面
            .drawWithCache {
                val w = size.width
                val h = size.height
                val ambientRx = (w * 0.68f).coerceAtLeast(1f)
                val ambientRy = (h * 0.66f).coerceAtLeast(1f)
                val ambientScaleY = ambientRy / ambientRx
                // 缓存大范围椭圆环境柔影画刷，避免每帧重复构造 Gradient 着色器
                val cachedAmbientBrush = Brush.radialGradient(
                    colorStops = ambientShadowStops,
                    center = Offset.Zero,
                    radius = ambientRx,
                )
                val cachedCastBaseColor = Color(0xFF060709)
                val cachedAoColor = Color(0xFF020204)
                val cachedExtrudeEdgeColor = Color.Black.copy(alpha = 0.64f)
                val cachedExtrudeEdgeStroke = 0.9.dp.toPx()
                val cachedRarityGlowPad = 24.dp.toPx()
                val cachedRarityGlowCorner = CornerRadius(24.dp.toPx(), 24.dp.toPx())

                onDrawBehind {
                    val activeDynamicLight = enableDynamicLight && isCenterSlot
                    val currentTiltX = if (activeDynamicLight) tiltXProvider() else 0f
                    val currentTiltY = if (activeDynamicLight) tiltYProvider() else 0f
                    val coupledLight = MuseumLightingPhysicsContract.computeCoupledLightVector(
                        gyroTiltX = currentTiltX,
                        gyroTiltY = currentTiltY,
                        cardRotationYDeg = cardRotationYDeg,
                        enableDynamicLight = activeDynamicLight,
                    )
                    val effectiveLightX = coupledLight.lightX
                    val effectiveLightY = coupledLight.lightY

                    if (isCenterSlot && wallShadowShader != null && wallShadowBrush != null) {
                        // 第 76 轮三级真实物理墙面投影 AGSL 路径（仅中心焦点卡执行；非中心侧卡走轻量静态回退）
                        val physShadow = MuseumFramePhysicalShadowContract.computePhysicalWallShadowSpec(
                            gyroTiltX = currentTiltX,
                            gyroTiltY = currentTiltY,
                            deckTiltDegrees = cardRotationYDeg,
                            deckSlotOffset = deckSlotOffset,
                            enableDynamicLight = activeDynamicLight,
                        )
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
                            wallShadowShader.setFloatUniform("uFrameSize", w.coerceAtLeast(2f), h.coerceAtLeast(2f))
                            wallShadowShader.setFloatUniform(
                                "uContactAoParams",
                                physShadow.contactAoOffsetXDp.dp.toPx(),
                                physShadow.contactAoOffsetYDp.dp.toPx(),
                                physShadow.contactAoSpreadDp.dp.toPx(),
                                physShadow.contactAoAlpha,
                            )
                            wallShadowShader.setFloatUniform(
                                "uUmbraParams",
                                physShadow.umbraOffsetXDp.dp.toPx(),
                                physShadow.umbraOffsetYDp.dp.toPx(),
                                physShadow.umbraBlurDp.dp.toPx(),
                                physShadow.umbraAlpha,
                            )
                            wallShadowShader.setFloatUniform(
                                "uPenumbraParams",
                                physShadow.penumbraOffsetXDp.dp.toPx(),
                                physShadow.penumbraOffsetYDp.dp.toPx(),
                                physShadow.penumbraBlurDp.dp.toPx(),
                                physShadow.penumbraAlpha,
                            )
                            wallShadowShader.setFloatUniform(
                                "uShadowMeta",
                                physShadow.contactTopEdgeRatio,
                                physShadow.trapezoidPerspectiveSpread,
                                physShadow.wallRoughnessModulation,
                                thermalFlag,
                            )
                            wallShadowShader.setFloatUniform(
                                "uCoolShadowColor",
                                physShadow.coolShadowRed,
                                physShadow.coolShadowGreen,
                                physShadow.coolShadowBlue,
                            )
                        }
                        translate(left = -padH, top = -padTop) {
                            drawRect(
                                brush = wallShadowBrush,
                                size = Size(shadowCanvasW, shadowCanvasH),
                            )
                        }
                    } else {
                        // 非中心侧卡或 API 33 以下安全回退：轻量多层偏冷深炭物理投影
                        val shadowSpec = MuseumWallLightingContract.computeFrameWallShadowSpec(
                            gyroTiltX = currentTiltX,
                            gyroTiltY = currentTiltY,
                            cardRotationYDeg = cardRotationYDeg,
                            enableDynamicLight = activeDynamicLight,
                        )
                        val focusDepthSpec = latestSpotlightFocusSpec
                        val castShiftX = shadowSpec.castOffsetXDp.dp.toPx()
                        val castShiftY = shadowSpec.castOffsetYDp.dp.toPx()
                        val castSpreadX = (shadowSpec.castSpreadXDp * focusDepthSpec.sideCardCastSpreadMultiplier).dp.toPx()
                        val castSpreadY = (shadowSpec.castSpreadYDp * focusDepthSpec.sideCardCastSpreadMultiplier).dp.toPx()
                        val aoShiftX = shadowSpec.aoOffsetXDp.dp.toPx()
                        val aoShiftY = shadowSpec.aoOffsetYDp.dp.toPx()
                        val aoSpread = (shadowSpec.aoSpreadDp * (1f + (focusDepthSpec.sideCardCastSpreadMultiplier - 1f) * 0.45f)).dp.toPx()
                        val aoCornerPx = shadowSpec.aoCornerRadiusDp.dp.toPx()
                        val castCornerBasePx = shadowSpec.castCornerRadiusDp.dp.toPx()
                        val effectiveAoAlpha = (shadowSpec.aoAlpha * focusDepthSpec.sideCardAoAttenuation).coerceIn(0f, 1f)
                        val effectiveCastAlpha = (shadowSpec.castAlpha * focusDepthSpec.sideCardCastAlphaAttenuation).coerceIn(0f, 1f)

                        val ambientCx = w * 0.5f + castShiftX * 0.78f
                        val ambientCy = h * 0.55f + castShiftY * 0.92f
                        withTransform({
                            translate(left = ambientCx, top = ambientCy)
                            scale(
                                scaleX = focusDepthSpec.sideCardCastSpreadMultiplier,
                                scaleY = ambientScaleY * focusDepthSpec.sideCardCastSpreadMultiplier,
                                pivot = Offset.Zero,
                            )
                        }) {
                            drawCircle(
                                brush = cachedAmbientBrush,
                                radius = ambientRx,
                                center = Offset.Zero,
                                alpha = focusDepthSpec.sideCardCastAlphaAttenuation,
                            )
                        }

                        val softLayers = shadowSpec.castSoftLayers.coerceAtLeast(1)
                        val layerAlphaScale = (effectiveCastAlpha / 0.34f).coerceIn(0.35f, 1.35f)
                        for (layer in softLayers downTo 1) {
                            val t = layer / softLayers.toFloat()
                            val spreadX = t * castSpreadX
                            val spreadY = t * castSpreadY
                            val falloff = (1f - t) * (1f - t)
                            val alpha = ((0.014f + falloff * 0.115f) * layerAlphaScale).coerceIn(0f, 0.16f)
                            val corner = castCornerBasePx * (0.5f + t * 1.35f)
                            drawRoundRect(
                                color = cachedCastBaseColor.copy(alpha = alpha),
                                topLeft = Offset(
                                    x = castShiftX * t - spreadX * 0.42f,
                                    y = castShiftY * t - spreadY * 0.12f,
                                ),
                                size = Size(w + spreadX * 0.84f, h + spreadY * 0.60f),
                                cornerRadius = CornerRadius(corner, corner),
                            )
                        }

                        drawRoundRect(
                            color = cachedAoColor.copy(alpha = effectiveAoAlpha),
                            topLeft = Offset(
                                x = aoShiftX - aoSpread * 0.46f,
                                y = aoShiftY - aoSpread * 0.22f,
                            ),
                            size = Size(
                                width = w + aoSpread * 0.96f,
                                height = h + aoSpread * 0.92f,
                            ),
                            cornerRadius = CornerRadius(aoCornerPx, aoCornerPx),
                        )
                    }

                    // 2A. 实体 3D 外框厚度立面（右侧与底侧物理厚边挤压，随耦合主光与陀螺仪微调透视露边，复用 Path 零每帧分配）
                    val extrudeRight = (3.6f - effectiveLightX * 1.1f).coerceIn(2.0f, 5.2f).dp.toPx()
                    val extrudeBottom = (4.4f + effectiveLightY * 1.0f).coerceIn(2.8f, 6.0f).dp.toPx()
                    rightThicknessPath.reset()
                    rightThicknessPath.moveTo(w, 0f)
                    rightThicknessPath.lineTo(w + extrudeRight, extrudeBottom * 0.72f)
                    rightThicknessPath.lineTo(w + extrudeRight, h + extrudeBottom)
                    rightThicknessPath.lineTo(w, h)
                    rightThicknessPath.close()
                    drawPath(
                        path = rightThicknessPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                animatedShadeFace,
                                animatedSideWall,
                                Color(0xFF050507),
                            ),
                            startY = 0f,
                            endY = h + extrudeBottom,
                        ),
                    )
                    bottomThicknessPath.reset()
                    bottomThicknessPath.moveTo(0f, h)
                    bottomThicknessPath.lineTo(w, h)
                    bottomThicknessPath.lineTo(w + extrudeRight, h + extrudeBottom)
                    bottomThicknessPath.lineTo(extrudeRight * 0.72f, h + extrudeBottom)
                    bottomThicknessPath.close()
                    drawPath(
                        path = bottomThicknessPath,
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                animatedSideWall,
                                Color(0xFF070709),
                                Color(0xFF030305),
                            ),
                            startX = 0f,
                            endX = w + extrudeRight,
                        ),
                    )
                    // 外框右下厚边折角微棱线
                    drawLine(
                        color = cachedExtrudeEdgeColor,
                        start = Offset(w, h),
                        end = Offset(w + extrudeRight, h + extrudeBottom),
                        strokeWidth = cachedExtrudeEdgeStroke,
                    )

                    // 7 级稀有度画框背后极弱环境漫反射（神器 <= 0.12 / 史诗 <= 0.15 / 传说与神话 <= 0.17，零喧宾夺主）
                    if (animatedRarityGlowAlpha > 0.005f) {
                        val cycleSec = resolvedRarity?.sweepCycleSeconds ?: 0f
                        val breath = if (cycleSec > 0f && isCenterSlot) {
                            0.84f + 0.16f * sin((developTimeSecondsProvider() / cycleSec) * (2.0 * PI)).toFloat()
                        } else {
                            1f
                        }
                        val effectiveGlow = (animatedRarityGlowAlpha * breath).coerceAtMost(0.17f)
                        drawRoundRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    animatedRarityPrimary.copy(alpha = effectiveGlow),
                                    animatedRaritySecondary.copy(alpha = effectiveGlow * 0.45f),
                                    Color.Transparent,
                                ),
                                center = Offset(w * 0.5f, h * 0.52f),
                                radius = maxOf(w, h) * 0.72f,
                            ),
                            topLeft = Offset(-cachedRarityGlowPad, -cachedRarityGlowPad),
                            size = Size(w + cachedRarityGlowPad * 2f, h + cachedRarityGlowPad * 2f),
                            cornerRadius = cachedRarityGlowCorner,
                        )
                    }
                }
            }
            .graphicsLayer {
                // 克制的陀螺仪 3D 微倾，仅中心焦点卡在绘制阶段读取 provider，与墙面投影和玻璃斜光形成物理闭环
                clip = false
                cameraDistance = 16f * density
                val activeDynamicLight = enableDynamicLight && isCenterSlot
                rotationX = if (activeDynamicLight) (-tiltYProvider() * 1.8f).coerceIn(-3.5f, 3.5f) else 0f
                rotationY = if (activeDynamicLight) (tiltXProvider() * 2.2f).coerceIn(-3.0f, 3.0f) else 0f
            }
            .then(frameClickModifier),
    ) {
        // 层 2B–5：多阶梯 45° 斜接外框 + 香槟内衬线 + 无酸棉纸卡纸 + 深陷内槽 AO + 45° 斜切内窗倒角
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val activeDynamicLight = enableDynamicLight && isCenterSlot
            val coupledLight = MuseumLightingPhysicsContract.computeCoupledLightVector(
                gyroTiltX = if (activeDynamicLight) tiltXProvider() else 0f,
                gyroTiltY = if (activeDynamicLight) tiltYProvider() else 0f,
                cardRotationYDeg = cardRotationYDeg,
                enableDynamicLight = activeDynamicLight,
            )
            val effectiveLightX = coupledLight.lightX
            val effectiveLightY = coupledLight.lightY
            val framePx = outerFrameDp.toPx()
            val filletPx = brassFilletDp.toPx()
            val matLeftPx = matSideDp.toPx()
            val matTopPx = matTopDp.toPx()
            val matBottomPx = matBottomDp.toPx()
            val bevelPx = bevelDp.toPx()

            // === 层 3：极细香槟金属内衬线（Gallery Inner Fillet） ===
            val filletLeft = framePx
            val filletTop = framePx
            val filletW = w - framePx * 2f
            val filletH = h - framePx * 2f
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFEDE4D4),
                        Color(0xFFD5C7B0),
                        Color(0xFFBBA98E),
                        Color(0xFFE7DEC9),
                    ),
                    start = Offset(filletLeft, filletTop),
                    end = Offset(filletLeft + filletW, filletTop + filletH),
                ),
                topLeft = Offset(filletLeft, filletTop),
                size = Size(filletW, filletH),
            )

            // === 层 4：博物馆无酸棉纸卡纸（AGSL PaperFiberShader 现代棉纸肌理，API 33 安全回退） ===
            val matLeft = filletLeft + filletPx
            val matTop = filletTop + filletPx
            val matW = (filletW - filletPx * 2f).coerceAtLeast(1f)
            val matH = (filletH - filletPx * 2f).coerceAtLeast(1f)
            if (matPaperShader != null && matPaperBrush != null) {
                val effectiveMatWarmth = (matWarmth + archivalMatTint.recommendedPaperWarmth * 0.35f)
                    .coerceIn(0f, 1f)
                matPaperShader.setFloatUniform("uResolution", matW, matH)
                matPaperShader.setFloatUniform("uTilt", effectiveLightX, effectiveLightY)
                matPaperShader.setFloatUniform("uWarmth", effectiveMatWarmth)
                matPaperShader.setFloatUniform("uDeboss", 0.0f)
                translate(left = matLeft, top = matTop) {
                    drawRect(
                        brush = matPaperBrush,
                        size = Size(matW, matH),
                    )
                }
                // 极克制无酸卡纸微色温柔纱，保留 AGSL 棉纸纤维同时呼应照片氛围冷暖
                drawRect(
                    color = animatedArchivalMatSurface.copy(alpha = 0.22f),
                    topLeft = Offset(matLeft, matTop),
                    size = Size(matW, matH),
                )
            } else {
                drawRect(
                    color = animatedArchivalMatSurface,
                    topLeft = Offset(matLeft, matTop),
                    size = Size(matW, matH),
                )
            }
            if (matTintColor != null) {
                drawRect(
                    color = matTintColor.copy(alpha = 0.42f),
                    topLeft = Offset(matLeft, matTop),
                    size = Size(matW, matH),
                )
            }

            // === 层 2B：物理 PBR 3D 铣削 45° 斜接实木/金属外框 + 物理内槽环境光遮蔽（rabbetAO） ===
            if (framePbrShader != null && framePbrBrush != null) {
                framePbrShader.setFloatUniform("uResolution", w.coerceAtLeast(1f), h.coerceAtLeast(1f))
                framePbrShader.setFloatUniform("uFrameWidth", framePx)
                framePbrShader.setFloatUniform("uTilt", effectiveLightX, effectiveLightY)
                framePbrShader.setFloatUniform("uMaterialMode", frameStyle.pbrMaterialMode)
                framePbrShader.setFloatUniform("uRabbetShadowWidth", 5.5.dp.toPx())
                drawRect(brush = framePbrBrush)
            } else {
                // API 33 以下安全回退：矢量 45° 斜接外框与方向内槽阴影
                val outerLipPx = framePx * 0.22f
                val innerSlopeStart = framePx * 0.76f

                topMiterPath.reset()
                topMiterPath.moveTo(0f, 0f)
                topMiterPath.lineTo(w, 0f)
                topMiterPath.lineTo(w - framePx, framePx)
                topMiterPath.lineTo(framePx, framePx)
                topMiterPath.close()
                bottomMiterPath.reset()
                bottomMiterPath.moveTo(0f, h)
                bottomMiterPath.lineTo(framePx, h - framePx)
                bottomMiterPath.lineTo(w - framePx, h - framePx)
                bottomMiterPath.lineTo(w, h)
                bottomMiterPath.close()
                leftMiterPath.reset()
                leftMiterPath.moveTo(0f, 0f)
                leftMiterPath.lineTo(framePx, framePx)
                leftMiterPath.lineTo(framePx, h - framePx)
                leftMiterPath.lineTo(0f, h)
                leftMiterPath.close()
                rightMiterPath.reset()
                rightMiterPath.moveTo(w, 0f)
                rightMiterPath.lineTo(w, h)
                rightMiterPath.lineTo(w - framePx, h - framePx)
                rightMiterPath.lineTo(w - framePx, framePx)
                rightMiterPath.close()

                val topMiter = topMiterPath
                val bottomMiter = bottomMiterPath
                val leftMiter = leftMiterPath
                val rightMiter = rightMiterPath

                drawPath(
                    path = topMiter,
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to animatedRidgeHighlight.copy(alpha = 0.85f),
                            0.18f to animatedLitFace,
                            0.72f to animatedMidFace,
                            1.00f to animatedShadeFace,
                        ),
                        startY = 0f,
                        endY = framePx,
                    ),
                )
                drawPath(
                    path = bottomMiter,
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to animatedLitFace,
                            0.26f to animatedMidFace,
                            0.78f to animatedShadeFace,
                            1.00f to animatedSideWall,
                        ),
                        startY = h - framePx,
                        endY = h,
                    ),
                )
                drawPath(
                    path = leftMiter,
                    brush = Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.00f to animatedLitFace,
                            0.22f to animatedLitFace,
                            0.74f to animatedMidFace,
                            1.00f to animatedShadeFace,
                        ),
                        startX = 0f,
                        endX = framePx,
                    ),
                )
                drawPath(
                    path = rightMiter,
                    brush = Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.00f to animatedLitFace.copy(alpha = 0.82f),
                            0.24f to animatedMidFace,
                            0.78f to animatedShadeFace,
                            1.00f to animatedSideWall,
                        ),
                        startX = w - framePx,
                        endX = w,
                    ),
                )

                val grainColor = animatedGrainTint.copy(alpha = 0.24f)
                val grainSteps = 5
                for (i in 1..grainSteps) {
                    val inset = outerLipPx + (innerSlopeStart - outerLipPx) * (i / (grainSteps + 1f))
                    drawRect(
                        color = grainColor,
                        topLeft = Offset(inset, inset),
                        size = Size(w - inset * 2f, h - inset * 2f),
                        style = Stroke(width = 0.65.dp.toPx()),
                    )
                }

                val seamStroke = 0.95.dp.toPx()
                val seamDark = animatedMiterSeam.copy(alpha = 0.82f)
                drawLine(seamDark, Offset(0f, 0f), Offset(framePx, framePx), seamStroke)
                drawLine(seamDark, Offset(w, 0f), Offset(w - framePx, framePx), seamStroke)
                drawLine(seamDark, Offset(0f, h), Offset(framePx, h - framePx), seamStroke)
                drawLine(seamDark, Offset(w, h), Offset(w - framePx, h - framePx), seamStroke)

                val topRabbetShadowPx = 4.5.dp.toPx()
                drawRect(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color(0xFF0A0A0D).copy(alpha = 0.28f),
                            0.38f to Color(0xFF141418).copy(alpha = 0.12f),
                            1.00f to Color.Transparent,
                        ),
                        startY = matTop,
                        endY = matTop + topRabbetShadowPx,
                    ),
                    topLeft = Offset(matLeft, matTop),
                    size = Size(matW, topRabbetShadowPx),
                )
                val leftRabbetShadowPx = 3.2.dp.toPx()
                drawRect(
                    brush = Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.00f to Color(0xFF0A0A0D).copy(alpha = 0.18f),
                            0.42f to Color(0xFF141418).copy(alpha = 0.07f),
                            1.00f to Color.Transparent,
                        ),
                        startX = matLeft,
                        endX = matLeft + leftRabbetShadowPx,
                    ),
                    topLeft = Offset(matLeft, matTop),
                    size = Size(leftRabbetShadowPx, matH),
                )
            }

            // 外框内沿与香槟内衬交界极细接触暗缝
            drawRect(
                color = Color.Black.copy(alpha = 0.38f),
                topLeft = Offset(filletLeft, filletTop),
                size = Size(filletW, filletH),
                style = Stroke(width = 0.75.dp.toPx()),
            )
            // 7 级稀有度克制内衬微光细边（仅高级..神话生效，绝不遮挡照片画面）
            val linerWidthDp = resolvedRarity?.innerLinerWidthDp ?: 0f
            if (linerWidthDp > 0.05f && animatedRarityLinerAlpha > 0.01f) {
                val strokePx = linerWidthDp.dp.toPx()
                val cycleSec = resolvedRarity?.sweepCycleSeconds ?: 0f
                val linerBrush = if (cycleSec > 0f && resolvedRarity != null && isCenterSlot) {
                    // 传说（6s/周绯红漆金）与神话（8s/周淡虹彩珍珠母贝）极慢速流光扫边
                    val tSec = developTimeSecondsProvider()
                    val angle = ((tSec % cycleSec) / cycleSec) * (2.0 * PI)
                    val cx = filletLeft + filletW * 0.5f
                    val cy = filletTop + filletH * 0.5f
                    val r = maxOf(filletW, filletH) * 0.65f
                    val dx = (cos(angle) * r).toFloat()
                    val dy = (sin(angle) * r).toFloat()
                    val shimmerColors = if (resolvedRarity == PhotoRarity.MYTHIC) {
                        // 380nm–520nm 薄膜干涉珍珠母贝虹彩：结合时间相位与耦合主光水平偏移微移
                        val basePhase = ((tSec % cycleSec) / cycleSec) + effectiveLightX * 0.14f
                        listOf(0.0f, 0.25f, 0.50f, 0.75f, 1.0f).map { step ->
                            PhotoRarity.sampleThinFilmIridescence(basePhase + step * 0.65f)
                                .copy(alpha = animatedRarityLinerAlpha)
                        }
                    } else {
                        listOf(
                            animatedRarityPrimary.copy(alpha = animatedRarityLinerAlpha * 0.55f),
                            animatedRaritySecondary.copy(alpha = animatedRarityLinerAlpha),
                            animatedRarityPrimary.copy(alpha = animatedRarityLinerAlpha * 0.72f),
                        )
                    }
                    Brush.linearGradient(
                        colors = shimmerColors,
                        start = Offset(cx - dx, cy - dy),
                        end = Offset(cx + dx, cy + dy),
                    )
                } else {
                    Brush.linearGradient(
                        colors = listOf(
                            animatedRarityPrimary.copy(alpha = animatedRarityLinerAlpha),
                            animatedRaritySecondary.copy(alpha = animatedRarityLinerAlpha * 0.85f),
                        ),
                        start = Offset(filletLeft, filletTop),
                        end = Offset(filletLeft + filletW, filletTop + filletH),
                    )
                }
                drawRect(
                    brush = linerBrush,
                    topLeft = Offset(filletLeft + strokePx * 0.5f, filletTop + strokePx * 0.5f),
                    size = Size(
                        (filletW - strokePx).coerceAtLeast(1f),
                        (filletH - strokePx).coerceAtLeast(1f),
                    ),
                    style = Stroke(width = strokePx),
                )
            }

            // === 层 5：45° 斜切卡纸内窗倒角（真实卡纸厚度切面与锐利折角光影） ===
            val winOutL = matLeft + matLeftPx
            val winOutT = matTop + matTopPx
            val winOutR = matLeft + matW - matLeftPx
            val winOutB = matTop + matH - matBottomPx

            val winInL = winOutL + bevelPx
            val winInT = winOutT + bevelPx
            val winInR = winOutR - bevelPx
            val winInB = winOutB - bevelPx

            // 上斜切面（背顶光，较深棉纸截面，复用 bevelPath 零每帧分配）
            bevelPath.reset()
            bevelPath.moveTo(winOutL, winOutT)
            bevelPath.lineTo(winOutR, winOutT)
            bevelPath.lineTo(winInR, winInT)
            bevelPath.lineTo(winInL, winInT)
            bevelPath.close()
            drawPath(
                path = bevelPath,
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFD5D0C6), Color(0xFFC7C1B6)),
                    startY = winOutT,
                    endY = winInT,
                ),
            )
            // 左斜切面（侧背光，柔和中灰棉纸截面）
            bevelPath.reset()
            bevelPath.moveTo(winOutL, winOutT)
            bevelPath.lineTo(winInL, winInT)
            bevelPath.lineTo(winInL, winInB)
            bevelPath.lineTo(winOutL, winOutB)
            bevelPath.close()
            drawPath(
                path = bevelPath,
                color = Color(0xFFDFDBD2),
            )
            // 下斜切面（朝上承接顶灯直射，纯净高亮白边）
            bevelPath.reset()
            bevelPath.moveTo(winOutL, winOutB)
            bevelPath.lineTo(winInL, winInB)
            bevelPath.lineTo(winInR, winInB)
            bevelPath.lineTo(winOutR, winOutB)
            bevelPath.close()
            drawPath(
                path = bevelPath,
                color = Color(0xFFFFFFFF),
            )
            // 右斜切面（次亮暖白截面）
            bevelPath.reset()
            bevelPath.moveTo(winOutR, winOutT)
            bevelPath.lineTo(winOutR, winOutB)
            bevelPath.lineTo(winInR, winInB)
            bevelPath.lineTo(winInR, winInT)
            bevelPath.close()
            drawPath(
                path = bevelPath,
                color = Color(0xFFF7F5F0),
            )
            // 内窗外沿极细折角阴影线，让卡纸切口立体边界一目了然
            drawRect(
                color = Color(0xFF1A1816).copy(alpha = 0.14f),
                topLeft = Offset(winOutL, winOutT),
                size = Size(winOutR - winOutL, winOutB - winOutT),
                style = Stroke(width = 0.65.dp.toPx()),
            )
        }

        // === 层 5B：drawWithCache 零分配 1.25.dp 45° 斜切无酸博物馆卡纸纸芯微工艺 ===
        // 仅在画框尺寸变化时预构建四边 45° 梯形纸芯 Path，每帧仅读取耦合主光权重绘制暖象牙受光芯线与背光微嵌阴影
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val coreWidthPx = MuseumLightingPhysicsContract.MAT_BEVEL_CORE_DP.dp.toPx()
                    val innerL = innerInsetSide.toPx()
                    val innerT = innerInsetTop.toPx()
                    val innerR = (w - innerInsetSide.toPx()).coerceAtLeast(innerL)
                    val innerB = (h - innerInsetBottom.toPx()).coerceAtLeast(innerT)
                    val outerL = (innerL - coreWidthPx).coerceAtLeast(0f)
                    val outerT = (innerT - coreWidthPx).coerceAtLeast(0f)
                    val outerR = (innerR + coreWidthPx).coerceAtMost(w)
                    val outerB = (innerB + coreWidthPx).coerceAtMost(h)

                    val topCorePath = Path().apply {
                        moveTo(outerL, outerT)
                        lineTo(outerR, outerT)
                        lineTo(innerR, innerT)
                        lineTo(innerL, innerT)
                        close()
                    }
                    val leftCorePath = Path().apply {
                        moveTo(outerL, outerT)
                        lineTo(innerL, innerT)
                        lineTo(innerL, innerB)
                        lineTo(outerL, outerB)
                        close()
                    }
                    val bottomCorePath = Path().apply {
                        moveTo(outerL, outerB)
                        lineTo(innerL, innerB)
                        lineTo(innerR, innerB)
                        lineTo(outerR, outerB)
                        close()
                    }
                    val rightCorePath = Path().apply {
                        moveTo(outerR, outerT)
                        lineTo(outerR, outerB)
                        lineTo(innerR, innerB)
                        lineTo(innerR, innerT)
                        close()
                    }
                    val cornerStrokePx = 0.55.dp.toPx()
                    val bevelWarmHighlight = Color(0xFFFFF8EC) // 3600K 暖白掠射光映照无酸棉纸切芯
                    val bevelBacklitShade = Color(0xFF282522)  // 顶部朝下背光斜切面微暗影
                    onDrawBehind {
                        val activeDynamicLight = enableDynamicLight && isCenterSlot
                        val coupledLight = MuseumLightingPhysicsContract.computeCoupledLightVector(
                            gyroTiltX = if (activeDynamicLight) tiltXProvider() else 0f,
                            gyroTiltY = if (activeDynamicLight) tiltYProvider() else 0f,
                            cardRotationYDeg = cardRotationYDeg,
                            enableDynamicLight = activeDynamicLight,
                        )
                        val bevelLight = MuseumLightingPhysicsContract.computeMatBevelLighting(
                            lightVector = coupledLight,
                        )
                        val rabbetSpec = MuseumFramePhysicalShadowContract.computeMatRabbetShadowSpec(
                            lightX = coupledLight.lightX,
                            lightY = coupledLight.lightY,
                            enableDynamicLight = activeDynamicLight,
                        )
                        val frameOptics = GalleryAmbientOpticsCohesionContract.resolveFrameOpticalResponse(
                            frameStyle = latestFrameStyle,
                            renderTier = latestRenderTier,
                        )
                        val bevelEdgeBoost = frameOptics.matBevelEdgeBoost
                        val materialGrazingTint = Color(frameOptics.grazingHighlightArgb)
                        val adaptiveCoreHighlight = latestBevelCoreHighlight
                        val adaptiveCoreShadow = latestBevelCoreShadow

                        // 顶部 45° 斜切面（朝下背离顶部 3600K 射灯 → 背光微暗面，形成真实立体凹槽感）
                        drawPath(
                            path = topCorePath,
                            color = adaptiveCoreShadow.copy(alpha = (bevelLight.topHighlightAlpha * 0.24f).coerceIn(0.08f, 0.24f)),
                        )
                        drawPath(
                            path = topCorePath,
                            color = bevelBacklitShade.copy(alpha = rabbetSpec.topBevelShadeAlpha),
                        )

                        // 左/右 45° 斜切面（随顶光水平偏移与画框材质 3600K 光学响应微调棉纸受光层次）
                        drawPath(
                            path = leftCorePath,
                            color = adaptiveCoreHighlight.copy(
                                alpha = (rabbetSpec.leftBevelLightAlpha * 0.62f * bevelEdgeBoost).coerceIn(0f, 0.92f),
                            ),
                        )
                        drawPath(
                            path = rightCorePath,
                            color = adaptiveCoreHighlight.copy(
                                alpha = (rabbetSpec.rightBevelLightAlpha * 0.72f * bevelEdgeBoost).coerceIn(0f, 0.92f),
                            ),
                        )

                        // 底部 45° 斜切面（朝上直迎顶部 3600K 轨道射灯 → 捕获暖白掠射高光，并与画框材质镜面温色协同）
                        val bottomHighlightAlpha = (rabbetSpec.bottomBevelHighlightAlpha * bevelEdgeBoost).coerceIn(0f, 0.96f)
                        drawPath(
                            path = bottomCorePath,
                            color = bevelWarmHighlight.copy(alpha = bottomHighlightAlpha),
                        )
                        drawPath(
                            path = bottomCorePath,
                            color = materialGrazingTint.copy(alpha = (bottomHighlightAlpha * 0.16f).coerceIn(0f, 0.18f)),
                        )
                        drawLine(
                            color = Color(0xFFFFFBF2).copy(alpha = (bottomHighlightAlpha * 0.85f).coerceIn(0f, 0.94f)),
                            start = Offset(innerL, innerB),
                            end = Offset(innerR, innerB),
                            strokeWidth = cornerStrokePx,
                        )

                        // 四角 45° 斜切拼角微棱线，强化无酸棉纸切口立体边界
                        val cornerColor = Color(0xFF1A1816).copy(alpha = 0.22f)
                        drawLine(cornerColor, Offset(outerL, outerT), Offset(innerL, innerT), cornerStrokePx)
                        drawLine(cornerColor, Offset(outerR, outerT), Offset(innerR, innerT), cornerStrokePx)
                        drawLine(cornerColor, Offset(outerL, outerB), Offset(innerL, innerB), cornerStrokePx)
                        drawLine(cornerColor, Offset(outerR, outerB), Offset(innerR, innerB), cornerStrokePx)
                    }
                },
        )

        // === 层 6：内窗实拍照片 / 亚麻空画布 + 真实卡纸内窗投射影 + 防眩光博物馆光学玻璃覆膜 ===
        // 严格使用内窗孔径圆角矩形裁切，确保像素针瀑布 AGSL RenderEffect 仅在 3D 画框内窗孔径内显影，绝不向外溢出
        val innerApertureShape = remember {
            RoundedCornerShape(ArtworkFrameProportions.INNER_APERTURE_CORNER_DP.dp)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = innerInsetSide,
                    end = innerInsetSide,
                    top = innerInsetTop,
                    bottom = innerInsetBottom,
                )
                .clipToBounds()
                .clip(innerApertureShape)
                .background(Color(0xFF010102)),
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
                // 照片原图与 iOS Paper 手账叠层共享单一绘制期 graphicsLayer 微景深视差（最大 ±3.5dp + 1.035× 防露黑预放大），
                // 确保照片与手账笔迹/贴纸/便签 100% 像素级锁死同步、零相对漂移、零组合期重组；
                // 显影结束瞬间通过平滑融合权重（0f -> 1f）渐进启用视差与微幅预放大，彻底消除显影落定 1 帧缩放/位移跳动。
                val parallaxDevelopBlendState = animateFloatAsState(
                    targetValue = if (isDevelopActive) 0f else 1f,
                    animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
                    label = "innerParallaxDevelopBlend",
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val currentChoreography = PixelNeedleDevelopChoreographyContract.computeDevelopChoreographyFrame(
                                progress = latestDevelopProgressProvider(),
                                density = density,
                                apertureWidthPx = size.width,
                                apertureHeightPx = size.height,
                            )
                            val parallaxSpec = GalleryAndDarkroomFlowCohesionContract.computeFrameInnerDepthParallax(
                                deckSlotOffset = deckSlotOffsetProvider(),
                                gyroTiltX = tiltXProvider(),
                                gyroTiltY = tiltYProvider(),
                                isCenterSlot = isCenterSlot,
                                isDeveloping = isDevelopActive || currentChoreography.isEffectActive,
                                renderTier = latestRenderTier,
                            )
                            val blend = parallaxDevelopBlendState.value.coerceIn(0f, 1f)
                            val blendedScale = 1f + (parallaxSpec.overscanScale - 1f) * blend
                            scaleX = blendedScale
                            scaleY = blendedScale
                            translationX = parallaxSpec.offsetXDp.dp.toPx() * blend
                            translationY = parallaxSpec.offsetYDp.dp.toPx() * blend
                        },
                ) {
                    // 首页 3D 画框内直接对真实照片挂接 AGSL 纯净像素针瀑布 RenderEffect（100% 原图像素采样，clipToBounds + clip = true + RectangleShape 硬件锁死内窗矩形，绘制期延迟读取进度与热降级预算，首尾静止态 renderEffect = null 零开销直出）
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

                    // iOS Paper 手账物理装裱叠层：精准落于照片原图之上、45° 无酸卡纸内槽阴影与防眩光光学玻璃掠射反光之下；
                    // 像素针瀑布显影进行中自动隐藏，避免干扰显影动画。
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
                // 空展厅态（严格零内置样片）：深邃黑曜绒画布肌理与引导
                EmptyLinenCanvas(modifier = Modifier.fillMaxSize())
            }

            // 卡纸 45° 斜切口与内槽投射至照片表面边缘的立体压合内阴影 + 通透防眩博物馆光学玻璃覆膜（drawWithCache 零每帧分配）
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val innerLipStrokePx = 0.5.dp.toPx()
                        val shadowInk = Color(0xFF07080D) // 偏冷深炭压合内影，贴合 3600K 顶光冷暖反差
                        val cachedTopBrush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to shadowInk.copy(alpha = 1.00f),
                                0.22f to shadowInk.copy(alpha = 0.58f),
                                0.56f to shadowInk.copy(alpha = 0.19f),
                                1.00f to Color.Transparent,
                            ),
                            startY = 0f,
                            endY = 1f,
                        )
                        val cachedLeftBrush = Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.00f to shadowInk.copy(alpha = 1.00f),
                                0.30f to shadowInk.copy(alpha = 0.44f),
                                1.00f to Color.Transparent,
                            ),
                            startX = 0f,
                            endX = 1f,
                        )
                        val cachedRightBrush = Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.00f to Color.Transparent,
                                0.70f to shadowInk.copy(alpha = 0.44f),
                                1.00f to shadowInk.copy(alpha = 1.00f),
                            ),
                            startX = 0f,
                            endX = 1f,
                        )
                        val cachedBottomBrush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to Color.Transparent,
                                0.65f to shadowInk.copy(alpha = 0.45f),
                                1.00f to shadowInk.copy(alpha = 1.00f),
                            ),
                            startY = 0f,
                            endY = 1f,
                        )

                        onDrawBehind {
                            val activeDynamicLight = enableDynamicLight && isCenterSlot
                            val coupledLight = MuseumLightingPhysicsContract.computeCoupledLightVector(
                                gyroTiltX = if (activeDynamicLight) tiltXProvider() else 0f,
                                gyroTiltY = if (activeDynamicLight) tiltYProvider() else 0f,
                                cardRotationYDeg = cardRotationYDeg,
                                enableDynamicLight = activeDynamicLight,
                            )
                            val rabbetSpec = MuseumFramePhysicalShadowContract.computeMatRabbetShadowSpec(
                                lightX = coupledLight.lightX,
                                lightY = coupledLight.lightY,
                                enableDynamicLight = activeDynamicLight,
                            )
                            val glintSpec = MuseumLightingPhysicsContract.computeGlassGlintSpec(
                                lightVector = coupledLight,
                                aspectRatio = frameAspectRatio,
                            )
                            val w = size.width
                            val h = size.height

                            // 1. 顶部 45° 卡纸斜切口向照片上边缘投射的 2.5..5.5dp 清晰立体压合内阴影
                            val topShadowPx = rabbetSpec.topShadowDepthDp.dp.toPx().coerceAtLeast(1f)
                            withTransform({
                                scale(scaleX = 1f, scaleY = topShadowPx, pivot = Offset.Zero)
                            }) {
                                drawRect(
                                    brush = cachedTopBrush,
                                    size = Size(w, 1f),
                                    alpha = rabbetSpec.topShadowAlpha,
                                )
                            }

                            // 2. 左右两侧按顶光方向形成的不对称微压影
                            val leftShadowPx = rabbetSpec.leftShadowDepthDp.dp.toPx().coerceAtLeast(1f)
                            withTransform({
                                scale(scaleX = leftShadowPx, scaleY = 1f, pivot = Offset.Zero)
                            }) {
                                drawRect(
                                    brush = cachedLeftBrush,
                                    size = Size(1f, h),
                                    alpha = rabbetSpec.leftShadowAlpha,
                                )
                            }

                            val rightShadowPx = rabbetSpec.rightShadowDepthDp.dp.toPx().coerceAtLeast(1f)
                            withTransform({
                                translate(left = w - rightShadowPx, top = 0f)
                                scale(scaleX = rightShadowPx, scaleY = 1f, pivot = Offset.Zero)
                            }) {
                                drawRect(
                                    brush = cachedRightBrush,
                                    size = Size(1f, h),
                                    alpha = rabbetSpec.rightShadowAlpha,
                                )
                            }

                            // 3. 底边极浅接触微影（严格远小于顶边，形成真实凹槽嵌入感而非平面黑框）
                            val bottomShadowPx = rabbetSpec.bottomShadowDepthDp.dp.toPx().coerceAtLeast(1f)
                            withTransform({
                                translate(left = 0f, top = h - bottomShadowPx)
                                scale(scaleX = 1f, scaleY = bottomShadowPx, pivot = Offset.Zero)
                            }) {
                                drawRect(
                                    brush = cachedBottomBrush,
                                    size = Size(w, 1f),
                                    alpha = rabbetSpec.bottomShadowAlpha,
                                )
                            }

                            // 4. 博物馆防眩光学玻璃（Tru Vue Optium 标杆）：
                            // 中心完全通透无雾感，仅保留极克制（<= 0.065f）对角掠射反光与内槽玻璃边缘微光，
                            // 并由 GalleryAmbientOpticsCohesionContract 统一协调三种画框材质在 3600K 顶光下的反射语汇
                            val frameOptics = GalleryAmbientOpticsCohesionContract.resolveFrameOpticalResponse(
                                frameStyle = latestFrameStyle,
                                renderTier = latestRenderTier,
                            )
                            val glassScale = frameOptics.glassGlintCohesionScale
                            val skyGlareAlpha = (glintSpec.primaryAlpha * glassScale)
                                .coerceIn(0f, MuseumLightingPhysicsContract.MAX_GLASS_GLINT_ALPHA)
                            val thinGlareAlpha = (glintSpec.secondaryAlpha * glassScale)
                                .coerceIn(0f, MuseumLightingPhysicsContract.MAX_GLASS_GLINT_ALPHA)
                            val centerX = w * glintSpec.sweepFraction
                            val slantTan = tan(glintSpec.slantAngleDeg * PI / 180.0).toFloat()
                            val bandHalfW = w * 0.19f
                            val bandDropH = h * 0.46f
                            val slantShiftX = bandDropH * slantTan

                            glassGlareMainPath.reset()
                            glassGlareMainPath.moveTo(centerX - bandHalfW, 0f)
                            glassGlareMainPath.lineTo(centerX + bandHalfW, 0f)
                            glassGlareMainPath.lineTo(centerX + bandHalfW - slantShiftX, bandDropH)
                            glassGlareMainPath.lineTo(centerX - bandHalfW - slantShiftX, bandDropH)
                            glassGlareMainPath.close()
                            drawPath(
                                path = glassGlareMainPath,
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color(0xFFF0F6FF).copy(alpha = skyGlareAlpha),
                                        Color(0xFFE6F0FB).copy(alpha = skyGlareAlpha * 0.28f),
                                        Color.Transparent,
                                    ),
                                    start = Offset(centerX - bandHalfW * 0.6f, 0f),
                                    end = Offset(centerX + bandHalfW * 0.5f - slantShiftX * 0.55f, bandDropH),
                                ),
                            )

                            val thinCenterX = centerX + w * 0.25f
                            val thinHalfW = w * 0.028f
                            val thinDropH = h * 0.52f
                            val thinSlantShiftX = thinDropH * slantTan
                            glassGlareThinPath.reset()
                            glassGlareThinPath.moveTo(thinCenterX - thinHalfW, 0f)
                            glassGlareThinPath.lineTo(thinCenterX + thinHalfW, 0f)
                            glassGlareThinPath.lineTo(thinCenterX + thinHalfW - thinSlantShiftX, thinDropH)
                            glassGlareThinPath.lineTo(thinCenterX - thinHalfW - thinSlantShiftX, thinDropH)
                            glassGlareThinPath.close()
                            drawPath(
                                path = glassGlareThinPath,
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color(0xFFEBF4FF).copy(alpha = thinGlareAlpha),
                                        Color.Transparent,
                                    ),
                                    start = Offset(thinCenterX, 0f),
                                    end = Offset(thinCenterX - thinSlantShiftX * 0.85f, thinDropH),
                                ),
                            )

                            // 5. 0.5dp 内槽玻璃精密倒角微光（与画框 3600K 掠射色温协同的光学边缘折射 + 底/右深影收口）
                            val edgeSheenAlpha = (glintSpec.edgeSheenAlpha * glassScale).coerceIn(0f, 0.165f)
                            val edgeSheenTint = Color(frameOptics.grazingHighlightArgb)
                            drawLine(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        edgeSheenTint.copy(alpha = edgeSheenAlpha),
                                        Color(0xFFE6F0FA).copy(alpha = edgeSheenAlpha * 0.42f),
                                        Color.Transparent,
                                    ),
                                ),
                                start = Offset(0f, innerLipStrokePx * 0.5f),
                                end = Offset(w, innerLipStrokePx * 0.5f),
                                strokeWidth = innerLipStrokePx,
                            )
                            drawLine(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        edgeSheenTint.copy(alpha = edgeSheenAlpha * 0.84f),
                                        Color(0xFFE6F0FA).copy(alpha = edgeSheenAlpha * 0.30f),
                                        Color.Transparent,
                                    ),
                                ),
                                start = Offset(innerLipStrokePx * 0.5f, 0f),
                                end = Offset(innerLipStrokePx * 0.5f, h),
                                strokeWidth = innerLipStrokePx,
                            )
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color(0xFFF2F6FF).copy(alpha = edgeSheenAlpha * 0.50f),
                                        Color.Transparent,
                                        Color(0xFF06080C).copy(alpha = 0.20f),
                                    ),
                                    start = Offset(0f, 0f),
                                    end = Offset(w, h),
                                ),
                                style = Stroke(width = innerLipStrokePx),
                            )
                        }
                    },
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
