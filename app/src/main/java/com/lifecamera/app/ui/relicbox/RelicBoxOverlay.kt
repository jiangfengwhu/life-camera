package com.lifecamera.app.ui.relicbox

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.data.UnlockedBadge
import com.lifecamera.app.shaders.MetalFinish
import com.lifecamera.app.shaders.brushedMetalBackground
import com.lifecamera.app.ui.components.MedallionCoin
import com.lifecamera.app.ui.theme.LifeColors
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.launch

/**
 * 博物馆画廊级极净暖白徽章匣（对标 Apple Fitness + Any Distance）：
 * - 彻底摒弃刺眼荧光青外框
 * - #FAF8F4 外框 + #FFFFFF 内展板 + 1dp #EAE6DE 极细边框 + 柔和暖影
 * - 顶栏左对齐 LXGWWenKai 22sp「徽章匣」+ 右侧深墨胶囊「合匣」
 * - 网格徽章槽为柔和暖灰微凹圆槽 (#F3F0EA)，全部徽章严格 1:1 正圆 PBR 实时高光
 * - 绝不暴露 `/100` 或总数文案
 */
@Composable
fun RelicBoxOverlay(
    openProgress: Float,
    unlockedBadges: List<UnlockedBadge>,
    catalogById: Map<String, MomentDefinition>,
    tactile: TactileEngine,
    tiltX: Float,
    tiltY: Float,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    val clamped = openProgress.coerceIn(0f, 1f)

    // 连续可逆 3D 机械开匣动效（零 fadeIn/fadeOut）
    val trayLift = ((clamped - 0.12f) / 0.88f).coerceIn(0f, 1f)
    val lidAngle = ((clamped - 0.15f) / 0.65f).coerceIn(0f, 1f) * -118f
    val latchOffset = (clamped / 0.28f).coerceIn(0f, 1f) * 16f

    var inspectingMoment by remember { mutableStateOf<MomentDefinition?>(null) }
    val inspectAnim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    val collectedMoments = remember(unlockedBadges, catalogById) {
        unlockedBadges.mapNotNull { catalogById[it.badgeId] }
    }

    fun dismissInspector() {
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.TICK)
        scope.launch {
            inspectAnim.animateTo(
                0f,
                spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMedium),
            )
            inspectingMoment = null
        }
    }

    // 优先处理赏析浮层返回，再处理徽章匣合匣返回
    BackHandler(enabled = clamped > 0.05f) {
        if (inspectingMoment != null) {
            dismissInspector()
        } else {
            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
            onClose()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures {
                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                    onClose()
                }
            }
            .graphicsLayer {
                cameraDistance = 16f * density
                val scale = 0.28f + 0.72f * clamped
                scaleX = scale
                scaleY = scale
                translationY = (1f - clamped) * size.height * 0.42f
                translationX = (1f - clamped) * -size.width * 0.28f
            }
            .background(LifeColors.PorcelainWhite.copy(alpha = 0.94f))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // 博物馆级极净暖白画廊托盘（#FAF8F4 外框 + #FFFFFF 内展板 + 1dp #EAE6DE 极细边框）
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 14.dp)
                .graphicsLayer {
                    translationY = (1f - trayLift) * 56f
                }
                .shadow(
                    elevation = 16.dp,
                    shape = RoundedCornerShape(26.dp),
                    ambientColor = LifeColors.WarmShadow.copy(alpha = 0.34f),
                    spotColor = LifeColors.WarmShadow.copy(alpha = 0.34f),
                )
                .clip(RoundedCornerShape(26.dp))
                .background(LifeColors.PorcelainWhite)
                .border(1.dp, LifeColors.StoneHairline, RoundedCornerShape(26.dp))
                .pointerInput(Unit) {
                    // 严格消费匣体内部空白点击，防止误触发合匣或穿透底层工作台
                    detectTapGestures { }
                }
                .padding(18.dp),
        ) {
            // 顶栏：左对齐 LXGWWenKai 22sp「徽章匣」+ 右侧极简深墨胶囊「合匣」
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
            ) {
                Column {
                    Text(
                        text = "徽章匣",
                        color = LifeColors.InkCharcoal,
                        fontFamily = LifeFonts.DisplaySerif,
                        fontWeight = FontWeight.Normal,
                        fontSize = 22.sp,
                        letterSpacing = 1.4.sp,
                    )
                    if (collectedMoments.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "已藏 ${collectedMoments.size} 枚",
                            color = LifeColors.InkMuted,
                            fontFamily = LifeFonts.TechMono,
                            fontWeight = FontWeight.Normal,
                            fontSize = 11.sp,
                            letterSpacing = 0.4.sp,
                        )
                    }
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(LifeColors.InkCharcoal)
                        .pointerInput(Unit) {
                            detectTapGestures {
                                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                onClose()
                            }
                        }
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "合匣",
                        color = Color.White,
                        fontFamily = LifeFonts.DisplaySerif,
                        fontWeight = FontWeight.Normal,
                        fontSize = 13.sp,
                        letterSpacing = 1.sp,
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 纯净画廊内展板 (#FFFFFF + 1dp #EAE6DE)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(LifeColors.PureGalleryWhite)
                    .border(1.dp, LifeColors.StoneHairline, RoundedCornerShape(20.dp)),
            ) {
                if (collectedMoments.isEmpty()) {
                    // 空态：精致极简的微凹印槽 + 轻柔提示「拍下你的第一个瞬间」
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(86.dp)
                                    .aspectRatio(1f)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.radialGradient(
                                            colors = listOf(Color(0xFFECE8DF), LifeColors.TrayRecess)
                                        )
                                    )
                                    .border(1.dp, LifeColors.StoneHairline, CircleShape),
                            ) {
                                Canvas(modifier = Modifier.size(34.dp)) {
                                    val c = LifeColors.InkMuted.copy(alpha = 0.42f)
                                    drawCircle(
                                        color = c,
                                        radius = size.minDimension * 0.44f,
                                        style = Stroke(width = 1.2.dp.toPx()),
                                    )
                                    drawCircle(
                                        color = LifeColors.ElectricOrange.copy(alpha = 0.55f),
                                        radius = 2.5.dp.toPx(),
                                        center = center,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(18.dp))
                            Text(
                                text = "拍下你的第一个瞬间",
                                color = LifeColors.InkMuted,
                                fontFamily = LifeFonts.DisplaySerif,
                                fontWeight = FontWeight.Normal,
                                fontSize = 15.sp,
                                letterSpacing = 1.0.sp,
                            )
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(18.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(collectedMoments, key = { it.id }) { moment ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .pointerInput(moment.id) {
                                        detectTapGestures {
                                            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.7f)
                                            inspectingMoment = moment
                                            scope.launch {
                                                inspectAnim.snapTo(0f)
                                                inspectAnim.animateTo(
                                                    1f,
                                                    spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
                                                )
                                            }
                                        }
                                    },
                            ) {
                                // 柔和暖灰微凹圆槽 (#F3F0EA)
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .clip(CircleShape)
                                        .background(LifeColors.TrayRecess)
                                        .border(1.dp, LifeColors.StoneHairline, CircleShape)
                                        .padding(6.dp),
                                ) {
                                    MedallionCoin(
                                        moment = moment,
                                        tiltX = tiltX,
                                        tiltY = tiltY,
                                        elevationDp = 6f,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = moment.title,
                                    color = LifeColors.InkCharcoal,
                                    fontFamily = LifeFonts.DisplaySerif,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 极净哑光暖瓷 3D 铰链画廊盒盖（绕顶部轴旋转 0° -> -118°）
        if (lidAngle > -92f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 14.dp)
                    .graphicsLayer {
                        cameraDistance = 16f * density
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        rotationX = lidAngle
                    }
                    .shadow(
                        elevation = 14.dp,
                        shape = RoundedCornerShape(26.dp),
                        ambientColor = LifeColors.WarmShadow.copy(alpha = 0.30f),
                        spotColor = LifeColors.WarmShadow.copy(alpha = 0.30f),
                    )
                    .clip(RoundedCornerShape(26.dp))
                    .brushedMetalBackground(
                        finish = MetalFinish.CREAM_ANODIZED,
                        lightOffset = 0.18f,
                        tiltX = tiltX,
                        tiltY = tiltY,
                    )
                    .border(1.dp, LifeColors.StoneHairline, RoundedCornerShape(26.dp)),
            ) {
                // 极简哑光银搭扣随掀盖弹开
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val claspW = 54.dp.toPx()
                    val claspH = 18.dp.toPx()
                    drawRoundRect(
                        color = LifeColors.MatteAluminum,
                        topLeft = Offset((size.width - claspW) / 2f, size.height - claspH - 20.dp.toPx() + latchOffset),
                        size = Size(claspW, claspH),
                        cornerRadius = CornerRadius(9.dp.toPx()),
                    )
                    drawCircle(
                        color = LifeColors.ElectricOrange,
                        radius = 3.dp.toPx(),
                        center = Offset(size.width * 0.5f, size.height - claspH * 0.5f - 20.dp.toPx() + latchOffset),
                    )
                }
            }
        }

        // 3D 徽章赏析浮层（对标 Apple Fitness + Any Distance）
        val activeInspect = inspectingMoment
        if (activeInspect != null && inspectAnim.value > 0.01f) {
            MedallionInspectorOverlay(
                moment = activeInspect,
                liftProgress = inspectAnim.value,
                gyroTiltX = tiltX,
                gyroTiltY = tiltY,
                tactile = tactile,
                onDismiss = { dismissInspector() },
            )
        }
    }
}

/**
 * 3D 金属徽章赏析浮层：支持触摸拖拽 + 陀螺仪 3D 旋转与 AGSL 金属高光流动。
 */
@Composable
private fun MedallionInspectorOverlay(
    moment: MomentDefinition,
    liftProgress: Float,
    gyroTiltX: Float,
    gyroTiltY: Float,
    tactile: TactileEngine,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val dragTiltX = remember { Animatable(0f) }
    val dragTiltY = remember { Animatable(0f) }

    LaunchedEffect(moment.id) {
        dragTiltX.snapTo(0f)
        dragTiltY.snapTo(0f)
    }

    val combinedTiltX = (gyroTiltX + dragTiltX.value).coerceIn(-1f, 1f)
    val combinedTiltY = (gyroTiltY + dragTiltY.value).coerceIn(-1f, 1f)

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = (1f - liftProgress) * size.height * 0.55f
                val s = 0.45f + 0.55f * liftProgress
                scaleX = s
                scaleY = s
            }
            .background(LifeColors.PorcelainWhite.copy(alpha = 0.96f))
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onDismiss() })
            }
            .padding(28.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier
                .pointerInput(moment.id) {
                    detectDragGestures(
                        onDragEnd = {
                            scope.launch {
                                dragTiltX.animateTo(0f, spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMediumLow))
                            }
                            scope.launch {
                                dragTiltY.animateTo(0f, spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMediumLow))
                            }
                        },
                        onDragCancel = {
                            scope.launch { dragTiltX.animateTo(0f, spring()) }
                            scope.launch { dragTiltY.animateTo(0f, spring()) }
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            scope.launch {
                                dragTiltX.snapTo((dragTiltX.value + dragAmount.x / 220f).coerceIn(-1f, 1f))
                                dragTiltY.snapTo((dragTiltY.value + dragAmount.y / 220f).coerceIn(-1f, 1f))
                            }
                        },
                    )
                },
        ) {
            Box(
                modifier = Modifier
                    .size(236.dp)
                    .graphicsLayer {
                        cameraDistance = 12f * density
                        rotationY = combinedTiltX * 26f
                        rotationX = -combinedTiltY * 22f
                    },
            ) {
                MedallionCoin(
                    moment = moment,
                    tiltX = combinedTiltX,
                    tiltY = combinedTiltY,
                    elevationDp = 22f,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Text(
                text = moment.title,
                color = LifeColors.InkCharcoal,
                fontFamily = LifeFonts.DisplaySerif,
                fontWeight = FontWeight.Normal,
                fontSize = 24.sp,
                letterSpacing = 2.sp,
            )

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(LifeColors.InkCharcoal)
                    .pointerInput(Unit) {
                        detectTapGestures {
                            tactile.haptic(HapticCue.CLICK)
                            onDismiss()
                        }
                    }
                    .padding(horizontal = 28.dp, vertical = 11.dp),
            ) {
                Text(
                    text = "返回",
                    color = Color.White,
                    fontFamily = LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    letterSpacing = 1.4.sp,
                )
            }
        }
    }
}
