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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.audio.rememberGyroTilt
import com.lifecamera.app.data.BadgeRarity
import com.lifecamera.app.data.CaptureSceneMeta
import com.lifecamera.app.data.ImageFeatureExtractor
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.MemoryRepository
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.data.MomentManifestLoader
import com.lifecamera.app.data.SceneBadgeDecisionEngine
import com.lifecamera.app.data.SceneDecisionResult
import com.lifecamera.app.ui.camera.CameraFormMode
import com.lifecamera.app.ui.camera.CameraSurfaceOwner
import com.lifecamera.app.ui.camera.DualFormCameraHost
import com.lifecamera.app.ui.camera.DualFormCollapsedContract
import com.lifecamera.app.ui.camera.TwoStagePullDownContract
import com.lifecamera.app.ui.camera.computeDualFormLayoutMetrics
import com.lifecamera.app.ui.camera.motion.CameraMotionTokens
import com.lifecamera.app.ui.camera.rememberCameraHardwareSession
import com.lifecamera.app.ui.ceremony.SceneBadgeCeremonyOverlay
import com.lifecamera.app.ui.darkroom.DarkroomDevelopOverlay
import com.lifecamera.app.ui.museum.MuseumExhibitDetailScreen
import com.lifecamera.app.ui.museum.MuseumFrameStyle
import com.lifecamera.app.ui.museum.MuseumGalleryScreen
import com.lifecamera.app.ui.relicbox.RelicBoxOverlay
import com.lifecamera.app.ui.theme.LifeCameraTheme
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.io.File
import java.util.Calendar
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
    val captureTimeMillis: Long,
    val decisionDeferred: Deferred<SceneDecisionResult>,
)

private data class ActiveCeremonyState(
    val scene: MomentDefinition,
    val rarity: BadgeRarity,
)

@OptIn(ExperimentalSharedTransitionApi::class)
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

    // 音效、触觉反馈与陀螺仪默认全开（已移除设置页）
    LaunchedEffect(tactile) {
        tactile.soundEnabled = true
        tactile.hapticsEnabled = true
    }

    val gyroTilt by rememberGyroTilt(enabled = true)

    // 三段连续物理弹簧状态机：CLOSED ↔ PICO_PORTABLE ↔ PRO_FULLSCREEN
    val picoOpenAnim = remember { Animatable(0f) }
    val proExpandAnim = remember { Animatable(0f) }
    val relicBoxAnim = remember { Animatable(0f) }

    var cameraMode by remember { mutableStateOf(CameraFormMode.CLOSED) }
    var relicBoxOpen by remember { mutableStateOf(false) }
    var pendingDevelop by remember { mutableStateOf<PendingDevelopSession?>(null) }
    var activeCeremony by remember { mutableStateOf<ActiveCeremonyState?>(null) }
    var selectedExhibitId by remember { mutableStateOf<String?>(null) }
    var galleryIndex by remember { mutableIntStateOf(0) }
    var brassBadgeAnchorInRoot by remember { mutableStateOf<Offset?>(null) }
    var brassBadgePulseNonce by remember { mutableIntStateOf(0) }
    // 从主照片墙一口气两段式深拉时的第二段溢出距离（dp）与第一像素实时下拉标记
    var galleryStage2PullDp by remember { mutableFloatStateOf(0f) }
    var isGalleryPullingDown by remember { mutableStateOf(false) }

    val isPullingDown = isGalleryPullingDown || picoOpenAnim.value > DualFormCollapsedContract.COLLAPSED_HIDE_THRESHOLD
    val museumDimAmount = (picoOpenAnim.value.coerceIn(0f, 1f) * 0.22f)

    // Android 15 Edge-to-Edge 系统栏明暗完整覆盖：
    // 暗房显影页（pendingDevelop != null）为浅奶白纸面，需保持深色系统栏图标；
    // 仅在非暗房页且处于半屏朱红 Pico Cam、专业机身或暗场仪式舞台时启用浅色图标
    val hostView = LocalView.current
    val useLightStatusIcons = pendingDevelop == null && (
        cameraMode != CameraFormMode.CLOSED ||
            picoOpenAnim.value > 0.35f ||
            activeCeremony != null
    )
    val useLightNavIcons = pendingDevelop == null && (
        cameraMode == CameraFormMode.PRO_FULLSCREEN ||
            activeCeremony != null
    )
    DisposableEffect(hostView, useLightStatusIcons, useLightNavIcons) {
        val window = hostView.context.findActivity()?.window
        if (window != null) {
            val controller = WindowInsetsControllerCompat(window, hostView)
            controller.isAppearanceLightStatusBars = !useLightStatusIcons
            controller.isAppearanceLightNavigationBars = !useLightNavIcons
        }
        onDispose { }
    }

    // 单一共享活 Surface 绑定门控：下拉跟手、PICO 与 PRO 形态切换全程维持 SHARED 令牌
    LaunchedEffect(cameraMode, isPullingDown, pendingDevelop != null, activeCeremony != null) {
        val nextOwner = when {
            pendingDevelop != null || activeCeremony != null -> CameraSurfaceOwner.NONE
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
        val nowMillis = System.currentTimeMillis()
        val unlockedIds = store.unlockedBadges.map { it.badgeId }.toSet()
        val hour = Calendar.getInstance().apply { timeInMillis = nowMillis }.get(Calendar.HOUR_OF_DAY)
        val meta = CaptureSceneMeta(
            hourOfDay = hour,
            zoomRatio = cameraSession.zoomRatio,
            filmStyleCode = cameraSession.currentStyle.code,
            useFrontCamera = cameraSession.useFrontCamera,
            flashEnabled = cameraSession.flashEnabled,
        )
        // 拍照完成后立即在后台 Dispatchers.Default 提取 14 维视觉特征并执行端侧场景决策
        val decisionDeferred = scope.async(Dispatchers.Default) {
            val features = ImageFeatureExtractor.extractFromFile(photoFile)
                ?: return@async SceneDecisionResult.NoMatch
            SceneBadgeDecisionEngine.evaluate(
                features = features,
                meta = meta,
                scenes = catalog,
                unlockedIds = unlockedIds,
            )
        }
        pendingDevelop = PendingDevelopSession(
            photoFile = photoFile,
            stampText = cameraSession.formatPhotoStamp(nowMillis),
            captureTimeMillis = nowMillis,
            decisionDeferred = decisionDeferred,
        )
    }

    // 系统返回键逐级回退：浮层 → PRO_FULLSCREEN → PICO_PORTABLE → 展品详情页飞回展墙
    BackHandler(
        enabled = activeCeremony == null &&
            (cameraMode != CameraFormMode.CLOSED || relicBoxOpen || selectedExhibitId != null)
    ) {
        when {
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
            selectedExhibitId != null -> {
                tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.65f)
                selectedExhibitId = null
            }
        }
    }

    val screenDensity = remember(context) {
        context.resources.displayMetrics.density.coerceAtLeast(1f)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val localDensity = LocalDensity.current
        val statusBarTopDp = with(localDensity) { WindowInsets.statusBars.getTop(this).toDp() }
        val navBarBottomDp = with(localDensity) { WindowInsets.navigationBars.getBottom(this).toDp() }
        val picoBodyHeightPx = with(localDensity) {
            computeDualFormLayoutMetrics(
                screenW = maxWidth,
                screenH = maxHeight,
                statusBarTopDp = statusBarTopDp,
                navBarBottomDp = navBarBottomDp,
            ).picoBodyHeightDp.toPx()
        }.coerceAtLeast(1f)
        val galleryRevealOffsetPx = DualFormCollapsedContract.computeGalleryAvoidanceTranslationYPx(
            revealProgress = picoOpenAnim.value,
            picoBodyHeightPx = picoBodyHeightPx,
        )

        // 1. 博物馆展墙 ↔ 展品详情页 Shared Element Transition 共享元素物理飞跃
        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = selectedExhibitId,
                transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
                label = "museum_exhibit_shared_transition",
            ) { targetExhibitId ->
                val selectedRecord = targetExhibitId?.let { id ->
                    store.memories.firstOrNull { it.id == id }
                }
                if (selectedRecord == null) {
                    MuseumGalleryScreen(
                        memories = store.memories,
                        catalogById = catalogById,
                        unlockedBadgeCount = store.unlockedBadges.size,
                        currentIndex = galleryIndex,
                        onCurrentIndexChange = { galleryIndex = it },
                        dimAmount = museumDimAmount,
                        cameraRevealOffsetPx = galleryRevealOffsetPx,
                        tactile = tactile,
                        tiltX = gyroTilt.x,
                        tiltY = gyroTilt.y,
                        onOpenRelicBox = {
                            tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK)
                            relicBoxOpen = true
                            animateOverlay(relicBoxAnim, 1f)
                        },
                        onSelectExhibit = { record ->
                            if (cameraMode == CameraFormMode.CLOSED && !relicBoxOpen && activeCeremony == null) {
                                tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.CLICK, volume = 0.72f)
                                selectedExhibitId = record.id
                            }
                        },
                        onTriggerPullDownCamera = { openPicoCamera() },
                        onPullDownDragDelta = { deltaPx ->
                            if (cameraMode == CameraFormMode.CLOSED && !relicBoxOpen && activeCeremony == null) {
                                val currentPico = picoOpenAnim.value
                                val prevStage2Dp = galleryStage2PullDp
                                if (currentPico >= 0.999f && (prevStage2Dp > 0f || deltaPx > 0f)) {
                                    isGalleryPullingDown = true
                                    // 第二段连续下拉：已拉满迷你 Pico Cam 后继续向下拖拽，弹性延展进入专业相机
                                    val nextStage2Dp = (prevStage2Dp + deltaPx / screenDensity).coerceAtLeast(0f)
                                    if (TwoStagePullDownContract.didCrossProThreshold(prevStage2Dp, nextStage2Dp)) {
                                        tactile.haptic(HapticCue.TICK)
                                    }
                                    galleryStage2PullDp = nextStage2Dp
                                    val nextPro = TwoStagePullDownContract.computeProProgressFromPullDp(nextStage2Dp)
                                    scope.launch {
                                        proExpandAnim.snapTo(nextPro)
                                        if (nextStage2Dp <= 0f && deltaPx < 0f) {
                                            val backPico = (currentPico + deltaPx / picoBodyHeightPx).coerceIn(0f, 1f)
                                            picoOpenAnim.snapTo(backPico)
                                        }
                                    }
                                } else if (currentPico > 0f || deltaPx > 0f) {
                                    isGalleryPullingDown = true
                                    // 第一段 1:1 下拉：revealProgress = pullDownPx / picoBodyHeightPx，第一像素起机身与画廊无缝贴合同步
                                    val rawNext = currentPico + deltaPx / picoBodyHeightPx
                                    if (rawNext > 1f) {
                                        val overflowPx = (rawNext - 1f) * picoBodyHeightPx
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
                        onPullDownDragEnd = { velocityY ->
                            isGalleryPullingDown = false
                            if (cameraMode == CameraFormMode.CLOSED) {
                                val finalStage2Dp = galleryStage2PullDp
                                galleryStage2PullDp = 0f
                                val shouldExpandPro = TwoStagePullDownContract.hasReachedProThreshold(finalStage2Dp) ||
                                    proExpandAnim.value >= 0.33f ||
                                    (finalStage2Dp > 12f && velocityY > TwoStagePullDownContract.STAGE2_FLICK_VELOCITY_THRESHOLD_PX)
                                val shouldOpenPico = velocityY > 520f || (velocityY > -360f && picoOpenAnim.value >= 0.22f)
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
                                        scope.launch {
                                            launch { proExpandAnim.animateTo(0f, CameraMotionTokens.DualMorphCollapseSpring) }
                                            launch { picoOpenAnim.animateTo(0f, CameraMotionTokens.PicoRetractSpring) }
                                        }
                                    }
                                }
                            }
                        },
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this@AnimatedContent,
                        onBrassBadgeAnchorChanged = { anchor -> brassBadgeAnchorInRoot = anchor },
                        brassBadgePulseNonce = brassBadgePulseNonce,
                    )
                } else {
                    val exhibitIndex = store.memories.indexOfFirst { it.id == selectedRecord.id }.coerceAtLeast(0)
                    val styles = MuseumFrameStyle.entries
                    val frameStyle = styles[exhibitIndex % styles.size]
                    MuseumExhibitDetailScreen(
                        record = selectedRecord,
                        exhibitNumber = exhibitIndex + 1,
                        frameStyle = frameStyle,
                        moment = selectedRecord.badgeId?.let { catalogById[it] },
                        tactile = tactile,
                        tiltX = gyroTilt.x,
                        tiltY = gyroTilt.y,
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this@AnimatedContent,
                        onSaveRecord = { updated ->
                            store = repository.updateMemory(updated)
                        },
                        onDeleteRecord = { target ->
                            store = repository.deleteMemory(target.id)
                            galleryIndex = galleryIndex.coerceAtMost((store.memories.size - 1).coerceAtLeast(0))
                            selectedExhibitId = null
                        },
                        onBack = {
                            tactile.feedback(MechanicalSound.PAPER_FLIP, HapticCue.TICK, volume = 0.65f)
                            selectedExhibitId = null
                        },
                    )
                }
            }
        }

        // 2. 顶部下拉迷你朱红 Pico Cam ↔ 全屏专业机身统一宿主（严格遵循 0.002f 收起零探头与第一像素 1:1 探出契约）
        val showCameraHost = !DualFormCollapsedContract.shouldHideCollapsedHost(
            revealProgress = picoOpenAnim.value,
            proExpandProgress = proExpandAnim.value,
            isPullingDown = cameraMode != CameraFormMode.CLOSED || isGalleryPullingDown || galleryStage2PullDp > 0.5f,
        )
        if (showCameraHost) {
            DualFormCameraHost(
                cameraMode = cameraMode,
                picoOpenAnim = picoOpenAnim,
                proExpandAnim = proExpandAnim,
                session = cameraSession,
                memories = store.memories,
                tactile = tactile,
                tiltX = gyroTilt.x,
                tiltY = gyroTilt.y,
                onClose = { closeAllCameraForms() },
                onExpandToPro = { expandToProCamera() },
                onCollapseToPico = { collapseToPicoCamera() },
                onPhotoCaptured = { photoFile -> handlePhotoCaptured(photoFile) },
                externalStage2PullDp = galleryStage2PullDp,
                externalPullingDown = isGalleryPullingDown,
            )
        }

        // 3. 纯摄影阳光显影与拍立得吐片浮层（显影完成后自动顺滑挂上主照片墙，零多余点击）
        val session = pendingDevelop
        if (session != null) {
            DarkroomDevelopOverlay(
                photoFile = session.photoFile,
                stampText = session.stampText,
                tactile = tactile,
                tiltX = gyroTilt.x,
                tiltY = gyroTilt.y,
                onAutoMountToWall = {
                    scope.launch {
                        val decision = runCatching { session.decisionDeferred.await() }
                            .getOrDefault(SceneDecisionResult.NoMatch)
                        val resolvedBadgeId: String? = when (decision) {
                            is SceneDecisionResult.FirstUnlock -> decision.scene.id
                            is SceneDecisionResult.AlreadyOwned -> decision.scene.id
                            SceneDecisionResult.NoMatch -> null
                        }
                        val record = MemoryRecord(
                            id = UUID.randomUUID().toString(),
                            photoPath = session.photoFile.absolutePath,
                            note = "",
                            location = "",
                            timestampMillis = session.captureTimeMillis,
                            badgeId = resolvedBadgeId,
                            stampText = session.stampText,
                        )
                        store = repository.addMemory(record)
                        galleryIndex = 0
                        selectedExhibitId = null
                        pendingDevelop = null
                        closeAllCameraForms()

                        if (decision is SceneDecisionResult.FirstUnlock) {
                            activeCeremony = ActiveCeremonyState(
                                scene = decision.scene,
                                rarity = decision.rarity,
                            )
                        }
                    }
                },
            )
        }

        // 4. 场景徽章同构分色获取仪式浮层（仅在 FirstUnlock 时触发）
        val ceremony = activeCeremony
        if (ceremony != null) {
            SceneBadgeCeremonyOverlay(
                scene = ceremony.scene,
                rarity = ceremony.rarity,
                tactile = tactile,
                tiltX = gyroTilt.x,
                tiltY = gyroTilt.y,
                targetBadgeAnchor = brassBadgeAnchorInRoot,
                onArriveTarget = { brassBadgePulseNonce++ },
                onComplete = { activeCeremony = null },
            )
        }

        // 5. 奶白亚克力我的徽章收藏盒与 3D 金属浮雕徽章鉴赏浮层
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
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
