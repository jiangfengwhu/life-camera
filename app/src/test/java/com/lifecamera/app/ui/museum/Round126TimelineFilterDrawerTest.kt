package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PhotoRarity
import com.lifecamera.app.data.PhotoRating
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.theme.LifeCameraTheme
import kotlinx.coroutines.Dispatchers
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
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import java.util.TimeZone

/**
 * R126/130 专属单测套件：首页极简 `INDEX` 索引触发器与底部暖棉纸「藏品索引与时间轴」筛选抽屉。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round126TimelineFilterDrawerTest {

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
        PostcardFlipGuidePrefs.markFlippedPostcardBack(appContext)
        PostcardRackSharedState.rackYawDegrees = 0f
        PostcardRackSharedState.rackScrollOffsetPx = 0f
        PostcardRackSharedState.clearPullOut()
        SerendipityDrawState.resetForTests()
    }

    private fun utcMillis(year: Int, monthOneBased: Int, day: Int, hour: Int = 10): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.clear()
        cal.set(year, monthOneBased - 1, day, hour, 0, 0)
        return cal.timeInMillis
    }

    private fun createGradientPhotoFile(
        name: String,
        topColor: Int,
        bottomColor: Int,
    ): String {
        val file = File(appContext.cacheDir, name)
        if (!file.exists()) {
            val w = 240
            val h = 340
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = AndroidCanvas(bmp)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f,
                    0f,
                    0f,
                    h.toFloat(),
                    topColor,
                    bottomColor,
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.argb(120, 255, 248, 236)
            }
            canvas.drawCircle(w * 0.35f, h * 0.32f, w * 0.14f, glowPaint)
            FileOutputStream(file).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            bmp.recycle()
        }
        return file.absolutePath
    }

    private fun buildRichSampleMemories(): List<MemoryRecord> {
        val p1 = createGradientPhotoFile("r126_p1.jpg", AndroidColor.rgb(228, 174, 130), AndroidColor.rgb(66, 98, 132))
        val p2 = createGradientPhotoFile("r126_p2.jpg", AndroidColor.rgb(206, 186, 152), AndroidColor.rgb(92, 70, 52))
        val p3 = createGradientPhotoFile("r126_p3.jpg", AndroidColor.rgb(138, 168, 146), AndroidColor.rgb(54, 86, 68))
        val p4 = createGradientPhotoFile("r126_p4.jpg", AndroidColor.rgb(226, 162, 134), AndroidColor.rgb(142, 76, 58))
        val p5 = createGradientPhotoFile("r126_p5.jpg", AndroidColor.rgb(174, 194, 214), AndroidColor.rgb(74, 102, 134))
        val p6 = createGradientPhotoFile("r126_p6.jpg", AndroidColor.rgb(208, 188, 172), AndroidColor.rgb(118, 94, 78))

        return listOf(
            MemoryRecord(
                id = "r126-1",
                photoPath = p1,
                note = "海边电车穿过暮色，留声机录下了浪声。",
                location = "镰仓",
                timestampMillis = utcMillis(2027, 1, 2, 16),
                title = "江之电暮色",
                voiceMemoPath = "/tmp/voice_1.m4a",
                voiceDurationMs = 9200L,
                rating = PhotoRating(rarityKey = PhotoRarity.EPIC.englishCode, rateScore = 0.81f),
            ),
            MemoryRecord(
                id = "r126-2",
                photoPath = p2,
                note = "手冲咖啡店的午后斜阳。",
                location = "京都",
                timestampMillis = utcMillis(2027, 1, 1, 14),
                title = "鸭川冬日",
                voiceMemoPath = null,
                rating = PhotoRating(rarityKey = PhotoRarity.COMMON.englishCode, rateScore = 0.25f),
            ),
            MemoryRecord(
                id = "r126-3",
                photoPath = p3,
                note = "",
                location = "京都",
                timestampMillis = utcMillis(2026, 12, 24, 18),
                title = "岚山竹林",
                voiceMemoPath = "/tmp/voice_3.m4a",
                voiceDurationMs = 6400L,
                rating = PhotoRating(rarityKey = PhotoRarity.RARE.englishCode, rateScore = 0.58f),
            ),
            MemoryRecord(
                id = "r126-4",
                photoPath = p4,
                note = "红叶落满石阶的傍晚。",
                location = "奈良",
                timestampMillis = utcMillis(2026, 12, 11, 17),
                title = "古道秋色",
                voiceMemoPath = null,
                rating = PhotoRating(rarityKey = PhotoRarity.LEGENDARY.englishCode, rateScore = 0.89f),
            ),
            MemoryRecord(
                id = "r126-5",
                photoPath = p5,
                note = "",
                location = "横滨",
                timestampMillis = utcMillis(2026, 11, 19, 11),
                title = "港湾微风",
                voiceMemoPath = null,
                rating = PhotoRating(rarityKey = PhotoRarity.UNCOMMON.englishCode, rateScore = 0.46f),
            ),
            MemoryRecord(
                id = "r126-6",
                photoPath = p6,
                note = "纸品店角落的旧台灯。",
                location = "东京",
                timestampMillis = utcMillis(2026, 11, 3, 20),
                title = "银座纸屋",
                voiceMemoPath = null,
                rating = null,
            ),
        )
    }

    private fun resolveAppRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            val candidate = File(dir, "app/src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
            if (candidate.isFile) return File(dir, "app")
            val direct = File(dir, "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
            if (direct.isFile) return dir
            dir = dir.parentFile ?: return dir
        }
        return File(".").absoluteFile
    }

    @Test
    fun pureKotlinFilterAndTimelineGroupingContractCoversSingleCombinedMonthAndEdges() {
        val utc = TimeZone.getTimeZone("UTC")
        val records = buildRichSampleMemories()

        // 1. 默认全量
        assertFalse(GalleryArchiveFilter.ALL.isActive)
        assertEquals(records.size, GalleryArchiveFilterContract.applyFilter(records, GalleryArchiveFilter.ALL, utc).size)
        assertEquals("INDEX", GalleryArchiveFilterContract.formatIndexTriggerLabel(GalleryArchiveFilter.ALL, records.size))

        // 2. 单维筛选：有留声 / 有故事 / 稀有藏品（RARE 及以上）
        val voiceFilter = GalleryArchiveFilter.ALL.toggleVoice()
        val voiceMatches = GalleryArchiveFilterContract.applyFilter(records, voiceFilter, utc)
        assertEquals(listOf("r126-1", "r126-3"), voiceMatches.map { it.id })
        assertEquals("有留声 · 2", GalleryArchiveFilterContract.formatIndexTriggerLabel(voiceFilter, voiceMatches.size))

        val storyFilter = GalleryArchiveFilter.ALL.toggleStory()
        val storyMatches = GalleryArchiveFilterContract.applyFilter(records, storyFilter, utc)
        assertEquals(listOf("r126-1", "r126-2", "r126-4", "r126-6"), storyMatches.map { it.id })
        assertEquals("有故事 · 4", GalleryArchiveFilterContract.formatIndexTriggerLabel(storyFilter, storyMatches.size))

        val rareFilter = GalleryArchiveFilter.ALL.toggleRare()
        val rareMatches = GalleryArchiveFilterContract.applyFilter(records, rareFilter, utc)
        assertEquals(listOf("r126-1", "r126-3", "r126-4"), rareMatches.map { it.id })
        assertEquals("稀有 · 3", GalleryArchiveFilterContract.formatIndexTriggerLabel(rareFilter, rareMatches.size))

        // 3. 组合筛选：有留声 + 有故事 + 稀有藏品
        val combined = voiceFilter.toggleStory().toggleRare()
        val combinedMatches = GalleryArchiveFilterContract.applyFilter(records, combined, utc)
        assertEquals(listOf("r126-1"), combinedMatches.map { it.id })
        assertEquals(3, combined.activeFacetCount)
        assertEquals("筛选 · 1", GalleryArchiveFilterContract.formatIndexTriggerLabel(combined, combinedMatches.size))

        // 4. 按年月筛选与再次点击取消
        val decFilter = GalleryArchiveFilter.ALL.toggleYearMonth("2026.12")
        val decMatches = GalleryArchiveFilterContract.applyFilter(records, decFilter, utc)
        assertEquals(listOf("r126-3", "r126-4"), decMatches.map { it.id })
        assertEquals("2026.12 · 2", GalleryArchiveFilterContract.formatIndexTriggerLabel(decFilter, decMatches.size))
        assertNull(decFilter.toggleYearMonth("2026.12").selectedYearMonth)

        // 5. 空筛选组合（2026.11 + 有留声）
        val emptyCombo = GalleryArchiveFilter(requireVoice = true, selectedYearMonth = "2026.11")
        assertTrue(GalleryArchiveFilterContract.applyFilter(records, emptyCombo, utc).isEmpty())

        // 6. 按年月倒序分组与统计摘要
        val groups = GalleryArchiveFilterContract.groupByYearMonth(records, utc)
        assertEquals(listOf("2027.01", "2026.12", "2026.11"), groups.map { it.yearMonth })
        assertEquals("2027.01 · 2 张", groups[0].formatHeader())
        assertEquals("2026.12 · 2 张", groups[1].formatHeader())
        assertEquals("2026.11 · 2 张", groups[2].formatHeader())

        val summary = GalleryArchiveFilterContract.summarize(records, voiceFilter, utc)
        assertEquals(6, summary.totalCount)
        assertEquals(2, summary.matchedCount)
        assertEquals(2, summary.voiceCount)
        assertEquals(4, summary.storyCount)
        assertEquals(3, summary.rareCount)

        // 7. 异常时间戳与动画进度边界钳位
        assertEquals(GalleryArchiveFilterContract.UNKNOWN_YEAR_MONTH, GalleryArchiveFilterContract.formatYearMonth(0L, utc))
        assertEquals("--.--", GalleryArchiveFilterContract.formatShortMonthDay(-1L, utc))
        assertEquals(0f, GalleryArchiveFilterContract.computeDrawerScrimAlpha(Float.NaN), 0.0001f)
        assertEquals(GalleryTimelineDrawerSpec.SCRIM_MAX_ALPHA, GalleryArchiveFilterContract.computeDrawerScrimAlpha(1.5f), 0.0001f)
        assertEquals(1f, GalleryArchiveFilterContract.computeDrawerTranslationYFraction(Float.NaN), 0.0001f)
        assertEquals(0f, GalleryArchiveFilterContract.computeDrawerTranslationYFraction(1f), 0.0001f)
    }

    @Test
    fun staticPerformanceAndCraftRedLinesHoldForR126Files() {
        val appRoot = resolveAppRoot()
        val gallerySrc = File(appRoot, "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        val contractSrc = File(appRoot, "src/main/java/com/lifecamera/app/ui/museum/GalleryArchiveFilterContract.kt").readText()

        val animateDelegateRegex = Regex("""by\s+animate(?:Float|Dp|Color|Int|Offset)AsState\s*\(""")
        assertEquals("MuseumGalleryScreen.kt 不得包含任何 by animate*AsState", 0, animateDelegateRegex.findAll(gallerySrc).count())
        assertEquals("GalleryArchiveFilterContract.kt 不得包含任何 by animate*AsState", 0, animateDelegateRegex.findAll(contractSrc).count())

        val forbiddenCanvas = "Can" + "vas("
        assertFalse("MuseumGalleryScreen.kt 不得新增 Compose Canvas(", gallerySrc.contains(forbiddenCanvas))
        assertFalse("GalleryArchiveFilterContract.kt 不得包含 Canvas(", contractSrc.contains(forbiddenCanvas))

        val bannedTransitions = listOf("fade" + "In(", "fade" + "Out(", "Cross" + "fade(")
        for (t in bannedTransitions) {
            assertFalse("MuseumGalleryScreen.kt 不得包含 $t", gallerySrc.contains(t))
        }

        assertTrue(
            "抽屉缩略图解码尺寸必须轻量化（<= 200px）",
            GalleryTimelineDrawerSpec.THUMB_DECODE_PX in 96..200,
        )
        assertTrue(
            "GalleryTimelineFilterDrawer 必须使用 spec.THUMB_DECODE_PX 轻量化解码",
            gallerySrc.contains(".size(spec.THUMB_DECODE_PX)"),
        )
    }

    @Test
    fun indexTriggerHiddenWhenEmptyAndInteractiveFilterDrawerWorksEndToEnd() {
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val records = buildRichSampleMemories()
        var currentMemories by mutableStateOf<List<MemoryRecord>>(emptyList())
        var selectedRecord: MemoryRecord? = null

        composeRule.setContent {
            LifeCameraTheme {
                MuseumGalleryScreen(
                    memories = currentMemories,
                    currentIndex = 0,
                    onCurrentIndexChange = {},
                    dimAmount = 0f,
                    tactile = tactile,
                    onSelectExhibit = { selectedRecord = it },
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
        // 1. 空架态零多余按钮：不显示 INDEX 触发器
        assertTrue(
            "空架冷启动态不应显示 INDEX 索引触发器",
            composeRule.onAllNodesWithContentDescription("打开藏品索引与时间轴").fetchSemanticsNodes().isEmpty(),
        )

        // 2. 有藏品态：展开抽屉 -> 筛选「有留声」-> 一键重置 -> 点击缩略图直达详情
        composeRule.runOnUiThread { currentMemories = records }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("打开藏品索引与时间轴")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("藏品索引").assertIsDisplayed()
        composeRule.onNodeWithText("6/6 张").assertIsDisplayed()
        composeRule.onNodeWithText("2027.01 · 2 张").assertIsDisplayed()

        // 勾选「有留声」实时更新匹配数
        composeRule.onNodeWithContentDescription("有留声 2 张").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2/6 张").assertIsDisplayed()

        // 关闭抽屉后，顶栏清晰显示筛选态与一键「全部」复位按钮
        composeRule.onNodeWithContentDescription("关闭藏品索引抽屉").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("有留声 · 2").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("重置筛选，显示全部明信片")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("INDEX").assertIsDisplayed()

        // 再次打开抽屉并点击具体缩略图，直接定位展开该明信片
        composeRule.onNodeWithContentDescription("打开藏品索引与时间轴").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("打开 2027.01 的明信片 01.02").performClick()
        composeRule.waitForIdle()
        assertEquals("r126-1", selectedRecord?.id)
    }

    @Test
    fun indexTriggerDoesNotCollideWithEditorialHeaderAt135xFontScale() {
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val records = buildRichSampleMemories()
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density,
                    fontScale = 1.35f,
                ),
            ) {
                LifeCameraTheme {
                    MuseumGalleryScreen(
                        memories = records,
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
        composeRule.waitForIdle()
        val titleBounds = composeRule.onNodeWithText(GalleryEditorialHeaderSpec.TITLE_TEXT, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val triggerBounds = composeRule.onNodeWithContentDescription("打开藏品索引与时间轴")
            .getUnclippedBoundsInRoot()
        assertTrue(
            "1.35× 字号下右侧 INDEX 触发器(${triggerBounds.left})不得与左侧主标题(${titleBounds.right})重叠",
            triggerBounds.left >= titleBounds.right + 8.dp,
        )
    }

    @Test
    fun captureR126AfterScreenshotsWhenRequested() {
        val rawDir = System.getProperty(CAPTURE_R126_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue(
            "未指定 -D$CAPTURE_R126_DIR_PROPERTY，跳过 R126 截图抓拍",
            rawDir.isNotEmpty(),
        )
        val outDir = File(rawDir).apply { mkdirs() }
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val records = buildRichSampleMemories()

        composeRule.setContent {
            LifeCameraTheme {
                MuseumGalleryScreen(
                    memories = records,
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
        exportPng(File(outDir, "01_home_rack.png"))

        // 展开「藏品索引与时间轴」抽屉
        composeRule.onNodeWithContentDescription("打开藏品索引与时间轴").performClick()
        composeRule.waitForIdle()
        exportPng(File(outDir, "02_timeline_filter_drawer.png"))

        // 勾选「有留声」并收起抽屉，抓拍首页激活筛选态
        composeRule.onNodeWithContentDescription("有留声 2 张").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("关闭藏品索引抽屉").performClick()
        composeRule.waitForIdle()
        exportPng(File(outDir, "03_home_filtered_active.png"))
    }

    private fun exportPng(outFile: File) {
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
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
    }

    companion object {
        private const val CAPTURE_R126_DIR_PROPERTY = "captureScreenshotsDir"
    }
}
