package com.lifecamera.app.ui.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Range
import android.util.Size
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.ConcurrentCamera
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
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
import com.lifecamera.app.data.DualPhotoCompositor
import com.lifecamera.app.data.PhotoStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
import kotlin.coroutines.resume
import kotlin.math.abs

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

    var exposureStep by mutableFloatStateOf(0.33f)
        private set

    var flashEnabled by mutableStateOf(false)
        private set

    var useFrontCamera by mutableStateOf(false)
        private set

    var isManualMode by mutableStateOf(false)
        private set

    var styleIndex by mutableIntStateOf(0)
        private set

    var manualFocusNormalized by mutableFloatStateOf(0.5f)
        private set

    var hasCameraPermission by mutableStateOf(initialHasPermission)
    var cameraAvailable by mutableStateOf(true)
        private set

    var isCapturing by mutableStateOf(false)

    var activeSurfaceOwner by mutableStateOf(CameraSurfaceOwner.NONE)
        private set

    var boundOwner by mutableStateOf(CameraSurfaceOwner.NONE)
        private set

    // ================= 前后置同框（Dual-Camera）跨形态持久化状态 =================
    var dualCameraEnabled by mutableStateOf(false)
        private set

    var dualCaptureMode by mutableStateOf(DualCaptureMode.DUAL_STAGE_SMART_CAPTURE)
        private set

    var dualLayoutShape by mutableStateOf(DualLayoutShape.SQUIRCLE)
        private set

    var dualPipAnchor by mutableStateOf(PipAnchor.TOP_END)
        private set

    var isCapturingDualStageTwo by mutableStateOf(false)
        private set

    var dualSwapGeneration by mutableIntStateOf(0)
        private set

    /** 分时双摄降级模式下用于副取景框展示的最近一次另一侧镜头预览帧。 */
    var lastSecondaryPreviewBitmap by mutableStateOf<Bitmap?>(null)
        private set

    private var boundCamera: Camera? = null
    private var boundSecondaryCamera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var secondaryImageCapture: ImageCapture? = null
    private var boundProvider: ProcessCameraProvider? = null
    private var bindGeneration: Long = 0L
    private var lastDispatchedHwZoom: Float = Float.NaN
    private var lastZoomDispatchAtMs: Long = 0L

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
    }

    fun updateDualCameraEnabled(enabled: Boolean) {
        if (dualCameraEnabled == enabled) return
        dualCameraEnabled = enabled
        if (!enabled) {
            isCapturingDualStageTwo = false
            boundSecondaryCamera = null
            secondaryImageCapture = null
        }
    }

    fun updateDualLayoutShape(shape: DualLayoutShape) {
        dualLayoutShape = shape
    }

    fun cycleDualLayoutShape(): DualLayoutShape {
        dualLayoutShape = dualLayoutShape.next()
        return dualLayoutShape
    }

    fun updateDualPipAnchor(anchor: PipAnchor) {
        dualPipAnchor = anchor
    }

    /** 同框模式下主副画面一键互换（驱动物理弹簧动画并同步翻转主镜头朝向）。 */
    fun swapDualPrimarySecondary() {
        useFrontCamera = !useFrontCamera
        dualSwapGeneration++
    }

    val currentStyle: FilmStyle
        get() = FilmStyle.entries[styleIndex.coerceIn(0, FilmStyle.entries.lastIndex)]

    val exposureEv: Float
        get() = exposureIndex * exposureStep

    /**
     * 更新当前允许持有 CameraX Surface 的唯一活跃形态。
     */
    fun updateActiveOwner(owner: CameraSurfaceOwner) {
        if (activeSurfaceOwner == owner) return
        activeSurfaceOwner = owner
        if (owner == CameraSurfaceOwner.NONE && boundOwner != CameraSurfaceOwner.NONE) {
            releaseCurrentBinding()
        }
    }

    /**
     * 安全尝试获取拍照锁（连拍保护）。
     */
    fun tryBeginCapture(): Boolean {
        if (isCapturing) return false
        isCapturing = true
        return true
    }

    fun finishCapture() {
        isCapturing = false
    }

    fun toggleFlash() {
        flashEnabled = !flashEnabled
        applyFlashModeToCapture()
    }

    fun setFlash(enabled: Boolean) {
        if (flashEnabled == enabled) return
        flashEnabled = enabled
        applyFlashModeToCapture()
    }

    fun toggleLens() {
        useFrontCamera = !useFrontCamera
    }

    fun toggleManualMode() {
        isManualMode = !isManualMode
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

    fun updateExposure(index: Int) {
        val clamped = index.coerceIn(exposureRange.first, exposureRange.last)
        exposureIndex = clamped
        val cam = boundCamera ?: return
        if (cam.cameraInfo.exposureState.isExposureCompensationSupported) {
            runCatching { cam.cameraControl.setExposureCompensationIndex(clamped) }
        }
    }

    fun stepExposure(delta: Int): Boolean {
        val prev = exposureIndex
        updateExposure(prev + delta)
        return exposureIndex != prev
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

    fun focusAt(previewView: PreviewView, x: Float, y: Float) {
        val cam = boundCamera ?: return
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point)
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()
        runCatching { cam.cameraControl.startFocusAndMetering(action) }
    }

    /**
     * 更新 M 模式下 3D 珊瑚红手动对焦环的归一化物距（0f = 1.4m，1f = ∞），并联动 CameraX 对焦。
     */
    fun updateManualFocus(normalized: Float, previewView: PreviewView? = null) {
        val clamped = normalized.coerceIn(0f, 1f)
        manualFocusNormalized = clamped
        val pv = previewView ?: return
        val cam = boundCamera ?: return
        val w = pv.width.coerceAtLeast(1).toFloat()
        val h = pv.height.coerceAtLeast(1).toFloat()
        // 根据对焦环旋角微调测光对焦采样点，保持 CameraX 实时响应
        val sampleX = w * (0.35f + 0.30f * clamped)
        val sampleY = h * 0.50f
        val point = pv.meteringPointFactory.createPoint(sampleX, sampleY)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF)
            .setAutoCancelDuration(4, TimeUnit.SECONDS)
            .build()
        runCatching { cam.cameraControl.startFocusAndMetering(action) }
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
        if (!hasCameraPermission || activeSurfaceOwner != owner) return

        val token = ++bindGeneration
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)

        providerFuture.addListener({
            if (token != bindGeneration || activeSurfaceOwner != owner) {
                return@addListener
            }
            try {
                val provider = providerFuture.get()
                val primarySelector = if (useFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }

                // 尝试模式 A：HARDWARE_CONCURRENT 真并发双摄
                if (dualCameraEnabled && secondaryPreviewView != null) {
                    val concurrentPair = findFrontBackConcurrentSelectors(context, provider)
                    if (concurrentPair != null) {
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
                                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                .setFlashMode(
                                    if (flashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF,
                                )
                                .build()

                            val secondaryPreview = Preview.Builder()
                                .setResolutionSelector(resSelector)
                                .build()
                                .also { it.surfaceProvider = secondaryPreviewView.surfaceProvider }
                            val secondaryCap = ImageCapture.Builder()
                                .setResolutionSelector(resSelector)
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
                                imageCapture = primaryCap
                                secondaryImageCapture = secondaryCap
                                boundOwner = owner
                                cameraAvailable = true
                                dualCaptureMode = DualCaptureMode.HARDWARE_CONCURRENT
                                applyBoundCameraCapabilities(pCam)
                                true
                            } else {
                                false
                            }
                        }.getOrDefault(false)

                        if (boundConcurrent) {
                            return@addListener
                        }
                    }
                    // 硬件不支持并发或并发绑定异常：无缝优雅降级为模式 B 智能分时双拍
                    dualCaptureMode = DualCaptureMode.DUAL_STAGE_SMART_CAPTURE
                    boundSecondaryCamera = null
                    secondaryImageCapture = null
                } else {
                    boundSecondaryCamera = null
                    secondaryImageCapture = null
                }

                // 单路主摄绑定（普通模式 & DUAL_STAGE_SMART_CAPTURE 降级取景期）
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setFlashMode(
                        if (flashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
                    )
                    .build()

                provider.unbindAll()
                val cam = provider.bindToLifecycle(lifecycleOwner, primarySelector, preview, capture)
                boundProvider = provider
                boundCamera = cam
                imageCapture = capture
                boundOwner = owner
                cameraAvailable = true
                applyBoundCameraCapabilities(cam)
            } catch (_: Throwable) {
                cameraAvailable = false
                boundCamera = null
                boundSecondaryCamera = null
                imageCapture = null
                secondaryImageCapture = null
                if (boundOwner == owner) {
                    boundOwner = CameraSurfaceOwner.NONE
                }
            }
        }, executor)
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

        val expState = cam.cameraInfo.exposureState
        val range: Range<Int> = expState.exposureCompensationRange
        exposureRange = range.lower..range.upper
        val rawStep = expState.exposureCompensationStep.toFloat()
        if (rawStep > 0f) exposureStep = rawStep
        exposureIndex = exposureIndex.coerceIn(exposureRange.first, exposureRange.last)
        if (expState.isExposureCompensationSupported) {
            runCatching { cam.cameraControl.setExposureCompensationIndex(exposureIndex) }
        }
    }

    /**
     * 安全解绑：仅释放属于该 owner 的绑定，避免退出中的旧形态误解绑新激活形态。
     */
    fun unbindSurface(owner: CameraSurfaceOwner) {
        if (boundOwner != owner) return
        releaseCurrentBinding()
    }

    fun releaseCurrentBinding() {
        bindGeneration++
        runCatching { boundProvider?.unbindAll() }
        boundCamera = null
        boundSecondaryCamera = null
        imageCapture = null
        secondaryImageCapture = null
        boundOwner = CameraSurfaceOwner.NONE
        isCapturingDualStageTwo = false
        lastDispatchedHwZoom = Float.NaN
        lastZoomDispatchAtMs = 0L
    }

    fun takePicture(
        context: Context,
        onSaved: (File) -> Unit,
        onError: () -> Unit,
        targetAspectRatio: Float = com.lifecamera.app.camera.ViewfinderAspectContract.PRO_ASPECT_RATIO,
    ) {
        val capture = imageCapture
        if (capture == null || !hasCameraPermission || !cameraAvailable) {
            onError()
            return
        }
        applyFlashModeToCapture()
        val outFile = PhotoStorage.createCaptureFile(context)
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outFile).build()
        val mainExecutor = ContextCompat.getMainExecutor(context)
        capture.takePicture(
            outputOptions,
            mainExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    CoroutineScope(Dispatchers.IO).launch {
                        PhotoStorage.cropCapturedPhotoToAspectRatio(outFile, targetAspectRatio)
                        mainExecutor.execute { onSaved(outFile) }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    onError()
                }
            },
        )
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
    ) {
        val primaryCap = imageCapture
        if (primaryCap == null || !hasCameraPermission || !cameraAvailable) {
            onError()
            return
        }

        val capturedShape = dualLayoutShape
        val capturedAnchor = dualPipAnchor
        val capturedPrimaryIsFront = useFrontCamera
        val capturedSecondaryIsFront = !capturedPrimaryIsFront
        val capturedFocalMm = equivalentFocalLengthMm()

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
                    if (!pOk) {
                        onError()
                        return@launch
                    }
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
                        )
                    }
                    if (composed != null) {
                        onSaved(composed)
                    } else {
                        onError()
                    }
                } else {
                    // 模式 B：DUAL_STAGE_SMART_CAPTURE 两段式极速合拍
                    applyFlashModeToCapture()
                    val pOk = captureToFileSuspend(context, primaryCap, primaryTemp)
                    if (!pOk) {
                        onError()
                        return@launch
                    }

                    isCapturingDualStageTwo = true
                    var sOk = false
                    val provider = boundProvider
                    if (provider != null && primaryPreviewView != null) {
                        sOk = withTimeoutOrNull(1400L) {
                            runCatching {
                                val oppositeSelector = if (capturedPrimaryIsFront) {
                                    CameraSelector.DEFAULT_BACK_CAMERA
                                } else {
                                    CameraSelector.DEFAULT_FRONT_CAMERA
                                }
                                val stage2Preview = Preview.Builder().build().also {
                                    it.surfaceProvider = primaryPreviewView.surfaceProvider
                                }
                                val stage2Cap = ImageCapture.Builder()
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

                    // 缓存另一侧抓拍缩略图供下次降级副窗实时预演
                    if (sOk && secondaryTemp.exists() && secondaryTemp.length() > 0L) {
                        val thumb = withContext(Dispatchers.IO) {
                            runCatching {
                                BitmapFactory.decodeFile(
                                    secondaryTemp.absolutePath,
                                    BitmapFactory.Options().apply { inSampleSize = 4 },
                                )
                            }.getOrNull()
                        }
                        if (thumb != null) {
                            lastSecondaryPreviewBitmap = thumb
                        }
                    }

                    isCapturingDualStageTwo = false

                    // 恢复原主镜头取景
                    if (primaryPreviewView != null && activeSurfaceOwner != CameraSurfaceOwner.NONE) {
                        bindSurface(
                            owner = activeSurfaceOwner,
                            context = context,
                            lifecycleOwner = lifecycleOwner,
                            previewView = primaryPreviewView,
                            secondaryPreviewView = secondaryPreviewView,
                        )
                    }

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
                        )
                    }
                    if (composed != null) {
                        onSaved(composed)
                    } else {
                        onError()
                    }
                }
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
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outFile).build()
        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    if (cont.isActive) cont.resume(outFile.exists() && outFile.length() > 0L)
                }

                override fun onError(exception: ImageCaptureException) {
                    if (cont.isActive) cont.resume(false)
                }
            },
        )
    }

    private fun applyFlashModeToCapture() {
        imageCapture?.flashMode = if (flashEnabled) {
            ImageCapture.FLASH_MODE_ON
        } else {
            ImageCapture.FLASH_MODE_OFF
        }
    }

    companion object {
        val ZOOM_PRESETS = listOf(0.5f, 1f, 2f, 5f)
        private val SHUTTER_SPEEDS = listOf("1/500", "1/250", "1/125", "1/60", "1/30", "1/15", "1/8")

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
        CameraHardwareSession(initialHasPermission = granted)
    }
}
