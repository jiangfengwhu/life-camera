package com.lifecamera.app.ui.museum

import com.lifecamera.app.ui.detail.EditorialShareCardRenderer
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round 41/100（Batch 11 — 3:4 晒图卡微距排版、落款配重与磁带双皮肤融合精雕）纯 JVM 契约测试：
 * 1. 验证 `wrapTextAvoidingOrphan` 末行孤字回避算法对 20 字示例句与多行长文均不产生 1~2 字孤字，且不超过最大行宽与最大行数；
 * 2. 验证 `EditorialShareCardRenderer.kt` 故事正文字号 `35f`、字距 `0.02f`、行距倍率 `1.50f`，以及右下角「— 像诉」落款字号 `30f` 与双皮肤透明度 `0.84f`；
 * 3. 验证微缩 PBR 磁带条暖棉纸 `1.5px` 暖褐接触 AO（`#2B2118` @ `0.14f`）与暗房黑胶香槟金顶边高光（`#DEC69E` @ `0.32f`）；
 * 4. 守护工程红线：零新增 Compose `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、全站 PBR 总包体 `< 1.5 MB`，严禁调用 `python3` / `PIL`。
 */
class Round41ShareCardTypographyAndMicroAoContractTest {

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
    fun wrapTextAvoidingOrphanEliminatesOrphanOnSample20CharSentenceAndMultilineText() {
        val sample20 = "傍晚的海风吹过防波堤，远处渡轮拉响了低沉的汽笛。"
        val measureFixed = { s: String -> s.length * 36f }

        // 1. 场景 A：20 字示例句在 928px 宽、35f 等效宽下自然单行完整容纳
        val singleLineResult = EditorialShareCardRenderer.wrapTextAvoidingOrphan(
            text = sample20,
            maxWidth = 928f,
            maxLines = 3,
            measureWidth = { s -> s.length * 35.7f },
        )
        assertEquals("单行可容纳时应直接返回原文不拆行", sample20, singleLineResult)

        // 2. 场景 B：窄行宽（恰好在「汽 / 笛。」处触发 1 字孤字）时，应自动向末行借调字符消除孤字
        val orphanTriggerWidth = 22 * 36f // 22 字宽，原始折行会把「笛。」单字甩到第 2 行
        val balanced20 = EditorialShareCardRenderer.wrapTextAvoidingOrphan(
            text = sample20,
            maxWidth = orphanTriggerWidth,
            maxLines = 3,
            measureWidth = measureFixed,
        )
        val lines20 = balanced20.split('\n')
        assertEquals("应保持 2 行", 2, lines20.size)
        assertTrue(
            "末行有效字数必须 >= 3，绝不出现「笛。」孤字（实际末行=${lines20.last()}）",
            EditorialShareCardRenderer.countEffectiveCharacters(lines20.last()) >= 3,
        )
        assertFalse("末行不得单独为「笛。」", lines20.last() == "笛。")
        lines20.forEach { line ->
            assertTrue("每行宽度不得超过最大行宽（line=$line）", measureFixed(line) <= orphanTriggerWidth)
        }
        assertEquals("折行重组后字符内容必须完整无丢失", sample20, lines20.joinToString(""))

        // 3. 场景 C：三行长文末行原本仅剩 2 字（「汽笛。」），应借调后使末行 >= 3 字且总行数仍 <= 3
        val longStory = "雨后梧桐叶反着光，空气里全是干净的草木香，慢门记录下夜晚电车划过街角的尾灯，远处渡轮拉响了低沉的汽笛。"
        val threeLineWidth = 24 * 36f // 51 字按 24 字折行 => 24 + 24 + 3（其中含标点「。」仅 2 有效字）
        val balancedLong = EditorialShareCardRenderer.wrapTextAvoidingOrphan(
            text = longStory,
            maxWidth = threeLineWidth,
            maxLines = 3,
            measureWidth = measureFixed,
        )
        val longLines = balancedLong.split('\n')
        assertTrue("总行数不得超过 maxLines=3（实际=${longLines.size}）", longLines.size in 2..3)
        assertTrue(
            "三行长文末行有效字符数必须 >= 3（实际末行=${longLines.last()}）",
            EditorialShareCardRenderer.countEffectiveCharacters(longLines.last()) >= 3,
        )
        longLines.forEach { line ->
            assertTrue("三行长文每行宽度不得超过最大行宽", measureFixed(line) <= threeLineWidth)
        }
        assertEquals("长文折行后字符内容必须完整无丢失", longStory, longLines.joinToString(""))

        // 4. 场景 D：超过 maxLines 的超长文案交由 StaticLayout 统一省略号截断，不提前插入硬换行
        val veryLongStory = "一二三四五六七八九十".repeat(6)
        val overflowResult = EditorialShareCardRenderer.wrapTextAvoidingOrphan(
            text = veryLongStory,
            maxWidth = 10 * 36f,
            maxLines = 3,
            measureWidth = measureFixed,
        )
        assertEquals("超过 maxLines 时应返回原文交由 StaticLayout 统一截断", veryLongStory, overflowResult)
    }

    @Test
    fun shareCardRendererAppliesRound41StoryTypographyAndBalancedSignatureWeight() {
        val rendererSrc = readSource("src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt")

        val storyIdx = rendererSrc.indexOf("val storyPaint = TextPaint(")
        assertTrue("应存在 storyPaint 定义", storyIdx > 0)
        val storySnippet = rendererSrc.substring(storyIdx, (storyIdx + 1_100).coerceAtMost(rendererSrc.length))
        assertTrue(
            "故事正文须微调为 textSize = 35f、letterSpacing = 0.02f、行距倍率 1.50f，并接入 wrapTextAvoidingOrphan",
            storySnippet.contains("textSize = 35f") &&
                storySnippet.contains("letterSpacing = 0.02f") &&
                storySnippet.contains("setLineSpacing(0f, 1.50f)") &&
                storySnippet.contains("wrapTextAvoidingOrphan("),
        )

        val sigIdx = rendererSrc.indexOf("val signaturePaint = TextPaint(")
        assertTrue("应存在 signaturePaint 定义", sigIdx > 0)
        val sigSnippet = rendererSrc.substring(sigIdx, (sigIdx + 520).coerceAtMost(rendererSrc.length))
        assertTrue(
            "右下角「— 像诉」落款须微增至 textSize = 30f，且暖棉纸与暗房黑胶双皮肤墨色透明度均加深至 0.84f",
            sigSnippet.contains("textSize = 30f") &&
                sigSnippet.contains("Color.argb((255 * 0.84f).roundToInt(), 0xCB, 0xB8, 0x98)") &&
                sigSnippet.contains("Color.argb((255 * 0.84f).roundToInt(), 0x3E, 0x32, 0x28)"),
        )
    }

    @Test
    fun miniaturePbrCassetteStripIncludesWarmCottonContactAoAndDarkroomChampagneTopHighlight() {
        val rendererSrc = readSource("src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt")
        val stripIdx = rendererSrc.indexOf("private fun drawMiniaturePbrCassetteStrip(")
        val nextFnIdx = rendererSrc.indexOf("private fun drawEditorialShareCard(")
        assertTrue("应存在 drawMiniaturePbrCassetteStrip 函数", stripIdx > 0 && nextFnIdx > stripIdx)
        val stripSnippet = rendererSrc.substring(stripIdx, nextFnIdx)

        assertTrue(
            "暖棉纸（!isDarkroom）须在磁带条正下方补一道 1.5px 暖褐接触 AO（#2B2118 @ 0.14f）",
            stripSnippet.contains("warmCottonContactAoPaint") &&
                stripSnippet.contains("0x2B, 0x21, 0x18") &&
                stripSnippet.contains("0.14f") &&
                stripSnippet.contains("stripRect.bottom + 1.5f"),
        )
        assertTrue(
            "暗房黑胶（isDarkroom）须在磁带条顶边微提香槟金高光描边（#DEC69E @ 0.32f）",
            stripSnippet.contains("darkroomTopHighlightPaint") &&
                stripSnippet.contains("0xDE, 0xC6, 0x9E") &&
                stripSnippet.contains("0.32f"),
        )
    }

    @Test
    fun round41RespectsEngineeringRedlinesAndPbrAssetBudget() {
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertFalse("MuseumExhibitDetailScreen.kt 严禁新增 Compose Canvas(", detailSrc.contains(forbiddenCanvas))
        assertFalse("MuseumExhibitDetailScreen.kt 严禁使用 fadeIn(", detailSrc.contains(forbiddenFadeIn))
        assertFalse("MuseumExhibitDetailScreen.kt 严禁使用 fadeOut(", detailSrc.contains(forbiddenFadeOut))
        assertFalse("MuseumExhibitDetailScreen.kt 严禁使用 Crossfade(", detailSrc.contains(forbiddenCrossfade))

        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全站 PBR 总包体 (${totalPbrBytes / 1024} KB) 须严格 < 1.5 MB",
            totalPbrBytes in 1L until 1_500_000L,
        )
    }
}
