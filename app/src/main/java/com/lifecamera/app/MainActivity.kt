package com.lifecamera.app

import android.Manifest
import android.app.Activity
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.audio.rememberGyroTilt
import com.lifecamera.app.data.CameraPreferenceContract
import com.lifecamera.app.data.CameraPreferenceSnapshot
import com.lifecamera.app.data.CaptureSceneMeta
import com.lifecamera.app.data.ExhibitUndoDeleteContract
import com.lifecamera.app.data.GalleryScalabilityContract
import com.lifecamera.app.data.LocalAlbumPhoto
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.MemoryRepository
import com.lifecamera.app.data.PaperJournalStorage
import com.lifecamera.app.data.PendingExhibitDeletion
import com.lifecamera.app.data.PersistedStore
import com.lifecamera.app.data.PhotoRatingEngine
import com.lifecamera.app.data.PhotoStorage
import com.lifecamera.app.data.VoiceMemoStorage
import com.lifecamera.app.data.StorageHealthLevel
import com.lifecamera.app.data.runSuspendCatching
import com.lifecamera.app.shaders.PhotoDissolveRebuildShader
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.album.ContactSheetDrawerPhysics
import com.lifecamera.app.ui.album.DarkroomContactSheetDrawer
import com.lifecamera.app.ui.camera.CameraFormMode
import com.lifecamera.app.ui.camera.CameraReleaseTrigger
import com.lifecamera.app.ui.camera.CameraSurfaceOwner
import com.lifecamera.app.ui.camera.CameraWarmupAndHandoffContract
import com.lifecamera.app.ui.camera.DualFormCameraHost
import com.lifecamera.app.ui.camera.DualFormCollapsedContract
import com.lifecamera.app.ui.camera.TwoStagePullDownContract
import com.lifecamera.app.ui.camera.motion.CameraMotionTokens
import com.lifecamera.app.ui.camera.rememberCameraHardwareSession
import com.lifecamera.app.ui.darkroom.BatchImportProgress
import com.lifecamera.app.ui.darkroom.DarkroomBatchImportContract
import com.lifecamera.app.ui.layout.EdgeToEdgeInsetsContract
import com.lifecamera.app.ui.motion.NavigationDebounceGuard
import com.lifecamera.app.ui.motion.SharedElementTransitionContract
import com.lifecamera.app.ui.museum.ExhibitMatTheme
import com.lifecamera.app.ui.museum.GalleryAndDarkroomFlowCohesionContract
import com.lifecamera.app.ui.museum.DevelopInterruptionAction
import com.lifecamera.app.ui.museum.DevelopInterruptionTrigger
import com.lifecamera.app.ui.museum.MuseumExhibitDetailScreen
import com.lifecamera.app.ui.museum.MuseumFrameStyle
import com.lifecamera.app.ui.museum.MuseumGalleryScreen
import com.lifecamera.app.ui.museum.PixelNeedleDevelopChoreographyContract
import com.lifecamera.app.ui.museum.MuseumResponsiveLayoutContract
import com.lifecamera.app.ui.museum.MuseumStorageGuardCapsuleHost
import com.lifecamera.app.ui.museum.PostcardRackContract
import com.lifecamera.app.ui.museum.PostcardRackSharedState
import com.lifecamera.app.ui.perf.AppColdStartAndMemoryPressureContract
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.perf.SystemThermalObserver
import com.lifecamera.app.ui.state.LifeCameraRootState
import com.lifecamera.app.ui.state.LifeCameraUiStateContract
import com.lifecamera.app.ui.state.RootOverlayStage
import com.lifecamera.app.ui.state.RootUiEvent
import com.lifecamera.app.ui.theme.LifeCameraTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.UUID

class MainActivity : ComponentActivity() {
    internal val volumeShutterDispatcher: VolumeShutterDispatcher = VolumeShutterDispatcher()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
        )
        // 锁定「像诉」暖奶油美术馆浅色系统栏外观（深炭灰图标 + 透明栏），免疫三键导航栏灰白遮罩
        val barAppearance = EdgeToEdgeInsetsContract.resolveSystemBarAppearance(isDarkGallerySurface = false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = barAppearance.isNavigationBarContrastEnforced
        }
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !barAppearance.useLightStatusBarIcons
            isAppearanceLightNavigationBars = !barAppearance.useLightNavigationBarIcons
        }
        setContent {
            CompositionLocalProvider(LocalVolumeShutterDispatcher provides volumeShutterDispatcher) {
                LifeCameraTheme {
                    LifeCameraRoot(volumeShutterDispatcher = volumeShutterDispatcher)
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (volumeShutterDispatcher.handleKeyEvent(
                keyCode = event.keyCode,
                action = event.action,
                repeatCount = event.repeatCount,
            )
        ) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}

/**
 * 实体音量键快门门控状态快照（纯 Kotlin 契约，支持 JVM 单元测试）：
 * - 仅当相机处于活跃前台且未处于展品详情、背面文字编辑、留声语音播放或暗房相册抽屉态时，
 *   允许拦截实体音量键触发快门；其余一切场景必须返回 `false` 透传给系统调节媒体/铃声音量。
 */
data class VolumeShutterGateState(
    val isCameraActiveForeground: Boolean = false,
    val isBacksideTextEditing: Boolean = false,
    val isVoiceMemoPlaying: Boolean = false,
    val isAlbumDrawerOpen: Boolean = false,
    val isExhibitDetailOpen: Boolean = false,
) {
    val canInterceptVolumeShutter: Boolean
        get() = isCameraActiveForeground &&
            !isBacksideTextEditing &&
            !isVoiceMemoPlaying &&
            !isAlbumDrawerOpen &&
            !isExhibitDetailOpen
}

/**
 * 实体音量键分发决策结果（纯 Kotlin 契约，便于单测精准断言）。
 */
enum class VolumeKeyDispatchOutcome {
    /** 非音量键或当前不在可拍摄门控态：透传给系统调节音量 */
    PASS_THROUGH_TO_SYSTEM,
    /** 活跃相机态下首次按下音量键：消费事件并派发快门触发信号 */
    DISPATCH_SHUTTER,
    /** 活跃相机态下的长按重复帧（repeatCount > 0）或抬起事件：吞掉避免弹出系统音量条，但不重复触发快门 */
    CONSUME_WITHOUT_SHUTTER,
}

/**
 * 轻量化实体音量键快门分发器（纯 Kotlin，支持 `MainActivity` 与 `NotBoringCameraScreen` 双向绑定）：
 * - 拦截 `KEYCODE_VOLUME_UP` / `KEYCODE_VOLUME_DOWN` 的 `ACTION_DOWN`（忽略长按重复 `repeatCount > 0`）；
 * - 支持按优先级注册监听（`NotBoringCameraScreen` 注册高优先级监听并接入倒计时状态机，
 *   `LifeCameraRoot` 注册兜底监听以覆盖统一宿主态，单次按键最多触发一次快门）；
 * - 非相机前台、背面文字编辑或语音留声播放态严格透传给系统调节音量，绝不劫持系统媒体音量。
 */
class VolumeShutterDispatcher {
    private data class ListenerEntry(
        val id: Long,
        val priority: Int,
        val onShutterTrigger: () -> Boolean,
    )

    private val lock = Any()
    private val listeners = mutableListOf<ListenerEntry>()
    private var nextListenerId: Long = 1L

    @Volatile
    var gateState: VolumeShutterGateState = VolumeShutterGateState()
        private set

    @Volatile
    var dispatchedCount: Long = 0L
        private set

    fun updateGateState(
        isCameraActiveForeground: Boolean = gateState.isCameraActiveForeground,
        isBacksideTextEditing: Boolean = gateState.isBacksideTextEditing,
        isVoiceMemoPlaying: Boolean = gateState.isVoiceMemoPlaying,
        isAlbumDrawerOpen: Boolean = gateState.isAlbumDrawerOpen,
        isExhibitDetailOpen: Boolean = gateState.isExhibitDetailOpen,
    ) {
        gateState = VolumeShutterGateState(
            isCameraActiveForeground = isCameraActiveForeground,
            isBacksideTextEditing = isBacksideTextEditing,
            isVoiceMemoPlaying = isVoiceMemoPlaying,
            isAlbumDrawerOpen = isAlbumDrawerOpen,
            isExhibitDetailOpen = isExhibitDetailOpen,
        )
    }

    fun updateGateState(next: VolumeShutterGateState) {
        gateState = next
    }

    fun registerListener(
        priority: Int = 0,
        onShutterTrigger: () -> Boolean,
    ): () -> Unit {
        val id = synchronized(lock) {
            val assigned = nextListenerId++
            listeners.add(ListenerEntry(id = assigned, priority = priority, onShutterTrigger = onShutterTrigger))
            listeners.sortByDescending { it.priority }
            assigned
        }
        return {
            synchronized(lock) {
                listeners.removeAll { it.id == id }
            }
        }
    }

    fun evaluateKeyEvent(
        keyCode: Int,
        action: Int,
        repeatCount: Int,
        gate: VolumeShutterGateState = gateState,
    ): VolumeKeyDispatchOutcome {
        val isVolumeKey = keyCode == KEYCODE_VOLUME_UP || keyCode == KEYCODE_VOLUME_DOWN
        if (!isVolumeKey) return VolumeKeyDispatchOutcome.PASS_THROUGH_TO_SYSTEM
        if (!gate.canInterceptVolumeShutter) return VolumeKeyDispatchOutcome.PASS_THROUGH_TO_SYSTEM
        return when (action) {
            ACTION_DOWN -> {
                if (repeatCount > 0) {
                    VolumeKeyDispatchOutcome.CONSUME_WITHOUT_SHUTTER
                } else {
                    VolumeKeyDispatchOutcome.DISPATCH_SHUTTER
                }
            }
            ACTION_UP -> VolumeKeyDispatchOutcome.CONSUME_WITHOUT_SHUTTER
            else -> VolumeKeyDispatchOutcome.PASS_THROUGH_TO_SYSTEM
        }
    }

    /**
     * 处理实体按键事件：返回 `true` 表示事件已被相机快门消费，返回 `false` 表示透传给系统。
     */
    fun handleKeyEvent(
        keyCode: Int,
        action: Int,
        repeatCount: Int,
    ): Boolean {
        return when (evaluateKeyEvent(keyCode, action, repeatCount, gateState)) {
            VolumeKeyDispatchOutcome.PASS_THROUGH_TO_SYSTEM -> false
            VolumeKeyDispatchOutcome.CONSUME_WITHOUT_SHUTTER -> true
            VolumeKeyDispatchOutcome.DISPATCH_SHUTTER -> {
                dispatchShutterTrigger()
                true
            }
        }
    }

    fun dispatchShutterTrigger(): Boolean {
        val snapshot = synchronized(lock) { listeners.toList() }
        dispatchedCount += 1L
        for (entry in snapshot) {
            if (entry.onShutterTrigger()) {
                return true
            }
        }
        return false
    }

    companion object {
        const val KEYCODE_VOLUME_UP: Int = KeyEvent.KEYCODE_VOLUME_UP
        const val KEYCODE_VOLUME_DOWN: Int = KeyEvent.KEYCODE_VOLUME_DOWN
        const val ACTION_DOWN: Int = KeyEvent.ACTION_DOWN
        const val ACTION_UP: Int = KeyEvent.ACTION_UP

        val Shared: VolumeShutterDispatcher = VolumeShutterDispatcher()
    }
}

val LocalVolumeShutterDispatcher = staticCompositionLocalOf<VolumeShutterDispatcher> {
    VolumeShutterDispatcher.Shared
}

/**
 * 拍照/导入后主页 3D 画框内直出 AGSL 纯净「像素针瀑布」入框显影契约（支持 JVM 单测校验）：
 * - 不弹出独立暗房浮层（`shouldShowLegacyDarkroomOverlay = false`），也不弹出任何打断式弹窗；
 * - 拍摄或从本地相册导入后立即落盘并挂入首页 3D 照片卡组中心（index 0），延迟 80ms 启播 1350ms 纯净像素针瀑布显影动效；
 * - 后台静默并发执行端侧 `decision` 照片评级模型，完成后无缝刷新微标点与衬边微光。
 */
internal object InFrameDevelopContract {
    const val DEVELOP_DURATION_MS: Int = PhotoDissolveRebuildShader.TOTAL_DURATION_MS
    const val DEVELOP_START_DELAY_MS: Long = 80L
    const val shouldShowLegacyDarkroomOverlay: Boolean = false

    fun computeDevelopGlow(progress: Float): Float =
        PhotoDissolveRebuildShader.computeOuterAuraHaloIntensity(progress)

    fun isComplete(progress: Float): Boolean = PhotoDissolveRebuildShader.isCompleteAndZeroed(progress)
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun LifeCameraRoot(
    volumeShutterDispatcher: VolumeShutterDispatcher = LocalVolumeShutterDispatcher.current,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val repository = remember { MemoryRepository.create(context) }

    var store by remember { mutableStateOf(PersistedStore()) }
    val tactile = remember { TactileEngine(context) }
    val thermalObserver = remember(context) { SystemThermalObserver(context) }
    val craftRenderBudget by thermalObserver.renderBudget.collectAsState()
    var systemAnimatorDurationScale by remember {
        mutableFloatStateOf(readSystemAnimatorDurationScale(context))
    }
    val motionPolicy = remember(systemAnimatorDurationScale) {
        ReducedMotionAdaptationSpec.resolveMotionPolicy(systemAnimatorDurationScale)
    }
    val cameraSession = rememberCameraHardwareSession(context)
    var isAppForeground by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    // 两阶段可撤销删除状态与取消安全的 IO 提交作用域（退后台/销毁时仍确保落盘零悬空）
    var pendingDeletion by remember { mutableStateOf<PendingExhibitDeletion?>(null) }
    var pendingDeletedRecord by remember { mutableStateOf<MemoryRecord?>(null) }
    var activeUndoTimerJob by remember { mutableStateOf<Job?>(null) }
    val deletionCommitScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.IO) }

    // 相机拨盘静默偏好记忆状态与异步防抖落盘管线（复用现有原子落盘链路，退后台/销毁立即刷盘零丢失）
    var latestCameraPreferences by remember { mutableStateOf(CameraPreferenceSnapshot()) }
    var pendingPreferencePersistJob by remember { mutableStateOf<Job?>(null) }
    var hasDirtyCameraPreferences by remember { mutableStateOf(false) }

    // 低磁盘空间温和拦截与预警微胶囊状态
    var storageGuardNotice by remember { mutableStateOf<String?>(null) }
    var storageGuardAutoHideJob by remember { mutableStateOf<Job?>(null) }

    fun dismissStorageGuardNotice() {
        storageGuardAutoHideJob?.cancel()
        storageGuardAutoHideJob = null
        storageGuardNotice = null
    }

    fun showStorageGuardNotice(message: String) {
        if (message.isBlank()) return
        storageGuardAutoHideJob?.cancel()
        storageGuardNotice = message
        storageGuardAutoHideJob = scope.launch {
            delay(3800L)
            if (storageGuardNotice == message) {
                storageGuardNotice = null
            }
        }
    }

    // 不可变 id -> index 映射，确保 500+ 大规模图库下的展品定位为 O(1) 恒定复杂度
    val memoryIndexMap = remember(store.memories) {
        GalleryScalabilityContract.buildRecordIdIndexMap(store.memories)
    }

    fun applyPersistedStore(persisted: PersistedStore) {
        val activePendingId = pendingDeletion?.recordId
        store = if (activePendingId != null) {
            persisted.copy(memories = persisted.memories.filterNot { it.id == activePendingId })
        } else {
            persisted
        }
    }

    fun launchCommitDeletionOnIo(recordId: String, photoPath: String) {
        if (recordId.isBlank() && photoPath.isBlank()) return
        deletionCommitScope.launch {
            val persisted = runSuspendCatching {
                repository.commitPendingDeletionAsync(
                    memoryId = recordId,
                    photoPath = photoPath,
                )
            }.getOrNull()
            if (recordId.isNotBlank()) {
                runSuspendCatching {
                    VoiceMemoStorage.deleteVoiceMemo(context, recordId)
                }
                runSuspendCatching {
                    PaperJournalStorage.deleteDocument(context, recordId)
                }
            }
            if (persisted != null) {
                runSuspendCatching {
                    withContext(Dispatchers.Main.immediate) {
                        applyPersistedStore(persisted)
                    }
                }
            }
        }
    }

    fun commitPendingDeletionNow(expectedRecordId: String? = null) {
        val currentPending = pendingDeletion ?: return
        if (expectedRecordId != null && currentPending.recordId != expectedRecordId) return
        activeUndoTimerJob?.cancel()
        activeUndoTimerJob = null
        pendingDeletion = null
        pendingDeletedRecord = null
        launchCommitDeletionOnIo(
            recordId = currentPending.recordId,
            photoPath = currentPending.photoPath,
        )
    }

    fun flushPendingCameraPreferencesNow() {
        if (!hasDirtyCameraPreferences) return
        val snapshotToFlush = latestCameraPreferences
        pendingPreferencePersistJob?.cancel()
        pendingPreferencePersistJob = null
        hasDirtyCameraPreferences = false
        deletionCommitScope.launch {
            runSuspendCatching {
                repository.updateCameraPreferencesAsync { snapshotToFlush }
            }
        }
    }

    fun persistCameraPreferenceSilently(
        transform: (CameraPreferenceSnapshot) -> CameraPreferenceSnapshot,
    ) {
        val previous = latestCameraPreferences
        val next = CameraPreferenceContract.sanitizeCameraPreferences(transform(previous))
        if (!CameraPreferenceContract.hasMeaningfulPreferenceChange(previous, next)) {
            return
        }
        latestCameraPreferences = next
        hasDirtyCameraPreferences = true
        pendingPreferencePersistJob?.cancel()
        pendingPreferencePersistJob = deletionCommitScope.launch {
            delay(CameraPreferenceContract.PERSIST_DEBOUNCE_MS)
            val persisted = runSuspendCatching {
                repository.updateCameraPreferencesAsync { next }
            }.getOrNull()
            if (persisted != null) {
                runSuspendCatching {
                    withContext(Dispatchers.Main.immediate) {
                        if (latestCameraPreferences == next) {
                            hasDirtyCameraPreferences = false
                        }
                        applyPersistedStore(persisted)
                    }
                }
            }
        }
    }

    DisposableEffect(tactile, thermalObserver, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    thermalObserver.start()
                }
                Lifecycle.Event.ON_RESUME -> {
                    isAppForeground = true
                    systemAnimatorDurationScale = readSystemAnimatorDurationScale(context)
                    val grantedNow = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.CAMERA,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (cameraSession.hasCameraPermission != grantedNow) {
                        cameraSession.hasCameraPermission = grantedNow
                    }
                    tactile.onResume()
                    tactile.refreshAudioEnvironment()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    isAppForeground = false
                    tactile.onPause()
                    cameraSession.forceImmediateRelease(CameraReleaseTrigger.LIFECYCLE_ON_PAUSE)
                }
                Lifecycle.Event.ON_STOP -> {
                    isAppForeground = false
                    thermalObserver.stop()
                    tactile.onPause()
                    cameraSession.forceImmediateRelease(CameraReleaseTrigger.LIFECYCLE_ON_STOP)
                    commitPendingDeletionNow()
                    flushPendingCameraPreferencesNow()
                }
                Lifecycle.Event.ON_DESTROY -> {
                    thermalObserver.dispose()
                    commitPendingDeletionNow()
                    flushPendingCameraPreferencesNow()
                    cameraSession.forceImmediateRelease(CameraReleaseTrigger.LIFECYCLE_ON_DESTROY)
                    tactile.release()
                }
                else -> Unit
            }
        }
        val lowMemoryCallbacks = object : ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: Configuration) = Unit
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() {
                cameraSession.forceImmediateRelease(CameraReleaseTrigger.LOW_MEMORY)
            }
            @Suppress("DEPRECATION")
            override fun onTrimMemory(level: Int) {
                val plan = AppColdStartAndMemoryPressureContract.computeMemoryTrimActionPlan(
                    trimLevel = level,
                    isAppForeground = isAppForeground,
                )
                if (plan.shouldForceReleaseCameraSession) {
                    cameraSession.forceImmediateRelease(CameraReleaseTrigger.LOW_MEMORY)
                }
            }
        }
        val appContext = context.applicationContext ?: context
        runCatching { appContext.registerComponentCallbacks(lowMemoryCallbacks) }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            thermalObserver.start()
        }
        onDispose {
            runCatching { appContext.unregisterComponentCallbacks(lowMemoryCallbacks) }
            lifecycleOwner.lifecycle.removeObserver(observer)
            thermalObserver.dispose()
            commitPendingDeletionNow()
            flushPendingCameraPreferencesNow()
            cameraSession.forceImmediateRelease(CameraReleaseTrigger.LIFECYCLE_ON_DESTROY)
            tactile.release()
        }
    }

    // 音效、触觉反馈与陀螺仪默认全开（陀螺仪与触觉声景按系统热状态、省电与减弱动效预算自动分级降载）
    LaunchedEffect(tactile) {
        tactile.soundEnabled = true
        tactile.hapticsEnabled = true
    }
    LaunchedEffect(tactile, craftRenderBudget.tier, motionPolicy.isReducedMotion) {
        tactile.activeRenderTier = craftRenderBudget.tier
        tactile.reducedMotionEnabled = motionPolicy.isReducedMotion
    }

    // 严禁在顶层解构读取高频陀螺仪 State.value，统一通过 lambda provider 下沉至绘制阶段，根除全树每帧重组；
    // 系统开启减弱动效时自动关闭陀螺仪持续视差微倾，保障零眩晕体验。
    val gyroTiltState = rememberGyroTilt(
        enabled = craftRenderBudget.enableGyroParallax && motionPolicy.enableGyroParallax,
        minSampleIntervalMs = craftRenderBudget.gyroMinIntervalMs,
    )
    val tiltXProvider = remember(gyroTiltState) { { gyroTiltState.value.x } }
    val tiltYProvider = remember(gyroTiltState) { { gyroTiltState.value.y } }

    // 三段连续物理弹簧状态机：CLOSED ↔ PICO_PORTABLE ↔ PRO_FULLSCREEN
    val picoOpenAnim = remember { Animatable(0f) }
    val proExpandAnim = remember { Animatable(0f) }
    // 底部暗房接触印相抽屉连续展开占比：0f（关闭）↔ 0.58f（半屏快选）↔ 0.92f（全屏灯箱）
    val albumDrawerAnim = remember { Animatable(0f) }

    // 单向数据流根界面互斥状态机 + rememberSaveable 进程重建/配置变更安全快照
    var savedUiSnapshot by rememberSaveable { mutableStateOf("") }
    var hasRestoredUiSnapshot by remember { mutableStateOf(false) }
    var rootUiState by remember { mutableStateOf(LifeCameraRootState()) }
    var detailEntryDeckIndex by rememberSaveable { mutableIntStateOf(0) }
    var autoDevelopRecordId by remember { mutableStateOf<String?>(null) }
    val inFrameDevelopAnim = remember { Animatable(1f) }
    var activeDevelopJob by remember { mutableStateOf<Job?>(null) }
    var cameraTransitionJob by remember { mutableStateOf<Job?>(null) }
    var batchImportProgress by remember { mutableStateOf(BatchImportProgress()) }
    var activeBatchImportJob by remember { mutableStateOf<Job?>(null) }
    val exhibitNavDebounceGuard = remember { NavigationDebounceGuard() }
    // 从主照片墙一口气两段式深拉时的第二段溢出距离（dp）
    var galleryStage2PullDp by remember { mutableFloatStateOf(0f) }

    fun dispatchUiEvent(event: RootUiEvent): LifeCameraRootState {
        val next = LifeCameraUiStateContract.reduce(rootUiState, event)
        rootUiState = next
        if (hasRestoredUiSnapshot) {
            savedUiSnapshot = LifeCameraUiStateContract.serializeRestoreSnapshot(next)
        }
        return next
    }

    val cameraMode = when (rootUiState.stage) {
        RootOverlayStage.CAMERA_PICO -> CameraFormMode.PICO_PORTABLE
        RootOverlayStage.CAMERA_PRO -> CameraFormMode.PRO_FULLSCREEN
        else -> CameraFormMode.CLOSED
    }
    val developingRecordId = rootUiState.developingPhotoId
    val selectedExhibitId = rootUiState.selectedExhibitId
    val galleryIndex = rootUiState.activeDeckIndex

    val isPullingDown by remember { derivedStateOf { picoOpenAnim.value > 0.02f } }
    val isAlbumDrawerOpen by remember { derivedStateOf { albumDrawerAnim.value > 0.02f } }
    val dimAmountProvider = remember { { picoOpenAnim.value.coerceIn(0f, 1f) * 0.24f } }

    // 同步实体音量键快门门控：仅相机活跃前台且未处于展品详情/相册抽屉时允许拦截音量键，
    // 退后台、进入详情页（背面编辑/留声播放）或打开暗房抽屉时自动放行透传系统音量调节。
    LaunchedEffect(
        volumeShutterDispatcher,
        isAppForeground,
        cameraMode,
        isAlbumDrawerOpen,
        selectedExhibitId,
    ) {
        volumeShutterDispatcher.updateGateState(
            isCameraActiveForeground = isAppForeground && cameraMode != CameraFormMode.CLOSED,
            isAlbumDrawerOpen = isAlbumDrawerOpen,
            isExhibitDetailOpen = selectedExhibitId != null,
        )
    }

    // Android 15/16 Edge-to-Edge 暖奶油美术馆浅色默认外观：初始化锁定深炭灰系统栏图标并禁用三键导航栏对比度遮罩
    val hostView = LocalView.current
    DisposableEffect(hostView) {
        val window = hostView.context.findActivity()?.window
        if (window != null) {
            val appearance = EdgeToEdgeInsetsContract.resolveSystemBarAppearance(isDarkGallerySurface = false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = appearance.isNavigationBarContrastEnforced
            }
            val controller = WindowInsetsControllerCompat(window, hostView)
            controller.isAppearanceLightStatusBars = !appearance.useLightStatusBarIcons
            controller.isAppearanceLightNavigationBars = !appearance.useLightNavigationBarIcons
        }
        onDispose { }
    }

    // 首页首帧绘制完成后的空闲静默预热：仅在已获相机权限且前台活跃时静默唤醒 ProcessCameraProvider，绝不阻塞首帧、绝不弹窗
    LaunchedEffect(cameraSession, isAppForeground, cameraSession.hasCameraPermission) {
        if (!isAppForeground || !cameraSession.hasCameraPermission) return@LaunchedEffect
        withFrameNanos { }
        delay(AppColdStartAndMemoryPressureContract.CAMERA_PREWARM_POST_FRAME_DELAY_MS)
        if (isAppForeground && cameraSession.hasCameraPermission) {
            cameraSession.prewarmProviderAsync(
                context = context,
                isAppForeground = true,
            )
        }
    }

    // 单一共享活 Surface 绑定门控：下拉跟手、PICO 与 PRO 形态切换全程维持 SHARED 令牌；
    // 退场回画廊时经 CameraReleaseGraceWindowSpec 延迟 320ms 异步释放（首帧零阻塞掉帧），重进即时取消复用，
    // 后台态或热降级立即 FORCE_IMMEDIATE 瞬时释放。
    LaunchedEffect(cameraMode, isPullingDown, isAppForeground, craftRenderBudget.tier) {
        val nextOwner = when {
            cameraMode != CameraFormMode.CLOSED || isPullingDown -> CameraSurfaceOwner.SHARED
            else -> CameraSurfaceOwner.NONE
        }
        val isThermalGuard = craftRenderBudget.tier == CraftRenderTier.THERMAL_GUARD
        if (isThermalGuard && nextOwner == CameraSurfaceOwner.NONE && cameraSession.hasPendingDeferredRelease) {
            cameraSession.forceImmediateRelease(CameraReleaseTrigger.THERMAL_GUARD)
        } else {
            cameraSession.updateActiveOwner(
                owner = nextOwner,
                releaseScope = scope,
                isAppForeground = isAppForeground,
                isThermalGuard = isThermalGuard,
            )
        }
    }

    // 启动后在 Dispatchers.IO 原子加载/自愈索引，并后台静默补齐老数据（rating == null）的照片评级，绝不阻塞首帧
    LaunchedEffect(repository) {
        val loaded = repository.loadAsync()
        store = loaded
        val savedCameraPrefs = CameraPreferenceContract.sanitizeCameraPreferences(
            raw = loaded.settings.toCameraPreferenceSnapshot(),
        )
        latestCameraPreferences = savedCameraPrefs
        val initialCameraState = CameraPreferenceContract.resolveNextSessionInitialState(savedCameraPrefs)
        cameraSession.applyInitialPreferenceState(initialCameraState)
        val loadedIds = loaded.memories.map { it.id }.toSet()
        val restoredBase = LifeCameraUiStateContract.restoreFromSnapshot(
            raw = savedUiSnapshot,
            availableRecordIds = loadedIds,
        )
        val alignedIndex = if (restoredBase.selectedExhibitId != null) {
            SharedElementTransitionContract.resolveReturnDeckIndex(
                records = loaded.memories,
                returningRecordId = restoredBase.selectedExhibitId,
                fallbackIndex = restoredBase.activeDeckIndex,
            )
        } else {
            restoredBase.activeDeckIndex
        }
        val restored = restoredBase.copy(activeDeckIndex = alignedIndex)
        rootUiState = restored
        if (restored.isExhibitDetailOpen) {
            detailEntryDeckIndex = alignedIndex
        }
        hasRestoredUiSnapshot = true
        savedUiSnapshot = LifeCameraUiStateContract.serializeRestoreSnapshot(restored)
        val unrated = loaded.memories.filter { it.rating == null }
        if (unrated.isNotEmpty()) {
            launch(Dispatchers.Default) {
                for (record in unrated) {
                    val file = File(record.photoPath)
                    if (!file.exists()) continue
                    val hour = Calendar.getInstance().apply { timeInMillis = record.timestampMillis }
                        .get(Calendar.HOUR_OF_DAY)
                    val rating = runSuspendCatching {
                        PhotoRatingEngine.rateFromFile(
                            file = file,
                            meta = CaptureSceneMeta(hourOfDay = hour),
                        )
                    }.getOrNull() ?: continue
                    val updated = repository.updateRatingAsync(record.id, rating)
                    withContext(Dispatchers.Main) {
                        applyPersistedStore(updated)
                    }
                }
            }
        }
        // 首屏图库加载稳定后延迟轻量触发一次孤立照片静默清扫，绝不阻塞冷启动首帧
        launch {
            delay(AppColdStartAndMemoryPressureContract.ORPHAN_SWEEP_POST_FRAME_DELAY_MS)
            val referencedPaths = store.memories.map { it.photoPath }.toSet()
            val pendingPaths = setOfNotNull(pendingDeletion?.photoPath)
            PhotoStorage.sweepOrphanPhotoFiles(
                context = context,
                referencedPaths = referencedPaths,
                pendingPaths = pendingPaths,
            )
        }
    }

    fun interruptInFrameDevelop(trigger: DevelopInterruptionTrigger) {
        val resolution = PixelNeedleDevelopChoreographyContract.resolveDevelopInterruption(
            isDeveloping = rootUiState.isDeveloping || activeDevelopJob?.isActive == true,
            progress = inFrameDevelopAnim.value,
            trigger = trigger,
        )
        if (resolution.action == DevelopInterruptionAction.FAST_SETTLE_AND_CLEAR) {
            activeDevelopJob?.cancel()
            activeDevelopJob = null
            scope.launch {
                inFrameDevelopAnim.snapTo(resolution.settledProgress)
            }
            if (resolution.shouldClearDevelopingId && rootUiState.isDeveloping) {
                dispatchUiEvent(RootUiEvent.FinishDeveloping)
            }
        }
    }

    fun openPicoCamera() {
        val enteringFromClosed = cameraMode == CameraFormMode.CLOSED
        if (isAlbumDrawerOpen || rootUiState.isDarkroomOpen) {
            scope.launch { albumDrawerAnim.animateTo(0f, ContactSheetDrawerPhysics.DrawerSpring) }
        }
        interruptInFrameDevelop(DevelopInterruptionTrigger.OPEN_CAMERA)
        activeDevelopJob?.cancel()
        if (enteringFromClosed) {
            cameraSession.resetTransientSessionControls()
        }
        persistCameraPreferenceSilently {
            it.copy(preferredCameraModeName = CameraPreferenceContract.CAMERA_MODE_PICO)
        }
        dispatchUiEvent(RootUiEvent.OpenPicoCamera)
        tactile.feedback(MechanicalSound.SHUTTER_CLACK, HapticCue.CLICK, volume = 0.75f)
        cameraTransitionJob?.cancel()
        cameraTransitionJob = scope.launch {
            if (motionPolicy.useInstantCameraMorph) {
                picoOpenAnim.snapTo(1f)
            } else {
                picoOpenAnim.animateTo(1f, CameraMotionTokens.PicoEntrySpring)
            }
        }
    }

    fun expandToProCamera() {
        val enteringFromClosed = cameraMode == CameraFormMode.CLOSED
        if (isAlbumDrawerOpen || rootUiState.isDarkroomOpen) {
            scope.launch {
                if (motionPolicy.useInstantDrawerSnap) {
                    albumDrawerAnim.snapTo(0f)
                } else {
                    albumDrawerAnim.animateTo(0f, ContactSheetDrawerPhysics.DrawerSpring)
                }
            }
        }
        interruptInFrameDevelop(DevelopInterruptionTrigger.OPEN_CAMERA)
        activeDevelopJob?.cancel()
        if (enteringFromClosed) {
            cameraSession.resetTransientSessionControls()
        }
        persistCameraPreferenceSilently {
            it.copy(preferredCameraModeName = CameraPreferenceContract.CAMERA_MODE_PRO)
        }
        dispatchUiEvent(RootUiEvent.OpenProCamera)
        cameraTransitionJob?.cancel()
        cameraTransitionJob = scope.launch {
            if (motionPolicy.useInstantCameraMorph) {
                picoOpenAnim.snapTo(1f)
                proExpandAnim.snapTo(1f)
            } else {
                launch { picoOpenAnim.animateTo(1f, CameraMotionTokens.PicoEntrySpring) }
                launch { proExpandAnim.animateTo(1f, CameraMotionTokens.DualMorphExpandSpring) }
            }
        }
    }

    fun collapseToPicoCamera() {
        persistCameraPreferenceSilently {
            it.copy(preferredCameraModeName = CameraPreferenceContract.CAMERA_MODE_PICO)
        }
        dispatchUiEvent(RootUiEvent.OpenPicoCamera)
        cameraTransitionJob?.cancel()
        cameraTransitionJob = scope.launch {
            if (motionPolicy.useInstantCameraMorph) {
                proExpandAnim.snapTo(0f)
            } else {
                proExpandAnim.animateTo(0f, CameraMotionTokens.DualMorphCollapseSpring)
            }
        }
    }

    fun closeAllCameraForms() {
        galleryStage2PullDp = 0f
        dispatchUiEvent(RootUiEvent.CloseCamera)
        cameraTransitionJob?.cancel()
        cameraTransitionJob = scope.launch {
            if (motionPolicy.useInstantCameraMorph) {
                proExpandAnim.snapTo(0f)
                picoOpenAnim.snapTo(0f)
            } else {
                val proJob = launch { proExpandAnim.animateTo(0f, CameraMotionTokens.DualMorphCollapseSpring) }
                val picoJob = launch { picoOpenAnim.animateTo(0f, CameraMotionTokens.PicoRetractSpring) }
                proJob.join()
                picoJob.join()
                if (!rootUiState.isCameraOpen) {
                    proExpandAnim.snapTo(0f)
                    picoOpenAnim.snapTo(0f)
                }
            }
        }
    }

    fun openAlbumDrawer() {
        if (isPullingDown) return
        val next = dispatchUiEvent(RootUiEvent.OpenDarkroom)
        if (next.stage != RootOverlayStage.DARKROOM_DRAWER) return
        tactile.haptic(HapticCue.TICK)
        scope.launch {
            if (motionPolicy.useInstantDrawerSnap) {
                albumDrawerAnim.snapTo(ContactSheetDrawerPhysics.HALF_SHEET_FRACTION)
            } else {
                albumDrawerAnim.animateTo(
                    targetValue = ContactSheetDrawerPhysics.HALF_SHEET_FRACTION,
                    animationSpec = ContactSheetDrawerPhysics.DrawerSpring,
                )
            }
        }
    }

    fun closeAlbumDrawer() {
        dispatchUiEvent(RootUiEvent.CloseDarkroom)
        scope.launch {
            if (motionPolicy.useInstantDrawerSnap) {
                albumDrawerAnim.snapTo(ContactSheetDrawerPhysics.CLOSED_FRACTION)
            } else {
                albumDrawerAnim.animateTo(
                    targetValue = ContactSheetDrawerPhysics.CLOSED_FRACTION,
                    animationSpec = ContactSheetDrawerPhysics.DrawerSpring,
                )
            }
        }
    }

    fun launchSilentPhotoRating(recordId: String, photoFile: File, meta: CaptureSceneMeta) {
        scope.launch(Dispatchers.Default) {
            val rating = runSuspendCatching {
                PhotoRatingEngine.rateFromFile(photoFile, meta)
            }.getOrNull() ?: return@launch
            val updated = repository.updateRatingAsync(recordId, rating)
            withContext(Dispatchers.Main) {
                applyPersistedStore(updated)
            }
        }
    }

    fun triggerInFrameDevelop(recordId: String) {
        if (isAlbumDrawerOpen || rootUiState.isDarkroomOpen) {
            scope.launch {
                if (motionPolicy.useInstantDrawerSnap) {
                    albumDrawerAnim.snapTo(0f)
                } else {
                    albumDrawerAnim.animateTo(0f, ContactSheetDrawerPhysics.DrawerSpring)
                }
            }
        }
        val developDurationMs = ReducedMotionAdaptationSpec.resolveDevelopDurationMs(
            baseDurationMs = InFrameDevelopContract.DEVELOP_DURATION_MS,
            policy = motionPolicy,
        )
        if (developDurationMs <= 0) {
            activeDevelopJob?.cancel()
            activeDevelopJob = null
            scope.launch {
                inFrameDevelopAnim.snapTo(1f)
            }
            if (rootUiState.isDeveloping) {
                dispatchUiEvent(RootUiEvent.FinishDeveloping)
            }
            return
        }
        activeDevelopJob?.cancel()
        activeDevelopJob = scope.launch {
            inFrameDevelopAnim.snapTo(0f)
            dispatchUiEvent(RootUiEvent.StartDeveloping(recordId))
            delay(InFrameDevelopContract.DEVELOP_START_DELAY_MS)
            inFrameDevelopAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = developDurationMs,
                    easing = LinearEasing,
                ),
            )
            tactile.playDevelopCompleteChime()
            if (rootUiState.developingPhotoId == recordId) {
                dispatchUiEvent(RootUiEvent.FinishDeveloping)
            }
        }
    }

    fun launchSilentLocationResolve(recordId: String, photoPath: String) {
        scope.launch(Dispatchers.IO) {
            val resolved = PhotoStorage.resolvePhotoLocationName(context, photoPath)
            if (resolved.isBlank()) return@launch
            withContext(Dispatchers.Main) {
                val target = store.memories.firstOrNull { it.id == recordId } ?: return@withContext
                if (target.location.isNotBlank()) return@withContext
                val updated = target.copy(location = resolved)
                store = store.copy(
                    memories = store.memories.map { if (it.id == recordId) updated else it },
                )
                scope.launch {
                    applyPersistedStore(repository.updateMemoryAsync(updated))
                }
            }
        }
    }

    fun openAutoDevelopInDetail(recordId: String) {
        if (isAlbumDrawerOpen || rootUiState.isDarkroomOpen) {
            closeAlbumDrawer()
        }
        closeAllCameraForms()
        // 预先将 3D 旋转架归正至第 0 面首层（yaw = 0f, scroll = 0f），确保 0 号槽位正面朝向用户并由背景架体自动测量根坐标
        PostcardRackSharedState.rackYawDegrees = 0f
        PostcardRackSharedState.rackScrollOffsetPx = 0f
        PostcardRackSharedState.pulledOutSlotRect = null
        PostcardRackSharedState.pulledOutRecordId = recordId

        autoDevelopRecordId = recordId
        detailEntryDeckIndex = 0
        dispatchUiEvent(RootUiEvent.SelectDeckIndex(0))
        dispatchUiEvent(RootUiEvent.OpenExhibit(recordId))
    }

    fun handlePhotoCaptured(photoFile: File) {
        val nowMillis = System.currentTimeMillis()
        val stampText = cameraSession.formatPhotoStamp(nowMillis)
        val recordId = UUID.randomUUID().toString()
        val hour = Calendar.getInstance().apply { timeInMillis = nowMillis }.get(Calendar.HOUR_OF_DAY)
        val meta = CaptureSceneMeta(
            hourOfDay = hour,
            zoomRatio = cameraSession.zoomRatio,
            filmStyleCode = cameraSession.currentStyle.code,
            useFrontCamera = cameraSession.useFrontCamera,
            flashEnabled = cameraSession.flashEnabled,
            isDualCamera = cameraSession.dualCameraEnabled,
            focalLengthMm = cameraSession.opticalFocalLengthMm(),
        )

        // 1. 立即挂上首槽（index 0）并在 Dispatchers.IO 原子落盘
        val preferredFrameMaterial = latestCameraPreferences.preferredFrameMaterialName
        val preferredMatThemeKey = ExhibitMatTheme.fromFrameStyleKey(preferredFrameMaterial)?.key.orEmpty()
        val newRecord = MemoryRecord(
            id = recordId,
            photoPath = photoFile.absolutePath,
            note = "",
            location = "",
            timestampMillis = nowMillis,
            stampText = stampText,
            matTheme = preferredMatThemeKey,
            frameStyle = preferredFrameMaterial,
        )
        store = store.copy(memories = listOf(newRecord) + store.memories.filterNot { it.id == newRecord.id })
        scope.launch {
            applyPersistedStore(repository.addMemoryAsync(newRecord))
        }
        // 幂等释放快门状态机，收起相机并直接进入详情页大卡像素针瀑布显影 -> 自动丝滑回架
        cameraSession.finishCapture()
        openAutoDevelopInDetail(recordId)

        // 2. 后台非阻塞静默运行照片评级与 EXIF GPS 地点解析
        launchSilentPhotoRating(recordId, photoFile, meta)
        launchSilentLocationResolve(recordId, photoFile.absolutePath)
    }

    // 实体音量键快门兜底绑定：若未由高优先级 NotBoringCameraScreen 倒计时状态机消费，则在相机活跃前台直接触发快门
    DisposableEffect(volumeShutterDispatcher, cameraSession, tactile, context) {
        val unregister = volumeShutterDispatcher.registerListener(priority = 0) {
            if (!isAppForeground || cameraMode == CameraFormMode.CLOSED || isAlbumDrawerOpen || selectedExhibitId != null) {
                return@registerListener false
            }
            if (cameraSession.isCapturing || !cameraSession.hasCameraPermission || !cameraSession.cameraAvailable) {
                return@registerListener true
            }
            tactile.feedback(MechanicalSound.SHUTTER_CLACK, HapticCue.HEAVY_THUD)
            val targetAspect = if (cameraMode == CameraFormMode.PRO_FULLSCREEN) {
                cameraSession.proAspectRatio.ratioFloat
            } else {
                cameraSession.picoAspectRatio.ratioFloat
            }
            cameraSession.takePicture(
                context = context,
                scope = scope,
                onSaved = { file -> handlePhotoCaptured(file) },
                onError = { cameraSession.finishCapture() },
                targetAspectRatio = targetAspect,
                filmStyle = cameraSession.currentStyle,
            )
            true
        }
        onDispose { unregister() }
    }

    fun launchSilentBatchPhotoRating(items: List<Triple<String, File, CaptureSceneMeta>>) {
        if (items.isEmpty()) return
        scope.launch(Dispatchers.Default) {
            for ((recordId, photoFile, meta) in items) {
                coroutineContext.ensureActive()
                val rating = runSuspendCatching {
                    PhotoRatingEngine.rateFromFile(photoFile, meta)
                }.getOrNull() ?: continue
                val updated = repository.updateRatingAsync(recordId, rating)
                withContext(Dispatchers.Main) {
                    applyPersistedStore(updated)
                }
            }
        }
    }

    fun cancelBatchImport() {
        activeBatchImportJob?.cancel()
        activeBatchImportJob = null
        batchImportProgress = BatchImportProgress(isRunning = false)
    }

    fun handleAlbumPhotoSelected(uri: Uri, dateTakenMillis: Long) {
        scope.launch {
            val preflight = withContext(Dispatchers.IO) {
                PhotoStorage.checkStorageForBatchImport(context, photoCount = 1)
            }
            if (!preflight.canProceed) {
                tactile.haptic(HapticCue.TICK)
                showStorageGuardNotice(
                    preflight.userMessage ?: GalleryScalabilityContract.CRITICAL_STORAGE_USER_MESSAGE,
                )
                return@launch
            }
            if (preflight.level == StorageHealthLevel.LOW_WARNING && !preflight.userMessage.isNullOrBlank()) {
                showStorageGuardNotice(preflight.userMessage)
            }
            // 先在 Dispatchers.IO 完成拷贝、EXIF 方向规范化、元数据提取与自然尺寸预探测，
            // 再原子写入藏品列表、聚焦索引 0、启动显影并收起暗房抽屉，彻底消除抽屉关闭后的切图与尺寸跳动。
            val copied = withContext(Dispatchers.IO) {
                val file = PhotoStorage.copyFromUri(context, uri) ?: return@withContext null
                PhotoStorage.normalizeImportedPhotoOrientationAndExif(
                    file = file,
                    fallbackTimestampMillis = dateTakenMillis,
                )
                file
            } ?: return@launch
            val importedMeta = withContext(Dispatchers.IO) {
                PhotoStorage.extractImportedMeta(copied, fallbackTimestampMillis = dateTakenMillis)
            }
            PhotoStorage.probePhotoDimensions(copied.absolutePath)
            val recordId = UUID.randomUUID().toString()
            val newRecord = MemoryRecord(
                id = recordId,
                photoPath = copied.absolutePath,
                note = "",
                location = "",
                timestampMillis = importedMeta.timestampMillis,
                stampText = importedMeta.stampText,
                sourceMediaUri = uri.toString(),
            )
            applyPersistedStore(repository.addMemoryAsync(newRecord))
            tactile.playDarkroomDrawerLatch(expanded = false)
            // 收起相机/相册并进入详情页大卡像素针瀑布显影 -> 自动丝滑回架
            openAutoDevelopInDetail(recordId)

            // 后台静默触发照片评级与 EXIF GPS 地点解析
            val hour = Calendar.getInstance().apply { timeInMillis = importedMeta.timestampMillis }
                .get(Calendar.HOUR_OF_DAY)
            launchSilentPhotoRating(
                recordId = recordId,
                photoFile = copied,
                meta = CaptureSceneMeta(
                    hourOfDay = hour,
                    focalLengthMm = importedMeta.focalLengthMm,
                ),
            )
            launchSilentLocationResolve(recordId, copied.absolutePath)
        }
    }

    fun handleBatchAlbumPhotosSelected(selectedPhotos: List<LocalAlbumPhoto>) {
        val batchItems = selectedPhotos
            .distinctBy { if (it.mediaId > 0L) it.mediaId.toString() else it.contentUri }
            .take(DarkroomBatchImportContract.MAX_BATCH_SELECTION)
        if (batchItems.isEmpty() || activeBatchImportJob?.isActive == true) return

        batchImportProgress = BatchImportProgress(
            completedCount = 0,
            totalCount = batchItems.size,
            succeededCount = 0,
            failedCount = 0,
            isRunning = true,
        )

        var currentJob: Job? = null
        currentJob = scope.launch {
            val preflight = withContext(Dispatchers.IO) {
                PhotoStorage.checkStorageForBatchImport(context, photoCount = batchItems.size)
            }
            if (!preflight.canProceed) {
                if (activeBatchImportJob === currentJob) {
                    activeBatchImportJob = null
                }
                batchImportProgress = BatchImportProgress(isRunning = false)
                tactile.haptic(HapticCue.TICK)
                showStorageGuardNotice(
                    preflight.userMessage ?: GalleryScalabilityContract.CRITICAL_BATCH_IMPORT_USER_MESSAGE,
                )
                return@launch
            }
            if (preflight.level == StorageHealthLevel.LOW_WARNING && !preflight.userMessage.isNullOrBlank()) {
                showStorageGuardNotice(preflight.userMessage)
            }
            var succeededCount = 0
            var failedCount = 0
            val importedRecords = mutableListOf<MemoryRecord>()
            val pendingRatings = mutableListOf<Triple<String, File, CaptureSceneMeta>>()
            var finishedNormally = false
            try {
                for ((index, photo) in batchItems.withIndex()) {
                    coroutineContext.ensureActive()
                    val imported = runSuspendCatching {
                        PhotoStorage.importPhotoFromUri(
                            context = context,
                            uri = Uri.parse(photo.contentUri),
                            fallbackTimestampMillis = photo.dateTakenMillis,
                        )
                    }.getOrNull()

                    if (imported != null) {
                        val recordId = UUID.randomUUID().toString()
                        val newRecord = MemoryRecord(
                            id = recordId,
                            photoPath = imported.file.absolutePath,
                            note = "",
                            location = "",
                            timestampMillis = imported.meta.timestampMillis,
                            stampText = imported.meta.stampText,
                            sourceMediaUri = imported.sourceUri,
                        )
                        importedRecords.add(newRecord)
                        succeededCount++
                        val hour = Calendar.getInstance().apply { timeInMillis = imported.meta.timestampMillis }
                            .get(Calendar.HOUR_OF_DAY)
                        pendingRatings.add(
                            Triple(
                                recordId,
                                imported.file,
                                CaptureSceneMeta(
                                    hourOfDay = hour,
                                    focalLengthMm = imported.meta.focalLengthMm,
                                ),
                            ),
                        )
                    } else {
                        failedCount++
                    }

                    batchImportProgress = BatchImportProgress(
                        completedCount = index + 1,
                        totalCount = batchItems.size,
                        succeededCount = succeededCount,
                        failedCount = failedCount,
                        isRunning = true,
                    )
                }
                finishedNormally = true
            } finally {
                if (importedRecords.isNotEmpty()) {
                    val committed = withContext(NonCancellable) {
                        repository.addMemoriesAsync(importedRecords.toList())
                    }
                    applyPersistedStore(committed)
                }
                if (activeBatchImportJob === currentJob) {
                    activeBatchImportJob = null
                }
                batchImportProgress = BatchImportProgress(
                    completedCount = succeededCount + failedCount,
                    totalCount = batchItems.size,
                    succeededCount = succeededCount,
                    failedCount = failedCount,
                    isRunning = false,
                )
                if (pendingRatings.isNotEmpty()) {
                    launchSilentBatchPhotoRating(pendingRatings.toList())
                }
                importedRecords.forEach { rec ->
                    launchSilentLocationResolve(rec.id, rec.photoPath)
                }
                val focusRecord = importedRecords.lastOrNull()
                if (finishedNormally && focusRecord != null) {
                    tactile.playDarkroomDrawerLatch(expanded = false)
                    // 批量导入后对最新一张进入详情页大卡像素针瀑布显影 -> 自动丝滑回架
                    openAutoDevelopInDetail(focusRecord.id)
                }
            }
        }
        activeBatchImportJob = currentJob
    }

    fun enterExhibitDetail(record: MemoryRecord) {
        if (isAlbumDrawerOpen || isPullingDown) return
        if (rootUiState.stage != RootOverlayStage.GALLERY) return
        val nowMs = System.nanoTime() / 1_000_000L
        if (!exhibitNavDebounceGuard.tryAcquire(nowMs)) return
        val targetIndex = SharedElementTransitionContract.resolveReturnDeckIndex(
            records = store.memories,
            returningRecordId = record.id,
            fallbackIndex = galleryIndex,
        )
        detailEntryDeckIndex = targetIndex
        autoDevelopRecordId = null
        dispatchUiEvent(RootUiEvent.SelectDeckIndex(targetIndex))
        val next = dispatchUiEvent(RootUiEvent.OpenExhibit(record.id))
        if (next.stage == RootOverlayStage.EXHIBIT_DETAIL) {
            tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.72f)
        }
    }

    fun switchExhibitInDetail(targetIndex: Int) {
        if (rootUiState.stage != RootOverlayStage.EXHIBIT_DETAIL) return
        val targetRecord = store.memories.getOrNull(targetIndex) ?: return
        if (targetRecord.id == selectedExhibitId) return
        dispatchUiEvent(
            RootUiEvent.SwitchExhibit(
                id = targetRecord.id,
                deckIndex = targetIndex,
            ),
        )
    }

    fun scheduleUndoableExhibitDelete(target: MemoryRecord) {
        val originalIndex = GalleryScalabilityContract.resolveRecordIndexById(memoryIndexMap, target.id) ?: 0
        val nowMs = System.currentTimeMillis()
        val scheduled = ExhibitUndoDeleteContract.schedulePendingDeletion(
            recordId = target.id,
            originalIndex = originalIndex,
            photoPath = target.photoPath,
            nowMs = nowMs,
            windowMs = ExhibitUndoDeleteContract.UNDO_WINDOW_MS,
            existingPending = pendingDeletion,
        )
        // 连续删除多张时立即提交前一张的物理文件清除与原子索引更新，绝不泄漏
        val prevRecordId = scheduled.previousRecordIdToCommitNow
        val prevPath = scheduled.previousPathToCommitNow
        if (prevRecordId != null || prevPath != null) {
            launchCommitDeletionOnIo(
                recordId = prevRecordId.orEmpty(),
                photoPath = prevPath.orEmpty(),
            )
        }

        val remaining = store.memories.filterNot { it.id == target.id }
        store = store.copy(memories = remaining)
        pendingDeletion = scheduled.pending
        pendingDeletedRecord = target

        val nextIndex = SharedElementTransitionContract.resolveReturnDeckIndex(
            records = remaining,
            returningRecordId = target.id,
            fallbackIndex = galleryIndex,
        )
        dispatchUiEvent(RootUiEvent.SelectDeckIndex(nextIndex))
        dispatchUiEvent(
            RootUiEvent.SyncMemoriesCount(
                count = remaining.size,
                existingIds = remaining.map { it.id }.toSet(),
            ),
        )
        exhibitNavDebounceGuard.reset()

        activeUndoTimerJob?.cancel()
        val ticketId = scheduled.pending.recordId
        activeUndoTimerJob = scope.launch {
            delay(ExhibitUndoDeleteContract.UNDO_WINDOW_MS)
            commitPendingDeletionNow(expectedRecordId = ticketId)
        }
    }

    fun undoPendingExhibitDeletion() {
        val currentPending = pendingDeletion ?: return
        val recordToRestore = pendingDeletedRecord ?: return
        activeUndoTimerJob?.cancel()
        activeUndoTimerJob = null
        pendingDeletion = null
        pendingDeletedRecord = null

        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.80f)

        val withoutDup = store.memories.filterNot { it.id == recordToRestore.id }
        val restoreIndex = ExhibitUndoDeleteContract.computeRestoreIndex(
            originalIndex = currentPending.originalIndex,
            currentListSize = withoutDup.size,
        )
        val restoredMemories = ArrayList<MemoryRecord>(withoutDup.size + 1).apply {
            addAll(withoutDup)
            add(restoreIndex, recordToRestore)
        }
        store = store.copy(memories = restoredMemories)
        dispatchUiEvent(RootUiEvent.SelectDeckIndex(restoreIndex))
        dispatchUiEvent(
            RootUiEvent.SyncMemoriesCount(
                count = restoredMemories.size,
                existingIds = restoredMemories.map { it.id }.toSet(),
            ),
        )
        scope.launch {
            val persisted = repository.restoreMemoryAtIndexAsync(
                record = recordToRestore,
                targetIndex = restoreIndex,
            )
            applyPersistedStore(persisted)
        }
    }

    fun returnFromExhibitDetail(
        returningRecordId: String? = selectedExhibitId,
        bypassDebounce: Boolean = false,
    ) {
        if (selectedExhibitId == null) return
        val nowMs = System.nanoTime() / 1_000_000L
        if (!bypassDebounce && !exhibitNavDebounceGuard.tryAcquire(nowMs)) return
        val resolvedIndex = SharedElementTransitionContract.resolveReturnDeckIndex(
            records = store.memories,
            returningRecordId = returningRecordId,
            fallbackIndex = galleryIndex,
        )
        val returnSync = GalleryAndDarkroomFlowCohesionContract.computeDetailReturnDeckSync(
            entryIndex = detailEntryDeckIndex,
            currentDetailIndex = resolvedIndex,
            totalCount = store.memories.size,
            renderTier = craftRenderBudget.tier,
        )
        dispatchUiEvent(RootUiEvent.SelectDeckIndex(returnSync.returnIndex))
        dispatchUiEvent(RootUiEvent.CloseExhibit)
        if (returnSync.shouldPlayReturnDetent) {
            tactile.playDeckCardDetent()
        } else {
            tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.65f)
        }
    }

    // 系统返回键逐级回退：暗房印样抽屉 → PRO_FULLSCREEN → PICO_PORTABLE → 展品详情页飞回展墙
    BackHandler(
        enabled = isAlbumDrawerOpen || cameraMode != CameraFormMode.CLOSED || selectedExhibitId != null
    ) {
        when {
            isAlbumDrawerOpen -> {
                tactile.haptic(HapticCue.TICK)
                closeAlbumDrawer()
            }
            cameraMode == CameraFormMode.PRO_FULLSCREEN && !cameraSession.isCapturing -> {
                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                collapseToPicoCamera()
            }
            cameraMode == CameraFormMode.PICO_PORTABLE && !cameraSession.isCapturing -> {
                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                closeAllCameraForms()
            }
            selectedExhibitId != null -> {
                returnFromExhibitDetail(returningRecordId = selectedExhibitId)
            }
        }
    }

    val screenDensity = remember(context) {
        context.resources.displayMetrics.density.coerceAtLeast(1f)
    }
    val screenHeightPx = remember(context) {
        context.resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(1f)
    }
    val screenWidthPx = remember(context) {
        context.resources.displayMetrics.widthPixels.toFloat().coerceAtLeast(1f)
    }
    val pullRangePx = remember(screenWidthPx, screenHeightPx, screenDensity) {
        val picoRatio = MuseumResponsiveLayoutContract.computePicoHeightRatio(
            viewportWidthDp = screenWidthPx / screenDensity,
            viewportHeightDp = screenHeightPx / screenDensity,
        )
        (screenHeightPx * picoRatio).coerceAtLeast(240f)
    }
    val galleryPullDownOffsetYPxProvider = remember(pullRangePx) {
        {
            DualFormCollapsedContract.computeGalleryFollowOffsetYPx(
                revealProgress = picoOpenAnim.value,
                proExpandProgress = proExpandAnim.value,
                picoBodyHeightPx = pullRangePx,
            )
        }
    }
    val importedSourceUris = remember(store.memories) {
        store.memories.mapNotNull { it.sourceMediaUri }.toSet()
    }
    val importedPhotoIdsBySourceUri = remember(store.memories) {
        buildMap(store.memories.size) {
            for (record in store.memories) {
                val sourceUri = record.sourceMediaUri
                if (!sourceUri.isNullOrBlank()) {
                    putIfAbsent(sourceUri, record.id)
                }
            }
        }
    }

    // 系统状态栏/导航栏动态明暗适配：
    // 明亮奶油首页 / 4×4 相册 / 选片台 / 详情页 / 底部半屏 Pico 相机展开时，屏幕顶部状态栏下方仍为暖奶油亮底，状态栏图标保持深炭灰清晰可读；
    // 仅当全屏深色 Pro 相机展开（或其深色机身扩张覆盖顶部状态栏区域）时，才切换为浅色（白色）状态栏图标。
    val isDarkCameraSurfaceActive by remember(cameraMode) {
        derivedStateOf {
            resolveDarkCameraStatusBarActive(
                cameraMode = cameraMode,
                proExpandProgress = proExpandAnim.value,
            )
        }
    }
    LaunchedEffect(isDarkCameraSurfaceActive) {
        val activity = context as? ComponentActivity ?: return@LaunchedEffect
        val barAppearance = EdgeToEdgeInsetsContract.resolveSystemBarAppearance(
            isDarkGallerySurface = isDarkCameraSurfaceActive,
        )
        WindowInsetsControllerCompat(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = !barAppearance.useLightStatusBarIcons
            isAppearanceLightNavigationBars = !barAppearance.useLightNavigationBarIcons
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. 博物馆展墙 ↔ 展品详情页 Shared Element Transition 共享元素物理飞跃
        val activeExhibitIndex = GalleryScalabilityContract.resolveRecordIndexById(memoryIndexMap, selectedExhibitId)
        val activeExhibitRecord = activeExhibitIndex?.let { store.memories.getOrNull(it) }
        var lastActiveExhibitRecord by remember { mutableStateOf<MemoryRecord?>(null) }
        if (activeExhibitRecord != null) {
            lastActiveExhibitRecord = activeExhibitRecord
        }
        val isShowingExhibitDetail = rootUiState.stage == RootOverlayStage.EXHIBIT_DETAIL && activeExhibitRecord != null
        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = isShowingExhibitDetail,
                transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
                label = "museum_exhibit_shared_transition",
            ) { showDetail ->
                val selectedRecord = if (showDetail) {
                    activeExhibitRecord ?: lastActiveExhibitRecord
                } else {
                    null
                }
                if (selectedRecord == null) {
                    MuseumGalleryScreen(
                        memories = store.memories,
                        currentIndex = galleryIndex,
                        onCurrentIndexChange = { dispatchUiEvent(RootUiEvent.SelectDeckIndex(it)) },
                        dimAmount = 0f,
                        tactile = tactile,
                        tiltXProvider = tiltXProvider,
                        tiltYProvider = tiltYProvider,
                        dimAmountProvider = dimAmountProvider,
                        pullDownOffsetYPxProvider = galleryPullDownOffsetYPxProvider,
                        onSelectExhibit = { record ->
                            enterExhibitDetail(record)
                        },
                        onTriggerPullDownCamera = { openPicoCamera() },
                        onPullDownDragDelta = { _ -> },
                        onPullDownDragEnd = { _ -> },
                        onTriggerPullUpAlbum = { },
                        onPullUpDragDelta = { deltaPx ->
                            if (cameraMode == CameraFormMode.CLOSED && !isAlbumDrawerOpen) {
                                val upwardDeltaPx = -deltaPx
                                val currentPico = picoOpenAnim.value
                                val prevStage2Dp = galleryStage2PullDp
                                if (currentPico >= 0.999f && (prevStage2Dp > 0f || upwardDeltaPx > 0f)) {
                                    // 第二段连续上拉：已拉满底部半屏 Pico Cam 后继续向上拖拽，弹性延展进入全屏专业相机
                                    val nextStage2Dp = (prevStage2Dp + upwardDeltaPx / screenDensity).coerceAtLeast(0f)
                                    if (TwoStagePullDownContract.didCrossProThreshold(prevStage2Dp, nextStage2Dp)) {
                                        tactile.haptic(HapticCue.TICK)
                                    }
                                    galleryStage2PullDp = nextStage2Dp
                                    val nextPro = TwoStagePullDownContract.computeProProgressFromPullDp(nextStage2Dp)
                                    scope.launch {
                                        proExpandAnim.snapTo(nextPro)
                                        if (nextStage2Dp <= 0f && upwardDeltaPx < 0f) {
                                            val backPico = (currentPico + upwardDeltaPx / pullRangePx).coerceIn(0f, 1f)
                                            picoOpenAnim.snapTo(backPico)
                                        }
                                    }
                                } else if (currentPico > 0f || upwardDeltaPx > 0f) {
                                    // 第一段上滑：从主照片墙底部展开半屏朱红 Pico Cam
                                    val rawNext = currentPico + upwardDeltaPx / pullRangePx
                                    val clampedPullProgress = rawNext.coerceIn(0f, 1f)
                                    // 底部上滑手势达 8% 意图阈值时即刻静默预热相机 Provider（已就绪时为零成本幂等空操作）
                                    if (CameraWarmupAndHandoffContract.shouldTriggerGestureIntentPrewarm(clampedPullProgress) &&
                                        cameraSession.hasCameraPermission &&
                                        isAppForeground &&
                                        CameraWarmupAndHandoffContract.shouldTriggerPrewarm(
                                            state = cameraSession.warmupState,
                                            hasCameraPermission = cameraSession.hasCameraPermission,
                                            isAppForeground = isAppForeground,
                                            nowMs = SystemClock.elapsedRealtime(),
                                        )
                                    ) {
                                        scope.launch {
                                            cameraSession.prewarmProviderAsync(
                                                context = context,
                                                isAppForeground = isAppForeground,
                                            )
                                        }
                                    }
                                    if (rawNext > 1f) {
                                        val overflowPx = (rawNext - 1f) * pullRangePx
                                        val nextStage2Dp = (overflowPx / screenDensity).coerceAtLeast(0f)
                                        if (TwoStagePullDownContract.didCrossProThreshold(prevStage2Dp, nextStage2Dp)) {
                                            tactile.haptic(HapticCue.TICK)
                                        }
                                        galleryStage2PullDp = nextStage2Dp
                                        val nextPro = TwoStagePullDownContract.computeProProgressFromPullDp(nextStage2Dp)
                                        scope.launch {
                                            picoOpenAnim.snapTo(1f)
                                            proExpandAnim.snapTo(nextPro)
                                        }
                                    } else {
                                        galleryStage2PullDp = 0f
                                        scope.launch {
                                            if (proExpandAnim.value > 0f) proExpandAnim.snapTo(0f)
                                            picoOpenAnim.snapTo(rawNext.coerceIn(0f, 1f))
                                        }
                                    }
                                }
                            }
                        },
                        onPullUpDragEnd = { velocityY ->
                            if (cameraMode == CameraFormMode.CLOSED) {
                                val finalStage2Dp = galleryStage2PullDp
                                galleryStage2PullDp = 0f
                                val shouldExpandPro = TwoStagePullDownContract.hasReachedProThreshold(finalStage2Dp) ||
                                    proExpandAnim.value >= 0.33f ||
                                    (finalStage2Dp > 12f && velocityY < -TwoStagePullDownContract.STAGE2_FLICK_VELOCITY_THRESHOLD_PX)
                                val shouldOpenPico = velocityY < -520f || (velocityY < 360f && picoOpenAnim.value >= 0.22f)
                                when {
                                    shouldExpandPro -> {
                                        tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                                        expandToProCamera()
                                    }
                                    shouldOpenPico -> {
                                        scope.launch {
                                            proExpandAnim.animateTo(0f, CameraMotionTokens.DualMorphCollapseSpring)
                                        }
                                        openPicoCamera()
                                    }
                                    picoOpenAnim.value > 0f || proExpandAnim.value > 0f -> {
                                        closeAllCameraForms()
                                    }
                                }
                            }
                        },
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this@AnimatedContent,
                        developingRecordId = developingRecordId,
                        developProgress = if (developingRecordId != null) 0.5f else 1f,
                        developProgressProvider = { inFrameDevelopAnim.value },
                        onInterruptDevelop = {
                            interruptInFrameDevelop(DevelopInterruptionTrigger.HORIZONTAL_DECK_SWIPE)
                        },
                        pullDownOffsetYPx = 0f,
                        cameraRevealProgress = maxOf(picoOpenAnim.value, proExpandAnim.value),
                        albumDrawerFraction = albumDrawerAnim.value,
                        pendingDeletion = pendingDeletion,
                        onUndoPendingDeletion = { undoPendingExhibitDeletion() },
                        storageGuardNotice = if (cameraMode == CameraFormMode.CLOSED && !isAlbumDrawerOpen) {
                            storageGuardNotice
                        } else {
                            null
                        },
                        onDismissStorageGuardNotice = { dismissStorageGuardNotice() },
                        craftRenderBudget = craftRenderBudget,
                        motionPolicy = motionPolicy,
                    )
                } else {
                    val exhibitIndex = GalleryScalabilityContract.resolveRecordIndexById(memoryIndexMap, selectedRecord.id) ?: 0
                    val styles = MuseumFrameStyle.entries
                    val frameStyle = styles[exhibitIndex % styles.size]
                    MuseumExhibitDetailScreen(
                        record = selectedRecord,
                        exhibitNumber = exhibitIndex + 1,
                        records = store.memories,
                        totalExhibitCount = store.memories.size,
                        frameStyle = frameStyle,
                        tactile = tactile,
                        autoDevelopAndPutBack = autoDevelopRecordId == selectedRecord.id,
                        tiltXProvider = tiltXProvider,
                        tiltYProvider = tiltYProvider,
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this@AnimatedContent,
                        onSaveRecord = { updated ->
                            val previousRecord = GalleryScalabilityContract
                                .resolveRecordIndexById(memoryIndexMap, updated.id)
                                ?.let { store.memories.getOrNull(it) }
                            if (updated.frameStyle.isNotBlank() && previousRecord?.frameStyle != updated.frameStyle) {
                                persistCameraPreferenceSilently { prefs ->
                                    prefs.copy(preferredFrameMaterialName = updated.frameStyle)
                                }
                            }
                            store = store.copy(
                                memories = store.memories.map { if (it.id == updated.id) updated else it },
                            )
                            scope.launch {
                                applyPersistedStore(repository.updateMemoryAsync(updated))
                            }
                        },
                        onDeleteRecord = { target ->
                            scheduleUndoableExhibitDelete(target)
                        },
                        onNavigateExhibit = { nextIndex ->
                            switchExhibitInDetail(nextIndex)
                        },
                        onBack = {
                            if (autoDevelopRecordId == selectedRecord.id) {
                                autoDevelopRecordId = null
                            }
                            returnFromExhibitDetail(returningRecordId = selectedRecord.id)
                        },
                        craftRenderBudget = craftRenderBudget,
                        motionPolicy = motionPolicy,
                    )
                }
            }
        }

        // 2. 顶部下拉半屏朱红 Pico Cam ↔ 全屏专业机身统一宿主（严格遵循 0.002f 收起零探头契约）
        val showCameraHost by remember(cameraMode) {
            derivedStateOf {
                !DualFormCollapsedContract.shouldHideCollapsedHost(
                    revealProgress = picoOpenAnim.value,
                    proExpandProgress = proExpandAnim.value,
                    isPullingDown = cameraMode != CameraFormMode.CLOSED || galleryStage2PullDp > 0.5f,
                )
            }
        }
        if (showCameraHost) {
            DualFormCameraHost(
                cameraMode = cameraMode,
                picoOpenAnim = picoOpenAnim,
                proExpandAnim = proExpandAnim,
                session = cameraSession,
                memories = store.memories,
                tactile = tactile,
                tiltXProvider = tiltXProvider,
                tiltYProvider = tiltYProvider,
                renderTier = craftRenderBudget.tier,
                onClose = { closeAllCameraForms() },
                onExpandToPro = { expandToProCamera() },
                onCollapseToPico = { collapseToPicoCamera() },
                onPhotoCaptured = { photoFile -> handlePhotoCaptured(photoFile) },
                externalStage2PullDp = galleryStage2PullDp,
                onPreflightCaptureStorage = { PhotoStorage.checkStorageForCapture(context) },
                onStorageGuardNotice = { msg -> showStorageGuardNotice(msg) },
                onCameraPreferenceChanged = { transform ->
                    persistCameraPreferenceSilently(transform)
                },
                importedSourceUris = importedSourceUris,
                batchImportProgress = batchImportProgress,
                onSelectAlbumPhoto = { uri, dateTakenMillis ->
                    handleAlbumPhotoSelected(uri, dateTakenMillis)
                },
                onBatchImportAlbumPhotos = { selectedPhotos ->
                    handleBatchAlbumPhotosSelected(selectedPhotos)
                },
                onCancelBatchImport = {
                    cancelBatchImport()
                },
            )
        }

        // 4. 相机或暗房抽屉开启态下的顶层深黑磨砂低空间提示微胶囊（Edge-to-Edge 安全区避让）
        if (cameraMode != CameraFormMode.CLOSED || isAlbumDrawerOpen) {
            val rootDensity = LocalDensity.current
            val navBarBottomDp = with(rootDensity) { WindowInsets.navigationBars.getBottom(this).toDp().value }
            MuseumStorageGuardCapsuleHost(
                message = storageGuardNotice,
                onDismiss = { dismissStorageGuardNotice() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(60f)
                    .padding(
                        start = 20.dp,
                        end = 20.dp,
                        bottom = (navBarBottomDp + 28f).dp,
                    ),
            )
        }
    }
}

internal const val PRO_CAMERA_STATUS_BAR_DARK_THRESHOLD: Float = 0.68f

/**
 * 判定顶部系统状态栏是否被深色专业相机机身覆盖：
 * - 仅当全屏深色 [CameraFormMode.PRO_FULLSCREEN] 展开，或上拉形变进度 [proExpandProgress] 超过 [PRO_CAMERA_STATUS_BAR_DARK_THRESHOLD]
 *   使深色 Pro 机身接近/覆盖顶部状态栏时返回 `true`（切浅色/白色状态栏图标）；
 * - 底部半屏 [CameraFormMode.PICO_PORTABLE] 展开时，屏幕上半部仍露出暖奶油亮色画廊/相册，严格返回 `false`（保持深色清晰可读状态栏图标）。
 */
internal fun resolveDarkCameraStatusBarActive(
    cameraMode: CameraFormMode,
    proExpandProgress: Float,
): Boolean {
    if (cameraMode == CameraFormMode.PRO_FULLSCREEN) return true
    return proExpandProgress.isFinite() && proExpandProgress > PRO_CAMERA_STATUS_BAR_DARK_THRESHOLD
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun readSystemAnimatorDurationScale(context: Context): Float {
    return runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE,
        )
    }.getOrDefault(ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE)
}
