package com.lifecamera.app.ui.desk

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
import com.lifecamera.app.ui.components.MedallionCoin
import com.lifecamera.app.ui.theme.LifeColors
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Interactive 3D silver-halide photo journal stack on the walnut desk.
 * - Supports 3D drag tilt, tap to flip (rotationY 0° <-> 180°) to view back note/date/location,
 *   and horizontal swipe to switch between photos.
 * - Renders a clean minimal empty state when there are no photos yet (zero built-in samples).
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
    val flipAnim = remember { Animatable(0f) }
    val dragX = remember { Animatable(0f) }
    val dragY = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density

    LaunchedEffect(activeMemory.id) {
        isFlipped = false
        flipAnim.snapTo(0f)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp),
    ) {
        // Subtle physical deck cards underneath when multiple photos exist
        if (memories.size > 1) {
            Box(
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .fillMaxWidth()
                    .aspectRatio(0.78f)
                    .graphicsLayer {
                        rotationZ = -3.4f
                        translationX = -8f
                        translationY = 10f
                    }
                    .shadow(10.dp, RoundedCornerShape(4.dp))
                    .background(LifeColors.CottonPaperEdge, RoundedCornerShape(4.dp))
            )
        }
        if (memories.size > 2) {
            Box(
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .fillMaxWidth()
                    .aspectRatio(0.78f)
                    .graphicsLayer {
                        rotationZ = 2.6f
                        translationX = 9f
                        translationY = 6f
                    }
                    .shadow(12.dp, RoundedCornerShape(4.dp))
                    .background(Color(0xFFE9E0D1), RoundedCornerShape(4.dp))
            )
        }

        // Active 3D interactive silver-halide photo card
        val flipDegrees = flipAnim.value
        val showBack = flipDegrees > 90f

        Box(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .fillMaxWidth()
                .aspectRatio(0.78f)
                .graphicsLayer {
                    cameraDistance = 14f * density
                    val tiltDragY = (dragX.value / 16f).coerceIn(-16f, 16f)
                    val tiltDragX = (-dragY.value / 20f).coerceIn(-12f, 12f)
                    rotationY = flipDegrees + tiltDragY + tiltX * 4f
                    rotationX = tiltDragX - tiltY * 3f
                    translationX = dragX.value * 0.48f
                    translationY = dragY.value * 0.14f
                }
                .shadow(22.dp, RoundedCornerShape(4.dp), ambientColor = Color.Black, spotColor = Color.Black)
                .clip(RoundedCornerShape(4.dp))
                .background(LifeColors.CottonPaper)
                .border(1.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(4.dp))
                .pointerInput(memories.size, safeIndex) {
                    detectTapGestures(
                        onTap = {
                            tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.78f)
                            isFlipped = !isFlipped
                            scope.launch {
                                flipAnim.animateTo(
                                    targetValue = if (isFlipped) 180f else 0f,
                                    animationSpec = spring(
                                        dampingRatio = 0.72f,
                                        stiffness = Spring.StiffnessMediumLow,
                                    ),
                                )
                            }
                        }
                    )
                }
                .pointerInput(memories.size, safeIndex) {
                    detectDragGestures(
                        onDragEnd = {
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
                        },
                        onDragCancel = {
                            scope.launch { dragX.animateTo(0f, spring()) }
                            scope.launch { dragY.animateTo(0f, spring()) }
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            scope.launch {
                                dragX.snapTo((dragX.value + dragAmount.x).coerceIn(-220f, 220f))
                                dragY.snapTo((dragY.value + dragAmount.y).coerceIn(-120f, 120f))
                            }
                        }
                    )
                }
        ) {
            if (!showBack) {
                SilverHalideFront(
                    memory = activeMemory,
                    index = safeIndex,
                    total = memories.size,
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { rotationY = 180f }
                ) {
                    SilverHalideBack(
                        memory = activeMemory,
                        moment = catalogById[activeMemory.badgeId],
                        tiltX = tiltX,
                        tiltY = tiltY,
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
) {
    val dateLabel = remember(memory.timestampMillis) {
        SimpleDateFormat("yyyy.MM.dd", Locale.getDefault()).format(Date(memory.timestampMillis))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 16.dp),
    ) {
        // Recessed silver-halide photo window
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(2.dp))
                .background(Color(0xFF141210))
                .border(0.8.dp, Color(0xFFCBBFA9), RoundedCornerShape(2.dp)),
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
                fontFamily = FontFamily.Serif,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (total > 1) {
                Text(
                    text = "${index + 1} / $total",
                    color = LifeColors.InkMuted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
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
    val dateLabel = remember(memory.timestampMillis) {
        SimpleDateFormat("yyyy年MM月dd日  HH:mm", Locale.getDefault()).format(Date(memory.timestampMillis))
    }

    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = dateLabel,
                    color = LifeColors.InkMuted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                )
                if (memory.location.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = memory.location,
                        color = LifeColors.InkCharcoal,
                        fontSize = 12.sp,
                    )
                }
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

        // Ruled handwriting note lines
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
                        color = Color(0xFFD6CBB8),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1f,
                    )
                }
            }
            Text(
                text = memory.note.ifBlank { "未写手记" },
                color = LifeColors.InkCharcoal,
                fontFamily = FontFamily.Serif,
                fontSize = 16.sp,
                lineHeight = 26.sp,
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = moment?.title.orEmpty(),
                color = LifeColors.BrassDark,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
            )
            Text(
                text = "轻触翻回",
                color = LifeColors.InkMuted,
                fontSize = 11.sp,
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
            .padding(horizontal = 32.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .widthIn(max = 296.dp)
                .fillMaxWidth()
                .aspectRatio(0.78f)
                .graphicsLayer {
                    cameraDistance = 14f * density
                    rotationY = tiltX * 4f
                    rotationX = -tiltY * 3f
                }
                .shadow(20.dp, RoundedCornerShape(4.dp), ambientColor = Color.Black, spotColor = Color.Black)
                .clip(RoundedCornerShape(4.dp))
                .background(LifeColors.CottonPaper)
                .border(1.dp, LifeColors.CottonPaperEdge, RoundedCornerShape(4.dp))
                .pointerInput(onTap) {
                    detectTapGestures(onTap = { onTap() })
                }
                .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 18.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF1A1512), Color(0xFF120E0B))
                        )
                    )
                    .border(0.8.dp, Color(0xFFCBBFA9), RoundedCornerShape(2.dp)),
            ) {
                // Minimal optical framing brackets
                Canvas(modifier = Modifier.size(64.dp)) {
                    val stroke = 1.5.dp.toPx()
                    val arm = 12.dp.toPx()
                    val c = LifeColors.BrassMid.copy(alpha = 0.55f)
                    drawLine(c, Offset(0f, 0f), Offset(arm, 0f), stroke)
                    drawLine(c, Offset(0f, 0f), Offset(0f, arm), stroke)
                    drawLine(c, Offset(size.width, 0f), Offset(size.width - arm, 0f), stroke)
                    drawLine(c, Offset(size.width, 0f), Offset(size.width, arm), stroke)
                    drawLine(c, Offset(0f, size.height), Offset(arm, size.height), stroke)
                    drawLine(c, Offset(0f, size.height), Offset(0f, size.height - arm), stroke)
                    drawLine(c, Offset(size.width, size.height), Offset(size.width - arm, size.height), stroke)
                    drawLine(c, Offset(size.width, size.height), Offset(size.width, size.height - arm), stroke)
                    drawCircle(c, radius = 3.dp.toPx(), center = center)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "暂无相片",
                color = LifeColors.InkCharcoal,
                fontFamily = FontFamily.Serif,
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "轻触相机开始记录",
                color = LifeColors.InkMuted,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}
