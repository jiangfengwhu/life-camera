package com.lifecamera.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import com.lifecamera.app.ui.camera.NotBoringCameraScreen
import com.lifecamera.app.ui.camera.PicoCamPortableOverlay
import com.lifecamera.app.ui.camera.rememberCameraHardwareSession
import com.lifecamera.app.ui.darkroom.DarkroomDevelopOverlay
import com.lifecamera.app.ui.desk.WalnutDeskScreen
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

    // 连续可逆 3D 物理弹簧转场状态（零渐隐转场）
    val picoAnim = remember { Animatable(0f) }
    val proAnim = remember { Animatable(0f) }
    val relicBoxAnim = remember { Animatable(0f) }
    val watchAnim = remember { Animatable(0f) }

    var cameraMode by remember { mutableStateOf(CameraFormMode.CLOSED) }
    var relicBoxOpen by remember { mutableStateOf(false) }
    var watchOpen by remember { mutableStateOf(false) }
    var pendingDevelop by remember { mutableStateOf<PendingDevelopSession?>(null) }

    // 单活 Surface 绑定门控：根据当前双形态状态安全交接 CameraX，避免双 PreviewView 抢占黑屏
    LaunchedEffect(cameraMode, pendingDevelop != null) {
        val nextOwner = when {
            pendingDevelop != null -> CameraSurfaceOwner.NONE
            cameraMode == CameraFormMode.PRO_FULLSCREEN -> CameraSurfaceOwner.PRO
            cameraMode == CameraFormMode.PICO_PORTABLE -> CameraSurfaceOwner.PICO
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
        animateOverlay(picoAnim, 1f)
    }

    fun expandToProCamera() {
        cameraMode = CameraFormMode.PRO_FULLSCREEN
        animateOverlay(proAnim, 1f)
    }

    fun collapseToPicoCamera() {
        cameraMode = CameraFormMode.PICO_PORTABLE
        animateOverlay(proAnim, 0f)
    }

    fun closeAllCameraForms() {
        cameraMode = CameraFormMode.CLOSED
        animateOverlay(proAnim, 0f)
        animateOverlay(picoAnim, 0f)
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

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. 极净暖瓷画廊工作台主屏
        WalnutDeskScreen(
            memories = store.memories,
            catalogById = catalogById,
            unlockedBadgeCount = store.unlockedBadges.size,
            tactile = tactile,
            tiltX = gyroTilt.x,
            tiltY = gyroTilt.y,
            onOpenRelicBox = {
                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                relicBoxOpen = true
                animateOverlay(relicBoxAnim, 1f)
            },
            onOpenCamera = { openPicoCamera() },
            onOpenWatch = {
                tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK)
                watchOpen = true
                animateOverlay(watchAnim, 1f)
            },
        )

        // 2A. 形态 A：Pico Cam 便携入口（朱红注塑机身 + 双重 1:1 光学黑取景器 + 底部暗梅黑即影托盘）
        if (cameraMode != CameraFormMode.CLOSED || picoAnim.value > 0.01f) {
            PicoCamPortableOverlay(
                openProgress = picoAnim.value,
                session = cameraSession,
                memories = store.memories,
                tactile = tactile,
                onClose = { closeAllCameraForms() },
                onExpandToPro = { expandToProCamera() },
                onPhotoCaptured = { photoFile -> handlePhotoCaptured(photoFile) },
            )
        }

        // 2B. 形态 B：(Not Boring) Camera 全屏专业机身（哑光黑曜石 CNC + 3D 电光紫/琥珀橙滚轮 + 3:4 取景器）
        if (cameraMode == CameraFormMode.PRO_FULLSCREEN || proAnim.value > 0.01f) {
            NotBoringCameraScreen(
                openProgress = proAnim.value,
                session = cameraSession,
                tactile = tactile,
                onCollapseToPico = { collapseToPicoCamera() },
                onPhotoCaptured = { photoFile -> handlePhotoCaptured(photoFile) },
            )
        }

        // 3. 阳光显影与拍立得吐片落印浮层（纯摄影钢印，零文字输入）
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
                    )
                    store = repository.addMemory(record)
                    pendingDevelop = null
                    closeAllCameraForms()
                },
            )
        }

        // 4. Walnut Relic Box & 3D Medallion Inspector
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

        // 5. Astrolabe Pocket Watch (Settings)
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
