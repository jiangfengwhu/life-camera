package com.lifecamera.app.ui.museum

import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PhotoAmbientColorExtractor
import com.lifecamera.app.shaders.PhotoAmbientAuraShader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

class AmbientAuraInterpolationContractTest {

    private val contract = AmbientAuraInterpolationContract

    @Test
    fun srgbLinearAndOklabRoundTripPreservesPrecisionAcrossGamut() {
        val sampleChannels = floatArrayOf(0f, 0.01f, 0.04045f, 0.12f, 0.35f, 0.5f, 0.78f, 1.0f)
        for (c in sampleChannels) {
            val linear = contract.srgbChannelToLinear(c)
            val restored = contract.linearChannelToSrgb(linear)
            assertEquals("sRGB <-> Linear 往返误差应极小 (c=$c)", c, restored, 1e-4f)
        }

        // 非有限值安全回落
        assertEquals(0f, contract.srgbChannelToLinear(Float.NaN), 1e-6f)
        assertEquals(0f, contract.srgbChannelToLinear(Float.POSITIVE_INFINITY), 1e-6f)
        assertEquals(0f, contract.linearChannelToSrgb(Float.NEGATIVE_INFINITY), 1e-6f)

        val sampleColors = intArrayOf(
            0xFF000000.toInt(),
            0xFFFFFFFF.toInt(),
            0xFF3A2D1E.toInt(),
            0xFF191D2B.toInt(),
            0xFF5A452C.toInt(),
            0xFFD87A2A.toInt(),
            0xFF2058D0.toInt(),
            0xFFC8288C.toInt(),
            0xFF20A868.toInt(),
            0xFF7B4B2A.toInt(),
            0xFF22426E.toInt(),
        )
        for (argb in sampleColors) {
            val oklab = contract.argbToOklab(argb)
            assertTrue(oklab.l.isFinite() && oklab.a.isFinite() && oklab.b.isFinite())
            val roundTripped = contract.oklabToArgb(oklab)
            val dr = abs(((argb ushr 16) and 0xFF) - ((roundTripped ushr 16) and 0xFF))
            val dg = abs(((argb ushr 8) and 0xFF) - ((roundTripped ushr 8) and 0xFF))
            val db = abs((argb and 0xFF) - (roundTripped and 0xFF))
            assertTrue("OKLab 往返单通道误差应 <= 1 (原=${argb.toUInt().toString(16)}, 返=${roundTripped.toUInt().toString(16)})", dr <= 1 && dg <= 1 && db <= 1)
        }
    }

    @Test
    fun oklabLerpEndpointsMatchExactlyAtZeroAndOne() {
        val warmAmber = 0xFF7A4824.toInt()
        val cobaltBlue = 0xFF1F3E7A.toInt()

        assertEquals(warmAmber, contract.lerpColorOklab(warmAmber, cobaltBlue, 0f))
        assertEquals(cobaltBlue, contract.lerpColorOklab(warmAmber, cobaltBlue, 1f))
        assertEquals(warmAmber, contract.lerpColorOklab(warmAmber, cobaltBlue, -0.5f))
        assertEquals(cobaltBlue, contract.lerpColorOklab(warmAmber, cobaltBlue, 1.8f))
        assertEquals(warmAmber, contract.lerpColorOklab(warmAmber, cobaltBlue, Float.NaN))
        assertEquals(warmAmber, contract.lerpColorOklab(warmAmber, cobaltBlue, Float.POSITIVE_INFINITY))
        assertEquals(warmAmber, contract.lerpColorOklab(warmAmber, cobaltBlue, Float.NEGATIVE_INFINITY))
    }

    @Test
    fun complementaryColorMidpointPreservesChromaAndRejectsMuddySrgbGray() {
        // 1. 暖琥珀 ↔ 钴蓝
        val warmAmber = 0xFFD87A2A.toInt()
        val cobaltBlue = 0xFF2058D0.toInt()
        val oklabMidAmberBlue = contract.lerpColorOklab(warmAmber, cobaltBlue, 0.5f)
        val srgbMidAmberBlue = lerpSrgbNaive(warmAmber, cobaltBlue, 0.5f)

        assertTrue(
            "暖琥珀↔钴蓝 OKLab 中点彩度应显著高于直接 sRGB 泥灰中点",
            oklabChroma(oklabMidAmberBlue) > oklabChroma(srgbMidAmberBlue) * 2.0f,
        )
        assertTrue(
            "暖琥珀↔钴蓝 OKLab 中点 HSV 饱和度应保持高纯度 (>= 0.40)",
            hsvSaturation(oklabMidAmberBlue) >= 0.40f,
        )
        assertTrue(
            "暖琥珀↔钴蓝 OKLab 中点感知明度应高于直接 sRGB 线性插值",
            contract.argbToOklab(oklabMidAmberBlue).l > contract.argbToOklab(srgbMidAmberBlue).l,
        )

        // 2. 品红 ↔ 翡翠绿
        val magenta = 0xFFC8288C.toInt()
        val emerald = 0xFF20A868.toInt()
        val oklabMidMagGreen = contract.lerpColorOklab(magenta, emerald, 0.5f)
        val srgbMidMagGreen = lerpSrgbNaive(magenta, emerald, 0.5f)

        assertTrue(
            "品红↔翡翠绿 OKLab 中点彩度应显著高于直接 sRGB 泥灰中点",
            oklabChroma(oklabMidMagGreen) > oklabChroma(srgbMidMagGreen) * 2.0f,
        )
        assertTrue(
            "品红↔翡翠绿 OKLab 中点 HSV 饱和度应保持高纯度 (>= 0.40)",
            hsvSaturation(oklabMidMagGreen) >= 0.40f,
        )
    }

    @Test
    fun blendDeckAuraAppliesOledSafetyClampingAndParallaxBounds() {
        // 极端高饱和过亮输入（纯白/荧光绿）必须被 OLED 防泛白钳制，绝不抢占纯黑星空顶
        val overlyBrightPalette = AmbientAuraPalette(
            primaryArgb = 0xFFFFFFFF.toInt(),
            secondaryArgb = 0xFF00FF44.toInt(),
            accentArgb = 0xFFFFEE00.toInt(),
        )
        val frame = contract.blendDeckAura(
            currentPalette = overlyBrightPalette,
            neighborPalette = overlyBrightPalette,
            dragProgressFraction = 0.5f,
            dragDirectionSign = 1f,
        )
        assertTrue("主光亮度应被安全封顶", relativeLuma(frame.palette.primaryArgb) <= contract.PRIMARY_MAX_LUMA + 0.02f)
        assertTrue("副光亮度应被安全封顶", relativeLuma(frame.palette.secondaryArgb) <= contract.SECONDARY_MAX_LUMA + 0.02f)
        assertTrue("点缀光亮度应被安全封顶", relativeLuma(frame.palette.accentArgb) <= contract.ACCENT_MAX_LUMA + 0.02f)
        assertTrue("副光饱和度应被安全封顶", hsvSaturation(frame.palette.secondaryArgb) <= contract.MAX_AURA_SATURATION + 0.03f)

        // 视差偏移严格钳位至 ±0.14f，并随拖拽方向对称
        val rightMax = contract.blendDeckAura(contract.FALLBACK_PALETTE, contract.FALLBACK_PALETTE, 5.0f, 3.0f)
        val leftMax = contract.blendDeckAura(contract.FALLBACK_PALETTE, contract.FALLBACK_PALETTE, 1.0f, -4.0f)
        val zeroDrag = contract.blendDeckAura(contract.FALLBACK_PALETTE, contract.FALLBACK_PALETTE, 0f, 1f)
        assertEquals(0.14f, rightMax.parallaxShiftX, 1e-4f)
        assertEquals(-0.14f, leftMax.parallaxShiftX, 1e-4f)
        assertEquals(0f, zeroDrag.parallaxShiftX, 1e-6f)

        // 微呼吸强度在中段轻柔抬升，端点回归基线
        val midDrag = contract.blendDeckAura(contract.FALLBACK_PALETTE, contract.FALLBACK_PALETTE, 0.5f, 1f)
        assertEquals(contract.BASE_BREATHING_INTENSITY, zeroDrag.breathingIntensity, 1e-4f)
        assertTrue("拖拽中段微呼吸强度应轻柔抬升", midDrag.breathingIntensity > zeroDrag.breathingIntensity)
        assertTrue("微呼吸强度不应超出安全上限", midDrag.breathingIntensity <= contract.MAX_BREATHING_INTENSITY)

        // 非有限值与 null 空色板全面防御
        val nanFrame = contract.blendDeckAura(
            currentPalette = null,
            neighborPalette = null,
            dragProgressFraction = Float.NaN,
            dragDirectionSign = Float.POSITIVE_INFINITY,
        )
        assertEquals(contract.FALLBACK_PALETTE, nanFrame.palette)
        assertEquals(0f, nanFrame.parallaxShiftX, 1e-6f)
        assertTrue(nanFrame.breathingIntensity.isFinite())
    }

    @Test
    fun resolveAdjacentPalettePairHandlesDirectionBoundariesAndEmptyList() {
        val records = listOf(
            createRecord("m0"),
            createRecord("m1"),
            createRecord("m2"),
        )
        val p0 = AmbientAuraPalette(0xFF6B3F22.toInt(), 0xFF1F2B46.toInt(), 0xFF825330.toInt())
        val p1 = AmbientAuraPalette(0xFF20486E.toInt(), 0xFF3E2B22.toInt(), 0xFF356084.toInt())
        val p2 = AmbientAuraPalette(0xFF5D2D4F.toInt(), 0xFF233B34.toInt(), 0xFF744264.toInt())
        val paletteMap = mapOf("m0" to p0, "m1" to p1, "m2" to p2)

        // 中间卡左滑（dragOffsetFraction > 0）看下一张 m1 -> m2
        val swipeNext = contract.resolveAdjacentPalettePair(
            records = records,
            activeIndex = 1,
            dragOffsetFraction = 0.42f,
            paletteProvider = { paletteMap[it.id] },
        )
        assertEquals(1, swipeNext.currentIndex)
        assertEquals(2, swipeNext.neighborIndex)
        assertEquals(p1, swipeNext.currentPalette)
        assertEquals(p2, swipeNext.neighborPalette)
        assertEquals(0.42f, swipeNext.dragProgressFraction, 1e-5f)
        assertEquals(1f, swipeNext.dragDirectionSign, 1e-5f)

        // 中间卡右滑（dragOffsetFraction < 0）看上一张 m1 -> m0
        val swipePrev = contract.resolveAdjacentPalettePair(
            records = records,
            activeIndex = 1,
            dragOffsetFraction = -0.35f,
            paletteProvider = { paletteMap[it.id] },
        )
        assertEquals(1, swipePrev.currentIndex)
        assertEquals(0, swipePrev.neighborIndex)
        assertEquals(p1, swipePrev.currentPalette)
        assertEquals(p0, swipePrev.neighborPalette)
        assertEquals(0.35f, swipePrev.dragProgressFraction, 1e-5f)
        assertEquals(-1f, swipePrev.dragDirectionSign, 1e-5f)

        // 首卡边界右滑（index 0, dragOffsetFraction < 0）：优雅保持当前色板不越界
        val startBoundary = contract.resolveAdjacentPalettePair(
            records = records,
            activeIndex = 0,
            dragOffsetFraction = -0.25f,
            paletteProvider = { paletteMap[it.id] },
        )
        assertEquals(0, startBoundary.currentIndex)
        assertEquals(0, startBoundary.neighborIndex)
        assertEquals(p0, startBoundary.currentPalette)
        assertEquals(p0, startBoundary.neighborPalette)

        // 尾卡边界左滑（index 2, dragOffsetFraction > 0）：优雅保持当前色板不越界
        val endBoundary = contract.resolveAdjacentPalettePair(
            records = records,
            activeIndex = 2,
            dragOffsetFraction = 0.65f,
            paletteProvider = { paletteMap[it.id] },
        )
        assertEquals(2, endBoundary.currentIndex)
        assertEquals(2, endBoundary.neighborIndex)
        assertEquals(p2, endBoundary.currentPalette)
        assertEquals(p2, endBoundary.neighborPalette)

        // 空列表与非有限偏移防御
        val emptyResult = contract.resolveAdjacentPalettePair(
            records = emptyList(),
            activeIndex = 0,
            dragOffsetFraction = Float.NaN,
        )
        assertEquals(contract.FALLBACK_PALETTE, emptyResult.currentPalette)
        assertEquals(contract.FALLBACK_PALETTE, emptyResult.neighborPalette)
        assertEquals(0f, emptyResult.dragProgressFraction, 1e-6f)
        assertEquals(-1, emptyResult.currentIndex)

        // 默认缓存回查接线（PhotoAmbientColorExtractor.getCached）
        PhotoAmbientColorExtractor.clearCache()
        val uncached = contract.resolveAdjacentPalettePair(records, activeIndex = 0, dragOffsetFraction = 0.2f)
        assertEquals(contract.FALLBACK_PALETTE, uncached.currentPalette)
        assertEquals(contract.FALLBACK_PALETTE, uncached.neighborPalette)
    }

    @Test
    fun staticSourceAuditVerifiesWiringAndAgslRedlines() {
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        assertTrue(
            "MuseumGalleryScreen 必须接入 AmbientAuraInterpolationContract.resolveAdjacentPalettePair",
            gallerySrc.contains("AmbientAuraInterpolationContract.resolveAdjacentPalettePair("),
        )
        assertTrue(
            "MuseumGalleryScreen 必须接入 AmbientAuraInterpolationContract.blendDeckAura",
            gallerySrc.contains("AmbientAuraInterpolationContract.blendDeckAura("),
        )
        assertTrue(
            "MuseumGalleryScreen 必须将 OKLab 插值主色传入 MuseumWallLightingContract.computeWallPhotoBounceTint 与 museumMicroCementWallBackground",
            gallerySrc.contains("blendedAuraFrame.palette.primaryArgb") &&
                gallerySrc.contains("MuseumWallLightingContract.computeWallPhotoBounceTint(") &&
                gallerySrc.contains(".museumMicroCementWallBackground("),
        )
        assertFalse("严禁使用 fadeIn(", gallerySrc.contains("fadeIn("))
        assertFalse("严禁使用 fadeOut(", gallerySrc.contains("fadeOut("))
        assertFalse("严禁使用 Crossfade(", gallerySrc.contains("Crossfade("))

        val shaderSrc = PhotoAmbientAuraShader.SOURCE
        assertTrue("PhotoAmbientAuraShader 必须声明 uAccentColor 三点光色 uniform", shaderSrc.contains("uniform float3 uAccentColor;"))
        assertTrue("PhotoAmbientAuraShader 必须守卫顶部 y < 0.24 星空顶纯黑保护区", shaderSrc.contains("smoothstep(0.24, 0.44, uv.y)"))
        assertTrue("PhotoAmbientAuraShader 必须包含 0.018 TPDF OLED 消色带抖动", shaderSrc.contains("0.018") && shaderSrc.contains("tpdfA - tpdfB"))
        assertTrue("PhotoAmbientAuraShader 必须严格输出 Premultiplied Alpha", shaderSrc.contains("premulRgb"))
        assertFalse("PhotoAmbientAuraShader 严禁使用 dFdx", shaderSrc.contains("dFdx"))
        assertFalse("PhotoAmbientAuraShader 严禁使用 dFdy", shaderSrc.contains("dFdy"))
    }

    private fun createRecord(id: String): MemoryRecord = MemoryRecord(
        id = id,
        photoPath = "/tmp/$id.jpg",
        note = "测试展品 $id",
        location = "上海",
        timestampMillis = 1_735_300_000_000L,
    )

    private fun lerpSrgbNaive(fromArgb: Int, toArgb: Int, t: Float): Int {
        val r = (((fromArgb ushr 16) and 0xFF) * (1f - t) + ((toArgb ushr 16) and 0xFF) * t).roundToInt()
        val g = (((fromArgb ushr 8) and 0xFF) * (1f - t) + ((toArgb ushr 8) and 0xFF) * t).roundToInt()
        val b = ((fromArgb and 0xFF) * (1f - t) + (toArgb and 0xFF) * t).roundToInt()
        return (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)
    }

    private fun oklabChroma(argb: Int): Float {
        val lab = contract.argbToOklab(argb)
        return sqrt(lab.a * lab.a + lab.b * lab.b)
    }

    private fun hsvSaturation(argb: Int): Float {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        return if (maxC > 0.001f) (maxC - minC) / maxC else 0f
    }

    private fun relativeLuma(argb: Int): Float {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        return 0.299f * r + 0.587f * g + 0.114f * b
    }
}
