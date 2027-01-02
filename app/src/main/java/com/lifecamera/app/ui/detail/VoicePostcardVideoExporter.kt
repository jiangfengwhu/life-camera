package com.lifecamera.app.ui.detail

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.lifecamera.app.data.PhotoExifSnapshot
import com.lifecamera.app.data.PhotoExportContract
import com.lifecamera.app.data.PhotoPersistenceContract
import com.lifecamera.app.data.PhotoStorage
import com.lifecamera.app.data.StructuredConcurrencyContract
import com.lifecamera.app.data.VoiceMemoStorage
import com.lifecamera.app.ui.museum.MuseumFrameAspectContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 晒图预览浮层「留声短片」导出阶段状态（供 UI 微胶囊实时展示进度与一键分享态）。
 */
enum class VoiceVideoExportPhase {
    IDLE,
    EXPORTING,
    SAVED,
}

/**
 * 留声短片导出结果契约：
 * - [Success]：已完成 H.264/AVC + AAC 原生 MP4 封装，并落盘至受控分享缓存（同时尝试原子写入系统相册 `Movies/像诉`）；
 * - [Failed]：编解码器不可用、音频缺失或写入异常时的优雅降级提示（绝不崩溃）。
 */
sealed interface VoiceVideoExportOutcome {
    data class Success(
        val cacheFile: File,
        val galleryUri: Uri?,
        val savedToGallery: Boolean,
        val durationMs: Long,
    ) : VoiceVideoExportOutcome

    data class Failed(
        val userMessage: String,
    ) : VoiceVideoExportOutcome
}

/**
 * 单帧留声短片渲染参数快照（纯 Kotlin 不可变模型，100% JVM 可单测）。
 */
data class VoicePostcardFrameParams(
    val frameIndex: Int,
    val ptsUs: Long,
    val elapsedMs: Long,
    val leftReelAngleDeg: Float,
    val rightReelAngleDeg: Float,
    val ledPulseAlpha: Float,
    val progressFraction: Float,
    val isOutroHoldFrame: Boolean = false,
    val isCoverFrame: Boolean = false,
)

/**
 * 有声明信片「留声短片」纯 Kotlin 编码与动画契约（零 Android 依赖，100% JVM 可单测）：
 * - 分辨率：`720 × 960`（严格 3:4 竖屏且宽高均为 16 整数倍，兼顾全机型硬件 AVC 编码器兼容性与极速高清导出）；
 * - 帧率：`24 fps`，码率 `4.0 Mbps`（3.5~4.5 Mbps 区间），关键帧间隔 `1s`；
 * - 时长安全夹紧：`[3000ms, 60000ms]`，确保超短留声在各大短视频平台均 100% 兼容并支持正常循环；
 * - 末尾 `0.3s`（`OUTRO_HOLD_MS = 300L`，约 7 帧）静态余韵尾帧：卷轴停稳于终点角度、暖琥珀 LED 保持柔和定格亮度、计时定格在总时长，让循环播放首尾丝滑无截断感；
 * - 双卷轴真实差速与马达惯性启停：起步 `0.25s` 平滑加速至 `120°/s`，收尾 `0.25s` 惯性减速滑行并衔接余韵尾帧，右卷轴 `1.07x` 差速微旋转并保留 `28°` 初始机械错位角；
 * - 暖琥珀指示灯呼吸微光：平滑余弦呼吸于 `[0.52f, 1.0f]` 区间内，收尾 `0.25s` 平滑收敛至 `OUTRO_HOLD_LED_ALPHA`。
 */
object VoicePostcardVideoSpec {

    const val VIDEO_WIDTH_PX: Int = 720
    const val VIDEO_HEIGHT_PX: Int = 960
    const val VIDEO_FPS: Int = 24
    const val VIDEO_BITRATE_BPS: Int = 4_000_000
    const val VIDEO_IFRAME_INTERVAL_SEC: Int = 1

    /** 短视频平台兼容保底最短音频时长（3.0s）。 */
    const val MIN_DURATION_MS: Long = 3_000L
    const val MAX_DURATION_MS: Long = 60_000L

    /** 语音播完后的末尾静态余韵尾帧时长（0.3s，24fps 下为 7 帧）。 */
    const val OUTRO_HOLD_MS: Long = 300L

    /** 封面首帧（第 0 帧，抖音/小红书/视频号默认抓取封面）暖琥珀 LED 的柔和微亮透明度。 */
    const val COVER_FRAME_LED_ALPHA: Float = 0.85f

    /** 末尾余韵尾帧期间暖琥珀 LED 的柔和定格亮度。 */
    const val OUTRO_HOLD_LED_ALPHA: Float = 0.78f

    /** 左卷轴额定匀速旋转角速度（度/秒，每 3 秒优雅旋转一整圈）。 */
    const val LEFT_REEL_DEG_PER_SEC: Float = 120f

    /** 实体磁带机马达启动平滑加速时长（秒，从 0°/s 缓升至额定角速度）。 */
    const val MOTOR_SPIN_UP_SEC: Float = 0.25f

    /** 实体磁带机马达收尾惯性减速滑行时长（秒，从额定角速度缓降至 0°/s 衔接尾帧）。 */
    const val MOTOR_COAST_DOWN_SEC: Float = 0.25f

    /** 右卷轴相对左卷轴的物理差速倍率（1.07x）。 */
    const val RIGHT_REEL_SPEED_MULTIPLIER: Float = 1.07f

    /** 右卷轴初始机械错位角（度），与静态 3:4 晒图卡完全一致。 */
    const val RIGHT_REEL_BASE_OFFSET_DEG: Float = 28f

    /** 暖琥珀 LED 呼吸频率（Hz）与亮度边界。 */
    const val LED_PULSE_HZ: Float = 0.85f
    const val LED_MIN_ALPHA: Float = 0.52f
    const val LED_MAX_ALPHA: Float = 1.0f

    /** 留声短片缓存子目录（位于 `cacheDir/shared_videos/`）。 */
    const val SHARED_VIDEOS_CACHE_DIR: String = "shared_videos"

    /** 缓存目录最多保留的留声短片数量。 */
    const val MAX_CACHED_VIDEOS: Int = 6

    /** 系统相册视频相对路径。 */
    const val GALLERY_RELATIVE_PATH: String = "Movies/像诉"

    /** 将原始语音时长安全夹紧至 `[MIN_DURATION_MS, MAX_DURATION_MS]`（`3.0s ~ 60s`）。 */
    fun clampDurationMs(rawDurationMs: Long): Long {
        if (rawDurationMs <= 0L) return MIN_DURATION_MS
        return rawDurationMs.coerceIn(MIN_DURATION_MS, MAX_DURATION_MS)
    }

    /** 计算包含末尾 `0.3s` 余韵尾帧在内的留声短片总时长（毫秒）。 */
    fun computeTotalVideoDurationMs(durationMs: Long): Long {
        return clampDurationMs(durationMs) + OUTRO_HOLD_MS
    }

    /** 计算常规语音播放阶段的渲染帧数（不含末尾余韵尾帧，至少 1 帧）。 */
    fun computeActiveFrames(durationMs: Long, fps: Int = VIDEO_FPS): Int {
        val safeDuration = clampDurationMs(durationMs)
        val safeFps = fps.coerceAtLeast(1)
        return max(1, ((safeDuration * safeFps) / 1000L).toInt())
    }

    /** 计算末尾 `0.3s` 静态余韵尾帧的帧数（24fps 下为 7 帧，至少 1 帧）。 */
    fun computeOutroHoldFrames(fps: Int = VIDEO_FPS): Int {
        val safeFps = fps.coerceAtLeast(1)
        return max(1, ((OUTRO_HOLD_MS * safeFps) / 1000L).toInt())
    }

    /** 计算给定夹紧时长与帧率下的总渲染帧数（常规帧 + 末尾余韵尾帧）。 */
    fun computeTotalFrames(durationMs: Long, fps: Int = VIDEO_FPS): Int {
        return computeActiveFrames(durationMs, fps) + computeOutroHoldFrames(fps)
    }

    /** 计算第 [frameIndex] 帧的精确微秒时间戳（严格单调递增）。 */
    fun computeFramePtsUs(frameIndex: Int, fps: Int = VIDEO_FPS): Long {
        val safeIdx = frameIndex.coerceAtLeast(0).toLong()
        val safeFps = fps.coerceAtLeast(1).toLong()
        return (safeIdx * 1_000_000L) / safeFps
    }

    /**
     * 按实体磁带机马达启停惯性速度包络 `ω(t)` 的解析积分，计算 [timeSec] 时刻左卷轴累积旋转角度（度）：
     * - 起步 `t ∈ [0, tUp]`：`ω(t) = 0.5 * ωMax * (1 - cos(π * t / tUp))`，解析积分严格单调递增且零瞬跳；
     * - 中段 `t ∈ (tUp, tCoastStart]`：恒定额定角速度 `ωMax = LEFT_REEL_DEG_PER_SEC`；
     * - 收尾 `t ∈ (tCoastStart, T]`：`ω(t) = 0.5 * ωMax * (1 + cos(π * s / tDown))`，平滑滑行至 `0°/s`；
     * - 若常规播放段较短，`tUp` 与 `tDown` 自动对称夹紧至不超过 `0.5 * T`，保证曲线永不越界、永不倒转。
     */
    fun computeLeftReelAngleDeg(timeSec: Float, activeDurationSec: Float): Float {
        if (!activeDurationSec.isFinite() || activeDurationSec <= 0f) return 0f
        if (timeSec.isNaN() || timeSec <= 0f) return 0f

        val totalSec = activeDurationSec.toDouble()
        val omegaMax = LEFT_REEL_DEG_PER_SEC.toDouble()
        val halfTotal = totalSec * 0.5
        val spinUpSec = min(MOTOR_SPIN_UP_SEC.toDouble(), halfTotal)
        val coastDownSec = min(MOTOR_COAST_DOWN_SEC.toDouble(), halfTotal)
        val coastStartSec = totalSec - coastDownSec
        val t = if (timeSec.isInfinite()) totalSec else timeSec.toDouble().coerceIn(0.0, totalSec)

        val angleDeg = when {
            spinUpSec > 0.0 && t <= spinUpSec -> {
                0.5 * omegaMax * (t - (spinUpSec / PI) * sin(PI * t / spinUpSec))
            }
            t <= coastStartSec -> {
                val spinUpAngle = 0.5 * omegaMax * spinUpSec
                spinUpAngle + omegaMax * (t - spinUpSec)
            }
            else -> {
                val spinUpAngle = 0.5 * omegaMax * spinUpSec
                val cruiseAngle = omegaMax * (coastStartSec - spinUpSec)
                val s = (t - coastStartSec).coerceIn(0.0, coastDownSec)
                val coastAngle = if (coastDownSec > 0.0) {
                    0.5 * omegaMax * (s + (coastDownSec / PI) * sin(PI * s / coastDownSec))
                } else {
                    0.0
                }
                spinUpAngle + cruiseAngle + coastAngle
            }
        }
        return if (angleDeg.isFinite()) angleDeg.coerceAtLeast(0.0).toFloat() else 0f
    }

    /** 计算左卷轴旋转角度（度）对应的右卷轴 `1.07x` 差速旋转角度（度）。 */
    fun computeRightReelAngleDeg(leftReelAngleDeg: Float): Float {
        return RIGHT_REEL_BASE_OFFSET_DEG + leftReelAngleDeg * RIGHT_REEL_SPEED_MULTIPLIER
    }

    /** 计算给定时刻（秒）的暖琥珀 LED 平滑呼吸透明度，严格落于 `[LED_MIN_ALPHA, LED_MAX_ALPHA]`。 */
    fun computeLedPulseAlpha(timeSec: Float): Float {
        val safeSec = if (timeSec.isFinite()) timeSec.coerceAtLeast(0f) else 0f
        // 余弦波形：t = 0s 时为 1.0f（与静态首帧一致），随后平滑呼吸起伏
        val wave = (0.5 + 0.5 * cos(2.0 * PI * LED_PULSE_HZ * safeSec.toDouble())).toFloat()
        return (LED_MIN_ALPHA + (LED_MAX_ALPHA - LED_MIN_ALPHA) * wave)
            .coerceIn(LED_MIN_ALPHA, LED_MAX_ALPHA)
    }

    /**
     * 计算常规播放段 [timeSec] 时刻的暖琥珀 LED 透明度：
     * - 常规与加速巡航段保持平滑余弦呼吸；
     * - 进入收尾 `MOTOR_COAST_DOWN_SEC`（夹紧至不超过 `0.5 * activeDurationSec`）滑行窗后，
     *   按余弦缓动权重平滑收敛至 [OUTRO_HOLD_LED_ALPHA]，消除进入余韵尾帧时的亮度跳变。
     */
    fun computeActiveLedPulseAlpha(timeSec: Float, activeDurationSec: Float): Float {
        if (!activeDurationSec.isFinite() || activeDurationSec <= 0f) return OUTRO_HOLD_LED_ALPHA
        if (timeSec.isNaN() || timeSec <= 0f) return computeLedPulseAlpha(0f)
        if (timeSec.isInfinite() || timeSec >= activeDurationSec) return OUTRO_HOLD_LED_ALPHA

        val totalSec = activeDurationSec.toDouble()
        val coastDownSec = min(MOTOR_COAST_DOWN_SEC.toDouble(), totalSec * 0.5)
        val coastStartSec = totalSec - coastDownSec
        val t = timeSec.toDouble()
        val basePulse = computeLedPulseAlpha(timeSec)
        if (coastDownSec <= 0.0 || t <= coastStartSec) {
            return basePulse
        }
        val u = ((t - coastStartSec) / coastDownSec).coerceIn(0.0, 1.0)
        val blend = (0.5 * (1.0 - cos(PI * u))).toFloat()
        return ((1f - blend) * basePulse + blend * OUTRO_HOLD_LED_ALPHA)
            .coerceIn(LED_MIN_ALPHA, LED_MAX_ALPHA)
    }

    /** 构造「留声短片」微胶囊按钮在不同导出阶段与行宽布局下的单行文案。 */
    fun formatVideoActionLabel(
        phase: VoiceVideoExportPhase,
        progressFraction: Float,
        compactThreeWayRow: Boolean,
    ): String {
        val safeProgress = if (progressFraction.isFinite()) progressFraction.coerceIn(0f, 1f) else 0f
        val exportPercent = (safeProgress * 100f).roundToInt().coerceIn(0, 99)
        return when (phase) {
            VoiceVideoExportPhase.IDLE -> "留声短片"
            VoiceVideoExportPhase.EXPORTING -> "生成中 $exportPercent%"
            VoiceVideoExportPhase.SAVED -> if (compactThreeWayRow) "✓ 分享" else "✓ 已存 · 分享"
        }
    }

    /**
     * 计算第 [frameIndex] 帧的完整动态渲染参数：
     * - 第 0 帧（社交平台默认封面帧）：展示真实语音总时长（避免静态封面显得“空录”）、暖琥珀柔和微亮（`COVER_FRAME_LED_ALPHA`）与自然初始卷轴角；
     * - 第 1 帧起至末常规帧：按真实时间轴从 `00:00` 单调递增转动并伴随 LED 呼吸微光；
     * - 末尾 `0.3s`（7 帧）余韵尾帧：卷轴停稳于终点角度、LED 定格、计时定格在总时长。
     */
    fun computeFrameParams(
        frameIndex: Int,
        totalFrames: Int,
        durationMs: Long,
        fps: Int = VIDEO_FPS,
    ): VoicePostcardFrameParams {
        val safeTotal = totalFrames.coerceAtLeast(1)
        val safeIndex = frameIndex.coerceIn(0, safeTotal - 1)
        val safeDuration = clampDurationMs(durationMs)
        val activeFrames = computeActiveFrames(safeDuration, fps).coerceAtMost(safeTotal)
        val isOutro = safeIndex >= activeFrames
        val isCover = safeIndex == 0 && !isOutro
        val ptsUs = computeFramePtsUs(safeIndex, fps)
        val activeDurationSec = safeDuration.toFloat() / 1_000f
        val elapsedMs: Long
        val leftAngle: Float
        val ledAlpha: Float
        when {
            isOutro -> {
                // 末尾 0.3s 余韵尾帧：卷轴柔和停稳在减速终点角度，LED 保持柔和定格亮度，计时定格在总时长
                elapsedMs = safeDuration
                leftAngle = computeLeftReelAngleDeg(activeDurationSec, activeDurationSec)
                ledAlpha = OUTRO_HOLD_LED_ALPHA
            }
            isCover -> {
                // 高转化首帧封面（第 0 帧）：直接呈现真实语音总时长、柔和暖琥珀微亮与自然初始卷轴角
                elapsedMs = safeDuration
                leftAngle = 0f
                ledAlpha = COVER_FRAME_LED_ALPHA
            }
            else -> {
                val timeSec = ptsUs.toFloat() / 1_000_000f
                elapsedMs = (ptsUs / 1_000L).coerceIn(0L, safeDuration)
                leftAngle = computeLeftReelAngleDeg(timeSec, activeDurationSec)
                ledAlpha = computeActiveLedPulseAlpha(timeSec, activeDurationSec)
            }
        }
        val rightAngle = computeRightReelAngleDeg(leftAngle)
        val progress = ((safeIndex + 1).toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)
        return VoicePostcardFrameParams(
            frameIndex = safeIndex,
            ptsUs = ptsUs,
            elapsedMs = elapsedMs,
            leftReelAngleDeg = leftAngle,
            rightReelAngleDeg = rightAngle,
            ledPulseAlpha = ledAlpha,
            progressFraction = progress,
            isOutroHoldFrame = isOutro,
            isCoverFrame = isCover,
        )
    }
}

/**
 * 留声短片系统相册发现与归档命名纯 Kotlin 契约（零 Android 依赖，100% JVM 可单测）：
 * - 相册“最近项目”置顶：`DATE_TAKEN` 强制采用当前导出落盘时刻 `exportNowMillis`（防御 `<= 0L` 回退），
 *   并与 `DATE_ADDED` / `DATE_MODIFIED`（`dateTakenMillis / 1000L`）严格一致，确保给旧照片录留声导出短片后在小红书 / 抖音 / 微信选片页 100% 稳居第 1 位；
 * - 可读标题：`像诉留声 · yyyy.MM.dd · 地点`（无地点时 `像诉留声 · yyyy.MM.dd`，非法 / 负数 / `<= 0L` 时间戳回退 `像诉留声`，绝不出现 `1970.01.01` 或 `null`）；
 * - 出版级 ASCII 安全归档文件名：`XiangSu_Voice_<yyyyMMdd>_<shortId>_<suffix>.mp4`（无效拍摄日期回退 `XiangSu_Voice_<shortId>_<suffix>.mp4`），100% 仅含 `[A-Za-z0-9_.-]`。
 */
internal object VoicePostcardPublishSpec {

    const val DEFAULT_GALLERY_TITLE: String = "像诉留声"
    const val FILE_NAME_PREFIX: String = "XiangSu_Voice"
    const val FILE_NAME_EXTENSION: String = ".mp4"
    const val MAX_TITLE_LOCATION_LENGTH: Int = 24

    /** 9999-12-31T23:59:59.999Z，避免非法超大时间戳产出 5 位年份。 */
    private const val MAX_VALID_TIMESTAMP_MILLIS: Long = 253_402_300_799_999L
    private val PATH_ILLEGAL_CHARS = setOf('/', '\\', ':', '*', '?', '\u0022', '<', '>', '|')

    /**
     * 解析写入 `MediaStore.Video.Media.DATE_TAKEN` 的导出时刻（毫秒）：
     * 强制采用当前导出落盘时刻 [exportNowMillis] 而非原照片拍摄时间，防御 `<= 0L` 时回退当前系统时刻。
     */
    fun resolveGalleryDateTakenMillis(exportNowMillis: Long): Long {
        return if (exportNowMillis > 0L) {
            exportNowMillis
        } else {
            System.currentTimeMillis().coerceAtLeast(1L)
        }
    }

    /**
     * 生成写入 `MediaStore.Video.Media.TITLE` 的可读标题：
     * - 有效拍摄日期 + 地点：`像诉留声 · yyyy.MM.dd · 地点`
     * - 有效拍摄日期 + 无地点：`像诉留声 · yyyy.MM.dd`
     * - 非法 / 负数 / `<= 0L` 时间戳：`像诉留声`（绝不出现 `1970.01.01` 或 `null`）
     */
    fun formatGalleryDisplayTitle(
        capturedAtMillis: Long,
        location: String?,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        if (!isValidCapturedTimestamp(capturedAtMillis)) {
            return DEFAULT_GALLERY_TITLE
        }
        val dateStr = formatDate(capturedAtMillis, "yyyy.MM.dd", timeZone)
        val safeLocation = sanitizeTitleLocation(location)
        return if (safeLocation.isEmpty()) {
            "$DEFAULT_GALLERY_TITLE · $dateStr"
        } else {
            "$DEFAULT_GALLERY_TITLE · $dateStr · $safeLocation"
        }
    }

    /**
     * 生成出版级全 ASCII 安全归档文件名（100% 仅含 `[A-Za-z0-9_.-]`）：
     * - 有效拍摄日期：`XiangSu_Voice_<yyyyMMdd>_<shortId>_<suffix>.mp4`
     * - 无效拍摄日期：`XiangSu_Voice_<shortId>_<suffix>.mp4`
     */
    fun formatExportFileName(
        recordId: String,
        capturedAtMillis: Long,
        exportNowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        val safeShortId = PhotoExportContract.sanitizeShortId(recordId)
        val safeSuffix = resolveGalleryDateTakenMillis(exportNowMillis).toString()
        return if (isValidCapturedTimestamp(capturedAtMillis)) {
            val dateStamp = formatDate(capturedAtMillis, "yyyyMMdd", timeZone)
            "${FILE_NAME_PREFIX}_${dateStamp}_${safeShortId}_${safeSuffix}${FILE_NAME_EXTENSION}"
        } else {
            "${FILE_NAME_PREFIX}_${safeShortId}_${safeSuffix}${FILE_NAME_EXTENSION}"
        }
    }

    private fun isValidCapturedTimestamp(timestampMillis: Long): Boolean {
        return timestampMillis in 1L..MAX_VALID_TIMESTAMP_MILLIS
    }

    private fun formatDate(timestampMillis: Long, pattern: String, timeZone: TimeZone): String {
        val formatter = SimpleDateFormat(pattern, Locale.US).apply {
            this.timeZone = timeZone
        }
        return formatter.format(Date(timestampMillis))
    }

    private fun sanitizeTitleLocation(rawLocation: String?): String {
        if (rawLocation.isNullOrBlank()) return ""
        val cleaned = buildString(rawLocation.length) {
            var lastWasSpace = false
            for (ch in rawLocation) {
                val isControlOrIllegal = ch.isISOControl() || ch < ' ' || ch in PATH_ILLEGAL_CHARS
                if (isControlOrIllegal || ch.isWhitespace()) {
                    if (isNotEmpty() && !lastWasSpace) {
                        append(' ')
                        lastWasSpace = true
                    }
                } else {
                    append(ch)
                    lastWasSpace = false
                }
            }
        }.trim()
        if (cleaned.isEmpty()) return ""
        if (cleaned.length <= MAX_TITLE_LOCATION_LENGTH) return cleaned
        return cleaned.take(MAX_TITLE_LOCATION_LENGTH - 1).trimEnd() + "…"
    }
}

/**
 * 纯 Android 原生有声明信片「留声短片」MP4 导出器：
 * - 视频轨：使用 `MediaCodec`（`video/avc` Surface 输入，`720×960` 3:4 竖屏，`24fps`，`4 Mbps`），
 *   预渲染 1 张可复用 3:4 晒图底图，单帧仅重绘底部旋转双卷轴 PBR 磁带条、暖琥珀呼吸灯与递增 `tnum` 时间读数；
 * - 音频轨：使用 `MediaExtractor` 直接透传现有 `.m4a` AAC 音频轨至 `MediaMuxer`，零二次有损重编；
 * - 存储与分享：原子写入 `cacheDir/shared_videos/`（支持 `FileProvider` 系统一键分享），
 *   并同步通过 `MediaStore.Video.Media` 原子发布至系统相册 `Movies/像诉`；
 * - 协程取消与异常安全：全程检查 `ensureActive()`，在 `finally` 中严格释放 `MediaCodec`/`MediaExtractor`/`MediaMuxer`/`Surface`/临时 `Bitmap` 与 `.tmp` 文件。
 */
object VoicePostcardVideoExporter {

    fun sharedVideosCacheDir(context: Context): File {
        val dir = File(context.applicationContext.cacheDir, VoicePostcardVideoSpec.SHARED_VIDEOS_CACHE_DIR)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /** 构造基于 `FileProvider` 的系统视频分享 `Intent`（`video/mp4`）。 */
    fun buildShareVideoIntent(context: Context, videoFile: File): Intent {
        val appCtx = context.applicationContext
        val uri = FileProvider.getUriForFile(
            appCtx,
            "${appCtx.packageName}.fileprovider",
            videoFile,
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /**
     * 将带语音留声的 3:4 明信片导出为标准 `.mp4` 留声短片，并尝试保存至系统相册 `Movies/像诉`。
     */
    suspend fun exportVoicePostcardVideo(
        context: Context,
        photoPath: String,
        recordId: String,
        voiceMemoPath: String?,
        story: String?,
        location: String?,
        timestampMillis: Long,
        voiceDurationMs: Long,
        exifSnapshot: PhotoExifSnapshot? = null,
        style: ShareCardStyle = ShareCardStyle.WARM_COTTON,
        cardIndex: Int = 1,
        onProgress: (Float) -> Unit = {},
    ): VoiceVideoExportOutcome = withContext(Dispatchers.Default) {
        coroutineContext.ensureActive()
        val appCtx = context.applicationContext

        if (!PhotoPersistenceContract.isValidLocalImageFile(photoPath)) {
            return@withContext VoiceVideoExportOutcome.Failed("照片原图不可用，无法生成留声短片")
        }
        val audioFile = resolveVoiceMemoFile(appCtx, recordId, voiceMemoPath)
        if (audioFile == null || !audioFile.isFile || audioFile.length() <= 0L) {
            return@withContext VoiceVideoExportOutcome.Failed("未找到有效留声音频，无法生成短片")
        }

        val cacheDir = sharedVideosCacheDir(appCtx)
        pruneStaleVideoCache(cacheDir, maxKeep = VoicePostcardVideoSpec.MAX_CACHED_VIDEOS)
        val cacheExportNowMillis = System.currentTimeMillis()
        val fileName = VoicePostcardPublishSpec.formatExportFileName(
            recordId = recordId,
            capturedAtMillis = timestampMillis,
            exportNowMillis = cacheExportNowMillis,
        )
        val targetFile = File(cacheDir, fileName)
        val workingTemp = File(cacheDir, "$fileName.tmp")

        var frameBase: EditorialShareCardRenderer.ShareCardDynamicFrameBase? = null
        var assetCache: EditorialShareCardRenderer.DynamicCassetteBitmapCache? = null
        var encoder: MediaCodec? = null
        var inputSurface: android.view.Surface? = null
        var extractor: MediaExtractor? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            onProgress(0.02f)
            coroutineContext.ensureActive()

            // 1. 探测并读取真实语音时长与音频轨
            val probedDurationMs = probeAudioDurationMs(audioFile, fallbackMs = voiceDurationMs)
            val clampedDurationMs = VoicePostcardVideoSpec.clampDurationMs(probedDurationMs)
            val totalVideoDurationMs = VoicePostcardVideoSpec.computeTotalVideoDurationMs(clampedDurationMs)
            val totalFrames = VoicePostcardVideoSpec.computeTotalFrames(
                durationMs = clampedDurationMs,
                fps = VoicePostcardVideoSpec.VIDEO_FPS,
            )

            val audioExtractor = MediaExtractor().apply {
                setDataSource(audioFile.absolutePath)
            }
            extractor = audioExtractor
            var sourceAudioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until audioExtractor.trackCount) {
                val fmt = audioExtractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    sourceAudioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }
            if (sourceAudioTrackIndex < 0 || audioFormat == null) {
                return@withContext VoiceVideoExportOutcome.Failed("留声音频轨格式不受支持，无法生成短片")
            }
            audioExtractor.selectTrack(sourceAudioTrackIndex)
            coroutineContext.ensureActive()

            // 2. 降采样解码照片并预渲染 1 张可复用 3:4 静态底图（零 OOM）
            val decodedPhoto = decodeOrientedPhotoForShareCard(photoPath, hasStory = !story.isNullOrBlank())
                ?: return@withContext VoiceVideoExportOutcome.Failed("照片解码失败，无法生成留声短片")
            val resolvedExif = exifSnapshot ?: PhotoStorage.readPhotoExifSnapshot(photoPath)
            frameBase = try {
                EditorialShareCardRenderer.prepareDynamicShareCardBase(
                    context = appCtx,
                    photoBitmap = decodedPhoto,
                    story = story,
                    location = location,
                    timestampMillis = timestampMillis,
                    hasVoiceMemo = true,
                    voiceDurationMs = clampedDurationMs,
                    exifSnapshot = resolvedExif,
                    style = style,
                    cardIndex = cardIndex,
                )
            } finally {
                if (!decodedPhoto.isRecycled) decodedPhoto.recycle()
            }
            assetCache = EditorialShareCardRenderer.DynamicCassetteBitmapCache.open(appCtx)
            onProgress(0.06f)
            coroutineContext.ensureActive()

            // 3. 初始化 H.264/AVC MediaCodec Surface 编码器与 MediaMuxer
            val videoFormat = MediaFormat.createVideoFormat(
                MediaFormat.MIMETYPE_VIDEO_AVC,
                VoicePostcardVideoSpec.VIDEO_WIDTH_PX,
                VoicePostcardVideoSpec.VIDEO_HEIGHT_PX,
            ).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
                )
                setInteger(MediaFormat.KEY_BIT_RATE, VoicePostcardVideoSpec.VIDEO_BITRATE_BPS)
                setInteger(MediaFormat.KEY_FRAME_RATE, VoicePostcardVideoSpec.VIDEO_FPS)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, VoicePostcardVideoSpec.VIDEO_IFRAME_INTERVAL_SEC)
            }

            val videoEncoder = try {
                MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                    configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                }
            } catch (_: Throwable) {
                return@withContext VoiceVideoExportOutcome.Failed("当前设备暂不支持留声短片编码")
            }
            encoder = videoEncoder
            val surface = videoEncoder.createInputSurface()
            inputSurface = surface
            videoEncoder.start()

            val mp4Muxer = MediaMuxer(workingTemp.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mp4Muxer
            var videoTrackIndex = -1
            var audioTrackIndex = -1
            var writtenVideoFrames = 0
            var lastVideoPtsUs = -1L
            val bufferInfo = MediaCodec.BufferInfo()

            fun drainEncoder(endOfStream: Boolean) {
                if (endOfStream) {
                    videoEncoder.signalEndOfInputStream()
                }
                var emptyRetries = 0
                while (true) {
                    val outputIndex = videoEncoder.dequeueOutputBuffer(
                        bufferInfo,
                        if (endOfStream) 10_000L else 0L,
                    )
                    when {
                        outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                            emptyRetries++
                            if (emptyRetries > 300) break
                        }
                        outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                videoTrackIndex = mp4Muxer.addTrack(videoEncoder.outputFormat)
                                audioTrackIndex = mp4Muxer.addTrack(audioFormat)
                                mp4Muxer.start()
                                muxerStarted = true
                            }
                        }
                        outputIndex >= 0 -> {
                            emptyRetries = 0
                            val encodedData = videoEncoder.getOutputBuffer(outputIndex)
                            val isCodecConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            if (encodedData != null && !isCodecConfig && bufferInfo.size > 0 && muxerStarted && videoTrackIndex >= 0) {
                                encodedData.position(bufferInfo.offset)
                                encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                // 使用确定性 24fps 单调 PTS 覆写，确保无论编码快慢成片时长都与真实语音 1:1 严格对齐
                                val monotonicPtsUs = max(
                                    lastVideoPtsUs + 1L,
                                    VoicePostcardVideoSpec.computeFramePtsUs(writtenVideoFrames),
                                )
                                lastVideoPtsUs = monotonicPtsUs
                                writtenVideoFrames++
                                val writeInfo = MediaCodec.BufferInfo().apply {
                                    set(bufferInfo.offset, bufferInfo.size, monotonicPtsUs, bufferInfo.flags)
                                }
                                mp4Muxer.writeSampleData(videoTrackIndex, encodedData, writeInfo)
                            }
                            videoEncoder.releaseOutputBuffer(outputIndex, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                break
                            }
                        }
                    }
                }
            }

            // 4. 逐帧在编码器输入 Surface 上绘制底图 + 旋转 PBR 磁带条
            for (frameIdx in 0 until totalFrames) {
                coroutineContext.ensureActive()
                val params = VoicePostcardVideoSpec.computeFrameParams(
                    frameIndex = frameIdx,
                    totalFrames = totalFrames,
                    durationMs = clampedDurationMs,
                    fps = VoicePostcardVideoSpec.VIDEO_FPS,
                )
                val canvas = surface.lockCanvas(null)
                try {
                    EditorialShareCardRenderer.renderFrame(
                        context = appCtx,
                        base = frameBase,
                        targetCanvas = canvas,
                        targetWidthPx = VoicePostcardVideoSpec.VIDEO_WIDTH_PX,
                        targetHeightPx = VoicePostcardVideoSpec.VIDEO_HEIGHT_PX,
                        reelAngleDeg = params.leftReelAngleDeg,
                        ledPulseAlpha = params.ledPulseAlpha,
                        currentElapsedMs = params.elapsedMs,
                        cachedAssets = assetCache,
                    )
                } finally {
                    surface.unlockCanvasAndPost(canvas)
                }
                drainEncoder(endOfStream = false)
                if (frameIdx % 3 == 0 || frameIdx == totalFrames - 1) {
                    onProgress(0.06f + 0.78f * params.progressFraction)
                }
            }
            drainEncoder(endOfStream = true)
            coroutineContext.ensureActive()
            onProgress(0.86f)

            // 5. 透传真实录制 AAC/M4A 音频轨（零二次有损重编）
            if (!muxerStarted || audioTrackIndex < 0) {
                return@withContext VoiceVideoExportOutcome.Failed("视频编码器未输出有效轨道，请稍后重试")
            }
            val maxAudioPtsUs = clampedDurationMs * 1_000L
            val maxInputSize = runCatching {
                audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
            }.getOrDefault(128 * 1024).coerceIn(16 * 1024, 512 * 1024)
            val audioBuffer = ByteBuffer.allocate(maxInputSize)
            val audioInfo = MediaCodec.BufferInfo()
            var audioFirstPtsUs = -1L
            while (true) {
                coroutineContext.ensureActive()
                val sampleSize = audioExtractor.readSampleData(audioBuffer, 0)
                if (sampleSize < 0) break
                val rawSamplePtsUs = audioExtractor.sampleTime
                if (rawSamplePtsUs < 0L) break
                if (audioFirstPtsUs < 0L) {
                    audioFirstPtsUs = rawSamplePtsUs
                }
                val normalizedPtsUs = (rawSamplePtsUs - audioFirstPtsUs).coerceAtLeast(0L)
                if (normalizedPtsUs > maxAudioPtsUs) break

                audioInfo.offset = 0
                audioInfo.size = sampleSize
                audioInfo.presentationTimeUs = normalizedPtsUs
                audioInfo.flags = audioExtractor.sampleFlags
                mp4Muxer.writeSampleData(audioTrackIndex, audioBuffer, audioInfo)
                audioExtractor.advance()
            }
            onProgress(0.94f)

            // 6. 停止 Muxer 并原子落盘至 targetFile
            mp4Muxer.stop()
            muxerStarted = false
            mp4Muxer.release()
            muxer = null

            if (!workingTemp.isFile || workingTemp.length() <= 0L) {
                return@withContext VoiceVideoExportOutcome.Failed("留声短片生成失败，输出文件为空")
            }
            if (!workingTemp.renameTo(targetFile)) {
                workingTemp.copyTo(targetFile, overwrite = true)
                runCatching { workingTemp.delete() }
            }
            if (!targetFile.isFile || targetFile.length() <= 0L) {
                return@withContext VoiceVideoExportOutcome.Failed("留声短片写入缓存失败")
            }

            // 7. 原子发布至系统相册 MediaStore.Video.Media（Movies/像诉）
            val galleryUri = publishVideoToSystemGallery(
                context = appCtx,
                videoFile = targetFile,
                recordId = recordId,
                location = location,
                timestampMillis = timestampMillis,
                durationMs = totalVideoDurationMs,
            )
            onProgress(1f)
            VoiceVideoExportOutcome.Success(
                cacheFile = targetFile,
                galleryUri = galleryUri,
                savedToGallery = galleryUri != null,
                durationMs = totalVideoDurationMs,
            )
        } catch (t: Throwable) {
            runCatching { if (workingTemp.exists()) workingTemp.delete() }
            StructuredConcurrencyContract.rethrowIfCancellation(t)
            VoiceVideoExportOutcome.Failed("导出留声短片失败，请稍后重试")
        } finally {
            runCatching { inputSurface?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            runCatching { extractor?.release() }
            if (muxer != null) {
                if (muxerStarted) {
                    runCatching { muxer?.stop() }
                }
                runCatching { muxer?.release() }
            }
            runCatching { assetCache?.close() }
            runCatching { frameBase?.close() }
            if (workingTemp.exists()) {
                runCatching { workingTemp.delete() }
            }
        }
    }

    private fun resolveVoiceMemoFile(
        context: Context,
        recordId: String,
        voiceMemoPath: String?,
    ): File? {
        if (!voiceMemoPath.isNullOrBlank()) {
            val direct = File(voiceMemoPath)
            if (direct.isFile && direct.length() > 0L) return direct
        }
        val stored = VoiceMemoStorage.voiceMemoFile(context, recordId)
        return stored.takeIf { it.isFile && it.length() > 0L }
    }

    private fun probeAudioDurationMs(audioFile: File, fallbackMs: Long): Long {
        val retriever = MediaMetadataRetriever()
        val retrieved = try {
            retriever.setDataSource(audioFile.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L)
                ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
        return if (retrieved > 0L) retrieved else fallbackMs
    }

    private fun decodeOrientedPhotoForShareCard(
        photoPath: String,
        hasStory: Boolean,
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(photoPath, bounds)
        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        val orientation = runCatching {
            ExifInterface(photoPath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val (uprightW, uprightH) = MuseumFrameAspectContract.applyExifOrientationDimensions(
            widthPx = rawW,
            heightPx = rawH,
            exifOrientation = orientation,
        )
        val sampleSize = EditorialShareCardContract.computeInSampleSize(
            srcWidthPx = uprightW,
            srcHeightPx = uprightH,
            reqWidthPx = 920,
            reqHeightPx = if (hasStory) 780 else 1020,
        )
        val decoded = BitmapFactory.decodeFile(
            photoPath,
            BitmapFactory.Options().apply {
                inSampleSize = sampleSize.coerceAtLeast(1)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        ) ?: return null

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
        }
        if (matrix.isIdentity) return decoded
        return try {
            val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (rotated !== decoded && !decoded.isRecycled) {
                decoded.recycle()
            }
            rotated
        } catch (t: Throwable) {
            if (!decoded.isRecycled) decoded.recycle()
            throw t
        }
    }

    private fun publishVideoToSystemGallery(
        context: Context,
        videoFile: File,
        recordId: String,
        location: String?,
        timestampMillis: Long,
        durationMs: Long,
    ): Uri? {
        val resolver = context.contentResolver
        val exportNowMillis = System.currentTimeMillis()
        val dateTakenMillis = VoicePostcardPublishSpec.resolveGalleryDateTakenMillis(exportNowMillis)
        val nowSeconds = dateTakenMillis / 1000L
        val displayName = VoicePostcardPublishSpec.formatExportFileName(
            recordId = recordId,
            capturedAtMillis = timestampMillis,
            exportNowMillis = dateTakenMillis,
        )
        val displayTitle = VoicePostcardPublishSpec.formatGalleryDisplayTitle(
            capturedAtMillis = timestampMillis,
            location = location,
        )
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.TITLE, displayTitle)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/像诉")
            put(MediaStore.Video.Media.WIDTH, VoicePostcardVideoSpec.VIDEO_WIDTH_PX)
            put(MediaStore.Video.Media.HEIGHT, VoicePostcardVideoSpec.VIDEO_HEIGHT_PX)
            put(MediaStore.Video.Media.DATE_ADDED, nowSeconds)
            put(MediaStore.Video.Media.DATE_MODIFIED, nowSeconds)
            put(MediaStore.Video.Media.DATE_TAKEN, dateTakenMillis)
            put(MediaStore.Video.Media.DURATION, durationMs)
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = runCatching {
            resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
        }.getOrNull() ?: return null

        return try {
            val outStream = resolver.openOutputStream(uri) ?: error("无法打开系统视频输出流")
            outStream.use { out ->
                videoFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            }
            val commitValues = ContentValues().apply {
                put(MediaStore.Video.Media.IS_PENDING, 0)
            }
            resolver.update(uri, commitValues, null, null)
            uri
        } catch (_: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    private fun pruneStaleVideoCache(cacheDir: File, maxKeep: Int) {
        val files = cacheDir.listFiles { f -> f.isFile && !f.name.endsWith(".tmp") } ?: return
        if (files.size <= maxKeep) return
        files.sortedByDescending { it.lastModified() }
            .drop(maxKeep)
            .forEach { old -> runCatching { old.delete() } }
    }
}
