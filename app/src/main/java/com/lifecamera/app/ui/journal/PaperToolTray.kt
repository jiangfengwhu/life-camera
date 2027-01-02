package com.lifecamera.app.ui.journal

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.accessibility.ReducedMotionPolicy
import com.lifecamera.app.ui.theme.LifeFonts
import java.util.Locale

private val TraySurfaceColor = Color(0xFFF6EFE4)
private val TrayElevatedPaperColor = Color(0xFFFBF7F0)
private val TrayBevelHighlightColor = Color(0xFFFFFFFF).copy(alpha = 0.65f)
private val TrayBevelShadowColor = Color(0xFF8C7863).copy(alpha = 0.22f)
private val TrayDividerColor = Color(0xFFD9CCBC).copy(alpha = 0.60f)
private val TrayControlActiveColor = Color(0xFF2B221A)
private val TrayControlSecondaryColor = Color(0xFF6B5D4F)
private val TrayControlHighlightColor = Color(0xFFC25B3A)
private val TrayControlDisabledColor = Color(0xFF8C7863).copy(alpha = 0.36f)
private val TrayTerracottaBevelTopColor = Color(0xFFE87852)
private val TrayTerracottaBevelBottomColor = Color(0xFFA83E20)
private val TrayTerracottaTintColor = Color(0xFFC25B3A).copy(alpha = 0.11f)
private val TraySwatchOutlineColor = Color(0xFF8C7863).copy(alpha = 0.28f)

/**
 * Round 78 画具上浮物理接触影插值结果（纯 Kotlin 值对象，零 Android 依赖）。
 */
data class BrushContactShadowSpec(
    val alpha: Float,
    val widthFraction: Float,
    val heightDp: Float,
)

/**
 * Round 78 手账画具托盘工业材质与物理投影契约（纯 Kotlin 常量与物理插值函数，零 Android 依赖）：
 * - 陶瓷凹槽颜料皿（釉面柔光高光 + 0.85dp 凹槽内微影 + 选中外环 0.8dp 暖褐接触微影 + 香槟金微倒角）；
 * - 画具上浮物理投影联动（0dp 静止落槽 → 10dp 选中上浮线性扩散变浅）；
 * - 托盘顶光微倒角（0.8dp 暖白顶光高光）与铭牌/笔触胶囊轻接触微影（0.7dp 暖褐微影）。
 */
object PaperToolTrayMaterialSpec {
    // 陶瓷凹槽颜料皿（InkSwatchDot）
    const val CERAMIC_GLAZE_HIGHLIGHT_COLOR_ARGB: Long = 0xFFFFFFFFL
    const val CERAMIC_GLAZE_HIGHLIGHT_ALPHA: Float = 0.24f
    const val CERAMIC_GLAZE_CENTER_OFFSET_X_FRACTION: Float = -0.18f
    const val CERAMIC_GLAZE_CENTER_OFFSET_Y_FRACTION: Float = -0.22f
    const val CERAMIC_GLAZE_RADIUS_FRACTION: Float = 0.64f

    const val CERAMIC_WELL_STROKE_WIDTH_DP: Float = 0.85f
    const val CERAMIC_WELL_TOP_LEFT_SHADOW_ARGB: Long = 0xFF2C1E12L
    const val CERAMIC_WELL_TOP_LEFT_SHADOW_ALPHA: Float = 0.20f
    const val CERAMIC_WELL_BOTTOM_RIGHT_HIGHLIGHT_ARGB: Long = 0xFFFFFDF8L
    const val CERAMIC_WELL_BOTTOM_RIGHT_HIGHLIGHT_ALPHA: Float = 0.28f

    const val SWATCH_SELECTED_CONTACT_SHADOW_HEIGHT_DP: Float = 0.8f
    const val SWATCH_SELECTED_CONTACT_SHADOW_ARGB: Long = 0xFF2B1C0EL
    const val SWATCH_SELECTED_CONTACT_SHADOW_ALPHA: Float = 0.20f

    const val PHOTO_ADAPTIVE_CHAMPAGNE_GOLD_TOP_ARGB: Long = 0xFFE4C178L
    const val PHOTO_ADAPTIVE_CHAMPAGNE_GOLD_BOTTOM_ARGB: Long = 0xFFB58635L

    // 画具上浮物理接触影（PhysicalBrushInstrumentItem）
    const val MIN_LIFT_DP: Float = 0f
    const val MAX_LIFT_DP: Float = 10f
    const val BRUSH_SHADOW_COLOR_ARGB: Long = 0xFF2B1C0EL
    const val BRUSH_SHADOW_REST_ALPHA: Float = 0.18f
    const val BRUSH_SHADOW_LIFTED_ALPHA: Float = 0.08f
    const val BRUSH_SHADOW_REST_WIDTH_FRACTION: Float = 0.56f
    const val BRUSH_SHADOW_LIFTED_WIDTH_FRACTION: Float = 0.76f
    const val BRUSH_SHADOW_REST_HEIGHT_DP: Float = 3.2f
    const val BRUSH_SHADOW_LIFTED_HEIGHT_DP: Float = 4.6f

    // 托盘顶光沿 & 编号/笔触胶囊轻接触微影
    const val TRAY_TOP_RIM_HIGHLIGHT_WIDTH_DP: Float = 0.8f
    const val TRAY_TOP_RIM_HIGHLIGHT_ARGB: Long = 0xFFFFFDF8L
    const val TRAY_TOP_RIM_HIGHLIGHT_ALPHA: Float = 0.55f

    const val CAPSULE_CONTACT_SHADOW_HEIGHT_DP: Float = 0.7f
    const val CAPSULE_CONTACT_SHADOW_ARGB: Long = 0xFF2B1C0EL
    const val CAPSULE_CONTACT_SHADOW_ALPHA: Float = 0.12f

    /**
     * 根据画具当前上浮高度（dp）线性插值计算底座接触影参数：
     * - `liftDp` 安全钳位在 `[0f, 10f]`（`NaN`/负值按 `0f`，超上限按 `10f`）；
     * - 随 `liftDp` 增大：`alpha` 单调递减，`widthFraction` 与 `heightDp` 单调递增。
     */
    fun computeBrushShadow(liftDp: Float): BrushContactShadowSpec {
        val safeLift = if (liftDp.isNaN()) MIN_LIFT_DP else liftDp.coerceIn(MIN_LIFT_DP, MAX_LIFT_DP)
        val t = (safeLift - MIN_LIFT_DP) / (MAX_LIFT_DP - MIN_LIFT_DP)
        return BrushContactShadowSpec(
            alpha = BRUSH_SHADOW_REST_ALPHA + (BRUSH_SHADOW_LIFTED_ALPHA - BRUSH_SHADOW_REST_ALPHA) * t,
            widthFraction = BRUSH_SHADOW_REST_WIDTH_FRACTION +
                (BRUSH_SHADOW_LIFTED_WIDTH_FRACTION - BRUSH_SHADOW_REST_WIDTH_FRACTION) * t,
            heightDp = BRUSH_SHADOW_REST_HEIGHT_DP +
                (BRUSH_SHADOW_LIFTED_HEIGHT_DP - BRUSH_SHADOW_REST_HEIGHT_DP) * t,
        )
    }
}

private val TrayPhotoAdaptiveGoldBevelBrush: Brush = Brush.verticalGradient(
    colors = listOf(
        Color(PaperToolTrayMaterialSpec.PHOTO_ADAPTIVE_CHAMPAGNE_GOLD_TOP_ARGB),
        Color(PaperToolTrayMaterialSpec.PHOTO_ADAPTIVE_CHAMPAGNE_GOLD_BOTTOM_ARGB),
    ),
)

private val TrayBrushContactShadowColor: Color = Color(PaperToolTrayMaterialSpec.BRUSH_SHADOW_COLOR_ARGB)

private fun Modifier.trayTopLightRimHighlight(cornerRadiusDp: Float): Modifier =
    this.drawWithCache {
        val rimWidthPx = PaperToolTrayMaterialSpec.TRAY_TOP_RIM_HIGHLIGHT_WIDTH_DP.dp.toPx()
        val cornerPx = cornerRadiusDp.dp.toPx()
        val rimColor = Color(PaperToolTrayMaterialSpec.TRAY_TOP_RIM_HIGHLIGHT_ARGB)
            .copy(alpha = PaperToolTrayMaterialSpec.TRAY_TOP_RIM_HIGHLIGHT_ALPHA)
        val rimBrush = Brush.verticalGradient(
            colors = listOf(rimColor, Color.Transparent),
            startY = 0f,
            endY = cornerPx.coerceAtLeast(1f),
        )
        val rimStroke = Stroke(width = rimWidthPx)
        val inset = rimWidthPx * 0.5f
        val innerCorner = (cornerPx - inset).coerceAtLeast(0f)
        onDrawWithContent {
            drawContent()
            drawRoundRect(
                brush = rimBrush,
                topLeft = Offset(inset, inset),
                size = Size(
                    (size.width - rimWidthPx).coerceAtLeast(0f),
                    (size.height - rimWidthPx).coerceAtLeast(0f),
                ),
                cornerRadius = CornerRadius(innerCorner, innerCorner),
                style = rimStroke,
            )
        }
    }

private fun Modifier.capsuleBottomContactShadow(): Modifier =
    this.drawWithCache {
        val shadowHeightPx = PaperToolTrayMaterialSpec.CAPSULE_CONTACT_SHADOW_HEIGHT_DP.dp.toPx()
        val shadowColor = Color(PaperToolTrayMaterialSpec.CAPSULE_CONTACT_SHADOW_ARGB)
            .copy(alpha = PaperToolTrayMaterialSpec.CAPSULE_CONTACT_SHADOW_ALPHA)
        val horizontalInset = size.width * 0.08f
        val stripWidth = (size.width - horizontalInset * 2f).coerceAtLeast(0f)
        val stripHeight = shadowHeightPx * 1.4f
        val corner = CornerRadius(stripHeight * 0.5f, stripHeight * 0.5f)
        onDrawBehind {
            drawRoundRect(
                color = shadowColor,
                topLeft = Offset(horizontalInset, size.height - shadowHeightPx * 0.4f),
                size = Size(stripWidth, stripHeight),
                cornerRadius = corner,
            )
        }
    }

private fun Modifier.selectedSwatchBottomContactShadow(): Modifier =
    this.drawWithCache {
        val shadowOffsetY = PaperToolTrayMaterialSpec.SWATCH_SELECTED_CONTACT_SHADOW_HEIGHT_DP.dp.toPx()
        val shadowColor = Color(PaperToolTrayMaterialSpec.SWATCH_SELECTED_CONTACT_SHADOW_ARGB)
            .copy(alpha = PaperToolTrayMaterialSpec.SWATCH_SELECTED_CONTACT_SHADOW_ALPHA)
        val radius = size.minDimension * 0.49f
        val center = Offset(size.width * 0.5f, size.height * 0.5f + shadowOffsetY)
        onDrawBehind {
            drawCircle(
                color = shadowColor,
                radius = radius,
                center = center,
            )
        }
    }

private fun Modifier.ceramicPaintPanCore(): Modifier =
    this.drawWithCache {
        val glazeCenter = Offset(
            size.width * (0.5f + PaperToolTrayMaterialSpec.CERAMIC_GLAZE_CENTER_OFFSET_X_FRACTION),
            size.height * (0.5f + PaperToolTrayMaterialSpec.CERAMIC_GLAZE_CENTER_OFFSET_Y_FRACTION),
        )
        val glazeRadius = (size.minDimension * PaperToolTrayMaterialSpec.CERAMIC_GLAZE_RADIUS_FRACTION)
            .coerceAtLeast(1f)
        val glazeBrush = Brush.radialGradient(
            colors = listOf(
                Color(PaperToolTrayMaterialSpec.CERAMIC_GLAZE_HIGHLIGHT_COLOR_ARGB)
                    .copy(alpha = PaperToolTrayMaterialSpec.CERAMIC_GLAZE_HIGHLIGHT_ALPHA),
                Color.Transparent,
            ),
            center = glazeCenter,
            radius = glazeRadius,
        )
        val wellStrokePx = PaperToolTrayMaterialSpec.CERAMIC_WELL_STROKE_WIDTH_DP.dp.toPx()
        val wellBrush = Brush.linearGradient(
            colors = listOf(
                Color(PaperToolTrayMaterialSpec.CERAMIC_WELL_TOP_LEFT_SHADOW_ARGB)
                    .copy(alpha = PaperToolTrayMaterialSpec.CERAMIC_WELL_TOP_LEFT_SHADOW_ALPHA),
                Color(PaperToolTrayMaterialSpec.CERAMIC_WELL_BOTTOM_RIGHT_HIGHLIGHT_ARGB)
                    .copy(alpha = PaperToolTrayMaterialSpec.CERAMIC_WELL_BOTTOM_RIGHT_HIGHLIGHT_ALPHA),
            ),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        )
        val wellStroke = Stroke(width = wellStrokePx)
        val wellRadius = ((size.minDimension - wellStrokePx) * 0.5f).coerceAtLeast(0f)
        onDrawWithContent {
            drawContent()
            drawCircle(brush = glazeBrush)
            drawCircle(
                brush = wellBrush,
                radius = wellRadius,
                style = wellStroke,
            )
        }
    }

private val TrayPaperBevelBrush: Brush = Brush.verticalGradient(
    colors = listOf(TrayBevelHighlightColor, TrayBevelShadowColor),
)

private val TrayTerracottaBevelBrush: Brush = Brush.verticalGradient(
    colors = listOf(TrayTerracottaBevelTopColor, TrayTerracottaBevelBottomColor),
)

private val TrayEditorialTextStyle: TextStyle = TextStyle(
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)

private val TrayEditorialMonoTextStyle: TextStyle = TextStyle(
    fontFamily = LifeFonts.TechMono,
    fontFeatureSettings = "tnum",
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)

/** 仅用于单测观测组合次数的零开销内部探针；生产环境恒为 null。 */
internal var paperToolTrayRecompProbe: ((String) -> Unit)? = null

private fun readPaperToolTrayAnimatorDurationScale(context: Context): Float =
    runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE,
        )
    }.getOrDefault(ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE)

/**
 * iOS Paper（Paper by FiftyThree / WeTransfer）风格底部悬浮拟物物理笔具托盘。
 *
 * 工艺细节：
 * - 5 支精工矢量实体画具（钢笔尖 / 斜头马克笔 / 木质铅笔 / 水彩毛笔 / 橡皮擦）；
 * - 选中笔具通过高回弹物理弹簧向上浮起 `10.dp`，并伴随清脆棘轮触觉反馈；
 * - 顶部操作行集成撤销/重做/清空、克制「贴纸/胶带」与「文字便签」入口及一键收起托盘钮；
 * - 点击「贴纸/胶带」以物理弹簧展开 6 枚无印极简实体贴纸微选择条；
 * - 全部交互控件均满足 `>= 48.dp` 触控热区与自然中文 TalkBack 无障碍朗读。
 */
@Composable
fun PaperToolTray(
    uiState: PaperJournalUiState,
    canUndo: Boolean,
    canRedo: Boolean,
    hasStrokes: Boolean,
    tactile: TactileEngine,
    onSelectTool: (PaperBrushTool) -> Unit,
    onSelectInk: (Int) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onClearAll: () -> Unit,
    onCollapseTray: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleStickerPicker: () -> Unit = {},
    onAddTextNote: () -> Unit = {},
    onPickSticker: (JournalStickerKind) -> Unit = {},
    onSelectStrokeWeight: (PaperStrokeWeightPreset) -> Unit = {},
    layoutSpec: PaperJournalSafeAreaLayout = PaperJournalLayoutSafeAreaSpec.defaultStandardLayout(),
    undoDepth: Int = 0,
    redoDepth: Int = 0,
    onLabelTextLayout: ((String, TextLayoutResult) -> Unit)? = null,
    motionPolicy: ReducedMotionPolicy? = null,
) {
    val probe = paperToolTrayRecompProbe
    if (probe != null) {
        SideEffect { probe("tray") }
    }

    val context = LocalContext.current
    val resolvedMotionPolicy = motionPolicy ?: remember(context) {
        ReducedMotionAdaptationSpec.resolveMotionPolicy(
            readPaperToolTrayAnimatorDurationScale(context),
        )
    }
    val isReducedMotion = tactile.reducedMotionEnabled ||
        resolvedMotionPolicy.isReducedMotion ||
        !resolvedMotionPolicy.enableAmbientBreathing

    val trayExpandProgressState: State<Float> = animateFloatAsState(
        targetValue = if (uiState.isTrayExpanded) 1f else 0f,
        animationSpec = if (isReducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.80f, stiffness = 380f)
        },
        label = "paper_tool_tray_expand",
    )

    val stickerStripProgressState: State<Float> = animateFloatAsState(
        targetValue = if (uiState.isTrayExpanded && uiState.isStickerPickerOpen) 1f else 0f,
        animationSpec = if (isReducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.78f, stiffness = 420f)
        },
        label = "paper_sticker_strip_expand",
    )

    val isTrayExpandedState = rememberUpdatedState(uiState.isTrayExpanded)
    val shouldRenderTray by remember {
        derivedStateOf {
            isTrayExpandedState.value || trayExpandProgressState.value > 0.01f
        }
    }

    // 托盘完全收起时不占位拦截触摸
    if (!shouldRenderTray) {
        return
    }

    val isStickerPickerOpenState = rememberUpdatedState(uiState.isStickerPickerOpen)
    val shouldRenderStickerStrip by remember {
        derivedStateOf {
            isStickerPickerOpenState.value || stickerStripProgressState.value > 0.02f
        }
    }

    val activeInkColor = Color(uiState.activeInk.argb)
    val trayShape = if (layoutSpec.centerTrayHorizontally) {
        RoundedCornerShape(26.dp)
    } else {
        RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = layoutSpec.trayMaxWidthDp.dp)
            .graphicsLayer {
                val progress = trayExpandProgressState.value
                val hiddenOffsetPx = 240.dp.toPx()
                translationY = (1f - progress) * hiddenOffsetPx
                val s = 0.96f + 0.04f * progress
                scaleX = s
                scaleY = s
                alpha = progress.coerceIn(0f, 1f)
            }
            .shadow(
                elevation = 6.dp,
                shape = trayShape,
                ambientColor = Color(0xFF3E2D1D).copy(alpha = 0.16f),
                spotColor = Color(0xFF3E2D1D).copy(alpha = 0.16f),
            )
            .clip(trayShape)
            .background(TraySurfaceColor)
            .trayTopLightRimHighlight(cornerRadiusDp = 26f)
            .border(width = 0.6.dp, brush = TrayPaperBevelBrush, shape = trayShape)
            .padding(top = 8.dp, bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 1. 顶部操作行：撤销 / 重做 / 清空 + 贴纸/胶带 & 文字便签 + 一键收起托盘
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = layoutSpec.trayHorizontalInnerPaddingDp.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TrayActionIconButton(
                    semanticLabel = PaperJournalAccessibilitySpec.undoSemantics(
                        canUndo = canUndo,
                        undoDepth = undoDepth,
                    ),
                    enabled = canUndo,
                    touchTargetDp = layoutSpec.actionButtonSizeDp,
                    onClick = {
                        tactile.playPaperJournalCue(PaperTactileCue.REWIND_STEP)
                        onUndo()
                    },
                ) { tint ->
                    UndoArrowIcon(tint = tint)
                }

                TrayActionIconButton(
                    semanticLabel = PaperJournalAccessibilitySpec.redoSemantics(
                        canRedo = canRedo,
                        redoDepth = redoDepth,
                    ),
                    enabled = canRedo,
                    touchTargetDp = layoutSpec.actionButtonSizeDp,
                    onClick = {
                        tactile.playPaperJournalCue(PaperTactileCue.REWIND_STEP)
                        onRedo()
                    },
                ) { tint ->
                    RedoArrowIcon(tint = tint)
                }

                TrayActionIconButton(
                    semanticLabel = PaperJournalAccessibilitySpec.clearAllSemantics(hasContent = hasStrokes),
                    enabled = hasStrokes,
                    touchTargetDp = layoutSpec.actionButtonSizeDp,
                    onClick = {
                        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.70f)
                        onClearAll()
                    },
                ) { tint ->
                    ClearStrokesIcon(tint = tint)
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                TrayActionIconButton(
                    semanticLabel = PaperJournalAccessibilitySpec.stickerPickerToggleSemantics(
                        isOpen = uiState.isStickerPickerOpen,
                    ),
                    enabled = true,
                    highlighted = uiState.isStickerPickerOpen,
                    touchTargetDp = layoutSpec.actionButtonSizeDp,
                    onClick = {
                        tactile.playKnurledWheelTick(velocityNormalized = 0.45f)
                        onToggleStickerPicker()
                    },
                ) { tint ->
                    StickerTrayIcon(tint = tint)
                }

                TrayActionIconButton(
                    semanticLabel = PaperJournalAccessibilitySpec.textNoteAddSemantics(
                        isEditing = uiState.editingTextNoteId != null,
                    ),
                    enabled = true,
                    highlighted = uiState.editingTextNoteId != null,
                    touchTargetDp = layoutSpec.actionButtonSizeDp,
                    onClick = {
                        tactile.playKnurledWheelTick(velocityNormalized = 0.55f)
                        onAddTextNote()
                    },
                ) { tint ->
                    TextNoteTrayIcon(tint = tint)
                }

                TrayActionIconButton(
                    semanticLabel = PaperJournalAccessibilitySpec.trayCollapseSemantics(),
                    enabled = true,
                    touchTargetDp = layoutSpec.actionButtonSizeDp,
                    onClick = {
                        tactile.playPaperJournalCue(PaperTactileCue.TRAY_TOGGLE)
                        onCollapseTray()
                    },
                ) { tint ->
                    CollapseChevronIcon(tint = tint)
                }
            }
        }

        TrayHairlineDivider()

        // 1.5 物理弹簧展开：6 枚无印极简实体贴纸与和纸胶带微选择条
        if (shouldRenderStickerStrip) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = stickerStripProgressState.value.coerceIn(0f, 1f)
                        scaleY = (0.76f + 0.24f * p)
                        translationY = (1f - p) * 14.dp.toPx()
                        alpha = p
                    }
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (kind in JournalStickerKind.entries) {
                    StickerPickerChip(
                        kind = kind,
                        minHeightDp = layoutSpec.stickerChipMinHeightDp,
                        onTextLayout = onLabelTextLayout?.let { cb ->
                            { result -> cb("sticker:${kind.name}", result) }
                        },
                        onClick = {
                            tactile.playPaperJournalCue(PaperTactileCue.STICKER_PLACE)
                            onPickSticker(kind)
                        },
                    )
                }
            }
            TrayHairlineDivider()
        }

        // 2. 照片自适应 OKLab 3 色（极细 0.5dp 暖金微环区分）+ 9 色经典无印墨水盘（共 12 色）
        val mergedSwatches = uiState.allInkSwatches.ifEmpty { PAPER_INK_PALETTE }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            mergedSwatches.forEachIndexed { index, swatch ->
                val isSelected = index == uiState.selectedInkIndex && !uiState.activeTool.isEraser
                val isPhotoAdaptive = PaperPhotoAdaptivePaletteSpec.isPhotoAdaptiveSwatch(swatch)
                InkSwatchDot(
                    swatch = swatch,
                    isSelected = isSelected,
                    isPhotoAdaptive = isPhotoAdaptive,
                    touchTargetDp = layoutSpec.swatchTouchTargetDp,
                    isReducedMotion = isReducedMotion,
                    onClick = {
                        tactile.playPaperJournalCue(PaperTactileCue.INK_SELECT)
                        onSelectInk(index)
                    },
                )
            }
        }

        // 2.5 日系纸品店笔触编号标尺（tnum）+ 三档笔触粗细切换（细 / 中 / 粗，热区 >= 48dp）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val toolIndexLabel = String.format(
                Locale.US,
                "NO.%02d · %.1f×",
                uiState.activeTool.ordinal + 1,
                uiState.strokeWeightPreset.multiplier,
            )
            val indexChipShape = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .capsuleBottomContactShadow()
                    .clip(indexChipShape)
                    .background(TrayElevatedPaperColor)
                    .border(width = 0.6.dp, brush = TrayPaperBevelBrush, shape = indexChipShape)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = toolIndexLabel,
                    color = TrayControlSecondaryColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.4.sp,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                    style = TrayEditorialMonoTextStyle,
                    onTextLayout = { result -> onLabelTextLayout?.invoke("index:tool_weight", result) },
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val weightDotTint = if (uiState.activeTool.isEraser) TrayControlActiveColor else activeInkColor
                for (preset in PaperStrokeWeightPreset.entries) {
                    StrokeWeightPresetDot(
                        preset = preset,
                        dotColor = weightDotTint,
                        isSelected = uiState.strokeWeightPreset == preset,
                        touchTargetDp = layoutSpec.weightDotTouchTargetDp,
                        isReducedMotion = isReducedMotion,
                        onTextLayout = onLabelTextLayout?.let { cb ->
                            { result -> cb("weight:${preset.name}", result) }
                        },
                        onClick = {
                            tactile.playPaperJournalCue(PaperTactileCue.INK_SELECT)
                            onSelectStrokeWeight(preset)
                        },
                    )
                }
            }
        }

        TrayHairlineDivider()

        // 3. 拟物物理笔具托盘（5 支精工矢量画具，选中上浮 10dp + 陶土红微倒角铭签 + 棘轮触觉）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = layoutSpec.trayHorizontalInnerPaddingDp.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Bottom,
        ) {
            for (tool in PaperBrushTool.entries) {
                val isSelected = uiState.activeTool == tool
                PhysicalBrushInstrumentItem(
                    tool = tool,
                    inkColor = activeInkColor,
                    isSelected = isSelected,
                    targetElevationDp = uiState.toolElevationDp(tool),
                    buttonWidthDp = layoutSpec.toolButtonWidthDp,
                    buttonHeightDp = layoutSpec.toolButtonHeightDp,
                    isReducedMotion = isReducedMotion,
                    modifier = Modifier.weight(1f),
                    onTextLayout = onLabelTextLayout?.let { cb ->
                        { result -> cb("tool:${tool.name}", result) }
                    },
                    onClick = {
                        tactile.playPaperJournalCue(PaperTactileCue.TOOL_SWITCH)
                        onSelectTool(tool)
                    },
                )
            }
        }
    }
}

@Composable
private fun TrayHairlineDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 2.dp)
            .height(0.5.dp)
            .background(TrayDividerColor),
    )
}

@Composable
private fun InkSwatchDot(
    swatch: PaperInkSwatch,
    isSelected: Boolean,
    isPhotoAdaptive: Boolean,
    touchTargetDp: Float,
    isReducedMotion: Boolean,
    onClick: () -> Unit,
) {
    val probe = paperToolTrayRecompProbe
    if (probe != null) {
        SideEffect { probe("swatch:${swatch.id}") }
    }
    val scaleState: State<Float> = animateFloatAsState(
        targetValue = if (isSelected) 1.16f else 1.0f,
        animationSpec = if (isReducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.68f, stiffness = 480f)
        },
        label = "ink_swatch_scale_${swatch.id}",
    )
    val swatchColor = Color(swatch.argb)
    val interactionSource = remember { MutableInteractionSource() }
    val semanticLabel = PaperJournalAccessibilitySpec.inkSwatchSemantics(
        swatch = swatch,
        isPhotoAdaptive = isPhotoAdaptive,
        isSelected = isSelected,
    )

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(touchTargetDp.coerceAtLeast(PaperJournalLayoutSafeAreaSpec.MIN_TOUCH_TARGET_DP).dp)
            .semantics {
                role = Role.RadioButton
                selected = isSelected
                contentDescription = semanticLabel.contentDescription
                semanticLabel.stateDescription?.let { stateDescription = it }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .graphicsLayer {
                    val s = scaleState.value
                    scaleX = s
                    scaleY = s
                }
                .then(
                    if (isSelected) {
                        Modifier.selectedSwatchBottomContactShadow()
                    } else {
                        Modifier
                    },
                )
                .clip(CircleShape)
                .then(
                    when {
                        isSelected -> Modifier.border(
                            width = 1.5.dp,
                            brush = TrayTerracottaBevelBrush,
                            shape = CircleShape,
                        )
                        isPhotoAdaptive -> Modifier.border(
                            width = 0.75.dp,
                            brush = TrayPhotoAdaptiveGoldBevelBrush,
                            shape = CircleShape,
                        )
                        else -> Modifier.border(
                            width = 0.6.dp,
                            brush = TrayPaperBevelBrush,
                            shape = CircleShape,
                        )
                    },
                )
                .padding(if (isSelected) 3.dp else if (isPhotoAdaptive) 2.dp else 1.5.dp)
                .clip(CircleShape)
                .background(swatchColor)
                .ceramicPaintPanCore()
                .border(width = 0.5.dp, color = TraySwatchOutlineColor, shape = CircleShape),
        )
    }
}

@Composable
private fun StrokeWeightPresetDot(
    preset: PaperStrokeWeightPreset,
    dotColor: Color,
    isSelected: Boolean,
    touchTargetDp: Float,
    isReducedMotion: Boolean,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    onClick: () -> Unit,
) {
    val probe = paperToolTrayRecompProbe
    if (probe != null) {
        SideEffect { probe("weight:${preset.name}") }
    }
    val scaleState: State<Float> = animateFloatAsState(
        targetValue = if (isSelected) 1.05f else 1.0f,
        animationSpec = if (isReducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.70f, stiffness = 480f)
        },
        label = "stroke_weight_scale_${preset.name}",
    )
    val interactionSource = remember { MutableInteractionSource() }
    val semanticLabel = PaperJournalAccessibilitySpec.strokeWeightSemantics(
        preset = preset,
        isSelected = isSelected,
    )
    val pillShape = RoundedCornerShape(14.dp)
    val safeTouchTarget = touchTargetDp.coerceAtLeast(PaperJournalLayoutSafeAreaSpec.MIN_TOUCH_TARGET_DP).dp

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .widthIn(min = safeTouchTarget)
            .height(safeTouchTarget)
            .semantics {
                role = Role.RadioButton
                selected = isSelected
                contentDescription = semanticLabel.contentDescription
                semanticLabel.stateDescription?.let { stateDescription = it }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(28.dp)
                .graphicsLayer {
                    val s = scaleState.value
                    scaleX = s
                    scaleY = s
                }
                .capsuleBottomContactShadow()
                .clip(pillShape)
                .background(if (isSelected) TrayTerracottaTintColor else TrayElevatedPaperColor)
                .then(
                    if (isSelected) {
                        Modifier.border(
                            width = 0.8.dp,
                            brush = TrayTerracottaBevelBrush,
                            shape = pillShape,
                        )
                    } else {
                        Modifier.border(
                            width = 0.6.dp,
                            brush = TrayPaperBevelBrush,
                            shape = pillShape,
                        )
                    },
                )
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(preset.dotDiameterDp.coerceAtMost(11.5f).dp)
                    .clip(CircleShape)
                    .background(if (isSelected) dotColor else TrayControlSecondaryColor.copy(alpha = 0.55f))
                    .border(width = 0.5.dp, color = TraySwatchOutlineColor, shape = CircleShape),
            )
            Text(
                text = preset.displayName,
                color = if (isSelected) TrayControlHighlightColor else TrayControlSecondaryColor,
                fontSize = 11.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                letterSpacing = 0.4.sp,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center,
                style = TrayEditorialTextStyle,
                onTextLayout = { result -> onTextLayout?.invoke(result) },
            )
        }
    }
}

@Composable
private fun PhysicalBrushInstrumentItem(
    tool: PaperBrushTool,
    inkColor: Color,
    isSelected: Boolean,
    targetElevationDp: Float,
    buttonWidthDp: Float,
    buttonHeightDp: Float,
    isReducedMotion: Boolean,
    modifier: Modifier = Modifier,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    onClick: () -> Unit,
) {
    val probe = paperToolTrayRecompProbe
    if (probe != null) {
        SideEffect { probe("brush:${tool.name}") }
    }
    val animatedLiftDpState: State<Float> = animateFloatAsState(
        targetValue = targetElevationDp,
        animationSpec = if (isReducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.62f, stiffness = 460f)
        },
        label = "paper_tool_lift_${tool.name}",
    )
    val interactionSource = remember { MutableInteractionSource() }
    val semanticLabel = PaperJournalAccessibilitySpec.brushToolSemantics(
        tool = tool,
        isSelected = isSelected,
    )
    val labelShape = RoundedCornerShape(9.dp)

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .widthIn(min = buttonWidthDp.coerceAtLeast(PaperJournalLayoutSafeAreaSpec.MIN_TOUCH_TARGET_DP).dp)
            .heightIn(min = (buttonHeightDp + 16f).coerceAtLeast(PaperJournalLayoutSafeAreaSpec.MIN_TOUCH_TARGET_DP).dp)
            .semantics {
                role = Role.Tab
                selected = isSelected
                contentDescription = semanticLabel.contentDescription
                semanticLabel.stateDescription?.let { stateDescription = it }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(top = 12.dp, bottom = 2.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier.drawWithCache {
                val brushWidthPx = 40.dp.toPx()
                val brushHeightPx = 58.dp.toPx()
                onDrawBehind {
                    val shadowSpec = PaperToolTrayMaterialSpec.computeBrushShadow(animatedLiftDpState.value)
                    val shadowWidthPx = brushWidthPx * shadowSpec.widthFraction
                    val shadowHeightPx = shadowSpec.heightDp.dp.toPx()
                    val centerX = size.width * 0.5f
                    val topY = brushHeightPx - shadowHeightPx * 0.45f
                    drawOval(
                        color = TrayBrushContactShadowColor.copy(alpha = shadowSpec.alpha),
                        topLeft = Offset(centerX - shadowWidthPx * 0.5f, topY),
                        size = Size(shadowWidthPx, shadowHeightPx),
                    )
                }
            },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Bottom,
        ) {
            Canvas(
                modifier = Modifier
                    .width(40.dp)
                    .height(58.dp)
                    .graphicsLayer {
                        // 选中画具物理弹簧上浮 10dp
                        translationY = -animatedLiftDpState.value.dp.toPx()
                    },
            ) {
                when (tool) {
                    PaperBrushTool.FOUNTAIN_PEN -> drawFountainPenVector(inkColor, isSelected)
                    PaperBrushTool.MARKER -> drawMarkerVector(inkColor, isSelected)
                    PaperBrushTool.PENCIL -> drawPencilVector(inkColor, isSelected)
                    PaperBrushTool.WATERCOLOR -> drawWatercolorBrushVector(inkColor, isSelected)
                    PaperBrushTool.ERASER -> drawEraserVector(isSelected)
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .clip(labelShape)
                    .then(
                        if (isSelected) {
                            Modifier
                                .background(TrayTerracottaTintColor)
                                .border(
                                    width = 0.6.dp,
                                    brush = TrayTerracottaBevelBrush,
                                    shape = labelShape,
                                )
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = 4.dp, vertical = 2.5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = tool.displayName,
                    color = if (isSelected) TrayControlHighlightColor else TrayControlSecondaryColor,
                    fontSize = 10.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    letterSpacing = 0.4.sp,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                    style = TrayEditorialTextStyle,
                    onTextLayout = { result -> onTextLayout?.invoke(result) },
                )
            }
        }
    }
}

/** 钢笔矢量绘制：抛光金属笔尖（含开缝与气孔）+ 暗金笔环 + 漆黑笔杆 + 墨水色环。 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFountainPenVector(
    inkColor: Color,
    isSelected: Boolean,
) {
    val cx = size.width * 0.5f
    val w = size.width
    val h = size.height

    // 金属钢笔尖
    val nibPath = Path().apply {
        moveTo(cx, h * 0.04f)
        lineTo(cx + w * 0.16f, h * 0.25f)
        lineTo(cx + w * 0.12f, h * 0.36f)
        lineTo(cx - w * 0.12f, h * 0.36f)
        lineTo(cx - w * 0.16f, h * 0.25f)
        close()
    }
    drawPath(
        path = nibPath,
        brush = Brush.horizontalGradient(
            colors = listOf(Color(0xFFB5A078), Color(0xFFF3E2B8), Color(0xFF8C764F)),
            startX = cx - w * 0.16f,
            endX = cx + w * 0.16f,
        ),
    )
    // 笔尖中缝与呼吸孔
    drawLine(
        color = Color(0xFF201D18),
        start = Offset(cx, h * 0.05f),
        end = Offset(cx, h * 0.23f),
        strokeWidth = 1.4f,
    )
    drawCircle(
        color = Color(0xFF201D18),
        radius = w * 0.036f,
        center = Offset(cx, h * 0.23f),
    )

    // 笔握与漆面笔杆
    drawRoundRect(
        brush = Brush.horizontalGradient(
            colors = listOf(Color(0xFF1B1D23), Color(0xFF343844), Color(0xFF16181D)),
            startX = cx - w * 0.22f,
            endX = cx + w * 0.22f,
        ),
        topLeft = Offset(cx - w * 0.21f, h * 0.35f),
        size = Size(w * 0.42f, h * 0.65f),
        cornerRadius = CornerRadius(6f, 6f),
    )
    // 墨水色标识环
    drawRect(
        color = inkColor,
        topLeft = Offset(cx - w * 0.21f, h * 0.44f),
        size = Size(w * 0.42f, h * 0.085f),
    )
    if (isSelected) {
        drawCircle(
            color = inkColor,
            radius = w * 0.055f,
            center = Offset(cx, h * 0.045f),
        )
    }
}

/** 斜头马克笔矢量绘制：斜切纤维笔头 + 金属颈环 + 墨水配色宽笔身。 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMarkerVector(
    inkColor: Color,
    isSelected: Boolean,
) {
    val cx = size.width * 0.5f
    val w = size.width
    val h = size.height

    // 斜切马克笔毡头
    val tipPath = Path().apply {
        moveTo(cx - w * 0.14f, h * 0.12f)
        lineTo(cx + w * 0.14f, h * 0.05f)
        lineTo(cx + w * 0.16f, h * 0.25f)
        lineTo(cx - w * 0.16f, h * 0.25f)
        close()
    }
    drawPath(path = tipPath, color = inkColor)

    // 银灰颈环
    drawRoundRect(
        brush = Brush.horizontalGradient(
            colors = listOf(Color(0xFF7B808C), Color(0xFFD5DBE6), Color(0xFF666B77)),
            startX = cx - w * 0.22f,
            endX = cx + w * 0.22f,
        ),
        topLeft = Offset(cx - w * 0.22f, h * 0.25f),
        size = Size(w * 0.44f, h * 0.10f),
        cornerRadius = CornerRadius(4f, 4f),
    )

    // 宽幅笔身
    drawRoundRect(
        brush = Brush.horizontalGradient(
            colors = listOf(
                inkColor.copy(alpha = 0.72f),
                inkColor,
                inkColor.copy(alpha = 0.58f),
            ),
            startX = cx - w * 0.26f,
            endX = cx + w * 0.26f,
        ),
        topLeft = Offset(cx - w * 0.26f, h * 0.34f),
        size = Size(w * 0.52f, h * 0.66f),
        cornerRadius = CornerRadius(8f, 8f),
    )
    if (isSelected) {
        drawLine(
            color = Color(0x88FFFFFF),
            start = Offset(cx - w * 0.12f, h * 0.38f),
            end = Offset(cx - w * 0.12f, h * 0.92f),
            strokeWidth = 2.2f,
            cap = StrokeCap.Round,
        )
    }
}

/** 木质铅笔矢量绘制：削尖雪松木锥 + 石墨笔芯 + 六角铅笔杆。 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPencilVector(
    inkColor: Color,
    isSelected: Boolean,
) {
    val cx = size.width * 0.5f
    val w = size.width
    val h = size.height

    // 雪松木削尖圆锥
    val woodPath = Path().apply {
        moveTo(cx, h * 0.05f)
        lineTo(cx + w * 0.18f, h * 0.34f)
        lineTo(cx - w * 0.18f, h * 0.34f)
        close()
    }
    drawPath(
        path = woodPath,
        brush = Brush.horizontalGradient(
            colors = listOf(Color(0xFFC5996C), Color(0xFFE7C79E), Color(0xFFB08256)),
            startX = cx - w * 0.18f,
            endX = cx + w * 0.18f,
        ),
    )

    // 石墨/彩铅笔尖
    val leadPath = Path().apply {
        moveTo(cx, h * 0.05f)
        lineTo(cx + w * 0.065f, h * 0.16f)
        lineTo(cx - w * 0.065f, h * 0.16f)
        close()
    }
    drawPath(path = leadPath, color = inkColor)

    // 六角木杆三棱面
    val bodyTop = h * 0.34f
    val bodyHeight = h * 0.66f
    drawRect(
        color = Color(0xFF2B2E36),
        topLeft = Offset(cx - w * 0.18f, bodyTop),
        size = Size(w * 0.12f, bodyHeight),
    )
    drawRect(
        color = Color(0xFF3E434E),
        topLeft = Offset(cx - w * 0.06f, bodyTop),
        size = Size(w * 0.12f, bodyHeight),
    )
    drawRect(
        color = Color(0xFF23252C),
        topLeft = Offset(cx + w * 0.06f, bodyTop),
        size = Size(w * 0.12f, bodyHeight),
    )
    // 顶部色环
    drawRect(
        color = inkColor.copy(alpha = if (isSelected) 0.95f else 0.72f),
        topLeft = Offset(cx - w * 0.18f, bodyTop + h * 0.06f),
        size = Size(w * 0.36f, h * 0.06f),
    )
}

/** 水彩毛笔矢量绘制：丰盈尖锋毛刷头 + 银色压纹金属箍 + 温润木质笔杆。 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawWatercolorBrushVector(
    inkColor: Color,
    isSelected: Boolean,
) {
    val cx = size.width * 0.5f
    val w = size.width
    val h = size.height

    // 水滴形水彩毛锋
    val bristlePath = Path().apply {
        moveTo(cx, h * 0.03f)
        cubicTo(
            cx + w * 0.24f,
            h * 0.16f,
            cx + w * 0.22f,
            h * 0.30f,
            cx + w * 0.15f,
            h * 0.36f,
        )
        lineTo(cx - w * 0.15f, h * 0.36f)
        cubicTo(
            cx - w * 0.22f,
            h * 0.30f,
            cx - w * 0.24f,
            h * 0.16f,
            cx,
            h * 0.03f,
        )
        close()
    }
    drawPath(
        path = bristlePath,
        brush = Brush.verticalGradient(
            colors = listOf(inkColor, inkColor.copy(alpha = 0.75f), Color(0xFF4A3D34)),
            startY = h * 0.03f,
            endY = h * 0.36f,
        ),
    )

    // 银色金属箍
    drawRoundRect(
        brush = Brush.horizontalGradient(
            colors = listOf(Color(0xFF8C929F), Color(0xFFE7ECF5), Color(0xFF707683)),
            startX = cx - w * 0.17f,
            endX = cx + w * 0.17f,
        ),
        topLeft = Offset(cx - w * 0.17f, h * 0.35f),
        size = Size(w * 0.34f, h * 0.15f),
        cornerRadius = CornerRadius(3f, 3f),
    )

    // 温润胡桃木笔杆
    drawRoundRect(
        brush = Brush.horizontalGradient(
            colors = listOf(Color(0xFF5D402C), Color(0xFF8F6548), Color(0xFF4B3221)),
            startX = cx - w * 0.18f,
            endX = cx + w * 0.18f,
        ),
        topLeft = Offset(cx - w * 0.18f, h * 0.49f),
        size = Size(w * 0.36f, h * 0.51f),
        cornerRadius = CornerRadius(5f, 5f),
    )
    if (isSelected) {
        drawCircle(
            color = Color(0x66FFFFFF),
            radius = w * 0.045f,
            center = Offset(cx - w * 0.05f, h * 0.18f),
        )
    }
}

/** 橡皮擦矢量绘制：柔润倒角象牙粉橡胶块 + 炭灰纸套。 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawEraserVector(
    isSelected: Boolean,
) {
    val cx = size.width * 0.5f
    val w = size.width
    val h = size.height

    // 顶部柔润橡胶头
    drawRoundRect(
        brush = Brush.horizontalGradient(
            colors = listOf(Color(0xFFDDC5BE), Color(0xFFF6E6E0), Color(0xFFCBB1A9)),
            startX = cx - w * 0.25f,
            endX = cx + w * 0.25f,
        ),
        topLeft = Offset(cx - w * 0.25f, h * 0.16f),
        size = Size(w * 0.50f, h * 0.34f),
        cornerRadius = CornerRadius(12f, 12f),
    )
    // 炭灰保护套
    drawRoundRect(
        brush = Brush.horizontalGradient(
            colors = listOf(Color(0xFF23262E), Color(0xFF393E4A), Color(0xFF1D1F26)),
            startX = cx - w * 0.27f,
            endX = cx + w * 0.27f,
        ),
        topLeft = Offset(cx - w * 0.27f, h * 0.44f),
        size = Size(w * 0.54f, h * 0.56f),
        cornerRadius = CornerRadius(6f, 6f),
    )
    // 纸套微装饰细线
    drawLine(
        color = if (isSelected) Color(0xFFF4F1EA) else Color(0x66DCE4F2),
        start = Offset(cx - w * 0.18f, h * 0.56f),
        end = Offset(cx + w * 0.18f, h * 0.56f),
        strokeWidth = 1.6f,
        cap = StrokeCap.Round,
    )
}

@Composable
private fun TrayActionIconButton(
    semanticLabel: PaperJournalSemanticLabel,
    enabled: Boolean,
    onClick: () -> Unit,
    highlighted: Boolean = false,
    touchTargetDp: Float = PaperJournalLayoutSafeAreaSpec.MIN_TOUCH_TARGET_DP,
    icon: @Composable (Color) -> Unit,
) {
    val tint = when {
        !enabled -> TrayControlDisabledColor
        highlighted -> TrayControlHighlightColor
        else -> TrayControlActiveColor
    }
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(touchTargetDp.coerceAtLeast(PaperJournalLayoutSafeAreaSpec.MIN_TOUCH_TARGET_DP).dp)
            .semantics {
                role = Role.Button
                contentDescription = semanticLabel.contentDescription
                semanticLabel.stateDescription?.let { stateDescription = it }
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (highlighted) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(TrayTerracottaTintColor)
                    .border(
                        width = 0.8.dp,
                        brush = TrayTerracottaBevelBrush,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                icon(tint)
            }
        } else {
            icon(tint)
        }
    }
}

@Composable
private fun StickerPickerChip(
    kind: JournalStickerKind,
    minHeightDp: Float,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val chipShape = RoundedCornerShape(14.dp)
    val semanticLabel = PaperJournalAccessibilitySpec.stickerKindSemantics(kind)
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .height(minHeightDp.coerceAtLeast(PaperJournalLayoutSafeAreaSpec.MIN_TOUCH_TARGET_DP).dp)
            .clip(chipShape)
            .background(TrayElevatedPaperColor)
            .border(width = 0.6.dp, brush = TrayPaperBevelBrush, shape = chipShape)
            .semantics {
                role = Role.Button
                contentDescription = semanticLabel.contentDescription
                semanticLabel.stateDescription?.let { stateDescription = it }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Canvas(modifier = Modifier.size(22.dp)) {
            val accent = when (kind) {
                JournalStickerKind.WASHI_TAPE_WARM -> Color(0xFFD4BEA0)
                JournalStickerKind.STAR_MARK -> TrayControlHighlightColor
                JournalStickerKind.ARROW_DOODLE -> TrayControlActiveColor
                else -> Color(kind.defaultColorArgb)
            }
            when (kind) {
                JournalStickerKind.WASHI_TAPE_WARM -> {
                    drawRoundRect(
                        color = accent.copy(alpha = 0.90f),
                        topLeft = Offset(size.width * 0.06f, size.height * 0.28f),
                        size = Size(size.width * 0.88f, size.height * 0.44f),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                    )
                    drawRoundRect(
                        color = TraySwatchOutlineColor,
                        topLeft = Offset(size.width * 0.06f, size.height * 0.28f),
                        size = Size(size.width * 0.88f, size.height * 0.44f),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                        style = Stroke(width = 0.7.dp.toPx()),
                    )
                }
                JournalStickerKind.DATE_STAMP -> {
                    val stroke = Stroke(width = 1.4.dp.toPx())
                    drawRoundRect(
                        color = accent,
                        topLeft = Offset(size.width * 0.08f, size.height * 0.22f),
                        size = Size(size.width * 0.84f, size.height * 0.56f),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                        style = stroke,
                    )
                    drawLine(
                        color = accent,
                        start = Offset(size.width * 0.24f, size.height * 0.50f),
                        end = Offset(size.width * 0.76f, size.height * 0.50f),
                        strokeWidth = 1.3.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                JournalStickerKind.WAX_SEAL -> {
                    drawCircle(color = accent, radius = size.minDimension * 0.42f)
                    drawCircle(
                        color = Color(0x88FFFFFF),
                        radius = size.minDimension * 0.26f,
                        style = Stroke(width = 1.2.dp.toPx()),
                    )
                }
                JournalStickerKind.POLAROID_CORNER -> {
                    val corner = Path().apply {
                        moveTo(size.width * 0.16f, size.height * 0.16f)
                        lineTo(size.width * 0.84f, size.height * 0.16f)
                        lineTo(size.width * 0.16f, size.height * 0.84f)
                        close()
                    }
                    drawPath(path = corner, color = accent)
                }
                JournalStickerKind.STAR_MARK -> {
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val r = size.minDimension * 0.40f
                    val star = Path().apply {
                        moveTo(cx, cy - r)
                        quadraticTo(cx + r * 0.14f, cy - r * 0.14f, cx + r, cy)
                        quadraticTo(cx + r * 0.14f, cy + r * 0.14f, cx, cy + r)
                        quadraticTo(cx - r * 0.14f, cy + r * 0.14f, cx - r, cy)
                        quadraticTo(cx - r * 0.14f, cy - r * 0.14f, cx, cy - r)
                        close()
                    }
                    drawPath(path = star, color = accent, style = Stroke(width = 1.5.dp.toPx(), join = StrokeJoin.Round))
                }
                JournalStickerKind.ARROW_DOODLE -> {
                    val stroke = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    val shaft = Path().apply {
                        moveTo(size.width * 0.14f, size.height * 0.72f)
                        quadraticTo(size.width * 0.44f, size.height * 0.24f, size.width * 0.84f, size.height * 0.46f)
                    }
                    drawPath(path = shaft, color = accent, style = stroke)
                    val head = Path().apply {
                        moveTo(size.width * 0.64f, size.height * 0.26f)
                        lineTo(size.width * 0.86f, size.height * 0.46f)
                        lineTo(size.width * 0.62f, size.height * 0.64f)
                    }
                    drawPath(path = head, color = accent, style = stroke)
                }
            }
        }
        Text(
            text = kind.displayName,
            color = TrayControlActiveColor,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.4.sp,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis,
            style = TrayEditorialTextStyle,
            onTextLayout = { result -> onTextLayout?.invoke(result) },
        )
    }
}

@Composable
private fun StickerTrayIcon(tint: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path().apply {
            moveTo(size.width * 0.18f, size.height * 0.20f)
            lineTo(size.width * 0.82f, size.height * 0.20f)
            lineTo(size.width * 0.82f, size.height * 0.56f)
            lineTo(size.width * 0.56f, size.height * 0.82f)
            lineTo(size.width * 0.18f, size.height * 0.82f)
            close()
            moveTo(size.width * 0.56f, size.height * 0.82f)
            lineTo(size.width * 0.56f, size.height * 0.56f)
            lineTo(size.width * 0.82f, size.height * 0.56f)
        }
        drawPath(path = path, color = tint, style = stroke)
    }
}

@Composable
private fun TextNoteTrayIcon(tint: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path().apply {
            moveTo(size.width * 0.22f, size.height * 0.24f)
            lineTo(size.width * 0.78f, size.height * 0.24f)
            moveTo(size.width * 0.50f, size.height * 0.24f)
            lineTo(size.width * 0.50f, size.height * 0.78f)
            moveTo(size.width * 0.36f, size.height * 0.78f)
            lineTo(size.width * 0.64f, size.height * 0.78f)
        }
        drawPath(path = path, color = tint, style = stroke)
    }
}

@Composable
private fun UndoArrowIcon(tint: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path().apply {
            moveTo(size.width * 0.36f, size.height * 0.24f)
            lineTo(size.width * 0.16f, size.height * 0.44f)
            lineTo(size.width * 0.36f, size.height * 0.64f)
            moveTo(size.width * 0.18f, size.height * 0.44f)
            lineTo(size.width * 0.62f, size.height * 0.44f)
            cubicTo(
                size.width * 0.84f,
                size.height * 0.44f,
                size.width * 0.84f,
                size.height * 0.78f,
                size.width * 0.58f,
                size.height * 0.78f,
            )
            lineTo(size.width * 0.36f, size.height * 0.78f)
        }
        drawPath(path = path, color = tint, style = stroke)
    }
}

@Composable
private fun RedoArrowIcon(tint: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path().apply {
            moveTo(size.width * 0.64f, size.height * 0.24f)
            lineTo(size.width * 0.84f, size.height * 0.44f)
            lineTo(size.width * 0.64f, size.height * 0.64f)
            moveTo(size.width * 0.82f, size.height * 0.44f)
            lineTo(size.width * 0.38f, size.height * 0.44f)
            cubicTo(
                size.width * 0.16f,
                size.height * 0.44f,
                size.width * 0.16f,
                size.height * 0.78f,
                size.width * 0.42f,
                size.height * 0.78f,
            )
            lineTo(size.width * 0.64f, size.height * 0.78f)
        }
        drawPath(path = path, color = tint, style = stroke)
    }
}

@Composable
private fun ClearStrokesIcon(tint: Color) {
    Canvas(modifier = Modifier.size(19.dp)) {
        val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path().apply {
            moveTo(size.width * 0.24f, size.height * 0.24f)
            lineTo(size.width * 0.76f, size.height * 0.76f)
            moveTo(size.width * 0.76f, size.height * 0.24f)
            lineTo(size.width * 0.24f, size.height * 0.76f)
        }
        drawCircle(color = tint.copy(alpha = 0.22f), radius = size.minDimension * 0.46f, style = stroke)
        drawPath(path = path, color = tint, style = stroke)
    }
}

@Composable
private fun CollapseChevronIcon(tint: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path().apply {
            moveTo(size.width * 0.22f, size.height * 0.38f)
            lineTo(size.width * 0.50f, size.height * 0.66f)
            lineTo(size.width * 0.78f, size.height * 0.38f)
        }
        drawPath(path = path, color = tint, style = stroke)
    }
}
