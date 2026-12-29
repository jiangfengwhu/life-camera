package com.lifecamera.app.ui.museum

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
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
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.shaders.DarkroomDevelopShader
import com.lifecamera.app.shaders.PaperFiberShader
import com.lifecamera.app.ui.components.MedallionCoin
import com.lifecamera.app.ui.theme.LifeFonts
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/**
 * 画框外围柔和环境投射阴影的多段平滑高斯/二次衰减参数：
 * 在触达绘制边界（1.0f）之前的 0.94f 处即完全衰减为纯透明 0f，
 * 配合椭圆比例变换彻底杜绝明亮奶油白展墙上的任何淡灰椭圆轮廓线。
 */
object ArtworkFrameShadowSpec {
    val ambientAlphaStops: List<Pair<Float, Float>> = listOf(
        0.00f to 0.14f,
        0.35f to 0.085f,
        0.62f to 0.032f,
        0.82f to 0.006f,
        0.94f to 0.0f,
        1.00f to 0.0f,
    )

    val ambientShadowBaseColor: Color = Color(0xFF222428)

    fun buildAmbientColorStops(): Array<Pair<Float, Color>> =
        ambientAlphaStops.map { (pos, alpha) ->
            pos to if (alpha <= 0f) Color.Transparent else ambientShadowBaseColor.copy(alpha = alpha)
        }.toTypedArray()
}

/**
 * 现代画廊画框材质变体（原木浅橡木 / 哑光炭黑 / 浅香槟雾银）。
 */
enum class MuseumFrameStyle(
    val litFace: Color,
    val midFace: Color,
    val shadeFace: Color,
    val grainTint: Color,
    val miterSeam: Color,
) {
    WALNUT(
        litFace = Color(0xFF8C6446),
        midFace = Color(0xFF63442E),
        shadeFace = Color(0xFF3E291B),
        grainTint = Color(0xFF2B1B11),
        miterSeam = Color(0xFF28180E),
    ),
    MATTE_EBONY(
        litFace = Color(0xFF3C4354),
        midFace = Color(0xFF252A36),
        shadeFace = Color(0xFF151822),
        grainTint = Color(0xFF0E1018),
        miterSeam = Color(0xFF0A0C12),
    ),
    BRUSHED_BRONZE(
        litFace = Color(0xFFA7B8C4),
        midFace = Color(0xFF7D90A0),
        shadeFace = Color(0xFF566775),
        grainTint = Color(0xFF3A4754),
        miterSeam = Color(0xFF384552),
    ),
}

/**
 * 6 层 3D 实体装裱画框（悬挂于博物馆石灰泥展墙）：
 * 1. 随顶置射灯角度与陀螺仪联动的真实墙面定向投影（Cast Shadow）
 * 2. 45° 斜接实木/拉丝黄铜外框线（胡桃木 / 哑光黑胡桃 / 拉丝古铜，带受光面与背光面立体倒角明暗）
 * 3. 极细拉丝黄铜内衬线（Brass Inner Fillet）
 * 4. 博物馆级无酸棉纸卡纸（Passe-Partout Mat Board，宽白边带纸纤维质感）
 * 5. 45° 斜切卡纸内窗倒角（下/右微亮、上/左微暗，营造深陷景深）
 * 6. 防眩光博物馆光学玻璃覆膜（左上角微弱斜光反光）+ 内部展示用户实拍照片
 *
 * 空展厅态严格零内置样片：内窗呈现精致亚麻画布肌理与策展引导，点击画框可唤起半屏 Pico Cam。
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
    val outerFrameDp = 15.dp
    val brassFilletDp = 2.dp
    val matSideDp = 22.dp
    val matTopDp = 22.dp
    val matBottomDp = 26.dp
    val bevelDp = 2.8.dp

    val innerInsetSide = outerFrameDp + brassFilletDp + matSideDp + bevelDp
    val innerInsetTop = outerFrameDp + brassFilletDp + matTopDp + bevelDp
    val innerInsetBottom = outerFrameDp + brassFilletDp + matBottomDp + bevelDp

    // 单一外层画框容器共享元素物理弹簧修饰符（消除嵌套双 sharedElement 抖动，展墙 ↔ 展品详情页无缝飞跃）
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

    // 轻量 AGSL 无酸棉纸纤维着色器 + 画框内显影波着色器
    val matPaperShader = remember { PaperFiberShader.createRuntimeShader() }
    val matPaperBrush = remember(matPaperShader) { ShaderBrush(matPaperShader) }
    val developShader = remember { DarkroomDevelopShader.createRuntimeShader() }
    val developBrush = remember(developShader) { ShaderBrush(developShader) }
    val clampedDevelop = developProgress.coerceIn(0f, 1f)
    val developHaloStrength = if (clampedDevelop < 0.999f) {
        sin(clampedDevelop * PI).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val fixationSheenStrength = DarkroomDevelopShader.computeFixationSheenIntensity(clampedDevelop)

    // 柔和日光色值插值：切换相框材质/氛围色时 3D 框线五色面温润过渡，绝不生硬跳变
    val frameColorSpec = remember { tween<Color>(durationMillis = 420, easing = FastOutSlowInEasing) }
    val animatedLitFace by animateColorAsState(frameStyle.litFace, frameColorSpec, label = "frame_lit_face")
    val animatedMidFace by animateColorAsState(frameStyle.midFace, frameColorSpec, label = "frame_mid_face")
    val animatedShadeFace by animateColorAsState(frameStyle.shadeFace, frameColorSpec, label = "frame_shade_face")
    val animatedGrainTint by animateColorAsState(frameStyle.grainTint, frameColorSpec, label = "frame_grain_tint")
    val animatedMiterSeam by animateColorAsState(frameStyle.miterSeam, frameColorSpec, label = "frame_miter_seam")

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

    Box(
        modifier = modifier
            .then(frameSharedModifier)
            .fillMaxWidth(widthFraction)
            .aspectRatio(0.79f)
            // 层 1：置于外层无裁切画布的墙面漫反射软阴影，避免 3D graphicsLayer 边界裁切出底部硬边
            .drawBehind {
                val w = size.width
                val h = size.height
                val shadowShiftX = (-tiltX * 8.5f).dp.toPx()
                val shadowShiftY = (14f + tiltY * 4.5f).dp.toPx()

                // 1A. 底部与侧向大范围椭圆径向高斯羽化软影（精确椭圆缩放 + 0.94f 处归零透明，彻底杜绝任何椭圆外缘线）
                val ambientCx = w * 0.5f + shadowShiftX * 0.72f
                val ambientCy = h * 0.56f + shadowShiftY * 0.85f
                val ambientRx = (w * 0.68f).coerceAtLeast(1f)
                val ambientRy = (h * 0.66f).coerceAtLeast(1f)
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

                // 1B. 多层次二次平滑衰减的定向漫反射软投影（从外到内逐层柔和递增，无突兀阶梯边）
                val softLayers = 7
                for (layer in softLayers downTo 1) {
                    val t = layer / softLayers.toFloat()
                    val spreadX = t * 18.dp.toPx()
                    val spreadY = t * 20.dp.toPx()
                    val falloff = (1f - t) * (1f - t)
                    val alpha = (0.006f + falloff * 0.052f).coerceIn(0f, 0.064f)
                    val corner = (6f + t * 16f).dp.toPx()
                    drawRoundRect(
                        color = Color(0xFF222428).copy(alpha = alpha),
                        topLeft = Offset(
                            x = shadowShiftX * t - spreadX * 0.42f,
                            y = shadowShiftY * t - spreadY * 0.18f,
                        ),
                        size = Size(w + spreadX * 0.84f, h + spreadY * 0.56f),
                        cornerRadius = CornerRadius(corner, corner),
                    )
                }

                // 1C. 贴墙近距接触影（AO 紧贴画框四周背缘）+ 显影波星空外缘柔光呼应
                drawRoundRect(
                    color = Color(0xFF02040A).copy(alpha = 0.56f),
                    topLeft = Offset(-1.5.dp.toPx(), 3.dp.toPx()),
                    size = Size(w + 3.dp.toPx(), h + 4.dp.toPx()),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                )
                val combinedHaloStrength = (developHaloStrength + fixationSheenStrength * 0.52f).coerceIn(0f, 1f)
                if (combinedHaloStrength > 0.01f) {
                    val glowPad = 14.dp.toPx()
                    drawRoundRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFCFE4FF).copy(alpha = 0.30f * combinedHaloStrength),
                                Color(0xFFFFE4A8).copy(alpha = (0.14f + 0.12f * fixationSheenStrength) * combinedHaloStrength),
                                Color.Transparent,
                            ),
                            center = Offset(w * 0.5f, h * 0.5f),
                            radius = maxOf(w, h) * 0.72f,
                        ),
                        topLeft = Offset(-glowPad, -glowPad),
                        size = Size(w + glowPad * 2f, h + glowPad * 2f),
                        cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx()),
                    )
                }
            }
            .graphicsLayer {
                // 极克制的陀螺仪 3D 微倾，与墙面定向投影和玻璃斜光反光形成物理闭环
                clip = false
                cameraDistance = 16f * density
                rotationX = (-tiltY * 1.8f).coerceIn(-2.5f, 2.5f)
                rotationY = (tiltX * 2.2f).coerceIn(-3.0f, 3.0f)
            }
            .then(frameClickModifier),
    ) {
        // 层 2–5：45° 斜接外框 + 拉丝黄铜内衬线 + 无酸棉纸卡纸 + 45° 斜切内窗倒角
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val framePx = outerFrameDp.toPx()
            val filletPx = brassFilletDp.toPx()
            val matLeftPx = matSideDp.toPx()
            val matTopPx = matTopDp.toPx()
            val matBottomPx = matBottomDp.toPx()
            val bevelPx = bevelDp.toPx()

            // === 层 2：45° 斜接实木/拉丝黄铜外框线（受光面与背光面立体倒角明暗） ===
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

            // 顶边受顶置锥形射灯直射最亮
            drawPath(
                path = topMiter,
                brush = Brush.verticalGradient(
                    colors = listOf(animatedLitFace, animatedMidFace),
                    startY = 0f,
                    endY = framePx,
                ),
            )
            // 底边背光最深
            drawPath(
                path = bottomMiter,
                brush = Brush.verticalGradient(
                    colors = listOf(animatedMidFace, animatedShadeFace),
                    startY = h - framePx,
                    endY = h,
                ),
            )
            // 左边微受光
            drawPath(
                path = leftMiter,
                brush = Brush.horizontalGradient(
                    colors = listOf(animatedLitFace, animatedMidFace, animatedShadeFace),
                    startX = 0f,
                    endX = framePx,
                ),
            )
            // 右边偏背光
            drawPath(
                path = rightMiter,
                brush = Brush.horizontalGradient(
                    colors = listOf(animatedMidFace, animatedShadeFace),
                    startX = w - framePx,
                    endX = w,
                ),
            )

            // 细腻实木/拉丝条纹肌理
            val grainColor = animatedGrainTint.copy(alpha = 0.22f)
            val grainSteps = 4
            for (i in 1..grainSteps) {
                val inset = framePx * (i / (grainSteps + 1f))
                drawRect(
                    color = grainColor,
                    topLeft = Offset(inset, inset),
                    size = Size(w - inset * 2f, h - inset * 2f),
                    style = Stroke(width = 0.75.dp.toPx()),
                )
            }

            // 外框顶部 1dp 射灯高光脊线
            drawLine(
                color = Color.White.copy(alpha = 0.20f),
                start = Offset(0.5.dp.toPx(), 0.7.dp.toPx()),
                end = Offset(w - 0.5.dp.toPx(), 0.7.dp.toPx()),
                strokeWidth = 1.dp.toPx(),
            )

            // 四角 45° 斜接拼角微细接缝线
            val seamStroke = 0.9.dp.toPx()
            drawLine(animatedMiterSeam.copy(alpha = 0.72f), Offset(0f, 0f), Offset(framePx, framePx), seamStroke)
            drawLine(animatedMiterSeam.copy(alpha = 0.72f), Offset(w, 0f), Offset(w - framePx, framePx), seamStroke)
            drawLine(animatedMiterSeam.copy(alpha = 0.72f), Offset(0f, h), Offset(framePx, h - framePx), seamStroke)
            drawLine(animatedMiterSeam.copy(alpha = 0.72f), Offset(w, h), Offset(w - framePx, h - framePx), seamStroke)

            // === 层 3：极细浅香槟银内衬线（Gallery Inner Fillet） ===
            val filletLeft = framePx
            val filletTop = framePx
            val filletW = w - framePx * 2f
            val filletH = h - framePx * 2f
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFF2ECE0),
                        Color(0xFFE0D7C8),
                        Color(0xFFCFC6B8),
                        Color(0xFFECE6DA),
                    ),
                    start = Offset(filletLeft, filletTop),
                    end = Offset(filletLeft + filletW, filletTop + filletH),
                ),
                topLeft = Offset(filletLeft, filletTop),
                size = Size(filletW, filletH),
            )

            // === 层 4：清爽奶白艺术画册卡纸（AGSL PaperFiberShader 现代棉纸肌理） ===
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
            // 外框投射到卡纸顶缘与左缘的极柔和内槽影
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF26282C).copy(alpha = 0.10f), Color.Transparent),
                    startY = matTop,
                    endY = matTop + 5.dp.toPx(),
                ),
                topLeft = Offset(matLeft, matTop),
                size = Size(matW, 5.dp.toPx()),
            )
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color(0xFF26282C).copy(alpha = 0.05f), Color.Transparent),
                    startX = matLeft,
                    endX = matLeft + 3.5.dp.toPx(),
                ),
                topLeft = Offset(matLeft, matTop),
                size = Size(3.5.dp.toPx(), matH),
            )

            // === 层 5：45° 斜切卡纸内窗倒角（清透奶白微立体景深） ===
            val winOutL = matLeft + matLeftPx
            val winOutT = matTop + matTopPx
            val winOutR = matLeft + matW - matLeftPx
            val winOutB = matTop + matH - matBottomPx

            val winInL = winOutL + bevelPx
            val winInT = winOutT + bevelPx
            val winInR = winOutR - bevelPx
            val winInB = winOutB - bevelPx

            // 上斜切面（轻柔微暗）
            drawPath(
                path = Path().apply {
                    moveTo(winOutL, winOutT)
                    lineTo(winOutR, winOutT)
                    lineTo(winInR, winInT)
                    lineTo(winInL, winInT)
                    close()
                },
                color = Color(0xFFE6E3DC),
            )
            // 左斜切面（轻柔微暗）
            drawPath(
                path = Path().apply {
                    moveTo(winOutL, winOutT)
                    lineTo(winInL, winInT)
                    lineTo(winInL, winInB)
                    lineTo(winOutL, winOutB)
                    close()
                },
                color = Color(0xFFEEECE6),
            )
            // 下斜切面（受日光柔和照亮）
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
            // 右斜切面（微亮）
            drawPath(
                path = Path().apply {
                    moveTo(winOutR, winOutT)
                    lineTo(winOutR, winOutB)
                    lineTo(winInR, winInB)
                    lineTo(winInR, winInT)
                    close()
                },
                color = Color(0xFFFAF9F6),
            )
        }

        // === 层 6：内窗实拍照片 / 亚麻空画布 + 防眩光博物馆光学玻璃覆膜 ===
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = innerInsetSide,
                    end = innerInsetSide,
                    top = innerInsetTop,
                    bottom = innerInsetBottom,
                )
                .background(Color(0xFF1A1816)),
        ) {
            if (record != null) {
                AsyncImage(
                    model = File(record.photoPath),
                    contentDescription = "相框照片",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                // 首页 3D 画框内直接播放 AGSL 星光月光显影波（Mode 2：自底向上推进 + 前沿星光柔辉扫光线）
                if (clampedDevelop < 0.999f) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        developShader.setFloatUniform(
                            "uResolution",
                            size.width.coerceAtLeast(1f),
                            size.height.coerceAtLeast(1f),
                        )
                        developShader.setFloatUniform("uTime", developTimeSeconds)
                        developShader.setFloatUniform("uProgress", clampedDevelop)
                        developShader.setFloatUniform("uExposure", 0f)
                        developShader.setFloatUniform("uMode", 2f)
                        drawRect(brush = developBrush)
                    }
                }
            } else {
                // 空展厅态（严格零内置样片）：深邃星空绒画布肌理与引导
                EmptyLinenCanvas(modifier = Modifier.fillMaxSize())
            }

            // 防眩光博物馆光学玻璃覆膜（左上角微弱斜光反光 + 内窗顶部景深微影）
            Canvas(modifier = Modifier.fillMaxSize()) {
                // 内窗顶部微弱深陷投影
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.22f),
                            Color.Transparent,
                        ),
                        startY = 0f,
                        endY = 7.dp.toPx(),
                    ),
                    size = Size(size.width, 7.dp.toPx()),
                )

                // 左上角斜向防眩光博物馆玻璃微弱反光（随陀螺仪轻轻滑动）
                val shift = tiltX * size.width * 0.08f
                val glassGlare = Path().apply {
                    moveTo(-size.width * 0.10f + shift, 0f)
                    lineTo(size.width * 0.44f + shift, 0f)
                    lineTo(size.width * 0.08f + shift, size.height * 0.56f)
                    lineTo(-size.width * 0.15f + shift, size.height * 0.36f)
                    close()
                }
                drawPath(
                    path = glassGlare,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.11f),
                            Color.White.copy(alpha = 0.03f),
                            Color.Transparent,
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(size.width * 0.40f, size.height * 0.52f),
                    ),
                )

                // 星尘定影收尾瞬间（progress ∈ [0.92f, 1.0f)）：光学玻璃柔和星银高光漫反射，定影后严格归零
                if (fixationSheenStrength > 0.005f) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFEAF4FF).copy(alpha = 0.13f * fixationSheenStrength),
                                Color(0xFFFFE8BC).copy(alpha = 0.06f * fixationSheenStrength),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.50f, size.height * 0.38f),
                            radius = maxOf(size.width, size.height) * 0.68f,
                        ),
                    )
                }
            }
        }
    }
}

/**
 * 空展厅态清透奶白画布与极简取景引导（严格零内置样片）。
 */
@Composable
private fun EmptyLinenCanvas(modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.background(Color(0xFF0E1320)),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 14.dp.toPx()
            val dotColor = Color(0xFFCFE4FF).copy(alpha = 0.14f)
            var y = step
            while (y < size.height) {
                var x = step
                while (x < size.width) {
                    drawCircle(dotColor, radius = 0.75.dp.toPx(), center = Offset(x, y))
                    x += step
                }
                y += step
            }
            // 中央极简现代取景准星 + 电光珊瑚橙小圆点
            val cx = size.width * 0.5f
            val cy = size.height * 0.36f
            val arm = 10.dp.toPx()
            val stroke = 1.2.dp.toPx()
            val accent = Color(0xFFA5AEBE).copy(alpha = 0.52f)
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
                color = Color(0xFFA5AEBE),
                fontSize = 12.sp,
                letterSpacing = 0.3.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * 暗色星空通透玻璃照片铭牌（MuseumBrassPlaque）：
 * - 位于画框正下方居中，深邃午夜玻璃质感 + 星光银蓝细边 + 电光珊瑚橙/星光薄荷青微色点 + 等宽胶片信息
 * - 右侧嵌一枚 1:1 正圆 3D PBR `MedallionCoin`（仅在存在关联徽章时展示）
 */
@Composable
fun MuseumBrassPlaque(
    record: MemoryRecord?,
    moment: MomentDefinition?,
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
                // 星空深邃悬浮底影
                drawRoundRect(
                    color = Color(0xFF02040A).copy(alpha = 0.45f),
                    topLeft = Offset(0f, 2.dp.toPx()),
                    size = size,
                    cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                )
                // 通透午夜暗色玻璃底板
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF171E30).copy(alpha = 0.88f),
                            Color(0xFF0F1422).copy(alpha = 0.92f),
                        ),
                        startY = 0f,
                        endY = size.height,
                    ),
                    cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                )
                // 星光冰蓝高光细描边
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFCFE4FF).copy(alpha = 0.28f),
                            Color(0xFF28324A).copy(alpha = 0.72f),
                        ),
                    ),
                    cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            .padding(
                start = 14.dp,
                end = if (moment != null) 10.dp else 14.dp,
                top = 8.dp,
                bottom = 8.dp,
            ),
    ) {
        // 电光珊瑚橙 / 星光薄荷青微色点
        Canvas(modifier = Modifier.size(6.dp)) {
            drawCircle(
                color = if (moment != null) Color(0xFFFF6B3D) else Color(0xFF4BE3C1),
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
            val subtitle = remember(record?.title, moment?.title) {
                val customTitle = record?.title?.trim().orEmpty()
                when {
                    customTitle.isNotEmpty() -> customTitle
                    moment != null -> moment.title
                    else -> ""
                }
            }
            if (subtitle.isNotEmpty()) {
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    color = Color(0xFFA5AEBE),
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    letterSpacing = 0.3.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (moment != null) {
            Spacer(modifier = Modifier.width(10.dp))
            MedallionCoin(
                moment = moment,
                tiltX = tiltX,
                tiltY = tiltY,
                elevationDp = 4f,
                modifier = Modifier.size(32.dp),
            )
        }
    }
}
