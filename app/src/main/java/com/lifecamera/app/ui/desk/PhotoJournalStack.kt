package com.lifecamera.app.ui.desk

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
import com.lifecamera.app.ui.theme.LifeColors
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    val activeMoment = catalogById[activeMemory.badgeId] ?: ShowcaseFirstStepsMedallion

    var isFlipped by remember(activeMemory.id) { mutableStateOf(false) }
    val curlAnim = remember { Animatable(0f) }
    var curlOriginY by remember { mutableFloatStateOf(0.84f) }
    var isCurlDragActive by remember { mutableStateOf(false) }
    val dragX = remember { Animatable(0f) }
    val dragY = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val pageCurlShader = remember { PageCurlShader.createRuntimeShader() }

    LaunchedEffect(activeMemory.id) {
        isFlipped = false
        curlAnim.snapTo(0f)
        curlOriginY = 0.84f
    }

    fun animateCurlTo(flipped: Boolean) {
        isFlipped = flipped
        scope.launch {
            curlAnim.animateTo(
                targetValue = if (flipped) 1f else 0f,
                animationSpec = spring(
                    dampingRatio = 0.78f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
    }

    // 相纸翻至背面时按系统返回键，触发逆向 3D 卷页翻回正面
    BackHandler(enabled = isFlipped) {
        tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.76f)
        animateCurlTo(false)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp),
    ) {
        // 底层实体厚棉纸叠层（始终垫出 2 层：+3.2° 与 -1.4°，赋予真实纸叠厚度与方向投影）
        UnderlayCottonPaperCards(tiltX = tiltX, tiltY = tiltY)

        val curlProgress = curlAnim.value.coerceIn(0f, 1f)

        // 当前交互实体拍立得相纸 + 右上角 60dp 1:1 真 PBR 金属徽章
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .widthIn(max = 304.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    cameraDistance = 14f * density
                    val tiltDragY = (dragX.value / 16f).coerceIn(-16f, 16f)
                    val tiltDragX = (-dragY.value / 20f).coerceIn(-12f, 12f)
                    rotationZ = -2.2f
                    rotationY = tiltDragY + tiltX * 4f
                    rotationX = tiltDragX - tiltY * 3f
                    translationX = dragX.value * 0.48f
                    translationY = dragY.value * 0.14f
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
                                curlOriginY = (tapOffset.y / size.height.coerceAtLeast(1)).coerceIn(0.24f, 0.88f)
                                animateCurlTo(!isFlipped)
                            }
                        )
                    }
                    .pointerInput(memories.size, safeIndex, isFlipped) {
                        detectDragGestures(
                            onDragStart = { startOffset ->
                                val w = size.width.coerceAtLeast(1).toFloat()
                                val h = size.height.coerceAtLeast(1).toFloat()
                                val nearCurlEdge = if (!isFlipped) {
                                    startOffset.x > w * 0.52f || memories.size <= 1
                                } else {
                                    startOffset.x < w * 0.48f || memories.size <= 1
                                }
                                isCurlDragActive = nearCurlEdge
                                if (nearCurlEdge) {
                                    curlOriginY = (startOffset.y / h).coerceIn(0.18f, 0.88f)
                                    tactile.haptic(HapticCue.TICK)
                                }
                            },
                            onDragEnd = {
                                if (isCurlDragActive) {
                                    isCurlDragActive = false
                                    val targetFlip = if (!isFlipped) curlAnim.value > 0.34f else curlAnim.value > 0.66f
                                    if (targetFlip != isFlipped) {
                                        tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.78f)
                                    }
                                    animateCurlTo(targetFlip)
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
                                        dragX.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium))
                                    }
                                    scope.launch {
                                        dragY.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium))
                                    }
                                }
                            },
                            onDragCancel = {
                                if (isCurlDragActive) {
                                    isCurlDragActive = false
                                    animateCurlTo(isFlipped)
                                } else {
                                    scope.launch { dragX.animateTo(0f, spring()) }
                                    scope.launch { dragY.animateTo(0f, spring()) }
                                }
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                if (isCurlDragActive) {
                                    val w = size.width.coerceAtLeast(1).toFloat()
                                    val h = size.height.coerceAtLeast(1).toFloat()
                                    val deltaProgress = -dragAmount.x / (w * 0.82f)
                                    curlOriginY = (change.position.y / h).coerceIn(0.18f, 0.88f)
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
                // 底层：相纸背面（棉纸手记排印）
                SilverHalideBack(
                    memory = activeMemory,
                    moment = activeMoment,
                    tiltX = tiltX,
                    tiltY = tiltY,
                )

                // 顶层：相纸正面，通过 AGSL PageCurlShader 实时进行 3D 圆柱卷页变形
                if (curlProgress < 0.995f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                if (curlProgress > 0.001f && size.width > 1f && size.height > 1f) {
                                    renderEffect = PageCurlShader.createRenderEffect(
                                        shader = pageCurlShader,
                                        width = size.width,
                                        height = size.height,
                                        progress = curlProgress,
                                        originX = 1f,
                                        originY = curlOriginY,
                                        tiltX = tiltX,
                                        tiltY = tiltY,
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

/**
 * 始终垫在主相纸下方的 2 层错开角度（+3.2° 与 -1.4°）实体厚棉纸卡边与方向性桌面投影。
 */
@Composable
private fun UnderlayCottonPaperCards(
    tiltX: Float,
    tiltY: Float,
) {
    // 最底层：+3.2° 微微右旋厚棉纸
    Box(
        modifier = Modifier
            .widthIn(max = 304.dp)
            .fillMaxWidth()
            .aspectRatio(0.79f)
            .graphicsLayer {
                rotationZ = 3.2f
                translationX = 12f
                translationY = 12f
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
            .graphicsLayer {
                rotationZ = -1.4f
                translationX = -8f
                translationY = 6f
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

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp),
    ) {
        // 底层 2 层错落厚棉纸实体卡边（+3.2° 与 -1.4°）
        UnderlayCottonPaperCards(tiltX = tiltX, tiltY = tiltY)

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .widthIn(max = 304.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    cameraDistance = 14f * density
                    rotationZ = -2.2f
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
                // 通透的深邃光学玻璃微光空窗（全部基于 size 相对比例绘制，杜绝裸像素渐变）
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(4.dp))
                        .drawBehind {
                            // 深邃光学玻璃底色（由左上微亮光学镀膜向右下深墨过渡）
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color(0xFF282F3D),
                                        Color(0xFF1A1E28),
                                        Color(0xFF12141A),
                                    ),
                                    start = Offset(0f, 0f),
                                    end = Offset(size.width, size.height),
                                )
                            )
                            // 左上 40° 柔和暖阳斜光折射镀膜
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFFFFD8A8).copy(alpha = 0.28f),
                                        Color(0xFFFFC078).copy(alpha = 0.08f),
                                        Color.Transparent,
                                    ),
                                    center = Offset(size.width * (0.20f + tiltX * 0.06f), size.height * (0.16f + tiltY * 0.05f)),
                                    radius = size.maxDimension * 0.72f,
                                ),
                                radius = size.maxDimension * 0.72f,
                                center = Offset(size.width * (0.20f + tiltX * 0.06f), size.height * (0.16f + tiltY * 0.05f)),
                            )
                            // 细长光学玻璃对角反光带
                            val sheenPath = Path().apply {
                                moveTo(size.width * 0.08f, 0f)
                                lineTo(size.width * 0.34f, 0f)
                                lineTo(0f, size.height * 0.42f)
                                lineTo(0f, size.height * 0.16f)
                                close()
                            }
                            drawPath(
                                path = sheenPath,
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.14f),
                                        Color.Transparent,
                                    ),
                                    start = Offset(0f, 0f),
                                    end = Offset(size.width * 0.35f, size.height * 0.42f),
                                ),
                            )
                            // 右下冷蓝镜片镀膜微晕
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFF3B82F6).copy(alpha = 0.14f),
                                        Color.Transparent,
                                    ),
                                    center = Offset(size.width * 0.82f, size.height * 0.84f),
                                    radius = size.maxDimension * 0.55f,
                                ),
                                radius = size.maxDimension * 0.55f,
                                center = Offset(size.width * 0.82f, size.height * 0.84f),
                            )
                        }
                        .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(4.dp)),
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
