package com.lifecamera.app.ui.museum

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Round 89 留声短片落盘静默携配文与晒图故事引号防套娃/空白净化单测套件：
 * 1. 全覆盖 [resolveSavedVoiceVideoToastMessage] 4 种布尔组合，验证文案去 AI 味且长度 `<= 14` 字；
 * 2. 全覆盖 [sanitizeShareCaptionStory] 与 [formatShareCaptionForClipboard]：
 *    - 普通故事+地点 / 无地点（与 R28 / R49 / R65 完全兼容）；
 *    - 首尾成对 `「…」` / `『…』` / `“…”` 仅剥离最外层避免双引号套娃，单边不成对及多段独立引号原样保留；
 *    - `\r\n` / `\n` 与连续空格折叠为单空格；
 *    - 空串 / `null` / 仅空白 / 仅成对空引号严格返回 `""` 且通过 [copyShareCaptionSilentlyToClipboard] 确认绝不覆写剪贴板；
 * 3. 验证 `MuseumExhibitDetailScreen.kt` 中 `exportOrShareVoiceVideoNow()` 源码契约与工程红线零退化。
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    application = Application::class,
)
class Round89VoiceVideoSaveSilentCaptionTest {

    private fun resolveRepoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(dir, "app/src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").isFile) {
                return dir
            }
            dir = dir.parentFile ?: return dir
        }
        return File(".").absoluteFile
    }

    @Test
    fun resolveSavedVoiceVideoToastMessageCoversAllFourBooleanCombinationsWithin14Chars() {
        val cases = listOf(
            Triple(true, true, "留声短片已存 · 配文已复制"),
            Triple(true, false, "留声短片已存相册，再点可分享"),
            Triple(false, true, "短片已生成 · 配文已复制"),
            Triple(false, false, "留声短片已生成，再点可分享"),
        )
        for ((savedToGallery, captionCopied, expected) in cases) {
            val actual = resolveSavedVoiceVideoToastMessage(
                savedToGallery = savedToGallery,
                captionCopied = captionCopied,
            )
            assertEquals(
                "savedToGallery=$savedToGallery, captionCopied=$captionCopied 文案须精确匹配",
                expected,
                actual,
            )
            assertTrue(
                "轻提示文案「$actual」长度(${actual.length})须 <= 14 字以适配 360dp 窄屏单行不截断",
                actual.length <= 14,
            )
        }
    }

    @Test
    fun sanitizeAndFormatShareCaptionHandlesStandardQuotesWhitespaceAndUnmatchedCases() {
        // 1. 普通故事 + 地点 / 无地点（与 R28 / R49 / R65 完全一致）
        assertEquals(
            "「傍晚的海风吹过防波堤」 · 青岛 · 八大关 #像诉",
            formatShareCaptionForClipboard(
                story = "  傍晚的海风吹过防波堤  ",
                location = "  青岛 · 八大关 ",
            ),
        )
        assertEquals(
            "「雨后的老街飘着烘焙咖啡香。」 #像诉",
            formatShareCaptionForClipboard(
                story = "雨后的老街飘着烘焙咖啡香。",
                location = null,
            ),
        )
        assertEquals(
            "「雨后的老街飘着烘焙咖啡香。」 #像诉",
            formatShareCaptionForClipboard(
                story = "雨后的老街飘着烘焙咖啡香。",
                location = "   ",
            ),
        )

        // 2. 首尾成对「…」/『…』/“…” 剥离最外层防双引号套娃
        assertEquals("海风吹过防波堤", sanitizeShareCaptionStory("「海风吹过防波堤」"))
        assertEquals("海风吹过防波堤", sanitizeShareCaptionStory("『海风吹过防波堤』"))
        assertEquals("海风吹过防波堤", sanitizeShareCaptionStory("“海风吹过防波堤”"))
        assertEquals("海风吹过防波堤", sanitizeShareCaptionStory("  「  海风吹过防波堤  」  "))
        assertEquals(
            "「海风吹过防波堤」 · 青岛 #像诉",
            formatShareCaptionForClipboard(story = "「海风吹过防波堤」", location = "青岛"),
        )
        assertEquals(
            "「海风吹过防波堤」 #像诉",
            formatShareCaptionForClipboard(story = "『海风吹过防波堤』", location = null),
        )
        assertEquals(
            "「海风吹过防波堤」 #像诉",
            formatShareCaptionForClipboard(story = "“海风吹过防波堤”", location = ""),
        )
        // 仅剥离最外层，内层引号原样保留
        assertEquals("「内层引用」", sanitizeShareCaptionStory("「「内层引用」」"))

        // 3. 单边不成对引号、混搭引号与多段独立引号原样保留，不做误裁
        assertEquals("「单边未闭合", sanitizeShareCaptionStory("「单边未闭合"))
        assertEquals("单边未开启」", sanitizeShareCaptionStory("单边未开启」"))
        assertEquals("『单边未闭合", sanitizeShareCaptionStory("『单边未闭合"))
        assertEquals("“单边未闭合", sanitizeShareCaptionStory("“单边未闭合"))
        assertEquals("「左右不匹配』", sanitizeShareCaptionStory("「左右不匹配』"))
        assertEquals("「甲」和「乙」", sanitizeShareCaptionStory("「甲」和「乙」"))
        assertEquals(
            "「「单边未闭合」 #像诉",
            formatShareCaptionForClipboard(story = "「单边未闭合", location = null),
        )

        // 4. 多行 \r\n / \n 与连续空白折叠为单个空格并 trim
        assertEquals(
            "傍晚的海风 吹过防波堤 灯塔亮起",
            sanitizeShareCaptionStory("  傍晚的海风\r\n   吹过防波堤\n\t\t灯塔亮起  "),
        )
        assertEquals(
            "「傍晚的海风 吹过防波堤 灯塔亮起」 · 青岛 #像诉",
            formatShareCaptionForClipboard(
                story = "「傍晚的海风\r\n  吹过防波堤\n   灯塔亮起」",
                location = "青岛",
            ),
        )
    }

    @Test
    fun emptyBlankAndEmptyQuotePairsReturnEmptyAndNeverOverwriteClipboard() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val preserved = "用户剪贴板原有重要文本 9527"
        clipboard.setPrimaryClip(ClipData.newPlainText("seed", preserved))

        val emptyCandidates = listOf(
            null,
            "",
            "   ",
            "\r\n\t  \n",
            "「」",
            "『』",
            "“”",
            "  「   」  ",
            "『\r\n\t』",
            "“  ”",
        )
        for (candidate in emptyCandidates) {
            assertEquals("输入 [$candidate] 净化结果须为空串", "", sanitizeShareCaptionStory(candidate))
            assertEquals(
                "输入 [$candidate] 即使 location 非空也须返回空串",
                "",
                formatShareCaptionForClipboard(story = candidate, location = "青岛 · 八大关"),
            )
            assertFalse(
                "输入 [$candidate] 静默复制须返回 false",
                copyShareCaptionSilentlyToClipboard(
                    context = context,
                    story = candidate,
                    location = "青岛 · 八大关",
                ),
            )
            assertEquals(
                "输入 [$candidate] 绝不得覆写用户剪贴板",
                preserved,
                clipboard.primaryClip?.getItemAt(0)?.text?.toString(),
            )
        }
    }

    @Test
    fun exportOrShareVoiceVideoSuccessBranchSilentCaptionAndRedlineSourceContracts() {
        val detailSrc = File(
            resolveRepoRoot(),
            "app/src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
        ).readText()

        val exportFnStart = detailSrc.indexOf("fun exportOrShareVoiceVideoNow()")
        assertTrue("应能定位 exportOrShareVoiceVideoNow 定义", exportFnStart > 0)
        val exportFnEnd = detailSrc.indexOf("fun toggleVoicePlayback(", startIndex = exportFnStart)
        assertTrue("应能定位 exportOrShareVoiceVideoNow 结束边界", exportFnEnd > exportFnStart)
        val exportFnSlice = detailSrc.substring(exportFnStart, exportFnEnd)

        val successIdx = exportFnSlice.indexOf("is VoiceVideoExportOutcome.Success ->")
        val failedIdx = exportFnSlice.indexOf("is VoiceVideoExportOutcome.Failed ->", startIndex = successIdx)
        assertTrue("应能定位 VoiceVideoExportOutcome.Success 分支边界", successIdx > 0 && failedIdx > successIdx)
        val successSlice = exportFnSlice.substring(successIdx, failedIdx)

        val phaseSavedIdx = successSlice.indexOf("voiceVideoExportPhase = VoiceVideoExportPhase.SAVED")
        val silentCopyIdx = successSlice.indexOf("copyShareCaptionSilentlyToClipboard(")
        val resolveToastIdx = successSlice.indexOf("resolveSavedVoiceVideoToastMessage(")

        assertTrue("Success 分支须先更新 voiceVideoExportPhase = VoiceVideoExportPhase.SAVED", phaseSavedIdx > 0)
        assertTrue(
            "Success 分支须紧随 SAVED 状态静默调用 copyShareCaptionSilentlyToClipboard",
            silentCopyIdx > phaseSavedIdx,
        )
        assertTrue(
            "Success 分支须在静默复制后通过 resolveSavedVoiceVideoToastMessage 收口轻提示",
            resolveToastIdx > silentCopyIdx,
        )

        // 工程红线：零新增 Compose Canvas(、零 fadeIn/fadeOut/Crossfade
        val composeCanvasRegex = Regex("""(?<![A-Za-z0-9_])Canvas\s*\(""")
        assertFalse("不得包含 Compose Canvas(", composeCanvasRegex.containsMatchIn(detailSrc))
        assertFalse("不得包含 fadeIn(", detailSrc.contains("fadeIn("))
        assertFalse("不得包含 fadeOut(", detailSrc.contains("fadeOut("))
        assertFalse("不得包含 Crossfade(", detailSrc.contains("Crossfade("))
    }
}
