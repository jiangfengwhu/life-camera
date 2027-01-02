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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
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
import org.junit.Assert.assertNull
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

/**
 * Round 69（明信片背面 46dp 极简磁带烟熏亚克力观察窗一触即录/放 + 60 秒录音末段 5 秒硬件余量倒计与每秒轻 TICK）单测：
 * 1. 纯 Kotlin 契约测试：验证 `0ms`, `54_999ms` 常规正计时与 `55_000ms..60_000ms` 暖朱红 `-00:05 → -00:01` 倒计及秒级 `TICK` 去重序列；
 * 2. Robolectric + `createComposeRule()` 交互与渲染测试：验证点击观察窗 4 态回调、外围铝合金机身防误翻不误触、末段 5 秒 `-00:05` 单行零截断；
 * 3. 源码静态契约断言：零新增 Compose `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、全仓 PBR `< 1.5 MB`；
 * 4. 受 `-DcaptureScreenshotsDir` 门控的实渲对比截图抓拍（覆盖常规录音态与末段 5 秒倒计态）。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round69CassetteWindowTapAndCountdownTest {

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
    fun countdownSpecFormatsRegularAndFinalFiveSecondsWithDeduplicatedTickSequence() {
        assertEquals(60_000L, CassetteRecordingCountdownSpec.MAX_RECORDING_DURATION_MS)
        assertEquals(55_000L, CassetteRecordingCountdownSpec.COUNTDOWN_THRESHOLD_MS)
        assertEquals(5, CassetteRecordingCountdownSpec.COUNTDOWN_WINDOW_SECONDS)

        // 1. 常规录音正计时（0ms、54_999ms）：保持 MM:SS 与常规录音色，非倒计态
        val atZero = formatCassetteTimerDisplay(
            isRecording = true,
            isPlaying = false,
            hasVoiceMemo = false,
            elapsedMs = 0L,
        )
        assertEquals("00:00", atZero.text)
        assertFalse(atZero.isCountdownWarning)
        assertNull(atZero.remainingCountdownSec)
        assertEquals(CassetteRecordingCountdownSpec.NORMAL_RECORDING_TEXT_ARGB, atZero.textColorArgb)

        val beforeThreshold = formatCassetteTimerDisplay(
            isRecording = true,
            isPlaying = false,
            hasVoiceMemo = false,
            elapsedMs = 54_999L,
        )
        assertEquals("00:54", beforeThreshold.text)
        assertFalse(beforeThreshold.isCountdownWarning)
        assertNull(beforeThreshold.remainingCountdownSec)
        assertEquals(CassetteRecordingCountdownSpec.NORMAL_RECORDING_TEXT_ARGB, beforeThreshold.textColorArgb)

        // 2. 末段 5 秒（55_000ms..60_000ms）：无缝切换为暖朱红 -00:05 → -00:01
        val expectedCountdownCases = listOf(
            Triple(55_000L, "-00:05", 5),
            Triple(56_200L, "-00:04", 4),
            Triple(57_000L, "-00:03", 3),
            Triple(58_999L, "-00:02", 2),
            Triple(59_100L, "-00:01", 1),
            Triple(60_000L, "-00:01", 1),
        )
        for ((elapsedMs, expectedText, expectedSec) in expectedCountdownCases) {
            val state = formatCassetteTimerDisplay(
                isRecording = true,
                isPlaying = false,
                hasVoiceMemo = false,
                elapsedMs = elapsedMs,
            )
            assertEquals("elapsedMs=$elapsedMs 倒计格式不匹配", expectedText, state.text)
            assertTrue("elapsedMs=$elapsedMs 须激活暖朱红倒计预警标志", state.isCountdownWarning)
            assertEquals("elapsedMs=$elapsedMs 剩余整秒不匹配", expectedSec, state.remainingCountdownSec)
            assertEquals(
                "elapsedMs=$elapsedMs 须切换为硬件暖朱红配色",
                CassetteRecordingCountdownSpec.COUNTDOWN_WARNING_TEXT_ARGB,
                state.textColorArgb,
            )
        }

        // 3. 秒级 HapticCue.TICK 严格去重序列验证（跨越 5→4→3→2→1 仅震 5 次）
        val timelineMs = listOf(
            0L,
            54_999L,
            55_000L,
            55_320L,
            55_999L,
            56_000L,
            56_200L,
            57_000L,
            57_800L,
            58_000L,
            58_999L,
            59_000L,
            59_100L,
            59_999L,
            60_000L,
        )
        var lastTickedSec: Int? = null
        val triggeredSeconds = mutableListOf<Int>()
        for (ms in timelineMs) {
            val display = formatCassetteTimerDisplay(
                isRecording = true,
                isPlaying = false,
                hasVoiceMemo = false,
                elapsedMs = ms,
            )
            if (
                CassetteRecordingCountdownSpec.shouldTriggerCountdownTick(
                    isRecording = true,
                    remainingCountdownSec = display.remainingCountdownSec,
                    lastTickedRemainingSec = lastTickedSec,
                )
            ) {
                val sec = display.remainingCountdownSec!!
                lastTickedSec = sec
                triggeredSeconds.add(sec)
            }
        }
        assertEquals("末段 5 秒每跨越 1 整秒应严格去重触发 5→4→3→2→1 共 5 次 TICK", listOf(5, 4, 3, 2, 1), triggeredSeconds)
        assertFalse(
            "非录音态严禁触发倒计 TICK",
            CassetteRecordingCountdownSpec.shouldTriggerCountdownTick(
                isRecording = false,
                remainingCountdownSec = 3,
                lastTickedRemainingSec = null,
            ),
        )

        // 4. 播放态与空闲态 100% 保持既有行为不变（即使播放到 56_000ms 也不进入倒计）
        val playingAt56s = formatCassetteTimerDisplay(
            isRecording = false,
            isPlaying = true,
            hasVoiceMemo = true,
            elapsedMs = 56_000L,
            totalDurationMs = 59_000L,
        )
        assertEquals("00:56", playingAt56s.text)
        assertFalse(playingAt56s.isCountdownWarning)
        assertNull(playingAt56s.remainingCountdownSec)
        assertEquals(CassetteRecordingCountdownSpec.NORMAL_IDLE_TEXT_ARGB, playingAt56s.textColorArgb)

        val recordedUnknownDuration = formatCassetteTimerDisplay(
            isRecording = false,
            isPlaying = false,
            hasVoiceMemo = true,
            elapsedMs = 0L,
            totalDurationMs = 0L,
        )
        assertEquals("--:--", recordedUnknownDuration.text)
        assertFalse(recordedUnknownDuration.isCountdownWarning)
        assertEquals(CassetteRecordingCountdownSpec.NORMAL_IDLE_TEXT_ARGB, recordedUnknownDuration.textColorArgb)

        // 5. 观察窗 4 态无障碍语义文案校验
        assertEquals("轻点观察窗录制语音", resolveCassetteWindowContentDescription(hasVoiceMemo = false, isRecording = false, isPlaying = false))
        assertEquals("轻点观察窗停止录音", resolveCassetteWindowContentDescription(hasVoiceMemo = false, isRecording = true, isPlaying = false))
        assertEquals("轻点观察窗播放语音", resolveCassetteWindowContentDescription(hasVoiceMemo = true, isRecording = false, isPlaying = false))
        assertEquals("轻点观察窗暂停播放", resolveCassetteWindowContentDescription(hasVoiceMemo = true, isRecording = false, isPlaying = true))
    }

    @Test
    fun smokedAcrylicWindowTapTriggersAllFourStatesAndOuterChassisAbsorbsTapsSafely() {
        installSyncCoilLoader()
        val sampleRecord = buildSampleRecord()

        var phase by mutableStateOf(CassetteDeckPhase.IDLE_EMPTY)
        var hasVoice by mutableStateOf(false)
        var elapsed by mutableStateOf(0L)
        var recordToggles = 0
        var playPauseToggles = 0
        var reRecordClicks = 0
        var flipClicks = 0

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
                        exhibitNumber = 9,
                        locationDraft = sampleRecord.location,
                        onLocationChanged = {},
                        storyDraft = sampleRecord.note,
                        isStorySaving = false,
                        onStoryChanged = {},
                        isBackEditing = false,
                        onToggleBackEditing = {},
                        cassettePhase = phase,
                        reelAngleDegProvider = { 32f },
                        vuLevelProvider = { 0.42f },
                        elapsedMs = elapsed,
                        totalDurationMs = 18_000L,
                        hasVoiceMemo = hasVoice,
                        onToggleRecord = { recordToggles++ },
                        onTogglePlayPause = { playPauseToggles++ },
                        onReRecordOrDeleteVoice = { reRecordClicks++ },
                        onFlipToFront = { flipClicks++ },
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

        // 1. 无语音空闲态：点击观察窗触发开始录音，且左侧主圆键语义完好
        composeRule.onNodeWithContentDescription("开始录音").assertExists()
        composeRule.onNodeWithContentDescription("轻点观察窗录制语音").performClick()
        assertEquals(1, recordToggles)
        assertEquals(0, playPauseToggles)
        assertEquals(0, flipClicks)

        // 2. 点击外围铝合金机身空白区域（细条顶部内边距 3dp 处，窗外机身内）：既不翻面也不误触录/播
        val stripBounds = composeRule.onNodeWithContentDescription("极简细条磁带机身")
            .fetchSemanticsNode().boundsInRoot
        val density = composeRule.density.density
        val chassisTopMarginTap = Offset(stripBounds.center.x, stripBounds.top + 3f * density)
        composeRule.onRoot().performTouchInput {
            click(chassisTopMarginTap)
        }
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals("点击磁带外围铝合金机身空白区绝不可误触录音", 1, recordToggles)
        assertEquals("点击磁带外围铝合金机身空白区绝不可误触播放", 0, playPauseToggles)
        assertEquals("点击磁带外围铝合金机身空白区绝不可透传翻回正面", 0, flipClicks)

        // 3. 录音中态（末段 5 秒 55_000ms）：验证渲染 -00:05 单行零截断，且点击观察窗触发停止录音
        phase = CassetteDeckPhase.RECORDING
        elapsed = 55_000L
        composeRule.mainClock.advanceTimeBy(160L)
        composeRule.mainClock.advanceTimeByFrame()

        val countdownNode = composeRule.onNodeWithText("-00:05", useUnmergedTree = true)
        countdownNode.assertIsDisplayed()
        val countdownBounds = countdownNode.getUnclippedBoundsInRoot()
        val windowBounds = composeRule.onNodeWithContentDescription("轻点观察窗停止录音")
            .getUnclippedBoundsInRoot()
        val countdownHeightDp = countdownBounds.bottom.value - countdownBounds.top.value
        assertTrue(
            "倒计时间码 -00:05 高度($countdownHeightDp dp)须为单行紧凑读数(< 18.dp)",
            countdownHeightDp in 6f..18f,
        )
        assertTrue(
            "倒计时间码 -00:05 须完整落在观察窗内部无截断(textRight=${countdownBounds.right}, windowRight=${windowBounds.right})",
            countdownBounds.left >= windowBounds.left && countdownBounds.right <= windowBounds.right,
        )

        composeRule.onNodeWithContentDescription("轻点观察窗停止录音").performClick()
        assertEquals(2, recordToggles)
        assertEquals(0, playPauseToggles)
        assertEquals(0, flipClicks)

        // 4. 已有语音空闲态：点击观察窗触发开始播放，且右侧重录微键保持可用
        phase = CassetteDeckPhase.IDLE_RECORDED
        hasVoice = true
        elapsed = 0L
        composeRule.mainClock.advanceTimeBy(160L)
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNodeWithContentDescription("播放录音").assertExists()
        composeRule.onNodeWithContentDescription("重新录制").assertExists()
        composeRule.onNodeWithContentDescription("轻点观察窗播放语音").performClick()
        assertEquals(2, recordToggles)
        assertEquals(1, playPauseToggles)
        assertEquals(0, flipClicks)

        // 5. 播放中态：点击观察窗触发暂停播放
        phase = CassetteDeckPhase.PLAYING
        elapsed = 7_000L
        composeRule.mainClock.advanceTimeBy(160L)
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNodeWithContentDescription("轻点观察窗暂停播放").performClick()
        assertEquals(2, recordToggles)
        assertEquals(2, playPauseToggles)
        assertEquals(0, flipClicks)

        // 6. 右侧重录微键热区与回调未被破坏
        composeRule.onNodeWithContentDescription("重新录制").performClick()
        assertEquals(1, reRecordClicks)
    }

    @Test
    fun sourceContractVerifiesWindowTapCountdownSpecAndEngineeringRedlines() {
        val deckSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")

        val deckStart = deckSrc.indexOf("private fun PostcardCassetteTapeDeck(")
        val primaryStart = deckSrc.indexOf("private fun CassetteStripPrimaryRoundButton(")
        assertTrue("须存在 PostcardCassetteTapeDeck 与主圆键定义", deckStart > 0 && primaryStart > deckStart)
        val deckBody = deckSrc.substring(deckStart, primaryStart)

        // 1. 观察窗一触即录/放复用防串音声学锁扣与无障碍语义
        assertTrue(
            "PostcardCassetteTapeDeck 观察窗须复用 resolveCassettePrimaryAcousticPolicy 与 resolveCassetteWindowContentDescription",
            deckBody.contains("resolveCassetteWindowContentDescription(") &&
                deckBody.contains("resolveCassettePrimaryAcousticPolicy(") &&
                deckBody.contains("handlePrimaryToggle()"),
        )

        // 2. 60 秒录音末段 5 秒倒计契约与纯触觉去重 TICK（严禁录音期间播放音频）
        assertTrue(
            "PostcardCassetteTapeDeck 须接入 CassetteRecordingCountdownSpec 倒计显示与去重 HapticCue.TICK",
            deckBody.contains("CassetteRecordingCountdownSpec.resolveTimerDisplay(") &&
                deckBody.contains("CassetteRecordingCountdownSpec.shouldTriggerCountdownTick(") &&
                deckBody.contains("tactile?.haptic(HapticCue.TICK)") &&
                deckBody.contains("fontFeatureSettings = \"tnum\"") &&
                deckBody.contains("PlatformTextStyle(includeFontPadding = false)"),
        )

        // 3. 工程红线守护：零新增 Compose 绘制画布、零禁用转场、全仓 PBR 严格 < 1.5 MB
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
    fun captureRound69CountdownRecordingSnapshotWhenRequested() {
        val rawDir = System.getProperty(CAPTURE_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue("未指定 -D$CAPTURE_DIR_PROPERTY，跳过 Round 69 倒计态截图抓拍", rawDir.isNotEmpty())

        val outDir = File(rawDir).apply { mkdirs() }
        installSyncCoilLoader()
        renderAndSaveSnapshot(
            elapsedMs = 56_000L,
            outDir = outDir,
            fullName = "r69_after_countdown_full.png",
            stripName = "r69_after_countdown_strip.png",
        )
    }

    @Test
    fun captureRound69NormalRecordingSnapshotWhenRequested() {
        val rawDir = System.getProperty(CAPTURE_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue("未指定 -D$CAPTURE_DIR_PROPERTY，跳过 Round 69 常规录音态截图抓拍", rawDir.isNotEmpty())

        val outDir = File(rawDir).apply { mkdirs() }
        installSyncCoilLoader()
        renderAndSaveSnapshot(
            elapsedMs = 12_000L,
            outDir = outDir,
            fullName = "r69_after_normal_full.png",
            stripName = "r69_after_normal_strip.png",
        )
    }

    private fun buildSampleRecord(): MemoryRecord = MemoryRecord(
        id = "r69-sample-01",
        photoPath = "",
        timestampMillis = 1_767_225_600_000L,
        note = "晚风掠过旧阳台的百叶窗，录下这一刻最安静的心跳。",
        location = "上海 · 愚园路",
        voiceMemoPath = "",
        voiceDurationMs = 0L,
    )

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

    private fun renderAndSaveSnapshot(
        elapsedMs: Long,
        outDir: File,
        fullName: String,
        stripName: String,
    ) {
        val sampleRecord = buildSampleRecord()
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
                        exhibitNumber = 9,
                        locationDraft = sampleRecord.location,
                        onLocationChanged = {},
                        storyDraft = sampleRecord.note,
                        isStorySaving = false,
                        onStoryChanged = {},
                        isBackEditing = false,
                        onToggleBackEditing = {},
                        cassettePhase = CassetteDeckPhase.RECORDING,
                        reelAngleDegProvider = { 48f },
                        vuLevelProvider = { idx -> 0.36f + (idx % 5) * 0.14f },
                        elapsedMs = elapsedMs,
                        totalDurationMs = 0L,
                        hasVoiceMemo = false,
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

        val androidRule = composeRule as AndroidComposeTestRule<*, *>
        val decorView = androidRule.activity.window.decorView
        val w = decorView.width.coerceAtLeast(1)
        val h = decorView.height.coerceAtLeast(1)
        val fullBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
            val drawCanvas = AndroidCanvas(bmp)
            decorView.draw(drawCanvas)
        }
        FileOutputStream(File(outDir, fullName)).use { out ->
            fullBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        val cropY = (fullBmp.height * 0.62f).toInt().coerceIn(0, fullBmp.height - 1)
        val cropH = (fullBmp.height * 0.13f).toInt().coerceIn(1, fullBmp.height - cropY)
        val cropX = (fullBmp.width * 0.06f).toInt().coerceIn(0, fullBmp.width - 1)
        val cropW = (fullBmp.width * 0.88f).toInt().coerceIn(1, fullBmp.width - cropX)
        val stripBmp = Bitmap.createBitmap(fullBmp, cropX, cropY, cropW, cropH)
        FileOutputStream(File(outDir, stripName)).use { out ->
            stripBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    companion object {
        private const val CAPTURE_DIR_PROPERTY = "captureScreenshotsDir"
    }
}
