package com.lifecamera.app.ui.camera

import kotlin.math.min

/**
 * 多画幅 × 双摄 PiP 物理安全区计算结果（纯 Kotlin 不可变几何快照，支持 JVM 独立单测）：
 * - [bounds]：严格受限于当前画幅安全内框的拖拽/吸附包络（保证 `minX <= maxX`、`minY <= maxY`）；
 * - [pipWidthPx] / [pipHeightPx]：按当前画幅与安全边距自适配后的 PiP 物理镜框尺寸；
 * - [anchorX] / [anchorY]：对应 [pipCorner] 在安全内框内的目标归位左上角坐标；
 * - [safeRect]：完整 PiP 归位矩形，保证不越出取景窗边界且不侵入中心对焦框区域。
 */
data class AspectPipFramingBounds(
    val bounds: PipBounds,
    val pipWidthPx: Float,
    val pipHeightPx: Float,
    val anchorX: Float,
    val anchorY: Float,
    val safeRect: DualViewportRect,
)

/**
 * Pro 相机长按光学 AE/AF 锁定状态机快照（对标 Halide Mark II / Leica LUX，纯 Kotlin 可单测）：
 * - [isLocked]：当前是否处于长时 AE/AF 光学锁定态；
 * - [normalizedX] / [normalizedY]：归一化锁定锚点坐标（严格安全钳位至 `[0.06f, 0.94f]`）；
 * - [lockGeneration]：单调递增锁定世代，便于 Compose 驱动弹簧脉冲重触发；
 * - [talkBackAnnouncement]：自然中文 TalkBack 无障碍播报文案。
 */
data class OpticalAeAfLockState(
    val isLocked: Boolean = false,
    val normalizedX: Float = 0.5f,
    val normalizedY: Float = 0.5f,
    val lockGeneration: Int = 0,
    val talkBackAnnouncement: String = "",
)

/**
 * 画幅切换机械棘轮触觉与微声效参数契约（纯 Kotlin 不可变参数，零 Android 依赖）：
 * - [ratchetVelocityNormalized]：透传给 `TactileEngine.playKnurledWheelTick(...)` 的归一化棘轮拨动速率；
 * - [soundVolume]：清脆机械档位微声效音量（克制不刺耳）；
 * - [soundRate]：机械档位音高微调倍率（随画幅宽窄呈现细微机械档位辨识度）；
 * - [detentDurationMs] / [detentAmplitude]：线性马达棘轮档位触觉脉冲参考时长（ms）与强度（1..255）。
 */
data class AspectSwitchHapticPattern(
    val targetRatio: CameraAspectRatio,
    val ratchetVelocityNormalized: Float,
    val soundVolume: Float,
    val soundRate: Float,
    val detentDurationMs: Long,
    val detentAmplitude: Int,
)

/**
 * 多画幅切换 × 双摄 PiP 安全区联动 × Pro 光学 AE/AF 长按锁定纯 Kotlin 精密微工艺契约（零 Android 运行时依赖）。
 *
 * 对标 Halide Mark II / Leica LUX / (Not Boring) Camera 硬件级光学取景体验：
 * 1. **多画幅 × 双摄 PiP 物理安全区自适应钳位**：在 `1:1` / `3:4` / `4:3` / `16:9` 任意画幅切换时，
 *    将悬浮 PiP 镜框精准约束至新画幅安全内框内（`3:4 -> 16:9` 绝不溢出或遮挡中心对焦框）；
 * 2. **Pro 长按光学 AE/AF 锁定状态机**：归一化坐标严格钳位在 `[0.06f, 0.94f]`，支持轻点、切镜、切画幅、
 *    启用手动对焦或收起相机时自动干净解锁，并提供中文 TalkBack 播报语义；
 * 3. **画幅均衡光学暗角系数与机械棘轮触觉契约**：随宽幅/方幅微调暗角平衡，保证 `16:9` 与 `1:1` 视觉通透度一致。
 */
object CameraOpticalFramingCraftContract {

    /** AE/AF 光学锁定归一化锚点安全下界（距边缘保留 6% 光学安全裕度）。 */
    const val AE_AF_LOCK_ANCHOR_MIN: Float = 0.06f

    /** AE/AF 光学锁定归一化锚点安全上界（距边缘保留 6% 光学安全裕度）。 */
    const val AE_AF_LOCK_ANCHOR_MAX: Float = 0.94f

    /** Pro 锁定态极克制等宽（`tnum`）微标文案（严禁在 Pico 形态渲染）。 */
    const val AE_AF_LOCK_BADGE_LABEL: String = "AE/AF 锁定"

    /** Pro 锁定态 `0.5.dp` 暖金精密双角标脉冲描边宽度（dp）。 */
    const val AE_AF_LOCK_DOUBLE_BRACKET_STROKE_DP: Float = 0.5f

    /** Pro 锁定态外层暖金双角标相对主框的间距扩展（dp）。 */
    const val AE_AF_LOCK_OUTER_BRACKET_GAP_DP: Float = 3.5f

    /** Pro 锁定态暖金双角标呼吸脉冲振幅上限（纯缩放/线宽脉冲，零淡入淡出原语）。 */
    const val AE_AF_LOCK_PULSE_MAX_SCALE_DELTA: Float = 0.045f

    /** TalkBack 光学 AE/AF 锁定中文播报语义。 */
    const val TALKBACK_AE_AF_LOCKED: String = "已锁定对焦与曝光，轻点取景框任意位置解除"

    /** TalkBack 光学 AE/AF 解除中文播报语义。 */
    const val TALKBACK_AE_AF_UNLOCKED: String = "已解除对焦与曝光锁定，恢复自动测光对焦"

    /** PiP 相对单轴可用安全宽/高的最大占比上限，防止宽画幅 `16:9` 纵向遮挡中心对焦区。 */
    const val PIP_MAX_SAFE_AXIS_FRACTION: Float = 0.44f

    /** 光学暗角平衡系数下界（保障 `16:9` 电影宽幅通透不过暗）。 */
    const val MIN_VIGNETTE_STRENGTH: Float = 0.14f

    /** 光学暗角平衡系数上界（保障 `1:1` 方幅四角沉稳且中心 70% 通透）。 */
    const val MAX_VIGNETTE_STRENGTH: Float = 0.20f

    /**
     * 计算指定画幅取景框尺寸下的双摄 PiP 物理安全区与目标停靠几何（等边距版本）：
     * - 自动防御 `<= 0`、`NaN`、`Infinity` 等极端异常尺寸，永不崩溃或返回非有限值；
     * - 严格确保 `safeRect` 落在 `[safeMarginPx, viewfinderWidthPx - safeMarginPx]` ×
     *   `[safeMarginPx, viewfinderHeightPx - safeMarginPx]` 之内（当容器极小时优雅收敛至居中不越界）；
     * - 在 `16:9` 等宽矮画幅下自动收束 PiP 最大高度占比（`<= 44%` 可用高），防止溢出取景框或遮挡中心对焦框。
     */
    fun computePipBoundsForAspectRatio(
        viewfinderWidthPx: Float,
        viewfinderHeightPx: Float,
        pipCorner: PipCorner,
        pipShape: DualLayoutShape,
        safeMarginPx: Float,
    ): AspectPipFramingBounds {
        val margin = sanitizeNonNegative(safeMarginPx)
        return computePipBoundsForAspectRatio(
            viewfinderWidthPx = viewfinderWidthPx,
            viewfinderHeightPx = viewfinderHeightPx,
            pipCorner = pipCorner,
            pipShape = pipShape,
            safeStartPx = margin,
            safeEndPx = margin,
            safeTopPx = margin,
            safeBottomPx = margin,
        )
    }

    /**
     * 计算支持非对称顶部/底部/侧边 HUD 避让的双摄 PiP 物理安全区与目标停靠几何。
     */
    fun computePipBoundsForAspectRatio(
        viewfinderWidthPx: Float,
        viewfinderHeightPx: Float,
        pipCorner: PipCorner,
        pipShape: DualLayoutShape,
        safeStartPx: Float,
        safeEndPx: Float,
        safeTopPx: Float,
        safeBottomPx: Float,
    ): AspectPipFramingBounds {
        val safeW = sanitizeNonNegative(viewfinderWidthPx)
        val safeH = sanitizeNonNegative(viewfinderHeightPx)
        if (safeW <= 0f || safeH <= 0f) {
            val zeroBounds = PipBounds(0f, 0f, 0f, 0f)
            return AspectPipFramingBounds(
                bounds = zeroBounds,
                pipWidthPx = 0f,
                pipHeightPx = 0f,
                anchorX = 0f,
                anchorY = 0f,
                safeRect = DualViewportRect(0f, 0f, 0f, 0f),
            )
        }

        val reqStart = sanitizeNonNegative(safeStartPx)
        val reqEnd = sanitizeNonNegative(safeEndPx)
        val reqTop = sanitizeNonNegative(safeTopPx)
        val reqBottom = sanitizeNonNegative(safeBottomPx)

        // 当画幅切换至 16:9 等窄高比例时，按实际剩余高度收敛安全边距，杜绝负可用空间
        val effSideLimit = safeW * 0.35f
        val effStart = reqStart.coerceAtMost(effSideLimit)
        val effEnd = reqEnd.coerceAtMost(effSideLimit)
        val effVerticalLimit = safeH * 0.35f
        val effTop = reqTop.coerceAtMost(effVerticalLimit)
        val effBottom = reqBottom.coerceAtMost(effVerticalLimit)

        val usableW = (safeW - effStart - effEnd).coerceAtLeast(1f)
        val usableH = (safeH - effTop - effBottom).coerceAtLeast(1f)

        val effectiveShape = if (pipShape.isSplit) DualLayoutShape.SQUIRCLE else pipShape
        val pipAspect = effectiveShape.pipAspectRatio.coerceAtLeast(0.1f)

        val maxAllowedW = min(usableW * PIP_MAX_SAFE_AXIS_FRACTION, safeW * effectiveShape.pipWidthFraction)
            .coerceAtMost(usableW)
        val maxAllowedH = (usableH * PIP_MAX_SAFE_AXIS_FRACTION).coerceAtMost(usableH)

        var pipW = maxAllowedW
        var pipH = pipW / pipAspect
        if (pipH > maxAllowedH) {
            pipH = maxAllowedH
            pipW = (pipH * pipAspect).coerceAtMost(usableW)
        }
        pipW = pipW.coerceIn(min(16f, usableW), usableW)
        pipH = pipH.coerceIn(min(16f, usableH), usableH)

        val bounds = DualPipPhysicsContract.computePipBounds(
            containerWidthPx = safeW,
            containerHeightPx = safeH,
            pipWidthPx = pipW,
            pipHeightPx = pipH,
            safeStartPx = effStart,
            safeEndPx = effEnd,
            safeTopPx = effTop,
            safeBottomPx = effBottom,
        )
        val (anchorX, anchorY) = DualPipPhysicsContract.computeCornerPosition(
            corner = pipCorner,
            bounds = bounds,
        )
        return AspectPipFramingBounds(
            bounds = bounds,
            pipWidthPx = pipW,
            pipHeightPx = pipH,
            anchorX = anchorX,
            anchorY = anchorY,
            safeRect = DualViewportRect(
                left = anchorX,
                top = anchorY,
                width = pipW,
                height = pipH,
            ),
        )
    }

    /**
     * 在画幅切换瞬间将旧画幅下的 PiP 偏移量 `(currentOffsetX, currentOffsetY)` 精准钳位至新画幅安全包络内：
     * - 防御 `NaN` / `Infinity` 与倒置边界；
     * - 彻底消除从 `3:4` 切至 `16:9` 时旧坐标越界导致的 PiP 瞬移裁切或视觉跳脱。
     */
    fun clampPipOffsetForNewAspect(
        currentOffsetX: Float,
        currentOffsetY: Float,
        newBounds: PipBounds,
    ): Pair<Float, Float> {
        return DualPipPhysicsContract.clampDragPosition(
            rawX = currentOffsetX,
            rawY = currentOffsetY,
            bounds = newBounds,
        )
    }

    /**
     * 便捷重载：直接根据新画幅取景框尺寸与 PiP 形态/边距钳位旧坐标。
     */
    fun clampPipOffsetForNewAspect(
        currentOffsetX: Float,
        currentOffsetY: Float,
        viewfinderWidthPx: Float,
        viewfinderHeightPx: Float,
        pipCorner: PipCorner,
        pipShape: DualLayoutShape,
        safeMarginPx: Float,
    ): Pair<Float, Float> {
        val framing = computePipBoundsForAspectRatio(
            viewfinderWidthPx = viewfinderWidthPx,
            viewfinderHeightPx = viewfinderHeightPx,
            pipCorner = pipCorner,
            pipShape = pipShape,
            safeMarginPx = safeMarginPx,
        )
        return clampPipOffsetForNewAspect(
            currentOffsetX = currentOffsetX,
            currentOffsetY = currentOffsetY,
            newBounds = framing.bounds,
        )
    }

    /**
     * 触发 Pro 相机光学 AE/AF 长按锁定（纯状态归约函数）：
     * - 归一化坐标严格安全钳位至 `[0.06f, 0.94f]`（`NaN`/`Infinity` 自动回退至 `0.5f`）；
     * - 递增 `lockGeneration` 并写入中文 TalkBack 无障碍播报语义。
     */
    fun lockAeAf(
        normalizedX: Float,
        normalizedY: Float,
        currentState: OpticalAeAfLockState = OpticalAeAfLockState(),
    ): OpticalAeAfLockState {
        val clampedX = sanitizeAnchorCoordinate(normalizedX)
        val clampedY = sanitizeAnchorCoordinate(normalizedY)
        return OpticalAeAfLockState(
            isLocked = true,
            normalizedX = clampedX,
            normalizedY = clampedY,
            lockGeneration = currentState.lockGeneration + 1,
            talkBackAnnouncement = TALKBACK_AE_AF_LOCKED,
        )
    }

    /**
     * 解除 Pro 相机光学 AE/AF 锁定并恢复自动测光对焦（纯状态归约函数）。
     */
    fun unlockAeAf(
        currentState: OpticalAeAfLockState = OpticalAeAfLockState(),
    ): OpticalAeAfLockState {
        if (!currentState.isLocked) {
            return currentState.copy(talkBackAnnouncement = "")
        }
        return currentState.copy(
            isLocked = false,
            talkBackAnnouncement = TALKBACK_AE_AF_UNLOCKED,
        )
    }

    /**
     * 判定在镜头切换、画幅切换、收起相机或进入手动对焦（MF）时是否应自动干净解除 AE/AF 锁定。
     */
    fun shouldAutoUnlockOnLensOrModeChange(
        state: OpticalAeAfLockState,
        lensChanged: Boolean = false,
        aspectChanged: Boolean = false,
        cameraClosedOrCollapsed: Boolean = false,
        manualFocusEnabled: Boolean = false,
    ): Boolean {
        if (!state.isLocked) return false
        return lensChanged || aspectChanged || cameraClosedOrCollapsed || manualFocusEnabled
    }

    /**
     * 返回当前光学 AE/AF 锁定状态对应的自然中文 TalkBack 无障碍描述。
     */
    fun buildAeAfLockTalkBackDescription(state: OpticalAeAfLockState): String {
        return if (state.isLocked) {
            TALKBACK_AE_AF_LOCKED
        } else {
            state.talkBackAnnouncement
        }
    }

    /**
     * 随画幅比例平滑平衡光学边缘暗角强度：
     * - `1:1` 方幅四角距中心比例最紧凑，保留经典旁轴 `0.185f` 微暗角聚光感；
     * - `3:4` 与 `4:3` 经典比例平滑过渡至 `0.174f` / `0.168f`；
     * - `16:9` 电影宽幅径向边缘跨度最大，适度下调至 `0.150f` 避免四角压暗，确保全画幅通透度视觉一致。
     */
    fun aspectRatioVignetteStrength(aspectRatio: CameraAspectRatio): Float {
        return when (aspectRatio) {
            CameraAspectRatio.RATIO_1_1 -> 0.185f
            CameraAspectRatio.RATIO_3_4 -> 0.174f
            CameraAspectRatio.RATIO_4_3 -> 0.168f
            CameraAspectRatio.RATIO_16_9 -> 0.150f
        }.coerceIn(MIN_VIGNETTE_STRENGTH, MAX_VIGNETTE_STRENGTH)
    }

    /**
     * 返回画幅切换时的机械棘轮档位触觉与微声效参数契约：
     * - 干脆清脆、短促利落（`10ms..14ms`），不同画幅赋予极克制的音高微差以强化盲操手感。
     */
    fun aspectSwitchHapticPattern(
        targetRatio: CameraAspectRatio = CameraAspectRatio.RATIO_1_1,
    ): AspectSwitchHapticPattern {
        return when (targetRatio) {
            CameraAspectRatio.RATIO_1_1 -> AspectSwitchHapticPattern(
                targetRatio = targetRatio,
                ratchetVelocityNormalized = 0.52f,
                soundVolume = 0.64f,
                soundRate = 1.00f,
                detentDurationMs = 12L,
                detentAmplitude = 148,
            )
            CameraAspectRatio.RATIO_3_4 -> AspectSwitchHapticPattern(
                targetRatio = targetRatio,
                ratchetVelocityNormalized = 0.58f,
                soundVolume = 0.66f,
                soundRate = 1.04f,
                detentDurationMs = 12L,
                detentAmplitude = 156,
            )
            CameraAspectRatio.RATIO_4_3 -> AspectSwitchHapticPattern(
                targetRatio = targetRatio,
                ratchetVelocityNormalized = 0.64f,
                soundVolume = 0.68f,
                soundRate = 1.08f,
                detentDurationMs = 11L,
                detentAmplitude = 162,
            )
            CameraAspectRatio.RATIO_16_9 -> AspectSwitchHapticPattern(
                targetRatio = targetRatio,
                ratchetVelocityNormalized = 0.72f,
                soundVolume = 0.70f,
                soundRate = 1.12f,
                detentDurationMs = 14L,
                detentAmplitude = 172,
            )
        }
    }

    private fun sanitizeAnchorCoordinate(value: Float): Float {
        if (!value.isFinite()) return 0.5f
        return value.coerceIn(AE_AF_LOCK_ANCHOR_MIN, AE_AF_LOCK_ANCHOR_MAX)
    }

    private fun sanitizeNonNegative(value: Float): Float {
        return if (value.isFinite() && value > 0f) value else 0f
    }
}
