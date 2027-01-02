package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.ui.detail.CassetteDeckPhase
import com.lifecamera.app.ui.theme.LifeCameraTheme
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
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
 * Round 67/100（日韩潮牌纸品店排版精雕 · 明信片背面光学排版收口）单测：
 * 1. 验证 [PostcardBackTypographyParitySpec] 纯 Kotlin 契约（正文只读/编辑/占位符行高、字号、字距、`includeFontPadding = false` 与净 0.dp 边距）；
 * 2. 验证 Robolectric Native Graphics 实渲态下：
 *    - 切入/退出编辑态时，正文首行墨迹与布局坐标 0px 跳动；
 *    - 活版眉标 `POST CARD  ·  NO.01` 与保存微标 `✓ 已存` 垂直中心绝对光学齐平；
 *    - 右下 `— 像诉` 落款与左下物理编辑微开关垂直中心绝对光学齐平；
 * 3. 验证源码契约与工程红线（零新增 Compose 绘制画布、零禁用转场、全仓 PBR `< 1.5 MB`）；
 * 4. 受 `-DcaptureScreenshotsDir` 门控的 Before / After 实渲对比截图抓拍。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round67PostcardBackTypographyParityTest {

    @get:Rule
    val composeRule = createComposeRule()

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

    @Test
    fun typographyParitySpecLocksZeroJumpStoryAndChromeOpticalMetrics() {
        val readonly = PostcardBackTypographyParitySpec.readonlyStoryMetrics()
        val edit = PostcardBackTypographyParitySpec.editStoryMetrics()
        val placeholder = PostcardBackTypographyParitySpec.editStoryPlaceholderMetrics()

        assertEquals(readonly, edit)
        assertEquals(edit, placeholder)
        assertFalse("正文排版须关闭 includeFontPadding", readonly.includeFontPadding)
        assertEquals(16f, readonly.fontSizeSp, 1e-6f)
        assertEquals(26f, readonly.lineHeightSp, 1e-6f)
        assertEquals(0.6f, readonly.letterSpacingSp, 1e-6f)
        assertEquals(0f, readonly.netHorizontalInsetDp, 1e-6f)
        assertEquals(0f, readonly.netVerticalInsetDp, 1e-6f)
        assertTrue("只读 ↔ 编辑态必须满足 0px 跳动契约", PostcardBackTypographyParitySpec.hasZeroPixelStoryJump())

        assertEquals(0f, PostcardBackTypographyParitySpec.netLocationEditHorizontalInsetDp(), 1e-6f)
        assertEquals(0f, PostcardBackTypographyParitySpec.netLocationEditVerticalInsetDp(), 1e-6f)

        val eyebrow = PostcardBackTypographyParitySpec.eyebrowMetrics()
        val savingBadge = PostcardBackTypographyParitySpec.savingBadgeMetrics()
        val date = PostcardBackTypographyParitySpec.dateMetrics()
        val signature = PostcardBackTypographyParitySpec.signatureMetrics()

        assertFalse(eyebrow.includeFontPadding)
        assertTrue("活版眉标含 NO.xx 编号须启用 tnum", eyebrow.usesTabularNumerals)
        assertEquals(8.5f, eyebrow.fontSizeSp, 1e-6f)
        assertEquals(11f, eyebrow.lineHeightSp, 1e-6f)
        assertEquals(1.6f, eyebrow.letterSpacingSp, 1e-6f)

        assertFalse(savingBadge.includeFontPadding)
        assertEquals("✓ 已存", PostcardBackTypographyParitySpec.SAVING_BADGE_TEXT)
        assertEquals(0xFF8C5338L, PostcardBackTypographyParitySpec.SAVING_BADGE_TERRACOTTA_INK_ARGB)
        assertEquals(
            "保存微标行高须与活版眉标一致以确保同行垂直居中齐平",
            eyebrow.lineHeightSp,
            savingBadge.lineHeightSp,
            1e-6f,
        )

        assertFalse(date.includeFontPadding)
        assertTrue("日期行须启用 tnum", date.usesTabularNumerals)
        assertEquals(11.5f, date.fontSizeSp, 1e-6f)
        assertEquals(16f, date.lineHeightSp, 1e-6f)

        assertFalse(signature.includeFontPadding)
        assertEquals(13f, signature.fontSizeSp, 1e-6f)
        assertEquals(16f, signature.lineHeightSp, 1e-6f)
        assertEquals(1.0f, signature.letterSpacingSp, 1e-6f)
    }

    @Test
    fun runtimeLayoutVerifiesZeroJumpStoryToggleAndOpticalCenterAlignment() {
        installSyncCoilLoader()
        val storyText = "午后的阳光斜斜落在手账本的棉纸上，咖啡杯边还留着温热的余温。"
        val sampleRecord = MemoryRecord(
            id = "r67-runtime-01",
            photoPath = "",
            timestampMillis = 1_767_225_600_000L,
            note = storyText,
            location = "东京 · 代官山茑屋书店",
            voiceMemoPath = "/tmp/sample.m4a",
            voiceDurationMs = 18_000L,
        )

        var editingState by mutableStateOf(false)

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF1A1714))
                        .padding(horizontal = 24.dp),
                ) {
                    PostcardRackVintageBackCard(
                        record = sampleRecord,
                        exhibitNumber = 1,
                        locationDraft = sampleRecord.location,
                        onLocationChanged = {},
                        storyDraft = sampleRecord.note,
                        isStorySaving = true,
                        onStoryChanged = {},
                        isBackEditing = editingState,
                        onToggleBackEditing = { editingState = !editingState },
                        cassettePhase = CassetteDeckPhase.IDLE_RECORDED,
                        reelAngleDegProvider = { 18f },
                        vuLevelProvider = { 0.14f },
                        elapsedMs = 0L,
                        totalDurationMs = 18_000L,
                        hasVoiceMemo = true,
                        onToggleRecord = {},
                        onTogglePlayPause = {},
                        onReRecordOrDeleteVoice = {},
                        onFlipToFront = {},
                        useInstantDeckSnap = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.75f),
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(320L)
        composeRule.mainClock.advanceTimeByFrame()

        // 1. 验证活版眉标与保存微标垂直中心光学齐平
        val eyebrowBounds = composeRule.onNodeWithText("POST CARD  ·  NO.01", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val savingBounds = composeRule.onNodeWithText(PostcardBackTypographyParitySpec.SAVING_BADGE_TEXT, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val eyebrowCenterY = (eyebrowBounds.top.value + eyebrowBounds.bottom.value) / 2f
        val savingCenterY = (savingBounds.top.value + savingBounds.bottom.value) / 2f
        assertTrue(
            "活版眉标中心($eyebrowCenterY dp)与保存微标中心($savingCenterY dp)须严格光学齐平",
            abs(eyebrowCenterY - savingCenterY) <= 0.5f,
        )

        // 2. 验证右下「— 像诉」落款与左下物理编辑微开关垂直中心光学齐平
        val switchBounds = composeRule.onNodeWithContentDescription("编辑明信片", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val signatureBounds = composeRule.onNodeWithText("— 像诉", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val switchCenterY = (switchBounds.top.value + switchBounds.bottom.value) / 2f
        val signatureCenterY = (signatureBounds.top.value + signatureBounds.bottom.value) / 2f
        assertTrue(
            "左下编辑微开关中心($switchCenterY dp)与右下落款中心($signatureCenterY dp)须严格光学齐平",
            abs(switchCenterY - signatureCenterY) <= 0.5f,
        )

        // 3. 记录只读态正文实渲首行墨迹 Y 坐标，切入编辑态后验证 0px 跳动
        val readonlyBmp = captureDecorBitmap()
        val readonlyInkY = findFirstStoryInkY(readonlyBmp)
        assertTrue("只读态应能定位到正文首行墨迹像素（readonlyInkY=$readonlyInkY）", readonlyInkY > 0)

        editingState = true
        composeRule.mainClock.advanceTimeBy(320L)
        composeRule.mainClock.advanceTimeByFrame()

        val editBmp = captureDecorBitmap()
        val editInkY = findFirstStoryInkY(editBmp)
        assertTrue("编辑态应能定位到正文首行墨迹像素（editInkY=$editInkY）", editInkY > 0)
        assertEquals(
            "只读态(y=$readonlyInkY px)与编辑态(y=$editInkY px)正文首行基线须 0px 跳动",
            readonlyInkY,
            editInkY,
        )
    }

    @Test
    fun sourceContractVerifiesTypographyParityAndEngineeringRedlines() {
        val deckSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")

        val backStart = deckSrc.indexOf("internal fun PostcardRackVintageBackCard(")
        val switchStart = deckSrc.indexOf("private fun PostcardPhysicalEditMicroSwitch(", startIndex = backStart.coerceAtLeast(0))
        assertTrue("须包含 PostcardRackVintageBackCard 与 PostcardPhysicalEditMicroSwitch 定义", backStart > 0 && switchStart > backStart)
        val backBlock = deckSrc.substring(backStart, switchStart)

        // 1. 活版眉标 POST CARD · NO.xx 与保存微标均关闭 includeFontPadding，眉标启用 tnum
        val eyebrowIdx = backBlock.indexOf("text = \"POST CARD  ·  \$serialLine\"")
        assertTrue("应存在活版眉标 POST CARD  ·  \$serialLine", eyebrowIdx > 0)
        val eyebrowEnd = backBlock.indexOf("Spacer(modifier = Modifier.height(8.dp))", startIndex = eyebrowIdx)
        assertTrue("应存在活版眉标行与日期行之间的 8.dp 间距", eyebrowEnd > eyebrowIdx)
        val eyebrowSection = backBlock.substring(eyebrowIdx, eyebrowEnd)
        assertTrue(
            "活版眉标须启用 tnum 与 PlatformTextStyle(includeFontPadding = false)",
            eyebrowSection.contains("PostcardBackTypographyParitySpec.TABULAR_NUMERALS_FEATURE") &&
                eyebrowSection.contains("PlatformTextStyle(includeFontPadding = false)"),
        )
        assertTrue(
            "保存微标须使用 PostcardBackTypographyParitySpec.SAVING_BADGE_TEXT 与微陶土墨色并关闭 includeFontPadding",
            eyebrowSection.contains("PostcardBackTypographyParitySpec.SAVING_BADGE_TEXT") &&
                eyebrowSection.contains("PostcardBackTypographyParitySpec.SAVING_BADGE_TERRACOTTA_INK_ARGB"),
        )

        // 2. 正文只读、编辑与占位符三者统一补齐 PlatformTextStyle(includeFontPadding = false) 并垂直外扩抵消 4.dp
        val storyStart = backBlock.indexOf("// === 中段书写区")
        val bottomPadStart = backBlock.indexOf("// === 底部控件带", startIndex = storyStart.coerceAtLeast(0))
        assertTrue("应存在中段书写区与底部控件带分段", storyStart > 0 && bottomPadStart > storyStart)
        val storyBlock = backBlock.substring(storyStart, bottomPadStart)
        val storyNoFontPaddingCount = Regex("PlatformTextStyle\\(includeFontPadding = false\\)").findAll(storyBlock).count()
        assertEquals(
            "正文编辑态 BasicTextField、占位符 Text 与只读态 Text 三者须全部关闭 includeFontPadding（实际 $storyNoFontPaddingCount 处）",
            3,
            storyNoFontPaddingCount,
        )
        assertTrue(
            "正文编辑态须通过 bleedInsets(top = 4.dp, bottom = 4.dp) 完全抵消 vertical = 4.dp 实现 0px 跳动",
            storyBlock.contains("PostcardBackTypographyParitySpec.STORY_EDIT_VERTICAL_BLEED_DP.dp") &&
                storyBlock.contains(".bleedHorizontal(start = 6.dp, end = 6.dp)") &&
                storyBlock.contains(".padding(horizontal = 6.dp, vertical = 4.dp)"),
        )

        // 3. 右下「— 像诉」落款补齐 lineHeight 与 PlatformTextStyle(includeFontPadding = false)
        val sigIdx = backBlock.indexOf("text = \"— 像诉\"")
        assertTrue("应存在右下「— 像诉」落款", sigIdx > 0)
        val sigBlock = backBlock.substring(sigIdx, (sigIdx + 500).coerceAtMost(backBlock.length))
        assertTrue(
            "右下「— 像诉」落款须补齐 SIGNATURE_LINE_HEIGHT_SP 与 PlatformTextStyle(includeFontPadding = false)",
            sigBlock.contains("PostcardBackTypographyParitySpec.SIGNATURE_LINE_HEIGHT_SP.sp") &&
                sigBlock.contains("PlatformTextStyle(includeFontPadding = false)"),
        )

        // 4. 工程红线守护：零新增 Compose 绘制画布、零禁用转场、全仓 PBR < 1.5 MB
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("PostcardBackAndCassetteDeck.kt 严禁新增 Compose 绘制画布", deckSrc.contains(forbiddenCanvas))
        assertFalse("PostcardBackAndCassetteDeck.kt 严禁使用淡入转场", deckSrc.contains(forbiddenFadeIn))
        assertFalse("PostcardBackAndCassetteDeck.kt 严禁使用淡出转场", deckSrc.contains(forbiddenFadeOut))
        assertFalse("PostcardBackAndCassetteDeck.kt 严禁使用交叉淡变", deckSrc.contains(forbiddenCrossfade))

        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全仓 PBR 总包体 (${totalPbrBytes / 1024} KB) 须严格 < 1.5 MB",
            totalPbrBytes in 1L until 1_500_000L,
        )
    }

    @Test
    fun captureRound67ReadonlySnapshotWhenRequested() {
        val rawDir = System.getProperty(CAPTURE_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue("未指定 -D$CAPTURE_DIR_PROPERTY，跳过 Round 67 只读态截图抓拍", rawDir.isNotEmpty())

        val outDir = File(rawDir).apply { mkdirs() }
        installSyncCoilLoader()
        val fullBmp = renderBackCardBitmap(isBackEditing = false, isStorySaving = false)
        saveBitmap(fullBmp, File(outDir, "03_detail_back_readonly.png"))
    }

    @Test
    fun captureRound67EditSnapshotWhenRequested() {
        val rawDir = System.getProperty(CAPTURE_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue("未指定 -D$CAPTURE_DIR_PROPERTY，跳过 Round 67 编辑态截图抓拍", rawDir.isNotEmpty())

        val outDir = File(rawDir).apply { mkdirs() }
        installSyncCoilLoader()
        val fullBmp = renderBackCardBitmap(isBackEditing = true, isStorySaving = true)
        saveBitmap(fullBmp, File(outDir, "04_detail_back_edit.png"))
    }

    private fun installSyncCoilLoader() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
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

    private fun renderBackCardBitmap(
        isBackEditing: Boolean,
        isStorySaving: Boolean,
    ): Bitmap {
        val sampleRecord = MemoryRecord(
            id = "r67-sample-01",
            photoPath = "",
            timestampMillis = 1_767_225_600_000L,
            note = "午后的阳光斜斜落在手账本的棉纸上，咖啡杯边还留着温热的余温。",
            location = "东京 · 代官山茑屋书店",
            voiceMemoPath = "/tmp/sample.m4a",
            voiceDurationMs = 18_000L,
        )
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF1A1714))
                        .padding(horizontal = 24.dp),
                ) {
                    PostcardRackVintageBackCard(
                        record = sampleRecord,
                        exhibitNumber = 1,
                        locationDraft = sampleRecord.location,
                        onLocationChanged = {},
                        storyDraft = sampleRecord.note,
                        isStorySaving = isStorySaving,
                        onStoryChanged = {},
                        isBackEditing = isBackEditing,
                        onToggleBackEditing = {},
                        cassettePhase = CassetteDeckPhase.IDLE_RECORDED,
                        reelAngleDegProvider = { 18f },
                        vuLevelProvider = { 0.14f },
                        elapsedMs = 0L,
                        totalDurationMs = 18_000L,
                        hasVoiceMemo = true,
                        onToggleRecord = {},
                        onTogglePlayPause = {},
                        onReRecordOrDeleteVoice = {},
                        onFlipToFront = {},
                        useInstantDeckSnap = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.75f),
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(320L)
        composeRule.mainClock.advanceTimeByFrame()
        return captureDecorBitmap()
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

    /**
     * 在明信片中段书写区（避开左侧光标，扫 x = 22%..65%, y = 34%..46%）定位首行手写墨迹（深藏青 #242D42）的起始像素行。
     */
    private fun findFirstStoryInkY(bmp: Bitmap): Int {
        val startX = (bmp.width * 0.22f).toInt()
        val endX = (bmp.width * 0.65f).toInt()
        val startY = (bmp.height * 0.34f).toInt()
        val endY = (bmp.height * 0.46f).toInt()
        for (y in startY until endY) {
            for (x in startX until endX) {
                val pixel = bmp.getPixel(x, y)
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                // 深藏青钢笔墨色 #242D42 与暖米纸 #DAC3A6 存在明显暗度差
                if (r < 110 && g < 115 && b < 130) {
                    return y
                }
            }
        }
        return -1
    }

    private fun saveBitmap(bmp: Bitmap, outFile: File) {
        FileOutputStream(outFile).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    companion object {
        private const val CAPTURE_DIR_PROPERTY = "captureScreenshotsDir"
    }
}
