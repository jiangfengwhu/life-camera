package com.lifecamera.app.ui.museum

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.shaders.PaperFiberShader
import com.lifecamera.app.ui.components.MedallionCoin
import com.lifecamera.app.ui.theme.LifeFonts
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 现代日韩画廊画框材质变体（浅原木 / 极简碳黑 / 浅香槟银）。
 */
enum class MuseumFrameStyle(
    val litFace: Color,
    val midFace: Color,
    val shadeFace: Color,
    val grainTint: Color,
    val miterSeam: Color,
) {
    WALNUT(
        litFace = Color(0xFFD5B796),
        midFace = Color(0xFFBC9A74),
        shadeFace = Color(0xFF937352),
        grainTint = Color(0xFF7B5D3E),
        miterSeam = Color(0xFF6B5035),
    ),
    MATTE_EBONY(
        litFace = Color(0xFF3E4045),
        midFace = Color(0xFF2B2D31),
        shadeFace = Color(0xFF1C1D20),
        grainTint = Color(0xFF141517),
        miterSeam = Color(0xFF101113),
    ),
    BRUSHED_BRONZE(
        litFace = Color(0xFFE7E2D8),
        midFace = Color(0xFFCEC7BA),
        shadeFace = Color(0xFFA69F92),
        grainTint = Color(0xFF8C8579),
        miterSeam = Color(0xFF7A7368),
    ),
}

/**
 * 6 层轻 3D 实体装裱画框（悬挂于明亮日光奶油白展墙）：
 * 1. 随顶置日光角度与陀螺仪联动的真实墙面定向软阴影（Cast Shadow，外层无裁切）
 * 2. 45° 斜接浅原木/极简碳黑/浅香槟银外框线（带受光面与背光面立体倒角明暗）
 * 3. 极细浅香槟银/白金内衬线（Inner Fillet）
 * 4. 洁白轻透画廊棉纸卡纸（Passe-Partout Mat Board）
 * 5. 45° 斜切卡纸内窗倒角（营造轻盈立体景深）
 * 6. 防眩光光学玻璃覆膜 + 内部展示用户实拍照片
 *
 * 空态严格零内置样片：内窗呈现清透白瓷画布与活泼引导，点击画框可唤起半屏 Pico Cam。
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

    // 轻量 AGSL 无酸棉纸纤维着色器（替代每帧 CPU 数百次点阵循环）
    val matPaperShader = remember { PaperFiberShader.createRuntimeShader() }
    val matPaperBrush = remember(matPaperShader) { ShaderBrush(matPaperShader) }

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

                // 1A. 底部与侧向大范围椭圆径向羽化软影（边缘平滑衰减至完全透明，杜绝矩形裁切线）
                val ambientCx = w * 0.5f + shadowShiftX * 0.72f
                val ambientCy = h * 0.56f + shadowShiftY * 0.85f
                val ambientRx = w * 0.64f
                val ambientRy = h * 0.62f
                translate(left = ambientCx - ambientRx, top = ambientCy - ambientRy) {
                    drawOval(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to Color(0xFF1F1B16).copy(alpha = 0.22f),
                                0.48f to Color(0xFF1F1B16).copy(alpha = 0.14f),
                                0.76f to Color(0xFF1F1B16).copy(alpha = 0.05f),
                                0.92f to Color(0xFF1F1B16).copy(alpha = 0.012f),
                                1.0f to Color.Transparent,
                            ),
                            center = Offset(ambientRx, ambientRy),
                            radius = maxOf(ambientRx, ambientRy),
                        ),
                        size = Size(ambientRx * 2f, ambientRy * 2f),
                    )
                }

                // 1B. 多层次二次平滑衰减的定向漫反射软投影（从外到内逐层柔和递增，无突兀阶梯边）
                val softLayers = 7
                for (layer in softLayers downTo 1) {
                    val t = layer / softLayers.toFloat()
                    val spreadX = t * 18.dp.toPx()
                    val spreadY = t * 20.dp.toPx()
                    val falloff = (1f - t) * (1f - t)
                    val alpha = (0.008f + falloff * 0.068f).coerceIn(0f, 0.08f)
                    val corner = (6f + t * 16f).dp.toPx()
                    drawRoundRect(
                        color = Color(0xFF1F1B16).copy(alpha = alpha),
                        topLeft = Offset(
                            x = shadowShiftX * t - spreadX * 0.42f,
                            y = shadowShiftY * t - spreadY * 0.18f,
                        ),
                        size = Size(w + spreadX * 0.84f, h + spreadY * 0.56f),
                        cornerRadius = CornerRadius(corner, corner),
                    )
                }

                // 1C. 贴墙近距接触影（AO 紧贴画框四周背缘）
                drawRoundRect(
                    color = Color(0xFF1B1713).copy(alpha = 0.22f),
                    topLeft = Offset(-1.2.dp.toPx(), 2.5.dp.toPx()),
                    size = Size(w + 2.4.dp.toPx(), h + 3.dp.toPx()),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                )
            }
            .graphicsLayer {
                // 极克制的陀螺仪 3D 微倾，与墙面定向投影和玻璃斜光反光形成物理闭环
                clip = false
                cameraDistance = 16f * density
                rotationX = (-tiltY * 1.8f).coerceIn(-2.5f, 2.5f)
                rotationY = (tiltX * 2.2f).coerceIn(-3.0f, 3.0f)
            }
            .pointerInput(record?.id, onArtworkClick != null) {
                if (record == null) {
                    detectTapGestures { onEmptyFrameClick() }
                } else if (onArtworkClick != null) {
                    detectTapGestures { onArtworkClick(record) }
                }
            },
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
                    colors = listOf(frameStyle.litFace, frameStyle.midFace),
                    startY = 0f,
                    endY = framePx,
                ),
            )
            // 底边背光最深
            drawPath(
                path = bottomMiter,
                brush = Brush.verticalGradient(
                    colors = listOf(frameStyle.midFace, frameStyle.shadeFace),
                    startY = h - framePx,
                    endY = h,
                ),
            )
            // 左边微受光
            drawPath(
                path = leftMiter,
                brush = Brush.horizontalGradient(
                    colors = listOf(frameStyle.litFace, frameStyle.midFace, frameStyle.shadeFace),
                    startX = 0f,
                    endX = framePx,
                ),
            )
            // 右边偏背光
            drawPath(
                path = rightMiter,
                brush = Brush.horizontalGradient(
                    colors = listOf(frameStyle.midFace, frameStyle.shadeFace),
                    startX = w - framePx,
                    endX = w,
                ),
            )

            // 细腻实木/拉丝条纹肌理
            val grainColor = frameStyle.grainTint.copy(alpha = 0.22f)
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
            drawLine(frameStyle.miterSeam.copy(alpha = 0.72f), Offset(0f, 0f), Offset(framePx, framePx), seamStroke)
            drawLine(frameStyle.miterSeam.copy(alpha = 0.72f), Offset(w, 0f), Offset(w - framePx, framePx), seamStroke)
            drawLine(frameStyle.miterSeam.copy(alpha = 0.72f), Offset(0f, h), Offset(framePx, h - framePx), seamStroke)
            drawLine(frameStyle.miterSeam.copy(alpha = 0.72f), Offset(w, h), Offset(w - framePx, h - framePx), seamStroke)

            // === 层 3：极细清亮浅香槟银/白金内衬线 ===
            val filletLeft = framePx
            val filletTop = framePx
            val filletW = w - framePx * 2f
            val filletH = h - framePx * 2f
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFF6F4EE),
                        Color(0xFFDFDBD2),
                        Color(0xFFC9C4B9),
                        Color(0xFFEEECE6),
                    ),
                    start = Offset(filletLeft, filletTop),
                    end = Offset(filletLeft + filletW, filletTop + filletH),
                ),
                topLeft = Offset(filletLeft, filletTop),
                size = Size(filletW, filletH),
            )

            // === 层 4：洁白轻透画廊卡纸（AGSL PaperFiberShader 细腻棉纸肌理） ===
            val matLeft = filletLeft + filletPx
            val matTop = filletTop + filletPx
            val matW = (filletW - filletPx * 2f).coerceAtLeast(1f)
            val matH = (filletH - filletPx * 2f).coerceAtLeast(1f)
            matPaperShader.setFloatUniform("uResolution", matW, matH)
            matPaperShader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
            matPaperShader.setFloatUniform("uWarmth", 0.05f)
            matPaperShader.setFloatUniform("uDeboss", 0.0f)
            translate(left = matLeft, top = matTop) {
                drawRect(
                    brush = matPaperBrush,
                    size = Size(matW, matH),
                )
            }
            // 外框投射到卡纸顶缘与左缘的极柔和内槽影
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF2B241C).copy(alpha = 0.11f), Color.Transparent),
                    startY = matTop,
                    endY = matTop + 5.dp.toPx(),
                ),
                topLeft = Offset(matLeft, matTop),
                size = Size(matW, 5.dp.toPx()),
            )
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color(0xFF2B241C).copy(alpha = 0.06f), Color.Transparent),
                    startX = matLeft,
                    endX = matLeft + 4.dp.toPx(),
                ),
                topLeft = Offset(matLeft, matTop),
                size = Size(4.dp.toPx(), matH),
            )

            // === 层 5：45° 斜切卡纸内窗倒角（上/左微暗、下/右洁白，营造轻盈景深） ===
            val winOutL = matLeft + matLeftPx
            val winOutT = matTop + matTopPx
            val winOutR = matLeft + matW - matLeftPx
            val winOutB = matTop + matH - matBottomPx

            val winInL = winOutL + bevelPx
            val winInT = winOutT + bevelPx
            val winInR = winOutR - bevelPx
            val winInB = winOutB - bevelPx

            // 上斜切面（微灰柔影）
            drawPath(
                path = Path().apply {
                    moveTo(winOutL, winOutT)
                    lineTo(winOutR, winOutT)
                    lineTo(winInR, winInT)
                    lineTo(winInL, winInT)
                    close()
                },
                color = Color(0xFFDDDAD3),
            )
            // 左斜切面（浅雾影）
            drawPath(
                path = Path().apply {
                    moveTo(winOutL, winOutT)
                    lineTo(winInL, winInT)
                    lineTo(winInL, winInB)
                    lineTo(winOutL, winOutB)
                    close()
                },
                color = Color(0xFFE7E4DE),
            )
            // 下斜切面（洁白受光）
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
                color = Color(0xFFF8F7F4),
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
                    contentDescription = "博物馆装裱展品",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                // 空展厅态（严格零内置样片）：精致亚麻画布肌理与策展引导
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
            }
        }
    }
}

/**
 * 空画框清透奶油白画布与轻快拍照引导（严格零内置样片）。
 */
@Composable
private fun EmptyLinenCanvas(modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.background(Color(0xFFF7F5F0)),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 12.dp.toPx()
            val dotColor = Color(0xFFD7D2C8).copy(alpha = 0.45f)
            var y = step
            while (y < size.height) {
                var x = step
                while (x < size.width) {
                    drawCircle(dotColor, radius = 0.9.dp.toPx(), center = Offset(x, y))
                    x += step
                }
                y += step
            }
            // 中央清爽小相机取景框圆环
            val cx = size.width * 0.5f
            val cy = size.height * 0.36f
            val arm = 10.dp.toPx()
            val stroke = 1.4.dp.toPx()
            val accent = Color(0xFFFF6B35).copy(alpha = 0.78f)
            drawCircle(
                color = Color(0xFFFFEFEA),
                radius = 20.dp.toPx(),
                center = Offset(cx, cy),
            )
            drawCircle(
                color = accent,
                radius = 20.dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = stroke),
            )
            drawLine(accent, Offset(cx - arm * 0.5f, cy), Offset(cx + arm * 0.5f, cy), stroke, cap = StrokeCap.Round)
            drawLine(accent, Offset(cx, cy - arm * 0.5f), Offset(cx, cy + arm * 0.5f), stroke, cap = StrokeCap.Round)
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Spacer(modifier = Modifier.height(54.dp))
            Text(
                text = "照片墙还空着呢",
                color = Color(0xFF23252A),
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                letterSpacing = 0.6.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "下拉屏幕，马上拍一张吧 ✨",
                color = Color(0xFF7B7F87),
                fontSize = 12.sp,
                letterSpacing = 0.4.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * 极简白瓷/奶白亚克力画廊标签卡片（MuseumBrassPlaque）：
 * - 位于画框正下方居中，清爽洁白圆角卡片 + 柔和投影 + 活力小圆点 + 拍摄日期焦段
 * - 右侧嵌一枚 1:1 正圆 3D PBR `MedallionCoin`（仅在存在关联徽章时展示，严禁出现 `/100`）
 */
@Composable
fun MuseumBrassPlaque(
    record: MemoryRecord?,
    moment: MomentDefinition?,
    tiltX: Float,
    tiltY: Float,
    modifier: Modifier = Modifier,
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

    val plaqueShape = RoundedCornerShape(16.dp)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(plaqueShape)
            .drawBehind {
                // 极柔和奶白卡片墙面投影
                drawRoundRect(
                    color = Color(0xFF1F2126).copy(alpha = 0.08f),
                    topLeft = Offset(0f, 3.dp.toPx()),
                    size = size,
                    cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx()),
                )
                // 清透白瓷底面
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFFFFFFF),
                            Color(0xFFFAF8F4),
                        ),
                    ),
                    cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx()),
                )
                // 清爽极细描边
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFFFFFFF),
                            Color(0xFFE6E2DA),
                        ),
                    ),
                    cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            .padding(
                start = 16.dp,
                end = if (moment != null) 12.dp else 16.dp,
                top = 9.dp,
                bottom = 9.dp,
            ),
    ) {
        Column(
            horizontalAlignment = if (moment != null) Alignment.Start else Alignment.CenterHorizontally,
        ) {
            Text(
                text = plaqueText,
                color = Color(0xFF5A5E66),
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.Medium,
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
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = Color(0xFF1E1F22),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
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
                modifier = Modifier.size(34.dp),
            )
        }
    }
}
