package com.lifecamera.app.ui.museum

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * 首页 3D 照片卡组单次滑动/快甩结算不可变决策结果：
 * - [targetIndex]：目标落位展品索引（严格钳位在 `0..totalCount-1`）；
 * - [stepDelta]：相对 `startIndex` 的实际净切张步数（单次普通滑动或中高速快甩严格钳制在 `-1..+1`）；
 * - [springStiffness]：速度自适应落位弹簧刚度；
 * - [springDampingRatio]：零过冲震荡的高阻尼比；
 * - [shouldTriggerDetentHaptic]：是否触发美术馆翻牌棘轮触觉（仅实际切张时为 `true`）。
 */
data class DeckFlingDecision(
    val targetIndex: Int,
    val stepDelta: Int,
    val springStiffness: Float,
    val springDampingRatio: Float,
    val shouldTriggerDetentHaptic: Boolean,
)

/**
 * 首页 3D 照片卡组单次快滑精准切张物理契约（纯 Kotlin，支持 JVM 单元测试）：
 *
 * 解决实机 3 张照片下从 `NO.03` 向右轻甩一次直接跨跳 2 张落回 `NO.01` 的过冲体验问题：
 * 1. **精准逐张翻阅红线**：单次普通滑动或任意速度的快甩（只要手势起止位移 `|dragOffsetPx| <= 1.65 × cardWidthPx`），
 *    `stepDelta` 严格钳制在 `-1..+1`，每次最多精准切换 1 张，绝不因手速稍快跳过中间藏品；
 * 2. **双阈值 + 方向一致性校验**：
 *    - 仅当拖拽位移超过 `0.26 × cardWidthPx`（且未出现强反向甩回），或瞬时甩动速度超过 `620 px/s`
 *      且速度方向与当前位移方向一致（避免反向微抖误触）时，才进位或退位 1 张；
 *    - 未达阈值时干脆阻尼回正至 `startIndex`；
 * 3. **边界与非法输入防御**：全面防御 `NaN`、`Infinity`、`cardWidthPx <= 0`、`totalCount <= 1` 与首尾越界；
 * 4. **旗舰落位弹簧调谐**：按入场速度线性平滑微调弹簧刚度（`360f..520f`）与高阻尼比（`0.88f..0.96f`），
 *    保证既有分量感又零过冲震荡。
 */
object GalleryDeckMomentumContract {
    /** 触发切张的最小拖拽位移占比（相对单卡宽度 `cardWidthPx`） */
    const val DISTANCE_SWITCH_RATIO: Float = 0.26f

    /** 触发切张的瞬时甩动速度阈值（px/s） */
    const val FLING_VELOCITY_THRESHOLD_PX_PER_SEC: Float = 620f

    /** 单次手势允许突破单张钳位的最大连续拖拽位移倍率（超过后视为用户有意跨卡拖曳） */
    const val SINGLE_STEP_MAX_DRAG_RATIO: Float = 1.65f

    /** 速度自适应弹簧刚度区间与零过冲阻尼比区间 */
    const val BASE_SPRING_STIFFNESS: Float = 360f
    const val MAX_SPRING_STIFFNESS: Float = 520f
    const val BASE_SWITCH_DAMPING_RATIO: Float = 0.88f
    const val MAX_SWITCH_DAMPING_RATIO: Float = 0.96f
    const val RETURN_SPRING_STIFFNESS: Float = 440f
    const val RETURN_SPRING_DAMPING_RATIO: Float = 0.98f
    const val VELOCITY_TUNING_CAP_PX_PER_SEC: Float = 3000f

    /** 判定位移方向是否已明确的最小像素死区（避免纯快甩起手 0px 被误判反向） */
    private const val DIRECTION_EPSILON_PX: Float = 1e-3f

    /**
     * 解析首页 3D 照片卡组拖拽结束后的精准落位决策。
     *
     * 坐标系约定与 `MuseumGalleryScreen` 保持一致：
     * - 向左滑动/甩动（`dragOffsetPx < 0`、`velocityPxPerSec < 0`）→ 索引递增（`stepDelta > 0`，下一张）；
     * - 向右滑动/甩动（`dragOffsetPx > 0`、`velocityPxPerSec > 0`）→ 索引递减（`stepDelta < 0`，上一张）。
     */
    fun resolveDeckFlingTarget(
        startIndex: Int,
        totalCount: Int,
        dragOffsetPx: Float,
        velocityPxPerSec: Float,
        cardWidthPx: Float,
    ): DeckFlingDecision {
        if (totalCount <= 0) {
            return DeckFlingDecision(
                targetIndex = 0,
                stepDelta = 0,
                springStiffness = RETURN_SPRING_STIFFNESS,
                springDampingRatio = RETURN_SPRING_DAMPING_RATIO,
                shouldTriggerDetentHaptic = false,
            )
        }

        val lastIndex = totalCount - 1
        val safeStart = startIndex.coerceIn(0, lastIndex)

        if (totalCount == 1 || !cardWidthPx.isFinite() || cardWidthPx <= 0f) {
            return DeckFlingDecision(
                targetIndex = safeStart,
                stepDelta = 0,
                springStiffness = RETURN_SPRING_STIFFNESS,
                springDampingRatio = RETURN_SPRING_DAMPING_RATIO,
                shouldTriggerDetentHaptic = false,
            )
        }

        val safeDrag = if (dragOffsetPx.isFinite()) dragOffsetPx else 0f
        val safeVelocity = if (velocityPxPerSec.isFinite()) velocityPxPerSec else 0f
        val absDrag = abs(safeDrag)
        val absVelocity = abs(safeVelocity)
        val dragRatio = absDrag / cardWidthPx

        val hasMeaningfulDrag = absDrag > DIRECTION_EPSILON_PX
        val hasMeaningfulVelocity = absVelocity > DIRECTION_EPSILON_PX

        // 速度与当前位移方向一致性判定（避免反向微抖或中途反悔误切）
        val isVelocityConsistentWithDrag = !hasMeaningfulDrag ||
            (hasMeaningfulVelocity && safeVelocity * safeDrag > 0f)
        val isOpposingFling = hasMeaningfulDrag &&
            absVelocity > FLING_VELOCITY_THRESHOLD_PX_PER_SEC &&
            safeVelocity * safeDrag < 0f

        val passedDistanceThreshold = dragRatio >= DISTANCE_SWITCH_RATIO
        val passedVelocityThreshold = absVelocity > FLING_VELOCITY_THRESHOLD_PX_PER_SEC &&
            isVelocityConsistentWithDrag

        val rawStepDelta = when {
            isOpposingFling -> 0
            dragRatio > SINGLE_STEP_MAX_DRAG_RATIO -> {
                val multiStepMagnitude = dragRatio.roundToInt().coerceAtLeast(1)
                val directionSign = if (safeDrag > 0f) -1 else 1
                directionSign * multiStepMagnitude
            }
            passedDistanceThreshold -> {
                // 位移已过 0.26×cardWidthPx，严格单张切卡（-1..+1）
                if (safeDrag > 0f) -1 else 1
            }
            passedVelocityThreshold -> {
                // 瞬时甩动速度超过 620 px/s 且与当前位移同向，严格单张切卡（-1..+1）
                val dirRef = if (hasMeaningfulDrag) safeDrag else safeVelocity
                if (dirRef > 0f) -1 else 1
            }
            else -> 0
        }

        val clampedStepDelta = if (dragRatio <= SINGLE_STEP_MAX_DRAG_RATIO) {
            rawStepDelta.coerceIn(-1, 1)
        } else {
            rawStepDelta
        }

        val targetIndex = (safeStart + clampedStepDelta).coerceIn(0, lastIndex)
        val effectiveStepDelta = targetIndex - safeStart
        val didSwitch = effectiveStepDelta != 0

        val speedNorm = (absVelocity / VELOCITY_TUNING_CAP_PX_PER_SEC).coerceIn(0f, 1f)
        val springStiffness = if (didSwitch) {
            BASE_SPRING_STIFFNESS + (MAX_SPRING_STIFFNESS - BASE_SPRING_STIFFNESS) * speedNorm
        } else {
            RETURN_SPRING_STIFFNESS
        }
        val springDampingRatio = if (didSwitch) {
            BASE_SWITCH_DAMPING_RATIO + (MAX_SWITCH_DAMPING_RATIO - BASE_SWITCH_DAMPING_RATIO) * speedNorm
        } else {
            RETURN_SPRING_DAMPING_RATIO
        }

        return DeckFlingDecision(
            targetIndex = targetIndex,
            stepDelta = effectiveStepDelta,
            springStiffness = springStiffness,
            springDampingRatio = springDampingRatio,
            shouldTriggerDetentHaptic = didSwitch,
        )
    }
}
