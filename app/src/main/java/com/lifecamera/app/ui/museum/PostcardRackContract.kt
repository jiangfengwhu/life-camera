package com.lifecamera.app.ui.museum

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import com.lifecamera.app.data.MemoryRecord
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 明信片在四面棱柱架上的精确槽位坐标。
 */
data class PostcardSlotLocation(
    val sideIndex: Int,
    val tierIndex: Int,
    val columnIndex: Int,
)

/**
 * 3D 四面旋转明信片架单面逐帧渲染姿态（供 Painter's Algorithm 深度排序使用）。
 */
data class RackSideRenderPose(
    val sideIndex: Int,
    /** 相对正前方观察方向的带符号偏航角（度），范围 (-180, 180]。 */
    val relativeYawDeg: Float,
    /** Z 轴深度（cos θ），+1 为正前方最近，-1 为正后方最远。 */
    val zDepth: Float,
    /** 水平投影偏移系数（sin θ），正值偏右、负值偏左。 */
    val horizontalSin: Float,
    /** 是否处于背向（|relativeYawDeg| > 90°），背面透过线架显示暗化明信片卡纸背面。 */
    val isBackFacing: Boolean,
)

/**
 * 正方形棱柱 4 根垂直镀铬角立柱与底框四角的统一 3D 透视投影顶点。
 * 立柱底部与旋转方形底框顶点共享同一 (screenX, baseScreenY)，确保 360° 旋转严丝合缝焊接落地。
 */
data class RackCornerProjection(
    val cornerIndex: Int,
    /** 相对架体中心轴的水平屏幕偏移（px）。 */
    val screenX: Float,
    /** 该顶点在方形底框平面上的垂直屏幕坐标（px）。 */
    val baseScreenY: Float,
    /** 顶点深度 z3d（正值位于中央钢柱前方，负值位于中央钢柱后方）。 */
    val zDepth: Float,
    /** 透视缩放系数。 */
    val perspScale: Float,
    /** 按前后景深计算的光照透明度。 */
    val depthAlpha: Float,
)

/**
 * 底部 3D 旋转方形镀铬底框与十字拉杆的单条线段投影（按 midZ 严格拆分为后半层与前半层）。
 */
data class RackBaseEdgeSegment(
    val segmentIndex: Int,
    val x0: Float,
    val y0: Float,
    val x1: Float,
    val y1: Float,
    /** 线段中点深度（< 0 绘制于中央钢柱后方，>= 0 绘制于中央钢柱前方）。 */
    val midZ: Float,
    val isCrossStrut: Boolean,
) {
    val isFrontOfPole: Boolean get() = midZ >= 0f
}

/**
 * 3D 四面旋转镀铬金属明信片架核心几何、槽位映射与状态文案契约（纯 Kotlin，支持 JVM 单测）。
 *
 * 严格对标 `docs/书架.mp4`：
 * - 围绕中央拉丝铬钢圆柱呈正方形棱柱的 4 个面（0° / 90° / 180° / 270°）；
 * - 每面默认 3 层 × 2 列 = 6 格，4 面合计 24 格；
 * - 超过 24 张时按每层跨 4 面共 8 张自动扩展层数：`tierCount = max(3, ceil(count / 8.0))`，支持上下流畅滚动。
 */
object PostcardRackContract {
    const val SIDES: Int = 4
    const val COLUMNS_PER_SIDE: Int = 2
    const val DEFAULT_TIERS: Int = 3
    const val DEFAULT_SLOTS_PER_SIDE: Int = DEFAULT_TIERS * COLUMNS_PER_SIDE // 6
    const val SLOTS_PER_TIER_ALL_SIDES: Int = SIDES * COLUMNS_PER_SIDE // 8
    const val DEFAULT_CAPACITY: Int = SIDES * DEFAULT_SLOTS_PER_SIDE // 24

    /** 严格复刻 `docs/书架.mp4` 的实体明信片宽高比（宽 / 高 ≈ 0.69）。 */
    const val POSTCARD_ASPECT_RATIO: Float = 0.69f

    /** 前排卡片横向微缩系数（微缩 5.5%，在卡片外侧边缘与左右角立柱之间留出 6~8dp 精致呼吸缝）。 */
    const val CARD_WIDTH_SHRINK_FACTOR: Float = 0.945f

    /** 每层左右外探 3D U 形镀铬托篮与侧插明信片的额外横向外扩距离（dp，蓝本级工业雕塑感）。 */
    const val SIDE_BASKET_OUTWARD_EXTRA_DP: Float = 9f

    /** 照片 > 24 张上下滚动时 3 层可视窗口上下两端的柔和边缘羽化高度（dp）。 */
    const val SCROLL_EDGE_FEATHER_DP: Float = 20f

    /** 底部旋转方形金属底框的俯视透视倾斜正弦值（对应俯视角约 18° / rotationX = 72°）。 */
    const val BASE_TILT_SIN: Float = 0.309f

    /** 批量导入时各明信片槽位原地像素针瀑布显影的错峰间隔（毫秒）。 */
    const val BATCH_DEVELOP_STAGGER_MS: Long = 65L

    /** 旋转惯性甩动后磁吸至最近 90° 面的速度预测时间窗（秒）。 */
    private const val FLING_PROJECTION_SEC: Float = 0.14f

    /**
     * 计算明信片架总层数：最少 3 层（24 格），超过 24 张时每 8 张递增 1 层。
     */
    fun computeTierCount(totalPhotos: Int): Int {
        if (totalPhotos <= DEFAULT_CAPACITY) return DEFAULT_TIERS
        return max(DEFAULT_TIERS, ceil(totalPhotos.toDouble() / SLOTS_PER_TIER_ALL_SIDES.toDouble()).toInt())
    }

    /**
     * 将照片在列表中的索引映射为四面架上的精确 `(sideIndex, tierIndex, columnIndex)`：
     * - 前 24 张按面优先排布（索引 0..5 落入第 1 面的 3×2 格，保证少量照片时正面即饱满美观）；
     * - 第 25 张起按层跨 4 面依次排布（每层 8 格），与 `computeTierCount` 严格双射一一对应。
     */
    fun slotLocationForPhotoIndex(photoIndex: Int): PostcardSlotLocation {
        val safeIdx = photoIndex.coerceAtLeast(0)
        return if (safeIdx < DEFAULT_CAPACITY) {
            val side = safeIdx / DEFAULT_SLOTS_PER_SIDE
            val withinSide = safeIdx % DEFAULT_SLOTS_PER_SIDE
            PostcardSlotLocation(
                sideIndex = side,
                tierIndex = withinSide / COLUMNS_PER_SIDE,
                columnIndex = withinSide % COLUMNS_PER_SIDE,
            )
        } else {
            val extra = safeIdx - DEFAULT_CAPACITY
            val tier = DEFAULT_TIERS + extra / SLOTS_PER_TIER_ALL_SIDES
            val withinTier = extra % SLOTS_PER_TIER_ALL_SIDES
            PostcardSlotLocation(
                sideIndex = withinTier / COLUMNS_PER_SIDE,
                tierIndex = tier,
                columnIndex = withinTier % COLUMNS_PER_SIDE,
            )
        }
    }

    /**
     * 反向映射：将 `(sideIndex, tierIndex, columnIndex)` 还原为照片索引。
     */
    fun photoIndexForSlot(sideIndex: Int, tierIndex: Int, columnIndex: Int): Int {
        val s = ((sideIndex % SIDES) + SIDES) % SIDES
        val c = columnIndex.coerceIn(0, COLUMNS_PER_SIDE - 1)
        val t = tierIndex.coerceAtLeast(0)
        return if (t < DEFAULT_TIERS) {
            s * DEFAULT_SLOTS_PER_SIDE + t * COLUMNS_PER_SIDE + c
        } else {
            DEFAULT_CAPACITY + (t - DEFAULT_TIERS) * SLOTS_PER_TIER_ALL_SIDES + s * COLUMNS_PER_SIDE + c
        }
    }

    /**
     * 查找指定照片 ID 所在的槽位；若未找到返回 null。
     */
    fun findSlotForRecordId(memories: List<MemoryRecord>, recordId: String?): PostcardSlotLocation? {
        if (recordId.isNullOrBlank()) return null
        val idx = memories.indexOfFirst { it.id == recordId }
        if (idx < 0) return null
        return slotLocationForPhotoIndex(idx)
    }

    /**
     * 将任意角度归一化至 (-180°, 180°]。
     */
    fun normalizeAngleSigned(degrees: Float): Float {
        var angle = degrees % 360f
        if (angle <= -180f) angle += 360f
        if (angle > 180f) angle -= 360f
        return angle
    }

    /**
     * 根据当前偏航角计算面向正前方的面序号（0..3）。
     */
    fun computeFrontSideIndex(rackYawDegrees: Float): Int {
        val snappedQuarter = (rackYawDegrees / 90f).roundToInt()
        return ((snappedQuarter % SIDES) + SIDES) % SIDES
    }

    /**
     * 计算松手后的 90° 磁吸目标角度（保留多圈连续偏航值，避免跨越 360° 时回弹跳变）。
     */
    fun computeSnapTargetYawDegrees(
        currentYawDegrees: Float,
        velocityDegPerSec: Float = 0f,
    ): Float {
        val projected = currentYawDegrees + velocityDegPerSec * FLING_PROJECTION_SEC
        return (projected / 90f).roundToInt() * 90f
    }

    /**
     * 计算使指定面朝向正前方的最近偏航角（走最短旋转路径，不绕远路）。
     */
    fun computeNearestYawForSide(currentYawDegrees: Float, targetSideIndex: Int): Float {
        val desiredMod = (((targetSideIndex % SIDES) + SIDES) % SIDES) * 90f
        val delta = normalizeAngleSigned(desiredMod - currentYawDegrees)
        return currentYawDegrees + delta
    }

    /**
     * 按 Painter's Algorithm 计算 4 个面的 3D 渲染姿态并按 Z 深度从远到近排序：
     * 最远背面（zDepth ≈ -1）→ 左右侧面（zDepth ≈ 0）→ 最前正面（zDepth ≈ +1）。
     */
    fun computeSortedSideRenderPoses(rackYawDegrees: Float): List<RackSideRenderPose> {
        return (0 until SIDES).map { side ->
            val relativeYaw = normalizeAngleSigned(side * 90f - rackYawDegrees)
            val rad = Math.toRadians(relativeYaw.toDouble())
            val z = cos(rad).toFloat()
            val xSin = sin(rad).toFloat()
            RackSideRenderPose(
                sideIndex = side,
                relativeYawDeg = relativeYaw,
                zDepth = z,
                horizontalSin = xSin,
                isBackFacing = abs(relativeYaw) > 90f,
            )
        }.sortedBy { it.zDepth }
    }

    /**
     * 计算正方形棱柱 4 个角点（45° / 135° / 225° / 315°）在底框平面上的统一 3D 透视投影坐标。
     * 四根垂直镀铬立柱的底端与旋转底框的四个角点严格共用本结果，确保 360° 无缝焊接落地。
     */
    fun computeCornerProjections(
        effectiveYawDeg: Float,
        prismRadiusPx: Float,
        cameraDistanceZPx: Float,
        frontNormScale: Float,
        baseCenterYPx: Float,
    ): List<RackCornerProjection> {
        val cornerRadiusPx = prismRadiusPx * 1.4142135f
        val cornerAngles = floatArrayOf(45f, 135f, 225f, 315f)
        return cornerAngles.mapIndexed { idx, baseAngle ->
            val rel = normalizeAngleSigned(baseAngle - effectiveYawDeg)
            val rad = Math.toRadians(rel.toDouble())
            val sinA = sin(rad).toFloat()
            val cosA = cos(rad).toFloat()
            val z3d = cornerRadiusPx * cosA
            val perspScale = (cameraDistanceZPx / (cameraDistanceZPx - z3d)) * frontNormScale
            val screenX = cornerRadiusPx * sinA * perspScale
            val baseScreenY = baseCenterYPx + z3d * BASE_TILT_SIN * perspScale
            val depthAlpha = (0.58f + 0.38f * ((cosA + 1f) * 0.5f)).coerceIn(0.55f, 0.96f)
            RackCornerProjection(
                cornerIndex = idx,
                screenX = screenX,
                baseScreenY = baseScreenY,
                zDepth = z3d,
                perspScale = perspScale,
                depthAlpha = depthAlpha,
            )
        }
    }

    /**
     * 根据 4 个角点投影生成底部方形镀铬底框（4 条外边 + 4 条自中央主轴辐射的十字支撑半幅拉杆），
     * 并按中点深度 midZ 从远到近排序，使后半层严格位于中央主轴后方、前半层严格压在中央主轴前方。
     */
    fun computeRotatingBaseSegments(
        corners: List<RackCornerProjection>,
        baseCenterYPx: Float,
    ): List<RackBaseEdgeSegment> {
        if (corners.size != SIDES) return emptyList()
        val ordered = corners.sortedBy { it.cornerIndex }
        val segments = ArrayList<RackBaseEdgeSegment>(8)
        for (i in 0 until SIDES) {
            val c0 = ordered[i]
            val c1 = ordered[(i + 1) % SIDES]
            val edgeMidZ = (c0.zDepth + c1.zDepth) * 0.5f
            segments.add(
                RackBaseEdgeSegment(
                    segmentIndex = i,
                    x0 = c0.screenX,
                    y0 = c0.baseScreenY,
                    x1 = c1.screenX,
                    y1 = c1.baseScreenY,
                    midZ = edgeMidZ,
                    isCrossStrut = false,
                ),
            )
            // 自中央钢柱 (0, baseCenterYPx) 辐射至每条外框边中点的十字承重拉杆
            val midX = (c0.screenX + c1.screenX) * 0.5f
            val midY = (c0.baseScreenY + c1.baseScreenY) * 0.5f
            segments.add(
                RackBaseEdgeSegment(
                    segmentIndex = SIDES + i,
                    x0 = 0f,
                    y0 = baseCenterYPx,
                    x1 = midX,
                    y1 = midY,
                    midZ = edgeMidZ * 0.5f,
                    isCrossStrut = true,
                ),
            )
        }
        return segments.sortedBy { it.midZ }
    }

    /**
     * 格式化首页主标题正下方的状态胶囊文案：
     * - 默认精简显示 `{N} 张明信片 · 第 {side} / 4 面`；
     * - 仅当照片 > 24 张且当前滚动离开第 1 层或正在滚动时，平滑补充 `· 第 {a}-{b} 层`。
     */
    fun formatGalleryStatusCapsule(
        totalPhotos: Int,
        currentSideZeroBased: Int,
        tierCount: Int = computeTierCount(totalPhotos),
        topVisibleTierOneBased: Int = 1,
        bottomVisibleTierOneBased: Int = DEFAULT_TIERS,
        isScrolling: Boolean = false,
    ): String {
        val sideOneBased = (((currentSideZeroBased % SIDES) + SIDES) % SIDES) + 1
        val base = "$totalPhotos 张明信片 · 第 $sideOneBased / $SIDES 面"
        val shouldShowTiers = tierCount > DEFAULT_TIERS && (topVisibleTierOneBased > 1 || isScrolling)
        return if (shouldShowTiers) {
            val safeTop = topVisibleTierOneBased.coerceIn(1, tierCount)
            val safeBottom = bottomVisibleTierOneBased.coerceIn(safeTop, tierCount)
            "$base · 第 $safeTop-$safeBottom 层"
        } else {
            base
        }
    }

    /**
     * 格式化详情页顶部状态胶囊文案：`{日期} · 正面` / `{日期} · 背面留声`。
     */
    fun formatDetailStatusCapsule(timestampMillis: Long, isFlippedToBack: Boolean): String {
        val dateText = formatChineseShortDate(timestampMillis)
        val faceText = if (isFlippedToBack) "背面留声" else "正面"
        return "$dateText · $faceText"
    }

    /**
     * 格式化中文短日期（如 `2026年12月31日`）。
     */
    fun formatChineseShortDate(timestampMillis: Long): String {
        val safeMillis = if (timestampMillis > 0L) timestampMillis else System.currentTimeMillis()
        val fmt = SimpleDateFormat("yyyy年MM月dd日", Locale.CHINA)
        return fmt.format(Date(safeMillis))
    }

    /**
     * 格式化邮戳英文短日期（如 `31 DEC 2026`）。
     */
    fun formatPostmarkDate(timestampMillis: Long): String {
        val safeMillis = if (timestampMillis > 0L) timestampMillis else System.currentTimeMillis()
        val fmt = SimpleDateFormat("dd MMM yyyy", Locale.US)
        return fmt.format(Date(safeMillis)).uppercase(Locale.US)
    }

    /**
     * 根据滚动像素偏移估算当前视口可见的首尾层号（1-based）。
     */
    fun computeVisibleTierRange(
        scrollOffsetPx: Float,
        tierStepPx: Float,
        tierCount: Int,
    ): Pair<Int, Int> {
        if (tierCount <= DEFAULT_TIERS || tierStepPx <= 1f) {
            return 1 to DEFAULT_TIERS.coerceAtMost(tierCount.coerceAtLeast(1))
        }
        val firstZeroBased = floor((scrollOffsetPx / tierStepPx).toDouble()).toInt()
            .coerceIn(0, (tierCount - DEFAULT_TIERS).coerceAtLeast(0))
        val topOneBased = firstZeroBased + 1
        val bottomOneBased = (firstZeroBased + DEFAULT_TIERS).coerceAtMost(tierCount)
        return topOneBased to bottomOneBased
    }
}

/**
 * 首页与详情页无缝共享的 3D 明信片架状态持有者（零改动 `MainActivity.kt`）：
 * - 记录当前架体旋转角 `rackYawDegrees`、纵向滚动偏移 `rackScrollOffsetPx`；
 * - 记录当前被抽出的明信片 ID `pulledOutRecordId` 与点击槽位在根坐标系中的 `pulledOutSlotRect`，
 *   使详情页背景直接渲染同一角度/滚距的 3D 明信片架（且被抽出槽位真实空出），并实现原位抽卡与丝滑归位。
 */
object PostcardRackSharedState {
    var rackYawDegrees: Float by mutableFloatStateOf(0f)
    var rackScrollOffsetPx: Float by mutableFloatStateOf(0f)
    var pulledOutRecordId: String? by mutableStateOf(null)
    var pulledOutSlotRect: Rect? by mutableStateOf(null)

    fun capturePullOut(recordId: String, slotRect: Rect?) {
        pulledOutRecordId = recordId
        pulledOutSlotRect = slotRect
    }

    fun clearPullOut() {
        pulledOutRecordId = null
        pulledOutSlotRect = null
    }
}
