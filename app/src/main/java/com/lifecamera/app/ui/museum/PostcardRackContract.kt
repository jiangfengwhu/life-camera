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
import kotlin.math.pow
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
 * 3D 书架局部坐标系顶点（+x 朝右侧面、+y 朝下、+z 朝正前方）。
 */
data class RackPoint3D(
    val x: Float,
    val y: Float,
    val z: Float,
)

/**
 * 经统一 3D 透视投影后的屏幕二维点与深度缩放信息。
 */
data class RackProjectedPoint(
    val x: Float,
    val y: Float,
    val zRotated: Float,
    val scale: Float,
)

/**
 * 3D 书架 90° 磁吸归正落位触觉判定结果（纯状态边沿触发 + 冷却防重）。
 */
data class RackSnapSettleEval(
    val isCurrentlySettled: Boolean,
    val shouldTriggerHaptic: Boolean,
    val nextLastHapticUptimeMs: Long,
)

/**
 * 3D 书架纵向翻层棘轮触觉判定结果（按整数层索引变化触发 + 冷却防重）。
 */
data class RackTierRatchetEval(
    val currentTierIndex: Int,
    val shouldTriggerHaptic: Boolean,
    val nextLastHapticUptimeMs: Long,
)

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

    /** 批量导入时各明信片槽位原地像素针瀑布显影的错峰间隔（毫秒）。 */
    const val BATCH_DEVELOP_STAGGER_MS: Long = 65L

    /** 旋转惯性甩动最大初角速度上限（度/秒），允许大力横甩自然滑过 1~2 个展面。 */
    const val FLING_MAX_VEL_DEG_PER_SEC: Float = 920f

    /** 旋转惯性甩动后磁吸至最近 90° 面的速度预测时间窗（秒）。 */
    const val FLING_PROJECTION_SEC: Float = 0.22f

    /** 3D 书架旋转松手后 90° 磁吸归正落位判定容差（度）。 */
    const val RACK_SNAP_SETTLE_TOLERANCE_DEG: Float = 1.5f

    /** 3D 书架 90° 磁吸归正落位微震防重冷却窗口（毫秒，防止弹簧微小过冲回弹双震）。 */
    const val RACK_SNAP_SETTLE_COOLDOWN_MS: Long = 220L

    /** 3D 书架纵向跨层棘轮微震防重冷却窗口（毫秒，防止层界边缘抖动连震）。 */
    const val RACK_TIER_RATCHET_COOLDOWN_MS: Long = 80L

    /** 3 层托篮主立面与明信片严格采用水平一点透视（归零假俯视斜切，根治旋转 45° 时卡片四角斜穿铁丝篮）。 */
    const val RACK_PITCH_TILT_SINE: Float = 0.0f

    /** 仅限底座中心法兰/内圈可选使用的极轻微俯视深度系数，严禁污染 3 层托篮与卡片立面。 */
    const val BASE_ONLY_PITCH_SINE: Float = 0.06f

    /**
     * 对标 `docs/书架.mp4` 实体明信片斜靠镀铬背丝的自然向后仰靠倾角幅值（12.5°，落在 11.5°~13.0° 区间）。
     * 绕底部支点 `TransformOrigin(0.5f, 1.0f)` 施加负向 `rotationX`（`-12.5°`）使顶边真实向架体背丝后仰，
     * 0° 正视呈现清晰肉眼可见的「上窄下宽」4%~6% 梯形收窄，底缘稳妥贴靠前景镀铬挡丝。
     */
    const val SLOT_CARD_REST_TILT_X_DEG: Float = 12.5f

    /** 槽位后仰倾角自适应透视相机距系数（实际 `cameraDistancePx = cardHeightPx * ratio`，已扣除 Compose `density` 乘法），确保 0° 顶边自然收窄 4%~6%。 */
    const val SLOT_CARD_TILT_CAMERA_HEIGHT_RATIO: Float = 4.1f

    /** 350gsm 实体棉纸卡纸侧缘最大挤出深度（dp），在 35° 斜角旋转经 cos(35°) 投影后清晰显现 3.2~4.2dp 三层牛皮纸芯切面。 */
    const val SLOT_CARD_SLAB_DEPTH_DP: Float = 7.6f

    /** 正面 0° 静止视角下 350gsm 厚卡纸右下自然偏移（dp），避开阴影吞没。 */
    const val SLOT_CARD_REST_SLAB_OFFSET_X_DP: Float = 2.0f
    const val SLOT_CARD_REST_SLAB_OFFSET_Y_DP: Float = 1.8f

    /** 正面 0° 与斜角视角下明信片后仰顶缘露出的双棱 350gsm 厚切面高度（2.6dp，落在 2.2~2.8dp 区间）。 */
    const val SLOT_CARD_TOP_BEVEL_DEPTH_DP: Float = 2.6f

    /** 放回架上位置/缩放完全锁定至槽位坐标的进度边界（与交接窗 `0.06f` 对齐，确保末段零双影、零跳变）。 */
    const val PUT_BACK_POSITION_LOCK_PROGRESS: Float = 0.06f

    /** 放回架上两段运动学槽口越丝转折点 `T_APEX = 0.58f`（约对应 `p = 0.455f`）。 */
    const val PUT_BACK_APEX_T: Float = 0.58f

    /** 放回架上前景镀铬挡丝遮挡层开始接入的进度阈值（`p = 0.42` 仍在槽口上方严格为 `0f`，进入 `0.38 -> 0.24` 向下插槽时渐入至 `1f`）。 */
    const val PUT_BACK_FRONT_WIRE_ENTER_PROGRESS: Float = 0.38f

    /** 放回架上前景镀铬挡丝遮挡层达到 100% 实挡的进度阈值。 */
    const val PUT_BACK_FRONT_WIRE_FULL_PROGRESS: Float = 0.24f

    /** 详情右下角留声胶囊在放回初段提前平滑淡出区间（`p: 0.88 -> 0.65`，避免 `p = 0.42` 缩卡拥挤）。 */
    const val PUT_BACK_VOICE_CAPSULE_FADE_START_PROGRESS: Float = 0.88f
    const val PUT_BACK_VOICE_CAPSULE_FADE_END_PROGRESS: Float = 0.65f

    /** 浮卡右上角与底层槽位 100% 同位置同尺寸的留声圆形微标平滑淡入区间（`p: 0.24 -> 0.08`，确保 `p = 0.05 -> 0.00` 零闪现）。 */
    const val PUT_BACK_SLOT_VOICE_BADGE_FADE_IN_START_PROGRESS: Float = 0.24f
    const val PUT_BACK_SLOT_VOICE_BADGE_FADE_IN_END_PROGRESS: Float = 0.08f

    /**
     * 放回架上两段衔接运动学逐帧输出（纯数值，供浮卡、纸芯与悬空阴影 100% 同源驱动）：
     * - 阶段 A（`t ∈ [0, T_APEX]`）：水平位移与缩放通过 `easeOutCubic` 收敛至目标槽位中心与槽位尺寸，垂直位移抬升至槽口上方悬停点 `slotEntryYPx`；
     * - 阶段 B（`t ∈ (T_APEX, 1]`）：保持水平与槽宽锁定，垂直位移从 `slotEntryYPx` 严格单调向下滑入 `startOffsetYPx`；
     * - 阶段 C（`p <= 0.06f`）：严格锁定 `startOffsetXPx / startOffsetYPx / startScale`，零双影交接。
     */
    data class PutBackKinematics(
        val translationXPx: Float,
        val translationYPx: Float,
        val scale: Float,
        val slotEntryYPx: Float,
        val entryClearancePx: Float,
    )

    /**
     * 计算 3D 书架槽位明信片绕底边支点的自然向后仰靠倾角 `rotationX`（度）：
     * - 正面朝外时返回 `-SLOT_CARD_REST_TILT_X_DEG`（Android/Compose 右手系下负 `rotationX` 使顶边向中心主轴/背丝后仰，呈「上窄下宽」）；
     * - 背面朝外时返回镜像 `+SLOT_CARD_REST_TILT_X_DEG`，保证 360° 旋转透视一致无穿模。
     */
    fun computeSlotCardRestRotationX(isBackFacing: Boolean): Float {
        return if (isBackFacing) SLOT_CARD_REST_TILT_X_DEG else -SLOT_CARD_REST_TILT_X_DEG
    }

    /**
     * 计算槽位与详情回架浮卡共用的 `rotationX` 自适应 `cameraDistance`（Compose `graphicsLayer.cameraDistance` 单位）：
     * - Compose 内部会对 `cameraDistance` 乘以 `72f * density`，因此这里严格除以 `72f * safeDensity`，杜绝重复放大导致近正交扁平化；
     * - 当 `cardHeightPx` 变化（槽位小卡 vs 详情大卡）时，顶部透视收窄比 `ratio / (ratio + sin(θ))` 严格恒等（约 0.95，即 5% 上窄下宽收窄），
     *   保证放回交接瞬间透视梯形 100% 像素级重合。
     */
    fun computeSlotCardTiltCameraDistance(
        cardHeightPx: Float,
        density: Float = 1f,
    ): Float {
        if (!cardHeightPx.isFinite() || cardHeightPx <= 1f) return 8.4f
        val safeDensity = if (density.isFinite() && density > 0.1f) density else 1f
        return ((cardHeightPx * SLOT_CARD_TILT_CAMERA_HEIGHT_RATIO) / (72f * safeDensity))
            .coerceIn(4f, 48f)
    }

    /**
     * 计算 3D 书架槽位明信片在偏航角 `relativeYawDeg` 下的真实侧视后仰水平斜切系数 `shearK`（`x' = x + shearK * (H - y)`）：
     * - 根治 Compose 嵌套 `graphicsLayer` 将子层 `rotationX` 压平为 2D 导致 35° 斜视侧边仍竖直平行的缺陷；
     * - 绕底边锚点（`y = H`）施加水平斜切，底边 100% 严丝合缝贴合镀铬水平底丝，顶边沿 `-sin(tilt) * sin(relativeYaw)` 方向向中心主轴自然斜靠；
     * - 预先补偿父层 `rotationY` 的 `cos(relativeYaw)` 横向缩放，使 35° 最终屏幕夹角精准落在 `6° ~ 9°`（实测约 `7.2°`）。
     */
    fun computeSlotCardYawLeanShearK(
        relativeYawDeg: Float,
        tiltDeg: Float = SLOT_CARD_REST_TILT_X_DEG,
    ): Float {
        if (!relativeYawDeg.isFinite() || !tiltDeg.isFinite()) return 0f
        val tiltRad = Math.toRadians(abs(tiltDeg).toDouble())
        val yawRad = Math.toRadians(relativeYawDeg.toDouble())
        val cosTilt = cos(tiltRad).toFloat().coerceAtLeast(0.1f)
        val sinTilt = sin(tiltRad).toFloat()
        val sinYaw = sin(yawRad).toFloat()
        val cosYaw = abs(cos(yawRad).toFloat()).coerceAtLeast(0.45f)
        // 屏幕目标斜率 tan(screenLean) = -sin(tilt) * sin(yaw) / cos(tilt)，除以 cosYaw 补偿父层 rotationY 投影缩短
        return (-sinTilt * sinYaw / (cosTilt * cosYaw)).coerceIn(-0.42f, 0.42f)
    }

    /**
     * 计算 3D 书架槽位明信片在偏航角 `relativeYawDeg` 下最终屏幕侧边相对竖直中轴的后仰夹角（度，正值顶偏右、负值顶偏左）。
     */
    fun computeSlotCardScreenLeanDeg(
        relativeYawDeg: Float,
        tiltDeg: Float = SLOT_CARD_REST_TILT_X_DEG,
    ): Float {
        if (!relativeYawDeg.isFinite() || !tiltDeg.isFinite()) return 0f
        val yawRad = Math.toRadians(relativeYawDeg.toDouble())
        val shearK = computeSlotCardYawLeanShearK(relativeYawDeg, tiltDeg)
        val screenSlope = shearK * abs(cos(yawRad).toFloat())
        return Math.toDegrees(kotlin.math.atan(screenSlope.toDouble())).toFloat()
    }

    /**
     * 计算放回架上三段编排中的「空间位置与缩放收敛进度」（`[0f, 1f]`）：
     * - 在 `p <= PUT_BACK_POSITION_LOCK_PROGRESS (0.06f)` 时严格归零（卡片已 100% 精确落入槽位坐标与尺寸）；
     * - 在 `p ∈ (0.06f, 1.0f]` 间平滑映射至 `(0f, 1f]`，彻底消除 `p <= 0.06f` 交接窗内的双重残影。
     */
    fun computePutBackPositionProgress(progress: Float): Float {
        if (!progress.isFinite()) return 0f
        val p = progress.coerceIn(0f, 1f)
        if (p <= PUT_BACK_POSITION_LOCK_PROGRESS) return 0f
        return ((p - PUT_BACK_POSITION_LOCK_PROGRESS) / (1f - PUT_BACK_POSITION_LOCK_PROGRESS))
            .coerceIn(0f, 1f)
    }

    /**
     * 计算放回架上两段衔接运动学坐标与缩放（强制第 1/2/3 行所有槽位必经槽口上方越丝点，再自上而下单调滑入前挡丝后方）：
     * - `t = 1f - computePutBackPositionProgress(progress) ∈ [0f, 1f]`，`T_APEX = 0.58f`；
     * - 水平 `tx` 与缩放 `scale` 在 `t ∈ [0, T_APEX]` 内经 `easeOutCubic` 收敛至目标槽位中心与槽位尺寸；
     * - 垂直 `ty`：阶段 A 抵达槽口上方 `slotEntryY = startOffsetY - entryClearancePx`（第 3 行低槽位叠加 `extraArcPx` 上扬弧）；
     *   阶段 B（`t ∈ (T_APEX, 1]`）从 `slotEntryY` 经 smoothstep 单调向下滑落至 `startOffsetY`；
     *   阶段 C（`p <= 0.06f`）严格锁定 `startOffsetY`。
     */
    fun computePutBackKinematics(
        progress: Float,
        startOffsetXPx: Float,
        startOffsetYPx: Float,
        startScale: Float,
        slotCardHeightPx: Float,
        density: Float = 1f,
    ): PutBackKinematics {
        val safeDensity = if (density.isFinite() && density > 0.1f) density else 1f
        val safeStartX = if (startOffsetXPx.isFinite()) startOffsetXPx else 0f
        val safeStartY = if (startOffsetYPx.isFinite()) startOffsetYPx else 0f
        val safeScale = if (startScale.isFinite()) startScale.coerceIn(0.20f, 1.0f) else 0.46f
        val safeSlotHeight = if (slotCardHeightPx.isFinite() && slotCardHeightPx > 1f) slotCardHeightPx else 140f * safeDensity
        val minClearancePx = 32f * safeDensity
        val maxClearancePx = 46f * safeDensity
        val entryClearancePx = (safeSlotHeight * 0.28f).coerceIn(minClearancePx, maxClearancePx)
        val slotEntryYPx = safeStartY - entryClearancePx

        val posP = computePutBackPositionProgress(progress)
        val t = (1f - posP).coerceIn(0f, 1f)

        // 水平位移 tx 与缩放 scale 在 t ∈ [0, T_APEX] 内经 easeOutCubic 前置对齐至槽位水平中心与槽宽
        val uAlign = (t / PUT_BACK_APEX_T).coerceIn(0f, 1f)
        val oneMinusU = 1f - uAlign
        val alignEased = 1f - oneMinusU * oneMinusU * oneMinusU
        val tx = safeStartX * alignEased
        val scale = 1f + (safeScale - 1f) * alignEased

        val ty = if (t <= PUT_BACK_APEX_T) {
            // 阶段 A：抬升越丝抵达槽口上方 slotEntryY
            val u = (t / PUT_BACK_APEX_T).coerceIn(0f, 1f)
            val easedU = u * u * (3f - 2f * u)
            val extraArcPx = if (safeStartY > 0f) 16f * safeDensity else 0f
            slotEntryYPx * easedU - extraArcPx * sin(u * Math.PI).toFloat()
        } else {
            // 阶段 B：顺倾角自上而下单调滑入前挡丝后方（t == 1f 即 p <= 0.06f 时严格等于 safeStartY）
            val v = ((t - PUT_BACK_APEX_T) / (1f - PUT_BACK_APEX_T)).coerceIn(0f, 1f)
            val dropEased = v * v * (3f - 2f * v)
            slotEntryYPx + entryClearancePx * dropEased
        }

        return PutBackKinematics(
            translationXPx = tx,
            translationYPx = ty,
            scale = scale,
            slotEntryYPx = slotEntryYPx,
            entryClearancePx = entryClearancePx,
        )
    }

    /**
     * 计算放回/抽出过程中的实时后仰倾角 `rotationX`（度，负值使顶边向后仰靠）：
     * - `p = 1.0f`（详情居中正视）：`0f`（端正平视）；
     * - `p: 0.72 → 0.36` 完成主要后仰倾转，`p <= 0.28f` 完全锁定至 `-SLOT_CARD_REST_TILT_X_DEG`，
     *   与底层书架槽位 100% 重合。
     */
    fun computePutBackTiltRotationX(progress: Float): Float {
        val restTiltX = computeSlotCardRestRotationX(isBackFacing = false)
        if (!progress.isFinite()) return restTiltX
        val p = progress.coerceIn(0f, 1f)
        val raw = ((p - 0.28f) / (0.80f - 0.28f)).coerceIn(0f, 1f)
        val smooth = raw * raw * (3f - 2f * raw)
        return restTiltX * (1f - smooth)
    }

    /**
     * 计算放回/抽出阶段目标槽位前景镀铬挡丝遮挡层透明度（`[0f, 1f]`）：
     * - `p >= 0.38f`（含 `p = 0.42` 仍在槽口上方悬停）：严格返回 `0f`（挡丝在卡片后方，绝不拦腰横穿）；
     * - `p <= 0.24f`（卡片自上而下沿倾角插入前挡丝后方落槽）：返回 `1f`（前景挡丝只压在卡片最下缘前方）；
     * - `0.24f..0.38f` 区间平滑过渡，无闪烁、无穿帮。
     */
    fun computePutBackFrontWireOverlayAlpha(progress: Float): Float {
        if (!progress.isFinite()) return 1f
        val p = progress.coerceIn(0f, 1f)
        if (p >= PUT_BACK_FRONT_WIRE_ENTER_PROGRESS) return 0f
        if (p <= PUT_BACK_FRONT_WIRE_FULL_PROGRESS) return 1f
        val t = (PUT_BACK_FRONT_WIRE_ENTER_PROGRESS - p) /
            (PUT_BACK_FRONT_WIRE_ENTER_PROGRESS - PUT_BACK_FRONT_WIRE_FULL_PROGRESS)
        return (t * t * (3f - 2f * t)).coerceIn(0f, 1f)
    }

    /**
     * 计算放回阶段详情右下角 `0:14` 留声胶囊提前平滑淡出透明度（`p: 0.88 → 0.65` 平滑淡出至 `0f`）：
     * - 非放回态或 `p >= 0.88f` 返回 `1f`；
     * - `p <= 0.65f`（含 `p = 0.42` 缩卡越丝期）返回 `0f`，避免缩卡后胶囊显得拥挤。
     */
    fun computePutBackVoiceCapsuleAlpha(
        progress: Float,
        isReturningToRack: Boolean,
    ): Float {
        if (!isReturningToRack) return 1f
        if (!progress.isFinite()) return 0f
        val p = progress.coerceIn(0f, 1f)
        if (p >= PUT_BACK_VOICE_CAPSULE_FADE_START_PROGRESS) return 1f
        if (p <= PUT_BACK_VOICE_CAPSULE_FADE_END_PROGRESS) return 0f
        val t = (p - PUT_BACK_VOICE_CAPSULE_FADE_END_PROGRESS) /
            (PUT_BACK_VOICE_CAPSULE_FADE_START_PROGRESS - PUT_BACK_VOICE_CAPSULE_FADE_END_PROGRESS)
        return (t * t * (3f - 2f * t)).coerceIn(0f, 1f)
    }

    /**
     * 计算放回末段浮卡右上角圆形留声微标（与底层槽位 100% 同位置同尺寸）的平滑淡入透明度（`p: 0.24 → 0.08`）：
     * - 非放回态或 `p >= 0.24f` 返回 `0f`；
     * - `p <= 0.08f` 返回 `1f`，使 `p = 0.05` 与 `p = 0.00` 交接瞬间像素 100% 一致、零闪现。
     */
    fun computePutBackSlotVoiceBadgeAlpha(
        progress: Float,
        isReturningToRack: Boolean,
    ): Float {
        if (!isReturningToRack) return 0f
        if (!progress.isFinite()) return 1f
        val p = progress.coerceIn(0f, 1f)
        if (p >= PUT_BACK_SLOT_VOICE_BADGE_FADE_IN_START_PROGRESS) return 0f
        if (p <= PUT_BACK_SLOT_VOICE_BADGE_FADE_IN_END_PROGRESS) return 1f
        val t = (PUT_BACK_SLOT_VOICE_BADGE_FADE_IN_START_PROGRESS - p) /
            (PUT_BACK_SLOT_VOICE_BADGE_FADE_IN_START_PROGRESS - PUT_BACK_SLOT_VOICE_BADGE_FADE_IN_END_PROGRESS)
        return (t * t * (3f - 2f * t)).coerceIn(0f, 1f)
    }

    /**
     * 计算放回三段物理轨迹中的「越丝起弧垂直抬升位移」（dp，负值向上，保留兼容既有外部调用）：
     * - `p <= 0.06f` 落槽锁定窗严格归零；
     * - 峰值偏向越丝区间（`p ≈ 0.56f`）。
     */
    fun computePutBackThreeStageArcOffsetDp(progress: Float, peakLiftDp: Float = 22f): Float {
        if (!progress.isFinite() || !peakLiftDp.isFinite() || peakLiftDp <= 0f) return 0f
        val posP = computePutBackPositionProgress(progress)
        if (posP <= 0f || posP >= 1f) return 0f
        val skewed = posP.pow(0.86f)
        val s = sin(skewed * Math.PI).toFloat().coerceAtLeast(0f)
        return -peakLiftDp * s.pow(1.65f)
    }

    /**
     * 3D 旋转架稳定分层 zIndex 区间（彻底避免跨分支销毁重建导致的闪烁）：
     * 背景金属骨架 (0) < 背面明信片 (9..10) < 中央主轴 (20) < 侧面明信片 (30..30.5) <
     * 前半底框与侧托篮 (40) < 正面明信片 (50.5..51) < 前景托篮横丝 (60)。
     */
    const val Z_INDEX_BACK_WIRES: Float = 0f
    const val Z_INDEX_CENTER_POLE: Float = 20f
    const val Z_INDEX_FRONT_BASE_AND_SIDE_WIRES: Float = 40f
    const val Z_INDEX_FRONT_BASKETS: Float = 60f

    /**
     * 计算单面在稳定 `key(sideIndex)` 组合树中的 zIndex，确保严格遵循 Painter's Algorithm 层级关系。
     */
    fun computeFaceZIndex(pose: RackSideRenderPose): Float {
        return when {
            pose.isBackFacing -> 10f + pose.zDepth
            abs(pose.relativeYawDeg) >= 60f -> 30f + pose.zDepth
            else -> 50f + pose.zDepth
        }
    }

    /**
     * 计算单面连续平滑的视觉 Y 轴旋转角：
     * 移除旧版非连续的 `perspectiveYawCorrection`，仅在 ±90° 侧缘处干净切换正反面视觉。
     */
    fun computeVisualRotationY(pose: RackSideRenderPose): Float {
        return if (pose.isBackFacing) {
            normalizeAngleSigned(pose.relativeYawDeg + 180f)
        } else {
            pose.relativeYawDeg
        }
    }

    /**
     * 计算回架微弧垂直位移（dp）：使用 `sin(p * π)^1.8`，在起止两端（p = 0、p = 1）均具备零位移与零斜率，
     * 彻底消除卡片落入架槽时的收尾顿挫与生硬折返。
     */
    fun computePutBackArcOffsetDp(progress: Float, peakLiftDp: Float = 18f): Float {
        if (!progress.isFinite() || !peakLiftDp.isFinite()) return 0f
        val p = progress.coerceIn(0f, 1f)
        val s = sin(p * Math.PI).toFloat().coerceAtLeast(0f)
        return -peakLiftDp * s.pow(1.8f)
    }

    /**
     * 使用同一套 3D 透视顶点投影数学将架体局部坐标 `(x, y, z)` 映射至屏幕二维坐标，
     * 保证 4 根垂直角丝、3 层水平横丝框、外探 U 形镀铬托篮与 3D 方形底框在任意旋转角下严丝合缝焊接。
     */
    fun projectRackPoint(
        point: RackPoint3D,
        yawDegrees: Float,
        centerX: Float,
        centerY: Float,
        cameraDistanceZ: Float,
        frontNormScale: Float,
        pitchTiltSine: Float = RACK_PITCH_TILT_SINE,
    ): RackProjectedPoint {
        val rad = Math.toRadians(yawDegrees.toDouble())
        val cosY = cos(rad).toFloat()
        val sinY = sin(rad).toFloat()
        val rx = point.x * cosY - point.z * sinY
        val rz = point.x * sinY + point.z * cosY
        val safeCamDist = cameraDistanceZ.coerceAtLeast(1f)
        val denom = (safeCamDist - rz).coerceAtLeast(safeCamDist * 0.25f)
        val perspScale = (safeCamDist / denom) * frontNormScale
        val sx = centerX + rx * perspScale
        val sy = centerY + (point.y + rz * pitchTiltSine) * perspScale
        return RackProjectedPoint(
            x = sx,
            y = sy,
            zRotated = rz,
            scale = perspScale,
        )
    }

    /**
     * 计算 3D 棱柱单面明信片层的俯视透视垂直偏移（px）：
     * 与 `projectRackPoint` 中的 `rz * pitchTiltSine * perspScale` 严格保持一致
     * （正面 zDepth=+1 向下偏移 +1x、侧面 zDepth=0 偏移 0、背面 zDepth=-1 向上偏移 -1x），
     * 确保正/侧/背 4 面明信片底边与 3D 镀铬托篮底丝全角度 0.0px 严丝合缝贴合。
     */
    fun computeFacePerspectiveOffsetY(
        zDepth: Float,
        prismRadiusPx: Float,
        perspScale: Float,
        pitchTiltSine: Float = RACK_PITCH_TILT_SINE,
    ): Float {
        if (!zDepth.isFinite() || !prismRadiusPx.isFinite() || !perspScale.isFinite() || !pitchTiltSine.isFinite()) {
            return 0f
        }
        return zDepth * prismRadiusPx * pitchTiltSine * perspScale
    }

    /**
     * 动态计算 `graphicsLayer.cameraDistance`（单位：72px 密度无关相机距），使其与 3D 金属骨架的
     * `cameraDistanceZPx - z3d` 精确对齐，彻底消除写死 `11.5f` 导致的 45° 广角鱼眼歪斜。
     */
    fun computeFaceLayerCameraDistance(cameraDistanceZPx: Float, z3d: Float): Float {
        if (!cameraDistanceZPx.isFinite() || !z3d.isFinite() || cameraDistanceZPx <= 0f) return 12f
        val effectiveDistPx = (cameraDistanceZPx - z3d).coerceAtLeast(cameraDistanceZPx * 0.25f)
        return (effectiveDistPx / 72f).coerceAtLeast(12f)
    }

    /**
     * 计算 350gsm+ 实体明信片在 Y 轴旋转角 `rotationYDeg` 下的双层纸芯水平挤出偏移（px）：
     * - `0° / ±180°` 返回 `0f`（静止态由 38° 主光反方向右下微偏呈现纸厚）；
     * - `30°..90°` 随 `sin(rotationYDeg)` 连续单调展开，在 `±90°` 达到完整实体厚纸截面 `±slabDepthPx`，绝不退化为 0 厚度纸片。
     */
    fun computePostcardSlabEdgeShiftPx(rotationYDeg: Float, slabDepthPx: Float): Float {
        if (!rotationYDeg.isFinite() || !slabDepthPx.isFinite() || slabDepthPx <= 0f) return 0f
        val rad = Math.toRadians(rotationYDeg.toDouble())
        return sin(rad).toFloat() * slabDepthPx
    }

    /**
     * 计算 350gsm+ 实体明信片纸芯侧壁随旋转角 `rotationYDeg` 变化的迎光/背光压暗调制透明度（`0.06f..0.34f`）：
     * - 左上 38° 主光下，当侧壁朝向背光右下侧时略加深压暗，朝向迎光左上侧时自然提亮。
     */
    fun computePostcardSlabEdgeShadeAlpha(rotationYDeg: Float): Float {
        if (!rotationYDeg.isFinite()) return 0.18f
        val sinY = sin(Math.toRadians(rotationYDeg.toDouble())).toFloat()
        return (0.20f + 0.14f * sinY).coerceIn(0.06f, 0.34f)
    }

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
        val clampedVel = velocityDegPerSec.coerceIn(-FLING_MAX_VEL_DEG_PER_SEC, FLING_MAX_VEL_DEG_PER_SEC)
        val projected = currentYawDegrees + clampedVel * FLING_PROJECTION_SEC
        return (projected / 90f).roundToInt() * 90f
    }

    /**
     * 计算当前偏航角距离最近 90° 正面磁吸位的绝对夹角（度，非有限输入安全返回正无穷）。
     */
    fun computeYawDistanceToNearestSnapDeg(yawDegrees: Float): Float {
        if (!yawDegrees.isFinite()) return Float.POSITIVE_INFINITY
        val nearestSnap = (yawDegrees / 90f).roundToInt() * 90f
        return abs(yawDegrees - nearestSnap)
    }

    /**
     * 评估 3D 书架是否首次收敛落稳至任意 90° 正面磁吸位并触发 1 次低强度 `HapticCue.TICK`：
     * - 仅在松手非拖动期（`!isUserDraggingYaw`）由非落稳态（`!wasSettled`）首次进入 `|relativeYawDeg| < toleranceDeg`；
     * - 受 `cooldownMs`（默认 `220ms`）防重冷却保护，彻底杜绝弹簧微小过冲回弹二次连震。
     */
    fun evaluateRackSnapSettleHaptic(
        yawDegrees: Float,
        wasSettled: Boolean,
        isUserDraggingYaw: Boolean,
        nowUptimeMs: Long,
        lastHapticUptimeMs: Long,
        toleranceDeg: Float = RACK_SNAP_SETTLE_TOLERANCE_DEG,
        cooldownMs: Long = RACK_SNAP_SETTLE_COOLDOWN_MS,
    ): RackSnapSettleEval {
        val distanceDeg = computeYawDistanceToNearestSnapDeg(yawDegrees)
        val isSettled = toleranceDeg.isFinite() && toleranceDeg > 0f && distanceDeg < toleranceDeg
        if (isUserDraggingYaw) {
            return RackSnapSettleEval(
                isCurrentlySettled = isSettled,
                shouldTriggerHaptic = false,
                nextLastHapticUptimeMs = lastHapticUptimeMs,
            )
        }
        val cooldownPassed = lastHapticUptimeMs <= 0L || (nowUptimeMs - lastHapticUptimeMs) >= cooldownMs
        val shouldTrigger = !wasSettled && isSettled && cooldownPassed
        return RackSnapSettleEval(
            isCurrentlySettled = isSettled,
            shouldTriggerHaptic = shouldTrigger,
            nextLastHapticUptimeMs = if (shouldTrigger) nowUptimeMs else lastHapticUptimeMs,
        )
    }

    /**
     * 计算纵向滚动偏移对应的整数层刻度索引（用于跨层棘轮微触觉节拍）。
     */
    fun computeRackScrollTierIndex(
        scrollOffsetPx: Float,
        tierStepPx: Float,
    ): Int {
        if (!scrollOffsetPx.isFinite() || !tierStepPx.isFinite() || tierStepPx <= 1f) return 0
        return floor((scrollOffsetPx.coerceAtLeast(0f) / tierStepPx).toDouble()).toInt().coerceAtLeast(0)
    }

    /**
     * 评估 3D 书架纵向滚动是否跨过单层高度刻度并触发 1 次极轻 `HapticCue.TICK` 棘轮微震：
     * - 仅在可纵向滚动（`canScrollVertically == true`）且 `tierStepPx > 1f` 时生效；
     * - 首次观测（`previousTierIndex == null`）仅锁存基准层号不触发；
     * - 整数层索引变化且通过 `cooldownMs`（默认 `80ms`）防重冷却时触发 1 次。
     */
    fun evaluateRackTierRatchetHaptic(
        scrollOffsetPx: Float,
        tierStepPx: Float,
        canScrollVertically: Boolean,
        previousTierIndex: Int?,
        nowUptimeMs: Long,
        lastHapticUptimeMs: Long,
        cooldownMs: Long = RACK_TIER_RATCHET_COOLDOWN_MS,
    ): RackTierRatchetEval {
        if (!canScrollVertically || !scrollOffsetPx.isFinite() || !tierStepPx.isFinite() || tierStepPx <= 1f) {
            return RackTierRatchetEval(
                currentTierIndex = 0,
                shouldTriggerHaptic = false,
                nextLastHapticUptimeMs = lastHapticUptimeMs,
            )
        }
        val currentTier = computeRackScrollTierIndex(scrollOffsetPx, tierStepPx)
        if (previousTierIndex == null || currentTier == previousTierIndex) {
            return RackTierRatchetEval(
                currentTierIndex = currentTier,
                shouldTriggerHaptic = false,
                nextLastHapticUptimeMs = lastHapticUptimeMs,
            )
        }
        val cooldownPassed = lastHapticUptimeMs <= 0L || (nowUptimeMs - lastHapticUptimeMs) >= cooldownMs
        return RackTierRatchetEval(
            currentTierIndex = currentTier,
            shouldTriggerHaptic = cooldownPassed,
            nextLastHapticUptimeMs = if (cooldownPassed) nowUptimeMs else lastHapticUptimeMs,
        )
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
     * 格式化首页主标题正下方的状态胶囊文案（去 AI 味克制格式）：
     * - 若只有 1 面（<= 6 张）：直接显示 `{N} 张`；
     * - 否则显示 `{N} 张 · {side}/4`；
     * - 超过 24 张且离开第 1 层或滚动中时补充 `· {a}-{b}层`。
     */
    fun formatGalleryStatusCapsule(
        totalPhotos: Int,
        currentSideZeroBased: Int,
        tierCount: Int = computeTierCount(totalPhotos),
        topVisibleTierOneBased: Int = 1,
        bottomVisibleTierOneBased: Int = DEFAULT_TIERS,
        isScrolling: Boolean = false,
    ): String {
        val safeCount = totalPhotos.coerceAtLeast(0)
        if (safeCount <= DEFAULT_SLOTS_PER_SIDE) {
            return "$safeCount 张"
        }
        val sideOneBased = (((currentSideZeroBased % SIDES) + SIDES) % SIDES) + 1
        val base = "$safeCount 张 · $sideOneBased/$SIDES"
        val shouldShowTiers = tierCount > DEFAULT_TIERS && (topVisibleTierOneBased > 1 || isScrolling)
        return if (shouldShowTiers) {
            val safeTop = topVisibleTierOneBased.coerceIn(1, tierCount)
            val safeBottom = bottomVisibleTierOneBased.coerceIn(safeTop, tierCount)
            "$base · $safeTop-${safeBottom}层"
        } else {
            base
        }
    }

    /**
     * 格式化详情页顶部状态胶囊文案：`12月31日 · 正面` / `12月31日 · 背面`。
     */
    fun formatDetailStatusCapsule(timestampMillis: Long, isFlippedToBack: Boolean): String {
        val dateText = formatMonthDayChinese(timestampMillis)
        val faceText = if (isFlippedToBack) "背面" else "正面"
        return "$dateText · $faceText"
    }

    /**
     * 格式化月日中文短日期（如 `12月31日`）。
     */
    fun formatMonthDayChinese(timestampMillis: Long): String {
        val safeMillis = if (timestampMillis > 0L) timestampMillis else System.currentTimeMillis()
        val fmt = SimpleDateFormat("M月d日", Locale.CHINA)
        return fmt.format(Date(safeMillis))
    }

    /**
     * 格式化明信片背面点分日期（如 `2026.12.31`）。
     */
    fun formatDotDate(timestampMillis: Long): String {
        val safeMillis = if (timestampMillis > 0L) timestampMillis else System.currentTimeMillis()
        val fmt = SimpleDateFormat("yyyy.MM.dd", Locale.US)
        return fmt.format(Date(safeMillis))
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
