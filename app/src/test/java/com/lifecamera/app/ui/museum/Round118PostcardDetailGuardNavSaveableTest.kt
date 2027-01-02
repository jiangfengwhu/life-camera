package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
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
import kotlin.math.abs

/**
 * R118/130 明信片详情页语音防误删保护、相邻明信片快捷切换与编辑草稿 `rememberSaveable` 持久化测试套件：
 * 1. 纯 Kotlin 契约校验 [VoiceDeleteGuardContract]（首次点击武装 `TICK`、3000ms 内二次确认 `CONFIRM`、超时自动回落、切卡自动复位）；
 * 2. 相邻明信片切换门控校验 [DetailAdjacentNavigationContract]（正面只读态启用、背面/拖拽/编辑/手账/晒图/放回/录音态全部拦截、单张零占位）；
 * 3. `rememberSaveable` 配置变更持久化校验（经 Compose [StateRestorationTester] 模拟重建，验证翻面态、编辑态、故事与地点草稿不丢失）；
 * 4. Robolectric Native Graphics 运行时几何与对比度断言：
 *    - 语音删除「正常态」与「待确认武装态」切换时，磁带条与签名行严格零垂直跳动（`<= 0.5dp`）；
 *    - 武装态正确展示 `"再点确认"` 观察窗提示与 `"再点确认删除录音"` 无障碍语义；
 *    - 详情页正面只读态在多展品场景下展示相邻切换入口并触发 `onNavigateExhibit`，单展品场景下零额外占位；
 * 5. 源码红线守卫（零新增 `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、零组合期 `by animate*AsState`）；
 * 6. 受 `-DcaptureScreenshotsDir` 门控导出 Before（正常态）与 After（语音删除待确认武装态）实渲对比 PNG。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round118PostcardDetailGuardNavSaveableTest {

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
    fun voiceDeleteGuardContractCoversArmConfirmTimeoutAndCardSwitchReset() {
        assertEquals(3_000L, VoiceDeleteGuardContract.CONFIRM_WINDOW_MS)
        val initial = VoiceDeleteGuardContract.reset()
        assertEquals(VoiceDeleteGuardState.IDLE, initial.state)

        // 1. 首次点击：进入 ARMED_CONFIRM，不执行删除，触发 HapticCue.TICK
        val firstTap = VoiceDeleteGuardContract.onDeleteKeyTapped(
            current = initial,
            recordId = "rec-a",
            nowMs = 10_000L,
        )
        assertFalse("首次点击绝不能直接删除珍贵录音", firstTap.shouldExecuteDelete)
        assertEquals(HapticCue.TICK, firstTap.hapticCue)
        assertEquals(VoiceDeleteGuardState.ARMED_CONFIRM, firstTap.nextSnapshot.state)
        assertEquals("rec-a", firstTap.nextSnapshot.recordId)
        assertEquals(
            1_800L,
            VoiceDeleteGuardContract.remainingConfirmWindowMs(firstTap.nextSnapshot, "rec-a", 11_200L),
        )

        // 2. 3000ms 内再次点击同一展品：确认删除，触发 HapticCue.CONFIRM 并回落 IDLE
        val secondTapWithinWindow = VoiceDeleteGuardContract.onDeleteKeyTapped(
            current = firstTap.nextSnapshot,
            recordId = "rec-a",
            nowMs = 12_999L,
        )
        assertTrue("3000ms 内二次点击应执行删除", secondTapWithinWindow.shouldExecuteDelete)
        assertEquals(HapticCue.CONFIRM, secondTapWithinWindow.hapticCue)
        assertEquals(VoiceDeleteGuardState.IDLE, secondTapWithinWindow.nextSnapshot.state)

        // 3. 超时（> 3000ms）后有效状态自动回落 IDLE，再次点击仅重新武装而非误删
        assertEquals(
            VoiceDeleteGuardState.IDLE,
            VoiceDeleteGuardContract.resolveEffectiveState(firstTap.nextSnapshot, "rec-a", 13_001L),
        )
        assertEquals(
            0L,
            VoiceDeleteGuardContract.remainingConfirmWindowMs(firstTap.nextSnapshot, "rec-a", 13_001L),
        )
        val tapAfterTimeout = VoiceDeleteGuardContract.onDeleteKeyTapped(
            current = firstTap.nextSnapshot,
            recordId = "rec-a",
            nowMs = 13_001L,
        )
        assertFalse("超时后点击必须重新武装而非直接删除", tapAfterTimeout.shouldExecuteDelete)
        assertEquals(HapticCue.TICK, tapAfterTimeout.hapticCue)
        assertEquals(VoiceDeleteGuardState.ARMED_CONFIRM, tapAfterTimeout.nextSnapshot.state)

        // 4. 切卡后（不同 recordId）自动视为 IDLE，点击新卡不会误删新卡录音
        assertEquals(
            VoiceDeleteGuardState.IDLE,
            VoiceDeleteGuardContract.resolveEffectiveState(firstTap.nextSnapshot, "rec-b", 10_500L),
        )
        val tapOnSwitchedCard = VoiceDeleteGuardContract.onDeleteKeyTapped(
            current = firstTap.nextSnapshot,
            recordId = "rec-b",
            nowMs = 10_500L,
        )
        assertFalse("切卡后首次点击新卡必须重新武装", tapOnSwitchedCard.shouldExecuteDelete)
        assertEquals(HapticCue.TICK, tapOnSwitchedCard.hapticCue)
        assertEquals("rec-b", tapOnSwitchedCard.nextSnapshot.recordId)
    }

    @Test
    fun adjacentNavigationContractGatesAllNonFrontReadOnlyAndSingleExhibitStates() {
        // 单张展品且无 override：无前后展品，零占位
        val single = DetailAdjacentNavigationContract.resolveAvailability(currentIndex = 0, totalCount = 1)
        assertFalse(single.hasPrevious)
        assertFalse(single.hasNext)
        assertFalse(single.hasAnyAdjacent)
        assertNull(single.previousIndex)
        assertNull(single.nextIndex)

        // 多张展品中间项：前后均可用
        val middle = DetailAdjacentNavigationContract.resolveAvailability(currentIndex = 1, totalCount = 3)
        assertTrue(middle.hasPrevious)
        assertTrue(middle.hasNext)
        assertEquals(0, middle.previousIndex)
        assertEquals(2, middle.nextIndex)

        // 显式关闭 override：遵循调用方关闭
        val suppressed = DetailAdjacentNavigationContract.resolveAvailability(
            currentIndex = 1,
            totalCount = 3,
            hasPreviousOverride = false,
            hasNextOverride = false,
        )
        assertFalse(suppressed.hasAnyAdjacent)

        // 正面只读态放行
        assertTrue(
            DetailAdjacentNavigationContract.canShowAdjacentControls(
                isShowingBackFace = false,
                isFlipDragging = false,
                isBackEditing = false,
                isJournalEditing = false,
                isSharePreviewOpen = false,
                isReturningToRack = false,
                isRecording = false,
                availability = middle,
            ),
        )

        // 任一互斥态激活均严格拦截
        assertFalse(
            DetailAdjacentNavigationContract.canShowAdjacentControls(
                isShowingBackFace = true,
                isFlipDragging = false,
                isBackEditing = false,
                isJournalEditing = false,
                isSharePreviewOpen = false,
                isReturningToRack = false,
                isRecording = false,
                availability = middle,
            ),
        )
        assertFalse(
            DetailAdjacentNavigationContract.canShowAdjacentControls(
                isShowingBackFace = false,
                isFlipDragging = true,
                isBackEditing = false,
                isJournalEditing = false,
                isSharePreviewOpen = false,
                isReturningToRack = false,
                isRecording = false,
                availability = middle,
            ),
        )
        assertFalse(
            DetailAdjacentNavigationContract.canShowAdjacentControls(
                isShowingBackFace = false,
                isFlipDragging = false,
                isBackEditing = true,
                isJournalEditing = false,
                isSharePreviewOpen = false,
                isReturningToRack = false,
                isRecording = false,
                availability = middle,
            ),
        )
        assertFalse(
            DetailAdjacentNavigationContract.canShowAdjacentControls(
                isShowingBackFace = false,
                isFlipDragging = false,
                isBackEditing = false,
                isJournalEditing = true,
                isSharePreviewOpen = false,
                isReturningToRack = false,
                isRecording = false,
                availability = middle,
            ),
        )
        assertFalse(
            DetailAdjacentNavigationContract.canShowAdjacentControls(
                isShowingBackFace = false,
                isFlipDragging = false,
                isBackEditing = false,
                isJournalEditing = false,
                isSharePreviewOpen = true,
                isReturningToRack = false,
                isRecording = false,
                availability = middle,
            ),
        )
        assertFalse(
            DetailAdjacentNavigationContract.canShowAdjacentControls(
                isShowingBackFace = false,
                isFlipDragging = false,
                isBackEditing = false,
                isJournalEditing = false,
                isSharePreviewOpen = false,
                isReturningToRack = true,
                isRecording = false,
                availability = middle,
            ),
        )
        assertFalse(
            DetailAdjacentNavigationContract.canShowAdjacentControls(
                isShowingBackFace = false,
                isFlipDragging = false,
                isBackEditing = false,
                isJournalEditing = false,
                isSharePreviewOpen = false,
                isReturningToRack = false,
                isRecording = true,
                availability = middle,
            ),
        )
    }

    @Test
    fun draftPersistenceContractAndRememberSaveableSurviveStateRestoration() {
        assertEquals(0f, DetailDraftPersistenceContract.resolveInitialFlipAngleDeg(false), 1e-6f)
        assertEquals(180f, DetailDraftPersistenceContract.resolveInitialFlipAngleDeg(true), 1e-6f)
        assertFalse(DetailDraftPersistenceContract.hasUnsavedDraftChanges("a", "b", "a", "b"))
        assertTrue(DetailDraftPersistenceContract.hasUnsavedDraftChanges("a", "b", "a-edited", "b"))

        val restorationTester = StateRestorationTester(composeRule)
        var observedFlipped = false
        var observedEditing = false
        var observedStory = ""
        var observedLocation = ""
        var mutateDrafts: (() -> Unit)? = null

        restorationTester.setContent {
            val recordId = "exhibit-saveable-01"
            val flippedState = rememberSaveable(recordId) { mutableStateOf(false) }
            val editingState = rememberSaveable(recordId) { mutableStateOf(false) }
            val storyState = rememberSaveable(recordId) { mutableStateOf("原始故事") }
            val locationState = rememberSaveable(recordId) { mutableStateOf("上海 · 武康路") }

            observedFlipped = flippedState.value
            observedEditing = editingState.value
            observedStory = storyState.value
            observedLocation = locationState.value

            mutateDrafts = {
                flippedState.value = true
                editingState.value = true
                storyState.value = "未保存的新增手记草稿"
                locationState.value = "京都 · 鸭川"
            }
        }

        composeRule.runOnIdle {
            mutateDrafts?.invoke()
        }
        composeRule.waitForIdle()
        assertTrue(observedFlipped)
        assertTrue(observedEditing)
        assertEquals("未保存的新增手记草稿", observedStory)
        assertEquals("京都 · 鸭川", observedLocation)

        // 模拟配置变更 / 进程重建
        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        assertTrue("重建后翻面态必须保留", observedFlipped)
        assertTrue("重建后背面编辑态必须保留", observedEditing)
        assertEquals("重建后故事编辑草稿必须保留", "未保存的新增手记草稿", observedStory)
        assertEquals("重建后地点编辑草稿必须保留", "京都 · 鸭川", observedLocation)
    }

    @Test
    fun sourceContractVerifiesSaveableRedlinesAndZeroCanvas() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val deckSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")

        assertTrue(
            "MuseumExhibitDetailScreen.kt 须将翻面态、背面编辑态、故事与地点草稿接入 rememberSaveable(activeRecord.id)",
            detailSrc.contains("var isFlippedToBack by rememberSaveable(activeRecord.id)") &&
                detailSrc.contains("var isBackEditing by rememberSaveable(activeRecord.id)") &&
                detailSrc.contains("var storyDraft by rememberSaveable(activeRecord.id)") &&
                detailSrc.contains("var locationDraft by rememberSaveable(activeRecord.id)"),
        )
        assertTrue(
            "MuseumExhibitDetailScreen.kt 须通过 VoiceDeleteGuardContract 守卫删除微键",
            detailSrc.contains("VoiceDeleteGuardContract.onDeleteKeyTapped(") &&
                detailSrc.contains("voiceDeleteGuardState = voiceDeleteGuardSnapshot.state"),
        )
        assertTrue(
            "MuseumExhibitDetailScreen.kt 须接入相邻明信片切换门控并支持可选 hasPreviousExhibit/hasNextExhibit",
            detailSrc.contains("hasPreviousExhibit: Boolean? = null") &&
                detailSrc.contains("hasNextExhibit: Boolean? = null") &&
                detailSrc.contains("DetailAdjacentNavigationContract.canShowAdjacentControls("),
        )

        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        val animateAsStateDelegateRegex = Regex("""by\s+animate(?:Float|Dp|Color|Int|Offset)AsState\s*\(""")
        val animateFloatDelegateRegex = Regex("""by\s+[^\n]*animateFloat\s*\(""")

        listOf(detailSrc, deckSrc).forEach { src ->
            assertFalse("严禁新增 Compose 绘制画布", src.contains(forbiddenCanvas))
            assertFalse("严禁使用 fadeIn(", src.contains(forbiddenFadeIn))
            assertFalse("严禁使用 fadeOut(", src.contains(forbiddenFadeOut))
            assertFalse("严禁使用 Crossfade(", src.contains(forbiddenCrossfade))
            assertEquals("严禁新增组合期 by animate*AsState 委托", 0, animateAsStateDelegateRegex.findAll(src).count())
            assertEquals("严禁新增组合期 by .*animateFloat 委托", 0, animateFloatDelegateRegex.findAll(src).count())
        }
    }

    @Test
    fun runtimeVoiceDeleteArmedStateLocksBoundsWithZeroVerticalJump() {
        installSyncCoilLoader()
        val samplePhotoPath = ensureSampleStampPhoto()
        val guardState = mutableStateOf(VoiceDeleteGuardState.IDLE)

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val record = MemoryRecord(
                id = "r118-voice-guard-lock",
                photoPath = samplePhotoPath,
                timestampMillis = 1_767_225_600_000L,
                note = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛，晚霞把胶片染成了暖琥珀色。",
                location = "青岛 · 八大关",
                voiceMemoPath = "/tmp/r118_voice.m4a",
                voiceDurationMs = 18_000L,
            )
            LifeCameraTheme {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF1A1714)),
                ) {
                    PostcardRackVintageBackCard(
                        record = record,
                        exhibitNumber = 1,
                        locationDraft = record.location,
                        onLocationChanged = {},
                        storyDraft = record.note,
                        isStorySaving = false,
                        onStoryChanged = {},
                        isBackEditing = false,
                        onToggleBackEditing = {},
                        cassettePhase = CassetteDeckPhase.IDLE_RECORDED,
                        reelAngleDegProvider = { 42f },
                        vuLevelProvider = { 0.14f },
                        elapsedMs = 0L,
                        totalDurationMs = 18_000L,
                        hasVoiceMemo = true,
                        onToggleRecord = {},
                        onTogglePlayPause = {},
                        onReRecordOrDeleteVoice = {},
                        onFlipToFront = {},
                        useInstantDeckSnap = true,
                        voiceDeleteGuardState = guardState.value,
                        modifier = Modifier
                            .width(272.dp)
                            .aspectRatio(PostcardRackContract.POSTCARD_ASPECT_RATIO),
                    )
                }
            }
        }

        composeRule.mainClock.advanceTimeBy(320L)
        composeRule.mainClock.advanceTimeByFrame()

        val idleStripBounds = composeRule
            .onNodeWithContentDescription("极简细条磁带机身", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val idleSigBounds = composeRule
            .onNodeWithText("— 像诉", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        composeRule.onNodeWithContentDescription(VoiceDeleteGuardContract.IDLE_CONTENT_DESCRIPTION, useUnmergedTree = true)
            .assertIsDisplayed()

        // 切换至待确认武装态
        composeRule.runOnUiThread {
            guardState.value = VoiceDeleteGuardState.ARMED_CONFIRM
        }
        composeRule.mainClock.advanceTimeBy(320L)
        composeRule.mainClock.advanceTimeByFrame()

        val armedStripBounds = composeRule
            .onNodeWithContentDescription("极简细条磁带机身", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val armedSigBounds = composeRule
            .onNodeWithText("— 像诉", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        composeRule.onNodeWithContentDescription(VoiceDeleteGuardContract.ARMED_CONTENT_DESCRIPTION, useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText(VoiceDeleteGuardContract.ARMED_WINDOW_HINT_TEXT, useUnmergedTree = true)
            .assertIsDisplayed()

        assertTrue(
            "武装态磁带条顶边(${armedStripBounds.top.value}dp)相对常态(${idleStripBounds.top.value}dp)须零跳动",
            abs(armedStripBounds.top.value - idleStripBounds.top.value) <= 0.5f,
        )
        assertTrue(
            "武装态磁带条底边(${armedStripBounds.bottom.value}dp)相对常态(${idleStripBounds.bottom.value}dp)须零跳动",
            abs(armedStripBounds.bottom.value - idleStripBounds.bottom.value) <= 0.5f,
        )
        assertTrue(
            "武装态签名行顶边(${armedSigBounds.top.value}dp)相对常态(${idleSigBounds.top.value}dp)须零跳动",
            abs(armedSigBounds.top.value - idleSigBounds.top.value) <= 0.5f,
        )
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Test
    fun runtimeDetailAdjacentNavigationShowsOnMultiExhibitFrontAndTriggersCallback() {
        installSyncCoilLoader()
        val samplePhotoPath = ensureSampleStampPhoto()
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        val records = listOf(
            MemoryRecord(id = "r118-0", photoPath = samplePhotoPath, timestampMillis = 1_767_225_600_000L, note = "第一张", location = "青岛"),
            MemoryRecord(id = "r118-1", photoPath = samplePhotoPath, timestampMillis = 1_767_312_000_000L, note = "第二张", location = "上海"),
            MemoryRecord(id = "r118-2", photoPath = samplePhotoPath, timestampMillis = 1_767_398_400_000L, note = "第三张", location = "北京"),
        )
        var navigatedIndex: Int? = null

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            LifeCameraTheme {
                MuseumExhibitDetailScreen(
                    record = records[1],
                    exhibitNumber = 2,
                    records = records,
                    totalExhibitCount = records.size,
                    frameStyle = MuseumFrameStyle.WALNUT,
                    tactile = tactile,
                    onSaveRecord = {},
                    onDeleteRecord = {},
                    onNavigateExhibit = { idx -> navigatedIndex = idx },
                    onBack = {},
                    motionPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f),
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(320L)
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNodeWithContentDescription(DetailAdjacentNavigationContract.PREVIOUS_CONTENT_DESCRIPTION)
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(DetailAdjacentNavigationContract.NEXT_CONTENT_DESCRIPTION)
            .assertIsDisplayed()
            .performClick()

        composeRule.mainClock.advanceTimeBy(100L)
        assertEquals("点击下一张入口应回调 onNavigateExhibit(2)", 2, navigatedIndex)
    }

    @Test
    fun captureVoiceDeleteBeforeAfterComparisonWhenRequested() {
        val rawDir = System.getProperty(CAPTURE_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue("未指定 -D$CAPTURE_DIR_PROPERTY，跳过 R118 语音防误删 Before/After 实渲抓拍", rawDir.isNotEmpty())

        val outDir = File(rawDir).apply { mkdirs() }
        installSyncCoilLoader()
        val samplePhotoPath = ensureSampleStampPhoto()
        val guardState = mutableStateOf(VoiceDeleteGuardState.IDLE)

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val record = MemoryRecord(
                id = "r118-capture",
                photoPath = samplePhotoPath,
                timestampMillis = 1_767_225_600_000L,
                note = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛，晚霞把胶片染成了暖琥珀色。",
                location = "青岛 · 八大关",
                voiceMemoPath = "/tmp/r118_voice.m4a",
                voiceDurationMs = 18_000L,
            )
            LifeCameraTheme {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF1A1714)),
                ) {
                    PostcardRackVintageBackCard(
                        record = record,
                        exhibitNumber = 1,
                        locationDraft = record.location,
                        onLocationChanged = {},
                        storyDraft = record.note,
                        isStorySaving = false,
                        onStoryChanged = {},
                        isBackEditing = false,
                        onToggleBackEditing = {},
                        cassettePhase = CassetteDeckPhase.IDLE_RECORDED,
                        reelAngleDegProvider = { 42f },
                        vuLevelProvider = { 0.14f },
                        elapsedMs = 0L,
                        totalDurationMs = 18_000L,
                        hasVoiceMemo = true,
                        onToggleRecord = {},
                        onTogglePlayPause = {},
                        onReRecordOrDeleteVoice = {},
                        onFlipToFront = {},
                        useInstantDeckSnap = true,
                        voiceDeleteGuardState = guardState.value,
                        modifier = Modifier
                            .width(272.dp)
                            .aspectRatio(PostcardRackContract.POSTCARD_ASPECT_RATIO),
                    )
                }
            }
        }

        // Before：正常已留声态（冷枪灰删除微键 + 00:18 时长读数）
        composeRule.mainClock.advanceTimeBy(320L)
        composeRule.mainClock.advanceTimeByFrame()
        saveBitmap(captureDecorBitmap(), File(outDir, "r118_before_voice_idle.png"))

        // After：语音删除待确认武装态（暖朱砂高亮微键 + 脉冲外环 + 观察窗「再点确认」，零跳动）
        composeRule.runOnUiThread {
            guardState.value = VoiceDeleteGuardState.ARMED_CONFIRM
        }
        composeRule.mainClock.advanceTimeBy(320L)
        composeRule.mainClock.advanceTimeByFrame()
        saveBitmap(captureDecorBitmap(), File(outDir, "r118_after_voice_armed_confirm.png"))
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

    private fun ensureSampleStampPhoto(): String {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val photoFile = File(appContext.cacheDir, "r118_stamp_sample.jpg")
        if (!photoFile.isFile || photoFile.length() == 0L) {
            val bmp = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
            val canvas = AndroidCanvas(bmp)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(
                0f,
                0f,
                0f,
                240f,
                intArrayOf(0xFFE7B68A.toInt(), 0xFF6B8DA8.toInt(), 0xFF2F3E4E.toInt()),
                floatArrayOf(0f, 0.56f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, 240f, 240f, paint)
            paint.shader = null
            paint.color = AndroidColor.argb(180, 255, 242, 214)
            canvas.drawCircle(165f, 76f, 28f, paint)
            FileOutputStream(photoFile).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
        }
        return photoFile.absolutePath
    }

    private fun captureDecorBitmap(): Bitmap {
        val androidRule = composeRule as AndroidComposeTestRule<*, *>
        val decorView = androidRule.activity.window.decorView
        val w = decorView.width.coerceAtLeast(1)
        val h = decorView.height.coerceAtLeast(1)
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
            val canvas = AndroidCanvas(bmp)
            decorView.draw(canvas)
        }
    }

    private fun saveBitmap(bitmap: Bitmap, outFile: File) {
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
    }

    companion object {
        private const val CAPTURE_DIR_PROPERTY = "captureScreenshotsDir"
    }
}
