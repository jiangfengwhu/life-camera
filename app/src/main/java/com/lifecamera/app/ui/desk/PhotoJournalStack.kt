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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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

/**
 * 中央主角区：对标 Ben Journal 错落拍立得相纸叠 + Retro 真实 3D 圆柱卷页翻面。
 * - 无照片空态：微斜 -2.2° 的真实棉纸拍立得实体相纸，晴空微光渐层 (#F2F6FC -> #FFF6EC) + 1dp 精密对焦线，
 *   右上角叠放 58dp 1:1 真实 3D PBR 金属徽章（first_steps_albedo.png），下白边写「轻触快门，留住今天」。
 * - 有照片态：错落叠放的拍立得相纸叠（底层相纸微斜 +2.5° 露出边缘厚度），支持 AGSL PageCurlShader 3D 卷页翻面，
 *   背面采用 Bear / Ben Journal 极简棉纸手记排印（顶边 4dp 向日葵黄/电光橙细色条 + JetBrainsMono 日期钢印 + LXGWWenKai 手记 + 1:1 PBR 微缩徽章）。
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
        // 多张相片时的错落底层实体棉纸叠层（对标 Ben Journal）
        if (memories.size > 1) {
            Box(
                modifier = Modifier
                    .widthIn(max = 308.dp)
                    .fillMaxWidth()
                    .aspectRatio(0.79f)
                    .graphicsLayer {
                        rotationZ = 2.5f
                        translationX = 10f
                        translationY = 8f
                    }
                    .shadow(
                        elevation = 10.dp,
                        shape = RoundedCornerShape(6.dp),
                        ambientColor = LifeColors.WarmShadow.copy(alpha = 0.42f),
                        spotColor = LifeColors.WarmShadow.copy(alpha = 0.42f),
                    )
                    .clip(RoundedCornerShape(6.dp))
                    .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.46f, deboss = 0.45f)
                    .border(0.9.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(6.dp))
            )
        }
        if (memories.size > 2) {
            Box(
                modifier = Modifier
                    .widthIn(max = 308.dp)
                    .fillMaxWidth()
                    .aspectRatio(0.79f)
                    .graphicsLayer {
                        rotationZ = -2.8f
                        translationX = -9f
                        translationY = 12f
                    }
                    .shadow(
                        elevation = 8.dp,
                        shape = RoundedCornerShape(6.dp),
                        ambientColor = LifeColors.WarmShadow.copy(alpha = 0.35f),
                        spotColor = LifeColors.WarmShadow.copy(alpha = 0.35f),
                    )
                    .clip(RoundedCornerShape(6.dp))
                    .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.54f, deboss = 0.4f)
                    .border(0.9.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(6.dp))
            )
        }

        val curlProgress = curlAnim.value.coerceIn(0f, 1f)

        // 当前交互银盐相纸卡
        Box(
            modifier = Modifier
                .widthIn(max = 308.dp)
                .fillMaxWidth()
                .aspectRatio(0.79f)
                .graphicsLayer {
                    cameraDistance = 14f * density
                    val tiltDragY = (dragX.value / 16f).coerceIn(-16f, 16f)
                    val tiltDragX = (-dragY.value / 20f).coerceIn(-12f, 12f)
                    rotationZ = -1.1f
                    rotationY = tiltDragY + tiltX * 4f
                    rotationX = tiltDragX - tiltY * 3f
                    translationX = dragX.value * 0.48f
                    translationY = dragY.value * 0.14f
                }
                .shadow(
                    elevation = 16.dp,
                    shape = RoundedCornerShape(6.dp),
                    ambientColor = LifeColors.WarmShadow.copy(alpha = 0.48f),
                    spotColor = LifeColors.WarmShadow.copy(alpha = 0.48f),
                )
                .clip(RoundedCornerShape(6.dp))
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
            // 底层：相纸背面（Ben Journal / Bear 极简棉纸手记排印）
            SilverHalideBack(
                memory = activeMemory,
                moment = catalogById[activeMemory.badgeId],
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
    }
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
            .border(1.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(6.dp)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 18.dp),
        ) {
            // 拍立得相片画幅
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(3.dp))
                    .background(LifeColors.WarmLinen)
                    .border(0.8.dp, LifeColors.StoneHairline, RoundedCornerShape(3.dp)),
            ) {
                AsyncImage(
                    model = File(memory.photoPath),
                    contentDescription = memory.note.ifBlank { "相片" },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = memory.note.ifBlank { dateLabel },
                    color = LifeColors.InkCharcoal,
                    fontFamily = if (memory.note.isBlank()) LifeFonts.TechMono else LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.Normal,
                    fontSize = if (memory.note.isBlank()) 12.sp else 15.sp,
                    letterSpacing = if (memory.note.isBlank()) 1.0.sp else 0.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (total > 1) {
                    Text(
                        text = "${index + 1}/$total",
                        color = LifeColors.InkMuted,
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        letterSpacing = 0.4.sp,
                    )
                }
            }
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
                drawPath(fold, color = Color(0xFFE2DDD3).copy(alpha = 0.65f))
                drawLine(
                    color = Color(0xFFB5AEA2).copy(alpha = 0.45f),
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

    // 顶部精致 4dp 单色便签色条（向日葵黄或电光爱马仕橙，对标 Ben Journal）
    val topBarColor = remember(memory.id) {
        if ((memory.id.hashCode().and(1)) == 0) LifeColors.ElectricOrange else LifeColors.SunflowerYellow
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.28f, deboss = 0.9f)
            .border(1.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(6.dp)),
    ) {
        // 顶部 4dp 高饱和单色便签色条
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
            // 顶部：JetBrainsMono 日期钢印 + 1:1 真实 PBR 微缩徽章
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
                        elevationDp = 4f,
                        modifier = Modifier.size(48.dp),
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

            // 中部：Bear / Ben Journal 风格极简棉纸手记排印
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

            // 底部：徽章名 + 轻柔翻回提示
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
 * 无照片空态（对标 Ben Journal 错落拍立得 + 真实 3D PBR 徽章实图）：
 * - 微微倾斜 -2.2° 的真实感棉纸拍立得实体相纸（AGSL PaperFiberShader + 柔和暖色弥散投影）
 * - 取景画幅内采用晴空微光渐层 (#F2F6FC -> #FFF6EC) + 纤细 1dp 精密对焦线
 * - 相纸右上角叠放 58dp 1:1 真实 3D PBR 金属徽章（直接加载 badges/first_steps_albedo.png + MedallionShader）
 * - 相纸下白边以 LXGWWenKai 写一句极简安静的「轻触快门，留住今天」
 */
@Composable
private fun EmptyPolaroidCanvas(
    tiltX: Float,
    tiltY: Float,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    val showcaseMedallion = remember {
        MomentDefinition(
            id = "showcase_first_steps",
            title = "初试蹒跚",
            rarity = "gilded",
            albedoAsset = "badges/first_steps_albedo.png",
            normalAsset = "badges/first_steps_normal.png",
        )
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .widthIn(max = 296.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    cameraDistance = 14f * density
                    rotationZ = -2.2f
                    rotationY = tiltX * 4.5f
                    rotationX = -tiltY * 3.5f
                },
        ) {
            // 微微倾斜 -2.2° 的真实棉纸拍立得实体相纸
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.79f)
                    .shadow(
                        elevation = 16.dp,
                        shape = RoundedCornerShape(6.dp),
                        ambientColor = LifeColors.WarmShadow.copy(alpha = 0.45f),
                        spotColor = LifeColors.WarmShadow.copy(alpha = 0.45f),
                    )
                    .clip(RoundedCornerShape(6.dp))
                    .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.22f, deboss = 0.85f)
                    .border(1.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(6.dp))
                    .pointerInput(onTap) {
                        detectTapGestures(onTap = { onTap() })
                    }
                    .padding(start = 15.dp, end = 15.dp, top = 15.dp, bottom = 22.dp),
            ) {
                // 晴空微光渐层 (#F2F6FC -> #FFF6EC) + 纤细 1dp 精密对焦线
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(3.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFFF2F6FC),
                                    Color(0xFFFAF7F2),
                                    Color(0xFFFFF6EC),
                                ),
                                start = Offset(0f, 0f),
                                end = Offset(600f, 900f),
                            )
                        )
                        .border(0.8.dp, Color(0xFFE6E3DC), RoundedCornerShape(3.dp)),
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val hairline = 1.dp.toPx()
                        val lineColor = LifeColors.InkCharcoal.copy(alpha = 0.10f)
                        val w3 = size.width / 3f
                        val h3 = size.height / 3f
                        // 极细三分构图参考线
                        drawLine(lineColor, Offset(w3, 0f), Offset(w3, size.height), hairline)
                        drawLine(lineColor, Offset(w3 * 2f, 0f), Offset(w3 * 2f, size.height), hairline)
                        drawLine(lineColor, Offset(0f, h3), Offset(size.width, h3), hairline)
                        drawLine(lineColor, Offset(0f, h3 * 2f), Offset(size.width, h3 * 2f), hairline)

                        // 中央 1dp 精密光学对焦框与极细十字中心点
                        val boxHalf = 28.dp.toPx()
                        val arm = 9.dp.toPx()
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        val focusColor = LifeColors.InkCharcoal.copy(alpha = 0.34f)
                        drawLine(focusColor, Offset(cx - boxHalf, cy - boxHalf), Offset(cx - boxHalf + arm, cy - boxHalf), hairline)
                        drawLine(focusColor, Offset(cx - boxHalf, cy - boxHalf), Offset(cx - boxHalf, cy - boxHalf + arm), hairline)
                        drawLine(focusColor, Offset(cx + boxHalf, cy - boxHalf), Offset(cx + boxHalf - arm, cy - boxHalf), hairline)
                        drawLine(focusColor, Offset(cx + boxHalf, cy - boxHalf), Offset(cx + boxHalf, cy - boxHalf + arm), hairline)
                        drawLine(focusColor, Offset(cx - boxHalf, cy + boxHalf), Offset(cx - boxHalf + arm, cy + boxHalf), hairline)
                        drawLine(focusColor, Offset(cx - boxHalf, cy + boxHalf), Offset(cx - boxHalf, cy + boxHalf - arm), hairline)
                        drawLine(focusColor, Offset(cx + boxHalf, cy + boxHalf), Offset(cx + boxHalf - arm, cy + boxHalf), hairline)
                        drawLine(focusColor, Offset(cx + boxHalf, cy + boxHalf), Offset(cx + boxHalf, cy + boxHalf - arm), hairline)

                        // 一枚极克制的电光橙精密对焦微点
                        drawCircle(
                            color = LifeColors.ElectricOrange.copy(alpha = 0.82f),
                            radius = 2.2.dp.toPx(),
                            center = Offset(cx, cy),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = "轻触快门，留住今天",
                    color = LifeColors.InkCharcoal.copy(alpha = 0.84f),
                    fontFamily = LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.Normal,
                    fontSize = 15.sp,
                    letterSpacing = 1.4.sp,
                    textAlign = TextAlign.Center,
                )
            }

            // 相纸右上角叠放真实 1:1 3D PBR 金属徽章（58dp，MedallionShader 实时高光）
            MedallionCoin(
                moment = showcaseMedallion,
                tiltX = tiltX,
                tiltY = tiltY,
                elevationDp = 10f,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 12.dp, y = (-14).dp)
                    .size(58.dp),
            )
        }
    }
}
