package com.lifecamera.app.ui.album

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect as AndroidRect
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import coil.intercept.Interceptor
import coil.transition.Transition
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.LocalAlbumPhoto
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.theme.LifeCameraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

/**
 * Round 74（Batch 20 · 3D 工业设计与材质工艺专家提案 · 暗房灯箱缩略图与导入键帽材质精修）单测与实渲回归套件：
 * 1. 纯 Kotlin 材质契约校验：[DarkroomLightboxMaterialSpec] 全部色值、线宽、透明度与四角零重叠几何边界；
 * 2. 源码与资产红线守护：零新增 Compose 绘制画布、零禁用转场、0 KB 新增 PBR（全仓 `< 1.5 MB`）、
 *    完整保留 R64 60fps 零重组/减弱动效契约与 R71 排版/预览覆盖契约；
 * 3. Robolectric Native Graphics 实渲验证：复用 [DarkroomContactSheetPreviewOverride] 注入多图 + 已导入态 + 选中 3 张态，
 *    并在传入 `-DcaptureScreenshotsDir` 时用纯 Kotlin/Android 位图绘制导出 Before/After 整屏与 2×~3× 微距特写对比图。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round74DarkroomLightboxTileAndImportCtaMaterialTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var appContext: Application
    private lateinit var tactile: TactileEngine
    private lateinit var samplePhotos: List<LocalAlbumPhoto>

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        tactile = TactileEngine(appContext)
        val loader = ImageLoader.Builder(appContext)
            .allowHardware(false)
            .crossfade(false)
            .components {
                add(
                    Interceptor { chain ->
                        val noFadeReq = chain.request.newBuilder()
                            .transitionFactory(Transition.Factory.NONE)
                            .build()
                        chain.proceed(noFadeReq)
                    },
                )
            }
            .build()
        Coil.setImageLoader(loader)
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

    private fun intersectionArea(
        a: DarkroomLightboxMaterialSpec.BevelEdgeRect,
        b: DarkroomLightboxMaterialSpec.BevelEdgeRect,
    ): Float {
        val overlapW = (min(a.right, b.right) - max(a.left, b.left)).coerceAtLeast(0f)
        val overlapH = (min(a.bottom, b.bottom) - max(a.top, b.top)).coerceAtLeast(0f)
        return overlapW * overlapH
    }

    private fun buildSamplePhotos(): List<LocalAlbumPhoto> {
        val palettes = listOf(
            intArrayOf(AndroidColor.rgb(222, 186, 146), AndroidColor.rgb(112, 78, 56)),
            intArrayOf(AndroidColor.rgb(154, 182, 200), AndroidColor.rgb(58, 82, 108)),
            intArrayOf(AndroidColor.rgb(206, 158, 138), AndroidColor.rgb(98, 62, 56)),
            intArrayOf(AndroidColor.rgb(174, 194, 158), AndroidColor.rgb(74, 98, 66)),
            intArrayOf(AndroidColor.rgb(224, 198, 162), AndroidColor.rgb(126, 94, 66)),
            intArrayOf(AndroidColor.rgb(152, 162, 184), AndroidColor.rgb(58, 68, 92)),
            intArrayOf(AndroidColor.rgb(212, 174, 150), AndroidColor.rgb(108, 74, 62)),
            intArrayOf(AndroidColor.rgb(186, 192, 168), AndroidColor.rgb(82, 92, 74)),
        )
        val buckets = listOf("相机胶卷", "京都岚山", "街拍黑白", "胶片日记")
        return (1..20).map { index ->
            val file = File(appContext.cacheDir, "r74_sample_photo_$index.jpg")
            if (!file.exists()) {
                val bmp = Bitmap.createBitmap(180, 180, Bitmap.Config.ARGB_8888)
                val colors = palettes[(index - 1) % palettes.size]
                val canvas = AndroidCanvas(bmp)
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f,
                        0f,
                        180f,
                        180f,
                        colors[0],
                        colors[1],
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, 180f, 180f, bgPaint)
                val sunPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = AndroidColor.argb(120, 252, 236, 206)
                }
                canvas.drawCircle(54f + (index % 3) * 24f, 52f + (index % 2) * 18f, 26f, sunPaint)
                val horizonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = AndroidColor.argb(90, 38, 30, 24)
                }
                canvas.drawRect(0f, 128f, 180f, 180f, horizonPaint)
                FileOutputStream(file).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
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

    private fun captureDecorBitmap(): Bitmap {
        val androidRule = composeRule as AndroidComposeTestRule<*, *>
        val decorView = androidRule.activity.window.decorView
        val w = decorView.width.coerceAtLeast(1)
        val h = decorView.height.coerceAtLeast(1)
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
            decorView.draw(AndroidCanvas(bmp))
        }
    }

    @Test
    fun materialSpecLocksAllConstantsAndZeroOverlapGeometry() {
        // 1. 顶栏「导入 (N)」陶土釉面键帽常量
        assertEquals(0xFFC95D48L, DarkroomLightboxMaterialSpec.IMPORT_CTA_GLAZE_TOP_ARGB)
        assertEquals(0xFFB85242L, DarkroomLightboxMaterialSpec.IMPORT_CTA_GLAZE_MID_ARGB)
        assertEquals(0xFF9E4133L, DarkroomLightboxMaterialSpec.IMPORT_CTA_GLAZE_BOTTOM_ARGB)
        assertEquals(0.85f, DarkroomLightboxMaterialSpec.IMPORT_CTA_LOCKED_ALPHA, 1e-6f)
        assertEquals(0.7f, DarkroomLightboxMaterialSpec.IMPORT_CTA_BEVEL_WIDTH_DP, 1e-6f)
        assertEquals(0xFFFFEDE0L, DarkroomLightboxMaterialSpec.IMPORT_CTA_BEVEL_TOP_ARGB)
        assertEquals(0.34f, DarkroomLightboxMaterialSpec.IMPORT_CTA_BEVEL_TOP_ALPHA, 1e-6f)
        assertEquals(0xFF5E2216L, DarkroomLightboxMaterialSpec.IMPORT_CTA_BEVEL_BOTTOM_ARGB)
        assertEquals(0.42f, DarkroomLightboxMaterialSpec.IMPORT_CTA_BEVEL_BOTTOM_ALPHA, 1e-6f)
        assertEquals(1.0f, DarkroomLightboxMaterialSpec.IMPORT_CTA_CONTACT_SHADOW_OFFSET_Y_DP, 1e-6f)
        assertEquals(0xFF2B1C0EL, DarkroomLightboxMaterialSpec.IMPORT_CTA_CONTACT_SHADOW_ARGB)
        assertEquals(0.22f, DarkroomLightboxMaterialSpec.IMPORT_CTA_CONTACT_SHADOW_ALPHA, 1e-6f)

        // 2. LightboxPhotoTile 照片区压槽内微影常量
        assertEquals(0.65f, DarkroomLightboxMaterialSpec.TILE_MOUNT_BEVEL_WIDTH_DP, 1e-6f)
        assertEquals(0xFF2C1E12L, DarkroomLightboxMaterialSpec.TILE_MOUNT_TOP_LEFT_SHADOW_ARGB)
        assertEquals(0.14f, DarkroomLightboxMaterialSpec.TILE_MOUNT_TOP_LEFT_SHADOW_ALPHA, 1e-6f)
        assertEquals(0xFFFFFDF8L, DarkroomLightboxMaterialSpec.TILE_MOUNT_BOTTOM_RIGHT_HIGHLIGHT_ARGB)
        assertEquals(0.42f, DarkroomLightboxMaterialSpec.TILE_MOUNT_BOTTOM_RIGHT_HIGHLIGHT_ALPHA, 1e-6f)

        // 3. LightboxPhotoTile 选中态陶土釉面框常量
        assertEquals(1.5f, DarkroomLightboxMaterialSpec.TILE_SELECTED_BORDER_WIDTH_DP, 1e-6f)
        assertEquals(0xFFE07855L, DarkroomLightboxMaterialSpec.TILE_SELECTED_GLAZE_TOP_ARGB)
        assertEquals(0xFFC25336L, DarkroomLightboxMaterialSpec.TILE_SELECTED_GLAZE_MID_ARGB)
        assertEquals(0xFFA84228L, DarkroomLightboxMaterialSpec.TILE_SELECTED_GLAZE_BOTTOM_ARGB)
        assertEquals(0xFFFDFBF7L, DarkroomLightboxMaterialSpec.TILE_UNSELECTED_BORDER_ARGB)

        // 4. 右上角选中序号章 & 已导入勾选章阳极氧化微倒角与接触底影常量
        assertEquals(0.6f, DarkroomLightboxMaterialSpec.BADGE_BEVEL_WIDTH_DP, 1e-6f)
        assertEquals(0xFFFFFFFFL, DarkroomLightboxMaterialSpec.BADGE_BEVEL_TOP_ARGB)
        assertEquals(0.30f, DarkroomLightboxMaterialSpec.BADGE_BEVEL_TOP_ALPHA, 1e-6f)
        assertEquals(0xFF000000L, DarkroomLightboxMaterialSpec.BADGE_BEVEL_BOTTOM_ARGB)
        assertEquals(0.40f, DarkroomLightboxMaterialSpec.BADGE_BEVEL_BOTTOM_ALPHA, 1e-6f)
        assertEquals(0.8f, DarkroomLightboxMaterialSpec.BADGE_CONTACT_SHADOW_OFFSET_Y_DP, 1e-6f)
        assertEquals(0xFF2B1C0EL, DarkroomLightboxMaterialSpec.BADGE_CONTACT_SHADOW_ARGB)
        assertEquals(0.32f, DarkroomLightboxMaterialSpec.BADGE_CONTACT_SHADOW_ALPHA, 1e-6f)

        // 5. 底部 44×5.dp 凹刻拉手垂直凹槽倒角常量
        assertEquals(0.6f, DarkroomLightboxMaterialSpec.HANDLE_BEVEL_WIDTH_DP, 1e-6f)
        assertEquals(0xFF4F473EL, DarkroomLightboxMaterialSpec.HANDLE_BEVEL_TOP_ARGB)
        assertEquals(0.26f, DarkroomLightboxMaterialSpec.HANDLE_BEVEL_TOP_ALPHA, 1e-6f)
        assertEquals(0xFFFFFDF8L, DarkroomLightboxMaterialSpec.HANDLE_BEVEL_BOTTOM_ARGB)
        assertEquals(0.68f, DarkroomLightboxMaterialSpec.HANDLE_BEVEL_BOTTOM_ALPHA, 1e-6f)

        // 6. 四角零重叠几何边界安全校验（零 / 负 / NaN / Infinity）
        assertNull(DarkroomLightboxMaterialSpec.computeFourEdgeRects(0f, 100f, 2f))
        assertNull(DarkroomLightboxMaterialSpec.computeFourEdgeRects(100f, 0f, 2f))
        assertNull(DarkroomLightboxMaterialSpec.computeFourEdgeRects(-10f, 100f, 2f))
        assertNull(DarkroomLightboxMaterialSpec.computeFourEdgeRects(100f, -1f, 2f))
        assertNull(DarkroomLightboxMaterialSpec.computeFourEdgeRects(100f, 100f, 0f))
        assertNull(DarkroomLightboxMaterialSpec.computeFourEdgeRects(100f, 100f, -0.5f))
        assertNull(DarkroomLightboxMaterialSpec.computeFourEdgeRects(Float.NaN, 100f, 2f))
        assertNull(DarkroomLightboxMaterialSpec.computeFourEdgeRects(100f, Float.NaN, 2f))
        assertNull(DarkroomLightboxMaterialSpec.computeFourEdgeRects(100f, 100f, Float.NaN))
        assertNull(DarkroomLightboxMaterialSpec.computeFourEdgeRects(Float.POSITIVE_INFINITY, 100f, 2f))
        assertNull(DarkroomLightboxMaterialSpec.computeFourEdgeRects(100f, Float.NEGATIVE_INFINITY, 2f))

        // 7. 常规 / 方形 / 极小 / 超限钳位尺寸：任意两边交集面积恒为 0，且总覆盖面积严格等于外框面积
        val cases = listOf(
            Triple(246f, 246f, 1.70625f), // 420dpi 下 4 列灯箱方格 + 0.65.dp
            Triple(180f, 120f, 2.0f),     // 非方比例
            Triple(6f, 4f, 1.2f),         // 极小尺寸
            Triple(3f, 5f, 12f),          // 线宽超出半边长时的钳位安全态
        )
        for ((w, h, rawBevel) in cases) {
            val geom = DarkroomLightboxMaterialSpec.computeFourEdgeRects(w, h, rawBevel)
            assertNotNull("合法尺寸 ($w x $h, bevel=$rawBevel) 须返回四边几何", geom)
            val edges = listOf(geom!!.top, geom.left, geom.bottom, geom.right)
            for (edge in edges) {
                assertTrue("边宽须非负", edge.width >= 0f)
                assertTrue("边高须非负", edge.height >= 0f)
                assertTrue("边左缘不得越界", edge.left >= -1e-4f)
                assertTrue("边顶缘不得越界", edge.top >= -1e-4f)
                assertTrue("边右缘不得越界", edge.right <= w + 1e-4f)
                assertTrue("边底缘不得越界", edge.bottom <= h + 1e-4f)
            }
            for (i in edges.indices) {
                for (j in (i + 1) until edges.size) {
                    assertEquals(
                        "边 $i 与边 $j 在尺寸 ($w x $h) 下交集面积须恒为 0",
                        0f,
                        intersectionArea(edges[i], edges[j]),
                        1e-4f,
                    )
                }
            }
            val b = rawBevel.coerceAtMost(minOf(w, h) * 0.5f)
            val expectedArea = w * h - (w - 2f * b) * (h - 2f * b)
            val actualArea = edges.sumOf { (it.width * it.height).toDouble() }.toFloat()
            assertEquals("四边覆盖面积须严格等于外框面积", expectedArea, actualArea, 0.01f)
        }
    }

    @Test
    fun sourceRedlinesVerifyZeroCanvasZeroFadeZeroPbrAndR64R71Preservation() {
        val source = readDrawerSource()

        // 1. 工程红线：零新增 Compose 绘制画布、零禁用转场
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("DarkroomContactSheetDrawer.kt 严禁新增 Compose 绘制画布", source.contains(forbiddenCanvas))
        assertFalse("DarkroomContactSheetDrawer.kt 严禁使用淡入转场", source.contains(forbiddenFadeIn))
        assertFalse("DarkroomContactSheetDrawer.kt 严禁使用淡出转场", source.contains(forbiddenFadeOut))
        assertFalse("DarkroomContactSheetDrawer.kt 严禁使用交叉淡变", source.contains(forbiddenCrossfade))

        // 2. 0 KB 新增 PBR，全仓 PBR 总包体 < 1.5 MB
        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全仓 PBR 总包体 (${totalPbrBytes / 1024} KB) 须严格 < 1.5 MB",
            totalPbrBytes in 1L until 1_500_000L,
        )

        // 3. 100% 保留 R64 零重组与减弱动效兜底
        assertFalse("禁止组合期委托读取 shimmerTransition.animateFloat", source.contains("by shimmerTransition.animateFloat"))
        assertFalse("禁止组合期委托读取 animateFloatAsState", source.contains("by animateFloatAsState"))
        assertTrue("须保留 shimmerPhaseState", source.contains("val shimmerPhaseState: State<Float>?"))
        assertTrue("须保留 selectedScaleState", source.contains("val selectedScaleState: State<Float>"))
        assertTrue("须保留 badgeAlphaState", source.contains("val badgeAlphaState: State<Float>"))
        assertTrue("须保留 snap() 减弱动效兜底", source.contains("snap()"))
        assertTrue("须保留 ReducedMotionAdaptationSpec", source.contains("ReducedMotionAdaptationSpec.resolveMotionPolicy"))

        // 4. 100% 保留 R71 排版规范与预览覆盖配置
        assertTrue("须保留 DarkroomContactSheetTypographySpec", source.contains("object DarkroomContactSheetTypographySpec"))
        assertTrue("须保留 DarkroomContactSheetPreviewOverride", source.contains("data class DarkroomContactSheetPreviewOverride"))

        // 5. R74 工业材质契约与 drawWithCache 零重组接线
        assertTrue("须定义 DarkroomLightboxMaterialSpec", source.contains("object DarkroomLightboxMaterialSpec"))
        assertTrue("须接入顶栏导入键帽接触微影", source.contains(".darkroomImportCtaContactShadow()"))
        assertTrue("须接入顶栏导入键帽陶土釉面与微倒角", source.contains(".darkroomImportCtaGlazeAndBevel()"))
        assertTrue("须接入缩略图选中态陶土釉面外框", source.contains(".darkroomTileOuterFrame("))
        assertTrue("须接入缩略图照片区压槽内微影", source.contains(".darkroomTileMountBevel()"))
        assertTrue("须接入角标暖褐接触底影", source.contains(".darkroomBadgeContactShadow()"))
        assertTrue("须接入角标阳极氧化微倒角", source.contains(".darkroomBadgeAnodizedBevel()"))
        assertTrue("须接入底部凹刻拉手垂直凹槽倒角", source.contains(".darkroomGrabHandleRecessedBevel()"))
        assertTrue("须使用 onDrawWithContent", source.contains("onDrawWithContent {"))
        assertTrue("须使用 onDrawBehind", source.contains("onDrawBehind {"))
    }

    @Test
    fun nativeGraphicsRendersDrawerAndExportsBeforeAfterComparisonsWhenRequested() {
        val reducedPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)

        composeRule.mainClock.autoAdvance = false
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
                        importedSourceUris = setOf(
                            samplePhotos[3].contentUri,
                            samplePhotos[4].contentUri,
                        ),
                        importedPhotoIdsBySourceUri = mapOf(
                            samplePhotos[3].contentUri to "imported_4",
                            samplePhotos[4].contentUri to "imported_5",
                        ),
                        tactile = tactile,
                        onSelectPhoto = { _, _ -> },
                        onDismiss = {},
                        motionPolicy = reducedPolicy,
                        previewOverride = DarkroomContactSheetPreviewOverride(
                            accessState = DarkroomMediaAccessState.FULL,
                            photos = samplePhotos,
                            initialSelectedUris = listOf(
                                samplePhotos[0].contentUri,
                                samplePhotos[1].contentUri,
                                samplePhotos[2].contentUri,
                            ),
                            initialShowBucketBar = false,
                            initialSelectedBucket = null,
                        ),
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(16L)
        ShadowLooper.idleMainLooper()
        Thread.sleep(450L)
        repeat(10) {
            ShadowLooper.idleMainLooper()
            composeRule.mainClock.advanceTimeBy(32L)
        }

        // 1. 断言顶栏三键与选中序号角标正常呈现
        composeRule.onNodeWithText("清除").assertIsDisplayed()
        composeRule.onNodeWithText("全部照片").assertIsDisplayed()
        composeRule.onNodeWithText("导入 (3)").assertIsDisplayed()
        composeRule.onNodeWithText("1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("2", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("3", useUnmergedTree = true).assertIsDisplayed()

        val importBounds = composeRule
            .onNodeWithContentDescription("导入已选的 3 张照片", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val handleBounds = composeRule
            .onNodeWithContentDescription("拖动调节选片抽屉高度或收起", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val afterBmp = runCatching { composeRule.onRoot().captureToImage().asAndroidBitmap() }
            .getOrElse { captureDecorBitmap() }
        assertTrue("After 整屏截图尺寸须有效", afterBmp.width > 400 && afterBmp.height > 800)

        // 2. 如传入 -DcaptureScreenshotsDir，则落盘 After 原图并在存在 Before 基线时用纯 Android Bitmap 拼接 2 组对比图
        val outDirPath = System.getProperty(CAPTURE_DIR_PROPERTY)?.trim().orEmpty()
        if (outDirPath.isNotEmpty()) {
            val outDir = File(outDirPath).apply { mkdirs() }
            val afterRawFile = File(outDir, "r74_after_full.png")
            saveBitmap(afterBmp, afterRawFile)

            val beforeCandidates = listOf(
                File(outDir, "r74_before_full.png"),
                File("/tmp/r74_before/r74_before_full.png"),
            )
            val beforeFile = beforeCandidates.firstOrNull { it.isFile }
            if (beforeFile != null) {
                val beforeBmp = BitmapFactory.decodeFile(beforeFile.absolutePath)
                if (beforeBmp != null) {
                    val fullCompare = stitchFullBeforeAfter(beforeBmp, afterBmp)
                    val fullOut = File(outDir, "r74_darkroom_drawer_full_before_after.png")
                    saveBitmap(fullCompare, fullOut)
                    fullCompare.recycle()

                    val closeupCompare = stitchCloseupBeforeAfter(
                        beforeBmp = beforeBmp,
                        afterBmp = afterBmp,
                        importRect = AndroidRect(
                            (importBounds.left.toInt() - 28).coerceAtLeast(0),
                            (importBounds.top.toInt() - 22).coerceAtLeast(0),
                            (importBounds.right.toInt() + 28).coerceAtMost(afterBmp.width),
                            (importBounds.bottom.toInt() + 24).coerceAtMost(afterBmp.height),
                        ),
                        handleRect = AndroidRect(
                            ((handleBounds.left + handleBounds.right) / 2f - 120f).toInt().coerceAtLeast(0),
                            (handleBounds.top.toInt() - 8).coerceAtLeast(0),
                            ((handleBounds.left + handleBounds.right) / 2f + 120f).toInt().coerceAtMost(afterBmp.width),
                            (handleBounds.bottom.toInt() + 12).coerceAtMost(afterBmp.height),
                        ),
                    )
                    val closeupOut = File(outDir, "r74_darkroom_cta_and_tiles_2x_closeup.png")
                    saveBitmap(closeupCompare, closeupOut)
                    closeupCompare.recycle()

                    beforeBmp.recycle()
                    assertTrue("须生成整屏 Before/After 对比图", fullOut.isFile && fullOut.length() > 0L)
                    assertTrue("须生成 2x~3x 局部特写对比图", closeupOut.isFile && closeupOut.length() > 0L)
                }
            }
        }
        afterBmp.recycle()
    }

    private fun stitchFullBeforeAfter(beforeBmp: Bitmap, afterBmp: Bitmap): Bitmap {
        val gap = 36
        val pad = 36
        val headerH = 88
        val panelW = min(beforeBmp.width, afterBmp.width)
        val panelH = min(beforeBmp.height, afterBmp.height)
        val totalW = pad * 2 + panelW * 2 + gap
        val totalH = pad * 2 + headerH + panelH
        val out = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(out)
        canvas.drawColor(AndroidColor.rgb(24, 21, 18))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(245, 240, 232)
            textSize = 40f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(224, 120, 85)
            textSize = 40f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val leftX = pad
        val rightX = pad + panelW + gap
        val topY = pad + headerH

        canvas.drawText("BEFORE (Flat Baseline)", leftX + panelW * 0.5f, pad + 56f, titlePaint)
        canvas.drawText("AFTER (Round 74 Material Craft)", rightX + panelW * 0.5f, pad + 56f, accentPaint)

        canvas.drawBitmap(
            beforeBmp,
            AndroidRect(0, 0, panelW, panelH),
            AndroidRect(leftX, topY, leftX + panelW, topY + panelH),
            bitmapPaint,
        )
        canvas.drawBitmap(
            afterBmp,
            AndroidRect(0, 0, panelW, panelH),
            AndroidRect(rightX, topY, rightX + panelW, topY + panelH),
            bitmapPaint,
        )
        return out
    }

    private fun stitchCloseupBeforeAfter(
        beforeBmp: Bitmap,
        afterBmp: Bitmap,
        importRect: AndroidRect,
        handleRect: AndroidRect,
    ): Bitmap {
        // 第 1 行：顶栏「导入 (3)」陶土釉面键帽（3x）
        // 第 2 行：缩略图（左：选中态 #1 釉面框 + 压槽内影 + 阳极氧化序号章；右：已导入态 ✓ 压槽内影 + 阳极氧化勾选章）（2.5x）
        // 第 3 行：底部 44×5.dp 凹刻拉手垂直凹槽倒角（3x）
        val w = min(beforeBmp.width, afterBmp.width)
        val h = min(beforeBmp.height, afterBmp.height)
        val selectedTileRect = AndroidRect(
            (w * 0.025f).toInt(),
            (h * 0.058f).toInt(),
            (w * 0.275f).toInt(),
            (h * 0.172f).toInt(),
        )
        val importedTileRect = AndroidRect(
            (w * 0.725f).toInt(),
            (h * 0.058f).toInt(),
            (w * 0.975f).toInt(),
            (h * 0.172f).toInt(),
        )

        val pad = 32
        val gap = 28
        val rowLabelH = 52
        val headerH = 74

        val ctaScale = 3.0f
        val ctaW = (importRect.width() * ctaScale).toInt()
        val ctaH = (importRect.height() * ctaScale).toInt()

        val tileScale = 2.4f
        val singleTileW = (selectedTileRect.width() * tileScale).toInt()
        val tileH = (selectedTileRect.height() * tileScale).toInt()
        val tilePairGap = 16
        val tilePairW = singleTileW * 2 + tilePairGap

        val handleScale = 3.0f
        val handleW = (handleRect.width() * handleScale).toInt()
        val handleH = (handleRect.height() * handleScale).toInt()

        val colW = maxOf(ctaW, tilePairW, handleW)
        val totalW = pad * 2 + colW * 2 + gap
        val totalH = pad * 2 + headerH +
            (rowLabelH + ctaH + 28) +
            (rowLabelH + tileH + 28) +
            (rowLabelH + handleH)

        val out = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(out)
        canvas.drawColor(AndroidColor.rgb(24, 21, 18))

        val colBeforePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(240, 234, 224)
            textSize = 36f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val colAfterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(224, 120, 85)
            textSize = 36f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val rowLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(198, 190, 178)
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.LEFT
        }
        val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val leftColX = pad
        val rightColX = pad + colW + gap
        canvas.drawText("BEFORE (2.4x–3x Closeup)", leftColX + colW * 0.5f, pad + 48f, colBeforePaint)
        canvas.drawText("AFTER · Round 74 (2.4x–3x Closeup)", rightColX + colW * 0.5f, pad + 48f, colAfterPaint)

        var y = pad + headerH

        // Row 1: Import CTA 3x
        canvas.drawText("1. Import (3) Terracotta Glaze Capsule + 0.7dp Bevel + 1.0dp Contact Shadow (3x)", pad.toFloat(), y + 34f, rowLabelPaint)
        y += rowLabelH
        val ctaOffsetX = (colW - ctaW) / 2
        canvas.drawBitmap(beforeBmp, importRect, AndroidRect(leftColX + ctaOffsetX, y, leftColX + ctaOffsetX + ctaW, y + ctaH), bmpPaint)
        canvas.drawBitmap(afterBmp, importRect, AndroidRect(rightColX + ctaOffsetX, y, rightColX + ctaOffsetX + ctaW, y + ctaH), bmpPaint)
        y += ctaH + 28

        // Row 2: Selected Tile + Imported Tile 2.4x
        canvas.drawText("2. Selected Tile (1.5dp Glaze Frame + 0.65dp Mount Bevel + Anodized Badge) & Imported Check Badge (2.4x)", pad.toFloat(), y + 34f, rowLabelPaint)
        y += rowLabelH
        val tileOffsetX = (colW - tilePairW) / 2
        canvas.drawBitmap(beforeBmp, selectedTileRect, AndroidRect(leftColX + tileOffsetX, y, leftColX + tileOffsetX + singleTileW, y + tileH), bmpPaint)
        canvas.drawBitmap(beforeBmp, importedTileRect, AndroidRect(leftColX + tileOffsetX + singleTileW + tilePairGap, y, leftColX + tileOffsetX + tilePairW, y + tileH), bmpPaint)
        canvas.drawBitmap(afterBmp, selectedTileRect, AndroidRect(rightColX + tileOffsetX, y, rightColX + tileOffsetX + singleTileW, y + tileH), bmpPaint)
        canvas.drawBitmap(afterBmp, importedTileRect, AndroidRect(rightColX + tileOffsetX + singleTileW + tilePairGap, y, rightColX + tileOffsetX + tilePairW, y + tileH), bmpPaint)
        y += tileH + 28

        // Row 3: Bottom 44x5dp Grab Handle 3x
        canvas.drawText("3. Bottom 44x5dp Recessed Grab Handle 0.6dp Vertical Bevel (3x)", pad.toFloat(), y + 34f, rowLabelPaint)
        y += rowLabelH
        val handleOffsetX = (colW - handleW) / 2
        canvas.drawBitmap(beforeBmp, handleRect, AndroidRect(leftColX + handleOffsetX, y, leftColX + handleOffsetX + handleW, y + handleH), bmpPaint)
        canvas.drawBitmap(afterBmp, handleRect, AndroidRect(rightColX + handleOffsetX, y, rightColX + handleOffsetX + handleW, y + handleH), bmpPaint)

        return out
    }

    private fun saveBitmap(bmp: Bitmap, outFile: File) {
        FileOutputStream(outFile).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 96, out)
        }
    }

    companion object {
        private const val CAPTURE_DIR_PROPERTY = "captureScreenshotsDir"
    }
}
