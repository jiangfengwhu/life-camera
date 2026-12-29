package com.lifecamera.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.shaders.MetalFinish
import com.lifecamera.app.shaders.brushedMetalBackground
import com.lifecamera.app.ui.motion.LifeCameraMotion
import com.lifecamera.app.ui.theme.LifeColors
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 全局统一左上 40° 主光物理常数（严禁在渐变中使用裸像素硬编码，全部基于 size 比例计算）。
 */
object TactileLightSpec {
    const val LIGHT_X_RATIO = 0.28f
    const val LIGHT_Y_RATIO = 0.22f
    const val KEYCAP_SIDE_WALL_REST_DP = 4.5f
    const val KEYCAP_SIDE_WALL_PRESSED_DP = 1.0f
}

/**
 * 3D 立体烤漆/陶瓷键帽（DomedCeramicKeycap）：
 * - 真实 3D 物理厚度：底部 4.5dp 实心深色挤压前立面侧壁（按压时弹簧压缩至 1dp 实现真实机械按压）
 * - 圆角顶面：顶部 1.5dp 锐利高光边 + 基于 size 比例的柔和立体曲面渐变
 * - 底部双层阴影：紧贴 Contact AO + 柔和方向 Cast Shadow
 */
@Composable
fun DomedCeramicKeycap(
    topColor: Color,
    topHighlightColor: Color,
    sideWallColor: Color,
    contentColor: Color,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 74.dp,
    height: Dp = 58.dp,
    cornerRadius: Dp = 18.dp,
    icon: @Composable () -> Unit,
) {
    val press = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    val restWall = TactileLightSpec.KEYCAP_SIDE_WALL_REST_DP
    val pressedWall = TactileLightSpec.KEYCAP_SIDE_WALL_PRESSED_DP
    val pressDropDp = ((restWall - pressedWall) * press.value).dp
    val capShape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .size(width = width, height = height + restWall.dp)
            .pointerInput(onClick) {
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            press.animateTo(1f, spring(stiffness = Spring.StiffnessHigh, dampingRatio = 0.72f))
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            press.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.56f))
                        }
                        if (released) onClick()
                    }
                )
            }
    ) {
        // 底层双层阴影（Contact AO + 方向性 Cast Shadow）+ 实心 3D 立体前立面侧壁
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .size(width = width, height = height)
                .offset(y = (-0.5).dp)
                .drawBehind {
                    val cr = CornerRadius(cornerRadius.toPx())
                    // 方向性柔和 Cast Shadow（朝右下偏移）
                    drawRoundRect(
                        color = LifeColors.InkCharcoal.copy(alpha = 0.14f * (1f - press.value * 0.45f)),
                        topLeft = Offset(1.5.dp.toPx(), (4.5f - press.value * 2.5f).dp.toPx()),
                        size = size,
                        cornerRadius = cr,
                    )
                    // 紧贴底部 Contact AO
                    drawRoundRect(
                        color = LifeColors.InkCharcoal.copy(alpha = 0.22f * (1f - press.value * 0.3f)),
                        topLeft = Offset(0f, (1.6f - press.value * 0.8f).dp.toPx()),
                        size = size,
                        cornerRadius = cr,
                    )
                }
                .clip(capShape)
                .drawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                sideWallColor.copy(alpha = 0.94f),
                                sideWallColor,
                            ),
                            startY = 0f,
                            endY = size.height,
                        )
                    )
                }
        )

        // 顶面烤漆/陶瓷键帽主体（按压时沿 Y 轴真实下沉压缩侧壁）
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = pressDropDp)
                .size(width = width, height = height)
                .clip(capShape)
                .drawBehind {
                    // 基于 size 比例的左上 40° 立体曲面渐变
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                topHighlightColor,
                                topColor,
                                sideWallColor.copy(alpha = 0.88f),
                            ),
                            start = Offset(size.width * 0.14f, 0f),
                            end = Offset(size.width * 0.88f, size.height * 1.12f),
                        )
                    )
                    // 左上角柔和曲面高光晕
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.30f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * TactileLightSpec.LIGHT_X_RATIO, size.height * TactileLightSpec.LIGHT_Y_RATIO),
                            radius = size.maxDimension * 0.72f,
                        ),
                        radius = size.maxDimension * 0.72f,
                        center = Offset(size.width * TactileLightSpec.LIGHT_X_RATIO, size.height * TactileLightSpec.LIGHT_Y_RATIO),
                    )
                    // 顶部 1.5dp 锐利瓷釉高光边
                    val strokePx = 1.5.dp.toPx()
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.68f),
                                Color.White.copy(alpha = 0.14f),
                                Color.Transparent,
                            ),
                            startY = 0f,
                            endY = size.height * 0.55f,
                        ),
                        topLeft = Offset(strokePx * 0.5f, strokePx * 0.5f),
                        size = Size(size.width - strokePx, size.height - strokePx),
                        cornerRadius = CornerRadius((cornerRadius.toPx() - strokePx * 0.5f).coerceAtLeast(0f)),
                        style = Stroke(width = strokePx),
                    )
                },
        ) {
            icon()
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = label,
                color = contentColor,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                letterSpacing = 0.5.sp,
            )
        }
    }
}

enum class ShutterGlyphStyle {
    APERTURE,
    VIEWFINDER_RING,
}

/**
 * TE / Pico Cam 旗舰 3D 电光橙快门总成（SculptedShutterAssembly）：
 * - 按下 50ms（FastOutLinearInEasing）：scale 1.0f → 0.90f、translationY 0dp → +2.5dp、shadowElevation 8dp → 2dp
 * - 松手回弹：统一使用 LifeCameraMotion.ShutterReleaseSpring（0.58f, 700f）
 * - 外圈厚实哑光银铝内凹嵌环 + 中央高饱和电光橘红（#FF4F17 -> #E03A08）球冠 3D 实体按键
 */
@Composable
fun SculptedShutterAssembly(
    tiltX: Float,
    tiltY: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    diameter: Dp = 74.dp,
    glyphStyle: ShutterGlyphStyle = ShutterGlyphStyle.APERTURE,
    onPressChange: ((Boolean) -> Unit)? = null,
) {
    val press = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val bezelPadding = (diameter.value * 0.095f).dp
    val sideWallRest = 4.2f
    val sideWallPressed = 1.0f
    val dropDp = ((sideWallRest - sideWallPressed) * press.value).dp
    val pressClamped = press.value.coerceIn(0f, 1.15f)
    val shadowElevDp = (8f - 6f * press.value.coerceIn(0f, 1f)).coerceAtLeast(2f).dp

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(diameter)
            .graphicsLayer {
                val scale = 1f - 0.10f * pressClamped
                scaleX = scale
                scaleY = scale
                translationY = (2.5f * pressClamped).dp.toPx()
            }
            .shadow(
                elevation = shadowElevDp,
                shape = CircleShape,
                ambientColor = LifeColors.ElectricOrange.copy(alpha = 0.42f),
                spotColor = LifeColors.WarmShadow.copy(alpha = 0.58f),
            )
            .clip(CircleShape)
            .brushedMetalBackground(
                finish = MetalFinish.OBSIDIAN_STEEL,
                lightOffset = 0.16f,
                tiltX = tiltX,
                tiltY = tiltY,
            )
            .drawBehind {
                // 外环顶部亮白倒角高光 + 底部暗影
                val rimStroke = 1.4.dp.toPx()
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.92f),
                            Color(0xFFC8C3B9),
                            Color(0xFF9F998E),
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height),
                    ),
                    radius = size.minDimension * 0.5f - rimStroke * 0.5f,
                    style = Stroke(width = rimStroke),
                )
            }
            .padding(bezelPadding)
            // 内凹嵌环槽（顶部内暗影 + 底部内高光）
            .clip(CircleShape)
            .drawBehind {
                drawCircle(color = Color(0xFFD5D1C8))
                // 顶部内凹暗影
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            LifeColors.InkCharcoal.copy(alpha = 0.28f),
                            Color.Transparent,
                            Color.White.copy(alpha = 0.85f),
                        ),
                        start = Offset(size.width * 0.18f, size.height * 0.12f),
                        end = Offset(size.width * 0.84f, size.height * 0.88f),
                    ),
                )
            }
            .padding(2.6.dp)
            .pointerInput(onClick, onPressChange) {
                detectTapGestures(
                    onPress = {
                        onPressChange?.invoke(true)
                        scope.launch {
                            press.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(
                                    durationMillis = LifeCameraMotion.ShutterPressDownMs,
                                    easing = FastOutLinearInEasing,
                                ),
                            )
                        }
                        val released = tryAwaitRelease()
                        onPressChange?.invoke(false)
                        scope.launch {
                            press.animateTo(
                                targetValue = 0f,
                                animationSpec = LifeCameraMotion.ShutterReleaseSpring,
                            )
                        }
                        if (released) onClick()
                    }
                )
            }
    ) {
        // 底部橘红厚实 3D 立体侧壁
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(LifeColors.ElectricOrangeWall)
        )

        // 中央球冠 3D 电光橘红实体按键（按压时下沉压缩立体侧壁）
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = (sideWallRest - (sideWallRest - sideWallPressed) * press.value).dp)
                .offset(y = dropDp * 0.35f)
                .clip(CircleShape)
                .drawBehind {
                    // 基于 size 比例的球冠径向渐变（彻底告别裸像素坐标）
                    val lightCenter = Offset(
                        size.width * 0.34f,
                        size.height * 0.28f,
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFFF7A4A),
                                LifeColors.ElectricOrange,
                                LifeColors.ElectricOrangeDeep,
                            ),
                            center = lightCenter,
                            radius = size.minDimension * 0.85f,
                        )
                    )
                    // 左上柔和球面高光弧
                    drawArc(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.62f),
                                Color.White.copy(alpha = 0.08f),
                            ),
                            start = Offset(size.width * 0.15f, size.height * 0.10f),
                            end = Offset(size.width * 0.75f, size.height * 0.50f),
                        ),
                        startAngle = 210f,
                        sweepAngle = 112f,
                        useCenter = false,
                        topLeft = Offset(3.dp.toPx(), 3.dp.toPx()),
                        size = Size(size.width - 6.dp.toPx(), size.height - 6.dp.toPx()),
                        style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val white = Color.White.copy(alpha = 0.96f)

                when (glyphStyle) {
                    ShutterGlyphStyle.APERTURE -> {
                        val outerR = size.minDimension * 0.21f
                        val innerR = size.minDimension * 0.095f
                        drawCircle(
                            color = white,
                            radius = outerR,
                            center = Offset(cx, cy),
                            style = Stroke(width = 1.65.dp.toPx()),
                        )
                        drawCircle(
                            color = white,
                            radius = innerR,
                            center = Offset(cx, cy),
                            style = Stroke(width = 1.3.dp.toPx()),
                        )
                        for (i in 0 until 6) {
                            val a = i * (PI / 3.0) - PI / 6.0
                            val p1 = Offset(cx + (cos(a) * innerR).toFloat(), cy + (sin(a) * innerR).toFloat())
                            val tangent = a + PI / 2.2
                            val p2 = Offset(
                                p1.x + (cos(tangent) * (outerR * 0.78f)).toFloat(),
                                p1.y + (sin(tangent) * (outerR * 0.78f)).toFloat(),
                            )
                            drawLine(
                                color = white.copy(alpha = 0.92f),
                                start = p1,
                                end = p2,
                                strokeWidth = 1.25.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                    }

                    ShutterGlyphStyle.VIEWFINDER_RING -> {
                        val ringR = size.minDimension * 0.16f
                        drawCircle(
                            color = white,
                            radius = ringR,
                            center = Offset(cx, cy),
                            style = Stroke(width = 1.9.dp.toPx()),
                        )
                        drawCircle(
                            color = white,
                            radius = 2.2.dp.toPx(),
                            center = Offset(cx, cy),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 日韩潮玩收藏盘温润日光奶白下沉圆槽（RecessedCircularWell）：
 * - 使用平滑连续的偏心径向渐变（Brush.radialGradient）+ 柔和完整 360° 暖白内描边
 *   模拟日光奶油亚克力托盘的暖中性灰内凹柔影与右下亮白反光边，与外层奶油框色温高度统一
 */
@Composable
fun RecessedCircularWell(
    modifier: Modifier = Modifier,
    wellPadding: Dp = 7.dp,
    darkVelvet: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .aspectRatio(1f)
            .clip(CircleShape)
            .drawBehind {
                val r = size.minDimension * 0.5f
                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                if (darkVelvet) {
                    // 纯黑黑曜石天鹅绒内凹展示坑（零偏蓝灰，强化 3D 硬币陈列景深与金属反差）
                    drawCircle(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF010102),
                                Color(0xFF050508),
                                Color(0xFF0A0B0E),
                            ),
                            start = Offset(size.width * 0.10f, size.height * 0.10f),
                            end = Offset(size.width * 0.90f, size.height * 0.90f),
                        ),
                        radius = r,
                        center = center,
                    )
                    // 左上深邃内凹环境光遮蔽（AO）
                    drawCircle(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.54f to Color.Transparent,
                                0.80f to Color(0xFF000000).copy(alpha = 0.72f),
                                1.0f to Color(0xFF000000).copy(alpha = 0.92f),
                            ),
                            center = Offset(size.width * 0.60f, size.height * 0.60f),
                            radius = r * 1.14f,
                        ),
                        radius = r,
                        center = center,
                    )
                    // 右下极克制暗香槟金属微弱承光内缘
                    drawCircle(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.72f to Color.Transparent,
                                0.90f to Color(0xFFB8A27A).copy(alpha = 0.10f),
                                1.0f to Color(0xFFE6D5B5).copy(alpha = 0.20f),
                            ),
                            center = Offset(size.width * 0.40f, size.height * 0.40f),
                            radius = r * 1.08f,
                        ),
                        radius = r,
                        center = center,
                    )
                    val rimStroke = 1.15.dp.toPx()
                    drawCircle(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF060608).copy(alpha = 0.96f),
                                Color(0xFF1F1D1B).copy(alpha = 0.78f),
                                Color(0xFFCBB68E).copy(alpha = 0.30f),
                            ),
                            start = Offset(size.width * 0.12f, size.height * 0.12f),
                            end = Offset(size.width * 0.88f, size.height * 0.88f),
                        ),
                        radius = r - rimStroke * 0.5f,
                        center = center,
                        style = Stroke(width = rimStroke),
                    )
                } else {
                    // 1. 槽底温润日光奶白微凹底面
                    drawCircle(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xFFEEECE5),
                                Color(0xFFF6F4EE),
                                Color(0xFFFFFEFB),
                            ),
                            start = Offset(size.width * 0.10f, size.height * 0.10f),
                            end = Offset(size.width * 0.90f, size.height * 0.90f),
                        ),
                        radius = r,
                        center = center,
                    )
                    // 2. 偏心径向渐变：中心偏向右下方，使左上内缘呈现暖中性灰轻柔内阴影
                    drawCircle(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.64f to Color.Transparent,
                                0.85f to Color(0xFFD9D3C7).copy(alpha = 0.36f),
                                1.0f to Color(0xFFBEB7A9).copy(alpha = 0.24f),
                            ),
                            center = Offset(size.width * 0.57f, size.height * 0.57f),
                            radius = r * 1.12f,
                        ),
                        radius = r,
                        center = center,
                    )
                    // 3. 反向偏心暖白柔光承光晕：右下内壁呈现通透奶油柔光边
                    drawCircle(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.66f to Color.Transparent,
                                0.88f to Color(0xFFFFFDF9).copy(alpha = 0.62f),
                                1.0f to Color.White.copy(alpha = 0.94f),
                            ),
                            center = Offset(size.width * 0.42f, size.height * 0.42f),
                            radius = r * 1.10f,
                        ),
                        radius = r,
                        center = center,
                    )
                    // 4. 柔和完整 360° 温润奶白亚克力内描边
                    val rimStroke = 1.4.dp.toPx()
                    drawCircle(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xFFD4CEC2).copy(alpha = 0.44f),
                                Color(0xFFE8E4DA).copy(alpha = 0.30f),
                                Color(0xFFFFFDF9).copy(alpha = 0.76f),
                                Color.White.copy(alpha = 0.98f),
                            ),
                            start = Offset(size.width * 0.12f, size.height * 0.12f),
                            end = Offset(size.width * 0.88f, size.height * 0.88f),
                        ),
                        radius = r - rimStroke * 0.5f,
                        center = center,
                        style = Stroke(width = rimStroke),
                    )
                }
            }
            .padding(wellPadding),
        content = content,
    )
}

/**
 * 3D 亮面钴蓝珐琅计枚胶囊（GlossyEnamelPill）：
 * - 高饱和钴蓝 #2563EB -> #1D4ED8，顶部 1dp 亮白玻璃高光边 + 底部蓝色弥散投影
 * - 当 isSubtle = true（例如 0 枚状态）时切换为极克制的浅瓷状态胶囊
 * - 绝不暴露总数分母
 */
@Composable
fun GlossyEnamelPill(
    text: String,
    modifier: Modifier = Modifier,
    isSubtle: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val pillShape = RoundedCornerShape(999.dp)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .shadow(
                elevation = if (isSubtle) 6.dp else 10.dp,
                shape = pillShape,
                ambientColor = if (isSubtle) LifeColors.WarmShadow.copy(alpha = 0.36f) else LifeColors.KleinBlue.copy(alpha = 0.48f),
                spotColor = if (isSubtle) LifeColors.InkCharcoal.copy(alpha = 0.24f) else LifeColors.KleinBlueDeep.copy(alpha = 0.56f),
            )
            .clip(pillShape)
            .drawBehind {
                if (isSubtle) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFFFFFFFF),
                                Color(0xFFF6F1E8),
                                Color(0xFFECE4D6),
                            ),
                            startY = 0f,
                            endY = size.height,
                        )
                    )
                    // 顶部细腻瓷釉高光条，与已收集态同样精致
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.72f),
                                Color.Transparent,
                            ),
                            startY = 0f,
                            endY = size.height * 0.46f,
                        ),
                        topLeft = Offset(2.dp.toPx(), 1.dp.toPx()),
                        size = Size(size.width - 4.dp.toPx(), size.height * 0.42f),
                        cornerRadius = CornerRadius(size.height * 0.5f),
                    )
                } else {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF3B82F6),
                                LifeColors.KleinBlue,
                                LifeColors.KleinBlueDeep,
                            ),
                            startY = 0f,
                            endY = size.height,
                        )
                    )
                    // 顶部亮白玻璃釉面高光弧
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.42f),
                                Color.Transparent,
                            ),
                            startY = 0f,
                            endY = size.height * 0.48f,
                        ),
                        topLeft = Offset(2.dp.toPx(), 1.dp.toPx()),
                        size = Size(size.width - 4.dp.toPx(), size.height * 0.44f),
                        cornerRadius = CornerRadius(size.height * 0.5f),
                    )
                }
            }
            .border(
                width = if (isSubtle) 1.2.dp else 1.dp,
                brush = Brush.verticalGradient(
                    colors = if (isSubtle) {
                        listOf(Color.White.copy(alpha = 0.96f), Color(0xFFCBBFA9))
                    } else {
                        listOf(Color.White.copy(alpha = 0.72f), Color.White.copy(alpha = 0.10f))
                    }
                ),
                shape = pillShape,
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        if (leadingIcon != null) {
            leadingIcon()
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            color = if (isSubtle) LifeColors.InkCharcoal.copy(alpha = 0.94f) else Color.White,
            fontFamily = LifeFonts.TechMono,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.5.sp,
            letterSpacing = 0.7.sp,
        )
    }
}

/**
 * 3D 立体哑光炭黑实体胶囊按钮（用于「收起」「返回」等操作，带顶部微高光与实体厚度影）。
 */
@Composable
fun TactileDarkPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val press = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val shape = RoundedCornerShape(999.dp)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer {
                val s = 1f - press.value * 0.05f
                scaleX = s
                scaleY = s
                translationY = press.value * 2.5f
            }
            .shadow(
                elevation = (8f - press.value * 4f).dp,
                shape = shape,
                ambientColor = LifeColors.InkCharcoal.copy(alpha = 0.36f),
                spotColor = LifeColors.InkCharcoal.copy(alpha = 0.42f),
            )
            .clip(shape)
            .drawBehind {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF2D2F34),
                            LifeColors.DarkKeycap,
                            Color(0xFF121316),
                        ),
                        startY = 0f,
                        endY = size.height,
                    )
                )
            }
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.30f),
                        Color.Transparent,
                    )
                ),
                shape = shape,
            )
            .pointerInput(onClick) {
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            press.animateTo(1f, spring(stiffness = Spring.StiffnessHigh, dampingRatio = 0.72f))
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            press.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.58f))
                        }
                        if (released) onClick()
                    }
                )
            }
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            color = Color.White,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            letterSpacing = 0.6.sp,
        )
    }
}
