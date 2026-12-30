package com.lifecamera.app.ui.journal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.hypot
import kotlin.math.min

/**
 * 叠加在全屏整张照片之上的 iOS Paper 风格非破坏性矢量手绘画布。
 *
 * 渲染与交互特性：
 * - 采用 `CompositingStrategy.Offscreen` 离屏合成，使橡皮擦（`BlendMode.Clear`）仅擦除手账笔迹而绝不损伤底图照片；
 * - 支持 5 种画具差异化二次贝塞尔平滑渲染（钢笔速度变宽锐边、马克笔半透明高亮、铅笔微颗粒石墨、水彩多层柔边晕染、橡皮擦）；
 * - 严格手势仲裁：仅在 [isDrawingEnabled] 为 `true` 时接管单指落笔绘画；一旦检测到第二根手指按下，立即交还给父容器处理双指捏合缩放；
 * - 所有笔迹采样点均以归一化坐标（`0f..1f`）提交，保证跨屏与后续高清导出 100% 像素级对齐。
 */
@Composable
fun PaperJournalCanvasOverlay(
    strokes: List<JournalStroke>,
    activeTool: PaperBrushTool,
    activeInkColorArgb: Long,
    isDrawingEnabled: Boolean,
    onStrokeCommitted: (JournalStroke) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestTool by rememberUpdatedState(activeTool)
    val latestInkArgb by rememberUpdatedState(activeInkColorArgb)
    val latestOnCommit by rememberUpdatedState(onStrokeCommitted)

    // 实时落笔缓冲点与渲染版本号（避免每帧重新分配大集合）
    val activePoints = remember { mutableListOf<JournalStrokePoint>() }
    var activeStrokeTool by remember { mutableStateOf(activeTool) }
    var activeStrokeColorArgb by remember { mutableStateOf(activeInkColorArgb) }
    var activeRevision by remember { mutableIntStateOf(0) }
    val reusablePath = remember { Path() }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                // 离屏图层隔离，确保橡皮擦 BlendMode.Clear 仅作用于手账笔迹层
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .pointerInput(isDrawingEnabled) {
                if (!isDrawingEnabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val widthPx = size.width.toFloat()
                    val heightPx = size.height.toFloat()
                    if (widthPx <= 1f || heightPx <= 1f) return@awaitEachGesture

                    val tool = latestTool
                    val colorArgb = latestInkArgb
                    activeStrokeTool = tool
                    activeStrokeColorArgb = colorArgb
                    activePoints.clear()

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
                    down.consume()

                    var abortedByMultiTouch = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressedChanges = event.changes.filter { it.pressed }

                        // 第二根手指介入：立即交还控制权给双指缩放手势
                        if (pressedChanges.size >= 2) {
                            abortedByMultiTouch = true
                            break
                        }

                        val activeChange = event.changes.firstOrNull { it.id == down.id }
                        if (activeChange == null || !activeChange.pressed) {
                            break
                        }

                        val currentPos = activeChange.position
                        val dx = currentPos.x - lastPos.x
                        val dy = currentPos.y - lastPos.y
                        val distPx = hypot(dx, dy)

                        if (distPx >= 1.5f) {
                            val dtMs = (activeChange.uptimeMillis - lastTimeMs).coerceAtLeast(1L)
                            val velocityPxPerSec = distPx / (dtMs / 1000f)
                            val targetRatio = PaperJournalContract.computeVelocityWidthRatio(
                                tool = tool,
                                velocityPxPerSec = velocityPxPerSec,
                            )
                            // 低通平滑笔锋粗细变化，避免速度尖峰造成锯齿
                            smoothedWidthRatio = smoothedWidthRatio * 0.65f + targetRatio * 0.35f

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
                                activeRevision++
                            }
                            lastPos = currentPos
                            lastTimeMs = activeChange.uptimeMillis
                        }
                        activeChange.consume()
                    }

                    if (!abortedByMultiTouch && activePoints.isNotEmpty()) {
                        val committed = JournalStroke(
                            id = "stroke_${System.currentTimeMillis()}_${System.nanoTime() and 0xFFFF}",
                            tool = tool,
                            colorArgb = colorArgb,
                            baseWidthNormalized = tool.baseWidthNormalized,
                            opacity = tool.defaultOpacity,
                            points = activePoints.toList(),
                        ).sanitized()
                        activePoints.clear()
                        activeRevision++
                        latestOnCommit(committed)
                    } else {
                        activePoints.clear()
                        activeRevision++
                    }
                }
            },
    ) {
        // 读取 revision 以触发活跃笔迹增量重绘
        @Suppress("UNUSED_VARIABLE")
        val tick = activeRevision

        val minDim = min(size.width, size.height)
        if (minDim <= 1f) return@Canvas

        // 1. 绘制已提交矢量图层笔迹
        for (stroke in strokes) {
            drawJournalStroke(
                stroke = stroke,
                minDim = minDim,
                reusablePath = reusablePath,
            )
        }

        // 2. 绘制当前正在书写的实时笔迹
        if (activePoints.isNotEmpty()) {
            drawStrokePoints(
                points = activePoints,
                tool = activeStrokeTool,
                colorArgb = activeStrokeColorArgb,
                baseWidthNormalized = activeStrokeTool.baseWidthNormalized,
                opacity = activeStrokeTool.defaultOpacity,
                minDim = minDim,
                reusablePath = reusablePath,
            )
        }
    }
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
    opacity: Float,
    minDim: Float,
    reusablePath: Path,
) {
    val baseWidthPx = (minDim * baseWidthNormalized).coerceIn(
        PaperJournalContract.MIN_STROKE_WIDTH_PX,
        PaperJournalContract.MAX_STROKE_WIDTH_PX,
    )
    val baseColor = Color(colorArgb)

    // 单点轻触：直接绘制圆点
    if (points.size == 1) {
        val pt = points[0]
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

    when (tool) {
        PaperBrushTool.FOUNTAIN_PEN -> {
            // 钢笔：分段二次贝塞尔平滑 + 基于速度映射的实时笔锋粗细变化
            val inkColor = baseColor.copy(alpha = opacity)
            var prevMidX = points[0].x * size.width
            var prevMidY = points[0].y * size.height
            for (i in 1 until points.size) {
                val pPrev = points[i - 1]
                val pCurr = points[i]
                val x0 = pPrev.x * size.width
                val y0 = pPrev.y * size.height
                val x1 = pCurr.x * size.width
                val y1 = pCurr.y * size.height
                val midX = (x0 + x1) * 0.5f
                val midY = (y0 + y1) * 0.5f

                reusablePath.reset()
                reusablePath.moveTo(prevMidX, prevMidY)
                reusablePath.quadraticTo(x0, y0, midX, midY)

                val segWidth = (baseWidthPx * ((pPrev.widthRatio + pCurr.widthRatio) * 0.5f))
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
                prevMidX = midX
                prevMidY = midY
            }
            val last = points.last()
            drawLine(
                color = inkColor,
                start = Offset(prevMidX, prevMidY),
                end = Offset(last.x * size.width, last.y * size.height),
                strokeWidth = (baseWidthPx * last.widthRatio).coerceIn(
                    PaperJournalContract.MIN_STROKE_WIDTH_PX,
                    PaperJournalContract.MAX_STROKE_WIDTH_PX,
                ),
                cap = StrokeCap.Round,
            )
        }

        PaperBrushTool.MARKER -> {
            // 马克笔：半透明宽幅斜头高亮笔触
            buildSmoothBezierPath(points, reusablePath)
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
            // 铅笔：主石墨核心 + 微偏移细颗粒双层质感
            buildSmoothBezierPath(points, reusablePath)
            drawPath(
                path = reusablePath,
                color = baseColor.copy(alpha = (opacity * 0.72f).coerceIn(0.05f, 1f)),
                style = Stroke(
                    width = baseWidthPx,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
            // 沿采样点叠加细微石墨纸纹颗粒
            val grainColor = baseColor.copy(alpha = (opacity * 0.36f).coerceIn(0.04f, 0.65f))
            val grainRadius = (baseWidthPx * 0.34f).coerceAtLeast(0.8f)
            val step = if (points.size > 160) 2 else 1
            var idx = 0
            while (idx < points.size) {
                val p = points[idx]
                val hash = ((idx * 2654435761L) xor (p.timestampMs * 31L)).toInt()
                val jitterX = ((hash and 0xFF) / 255f - 0.5f) * baseWidthPx * 0.85f
                val jitterY = (((hash ushr 8) and 0xFF) / 255f - 0.5f) * baseWidthPx * 0.85f
                drawCircle(
                    color = grainColor,
                    radius = grainRadius,
                    center = Offset(p.x * size.width + jitterX, p.y * size.height + jitterY),
                )
                idx += step
            }
        }

        PaperBrushTool.WATERCOLOR -> {
            // 水彩笔刷：宽幅低不透明度三层同心柔边晕染
            buildSmoothBezierPath(points, reusablePath)
            drawPath(
                path = reusablePath,
                color = baseColor.copy(alpha = (opacity * 0.28f).coerceIn(0.02f, 0.45f)),
                style = Stroke(
                    width = baseWidthPx * 1.52f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
            drawPath(
                path = reusablePath,
                color = baseColor.copy(alpha = (opacity * 0.48f).coerceIn(0.03f, 0.60f)),
                style = Stroke(
                    width = baseWidthPx * 1.12f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
            drawPath(
                path = reusablePath,
                color = baseColor.copy(alpha = (opacity * 0.64f).coerceIn(0.04f, 0.75f)),
                style = Stroke(
                    width = baseWidthPx * 0.74f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }

        PaperBrushTool.ERASER -> {
            // 橡皮擦：离屏图层精确擦除笔迹，零损底图照片
            buildSmoothBezierPath(points, reusablePath)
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

private fun DrawScope.buildSmoothBezierPath(
    points: List<JournalStrokePoint>,
    outPath: Path,
) {
    outPath.reset()
    val firstX = points[0].x * size.width
    val firstY = points[0].y * size.height
    outPath.moveTo(firstX, firstY)
    if (points.size == 2) {
        outPath.lineTo(points[1].x * size.width, points[1].y * size.height)
        return
    }
    for (i in 1 until points.size - 1) {
        val x0 = points[i].x * size.width
        val y0 = points[i].y * size.height
        val x1 = points[i + 1].x * size.width
        val y1 = points[i + 1].y * size.height
        outPath.quadraticTo(x0, y0, (x0 + x1) * 0.5f, (y0 + y1) * 0.5f)
    }
    val last = points.last()
    outPath.lineTo(last.x * size.width, last.y * size.height)
}
