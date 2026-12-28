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
import androidx.compose.ui.text.font.FontFamily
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
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 胡桃木工作台中央 3D 银盐相纸叠：
 * - 基于 AGSL `PageCurlShader` 实现真实 3D 圆柱物理卷页 / 掀角翻面（支持点击翻面与手指拖拽实时掀角）
 * - 基于 AGSL `PaperFiberShader` 呈现无酸棉纸纤维质感与边缘轻压痕
 * - 背面采用高定排印（等宽日期钢印、呼吸感衬线手记、1:1 微缩徽章印记）
 * - 零内置样片，空态仅呈现极简无酸棉纸暗房空相框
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
        EmptySilverHalideFrame(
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
            .padding(horizontal = 26.dp),
    ) {
        // 多张相片时的底层实体棉纸叠层
        if (memories.size > 1) {
            Box(
                modifier = Modifier
                    .widthIn(max = 314.dp)
                    .fillMaxWidth()
                    .aspectRatio(0.78f)
                    .graphicsLayer {
                        rotationZ = -3.2f
                        translationX = -8f
                        translationY = 10f
                    }
                    .shadow(
                        elevation = 10.dp,
                        shape = RoundedCornerShape(8.dp),
                        ambientColor = LifeColors.WarmShadow,
                        spotColor = LifeColors.WarmShadow,
                    )
                    .clip(RoundedCornerShape(8.dp))
                    .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.72f, deboss = 0.5f)
                    .border(0.9.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(8.dp))
            )
        }
        if (memories.size > 2) {
            Box(
                modifier = Modifier
                    .widthIn(max = 314.dp)
                    .fillMaxWidth()
                    .aspectRatio(0.78f)
                    .graphicsLayer {
                        rotationZ = 2.4f
                        translationX = 9f
                        translationY = 6f
                    }
                    .shadow(
                        elevation = 12.dp,
                        shape = RoundedCornerShape(8.dp),
                        ambientColor = LifeColors.WarmShadow,
                        spotColor = LifeColors.WarmShadow,
                    )
                    .clip(RoundedCornerShape(8.dp))
                    .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.62f, deboss = 0.5f)
                    .border(0.9.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(8.dp))
            )
        }

        val curlProgress = curlAnim.value.coerceIn(0f, 1f)

        // 当前交互银盐相纸卡
        Box(
            modifier = Modifier
                .widthIn(max = 314.dp)
                .fillMaxWidth()
                .aspectRatio(0.78f)
                .graphicsLayer {
                    cameraDistance = 14f * density
                    val tiltDragY = (dragX.value / 16f).coerceIn(-16f, 16f)
                    val tiltDragX = (-dragY.value / 20f).coerceIn(-12f, 12f)
                    rotationY = tiltDragY + tiltX * 4f
                    rotationX = tiltDragX - tiltY * 3f
                    translationX = dragX.value * 0.48f
                    translationY = dragY.value * 0.14f
                }
                .shadow(
                    elevation = 18.dp,
                    shape = RoundedCornerShape(8.dp),
                    ambientColor = LifeColors.WarmShadow,
                    spotColor = LifeColors.WarmShadow,
                )
                .clip(RoundedCornerShape(8.dp))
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
            // 底层：相纸背面（高定排印 + 无酸棉纸质感 + 1:1 微缩徽章）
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
        SimpleDateFormat("yyyy · MM · dd", Locale.getDefault()).format(Date(memory.timestampMillis))
    }
    val accentPalette = listOf(LifeColors.KleinBlue, LifeColors.CoralCandy, LifeColors.MintJade)
    val accentColor = accentPalette[index % accentPalette.size]

    Box(
        modifier = Modifier
            .fillMaxSize()
            .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.34f, deboss = 1f)
            .border(1.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(8.dp)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 15.dp, end = 15.dp, top = 15.dp, bottom = 18.dp),
        ) {
            // 内凹拍立得相片画幅
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFFF1EAE0))
                    .border(0.8.dp, Color(0xFFE2D5C3), RoundedCornerShape(4.dp)),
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    // 灵动多巴胺彩色小标签色点
                    Box(
                        modifier = Modifier
                            .size(width = 6.dp, height = 14.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(accentColor),
                    )
                    Text(
                        text = memory.note.ifBlank { dateLabel },
                        color = LifeColors.InkNavy,
                        fontFamily = if (memory.note.isBlank()) FontFamily.Monospace else FontFamily.Serif,
                        fontWeight = FontWeight.Medium,
                        fontSize = if (memory.note.isBlank()) 12.sp else 14.sp,
                        letterSpacing = if (memory.note.isBlank()) 1.2.sp else 0.4.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (total > 1) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(accentColor.copy(alpha = 0.12f))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "${index + 1} / $total",
                            color = accentColor,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp,
                            letterSpacing = 0.5.sp,
                        )
                    }
                }
            }
        }

        // 右下角极克制的掀角折痕微提示（零多余文案）
        if (showCornerCue) {
            Canvas(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(20.dp)
            ) {
                val fold = Path().apply {
                    moveTo(size.width, size.height * 0.35f)
                    lineTo(size.width * 0.35f, size.height)
                    lineTo(size.width, size.height)
                    close()
                }
                drawPath(fold, color = Color(0xFFD6C9B4).copy(alpha = 0.55f))
                drawLine(
                    color = Color(0xFF9C8D78).copy(alpha = 0.38f),
                    start = Offset(size.width, size.height * 0.35f),
                    end = Offset(size.width * 0.35f, size.height),
                    strokeWidth = 0.9.dp.toPx(),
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
        SimpleDateFormat("yyyy · MM · dd", Locale.getDefault()).format(Date(memory.timestampMillis))
    }
    val timeStamp = remember(memory.timestampMillis) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(memory.timestampMillis))
    }

    val stampAccent = remember(memory.id) {
        val accents = listOf(LifeColors.KleinBlue, LifeColors.CoralCandy, LifeColors.MintJade)
        accents[(memory.id.hashCode().and(0x7fffffff)) % accents.size]
    }

    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxSize()
            .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.40f, deboss = 1f)
            .border(1.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(8.dp))
            .padding(horizontal = 22.dp, vertical = 22.dp),
    ) {
        // 顶部：多巴胺彩色日期钢印 + 1:1 微缩徽章印记
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(stampAccent.copy(alpha = 0.12f))
                        .border(0.8.dp, stampAccent.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = dateStamp,
                        color = stampAccent,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 1.2.sp,
                    )
                }
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = if (memory.location.isNotBlank()) "$timeStamp  ·  ${memory.location}" else timeStamp,
                    color = LifeColors.InkMuted,
                    fontFamily = FontFamily.Monospace,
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

        // 极细暗压分隔线
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp)
                .height(0.8.dp)
                .background(Color(0xFFD5C8B4)),
        )

        // 中部：高定留白手记区（柔和棉纸细横线 + 呼吸感衬线中文）
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(vertical = 18.dp),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val lines = 5
                val step = size.height / (lines + 1)
                for (i in 1..lines) {
                    val y = step * i
                    drawLine(
                        color = Color(0xFFD9CEBC).copy(alpha = 0.65f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 0.9f,
                    )
                }
            }
            Text(
                text = memory.note.ifBlank { "未写手记" },
                color = if (memory.note.isBlank()) LifeColors.InkMuted else LifeColors.InkCharcoal,
                fontFamily = FontFamily.Serif,
                fontSize = 16.sp,
                lineHeight = 28.sp,
                letterSpacing = 0.6.sp,
            )
        }

        // 底部：多巴胺彩色衬线印记名 + 克制翻回提示
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = moment?.title.orEmpty(),
                color = stampAccent,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                letterSpacing = 1.2.sp,
            )
            Text(
                text = "掀角翻回",
                color = LifeColors.InkMuted.copy(alpha = 0.85f),
                fontFamily = FontFamily.Serif,
                fontSize = 11.sp,
                letterSpacing = 0.8.sp,
            )
        }
    }
}

@Composable
private fun EmptySilverHalideFrame(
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
            .padding(horizontal = 30.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .widthIn(max = 302.dp)
                .fillMaxWidth()
                .aspectRatio(0.78f)
                .graphicsLayer {
                    cameraDistance = 14f * density
                    rotationY = tiltX * 4f
                    rotationX = -tiltY * 3f
                }
                .shadow(
                    elevation = 18.dp,
                    shape = RoundedCornerShape(10.dp),
                    ambientColor = LifeColors.WarmShadow,
                    spotColor = LifeColors.WarmShadow,
                )
                .clip(RoundedCornerShape(10.dp))
                .cottonPaperBackground(tiltX = tiltX, tiltY = tiltY, warmth = 0.34f, deboss = 1f)
                .border(1.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(10.dp))
                .pointerInput(onTap) {
                    detectTapGestures(onTap = { onTap() })
                }
                .padding(start = 15.dp, end = 15.dp, top = 15.dp, bottom = 20.dp),
        ) {
            // 明亮清透的晴空薄荷/暖阳微光磨砂窗口（彻底告别大黑块）
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color(0xFFE8F4FF),
                                Color(0xFFF2F9F6),
                                Color(0xFFFFF2DE),
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(600f, 900f),
                        )
                    )
                    .border(1.dp, Color(0xFFD6E4F0), RoundedCornerShape(6.dp)),
            ) {
                // 克莱因蓝对焦角标 + 电光橙中心对焦点
                Canvas(modifier = Modifier.size(72.dp)) {
                    val stroke = 2.dp.toPx()
                    val arm = 14.dp.toPx()
                    val bracketColor = LifeColors.KleinBlue.copy(alpha = 0.85f)
                    drawLine(bracketColor, Offset(0f, 0f), Offset(arm, 0f), stroke)
                    drawLine(bracketColor, Offset(0f, 0f), Offset(0f, arm), stroke)
                    drawLine(bracketColor, Offset(size.width, 0f), Offset(size.width - arm, 0f), stroke)
                    drawLine(bracketColor, Offset(size.width, 0f), Offset(size.width, arm), stroke)
                    drawLine(bracketColor, Offset(0f, size.height), Offset(arm, size.height), stroke)
                    drawLine(bracketColor, Offset(0f, size.height), Offset(0f, size.height - arm), stroke)
                    drawLine(bracketColor, Offset(size.width, size.height), Offset(size.width - arm, size.height), stroke)
                    drawLine(bracketColor, Offset(size.width, size.height), Offset(size.width, size.height - arm), stroke)
                    drawCircle(
                        color = LifeColors.ElectricOrange.copy(alpha = 0.22f),
                        radius = 10.dp.toPx(),
                        center = center,
                    )
                    drawCircle(
                        color = LifeColors.ElectricOrange,
                        radius = 3.5.dp.toPx(),
                        center = center,
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "暂无相片",
                color = LifeColors.InkNavy,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                letterSpacing = 1.6.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = "轻触相机开始记录",
                color = LifeColors.InkMuted,
                fontFamily = FontFamily.Serif,
                fontSize = 12.sp,
                letterSpacing = 0.8.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}
