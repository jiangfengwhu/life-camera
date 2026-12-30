package com.lifecamera.app.ui.museum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * 第 76 轮 3D 照片画框三级物理墙面投影与卡纸 45° 内槽压合阴影契约单元测试：
 * 1. 校验三级投影垂直位移与扩散严格单调递进（接触 AO `2..6dp` < 定向本影 `10..18dp` < 柔和半影 `22..38dp`）；
 * 2. 校验顶光方向一致性与水平镜像对称性（陀螺仪倾角与 3D 卡组旋转角联动、底实顶薄、梯形扩张透视、冷暖色温反差）；
 * 3. 校验退远侧卡平滑衰减（`|deckSlotOffset|` 增大时三级阴影强度单调衰减、半影柔和扩散）；
 * 4. 校验 `THERMAL_GUARD` 零每帧分配静态路径与 `NaN` / `Infinity` / 极端越界输入防御；
 * 5. 校验卡纸 45° 斜切压合内阴影物理规律（顶部 `2.5..5.5dp` 严格深于底部、左右按顶光方向不对称、底部朝上斜切捕获 3600K 暖白高光 > 顶部背光微暗面）及防眩玻璃 `<= 0.065f`。
 */
class MuseumFramePhysicalShadowContractTest {

    private val contract = MuseumFramePhysicalShadowContract

    @Test
    fun threeTierPhysicalShadowEnforcesHierarchyMonotonicityAndRanges() {
        val tiltSamples = listOf(-0.8f, -0.3f, 0f, 0.3f, 0.8f)
        val deckSamples = listOf(-30f, -12f, 0f, 12f, 30f)

        for (tx in tiltSamples) {
            for (ty in tiltSamples) {
                for (deckDeg in deckSamples) {
                    val spec = contract.computePhysicalWallShadowSpec(
                        gyroTiltX = tx,
                        gyroTiltY = ty,
                        deckTiltDegrees = deckDeg,
                        deckSlotOffset = 0f,
                        enableDynamicLight = true,
                    )
                    assertPhysicalShadowInBounds(spec)

                    // 三级物理位移严格递进：接触 AO (2..6dp) < 定向本影 (10..18dp) < 柔和半影 (22..38dp)
                    assertTrue(
                        "接触 AO 垂直偏移必须严格小于定向本影: ${spec.contactAoOffsetYDp} vs ${spec.umbraOffsetYDp}",
                        spec.contactAoOffsetYDp < spec.umbraOffsetYDp,
                    )
                    assertTrue(
                        "定向本影垂直偏移必须严格小于柔和半影: ${spec.umbraOffsetYDp} vs ${spec.penumbraOffsetYDp}",
                        spec.umbraOffsetYDp < spec.penumbraOffsetYDp,
                    )

                    // 三级羽化半径严格递进：接触 AO 紧致 < 定向本影清晰 < 柔和半影宽广
                    assertTrue(
                        "接触 AO 羽化必须紧于定向本影",
                        spec.contactAoSpreadDp < spec.umbraBlurDp,
                    )
                    assertTrue(
                        "定向本影羽化必须紧于柔和半影",
                        spec.umbraBlurDp < spec.penumbraBlurDp,
                    )

                    // 三级不透明度主次分明：接触 AO 最实 > 定向本影内核 > 柔和半影漫散
                    assertTrue(
                        "接触 AO 强度必须大于定向本影",
                        spec.contactAoAlpha > spec.umbraAlpha,
                    )
                    assertTrue(
                        "定向本影强度必须大于柔和半影",
                        spec.umbraAlpha > spec.penumbraAlpha,
                    )

                    // 顶边极薄接触暗缝（绝不出现大片顶影）+ 顶光梯形扩张透视 + 纯中性暖炭黑融合（零冷蓝/青灰偏色）
                    assertTrue("顶边接触闭塞比例应极薄（<= 0.15f）", spec.contactTopEdgeRatio in 0.04f..0.15f)
                    assertTrue("顶光投射必须带正向梯形扩张透视", spec.trapezoidPerspectiveSpread > 0f)
                    assertTrue(
                        "阴影基色应为纯中性微暖炭黑（R >= G >= B 且无冷蓝偏色）",
                        spec.coolShadowRed >= spec.coolShadowGreen &&
                            spec.coolShadowGreen >= spec.coolShadowBlue &&
                            spec.coolShadowBlue <= 0.015f,
                    )
                    // 阴影画布四周外扩留白必须充足，保证最大半影在到达画布边界前严格衰减归零（零矩形硬切）
                    assertTrue(
                        "水平画布外扩留白(${spec.canvasPadHorizontalDp}dp)必须大于最大水平偏移与柔焦半影半径",
                        spec.canvasPadHorizontalDp > abs(spec.penumbraOffsetXDp) + spec.penumbraBlurDp * 1.45f,
                    )
                    assertTrue(
                        "底部画布外扩留白(${spec.canvasPadBottomDp}dp)必须大于最大向下偏移与柔焦半影半径",
                        spec.canvasPadBottomDp > spec.penumbraOffsetYDp + spec.penumbraBlurDp * 1.45f,
                    )
                    assertTrue(
                        "顶部画布外扩留白(${spec.canvasPadTopDp}dp)必须大于接触暗缝扩散半径",
                        spec.canvasPadTopDp >= spec.contactAoSpreadDp * 3.0f,
                    )
                }
            }
        }
    }

    @Test
    fun topLightDirectionConsistencyAndHorizontalMirrorSymmetryHold() {
        // 1. 顶部射灯俯射角增大时，三级垂直投影单调向下拉长
        val angles = listOf(14f, 24f, 34f, 46f)
        val specsByAngle = angles.map { angle ->
            contract.computePhysicalWallShadowSpec(
                gyroTiltX = 0f,
                gyroTiltY = 0f,
                deckTiltDegrees = 0f,
                spotlightAngleDeg = angle,
                enableDynamicLight = true,
            )
        }
        for (i in 0 until specsByAngle.lastIndex) {
            assertTrue(
                "射灯俯射角增大时接触 AO 向下偏移应单调递增",
                specsByAngle[i + 1].contactAoOffsetYDp >= specsByAngle[i].contactAoOffsetYDp,
            )
            assertTrue(
                "射灯俯射角增大时定向本影向下偏移应严格递增",
                specsByAngle[i + 1].umbraOffsetYDp > specsByAngle[i].umbraOffsetYDp,
            )
            assertTrue(
                "射灯俯射角增大时柔和半影向下偏移应严格递增",
                specsByAngle[i + 1].penumbraOffsetYDp > specsByAngle[i].penumbraOffsetYDp,
            )
        }

        // 2. 陀螺仪垂直倾角 gyroTiltY 单调驱动本影与半影垂直位移
        val tiltYs = listOf(-0.8f, -0.3f, 0f, 0.3f, 0.8f)
        val specsByTiltY = tiltYs.map { ty ->
            contract.computePhysicalWallShadowSpec(gyroTiltX = 0f, gyroTiltY = ty, enableDynamicLight = true)
        }
        for (i in 0 until specsByTiltY.lastIndex) {
            assertTrue(specsByTiltY[i + 1].umbraOffsetYDp > specsByTiltY[i].umbraOffsetYDp)
            assertTrue(specsByTiltY[i + 1].penumbraOffsetYDp > specsByTiltY[i].penumbraOffsetYDp)
        }

        // 3. 水平方向严格镜像对称：(+tx, +deckDeg) 与 (-tx, -deckDeg) 产出的三级水平偏移精确相反
        val pos = contract.computePhysicalWallShadowSpec(
            gyroTiltX = 0.55f,
            gyroTiltY = 0.15f,
            deckTiltDegrees = 18f,
            enableDynamicLight = true,
        )
        val neg = contract.computePhysicalWallShadowSpec(
            gyroTiltX = -0.55f,
            gyroTiltY = 0.15f,
            deckTiltDegrees = -18f,
            enableDynamicLight = true,
        )
        assertEquals(-pos.contactAoOffsetXDp, neg.contactAoOffsetXDp, 1e-5f)
        assertEquals(-pos.umbraOffsetXDp, neg.umbraOffsetXDp, 1e-5f)
        assertEquals(-pos.penumbraOffsetXDp, neg.penumbraOffsetXDp, 1e-5f)
        assertEquals(pos.umbraOffsetYDp, neg.umbraOffsetYDp, 1e-5f)
        assertEquals(pos.penumbraOffsetYDp, neg.penumbraOffsetYDp, 1e-5f)
        // 三级水平偏移方向必须一致且幅度递增（|AO| < |Umbra| < |Penumbra|）
        assertTrue(pos.contactAoOffsetXDp < 0f && pos.umbraOffsetXDp < 0f && pos.penumbraOffsetXDp < 0f)
        assertTrue(abs(pos.contactAoOffsetXDp) < abs(pos.umbraOffsetXDp))
        assertTrue(abs(pos.umbraOffsetXDp) < abs(pos.penumbraOffsetXDp))
    }

    @Test
    fun recedingSideCardsSmoothlyAttenuateShadowDepthAndSoftenSpread() {
        val slots = listOf(0f, 0.5f, 1.0f, 1.5f, 2.0f)
        val specs = slots.map { slot ->
            contract.computePhysicalWallShadowSpec(
                gyroTiltX = 0.1f,
                gyroTiltY = 0f,
                deckTiltDegrees = 0f,
                deckSlotOffset = slot,
                enableDynamicLight = true,
            )
        }

        assertEquals(1f, specs.first().sideCardDepthFactor, 1e-6f)
        for (i in 0 until specs.lastIndex) {
            assertTrue(
                "退远侧卡深度因子必须单调递减",
                specs[i + 1].sideCardDepthFactor < specs[i].sideCardDepthFactor,
            )
            assertTrue(
                "退远侧卡接触 AO 强度应平滑衰减",
                specs[i + 1].contactAoAlpha < specs[i].contactAoAlpha,
            )
            assertTrue(
                "退远侧卡定向本影强度应平滑衰减",
                specs[i + 1].umbraAlpha < specs[i].umbraAlpha,
            )
            assertTrue(
                "退远侧卡柔和半影强度应平滑衰减",
                specs[i + 1].penumbraAlpha < specs[i].penumbraAlpha,
            )
            assertTrue(
                "退远侧卡柔和半影应更自然散开",
                specs[i + 1].penumbraBlurDp > specs[i].penumbraBlurDp,
            )
        }

        // 左右对称槽位深度衰减严格一致
        val leftSide = contract.computeSideCardDepthFactor(-1.2f)
        val rightSide = contract.computeSideCardDepthFactor(1.2f)
        assertEquals(leftSide, rightSide, 1e-6f)
    }

    @Test
    fun thermalGuardReturnsZeroAllocationStaticSpecAndDefendsNonFiniteInputs() {
        // 1. THERMAL_GUARD 焦点卡直出预计算静态常量实例（零每帧分配）
        val staticA = contract.computePhysicalWallShadowSpec(
            gyroTiltX = 0.9f,
            gyroTiltY = -0.7f,
            deckTiltDegrees = 32f,
            deckSlotOffset = 0f,
            enableDynamicLight = false,
        )
        val staticB = contract.computePhysicalWallShadowSpec(
            gyroTiltX = -0.8f,
            gyroTiltY = 0.6f,
            deckTiltDegrees = -25f,
            deckSlotOffset = 0f,
            enableDynamicLight = false,
        )
        assertSame("THERMAL_GUARD 焦点卡必须复用静态单例零分配", contract.STATIC_PHYSICAL_SHADOW_SPEC, staticA)
        assertSame(staticA, staticB)
        assertTrue(staticA.isThermalGuard)
        assertFalse(staticA.isDynamic)
        assertEquals(0f, staticA.contactAoOffsetXDp, 1e-6f)
        assertEquals(0f, staticA.umbraOffsetXDp, 1e-6f)
        assertEquals(0f, staticA.penumbraOffsetXDp, 1e-6f)
        assertEquals("THERMAL_GUARD 应跳过半影噪声采样", 0f, staticA.wallRoughnessModulation, 1e-6f)
        assertPhysicalShadowInBounds(staticA)

        val staticMat = contract.computeMatRabbetShadowSpec(
            lightX = 0.8f,
            lightY = -0.9f,
            enableDynamicLight = false,
        )
        assertSame("THERMAL_GUARD 卡纸压合阴影必须复用静态单例", contract.STATIC_MAT_RABBET_SHADOW_SPEC, staticMat)
        assertTrue(staticMat.isThermalGuard)

        // 2. NaN / +Infinity / -Infinity / 极端越界输入全面防御
        val nonFiniteWall = contract.computePhysicalWallShadowSpec(
            gyroTiltX = Float.NaN,
            gyroTiltY = Float.POSITIVE_INFINITY,
            deckTiltDegrees = Float.NEGATIVE_INFINITY,
            deckSlotOffset = Float.NaN,
            spotlightAngleDeg = Float.POSITIVE_INFINITY,
            enableDynamicLight = true,
        )
        assertPhysicalShadowInBounds(nonFiniteWall)
        assertEquals(0f, nonFiniteWall.umbraOffsetXDp, 1e-6f)
        assertEquals(1f, nonFiniteWall.sideCardDepthFactor, 1e-6f)

        val extremeWall = contract.computePhysicalWallShadowSpec(
            gyroTiltX = 999f,
            gyroTiltY = -999f,
            deckTiltDegrees = 720f,
            deckSlotOffset = 999f,
            spotlightAngleDeg = 180f,
            enableDynamicLight = true,
        )
        assertPhysicalShadowInBounds(extremeWall)

        val nonFiniteMat = contract.computeMatRabbetShadowSpec(
            lightX = Float.NaN,
            lightY = Float.NEGATIVE_INFINITY,
            enableDynamicLight = true,
        )
        assertMatRabbetShadowValid(nonFiniteMat)
    }

    @Test
    fun matRabbetShadowEnforcesTopGreaterThanBottomAndAsymmetricSidesAndGlassGlareCap() {
        val lightSamples = listOf(-0.9f, -0.4f, 0f, 0.4f, 0.9f)
        for (lx in lightSamples) {
            for (ly in lightSamples) {
                val spec = contract.computeMatRabbetShadowSpec(
                    lightX = lx,
                    lightY = ly,
                    enableDynamicLight = true,
                )
                assertMatRabbetShadowValid(spec)
                // 核心物理规律：顶部 45° 卡纸斜切口压合阴影严格深于且浓于底边
                assertTrue(
                    "顶部卡纸压合阴影深度(${spec.topShadowDepthDp})必须严格大于底边(${spec.bottomShadowDepthDp})",
                    spec.topShadowDepthDp > spec.bottomShadowDepthDp,
                )
                assertTrue(
                    "顶部卡纸压合阴影不透明度(${spec.topShadowAlpha})必须严格大于底边(${spec.bottomShadowAlpha})",
                    spec.topShadowAlpha > spec.bottomShadowAlpha,
                )
                // 底部朝上 45° 斜切面捕获 3600K 暖白掠射高光，显著亮于顶部朝下背光暗面
                assertTrue(
                    "底部朝上 45° 斜切面高光权重必须大于顶部背光暗面权重",
                    spec.bottomBevelHighlightAlpha > spec.topBevelShadeAlpha,
                )
            }
        }

        // 左右按顶光水平方向不对称：顶光偏左时左压影 > 右压影，顶光偏右时右压影 > 左压影
        val leftLit = contract.computeMatRabbetShadowSpec(lightX = -0.65f, lightY = -0.35f, enableDynamicLight = true)
        val rightLit = contract.computeMatRabbetShadowSpec(lightX = 0.65f, lightY = -0.35f, enableDynamicLight = true)
        assertTrue("主光偏左时左压影应深于右压影", leftLit.leftShadowDepthDp > leftLit.rightShadowDepthDp)
        assertTrue("主光偏右时右压影应深于左压影", rightLit.rightShadowDepthDp > rightLit.leftShadowDepthDp)
        assertEquals(leftLit.leftShadowDepthDp, rightLit.rightShadowDepthDp, 1e-5f)

        // 防眩博物馆玻璃反光硬上限严格 <= 0.065f
        assertTrue(
            "防眩博物馆玻璃反光硬上限必须 <= 0.065f",
            MuseumLightingPhysicsContract.MAX_GLASS_GLINT_ALPHA <= 0.065f + 1e-6f,
        )
        val glassSpec = MuseumLightingPhysicsContract.computeGlassGlintSpec(
            lightVector = MuseumLightVector(lightX = 1f, lightY = 1f, isDynamic = true),
            aspectRatio = 1.33f,
        )
        assertTrue(
            "防眩博物馆玻璃主掠射反光必须严格 <= 0.065f (actual=${glassSpec.primaryAlpha})",
            glassSpec.primaryAlpha <= 0.065f + 1e-6f,
        )
    }

    private fun assertPhysicalShadowInBounds(spec: FramePhysicalShadowSpec) {
        assertTrue(spec.contactAoOffsetXDp.isFinite() && abs(spec.contactAoOffsetXDp) <= contract.MAX_CONTACT_AO_OFFSET_X_DP + 1e-5f)
        assertTrue(spec.contactAoOffsetYDp.isFinite() && spec.contactAoOffsetYDp in contract.MIN_CONTACT_AO_OFFSET_Y_DP..contract.MAX_CONTACT_AO_OFFSET_Y_DP)
        assertTrue(spec.contactAoSpreadDp.isFinite() && spec.contactAoSpreadDp in contract.MIN_CONTACT_AO_SPREAD_DP..contract.MAX_CONTACT_AO_SPREAD_DP)
        assertTrue(spec.contactAoAlpha.isFinite() && spec.contactAoAlpha in contract.MIN_CONTACT_AO_ALPHA..contract.MAX_CONTACT_AO_ALPHA)

        assertTrue(spec.umbraOffsetXDp.isFinite() && abs(spec.umbraOffsetXDp) <= contract.MAX_UMBRA_OFFSET_X_DP + 1e-5f)
        assertTrue(spec.umbraOffsetYDp.isFinite() && spec.umbraOffsetYDp in contract.MIN_UMBRA_OFFSET_Y_DP..contract.MAX_UMBRA_OFFSET_Y_DP)
        assertTrue(spec.umbraBlurDp.isFinite() && spec.umbraBlurDp in contract.MIN_UMBRA_BLUR_DP..contract.MAX_UMBRA_BLUR_DP)
        assertTrue(spec.umbraAlpha.isFinite() && spec.umbraAlpha in contract.MIN_UMBRA_ALPHA..contract.MAX_UMBRA_ALPHA)
        assertTrue(spec.trapezoidPerspectiveSpread.isFinite() && spec.trapezoidPerspectiveSpread in contract.MIN_TRAPEZOID_SPREAD..contract.MAX_TRAPEZOID_SPREAD)

        assertTrue(spec.penumbraOffsetXDp.isFinite() && abs(spec.penumbraOffsetXDp) <= contract.MAX_PENUMBRA_OFFSET_X_DP + 1e-5f)
        assertTrue(spec.penumbraOffsetYDp.isFinite() && spec.penumbraOffsetYDp in contract.MIN_PENUMBRA_OFFSET_Y_DP..contract.MAX_PENUMBRA_OFFSET_Y_DP)
        assertTrue(spec.penumbraBlurDp.isFinite() && spec.penumbraBlurDp in contract.MIN_PENUMBRA_BLUR_DP..contract.MAX_PENUMBRA_BLUR_DP)
        assertTrue(spec.penumbraAlpha.isFinite() && spec.penumbraAlpha in contract.MIN_PENUMBRA_ALPHA..contract.MAX_PENUMBRA_ALPHA)
        assertTrue(spec.wallRoughnessModulation.isFinite() && spec.wallRoughnessModulation in 0f..1f)
        assertTrue(spec.sideCardDepthFactor.isFinite() && spec.sideCardDepthFactor in contract.MIN_SIDE_CARD_DEPTH_FACTOR..1f)
    }

    private fun assertMatRabbetShadowValid(spec: MatRabbetShadowSpec) {
        assertTrue(spec.topShadowDepthDp.isFinite() && spec.topShadowDepthDp in contract.MIN_MAT_TOP_SHADOW_DP..contract.MAX_MAT_TOP_SHADOW_DP)
        assertTrue(spec.topShadowAlpha.isFinite() && spec.topShadowAlpha in 0.25f..0.55f)
        assertTrue(spec.leftShadowDepthDp.isFinite() && spec.leftShadowDepthDp in contract.MIN_MAT_SIDE_SHADOW_DP..contract.MAX_MAT_SIDE_SHADOW_DP)
        assertTrue(spec.rightShadowDepthDp.isFinite() && spec.rightShadowDepthDp in contract.MIN_MAT_SIDE_SHADOW_DP..contract.MAX_MAT_SIDE_SHADOW_DP)
        assertTrue(spec.bottomShadowDepthDp.isFinite() && spec.bottomShadowDepthDp in contract.MIN_MAT_BOTTOM_SHADOW_DP..contract.MAX_MAT_BOTTOM_SHADOW_DP)
        assertTrue(spec.bottomShadowAlpha.isFinite() && spec.bottomShadowAlpha in 0.04f..0.15f)
        assertTrue(spec.bottomBevelHighlightAlpha.isFinite() && spec.bottomBevelHighlightAlpha in 0.70f..1.0f)
        assertTrue(spec.topBevelShadeAlpha.isFinite() && spec.topBevelShadeAlpha in 0.18f..0.50f)
    }
}
