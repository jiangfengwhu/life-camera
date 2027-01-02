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
import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import coil.compose.AsyncImage
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.BucketMediaRow
import com.lifecamera.app.data.ContactSheetContract
import com.lifecamera.app.data.DarkroomBucketContract
import com.lifecamera.app.data.LocalAlbumBucket
import com.lifecamera.app.data.LocalAlbumPhoto
import com.lifecamera.app.data.LocalAlbumRepository
import com.lifecamera.app.ui.album.DarkroomMediaAccessState
import com.lifecamera.app.ui.darkroom.DarkroomTactileEvent
import com.lifecamera.app.ui.museum.PbrHardwarePillButton
import com.lifecamera.app.ui.museum.PbrHardwarePillStyle
import com.lifecamera.app.ui.theme.LifeCameraTheme
import com.lifecamera.app.ui.theme.LifeFonts
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Round 110/130（Suggestion #19 + #7 · Pico 内嵌相册 ON_RESUME 权限自动刷新、轻量相册分桶与全交互暗房微音效）单测：
 * 1. 验证 `LocalAlbumRepository` 分桶筛选条件构造与 `BUCKET_ID / BUCKET_DISPLAY_NAME` 聚合排序、去重及隐藏桶过滤；
 * 2. 验证 `PicoAlbumResumeRefreshContract` 权限恢复/撤销/保持态静默刷新决策（首次挂载不重复加载、无权限切换零闪烁）；
 * 3. 验证 `PicoAlbumDarkroomSfxContract` 全交互暗房克制微音效映射；
 * 4. Robolectric Compose 验证 `ON_RESUME` 生命周期自动刷新、奶白纸品风分桶胶囊筛选、跨分桶多选入架与源码工程红线；
 * 5. 支持 `-DcaptureScreenshotsDir=...` 生成 Before / After Pico 内嵌相册分桶与列表视觉对比图。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round110PicoAlbumResumeBucketsSfxTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var appContext: Application
    private lateinit var tactile: TactileEngine

    private class ManualLifecycleOwner(initialState: Lifecycle.State = Lifecycle.State.RESUMED) : LifecycleOwner {
        private val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry

        init {
            registry.currentState = initialState
        }

        fun moveTo(state: Lifecycle.State) {
            registry.currentState = state
        }
    }

    @Before
    fun setUp() {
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

    private fun buildMultiBucketSamplePhotos(): List<LocalAlbumPhoto> {
        val specs = listOf(
            Triple("bucket_camera", "相机胶卷", AndroidColor.rgb(218, 176, 140) to AndroidColor.rgb(138, 92, 66)),
            Triple("bucket_camera", "相机胶卷", AndroidColor.rgb(224, 186, 152) to AndroidColor.rgb(156, 98, 72)),
            Triple("bucket_camera", "相机胶卷", AndroidColor.rgb(198, 168, 142) to AndroidColor.rgb(112, 86, 68)),
            Triple("bucket_screenshots", "截屏", AndroidColor.rgb(166, 186, 168) to AndroidColor.rgb(92, 118, 102)),
            Triple("bucket_screenshots", "截屏", AndroidColor.rgb(172, 188, 206) to AndroidColor.rgb(86, 104, 128)),
            Triple("bucket_favorites", "收藏", AndroidColor.rgb(190, 174, 154) to AndroidColor.rgb(108, 94, 80)),
        )
        return specs.mapIndexed { idx, (bucketId, bucketName, palette) ->
            val file = File(appContext.cacheDir, "r110_pico_sample_$idx.jpg")
            if (!file.exists()) {
                val bmp = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
                val canvas = AndroidCanvas(bmp)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f,
                        0f,
                        240f,
                        240f,
                        palette.first,
                        palette.second,
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, 240f, 240f, paint)
                val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = AndroidColor.argb(72, 255, 248, 236)
                }
                canvas.drawCircle(76f + (idx % 3) * 32f, 84f + (idx / 3) * 28f, 44f, accentPaint)
                FileOutputStream(file).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
                }
                bmp.recycle()
            }
            LocalAlbumPhoto(
                mediaId = idx.toLong() + 101L,
                contentUri = Uri.fromFile(file).toString(),
                dateTakenMillis = 1767264000000L - idx * 3600_000L,
                bucketId = bucketId,
                bucketName = bucketName,
            )
        }
    }

    @Test
    fun localAlbumRepositorySelectionAndBucketAggregationContract() {
        val (allSelection, allArgs) = LocalAlbumRepository.buildPhotosQuerySelection(null)
        assertEquals("${MediaStore.Images.Media.SIZE} > 0", allSelection)
        assertNull(allArgs)

        val (allConstSelection, allConstArgs) = LocalAlbumRepository.buildPhotosQuerySelection(DarkroomBucketContract.ALL_BUCKET_ID)
        assertEquals("${MediaStore.Images.Media.SIZE} > 0", allConstSelection)
        assertNull(allConstArgs)

        val (bucketSelection, bucketArgs) = LocalAlbumRepository.buildPhotosQuerySelection("  bucket_camera  ")
        assertEquals(
            "${MediaStore.Images.Media.SIZE} > 0 AND ${MediaStore.Images.Media.BUCKET_ID} = ?",
            bucketSelection,
        )
        assertArrayEquals(arrayOf("bucket_camera"), bucketArgs)

        val rows = listOf(
            BucketMediaRow(mediaId = 1L, bucketId = "b_cam", bucketName = "相机胶卷", timestampMillis = 5000L),
            BucketMediaRow(mediaId = 1L, bucketId = "b_cam", bucketName = "相机胶卷", timestampMillis = 5000L), // 重复去重
            BucketMediaRow(mediaId = 2L, bucketId = "b_cam", bucketName = "相机胶卷", timestampMillis = 4000L),
            BucketMediaRow(mediaId = 3L, bucketId = "b_scr", bucketName = "截屏", timestampMillis = 6000L),
            BucketMediaRow(mediaId = 4L, bucketId = "b_hidden", bucketName = ".thumbnails", timestampMillis = 7000L),
            BucketMediaRow(mediaId = 5L, bucketId = "", bucketName = "空桶", timestampMillis = 8000L),
        )
        val buckets = LocalAlbumRepository.aggregateBucketSummaries(rows)
        assertEquals(3, buckets.size)
        assertEquals(DarkroomBucketContract.ALL_BUCKET_ID, buckets[0].id)
        assertEquals(ContactSheetContract.BUCKET_ALL_LABEL, buckets[0].displayName)
        assertEquals(5, buckets[0].count)

        assertEquals("b_cam", buckets[1].id)
        assertEquals("相机胶卷", buckets[1].displayName)
        assertEquals(2, buckets[1].count)

        assertEquals("b_scr", buckets[2].id)
        assertEquals("截屏", buckets[2].displayName)
        assertEquals(1, buckets[2].count)
    }

    @Test
    fun resumeRefreshContractCoversPermissionTransitionsWithoutFlicker() {
        assertEquals(
            PicoAlbumResumeAction.NONE,
            PicoAlbumResumeRefreshContract.decideResumeAction(
                previousAccessState = DarkroomMediaAccessState.DENIED,
                latestAccessState = DarkroomMediaAccessState.FULL,
                hasInitializedResume = false,
            ),
        )
        assertEquals(
            PicoAlbumResumeAction.NONE,
            PicoAlbumResumeRefreshContract.decideResumeAction(
                previousAccessState = DarkroomMediaAccessState.DENIED,
                latestAccessState = DarkroomMediaAccessState.DENIED,
                hasInitializedResume = true,
            ),
        )
        assertEquals(
            PicoAlbumResumeAction.LOAD_AFTER_PERMISSION_GRANTED,
            PicoAlbumResumeRefreshContract.decideResumeAction(
                previousAccessState = DarkroomMediaAccessState.DENIED,
                latestAccessState = DarkroomMediaAccessState.FULL,
                hasInitializedResume = true,
            ),
        )
        assertEquals(
            PicoAlbumResumeAction.LOAD_AFTER_PERMISSION_GRANTED,
            PicoAlbumResumeRefreshContract.decideResumeAction(
                previousAccessState = DarkroomMediaAccessState.DENIED,
                latestAccessState = DarkroomMediaAccessState.PARTIAL_SELECTED,
                hasInitializedResume = true,
            ),
        )
        assertEquals(
            PicoAlbumResumeAction.CLEAR_AFTER_PERMISSION_REVOKED,
            PicoAlbumResumeRefreshContract.decideResumeAction(
                previousAccessState = DarkroomMediaAccessState.FULL,
                latestAccessState = DarkroomMediaAccessState.DENIED,
                hasInitializedResume = true,
            ),
        )
        assertEquals(
            PicoAlbumResumeAction.SILENT_REFRESH_MEDIA,
            PicoAlbumResumeRefreshContract.decideResumeAction(
                previousAccessState = DarkroomMediaAccessState.FULL,
                latestAccessState = DarkroomMediaAccessState.FULL,
                hasInitializedResume = true,
            ),
        )
        assertEquals(
            PicoAlbumResumeAction.SILENT_REFRESH_MEDIA,
            PicoAlbumResumeRefreshContract.decideResumeAction(
                previousAccessState = DarkroomMediaAccessState.PARTIAL_SELECTED,
                latestAccessState = DarkroomMediaAccessState.FULL,
                hasInitializedResume = true,
            ),
        )
    }

    @Test
    fun darkroomSfxContractAndBucketStripSpecHold() {
        assertEquals(
            DarkroomTactileEvent.MULTI_SELECT_TOGGLE,
            PicoAlbumDarkroomSfxContract.resolveDarkroomEvent(PicoAlbumInteraction.SELECT_PHOTO),
        )
        assertEquals(
            DarkroomTactileEvent.MULTI_SELECT_TOGGLE,
            PicoAlbumDarkroomSfxContract.resolveDarkroomEvent(PicoAlbumInteraction.DESELECT_PHOTO),
        )
        assertEquals(
            DarkroomTactileEvent.SELECT_ALL_OR_CLEAR,
            PicoAlbumDarkroomSfxContract.resolveDarkroomEvent(PicoAlbumInteraction.SWITCH_BUCKET),
        )
        assertEquals(
            DarkroomTactileEvent.SELECT_ALL_OR_CLEAR,
            PicoAlbumDarkroomSfxContract.resolveDarkroomEvent(PicoAlbumInteraction.SELECTION_LIMIT_REACHED),
        )
        assertEquals(
            DarkroomTactileEvent.SELECT_ALL_OR_CLEAR,
            PicoAlbumDarkroomSfxContract.resolveDarkroomEvent(PicoAlbumInteraction.OPEN_MORE_ALBUMS),
        )
        assertEquals(
            DarkroomTactileEvent.LOUPE_PEEK_ACTIVATE,
            PicoAlbumDarkroomSfxContract.resolveDarkroomEvent(PicoAlbumInteraction.REQUEST_PERMISSION),
        )
        assertEquals(
            DarkroomTactileEvent.BATCH_IMPORT_COMPLETE,
            PicoAlbumDarkroomSfxContract.resolveDarkroomEvent(PicoAlbumInteraction.SYSTEM_PICKER_CONFIRMED),
        )

        assertEquals(0xFFFBF8F3.toInt(), PicoAlbumBucketStripSpec.STRIP_SURFACE_ARGB)
        assertEquals(
            "全部照片 6",
            PicoAlbumBucketStripSpec.formatBucketCapsuleLabel(
                LocalAlbumBucket(id = DarkroomBucketContract.ALL_BUCKET_ID, displayName = "全部照片", count = 6),
            ),
        )
    }

    @Test
    fun onResumeRefreshesPermissionFromDeniedToFullAndSilentlyRefreshesWithoutFlicker() {
        val photos = buildMultiBucketSamplePhotos()
        val manualLifecycle = ManualLifecycleOwner(Lifecycle.State.RESUMED)
        var simulatedAccess = DarkroomMediaAccessState.DENIED
        val refreshCalls = mutableListOf<Pair<String, Boolean>>()

        val previewOverride = PicoAlbumPreviewOverride(
            accessState = DarkroomMediaAccessState.DENIED,
            photos = photos,
            onResumeCheckAccessOverride = { simulatedAccess },
            onResumeMediaRefreshOverride = { bucketId, showLoading ->
                refreshCalls.add(bucketId to showLoading)
            },
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides manualLifecycle) {
                LifeCameraTheme {
                    PicoEmbeddedAlbumPage(
                        importedSourceUris = emptySet(),
                        tactile = tactile,
                        batchImportProgress = null,
                        onSelectPhoto = { _, _ -> },
                        onBatchImportPhotos = {},
                        onCancelBatchImport = {},
                        previewOverride = previewOverride,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 首次挂载处于未授权态，且不触发冗余 ON_RESUME 刷新
        composeRule.onNodeWithText("翻开你的相册", useUnmergedTree = true).assertIsDisplayed()
        assertTrue("首次挂载不应重复触发 ON_RESUME 刷新", refreshCalls.isEmpty())

        // 模拟用户从系统设置开启相册权限后返回 ON_RESUME
        simulatedAccess = DarkroomMediaAccessState.FULL
        composeRule.runOnUiThread {
            manualLifecycle.moveTo(Lifecycle.State.STARTED)
            manualLifecycle.moveTo(Lifecycle.State.RESUMED)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("相册分桶 全部照片").assertIsDisplayed()
        assertEquals(1, refreshCalls.size)
        assertEquals(ContactSheetContract.BUCKET_ALL_ID to true, refreshCalls[0])

        // 再次退后台后返回 ON_RESUME（权限未变更）：应执行静默刷新（showLoading = false）
        composeRule.runOnUiThread {
            manualLifecycle.moveTo(Lifecycle.State.STARTED)
            manualLifecycle.moveTo(Lifecycle.State.RESUMED)
        }
        composeRule.waitForIdle()

        assertEquals(2, refreshCalls.size)
        assertEquals(ContactSheetContract.BUCKET_ALL_ID to false, refreshCalls[1])

        // 模拟在系统设置撤回权限返回 ON_RESUME：恢复未授权引导态
        simulatedAccess = DarkroomMediaAccessState.DENIED
        composeRule.runOnUiThread {
            manualLifecycle.moveTo(Lifecycle.State.STARTED)
            manualLifecycle.moveTo(Lifecycle.State.RESUMED)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("翻开你的相册", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun bucketStripFiltersGridAndPreservesCrossBucketMultiSelection() {
        val photos = buildMultiBucketSamplePhotos()
        var importedBatch: List<LocalAlbumPhoto> = emptyList()

        val previewOverride = PicoAlbumPreviewOverride(
            accessState = DarkroomMediaAccessState.FULL,
            photos = photos,
        )

        composeRule.setContent {
            LifeCameraTheme {
                PicoEmbeddedAlbumPage(
                    importedSourceUris = emptySet(),
                    tactile = tactile,
                    batchImportProgress = null,
                    onSelectPhoto = { _, _ -> },
                    onBatchImportPhotos = { importedBatch = it },
                    onCancelBatchImport = {},
                    previewOverride = previewOverride,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("全部照片 6", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("相机胶卷 3", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("截屏 2", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("收藏 1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodes(hasContentDescription("选择照片") and isEnabled()).assertCountEquals(6)

        // 先在「全部照片」选中第 1 张（相机胶卷）
        composeRule.onAllNodesWithContentDescription("选择照片")[0].performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("已选 1 张", useUnmergedTree = true).assertIsDisplayed()

        // 切换到「截屏」分桶，列表应过滤为 2 张，并再选 1 张实现跨分桶多选
        composeRule.onNodeWithContentDescription("相册分桶 截屏").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithContentDescription("选择照片").assertCountEquals(2)

        composeRule.onAllNodesWithContentDescription("选择照片")[0].performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("已选 2 张", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("放入架上 (2)", useUnmergedTree = true).assertIsDisplayed()

        // 点击「放入架上 (2)」后两张不同分桶的照片均完整回调
        composeRule.onNodeWithContentDescription("放入架上 2 张").performClick()
        composeRule.waitForIdle()
        assertEquals(2, importedBatch.size)
        assertEquals("bucket_camera", importedBatch[0].bucketId)
        assertEquals("bucket_screenshots", importedBatch[1].bucketId)
    }

    @Test
    fun sourceContractsVerifyResumeObserverBucketsDarkroomSfxAndRedlines() {
        val repoSrc = readSource("src/main/java/com/lifecamera/app/data/LocalAlbumRepository.kt")
        val albumSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")

        assertTrue(
            "LocalAlbumRepository.kt 须提供 BUCKET_ID / BUCKET_DISPLAY_NAME 分桶查询与 bucketId 参数化筛选",
            repoSrc.contains("suspend fun loadAlbumBuckets(") &&
                repoSrc.contains("MediaStore.Images.Media.BUCKET_ID") &&
                repoSrc.contains("MediaStore.Images.Media.BUCKET_DISPLAY_NAME") &&
                repoSrc.contains("fun buildPhotosQuerySelection("),
        )

        assertTrue(
            "PicoEmbeddedAlbumPage.kt 须通过 LifecycleEventObserver 监听 ON_RESUME 刷新",
            albumSrc.contains("LifecycleEventObserver") &&
                albumSrc.contains("Lifecycle.Event.ON_RESUME") &&
                albumSrc.contains("PicoAlbumResumeRefreshContract.decideResumeAction("),
        )

        assertTrue(
            "PicoEmbeddedAlbumPage.kt 须接入暗房微音效 playDarkroomTactileEvent 与暖奶白分桶胶囊条",
            albumSrc.contains("tactile.playDarkroomTactileEvent(") &&
                albumSrc.contains("PicoAlbumBucketStripSpec") &&
                albumSrc.contains("0xFFFBF8F3"),
        )

        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("PicoEmbeddedAlbumPage.kt 严禁新增 Compose Canvas(", albumSrc.contains(forbiddenCanvas))
        assertFalse("PicoEmbeddedAlbumPage.kt 严禁使用 fadeIn(", albumSrc.contains(forbiddenFadeIn))
        assertFalse("PicoEmbeddedAlbumPage.kt 严禁使用 fadeOut(", albumSrc.contains(forbiddenFadeOut))
        assertFalse("PicoEmbeddedAlbumPage.kt 严禁使用 Crossfade(", albumSrc.contains(forbiddenCrossfade))
        assertFalse("PicoEmbeddedAlbumPage.kt 严禁使用 by animateFloatAsState(", albumSrc.contains("by animateFloatAsState("))
    }

    @Test
    fun captureRound110BeforeAfterComparisonScreenshots() {
        val captureDirRaw = System.getProperty(CAPTURE_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue("未指定 -D$CAPTURE_DIR_PROPERTY，跳过 R110 Before/After 实渲对比图抓拍", captureDirRaw.isNotEmpty())
        val outDir = File(captureDirRaw).apply { mkdirs() }
        val samplePhotos = buildMultiBucketSamplePhotos()

        var captureMode by mutableStateOf(0) // 0=before(no bucket strip), 1=after(all bucket), 2=after(filtered bucket)
        composeRule.mainClock.autoAdvance = true
        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFEDE4D5))
                        .padding(horizontal = 16.dp, vertical = 48.dp),
                ) {
                    when (captureMode) {
                        0 -> LegacyNoBucketAlbumPreview(photos = samplePhotos, tactile = tactile)
                        1 -> PicoEmbeddedAlbumPage(
                            importedSourceUris = setOf(samplePhotos[2].contentUri),
                            tactile = tactile,
                            batchImportProgress = null,
                            onSelectPhoto = { _, _ -> },
                            onBatchImportPhotos = {},
                            onCancelBatchImport = {},
                            previewOverride = PicoAlbumPreviewOverride(
                                accessState = DarkroomMediaAccessState.FULL,
                                photos = samplePhotos,
                                initialSelectedUris = listOf(samplePhotos[0].contentUri),
                                initialSelectedBucketId = ContactSheetContract.BUCKET_ALL_ID,
                            ),
                            modifier = Modifier.fillMaxSize(),
                        )
                        else -> PicoEmbeddedAlbumPage(
                            importedSourceUris = setOf(samplePhotos[2].contentUri),
                            tactile = tactile,
                            batchImportProgress = null,
                            onSelectPhoto = { _, _ -> },
                            onBatchImportPhotos = {},
                            onCancelBatchImport = {},
                            previewOverride = PicoAlbumPreviewOverride(
                                accessState = DarkroomMediaAccessState.FULL,
                                photos = samplePhotos,
                                initialSelectedUris = listOf(samplePhotos[0].contentUri),
                                initialSelectedBucketId = "bucket_camera",
                            ),
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }

        composeRule.runOnUiThread { captureMode = 0 }
        val beforeBmp = captureCurrentDecorView()
        composeRule.runOnUiThread { captureMode = 1 }
        val afterAllBmp = captureCurrentDecorView()
        composeRule.runOnUiThread { captureMode = 2 }
        val afterFilteredBmp = captureCurrentDecorView()

        val compareAll = composeSideBySideComparison(
            left = beforeBmp,
            right = afterAllBmp,
            title = "R110 · Pico Embedded Album: Before (Flat) vs After (Warm-Cream Bucket Strip)",
            leftLabel = "BEFORE · No Bucket Filter / Silent Taps",
            rightLabel = "AFTER · #FBF8F3 Bucket Capsules + ON_RESUME + Darkroom SFX",
        )
        val compareFiltered = composeSideBySideComparison(
            left = afterAllBmp,
            right = afterFilteredBmp,
            title = "R110 · Pico Album Bucket Filtering: All Photos (6) vs Camera Roll (3)",
            leftLabel = "AFTER · All Photos (6) Selected",
            rightLabel = "AFTER · Filtered by Camera Roll (3) — Selection Preserved",
        )
        try {
            FileOutputStream(File(outDir, "r110_compare_01_before_vs_after_buckets.png")).use { out ->
                compareAll.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            FileOutputStream(File(outDir, "r110_compare_02_all_vs_filtered_bucket.png")).use { out ->
                compareFiltered.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        } finally {
            beforeBmp.recycle()
            afterAllBmp.recycle()
            afterFilteredBmp.recycle()
            compareAll.recycle()
            compareFiltered.recycle()
        }
    }

    @androidx.compose.runtime.Composable
    private fun LegacyNoBucketAlbumPreview(
        photos: List<LocalAlbumPhoto>,
        tactile: TactileEngine,
    ) {
        val cardShape = RoundedCornerShape(22.dp)
        val creamSurface = Color(0xFFFBF7F0)
        val hairlineBorder = Color(0xFFE5DACB)
        val inkPrimary = Color(0xFF3A2D25)
        val inkMuted = Color(0xFF8B7B6D)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(cardShape)
                .background(creamSurface)
                .border(1.dp, hairlineBorder, cardShape),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "挑选照片",
                    color = inkPrimary,
                    fontSize = 13.sp,
                    fontFamily = LifeFonts.DisplaySerif,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    style = LocalTextStyle.current.copy(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                )
                PbrHardwarePillButton(
                    onClick = {},
                    contentDescription = "更多相册",
                    style = PbrHardwarePillStyle.IVORY,
                    height = 30.dp,
                    minWidth = 76.dp,
                    tactile = tactile,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                ) {
                    Text(
                        text = "更多相册",
                        color = Color(0xFF4D3E32),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        style = LocalTextStyle.current.copy(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0xFFEDE4D6)),
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(start = 10.dp, top = 6.dp, end = 10.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) {
                items(items = photos, key = { it.contentUri }) { photo ->
                    AsyncImage(
                        model = photo.contentUri,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(10.dp)),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0xFFEDE4D6)),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PbrHardwarePillButton(
                    onClick = {},
                    contentDescription = "选择照片",
                    style = PbrHardwarePillStyle.IVORY_BAR,
                    height = 46.dp,
                    minWidth = 140.dp,
                    enabled = false,
                    tactile = tactile,
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "选择照片",
                        color = inkMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        style = LocalTextStyle.current.copy(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                    )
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
            textSize = 30f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(title, margin.toFloat(), 58f, titlePaint)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(112, 95, 81)
            textSize = 21f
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
