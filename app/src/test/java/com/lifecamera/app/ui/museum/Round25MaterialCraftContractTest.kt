package com.lifecamera.app.ui.museum

import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第二十五轮（Batch 7 第 1 轮：3D 工业设计与材质工艺冲刺 98.2+ 专项）契约与单元测试：
 * 1. 验证明信片 3D 翻面「纸面动态漫反射扫光（Fresnel Sweep）」纯函数在 0°/90°/180° 严格归零、
 *    45°/135° 达到峰值 0.09f、全程平滑连续，且覆盖层使用 Brush.horizontalGradient + graphicsLayer 延迟驱动零重组；
 * 2. 验证 3D 磁带录音/播放态 LED 指示灯 10.dp 径向机身微光漫散（暖红 #D93B26 / 琥珀 #C58932，峰值 0.32f，graphicsLayer 驱动）；
 * 3. 验证详情页底部「放回架上」深炭墨胶囊 0.65.dp 顶亮底暗微倒角与 06/07/08 全站精密工业件对齐；
 * 4. 验证严守零新增 Compose Canvas、零禁用转场红线及离线 PBR 总资产 < 2 MB。
 */
class Round25MaterialCraftContractTest {

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/java").isDirectory -> cwd
            File(cwd, "app/src/main/java").isDirectory -> File(cwd, "app")
            else -> cwd
        }
    }

    private fun readSource(relativePath: String): String {
        val appRoot = resolveAppRoot()
        val file = File(appRoot, relativePath)
        assertTrue("Expected source file to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    @Test
    fun flipSweepHighlightAlphaIsStrictlyZeroAtCardinalsPeaksAt45And135AndIsContinuous() {
        // 静止态与 90° 硬切瞬间严格为 0f
        assertEquals(0f, computeFlipSweepHighlightAlpha(0f), 0f)
        assertEquals(0f, computeFlipSweepHighlightAlpha(15f), 0f)
        assertEquals(0f, computeFlipSweepHighlightAlpha(75f), 0f)
        assertEquals(0f, computeFlipSweepHighlightAlpha(90f), 0f)
        assertEquals(0f, computeFlipSweepHighlightAlpha(105f), 0f)
        assertEquals(0f, computeFlipSweepHighlightAlpha(165f), 0f)
        assertEquals(0f, computeFlipSweepHighlightAlpha(180f), 0f)

        // 过冲与非有限值安全归零
        assertEquals(0f, computeFlipSweepHighlightAlpha(-18f), 0f)
        assertEquals(0f, computeFlipSweepHighlightAlpha(198f), 0f)
        assertEquals(0f, computeFlipSweepHighlightAlpha(Float.NaN), 0f)
        assertEquals(0f, computeFlipSweepHighlightAlpha(Float.POSITIVE_INFINITY), 0f)

        // 正反翻面中段峰值严格为 0.09f
        assertEquals(0.09f, computeFlipSweepHighlightAlpha(45f), 1e-6f)
        assertEquals(0.09f, computeFlipSweepHighlightAlpha(135f), 1e-6f)

        // 正反对称性与连续性（步长 0.5° 相邻跃变不超过理论导数上界）
        var prevAlpha = computeFlipSweepHighlightAlpha(0f)
        for (step in 1..360) {
            val deg = step * 0.5f
            val curAlpha = computeFlipSweepHighlightAlpha(deg)
            assertTrue("deg=$deg 扫光透明度应落在 0f..0.09f", curAlpha in 0f..0.09f)
            assertTrue(
                "deg=$deg 扫光透明度须平滑连续（delta=${abs(curAlpha - prevAlpha)}）",
                abs(curAlpha - prevAlpha) < 0.004f,
            )
            prevAlpha = curAlpha
        }

        // 横向扫光中心随翻面角在 0.15f..0.85f 平滑掠过，45°/135° 精确居中 0.50f
        assertEquals(0.15f, computeFlipSweepCenterFraction(15f), 1e-6f)
        assertEquals(0.50f, computeFlipSweepCenterFraction(45f), 1e-6f)
        assertEquals(0.85f, computeFlipSweepCenterFraction(75f), 1e-6f)
        assertEquals(0.15f, computeFlipSweepCenterFraction(105f), 1e-6f)
        assertEquals(0.50f, computeFlipSweepCenterFraction(135f), 1e-6f)
        assertEquals(0.85f, computeFlipSweepCenterFraction(165f), 1e-6f)
        assertEquals(0.50f, computeFlipSweepCenterFraction(Float.NaN), 1e-6f)

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "MuseumExhibitDetailScreen 须使用 Brush.horizontalGradient + Color(0xFFFFF9EE) 并在 graphicsLayer 内延迟驱动 Fresnel Sweep",
            detailSrc.contains("Brush.horizontalGradient") &&
                detailSrc.contains("Color(0xFFFFF9EE)") &&
                detailSrc.contains("alpha = computeFlipSweepHighlightAlpha(flipRotationY)") &&
                detailSrc.contains("translationX = (computeFlipSweepCenterFraction(flipRotationY) - 0.5f) * size.width"),
        )
    }

    @Test
    fun cassetteDeckActiveLedHasRadialAmbientGlowDrivenInGraphicsLayer() {
        val backSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")
        assertTrue(
            "PostcardCassetteTapeDeck 顶栏 LED 须仅在 isRecording || isPlaying 时叠加 10.dp 暖红/琥珀径向微光晕并在 graphicsLayer 驱动零重组",
            backSrc.contains("val ledGlowColor = if (isRecording) Color(0xFFD93B26) else Color(0xFFC58932)") &&
                backSrc.contains(".size(10.dp)") &&
                backSrc.contains("Brush.radialGradient") &&
                backSrc.contains("ledGlowColor.copy(alpha = 0.32f)") &&
                backSrc.contains("alpha = if (isRecording) recLedAlphaState.value else 1f"),
        )
    }

    @Test
    fun putBackCapsuleHasDarkCharcoalMicroBevelBorder() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "详情页底部「放回架上」深炭墨胶囊须叠加 0.65.dp 顶亮底暗微倒角（#FFFFFF@0.18f -> #000000@0.32f, CircleShape）",
            detailSrc.contains("0.65.dp") &&
                detailSrc.contains("Color(0xFFFFFFFF).copy(alpha = 0.18f)") &&
                detailSrc.contains("Color(0xFF000000).copy(alpha = 0.32f)") &&
                detailSrc.contains("CircleShape"),
        )
    }

    @Test
    fun round25ModifiedFilesRespectEngineeringRedlinesAndAssetBudget() {
        val composeTargets = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt",
        )
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        composeTargets.forEach { relPath ->
            val src = readSource(relPath)
            assertFalse("$relPath 严禁新增 Compose Canvas", src.contains(forbiddenCanvas))
            assertFalse("$relPath 严禁使用 fadeIn", src.contains(forbiddenFadeIn))
            assertFalse("$relPath 严禁使用 fadeOut", src.contains(forbiddenFadeOut))
            assertFalse("$relPath 严禁使用 Crossfade", src.contains(forbiddenCrossfade))
        }

        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "PBR 总资产体积 (${totalPbrBytes / 1024} KB) 须严格小于 2 MB",
            totalPbrBytes in 1L until 2_000_000L,
        )
    }
}
