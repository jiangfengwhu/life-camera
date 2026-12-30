package com.lifecamera.app.ui.journal

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine

private val TraySurfaceColor = Color(0xEB121318)
private val TrayBorderColor = Color(0x38DCE4F2)
private val TrayControlActiveColor = Color(0xFFF4F1EA)
private val TrayControlHighlightColor = Color(0xFFE7C582)
private val TrayControlDisabledColor = Color(0x558E97A8)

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
) {
    val trayExpandProgress by animateFloatAsState(
        targetValue = if (uiState.isTrayExpanded) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 380f),
        label = "paper_tool_tray_expand",
    )

    val stickerStripProgress by animateFloatAsState(
        targetValue = if (uiState.isTrayExpanded && uiState.isStickerPickerOpen) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "paper_sticker_strip_expand",
    )

    // 托盘完全收起时不占位拦截触摸
    if (trayExpandProgress <= 0.01f && !uiState.isTrayExpanded) {
        return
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
                val hiddenOffsetPx = 240.dp.toPx()
                translationY = (1f - trayExpandProgress) * hiddenOffsetPx
                val s = 0.96f + 0.04f * trayExpandProgress
                scaleX = s
                scaleY = s
            }
            .clip(trayShape)
            .background(TraySurfaceColor)
            .border(width = 0.5.dp, color = TrayBorderColor, shape = trayShape)
            .padding(top = 10.dp, bottom = 8.dp),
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

        // 1.5 物理弹簧展开：6 枚无印极简实体贴纸与和纸胶带微选择条
        if (stickerStripProgress > 0.02f || uiState.isStickerPickerOpen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = stickerStripProgress.coerceIn(0f, 1f)
                        scaleY = (0.76f + 0.24f * p)
                        translationY = (1f - p) * 14.dp.toPx()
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
                        onClick = {
                            tactile.playPaperJournalCue(PaperTactileCue.STICKER_PLACE)
                            onPickSticker(kind)
                        },
                    )
                }
            }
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
                    onClick = {
                        tactile.playPaperJournalCue(PaperTactileCue.INK_SELECT)
                        onSelectInk(index)
                    },
                )
            }
        }

        // 2.5 画具行旁极克制三档笔触粗细切换（细 / 中 / 粗，热区 >= 48dp + INK_SELECT 轻触觉）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val weightDotTint = if (uiState.activeTool.isEraser) TrayControlActiveColor else activeInkColor
            for (preset in PaperStrokeWeightPreset.entries) {
                StrokeWeightPresetDot(
                    preset = preset,
                    dotColor = weightDotTint,
                    isSelected = uiState.strokeWeightPreset == preset,
                    touchTargetDp = layoutSpec.weightDotTouchTargetDp,
                    onClick = {
                        tactile.playPaperJournalCue(PaperTactileCue.INK_SELECT)
                        onSelectStrokeWeight(preset)
                    },
                )
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        // 3. 拟物物理笔具托盘（5 支精工矢量画具，选中上浮 10dp + 棘轮触觉）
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
private fun InkSwatchDot(
    swatch: PaperInkSwatch,
    isSelected: Boolean,
    isPhotoAdaptive: Boolean,
    touchTargetDp: Float,
    onClick: () -> Unit,
) {
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.18f else 1.0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 480f),
        label = "ink_swatch_scale_${swatch.id}",
    )
    val swatchColor = Color(swatch.argb)
    val interactionSource = remember { MutableInteractionSource() }
    val semanticLabel = PaperJournalAccessibilitySpec.inkSwatchSemantics(
        swatch = swatch,
        isPhotoAdaptive = isPhotoAdaptive,
        isSelected = isSelected,
    )
    val ringWidth = when {
        isSelected -> 2.dp
        isPhotoAdaptive -> 0.5.dp
        else -> 0.75.dp
    }
    val ringColor = when {
        isSelected -> Color(0xFFF4F1EA)
        isPhotoAdaptive -> TrayControlHighlightColor
        else -> Color(0x66DCE4F2)
    }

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
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .border(
                    width = ringWidth,
                    color = ringColor,
                    shape = CircleShape,
                )
                .padding(if (isSelected) 3.dp else if (isPhotoAdaptive) 2.dp else 1.dp)
                .clip(CircleShape)
                .background(swatchColor),
        )
    }
}

@Composable
private fun StrokeWeightPresetDot(
    preset: PaperStrokeWeightPreset,
    dotColor: Color,
    isSelected: Boolean,
    touchTargetDp: Float,
    onClick: () -> Unit,
) {
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.16f else 1.0f,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = 480f),
        label = "stroke_weight_scale_${preset.name}",
    )
    val interactionSource = remember { MutableInteractionSource() }
    val semanticLabel = PaperJournalAccessibilitySpec.strokeWeightSemantics(
        preset = preset,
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
                .size(24.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .then(
                    if (isSelected) {
                        Modifier.border(
                            width = 1.dp,
                            color = TrayControlActiveColor.copy(alpha = 0.88f),
                            shape = CircleShape,
                        )
                    } else {
                        Modifier.border(
                            width = 0.5.dp,
                            color = TrayBorderColor,
                            shape = CircleShape,
                        )
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(preset.dotDiameterDp.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) dotColor else TrayControlActiveColor.copy(alpha = 0.58f)),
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
    onClick: () -> Unit,
) {
    val animatedLiftDp by animateFloatAsState(
        targetValue = targetElevationDp,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 460f),
        label = "paper_tool_lift_${tool.name}",
    )
    val interactionSource = remember { MutableInteractionSource() }
    val semanticLabel = PaperJournalAccessibilitySpec.brushToolSemantics(
        tool = tool,
        isSelected = isSelected,
    )

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .width(buttonWidthDp.coerceAtLeast(PaperJournalLayoutSafeAreaSpec.MIN_TOUCH_TARGET_DP).dp)
            .height(buttonHeightDp.coerceAtLeast(PaperJournalLayoutSafeAreaSpec.MIN_TOUCH_TARGET_DP).dp)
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
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Canvas(
            modifier = Modifier
                .width(42.dp)
                .height(64.dp)
                .graphicsLayer {
                    // 选中画具物理弹簧上浮 10dp
                    translationY = -animatedLiftDp.dp.toPx()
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
        icon(tint)
    }
}

@Composable
private fun StickerPickerChip(
    kind: JournalStickerKind,
    minHeightDp: Float,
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
            .background(Color(0xFF1D1F28))
            .border(width = 0.5.dp, color = TrayBorderColor, shape = chipShape)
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
            val accent = Color(kind.defaultColorArgb)
            when (kind) {
                JournalStickerKind.WASHI_TAPE_WARM -> {
                    drawRoundRect(
                        color = accent.copy(alpha = 0.85f),
                        topLeft = Offset(size.width * 0.06f, size.height * 0.28f),
                        size = Size(size.width * 0.88f, size.height * 0.44f),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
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
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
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
