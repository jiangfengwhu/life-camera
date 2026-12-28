package com.lifecamera.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
                fontFamily = LifeFonts.DisplaySerif,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                letterSpacing = 0.8.sp,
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
 * - 外圈厚实哑光银铝内凹嵌环（顶部内暗影 + 底部内高光形成真实凹槽）
 * - 中央高饱和电光橘红（#FF4F17 -> #E03A08）球冠 3D 实体按键
 * - 左上柔和球面高光弧 + 底部厚实橘红立体侧壁 + 锐利居中纯白光圈/快门图标
 */
@Composable
fun SculptedShutterAssembly(
    tiltX: Float,
    tiltY: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    diameter: Dp = 74.dp,
    glyphStyle: ShutterGlyphStyle = ShutterGlyphStyle.APERTURE,
) {
    val press = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val bezelPadding = (diameter.value * 0.095f).dp
    val sideWallRest = 4.2f
    val sideWallPressed = 1.0f
    val dropDp = ((sideWallRest - sideWallPressed) * press.value).dp

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(diameter)
            .shadow(
                elevation = (16f - press.value * 5f).dp,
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
            .pointerInput(onClick) {
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            press.animateTo(1f, spring(stiffness = Spring.StiffnessHigh, dampingRatio = 0.72f))
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            press.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.52f))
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
 * 博物馆级下沉圆形展槽（RecessedCircularWell）：
 * - 在暖灰展板 (#E9EBF0) 中铣削出真实下沉圆坑
 * - 左上内壁暗影 rgba(22, 22, 24, 0.16) + 右下内壁反光亮边 rgba(255, 255, 255, 0.90)
 * - 槽底暖瓷微凹底面，让每枚 1:1 PBR 金属徽章稳稳嵌在陈列盘中
 */
@Composable
fun RecessedCircularWell(
    modifier: Modifier = Modifier,
    wellPadding: Dp = 7.dp,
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
                // 槽底暖瓷微凹底面（左上微暗、右下微亮体现下沉凹面）
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFFDCDFE5),
                            Color(0xFFEAECE8),
                            Color(0xFFF6F5F0),
                        ),
                        start = Offset(size.width * 0.12f, size.height * 0.12f),
                        end = Offset(size.width * 0.88f, size.height * 0.88f),
                    ),
                    radius = r,
                    center = center,
                )
                // 左上内壁暗影弧（rgba(22, 22, 24, 0.16)）
                val shadowStroke = 3.2.dp.toPx()
                drawArc(
                    color = Color(0xFF161618).copy(alpha = 0.16f),
                    startAngle = 140f,
                    sweepAngle = 165f,
                    useCenter = false,
                    topLeft = Offset(shadowStroke * 0.4f, shadowStroke * 0.4f),
                    size = Size(size.width - shadowStroke * 0.8f, size.height - shadowStroke * 0.8f),
                    style = Stroke(width = shadowStroke, cap = StrokeCap.Round),
                )
                // 右下内壁反光亮边弧（rgba(255, 255, 255, 0.90)）
                val rimStroke = 2.0.dp.toPx()
                drawArc(
                    color = Color.White.copy(alpha = 0.90f),
                    startAngle = 320f,
                    sweepAngle = 155f,
                    useCenter = false,
                    topLeft = Offset(rimStroke * 0.5f, rimStroke * 0.5f),
                    size = Size(size.width - rimStroke, size.height - rimStroke),
                    style = Stroke(width = rimStroke, cap = StrokeCap.Round),
                )
            }
            .padding(wellPadding),
        content = content,
    )
}

/**
 * 3D 亮面钴蓝珐琅计枚胶囊（GlossyEnamelPill）：
 * - 高饱和钴蓝 #2563EB -> #1D4ED8，顶部 1dp 亮白玻璃高光边 + 底部蓝色弥散投影
 * - 当 isSubtle = true（例如 0 枚状态）时切换为极克制的浅瓷状态胶囊
 * - 严禁出现 `/100`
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
                elevation = if (isSubtle) 4.dp else 10.dp,
                shape = pillShape,
                ambientColor = if (isSubtle) LifeColors.WarmShadow.copy(alpha = 0.25f) else LifeColors.KleinBlue.copy(alpha = 0.48f),
                spotColor = if (isSubtle) LifeColors.WarmShadow.copy(alpha = 0.25f) else LifeColors.KleinBlueDeep.copy(alpha = 0.56f),
            )
            .clip(pillShape)
            .drawBehind {
                if (isSubtle) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFFFFFEFC),
                                Color(0xFFF4EFE6),
                            ),
                            startY = 0f,
                            endY = size.height,
                        )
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
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = if (isSubtle) {
                        listOf(Color.White.copy(alpha = 0.92f), LifeColors.StoneHairline)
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
            color = if (isSubtle) LifeColors.InkCharcoal.copy(alpha = 0.78f) else Color.White,
            fontFamily = LifeFonts.TechMono,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            letterSpacing = 0.6.sp,
        )
    }
}

/**
 * 3D 立体哑光炭黑实体胶囊按钮（用于「合匣」「收起」等操作，带顶部微高光与实体厚度影）。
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
            fontFamily = LifeFonts.DisplaySerif,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            letterSpacing = 1.0.sp,
        )
    }
}
