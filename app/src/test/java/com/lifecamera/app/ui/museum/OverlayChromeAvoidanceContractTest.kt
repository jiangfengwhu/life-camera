package com.lifecamera.app.ui.museum

import com.lifecamera.app.shaders.PhotoDissolveRebuildShader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 第 53 轮纯 Kotlin 单元测试：
 * 1. [OverlayChromeAvoidanceContract] 相机上滑顶栏状态栏避让与收隐区间、暗房下拉底栏收隐区间及越界钳位；
 * 2. [ArtworkFrameProportions.computeInnerApertureBounds] 3D 画框内窗孔径裁切几何；
 * 3. [PhotoDissolveRebuildShader] 越界透明守卫与 `MuseumArtworkFrame`/`MuseumGalleryScreen` 静态红线校验。
 */
class OverlayChromeAvoidanceContractTest {

    @Test
    fun topChromeAvoidsStatusBarAndFadesSmoothlyBetween008And042() {
        val clearancePx = 12f
        val atZero = OverlayChromeAvoidanceContract.computeTopChromeAvoidance(
            cameraRevealProgress = 0f,
            requestedUpwardOffsetYPx = 0f,
            safeTopClearancePx = clearancePx,
        )
        assertEquals(1f, atZero.alpha, 0.0001f)
        assertEquals(0f, atZero.translationYPx, 0.0001f)

        val atStart = OverlayChromeAvoidanceContract.computeTopChromeAvoidance(
            cameraRevealProgress = 0.08f,
            requestedUpwardOffsetYPx = -40f,
            safeTopClearancePx = clearancePx,
        )
        assertEquals(1f, atStart.alpha, 0.0001f)
        assertTrue("顶栏上移不得越过状态栏安全余量", atStart.translationYPx >= -clearancePx)

        val atMid = OverlayChromeAvoidanceContract.computeTopChromeAvoidance(
            cameraRevealProgress = 0.25f,
            requestedUpwardOffsetYPx = -300f,
            safeTopClearancePx = clearancePx,
        )
        assertTrue("中段 alpha 应严格位于 (0, 1)", atMid.alpha in 0.01f..0.99f)
        assertEquals("大负位移必须严格钳制在 -safeTopClearancePx", -clearancePx, atMid.translationYPx, 0.0001f)

        val atEnd = OverlayChromeAvoidanceContract.computeTopChromeAvoidance(
            cameraRevealProgress = 0.42f,
            requestedUpwardOffsetYPx = -480f,
            safeTopClearancePx = clearancePx,
        )
        assertEquals(0f, atEnd.alpha, 0.0001f)
        assertEquals(-clearancePx, atEnd.translationYPx, 0.0001f)

        val atFull = OverlayChromeAvoidanceContract.computeTopChromeAvoidance(
            cameraRevealProgress = 1f,
            requestedUpwardOffsetYPx = -600f,
            safeTopClearancePx = 0f,
        )
        assertEquals(0f, atFull.alpha, 0.0001f)
        assertEquals("安全余量为 0 时顶栏位移严格为 0，绝不进入状态栏", 0f, atFull.translationYPx, 0.0001f)
    }

    @Test
    fun bottomChromeHidesWhenDarkroomDrawerOrCameraOpens() {
        val rest = OverlayChromeAvoidanceContract.computeBottomChromeAvoidance(
            darkroomProgress = 0f,
            cameraRevealProgress = 0f,
            maxRetreatShiftPx = 36f,
        )
        assertEquals(1f, rest.alpha, 0.0001f)
        assertEquals(0f, rest.translationYPx, 0.0001f)

        val darkroomAtThreshold = OverlayChromeAvoidanceContract.computeBottomChromeAvoidance(
            darkroomProgress = 0.08f,
            cameraRevealProgress = 0f,
            maxRetreatShiftPx = 36f,
        )
        assertEquals(1f, darkroomAtThreshold.alpha, 0.0001f)

        val darkroomMid = OverlayChromeAvoidanceContract.computeBottomChromeAvoidance(
            darkroomProgress = 0.21f,
            cameraRevealProgress = 0f,
            maxRetreatShiftPx = 36f,
        )
        assertTrue("暗房抽屉展开中段底栏应平滑半隐", darkroomMid.alpha in 0.01f..0.99f)
        assertTrue("暗房抽屉展开中段底栏应轻微下退", darkroomMid.translationYPx > 0f && darkroomMid.translationYPx < 36f)

        val darkroomHalfSheet = OverlayChromeAvoidanceContract.computeBottomChromeAvoidance(
            darkroomProgress = 0.58f,
            cameraRevealProgress = 0f,
            maxRetreatShiftPx = 36f,
        )
        assertEquals("暗房半屏态首页底栏必须完全隐退消除双横杠", 0f, darkroomHalfSheet.alpha, 0.0001f)
        assertEquals(36f, darkroomHalfSheet.translationYPx, 0.0001f)

        val cameraOpen = OverlayChromeAvoidanceContract.computeBottomChromeAvoidance(
            darkroomProgress = 0f,
            cameraRevealProgress = 0.50f,
            maxRetreatShiftPx = 36f,
        )
        assertEquals("相机展开态首页底栏应完全隐退", 0f, cameraOpen.alpha, 0.0001f)
    }

    @Test
    fun overlayChromeAvoidanceClampsOutOfRangeAndNonFiniteInputsSafely() {
        val topInvalid = OverlayChromeAvoidanceContract.computeTopChromeAvoidance(
            cameraRevealProgress = Float.NaN,
            requestedUpwardOffsetYPx = Float.NEGATIVE_INFINITY,
            safeTopClearancePx = -10f,
        )
        assertEquals(1f, topInvalid.alpha, 0.0001f)
        assertEquals(0f, topInvalid.translationYPx, 0.0001f)

        val topOverflow = OverlayChromeAvoidanceContract.computeTopChromeAvoidance(
            cameraRevealProgress = 2.5f,
            requestedUpwardOffsetYPx = -999f,
            safeTopClearancePx = 8f,
        )
        assertEquals(0f, topOverflow.alpha, 0.0001f)
        assertEquals(-8f, topOverflow.translationYPx, 0.0001f)

        val bottomInvalid = OverlayChromeAvoidanceContract.computeBottomChromeAvoidance(
            darkroomProgress = Float.POSITIVE_INFINITY,
            cameraRevealProgress = -0.5f,
            maxRetreatShiftPx = Float.NaN,
        )
        assertEquals(1f, bottomInvalid.alpha, 0.0001f)
        assertEquals(0f, bottomInvalid.translationYPx, 0.0001f)
    }

    @Test
    fun innerApertureBoundsStrictlyContainedInside3DArtworkFrame() {
        val frameW = 320f
        val frameH = 400f
        val bounds = ArtworkFrameProportions.computeInnerApertureBounds(
            frameWidthDp = frameW,
            frameHeightDp = frameH,
        )
        assertEquals(ArtworkFrameProportions.totalSideInsetDp(), bounds.leftDp, 0.001f)
        assertEquals(ArtworkFrameProportions.totalTopInsetDp(), bounds.topDp, 0.001f)
        assertEquals(frameW - ArtworkFrameProportions.totalSideInsetDp() * 2f, bounds.widthDp, 0.001f)
        assertEquals(
            frameH - ArtworkFrameProportions.totalTopInsetDp() - ArtworkFrameProportions.totalBottomInsetDp(),
            bounds.heightDp,
            0.001f,
        )
        assertTrue("内窗宽度必须严格大于 0 且小于外框宽", bounds.widthDp > 0f && bounds.widthDp < frameW)
        assertTrue("内窗高度必须严格大于 0 且小于外框高", bounds.heightDp > 0f && bounds.heightDp < frameH)
        assertTrue("内窗右沿必须严格落在外框以内", bounds.leftDp + bounds.widthDp < frameW)
        assertTrue("内窗底沿必须严格落在外框以内", bounds.topDp + bounds.heightDp < frameH)

        // 异常/极小尺寸防御
        val zeroBounds = ArtworkFrameProportions.computeInnerApertureBounds(0f, -20f)
        assertEquals(0f, zeroBounds.widthDp, 0.001f)
        assertEquals(0f, zeroBounds.heightDp, 0.001f)

        val nanBounds = ArtworkFrameProportions.computeInnerApertureBounds(Float.NaN, Float.POSITIVE_INFINITY)
        assertEquals(0f, nanBounds.widthDp, 0.001f)
        assertEquals(0f, nanBounds.heightDp, 0.001f)
    }

    @Test
    fun staticAuditVerifiesFrameApertureClipAndChromeAvoidanceWiring() {
        val shaderSrc = PhotoDissolveRebuildShader.SOURCE
        assertTrue(
            "PhotoDissolveRebuildShader 必须在 AGSL 内对越界 fragCoord 返回透明 half4(0.0)",
            shaderSrc.contains("fragCoord.x < 0.0 || fragCoord.y < 0.0 || fragCoord.x >= res.x || fragCoord.y >= res.y") &&
                shaderSrc.contains("return half4(0.0);"),
        )
        assertFalse("AGSL 严禁使用 dFdx", shaderSrc.contains("dFdx"))
        assertFalse("AGSL 严禁使用 dFdy", shaderSrc.contains("dFdy"))
        assertTrue("AGSL 必须保留 0.018 TPDF 微抖动", shaderSrc.contains("0.018"))

        val frameSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()
        assertTrue("内窗容器必须启用硬件级 .clipToBounds()", frameSrc.contains(".clipToBounds()"))
        assertTrue("内窗容器必须使用 RoundedCornerShape 裁切", frameSrc.contains(".clip(innerApertureShape)"))
        assertTrue("像素针瀑布 AsyncImage graphicsLayer 必须开启 clip = true", frameSrc.contains("clip = true"))
        assertTrue("像素针瀑布 AsyncImage graphicsLayer 必须显式设置 shape = RectangleShape", frameSrc.contains("shape = RectangleShape"))

        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        assertTrue("MuseumGalleryScreen 必须接入 OverlayChromeAvoidanceContract", gallerySrc.contains("OverlayChromeAvoidanceContract.computeTopChromeAvoidance("))
        assertTrue("MuseumGalleryScreen 必须接入底栏暗房收隐契约", gallerySrc.contains("OverlayChromeAvoidanceContract.computeBottomChromeAvoidance("))
        assertFalse("严禁使用 fadeIn(", gallerySrc.contains("fade" + "In("))
        assertFalse("严禁使用 fadeOut(", gallerySrc.contains("fade" + "Out("))
        assertFalse("严禁使用 Crossfade(", gallerySrc.contains("Cross" + "fade("))
    }
}
