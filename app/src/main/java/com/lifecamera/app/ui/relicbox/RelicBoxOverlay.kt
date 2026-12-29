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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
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
import com.lifecamera.app.shaders.walnutDeskBackground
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
import kotlin.math.abs

private data class CollectedBadgeEntry(
    val moment: MomentDefinition,
    val inscriptionYear: String,
)

private fun formatUnlockYear(timestampMillis: Long): String {
    if (timestampMillis <= 0L) return "2026"
    return runCatching {
        SimpleDateFormat("yyyy", Locale.US).format(Date(timestampMillis))
    }.getOrDefault("2026")
}

/**
 * 博物馆级雕塑感暖白陶瓷徽章匣：
 * - 置于暖阳画室桌面上的暖白陶瓷陈列匣（#FCFBF8 厚实体外框，30dp 圆角，1.5dp 瓷釉高光 + 厚重接触影）
 * - 展开动效与展墙右上角黄铜徽章铭牌空间同源
 * - 顶栏：左上微标「人生相机」+ 主标题「徽章匣」(26sp) + 博物馆拉丝黄铜/黑曜石铭牌「已藏 N 枚」（绝无 /100）+ 右侧 3D 炭黑「合匣」
 * - 内部暖灰石膏下沉展盘：始终渲染完整 3×3（至少 9 个展位）RecessedCircularWell 下沉圆形展槽矩阵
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

    var inspectingEntry by remember { mutableStateOf<CollectedBadgeEntry?>(null) }
    val inspectAnim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    // 严格按 badgeId 去重，并绑定真实解锁年份用于 3D 背面铭文镌刻
    val collectedEntries = remember(unlockedBadges, catalogById) {
        unlockedBadges
            .distinctBy { it.badgeId }
            .mapNotNull { badge ->
                val moment = catalogById[badge.badgeId] ?: return@mapNotNull null
                CollectedBadgeEntry(
                    moment = moment,
                    inscriptionYear = formatUnlockYear(badge.unlockedAtMillis),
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

    // 优先处理赏析浮层返回，再处理徽章匣合匣返回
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
            .walnutDeskBackground(tiltX = tiltX, tiltY = tiltY)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // 雕塑感暖白陶瓷收藏陈列匣（#FCFBF8 厚实体外框 + 顶部 1.5dp 瓷釉高光 + 厚重桌面接触影）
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
                    ambientColor = LifeColors.WarmShadow.copy(alpha = 0.56f),
                    spotColor = LifeColors.InkCharcoal.copy(alpha = 0.30f),
                )
                .clip(caseShape)
                .drawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                LifeColors.CeramicShell,
                                Color(0xFFF6F3EC),
                                Color(0xFFEDE8DE),
                            ),
                            startY = 0f,
                            endY = size.height,
                        )
                    )
                }
                .border(
                    width = 1.5.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.96f),
                            LifeColors.StoneHairline,
                            Color(0xFFD2C9BC),
                        )
                    ),
                    shape = caseShape,
                )
                .pointerInput(Unit) {
                    // 严格消费匣体内部空白点击，防止误触发合匣或穿透底层工作台
                    detectTapGestures { }
                }
                .padding(horizontal = 18.dp, vertical = 18.dp),
        ) {
            // 顶栏：左上微标「人生相机」+ 主标题「徽章匣」+ 博物馆拉丝黄铜/黑曜石铭牌「已藏 N 枚」+ 右侧炭黑「合匣」
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
            ) {
                Column {
                    Text(
                        text = "人生相机",
                        color = LifeColors.InkMuted,
                        fontFamily = LifeFonts.DisplaySerif,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        letterSpacing = 1.6.sp,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "徽章匣",
                            color = LifeColors.InkCharcoal,
                            fontFamily = LifeFonts.DisplaySerif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 26.sp,
                            letterSpacing = 1.2.sp,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        MuseumBrassCountPlaque(
                            count = collectedEntries.size,
                        )
                    }
                }

                TactileDarkPillButton(
                    label = "合匣",
                    onClick = {
                        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                        onClose()
                    },
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 暖石膏石灰岩质感下沉内托盘（与主展厅暖墙色调完全统一）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(trayShape)
                    .drawBehind {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFFEAE3D7),
                                    Color(0xFFF1ECE2),
                                    Color(0xFFF7F3EB),
                                ),
                                startY = 0f,
                                endY = size.height,
                            )
                        )
                        // 顶部与左侧内凹阴影，体现下沉展盘深度
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    LifeColors.InkCharcoal.copy(alpha = 0.09f),
                                    Color.Transparent,
                                ),
                                startY = 0f,
                                endY = 18.dp.toPx(),
                            ),
                            size = Size(size.width, 18.dp.toPx()),
                        )
                    }
                    .border(
                        width = 1.2.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFFCBBFA9).copy(alpha = 0.55f),
                                Color.White.copy(alpha = 0.88f),
                            )
                        ),
                        shape = trayShape,
                    ),
            ) {
                // 始终渲染完整 3×3 下沉圆形展槽矩阵，9 槽位时垂直居中均衡留白（避免第 3 排下方留出过大空白）
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = if (displaySlots.size <= 9) {
                        Arrangement.spacedBy(26.dp, Alignment.CenterVertically)
                    } else {
                        Arrangement.spacedBy(22.dp)
                    },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(
                        items = displaySlots,
                        key = { index, entry -> entry?.moment?.id ?: "empty_well_$index" },
                    ) { _, entry ->
                        if (entry != null) {
                            val moment = entry.moment
                            val rarity = moment.resolvedRarity()
                            // 已解锁场景徽章槽：下沉圆形展槽 + 7 级稀有度边框 + 1:1 真 PBR 3D 徽章 + 场景名与稀有度微标
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .pointerInput(moment.id) {
                                        detectTapGestures {
                                            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.7f)
                                            inspectingEntry = entry
                                            scope.launch {
                                                inspectAnim.snapTo(0f)
                                                inspectAnim.animateTo(
                                                    1f,
                                                    LifeCameraMotion.BadgeHeroScaleSpring,
                                                )
                                            }
                                        }
                                    },
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(CircleShape)
                                        .border(1.4.dp, rarity.plaqueBorder.copy(alpha = 0.85f), CircleShape),
                                ) {
                                    RecessedCircularWell(
                                        wellPadding = 7.dp,
                                        modifier = Modifier.fillMaxWidth(),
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
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = moment.title,
                                    color = LifeColors.InkCharcoal,
                                    fontFamily = LifeFonts.DisplaySerif,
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
                                        .border(0.9.dp, rarity.plaqueBorder, RoundedCornerShape(999.dp))
                                        .padding(horizontal = 7.dp, vertical = 1.dp),
                                ) {
                                    Text(
                                        text = rarity.displayName,
                                        color = rarity.shadowEdge,
                                        fontFamily = LifeFonts.DisplaySerif,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 9.sp,
                                        letterSpacing = 0.8.sp,
                                        maxLines = 1,
                                    )
                                }
                            }
                        } else {
                            // 未解锁空槽：暖米白绒面下沉空槽 + 中心极细微凹定位圆点 + 「待发掘」
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                RecessedCircularWell(
                                    wellPadding = 10.dp,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(CircleShape)
                                            .drawBehind {
                                                // 温润洞石绒面凹底（象牙高光 #FBF8F1 到浅赭暖棕 #E8DFCF）
                                                drawCircle(
                                                    brush = Brush.radialGradient(
                                                        colors = listOf(
                                                            Color(0xFFFBF8F1),
                                                            Color(0xFFF1EADF),
                                                            Color(0xFFE6DDCC),
                                                        ),
                                                        center = Offset(size.width * 0.56f, size.height * 0.56f),
                                                        radius = size.minDimension * 0.66f,
                                                    )
                                                )
                                                // 凹槽中心极细微刻星盘同心圆环与四向微刻度点
                                                val engraveColor = Color(0xFF9C896C)
                                                val outerRingR = size.minDimension * 0.36f
                                                val innerRingR = size.minDimension * 0.21f
                                                drawCircle(
                                                    color = engraveColor.copy(alpha = 0.22f),
                                                    radius = outerRingR,
                                                    center = center,
                                                    style = Stroke(width = 0.75.dp.toPx()),
                                                )
                                                drawCircle(
                                                    color = engraveColor.copy(alpha = 0.30f),
                                                    radius = innerRingR,
                                                    center = center,
                                                    style = Stroke(width = 0.85.dp.toPx()),
                                                )
                                                // 四向星盘微刻度点（北/东/南/西）
                                                val tickR = 1.25.dp.toPx()
                                                val cardinalOffsets = listOf(
                                                    Offset(center.x, center.y - outerRingR),
                                                    Offset(center.x + outerRingR, center.y),
                                                    Offset(center.x, center.y + outerRingR),
                                                    Offset(center.x - outerRingR, center.y),
                                                )
                                                for (pt in cardinalOffsets) {
                                                    drawCircle(
                                                        color = engraveColor.copy(alpha = 0.42f),
                                                        radius = tickR,
                                                        center = pt,
                                                    )
                                                }
                                                // 中心定位微铆点
                                                drawCircle(
                                                    color = engraveColor.copy(alpha = 0.36f),
                                                    radius = 2.0.dp.toPx(),
                                                    center = center,
                                                )
                                            },
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "待发掘",
                                    color = LifeColors.InkMuted.copy(alpha = 0.76f),
                                    fontFamily = LifeFonts.DisplaySerif,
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
                        finish = MetalFinish.CREAM_ANODIZED,
                        lightOffset = 0.18f,
                        tiltX = tiltX,
                        tiltY = tiltY,
                    )
                    .border(1.2.dp, LifeColors.StoneHairline, caseShape),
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

        // 3D 徽章赏析浮层
        val activeInspect = inspectingEntry
        if (activeInspect != null && inspectAnim.value > 0.01f) {
            MedallionInspectorOverlay(
                moment = activeInspect.moment,
                inscriptionYear = activeInspect.inscriptionYear,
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
 * 博物馆拉丝黄铜 / 暖瓷计数铭牌：
 * - 0 枚时呈温润浅瓷哑光态，避免空匣刺眼
 * - ≥1 枚时呈深黑曜石与拉丝黄铜镶边铭牌，与展墙主视觉统一
 */
@Composable
private fun MuseumBrassCountPlaque(
    count: Int,
) {
    val isSubtle = count == 0
    val shape = RoundedCornerShape(999.dp)
    val bgBrush = if (isSubtle) {
        Brush.horizontalGradient(
            colors = listOf(Color(0xFFEDE7DC), Color(0xFFE5DDD0)),
        )
    } else {
        Brush.horizontalGradient(
            colors = listOf(Color(0xFF2B2621), Color(0xFF3A3229), Color(0xFF24201C)),
        )
    }
    val borderColor = if (isSubtle) Color(0xFFD5CBB9) else Color(0xFFD1B37A)
    val dotColor = if (isSubtle) Color(0xFFA79C8C) else Color(0xFFE6C88C)
    val textColor = if (isSubtle) LifeColors.InkMuted else Color(0xFFF6EAD0)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(shape)
            .background(bgBrush)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 11.dp, vertical = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "已藏 $count 枚",
            color = textColor,
            fontFamily = LifeFonts.DisplaySerif,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            letterSpacing = 0.8.sp,
        )
    }
}

/**
 * 3D 金属徽章赏析浮层（对标 Apple Fitness + Any Distance）：
 * - 打开瞬间以 cameraDistance = 12f * density 执行 0° → 360° Y 轴翻转（BadgeRevealSpinSpring）
 * - 支持手指横向/斜向自由 3D 拨动甩转，以及双击直接 180° 平滑翻面查看背面篆刻年份与铭文
 */
@Composable
private fun MedallionInspectorOverlay(
    moment: MomentDefinition,
    inscriptionYear: String,
    liftProgress: Float,
    gyroTiltX: Float,
    gyroTiltY: Float,
    tactile: TactileEngine,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val rotYAnim = remember { Animatable(0f) }
    val rotXAnim = remember { Animatable(0f) }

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
    val currentRotX = (rotXAnim.value - gyroTiltY * 10f).coerceIn(-22f, 22f)
    val sweepBoost = LifeCameraMotion.computeBadgeSweepBoost(currentRotY)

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
            .walnutDeskBackground(tiltX = gyroTiltX, tiltY = gyroTiltY)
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
                    // 消费卡片区域点击，避免误触背景关闭
                    detectTapGestures { }
                },
        ) {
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
                        detectDragGestures(
                            onDragStart = {
                                velocityTracker.resetTracking()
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
                                val deltaYDeg = (dragAmount.x / badgeWidthPx) * 210f
                                val deltaXDeg = (-dragAmount.y / badgeHeightPx) * 36f
                                scope.launch {
                                    rotYAnim.snapTo(rotYAnim.value + deltaYDeg)
                                    rotXAnim.snapTo((rotXAnim.value + deltaXDeg).coerceIn(-18f, 18f))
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

            val inspectRarity = remember(moment.rarity) { moment.resolvedRarity() }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .border(1.1.dp, inspectRarity.plaqueBorder, RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = inspectRarity.capsuleLabel(),
                        color = inspectRarity.shadowEdge,
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 1.2.sp,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = moment.title,
                    color = LifeColors.InkCharcoal,
                    fontFamily = LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 24.sp,
                    letterSpacing = 2.sp,
                )
                if (moment.poeticInscription.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = moment.poeticInscription,
                        color = LifeColors.InkMuted,
                        fontFamily = LifeFonts.DisplaySerif,
                        fontSize = 13.sp,
                        lineHeight = 21.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "横向拨动或双击可翻转查看背面铭文",
                    color = LifeColors.InkMuted.copy(alpha = 0.78f),
                    fontFamily = LifeFonts.DisplaySerif,
                    fontSize = 11.sp,
                    letterSpacing = 0.8.sp,
                )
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
