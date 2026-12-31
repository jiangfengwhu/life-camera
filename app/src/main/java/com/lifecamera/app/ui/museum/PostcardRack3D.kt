package com.lifecamera.app.ui.museum

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.lifecamera.app.R
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.shaders.PhotoDissolveRebuildShader
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * 3D 四面旋转镀铬金属明信片架渲染参数与布局度量（供首页与详情页 1:1 共用）。
 */
internal object PostcardRack3DMetrics {
    /** 默认静止偏航角归正为 0°，呈现中心一点透视下左右对称的 3D 镀铬托篮与侧插明信片。 */
    const val SHOWCASE_BASE_YAW_OFFSET_DEG: Float = 0f

    /** 暖白微米色实体明信片窄边框色（#EDE4D5）。 */
    val POSTCARD_PAPER_BORDER: Color = Color(0xFFEDE4D5)

    /** 显影期暖米纸底色（#E5D8C3）。 */
    val DEVELOP_WARM_PAPER_BASE: Color = Color(0xFFE5D8C3)

    /** 亮银镀铬金属丝基底、高光与细暗影色。 */
    val CHROME_WIRE_SHADOW: Color = Color(0xFF564B40)
    val CHROME_WIRE_BODY: Color = Color(0xFFC8C3BC)
    val CHROME_WIRE_HIGHLIGHT: Color = Color(0xFFFCFBF8)

    /**
     * 计算单层高度步进与最大纵向滚动像素距离（超过 24 张时支持流畅上下惯性滚动）。
     */
    fun computeMaxScrollOffsetPx(tierCount: Int, tierStepPx: Float): Float {
        if (tierCount <= PostcardRackContract.DEFAULT_TIERS || tierStepPx <= 0f) return 0f
        return (tierCount - PostcardRackContract.DEFAULT_TIERS) * tierStepPx
    }
}

/**
 * 1:1 复刻 `docs/书架.mp4` 的真 3D 四面旋转镀铬金属明信片架（零 Compose Canvas 组件，零渐隐切换）：
 * - 统一使用 `PostcardRackContract.projectRackPoint` 3D 透视投影数学绘制：
 *   4 根极细亮银垂直角丝（顶部柔和淡入雾中，底部与方形线框底架四角严丝合缝焊接）、
 *   带中心十字拉丝的 3D 方形底座、3 层水平镀铬框与左右外探的 3D U 形托篮；
 * - 严格按 Painter's Algorithm 分层绘制：
 *   背侧底框/背角丝/背托篮 → 背面明信片 → 中央拉丝铬钢主轴 → 侧面明信片与侧托篮 →
 *   前侧底框/前角丝 → 正面明信片 → 前景镀铬 U 形托篮挡丝；
 * - 照片数 > 24 张时支持流畅上下滚动，3 层可视窗口严格对齐并施加柔和羽化裁切；
 * - 支持原地 `PhotoDissolveRebuildShader` 像素针瀑布显影与 `pulledOutRecordId` 抽卡槽位空出。
 */
@Composable
fun PostcardRack3D(
    memories: List<MemoryRecord>,
    rackYawDegrees: Float,
    scrollOffsetPx: Float,
    modifier: Modifier = Modifier,
    pulledOutRecordId: String? = null,
    developingRecordId: String? = null,
    developingPhotoIds: List<String> = emptyList(),
    developProgressForId: (String) -> Float = { 1f },
    timeSecondsProvider: () -> Float = { 0f },
    enablePixelDevelop: Boolean = true,
    interactive: Boolean = true,
    onTierStepPxMeasured: (Float) -> Unit = {},
    onSelectPostcard: (MemoryRecord, Rect?) -> Unit = { _, _ -> },
) {
    val density = LocalDensity.current
    val tierCount = remember(memories.size) { PostcardRackContract.computeTierCount(memories.size) }

    BoxWithConstraints(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier.fillMaxSize(),
    ) {
        val stageW = maxWidth
        val stageH = maxHeight

        // 严格复刻 docs/书架.mp4 比例：含左右外探 3D 金属托篮整体约占屏宽 68%~72%，列间与角丝间保留 6~8dp 呼吸感
        val faceWidthDp: Dp = (stageW * 0.54f).coerceIn(192.dp, 256.dp)
        val colGapDp: Dp = 8.dp
        val rodInsetDp: Dp = 7.dp
        val cardWidthDp: Dp = (faceWidthDp - colGapDp - rodInsetDp * 2) / 2f
        val cardHeightDp: Dp = cardWidthDp / PostcardRackContract.POSTCARD_ASPECT_RATIO
        val tierGapDp: Dp = 20.dp
        val tierStepDp: Dp = cardHeightDp + tierGapDp
        val visibleThreeTierHeightDp: Dp = cardHeightDp * 3 + tierGapDp * 2

        val rackTopOffsetDp: Dp = ((stageH - visibleThreeTierHeightDp - 68.dp) * 0.34f).coerceAtLeast(8.dp)
        val tierStepPx = with(density) { tierStepDp.toPx() }
        val maxScrollPx = PostcardRack3DMetrics.computeMaxScrollOffsetPx(tierCount, tierStepPx)
        onTierStepPxMeasured(tierStepPx)

        val faceWidthPx = with(density) { faceWidthDp.toPx() }
        val cardHeightPx = with(density) { cardHeightDp.toPx() }
        val visibleThreeTierHeightPx = with(density) { visibleThreeTierHeightDp.toPx() }
        val rackTopOffsetPx = with(density) { rackTopOffsetDp.toPx() }
        val halfPrismPx = faceWidthPx * 0.5f
        val basketProtrudePx = faceWidthPx * 0.145f
        val cameraDistanceZPx = halfPrismPx * 8.6f
        val frontNormScale = (cameraDistanceZPx - halfPrismPx) / cameraDistanceZPx
        val stageCenterY = rackTopOffsetPx + visibleThreeTierHeightPx * 0.5f

        val effectiveYawDeg = rackYawDegrees + PostcardRack3DMetrics.SHOWCASE_BASE_YAW_OFFSET_DEG
        val sortedPoses = PostcardRackContract.computeSortedSideRenderPoses(effectiveYawDeg)
        val backPoses = sortedPoses.filter { it.zDepth < -0.15f }
        val sidePoses = sortedPoses.filter { it.zDepth >= -0.15f && it.zDepth <= 0.55f }
        val frontPoses = sortedPoses.filter { it.zDepth > 0.55f }

        // 1. 背景层 3D 镀铬骨架（后半底框 + 背面垂直角丝 + 背面水平/托篮线框）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val strokeBase = 2.0.dp.toPx()
                    val strokeThin = 1.6.dp.toPx()
                    val yTopLocal = -visibleThreeTierHeightPx * 0.5f - 44.dp.toPx()
                    val yBaseLocal = visibleThreeTierHeightPx * 0.5f + 16.dp.toPx()
                    val yClipTop = -visibleThreeTierHeightPx * 0.5f - 6.dp.toPx()
                    val yClipBottom = visibleThreeTierHeightPx * 0.5f + 12.dp.toPx()
                    onDrawBehind {
                        val cx = size.width * 0.5f
                        drawRackWireBaseHalf(
                            isFrontHalf = false,
                            halfPrismPx = halfPrismPx,
                            yBaseLocal = yBaseLocal,
                            yawDegrees = effectiveYawDeg,
                            centerX = cx,
                            centerY = stageCenterY,
                            cameraDistanceZ = cameraDistanceZPx,
                            frontNormScale = frontNormScale,
                            strokePx = strokeBase,
                        )
                        drawRackCornerRodsHalf(
                            isFrontHalf = false,
                            halfPrismPx = halfPrismPx,
                            yTopLocal = yTopLocal,
                            yBaseLocal = yBaseLocal,
                            yawDegrees = effectiveYawDeg,
                            centerX = cx,
                            centerY = stageCenterY,
                            cameraDistanceZ = cameraDistanceZPx,
                            frontNormScale = frontNormScale,
                            strokePx = strokeThin,
                        )
                        backPoses.forEach { pose ->
                            drawFaceWireBaskets(
                                sideIndex = pose.sideIndex,
                                halfPrismPx = halfPrismPx,
                                basketProtrudePx = basketProtrudePx,
                                tierCount = tierCount,
                                tierStepPx = tierStepPx,
                                cardHeightPx = cardHeightPx,
                                visibleThreeTierHeightPx = visibleThreeTierHeightPx,
                                scrollOffsetPx = scrollOffsetPx,
                                yClipTop = yClipTop,
                                yClipBottom = yClipBottom,
                                yawDegrees = effectiveYawDeg,
                                centerX = cx,
                                centerY = stageCenterY,
                                cameraDistanceZ = cameraDistanceZPx,
                                frontNormScale = frontNormScale,
                                strokePx = strokeThin,
                                depthAlpha = 0.56f,
                            )
                        }
                    }
                },
        )

        // 2. 背面槽位层（位于中央钢柱之后，透过缝隙隐约可见暗化牛皮纸背面与邮票剪影）
        backPoses.forEach { pose ->
            RackFacePrismLayer(
                pose = pose,
                memories = memories,
                tierCount = tierCount,
                faceWidthDp = faceWidthDp,
                cardWidthDp = cardWidthDp,
                cardHeightDp = cardHeightDp,
                colGapDp = colGapDp,
                rodInsetDp = rodInsetDp,
                tierGapDp = tierGapDp,
                visibleHeightDp = visibleThreeTierHeightDp,
                rackTopOffsetDp = rackTopOffsetDp,
                scrollOffsetPx = scrollOffsetPx,
                maxScrollPx = maxScrollPx,
                prismRadiusPx = halfPrismPx,
                cameraDistanceZPx = cameraDistanceZPx,
                frontNormScale = frontNormScale,
                pulledOutRecordId = pulledOutRecordId,
                developingRecordId = developingRecordId,
                developingPhotoIds = developingPhotoIds,
                developProgressForId = developProgressForId,
                timeSecondsProvider = timeSecondsProvider,
                enablePixelDevelop = enablePixelDevelop,
                interactive = false,
                onSelectPostcard = onSelectPostcard,
            )
        }

        // 3. 中央竖直柔和磨砂银色主轴（从顶雾贯穿至屏幕底缘，中心穿过方形底架十字交点）
        Image(
            painter = painterResource(id = R.drawable.pbr_rack_center_pole),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .width(18.dp)
                .fillMaxHeight(),
        )

        // 4. 左右侧面明信片与其外探 3D 镀铬 U 形托篮
        sidePoses.forEach { pose ->
            RackFacePrismLayer(
                pose = pose,
                memories = memories,
                tierCount = tierCount,
                faceWidthDp = faceWidthDp,
                cardWidthDp = cardWidthDp,
                cardHeightDp = cardHeightDp,
                colGapDp = colGapDp,
                rodInsetDp = rodInsetDp,
                tierGapDp = tierGapDp,
                visibleHeightDp = visibleThreeTierHeightDp,
                rackTopOffsetDp = rackTopOffsetDp,
                scrollOffsetPx = scrollOffsetPx,
                maxScrollPx = maxScrollPx,
                prismRadiusPx = halfPrismPx,
                cameraDistanceZPx = cameraDistanceZPx,
                frontNormScale = frontNormScale,
                pulledOutRecordId = pulledOutRecordId,
                developingRecordId = developingRecordId,
                developingPhotoIds = developingPhotoIds,
                developProgressForId = developProgressForId,
                timeSecondsProvider = timeSecondsProvider,
                enablePixelDevelop = enablePixelDevelop,
                interactive = false,
                onSelectPostcard = onSelectPostcard,
            )
        }

        // 5. 前半底框 + 前侧垂直角丝 + 侧面外探 3D 镀铬 U 形托篮
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val strokeBase = 2.2.dp.toPx()
                    val strokeThin = 1.8.dp.toPx()
                    val yTopLocal = -visibleThreeTierHeightPx * 0.5f - 44.dp.toPx()
                    val yBaseLocal = visibleThreeTierHeightPx * 0.5f + 16.dp.toPx()
                    val yClipTop = -visibleThreeTierHeightPx * 0.5f - 6.dp.toPx()
                    val yClipBottom = visibleThreeTierHeightPx * 0.5f + 12.dp.toPx()
                    onDrawBehind {
                        val cx = size.width * 0.5f
                        drawRackWireBaseHalf(
                            isFrontHalf = true,
                            halfPrismPx = halfPrismPx,
                            yBaseLocal = yBaseLocal,
                            yawDegrees = effectiveYawDeg,
                            centerX = cx,
                            centerY = stageCenterY,
                            cameraDistanceZ = cameraDistanceZPx,
                            frontNormScale = frontNormScale,
                            strokePx = strokeBase,
                        )
                        drawRackCornerRodsHalf(
                            isFrontHalf = true,
                            halfPrismPx = halfPrismPx,
                            yTopLocal = yTopLocal,
                            yBaseLocal = yBaseLocal,
                            yawDegrees = effectiveYawDeg,
                            centerX = cx,
                            centerY = stageCenterY,
                            cameraDistanceZ = cameraDistanceZPx,
                            frontNormScale = frontNormScale,
                            strokePx = strokeThin,
                        )
                        sidePoses.forEach { pose ->
                            drawFaceWireBaskets(
                                sideIndex = pose.sideIndex,
                                halfPrismPx = halfPrismPx,
                                basketProtrudePx = basketProtrudePx,
                                tierCount = tierCount,
                                tierStepPx = tierStepPx,
                                cardHeightPx = cardHeightPx,
                                visibleThreeTierHeightPx = visibleThreeTierHeightPx,
                                scrollOffsetPx = scrollOffsetPx,
                                yClipTop = yClipTop,
                                yClipBottom = yClipBottom,
                                yawDegrees = effectiveYawDeg,
                                centerX = cx,
                                centerY = stageCenterY,
                                cameraDistanceZ = cameraDistanceZPx,
                                frontNormScale = frontNormScale,
                                strokePx = strokeThin,
                                depthAlpha = 0.88f,
                            )
                        }
                    }
                },
        )

        // 6. 正面明信片层（可交互，含暖白窄纸边与原地显影 Shader）
        frontPoses.forEach { pose ->
            RackFacePrismLayer(
                pose = pose,
                memories = memories,
                tierCount = tierCount,
                faceWidthDp = faceWidthDp,
                cardWidthDp = cardWidthDp,
                cardHeightDp = cardHeightDp,
                colGapDp = colGapDp,
                rodInsetDp = rodInsetDp,
                tierGapDp = tierGapDp,
                visibleHeightDp = visibleThreeTierHeightDp,
                rackTopOffsetDp = rackTopOffsetDp,
                scrollOffsetPx = scrollOffsetPx,
                maxScrollPx = maxScrollPx,
                prismRadiusPx = halfPrismPx,
                cameraDistanceZPx = cameraDistanceZPx,
                frontNormScale = frontNormScale,
                pulledOutRecordId = pulledOutRecordId,
                developingRecordId = developingRecordId,
                developingPhotoIds = developingPhotoIds,
                developProgressForId = developProgressForId,
                timeSecondsProvider = timeSecondsProvider,
                enablePixelDevelop = enablePixelDevelop,
                interactive = interactive,
                onSelectPostcard = onSelectPostcard,
            )
        }

        // 7. 前景正面镀铬 U 形托篮横丝（真实压在正面明信片下沿前方，形成物理兜托立体感）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val strokeFront = 1.9.dp.toPx()
                    val yClipTop = -visibleThreeTierHeightPx * 0.5f - 6.dp.toPx()
                    val yClipBottom = visibleThreeTierHeightPx * 0.5f + 12.dp.toPx()
                    onDrawBehind {
                        val cx = size.width * 0.5f
                        frontPoses.forEach { pose ->
                            drawFaceWireBaskets(
                                sideIndex = pose.sideIndex,
                                halfPrismPx = halfPrismPx,
                                basketProtrudePx = basketProtrudePx,
                                tierCount = tierCount,
                                tierStepPx = tierStepPx,
                                cardHeightPx = cardHeightPx,
                                visibleThreeTierHeightPx = visibleThreeTierHeightPx,
                                scrollOffsetPx = scrollOffsetPx,
                                yClipTop = yClipTop,
                                yClipBottom = yClipBottom,
                                yawDegrees = effectiveYawDeg,
                                centerX = cx,
                                centerY = stageCenterY,
                                cameraDistanceZ = cameraDistanceZPx,
                                frontNormScale = frontNormScale,
                                strokePx = strokeFront,
                                depthAlpha = 0.98f,
                            )
                        }
                    }
                },
        )
    }
}

/**
 * 绘制单段亮银镀铬细金属丝（柔和暗影底边 + 拉丝银灰主体 + 细亮高光，还原细金属丝光泽）。
 */
private fun DrawScope.drawChromeWireSegment(
    start: Offset,
    end: Offset,
    strokePx: Float,
    depthAlpha: Float,
) {
    val a = depthAlpha.coerceIn(0.25f, 1f)
    drawLine(
        color = PostcardRack3DMetrics.CHROME_WIRE_SHADOW.copy(alpha = 0.28f * a),
        start = Offset(start.x, start.y + 0.9f),
        end = Offset(end.x, end.y + 0.9f),
        strokeWidth = strokePx + 1.1f,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = PostcardRack3DMetrics.CHROME_WIRE_BODY.copy(alpha = 0.92f * a),
        start = start,
        end = end,
        strokeWidth = strokePx,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = PostcardRack3DMetrics.CHROME_WIRE_HIGHLIGHT.copy(alpha = 0.92f * a),
        start = Offset(start.x - 0.35f, start.y - 0.45f),
        end = Offset(end.x - 0.35f, end.y - 0.45f),
        strokeWidth = (strokePx * 0.42f).coerceAtLeast(0.7f),
        cap = StrokeCap.Round,
    )
}

/**
 * 绘制 3D 方形线框底座的前半或后半部分（含外方框 4 边与中心十字交叉拉丝，遵循 Painter's Algorithm）。
 */
private fun DrawScope.drawRackWireBaseHalf(
    isFrontHalf: Boolean,
    halfPrismPx: Float,
    yBaseLocal: Float,
    yawDegrees: Float,
    centerX: Float,
    centerY: Float,
    cameraDistanceZ: Float,
    frontNormScale: Float,
    strokePx: Float,
) {
    fun proj(x: Float, y: Float, z: Float): RackProjectedPoint =
        PostcardRackContract.projectRackPoint(
            point = RackPoint3D(x, y, z),
            yawDegrees = yawDegrees,
            centerX = centerX,
            centerY = centerY,
            cameraDistanceZ = cameraDistanceZ,
            frontNormScale = frontNormScale,
        )

    val c0 = proj(-halfPrismPx, yBaseLocal, halfPrismPx)
    val c1 = proj(halfPrismPx, yBaseLocal, halfPrismPx)
    val c2 = proj(halfPrismPx, yBaseLocal, -halfPrismPx)
    val c3 = proj(-halfPrismPx, yBaseLocal, -halfPrismPx)

    val mFront = proj(0f, yBaseLocal, halfPrismPx)
    val mBack = proj(0f, yBaseLocal, -halfPrismPx)
    val mLeft = proj(-halfPrismPx, yBaseLocal, 0f)
    val mRight = proj(halfPrismPx, yBaseLocal, 0f)
    val center = proj(0f, yBaseLocal, 0f)

    val segments = listOf(
        c0 to c1,
        c1 to c2,
        c2 to c3,
        c3 to c0,
        mFront to center,
        mBack to center,
        mLeft to center,
        mRight to center,
    )

    segments.forEach { (p1, p2) ->
        val midZ = (p1.zRotated + p2.zRotated) * 0.5f
        val belongsToThisHalf = if (isFrontHalf) midZ >= 0f else midZ < 0f
        if (belongsToThisHalf) {
            val depthAlpha = if (isFrontHalf) 0.94f else 0.58f
            val avgScale = ((p1.scale + p2.scale) * 0.5f).coerceIn(0.75f, 1.12f)
            drawChromeWireSegment(
                start = Offset(p1.x, p1.y),
                end = Offset(p2.x, p2.y),
                strokePx = strokePx * avgScale,
                depthAlpha = depthAlpha,
            )
        }
    }
}

/**
 * 绘制 4 根垂直镀铬角丝（顶部柔和淡入雾中，底部精准焊接至方形底座的 4 个顶点）。
 */
private fun DrawScope.drawRackCornerRodsHalf(
    isFrontHalf: Boolean,
    halfPrismPx: Float,
    yTopLocal: Float,
    yBaseLocal: Float,
    yawDegrees: Float,
    centerX: Float,
    centerY: Float,
    cameraDistanceZ: Float,
    frontNormScale: Float,
    strokePx: Float,
) {
    val corners = listOf(
        -halfPrismPx to halfPrismPx,
        halfPrismPx to halfPrismPx,
        halfPrismPx to -halfPrismPx,
        -halfPrismPx to -halfPrismPx,
    )

    corners.forEach { (cxLocal, czLocal) ->
        val topP = PostcardRackContract.projectRackPoint(
            point = RackPoint3D(cxLocal, yTopLocal, czLocal),
            yawDegrees = yawDegrees,
            centerX = centerX,
            centerY = centerY,
            cameraDistanceZ = cameraDistanceZ,
            frontNormScale = frontNormScale,
        )
        val botP = PostcardRackContract.projectRackPoint(
            point = RackPoint3D(cxLocal, yBaseLocal, czLocal),
            yawDegrees = yawDegrees,
            centerX = centerX,
            centerY = centerY,
            cameraDistanceZ = cameraDistanceZ,
            frontNormScale = frontNormScale,
        )
        val belongsToThisHalf = if (isFrontHalf) botP.zRotated >= 0f else botP.zRotated < 0f
        if (!belongsToThisHalf) return@forEach

        val depthAlpha = if (isFrontHalf) 0.94f else 0.54f
        val rodWidth = strokePx * botP.scale.coerceIn(0.76f, 1.12f)
        val start = Offset(topP.x, topP.y)
        val end = Offset(botP.x, botP.y)

        // 顶部柔和渐入雾中，避免生硬截断
        val shadowBrush = Brush.linearGradient(
            0.0f to Color.Transparent,
            0.18f to PostcardRack3DMetrics.CHROME_WIRE_SHADOW.copy(alpha = 0.24f * depthAlpha),
            1.0f to PostcardRack3DMetrics.CHROME_WIRE_SHADOW.copy(alpha = 0.28f * depthAlpha),
            start = start,
            end = end,
        )
        val bodyBrush = Brush.linearGradient(
            0.0f to Color.Transparent,
            0.18f to PostcardRack3DMetrics.CHROME_WIRE_BODY.copy(alpha = 0.92f * depthAlpha),
            1.0f to PostcardRack3DMetrics.CHROME_WIRE_BODY.copy(alpha = 0.94f * depthAlpha),
            start = start,
            end = end,
        )
        val highlightBrush = Brush.linearGradient(
            0.0f to Color.Transparent,
            0.18f to PostcardRack3DMetrics.CHROME_WIRE_HIGHLIGHT.copy(alpha = 0.92f * depthAlpha),
            1.0f to PostcardRack3DMetrics.CHROME_WIRE_HIGHLIGHT.copy(alpha = 0.95f * depthAlpha),
            start = start,
            end = end,
        )

        drawLine(
            brush = shadowBrush,
            start = Offset(start.x + 0.6f, start.y),
            end = Offset(end.x + 0.6f, end.y),
            strokeWidth = rodWidth + 0.9f,
            cap = StrokeCap.Round,
        )
        drawLine(
            brush = bodyBrush,
            start = start,
            end = end,
            strokeWidth = rodWidth,
            cap = StrokeCap.Round,
        )
        drawLine(
            brush = highlightBrush,
            start = Offset(start.x - 0.35f, start.y),
            end = Offset(end.x - 0.35f, end.y),
            strokeWidth = (rodWidth * 0.42f).coerceAtLeast(0.7f),
            cap = StrokeCap.Round,
        )
    }
}

/**
 * 将单个面局部坐标 `(u, y, w)` 变换至架体 3D 局部坐标并投影：
 * - `u ∈ [-halfPrism, +halfPrism]` 沿面宽方向；
 * - `w` 沿面外法线方向（`halfPrism` 为棱柱面，`halfPrism + basketProtrudePx` 为外探托篮前缘）。
 */
private fun faceLocalToRackPoint(
    sideIndex: Int,
    u: Float,
    y: Float,
    w: Float,
): RackPoint3D {
    return when (((sideIndex % 4) + 4) % 4) {
        0 -> RackPoint3D(x = u, y = y, z = w)      // 正面 (+z)
        1 -> RackPoint3D(x = w, y = y, z = -u)     // 右侧面 (+x)
        2 -> RackPoint3D(x = -u, y = y, z = -w)    // 背面 (-z)
        else -> RackPoint3D(x = -w, y = y, z = u)  // 左侧面 (-x)
    }
}

/**
 * 绘制指定面所有可见层的 3D 外探 U 形镀铬托篮（底沿承托横丝 + 24% 高度前景挡丝 + 两侧回折臂与小立柱）。
 */
private fun DrawScope.drawFaceWireBaskets(
    sideIndex: Int,
    halfPrismPx: Float,
    basketProtrudePx: Float,
    tierCount: Int,
    tierStepPx: Float,
    cardHeightPx: Float,
    visibleThreeTierHeightPx: Float,
    scrollOffsetPx: Float,
    yClipTop: Float,
    yClipBottom: Float,
    yawDegrees: Float,
    centerX: Float,
    centerY: Float,
    cameraDistanceZ: Float,
    frontNormScale: Float,
    strokePx: Float,
    depthAlpha: Float,
) {
    fun projFace(u: Float, y: Float, w: Float): RackProjectedPoint =
        PostcardRackContract.projectRackPoint(
            point = faceLocalToRackPoint(sideIndex, u, y, w),
            yawDegrees = yawDegrees,
            centerX = centerX,
            centerY = centerY,
            cameraDistanceZ = cameraDistanceZ,
            frontNormScale = frontNormScale,
        )

    val wInner = halfPrismPx
    val wOuter = halfPrismPx + basketProtrudePx

    for (tierIndex in 0 until tierCount) {
        val yCardBottom = -visibleThreeTierHeightPx * 0.5f + tierIndex * tierStepPx + cardHeightPx - scrollOffsetPx
        if (yCardBottom < yClipTop || yCardBottom > yClipBottom) continue

        val yBottomBar = yCardBottom + 2.5f
        val yRetainBar = (yCardBottom - cardHeightPx * 0.23f).coerceAtLeast(yClipTop)

        // 视口边缘柔和渐隐，防止滚动时丝框生硬跳出
        val edgeFadeTop = ((yCardBottom - yClipTop) / (cardHeightPx * 0.35f)).coerceIn(0f, 1f)
        val edgeFadeBottom = ((yClipBottom - yCardBottom) / (cardHeightPx * 0.20f)).coerceIn(0f, 1f)
        val tierAlpha = depthAlpha * minOf(edgeFadeTop, edgeFadeBottom)
        if (tierAlpha <= 0.04f) continue

        // 底沿承托横丝与两侧回折臂
        val bLeftIn = projFace(-halfPrismPx, yBottomBar, wInner)
        val bLeftOut = projFace(-halfPrismPx, yBottomBar, wOuter)
        val bRightOut = projFace(halfPrismPx, yBottomBar, wOuter)
        val bRightIn = projFace(halfPrismPx, yBottomBar, wInner)
        val bMidIn = projFace(0f, yBottomBar, wInner)
        val bMidOut = projFace(0f, yBottomBar, wOuter)

        // 上沿挡丝（约卡片底部 23% 高度处）与两侧回折臂
        val rLeftIn = projFace(-halfPrismPx, yRetainBar, wInner)
        val rLeftOut = projFace(-halfPrismPx, yRetainBar, wOuter)
        val rRightOut = projFace(halfPrismPx, yRetainBar, wOuter)
        val rRightIn = projFace(halfPrismPx, yRetainBar, wInner)

        val wirePairs = listOf(
            // 底部 U 形承托丝框 + 中间分隔托丝
            bLeftIn to bLeftOut,
            bLeftOut to bRightOut,
            bRightOut to bRightIn,
            bMidIn to bMidOut,
            // 两侧垂直连接短丝
            bLeftOut to rLeftOut,
            bRightOut to rRightOut,
            // 上沿 U 形前景挡丝
            rLeftIn to rLeftOut,
            rLeftOut to rRightOut,
            rRightOut to rRightIn,
        )

        wirePairs.forEach { (p1, p2) ->
            val avgScale = ((p1.scale + p2.scale) * 0.5f).coerceIn(0.72f, 1.12f)
            drawChromeWireSegment(
                start = Offset(p1.x, p1.y),
                end = Offset(p2.x, p2.y),
                strokePx = strokePx * avgScale,
                depthAlpha = tierAlpha,
            )
        }
    }
}

/**
 * 3D 棱柱单个面的明信片网格层（与统一 3D 透视金属骨架严丝合缝对齐）。
 */
@Composable
private fun RackFacePrismLayer(
    pose: RackSideRenderPose,
    memories: List<MemoryRecord>,
    tierCount: Int,
    faceWidthDp: Dp,
    cardWidthDp: Dp,
    cardHeightDp: Dp,
    colGapDp: Dp,
    rodInsetDp: Dp,
    tierGapDp: Dp,
    visibleHeightDp: Dp,
    rackTopOffsetDp: Dp,
    scrollOffsetPx: Float,
    maxScrollPx: Float,
    prismRadiusPx: Float,
    cameraDistanceZPx: Float,
    frontNormScale: Float,
    pulledOutRecordId: String?,
    developingRecordId: String?,
    developingPhotoIds: List<String>,
    developProgressForId: (String) -> Float,
    timeSecondsProvider: () -> Float,
    enablePixelDevelop: Boolean,
    interactive: Boolean,
    onSelectPostcard: (MemoryRecord, Rect?) -> Unit,
) {
    val density = LocalDensity.current
    val z3d = prismRadiusPx * pose.zDepth
    val perspScale = (cameraDistanceZPx / (cameraDistanceZPx - z3d)) * frontNormScale
    val sideProtrudeFactor = 1f + 0.10f * abs(pose.horizontalSin)
    val tx = prismRadiusPx * pose.horizontalSin * perspScale * sideProtrudeFactor
    // 透视俯视微偏移：与 projectRackPoint 的 RACK_PITCH_TILT_SINE 保持同一前低后高纵深方向
    val tyPerspective = (pose.zDepth - 1f) * prismRadiusPx * PostcardRackContract.RACK_PITCH_TILT_SINE * perspScale
    val faceAlpha = if (pose.isBackFacing) {
        (0.60f + 0.16f * (1f + pose.zDepth)).coerceIn(0.54f, 0.76f)
    } else {
        (0.86f + 0.14f * pose.zDepth).coerceIn(0.84f, 1f)
    }

    val rawRelRad = Math.toRadians(pose.relativeYawDeg.toDouble())
    val perspectiveYawCorrection = 14f * sin(rawRelRad).toFloat()
    val visualRotationY = if (pose.isBackFacing) {
        PostcardRackContract.normalizeAngleSigned(pose.relativeYawDeg + 180f)
    } else {
        pose.relativeYawDeg - perspectiveYawCorrection
    }

    // 仅渲染当前视口附近的层（含上下各 1 层缓冲），保障百张以上藏品流畅滚动
    val tierStepPx = with(density) { (cardHeightDp + tierGapDp).toPx() }
    val firstVisibleTier = if (tierStepPx > 1f) {
        (scrollOffsetPx / tierStepPx).toInt().coerceAtLeast(0)
    } else {
        0
    }
    val renderStartTier = (firstVisibleTier - 1).coerceAtLeast(0)
    val renderEndTier = (firstVisibleTier + PostcardRackContract.DEFAULT_TIERS + 1).coerceAtMost(tierCount - 1)

    val hasVerticalOverflow = tierCount > PostcardRackContract.DEFAULT_TIERS
    val needTopFeather = hasVerticalOverflow && scrollOffsetPx > 1f
    val needBottomFeather = hasVerticalOverflow && scrollOffsetPx < (maxScrollPx - 1f).coerceAtLeast(0f)
    val viewportHeightDp = visibleHeightDp + 10.dp

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier
            .padding(top = rackTopOffsetDp)
            .width(faceWidthDp + 16.dp)
            .height(viewportHeightDp)
            .graphicsLayer {
                translationX = tx
                translationY = tyPerspective
                scaleX = perspScale
                scaleY = perspScale
                rotationY = visualRotationY
                cameraDistance = 14f * density.density
                alpha = faceAlpha
                clip = false
                if (needTopFeather || needBottomFeather) {
                    compositingStrategy = CompositingStrategy.Offscreen
                }
            }
            .clipToBounds()
            .then(
                if (needTopFeather || needBottomFeather) {
                    Modifier.drawWithContent {
                        drawContent()
                        val topStop = if (needTopFeather) 0.06f else 0.0f
                        val bottomStop = if (needBottomFeather) 0.94f else 1.0f
                        drawRect(
                            brush = Brush.verticalGradient(
                                0.0f to if (needTopFeather) Color.Transparent else Color.Black,
                                topStop to Color.Black,
                                bottomStop to Color.Black,
                                1.0f to if (needBottomFeather) Color.Transparent else Color.Black,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        Box(
            modifier = Modifier
                .width(faceWidthDp + 16.dp)
                .height((cardHeightDp + tierGapDp) * tierCount + 16.dp)
                .graphicsLayer {
                    translationY = -scrollOffsetPx
                },
        ) {
            for (tierIndex in renderStartTier..renderEndTier) {
                val tierTopDp = (cardHeightDp + tierGapDp) * tierIndex
                Row(
                    horizontalArrangement = Arrangement.spacedBy(colGapDp),
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = tierTopDp)
                        .width(faceWidthDp)
                        .padding(horizontal = rodInsetDp),
                ) {
                    for (colIndex in 0 until PostcardRackContract.COLUMNS_PER_SIDE) {
                        val photoIndex = PostcardRackContract.photoIndexForSlot(
                            sideIndex = pose.sideIndex,
                            tierIndex = tierIndex,
                            columnIndex = colIndex,
                        )
                        val record = memories.getOrNull(photoIndex)
                        val isPulledOut = record != null && record.id == pulledOutRecordId
                        val isDeveloping = enablePixelDevelop &&
                            record != null &&
                            !pose.isBackFacing &&
                            (record.id == developingRecordId || record.id in developingPhotoIds) &&
                            !PhotoDissolveRebuildShader.isCompleteAndZeroed(developProgressForId(record.id))

                        RackPostcardSlot(
                            record = if (isPulledOut) null else record,
                            photoIndex = photoIndex,
                            cardWidthDp = cardWidthDp,
                            cardHeightDp = cardHeightDp,
                            isBackFacing = pose.isBackFacing,
                            isSideEdge = abs(pose.relativeYawDeg) > 42f && !pose.isBackFacing,
                            isDeveloping = isDeveloping,
                            developProgressProvider = {
                                if (record != null) developProgressForId(record.id) else 1f
                            },
                            timeSecondsProvider = timeSecondsProvider,
                            interactive = interactive,
                            onSelectPostcard = onSelectPostcard,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 单个明信片槽位：实体暖白窄纸边明信片（或背面牛皮卡纸 / 空槽），外侧由统一 3D 镀铬金属托篮承托。
 */
@Composable
private fun RackPostcardSlot(
    record: MemoryRecord?,
    photoIndex: Int,
    cardWidthDp: Dp,
    cardHeightDp: Dp,
    isBackFacing: Boolean,
    isSideEdge: Boolean,
    isDeveloping: Boolean,
    developProgressProvider: () -> Float,
    timeSecondsProvider: () -> Float,
    interactive: Boolean,
    onSelectPostcard: (MemoryRecord, Rect?) -> Unit,
) {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressLiftDp by animateFloatAsState(
        targetValue = if (isPressed && interactive && record != null) -6f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "rackSlotPressLift",
    )
    var slotBoundsInRoot by remember { mutableStateOf<Rect?>(null) }

    val cardShape = RoundedCornerShape(1.5.dp)

    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = Modifier
            .width(cardWidthDp)
            .height(cardHeightDp),
    ) {
        if (record != null) {
            if (isBackFacing) {
                // 背面视角：透过前排缝隙隐约可见柔和暗化的明信片背面与邮票剪影
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .width(cardWidthDp)
                        .height(cardHeightDp)
                        .clip(cardShape)
                        .background(Color(0xFFD5C1A5)),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.pbr_postcard_kraft_back),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = 0.90f },
                    )
                    Image(
                        painter = painterResource(id = R.drawable.pbr_postcard_stamp_frame),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 7.dp, end = 5.dp)
                            .width(cardWidthDp * 0.44f)
                            .graphicsLayer { alpha = 0.48f },
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF4D3E2E).copy(alpha = 0.18f)),
                    )
                }
            } else {
                val dissolveShader = remember(isDeveloping) {
                    if (isDeveloping) PhotoDissolveRebuildShader.createRuntimeShaderOrNull() else null
                }
                val request = remember(record.photoPath) {
                    ImageRequest.Builder(context)
                        .data(File(record.photoPath))
                        .size(480)
                        .precision(Precision.INEXACT)
                        .crossfade(false)
                        .build()
                }
                val a11yLabel = remember(photoIndex, record.note) {
                    if (record.note.isNotBlank()) {
                        "第 ${photoIndex + 1} 张明信片：${record.note.take(20)}"
                    } else {
                        "第 ${photoIndex + 1} 张明信片"
                    }
                }

                // 正面与侧面实体明信片：3.5dp 暖白窄纸边 #EDE4D5 + 1.5dp 裁纸切角 + 干净软阴影
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .width(cardWidthDp)
                        .height(cardHeightDp)
                        .onGloballyPositioned { coords ->
                            if (interactive) {
                                slotBoundsInRoot = coords.boundsInRoot()
                            }
                        }
                        .graphicsLayer {
                            translationY = pressLiftDp.dp.toPx()
                        }
                        .shadow(
                            elevation = if (isSideEdge) 3.dp else 5.dp,
                            shape = cardShape,
                            ambientColor = Color(0xFF4A3623).copy(alpha = 0.24f),
                            spotColor = Color(0xFF3E2D1D).copy(alpha = 0.32f),
                        )
                        .clip(cardShape)
                        .background(PostcardRack3DMetrics.POSTCARD_PAPER_BORDER)
                        .padding(3.5.dp)
                        .then(
                            if (interactive) {
                                Modifier
                                    .semantics(mergeDescendants = true) {
                                        contentDescription = a11yLabel
                                        role = Role.Button
                                        onClick(label = "抽出查看明信片") {
                                            onSelectPostcard(record, slotBoundsInRoot)
                                            true
                                        }
                                    }
                                    .clickable(
                                        interactionSource = interactionSource,
                                        indication = null,
                                        onClick = { onSelectPostcard(record, slotBoundsInRoot) },
                                    )
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    // 显影态与静态态严格共用同一 AsyncImage 与裁剪几何，零视差跳变
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(1.dp))
                            .clipToBounds()
                            .background(PostcardRack3DMetrics.DEVELOP_WARM_PAPER_BASE),
                    ) {
                        AsyncImage(
                            model = request,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    if (isDeveloping && dissolveShader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        val progress = developProgressProvider().coerceIn(0f, 1f)
                                        renderEffect = PhotoDissolveRebuildShader
                                            .createRenderEffectOrNull(
                                                shader = dissolveShader,
                                                width = size.width,
                                                height = size.height,
                                                timeSeconds = timeSecondsProvider(),
                                                progress = progress,
                                                warmPaperMode = true,
                                            )
                                            ?.asComposeRenderEffect()
                                    } else {
                                        renderEffect = null
                                    }
                                },
                        )
                    }

                    // 侧面受光衰减微影，增强 3D 棱柱立体明暗感
                    if (isSideEdge) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF5A4632).copy(alpha = 0.14f)),
                        )
                    }
                }
            }
        }
    }
}
