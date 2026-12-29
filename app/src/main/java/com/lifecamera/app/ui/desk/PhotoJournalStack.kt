package com.lifecamera.app.ui.desk

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.shaders.PageCurlShader
import com.lifecamera.app.shaders.cottonPaperBackground
import com.lifecamera.app.ui.components.MedallionCoin
import com.lifecamera.app.ui.motion.LifeCameraMotion
import com.lifecamera.app.ui.theme.LifeColors
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private val ShowcaseFirstStepsMedallion = MomentDefinition(
    id = "showcase_first_steps",
    title = "初试蹒跚",
    rarity = "gilded",
    albedoAsset = "badges/first_steps_albedo.png",
    normalAsset = "badges/first_steps_normal.png",
)

/**
 * R04–R12 中央主角区：多层实体拍立得相纸叠 + 60dp 真 PBR 3D 金属徽章 + 3D 圆柱卷页翻面。
 * - 无论空态还是单张照片，底层始终垫出 2 层微微错开角度（+3.2° 与 -1.4°）的实体厚棉纸卡边与方向投影
 * - 有照片态：微斜 -2.2° 实体棉纸拍立得，左下 JetBrainsMono 日期钢印、右下 35MM · ISO 400 胶片铭文、
 *   下方霞鹜文楷手记、右上角物理叠放 60dp 1:1 真 PBR 法线渲染 3D 金属徽章
 * - 无照片空态：同样多层错落棉纸叠，取景框内为通透的深邃光学玻璃微光空窗（柔和暖阳斜光折射 + 四角对焦框 + 中心电光橙对焦点），
 *   右上角叠放 60dp 真 PBR 徽章（first_steps），下白边写「轻触快门，留住今天」
 */
@Composable
fun PhotoJournalStack(
    memories: List<MemoryRecord>,
    catalogById: Map<String, MomentDefinition>,
    tactile: TactileEngine,
    tiltX: Float,
    tiltY: Float,
    onOpenCamera: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (memories.isEmpty()) {
        EmptyPolaroidCanvas(
            tiltX = tiltX,
            tiltY = tiltY,
            onTap = onOpenCamera,
            modifier = modifier,
        )
        return
    }

    var currentIndex by remember(memories.size) { mutableIntStateOf(0) }
    val safeIndex = currentIndex.coerceIn(0, memories.lastIndex)
    val activeMemory = memories[safeIndex]
    val activeMoment = activeMemory.badgeId?.let { catalogById[it] } ?: ShowcaseFirstStepsMedallion
    val nextIndex = (safeIndex + 1) % memories.size
    val nextMemory = memories[nextIndex]

    var isFlipped by remember(activeMemory.id) { mutableStateOf(false) }
    var isPageTurnCurl by remember(activeMemory.id) { mutableStateOf(false) }
    val curlAnim = remember { Animatable(0f) }
    var curlOriginY by remember { mutableFloatStateOf(0.84f) }
    var isCurlDragActive by remember { mutableStateOf(false) }
    val dragX = remember { Animatable(0f) }
    val dragY = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val pageCurlShader = remember { PageCurlShader.createRuntimeShader() }

    // 首页主卡交错去模糊弹入状态（第 3 层：staggerIndex = 2, 目标倾角 -2.2°）
    val mainEntrance = rememberCardStaggerEntrance(
        staggerIndex = 2,
        targetAngle = -2.2f,
        key = activeMemory.id,
    )

    LaunchedEffect(activeMemory.id) {
        isFlipped = false
        isPageTurnCurl = false
        curlAnim.snapTo(0f)
        curlOriginY = 0.84f
    }

    fun animateCurlTo(flipped: Boolean, isCommit: Boolean = true) {
        isFlipped = flipped
        scope.launch {
            curlAnim.animateTo(
                targetValue = if (flipped) 1f else 0f,
                animationSpec = if (isCommit) {
                    LifeCameraMotion.PageCurlCommitSpring
                } else {
                    LifeCameraMotion.PageCurlCancelSpring
                },
            )
            if (!flipped) {
                isPageTurnCurl = false
            }
        }
    }

    // 相纸翻至背面时按系统返回键，触发逆向 3D 卷页翻回正面
    BackHandler(enabled = isFlipped) {
        tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.76f)
        animateCurlTo(flipped = false, isCommit = true)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp),
    ) {
        // 底层实体厚棉纸叠层（staggerIndex = 0, 1 交错去模糊弹入，+3.2° 与 -1.4°）
        UnderlayCottonPaperCards(tiltX = tiltX, tiltY = tiltY)

        val curlProgress = curlAnim.value.coerceIn(0f, 1f)

        // 当前交互实体拍立得相纸 + 右上角 60dp 1:1 真 PBR 金属徽章
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .widthIn(max = 304.dp)
                .fillMaxWidth()
                .then(if (mainEntrance.blurDp > 0.05f) Modifier.blur(mainEntrance.blurDp.dp) else Modifier)
                .graphicsLayer {
                    cameraDistance = 14f * density
                    val tiltDragY = (dragX.value / 16f).coerceIn(-16f, 16f)
                    val tiltDragX = (-dragY.value / 20f).coerceIn(-12f, 12f)
                    scaleX = mainEntrance.scale
                    scaleY = mainEntrance.scale
                    rotationZ = mainEntrance.rotationZ
                    rotationY = tiltDragY + tiltX * 4f
                    rotationX = tiltDragX - tiltY * 3f
                    translationX = dragX.value * 0.48f
                    translationY = mainEntrance.offsetYDp.dp.toPx() + dragY.value * 0.14f
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.79f)
                    .shadow(
                        elevation = 20.dp,
                        shape = RoundedCornerShape(7.dp),
                        ambientColor = LifeColors.WarmShadow.copy(alpha = 0.56f),
                        spotColor = LifeColors.InkCharcoal.copy(alpha = 0.34f),
                    )
                    .clip(RoundedCornerShape(7.dp))
                    .pointerInput(memories.size, safeIndex, isFlipped) {
                        detectTapGestures(
                            onTap = { tapOffset ->
                                tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.78f)
                                isPageTurnCurl = false
                                curlOriginY = (tapOffset.y / size.height.coerceAtLeast(1)).coerceIn(0.24f, 0.88f)
                                animateCurlTo(flipped = !isFlipped, isCommit = true)
                            }
                        )
                    }
                    .pointerInput(memories.size, safeIndex, isFlipped) {
                        val velocityTracker = VelocityTracker()
                        detectDragGestures(
                            onDragStart = { startOffset ->
                                velocityTracker.resetTracking()
                                val w = size.width.coerceAtLeast(1).toFloat()
                                val h = size.height.coerceAtLeast(1).toFloat()
                                val nearCurlEdge = if (!isFlipped) {
                                    startOffset.x > w * 0.38f || memories.size <= 1
                                } else {
                                    startOffset.x < w * 0.58f || memories.size <= 1
                                }
                                isCurlDragActive = nearCurlEdge
                                if (nearCurlEdge) {
                                    isPageTurnCurl = !isFlipped && memories.size > 1
                                    curlOriginY = (startOffset.y / h).coerceIn(0.16f, 0.88f)
                                    tactile.haptic(HapticCue.TICK)
                                }
                            },
                            onDragEnd = {
                                if (isCurlDragActive) {
                                    isCurlDragActive = false
                                    val vxDp = abs(velocityTracker.calculateVelocity().x) / density
                                    if (isPageTurnCurl && memories.size > 1) {
                                        val commit = LifeCameraMotion.shouldCommitPageCurl(
                                            progress = curlAnim.value,
                                            velocityDpPerSec = vxDp,
                                        )
                                        if (commit) {
                                            tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.78f)
                                            scope.launch {
                                                curlAnim.animateTo(1f, LifeCameraMotion.PageCurlCommitSpring)
                                                currentIndex = nextIndex
                                                isPageTurnCurl = false
                                                curlAnim.snapTo(0f)
                                            }
                                        } else {
                                            scope.launch {
                                                curlAnim.animateTo(0f, LifeCameraMotion.PageCurlCancelSpring)
                                                isPageTurnCurl = false
                                            }
                                        }
                                    } else {
                                        val targetFlip = if (!isFlipped) {
                                            LifeCameraMotion.shouldCommitPageCurl(curlAnim.value, vxDp)
                                        } else {
                                            !LifeCameraMotion.shouldCommitPageCurl(1f - curlAnim.value, vxDp)
                                        }
                                        val committed = targetFlip != isFlipped
                                        if (committed) {
                                            tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.78f)
                                        }
                                        animateCurlTo(flipped = targetFlip, isCommit = committed)
                                    }
                                } else {
                                    val threshold = 110f
                                    val dx = dragX.value
                                    if (memories.size > 1 && dx < -threshold) {
                                        tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.7f)
                                        currentIndex = (safeIndex + 1) % memories.size
                                    } else if (memories.size > 1 && dx > threshold) {
                                        tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.7f)
                                        currentIndex = (safeIndex - 1 + memories.size) % memories.size
                                    }
                                    scope.launch {
                                        dragX.animateTo(0f, LifeCameraMotion.CardOffsetSpring)
                                    }
                                    scope.launch {
                                        dragY.animateTo(0f, LifeCameraMotion.CardOffsetSpring)
                                    }
                                }
                            },
                            onDragCancel = {
                                if (isCurlDragActive) {
                                    isCurlDragActive = false
                                    isPageTurnCurl = false
                                    animateCurlTo(flipped = isFlipped, isCommit = false)
                                } else {
                                    scope.launch { dragX.animateTo(0f, LifeCameraMotion.CardOffsetSpring) }
                                    scope.launch { dragY.animateTo(0f, LifeCameraMotion.CardOffsetSpring) }
                                }
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                if (isCurlDragActive) {
                                    val w = size.width.coerceAtLeast(1).toFloat()
                                    val h = size.height.coerceAtLeast(1).toFloat()
                                    val deltaProgress = -dragAmount.x / (w * 0.82f)
                                    curlOriginY = (change.position.y / h).coerceIn(0.16f, 0.88f)
                                    scope.launch {
                                        curlAnim.snapTo((curlAnim.value + deltaProgress).coerceIn(0f, 1f))
                                    }
                                } else {
                                    scope.launch {
                                        dragX.snapTo((dragX.value + dragAmount.x).coerceIn(-220f, 220f))
                                        dragY.snapTo((dragY.value + dragAmount.y).coerceIn(-120f, 120f))
                                    }
                                }
                            }
                        )
                    }
            ) {
                // 底层：多卡横向/对角卷页切卡时展示下一张相纸，单卡/轻触翻面时展示相纸背面手记
                if (isPageTurnCurl && memories.size > 1) {
                    SilverHalideFront(
                        memory = nextMemory,
                        index = nextIndex,
                        total = memories.size,
                        tiltX = tiltX,
                        tiltY = tiltY,
                        showCornerCue = false,
                    )
                } else {
                    SilverHalideBack(
                        memory = activeMemory,
                        moment = activeMoment,
                        tiltX = tiltX,
                        tiltY = tiltY,
                    )
                }

                // 顶层：相纸正面，通过 AGSL PageCurlShader 实时进行 3D 圆柱卷页变形（支持动态 uCurlRadius）
                if (curlProgress < 0.995f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                if (curlProgress > 0.001f && size.width > 1f && size.height > 1f) {
                                    val dynamicRadius = LifeCameraMotion.computeDynamicCurlRadius(
                                        width = size.width,
                                        originY = curlOriginY,
                                        progress = curlProgress,
                                    )
                                    renderEffect = PageCurlShader.createRenderEffect(
                                        shader = pageCurlShader,
                                        width = size.width,
                                        height = size.height,
                                        progress = curlProgress,
                                        originX = 1f,
                                        originY = curlOriginY,
                                        tiltX = tiltX,
                                        tiltY = tiltY,
                                        curlRadiusPx = dynamicRadius,
                                    ).asComposeRenderEffect()
                                }
                            }
                    ) {
                        SilverHalideFront(
                            memory = activeMemory,
                            index = safeIndex,
                            total = memories.size,
                            tiltX = tiltX,
                            tiltY = tiltY,
                            showCornerCue = curlProgress < 0.02f,
                        )
                    }
                }
            }

            // 相纸右上角物理叠放 60dp 1:1 真 PBR 法线渲染 3D 金属徽章（随卷页机械缩放收起，零淡入淡出）
            val badgeScale = (1f - curlProgress * 1.8f).coerceIn(0f, 1f)
            if (badgeScale > 0.02f) {
                MedallionCoin(
                    moment = activeMoment,
                    tiltX = tiltX,
                    tiltY = tiltY,
                    elevationDp = 12f,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 14.dp, y = (-14).dp)
                        .size(60.dp)
                        .graphicsLayer {
                            scaleX = badgeScale
                            scaleY = badgeScale
                        },
                )
            }
        }
    }
}

private data class CardEntranceState(
    val scale: Float,
    val offsetYDp: Float,
    val rotationZ: Float,
    val blurDp: Float,
)

/**
 * 首页实体叠卡交错去模糊弹入（对标 Ben Journal）：
 * - 按 CardStaggerMs (100ms) 交错触发
 * - scale 0.84f → 1.0f (CardScaleSpring)
 * - translationY +36dp → 0dp (CardOffsetSpring)
 * - rotationZ targetAngle * 1.45f → targetAngle (CardTiltSpring)
 * - blurRadius 18dp → 0dp (tween 320ms, FastOutSlowInEasing)，归零后跳过 Modifier.blur 避免离屏开销
 */
@Composable
private fun rememberCardStaggerEntrance(
    staggerIndex: Int,
    targetAngle: Float,
    key: Any = Unit,
): CardEntranceState {
    val scaleAnim = remember(key) { Animatable(0.84f) }
    val offsetYAnim = remember(key) { Animatable(36f) }
    val rotZAnim = remember(key) { Animatable(targetAngle * 1.45f) }
    val blurAnim = remember(key) { Animatable(18f) }

    LaunchedEffect(key) {
        if (staggerIndex > 0) {
            delay(staggerIndex * LifeCameraMotion.CardStaggerMs)
        }
        launch { scaleAnim.animateTo(1f, LifeCameraMotion.CardScaleSpring) }
        launch { offsetYAnim.animateTo(0f, LifeCameraMotion.CardOffsetSpring) }
        launch { rotZAnim.animateTo(targetAngle, LifeCameraMotion.CardTiltSpring) }
        launch {
            blurAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = LifeCameraMotion.CardDeblurDurationMs,
                    easing = FastOutSlowInEasing,
                ),
            )
        }
    }

    return CardEntranceState(
        scale = scaleAnim.value,
        offsetYDp = offsetYAnim.value,
        rotationZ = rotZAnim.value,
        blurDp = blurAnim.value.coerceAtLeast(0f),
    )
}

/**
 * 始终垫在主相纸下方的 2 层错开角度（+3.2° 与 -1.4°）实体厚棉纸卡边与方向性桌面投影（含交错去模糊弹入）。
 */
@Composable
private fun UnderlayCottonPaperCards(
    tiltX: Float,
    tiltY: Float,
) {
    val bottomCard = rememberCardStaggerEntrance(staggerIndex = 0, targetAngle = 3.2f)
    val midCard = rememberCardStaggerEntrance(staggerIndex = 1, targetAngle = -1.4f)

    // 最底层：+3.2° 微微右旋厚棉纸
    Box(
        modifier = Modifier
            .widthIn(max = 304.dp)
            .fillMaxWidth()
            .aspectRatio(0.79f)
            .then(if (bottomCard.blurDp > 0.05f) Modifier.blur(bottomCard.blurDp.dp) else Modifier)
            .graphicsLayer {
                scaleX = bottomCard.scale
                scaleY = bottomCard.scale
                rotationZ = bottomCard.rotationZ
                translationX = 12f
                translationY = 12f + bottomCard.offsetYDp.dp.toPx()
            }
            .shadow(
                elevation = 12.dp,
                shape = RoundedCornerShape(7.dp),
                ambientColor = LifeColors.WarmShadow.copy(alpha = 0.44f),
                spotColor = LifeColors.WarmShadow.copy(alpha = 0.44f),
            )
            .clip(RoundedCornerShape(7.dp))
            .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.56f, deboss = 0.45f)
            .border(1.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(7.dp))
    )

    // 中间垫层：-1.4° 微微左旋厚棉纸
    Box(
        modifier = Modifier
            .widthIn(max = 304.dp)
            .fillMaxWidth()
            .aspectRatio(0.79f)
            .then(if (midCard.blurDp > 0.05f) Modifier.blur(midCard.blurDp.dp) else Modifier)
            .graphicsLayer {
                scaleX = midCard.scale
                scaleY = midCard.scale
                rotationZ = midCard.rotationZ
                translationX = -8f
                translationY = 6f + midCard.offsetYDp.dp.toPx()
            }
            .shadow(
                elevation = 14.dp,
                shape = RoundedCornerShape(7.dp),
                ambientColor = LifeColors.WarmShadow.copy(alpha = 0.48f),
                spotColor = LifeColors.WarmShadow.copy(alpha = 0.48f),
            )
            .clip(RoundedCornerShape(7.dp))
            .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.40f, deboss = 0.55f)
            .border(1.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(7.dp))
    )
}

@Composable
private fun SilverHalideFront(
    memory: MemoryRecord,
    index: Int,
    total: Int,
    tiltX: Float,
    tiltY: Float,
    showCornerCue: Boolean,
) {
    val dateLabel = remember(memory.timestampMillis) {
        SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(memory.timestampMillis))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.24f, deboss = 0.9f)
            .border(1.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(7.dp)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 16.dp),
        ) {
            // 拍立得相片画幅
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(4.dp))
                    .background(LifeColors.OpticalBlack)
                    .border(0.8.dp, LifeColors.StoneHairline, RoundedCornerShape(4.dp)),
            ) {
                AsyncImage(
                    model = File(memory.photoPath),
                    contentDescription = memory.note.ifBlank { "相片" },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 左下 JetBrainsMono 日期钢印 + 右下极细 35MM · ISO 400 胶片铭文
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = dateLabel,
                    color = LifeColors.InkMuted,
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.sp,
                    letterSpacing = 0.8.sp,
                )
                Text(
                    text = if (total > 1) "35MM · ISO 400 · ${index + 1}/$total" else "35MM · ISO 400",
                    color = LifeColors.InkMuted.copy(alpha = 0.78f),
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.Normal,
                    fontSize = 9.5.sp,
                    letterSpacing = 0.7.sp,
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // 下方霞鹜文楷手记文字
            Text(
                text = memory.note.ifBlank { "留住今天的光影" },
                color = LifeColors.InkCharcoal,
                fontFamily = LifeFonts.DisplaySerif,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                letterSpacing = 0.6.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // 右下角极克制的掀角折痕微提示
        if (showCornerCue) {
            Canvas(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(18.dp)
            ) {
                val fold = Path().apply {
                    moveTo(size.width, size.height * 0.38f)
                    lineTo(size.width * 0.38f, size.height)
                    lineTo(size.width, size.height)
                    close()
                }
                drawPath(fold, color = Color(0xFFE2DDD3).copy(alpha = 0.72f))
                drawLine(
                    color = Color(0xFFB5AEA2).copy(alpha = 0.52f),
                    start = Offset(size.width, size.height * 0.38f),
                    end = Offset(size.width * 0.38f, size.height),
                    strokeWidth = 0.8.dp.toPx(),
                )
            }
        }
    }
}

@Composable
private fun SilverHalideBack(
    memory: MemoryRecord,
    moment: MomentDefinition?,
    tiltX: Float,
    tiltY: Float,
) {
    val dateStamp = remember(memory.timestampMillis) {
        SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(memory.timestampMillis))
    }
    val timeStamp = remember(memory.timestampMillis) {
        SimpleDateFormat("HH:mm", Locale.US).format(Date(memory.timestampMillis))
    }

    val topBarColor = remember(memory.id) {
        if ((memory.id.hashCode().and(1)) == 0) LifeColors.ElectricOrange else LifeColors.SunflowerYellow
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.28f, deboss = 0.9f)
            .border(1.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(7.dp)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(topBarColor),
        )

        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 22.dp, vertical = 20.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = dateStamp,
                        color = LifeColors.InkCharcoal,
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        letterSpacing = 1.2.sp,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (memory.location.isNotBlank()) "$timeStamp · ${memory.location}" else timeStamp,
                        color = LifeColors.InkMuted,
                        fontFamily = LifeFonts.TechMono,
                        fontSize = 10.sp,
                        letterSpacing = 0.8.sp,
                    )
                }

                if (moment != null) {
                    MedallionCoin(
                        moment = moment,
                        tiltX = tiltX,
                        tiltY = tiltY,
                        elevationDp = 6f,
                        modifier = Modifier.size(50.dp),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .height(0.8.dp)
                    .background(LifeColors.StoneHairline),
            )

            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 16.dp),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val lines = 5
                    val step = size.height / (lines + 1)
                    for (i in 1..lines) {
                        val y = step * i
                        drawLine(
                            color = LifeColors.StoneHairline.copy(alpha = 0.85f),
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 0.8f,
                        )
                    }
                }
                Text(
                    text = memory.note.ifBlank { "未写手记" },
                    color = if (memory.note.isBlank()) LifeColors.InkMuted else LifeColors.InkCharcoal,
                    fontFamily = LifeFonts.DisplaySerif,
                    fontSize = 16.sp,
                    lineHeight = 28.sp,
                    letterSpacing = 0.6.sp,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = moment?.title.orEmpty(),
                    color = LifeColors.InkCharcoal,
                    fontFamily = LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    letterSpacing = 1.0.sp,
                )
                Text(
                    text = "掀角翻回",
                    color = LifeColors.InkMuted,
                    fontFamily = LifeFonts.DisplaySerif,
                    fontSize = 11.sp,
                    letterSpacing = 0.8.sp,
                )
            }
        }
    }
}

/**
 * 无照片空态（零内置样片）：
 * - 底层同样垫出 2 层错开角度（+3.2° 与 -1.4°）的厚棉纸卡边与方向投影
 * - 顶层微斜 -2.2° 实体棉纸拍立得，取景框内为通透的深邃光学玻璃微光空窗
 *   （柔和暖阳斜光折射 + 精致四角对焦框 + 中心微小电光橙对焦点，而非惨白九宫格线框）
 * - 右上角物理叠放 60dp 1:1 真 PBR 金属徽章（first_steps）
 * - 下白边用霞鹜文楷写「轻触快门，留住今天」
 */
@Composable
private fun EmptyPolaroidCanvas(
    tiltX: Float,
    tiltY: Float,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    val mainEntrance = rememberCardStaggerEntrance(staggerIndex = 2, targetAngle = -2.2f)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp),
    ) {
        // 底层 2 层错落厚棉纸实体卡边（+3.2° 与 -1.4° 交错弹入）
        UnderlayCottonPaperCards(tiltX = tiltX, tiltY = tiltY)

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .widthIn(max = 304.dp)
                .fillMaxWidth()
                .then(if (mainEntrance.blurDp > 0.05f) Modifier.blur(mainEntrance.blurDp.dp) else Modifier)
                .graphicsLayer {
                    cameraDistance = 14f * density
                    scaleX = mainEntrance.scale
                    scaleY = mainEntrance.scale
                    translationY = mainEntrance.offsetYDp.dp.toPx()
                    rotationZ = mainEntrance.rotationZ
                    rotationY = tiltX * 4.5f
                    rotationX = -tiltY * 3.5f
                },
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.79f)
                    .shadow(
                        elevation = 20.dp,
                        shape = RoundedCornerShape(7.dp),
                        ambientColor = LifeColors.WarmShadow.copy(alpha = 0.56f),
                        spotColor = LifeColors.InkCharcoal.copy(alpha = 0.34f),
                    )
                    .clip(RoundedCornerShape(7.dp))
                    .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.22f, deboss = 0.88f)
                    .border(1.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(7.dp))
                    .pointerInput(onTap) {
                        detectTapGestures(onTap = { onTap() })
                    }
                    .padding(start = 15.dp, end = 15.dp, top = 15.dp, bottom = 20.dp),
            ) {
                // 通透暖阳光学玻璃微光空窗（微弱暖底色 + 极柔和斜向暖阳玻璃反光，告别纯黑死板色块）
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(4.dp))
                        .drawBehind {
                            // 温润通透的光学玻璃暖炭底色（带微弱暖琥珀底调，不再呈死板纯黑）
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color(0xFF3A3634),
                                        Color(0xFF2B2827),
                                        Color(0xFF1F1D1E),
                                    ),
                                    start = Offset(0f, 0f),
                                    end = Offset(size.width, size.height),
                                )
                            )
                            // 左上 40° 柔和暖阳斜光折射镀膜
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFFFFE1B8).copy(alpha = 0.36f),
                                        Color(0xFFFFC98B).copy(alpha = 0.14f),
                                        Color.Transparent,
                                    ),
                                    center = Offset(size.width * (0.22f + tiltX * 0.06f), size.height * (0.18f + tiltY * 0.05f)),
                                    radius = size.maxDimension * 0.78f,
                                ),
                                radius = size.maxDimension * 0.78f,
                                center = Offset(size.width * (0.22f + tiltX * 0.06f), size.height * (0.18f + tiltY * 0.05f)),
                            )
                            // 极柔和斜向暖阳玻璃主反光带
                            val sheenPath = Path().apply {
                                moveTo(size.width * 0.06f, 0f)
                                lineTo(size.width * 0.44f, 0f)
                                lineTo(0f, size.height * 0.56f)
                                lineTo(0f, size.height * 0.14f)
                                close()
                            }
                            drawPath(
                                path = sheenPath,
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color(0xFFFFF4E2).copy(alpha = 0.22f),
                                        Color(0xFFFFE6C2).copy(alpha = 0.08f),
                                        Color.Transparent,
                                    ),
                                    start = Offset(0f, 0f),
                                    end = Offset(size.width * 0.44f, size.height * 0.56f),
                                ),
                            )
                            // 伴随次级细斜向玻璃高光丝带
                            val secondSheen = Path().apply {
                                moveTo(size.width * 0.54f, 0f)
                                lineTo(size.width * 0.66f, 0f)
                                lineTo(size.width * 0.12f, size.height * 0.72f)
                                lineTo(0f, size.height * 0.72f)
                                close()
                            }
                            drawPath(
                                path = secondSheen,
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color(0xFFFFF8EE).copy(alpha = 0.10f),
                                        Color.Transparent,
                                    ),
                                    start = Offset(size.width * 0.54f, 0f),
                                    end = Offset(0f, size.height * 0.72f),
                                ),
                            )
                            // 右下柔和琥珀暖光回映
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFFFFCFA0).copy(alpha = 0.12f),
                                        Color.Transparent,
                                    ),
                                    center = Offset(size.width * 0.84f, size.height * 0.86f),
                                    radius = size.maxDimension * 0.56f,
                                ),
                                radius = size.maxDimension * 0.56f,
                                center = Offset(size.width * 0.84f, size.height * 0.86f),
                            )
                        }
                        .border(1.dp, Color(0xFFFFF4E4).copy(alpha = 0.18f), RoundedCornerShape(4.dp)),
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = 1.4.dp.toPx()
                        val margin = size.minDimension * 0.11f
                        val cornerArm = size.minDimension * 0.09f
                        val bracketColor = Color.White.copy(alpha = 0.52f)

                        // 四角精致光学对焦括号
                        // 左上
                        drawLine(bracketColor, Offset(margin, margin), Offset(margin + cornerArm, margin), stroke, cap = StrokeCap.Round)
                        drawLine(bracketColor, Offset(margin, margin), Offset(margin, margin + cornerArm), stroke, cap = StrokeCap.Round)
                        // 右上
                        drawLine(bracketColor, Offset(size.width - margin, margin), Offset(size.width - margin - cornerArm, margin), stroke, cap = StrokeCap.Round)
                        drawLine(bracketColor, Offset(size.width - margin, margin), Offset(size.width - margin, margin + cornerArm), stroke, cap = StrokeCap.Round)
                        // 左下
                        drawLine(bracketColor, Offset(margin, size.height - margin), Offset(margin + cornerArm, size.height - margin), stroke, cap = StrokeCap.Round)
                        drawLine(bracketColor, Offset(margin, size.height - margin), Offset(margin, size.height - margin - cornerArm), stroke, cap = StrokeCap.Round)
                        // 右下
                        drawLine(bracketColor, Offset(size.width - margin, size.height - margin), Offset(size.width - margin - cornerArm, size.height - margin), stroke, cap = StrokeCap.Round)
                        drawLine(bracketColor, Offset(size.width - margin, size.height - margin), Offset(size.width - margin, size.height - margin - cornerArm), stroke, cap = StrokeCap.Round)

                        // 中心光学对焦微框 + 中心微小电光橙对焦点
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        val boxHalf = 22.dp.toPx()
                        val arm = 7.dp.toPx()
                        val centerColor = Color.White.copy(alpha = 0.44f)
                        drawLine(centerColor, Offset(cx - boxHalf, cy - boxHalf), Offset(cx - boxHalf + arm, cy - boxHalf), 1.1.dp.toPx())
                        drawLine(centerColor, Offset(cx - boxHalf, cy - boxHalf), Offset(cx - boxHalf, cy - boxHalf + arm), 1.1.dp.toPx())
                        drawLine(centerColor, Offset(cx + boxHalf, cy - boxHalf), Offset(cx + boxHalf - arm, cy - boxHalf), 1.1.dp.toPx())
                        drawLine(centerColor, Offset(cx + boxHalf, cy - boxHalf), Offset(cx + boxHalf, cy - boxHalf + arm), 1.1.dp.toPx())
                        drawLine(centerColor, Offset(cx - boxHalf, cy + boxHalf), Offset(cx - boxHalf + arm, cy + boxHalf), 1.1.dp.toPx())
                        drawLine(centerColor, Offset(cx - boxHalf, cy + boxHalf), Offset(cx - boxHalf, cy + boxHalf - arm), 1.1.dp.toPx())
                        drawLine(centerColor, Offset(cx + boxHalf, cy + boxHalf), Offset(cx + boxHalf - arm, cy + boxHalf), 1.1.dp.toPx())
                        drawLine(centerColor, Offset(cx + boxHalf, cy + boxHalf), Offset(cx + boxHalf, cy + boxHalf - arm), 1.1.dp.toPx())

                        // 中心微小电光橙对焦点 + 柔光微晕
                        drawCircle(
                            color = LifeColors.ElectricOrange.copy(alpha = 0.30f),
                            radius = 6.dp.toPx(),
                            center = Offset(cx, cy),
                        )
                        drawCircle(
                            color = LifeColors.ElectricOrange,
                            radius = 2.6.dp.toPx(),
                            center = Offset(cx, cy),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = "轻触快门，留住今天",
                    color = LifeColors.InkCharcoal.copy(alpha = 0.88f),
                    fontFamily = LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    letterSpacing = 1.4.sp,
                    textAlign = TextAlign.Center,
                )
            }

            // 相纸右上角物理叠放 60dp 1:1 真 PBR 金属徽章（first_steps）
            MedallionCoin(
                moment = ShowcaseFirstStepsMedallion,
                tiltX = tiltX,
                tiltY = tiltY,
                elevationDp = 12f,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 14.dp, y = (-14).dp)
                    .size(60.dp),
            )
        }
    }
}
