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
            color = if (primary) LifeColors.WarmIvory.copy(alpha = 0.92f) else LifeColors.WarmIvoryMuted.copy(alpha = 0.85f),
            fontFamily = FontFamily.Serif,
            fontWeight = if (primary) FontWeight.Medium else FontWeight.Normal,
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
    val brassShader = remember { BrushedMetalShader.createRuntimeShader() }
    val brassBrush = remember(brassShader) { ShaderBrush(brassShader) }

    Canvas(modifier = Modifier.size(width = 86.dp, height = 70.dp)) {
        val clampedTiltX = tiltX.coerceIn(-1f, 1f)
        val clampedTiltY = tiltY.coerceIn(-1f, 1f)
        brassShader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        brassShader.setFloatUniform("uMetalMode", MetalFinish.ANTIQUE_BRASS.modeValue)
        brassShader.setFloatUniform("uLightOffset", 0.15f + clampedTiltX * 0.2f)
        brassShader.setFloatUniform("uTilt", clampedTiltX, clampedTiltY)

        val lift = 1f - pressProgress * 0.65f
        val boxLeft = 7.dp.toPx()
        val boxTop = 10.dp.toPx()
        val boxW = size.width - 14.dp.toPx()
        val boxH = size.height - 20.dp.toPx()
        val corner = CornerRadius(9.dp.toPx())

        // 1. 方向性柔和桌面投影（背离左上角钨丝台灯）
        drawRoundRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.Black.copy(alpha = 0.56f * lift),
                    Color.Black.copy(alpha = 0.18f * lift),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.54f, boxTop + boxH + 3.dp.toPx() * lift),
                radius = boxW * 0.68f,
            ),
            topLeft = Offset(boxLeft + 3.dp.toPx() * lift, boxTop + 6.dp.toPx() * lift),
            size = Size(boxW + 2.dp.toPx(), boxH + 4.dp.toPx()),
            cornerRadius = CornerRadius(12.dp.toPx()),
        )
        // 2. 紧贴底部的环境光遮蔽（Ambient Occlusion）
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.72f - pressProgress * 0.15f),
            topLeft = Offset(boxLeft + 1.dp.toPx(), boxTop + 3.dp.toPx() * lift),
            size = Size(boxW - 2.dp.toPx(), boxH),
            cornerRadius = corner,
        )

        // 深胡桃木盒体主面
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF5A3B26), Color(0xFF342014), Color(0xFF1A0F09)),
                start = Offset(boxLeft, boxTop),
                end = Offset(boxLeft + boxW, boxTop + boxH),
            ),
            topLeft = Offset(boxLeft, boxTop),
            size = Size(boxW, boxH),
            cornerRadius = corner,
        )

        // 盒盖斜切倒角顶面（受左上暖光照亮）
        val inset = 3.5.dp.toPx()
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF6B472E).copy(alpha = 0.65f), Color(0xFF2B1A10).copy(alpha = 0.3f))
            ),
            topLeft = Offset(boxLeft + inset, boxTop + 2.dp.toPx()),
            size = Size(boxW - inset * 2f, boxH * 0.44f),
            cornerRadius = CornerRadius(6.dp.toPx()),
        )

        // 细微胡桃木纹线条
        for (i in 1..3) {
            val y = boxTop + boxH * (0.22f * i)
            drawLine(
                color = Color(0xFF140B06).copy(alpha = 0.28f),
                start = Offset(boxLeft + 6.dp.toPx(), y),
                end = Offset(boxLeft + boxW - 6.dp.toPx(), y + 1.dp.toPx()),
                strokeWidth = 0.8.dp.toPx(),
            )
        }

        // 盒盖闭合缝隙 + 缝隙下沿微反光
        val seamY = boxTop + boxH * 0.56f
        drawLine(
            color = Color(0xFF0A0604),
            start = Offset(boxLeft + 1.dp.toPx(), seamY),
            end = Offset(boxLeft + boxW - 1.dp.toPx(), seamY),
            strokeWidth = 1.8.dp.toPx(),
        )
        drawLine(
            color = Color(0xFF7D583C).copy(alpha = 0.35f),
            start = Offset(boxLeft + 3.dp.toPx(), seamY + 1.5.dp.toPx()),
            end = Offset(boxLeft + boxW - 3.dp.toPx(), seamY + 1.5.dp.toPx()),
            strokeWidth = 0.8.dp.toPx(),
        )

        // 顶部左右黄铜铰链暗钉
        val pinW = 7.dp.toPx()
        val pinH = 2.6.dp.toPx()
        drawRoundRect(
            brush = brassBrush,
            topLeft = Offset(boxLeft + 11.dp.toPx(), boxTop - 0.8.dp.toPx()),
            size = Size(pinW, pinH),
            cornerRadius = CornerRadius(1.2.dp.toPx()),
        )
        drawRoundRect(
            brush = brassBrush,
            topLeft = Offset(boxLeft + boxW - 11.dp.toPx() - pinW, boxTop - 0.8.dp.toPx()),
            size = Size(pinW, pinH),
            cornerRadius = CornerRadius(1.2.dp.toPx()),
        )

        // AGSL 立体古董黄铜搭扣 + 接触影 + 倒角高光
        val claspW = 17.dp.toPx()
        val claspH = 13.dp.toPx()
        val claspX = (size.width - claspW) / 2f
        val claspY = seamY - claspH * 0.48f
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.55f),
            topLeft = Offset(claspX + 1.dp.toPx(), claspY + 2.dp.toPx()),
            size = Size(claspW, claspH),
            cornerRadius = CornerRadius(3.dp.toPx()),
        )
        drawRoundRect(
            brush = brassBrush,
            topLeft = Offset(claspX, claspY),
            size = Size(claspW, claspH),
            cornerRadius = CornerRadius(3.dp.toPx()),
        )
        // 搭扣锁孔槽与上沿高光
        drawLine(
            color = Color(0xFFF6DFAB).copy(alpha = 0.82f),
            start = Offset(claspX + 2.dp.toPx(), claspY + 1.2.dp.toPx()),
            end = Offset(claspX + claspW - 2.dp.toPx(), claspY + 1.2.dp.toPx()),
            strokeWidth = 1.dp.toPx(),
        )
        drawCircle(
            color = Color(0xFF2B1C08),
            radius = 1.6.dp.toPx(),
            center = Offset(claspX + claspW / 2f, claspY + claspH * 0.58f),
        )

        // 外沿斜切高光描边
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF9E7452).copy(alpha = 0.65f),
                    Color(0xFF3E2618).copy(alpha = 0.35f),
                    Color(0xFF0E0805).copy(alpha = 0.7f),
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
    val titaniumShader = remember { BrushedMetalShader.createRuntimeShader() }
    val titaniumBrush = remember(titaniumShader) { ShaderBrush(titaniumShader) }
    val brassShader = remember { BrushedMetalShader.createRuntimeShader() }
    val brassBrush = remember(brassShader) { ShaderBrush(brassShader) }

    Canvas(modifier = Modifier.size(width = 132.dp, height = 90.dp)) {
        val clampedTiltX = tiltX.coerceIn(-1f, 1f)
        val clampedTiltY = tiltY.coerceIn(-1f, 1f)

        titaniumShader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        titaniumShader.setFloatUniform("uMetalMode", MetalFinish.GUNMETAL_TITANIUM.modeValue)
        titaniumShader.setFloatUniform("uLightOffset", 0.22f + clampedTiltX * 0.35f)
        titaniumShader.setFloatUniform("uTilt", clampedTiltX, clampedTiltY)

        brassShader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        brassShader.setFloatUniform("uMetalMode", MetalFinish.ANTIQUE_BRASS.modeValue)
        brassShader.setFloatUniform("uLightOffset", 0.3f + clampedTiltX * 0.25f)
        brassShader.setFloatUniform("uTilt", clampedTiltX, clampedTiltY)

        val lift = 1f - pressProgress * 0.65f
        val bodyLeft = 8.dp.toPx()
        val bodyW = size.width - 16.dp.toPx()
        val bodyTop = 16.dp.toPx()
        val bodyH = size.height - 26.dp.toPx()

        // 1. 柔和方向性桌面投影
        drawRoundRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.Black.copy(alpha = 0.64f * lift),
                    Color.Black.copy(alpha = 0.22f * lift),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.54f, bodyTop + bodyH + 4.dp.toPx() * lift),
                radius = bodyW * 0.62f,
            ),
            topLeft = Offset(bodyLeft + 4.dp.toPx() * lift, bodyTop + 8.dp.toPx() * lift),
            size = Size(bodyW + 2.dp.toPx(), bodyH + 4.dp.toPx()),
            cornerRadius = CornerRadius(16.dp.toPx()),
        )
        // 2. 机身紧贴接触投影（AO）
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.78f - pressProgress * 0.16f),
            topLeft = Offset(bodyLeft + 1.dp.toPx(), bodyTop + 4.dp.toPx() * lift),
            size = Size(bodyW - 2.dp.toPx(), bodyH),
            cornerRadius = CornerRadius(12.dp.toPx()),
        )

        // 右上实体黄铜快门钮（带底座颈环与顶面高光）
        val shutterX = size.width - 36.dp.toPx()
        val shutterDrop = pressProgress * 2.dp.toPx()
        drawRoundRect(
            brush = titaniumBrush,
            topLeft = Offset(shutterX - 2.dp.toPx(), 12.dp.toPx()),
            size = Size(20.dp.toPx(), 6.dp.toPx()),
            cornerRadius = CornerRadius(2.dp.toPx()),
        )
        drawRoundRect(
            brush = brassBrush,
            topLeft = Offset(shutterX, 7.dp.toPx() + shutterDrop),
            size = Size(16.dp.toPx(), 7.dp.toPx()),
            cornerRadius = CornerRadius(3.dp.toPx()),
        )
        drawLine(
            color = Color(0xFFFFECC0).copy(alpha = 0.85f),
            start = Offset(shutterX + 2.5.dp.toPx(), 8.dp.toPx() + shutterDrop),
            end = Offset(shutterX + 13.5.dp.toPx(), 8.dp.toPx() + shutterDrop),
            strokeWidth = 1.dp.toPx(),
        )

        // 顶部 AGSL 拉丝枪灰钛金机顶盖
        drawRoundRect(
            brush = titaniumBrush,
            topLeft = Offset(bodyLeft, bodyTop),
            size = Size(bodyW, 22.dp.toPx()),
            cornerRadius = CornerRadius(11.dp.toPx()),
        )
        // 机顶盖上沿车削倒角高光
        drawLine(
            color = Color(0xFFBBC2CF).copy(alpha = 0.58f),
            start = Offset(bodyLeft + 10.dp.toPx(), bodyTop + 1.2.dp.toPx()),
            end = Offset(bodyLeft + bodyW - 10.dp.toPx(), bodyTop + 1.2.dp.toPx()),
            strokeWidth = 1.2.dp.toPx(),
        )

        // 机身下段曜石荔枝纹饰皮
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF23252B), Color(0xFF121317), Color(0xFF0B0C0E))
            ),
            topLeft = Offset(bodyLeft, bodyTop + 14.dp.toPx()),
            size = Size(bodyW, bodyH - 14.dp.toPx()),
            cornerRadius = CornerRadius(11.dp.toPx()),
        )
        // 钛金顶盖与饰皮交界金属腰线
        drawLine(
            color = Color(0xFF5D6370).copy(alpha = 0.65f),
            start = Offset(bodyLeft + 1.dp.toPx(), bodyTop + 14.dp.toPx()),
            end = Offset(bodyLeft + bodyW - 1.dp.toPx(), bodyTop + 14.dp.toPx()),
            strokeWidth = 1.dp.toPx(),
        )

        // 左上旁轴光学取景窗 + 琥珀测距点
        drawRoundRect(
            color = Color(0xFF07090D),
            topLeft = Offset(bodyLeft + 12.dp.toPx(), bodyTop + 4.dp.toPx()),
            size = Size(17.dp.toPx(), 9.dp.toPx()),
            cornerRadius = CornerRadius(2.5.dp.toPx()),
        )
        drawRoundRect(
            color = Color(0xFF6B7790).copy(alpha = 0.5f),
            topLeft = Offset(bodyLeft + 12.dp.toPx(), bodyTop + 4.dp.toPx()),
            size = Size(17.dp.toPx(), 9.dp.toPx()),
            cornerRadius = CornerRadius(2.5.dp.toPx()),
            style = Stroke(width = 0.8.dp.toPx()),
        )
        // 取景窗微弱蓝紫镀膜反光
        drawLine(
            color = Color(0xFF7B9BFF).copy(alpha = 0.45f),
            start = Offset(bodyLeft + 14.dp.toPx(), bodyTop + 6.dp.toPx()),
            end = Offset(bodyLeft + 21.dp.toPx(), bodyTop + 6.dp.toPx()),
            strokeWidth = 1.2.dp.toPx(),
            cap = StrokeCap.Round,
        )
        // 经典琥珀红点标识
        drawCircle(
            color = LifeColors.AmberWheel,
            radius = 2.2.dp.toPx(),
            center = Offset(bodyLeft + 34.dp.toPx(), bodyTop + 8.5.dp.toPx()),
        )

        // 中央 3D 精密车削镜头筒 + 多层蓝紫光学镀膜镜片
        val lensCenter = Offset(size.width * 0.54f, size.height * 0.59f)
        val outerR = 25.dp.toPx()

        // 镜头筒投射在机身饰皮上的环状阴影
        drawCircle(
            color = Color.Black.copy(alpha = 0.74f),
            radius = outerR + 3.dp.toPx(),
            center = lensCenter + Offset(1.5.dp.toPx(), 3.5.dp.toPx()),
        )
        // 外层 AGSL 拉丝钛金镜筒
        drawCircle(
            brush = titaniumBrush,
            radius = outerR,
            center = lensCenter,
        )
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFFA7B0BF), Color(0xFF22252C), Color(0xFF5D6370)),
                start = lensCenter - Offset(outerR, outerR),
                end = lensCenter + Offset(outerR, outerR),
            ),
            radius = outerR,
            center = lensCenter,
            style = Stroke(width = 1.5.dp.toPx()),
        )

        // 内阶暗色消光环
        drawCircle(
            color = Color(0xFF101216),
            radius = outerR * 0.86f,
            center = lensCenter,
        )
        // 精密车削黄铜对焦环
        drawCircle(
            brush = brassBrush,
            radius = outerR * 0.80f,
            center = lensCenter,
            style = Stroke(width = 2.dp.toPx()),
        )

        // 深邃多层光学镀膜镜片（蓝紫反光随陀螺仪微移）
        val coatShift = Offset(clampedTiltX * 4.5.dp.toPx(), clampedTiltY * 4.5.dp.toPx())
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF263B6E), // 蓝宝石镀膜中心
                    Color(0xFF181430), // 紫罗兰镀膜过渡
                    Color(0xFF07080D),
                    Color(0xFF040507),
                ),
                center = lensCenter - Offset(4.dp.toPx(), 4.dp.toPx()) + coatShift * 0.6f,
                radius = outerR * 0.72f,
            ),
            radius = outerR * 0.72f,
            center = lensCenter,
        )
        // 蓝紫镀膜副反光弧斑（与主高光对称）
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF8C6BFF).copy(alpha = 0.42f), Color.Transparent),
                center = lensCenter + Offset(5.dp.toPx(), 5.dp.toPx()) - coatShift * 0.5f,
                radius = 7.dp.toPx(),
            ),
            radius = 7.dp.toPx(),
            center = lensCenter + Offset(5.dp.toPx(), 5.dp.toPx()) - coatShift * 0.5f,
        )
        // 钴蓝镀膜主高光弧斑
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF6FB2FF).copy(alpha = 0.55f), Color.Transparent),
                center = lensCenter - Offset(6.dp.toPx(), 6.dp.toPx()) + coatShift * 0.4f,
                radius = 6.5.dp.toPx(),
            ),
            radius = 6.5.dp.toPx(),
            center = lensCenter - Offset(6.dp.toPx(), 6.dp.toPx()) + coatShift * 0.4f,
        )
        // 镜片锐利钨丝高光点
        drawCircle(
            color = Color(0xFFF3ECDD).copy(alpha = 0.88f),
            radius = 2.6.dp.toPx(),
            center = lensCenter - Offset(6.5.dp.toPx(), 6.5.dp.toPx()) + coatShift * 0.3f,
        )
        drawCircle(
            color = Color(0xFFA9C8FF).copy(alpha = 0.7f),
            radius = 1.2.dp.toPx(),
            center = lensCenter - Offset(2.5.dp.toPx(), 8.5.dp.toPx()) + coatShift * 0.3f,
        )

        // 机身外沿统一轮廓高光
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF7B8290).copy(alpha = 0.45f),
                    Color(0xFF282B33).copy(alpha = 0.35f),
                    Color(0xFF08090B).copy(alpha = 0.75f),
                ),
                start = Offset(bodyLeft, bodyTop),
                end = Offset(bodyLeft + bodyW, bodyTop + bodyH),
            ),
            topLeft = Offset(bodyLeft, bodyTop),
            size = Size(bodyW, bodyH),
            cornerRadius = CornerRadius(11.dp.toPx()),
            style = Stroke(width = 1.dp.toPx()),
        )
    }
}

@Composable
private fun AstrolabeWatchMiniature(
    pressProgress: Float,
    tiltX: Float,
    tiltY: Float,
) {
    val brassShader = remember { BrushedMetalShader.createRuntimeShader() }
    val brassBrush = remember(brassShader) { ShaderBrush(brassShader) }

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
        brassShader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        brassShader.setFloatUniform("uMetalMode", MetalFinish.ANTIQUE_BRASS.modeValue)
        brassShader.setFloatUniform("uLightOffset", 0.25f + clampedTiltX * 0.35f)
        brassShader.setFloatUniform("uTilt", clampedTiltX, clampedTiltY)

        val cx = size.width * 0.5f
        val cy = size.height * 0.58f
        val radius = 25.dp.toPx()
        val lift = 1f - pressProgress * 0.65f

        // 1. 柔和方向性投影
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.Black.copy(alpha = 0.58f * lift),
                    Color.Black.copy(alpha = 0.18f * lift),
                    Color.Transparent,
                ),
                center = Offset(cx + 3.dp.toPx() * lift, cy + 7.dp.toPx() * lift),
                radius = radius * 1.24f,
            ),
            radius = radius * 1.24f,
            center = Offset(cx + 3.dp.toPx() * lift, cy + 7.dp.toPx() * lift),
        )
        // 2. 紧贴表背环境光遮蔽（AO）
        drawCircle(
            color = Color.Black.copy(alpha = 0.72f - pressProgress * 0.14f),
            radius = radius,
            center = Offset(cx, cy + 3.5.dp.toPx() * lift),
        )

        // 顶部黄铜表耳提环（bow）+ 滚花表冠（crown）
        drawCircle(
            brush = brassBrush,
            radius = 7.dp.toPx(),
            center = Offset(cx, cy - radius - 5.5.dp.toPx()),
            style = Stroke(width = 1.8.dp.toPx()),
        )
        drawRoundRect(
            brush = brassBrush,
            topLeft = Offset(cx - 5.dp.toPx(), cy - radius - 6.5.dp.toPx()),
            size = Size(10.dp.toPx(), 8.dp.toPx()),
            cornerRadius = CornerRadius(2.5.dp.toPx()),
        )
        drawLine(
            color = Color(0xFFFFECC0).copy(alpha = 0.78f),
            start = Offset(cx - 3.5.dp.toPx(), cy - radius - 5.5.dp.toPx()),
            end = Offset(cx + 3.5.dp.toPx(), cy - radius - 5.5.dp.toPx()),
            strokeWidth = 0.9.dp.toPx(),
        )

        // AGSL 立体车削古董黄铜表圈
        drawCircle(
            brush = brassBrush,
            radius = radius,
            center = Offset(cx, cy),
        )
        // 表圈外沿倒角高光
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFFFFEAB7), Color(0xFF8C682B), Color(0xFF473010)),
                start = Offset(cx - radius, cy - radius),
                end = Offset(cx + radius, cy + radius),
            ),
            radius = radius,
            center = Offset(cx, cy),
            style = Stroke(width = 1.6.dp.toPx()),
        )
        // 内表圈暗槽
        drawCircle(
            color = Color(0xFF2B1C09),
            radius = radius * 0.85f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.2.dp.toPx()),
        )

        // 深夜珐琅表盘底面
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF1E1A26), Color(0xFF100E15), Color(0xFF09070C)),
                center = Offset(cx - 3.dp.toPx(), cy - 3.dp.toPx()),
                radius = radius * 0.82f,
            ),
            radius = radius * 0.82f,
            center = Offset(cx, cy),
        )

        // 精细 24 分度刻度盘
        for (i in 0 until 24) {
            val a = i * (2.0 * PI / 24.0)
            val isMajor = i % 2 == 0
            val rInner = if (isMajor) radius * 0.62f else radius * 0.70f
            val rOuter = radius * 0.78f
            val p1 = Offset(cx + (cos(a) * rInner).toFloat(), cy + (sin(a) * rInner).toFloat())
            val p2 = Offset(cx + (cos(a) * rOuter).toFloat(), cy + (sin(a) * rOuter).toFloat())
            drawLine(
                color = if (isMajor) LifeColors.BrassBright else LifeColors.BrassMid.copy(alpha = 0.55f),
                start = p1,
                end = p2,
                strokeWidth = if (isMajor) 1.2.dp.toPx() else 0.7.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }

        // 星盘偏心轨道环
        drawCircle(
            color = LifeColors.BrassMid.copy(alpha = 0.52f),
            radius = radius * 0.44f,
            center = Offset(cx + 1.5.dp.toPx(), cy - 1.5.dp.toPx()),
            style = Stroke(width = 0.9.dp.toPx()),
        )

        // 微弱呼吸黄铜时针与分针
        val hourAngle = -PI * 0.72 + handBreath * 0.35
        val minuteAngle = -PI * 0.18 + handBreath
        drawLine(
            color = LifeColors.BrassBright,
            start = Offset(cx, cy),
            end = Offset(
                cx + (cos(hourAngle) * radius * 0.40f).toFloat(),
                cy + (sin(hourAngle) * radius * 0.40f).toFloat(),
            ),
            strokeWidth = 1.8.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawLine(
            color = Color(0xFFF5DFAA),
            start = Offset(cx, cy),
            end = Offset(
                cx + (cos(minuteAngle) * radius * 0.58f).toFloat(),
                cy + (sin(minuteAngle) * radius * 0.58f).toFloat(),
            ),
            strokeWidth = 1.2.dp.toPx(),
            cap = StrokeCap.Round,
        )

        // 中央星轴
        drawCircle(color = LifeColors.BrassBright, radius = 2.6.dp.toPx(), center = Offset(cx, cy))
        drawCircle(color = Color(0xFF2B1A08), radius = 1.dp.toPx(), center = Offset(cx, cy))

        // 表镜斜向微反光
        drawArc(
            color = Color.White.copy(alpha = 0.14f),
            startAngle = 205f + clampedTiltX * 16f,
            sweepAngle = 55f,
            useCenter = false,
            topLeft = Offset(cx - radius * 0.76f, cy - radius * 0.76f),
            size = Size(radius * 1.52f, radius * 1.52f),
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}
