package com.lifecamera.app.ui.detail

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin

/**
 * 3D 翻面明信片渲染状态（纯 Kotlin 不可变数据）：
 * - 严格在 `90°` 处正反瞬间切换（零 `fadeIn`/`fadeOut`/`Crossfade` 渐变）；
 * - 减弱动效模式下直接瞬时落位 `0°` 或 `180°`，无 3D 旋转过程。
 */
data class PostcardFlipRenderState(
    val rotationYDeg: Float,
    val isBackVisible: Boolean,
    val frontAlpha: Float,
    val backAlpha: Float,
    val edgeSheenAlpha: Float,
    val liftScale: Float,
)

/**
 * 拟物微型磁带录音机运行阶段状态机。
 */
enum class CassetteDeckPhase {
    IDLE_EMPTY,
    RECORDING,
    IDLE_RECORDED,
    PLAYING,
    PAUSED,
    PERMISSION_DENIED,
    MIC_UNAVAILABLE,
    ERROR,
}

/**
 * 磁带双卷轴半径规格（归一化至 `0.34f..0.88f`）：
 * 随录音或播放推进，左侧供带盘逐步变细、右侧收带盘逐步变厚，还原真实盒式磁带物理卷绕感。
 */
data class CassetteSpoolRadii(
    val leftRadiusFraction: Float,
    val rightRadiusFraction: Float,
)

/**
 * 「像诉」二期详情页 · 3D 翻面明信片 + 拟物微型磁带录音机纯 Kotlin 契约（零 Android 依赖，支持 JVM 单测）：
 * 1. 3D 物理翻卡几何与系统减弱动效策略（`cameraDistance` + `rotationY` 0°↔180°，90° 精确硬切零渐隐）；
 * 2. 明信片写信 350ms 防抖保存、邮戳日期/地点净化格式化；
 * 3. 微型磁带机双卷轴转速与卷径、12 段对数 VU 电平表映射、等宽 `tnum` 计时与拒权/无麦优雅降级文案。
 */
object PostcardFlipAndCassetteContract {

    /** 3D 透视相机距离倍数（乘以 `density`）。 */
    const val CAMERA_DISTANCE_FACTOR: Float = 14f

    /** 纸张翻面物理阻尼弹簧参数（dampingRatio = 0.78f, stiffness = 220f，呈现厚卡柔和落位回正）。 */
    const val FLIP_SPRING_DAMPING: Float = 0.78f
    const val FLIP_SPRING_STIFFNESS: Float = 220f

    /** 3D 翻面中段 Z 轴微抬最大缩放比（1.0 → 1.045 → 1.0）。 */
    const val FLIP_MID_LIFT_SCALE_BOOST: Float = 0.045f

    /** 黑胶唱盘 33.3 RPM 目标角速度（33.333 / 60 * 360 = 200°/s）与启停扭矩惯性时长。 */
    const val VINYL_TARGET_RPM: Float = 33.3f
    const val VINYL_33_RPM_DEG_PER_SEC: Float = 200f
    const val VINYL_SPIN_UP_MS: Long = 650L
    const val VINYL_COAST_DOWN_MS: Long = 900L

    /** 明信片写信自动原子保存防抖延迟（ms）。 */
    const val STORY_AUTOSAVE_DEBOUNCE_MS: Long = 350L

    /** 明信片单张故事最大字符上限（防止极端粘贴撑爆序列化）。 */
    const val MAX_STORY_LENGTH: Int = 2000

    /** 单段留声磁带最大录制时长（3 分钟）。 */
    const val MAX_RECORDING_DURATION_MS: Long = 180_000L

    /** 磁带录音/播放时双卷轴角速度（度/秒）。 */
    const val REEL_RECORDING_SPEED_DEG_PER_SEC: Float = 72f
    const val REEL_PLAYING_SPEED_DEG_PER_SEC: Float = 62f

    /** 详情页卡带双卷轴扭矩加减速目标转速、时间常数与停转阈值。 */
    const val CASSETTE_RECORDING_TARGET_VEL_DEG_PER_SEC: Float = 150f
    const val CASSETTE_PLAYING_TARGET_VEL_DEG_PER_SEC: Float = 118f
    const val CASSETTE_REEL_TAU_UP_SEC: Float = 0.24f
    const val CASSETTE_REEL_TAU_DOWN_SEC: Float = 0.36f
    const val CASSETTE_REEL_STOP_THRESHOLD_DEG_PER_SEC: Float = 1.2f
    const val CASSETTE_RIGHT_REEL_DIFFERENTIAL_RATIO: Float = 1.07f
    const val CASSETTE_REEL_WRAP_PERIOD_DEG: Float = 36000f

    /** 详情页跟手 3D 翻面首尾阻尼过冲上限、阻尼系数与甩动角速度阈值。 */
    const val INTERACTIVE_FLIP_OVERSHOOT_MAX_DEG: Float = 18f
    const val INTERACTIVE_FLIP_OVERSHOOT_DAMPING: Float = 0.28f
    const val INTERACTIVE_FLIP_FLING_VEL_DEG_PER_SEC: Float = 360f

    /** 默认 VU LED 响度柱数量。 */
    const val DEFAULT_VU_BAR_COUNT: Int = 12

    /** 下拉弹性返回首页触发位移阈值（dp）与速度阈值（px/s）。 */
    const val PULL_DOWN_DISMISS_THRESHOLD_DP: Float = 112f
    const val PULL_DOWN_DISMISS_VELOCITY_PX_PER_SEC: Float = 920f

    /**
     * 计算给定 `rotationYDeg`（`0°..180°`）下的 3D 翻卡渲染状态：
     * - 当 `reduceMotion == true` 时，忽略中间角，直接按 `>= 90°` 瞬时落位 `180°` 或 `0°`；
     * - 严格在 `90°` 处硬切正反可见性（`1f` / `0f`），绝不产生交叉渐隐；
     * - 翻面过程叠加 Z 轴微抬缩放（`1.0f → 1.035f → 1.0f`），增强物理悬空质感。
     */
    fun computeFlipRenderState(
        rotationYDeg: Float,
        reduceMotion: Boolean = false,
    ): PostcardFlipRenderState {
        val safeDeg = if (rotationYDeg.isFinite()) rotationYDeg.coerceIn(0f, 180f) else 0f
        val isBack = safeDeg >= 90f
        if (reduceMotion) {
            val snapped = if (isBack) 180f else 0f
            return PostcardFlipRenderState(
                rotationYDeg = snapped,
                isBackVisible = isBack,
                frontAlpha = if (isBack) 0f else 1f,
                backAlpha = if (isBack) 1f else 0f,
                edgeSheenAlpha = 0f,
                liftScale = 1f,
            )
        }
        val midProgress = 1f - abs(safeDeg - 90f) / 90f // 0 at 0°/180°, 1 at 90°
        val liftScale = (1f + FLIP_MID_LIFT_SCALE_BOOST * midProgress).coerceIn(1f, 1f + FLIP_MID_LIFT_SCALE_BOOST)
        val edgeSheenAlpha = (midProgress * 0.28f).coerceIn(0f, 0.28f)
        return PostcardFlipRenderState(
            rotationYDeg = safeDeg,
            isBackVisible = isBack,
            frontAlpha = if (isBack) 0f else 1f,
            backAlpha = if (isBack) 1f else 0f,
            edgeSheenAlpha = edgeSheenAlpha,
            liftScale = liftScale,
        )
    }

    /** 清洗明信片写信内容（保留换行与自然书写空格，防御超长与非法控制字符）。 */
    fun sanitizeStoryText(raw: String): String {
        val normalized = raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .filterNot { ch -> ch.code in 0x00..0x08 || ch.code in 0x0B..0x1F }
        return if (normalized.length > MAX_STORY_LENGTH) {
            normalized.substring(0, MAX_STORY_LENGTH)
        } else {
            normalized
        }
    }

    /** 格式化邮戳日期（`yyyy.MM.dd`）。 */
    fun formatPostmarkDate(timestampMillis: Long): String {
        val safeMs = if (timestampMillis > 0L) timestampMillis else 0L
        return if (safeMs == 0L) {
            "----.--.--"
        } else {
            SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(safeMs))
        }
    }

    /** 格式化邮戳地点（无地点时使用品牌邮戳落款「像诉 · 邮笺」）。 */
    fun formatPostmarkLocation(location: String?): String {
        val cleaned = location?.trim().orEmpty()
        return if (cleaned.isNotEmpty()) cleaned.take(16) else "像诉 · 邮笺"
    }

    /** 计算当前磁带机阶段对应的卷轴旋转角速度（度/秒）。 */
    fun computeReelRotationSpeedDegPerSec(phase: CassetteDeckPhase): Float = when (phase) {
        CassetteDeckPhase.RECORDING -> REEL_RECORDING_SPEED_DEG_PER_SEC
        CassetteDeckPhase.PLAYING -> REEL_PLAYING_SPEED_DEG_PER_SEC
        else -> 0f
    }

    /**
     * 计算磁带左右双卷轴的带盘厚度归一化半径（`0.38f..0.86f`）：
     * - 播放/录音进度从 `0 -> 1`，左盘逐渐减小、右盘逐渐增大。
     */
    fun computeTapeSpoolRadii(elapsedMs: Long, totalMs: Long): CassetteSpoolRadii {
        val safeElapsed = elapsedMs.coerceAtLeast(0L)
        val safeTotal = totalMs.coerceAtLeast(1L)
        val progress = (safeElapsed.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)
        val left = (0.82f - 0.36f * progress).coerceIn(0.38f, 0.86f)
        val right = (0.46f + 0.36f * progress).coerceIn(0.38f, 0.86f)
        return CassetteSpoolRadii(leftRadiusFraction = left, rightRadiusFraction = right)
    }

    /**
     * 将等宽数字磁带计时器格式化为 `MM:SS`（用于配合 `fontFeatureSettings = "tnum"`）。
     */
    fun formatCassetteTimer(millis: Long): String {
        val totalSeconds = (millis.coerceAtLeast(0L) / 1000L).coerceAtMost(5999L)
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        val minStr = minutes.toString().padStart(2, '0')
        val secStr = seconds.toString().padStart(2, '0')
        return "$minStr:$secStr"
    }

    /**
     * 将麦克风实时原始振幅（`0..32767`）经对数感知压缩后映射为 12 段 LED VU 电平柱高度（`0f..1f`）。
     */
    fun normalizeAmplitudeToVuBars(
        rawAmplitude: Int,
        barCount: Int = DEFAULT_VU_BAR_COUNT,
        phaseSeconds: Float = 0f,
    ): List<Float> {
        val count = barCount.coerceIn(4, 24)
        val clampedAmp = rawAmplitude.coerceIn(0, 32767)
        if (clampedAmp <= 80) {
            return List(count) { 0.06f }
        }
        // 对数感知压缩，使轻声细语与正常说话都能驱动流畅跳动的 LED 柱
        val norm = (ln(1.0 + clampedAmp / 220.0) / ln(1.0 + 32767.0 / 220.0)).toFloat().coerceIn(0f, 1f)
        val safePhase = if (phaseSeconds.isFinite()) phaseSeconds else 0f
        return List(count) { idx ->
            val threshold = (idx + 0.5f) / count.toFloat()
            val harmonic = 0.08f * sin(safePhase * 7.5f + idx * 0.72f)
            val level = ((norm - threshold * 0.76f) / 0.28f + harmonic).coerceIn(0.06f, 1f)
            level
        }
    }

    /**
     * 播放本地留声磁带时，基于播放时间轴生成自然柔和的拟物 VU 波动电平柱（零卡顿、零额外音频解码开销）。
     */
    fun synthesizePlaybackVuBars(
        elapsedMs: Long,
        barCount: Int = DEFAULT_VU_BAR_COUNT,
    ): List<Float> {
        val count = barCount.coerceIn(4, 24)
        val t = (elapsedMs.coerceAtLeast(0L) / 1000f)
        return List(count) { idx ->
            val waveA = sin(t * 5.8f + idx * 0.65f) * 0.32f
            val waveB = sin(t * 11.3f - idx * 0.42f) * 0.22f
            val centerBias = 1f - abs(idx - (count - 1) * 0.42f) / (count * 0.75f)
            (0.28f + (0.48f + waveA + waveB) * centerBias.coerceIn(0.25f, 1f)).coerceIn(0.08f, 0.96f)
        }
    }

    /** 权限被拒或设备无麦克风时的温和中文降级提示文案。 */
    fun computeUnavailableHint(phase: CassetteDeckPhase): String? = when (phase) {
        CassetteDeckPhase.PERMISSION_DENIED -> "需要麦克风权限才能录下此刻声音，仍可随时写信"
        CassetteDeckPhase.MIC_UNAVAILABLE -> "当前设备未检测到可用麦克风，仍可随时写信"
        CassetteDeckPhase.ERROR -> "录音或播放暂未就绪，请轻触重试"
        else -> null
    }

    /** 计算卡带机各运行阶段的卷轴稳态目标角速度（度/秒）。 */
    fun computeCassetteTargetReelVelocityDegPerSec(phase: CassetteDeckPhase): Float = when (phase) {
        CassetteDeckPhase.RECORDING -> CASSETTE_RECORDING_TARGET_VEL_DEG_PER_SEC
        CassetteDeckPhase.PLAYING -> CASSETTE_PLAYING_TARGET_VEL_DEG_PER_SEC
        else -> 0f
    }

    /**
     * 指数阻尼角速度积分器单帧步进：
     * - 加速阶段使用 `tauUpSec = 0.24s`（约 650ms 平滑拉升至稳态转速）；
     * - 断电/暂停惯性滑行使用 `tauDownSec = 0.36s`（约 900ms 丝滑停稳）；
     * - 当目标转速为 0 且角速度低于 `1.2°/s` 时归零，便于退出帧循环实现零后台功耗。
     */
    fun stepCassetteReelVelocityDegPerSec(
        currentVelDegPerSec: Float,
        targetVelDegPerSec: Float,
        dtSec: Float,
        tauUpSec: Float = CASSETTE_REEL_TAU_UP_SEC,
        tauDownSec: Float = CASSETTE_REEL_TAU_DOWN_SEC,
        stopThresholdDegPerSec: Float = CASSETTE_REEL_STOP_THRESHOLD_DEG_PER_SEC,
    ): Float {
        if (!currentVelDegPerSec.isFinite() || !targetVelDegPerSec.isFinite() || !dtSec.isFinite() || dtSec <= 0f) {
            return if (currentVelDegPerSec.isFinite()) currentVelDegPerSec else 0f
        }
        val tau = if (abs(targetVelDegPerSec) > abs(currentVelDegPerSec)) {
            tauUpSec.coerceAtLeast(0.01f)
        } else {
            tauDownSec.coerceAtLeast(0.01f)
        }
        val alpha = (1f - exp((-dtSec / tau).toDouble()).toFloat()).coerceIn(0f, 1f)
        val nextVel = currentVelDegPerSec + (targetVelDegPerSec - currentVelDegPerSec) * alpha
        return if (targetVelDegPerSec == 0f && abs(nextVel) < stopThresholdDegPerSec) {
            0f
        } else {
            nextVel
        }
    }

    /**
     * 计算右侧收带轮相对左侧供带轮的差速盘绕角（默认差速系数 `1.07f` + 22° 啮合初相）。
     */
    fun computeRightReelAngleDeg(
        leftReelAngleDeg: Float,
        differentialRatio: Float = CASSETTE_RIGHT_REEL_DIFFERENTIAL_RATIO,
        phaseOffsetDeg: Float = 22f,
    ): Float {
        if (!leftReelAngleDeg.isFinite() || !differentialRatio.isFinite()) return phaseOffsetDeg
        return (leftReelAngleDeg * differentialRatio + phaseOffsetDeg) % 360f
    }

    /**
     * 计算跟手横向拖动时的 3D Y 轴翻面角：
     * - 1:1 跟手角位移 `deltaDeg = (-dragPx / cardWidthPx) * 180°`；
     * - 超出 `[0°, 180°]` 首尾时施加阻尼橡皮筋过冲，严格限制在 `[-18°, 198°]`。
     */
    fun computeInteractiveFlipAngleDeg(
        startAngleDeg: Float,
        dragPx: Float,
        cardWidthPx: Float,
    ): Float {
        if (!startAngleDeg.isFinite() || !dragPx.isFinite() || !cardWidthPx.isFinite() || cardWidthPx <= 1f) {
            return if (startAngleDeg.isFinite()) startAngleDeg.coerceIn(0f, 180f) else 0f
        }
        val deltaDeg = (-dragPx / cardWidthPx) * 180f
        val raw = startAngleDeg + deltaDeg
        return when {
            raw < 0f -> (raw * INTERACTIVE_FLIP_OVERSHOOT_DAMPING).coerceAtLeast(-INTERACTIVE_FLIP_OVERSHOOT_MAX_DEG)
            raw > 180f -> 180f + ((raw - 180f) * INTERACTIVE_FLIP_OVERSHOOT_DAMPING).coerceAtMost(INTERACTIVE_FLIP_OVERSHOOT_MAX_DEG)
            else -> raw
        }
    }

    /**
     * 根据抬手瞬间角度与角速度决定最终翻至背面（true）或回弹正面（false）：
     * - 角速度超过 `360°/s` 时按甩动方向惯性翻面；
     * - 否则按角度是否过半（`>= 90°`）决定。
     */
    fun resolveInteractiveFlipTargetBack(
        currentAngleDeg: Float,
        velocityDegPerSec: Float,
    ): Boolean {
        val safeAngle = if (currentAngleDeg.isFinite()) currentAngleDeg else 0f
        val safeVel = if (velocityDegPerSec.isFinite()) velocityDegPerSec else 0f
        return if (abs(safeVel) > INTERACTIVE_FLIP_FLING_VEL_DEG_PER_SEC) {
            safeVel > 0f
        } else {
            safeAngle >= 90f
        }
    }
}
