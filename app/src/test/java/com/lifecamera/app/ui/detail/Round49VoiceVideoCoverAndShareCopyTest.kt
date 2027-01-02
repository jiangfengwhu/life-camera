package com.lifecamera.app.ui.detail

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.ui.museum.copyShareCaptionSilentlyToClipboard
import com.lifecamera.app.ui.museum.formatShareCaptionForClipboard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Round 49 留声短片「高转化首帧封面」+「✓ 点此分享」静默携配文 + 两段式硬件触觉与确认微弹单测套件：
 * 1. 验证 [VoicePostcardVideoSpec.computeFrameParams] 第 0 帧封面态（`elapsedMs == voiceDurationMs`、`ledPulseAlpha >= 0.80f`、自然初始卷轴角），
 *    第 1 帧起从接近 `0` 单调递增至 `voiceDurationMs`，末尾 7 帧定格余韵不变，全片 `ptsUs` 严格单调递增；
 * 2. 验证有故事明信片点「✓ 点此分享」前通过 [copyShareCaptionSilentlyToClipboard] 静默写入标准小红书配文，
 *    无故事文案时不覆写用户剪贴板；
 * 3. 验证「▶ 留声短片」触觉（启动 `HapticCue.TICK`、成功 `HapticCue.CONFIRM`）与 `1.0f -> 1.03f -> 1.0f` 确认微弹源码契约与全局红线。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class Round49VoiceVideoCoverAndShareCopyTest {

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

    @Test
    fun coverFrame0ShowsFullDurationAndWarmAmberLedWhileSubsequentFramesRampMonotonically() {
        for (rawDurationMs in listOf(1_500L, 14_000L)) {
            val voiceDurationMs = VoicePostcardVideoSpec.clampDurationMs(rawDurationMs)
            val activeFrames = VoicePostcardVideoSpec.computeActiveFrames(rawDurationMs)
            val outroFrames = VoicePostcardVideoSpec.computeOutroHoldFrames()
            val totalFrames = VoicePostcardVideoSpec.computeTotalFrames(rawDurationMs)

            assertEquals("末尾余韵尾帧须保持 7 帧不变", 7, outroFrames)
            assertEquals("总帧数契约不得改变", activeFrames + outroFrames, totalFrames)

            // 1. 第 0 帧：高转化首帧封面
            val coverFrame = VoicePostcardVideoSpec.computeFrameParams(
                frameIndex = 0,
                totalFrames = totalFrames,
                durationMs = rawDurationMs,
            )
            assertTrue("第 0 帧须标记 isCoverFrame == true", coverFrame.isCoverFrame)
            assertFalse("第 0 帧不得标记为余韵尾帧", coverFrame.isOutroHoldFrame)
            assertEquals("第 0 帧 elapsedMs 必须显示真实夹紧语音总时长", voiceDurationMs, coverFrame.elapsedMs)
            assertTrue(
                "第 0 帧暖琥珀 LED 须保持柔和微亮 >= 0.80f（实测 ${coverFrame.ledPulseAlpha}）",
                coverFrame.ledPulseAlpha >= 0.80f &&
                    coverFrame.ledPulseAlpha <= VoicePostcardVideoSpec.LED_MAX_ALPHA,
            )
            assertEquals("第 0 帧左卷轴须处于自然初始角 0°", 0f, coverFrame.leftReelAngleDeg, 0.0001f)
            assertEquals(
                "第 0 帧右卷轴须保持 28° 自然机械错位角",
                VoicePostcardVideoSpec.RIGHT_REEL_BASE_OFFSET_DEG,
                coverFrame.rightReelAngleDeg,
                0.0001f,
            )
            assertEquals("第 0 帧 PTS 须为 0us", 0L, coverFrame.ptsUs)

            // 2. 第 1 帧起从接近 0 单调递增至 voiceDurationMs，末尾 7 帧定格余韵，全片 ptsUs 严格单调
            val frame1 = VoicePostcardVideoSpec.computeFrameParams(
                frameIndex = 1,
                totalFrames = totalFrames,
                durationMs = rawDurationMs,
            )
            assertFalse("第 1 帧 isCoverFrame 须为 false", frame1.isCoverFrame)
            assertTrue(
                "第 1 帧 elapsedMs 须从接近 0 开始（实测 ${frame1.elapsedMs}ms）",
                frame1.elapsedMs in 1L..100L,
            )
            assertEquals(
                "第 1 帧时间格式化显示为 00:00",
                "00:00",
                EditorialShareCardRenderer.formatMiniCassetteElapsed(frame1.elapsedMs),
            )

            var prevPtsUs = coverFrame.ptsUs
            var prevActiveElapsedMs = -1L
            var prevActiveLeftAngle = coverFrame.leftReelAngleDeg
            var outroCount = 0

            for (i in 1 until totalFrames) {
                val frame = VoicePostcardVideoSpec.computeFrameParams(
                    frameIndex = i,
                    totalFrames = totalFrames,
                    durationMs = rawDurationMs,
                )
                assertFalse("仅第 0 帧可为封面帧（frame=$i）", frame.isCoverFrame)
                assertTrue("全片 ptsUs 必须严格单调递增（frame=$i）", frame.ptsUs > prevPtsUs)
                prevPtsUs = frame.ptsUs

                if (i < activeFrames) {
                    assertFalse("常规帧 isOutroHoldFrame 须为 false（frame=$i）", frame.isOutroHoldFrame)
                    assertTrue(
                        "第 1 帧起常规帧 elapsedMs 须单调非递减（frame=$i）",
                        frame.elapsedMs >= prevActiveElapsedMs,
                    )
                    assertTrue(
                        "第 1 帧起常规帧 elapsedMs 不得超过总语音时长（frame=$i）",
                        frame.elapsedMs <= voiceDurationMs,
                    )
                    assertTrue(
                        "第 1 帧起常规帧左卷轴须严格单调转动（frame=$i）",
                        frame.leftReelAngleDeg > prevActiveLeftAngle,
                    )
                    prevActiveElapsedMs = frame.elapsedMs
                    prevActiveLeftAngle = frame.leftReelAngleDeg
                } else {
                    outroCount++
                    assertTrue("末尾 7 帧须为余韵尾帧（frame=$i）", frame.isOutroHoldFrame)
                    assertEquals("余韵尾帧 elapsedMs 定格在总语音时长", voiceDurationMs, frame.elapsedMs)
                    assertEquals(
                        "余韵尾帧 LED 保持定格亮度",
                        VoicePostcardVideoSpec.OUTRO_HOLD_LED_ALPHA,
                        frame.ledPulseAlpha,
                        0.0001f,
                    )
                }
            }
            assertEquals("末尾余韵尾帧数量须严格保持 7 帧", 7, outroCount)
            assertTrue(
                "末常规帧 elapsedMs 须逼近总语音时长（实测 $prevActiveElapsedMs / $voiceDurationMs）",
                prevActiveElapsedMs >= voiceDurationMs - 100L,
            )
        }
    }

    @Test
    fun silentShareCaptionCopiesFormattedXiaohongshuTextAndPreservesClipboardWhenStoryIsBlank() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

        // 1. 有故事且有地点：自动静默写入标准小红书配文，与「复制配文」100% 同源
        clipboard.setPrimaryClip(ClipData.newPlainText("seed", "用户原有剪贴板文本"))
        val copiedWithLocation = copyShareCaptionSilentlyToClipboard(
            context = context,
            story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
            location = "青岛 · 八大关",
        )
        assertTrue("有故事明信片分享前须静默写入剪贴板", copiedWithLocation)
        assertEquals(
            formatShareCaptionForClipboard(
                story = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。",
                location = "青岛 · 八大关",
            ),
            clipboard.primaryClip?.getItemAt(0)?.text?.toString(),
        )
        assertEquals(
            "「傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。」 · 青岛 · 八大关 #像诉",
            clipboard.primaryClip?.getItemAt(0)?.text?.toString(),
        )

        // 2. 有故事但无地点：静默写入无地点标准小红书配文
        val copiedWithoutLocation = copyShareCaptionSilentlyToClipboard(
            context = context,
            story = "窗外的雨把路灯晕成一片暖黄。",
            location = "   ",
        )
        assertTrue("无地点有故事明信片分享前须静默写入剪贴板", copiedWithoutLocation)
        assertEquals(
            "「窗外的雨把路灯晕成一片暖黄。」 #像诉",
            clipboard.primaryClip?.getItemAt(0)?.text?.toString(),
        )

        // 3. 无故事文案（空串 / 空白 / null）：严禁覆写用户剪贴板
        val preserved = "用户剪贴板里的私人验证码 849201"
        clipboard.setPrimaryClip(ClipData.newPlainText("seed", preserved))
        assertFalse(
            "空故事不得覆写用户剪贴板",
            copyShareCaptionSilentlyToClipboard(context = context, story = "", location = "上海"),
        )
        assertEquals(preserved, clipboard.primaryClip?.getItemAt(0)?.text?.toString())

        assertFalse(
            "纯空白故事不得覆写用户剪贴板",
            copyShareCaptionSilentlyToClipboard(context = context, story = "   \n  ", location = "上海"),
        )
        assertEquals(preserved, clipboard.primaryClip?.getItemAt(0)?.text?.toString())

        assertFalse(
            "null 故事不得覆写用户剪贴板",
            copyShareCaptionSilentlyToClipboard(context = context, story = null, location = "上海"),
        )
        assertEquals(preserved, clipboard.primaryClip?.getItemAt(0)?.text?.toString())
    }

    @Test
    fun voiceVideoShareSilentCopyAndTwoStageHapticsMicroBounceSourceContracts() {
        val repoRoot = resolveRepoRoot()
        val detailSrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
        ).readText()
        val exporterSrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/detail/VoicePostcardVideoExporter.kt",
        ).readText()

        // 1. 「✓ 点此分享」唤起系统分享前静默写入配文（位于 buildShareVideoIntent 之前）
        val exportFnStart = detailSrc.indexOf("fun exportOrShareVoiceVideoNow()")
        assertTrue("应存在 exportOrShareVoiceVideoNow 定义", exportFnStart > 0)
        val exportFnEnd = detailSrc.indexOf("fun toggleVoicePlayback(", startIndex = exportFnStart)
        assertTrue("应能定位 exportOrShareVoiceVideoNow 边界", exportFnEnd > exportFnStart)
        val exportFnSlice = detailSrc.substring(exportFnStart, exportFnEnd)

        val silentCopyIdx = exportFnSlice.indexOf("copyShareCaptionSilentlyToClipboard(")
        val buildShareIdx = exportFnSlice.indexOf("VoicePostcardVideoExporter.buildShareVideoIntent(")
        assertTrue("点击「✓ 点此分享」唤起系统分享前须调用静默携配文", silentCopyIdx > 0 && silentCopyIdx < buildShareIdx)

        // 2. 两段式硬件触觉对齐：压制启动 HapticCue.TICK + 导出落盘成功 HapticCue.CONFIRM
        val exportStartIdx = exportFnSlice.indexOf("voiceVideoExportPhase = VoiceVideoExportPhase.EXPORTING")
        assertTrue("应存在导出启动状态切换", exportStartIdx > 0)
        val beforeExportStart = exportFnSlice.substring(0, exportStartIdx)
        assertTrue(
            "点击启动留声短片压制须触发 HapticCue.TICK",
            beforeExportStart.contains("tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.TICK"),
        )
        assertTrue(
            "留声短片导出落盘成功须触发 HapticCue.CONFIRM",
            exportFnSlice.contains("is VoiceVideoExportOutcome.Success ->") &&
                exportFnSlice.contains("tactile.haptic(HapticCue.CONFIRM)"),
        )

        // 3. 与「保存晒图卡」同源的 1.0f -> 1.03f -> 1.0f 确认微弹（通过 extraScaleProvider -> graphicsLayer 零重组）
        val overlayStart = detailSrc.indexOf("private fun ShareCardPreviewOverlay(")
        assertTrue("应存在 ShareCardPreviewOverlay 定义", overlayStart > 0)
        val overlaySlice = detailSrc.substring(overlayStart)
        assertTrue(
            "留声短片导出成功须叠加 1.0f -> 1.03f -> 1.0f 确认微弹并经 extraScaleProvider 延迟读值",
            overlaySlice.contains("val videoSavedBounceScale = remember { Animatable(1f) }") &&
                overlaySlice.contains("LaunchedEffect(isSavedVideo)") &&
                overlaySlice.contains("videoSavedBounceScale.animateTo(\n                                    targetValue = 1.03f") &&
                overlaySlice.contains("extraScaleProvider = { videoSavedBounceScale.value }"),
        )

        // 4. 工程红线：零 Compose Canvas(、零 fadeIn/fadeOut/Crossfade、PBR 资产 < 1.5 MB
        val composeCanvasRegex = Regex("""(?<![A-Za-z0-9_])Canvas\s*\(""")
        for (src in listOf(detailSrc, exporterSrc)) {
            assertFalse("不得包含 Compose Canvas(", composeCanvasRegex.containsMatchIn(src))
            assertFalse("不得包含 fadeIn(", src.contains("fadeIn("))
            assertFalse("不得包含 fadeOut(", src.contains("fadeOut("))
            assertFalse("不得包含 Crossfade(", src.contains("Crossfade("))
        }
        val drawableDir = File(repoRoot, "app/src/main/res/drawable-nodpi")
        val pbrBytes = drawableDir.listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() } ?: 0L
        assertTrue("PBR 资产总体积须维持 < 1.5 MB（实测 ${pbrBytes / 1024} KB）", pbrBytes in 1L until 1_500_000L)
    }
}
