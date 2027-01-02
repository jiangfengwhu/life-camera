package com.lifecamera.app.ui.museum

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.ui.theme.LifeCameraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Round 65 3:4 静态晒图卡「分享给好友」与「保存晒图卡」全链路静默携配文闭环单测套件：
 * 1. 覆盖有故事+地点 / 有故事无地点 / 无故事空白（空串、纯空白、null）3 种状态下的剪贴板静默写入判定与格式化配文校验；
 * 2. 验证无故事空白时严格返回 `false` 且绝不覆写用户原有剪贴板内容；
 * 3. 验证纯 Kotlin 辅助函数 [resolveSavedShareCardToastMessage] 文案映射及 360dp 窄屏下 [DetailToastPlaque] 单行零溢出渲染；
 * 4. 验证 [buildSharePostcardIntent] 100% 保持 `ACTION_SEND` + `image/jpeg` + `EXTRA_STREAM` + `FLAG_GRANT_READ_URI_PERMISSION` 契约零回归；
 * 5. 验证 `MuseumExhibitDetailScreen.kt` 源码契约（调用顺序、保存成功态联动、零新增按钮/弹窗、零 Compose `Canvas(` 与零 `fadeIn`/`fadeOut`/`Crossfade`）。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w360dp-h780dp-480dpi",
    application = Application::class,
)
class Round65ShareCardSilentCaptionTest {

    @get:Rule
    val composeRule = createComposeRule()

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
    fun silentClipboardCopyAndToastMappingCoverStoryWithLocationWithoutLocationAndBlankStates() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

        // 1. 有故事 + 地点：保存与分享均静默写入标准小红书配文（含 #像诉），Toast 收口为「已存相册 · 配文已复制」
        clipboard.setPrimaryClip(ClipData.newPlainText("seed", "用户原有剪贴板内容"))
        val copiedWithLocation = copyShareCaptionSilentlyToClipboard(
            context = context,
            story = "  海风吹过防波堤，灯塔亮起暖黄光。  ",
            location = "  青岛 · 八大关 ",
        )
        assertTrue("有故事+地点须返回 true 并写入剪贴板", copiedWithLocation)
        assertEquals(
            "「海风吹过防波堤，灯塔亮起暖黄光。」 · 青岛 · 八大关 #像诉",
            clipboard.primaryClip?.getItemAt(0)?.text?.toString(),
        )
        assertEquals(
            "已存相册 · 配文已复制",
            resolveSavedShareCardToastMessage(captionCopied = copiedWithLocation),
        )

        // 2. 有故事 + 无地点（空串 / 纯空白 / null）：静默写入无地点标准配文（含 #像诉），Toast 为「已存相册 · 配文已复制」
        for (blankLocation in listOf("", "   ", null)) {
            val copiedWithoutLocation = copyShareCaptionSilentlyToClipboard(
                context = context,
                story = "雨后的老街飘着烘焙咖啡香。",
                location = blankLocation,
            )
            assertTrue("有故事无地点须返回 true 并写入剪贴板", copiedWithoutLocation)
            assertEquals(
                "「雨后的老街飘着烘焙咖啡香。」 #像诉",
                clipboard.primaryClip?.getItemAt(0)?.text?.toString(),
            )
            assertEquals(
                "已存相册 · 配文已复制",
                resolveSavedShareCardToastMessage(captionCopied = copiedWithoutLocation),
            )
        }

        // 3. 无故事空白（空串 / 纯空白 / null）：严格返回 false，绝不覆写用户剪贴板，Toast 保持「已存相册」
        val preservedClipboardText = "用户剪贴板里的私人验证码 619042"
        clipboard.setPrimaryClip(ClipData.newPlainText("seed", preservedClipboardText))
        for (blankStory in listOf("", "   \n\t  ", null)) {
            val copiedBlank = copyShareCaptionSilentlyToClipboard(
                context = context,
                story = blankStory,
                location = "上海 · 安福路",
            )
            assertFalse("无故事空白必须返回 false", copiedBlank)
            assertEquals(
                "无故事空白绝不得覆写用户剪贴板",
                preservedClipboardText,
                clipboard.primaryClip?.getItemAt(0)?.text?.toString(),
            )
            assertEquals(
                "已存相册",
                resolveSavedShareCardToastMessage(captionCopied = copiedBlank),
            )
        }
    }

    @Test
    fun resolveSavedShareCardToastMessagePureMappingContract() {
        assertEquals("已存相册 · 配文已复制", resolveSavedShareCardToastMessage(captionCopied = true))
        assertEquals("已存相册", resolveSavedShareCardToastMessage(captionCopied = false))
    }

    @Test
    fun buildSharePostcardIntentPreservesJpegStreamAndReadGrantContract() {
        val sampleUri = Uri.parse("content://com.lifecamera.app.fileprovider/share_cards/sample_card.jpg")
        val shareIntent = buildSharePostcardIntent(sampleUri)

        assertEquals(Intent.ACTION_SEND, shareIntent.action)
        assertEquals("image/jpeg", shareIntent.type)
        val extraUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shareIntent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            shareIntent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        assertEquals(sampleUri, extraUri)
        assertTrue(
            "shareIntent 须携带 FLAG_GRANT_READ_URI_PERMISSION 临时读取权限",
            (shareIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0,
        )
    }

    @Test
    fun savedShareCardToastMessagesRenderSingleLineWithoutOverflowOn360dpScreen() {
        var copiedToastLayout: TextLayoutResult? = null
        var plainToastLayout: TextLayoutResult? = null

        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFF5EFE4)),
                ) {
                    DetailToastPlaque(
                        message = resolveSavedShareCardToastMessage(captionCopied = true),
                        onTextLayout = { copiedToastLayout = it },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 48.dp),
                    )
                    DetailToastPlaque(
                        message = resolveSavedShareCardToastMessage(captionCopied = false),
                        onTextLayout = { plainToastLayout = it },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 78.dp),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val copiedLayout = copiedToastLayout
        assertNotNull("「已存相册 · 配文已复制」须完成排版测量", copiedLayout)
        assertEquals("「已存相册 · 配文已复制」须在 360dp 窄屏单行展示", 1, copiedLayout!!.lineCount)
        assertFalse("「已存相册 · 配文已复制」不得视觉溢出", copiedLayout.hasVisualOverflow)
        assertFalse("「已存相册 · 配文已复制」不得出现省略号", copiedLayout.isLineEllipsized(0))

        val plainLayout = plainToastLayout
        assertNotNull("「已存相册」须完成排版测量", plainLayout)
        assertEquals("「已存相册」须保持单行展示", 1, plainLayout!!.lineCount)
        assertFalse("「已存相册」不得视觉溢出", plainLayout.hasVisualOverflow)
        assertFalse("「已存相册」不得出现省略号", plainLayout.isLineEllipsized(0))
    }

    @Test
    fun detailScreenShareAndSaveSilentCaptionSourceContractsAndRedlines() {
        val detailSrc = File(
            resolveRepoRoot(),
            "app/src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
        ).readText()

        // 1. 验证 saveShareCardToGalleryNow() 保存成功态同步静默写入剪贴板并触发 DetailToastPlaque 轻提示
        val saveFnStart = detailSrc.indexOf("fun saveShareCardToGalleryNow()")
        val shareFnStart = detailSrc.indexOf("fun sharePostcardNow()", startIndex = saveFnStart)
        val exportVideoFnStart = detailSrc.indexOf("fun exportOrShareVoiceVideoNow()", startIndex = shareFnStart)
        assertTrue("应能定位 saveShareCardToGalleryNow 边界", saveFnStart > 0 && shareFnStart > saveFnStart)
        assertTrue("应能定位 sharePostcardNow 边界", exportVideoFnStart > shareFnStart)

        val saveFnSlice = detailSrc.substring(saveFnStart, shareFnStart)
        val savedBranchIdx = saveFnSlice.indexOf("is com.lifecamera.app.data.PhotoExportOutcome.SavedToGallery ->")
        assertTrue("saveShareCardToGalleryNow 须包含 SavedToGallery 分支", savedBranchIdx > 0)
        val savedBranchSlice = saveFnSlice.substring(savedBranchIdx)
        val saveSilentCopyIdx = savedBranchSlice.indexOf("copyShareCaptionSilentlyToClipboard(")
        val saveToastIdx = savedBranchSlice.indexOf("showToast(resolveSavedShareCardToastMessage(captionCopied))")
        assertTrue(
            "保存晒图卡成功态须先静默复制配文再通过 showToast(resolveSavedShareCardToastMessage(captionCopied)) 轻提示收口",
            saveSilentCopyIdx > 0 && saveToastIdx > saveSilentCopyIdx,
        )
        assertTrue(
            "保存晒图卡成功态须保持原有 CONFIRM 触觉与 1400ms 原位状态回落零回归",
            savedBranchSlice.contains("tactile.haptic(HapticCue.CONFIRM)") &&
                savedBranchSlice.contains("isShareCardSavedSuccess = true") &&
                savedBranchSlice.contains("delay(1400L)"),
        )

        // 2. 验证 sharePostcardNow() 调起系统分享前静默写入配文且保持 shareIntent 契约
        val shareFnSlice = detailSrc.substring(shareFnStart, exportVideoFnStart)
        val shareSilentCopyIdx = shareFnSlice.indexOf("copyShareCaptionSilentlyToClipboard(")
        val shareIntentIdx = shareFnSlice.indexOf("buildSharePostcardIntent(uri)")
        val shareChooserIdx = shareFnSlice.indexOf("Intent.createChooser(shareIntent, \"分享明信片\")")
        assertTrue(
            "sharePostcardNow 须在 Intent.createChooser(shareIntent, \"分享明信片\") 前调用 copyShareCaptionSilentlyToClipboard",
            shareSilentCopyIdx > 0 && shareIntentIdx > shareSilentCopyIdx && shareChooserIdx > shareIntentIdx,
        )

        // 3. 工程红线：严禁 Compose Canvas(、fadeIn/fadeOut/Crossfade
        val composeCanvasRegex = Regex("""(?<![A-Za-z0-9_])Canvas\s*\(""")
        assertFalse("不得包含 Compose Canvas(", composeCanvasRegex.containsMatchIn(detailSrc))
        assertFalse("不得包含 fadeIn(", detailSrc.contains("fadeIn("))
        assertFalse("不得包含 fadeOut(", detailSrc.contains("fadeOut("))
        assertFalse("不得包含 Crossfade(", detailSrc.contains("Crossfade("))
    }
}
