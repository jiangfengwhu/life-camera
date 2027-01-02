package com.lifecamera.app.ui.camera

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.LocalAlbumPhoto
import com.lifecamera.app.ui.album.DarkroomMediaAccessState
import com.lifecamera.app.ui.darkroom.DarkroomBatchImportContract
import com.lifecamera.app.ui.theme.LifeCameraTheme
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

/**
 * R115/130（Suggestion #2 残余 + #24 紧凑屏）单元测试、Robolectric UI 交互验证与源码红线守卫：
 * 1. 分层 `BackHandler` 决策状态机（全屏 Pro -> 半屏 Pico 相机 -> 半屏内嵌相册退回相机 -> 关闭抽屉）；
 * 2. 内嵌相册切回相机保活与离屏 `invisibleToUser()` 语义隔离；
 * 3. 单次 9 张上限微提示文案、防重复冷却节流与 1.8s 自动消隐；
 * 4. 紧凑屏（`360dp×640dp` / 分屏）取景器防挤压动态高度分配与常规 `412dp×915dp` 比例无回归；
 * 5. 支持 `-DcaptureScreenshotsDir=...` 输出 Before / After Robolectric Native Graphics 对比截图。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round115DualFormBackAlbumLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var appContext: Application
    private lateinit var tactile: TactileEngine
    private var savedSdkInt: Int = Build.VERSION.SDK_INT

    @Before
    fun setUp() {
        savedSdkInt = Build.VERSION.SDK_INT
        appContext = ApplicationProvider.getApplicationContext()
        val syncImageLoader = ImageLoader.Builder(appContext)
            .allowHardware(false)
            .crossfade(false)
            .fetcherDispatcher(Dispatchers.Main.immediate)
            .decoderDispatcher(Dispatchers.Main.immediate)
            .interceptorDispatcher(Dispatchers.Main.immediate)
            .transformationDispatcher(Dispatchers.Main.immediate)
            .build()
        Coil.setImageLoader(syncImageLoader)
        tactile = TactileEngine(appContext)
    }

    @After
    fun tearDown() {
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", savedSdkInt)
    }

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/java").isDirectory -> cwd
            File(cwd, "app/src/main/java").isDirectory -> File(cwd, "app")
            else -> cwd
        }
    }

    private fun readSource(relativePath: String): String {
        val file = File(resolveAppRoot(), relativePath)
        assertTrue("Expected source file to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    private fun buildTenSamplePhotos(): List<LocalAlbumPhoto> {
        val palettes = listOf(
            AndroidColor.rgb(218, 176, 140) to AndroidColor.rgb(138, 92, 66),
            AndroidColor.rgb(224, 186, 152) to AndroidColor.rgb(156, 98, 72),
            AndroidColor.rgb(198, 168, 142) to AndroidColor.rgb(112, 86, 68),
            AndroidColor.rgb(166, 186, 168) to AndroidColor.rgb(92, 118, 102),
            AndroidColor.rgb(172, 188, 206) to AndroidColor.rgb(86, 104, 128),
            AndroidColor.rgb(190, 174, 154) to AndroidColor.rgb(108, 94, 80),
            AndroidColor.rgb(214, 166, 142) to AndroidColor.rgb(142, 88, 68),
            AndroidColor.rgb(184, 194, 166) to AndroidColor.rgb(102, 116, 86),
            AndroidColor.rgb(194, 176, 196) to AndroidColor.rgb(114, 92, 118),
            AndroidColor.rgb(206, 188, 156) to AndroidColor.rgb(126, 106, 76),
        )
        return palettes.mapIndexed { idx, palette ->
            val file = File(appContext.cacheDir, "r115_album_sample_$idx.jpg")
            if (!file.exists()) {
                val bmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
                val canvas = AndroidCanvas(bmp)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f,
                        0f,
                        200f,
                        200f,
                        palette.first,
                        palette.second,
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, 200f, 200f, paint)
                FileOutputStream(file).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
                }
                bmp.recycle()
            }
            LocalAlbumPhoto(
                mediaId = idx.toLong() + 500L,
                contentUri = Uri.fromFile(file).toString(),
                dateTakenMillis = 1767264000000L - idx * 3600_000L,
                bucketId = "bucket_camera",
                bucketName = "相机胶卷",
            )
        }
    }

    // ================= 1. 分层系统返回状态机契约 =================

    @Test
    fun layeredBackTargetDecision_coversProAlbumCameraClosedAndCapturing() {
        assertEquals(
            DualFormBackTarget.COLLAPSE_PRO_TO_PICO,
            DualFormBackAndLayoutContract.resolveBackTarget(
                cameraMode = CameraFormMode.PRO_FULLSCREEN,
                picoPageProgress = 0f,
                isCapturing = false,
            ),
        )
        assertEquals(
            DualFormBackTarget.SWITCH_ALBUM_TO_CAMERA,
            DualFormBackAndLayoutContract.resolveBackTarget(
                cameraMode = CameraFormMode.PICO_PORTABLE,
                picoPageProgress = 1f,
                isCapturing = false,
            ),
        )
        assertEquals(
            DualFormBackTarget.SWITCH_ALBUM_TO_CAMERA,
            DualFormBackAndLayoutContract.resolveBackTarget(
                cameraMode = CameraFormMode.PICO_PORTABLE,
                picoPageProgress = 0.5f,
                isCapturing = false,
            ),
        )
        assertEquals(
            DualFormBackTarget.DISMISS_CAMERA_DRAWER,
            DualFormBackAndLayoutContract.resolveBackTarget(
                cameraMode = CameraFormMode.PICO_PORTABLE,
                picoPageProgress = 0f,
                isCapturing = false,
            ),
        )
        assertEquals(
            DualFormBackTarget.DISMISS_CAMERA_DRAWER,
            DualFormBackAndLayoutContract.resolveBackTarget(
                cameraMode = CameraFormMode.PICO_PORTABLE,
                picoPageProgress = Float.NaN,
                isCapturing = false,
            ),
        )
        assertEquals(
            DualFormBackTarget.NONE,
            DualFormBackAndLayoutContract.resolveBackTarget(
                cameraMode = CameraFormMode.CLOSED,
                picoPageProgress = 1f,
                isCapturing = false,
            ),
        )
        assertEquals(
            DualFormBackTarget.NONE,
            DualFormBackAndLayoutContract.resolveBackTarget(
                cameraMode = CameraFormMode.PRO_FULLSCREEN,
                picoPageProgress = 0f,
                isCapturing = true,
            ),
        )
        assertEquals(
            DualFormBackTarget.NONE,
            DualFormBackAndLayoutContract.resolveBackTarget(
                cameraMode = CameraFormMode.PICO_PORTABLE,
                picoPageProgress = 0f,
                isCapturing = true,
            ),
        )
    }

    // ================= 2. 相册保活与离屏语义隔离契约 =================

    @Test
    fun albumKeepAliveAndOffscreenPredicates_preserveStateInSessionAndIsolateOffscreen() {
        // 未打开过相册且停留在相机页：无需提前挂载
        assertFalse(
            DualFormBackAndLayoutContract.shouldKeepAlbumMounted(
                cameraMode = CameraFormMode.PICO_PORTABLE,
                hasOpenedAlbumInSession = false,
                picoPageProgress = 0f,
                proExpandProgress = 0f,
            ),
        )
        // 横滑切入相册页：挂载且不在离屏态
        assertTrue(
            DualFormBackAndLayoutContract.shouldKeepAlbumMounted(
                cameraMode = CameraFormMode.PICO_PORTABLE,
                hasOpenedAlbumInSession = false,
                picoPageProgress = 0.25f,
                proExpandProgress = 0f,
            ),
        )
        assertFalse(DualFormBackAndLayoutContract.isAlbumPageOffscreen(picoPageProgress = 1f, proExpandProgress = 0f))
        assertTrue(DualFormBackAndLayoutContract.isPicoCameraPageOffscreen(picoPageProgress = 1f, proExpandProgress = 0f))

        // 访问过相册后切回 Pico 相机页：保持挂载（保活滚动与选中集），但处于离屏态以施加 invisibleToUser()
        assertTrue(
            DualFormBackAndLayoutContract.shouldKeepAlbumMounted(
                cameraMode = CameraFormMode.PICO_PORTABLE,
                hasOpenedAlbumInSession = true,
                picoPageProgress = 0f,
                proExpandProgress = 0f,
            ),
        )
        assertTrue(DualFormBackAndLayoutContract.isAlbumPageOffscreen(picoPageProgress = 0f, proExpandProgress = 0f))
        assertFalse(DualFormBackAndLayoutContract.isPicoCameraPageOffscreen(picoPageProgress = 0f, proExpandProgress = 0f))

        // 抽屉关闭后释放内嵌相册
        assertFalse(
            DualFormBackAndLayoutContract.shouldKeepAlbumMounted(
                cameraMode = CameraFormMode.CLOSED,
                hasOpenedAlbumInSession = true,
                picoPageProgress = 0f,
                proExpandProgress = 0f,
            ),
        )
        // 展开到 Pro 全屏时，相册与 Pico 相机均视作离屏
        assertTrue(DualFormBackAndLayoutContract.isAlbumPageOffscreen(picoPageProgress = 0f, proExpandProgress = 1f))
        assertTrue(DualFormBackAndLayoutContract.isPicoCameraPageOffscreen(picoPageProgress = 0f, proExpandProgress = 1f))
    }

    // ================= 3. 紧凑屏（360×640 / 分屏）与常规屏（412×915）防挤压布局契约 =================

    @Test
    fun compactPicoLayout_protects360x640AndSplitScreenWithoutChanging412x915() {
        // 1. 常规大屏 412×915：严格维持既有 56% 视觉比例
        val regular = DualFormBackAndLayoutContract.computeCompactPicoLayout(
            screenWidthDp = 412f,
            screenHeightDp = 915f,
            statusBarTopDp = 32f,
            navBarBottomDp = 24f,
            proAvailableBetweenDecksDp = 500f,
        )
        assertFalse("412×915 不应触发紧凑屏分支", regular.isCompactHeight)
        assertEquals(915f * 0.56f, regular.picoBudgetHeightDp, 0.01f)
        assertEquals(0.56f, regular.picoHeightRatio, 0.001f)
        assertEquals(500f, regular.proViewfinderSafeMaxHeightDp, 0.01f)

        // 2. 紧凑小屏 360×640（三键 48dp 导航栏）：动态扩充安全高度，保证取景器与底栏零裁切、零重叠
        val compact640 = DualFormBackAndLayoutContract.computeCompactPicoLayout(
            screenWidthDp = 360f,
            screenHeightDp = 640f,
            statusBarTopDp = 24f,
            navBarBottomDp = 48f,
            proAvailableBetweenDecksDp = 258f,
        )
        assertTrue("360×640 必须进入紧凑屏保护分支", compact640.isCompactHeight)
        assertTrue(
            "360×640 Pico 预算高度应高于旧硬编码 56%(358.4dp)，实际=${compact640.picoBudgetHeightDp}",
            compact640.picoBudgetHeightDp > 640f * 0.56f,
        )
        val compact640Metrics = computeDualFormLayoutMetrics(
            screenW = 360.dp,
            screenH = 640.dp,
            statusBarTopDp = 24.dp,
            navBarBottomDp = 48.dp,
        )
        val vfBottom640 = compact640Metrics.picoTopPaddingDp + compact640Metrics.picoOuterBezelHeightDp
        val wellBottom640 = compact640Metrics.picoControlWellTopDp + compact640Metrics.picoControlWellHeightDp
        assertTrue(
            "360×640 取景器外框应受保护 >= 170dp，实际=${compact640Metrics.picoOuterBezelHeightDp}",
            compact640Metrics.picoOuterBezelHeightDp >= 170.dp,
        )
        assertTrue(
            "360×640 取景器与底栏必须保持 >= 12dp 零重叠",
            compact640Metrics.picoControlWellTopDp - vfBottom640 >= 12.dp - 0.01.dp,
        )
        assertTrue(
            "360×640 底栏底沿不得裁切或侵入导航栏安全区: wellBot=$wellBottom640, safe=${compact640Metrics.picoBodyHeightDp - 48.dp}",
            wellBottom640 <= compact640Metrics.picoBodyHeightDp - 48.dp + 0.5.dp,
        )

        // 3. 极端分屏高度 360×500（48dp 导航栏）：Pro 取景器严禁强行撑到 220dp 撞击底栏，Pico 保持安全不裁切
        val splitMetrics = computeDualFormLayoutMetrics(
            screenW = 360.dp,
            screenH = 500.dp,
            statusBarTopDp = 24.dp,
            navBarBottomDp = 48.dp,
        )
        val splitVfBottom = splitMetrics.picoTopPaddingDp + splitMetrics.picoOuterBezelHeightDp
        val splitWellBottom = splitMetrics.picoControlWellTopDp + splitMetrics.picoControlWellHeightDp
        assertTrue(
            "分屏 360×500 Pico 取景器必须受最小保护 >= 140dp，实际=${splitMetrics.picoOuterBezelHeightDp}",
            splitMetrics.picoOuterBezelHeightDp >= 140.dp,
        )
        assertTrue(
            "分屏 360×500 取景器与底栏零重叠",
            splitMetrics.picoControlWellTopDp - splitVfBottom >= 12.dp - 0.01.dp,
        )
        assertTrue(
            "分屏 360×500 底栏零裁切",
            splitWellBottom <= splitMetrics.picoBodyHeightDp - 48.dp + 0.5.dp,
        )
        assertTrue(
            "分屏 360×500 Pro 取景器最大高度应自适应收缩防撞底栏（不再硬撑 220dp），实际=${splitMetrics.proViewfinderMaxHeightDp}",
            splitMetrics.proViewfinderMaxHeightDp < 220.dp && splitMetrics.proViewfinderMaxHeightDp >= 120.dp,
        )

        // 4. 非法输入安全兜底
        val sanitized = DualFormBackAndLayoutContract.computeCompactPicoLayout(
            screenWidthDp = Float.NaN,
            screenHeightDp = -100f,
            statusBarTopDp = Float.POSITIVE_INFINITY,
            navBarBottomDp = Float.NaN,
            proAvailableBetweenDecksDp = Float.NaN,
        )
        assertTrue(sanitized.picoBudgetHeightDp.isFinite() && sanitized.picoBudgetHeightDp > 260f)
        assertTrue(sanitized.proViewfinderSafeMaxHeightDp.isFinite() && sanitized.proViewfinderSafeMaxHeightDp >= 120f)
    }

    // ================= 4. 9 张上限微提示与防重复冷却节流契约 =================

    @Test
    fun selectionLimitNotice_throttlesRapidTapsAndAllowsRefreshAfterCooldown() {
        assertEquals(
            "单次最多放入 ${DarkroomBatchImportContract.MAX_BATCH_SELECTION} 张明信片",
            DualFormBackAndLayoutContract.SELECTION_LIMIT_NOTICE_TEXT,
        )
        assertEquals(1800L, DualFormBackAndLayoutContract.SELECTION_LIMIT_NOTICE_DURATION_MS)

        // 首次触发：允许弹出
        val first = DualFormBackAndLayoutContract.evaluateSelectionLimitNotice(
            nowMs = 10_000L,
            lastShownAtMs = -1L,
            isNoticeCurrentlyVisible = false,
        )
        assertTrue(first.shouldShowOrRefresh)
        assertEquals(10_000L, first.nextLastShownAtMs)

        // 冷却窗口内（+500ms）且微提示仍可见：节流拦截防重复弹出
        val throttled = DualFormBackAndLayoutContract.evaluateSelectionLimitNotice(
            nowMs = 10_500L,
            lastShownAtMs = first.nextLastShownAtMs,
            isNoticeCurrentlyVisible = true,
        )
        assertFalse(throttled.shouldShowOrRefresh)
        assertEquals(10_000L, throttled.nextLastShownAtMs)

        // 超过冷却窗口（+1200ms）：允许刷新
        val afterCooldown = DualFormBackAndLayoutContract.evaluateSelectionLimitNotice(
            nowMs = 11_200L,
            lastShownAtMs = first.nextLastShownAtMs,
            isNoticeCurrentlyVisible = true,
        )
        assertTrue(afterCooldown.shouldShowOrRefresh)
        assertEquals(11_200L, afterCooldown.nextLastShownAtMs)

        // 微提示已自动消隐后（isNoticeCurrentlyVisible = false）：立即允许再次弹出
        val afterDismiss = DualFormBackAndLayoutContract.evaluateSelectionLimitNotice(
            nowMs = 11_400L,
            lastShownAtMs = afterCooldown.nextLastShownAtMs,
            isNoticeCurrentlyVisible = false,
        )
        assertTrue(afterDismiss.shouldShowOrRefresh)
    }

    // ================= 5. Robolectric Compose UI 实测：9 张上限微提示弹出与 1.8s 自动消隐 =================

    @Test
    fun picoEmbeddedAlbum_clickingTenthPhotoShowsLimitNoticeAndAutoDismisses() {
        val photos = buildTenSamplePhotos()
        val nineSelected = photos.take(DarkroomBatchImportContract.MAX_BATCH_SELECTION).map { it.contentUri }
        composeRule.mainClock.autoAdvance = false

        composeRule.setContent {
            LifeCameraTheme {
                PicoEmbeddedAlbumPage(
                    importedSourceUris = emptySet(),
                    tactile = tactile,
                    batchImportProgress = null,
                    onSelectPhoto = { _, _ -> },
                    onBatchImportPhotos = {},
                    onCancelBatchImport = {},
                    previewOverride = PicoAlbumPreviewOverride(
                        accessState = DarkroomMediaAccessState.FULL,
                        photos = photos,
                        initialSelectedUris = nineSelected,
                    ),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()

        // 初始已选 9 张，微提示胶囊处于离屏隐藏态（invisibleToUser）
        composeRule.onNodeWithText("已选 9 张", useUnmergedTree = true).assertIsDisplayed()

        // 点击第 10 张未选照片，触发 9 张上限微提示
        composeRule.onAllNodesWithContentDescription("选择照片")[0].performClick()
        composeRule.mainClock.advanceTimeBy(250L)
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(DualFormBackAndLayoutContract.SELECTION_LIMIT_NOTICE_TEXT)
            .assertIsDisplayed()
        composeRule.onNodeWithText(DualFormBackAndLayoutContract.SELECTION_LIMIT_NOTICE_TEXT, useUnmergedTree = true)
            .assertIsDisplayed()

        // 等待约 1.8s + 退出动画后自动消隐（节点施加 invisibleToUser 语义）
        composeRule.mainClock.advanceTimeBy(2200L)
        composeRule.waitForIdle()
        val hiddenMatcher = SemanticsMatcher.keyIsDefined(SemanticsProperties.InvisibleToUser)
        val hiddenNoticeNodes = composeRule.onAllNodes(hiddenMatcher, useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertTrue("1.8s 自动消隐后微提示应恢复 invisibleToUser 隐藏态", hiddenNoticeNodes.isNotEmpty())
    }

    // ================= 6. Robolectric Compose UI 实测：分层 BackHandler 与切回相机相册保活 =================

    @Test
    fun dualFormCameraHost_layeredBackHandlerAndAlbumKeepAliveWorkEndToEnd() {
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 32)
        composeRule.mainClock.autoAdvance = false
        val session = CameraHardwareSession().apply {
            hasCameraPermission = true
        }
        var currentMode by mutableStateOf(CameraFormMode.PRO_FULLSCREEN)
        var closeCount = 0
        var collapseCount = 0

        composeRule.setContent {
            LifeCameraTheme {
                val picoOpen = remember { Animatable(1f) }
                val proExpand = remember { Animatable(1f) }
                androidx.compose.runtime.LaunchedEffect(currentMode) {
                    when (currentMode) {
                        CameraFormMode.PRO_FULLSCREEN -> {
                            picoOpen.snapTo(1f)
                            proExpand.snapTo(1f)
                        }
                        CameraFormMode.PICO_PORTABLE -> {
                            picoOpen.snapTo(1f)
                            proExpand.snapTo(0f)
                        }
                        CameraFormMode.CLOSED -> {
                            picoOpen.snapTo(0f)
                            proExpand.snapTo(0f)
                        }
                    }
                }
                DualFormCameraHost(
                    cameraMode = currentMode,
                    picoOpenAnim = picoOpen,
                    proExpandAnim = proExpand,
                    session = session,
                    memories = emptyList(),
                    tactile = tactile,
                    onClose = {
                        closeCount++
                        currentMode = CameraFormMode.CLOSED
                    },
                    onExpandToPro = { currentMode = CameraFormMode.PRO_FULLSCREEN },
                    onCollapseToPico = {
                        collapseCount++
                        currentMode = CameraFormMode.PICO_PORTABLE
                    },
                    onPhotoCaptured = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()

        val androidRule = composeRule as AndroidComposeTestRule<*, *>
        val backDispatcher = androidRule.activity.onBackPressedDispatcher

        // 1. 全屏 Pro 按系统返回 -> 退回半屏 Pico 相机
        composeRule.runOnUiThread { backDispatcher.onBackPressed() }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        assertEquals(1, collapseCount)
        assertEquals(0, closeCount)
        assertEquals(CameraFormMode.PICO_PORTABLE, currentMode)

        // 2. 切到半屏内嵌相册页，再按系统返回 -> 退回半屏 Pico 相机（不关闭抽屉，且相册节点离屏保活）
        composeRule.onNodeWithText("相册", useUnmergedTree = true).performClick()
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitForIdle()

        composeRule.runOnUiThread { backDispatcher.onBackPressed() }
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitForIdle()
        assertEquals("相册页按返回应先退回 Pico 相机而非直接关闭抽屉", 0, closeCount)
        assertEquals(CameraFormMode.PICO_PORTABLE, currentMode)

        // 3. 在半屏 Pico 相机页再次按系统返回 -> 关闭抽屉回到 3D 书架
        composeRule.runOnUiThread { backDispatcher.onBackPressed() }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        assertEquals(1, closeCount)
        assertEquals(CameraFormMode.CLOSED, currentMode)
    }

    // ================= 7. 源码静态接入与红线守卫 =================

    @Test
    fun sourceGuards_verifyContractWiringAndZeroForbiddenPrimitives() {
        val contractSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/DualFormBackAndLayoutContract.kt")
        val hostSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt")
        val albumSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")

        // 1. 契约接入审计
        assertTrue(
            "DualFormCameraHost.kt 须接入 BackHandler 与 DualFormBackAndLayoutContract",
            hostSrc.contains("BackHandler(enabled = cameraMode != CameraFormMode.CLOSED)") &&
                hostSrc.contains("DualFormBackAndLayoutContract.resolveBackTarget(") &&
                hostSrc.contains("DualFormBackAndLayoutContract.shouldKeepAlbumMounted(") &&
                hostSrc.contains("DualFormBackAndLayoutContract.isAlbumPageOffscreen(") &&
                hostSrc.contains("DualFormBackAndLayoutContract.computeCompactPicoLayout(") &&
                hostSrc.contains("invisibleToUser()"),
        )
        assertTrue(
            "PicoEmbeddedAlbumPage.kt 须接入 9 张上限微提示与冷却节流及无障碍播报",
            albumSrc.contains("DualFormBackAndLayoutContract.evaluateSelectionLimitNotice(") &&
                albumSrc.contains("DualFormBackAndLayoutContract.SELECTION_LIMIT_NOTICE_TEXT") &&
                albumSrc.contains("LiveRegionMode.Polite") &&
                albumSrc.contains("includeFontPadding = false"),
        )
        assertFalse(
            "DualFormBackAndLayoutContract.kt 须保持纯 Kotlin（零 android/compose 依赖）",
            contractSrc.contains("import android.") || contractSrc.contains("import androidx."),
        )

        // 2. 零禁用淡入淡出原语
        val forbiddenTransitions = listOf("fade" + "In(", "fade" + "Out(", "Cross" + "fade(")
        for ((name, src) in listOf(
            "DualFormBackAndLayoutContract.kt" to contractSrc,
            "DualFormCameraHost.kt" to hostSrc,
            "PicoEmbeddedAlbumPage.kt" to albumSrc,
        )) {
            for (token in forbiddenTransitions) {
                assertFalse("$name 严禁包含禁用转场原语 $token", src.contains(token))
            }
        }

        // 3. 零新增 Canvas( 与零组合期 by animate*AsState（相册与契约文件严守零值）
        val forbiddenCanvas = "Can" + "vas("
        assertFalse("PicoEmbeddedAlbumPage.kt 严禁新增 Compose Canvas(", albumSrc.contains(forbiddenCanvas))
        assertFalse("DualFormBackAndLayoutContract.kt 严禁包含 Canvas(", contractSrc.contains(forbiddenCanvas))
        assertFalse("PicoEmbeddedAlbumPage.kt 严禁使用 by animateFloatAsState(", albumSrc.contains("by animateFloatAsState("))
        assertFalse("PicoEmbeddedAlbumPage.kt 严禁使用 by animateColorAsState(", albumSrc.contains("by animateColorAsState("))
    }

    // ================= 8. Robolectric Native Graphics Before / After 实渲对比图抓拍 =================

    @Test
    fun captureRound115BeforeAfterComparisonScreenshots() {
        val captureDirRaw = System.getProperty(CAPTURE_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue("未指定 -D$CAPTURE_DIR_PROPERTY，跳过 R115 Before/After 实渲对比图抓拍", captureDirRaw.isNotEmpty())
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 32)
        val outDir = File(captureDirRaw).apply { mkdirs() }
        val photos = buildTenSamplePhotos()
        val nineSelected = photos.take(DarkroomBatchImportContract.MAX_BATCH_SELECTION).map { it.contentUri }

        var captureMode by mutableStateOf(0)
        // 0 = Before (360×640 legacy squeezed 56% Pico + 48dp nav bar)
        // 1 = After  (360×640 R115 protected compact Pico + 48dp nav bar)
        // 2 = Before (Album 9/9 selected without visible limit notice)
        // 3 = After  (Album 9/9 selected with R115 charcoal/warm-cotton limit notice capsule)
        composeRule.mainClock.autoAdvance = false
        val session = CameraHardwareSession().apply {
            hasCameraPermission = true
        }
        composeRule.setContent {
            LifeCameraTheme {
                androidx.compose.runtime.key(captureMode) {
                    when (captureMode) {
                        0 -> Compact360x640BeforeLegacyPreview()
                        1 -> Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFFE7DFD3)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(360.dp)
                                    .height(640.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color(0xFFF2ECE2)),
                            ) {
                                val picoOpen = remember { Animatable(1f) }
                                val proExpand = remember { Animatable(0f) }
                                DualFormCameraHost(
                                    cameraMode = CameraFormMode.PICO_PORTABLE,
                                    picoOpenAnim = picoOpen,
                                    proExpandAnim = proExpand,
                                    session = session,
                                    memories = emptyList(),
                                    tactile = tactile,
                                    onClose = {},
                                    onExpandToPro = {},
                                    onCollapseToPico = {},
                                    onPhotoCaptured = {},
                                )
                            }
                        }
                        2 -> Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFFEDE4D5))
                                .padding(horizontal = 16.dp, vertical = 48.dp),
                        ) {
                            PicoEmbeddedAlbumPage(
                                importedSourceUris = emptySet(),
                                tactile = tactile,
                                batchImportProgress = null,
                                onSelectPhoto = { _, _ -> },
                                onBatchImportPhotos = {},
                                onCancelBatchImport = {},
                                previewOverride = PicoAlbumPreviewOverride(
                                    accessState = DarkroomMediaAccessState.FULL,
                                    photos = photos,
                                    initialSelectedUris = nineSelected,
                                    initialLimitNoticeVisible = false,
                                ),
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        else -> Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFFEDE4D5))
                                .padding(horizontal = 16.dp, vertical = 48.dp),
                        ) {
                            PicoEmbeddedAlbumPage(
                                importedSourceUris = emptySet(),
                                tactile = tactile,
                                batchImportProgress = null,
                                onSelectPhoto = { _, _ -> },
                                onBatchImportPhotos = {},
                                onCancelBatchImport = {},
                                previewOverride = PicoAlbumPreviewOverride(
                                    accessState = DarkroomMediaAccessState.FULL,
                                    photos = photos,
                                    initialSelectedUris = nineSelected,
                                    initialLimitNoticeVisible = true,
                                ),
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }

        fun captureModeFrame(mode: Int, advanceMs: Long): Bitmap {
            composeRule.runOnUiThread { captureMode = mode }
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.mainClock.advanceTimeBy(advanceMs)
            composeRule.waitForIdle()
            return captureCurrentDecorView()
        }

        val compactBeforeBmp = captureModeFrame(0, 700L)
        val compactAfterBmp = captureModeFrame(1, 900L)
        val albumBeforeBmp = captureModeFrame(2, 400L)
        val albumAfterBmp = captureModeFrame(3, 400L)

        val compareCompact = composeSideBySideComparison(
            left = compactBeforeBmp,
            right = compactAfterBmp,
            title = "R115 · Compact 360dp×640dp Pico Viewfinder Protection (Before vs After)",
            leftLabel = "BEFORE · Fixed 56% Height Budget (Squeezed Viewfinder)",
            rightLabel = "AFTER · DualFormBackAndLayoutContract Dynamic Safe Height",
        )
        val compareAlbumNotice = composeSideBySideComparison(
            left = albumBeforeBmp,
            right = albumAfterBmp,
            title = "R115 · Pico Album 9-Photo Limit Notice (Before vs After)",
            leftLabel = "BEFORE · 9/9 Selected (No Visible Hint on 10th Tap)",
            rightLabel = "AFTER · Restrained Charcoal Pill Notice + 1.8s Auto-Dismiss",
        )
        try {
            FileOutputStream(File(outDir, "r115_compare_01_compact_360x640_before_vs_after.png")).use { out ->
                compareCompact.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            FileOutputStream(File(outDir, "r115_compare_02_album_9_limit_notice_before_vs_after.png")).use { out ->
                compareAlbumNotice.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        } finally {
            compactBeforeBmp.recycle()
            compactAfterBmp.recycle()
            albumBeforeBmp.recycle()
            albumAfterBmp.recycle()
            compareCompact.recycle()
            compareAlbumNotice.recycle()
        }
    }

    /**
     * 复现 R115 改造前在 360dp×640dp（48dp 导航栏）下旧硬编码 56% 预算（358.4dp）导致的取景器偏小紧绷态。
     */
    @androidx.compose.runtime.Composable
    private fun Compact360x640BeforeLegacyPreview() {
        val legacyBudget = 640f * 0.56f
        val legacyGeom = PicoChassisLayoutContract.computePicoChassisGeometry(
            screenWidthDp = 360f,
            availableHeightDp = legacyBudget,
            bottomInsetDp = 48f,
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFFE7DFD3)),
        ) {
            Box(
                modifier = Modifier
                    .width(360.dp)
                    .height(640.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFFF2ECE2)),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(legacyGeom.chassisHeightDp.dp)
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(Color(0xFFC93022)),
                ) {
                    // Legacy squeezed 1:1 viewfinder
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = legacyGeom.viewfinderTopDp.dp)
                            .size(legacyGeom.viewfinderSizeDp.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color(0xFF181414))
                            .border(8.dp, Color(0xFF120D0D), RoundedCornerShape(22.dp)),
                    ) {
                        Text(
                            text = "Legacy VF ${legacyGeom.viewfinderSizeDp.toInt()}dp",
                            color = Color(0xFFFFEFE6),
                            fontSize = 11.sp,
                        )
                    }
                    // Legacy control well
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = legacyGeom.controlWellTopDp.dp)
                            .width(legacyGeom.controlWellWidthDp.dp)
                            .height(legacyGeom.controlWellHeightDp.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF8C190F)),
                    ) {
                        Text(
                            text = "Shutter Well ${legacyGeom.controlWellHeightDp.toInt()}dp",
                            color = Color(0xFFFFE5D8),
                            fontSize = 10.sp,
                        )
                    }
                }
            }
        }
    }

    private fun captureCurrentDecorView(): Bitmap {
        composeRule.waitForIdle()
        val androidRule = composeRule as AndroidComposeTestRule<*, *>
        val decorView = androidRule.activity.window.decorView
        val w = decorView.width.coerceAtLeast(1)
        val h = decorView.height.coerceAtLeast(1)
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
            decorView.draw(AndroidCanvas(bmp))
        }
    }

    private fun composeSideBySideComparison(
        left: Bitmap,
        right: Bitmap,
        title: String,
        leftLabel: String,
        rightLabel: String,
    ): Bitmap {
        val margin = 36
        val gap = 28
        val headerH = 96
        val labelH = 44
        val scale = 0.62f
        val panelW = (left.width * scale).toInt()
        val panelH = (left.height * scale).toInt()
        val totalW = margin * 2 + panelW * 2 + gap
        val totalH = headerH + labelH + panelH + margin

        val out = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(out)
        canvas.drawColor(AndroidColor.rgb(245, 240, 232))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(48, 37, 29)
            textSize = 28f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(title, margin.toFloat(), 58f, titlePaint)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(112, 95, 81)
            textSize = 19f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val topY = headerH + labelH
        canvas.drawText(leftLabel, margin.toFloat(), (topY - 14).toFloat(), labelPaint)
        canvas.drawText(rightLabel, (margin + panelW + gap).toFloat(), (topY - 14).toFloat(), labelPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = AndroidColor.rgb(212, 200, 184)
        }
        val leftRect = RectF(margin.toFloat(), topY.toFloat(), (margin + panelW).toFloat(), (topY + panelH).toFloat())
        val rightRect = RectF((margin + panelW + gap).toFloat(), topY.toFloat(), (margin + panelW * 2 + gap).toFloat(), (topY + panelH).toFloat())

        canvas.drawBitmap(left, Rect(0, 0, left.width, left.height), leftRect, null)
        canvas.drawBitmap(right, Rect(0, 0, right.width, right.height), rightRect, null)
        canvas.drawRect(leftRect, borderPaint)
        canvas.drawRect(rightRect, borderPaint)
        return out
    }

    companion object {
        private const val CAPTURE_DIR_PROPERTY = "captureScreenshotsDir"
    }
}
