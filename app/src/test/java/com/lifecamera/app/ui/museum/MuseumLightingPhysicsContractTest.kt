package com.lifecamera.app.ui.museum

import com.lifecamera.app.shaders.MuseumFramePbrShader
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.perf.ThermalAndBatteryCraftContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.abs

class MuseumLightingPhysicsContractTest {

    private val contract = MuseumLightingPhysicsContract

    @Test
    fun coupledLightVectorIsMonotonicAndSymmetricAroundGalleryBaseline() {
        val baseX = contract.STATIC_GALLERY_LIGHT_X
        val baseY = contract.STATIC_GALLERY_LIGHT_Y

        // 1. 陀螺仪水平倾角严格单调递增
        val gyroSamples = listOf(-0.8f, -0.4f, 0.0f, 0.4f, 0.8f)
        val gyroLightX = gyroSamples.map { gx ->
            contract.computeCoupledLightVector(
                gyroTiltX = gx,
                gyroTiltY = 0f,
                cardRotationYDeg = 0f,
                enableDynamicLight = true,
            ).lightX
        }
        for (i in 0 until gyroLightX.lastIndex) {
            assertTrue(
                "gyroTiltX 增大时 lightX 必须严格单调递增: ${gyroLightX[i]} -> ${gyroLightX[i + 1]}",
                gyroLightX[i + 1] > gyroLightX[i],
            )
        }

        // 2. 陀螺仪垂直倾角严格单调递增
        val gyroLightY = gyroSamples.map { gy ->
            contract.computeCoupledLightVector(
                gyroTiltX = 0f,
                gyroTiltY = gy,
                cardRotationYDeg = 0f,
                enableDynamicLight = true,
            ).lightY
        }
        for (i in 0 until gyroLightY.lastIndex) {
            assertTrue(
                "gyroTiltY 增大时 lightY 必须严格单调递增: ${gyroLightY[i]} -> ${gyroLightY[i + 1]}",
                gyroLightY[i + 1] > gyroLightY[i],
            )
        }

        // 3. 3D 卡片水平旋转角 cardRotationYDeg 按光学反射定律严格单调递增
        val rotSamples = listOf(-30f, -15f, -4.5f, 0f, 4.5f, 15f, 30f)
        val rotLightX = rotSamples.map { deg ->
            contract.computeCoupledLightVector(
                gyroTiltX = 0f,
                gyroTiltY = 0f,
                cardRotationYDeg = deg,
                enableDynamicLight = true,
            ).lightX
        }
        for (i in 0 until rotLightX.lastIndex) {
            assertTrue(
                "cardRotationYDeg 增大时 lightX 必须严格单调递增: ${rotLightX[i]} -> ${rotLightX[i + 1]}",
                rotLightX[i + 1] > rotLightX[i],
            )
        }

        // 4. 相对 35° 静谧展厅基准光的严格奇对称性（未饱和区间）
        val pos = contract.computeCoupledLightVector(
            gyroTiltX = 0.35f,
            gyroTiltY = 0.25f,
            cardRotationYDeg = 6.0f,
            enableDynamicLight = true,
        )
        val neg = contract.computeCoupledLightVector(
            gyroTiltX = -0.35f,
            gyroTiltY = -0.25f,
            cardRotationYDeg = -6.0f,
            enableDynamicLight = true,
        )
        assertEquals(
            "相反陀螺仪与卡片旋转角相对基准光水平偏移应对称",
            pos.lightX - baseX,
            -(neg.lightX - baseX),
            1e-5f,
        )
        assertEquals(
            "相反陀螺仪相对基准光垂直偏移应对称",
            pos.lightY - baseY,
            -(neg.lightY - baseY),
            1e-5f,
        )
        assertTrue(pos.isDynamic)
        assertTrue(neg.isDynamic)
    }

    @Test
    fun coupledLightVectorAndSpecsDefendAgainstNonFiniteAndExtremeInputs() {
        val nonFiniteInputs = listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)
        for (bad in nonFiniteInputs) {
            val light = contract.computeCoupledLightVector(
                gyroTiltX = bad,
                gyroTiltY = bad,
                cardRotationYDeg = bad,
                enableDynamicLight = true,
            )
            assertTrue("lightX 必须有限", light.lightX.isFinite())
            assertTrue("lightY 必须有限", light.lightY.isFinite())
            assertEquals("非有限输入应安全归零回落基准水平光", contract.STATIC_GALLERY_LIGHT_X, light.lightX, 1e-5f)
            assertEquals("非有限输入应安全归零回落基准垂直光", contract.STATIC_GALLERY_LIGHT_Y, light.lightY, 1e-5f)

            val glint = contract.computeGlassGlintSpec(
                lightVector = MuseumLightVector(bad, bad, isDynamic = true),
                aspectRatio = bad,
            )
            assertTrue(glint.sweepFraction.isFinite() && glint.sweepFraction in 0f..1f)
            assertTrue(glint.slantAngleDeg.isFinite() && glint.slantAngleDeg in 22f..42f)
            assertTrue(glint.primaryAlpha.isFinite() && glint.primaryAlpha <= contract.MAX_GLASS_GLINT_ALPHA)
            assertTrue(glint.secondaryAlpha.isFinite() && glint.secondaryAlpha <= contract.MAX_GLASS_GLINT_ALPHA)

            val bevel = contract.computeMatBevelLighting(
                lightVector = MuseumLightVector(bad, bad, isDynamic = true),
            )
            assertTrue(bevel.topHighlightAlpha.isFinite() && bevel.topHighlightAlpha in 0f..1f)
            assertTrue(bevel.leftHighlightAlpha.isFinite() && bevel.leftHighlightAlpha in 0f..1f)
            assertTrue(bevel.bottomShadowAlpha.isFinite() && bevel.bottomShadowAlpha in 0f..1f)
            assertTrue(bevel.rightShadowAlpha.isFinite() && bevel.rightShadowAlpha in 0f..1f)
        }

        // 极端大幅值严格钳位在 [-1f, 1f]
        val extremePos = contract.computeCoupledLightVector(99f, 99f, 720f, enableDynamicLight = true)
        val extremeNeg = contract.computeCoupledLightVector(-99f, -99f, -720f, enableDynamicLight = true)
        assertTrue(extremePos.lightX in -1f..1f && extremePos.lightY in -1f..1f)
        assertTrue(extremeNeg.lightX in -1f..1f && extremeNeg.lightY in -1f..1f)
        assertEquals(1f, extremePos.lightX, 1e-5f)
        assertEquals(-1f, extremeNeg.lightX, 1e-5f)
    }

    @Test
    fun thermalGuardDisablesDynamicLightAndFallsBackToClassic35DegGalleryLight() {
        val thermalBudget = ThermalAndBatteryCraftContract.budgetFor(CraftRenderTier.THERMAL_GUARD)
        assertFalse("THERMAL_GUARD 必须关闭动态陀螺仪光照", thermalBudget.enableGyroParallax)

        val fallback = contract.computeCoupledLightVector(
            gyroTiltX = 0.9f,
            gyroTiltY = -0.8f,
            cardRotationYDeg = 18f,
            enableDynamicLight = thermalBudget.enableGyroParallax,
        )
        assertFalse("静态展厅光回退态 isDynamic 必须为 false", fallback.isDynamic)
        assertEquals(contract.STATIC_GALLERY_LIGHT, fallback)
        assertTrue("35° 顶偏左展厅主光 X 应为负（偏左）", fallback.lightX < 0f)
        assertTrue("35° 顶偏左展厅主光 Y 应为负（偏顶）", fallback.lightY < 0f)

        val angleDeg = (atan2(abs(fallback.lightX).toDouble(), abs(fallback.lightY).toDouble()) * 180.0 / PI).toFloat()
        assertEquals("静态展厅主光入射倾角应精准匹配 35° 顶偏左", 35f, angleDeg, 0.05f)
    }

    @Test
    fun glassGlintSpecEnforcesStrictUpperBoundAndRespondsToLightAndAspect() {
        val aspectSamples = listOf(0.5f, 0.66f, 0.75f, 1.0f, 1.33f, 1.45f, 2.0f)
        val lightSamples = listOf(-1f, -0.5f, 0f, 0.5f, 1f)

        for (aspect in aspectSamples) {
            for (lx in lightSamples) {
                for (ly in lightSamples) {
                    val spec = contract.computeGlassGlintSpec(
                        lightVector = MuseumLightVector(lx, ly, isDynamic = true),
                        aspectRatio = aspect,
                    )
                    assertTrue(
                        "防眩光学玻璃主光强必须严格 <= 0.085f (actual=${spec.primaryAlpha})",
                        spec.primaryAlpha <= 0.085f + 1e-6f,
                    )
                    assertTrue(
                        "防眩光学玻璃次光强必须严格 <= 0.085f (actual=${spec.secondaryAlpha})",
                        spec.secondaryAlpha <= 0.085f + 1e-6f,
                    )
                    assertTrue(
                        "防眩光学玻璃次光强不得超过主光强",
                        spec.secondaryAlpha <= spec.primaryAlpha + 1e-6f,
                    )
                    assertTrue("sweepFraction 应在合法可视区间", spec.sweepFraction in 0.08f..0.92f)
                }
            }
        }

        val leftGlint = contract.computeGlassGlintSpec(MuseumLightVector(-0.7f, -0.2f, true), 0.75f)
        val rightGlint = contract.computeGlassGlintSpec(MuseumLightVector(0.7f, -0.2f, true), 0.75f)
        assertTrue(
            "主光右移时光学玻璃掠光中心应同步右移",
            rightGlint.sweepFraction > leftGlint.sweepFraction,
        )
    }

    @Test
    fun matBevelLightingMaintainsFourEdgeReversalConsistency() {
        val topLeftLight = MuseumLightVector(lightX = -0.75f, lightY = -0.75f, isDynamic = true)
        val bottomRightLight = MuseumLightVector(lightX = 0.75f, lightY = 0.75f, isDynamic = true)

        val litTopLeft = contract.computeMatBevelLighting(topLeftLight)
        val litBottomRight = contract.computeMatBevelLighting(bottomRightLight)

        assertEquals(1.25f, litTopLeft.bevelCoreWidthDp, 1e-4f)

        // 当主光由顶偏左反转至底偏右时，四边受光暖象牙芯线与背光微嵌阴影同步一致反转
        assertTrue(
            "顶光时上沿暖象牙芯线应显著高于底光时",
            litTopLeft.topHighlightAlpha > litBottomRight.topHighlightAlpha,
        )
        assertTrue(
            "左光时左沿暖象牙芯线应显著高于右光时",
            litTopLeft.leftHighlightAlpha > litBottomRight.leftHighlightAlpha,
        )
        assertTrue(
            "顶光时下沿背光微嵌阴影应深于底光时",
            litTopLeft.bottomShadowAlpha > litBottomRight.bottomShadowAlpha,
        )
        assertTrue(
            "左光时右沿背光微嵌阴影应深于右光时",
            litTopLeft.rightShadowAlpha > litBottomRight.rightShadowAlpha,
        )
    }

    @Test
    fun photoDeckRotationYDegIsSymmetricBoundedAndFinite() {
        assertEquals(0f, PhotoDeckPhysics.computeRotationYDeg(0f), 1e-5f)
        assertEquals(0f, PhotoDeckPhysics.computeRotationYDeg(Float.NaN), 1e-5f)
        assertEquals(0f, PhotoDeckPhysics.computeRotationYDeg(Float.POSITIVE_INFINITY), 1e-5f)

        val leftCard = PhotoDeckPhysics.computeRotationYDeg(-0.6f)
        val rightCard = PhotoDeckPhysics.computeRotationYDeg(0.6f)
        assertEquals("左右对称槽位的 3D rotationY 应互为相反数", leftCard, -rightCard, 1e-5f)
        assertTrue(abs(PhotoDeckPhysics.computeRotationYDeg(5f)) <= PhotoDeckPhysics.MAX_CARD_ROTATION_Y_DEG)
    }

    @Test
    fun staticRedlineAuditPreservesHardwareClippingZeroFadeAndZeroScreenDerivatives() {
        val mainSourceRoot = resolveAppMainJavaRoot()
        val auditedFiles = listOf(
            "com/lifecamera/app/ui/museum/MuseumLightingPhysicsContract.kt",
            "com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt",
            "com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
            "com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "com/lifecamera/app/shaders/MuseumFramePbrShader.kt",
        )

        for (relPath in auditedFiles) {
            val file = File(mainSourceRoot, relPath)
            assertTrue("审计源码文件必须存在: $relPath", file.exists())
            val content = file.readText()
            assertFalse("$relPath 严禁出现 fadeIn", content.contains("fadeIn("))
            assertFalse("$relPath 严禁出现 fadeOut", content.contains("fadeOut("))
            assertFalse("$relPath 严禁出现 Crossfade", content.contains("Crossfade("))
            assertFalse("$relPath 严禁出现屏幕空间导数 dFdx", content.contains("dFdx"))
            assertFalse("$relPath 严禁出现屏幕空间导数 dFdy", content.contains("dFdy"))
        }

        // 着色器字面量再次直接审计
        assertFalse(MuseumFramePbrShader.SOURCE.contains("dFdx"))
        assertFalse(MuseumFramePbrShader.SOURCE.contains("dFdy"))

        // 保留第 53/54 轮硬件级内窗像素针瀑布裁切红线与 #010102 黑曜石基底，且已接入 drawWithCache 零分配纸芯
        val frameSource = File(mainSourceRoot, "com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()
        assertTrue("MuseumArtworkFrame 必须保留 .clipToBounds() 硬件裁切红线", frameSource.contains(".clipToBounds()"))
        assertTrue("MuseumArtworkFrame 必须保留 graphicsLayer clip = true", frameSource.contains("clip = true"))
        assertTrue("MuseumArtworkFrame 必须保留 shape = RectangleShape", frameSource.contains("shape = RectangleShape"))
        assertTrue("MuseumArtworkFrame 必须保留 #010102 黑曜石基底", frameSource.contains("Color(0xFF010102)"))
        assertTrue("MuseumArtworkFrame 必须使用 drawWithCache 零分配绘制 45° 卡纸芯层", frameSource.contains(".drawWithCache"))
        assertTrue("MuseumArtworkFrame 必须提供 cardRotationYDeg 可选参数", frameSource.contains("cardRotationYDeg: Float = 0f"))
        assertTrue("MuseumArtworkFrame 必须提供 enableDynamicLight 可选参数", frameSource.contains("enableDynamicLight: Boolean = true"))

        // 首页 3D 卡组与详情页必须透传 cardRotationYDeg 与 enableDynamicLight
        val gallerySource = File(mainSourceRoot, "com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        assertTrue("MuseumGalleryScreen 必须透传 cardRotationYDeg", gallerySource.contains("cardRotationYDeg ="))
        assertTrue("MuseumGalleryScreen 必须透传 enableDynamicLight", gallerySource.contains("enableDynamicLight ="))

        val detailSource = File(mainSourceRoot, "com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        assertTrue("MuseumExhibitDetailScreen 必须透传 spreadParallax.rotationYDeg", detailSource.contains("spreadParallax.rotationYDeg"))
        assertTrue("MuseumExhibitDetailScreen 必须透传 enableDynamicLight", detailSource.contains("enableDynamicLight ="))
    }

    private fun resolveAppMainJavaRoot(): File {
        val direct = File("src/main/java")
        if (direct.exists()) return direct
        val fromRepoRoot = File("app/src/main/java")
        if (fromRepoRoot.exists()) return fromRepoRoot
        error("无法定位 app/src/main/java 目录 (cwd=${File(".").absolutePath})")
    }
}
