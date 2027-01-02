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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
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

/**
 * Round 62（46.dp 极简 PBR 细条磁带机高精微工业材质精雕）单测：
 * 1. 验证 [CassetteWindowLedGlowSpec] 纯 Kotlin 契约（录音暖红 #D93B26 / 播放暖绿 #4CAF72、18.dp、峰值 0.16f、空闲态 0f 与减弱动效态）；
 * 2. 验证 [CassettePrimaryKeyRecessShadowSpec] 纯 Kotlin 契约（1.8.dp 按压下陷键程与 0.08f 凹槽内壁暖暗影收紧）；
 * 3. 验证源码 drawWithCache / graphicsLayer 零重组延迟读取与工程红线（零新增绘制画布、零禁用转场、全仓 PBR < 1.5 MB）；
 * 4. 受 `-DcaptureScreenshotsDir` 门控的 Robolectric Native Graphics 修改前后对比截图抓拍。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round62CassetteWindowGlowAndKeyShadowTest {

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
    fun windowLedGlowSpecMapsRecordingPlayingIdleAndReducedMotionCorrectly() {
        assertEquals(0xFFD93B26L, CassetteWindowLedGlowSpec.RECORDING_GLOW_ARGB)
        assertEquals(0xFF4CAF72L, CassetteWindowLedGlowSpec.PLAYING_GLOW_ARGB)
        assertEquals(18f, CassetteWindowLedGlowSpec.GLOW_WIDTH_DP, 1e-6f)
        assertEquals(0.16f, CassetteWindowLedGlowSpec.PEAK_ALPHA, 1e-6f)

        // 1. 录音态：暖红 #D93B26，随 LED 呼吸脉冲在 0..0.16f 平滑联动
        val recPeak = CassetteWindowLedGlowSpec.resolve(
            phase = CassetteDeckPhase.RECORDING,
            recordingPulseFactor = 1.0f,
            useInstantDeckSnap = false,
        )
        assertEquals(0xFFD93B26L, recPeak.colorArgb)
        assertEquals(18f, recPeak.widthDp, 1e-6f)
        assertEquals(0.16f, recPeak.peakAlpha, 1e-6f)
        assertEquals(0.16f, recPeak.effectiveAlpha, 1e-6f)
        assertTrue(recPeak.isVisible)

        val recMid = CassetteWindowLedGlowSpec.resolve(
            phase = CassetteDeckPhase.RECORDING,
            recordingPulseFactor = 0.5f,
            useInstantDeckSnap = false,
        )
        assertEquals(0.08f, recMid.effectiveAlpha, 1e-6f)
        assertTrue(recMid.isVisible)

        // 2. 录音态 + 系统减弱动效：稳定保持左内壁峰值 0.16f，避免脉冲闪烁
        val recReduced = CassetteWindowLedGlowSpec.resolve(
            phase = CassetteDeckPhase.RECORDING,
            recordingPulseFactor = 0.35f,
            useInstantDeckSnap = true,
        )
        assertEquals(0xFFD93B26L, recReduced.colorArgb)
        assertEquals(0.16f, recReduced.effectiveAlpha, 1e-6f)
        assertTrue(recReduced.isVisible)

        // 3. 录音态越界与非有限脉冲系数安全夹紧
        val recNan = CassetteWindowLedGlowSpec.resolve(
            phase = CassetteDeckPhase.RECORDING,
            recordingPulseFactor = Float.NaN,
            useInstantDeckSnap = false,
        )
        assertEquals(0.16f, recNan.effectiveAlpha, 1e-6f)
        val recOverflow = CassetteWindowLedGlowSpec.resolve(
            phase = CassetteDeckPhase.RECORDING,
            recordingPulseFactor = 3.5f,
            useInstantDeckSnap = false,
        )
        assertEquals(0.16f, recOverflow.effectiveAlpha, 1e-6f)

        // 4. 播放态：暖绿 #4CAF72，稳定峰值 0.16f
        val playing = CassetteWindowLedGlowSpec.resolve(
            phase = CassetteDeckPhase.PLAYING,
            recordingPulseFactor = 0.35f,
            useInstantDeckSnap = false,
        )
        assertEquals(0xFF4CAF72L, playing.colorArgb)
        assertEquals(18f, playing.widthDp, 1e-6f)
        assertEquals(0.16f, playing.effectiveAlpha, 1e-6f)
        assertTrue(playing.isVisible)

        // 5. 空闲 / 暂停 / 权限或异常态：严格返回 0f 且不渲染
        val inactivePhases = listOf(
            CassetteDeckPhase.IDLE_EMPTY,
            CassetteDeckPhase.IDLE_RECORDED,
            CassetteDeckPhase.PAUSED,
            CassetteDeckPhase.PERMISSION_DENIED,
            CassetteDeckPhase.MIC_UNAVAILABLE,
            CassetteDeckPhase.ERROR,
        )
        for (phase in inactivePhases) {
            val state = CassetteWindowLedGlowSpec.resolve(
                phase = phase,
                recordingPulseFactor = 1f,
                useInstantDeckSnap = false,
            )
            assertEquals("非录播态 $phase 有效透明度必须为 0f", 0f, state.effectiveAlpha, 1e-6f)
            assertFalse("非录播态 $phase 不得渲染微光层", state.isVisible)
        }
    }

    @Test
    fun primaryKeyRecessShadowSpecMapsTravelAndTighteningAlphaSafely() {
        assertEquals(1.8f, CassettePrimaryKeyRecessShadowSpec.PRESS_TRAVEL_DP, 1e-6f)
        assertEquals(0.08f, CassettePrimaryKeyRecessShadowSpec.RECESS_SHADOW_MAX_ALPHA, 1e-6f)

        assertEquals(0f, CassettePrimaryKeyRecessShadowSpec.resolveRecessShadowAlpha(0f), 1e-6f)
        assertEquals(0.04f, CassettePrimaryKeyRecessShadowSpec.resolveRecessShadowAlpha(0.5f), 1e-6f)
        assertEquals(0.08f, CassettePrimaryKeyRecessShadowSpec.resolveRecessShadowAlpha(1f), 1e-6f)

        // 越界与非有限值安全边界
        assertEquals(0f, CassettePrimaryKeyRecessShadowSpec.resolveRecessShadowAlpha(-0.5f), 1e-6f)
        assertEquals(0.08f, CassettePrimaryKeyRecessShadowSpec.resolveRecessShadowAlpha(2.0f), 1e-6f)
        assertEquals(0f, CassettePrimaryKeyRecessShadowSpec.resolveRecessShadowAlpha(Float.NaN), 1e-6f)
        assertEquals(0f, CassettePrimaryKeyRecessShadowSpec.resolveRecessShadowAlpha(Float.POSITIVE_INFINITY), 1e-6f)
    }

    @Test
    fun sourceContractVerifiesZeroRecompositionDrawLayersAndRedlines() {
        val deckSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")

        val deckStart = deckSrc.indexOf("private fun PostcardCassetteTapeDeck(")
        val primaryStart = deckSrc.indexOf("private fun CassetteStripPrimaryRoundButton(")
        val reRecordStart = deckSrc.indexOf("private fun CassetteStripReRecordMicroButton(")
        assertTrue(
            "PostcardBackAndCassetteDeck.kt 必须包含 PostcardCassetteTapeDeck 与主控圆钮定义",
            deckStart > 0 && primaryStart > deckStart && reRecordStart > primaryStart,
        )

        val deckBody = deckSrc.substring(deckStart, primaryStart)
        val primaryBody = deckSrc.substring(primaryStart, reRecordStart)

        // 1. 烟熏亚克力窗内壁 LED 侧向微光漫射零重组绘制契约
        assertTrue(
            "PostcardCassetteTapeDeck 须通过 CassetteWindowLedGlowSpec.resolve 与 drawWithCache + onDrawBehind 绘制 18.dp 水平线性微光",
            deckBody.contains("CassetteWindowLedGlowSpec.GLOW_WIDTH_DP.dp") &&
                deckBody.contains("CassetteWindowLedGlowSpec.resolve(") &&
                deckBody.contains("drawWithCache") &&
                deckBody.contains("onDrawBehind") &&
                deckBody.contains("Brush.horizontalGradient("),
        )
        assertFalse(
            "不得在组合阶段直读 recLedAlphaState.value 引发重组",
            deckBody.contains("val recLedAlpha = recLedAlphaState.value"),
        )

        // 2. 实体金属圆键按压凹槽内壁暗影收紧零重组契约
        assertTrue(
            "CassetteStripPrimaryRoundButton 须使用 State<Float> 延迟读取 recessShadowProgressState.value 与 drawWithCache 叠投 0.08f 凹槽暗影",
            primaryBody.contains("val recessShadowProgressState: State<Float> = animateFloatAsState(") &&
                primaryBody.contains("CassettePrimaryKeyRecessShadowSpec.PRESS_TRAVEL_DP.dp") &&
                primaryBody.contains("CassettePrimaryKeyRecessShadowSpec.resolveRecessShadowAlpha(") &&
                primaryBody.contains("recessShadowProgressState.value") &&
                primaryBody.contains("drawWithCache") &&
                primaryBody.contains("onDrawBehind"),
        )

        // 3. 工程红线校验（零新增 Compose 绘制画布、零禁用渐隐转场、全仓 PBR 资产 < 1.5 MB）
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
    fun captureRound62RecordingSnapshotWhenRequested() {
        val rawDir = System.getProperty(CAPTURE_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue("未指定 -D$CAPTURE_DIR_PROPERTY，跳过 Round 62 录音态截图抓拍", rawDir.isNotEmpty())

        val outDir = File(rawDir).apply { mkdirs() }
        installSyncCoilLoader()
        val sampleRecord = MemoryRecord(
            id = "r62-sample-01",
            photoPath = "",
            timestampMillis = 1_767_225_600_000L,
            note = "午后的风吹过阳台，留下一段温和的录音。",
            location = "上海 · 武康路",
            voiceMemoPath = "/tmp/sample.m4a",
            voiceDurationMs = 18_000L,
        )

        renderAndSavePhase(
            record = sampleRecord,
            phase = CassetteDeckPhase.RECORDING,
            hasVoiceMemo = false,
            elapsedMs = 6_000L,
            outDir = outDir,
            fullName = "01_back_recording.png",
            stripName = "02_strip_recording_closeup.png",
        )
    }

    @Test
    fun captureRound62PlayingSnapshotWhenRequested() {
        val rawDir = System.getProperty(CAPTURE_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue("未指定 -D$CAPTURE_DIR_PROPERTY，跳过 Round 62 播放态截图抓拍", rawDir.isNotEmpty())

        val outDir = File(rawDir).apply { mkdirs() }
        installSyncCoilLoader()
        val sampleRecord = MemoryRecord(
            id = "r62-sample-02",
            photoPath = "",
            timestampMillis = 1_767_225_600_000L,
            note = "午后的风吹过阳台，留下一段温和的录音。",
            location = "上海 · 武康路",
            voiceMemoPath = "/tmp/sample.m4a",
            voiceDurationMs = 18_000L,
        )

        renderAndSavePhase(
            record = sampleRecord,
            phase = CassetteDeckPhase.PLAYING,
            hasVoiceMemo = true,
            elapsedMs = 9_000L,
            outDir = outDir,
            fullName = "03_back_playing.png",
            stripName = "04_strip_playing_closeup.png",
        )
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

    private fun renderAndSavePhase(
        record: MemoryRecord,
        phase: CassetteDeckPhase,
        hasVoiceMemo: Boolean,
        elapsedMs: Long,
        outDir: File,
        fullName: String,
        stripName: String,
    ) {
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
                        record = record,
                        exhibitNumber = 7,
                        locationDraft = record.location,
                        onLocationChanged = {},
                        storyDraft = record.note,
                        isStorySaving = false,
                        onStoryChanged = {},
                        isBackEditing = false,
                        onToggleBackEditing = {},
                        cassettePhase = phase,
                        reelAngleDegProvider = { 42f },
                        vuLevelProvider = { idx -> 0.35f + (idx % 5) * 0.14f },
                        elapsedMs = elapsedMs,
                        totalDurationMs = 18_000L,
                        hasVoiceMemo = hasVoiceMemo,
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
