package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint as AndroidPaint
import android.graphics.Shader
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.theme.LifeCameraTheme
import kotlinx.coroutines.Dispatchers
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
import org.w3c.dom.Element
import java.io.File
import java.io.FileOutputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * R106/130（Android 系统备份规则 + 坏图画框优雅降级占位）单测与实渲回归套件：
 * 1. Manifest 与 XML 备份规则契约校验（保留数据库/偏好设置/轻量元数据，排除照片/留声/缓存/外部存储）；
 * 2. 源码红线守护（零新增绘制画布、零淡入淡出转场、`onError`/`onSuccess` 接线完备）；
 * 3. Robolectric Native Graphics 实渲验证坏图/缺图/空图降级占位与正常有图态零侵入；
 * 4. 支持 `-DcaptureScreenshotsDir` 导出 Before / After 对比截图。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round106BackupRulesAndImageFallbackTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var appContext: Application
    private lateinit var tactile: TactileEngine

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
        PostcardRackSharedState.rackYawDegrees = 0f
        PostcardRackSharedState.rackScrollOffsetPx = 0f
        PostcardRackSharedState.clearPullOut()
    }

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/AndroidManifest.xml").isFile -> cwd
            File(cwd, "app/src/main/AndroidManifest.xml").isFile -> File(cwd, "app")
            else -> cwd
        }
    }

    private fun readAppFile(relativePath: String): String {
        val file = File(resolveAppRoot(), relativePath)
        assertTrue("文件须存在: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    private fun parseXmlRules(element: Element, tagName: String): Set<Pair<String, String>> {
        val nodes = element.getElementsByTagName(tagName)
        val result = mutableSetOf<Pair<String, String>>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            val domain = el.getAttribute("domain").trim()
            val path = el.getAttribute("path").trim()
            result.add(domain to path)
        }
        return result
    }

    @Test
    fun manifestDeclaresBackupAndDataExtractionRules() {
        val manifest = readAppFile("src/main/AndroidManifest.xml")
        assertTrue(
            "AndroidManifest.xml 须保留 android:allowBackup=\"true\"",
            manifest.contains("android:allowBackup=\"true\""),
        )
        assertTrue(
            "AndroidManifest.xml 须声明 android:dataExtractionRules=\"@xml/data_extraction_rules\"",
            manifest.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\""),
        )
        assertTrue(
            "AndroidManifest.xml 须声明 android:fullBackupContent=\"@xml/backup_rules\"",
            manifest.contains("android:fullBackupContent=\"@xml/backup_rules\""),
        )
    }

    @Test
    fun dataExtractionRulesAndBackupRulesPreserveMetadataAndExcludeLargeMedia() {
        val factory = DocumentBuilderFactory.newInstance()
        val dataExtractionFile = File(resolveAppRoot(), "src/main/res/xml/data_extraction_rules.xml")
        val backupRulesFile = File(resolveAppRoot(), "src/main/res/xml/backup_rules.xml")
        assertTrue("data_extraction_rules.xml 须存在", dataExtractionFile.isFile)
        assertTrue("backup_rules.xml 须存在", backupRulesFile.isFile)

        val expectedIncludes = setOf(
            "database" to ".",
            "sharedpref" to ".",
            "file" to ".",
        )
        val expectedExcludes = setOf(
            "file" to "photos",
            "file" to "voice_memos",
        )
        val disallowedIncludeDomains = setOf("root", "external")

        fun assertRulesElement(label: String, el: Element) {
            val includes = parseXmlRules(el, "include")
            val excludes = parseXmlRules(el, "exclude")
            assertTrue("$label 须保留 database/sharedpref/file 元数据", includes.containsAll(expectedIncludes))
            assertTrue(
                "$label 白名单严禁纳入 root(cache) 或 external 目录",
                includes.none { (domain, _) -> domain in disallowedIncludeDomains },
            )
            assertTrue("$label 须排除 photos 与 voice_memos 大体积目录", excludes.containsAll(expectedExcludes))
        }

        val dataDoc = factory.newDocumentBuilder().parse(dataExtractionFile)
        val cloudNodes = dataDoc.getElementsByTagName("cloud-backup")
        val transferNodes = dataDoc.getElementsByTagName("device-transfer")
        assertTrue("data_extraction_rules.xml 须包含 <cloud-backup>", cloudNodes.length == 1)
        assertTrue("data_extraction_rules.xml 须包含 <device-transfer>", transferNodes.length == 1)

        assertRulesElement("<cloud-backup>", cloudNodes.item(0) as Element)
        assertRulesElement("<device-transfer>", transferNodes.item(0) as Element)

        val backupDoc = factory.newDocumentBuilder().parse(backupRulesFile)
        val fullBackupEl = backupDoc.documentElement
        assertTrue("backup_rules.xml 根节点须为 <full-backup-content>", fullBackupEl.tagName == "full-backup-content")
        assertRulesElement("<full-backup-content>", fullBackupEl)
    }

    @Test
    fun sourceContractZeroCanvasZeroFadeAndOnErrorWired() {
        val rackSrc = readAppFile("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")
        val frameSrc = readAppFile("src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt")

        assertTrue(
            "PostcardRack3D.kt 须接入 AsyncImage onError 降级与 PostcardRackBrokenPhotoPlaceholder",
            rackSrc.contains("onError = { isImageLoadError = true }") &&
                rackSrc.contains("onSuccess = { isImageLoadError = false }") &&
                rackSrc.contains("PostcardRackBrokenPhotoPlaceholder("),
        )
        assertTrue(
            "MuseumArtworkFrame.kt 须接入 AsyncImage onError 降级与 MuseumArtworkBrokenPhotoPlaceholder",
            frameSrc.contains("onError = { isImageLoadError = true }") &&
                frameSrc.contains("onSuccess = { isImageLoadError = false }") &&
                frameSrc.contains("MuseumArtworkBrokenPhotoPlaceholder("),
        )

        for ((name, src) in listOf("PostcardRack3D.kt" to rackSrc, "MuseumArtworkFrame.kt" to frameSrc)) {
            assertFalse("$name 严禁新增 Compose Canvas(", src.contains("Canvas("))
            assertFalse("$name 严禁出现 fadeIn(", src.contains("fadeIn("))
            assertFalse("$name 严禁出现 fadeOut(", src.contains("fadeOut("))
            assertFalse("$name 严禁出现 Crossfade(", src.contains("Crossfade("))
        }
    }

    private fun createValidPhoto(name: String, topColor: Int, midColor: Int, botColor: Int): String {
        val file = File(appContext.cacheDir, name)
        val bmp = Bitmap.createBitmap(320, 420, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        val p = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                320f,
                420f,
                intArrayOf(topColor, midColor, botColor),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(0f, 0f, 320f, 420f, p)
        val sunPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(150, 250, 226, 184)
        }
        c.drawCircle(110f, 140f, 52f, sunPaint)
        FileOutputStream(file).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 92, out) }
        bmp.recycle()
        return file.absolutePath
    }

    private fun createCorruptedPhoto(name: String): String {
        val file = File(appContext.cacheDir, name)
        file.writeBytes(byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x7F, 0x55))
        return file.absolutePath
    }

    private fun captureDecorBitmap(): Bitmap {
        val androidRule = composeRule as? AndroidComposeTestRule<*, *>
        return if (androidRule != null) {
            val decorView = androidRule.activity.window.decorView
            val dw = decorView.width.coerceAtLeast(1)
            val dh = decorView.height.coerceAtLeast(1)
            Bitmap.createBitmap(dw, dh, Bitmap.Config.ARGB_8888).also { bmp ->
                decorView.draw(AndroidCanvas(bmp))
            }
        } else {
            composeRule.onRoot().captureToImage().asAndroidBitmap()
        }
    }

    private fun savePng(dir: File, fileName: String) {
        val bmp = captureDecorBitmap()
        val outFile = File(dir, fileName)
        FileOutputStream(outFile).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
        bmp.recycle()
    }

    @Test
    fun postcardRackShowsFallbackOnlyForMissingCorruptedAndBlankPhotos() {
        val photo1 = createValidPhoto(
            "r106_unit_valid_1.jpg",
            AndroidColor.rgb(220, 152, 108),
            AndroidColor.rgb(164, 118, 86),
            AndroidColor.rgb(74, 58, 48),
        )
        val photo2 = createValidPhoto(
            "r106_unit_valid_2.jpg",
            AndroidColor.rgb(122, 162, 178),
            AndroidColor.rgb(94, 128, 138),
            AndroidColor.rgb(52, 72, 78),
        )
        val photo6 = createValidPhoto(
            "r106_unit_valid_6.jpg",
            AndroidColor.rgb(198, 172, 132),
            AndroidColor.rgb(142, 122, 92),
            AndroidColor.rgb(66, 56, 44),
        )
        val corruptedPath = createCorruptedPhoto("r106_unit_corrupted.jpg")
        val missingPath = File(appContext.cacheDir, "r106_unit_missing.jpg").absolutePath

        val memories = listOf(
            MemoryRecord(id = "u_1", photoPath = photo1, timestampMillis = 1710000001000L, note = "", location = ""),
            MemoryRecord(id = "u_2", photoPath = photo2, timestampMillis = 1710000002000L, note = "", location = ""),
            MemoryRecord(id = "u_3", photoPath = missingPath, timestampMillis = 1710000003000L, note = "", location = ""),
            MemoryRecord(id = "u_4", photoPath = corruptedPath, timestampMillis = 1710000004000L, note = "", location = ""),
            MemoryRecord(id = "u_5", photoPath = "", timestampMillis = 1710000005000L, note = "", location = ""),
            MemoryRecord(id = "u_6", photoPath = photo6, timestampMillis = 1710000006000L, note = "", location = ""),
        )

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            LifeCameraTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    PostcardRack3D(
                        memories = memories,
                        rackYawDegreesProvider = { 0f },
                        scrollOffsetPxProvider = { 0f },
                        tactile = tactile,
                        reduceMotion = true,
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()

        // 3 张异常卡片（缺文件 / 损坏字节 / 空路径）展示档案风降级占位，3 张正常图绝不出现占位
        composeRule.onAllNodesWithContentDescription("相片暂缺").assertCountEquals(3)
    }

    @Test
    fun museumArtworkFrameShowsFallbackForCorruptedPhoto() {
        val corruptedPath = createCorruptedPhoto("r106_unit_frame_corrupted.jpg")
        val record = MemoryRecord(
            id = "u_frame_corrupted",
            photoPath = corruptedPath,
            timestampMillis = 1710000010000L,
            note = "",
            location = "",
        )

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            LifeCameraTheme {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    MuseumArtworkFrame(
                        record = record,
                        frameStyle = MuseumFrameStyle.WALNUT,
                        renderTier = CraftRenderTier.THERMAL_GUARD,
                        modifier = Modifier.width(300.dp),
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("底片暂未归档，原图文件缺失或已损坏").assertExists()
    }

    @Test
    fun museumArtworkFrameShowsFallbackForNullRecord() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            LifeCameraTheme {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    MuseumArtworkFrame(
                        record = null,
                        frameStyle = MuseumFrameStyle.WALNUT,
                        renderTier = CraftRenderTier.THERMAL_GUARD,
                        modifier = Modifier.width(300.dp),
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("底片暂未归档，原图文件缺失或已损坏").assertExists()
    }

    @Test
    fun museumArtworkFrameDoesNotShowFallbackForValidPhoto() {
        val validPath = createValidPhoto(
            "r106_unit_frame_valid.jpg",
            AndroidColor.rgb(220, 152, 108),
            AndroidColor.rgb(164, 118, 86),
            AndroidColor.rgb(74, 58, 48),
        )
        val record = MemoryRecord(
            id = "u_frame_valid",
            photoPath = validPath,
            timestampMillis = 1710000020000L,
            note = "",
            location = "",
        )

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            LifeCameraTheme {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    MuseumArtworkFrame(
                        record = record,
                        frameStyle = MuseumFrameStyle.WALNUT,
                        renderTier = CraftRenderTier.THERMAL_GUARD,
                        modifier = Modifier.width(300.dp),
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()

        composeRule.onAllNodesWithContentDescription("底片暂未归档，原图文件缺失或已损坏").assertCountEquals(0)
    }

    @Test
    fun capture_01_rack_mixed_broken_and_normal() {
        val rawDir = System.getProperty("captureScreenshotsDir")?.trim().orEmpty()
        assumeTrue(rawDir.isNotEmpty())
        val outDir = File(rawDir).apply { mkdirs() }

        val photo1 = createValidPhoto(
            "r106_valid_1.jpg",
            AndroidColor.rgb(220, 152, 108),
            AndroidColor.rgb(164, 118, 86),
            AndroidColor.rgb(74, 58, 48),
        )
        val photo2 = createValidPhoto(
            "r106_valid_2.jpg",
            AndroidColor.rgb(122, 162, 178),
            AndroidColor.rgb(94, 128, 138),
            AndroidColor.rgb(52, 72, 78),
        )
        val photo6 = createValidPhoto(
            "r106_valid_6.jpg",
            AndroidColor.rgb(198, 172, 132),
            AndroidColor.rgb(142, 122, 92),
            AndroidColor.rgb(66, 56, 44),
        )
        val corruptedPath = createCorruptedPhoto("r106_corrupted.jpg")
        val missingPath = File(appContext.cacheDir, "r106_missing_nonexistent.jpg").absolutePath

        val memories = listOf(
            MemoryRecord(id = "r106_1", photoPath = photo1, timestampMillis = 1710000001000L, note = "", location = ""),
            MemoryRecord(id = "r106_2", photoPath = photo2, timestampMillis = 1710000002000L, note = "", location = ""),
            MemoryRecord(id = "r106_3", photoPath = missingPath, timestampMillis = 1710000003000L, note = "", location = ""),
            MemoryRecord(id = "r106_4", photoPath = corruptedPath, timestampMillis = 1710000004000L, note = "", location = ""),
            MemoryRecord(id = "r106_5", photoPath = "", timestampMillis = 1710000005000L, note = "", location = ""),
            MemoryRecord(id = "r106_6", photoPath = photo6, timestampMillis = 1710000006000L, note = "", location = ""),
        )

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFF3ECE1)),
                ) {
                    PostcardRack3D(
                        memories = memories,
                        rackYawDegreesProvider = { 0f },
                        scrollOffsetPxProvider = { 0f },
                        tactile = tactile,
                        reduceMotion = true,
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        savePng(outDir, "01_rack_mixed_broken_and_normal.png")
    }

    @Test
    fun capture_02_artwork_frame_broken() {
        val rawDir = System.getProperty("captureScreenshotsDir")?.trim().orEmpty()
        assumeTrue(rawDir.isNotEmpty())
        val outDir = File(rawDir).apply { mkdirs() }

        val missingPath = File(appContext.cacheDir, "r106_frame_missing.jpg").absolutePath
        val brokenRecord = MemoryRecord(
            id = "r106_frame_broken",
            photoPath = missingPath,
            timestampMillis = 1710000010000L,
            note = "",
            location = "",
        )

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFF3ECE1))
                        .padding(horizontal = 32.dp),
                ) {
                    MuseumArtworkFrame(
                        record = brokenRecord,
                        frameStyle = MuseumFrameStyle.WALNUT,
                        renderTier = CraftRenderTier.THERMAL_GUARD,
                        modifier = Modifier.width(320.dp),
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        savePng(outDir, "02_artwork_frame_broken.png")
    }

    @Test
    fun capture_03_artwork_frame_normal() {
        val rawDir = System.getProperty("captureScreenshotsDir")?.trim().orEmpty()
        assumeTrue(rawDir.isNotEmpty())
        val outDir = File(rawDir).apply { mkdirs() }

        val validPath = createValidPhoto(
            "r106_frame_valid.jpg",
            AndroidColor.rgb(220, 152, 108),
            AndroidColor.rgb(164, 118, 86),
            AndroidColor.rgb(74, 58, 48),
        )
        val validRecord = MemoryRecord(
            id = "r106_frame_valid",
            photoPath = validPath,
            timestampMillis = 1710000020000L,
            note = "",
            location = "",
        )

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFF3ECE1))
                        .padding(horizontal = 32.dp),
                ) {
                    MuseumArtworkFrame(
                        record = validRecord,
                        frameStyle = MuseumFrameStyle.WALNUT,
                        renderTier = CraftRenderTier.THERMAL_GUARD,
                        modifier = Modifier.width(320.dp),
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        savePng(outDir, "03_artwork_frame_normal.png")
    }
}
