package com.lifecamera.app.ui.museum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Round 43/100（Batch 11 材质 99.95 → 100.0 满分封顶精雕）纯 JVM 契约与数学单元测试：
 * 1. 验证明信片背面邮戳油墨与暖棉纸纤维微融合成契约（`BlendMode.Multiply` + `CompositingStrategy.Offscreen` + `0.86f..0.90f` 吸墨实度）；
 * 2. 验证锯齿邮票 3D 翻面接触微影纯函数：静止 `180°`/`0°` 严格零偏移与 `1.0f` 基准浓度、斜角 `135°`/`225°` 对称微移与轻呼吸、
 *    极端越界及非有限输入安全夹紧；
 * 3. 验证 `MuseumExhibitDetailScreen.kt` 延迟透传 `flipRotationProvider` 零重组接线，以及全仓零新增 `Canvas(` /
 *    零 `fadeIn`/`fadeOut`/`Crossfade` / PBR 总包体 `< 1.5 MB` 工程红线。
 */
class Round43BackPostmarkInkAndStampShadowTest {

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
    fun stampFlipContactShadowIsNeutralAtStaticFrontAndBack() {
        val backRest = PostcardBackStampCraftContract.computeStampFlipContactShadow(180f)
        assertEquals("静止背面 180° 水平投影偏移必须严格为 0", 0f, backRest.offsetXDp, 1e-5f)
        assertEquals("静止背面 180° 阴影浓度倍率必须为 1.0f", 1f, backRest.densityMultiplier, 1e-5f)
        assertEquals("静止背面 180° 主接触影层透明度必须为 1.0f", 1f, backRest.primaryLayerAlpha, 1e-5f)
        assertEquals("静止背面 180° 加深补偿层透明度必须为 0f", 0f, backRest.boostLayerAlpha, 1e-5f)

        val frontRest = PostcardBackStampCraftContract.computeStampFlipContactShadow(0f)
        assertEquals("静止正面 0° 水平投影偏移必须严格为 0", 0f, frontRest.offsetXDp, 1e-5f)
        assertEquals("静止正面 0° 阴影浓度倍率必须为 1.0f", 1f, frontRest.densityMultiplier, 1e-5f)
        assertEquals(1f, frontRest.primaryLayerAlpha, 1e-5f)
        assertEquals(0f, frontRest.boostLayerAlpha, 1e-5f)
    }

    @Test
    fun stampFlipContactShadowShiftsSymmetricallyAtObliqueAngles135And225() {
        val leftOblique = PostcardBackStampCraftContract.computeStampFlipContactShadow(135f)
        val rightOblique = PostcardBackStampCraftContract.computeStampFlipContactShadow(225f)

        val expectedMag = (sin(PI / 4.0) * PostcardBackStampCraftContract.STAMP_SHADOW_MAX_OFFSET_X_DP).toFloat()
        assertEquals("135° 水平投影微移应为 -sin(45°) * 0.6.dp", -expectedMag, leftOblique.offsetXDp, 1e-4f)
        assertEquals("225° 水平投影微移应为 +sin(45°) * 0.6.dp", expectedMag, rightOblique.offsetXDp, 1e-4f)
        assertEquals(
            "135° 与 225° 水平投影微移必须精确对称",
            0f,
            leftOblique.offsetXDp + rightOblique.offsetXDp,
            1e-5f,
        )

        assertTrue("135° 阴影浓度应在 [0.85, 1.0) 柔和减轻", leftOblique.densityMultiplier in 0.85f..0.99f)
        assertTrue("225° 阴影浓度应在 (1.0, 1.15] 柔和加深", rightOblique.densityMultiplier in 1.01f..1.15f)
        assertEquals(
            "135° 与 225° 阴影浓度应关于 1.0f 精确对称",
            2f,
            leftOblique.densityMultiplier + rightOblique.densityMultiplier,
            1e-5f,
        )
        assertEquals(leftOblique.densityMultiplier, leftOblique.primaryLayerAlpha + leftOblique.boostLayerAlpha, 1e-5f)
        assertEquals(rightOblique.densityMultiplier, rightOblique.primaryLayerAlpha + rightOblique.boostLayerAlpha, 1e-5f)
        assertEquals("减淡侧加深补偿层须为 0f", 0f, leftOblique.boostLayerAlpha, 1e-5f)
        assertTrue("加深侧加深补偿层须 > 0f", rightOblique.boostLayerAlpha > 0.05f)

        // 峰值受光角 90° 与 270° 精准触达 ±0.6.dp 与 0.85f / 1.15f
        val peakMin = PostcardBackStampCraftContract.computeStampFlipContactShadow(90f)
        val peakMax = PostcardBackStampCraftContract.computeStampFlipContactShadow(270f)
        assertEquals(-PostcardBackStampCraftContract.STAMP_SHADOW_MAX_OFFSET_X_DP, peakMin.offsetXDp, 1e-5f)
        assertEquals(PostcardBackStampCraftContract.STAMP_SHADOW_MAX_OFFSET_X_DP, peakMax.offsetXDp, 1e-5f)
        assertEquals(PostcardBackStampCraftContract.STAMP_SHADOW_MIN_DENSITY_MULTIPLIER, peakMin.densityMultiplier, 1e-5f)
        assertEquals(PostcardBackStampCraftContract.STAMP_SHADOW_MAX_DENSITY_MULTIPLIER, peakMax.densityMultiplier, 1e-5f)
        assertEquals(0.85f, peakMin.primaryLayerAlpha, 1e-5f)
        assertEquals(0f, peakMin.boostLayerAlpha, 1e-5f)
        assertEquals(1f, peakMax.primaryLayerAlpha, 1e-5f)
        assertEquals(0.15f, peakMax.boostLayerAlpha, 1e-5f)
    }

    @Test
    fun stampFlipContactShadowClampsOutOfBoundsAndNonFiniteInputsSafely() {
        val extremeAngles = listOf(
            -10_000f,
            -720f,
            -198f,
            -18f,
            198f,
            540f,
            12_345f,
            Float.NaN,
            Float.POSITIVE_INFINITY,
            Float.NEGATIVE_INFINITY,
        )
        extremeAngles.forEach { deg ->
            val state = PostcardBackStampCraftContract.computeStampFlipContactShadow(deg)
            assertTrue("offsetXDp 必须有限 (deg=$deg)", state.offsetXDp.isFinite())
            assertTrue("densityMultiplier 必须有限 (deg=$deg)", state.densityMultiplier.isFinite())
            assertTrue("primaryLayerAlpha 必须有限 (deg=$deg)", state.primaryLayerAlpha.isFinite())
            assertTrue("boostLayerAlpha 必须有限 (deg=$deg)", state.boostLayerAlpha.isFinite())
            assertTrue(
                "offsetXDp 必须夹紧在 ±0.6.dp 内 (deg=$deg, got=${state.offsetXDp})",
                abs(state.offsetXDp) <= PostcardBackStampCraftContract.STAMP_SHADOW_MAX_OFFSET_X_DP + 1e-5f,
            )
            assertTrue(
                "densityMultiplier 必须夹紧在 0.85f..1.15f 内 (deg=$deg, got=${state.densityMultiplier})",
                state.densityMultiplier in
                    (PostcardBackStampCraftContract.STAMP_SHADOW_MIN_DENSITY_MULTIPLIER - 1e-5f)..
                    (PostcardBackStampCraftContract.STAMP_SHADOW_MAX_DENSITY_MULTIPLIER + 1e-5f),
            )
            assertTrue(
                "primaryLayerAlpha 必须夹紧在 0f..1f 内 (deg=$deg, got=${state.primaryLayerAlpha})",
                state.primaryLayerAlpha in 0f..1f,
            )
            assertTrue(
                "boostLayerAlpha 必须夹紧在 0f..0.15f 内 (deg=$deg, got=${state.boostLayerAlpha})",
                state.boostLayerAlpha in 0f..(0.15f + 1e-5f),
            )
        }

        // 非有限浮点回退至静止中性态
        val nanState = PostcardBackStampCraftContract.computeStampFlipContactShadow(Float.NaN)
        assertEquals(0f, nanState.offsetXDp, 1e-5f)
        assertEquals(1f, nanState.densityMultiplier, 1e-5f)
        assertEquals(1f, nanState.primaryLayerAlpha, 1e-5f)
        assertEquals(0f, nanState.boostLayerAlpha, 1e-5f)
    }

    @Test
    fun postmarkInkAbsorptionAndDeferredFlipShadowWiringRespectEngineeringRedlines() {
        assertTrue(
            "邮戳吸墨实度必须落在 0.86f..0.90f 区间以兼顾棉纸微融与清晰可读",
            PostcardBackStampCraftContract.POSTMARK_INK_ABSORPTION_ALPHA in 0.86f..0.90f,
        )
        assertEquals(
            "锯齿邮票接触微影基准高度须维持 1.2.dp",
            1.2f,
            PostcardBackStampCraftContract.STAMP_CONTACT_SHADOW_ELEVATION_DP,
            1e-6f,
        )
        assertTrue(
            "邮戳/邮票左右分层切分线必须严格位于锯齿邮票左缘（0.42）左侧，确保白边不被 Multiply 变暗",
            PostcardBackStampCraftContract.POSTMARK_STAMP_SPLIT_FRACTION in 0.40f..0.419f,
        )

        val backCardSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")
        assertTrue(
            "PostcardBackAndCassetteDeck.kt 必须通过 CompositingStrategy.Offscreen + BlendMode.Multiply 实现邮戳油墨棉纸微融",
            backCardSrc.contains("CompositingStrategy.Offscreen") &&
                backCardSrc.contains("BlendMode.Multiply") &&
                backCardSrc.contains("PostcardBackStampCraftContract.POSTMARK_INK_ABSORPTION_ALPHA"),
        )
        assertTrue(
            "PostcardBackAndCassetteDeck.kt 必须在 graphicsLayer 内延迟读取 flipRotationProvider() 驱动邮票接触微影",
            backCardSrc.contains("flipRotationProvider: () -> Float = { 180f }") &&
                backCardSrc.contains("PostcardBackStampCraftContract.computeStampFlipContactShadow(") &&
                backCardSrc.contains("flipRotationDeg = flipRotationProvider()"),
        )

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "MuseumExhibitDetailScreen.kt 必须将 remembered flipRotationProvider 透传至 PostcardRackVintageBackCard（零重组）",
            detailSrc.contains("val flipRotationProvider = remember(activeRecord.id) { { flipRotationAnim.value } }") &&
                detailSrc.contains("flipRotationProvider = flipRotationProvider"),
        )

        // 全仓核心文件零新增 Canvas( / 零 fadeIn / fadeOut / Crossfade 红线
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        listOf(
            "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "src/main/java/com/lifecamera/app/ui/detail/PostcardFlipAndCassetteContract.kt",
        ).forEach { relPath ->
            val src = readSource(relPath)
            assertFalse("$relPath 严禁新增 Compose Canvas(", src.contains(forbiddenCanvas))
            assertFalse("$relPath 严禁使用 fadeIn(", src.contains(forbiddenFadeIn))
            assertFalse("$relPath 严禁使用 fadeOut(", src.contains(forbiddenFadeOut))
            assertFalse("$relPath 严禁使用 Crossfade(", src.contains(forbiddenCrossfade))
        }

        // PBR 总包体 < 1.5 MB 红线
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
