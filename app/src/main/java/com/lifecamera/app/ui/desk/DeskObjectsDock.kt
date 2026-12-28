package com.lifecamera.app.ui.desk

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.shaders.BrushedMetalShader
import com.lifecamera.app.shaders.MetalFinish
import com.lifecamera.app.ui.theme.LifeColors
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 工作台底部三件实体 3D 器物（对标 MD Vinyl + Not Boring Camera）：
 * - 左：徽章匣（深胡桃木斜切倒角盒盖 + AGSL 立体黄铜搭扣）
 * - 中：人生相机（AGSL 拉丝枪灰钛金顶盖 + 多层蓝紫光学镀膜镜头 + 实体黄铜快门钮）
 * - 右：星盘怀表（AGSL 车削黄铜表圈与表冠 + 精细刻度盘 + 微弱呼吸指针）
 * 均带有双层桌面接触投影（紧贴 AO + 左上台灯方向投影）与陀螺仪联动扫光。
 */
@Composable
fun DeskObjectsDock(
    tiltX: Float,
    tiltY: Float,
    onOpenRelicBox: () -> Unit,
    onOpenCamera: () -> Unit,
    onOpenWatch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.Bottom,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 14.dp),
    ) {
        TactileDeskObject(
            label = "徽章匣",
            primary = false,
            width = 92.dp,
            height = 76.dp,
            onClick = onOpenRelicBox,
        ) { pressProgress ->
            RelicBoxMiniature(
                pressProgress = pressProgress,
                tiltX = tiltX,
                tiltY = tiltY,
            )
        }

        TactileDeskObject(
            label = "人生相机",
            primary = true,
            width = 138.dp,
            height = 96.dp,
            onClick = onOpenCamera,
        ) { pressProgress ->
            RangefinderCameraMiniature(
                pressProgress = pressProgress,
                tiltX = tiltX,
                tiltY = tiltY,
            )
        }

        TactileDeskObject(
            label = "星盘怀表",
            primary = false,
            width = 92.dp,
            height = 76.dp,
            onClick = onOpenWatch,
        ) { pressProgress ->
            AstrolabeWatchMiniature(
                pressProgress = pressProgress,
                tiltX = tiltX,
                tiltY = tiltY,
            )
        }
    }
}

@Composable
private fun TactileDeskObject(
    label: String,
    primary: Boolean,
    width: Dp,
    height: Dp,
    onClick: () -> Unit,
    content: @Composable (pressProgress: Float) -> Unit,
) {
    val press = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .pointerInput(onClick) {
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            press.animateTo(
                                1f,
                                spring(stiffness = Spring.StiffnessHigh, dampingRatio = 0.72f),
                            )
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            press.animateTo(
                                0f,
                                spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.56f),
                            )
                        }
                        if (released) onClick()
                    }
                )
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = width, height = height)
                .graphicsLayer {
                    val s = 1f - press.value * 0.065f
                    scaleX = s
                    scaleY = s
                    translationY = press.value * 6f
                }
        ) {
            content(press.value)
        }
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = label,
            color = if (primary) LifeColors.InkNavy else LifeColors.InkNavy.copy(alpha = 0.82f),
            fontFamily = FontFamily.Serif,
            fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = if (primary) 13.sp else 12.sp,
            letterSpacing = if (primary) 1.4.sp else 1.0.sp,
        )
    }
}

@Composable
private fun RelicBoxMiniature(
    pressProgress: Float,
    tiltX: Float,
    tiltY: Float,
) {
    val mintShader = remember { BrushedMetalShader.createRuntimeShader() }
    val mintBrush = remember(mintShader) { ShaderBrush(mintShader) }
    val goldShader = remember { BrushedMetalShader.createRuntimeShader() }
    val goldBrush = remember(goldShader) { ShaderBrush(goldShader) }

    Canvas(modifier = Modifier.size(width = 86.dp, height = 70.dp)) {
        val clampedTiltX = tiltX.coerceIn(-1f, 1f)
        val clampedTiltY = tiltY.coerceIn(-1f, 1f)

        mintShader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        mintShader.setFloatUniform("uMetalMode", MetalFinish.MINT_ENAMEL.modeValue)
        mintShader.setFloatUniform("uLightOffset", 0.18f + clampedTiltX * 0.25f)
        mintShader.setFloatUniform("uTilt", clampedTiltX, clampedTiltY)

        goldShader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        goldShader.setFloatUniform("uMetalMode", MetalFinish.SUNFLOWER_GOLD.modeValue)
        goldShader.setFloatUniform("uLightOffset", 0.22f + clampedTiltX * 0.22f)
        goldShader.setFloatUniform("uTilt", clampedTiltX, clampedTiltY)

        val lift = 1f - pressProgress * 0.65f
        val boxLeft = 7.dp.toPx()
        val boxTop = 10.dp.toPx()
        val boxW = size.width - 14.dp.toPx()
        val boxH = size.height - 20.dp.toPx()
        val corner = CornerRadius(11.dp.toPx())

        // 1. 柔和暖日光桌面方向投影
        drawRoundRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF9E7B56).copy(alpha = 0.34f * lift),
                    Color(0xFFB58C63).copy(alpha = 0.12f * lift),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.54f, boxTop + boxH + 3.dp.toPx() * lift),
                radius = boxW * 0.68f,
            ),
            topLeft = Offset(boxLeft + 3.dp.toPx() * lift, boxTop + 6.dp.toPx() * lift),
            size = Size(boxW + 2.dp.toPx(), boxH + 4.dp.toPx()),
            cornerRadius = CornerRadius(13.dp.toPx()),
        )
        // 2. 紧贴底部的柔和接触影
        drawRoundRect(
            color = Color(0xFF0E7A6D).copy(alpha = 0.28f - pressProgress * 0.08f),
            topLeft = Offset(boxLeft + 1.dp.toPx(), boxTop + 3.dp.toPx() * lift),
            size = Size(boxW - 2.dp.toPx(), boxH),
            cornerRadius = corner,
        )

        // 薄荷翡翠绿烤漆精装盒体
        drawRoundRect(
            brush = mintBrush,
            topLeft = Offset(boxLeft, boxTop),
            size = Size(boxW, boxH),
            cornerRadius = corner,
        )

        // 盒盖圆润高光倒角顶面
        val inset = 3.5.dp.toPx()
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.42f), Color.Transparent)
            ),
            topLeft = Offset(boxLeft + inset, boxTop + 2.dp.toPx()),
            size = Size(boxW - inset * 2f, boxH * 0.42f),
            cornerRadius = CornerRadius(7.dp.toPx()),
        )

        // 盒盖闭合缝隙 + 缝隙高光
        val seamY = boxTop + boxH * 0.56f
        drawLine(
            color = Color(0xFF0F766E).copy(alpha = 0.65f),
            start = Offset(boxLeft + 1.5.dp.toPx(), seamY),
            end = Offset(boxLeft + boxW - 1.5.dp.toPx(), seamY),
            strokeWidth = 1.6.dp.toPx(),
        )
        drawLine(
            color = Color.White.copy(alpha = 0.48f),
            start = Offset(boxLeft + 3.dp.toPx(), seamY + 1.5.dp.toPx()),
            end = Offset(boxLeft + boxW - 3.dp.toPx(), seamY + 1.5.dp.toPx()),
            strokeWidth = 0.9.dp.toPx(),
        )

        // 顶部左右向日葵明黄铰链暗钉
        val pinW = 7.dp.toPx()
        val pinH = 3.dp.toPx()
        drawRoundRect(
            brush = goldBrush,
            topLeft = Offset(boxLeft + 11.dp.toPx(), boxTop - 1.dp.toPx()),
            size = Size(pinW, pinH),
            cornerRadius = CornerRadius(1.5.dp.toPx()),
        )
        drawRoundRect(
            brush = goldBrush,
            topLeft = Offset(boxLeft + boxW - 11.dp.toPx() - pinW, boxTop - 1.dp.toPx()),
            size = Size(pinW, pinH),
            cornerRadius = CornerRadius(1.5.dp.toPx()),
        )

        // AGSL 向日葵明黄立体金属搭扣 + 接触影 + 釉面高光
        val claspW = 18.dp.toPx()
        val claspH = 13.5.dp.toPx()
        val claspX = (size.width - claspW) / 2f
        val claspY = seamY - claspH * 0.48f
        drawRoundRect(
            color = Color(0xFF0B5C54).copy(alpha = 0.34f),
            topLeft = Offset(claspX + 1.dp.toPx(), claspY + 2.dp.toPx()),
            size = Size(claspW, claspH),
            cornerRadius = CornerRadius(4.dp.toPx()),
        )
        drawRoundRect(
            brush = goldBrush,
            topLeft = Offset(claspX, claspY),
            size = Size(claspW, claspH),
            cornerRadius = CornerRadius(4.dp.toPx()),
        )
        drawLine(
            color = Color.White.copy(alpha = 0.85f),
            start = Offset(claspX + 2.5.dp.toPx(), claspY + 1.5.dp.toPx()),
            end = Offset(claspX + claspW - 2.5.dp.toPx(), claspY + 1.5.dp.toPx()),
            strokeWidth = 1.dp.toPx(),
        )
        drawCircle(
            color = Color(0xFF9A5B00),
            radius = 1.8.dp.toPx(),
            center = Offset(claspX + claspW / 2f, claspY + claspH * 0.58f),
        )

        // 外沿清透烤漆高光描边
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.72f),
                    Color(0xFF14B8A6).copy(alpha = 0.38f),
                    Color(0xFF0F766E).copy(alpha = 0.55f),
                ),
                start = Offset(boxLeft, boxTop),
                end = Offset(boxLeft + boxW, boxTop + boxH),
            ),
            topLeft = Offset(boxLeft, boxTop),
            size = Size(boxW, boxH),
            cornerRadius = corner,
            style = Stroke(width = 1.2.dp.toPx()),
        )
    }
}

@Composable
private fun RangefinderCameraMiniature(
    pressProgress: Float,
    tiltX: Float,
    tiltY: Float,
) {
    val creamShader = remember { BrushedMetalShader.createRuntimeShader() }
    val creamBrush = remember(creamShader) { ShaderBrush(creamShader) }
    val cobaltShader = remember { BrushedMetalShader.createRuntimeShader() }
    val cobaltBrush = remember(cobaltShader) { ShaderBrush(cobaltShader) }
    val orangeShader = remember { BrushedMetalShader.createRuntimeShader() }
    val orangeBrush = remember(orangeShader) { ShaderBrush(orangeShader) }

    Canvas(modifier = Modifier.size(width = 132.dp, height = 90.dp)) {
        val clampedTiltX = tiltX.coerceIn(-1f, 1f)
        val clampedTiltY = tiltY.coerceIn(-1f, 1f)

        creamShader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        creamShader.setFloatUniform("uMetalMode", MetalFinish.CREAM_ANODIZED.modeValue)
        creamShader.setFloatUniform("uLightOffset", 0.20f + clampedTiltX * 0.35f)
        creamShader.setFloatUniform("uTilt", clampedTiltX, clampedTiltY)

        cobaltShader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        cobaltShader.setFloatUniform("uMetalMode", MetalFinish.KLEIN_COBALT.modeValue)
        cobaltShader.setFloatUniform("uLightOffset", 0.28f + clampedTiltX * 0.30f)
        cobaltShader.setFloatUniform("uTilt", clampedTiltX, clampedTiltY)

        orangeShader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        orangeShader.setFloatUniform("uMetalMode", MetalFinish.ELECTRIC_ORANGE.modeValue)
        orangeShader.setFloatUniform("uLightOffset", 0.25f + clampedTiltX * 0.25f)
        orangeShader.setFloatUniform("uTilt", clampedTiltX, clampedTiltY)

        val lift = 1f - pressProgress * 0.65f
        val bodyLeft = 8.dp.toPx()
        val bodyW = size.width - 16.dp.toPx()
        val bodyTop = 16.dp.toPx()
        val bodyH = size.height - 26.dp.toPx()

        // 1. 柔和日光桌面投影
        drawRoundRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF8C7254).copy(alpha = 0.36f * lift),
                    Color(0xFFB58C63).copy(alpha = 0.14f * lift),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.54f, bodyTop + bodyH + 4.dp.toPx() * lift),
                radius = bodyW * 0.62f,
            ),
            topLeft = Offset(bodyLeft + 4.dp.toPx() * lift, bodyTop + 8.dp.toPx() * lift),
            size = Size(bodyW + 2.dp.toPx(), bodyH + 4.dp.toPx()),
            cornerRadius = CornerRadius(16.dp.toPx()),
        )
        // 2. 机身紧贴接触投影
        drawRoundRect(
            color = Color(0xFF1E3A8A).copy(alpha = 0.26f - pressProgress * 0.08f),
            topLeft = Offset(bodyLeft + 1.dp.toPx(), bodyTop + 4.dp.toPx() * lift),
            size = Size(bodyW - 2.dp.toPx(), bodyH),
            cornerRadius = CornerRadius(13.dp.toPx()),
        )

        // 右上电光爱马仕橙立体实体快门钮（带奶油白底座颈环）
        val shutterX = size.width - 36.dp.toPx()
        val shutterDrop = pressProgress * 2.dp.toPx()
        drawRoundRect(
            brush = creamBrush,
            topLeft = Offset(shutterX - 2.dp.toPx(), 12.dp.toPx()),
            size = Size(20.dp.toPx(), 6.dp.toPx()),
            cornerRadius = CornerRadius(2.5.dp.toPx()),
        )
        drawRoundRect(
            brush = orangeBrush,
            topLeft = Offset(shutterX, 6.5.dp.toPx() + shutterDrop),
            size = Size(16.dp.toPx(), 7.5.dp.toPx()),
            cornerRadius = CornerRadius(3.5.dp.toPx()),
        )
        drawLine(
            color = Color.White.copy(alpha = 0.85f),
            start = Offset(shutterX + 2.5.dp.toPx(), 7.8.dp.toPx() + shutterDrop),
            end = Offset(shutterX + 13.5.dp.toPx(), 7.8.dp.toPx() + shutterDrop),
            strokeWidth = 1.dp.toPx(),
        )

        // 顶部奶油白 AGSL 拉丝阳极氧化机顶盖
        drawRoundRect(
            brush = creamBrush,
            topLeft = Offset(bodyLeft, bodyTop),
            size = Size(bodyW, 22.dp.toPx()),
            cornerRadius = CornerRadius(12.dp.toPx()),
        )
        drawLine(
            color = Color.White.copy(alpha = 0.88f),
            start = Offset(bodyLeft + 10.dp.toPx(), bodyTop + 1.2.dp.toPx()),
            end = Offset(bodyLeft + bodyW - 10.dp.toPx(), bodyTop + 1.2.dp.toPx()),
            strokeWidth = 1.3.dp.toPx(),
        )

        // 机身下段克莱因钴蓝 (#2563EB) 彩色机身
        drawRoundRect(
            brush = cobaltBrush,
            topLeft = Offset(bodyLeft, bodyTop + 15.dp.toPx()),
            size = Size(bodyW, bodyH - 15.dp.toPx()),
            cornerRadius = CornerRadius(12.dp.toPx()),
        )
        // 奶油顶盖与钴蓝机身交界精致腰线
        drawLine(
            color = Color.White.copy(alpha = 0.55f),
            start = Offset(bodyLeft + 1.5.dp.toPx(), bodyTop + 15.dp.toPx()),
            end = Offset(bodyLeft + bodyW - 1.5.dp.toPx(), bodyTop + 15.dp.toPx()),
            strokeWidth = 1.2.dp.toPx(),
        )

        // 左上向日葵明黄取景小窗 + 电光橙测距点
        drawRoundRect(
            color = LifeColors.SunflowerBright,
            topLeft = Offset(bodyLeft + 11.dp.toPx(), bodyTop + 3.5.dp.toPx()),
            size = Size(18.dp.toPx(), 9.5.dp.toPx()),
            cornerRadius = CornerRadius(3.dp.toPx()),
        )
        drawRoundRect(
            color = LifeColors.SunflowerDeep.copy(alpha = 0.65f),
            topLeft = Offset(bodyLeft + 11.dp.toPx(), bodyTop + 3.5.dp.toPx()),
            size = Size(18.dp.toPx(), 9.5.dp.toPx()),
            cornerRadius = CornerRadius(3.dp.toPx()),
            style = Stroke(width = 0.9.dp.toPx()),
        )
        drawLine(
            color = Color.White.copy(alpha = 0.78f),
            start = Offset(bodyLeft + 13.5.dp.toPx(), bodyTop + 5.8.dp.toPx()),
            end = Offset(bodyLeft + 21.dp.toPx(), bodyTop + 5.8.dp.toPx()),
            strokeWidth = 1.3.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = LifeColors.ElectricOrange,
            radius = 2.4.dp.toPx(),
            center = Offset(bodyLeft + 34.5.dp.toPx(), bodyTop + 8.3.dp.toPx()),
        )

        // 中央 3D 精密车削镜头筒 + 深邃玻璃与绚丽青紫蓝多层光学镀膜反光
        val lensCenter = Offset(size.width * 0.54f, size.height * 0.59f)
        val outerR = 25.dp.toPx()

        // 镜头筒投射在钴蓝机身下的柔和环状阴影
        drawCircle(
            color = Color(0xFF102A70).copy(alpha = 0.42f),
            radius = outerR + 3.dp.toPx(),
            center = lensCenter + Offset(1.5.dp.toPx(), 3.dp.toPx()),
        )
        // 外层奶油白阳极氧化镜筒
        drawCircle(
            brush = creamBrush,
            radius = outerR,
            center = lensCenter,
        )
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(Color.White, Color(0xFFD6CEC2), Color(0xFFF6F1E9)),
                start = lensCenter - Offset(outerR, outerR),
                end = lensCenter + Offset(outerR, outerR),
            ),
            radius = outerR,
            center = lensCenter,
            style = Stroke(width = 1.6.dp.toPx()),
        )

        // 内阶消光环 + 电光橙精密对焦细圈
        drawCircle(
            color = Color(0xFF151C2C),
            radius = outerR * 0.85f,
            center = lensCenter,
        )
        drawCircle(
            color = LifeColors.SunflowerBright,
            radius = outerR * 0.79f,
            center = lensCenter,
            style = Stroke(width = 1.8.dp.toPx()),
        )

        // 深邃多层光学镀膜镜片（青紫蓝反光随陀螺仪微移）
        val coatShift = Offset(clampedTiltX * 4.5.dp.toPx(), clampedTiltY * 4.5.dp.toPx())
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF1E56A0), // 钴青光学镀膜中心
                    Color(0xFF2B2168), // 紫罗兰镀膜过渡
                    Color(0xFF0C1226),
                    Color(0xFF060912),
                ),
                center = lensCenter - Offset(4.dp.toPx(), 4.dp.toPx()) + coatShift * 0.6f,
                radius = outerR * 0.72f,
            ),
            radius = outerR * 0.72f,
            center = lensCenter,
        )
        // 紫罗兰副反光弧斑
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFA855F7).copy(alpha = 0.55f), Color.Transparent),
                center = lensCenter + Offset(5.dp.toPx(), 5.dp.toPx()) - coatShift * 0.5f,
                radius = 7.5.dp.toPx(),
            ),
            radius = 7.5.dp.toPx(),
            center = lensCenter + Offset(5.dp.toPx(), 5.dp.toPx()) - coatShift * 0.5f,
        )
        // 青蓝镀膜主高光弧斑
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF38BDF8).copy(alpha = 0.68f), Color.Transparent),
                center = lensCenter - Offset(6.dp.toPx(), 6.dp.toPx()) + coatShift * 0.4f,
                radius = 6.8.dp.toPx(),
            ),
            radius = 6.8.dp.toPx(),
            center = lensCenter - Offset(6.dp.toPx(), 6.dp.toPx()) + coatShift * 0.4f,
        )
        // 镜片锐利阳光高光点
        drawCircle(
            color = Color.White.copy(alpha = 0.94f),
            radius = 2.8.dp.toPx(),
            center = lensCenter - Offset(6.5.dp.toPx(), 6.5.dp.toPx()) + coatShift * 0.3f,
        )
        drawCircle(
            color = Color(0xFF7DD3FC).copy(alpha = 0.85f),
            radius = 1.3.dp.toPx(),
            center = lensCenter - Offset(2.5.dp.toPx(), 8.5.dp.toPx()) + coatShift * 0.3f,
        )

        // 机身外沿清透轮廓描边
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.82f),
                    Color(0xFF93C5FD).copy(alpha = 0.40f),
                    Color(0xFF1D4ED8).copy(alpha = 0.65f),
                ),
                start = Offset(bodyLeft, bodyTop),
                end = Offset(bodyLeft + bodyW, bodyTop + bodyH),
            ),
            topLeft = Offset(bodyLeft, bodyTop),
            size = Size(bodyW, bodyH),
            cornerRadius = CornerRadius(12.dp.toPx()),
            style = Stroke(width = 1.1.dp.toPx()),
        )
    }
}

@Composable
private fun AstrolabeWatchMiniature(
    pressProgress: Float,
    tiltX: Float,
    tiltY: Float,
) {
    val goldShader = remember { BrushedMetalShader.createRuntimeShader() }
    val goldBrush = remember(goldShader) { ShaderBrush(goldShader) }

    // 星盘指针微弱呼吸摆动
    val infinite = rememberInfiniteTransition(label = "watch_breath")
    val handBreath by infinite.animateFloat(
        initialValue = -0.09f,
        targetValue = 0.09f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "hand_breath",
    )

    Canvas(modifier = Modifier.size(width = 76.dp, height = 70.dp)) {
        val clampedTiltX = tiltX.coerceIn(-1f, 1f)
        val clampedTiltY = tiltY.coerceIn(-1f, 1f)
        goldShader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        goldShader.setFloatUniform("uMetalMode", MetalFinish.SUNFLOWER_GOLD.modeValue)
        goldShader.setFloatUniform("uLightOffset", 0.25f + clampedTiltX * 0.35f)
        goldShader.setFloatUniform("uTilt", clampedTiltX, clampedTiltY)

        val cx = size.width * 0.5f
        val cy = size.height * 0.58f
        val radius = 25.dp.toPx()
        val lift = 1f - pressProgress * 0.65f

        // 1. 柔和暖日光桌面投影
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF9E7B56).copy(alpha = 0.34f * lift),
                    Color(0xFFB58C63).copy(alpha = 0.12f * lift),
                    Color.Transparent,
                ),
                center = Offset(cx + 3.dp.toPx() * lift, cy + 7.dp.toPx() * lift),
                radius = radius * 1.24f,
            ),
            radius = radius * 1.24f,
            center = Offset(cx + 3.dp.toPx() * lift, cy + 7.dp.toPx() * lift),
        )
        // 2. 紧贴表背柔和接触影
        drawCircle(
            color = Color(0xFFB45309).copy(alpha = 0.25f - pressProgress * 0.08f),
            radius = radius,
            center = Offset(cx, cy + 3.5.dp.toPx() * lift),
        )

        // 顶部向日葵明黄立体表耳提环 + 滚花表冠
        drawCircle(
            brush = goldBrush,
            radius = 7.dp.toPx(),
            center = Offset(cx, cy - radius - 5.5.dp.toPx()),
            style = Stroke(width = 2.dp.toPx()),
        )
        drawRoundRect(
            brush = goldBrush,
            topLeft = Offset(cx - 5.dp.toPx(), cy - radius - 6.5.dp.toPx()),
            size = Size(10.dp.toPx(), 8.dp.toPx()),
            cornerRadius = CornerRadius(3.dp.toPx()),
        )
        drawLine(
            color = Color.White.copy(alpha = 0.85f),
            start = Offset(cx - 3.5.dp.toPx(), cy - radius - 5.2.dp.toPx()),
            end = Offset(cx + 3.5.dp.toPx(), cy - radius - 5.2.dp.toPx()),
            strokeWidth = 1.dp.toPx(),
        )

        // AGSL 向日葵明黄 (#FFB703) 立体车削表圈
        drawCircle(
            brush = goldBrush,
            radius = radius,
            center = Offset(cx, cy),
        )
        // 表圈外沿阳光高光描边
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(Color.White.copy(alpha = 0.9f), LifeColors.SunflowerYellow, LifeColors.SunflowerDeep),
                start = Offset(cx - radius, cy - radius),
                end = Offset(cx + radius, cy + radius),
            ),
            radius = radius,
            center = Offset(cx, cy),
            style = Stroke(width = 1.6.dp.toPx()),
        )

        // 奶白撞色星盘表盘底面
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFFDF8), Color(0xFFFFF5E6), Color(0xFFF6E8D5)),
                center = Offset(cx - 3.dp.toPx(), cy - 3.dp.toPx()),
                radius = radius * 0.81f,
            ),
            radius = radius * 0.81f,
            center = Offset(cx, cy),
        )

        // 珊瑚粉 + 钴蓝撞色星盘刻度
        for (i in 0 until 24) {
            val a = i * (2.0 * PI / 24.0)
            val isMajor = i % 2 == 0
            val rInner = if (isMajor) radius * 0.62f else radius * 0.70f
            val rOuter = radius * 0.77f
            val p1 = Offset(cx + (cos(a) * rInner).toFloat(), cy + (sin(a) * rInner).toFloat())
            val p2 = Offset(cx + (cos(a) * rOuter).toFloat(), cy + (sin(a) * rOuter).toFloat())
            drawLine(
                color = when {
                    i % 6 == 0 -> LifeColors.CoralCandy
                    isMajor -> LifeColors.KleinBlue
                    else -> LifeColors.InkMuted.copy(alpha = 0.45f)
                },
                start = p1,
                end = p2,
                strokeWidth = if (isMajor) 1.3.dp.toPx() else 0.7.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }

        // 珊瑚粉偏心星盘轨道环
        drawCircle(
            color = LifeColors.CoralCandy.copy(alpha = 0.65f),
            radius = radius * 0.42f,
            center = Offset(cx + 1.5.dp.toPx(), cy - 1.5.dp.toPx()),
            style = Stroke(width = 1.1.dp.toPx()),
        )

        // 钴蓝时针与电光橙呼吸分针
        val hourAngle = -PI * 0.72 + handBreath * 0.35
        val minuteAngle = -PI * 0.18 + handBreath
        drawLine(
            color = LifeColors.KleinBlue,
            start = Offset(cx, cy),
            end = Offset(
                cx + (cos(hourAngle) * radius * 0.40f).toFloat(),
                cy + (sin(hourAngle) * radius * 0.40f).toFloat(),
            ),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawLine(
            color = LifeColors.ElectricOrange,
            start = Offset(cx, cy),
            end = Offset(
                cx + (cos(minuteAngle) * radius * 0.58f).toFloat(),
                cy + (sin(minuteAngle) * radius * 0.58f).toFloat(),
            ),
            strokeWidth = 1.4.dp.toPx(),
            cap = StrokeCap.Round,
        )

        // 中央撞色星轴
        drawCircle(color = LifeColors.KleinBlue, radius = 2.8.dp.toPx(), center = Offset(cx, cy))
        drawCircle(color = Color.White, radius = 1.1.dp.toPx(), center = Offset(cx, cy))

        // 表镜斜向阳光反光
        drawArc(
            color = Color.White.copy(alpha = 0.55f),
            startAngle = 205f + clampedTiltX * 16f,
            sweepAngle = 55f,
            useCenter = false,
            topLeft = Offset(cx - radius * 0.75f, cy - radius * 0.75f),
            size = Size(radius * 1.50f, radius * 1.50f),
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}
