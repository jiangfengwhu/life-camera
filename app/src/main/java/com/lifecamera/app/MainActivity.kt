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
import com.lifecamera.app.ui.camera.CameraBackOverlay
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
    val note: String,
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

    DisposableEffect(tactile) {
        onDispose { tactile.release() }
    }

    LaunchedEffect(store.settings) {
        tactile.soundEnabled = store.settings.soundEnabled
        tactile.hapticsEnabled = store.settings.hapticsEnabled
    }

    val gyroTilt by rememberGyroTilt(enabled = store.settings.gyroEnabled)

    // Continuous reversible 3D spring Animatables (zero fadeIn/fadeOut/Crossfade)
    val cameraAnim = remember { Animatable(0f) }
    val relicBoxAnim = remember { Animatable(0f) }
    val watchAnim = remember { Animatable(0f) }

    var cameraOpen by remember { mutableStateOf(false) }
    var relicBoxOpen by remember { mutableStateOf(false) }
    var watchOpen by remember { mutableStateOf(false) }
    var pendingDevelop by remember { mutableStateOf<PendingDevelopSession?>(null) }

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

    BackHandler(enabled = cameraOpen || relicBoxOpen || watchOpen) {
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
            cameraOpen -> {
                tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                cameraOpen = false
                animateOverlay(cameraAnim, 0f)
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
            onOpenCamera = {
                tactile.feedback(MechanicalSound.SHUTTER_CLACK, HapticCue.CLICK, volume = 0.75f)
                cameraOpen = true
                animateOverlay(cameraAnim, 1f)
            },
            onOpenWatch = {
                tactile.feedback(MechanicalSound.DIAL_TICK, HapticCue.CLICK)
                watchOpen = true
                animateOverlay(watchAnim, 1f)
            },
        )

        // 2. 3D Mechanical Camera Backplate (CameraX embedded viewfinder)
        if (cameraOpen || cameraAnim.value > 0.01f) {
            CameraBackOverlay(
                openProgress = cameraAnim.value,
                tactile = tactile,
                tiltX = gyroTilt.x,
                tiltY = gyroTilt.y,
                onClose = {
                    cameraOpen = false
                    animateOverlay(cameraAnim, 0f)
                },
                onPhotoReady = { photoFile, note ->
                    val unlockedIds = store.unlockedBadges.map { it.badgeId }.toSet()
                    val matched = MomentMatcher.match(
                        note = note,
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
                        note = note,
                        matchedMoment = matched,
                    )
                },
            )
        }

        // 3. Darkroom Chemical Development & 3D Brass Stamp Reveal
        val session = pendingDevelop
        if (session != null) {
            DarkroomDevelopOverlay(
                photoFile = session.photoFile,
                note = session.note,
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
                        note = session.note,
                        location = "",
                        timestampMillis = System.currentTimeMillis(),
                        badgeId = session.matchedMoment.id,
                    )
                    store = repository.addMemory(record)
                    pendingDevelop = null
                    cameraOpen = false
                    animateOverlay(cameraAnim, 0f)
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
