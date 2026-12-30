package com.lifecamera.app.ui.camera

import com.lifecamera.app.shaders.AgslRuntimeGuard
import com.lifecamera.app.shaders.PicoSapphireOpticsShader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PicoSapphireOpticsContractTest {

    @Test
    fun gyroTiltMapsMonotonicallyAndContinuouslyToClampedGlintOrigin() {
        val contract = PicoSapphireOpticsContract

        var prevX = Float.NEGATIVE_INFINITY
        var prevY = Float.NEGATIVE_INFINITY
        for (step in -20..20) {
            val tilt = step / 20f
            val stateX = contract.computeSapphireOptics(
                tiltX = tilt,
                tiltY = 0f,
                isShutterPressed = false,
                flashChargePulse = 0f,
            )
            val stateY = contract.computeSapphireOptics(
                tiltX = 0f,
                tiltY = tilt,
                isShutterPressed = false,
                flashChargePulse = 0f,
            )

            assertTrue(
                "glintOriginX 必须位于 [0.12, 0.88]: tilt=$tilt, x=${stateX.glintOriginX}",
                stateX.glintOriginX in PicoSapphireOpticsContract.GLINT_ORIGIN_MIN..PicoSapphireOpticsContract.GLINT_ORIGIN_MAX,
            )
            assertTrue(
                "glintOriginY 必须位于 [0.12, 0.88]: tilt=$tilt, y=${stateY.glintOriginY}",
                stateY.glintOriginY in PicoSapphireOpticsContract.GLINT_ORIGIN_MIN..PicoSapphireOpticsContract.GLINT_ORIGIN_MAX,
            )
            if (step > -20) {
                assertTrue(
                    "glintOriginX 必须随 tiltX 严格单调递增: prev=$prevX, cur=${stateX.glintOriginX}",
                    stateX.glintOriginX > prevX,
                )
                assertTrue(
                    "glintOriginY 必须随 tiltY 严格单调递增: prev=$prevY, cur=${stateY.glintOriginY}",
                    stateY.glintOriginY > prevY,
                )
                // 连续性校验：单步 0.05 倾角增量下位移平滑无跳变
                assertTrue("glintOriginX 单步跳变过大", (stateX.glintOriginX - prevX) < 0.05f)
                assertTrue("glintOriginY 单步跳变过大", (stateY.glintOriginY - prevY) < 0.05f)
            }
            prevX = stateX.glintOriginX
            prevY = stateY.glintOriginY
        }
    }

    @Test
    fun vignetteGlintAndShadowAlphasStayWithinRestrainedOpticalBounds() {
        val contract = PicoSapphireOpticsContract
        val tiltSamples = listOf(-2.5f, -1.0f, -0.5f, 0.0f, 0.5f, 1.0f, 2.5f)
        val chargeSamples = listOf(-0.5f, 0.0f, 0.35f, 0.8f, 1.0f, 2.0f)

        for (tx in tiltSamples) {
            for (ty in tiltSamples) {
                for (pressed in listOf(false, true)) {
                    for (charge in chargeSamples) {
                        val s = contract.computeSapphireOptics(tx, ty, pressed, charge)
                        assertTrue("glintOriginX 越界: $s", s.glintOriginX in 0.12f..0.88f)
                        assertTrue("glintOriginY 越界: $s", s.glintOriginY in 0.12f..0.88f)
                        assertTrue("glintAlpha 必须极克制在 [0.06, 0.22]: $s", s.glintAlpha in 0.06f..0.22f)
                        assertTrue("vignetteEdgeAlpha 必须在 [0.14, 0.24]: $s", s.vignetteEdgeAlpha in 0.14f..0.24f)
                        assertTrue("innerBevelShadowAlpha 必须在 [0.18, 0.42]: $s", s.innerBevelShadowAlpha in 0.18f..0.42f)
                        assertTrue("coatingTintPhase 必须在 [0, 1]: $s", s.coatingTintPhase in 0f..1f)
                    }
                }
            }
        }
    }

    @Test
    fun shutterPressAndOliveFlashChargePulseResonateWithSapphireOptics() {
        val contract = PicoSapphireOpticsContract

        val idle = contract.computeSapphireOptics(
            tiltX = 0f,
            tiltY = 0f,
            isShutterPressed = false,
            flashChargePulse = 0f,
        )
        val pressed = contract.computeSapphireOptics(
            tiltX = 0f,
            tiltY = 0f,
            isShutterPressed = true,
            flashChargePulse = 0f,
        )

        // 快门压下时微收四角暗角与内槽接触影，呼应第 23 轮 2.5dp 快门压感
        assertTrue(
            "快门压下应微收暗角: idle=${idle.vignetteEdgeAlpha}, pressed=${pressed.vignetteEdgeAlpha}",
            pressed.vignetteEdgeAlpha > idle.vignetteEdgeAlpha,
        )
        assertTrue(
            "快门压下应微加深内槽接触影: idle=${idle.innerBevelShadowAlpha}, pressed=${pressed.innerBevelShadowAlpha}",
            pressed.innerBevelShadowAlpha > idle.innerBevelShadowAlpha,
        )

        // 快门光学压感微缩放连续且克制
        val idleScale = contract.computeShutterOpticalScale(0f)
        val halfScale = contract.computeShutterOpticalScale(0.5f)
        val fullScale = contract.computeShutterOpticalScale(1f)
        assertEquals(1.0f, idleScale, 1e-6f)
        assertTrue("半按压缩放应严格介于满压与 1.0 之间", halfScale in fullScale..idleScale && halfScale < idleScale)
        assertEquals(PicoSapphireOpticsContract.SHUTTER_PRESS_OPTICAL_MIN_SCALE, fullScale, 1e-6f)

        // 与第 23 轮 320ms 橄榄亚克力闪光灯充能脉冲峰值共振：高光柔和抬升、镀膜向琥珀微暖偏移
        val peakElapsedMs = PicoCameraPhysicsContract.FLASH_CHARGE_DURATION_MS * PicoCameraPhysicsContract.FLASH_CHARGE_PEAK_FRACTION
        val peakPulse = PicoCameraPhysicsContract.computeFlashChargePulse(peakElapsedMs)
        assertTrue("320ms 充能峰值脉冲应接近 1.0: $peakPulse", peakPulse > 0.9f)

        val charged = contract.computeSapphireOptics(
            tiltX = 0f,
            tiltY = 0f,
            isShutterPressed = false,
            flashChargePulse = peakPulse,
        )
        assertTrue(
            "闪光充能脉冲应柔和提亮倒角扫光: idle=${idle.glintAlpha}, charged=${charged.glintAlpha}",
            charged.glintAlpha > idle.glintAlpha,
        )
        assertTrue(
            "闪光充能脉冲应使镀膜相位向琥珀微暖偏移: idle=${idle.coatingTintPhase}, charged=${charged.coatingTintPhase}",
            charged.coatingTintPhase > idle.coatingTintPhase,
        )
    }

    @Test
    fun nonFiniteAndExtremeInputsAreDefendedSafely() {
        val contract = PicoSapphireOpticsContract
        val badFloats = listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -1e9f, 1e9f)

        for (bad in badFloats) {
            val s = contract.computeSapphireOptics(
                tiltX = bad,
                tiltY = bad,
                isShutterPressed = true,
                flashChargePulse = bad,
            )
            assertTrue("glintOriginX 必须有限且钳位", s.glintOriginX.isFinite() && s.glintOriginX in 0.12f..0.88f)
            assertTrue("glintOriginY 必须有限且钳位", s.glintOriginY.isFinite() && s.glintOriginY in 0.12f..0.88f)
            assertTrue("glintAlpha 必须有限且钳位", s.glintAlpha.isFinite() && s.glintAlpha in 0.06f..0.22f)
            assertTrue("vignetteEdgeAlpha 必须有限且钳位", s.vignetteEdgeAlpha.isFinite() && s.vignetteEdgeAlpha in 0.14f..0.24f)
            assertTrue("innerBevelShadowAlpha 必须有限且钳位", s.innerBevelShadowAlpha.isFinite() && s.innerBevelShadowAlpha in 0.18f..0.42f)
            assertTrue("coatingTintPhase 必须有限且钳位", s.coatingTintPhase.isFinite() && s.coatingTintPhase in 0f..1f)

            val scale = contract.computeShutterOpticalScale(bad)
            assertTrue("快门光学缩放必须有限且在合理范围: $scale", scale.isFinite() && scale in 0.99f..1f)
        }
    }

    @Test
    fun sapphireCornerRadiusScalesProportionallyAndClampsSafely() {
        val contract = PicoSapphireOpticsContract

        // 非法或非有限输入返回默认回退 16dp
        assertEquals(PicoSapphireOpticsContract.CORNER_RADIUS_FALLBACK_DP, contract.computeSapphireCornerRadiusDp(0f), 1e-4f)
        assertEquals(PicoSapphireOpticsContract.CORNER_RADIUS_FALLBACK_DP, contract.computeSapphireCornerRadiusDp(-120f), 1e-4f)
        assertEquals(PicoSapphireOpticsContract.CORNER_RADIUS_FALLBACK_DP, contract.computeSapphireCornerRadiusDp(Float.NaN), 1e-4f)
        assertEquals(PicoSapphireOpticsContract.CORNER_RADIUS_FALLBACK_DP, contract.computeSapphireCornerRadiusDp(Float.POSITIVE_INFINITY), 1e-4f)

        // 极小屏钳位下限 10dp，常规屏按 8% 等比计算，超大屏钳位上限 20dp
        assertEquals(PicoSapphireOpticsContract.CORNER_RADIUS_MIN_DP, contract.computeSapphireCornerRadiusDp(96f), 1e-4f)
        assertEquals(16.0f, contract.computeSapphireCornerRadiusDp(200f), 1e-4f)
        assertEquals(19.84f, contract.computeSapphireCornerRadiusDp(248f), 1e-2f)
        assertEquals(PicoSapphireOpticsContract.CORNER_RADIUS_MAX_DP, contract.computeSapphireCornerRadiusDp(360f), 1e-4f)

        // 单调不减
        assertTrue(contract.computeSapphireCornerRadiusDp(150f) < contract.computeSapphireCornerRadiusDp(220f))
    }

    @Test
    fun zeroTextRedlineGuardEnforcesZeroVisibleTextsOnPicoOverlay() {
        val contract = PicoSapphireOpticsContract

        assertTrue("空覆盖层文本列表必须通过零文字红线", contract.verifyZeroTextRedline(emptyList()))
        assertTrue("仅空白字符串列表必须通过零文字红线", contract.verifyZeroTextRedline(listOf("", "   ", "\t\n")))
        assertFalse("任何可见提示文字必须触发零文字红线告警", contract.verifyZeroTextRedline(listOf("点击对焦")))
        assertFalse("混合空白与可见文字必须触发红线告警", contract.verifyZeroTextRedline(listOf("", "1:1")))
    }

    @Test
    fun agslShaderMeetsMinSdk33ZeroDerivativesTpdfDitherAndPremultipliedAlphaContract() {
        val shader = PicoSapphireOpticsShader
        assertEquals(33, shader.MIN_AGSL_SDK_INT)
        assertEquals(0.018f, shader.OLED_TPDF_DITHER_AMPLITUDE, 1e-5f)
        assertFalse("API 32 必须安全回退", shader.isAgslSupported(32))
        assertTrue("API 33 必须启用 AGSL", shader.isAgslSupported(33))
        assertNull("API 32 createRuntimeShaderOrNull 必须返回 null", shader.createRuntimeShaderOrNull(32))

        assertTrue("AGSL 源码必须通过 AgslRuntimeGuard 校验", AgslRuntimeGuard.isValidAgslSource(shader.SOURCE))
        assertFalse("AGSL 源码严禁包含屏幕空间偏导", AgslRuntimeGuard.hasForbiddenScreenSpaceDerivatives(shader.SOURCE))
        assertTrue("AGSL 源码必须包含 0.018 TPDF 抖动", shader.SOURCE.contains("0.018 * 0.25"))
        assertTrue("AGSL 源码必须输出 Premultiplied Alpha", shader.SOURCE.contains("premulRgb"))
        assertTrue("AGSL 源码暗角必须保护中心 70% 通透区域", shader.SOURCE.contains("smoothstep(0.70,"))
    }

    @Test
    fun staticSourceWiringAndZeroAllocationAuditPasses() {
        val overlaySrc = File("src/main/java/com/lifecamera/app/ui/camera/PicoCamPortableOverlay.kt").readText()
        assertTrue(
            "PicoCamPortableOverlay 必须定义 PicoSapphireViewfinderOverlay",
            overlaySrc.contains("internal fun PicoSapphireViewfinderOverlay("),
        )
        assertTrue(
            "PicoSapphireViewfinderOverlay 必须使用 drawWithCache 零每帧分配渲染",
            overlaySrc.contains(".drawWithCache {"),
        )
        assertTrue(
            "PicoSapphireViewfinderOverlay 必须接入 PicoSapphireOpticsContract.computeSapphireOptics",
            overlaySrc.contains("PicoSapphireOpticsContract.computeSapphireOptics("),
        )
        assertTrue(
            "PicoSapphireViewfinderOverlay 必须接入 PicoSapphireOpticsContract.computeShutterOpticalScale",
            overlaySrc.contains("PicoSapphireOpticsContract.computeShutterOpticalScale("),
        )
        assertTrue(
            "PicoSapphireViewfinderOverlay 必须接入 PicoSapphireOpticsShader",
            overlaySrc.contains("PicoSapphireOpticsShader.createRuntimeShaderOrNull()"),
        )
        assertFalse("PicoCamPortableOverlay 严禁使用 fadeIn(", overlaySrc.contains("fadeIn("))
        assertFalse("PicoCamPortableOverlay 严禁使用 fadeOut(", overlaySrc.contains("fadeOut("))
        assertFalse("PicoCamPortableOverlay 严禁使用 Crossfade(", overlaySrc.contains("Crossfade("))

        // 审计 PicoSapphireViewfinderOverlay 函数体：零 Text( 调用、onDrawBehind 内零 Brush./Path(/RuntimeShader( 分配
        val overlayFnStart = overlaySrc.indexOf("internal fun PicoSapphireViewfinderOverlay(")
        val overlayFnEnd = overlaySrc.indexOf("internal suspend fun playPicoShutterPulse(", overlayFnStart)
        assertTrue("必须定位到 PicoSapphireViewfinderOverlay 函数范围", overlayFnStart >= 0 && overlayFnEnd > overlayFnStart)
        val overlayFnBody = overlaySrc.substring(overlayFnStart, overlayFnEnd)
        assertFalse("PicoSapphireViewfinderOverlay 严禁渲染任何可见 Text(", overlayFnBody.contains("Text("))

        val onDrawStart = overlayFnBody.indexOf("onDrawBehind {")
        assertTrue("PicoSapphireViewfinderOverlay 必须包含 onDrawBehind", onDrawStart >= 0)
        val onDrawBody = overlayFnBody.substring(onDrawStart)
        assertFalse("onDrawBehind 热路径严禁每帧分配 Brush", onDrawBody.contains("Brush."))
        assertFalse("onDrawBehind 热路径严禁每帧分配 Path()", onDrawBody.contains("Path("))
        assertFalse("onDrawBehind 热路径严禁每帧构造 RuntimeShader(", onDrawBody.contains("RuntimeShader("))
        assertFalse("onDrawBehind 热路径严禁每帧构造 ShaderBrush(", onDrawBody.contains("ShaderBrush("))

        // 审计 DualFormCameraHost 接线与红线守卫
        val hostSrc = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        assertTrue(
            "DualFormCameraHost 必须接入 PicoSapphireOpticsContract.computeSapphireCornerRadiusDp",
            hostSrc.contains("PicoSapphireOpticsContract.computeSapphireCornerRadiusDp("),
        )
        assertTrue(
            "DualFormCameraHost 必须挂载 PicoSapphireViewfinderOverlay",
            hostSrc.contains("PicoSapphireViewfinderOverlay("),
        )
        assertTrue(
            "DualFormCameraHost 必须保持 1:1 WYSIWYG 比例契约",
            hostSrc.contains("ViewfinderAspectContract.PICO_ASPECT_RATIO"),
        )
        assertFalse("DualFormCameraHost 严禁使用 fadeIn(", hostSrc.contains("fadeIn("))
        assertFalse("DualFormCameraHost 严禁使用 fadeOut(", hostSrc.contains("fadeOut("))
        assertFalse("DualFormCameraHost 严禁使用 Crossfade(", hostSrc.contains("Crossfade("))
    }
}
