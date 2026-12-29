package com.lifecamera.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.audio.rememberGyroTilt
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.MemoryRepository
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.data.MomentManifestLoader
import com.lifecamera.app.data.MomentMatcher
import com.lifecamera.app.ui.camera.CameraFormMode
import com.lifecamera.app.ui.camera.CameraHardwareSession
import com.lifecamera.app.ui.camera.CameraSurfaceOwner
import com.lifecamera.app.ui.camera.DualFormCameraHost
import com.lifecamera.app.ui.camera.motion.CameraMotionTokens
import com.lifecamera.app.ui.camera.rememberCameraHardwareSession
import com.lifecamera.app.ui.darkroom.DarkroomDevelopOverlay
import com.lifecamera.app.ui.museum.MuseumGalleryScreen
import com.lifecamera.app.ui.relicbox.RelicBoxOverlay
import com.lifecamera.app.ui.theme.LifeCameraTheme
import com.lifecamera.app.ui.watch.AstrolabeWatchOverlay
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

class MainActivity : ComponentActivity() {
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
        setContent {
            LifeCameraTheme {
                LifeCameraRoot()
            }
        }
    }
}

private data class PendingDevelopSession(
    val photoFile: File,
    val stampText: String,
    val matchedMoment: MomentDefinition,
)

@Composable
fun LifeCameraRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val repository = remember { MemoryRepository.create(context) }
    val catalog = remember { MomentManifestLoader.loadFromAssets(context) }
    val catalogById = remember(catalog) { catalog.associateBy { it.id } }

    var store by remember { mutableStateOf(repository.load()) }
    val tactile = remember { TactileEngine(context) }
    val cameraSession = rememberCameraHardwareSession(context)

    DisposableEffect(tactile) {
        onDispose {
            cameraSession.releaseCurrentBinding()
            tactile.release()
        }
    }

    LaunchedEffect(store.settings) {
        tactile.soundEnabled = store.settings.soundEnabled
        tactile.hapticsEnabled = store.settings.hapticsEnabled
    }

    val gyroTilt by rememberGyroTilt(enabled = store.settings.gyroEnabled)

    // 三段连续物理弹簧状态机：CLOSED (stage = 0f) ↔ PICO_PORTABLE (stage = 0.52f) ↔ PRO_FULLSCREEN (stage = 1.0f)
    val picoOpenAnim = remember { Animatable(0f) }
    val proExpandAnim = remember { Animatable(0f) }
    val relicBoxAnim = remember { Animatable(0f) }
    val watchAnim = remember { Animatable(0f) }

    var cameraMode by remember { mutableStateOf(CameraFormMode.CLOSED) }
    var relicBoxOpen by remember { mutableStateOf(false) }
    var watchOpen by remember { mutableStateOf(false) }
    var pendingDevelop by remember { mutableStateOf<PendingDevelopSession?>(null) }

    // 连续三段形态进度（0f = 展厅闭态，0.52f = 半屏朱红便携机身，1.0f = 全屏专业机身）
    val isPullingDown = picoOpenAnim.value > 0.02f
    val museumDimAmount = (picoOpenAnim.value.coerceIn(0f, 1f) * 0.22f)

    // 深色专业机身（#1F1C20）下状态栏图标自动切白，切回便携形态或博物馆展厅时恢复浅色背景对应的深色图标
    val hostView = LocalView.current
    val isProFullscreen = cameraMode == CameraFormMode.PRO_FULLSCREEN
    DisposableEffect(hostView, isProFullscreen) {
        val window = hostView.context.findActivity()?.window
        if (window != null) {
            WindowInsetsControllerCompat(window, hostView).isAppearanceLightStatusBars = !isProFullscreen
        }
        onDispose { }
    }

    // 单一共享活 Surface 绑定门控：下拉跟手、PICO 与 PRO 形态切换全程维持 SHARED 令牌，零解绑零黑帧
    LaunchedEffect(cameraMode, isPullingDown, pendingDevelop != null) {
        val nextOwner = when {
            pendingDevelop != null -> CameraSurfaceOwner.NONE
            cameraMode != CameraFormMode.CLOSED || isPullingDown -> CameraSurfaceOwner.SHARED
            else -> CameraSurfaceOwner.NONE
        }
        cameraSession.updateActiveOwner(nextOwner)
    }

    fun animateOverlay(anim: Animatable<Float, *>, target: Float) {
        scope.launch {
            anim.animateTo(
                targetValue = target,
                animationSpec = spring(
                    dampingRatio = if (target > 0.5f) 0.78f else 0.86f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
    }

    fun openPicoCamera() {
        tactile.feedback(MechanicalSound.SHUTTER_CLACK, HapticCue.CLICK, volume = 0.75f)
        cameraMode = CameraFormMode.PICO_PORTABLE
        scope.launch {
            picoOpenAnim.animateTo(1f, CameraMotionTokens.PicoEntrySpring)
        }
    }

    fun expandToProCamera() {
        cameraMode = CameraFormMode.PRO_FULLSCREEN
        scope.launch {
            launch { picoOpenAnim.animateTo(1f, CameraMotionTokens.PicoEntrySpring) }
            launch { proExpandAnim.animateTo(1f, CameraMotionTokens.DualMorphExpandSpring) }
        }
    }

    fun collapseToPicoCamera() {
        cameraMode = CameraFormMode.PICO_PORTABLE
        scope.launch {
            proExpandAnim.animateTo(0f, CameraMotionTokens.DualMorphCollapseSpring)
        }
    }

    fun closeAllCameraForms() {
        cameraMode = CameraFormMode.CLOSED
        scope.launch {
            launch { proExpandAnim.animateTo(0f, CameraMotionTokens.DualMorphCollapseSpring) }
            launch { picoOpenAnim.animateTo(0f, CameraMotionTokens.PicoRetractSpring) }
        }
    }

    fun handlePhotoCaptured(photoFile: File) {
        val unlockedIds = store.unlockedBadges.map { it.badgeId }.toSet()
        val matched = MomentMatcher.match(
            note = "",
            location = "",
            catalog = catalog,
            alreadyUnlockedIds = unlockedIds,
        ) ?: MomentDefinition(
            id = "moment_default",
            title = "初遇瞬间",
            albedoAsset = "badges/first_steps_albedo.png",
        )
        pendingDevelop = PendingDevelopSession(
            photoFile = photoFile,
            stampText = cameraSession.formatPhotoStamp(System.currentTimeMillis()),
            matchedMoment = matched,
        )
    }

    // 系统返回键逐级回退：PRO_FULLSCREEN → PICO_PORTABLE → CLOSED
    BackHandler(enabled = cameraMode != CameraFormMode.CLOSED || relicBoxOpen || watchOpen) {
        when {
            watchOpen -> {
                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                watchOpen = false
                animateOverlay(watchAnim, 0f)
            }
            relicBoxOpen -> {
                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                relicBoxOpen = false
                animateOverlay(relicBoxAnim, 0f)
            }
            cameraMode == CameraFormMode.PRO_FULLSCREEN && !cameraSession.isCapturing -> {
                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                collapseToPicoCamera()
            }
            cameraMode == CameraFormMode.PICO_PORTABLE && !cameraSession.isCapturing -> {
                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                closeAllCameraForms()
            }
        }
    }

    val pullRangePx = remember(context) {
        (context.resources.displayMetrics.heightPixels * 0.42f).coerceAtLeast(320f)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. 沉浸式艺术博物馆展厅主空间（全 App 零底部导航栏，支持顶部下拉唤起半屏 Pico Cam）
        MuseumGalleryScreen(
            memories = store.memories,
            catalogById = catalogById,
            unlockedBadgeCount = store.unlockedBadges.size,
            dimAmount = museumDimAmount,
            tactile = tactile,
            tiltX = gyroTilt.x,
            tiltY = gyroTilt.y,
            onOpenRelicBox = {
                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                relicBoxOpen = true
                animateOverlay(relicBoxAnim, 1f)
            },
            onOpenWatch = {
                tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK)
                watchOpen = true
                animateOverlay(watchAnim, 1f)
            },
            onTriggerPullDownCamera = { openPicoCamera() },
            onPullDownDragDelta = { deltaPx ->
                if (cameraMode == CameraFormMode.CLOSED && !relicBoxOpen && !watchOpen) {
                    val next = (picoOpenAnim.value + deltaPx / pullRangePx).coerceIn(0f, 1f)
                    scope.launch { picoOpenAnim.snapTo(next) }
                }
            },
            onPullDownDragEnd = {
                if (cameraMode == CameraFormMode.CLOSED) {
                    if (picoOpenAnim.value >= 0.22f) {
                        openPicoCamera()
                    } else if (picoOpenAnim.value > 0f) {
                        scope.launch {
                            picoOpenAnim.animateTo(0f, CameraMotionTokens.PicoRetractSpring)
                        }
                    }
                }
            },
        )

        // 2. 顶部下拉半屏朱红 Pico Cam ↔ 全屏专业机身统一宿主（单一活取景器，零黑帧、零淡入淡出）
        if (cameraMode != CameraFormMode.CLOSED || picoOpenAnim.value > 0.01f || proExpandAnim.value > 0.01f) {
            DualFormCameraHost(
                cameraMode = cameraMode,
                picoOpenAnim = picoOpenAnim,
                proExpandAnim = proExpandAnim,
                session = cameraSession,
                memories = store.memories,
                tactile = tactile,
                onClose = { closeAllCameraForms() },
                onExpandToPro = { expandToProCamera() },
                onCollapseToPico = { collapseToPicoCamera() },
                onPhotoCaptured = { photoFile -> handlePhotoCaptured(photoFile) },
            )
        }

        // 3. 阳光显影与拍立得吐片落印浮层（纯摄影钢印，零文字输入，收藏后直接装裱上墙）
        val session = pendingDevelop
        if (session != null) {
            DarkroomDevelopOverlay(
                photoFile = session.photoFile,
                stampText = session.stampText,
                matchedMoment = session.matchedMoment,
                tactile = tactile,
                tiltX = gyroTilt.x,
                tiltY = gyroTilt.y,
                onDiscard = {
                    runCatching { session.photoFile.delete() }
                    pendingDevelop = null
                },
                onCollectToAlbum = {
                    val record = MemoryRecord(
                        id = UUID.randomUUID().toString(),
                        photoPath = session.photoFile.absolutePath,
                        note = "",
                        location = "",
                        timestampMillis = System.currentTimeMillis(),
                        badgeId = session.matchedMoment.id,
                        stampText = session.stampText,
                    )
                    store = repository.addMemory(record)
                    pendingDevelop = null
                    closeAllCameraForms()
                },
            )
        }

        // 4. 胡桃木徽章匣与 3D 金属浮雕徽章鉴赏浮层
        if (relicBoxOpen || relicBoxAnim.value > 0.01f) {
            RelicBoxOverlay(
                openProgress = relicBoxAnim.value,
                unlockedBadges = store.unlockedBadges,
                catalogById = catalogById,
                tactile = tactile,
                tiltX = gyroTilt.x,
                tiltY = gyroTilt.y,
                onClose = {
                    relicBoxOpen = false
                    animateOverlay(relicBoxAnim, 0f)
                },
            )
        }

        // 5. 星盘怀表设置浮层
        if (watchOpen || watchAnim.value > 0.01f) {
            AstrolabeWatchOverlay(
                openProgress = watchAnim.value,
                settings = store.settings,
                tactile = tactile,
                tiltX = gyroTilt.x,
                tiltY = gyroTilt.y,
                onUpdateSettings = { updated ->
                    store = repository.updateSettings(updated)
                },
                onClearRecords = {
                    store = repository.clearAllRecords()
                },
                onClose = {
                    watchOpen = false
                    animateOverlay(watchAnim, 0f)
                },
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
