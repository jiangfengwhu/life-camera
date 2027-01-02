package com.lifecamera.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.LocalAlbumPhoto
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.VoiceMemoStorage
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.album.DarkroomMediaAccessState
import com.lifecamera.app.ui.camera.PicoAlbumPreviewOverride
import com.lifecamera.app.ui.camera.PicoEmbeddedAlbumPage
import com.lifecamera.app.ui.detail.EditorialShareCardRenderer
import com.lifecamera.app.ui.detail.ShareCardStylePreference
import com.lifecamera.app.ui.museum.MuseumExhibitDetailScreen
import com.lifecamera.app.ui.museum.MuseumFrameStyle
import com.lifecamera.app.ui.museum.MuseumGalleryScreen
import com.lifecamera.app.ui.museum.PostcardRackSharedState
import com.lifecamera.app.ui.theme.LifeCameraTheme
import kotlinx.coroutines.Dispatchers
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * 自动化 Compose UI 修改前后（Before / After）真实渲染对比截图测试套件（供 R4~R100 复用）：
 * - 仅当传入 JVM 系统属性 `-DcaptureScreenshotsDir=<输出目录>` 时执行截图并导出 5 张 PNG；
 * - 常规 `./gradlew testDebugUnitTest` 未传该属性时直接跳过，保持单测秒级通过。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class UiBeforeAfterScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var outputDir: File
    private lateinit var appContext: Application
    private lateinit var tactile: TactileEngine
    private lateinit var sampleMemories: List<MemoryRecord>

    @Before
    fun setUp() {
        val rawDir = System.getProperty(CAPTURE_DIR_PROPERTY)?.trim().orEmpty()
        val rawAnglesDir = System.getProperty(CAPTURE_ANGLES_DIR_PROPERTY)?.trim().orEmpty()
        val rawPutBackDir = System.getProperty(CAPTURE_PUTBACK_HANDOFF_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue(
            "未指定 -D$CAPTURE_DIR_PROPERTY / -D$CAPTURE_ANGLES_DIR_PROPERTY / -D$CAPTURE_PUTBACK_HANDOFF_DIR_PROPERTY，跳过 UI 对比截图抓拍以保持单测快速通过",
            rawDir.isNotEmpty() || rawAnglesDir.isNotEmpty() || rawPutBackDir.isNotEmpty(),
        )
        outputDir = File(rawDir.ifEmpty { rawAnglesDir.ifEmpty { rawPutBackDir } }).apply { mkdirs() }
        appContext = ApplicationProvider.getApplicationContext()

        // 使用同步主线程调度 + 软件位图配置 Coil，确保 Robolectric 原生渲染下 AsyncImage 100% 实图出帧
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
        EditorialShareCardRenderer.clearMemoryCache()
        ShareCardStylePreference.clearForTests(appContext)
        PostcardRackSharedState.rackYawDegrees = 0f
        PostcardRackSharedState.rackScrollOffsetPx = 0f
        PostcardRackSharedState.clearPullOut()

        sampleMemories = buildSampleMemories()
    }

    @Test
    fun capture_01_home_rack() {
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        composeRule.setContent {
            LifeCameraTheme {
                MuseumGalleryScreen(
                    memories = sampleMemories,
                    currentIndex = 0,
                    onCurrentIndexChange = {},
                    dimAmount = 0f,
                    tactile = tactile,
                    onSelectExhibit = {},
                    onTriggerPullDownCamera = {},
                    onPullDownDragDelta = {},
                    onPullDownDragEnd = {},
                    onTriggerPullUpAlbum = {},
                    onPullUpDragDelta = {},
                    onPullUpDragEnd = {},
                    motionPolicy = instantPolicy,
                )
            }
        }
        composeRule.waitForIdle()
        exportRootPng("01_home_rack.png")
    }

    @Test
    fun capture_02_detail_front() {
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val voicedRecord = sampleMemories.first()
        composeRule.setContent {
            LifeCameraTheme {
                MuseumExhibitDetailScreen(
                    record = voicedRecord,
                    exhibitNumber = 1,
                    records = sampleMemories,
                    totalExhibitCount = sampleMemories.size,
                    frameStyle = MuseumFrameStyle.WALNUT,
                    tactile = tactile,
                    onSaveRecord = {},
                    onDeleteRecord = {},
                    onNavigateExhibit = {},
                    onBack = {},
                    motionPolicy = instantPolicy,
                )
            }
        }
        composeRule.waitForIdle()
        exportRootPng("02_detail_front.png")
    }

    @Test
    fun capture_03_detail_back_readonly() {
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val voicedRecord = sampleMemories.first()
        composeRule.setContent {
            LifeCameraTheme {
                MuseumExhibitDetailScreen(
                    record = voicedRecord,
                    exhibitNumber = 1,
                    records = sampleMemories,
                    totalExhibitCount = sampleMemories.size,
                    frameStyle = MuseumFrameStyle.WALNUT,
                    tactile = tactile,
                    onSaveRecord = {},
                    onDeleteRecord = {},
                    onNavigateExhibit = {},
                    onBack = {},
                    motionPolicy = instantPolicy,
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("轻触翻面查看明信片背面与留声").performClick()
        composeRule.waitForIdle()
        exportRootPng("03_detail_back_readonly.png")
    }

    @Test
    fun capture_04_detail_back_edit() {
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val voicedRecord = sampleMemories.first()
        composeRule.setContent {
            LifeCameraTheme {
                MuseumExhibitDetailScreen(
                    record = voicedRecord,
                    exhibitNumber = 1,
                    records = sampleMemories,
                    totalExhibitCount = sampleMemories.size,
                    frameStyle = MuseumFrameStyle.WALNUT,
                    tactile = tactile,
                    onSaveRecord = {},
                    onDeleteRecord = {},
                    onNavigateExhibit = {},
                    onBack = {},
                    motionPolicy = instantPolicy,
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("轻触翻面查看明信片背面与留声").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("编辑明信片").performClick()
        composeRule.waitForIdle()
        exportRootPng("04_detail_back_edit.png")
    }

    @Test
    fun capture_05_pico_album() {
        val albumPhotos = buildSamplePicoAlbumPhotos()
        val selectedUris = listOf(
            albumPhotos[0].contentUri,
            albumPhotos[4].contentUri,
        )
        val importedUris = setOf(albumPhotos[2].contentUri)
        val previewOverride = PicoAlbumPreviewOverride(
            accessState = DarkroomMediaAccessState.FULL,
            photos = albumPhotos,
            initialSelectedUris = selectedUris,
        )
        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFEDE4D5))
                        .padding(horizontal = 16.dp, vertical = 48.dp),
                ) {
                    PicoEmbeddedAlbumPage(
                        importedSourceUris = importedUris,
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
        exportRootPng("05_pico_album.png")
    }

    @Test
    fun capture_06_share_card_preview() {
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val voicedRecord = sampleMemories.first()
        composeRule.setContent {
            LifeCameraTheme {
                MuseumExhibitDetailScreen(
                    record = voicedRecord,
                    exhibitNumber = 1,
                    records = sampleMemories,
                    totalExhibitCount = sampleMemories.size,
                    frameStyle = MuseumFrameStyle.WALNUT,
                    tactile = tactile,
                    onSaveRecord = {},
                    onDeleteRecord = {},
                    onNavigateExhibit = {},
                    onBack = {},
                    motionPolicy = instantPolicy,
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("分享明信片").performClick()
        composeRule.waitUntil(timeoutMillis = 8_000L) {
            composeRule
                .onAllNodesWithContentDescription("3:4 双面明信片晒图成片预览")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.waitForIdle()
        exportRootPng("06_share_card_preview.png")
    }

    @Test
    fun capture_07_share_card_darkroom() {
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val voicedRecord = sampleMemories.first()
        composeRule.setContent {
            LifeCameraTheme {
                MuseumExhibitDetailScreen(
                    record = voicedRecord,
                    exhibitNumber = 1,
                    records = sampleMemories,
                    totalExhibitCount = sampleMemories.size,
                    frameStyle = MuseumFrameStyle.WALNUT,
                    tactile = tactile,
                    onSaveRecord = {},
                    onDeleteRecord = {},
                    onNavigateExhibit = {},
                    onBack = {},
                    motionPolicy = instantPolicy,
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("分享明信片").performClick()
        composeRule.waitUntil(timeoutMillis = 8_000L) {
            composeRule
                .onAllNodesWithContentDescription("3:4 双面明信片晒图成片预览")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("切换晒图风格：暗房黑胶").performClick()
        composeRule.waitUntil(timeoutMillis = 8_000L) {
            EditorialShareCardRenderer.memoryCacheSize() >= 2
        }
        composeRule.waitForIdle()
        exportRootPng("07_share_card_darkroom.png")
    }

    @Test
    fun capture_08_share_card_no_story() {
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val storylessRecord = sampleMemories.first().copy(
            id = "sample_postcard_no_story",
            note = "",
        )
        val storylessMemories = listOf(storylessRecord) + sampleMemories.drop(1)
        composeRule.setContent {
            LifeCameraTheme {
                MuseumExhibitDetailScreen(
                    record = storylessRecord,
                    exhibitNumber = 1,
                    records = storylessMemories,
                    totalExhibitCount = storylessMemories.size,
                    frameStyle = MuseumFrameStyle.WALNUT,
                    tactile = tactile,
                    onSaveRecord = {},
                    onDeleteRecord = {},
                    onNavigateExhibit = {},
                    onBack = {},
                    motionPolicy = instantPolicy,
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("分享明信片").performClick()
        composeRule.waitUntil(timeoutMillis = 8_000L) {
            composeRule
                .onAllNodesWithContentDescription("3:4 双面明信片晒图成片预览")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.waitForIdle()
        exportRootPng("08_share_card_no_story.png")
    }

    @Test
    fun capture_rack_angles() {
        val rawAnglesDir = System.getProperty(CAPTURE_ANGLES_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue("未指定 -D$CAPTURE_ANGLES_DIR_PROPERTY，跳过多角度旋转实渲", rawAnglesDir.isNotEmpty())
        val anglesOutDir = File(rawAnglesDir).apply { mkdirs() }
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val yawAngles = listOf(0, 22, 35, 45, 68, 90)
        val activeYawState = androidx.compose.runtime.mutableIntStateOf(0)
        composeRule.setContent {
            val yawDeg = activeYawState.intValue
            androidx.compose.runtime.key(yawDeg) {
                PostcardRackSharedState.rackYawDegrees = yawDeg.toFloat()
                LifeCameraTheme {
                    MuseumGalleryScreen(
                        memories = sampleMemories,
                        currentIndex = 0,
                        onCurrentIndexChange = {},
                        dimAmount = 0f,
                        tactile = tactile,
                        onSelectExhibit = {},
                        onTriggerPullDownCamera = {},
                        onPullDownDragDelta = {},
                        onPullDownDragEnd = {},
                        onTriggerPullUpAlbum = {},
                        onPullUpDragDelta = {},
                        onPullUpDragEnd = {},
                        motionPolicy = instantPolicy,
                    )
                }
            }
        }
        for (yawDeg in yawAngles) {
            composeRule.runOnUiThread {
                activeYawState.intValue = yawDeg
            }
            composeRule.waitForIdle()
            val prevOutDir = outputDir
            outputDir = anglesOutDir
            exportRootPng("rack_yaw_%02d.png".format(yawDeg))
            outputDir = prevOutDir
        }
    }

    @Test
    fun capture_putback_handoff_frames() {
        val rawPutBackDir = System.getProperty(CAPTURE_PUTBACK_HANDOFF_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue("未指定 -D$CAPTURE_PUTBACK_HANDOFF_DIR_PROPERTY，跳过回架 6 关键帧实渲", rawPutBackDir.isNotEmpty())
        val putBackOutDir = File(rawPutBackDir).apply { mkdirs() }
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val voicedRecord = sampleMemories.first()
        val keyframes = listOf(
            1.00f to "putback_p100.png",
            0.72f to "putback_p072.png",
            0.42f to "putback_p042.png",
            0.18f to "putback_p018.png",
            0.05f to "putback_p005.png",
            0.00f to "putback_p000.png",
        )
        val activeProgressState = androidx.compose.runtime.mutableFloatStateOf(1.00f)
        composeRule.setContent {
            LifeCameraTheme {
                MuseumExhibitDetailScreen(
                    record = voicedRecord,
                    exhibitNumber = 1,
                    records = sampleMemories,
                    totalExhibitCount = sampleMemories.size,
                    frameStyle = MuseumFrameStyle.WALNUT,
                    tactile = tactile,
                    onSaveRecord = {},
                    onDeleteRecord = {},
                    onNavigateExhibit = {},
                    onBack = {},
                    motionPolicy = instantPolicy,
                    debugPutBackProgressOverride = activeProgressState.floatValue,
                )
            }
        }
        composeRule.waitForIdle()
        for ((progress, fileName) in keyframes) {
            composeRule.runOnUiThread {
                activeProgressState.floatValue = progress
            }
            composeRule.waitForIdle()
            val prevOutDir = outputDir
            outputDir = putBackOutDir
            exportRootPng(fileName)
            outputDir = prevOutDir
        }
    }

    private fun exportRootPng(fileName: String) {
        val androidRule = composeRule as? AndroidComposeTestRule<*, *>
        val bitmap: Bitmap = if (androidRule != null) {
            // 在 Robolectric Native Graphics（Skia 原生后端）下直接绘制 Activity 根视图，规避 Compose 1.7 forceRedraw 主线程死锁
            val decorView = androidRule.activity.window.decorView
            val w = decorView.width.coerceAtLeast(1)
            val h = decorView.height.coerceAtLeast(1)
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                val canvas = AndroidCanvas(bmp)
                decorView.draw(canvas)
            }
        } else {
            composeRule.onRoot().captureToImage().asAndroidBitmap()
        }
        val outFile = File(outputDir, fileName)
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
    }

    private fun buildSampleMemories(): List<MemoryRecord> {
        val fixtureDir = File(appContext.cacheDir, "ui_screenshot_fixtures").apply { mkdirs() }
        val palettes = listOf(
            Triple(0xFFE7B68A.toInt(), 0xFF6B8DA8.toInt(), 0xFF2F3E4E.toInt()), // 落日海湾
            Triple(0xFFD9C5A3.toInt(), 0xFF8C6E52.toInt(), 0xFF473729.toInt()), // 午后咖啡馆
            Triple(0xFFB5C9B2.toInt(), 0xFF5D7A63.toInt(), 0xFF2E4032.toInt()), // 梧桐林荫
            Triple(0xFFF0CDA8.toInt(), 0xFFC27456.toInt(), 0xFF593124.toInt()), // 暖阳陶瓦
            Triple(0xFFC5D5E4.toInt(), 0xFF7591AD.toInt(), 0xFF34495E.toInt()), // 晴空屋檐
            Triple(0xFFE2C9B6.toInt(), 0xFF9C7E66.toInt(), 0xFF4A3B30.toInt()), // 旧书店窗边
            Triple(0xFFD6B99B.toInt(), 0xFF7F6854.toInt(), 0xFF382C22.toInt()), // 胶片长廊
            Triple(0xFFB9CECC.toInt(), 0xFF65888A.toInt(), 0xFF2B4142.toInt()), // 晨雾海岸
        )
        val notes = listOf(
            "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
            "安福路转角的拿铁拉花，阳光正好落在木桌上。",
            "雨后梧桐叶反着光，空气里全是干净的草木香。",
            "",
            "天台云层散开的一瞬间，城市轮廓变得格外温柔。",
            "在旧书店淘到一本泛黄的摄影集。",
            "慢门记录下夜晚电车划过街角的琥珀色尾灯。",
            "清晨六点半的海岸线，只有浪花和海鸥的声音。",
        )
        val locations = listOf(
            "青岛 · 八大关",
            "上海 · 安福路",
            "南京 · 颐和路",
            "大理 · 喜洲",
            "京都 · 鸭川",
            "杭州 · 南山路",
            "香港 · 中环",
            "厦门 · 鼓浪屿",
        )
        val baseTs = 1_767_139_200_000L // 2025-12-31

        val voiceDir = VoiceMemoStorage.voiceMemosDirectory(appContext).apply { mkdirs() }

        return palettes.mapIndexed { idx, (topColor, midColor, botColor) ->
            val id = "sample_postcard_${idx + 1}"
            val photoFile = File(fixtureDir, "$id.jpg")
            writeScenicPhotoFixture(photoFile, topColor, midColor, botColor, idx)
            if (idx == 0) {
                // 为暗房黑胶晒图预览样例写入真实感光学 EXIF 参数（35mm · f/1.8 · 1/250s · ISO 100）
                runCatching {
                    val exif = ExifInterface(photoFile.absolutePath)
                    exif.setAttribute(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, "35")
                    exif.setAttribute(ExifInterface.TAG_F_NUMBER, "1.8")
                    exif.setAttribute(ExifInterface.TAG_EXPOSURE_TIME, "0.004")
                    exif.setAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, "100")
                    exif.saveAttributes()
                }
            }

            // 第 1 张与第 3 张配置真实留声文件与 voiceMemoPath，展示有声记忆标识与详情点播胶囊
            val hasVoice = idx == 0 || idx == 2
            val voicePath = if (hasVoice) {
                val memoFile = VoiceMemoStorage.voiceMemoFile(voiceDir, id)
                if (!memoFile.exists() || memoFile.length() == 0L) {
                    memoFile.writeBytes(ByteArray(256) { (it % 127).toByte() })
                }
                memoFile.absolutePath
            } else {
                null
            }

            MemoryRecord(
                id = id,
                photoPath = photoFile.absolutePath,
                note = notes[idx],
                location = locations[idx],
                timestampMillis = baseTs - idx * 86_400_000L,
                voiceMemoPath = voicePath,
                voiceDurationMs = if (hasVoice) 14_000L else 0L,
            )
        }
    }

    private fun buildSamplePicoAlbumPhotos(): List<LocalAlbumPhoto> {
        val fixtureDir = File(appContext.cacheDir, "ui_pico_album_fixtures").apply { mkdirs() }
        val warmPalettes = listOf(
            Triple(0xFFE9BA8C.toInt(), 0xFFC57D56.toInt(), 0xFF4D3426.toInt()),
            Triple(0xFFE5CEAE.toInt(), 0xFF9F7E5C.toInt(), 0xFF463628.toInt()),
            Triple(0xFFC8D4BF.toInt(), 0xFF6B8568.toInt(), 0xFF2F4030.toInt()),
            Triple(0xFFF2D2B0.toInt(), 0xFFCE8464.toInt(), 0xFF5C3527.toInt()),
            Triple(0xFFC9D8E6.toInt(), 0xFF7B95AE.toInt(), 0xFF33475B.toInt()),
            Triple(0xFFE7CEB8.toInt(), 0xFFA48367.toInt(), 0xFF4B3A2E.toInt()),
            Triple(0xFFDFC1A3.toInt(), 0xFF8E725A.toInt(), 0xFF3A2D23.toInt()),
            Triple(0xFFC2D4CF.toInt(), 0xFF6E8F8E.toInt(), 0xFF2C4243.toInt()),
            Triple(0xFFF0CBA6.toInt(), 0xFFB8724E.toInt(), 0xFF4B2D1F.toInt()),
            Triple(0xFFDDC8AE.toInt(), 0xFF977D63.toInt(), 0xFF403327.toInt()),
            Triple(0xFFD3DFCB.toInt(), 0xFF789271.toInt(), 0xFF354534.toInt()),
            Triple(0xFFEBC8AD.toInt(), 0xFFB37963.toInt(), 0xFF4D3228.toInt()),
            Triple(0xFFDCE4EC.toInt(), 0xFF839BB3.toInt(), 0xFF36485A.toInt()),
            Triple(0xFFEBD6BA.toInt(), 0xFFB68C63.toInt(), 0xFF4E3927.toInt()),
            Triple(0xFFCEDBD3.toInt(), 0xFF6F8F81.toInt(), 0xFF2D4139.toInt()),
            Triple(0xFFF1D5BF.toInt(), 0xFFC58A6E.toInt(), 0xFF56362A.toInt()),
            Triple(0xFFE2D2BE.toInt(), 0xFF98826B.toInt(), 0xFF42362B.toInt()),
            Triple(0xFFD7CFC2.toInt(), 0xFF897B6A.toInt(), 0xFF3D352D.toInt()),
        )
        val baseTs = 1_767_139_200_000L
        return warmPalettes.mapIndexed { idx, (topColor, midColor, botColor) ->
            val photoFile = File(fixtureDir, "pico_grid_${idx + 1}.jpg")
            writeScenicPhotoFixture(photoFile, topColor, midColor, botColor, idx)
            LocalAlbumPhoto(
                mediaId = (idx + 1).toLong(),
                contentUri = Uri.fromFile(photoFile).toString(),
                dateTakenMillis = baseTs - idx * 3_600_000L,
                bucketId = "camera_roll",
                bucketName = "最近项目",
            )
        }
    }

    private fun writeScenicPhotoFixture(
        file: File,
        topColor: Int,
        midColor: Int,
        bottomColor: Int,
        variant: Int,
    ) {
        val w = 240
        val h = 348
        val pixels = IntArray(w * h)
        val sunCx = (w * (0.30f + (variant % 3) * 0.20f))
        val sunCy = (h * (0.26f + (variant % 2) * 0.08f))
        val sunRadius = 32f

        for (y in 0 until h) {
            val fy = y.toFloat() / (h - 1).toFloat()
            val rowColor = if (fy < 0.56f) {
                lerpColor(topColor, midColor, fy / 0.56f)
            } else {
                lerpColor(midColor, bottomColor, (fy - 0.56f) / 0.44f)
            }
            for (x in 0 until w) {
                val dx = x - sunCx
                val dy = y - sunCy
                val distSq = dx * dx + dy * dy
                val c = if (distSq < sunRadius * sunRadius) {
                    val glow = (1f - kotlin.math.sqrt(distSq) / sunRadius).coerceIn(0f, 1f)
                    lerpColor(rowColor, 0xFFFFF4DC.toInt(), glow * 0.78f)
                } else {
                    rowColor
                }
                pixels[y * w + x] = c
            }
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        bmp.recycle()
    }

    private fun lerpColor(a: Int, b: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        val ar = AndroidColor.red(a)
        val ag = AndroidColor.green(a)
        val ab = AndroidColor.blue(a)
        val br = AndroidColor.red(b)
        val bg = AndroidColor.green(b)
        val bb = AndroidColor.blue(b)
        return AndroidColor.rgb(
            (ar + (br - ar) * f).toInt(),
            (ag + (bg - ag) * f).toInt(),
            (ab + (bb - ab) * f).toInt(),
        )
    }

    companion object {
        const val CAPTURE_DIR_PROPERTY = "captureScreenshotsDir"
        const val CAPTURE_ANGLES_DIR_PROPERTY = "captureRackAnglesDir"
        const val CAPTURE_PUTBACK_HANDOFF_DIR_PROPERTY = "capturePutBackHandoffDir"
    }
}
