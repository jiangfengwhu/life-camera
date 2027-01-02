package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.lifecamera.app.R
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.ui.detail.CassetteDeckPhase
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.theme.LifeCameraTheme
import com.lifecamera.app.ui.theme.LifeFonts
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
 * Round 95/100（日韩潮牌排版与视觉专家提案 · 明信片背面与 TP-7 留声卡座光学基线收口）单测套件：
 * 1. 校验 [PostcardBackTp7TypographyContract] 的 `tnum`、`includeFontPadding = false`、字号/字距/行高、
 *    单行省略策略与全部色对 WCAG 2.1 AA 对比度（`>= 4.5:1`）；
 * 2. 静态源码审计断言 `PostcardBackAndCassetteDeck.kt` 全文件所有 `Text(` 节点 100% 启用
 *    `includeFontPadding = false`，`formatTp7Time` 节点 100% 绑定 `tnum`，邮戳与署名锁定单行防折行，
 *    且零新增 Compose 绘制画布、零禁用转场，完整保留 R67/R80/R90 契约；
 * 3. Robolectric Native Graphics 实渲断言 TP-7 录音/播放态（`00:00` → `01:48`）及 `360dp @ 1.35×`
 *    窄屏大字号下信笺抬头/保存态/邮戳/署名零折行、零重叠、零裁切；
 * 4. 在指定 `-DcaptureScreenshotsDir=...` 时通过纯 Android Bitmap/Canvas 生成 2 张 Before/After 实渲对比图。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w360dp-h780dp-420dpi",
    application = Application::class,
)
class Round95PostcardBackAndTp7TypographyParityTest {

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

    private fun readDeckSource(): String {
        val file = File(resolveAppRoot(), "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")
        assertTrue("Expected PostcardBackAndCassetteDeck.kt to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    @Test
    fun contractLocksTabularNumeralsNoFontPaddingEllipsisAndWcagAaContrast() {
        assertEquals("tnum", PostcardBackTp7TypographyContract.TABULAR_NUMERALS_FEATURE)
        assertFalse(PostcardBackTp7TypographyContract.INCLUDE_FONT_PADDING)
        assertEquals(1, PostcardBackTp7TypographyContract.SINGLE_LINE_MAX_LINES)
        assertFalse(PostcardBackTp7TypographyContract.SINGLE_LINE_SOFT_WRAP)
        assertEquals(TextOverflow.Ellipsis, PostcardBackTp7TypographyContract.SINGLE_LINE_OVERFLOW)
        assertEquals(4.5, PostcardBackTp7TypographyContract.MIN_WCAG_AA_CONTRAST_RATIO, 1e-6)

        val sharedMonoStyle = PostcardBackTp7TypographyContract.monoTabularTextStyle()
        assertEquals("tnum", sharedMonoStyle.fontFeatureSettings)
        assertEquals(false, sharedMonoStyle.platformStyle?.paragraphStyle?.includeFontPadding)

        val specs = PostcardBackTp7TypographyContract.allSpecs()
        assertEquals("应覆盖全部 8 组等宽铭牌/时间码/信笺抬头字型规范", 8, specs.size)

        for (spec in specs) {
            assertEquals("规范 ${spec.id} 须绑定 tnum", "tnum", spec.fontFeatureSettings)
            assertFalse("规范 ${spec.id} 须关闭 includeFontPadding", spec.includeFontPadding)
            assertEquals("规范 ${spec.id} 须锁定单行", 1, spec.maxLines)
            assertFalse("规范 ${spec.id} 须关闭 softWrap", spec.softWrap)
            assertEquals("规范 ${spec.id} 须使用省略号溢出策略", TextOverflow.Ellipsis, spec.overflow)
            assertTrue("规范 ${spec.id} 字号须为正值", spec.fontSizeSp > 0f)
            assertTrue("规范 ${spec.id} 行高须 >= 字号", spec.lineHeightSp >= spec.fontSizeSp)
            assertTrue("规范 ${spec.id} 字距须 >= 0", spec.letterSpacingSp >= 0f)

            val contrast = PostcardBackTp7TypographyContract.computeContrastRatio(spec)
            assertTrue(
                "规范 ${spec.id} 对比度须满足 WCAG AA >= 4.5:1（实测 ${"%.2f".format(contrast)}:1）",
                PostcardBackTp7TypographyContract.meetsWcagAa(spec) && contrast >= 4.5,
            )
        }

        // 抬头与保存态行高保持一致以确保同行光学居中
        val eyebrow = PostcardBackTp7TypographyContract.letterEyebrowSpec()
        val saving = PostcardBackTp7TypographyContract.letterSavingSpec()
        assertEquals(eyebrow.lineHeightSp, saving.lineHeightSp, 1e-6f)
        assertTrue(PostcardBackTp7TypographyContract.TP7_OLED_ROW_COLLISION_GAP_DP >= 4f)
        assertTrue(PostcardBackTp7TypographyContract.HEADER_COLLISION_GAP_DP >= 6f)
    }

    @Test
    fun staticSourceAuditVerifies100PercentIncludeFontPaddingTnumAndRedlines() {
        val src = readDeckSource()

        // 1. 工程红线：零新增 Compose 绘制画布、零禁用转场
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("PostcardBackAndCassetteDeck.kt 严禁新增 Compose 绘制画布", src.contains(forbiddenCanvas))
        assertFalse("PostcardBackAndCassetteDeck.kt 严禁使用 fadeIn", src.contains(forbiddenFadeIn))
        assertFalse("PostcardBackAndCassetteDeck.kt 严禁使用 fadeOut", src.contains(forbiddenFadeOut))
        assertFalse("PostcardBackAndCassetteDeck.kt 严禁使用 Crossfade", src.contains(forbiddenCrossfade))

        // 2. 全文件所有 Text( 节点 100% 启用 includeFontPadding = false
        val textCallRegex = Regex("""(?<![A-Za-z0-9_])Text\s*\(""")
        val matches = textCallRegex.findAll(src).toList()
        assertTrue("PostcardBackAndCassetteDeck.kt 应包含至少 20 个 Text( 节点，实测 ${matches.size}", matches.size >= 20)

        val missingFontPadding = mutableListOf<String>()
        val formatTp7TimeMissingTnum = mutableListOf<String>()
        var formatTp7TimeNodeCount = 0

        for (match in matches) {
            val openParenIdx = src.indexOf('(', match.range.first)
            val closeParenIdx = findMatchingCloseParen(src, openParenIdx)
            assertTrue("Text( 括号须成对闭合", closeParenIdx > openParenIdx)
            val callBody = src.substring(openParenIdx, closeParenIdx + 1)
            val lineNumber = src.substring(0, match.range.first).count { it == '\n' } + 1

            val hasIncludeFontPaddingFalse = callBody.contains("includeFontPadding = false") ||
                callBody.contains("PostcardBackTp7TypographyContract.monoTabularTextStyle()")
            if (!hasIncludeFontPaddingFalse) {
                missingFontPadding.add("line $lineNumber: ${callBody.take(72).replace("\n", " ")}")
            }

            if (callBody.contains("formatTp7Time(")) {
                formatTp7TimeNodeCount++
                val hasTnum = callBody.contains("TABULAR_NUMERALS_FEATURE") ||
                    callBody.contains("fontFeatureSettings = \"tnum\"") ||
                    callBody.contains("monoTabularTextStyle()")
                if (!hasTnum) {
                    formatTp7TimeMissingTnum.add("line $lineNumber")
                }
            }
        }

        assertTrue(
            "全文件所有 Text( 节点须 100% 启用 includeFontPadding = false，缺失：$missingFontPadding",
            missingFontPadding.isEmpty(),
        )
        assertTrue("应至少存在 2 处 formatTp7Time 渲染节点，实测 $formatTp7TimeNodeCount", formatTp7TimeNodeCount >= 2)
        assertTrue(
            "所有 formatTp7Time 节点须 100% 绑定 tnum，缺失：$formatTp7TimeMissingTnum",
            formatTp7TimeMissingTnum.isEmpty(),
        )

        // 3. 核验邮戳 "XIANGSU"、postmarkDate.take(6) 与底角 "— 像诉" 均补齐单行防折行
        for (marker in listOf("text = \"XIANGSU\"", "text = postmarkDate.take(6)", "text = \"— 像诉\"")) {
            val idx = src.indexOf(marker)
            assertTrue("应存在节点 $marker", idx > 0)
            val openIdx = src.lastIndexOf("Text(", idx)
            val closeIdx = findMatchingCloseParen(src, src.indexOf('(', openIdx))
            val block = src.substring(openIdx, closeIdx + 1)
            assertTrue(
                "节点 $marker 须补齐 maxLines / softWrap / overflow 单行防折行",
                block.contains("maxLines =") && block.contains("softWrap =") && block.contains("overflow ="),
            )
        }

        // 4. 完整保留 R67/R80/R90 契约
        assertTrue("须保留 R67 零像素文字跳动契约", PostcardBackTypographyParitySpec.hasZeroPixelStoryJump())
        val animateAsStateDelegateRegex = Regex("""by\s+animate(?:Float|Dp|Color|Int|Offset)AsState\s*\(""")
        assertEquals("须保留 R80 零重组契约", 0, animateAsStateDelegateRegex.findAll(src).count())
        assertTrue("须保留 R90 微倒角与压痕契约", src.contains("PostcardBackStockAndReRecordKeySpec.computeZeroOverlapBevelEdges("))
    }

    @Test
    fun tp7DeckRecordingAndPlayingTimecodeZeroWrapZeroOverlapAt360dp135x() {
        var activePhase by mutableStateOf(CassetteDeckPhase.RECORDING)
        var activeElapsedMs by mutableLongStateOf(0L)
        var activeFontScale by mutableStateOf(1.0f)

        composeRule.mainClock.autoAdvance = true
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density,
                    fontScale = activeFontScale,
                ),
            ) {
                LifeCameraTheme {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF1A1714))
                            .padding(horizontal = 24.dp),
                    ) {
                        Tp7EmbeddedVoiceRecorder(
                            phase = activePhase,
                            platterAngleDeg = 24f,
                            vuBars = listOf(0.45f, 0.72f, 0.60f, 0.85f, 0.50f, 0.68f),
                            elapsedMs = activeElapsedMs,
                            totalDurationMs = 108_000L,
                            hasVoiceMemo = true,
                            enableGyroOptics = false,
                            onToggleRecord = {},
                            onTogglePlayPause = {},
                            onStopOrDelete = {},
                            onScrubDeltaMs = {},
                            isReducedMotion = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // 1. 录音态 00:00 -> 01:48：验证零折行、零重叠、等宽时间码宽度稳定、光学垂直对齐
        val recLabel0 = composeRule.onNodeWithText("REC", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val time0 = composeRule.onNodeWithText("00:00", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val time0Width = time0.right.value - time0.left.value
        assertTrue("REC 与 00:00 不得重叠", recLabel0.right.value <= time0.left.value + 0.5f)

        composeRule.runOnUiThread { activeElapsedMs = 108_000L }
        composeRule.waitForIdle()

        val recLabel1 = composeRule.onNodeWithText("REC", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val time1 = composeRule.onNodeWithText("01:48", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val time1Width = time1.right.value - time1.left.value
        assertTrue("REC 与 01:48 不得重叠", recLabel1.right.value <= time1.left.value + 0.5f)
        assertTrue(
            "tnum 启用后 00:00 ($time0Width dp) 与 01:48 ($time1Width dp) 宽度应高度稳定",
            abs(time0Width - time1Width) <= 1.5f,
        )

        // 2. 播放态 01:48 @ 360dp + 1.35× 大字号：零折行、零重叠、零垂直偏心
        composeRule.runOnUiThread {
            activePhase = CassetteDeckPhase.PLAYING
            activeFontScale = 1.35f
        }
        composeRule.waitForIdle()

        val playLabel = composeRule.onNodeWithText("PLAY", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val playTime = composeRule.onNodeWithText("01:48", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val playLabelHeight = playLabel.bottom.value - playLabel.top.value
        val playTimeHeight = playTime.bottom.value - playTime.top.value
        val playLabelCenterY = (playLabel.top.value + playLabel.bottom.value) * 0.5f
        val playTimeCenterY = (playTime.top.value + playTime.bottom.value) * 0.5f

        assertTrue("360dp@1.35× 下 PLAY 须单行零折行（实测高度 $playLabelHeight dp）", playLabelHeight <= 20f)
        assertTrue("360dp@1.35× 下 01:48 须单行零折行（实测高度 $playTimeHeight dp）", playTimeHeight <= 24f)
        assertTrue(
            "360dp@1.35× 下 PLAY(${playLabel.right.value}) 与 01:48(${playTime.left.value}) 须零重叠",
            playLabel.right.value <= playTime.left.value + 0.5f,
        )
        assertTrue(
            "360dp@1.35× 下 PLAY($playLabelCenterY) 与 01:48($playTimeCenterY) 须光学共轴",
            abs(playLabelCenterY - playTimeCenterY) <= 1.5f,
        )
    }

    @Test
    fun letterHeaderAndPostmarkStampZeroWrapZeroOverlapAt360dp135x() {
        installSyncCoilLoader()
        val sampleRecord = sampleMemoryRecord()
        var cardMode by mutableIntStateOf(0)

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density,
                    fontScale = 1.35f,
                ),
            ) {
                LifeCameraTheme {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF1A1714))
                            .padding(horizontal = 16.dp),
                    ) {
                        if (cardMode == 0) {
                            FomzLetterBackCard(
                                record = sampleRecord,
                                cardStyle = FomzCardStyle.POSTCARD,
                                storyDraft = sampleRecord.note,
                                isStorySaving = true,
                                onStoryChanged = {},
                                cassettePhase = CassetteDeckPhase.PLAYING,
                                reelAngleDeg = 32f,
                                platterAngularVelocity = 120f,
                                vuBars = listOf(0.4f, 0.7f, 0.55f, 0.8f, 0.45f, 0.65f, 0.5f, 0.75f),
                                elapsedMs = 108_000L,
                                totalDurationMs = 108_000L,
                                hasVoiceMemo = true,
                                onToggleRecord = {},
                                onTogglePlayPause = {},
                                onReRecordOrDeleteVoice = {},
                                onScrubPlaybackDeltaMs = {},
                                renderTier = CraftRenderTier.THERMAL_GUARD,
                                onFlipToFront = {},
                                onCycleCardStyle = {},
                                onOpenJournalDoodle = {},
                            )
                        } else {
                            PostcardRackVintageBackCard(
                                record = sampleRecord,
                                exhibitNumber = 9,
                                locationDraft = sampleRecord.location,
                                onLocationChanged = {},
                                storyDraft = sampleRecord.note,
                                isStorySaving = true,
                                onStoryChanged = {},
                                isBackEditing = false,
                                onToggleBackEditing = {},
                                cassettePhase = CassetteDeckPhase.IDLE_RECORDED,
                                reelAngleDegProvider = { 32f },
                                vuLevelProvider = { 0.45f },
                                elapsedMs = 108_000L,
                                totalDurationMs = 108_000L,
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
            }
        }
        composeRule.mainClock.advanceTimeBy(180L)
        composeRule.mainClock.advanceTimeByFrame()

        // 1. 信笺抬头 XIANGSU · LETTER 与 已保存 光学中线齐平、零折行、零重叠
        val eyebrow = composeRule.onNodeWithText("XIANGSU · LETTER", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val saved = composeRule.onNodeWithText("已保存", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val eyebrowHeight = eyebrow.bottom.value - eyebrow.top.value
        val savedHeight = saved.bottom.value - saved.top.value
        val eyebrowCenterY = (eyebrow.top.value + eyebrow.bottom.value) * 0.5f
        val savedCenterY = (saved.top.value + saved.bottom.value) * 0.5f

        assertTrue("360dp@1.35× 下 XIANGSU · LETTER 须单行零折行（高度 $eyebrowHeight dp）", eyebrowHeight <= 24f)
        assertTrue("360dp@1.35× 下 已保存 须单行零折行（高度 $savedHeight dp）", savedHeight <= 24f)
        assertTrue(
            "360dp@1.35× 下 XIANGSU · LETTER(${eyebrow.right.value}) 与 已保存(${saved.left.value}) 须零重叠",
            eyebrow.right.value <= saved.left.value + 0.5f,
        )
        assertTrue(
            "360dp@1.35× 下 XIANGSU · LETTER 与 已保存 须处于同一光学中线",
            abs(eyebrowCenterY - savedCenterY) <= 1.0f,
        )

        // 迷你留声胶囊文案与 TP-7 铭牌零重叠、零折行
        val capsuleText = composeRule.onNodeWithText("播放中 · 01:48", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val tp7Badge = composeRule.onNodeWithText("TP-7", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("迷你胶囊播放文案须单行零折行", (capsuleText.bottom.value - capsuleText.top.value) <= 26f)
        assertTrue("TP-7 铭牌须单行零折行", (tp7Badge.bottom.value - tp7Badge.top.value) <= 22f)
        assertTrue("迷你胶囊文案与 TP-7 铭牌须零重叠", capsuleText.right.value <= tp7Badge.left.value + 0.5f)

        // 2. 切换至复古明信片背面：验证邮戳 XIANGSU、日期与底角 "— 像诉" 360dp@1.35× 零折行、零重叠
        cardMode = 1
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(180L)
        composeRule.mainClock.advanceTimeByFrame()

        val stampBrand = composeRule.onNodeWithText("XIANGSU", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val expectedPostmarkDate = PostcardRackContract.formatPostmarkDate(sampleRecord.timestampMillis).take(6)
        val stampDate = composeRule.onNodeWithText(expectedPostmarkDate, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val signature = composeRule.onNodeWithText("— 像诉", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val editSwitch = composeRule.onNodeWithContentDescription("编辑明信片", useUnmergedTree = true).getUnclippedBoundsInRoot()

        assertTrue("邮戳 XIANGSU 须单行零折行", (stampBrand.bottom.value - stampBrand.top.value) <= 16f)
        assertTrue("邮戳日期须单行零折行", (stampDate.bottom.value - stampDate.top.value) <= 16f)
        assertTrue("邮戳品牌与日期须垂直不重叠", stampBrand.bottom.value <= stampDate.top.value + 1.0f)
        assertTrue("底角署名 — 像诉 须单行零折行", (signature.bottom.value - signature.top.value) <= 28f)
        assertTrue("编辑微开关与底角署名须零重叠", editSwitch.right.value <= signature.left.value + 0.5f)
    }

    @Test
    fun captureRound95BeforeAfterComparisonScreenshots() {
        val captureDirRaw = System.getProperty(CAPTURE_SCREENSHOTS_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue(
            "未指定 -D$CAPTURE_SCREENSHOTS_DIR_PROPERTY，跳过 Round 95 Before/After 实渲对比图抓拍",
            captureDirRaw.isNotEmpty(),
        )
        val outDir = File(captureDirRaw).apply { mkdirs() }
        installSyncCoilLoader()
        val sampleRecord = sampleMemoryRecord()

        var scene by mutableIntStateOf(0)

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            val fontScale = if (scene >= 2) 1.35f else 1.25f
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density,
                    fontScale = fontScale,
                ),
            ) {
                LifeCameraTheme {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF1A1714))
                            .padding(horizontal = 16.dp),
                    ) {
                        when (scene) {
                            0 -> LegacyTp7OledBeforePreview(
                                elapsedMs = 108_000L,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            1 -> Tp7EmbeddedVoiceRecorder(
                                phase = CassetteDeckPhase.PLAYING,
                                platterAngleDeg = 28f,
                                vuBars = listOf(0.45f, 0.78f, 0.62f, 0.88f, 0.54f, 0.72f, 0.66f, 0.80f),
                                elapsedMs = 108_000L,
                                totalDurationMs = 108_000L,
                                hasVoiceMemo = true,
                                enableGyroOptics = false,
                                onToggleRecord = {},
                                onTogglePlayPause = {},
                                onStopOrDelete = {},
                                onScrubDeltaMs = {},
                                isReducedMotion = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            2 -> LegacyLetterAndPostmarkBeforePreview(
                                record = sampleRecord,
                            )
                            3 -> FomzLetterBackCard(
                                record = sampleRecord,
                                cardStyle = FomzCardStyle.POSTCARD,
                                storyDraft = sampleRecord.note,
                                isStorySaving = true,
                                onStoryChanged = {},
                                cassettePhase = CassetteDeckPhase.PLAYING,
                                reelAngleDeg = 32f,
                                platterAngularVelocity = 120f,
                                vuBars = listOf(0.4f, 0.7f, 0.55f, 0.8f, 0.45f, 0.65f, 0.5f, 0.75f),
                                elapsedMs = 108_000L,
                                totalDurationMs = 108_000L,
                                hasVoiceMemo = true,
                                onToggleRecord = {},
                                onTogglePlayPause = {},
                                onReRecordOrDeleteVoice = {},
                                onScrubPlaybackDeltaMs = {},
                                renderTier = CraftRenderTier.THERMAL_GUARD,
                                onFlipToFront = {},
                                onCycleCardStyle = {},
                                onOpenJournalDoodle = {},
                            )
                            else -> PostcardRackVintageBackCard(
                                record = sampleRecord,
                                exhibitNumber = 9,
                                locationDraft = sampleRecord.location,
                                onLocationChanged = {},
                                storyDraft = sampleRecord.note,
                                isStorySaving = true,
                                onStoryChanged = {},
                                isBackEditing = false,
                                onToggleBackEditing = {},
                                cassettePhase = CassetteDeckPhase.IDLE_RECORDED,
                                reelAngleDegProvider = { 32f },
                                vuLevelProvider = { 0.45f },
                                elapsedMs = 108_000L,
                                totalDurationMs = 108_000L,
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
            }
        }

        // 1. r95_compare_01_tp7_deck_timecode_and_status.png
        scene = 0
        val tp7Before = captureCurrentDecorView()

        scene = 1
        val tp7After = captureCurrentDecorView()

        val tp7Compare = composeTp7ComparisonBitmap(
            beforeFull = tp7Before,
            afterFull = tp7After,
        )
        try {
            FileOutputStream(File(outDir, "r95_compare_01_tp7_deck_timecode_and_status.png")).use { stream ->
                tp7Compare.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
        } finally {
            tp7Before.recycle()
            tp7After.recycle()
            tp7Compare.recycle()
        }

        // 2. r95_compare_02_letter_header_and_stamp_360dp_135x.png
        scene = 2
        val letterBefore = captureCurrentDecorView()

        scene = 3
        val letterAfter = captureCurrentDecorView()

        scene = 4
        val vintageAfter = captureCurrentDecorView()

        val letterCompare = composeLetterAndStampComparisonBitmap(
            letterBeforeFull = letterBefore,
            letterAfterFull = letterAfter,
            vintageAfterFull = vintageAfter,
        )
        try {
            FileOutputStream(File(outDir, "r95_compare_02_letter_header_and_stamp_360dp_135x.png")).use { stream ->
                letterCompare.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
        } finally {
            letterBefore.recycle()
            letterAfter.recycle()
            vintageAfter.recycle()
            letterCompare.recycle()
        }
    }

    @Composable
    private fun LegacyTp7OledBeforePreview(
        elapsedMs: Long,
        modifier: Modifier = Modifier,
    ) {
        BoxWithConstraints(
            modifier = modifier.aspectRatio(PbrAssetLayoutSpec.TP7_ASPECT_RATIO),
        ) {
            val chassisW = maxWidth
            val chassisH = maxHeight
            Image(
                painter = painterResource(id = R.drawable.pbr_tp7_chassis),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
            val platterDiameter = chassisH * PbrAssetLayoutSpec.TP7_PLATTER_DIAMETER_HEIGHT_FRAC
            val platterLeft = chassisW * PbrAssetLayoutSpec.TP7_PLATTER_CENTER_X - platterDiameter * 0.5f
            val platterTop = chassisH * PbrAssetLayoutSpec.TP7_PLATTER_CENTER_Y - platterDiameter * 0.5f
            Image(
                painter = painterResource(id = R.drawable.pbr_tp7_platter),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = platterLeft, y = platterTop)
                    .size(platterDiameter),
            )
            val oledRect = PbrAssetLayoutSpec.TP7_OLED_WINDOW
            Column(
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = chassisW * oledRect.left, y = chassisH * oledRect.top)
                    .size(
                        width = chassisW * oledRect.widthFraction,
                        height = chassisH * oledRect.heightFraction,
                    )
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF2E9E66)),
                        )
                        Text(
                            text = "PLAY",
                            color = Color(0xFF5A5147),
                            fontSize = 8.sp,
                            fontFamily = LifeFonts.TechMono,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    val totalSec = (elapsedMs / 1000L).toInt()
                    Text(
                        text = "%02d:%02d".format(totalSec / 60, totalSec % 60),
                        color = Color(0xFF2B2620),
                        fontSize = 10.sp,
                        fontFamily = LifeFonts.TechMono,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    val levels = listOf(0.45f, 0.78f, 0.62f, 0.88f, 0.54f, 0.72f, 0.66f, 0.80f, 0.48f, 0.70f, 0.56f, 0.64f)
                    levels.forEach { lvl ->
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .fillMaxHeight(lvl)
                                    .clip(RoundedCornerShape(1.dp))
                                    .background(Color(0xFF3E3830)),
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun LegacyLetterAndPostmarkBeforePreview(
        record: MemoryRecord,
    ) {
        val cardShape = RoundedCornerShape(10.dp)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.88f)
                    .aspectRatio(0.78f)
                    .clip(cardShape)
                    .background(FomzCardStyle.POSTCARD.backPaperColor),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.pbr_fomz_paper_surface),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "XIANGSU · LETTER",
                            color = FomzLetterDetailContract.IMPRINT_GRAY.copy(alpha = 0.78f),
                            fontSize = 9.5.sp,
                            fontFamily = LifeFonts.TechMono,
                            letterSpacing = 0.12.em,
                        )
                        Text(
                            text = "已保存",
                            color = FomzLetterDetailContract.GOLD_ACCENT_DEEP,
                            fontSize = 10.sp,
                            fontFamily = LifeFonts.TechMono,
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = record.note,
                        color = FomzLetterDetailContract.LETTER_INK,
                        fontSize = 15.sp,
                        fontFamily = LifeFonts.DisplaySerif,
                        lineHeight = 26.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFFEDE5D8))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = "播放中 · 01:48",
                            color = Color(0xFF453F37),
                            fontSize = 11.sp,
                            fontFamily = LifeFonts.TechMono,
                            fontWeight = FontWeight.Medium,
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFFE4DACB).copy(alpha = 0.72f))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = "TP-7",
                                color = Color(0xFF5A5247),
                                fontSize = 9.5.sp,
                                fontFamily = LifeFonts.TechMono,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Spacer(modifier = Modifier.width(120.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = FomzLetterDetailContract.formatLetterDate(record.timestampMillis),
                                color = FomzLetterDetailContract.IMPRINT_GRAY,
                                fontSize = 9.5.sp,
                                fontFamily = LifeFonts.TechMono,
                                letterSpacing = 0.06.em,
                            )
                            Text(
                                text = FomzLetterDetailContract.formatLetterFilm(FomzCardStyle.POSTCARD),
                                color = FomzLetterDetailContract.IMPRINT_GRAY,
                                fontSize = 9.5.sp,
                                fontFamily = LifeFonts.TechMono,
                                letterSpacing = 0.06.em,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun composeTp7ComparisonBitmap(
        beforeFull: Bitmap,
        afterFull: Bitmap,
    ): Bitmap {
        val fullW = beforeFull.width
        val fullH = beforeFull.height

        // 裁切居中 TP-7 整机区域
        val deckCropTop = (fullH * 0.36f).toInt().coerceAtLeast(0)
        val deckCropH = (fullH * 0.28f).toInt().coerceAtMost(fullH - deckCropTop)
        val deckSrc = Rect(0, deckCropTop, fullW, deckCropTop + deckCropH)

        // 裁切右上 OLED 状态灯 + PLAY + 时间码放大区
        val oledLeft = (fullW * 0.45f).toInt()
        val oledRight = (fullW * 0.94f).toInt()
        val oledTop = (fullH * 0.39f).toInt()
        val oledBottom = (fullH * 0.51f).toInt()
        val oledSrc = Rect(oledLeft, oledTop, oledRight, oledBottom)

        return buildSideBySideComparison(
            beforeFull = beforeFull,
            afterFull = afterFull,
            topSrc = deckSrc,
            zoomSrc = oledSrc,
            headerTitle = "Round 95 · TP-7 Deck OLED Status + Timecode (tnum + Optical Axis)",
            beforeLabel = "BEFORE · No tnum / Default FontPadding / Unconstrained Row",
            afterLabel = "AFTER · tnum + includeFontPadding=false + Anti-Collision Row",
            zoomBeforeLabel = "BEFORE · OLED Status Dot + PLAY + 01:48 Zoom",
            zoomAfterLabel = "AFTER · OLED Status Dot + PLAY + 01:48 Zoom (Coaxial)",
        )
    }

    private fun composeLetterAndStampComparisonBitmap(
        letterBeforeFull: Bitmap,
        letterAfterFull: Bitmap,
        vintageAfterFull: Bitmap,
    ): Bitmap {
        val fullW = letterBeforeFull.width
        val fullH = letterBeforeFull.height

        val cardTop = (fullH * 0.20f).toInt().coerceAtLeast(0)
        val cardBottom = (fullH * 0.80f).toInt().coerceAtMost(fullH)
        val cardSrc = Rect(0, cardTop, fullW, cardBottom)

        val headerTop = (fullH * 0.22f).toInt().coerceAtLeast(0)
        val headerBottom = (fullH * 0.34f).toInt().coerceAtMost(fullH)
        val headerSrc = Rect((fullW * 0.08f).toInt(), headerTop, (fullW * 0.92f).toInt(), headerBottom)

        val stampAndSigTop = (fullH * 0.20f).toInt().coerceAtLeast(0)
        val stampAndSigBottom = (fullH * 0.80f).toInt().coerceAtMost(fullH)
        val vintageSrc = Rect(0, stampAndSigTop, fullW, stampAndSigBottom)

        val panelW = 560
        val topPanelH = (cardSrc.height() * (panelW.toFloat() / cardSrc.width().coerceAtLeast(1))).toInt().coerceAtLeast(120)
        val zoomPanelH = (headerSrc.height() * (panelW.toFloat() / headerSrc.width().coerceAtLeast(1))).toInt().coerceAtLeast(100)
        val vintagePanelH = (vintageSrc.height() * (panelW.toFloat() / vintageSrc.width().coerceAtLeast(1))).toInt().coerceAtLeast(120)

        val pad = 28
        val headerH = 68
        val subLabelH = 38
        val outW = pad * 3 + panelW * 2
        val outH = headerH + subLabelH + topPanelH + pad + subLabelH + zoomPanelH + pad + subLabelH + vintagePanelH + pad

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(out)
        canvas.drawColor(AndroidColor.rgb(245, 239, 228))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(42, 34, 27)
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(88, 74, 61)
            textSize = 17f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(212, 200, 184)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        canvas.drawText("Round 95 · Letter Header, Imprint & Postmark/Signature @ 360dp + 1.35x", pad.toFloat(), 44f, titlePaint)

        val leftX = pad
        val rightX = pad * 2 + panelW

        // Row 1: Letter Back Card Before vs After
        val row1LabelY = headerH + 24f
        val row1Top = headerH + subLabelH
        canvas.drawText("BEFORE · Low Contrast + Wrapped DATE/FILM", leftX.toFloat(), row1LabelY, labelPaint)
        canvas.drawText("AFTER · WCAG AA + tnum + Single-Line Anti-Collision", rightX.toFloat(), row1LabelY, labelPaint)

        val beforeTopDst = RectF(leftX.toFloat(), row1Top.toFloat(), (leftX + panelW).toFloat(), (row1Top + topPanelH).toFloat())
        val afterTopDst = RectF(rightX.toFloat(), row1Top.toFloat(), (rightX + panelW).toFloat(), (row1Top + topPanelH).toFloat())
        canvas.drawBitmap(letterBeforeFull, cardSrc, beforeTopDst, bitmapPaint)
        canvas.drawBitmap(letterAfterFull, cardSrc, afterTopDst, bitmapPaint)
        canvas.drawRect(beforeTopDst, borderPaint)
        canvas.drawRect(afterTopDst, borderPaint)

        // Row 2: Header Row Zoom Before vs After
        val row2LabelY = row1Top + topPanelH + pad + 24f
        val row2Top = row1Top + topPanelH + pad + subLabelH
        canvas.drawText("BEFORE · Header Row Zoom (360dp @ 1.35x)", leftX.toFloat(), row2LabelY, labelPaint)
        canvas.drawText("AFTER · Header Row Zoom (Optical Midline + WCAG AA)", rightX.toFloat(), row2LabelY, labelPaint)

        val beforeZoomDst = RectF(leftX.toFloat(), row2Top.toFloat(), (leftX + panelW).toFloat(), (row2Top + zoomPanelH).toFloat())
        val afterZoomDst = RectF(rightX.toFloat(), row2Top.toFloat(), (rightX + panelW).toFloat(), (row2Top + zoomPanelH).toFloat())
        canvas.drawBitmap(letterBeforeFull, headerSrc, beforeZoomDst, bitmapPaint)
        canvas.drawBitmap(letterAfterFull, headerSrc, afterZoomDst, bitmapPaint)
        canvas.drawRect(beforeZoomDst, borderPaint)
        canvas.drawRect(afterZoomDst, borderPaint)

        // Row 3: Vintage Postcard Postmark & Signature @ 360dp 1.35x (Full + Stamp/Signature Zoom)
        val row3LabelY = row2Top + zoomPanelH + pad + 24f
        val row3Top = row2Top + zoomPanelH + pad + subLabelH
        canvas.drawText("AFTER · Vintage Back @ 360dp 1.35x (Postmark + Signature)", leftX.toFloat(), row3LabelY, labelPaint)
        canvas.drawText("AFTER · Postmark XIANGSU & Signature Single-Line Zoom", rightX.toFloat(), row3LabelY, labelPaint)

        val vintageFullDst = RectF(leftX.toFloat(), row3Top.toFloat(), (leftX + panelW).toFloat(), (row3Top + vintagePanelH).toFloat())
        canvas.drawBitmap(vintageAfterFull, vintageSrc, vintageFullDst, bitmapPaint)
        canvas.drawRect(vintageFullDst, borderPaint)

        // Split right panel into top half (postmark zoom) and bottom half (signature zoom)
        val halfGap = 16
        val halfH = (vintagePanelH - halfGap) / 2
        val postmarkZoomSrc = Rect((fullW * 0.50f).toInt(), (fullH * 0.21f).toInt(), (fullW * 0.96f).toInt(), (fullH * 0.36f).toInt())
        val sigZoomSrc = Rect((fullW * 0.06f).toInt(), (fullH * 0.58f).toInt(), (fullW * 0.94f).toInt(), (fullH * 0.72f).toInt())

        val postmarkDst = RectF(rightX.toFloat(), row3Top.toFloat(), (rightX + panelW).toFloat(), (row3Top + halfH).toFloat())
        val sigDst = RectF(rightX.toFloat(), (row3Top + halfH + halfGap).toFloat(), (rightX + panelW).toFloat(), (row3Top + vintagePanelH).toFloat())
        canvas.drawBitmap(vintageAfterFull, postmarkZoomSrc, postmarkDst, bitmapPaint)
        canvas.drawBitmap(vintageAfterFull, sigZoomSrc, sigDst, bitmapPaint)
        canvas.drawRect(postmarkDst, borderPaint)
        canvas.drawRect(sigDst, borderPaint)

        return out
    }

    private fun buildSideBySideComparison(
        beforeFull: Bitmap,
        afterFull: Bitmap,
        topSrc: Rect,
        zoomSrc: Rect,
        headerTitle: String,
        beforeLabel: String,
        afterLabel: String,
        zoomBeforeLabel: String,
        zoomAfterLabel: String,
    ): Bitmap {
        val panelW = 560
        val topPanelH = (topSrc.height() * (panelW.toFloat() / topSrc.width().coerceAtLeast(1))).toInt().coerceAtLeast(120)
        val zoomPanelH = (zoomSrc.height() * (panelW.toFloat() / zoomSrc.width().coerceAtLeast(1))).toInt().coerceAtLeast(100)

        val pad = 28
        val headerH = 68
        val subLabelH = 38
        val outW = pad * 3 + panelW * 2
        val outH = headerH + subLabelH + topPanelH + pad + subLabelH + zoomPanelH + pad

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(out)
        canvas.drawColor(AndroidColor.rgb(245, 239, 228))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(42, 34, 27)
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(88, 74, 61)
            textSize = 17f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.rgb(212, 200, 184)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        canvas.drawText(headerTitle, pad.toFloat(), 44f, titlePaint)

        val leftX = pad
        val rightX = pad * 2 + panelW

        val row1LabelY = headerH + 24f
        val row1Top = headerH + subLabelH
        canvas.drawText(beforeLabel, leftX.toFloat(), row1LabelY, labelPaint)
        canvas.drawText(afterLabel, rightX.toFloat(), row1LabelY, labelPaint)

        val beforeTopDst = RectF(leftX.toFloat(), row1Top.toFloat(), (leftX + panelW).toFloat(), (row1Top + topPanelH).toFloat())
        val afterTopDst = RectF(rightX.toFloat(), row1Top.toFloat(), (rightX + panelW).toFloat(), (row1Top + topPanelH).toFloat())
        canvas.drawBitmap(beforeFull, topSrc, beforeTopDst, bitmapPaint)
        canvas.drawBitmap(afterFull, topSrc, afterTopDst, bitmapPaint)
        canvas.drawRect(beforeTopDst, borderPaint)
        canvas.drawRect(afterTopDst, borderPaint)

        val row2LabelY = row1Top + topPanelH + pad + 24f
        val row2Top = row1Top + topPanelH + pad + subLabelH
        canvas.drawText(zoomBeforeLabel, leftX.toFloat(), row2LabelY, labelPaint)
        canvas.drawText(zoomAfterLabel, rightX.toFloat(), row2LabelY, labelPaint)

        val beforeZoomDst = RectF(leftX.toFloat(), row2Top.toFloat(), (leftX + panelW).toFloat(), (row2Top + zoomPanelH).toFloat())
        val afterZoomDst = RectF(rightX.toFloat(), row2Top.toFloat(), (rightX + panelW).toFloat(), (row2Top + zoomPanelH).toFloat())
        canvas.drawBitmap(beforeFull, zoomSrc, beforeZoomDst, bitmapPaint)
        canvas.drawBitmap(afterFull, zoomSrc, afterZoomDst, bitmapPaint)
        canvas.drawRect(beforeZoomDst, borderPaint)
        canvas.drawRect(afterZoomDst, borderPaint)

        return out
    }

    private fun captureCurrentDecorView(): Bitmap {
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(180L)
        composeRule.mainClock.advanceTimeByFrame()
        val androidRule = composeRule as? AndroidComposeTestRule<*, *>
        assertNotNull("应可获取 Activity 根视图用于抓拍", androidRule)
        val decorView = androidRule!!.activity.window.decorView
        val w = decorView.width.coerceAtLeast(1)
        val h = decorView.height.coerceAtLeast(1)
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
            decorView.draw(AndroidCanvas(bmp))
        }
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

    private fun sampleMemoryRecord(): MemoryRecord = MemoryRecord(
        id = "r95-sample-01",
        photoPath = "",
        timestampMillis = 1_767_225_600_000L,
        note = "午后的阳光斜斜落在手账本的棉纸上，留声机缓缓转动，记下这一刻温柔的回声。",
        location = "东京 · 代官山茑屋书店",
        voiceMemoPath = "/tmp/r95_sample.m4a",
        voiceDurationMs = 108_000L,
    )

    private fun findMatchingCloseParen(source: String, openParenIndex: Int): Int {
        var depth = 0
        var inString = false
        var escaped = false
        var i = openParenIndex
        while (i < source.length) {
            val ch = source[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) return i
                    }
                }
            }
            i++
        }
        return -1
    }

    companion object {
        const val CAPTURE_SCREENSHOTS_DIR_PROPERTY: String = "captureScreenshotsDir"
    }
}
