package com.lifecamera.app.ui.album

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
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
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.LocalAlbumPhoto
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.darkroom.BatchImportProgress
import com.lifecamera.app.ui.theme.LifeCameraTheme
import kotlinx.coroutines.Dispatchers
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
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

/**
 * Round 71（日韩潮牌排版与视觉精修 · 暗房印样选片抽屉全局光学基线与防抖收口）单测：
 * 1. 验证 [DarkroomContactSheetTypographySpec] 纯 Kotlin 排版契约常量；
 * 2. 源码静态红线守护：R64 零重组与减弱动效无退化、零新增 Compose 绘制画布、零禁用转场、全仓 PBR `< 1.5 MB`；
 * 3. Robolectric Native Graphics 实渲验证：
 *    - 超长相册名胶囊严格单行省略，不撑破 `30.dp` 胶囊高度；
 *    - 选片序号角标采用 `TechMono` + `tnum` + `includeFontPadding = false` 在 `20.dp` 圆心光学居中；
 *    - 未授权引导态渲染 `PHOTO ARCHIVE` 眉标与清晰主副层级，零截断；
 * 4. 支持 `-DcaptureScreenshotsDir` 门控导出暗房选片态与未授权引导态实渲截图。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round71DarkroomContactSheetTypographyTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var appContext: Application
    private lateinit var tactile: TactileEngine
    private lateinit var samplePhotos: List<LocalAlbumPhoto>

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        tactile = TactileEngine(appContext)
        installSyncCoilLoader()
        samplePhotos = buildSamplePhotos()
    }

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".").absoluteFile
        return when {
            File(cwd, "src/main/java").isDirectory -> cwd
            File(cwd, "app/src/main/java").isDirectory -> File(cwd, "app")
            else -> cwd
        }
    }

    private fun readDrawerSource(): String {
        val file = File(
            resolveAppRoot(),
            "src/main/java/com/lifecamera/app/ui/album/DarkroomContactSheetDrawer.kt",
        )
        assertTrue("Expected DarkroomContactSheetDrawer.kt to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    private fun installSyncCoilLoader() {
        val syncImageLoader = ImageLoader.Builder(appContext)
            .allowHardware(false)
            .crossfade(false)
            .fetcherDispatcher(Dispatchers.Main.immediate)
            .decoderDispatcher(Dispatchers.Main.immediate)
            .interceptorDispatcher(Dispatchers.Main.immediate)
            .transformationDispatcher(Dispatchers.Main.immediate)
            .build()
        Coil.setImageLoader(syncImageLoader)
    }

    private fun buildSamplePhotos(): List<LocalAlbumPhoto> {
        val palettes = listOf(
            intArrayOf(AndroidColor.rgb(214, 178, 138), AndroidColor.rgb(122, 86, 62)),
            intArrayOf(AndroidColor.rgb(162, 184, 198), AndroidColor.rgb(74, 96, 118)),
            intArrayOf(AndroidColor.rgb(198, 162, 146), AndroidColor.rgb(112, 74, 68)),
            intArrayOf(AndroidColor.rgb(176, 192, 160), AndroidColor.rgb(86, 108, 76)),
            intArrayOf(AndroidColor.rgb(220, 196, 162), AndroidColor.rgb(138, 106, 74)),
            intArrayOf(AndroidColor.rgb(156, 164, 182), AndroidColor.rgb(68, 76, 98)),
            intArrayOf(AndroidColor.rgb(208, 170, 152), AndroidColor.rgb(118, 82, 70)),
            intArrayOf(AndroidColor.rgb(184, 188, 168), AndroidColor.rgb(92, 98, 80)),
        )
        val buckets = listOf(
            "相机胶卷",
            SUPER_LONG_BUCKET_NAME,
            "京都岚山",
            "街拍黑白",
        )
        return (1..12).map { index ->
            val file = File(appContext.cacheDir, "r71_sample_photo_$index.jpg")
            if (!file.exists()) {
                val bmp = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
                val colors = palettes[(index - 1) % palettes.size]
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f,
                        0f,
                        160f,
                        160f,
                        colors[0],
                        colors[1],
                        Shader.TileMode.CLAMP,
                    )
                }
                AndroidCanvas(bmp).drawRect(0f, 0f, 160f, 160f, paint)
                FileOutputStream(file).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
                }
                bmp.recycle()
            }
            LocalAlbumPhoto(
                mediaId = index.toLong(),
                contentUri = file.toURI().toString(),
                dateTakenMillis = 1_767_225_600_000L - index * 3_600_000L,
                bucketId = "bucket_${(index - 1) % buckets.size}",
                bucketName = buckets[(index - 1) % buckets.size],
            )
        }
    }

    @Test
    fun typographySpecLocksBaselineTabularAndUnauthorizedConstants() {
        assertFalse("全局须关闭 includeFontPadding", DarkroomContactSheetTypographySpec.INCLUDE_FONT_PADDING)
        assertEquals("tnum", DarkroomContactSheetTypographySpec.TABULAR_NUMERALS_FEATURE)
        assertEquals(0.4f, DarkroomContactSheetTypographySpec.CAPSULE_LETTER_SPACING_SP, 1e-6f)
        assertEquals(1, DarkroomContactSheetTypographySpec.BUCKET_CHIP_MAX_LINES)
        assertEquals(30f, DarkroomContactSheetTypographySpec.BUCKET_CHIP_HEIGHT_DP, 1e-6f)
        assertTrue(
            "分桶胶囊最大宽度须处于合理保护区间",
            DarkroomContactSheetTypographySpec.BUCKET_CHIP_MAX_WIDTH_DP in 110f..180f,
        )
        assertEquals(20f, DarkroomContactSheetTypographySpec.SELECTION_BADGE_SIZE_DP, 1e-6f)
        assertEquals(10f, DarkroomContactSheetTypographySpec.SELECTION_BADGE_FONT_SIZE_SP, 1e-6f)
        assertEquals("PHOTO ARCHIVE", DarkroomContactSheetTypographySpec.UNAUTHORIZED_EYEBROW_TEXT)
        assertEquals(9.5f, DarkroomContactSheetTypographySpec.UNAUTHORIZED_EYEBROW_FONT_SIZE_SP, 1e-6f)
        assertEquals(1.8f, DarkroomContactSheetTypographySpec.UNAUTHORIZED_EYEBROW_LETTER_SPACING_SP, 1e-6f)
        assertEquals("翻开你的相册", DarkroomContactSheetTypographySpec.UNAUTHORIZED_TITLE_TEXT)
        assertEquals("授权读取本地相册即可批量选片导入", DarkroomContactSheetTypographySpec.UNAUTHORIZED_SUBTITLE_TEXT)
    }

    @Test
    fun sourceContractVerifiesTypographyRedlinesAndR64Preservation() {
        val source = readDrawerSource()

        // 1. R64 零重组与减弱动效红线 100% 保留
        assertFalse("禁止组合期委托读取 shimmerTransition.animateFloat", source.contains("by shimmerTransition.animateFloat"))
        assertFalse("禁止组合期委托读取 animateFloatAsState", source.contains("by animateFloatAsState"))
        assertTrue("须保留 shimmerPhaseState", source.contains("val shimmerPhaseState: State<Float>?"))
        assertTrue("须保留 selectedScaleState", source.contains("val selectedScaleState: State<Float>"))
        assertTrue("须保留 badgeAlphaState", source.contains("val badgeAlphaState: State<Float>"))
        assertTrue("须保留 drawWithCache 流光绘制缓存", source.contains(".drawWithCache"))
        assertTrue("须保留 snap() 减弱动效兜底", source.contains("snap()"))

        // 2. 工程红线：零新增 Compose 绘制画布、零禁用转场、全仓 PBR < 1.5 MB
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("DarkroomContactSheetDrawer.kt 严禁新增 Compose 绘制画布", source.contains(forbiddenCanvas))
        assertFalse("DarkroomContactSheetDrawer.kt 严禁使用淡入转场", source.contains(forbiddenFadeIn))
        assertFalse("DarkroomContactSheetDrawer.kt 严禁使用淡出转场", source.contains(forbiddenFadeOut))
        assertFalse("DarkroomContactSheetDrawer.kt 严禁使用交叉淡变", source.contains(forbiddenCrossfade))

        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全仓 PBR 总包体 (${totalPbrBytes / 1024} KB) 须严格 < 1.5 MB",
            totalPbrBytes in 1L until 1_500_000L,
        )

        // 3. 所有 Text 均已补齐 PlatformTextStyle(includeFontPadding = false)
        val textCallCount = Regex("""\bText\s*\(""").findAll(source).count()
        val platformStyleCount = Regex("""includeFontPadding\s*=\s*DarkroomContactSheetTypographySpec\.INCLUDE_FONT_PADDING""")
            .findAll(source)
            .count()
        assertTrue("应包含全部暗房抽屉文本节点（实际 $textCallCount 个）", textCallCount >= 13)
        assertEquals(
            "DarkroomContactSheetDrawer.kt 中全部 $textCallCount 处 Text 均须关闭 includeFontPadding（实际 $platformStyleCount 处）",
            textCallCount,
            platformStyleCount,
        )

        // 4. 动态数字区域（导入、正在装裱、选中序号、PHOTO ARCHIVE 眉标）统一启用 tnum
        val tnumCount = Regex("""fontFeatureSettings\s*=\s*DarkroomContactSheetTypographySpec\.TABULAR_NUMERALS_FEATURE""")
            .findAll(source)
            .count()
        assertTrue("至少 4 处动态数字/等宽眉标文本须启用 tnum（实际 $tnumCount 处）", tnumCount >= 4)

        // 5. 选中序号角标与未授权眉标均切换至 LifeFonts.TechMono，不再使用 FontFamily.Monospace
        assertFalse("选中序号角标须升级为 LifeFonts.TechMono，不再使用 FontFamily.Monospace", source.contains("FontFamily.Monospace"))
        val techMonoCount = Regex("""fontFamily\s*=\s*LifeFonts\.TechMono""").findAll(source).count()
        assertTrue("未授权眉标与选中序号角标均须使用 LifeFonts.TechMono（实际 $techMonoCount 处）", techMonoCount >= 2)
    }

    @Test
    fun runtimeLayoutPreventsLongBucketChipOverflowAndPreservesCapsuleHeight() {
        val reducedPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)

        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF1A1612)),
                ) {
                    val sheetAnim = remember { Animatable(ContactSheetDrawerPhysics.HALF_SHEET_FRACTION) }
                    DarkroomContactSheetDrawer(
                        sheetFractionAnim = sheetAnim,
                        importedSourceUris = setOf(samplePhotos[3].contentUri),
                        importedPhotoIdsBySourceUri = mapOf(samplePhotos[3].contentUri to "imported_4"),
                        tactile = tactile,
                        onSelectPhoto = { _, _ -> },
                        onDismiss = {},
                        batchImportProgress = BatchImportProgress(
                            completedCount = 2,
                            totalCount = 5,
                            succeededCount = 2,
                            failedCount = 0,
                            isRunning = true,
                        ),
                        onCancelBatchImport = {},
                        motionPolicy = reducedPolicy,
                        previewOverride = DarkroomContactSheetPreviewOverride(
                            accessState = DarkroomMediaAccessState.FULL,
                            photos = samplePhotos,
                            initialSelectedUris = listOf(
                                samplePhotos[0].contentUri,
                                samplePhotos[1].contentUri,
                                samplePhotos[2].contentUri,
                            ),
                            initialShowBucketBar = true,
                            initialSelectedBucket = null,
                        ),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. 顶栏与批量装裱进度条关键文案全部正常呈现
        composeRule.onNodeWithText("清除").assertIsDisplayed()
        composeRule.onNodeWithText("全部照片").assertIsDisplayed()
        composeRule.onNodeWithText("导入 (3)").assertIsDisplayed()
        composeRule.onNodeWithText("正在装裱 2/5").assertIsDisplayed()
        composeRule.onNodeWithText("取消").assertIsDisplayed()
        composeRule.onNodeWithText("全部").assertIsDisplayed()

        // 2. 超长相册名胶囊必须受限于 BUCKET_CHIP_MAX_WIDTH_DP 且不撑破 30.dp 高度
        val longChipBounds = composeRule
            .onNodeWithContentDescription("筛选相册 $SUPER_LONG_BUCKET_NAME", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val chipHeightDp = (longChipBounds.bottom - longChipBounds.top).value
        val chipWidthDp = (longChipBounds.right - longChipBounds.left).value
        assertTrue(
            "超长相册名分桶胶囊高度($chipHeightDp dp)绝不能撑破 ${DarkroomContactSheetTypographySpec.BUCKET_CHIP_HEIGHT_DP} dp",
            chipHeightDp <= DarkroomContactSheetTypographySpec.BUCKET_CHIP_HEIGHT_DP + 0.6f,
        )
        assertTrue(
            "超长相册名分桶胶囊宽度($chipWidthDp dp)须受最大宽度保护 <= ${DarkroomContactSheetTypographySpec.BUCKET_CHIP_MAX_WIDTH_DP} dp",
            chipWidthDp <= DarkroomContactSheetTypographySpec.BUCKET_CHIP_MAX_WIDTH_DP + 0.6f,
        )

        // 3. 顶栏三胶囊水平不重叠
        val clearBounds = composeRule.onNodeWithContentDescription("清除已选照片", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val centerBounds = composeRule.onNodeWithContentDescription("切换相册筛选", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val importBounds = composeRule.onNodeWithContentDescription("导入已选的 3 张照片", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        assertTrue("左胶囊与中胶囊不应水平重叠", clearBounds.right.value < centerBounds.left.value)
        assertTrue("中胶囊与右胶囊不应水平重叠", centerBounds.right.value < importBounds.left.value)
    }

    @Test
    fun runtimeLayoutCentersSelectionOrderBadgeOpticallyInCircle() {
        val reducedPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)

        composeRule.setContent {
            LifeCameraTheme {
                Box(modifier = Modifier.size(96.dp)) {
                    LightboxPhotoTile(
                        photo = samplePhotos.first(),
                        isImported = false,
                        selectionOrder = 1,
                        onClick = {},
                        motionPolicy = reducedPolicy,
                        isReducedMotion = true,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val badgeTextBounds = composeRule.onNodeWithText("1", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        // LightboxPhotoTile 96.dp 在选中态缩放 0.965f，角标位于右上角 padding(5.dp) + size(20.dp)
        // 验证选中序号文本中心位于 20.dp 圆心理论位置附近且高度紧凑（无额外字体上下留白）
        val textHeightDp = (badgeTextBounds.bottom - badgeTextBounds.top).value
        assertTrue(
            "关闭 includeFontPadding 后 10.sp 序号文本高度($textHeightDp dp)应紧凑 <= 15.dp",
            textHeightDp in 6f..15f,
        )
        // 理论圆心在未缩放坐标系中为 (96 - 5 - 10, 5 + 10) = (81, 15)，乘以中心缩放 0.965 后约为 (79.845, 16.155)
        val expectedCenterX = 48f + (81f - 48f) * 0.965f
        val expectedCenterY = 48f + (15f - 48f) * 0.965f
        val actualCenterX = (badgeTextBounds.left.value + badgeTextBounds.right.value) / 2f
        val actualCenterY = (badgeTextBounds.top.value + badgeTextBounds.bottom.value) / 2f
        assertTrue(
            "选中序号水平中心($actualCenterX dp)应与角标圆心($expectedCenterX dp)光学居中",
            abs(actualCenterX - expectedCenterX) <= 1.5f,
        )
        assertTrue(
            "选中序号垂直中心($actualCenterY dp)应与角标圆心($expectedCenterY dp)光学居中",
            abs(actualCenterY - expectedCenterY) <= 1.5f,
        )
    }

    @Test
    fun runtimeLayoutRendersUnauthorizedPhotoArchiveEyebrowWithoutTruncation() {
        val reducedPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)

        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF1A1612)),
                ) {
                    val sheetAnim = remember { Animatable(ContactSheetDrawerPhysics.HALF_SHEET_FRACTION) }
                    DarkroomContactSheetDrawer(
                        sheetFractionAnim = sheetAnim,
                        importedSourceUris = emptySet(),
                        importedPhotoIdsBySourceUri = emptyMap(),
                        tactile = tactile,
                        onSelectPhoto = { _, _ -> },
                        onDismiss = {},
                        motionPolicy = reducedPolicy,
                        previewOverride = DarkroomContactSheetPreviewOverride(
                            accessState = DarkroomMediaAccessState.DENIED,
                            photos = emptyList(),
                        ),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val eyebrowBounds = composeRule
            .onNodeWithText(DarkroomContactSheetTypographySpec.UNAUTHORIZED_EYEBROW_TEXT, useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val titleBounds = composeRule
            .onNodeWithText(DarkroomContactSheetTypographySpec.UNAUTHORIZED_TITLE_TEXT, useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val subtitleBounds = composeRule
            .onNodeWithText(DarkroomContactSheetTypographySpec.UNAUTHORIZED_SUBTITLE_TEXT, useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val ctaBounds = composeRule
            .onNodeWithText("允许访问相册", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue("PHOTO ARCHIVE 眉标应具有正向可视宽高且零截断", (eyebrowBounds.right - eyebrowBounds.left).value > 40f)
        assertTrue("PHOTO ARCHIVE 眉标应位于屏幕安全横幅内", eyebrowBounds.left.value >= 24f && eyebrowBounds.right.value <= 388f)
        assertTrue("眉标须位于主标题上方", eyebrowBounds.bottom.value < titleBounds.top.value)
        assertTrue("主标题须位于副文案上方", titleBounds.bottom.value < subtitleBounds.top.value)
        assertTrue("副文案须位于授权按钮上方", subtitleBounds.bottom.value < ctaBounds.top.value)
    }

    @Test
    fun captureRound71ContactSheetSnapshotWhenRequested() {
        val rawDir = System.getProperty(CAPTURE_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue("未指定 -D$CAPTURE_DIR_PROPERTY，跳过选片态截图抓拍", rawDir.isNotEmpty())
        val outDir = File(rawDir).apply { mkdirs() }
        val reducedPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)

        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF1A1612)),
                ) {
                    val sheetAnim = remember { Animatable(ContactSheetDrawerPhysics.HALF_SHEET_FRACTION) }
                    DarkroomContactSheetDrawer(
                        sheetFractionAnim = sheetAnim,
                        importedSourceUris = setOf(samplePhotos[3].contentUri),
                        importedPhotoIdsBySourceUri = mapOf(samplePhotos[3].contentUri to "imported_4"),
                        tactile = tactile,
                        onSelectPhoto = { _, _ -> },
                        onDismiss = {},
                        batchImportProgress = BatchImportProgress(
                            completedCount = 2,
                            totalCount = 5,
                            succeededCount = 2,
                            failedCount = 0,
                            isRunning = true,
                        ),
                        onCancelBatchImport = {},
                        motionPolicy = reducedPolicy,
                        previewOverride = DarkroomContactSheetPreviewOverride(
                            accessState = DarkroomMediaAccessState.FULL,
                            photos = samplePhotos,
                            initialSelectedUris = listOf(
                                samplePhotos[0].contentUri,
                                samplePhotos[1].contentUri,
                                samplePhotos[2].contentUri,
                            ),
                            initialShowBucketBar = true,
                            initialSelectedBucket = null,
                        ),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(160L)
        composeRule.waitForIdle()
        val bmp = runCatching { composeRule.onRoot().captureToImage().asAndroidBitmap() }
            .getOrElse { captureDecorBitmap() }
        saveBitmap(bmp, File(outDir, "01_darkroom_contact_sheet.png"))
    }

    @Test
    fun captureRound71UnauthorizedSnapshotWhenRequested() {
        val rawDir = System.getProperty(CAPTURE_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue("未指定 -D$CAPTURE_DIR_PROPERTY，跳过未授权态截图抓拍", rawDir.isNotEmpty())
        val outDir = File(rawDir).apply { mkdirs() }
        val reducedPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)

        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF1A1612)),
                ) {
                    val sheetAnim = remember { Animatable(ContactSheetDrawerPhysics.HALF_SHEET_FRACTION) }
                    DarkroomContactSheetDrawer(
                        sheetFractionAnim = sheetAnim,
                        importedSourceUris = emptySet(),
                        importedPhotoIdsBySourceUri = emptyMap(),
                        tactile = tactile,
                        onSelectPhoto = { _, _ -> },
                        onDismiss = {},
                        motionPolicy = reducedPolicy,
                        previewOverride = DarkroomContactSheetPreviewOverride(
                            accessState = DarkroomMediaAccessState.DENIED,
                            photos = emptyList(),
                        ),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val bmp = runCatching { composeRule.onRoot().captureToImage().asAndroidBitmap() }
            .getOrElse { captureDecorBitmap() }
        saveBitmap(bmp, File(outDir, "02_darkroom_unauthorized.png"))
    }

    private fun captureDecorBitmap(): Bitmap {
        val androidRule = composeRule as AndroidComposeTestRule<*, *>
        val decorView = androidRule.activity.window.decorView
        val w = decorView.width.coerceAtLeast(1)
        val h = decorView.height.coerceAtLeast(1)
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
            val drawCanvas = AndroidCanvas(bmp)
            decorView.draw(drawCanvas)
        }
    }

    private fun saveBitmap(bmp: Bitmap, outFile: File) {
        FileOutputStream(outFile).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    companion object {
        private const val CAPTURE_DIR_PROPERTY = "captureScreenshotsDir"
        private const val SUPER_LONG_BUCKET_NAME = "东京代官山秋日胶片摄影精选收藏合集2026超长相册名称测试"
    }
}
