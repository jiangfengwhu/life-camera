package com.lifecamera.app.ui.camera

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.os.SystemClock
import android.util.Range
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.ConcurrentCamera
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.MeteringPointFactory
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.lifecamera.app.data.CameraFlashMode
import com.lifecamera.app.data.CameraPreferenceContract
import com.lifecamera.app.data.CameraSessionInitialState
import com.lifecamera.app.data.DualPhotoCompositor
import com.lifecamera.app.data.PhotoStorage
import com.lifecamera.app.data.StructuredConcurrencyContract
import com.lifecamera.app.data.runSuspendCatching
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 双形态纯摄影相机 3 态状态机：
 * - CLOSED：已收起至桌面工作台
 * - PICO_PORTABLE：形态 A — Pico Cam 便携入口
 * - PRO_FULLSCREEN：形态 B — (Not Boring) Camera 全屏专业机身
 */
enum class CameraFormMode {
    CLOSED,
    PICO_PORTABLE,
    PRO_FULLSCREEN,
}

/**
 * 单活 CameraX Surface 绑定归属令牌，防止双形态切换期间抢占或黑屏。
 */
enum class CameraSurfaceOwner {
    NONE,
    PICO,
    PRO,
    SHARED,
}

/**
 * 相机快门三态状态机：
 * - IDLE：待机就绪，允许接受快门按压；
 * - CAPTURING：正在触发 CameraX 硬件抓拍（单摄或双摄同框）；
 * - PROCESSING：图像已落盘，正在执行裁剪、双摄合成或回写元数据。
 */
enum class CameraCaptureState {
    IDLE,
    CAPTURING,
    PROCESSING,
}

/**
 * 快门防重入与安全复位纯 Kotlin 状态机契约（支持 JVM 单元测试）：
 * - 严格约束合法状态迁移 `IDLE -> CAPTURING -> PROCESSING -> IDLE`（以及直出 `CAPTURING -> IDLE`）；
 * - 在 `CAPTURING` / `PROCESSING` 期间拦截高频连点重入；
 * - 在异常或超时（默认 10s）后保证自动安全复位至 `IDLE`，杜绝快门永久锁死。
 */
object CameraCaptureStateMachineContract {
    /** 快门超时安全自动复位阈值（毫秒） */
    const val CAPTURE_TIMEOUT_MS: Long = 10_000L

    fun canAcceptShutterTap(state: CameraCaptureState): Boolean =
        state == CameraCaptureState.IDLE

    fun canTransition(from: CameraCaptureState, to: CameraCaptureState): Boolean = when (from) {
        CameraCaptureState.IDLE -> to == CameraCaptureState.CAPTURING || to == CameraCaptureState.IDLE
        CameraCaptureState.CAPTURING -> to == CameraCaptureState.PROCESSING || to == CameraCaptureState.IDLE
        CameraCaptureState.PROCESSING -> to == CameraCaptureState.IDLE
    }

    fun beginCapture(current: CameraCaptureState): Pair<CameraCaptureState, Boolean> {
        return if (canAcceptShutterTap(current)) {
            CameraCaptureState.CAPTURING to true
        } else {
            current to false
        }
    }

    fun beginProcessing(current: CameraCaptureState): Pair<CameraCaptureState, Boolean> {
        return if (current == CameraCaptureState.CAPTURING) {
            CameraCaptureState.PROCESSING to true
        } else {
            current to false
        }
    }

    fun completeCapture(current: CameraCaptureState): CameraCaptureState =
        if (canTransition(current, CameraCaptureState.IDLE)) CameraCaptureState.IDLE else CameraCaptureState.IDLE

    fun resetOnErrorOrTimeout(current: CameraCaptureState): CameraCaptureState =
        CameraCaptureState.IDLE

    fun isTimedOut(
        startedAtMs: Long,
        nowMs: Long,
        timeoutMs: Long = CAPTURE_TIMEOUT_MS,
    ): Boolean {
        if (startedAtMs <= 0L || timeoutMs <= 0L) return false
        return (nowMs - startedAtMs) >= timeoutMs
    }
}

/**
 * 真实硬件变焦倍率（`zoomRatio`）与 35mm 等效焦段精准双向映射纯 Kotlin 契约（支持 JVM 单元测试）：
 * - 以主摄 `1.0× = 24mm` 为光学基准，单调连续覆盖超广角（`0.5× -> 12mm`）至长焦（`5.0× -> 120mm`）；
 * - 对 `NaN` / `Infinity` / 越界值进行安全边界钳位，绝不产生异常焦段；
 * - 提供等宽数字（`tnum`）友好的标准焦段格式化输出（如 `24mm` / `35mm` / `50mm` / `120mm`）。
 */
object OpticalFocalLengthContract {
    /** 手机主摄 1.0× 标准广角等效 35mm 焦距基准（24mm） */
    const val BASE_WIDE_FOCAL_LENGTH_MM: Float = 24f

    const val MIN_ZOOM_RATIO: Float = 0.5f
    const val MAX_ZOOM_RATIO: Float = 10.0f
    const val MIN_FOCAL_LENGTH_MM: Int = 12
    const val MAX_FOCAL_LENGTH_MM: Int = 240

    /** 摄影经典 35mm 等效标准焦段档位 */
    val STANDARD_FOCAL_STOPS_MM: List<Int> = listOf(13, 24, 35, 50, 75, 120)

    fun sanitizeZoomRatio(
        zoomRatio: Float,
        minZoom: Float = MIN_ZOOM_RATIO,
        maxZoom: Float = MAX_ZOOM_RATIO,
    ): Float {
        val safeMin = if (minZoom.isFinite()) minZoom.coerceIn(0.25f, MAX_ZOOM_RATIO) else MIN_ZOOM_RATIO
        val safeMax = if (maxZoom.isFinite()) maxZoom.coerceAtLeast(safeMin).coerceAtMost(MAX_ZOOM_RATIO) else MAX_ZOOM_RATIO
        if (!zoomRatio.isFinite()) {
            return 1f.coerceIn(safeMin, safeMax)
        }
        return zoomRatio.coerceIn(safeMin, safeMax)
    }

    fun zoomRatioToFocalLengthMm(zoomRatio: Float): Int {
        val safeZoom = sanitizeZoomRatio(zoomRatio)
        return (safeZoom * BASE_WIDE_FOCAL_LENGTH_MM)
            .roundToInt()
            .coerceIn(MIN_FOCAL_LENGTH_MM, MAX_FOCAL_LENGTH_MM)
    }

    fun focalLengthMmToZoomRatio(
        focalLengthMm: Float,
        minZoom: Float = MIN_ZOOM_RATIO,
        maxZoom: Float = MAX_ZOOM_RATIO,
    ): Float {
        val safeMin = if (minZoom.isFinite()) minZoom.coerceIn(0.25f, MAX_ZOOM_RATIO) else MIN_ZOOM_RATIO
        val safeMax = if (maxZoom.isFinite()) maxZoom.coerceAtLeast(safeMin).coerceAtMost(MAX_ZOOM_RATIO) else MAX_ZOOM_RATIO
        if (!focalLengthMm.isFinite()) {
            return 1f.coerceIn(safeMin, safeMax)
        }
        val clampedMm = focalLengthMm.coerceIn(MIN_FOCAL_LENGTH_MM.toFloat(), MAX_FOCAL_LENGTH_MM.toFloat())
        return (clampedMm / BASE_WIDE_FOCAL_LENGTH_MM).coerceIn(safeMin, safeMax)
    }

    fun formatFocalLengthMm(focalLengthMm: Int): String {
        val clamped = focalLengthMm.coerceIn(MIN_FOCAL_LENGTH_MM, MAX_FOCAL_LENGTH_MM)
        return "${clamped}mm"
    }

    fun formatZoomFocalLabel(zoomRatio: Float): String =
        formatFocalLengthMm(zoomRatioToFocalLengthMm(zoomRatio))

    fun formatZoomAndFocalCapsule(zoomRatio: Float, zoomLabel: String): String =
        "$zoomLabel · ${formatZoomFocalLabel(zoomRatio)}"

    fun nearestStandardFocalStopMm(focalLengthMm: Int): Int {
        val clamped = focalLengthMm.coerceIn(MIN_FOCAL_LENGTH_MM, MAX_FOCAL_LENGTH_MM)
        return STANDARD_FOCAL_STOPS_MM.minByOrNull { abs(it - clamped) } ?: 24
    }
}

/**
 * 硬件绑定世代护盾（Generation-Guarded Camera Session，支持 JVM 单元测试）：
 * - 每次重新绑定或释放相机时递增单调世代令牌；
 * - 任何过时的异步 `ProcessCameraProvider` 回调或双摄二段恢复回调将被自动丢弃，绝不污染新会话。
 */
class CameraBindingGenerationGuard {
    private val generation = AtomicLong(0L)

    val currentGeneration: Long
        get() = generation.get()

    fun nextGeneration(): Long = generation.incrementAndGet()

    fun invalidate(): Long = generation.incrementAndGet()

    fun isCurrent(token: Long): Boolean = token > 0L && token == generation.get()

    fun isStale(token: Long): Boolean = !isCurrent(token)

    fun shouldAcceptCallback(
        token: Long,
        expectedOwner: CameraSurfaceOwner,
        activeOwner: CameraSurfaceOwner,
    ): Boolean = isCurrent(token) &&
        expectedOwner == activeOwner &&
        activeOwner != CameraSurfaceOwner.NONE
}

/**
 * 三态闪光灯与前摄暖白屏幕补光纯计算契约（支持 JVM 单元测试）：
 * - 精准映射 [CameraFlashMode] 至 CameraX `ImageCapture.FLASH_MODE_OFF / AUTO / ON`；
 * - 前置自拍屏幕暖白补光判定：仅当前置镜头（`useFrontCamera == true`）且闪光灯为 `ON`，
 *   或为 `AUTO` 且处于暗光环境时触发屏幕暖白补光。
 */
object CameraFlashStrategyContract {
    /** 暗光环境照度默认阈值（lux）：低于或等于该值时，前摄 `AUTO` 触发屏幕暖白补光。 */
    const val DEFAULT_LOW_LIGHT_LUX_THRESHOLD: Float = 25f

    /** 前摄屏幕暖白补光色值（柔和暖白 `#FFF4E0`，避免冷白刺眼）。 */
    const val WARM_WHITE_SCREEN_FLASH_HEX: Long = 0xFFFFF4E0L

    fun toCameraXFlashMode(mode: CameraFlashMode): Int = when (mode) {
        CameraFlashMode.OFF -> ImageCapture.FLASH_MODE_OFF
        CameraFlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
        CameraFlashMode.ON -> ImageCapture.FLASH_MODE_ON
    }

    /**
     * 纯计算前摄屏幕暖白补光触发契约：
     * - 后置镜头永不触发屏幕补光；
     * - 前置镜头 + `OFF`：不触发；
     * - 前置镜头 + `ON`：必定触发；
     * - 前置镜头 + `AUTO`：仅在 `isLowLight == true`（暗光场景）时触发。
     */
    fun shouldTriggerFrontScreenFlash(
        useFrontCamera: Boolean,
        flashMode: CameraFlashMode,
        isLowLight: Boolean = false,
    ): Boolean {
        if (!useFrontCamera) return false
        return when (flashMode) {
            CameraFlashMode.OFF -> false
            CameraFlashMode.ON -> true
            CameraFlashMode.AUTO -> isLowLight
        }
    }

    /**
     * 基于环境光照度（lux）的前摄屏幕暖白补光纯计算重载：
     * - 对 `null` / `NaN` / `Infinity` 传感器读数安全判定为非暗光，避免误闪刺眼。
     */
    fun shouldTriggerFrontScreenFlash(
        useFrontCamera: Boolean,
        flashMode: CameraFlashMode,
        ambientLux: Float?,
        lowLightLuxThreshold: Float = DEFAULT_LOW_LIGHT_LUX_THRESHOLD,
    ): Boolean {
        if (!useFrontCamera) return false
        val safeThreshold = if (lowLightLuxThreshold.isFinite() && lowLightLuxThreshold >= 0f) {
            lowLightLuxThreshold
        } else {
            DEFAULT_LOW_LIGHT_LUX_THRESHOLD
        }
        val isLowLight = ambientLux != null &&
            ambientLux.isFinite() &&
            ambientLux >= 0f &&
            ambientLux <= safeThreshold
        return shouldTriggerFrontScreenFlash(
            useFrontCamera = useFrontCamera,
            flashMode = flashMode,
            isLowLight = isLowLight,
        )
    }
}

/**
 * 镜头绑定自动回退与异常恢复状态枚举。
 */
enum class CameraRecoveryStatus {
    HEALTHY,
    FALLBACK_ACTIVE,
    UNAVAILABLE,
    RETRYING,
}

/**
 * 结构化相机镜头恢复状态：
 * - 记录主选镜头、当前实际生效镜头、是否已发生自动回退、重试次数、用户可读中文轻提示与是否允许重试。
 */
data class CameraRecoveryState(
    val status: CameraRecoveryStatus = CameraRecoveryStatus.HEALTHY,
    val requestedFrontCamera: Boolean = false,
    val activeFrontCamera: Boolean = false,
    val didFallbackLens: Boolean = false,
    val retryCount: Int = 0,
    val userMessage: String? = null,
    val failureReason: String? = null,
    val canRetry: Boolean = false,
)

/**
 * 镜头绑定异常自动回退与重试纯 Kotlin 状态机契约（支持 JVM 单元测试）：
 * - 绑定主选镜头抛出异常或主选镜头不可用时，自动检测并尝试回退绑定另一侧可用镜头（如后摄失败自动切前摄）；
 * - 产出结构化 [CameraRecoveryState] 含中文轻提示与重试入口标记，杜绝静默黑屏卡死。
 */
object CameraLensRecoveryContract {
    const val FALLBACK_TO_FRONT_MESSAGE: String = "后置镜头暂不可用，已自动切换至前置镜头"
    const val FALLBACK_TO_BACK_MESSAGE: String = "前置镜头暂不可用，已自动切换至后置镜头"
    const val UNAVAILABLE_MESSAGE: String = "相机镜头暂时无法连接，轻触重试恢复取景"
    const val RETRYING_MESSAGE: String = "正在重新连接相机镜头"

    data class LensBindOutcome<T>(
        val boundValue: T?,
        val activeFrontCamera: Boolean,
        val recoveryState: CameraRecoveryState,
    )

    fun fallbackHintMessage(requestedFront: Boolean, activeFront: Boolean): String =
        if (!requestedFront && activeFront) {
            FALLBACK_TO_FRONT_MESSAGE
        } else {
            FALLBACK_TO_BACK_MESSAGE
        }

    fun healthyState(useFrontCamera: Boolean): CameraRecoveryState = CameraRecoveryState(
        status = CameraRecoveryStatus.HEALTHY,
        requestedFrontCamera = useFrontCamera,
        activeFrontCamera = useFrontCamera,
        didFallbackLens = false,
        retryCount = 0,
        userMessage = null,
        failureReason = null,
        canRetry = false,
    )

    fun markRetrying(current: CameraRecoveryState): CameraRecoveryState = current.copy(
        status = CameraRecoveryStatus.RETRYING,
        retryCount = (current.retryCount + 1).coerceAtLeast(1),
        userMessage = RETRYING_MESSAGE,
        canRetry = false,
    )

    fun markProviderFailure(
        requestedFront: Boolean,
        previousRetryCount: Int = 0,
        reason: String? = null,
    ): CameraRecoveryState = CameraRecoveryState(
        status = CameraRecoveryStatus.UNAVAILABLE,
        requestedFrontCamera = requestedFront,
        activeFrontCamera = requestedFront,
        didFallbackLens = false,
        retryCount = previousRetryCount.coerceAtLeast(0),
        userMessage = UNAVAILABLE_MESSAGE,
        failureReason = reason?.takeIf { it.isNotBlank() },
        canRetry = true,
    )

    /**
     * 执行带自动回退的镜头绑定决策：
     * 1. 若主选镜头可用，优先绑定主选镜头；成功则返回 `HEALTHY`；
     * 2. 若主选镜头绑定抛异常或不可用，则自动检测另一侧镜头并尝试回退绑定；
     * 3. 另一侧绑定成功返回 `FALLBACK_ACTIVE`（携带中文轻提示与 `canRetry = true`）；
     * 4. 若双侧均无法绑定，返回 `UNAVAILABLE`（携带中文轻提示与 `canRetry = true`），绝不静默卡死。
     */
    fun <T> executeBindWithFallback(
        requestedFront: Boolean,
        hasBackCamera: Boolean,
        hasFrontCamera: Boolean,
        previousRetryCount: Int = 0,
        tryBindLens: (useFront: Boolean) -> T,
    ): LensBindOutcome<T> {
        val safeRetryCount = previousRetryCount.coerceAtLeast(0)
        val hasRequested = if (requestedFront) hasFrontCamera else hasBackCamera
        val fallbackFront = !requestedFront
        val hasFallback = if (fallbackFront) hasFrontCamera else hasBackCamera
        val neitherReported = !hasBackCamera && !hasFrontCamera

        var primaryFailureReason: String? = null

        // 1. 主选镜头可用（或设备未正确上报 hasCamera 时兜底先试主选镜头）
        if (hasRequested || neitherReported) {
            val primaryResult = runCatching { tryBindLens(requestedFront) }
            if (primaryResult.isSuccess) {
                return LensBindOutcome(
                    boundValue = primaryResult.getOrNull(),
                    activeFrontCamera = requestedFront,
                    recoveryState = healthyState(requestedFront),
                )
            }
            val err = primaryResult.exceptionOrNull()
            primaryFailureReason = err?.message?.takeIf { it.isNotBlank() } ?: err?.javaClass?.simpleName
        } else {
            primaryFailureReason = "requested_lens_unavailable"
        }

        // 2. 自动检测并尝试回退至另一侧可用镜头
        if (hasFallback || neitherReported) {
            val fallbackResult = runCatching { tryBindLens(fallbackFront) }
            if (fallbackResult.isSuccess) {
                return LensBindOutcome(
                    boundValue = fallbackResult.getOrNull(),
                    activeFrontCamera = fallbackFront,
                    recoveryState = CameraRecoveryState(
                        status = CameraRecoveryStatus.FALLBACK_ACTIVE,
                        requestedFrontCamera = requestedFront,
                        activeFrontCamera = fallbackFront,
                        didFallbackLens = true,
                        retryCount = safeRetryCount,
                        userMessage = fallbackHintMessage(requestedFront, fallbackFront),
                        failureReason = primaryFailureReason,
                        canRetry = true,
                    ),
                )
            }
            val fallbackErr = fallbackResult.exceptionOrNull()
            val fallbackReason = fallbackErr?.message?.takeIf { it.isNotBlank() }
                ?: fallbackErr?.javaClass?.simpleName
            primaryFailureReason = listOfNotNull(primaryFailureReason, fallbackReason)
                .distinct()
                .joinToString(" | ")
                .ifBlank { null }
        }

        // 3. 双侧均绑定失败：结构化 UNAVAILABLE + 可重试入口
        return LensBindOutcome(
            boundValue = null,
            activeFrontCamera = requestedFront,
            recoveryState = CameraRecoveryState(
                status = CameraRecoveryStatus.UNAVAILABLE,
                requestedFrontCamera = requestedFront,
                activeFrontCamera = requestedFront,
                didFallbackLens = false,
                retryCount = safeRetryCount,
                userMessage = UNAVAILABLE_MESSAGE,
                failureReason = primaryFailureReason,
                canRetry = true,
            ),
        )
    }
}

/**
 * 胶片风格与 LUT 预设（由专业机身电光紫滚轮驱动，跨双形态持久化）。
 */
enum class FilmStyle(
    val code: String,
    val label: String,
    val baseKelvin: Int,
    val overlayTint: Color,
    val overlayAlpha: Float,
) {
    CLASSIC(
        code = "CLASSIC",
        label = "经典负片",
        baseKelvin = 4536,
        overlayTint = Color(0xFFFFE4C2),
        overlayAlpha = 0.05f,
    ),
    WES(
        code = "WES",
        label = "暖调胶彩",
        baseKelvin = 5200,
        overlayTint = Color(0xFFFFD18A),
        overlayAlpha = 0.11f,
    ),
    FUJI(
        code = "FUJI",
        label = "青绿日系",
        baseKelvin = 5600,
        overlayTint = Color(0xFF9BE7D8),
        overlayAlpha = 0.09f,
    ),
    BW(
        code = "B&W",
        label = "银盐黑白",
        baseKelvin = 4800,
        overlayTint = Color(0xFF1A1A1E),
        overlayAlpha = 0.24f,
    ),
}

/**
 * 跨形态共享的相机硬件会话：
 * - 持久化变焦、曝光补偿、闪光灯、前后镜头、手动/自动模式、胶片风格、权限与连拍保护；
 * - 通过 activeSurfaceOwner 与单调递增 bindGeneration 实现单活 Surface 安全交接，避免双 PreviewView 抢占黑屏。
 */
class CameraHardwareSession(
    initialHasPermission: Boolean = false,
    private val flashPreferences: SharedPreferences? = null,
) {
    var zoomRatio by mutableFloatStateOf(1f)
        private set

    var zoomRange by mutableStateOf(0.5f..5f)
        private set

    var hardwareZoomRange by mutableStateOf(0.5f..5f)
        private set

    var exposureIndex by mutableIntStateOf(0)
        private set

    var exposureRange by mutableStateOf(-6..6)
        private set

    var exposureStep by mutableFloatStateOf(1f / 3f)
        private set

    var exposureHardwareRange by mutableStateOf(ExposureCompensationContract.DEFAULT_HARDWARE_RANGE)
        private set

    var exposureSupported by mutableStateOf(true)
        private set

    /** Pro 相机光学取景器蚀刻构图参考线模式（默认收起，仅 Pro 模式生效，Pico 模式零侵入）。 */
    var viewfinderGridMode by mutableStateOf(ViewfinderGridMode.OFF)
        private set

    /** Pico 随身相机当前选中的画幅比例（默认 1:1，支持 1:1 / 3:4 / 4:3 / 16:9 自由切换并静默持久化）。 */
    var picoAspectRatio by mutableStateOf(CameraAspectRatioContract.DEFAULT_PICO_RATIO)
        private set

    /** Pro 专业相机当前选中的画幅比例（默认 3:4，支持 1:1 / 3:4 / 4:3 / 16:9 自由切换并静默持久化）。 */
    var proAspectRatio by mutableStateOf(CameraAspectRatioContract.DEFAULT_PRO_RATIO)
        private set

    /** 三态闪光灯模式（`OFF / AUTO / ON`），跨会话持久化记忆。 */
    var flashMode by mutableStateOf(CameraPreferenceContract.readFlashMode(flashPreferences))
        private set

    /** 向下兼容既有布尔读取：`AUTO` / `ON` 为 `true`，`OFF` 为 `false`。 */
    val flashEnabled: Boolean
        get() = flashMode.isFlashActive

    var useFrontCamera by mutableStateOf(false)
        private set

    var isManualMode by mutableStateOf(false)
        private set

    var styleIndex by mutableIntStateOf(0)
        private set

    var manualFocusNormalized by mutableFloatStateOf(0.5f)
        private set

    var manualFocusMinDiopters by mutableFloatStateOf(ManualFocusOpticsContract.DEFAULT_MIN_FOCUS_DIOPTERS)
        private set

    var manualFocusHardwareSupported by mutableStateOf(false)
        private set

    var manualFocusDiopters by mutableFloatStateOf(ManualFocusOpticsContract.mapNormalizedToDiopters(0.5f))
        private set

    /** Pro 相机长按光学 AE/AF 持久锁定状态（对标 Halide Mark II / Leica LUX，由 [CameraOpticalFramingCraftContract] 驱动）。 */
    var opticalAeAfLockState by mutableStateOf(OpticalAeAfLockState())
        private set

    var hasCameraPermission by mutableStateOf(initialHasPermission)
    var cameraAvailable by mutableStateOf(true)
        private set

    /** 镜头绑定异常自动回退与重试的结构化恢复状态。 */
    var recoveryState by mutableStateOf(CameraRecoveryState())
        private set

    var captureState by mutableStateOf(CameraCaptureState.IDLE)
        private set

    val isCapturing: Boolean
        get() = captureState != CameraCaptureState.IDLE

    var activeSurfaceOwner by mutableStateOf(CameraSurfaceOwner.NONE)
        private set

    var boundOwner by mutableStateOf(CameraSurfaceOwner.NONE)
        private set

    // ================= 前后置同框（Dual-Camera）跨形态持久化状态 =================
    var dualCameraEnabled by mutableStateOf(false)
        private set

    var dualCaptureMode by mutableStateOf(DualCaptureMode.DUAL_STAGE_SMART_CAPTURE)
        private set

    var dualCaptureCapability by mutableStateOf(DualCaptureCapability.DUAL_STAGE_SMART_CAPTURE)
        private set

    var targetRotationDegrees by mutableIntStateOf(0)
        private set

    val targetSurfaceRotation: Int
        get() = CaptureOrientationContract.degreesToSurfaceRotation(targetRotationDegrees)

    var dualLayoutShape by mutableStateOf(DualLayoutShape.SQUIRCLE)
        private set

    var dualPipAnchor by mutableStateOf(PipAnchor.TOP_END)
        private set

    var isCapturingDualStageTwo by mutableStateOf(false)
        private set

    var dualSwapGeneration by mutableIntStateOf(0)
        private set

    /** 双摄模式切换稳定窗与两段式顺序拍录超时自愈状态机（由 [DualCameraSeamlessHandoffAndCompositeContract] 驱动）。 */
    var dualHandoffState by mutableStateOf(DualCaptureHandoffState())
        private set

    /** 最近一次双摄形态切换（`SINGLE ↔ PIP ↔ SPLIT`）单调时间戳（毫秒），用于 `200ms` 快门防误触稳定窗。 */
    var lastDualModeSwitchedAtMs by mutableStateOf(0L)
        private set

    /** 分时双摄降级模式下用于副取景框展示的最近一次另一侧镜头预览帧。 */
    var lastSecondaryPreviewBitmap by mutableStateOf<Bitmap?>(null)
        private set

    /** 相机 `ProcessCameraProvider` 冷启动静默预热状态机（由 [CameraWarmupAndHandoffContract] 驱动）。 */
    var warmupState by mutableStateOf(
        CameraWarmupState(
            phase = if (prewarmedProviderRef.get() != null) CameraWarmupPhase.READY else CameraWarmupPhase.COLD,
            hasCameraPermission = initialHasPermission,
        ),
    )
        private set

    /** 切镜与重建视觉交接状态机（由 [CameraWarmupAndHandoffContract] 驱动）。 */
    var handoffState by mutableStateOf(LensSwitchHandoffState())
        private set

    /** 当前主取景器 `PreviewView.previewStreamState` 是否已进入 `STREAMING` 实时帧流。 */
    var isPreviewStreaming by mutableStateOf(false)
        private set

    /** 最近一次画幅比例切换单调时间戳（毫秒），供 `CameraShutterMorphGuardSpec` 保护快门零错画幅。 */
    @Volatile
    var lastAspectRatioChangedAtMs: Long = 0L
        private set

    /** 当前排队中的 CameraX 延迟释放护盾快照（仅在 `DEFER_WITH_GRACE_WINDOW` 缓冲窗内非空）。 */
    var pendingReleaseSpec by mutableStateOf<CameraReleaseGraceWindowSpec?>(null)
        private set

    /** 当前是否正处于可取消的 CameraX 退场延迟释放缓冲窗内。 */
    val hasPendingDeferredRelease: Boolean
        get() = pendingReleaseJob?.isActive == true &&
            pendingReleaseSpec?.strategy == CameraReleaseStrategy.DEFER_WITH_GRACE_WINDOW

    private var boundCamera: Camera? = null
    private var boundSecondaryCamera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var secondaryImageCapture: ImageCapture? = null
    private var boundProvider: ProcessCameraProvider? = null
    private var boundPreviewViewRef: PreviewView? = null
    private var boundSecondaryPreviewViewRef: PreviewView? = null
    private var boundUseFrontCamera: Boolean = false
    private var boundDualCameraEnabled: Boolean = false
    private var pendingReleaseJob: Job? = null
    private val bindingGuard = CameraBindingGenerationGuard()
    private var captureStartedAtMs: Long = 0L
    private var lastDispatchedHwZoom: Float = Float.NaN
    private var lastZoomDispatchAtMs: Long = 0L
    private var lastConcurrentBindFailed: Boolean = false
    private data class LastBindRequest(
        val owner: CameraSurfaceOwner,
        val context: Context,
        val lifecycleOwner: LifecycleOwner,
        val previewView: PreviewView,
        val secondaryPreviewView: PreviewView?,
    )

    private var lastBindRequest: LastBindRequest? = null
    private var lastKnownCacheDir: File? = null

    /**
     * 接入物理重力传感器角度，经 ±15° 滞回量化为 0°/90°/180°/270° 并同步至主/副 `ImageCapture.targetRotation`。
     */
    fun updateDeviceOrientationDegrees(rawDegrees: Int): Int {
        val nextDegrees = CaptureOrientationContract.quantizeOrientationWithHysteresis(
            rawDegrees = rawDegrees,
            currentRotationDegrees = targetRotationDegrees,
        )
        if (nextDegrees != targetRotationDegrees) {
            targetRotationDegrees = nextDegrees
            val rot = CaptureOrientationContract.degreesToSurfaceRotation(nextDegrees)
            runCatching { imageCapture?.targetRotation = rot }
            runCatching { secondaryImageCapture?.targetRotation = rot }
        }
        return targetRotationDegrees
    }

    /**
     * 中途退出或释放会话时清理缓存目录中残留的双摄前/后摄临时缓冲文件。
     */
    fun cleanupDualTempBuffers(cacheDir: File? = lastKnownCacheDir): Int {
        return DualCameraResilienceContract.cleanupOrphanDualTempBuffers(cacheDir)
    }

    fun dualUiState(): DualCameraUiState = DualCameraUiState(
        enabled = dualCameraEnabled,
        captureMode = dualCaptureMode,
        layoutShape = dualLayoutShape,
        pipAnchor = dualPipAnchor,
        primaryIsFront = useFrontCamera,
        isCapturingStageTwo = isCapturingDualStageTwo,
        swapGeneration = dualSwapGeneration,
    )

    fun toggleDualCamera() {
        dualCameraEnabled = !dualCameraEnabled
        if (!dualCameraEnabled) {
            isCapturingDualStageTwo = false
            boundSecondaryCamera = null
            secondaryImageCapture = null
        }
        recordDualModeSwitch()
        if (boundOwner != CameraSurfaceOwner.NONE && hasCameraPermission) {
            beginLensSwitchHandoff(currentLensId())
        }
    }

    fun updateDualCameraEnabled(enabled: Boolean) {
        if (dualCameraEnabled == enabled) return
        dualCameraEnabled = enabled
        if (!enabled) {
            isCapturingDualStageTwo = false
            boundSecondaryCamera = null
            secondaryImageCapture = null
        }
        recordDualModeSwitch()
        if (boundOwner != CameraSurfaceOwner.NONE && hasCameraPermission) {
            beginLensSwitchHandoff(currentLensId())
        }
    }

    fun updateDualLayoutShape(shape: DualLayoutShape) {
        val prevMode = DualCameraSeamlessHandoffAndCompositeContract.resolveDualViewMode(
            dualCameraEnabled = dualCameraEnabled,
            layoutShape = dualLayoutShape,
        )
        dualLayoutShape = shape
        val nextMode = DualCameraSeamlessHandoffAndCompositeContract.resolveDualViewMode(
            dualCameraEnabled = dualCameraEnabled,
            layoutShape = dualLayoutShape,
        )
        if (prevMode != nextMode) {
            recordDualModeSwitch()
        }
    }

    fun cycleDualLayoutShape(): DualLayoutShape {
        val nextShape = dualLayoutShape.next()
        updateDualLayoutShape(nextShape)
        return dualLayoutShape
    }

    fun canFireShutterForDualMode(nowMs: Long = safeElapsedRealtimeMs()): Boolean {
        return DualCameraSeamlessHandoffAndCompositeContract.canFireShutterAfterModeSwitch(
            modeSwitchedAtMs = lastDualModeSwitchedAtMs,
            nowMs = nowMs,
        )
    }

    fun abortDualCaptureOnLifecycleExit(cacheDir: File? = lastKnownCacheDir) {
        val decision = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
            state = dualHandoffState,
            event = DualCaptureHandoffEvent.LifecyclePauseOrExit(safeElapsedRealtimeMs()),
        )
        dualHandoffState = decision.state
        isCapturingDualStageTwo = false
        if (decision.shouldAbortAndCleanupTempBuffers) {
            cleanupDualTempBuffers(cacheDir)
        }
    }

    private fun recordDualModeSwitch(nowMs: Long = safeElapsedRealtimeMs()) {
        val targetMode = DualCameraSeamlessHandoffAndCompositeContract.resolveDualViewMode(
            dualCameraEnabled = dualCameraEnabled,
            layoutShape = dualLayoutShape,
        )
        val decision = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
            state = dualHandoffState,
            event = DualCaptureHandoffEvent.ModeSwitched(
                targetMode = targetMode,
                nowMs = nowMs,
            ),
        )
        dualHandoffState = decision.state
        lastDualModeSwitchedAtMs = nowMs
        if (decision.shouldAbortAndCleanupTempBuffers) {
            isCapturingDualStageTwo = false
            cleanupDualTempBuffers(lastKnownCacheDir)
        }
    }

    private fun safeElapsedRealtimeMs(): Long =
        runCatching { SystemClock.elapsedRealtime() }.getOrElse { System.currentTimeMillis() }

    fun updateDualPipAnchor(anchor: PipAnchor) {
        dualPipAnchor = anchor
    }

    val dualPipCorner: PipCorner
        get() = PipCorner.fromPipAnchor(dualPipAnchor)

    val dualPipNormalizedCorner: PipNormalizedCorner
        get() = DualPipPhysicsContract.computeNormalizedCorner(dualPipCorner)

    /** 同框模式下主副画面一键互换（驱动物理弹簧动画并同步翻转主镜头朝向）。 */
    fun swapDualPrimarySecondary() {
        if (CameraOpticalFramingCraftContract.shouldAutoUnlockOnLensOrModeChange(
                state = opticalAeAfLockState,
                lensChanged = true,
            )
        ) {
            unlockAeAf(cancelHardwareFocus = true)
        }
        useFrontCamera = !useFrontCamera
        dualSwapGeneration++
        if (boundOwner != CameraSurfaceOwner.NONE && hasCameraPermission) {
            beginLensSwitchHandoff(currentLensId())
        }
    }

    val currentStyle: FilmStyle
        get() = FilmStyle.entries[styleIndex.coerceIn(0, FilmStyle.entries.lastIndex)]

    val exposureEv: Float
        get() = ExposureCompensationContract.hardwareIndexToEv(exposureIndex, exposureHardwareRange)

    fun formattedExposureEvLabel(): String =
        ExposureCompensationContract.formatEvLabel(exposureEv)

    fun cycleViewfinderGridMode(): ViewfinderGridMode {
        viewfinderGridMode = viewfinderGridMode.next()
        return viewfinderGridMode
    }

    fun updateViewfinderGridMode(mode: ViewfinderGridMode) {
        viewfinderGridMode = mode
    }

    /** 返回当前形态（Pro 或 Pico）生效的目标画幅比例。 */
    fun activeAspectRatio(inProMode: Boolean): CameraAspectRatio =
        if (inProMode) proAspectRatio else picoAspectRatio

    /** 循环切换 Pico 随身相机画幅比例（1:1 → 3:4 → 4:3 → 16:9 → 1:1）。 */
    fun cyclePicoAspectRatio(): CameraAspectRatio {
        picoAspectRatio = CameraAspectRatioContract.nextRatio(picoAspectRatio)
        lastAspectRatioChangedAtMs = monotonicNowMs()
        if (CameraOpticalFramingCraftContract.shouldAutoUnlockOnLensOrModeChange(
                state = opticalAeAfLockState,
                aspectChanged = true,
            )
        ) {
            unlockAeAf(cancelHardwareFocus = true)
        }
        return picoAspectRatio
    }

    /** 循环切换 Pro 专业相机画幅比例（3:4 → 4:3 → 16:9 → 1:1 → 3:4）。 */
    fun cycleProAspectRatio(): CameraAspectRatio {
        proAspectRatio = CameraAspectRatioContract.nextRatio(proAspectRatio)
        lastAspectRatioChangedAtMs = monotonicNowMs()
        if (CameraOpticalFramingCraftContract.shouldAutoUnlockOnLensOrModeChange(
                state = opticalAeAfLockState,
                aspectChanged = true,
            )
        ) {
            unlockAeAf(cancelHardwareFocus = true)
        }
        return proAspectRatio
    }

    fun updatePicoAspectRatio(ratio: CameraAspectRatio) {
        if (picoAspectRatio == ratio) return
        picoAspectRatio = ratio
        lastAspectRatioChangedAtMs = monotonicNowMs()
        if (CameraOpticalFramingCraftContract.shouldAutoUnlockOnLensOrModeChange(
                state = opticalAeAfLockState,
                aspectChanged = true,
            )
        ) {
            unlockAeAf(cancelHardwareFocus = true)
        }
    }

    fun updateProAspectRatio(ratio: CameraAspectRatio) {
        if (proAspectRatio == ratio) return
        proAspectRatio = ratio
        lastAspectRatioChangedAtMs = monotonicNowMs()
        if (CameraOpticalFramingCraftContract.shouldAutoUnlockOnLensOrModeChange(
                state = opticalAeAfLockState,
                aspectChanged = true,
            )
        ) {
            unlockAeAf(cancelHardwareFocus = true)
        }
    }

    /**
     * 冷启动静默恢复持久化的拨盘偏好（Pro 胶片、构图参考线开关、双摄形态/PiP 停靠角与 Pico/Pro 画幅比例），
     * 并强制将瞬时曝光补偿 EV 归零、手动对焦回归 AF，符合 Leica / Halide 专业开机习惯。
     */
    fun applyInitialPreferenceState(initialState: CameraSessionInitialState) {
        val filmIdx = FilmStyle.entries.indexOfFirst {
            it.code.equals(initialState.proFilmStockId, ignoreCase = true)
        }
        styleIndex = if (filmIdx >= 0) filmIdx else 0
        viewfinderGridMode = if (initialState.proCompositionGridEnabled) {
            ViewfinderGridMode.RULE_OF_THIRDS
        } else {
            ViewfinderGridMode.OFF
        }
        dualLayoutShape = DualLayoutShape.entries.firstOrNull {
            it.name.equals(initialState.dualCameraLayoutName, ignoreCase = true)
        } ?: DualLayoutShape.SQUIRCLE
        dualPipAnchor = PipAnchor.entries.firstOrNull {
            it.name.equals(initialState.dualPipCornerName, ignoreCase = true)
        } ?: PipAnchor.TOP_END
        picoAspectRatio = CameraAspectRatioContract.fromIdOrDefault(
            raw = initialState.picoAspectRatioId,
            default = CameraAspectRatioContract.DEFAULT_PICO_RATIO,
        )
        proAspectRatio = CameraAspectRatioContract.fromIdOrDefault(
            raw = initialState.proAspectRatioId,
            default = CameraAspectRatioContract.DEFAULT_PRO_RATIO,
        )
        val initialFlashMode = CameraPreferenceContract.parseFlashMode(initialState.flashModeName)
        if (!CameraPreferenceContract.hasPersistedFlashMode(flashPreferences) ||
            initialFlashMode != CameraPreferenceContract.DEFAULT_FLASH_MODE
        ) {
            flashMode = initialFlashMode
            applyFlashModeToCapture()
        }
        resetTransientSessionControls()
    }

    /**
     * 每次重新进入相机时安全复位瞬时参数：曝光补偿归 `0.0 EV`、手动对焦回归自动对焦 `AF`，
     * 防止上次临时调参导致下次随手拍过曝或失焦。
     */
    fun resetTransientSessionControls() {
        updateExposure(CameraPreferenceContract.DEFAULT_INITIAL_EXPOSURE_INDEX)
        isManualMode = CameraPreferenceContract.DEFAULT_INITIAL_MANUAL_FOCUS_ENABLED
        manualFocusNormalized = CameraPreferenceContract.DEFAULT_INITIAL_MANUAL_FOCUS_NORMALIZED
        manualFocusDiopters = ManualFocusOpticsContract.mapNormalizedToDiopters(
            normalized = manualFocusNormalized,
            minFocusDiopters = manualFocusMinDiopters,
        )
        unlockAeAf(cancelHardwareFocus = true)
        clearHardwareManualFocusOverride()
    }

    /**
     * 更新当前允许持有 CameraX Surface 的唯一活跃形态：
     * - 切回活跃形态时立即取消缓冲窗内待释放任务并零延迟复用已绑定会话；
     * - 切至 `NONE` 且提供 `releaseScope` 时经 [CameraLifecycleAndDismissPhysicsContract.resolveReleaseGraceWindow]
     *   按 `320ms` 延迟释放护盾或后台/热降级/低内存 `FORCE_IMMEDIATE` 瞬时释放。
     */
    fun updateActiveOwner(
        owner: CameraSurfaceOwner,
        releaseScope: CoroutineScope? = null,
        isAppForeground: Boolean = true,
        isThermalGuard: Boolean = false,
        isLowMemory: Boolean = false,
    ) {
        if (owner != CameraSurfaceOwner.NONE) {
            cancelPendingRelease()
        }
        if (activeSurfaceOwner == owner) return
        activeSurfaceOwner = owner
        if (owner == CameraSurfaceOwner.NONE && boundOwner != CameraSurfaceOwner.NONE) {
            if (releaseScope != null) {
                requestGracefulRelease(
                    owner = boundOwner,
                    scope = releaseScope,
                    trigger = CameraReleaseTrigger.DISMISS_TO_GALLERY,
                    isAppForeground = isAppForeground,
                    isThermalGuard = isThermalGuard,
                    isLowMemory = isLowMemory,
                )
            } else {
                forceImmediateRelease(CameraReleaseTrigger.DISMISS_TO_GALLERY)
            }
        }
    }

    /**
     * 取消排队中的 CameraX 延迟释放任务并返回缓冲窗重入复用决策。
     */
    fun cancelPendingRelease(nowMs: Long = monotonicNowMs()): CameraReleaseGraceWindowSpec {
        val reentrySpec = CameraLifecycleAndDismissPhysicsContract.resolveReentryDuringGraceWindow(
            pendingSpec = pendingReleaseSpec,
            hasBoundSession = boundOwner != CameraSurfaceOwner.NONE && boundCamera != null,
            nowMs = nowMs,
        )
        pendingReleaseJob?.cancel()
        pendingReleaseJob = null
        pendingReleaseSpec = null
        return reentrySpec
    }

    /**
     * 经 [CameraLifecycleAndDismissPhysicsContract.resolveReleaseGraceWindow] 仲裁 CameraX 释放策略：
     * - 前台健康退场启用 `320ms` 延迟释放缓冲窗，避免退场动画首帧同步 `unbindAll()` 掉帧；
     * - 退后台、低内存或热降级立即 `FORCE_IMMEDIATE` 旁路缓冲窗瞬时释放。
     */
    fun requestGracefulRelease(
        owner: CameraSurfaceOwner,
        scope: CoroutineScope,
        trigger: CameraReleaseTrigger = CameraReleaseTrigger.DISMISS_TO_GALLERY,
        isAppForeground: Boolean = true,
        isThermalGuard: Boolean = false,
        isLowMemory: Boolean = false,
        nowMs: Long = monotonicNowMs(),
    ): CameraReleaseGraceWindowSpec {
        val spec = CameraLifecycleAndDismissPhysicsContract.resolveReleaseGraceWindow(
            trigger = trigger,
            isAppForeground = isAppForeground,
            isLowMemory = isLowMemory,
            isThermalGuard = isThermalGuard,
            nowMs = nowMs,
        )
        pendingReleaseJob?.cancel()
        pendingReleaseJob = null
        if (spec.shouldUnbindImmediately) {
            pendingReleaseSpec = null
            if (trigger == CameraReleaseTrigger.DISMISS_TO_GALLERY) {
                unbindSurface(owner)
            } else {
                releaseCurrentBinding()
            }
            return spec
        }
        pendingReleaseSpec = spec
        pendingReleaseJob = scope.launch {
            delay(spec.graceWindowMs)
            if (activeSurfaceOwner == CameraSurfaceOwner.NONE && pendingReleaseSpec === spec) {
                pendingReleaseSpec = null
                pendingReleaseJob = null
                unbindSurface(owner)
            }
        }
        return spec
    }

    /**
     * 后台态（`ON_PAUSE`/`ON_STOP`/`ON_DESTROY`）、低内存或热降级强制瞬时释放入口：
     * 旁路延迟缓冲窗，立即取消待释放任务并同步释放全部 CameraX 硬件资源。
     */
    fun forceImmediateRelease(
        trigger: CameraReleaseTrigger = CameraReleaseTrigger.LIFECYCLE_ON_STOP,
    ): CameraReleaseGraceWindowSpec {
        val spec = CameraLifecycleAndDismissPhysicsContract.resolveReleaseGraceWindow(
            trigger = trigger,
            isAppForeground = false,
            isLowMemory = trigger == CameraReleaseTrigger.LOW_MEMORY,
            isThermalGuard = trigger == CameraReleaseTrigger.THERMAL_GUARD,
            nowMs = monotonicNowMs(),
        )
        pendingReleaseJob?.cancel()
        pendingReleaseJob = null
        pendingReleaseSpec = null
        releaseCurrentBinding()
        return spec
    }

    private fun monotonicNowMs(): Long =
        runCatching { android.os.SystemClock.elapsedRealtime() }
            .getOrElse { System.currentTimeMillis() }

    /**
     * 当前是否允许响应快门点击（`IDLE` 或已超过安全超时阈值时可自动复位放行）。
     */
    fun canAcceptShutterTap(): Boolean {
        if (CameraCaptureStateMachineContract.canAcceptShutterTap(captureState)) return true
        if (CameraCaptureStateMachineContract.isTimedOut(captureStartedAtMs, monotonicNowMs())) {
            resetCaptureOnError()
            return true
        }
        return false
    }

    /**
     * 安全尝试获取拍照锁（状态机防重入 + 超时自动复位兜底，绝不锁死）。
     */
    fun tryBeginCapture(): Boolean {
        val nowMs = monotonicNowMs()
        if (!CameraCaptureStateMachineContract.canAcceptShutterTap(captureState)) {
            if (CameraCaptureStateMachineContract.isTimedOut(captureStartedAtMs, nowMs)) {
                resetCaptureOnError()
            } else {
                return false
            }
        }
        val (nextState, accepted) = CameraCaptureStateMachineContract.beginCapture(captureState)
        if (!accepted) return false
        captureState = nextState
        captureStartedAtMs = nowMs
        return true
    }

    /**
     * 硬件抓拍完成，进入成片裁剪/双摄合成处理阶段（`CAPTURING -> PROCESSING`）。
     */
    fun markCaptureProcessing(): Boolean {
        val (nextState, moved) = CameraCaptureStateMachineContract.beginProcessing(captureState)
        if (moved) {
            captureState = nextState
        }
        return moved
    }

    fun finishCapture() {
        captureState = CameraCaptureStateMachineContract.completeCapture(captureState)
        captureStartedAtMs = 0L
        isCapturingDualStageTwo = false
    }

    /**
     * 异常、取消或生命周期中断时的安全复位入口，保证快门状态机回到 `IDLE`。
     */
    fun resetCaptureOnError() {
        captureState = CameraCaptureStateMachineContract.resetOnErrorOrTimeout(captureState)
        captureStartedAtMs = 0L
        isCapturingDualStageTwo = false
    }

    /**
     * 三态闪光灯循环切换（`OFF → AUTO → ON → OFF`），自动持久化至 `SharedPreferences` 并同步至 CameraX `ImageCapture`。
     */
    fun cycleFlashMode(): CameraFlashMode {
        val nextMode = CameraPreferenceContract.cycleFlashMode(flashMode)
        setFlashMode(nextMode)
        return flashMode
    }

    /** 设置指定三态闪光灯模式并持久化记忆。 */
    @JvmName("updateFlashMode")
    fun setFlashMode(mode: CameraFlashMode) {
        if (flashMode == mode) return
        flashMode = mode
        CameraPreferenceContract.writeFlashMode(flashPreferences, mode)
        applyFlashModeToCapture()
    }

    /** 向下兼容既有点击入口：按三态循环切换 `OFF → AUTO → ON → OFF`。 */
    fun toggleFlash() {
        cycleFlashMode()
    }

    /** 向下兼容既有布尔开关调用（`true -> ON`，`false -> OFF`）。 */
    fun setFlash(enabled: Boolean) {
        setFlashMode(CameraFlashMode.fromLegacyBoolean(enabled))
    }

    /** 暴露当前会话前摄暖白屏幕补光纯计算契约（前置镜头且 `ON` 或暗光 `AUTO` 时返回 `true`）。 */
    fun shouldTriggerFrontScreenFlash(isLowLight: Boolean = false): Boolean =
        CameraFlashStrategyContract.shouldTriggerFrontScreenFlash(
            useFrontCamera = useFrontCamera,
            flashMode = flashMode,
            isLowLight = isLowLight,
        )

    /** 基于环境光照度（lux）的前摄暖白屏幕补光纯计算契约。 */
    fun shouldTriggerFrontScreenFlash(
        ambientLux: Float?,
        lowLightLuxThreshold: Float = CameraFlashStrategyContract.DEFAULT_LOW_LIGHT_LUX_THRESHOLD,
    ): Boolean = CameraFlashStrategyContract.shouldTriggerFrontScreenFlash(
        useFrontCamera = useFrontCamera,
        flashMode = flashMode,
        ambientLux = ambientLux,
        lowLightLuxThreshold = lowLightLuxThreshold,
    )

    /** 当前闪光灯模式映射为 CameraX `ImageCapture.FLASH_MODE_*` 常量。 */
    fun currentCameraXFlashMode(): Int =
        CameraFlashStrategyContract.toCameraXFlashMode(flashMode)

    /**
     * 触发镜头绑定重试入口：
     * - 当处于 `UNAVAILABLE` 或 `FALLBACK_ACTIVE` 状态时，重新触发最近一次 Surface 绑定；
     * - 若之前因主选镜头异常回退至另一侧镜头，重试时会优先尝试恢复用户原选镜头；
     * - 返回 `true` 表示已成功发起重试，`false` 表示无权限或当前无活跃绑定上下文。
     */
    fun retryCameraBind(): Boolean {
        if (!hasCameraPermission) return false
        val req = lastBindRequest ?: return false
        if (activeSurfaceOwner != req.owner) return false
        val previousState = recoveryState
        recoveryState = CameraLensRecoveryContract.markRetrying(previousState)
        if (previousState.didFallbackLens) {
            useFrontCamera = previousState.requestedFrontCamera
        }
        bindSurfaceInternal(
            owner = req.owner,
            context = req.context,
            lifecycleOwner = req.lifecycleOwner,
            previewView = req.previewView,
            secondaryPreviewView = req.secondaryPreviewView,
            forceRebind = true,
        )
        return true
    }

    /** 清除可忽略的恢复轻提示（保留底层状态信息）。 */
    fun dismissRecoveryHint() {
        if (recoveryState.userMessage != null) {
            recoveryState = recoveryState.copy(userMessage = null)
        }
    }

    fun toggleLens() {
        if (CameraOpticalFramingCraftContract.shouldAutoUnlockOnLensOrModeChange(
                state = opticalAeAfLockState,
                lensChanged = true,
            )
        ) {
            unlockAeAf(cancelHardwareFocus = true)
        }
        useFrontCamera = !useFrontCamera
        if (boundOwner != CameraSurfaceOwner.NONE && hasCameraPermission) {
            beginLensSwitchHandoff(currentLensId())
        }
    }

    /** 生成当前镜头与双摄组合标识，供切镜光学帘交接状态机追踪。 */
    fun currentLensId(): String {
        val modePart = if (dualCameraEnabled) "dual" else "single"
        val facingPart = if (useFrontCamera) "front" else "back"
        return "${modePart}_${facingPart}"
    }

    /**
     * 静默异步预热进程级 `ProcessCameraProvider`：
     * - 严格经 [CameraWarmupAndHandoffContract.shouldTriggerPrewarm] 门控（无权限或退后台零弹窗、零异常）；
     * - 通过 [runSuspendCatching] 严格放行 `CancellationException`，被取消时安全回退避免状态卡死在 `WARMING`；
     * - 预热完成后缓存实例供 [bindSurface] 零等待直接复用。
     */
    suspend fun prewarmProviderAsync(
        context: Context,
        isAppForeground: Boolean,
        nowMs: Long = monotonicNowMs(),
    ): Boolean {
        if (!hasCameraPermission || !isAppForeground) {
            if (!hasCameraPermission && warmupState.hasCameraPermission) {
                warmupState = warmupState.copy(hasCameraPermission = false)
            }
            return false
        }
        val cached = prewarmedProviderRef.get()
        if (cached != null) {
            if (warmupState.phase != CameraWarmupPhase.READY || !warmupState.hasCameraPermission) {
                warmupState = CameraWarmupAndHandoffContract.markReady(
                    state = warmupState,
                    hasCameraPermission = true,
                    nowMs = nowMs,
                )
            }
            return true
        }
        if (!CameraWarmupAndHandoffContract.shouldTriggerPrewarm(
                state = warmupState,
                hasCameraPermission = hasCameraPermission,
                isAppForeground = isAppForeground,
                nowMs = nowMs,
            )
        ) {
            return false
        }

        warmupState = CameraWarmupAndHandoffContract.markWarming(
            state = warmupState,
            hasCameraPermission = true,
            nowMs = nowMs,
        )
        val appContext = context.applicationContext ?: context
        return try {
            val result = runSuspendCatching {
                awaitCameraProvider(appContext)
            }
            val provider = result.getOrNull()
            val doneMs = monotonicNowMs()
            if (provider != null) {
                prewarmedProviderRef.set(provider)
                warmupState = CameraWarmupAndHandoffContract.markReady(
                    state = warmupState,
                    hasCameraPermission = hasCameraPermission,
                    nowMs = doneMs,
                )
                true
            } else {
                warmupState = CameraWarmupAndHandoffContract.markFailed(
                    state = warmupState,
                    hasCameraPermission = hasCameraPermission,
                    nowMs = doneMs,
                )
                false
            }
        } finally {
            if (warmupState.phase == CameraWarmupPhase.WARMING) {
                warmupState = CameraWarmupAndHandoffContract.recoverFromCancellation(
                    state = warmupState,
                    hasCameraPermission = hasCameraPermission,
                )
            }
        }
    }

    private suspend fun awaitCameraProvider(appContext: Context): ProcessCameraProvider =
        suspendCancellableCoroutine { cont ->
            val future = ProcessCameraProvider.getInstance(appContext)
            val executor = ContextCompat.getMainExecutor(appContext)
            future.addListener(
                {
                    if (!cont.isActive) return@addListener
                    try {
                        cont.resume(future.get())
                    } catch (t: Throwable) {
                        cont.resumeWithException(t)
                    }
                },
                executor,
            )
        }

    /**
     * 拉起切镜/重建 `#010102` 纯黑光学快门帘，遮蔽 Surface 重建瞬间的绿帧与半帧拉伸伪影。
     */
    fun beginLensSwitchHandoff(
        targetLensId: String = currentLensId(),
        nowMs: Long = monotonicNowMs(),
    ) {
        if (!hasCameraPermission) return
        isPreviewStreaming = false
        handoffState = CameraWarmupAndHandoffContract.beginHandoff(
            targetLensId = targetLensId,
            nowMs = nowMs,
        )
    }

    /**
     * 响应主取景器 `PreviewView.previewStreamState` 实时变化并在满足最小稳定窗时锁定首帧。
     */
    fun onPreviewStreamStateChanged(
        streamState: PreviewView.StreamState,
        nowMs: Long = monotonicNowMs(),
    ) {
        val streaming = streamState == PreviewView.StreamState.STREAMING
        isPreviewStreaming = streaming
        if (handoffState.phase == LensSwitchHandoffPhase.SWITCHING_CURTAIN &&
            CameraWarmupAndHandoffContract.shouldReleaseHandoffCurtain(
                state = handoffState,
                isStreamStreaming = streaming,
                nowMs = nowMs,
            )
        ) {
            handoffState = CameraWarmupAndHandoffContract.markFirstFrameLocked(handoffState)
        }
    }

    /**
     * 评估当前光学快门帘是否已满足释放条件（首帧 `STREAMING` + 110ms 最小稳定窗，或 1.4s 兜底超时）。
     */
    fun evaluateHandoffCurtainRelease(nowMs: Long = monotonicNowMs()): Boolean {
        if (handoffState.phase != LensSwitchHandoffPhase.SWITCHING_CURTAIN) return true
        val shouldRelease = CameraWarmupAndHandoffContract.shouldReleaseHandoffCurtain(
            state = handoffState,
            isStreamStreaming = isPreviewStreaming,
            nowMs = nowMs,
        )
        if (shouldRelease) {
            handoffState = CameraWarmupAndHandoffContract.markFirstFrameLocked(handoffState)
        }
        return shouldRelease
    }

    /**
     * 光学快门帘物理弹簧完全收起后复位至正常实时取景态。
     */
    fun settleHandoffToLive() {
        handoffState = CameraWarmupAndHandoffContract.settleToLive(handoffState)
    }

    fun toggleManualMode() {
        isManualMode = !isManualMode
        if (isManualMode && CameraOpticalFramingCraftContract.shouldAutoUnlockOnLensOrModeChange(
                state = opticalAeAfLockState,
                manualFocusEnabled = true,
            )
        ) {
            unlockAeAf(cancelHardwareFocus = false)
        }
        if (!isManualMode) {
            clearHardwareManualFocusOverride()
        }
    }

    fun selectStyle(index: Int) {
        val count = FilmStyle.entries.size
        styleIndex = ((index % count) + count) % count
    }

    fun stepStyle(delta: Int) {
        selectStyle(styleIndex + delta)
    }

    /**
     * 更新硬件实际支持的变焦区间（兼容单镜头与模拟器：若硬件上限接近下限，UI 仍保持 1.0×..5.0× 灵敏交互，硬件调用安全钳位）。
     */
    fun configureHardwareZoomRange(minZoom: Float, maxZoom: Float) {
        val safeMin = minZoom.coerceAtLeast(0.5f)
        val safeMax = maxZoom.coerceAtLeast(safeMin)
        hardwareZoomRange = safeMin..safeMax
        val uiMin = safeMin.coerceAtMost(1f)
        val uiMax = if (safeMax <= uiMin + 0.05f) {
            5f
        } else {
            safeMax.coerceIn(1f, 8f)
        }
        zoomRange = uiMin..uiMax
        zoomRatio = zoomRatio.coerceIn(zoomRange.start, zoomRange.endInclusive)
        lastDispatchedHwZoom = Float.NaN
        lastZoomDispatchAtMs = 0L
        val hwClamped = zoomRatio.coerceIn(hardwareZoomRange.start, hardwareZoomRange.endInclusive)
        dispatchHardwareZoom(hwClamped, force = true)
    }

    fun updateZoom(ratio: Float, forceHardwareSync: Boolean = false) {
        val clamped = ratio.coerceIn(zoomRange.start, zoomRange.endInclusive)
        zoomRatio = clamped
        val hwClamped = clamped.coerceIn(hardwareZoomRange.start, hardwareZoomRange.endInclusive)
        dispatchHardwareZoom(hwClamped, force = forceHardwareSync)
    }

    /** 拖拽结束时强制同步最终硬件焦段，确保松手定格 100% 精准。 */
    fun flushPendingZoom() {
        val hwClamped = zoomRatio.coerceIn(hardwareZoomRange.start, hardwareZoomRange.endInclusive)
        dispatchHardwareZoom(hwClamped, force = true)
    }

    private fun dispatchHardwareZoom(hwClamped: Float, force: Boolean) {
        val cam = boundCamera ?: return
        val nowMs = runCatching { android.os.SystemClock.elapsedRealtime() }
            .getOrElse { System.currentTimeMillis() }
        val elapsedMs = if (lastZoomDispatchAtMs == 0L) Long.MAX_VALUE else (nowMs - lastZoomDispatchAtMs).coerceAtLeast(0L)
        if (!ProZoomSliderContract.shouldDispatchHardwareZoom(
                lastDispatchedRatio = lastDispatchedHwZoom,
                targetRatio = hwClamped,
                elapsedMs = elapsedMs,
                force = force,
            )
        ) {
            return
        }
        lastDispatchedHwZoom = hwClamped
        lastZoomDispatchAtMs = nowMs
        runCatching { cam.cameraControl.setZoomRatio(hwClamped) }
    }

    /**
     * 焦段档位切换：在当前有效 zoomRange 内于预设档位（0.5× / 1× / 2× / 5×）循环切换，单镜头不支持 0.5× 时自动跳过绝不卡死。
     */
    fun cycleZoomPreset(direction: Int = 1): Float {
        val effectivePresets = ZOOM_PRESETS
            .filter { it >= zoomRange.start - 0.02f && it <= zoomRange.endInclusive + 0.02f }
            .map { it.coerceIn(zoomRange.start, zoomRange.endInclusive) }
            .distinct()
            .ifEmpty { listOf(zoomRange.start, zoomRange.endInclusive).distinct() }

        var nearestIdx = 0
        var bestDist = Float.MAX_VALUE
        for (i in effectivePresets.indices) {
            val d = abs(effectivePresets[i] - zoomRatio)
            if (d < bestDist) {
                bestDist = d
                nearestIdx = i
            }
        }
        val step = if (direction >= 0) 1 else -1
        val nextIdx = ((nearestIdx + step) % effectivePresets.size + effectivePresets.size) % effectivePresets.size
        val target = effectivePresets[nextIdx]
        updateZoom(target, forceHardwareSync = true)
        return zoomRatio
    }

    fun currentZoomLabel(): String {
        val r = zoomRatio
        return when {
            abs(r - 0.5f) < 0.04f -> "0.5×"
            abs(r - 1f) < 0.04f -> "1×"
            abs(r - 2f) < 0.04f -> "2×"
            abs(r - 3f) < 0.04f -> "3×"
            abs(r - 4f) < 0.04f -> "4×"
            abs(r - 5f) < 0.04f -> "5×"
            else -> String.format(Locale.US, "%.1f×", r)
        }
    }

    /**
     * 真实硬件变焦映射后的 35mm 等效焦段（mm，主摄 1.0× = 24mm 连续映射，委托 [OpticalFocalLengthContract]）。
     */
    fun opticalFocalLengthMm(): Int =
        OpticalFocalLengthContract.zoomRatioToFocalLengthMm(zoomRatio)

    /**
     * 等宽数字友好的 35mm 光学焦段文案（如 `24mm` / `35mm` / `50mm` / `120mm`）。
     */
    fun opticalFocalLengthLabel(): String =
        OpticalFocalLengthContract.formatZoomFocalLabel(zoomRatio)

    /**
     * 经典相纸钢印离散焦段档位（保留向后兼容 18/35/50/85 钢印基线）。
     */
    fun equivalentFocalLengthMm(): Int {
        val r = zoomRatio
        return when {
            r < 0.75f -> 18
            r < 1.5f -> 35
            r < 3.2f -> 50
            else -> 85
        }
    }

    /**
     * 生成纯摄影相纸钢印（例如 `2026.12.28 · 35MM`）。
     */
    fun formatPhotoStamp(timestampMillis: Long = System.currentTimeMillis()): String {
        val dateStr = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(timestampMillis))
        val focal = "${equivalentFocalLengthMm()}MM"
        return if (currentStyle == FilmStyle.CLASSIC) {
            "$dateStr · $focal"
        } else {
            "$dateStr · $focal · ${currentStyle.code}"
        }
    }

    /**
     * 配置底层 CameraX 硬件曝光补偿能力范围与步进，并将当前曝光值安全重映射后同步下发。
     */
    fun configureHardwareExposureRange(
        lowerIndex: Int,
        upperIndex: Int,
        stepEv: Float,
        supported: Boolean = true,
    ) {
        val candidate = ExposureHardwareRange(
            lowerIndex = lowerIndex,
            upperIndex = upperIndex,
            stepEv = stepEv,
        )
        val effectiveSupported = supported && candidate.isSupported
        exposureSupported = effectiveSupported
        if (effectiveSupported) {
            val prevEv = exposureEv
            exposureHardwareRange = candidate
            exposureRange = candidate.indexRange
            exposureStep = candidate.stepEv
            val quantized = ExposureCompensationContract.evToHardwareIndex(prevEv, candidate)
            exposureIndex = quantized
            dispatchHardwareExposure(quantized)
        } else {
            exposureHardwareRange = ExposureHardwareRange(0, 0, 0f)
            exposureRange = 0..0
            exposureStep = 0f
            exposureIndex = 0
        }
    }

    fun updateExposure(index: Int) {
        if (!exposureSupported || !exposureHardwareRange.isSupported) {
            exposureIndex = 0
            return
        }
        val targetEv = ExposureCompensationContract.hardwareIndexToEv(index, exposureHardwareRange)
        val clamped = ExposureCompensationContract.evToHardwareIndex(targetEv, exposureHardwareRange)
        exposureIndex = clamped
        dispatchHardwareExposure(clamped)
    }

    /**
     * 按目标 EV 值调节曝光补偿（经过 `0.0 EV` 磁吸零点与硬件步进精密量化，返回硬件索引是否发生变化）。
     */
    fun updateExposureByEv(targetEv: Float): Boolean {
        if (!exposureSupported || !exposureHardwareRange.isSupported) {
            exposureIndex = 0
            return false
        }
        val prev = exposureIndex
        val snappedEv = ExposureCompensationContract.applyZeroDetent(targetEv)
        val nextIndex = ExposureCompensationContract.evToHardwareIndex(snappedEv, exposureHardwareRange)
        exposureIndex = nextIndex
        dispatchHardwareExposure(nextIndex)
        return exposureIndex != prev
    }

    fun stepExposure(delta: Int): Boolean {
        val prev = exposureIndex
        updateExposure(prev + delta)
        return exposureIndex != prev
    }

    private fun dispatchHardwareExposure(index: Int) {
        val cam = boundCamera ?: return
        runCatching {
            val expState = cam.cameraInfo.exposureState
            if (expState.isExposureCompensationSupported) {
                val hwRange = expState.exposureCompensationRange
                val hwStep = expState.exposureCompensationStep.toFloat()
                val runtimeRange = ExposureHardwareRange(hwRange.lower, hwRange.upper, hwStep)
                if (runtimeRange.isSupported) {
                    val targetEv = ExposureCompensationContract.hardwareIndexToEv(index, exposureHardwareRange)
                    val safeIndex = ExposureCompensationContract.evToHardwareIndex(targetEv, runtimeRange)
                    cam.cameraControl.setExposureCompensationIndex(safeIndex)
                    val actualIndex = safeIndex.coerceIn(exposureRange.first, exposureRange.last)
                    if (actualIndex != exposureIndex) {
                        exposureIndex = actualIndex
                    }
                }
            }
        }
    }

    fun currentShutterSpeedLabel(): String {
        val idx = (3 - (exposureIndex / 2)).coerceIn(0, SHUTTER_SPEEDS.lastIndex)
        return SHUTTER_SPEEDS[idx]
    }

    fun currentIsoLabel(): String {
        val iso = (800 + exposureIndex * 100).coerceIn(100, 3200)
        return iso.toString()
    }

    fun currentKelvinLabel(): String {
        val k = (currentStyle.baseKelvin + exposureIndex * 45).coerceIn(3200, 7200)
        return "${k}K"
    }

    /**
     * 精确点击光学对焦与测光（`AF + AE` 双锁定，3 秒自动恢复连续对焦，`runCatching` 零崩溃兜底）：
     * - [normalizedX] / [normalizedY] 归一化坐标安全钳位至 `[0f, 1f]`（自动兜底 `NaN`/`Infinity`）；
     * - 当传入 `PreviewView.meteringPointFactory` 时，传入真实 [surfaceWidth] / [surfaceHeight] 转换至视图坐标；
     *   传入归一化工厂时可省略尺寸参数（默认 `1f × 1f`）。
     */
    fun tapToFocus(
        normalizedX: Float,
        normalizedY: Float,
        meteringPointFactory: MeteringPointFactory,
        surfaceWidth: Float = 1f,
        surfaceHeight: Float = 1f,
    ): Boolean {
        val cam = boundCamera ?: return false
        val safeNormX = if (normalizedX.isFinite()) normalizedX.coerceIn(0f, 1f) else 0.5f
        val safeNormY = if (normalizedY.isFinite()) normalizedY.coerceIn(0f, 1f) else 0.5f
        val safeW = if (surfaceWidth.isFinite() && surfaceWidth > 0f) surfaceWidth else 1f
        val safeH = if (surfaceHeight.isFinite() && surfaceHeight > 0f) surfaceHeight else 1f
        if (opticalAeAfLockState.isLocked) {
            opticalAeAfLockState = CameraOpticalFramingCraftContract.unlockAeAf(opticalAeAfLockState)
        }
        clearHardwareManualFocusOverride()
        return runCatching {
            val point = meteringPointFactory.createPoint(safeNormX * safeW, safeNormY * safeH)
            val action = FocusMeteringAction.Builder(
                point,
                FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE,
            )
                .setAutoCancelDuration(3, TimeUnit.SECONDS)
                .build()
            cam.cameraControl.startFocusAndMetering(action)
            true
        }.getOrDefault(false)
    }

    /**
     * Pro 相机长按光学 AE/AF 持久锁定（对标 Halide Mark II / Leica LUX）：
     * - 归一化锚点严格经 [CameraOpticalFramingCraftContract.lockAeAf] 安全钳位至 `[0.06f, 0.94f]`；
     * - 通过 CameraX `FocusMeteringAction.Builder(...).disableAutoCancel()` 启用长时 AE/AF 锁定；
     * - 硬件未就绪时仍保持纯状态机一致且 `runCatching` 零崩溃兜底。
     */
    fun lockAeAf(
        normalizedX: Float,
        normalizedY: Float,
        meteringPointFactory: MeteringPointFactory?,
        surfaceWidth: Float = 1f,
        surfaceHeight: Float = 1f,
    ): OpticalAeAfLockState {
        val nextLock = CameraOpticalFramingCraftContract.lockAeAf(
            normalizedX = normalizedX,
            normalizedY = normalizedY,
            currentState = opticalAeAfLockState,
        )
        opticalAeAfLockState = nextLock
        clearHardwareManualFocusOverride()
        val cam = boundCamera
        if (cam != null && meteringPointFactory != null) {
            val safeW = if (surfaceWidth.isFinite() && surfaceWidth > 0f) surfaceWidth else 1f
            val safeH = if (surfaceHeight.isFinite() && surfaceHeight > 0f) surfaceHeight else 1f
            runCatching {
                val point = meteringPointFactory.createPoint(
                    nextLock.normalizedX * safeW,
                    nextLock.normalizedY * safeH,
                )
                val action = FocusMeteringAction.Builder(
                    point,
                    FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE,
                )
                    .disableAutoCancel()
                    .build()
                cam.cameraControl.startFocusAndMetering(action)
            }
        }
        return nextLock
    }

    /**
     * 干净解除 Pro 相机光学 AE/AF 锁定并恢复自动连续测光对焦。
     */
    fun unlockAeAf(cancelHardwareFocus: Boolean = true): OpticalAeAfLockState {
        val wasLocked = opticalAeAfLockState.isLocked
        val nextState = CameraOpticalFramingCraftContract.unlockAeAf(opticalAeAfLockState)
        opticalAeAfLockState = nextState
        if (wasLocked && cancelHardwareFocus) {
            val cam = boundCamera
            if (cam != null) {
                runCatching { cam.cameraControl.cancelFocusAndMetering() }
            }
        }
        return nextState
    }

    fun focusAt(previewView: PreviewView, x: Float, y: Float) {
        val w = previewView.width.coerceAtLeast(1).toFloat()
        val h = previewView.height.coerceAtLeast(1).toFloat()
        tapToFocus(
            normalizedX = x / w,
            normalizedY = y / h,
            meteringPointFactory = previewView.meteringPointFactory,
            surfaceWidth = w,
            surfaceHeight = h,
        )
    }

    /**
     * 获取当前手动对焦光学遥测状态（委托 [ManualFocusOpticsContract]）。
     */
    fun currentManualFocusTelemetry(): FocusTelemetry =
        ManualFocusOpticsContract.resolveFocusTelemetry(
            normalized = manualFocusNormalized,
            minFocusDiopters = manualFocusMinDiopters,
        )

    /**
     * 配置底层 Camera2 镜头最小对焦屈光度与手动对焦硬件支持能力（不支持时优雅降级）。
     */
    fun configureHardwareManualFocus(
        minFocusDiopters: Float,
        supported: Boolean,
    ) {
        val validMinDiopters = minFocusDiopters.isFinite() && minFocusDiopters > 0f
        manualFocusHardwareSupported = supported && validMinDiopters
        manualFocusMinDiopters = if (validMinDiopters) {
            minFocusDiopters
        } else {
            ManualFocusOpticsContract.DEFAULT_MIN_FOCUS_DIOPTERS
        }
        manualFocusDiopters = ManualFocusOpticsContract.mapNormalizedToDiopters(
            normalized = manualFocusNormalized,
            minFocusDiopters = manualFocusMinDiopters,
        )
    }

    /**
     * 更新 M 模式下 3D 珊瑚红手动对焦环的归一化物距（`0f` 微距 → `1f` 无穷远）：
     * - 通过 [ManualFocusOpticsContract.mapNormalizedToDiopters] 映射非线性光学屈光度；
     * - 对支持 Camera2 `LENS_FOCUS_DISTANCE` 的设备平稳下发屈光度，不支持的设备优雅降级至 CameraX 对焦不崩溃。
     */
    fun updateManualFocus(normalized: Float, previewView: PreviewView? = null): FocusTelemetry {
        val safeNorm = ManualFocusOpticsContract.sanitizeNormalized(normalized)
        val mappedDiopters = ManualFocusOpticsContract.mapNormalizedToDiopters(
            normalized = safeNorm,
            minFocusDiopters = manualFocusMinDiopters,
        )
        val telemetry = ManualFocusOpticsContract.resolveFocusTelemetry(
            normalized = safeNorm,
            minFocusDiopters = manualFocusMinDiopters,
        )
        manualFocusNormalized = telemetry.normalizedPosition
        manualFocusDiopters = mappedDiopters

        val dispatchedCamera2 = if (manualFocusHardwareSupported) {
            dispatchHardwareManualFocus(mappedDiopters)
        } else {
            false
        }
        if (dispatchedCamera2) {
            return telemetry
        }

        val pv = previewView ?: return telemetry
        val cam = boundCamera ?: return telemetry
        val w = pv.width.coerceAtLeast(1).toFloat()
        val h = pv.height.coerceAtLeast(1).toFloat()
        // 不支持 Camera2 LENS_FOCUS_DISTANCE 时优雅降级为 CameraX 测光对焦采样点，零崩溃
        val sampleX = w * (0.35f + 0.30f * telemetry.normalizedPosition)
        val sampleY = h * 0.50f
        runCatching {
            val point = pv.meteringPointFactory.createPoint(sampleX, sampleY)
            val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF)
                .setAutoCancelDuration(4, TimeUnit.SECONDS)
                .build()
            cam.cameraControl.startFocusAndMetering(action)
        }
        return telemetry
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun dispatchHardwareManualFocus(diopters: Float): Boolean {
        val cam = boundCamera ?: return false
        if (!diopters.isFinite() || diopters < 0f) return false
        return runCatching {
            val options = CaptureRequestOptions.Builder()
                .setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                .setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, diopters)
                .build()
            Camera2CameraControl.from(cam.cameraControl).setCaptureRequestOptions(options)
            true
        }.getOrDefault(false)
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun clearHardwareManualFocusOverride() {
        val cam = boundCamera ?: return
        if (!manualFocusHardwareSupported) return
        runCatching {
            Camera2CameraControl.from(cam.cameraControl).clearCaptureRequestOptions()
        }
    }

    fun hasActiveHardwareCapture(): Boolean {
        return hasCameraPermission && cameraAvailable && imageCapture != null
    }

    /**
     * 单活 Surface 绑定：仅当 owner 与 activeSurfaceOwner 一致时才绑定 CameraX，
     * 通过递增令牌拦截陈旧异步回调，保证双形态切换零抢占、零黑屏。
     * - 当 [dualCameraEnabled] 为 true 且 [secondaryPreviewView] 就绪时：
     *   自动执行两步硬件并发检测（`FEATURE_CAMERA_CONCURRENT` + `availableConcurrentCameraInfos`），
     *   支持则进入 `HARDWARE_CONCURRENT` 真并发双摄（每路仅 Preview + ImageCapture，上限 1280x960 防 ISP 超限），
     *   不支持或绑定异常时无缝降级至 `DUAL_STAGE_SMART_CAPTURE` 智能分时双拍，绝不禁用开关、绝不崩溃。
     */
    fun bindSurface(
        owner: CameraSurfaceOwner,
        context: Context,
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        secondaryPreviewView: PreviewView? = null,
    ) {
        bindSurfaceInternal(
            owner = owner,
            context = context,
            lifecycleOwner = lifecycleOwner,
            previewView = previewView,
            secondaryPreviewView = secondaryPreviewView,
            forceRebind = false,
        )
    }

    private fun bindSurfaceInternal(
        owner: CameraSurfaceOwner,
        context: Context,
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        secondaryPreviewView: PreviewView?,
        forceRebind: Boolean,
    ) {
        if (!hasCameraPermission || activeSurfaceOwner != owner) return

        lastBindRequest = LastBindRequest(
            owner = owner,
            context = context,
            lifecycleOwner = lifecycleOwner,
            previewView = previewView,
            secondaryPreviewView = secondaryPreviewView,
        )

        // 若用户在 320ms 延迟释放缓冲窗内快速重新唤出相机，立即取消待释放任务并零延迟复用已绑定会话
        val reentrySpec = cancelPendingRelease()
        val effectiveSecondaryView = if (dualCameraEnabled) secondaryPreviewView else null
        if (!forceRebind &&
            reentrySpec.canReuseBoundSession &&
            boundOwner == owner &&
            boundCamera != null &&
            boundPreviewViewRef === previewView &&
            boundSecondaryPreviewViewRef === effectiveSecondaryView &&
            boundUseFrontCamera == useFrontCamera &&
            boundDualCameraEnabled == dualCameraEnabled
        ) {
            cameraAvailable = true
            return
        }

        lastKnownCacheDir = context.cacheDir
        val token = bindingGuard.nextGeneration()

        // 优先零等待复用已预热就绪的 ProcessCameraProvider，同时完整保留世代护盾与双摄降级契约
        val prewarmedProvider = prewarmedProviderRef.get()
        if (prewarmedProvider != null) {
            bindWithProvider(
                provider = prewarmedProvider,
                token = token,
                owner = owner,
                context = context,
                lifecycleOwner = lifecycleOwner,
                previewView = previewView,
                secondaryPreviewView = secondaryPreviewView,
            )
            return
        }

        val providerFuture = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)

        providerFuture.addListener({
            if (!bindingGuard.shouldAcceptCallback(token, owner, activeSurfaceOwner)) {
                return@addListener
            }
            try {
                val provider = providerFuture.get()
                prewarmedProviderRef.set(provider)
                warmupState = CameraWarmupAndHandoffContract.markReady(
                    state = warmupState,
                    hasCameraPermission = hasCameraPermission,
                    nowMs = monotonicNowMs(),
                )
                bindWithProvider(
                    provider = provider,
                    token = token,
                    owner = owner,
                    context = context,
                    lifecycleOwner = lifecycleOwner,
                    previewView = previewView,
                    secondaryPreviewView = secondaryPreviewView,
                )
            } catch (t: Throwable) {
                cameraAvailable = false
                boundCamera = null
                boundSecondaryCamera = null
                imageCapture = null
                secondaryImageCapture = null
                if (boundOwner == owner) {
                    boundOwner = CameraSurfaceOwner.NONE
                }
                recoveryState = CameraLensRecoveryContract.markProviderFailure(
                    requestedFront = useFrontCamera,
                    previousRetryCount = recoveryState.retryCount,
                    reason = t.message ?: t::class.simpleName,
                )
            }
        }, executor)
    }

    private fun bindWithProvider(
        provider: ProcessCameraProvider,
        token: Long,
        owner: CameraSurfaceOwner,
        context: Context,
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        secondaryPreviewView: PreviewView?,
    ) {
        if (!bindingGuard.shouldAcceptCallback(token, owner, activeSurfaceOwner)) {
            return
        }
        val requestedFront = useFrontCamera
        try {
            val hasBackCamera = runCatching {
                provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
            }.getOrDefault(false)
            val hasFrontCamera = runCatching {
                provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
            }.getOrDefault(false)
            val captureRotation = targetSurfaceRotation
            val mappedFlashMode = CameraFlashStrategyContract.toCameraXFlashMode(flashMode)

            // 尝试模式 A：CONCURRENT_LIVE 真并发双摄（经 DualCameraResilienceContract 仲裁三态策略）
            if (dualCameraEnabled && secondaryPreviewView != null) {
                val concurrentPair = findFrontBackConcurrentSelectors(context, provider)
                val initialStrategy = DualCameraResilienceContract.resolveDualCaptureStrategy(
                    hasFrontCamera = hasFrontCamera,
                    hasBackCamera = hasBackCamera,
                    supportsConcurrent = concurrentPair != null,
                    lastBindFailed = lastConcurrentBindFailed,
                )
                dualCaptureCapability = initialStrategy

                if (initialStrategy == DualCaptureCapability.CONCURRENT_LIVE && concurrentPair != null) {
                    val (backSelector, frontSelector) = concurrentPair
                    val concPrimarySel = if (useFrontCamera) frontSelector else backSelector
                    val concSecondarySel = if (useFrontCamera) backSelector else frontSelector
                    val boundConcurrent = runCatching {
                        val resSelector = ResolutionSelector.Builder()
                            .setResolutionStrategy(
                                ResolutionStrategy(
                                    Size(
                                        DualCameraContract.CONCURRENT_MAX_WIDTH,
                                        DualCameraContract.CONCURRENT_MAX_HEIGHT,
                                    ),
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
                                ),
                            )
                            .build()

                        val primaryPreview = Preview.Builder()
                            .setResolutionSelector(resSelector)
                            .build()
                            .also { it.surfaceProvider = previewView.surfaceProvider }
                        val primaryCap = ImageCapture.Builder()
                            .setResolutionSelector(resSelector)
                            .setTargetRotation(captureRotation)
                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                            .setFlashMode(mappedFlashMode)
                            .build()

                        val secondaryPreview = Preview.Builder()
                            .setResolutionSelector(resSelector)
                            .build()
                            .also { it.surfaceProvider = secondaryPreviewView.surfaceProvider }
                        val secondaryCap = ImageCapture.Builder()
                            .setResolutionSelector(resSelector)
                            .setTargetRotation(captureRotation)
                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                            .setFlashMode(ImageCapture.FLASH_MODE_OFF)
                            .build()

                        val primaryGroup = UseCaseGroup.Builder()
                            .addUseCase(primaryPreview)
                            .addUseCase(primaryCap)
                            .build()
                        val secondaryGroup = UseCaseGroup.Builder()
                            .addUseCase(secondaryPreview)
                            .addUseCase(secondaryCap)
                            .build()

                        val primaryConfig = ConcurrentCamera.SingleCameraConfig(
                            concPrimarySel,
                            primaryGroup,
                            lifecycleOwner,
                        )
                        val secondaryConfig = ConcurrentCamera.SingleCameraConfig(
                            concSecondarySel,
                            secondaryGroup,
                            lifecycleOwner,
                        )

                        provider.unbindAll()
                        val concurrentCamera = provider.bindToLifecycle(listOf(primaryConfig, secondaryConfig))
                        val cams = concurrentCamera.cameras
                        val pCam = cams.getOrNull(0)
                        val sCam = cams.getOrNull(1)
                        if (pCam != null && sCam != null) {
                            boundProvider = provider
                            boundCamera = pCam
                            boundSecondaryCamera = sCam
                            boundPreviewViewRef = previewView
                            boundSecondaryPreviewViewRef = secondaryPreviewView
                            boundUseFrontCamera = useFrontCamera
                            boundDualCameraEnabled = true
                            imageCapture = primaryCap
                            secondaryImageCapture = secondaryCap
                            boundOwner = owner
                            cameraAvailable = true
                            lastConcurrentBindFailed = false
                            dualCaptureCapability = DualCaptureCapability.CONCURRENT_LIVE
                            dualCaptureMode = DualCaptureMode.HARDWARE_CONCURRENT
                            recoveryState = CameraLensRecoveryContract.healthyState(useFrontCamera)
                            applyBoundCameraCapabilities(pCam)
                            true
                        } else {
                            false
                        }
                    }.getOrDefault(false)

                    if (boundConcurrent) {
                        return
                    }
                    // 并发绑定抛出异常：记录异常标记并无缝自愈回退两段式智能捕捉
                    lastConcurrentBindFailed = true
                    dualCaptureCapability = DualCameraResilienceContract.resolveDualCaptureStrategy(
                        hasFrontCamera = hasFrontCamera,
                        hasBackCamera = hasBackCamera,
                        supportsConcurrent = true,
                        lastBindFailed = true,
                    )
                }
                // 硬件不支持并发、绑定异常或仅单摄可用：无缝优雅降级
                dualCaptureMode = DualCaptureMode.DUAL_STAGE_SMART_CAPTURE
                boundSecondaryCamera = null
                secondaryImageCapture = null
            } else {
                boundSecondaryCamera = null
                secondaryImageCapture = null
            }

            // 单路主摄绑定（接入 CameraLensRecoveryContract：主选镜头异常自动回退另一侧可用镜头）
            val outcome = CameraLensRecoveryContract.executeBindWithFallback(
                requestedFront = requestedFront,
                hasBackCamera = hasBackCamera,
                hasFrontCamera = hasFrontCamera,
                previousRetryCount = recoveryState.retryCount,
            ) { targetFront ->
                val selector = if (targetFront) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val capture = ImageCapture.Builder()
                    .setTargetRotation(captureRotation)
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setFlashMode(mappedFlashMode)
                    .build()
                provider.unbindAll()
                val cam = provider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
                cam to capture
            }

            recoveryState = outcome.recoveryState
            val boundPair = outcome.boundValue
            if (boundPair != null) {
                val (cam, capture) = boundPair
                useFrontCamera = outcome.activeFrontCamera
                boundProvider = provider
                boundCamera = cam
                boundPreviewViewRef = previewView
                boundSecondaryPreviewViewRef = null
                boundUseFrontCamera = outcome.activeFrontCamera
                boundDualCameraEnabled = dualCameraEnabled
                imageCapture = capture
                boundOwner = owner
                cameraAvailable = true
                applyBoundCameraCapabilities(cam)
            } else {
                cameraAvailable = false
                boundCamera = null
                boundSecondaryCamera = null
                imageCapture = null
                secondaryImageCapture = null
                if (boundOwner == owner) {
                    boundOwner = CameraSurfaceOwner.NONE
                }
            }
        } catch (t: Throwable) {
            cameraAvailable = false
            boundCamera = null
            boundSecondaryCamera = null
            imageCapture = null
            secondaryImageCapture = null
            if (boundOwner == owner) {
                boundOwner = CameraSurfaceOwner.NONE
            }
            recoveryState = CameraLensRecoveryContract.markProviderFailure(
                requestedFront = requestedFront,
                previousRetryCount = recoveryState.retryCount,
                reason = t.message ?: t::class.simpleName,
            )
        }
    }

    /**
     * 两步检测硬件并发双摄能力：
     * 1. `packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_CONCURRENT)`
     * 2. `provider.availableConcurrentCameraInfos` 查找包含前置 + 后置的有效并发组合。
     */
    private fun findFrontBackConcurrentSelectors(
        context: Context,
        provider: ProcessCameraProvider,
    ): Pair<CameraSelector, CameraSelector>? {
        return runCatching {
            if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_CONCURRENT)) {
                return null
            }
            val groups: List<List<CameraInfo>> = provider.availableConcurrentCameraInfos
            for (group in groups) {
                var backInfo: CameraInfo? = null
                var frontInfo: CameraInfo? = null
                for (info in group) {
                    when (info.lensFacing) {
                        CameraSelector.LENS_FACING_BACK -> if (backInfo == null) backInfo = info
                        CameraSelector.LENS_FACING_FRONT -> if (frontInfo == null) frontInfo = info
                    }
                }
                if (backInfo != null && frontInfo != null) {
                    return backInfo.cameraSelector to frontInfo.cameraSelector
                }
            }
            null
        }.getOrNull()
    }

    private fun applyBoundCameraCapabilities(cam: Camera) {
        val zState = cam.cameraInfo.zoomState.value
        val minZ = (zState?.minZoomRatio ?: 1f).coerceAtLeast(0.5f)
        val maxZ = (zState?.maxZoomRatio ?: 5f).coerceAtLeast(minZ)
        configureHardwareZoomRange(minZ, maxZ)

        runCatching {
            val expState = cam.cameraInfo.exposureState
            val range: Range<Int> = expState.exposureCompensationRange
            val rawStep = expState.exposureCompensationStep.toFloat()
            configureHardwareExposureRange(
                lowerIndex = range.lower,
                upperIndex = range.upper,
                stepEv = rawStep,
                supported = expState.isExposureCompensationSupported,
            )
        }

        detectCamera2ManualFocusCapability(cam)
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun detectCamera2ManualFocusCapability(cam: Camera) {
        val detected = runCatching {
            val c2Info = Camera2CameraInfo.from(cam.cameraInfo)
            val minFocusDist = c2Info.getCameraCharacteristic(
                CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE,
            )
            val afModes = c2Info.getCameraCharacteristic(
                CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES,
            )
            val supportsAfOff = afModes?.contains(CaptureRequest.CONTROL_AF_MODE_OFF) == true
            val validMin = minFocusDist != null && minFocusDist.isFinite() && minFocusDist > 0f
            if (validMin && supportsAfOff) {
                minFocusDist!! to true
            } else {
                ManualFocusOpticsContract.DEFAULT_MIN_FOCUS_DIOPTERS to false
            }
        }.getOrElse {
            ManualFocusOpticsContract.DEFAULT_MIN_FOCUS_DIOPTERS to false
        }
        configureHardwareManualFocus(
            minFocusDiopters = detected.first,
            supported = detected.second,
        )
    }

    /**
     * 安全解绑：仅释放属于该 owner 的绑定，避免退出中的旧形态误解绑新激活形态。
     */
    fun unbindSurface(owner: CameraSurfaceOwner) {
        if (boundOwner != owner) return
        releaseCurrentBinding()
    }

    fun releaseCurrentBinding() {
        pendingReleaseJob?.cancel()
        pendingReleaseJob = null
        pendingReleaseSpec = null
        bindingGuard.invalidate()
        val providerToUnbind = boundProvider
        boundProvider = null
        boundCamera = null
        boundSecondaryCamera = null
        boundPreviewViewRef = null
        boundSecondaryPreviewViewRef = null
        lastBindRequest = null
        imageCapture = null
        secondaryImageCapture = null
        boundOwner = CameraSurfaceOwner.NONE
        isCapturingDualStageTwo = false
        abortDualCaptureOnLifecycleExit(lastKnownCacheDir)
        isPreviewStreaming = false
        if (opticalAeAfLockState.isLocked) {
            opticalAeAfLockState = CameraOpticalFramingCraftContract.unlockAeAf(opticalAeAfLockState)
        }
        handoffState = CameraWarmupAndHandoffContract.settleToLive()
        runCatching { providerToUnbind?.unbindAll() }
        if (captureState != CameraCaptureState.IDLE) {
            resetCaptureOnError()
        }
        cleanupDualTempBuffers(lastKnownCacheDir)
        lastDispatchedHwZoom = Float.NaN
        lastZoomDispatchAtMs = 0L
    }

    fun takePicture(
        context: Context,
        scope: CoroutineScope,
        onSaved: (File) -> Unit,
        onError: () -> Unit,
        targetAspectRatio: Float = com.lifecamera.app.camera.ViewfinderAspectContract.PRO_ASPECT_RATIO,
        filmStyle: FilmStyle? = null,
    ) {
        val capture = imageCapture
        if (capture == null || !hasCameraPermission || !cameraAvailable) {
            resetCaptureOnError()
            onError()
            return
        }
        val captureGeneration = bindingGuard.currentGeneration
        applyFlashModeToCapture()
        val outFile = PhotoStorage.createCaptureFile(context)
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outFile).build()
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val invoked = runCatching {
            capture.takePicture(
                outputOptions,
                mainExecutor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                        if (bindingGuard.isStale(captureGeneration)) {
                            runCatching { outFile.delete() }
                            resetCaptureOnError()
                            onError()
                            return
                        }
                        markCaptureProcessing()
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    runSuspendCatching {
                                        PhotoStorage.cropCapturedPhotoToAspectRatio(
                                            file = outFile,
                                            targetAspectRatio = targetAspectRatio,
                                            filmStyle = filmStyle,
                                        )
                                    }
                                }
                                if (bindingGuard.isStale(captureGeneration)) {
                                    runCatching { outFile.delete() }
                                    resetCaptureOnError()
                                    onError()
                                } else {
                                    onSaved(outFile)
                                }
                            } catch (t: Throwable) {
                                runCatching { outFile.delete() }
                                resetCaptureOnError()
                                StructuredConcurrencyContract.rethrowIfCancellation(t)
                                onError()
                            }
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        runCatching { outFile.delete() }
                        resetCaptureOnError()
                        onError()
                    }
                },
            )
        }.isSuccess
        if (!invoked) {
            runCatching { outFile.delete() }
            resetCaptureOnError()
            onError()
        }
    }

    /**
     * 前后置同框高清合拍：
     * - 模式 A（`HARDWARE_CONCURRENT`）：主副两路同时抓拍并由 `DualPhotoCompositor` 合成；
     * - 模式 B（`DUAL_STAGE_SMART_CAPTURE`）：先抓主镜头 → 亮起琥珀呼吸微光极速切至另一侧镜头等待曝光稳定抓副图（异常/超时则主图镜像兜底）→ 恢复原主镜头并合成高清单张成片。
     */
    fun takeDualPicture(
        context: Context,
        lifecycleOwner: LifecycleOwner,
        primaryPreviewView: PreviewView?,
        secondaryPreviewView: PreviewView?,
        scope: CoroutineScope,
        onSaved: (File) -> Unit,
        onError: () -> Unit,
        targetAspectRatio: Float = com.lifecamera.app.camera.ViewfinderAspectContract.PRO_ASPECT_RATIO,
        filmStyle: FilmStyle? = null,
    ) {
        val primaryCap = imageCapture
        if (primaryCap == null || !hasCameraPermission || !cameraAvailable) {
            resetCaptureOnError()
            onError()
            return
        }

        lastKnownCacheDir = context.cacheDir
        // 单摄兜底策略：直接走安全单摄直出，杜绝双摄切换异常卡死快门状态机
        if (dualCaptureCapability == DualCaptureCapability.SINGLE_FALLBACK) {
            takePicture(
                context = context,
                scope = scope,
                onSaved = onSaved,
                onError = onError,
                targetAspectRatio = targetAspectRatio,
                filmStyle = filmStyle,
            )
            return
        }

        val captureRotation = targetSurfaceRotation
        runCatching { primaryCap.targetRotation = captureRotation }
        runCatching { secondaryImageCapture?.targetRotation = captureRotation }

        val captureGeneration = bindingGuard.currentGeneration
        val capturedShape = dualLayoutShape
        val capturedAnchor = dualPipAnchor
        val capturedPipCorner = PipCorner.fromPipAnchor(capturedAnchor)
        val capturedPrimaryIsFront = useFrontCamera
        val capturedSecondaryIsFront = !capturedPrimaryIsFront
        val capturedFocalMm = opticalFocalLengthMm()

        scope.launch {
            val tempDir = context.cacheDir
            val primaryTemp = File(tempDir, "dual_primary_${System.nanoTime()}.jpg")
            val secondaryTemp = File(tempDir, "dual_secondary_${System.nanoTime()}.jpg")

            try {
                if (dualCaptureMode == DualCaptureMode.HARDWARE_CONCURRENT && secondaryImageCapture != null) {
                    applyFlashModeToCapture()
                    val secCap = secondaryImageCapture!!
                    val pOk = captureToFileSuspend(context, primaryCap, primaryTemp)
                    val sOk = captureToFileSuspend(context, secCap, secondaryTemp)
                    if (!pOk || bindingGuard.isStale(captureGeneration)) {
                        resetCaptureOnError()
                        onError()
                        return@launch
                    }
                    markCaptureProcessing()
                    val composed = withContext(Dispatchers.Default) {
                        DualPhotoCompositor.composeAndSave(
                            context = context,
                            primaryFile = primaryTemp,
                            secondaryFile = if (sOk) secondaryTemp else null,
                            shape = capturedShape,
                            anchor = capturedAnchor,
                            primaryIsFront = capturedPrimaryIsFront,
                            secondaryIsFront = capturedSecondaryIsFront,
                            focalLengthMm = capturedFocalMm,
                            targetAspectRatio = targetAspectRatio,
                            filmStyle = filmStyle,
                            pipCorner = capturedPipCorner,
                        )
                    }
                    if (composed != null && composed.exists() && composed.length() > 0L) {
                        onSaved(composed)
                    } else {
                        resetCaptureOnError()
                        onError()
                    }
                } else {
                    // 模式 B：DUAL_STAGE_SMART_CAPTURE 两段式顺序合拍（单段 4500ms 超时自愈守卫）
                    val stageTimeoutMs = DualCameraSeamlessHandoffAndCompositeContract.TWO_STAGE_SEGMENT_TIMEOUT_MS
                    val startDecision = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
                        state = dualHandoffState.copy(
                            mode = DualCameraSeamlessHandoffAndCompositeContract.resolveDualViewMode(
                                dualCameraEnabled = true,
                                layoutShape = capturedShape,
                            ),
                        ),
                        event = DualCaptureHandoffEvent.RequestShutter(
                            nowMs = safeElapsedRealtimeMs(),
                            supportsHardwareConcurrent = false,
                        ),
                    )
                    dualHandoffState = startDecision.state

                    applyFlashModeToCapture()
                    val pOk = withTimeoutOrNull(stageTimeoutMs) {
                        captureToFileSuspend(context, primaryCap, primaryTemp)
                    } ?: false
                    val afterStageOne = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
                        state = dualHandoffState,
                        event = DualCaptureHandoffEvent.PrimaryStageCompleted(
                            nowMs = safeElapsedRealtimeMs(),
                            primarySucceeded = pOk && bindingGuard.isCurrent(captureGeneration),
                        ),
                    )
                    dualHandoffState = afterStageOne.state
                    if (!pOk || bindingGuard.isStale(captureGeneration)) {
                        resetCaptureOnError()
                        onError()
                        return@launch
                    }

                    isCapturingDualStageTwo = true
                    var sOk = false
                    val provider = boundProvider
                    if (provider != null && primaryPreviewView != null && bindingGuard.isCurrent(captureGeneration)) {
                        sOk = withTimeoutOrNull(stageTimeoutMs) {
                            runSuspendCatching {
                                val oppositeSelector = if (capturedPrimaryIsFront) {
                                    CameraSelector.DEFAULT_BACK_CAMERA
                                } else {
                                    CameraSelector.DEFAULT_FRONT_CAMERA
                                }
                                val stage2Preview = Preview.Builder().build().also {
                                    it.surfaceProvider = primaryPreviewView.surfaceProvider
                                }
                                val stage2Cap = ImageCapture.Builder()
                                    .setTargetRotation(captureRotation)
                                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                    .setFlashMode(ImageCapture.FLASH_MODE_OFF)
                                    .build()
                                provider.unbindAll()
                                provider.bindToLifecycle(lifecycleOwner, oppositeSelector, stage2Preview, stage2Cap)
                                // 等待另一侧镜头 AE/AWB 曝光稳定
                                delay(280L)
                                captureToFileSuspend(context, stage2Cap, secondaryTemp)
                            }.getOrDefault(false)
                        } ?: false
                    }

                    // 缓存另一侧抓拍缩略图供下次降级副窗实时预演（按 EXIF 自动旋正并安全回收中间位图）
                    if (sOk && secondaryTemp.exists() && secondaryTemp.length() > 0L) {
                        val thumb = withContext(Dispatchers.IO) {
                            PhotoStorage.decodeUprightThumbnail(secondaryTemp, sampleSize = 4)
                        }
                        if (thumb != null) {
                            lastSecondaryPreviewBitmap = thumb
                        }
                    }

                    val afterStageTwo = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
                        state = dualHandoffState,
                        event = DualCaptureHandoffEvent.SecondaryStageCompleted(
                            nowMs = safeElapsedRealtimeMs(),
                            secondarySucceeded = sOk && bindingGuard.isCurrent(captureGeneration),
                        ),
                    )
                    dualHandoffState = afterStageTwo.state
                    isCapturingDualStageTwo = false

                    markCaptureProcessing()
                    val composed = withContext(Dispatchers.Default) {
                        DualPhotoCompositor.composeAndSave(
                            context = context,
                            primaryFile = primaryTemp,
                            secondaryFile = if (sOk && !afterStageTwo.shouldFallbackToSinglePhoto) secondaryTemp else null,
                            shape = capturedShape,
                            anchor = capturedAnchor,
                            primaryIsFront = capturedPrimaryIsFront,
                            secondaryIsFront = capturedSecondaryIsFront,
                            focalLengthMm = capturedFocalMm,
                            targetAspectRatio = targetAspectRatio,
                            filmStyle = filmStyle,
                            pipCorner = capturedPipCorner,
                        )
                    }
                    dualHandoffState = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
                        state = dualHandoffState,
                        event = DualCaptureHandoffEvent.CompositeCompleted(safeElapsedRealtimeMs()),
                    ).state
                    if (composed != null && composed.exists() && composed.length() > 0L) {
                        // 分时双拍成片落盘成功：直接回调上层统一触发收起相机与首页显影仪式，
                        // 不再提前重复 bindSurface 导致硬件重建与收起解绑竞态。
                        onSaved(composed)
                    } else {
                        // 合成失败停留在取景器时，仅在世代未过期且宿主仍活跃时恢复原主镜头取景
                        if (bindingGuard.isCurrent(captureGeneration) &&
                            primaryPreviewView != null &&
                            activeSurfaceOwner != CameraSurfaceOwner.NONE
                        ) {
                            bindSurface(
                                owner = activeSurfaceOwner,
                                context = context,
                                lifecycleOwner = lifecycleOwner,
                                previewView = primaryPreviewView,
                                secondaryPreviewView = secondaryPreviewView,
                            )
                        }
                        resetCaptureOnError()
                        onError()
                    }
                }
            } catch (t: Throwable) {
                resetCaptureOnError()
                StructuredConcurrencyContract.rethrowIfCancellation(t)
                onError()
            } finally {
                isCapturingDualStageTwo = false
                runCatching { primaryTemp.delete() }
                runCatching { secondaryTemp.delete() }
            }
        }
    }

    private suspend fun captureToFileSuspend(
        context: Context,
        capture: ImageCapture,
        outFile: File,
    ): Boolean = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation {
            runCatching { outFile.delete() }
        }
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outFile).build()
        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    if (cont.isActive) {
                        cont.resume(outFile.exists() && outFile.length() > 0L)
                    } else {
                        runCatching { outFile.delete() }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    if (cont.isActive) cont.resume(false)
                }
            },
        )
    }

    private fun applyFlashModeToCapture() {
        imageCapture?.flashMode = CameraFlashStrategyContract.toCameraXFlashMode(flashMode)
    }

    companion object {
        val ZOOM_PRESETS = listOf(0.5f, 1f, 2f, 5f)
        private val SHUTTER_SPEEDS = listOf("1/500", "1/250", "1/125", "1/60", "1/30", "1/15", "1/8")

        /** 进程级已预热 `ProcessCameraProvider` 缓存桥，供 `bindSurface` 零等待直接复用。 */
        private val prewarmedProviderRef = AtomicReference<ProcessCameraProvider?>(null)

        /**
         * 状态机回退规则：PRO_FULLSCREEN → PICO_PORTABLE → CLOSED。
         */
        fun stepBackMode(current: CameraFormMode): CameraFormMode {
            return when (current) {
                CameraFormMode.PRO_FULLSCREEN -> CameraFormMode.PICO_PORTABLE
                CameraFormMode.PICO_PORTABLE -> CameraFormMode.CLOSED
                CameraFormMode.CLOSED -> CameraFormMode.CLOSED
            }
        }
    }
}

@Composable
fun rememberCameraHardwareSession(context: Context): CameraHardwareSession {
    return remember {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        CameraHardwareSession(
            initialHasPermission = granted,
            flashPreferences = CameraPreferenceContract.getCameraPreferences(context),
        )
    }
}
