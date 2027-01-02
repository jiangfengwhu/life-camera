package com.lifecamera.app.ui.camera

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ColorMatrix as AndroidColorMatrix
import android.graphics.ColorMatrixColorFilter as AndroidColorMatrixColorFilter
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader as AndroidShader
import android.net.Uri
import android.provider.Settings
import android.view.OrientationEventListener
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.audio.rememberProHorizonLevelState
import com.lifecamera.app.camera.ViewfinderAspectContract
import com.lifecamera.app.data.CameraPreferenceContract
import com.lifecamera.app.data.CameraPreferenceSnapshot
import com.lifecamera.app.data.GalleryScalabilityContract
import com.lifecamera.app.data.IdempotentResourceGuard
import com.lifecamera.app.data.LocalAlbumPhoto
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PhotoStorage
import com.lifecamera.app.data.SelfieMirrorPolicy
import com.lifecamera.app.data.StorageHealthLevel
import com.lifecamera.app.data.StoragePreflightResult
import com.lifecamera.app.data.runSuspendCatching
import com.lifecamera.app.shaders.CncWellChamferShader
import com.lifecamera.app.shaders.OpticalLensTransitionShader
import com.lifecamera.app.shaders.PicoAnodizedChassisShader
import com.lifecamera.app.shaders.cncObsidianChassis
import com.lifecamera.app.ui.accessibility.AccessibilitySemanticsContract
import com.lifecamera.app.ui.accessibility.AppAccessibilityLabelSpec
import com.lifecamera.app.ui.camera.motion.CameraMotionTokens
import com.lifecamera.app.ui.components.IrisShutterOverlay
import com.lifecamera.app.ui.darkroom.BatchImportProgress
import com.lifecamera.app.ui.layout.EdgeToEdgeInsetsContract
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 顶部「相机 | 相册」双模切换胶囊单标签项：
 * - 按下缩放弹簧（`0.95f`）保留 `State<Float>` 引用并在 `graphicsLayer` 阶段延迟读取 `.value`（60fps 零重组）；
 * - 标准两段式机械触觉：按下上升沿触发 `HapticCue.TICK`，释放切换页面触发 `HapticCue.CLICK`。
 */
@Composable
private fun PicoModeTabItem(
    label: String,
    isSelected: Boolean,
    selectedInk: Color,
    unselectedInk: Color,
    tabWidthDp: Dp,
    enabled: Boolean,
    tactile: TactileEngine,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var wasPressed by remember { mutableStateOf(false) }
    LaunchedEffect(isPressed, enabled) {
        if (isPressed && !wasPressed && enabled) {
            tactile.haptic(HapticCue.TICK)
        }
        wasPressed = isPressed
    }
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 560f),
        label = "pico_mode_tab_press_scale",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .width(tabWidthDp)
            .height(24.dp)
            .graphicsLayer {
                val s = pressScaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
    ) {
        Text(
            text = label,
            color = if (isSelected) selectedInk else unselectedInk,
            fontSize = 11.5.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * 双形态纯摄影相机单一共享取景器与连续一体实体形变容器：
 * - 零 fadeIn / fadeOut / Crossfade，全程共享同一个活的 `CameraLiveViewfinder`（PreviewView）实例，形态切换零黑帧
 * - 通过单一可逆物理弹簧 `proExpandAnim (0f ↔ 1f)` 驱动统一连续变形（`DualFormMorphChoreography`）：
 *   1. 整体外壳统一过渡：单块连续圆角机身底壳从半屏（~54% H，28dp 圆角）平滑扩张至全屏（100% H，0dp 圆角），
 *      整块机身底色统一由朱红插值过渡至 CNC 黑曜石（#1F1C20），彻底消除中段黑带腰斩断层
 *   2. 两段式连续下拉切专业相机（`TwoStagePullDownContract`）：无「专业模式」按钮，在半屏 Pico Cam 机身任意区域继续向下拖拽超过 `88dp`（或轻快甩滑 `velocityY > 850f`，伴随底边弹性延展、微胶囊底色与文案高亮切换与 `HapticCue.TICK` 触觉咔哒），松手即丝滑变形进入全屏专业相机
 *   3. 错峰物理退场与进场：
 *      - `0.00f -> 0.35f`：Pico 专属控件（左右 CNC 按键与便携机身控件）平滑收拢微缩退场
 *      - `0.15f -> 0.85f`：共享取景器连续平滑放大并落位至 `(Not Boring) Camera` 3:4 主取景框位置
 *      - `0.40f -> 1.00f`：专业相机 CNC 控件（紫轮、闪光拨杆、左上双石墨键、焦段滑槽、琥珀轮、R12 HUD）带微位移与弹性缩放丝滑浮现
 *   4. 共享快门 180° 3D 翻转变形（`0.05f -> 0.85f` / `0.15f -> 0.75f`，过 `0.45f` 背面翻出陶瓷白 `+` 键帽并触发卡扣触觉与音效）
 *   5. 双向丝滑收起：全屏专业相机支持顶部微胶囊下拉或底部轻上滑返回半屏 Pico Cam / 主照片墙
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DualFormCameraHost(
    cameraMode: CameraFormMode,
    picoOpenAnim: Animatable<Float, AnimationVector1D>,
    proExpandAnim: Animatable<Float, AnimationVector1D>,
    session: CameraHardwareSession,
    memories: List<MemoryRecord>,
    tactile: TactileEngine,
    onClose: () -> Unit,
    onExpandToPro: () -> Unit,
    onCollapseToPico: () -> Unit,
    onPhotoCaptured: (photoFile: File) -> Unit,
    modifier: Modifier = Modifier,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    externalStage2PullDp: Float = 0f,
    onPreflightCaptureStorage: (() -> StoragePreflightResult)? = null,
    onStorageGuardNotice: ((String) -> Unit)? = null,
    onCameraPreferenceChanged: (((CameraPreferenceSnapshot) -> CameraPreferenceSnapshot) -> Unit)? = null,
    renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    tiltXProvider: () -> Float = { tiltX },
    tiltYProvider: () -> Float = { tiltY },
    importedSourceUris: Set<String> = emptySet(),
    batchImportProgress: BatchImportProgress? = null,
    onSelectAlbumPhoto: ((uri: Uri, dateTakenMillis: Long) -> Unit)? = null,
    onBatchImportAlbumPhotos: ((List<LocalAlbumPhoto>) -> Unit)? = null,
    onCancelBatchImport: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val latestOnPhotoCaptured by rememberUpdatedState(onPhotoCaptured)
    // Pico Cam 内置两页水平滑动进度：0f = 相机，1f = 相册（收起或进入 Pro 全屏时自动复位至相机页）
    val picoPageAnim = remember { Animatable(0f) }
    var pageFlingJob by remember { mutableStateOf<Job?>(null) }
    // R115：半屏相机抽屉存活期间只要访问过内嵌相册即保活滚动位置与选中集，关闭抽屉时统一释放
    var hasOpenedAlbumInSession by remember { mutableStateOf(false) }
    val latestOnCloseForBack by rememberUpdatedState(onClose)
    val latestOnCollapseToPicoForBack by rememberUpdatedState(onCollapseToPico)
    LaunchedEffect(cameraMode) {
        if (cameraMode == CameraFormMode.CLOSED) {
            hasOpenedAlbumInSession = false
        }
        if (cameraMode == CameraFormMode.CLOSED || cameraMode == CameraFormMode.PRO_FULLSCREEN) {
            pageFlingJob?.cancel()
            if (picoPageAnim.value != 0f) {
                picoPageAnim.snapTo(0f)
            }
        }
    }
    LaunchedEffect(cameraMode, picoPageAnim, proExpandAnim) {
        if (cameraMode == CameraFormMode.CLOSED) return@LaunchedEffect
        snapshotFlow {
            picoPageAnim.value > DualFormBackAndLayoutContract.ALBUM_OFFSCREEN_THRESHOLD &&
                proExpandAnim.value < DualFormBackAndLayoutContract.ALBUM_OFFSCREEN_PRO_EXPAND_THRESHOLD
        }.collectLatest { visible ->
            if (visible) {
                hasOpenedAlbumInSession = true
            }
        }
    }
    // R115 分层系统返回：全屏 Pro -> 半屏 Pico 相机；半屏内嵌相册 -> 半屏 Pico 相机；半屏 Pico 相机 -> 关闭抽屉回 3D 书架
    BackHandler(enabled = cameraMode != CameraFormMode.CLOSED) {
        when (
            DualFormBackAndLayoutContract.resolveBackTarget(
                cameraMode = cameraMode,
                picoPageProgress = picoPageAnim.value,
                isCapturing = session.isCapturing,
            )
        ) {
            DualFormBackTarget.COLLAPSE_PRO_TO_PICO -> {
                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                latestOnCollapseToPicoForBack()
            }
            DualFormBackTarget.SWITCH_ALBUM_TO_CAMERA -> {
                tactile.haptic(HapticCue.CLICK)
                pageFlingJob?.cancel()
                pageFlingJob = scope.launch {
                    picoPageAnim.animateTo(
                        0f,
                        spring(dampingRatio = 0.82f, stiffness = 340f),
                    )
                }
            }
            DualFormBackTarget.DISMISS_CAMERA_DRAWER -> {
                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                latestOnCloseForBack()
            }
            DualFormBackTarget.NONE -> Unit
        }
    }
    LaunchedEffect(tactile, renderTier) {
        tactile.activeRenderTier = renderTier
    }

    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var secondaryPreviewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var liveMirrorRefBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var pipBoundsInRoot by remember { mutableStateOf(Rect.Zero) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var focusGeneration by remember { mutableIntStateOf(0) }
    var evAdjustGeneration by remember { mutableIntStateOf(0) }
    var manualFocusRingVisible by remember { mutableStateOf(false) }

    // 瞬态 HUD 活跃状态（紫色风格滚轮 / 琥珀曝光滚轮 / 左侧变焦滑槽 / 珊瑚红手动对焦环 / 胶片色系瞬态光学微印章）
    var styleScrollActive by remember { mutableStateOf(false) }
    var filmStockToastState by remember { mutableStateOf(FilmStockToastState.HIDDEN) }
    var filmStockToastAlpha by remember { mutableFloatStateOf(0f) }
    var exposureScrollActive by remember { mutableStateOf(false) }
    var zoomScrollActive by remember { mutableStateOf(false) }
    var manualFocusDragActive by remember { mutableStateOf(false) }
    val styleHudAnim = remember { Animatable(0f) }
    val evHudAnim = remember { Animatable(0f) }
    val evCapsuleAnim = remember { Animatable(0f) }
    val zoomHudAnim = remember { Animatable(0f) }
    val zoomCapsuleAnim = remember { Animatable(0f) }
    val manualFocusCapsuleAnim = remember { Animatable(0f) }
    val focusBreathingScaleAnim = remember { Animatable(1f) }
    val gridDimAnim = remember { Animatable(1f) }
    var styleHideJob by remember { mutableStateOf<Job?>(null) }
    var evHideJob by remember { mutableStateOf<Job?>(null) }
    var evCapsuleHideJob by remember { mutableStateOf<Job?>(null) }
    var zoomHideJob by remember { mutableStateOf<Job?>(null) }
    var zoomCapsuleHideJob by remember { mutableStateOf<Job?>(null) }
    var manualFocusCapsuleHideJob by remember { mutableStateOf<Job?>(null) }
    var focusBreathingResetJob by remember { mutableStateOf<Job?>(null) }

    // 取景器镜间快门曜石黑瞬暗、取景窗 0.988× 微压回弹、切镜光学快门帘、频闪、镜头微弹与橄榄闪光灯充能/放电状态
    val shutterCurtainAlpha = remember { Animatable(0f) }
    val handoffCurtainAlpha = remember { Animatable(0f) }
    val viewfinderPulseAlpha = remember { Animatable(0f) }
    var shutterCeremonyState by remember { mutableStateOf(ShutterCeremonyState.IDLE) }
    var shutterCompressionScale by remember { mutableFloatStateOf(1f) }
    val lensBounceScale = remember { Animatable(1f) }
    val shutterPressAnim = remember { Animatable(0f) }
    val picoStrobeAnim = remember { Animatable(0f) }
    val oliveFlashDischargeAnim = remember { Animatable(0f) }
    val oliveFlashChargeElapsedMs = remember { Animatable(PicoCameraPhysicsContract.FLASH_CHARGE_DURATION_MS) }
    var oliveFlashChargeJob by remember { mutableStateOf<Job?>(null) }

    fun triggerOliveFlashChargePulse() {
        oliveFlashChargeJob?.cancel()
        oliveFlashChargeJob = scope.launch {
            oliveFlashChargeElapsedMs.snapTo(0f)
            oliveFlashChargeElapsedMs.animateTo(
                targetValue = PicoCameraPhysicsContract.FLASH_CHARGE_DURATION_MS,
                animationSpec = tween(
                    durationMillis = PicoCameraPhysicsContract.FLASH_CHARGE_DURATION_MS.toInt(),
                    easing = LinearEasing,
                ),
            )
        }
    }

    // Pico 三键错峰弹升（快门先出 → 左右键与拨片 +40ms 跟进）
    val picoShutterPopAnim = remember { Animatable(0f) }
    val picoSideButtonsPopAnim = remember { Animatable(0f) }
    val picoTraySeatAnim = remember { Animatable(0f) }

    // 专业机身 CNC 控件错峰入槽（+60ms 紫轮 / +95ms 闪光 / +110ms 左上双键 / +130ms 底左焦段&底右琥珀 / +160ms R12 HUD）
    val seatPurpleWheelAnim = remember { Animatable(0f) }
    val seatPurpleSpinAnim = remember { Animatable(0f) }
    val seatFlashToggleAnim = remember { Animatable(0f) }
    val seatTopLeftBtn1Anim = remember { Animatable(0f) }
    val seatTopLeftBtn2Anim = remember { Animatable(0f) }
    val seatBottomSideAnim = remember { Animatable(0f) }
    val seatAmberSpinAnim = remember { Animatable(0f) }
    val seatAmberGlowAnim = remember { Animatable(0f) }
    val seatBottomHudAnim = remember { Animatable(0f) }

    // 右下琥珀滚轮相对根机身的真实屏幕矩形与全局漫反射 GI Bounce 强度
    var chassisRootOffset by remember { mutableStateOf(Offset.Zero) }
    var amberWellRect by remember { mutableStateOf(Rect.Zero) }
    var flashSwitchRect by remember { mutableStateOf(Rect.Zero) }
    val amberChassisGlowAnim = remember { Animatable(0.68f) }

    // 两段式下拉第二段拖拽距离（dp），用于实时驱动底部弹性延展微文案与跨阈值触觉咔哒
    var localStage2PullDp by remember { mutableFloatStateOf(0f) }
    val activeStage2PullDp = maxOf(localStage2PullDp, externalStage2PullDp)
    val isStage2Pulling = activeStage2PullDp > 1f

    // 双形态无缝下拉退场物理微缩阻尼缩放（1.0f -> 0.94f）与顶部回弹保护偏移
    val interactiveDismissScaleAnim = remember { Animatable(1f) }
    val interactiveTopBounceAnim = remember { Animatable(0f) }
    var isInteractiveDismissDragging by remember { mutableStateOf(false) }

    LaunchedEffect(cameraMode) {
        if (cameraMode != CameraFormMode.CLOSED) {
            isInteractiveDismissDragging = false
            launch { interactiveDismissScaleAnim.animateTo(1f, CameraMotionTokens.PicoEntrySpring) }
            launch { interactiveTopBounceAnim.animateTo(0f, CameraMotionTokens.PicoEntrySpring) }
        }
    }

    val isProInteractive = cameraMode == CameraFormMode.PRO_FULLSCREEN
    val isPicoInteractive = cameraMode == CameraFormMode.PICO_PORTABLE

    // 仅在 Pro 形态活跃且非拍照/非热降级态下监听低功耗重力水平仪，水平对齐边沿触发单次 HapticCue.TICK 轻触觉
    val proHorizonLevelState by rememberProHorizonLevelState(
        enabled = isProInteractive && session.activeSurfaceOwner == CameraSurfaceOwner.SHARED && !session.isCapturing,
        renderTier = renderTier,
        onLevelAlignedHaptic = { tactile.haptic(HapticCue.TICK) },
    )

    // Pro 胶片色系切换 1100ms 瞬态光学微印章帧时钟（到期自动停表归零，零后台空转、零常驻遮挡、Pico 零侵入）
    LaunchedEffect(filmStockToastState.generation, filmStockToastState.isVisible, isProInteractive) {
        if (!isProInteractive || !filmStockToastState.isVisible) {
            filmStockToastAlpha = 0f
            return@LaunchedEffect
        }
        while (filmStockToastState.isVisible && isProInteractive) {
            withFrameNanos {
                val nowMs = android.os.SystemClock.elapsedRealtime()
                val nextAlpha = ProViewfinderOpticalCraftContract.computeFilmStockIndicatorAlpha(
                    state = filmStockToastState,
                    nowMs = nowMs,
                )
                filmStockToastAlpha = nextAlpha
                if (ProViewfinderOpticalCraftContract.isFilmStockToastExpired(filmStockToastState, nowMs)) {
                    filmStockToastState = FilmStockToastState.HIDDEN
                    filmStockToastAlpha = 0f
                }
            }
        }
    }

    var hasRequestedCameraPermissionOnce by remember { mutableStateOf(false) }
    var hasAutoRequestedCameraPermission by remember { mutableStateOf(false) }
    var cameraPermissionCheckNonce by remember { mutableIntStateOf(0) }

    val cameraPermissionUiState = remember(
        session.hasCameraPermission,
        hasRequestedCameraPermissionOnce,
        cameraPermissionCheckNonce,
    ) {
        val activity = findHostActivity(context)
        val shouldShowRationale = activity != null &&
            ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)
        DualCameraResilienceContract.resolvePermissionUiState(
            isGranted = session.hasCameraPermission,
            isPartialVisualGranted = false,
            hasRequestedOnce = hasRequestedCameraPermissionOnce,
            shouldShowRationale = shouldShowRationale,
        )
    }

    fun openAppPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse(DualCameraResilienceContract.buildAppSettingsUriSpec(context.packageName)),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasRequestedCameraPermissionOnce = true
        session.hasCameraPermission = granted
        cameraPermissionCheckNonce++
    }

    // 统一成片收起与显影闭环：无论 Pico 单摄、Pro 单摄、并发双摄、分时双拍（DUAL_STAGE_SMART_CAPTURE）还是相册兜底，
    // 只要成片成功落盘，均释放快门仪式状态机并触发上层平滑收起相机 → 回首页星海画廊 → 聚焦最新展品播放两幕式显影仪式。
    fun completeCapturedPhoto(outFile: File, pulseJob: Job? = null) {
        scope.launch {
            try {
                runCatching { pulseJob?.join() }
                val nowMs = android.os.SystemClock.elapsedRealtime()
                if (shutterCeremonyState.isDualStageCapture && !shutterCeremonyState.dualStageSecondFrameCompleted) {
                    shutterCeremonyState = CameraShutterCeremonyContract.reduceShutterCeremony(
                        shutterCeremonyState,
                        ShutterCeremonyEvent.DualStageSecondFrameCaptured(nowMs),
                    )
                }
                shutterCeremonyState = CameraShutterCeremonyContract.reduceShutterCeremony(
                    shutterCeremonyState,
                    ShutterCeremonyEvent.CapturePersisted(nowMs),
                )
                shutterCompressionScale = 1f
                shutterCurtainAlpha.snapTo(0f)
                tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.85f)
                session.finishCapture()
                latestOnPhotoCaptured(outFile)
            } finally {
                shutterCompressionScale = 1f
                session.finishCapture()
            }
        }
    }

    // 8000ms 快门异常超时自愈看门狗：确保 CameraX 落盘异常或中断时快门帘 100% 自动复原，绝不黑屏卡死
    LaunchedEffect(shutterCeremonyState.generation, shutterCeremonyState.phase) {
        if (shutterCeremonyState.phase == ShutterCeremonyPhase.IDLE) return@LaunchedEffect
        val startedAt = shutterCeremonyState.startedAtMs
        val nowMs = android.os.SystemClock.elapsedRealtime()
        val remainingMs = (CameraShutterCeremonyContract.SELF_HEAL_TIMEOUT_MS - (nowMs - startedAt))
            .coerceAtLeast(0L)
        if (remainingMs > 0L) {
            delay(remainingMs)
        }
        val healed = CameraShutterCeremonyContract.reduceShutterCeremony(
            shutterCeremonyState,
            ShutterCeremonyEvent.Tick(android.os.SystemClock.elapsedRealtime()),
        )
        if (healed.selfHealedByTimeout) {
            shutterCeremonyState = healed
            shutterCompressionScale = 1f
            shutterCurtainAlpha.snapTo(0f)
            session.resetCaptureOnError()
        }
    }

    // 监听分时双摄两段式第二帧切换节拍，确保第二帧未完成前状态机严禁过早收起相机
    var wasDualStageTwoActive by remember { mutableStateOf(false) }
    LaunchedEffect(session.isCapturingDualStageTwo) {
        val activeNow = session.isCapturingDualStageTwo
        val nowMs = android.os.SystemClock.elapsedRealtime()
        if (activeNow && !wasDualStageTwoActive) {
            shutterCeremonyState = CameraShutterCeremonyContract.reduceShutterCeremony(
                shutterCeremonyState,
                ShutterCeremonyEvent.DualStageFirstFrameCaptured(nowMs),
            )
        } else if (!activeNow && wasDualStageTwoActive) {
            shutterCeremonyState = CameraShutterCeremonyContract.reduceShutterCeremony(
                shutterCeremonyState,
                ShutterCeremonyEvent.DualStageSecondFrameCaptured(nowMs),
            )
        }
        wasDualStageTwoActive = activeNow
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null && session.tryBeginCapture()) {
            scope.launch {
                val copied = withContext(Dispatchers.IO) { PhotoStorage.copyFromUri(context, uri) }
                if (copied != null) {
                    val nowMs = android.os.SystemClock.elapsedRealtime()
                    shutterCeremonyState = CameraShutterCeremonyContract.reduceShutterCeremony(
                        shutterCeremonyState,
                        ShutterCeremonyEvent.TriggerShutter(
                            nowMs = nowMs,
                            isProMode = isProInteractive,
                            isDualStageCapture = false,
                            renderTier = renderTier,
                        ),
                    )
                    if (isProInteractive) {
                        tactile.playProLeafShutter()
                        playProShutterPulse(
                            shutterCurtainAlpha = shutterCurtainAlpha,
                            viewfinderPulseAlpha = viewfinderPulseAlpha,
                            renderTier = renderTier,
                        ) { _, _, scale ->
                            shutterCompressionScale = scale
                        }
                    } else {
                        tactile.playPicoShutter()
                        playPicoShutterPulse(
                            shutterCurtainAlpha = shutterCurtainAlpha,
                            viewfinderPulseAlpha = viewfinderPulseAlpha,
                            renderTier = renderTier,
                        ) { _, _, scale ->
                            shutterCompressionScale = scale
                        }
                    }
                    completeCapturedPhoto(copied)
                } else {
                    shutterCeremonyState = CameraShutterCeremonyContract.reduceShutterCeremony(
                        shutterCeremonyState,
                        ShutterCeremonyEvent.CaptureFailedOrCancelled(android.os.SystemClock.elapsedRealtime()),
                    )
                    shutterCompressionScale = 1f
                    session.finishCapture()
                }
            }
        }
    }

    // 监听快门 180° 翻转越过 p = 0.45f 中点（双向触发机械卡扣触觉与音效）
    LaunchedEffect(proExpandAnim) {
        var prev = proExpandAnim.value
        snapshotFlow { proExpandAnim.value }.collectLatest { current ->
            if (CameraMotionTokens.didCrossThreshold(prev, current, CameraMotionTokens.SHUTTER_LATCH_THRESHOLD)) {
                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.9f)
            }
            prev = current
        }
    }

    // Pico 弹出 / 收起三键错峰与托盘回位编排
    LaunchedEffect(cameraMode) {
        if (cameraMode == CameraFormMode.PICO_PORTABLE) {
            manualFocusRingVisible = false
            launch {
                picoTraySeatAnim.animateTo(1f, CameraMotionTokens.PicoEntrySpring)
            }
            launch {
                delay(CameraMotionTokens.PICO_CONTROLS_BASE_DELAY_MS)
                picoShutterPopAnim.animateTo(1f, CameraMotionTokens.PicoControlsPopSpring)
            }
            launch {
                delay(CameraMotionTokens.PICO_CONTROLS_BASE_DELAY_MS + CameraMotionTokens.PICO_CONTROLS_STAGGER_MS)
                picoSideButtonsPopAnim.animateTo(1f, CameraMotionTokens.PicoControlsPopSpring)
            }
        } else if (cameraMode == CameraFormMode.CLOSED) {
            manualFocusRingVisible = false
            // 收起时三键 120ms 干脆收回红壳，暗梅托盘上弹回位
            launch { picoSideButtonsPopAnim.animateTo(0f, tween(120)) }
            launch { picoShutterPopAnim.animateTo(0f, tween(120)) }
            launch { picoTraySeatAnim.animateTo(0f, CameraMotionTokens.PicoRetractSpring) }
        }
    }

    // 专业机身 CNC 控件错峰入槽编排（支持中途打断平滑折返）
    LaunchedEffect(cameraMode == CameraFormMode.PRO_FULLSCREEN) {
        if (cameraMode == CameraFormMode.PRO_FULLSCREEN) {
            // +60ms：顶部紫色 3D 滚轮（附带 +1.5 齿距入位自转惯性）
            launch {
                delay(CameraMotionTokens.PRO_SEAT_PURPLE_WHEEL_DELAY_MS)
                launch { seatPurpleWheelAnim.animateTo(1f, CameraMotionTokens.ProDeckSeatSpring) }
                seatPurpleSpinAnim.snapTo(-1.5f * CameraMotionTokens.PURPLE_WHEEL_DETENT_RAD)
                seatPurpleSpinAnim.animateTo(0f, CameraMotionTokens.ProDeckSeatSpring)
            }
            // +95ms：右上烈焰橙红闪光拨杆
            launch {
                delay(CameraMotionTokens.PRO_SEAT_FLASH_TOGGLE_DELAY_MS)
                seatFlashToggleAnim.animateTo(1f, CameraMotionTokens.ProDeckSeatSpring)
            }
            // +110ms：顶左双石墨圆键（错峰 25ms 垂直顶出）
            launch {
                delay(CameraMotionTokens.PRO_SEAT_GRAPHITE_BUTTONS_DELAY_MS)
                seatTopLeftBtn1Anim.animateTo(1f, CameraMotionTokens.ProDeckSeatSpring)
            }
            launch {
                delay(CameraMotionTokens.PRO_SEAT_GRAPHITE_BUTTONS_DELAY_MS + CameraMotionTokens.PRO_SEAT_GRAPHITE_SECOND_STAGGER_MS)
                seatTopLeftBtn2Anim.animateTo(1f, CameraMotionTokens.ProDeckSeatSpring)
            }
            // +130ms：底左焦段滑槽 & 底右琥珀 3D 滚轮（+2.0 齿距自转 + 暖橙环境光 0f → 1f）
            launch {
                delay(CameraMotionTokens.PRO_SEAT_BOTTOM_SIDE_DELAY_MS)
                launch { seatBottomSideAnim.animateTo(1f, CameraMotionTokens.ProDeckSeatSpring) }
                launch { seatAmberGlowAnim.animateTo(1f, tween(260)) }
                seatAmberSpinAnim.snapTo(-2.0f * CameraMotionTokens.AMBER_WHEEL_DETENT_RAD)
                seatAmberSpinAnim.animateTo(0f, CameraMotionTokens.ProDeckSeatSpring)
            }
            // +160ms：取景器底行 R12 等宽 HUD 上浮点亮
            launch {
                delay(CameraMotionTokens.PRO_SEAT_BOTTOM_HUD_DELAY_MS)
                seatBottomHudAnim.animateTo(1f, CameraMotionTokens.ProDeckSeatSpring)
            }
        } else {
            manualFocusRingVisible = false
            manualFocusDragActive = false
            filmStockToastState = FilmStockToastState.HIDDEN
            filmStockToastAlpha = 0f
            manualFocusCapsuleHideJob?.cancel()
            focusBreathingResetJob?.cancel()
            launch { manualFocusCapsuleAnim.animateTo(0f, tween(110)) }
            launch { focusBreathingScaleAnim.animateTo(1f, tween(120)) }
            launch { seatBottomHudAnim.animateTo(0f, tween(140)) }
            launch { seatBottomSideAnim.animateTo(0f, tween(160)) }
            launch { seatAmberGlowAnim.animateTo(0f, tween(160)) }
            launch { seatTopLeftBtn2Anim.animateTo(0f, tween(140)) }
            launch { seatTopLeftBtn1Anim.animateTo(0f, tween(140)) }
            launch { seatFlashToggleAnim.animateTo(0f, tween(140)) }
            launch { seatPurpleWheelAnim.animateTo(0f, tween(140)) }
        }
    }

    // 展开到位后平滑请求相机权限（避免用户拒绝后反复弹窗轰炸）
    LaunchedEffect(cameraMode, session.activeSurfaceOwner) {
        if (cameraMode != CameraFormMode.CLOSED &&
            session.activeSurfaceOwner == CameraSurfaceOwner.SHARED &&
            !session.hasCameraPermission &&
            !hasAutoRequestedCameraPermission
        ) {
            hasAutoRequestedCameraPermission = true
            delay(260L)
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // 轻量物理重力旋转监听（绑定 ON_RESUME/ON_PAUSE 自动启停杜绝后台耗电）与返回前台权限即时同步
    DisposableEffect(lifecycleOwner, context, session.activeSurfaceOwner) {
        val orientationListener = object : OrientationEventListener(context) {
            override fun onOrientationChanged(orientation: Int) {
                session.updateDeviceOrientationDegrees(orientation)
            }
        }
        fun syncOrientationListener(active: Boolean) {
            if (active && session.activeSurfaceOwner != CameraSurfaceOwner.NONE) {
                runCatching {
                    if (orientationListener.canDetectOrientation()) {
                        orientationListener.enable()
                    }
                }
            } else {
                runCatching { orientationListener.disable() }
            }
        }
        syncOrientationListener(
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
        )
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    val grantedNow = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.CAMERA,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (session.hasCameraPermission != grantedNow) {
                        session.hasCameraPermission = grantedNow
                    }
                    cameraPermissionCheckNonce++
                    syncOrientationListener(true)
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    syncOrientationListener(false)
                }
                else -> Unit
            }
        }
        val orientationDisposeGuard = IdempotentResourceGuard()
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            orientationDisposeGuard.releaseOnce {
                lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
                runCatching { orientationListener.disable() }
            }
        }
    }

    // 单一共享活 Surface 绑定：在 PICO 与 PRO 形态之间全程保持 SHARED 零解绑、零黑帧；
    // 开启前后置同框时自动尝试 CameraX ConcurrentCamera 真并发，不支持时无缝降级分时双拍；
    // 监听 Lifecycle ON_STOP 及时释放硬件并安全复位快门状态机，ON_START 自动恢复绑定。
    DisposableEffect(
        lifecycleOwner,
        session.activeSurfaceOwner,
        session.hasCameraPermission,
        session.useFrontCamera,
        session.dualCameraEnabled,
        previewViewRef,
        secondaryPreviewViewRef,
    ) {
        val pv = previewViewRef
        fun bindIfReady() {
            if (session.activeSurfaceOwner == CameraSurfaceOwner.SHARED &&
                session.hasCameraPermission &&
                pv != null
            ) {
                session.bindSurface(
                    owner = CameraSurfaceOwner.SHARED,
                    context = context,
                    lifecycleOwner = lifecycleOwner,
                    previewView = pv,
                    secondaryPreviewView = if (session.dualCameraEnabled) secondaryPreviewViewRef else null,
                )
            } else if (session.activeSurfaceOwner == CameraSurfaceOwner.NONE) {
                if (!session.hasPendingDeferredRelease) {
                    session.requestGracefulRelease(
                        owner = CameraSurfaceOwner.SHARED,
                        scope = scope,
                        trigger = CameraReleaseTrigger.DISMISS_TO_GALLERY,
                        isAppForeground = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
                        isThermalGuard = renderTier == CraftRenderTier.THERMAL_GUARD,
                    )
                }
            }
        }
        bindIfReady()

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    val trigger = if (event == Lifecycle.Event.ON_PAUSE) {
                        CameraReleaseTrigger.LIFECYCLE_ON_PAUSE
                    } else {
                        CameraReleaseTrigger.LIFECYCLE_ON_STOP
                    }
                    session.forceImmediateRelease(trigger)
                    session.abortDualCaptureOnLifecycleExit(context.cacheDir)
                    session.resetCaptureOnError()
                    session.cleanupDualTempBuffers(context.cacheDir)
                    shutterCeremonyState = CameraShutterCeremonyContract.reduceShutterCeremony(
                        shutterCeremonyState,
                        ShutterCeremonyEvent.CaptureFailedOrCancelled(android.os.SystemClock.elapsedRealtime()),
                    )
                    shutterCompressionScale = 1f
                    scope.launch {
                        shutterCurtainAlpha.snapTo(0f)
                        viewfinderPulseAlpha.snapTo(0f)
                    }
                }
                Lifecycle.Event.ON_START -> {
                    if (session.boundOwner == CameraSurfaceOwner.NONE) {
                        bindIfReady()
                    }
                }
                else -> Unit
            }
        }
        val cameraDisposeGuard = IdempotentResourceGuard()
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            cameraDisposeGuard.releaseOnce {
                lifecycleOwner.lifecycle.removeObserver(observer)
                val keepGraceWindow = session.hasPendingDeferredRelease &&
                    lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                    renderTier != CraftRenderTier.THERMAL_GUARD
                if (!keepGraceWindow) {
                    session.forceImmediateRelease(CameraReleaseTrigger.LIFECYCLE_ON_STOP)
                }
                session.cleanupDualTempBuffers(context.cacheDir)
            }
        }
    }

    // 监听主取景器 PreviewView.previewStreamState，实时同步 STREAMING 首帧信号至交接状态机
    DisposableEffect(previewViewRef, lifecycleOwner) {
        val pv = previewViewRef
        val streamObserver = Observer<PreviewView.StreamState> { streamState ->
            session.onPreviewStreamStateChanged(streamState)
        }
        if (pv != null) {
            runCatching {
                pv.previewStreamState.observe(lifecycleOwner, streamObserver)
            }
        }
        val streamDisposeGuard = IdempotentResourceGuard()
        onDispose {
            streamDisposeGuard.releaseOnce {
                if (pv != null) {
                    runCatching {
                        pv.previewStreamState.removeObserver(streamObserver)
                    }
                }
            }
        }
    }

    // 驱动切镜/重建 `#010102` 纯黑光学快门帘：满足 110ms 最小稳定窗 + 首帧 STREAMING 或 1.4s 兜底超时后物理阻尼平滑揭幕
    LaunchedEffect(session.handoffState) {
        val state = session.handoffState
        if (state.phase == LensSwitchHandoffPhase.SWITCHING_CURTAIN) {
            val targetAlpha = CameraWarmupAndHandoffContract.computeHandoffCurtainAlpha(
                state = state,
                nowMs = android.os.SystemClock.elapsedRealtime(),
            )
            if (targetAlpha > handoffCurtainAlpha.value) {
                handoffCurtainAlpha.snapTo(targetAlpha)
            }
            while (!session.evaluateHandoffCurtainRelease()) {
                delay(16L)
            }
            handoffCurtainAlpha.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.88f, stiffness = 460f),
            )
            session.settleHandoffToLive()
        } else if (handoffCurtainAlpha.value > 0.002f) {
            handoffCurtainAlpha.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.88f, stiffness = 460f),
            )
            if (state.phase == LensSwitchHandoffPhase.FIRST_FRAME_LOCKED) {
                session.settleHandoffToLive()
            }
        }
    }

    // 仅在冷启动从关闭态进入相机且尚未进入 STREAMING/未绑定共享 Surface 时拉起光学快门帘；
    // Pico ↔ Pro 形态切换严格禁止触发黑屏遮罩，确保 120fps 连续活流零闪烁；
    // 离开 Pro 形态（收起至 Pico 或关闭相机）时自动干净解除光学 AE/AF 锁定。
    var previousCameraMode by remember { mutableStateOf(cameraMode) }
    LaunchedEffect(cameraMode) {
        val prevMode = previousCameraMode
        previousCameraMode = cameraMode
        if (cameraMode == CameraFormMode.CLOSED) {
            session.abortDualCaptureOnLifecycleExit(context.cacheDir)
        }
        if (cameraMode != CameraFormMode.PRO_FULLSCREEN &&
            CameraOpticalFramingCraftContract.shouldAutoUnlockOnLensOrModeChange(
                state = session.opticalAeAfLockState,
                cameraClosedOrCollapsed = true,
            )
        ) {
            session.unlockAeAf(cancelHardwareFocus = true)
            focusPoint = null
        }
        val isSwitchingBetweenPicoAndPro =
            (prevMode == CameraFormMode.PICO_PORTABLE && cameraMode == CameraFormMode.PRO_FULLSCREEN) ||
                (prevMode == CameraFormMode.PRO_FULLSCREEN && cameraMode == CameraFormMode.PICO_PORTABLE)
        if (cameraMode != CameraFormMode.CLOSED &&
            session.handoffState.phase == LensSwitchHandoffPhase.LIVE &&
            CameraWarmupAndHandoffContract.shouldTriggerModeSwitchHandoffCurtain(
                isSwitchingBetweenPicoAndPro = isSwitchingBetweenPicoAndPro,
                isPreviewStreaming = session.isPreviewStreaming,
                isSharedSurfaceBound = session.boundOwner == CameraSurfaceOwner.SHARED,
                hasCameraPermission = session.hasCameraPermission,
            )
        ) {
            session.beginLensSwitchHandoff("${cameraMode.name}_${session.currentLensId()}")
        }
    }

    // 当切镜、切画幅或开启手动对焦外部解除 AE/AF 锁定时，同步清理残留锁定角标
    var wasAeAfLocked by remember { mutableStateOf(false) }
    LaunchedEffect(session.opticalAeAfLockState.isLocked) {
        val lockedNow = session.opticalAeAfLockState.isLocked
        if (wasAeAfLocked && !lockedNow) {
            focusPoint = null
        }
        wasAeAfLocked = lockedNow
    }

    // 分时双摄降级模式下的实时镜像参考预演帧采样（无上次另一侧抓拍帧时保持副窗实时鲜活，零黑屏）
    LaunchedEffect(
        session.dualCameraEnabled,
        session.dualCaptureMode,
        session.hasCameraPermission,
        session.cameraAvailable,
        session.lastSecondaryPreviewBitmap,
        previewViewRef,
    ) {
        if (!session.dualCameraEnabled ||
            session.dualCaptureMode == DualCaptureMode.HARDWARE_CONCURRENT ||
            !session.hasCameraPermission ||
            !session.cameraAvailable
        ) {
            liveMirrorRefBitmap = null
            return@LaunchedEffect
        }
        if (session.lastSecondaryPreviewBitmap != null) {
            liveMirrorRefBitmap = null
            return@LaunchedEffect
        }
        while (session.dualCameraEnabled &&
            session.dualCaptureMode == DualCaptureMode.DUAL_STAGE_SMART_CAPTURE &&
            session.lastSecondaryPreviewBitmap == null
        ) {
            val pv = previewViewRef
            if (pv != null && pv.width > 0 && pv.height > 0 && !session.isCapturing) {
                val snap = runSuspendCatching { pv.bitmap }.getOrNull()
                if (snap != null) {
                    liveMirrorRefBitmap = snap
                }
            }
            delay(280L)
        }
    }

    // 光学对焦测光角标收起由 OpticalFocusReticle 内置 1200ms 物理弹簧节拍自主驱动

    // 紫色风格滚轮 HUD 显隐 + 3×3 构图线 67ms 柔隐 / 停手 200ms 后 180ms 恢复
    fun handleStyleScrollActive(active: Boolean) {
        styleScrollActive = active
        styleHideJob?.cancel()
        if (active) {
            scope.launch {
                launch {
                    styleHudAnim.animateTo(1f, tween(CameraMotionTokens.HUD_GRID_DIM_MS, easing = CameraMotionTokens.HudSnapInEasing))
                }
                launch {
                    gridDimAnim.animateTo(0.18f, tween(CameraMotionTokens.HUD_GRID_DIM_MS, easing = CameraMotionTokens.HudSnapInEasing))
                }
            }
        } else {
            styleHideJob = scope.launch {
                delay(CameraMotionTokens.HUD_HOLD_AFTER_STOP_MS)
                launch {
                    styleHudAnim.animateTo(0f, tween(CameraMotionTokens.HUD_FADE_OUT_MS, easing = CameraMotionTokens.HudFadeOutEasing))
                }
                launch {
                    gridDimAnim.animateTo(1f, tween(CameraMotionTokens.HUD_FADE_OUT_MS, easing = CameraMotionTokens.HudFadeOutEasing))
                }
            }
        }
    }

    // 琥珀曝光滚轮 EV 刻度尺、顶部 900ms 弹簧 EV 读数微胶囊与整机琥珀 GI Bounce 强度联动
    fun handleExposureScrollActive(active: Boolean) {
        exposureScrollActive = active
        evHideJob?.cancel()
        evCapsuleHideJob?.cancel()
        if (active) {
            manualFocusCapsuleHideJob?.cancel()
            scope.launch {
                launch { manualFocusCapsuleAnim.animateTo(0f, tween(90)) }
                launch { evHudAnim.animateTo(1f, tween(50, easing = CameraMotionTokens.HudSnapInEasing)) }
                launch { evCapsuleAnim.animateTo(1f, spring(dampingRatio = 0.74f, stiffness = 540f)) }
                launch { amberChassisGlowAnim.animateTo(1.12f, tween(70, easing = CameraMotionTokens.HudSnapInEasing)) }
            }
        } else {
            evHideJob = scope.launch {
                launch { amberChassisGlowAnim.animateTo(0.68f, tween(220, easing = CameraMotionTokens.HudFadeOutEasing)) }
                delay(CameraMotionTokens.HUD_HOLD_AFTER_STOP_MS)
                evHudAnim.animateTo(0f, tween(CameraMotionTokens.HUD_FADE_OUT_MS, easing = CameraMotionTokens.HudFadeOutEasing))
            }
            evCapsuleHideJob = scope.launch {
                delay(ExposureCompensationContract.EV_CAPSULE_HOLD_AFTER_STOP_MS)
                evCapsuleAnim.animateTo(0f, spring(dampingRatio = 0.88f, stiffness = 420f))
            }
        }
    }

    // 滚轮每次步进 EV 时刷新顶部 EV 微胶囊与对焦-曝光微浮标的 900ms 弹簧驻留窗口
    fun pulseEvCapsuleAfterStep() {
        evAdjustGeneration++
        if (!exposureScrollActive) {
            manualFocusCapsuleHideJob?.cancel()
            evCapsuleHideJob?.cancel()
            evCapsuleHideJob = scope.launch {
                launch { manualFocusCapsuleAnim.animateTo(0f, tween(90)) }
                evCapsuleAnim.animateTo(1f, spring(dampingRatio = 0.74f, stiffness = 540f))
                delay(ExposureCompensationContract.EV_CAPSULE_HOLD_AFTER_STOP_MS)
                evCapsuleAnim.animateTo(0f, spring(dampingRatio = 0.88f, stiffness = 420f))
            }
        }
    }

    // 左侧焦段滑槽变焦刻度尺与中央悬浮变焦胶囊显隐联动（胶囊松手柔和驻留 900ms 再纯缩放/位移收隐）
    fun handleZoomScrollActive(active: Boolean) {
        zoomScrollActive = active
        zoomHideJob?.cancel()
        zoomCapsuleHideJob?.cancel()
        if (active) {
            manualFocusCapsuleHideJob?.cancel()
            scope.launch {
                launch { manualFocusCapsuleAnim.animateTo(0f, tween(90)) }
                launch { zoomHudAnim.animateTo(1f, tween(50, easing = CameraMotionTokens.HudSnapInEasing)) }
                launch { zoomCapsuleAnim.animateTo(1f, tween(70, easing = CameraMotionTokens.HudSnapInEasing)) }
            }
        } else {
            session.flushPendingZoom()
            zoomHideJob = scope.launch {
                delay(CameraMotionTokens.HUD_HOLD_AFTER_STOP_MS)
                zoomHudAnim.animateTo(0f, tween(CameraMotionTokens.HUD_FADE_OUT_MS, easing = CameraMotionTokens.HudFadeOutEasing))
            }
            zoomCapsuleHideJob = scope.launch {
                delay(ProZoomSliderContract.ZOOM_CAPSULE_HOLD_AFTER_STOP_MS)
                zoomCapsuleAnim.animateTo(
                    0f,
                    tween(
                        durationMillis = ProZoomSliderContract.ZOOM_CAPSULE_HIDE_DURATION_MS,
                        easing = CameraMotionTokens.HudFadeOutEasing,
                    ),
                )
            }
        }
    }

    // 点按切档时同步浮显焦段胶囊并柔和驻留 900ms，方便用户清晰确认当前焦段
    fun pulseZoomCapsuleAfterStep() {
        manualFocusCapsuleHideJob?.cancel()
        zoomCapsuleHideJob?.cancel()
        zoomCapsuleHideJob = scope.launch {
            launch { manualFocusCapsuleAnim.animateTo(0f, tween(90)) }
            zoomCapsuleAnim.animateTo(1f, tween(70, easing = CameraMotionTokens.HudSnapInEasing))
            delay(ProZoomSliderContract.ZOOM_CAPSULE_HOLD_AFTER_STOP_MS)
            zoomCapsuleAnim.animateTo(
                0f,
                tween(
                    durationMillis = ProZoomSliderContract.ZOOM_CAPSULE_HIDE_DURATION_MS,
                    easing = CameraMotionTokens.HudFadeOutEasing,
                ),
            )
        }
    }

    // Pro 模式珊瑚红手动对焦齿环拖拽状态、极克制光学呼吸微缩放（1.0f..1.012f）与 900ms 对焦微浮标互斥联动
    fun handleManualFocusDragStateChanged(isDragging: Boolean, normalizedDelta: Float) {
        manualFocusDragActive = isDragging
        manualFocusCapsuleHideJob?.cancel()
        focusBreathingResetJob?.cancel()
        if (isDragging) {
            // 与 EV / 焦段浮标共享互斥防重叠
            if (!exposureScrollActive) {
                evCapsuleHideJob?.cancel()
            }
            if (!zoomScrollActive) {
                zoomCapsuleHideJob?.cancel()
            }
            val targetBreathing = ManualFocusOpticsContract.computeFocusPullBreathingScale(
                normalizedDelta = normalizedDelta,
                isDragging = true,
            )
            scope.launch {
                if (!exposureScrollActive) {
                    launch { evCapsuleAnim.animateTo(0f, tween(90)) }
                }
                if (!zoomScrollActive) {
                    launch { zoomCapsuleAnim.animateTo(0f, tween(90)) }
                }
                launch {
                    focusBreathingScaleAnim.animateTo(
                        targetBreathing,
                        tween(60, easing = CameraMotionTokens.HudSnapInEasing),
                    )
                }
                launch {
                    manualFocusCapsuleAnim.animateTo(1f, spring(dampingRatio = 0.74f, stiffness = 540f))
                }
            }
        } else {
            focusBreathingResetJob = scope.launch {
                focusBreathingScaleAnim.animateTo(
                    ManualFocusOpticsContract.computeFocusPullBreathingScale(0f, isDragging = false),
                    spring(dampingRatio = 0.84f, stiffness = 360f),
                )
            }
            manualFocusCapsuleHideJob = scope.launch {
                delay(ManualFocusOpticsContract.FOCUS_CAPSULE_HOLD_AFTER_STOP_MS)
                manualFocusCapsuleAnim.animateTo(0f, spring(dampingRatio = 0.88f, stiffness = 420f))
            }
        }
    }

    // 焦段切换触发克制取景玻璃光学微弹（温和幅度避免 PreviewView 贴图跳闪）
    fun triggerOpticalLensBounce(direction: Int) {
        scope.launch {
            val peak = if (direction >= 0) 1.018f else 0.986f
            lensBounceScale.animateTo(peak, tween(50, easing = CameraMotionTokens.HudSnapInEasing))
            lensBounceScale.animateTo(1f, CameraMotionTokens.OpticalLensBounceSpring)
        }
    }

    // 零每帧分配预缓存：结合三档热降级预算与高光/暗部动态范围保护构建原生 4×5 ColorMatrix RenderEffect（原片直出为 null 零离屏开销）
    val proColorPipelineBudget = ProFilmLutToneMappingAndExposureGuardContract.budgetFor(renderTier)
    val cachedFilmPreviewEffects = remember(renderTier) {
        FilmStyle.entries.associateWith { style ->
            val profile = FilmColorScienceContract.profileFor(style)
            if (profile.isOriginalBypass || !proColorPipelineBudget.enableCoreFilmColorMatrix) {
                null
            } else {
                val guardedMatrix = ProFilmLutToneMappingAndExposureGuardContract.buildGuardedColorMatrix4x5(
                    style = style,
                    exposureEv = 0f,
                    renderTier = renderTier,
                )
                AndroidRenderEffect.createColorFilterEffect(
                    AndroidColorMatrixColorFilter(
                        AndroidColorMatrix(guardedMatrix),
                    ),
                ).asComposeRenderEffect()
            }
        }
    }

    // 变形态快门防误触安全门控：变形动画中、画幅切换稳定窗内或下拉退场拖拽期自动抑制半变形态误触
    fun evaluateCurrentShutterMorphGuard(): CameraShutterMorphGuardSpec =
        CameraLifecycleAndDismissPhysicsContract.evaluateShutterMorphGuard(
            cameraMode = cameraMode,
            picoOpenProgress = picoOpenAnim.value,
            proExpandProgress = proExpandAnim.value,
            isCapturing = session.isCapturing,
            isInteractiveDismissDragging = isInteractiveDismissDragging,
            lastAspectChangeAtMs = session.lastAspectRatioChangedAtMs,
            nowMs = android.os.SystemClock.elapsedRealtime(),
        )

    // 触发拍照（分别执行 Pico 暖白频闪/橄榄闪光灯放电 或 Pro 机械黑幕脉冲）
    fun triggerCapture() {
        if (!evaluateCurrentShutterMorphGuard().canFireShutter) return
        if (!session.canFireShutterForDualMode()) return
        if (!session.tryBeginCapture()) return
        val preflight = onPreflightCaptureStorage?.invoke()
            ?: PhotoStorage.checkStorageForCapture(context)
        if (!preflight.canProceed) {
            session.finishCapture()
            tactile.haptic(HapticCue.TICK)
            onStorageGuardNotice?.invoke(
                preflight.userMessage ?: GalleryScalabilityContract.CRITICAL_STORAGE_USER_MESSAGE,
            )
            return
        }
        if (preflight.level == StorageHealthLevel.LOW_WARNING && !preflight.userMessage.isNullOrBlank()) {
            onStorageGuardNotice?.invoke(preflight.userMessage)
        }
        val inPro = proExpandAnim.value >= 0.5f
        val targetAspectRatio = session.activeAspectRatio(inProMode = inPro).ratioFloat
        // 仅 Pro 模式应用选中的胶片预设，Pico Cam 便携模式保持纯粹无滤镜直出
        val captureFilmStyle = if (inPro) session.currentStyle else null

        if (!inPro) {
            // Pico 橘橙快门 +33ms 暖白频闪核心 + 左橄榄闪光灯放电冷却联动
            scope.launch {
                delay(CameraMotionTokens.PICO_SHUTTER_STROBE_DELAY_MS)
                launch {
                    picoStrobeAnim.animateTo(0.85f, tween(CameraMotionTokens.PICO_SHUTTER_STROBE_RAMP_MS, easing = LinearEasing))
                    picoStrobeAnim.animateTo(0f, tween(CameraMotionTokens.PICO_SHUTTER_STROBE_DECAY_MS, easing = CameraMotionTokens.HudFadeOutEasing))
                }
                if (session.flashEnabled) {
                    launch {
                        oliveFlashDischargeAnim.snapTo(1f)
                        oliveFlashDischargeAnim.animateTo(0.5f, tween(90, easing = LinearEasing))
                        oliveFlashDischargeAnim.animateTo(0f, tween(280, easing = CameraMotionTokens.HudFadeOutEasing))
                    }
                }
            }
        }

        if (session.hasActiveHardwareCapture()) {
            val triggerNowMs = android.os.SystemClock.elapsedRealtime()
            val isDualStageCapture = session.dualCameraEnabled &&
                session.dualCaptureMode == DualCaptureMode.DUAL_STAGE_SMART_CAPTURE &&
                session.dualCaptureCapability != DualCaptureCapability.SINGLE_FALLBACK
            val nextCeremony = CameraShutterCeremonyContract.reduceShutterCeremony(
                shutterCeremonyState,
                ShutterCeremonyEvent.TriggerShutter(
                    nowMs = triggerNowMs,
                    isProMode = inPro,
                    isDualStageCapture = isDualStageCapture,
                    renderTier = renderTier,
                ),
            )
            if (nextCeremony.generation == shutterCeremonyState.generation) {
                session.finishCapture()
                return
            }
            shutterCeremonyState = nextCeremony
            if (inPro) {
                tactile.playProLeafShutter()
            } else {
                tactile.playPicoShutter()
            }
            val pulseJob = scope.launch {
                if (inPro) {
                    playProShutterPulse(
                        shutterCurtainAlpha = shutterCurtainAlpha,
                        viewfinderPulseAlpha = viewfinderPulseAlpha,
                        renderTier = renderTier,
                    ) { _, _, scale ->
                        shutterCompressionScale = scale
                        shutterCeremonyState = CameraShutterCeremonyContract.reduceShutterCeremony(
                            shutterCeremonyState,
                            ShutterCeremonyEvent.Tick(android.os.SystemClock.elapsedRealtime()),
                        )
                    }
                } else {
                    playPicoShutterPulse(
                        shutterCurtainAlpha = shutterCurtainAlpha,
                        viewfinderPulseAlpha = viewfinderPulseAlpha,
                        renderTier = renderTier,
                    ) { _, _, scale ->
                        shutterCompressionScale = scale
                        shutterCeremonyState = CameraShutterCeremonyContract.reduceShutterCeremony(
                            shutterCeremonyState,
                            ShutterCeremonyEvent.Tick(android.os.SystemClock.elapsedRealtime()),
                        )
                    }
                }
            }
            if (session.dualCameraEnabled) {
                session.takeDualPicture(
                    context = context,
                    lifecycleOwner = lifecycleOwner,
                    primaryPreviewView = previewViewRef,
                    secondaryPreviewView = secondaryPreviewViewRef,
                    scope = scope,
                    onSaved = { outFile ->
                        completeCapturedPhoto(outFile = outFile, pulseJob = pulseJob)
                    },
                    onError = {
                        session.finishCapture()
                        shutterCeremonyState = CameraShutterCeremonyContract.reduceShutterCeremony(
                            shutterCeremonyState,
                            ShutterCeremonyEvent.CaptureFailedOrCancelled(android.os.SystemClock.elapsedRealtime()),
                        )
                        shutterCompressionScale = 1f
                        scope.launch {
                            pulseJob.cancel()
                            shutterCurtainAlpha.snapTo(0f)
                            viewfinderPulseAlpha.snapTo(0f)
                        }
                    },
                    targetAspectRatio = targetAspectRatio,
                    filmStyle = captureFilmStyle,
                )
            } else {
                val shouldMirrorSingleSelfie = SelfieMirrorPolicy.shouldMirrorSingleCapture(
                    isFrontCamera = session.useFrontCamera,
                    isDualCapture = session.dualCameraEnabled,
                )
                session.takePicture(
                    context = context,
                    scope = scope,
                    onSaved = { outFile ->
                        if (shouldMirrorSingleSelfie) {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    runSuspendCatching {
                                        PhotoStorage.cropCapturedPhotoToAspectRatio(
                                            file = outFile,
                                            targetAspectRatio = targetAspectRatio,
                                            filmStyle = null,
                                            mirrorHorizontally = true,
                                        )
                                    }
                                }
                                completeCapturedPhoto(outFile = outFile, pulseJob = pulseJob)
                            }
                        } else {
                            completeCapturedPhoto(outFile = outFile, pulseJob = pulseJob)
                        }
                    },
                    onError = {
                        session.finishCapture()
                        shutterCeremonyState = CameraShutterCeremonyContract.reduceShutterCeremony(
                            shutterCeremonyState,
                            ShutterCeremonyEvent.CaptureFailedOrCancelled(android.os.SystemClock.elapsedRealtime()),
                        )
                        shutterCompressionScale = 1f
                        scope.launch {
                            pulseJob.cancel()
                            shutterCurtainAlpha.snapTo(0f)
                            viewfinderPulseAlpha.snapTo(0f)
                        }
                    },
                    targetAspectRatio = targetAspectRatio,
                    filmStyle = captureFilmStyle,
                )
            }
        } else {
            session.finishCapture()
            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK)
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(cameraMode, session) {
                // 收起/关闭态拦截双指捏合手势；双指捏合仅控制硬件光学变焦，绝不修改 proExpandAnim 或折叠专业相机
                if (cameraMode == CameraFormMode.CLOSED) return@pointerInput
                awaitEachGesture {
                    var pinching = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        val isOnEmbeddedAlbum = proExpandAnim.value < 0.5f && picoPageAnim.value > 0.5f
                        if (pressedCount >= 2 && !isOnEmbeddedAlbum && !session.isCapturing) {
                            val wasPinching = pinching
                            pinching = true
                            if (!wasPinching && proExpandAnim.value >= 0.5f) {
                                handleZoomScrollActive(true)
                            }
                            val zoomChange = event.calculateZoom()
                            if (zoomChange != 1f) {
                                event.changes.forEach { it.consume() }
                                val nextZoom = DualFormGestureRoutingContract.computePinchZoomRatio(
                                    currentZoomRatio = session.zoomRatio,
                                    zoomFactor = zoomChange,
                                    minZoom = session.zoomRange.start,
                                    maxZoom = session.zoomRange.endInclusive,
                                )
                                if (nextZoom != session.zoomRatio) {
                                    session.updateZoom(nextZoom)
                                }
                            }
                        } else if (pinching && pressedCount == 0) {
                            pinching = false
                            if (proExpandAnim.value >= 0.5f) {
                                handleZoomScrollActive(false)
                            } else {
                                session.flushPendingZoom()
                            }
                            break
                        } else if (pressedCount == 0) {
                            break
                        }
                    }
                }
            },
    ) {
        val screenW = maxWidth
        val screenH = maxHeight
        val localDensity = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val rawStatusBarTopDp = with(localDensity) { WindowInsets.statusBars.getTop(this).toDp() }
        val safeArea = EdgeToEdgeInsetsContract.computeSafeAreaInsetsDp(
            statusBarTopDp = rawStatusBarTopDp.value,
            displayCutoutTopDp = with(localDensity) { WindowInsets.displayCutout.getTop(this).toDp().value },
            navigationBarBottomDp = with(localDensity) { WindowInsets.navigationBars.getBottom(this).toDp().value },
            cutoutStartDp = with(localDensity) { WindowInsets.displayCutout.getLeft(this, layoutDirection).toDp().value },
            cutoutEndDp = with(localDensity) { WindowInsets.displayCutout.getRight(this, layoutDirection).toDp().value },
        )
        val statusBarTopDp = safeArea.topDp.dp
        val picoCutoutExtraTopDp = (statusBarTopDp - rawStatusBarTopDp).coerceAtLeast(0.dp)
        val navBarBottomDp = safeArea.bottomDp.dp

        // ================= 精确几何坐标计算（底部锚定零重叠 Pico Cam 与全屏 Pro 多画幅平滑物理变形基准） =================
        val layoutMetrics = computeDualFormLayoutMetrics(
            screenW = screenW,
            screenH = screenH,
            statusBarTopDp = statusBarTopDp,
            navBarBottomDp = navBarBottomDp,
        )
        val (targetPicoGlassWDp, targetPicoGlassHDp) = CameraAspectRatioContract.computeViewfinderBounds(
            containerWidthDp = layoutMetrics.picoGlassSlotMaxWidthDp.value,
            containerHeightDp = layoutMetrics.picoGlassSlotMaxHeightDp.value,
            ratio = session.picoAspectRatio,
        )
        val (targetProVfWDp, targetProVfHDp) = CameraAspectRatioContract.computeViewfinderBounds(
            containerWidthDp = layoutMetrics.proViewfinderWidthDp.value,
            containerHeightDp = layoutMetrics.proViewfinderMaxHeightDp.value,
            ratio = session.proAspectRatio,
        )
        val aspectMorphSpring = spring<Float>(dampingRatio = 0.78f, stiffness = 420f)
        val animatedPicoGlassWDp by animateFloatAsState(
            targetValue = targetPicoGlassWDp.coerceAtLeast(64f),
            animationSpec = aspectMorphSpring,
            label = "pico_vf_aspect_w",
        )
        val animatedPicoGlassHDp by animateFloatAsState(
            targetValue = targetPicoGlassHDp.coerceAtLeast(64f),
            animationSpec = aspectMorphSpring,
            label = "pico_vf_aspect_h",
        )
        val animatedProVfWDp by animateFloatAsState(
            targetValue = targetProVfWDp.coerceAtLeast(120f),
            animationSpec = aspectMorphSpring,
            label = "pro_vf_aspect_w",
        )
        val animatedProVfHDp by animateFloatAsState(
            targetValue = targetProVfHDp.coerceAtLeast(120f),
            animationSpec = aspectMorphSpring,
            label = "pro_vf_aspect_h",
        )

        val picoBodyHeightDp = layoutMetrics.picoBodyHeightDp
        val picoChassisTopYDp = layoutMetrics.picoChassisTopYDp
        val picoInnerGlassWidthDp = animatedPicoGlassWDp.dp
        val picoInnerGlassHeightDp = animatedPicoGlassHDp.dp
        val picoOuterBezelWidthDp = picoInnerGlassWidthDp + layoutMetrics.picoBezelBorderTotalDp
        val picoOuterBezelHeightDp = picoInnerGlassHeightDp + layoutMetrics.picoBezelBorderTotalDp
        val picoShutterDiameterDp = layoutMetrics.picoShutterDiameterDp
        val picoTopPaddingDp = layoutMetrics.picoTopPaddingDp
        val picoShutterCenterYDp = layoutMetrics.picoShutterCenterYDp
        val picoControlRowTopYDp = layoutMetrics.picoControlRowTopYDp
        val picoControlWellWidthDp = layoutMetrics.picoControlWellWidthDp
        val picoControlWellHeightDp = layoutMetrics.picoControlWellHeightDp
        val picoControlWellTopDp = layoutMetrics.picoControlWellTopDp
        val picoBottomHandleHeightDp = layoutMetrics.picoBottomHandleHeightDp

        val picoBodyHeightPx = with(localDensity) { picoBodyHeightDp.toPx() }
        val navBarBottomPx = with(localDensity) { navBarBottomDp.toPx() }
        val collapsedSafetyMarginPx = with(localDensity) {
            DualFormCollapsedContract.COLLAPSED_SAFETY_MARGIN_DP.dp.toPx()
        }
        val screenHPx = with(localDensity) { screenH.toPx() }
        val screenWPx = with(localDensity) { screenW.toPx() }.coerceAtLeast(1f)

        val proViewfinderWidthDp = layoutMetrics.proViewfinderWidthDp
        val proShutterDiameterDp = layoutMetrics.proShutterDiameterDp
        val proTopDeckHeightDp = layoutMetrics.proTopDeckHeightDp
        val proSideColWidthDp = layoutMetrics.proSideColWidthDp
        val proViewfinderHeightDp = animatedProVfHDp.dp
        val proViewfinderActualWidthDp = animatedProVfWDp.dp
        val proViewfinderTopDp = layoutMetrics.proViewfinderTopDp
        val proShutterCenterYDp = layoutMetrics.proShutterCenterYDp

        // 收起态（revealProgress <= 0.002f 且未处于下拉手势或 Pro 展开态）彻底跳过机身渲染，确保顶栏状态栏 100% 纯净零探头
        val shouldHideCollapsedChassis = DualFormCollapsedContract.shouldHideCollapsedHost(
            revealProgress = picoOpenAnim.value,
            proExpandProgress = proExpandAnim.value,
            isPullingDown = isStage2Pulling || cameraMode != CameraFormMode.CLOSED,
        )
        if (!shouldHideCollapsedChassis) {
        // 底部上滑整体相机滑出容器 + 全屏级统一垂直手势热区：
        // - 展开底部锚定 Pico Cam 后，下滑收起手势热区覆盖整个屏幕（机身任意区域与上方展墙暗幕区），
        //   与上滑唤出完全同等灵敏 1:1 跟手；
        // - 向上继续深拉无缝衔接变形进入全屏 `(Not Boring) Camera` 专业相机；
        // - 短按绝不消费事件，100% 透传给快门/闪光/翻转/对焦；点击机身外上方暗幕区域直接收起 Pico Cam。
        val latestOnClose by rememberUpdatedState(onClose)
        val latestOnExpandToPro by rememberUpdatedState(onExpandToPro)
        val latestOnCollapseToPico by rememberUpdatedState(onCollapseToPico)
        val proBottomDeckTopPx = with(localDensity) {
            (screenH - navBarBottomDp - layoutMetrics.proTopDeckTopPaddingDp - layoutMetrics.proBottomDeckHeightDp)
                .coerceAtLeast(0.dp)
                .toPx()
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isPicoInteractive, picoBodyHeightPx, density) {
                    if (!isPicoInteractive) return@pointerInput
                    val touchSlop = viewConfiguration.touchSlop
                    coroutineScope {
                        // 单一常驻 CONFLATED 最新值协调器：120Hz 相机 ↔ 相册横滑零协程堆积、零回弹打架
                        val pageSnapChannel = Channel<Float>(Channel.CONFLATED)
                        val pageSnapJob = launch {
                            for (page in pageSnapChannel) {
                                picoPageAnim.snapTo(page)
                            }
                        }
                        try {
                            awaitEachGesture {
                                val down = awaitFirstDown(
                                    requireUnconsumed = false,
                                    pass = PointerEventPass.Initial,
                                )
                                // 手指按下瞬间显式取消惯性切页协程并排空通道，消除与新拖拽的竞态
                                pageFlingJob?.cancel()
                                pageSnapChannel.tryReceive()
                        // 同框 PiP 拖拽期间让位于副窗自由拖拽手势，避免误触发 Pico 下滑收起
                        if (session.dualCameraEnabled &&
                            !session.dualLayoutShape.isSplit &&
                            pipBoundsInRoot.contains(down.position)
                        ) {
                            return@awaitEachGesture
                        }
                        val curChassisH = DualFormMorphChoreography.chassisHeightPx(
                            picoBodyHeightPx = picoBodyHeightPx,
                            screenHeightPx = size.height.toFloat(),
                            morphP = proExpandAnim.value.coerceIn(0f, 1f),
                        )
                        val curChassisTopPx = (size.height.toFloat() - curChassisH).coerceAtLeast(0f)
                        val startedAboveChassis = down.position.y < curChassisTopPx

                        var totalDx = 0f
                        var totalDy = 0f
                        var lockedAxis = PicoGestureAxis.UNDECIDED
                        var prevPullPx = 0f
                        val startProExpand = proExpandAnim.value
                        val startPicoOpen = picoOpenAnim.value
                        val startPicoPage = picoPageAnim.value
                        val velocityTracker = VelocityTracker().apply {
                            addPosition(down.uptimeMillis, down.position)
                        }

                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount >= 2) {
                                // 双指捏合交由外层容器硬件变焦处理，取消未完成的单指拖拽
                                if (lockedAxis == PicoGestureAxis.VERTICAL_EXPAND_TO_PRO ||
                                    lockedAxis == PicoGestureAxis.VERTICAL_DISMISS_PICO
                                ) {
                                    localStage2PullDp = 0f
                                    scope.launch {
                                        proExpandAnim.animateTo(0f, CameraMotionTokens.DualMorphCollapseSpring)
                                        picoOpenAnim.animateTo(1f, CameraMotionTokens.PicoEntrySpring)
                                    }
                                }
                                break
                            }

                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (lockedAxis == PicoGestureAxis.HORIZONTAL_PICO_PAGER) {
                                    pageSnapChannel.tryReceive()
                                    val vx = velocityTracker.calculateVelocity().x
                                    val curPage = picoPageAnim.value
                                    val targetPage = when {
                                        vx < -480f -> 1f
                                        vx > 480f -> 0f
                                        curPage >= 0.45f -> 1f
                                        else -> 0f
                                    }
                                    if (targetPage != startPicoPage) {
                                        tactile.haptic(HapticCue.TICK)
                                    }
                                    val initialPageVel = (-vx / screenWPx.coerceAtLeast(1f)).coerceIn(-6f, 6f)
                                    pageFlingJob?.cancel()
                                    pageFlingJob = scope.launch {
                                        picoPageAnim.animateTo(
                                            targetValue = targetPage,
                                            initialVelocity = initialPageVel,
                                            animationSpec = spring(dampingRatio = 0.82f, stiffness = 340f),
                                        )
                                    }
                                    break
                                }
                                val isVerticalLocked = lockedAxis == PicoGestureAxis.VERTICAL_EXPAND_TO_PRO ||
                                    lockedAxis == PicoGestureAxis.VERTICAL_DISMISS_PICO
                                if (!isVerticalLocked && !session.isCapturing && startedAboveChassis &&
                                    abs(totalDx) <= touchSlop && abs(totalDy) <= touchSlop
                                ) {
                                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                    latestOnClose()
                                } else if (isVerticalLocked && !session.isCapturing) {
                                    val vy = velocityTracker.calculateVelocity().y
                                    val finalPullDp = localStage2PullDp
                                    when {
                                        lockedAxis == PicoGestureAxis.VERTICAL_EXPAND_TO_PRO &&
                                            (proExpandAnim.value > 0.01f || finalPullDp > 0f) -> {
                                            val releaseMorphSpec = PicoPortableChassisCraftContract.computePicoToProMorphThresholdSpec(
                                                dragUpPx = finalPullDp * density,
                                                screenHeightPx = size.height.toFloat(),
                                            )
                                            if (releaseMorphSpec.hasReachedLatch ||
                                                TwoStagePullDownContract.shouldExpandToPro(finalPullDp, proExpandAnim.value, vy)
                                            ) {
                                                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                                latestOnExpandToPro()
                                            } else {
                                                scope.launch {
                                                    proExpandAnim.animateTo(0f, CameraMotionTokens.DualMorphCollapseSpring)
                                                }
                                            }
                                        }
                                        picoOpenAnim.value < 0.99f -> {
                                            val picoDismissDecision = PicoCameraPhysicsContract.evaluateFullAreaSwipeDownDismiss(
                                                dragDownPx = totalDy.coerceAtLeast(0f),
                                                velocityDownPxPerSec = vy,
                                                containerHeightPx = picoBodyHeightPx,
                                                touchSlopPx = touchSlop,
                                            )
                                            val picoDismissSpec = CameraLifecycleAndDismissPhysicsContract.computeInteractiveDismissSpec(
                                                dragDownPx = totalDy,
                                                velocityDownPxPerSec = vy,
                                                containerHeightPx = picoBodyHeightPx,
                                                isProMode = false,
                                                touchSlopPx = touchSlop,
                                            )
                                            val shouldCloseToGallery = (
                                                picoDismissSpec.shouldDismiss &&
                                                    picoDismissSpec.target == CameraDismissTarget.CLOSE_TO_GALLERY
                                                ) ||
                                                picoDismissDecision == PicoDismissGestureDecision.DISMISS_FLICK ||
                                                picoDismissDecision == PicoDismissGestureDecision.DISMISS_DRAG
                                            if (shouldCloseToGallery) {
                                                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                                latestOnClose()
                                            } else {
                                                scope.launch {
                                                    launch { picoOpenAnim.animateTo(1f, CameraMotionTokens.PicoEntrySpring) }
                                                    launch { interactiveDismissScaleAnim.animateTo(1f, CameraMotionTokens.PicoEntrySpring) }
                                                    launch { interactiveTopBounceAnim.animateTo(0f, CameraMotionTokens.PicoEntrySpring) }
                                                }
                                            }
                                        }
                                    }
                                }
                                isInteractiveDismissDragging = false
                                localStage2PullDp = 0f
                                break
                            }

                            val delta = change.position - change.previousPosition
                            totalDx += delta.x
                            totalDy += delta.y
                            velocityTracker.addPosition(change.uptimeMillis, change.position)

                            if (lockedAxis == PicoGestureAxis.UNDECIDED) {
                                val resolved = DualFormGestureRoutingContract.resolvePicoGestureAxis(
                                    totalDx = totalDx,
                                    totalDy = totalDy,
                                    touchSlopPx = touchSlop,
                                    startedAboveChassis = startedAboveChassis,
                                    isOnAlbumPage = startPicoPage > 0.5f,
                                    startProExpand = startProExpand,
                                    isCapturing = session.isCapturing,
                                )
                                when (resolved) {
                                    PicoGestureAxis.UNDECIDED -> Unit
                                    PicoGestureAxis.PASS_THROUGH -> break
                                    PicoGestureAxis.HORIZONTAL_PICO_PAGER -> {
                                        lockedAxis = resolved
                                        pageFlingJob?.cancel()
                                        pageSnapChannel.tryReceive()
                                        change.consume()
                                    }
                                    PicoGestureAxis.VERTICAL_EXPAND_TO_PRO,
                                    PicoGestureAxis.VERTICAL_DISMISS_PICO -> {
                                        lockedAxis = resolved
                                        change.consume()
                                    }
                                }
                            }

                            if (lockedAxis == PicoGestureAxis.HORIZONTAL_PICO_PAGER) {
                                change.consume()
                                val rawPage = startPicoPage - totalDx / screenWPx
                                val nextPage = when {
                                    rawPage < 0f -> (rawPage * 0.18f).coerceAtLeast(-0.10f)
                                    rawPage > 1f -> (1f + (rawPage - 1f) * 0.18f).coerceAtMost(1.10f)
                                    else -> rawPage
                                }
                                pageSnapChannel.trySend(nextPage)
                                continue
                            }

                            if (lockedAxis == PicoGestureAxis.VERTICAL_EXPAND_TO_PRO) {
                                change.consume()
                                if (!session.isCapturing) {
                                    val pullUpPx = (-totalDy).coerceAtLeast(0f)
                                    val pullUpDp = (pullUpPx / density).coerceAtLeast(0f)
                                    val morphSpec = PicoPortableChassisCraftContract.computePicoToProMorphThresholdSpec(
                                        dragUpPx = pullUpPx,
                                        screenHeightPx = size.height.toFloat(),
                                    )
                                    if (PicoPortableChassisCraftContract.didCrossLatchThreshold(
                                            prevDragUpPx = prevPullPx,
                                            currentDragUpPx = pullUpPx,
                                            screenHeightPx = size.height.toFloat(),
                                        )
                                    ) {
                                        tactile.haptic(HapticCue.TICK)
                                    }
                                    prevPullPx = pullUpPx
                                    localStage2PullDp = pullUpDp
                                    val desiredPro = (startProExpand + morphSpec.morphProgress)
                                        .coerceIn(0f, 1f)
                                    scope.launch {
                                        proExpandAnim.snapTo(desiredPro)
                                        if (picoOpenAnim.value < 1f) picoOpenAnim.snapTo(1f)
                                    }
                                }
                            } else if (lockedAxis == PicoGestureAxis.VERTICAL_DISMISS_PICO) {
                                change.consume()
                                if (!session.isCapturing) {
                                    prevPullPx = 0f
                                    localStage2PullDp = 0f
                                    isInteractiveDismissDragging = true
                                    val rubberBandProgress = PicoCameraPhysicsContract.computeSwipeDownRubberBandProgress(
                                        dragDownPx = totalDy.coerceAtLeast(0f),
                                        containerHeightPx = picoBodyHeightPx,
                                    )
                                    val picoDismissSpec = CameraLifecycleAndDismissPhysicsContract.computeInteractiveDismissSpec(
                                        dragDownPx = totalDy,
                                        velocityDownPxPerSec = 0f,
                                        containerHeightPx = picoBodyHeightPx,
                                        isProMode = false,
                                        touchSlopPx = touchSlop,
                                    )
                                    val desiredPico = (startPicoOpen - maxOf(rubberBandProgress, picoDismissSpec.dampedProgress))
                                        .coerceIn(0f, 1f)
                                    scope.launch {
                                        if (proExpandAnim.value > 0f) proExpandAnim.snapTo(0f)
                                        picoOpenAnim.snapTo(desiredPico)
                                        interactiveDismissScaleAnim.snapTo(picoDismissSpec.dampedScale)
                                        interactiveTopBounceAnim.snapTo(picoDismissSpec.topBounceOffsetPx)
                                    }
                                }
                            }
                        }
                            }
                        } finally {
                            pageSnapJob.cancel()
                            pageSnapChannel.close()
                        }
                    }
                }
                .pointerInput(isProInteractive, manualFocusRingVisible, screenHPx, proBottomDeckTopPx) {
                    // 全屏 `(Not Boring) Camera` 顶部手势区及取景器空白区统一垂直下拉收起通道：
                    // - 仅当明确向下拖拽（dy > |dx| * 1.35f）且未在拨盘/滚轮/闪光拨杆/底栏滑槽/PiP/手动对焦环操作中锁定；
                    // - 短按与横向紫轮滑动零拦截，松手中幅下拉收起至 Pico Cam，大幅或快速下甩直接回首页画廊。
                    if (!isProInteractive || manualFocusRingVisible) return@pointerInput
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(
                            requireUnconsumed = false,
                            pass = PointerEventPass.Initial,
                        )
                        if (session.isCapturing ||
                            down.position.y >= proBottomDeckTopPx ||
                            flashSwitchRect.contains(down.position) ||
                            (session.dualCameraEnabled && !session.dualLayoutShape.isSplit && pipBoundsInRoot.contains(down.position))
                        ) {
                            return@awaitEachGesture
                        }

                        var totalDx = 0f
                        var totalDy = 0f
                        var pullDownLocked = false
                        val startPro = proExpandAnim.value
                        val startPico = picoOpenAnim.value
                        val velocityTracker = VelocityTracker().apply {
                            addPosition(down.uptimeMillis, down.position)
                        }

                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            if (event.changes.count { it.pressed } >= 2) {
                                if (pullDownLocked) {
                                    isInteractiveDismissDragging = false
                                    scope.launch {
                                        launch { picoOpenAnim.animateTo(1f, CameraMotionTokens.PicoEntrySpring) }
                                        launch { proExpandAnim.animateTo(1f, CameraMotionTokens.DualMorphExpandSpring) }
                                        launch { interactiveDismissScaleAnim.animateTo(1f, CameraMotionTokens.PicoEntrySpring) }
                                        launch { interactiveTopBounceAnim.animateTo(0f, CameraMotionTokens.PicoEntrySpring) }
                                    }
                                }
                                break
                            }
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                if (pullDownLocked && !session.isCapturing) {
                                    val vy = velocityTracker.calculateVelocity().y
                                    isInteractiveDismissDragging = false
                                    val releaseAction = DualFormGestureRoutingContract.resolveProPullDownReleaseAction(
                                        totalPullDownPx = totalDy,
                                        velocityDownPxPerSec = vy,
                                        screenHeightPx = screenHPx,
                                        touchSlopPx = touchSlop,
                                    )
                                    when (releaseAction) {
                                        ProReturnAction.CLOSE_TO_GALLERY -> {
                                            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                            latestOnClose()
                                        }
                                        ProReturnAction.COLLAPSE_TO_PICO -> {
                                            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                            latestOnCollapseToPico()
                                        }
                                        ProReturnAction.STAY_PRO -> {
                                            scope.launch {
                                                launch { picoOpenAnim.animateTo(1f, CameraMotionTokens.PicoEntrySpring) }
                                                launch { proExpandAnim.animateTo(1f, CameraMotionTokens.DualMorphExpandSpring) }
                                                launch { interactiveDismissScaleAnim.animateTo(1f, CameraMotionTokens.PicoEntrySpring) }
                                                launch { interactiveTopBounceAnim.animateTo(0f, CameraMotionTokens.PicoEntrySpring) }
                                            }
                                        }
                                    }
                                }
                                isInteractiveDismissDragging = false
                                break
                            }

                            val delta = change.position - change.previousPosition
                            totalDx += delta.x
                            totalDy += delta.y
                            velocityTracker.addPosition(change.uptimeMillis, change.position)

                            if (!pullDownLocked) {
                                val dialBusy = styleScrollActive || exposureScrollActive || zoomScrollActive || manualFocusDragActive
                                if (DualFormGestureRoutingContract.shouldLockProPullDown(
                                        totalDx = totalDx,
                                        totalDy = totalDy,
                                        touchSlopPx = touchSlop,
                                        isDialOrWheelActive = dialBusy,
                                        isCapturing = session.isCapturing,
                                    )
                                ) {
                                    pullDownLocked = true
                                    change.consume()
                                } else if (dialBusy ||
                                    totalDy < -touchSlop ||
                                    (abs(totalDx) > touchSlop && abs(totalDx) >= abs(totalDy))
                                ) {
                                    // 横向拖拽让位于顶部电光紫胶片滚轮，上滑让位于底栏手势
                                    break
                                }
                            }

                            if (pullDownLocked) {
                                change.consume()
                                if (!session.isCapturing) {
                                    val proDismissSpec = CameraLifecycleAndDismissPhysicsContract.computeInteractiveDismissSpec(
                                        dragDownPx = totalDy,
                                        velocityDownPxPerSec = 0f,
                                        containerHeightPx = screenHPx,
                                        isProMode = true,
                                        touchSlopPx = touchSlop,
                                    )
                                    isInteractiveDismissDragging = totalDy > 0f
                                    val nextPro = (startPro * (1f - proDismissSpec.dampedProgress)).coerceIn(0f, 1f)
                                    val nextPico = (startPico * (1f - proDismissSpec.dampedProgress * 0.62f)).coerceIn(0.28f, 1f)
                                    scope.launch {
                                        proExpandAnim.snapTo(nextPro)
                                        picoOpenAnim.snapTo(nextPico)
                                        interactiveDismissScaleAnim.snapTo(proDismissSpec.dampedScale)
                                        interactiveTopBounceAnim.snapTo(proDismissSpec.topBounceOffsetPx)
                                    }
                                }
                            }
                        }
                    }
                }
                .graphicsLayer {
                    cameraDistance = 16f * density
                    val openP = picoOpenAnim.value.coerceIn(0f, 1.04f)
                    val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                    val dismissScale = interactiveDismissScaleAnim.value.coerceIn(
                        CameraLifecycleAndDismissPhysicsContract.MIN_DISMISS_DAMPED_SCALE,
                        1.0f,
                    )
                    scaleX = dismissScale
                    scaleY = dismissScale
                    // 收起态正向位移彻底隐藏于屏幕底缘之下（覆盖完整机身 + 导航栏 + 48dp 安全余量，绝无红边探头）
                    translationY = DualFormCollapsedContract.computeCollapsedSafeTranslationYPx(
                        revealProgress = openP,
                        proExpandProgress = morphP,
                        picoBodyHeightPx = picoBodyHeightPx,
                        statusBarHeightPx = navBarBottomPx,
                        safetyMarginPx = collapsedSafetyMarginPx,
                    ) + interactiveTopBounceAnim.value
                    alpha = if (DualFormCollapsedContract.shouldHideCollapsedHost(openP, morphP, isStage2Pulling || cameraMode != CameraFormMode.CLOSED)) 0f else 1f
                },
        ) {
        // 底部半屏朱红机身顶部单一平滑羽化阴影（彻底消除 5 层硬边堆叠重影）
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .align(Alignment.BottomCenter),
        ) {
            val openP = picoOpenAnim.value.coerceIn(0f, 1f)
            val morphP = proExpandAnim.value.coerceIn(0f, 1f)
            val expandP = DualFormMorphChoreography.chassisExpandProgress(morphP)
            val shadowVis = ((1f - expandP) * openP).coerceIn(0f, 1f)
            if (shadowVis > 0.01f) {
                val bodyH = DualFormMorphChoreography.chassisHeightPx(picoBodyHeightPx, size.height, morphP)
                val bodyTop = (size.height - bodyH).coerceAtLeast(0f)
                val shadowHeightPx = 16.dp.toPx()
                val shadowStartY = (bodyTop - shadowHeightPx).coerceAtLeast(0f)
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.16f * shadowVis),
                        ),
                        startY = shadowStartY,
                        endY = bodyTop + 6.dp.toPx(),
                    ),
                    topLeft = Offset(0f, shadowStartY),
                    size = Size(size.width, (bodyTop + 6.dp.toPx() - shadowStartY).coerceAtLeast(1f)),
                )
            }
        }

        // =========================================================================
        // 层 1（统一连续外壳容器）：底部半屏朱红机身（顶部 28dp 圆角）向上平滑扩张至全屏（100% H，0dp 圆角）
        // 整块底色由朱红统一插值至 CNC 黑曜石（#1F1C20），零腰斩黑带断层
        // =========================================================================
        val unifiedChassisClipShape = remember(picoBodyHeightPx) {
            object : Shape {
                override fun createOutline(
                    size: Size,
                    layoutDirection: LayoutDirection,
                    density: Density,
                ): Outline {
                    val p = proExpandAnim.value.coerceIn(0f, 1f)
                    val curH = DualFormMorphChoreography.chassisHeightPx(picoBodyHeightPx, size.height, p)
                    val curTop = (size.height - curH).coerceAtLeast(0f)
                    val cornerPx = with(density) { DualFormMorphChoreography.chassisBottomCornerDp(p).dp.toPx() }
                    return Outline.Rounded(
                        RoundRect(
                            left = 0f,
                            top = curTop,
                            right = size.width,
                            bottom = size.height,
                            topLeftCornerRadius = CornerRadius(cornerPx, cornerPx),
                            topRightCornerRadius = CornerRadius(cornerPx, cornerPx),
                            bottomLeftCornerRadius = CornerRadius.Zero,
                            bottomRightCornerRadius = CornerRadius.Zero,
                        ),
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    chassisRootOffset = coords.positionInRoot()
                }
                .graphicsLayer {
                    clip = true
                    shape = unifiedChassisClipShape
                },
        ) {
            // 1A. 统一底壳纯色插值层 + Pico 缎面朱红物理 PBR 着色器（底部锚定 + 顶部圆角捕光，API < 33 安全回退）
            val picoChassisShader = remember { PicoAnodizedChassisShader.createChassisRuntimeShader() }
            val picoChassisBrush = remember(picoChassisShader) { picoChassisShader?.let(::ShaderBrush) }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                val colorBlend = DualFormMorphChoreography.chassisColorBlendProgress(morphP)
                val unifiedBodyColor = lerpColor(
                    PicoPalette.BodyVermilion,
                    ProPalette.ObsidianBody,
                    colorBlend,
                )
                drawRect(color = unifiedBodyColor)

                val picoFinishAlpha = (1f - colorBlend).coerceIn(0f, 1f)
                if (picoFinishAlpha > 0.01f) {
                    val curH = DualFormMorphChoreography.chassisHeightPx(picoBodyHeightPx, size.height, morphP)
                    val curTop = (size.height - curH).coerceAtLeast(0f)
                    val cornerPx = DualFormMorphChoreography.chassisBottomCornerDp(morphP).dp.toPx()
                    if (picoChassisShader != null && picoChassisBrush != null) {
                        val chassisLighting = PicoPortableChassisCraftContract.computePicoChassisLightingSpec(
                            gyroTiltX = tiltX,
                            gyroTiltY = tiltY,
                            shutterPressProgress = shutterPressAnim.value,
                            renderTier = renderTier,
                        )
                        val shaderTiltX = if (chassisLighting.isThermalStatic) 0f else tiltX.coerceIn(-1f, 1f)
                        val shaderTiltY = if (chassisLighting.isThermalStatic) 0f else tiltY.coerceIn(-1f, 1f)
                        picoChassisShader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                        picoChassisShader.setFloatUniform("uTiltX", shaderTiltX)
                        picoChassisShader.setFloatUniform("uTiltY", shaderTiltY)
                        picoChassisShader.setFloatUniform("uCornerRadius", cornerPx)
                        picoChassisShader.setFloatUniform("uBodyHeight", curH)
                        picoChassisShader.setFloatUniform("uFinishAlpha", picoFinishAlpha)
                        drawRect(brush = picoChassisBrush)
                    } else {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    PicoPalette.HighlightRed.copy(alpha = 0.36f * picoFinishAlpha),
                                    Color.Transparent,
                                ),
                                startY = curTop,
                                endY = curTop + 26.dp.toPx(),
                            ),
                            topLeft = Offset(0f, curTop),
                            size = Size(size.width, 26.dp.toPx()),
                        )
                        val bottomLipH = 22.dp.toPx()
                        val lipTop = (size.height - bottomLipH).coerceAtLeast(curTop)
                        drawRect(
                            brush = Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.00f to Color.Transparent,
                                    0.55f to PicoPalette.DeepShadowRed.copy(alpha = 0.14f * picoFinishAlpha),
                                    0.88f to Color(0xFF6E1109).copy(alpha = 0.32f * picoFinishAlpha),
                                    1.00f to Color(0xFF450804).copy(alpha = 0.44f * picoFinishAlpha),
                                ),
                                startY = lipTop,
                                endY = size.height,
                            ),
                            topLeft = Offset(0f, lipTop),
                            size = Size(size.width, bottomLipH),
                        )
                    }
                }
            }

            // 1A-Bevel. 顶部 CNC 弧面倒角陀螺仪掠射高光层（drawWithCache 零每帧分配，强度严格 <= 0.22f 防塑料泛白）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val bevelInset = 1.1.dp.toPx()
                        val bevelStroke = Stroke(width = 0.9.dp.toPx())
                        val grazingArcStroke = Stroke(width = 1.1.dp.toPx(), cap = StrokeCap.Round)
                        val grazingHighlightBrush = Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.00f to Color.Transparent,
                                0.22f to Color(0xFFFFD8C8).copy(alpha = 0.56f),
                                0.50f to Color(0xFFFFEFE6),
                                0.78f to Color(0xFFFFD8C8).copy(alpha = 0.56f),
                                1.00f to Color.Transparent,
                            ),
                        )
                        val shoulderBevelBrush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to Color(0xFFFFD8C8),
                                0.16f to Color(0xFFFFB9A2).copy(alpha = 0.42f),
                                0.45f to Color.Transparent,
                                1.00f to Color.Transparent,
                            ),
                        )
                        onDrawBehind {
                            val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                            val colorBlend = DualFormMorphChoreography.chassisColorBlendProgress(morphP)
                            val picoFinishAlpha = (1f - colorBlend).coerceIn(0f, 1f)
                            if (picoFinishAlpha <= 0.01f) return@onDrawBehind

                            val lightingSpec = PicoPortableChassisCraftContract.computePicoChassisLightingSpec(
                                gyroTiltX = tiltX,
                                gyroTiltY = tiltY,
                                shutterPressProgress = shutterPressAnim.value,
                                renderTier = renderTier,
                            )
                            val curH = DualFormMorphChoreography.chassisHeightPx(picoBodyHeightPx, size.height, morphP)
                            val curTop = (size.height - curH).coerceAtLeast(0f)
                            val cornerPx = DualFormMorphChoreography.chassisBottomCornerDp(morphP).dp.toPx()
                            val bevelCorner = (cornerPx - bevelInset).coerceAtLeast(0f)
                            val clampedAlpha = (lightingSpec.bevelGrazingAlpha * picoFinishAlpha)
                                .coerceIn(0f, PicoPortableChassisCraftContract.MAX_BEVEL_GRAZING_ALPHA)

                            // 贴合顶部圆角肩线的微喷砂缎面微倒角棱线
                            drawRoundRect(
                                brush = shoulderBevelBrush,
                                topLeft = Offset(bevelInset, curTop + bevelInset),
                                size = Size(
                                    (size.width - bevelInset * 2f).coerceAtLeast(1f),
                                    (curH + bevelCorner - bevelInset).coerceAtLeast(1f),
                                ),
                                cornerRadius = CornerRadius(bevelCorner, bevelCorner),
                                alpha = clampedAlpha,
                                style = bevelStroke,
                            )

                            // 随陀螺仪倾角平移的顶部 CNC 弧面掠射高光带（THERMAL_GUARD 自动静态归中）
                            val shiftPx = lightingSpec.bevelHighlightShiftDp.dp.toPx()
                            val highlightSpanW = (size.width - cornerPx * 2f).coerceAtLeast(24f)
                            val highlightStartX = (cornerPx + shiftPx).coerceIn(bevelInset, (size.width - bevelInset).coerceAtLeast(bevelInset))
                            val highlightEndX = (cornerPx + highlightSpanW + shiftPx).coerceIn(highlightStartX, (size.width - bevelInset).coerceAtLeast(highlightStartX))
                            drawLine(
                                brush = grazingHighlightBrush,
                                start = Offset(highlightStartX, curTop + bevelInset),
                                end = Offset(highlightEndX, curTop + bevelInset),
                                strokeWidth = grazingArcStroke.width,
                                cap = StrokeCap.Round,
                                alpha = clampedAlpha,
                            )
                        }
                    },
            )

            // 1B. CNC 黑曜石 AGSL 喷砂微粒与琥珀漫反射层（随整块底色过渡同步显影，零接缝）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                        alpha = DualFormMorphChoreography.chassisColorBlendProgress(morphP)
                    }
                    .cncObsidianChassis(
                        amberWellRectProvider = { amberWellRect },
                        amberGlowIntensityProvider = {
                            seatAmberGlowAnim.value * amberChassisGlowAnim.value * proExpandAnim.value.coerceIn(0f, 1f)
                        },
                        tiltX = tiltX,
                        tiltY = tiltY,
                    ),
            )

            // 1C. 底部锚定 Pico 专属控件层（从上滑第 1 帧起即直接锚定在朱红机身内，零松手闪现；支持左右滑动「相机 ↔ 相册」）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(picoBodyHeightDp)
                    .align(Alignment.BottomCenter),
            ) {
                // 顶部居中极简「相机 | 相册」双模式切换胶囊（滑块位移延迟至 graphicsLayer 读值，选中态经 derivedStateOf 隔绝 60fps 重组）
                val isCameraSelected by remember { derivedStateOf { picoPageAnim.value < 0.5f } }
                val isPicoCameraTabInteractive by remember { derivedStateOf { picoPageAnim.value < 0.15f } }
                val isPicoCameraOffscreen by remember {
                    derivedStateOf {
                        DualFormBackAndLayoutContract.isPicoCameraPageOffscreen(
                            picoPageProgress = picoPageAnim.value,
                            proExpandProgress = proExpandAnim.value,
                        )
                    }
                }
                val tabWidthDp = 48.dp
                val tabGapDp = 2.dp
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 26.dp)
                        .graphicsLayer {
                            val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                            val exitP = DualFormMorphChoreography.picoControlsExitProgress(morphP)
                            val s = DualFormMorphChoreography.picoControlsScale(morphP)
                            scaleX = s
                            scaleY = s
                            translationY = -exitP * 10.dp.toPx()
                            alpha = DualFormMorphChoreography.picoControlsAlpha(morphP)
                        }
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF7D160C).copy(alpha = 0.62f))
                        .padding(2.dp),
                ) {
                    val selectedInk = Color(0xFF231613)
                    val unselectedInk = Color(0xFFFFE5D8).copy(alpha = 0.82f)
                    // 单一底层滑块：延迟至绘制图层阶段读取 picoPageAnim.value，消除横滑 60fps 顶层重组
                    Box(
                        modifier = Modifier
                            .width(tabWidthDp)
                            .height(24.dp)
                            .graphicsLayer {
                                translationX = picoPageAnim.value.coerceIn(0f, 1f) * (tabWidthDp + tabGapDp).toPx()
                            }
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFFFF4EC)),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(tabGapDp),
                    ) {
                        PicoModeTabItem(
                            label = "相机",
                            isSelected = isCameraSelected,
                            selectedInk = selectedInk,
                            unselectedInk = unselectedInk,
                            tabWidthDp = tabWidthDp,
                            enabled = isPicoInteractive,
                            tactile = tactile,
                            onClick = {
                                if (!isCameraSelected) {
                                    tactile.haptic(HapticCue.CLICK)
                                    pageFlingJob?.cancel()
                                    pageFlingJob = scope.launch {
                                        picoPageAnim.animateTo(
                                            0f,
                                            spring(dampingRatio = 0.82f, stiffness = 340f),
                                        )
                                    }
                                }
                            },
                        )
                        PicoModeTabItem(
                            label = "相册",
                            isSelected = !isCameraSelected,
                            selectedInk = selectedInk,
                            unselectedInk = unselectedInk,
                            tabWidthDp = tabWidthDp,
                            enabled = isPicoInteractive,
                            tactile = tactile,
                            onClick = {
                                if (isCameraSelected) {
                                    tactile.haptic(HapticCue.CLICK)
                                    pageFlingJob?.cancel()
                                    pageFlingJob = scope.launch {
                                        picoPageAnim.animateTo(
                                            1f,
                                            spring(dampingRatio = 0.82f, stiffness = 340f),
                                        )
                                    }
                                }
                            },
                        )
                    }
                }

                // Pico 随身模式顶部左侧微凹金属画幅胶囊钮（移除 isPicoInteractive 显隐门控，第 1 帧即随朱红机身同步上滑）
                PicoAspectRatioCapsuleButton(
                    aspectRatio = session.picoAspectRatio,
                    interactive = isPicoInteractive && isPicoCameraTabInteractive,
                    tactile = tactile,
                    onCycleRatio = {
                        val nextRatio = session.cyclePicoAspectRatio()
                        onCameraPreferenceChanged?.invoke { prefs ->
                            CameraPreferenceContract.sanitizeCameraPreferences(
                                prefs.copy(picoAspectRatioId = nextRatio.id),
                            )
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = 22.dp, start = 10.dp)
                        .semantics {
                            if (isPicoCameraOffscreen) {
                                @Suppress("DEPRECATION")
                                invisibleToUser()
                            }
                        }
                        .graphicsLayer {
                            val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                            val exitP = DualFormMorphChoreography.picoControlsExitProgress(morphP)
                            val s = DualFormMorphChoreography.picoControlsScale(morphP)
                            scaleX = s
                            scaleY = s
                            translationX = -picoPageAnim.value.coerceIn(-0.10f, 1.10f) * screenWPx * (1f - morphP)
                            translationY = -exitP * 10.dp.toPx()
                            alpha = DualFormMorphChoreography.picoControlsAlpha(morphP) * (1f - picoPageAnim.value.coerceIn(0f, 1f))
                        },
                )

                // Pico 随身模式顶部右侧双摄切换按钮（移除 isPicoInteractive 显隐门控，第 1 帧即随朱红机身同步上滑）
                if (session.hasCameraPermission && session.cameraAvailable) {
                    DualViewfinderToggleButton(
                        enabled = session.dualCameraEnabled,
                        compact = true,
                        interactive = isPicoInteractive && isPicoCameraTabInteractive,
                        tactile = tactile,
                        onToggle = { session.toggleDualCamera() },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 6.dp, end = 8.dp)
                            .semantics {
                                if (isPicoCameraOffscreen) {
                                    @Suppress("DEPRECATION")
                                    invisibleToUser()
                                }
                            }
                            .graphicsLayer {
                                val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                                val exitP = DualFormMorphChoreography.picoControlsExitProgress(morphP)
                                val s = DualFormMorphChoreography.picoControlsScale(morphP)
                                scaleX = s
                                scaleY = s
                                translationX = -picoPageAnim.value.coerceIn(-0.10f, 1.10f) * screenWPx * (1f - morphP)
                                translationY = -exitP * 10.dp.toPx()
                                alpha = DualFormMorphChoreography.picoControlsAlpha(morphP) * (1f - picoPageAnim.value.coerceIn(0f, 1f))
                            },
                    )
                }

                // 瘦身胶囊 CNC 精密铣削控制凹槽：水平居中、宽度严格收敛至 picoControlWellWidthDp（~232..252dp <= 72% 屏宽），
                // 顶部纵坐标由 PicoChassisLayoutContract 强制保证 >= viewfinderBottomDp + 12dp 零重叠
                val picoSideBtnDp = layoutMetrics.picoSideButtonDiameterDp
                val picoWellInnerSpacingDp = (
                    (picoControlWellWidthDp - 28.dp - picoShutterDiameterDp - picoSideBtnDp * 2f) * 0.5f
                    ).coerceIn(14.dp, 26.dp)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = picoControlWellTopDp)
                        .width(picoControlWellWidthDp)
                        .height(picoControlWellHeightDp)
                        .graphicsLayer {
                            val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                            val exitP = DualFormMorphChoreography.picoControlsExitProgress(morphP)
                            val s = DualFormMorphChoreography.picoControlsScale(morphP)
                            scaleX = s
                            scaleY = s
                            translationX = -picoPageAnim.value.coerceIn(-0.10f, 1.10f) * screenWPx * (1f - morphP)
                            translationY = -exitP * 8.dp.toPx()
                            alpha = DualFormMorphChoreography.picoControlsAlpha(morphP)
                        }
                        .drawWithCache {
                            val corner = size.height * 0.5f
                            val wellCornerRadius = CornerRadius(corner, corner)
                            val wellRimStroke = Stroke(width = 1.2.dp.toPx())
                            val pocketRimStroke = Stroke(width = 1.25.dp.toPx())
                            val pocketRimInset = 0.6.dp.toPx()

                            val wellCavityBrush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF6B1008).copy(alpha = 0.78f),
                                    Color(0xFF9E1F13).copy(alpha = 0.64f),
                                    Color(0xFFC52C1C).copy(alpha = 0.46f),
                                ),
                            )
                            val topInnerAoBrush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF3E0703).copy(alpha = 0.56f),
                                    Color.Transparent,
                                ),
                                startY = 0f,
                                endY = size.height * 0.34f,
                            )
                            // 胶囊凹槽底部接触 AO 压影画刷（onDrawBehind 随快门按压与倾角加深，零每帧分配）
                            val bottomContactAoBrush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color(0xFF360502).copy(alpha = 0.52f),
                                    Color(0xFF230301).copy(alpha = 0.76f),
                                ),
                                startY = size.height * 0.58f,
                                endY = size.height,
                            )
                            val wellRimBrush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF420804).copy(alpha = 0.68f),
                                    PicoPalette.DebossMaroon.copy(alpha = 0.24f),
                                    Color(0xFFFFD8C6).copy(alpha = 0.40f),
                                ),
                            )

                            val rowCenterY = size.height * 0.5f
                            val cx = size.width * 0.5f
                            val shutterPx = picoShutterDiameterDp.toPx()
                            val sidePx = picoSideBtnDp.toPx()
                            val spacingPx = picoWellInnerSpacingDp.toPx()
                            val sideOffsetX = shutterPx * 0.5f + spacingPx + sidePx * 0.5f

                            val pocketCenters = arrayOf(
                                Offset(cx - sideOffsetX, rowCenterY),
                                Offset(cx, rowCenterY),
                                Offset(cx + sideOffsetX, rowCenterY),
                            )
                            val pocketRadii = floatArrayOf(
                                sidePx * 0.5f + 3.4.dp.toPx(),
                                shutterPx * 0.5f + 4.2.dp.toPx(),
                                sidePx * 0.5f + 3.4.dp.toPx(),
                            )
                            val pocketFillBrushes = Array(3) { i ->
                                val c = pocketCenters[i]
                                val rad = pocketRadii[i]
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0xFF4D0A05).copy(alpha = 0.84f),
                                        Color(0xFF8C190F).copy(alpha = 0.68f),
                                        Color(0xFFB52617).copy(alpha = 0.52f),
                                    ),
                                    startY = c.y - rad,
                                    endY = c.y + rad,
                                )
                            }
                            val pocketRimBrushes = Array(3) { i ->
                                val c = pocketCenters[i]
                                val rad = pocketRadii[i]
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0xFF2E0402).copy(alpha = 0.78f),
                                        Color(0xFF6B1008).copy(alpha = 0.26f),
                                        Color(0xFFFFD6C2).copy(alpha = 0.44f),
                                    ),
                                    startY = c.y - rad,
                                    endY = c.y + rad,
                                )
                            }

                            onDrawBehind {
                                val lightingSpec = PicoPortableChassisCraftContract.computePicoChassisLightingSpec(
                                    gyroTiltX = tiltX,
                                    gyroTiltY = tiltY,
                                    shutterPressProgress = shutterPressAnim.value,
                                    renderTier = renderTier,
                                )
                                // 1. 瘦身胶囊 CNC 铣削凹槽底腔（上暗下亮形成真实物理下陷感）
                                drawRoundRect(
                                    brush = wellCavityBrush,
                                    cornerRadius = wellCornerRadius,
                                )
                                // 2. 槽顶深内阴影 AO 过渡带
                                drawRoundRect(
                                    brush = topInnerAoBrush,
                                    cornerRadius = wellCornerRadius,
                                )
                                // 3. 胶囊凹槽底部接触 AO 压影（随快门按压与倾角由契约加深）
                                val bottomAoAlpha = (0.34f * lightingSpec.capsuleContactAoMultiplier).coerceIn(0f, 0.72f)
                                drawRoundRect(
                                    brush = bottomContactAoBrush,
                                    cornerRadius = wellCornerRadius,
                                    alpha = bottomAoAlpha,
                                )
                                // 4. 胶囊凹槽外缘倒角：上沿深阴影 + 下沿细锐漆面反光
                                drawRoundRect(
                                    brush = wellRimBrush,
                                    cornerRadius = wellCornerRadius,
                                    style = wellRimStroke,
                                )
                                // 5. 三个紧凑同轴圆形 CNC 下沉基坑（精准对齐左侧闪光、居中快门、右侧翻转键）
                                for (i in 0 until 3) {
                                    val c = pocketCenters[i]
                                    val rad = pocketRadii[i]
                                    drawCircle(
                                        brush = pocketFillBrushes[i],
                                        radius = rad,
                                        center = c,
                                    )
                                    drawCircle(
                                        brush = pocketRimBrushes[i],
                                        radius = (rad - pocketRimInset).coerceAtLeast(1f),
                                        center = c,
                                        style = pocketRimStroke,
                                    )
                                }
                            }
                        },
                )

                // 下半区迷你卡片机 Pico 三联控制排（严格锚定至瘦身胶囊 CNC 凹槽纵坐标，0dp 精准对齐三基坑中心）
                val picoSideTouchExpansionHalfDp =
                    ((AccessibilitySemanticsContract.MIN_TOUCH_TARGET_DP.dp - picoSideBtnDp).coerceAtLeast(0.dp)) * 0.5f
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(
                        (picoWellInnerSpacingDp - picoSideTouchExpansionHalfDp).coerceAtLeast(6.dp),
                        Alignment.CenterHorizontally,
                    ),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = picoControlRowTopYDp)
                        .height(picoShutterDiameterDp)
                        .semantics {
                            if (isPicoCameraOffscreen) {
                                @Suppress("DEPRECATION")
                                invisibleToUser()
                            }
                        }
                        .graphicsLayer {
                            val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                            val pageP = picoPageAnim.value.coerceIn(-0.10f, 1.10f)
                            val pageAlphaP = picoPageAnim.value.coerceIn(0f, 1f)
                            translationX = -pageP * screenWPx * (1f - morphP)
                            alpha = (1f - pageAlphaP * (1f - morphP)).coerceIn(0f, 1f)
                        },
                ) {
                    PicoOliveFlashButton(
                        enabled = session.flashEnabled,
                        interactive = isPicoInteractive,
                        dischargePhaseProvider = { oliveFlashDischargeAnim.value },
                        chargePulseProvider = {
                            PicoCameraPhysicsContract.computeFlashChargePulse(oliveFlashChargeElapsedMs.value)
                        },
                        buttonSize = layoutMetrics.picoSideButtonDiameterDp,
                        tiltX = tiltX,
                        tiltY = tiltY,
                        renderTier = renderTier,
                        onClick = {
                            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK)
                            session.toggleFlash()
                            triggerOliveFlashChargePulse()
                        },
                        modifier = Modifier.graphicsLayer {
                            val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                            val exitP = DualFormMorphChoreography.picoControlsExitProgress(morphP)
                            val s = DualFormMorphChoreography.picoControlsScale(morphP)
                            scaleX = s
                            scaleY = s
                            translationX = exitP * 12.dp.toPx()
                            translationY = -exitP * 10.dp.toPx()
                            alpha = DualFormMorphChoreography.picoControlsAlpha(morphP)
                        },
                    )

                    Spacer(modifier = Modifier.size(picoShutterDiameterDp))

                    PicoSilkscreenFlipButton(
                        interactive = isPicoInteractive,
                        buttonSize = layoutMetrics.picoSideButtonDiameterDp,
                        onClick = {
                            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK)
                            if (session.dualCameraEnabled) {
                                session.swapDualPrimarySecondary()
                            } else {
                                session.toggleLens()
                            }
                        },
                        modifier = Modifier.graphicsLayer {
                            val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                            val exitP = DualFormMorphChoreography.picoControlsExitProgress(morphP)
                            val s = DualFormMorphChoreography.picoControlsScale(morphP)
                            scaleX = s
                            scaleY = s
                            translationX = -exitP * 12.dp.toPx()
                            translationY = -exitP * 10.dp.toPx()
                            alpha = DualFormMorphChoreography.picoControlsAlpha(morphP)
                        },
                    )
                }

                // 1C-Album. 嵌入 Pico Cam 机身内的「相册」页面（R115：半屏抽屉存活期间离屏保活滚动位置与选中集，离屏施加 invisibleToUser 语义隔离）
                val shouldKeepAlbumMounted by remember(cameraMode, hasOpenedAlbumInSession) {
                    derivedStateOf {
                        DualFormBackAndLayoutContract.shouldKeepAlbumMounted(
                            cameraMode = cameraMode,
                            hasOpenedAlbumInSession = hasOpenedAlbumInSession,
                            picoPageProgress = picoPageAnim.value,
                            proExpandProgress = proExpandAnim.value,
                        )
                    }
                }
                val isAlbumOffscreen by remember {
                    derivedStateOf {
                        DualFormBackAndLayoutContract.isAlbumPageOffscreen(
                            picoPageProgress = picoPageAnim.value,
                            proExpandProgress = proExpandAnim.value,
                        )
                    }
                }
                if (shouldKeepAlbumMounted) {
                    PicoEmbeddedAlbumPage(
                        importedSourceUris = importedSourceUris,
                        tactile = tactile,
                        batchImportProgress = batchImportProgress,
                        onSelectPhoto = { uri, dateTakenMillis ->
                            onSelectAlbumPhoto?.invoke(uri, dateTakenMillis)
                        },
                        onBatchImportPhotos = { photos ->
                            onBatchImportAlbumPhotos?.invoke(photos)
                        },
                        onCancelBatchImport = {
                            onCancelBatchImport?.invoke()
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                top = 64.dp,
                                start = 14.dp,
                                end = 14.dp,
                                bottom = navBarBottomDp + 10.dp,
                            )
                            .semantics {
                                if (isAlbumOffscreen) {
                                    @Suppress("DEPRECATION")
                                    invisibleToUser()
                                }
                            }
                            .graphicsLayer {
                                val pageP = picoPageAnim.value.coerceIn(-0.10f, 1.10f)
                                val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                                translationX = (1f - pageP) * screenWPx
                                alpha = if (isAlbumOffscreen) 0f else (1f - morphP * 4f).coerceIn(0f, 1f)
                            },
                    )
                }
            }

            // 1C-Top. 底部锚定 Pico 顶部金属拖拽把手（零文字提示，随统一机身顶沿 1:1 跟手上移，轻点或上拉展开全屏专业模式）
            val pullThresholdRatio = TwoStagePullDownContract.computeThresholdRatio(activeStage2PullDp)
            val reachedProThreshold = TwoStagePullDownContract.hasReachedProThreshold(activeStage2PullDp)
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(picoBottomHandleHeightDp)
                    .graphicsLayer {
                        val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                        val curChassisH = DualFormMorphChoreography.chassisHeightPx(picoBodyHeightPx, screenHPx, morphP)
                        translationY = (screenHPx - curChassisH).coerceAtLeast(0f)
                        val baseAlpha = if (isStage2Pulling) {
                            (1f - CameraMotionTokens.segmentProgress(morphP, 0.56f, 0.84f)).coerceIn(0f, 1f)
                        } else {
                            DualFormMorphChoreography.picoControlsAlpha(morphP)
                        }
                        alpha = baseAlpha
                    }
                    .pointerInput(isPicoInteractive) {
                        if (!isPicoInteractive) return@pointerInput
                        detectTapGestures {
                            if (!session.isCapturing) {
                                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                latestOnExpandToPro()
                            }
                        }
                    }
                    .semantics {
                        val expandSemantic = AppAccessibilityLabelSpec.cameraExpandToProSemantics()
                        role = Role.Button
                        contentDescription = expandSemantic.contentDescription
                        expandSemantic.stateDescription?.let { stateDescription = it }
                        if (isPicoInteractive) {
                            onClick(label = expandSemantic.clickActionLabel ?: "展开专业相机") {
                                if (!session.isCapturing) {
                                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                    latestOnExpandToPro()
                                    true
                                } else {
                                    false
                                }
                            }
                        }
                    },
            ) {
                Canvas(
                    modifier = Modifier
                        .padding(top = 7.dp)
                        .size(width = 44.dp, height = 4.dp),
                ) {
                    val barW = size.width * (0.86f + 0.14f * pullThresholdRatio)
                    val left = (size.width - barW) * 0.5f
                    val r = size.height * 0.5f
                    drawRoundRect(
                        color = PicoPalette.DebossMaroon.copy(alpha = 0.46f),
                        topLeft = Offset(left, 0.6.dp.toPx()),
                        size = Size(barW, size.height),
                        cornerRadius = CornerRadius(r, r),
                    )
                    val edgeAlpha = if (reachedProThreshold) 0.72f else (0.36f + 0.30f * pullThresholdRatio)
                    val centerAlpha = if (reachedProThreshold) 0.96f else (0.64f + 0.28f * pullThresholdRatio)
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFFFFD8CC).copy(alpha = edgeAlpha),
                                Color(0xFFFFF8F0).copy(alpha = centerAlpha),
                                Color(0xFFFFD8CC).copy(alpha = edgeAlpha),
                            ),
                            startX = left,
                            endX = left + barW,
                        ),
                        topLeft = Offset(left, 0f),
                        size = Size(barW, size.height),
                        cornerRadius = CornerRadius(r, r),
                    )
                    drawLine(
                        color = Color.White.copy(alpha = if (reachedProThreshold) 0.62f else 0.38f),
                        start = Offset(left + r, 0.5.dp.toPx()),
                        end = Offset(left + barW - r, 0.5.dp.toPx()),
                        strokeWidth = 0.5.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }

            // 1D. 专业机身 CNC 控件甲板（0.40f -> 1.00f 从各自铣槽内带微位移与弹性缩放丝滑浮现就位）
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = statusBarTopDp,
                        bottom = navBarBottomDp,
                        start = safeArea.startDp.dp,
                        end = safeArea.endDp.dp,
                    )
                    .padding(vertical = layoutMetrics.proTopDeckTopPaddingDp),
            ) {
                // 顶部操控甲板（紫轮 / 闪光 / 顶左双键）
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .width(proViewfinderWidthDp)
                        .height(proTopDeckHeightDp),
                ) {
                    Column(
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(proSideColWidthDp)
                            .fillMaxHeight(),
                    ) {
                        ProGraphiteCircleButton(
                            size = 48.dp,
                            enabled = isProInteractive,
                            tiltX = tiltX,
                            tiltY = tiltY,
                            accessibilityLabel = "返回随身相机",
                            accessibilityState = "点击收起专业机身",
                            onClick = {
                                if (!session.isCapturing) {
                                    tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                    onCollapseToPico()
                                }
                            },
                            modifier = Modifier.graphicsLayer {
                                val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                                val enterP = DualFormMorphChoreography.proControlStaggeredProgress(morphP, 0.06f)
                                val p = if (isProInteractive) enterP * seatTopLeftBtn1Anim.value.coerceIn(0f, 1.15f) else enterP
                                val s = 0.76f + 0.24f * p
                                scaleX = s
                                scaleY = s
                                translationY = (1f - p) * -18.dp.toPx()
                                alpha = p.coerceIn(0f, 1f)
                            },
                        ) {
                            // 向下收起微弧箭头（原地替换旧双滑块，零新增 Canvas，维持历史基线 7 处）
                            Canvas(modifier = Modifier.size(19.dp)) {
                                val strokePx = 2.0.dp.toPx()
                                val chevronPath = Path().apply {
                                    val leftX = size.width * 0.16f
                                    val rightX = size.width * 0.84f
                                    val topY = size.height * 0.34f
                                    val apexCtrlX = size.width * 0.50f
                                    val apexCtrlY = size.height * 0.72f
                                    moveTo(leftX, topY)
                                    lineTo(size.width * 0.43f, size.height * 0.62f)
                                    quadraticTo(
                                        apexCtrlX,
                                        apexCtrlY,
                                        size.width * 0.57f,
                                        size.height * 0.62f,
                                    )
                                    lineTo(rightX, topY)
                                }
                                drawPath(
                                    path = chevronPath,
                                    color = ProPalette.TopIconLight,
                                    style = Stroke(
                                        width = strokePx,
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round,
                                    ),
                                )
                            }
                        }

                        ProGraphiteCircleButton(
                            size = 48.dp,
                            highlighted = session.isManualMode,
                            enabled = isProInteractive,
                            tiltX = tiltX,
                            tiltY = tiltY,
                            accessibilityLabel = "拍摄模式",
                            accessibilityState = if (session.isManualMode) "当前手动模式" else "当前自动模式",
                            onClick = {
                                tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK)
                                session.toggleManualMode()
                                if (!session.isManualMode) {
                                    manualFocusRingVisible = false
                                    manualFocusDragActive = false
                                    manualFocusCapsuleHideJob?.cancel()
                                    focusBreathingResetJob?.cancel()
                                    scope.launch {
                                        launch { manualFocusCapsuleAnim.animateTo(0f, tween(100)) }
                                        launch { focusBreathingScaleAnim.animateTo(1f, tween(120)) }
                                    }
                                }
                            },
                            modifier = Modifier.graphicsLayer {
                                val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                                val enterP = DualFormMorphChoreography.proControlStaggeredProgress(morphP, 0.08f)
                                val p = if (isProInteractive) enterP * seatTopLeftBtn2Anim.value.coerceIn(0f, 1.15f) else enterP
                                val s = 0.76f + 0.24f * p
                                scaleX = s
                                scaleY = s
                                translationY = (1f - p) * -16.dp.toPx()
                                alpha = p.coerceIn(0f, 1f)
                            },
                        ) {
                            Text(
                                text = if (session.isManualMode) "M" else "A",
                                color = if (session.isManualMode) ProPalette.AmberGoldHud else ProPalette.ModeLetterLight,
                                fontFamily = LifeFonts.TechMono,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 20.sp,
                                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }

                    // 顶部电光紫 10 齿横向滚轮（0.40f -> 1.00f 浮现入槽 + 1.5 齿距自转 + 陀螺仪各向异性高光）
                    ProElectricPurpleLutWheel(
                        width = layoutMetrics.proPurpleWheelWidthDp,
                        height = layoutMetrics.proPurpleWheelHeightDp,
                        enabled = isProInteractive,
                        recessDepthProvider = {
                            DualFormMorphChoreography.proControlStaggeredProgress(proExpandAnim.value, 0.00f)
                        },
                        seatSpinOffsetProvider = { seatPurpleSpinAnim.value },
                        tactile = tactile,
                        onStepStyle = { delta ->
                            session.stepStyle(delta)
                            val activeStyle = session.currentStyle
                            val activeFilmId = activeStyle.code
                            filmStockToastState = ProViewfinderOpticalCraftContract.triggerFilmStockToast(
                                previousState = filmStockToastState,
                                style = activeStyle,
                                nowMs = android.os.SystemClock.elapsedRealtime(),
                            )
                            onCameraPreferenceChanged?.invoke { prefs ->
                                CameraPreferenceContract.sanitizeCameraPreferences(
                                    prefs.copy(proFilmStockId = activeFilmId),
                                )
                            }
                        },
                        onScrollActiveChanged = { active -> handleStyleScrollActive(active) },
                        tiltX = tiltX,
                        tiltY = tiltY,
                        renderTier = renderTier,
                        modifier = Modifier.graphicsLayer {
                            val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                            val enterP = DualFormMorphChoreography.proControlStaggeredProgress(morphP, 0.00f)
                            val p = if (isProInteractive) enterP * seatPurpleWheelAnim.value.coerceIn(0f, 1.15f) else enterP
                            val s = 0.82f + 0.18f * p
                            scaleX = s
                            scaleY = s
                            translationY = (1f - p) * -22.dp.toPx()
                            alpha = p.coerceIn(0f, 1f)
                        },
                    )

                    // 顶部右侧烈焰橙红闪光拨杆（0.44f -> 1.00f 浮现入槽）
                    ProMechanicalFlashSwitch(
                        width = proSideColWidthDp,
                        height = proTopDeckHeightDp,
                        enabled = session.flashEnabled,
                        interactive = isProInteractive,
                        tactile = tactile,
                        tiltX = tiltX,
                        tiltY = tiltY,
                        onToggle = { next ->
                            if (next != session.flashEnabled) {
                                session.setFlash(next)
                            }
                        },
                        modifier = Modifier
                            .onGloballyPositioned { coords ->
                                val b = coords.boundsInRoot()
                                flashSwitchRect = Rect(
                                    left = b.left - chassisRootOffset.x,
                                    top = b.top - chassisRootOffset.y,
                                    right = b.right - chassisRootOffset.x,
                                    bottom = b.bottom - chassisRootOffset.y,
                                )
                            }
                            .graphicsLayer {
                                val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                                val enterP = DualFormMorphChoreography.proControlStaggeredProgress(morphP, 0.04f)
                            val p = if (isProInteractive) enterP * seatFlashToggleAnim.value.coerceIn(0f, 1.15f) else enterP
                            val s = 0.80f + 0.20f * p
                            scaleX = s
                            scaleY = s
                            translationY = (1f - p) * -20.dp.toPx()
                            alpha = p.coerceIn(0f, 1f)
                        },
                    )
                }

                // 中央占位（真实取景器由层 2 单一活 `CameraLiveViewfinder` 承载）
                Spacer(modifier = Modifier.weight(1f))

                // 底部触感甲板（左焦段滑槽自带外扩触摸热区 & 右琥珀滚轮 0.49f -> 1.00f 浮现入槽，居中快门由层 4 共享 180° 翻转快门承载）
                val deckSideInsetDp = ((screenW - proViewfinderWidthDp) * 0.5f).coerceAtLeast(0.dp)
                val zoomExtraStartDp = minOf(ProZoomSliderContract.TOUCH_HOTZONE_EXTRA_START_DP.dp, deckSideInsetDp)
                val zoomExtraEndDp = ProZoomSliderContract.TOUCH_HOTZONE_EXTRA_END_DP.dp
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(layoutMetrics.proBottomDeckHeightDp),
                ) {
                    ProVerticalZoomSlider(
                        width = proSideColWidthDp,
                        height = (proShutterDiameterDp - 8.dp).coerceAtLeast(106.dp),
                        zoomRatio = session.zoomRatio,
                        zoomRange = session.zoomRange,
                        zoomLabel = session.currentZoomLabel(),
                        interactive = isProInteractive,
                        tactile = tactile,
                        extraTouchStart = zoomExtraStartDp,
                        extraTouchEnd = zoomExtraEndDp,
                        tiltX = tiltX,
                        tiltY = tiltY,
                        onZoomChange = { ratio ->
                            session.updateZoom(ratio)
                        },
                        onStep = { dir ->
                            val prevZoom = session.zoomRatio
                            val nextZoom = session.cycleZoomPreset(dir)
                            val actualDir = if (nextZoom >= prevZoom) 1 else -1
                            triggerOpticalLensBounce(actualDir)
                            pulseZoomCapsuleAfterStep()
                            tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK)
                        },
                        onDragActiveChanged = { active -> handleZoomScrollActive(active) },
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = (deckSideInsetDp - zoomExtraStartDp).coerceAtLeast(0.dp))
                            .graphicsLayer {
                                val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                                val enterP = DualFormMorphChoreography.proControlStaggeredProgress(morphP, 0.09f)
                                val p = if (isProInteractive) enterP * seatBottomSideAnim.value.coerceIn(0f, 1.15f) else enterP
                                val s = 0.78f + 0.22f * p
                                scaleX = s
                                scaleY = s
                                translationX = (1f - p) * -20.dp.toPx()
                                translationY = (1f - p) * 16.dp.toPx()
                                alpha = p.coerceIn(0f, 1f)
                            },
                    )

                    ProAmberVerticalExposureWheel(
                        width = proSideColWidthDp,
                        height = (proShutterDiameterDp - 8.dp).coerceAtLeast(106.dp),
                        enabled = isProInteractive,
                        recessDepthProvider = {
                            DualFormMorphChoreography.proControlStaggeredProgress(proExpandAnim.value, 0.09f)
                        },
                        seatSpinOffsetProvider = { seatAmberSpinAnim.value },
                        ambientGlowFactorProvider = { seatAmberGlowAnim.value },
                        tactile = tactile,
                        currentExposureIndexProvider = { session.exposureIndex },
                        onStepExposure = { step ->
                            val changed = session.stepExposure(step)
                            if (changed) {
                                pulseEvCapsuleAfterStep()
                            }
                            changed
                        },
                        onScrollActiveChanged = { active -> handleExposureScrollActive(active) },
                        tiltX = tiltX,
                        tiltY = tiltY,
                        renderTier = renderTier,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = deckSideInsetDp)
                            .onGloballyPositioned { coords ->
                                val b = coords.boundsInRoot()
                                amberWellRect = Rect(
                                    left = b.left - chassisRootOffset.x,
                                    top = b.top - chassisRootOffset.y,
                                    right = b.right - chassisRootOffset.x,
                                    bottom = b.bottom - chassisRootOffset.y,
                                )
                            }
                            .graphicsLayer {
                                val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                                val enterP = DualFormMorphChoreography.proControlStaggeredProgress(morphP, 0.09f)
                                val p = if (isProInteractive) enterP * seatBottomSideAnim.value.coerceIn(0f, 1.15f) else enterP
                                val s = 0.78f + 0.22f * p
                                scaleX = s
                                scaleY = s
                                translationX = (1f - p) * 20.dp.toPx()
                                translationY = (1f - p) * 16.dp.toPx()
                                alpha = p.coerceIn(0f, 1f)
                            },
                    )
                }
            }

            // 1E. 全屏专业相机顶部极简微胶囊下拉关闭拉手（方向锁定仅响应垂直下拉/短按，绝不与下方水平紫罗兰滚轮冲突；下拉或点击直接平滑关闭相机返回首页微水泥展墙）
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = statusBarTopDp)
                    .width(164.dp)
                    .height(22.dp)
                    .graphicsLayer {
                        val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                        val enterP = DualFormMorphChoreography.proControlStaggeredProgress(morphP, 0.06f)
                        alpha = enterP
                        translationY = (1f - enterP) * -8.dp.toPx()
                    }
                    .semantics(mergeDescendants = true) {
                        val dismissSemantic = AppAccessibilityLabelSpec.cameraDismissToGallerySemantics(isProMode = true)
                        role = Role.Button
                        contentDescription = dismissSemantic.contentDescription
                        dismissSemantic.stateDescription?.let { stateDescription = it }
                        if (isProInteractive) {
                            onClick(label = dismissSemantic.clickActionLabel ?: "关闭相机返回画廊") {
                                onClose()
                                true
                            }
                        }
                    }
                    .pointerInput(isProInteractive, onClose, screenHPx) {
                        if (!isProInteractive) return@pointerInput
                        val touchSlop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var totalDx = 0f
                            var totalDy = 0f
                            var verticalLocked = false
                            val startPro = proExpandAnim.value
                            val startPico = picoOpenAnim.value
                            val velocityTracker = VelocityTracker().apply {
                                addPosition(down.uptimeMillis, down.position)
                            }
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) {
                                    if (!session.isCapturing) {
                                        if (!verticalLocked) {
                                            if (abs(totalDx) <= touchSlop && abs(totalDy) <= touchSlop) {
                                                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                                onClose()
                                            }
                                        } else {
                                            val vy = velocityTracker.calculateVelocity().y
                                            isInteractiveDismissDragging = false
                                            val proDismissSpec = CameraLifecycleAndDismissPhysicsContract.computeInteractiveDismissSpec(
                                                dragDownPx = totalDy,
                                                velocityDownPxPerSec = vy,
                                                containerHeightPx = screenHPx,
                                                isProMode = true,
                                                touchSlopPx = touchSlop,
                                            )
                                            if (proDismissSpec.shouldDismiss &&
                                                proDismissSpec.target == CameraDismissTarget.CLOSE_TO_GALLERY
                                            ) {
                                                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                                onClose()
                                            } else {
                                                scope.launch {
                                                    launch { picoOpenAnim.animateTo(1f, CameraMotionTokens.PicoEntrySpring) }
                                                    launch { proExpandAnim.animateTo(1f, CameraMotionTokens.DualMorphExpandSpring) }
                                                    launch { interactiveDismissScaleAnim.animateTo(1f, CameraMotionTokens.PicoEntrySpring) }
                                                    launch { interactiveTopBounceAnim.animateTo(0f, CameraMotionTokens.PicoEntrySpring) }
                                                }
                                            }
                                        }
                                    }
                                    isInteractiveDismissDragging = false
                                    break
                                }

                                val delta = change.position - change.previousPosition
                                totalDx += delta.x
                                totalDy += delta.y
                                velocityTracker.addPosition(change.uptimeMillis, change.position)

                                if (!verticalLocked) {
                                    if (abs(totalDy) > touchSlop && abs(totalDy) > abs(totalDx)) {
                                        verticalLocked = true
                                        change.consume()
                                    } else if (abs(totalDx) > touchSlop && abs(totalDx) >= abs(totalDy)) {
                                        // 水平滑动交还给下方紫罗兰滚轮，零冲突
                                        break
                                    }
                                }

                                if (verticalLocked) {
                                    change.consume()
                                    if (!session.isCapturing) {
                                        val proDismissSpec = CameraLifecycleAndDismissPhysicsContract.computeInteractiveDismissSpec(
                                            dragDownPx = totalDy,
                                            velocityDownPxPerSec = 0f,
                                            containerHeightPx = screenHPx,
                                            isProMode = true,
                                            touchSlopPx = touchSlop,
                                        )
                                        isInteractiveDismissDragging = totalDy > 0f
                                        val nextPro = (startPro * (1f - proDismissSpec.dampedProgress)).coerceIn(0f, 1f)
                                        val nextPico = (startPico * (1f - proDismissSpec.dampedProgress * 0.62f)).coerceIn(0.28f, 1f)
                                        scope.launch {
                                            proExpandAnim.snapTo(nextPro)
                                            picoOpenAnim.snapTo(nextPico)
                                            interactiveDismissScaleAnim.snapTo(proDismissSpec.dampedScale)
                                            interactiveTopBounceAnim.snapTo(proDismissSpec.topBounceOffsetPx)
                                        }
                                    }
                                }
                            }
                        }
                    },
            ) {
                Canvas(
                    modifier = Modifier
                        .padding(top = 3.dp)
                        .size(width = 36.dp, height = 3.5.dp),
                ) {
                    val r = size.height * 0.5f
                    drawRoundRect(
                        color = Color(0xFFD8D4DC).copy(alpha = 0.42f),
                        cornerRadius = CornerRadius(r, r),
                    )
                }
            }

            // 1F. 全屏专业相机底部轻量上滑返回热区（向上轻滑回半屏 Pico Cam，快速上滑回主照片墙）
            if (isProInteractive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = navBarBottomDp)
                        .width(180.dp)
                        .height(22.dp)
                        .pointerInput(isProInteractive, onCollapseToPico, onClose, screenHPx) {
                            var totalSwipeUpY = 0f
                            var startPro = 1f
                            val velocityTracker = VelocityTracker()
                            detectVerticalDragGestures(
                                onDragStart = {
                                    totalSwipeUpY = 0f
                                    startPro = proExpandAnim.value
                                    velocityTracker.resetTracking()
                                },
                                onVerticalDrag = { change, dragAmount ->
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    totalSwipeUpY += dragAmount
                                    if (!session.isCapturing && totalSwipeUpY < 0f) {
                                        val nextPro = (startPro + totalSwipeUpY / (screenHPx * 0.36f).coerceAtLeast(1f))
                                            .coerceIn(0f, 1f)
                                        scope.launch { proExpandAnim.snapTo(nextPro) }
                                    }
                                },
                                onDragEnd = {
                                    if (!session.isCapturing) {
                                        val vy = velocityTracker.calculateVelocity().y
                                        when {
                                            vy < -1350f || totalSwipeUpY < -screenHPx * 0.42f -> {
                                                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                                onClose()
                                            }
                                            vy < -360f || proExpandAnim.value <= 0.78f -> {
                                                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                                onCollapseToPico()
                                            }
                                            else -> {
                                                scope.launch {
                                                    proExpandAnim.animateTo(1f, CameraMotionTokens.DualMorphExpandSpring)
                                                }
                                            }
                                        }
                                    }
                                    totalSwipeUpY = 0f
                                },
                                onDragCancel = {
                                    totalSwipeUpY = 0f
                                    if (isProInteractive) {
                                        scope.launch {
                                            proExpandAnim.animateTo(1f, CameraMotionTokens.DualMorphExpandSpring)
                                        }
                                    }
                                },
                            )
                        },
                )
            }
        }

        // =========================================================================
        // 层 3（核心共享层）：单一活的 `CameraLiveViewfinder` 实例（全程零重绑、零黑帧）
        // =========================================================================
        val viewfinderCenterYStartPx = with(LocalDensity.current) {
            (picoChassisTopYDp + picoTopPaddingDp + layoutMetrics.picoOuterBezelHeightDp * 0.5f).toPx()
        }
        val viewfinderCenterYEndPx = with(LocalDensity.current) {
            (proViewfinderTopDp + layoutMetrics.proViewfinderMaxHeightDp * 0.5f).toPx()
        }
        val picoOuterBezelWPx = with(LocalDensity.current) { picoOuterBezelWidthDp.toPx() }
        val picoOuterBezelHPx = with(LocalDensity.current) { picoOuterBezelHeightDp.toPx() }
        val picoInnerGlassWPx = with(LocalDensity.current) { picoInnerGlassWidthDp.toPx() }
        val picoInnerGlassHPx = with(LocalDensity.current) { picoInnerGlassHeightDp.toPx() }
        val picoInnerGlassCornerDp = PicoSapphireOpticsContract.computeSapphireCornerRadiusDp(
            minOf(picoInnerGlassWidthDp.value, picoInnerGlassHeightDp.value),
        )
        val proVfW = with(LocalDensity.current) { proViewfinderActualWidthDp.toPx() }
        val proVfH = with(LocalDensity.current) { proViewfinderHeightDp.toPx() }
        val capsuleW = with(LocalDensity.current) { 122.dp.toPx() }
        val capsuleH = with(LocalDensity.current) { 34.dp.toPx() }

        // 动态圆角裁剪 Shape：仅在 graphicsLayer / Draw 阶段读取 Animatable.value，零 Composition 重组
        // 取景窗连续平滑放大与定位严格按 0.15f -> 0.85f 阶段推进，全程零黑屏、零跳帧
        val morphViewfinderClipShape = remember(picoInnerGlassWPx, picoInnerGlassHPx, picoInnerGlassCornerDp, proVfW, proVfH) {
            object : Shape {
                override fun createOutline(
                    size: Size,
                    layoutDirection: LayoutDirection,
                    density: Density,
                ): Outline {
                    val vfP = DualFormMorphChoreography.viewfinderMorphProgress(proExpandAnim.value)

                    // 取景窗在 Pico 态保持完整尺寸随整机 1:1 同步滑出/收回，形变期平滑延展至 3:4 CNC 满幅
                    val targetW = CameraMotionTokens.lerp(picoInnerGlassWPx, proVfW, vfP)
                    val targetH = CameraMotionTokens.lerp(picoInnerGlassHPx, proVfH, vfP)

                    val cornerDp = CameraMotionTokens.lerp(picoInnerGlassCornerDp, 9f, vfP)
                    val cr = with(density) { cornerDp.dp.toPx() }
                    val left = (size.width - targetW) * 0.5f
                    val top = (size.height - targetH) * 0.5f
                    return Outline.Rounded(
                        RoundRect(
                            rect = Rect(left, top, left + targetW, top + targetH),
                            cornerRadius = CornerRadius(cr, cr),
                        ),
                    )
                }
            }
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .size(width = maxOf(proViewfinderActualWidthDp, picoOuterBezelWidthDp), height = maxOf(proViewfinderHeightDp, picoOuterBezelHeightDp))
                .graphicsLayer {
                    val vfP = DualFormMorphChoreography.viewfinderMorphProgress(proExpandAnim.value)
                    val centerY = CameraMotionTokens.lerp(viewfinderCenterYStartPx, viewfinderCenterYEndPx, vfP)
                    translationX = -picoPageAnim.value.coerceIn(-0.10f, 1.10f) * screenWPx * (1f - vfP)
                    translationY = centerY - size.height * 0.5f
                },
        ) {
            // 3A. 外光学黑壳与 CNC 铣削深槽倒角（Pico 薄黑框 22dp 圆角 → Pro cncRecessedWell depth = 0.9f）
            val viewfinderWellShader = remember { CncWellChamferShader.createRuntimeShaderOrNull() }
            val viewfinderWellBrush = remember(viewfinderWellShader) { viewfinderWellShader?.let(::ShaderBrush) }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                val vfP = DualFormMorphChoreography.viewfinderMorphProgress(morphP)

                val outerW = CameraMotionTokens.lerp(picoOuterBezelWPx, proVfW, vfP)
                val outerH = CameraMotionTokens.lerp(picoOuterBezelHPx, proVfH, vfP)
                val outerCorner = CameraMotionTokens.lerp(22f, 9f, vfP).dp.toPx()

                val left = (size.width - outerW) * 0.5f
                val top = (size.height - outerH) * 0.5f

                // Pico 形态下仅保留贴合黑框的 1dp 内陷暗缝（彻底移除下方偏移错位的深红实心硬影块）
                val redShadowAlpha = (1f - DualFormMorphChoreography.chassisColorBlendProgress(morphP)).coerceIn(0f, 1f)

                // Pro 形态外圈 CNC 铣削深槽倒角（CncWellChamferShader，depth = 0.9f）
                val wellReveal = DualFormMorphChoreography.proControlsEnterProgress(morphP)
                if (wellReveal > 0.01f && viewfinderWellShader != null && viewfinderWellBrush != null) {
                    val lipPad = 2.4.dp.toPx()
                    val wellW = (outerW + lipPad * 2f).coerceAtLeast(1f)
                    val wellH = (outerH + lipPad * 2f).coerceAtLeast(1f)
                    viewfinderWellShader.setFloatUniform("uResolution", wellW, wellH)
                    viewfinderWellShader.setFloatUniform("uCornerRadius", outerCorner)
                    viewfinderWellShader.setFloatUniform("uDepth", 0.9f * wellReveal)
                    viewfinderWellShader.setFloatUniform("uWarmBounce", 0f)
                    translate(left = left - lipPad, top = top - lipPad) {
                        drawRect(
                            brush = viewfinderWellBrush,
                            size = Size(wellW, wellH),
                        )
                    }
                }

                // 外光学黑壳体（高光黑树脂/蓝宝石光学取景器外壳）
                drawRoundRect(
                    color = PicoPalette.OpticalBlack,
                    topLeft = Offset(left, top),
                    size = Size(outerW, outerH),
                    cornerRadius = CornerRadius(outerCorner, outerCorner),
                )

                // Pro 3:4 取景窗外沿 1.dp 内陷装配暗缝与 0.5.dp CNC 倒角微捕光
                if (wellReveal > 0.01f) {
                    val proSeamPad = 1.dp.toPx()
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF010103).copy(alpha = 0.90f * wellReveal),
                                Color(0xFF07070A).copy(alpha = 0.72f * wellReveal),
                                Color(0xFF22242C).copy(alpha = 0.52f * wellReveal),
                            ),
                            startY = top - proSeamPad,
                            endY = top + outerH + proSeamPad,
                        ),
                        topLeft = Offset(left - proSeamPad, top - proSeamPad),
                        size = Size(outerW + proSeamPad * 2f, outerH + proSeamPad * 2f),
                        cornerRadius = CornerRadius(outerCorner + proSeamPad, outerCorner + proSeamPad),
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }

                // Pico 1:1 双层光学取景器外壳精密工艺：
                // 1) 外缘 1.dp 真实内陷装配暗缝 AO；2) 1.8dp 微凸朱红唇边；3) 顶沿 0.5.dp 蓝宝石微高光
                if (redShadowAlpha > 0.01f) {
                    val seamPad = 1.dp.toPx()
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF3A0502).copy(alpha = 0.82f * redShadowAlpha),
                                Color(0xFF560A06).copy(alpha = 0.62f * redShadowAlpha),
                                Color(0xFF2B0302).copy(alpha = 0.72f * redShadowAlpha),
                            ),
                            startY = top - seamPad,
                            endY = top + outerH + seamPad,
                        ),
                        topLeft = Offset(left - seamPad, top - seamPad),
                        size = Size(outerW + seamPad * 2f, outerH + seamPad * 2f),
                        cornerRadius = CornerRadius(outerCorner + seamPad, outerCorner + seamPad),
                        style = Stroke(width = 1.dp.toPx()),
                    )
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                PicoPalette.HighlightRed.copy(alpha = redShadowAlpha),
                                PicoPalette.BodyVermilion.copy(alpha = redShadowAlpha),
                                PicoPalette.LipBottomRed.copy(alpha = redShadowAlpha),
                            ),
                        ),
                        topLeft = Offset(left, top),
                        size = Size(outerW, outerH),
                        cornerRadius = CornerRadius(outerCorner, outerCorner),
                        style = Stroke(width = 1.8.dp.toPx()),
                    )
                    // 黑色光学外壳顶沿 0.5.dp 蓝宝石微高光（冷蓝白镀膜捕光）
                    val sapphireInset = 1.5.dp.toPx()
                    val sapphireCorner = (outerCorner - sapphireInset).coerceAtLeast(1f)
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to Color(0xFFD8ECFF).copy(alpha = 0.42f * redShadowAlpha),
                                0.14f to Color(0xFFA8D4FF).copy(alpha = 0.14f * redShadowAlpha),
                                0.35f to Color.Transparent,
                                1.00f to Color.Transparent,
                            ),
                            startY = top + sapphireInset,
                            endY = top + outerH - sapphireInset,
                        ),
                        topLeft = Offset(left + sapphireInset, top + sapphireInset),
                        size = Size(
                            (outerW - sapphireInset * 2f).coerceAtLeast(1f),
                            (outerH - sapphireInset * 2f).coerceAtLeast(1f),
                        ),
                        cornerRadius = CornerRadius(sapphireCorner, sapphireCorner),
                        style = Stroke(width = 0.5.dp.toPx()),
                    )
                }
            }

            // 3B. 单一活的 CameraLiveViewfinder 玻璃腔体（零重绑、支持焦段光学微弹与 Zeiss T* 光学镀膜镜头转场）
            // 通过 remember 复用 RuntimeShader 实例（API 33+ 安全回退），静止态（progress <= 0.001f）完全跳过 RenderEffect 合成
            val opticalLensShader = remember { OpticalLensTransitionShader.createRuntimeShaderOrNull() }
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        clip = true
                        shape = morphViewfinderClipShape
                        val bounce = lensBounceScale.value
                        val ceremonyScale = shutterCompressionScale.coerceIn(
                            CameraShutterCeremonyContract.VIEWFINDER_COMPRESSION_MIN_SCALE,
                            1f,
                        )
                        val combinedScale = bounce * ceremonyScale
                        scaleX = combinedScale
                        scaleY = combinedScale
                        val openP = picoOpenAnim.value.coerceIn(0f, 1f)
                        val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                        val opticalProgress = CameraMotionTokens.computeTriStateOpticalTransitionProgress(
                            picoOpenProgress = openP,
                            proExpandProgress = morphP,
                        )
                        val allowMorphOpticalEffect = CameraWarmupAndHandoffContract.shouldApplyMorphOpticalRenderEffect(
                            picoOpenProgress = openP,
                            proExpandProgress = morphP,
                        )
                        // 上滑展开与 Pico ↔ Pro 活流变形期全程跳过 GPU 离屏 RenderEffect，彻底杜绝八角形裁切错位与 0.65f 闪烁
                        renderEffect = if (
                            allowMorphOpticalEffect &&
                            opticalProgress > OpticalLensTransitionShader.IDLE_SKIP_THRESHOLD &&
                            opticalLensShader != null
                        ) {
                            val direction = if (morphP >= 0.5f || openP >= 0.5f) 1f else -1f
                            OpticalLensTransitionShader.createRenderEffectOrNull(
                                shader = opticalLensShader,
                                width = size.width,
                                height = size.height,
                                progress = opticalProgress,
                                direction = direction,
                            )?.asComposeRenderEffect()
                        } else {
                            null
                        }
                    }
                    .background(Color(0xFF0A0A0B)),
            ) {
                val overlayMorphP = DualFormMorphChoreography.viewfinderMorphProgress(proExpandAnim.value.coerceIn(0f, 1f))
                val activeOverlayWidthDp = CameraMotionTokens.lerp(
                    picoInnerGlassWidthDp.value,
                    proViewfinderActualWidthDp.value,
                    overlayMorphP,
                ).coerceAtLeast(64f).dp
                val activeOverlayHeightDp = CameraMotionTokens.lerp(
                    picoInnerGlassHeightDp.value,
                    proViewfinderHeightDp.value,
                    overlayMorphP,
                ).coerceAtLeast(64f).dp
                val vfContainerWidthPx = with(localDensity) { activeOverlayWidthDp.toPx() }.coerceAtLeast(1f)
                val vfContainerHeightPx = with(localDensity) { activeOverlayHeightDp.toPx() }.coerceAtLeast(1f)
                val isDualActive = session.dualCameraEnabled
                val dualShape = session.dualLayoutShape
                val isSplitVertical = isDualActive && dualShape == DualLayoutShape.SPLIT_VERTICAL
                val isSplitHorizontal = isDualActive && dualShape == DualLayoutShape.SPLIT_HORIZONTAL
                val primaryIsBack = !session.useFrontCamera
                val dualGeometry = DualPipPhysicsContract.resolveShapeGeometry(
                    shape = dualShape,
                    containerAspectRatio = vfContainerWidthPx / vfContainerHeightPx,
                )
                val splitDividerSpec = DualSplitScreenCraftContract.resolveSplitDividerSpec(dualShape)
                val splitSeamPx = with(localDensity) {
                    if (splitDividerSpec.orientation == SplitDividerOrientation.NONE) {
                        0f
                    } else {
                        DualCameraContract.SPLIT_OPTICAL_BAR_DP.dp.toPx()
                    }
                }
                val splitAxisPx = if (isSplitVertical) vfContainerHeightPx else vfContainerWidthPx
                val splitSeamNormalized = if (isSplitVertical || isSplitHorizontal) {
                    splitSeamPx / splitAxisPx.coerceAtLeast(1f)
                } else {
                    0f
                }
                val (backSplitPane, frontSplitPane) = DualSplitScreenCraftContract.resolveSplitPanesNormalized(
                    isVerticalSplit = isSplitVertical,
                    primaryIsBack = primaryIsBack,
                    seamNormalizedThickness = splitSeamNormalized,
                )
                val primarySplitPane = if (primaryIsBack) backSplitPane else frontSplitPane
                val secondarySplitPane = if (primaryIsBack) frontSplitPane else backSplitPane

                // 主副互换弹簧微动效（驱动中缝光脉冲、互换钮 180° 旋转与双窗 0.965f 呼吸回弹，零淡入淡出）
                val dualSwapAnim = remember { Animatable(1f) }
                LaunchedEffect(session.dualSwapGeneration) {
                    if (session.dualSwapGeneration > 0) {
                        dualSwapAnim.snapTo(0f)
                        dualSwapAnim.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(
                                dampingRatio = DualCameraContract.SWAP_SPRING_DAMPING,
                                stiffness = DualCameraContract.SWAP_SPRING_STIFFNESS,
                            ),
                        )
                    }
                }

                val animatedPrimaryWidthFraction by animateFloatAsState(
                    targetValue = if (isSplitHorizontal) primarySplitPane.width else 1f,
                    animationSpec = spring(
                        dampingRatio = DualPipPhysicsContract.MORPH_SPRING_DAMPING_RATIO,
                        stiffness = DualPipPhysicsContract.MORPH_SPRING_STIFFNESS,
                    ),
                    label = "dual_split_primary_w",
                )
                val animatedPrimaryHeightFraction by animateFloatAsState(
                    targetValue = if (isSplitVertical) primarySplitPane.height else 1f,
                    animationSpec = spring(
                        dampingRatio = DualPipPhysicsContract.MORPH_SPRING_DAMPING_RATIO,
                        stiffness = DualPipPhysicsContract.MORPH_SPRING_STIFFNESS,
                    ),
                    label = "dual_split_primary_h",
                )
                val animatedSplitSecondaryWidthFraction by animateFloatAsState(
                    targetValue = if (isSplitHorizontal) secondarySplitPane.width else 1f,
                    animationSpec = spring(
                        dampingRatio = DualPipPhysicsContract.MORPH_SPRING_DAMPING_RATIO,
                        stiffness = DualPipPhysicsContract.MORPH_SPRING_STIFFNESS,
                    ),
                    label = "dual_split_secondary_w",
                )
                val animatedSplitSecondaryHeightFraction by animateFloatAsState(
                    targetValue = if (isSplitVertical) secondarySplitPane.height else 1f,
                    animationSpec = spring(
                        dampingRatio = DualPipPhysicsContract.MORPH_SPRING_DAMPING_RATIO,
                        stiffness = DualPipPhysicsContract.MORPH_SPRING_STIFFNESS,
                    ),
                    label = "dual_split_secondary_h",
                )

                if (session.hasCameraPermission && session.cameraAvailable) {
                    val splitFrameModifier = if (isSplitVertical || isSplitHorizontal) {
                        Modifier
                            .align(Alignment.Center)
                            .size(width = activeOverlayWidthDp, height = activeOverlayHeightDp)
                    } else {
                        Modifier.fillMaxSize()
                    }
                    Box(modifier = splitFrameModifier) {
                    val primaryModifier = when {
                        isSplitVertical -> Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .fillMaxHeight(animatedPrimaryHeightFraction.coerceIn(0.1f, 1f))
                        isSplitHorizontal -> Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxWidth(animatedPrimaryWidthFraction.coerceIn(0.1f, 1f))
                            .fillMaxHeight()
                        else -> Modifier
                            .align(Alignment.TopStart)
                            .fillMaxWidth(animatedPrimaryWidthFraction.coerceIn(0.1f, 1f))
                            .fillMaxHeight(animatedPrimaryHeightFraction.coerceIn(0.1f, 1f))
                    }
                    Box(modifier = primaryModifier) {
                        AndroidView(
                            factory = { ctx ->
                                PreviewView(ctx).apply {
                                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                                    scaleType = PreviewView.ScaleType.FILL_CENTER
                                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                    isClickable = false
                                    isFocusable = false
                                    setOnTouchListener { _, _ -> false }
                                    previewViewRef = this
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    // 仅 Pro 模式实时应用预缓存 4×5 胶片色彩矩阵与极克制对焦呼吸微缩放（零重组，Pico 1:1 保持纯粹零侵入）
                                    val isProVisual = proExpandAnim.value >= 0.5f
                                    renderEffect = if (isProVisual) {
                                        cachedFilmPreviewEffects[session.currentStyle]
                                    } else {
                                        null
                                    }
                                    val focusBreathing = if (isProVisual) {
                                        focusBreathingScaleAnim.value.coerceIn(
                                            1.0f,
                                            ManualFocusOpticsContract.BREATHING_MAX_SCALE,
                                        )
                                    } else {
                                        1.0f
                                    }
                                    // 保持单一活 PreviewView 零重绑的同时，在 Pico 1:1 窗口态按可见画幅等比缩放，
                                    // 确保 PreviewView.FILL_CENTER 实时取景视野与 1:1 / 3:4 中心裁剪成片 100% 几何一致
                                    if (!isSplitVertical && !isSplitHorizontal) {
                                        val vfP = DualFormMorphChoreography.viewfinderMorphProgress(proExpandAnim.value)
                                        val targetW = CameraMotionTokens.lerp(picoInnerGlassWPx, proVfW, vfP)
                                        val targetH = CameraMotionTokens.lerp(picoInnerGlassHPx, proVfH, vfP)
                                        val previewScale = maxOf(
                                            targetW / size.width.coerceAtLeast(1f),
                                            targetH / size.height.coerceAtLeast(1f),
                                        ).coerceIn(0.25f, 1.5f)
                                        scaleX = previewScale * focusBreathing
                                        scaleY = previewScale * focusBreathing
                                    } else {
                                        val swapDip = DualSplitScreenCraftContract.evaluateSwapAnimation(dualSwapAnim.value).scaleDip
                                        scaleX = focusBreathing * swapDip
                                        scaleY = focusBreathing * swapDip
                                    }
                                },
                        )
                        // PreviewView 上方透明 Compose 触摸拦截层：
                        // 短按响应光学对焦/解除锁定/M 环，Pro 长按触发光学 AE/AF 锁定；
                        // Pro 顶部与取景器空白区垂直下拉收起已由外层容器 Initial 通道统一仲裁。
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(session, isProInteractive, vfContainerWidthPx, vfContainerHeightPx) {
                                    detectTapGestures(
                                        onLongPress = { offset ->
                                            if (isProInteractive && !session.isManualMode) {
                                                val w = size.width.coerceAtLeast(1).toFloat()
                                                val h = size.height.coerceAtLeast(1).toFloat()
                                                val locked = session.lockAeAf(
                                                    normalizedX = offset.x / w,
                                                    normalizedY = offset.y / h,
                                                    meteringPointFactory = previewViewRef?.meteringPointFactory,
                                                    surfaceWidth = previewViewRef?.width?.coerceAtLeast(1)?.toFloat() ?: w,
                                                    surfaceHeight = previewViewRef?.height?.coerceAtLeast(1)?.toFloat() ?: h,
                                                )
                                                focusPoint = Offset(
                                                    x = locked.normalizedX * vfContainerWidthPx,
                                                    y = locked.normalizedY * vfContainerHeightPx,
                                                )
                                                focusGeneration++
                                                tactile.feedback(
                                                    MechanicalSound.VELVET_LATCH,
                                                    HapticCue.CLICK,
                                                    volume = 0.65f,
                                                )
                                            }
                                        },
                                        onTap = { offset ->
                                            if (isProInteractive && session.opticalAeAfLockState.isLocked) {
                                                session.unlockAeAf(cancelHardwareFocus = true)
                                                focusPoint = null
                                                tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.42f)
                                            } else if (isProInteractive && session.isManualMode) {
                                                // M 模式下点击取景器对焦区呼出/收起 3D 珊瑚红手动对焦环
                                                manualFocusRingVisible = !manualFocusRingVisible
                                                tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK, volume = 0.55f)
                                            } else {
                                                focusPoint = offset
                                                focusGeneration++
                                                tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.TICK, volume = 0.45f)
                                                previewViewRef?.let { pv ->
                                                    val w = size.width.coerceAtLeast(1).toFloat()
                                                    val h = size.height.coerceAtLeast(1).toFloat()
                                                    session.tapToFocus(
                                                        normalizedX = offset.x / w,
                                                        normalizedY = offset.y / h,
                                                        meteringPointFactory = pv.meteringPointFactory,
                                                        surfaceWidth = pv.width.coerceAtLeast(1).toFloat(),
                                                        surfaceHeight = pv.height.coerceAtLeast(1).toFloat(),
                                                    )
                                                }
                                            }
                                        },
                                    )
                                },
                        )
                    }

                    // 分屏模式下的副镜头半幅窗口 + 2dp 深黑精密分隔线 + 中缝机械互换钮（⇅ / ⇄）
                    if (isSplitVertical || isSplitHorizontal) {
                        val secondarySplitModifier = if (isSplitVertical) {
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .fillMaxHeight(animatedSplitSecondaryHeightFraction.coerceIn(0.1f, 1f))
                        } else {
                            Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxWidth(animatedSplitSecondaryWidthFraction.coerceIn(0.1f, 1f))
                                .fillMaxHeight()
                        }
                        Box(
                            modifier = secondarySplitModifier.graphicsLayer {
                                val swapDip = DualSplitScreenCraftContract.evaluateSwapAnimation(dualSwapAnim.value).scaleDip
                                scaleX = swapDip
                                scaleY = swapDip
                            },
                        ) {
                            DualSecondaryPreviewContent(
                                captureMode = session.dualCaptureMode,
                                fallbackBitmap = session.lastSecondaryPreviewBitmap ?: liveMirrorRefBitmap,
                                isCapturingStageTwo = session.isCapturingDualStageTwo,
                                showSyncLabel = isProInteractive,
                                onSecondaryPreviewReady = { secondaryPreviewViewRef = it },
                                filmRenderEffectProvider = {
                                    if (proExpandAnim.value >= 0.5f) {
                                        cachedFilmPreviewEffects[session.currentStyle]
                                    } else {
                                        null
                                    }
                                },
                            )
                        }
                        // 1.5.dp 哑光枪灰 CNC 光学隔断条（drawWithCache 零每帧分配：#08080A 深黑装配底槽 + 哑光枪灰 CNC 实体条 + 上/下微倒角捕光 + 互换旋转耦合微高光）
                        val isThermalGuard = renderTier == CraftRenderTier.THERMAL_GUARD
                        val septumThicknessDp = DualCameraOpticalBezelContract.SEPTUM_THICKNESS_DP.dp
                        Box(
                            modifier = (
                                if (isSplitVertical) {
                                    Modifier
                                        .align(Alignment.Center)
                                        .fillMaxWidth()
                                        .height(septumThicknessDp)
                                } else {
                                    Modifier
                                        .align(Alignment.Center)
                                        .width(septumThicknessDp)
                                        .fillMaxHeight()
                                }
                                ).drawWithCache {
                                val baseColor = Color(DualSplitScreenCraftContract.SEAM_BASE_COLOR_HEX)
                                val gunmetalColor = Color(DualCameraOpticalBezelContract.SEPTUM_MATTE_GUNMETAL_HEX)
                                val titaniumHighlightColor = Color(DualCameraOpticalBezelContract.TITANIUM_BEZEL_HIGHLIGHT_HEX)
                                val shadowEdgeColor = Color.Black
                                val highlightPx = splitDividerSpec.highlightLineDp.dp.toPx().coerceAtLeast(1f)
                                val shadowPx = splitDividerSpec.shadowEdgeDp.dp.toPx().coerceAtLeast(1f)
                                val anodizedColors = listOf(
                                    Color(0xFF141316).copy(alpha = 0.25f),
                                    Color(0xFF444854).copy(alpha = 0.68f),
                                    Color(0xFF8B93A1).copy(alpha = 0.56f),
                                    Color(0xFF444854).copy(alpha = 0.68f),
                                    Color(0xFF141316).copy(alpha = 0.25f),
                                )
                                val anodizedBrush = if (isSplitVertical) {
                                    Brush.horizontalGradient(colors = anodizedColors)
                                } else {
                                    Brush.verticalGradient(colors = anodizedColors)
                                }
                                val pulseColors = listOf(
                                    Color.Transparent,
                                    Color(0xFFDCE3EE),
                                    Color(0xFFFFD599),
                                    Color(0xFFDCE3EE),
                                    Color.Transparent,
                                )
                                val pulseBrush = if (isSplitVertical) {
                                    Brush.horizontalGradient(colors = pulseColors)
                                } else {
                                    Brush.verticalGradient(colors = pulseColors)
                                }
                                onDrawBehind {
                                    val septumSpec = DualCameraOpticalBezelContract.computeSplitSeptumCraftSpec(
                                        isPressed = false,
                                        pressProgress = 0f,
                                        swapRotationProgress = dualSwapAnim.value,
                                        gyroTiltX = tiltX,
                                        gyroTiltY = tiltY,
                                        isThermalGuard = isThermalGuard,
                                    )
                                    val upperChamferAlpha = maxOf(
                                        DualSplitScreenCraftContract.SEAM_HIGHLIGHT_ALPHA,
                                        septumSpec.upperChamferHighlightAlpha,
                                    )
                                    // 1. 深黑 #08080A 精密装配底槽 + 1.5dp 哑光枪灰 CNC 隔断条主体
                                    drawRect(color = baseColor)
                                    drawRect(color = gunmetalColor, alpha = 0.86f)
                                    // 2. 中轴克制哑光枪灰/钛灰阳极微光芯
                                    drawRect(brush = anodizedBrush, alpha = 0.52f)
                                    // 3. 上/下（或左/右）CNC 微倒角捕光高光与装配阴线
                                    if (isSplitVertical) {
                                        drawRect(
                                            color = titaniumHighlightColor,
                                            topLeft = Offset.Zero,
                                            size = Size(size.width, highlightPx),
                                            alpha = upperChamferAlpha,
                                        )
                                        drawRect(
                                            color = shadowEdgeColor,
                                            topLeft = Offset(0f, (size.height - shadowPx).coerceAtLeast(0f)),
                                            size = Size(size.width, shadowPx),
                                            alpha = septumSpec.lowerChamferShadowAlpha,
                                        )
                                        drawRect(
                                            color = titaniumHighlightColor,
                                            topLeft = Offset(0f, (size.height - shadowPx - highlightPx * 0.5f).coerceAtLeast(0f)),
                                            size = Size(size.width, (highlightPx * 0.5f).coerceAtLeast(0.5f)),
                                            alpha = septumSpec.lowerChamferMicroCatchAlpha,
                                        )
                                    } else {
                                        drawRect(
                                            color = titaniumHighlightColor,
                                            topLeft = Offset.Zero,
                                            size = Size(highlightPx, size.height),
                                            alpha = upperChamferAlpha,
                                        )
                                        drawRect(
                                            color = shadowEdgeColor,
                                            topLeft = Offset((size.width - shadowPx).coerceAtLeast(0f), 0f),
                                            size = Size(shadowPx, size.height),
                                            alpha = septumSpec.lowerChamferShadowAlpha,
                                        )
                                        drawRect(
                                            color = titaniumHighlightColor,
                                            topLeft = Offset((size.width - shadowPx - highlightPx * 0.5f).coerceAtLeast(0f), 0f),
                                            size = Size((highlightPx * 0.5f).coerceAtLeast(0.5f), size.height),
                                            alpha = septumSpec.lowerChamferMicroCatchAlpha,
                                        )
                                    }
                                    // 4. 互换旋转进度耦合微高光（首尾严格归 0f）
                                    val swapPulseAlpha = maxOf(
                                        DualSplitScreenCraftContract.evaluateSwapAnimation(dualSwapAnim.value).seamPulseAlpha,
                                        septumSpec.swapCoupledHighlightAlpha,
                                    )
                                    if (swapPulseAlpha > 0.001f) {
                                        drawRect(brush = pulseBrush, alpha = swapPulseAlpha)
                                    }
                                }
                            },
                        )
                        // 中缝居中精密微凹金属互换钮（⇅ / ⇄）
                        DualSplitDividerSwapButton(
                            isHorizontalSplit = isSplitHorizontal,
                            primaryIsBack = primaryIsBack,
                            swapProgressProvider = { dualSwapAnim.value },
                            dividerSpec = splitDividerSpec,
                            gyroTiltXProvider = tiltXProvider,
                            gyroTiltYProvider = tiltYProvider,
                            renderTier = renderTier,
                            tactile = tactile,
                            onSwap = { session.swapDualPrimarySecondary() },
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                    }
                } else {
                    SharedViewfinderFallback(
                        permissionUiState = cameraPermissionUiState,
                        onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        onOpenAppSettings = { openAppPermissionSettings() },
                        onOpenGallery = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                    )
                }

                // 切镜/Surface 重建 `#010102` 纯黑光学快门帘（Animatable 物理阻尼驱动，零触摸拦截、零绿帧闪烁、1.4s 兜底防永久黑屏）
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                            val curtainAlpha = handoffCurtainAlpha.value.coerceIn(0f, 1f)
                            if (curtainAlpha > 0.005f) {
                                drawRect(
                                    color = Color(CameraWarmupAndHandoffContract.CURTAIN_COLOR_HEX)
                                        .copy(alpha = curtainAlpha),
                                )
                            }
                        },
                )

                // Pico 1:1 蓝宝石光学取景窗微工艺层（drawWithCache 零每帧分配 + 陀螺仪 0.75dp 镀膜扫光 + 2dp 内槽接触压影 + 极克制四角暗角，零文字红线）
                PicoSapphireViewfinderOverlay(
                    visibilityProvider = {
                        (1f - DualFormMorphChoreography.chassisColorBlendProgress(proExpandAnim.value.coerceIn(0f, 1f)))
                            .coerceIn(0f, 1f)
                    },
                    glassWidthPxProvider = {
                        val vfP = DualFormMorphChoreography.viewfinderMorphProgress(proExpandAnim.value.coerceIn(0f, 1f))
                        CameraMotionTokens.lerp(picoInnerGlassWPx, proVfW, vfP)
                    },
                    glassHeightPxProvider = {
                        val vfP = DualFormMorphChoreography.viewfinderMorphProgress(proExpandAnim.value.coerceIn(0f, 1f))
                        CameraMotionTokens.lerp(picoInnerGlassHPx, proVfH, vfP)
                    },
                    cornerRadiusPxProvider = {
                        val vfP = DualFormMorphChoreography.viewfinderMorphProgress(proExpandAnim.value.coerceIn(0f, 1f))
                        CameraMotionTokens.lerp(picoInnerGlassCornerDp, 9f, vfP) * density
                    },
                    tiltXProvider = tiltXProvider,
                    tiltYProvider = tiltYProvider,
                    shutterPressProvider = { shutterPressAnim.value },
                    flashChargePulseProvider = {
                        PicoCameraPhysicsContract.computeFlashChargePulse(oliveFlashChargeElapsedMs.value)
                    },
                    aspectRatio = session.picoAspectRatio,
                    modifier = Modifier.fillMaxSize(),
                )

                // Pro 3:4 光学取景玻璃极微弱对角天光反光（alpha = 0.045f）+ 快门曝光脉冲微光
                // 注：胶片色彩科学矩阵已通过预缓存 RenderEffect 直挂于 Pro 实时取景器，Pico 1:1 保持纯粹零污染
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val morphP = proExpandAnim.value.coerceIn(0f, 1f)

                    // Pro 光学取景玻璃极微弱对角天光反光（alpha = 0.045f）+ 多画幅均衡光学暗角 + 0.5.dp 内沿玻璃微高光描边
                    if (morphP > 0.35f) {
                        val proGlassVis = CameraMotionTokens.segmentProgress(morphP, 0.35f, 1f)
                        val proVignetteAlpha = CameraOpticalFramingCraftContract.aspectRatioVignetteStrength(
                            session.proAspectRatio,
                        ) * 0.65f * proGlassVis
                        drawRect(
                            brush = Brush.radialGradient(
                                0.00f to Color.Transparent,
                                0.72f to Color.Transparent,
                                1.00f to Color(0xFF040508).copy(alpha = proVignetteAlpha.coerceIn(0f, 0.18f)),
                                center = Offset(size.width * 0.5f, size.height * 0.5f),
                                radius = (size.maxDimension * 0.74f).coerceAtLeast(1f),
                            ),
                        )
                        val sheenAlpha = 0.045f * proGlassVis
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = sheenAlpha),
                                    Color.White.copy(alpha = sheenAlpha * 0.32f),
                                    Color.Transparent,
                                ),
                                start = Offset.Zero,
                                end = Offset(size.width * 0.65f, size.height * 0.55f),
                            ),
                        )
                        val proGlassStroke = 0.5.dp.toPx()
                        val proCornerPx = 9.dp.toPx()
                        drawRoundRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFFE4ECFF).copy(alpha = 0.26f * proGlassVis),
                                    Color(0xFFA8B4CC).copy(alpha = 0.06f * proGlassVis),
                                    Color.Transparent,
                                    Color(0xFFD6DCE8).copy(alpha = 0.14f * proGlassVis),
                                ),
                                start = Offset.Zero,
                                end = Offset(size.width, size.height),
                            ),
                            topLeft = Offset(proGlassStroke, proGlassStroke),
                            size = Size(
                                (size.width - proGlassStroke * 2f).coerceAtLeast(1f),
                                (size.height - proGlassStroke * 2f).coerceAtLeast(1f),
                            ),
                            cornerRadius = CornerRadius((proCornerPx - proGlassStroke).coerceAtLeast(1f), (proCornerPx - proGlassStroke).coerceAtLeast(1f)),
                            style = Stroke(width = 0.5.dp.toPx()),
                        )
                    }
                }

                // 镜间机械快门曜石黑瞬暗覆层（drawWithCache 零每帧分配、严禁纯白屏闪光、静止态零像素残留）
                LeafShutterBlackoutOverlay(
                    blackoutAlphaProvider = {
                        maxOf(shutterCurtainAlpha.value, shutterCeremonyState.blackoutAlpha)
                    },
                    modifier = Modifier.fillMaxSize(),
                )

                // 当前生效画幅内的覆层安全容器（保证构图参考线、PiP 悬浮窗、Pro 顶/底精密仪表栏精准贴合 1:1 / 3:4 / 4:3 / 16:9 边缘，绝不裁切或越界）
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(width = activeOverlayWidthDp, height = activeOverlayHeightDp),
                ) {
                // Pro 专属精密黑曜石机加工内框、四角 0.5dp 蚀刻光学基准短角标与陀螺仪蓝宝石防眩镀膜掠射微光（drawWithCache 零每帧分配，中心 75% 全通透，Pico 模式零侵入）
                if (proExpandAnim.value > 0.35f) {
                    ProOpticalBezelOverlay(
                        aspectRatio = session.proAspectRatio,
                        tiltXProvider = tiltXProvider,
                        tiltYProvider = tiltYProvider,
                        renderTier = renderTier,
                        visibilityProvider = {
                            val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                            val curtainAlpha = shutterCurtainAlpha.value
                            CameraMotionTokens.segmentProgress(morphP, 0.35f, 1f) *
                                (if (curtainAlpha > 0.15f) 0f else 1f)
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // Pro 专属 0.5.dp 蚀刻光学构图参考线（drawWithCache 零每帧分配，默认收起，Pico 模式零侵入）
                if (proExpandAnim.value > 0.55f && session.viewfinderGridMode != ViewfinderGridMode.OFF) {
                    ProOpticalGridOverlay(
                        mode = session.viewfinderGridMode,
                        visibilityProvider = {
                            val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                            val curtainAlpha = shutterCurtainAlpha.value
                            CameraMotionTokens.segmentProgress(morphP, 0.55f, 1f) *
                                gridDimAnim.value *
                                (if (curtainAlpha > 0.15f) 0f else 1f)
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // Pro 专属 0.75.dp 隐形重力水平仪（仅 Pro 形态可见，超过 ±14° 或平放完全隐身，±1.2° 合二为一转暖金微光，Pico 模式零侵入）
                if (proExpandAnim.value > 0.55f) {
                    ProHorizonLevelOverlay(
                        stateProvider = { proHorizonLevelState },
                        visibilityProvider = {
                            val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                            val curtainAlpha = shutterCurtainAlpha.value
                            CameraMotionTokens.segmentProgress(morphP, 0.55f, 1f) *
                                (if (curtainAlpha > 0.15f) 0f else 1f)
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // Halide / Leica 级 0.75.dp 四折角光学对焦测光角标（物理弹簧锁焦 + Pro 长按 AE/AF 锁定 0.5.dp 暖金双角标脉冲 + 1200ms 平滑缩放隐退 + Pro 曝光分离微浮标，零 fadeIn/fadeOut，Pico 零提示文字）
                OpticalFocusReticle(
                    focusPoint = focusPoint,
                    focusGeneration = focusGeneration,
                    isProMode = proExpandAnim.value >= 0.5f,
                    onReticleDismissed = { focusPoint = null },
                    evAdjustGeneration = evAdjustGeneration,
                    exposureEv = session.exposureEv,
                    showEvBadge = isProInteractive && focusPoint != null && (exposureScrollActive || evCapsuleAnim.value > 0.01f),
                    evBadgeProgressProvider = { evCapsuleAnim.value },
                    isAeAfLocked = isProInteractive && session.opticalAeAfLockState.isLocked,
                    aeAfLockTalkBackLabel = CameraOpticalFramingCraftContract.buildAeAfLockTalkBackDescription(
                        session.opticalAeAfLockState,
                    ),
                    modifier = Modifier.fillMaxSize(),
                )

                // 8 叶片枪灰金属机械光圈隔膜（Leica M11 / Hasselblad X2D 质感；完全张开后 <= 0.005f 零像素残留、零触摸事件拦截）
                val irisClosure = CameraMotionTokens.computeMechanicalIrisClosure(
                    picoOpenProgress = picoOpenAnim.value,
                    shutterCurtainAlpha = shutterCurtainAlpha.value,
                )
                if (irisClosure > 0.005f) {
                    IrisShutterOverlay(
                        closure = irisClosure,
                        isOpening = shutterCurtainAlpha.value <= 0.005f || !session.isCapturing,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // 依据当前画幅（1:1 / 3:4 / 4:3 / 16:9）计算严格零重叠的 Pro 取景框信息分区布局规格：
                // 顶栏（焦段 + 构图线 + 画幅钮 + 双摄钮）独占顶栏槽位，滤镜说明/瞬态浮标严格下移留足 >= 12dp 呼吸间距，
                // 胶片色系微印章锚定底部曝光参数栏上方居中安全区，确保任意画幅零重叠。
                val proOverlayLayout = ProViewfinderOpticalCraftContract.computeProViewfinderOverlayLayout(
                    aspectRatio = session.proAspectRatio,
                    viewfinderWidthDp = activeOverlayWidthDp.value,
                    viewfinderHeightDp = activeOverlayHeightDp.value,
                    isDualCameraEnabled = session.dualCameraEnabled,
                    isZoomCapsuleVisible = zoomScrollActive || zoomCapsuleAnim.value > 0.01f,
                    isStyleRulerVisible = styleScrollActive || styleHudAnim.value > 0.01f,
                )

                // 滤镜风格刻度尺与说明条（紫色滚轮滚动时 0–67ms 弹显，严格置于顶栏画幅按钮正下方 >= 12dp 专属微槽位，零重叠）
                if (styleScrollActive || styleHudAnim.value > 0.01f) {
                    ProStyleRulerHud(
                        style = session.currentStyle,
                        styleIndex = session.styleIndex,
                        progressProvider = { styleHudAnim.value },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = proOverlayLayout.styleRulerTopPaddingDp.dp),
                    )
                }

                // 顶部居中 900ms 物理弹簧 EV 读数微胶囊（转动琥珀 EV 滚轮时弹显，与顶栏画幅按钮及滤镜说明严格错峰零重叠）
                if (isProInteractive && (exposureScrollActive || evCapsuleAnim.value > 0.01f)) {
                    ProFloatingEvCapsuleHud(
                        exposureEv = session.exposureEv,
                        progressProvider = { evCapsuleAnim.value },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = proOverlayLayout.transientCapsuleTopPaddingDp.dp),
                    )
                }

                // 顶部居中 900ms 物理弹簧手动对焦距离微浮标（MF · 0.42m / MF · ∞，与顶栏画幅按钮及滤镜说明严格错峰零重叠）
                if (isProInteractive && session.isManualMode && (manualFocusDragActive || manualFocusCapsuleAnim.value > 0.01f)) {
                    ProFloatingManualFocusCapsuleHud(
                        telemetry = session.currentManualFocusTelemetry(),
                        progressProvider = { manualFocusCapsuleAnim.value },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = proOverlayLayout.transientCapsuleTopPaddingDp.dp),
                    )
                }

                // 左侧竖向瞬态变焦刻度尺（焦段滑槽拖拽时平滑浮现）
                if (zoomScrollActive || zoomHudAnim.value > 0.01f) {
                    ProVerticalZoomRulerHud(
                        zoomRatio = session.zoomRatio,
                        zoomRange = session.zoomRange,
                        zoomLabel = session.currentZoomLabel(),
                        progressProvider = { zoomHudAnim.value },
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 10.dp),
                    )
                }

                // 底部居中实时变焦倍率与等效焦距胶囊（停止拖动后柔和驻留 900ms 再纯缩放/位移收隐，方便清晰确认焦段）
                if (zoomScrollActive || zoomCapsuleAnim.value > 0.01f) {
                    ProFloatingZoomCapsuleHud(
                        zoomRatio = session.zoomRatio,
                        zoomLabel = session.currentZoomLabel(),
                        progressProvider = { zoomCapsuleAnim.value },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = if (isProInteractive && session.dualCameraEnabled) 86.dp else 44.dp),
                    )
                }

                // 前后置同框 PiP 可拖拽副取景窗（避让顶部画幅栏、长按 AE/AF 锁定标、底部快门/形态条与 R12 HUD 安全区，支持轻点互换与双击切形）
                if (isDualActive && !dualShape.isSplit && session.hasCameraPermission && session.cameraAvailable) {
                    val pipSafeMarginsDp = DualCameraOpticalBezelContract.resolvePipSafeMarginsDp(
                        isProMode = isProInteractive,
                        isAeAfLocked = isProInteractive && session.opticalAeAfLockState.isLocked,
                    )
                    val safeTopPx = with(localDensity) { pipSafeMarginsDp.topDp.dp.toPx() }
                    val safeBottomPx = with(localDensity) { pipSafeMarginsDp.bottomDp.dp.toPx() }
                    val safeSidePx = with(localDensity) { pipSafeMarginsDp.sideDp.dp.toPx() }
                    DualSecondaryPipWindow(
                        shape = dualShape,
                        anchor = session.dualPipAnchor,
                        captureMode = session.dualCaptureMode,
                        fallbackBitmap = session.lastSecondaryPreviewBitmap ?: liveMirrorRefBitmap,
                        isCapturingStageTwo = session.isCapturingDualStageTwo,
                        swapGeneration = session.dualSwapGeneration,
                        filmRenderEffectProvider = {
                            if (proExpandAnim.value >= 0.5f) {
                                cachedFilmPreviewEffects[session.currentStyle]
                            } else {
                                null
                            }
                        },
                        gyroTiltXProvider = tiltXProvider,
                        gyroTiltYProvider = tiltYProvider,
                        renderTier = renderTier,
                        showSyncLabel = isProInteractive,
                        containerWidthPx = vfContainerWidthPx,
                        containerHeightPx = vfContainerHeightPx,
                        safeTopPx = safeTopPx,
                        safeBottomPx = safeBottomPx,
                        safeSidePx = safeSidePx,
                        tactile = tactile,
                        onSecondaryPreviewReady = { secondaryPreviewViewRef = it },
                        onSwapPrimarySecondary = { session.swapDualPrimarySecondary() },
                        onCycleLayoutShape = {
                            val nextShape = session.cycleDualLayoutShape()
                            onCameraPreferenceChanged?.invoke { prefs ->
                                CameraPreferenceContract.sanitizeCameraPreferences(
                                    prefs.copy(dualCameraLayoutName = nextShape.name),
                                )
                            }
                        },
                        onAnchorCommitted = { anchor ->
                            session.updateDualPipAnchor(anchor)
                            onCameraPreferenceChanged?.invoke { prefs ->
                                CameraPreferenceContract.sanitizeCameraPreferences(
                                    prefs.copy(dualPipCornerName = anchor.name),
                                )
                            }
                        },
                        onPipBoundsInRootChanged = { pipBoundsInRoot = it },
                        aspectRatio = if (isProInteractive) session.proAspectRatio else session.picoAspectRatio,
                    )
                } else if (pipBoundsInRoot != Rect.Zero) {
                    pipBoundsInRoot = Rect.Zero
                }

                // 取景器左上角 Pro 专属实时 35mm 光学焦段微标 + 极克制构图线单键切换微标 + 画幅比例切换钮（仅 Pro 形态可见，Pico 严格不显示）
                if (isProInteractive && proExpandAnim.value > 0.45f) {
                    val focalLabel = session.opticalFocalLengthLabel()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(top = 4.dp, start = 10.dp)
                            .graphicsLayer {
                                val enterP = DualFormMorphChoreography.proControlStaggeredProgress(proExpandAnim.value, 0.10f)
                                val s = 0.84f + 0.16f * enterP
                                scaleX = s
                                scaleY = s
                                translationY = (1f - enterP) * -8.dp.toPx()
                            },
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF06070A).copy(alpha = 0.72f))
                                .border(0.6.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = focalLabel,
                                color = ProPalette.TopIconLight,
                                fontFamily = LifeFonts.TechMono,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.sp,
                                letterSpacing = 0.5.sp,
                                style = TextStyle(
                                    fontFeatureSettings = "tnum",
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        ProGridModeToggleButton(
                            mode = session.viewfinderGridMode,
                            interactive = isProInteractive,
                            tactile = tactile,
                            onCycleMode = {
                                val nextMode = session.cycleViewfinderGridMode()
                                val gridEnabled = nextMode != ViewfinderGridMode.OFF
                                onCameraPreferenceChanged?.invoke { prefs ->
                                    CameraPreferenceContract.sanitizeCameraPreferences(
                                        prefs.copy(proCompositionGridEnabled = gridEnabled),
                                    )
                                }
                            },
                        )
                        ProAspectRatioToggleButton(
                            aspectRatio = session.proAspectRatio,
                            interactive = isProInteractive,
                            tactile = tactile,
                            onCycleRatio = {
                                val nextRatio = session.cycleProAspectRatio()
                                onCameraPreferenceChanged?.invoke { prefs ->
                                    CameraPreferenceContract.sanitizeCameraPreferences(
                                        prefs.copy(proAspectRatioId = nextRatio.id),
                                    )
                                }
                            },
                        )
                    }
                }

                // Pro 专业模式取景器右上角机械双矩形叠窗开关按键（Pico 模式已迁至顶部状态栏安全区，杜绝裁切）
                if (session.hasCameraPermission && session.cameraAvailable && isProInteractive) {
                    DualViewfinderToggleButton(
                        enabled = session.dualCameraEnabled,
                        compact = false,
                        interactive = isProInteractive,
                        tactile = tactile,
                        onToggle = { session.toggleDualCamera() },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 10.dp, end = 10.dp),
                    )
                }

                // 双摄激活时在 Pro 取景器底部安全区滑出 5 形态暗黑磨砂黑曜石胶囊条（零设置页、零 fadeIn/fadeOut）
                if (isProInteractive) {
                    DualLayoutShapeCapsuleBar(
                        visible = session.dualCameraEnabled,
                        selectedShape = session.dualLayoutShape,
                        tactile = tactile,
                        onSelectShape = { shape ->
                            session.updateDualLayoutShape(shape)
                            onCameraPreferenceChanged?.invoke { prefs ->
                                CameraPreferenceContract.sanitizeCameraPreferences(
                                    prefs.copy(dualCameraLayoutName = shape.name),
                                )
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 44.dp),
                    )
                }

                // 右侧竖向瞬态 EV 刻度尺（琥珀曝光滚轮活跃时弹显）
                if (exposureScrollActive || evHudAnim.value > 0.01f) {
                    ProVerticalEvRulerHud(
                        exposureIndex = session.exposureIndex,
                        exposureEv = session.exposureEv,
                        progressProvider = { evHudAnim.value },
                        exposureRange = session.exposureRange,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 10.dp),
                    )
                }

                // M 模式 3D 珊瑚红 24 齿手动对焦环（FocusGearRingShader 两段式 167ms 弹出 + ManualFocusOpticsContract 精密光学映射）
                if (isProInteractive && session.isManualMode) {
                    ProManualFocusGearOverlay(
                        visible = manualFocusRingVisible,
                        initialFocusNormalized = session.manualFocusNormalized,
                        tactile = tactile,
                        tiltX = tiltX,
                        tiltY = tiltY,
                        minFocusDiopters = session.manualFocusMinDiopters,
                        onFocusNormalizedChanged = { norm ->
                            session.updateManualFocus(norm, previewViewRef)
                        },
                        onFocusDragStateChanged = { dragging, delta ->
                            handleManualFocusDragStateChanged(dragging, delta)
                        },
                        onDismiss = { manualFocusRingVisible = false },
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                // Pro 取景框底部极细 1.5dp 光学景深微标尺（手动对焦旋动与 900ms 驻留期呈现，Pico 零侵入）
                if (isProInteractive && session.isManualMode && (manualFocusDragActive || manualFocusCapsuleAnim.value > 0.01f)) {
                    ProManualFocusDofRulerBar(
                        telemetry = session.currentManualFocusTelemetry(),
                        progressProvider = { manualFocusCapsuleAnim.value },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 18.dp)
                            .padding(bottom = 36.dp),
                    )
                }

                // Pro 胶片色系切换 1100ms 瞬态光学微印章（纯 graphicsLayer { alpha } 确定性缓动，由 proOverlayLayout 单源驱动保证四画幅零重叠）
                if (isProInteractive &&
                    proExpandAnim.value > 0.55f &&
                    filmStockToastState.isVisible &&
                    filmStockToastAlpha > 0.005f
                ) {
                    ProFilmStockOpticalStamp(
                        label = filmStockToastState.stockLabel,
                        alphaProvider = {
                            val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                            val curtainAlpha = shutterCurtainAlpha.value
                            filmStockToastAlpha *
                                CameraMotionTokens.segmentProgress(morphP, 0.55f, 1f) *
                                (if (curtainAlpha > 0.15f) 0f else 1f)
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = proOverlayLayout.filmStampBottomPaddingDp.dp),
                    )
                }

                // 底部 R12 等宽 JetBrainsMono 参数 HUD（0.52f -> 1.00f 上浮点亮）
                if (proExpandAnim.value > 0.40f || seatBottomHudAnim.value > 0.02f) {
                    ProViewfinderBottomHud(
                        exposureIndex = session.exposureIndex,
                        shutterSpeed = session.currentShutterSpeedLabel(),
                        iso = session.currentIsoLabel(),
                        kelvin = session.currentKelvinLabel(),
                        exposureActive = exposureScrollActive,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .graphicsLayer {
                                val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                                val enterP = DualFormMorphChoreography.proControlStaggeredProgress(morphP, 0.12f)
                                val p = if (isProInteractive) enterP * seatBottomHudAnim.value.coerceIn(0f, 1.1f) else enterP
                                translationY = (1f - p) * 20.dp.toPx()
                                alpha = p.coerceIn(0f, 1f)
                            }
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        ProPalette.CncWellDeep.copy(alpha = 0.82f),
                                    ),
                                ),
                            )
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    )
                }
                }
            }
        }

        // =========================================================================
        // 层 4（最顶实体层）：共享快门 180° 3D 翻转变形（Coin-Flip Hardware Morph，p ∈ [0.05, 0.85]）
        // 橘橙球面快门（Ø 77dp / 底座 90dp）沿中轴下移并放大至陶瓷白 `+` 快门（Ø 148dp），
        // 在 p ∈ [0.15, 0.75] 绕 X 轴翻转 0° → 180°，过 90° 无缝翻出背面陶瓷白 `+` 键帽落入 #050004 深凹基坑
        // =========================================================================
        val picoShutterCenterYPx = with(LocalDensity.current) { picoShutterCenterYDp.toPx() }
        val proShutterCenterYPx = with(LocalDensity.current) { proShutterCenterYDp.toPx() }
        val picoBaseScale = picoShutterDiameterDp / proShutterDiameterDp

        // 外层：定位与点击热区层（rotationX 恒为 0f，杜绝 Pro 形态 180° 翻转导致触控命中测试失效）
        val isPicoShutterPageActive by remember { derivedStateOf { picoPageAnim.value < 0.35f } }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .size(proShutterDiameterDp)
                .graphicsLayer {
                    val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                    val moveP = CameraMotionTokens.shutterMorphProgress(morphP)
                    val pageP = picoPageAnim.value.coerceIn(-0.10f, 1.10f)
                    val pageAlphaP = picoPageAnim.value.coerceIn(0f, 1f)

                    val centerY = CameraMotionTokens.lerp(picoShutterCenterYPx, proShutterCenterYPx, moveP)
                    translationX = -pageP * screenWPx * (1f - morphP)
                    translationY = centerY - size.height * 0.5f

                    val targetScale = CameraMotionTokens.lerp(picoBaseScale, 1f, moveP)
                    scaleX = targetScale
                    scaleY = targetScale
                    alpha = (1f - pageAlphaP * (1f - morphP)).coerceIn(0f, 1f)
                }
                .semantics(mergeDescendants = true) {
                    if (proExpandAnim.value < 0.5f &&
                        picoPageAnim.value >= DualFormBackAndLayoutContract.PICO_CAMERA_OFFSCREEN_THRESHOLD
                    ) {
                        @Suppress("DEPRECATION")
                        invisibleToUser()
                    }
                    role = Role.Button
                    val shutterSemantic = AppAccessibilityLabelSpec.cameraShutterSemantics(
                        isProMode = proExpandAnim.value >= 0.5f,
                        isCapturing = session.isCapturing,
                    )
                    contentDescription = AccessibilitySemanticsContract.buildCameraControlDescription(
                        controlName = if (proExpandAnim.value >= 0.5f) "专业相机快门" else "随身相机快门",
                        stateLabel = shutterSemantic.stateDescription.orEmpty(),
                    )
                    shutterSemantic.stateDescription?.let { stateDescription = it }
                    if (isProInteractive || isPicoInteractive) {
                        onClick(label = shutterSemantic.clickActionLabel ?: "拍照") {
                            val morphGuard = evaluateCurrentShutterMorphGuard()
                            if (morphGuard.canFireShutter && session.canAcceptShutterTap()) {
                                triggerCapture()
                                true
                            } else {
                                false
                            }
                        }
                    }
                }
                .pointerInput(isProInteractive, isPicoInteractive, isPicoShutterPageActive) {
                    val isPicoCameraActive = isPicoInteractive && isPicoShutterPageActive
                    if (!isProInteractive && !isPicoCameraActive) return@pointerInput
                    detectTapGestures(
                        onPress = {
                            val proPressLockSpec = ProMechanicalShutterAndDialContract.computeCeramicShutterPressSpec(
                                isPressed = true,
                                pressDurationMs = 0f,
                                isCapturing = session.isCapturing,
                                isThermalGuard = renderTier == CraftRenderTier.THERMAL_GUARD,
                            )
                            val pressMorphGuard = evaluateCurrentShutterMorphGuard()
                            if (proPressLockSpec.isCaptureLocked ||
                                !pressMorphGuard.canFireShutter ||
                                !session.canAcceptShutterTap()
                            ) {
                                tryAwaitRelease()
                                return@detectTapGestures
                            }
                            val inProNow = proExpandAnim.value >= 0.5f
                            val pressSpring = if (inProNow) {
                                CameraMotionTokens.ProShutterPressSpring
                            } else {
                                CameraMotionTokens.PicoShutterPressSpring
                            }
                            val reboundSpring = if (inProNow) {
                                CameraMotionTokens.ProShutterReboundSpring
                            } else {
                                CameraMotionTokens.PicoShutterReboundSpring
                            }
                            if (inProNow) {
                                // Pro 机械快门半按预压轻柔微触觉（严格零快门音，受热降级档位约束）
                                tactile.playProShutterHalfPress(renderTier)
                            } else {
                                // Pico 实体快门前段轻按微触觉（松手释放再触发完整快门声景与多段触觉）
                                tactile.haptic(HapticCue.TICK)
                            }
                            scope.launch { shutterPressAnim.animateTo(1f, pressSpring) }
                            val released = tryAwaitRelease()
                            scope.launch { shutterPressAnim.animateTo(0f, reboundSpring) }
                            val releaseMorphGuard = evaluateCurrentShutterMorphGuard()
                            if (released && releaseMorphGuard.canFireShutter && session.canAcceptShutterTap()) {
                                triggerCapture()
                            }
                        },
                    )
                },
        ) {
            // 内层：纯 3D 翻转视觉子层（承担 0° → 180° 绕 X 轴翻转与正反面显隐，不拦截触控命中）
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        cameraDistance = 14f * density
                        val morphP = proExpandAnim.value.coerceIn(0f, 1f)
                        rotationX = CameraMotionTokens.shutterFlipAngleDeg(morphP)
                    },
            ) {
                // 正面：Pico 橘橙球面快门（rotationX < 90° 可见）
                PicoOrangeShutterCap(
                    pressProgressProvider = { shutterPressAnim.value },
                    strobeIntensityProvider = { picoStrobeAnim.value },
                    baseRingScaleProvider = { 1f - CameraMotionTokens.segmentProgress(proExpandAnim.value, 0.05f, 0.45f) },
                    tiltX = tiltX,
                    tiltY = tiltY,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val isBack = CameraMotionTokens.isProShutterBackVisible(proExpandAnim.value)
                            alpha = if (isBack) 0f else 1f
                        },
                )

                // 背面：陶瓷白 `+` 实体快门（rotationX >= 90° 瞬间无缝翻出，实时联动右下琥珀滚轮暖橙 GI 反光与两段式物理按压）
                ProCeramicWhiteShutterCap(
                    pressProgressProvider = { shutterPressAnim.value },
                    amberGlowProvider = {
                        seatAmberGlowAnim.value * amberChassisGlowAnim.value * proExpandAnim.value.coerceIn(0f, 1f)
                    },
                    isCapturingProvider = { session.isCapturing },
                    renderTier = renderTier,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            rotationX = 180f
                            val isBack = CameraMotionTokens.isProShutterBackVisible(proExpandAnim.value)
                            alpha = if (isBack) 1f else 0f
                        },
                )
            }
        }
        }
        }
    }
}

private fun findHostActivity(context: Context): Activity? {
    var current: Context? = context
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

/**
 * 相机兜底卡编辑部校样三态枚举（纯 Kotlin，零 Android 依赖）：
 * - [DENIED]：首次或普通拒授相机权限；
 * - [PERMANENTLY_DENIED]：永久拒授相机权限，需跳转系统应用设置；
 * - [UNAVAILABLE]：已获授权但镜头暂不可用，引导从相册挑选。
 */
internal enum class CameraFallbackEditorialState {
    DENIED,
    PERMANENTLY_DENIED,
    UNAVAILABLE,
}

/**
 * 相机兜底卡（[SharedViewfinderFallback]）暗房暖黑曜石三段式编辑部校样纯 Kotlin 契约（零 Android 依赖）：
 * - 清零冷蓝灰暗夜孤岛，统一至暖黑曜石暗房外底 `#161310` 与卡面 `#1E1A16`；
 * - 所有主/次按钮及正文字色均严格满足 WCAG AA（`>= 4.5:1`）；
 * - 顶眉标启用 `TechMono` + `tnum` + `includeFontPadding = false`，极细刊物分隔线以纯 `Box` 绘制（零新增 Compose 画布）。
 */
internal object CameraFallbackEditorialSpec {
    const val OUTER_BACKGROUND_ARGB: Int = 0xFF161310.toInt()
    const val CARD_SURFACE_ARGB: Int = 0xFF1E1A16.toInt()
    const val CARD_CORNER_RADIUS_DP: Float = 16f
    const val MICRO_BEVEL_WIDTH_DP: Float = 0.6f

    const val CARD_BEVEL_TOP_ARGB: Int = 0xFFF3E9DC.toInt()
    const val CARD_BEVEL_TOP_ALPHA: Float = 0.22f
    const val CARD_BEVEL_BOTTOM_ARGB: Int = 0xFF0A0806.toInt()
    const val CARD_BEVEL_BOTTOM_ALPHA: Float = 0.56f

    const val EYEBROW_DENIED: String = "CAMERA ACCESS · REQUIRED"
    const val EYEBROW_PERMANENTLY_DENIED: String = "CAMERA ACCESS · SETTINGS"
    const val EYEBROW_UNAVAILABLE: String = "OPTICAL BAY · UNAVAILABLE"

    const val EYEBROW_COLOR_ARGB: Int = 0xFFCBBBA4.toInt()
    const val EYEBROW_FONT_SIZE_SP: Float = 9f
    const val EYEBROW_LETTER_SPACING_SP: Float = 1.8f
    const val EYEBROW_FONT_FEATURE_SETTINGS: String = "tnum"
    const val EYEBROW_MAX_LINES: Int = 1

    const val DIVIDER_WIDTH_DP: Float = 28f
    const val DIVIDER_HEIGHT_DP: Float = 0.5f
    const val DIVIDER_VERTICAL_GAP_DP: Float = 8f
    const val DIVIDER_COLOR_ARGB: Int = 0xFFDFD0BC.toInt()
    const val DIVIDER_ALPHA: Float = 0.18f

    const val TITLE_COLOR_ARGB: Int = 0xFFF5ECE0.toInt()
    const val TITLE_FONT_SIZE_SP: Float = 14.5f
    const val TITLE_LETTER_SPACING_SP: Float = 0.6f
    const val TITLE_MAX_LINES: Int = 2

    const val BODY_COLOR_ARGB: Int = 0xFFC4B5A2.toInt()
    const val BODY_FONT_SIZE_SP: Float = 11.5f
    const val BODY_LINE_HEIGHT_SP: Float = 17f
    const val BODY_MAX_LINES: Int = 3

    const val PRIMARY_CTA_BG_ARGB: Int = 0xFFF5ECE0.toInt()
    const val PRIMARY_CTA_TEXT_ARGB: Int = 0xFF1C1612.toInt()
    const val PRIMARY_CTA_BEVEL_TOP_ARGB: Int = 0xFFFFFFFF.toInt()
    const val PRIMARY_CTA_BEVEL_TOP_ALPHA: Float = 0.68f
    const val PRIMARY_CTA_BEVEL_BOTTOM_ARGB: Int = 0xFF1C1612.toInt()
    const val PRIMARY_CTA_BEVEL_BOTTOM_ALPHA: Float = 0.24f
    const val PRIMARY_CTA_FONT_SIZE_SP: Float = 11.5f
    const val PRIMARY_CTA_LETTER_SPACING_SP: Float = 0.2f

    const val SECONDARY_CTA_BG_ARGB: Int = 0xFF26201B.toInt()
    const val SECONDARY_CTA_TEXT_ARGB: Int = 0xFFE7DCD0.toInt()
    const val SECONDARY_CTA_BEVEL_TOP_ARGB: Int = 0xFFF3E9DC.toInt()
    const val SECONDARY_CTA_BEVEL_TOP_ALPHA: Float = 0.24f
    const val SECONDARY_CTA_BEVEL_BOTTOM_ARGB: Int = 0xFF0A0806.toInt()
    const val SECONDARY_CTA_BEVEL_BOTTOM_ALPHA: Float = 0.56f
    const val SECONDARY_CTA_FONT_SIZE_SP: Float = 10.5f

    const val INCLUDE_FONT_PADDING: Boolean = false
    const val BUTTON_MAX_LINES: Int = 1
    const val BUTTON_SOFT_WRAP: Boolean = false
    const val MIN_WCAG_AA_CONTRAST_RATIO: Double = 4.5

    fun resolveState(permissionUiState: PermissionUiState): CameraFallbackEditorialState = when (permissionUiState) {
        PermissionUiState.GRANTED -> CameraFallbackEditorialState.UNAVAILABLE
        PermissionUiState.PERMANENTLY_DENIED -> CameraFallbackEditorialState.PERMANENTLY_DENIED
        PermissionUiState.RATIONALE_NEEDED,
        PermissionUiState.PARTIAL_VISUAL,
        -> CameraFallbackEditorialState.DENIED
    }

    fun eyebrowFor(state: CameraFallbackEditorialState): String = when (state) {
        CameraFallbackEditorialState.UNAVAILABLE -> EYEBROW_UNAVAILABLE
        CameraFallbackEditorialState.PERMANENTLY_DENIED -> EYEBROW_PERMANENTLY_DENIED
        CameraFallbackEditorialState.DENIED -> EYEBROW_DENIED
    }

    fun eyebrowFor(permissionUiState: PermissionUiState): String =
        eyebrowFor(resolveState(permissionUiState))
}

/**
 * 相机权限拒授/永久拒授或镜头暂不可用时的暗房暖黑曜石三段式编辑部校样兜底卡：
 * - 暖黑曜石外底 `#161310` + 卡面 `#1E1A16` + `0.6.dp` 垂直线性渐变微倒角，零新增 Compose 画布，零 `fadeIn`/`fadeOut`/`Crossfade`；
 * - 仅在未获相机权限或无可用镜头无法预览时出现，正常取景态绝对零侵入（严守 Pico 零提示文字红线）。
 */
@Composable
internal fun SharedViewfinderFallbackForTest(
    permissionUiState: PermissionUiState,
    onRequestPermission: () -> Unit = {},
    onOpenAppSettings: () -> Unit = {},
    onOpenGallery: () -> Unit = {},
    onEyebrowTextLayout: ((TextLayoutResult) -> Unit)? = null,
    onTitleTextLayout: ((TextLayoutResult) -> Unit)? = null,
    onBodyTextLayout: ((TextLayoutResult) -> Unit)? = null,
    onPrimaryCtaTextLayout: ((TextLayoutResult) -> Unit)? = null,
    onSecondaryCtaTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    SharedViewfinderFallback(
        permissionUiState = permissionUiState,
        onRequestPermission = onRequestPermission,
        onOpenAppSettings = onOpenAppSettings,
        onOpenGallery = onOpenGallery,
        onEyebrowTextLayout = onEyebrowTextLayout,
        onTitleTextLayout = onTitleTextLayout,
        onBodyTextLayout = onBodyTextLayout,
        onPrimaryCtaTextLayout = onPrimaryCtaTextLayout,
        onSecondaryCtaTextLayout = onSecondaryCtaTextLayout,
    )
}

@Composable
private fun SharedViewfinderFallback(
    permissionUiState: PermissionUiState,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenGallery: () -> Unit,
    onEyebrowTextLayout: ((TextLayoutResult) -> Unit)? = null,
    onTitleTextLayout: ((TextLayoutResult) -> Unit)? = null,
    onBodyTextLayout: ((TextLayoutResult) -> Unit)? = null,
    onPrimaryCtaTextLayout: ((TextLayoutResult) -> Unit)? = null,
    onSecondaryCtaTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    val editorialState = CameraFallbackEditorialSpec.resolveState(permissionUiState)
    val isPermanentlyDenied = editorialState == CameraFallbackEditorialState.PERMANENTLY_DENIED
    val isCameraUnavailable = editorialState == CameraFallbackEditorialState.UNAVAILABLE
    val cardShape = RoundedCornerShape(CameraFallbackEditorialSpec.CARD_CORNER_RADIUS_DP.dp)
    val pillShape = RoundedCornerShape(999.dp)
    val copy = DualCameraResilienceContract.PermissionRecoveryCopy

    val cardMicroBevel = Brush.verticalGradient(
        colors = listOf(
            Color(CameraFallbackEditorialSpec.CARD_BEVEL_TOP_ARGB)
                .copy(alpha = CameraFallbackEditorialSpec.CARD_BEVEL_TOP_ALPHA),
            Color(CameraFallbackEditorialSpec.CARD_BEVEL_BOTTOM_ARGB)
                .copy(alpha = CameraFallbackEditorialSpec.CARD_BEVEL_BOTTOM_ALPHA),
        ),
    )
    val primaryCtaMicroBevel = Brush.verticalGradient(
        colors = listOf(
            Color(CameraFallbackEditorialSpec.PRIMARY_CTA_BEVEL_TOP_ARGB)
                .copy(alpha = CameraFallbackEditorialSpec.PRIMARY_CTA_BEVEL_TOP_ALPHA),
            Color(CameraFallbackEditorialSpec.PRIMARY_CTA_BEVEL_BOTTOM_ARGB)
                .copy(alpha = CameraFallbackEditorialSpec.PRIMARY_CTA_BEVEL_BOTTOM_ALPHA),
        ),
    )
    val secondaryCtaMicroBevel = Brush.verticalGradient(
        colors = listOf(
            Color(CameraFallbackEditorialSpec.SECONDARY_CTA_BEVEL_TOP_ARGB)
                .copy(alpha = CameraFallbackEditorialSpec.SECONDARY_CTA_BEVEL_TOP_ALPHA),
            Color(CameraFallbackEditorialSpec.SECONDARY_CTA_BEVEL_BOTTOM_ARGB)
                .copy(alpha = CameraFallbackEditorialSpec.SECONDARY_CTA_BEVEL_BOTTOM_ALPHA),
        ),
    )

    val eyebrow = CameraFallbackEditorialSpec.eyebrowFor(editorialState)
    val title = when (editorialState) {
        CameraFallbackEditorialState.UNAVAILABLE -> copy.CAMERA_UNAVAILABLE_TITLE
        CameraFallbackEditorialState.PERMANENTLY_DENIED -> copy.CAMERA_PERMANENTLY_DENIED_TITLE
        CameraFallbackEditorialState.DENIED -> copy.CAMERA_RATIONALE_TITLE
    }
    val body = when (editorialState) {
        CameraFallbackEditorialState.UNAVAILABLE -> copy.CAMERA_UNAVAILABLE_BODY
        CameraFallbackEditorialState.PERMANENTLY_DENIED -> copy.CAMERA_PERMANENTLY_DENIED_BODY
        CameraFallbackEditorialState.DENIED -> copy.CAMERA_RATIONALE_BODY
    }
    val primaryCta = when (editorialState) {
        CameraFallbackEditorialState.UNAVAILABLE -> copy.CAMERA_FALLBACK_GALLERY_CTA
        CameraFallbackEditorialState.PERMANENTLY_DENIED -> copy.CAMERA_PERMANENTLY_DENIED_CTA
        CameraFallbackEditorialState.DENIED -> copy.CAMERA_RATIONALE_CTA
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color(CameraFallbackEditorialSpec.OUTER_BACKGROUND_ARGB))
            .padding(12.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(Color(CameraFallbackEditorialSpec.CARD_SURFACE_ARGB))
                .border(CameraFallbackEditorialSpec.MICRO_BEVEL_WIDTH_DP.dp, cardMicroBevel, cardShape)
                .padding(horizontal = 16.dp, vertical = 18.dp),
        ) {
            Text(
                text = eyebrow,
                color = Color(CameraFallbackEditorialSpec.EYEBROW_COLOR_ARGB),
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.Medium,
                fontSize = CameraFallbackEditorialSpec.EYEBROW_FONT_SIZE_SP.sp,
                letterSpacing = CameraFallbackEditorialSpec.EYEBROW_LETTER_SPACING_SP.sp,
                textAlign = TextAlign.Center,
                maxLines = CameraFallbackEditorialSpec.EYEBROW_MAX_LINES,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFeatureSettings = CameraFallbackEditorialSpec.EYEBROW_FONT_FEATURE_SETTINGS,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                onTextLayout = { result -> onEyebrowTextLayout?.invoke(result) },
            )
            Spacer(modifier = Modifier.height(CameraFallbackEditorialSpec.DIVIDER_VERTICAL_GAP_DP.dp))
            Box(
                modifier = Modifier
                    .width(CameraFallbackEditorialSpec.DIVIDER_WIDTH_DP.dp)
                    .height(CameraFallbackEditorialSpec.DIVIDER_HEIGHT_DP.dp)
                    .background(
                        Color(CameraFallbackEditorialSpec.DIVIDER_COLOR_ARGB)
                            .copy(alpha = CameraFallbackEditorialSpec.DIVIDER_ALPHA),
                    ),
            )
            Spacer(modifier = Modifier.height(CameraFallbackEditorialSpec.DIVIDER_VERTICAL_GAP_DP.dp))
            Text(
                text = title,
                color = Color(CameraFallbackEditorialSpec.TITLE_COLOR_ARGB),
                fontFamily = LifeFonts.DisplaySerif,
                fontWeight = FontWeight.Normal,
                fontSize = CameraFallbackEditorialSpec.TITLE_FONT_SIZE_SP.sp,
                letterSpacing = CameraFallbackEditorialSpec.TITLE_LETTER_SPACING_SP.sp,
                textAlign = TextAlign.Center,
                maxLines = CameraFallbackEditorialSpec.TITLE_MAX_LINES,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                onTextLayout = { result -> onTitleTextLayout?.invoke(result) },
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = body,
                color = Color(CameraFallbackEditorialSpec.BODY_COLOR_ARGB),
                fontWeight = FontWeight.Normal,
                fontSize = CameraFallbackEditorialSpec.BODY_FONT_SIZE_SP.sp,
                lineHeight = CameraFallbackEditorialSpec.BODY_LINE_HEIGHT_SP.sp,
                textAlign = TextAlign.Center,
                maxLines = CameraFallbackEditorialSpec.BODY_MAX_LINES,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                onTextLayout = { result -> onBodyTextLayout?.invoke(result) },
            )
            Spacer(modifier = Modifier.height(14.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(pillShape)
                    .background(Color(CameraFallbackEditorialSpec.PRIMARY_CTA_BG_ARGB))
                    .border(CameraFallbackEditorialSpec.MICRO_BEVEL_WIDTH_DP.dp, primaryCtaMicroBevel, pillShape)
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        contentDescription = primaryCta
                        onClick(label = primaryCta) {
                            when {
                                isCameraUnavailable -> onOpenGallery()
                                isPermanentlyDenied -> onOpenAppSettings()
                                else -> onRequestPermission()
                            }
                            true
                        }
                    }
                    .pointerInput(permissionUiState) {
                        detectTapGestures {
                            when {
                                isCameraUnavailable -> onOpenGallery()
                                isPermanentlyDenied -> onOpenAppSettings()
                                else -> onRequestPermission()
                            }
                        }
                    }
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            ) {
                Text(
                    text = primaryCta,
                    color = Color(CameraFallbackEditorialSpec.PRIMARY_CTA_TEXT_ARGB),
                    fontSize = CameraFallbackEditorialSpec.PRIMARY_CTA_FONT_SIZE_SP.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = CameraFallbackEditorialSpec.PRIMARY_CTA_LETTER_SPACING_SP.sp,
                    maxLines = CameraFallbackEditorialSpec.BUTTON_MAX_LINES,
                    softWrap = CameraFallbackEditorialSpec.BUTTON_SOFT_WRAP,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                    onTextLayout = { result -> onPrimaryCtaTextLayout?.invoke(result) },
                )
            }
            if (!isCameraUnavailable) {
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(pillShape)
                        .background(Color(CameraFallbackEditorialSpec.SECONDARY_CTA_BG_ARGB))
                        .border(CameraFallbackEditorialSpec.MICRO_BEVEL_WIDTH_DP.dp, secondaryCtaMicroBevel, pillShape)
                        .semantics(mergeDescendants = true) {
                            role = Role.Button
                            contentDescription = copy.CAMERA_FALLBACK_GALLERY_CTA
                            onClick(label = copy.CAMERA_FALLBACK_GALLERY_CTA) {
                                onOpenGallery()
                                true
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures { onOpenGallery() }
                        }
                        .padding(horizontal = 16.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = copy.CAMERA_FALLBACK_GALLERY_CTA,
                        color = Color(CameraFallbackEditorialSpec.SECONDARY_CTA_TEXT_ARGB),
                        fontSize = CameraFallbackEditorialSpec.SECONDARY_CTA_FONT_SIZE_SP.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = CameraFallbackEditorialSpec.BUTTON_MAX_LINES,
                        softWrap = CameraFallbackEditorialSpec.BUTTON_SOFT_WRAP,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                        onTextLayout = { result -> onSecondaryCtaTextLayout?.invoke(result) },
                    )
                }
            }
        }
    }
}

/**
 * 半屏朱红 Pico Cam ↔ 全屏专业相机一体连贯变形纯函数编排契约（支持 JVM 单测校验各阶段单调性与错峰边界）：
 * - 整体外壳（`0.00f -> 1.00f`）：单块连续圆角机身高度、圆角半径与底色（朱红 → 黑曜石）统一插值，彻底消除中段腰斩黑带；
 * - Pico 专属控件退场（`0.00f -> 0.35f`）：平滑微缩收拢并淡出，`>= 0.35f` 彻底退净；
 * - 单一活体取景器变形（`0.15f -> 0.85f`）：由 1:1 居中窗口平滑延展落位至 3:4 专业取景框，全程零黑帧；
 * - 专业机身 CNC 控件进场（`0.40f -> 1.00f`）：`<= 0.40f` 严格隐身，与 Pico 控件形成 `[0.35f, 0.40f]` 干净错峰交接。
 */
internal object DualFormMorphChoreography {
    const val PICO_CONTROLS_EXIT_START = 0.00f
    const val PICO_CONTROLS_EXIT_END = 0.35f

    const val VIEWFINDER_MORPH_START = 0.15f
    const val VIEWFINDER_MORPH_END = 0.85f

    const val PRO_CONTROLS_ENTER_START = 0.40f
    const val PRO_CONTROLS_ENTER_END = 1.00f

    const val CHASSIS_COLOR_BLEND_START = 0.08f
    const val CHASSIS_COLOR_BLEND_END = 0.78f

    fun smoothstep(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    fun chassisExpandProgress(morphP: Float): Float = smoothstep(morphP)

    fun chassisColorBlendProgress(morphP: Float): Float =
        smoothstep(
            CameraMotionTokens.segmentProgress(
                morphP,
                CHASSIS_COLOR_BLEND_START,
                CHASSIS_COLOR_BLEND_END,
            ),
        )

    fun chassisHeightPx(picoBodyHeightPx: Float, screenHeightPx: Float, morphP: Float): Float =
        CameraMotionTokens.lerp(picoBodyHeightPx, screenHeightPx, chassisExpandProgress(morphP))

    fun chassisBottomCornerDp(morphP: Float): Float =
        CameraMotionTokens.lerp(28f, 0f, chassisExpandProgress(morphP))

    fun picoControlsExitProgress(morphP: Float): Float =
        smoothstep(
            CameraMotionTokens.segmentProgress(
                morphP,
                PICO_CONTROLS_EXIT_START,
                PICO_CONTROLS_EXIT_END,
            ),
        )

    fun picoControlsAlpha(morphP: Float): Float =
        (1f - picoControlsExitProgress(morphP)).coerceIn(0f, 1f)

    fun picoControlsScale(morphP: Float): Float =
        CameraMotionTokens.lerp(1f, 0.82f, picoControlsExitProgress(morphP))

    fun viewfinderMorphProgress(morphP: Float): Float =
        smoothstep(
            CameraMotionTokens.segmentProgress(
                morphP,
                VIEWFINDER_MORPH_START,
                VIEWFINDER_MORPH_END,
            ),
        )

    fun proControlsEnterProgress(morphP: Float): Float =
        smoothstep(
            CameraMotionTokens.segmentProgress(
                morphP,
                PRO_CONTROLS_ENTER_START,
                PRO_CONTROLS_ENTER_END,
            ),
        )

    fun proControlStaggeredProgress(morphP: Float, staggerOffset: Float = 0f): Float {
        val start = (PRO_CONTROLS_ENTER_START + staggerOffset.coerceIn(0f, 0.18f))
            .coerceAtMost(PRO_CONTROLS_ENTER_END - 0.05f)
        return smoothstep(CameraMotionTokens.segmentProgress(morphP, start, PRO_CONTROLS_ENTER_END))
    }
}

/**
 * 迷你卡片机 Pico Cam 收起态零探头与第一像素 1:1 零空隙下拉涌出契约（支持 JVM 单测校验）：
 * - 当 `revealProgress <= 0.002f` 且 `proExpandProgress <= 0.002f` 且未处于下拉手势中时，彻底隐藏机身并叠加 `statusBar + 48dp` 安全余量，保证 0px 红边探头；
 * - 一旦 `revealProgress > 0.002f` 进入下拉过程，位移立即切换为 `-(1f - openP) * picoBodyHeightPx * (1f - morphP)`，
 *   让朱红机身的圆角底缘在屏幕 `y = 0` 第一像素立即出现并 1:1 跟随手指下移，彻底消除下拉死区；
 * - 同时提供 `computeGalleryFollowOffsetYPx`，令星空展厅内容以 `openP * picoBodyHeightPx * (1f - morphP)` 与相机底缘严丝合缝同步下移（零割裂空隙）。
 */
internal object DualFormCollapsedContract {
    const val COLLAPSED_HIDE_THRESHOLD: Float = 0.002f
    const val COLLAPSED_SAFETY_MARGIN_DP: Float = 48f

    fun shouldHideCollapsedHost(
        revealProgress: Float,
        proExpandProgress: Float,
        isPullingDown: Boolean,
    ): Boolean = !isPullingDown &&
        revealProgress <= COLLAPSED_HIDE_THRESHOLD &&
        proExpandProgress <= COLLAPSED_HIDE_THRESHOLD

    fun computeCollapsedSafeTranslationYPx(
        revealProgress: Float,
        proExpandProgress: Float,
        picoBodyHeightPx: Float,
        statusBarHeightPx: Float,
        safetyMarginPx: Float,
    ): Float {
        val openP = revealProgress.coerceIn(0f, 1.04f)
        val morphP = proExpandProgress.coerceIn(0f, 1f)
        val safeBodyH = picoBodyHeightPx.coerceAtLeast(0f)
        if (openP <= COLLAPSED_HIDE_THRESHOLD && morphP <= COLLAPSED_HIDE_THRESHOLD) {
            val safeHiddenDistancePx = safeBodyH +
                statusBarHeightPx.coerceAtLeast(0f) +
                safetyMarginPx.coerceAtLeast(0f)
            return safeHiddenDistancePx
        }
        return (1f - openP) * safeBodyH * (1f - morphP)
    }

    fun computeGalleryFollowOffsetYPx(
        revealProgress: Float,
        proExpandProgress: Float,
        picoBodyHeightPx: Float,
    ): Float {
        val openP = revealProgress.coerceIn(0f, 1.04f)
        if (openP <= COLLAPSED_HIDE_THRESHOLD) return 0f
        val morphP = proExpandProgress.coerceIn(0f, 1f)
        return -openP * picoBodyHeightPx.coerceAtLeast(0f) * 0.38f * (1f - morphP)
    }
}

/**
 * 两段式连续上滑切专业相机手势契约（零「专业模式」按钮、零提示文字，顶部仅保留极简金属拉手）：
 * - 第一段：在主照片墙底部上滑，展开底部半屏朱红 Pico Cam；
 * - 第二段：在底部半屏 Pico Cam 全屏任意区域继续上滑（或从主照片墙一口气深拉）超过 `STAGE2_PRO_THRESHOLD_DP = 80dp`（或轻快向上甩滑 `velocityY < -750f`）：
 *   - 整块机身高度与顶部金属拉手 1:1 弹性跟手反馈，并触发 `HapticCue.TICK`；
 *   - 松手后丝滑一体变形进入全屏 `(Not Boring) Camera` 专业模式。
 */
internal object TwoStagePullDownContract {
    const val STAGE2_PRO_THRESHOLD_DP: Float = 80f
    const val STAGE2_FULL_DRAG_RANGE_DP: Float = 240f
    const val STAGE2_FLICK_VELOCITY_THRESHOLD_PX: Float = 750f
    const val SHOW_PULL_HINT_TEXT: Boolean = false

    fun hasReachedProThreshold(extraPullDp: Float): Boolean =
        extraPullDp >= STAGE2_PRO_THRESHOLD_DP

    fun computeThresholdRatio(extraPullDp: Float): Float =
        (extraPullDp.coerceAtLeast(0f) / STAGE2_PRO_THRESHOLD_DP).coerceIn(0f, 1f)

    fun didCrossProThreshold(prevPullDp: Float, currentPullDp: Float): Boolean =
        (prevPullDp < STAGE2_PRO_THRESHOLD_DP && currentPullDp >= STAGE2_PRO_THRESHOLD_DP) ||
            (prevPullDp >= STAGE2_PRO_THRESHOLD_DP && currentPullDp < STAGE2_PRO_THRESHOLD_DP)

    /**
     * 将第二段上拉距离（dp）单调映射至 `proExpandAnim`（0f..1f）：
     * - 拉满阈值 `80dp` 时约推进至 `0.333f`，让朱红顶沿产生明显弹性延展；
     * - 继续上拉至 `240dp` 可一路平滑推满至 `1.0f`。
     */
    fun computeProProgressFromPullDp(extraPullDp: Float): Float =
        (extraPullDp.coerceAtLeast(0f) / STAGE2_FULL_DRAG_RANGE_DP).coerceIn(0f, 1f)

    fun shouldExpandToPro(extraPullDp: Float, currentProProgress: Float, velocityY: Float): Boolean =
        hasReachedProThreshold(extraPullDp) ||
            currentProProgress >= 0.33f ||
            velocityY < -STAGE2_FLICK_VELOCITY_THRESHOLD_PX
}

/**
 * 底部锚定 Pico Cam 全屏级下滑收回手势热区与松手决策契约（支持 JVM 单测校验）：
 * - 收回手势热区覆盖整个屏幕高度（与底部上滑唤出完全一样大），机身任意区域与上方暗幕区下滑均同等响应。
 */
internal object PicoDismissGestureContract {
    const val DISMISS_FLICK_VELOCITY_Y_PX: Float = 420f
    const val DISMISS_PROGRESS_THRESHOLD: Float = 0.78f
    const val DISMISS_CANCEL_DOWN_VELOCITY_Y_PX: Float = -280f

    fun isPointInDismissHotzone(touchY: Float, screenHeightPx: Float): Boolean =
        screenHeightPx > 0f && touchY in 0f..screenHeightPx

    fun shouldDismissPico(currentOpenProgress: Float, velocityYPxPerSec: Float): Boolean =
        velocityYPxPerSec > DISMISS_FLICK_VELOCITY_Y_PX ||
            (velocityYPxPerSec > DISMISS_CANCEL_DOWN_VELOCITY_Y_PX && currentOpenProgress <= DISMISS_PROGRESS_THRESHOLD)
}

/**
 * 全屏 `(Not Boring) Camera` 下拉关闭返回决策契约（支持 JVM 单测校验）：
 * - 在 `(Not Boring) Camera` 顶部拉手条或取景框非滚轮区域执行有效向下拖拽/快速下甩时，
 *   一步到位直接归约返回首页微水泥展墙（`CLOSE_TO_GALLERY`），不再停留在 `Pico Cam`；
 * - 轻微误触松手平滑回弹保持全屏专业相机（`STAY_PRO`）。
 */
internal enum class ProReturnAction {
    STAY_PRO,
    COLLAPSE_TO_PICO,
    CLOSE_TO_GALLERY,
}

internal object ProReturnGestureContract {
    const val PRO_COLLAPSE_DRAG_RATIO: Float = 0.34f
    const val DIRECT_HOME_PULL_RATIO: Float = 0.18f
    const val DIRECT_HOME_FLICK_VELOCITY_PX: Float = 360f
    const val COLLAPSE_TO_PICO_VELOCITY_PX: Float = 360f
    const val COLLAPSE_TO_PICO_PRO_THRESHOLD: Float = 0.78f

    fun resolveTopPullReturnAction(
        totalPullDownYPx: Float,
        velocityYPxPerSec: Float,
        currentProProgress: Float,
        screenHeightPx: Float,
    ): ProReturnAction {
        val safeH = screenHeightPx.coerceAtLeast(1f)
        return when {
            velocityYPxPerSec > DIRECT_HOME_FLICK_VELOCITY_PX ||
                totalPullDownYPx > safeH * DIRECT_HOME_PULL_RATIO ||
                currentProProgress <= COLLAPSE_TO_PICO_PRO_THRESHOLD -> ProReturnAction.CLOSE_TO_GALLERY
            else -> ProReturnAction.STAY_PRO
        }
    }
}

/**
 * Pico Cam 方向锁定手势仲裁通道。
 */
internal enum class PicoGestureAxis {
    UNDECIDED,
    HORIZONTAL_PICO_PAGER,
    VERTICAL_EXPAND_TO_PRO,
    VERTICAL_DISMISS_PICO,
    PASS_THROUGH,
}

/**
 * R105 双形态相机手势方向锁定、专业相机下拉收起与双指硬件变焦纯 Kotlin 契约（零 Android / Compose 依赖，支持 JVM 单元测试）：
 * 1. [resolvePicoGestureAxis]：严格方向锁定——`|dx| > |dy| * 1.25f` 且超 `touchSlop` 时 100% 路由至 Pico 水平翻页，
 *    仅当 `-dy > |dx| * 1.35f` 时才驱动 `proExpandAnim` 展开专业相机；
 * 2. [shouldLockProPullDown] / [resolveProPullDownReleaseAction]：全屏专业相机顶部及取景区明显向下拖拽
 *    （`dy > |dx| * 1.35f` 且未在拨盘/滚轮操作中）顺滑跟手下拉，松手中幅收起至 Pico、大幅或快甩回首页；
 * 3. [computePinchZoomRatio]：双指捏合仅更新硬件光学变焦倍率，绝不折叠或修改 `proExpandAnim`。
 */
internal object DualFormGestureRoutingContract {
    const val HORIZONTAL_LOCK_RATIO: Float = 1.25f
    const val VERTICAL_LOCK_RATIO: Float = 1.35f
    const val PRO_COLLAPSE_TO_PICO_MIN_RATIO: Float = 0.12f
    const val PRO_COLLAPSE_TO_PICO_MIN_PX: Float = 260f
    const val PINCH_DEADZONE: Float = 0.002f

    fun resolvePicoGestureAxis(
        totalDx: Float,
        totalDy: Float,
        touchSlopPx: Float,
        startedAboveChassis: Boolean,
        isOnAlbumPage: Boolean,
        startProExpand: Float,
        isCapturing: Boolean,
    ): PicoGestureAxis {
        if (isCapturing || !totalDx.isFinite() || !totalDy.isFinite()) {
            return PicoGestureAxis.PASS_THROUGH
        }
        val slop = if (touchSlopPx.isFinite() && touchSlopPx > 0f) touchSlopPx else 16f
        val absDx = abs(totalDx)
        val absDy = abs(totalDy)

        // 1. 水平方向优先锁定：机身内 |dx| > |dy| * 1.25f → 100% 路由至 Pico 相机 ↔ 内嵌相册翻页，彻底屏蔽垂直展开 Pro
        if (!startedAboveChassis &&
            startProExpand < 0.05f &&
            absDx > slop &&
            absDx > absDy * HORIZONTAL_LOCK_RATIO
        ) {
            return PicoGestureAxis.HORIZONTAL_PICO_PAGER
        }

        // 2. 明确垂直向上拖拽：-dy > |dx| * 1.35f 且不在相册页 → 允许驱动 proExpandAnim 展开专业相机
        if (!isOnAlbumPage &&
            !startedAboveChassis &&
            (-totalDy) > slop &&
            (-totalDy) > absDx * VERTICAL_LOCK_RATIO
        ) {
            return PicoGestureAxis.VERTICAL_EXPAND_TO_PRO
        }

        // 3. 明确垂直向下拖拽：dy > |dx| * 1.35f → 相机页或机身外下拉收起；相册页机身内交给网格滚动
        if (totalDy > slop && totalDy > absDx * VERTICAL_LOCK_RATIO) {
            return if (isOnAlbumPage && !startedAboveChassis) {
                PicoGestureAxis.PASS_THROUGH
            } else {
                PicoGestureAxis.VERTICAL_DISMISS_PICO
            }
        }

        return PicoGestureAxis.UNDECIDED
    }

    fun shouldLockProPullDown(
        totalDx: Float,
        totalDy: Float,
        touchSlopPx: Float,
        isDialOrWheelActive: Boolean,
        isCapturing: Boolean,
    ): Boolean {
        if (isDialOrWheelActive || isCapturing || !totalDx.isFinite() || !totalDy.isFinite()) {
            return false
        }
        val slop = if (touchSlopPx.isFinite() && touchSlopPx > 0f) touchSlopPx else 16f
        return totalDy > slop && totalDy > abs(totalDx) * VERTICAL_LOCK_RATIO
    }

    fun resolveProPullDownReleaseAction(
        totalPullDownPx: Float,
        velocityDownPxPerSec: Float,
        screenHeightPx: Float,
        touchSlopPx: Float = CameraLifecycleAndDismissPhysicsContract.DEFAULT_TOUCH_SLOP_PX,
    ): ProReturnAction {
        if (!totalPullDownPx.isFinite() || !velocityDownPxPerSec.isFinite() || !screenHeightPx.isFinite() || screenHeightPx <= 0f) {
            return ProReturnAction.STAY_PRO
        }
        val dismissSpec = CameraLifecycleAndDismissPhysicsContract.computeInteractiveDismissSpec(
            dragDownPx = totalPullDownPx,
            velocityDownPxPerSec = velocityDownPxPerSec,
            containerHeightPx = screenHeightPx,
            isProMode = true,
            touchSlopPx = touchSlopPx,
        )
        if (dismissSpec.shouldDismiss && dismissSpec.target == CameraDismissTarget.CLOSE_TO_GALLERY) {
            return ProReturnAction.CLOSE_TO_GALLERY
        }
        val cancelledByUpwardFlick = velocityDownPxPerSec <= CameraLifecycleAndDismissPhysicsContract.CANCEL_UPWARD_VELOCITY_PX_PER_SEC
        val collapseThresholdPx = minOf(screenHeightPx * PRO_COLLAPSE_TO_PICO_MIN_RATIO, PRO_COLLAPSE_TO_PICO_MIN_PX)
        if (!cancelledByUpwardFlick && totalPullDownPx >= collapseThresholdPx) {
            return ProReturnAction.COLLAPSE_TO_PICO
        }
        return ProReturnAction.STAY_PRO
    }

    fun computePinchZoomRatio(
        currentZoomRatio: Float,
        zoomFactor: Float,
        minZoom: Float,
        maxZoom: Float,
    ): Float {
        val safeMin = if (minZoom.isFinite() && minZoom > 0f) minZoom else 1f
        val safeMax = if (maxZoom.isFinite() && maxZoom >= safeMin) maxZoom else safeMin
        val safeCurrent = if (currentZoomRatio.isFinite()) {
            currentZoomRatio.coerceIn(safeMin, safeMax)
        } else {
            safeMin
        }
        if (!zoomFactor.isFinite() || zoomFactor <= 0f || abs(zoomFactor - 1f) < PINCH_DEADZONE) {
            return safeCurrent
        }
        return (safeCurrent * zoomFactor).coerceIn(safeMin, safeMax)
    }
}

/**
 * 双形态相机几何对齐度量（纯计算结构，支持不同屏幕尺寸与系统栏高度下的零偏差单测校验）：
 * - 半屏朱红 Pico Cam 机身高度占屏高 52%–56% H（默认 54% H）
 * - 超大宽阔 4:3 光学黑取景框（外框占宽 84%–88% W，薄黑边单边 6dp，内活体玻璃 ~83% W）
 * - 紧凑压实上下左右留白，三联控制排中心 Y 严格同轴共线（偏差 0dp）
 */
internal data class DualFormLayoutMetrics(
    val picoBodyHeightDp: Dp,
    val picoChassisTopYDp: Dp,
    val picoTopPaddingDp: Dp,
    val picoOuterBezelWidthDp: Dp,
    val picoOuterBezelHeightDp: Dp,
    val picoInnerGlassWidthDp: Dp,
    val picoInnerGlassHeightDp: Dp,
    val picoShutterDiameterDp: Dp,
    val picoSideButtonDiameterDp: Dp = 38.dp,
    val picoShutterCenterYDp: Dp,
    val picoControlRowTopYDp: Dp,
    val picoControlWellWidthDp: Dp,
    val picoControlWellHeightDp: Dp,
    val picoControlWellTopDp: Dp,
    val picoViewfinderToWellGapDp: Dp,
    val picoShutterToLabelGapDp: Dp,
    val picoLabelRowHeightDp: Dp,
    val picoBottomHandleHeightDp: Dp,
    val proViewfinderWidthDp: Dp,
    val proViewfinderActualWidthDp: Dp,
    val proViewfinderHeightDp: Dp,
    val proTopDeckTopPaddingDp: Dp,
    val proTopDeckHeightDp: Dp,
    val proTopDeckBottomYDp: Dp,
    val proViewfinderTopDp: Dp,
    val proPurpleWheelWidthDp: Dp,
    val proPurpleWheelHeightDp: Dp,
    val proSideColWidthDp: Dp,
    val proShutterDiameterDp: Dp,
    val proBottomDeckHeightDp: Dp,
    val proShutterCenterYDp: Dp,
    val picoBezelBorderTotalDp: Dp = 16.dp,
    val picoGlassSlotMaxWidthDp: Dp = picoInnerGlassWidthDp,
    val picoGlassSlotMaxHeightDp: Dp = picoInnerGlassHeightDp,
    val proViewfinderMaxHeightDp: Dp = proViewfinderHeightDp,
) {
    /** 兼容别名：Pico 外框宽度 */
    val picoOuterBezelDp: Dp get() = picoOuterBezelWidthDp
    /** 兼容别名：Pico 内活体玻璃宽度 */
    val picoInnerGlassDp: Dp get() = picoInnerGlassWidthDp
}

/**
 * 基于真实屏幕尺寸与系统状态栏 / 导航栏高度计算底部锚定零重叠 Pico Cam 与全屏 (Not Boring) Camera 精确几何坐标：
 * - Pico 机身由 [PicoChassisLayoutContract.computePicoChassisGeometry] 统一分配，硬守取景框与瘦身胶囊 CNC 凹槽 >= 12dp 零重叠、
 *   胶囊宽度 <= 72% 屏宽（216..268dp）、底部导航栏安全区零遮挡；
 * - Pro 顶部操控甲板底沿与 3:4 取景框顶沿恒定保留 14dp 黑曜石呼吸缝隙（绝不裁切遮挡）。
 */
internal fun computeDualFormLayoutMetrics(
    screenW: Dp,
    screenH: Dp,
    statusBarTopDp: Dp,
    navBarBottomDp: Dp,
): DualFormLayoutMetrics {
    // ================= 1. 底部锚定零重叠 Pico Cam（1:1 蓝宝石取景窗 + 瘦身胶囊 CNC 凹槽）精准坐标 =================
    // R115：常规大屏（>= 720dp）维持既有 56% 视觉比例，紧凑屏（360×640 / 分屏）动态分配安全高度与取景器最小保护
    val proShutterDiameterDp = (screenW * 0.40f).coerceIn(124.dp, 164.dp)
    val proTopDeckTopPaddingDp = 10.dp
    val proTopDeckHeightDp = 112.dp
    val proTopDeckBottomYDp = statusBarTopDp + proTopDeckTopPaddingDp + proTopDeckHeightDp
    val proTopDeckToViewfinderGapDp = 14.dp
    val proViewfinderTopDp = proTopDeckBottomYDp + proTopDeckToViewfinderGapDp
    val proBottomDeckHeightDp = proShutterDiameterDp + 6.dp
    val proBottomDeckBottomYDp = screenH - navBarBottomDp - proTopDeckTopPaddingDp
    val proBottomDeckTopYDp = proBottomDeckBottomYDp - proBottomDeckHeightDp
    val proViewfinderToBottomDeckGapDp = 14.dp
    val proAvailableBetweenDecksDp = (proBottomDeckTopYDp - proViewfinderTopDp - proViewfinderToBottomDeckGapDp).value

    val compactLayoutSpec = DualFormBackAndLayoutContract.computeCompactPicoLayout(
        screenWidthDp = screenW.value,
        screenHeightDp = screenH.value,
        statusBarTopDp = statusBarTopDp.value,
        navBarBottomDp = navBarBottomDp.value,
        proAvailableBetweenDecksDp = proAvailableBetweenDecksDp,
    )
    val picoBudgetHeightDp = compactLayoutSpec.picoBudgetHeightDp.dp
    val picoGeometry = PicoChassisLayoutContract.computePicoChassisGeometry(
        screenWidthDp = screenW.value,
        availableHeightDp = picoBudgetHeightDp.value,
        bottomInsetDp = navBarBottomDp.value,
    )
    val picoBodyHeightDp = picoGeometry.chassisHeightDp.dp
    val picoChassisTopYDp = (screenH - picoBodyHeightDp).coerceAtLeast(0.dp)
    val picoTopPaddingDp = picoGeometry.viewfinderTopDp.dp
    val picoOuterBezelWidthDp = picoGeometry.viewfinderSizeDp.dp
    val picoOuterBezelHeightDp = picoGeometry.viewfinderSizeDp.dp

    val bezelBorderSingleDp = if (picoGeometry.viewfinderSizeDp >= 180f) 10.dp else 8.dp
    val bezelBorderTotalDp = bezelBorderSingleDp * 2f
    val picoInnerGlassHeightDp = (picoOuterBezelHeightDp - bezelBorderTotalDp).coerceAtLeast(80.dp)
    val picoInnerGlassWidthDp = picoInnerGlassHeightDp * ViewfinderAspectContract.PICO_ASPECT_RATIO
    val picoGlassSlotMaxWidthDp = (
        screenW - PicoChassisLayoutContract.MIN_VIEWFINDER_SIDE_MARGIN_DP.dp * 2f - bezelBorderTotalDp
        ).coerceAtLeast(picoInnerGlassWidthDp)
    val picoGlassSlotMaxHeightDp = picoInnerGlassHeightDp

    val picoControlWellWidthDp = picoGeometry.controlWellWidthDp.dp
    val picoControlWellHeightDp = picoGeometry.controlWellHeightDp.dp
    val picoControlWellTopDp = picoGeometry.controlWellTopDp.dp
    val picoViewfinderToWellGapDp = picoGeometry.gapDp.dp
    val picoShutterDiameterDp = (picoControlWellHeightDp - 18.dp).coerceIn(48.dp, 58.dp)
    val picoSideButtonDiameterDp = (picoShutterDiameterDp * 0.72f).coerceIn(34.dp, 40.dp)
    val picoControlRowTopYDp = picoControlWellTopDp + (picoControlWellHeightDp - picoShutterDiameterDp) * 0.5f
    val picoShutterCenterYDp = picoChassisTopYDp + picoControlWellTopDp + picoControlWellHeightDp * 0.5f
    val picoShutterToLabelGapDp = picoViewfinderToWellGapDp
    val picoLabelRowHeightDp = 0.dp
    val picoBottomHandleHeightDp = 18.dp

    // ================= 2. (Not Boring) Camera 专业机身 9×16 精准坐标 =================
    val proViewfinderWidthDp = screenW * 0.863f
    val proSideColWidthDp = 60.dp
    val proPurpleWheelWidthDp = screenW * 0.405f
    val proPurpleWheelHeightDp = 90.dp
    val proShutterCenterYDp = proBottomDeckBottomYDp - proBottomDeckHeightDp * 0.5f

    val proViewfinderMaxHeightDp = compactLayoutSpec.proViewfinderSafeMaxHeightDp.dp
    val proViewfinderHeightDp = (proViewfinderWidthDp / ViewfinderAspectContract.PRO_ASPECT_RATIO)
        .coerceAtMost(proViewfinderMaxHeightDp)
    val proViewfinderActualWidthDp = (proViewfinderHeightDp * ViewfinderAspectContract.PRO_ASPECT_RATIO)
        .coerceAtMost(proViewfinderWidthDp)

    return DualFormLayoutMetrics(
        picoBodyHeightDp = picoBodyHeightDp,
        picoChassisTopYDp = picoChassisTopYDp,
        picoTopPaddingDp = picoTopPaddingDp,
        picoOuterBezelWidthDp = picoOuterBezelWidthDp,
        picoOuterBezelHeightDp = picoOuterBezelHeightDp,
        picoInnerGlassWidthDp = picoInnerGlassWidthDp,
        picoInnerGlassHeightDp = picoInnerGlassHeightDp,
        picoShutterDiameterDp = picoShutterDiameterDp,
        picoSideButtonDiameterDp = picoSideButtonDiameterDp,
        picoShutterCenterYDp = picoShutterCenterYDp,
        picoControlRowTopYDp = picoControlRowTopYDp,
        picoControlWellWidthDp = picoControlWellWidthDp,
        picoControlWellHeightDp = picoControlWellHeightDp,
        picoControlWellTopDp = picoControlWellTopDp,
        picoViewfinderToWellGapDp = picoViewfinderToWellGapDp,
        picoShutterToLabelGapDp = picoShutterToLabelGapDp,
        picoLabelRowHeightDp = picoLabelRowHeightDp,
        picoBottomHandleHeightDp = picoBottomHandleHeightDp,
        proViewfinderWidthDp = proViewfinderWidthDp,
        proViewfinderActualWidthDp = proViewfinderActualWidthDp,
        proViewfinderHeightDp = proViewfinderHeightDp,
        proTopDeckTopPaddingDp = proTopDeckTopPaddingDp,
        proTopDeckHeightDp = proTopDeckHeightDp,
        proTopDeckBottomYDp = proTopDeckBottomYDp,
        proViewfinderTopDp = proViewfinderTopDp,
        proPurpleWheelWidthDp = proPurpleWheelWidthDp,
        proPurpleWheelHeightDp = proPurpleWheelHeightDp,
        proSideColWidthDp = proSideColWidthDp,
        proShutterDiameterDp = proShutterDiameterDp,
        proBottomDeckHeightDp = proBottomDeckHeightDp,
        proShutterCenterYDp = proShutterCenterYDp,
        picoBezelBorderTotalDp = bezelBorderTotalDp,
        picoGlassSlotMaxWidthDp = picoGlassSlotMaxWidthDp,
        picoGlassSlotMaxHeightDp = picoGlassSlotMaxHeightDp,
        proViewfinderMaxHeightDp = proViewfinderMaxHeightDp,
    )
}

/**
 * Pico 机身顶部安全栏微凹金属画幅胶囊钮：
 * - 位于 Pico 顶部安全栏左侧（与右侧双摄按钮共处同一水平基线，顶部中央保持极简纯净无文字标识），
 *   严格处于蓝宝石取景框之外，100% 遵守「蓝宝石取景框内零文字」与「零重叠」红线；
 * - 配备 `>= 48.dp` 隐形触控热区、等宽 `tnum` 数字排印、弹簧按压回弹与清脆机械棘轮触觉/声景。
 */
@Composable
internal fun PicoAspectRatioCapsuleButton(
    aspectRatio: CameraAspectRatio,
    interactive: Boolean,
    tactile: TactileEngine,
    onCycleRatio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pressAnim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val latestOnCycle by rememberUpdatedState(onCycleRatio)
    val isCustomRatio = aspectRatio != CameraAspectRatioContract.DEFAULT_PICO_RATIO

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(width = 56.dp, height = AccessibilitySemanticsContract.MIN_TOUCH_TARGET_DP.dp)
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                val aspectSemantic = AppAccessibilityLabelSpec.cameraAspectRatioSemantics(
                    aspectTalkBackLabel = aspectRatio.talkBackLabel,
                    isProMode = false,
                )
                role = Role.Button
                contentDescription = aspectSemantic.contentDescription
                aspectSemantic.stateDescription?.let { stateDescription = it }
                if (interactive) {
                    onClick(label = aspectSemantic.clickActionLabel ?: "切换画幅比例") {
                        val pattern = CameraOpticalFramingCraftContract.aspectSwitchHapticPattern(
                            CameraAspectRatioContract.nextRatio(aspectRatio),
                        )
                        tactile.playKnurledWheelTick(pattern.ratchetVelocityNormalized)
                        tactile.feedback(
                            MechanicalSound.DIAL_TICK,
                            HapticCue.CLICK,
                            volume = pattern.soundVolume,
                            rate = pattern.soundRate,
                        )
                        latestOnCycle()
                        true
                    }
                }
            }
            .pointerInput(interactive, aspectRatio) {
                if (!interactive) return@pointerInput
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            pressAnim.animateTo(1f, spring(dampingRatio = 0.76f, stiffness = 900f))
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            pressAnim.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 620f))
                        }
                        if (released) {
                            val pattern = CameraOpticalFramingCraftContract.aspectSwitchHapticPattern(
                                CameraAspectRatioContract.nextRatio(aspectRatio),
                            )
                            tactile.playKnurledWheelTick(pattern.ratchetVelocityNormalized)
                            tactile.feedback(
                                MechanicalSound.DIAL_TICK,
                                HapticCue.CLICK,
                                volume = pattern.soundVolume,
                                rate = pattern.soundRate,
                            )
                            latestOnCycle()
                        }
                    },
                )
            },
    ) {
        val capsuleShape = RoundedCornerShape(8.dp)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = 44.dp, height = 24.dp)
                .graphicsLayer {
                    val p = pressAnim.value.coerceIn(0f, 1f)
                    val s = 1f - 0.06f * p
                    scaleX = s
                    scaleY = s
                    translationY = p * 1.1.dp.toPx()
                }
                .clip(capsuleShape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF4A0A05).copy(alpha = 0.86f),
                            Color(0xFF7B150D).copy(alpha = 0.74f),
                        ),
                    ),
                )
                .border(
                    width = 0.8.dp,
                    brush = Brush.verticalGradient(
                        colors = if (isCustomRatio) {
                            listOf(
                                Color(0xFFFFD8A8).copy(alpha = 0.72f),
                                Color(0xFF3E0603).copy(alpha = 0.68f),
                            )
                        } else {
                            listOf(
                                Color(0xFFF6E7D4).copy(alpha = 0.34f),
                                Color(0xFF3E0603).copy(alpha = 0.64f),
                            )
                        },
                    ),
                    shape = capsuleShape,
                ),
        ) {
            Text(
                text = aspectRatio.label,
                color = if (isCustomRatio) Color(0xFFFFE4BA) else Color(0xFFF6E7D4).copy(alpha = 0.92f),
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                letterSpacing = 0.4.sp,
                style = TextStyle(
                    fontFeatureSettings = "tnum",
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * Pro 顶部精密仪表栏画幅比例切换钮：
 * - 与 `24mm` 光学焦段徽标、构图参考线切换钮并列排布，视觉语言 100% 统一；
 * - 配备 `>= 48.dp` 隐形触控热区、等宽 `tnum` 数字排印、弹簧回弹与清脆机械棘轮触觉/声景。
 */
@Composable
internal fun ProAspectRatioToggleButton(
    aspectRatio: CameraAspectRatio,
    interactive: Boolean,
    tactile: TactileEngine,
    onCycleRatio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pressAnim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val latestOnCycle by rememberUpdatedState(onCycleRatio)
    val isCustomRatio = aspectRatio != CameraAspectRatioContract.DEFAULT_PRO_RATIO
    val borderColor = if (isCustomRatio) {
        ProPalette.AmberGoldHud.copy(alpha = 0.72f)
    } else {
        Color.White.copy(alpha = 0.16f)
    }
    val textColor = if (isCustomRatio) {
        ProPalette.AmberGoldHud
    } else {
        ProPalette.TopIconLight
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                val aspectSemantic = AppAccessibilityLabelSpec.cameraAspectRatioSemantics(
                    aspectTalkBackLabel = aspectRatio.talkBackLabel,
                    isProMode = true,
                )
                role = Role.Button
                contentDescription = aspectSemantic.contentDescription
                aspectSemantic.stateDescription?.let { stateDescription = it }
                if (interactive) {
                    onClick(label = aspectSemantic.clickActionLabel ?: "切换画幅比例") {
                        val pattern = CameraOpticalFramingCraftContract.aspectSwitchHapticPattern(
                            CameraAspectRatioContract.nextRatio(aspectRatio),
                        )
                        tactile.playKnurledWheelTick(pattern.ratchetVelocityNormalized)
                        tactile.feedback(
                            MechanicalSound.DIAL_TICK,
                            HapticCue.CLICK,
                            volume = pattern.soundVolume,
                            rate = pattern.soundRate,
                        )
                        latestOnCycle()
                        true
                    }
                }
            }
            .pointerInput(interactive, aspectRatio) {
                if (!interactive) return@pointerInput
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            pressAnim.animateTo(1f, spring(dampingRatio = 0.76f, stiffness = 900f))
                        }
                        val released = tryAwaitRelease()
                        scope.launch {
                            pressAnim.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 620f))
                        }
                        if (released) {
                            val pattern = CameraOpticalFramingCraftContract.aspectSwitchHapticPattern(
                                CameraAspectRatioContract.nextRatio(aspectRatio),
                            )
                            tactile.playKnurledWheelTick(pattern.ratchetVelocityNormalized)
                            tactile.feedback(
                                MechanicalSound.DIAL_TICK,
                                HapticCue.CLICK,
                                volume = pattern.soundVolume,
                                rate = pattern.soundRate,
                            )
                            latestOnCycle()
                        }
                    },
                )
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = 38.dp, height = 20.dp)
                .graphicsLayer {
                    val p = pressAnim.value.coerceIn(0f, 1f)
                    val s = 1f - 0.06f * p
                    scaleX = s
                    scaleY = s
                    translationY = p * 0.9.dp.toPx()
                }
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF06070A).copy(alpha = 0.72f))
                .border(0.6.dp, borderColor, RoundedCornerShape(6.dp)),
        ) {
            Text(
                text = aspectRatio.label,
                color = textColor,
                fontFamily = LifeFonts.TechMono,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                letterSpacing = 0.4.sp,
                style = TextStyle(
                    fontFeatureSettings = "tnum",
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
