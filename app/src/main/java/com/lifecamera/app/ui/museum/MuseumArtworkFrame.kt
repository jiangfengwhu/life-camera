package com.lifecamera.app.ui.museum

import android.os.Build
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.lifecamera.app.LifeCameraApplication
import com.lifecamera.app.camera.ViewfinderAspectContract
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PhotoNaturalDimensions
import com.lifecamera.app.data.PhotoStorage
import com.lifecamera.app.shaders.PbrGyroOpticsShader
import com.lifecamera.app.shaders.PhotoDissolveRebuildShader
import com.lifecamera.app.shaders.pbrGyroOpticsOverlay
import com.lifecamera.app.ui.journal.PaperJournalDocument
import com.lifecamera.app.ui.journal.PaperJournalReadOnlyOverlay
import com.lifecamera.app.ui.motion.SharedElementTransitionContract
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.theme.LifeFonts
import java.io.File

/**
 * 3D 实体相卡内窗孔径几何（纯 Kotlin 不可变数据，单位 dp）。
 */
data class InnerApertureBounds(
    val leftDp: Float,
    val topDp: Float,
    val widthDp: Float,
    val heightDp: Float,
    val cornerRadiusDp: Float,
)

/**
 * 3D 实体相卡比例与内窗孔径契约（与离线 3D PBR 烘焙贴图 UV 对齐）。
 */
object ArtworkFrameProportions {
    const val CARRIER_ASPECT_RATIO: Float = 900f / 1120f
    const val OUTER_CORNER_DP: Float = 22.0f
    const val OUTER_FRAME_DP: Float = 8.0f
    const val BRASS_FILLET_DP: Float = 0.0f
    const val MAT_SIDE_DP: Float = 4.0f
    const val MAT_TOP_DP: Float = 4.0f
    const val MAT_BOTTOM_DP: Float = 18.0f
    const val POLAROID_EXTRA_CHIN_DP: Float = 18.0f
    const val BEVEL_DP: Float = 0.0f
    const val INNER_APERTURE_CORNER_DP: Float = 14.0f

    fun totalSideInsetDp(): Float = OUTER_FRAME_DP + BRASS_FILLET_DP + MAT_SIDE_DP + BEVEL_DP
    fun totalTopInsetDp(): Float = OUTER_FRAME_DP + BRASS_FILLET_DP + MAT_TOP_DP + BEVEL_DP
    fun totalBottomInsetDp(): Float = OUTER_FRAME_DP + BRASS_FILLET_DP + MAT_BOTTOM_DP + BEVEL_DP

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

    fun computePhotoAreaRatio(frameWidthDp: Float = 320f, frameAspectRatio: Float = CARRIER_ASPECT_RATIO): Float {
        val frameHeightDp = frameWidthDp / frameAspectRatio
        val bounds = computeInnerApertureBounds(frameWidthDp, frameHeightDp)
        return (bounds.widthDp * bounds.heightDp) / (frameWidthDp * frameHeightDp).coerceAtLeast(1f)
    }
}

/**
 * 物理实体相片载体材质变体（保持枚举名与既有持久化记录完全兼容）：
 * - [WALNUT] → 350gsm 奶油厚棉拍立得相卡
 * - [MATTE_EBONY] → 12mm 光学透明 PMMA 亚克力磁吸块（含 4 颗车削钕磁铁）
 * - [BRUSHED_BRONZE] → 温润暖白釉面陶瓷雕塑画框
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
        pbrMaterialMode = 0f,
        litFace = Color(0xFFFFFDF9),
        midFace = Color(0xFFFAF5EC),
        shadeFace = Color(0xFFF1E9DC),
        sideWallColor = Color(0xFFE6DDD0),
        grainTint = Color(0xFFECE4D7),
        miterSeam = Color(0xFFE0D7C8),
        ridgeHighlight = Color(0xFFFFFFFF),
    ),
    MATTE_EBONY(
        pbrMaterialMode = 1f,
        litFace = Color(0xF0F7FAFE),
        midFace = Color(0xE6EEF4FB),
        shadeFace = Color(0xD8E1EAF5),
        sideWallColor = Color(0xFFD0DCEB),
        grainTint = Color(0xFFE4ECF7),
        miterSeam = Color(0xFFC5D2E3),
        ridgeHighlight = Color(0xFFFFFFFF),
    ),
    BRUSHED_BRONZE(
        pbrMaterialMode = 2f,
        litFace = Color(0xFFFFF2C2),
        midFace = Color(0xFFFFE7CB),
        shadeFace = Color(0xFFFFDCD3),
        sideWallColor = Color(0xFFF5C9BC),
        grainTint = Color(0xFFFFEAD8),
        miterSeam = Color(0xFFEAC0B3),
        ridgeHighlight = Color(0xFFFFFDF8),
    ),
}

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
 * 纯粹 4 层离线 3D PBR 烘焙实体相卡组件（100% 零 Canvas 拟物绘制）：
 * 1. 底层：`pbr_carrier_*_base.webp`（烘焙摄影棚双层软投影 + 真实厚纸/透明亚克力/弧面陶瓷基座）；
 * 2. 照片层：严格按 [PbrAssetLayoutSpec.photoWellForTheme] 归一化 UV 嵌入真实相片，
 *    无缝承接 `PhotoDissolveRebuildShader` 像素针瀑布显影与 [PaperJournalReadOnlyOverlay] 手账只读层；
 * 3. 前景层：`pbr_carrier_*_overlay.webp`（压槽内影 / 12mm 亚克力折射倒角与 4 颗钕磁铁 / 釉面反光）；
 * 4. 实时光学层：`pbrGyroOpticsOverlay` 60fps 陀螺仪动态光学流光。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MuseumArtworkFrame(
    record: MemoryRecord?,
    frameStyle: MuseumFrameStyle,
    modifier: Modifier = Modifier,
    tiltXProvider: () -> Float = { 0f },
    tiltYProvider: () -> Float = { 0f },
    developProgressProvider: () -> Float = { 1f },
    timeSecondsProvider: () -> Float = { 0f },
    isDeveloping: Boolean = false,
    renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    journalDocument: PaperJournalDocument? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    matThemeOverride: ExhibitMatTheme? = null,
    morphToAlbumTileProgress: Float = 0f,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val resolvedTheme = remember(record?.frameStyle, record?.matTheme, frameStyle, matThemeOverride) {
        matThemeOverride ?: if (record != null) {
            ExhibitMatTheme.resolveForRecord(record, frameStyle)
        } else {
            ExhibitMatTheme.resolve(null, frameStyle)
        }
    }
    val wellRect = remember(resolvedTheme) { PbrAssetLayoutSpec.photoWellForTheme(resolvedTheme) }
    val baseRes = remember(resolvedTheme) { PbrAssetLayoutSpec.carrierBaseDrawable(resolvedTheme) }
    val overlayRes = remember(resolvedTheme) { PbrAssetLayoutSpec.carrierOverlayDrawable(resolvedTheme) }
    val gyroMode = remember(resolvedTheme) {
        when (resolvedTheme) {
            ExhibitMatTheme.CREAM_OAK -> PbrGyroOpticsShader.MODE_POLAROID_GLOSS
            ExhibitMatTheme.PURE_MINIMAL -> PbrGyroOpticsShader.MODE_ACRYLIC_PRISM
            ExhibitMatTheme.MINT_SALT -> PbrGyroOpticsShader.MODE_CERAMIC_GLAZE
        }
    }

    val sharedModifier = if (record != null && sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(
                    key = SharedElementTransitionContract.frameSharedKey(record.id),
                ),
                animatedVisibilityScope = animatedVisibilityScope,
            )
        }
    } else {
        Modifier
    }

    val dissolveShader = remember(isDeveloping) {
        if (isDeveloping) PhotoDissolveRebuildShader.createRuntimeShaderOrNull() else null
    }

    val morphT = morphToAlbumTileProgress.coerceIn(0f, 1f)

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .then(sharedModifier)
            .aspectRatio(ArtworkFrameProportions.CARRIER_ASPECT_RATIO),
    ) {
        val cardW = maxWidth
        val cardH = maxHeight
        val bodyRect = PbrAssetLayoutSpec.CARRIER_CARD_BODY
        val bodyLeft = cardW * bodyRect.left
        val bodyTop = cardH * bodyRect.top
        val bodyW = cardW * bodyRect.widthFraction
        val bodyH = cardH * bodyRect.heightFraction
        val baseBodyCornerDp = when (resolvedTheme) {
            ExhibitMatTheme.CREAM_OAK -> cardW * (26f / 900f)
            ExhibitMatTheme.PURE_MINIMAL -> cardW * (34f / 900f)
            ExhibitMatTheme.MINT_SALT -> cardW * (42f / 900f)
        }
        val bodyCornerDp = baseBodyCornerDp + (12.dp - baseBodyCornerDp) * morphT
        val bodyCornerPx = with(density) { bodyCornerDp.toPx() }
        // Hero Morph 飞行中同步插值相片内窗比例、白边厚度与圆角，平滑过渡至 4×4 极细 1.5dp 手工白边
        val targetWellLeft = bodyRect.left + 0.022f
        val targetWellTop = bodyRect.top + 0.022f
        val targetWellRight = bodyRect.right - 0.022f
        val targetWellBottom = bodyRect.bottom - 0.022f
        val effWellLeftFrac = wellRect.left + (targetWellLeft - wellRect.left) * morphT
        val effWellTopFrac = wellRect.top + (targetWellTop - wellRect.top) * morphT
        val effWellRightFrac = wellRect.right + (targetWellRight - wellRect.right) * morphT
        val effWellBottomFrac = wellRect.bottom + (targetWellBottom - wellRect.bottom) * morphT
        val wellLeft = cardW * effWellLeftFrac
        val wellTop = cardH * effWellTopFrac
        val wellW = cardW * (effWellRightFrac - effWellLeftFrac)
        val wellH = cardH * (effWellBottomFrac - effWellTopFrac)
        val baseWellCorner = when (resolvedTheme) {
            ExhibitMatTheme.CREAM_OAK -> 2.dp
            ExhibitMatTheme.PURE_MINIMAL -> 8.dp
            ExhibitMatTheme.MINT_SALT -> 9.dp
        }
        val wellCorner = baseWellCorner + (6.dp - baseWellCorner) * morphT

        // 第 1 层：离线 3D PBR 烘焙底板与双层日光软影
        Image(
            painter = painterResource(id = baseRes),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = (1f - morphT * 0.55f).coerceIn(0f, 1f) },
        )

        // Hero Morph 飞行后段同步呈现洁净手工相纸白底，无缝衔接 4×4 槽位 1.5dp 极细白边
        if (morphT > 0.05f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = bodyLeft, y = bodyTop)
                    .size(width = bodyW, height = bodyH)
                    .clip(RoundedCornerShape(bodyCornerDp))
                    .background(Color(0xFFFFFEFB).copy(alpha = morphT)),
            )
        }

        // 第 2 层：UV 精准对齐的真实照片 + 像素针显影 + 坏图档案风降级占位 + 手账只读层
        var isImageLoadError by remember(record?.photoPath) {
            mutableStateOf(record == null || record.photoPath.isBlank())
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = wellLeft, y = wellTop)
                .size(width = wellW, height = wellH)
                .clip(RoundedCornerShape(wellCorner))
                .clipToBounds()
                .background(Color(0xFFEDE7DD)),
        ) {
            if (record != null && record.photoPath.isNotBlank()) {
                val decodePx = LifeCameraApplication.activeCacheBudget.maxDisplayDecodePx
                val request = remember(record.photoPath, decodePx) {
                    ImageRequest.Builder(context)
                        .data(File(record.photoPath))
                        .size(decodePx)
                        .precision(Precision.INEXACT)
                        .crossfade(false)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onSuccess = { isImageLoadError = false },
                    onError = { isImageLoadError = true },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (isDeveloping && dissolveShader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                val progress = developProgressProvider().coerceIn(0f, 1f)
                                renderEffect = PhotoDissolveRebuildShader
                                    .createRenderEffectOrNull(
                                        shader = dissolveShader,
                                        width = size.width,
                                        height = size.height,
                                        timeSeconds = timeSecondsProvider(),
                                        progress = progress,
                                    )
                                    ?.asComposeRenderEffect()
                            } else {
                                renderEffect = null
                            }
                        },
                )
            }

            if (isImageLoadError) {
                MuseumArtworkBrokenPhotoPlaceholder(
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (journalDocument != null && journalDocument.hasJournalContent) {
                PaperJournalReadOnlyOverlay(
                    document = journalDocument,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // 第 3 层：离线 3D PBR 烘焙前景光学覆层（压槽内影 / 12mm 亚克力玻璃与 4 颗钕磁铁 / 釉面反光）
        Image(
            painter = painterResource(id = overlayRes),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = (1f - morphT * 1.15f).coerceIn(0f, 1f) },
        )

        // 第 4 层：60fps 实时 AGSL 陀螺仪动态光学流光（严格裁切于实体相卡本体轮廓内，绝不溢出至透明投影外缘形成 90° 硬直角矩形边）
        if (renderTier != CraftRenderTier.THERMAL_GUARD && morphT < 0.85f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = bodyLeft, y = bodyTop)
                    .size(width = bodyW, height = bodyH)
                    .clip(RoundedCornerShape(bodyCornerDp))
                    .graphicsLayer { alpha = (1f - morphT * 1.2f).coerceIn(0f, 1f) }
                    .pbrGyroOpticsOverlay(
                        mode = gyroMode,
                        tiltX = tiltXProvider(),
                        tiltY = tiltYProvider(),
                        cornerRadiusPx = bodyCornerPx,
                    ),
            )
        }
    }
}

/**
 * 3D 实体相卡画框坏图 / 空图温和纸品店档案风降级占位（零绘制画布、正常有图态不参与组合）：
 * 暖棉纸柔光底色 + 0.65.dp 内框细线 + 圆形档案印章微框 + 「底片暂未归档 / 原图文件缺失或已损坏 / ARCHIVE」。
 */
@Composable
private fun MuseumArtworkBrokenPhotoPlaceholder(
    modifier: Modifier = Modifier,
) {
    val innerBorderShape = RoundedCornerShape(4.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFF4EDE1),
                        Color(0xFFE9DFCE),
                    ),
                ),
            )
            .semantics(mergeDescendants = true) {
                contentDescription = "底片暂未归档，原图文件缺失或已损坏"
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp)
                .border(
                    width = 0.65.dp,
                    color = Color(0xFF9E8D78).copy(alpha = 0.28f),
                    shape = innerBorderShape,
                ),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                modifier = Modifier.padding(horizontal = 16.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFE5DAC8).copy(alpha = 0.68f))
                        .border(
                            width = 0.6.dp,
                            color = Color(0xFF9E8D78).copy(alpha = 0.34f),
                            shape = CircleShape,
                        ),
                ) {
                    Icon(
                        imageVector = MuseumVectorIcons.FrameMaterial,
                        contentDescription = null,
                        tint = Color(0xFF6E5E4C).copy(alpha = 0.84f),
                        modifier = Modifier.size(20.dp),
                    )
                }
                Text(
                    text = "底片暂未归档",
                    color = Color(0xFF5D4F40),
                    fontSize = 13.5.sp,
                    fontFamily = LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.8.sp,
                    maxLines = 1,
                )
                Text(
                    text = "原图文件缺失或已损坏",
                    color = Color(0xFF8A7A67),
                    fontSize = 11.sp,
                    fontFamily = LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = 0.4.sp,
                    maxLines = 1,
                )
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .width(26.dp)
                        .height(0.6.dp)
                        .background(Color(0xFF9E8D78).copy(alpha = 0.36f)),
                )
                Text(
                    text = "ARCHIVE",
                    color = Color(0xFF9A8A76).copy(alpha = 0.82f),
                    fontSize = 8.5.sp,
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = 1.8.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

