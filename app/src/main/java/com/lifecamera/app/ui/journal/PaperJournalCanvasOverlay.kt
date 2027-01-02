package com.lifecamera.app.ui.journal

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.accessibility.ReducedMotionPolicy
import com.lifecamera.app.ui.museum.FrameJournalPreviewBudget
import com.lifecamera.app.ui.museum.MuseumFrameJournalPreviewContract
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.theme.LifeFonts
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal val WarmObsidianSurfaceBase = Color(0xFF1E1A16)
private val SelectionWarmIvoryBorder = Color(0xFFF5EFE4)
private val DeleteMicroBadgeBg = WarmObsidianSurfaceBase.copy(alpha = 0.90f)
private val RewindArcIvoryColor = Color(0xFFF5EFE4)
private val RewindArcBoundaryColor = Color(0xFFE7C582)
private val RewindBadgeSurface = WarmObsidianSurfaceBase.copy(alpha = 0.85f)
private val TextNoteDarkPillSurface = WarmObsidianSurfaceBase.copy(alpha = 0.46f)
private val ObsidianBevelTopHighlight = Color(0xFFFFFFFF).copy(alpha = 0.24f)
private val ObsidianBevelBottomShadow = Color(0xFF000000).copy(alpha = 0.45f)
private val ObsidianMicroBevelBrush = Brush.verticalGradient(
    colors = listOf(ObsidianBevelTopHighlight, ObsidianBevelBottomShadow),
)

/**
 * Round 82 手账画布实体贴纸（火漆印章 / 和纸胶带 / 卡纸相角贴）与暖棉纸文字便签工业材质契约
 * （纯 Kotlin 常量与安全数学辅助函数，零 Android 运行时依赖）：
 * - 火漆印章 `WAX_SEAL`：落纸接触底影、融蜡圆顶偏左上受光径向渐变、压印凹环双倒角与星纹压印底边；
 * - 和纸胶带 `WASHI_TAPE_WARM`：极轻贴合底影、顶亮底主色垂直受光渐变、克制半透纤维斜纹与微亮上沿；
 * - 卡纸相角贴 `POLAROID_CORNER`：斜边折痕接触影、左上至斜边对角受光微渐变与 0.6.dp 纸缘受光高光；
 * - 浅棉纸文字便签与删除微钮：0.6.dp 顶亮底暗棉纸微倒角、1.0.dp 暖褐接触微影及 0.8.dp 删除微钮暖褐底影。
 */
object PaperStickerAndNoteMaterialSpec {
    // 共用暖褐接触投影基色
    const val CONTACT_SHADOW_COLOR_ARGB: Long = 0xFF2B1C0EL

    // 1. 火漆印章 WAX_SEAL 融蜡立体浮雕
    const val WAX_SEAL_SHADOW_OFFSET_Y_FRACTION: Float = 0.06f
    const val WAX_SEAL_SHADOW_ALPHA: Float = 0.24f
    const val WAX_SEAL_HIGHLIGHT_OFFSET_X_FRACTION: Float = -0.22f
    const val WAX_SEAL_HIGHLIGHT_OFFSET_Y_FRACTION: Float = -0.24f
    const val WAX_SEAL_HIGHLIGHT_TARGET_ARGB: Long = 0xFFFFFFFFL
    const val WAX_SEAL_HIGHLIGHT_BLEND_WEIGHT: Float = 0.18f
    const val WAX_SEAL_EDGE_DARKEN_TARGET_ARGB: Long = 0xFF2B1C0EL
    const val WAX_SEAL_EDGE_DARKEN_BLEND_WEIGHT: Float = 0.26f
    const val WAX_SEAL_BODY_ALPHA: Float = 0.95f
    const val WAX_SEAL_RECESSED_SHADOW_ARGB: Long = 0xFF2B1C0EL
    const val WAX_SEAL_RECESSED_SHADOW_ALPHA: Float = 0.30f
    const val WAX_SEAL_LOWER_LIP_HIGHLIGHT_ARGB: Long = 0xFFFFFDF8L
    const val WAX_SEAL_LOWER_LIP_HIGHLIGHT_ALPHA: Float = 0.30f
    const val WAX_SEAL_STAR_SHADOW_ARGB: Long = 0xFF2B1C0EL
    const val WAX_SEAL_STAR_SHADOW_ALPHA: Float = 0.26f
    const val WAX_SEAL_STAR_SHADOW_OFFSET_Y_FRACTION: Float = 0.03f
    const val WAX_SEAL_STAR_HIGHLIGHT_ARGB: Long = 0xFFFFFDF8L
    const val WAX_SEAL_STAR_HIGHLIGHT_ALPHA: Float = 0.84f

    // 2. 和纸胶带 WASHI_TAPE_WARM 半透贴纸质感
    const val WASHI_TAPE_SHADOW_OFFSET_Y_FRACTION: Float = 0.045f
    const val WASHI_TAPE_SHADOW_ALPHA: Float = 0.14f
    const val WASHI_TAPE_TOP_HIGHLIGHT_ARGB: Long = 0xFFFFFDF8L
    const val WASHI_TAPE_TOP_HIGHLIGHT_BLEND_WEIGHT: Float = 0.12f
    const val WASHI_TAPE_BODY_ALPHA: Float = 0.80f
    const val WASHI_TAPE_FIBER_STRIPE_ARGB: Long = 0xFFFFFDF8L
    const val WASHI_TAPE_FIBER_STRIPE_ALPHA: Float = 0.20f
    const val WASHI_TAPE_TOP_RIM_HIGHLIGHT_ALPHA: Float = 0.36f
    const val WASHI_TAPE_OUTLINE_SHADOW_ALPHA: Float = 0.14f

    // 3. 卡纸相角贴 POLAROID_CORNER 立体卡纸插角
    const val POLAROID_CORNER_CREASE_SHADOW_ARGB: Long = 0xFF2B1C0EL
    const val POLAROID_CORNER_CREASE_SHADOW_ALPHA: Float = 0.26f
    const val POLAROID_CORNER_CREASE_SHADOW_OFFSET_FRACTION: Float = 0.04f
    const val POLAROID_CORNER_TOP_LIGHT_ARGB: Long = 0xFFFFFDF8L
    const val POLAROID_CORNER_TOP_LIGHT_BLEND_WEIGHT: Float = 0.10f
    const val POLAROID_CORNER_EDGE_DARKEN_ARGB: Long = 0xFF2B1C0EL
    const val POLAROID_CORNER_EDGE_DARKEN_BLEND_WEIGHT: Float = 0.14f
    const val POLAROID_CORNER_BODY_ALPHA: Float = 0.92f
    const val POLAROID_CORNER_EDGE_HIGHLIGHT_WIDTH_DP: Float = 0.6f
    const val POLAROID_CORNER_EDGE_HIGHLIGHT_ARGB: Long = 0xFFFFFDF8L
    const val POLAROID_CORNER_EDGE_HIGHLIGHT_ALPHA: Float = 0.36f

    // 4. 暖棉纸文字便签条（isDarkInk == true）& 删除微钮落纸闭环
    const val COTTON_NOTE_BEVEL_WIDTH_DP: Float = 0.6f
    const val COTTON_NOTE_BEVEL_TOP_ARGB: Long = 0xFFFFFFFFL
    const val COTTON_NOTE_BEVEL_TOP_ALPHA: Float = 0.65f
    const val COTTON_NOTE_BEVEL_BOTTOM_ARGB: Long = 0xFF8C7863L
    const val COTTON_NOTE_BEVEL_BOTTOM_ALPHA: Float = 0.28f
    const val COTTON_NOTE_CONTACT_SHADOW_HEIGHT_DP: Float = 1.0f
    const val COTTON_NOTE_CONTACT_SHADOW_ARGB: Long = 0xFF2B1C0EL
    const val COTTON_NOTE_CONTACT_SHADOW_ALPHA: Float = 0.18f

    const val DELETE_MICRO_BUTTON_SHADOW_OFFSET_Y_DP: Float = 0.8f
    const val DELETE_MICRO_BUTTON_SHADOW_ARGB: Long = 0xFF2B1C0EL
    const val DELETE_MICRO_BUTTON_SHADOW_ALPHA: Float = 0.34f

    /** 将混合权重安全钳位至 [0f, 1f]，防御 NaN / ±Infinity / 负值与超上限。 */
    fun clampFraction(value: Float): Float = when {
        value.isNaN() -> 0f
        value <= 0f -> 0f
        value >= 1f -> 1f
        else -> value
    }

    /**
     * 纯 Kotlin ARGB 通道线性混合：保留 [baseArgb] 的 Alpha 通道，将 RGB 按 [weight]（安全钳位至 0f..1f）向 [targetArgb] 混合。
     */
    fun blendArgb(baseArgb: Long, targetArgb: Long, weight: Float): Long {
        val t = clampFraction(weight)
        val invT = 1f - t
        val baseA = (baseArgb ushr 24) and 0xFFL
        val baseR = ((baseArgb ushr 16) and 0xFFL).toFloat()
        val baseG = ((baseArgb ushr 8) and 0xFFL).toFloat()
        val baseB = (baseArgb and 0xFFL).toFloat()

        val targetR = ((targetArgb ushr 16) and 0xFFL).toFloat()
        val targetG = ((targetArgb ushr 8) and 0xFFL).toFloat()
        val targetB = (targetArgb and 0xFFL).toFloat()

        val outR = (baseR * invT + targetR * t).roundToInt().coerceIn(0, 255).toLong()
        val outG = (baseG * invT + targetG * t).roundToInt().coerceIn(0, 255).toLong()
        val outB = (baseB * invT + targetB * t).roundToInt().coerceIn(0, 255).toLong()
        return (baseA shl 24) or (outR shl 16) or (outG shl 8) or outB
    }

    /** 计算安全像素偏移量；非有限值或负尺寸自动归零，杜绝 NaN 与越界。 */
    fun computeOffsetPx(dimensionPx: Float, ratio: Float): Float {
        if (!dimensionPx.isFinite() || !ratio.isFinite() || dimensionPx <= 0f) return 0f
        return dimensionPx * ratio
    }

    /** 计算火漆印章融蜡圆顶偏左上受光圆心 `(cx - 0.22r, cy - 0.24r)`，非有限输入安全退化。 */
    fun computeWaxSealHighlightCenter(cx: Float, cy: Float, radius: Float): Pair<Float, Float> {
        val safeCx = if (cx.isFinite()) cx else 0f
        val safeCy = if (cy.isFinite()) cy else 0f
        val safeR = if (radius.isFinite() && radius > 0f) radius else 0f
        return Pair(
            safeCx + safeR * WAX_SEAL_HIGHLIGHT_OFFSET_X_FRACTION,
            safeCy + safeR * WAX_SEAL_HIGHLIGHT_OFFSET_Y_FRACTION,
        )
    }
}

/** 仅用于同包单测观测 Rewind 指示器组合次数的零开销内部探针；生产环境恒为 null。 */
internal var paperRewindIndicatorRecompProbe: (() -> Unit)? = null

private fun readPaperCanvasAnimatorDurationScale(context: Context): Float =
    runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE,
        )
    }.getOrDefault(ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE)

/**
 * 叠加在全屏整张照片之上的 iOS Paper 风格非破坏性手账画布（手绘笔迹 + 贴纸/和纸胶带 + 可拖拽文字便签）。
 *
 * 渲染与交互特性：
 * - 底层笔迹采用 `CompositingStrategy.Offscreen` 离屏合成，使橡皮擦（`BlendMode.Clear`）仅擦除手账笔迹而绝不损伤底图照片；
 * - 顶层叠加贴纸/和纸胶带与自由文字便签图层，支持单指拖拽、双指缩放/旋转、点击选中与再次轻点便签原地编辑；
 * - 选中态显示极克制 `0.5.dp` 暖象牙微框与删除微钮，轻触画布空白处即时取消选中；
 * - 所有笔迹与图层均以归一化坐标（`0f..1f`）提交，保证跨屏与离线高清导出 100% 等比对齐。
 */
@Composable
fun PaperJournalCanvasOverlay(
    strokes: List<JournalStroke>,
    activeTool: PaperBrushTool,
    activeInkColorArgb: Long,
    isDrawingEnabled: Boolean,
    onStrokeCommitted: (JournalStroke) -> Unit,
    modifier: Modifier = Modifier,
    stickers: List<JournalStickerItem> = emptyList(),
    textNotes: List<JournalTextNoteItem> = emptyList(),
    defaultDateLabel: String = "",
    selectedLayerId: String? = null,
    onSelectLayer: (String?) -> Unit = {},
    onStickerTransformCommitted: (JournalStickerItem) -> Unit = {},
    onTextNoteTransformCommitted: (JournalTextNoteItem) -> Unit = {},
    onRequestEditTextNote: (JournalTextNoteItem) -> Unit = {},
    onDeleteSelectedLayer: (String) -> Unit = {},
    canvasScale: Float = 1.0f,
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    undoDepth: Int = 0,
    redoDepth: Int = 0,
    onRewindUndo: () -> Unit = {},
    onRewindRedo: () -> Unit = {},
    onRewindActiveChanged: (Boolean) -> Unit = {},
    strokeWeightPreset: PaperStrokeWeightPreset = PaperStrokeWeightPreset.MEDIUM,
    renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    motionPolicy: ReducedMotionPolicy? = null,
    tactile: TactileEngine? = null,
    onFrictionDecision: ((PaperFrictionDecision) -> Unit)? = null,
) {
    val context = LocalContext.current
    val resolvedMotionPolicy = motionPolicy ?: remember(context) {
        ReducedMotionAdaptationSpec.resolveMotionPolicy(
            readPaperCanvasAnimatorDurationScale(context),
        )
    }
    val isReducedMotion = resolvedMotionPolicy.isReducedMotion ||
        !resolvedMotionPolicy.enableAmbientBreathing

    val latestTool by rememberUpdatedState(activeTool)
    val latestInkArgb by rememberUpdatedState(activeInkColorArgb)
    val latestWeightPreset by rememberUpdatedState(strokeWeightPreset)
    val latestRenderTier by rememberUpdatedState(renderTier)
    val latestOnCommit by rememberUpdatedState(onStrokeCommitted)
    val latestSelectedLayerId by rememberUpdatedState(selectedLayerId)
    val latestOnSelectLayer by rememberUpdatedState(onSelectLayer)
    val latestCanvasScale by rememberUpdatedState(canvasScale)
    val latestCanUndo by rememberUpdatedState(canUndo)
    val latestCanRedo by rememberUpdatedState(canRedo)
    val latestUndoDepth by rememberUpdatedState(undoDepth)
    val latestRedoDepth by rememberUpdatedState(redoDepth)
    val latestOnRewindUndo by rememberUpdatedState(onRewindUndo)
    val latestOnRewindRedo by rememberUpdatedState(onRewindRedo)
    val latestOnRewindActiveChanged by rememberUpdatedState(onRewindActiveChanged)
    val latestTactile by rememberUpdatedState(tactile)
    val latestOnFrictionDecision by rememberUpdatedState(onFrictionDecision)

    // 纸面摩擦与离散触觉防抖状态容器（非 Snapshot 状态，更新零 Compose 重组开销）
    val frictionStateHolder = remember { PaperFrictionStateHolder() }

    // 长篇手账渲染与采样预算（依据已提交笔迹总数与热降级档位单调平滑降载）
    val canvasRenderBudget = remember(strokes.size, renderTier) {
        resolvePaperCanvasRenderBudget(
            committedStrokeCount = strokes.size,
            renderTier = renderTier,
        )
    }
    val latestCanvasRenderBudget by rememberUpdatedState(canvasRenderBudget)
    val canvasRenderBudgetState = rememberUpdatedState(canvasRenderBudget)

    // 实时落笔缓冲点、仅预览用单帧预测笔尖与渲染版本号（避免每帧重新分配大集合；预测点绝不写入持久化笔迹）
    val activePoints = remember { mutableListOf<JournalStrokePoint>() }
    var predictedTipPoint by remember { mutableStateOf<JournalStrokePoint?>(null) }
    var activeStrokeTool by remember { mutableStateOf(activeTool) }
    var activeStrokeColorArgb by remember { mutableStateOf(activeInkColorArgb) }
    var activeStrokeWeightMultiplier by remember { mutableFloatStateOf(strokeWeightPreset.multiplier) }
    var activeRevision by remember { mutableIntStateOf(0) }
    val reusablePath = remember { Path() }
    var canvasSizePx by remember { mutableStateOf(IntSize.Zero) }
    val committedStrokesState = rememberUpdatedState(strokes)

    // 双指旋转 Rewind 撤销/重做实时状态与双指中心坐标
    var rewindState by remember { mutableStateOf(PaperRewindGestureState.IDLE) }
    var rewindCentroidPx by remember { mutableStateOf(Offset.Zero) }
    var lastVisibleRewindGeometry by remember {
        mutableStateOf(PaperRewindGestureSpec.computeArcGeometry(PaperRewindGestureState.IDLE, 0, 0))
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { canvasSizePx = it },
    ) {
        // 1. 离屏矢量手绘笔迹层（已提交笔迹经 drawWithCache 零每帧路径分配缓存，实时笔迹增量绘制）
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // 离屏图层隔离，确保橡皮擦 BlendMode.Clear 仅作用于手账笔迹层
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .pointerInput(isDrawingEnabled) {
                    if (!isDrawingEnabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (down.isConsumed) return@awaitEachGesture

                        // 若当前已有选中的贴纸或文字便签，轻触空白处即时取消选中，绝不误画杂笔
                        if (latestSelectedLayerId != null) {
                            latestOnSelectLayer(null)
                            down.consume()
                            return@awaitEachGesture
                        }

                        val widthPx = size.width.toFloat()
                        val heightPx = size.height.toFloat()
                        if (widthPx <= 1f || heightPx <= 1f) return@awaitEachGesture

                        val tool = latestTool
                        val colorArgb = latestInkArgb
                        val weightMultiplier = latestWeightPreset.multiplier
                        activeStrokeTool = tool
                        activeStrokeColorArgb = colorArgb
                        activeStrokeWeightMultiplier = weightMultiplier
                        activePoints.clear()
                        predictedTipPoint = null

                        val minDimPx = min(widthPx, heightPx)
                        var lastPos = down.position
                        var lastTimeMs = down.uptimeMillis
                        var smoothedWidthRatio = 1f

                        val firstPoint = PaperJournalContract.toNormalizedPoint(
                            pixelX = down.position.x,
                            pixelY = down.position.y,
                            canvasWidthPx = widthPx,
                            canvasHeightPx = heightPx,
                            widthRatio = 1f,
                            timestampMs = down.uptimeMillis,
                        )
                        activePoints.add(firstPoint)
                        activeRevision++
                        val penDownDecision = PaperJournalFrictionSpec.evaluateStrokePenDown(
                            state = frictionStateHolder.state,
                            nowMs = down.uptimeMillis,
                            tool = tool,
                            renderTier = latestRenderTier,
                        )
                        frictionStateHolder.state = penDownDecision.nextState
                        dispatchPaperFrictionDecision(
                            tactile = latestTactile,
                            decision = penDownDecision,
                            renderTier = latestRenderTier,
                            onDecision = latestOnFrictionDecision,
                        )
                        down.consume()

                        var abortedByMultiTouch = false

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressedChanges = event.changes.filter { it.pressed }

                            // 第二根手指介入：放弃未完成的单指杂笔，进入双指 Rewind / 放大镜仲裁
                            if (pressedChanges.size >= 2) {
                                abortedByMultiTouch = true
                                activePoints.clear()
                                predictedTipPoint = null
                                activeRevision++
                                break
                            }

                            val activeChange = event.changes.firstOrNull { it.id == down.id }
                            if (activeChange == null || !activeChange.pressed) {
                                break
                            }

                            val currentPos = activeChange.position
                            val dx = currentPos.x - lastPos.x
                            val dy = currentPos.y - lastPos.y
                            val currentBudget = latestCanvasRenderBudget

                            if (PaperCanvasRenderBudgetSpec.shouldAcceptSamplePoint(
                                    dxPx = dx,
                                    dyPx = dy,
                                    canvasMinDimensionPx = minDimPx,
                                    budget = currentBudget,
                                )
                            ) {
                                val distPx = hypot(dx, dy)
                                val dtMs = (activeChange.uptimeMillis - lastTimeMs).coerceAtLeast(1L)
                                val velocityPxPerSec = distPx / (dtMs / 1000f)
                                val distDp = distPx / density.coerceAtLeast(0.5f)
                                val frictionDecision = PaperJournalFrictionSpec.evaluateStrokeMove(
                                    state = frictionStateHolder.state,
                                    distanceDp = distDp,
                                    deltaTimeMs = dtMs,
                                    nowMs = activeChange.uptimeMillis,
                                    tool = tool,
                                    renderTier = latestRenderTier,
                                )
                                frictionStateHolder.state = frictionDecision.nextState
                                dispatchPaperFrictionDecision(
                                    tactile = latestTactile,
                                    decision = frictionDecision,
                                    renderTier = latestRenderTier,
                                    onDecision = latestOnFrictionDecision,
                                )
                                // 使用 PaperCalligraphyStrokeSpec 速度低通滤波，消除速度尖峰锯齿
                                smoothedWidthRatio = PaperCalligraphyStrokeSpec.computeVelocityWidthRatio(
                                    tool = tool,
                                    velocityPxPerSec = velocityPxPerSec,
                                    previousWidthRatio = smoothedWidthRatio,
                                )

                                if (activePoints.size < PaperJournalContract.MAX_POINTS_PER_STROKE) {
                                    activePoints.add(
                                        PaperJournalContract.toNormalizedPoint(
                                            pixelX = currentPos.x,
                                            pixelY = currentPos.y,
                                            canvasWidthPx = widthPx,
                                            canvasHeightPx = heightPx,
                                            widthRatio = smoothedWidthRatio,
                                            timestampMs = activeChange.uptimeMillis,
                                        ),
                                    )
                                    // 单帧低延迟触控预测笔尖（仅实时预览使用，绝不写入 activePoints 与持久化文档）
                                    predictedTipPoint = if (currentBudget.enableTouchPrediction && activePoints.size >= 2) {
                                        computePredictedStrokeTip(
                                            previousPoint = activePoints[activePoints.size - 2],
                                            latestPoint = activePoints[activePoints.size - 1],
                                            renderTier = latestRenderTier,
                                        )
                                    } else {
                                        null
                                    }
                                    activeRevision++
                                }
                                lastPos = currentPos
                                lastTimeMs = activeChange.uptimeMillis
                            }
                            activeChange.consume()
                        }

                        // 松手或中断时立即清零预测笔尖，保证提交的 JournalStroke 100% 仅含真实采样点
                        predictedTipPoint = null
                        if (!abortedByMultiTouch && activePoints.isNotEmpty()) {
                            val committed = JournalStroke(
                                id = "stroke_${System.currentTimeMillis()}_${System.nanoTime() and 0xFFFF}",
                                tool = tool,
                                colorArgb = colorArgb,
                                baseWidthNormalized = tool.baseWidthNormalized,
                                opacity = tool.defaultOpacity,
                                points = activePoints.toList(),
                                weightMultiplier = weightMultiplier,
                            ).sanitized()
                            activePoints.clear()
                            activeRevision++
                            latestOnCommit(committed)
                        } else {
                            activePoints.clear()
                            activeRevision++
                        }

                        // 双指介入后仲裁经典 Rewind 旋转手势（仅在未选中贴纸/便签且画布为 1.0x 时激活）
                        if (abortedByMultiTouch) {
                            var localRewind = PaperRewindGestureState.IDLE
                            var notifiedActive = false
                            try {
                                while (true) {
                                    val multiEvent = awaitPointerEvent()
                                    val pressed = multiEvent.changes.filter { it.pressed }
                                    if (pressed.size < 2) break

                                    val eligible = PaperRewindGestureSpec.canEngageRewind(
                                        selectedLayerId = latestSelectedLayerId,
                                        canvasScale = latestCanvasScale,
                                        isDrawingEnabled = isDrawingEnabled,
                                    )
                                    val rotDelta = multiEvent.calculateRotation()
                                    val zoomFactor = multiEvent.calculateZoom()
                                    val centroid = multiEvent.calculateCentroid(useCurrent = false)
                                    if (centroid != Offset.Unspecified) {
                                        rewindCentroidPx = centroid
                                    }

                                    val stepResult = PaperRewindGestureSpec.advance(
                                        state = localRewind,
                                        rotationDeltaDeg = rotDelta,
                                        zoomFactor = zoomFactor,
                                        canUndo = latestCanUndo,
                                        canRedo = latestCanRedo,
                                        undoDepth = latestUndoDepth,
                                        redoDepth = latestRedoDepth,
                                        eligible = eligible,
                                    )
                                    localRewind = stepResult.state
                                    rewindState = localRewind

                                    val rewindNowMs = multiEvent.changes.firstOrNull()?.uptimeMillis
                                        ?: SystemClock.uptimeMillis()
                                    val boundaryDecision = PaperJournalFrictionSpec.evaluateRewindBoundary(
                                        state = frictionStateHolder.state,
                                        hitBoundary = localRewind.hitBoundary,
                                        nowMs = rewindNowMs,
                                        renderTier = latestRenderTier,
                                    )
                                    frictionStateHolder.state = boundaryDecision.nextState
                                    dispatchPaperFrictionDecision(
                                        tactile = latestTactile,
                                        decision = boundaryDecision,
                                        renderTier = latestRenderTier,
                                        onDecision = latestOnFrictionDecision,
                                    )

                                    if (localRewind.isActive && !notifiedActive) {
                                        notifiedActive = true
                                        latestOnRewindActiveChanged(true)
                                    }

                                    if (stepResult.undoStepsToApply > 0) {
                                        repeat(stepResult.undoStepsToApply) {
                                            latestOnRewindUndo()
                                        }
                                    }
                                    if (stepResult.redoStepsToApply > 0) {
                                        repeat(stepResult.redoStepsToApply) {
                                            latestOnRewindRedo()
                                        }
                                    }

                                    if (localRewind.isActive) {
                                        lastVisibleRewindGeometry = PaperRewindGestureSpec.computeArcGeometry(
                                            state = localRewind,
                                            undoDepth = latestUndoDepth,
                                            redoDepth = latestRedoDepth,
                                        )
                                    }

                                    if (stepResult.shouldConsumePointer) {
                                        multiEvent.changes.forEach { it.consume() }
                                    }
                                    if (localRewind.abortedByZoom) {
                                        // 明确为捏合放大意图，礼让给父容器放大镜
                                        break
                                    }
                                }
                            } finally {
                                rewindState = PaperRewindGestureState.IDLE
                                frictionStateHolder.state = PaperJournalFrictionSpec.resetRewindBoundary(
                                    frictionStateHolder.state,
                                )
                                if (notifiedActive) {
                                    latestOnRewindActiveChanged(false)
                                }
                            }
                        }
                    }
                }
                .drawWithCache {
                    val currentStrokes = committedStrokesState.value
                    val currentCanvasBudget = canvasRenderBudgetState.value
                    val minDim = min(size.width, size.height)
                    val editBudget = FrameJournalPreviewBudget(
                        isRenderable = minDim > 1f,
                        innerWidthPx = size.width,
                        innerHeightPx = size.height,
                        minDimensionPx = minDim,
                        scaleRatioToReference = 1.0f,
                        strokeWidthScale = 1.0f,
                        minStrokeWidthPx = PaperJournalContract.MIN_STROKE_WIDTH_PX,
                        maxStrokeWidthPx = PaperJournalContract.MAX_STROKE_WIDTH_PX,
                        stickerScaleMultiplier = 1.0f,
                        textNoteScaleMultiplier = 1.0f,
                        pencilGrainStride = 1,
                    )
                    val cachedCommitted = if (editBudget.isRenderable) {
                        buildCachedStrokeDrawCommands(
                            strokes = currentStrokes,
                            canvasSize = size,
                            budget = editBudget,
                            renderBudget = currentCanvasBudget,
                        )
                    } else {
                        emptyList()
                    }
                    onDrawBehind {
                        // 读取 revision 以触发活跃笔迹增量重绘（不触发已提交路径缓存重建）
                        @Suppress("UNUSED_VARIABLE")
                        val tick = activeRevision

                        if (!editBudget.isRenderable) return@onDrawBehind

                        // 1. 绘制缓存的已提交矢量图层笔迹（零每帧 Path 分配）
                        for (cmd in cachedCommitted) {
                            drawCachedStrokeCommand(cmd)
                        }

                        // 2. 绘制当前正在书写的实时笔迹（零分配复用 Path，可选追加单帧预测笔尖预览）
                        if (activePoints.isNotEmpty()) {
                            drawStrokePoints(
                                points = activePoints,
                                tool = activeStrokeTool,
                                colorArgb = activeStrokeColorArgb,
                                baseWidthNormalized = activeStrokeTool.baseWidthNormalized,
                                weightMultiplier = activeStrokeWeightMultiplier,
                                opacity = activeStrokeTool.defaultOpacity,
                                minDim = minDim,
                                reusablePath = reusablePath,
                                renderBudget = currentCanvasBudget,
                                predictedTip = predictedTipPoint,
                            )
                        }
                    }
                },
        )

        // 2. 非破坏性贴纸/和纸胶带图层
        if (canvasSizePx.width > 1 && canvasSizePx.height > 1) {
            val canvasW = canvasSizePx.width.toFloat()
            val canvasH = canvasSizePx.height.toFloat()
            val minDimPx = min(canvasW, canvasH)

            for (sticker in stickers) {
                key(sticker.id) {
                    StickerCanvasLayerItem(
                        sticker = sticker,
                        canvasWidthPx = canvasW,
                        canvasHeightPx = canvasH,
                        minDimPx = minDimPx,
                        defaultDateLabel = defaultDateLabel,
                        isSelected = sticker.id == selectedLayerId,
                        isInteractive = isDrawingEnabled,
                        onSelect = { onSelectLayer(sticker.id) },
                        onTransformCommitted = onStickerTransformCommitted,
                        onStickerSettled = { settledKind, settledAtMs ->
                            val settleDecision = PaperJournalFrictionSpec.evaluateStickerSettle(
                                state = frictionStateHolder.state,
                                stickerKind = settledKind,
                                nowMs = settledAtMs,
                                renderTier = latestRenderTier,
                            )
                            frictionStateHolder.state = settleDecision.nextState
                            dispatchPaperFrictionDecision(
                                tactile = latestTactile,
                                decision = settleDecision,
                                renderTier = latestRenderTier,
                                onDecision = latestOnFrictionDecision,
                            )
                        },
                        onDelete = { onDeleteSelectedLayer(sticker.id) },
                    )
                }
            }

            // 3. 自由排版手账文字便签图层
            for (note in textNotes) {
                key(note.id) {
                    TextNoteCanvasLayerItem(
                        note = note,
                        canvasWidthPx = canvasW,
                        canvasHeightPx = canvasH,
                        minDimPx = minDimPx,
                        isSelected = note.id == selectedLayerId,
                        isInteractive = isDrawingEnabled,
                        onSelect = { onSelectLayer(note.id) },
                        onRequestEdit = { onRequestEditTextNote(note) },
                        onTransformCommitted = onTextNoteTransformCommitted,
                        onDelete = { onDeleteSelectedLayer(note.id) },
                    )
                }
            }
        }

        // 4. 双指旋转 Rewind 弧形微指示器（仅激活时浮现，drawWithCache 零分配 + 物理弹簧收起，零渐隐）
        val liveGeometry = PaperRewindGestureSpec.computeArcGeometry(
            state = rewindState,
            undoDepth = undoDepth,
            redoDepth = redoDepth,
        )
        val displayGeometry = if (liveGeometry.isVisible) liveGeometry else lastVisibleRewindGeometry
        RewindArcMicroIndicator(
            visible = rewindState.isActive,
            geometry = displayGeometry,
            centroidPx = rewindCentroidPx,
            canvasSizePx = canvasSizePx,
            isReducedMotion = isReducedMotion,
        )
    }
}

/**
 * 轻量内部测试入口：供同包 Robolectric 单测直接驱动双指 Rewind 弧形微指示器验证零重组与减弱动效 `snap()`。
 */
@Composable
internal fun RewindArcMicroIndicatorForTest(
    visible: Boolean,
    geometry: PaperRewindArcGeometry,
    centroidPx: Offset = Offset(540f, 960f),
    canvasSizePx: IntSize = IntSize(1080, 1920),
    isReducedMotion: Boolean = false,
) {
    RewindArcMicroIndicator(
        visible = visible,
        geometry = geometry,
        centroidPx = centroidPx,
        canvasSizePx = canvasSizePx,
        isReducedMotion = isReducedMotion,
    )
}

/**
 * iOS Paper 经典双指 Rewind 弧形刻度微指示器：
 * - 使用 `Modifier.drawWithCache` 零分配绘制半透明暖象牙弧线与刻度；
 * - 中心展示等宽 `tnum` 剩余步数刻度；
 * - 弹簧进度以 `State<Float>` 延迟下沉至 `Modifier.graphicsLayer` 读取，配合 `derivedStateOf` 收起态卸载，
 *   实现 60fps 零重组；减弱动效模式下自动切换为 `snap()` 瞬时出现/卸载，严守零渐隐转场。
 */
@Composable
private fun RewindArcMicroIndicator(
    visible: Boolean,
    geometry: PaperRewindArcGeometry,
    centroidPx: Offset,
    canvasSizePx: IntSize,
    isReducedMotion: Boolean = false,
) {
    val probe = paperRewindIndicatorRecompProbe
    if (probe != null) {
        SideEffect { probe() }
    }

    val springProgressState: State<Float> = animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (isReducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.78f, stiffness = 460f)
        },
        label = "paper_rewind_arc_spring",
    )
    val latestVisible = rememberUpdatedState(visible)
    val shouldRender by remember {
        derivedStateOf {
            latestVisible.value || springProgressState.value > 0.02f
        }
    }
    if (!shouldRender) return
    if (canvasSizePx.width <= 1 || canvasSizePx.height <= 1) return

    val density = LocalDensity.current
    val diameterDp = 112.dp
    val diameterPx = with(density) { diameterDp.toPx() }
    val halfPx = diameterPx * 0.5f
    val marginPx = with(density) { 16.dp.toPx() }

    val rawX = if (centroidPx.x.isFinite() && centroidPx != Offset.Zero) centroidPx.x else canvasSizePx.width * 0.5f
    val rawY = if (centroidPx.y.isFinite() && centroidPx != Offset.Zero) centroidPx.y else canvasSizePx.height * 0.5f
    val clampedX = rawX.coerceIn(halfPx + marginPx, (canvasSizePx.width - halfPx - marginPx).coerceAtLeast(halfPx))
    val clampedY = rawY.coerceIn(halfPx + marginPx, (canvasSizePx.height - halfPx - marginPx).coerceAtLeast(halfPx))

    val arcTint = if (geometry.hitBoundary) RewindArcBoundaryColor else RewindArcIvoryColor

    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    x = (clampedX - halfPx).roundToInt(),
                    y = (clampedY - halfPx).roundToInt(),
                )
            }
            .size(diameterDp)
            .graphicsLayer {
                transformOrigin = TransformOrigin.Center
                val p = springProgressState.value
                val s = (0.72f + 0.28f * p).coerceIn(0.01f, 1.08f)
                scaleX = s
                scaleY = s
                alpha = p.coerceIn(0f, 1f)
            }
            .drawWithCache {
                val strokeWidthPx = 2.2.dp.toPx()
                val trackStroke = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
                val activeStroke = Stroke(width = strokeWidthPx, cap = StrokeCap.Round)
                val inset = strokeWidthPx + 4.dp.toPx()
                val arcSize = Size(
                    width = (size.width - inset * 2f).coerceAtLeast(1f),
                    height = (size.height - inset * 2f).coerceAtLeast(1f),
                )
                val arcTopLeft = Offset(inset, inset)
                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                val radius = arcSize.minDimension * 0.5f
                val badgeRadius = radius + 2.dp.toPx()
                val bevelStrokeWidthPx = 0.6.dp.toPx()
                val bevelStroke = Stroke(width = bevelStrokeWidthPx)
                val bevelBrush = Brush.verticalGradient(
                    colors = listOf(ObsidianBevelTopHighlight, ObsidianBevelBottomShadow),
                    startY = center.y - badgeRadius,
                    endY = center.y + badgeRadius,
                )
                val tickOuterR = radius - 3.dp.toPx()
                val tickInnerR = radius - 8.dp.toPx()
                val tickStrokePx = 1.1.dp.toPx()

                onDrawBehind {
                    // 极克制暖黑曜石圆轨底环 + 0.6.dp 顶象牙/底深炭方向性微倒角
                    drawCircle(
                        color = RewindBadgeSurface,
                        radius = badgeRadius,
                        center = center,
                    )
                    drawCircle(
                        brush = bevelBrush,
                        radius = badgeRadius - bevelStrokeWidthPx * 0.5f,
                        center = center,
                        style = bevelStroke,
                    )
                    drawArc(
                        color = RewindArcIvoryColor.copy(alpha = 0.20f),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = trackStroke,
                    )
                    // 暖象牙动态旋转进度弧
                    drawArc(
                        color = arcTint.copy(alpha = 0.90f),
                        startAngle = geometry.startAngleDeg,
                        sweepAngle = geometry.sweepAngleDeg,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = activeStroke,
                    )
                    // 精密机械棘轮刻度线
                    val ticks = geometry.tickCount.coerceIn(1, PaperRewindGestureSpec.ARC_MAX_TICKS)
                    val spanDeg = 220f
                    val baseStart = -90f - spanDeg * 0.5f
                    for (i in 0 until ticks) {
                        val frac = if (ticks <= 1) 0.5f else i.toFloat() / (ticks - 1).toFloat()
                        val deg = baseStart + frac * spanDeg
                        val rad = Math.toRadians(deg.toDouble())
                        val cosA = cos(rad).toFloat()
                        val sinA = sin(rad).toFloat()
                        drawLine(
                            color = arcTint.copy(alpha = 0.36f),
                            start = Offset(center.x + cosA * tickInnerR, center.y + sinA * tickInnerR),
                            end = Offset(center.x + cosA * tickOuterR, center.y + sinA * tickOuterR),
                            strokeWidth = tickStrokePx,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = geometry.labelText.ifBlank { "0" },
            color = arcTint,
            style = TextStyle(
                fontFamily = LifeFonts.TechMono,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum",
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun StickerCanvasLayerItem(
    sticker: JournalStickerItem,
    canvasWidthPx: Float,
    canvasHeightPx: Float,
    minDimPx: Float,
    defaultDateLabel: String,
    isSelected: Boolean,
    isInteractive: Boolean,
    onSelect: () -> Unit,
    onTransformCommitted: (JournalStickerItem) -> Unit,
    onStickerSettled: (JournalStickerKind, Long) -> Unit = { _, _ -> },
    onDelete: () -> Unit,
) {
    val density = LocalDensity.current
    val latestSticker by rememberUpdatedState(sticker)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestOnCommit by rememberUpdatedState(onTransformCommitted)
    val latestOnStickerSettled by rememberUpdatedState(onStickerSettled)

    var liveDxPx by remember(sticker.id, sticker.x, sticker.y) { mutableFloatStateOf(0f) }
    var liveDyPx by remember(sticker.id, sticker.x, sticker.y) { mutableFloatStateOf(0f) }
    var liveZoom by remember(sticker.id, sticker.scale) { mutableFloatStateOf(1f) }
    var liveRotDelta by remember(sticker.id, sticker.rotationDeg) { mutableFloatStateOf(0f) }

    val (baseW, baseH) = PaperJournalStickerAndExportContract.computeStickerSizePx(
        kind = sticker.kind,
        canvasMinDimensionPx = minDimPx,
        scale = sticker.scale,
    )
    val padPx = with(density) { 10.dp.toPx() }
    val boxW = baseW + padPx * 2f
    val boxH = baseH + padPx * 2f

    val centerX = sticker.x * canvasWidthPx + liveDxPx
    val centerY = sticker.y * canvasHeightPx + liveDyPx
    val effectiveRotation = PaperJournalStickerAndExportContract.sanitizeRotationDeg(
        sticker.rotationDeg + liveRotDelta,
    )

    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    x = (centerX - boxW * 0.5f).roundToInt(),
                    y = (centerY - boxH * 0.5f).roundToInt(),
                )
            }
            .size(
                width = with(density) { boxW.toDp() },
                height = with(density) { boxH.toDp() },
            )
            .graphicsLayer {
                transformOrigin = TransformOrigin.Center
                rotationZ = effectiveRotation
                scaleX = liveZoom
                scaleY = liveZoom
            }
            .semantics {
                contentDescription = sticker.kind.accessibilityDescription
            }
            .pointerInput(sticker.id, isInteractive) {
                if (!isInteractive) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    latestOnSelect()

                    var accDx = 0f
                    var accDy = 0f
                    var accZoom = 1f
                    var accRot = 0f
                    var moved = false
                    var lastEventTimeMs = down.uptimeMillis

                    while (true) {
                        val event = awaitPointerEvent()
                        lastEventTimeMs = event.changes.firstOrNull()?.uptimeMillis ?: lastEventTimeMs
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break

                        val pan = event.calculatePan()
                        val zoom = if (pressed.size >= 2) event.calculateZoom() else 1f
                        val rot = if (pressed.size >= 2) event.calculateRotation() else 0f

                        if (pan != Offset.Zero || abs(zoom - 1f) > 0.002f || abs(rot) > 0.2f) {
                            moved = true
                            // 将局部坐标系平移按当前旋转角与缩放换算回画布全局坐标
                            val rad = Math.toRadians((latestSticker.rotationDeg + accRot).toDouble())
                            val cosA = cos(rad).toFloat()
                            val sinA = sin(rad).toFloat()
                            val worldDx = (pan.x * cosA - pan.y * sinA) * accZoom
                            val worldDy = (pan.x * sinA + pan.y * cosA) * accZoom

                            accDx += worldDx
                            accDy += worldDy
                            val targetScale = PaperJournalStickerAndExportContract.sanitizeLayerScale(
                                latestSticker.scale * accZoom * zoom,
                            )
                            accZoom = (targetScale / latestSticker.scale.coerceAtLeast(0.1f)).coerceIn(0.2f, 5f)
                            accRot += rot

                            liveDxPx = accDx
                            liveDyPx = accDy
                            liveZoom = accZoom
                            liveRotDelta = accRot
                        }
                        event.changes.forEach { it.consume() }
                    }

                    if (moved) {
                        val updated = PaperJournalStickerAndExportContract.applyStickerTransform(
                            item = latestSticker,
                            deltaPxX = accDx,
                            deltaPxY = accDy,
                            canvasWidthPx = canvasWidthPx,
                            canvasHeightPx = canvasHeightPx,
                            zoomFactor = accZoom,
                            rotationDeltaDeg = accRot,
                        )
                        liveDxPx = 0f
                        liveDyPx = 0f
                        liveZoom = 1f
                        liveRotDelta = 0f
                        latestOnCommit(updated)
                        latestOnStickerSettled(updated.kind, lastEventTimeMs)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(
                    width = with(density) { baseW.toDp() },
                    height = with(density) { baseH.toDp() },
                )
                .then(
                    if (isSelected) {
                        Modifier.border(
                            width = 0.5.dp,
                            color = SelectionWarmIvoryBorder.copy(alpha = 0.88f),
                            shape = RoundedCornerShape(6.dp),
                        )
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            StickerVectorCanvas(
                sticker = sticker,
                defaultDateLabel = defaultDateLabel,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (isSelected && isInteractive) {
            LayerDeleteMicroButton(
                contentDesc = "删除选中的${sticker.kind.displayName}",
                onClick = onDelete,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 12.dp, y = (-12).dp),
            )
        }
    }
}

@Composable
private fun TextNoteCanvasLayerItem(
    note: JournalTextNoteItem,
    canvasWidthPx: Float,
    canvasHeightPx: Float,
    minDimPx: Float,
    isSelected: Boolean,
    isInteractive: Boolean,
    onSelect: () -> Unit,
    onRequestEdit: () -> Unit,
    onTransformCommitted: (JournalTextNoteItem) -> Unit,
    onDelete: () -> Unit,
) {
    val density = LocalDensity.current
    val latestNote by rememberUpdatedState(note)
    val latestSelected by rememberUpdatedState(isSelected)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestOnRequestEdit by rememberUpdatedState(onRequestEdit)
    val latestOnCommit by rememberUpdatedState(onTransformCommitted)

    var measuredSizePx by remember { mutableStateOf(IntSize.Zero) }
    var liveDxPx by remember(note.id, note.x, note.y) { mutableFloatStateOf(0f) }
    var liveDyPx by remember(note.id, note.x, note.y) { mutableFloatStateOf(0f) }
    var liveZoom by remember(note.id, note.scale) { mutableFloatStateOf(1f) }
    var liveRotDelta by remember(note.id, note.rotationDeg) { mutableFloatStateOf(0f) }

    val fontSizePx = PaperJournalStickerAndExportContract.computeTextNoteFontSizePx(
        canvasMinDimensionPx = minDimPx,
        scale = note.scale,
    )
    val fontSizeSp = with(density) { fontSizePx.toSp() }
    val textColor = Color(note.colorArgb)
    val isDarkInk = textColor.luminance() < 0.36f
    val pillColor = if (isDarkInk) Color(0xD6F5EFE4) else TextNoteDarkPillSurface
    val fontFamily = remember(note.fontStyle) { resolveComposeFontFamily(note.fontStyle) }
    val maxWidthDp = with(density) { (canvasWidthPx * 0.78f).coerceAtLeast(120f).toDp() }

    val centerX = note.x * canvasWidthPx + liveDxPx
    val centerY = note.y * canvasHeightPx + liveDyPx
    val effectiveRotation = PaperJournalStickerAndExportContract.sanitizeRotationDeg(
        note.rotationDeg + liveRotDelta,
    )

    Box(
        modifier = Modifier
            .onSizeChanged { measuredSizePx = it }
            .offset {
                IntOffset(
                    x = (centerX - measuredSizePx.width * 0.5f).roundToInt(),
                    y = (centerY - measuredSizePx.height * 0.5f).roundToInt(),
                )
            }
            .graphicsLayer {
                transformOrigin = TransformOrigin.Center
                rotationZ = effectiveRotation
                scaleX = liveZoom
                scaleY = liveZoom
            }
            .semantics {
                contentDescription = "文字便签：${note.text}"
            }
            .pointerInput(note.id, isInteractive) {
                if (!isInteractive) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val wasAlreadySelected = latestSelected
                    if (!wasAlreadySelected) {
                        latestOnSelect()
                    }

                    var accDx = 0f
                    var accDy = 0f
                    var accZoom = 1f
                    var accRot = 0f
                    var totalTravel = 0f
                    var transformed = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break

                        val pan = event.calculatePan()
                        val zoom = if (pressed.size >= 2) event.calculateZoom() else 1f
                        val rot = if (pressed.size >= 2) event.calculateRotation() else 0f

                        totalTravel += hypot(pan.x, pan.y)
                        if (totalTravel > 6f || abs(zoom - 1f) > 0.002f || abs(rot) > 0.2f) {
                            transformed = true
                            val rad = Math.toRadians((latestNote.rotationDeg + accRot).toDouble())
                            val cosA = cos(rad).toFloat()
                            val sinA = sin(rad).toFloat()
                            val worldDx = (pan.x * cosA - pan.y * sinA) * accZoom
                            val worldDy = (pan.x * sinA + pan.y * cosA) * accZoom

                            accDx += worldDx
                            accDy += worldDy
                            val targetScale = PaperJournalStickerAndExportContract.sanitizeLayerScale(
                                latestNote.scale * accZoom * zoom,
                            )
                            accZoom = (targetScale / latestNote.scale.coerceAtLeast(0.1f)).coerceIn(0.2f, 5f)
                            accRot += rot

                            liveDxPx = accDx
                            liveDyPx = accDy
                            liveZoom = accZoom
                            liveRotDelta = accRot
                        }
                        event.changes.forEach { it.consume() }
                    }

                    if (transformed) {
                        val updated = PaperJournalStickerAndExportContract.applyTextNoteTransform(
                            item = latestNote,
                            deltaPxX = accDx,
                            deltaPxY = accDy,
                            canvasWidthPx = canvasWidthPx,
                            canvasHeightPx = canvasHeightPx,
                            zoomFactor = accZoom,
                            rotationDeltaDeg = accRot,
                        )
                        liveDxPx = 0f
                        liveDyPx = 0f
                        liveZoom = 1f
                        liveRotDelta = 0f
                        latestOnCommit(updated)
                    } else if (wasAlreadySelected) {
                        // 轻点已选中的文字便签进入原地编辑
                        latestOnRequestEdit()
                    }
                }
            }
            .padding(10.dp),
        contentAlignment = Alignment.Center,
    ) {
        val noteShape = RoundedCornerShape(8.dp)
        Box(
            modifier = Modifier
                .widthIn(min = 48.dp, max = maxWidthDp)
                .then(
                    if (isDarkInk) {
                        Modifier.drawWithCache {
                            val cornerRadiusPx = 8.dp.toPx()
                            val shadowOffsetYPx = PaperStickerAndNoteMaterialSpec.COTTON_NOTE_CONTACT_SHADOW_HEIGHT_DP.dp.toPx()
                            val shadowColor = Color(PaperStickerAndNoteMaterialSpec.COTTON_NOTE_CONTACT_SHADOW_ARGB)
                                .copy(alpha = PaperStickerAndNoteMaterialSpec.COTTON_NOTE_CONTACT_SHADOW_ALPHA)
                            val bevelStrokeWidthPx = PaperStickerAndNoteMaterialSpec.COTTON_NOTE_BEVEL_WIDTH_DP.dp.toPx()
                            val bevelInsetPx = if (isSelected) {
                                0.5.dp.toPx() + bevelStrokeWidthPx * 0.5f
                            } else {
                                bevelStrokeWidthPx * 0.5f
                            }
                            val bevelStroke = Stroke(width = bevelStrokeWidthPx)
                            val bevelBrush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(PaperStickerAndNoteMaterialSpec.COTTON_NOTE_BEVEL_TOP_ARGB)
                                        .copy(alpha = PaperStickerAndNoteMaterialSpec.COTTON_NOTE_BEVEL_TOP_ALPHA),
                                    Color(PaperStickerAndNoteMaterialSpec.COTTON_NOTE_BEVEL_BOTTOM_ARGB)
                                        .copy(alpha = PaperStickerAndNoteMaterialSpec.COTTON_NOTE_BEVEL_BOTTOM_ALPHA),
                                ),
                                startY = 0f,
                                endY = size.height.coerceAtLeast(1f),
                            )
                            val bevelSize = Size(
                                width = (size.width - bevelInsetPx * 2f).coerceAtLeast(1f),
                                height = (size.height - bevelInsetPx * 2f).coerceAtLeast(1f),
                            )
                            val bevelCorner = (cornerRadiusPx - bevelInsetPx).coerceAtLeast(1f)
                            onDrawWithContent {
                                drawRoundRect(
                                    color = shadowColor,
                                    topLeft = Offset(0f, shadowOffsetYPx),
                                    size = size,
                                    cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
                                )
                                drawContent()
                                drawRoundRect(
                                    brush = bevelBrush,
                                    topLeft = Offset(bevelInsetPx, bevelInsetPx),
                                    size = bevelSize,
                                    cornerRadius = CornerRadius(bevelCorner, bevelCorner),
                                    style = bevelStroke,
                                )
                            }
                        }
                    } else {
                        Modifier
                    },
                )
                .clip(noteShape)
                .background(pillColor)
                .then(
                    when {
                        isSelected -> Modifier.border(
                            width = 0.5.dp,
                            color = SelectionWarmIvoryBorder.copy(alpha = 0.90f),
                            shape = noteShape,
                        )
                        !isDarkInk -> Modifier.border(
                            width = 0.6.dp,
                            brush = ObsidianMicroBevelBrush,
                            shape = noteShape,
                        )
                        else -> Modifier
                    },
                )
                .padding(horizontal = 12.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = note.text,
                color = textColor,
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = fontSizeSp,
                    lineHeight = (fontSizeSp.value * 1.24f).sp,
                    textAlign = TextAlign.Center,
                    fontFeatureSettings = "tnum",
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    shadow = Shadow(
                        color = Color(0x80000000),
                        offset = Offset(0f, 1.5f),
                        blurRadius = 4f,
                    ),
                ),
            )
        }

        if (isSelected && isInteractive) {
            LayerDeleteMicroButton(
                contentDesc = "删除选中的文字便签",
                onClick = onDelete,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 12.dp, y = (-12).dp),
            )
        }
    }
}

@Composable
private fun LayerDeleteMicroButton(
    contentDesc: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(48.dp)
            .semantics {
                role = Role.Button
                contentDescription = contentDesc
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
                .size(22.dp)
                .drawWithCache {
                    val shadowOffsetYPx = PaperStickerAndNoteMaterialSpec.DELETE_MICRO_BUTTON_SHADOW_OFFSET_Y_DP.dp.toPx()
                    val shadowRadius = size.minDimension * 0.5f
                    val shadowCenter = Offset(size.width * 0.5f, size.height * 0.5f + shadowOffsetYPx)
                    val shadowColor = Color(PaperStickerAndNoteMaterialSpec.DELETE_MICRO_BUTTON_SHADOW_ARGB)
                        .copy(alpha = PaperStickerAndNoteMaterialSpec.DELETE_MICRO_BUTTON_SHADOW_ALPHA)
                    onDrawBehind {
                        drawCircle(
                            color = shadowColor,
                            radius = shadowRadius,
                            center = shadowCenter,
                        )
                    }
                }
                .clip(CircleShape)
                .background(DeleteMicroBadgeBg)
                .border(
                    width = 0.6.dp,
                    brush = ObsidianMicroBevelBrush,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(10.dp)) {
                val sw = 1.4.dp.toPx()
                drawLine(
                    color = SelectionWarmIvoryBorder,
                    start = Offset(size.width * 0.2f, size.height * 0.2f),
                    end = Offset(size.width * 0.8f, size.height * 0.8f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = SelectionWarmIvoryBorder,
                    start = Offset(size.width * 0.8f, size.height * 0.2f),
                    end = Offset(size.width * 0.2f, size.height * 0.8f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

@Composable
private fun StickerVectorCanvas(
    sticker: JournalStickerItem,
    defaultDateLabel: String,
    modifier: Modifier = Modifier,
    fontScaleFactor: Float = 1.0f,
) {
    val baseColor = Color(sticker.colorArgb)
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            when (sticker.kind) {
                JournalStickerKind.WASHI_TAPE_WARM -> {
                    val jagW = (w * 0.032f).coerceAtLeast(3f)
                    val steps = 6
                    val tapePath = Path().apply {
                        moveTo(jagW, 0f)
                        lineTo(w - jagW, 0f)
                        for (i in 1..steps) {
                            val y = h * (i.toFloat() / steps)
                            val x = if (i % 2 == 1) w else w - jagW
                            lineTo(x, y)
                        }
                        lineTo(jagW, h)
                        for (i in steps - 1 downTo 0) {
                            val y = h * (i.toFloat() / steps)
                            val x = if (i % 2 == 1) 0f else jagW
                            lineTo(x, y)
                        }
                        close()
                    }
                    // 1. 沿锯齿轮廓向下偏移 h * 0.045f 的极轻贴合底影
                    val shadowOffsetY = PaperStickerAndNoteMaterialSpec.computeOffsetPx(
                        h,
                        PaperStickerAndNoteMaterialSpec.WASHI_TAPE_SHADOW_OFFSET_Y_FRACTION,
                    )
                    withTransform({ translate(top = shadowOffsetY) }) {
                        drawPath(
                            path = tapePath,
                            color = Color(PaperStickerAndNoteMaterialSpec.CONTACT_SHADOW_COLOR_ARGB)
                                .copy(alpha = PaperStickerAndNoteMaterialSpec.WASHI_TAPE_SHADOW_ALPHA),
                        )
                    }
                    // 2. 轻微垂直受光渐变主体（顶沿混 #FFFDF8 @ 0.12f → 底沿主色）
                    val topTapeColor = Color(
                        PaperStickerAndNoteMaterialSpec.blendArgb(
                            baseArgb = sticker.colorArgb,
                            targetArgb = PaperStickerAndNoteMaterialSpec.WASHI_TAPE_TOP_HIGHLIGHT_ARGB,
                            weight = PaperStickerAndNoteMaterialSpec.WASHI_TAPE_TOP_HIGHLIGHT_BLEND_WEIGHT,
                        ),
                    ).copy(alpha = PaperStickerAndNoteMaterialSpec.WASHI_TAPE_BODY_ALPHA)
                    val bottomTapeColor = baseColor.copy(alpha = PaperStickerAndNoteMaterialSpec.WASHI_TAPE_BODY_ALPHA)
                    drawPath(
                        path = tapePath,
                        brush = Brush.verticalGradient(
                            colors = listOf(topTapeColor, bottomTapeColor),
                            startY = 0f,
                            endY = h.coerceAtLeast(1f),
                        ),
                    )
                    // 3. 克制半透纤维斜纹
                    val fiberColor = Color(PaperStickerAndNoteMaterialSpec.WASHI_TAPE_FIBER_STRIPE_ARGB)
                        .copy(alpha = PaperStickerAndNoteMaterialSpec.WASHI_TAPE_FIBER_STRIPE_ALPHA)
                    var x = h * 0.35f
                    while (x < w - h * 0.15f) {
                        drawLine(
                            color = fiberColor,
                            start = Offset(x, h * 0.08f),
                            end = Offset(x - h * 0.35f, h * 0.92f),
                            strokeWidth = (h * 0.032f).coerceAtLeast(1f),
                            cap = StrokeCap.Round,
                        )
                        x += h * 0.42f
                    }
                    // 4. 微亮上沿与暖褐微边
                    val rimWidth = (h * 0.026f).coerceAtLeast(1f)
                    drawLine(
                        color = Color(PaperStickerAndNoteMaterialSpec.WASHI_TAPE_TOP_HIGHLIGHT_ARGB)
                            .copy(alpha = PaperStickerAndNoteMaterialSpec.WASHI_TAPE_TOP_RIM_HIGHLIGHT_ALPHA),
                        start = Offset(jagW, rimWidth * 0.5f),
                        end = Offset(w - jagW, rimWidth * 0.5f),
                        strokeWidth = rimWidth,
                        cap = StrokeCap.Round,
                    )
                    drawPath(
                        path = tapePath,
                        color = Color(PaperStickerAndNoteMaterialSpec.CONTACT_SHADOW_COLOR_ARGB)
                            .copy(alpha = PaperStickerAndNoteMaterialSpec.WASHI_TAPE_OUTLINE_SHADOW_ALPHA),
                        style = Stroke(width = rimWidth),
                    )
                }

                JournalStickerKind.DATE_STAMP -> {
                    val inset = (min(w, h) * 0.10f).coerceAtLeast(2f)
                    val radius = h * 0.14f
                    drawRoundRect(
                        color = baseColor.copy(alpha = 0.10f),
                        cornerRadius = CornerRadius(radius, radius),
                    )
                    drawRoundRect(
                        color = baseColor.copy(alpha = 0.88f),
                        cornerRadius = CornerRadius(radius, radius),
                        style = Stroke(width = (h * 0.048f).coerceAtLeast(1.8f)),
                    )
                    drawRoundRect(
                        color = baseColor.copy(alpha = 0.82f),
                        topLeft = Offset(inset, inset),
                        size = Size((w - inset * 2f).coerceAtLeast(1f), (h - inset * 2f).coerceAtLeast(1f)),
                        cornerRadius = CornerRadius(radius * 0.65f, radius * 0.65f),
                        style = Stroke(
                            width = (h * 0.024f).coerceAtLeast(1f),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(h * 0.10f, h * 0.06f), 0f),
                        ),
                    )
                }

                JournalStickerKind.WAX_SEAL -> {
                    val cx = w * 0.5f
                    val cy = h * 0.5f
                    val r = min(w, h) * 0.46f
                    val sealPath = Path()
                    val vertices = 24
                    for (i in 0..vertices) {
                        val angle = (2.0 * PI * i / vertices).toFloat()
                        val wobble = 1f + 0.065f * sin(angle * 3f + 0.6f) + 0.035f * cos(angle * 5f)
                        val px = cx + cos(angle) * r * wobble
                        val py = cy + sin(angle) * r * wobble
                        if (i == 0) sealPath.moveTo(px, py) else sealPath.lineTo(px, py)
                    }
                    sealPath.close()
                    // 1. 落纸接触底影：沿蜡体轮廓向下偏移 r * 0.06f
                    val shadowOffsetY = PaperStickerAndNoteMaterialSpec.computeOffsetPx(
                        r,
                        PaperStickerAndNoteMaterialSpec.WAX_SEAL_SHADOW_OFFSET_Y_FRACTION,
                    )
                    withTransform({ translate(top = shadowOffsetY) }) {
                        drawPath(
                            path = sealPath,
                            color = Color(PaperStickerAndNoteMaterialSpec.CONTACT_SHADOW_COLOR_ARGB)
                                .copy(alpha = PaperStickerAndNoteMaterialSpec.WAX_SEAL_SHADOW_ALPHA),
                        )
                    }
                    // 2. 融蜡圆顶受光渐变：偏左上圆心 (-0.22r, -0.24r) 径向渐变
                    val (hlX, hlY) = PaperStickerAndNoteMaterialSpec.computeWaxSealHighlightCenter(cx, cy, r)
                    val highlightColor = Color(
                        PaperStickerAndNoteMaterialSpec.blendArgb(
                            baseArgb = sticker.colorArgb,
                            targetArgb = PaperStickerAndNoteMaterialSpec.WAX_SEAL_HIGHLIGHT_TARGET_ARGB,
                            weight = PaperStickerAndNoteMaterialSpec.WAX_SEAL_HIGHLIGHT_BLEND_WEIGHT,
                        ),
                    ).copy(alpha = PaperStickerAndNoteMaterialSpec.WAX_SEAL_BODY_ALPHA)
                    val midWaxColor = baseColor.copy(alpha = PaperStickerAndNoteMaterialSpec.WAX_SEAL_BODY_ALPHA)
                    val edgeDarkColor = Color(
                        PaperStickerAndNoteMaterialSpec.blendArgb(
                            baseArgb = sticker.colorArgb,
                            targetArgb = PaperStickerAndNoteMaterialSpec.WAX_SEAL_EDGE_DARKEN_TARGET_ARGB,
                            weight = PaperStickerAndNoteMaterialSpec.WAX_SEAL_EDGE_DARKEN_BLEND_WEIGHT,
                        ),
                    ).copy(alpha = PaperStickerAndNoteMaterialSpec.WAX_SEAL_BODY_ALPHA)
                    drawPath(
                        path = sealPath,
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to highlightColor,
                                0.56f to midWaxColor,
                                1.0f to edgeDarkColor,
                            ),
                            center = Offset(hlX, hlY),
                            radius = (r * 1.28f).coerceAtLeast(1f),
                        ),
                    )
                    // 3. 压印凹环双倒角：外压暗 #2B1C0E @ 0.30f + 下唇受光 #FFFDF8 @ 0.30f
                    val recessedShadowColor = Color(PaperStickerAndNoteMaterialSpec.WAX_SEAL_RECESSED_SHADOW_ARGB)
                        .copy(alpha = PaperStickerAndNoteMaterialSpec.WAX_SEAL_RECESSED_SHADOW_ALPHA)
                    val lowerLipHighlightColor = Color(PaperStickerAndNoteMaterialSpec.WAX_SEAL_LOWER_LIP_HIGHLIGHT_ARGB)
                        .copy(alpha = PaperStickerAndNoteMaterialSpec.WAX_SEAL_LOWER_LIP_HIGHLIGHT_ALPHA)
                    drawCircle(
                        color = recessedShadowColor,
                        radius = r * 0.72f,
                        center = Offset(cx, cy),
                        style = Stroke(width = (r * 0.085f).coerceAtLeast(1.6f)),
                    )
                    val lipRadius = r * 0.64f
                    val lipStroke = Stroke(width = (r * 0.06f).coerceAtLeast(1.2f), cap = StrokeCap.Round)
                    val lipTopLeft = Offset(cx - lipRadius, cy - lipRadius)
                    val lipSize = Size(lipRadius * 2f, lipRadius * 2f)
                    drawArc(
                        color = lowerLipHighlightColor,
                        startAngle = 15f,
                        sweepAngle = 150f,
                        useCenter = false,
                        topLeft = lipTopLeft,
                        size = lipSize,
                        style = lipStroke,
                    )
                    drawArc(
                        color = recessedShadowColor,
                        startAngle = 195f,
                        sweepAngle = 150f,
                        useCenter = false,
                        topLeft = lipTopLeft,
                        size = lipSize,
                        style = lipStroke,
                    )
                    // 4. 中央星纹追加微暗压印底边与暖白浮雕
                    val sr = r * 0.30f
                    val star = Path().apply {
                        moveTo(cx, cy - sr)
                        lineTo(cx + sr * 0.28f, cy - sr * 0.28f)
                        lineTo(cx + sr, cy)
                        lineTo(cx + sr * 0.28f, cy + sr * 0.28f)
                        lineTo(cx, cy + sr)
                        lineTo(cx - sr * 0.28f, cy + sr * 0.28f)
                        lineTo(cx - sr, cy)
                        lineTo(cx - sr * 0.28f, cy - sr * 0.28f)
                        close()
                    }
                    val starShadowOffsetY = PaperStickerAndNoteMaterialSpec.computeOffsetPx(
                        r,
                        PaperStickerAndNoteMaterialSpec.WAX_SEAL_STAR_SHADOW_OFFSET_Y_FRACTION,
                    )
                    withTransform({ translate(top = starShadowOffsetY) }) {
                        drawPath(
                            path = star,
                            color = Color(PaperStickerAndNoteMaterialSpec.WAX_SEAL_STAR_SHADOW_ARGB)
                                .copy(alpha = PaperStickerAndNoteMaterialSpec.WAX_SEAL_STAR_SHADOW_ALPHA),
                        )
                    }
                    drawPath(
                        path = star,
                        color = Color(PaperStickerAndNoteMaterialSpec.WAX_SEAL_STAR_HIGHLIGHT_ARGB)
                            .copy(alpha = PaperStickerAndNoteMaterialSpec.WAX_SEAL_STAR_HIGHLIGHT_ALPHA),
                    )
                }

                JournalStickerKind.POLAROID_CORNER -> {
                    val corner = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(w, 0f)
                        lineTo(0f, h)
                        close()
                    }
                    val minSide = min(w, h)
                    // 1. 三角斜边下方 #2B1C0E @ 0.26f 折痕接触影
                    val creaseOffsetPx = PaperStickerAndNoteMaterialSpec.computeOffsetPx(
                        minSide,
                        PaperStickerAndNoteMaterialSpec.POLAROID_CORNER_CREASE_SHADOW_OFFSET_FRACTION,
                    )
                    val creaseShadowColor = Color(PaperStickerAndNoteMaterialSpec.POLAROID_CORNER_CREASE_SHADOW_ARGB)
                        .copy(alpha = PaperStickerAndNoteMaterialSpec.POLAROID_CORNER_CREASE_SHADOW_ALPHA)
                    withTransform({ translate(left = creaseOffsetPx, top = creaseOffsetPx) }) {
                        drawPath(path = corner, color = creaseShadowColor)
                    }
                    // 2. 左上角→斜边对角受光微渐变（直角顶微亮 0.10f → 斜边插口压暗 0.14f）
                    val topLightColor = Color(
                        PaperStickerAndNoteMaterialSpec.blendArgb(
                            baseArgb = sticker.colorArgb,
                            targetArgb = PaperStickerAndNoteMaterialSpec.POLAROID_CORNER_TOP_LIGHT_ARGB,
                            weight = PaperStickerAndNoteMaterialSpec.POLAROID_CORNER_TOP_LIGHT_BLEND_WEIGHT,
                        ),
                    ).copy(alpha = PaperStickerAndNoteMaterialSpec.POLAROID_CORNER_BODY_ALPHA)
                    val slotDarkColor = Color(
                        PaperStickerAndNoteMaterialSpec.blendArgb(
                            baseArgb = sticker.colorArgb,
                            targetArgb = PaperStickerAndNoteMaterialSpec.POLAROID_CORNER_EDGE_DARKEN_ARGB,
                            weight = PaperStickerAndNoteMaterialSpec.POLAROID_CORNER_EDGE_DARKEN_BLEND_WEIGHT,
                        ),
                    ).copy(alpha = PaperStickerAndNoteMaterialSpec.POLAROID_CORNER_BODY_ALPHA)
                    drawPath(
                        path = corner,
                        brush = Brush.linearGradient(
                            colors = listOf(topLightColor, slotDarkColor),
                            start = Offset(0f, 0f),
                            end = Offset(w * 0.55f, h * 0.55f),
                        ),
                    )
                    // 3. 插口折痕暗线与 0.6.dp #FFFDF8 @ 0.36f 纸缘受光高光
                    drawLine(
                        color = creaseShadowColor,
                        start = Offset(w * 0.09f, h * 0.78f),
                        end = Offset(w * 0.78f, h * 0.09f),
                        strokeWidth = (minSide * 0.042f).coerceAtLeast(1.4f),
                        cap = StrokeCap.Round,
                    )
                    val rimHighlightWidthPx = PaperStickerAndNoteMaterialSpec.POLAROID_CORNER_EDGE_HIGHLIGHT_WIDTH_DP.dp.toPx()
                    drawLine(
                        color = Color(PaperStickerAndNoteMaterialSpec.POLAROID_CORNER_EDGE_HIGHLIGHT_ARGB)
                            .copy(alpha = PaperStickerAndNoteMaterialSpec.POLAROID_CORNER_EDGE_HIGHLIGHT_ALPHA),
                        start = Offset(w * 0.03f, h * 0.97f),
                        end = Offset(w * 0.97f, h * 0.03f),
                        strokeWidth = rimHighlightWidthPx,
                        cap = StrokeCap.Round,
                    )
                }

                JournalStickerKind.STAR_MARK -> {
                    val cx = w * 0.5f
                    val cy = h * 0.5f
                    val r = min(w, h) * 0.44f
                    val star = Path().apply {
                        moveTo(cx, cy - r)
                        quadraticTo(cx + r * 0.12f, cy - r * 0.12f, cx + r, cy)
                        quadraticTo(cx + r * 0.12f, cy + r * 0.12f, cx, cy + r)
                        quadraticTo(cx - r * 0.12f, cy + r * 0.12f, cx - r, cy)
                        quadraticTo(cx - r * 0.12f, cy - r * 0.12f, cx, cy - r)
                        close()
                    }
                    drawPath(
                        path = star,
                        color = baseColor.copy(alpha = 0.94f),
                        style = Stroke(
                            width = (r * 0.14f).coerceAtLeast(2f),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                    drawCircle(
                        color = baseColor.copy(alpha = 0.85f),
                        radius = r * 0.10f,
                        center = Offset(cx + r * 0.68f, cy - r * 0.62f),
                    )
                }

                JournalStickerKind.ARROW_DOODLE -> {
                    val stroke = Stroke(
                        width = (h * 0.085f).coerceAtLeast(2.2f),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    )
                    val shaft = Path().apply {
                        moveTo(w * 0.08f, h * 0.68f)
                        quadraticTo(w * 0.47f, h * 0.22f, w * 0.89f, h * 0.47f)
                    }
                    drawPath(path = shaft, color = baseColor.copy(alpha = 0.94f), style = stroke)
                    val head = Path().apply {
                        moveTo(w * 0.72f, h * 0.28f)
                        lineTo(w * 0.91f, h * 0.48f)
                        lineTo(w * 0.69f, h * 0.64f)
                    }
                    drawPath(path = head, color = baseColor.copy(alpha = 0.94f), style = stroke)
                }
            }
        }

        if (sticker.kind == JournalStickerKind.DATE_STAMP) {
            val stampText = sticker.label.ifBlank { defaultDateLabel.ifBlank { "2026.12.30" } }
            val safeFontScale = if (fontScaleFactor.isFinite() && fontScaleFactor > 0f) {
                fontScaleFactor.coerceIn(0.35f, 1.5f)
            } else {
                1.0f
            }
            Text(
                text = stampText,
                color = baseColor.copy(alpha = 0.92f),
                style = TextStyle(
                    fontFamily = LifeFonts.TechMono,
                    fontSize = (11f * sticker.scale * safeFontScale).coerceIn(5.5f, 24f).sp,
                    letterSpacing = (1f * safeFontScale).sp,
                    fontFeatureSettings = "tnum",
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                maxLines = 1,
            )
        }
    }
}

internal fun resolveComposeFontFamily(style: JournalTextFontStyle): FontFamily = when (style) {
    JournalTextFontStyle.HANDWRITING_SERIF -> LifeFonts.Handwriting
    JournalTextFontStyle.MODERN_SANS -> LifeFonts.ModernSans
    JournalTextFontStyle.TYPEWRITER_MONO -> LifeFonts.TechMono
}

private fun DrawScope.drawJournalStroke(
    stroke: JournalStroke,
    minDim: Float,
    reusablePath: Path,
) {
    if (stroke.points.isEmpty()) return
    drawStrokePoints(
        points = stroke.points,
        tool = stroke.tool,
        colorArgb = stroke.colorArgb,
        baseWidthNormalized = stroke.baseWidthNormalized,
        weightMultiplier = stroke.weightMultiplier,
        opacity = stroke.opacity,
        minDim = minDim,
        reusablePath = reusablePath,
    )
}

private fun DrawScope.drawStrokePoints(
    points: List<JournalStrokePoint>,
    tool: PaperBrushTool,
    colorArgb: Long,
    baseWidthNormalized: Float,
    weightMultiplier: Float,
    opacity: Float,
    minDim: Float,
    reusablePath: Path,
    renderBudget: PaperCanvasRenderBudget = PaperCanvasRenderBudgetSpec.ULTRA_DEFAULT_BUDGET,
    predictedTip: JournalStrokePoint? = null,
) {
    val geometry = PaperCalligraphyStrokeSpec.buildCalligraphyStrokeGeometry(
        points = points,
        tool = tool,
        baseWidthNormalized = baseWidthNormalized,
        weightMultiplier = weightMultiplier,
    )
    if (geometry.sanitizedPoints.isEmpty()) return

    val baseWidthPx = PaperCalligraphyStrokeSpec.computeEffectiveBaseWidthPx(
        baseWidthNormalized = baseWidthNormalized,
        weightMultiplier = weightMultiplier,
        minDimPx = minDim,
    )
    val baseColor = Color(colorArgb)
    val profile = PaperCalligraphyStrokeSpec.profileFor(tool)

    // 单点轻触或重合点收敛：直接绘制圆点
    if (geometry.isSingleDot) {
        val pt = geometry.sanitizedPoints[0]
        val center = Offset(pt.x * size.width, pt.y * size.height)
        val radius = (baseWidthPx * pt.widthRatio * 0.5f).coerceAtLeast(1f)
        when (tool) {
            PaperBrushTool.ERASER -> drawCircle(
                color = Color.Transparent,
                radius = radius,
                center = center,
                blendMode = BlendMode.Clear,
            )
            PaperBrushTool.WATERCOLOR -> {
                drawCircle(
                    color = baseColor.copy(alpha = (opacity * 0.35f).coerceIn(0.02f, 1f)),
                    radius = radius * 1.45f,
                    center = center,
                )
                drawCircle(
                    color = baseColor.copy(alpha = (opacity * 0.65f).coerceIn(0.02f, 1f)),
                    radius = radius * 0.90f,
                    center = center,
                )
            }
            else -> drawCircle(
                color = baseColor.copy(alpha = opacity),
                radius = radius,
                center = center,
            )
        }
        return
    }

    val segments = geometry.segments
    when (tool) {
        PaperBrushTool.FOUNTAIN_PEN -> {
            // 钢笔：分段二次贝塞尔中点平滑 + 速度与起收笔尖锋渐变（按渲染预算分层批合并降载）
            val inkColor = baseColor.copy(alpha = opacity)
            val batchSize = PaperCanvasRenderBudgetSpec.resolveFountainSegmentBatchSize(
                renderBudget.bezierSubdivisionSteps,
            )
            var idx = 0
            while (idx < segments.size) {
                val endIdx = (idx + batchSize).coerceAtMost(segments.size)
                val firstSeg = segments[idx]
                reusablePath.reset()
                reusablePath.moveTo(firstSeg.startX * size.width, firstSeg.startY * size.height)
                var ratioSum = 0f
                for (j in idx until endIdx) {
                    val seg = segments[j]
                    reusablePath.quadraticTo(
                        seg.ctrlX * size.width,
                        seg.ctrlY * size.height,
                        seg.endX * size.width,
                        seg.endY * size.height,
                    )
                    ratioSum += seg.widthRatio
                }
                val avgBatchRatio = ratioSum / (endIdx - idx)
                val segWidth = (baseWidthPx * avgBatchRatio)
                    .coerceIn(PaperJournalContract.MIN_STROKE_WIDTH_PX, PaperJournalContract.MAX_STROKE_WIDTH_PX)
                drawPath(
                    path = reusablePath,
                    color = inkColor,
                    style = Stroke(
                        width = segWidth,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
                idx = endIdx
            }
            // 零分配追加单帧跟手预测笔尖预览（不污染持久化笔迹）
            if (predictedTip != null && segments.isNotEmpty()) {
                val tailSeg = segments[segments.lastIndex]
                reusablePath.reset()
                reusablePath.moveTo(tailSeg.endX * size.width, tailSeg.endY * size.height)
                reusablePath.lineTo(predictedTip.x * size.width, predictedTip.y * size.height)
                val tipWidth = (baseWidthPx * tailSeg.widthRatio)
                    .coerceIn(PaperJournalContract.MIN_STROKE_WIDTH_PX, PaperJournalContract.MAX_STROKE_WIDTH_PX)
                drawPath(
                    path = reusablePath,
                    color = inkColor,
                    style = Stroke(
                        width = tipWidth,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }

        PaperBrushTool.MARKER -> {
            // 马克笔：平头稳定半透明叠色
            buildSmoothBezierPathFromSegments(segments, reusablePath, predictedTip)
            drawPath(
                path = reusablePath,
                color = baseColor.copy(alpha = opacity),
                style = Stroke(
                    width = baseWidthPx,
                    cap = StrokeCap.Square,
                    join = StrokeJoin.Round,
                ),
            )
        }

        PaperBrushTool.PENCIL -> {
            // 铅笔：随速度微收敛核心 + 有机纸齿微颗粒双层分布（按渲染预算调节颗粒密度倍率）
            buildSmoothBezierPathFromSegments(segments, reusablePath, predictedTip)
            val avgRatio = computeAverageSegmentWidthRatio(segments).coerceIn(0.70f, 1.25f)
            val effectivePencilWidth = (baseWidthPx * avgRatio)
                .coerceIn(PaperJournalContract.MIN_STROKE_WIDTH_PX, PaperJournalContract.MAX_STROKE_WIDTH_PX)
            drawPath(
                path = reusablePath,
                color = baseColor.copy(alpha = (opacity * 0.72f).coerceIn(0.05f, 1f)),
                style = Stroke(
                    width = effectivePencilWidth,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
            val cleanPts = geometry.sanitizedPoints
            val grainColor = baseColor.copy(alpha = (opacity * profile.grainAlphaScale).coerceIn(0.04f, 0.65f))
            val grainRadius = (effectivePencilWidth * profile.grainRadiusRatio).coerceAtLeast(0.8f)
            val baseStep = if (cleanPts.size > 160) 2 else 1
            val step = PaperCanvasRenderBudgetSpec.resolveEffectivePencilGrainStep(
                baseStep = baseStep,
                grainDensityMultiplier = renderBudget.pencilGrainDensityMultiplier,
            )
            val density = PaperCanvasRenderBudgetSpec.resolveEffectivePencilGrainDensity(
                baseDensity = profile.grainDensity,
                grainDensityMultiplier = renderBudget.pencilGrainDensityMultiplier,
            )
            var idx = 0
            while (idx < cleanPts.size) {
                val p = cleanPts[idx]
                for (sub in 0 until density) {
                    val (jitterX, jitterY) = PaperCalligraphyStrokeSpec.computePencilGrainOffset(
                        pointIndex = idx,
                        grainSubIndex = sub,
                        timestampMs = p.timestampMs,
                        baseWidthPx = effectivePencilWidth,
                        profile = profile,
                    )
                    drawCircle(
                        color = grainColor,
                        radius = grainRadius,
                        center = Offset(p.x * size.width + jitterX, p.y * size.height + jitterY),
                    )
                }
                idx += step
            }
        }

        PaperBrushTool.WATERCOLOR -> {
            // 水彩笔刷：低速微晕扩散 + 外缘微深色素沉积（Wet-Edge）多层透明参数（按渲染预算动态调节湿边层数）
            buildSmoothBezierPathFromSegments(segments, reusablePath, predictedTip)
            val avgRatio = computeAverageSegmentWidthRatio(segments).coerceIn(0.82f, 1.28f)
            val layers = PaperCalligraphyStrokeSpec.computeWatercolorLayers(
                baseWidthPx = baseWidthPx,
                opacity = opacity,
                averageWidthRatio = avgRatio,
                profile = profile,
            )
            val wetEdgeTint = darkenColorForWetEdge(baseColor)
            for (layerIdx in layers.indices) {
                if (!PaperCanvasRenderBudgetSpec.shouldDrawWatercolorLayer(
                        layerIndex = layerIdx,
                        totalLayers = layers.size,
                        watercolorWetEdgeLayers = renderBudget.watercolorWetEdgeLayers,
                    )
                ) {
                    continue
                }
                val layer = layers[layerIdx]
                val layerColor = (if (layer.isWetEdge) wetEdgeTint else baseColor).copy(alpha = layer.alpha)
                drawPath(
                    path = reusablePath,
                    color = layerColor,
                    style = Stroke(
                        width = layer.widthPx,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }

        PaperBrushTool.ERASER -> {
            // 橡皮擦：离屏图层柔和可控擦除，零损底图照片
            buildSmoothBezierPathFromSegments(segments, reusablePath, predictedTip)
            drawPath(
                path = reusablePath,
                color = Color.Transparent,
                style = Stroke(
                    width = baseWidthPx,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
                blendMode = BlendMode.Clear,
            )
        }
    }
}

private fun computeAverageSegmentWidthRatio(segments: List<PaperBezierSegment>): Float {
    if (segments.isEmpty()) return 1.0f
    var sum = 0f
    for (i in segments.indices) {
        sum += segments[i].widthRatio
    }
    return sum / segments.size
}

private fun DrawScope.buildSmoothBezierPathFromSegments(
    segments: List<PaperBezierSegment>,
    outPath: Path,
    predictedTip: JournalStrokePoint? = null,
) {
    outPath.reset()
    if (segments.isEmpty()) return
    val first = segments[0]
    outPath.moveTo(first.startX * size.width, first.startY * size.height)
    for (i in segments.indices) {
        val seg = segments[i]
        outPath.quadraticTo(
            seg.ctrlX * size.width,
            seg.ctrlY * size.height,
            seg.endX * size.width,
            seg.endY * size.height,
        )
    }
    if (predictedTip != null) {
        outPath.lineTo(predictedTip.x * size.width, predictedTip.y * size.height)
    }
}

private fun darkenColorForWetEdge(color: Color): Color = Color(
    red = (color.red * 0.80f).coerceIn(0f, 1f),
    green = (color.green * 0.80f).coerceIn(0f, 1f),
    blue = (color.blue * 0.80f).coerceIn(0f, 1f),
    alpha = 1f,
)

/**
 * 面向首页 3D 博物馆画框的只读轻量 iOS Paper 手账叠层渲染器：
 * - 零手势监听、零交互态、零选中框与零编辑控件，彻底避免干扰 3D 扇形卡组滑动与点击；
 * - 使用 `Modifier.drawWithCache` 预构建并缓存全部静态笔迹路径（钢笔/马克笔/铅笔/水彩/橡皮擦离屏合成），
 *   3D 翻页与陀螺仪微倾角重绘期间零每帧 `Path` 分配；
 * - 根据画框内窗物理尺寸自动通过 [MuseumFrameJournalPreviewContract.computeFrameJournalPreviewBudget]
 *   等比缩放笔迹粗细边界、6 种贴纸/和纸胶带与 3 种字体文字便签。
 */
@Composable
fun PaperJournalReadOnlyOverlay(
    document: PaperJournalDocument,
    modifier: Modifier = Modifier,
    defaultDateLabel: String = "",
) {
    if (!document.hasJournalContent) return

    val density = LocalDensity.current
    val strokesState = rememberUpdatedState(document.strokes)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val canvasW = with(density) { maxWidth.toPx() }
        val canvasH = with(density) { maxHeight.toPx() }
        val previewBudget = remember(canvasW, canvasH, density.density) {
            MuseumFrameJournalPreviewContract.computeFrameJournalPreviewBudget(
                innerWidthPx = canvasW,
                innerHeightPx = canvasH,
                density = density.density,
            )
        }
        if (!previewBudget.isRenderable) return@BoxWithConstraints

        // 1. 静态手绘笔迹离屏合成层（仅存在笔迹时启用离屏缓冲 + drawWithCache 零每帧 Path 分配）
        if (document.strokes.isNotEmpty()) {
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .drawWithCache {
                        val currentStrokes = strokesState.value
                        val drawBudget = MuseumFrameJournalPreviewContract.computeFrameJournalPreviewBudget(
                            innerWidthPx = size.width,
                            innerHeightPx = size.height,
                            density = this.density,
                        )
                        val cachedCommands = if (drawBudget.isRenderable) {
                            buildCachedStrokeDrawCommands(
                                strokes = currentStrokes,
                                canvasSize = size,
                                budget = drawBudget,
                            )
                        } else {
                            emptyList()
                        }
                        onDrawBehind {
                            for (cmd in cachedCommands) {
                                drawCachedStrokeCommand(cmd)
                            }
                        }
                    },
            )
        }

        // 2. 只读非破坏性 6 种贴纸/和纸胶带图层
        if (document.stickers.isNotEmpty()) {
            val minDimPx = previewBudget.minDimensionPx
            for (sticker in document.stickers) {
                key(sticker.id) {
                    ReadOnlyStickerLayerItem(
                        sticker = sticker,
                        canvasWidthPx = previewBudget.innerWidthPx,
                        canvasHeightPx = previewBudget.innerHeightPx,
                        minDimPx = minDimPx,
                        defaultDateLabel = defaultDateLabel,
                        fontScaleFactor = previewBudget.stickerScaleMultiplier,
                    )
                }
            }
        }

        // 3. 只读自由排版 3 种字体文字便签图层
        if (document.textNotes.isNotEmpty()) {
            val minDimPx = previewBudget.minDimensionPx
            for (note in document.textNotes) {
                key(note.id) {
                    ReadOnlyTextNoteLayerItem(
                        note = note,
                        canvasWidthPx = previewBudget.innerWidthPx,
                        canvasHeightPx = previewBudget.innerHeightPx,
                        minDimPx = minDimPx,
                        scaleFactor = previewBudget.textNoteScaleMultiplier,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReadOnlyStickerLayerItem(
    sticker: JournalStickerItem,
    canvasWidthPx: Float,
    canvasHeightPx: Float,
    minDimPx: Float,
    defaultDateLabel: String,
    fontScaleFactor: Float,
) {
    val density = LocalDensity.current
    val (baseW, baseH) = PaperJournalStickerAndExportContract.computeStickerSizePx(
        kind = sticker.kind,
        canvasMinDimensionPx = minDimPx,
        scale = sticker.scale,
    )
    val centerX = sticker.x * canvasWidthPx
    val centerY = sticker.y * canvasHeightPx
    val effectiveRotation = PaperJournalStickerAndExportContract.sanitizeRotationDeg(sticker.rotationDeg)

    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    x = (centerX - baseW * 0.5f).roundToInt(),
                    y = (centerY - baseH * 0.5f).roundToInt(),
                )
            }
            .size(
                width = with(density) { baseW.toDp() },
                height = with(density) { baseH.toDp() },
            )
            .graphicsLayer {
                transformOrigin = TransformOrigin.Center
                rotationZ = effectiveRotation
            },
        contentAlignment = Alignment.Center,
    ) {
        StickerVectorCanvas(
            sticker = sticker,
            defaultDateLabel = defaultDateLabel,
            fontScaleFactor = fontScaleFactor,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun ReadOnlyTextNoteLayerItem(
    note: JournalTextNoteItem,
    canvasWidthPx: Float,
    canvasHeightPx: Float,
    minDimPx: Float,
    scaleFactor: Float,
) {
    val density = LocalDensity.current
    var measuredSizePx by remember { mutableStateOf(IntSize.Zero) }

    val fontSizePx = PaperJournalStickerAndExportContract.computeTextNoteFontSizePx(
        canvasMinDimensionPx = minDimPx,
        scale = note.scale,
    )
    val fontSizeSp = with(density) { fontSizePx.toSp() }
    val textColor = Color(note.colorArgb)
    val isDarkInk = textColor.luminance() < 0.36f
    val pillColor = if (isDarkInk) Color(0xD6F5EFE4) else TextNoteDarkPillSurface
    val fontFamily = remember(note.fontStyle) { resolveComposeFontFamily(note.fontStyle) }
    val maxWidthDp = with(density) { (canvasWidthPx * 0.78f).coerceAtLeast(64f).toDp() }
    val safeScale = scaleFactor.coerceIn(0.35f, 1.25f)
    val noteCornerDp = (8f * safeScale).coerceIn(3f, 8f).dp
    val padHorizontalDp = (12f * safeScale).coerceIn(4f, 12f).dp
    val padVerticalDp = (7f * safeScale).coerceIn(2.5f, 7f).dp
    val minWidthDp = (48f * safeScale).coerceIn(20f, 48f).dp

    val centerX = note.x * canvasWidthPx
    val centerY = note.y * canvasHeightPx
    val effectiveRotation = PaperJournalStickerAndExportContract.sanitizeRotationDeg(note.rotationDeg)

    val readOnlyShape = RoundedCornerShape(noteCornerDp)
    Box(
        modifier = Modifier
            .onSizeChanged { measuredSizePx = it }
            .offset {
                IntOffset(
                    x = (centerX - measuredSizePx.width * 0.5f).roundToInt(),
                    y = (centerY - measuredSizePx.height * 0.5f).roundToInt(),
                )
            }
            .graphicsLayer {
                transformOrigin = TransformOrigin.Center
                rotationZ = effectiveRotation
            }
            .widthIn(min = minWidthDp, max = maxWidthDp)
            .then(
                if (isDarkInk) {
                    Modifier.drawWithCache {
                        val cornerRadiusPx = noteCornerDp.toPx()
                        val shadowOffsetYPx = (PaperStickerAndNoteMaterialSpec.COTTON_NOTE_CONTACT_SHADOW_HEIGHT_DP * safeScale).dp.toPx()
                        val shadowColor = Color(PaperStickerAndNoteMaterialSpec.COTTON_NOTE_CONTACT_SHADOW_ARGB)
                            .copy(alpha = PaperStickerAndNoteMaterialSpec.COTTON_NOTE_CONTACT_SHADOW_ALPHA)
                        val bevelStrokeWidthPx = PaperStickerAndNoteMaterialSpec.COTTON_NOTE_BEVEL_WIDTH_DP.dp.toPx()
                        val bevelInsetPx = bevelStrokeWidthPx * 0.5f
                        val bevelStroke = Stroke(width = bevelStrokeWidthPx)
                        val bevelBrush = Brush.verticalGradient(
                            colors = listOf(
                                Color(PaperStickerAndNoteMaterialSpec.COTTON_NOTE_BEVEL_TOP_ARGB)
                                    .copy(alpha = PaperStickerAndNoteMaterialSpec.COTTON_NOTE_BEVEL_TOP_ALPHA),
                                Color(PaperStickerAndNoteMaterialSpec.COTTON_NOTE_BEVEL_BOTTOM_ARGB)
                                    .copy(alpha = PaperStickerAndNoteMaterialSpec.COTTON_NOTE_BEVEL_BOTTOM_ALPHA),
                            ),
                            startY = 0f,
                            endY = size.height.coerceAtLeast(1f),
                        )
                        val bevelSize = Size(
                            width = (size.width - bevelInsetPx * 2f).coerceAtLeast(1f),
                            height = (size.height - bevelInsetPx * 2f).coerceAtLeast(1f),
                        )
                        val bevelCorner = (cornerRadiusPx - bevelInsetPx).coerceAtLeast(1f)
                        onDrawWithContent {
                            drawRoundRect(
                                color = shadowColor,
                                topLeft = Offset(0f, shadowOffsetYPx),
                                size = size,
                                cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
                            )
                            drawContent()
                            drawRoundRect(
                                brush = bevelBrush,
                                topLeft = Offset(bevelInsetPx, bevelInsetPx),
                                size = bevelSize,
                                cornerRadius = CornerRadius(bevelCorner, bevelCorner),
                                style = bevelStroke,
                            )
                        }
                    }
                } else {
                    Modifier
                },
            )
            .clip(readOnlyShape)
            .background(pillColor)
            .then(
                if (!isDarkInk) {
                    Modifier.border(
                        width = 0.6.dp,
                        brush = ObsidianMicroBevelBrush,
                        shape = readOnlyShape,
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = padHorizontalDp, vertical = padVerticalDp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = note.text,
            color = textColor,
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = fontSizeSp,
                lineHeight = (fontSizeSp.value * 1.24f).sp,
                textAlign = TextAlign.Center,
                fontFeatureSettings = "tnum",
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                shadow = Shadow(
                    color = Color(0x80000000),
                    offset = Offset(0f, 1.5f * safeScale),
                    blurRadius = (4f * safeScale).coerceAtLeast(1f),
                ),
            ),
        )
    }
}

private data class CachedFountainSegment(
    val path: Path,
    val stroke: Stroke,
)

private sealed interface CachedJournalStrokeDrawCmd {
    data class SingleDot(
        val tool: PaperBrushTool,
        val baseColor: Color,
        val opacity: Float,
        val center: Offset,
        val radius: Float,
    ) : CachedJournalStrokeDrawCmd

    data class FountainPen(
        val color: Color,
        val segments: List<CachedFountainSegment>,
    ) : CachedJournalStrokeDrawCmd

    data class Marker(
        val path: Path,
        val color: Color,
        val stroke: Stroke,
    ) : CachedJournalStrokeDrawCmd

    data class Pencil(
        val path: Path,
        val coreColor: Color,
        val coreStroke: Stroke,
        val grainColor: Color,
        val grainRadius: Float,
        val grainCenters: List<Offset>,
    ) : CachedJournalStrokeDrawCmd

    data class CachedWatercolorLayer(
        val color: Color,
        val stroke: Stroke,
    )

    data class Watercolor(
        val path: Path,
        val layers: List<CachedWatercolorLayer>,
    ) : CachedJournalStrokeDrawCmd

    data class Eraser(
        val path: Path,
        val stroke: Stroke,
    ) : CachedJournalStrokeDrawCmd
}

private fun buildCachedStrokeDrawCommands(
    strokes: List<JournalStroke>,
    canvasSize: Size,
    budget: FrameJournalPreviewBudget,
    renderBudget: PaperCanvasRenderBudget = PaperCanvasRenderBudgetSpec.ULTRA_DEFAULT_BUDGET,
): List<CachedJournalStrokeDrawCmd> {
    if (strokes.isEmpty() || !budget.isRenderable) return emptyList()
    val commands = ArrayList<CachedJournalStrokeDrawCmd>(strokes.size)
    val w = canvasSize.width
    val h = canvasSize.height
    val minDim = budget.minDimensionPx
    val minStrokePx = budget.minStrokeWidthPx
    val maxStrokePx = budget.maxStrokeWidthPx
    val fountainBatchSize = PaperCanvasRenderBudgetSpec.resolveFountainSegmentBatchSize(
        renderBudget.bezierSubdivisionSteps,
    )

    for (stroke in strokes) {
        val geometry = PaperCalligraphyStrokeSpec.buildCalligraphyStrokeGeometry(stroke)
        if (geometry.sanitizedPoints.isEmpty()) continue

        val baseWidthPx = PaperCalligraphyStrokeSpec.computeEffectiveBaseWidthPx(
            baseWidthNormalized = stroke.baseWidthNormalized,
            weightMultiplier = stroke.weightMultiplier,
            minDimPx = minDim,
            scaleMultiplier = budget.strokeWidthScale,
            minStrokePx = minStrokePx,
            maxStrokePx = maxStrokePx,
        )
        val baseColor = Color(stroke.colorArgb)
        val profile = PaperCalligraphyStrokeSpec.profileFor(stroke.tool)

        if (geometry.isSingleDot) {
            val pt = geometry.sanitizedPoints[0]
            val radius = (baseWidthPx * pt.widthRatio * 0.5f).coerceAtLeast(0.75f)
            commands.add(
                CachedJournalStrokeDrawCmd.SingleDot(
                    tool = stroke.tool,
                    baseColor = baseColor,
                    opacity = stroke.opacity,
                    center = Offset(pt.x * w, pt.y * h),
                    radius = radius,
                ),
            )
            continue
        }

        val segments = geometry.segments
        when (stroke.tool) {
            PaperBrushTool.FOUNTAIN_PEN -> {
                val inkColor = baseColor.copy(alpha = stroke.opacity)
                val cachedSegments = ArrayList<CachedFountainSegment>(
                    (segments.size + fountainBatchSize - 1) / fountainBatchSize,
                )
                var idx = 0
                while (idx < segments.size) {
                    val endIdx = (idx + fountainBatchSize).coerceAtMost(segments.size)
                    val firstSeg = segments[idx]
                    val segPath = Path().apply {
                        moveTo(firstSeg.startX * w, firstSeg.startY * h)
                        for (j in idx until endIdx) {
                            val seg = segments[j]
                            quadraticTo(
                                seg.ctrlX * w,
                                seg.ctrlY * h,
                                seg.endX * w,
                                seg.endY * h,
                            )
                        }
                    }
                    var ratioSum = 0f
                    for (j in idx until endIdx) {
                        ratioSum += segments[j].widthRatio
                    }
                    val segWidth = (baseWidthPx * (ratioSum / (endIdx - idx)))
                        .coerceIn(minStrokePx, maxStrokePx)
                    cachedSegments.add(
                        CachedFountainSegment(
                            path = segPath,
                            stroke = Stroke(
                                width = segWidth,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        ),
                    )
                    idx = endIdx
                }
                commands.add(
                    CachedJournalStrokeDrawCmd.FountainPen(
                        color = inkColor,
                        segments = cachedSegments,
                    ),
                )
            }

            PaperBrushTool.MARKER -> {
                val path = createSmoothBezierPathFromSegments(segments, w, h)
                commands.add(
                    CachedJournalStrokeDrawCmd.Marker(
                        path = path,
                        color = baseColor.copy(alpha = stroke.opacity),
                        stroke = Stroke(
                            width = baseWidthPx,
                            cap = StrokeCap.Square,
                            join = StrokeJoin.Round,
                        ),
                    ),
                )
            }

            PaperBrushTool.PENCIL -> {
                val path = createSmoothBezierPathFromSegments(segments, w, h)
                val cleanPts = geometry.sanitizedPoints
                val avgRatio = computeAverageSegmentWidthRatio(segments).coerceIn(0.70f, 1.25f)
                val effectivePencilWidth = (baseWidthPx * avgRatio).coerceIn(minStrokePx, maxStrokePx)
                val baseStep = (if (cleanPts.size > 160) 2 else 1) * budget.pencilGrainStride
                val step = PaperCanvasRenderBudgetSpec.resolveEffectivePencilGrainStep(
                    baseStep = baseStep,
                    grainDensityMultiplier = renderBudget.pencilGrainDensityMultiplier,
                )
                val baseDensity = if (budget.pencilGrainStride > 1) 1 else profile.grainDensity.coerceIn(1, 2)
                val density = PaperCanvasRenderBudgetSpec.resolveEffectivePencilGrainDensity(
                    baseDensity = baseDensity,
                    grainDensityMultiplier = renderBudget.pencilGrainDensityMultiplier,
                )
                val grains = ArrayList<Offset>(((cleanPts.size / step) + 1) * density)
                var idx = 0
                while (idx < cleanPts.size) {
                    val p = cleanPts[idx]
                    for (sub in 0 until density) {
                        val (jitterX, jitterY) = PaperCalligraphyStrokeSpec.computePencilGrainOffset(
                            pointIndex = idx,
                            grainSubIndex = sub,
                            timestampMs = p.timestampMs,
                            baseWidthPx = effectivePencilWidth,
                            profile = profile,
                        )
                        grains.add(Offset(p.x * w + jitterX, p.y * h + jitterY))
                    }
                    idx += step
                }
                commands.add(
                    CachedJournalStrokeDrawCmd.Pencil(
                        path = path,
                        coreColor = baseColor.copy(alpha = (stroke.opacity * 0.72f).coerceIn(0.05f, 1f)),
                        coreStroke = Stroke(
                            width = effectivePencilWidth,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                        grainColor = baseColor.copy(alpha = (stroke.opacity * profile.grainAlphaScale).coerceIn(0.04f, 0.65f)),
                        grainRadius = (effectivePencilWidth * profile.grainRadiusRatio).coerceAtLeast(0.6f),
                        grainCenters = grains,
                    ),
                )
            }

            PaperBrushTool.WATERCOLOR -> {
                val path = createSmoothBezierPathFromSegments(segments, w, h)
                val avgRatio = computeAverageSegmentWidthRatio(segments).coerceIn(0.82f, 1.28f)
                val specLayers = PaperCalligraphyStrokeSpec.computeWatercolorLayers(
                    baseWidthPx = baseWidthPx,
                    opacity = stroke.opacity,
                    averageWidthRatio = avgRatio,
                    profile = profile,
                )
                val wetEdgeTint = darkenColorForWetEdge(baseColor)
                val cachedLayers = ArrayList<CachedJournalStrokeDrawCmd.CachedWatercolorLayer>(specLayers.size)
                for (layerIdx in specLayers.indices) {
                    if (!PaperCanvasRenderBudgetSpec.shouldDrawWatercolorLayer(
                            layerIndex = layerIdx,
                            totalLayers = specLayers.size,
                            watercolorWetEdgeLayers = renderBudget.watercolorWetEdgeLayers,
                        )
                    ) {
                        continue
                    }
                    val layer = specLayers[layerIdx]
                    cachedLayers.add(
                        CachedJournalStrokeDrawCmd.CachedWatercolorLayer(
                            color = (if (layer.isWetEdge) wetEdgeTint else baseColor).copy(alpha = layer.alpha),
                            stroke = Stroke(
                                width = layer.widthPx,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        ),
                    )
                }
                commands.add(
                    CachedJournalStrokeDrawCmd.Watercolor(
                        path = path,
                        layers = cachedLayers,
                    ),
                )
            }

            PaperBrushTool.ERASER -> {
                val path = createSmoothBezierPathFromSegments(segments, w, h)
                commands.add(
                    CachedJournalStrokeDrawCmd.Eraser(
                        path = path,
                        stroke = Stroke(
                            width = baseWidthPx,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    ),
                )
            }
        }
    }
    return commands
}

private fun createSmoothBezierPathFromSegments(
    segments: List<PaperBezierSegment>,
    widthPx: Float,
    heightPx: Float,
): Path {
    val path = Path()
    if (segments.isEmpty()) return path
    val first = segments[0]
    path.moveTo(first.startX * widthPx, first.startY * heightPx)
    for (seg in segments) {
        path.quadraticTo(
            seg.ctrlX * widthPx,
            seg.ctrlY * heightPx,
            seg.endX * widthPx,
            seg.endY * heightPx,
        )
    }
    return path
}

private fun DrawScope.drawCachedStrokeCommand(cmd: CachedJournalStrokeDrawCmd) {
    when (cmd) {
        is CachedJournalStrokeDrawCmd.SingleDot -> {
            when (cmd.tool) {
                PaperBrushTool.ERASER -> drawCircle(
                    color = Color.Transparent,
                    radius = cmd.radius,
                    center = cmd.center,
                    blendMode = BlendMode.Clear,
                )
                PaperBrushTool.WATERCOLOR -> {
                    drawCircle(
                        color = cmd.baseColor.copy(alpha = (cmd.opacity * 0.35f).coerceIn(0.02f, 1f)),
                        radius = cmd.radius * 1.45f,
                        center = cmd.center,
                    )
                    drawCircle(
                        color = cmd.baseColor.copy(alpha = (cmd.opacity * 0.65f).coerceIn(0.02f, 1f)),
                        radius = cmd.radius * 0.90f,
                        center = cmd.center,
                    )
                }
                else -> drawCircle(
                    color = cmd.baseColor.copy(alpha = cmd.opacity),
                    radius = cmd.radius,
                    center = cmd.center,
                )
            }
        }

        is CachedJournalStrokeDrawCmd.FountainPen -> {
            for (seg in cmd.segments) {
                drawPath(
                    path = seg.path,
                    color = cmd.color,
                    style = seg.stroke,
                )
            }
        }

        is CachedJournalStrokeDrawCmd.Marker -> {
            drawPath(
                path = cmd.path,
                color = cmd.color,
                style = cmd.stroke,
            )
        }

        is CachedJournalStrokeDrawCmd.Pencil -> {
            drawPath(
                path = cmd.path,
                color = cmd.coreColor,
                style = cmd.coreStroke,
            )
            for (pt in cmd.grainCenters) {
                drawCircle(
                    color = cmd.grainColor,
                    radius = cmd.grainRadius,
                    center = pt,
                )
            }
        }

        is CachedJournalStrokeDrawCmd.Watercolor -> {
            for (layer in cmd.layers) {
                drawPath(path = cmd.path, color = layer.color, style = layer.stroke)
            }
        }

        is CachedJournalStrokeDrawCmd.Eraser -> {
            drawPath(
                path = cmd.path,
                color = Color.Transparent,
                style = cmd.stroke,
                blendMode = BlendMode.Clear,
            )
        }
    }
}

private class PaperFrictionStateHolder {
    var state: PaperStrokeFrictionState = PaperStrokeFrictionState.INITIAL
}

private fun dispatchPaperFrictionDecision(
    tactile: TactileEngine?,
    decision: PaperFrictionDecision,
    renderTier: CraftRenderTier,
    onDecision: ((PaperFrictionDecision) -> Unit)?,
) {
    if (!decision.shouldEmitAnything) return
    onDecision?.invoke(decision)
    val engine = tactile ?: return
    val paperCue = decision.paperTactileCue
    if (paperCue != null && decision.shouldEmitAudio && decision.shouldEmitHaptic) {
        engine.playPaperJournalCue(cue = paperCue, renderTier = renderTier)
        return
    }
    val sound = decision.mechanicalSound
    val haptic = decision.hapticCue
    when {
        decision.shouldEmitAudio && decision.shouldEmitHaptic && sound != null && haptic != null -> {
            engine.feedback(
                sound = sound,
                cue = haptic,
                volume = decision.audioVolume,
                rate = decision.audioRate,
            )
        }
        decision.shouldEmitAudio && sound != null -> {
            engine.play(
                sound = sound,
                volume = decision.audioVolume,
                rate = decision.audioRate,
            )
        }
        decision.shouldEmitHaptic && haptic != null -> {
            engine.haptic(haptic)
        }
    }
}

