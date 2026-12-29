package com.lifecamera.app.ui.museum

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.exifinterface.media.ExifInterface
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lifecamera.app.camera.ViewfinderAspectContract
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PhotoRarity
import com.lifecamera.app.data.PhotoRating
import com.lifecamera.app.shaders.PaperFiberShader
import com.lifecamera.app.shaders.PhotoDissolveRebuildShader
import com.lifecamera.app.ui.theme.LifeFonts
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 3D 实体装裱画框紧凑比例契约（大幅收窄卡纸留白，让照片饱满撑满画框内部，同时完整保留 7 层 3D 雕刻框体与低眩玻璃）：
 * - 外框实体雕刻木框/金属框：15.0.dp
 * - 香槟金属极细内衬线：1.4.dp
 * - 极窄精致斜切卡纸边：左右/上 5.0.dp，下 6.0.dp（严格收窄于 4.dp–7.dp 紧凑区间）
 * - 45° 斜切卡纸内窗倒角：2.0.dp
 */
object ArtworkFrameProportions {
    const val OUTER_FRAME_DP: Float = 15.0f
    const val BRASS_FILLET_DP: Float = 1.4f
    const val MAT_SIDE_DP: Float = 5.0f
    const val MAT_TOP_DP: Float = 5.0f
    const val MAT_BOTTOM_DP: Float = 6.0f
    const val BEVEL_DP: Float = 2.0f

    /** 计算给定画框尺寸下照片实际可视面积占画框总面积的比例，确保画面饱满具视觉冲击力。 */
    fun computePhotoAreaRatio(frameWidthDp: Float = 320f, frameAspectRatio: Float = 0.79f): Float {
        val frameHeightDp = frameWidthDp / frameAspectRatio
        val insetSide = OUTER_FRAME_DP + BRASS_FILLET_DP + MAT_SIDE_DP + BEVEL_DP
        val insetTop = OUTER_FRAME_DP + BRASS_FILLET_DP + MAT_TOP_DP + BEVEL_DP
        val insetBottom = OUTER_FRAME_DP + BRASS_FILLET_DP + MAT_BOTTOM_DP + BEVEL_DP
        val photoW = (frameWidthDp - insetSide * 2f).coerceAtLeast(0f)
        val photoH = (frameHeightDp - insetTop - insetBottom).coerceAtLeast(0f)
        return (photoW * photoH) / (frameWidthDp * frameHeightDp).coerceAtLeast(1f)
    }
}

/**
 * 轻量读取本地照片真实像素尺寸与 EXIF 方向（仅解码边界 `inJustDecodeBounds = true`，零位图内存分配），
 * 并经 `ViewfinderAspectContract.clampFrameAspectRatio` 映射至安全画框宽高比（`0.72f..1.35f`）。
 */
internal fun resolveArtworkFrameAspectRatio(photoPath: String?): Float {
    if (photoPath.isNullOrBlank()) {
        return ViewfinderAspectContract.DEFAULT_EMPTY_FRAME_ASPECT_RATIO
    }
    return runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(photoPath, opts)
        var w = opts.outWidth
        var h = opts.outHeight
        if (w <= 0 || h <= 0) {
            return ViewfinderAspectContract.DEFAULT_EMPTY_FRAME_ASPECT_RATIO
        }
        val orientation = runCatching {
            ExifInterface(photoPath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val rotated90Or270 = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            orientation == ExifInterface.ORIENTATION_TRANSVERSE
        if (rotated90Or270) {
            val tmp = w
            w = h
            h = tmp
        }
        ViewfinderAspectContract.clampFrameAspectRatio(w, h)
    }.getOrDefault(ViewfinderAspectContract.DEFAULT_EMPTY_FRAME_ASPECT_RATIO)
}

/**
 * 画框外围柔和环境投射阴影的多段平滑高斯/二次衰减参数：
 * 在触达绘制边界（1.0f）之前的 0.94f 处即完全衰减为纯透明 0f，
 * 配合椭圆比例变换彻底杜绝展墙上的任何生硬轮廓线。
 */
object ArtworkFrameShadowSpec {
    val ambientAlphaStops: List<Pair<Float, Float>> = listOf(
        0.00f to 0.34f,
        0.35f to 0.21f,
        0.62f to 0.085f,
        0.82f to 0.018f,
        0.94f to 0.0f,
        1.00f to 0.0f,
    )

    val ambientShadowBaseColor: Color = Color(0xFF020204)

    fun buildAmbientColorStops(): Array<Pair<Float, Color>> =
        ambientAlphaStops.map { (pos, alpha) ->
            pos to if (alpha <= 0f) Color.Transparent else ambientShadowBaseColor.copy(alpha = alpha)
        }.toTypedArray()
}

/**
 * 博物馆级实体画框材质变体（胡桃实木 / 哑光黑曜乌木 / 拉丝古铜香槟）。
 */
enum class MuseumFrameStyle(
    val litFace: Color,
    val midFace: Color,
    val shadeFace: Color,
    val sideWallColor: Color,
    val grainTint: Color,
    val miterSeam: Color,
    val ridgeHighlight: Color,
) {
    WALNUT(
        litFace = Color(0xFF966B4B),
        midFace = Color(0xFF6B4930),
        shadeFace = Color(0xFF3E2819),
        sideWallColor = Color(0xFF26170E),
        grainTint = Color(0xFF2A190E),
        miterSeam = Color(0xFF1F1209),
        ridgeHighlight = Color(0xFFD6B28D),
    ),
    MATTE_EBONY(
        litFace = Color(0xFF3B3C42),
        midFace = Color(0xFF232429),
        shadeFace = Color(0xFF121317),
        sideWallColor = Color(0xFF090A0D),
        grainTint = Color(0xFF0C0D11),
        miterSeam = Color(0xFF060709),
        ridgeHighlight = Color(0xFF8C8E98),
    ),
    BRUSHED_BRONZE(
        litFace = Color(0xFFBAA68A),
        midFace = Color(0xFF8C7A62),
        shadeFace = Color(0xFF594C3C),
        sideWallColor = Color(0xFF352D23),
        grainTint = Color(0xFF3B3126),
        miterSeam = Color(0xFF29221A),
        ridgeHighlight = Color(0xFFEADBC4),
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
    tiltX: Float,
    tiltY: Float,
    onEmptyFrameClick: () -> Unit,
    modifier: Modifier = Modifier,
    widthFraction: Float = 0.84f,
    matTintColor: Color? = null,
    matWarmth: Float = 0.06f,
    developProgress: Float = 1f,
    developTimeSeconds: Float = 0f,
    onArtworkClick: ((MemoryRecord) -> Unit)? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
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

    // 单一外层画框容器共享元素物理弹簧修饰符（消除嵌套双 sharedElement 抖动，画廊 ↔ 展品详情页无缝飞跃）
    val frameSharedModifier = if (record != null && sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedElement(
                state = rememberSharedContentState(key = "exhibit-frame-${record.id}"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = { _, _ -> spring(dampingRatio = 0.84f, stiffness = 320f) },
            )
        }
    } else {
        Modifier
    }

    // 轻量 AGSL 无酸棉纸纤维着色器 + 两幕式消融再重建着色器
    val matPaperShader = remember { PaperFiberShader.createRuntimeShader() }
    val matPaperBrush = remember(matPaperShader) { ShaderBrush(matPaperShader) }
    val dissolveRebuildShader = remember { PhotoDissolveRebuildShader.createRuntimeShader() }
    val dissolveRebuildBrush = remember(dissolveRebuildShader) { ShaderBrush(dissolveRebuildShader) }
    val clampedDevelop = PhotoDissolveRebuildShader.clampProgress(developProgress)
    val isDevelopActive = !PhotoDissolveRebuildShader.isCompleteAndZeroed(clampedDevelop)
    val developHaloStrength = PhotoDissolveRebuildShader.computeOuterAuraHaloIntensity(clampedDevelop)
    val singularityCoreStrength = PhotoDissolveRebuildShader.computeEnergyCoreIntensity(clampedDevelop)
    val rebuildSheenStrength = PhotoDissolveRebuildShader.computeAct2RebuildIntensity(clampedDevelop)
    val developPinchScale = PhotoDissolveRebuildShader.computeFramePinchScale(clampedDevelop)
    val developWashReveal = PhotoDissolveRebuildShader.computeDevelopWashReveal(clampedDevelop)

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

    val frameAspectRatio = remember(record?.photoPath) {
        resolveArtworkFrameAspectRatio(record?.photoPath)
    }

    Box(
        modifier = modifier
            .then(frameSharedModifier)
            .fillMaxWidth(widthFraction)
            .aspectRatio(frameAspectRatio)
            // 层 1 & 层 2A：置于外层无裁切画布的暗墙定向投射软影 + 实体 3D 外框厚度立面
            .drawBehind {
                val w = size.width
                val h = size.height
                val shadowShiftX = (2.5f - tiltX * 9.0f).dp.toPx()
                val shadowShiftY = (16f + tiltY * 5.0f).dp.toPx()

                // 1A. 暗墙底部与侧向大范围椭圆径向高斯羽化环境软影（0.94f 处完全归零透明）
                val ambientCx = w * 0.5f + shadowShiftX * 0.72f
                val ambientCy = h * 0.57f + shadowShiftY * 0.86f
                val ambientRx = (w * 0.70f).coerceAtLeast(1f)
                val ambientRy = (h * 0.68f).coerceAtLeast(1f)
                val ambientStops = ArtworkFrameShadowSpec.buildAmbientColorStops()
                withTransform({
                    translate(left = ambientCx, top = ambientCy)
                    scale(scaleX = 1f, scaleY = ambientRy / ambientRx, pivot = Offset.Zero)
                }) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colorStops = ambientStops,
                            center = Offset.Zero,
                            radius = ambientRx,
                        ),
                        radius = ambientRx,
                        center = Offset.Zero,
                    )
                }

                // 1B. 多层次二次平滑衰减的定向漫反射墙面投影（营造实体画框离墙悬浮厚度感）
                val softLayers = 7
                for (layer in softLayers downTo 1) {
                    val t = layer / softLayers.toFloat()
                    val spreadX = t * 20.dp.toPx()
                    val spreadY = t * 24.dp.toPx()
                    val falloff = (1f - t) * (1f - t)
                    val alpha = (0.015f + falloff * 0.11f).coerceIn(0f, 0.135f)
                    val corner = (4f + t * 16f).dp.toPx()
                    drawRoundRect(
                        color = Color(0xFF010103).copy(alpha = alpha),
                        topLeft = Offset(
                            x = shadowShiftX * t - spreadX * 0.40f,
                            y = shadowShiftY * t - spreadY * 0.14f,
                        ),
                        size = Size(w + spreadX * 0.82f, h + spreadY * 0.62f),
                        cornerRadius = CornerRadius(corner, corner),
                    )
                }

                // 1C. 紧贴画框四周背缘的纯黑环境光遮蔽接触影（AO）
                drawRoundRect(
                    color = Color(0xFF000000).copy(alpha = 0.78f),
                    topLeft = Offset(-1.5.dp.toPx(), 4.5.dp.toPx()),
                    size = Size(w + 5.5.dp.toPx(), h + 6.5.dp.toPx()),
                    cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
                )

                // 2A. 实体 3D 外框厚度立面（右侧与底侧物理厚边挤压，随陀螺仪微调透视露边）
                val extrudeRight = (3.6f - tiltX * 1.1f).coerceIn(2.0f, 5.2f).dp.toPx()
                val extrudeBottom = (4.4f + tiltY * 1.0f).coerceIn(2.8f, 6.0f).dp.toPx()
                val rightThicknessFace = Path().apply {
                    moveTo(w, 0f)
                    lineTo(w + extrudeRight, extrudeBottom * 0.72f)
                    lineTo(w + extrudeRight, h + extrudeBottom)
                    lineTo(w, h)
                    close()
                }
                drawPath(
                    path = rightThicknessFace,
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
                val bottomThicknessFace = Path().apply {
                    moveTo(0f, h)
                    lineTo(w, h)
                    lineTo(w + extrudeRight, h + extrudeBottom)
                    lineTo(extrudeRight * 0.72f, h + extrudeBottom)
                    close()
                }
                drawPath(
                    path = bottomThicknessFace,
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
                    color = Color.Black.copy(alpha = 0.62f),
                    start = Offset(w, h),
                    end = Offset(w + extrudeRight, h + extrudeBottom),
                    strokeWidth = 0.9.dp.toPx(),
                )

                // 7 级稀有度画框背后极弱环境漫反射（神器 <= 0.12 / 史诗 <= 0.15 / 传说与神话 <= 0.17，零喧宾夺主）
                if (animatedRarityGlowAlpha > 0.005f) {
                    val rarityGlowPad = 24.dp.toPx()
                    val cycleSec = resolvedRarity?.sweepCycleSeconds ?: 0f
                    val breath = if (cycleSec > 0f) {
                        0.84f + 0.16f * sin((developTimeSeconds / cycleSec) * (2.0 * PI)).toFloat()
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
                        topLeft = Offset(-rarityGlowPad, -rarityGlowPad),
                        size = Size(w + rarityGlowPad * 2f, h + rarityGlowPad * 2f),
                        cornerRadius = CornerRadius(24.dp.toPx(), 24.dp.toPx()),
                    )
                }

                // 两幕式「RGB 像素针奇点 → 35mm 琥珀胶片显影」画框外缘暖金能量柔光呼应（p = 0.44 奇点峰值外溢，p >= 0.999 严格归零）
                if (developHaloStrength > 0.01f) {
                    val glowPad = (16f + singularityCoreStrength * 8f).dp.toPx()
                    drawRoundRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFFFE4B0).copy(alpha = (0.28f + 0.14f * singularityCoreStrength) * developHaloStrength),
                                Color(0xFFF79B34).copy(alpha = (0.14f + 0.12f * rebuildSheenStrength) * developHaloStrength),
                                Color.Transparent,
                            ),
                            center = Offset(w * 0.5f, h * (0.58f + 0.18f * singularityCoreStrength)),
                            radius = maxOf(w, h) * (0.72f + 0.08f * singularityCoreStrength),
                        ),
                        topLeft = Offset(-glowPad, -glowPad),
                        size = Size(w + glowPad * 2f, h + glowPad * 2f),
                        cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx()),
                    )
                }
            }
            .graphicsLayer {
                // 克制的陀螺仪 3D 微倾 + 第一幕引力漏斗微弱 3D 捏缩呼吸，与墙面投影和玻璃斜光形成物理闭环
                clip = false
                cameraDistance = 16f * density
                scaleX = developPinchScale
                scaleY = developPinchScale
                val pinchBreathTilt = (1f - developPinchScale) * 90f
                rotationX = (-tiltY * 1.8f + pinchBreathTilt).coerceIn(-3.5f, 3.5f)
                rotationY = (tiltX * 2.2f).coerceIn(-3.0f, 3.0f)
            }
            .then(frameClickModifier),
    ) {
        // 层 2B–5：多阶梯 45° 斜接外框 + 香槟内衬线 + 无酸棉纸卡纸 + 深陷内槽 AO + 45° 斜切内窗倒角
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val framePx = outerFrameDp.toPx()
            val filletPx = brassFilletDp.toPx()
            val matLeftPx = matSideDp.toPx()
            val matTopPx = matTopDp.toPx()
            val matBottomPx = matBottomDp.toPx()
            val bevelPx = bevelDp.toPx()

            // === 层 2B：多阶梯 45° 斜接实木/金属外框（受光面、冠面、内折阶梯坡面） ===
            val outerLipPx = framePx * 0.22f
            val innerSlopeStart = framePx * 0.76f

            val topMiter = Path().apply {
                moveTo(0f, 0f)
                lineTo(w, 0f)
                lineTo(w - framePx, framePx)
                lineTo(framePx, framePx)
                close()
            }
            val bottomMiter = Path().apply {
                moveTo(0f, h)
                lineTo(framePx, h - framePx)
                lineTo(w - framePx, h - framePx)
                lineTo(w, h)
                close()
            }
            val leftMiter = Path().apply {
                moveTo(0f, 0f)
                lineTo(framePx, framePx)
                lineTo(framePx, h - framePx)
                lineTo(0f, h)
                close()
            }
            val rightMiter = Path().apply {
                moveTo(w, 0f)
                lineTo(w, h)
                lineTo(w - framePx, h - framePx)
                lineTo(w - framePx, framePx)
                close()
            }

            // 顶边受顶置射灯直射最亮：外唇高光 -> 饱满冠面 -> 内折坡面自然压暗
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
            // 底边背光最深，但内折朝上坡面承接顶灯微弱反光（真实立体阶梯槽明暗反转）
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
            // 左边侧受光：外唇微亮 -> 冠面温润过渡 -> 内折坡面深陷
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
            // 右边背光：内折坡面略受反光，外侧渐深至厚边暗面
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

            // 细腻实木/拉丝条纹肌理（沿框条方向分布，低频克制不抢照片）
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

            // 阶梯成型框脊线（外唇折线 + 内折坡口微棱）
            drawRect(
                color = Color.White.copy(alpha = 0.14f),
                topLeft = Offset(outerLipPx, outerLipPx),
                size = Size(w - outerLipPx * 2f, h - outerLipPx * 2f),
                style = Stroke(width = 0.75.dp.toPx()),
            )
            drawRect(
                color = Color.Black.copy(alpha = 0.34f),
                topLeft = Offset(innerSlopeStart, innerSlopeStart),
                size = Size(w - innerSlopeStart * 2f, h - innerSlopeStart * 2f),
                style = Stroke(width = 0.9.dp.toPx()),
            )

            // 外框顶部与左侧射灯切线高光脊（营造真实硬朗倒角边缘）
            val ridgeShift = (tiltX * 0.18f).coerceIn(-0.18f, 0.18f)
            drawLine(
                brush = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.00f to animatedRidgeHighlight.copy(alpha = 0.22f),
                        (0.50f + ridgeShift).coerceIn(0.15f, 0.85f) to Color.White.copy(alpha = 0.36f),
                        1.00f to animatedRidgeHighlight.copy(alpha = 0.16f),
                    ),
                ),
                start = Offset(0.5.dp.toPx(), 0.7.dp.toPx()),
                end = Offset(w - 0.5.dp.toPx(), 0.7.dp.toPx()),
                strokeWidth = 1.15.dp.toPx(),
            )
            drawLine(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.26f),
                        animatedRidgeHighlight.copy(alpha = 0.12f),
                        Color.Transparent,
                    ),
                ),
                start = Offset(0.7.dp.toPx(), 0.5.dp.toPx()),
                end = Offset(0.7.dp.toPx(), h - 0.5.dp.toPx()),
                strokeWidth = 0.95.dp.toPx(),
            )

            // 四角 45° 斜接拼角微细接缝线（暗缝 + 相邻微亮边，强化工艺拼角真实感）
            val seamStroke = 0.95.dp.toPx()
            val seamHl = Color.White.copy(alpha = 0.10f)
            val seamDark = animatedMiterSeam.copy(alpha = 0.82f)
            drawLine(seamDark, Offset(0f, 0f), Offset(framePx, framePx), seamStroke)
            drawLine(seamHl, Offset(1.dp.toPx(), 0f), Offset(framePx + 1.dp.toPx(), framePx), 0.6.dp.toPx())
            drawLine(seamDark, Offset(w, 0f), Offset(w - framePx, framePx), seamStroke)
            drawLine(seamHl, Offset(w - 1.dp.toPx(), 0f), Offset(w - framePx - 1.dp.toPx(), framePx), 0.6.dp.toPx())
            drawLine(seamDark, Offset(0f, h), Offset(framePx, h - framePx), seamStroke)
            drawLine(seamDark, Offset(w, h), Offset(w - framePx, h - framePx), seamStroke)

            // === 层 3：极细香槟金属内衬线（Gallery Inner Fillet）与外框交界微槽 ===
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
            // 外框内沿压在内衬线上的极细深影缝
            drawRect(
                color = Color.Black.copy(alpha = 0.42f),
                topLeft = Offset(filletLeft, filletTop),
                size = Size(filletW, filletH),
                style = Stroke(width = 0.8.dp.toPx()),
            )
            // 7 级稀有度克制内衬微光细边（仅高级..神话生效，绝不遮挡照片画面）
            val linerWidthDp = resolvedRarity?.innerLinerWidthDp ?: 0f
            if (linerWidthDp > 0.05f && animatedRarityLinerAlpha > 0.01f) {
                val strokePx = linerWidthDp.dp.toPx()
                val cycleSec = resolvedRarity?.sweepCycleSeconds ?: 0f
                val linerBrush = if (cycleSec > 0f && resolvedRarity != null) {
                    // 传说（6s/周绯红漆金）与神话（8s/周淡虹彩珍珠母贝）极慢速流光扫边
                    val angle = ((developTimeSeconds % cycleSec) / cycleSec) * (2.0 * PI)
                    val cx = filletLeft + filletW * 0.5f
                    val cy = filletTop + filletH * 0.5f
                    val r = maxOf(filletW, filletH) * 0.65f
                    val dx = (cos(angle) * r).toFloat()
                    val dy = (sin(angle) * r).toFloat()
                    val shimmerColors = if (resolvedRarity == PhotoRarity.MYTHIC) {
                        // 380nm–520nm 薄膜干涉珍珠母贝虹彩：结合时间相位与陀螺仪倾角微移
                        val basePhase = ((developTimeSeconds % cycleSec) / cycleSec) + tiltX * 0.14f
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

            // === 层 4：博物馆无酸棉纸卡纸（AGSL PaperFiberShader 现代棉纸肌理） ===
            val matLeft = filletLeft + filletPx
            val matTop = filletTop + filletPx
            val matW = (filletW - filletPx * 2f).coerceAtLeast(1f)
            val matH = (filletH - filletPx * 2f).coerceAtLeast(1f)
            matPaperShader.setFloatUniform("uResolution", matW, matH)
            matPaperShader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
            matPaperShader.setFloatUniform("uWarmth", matWarmth)
            matPaperShader.setFloatUniform("uDeboss", 0.0f)
            translate(left = matLeft, top = matTop) {
                drawRect(
                    brush = matPaperBrush,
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
            // 深陷卡槽投射至紧凑窄卡纸四周的内凹立体阴影（随 5dp 窄卡纸等比微调，清晰锐利且不发脏）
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
            val rightRabbetShadowPx = 2.0.dp.toPx()
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, Color(0xFF0A0A0D).copy(alpha = 0.07f)),
                    startX = matLeft + matW - rightRabbetShadowPx,
                    endX = matLeft + matW,
                ),
                topLeft = Offset(matLeft + matW - rightRabbetShadowPx, matTop),
                size = Size(rightRabbetShadowPx, matH),
            )
            val bottomRabbetShadowPx = 2.0.dp.toPx()
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color(0xFF0A0A0D).copy(alpha = 0.06f)),
                    startY = matTop + matH - bottomRabbetShadowPx,
                    endY = matTop + matH,
                ),
                topLeft = Offset(matLeft, matTop + matH - bottomRabbetShadowPx),
                size = Size(matW, bottomRabbetShadowPx),
            )

            // === 层 5：45° 斜切卡纸内窗倒角（真实卡纸厚度切面与锐利折角光影） ===
            val winOutL = matLeft + matLeftPx
            val winOutT = matTop + matTopPx
            val winOutR = matLeft + matW - matLeftPx
            val winOutB = matTop + matH - matBottomPx

            val winInL = winOutL + bevelPx
            val winInT = winOutT + bevelPx
            val winInR = winOutR - bevelPx
            val winInB = winOutB - bevelPx

            // 上斜切面（背顶光，较深棉纸截面）
            drawPath(
                path = Path().apply {
                    moveTo(winOutL, winOutT)
                    lineTo(winOutR, winOutT)
                    lineTo(winInR, winInT)
                    lineTo(winInL, winInT)
                    close()
                },
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFD5D0C6), Color(0xFFC7C1B6)),
                    startY = winOutT,
                    endY = winInT,
                ),
            )
            // 左斜切面（侧背光，柔和中灰棉纸截面）
            drawPath(
                path = Path().apply {
                    moveTo(winOutL, winOutT)
                    lineTo(winInL, winInT)
                    lineTo(winInL, winInB)
                    lineTo(winOutL, winOutB)
                    close()
                },
                color = Color(0xFFDFDBD2),
            )
            // 下斜切面（朝上承接顶灯直射，纯净高亮白边）
            drawPath(
                path = Path().apply {
                    moveTo(winOutL, winOutB)
                    lineTo(winInL, winInB)
                    lineTo(winInR, winInB)
                    lineTo(winOutR, winOutB)
                    close()
                },
                color = Color(0xFFFFFFFF),
            )
            // 右斜切面（次亮暖白截面）
            drawPath(
                path = Path().apply {
                    moveTo(winOutR, winOutT)
                    lineTo(winOutR, winOutB)
                    lineTo(winInR, winInB)
                    lineTo(winInR, winInT)
                    close()
                },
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

        // === 层 6：内窗实拍照片 / 亚麻空画布 + 真实卡纸内窗投射影 + 防眩光博物馆光学玻璃覆膜 ===
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = innerInsetSide,
                    end = innerInsetSide,
                    top = innerInsetTop,
                    bottom = innerInsetBottom,
                )
                .background(Color(0xFF121110)),
        ) {
            if (record != null) {
                // 第二幕 35mm 琥珀胶片显影期间：照片由暗琥珀暗房负片态随显影光波平滑浮现为全彩高清正片，完成后零滤镜开销
                val developColorFilter = if (isDevelopActive && developWashReveal < 0.995f) {
                    val rGain = 0.74f + 0.26f * developWashReveal
                    val gGain = 0.44f + 0.56f * developWashReveal
                    val bGain = 0.22f + 0.78f * developWashReveal
                    val warmLift = (1f - developWashReveal) * 14f
                    ColorFilter.colorMatrix(
                        ColorMatrix(
                            floatArrayOf(
                                rGain, 0f, 0f, 0f, warmLift,
                                0f, gGain, 0f, 0f, warmLift * 0.45f,
                                0f, 0f, bGain, 0f, 0f,
                                0f, 0f, 0f, 1f, 0f,
                            ),
                        ),
                    )
                } else {
                    null
                }
                AsyncImage(
                    model = File(record.photoPath),
                    contentDescription = "相框照片",
                    contentScale = ContentScale.Crop,
                    colorFilter = developColorFilter,
                    modifier = Modifier.fillMaxSize(),
                )
                // 首页 3D 画框内直接播放 AGSL 两幕式「RGB 像素针漏斗奇点 → 3D 倾斜 35mm 琥珀胶片齿孔体积光显影」动效（progress >= 0.999 严格归零无残留）
                if (isDevelopActive) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        dissolveRebuildShader.setFloatUniform(
                            "uResolution",
                            size.width.coerceAtLeast(1f),
                            size.height.coerceAtLeast(1f),
                        )
                        dissolveRebuildShader.setFloatUniform("uTime", developTimeSeconds)
                        dissolveRebuildShader.setFloatUniform("uProgress", clampedDevelop)
                        drawRect(brush = dissolveRebuildBrush)
                    }
                }
            } else {
                // 空展厅态（严格零内置样片）：深邃黑曜绒画布肌理与引导
                EmptyLinenCanvas(modifier = Modifier.fillMaxSize())
            }

            // 卡纸投射至照片的内嵌景深微影 + 防眩光博物馆光学玻璃覆膜
            Canvas(modifier = Modifier.fillMaxSize()) {
                // 内窗顶部与左侧深陷投影（卡纸厚度真实压在照片之上）
                val topPhotoShadowPx = 6.0.dp.toPx()
                drawRect(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Black.copy(alpha = 0.32f),
                            0.38f to Color.Black.copy(alpha = 0.12f),
                            1.00f to Color.Transparent,
                        ),
                        startY = 0f,
                        endY = topPhotoShadowPx,
                    ),
                    size = Size(size.width, topPhotoShadowPx),
                )
                val leftPhotoShadowPx = 4.0.dp.toPx()
                drawRect(
                    brush = Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Black.copy(alpha = 0.22f),
                            0.45f to Color.Black.copy(alpha = 0.08f),
                            1.00f to Color.Transparent,
                        ),
                        startX = 0f,
                        endX = leftPhotoShadowPx,
                    ),
                    size = Size(leftPhotoShadowPx, size.height),
                )

                // 低反射防眩光博物馆玻璃：主斜光反光带 + 次细折光带（随陀螺仪轻轻滑动）
                val shift = tiltX * size.width * 0.09f
                val glassGlareMain = Path().apply {
                    moveTo(-size.width * 0.10f + shift, 0f)
                    lineTo(size.width * 0.40f + shift, 0f)
                    lineTo(size.width * 0.05f + shift, size.height * 0.54f)
                    lineTo(-size.width * 0.15f + shift, size.height * 0.34f)
                    close()
                }
                drawPath(
                    path = glassGlareMain,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.085f),
                            Color.White.copy(alpha = 0.025f),
                            Color.Transparent,
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(size.width * 0.36f, size.height * 0.48f),
                    ),
                )
                val glassGlareThin = Path().apply {
                    moveTo(size.width * 0.48f + shift * 1.15f, 0f)
                    lineTo(size.width * 0.56f + shift * 1.15f, 0f)
                    lineTo(size.width * 0.16f + shift * 1.15f, size.height * 0.62f)
                    lineTo(size.width * 0.10f + shift * 1.15f, size.height * 0.56f)
                    close()
                }
                drawPath(
                    path = glassGlareThin,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.045f),
                            Color.Transparent,
                        ),
                        start = Offset(size.width * 0.48f, 0f),
                        end = Offset(size.width * 0.12f, size.height * 0.60f),
                    ),
                )

                // 博物馆低眩光学玻璃 Schlick Fresnel 边缘掠射微反光（F0 = 0.04 光学玻璃，随陀螺仪倾角轻微响应）
                val viewCos = (1.0f - (kotlin.math.abs(tiltX) * 0.32f + kotlin.math.abs(tiltY) * 0.24f))
                    .coerceIn(0.35f, 1.0f)
                val oneMinusCos = 1.0f - viewCos
                val fresnelF0 = 0.04f
                val schlickFresnel = fresnelF0 + (1.0f - fresnelF0) *
                    (oneMinusCos * oneMinusCos * oneMinusCos * oneMinusCos * oneMinusCos)
                val edgeSheenAlpha = (0.042f + schlickFresnel * 0.32f).coerceIn(0.04f, 0.13f)
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFFF2F6FF).copy(alpha = edgeSheenAlpha),
                            Color.Transparent,
                            Color(0xFFE6EEF8).copy(alpha = edgeSheenAlpha * 0.55f),
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height),
                    ),
                    style = Stroke(width = 1.0.dp.toPx()),
                )

                // 第二幕暖金重建期间玻璃微弱琥珀高光呼应，progress >= 0.999 时严格归零
                if (rebuildSheenStrength > 0.005f) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFFFF0D0).copy(alpha = 0.11f * rebuildSheenStrength),
                                Color(0xFFFFB860).copy(alpha = 0.05f * rebuildSheenStrength),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.52f, size.height * 0.42f),
                            radius = maxOf(size.width, size.height) * 0.68f,
                        ),
                    )
                }
            }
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
                color = Color(0xFFF6F7FB),
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                letterSpacing = 0.6.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "下拉屏幕，马上拍一张吧 ✨",
                color = Color(0xFFA0A4B0),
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
    timeSeconds: Float,
    modifier: Modifier = Modifier,
) {
    val rarity = rating?.resolvedRarity()
    val targetColor = rarity?.primaryColor ?: PhotoRarity.PENDING_DOT_COLOR
    val targetAlpha = rarity?.dotAlpha ?: (0.30f + 0.24f * (0.5f + 0.5f * sin(timeSeconds * 2.4f)))
    val dotSizeDp = rarity?.dotDiameterDp ?: 3.0f

    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 620, easing = FastOutSlowInEasing),
        label = "rarity_micro_dot_color",
    )
    val animatedAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "rarity_micro_dot_alpha",
    )

    val hasSoftHalo = rarity != null && rarity.tierIndex >= PhotoRarity.RARE.tierIndex
    val isDiamond = rarity?.isDiamondDot == true

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(12.dp),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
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
                val diamond = Path().apply {
                    moveTo(c.x, c.y - radius * 1.15f)
                    lineTo(c.x + radius * 1.15f, c.y)
                    lineTo(c.x, c.y + radius * 1.15f)
                    lineTo(c.x - radius * 1.15f, c.y)
                    close()
                }
                drawPath(
                    path = diamond,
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
 * 暗色黑曜通透玻璃照片铭牌（MuseumBrassPlaque）：
 * - 位于画框正下方居中，黑曜石通透玻璃质感 + 星银细边 + 稀有度微色点 + 等宽胶片信息。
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

    val rarityColor by animateColorAsState(
        targetValue = record?.rating?.resolvedRarity()?.primaryColor ?: PhotoRarity.PENDING_DOT_COLOR,
        animationSpec = tween(durationMillis = 560, easing = FastOutSlowInEasing),
        label = "plaque_rarity_dot",
    )

    val plaqueShape = RoundedCornerShape(12.dp)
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
                drawRoundRect(
                    color = Color(0xFF000000).copy(alpha = 0.56f),
                    topLeft = Offset(0f, 2.dp.toPx()),
                    size = size,
                    cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                )
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF16171C).copy(alpha = 0.90f),
                            Color(0xFF0B0C10).copy(alpha = 0.94f),
                        ),
                        startY = 0f,
                        endY = size.height,
                    ),
                    cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                )
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFF2ECE2).copy(alpha = 0.24f),
                            Color(0xFF282A32).copy(alpha = 0.78f),
                        ),
                    ),
                    cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            .padding(
                horizontal = 14.dp,
                vertical = 8.dp,
            ),
    ) {
        Canvas(modifier = Modifier.size(5.dp)) {
            drawCircle(
                color = rarityColor.copy(alpha = 0.85f),
                radius = size.minDimension * 0.5f,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))

        Column(
            horizontalAlignment = Alignment.Start,
        ) {
            Text(
                text = plaqueText,
                color = Color(0xFFF6F7FB),
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 0.7.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val customTitle = record?.title?.trim().orEmpty()
            if (customTitle.isNotEmpty()) {
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = customTitle,
                    color = Color(0xFFA5AEBE),
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    letterSpacing = 0.3.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
