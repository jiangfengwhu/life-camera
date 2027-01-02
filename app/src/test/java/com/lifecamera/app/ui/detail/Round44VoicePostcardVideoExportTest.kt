package com.lifecamera.app.ui.detail

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.VoiceMemoStorage
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.museum.MuseumExhibitDetailScreen
import com.lifecamera.app.ui.museum.MuseumFrameStyle
import com.lifecamera.app.ui.theme.LifeCameraTheme
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
 * Round 44 有声明信片「导出留声短片」MP4 纯 JVM / Robolectric 单测套件：
 * 1. 验证 [VoicePostcardVideoSpec] 3:4 偶数/16倍数分辨率、PTS 单调递增、双卷轴 `1.07x` 差速、LED 呼吸边界与时长夹紧；
 * 2. 验证 [EditorialShareCardRenderer] 动态磁带帧渲染差异（不同 `reelAngleDeg` / `ledPulseAlpha` / `currentElapsedMs` 像素真实变化，
 *    静态区域像素零回归，且 `prepareDynamicShareCardBase` + `renderFrame` 无崩溃）；
 * 3. 验证 UI 契约（无语音不显示「留声短片」、有语音显示「留声短片」、零重组延迟读值、零新增 `Canvas(` / `fadeIn` / `fadeOut` / `Crossfade`）。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round44VoicePostcardVideoExportTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun resolveRepoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(dir, "app/src/main/java/com/lifecamera/app/ui/detail/VoicePostcardVideoExporter.kt").isFile) {
                return dir
            }
            dir = dir.parentFile ?: return dir
        }
        return File(".").absoluteFile
    }

    private fun createSamplePhotoBitmap(): Bitmap {
        return Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.rgb(206, 168, 134))
        }
    }

    @Test
    fun videoSpecEnforces3x4ResolutionDurationClampMonotonicPtsAndDifferentialReels() {
        // 1. 分辨率 3:4 且宽高均为 16 的整数倍（兼容全部 AVC 硬件编码器）
        assertEquals(720, VoicePostcardVideoSpec.VIDEO_WIDTH_PX)
        assertEquals(960, VoicePostcardVideoSpec.VIDEO_HEIGHT_PX)
        assertEquals(
            3f / 4f,
            VoicePostcardVideoSpec.VIDEO_WIDTH_PX.toFloat() / VoicePostcardVideoSpec.VIDEO_HEIGHT_PX.toFloat(),
            0.0001f,
        )
        assertEquals(0, VoicePostcardVideoSpec.VIDEO_WIDTH_PX % 16)
        assertEquals(0, VoicePostcardVideoSpec.VIDEO_HEIGHT_PX % 16)
        assertEquals(24, VoicePostcardVideoSpec.VIDEO_FPS)
        assertTrue(
            "码率应位于 3.5~4.5 Mbps 高清轻量区间",
            VoicePostcardVideoSpec.VIDEO_BITRATE_BPS in 3_500_000..4_500_000,
        )

        // 2. 时长安全夹紧 [3.0s, 60s]（R46 升级至 3.0s 短视频平台 100% 兼容保底）
        assertEquals(3_000L, VoicePostcardVideoSpec.clampDurationMs(0L))
        assertEquals(3_000L, VoicePostcardVideoSpec.clampDurationMs(-500L))
        assertEquals(3_000L, VoicePostcardVideoSpec.clampDurationMs(1_200L))
        assertEquals(14_000L, VoicePostcardVideoSpec.clampDurationMs(14_000L))
        assertEquals(60_000L, VoicePostcardVideoSpec.clampDurationMs(95_000L))

        // 3. 逐帧 PTS 严格单调递增、双卷轴 1.07x 差速、LED 呼吸界限与末尾 0.3s（7 帧）余韵停稳
        val durationMs = 14_000L
        val activeFrames = VoicePostcardVideoSpec.computeActiveFrames(durationMs)
        val outroFrames = VoicePostcardVideoSpec.computeOutroHoldFrames()
        val totalFrames = VoicePostcardVideoSpec.computeTotalFrames(durationMs)
        assertEquals(336, activeFrames)
        assertEquals(7, outroFrames)
        assertEquals(343, totalFrames)

        var prevPtsUs = -1L
        var prevLeftAngle = -1f
        var minLedAlpha = Float.MAX_VALUE
        var maxLedAlpha = Float.MIN_VALUE

        for (i in 0 until totalFrames) {
            val frame = VoicePostcardVideoSpec.computeFrameParams(
                frameIndex = i,
                totalFrames = totalFrames,
                durationMs = durationMs,
            )
            assertTrue("PTS 必须严格单调递增（frame=$i）", frame.ptsUs > prevPtsUs)
            if (!frame.isOutroHoldFrame) {
                assertTrue("常规帧左卷轴角度必须单调递增（frame=$i）", frame.leftReelAngleDeg > prevLeftAngle)
            } else {
                assertTrue("余韵尾帧左卷轴角度须停稳不倒转（frame=$i）", frame.leftReelAngleDeg >= prevLeftAngle)
            }
            assertTrue("elapsedMs 必须在 [0, durationMs] 内", frame.elapsedMs in 0L..durationMs)
            assertEquals(
                "右卷轴须严格保持 28° 初始偏角 + 1.07x 差速",
                VoicePostcardVideoSpec.RIGHT_REEL_BASE_OFFSET_DEG +
                    frame.leftReelAngleDeg * VoicePostcardVideoSpec.RIGHT_REEL_SPEED_MULTIPLIER,
                frame.rightReelAngleDeg,
                0.001f,
            )
            assertTrue(
                "LED 呼吸 alpha 须严格落在 [${VoicePostcardVideoSpec.LED_MIN_ALPHA}, ${VoicePostcardVideoSpec.LED_MAX_ALPHA}]",
                frame.ledPulseAlpha in VoicePostcardVideoSpec.LED_MIN_ALPHA..VoicePostcardVideoSpec.LED_MAX_ALPHA,
            )
            minLedAlpha = minOf(minLedAlpha, frame.ledPulseAlpha)
            maxLedAlpha = maxOf(maxLedAlpha, frame.ledPulseAlpha)
            prevPtsUs = frame.ptsUs
            prevLeftAngle = frame.leftReelAngleDeg
        }

        assertTrue("LED 呼吸光应呈现明显起伏而非静止常量", maxLedAlpha - minLedAlpha > 0.40f)
        assertEquals(1.0f, VoicePostcardVideoSpec.computeLedPulseAlpha(0f), 0.0001f)
        assertEquals(1.0f, VoicePostcardVideoSpec.computeLedPulseAlpha(Float.NaN), 0.0001f)
        assertEquals("00:00", EditorialShareCardRenderer.formatMiniCassetteElapsed(0L))
        assertEquals("00:01", EditorialShareCardRenderer.formatMiniCassetteElapsed(1_000L))
        assertEquals("00:14", EditorialShareCardRenderer.formatMiniCassetteElapsed(14_000L))
        assertEquals("01:05", EditorialShareCardRenderer.formatMiniCassetteElapsed(65_000L))
    }

    @Test
    fun dynamicShareCardFrameRendererProducesDistinctCassettePixelsWhileKeepingStaticAreaStable() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val sourcePhoto = createSamplePhotoBitmap()
        val ts = 1_767_139_200_000L

        try {
            // 1. 静态兼容校验：默认参数 renderFrame 与 renderDoubleSidedEditorialBitmap 像素 100% 一致
            val staticCard = EditorialShareCardRenderer.renderDoubleSidedEditorialBitmap(
                context = context,
                photoBitmap = sourcePhoto,
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                style = ShareCardStyle.WARM_COTTON,
            )
            val defaultFrame = EditorialShareCardRenderer.renderFrame(
                context = context,
                photoBitmap = sourcePhoto,
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                style = ShareCardStyle.WARM_COTTON,
                reelAngleDeg = 0f,
                ledPulseAlpha = 1f,
                currentElapsedMs = null,
            )
            assertEquals(1080, defaultFrame.width)
            assertEquals(1440, defaultFrame.height)
            var staticDiffPixels = 0
            for (y in 0 until 1440 step 8) {
                for (x in 0 until 1080 step 8) {
                    if (staticCard.getPixel(x, y) != defaultFrame.getPixel(x, y)) {
                        staticDiffPixels++
                    }
                }
            }
            assertEquals("默认动态参数渲染须与静态晒图卡 100% 像素零回归", 0, staticDiffPixels)
            staticCard.recycle()
            defaultFrame.recycle()

            // 2. 预渲染底图复用 + 720×960 双帧动态磁带差异验证
            EditorialShareCardRenderer.prepareDynamicShareCardBase(
                context = context,
                photoBitmap = sourcePhoto,
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
                timestampMillis = ts,
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                style = ShareCardStyle.DARKROOM_VINYL,
            ).use { base ->
                EditorialShareCardRenderer.DynamicCassetteBitmapCache.open(context).use { assets ->
                    val frameA = Bitmap.createBitmap(
                        VoicePostcardVideoSpec.VIDEO_WIDTH_PX,
                        VoicePostcardVideoSpec.VIDEO_HEIGHT_PX,
                        Bitmap.Config.ARGB_8888,
                    )
                    val frameB = Bitmap.createBitmap(
                        VoicePostcardVideoSpec.VIDEO_WIDTH_PX,
                        VoicePostcardVideoSpec.VIDEO_HEIGHT_PX,
                        Bitmap.Config.ARGB_8888,
                    )
                    try {
                        EditorialShareCardRenderer.renderFrame(
                            context = context,
                            base = base,
                            targetCanvas = AndroidCanvas(frameA),
                            targetWidthPx = frameA.width,
                            targetHeightPx = frameA.height,
                            reelAngleDeg = 0f,
                            ledPulseAlpha = 1.0f,
                            currentElapsedMs = 1_000L,
                            cachedAssets = assets,
                        )
                        EditorialShareCardRenderer.renderFrame(
                            context = context,
                            base = base,
                            targetCanvas = AndroidCanvas(frameB),
                            targetWidthPx = frameB.width,
                            targetHeightPx = frameB.height,
                            reelAngleDeg = 47f,
                            ledPulseAlpha = 0.52f,
                            currentElapsedMs = 12_000L,
                            cachedAssets = assets,
                        )

                        // 静态区域（顶部背景与照片区 y in 0..600）必须 100% 稳定一致
                        var staticRegionDiff = 0
                        for (y in 0 until 600 step 6) {
                            for (x in 0 until frameA.width step 6) {
                                if (frameA.getPixel(x, y) != frameB.getPixel(x, y)) {
                                    staticRegionDiff++
                                }
                            }
                        }
                        assertEquals("静态底图区域在逐帧旋转磁带时不应产生像素抖动", 0, staticRegionDiff)

                        // 底部微缩磁带条区域（缩放到 720×960 对应坐标）必须产生真实像素变化
                        val scaleX = frameA.width.toFloat() / base.baseBitmap.width.toFloat()
                        val scaleY = frameA.height.toFloat() / base.baseBitmap.height.toFloat()
                        val stripLeft = (base.cassetteStripRect.left * scaleX).toInt().coerceIn(0, frameA.width - 1)
                        val stripTop = (base.cassetteStripRect.top * scaleY).toInt().coerceIn(0, frameA.height - 1)
                        val stripRight = (base.cassetteStripRect.right * scaleX).toInt().coerceIn(stripLeft + 1, frameA.width)
                        val stripBottom = (base.cassetteStripRect.bottom * scaleY).toInt().coerceIn(stripTop + 1, frameA.height)

                        var cassetteDiffPixels = 0
                        for (y in stripTop until stripBottom) {
                            for (x in stripLeft until stripRight) {
                                val pa = frameA.getPixel(x, y)
                                val pb = frameB.getPixel(x, y)
                                val delta = abs(AndroidColor.red(pa) - AndroidColor.red(pb)) +
                                    abs(AndroidColor.green(pa) - AndroidColor.green(pb)) +
                                    abs(AndroidColor.blue(pa) - AndroidColor.blue(pb))
                                if (delta > 6) {
                                    cassetteDiffPixels++
                                }
                            }
                        }
                        assertTrue(
                            "不同旋转角度/LED 呼吸/时间读数下，磁带条区域必须存在显著像素变化（实测 $cassetteDiffPixels px）",
                            cassetteDiffPixels > 80,
                        )
                    } finally {
                        if (!frameA.isRecycled) frameA.recycle()
                        if (!frameB.isRecycled) frameB.recycle()
                    }
                }
            }
        } finally {
            if (!sourcePhoto.isRecycled) sourcePhoto.recycle()
        }
    }

    @Test
    fun shareCardPreviewShowsVoiceVideoEntryOnlyWhenVoiceMemoExists() {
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
        EditorialShareCardRenderer.clearMemoryCache()
        ShareCardStylePreference.clearForTests(appContext)

        val photoFile = File(appContext.cacheDir, "r44_ui_test_photo.jpg")
        val bmp = createSamplePhotoBitmap()
        try {
            FileOutputStream(photoFile).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 90, out) }
        } finally {
            bmp.recycle()
        }

        val voiceDir = VoiceMemoStorage.voiceMemosDirectory(appContext).apply { mkdirs() }
        val voicedId = "r44_voiced_card"
        val voiceFile = VoiceMemoStorage.voiceMemoFile(voiceDir, voicedId).apply {
            writeBytes(ByteArray(256) { (it % 127).toByte() })
        }

        val voicedRecord = MemoryRecord(
            id = voicedId,
            photoPath = photoFile.absolutePath,
            note = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
            location = "青岛 · 八大关",
            timestampMillis = 1_767_139_200_000L,
            voiceMemoPath = voiceFile.absolutePath,
            voiceDurationMs = 14_000L,
        )
        val voicelessRecord = MemoryRecord(
            id = "r44_voiceless_card",
            photoPath = photoFile.absolutePath,
            note = "安福路转角的拿铁拉花，阳光正好落在木桌上。",
            location = "上海 · 安福路",
            timestampMillis = 1_767_139_200_000L,
            voiceMemoPath = null,
            voiceDurationMs = 0L,
        )

        val tactile = TactileEngine(appContext)
        val instantPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        val activeRecordState = androidx.compose.runtime.mutableStateOf(voicelessRecord)

        composeRule.setContent {
            val current = activeRecordState.value
            androidx.compose.runtime.key(current.id) {
                LifeCameraTheme {
                    MuseumExhibitDetailScreen(
                        record = current,
                        exhibitNumber = 1,
                        records = listOf(current),
                        totalExhibitCount = 1,
                        frameStyle = MuseumFrameStyle.WALNUT,
                        tactile = tactile,
                        onSaveRecord = {},
                        onDeleteRecord = {},
                        onNavigateExhibit = {},
                        onBack = {},
                        motionPolicy = instantPolicy,
                    )
                }
            }
        }

        // 1. 无语音明信片打开晒图预览：严禁出现「留声短片」入口
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("分享明信片").performClick()
        composeRule.waitUntil(timeoutMillis = 8_000L) {
            composeRule.onAllNodesWithContentDescription("3:4 双面明信片晒图成片预览")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        assertEquals(
            "无语音明信片晒图预览层不得渲染「留声短片」入口",
            0,
            composeRule.onAllNodesWithContentDescription("导出留声短片").fetchSemanticsNodes().size,
        )

        // 2. 切换至有语音明信片并打开晒图预览：必须优雅出现「留声短片」入口
        composeRule.runOnUiThread {
            activeRecordState.value = voicedRecord
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("分享明信片").performClick()
        composeRule.waitUntil(timeoutMillis = 8_000L) {
            composeRule.onAllNodesWithContentDescription("3:4 双面明信片晒图成片预览")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        assertEquals(
            "有语音明信片晒图预览层须显示「留声短片」入口",
            1,
            composeRule.onAllNodesWithContentDescription("导出留声短片").fetchSemanticsNodes().size,
        )
    }

    @Test
    fun staticRedLineContractsForVoiceVideoExportAreSatisfied() {
        val repoRoot = resolveRepoRoot()
        val exporterSrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/detail/VoicePostcardVideoExporter.kt",
        ).readText()
        val detailSrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
        ).readText()
        val filePathsXml = File(repoRoot, "app/src/main/res/xml/file_paths.xml").readText()

        // 1. 导出器使用原生 MediaCodec + MediaExtractor + MediaMuxer + MediaStore.Video.Media + FileProvider
        assertTrue(exporterSrc.contains("MediaCodec.createEncoderByType"))
        assertTrue(exporterSrc.contains("MediaExtractor"))
        assertTrue(exporterSrc.contains("MediaMuxer"))
        assertTrue(exporterSrc.contains("MediaStore.Video.Media"))
        assertTrue(exporterSrc.contains("FileProvider.getUriForFile"))
        assertTrue(filePathsXml.contains("shared_videos/"))

        // 2. 零 Compose Canvas( 与零 fadeIn / fadeOut / Crossfade
        val composeCanvasRegex = Regex("""(?<![A-Za-z0-9_])Canvas\s*\(""")
        assertFalse("VoicePostcardVideoExporter 不得包含 Compose Canvas(", composeCanvasRegex.containsMatchIn(exporterSrc))
        assertFalse("VoicePostcardVideoExporter 不得包含 fadeIn", exporterSrc.contains("fadeIn("))
        assertFalse("VoicePostcardVideoExporter 不得包含 fadeOut", exporterSrc.contains("fadeOut("))
        assertFalse("VoicePostcardVideoExporter 不得包含 Crossfade", exporterSrc.contains("Crossfade("))

        val overlayStart = detailSrc.indexOf("private fun ShareCardPreviewOverlay(")
        assertTrue(overlayStart > 0)
        val overlaySlice = detailSrc.substring(overlayStart)
        assertFalse("ShareCardPreviewOverlay 不得新增 Compose Canvas(", composeCanvasRegex.containsMatchIn(overlaySlice))
        assertFalse("ShareCardPreviewOverlay 不得引入 fadeIn", overlaySlice.contains("fadeIn("))
        assertFalse("ShareCardPreviewOverlay 不得引入 fadeOut", overlaySlice.contains("fadeOut("))
        assertFalse("ShareCardPreviewOverlay 不得引入 Crossfade", overlaySlice.contains("Crossfade("))
        assertTrue(
            "ShareCardPreviewOverlay 须采用 State<Color> 延迟读值驱动「留声短片」微胶囊着色",
            overlaySlice.contains("val videoTintOverlayState = animateColorAsState") &&
                overlaySlice.contains("capTintOverlayProvider = { videoTintOverlayState.value }"),
        )
        assertTrue(
            "ShareCardPreviewOverlay 须采用 PbrHardwarePillButton（内部 State<Float> + graphicsLayer 零重组按压与两段式触觉）",
            overlaySlice.contains("pressLabel = \"sharePreviewVoiceVideoPressScale\""),
        )
        assertTrue(
            "导出完成须触发两段式触觉确认 HapticCue.CONFIRM",
            detailSrc.contains("is VoiceVideoExportOutcome.Success ->") &&
                detailSrc.contains("tactile.haptic(HapticCue.CONFIRM)"),
        )
    }
}
