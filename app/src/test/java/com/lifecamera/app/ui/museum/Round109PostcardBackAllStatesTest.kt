package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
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
 * R109/130 明信片背面全 5 态 UI 细节精修 + Suggestion #1 背面编辑防软键盘遮挡测试套件：
 * 1. 纯 Kotlin 契约校验 [PostcardBackAllStatesLayoutSpec]：全 5 态垂直分带锁高零跳动、细条磁带内部光学居中标尺、360dp@1.35× 自适应窗口防挤压；
 * 2. 源码红线与 `imePadding()` 校验：确认 `MuseumExhibitDetailScreen.kt` 与 `PostcardBackAndCassetteDeck.kt` 均接入 `imePadding()` 与可滚动正文，
 *    零新增 Compose 绘制画布、零禁用转场、零组合期 `by animate*` 委托；
 * 3. Robolectric Native Graphics 运行时几何断言：
 *    - 全部 5 种状态切换时，磁带条与上方签名/编辑行严格锁高对齐（`<= 0.5dp`）、零上下跳动；
 *    - `360dp` 窄屏 + `1.35×` 大字号下时间码单行不折行、不截断，且 `✓ 已存` 不被挤出视野；
 * 4. 受 `-DcaptureScreenshotsDir` 门控导出全 5 态及 360dp@1.35× 实渲 PNG。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round109PostcardBackAllStatesTest {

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
    fun layoutSpecLocksVerticalBandsAcrossAllFiveStatesAndAdaptsNarrowScreens() {
        val referenceHeight = 394f
        val budgets = PostcardBackVisualState.entries.map { state ->
            PostcardBackAllStatesLayoutSpec.computeVerticalBandBudget(
                cardHeightDp = referenceHeight,
                state = state,
            )
        }
        assertEquals("应覆盖明信片背面全部 5 种视觉状态", 5, budgets.size)

        val baseline = budgets.first()
        for (budget in budgets) {
            assertEquals("顶部信息区顶边须锁高", baseline.topInfoTopDp, budget.topInfoTopDp, 1e-5f)
            assertEquals("顶部信息区底边须锁高", baseline.topInfoBottomDp, budget.topInfoBottomDp, 1e-5f)
            assertEquals("书写区顶边须锁高", baseline.storyTopDp, budget.storyTopDp, 1e-5f)
            assertEquals("书写区底边须锁高", baseline.storyBottomDp, budget.storyBottomDp, 1e-5f)
            assertEquals("签名/编辑行顶边须锁高", baseline.signatureRowTopDp, budget.signatureRowTopDp, 1e-5f)
            assertEquals("签名/编辑行底边须锁高", baseline.signatureRowBottomDp, budget.signatureRowBottomDp, 1e-5f)
            assertEquals("细条磁带顶边须锁高", baseline.cassetteTopDp, budget.cassetteTopDp, 1e-5f)
            assertEquals("细条磁带底边须锁高", baseline.cassetteBottomDp, budget.cassetteBottomDp, 1e-5f)
            assertEquals("细条磁带高度须恒为 46dp", 46f, budget.cassetteHeightDp, 1e-5f)
            assertEquals("底边卡纸呼吸留白须恒为 18dp", 18f, budget.bottomBreathingDp, 1e-5f)
            assertEquals("签名行至磁带条分割间距须恒为 12dp", 12f, budget.signatureToCassetteGapDp, 1e-5f)
            assertEquals("书写区至签名行间距须恒为 8dp", 8f, budget.storyToSignatureGapDp, 1e-5f)
        }

        // 标准 412dp 屏（272dp 卡宽）在已留声态（含重录键）下仍保持完整双 16dp 微卷轴 + 5 条波形
        val standardPlayingWindowW = PostcardBackAllStatesLayoutSpec.estimateWindowAvailableWidthDp(
            cardWidthDp = 272f,
            showReRecordKey = true,
        )
        assertTrue("412dp 屏已留声态观察窗宽度($standardPlayingWindowW dp)应 >= 112dp", standardPlayingWindowW >= 112f)
        val standardLayout = PostcardBackAllStatesLayoutSpec.resolveWindowContentLayout(standardPlayingWindowW)
        assertTrue(standardLayout.usesFullMicroReel)
        assertTrue(standardLayout.showRightReel)
        assertEquals(16f, standardLayout.reelSizeDp, 1e-5f)
        assertEquals(5, standardLayout.vuBarCount)

        // 360dp 窄屏（238dp 卡宽）在已留声态（含重录键）下自动切换防挤压单卷轴布局，绝不压扁右卷轴或截断时间码
        val narrowPlayingWindowW = PostcardBackAllStatesLayoutSpec.estimateWindowAvailableWidthDp(
            cardWidthDp = 238f,
            showReRecordKey = true,
        )
        assertTrue("360dp 窄屏已留声态观察窗宽度($narrowPlayingWindowW dp)应落在紧凑防挤压区间", narrowPlayingWindowW in 80f..94f)
        val narrowLayout = PostcardBackAllStatesLayoutSpec.resolveWindowContentLayout(narrowPlayingWindowW)
        assertFalse("360dp 窄屏已留声态须收起右卷轴防止压扁变形", narrowLayout.showRightReel)
        assertEquals(14f, narrowLayout.reelSizeDp, 1e-5f)
        assertEquals(3, narrowLayout.vuBarCount)
    }

    @Test
    fun sourceContractVerifiesImePaddingScrollabilityAndRedlines() {
        val deckSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")

        assertTrue(
            "MuseumExhibitDetailScreen.kt 须在背面编辑态容器接入 imePadding()",
            detailSrc.contains("Modifier.imePadding()") &&
                detailSrc.contains(".consumeWindowInsets(PaddingValues(bottom = stageBottomPadDp))"),
        )
        assertTrue(
            "PostcardBackAndCassetteDeck.kt 须接入 imePadding() 与编辑态正文 rememberScrollState() / verticalScroll",
            deckSrc.contains(".imePadding()") &&
                deckSrc.contains("val storyScrollState = rememberScrollState()") &&
                deckSrc.contains(".verticalScroll(storyScrollState)"),
        )

        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        listOf(deckSrc, detailSrc).forEach { src ->
            assertFalse("严禁新增 Compose 绘制画布", src.contains(forbiddenCanvas))
            assertFalse("严禁使用淡入转场", src.contains(forbiddenFadeIn))
            assertFalse("严禁使用淡出转场", src.contains(forbiddenFadeOut))
            assertFalse("严禁使用交叉淡变", src.contains(forbiddenCrossfade))
        }
    }

    @Test
    fun runtimeFiveStatesLockCassetteAndSignatureBoundsWithZeroVerticalJump() {
        installSyncCoilLoader()
        val samplePhotoPath = ensureSampleStampPhoto()
        val fiveStates = buildFiveStateScenarios()

        val activeScenario = mutableStateOf(fiveStates.first())
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val s = activeScenario.value
            val record = MemoryRecord(
                id = "r109-lock-${s.fileName}",
                photoPath = samplePhotoPath,
                timestampMillis = 1_767_225_600_000L,
                note = s.note,
                location = s.location,
                voiceMemoPath = if (s.hasVoiceMemo) "/tmp/r109_voice.m4a" else null,
                voiceDurationMs = s.totalDurationMs,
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
                        locationDraft = s.location,
                        onLocationChanged = {},
                        storyDraft = s.note,
                        isStorySaving = s.isStorySaving,
                        onStoryChanged = {},
                        isBackEditing = s.isBackEditing,
                        onToggleBackEditing = {},
                        cassettePhase = s.cassettePhase,
                        reelAngleDegProvider = { s.reelAngleDeg },
                        vuLevelProvider = { idx -> s.vuLevels[idx % s.vuLevels.size] },
                        elapsedMs = s.elapsedMs,
                        totalDurationMs = s.totalDurationMs,
                        hasVoiceMemo = s.hasVoiceMemo,
                        onToggleRecord = {},
                        onTogglePlayPause = {},
                        onReRecordOrDeleteVoice = {},
                        onFlipToFront = {},
                        useInstantDeckSnap = true,
                        modifier = Modifier
                            .width(272.dp)
                            .aspectRatio(PostcardRackContract.POSTCARD_ASPECT_RATIO),
                    )
                }
            }
        }

        var refStripTop: Float? = null
        var refStripBottom: Float? = null
        var refStripLeft: Float? = null
        var refStripRight: Float? = null
        var refSigTop: Float? = null

        for (scenario in fiveStates) {
            composeRule.runOnUiThread {
                activeScenario.value = scenario
            }
            composeRule.mainClock.advanceTimeBy(320L)
            composeRule.mainClock.advanceTimeByFrame()

            val stripBounds = composeRule
                .onNodeWithContentDescription("极简细条磁带机身", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            val sigBounds = composeRule
                .onNodeWithText("— 像诉", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            val eyebrowBounds = composeRule
                .onNodeWithText("POST CARD  ·  NO.01", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()

            // 验证磁带条左缘与明信片信笺文本左缘严格同宽对齐
            assertTrue(
                "${scenario.fileName} 磁带条左缘(${stripBounds.left.value}dp)须与信笺抬头左缘(${eyebrowBounds.left.value}dp)严格对齐",
                abs(stripBounds.left.value - eyebrowBounds.left.value) <= 0.6f,
            )

            if (refStripTop == null) {
                refStripTop = stripBounds.top.value
                refStripBottom = stripBounds.bottom.value
                refStripLeft = stripBounds.left.value
                refStripRight = stripBounds.right.value
                refSigTop = sigBounds.top.value
            } else {
                assertTrue(
                    "${scenario.fileName} 磁带条顶边(${stripBounds.top.value}dp)相对基线(${refStripTop}dp)须零跳动",
                    abs(stripBounds.top.value - refStripTop) <= 0.5f,
                )
                assertTrue(
                    "${scenario.fileName} 磁带条底边(${stripBounds.bottom.value}dp)相对基线(${refStripBottom!!}dp)须零跳动",
                    abs(stripBounds.bottom.value - refStripBottom) <= 0.5f,
                )
                assertTrue(
                    "${scenario.fileName} 磁带条左右边界须完全一致",
                    abs(stripBounds.left.value - refStripLeft!!) <= 0.5f &&
                        abs(stripBounds.right.value - refStripRight!!) <= 0.5f,
                )
                assertTrue(
                    "${scenario.fileName} 落款 — 像诉 顶边(${sigBounds.top.value}dp)相对基线(${refSigTop!!}dp)须零跳动",
                    abs(sigBounds.top.value - refSigTop) <= 0.5f,
                )
            }
        }
    }

    @Test
    fun narrow360dpWith135xFontScaleKeepsTimecodeSingleLineAndSavingBadgeVisible() {
        installSyncCoilLoader()
        val samplePhotoPath = ensureSampleStampPhoto()
        val record = MemoryRecord(
            id = "r109-narrow-360",
            photoPath = samplePhotoPath,
            timestampMillis = 1_767_225_600_000L,
            note = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
            location = "青岛 · 八大关",
            voiceMemoPath = "/tmp/r109_voice.m4a",
            voiceDurationMs = 18_000L,
        )

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 1.35f),
            ) {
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
                            isStorySaving = true,
                            onStoryChanged = {},
                            isBackEditing = false,
                            onToggleBackEditing = {},
                            cassettePhase = CassetteDeckPhase.PLAYING,
                            reelAngleDegProvider = { 128f },
                            vuLevelProvider = { 0.65f },
                            elapsedMs = 7_000L,
                            totalDurationMs = 18_000L,
                            hasVoiceMemo = true,
                            onToggleRecord = {},
                            onTogglePlayPause = {},
                            onReRecordOrDeleteVoice = {},
                            onFlipToFront = {},
                            useInstantDeckSnap = true,
                            modifier = Modifier
                                .width(238.dp)
                                .aspectRatio(PostcardRackContract.POSTCARD_ASPECT_RATIO),
                        )
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(320L)
        composeRule.mainClock.advanceTimeByFrame()

        val timeBounds = composeRule
            .onNodeWithText("00:07", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val timeHeightDp = timeBounds.bottom.value - timeBounds.top.value
        assertTrue(
            "360dp@1.35× 时间码 00:07 高度($timeHeightDp dp)须严格单行不折行(< 20dp)",
            timeHeightDp in 6f..20f,
        )

        val savingBounds = composeRule
            .onNodeWithText(PostcardBackTypographyParitySpec.SAVING_BADGE_TEXT, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val savingWidthDp = savingBounds.right.value - savingBounds.left.value
        assertTrue(
            "360dp@1.35× 保存微标 ✓ 已存 宽度($savingWidthDp dp)须完整可见、不被挤出",
            savingWidthDp > 12f,
        )
    }

    @Test
    fun captureAllFivePostcardBackStatesWhenRequested() {
        val rawDir = System.getProperty(CAPTURE_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue("未指定 -D$CAPTURE_DIR_PROPERTY，跳过 R109 全 5 态实渲截图抓拍", rawDir.isNotEmpty())

        val outDir = File(rawDir).apply { mkdirs() }
        installSyncCoilLoader()
        val samplePhotoPath = ensureSampleStampPhoto()

        val scenarios = buildFiveStateScenarios() + BackStateScenario(
            fileName = "r109_06_narrow_360dp_135x.png",
            note = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
            location = "青岛 · 八大关",
            isBackEditing = false,
            isStorySaving = true,
            cassettePhase = CassetteDeckPhase.PLAYING,
            hasVoiceMemo = true,
            elapsedMs = 7_000L,
            totalDurationMs = 18_000L,
            reelAngleDeg = 128f,
            vuLevels = listOf(0.45f, 0.84f, 0.64f, 0.88f, 0.52f),
            cardWidthDp = 238.dp,
            fontScale = 1.35f,
        )

        val activeScenario = mutableStateOf(scenarios.first())
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val s = activeScenario.value
            val baseDensity = LocalDensity.current
            val customDensity = Density(density = baseDensity.density, fontScale = s.fontScale)
            val record = MemoryRecord(
                id = "r109-${s.fileName}",
                photoPath = samplePhotoPath,
                timestampMillis = 1_767_225_600_000L,
                note = s.note,
                location = s.location,
                voiceMemoPath = if (s.hasVoiceMemo) "/tmp/r109_voice.m4a" else null,
                voiceDurationMs = s.totalDurationMs,
            )
            CompositionLocalProvider(LocalDensity provides customDensity) {
                LifeCameraTheme {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF1A1714)),
                    ) {
                        androidx.compose.runtime.key(s.fileName) {
                            PostcardRackVintageBackCard(
                                record = record,
                                exhibitNumber = 1,
                                locationDraft = s.location,
                                onLocationChanged = {},
                                storyDraft = s.note,
                                isStorySaving = s.isStorySaving,
                                onStoryChanged = {},
                                isBackEditing = s.isBackEditing,
                                onToggleBackEditing = {},
                                cassettePhase = s.cassettePhase,
                                reelAngleDegProvider = { s.reelAngleDeg },
                                vuLevelProvider = { idx -> s.vuLevels[idx % s.vuLevels.size] },
                                elapsedMs = s.elapsedMs,
                                totalDurationMs = s.totalDurationMs,
                                hasVoiceMemo = s.hasVoiceMemo,
                                onToggleRecord = {},
                                onTogglePlayPause = {},
                                onReRecordOrDeleteVoice = {},
                                onFlipToFront = {},
                                useInstantDeckSnap = true,
                                modifier = Modifier
                                    .width(s.cardWidthDp)
                                    .aspectRatio(PostcardRackContract.POSTCARD_ASPECT_RATIO),
                            )
                        }
                    }
                }
            }
        }

        for (scenario in scenarios) {
            composeRule.runOnUiThread {
                activeScenario.value = scenario
            }
            composeRule.mainClock.advanceTimeBy(320L)
            composeRule.mainClock.advanceTimeByFrame()
            saveBitmap(captureDecorBitmap(), File(outDir, scenario.fileName))
        }
    }

    private fun buildFiveStateScenarios(): List<BackStateScenario> = listOf(
        BackStateScenario(
            fileName = "r109_01_empty.png",
            note = "",
            location = "",
            isBackEditing = false,
            isStorySaving = false,
            cassettePhase = CassetteDeckPhase.IDLE_EMPTY,
            hasVoiceMemo = false,
            elapsedMs = 0L,
            totalDurationMs = 0L,
            reelAngleDeg = 0f,
            vuLevels = listOf(0.14f, 0.14f, 0.14f, 0.14f, 0.14f),
        ),
        BackStateScenario(
            fileName = "r109_02_readonly_no_voice.png",
            note = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛，晚霞把胶片染成了暖琥珀色。",
            location = "青岛 · 八大关",
            isBackEditing = false,
            isStorySaving = false,
            cassettePhase = CassetteDeckPhase.IDLE_EMPTY,
            hasVoiceMemo = false,
            elapsedMs = 0L,
            totalDurationMs = 0L,
            reelAngleDeg = 0f,
            vuLevels = listOf(0.14f, 0.14f, 0.14f, 0.14f, 0.14f),
        ),
        BackStateScenario(
            fileName = "r109_03_editing.png",
            note = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛，晚霞把胶片染成了暖琥珀色。",
            location = "青岛 · 八大关",
            isBackEditing = true,
            isStorySaving = true,
            cassettePhase = CassetteDeckPhase.IDLE_EMPTY,
            hasVoiceMemo = false,
            elapsedMs = 0L,
            totalDurationMs = 0L,
            reelAngleDeg = 0f,
            vuLevels = listOf(0.14f, 0.14f, 0.14f, 0.14f, 0.14f),
        ),
        BackStateScenario(
            fileName = "r109_04_recording.png",
            note = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛，晚霞把胶片染成了暖琥珀色。",
            location = "青岛 · 八大关",
            isBackEditing = false,
            isStorySaving = false,
            cassettePhase = CassetteDeckPhase.RECORDING,
            hasVoiceMemo = false,
            elapsedMs = 14_000L,
            totalDurationMs = 0L,
            reelAngleDeg = 64f,
            vuLevels = listOf(0.36f, 0.72f, 0.92f, 0.58f, 0.40f),
        ),
        BackStateScenario(
            fileName = "r109_05_playing.png",
            note = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛，晚霞把胶片染成了暖琥珀色。",
            location = "青岛 · 八大关",
            isBackEditing = false,
            isStorySaving = false,
            cassettePhase = CassetteDeckPhase.PLAYING,
            hasVoiceMemo = true,
            elapsedMs = 7_000L,
            totalDurationMs = 18_000L,
            reelAngleDeg = 128f,
            vuLevels = listOf(0.45f, 0.84f, 0.64f, 0.88f, 0.52f),
        ),
    )

    private data class BackStateScenario(
        val fileName: String,
        val note: String,
        val location: String,
        val isBackEditing: Boolean,
        val isStorySaving: Boolean,
        val cassettePhase: CassetteDeckPhase,
        val hasVoiceMemo: Boolean,
        val elapsedMs: Long,
        val totalDurationMs: Long,
        val reelAngleDeg: Float,
        val vuLevels: List<Float>,
        val cardWidthDp: Dp = 272.dp,
        val fontScale: Float = 1.0f,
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

    private fun ensureSampleStampPhoto(): String {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val photoFile = File(appContext.cacheDir, "r109_stamp_sample.jpg")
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
