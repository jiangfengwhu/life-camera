package com.lifecamera.app.ui.relicbox

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.exponentialDecay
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.data.UnlockedBadge
import com.lifecamera.app.shaders.MetalFinish
import com.lifecamera.app.shaders.brushedMetalBackground
import com.lifecamera.app.shaders.starlightHeadlinerBackground
import com.lifecamera.app.ui.components.MedallionCoin
import com.lifecamera.app.ui.components.RecessedCircularWell
import com.lifecamera.app.ui.components.TactileDarkPillButton
import com.lifecamera.app.ui.motion.LifeCameraMotion
import com.lifecamera.app.ui.theme.LifeColors
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal object BadgeInspectorContract {
    fun resolveLinkedMemoryId(
        badge: UnlockedBadge,
        memories: List<MemoryRecord>,
    ): String? {
        if (memories.isEmpty()) return null
        if (badge.memoryId.isNotBlank() && memories.any { it.id == badge.memoryId }) {
            return badge.memoryId
        }
        return memories.firstOrNull { it.badgeId == badge.badgeId }?.id
    }

    fun resolveStoryCopy(moment: MomentDefinition): String {
        val raw = moment.poeticInscription.trim()
        if (raw.isNotEmpty()) return raw
        return "这一瞬的光影和心情，都被这枚「${moment.title}」徽章悄悄珍藏好啦 ✨"
    }

    fun normalizeAngleDeg(rotYDeg: Float): Int {
        val mod = ((rotYDeg % 360f) + 360f) % 360f
        return mod.roundToInt() % 360
    }

    fun formatRotationAngleLabel(rotYDeg: Float): String {
        val angle = normalizeAngleDeg(rotYDeg)
        val face = if (LifeCameraMotion.isBadgeBackFaceVisible(rotYDeg)) "背面铭文" else "正面浮雕"
        return "360° 检视 · $face · ${angle}°"
    }
}

private data class CollectedBadgeEntry(
    val moment: MomentDefinition,
    val inscriptionYear: String,
    val linkedMemoryId: String?,
)

private fun formatUnlockYear(timestampMillis: Long): String {
    if (timestampMillis <= 0L) return "2026"
    return runCatching {
        SimpleDateFormat("yyyy", Locale.US).format(Date(timestampMillis))
    }.getOrDefault("2026")
}

/**
 * 日韩潮玩收藏盒 / 轻透亚克力奶油陈列盘：
 * - 置于清爽日光奶油工作台上的轻透奶白亚克力收藏盒（#FFFFFF → #FAF9F6，30dp 圆角，细腻柔光外影）
 * - 展开动效与展墙右上角徽章胶囊空间同源
 * - 顶栏：左上微标「LIFE CAMERA」+ 主标题「我的徽章」+ 清爽现代胶囊「已收集 N 枚」+ 右侧利落「收起」
 * - 内部雾面奶白亚克力下沉展盘：始终渲染完整 3×3（至少 9 个展位）RecessedCircularWell 柔和凹槽矩阵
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
    memories: List<MemoryRecord> = emptyList(),
    onViewPhoto: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    val clamped = openProgress.coerceIn(0f, 1f)

    // 连续可逆 3D 机械开匣动效（零 fadeIn/fadeOut）
    val trayLift = ((clamped - 0.12f) / 0.88f).coerceIn(0f, 1f)
    val lidAngle = ((clamped - 0.15f) / 0.65f).coerceIn(0f, 1f) * -118f
    val latchOffset = (clamped / 0.28f).coerceIn(0f, 1f) * 16f

    var inspectingEntry by remember { mutableStateOf<CollectedBadgeEntry?>(null) }
    val inspectAnim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var timeSeconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val startNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                timeSeconds = ((now - startNanos) / 1_000_000_000.0).toFloat()
            }
        }
    }

    // 严格按 badgeId 去重，并绑定真实解锁年份与对应照片 ID 用于 3D 检视与直达原片
    val collectedEntries = remember(unlockedBadges, catalogById, memories) {
        unlockedBadges
            .distinctBy { it.badgeId }
            .mapNotNull { badge ->
                val moment = catalogById[badge.badgeId] ?: return@mapNotNull null
                CollectedBadgeEntry(
                    moment = moment,
                    inscriptionYear = formatUnlockYear(badge.unlockedAtMillis),
                    linkedMemoryId = BadgeInspectorContract.resolveLinkedMemoryId(badge, memories),
                )
            }
    }

    // 始终补齐至至少 9 个展位（3×3 完整矩阵），超过 9 枚时按 3 列整行补齐，绝不暴露总库上限
    val displaySlots = remember(collectedEntries) {
        val minSlots = 9
        val targetCount = if (collectedEntries.size <= minSlots) {
            minSlots
        } else {
            ((collectedEntries.size + 2) / 3) * 3
        }
        List<CollectedBadgeEntry?>(targetCount) { idx -> collectedEntries.getOrNull(idx) }
    }

    fun dismissInspector() {
        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.TICK)
        scope.launch {
            inspectAnim.animateTo(
                0f,
                spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMedium),
            )
            inspectingEntry = null
        }
    }

    // 优先处理赏析浮层返回，再处理收藏盒收起返回
    BackHandler(enabled = clamped > 0.05f) {
        if (inspectingEntry != null) {
            dismissInspector()
        } else {
            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
            onClose()
        }
    }

    val caseShape = RoundedCornerShape(30.dp)
    val trayShape = RoundedCornerShape(22.dp)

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
                // 空间同源：从展墙右上角黄铜徽章铭牌处展开与收回
                translationX = (1f - clamped) * size.width * 0.34f
                translationY = (1f - clamped) * -size.height * 0.40f
            }
            .starlightHeadlinerBackground(timeSeconds = timeSeconds, tiltX = tiltX, tiltY = tiltY, dimAmount = 0.08f)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // 纯黑黑曜石丝绒高定徽章陈列盒（#0A0B0E → #020204，零蓝灰断层 + 极细黑曜石银边）
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .graphicsLayer {
                    translationY = (1f - trayLift) * 56f
                }
                .shadow(
                    elevation = 24.dp,
                    shape = caseShape,
                    ambientColor = Color.Black.copy(alpha = 0.68f),
                    spotColor = Color.Black.copy(alpha = 0.58f),
                )
                .clip(caseShape)
                .drawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF0A0B0E),
                                Color(0xFF050608),
                                Color(0xFF020204),
                            ),
                            startY = 0f,
                            endY = size.height,
                        )
                    )
                }
                .border(
                    width = 1.15.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF282A32).copy(alpha = 0.86f),
                            Color(0xFF191A20).copy(alpha = 0.72f),
                            Color(0xFF111216).copy(alpha = 0.88f),
                        )
                    ),
                    shape = caseShape,
                )
                .pointerInput(Unit) {
                    // 严格消费盒体内部空白点击，防止误触发收起或穿透底层工作台
                    detectTapGestures { }
                }
                .padding(horizontal = 18.dp, vertical = 18.dp),
        ) {
            // 顶栏：左上微标「LIFE CAMERA」+ 主标题「我的徽章」+ 现代胶囊「已收集 N 枚」+ 右侧利落「收起」
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
            ) {
                Column {
                    Text(
                        text = "LIFE CAMERA",
                        color = Color(0xFF848690),
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.Medium,
                        fontSize = 10.sp,
                        letterSpacing = 1.2.sp,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "我的徽章",
                            color = Color(0xFFF6F6F9),
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp,
                            letterSpacing = 0.6.sp,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        MuseumBrassCountPlaque(
                            count = collectedEntries.size,
                        )
                    }
                }

                TactileDarkPillButton(
                    label = "收起",
                    onClick = {
                        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                        onClose()
                    },
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 纯黑黑曜石天鹅绒下沉展盘（#060609 → #010103，衬托 3D 金属与宝石徽章的高光立体感）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(trayShape)
                    .drawBehind {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF060609),
                                    Color(0xFF030305),
                                    Color(0xFF010103),
                                ),
                                startY = 0f,
                                endY = size.height,
                            )
                        )
                        // 顶部深邃黑曜石内凹阴影
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.48f),
                                    Color.Transparent,
                                ),
                                startY = 0f,
                                endY = 18.dp.toPx(),
                            ),
                            size = Size(size.width, 18.dp.toPx()),
                        )
                    }
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF1A1B21).copy(alpha = 0.92f),
                                Color(0xFF24262E).copy(alpha = 0.56f),
                            )
                        ),
                        shape = trayShape,
                    ),
            ) {
                // 始终渲染完整 3×3 下沉圆形展槽矩阵，顶部收敛至均衡舒朗的 22.dp 留白，让第一排 3D 徽章紧致呈现于首屏黄金视觉区
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 22.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(
                        items = displaySlots,
                        key = { index, entry -> entry?.moment?.id ?: "empty_well_$index" },
                    ) { _, entry ->
                        if (entry != null) {
                            UnlockedBadgeSlotCard(
                                entry = entry,
                                tiltX = tiltX,
                                tiltY = tiltY,
                                onClick = {
                                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.7f)
                                    inspectingEntry = entry
                                    scope.launch {
                                        inspectAnim.snapTo(0f)
                                        inspectAnim.animateTo(
                                            1f,
                                            LifeCameraMotion.BadgeHeroScaleSpring,
                                        )
                                    }
                                },
                            )
                        } else {
                            // 未解锁空槽：纯黑天鹅绒内凹硬币展示坑（深邃内阴影 AO + 极细暗香槟金属内圈 + 克制微弱 `+` 压印刻痕）
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                RecessedCircularWell(
                                    wellPadding = 9.dp,
                                    darkVelvet = true,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(CircleShape)
                                            .drawBehind {
                                                val r = size.minDimension * 0.5f
                                                // 1. 纯黑天鹅绒坑底（中心极微柔绒面漫反射 → 边缘沉入纯黑 #010102）
                                                drawCircle(
                                                    brush = Brush.radialGradient(
                                                        colors = listOf(
                                                            Color(0xFF0A0A0D),
                                                            Color(0xFF040406),
                                                            Color(0xFF010102),
                                                        ),
                                                        center = Offset(size.width * 0.54f, size.height * 0.56f),
                                                        radius = size.minDimension * 0.62f,
                                                    ),
                                                )
                                                // 2. 深邃内壁方向性 AO 阴影（左上压深，强化硬币坑立体下陷感）
                                                drawCircle(
                                                    brush = Brush.radialGradient(
                                                        colorStops = arrayOf(
                                                            0.00f to Color.Transparent,
                                                            0.58f to Color.Transparent,
                                                            0.84f to Color.Black.copy(alpha = 0.58f),
                                                            1.00f to Color.Black.copy(alpha = 0.88f),
                                                        ),
                                                        center = Offset(size.width * 0.60f, size.height * 0.60f),
                                                        radius = r * 1.15f,
                                                    ),
                                                )
                                                // 3. 极细暗香槟金属内圈（精准勾勒硬币展示槽内沿）
                                                val ringStroke = 0.95.dp.toPx()
                                                drawCircle(
                                                    brush = Brush.linearGradient(
                                                        colors = listOf(
                                                            Color(0xFF5A4C36).copy(alpha = 0.42f),
                                                            Color(0xFF8C7755).copy(alpha = 0.30f),
                                                            Color(0xFFCBB68E).copy(alpha = 0.48f),
                                                        ),
                                                        start = Offset(size.width * 0.14f, size.height * 0.14f),
                                                        end = Offset(size.width * 0.86f, size.height * 0.86f),
                                                    ),
                                                    radius = r * 0.78f,
                                                    center = center,
                                                    style = Stroke(width = ringStroke),
                                                )
                                                // 4. 克制微弱 `+` 压印刻痕（带 0.6dp 暗影营造细微蚀刻深度）
                                                val arm = 4.8.dp.toPx()
                                                val sw = 1.15.dp.toPx()
                                                val shadowOffset = 0.6.dp.toPx()
                                                drawLine(
                                                    color = Color.Black.copy(alpha = 0.75f),
                                                    start = Offset(center.x - arm, center.y + shadowOffset),
                                                    end = Offset(center.x + arm, center.y + shadowOffset),
                                                    strokeWidth = sw,
                                                    cap = StrokeCap.Round,
                                                )
                                                drawLine(
                                                    color = Color.Black.copy(alpha = 0.75f),
                                                    start = Offset(center.x, center.y - arm + shadowOffset),
                                                    end = Offset(center.x, center.y + arm + shadowOffset),
                                                    strokeWidth = sw,
                                                    cap = StrokeCap.Round,
                                                )
                                                val markColor = Color(0xFF9C8969).copy(alpha = 0.46f)
                                                drawLine(
                                                    color = markColor,
                                                    start = Offset(center.x - arm, center.y),
                                                    end = Offset(center.x + arm, center.y),
                                                    strokeWidth = sw,
                                                    cap = StrokeCap.Round,
                                                )
                                                drawLine(
                                                    color = markColor,
                                                    start = Offset(center.x, center.y - arm),
                                                    end = Offset(center.x, center.y + arm),
                                                    strokeWidth = sw,
                                                    cap = StrokeCap.Round,
                                                )
                                            },
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "等你发现",
                                    color = Color(0xFF7B7D86),
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 暖白陶瓷 3D 铰链盒盖（绕顶部轴旋转 0° -> -118°）
        if (lidAngle > -92f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .graphicsLayer {
                        cameraDistance = 16f * density
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        rotationX = lidAngle
                    }
                    .shadow(
                        elevation = 16.dp,
                        shape = caseShape,
                        ambientColor = LifeColors.WarmShadow.copy(alpha = 0.36f),
                        spotColor = LifeColors.WarmShadow.copy(alpha = 0.36f),
                    )
                    .clip(caseShape)
                    .brushedMetalBackground(
                        finish = MetalFinish.OBSIDIAN_STEEL,
                        lightOffset = 0.18f,
                        tiltX = tiltX,
                        tiltY = tiltY,
                    )
                    .border(1.2.dp, Color(0xFF24262E), caseShape),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val claspW = 56.dp.toPx()
                    val claspH = 18.dp.toPx()
                    drawRoundRect(
                        color = LifeColors.MatteAluminum,
                        topLeft = Offset((size.width - claspW) / 2f, size.height - claspH - 22.dp.toPx() + latchOffset),
                        size = Size(claspW, claspH),
                        cornerRadius = CornerRadius(9.dp.toPx()),
                    )
                    drawCircle(
                        color = LifeColors.ElectricOrange,
                        radius = 3.dp.toPx(),
                        center = Offset(size.width * 0.5f, size.height - claspH * 0.5f - 22.dp.toPx() + latchOffset),
                    )
                }
            }
        }

        // 3D 纯黑星空 360° 徽章检视台
        val activeInspect = inspectingEntry
        if (activeInspect != null && inspectAnim.value > 0.01f) {
            MedallionInspectorOverlay(
                moment = activeInspect.moment,
                inscriptionYear = activeInspect.inscriptionYear,
                linkedMemoryId = activeInspect.linkedMemoryId,
                timeSeconds = timeSeconds,
                liftProgress = inspectAnim.value,
                gyroTiltX = tiltX,
                gyroTiltY = tiltY,
                tactile = tactile,
                onDismiss = { dismissInspector() },
                onViewPhoto = { memoryId ->
                    inspectingEntry = null
                    scope.launch { inspectAnim.snapTo(0f) }
                    onViewPhoto(memoryId)
                },
            )
        }
    }
}

/**
 * 已解锁徽章卡片：扩大点击响应区覆盖整枚徽章槽位、标题与稀有度微标，并补充轻快按压缩放回弹（0.95f -> 1.0f）。
 */
@Composable
private fun UnlockedBadgeSlotCard(
    entry: CollectedBadgeEntry,
    tiltX: Float,
    tiltY: Float,
    onClick: () -> Unit,
) {
    val moment = entry.moment
    val rarity = moment.resolvedRarity()
    val pressScale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val latestOnClick by rememberUpdatedState(onClick)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val s = pressScale.value
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape(18.dp))
            .pointerInput(moment.id) {
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            pressScale.animateTo(
                                targetValue = 0.95f,
                                animationSpec = spring(dampingRatio = 0.72f, stiffness = 1200f),
                            )
                        }
                        tryAwaitRelease()
                        scope.launch {
                            pressScale.animateTo(
                                targetValue = 1.0f,
                                animationSpec = spring(dampingRatio = 0.55f, stiffness = 480f),
                            )
                        }
                    },
                    onTap = { latestOnClick() },
                )
            }
            .padding(horizontal = 4.dp, vertical = 4.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .border(
                    width = 1.5.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            rarity.highlightRim.copy(alpha = 0.92f),
                            rarity.plaqueBorder.copy(alpha = 0.78f),
                            rarity.highlightRim.copy(alpha = 0.55f),
                        ),
                    ),
                    shape = CircleShape,
                ),
        ) {
            RecessedCircularWell(
                wellPadding = 7.dp,
                darkVelvet = true,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                            // 珠宝展柜顶置微聚光高光晕，衬托深色绒面上 3D 金属徽章的璀璨质感
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        rarity.highlightRim.copy(alpha = 0.34f),
                                        rarity.plaqueBorder.copy(alpha = 0.14f),
                                        Color.Transparent,
                                    ),
                                    center = Offset(size.width * 0.44f, size.height * 0.36f),
                                    radius = size.minDimension * 0.62f,
                                ),
                                radius = size.minDimension * 0.62f,
                                center = Offset(size.width * 0.44f, size.height * 0.36f),
                            )
                        },
                ) {
                    MedallionCoin(
                        moment = moment,
                        tiltX = tiltX,
                        tiltY = tiltY,
                        elevationDp = 8f,
                        inscriptionYear = entry.inscriptionYear,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = moment.title,
            color = Color(0xFFF6F7FB),
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(3.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .border(0.9.dp, rarity.plaqueBorder.copy(alpha = 0.75f), RoundedCornerShape(999.dp))
                .padding(horizontal = 7.dp, vertical = 1.dp),
        ) {
            Text(
                text = rarity.displayName,
                color = rarity.highlightRim,
                fontWeight = FontWeight.SemiBold,
                fontSize = 9.sp,
                letterSpacing = 0.5.sp,
                maxLines = 1,
            )
        }
    }
}

/**
 * 清爽现代 `已收集 N 枚` 收藏计数胶囊：
 * - 0 枚时呈雾面浅白胶囊态，干净不抢戏
 * - ≥1 枚时呈利落炭黑胶囊 + 日光橘多巴胺圆点 + 清爽白字
 */
@Composable
private fun MuseumBrassCountPlaque(
    count: Int,
) {
    val isSubtle = count == 0
    val shape = RoundedCornerShape(999.dp)
    val bgColor = if (isSubtle) Color(0xFF0C0D11) else Color(0xFF14151B)
    val borderColor = if (isSubtle) Color(0xFF21222A) else Color(0xFF32343F)
    val dotColor = if (isSubtle) Color(0xFF6E707A) else Color(0xFFFF6B3D)
    val textColor = if (isSubtle) Color(0xFF9C9EA8) else Color(0xFFF6F6F9)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(shape)
            .background(bgColor)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 11.dp, vertical = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(5.5.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "已收集 $count 枚",
            color = textColor,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            letterSpacing = 0.4.sp,
        )
    }
}

/**
 * 纯黑星空 3D 360° 徽章检视台（对标 Apple Fitness + Any Distance 顶级收藏品赏析体验）：
 * - 打开瞬间弹簧丝滑弹出，并以 cameraDistance = 12f * density 执行 0° → 360° Y 轴金属展转
 * - 背景采用纯黑劳斯莱斯星空顶（#010102）+ 7 档稀有度专属光效光晕与轨道星芒
 * - 支持手指 360° 自由拨动旋转、惯性甩转与双击 180° 翻面（跨过正反面触发精致触觉刻度）
 * - 展示活泼有趣的场景故事文案，并提供「看看这张照片 →」一键直达对应照片详情页
 */
@Composable
private fun MedallionInspectorOverlay(
    moment: MomentDefinition,
    inscriptionYear: String,
    linkedMemoryId: String?,
    timeSeconds: Float,
    liftProgress: Float,
    gyroTiltX: Float,
    gyroTiltY: Float,
    tactile: TactileEngine,
    onDismiss: () -> Unit,
    onViewPhoto: (String) -> Unit,
) {
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val rotYAnim = remember { Animatable(0f) }
    val rotXAnim = remember { Animatable(0f) }
    val inspectRarity = remember(moment.rarity) { moment.resolvedRarity() }
    val storyCopy = remember(moment.id, moment.poeticInscription, moment.title) {
        BadgeInspectorContract.resolveStoryCopy(moment)
    }

    // 入场瞬间执行 0° → 360° Y 轴翻转（+580ms 约 +6° 过冲，+720ms 稳定定格）
    LaunchedEffect(moment.id) {
        rotYAnim.snapTo(0f)
        rotXAnim.snapTo(0f)
        rotYAnim.animateTo(
            targetValue = 360f,
            animationSpec = LifeCameraMotion.BadgeRevealSpinSpring,
        )
    }

    val currentRotY = rotYAnim.value
    val currentRotX = (rotXAnim.value - gyroTiltY * 10f).coerceIn(-28f, 28f)
    val sweepBoost = LifeCameraMotion.computeBadgeSweepBoost(currentRotY)
    val tierRatio = inspectRarity.ordinal / 6f

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                cameraDistance = 12f * density
                val p = liftProgress.coerceIn(0f, 1.15f)
                translationY = (1f - p) * size.height * 0.42f
                val s = 0.45f + 0.55f * p
                scaleX = s
                scaleY = s
            }
            .starlightHeadlinerBackground(
                timeSeconds = timeSeconds,
                tiltX = gyroTiltX,
                tiltY = gyroTiltY,
                dimAmount = 0.02f,
            )
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onDismiss() })
            }
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(moment.id) {
                    // 消费卡片区域点击，避免误触背景关闭
                    detectTapGestures { }
                },
        ) {
            // 顶部实时 360° 旋转状态微标
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF0A0B10).copy(alpha = 0.86f))
                    .border(
                        width = 0.9.dp,
                        color = inspectRarity.plaqueBorder.copy(alpha = 0.46f),
                        shape = RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(
                    text = BadgeInspectorContract.formatRotationAngleLabel(currentRotY),
                    color = Color(0xFFB5BAC6),
                    fontFamily = LifeFonts.TechMono,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.sp,
                    letterSpacing = 0.9.sp,
                )
            }

            // 3D 360° 纯黑星空检视舞台：7 档稀有度专属光环、星芒与底座浮光 + 可自由旋转实体徽章
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(276.dp),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.48f
                    val baseR = size.minDimension * 0.46f
                    val breath = 0.5f + 0.5f * sin(timeSeconds * 1.9f)
                    val auraAlpha = (0.20f + 0.24f * tierRatio) * (0.86f + 0.14f * breath)

                    // 1. 7 档稀有度专属主光晕（中心柔光 → 外缘自然融入 #010102 纯黑星空）
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                inspectRarity.auraPrimary.copy(alpha = auraAlpha),
                                inspectRarity.auraSecondary.copy(alpha = auraAlpha * 0.52f),
                                Color.Transparent,
                            ),
                            center = Offset(cx, cy),
                            radius = baseR * 1.18f,
                        ),
                        radius = baseR * 1.18f,
                        center = Offset(cx, cy),
                    )

                    // 2. 轨道星光光环（随时间与手指旋转缓慢流转）
                    val orbitR = baseR * 0.94f
                    val orbitStroke = (1.1f + 0.8f * tierRatio).dp.toPx()
                    drawCircle(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                Color.Transparent,
                                inspectRarity.highlightRim.copy(alpha = 0.18f + 0.34f * tierRatio),
                                inspectRarity.sparkleColor.copy(alpha = 0.30f + 0.42f * tierRatio),
                                Color.Transparent,
                                inspectRarity.auraPrimary.copy(alpha = 0.16f + 0.24f * tierRatio),
                                Color.Transparent,
                            ),
                            center = Offset(cx, cy),
                        ),
                        radius = orbitR,
                        center = Offset(cx, cy),
                        style = Stroke(width = orbitStroke),
                    )

                    // 3. 高阶稀有度专属放射星芒与环绕星尘粒子
                    val rayCount = 6 + inspectRarity.ordinal * 2
                    val spinRad = (timeSeconds * (0.22f + 0.28f * tierRatio)) +
                        (currentRotY * (PI.toFloat() / 180f) * 0.28f)
                    for (i in 0 until rayCount) {
                        val theta = spinRad + (i.toFloat() / rayCount) * (2f * PI.toFloat())
                        val twinkle = 0.45f + 0.55f * sin(timeSeconds * 2.6f + i * 1.3f)
                        val innerR = baseR * 0.78f
                        val outerR = baseR * (0.96f + 0.14f * tierRatio * twinkle)
                        drawLine(
                            color = inspectRarity.sparkleColor.copy(
                                alpha = (0.08f + 0.22f * tierRatio) * twinkle,
                            ),
                            start = Offset(cx + cos(theta) * innerR, cy + sin(theta) * innerR),
                            end = Offset(cx + cos(theta) * outerR, cy + sin(theta) * outerR),
                            strokeWidth = (0.9f + 0.5f * inspectRarity.prismFactor).dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        if (inspectRarity.prismFactor >= 0.25f) {
                            val dotR = baseR * (0.92f + 0.09f * sin(timeSeconds * 1.7f + i * 2.1f))
                            drawCircle(
                                color = inspectRarity.sparkleColor.copy(alpha = 0.48f * twinkle),
                                radius = (1.3f + 1.1f * inspectRarity.prismFactor).dp.toPx(),
                                center = Offset(cx + cos(theta + 0.18f) * dotR, cy + sin(theta + 0.18f) * dotR),
                            )
                        }
                    }

                    // 4. 底部悬空底座柔光投影（强化实体金属徽章在纯黑空间中的悬浮感）
                    val pedestalW = baseR * 1.24f
                    val pedestalH = 18.dp.toPx()
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                inspectRarity.auraPrimary.copy(alpha = 0.26f + 0.18f * tierRatio),
                                Color.Black.copy(alpha = 0.42f),
                                Color.Transparent,
                            ),
                            center = Offset(cx, size.height - pedestalH * 0.65f),
                            radius = pedestalW * 0.55f,
                        ),
                        topLeft = Offset(cx - pedestalW * 0.5f, size.height - pedestalH * 1.15f),
                        size = Size(pedestalW, pedestalH),
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(236.dp)
                        .pointerInput(moment.id) {
                            detectTapGestures(
                                onDoubleTap = {
                                    tactile.haptic(HapticCue.TICK)
                                    scope.launch {
                                        val snapped = LifeCameraMotion.snapBadgeAngleToNearestFace(rotYAnim.value)
                                        rotYAnim.animateTo(
                                            targetValue = snapped + 180f,
                                            animationSpec = LifeCameraMotion.BadgeFlingSnapSpring,
                                        )
                                    }
                                },
                            )
                        }
                        .pointerInput(moment.id) {
                            val velocityTracker = VelocityTracker()
                            var lastBackFace = LifeCameraMotion.isBadgeBackFaceVisible(rotYAnim.value)
                            detectDragGestures(
                                onDragStart = {
                                    velocityTracker.resetTracking()
                                    lastBackFace = LifeCameraMotion.isBadgeBackFaceVisible(rotYAnim.value)
                                    scope.launch {
                                        rotYAnim.stop()
                                        rotXAnim.stop()
                                    }
                                },
                                onDragEnd = {
                                    val velocityPx = velocityTracker.calculateVelocity().x
                                    val velocityDp = velocityPx / density
                                    val badgeWidthPx = size.width.coerceAtLeast(1).toFloat()
                                    val angularVelocityDegPerSec = (velocityPx / badgeWidthPx) * 210f

                                    scope.launch {
                                        if (abs(velocityDp) > LifeCameraMotion.BadgeFlingThresholdDp) {
                                            tactile.haptic(HapticCue.TICK)
                                            rotYAnim.animateDecay(
                                                initialVelocity = angularVelocityDegPerSec,
                                                animationSpec = exponentialDecay(
                                                    frictionMultiplier = LifeCameraMotion.BadgeFlingFriction,
                                                ),
                                            )
                                        }
                                        val snapped = LifeCameraMotion.snapBadgeAngleToNearestFace(rotYAnim.value)
                                        rotYAnim.animateTo(
                                            targetValue = snapped,
                                            animationSpec = LifeCameraMotion.BadgeFlingSnapSpring,
                                        )
                                    }
                                    scope.launch {
                                        rotXAnim.animateTo(
                                            targetValue = 0f,
                                            animationSpec = LifeCameraMotion.BadgeFlingSnapSpring,
                                        )
                                    }
                                },
                                onDragCancel = {
                                    scope.launch {
                                        val snapped = LifeCameraMotion.snapBadgeAngleToNearestFace(rotYAnim.value)
                                        rotYAnim.animateTo(snapped, LifeCameraMotion.BadgeFlingSnapSpring)
                                    }
                                    scope.launch {
                                        rotXAnim.animateTo(0f, LifeCameraMotion.BadgeFlingSnapSpring)
                                    }
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    val badgeWidthPx = size.width.coerceAtLeast(1).toFloat()
                                    val badgeHeightPx = size.height.coerceAtLeast(1).toFloat()
                                    val deltaYDeg = (dragAmount.x / badgeWidthPx) * 225f
                                    val deltaXDeg = (-dragAmount.y / badgeHeightPx) * 44f
                                    val nextRotY = rotYAnim.value + deltaYDeg
                                    val nowBackFace = LifeCameraMotion.isBadgeBackFaceVisible(nextRotY)
                                    if (nowBackFace != lastBackFace) {
                                        lastBackFace = nowBackFace
                                        tactile.haptic(HapticCue.TICK)
                                    }
                                    scope.launch {
                                        rotYAnim.snapTo(nextRotY)
                                        rotXAnim.snapTo((rotXAnim.value + deltaXDeg).coerceIn(-28f, 28f))
                                    }
                                },
                            )
                        },
                ) {
                    MedallionCoin(
                        moment = moment,
                        tiltX = gyroTiltX,
                        tiltY = gyroTiltY,
                        elevationDp = 24f,
                        rotationYDeg = currentRotY,
                        rotationXDeg = currentRotX,
                        sweepBoost = sweepBoost,
                        inscriptionYear = inscriptionYear,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(inspectRarity.auraPrimary.copy(alpha = 0.14f))
                        .border(1.1.dp, inspectRarity.plaqueBorder, RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = inspectRarity.capsuleLabel(),
                        color = inspectRarity.highlightRim,
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 1.2.sp,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = moment.title,
                    color = Color(0xFFF6F7FB),
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    letterSpacing = 0.6.sp,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = storyCopy,
                    color = Color(0xFFC5CCD9),
                    fontSize = 13.5.sp,
                    lineHeight = 21.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 14.dp),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "自由 360° 划动旋转 · 双击快速翻面 ✨",
                    color = Color(0xFF848690),
                    fontSize = 11.sp,
                    letterSpacing = 0.5.sp,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (linkedMemoryId != null) {
                    val photoBtnShape = RoundedCornerShape(999.dp)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(photoBtnShape)
                            .background(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        inspectRarity.auraPrimary.copy(alpha = 0.30f),
                                        inspectRarity.auraSecondary.copy(alpha = 0.22f),
                                    ),
                                ),
                            )
                            .border(
                                width = 1.15.dp,
                                color = inspectRarity.highlightRim.copy(alpha = 0.82f),
                                shape = photoBtnShape,
                            )
                            .pointerInput(linkedMemoryId) {
                                detectTapGestures(
                                    onTap = {
                                        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                        onViewPhoto(linkedMemoryId)
                                    },
                                )
                            }
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = "看看这张照片 →",
                            color = Color(0xFFFDFDFE),
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            letterSpacing = 0.4.sp,
                        )
                    }
                }

                TactileDarkPillButton(
                    label = "返回",
                    onClick = {
                        tactile.haptic(HapticCue.CLICK)
                        onDismiss()
                    },
                )
            }
        }
    }
}
