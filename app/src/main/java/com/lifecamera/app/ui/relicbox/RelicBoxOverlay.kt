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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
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
import kotlinx.coroutines.launch

/**
 * Walnut Relic Box with 3D hinged lid (rotationX around top axis) and dark velvet specimen tray.
 * Never exposes total catalog count or `/100`. All medallions are strictly 1:1 circles.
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

    // Sequenced mechanical choreography driven continuously by openProgress (reversible on close)
    val trayLift = ((clamped - 0.12f) / 0.88f).coerceIn(0f, 1f)
    val lidAngle = ((clamped - 0.15f) / 0.65f).coerceIn(0f, 1f) * -118f
    val latchOffset = (clamped / 0.28f).coerceIn(0f, 1f) * 18f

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
            .background(Color(0xEBFFF8EE))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // 薄荷翡翠绿烤漆外框 + 暖奶油浅绒内衬珍藏展示盒
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 14.dp)
                .graphicsLayer {
                    translationY = (1f - trayLift) * 60f
                }
                .shadow(
                    elevation = 18.dp,
                    shape = RoundedCornerShape(20.dp),
                    ambientColor = LifeColors.MintJade,
                    spotColor = LifeColors.MintJade,
                )
                .clip(RoundedCornerShape(20.dp))
                .brushedMetalBackground(
                    finish = MetalFinish.MINT_ENAMEL,
                    lightOffset = 0.16f,
                    tiltX = tiltX,
                    tiltY = tiltY,
                )
                .border(2.dp, Color.White.copy(alpha = 0.78f), RoundedCornerShape(20.dp))
                .pointerInput(Unit) {
                    // 消费匣体内部空白点击，防止误触发合匣或穿透底层工作台
                    detectTapGestures { }
                }
                .padding(14.dp),
        ) {
            // 顶栏：清晰明快的「徽章匣」与「合匣」
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    Text(
                        text = "徽章匣",
                        color = Color.White,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp,
                        letterSpacing = 1.6.sp,
                    )
                    if (collectedMoments.isNotEmpty()) {
                        Text(
                            text = "已藏 ${collectedMoments.size} 枚",
                            color = Color(0xFFFFF8DC),
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                        )
                    }
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFFFFDF8))
                        .border(1.2.dp, Color.White, RoundedCornerShape(10.dp))
                        .pointerInput(Unit) {
                            detectTapGestures {
                                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                onClose()
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "合匣",
                        color = LifeColors.InkNavy,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        letterSpacing = 1.sp,
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 暖奶油浅绒内衬（#FFFDF8 / #F3EDE2）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color(0xFFFFFDF8), Color(0xFFF3EDE2))
                        )
                    )
                    .border(1.5.dp, Color(0xFFE5DAC8), RoundedCornerShape(14.dp)),
            ) {
                if (collectedMoments.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(76.dp)
                                    .aspectRatio(1f)
                                    .clip(CircleShape)
                                    .background(Color(0xFFF6F2EA))
                                    .border(1.5.dp, LifeColors.MintJade.copy(alpha = 0.45f), CircleShape)
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "尚未落印",
                                color = LifeColors.InkMuted,
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Medium,
                                fontSize = 15.sp,
                            )
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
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
                                // 柔和浅薄荷/暖金细边 1:1 浅绒圆槽
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .clip(CircleShape)
                                        .background(Color(0xFFEDE6D9))
                                        .border(1.4.dp, LifeColors.MintJade.copy(alpha = 0.42f), CircleShape)
                                        .padding(5.dp),
                                ) {
                                    MedallionCoin(
                                        moment = moment,
                                        tiltX = tiltX,
                                        tiltY = tiltY,
                                        elevationDp = 6f,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = moment.title,
                                    color = LifeColors.InkNavy,
                                    fontFamily = FontFamily.Serif,
                                    fontWeight = FontWeight.Medium,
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

        // 薄荷翡翠绿 3D 铰链盒盖（绕顶部轴旋转 0° -> -118°）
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
                        elevation = 16.dp,
                        shape = RoundedCornerShape(20.dp),
                        ambientColor = LifeColors.MintJade,
                        spotColor = LifeColors.MintJade,
                    )
                    .clip(RoundedCornerShape(20.dp))
                    .brushedMetalBackground(
                        finish = MetalFinish.MINT_ENAMEL,
                        lightOffset = 0.22f,
                        tiltX = tiltX,
                        tiltY = tiltY,
                    )
                    .border(2.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(20.dp)),
            ) {
                // 向日葵明黄立体搭扣随掀盖弹开
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val claspW = 58.dp.toPx()
                    val claspH = 24.dp.toPx()
                    drawRoundRect(
                        brush = Brush.verticalGradient(listOf(LifeColors.SunflowerBright, LifeColors.SunflowerYellow)),
                        topLeft = Offset((size.width - claspW) / 2f, size.height - claspH - 18.dp.toPx() + latchOffset),
                        size = Size(claspW, claspH),
                        cornerRadius = CornerRadius(7.dp.toPx()),
                    )
                }
            }
        }

        // 3D Medallion Inspector lifted physically from velvet tray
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
 * 3D Medallion Inspector: touch drag + gyroscope 3D rotation with live AGSL metallic specular flow.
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
            .background(Color(0xF2FFF8EE))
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
                    .size(232.dp)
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
                color = LifeColors.InkNavy,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp,
                letterSpacing = 2.sp,
            )

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(LifeColors.KleinBlue)
                    .pointerInput(Unit) {
                        detectTapGestures {
                            tactile.haptic(HapticCue.CLICK)
                            onDismiss()
                        }
                    }
                    .padding(horizontal = 24.dp, vertical = 10.dp),
            ) {
                Text(
                    text = "返回",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    letterSpacing = 1.2.sp,
                )
            }
        }
    }
}
