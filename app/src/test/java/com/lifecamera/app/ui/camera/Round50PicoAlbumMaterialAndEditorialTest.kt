package com.lifecamera.app.ui.camera

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.LocalAlbumPhoto
import com.lifecamera.app.ui.album.DarkroomMediaAccessState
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
import java.io.File
import java.io.FileOutputStream

/**
 * Round 50/100（半程里程碑 · Pico 相册材质与日系排版双联精修）纯 JVM + Robolectric 回归测试：
 * 1. 验证选片网格同时渲染未选、选中（带序号圆章）与「✓ 已在架上」三种状态，并可正常切换选中态；
 * 2. 验证空相册态渲染三层日系纸品索引结构：`ALBUM · EMPTY` → `相册里还没有照片` → `向右滑去拍一张，或点右上角切换相册`，
 *    自上而下依次排布、水平居中对称，且在 320dp 紧凑宽度下无越界裁切；
 * 3. 验证未授权态（DENIED）渲染 `PHOTO ARCHIVE`、`翻开你的相册`、`挑选照片，放上你的明信片架`、`允许访问` 与 `系统相册`；
 * 4. 源码契约断言验证 R50 3D 压槽微倒角、陶土釉面选中倒角与暖陶土接触影、暗铜阳极氧化与釉面微高光圆章、
 *    未授权与空相册日系排版规范以及工程红线（零 Compose 绘制画布、零渐变切换、PBR < 1.5 MB）。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round50PicoAlbumMaterialAndEditorialTest {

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

    private fun buildSampleAlbumPhotos(): List<LocalAlbumPhoto> {
        val palettes = listOf(
            AndroidColor.rgb(218, 176, 140) to AndroidColor.rgb(138, 92, 66),
            AndroidColor.rgb(166, 186, 168) to AndroidColor.rgb(92, 118, 102),
            AndroidColor.rgb(198, 168, 142) to AndroidColor.rgb(112, 86, 68),
            AndroidColor.rgb(172, 188, 206) to AndroidColor.rgb(86, 104, 128),
            AndroidColor.rgb(224, 186, 152) to AndroidColor.rgb(156, 98, 72),
            AndroidColor.rgb(190, 174, 154) to AndroidColor.rgb(108, 94, 80),
        )
        return palettes.mapIndexed { idx, (topColor, bottomColor) ->
            val file = File(appContext.cacheDir, "r50_pico_sample_$idx.jpg")
            if (!file.exists()) {
                val bmp = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
                val canvas = AndroidCanvas(bmp)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f,
                        0f,
                        240f,
                        240f,
                        topColor,
                        bottomColor,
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
                mediaId = idx.toLong() + 1L,
                contentUri = Uri.fromFile(file).toString(),
                dateTakenMillis = 1767264000000L - idx * 3600_000L,
                bucketId = "r50_bucket",
                bucketName = "胶片印样",
            )
        }
    }

    @Test
    fun albumGridRendersUnselectedSelectedAndImportedBadgesAndTogglesSelection() {
        val photos = buildSampleAlbumPhotos()
        val previewOverride = PicoAlbumPreviewOverride(
            accessState = DarkroomMediaAccessState.FULL,
            photos = photos,
            initialSelectedUris = listOf(photos[0].contentUri, photos[4].contentUri),
        )

        composeRule.setContent {
            LifeCameraTheme {
                PicoEmbeddedAlbumPage(
                    importedSourceUris = setOf(photos[2].contentUri),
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
        composeRule.waitForIdle()

        composeRule.onNodeWithText("已选 2 张", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("2", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("✓ 已在架上", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("放入架上 (2)", useUnmergedTree = true).assertIsDisplayed()

        // 取消选中第 1 张后，顶部计数与底部按钮实时更新为 1 张
        composeRule.onNodeWithContentDescription("已选中第 1 张照片").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("已选 1 张", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("放入架上 (1)", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun emptyAlbumRendersThreeLayerJapaneseStationeryIndexAndFitsCompactWidth() {
        val previewOverride = PicoAlbumPreviewOverride(
            accessState = DarkroomMediaAccessState.FULL,
            photos = emptyList(),
            initialSelectedUris = emptyList(),
        )

        composeRule.setContent {
            LifeCameraTheme {
                Box(modifier = Modifier.width(320.dp).height(520.dp)) {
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

        val eyebrowNode = composeRule.onNodeWithText("ALBUM · EMPTY", useUnmergedTree = true)
        val titleNode = composeRule.onNodeWithText("相册里还没有照片", useUnmergedTree = true)
        val guideNode = composeRule.onNodeWithText("向右滑去拍一张，或点右上角切换相册", useUnmergedTree = true)

        eyebrowNode.assertIsDisplayed()
        titleNode.assertIsDisplayed()
        guideNode.assertIsDisplayed()

        val eyebrowBounds = eyebrowNode.getUnclippedBoundsInRoot()
        val titleBounds = titleNode.getUnclippedBoundsInRoot()
        val guideBounds = guideNode.getUnclippedBoundsInRoot()

        assertTrue(
            "顶行眉标应位于手写主标题上方 (eyebrow.bottom=${eyebrowBounds.bottom}, title.top=${titleBounds.top})",
            eyebrowBounds.bottom <= titleBounds.top,
        )
        assertTrue(
            "手写主标题应位于底行柔和引导上方 (title.bottom=${titleBounds.bottom}, guide.top=${guideBounds.top})",
            titleBounds.bottom <= guideBounds.top,
        )

        val eyebrowCenterX = (eyebrowBounds.left + eyebrowBounds.right) / 2f
        val titleCenterX = (titleBounds.left + titleBounds.right) / 2f
        val guideCenterX = (guideBounds.left + guideBounds.right) / 2f
        assertTrue(
            "三层空相册索引文案须水平居中对称",
            kotlin.math.abs((eyebrowCenterX - titleCenterX).value) <= 2f &&
                kotlin.math.abs((titleCenterX - guideCenterX).value) <= 2f,
        )
        assertTrue("320dp 小屏下空相册引导不应越界 (${guideBounds.left}..${guideBounds.right})", guideBounds.left >= 0.dp && guideBounds.right <= 320.dp)
    }

    @Test
    fun deniedStateRendersEditorialTypographyAndPrimaryActionButtons() {
        val previewOverride = PicoAlbumPreviewOverride(
            accessState = DarkroomMediaAccessState.DENIED,
            photos = emptyList(),
            initialSelectedUris = emptyList(),
        )

        composeRule.setContent {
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
        composeRule.waitForIdle()

        val eyebrowBounds = composeRule.onNodeWithText("PHOTO ARCHIVE", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val titleBounds = composeRule.onNodeWithText("翻开你的相册", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val subtitleBounds = composeRule.onNodeWithText("挑选照片，放上你的明信片架", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        composeRule.onNodeWithText("允许访问", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("系统相册", useUnmergedTree = true).assertIsDisplayed()

        assertTrue("未授权态眉标应位于主标题上方", eyebrowBounds.bottom <= titleBounds.top)
        assertTrue("未授权态主标题应位于副标题上方", titleBounds.bottom <= subtitleBounds.top)
    }

    @Test
    fun picoAlbumMaterialAndEditorialContractsAndRedlinesHold() {
        val picoSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")

        // 1. 保留暖奶油色系
        assertTrue(
            "须严格保留 Pico Cam 暖奶油色系",
            picoSrc.contains("val creamSurface = Color(0xFFFBF7F0)") &&
                picoSrc.contains("val warmSand = Color(0xFFF0E7DA)") &&
                picoSrc.contains("val accentTerracotta = Color(0xFFC25B3A)"),
        )

        // 2. 未选态 0.75.dp 顶暗底亮压槽边框 (#6A523B @ 0.14f → #FFFFFF @ 0.55f)
        assertTrue(
            "未选态缩略图须采用 0.75.dp 顶暗底亮胶片印样压槽边框",
            picoSrc.contains("width = 0.75.dp") &&
                picoSrc.contains("Color(0xFF6A523B).copy(alpha = 0.14f)") &&
                picoSrc.contains("Color(0xFFFFFFFF).copy(alpha = 0.55f)"),
        )

        // 3. 选中态 1.5.dp 暖陶土釉面方向微倒角 (#E87852 → #A83E20) + 暖陶土接触影 (#9A3C1E @ 0.22f)
        assertTrue(
            "选中态缩略图须升级为 1.5.dp 暖陶土釉面方向倒角与 #9A3C1E @ 0.22f 接触影",
            picoSrc.contains("width = 1.5.dp") &&
                picoSrc.contains("Color(0xFFE87852)") &&
                picoSrc.contains("Color(0xFFA83E20)") &&
                picoSrc.contains("Color(0xFF9A3C1E).copy(alpha = 0.22f)"),
        )

        // 4. 微章硬件化统一：「✓ 已在架上」暗铜阳极氧化 0.6.dp 顶亮底暗微倒角 + 选中序号圆章 0.6.dp 顶亮釉面微高光
        assertTrue(
            "「✓ 已在架上」胶囊须补齐 0.6.dp 暗铜阳极氧化顶亮底暗微倒角",
            picoSrc.contains("width = 0.6.dp") &&
                picoSrc.contains("Color(0xFFFFFFFF).copy(alpha = 0.22f)") &&
                picoSrc.contains("Color(0xFF000000).copy(alpha = 0.34f)"),
        )
        assertTrue(
            "右上角选中序号圆章须补齐 0.6.dp 顶亮釉面微高光",
            picoSrc.contains("Color(0xFFFFFFFF).copy(alpha = 0.42f)") &&
                picoSrc.contains("Color(0xFF7A2810).copy(alpha = 0.24f)"),
        )

        // 5. 未授权态日系纸品店排版统一
        val deniedStart = picoSrc.indexOf("accessState == DarkroomMediaAccessState.DENIED ->")
        val deniedEnd = picoSrc.indexOf("isLoading && photos.isEmpty() ->", startIndex = deniedStart.coerceAtLeast(0))
        assertTrue("应包含 DENIED 未授权态分支", deniedStart > 0 && deniedEnd > deniedStart)
        val deniedBlock = picoSrc.substring(deniedStart, deniedEnd)
        assertTrue(
            "未授权态眉标 PHOTO ARCHIVE 须采用 LifeFonts.TechMono / 9.5.sp / 1.8.sp / tnum / includeFontPadding = false",
            deniedBlock.contains("text = \"PHOTO ARCHIVE\"") &&
                deniedBlock.contains("fontFamily = LifeFonts.TechMono") &&
                deniedBlock.contains("fontSize = 9.5.sp") &&
                deniedBlock.contains("letterSpacing = 1.8.sp") &&
                deniedBlock.contains("fontFeatureSettings = \"tnum\"") &&
                deniedBlock.contains("PlatformTextStyle(includeFontPadding = false)"),
        )
        assertTrue(
            "未授权态主按钮文字须对齐全站高对比深炭规范 #1C1612",
            deniedBlock.contains("Color(0xFF1C1612)"),
        )

        // 6. 空相册态三层日系纸品索引结构
        val emptyStart = picoSrc.indexOf("photos.isEmpty() ->", startIndex = deniedEnd.coerceAtLeast(0))
        val emptyEnd = picoSrc.indexOf("else -> {", startIndex = emptyStart.coerceAtLeast(0))
        assertTrue("应包含 photos.isEmpty() 空相册态分支", emptyStart > 0 && emptyEnd > emptyStart)
        val emptyBlock = picoSrc.substring(emptyStart, emptyEnd)
        assertTrue(
            "空相册态须包含三层日系纸品索引结构：ALBUM · EMPTY + 手写主标题 + 柔和引导",
            emptyBlock.contains("text = \"ALBUM · EMPTY\"") &&
                emptyBlock.contains("fontFamily = LifeFonts.TechMono") &&
                emptyBlock.contains("fontSize = 9.5.sp") &&
                emptyBlock.contains("letterSpacing = 1.8.sp") &&
                emptyBlock.contains("fontFeatureSettings = \"tnum\"") &&
                emptyBlock.contains("text = \"相册里还没有照片\"") &&
                emptyBlock.contains("fontFamily = LifeFonts.Handwriting") &&
                emptyBlock.contains("fontSize = 16.sp") &&
                emptyBlock.contains("text = \"向右滑去拍一张，或点右上角切换相册\"") &&
                emptyBlock.contains("fontSize = 11.5.sp") &&
                emptyBlock.contains("PlatformTextStyle(includeFontPadding = false)"),
        )

        // 7. 工程红线：零 Compose 绘制画布、零渐变切换、全仓 PBR 资产 < 1.5 MB
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("PicoEmbeddedAlbumPage 严禁新增 Compose 绘制画布", picoSrc.contains(forbiddenCanvas))
        assertFalse("PicoEmbeddedAlbumPage 严禁使用 fadeIn", picoSrc.contains(forbiddenFadeIn))
        assertFalse("PicoEmbeddedAlbumPage 严禁使用 fadeOut", picoSrc.contains(forbiddenFadeOut))
        assertFalse("PicoEmbeddedAlbumPage 严禁使用 Crossfade", picoSrc.contains(forbiddenCrossfade))

        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全仓 PBR 资产总体积 (${totalPbrBytes / 1024} KB) 须严格小于 1.5 MB",
            totalPbrBytes in 1L until 1_500_000L,
        )
    }

    private fun saveCapturedScreenshot(targetDir: String, fileName: String) {
        val outFile = File(targetDir, fileName)
        outFile.parentFile?.mkdirs()
        val androidRule = composeRule as? AndroidComposeTestRule<*, *>
        val bitmap: Bitmap = if (androidRule != null) {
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
        FileOutputStream(outFile).use { out ->
            assertTrue("写入截图失败: ${outFile.absolutePath}", bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
        }
    }

    @Test
    fun capturePicoAlbumGridScreenshotWhenRequested() {
        val targetDir = System.getProperty(CAPTURE_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue("未指定 -D$CAPTURE_DIR_PROPERTY，跳过实渲抓拍", targetDir.isNotEmpty())

        val photos = buildSampleAlbumPhotos()
        val previewOverride = PicoAlbumPreviewOverride(
            accessState = DarkroomMediaAccessState.FULL,
            photos = photos,
            initialSelectedUris = listOf(photos[0].contentUri, photos[4].contentUri),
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
                        importedSourceUris = setOf(photos[2].contentUri),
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
        saveCapturedScreenshot(targetDir, "r50_pico_album_grid.png")
    }

    @Test
    fun capturePicoAlbumEmptyScreenshotWhenRequested() {
        val targetDir = System.getProperty(CAPTURE_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue("未指定 -D$CAPTURE_DIR_PROPERTY，跳过实渲抓拍", targetDir.isNotEmpty())

        val previewOverride = PicoAlbumPreviewOverride(
            accessState = DarkroomMediaAccessState.FULL,
            photos = emptyList(),
            initialSelectedUris = emptyList(),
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
        saveCapturedScreenshot(targetDir, "r50_pico_album_empty.png")
    }

    @Test
    fun capturePicoAlbumDeniedScreenshotWhenRequested() {
        val targetDir = System.getProperty(CAPTURE_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue("未指定 -D$CAPTURE_DIR_PROPERTY，跳过实渲抓拍", targetDir.isNotEmpty())

        val previewOverride = PicoAlbumPreviewOverride(
            accessState = DarkroomMediaAccessState.DENIED,
            photos = emptyList(),
            initialSelectedUris = emptyList(),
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
        saveCapturedScreenshot(targetDir, "r50_pico_album_denied.png")
    }

    companion object {
        private const val CAPTURE_DIR_PROPERTY = "captureScreenshotsDir"
    }
}
