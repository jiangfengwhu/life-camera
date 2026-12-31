package com.lifecamera.app.ui.museum

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asComposeRenderEffect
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
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * 3D 四面旋转镀铬金属明信片架渲染参数与布局度量（供首页与详情页 1:1 共用）。
 */
internal object PostcardRack3DMetrics {
    /** 默认静止偏航角严格归正为 0°，呈现中心一点透视下左右严格对称的 3D 镀铬托篮与侧插明信片。 */
    const val SHOWCASE_BASE_YAW_OFFSET_DEG: Float = 0f

    /** 暖白微米色实体明信片窄边框色（#EDE4D5）。 */
    val POSTCARD_PAPER_BORDER: Color = Color(0xFFEDE4D5)

    /** 显影期暖米纸底色（#E5D8C3）。 */
    val DEVELOP_WARM_PAPER_BASE: Color = Color(0xFFE5D8C3)

    /** 暖银镀铬金属垂直立柱立体圆柱高光反射渐变（#8E8A84 -> #F4F2EC -> #76726C，柔和融入午后暖光墙面）。 */
    val CHROME_ROD_BRUSH: Brush = Brush.horizontalGradient(
        0.0f to Color(0xFF8E8A84),
        0.36f to Color(0xFFF4F2EC),
        0.72f to Color(0xFF76726C),
        1.0f to Color(0xFF8E8A84),
    )

    /** 暖银镀铬金属底框管状水平高光渐变（#8E8A84 -> #F4F2EC -> #76726C，消除生硬深灰反差）。 */
    val CHROME_BASE_TUBE_BRUSH: Brush = Brush.verticalGradient(
        0.0f to Color(0xFF8E8A84),
        0.35f to Color(0xFFF4F2EC),
        0.72f to Color(0xFF76726C),
        1.0f to Color(0xFF8E8A84),
    )

    val CHROME_WIRE_COLOR: Color = Color(0xFFB8B3AA)
    val CHROME_WIRE_HIGHLIGHT: Color = Color(0xFFF4F2EC)

    /**
     * 计算单层高度步进与最大纵向滚动像素距离（超过 24 张时支持流畅上下惯性滚动）。
     */
    fun computeMaxScrollOffsetPx(tierCount: Int, tierStepPx: Float): Float {
        if (tierCount <= PostcardRackContract.DEFAULT_TIERS || tierStepPx <= 0f) return 0f
        return (tierCount - PostcardRackContract.DEFAULT_TIERS) * tierStepPx
    }
}

/**
 * 1:1 复刻 `docs/书架.mp4` 的真 3D 四面旋转镀铬金属明信片架（零 Compose Canvas 绘制，零渐隐切换）：
 * - 围绕中央竖直拉丝铬钢圆柱（`pbr_rack_center_pole`）呈正方形棱柱的 4 个面（0° / 90° / 180° / 270°）；
 * - 每一帧按当前 `rackYawDegrees` 通过 Painter's Algorithm 严格深度排序：
 *   底框 → 最远背面（透过线架可见柔和暗化明信片背面与邮票剪影）→ 中央拉丝钢柱 → 四角镀铬竖杆 → 左右侧面 → 最前正面；
 * - 照片数 > 24 张时支持流畅上下滚动，3 层可视窗口严格对齐并施加柔和羽化裁切（绝无第 4 层白条穿帮）；
 * - 支持原地 `PhotoDissolveRebuildShader` 像素针瀑布显影（暖米纸底 `#E5D8C3`，显影态与静态态共用同一 `AsyncImage`）；
 * - 支持 `pulledOutRecordId` 空出当前被抽出的槽位，供详情页背景无缝复用同一 3D 架体。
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

        // 严格复刻 docs/书架.mp4 比例：棱柱结构跨度占屏宽 54%，前排卡片横向微缩 5.5% 留出 6~8dp 呼吸缝
        val faceWidthDp: Dp = (stageW * 0.54f).coerceIn(192.dp, 260.dp)
        val cardFaceWidthDp: Dp = faceWidthDp * PostcardRackContract.CARD_WIDTH_SHRINK_FACTOR
        val colGapDp: Dp = 10.dp
        val cardWidthDp: Dp = (cardFaceWidthDp - colGapDp) / 2f
        val cardHeightDp: Dp = cardWidthDp / PostcardRackContract.POSTCARD_ASPECT_RATIO
        val tierGapDp: Dp = 22.dp
        val tierStepDp: Dp = cardHeightDp + tierGapDp
        val visibleThreeTierHeightDp: Dp = cardHeightDp * 3 + tierGapDp * 2

        // 让 3 层主体在视口内舒适居中偏上，底部自然留出镀铬方底与中心主轴贯通底缘的空间
        val rackTopOffsetDp: Dp = ((stageH - visibleThreeTierHeightDp - 72.dp) * 0.36f).coerceAtLeast(10.dp)
        val tierStepPx = with(density) { tierStepDp.toPx() }
        val maxScrollPx = PostcardRack3DMetrics.computeMaxScrollOffsetPx(tierCount, tierStepPx)
        onTierStepPxMeasured(tierStepPx)

        val faceWidthPx = with(density) { faceWidthDp.toPx() }
        // 正方形棱柱中心到面中心的径向距离（配合 0.945 卡片微缩，与左右角立柱间留出 6~8dp 精致呼吸缝）
        val prismRadiusPx = faceWidthPx * 0.515f
        // 透视相机距离（保证正面自然微大、两侧对称外探、背面柔和缩小）
        val cameraDistanceZPx = prismRadiusPx * 4.5f
        val frontNormScale = (cameraDistanceZPx - prismRadiusPx) / cameraDistanceZPx

        val effectiveYawDeg = rackYawDegrees + PostcardRack3DMetrics.SHOWCASE_BASE_YAW_OFFSET_DEG
        val sortedPoses = PostcardRackContract.computeSortedSideRenderPoses(effectiveYawDeg)
        val backPoses = sortedPoses.filter { it.zDepth < 0f }
        val frontAndSidePoses = sortedPoses.filter { it.zDepth >= 0f }

        // 统一计算四角镀铬立柱底端与 3D 旋转方形底框的精确投影坐标，360° 无缝焊接落地并按 Z 深度拆分前后两层
        val rodTopYPx = with(density) { (rackTopOffsetDp - 24.dp).coerceAtLeast(0.dp).toPx() }
        val baseCenterYPx = with(density) { (rackTopOffsetDp + visibleThreeTierHeightDp + 38.dp).toPx() }
        val cornerProjections = PostcardRackContract.computeCornerProjections(
            effectiveYawDeg = effectiveYawDeg,
            prismRadiusPx = prismRadiusPx,
            cameraDistanceZPx = cameraDistanceZPx,
            frontNormScale = frontNormScale,
            baseCenterYPx = baseCenterYPx,
        )
        val backCornerRods = cornerProjections.filter { it.zDepth < 0f }.sortedBy { it.zDepth }
        val frontCornerRods = cornerProjections.filter { it.zDepth >= 0f }.sortedBy { it.zDepth }
        val baseSegments = PostcardRackContract.computeRotatingBaseSegments(
            corners = cornerProjections,
            baseCenterYPx = baseCenterYPx,
        )
        val backBaseSegments = baseSegments.filter { !it.isFrontOfPole }
        val frontBaseSegments = baseSegments.filter { it.isFrontOfPole }

        // 1. 底部 3D 旋转镀铬底框【后半侧】（严格绘制于中央拉丝铬钢主轴后方）
        RackWireBaseSegmentLayer(
            segments = backBaseSegments,
            modifier = Modifier.fillMaxSize(),
        )

        // 2. 后侧镀铬角立柱（底部严格锚定焊接至底框后半侧对应顶点）
        RackCornerChromeRods(
            corners = backCornerRods,
            rodTopYPx = rodTopYPx,
            modifier = Modifier.fillMaxSize(),
        )

        // 3. 背面槽位层（位于中央钢柱之后，透过前排缝隙隐约可见暗化明信片与柔和邮票/邮戳剪影）
        backPoses.forEach { pose ->
            RackFacePrismLayer(
                pose = pose,
                memories = memories,
                tierCount = tierCount,
                faceWidthDp = faceWidthDp,
                cardFaceWidthDp = cardFaceWidthDp,
                cardWidthDp = cardWidthDp,
                cardHeightDp = cardHeightDp,
                colGapDp = colGapDp,
                tierGapDp = tierGapDp,
                visibleHeightDp = visibleThreeTierHeightDp,
                rackTopOffsetDp = rackTopOffsetDp,
                scrollOffsetPx = scrollOffsetPx,
                maxScrollPx = maxScrollPx,
                prismRadiusPx = prismRadiusPx,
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

        // 4. 中央竖直磨砂拉丝铬钢主轴（从顶雾一直向下贯通至屏幕底缘，绝不半途截断）
        Image(
            painter = painterResource(id = R.drawable.pbr_rack_center_pole),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .width(20.dp)
                .fillMaxHeight(),
        )

        // 5. 底部 3D 旋转镀铬底框【前半侧】（严格压在中央主轴前方，坐实真实 3D 物理遮挡关系）
        RackWireBaseSegmentLayer(
            segments = frontBaseSegments,
            modifier = Modifier.fillMaxSize(),
        )

        // 6. 前侧镀铬角立柱（底部严格锚定焊接至底框前半侧对应顶点，360° 零悬空零断开）
        RackCornerChromeRods(
            corners = frontCornerRods,
            rodTopYPx = rodTopYPx,
            modifier = Modifier.fillMaxSize(),
        )

        // 7. 左右侧面与最前正面（严格按 zDepth 从远到近叠绘，左右 3D 托篮与侧插明信片对称外探）
        frontAndSidePoses.forEach { pose ->
            RackFacePrismLayer(
                pose = pose,
                memories = memories,
                tierCount = tierCount,
                faceWidthDp = faceWidthDp,
                cardFaceWidthDp = cardFaceWidthDp,
                cardWidthDp = cardWidthDp,
                cardHeightDp = cardHeightDp,
                colGapDp = colGapDp,
                tierGapDp = tierGapDp,
                visibleHeightDp = visibleThreeTierHeightDp,
                rackTopOffsetDp = rackTopOffsetDp,
                scrollOffsetPx = scrollOffsetPx,
                maxScrollPx = maxScrollPx,
                prismRadiusPx = prismRadiusPx,
                cameraDistanceZPx = cameraDistanceZPx,
                frontNormScale = frontNormScale,
                pulledOutRecordId = pulledOutRecordId,
                developingRecordId = developingRecordId,
                developingPhotoIds = developingPhotoIds,
                developProgressForId = developProgressForId,
                timeSecondsProvider = timeSecondsProvider,
                enablePixelDevelop = enablePixelDevelop,
                interactive = interactive && pose.zDepth > 0.55f,
                onSelectPostcard = onSelectPostcard,
            )
        }
    }
}

/**
 * 底部 3D 旋转方形镀铬底框单层线段渲染器（纯 Box + graphicsLayer，零 Canvas）：
 * 按 Painter's Algorithm 分两次调用——后半层在中央主轴之后，前半层在中央主轴之前。
 */
@Composable
private fun RackWireBaseSegmentLayer(
    segments: List<RackBaseEdgeSegment>,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier,
    ) {
        segments.forEach { seg ->
            val dx = seg.x1 - seg.x0
            val dy = seg.y1 - seg.y0
            val lengthPx = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (lengthPx > 0.5f) {
                val angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                val midX = (seg.x0 + seg.x1) * 0.5f
                val midY = (seg.y0 + seg.y1) * 0.5f
                val strokeDp = if (seg.isCrossStrut) 2.4.dp else 3.2.dp
                val strokePx = with(density) { strokeDp.toPx() }
                // 端点延展半个管径并采用圆角胶囊形，使四角焊接处圆润无接缝
                val boxWidthDp = with(density) { (lengthPx + strokePx).toDp() }
                val segAlpha = if (seg.isFrontOfPole) 0.94f else 0.78f
                Box(
                    modifier = Modifier
                        .width(boxWidthDp)
                        .height(strokeDp)
                        .graphicsLayer {
                            translationX = midX
                            translationY = midY - strokePx * 0.5f
                            rotationZ = angleDeg
                            alpha = segAlpha
                        }
                        .clip(RoundedCornerShape(50))
                        .background(PostcardRack3DMetrics.CHROME_BASE_TUBE_BRUSH),
                )
            }
        }
    }
}

/**
 * 正方形棱柱垂直镀铬圆柱立柱层：每根立柱底端严格延伸至 `corner.baseScreenY`，
 * 与 3D 旋转方形底框四个顶点精准焊接，360° 任意角度零悬空、零断开。
 */
@Composable
private fun RackCornerChromeRods(
    corners: List<RackCornerProjection>,
    rodTopYPx: Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val weldOverlapPx = with(density) { 1.4.dp.toPx() }
    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier,
    ) {
        corners.forEach { corner ->
            val rodHeightPx = (corner.baseScreenY - rodTopYPx + weldOverlapPx).coerceAtLeast(0f)
            val rodHeightDp = with(density) { rodHeightPx.toDp() }
            Box(
                modifier = Modifier
                    .width(3.2.dp)
                    .height(rodHeightDp)
                    .graphicsLayer {
                        translationX = corner.screenX
                        translationY = rodTopYPx
                        alpha = corner.depthAlpha
                    }
                    .clip(RoundedCornerShape(bottomStart = 1.6.dp, bottomEnd = 1.6.dp))
                    .background(PostcardRack3DMetrics.CHROME_ROD_BRUSH),
            )
        }
    }
}

/**
 * 3D 棱柱单个面的完整明信片网格与镀铬 U 形立体托篮插槽层。
 */
@Composable
private fun RackFacePrismLayer(
    pose: RackSideRenderPose,
    memories: List<MemoryRecord>,
    tierCount: Int,
    faceWidthDp: Dp,
    cardFaceWidthDp: Dp,
    cardWidthDp: Dp,
    cardHeightDp: Dp,
    colGapDp: Dp,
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
    // 中心一点透视补偿 + 侧翼 3D U 形镀铬托篮向外微扩 9dp，静态正面构图清晰露出工业雕塑感侧翼
    val sideProtrudeFactor = 1f + 0.12f * abs(pose.horizontalSin)
    val sideOutwardExtraPx = with(density) { PostcardRackContract.SIDE_BASKET_OUTWARD_EXTRA_DP.dp.toPx() } * pose.horizontalSin
    val tx = prismRadiusPx * pose.horizontalSin * perspScale * sideProtrudeFactor + sideOutwardExtraPx
    // 透视垂直微偏移（正面略低、背面略高，还原略俯视的真实立体纵深感）
    val tyPerspective = (1f - pose.zDepth) * with(density) { (-7).dp.toPx() }
    val faceAlpha = if (pose.isBackFacing) {
        (0.64f + 0.16f * (1f + pose.zDepth)).coerceIn(0.58f, 0.80f)
    } else {
        (0.86f + 0.14f * pose.zDepth).coerceIn(0.84f, 1f)
    }

    val rawRelRad = Math.toRadians(pose.relativeYawDeg.toDouble())
    val perspectiveYawCorrection = 16f * sin(rawRelRad).toFloat()
    val visualRotationY = if (pose.isBackFacing) {
        PostcardRackContract.normalizeAngleSigned(pose.relativeYawDeg + 180f)
    } else {
        pose.relativeYawDeg - perspectiveYawCorrection
    }

    // 仅渲染当前视口附近的层（含上下各 1 层缓冲），保障百张以上藏品 60fps 丝滑滚动
    val tierStepPx = with(density) { (cardHeightDp + tierGapDp).toPx() }
    val firstVisibleTier = if (tierStepPx > 1f) {
        (scrollOffsetPx / tierStepPx).toInt().coerceAtLeast(0)
    } else {
        0
    }
    val renderStartTier = (firstVisibleTier - 1).coerceAtLeast(0)
    val renderEndTier = (firstVisibleTier + PostcardRackContract.DEFAULT_TIERS + 1).coerceAtMost(tierCount - 1)

    // 严格对齐 3 层可视窗口；>24 张上下滚动时顶部与底部两端均施加精确 20dp BlendMode.DstIn 边缘羽化遮罩
    val hasVerticalOverflow = tierCount > PostcardRackContract.DEFAULT_TIERS
    val needTopFeather = hasVerticalOverflow && scrollOffsetPx > 0.5f
    val needBottomFeather = hasVerticalOverflow && scrollOffsetPx < (maxScrollPx - 0.5f).coerceAtLeast(0f)
    val viewportHeightDp = visibleHeightDp + 10.dp
    val featherHeightPx = with(density) { PostcardRackContract.SCROLL_EDGE_FEATHER_DP.dp.toPx() }

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier
            .padding(top = rackTopOffsetDp)
            .width(faceWidthDp + 38.dp)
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
                        val featherFrac = (featherHeightPx / size.height.coerceAtLeast(1f)).coerceIn(0.02f, 0.25f)
                        val topStop = if (needTopFeather) featherFrac else 0.0f
                        val bottomStop = if (needBottomFeather) (1f - featherFrac) else 1.0f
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
                .width(faceWidthDp + 38.dp)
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
                        .width(cardFaceWidthDp),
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
 * 单个明信片槽位：实体窄纸边明信片（或背面 kraft 卡纸 / 空槽）+ 前景镀铬 U 形立体托篮网框。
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
    val pocketHeightDp = cardHeightDp * 0.36f

    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = Modifier
            .width(cardWidthDp)
            .height(cardHeightDp + 6.dp),
    ) {
        // 1. 槽位内明信片实体（空槽或被抽出时完全镂空，零 + 号、零丑占位图标）
        if (record != null) {
            if (isBackFacing) {
                // 背面视角：透过前排缝隙隐约可见柔和暗化的明信片背面与邮票/邮戳剪影
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .width(cardWidthDp)
                        .height(cardHeightDp)
                        .clip(cardShape)
                        .background(Color(0xFFCBB497)),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.pbr_postcard_kraft_back),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = 0.92f },
                    )
                    // 柔和邮票与邮戳剪影
                    Image(
                        painter = painterResource(id = R.drawable.pbr_postcard_stamp_frame),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 8.dp, end = 6.dp)
                            .width(cardWidthDp * 0.46f)
                            .graphicsLayer { alpha = 0.50f },
                    )
                    // 背面纵深柔和暗化层
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF4D3E2E).copy(alpha = 0.22f)),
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

                // 正面与侧面实体明信片：4dp 暖白窄纸边 #EDE4D5 + 1.5dp 裁纸切角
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
                            elevation = if (isSideEdge) 3.dp else 6.dp,
                            shape = cardShape,
                            ambientColor = Color(0xFF4A3623).copy(alpha = 0.28f),
                            spotColor = Color(0xFF3E2D1D).copy(alpha = 0.36f),
                        )
                        .clip(cardShape)
                        .background(PostcardRack3DMetrics.POSTCARD_PAPER_BORDER)
                        .padding(4.dp)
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

        // 2. 前景镀铬金属 U 形立体托篮网框（3~3.5px 管状三段高光渐变 + 立体弯折转角包裹明信片底角）
        Image(
            painter = painterResource(id = R.drawable.pbr_rack_wire_pocket),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .width(cardWidthDp + if (isSideEdge) 20.dp else 16.dp)
                .height(pocketHeightDp)
                .offset(y = 3.dp)
                .graphicsLayer {
                    alpha = if (isBackFacing) 0.62f else 0.98f
                },
        )
    }
}
