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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import kotlin.math.cos
import kotlin.math.sin

/**
 * 3D 四面旋转镀铬金属明信片架渲染参数与布局度量（供首页与详情页 1:1 共用）。
 */
internal object PostcardRack3DMetrics {
    /** 复刻 `docs/书架.mp4` 微微偏左的立体陈列视角，使左右侧面在静止态也清晰呈现透视层次。 */
    const val SHOWCASE_BASE_YAW_OFFSET_DEG: Float = -9.5f

    /** 暖白微米色实体明信片窄边框色（#EDE4D5）。 */
    val POSTCARD_PAPER_BORDER: Color = Color(0xFFEDE4D5)

    /** 显影期暖米纸底色（#E5D8C3）。 */
    val DEVELOP_WARM_PAPER_BASE: Color = Color(0xFFE5D8C3)

    /** 镀铬金属立杆与底框高光/暗影渐变。 */
    val CHROME_ROD_BRUSH: Brush = Brush.horizontalGradient(
        0.0f to Color(0xFF8C847B),
        0.35f to Color(0xFFF3EFE9),
        0.68f to Color(0xFFA7A098),
        1.0f to Color(0xFF706860),
    )

    val CHROME_WIRE_COLOR: Color = Color(0xFFC8C2BA)
    val CHROME_WIRE_HIGHLIGHT: Color = Color(0xFFF5F1EB)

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
 * - 照片数 > 24 张时支持流畅上下滚动，且中央钢柱与四角镀铬竖杆保持连贯贯通；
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

        // 严格复刻 docs/书架.mp4 比例：正面双列约占屏宽 56%，留出两侧真 3D 透视侧面空间
        val faceWidthDp: Dp = (stageW * 0.56f).coerceIn(196.dp, 268.dp)
        val colGapDp: Dp = 10.dp
        val cardWidthDp: Dp = (faceWidthDp - colGapDp) / 2f
        val cardHeightDp: Dp = cardWidthDp / PostcardRackContract.POSTCARD_ASPECT_RATIO
        val tierGapDp: Dp = 20.dp
        val tierStepDp: Dp = cardHeightDp + tierGapDp
        val visibleThreeTierHeightDp: Dp = cardHeightDp * 3 + tierGapDp * 2

        // 让 3 层主体在视口内舒适居中偏上，底部自然留出镀铬方底空间
        val rackTopOffsetDp: Dp = ((stageH - visibleThreeTierHeightDp - 48.dp) * 0.42f).coerceAtLeast(10.dp)
        val tierStepPx = with(density) { tierStepDp.toPx() }
        onTierStepPxMeasured(tierStepPx)

        val faceWidthPx = with(density) { faceWidthDp.toPx() }
        // 正方形棱柱中心到面中心的径向距离
        val prismRadiusPx = faceWidthPx * 0.51f
        // 透视相机距离（保证正面自然微大、侧面清晰缩窄、背面柔和缩小）
        val cameraDistanceZPx = prismRadiusPx * 4.7f
        val frontNormScale = (cameraDistanceZPx - prismRadiusPx) / cameraDistanceZPx

        val effectiveYawDeg = rackYawDegrees + PostcardRack3DMetrics.SHOWCASE_BASE_YAW_OFFSET_DEG
        val sortedPoses = PostcardRackContract.computeSortedSideRenderPoses(effectiveYawDeg)
        val backPoses = sortedPoses.filter { it.zDepth < 0f }
        val frontAndSidePoses = sortedPoses.filter { it.zDepth >= 0f }

        // 1. 底部同步 3D 旋转的镀铬线框方底（纯 Box 3D 透视，零 Canvas）
        val baseYDp = rackTopOffsetDp + visibleThreeTierHeightDp + 10.dp
        RackRotatingWireBase(
            faceWidthDp = faceWidthDp,
            effectiveYawDeg = effectiveYawDeg,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = baseYDp),
        )

        // 2. 背面槽位层（位于中央钢柱之后，透过镂空线架可见柔和暗化的明信片背面与邮票剪影）
        backPoses.forEach { pose ->
            RackFacePrismLayer(
                pose = pose,
                memories = memories,
                tierCount = tierCount,
                faceWidthDp = faceWidthDp,
                cardWidthDp = cardWidthDp,
                cardHeightDp = cardHeightDp,
                colGapDp = colGapDp,
                tierGapDp = tierGapDp,
                visibleHeightDp = visibleThreeTierHeightDp,
                rackTopOffsetDp = rackTopOffsetDp,
                scrollOffsetPx = scrollOffsetPx,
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

        // 3. 中央竖直拉丝铬钢圆柱立杆（贯通整个舞台上下，滚动时始终连贯不中断）
        Image(
            painter = painterResource(id = R.drawable.pbr_rack_center_pole),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .width(18.dp)
                .fillMaxHeight(),
        )

        // 4. 四角贯通镀铬竖杆（45° / 135° / 225° / 315°，随 3D 棱柱同步旋转透视）
        RackCornerChromeRods(
            effectiveYawDeg = effectiveYawDeg,
            prismRadiusPx = prismRadiusPx,
            cameraDistanceZPx = cameraDistanceZPx,
            frontNormScale = frontNormScale,
            topOffsetDp = (rackTopOffsetDp - 24.dp).coerceAtLeast(0.dp),
            rodHeightDp = visibleThreeTierHeightDp + 58.dp,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        // 5. 左右侧面与最前正面（严格按 zDepth 从远到近叠绘，保证正面压在侧面之上）
        frontAndSidePoses.forEach { pose ->
            RackFacePrismLayer(
                pose = pose,
                memories = memories,
                tierCount = tierCount,
                faceWidthDp = faceWidthDp,
                cardWidthDp = cardWidthDp,
                cardHeightDp = cardHeightDp,
                colGapDp = colGapDp,
                tierGapDp = tierGapDp,
                visibleHeightDp = visibleThreeTierHeightDp,
                rackTopOffsetDp = rackTopOffsetDp,
                scrollOffsetPx = scrollOffsetPx,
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
 * 底部随架体同步 3D 旋转的镀铬金属线框方底（纯 Box + border，零 Canvas）。
 */
@Composable
private fun RackRotatingWireBase(
    faceWidthDp: Dp,
    effectiveYawDeg: Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val baseSizeDp = faceWidthDp * 0.94f
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(baseSizeDp)
            .graphicsLayer {
                rotationX = 74f
                rotationZ = -effectiveYawDeg
                cameraDistance = 16f * density.density
                alpha = 0.78f
            },
    ) {
        // 外方形镀铬底框
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(width = 2.dp, color = PostcardRack3DMetrics.CHROME_WIRE_COLOR),
        )
        // 十字支撑金属横/纵拉丝
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.5.dp)
                .background(PostcardRack3DMetrics.CHROME_WIRE_COLOR.copy(alpha = 0.72f)),
        )
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(1.5.dp)
                .background(PostcardRack3DMetrics.CHROME_WIRE_COLOR.copy(alpha = 0.72f)),
        )
    }
}

/**
 * 正方形棱柱 4 条四角贯通镀铬金属竖杆（随 `rackYawDegrees` 精确投影）。
 */
@Composable
private fun RackCornerChromeRods(
    effectiveYawDeg: Float,
    prismRadiusPx: Float,
    cameraDistanceZPx: Float,
    frontNormScale: Float,
    topOffsetDp: Dp,
    rodHeightDp: Dp,
    modifier: Modifier = Modifier,
) {
    val cornerRadiusPx = prismRadiusPx * 1.4142f
    val cornerAngles = listOf(45f, 135f, 225f, 315f)
    val sortedCorners = cornerAngles.map { baseAngle ->
        val rel = PostcardRackContract.normalizeAngleSigned(baseAngle - effectiveYawDeg)
        val rad = Math.toRadians(rel.toDouble())
        Triple(sin(rad).toFloat(), cos(rad).toFloat(), rel)
    }.sortedBy { it.second }

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = topOffsetDp)
            .height(rodHeightDp),
    ) {
        sortedCorners.forEach { (sinA, cosA, _) ->
            val z3d = cornerRadiusPx * cosA
            val perspScale = (cameraDistanceZPx / (cameraDistanceZPx - z3d)) * frontNormScale
            val tx = cornerRadiusPx * sinA * perspScale
            val rodAlpha = (0.42f + 0.48f * ((cosA + 1f) * 0.5f)).coerceIn(0.36f, 0.92f)
            Box(
                modifier = Modifier
                    .width(2.4.dp)
                    .fillMaxHeight()
                    .graphicsLayer {
                        translationX = tx
                        scaleY = perspScale.coerceIn(0.76f, 1.04f)
                        alpha = rodAlpha
                    }
                    .background(PostcardRack3DMetrics.CHROME_ROD_BRUSH),
            )
        }
    }
}

/**
 * 3D 棱柱单个面的完整明信片网格与镀铬丝网插槽层。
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
    tierGapDp: Dp,
    visibleHeightDp: Dp,
    rackTopOffsetDp: Dp,
    scrollOffsetPx: Float,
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
    val tx = prismRadiusPx * pose.horizontalSin * perspScale
    // 透视垂直微偏移（正面略低、背面略高，还原略俯视的真实立体纵深感）
    val tyPerspective = (1f - pose.zDepth) * with(density) { (-7).dp.toPx() }
    val faceAlpha = if (pose.isBackFacing) {
        (0.56f + 0.16f * (1f + pose.zDepth)).coerceIn(0.50f, 0.74f)
    } else {
        (0.84f + 0.16f * pose.zDepth).coerceIn(0.82f, 1f)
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

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier
            .padding(top = rackTopOffsetDp)
            .width(faceWidthDp + 16.dp)
            .height(visibleHeightDp + 28.dp)
            .graphicsLayer {
                translationX = tx
                translationY = tyPerspective
                scaleX = perspScale
                scaleY = perspScale
                // 当处于背面（|relativeYawDeg| > 90°）时减去 180° 避免镜像文字翻转
                rotationY = if (pose.isBackFacing) {
                    PostcardRackContract.normalizeAngleSigned(pose.relativeYawDeg + 180f)
                } else {
                    pose.relativeYawDeg
                }
                cameraDistance = 14f * density.density
                alpha = faceAlpha
                clip = false
            }
            .clipToBounds(),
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
                        .width(faceWidthDp),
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
 * 单个明信片槽位：实体窄纸边明信片（或背面 kraft 卡纸 / 空槽）+ 前景镀铬双横丝金属网框。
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

    val cardShape = RoundedCornerShape(2.dp)
    val pocketHeightDp = cardHeightDp * 0.34f

    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = Modifier
            .width(cardWidthDp)
            .height(cardHeightDp + 6.dp),
    ) {
        // 1. 槽位内明信片实体（空槽或被抽出时完全镂空，零 + 号、零丑占位图标）
        if (record != null) {
            if (isBackFacing) {
                // 背面视角：透过线架可见柔和暗化的明信片背面与淡淡邮票邮戳剪影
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
                            .graphicsLayer { alpha = 0.90f },
                    )
                    // 淡淡邮票邮戳剪影
                    Image(
                        painter = painterResource(id = R.drawable.pbr_postcard_stamp_frame),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 8.dp, end = 6.dp)
                            .width(cardWidthDp * 0.44f)
                            .graphicsLayer { alpha = 0.42f },
                    )
                    // 背面纵深柔和暗化层
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF4D3E2E).copy(alpha = 0.24f)),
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

                // 正面与侧面实体明信片：4dp 暖白窄纸边 #EDE4D5 + 2dp 裁纸微圆角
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

        // 2. 前景镀铬金属双横丝明信片插槽网框（稳稳托住每张明信片下缘，空槽同样保留精致线框）
        Image(
            painter = painterResource(id = R.drawable.pbr_rack_wire_pocket),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .width(cardWidthDp + 10.dp)
                .height(pocketHeightDp)
                .offset(y = 2.dp)
                .graphicsLayer {
                    alpha = if (isBackFacing) 0.58f else 0.96f
                },
        )
    }
}
