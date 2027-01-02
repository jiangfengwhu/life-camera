package com.lifecamera.app.ui.museum

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.detail.EditorialShareCardRenderer
import com.lifecamera.app.ui.detail.ShareCardStyle
import com.lifecamera.app.ui.detail.VoiceVideoExportPhase
import com.lifecamera.app.ui.theme.LifeCameraTheme
import kotlinx.coroutines.runBlocking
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

/**
 * Round 73（3:4 晒图预览卡左下角微缩 PBR 磁带条一触原位试听 + 克制暖琥珀左侧 LED 呼吸微光）单测：
 * 1. 纯 Kotlin 契约单测（热区内外边界、0 宽高/NaN/Infinity 防御、`EXPORTING` 拦截、无语音忽略、无障碍文案）；
 * 2. Robolectric + `createComposeRule()` 交互与零重组回归单测（点磁带条播/停、点非磁带区不误触、左右切肤零冲突、关闭预览/触发导出自动停播、无语音安全忽略）；
 * 3. 静态红线扫描（确认 `MuseumExhibitDetailScreen.kt` 仍保持 0 处 `by animate*AsState`、零新增 `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`）；
 * 4. 受 `-DcaptureScreenshotsDir` 门控的 Before / After 实渲对比截图抓拍。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round73SharePreviewCassetteAuditionTest {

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
    fun auditionSpecAndPureContractVerifyBoundsInvalidInputsExportGuardAndA11yCopy() {
        // 1. 核对 EditorialShareCardRenderer 1080x1440 实渲像素范围完全落于舒适热区之内
        val w = SharePreviewCassetteAuditionSpec.REFERENCE_CANVAS_WIDTH_PX
        val h = SharePreviewCassetteAuditionSpec.REFERENCE_CANVAS_HEIGHT_PX
        assertEquals(1080f, w, 0.001f)
        assertEquals(1440f, h, 0.001f)
        assertEquals(0xFFD89D58.toInt(), SharePreviewCassetteAuditionSpec.LED_GLOW_COLOR_ARGB)
        assertTrue(
            "呼吸透明度上下限须合理递增且严格在 (0, 1]",
            SharePreviewCassetteAuditionSpec.BREATH_ALPHA_MIN > 0f &&
                SharePreviewCassetteAuditionSpec.BREATH_ALPHA_MIN < SharePreviewCassetteAuditionSpec.BREATH_ALPHA_MAX &&
                SharePreviewCassetteAuditionSpec.BREATH_ALPHA_MAX <= 1f,
        )
        assertTrue(
            "降动效静态透明度须位于呼吸区间内",
            SharePreviewCassetteAuditionSpec.REDUCED_MOTION_STATIC_ALPHA in
                SharePreviewCassetteAuditionSpec.BREATH_ALPHA_MIN..SharePreviewCassetteAuditionSpec.BREATH_ALPHA_MAX,
        )

        // 左侧 LED 圆心 (97, 1328) 与微缩磁带条四角 [76..424, 1300..1356] 均须严格命中热区
        val ledX = w * SharePreviewCassetteAuditionSpec.LED_CENTER_X_FRACTION
        val ledY = h * SharePreviewCassetteAuditionSpec.LED_CENTER_Y_FRACTION
        assertEquals(97f, ledX, 0.01f)
        assertEquals(1328f, ledY, 0.01f)
        assertTrue("LED 圆心须命中热区", isTapInsideMiniCassetteStrip(ledX, ledY, w, h))
        assertTrue("微缩磁带条左上角须命中热区", isTapInsideMiniCassetteStrip(76f, 1300f, w, h))
        assertTrue("微缩磁带条右下角须命中热区", isTapInsideMiniCassetteStrip(424f, 1356f, w, h))

        // 2. 热区精确边界测试
        val cardW = 1000f
        val cardH = 1000f
        assertTrue(isTapInsideMiniCassetteStrip(40f, 870f, cardW, cardH))
        assertTrue(isTapInsideMiniCassetteStrip(440f, 970f, cardW, cardH))
        assertTrue(isTapInsideMiniCassetteStrip(240f, 920f, cardW, cardH))

        // 边界外 1px 与卡面非磁带区域一律返回 false
        assertFalse("左边界外不得命中", isTapInsideMiniCassetteStrip(39f, 920f, cardW, cardH))
        assertFalse("右边界外不得命中", isTapInsideMiniCassetteStrip(441f, 920f, cardW, cardH))
        assertFalse("上边界外不得命中", isTapInsideMiniCassetteStrip(240f, 869f, cardW, cardH))
        assertFalse("下边界外不得命中", isTapInsideMiniCassetteStrip(240f, 971f, cardW, cardH))
        assertFalse("照片中央不得命中", isTapInsideMiniCassetteStrip(500f, 400f, cardW, cardH))
        assertFalse("右下「— 像诉」落款区不得命中", isTapInsideMiniCassetteStrip(880f, 920f, cardW, cardH))

        // 3. 严格防御 0 宽高、负宽高、NaN、Infinity
        assertFalse(isTapInsideMiniCassetteStrip(100f, 920f, 0f, cardH))
        assertFalse(isTapInsideMiniCassetteStrip(100f, 920f, cardW, 0f))
        assertFalse(isTapInsideMiniCassetteStrip(100f, 920f, -100f, cardH))
        assertFalse(isTapInsideMiniCassetteStrip(100f, 920f, cardW, -100f))
        assertFalse(isTapInsideMiniCassetteStrip(Float.NaN, 920f, cardW, cardH))
        assertFalse(isTapInsideMiniCassetteStrip(100f, Float.NaN, cardW, cardH))
        assertFalse(isTapInsideMiniCassetteStrip(100f, 920f, Float.NaN, cardH))
        assertFalse(isTapInsideMiniCassetteStrip(100f, 920f, cardW, Float.POSITIVE_INFINITY))
        assertFalse(isTapInsideMiniCassetteStrip(Float.NEGATIVE_INFINITY, 920f, cardW, cardH))

        // 4. canAuditionSharePreview：仅当有语音且非 EXPORTING 态允许响应
        assertTrue(canAuditionSharePreview(hasVoiceMemo = true, exportPhase = VoiceVideoExportPhase.IDLE))
        assertTrue(canAuditionSharePreview(hasVoiceMemo = true, exportPhase = VoiceVideoExportPhase.SAVED))
        assertFalse(canAuditionSharePreview(hasVoiceMemo = true, exportPhase = VoiceVideoExportPhase.EXPORTING))
        assertFalse(canAuditionSharePreview(hasVoiceMemo = false, exportPhase = VoiceVideoExportPhase.IDLE))
        assertFalse(canAuditionSharePreview(hasVoiceMemo = false, exportPhase = VoiceVideoExportPhase.SAVED))
        assertFalse(canAuditionSharePreview(hasVoiceMemo = false, exportPhase = VoiceVideoExportPhase.EXPORTING))

        // 5. 无障碍语义文案校验
        val idleDesc = resolveSharePreviewCassetteAuditionContentDescription(isAuditionPlaying = false)
        val playingDesc = resolveSharePreviewCassetteAuditionContentDescription(isAuditionPlaying = true)
        assertTrue("未播放态无障碍文案须提示试听", idleDesc.contains("试听"))
        assertTrue("播放态无障碍文案须提示暂停", playingDesc.contains("暂停"))
        assertTrue("播放态与未播放态无障碍文案须有区分", idleDesc != playingDesc)
    }

    @Test
    fun composeInteractionVerifiesTapAuditionNonStripSafetySwipeCoexistenceAutoStopAndZeroRecomp() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        val sampleBitmap = buildLightweightCardBitmap()

        var isOverlayMounted by mutableStateOf(true)
        var hasVoiceMemo by mutableStateOf(true)
        var isAuditionPlaying by mutableStateOf(false)
        var exportPhase by mutableStateOf(VoiceVideoExportPhase.IDLE)
        var selectedStyle by mutableStateOf(ShareCardStyle.WARM_COTTON)
        var toggleCount = 0
        var stopCount = 0
        var dismissCount = 0
        var styleSwitchCount = 0
        var overlayCompositionCount = 0

        try {
            composeRule.mainClock.autoAdvance = false
            composeRule.setContent {
                LifeCameraTheme {
                    if (isOverlayMounted) {
                        ShareCardPreviewOverlayForTest(
                            previewBitmap = sampleBitmap,
                            selectedStyle = selectedStyle,
                            story = "傍晚的巷口吹来一阵温暖的海风。",
                            location = "青岛 · 八大关",
                            hasVoiceMemo = hasVoiceMemo,
                            isAuditionPlaying = isAuditionPlaying,
                            voiceVideoExportPhase = exportPhase,
                            voiceVideoExportProgress = if (exportPhase == VoiceVideoExportPhase.SAVED) 1f else 0.4f,
                            tactile = tactile,
                            motionPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(1f),
                            onSelectStyle = { next ->
                                styleSwitchCount++
                                selectedStyle = next
                            },
                            onDismiss = { dismissCount++ },
                            onToggleVoiceAudition = {
                                toggleCount++
                                isAuditionPlaying = !isAuditionPlaying
                            },
                            onStopVoiceAudition = {
                                stopCount++
                                isAuditionPlaying = false
                            },
                            onOverlayComposed = { overlayCompositionCount++ },
                        )
                    }
                }
            }
            composeRule.mainClock.advanceTimeBy(120L)
            composeRule.mainClock.advanceTimeByFrame()

            val cardNode = composeRule
                .onAllNodesWithContentDescription("3:4 双面明信片晒图成片预览")[0]
            val cardBounds = cardNode.fetchSemanticsNode().boundsInRoot
            assertTrue("预览卡须有有效渲染尺寸", cardBounds.width > 100f && cardBounds.height > 100f)

            // 1. 点击微缩磁带条热区：切换至播放态，且不误触发外层暗幕关闭
            val miniStripTap = Offset(
                x = cardBounds.left + cardBounds.width * 0.22f,
                y = cardBounds.top + cardBounds.height * 0.92f,
            )
            composeRule.onRoot().performTouchInput { click(miniStripTap) }
            composeRule.mainClock.advanceTimeBy(64L)
            composeRule.mainClock.advanceTimeByFrame()
            assertEquals("点击微缩磁带区须触发试听播放", 1, toggleCount)
            assertTrue("点击微缩磁带区后须进入播放态", isAuditionPlaying)
            assertEquals("点击微缩磁带区绝不可误触发暗幕收起", 0, dismissCount)

            // 2. 暖琥珀 LED 呼吸微光帧推进：验证零组合期重组
            val compsAfterPlayingSettled = overlayCompositionCount
            repeat(12) {
                composeRule.mainClock.advanceTimeBy(120L)
                composeRule.mainClock.advanceTimeByFrame()
            }
            assertEquals(
                "LED 呼吸微光动画期间 ShareCardPreviewOverlay 重组增量须严格为 0",
                compsAfterPlayingSettled,
                overlayCompositionCount,
            )

            // 3. 点击卡片非磁带区域（照片中心、右下落款区）：不误触音频也不收起暗幕
            val photoCenterTap = Offset(
                x = cardBounds.left + cardBounds.width * 0.50f,
                y = cardBounds.top + cardBounds.height * 0.42f,
            )
            val signatureTap = Offset(
                x = cardBounds.left + cardBounds.width * 0.86f,
                y = cardBounds.top + cardBounds.height * 0.92f,
            )
            composeRule.onRoot().performTouchInput { click(photoCenterTap) }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onRoot().performTouchInput { click(signatureTap) }
            composeRule.mainClock.advanceTimeByFrame()
            assertEquals("点击照片中心与右下落款区绝不可误触音频切换", 1, toggleCount)
            assertTrue("点击非磁带区后播放态保持不变", isAuditionPlaying)
            assertEquals("点击卡片非磁带区绝不可穿透收起暗幕", 0, dismissCount)

            // 4. 卡片左右轻滑切皮肤零冲突：仍可顺滑切肤且不误触音频
            composeRule.onRoot().performTouchInput {
                swipeLeft(
                    startX = cardBounds.right - 24f,
                    endX = cardBounds.left + 24f,
                    durationMillis = 180L,
                )
            }
            composeRule.mainClock.advanceTimeBy(180L)
            composeRule.mainClock.advanceTimeByFrame()
            assertTrue("卡片左右轻滑须继续触发皮肤切换", styleSwitchCount >= 1)
            assertEquals("左右轻滑切肤绝不可误触微缩磁带试听", 1, toggleCount)

            // 5. 再次点击微缩磁带条热区：暂停播放
            composeRule.onRoot().performTouchInput { click(miniStripTap) }
            composeRule.mainClock.advanceTimeByFrame()
            assertEquals("再次点击微缩磁带区须切换暂停", 2, toggleCount)
            assertFalse("二次点击后须退出播放态", isAuditionPlaying)

            // 6. 恢复播放后进入 EXPORTING 态：须自动停播，且导出期间点击磁带条被严格拦截
            composeRule.onRoot().performTouchInput { click(miniStripTap) }
            composeRule.mainClock.advanceTimeByFrame()
            assertTrue(isAuditionPlaying)
            exportPhase = VoiceVideoExportPhase.EXPORTING
            composeRule.mainClock.advanceTimeBy(64L)
            composeRule.mainClock.advanceTimeByFrame()
            assertEquals("进入 EXPORTING 态须自动停播防串音", 1, stopCount)
            assertFalse("自动停播后播放态须归零", isAuditionPlaying)

            composeRule.onRoot().performTouchInput { click(miniStripTap) }
            composeRule.mainClock.advanceTimeByFrame()
            assertEquals("EXPORTING 期间点击微缩磁带条须被拦截", 3, toggleCount)

            // 7. 恢复 IDLE 再次播起后卸载预览浮层（模拟关闭预览）：onDispose 须自动停播
            exportPhase = VoiceVideoExportPhase.IDLE
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onRoot().performTouchInput { click(miniStripTap) }
            composeRule.mainClock.advanceTimeByFrame()
            assertTrue(isAuditionPlaying)
            isOverlayMounted = false
            composeRule.mainClock.advanceTimeByFrame()
            assertEquals("关闭预览卸载浮层须自动停播防泄露", 2, stopCount)
            assertFalse(isAuditionPlaying)

            // 8. 无语音状态重新挂载：点击微缩磁带条位置安全忽略
            hasVoiceMemo = false
            isOverlayMounted = true
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onRoot().performTouchInput { click(miniStripTap) }
            composeRule.mainClock.advanceTimeByFrame()
            assertEquals("无语音明信片点击微缩磁带位置须安全忽略", 4, toggleCount)
            assertFalse(isAuditionPlaying)
        } finally {
            if (!sampleBitmap.isRecycled) sampleBitmap.recycle()
        }
    }

    @Test
    fun staticRedlineAuditPassesOnMuseumExhibitDetailScreen() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")

        // 1. 严格 0 处组合期 by animate*AsState 委托
        val delegateRegex = Regex("""by\s+animate(?:Float|Dp|Color|Int|Offset)AsState\s*\(""")
        val delegateMatches = delegateRegex.findAll(detailSrc).map { it.value }.toList()
        assertEquals(
            "MuseumExhibitDetailScreen.kt 须保持 0 处 by animate*AsState 委托，当前残留：$delegateMatches",
            0,
            delegateMatches.size,
        )

        // 2. 零新增 Compose Canvas(、零 fadeIn / fadeOut / Crossfade
        assertFalse("不得包含 androidx.compose.foundation.Canvas", detailSrc.contains("androidx.compose.foundation.Canvas"))
        assertFalse("不得包含 Compose Canvas(", detailSrc.contains("Canvas("))
        assertFalse("不得包含 fadeIn(", detailSrc.contains("fadeIn("))
        assertFalse("不得包含 fadeOut(", detailSrc.contains("fadeOut("))
        assertFalse("不得包含 Crossfade(", detailSrc.contains("Crossfade("))

        // 3. 核验音频手感与生命周期防串音收口接入
        assertTrue(
            "原位试听须接入 MechanicalSound.VELVET_LATCH 与 HapticCue.CLICK 及 0.50f 音量契约",
            detailSrc.contains("AUDITION_LATCH_SOUND_VOLUME: Float = 0.50f") &&
                detailSrc.contains("volume = SharePreviewCassetteAuditionSpec.AUDITION_LATCH_SOUND_VOLUME") &&
                detailSrc.contains("stopSharePreviewAuditionIfPlaying()"),
        )
        assertTrue(
            "须通过 LifecycleEventObserver 在 ON_PAUSE / ON_STOP 时自动停播防后台串音",
            detailSrc.contains("LifecycleEventObserver") &&
                detailSrc.contains("Lifecycle.Event.ON_PAUSE") &&
                detailSrc.contains("Lifecycle.Event.ON_STOP"),
        )

        // 4. 确认 0 KB 新增 PBR 资产（全仓仍严格 < 1.5 MB）
        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val pbrBytes = drawableDir.listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() } ?: 0L
        assertTrue("全仓 PBR 资产总体积须维持 < 1.5 MB（实测 ${pbrBytes / 1024} KB）", pbrBytes in 1L until 1_500_000L)
    }

    @Test
    fun captureBeforeAfterSharePreviewCassetteAuditionScreenshotsWhenRequested() {
        val captureDirRaw = System.getProperty(CAPTURE_SCREENSHOTS_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue(
            "未指定 -D$CAPTURE_SCREENSHOTS_DIR_PROPERTY，跳过 Round 73 实渲对比图抓拍",
            captureDirRaw.isNotEmpty(),
        )
        val outDir = File(captureDirRaw).apply { mkdirs() }
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        val tempPhotoFile = createSamplePhotoJpegFile(appContext)
        val renderedCardBitmap = runBlocking {
            EditorialShareCardRenderer.renderOrGetCachedShareCardBitmap(
                context = appContext,
                photoPath = tempPhotoFile.absolutePath,
                recordId = "r73_screenshot_preview",
                title = "傍晚的防波堤吹来温柔海风，远处渡轮拉响了低沉汽笛。",
                timestampMillis = 1_767_321_600_000L,
                exifSnapshot = null,
                location = "青岛 · 八大关",
                hasVoiceMemo = true,
                voiceDurationMs = 14_000L,
                style = ShareCardStyle.WARM_COTTON,
                cardIndex = 12,
            )
        } ?: buildLightweightCardBitmap()

        var isAuditionPlaying by mutableStateOf(false)
        try {
            composeRule.mainClock.autoAdvance = true
            composeRule.setContent {
                LifeCameraTheme {
                    ShareCardPreviewOverlayForTest(
                        previewBitmap = renderedCardBitmap,
                        selectedStyle = ShareCardStyle.WARM_COTTON,
                        story = "傍晚的防波堤吹来温柔海风，远处渡轮拉响了低沉汽笛。",
                        location = "青岛 · 八大关",
                        hasVoiceMemo = true,
                        isAuditionPlaying = isAuditionPlaying,
                        voiceVideoExportPhase = VoiceVideoExportPhase.IDLE,
                        voiceVideoExportProgress = 0f,
                        tactile = tactile,
                        motionPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f),
                    )
                }
            }
            composeRule.waitForIdle()

            // Before: 静置态 3:4 晒图预览
            captureDecorViewPng(File(outDir, "r73_before_share_preview_idle.png"))

            // After: 试听态（微缩磁带条左侧暖琥珀 LED 微光点亮）
            isAuditionPlaying = true
            composeRule.waitForIdle()
            captureDecorViewPng(File(outDir, "r73_after_share_preview_auditioning.png"))
        } finally {
            tempPhotoFile.delete()
        }
    }

    private fun captureDecorViewPng(outFile: File) {
        val androidRule = composeRule as? AndroidComposeTestRule<*, *>
        assertNotNull("应可获取 Activity 根视图用于抓拍", androidRule)
        composeRule.runOnIdle {
            val decorView = androidRule!!.activity.window.decorView
            val w = decorView.width.coerceAtLeast(1)
            val h = decorView.height.coerceAtLeast(1)
            val shot = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            try {
                decorView.draw(AndroidCanvas(shot))
                FileOutputStream(outFile).use { stream ->
                    shot.compress(Bitmap.CompressFormat.PNG, 100, stream)
                }
            } finally {
                shot.recycle()
            }
        }
    }

    private fun createSamplePhotoJpegFile(context: Application): File {
        val bmp = Bitmap.createBitmap(960, 720, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(bmp)
        val skyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                0f,
                460f,
                AndroidColor.parseColor("#E8C49A"),
                AndroidColor.parseColor("#C78B63"),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, 960f, 460f, skyPaint)
        val seaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                460f,
                0f,
                720f,
                AndroidColor.parseColor("#4B5B6B"),
                AndroidColor.parseColor("#2A343E"),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 460f, 960f, 720f, seaPaint)
        val sunPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#FFF0CC")
        }
        canvas.drawCircle(680f, 240f, 56f, sunPaint)
        val outFile = File(context.cacheDir, "r73_sample_photo.jpg")
        FileOutputStream(outFile).use { stream ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, stream)
        }
        bmp.recycle()
        return outFile
    }

    private fun buildLightweightCardBitmap(): Bitmap {
        val bmp = Bitmap.createBitmap(360, 480, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(bmp)
        canvas.drawColor(AndroidColor.parseColor("#F5EFE6"))
        return bmp
    }

    companion object {
        const val CAPTURE_SCREENSHOTS_DIR_PROPERTY: String = "captureScreenshotsDir"
    }
}
