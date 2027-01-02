package com.lifecamera.app.ui.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * R105 单元测试与源码契约审计：
 * 1. Pico Cam 中部水平左滑（含微斜角）100% 路由至切相册，绝不误触展开专业相机；
 * 2. 全屏专业相机顶部/取景区向下滑（含 dx = 0, dy = +400）稳定触发收起，拨盘/滚轮活跃时不误触；
 * 3. 双指捏合仅更新硬件变焦倍率，绝不修改 proExpandAnim 或折叠专业相机；
 * 4. 专业相机「返回随身相机」按钮替换为向下收起微弧箭头，零新增 Canvas(，零 fadeIn/fadeOut/Crossfade。
 */
class Round105CameraGesturesAndCollapseIconTest {

    // ================= 1. Pico Cam 方向锁定：横滑切相册绝不误触展开专业相机 =================

    @Test
    fun picoHorizontalLeftSwipe_pureAndSlightAngle_alwaysRoutesToAlbumPagerNeverExpandsPro() {
        val touchSlop = 24f

        // 纯水平左滑：dx = -650, dy = 0（真机复现场景 x: 850 -> 200, y: 1500）
        val pureHorizontal = DualFormGestureRoutingContract.resolvePicoGestureAxis(
            totalDx = -650f,
            totalDy = 0f,
            touchSlopPx = touchSlop,
            startedAboveChassis = false,
            isOnAlbumPage = false,
            startProExpand = 0f,
            isCapturing = false,
        )
        assertEquals(PicoGestureAxis.HORIZONTAL_PICO_PAGER, pureHorizontal)

        // 带微向上斜角的水平左滑：dx = -650, dy = -40（此前容易误触上拉展开 Pro）
        val slightUpAngle = DualFormGestureRoutingContract.resolvePicoGestureAxis(
            totalDx = -650f,
            totalDy = -40f,
            touchSlopPx = touchSlop,
            startedAboveChassis = false,
            isOnAlbumPage = false,
            startProExpand = 0f,
            isCapturing = false,
        )
        assertEquals(PicoGestureAxis.HORIZONTAL_PICO_PAGER, slightUpAngle)

        // 起步阶段小位移横滑带微斜角：dx = -42, dy = -28（|dx| = 42 > 28 * 1.25 = 35）
        val earlyHorizontalLock = DualFormGestureRoutingContract.resolvePicoGestureAxis(
            totalDx = -42f,
            totalDy = -28f,
            touchSlopPx = touchSlop,
            startedAboveChassis = false,
            isOnAlbumPage = false,
            startProExpand = 0f,
            isCapturing = false,
        )
        assertEquals(PicoGestureAxis.HORIZONTAL_PICO_PAGER, earlyHorizontalLock)

        // 对角线歧义角（dx = -30, dy = -26）：|dx| <= |dy| * 1.25 且 -dy <= |dx| * 1.35 → 保持 UNDECIDED 绝不误触 Pro
        val ambiguousDiagonal = DualFormGestureRoutingContract.resolvePicoGestureAxis(
            totalDx = -30f,
            totalDy = -26f,
            touchSlopPx = touchSlop,
            startedAboveChassis = false,
            isOnAlbumPage = false,
            startProExpand = 0f,
            isCapturing = false,
        )
        assertEquals(PicoGestureAxis.UNDECIDED, ambiguousDiagonal)
        assertNotEquals(PicoGestureAxis.VERTICAL_EXPAND_TO_PRO, ambiguousDiagonal)

        // 明确垂直上拉（-dy > |dx| * 1.35f）→ 才允许展开专业相机
        val clearVerticalPullUp = DualFormGestureRoutingContract.resolvePicoGestureAxis(
            totalDx = -20f,
            totalDy = -60f,
            touchSlopPx = touchSlop,
            startedAboveChassis = false,
            isOnAlbumPage = false,
            startProExpand = 0f,
            isCapturing = false,
        )
        assertEquals(PicoGestureAxis.VERTICAL_EXPAND_TO_PRO, clearVerticalPullUp)

        // 在相册页向右滑回相机（dx = +480, dy = -30）→ 100% 路由至水平翻页
        val albumBackToCamera = DualFormGestureRoutingContract.resolvePicoGestureAxis(
            totalDx = 480f,
            totalDy = -30f,
            touchSlopPx = touchSlop,
            startedAboveChassis = false,
            isOnAlbumPage = true,
            startProExpand = 0f,
            isCapturing = false,
        )
        assertEquals(PicoGestureAxis.HORIZONTAL_PICO_PAGER, albumBackToCamera)

        // 在相册页垂直上滑绝不展开专业相机
        val albumVerticalUp = DualFormGestureRoutingContract.resolvePicoGestureAxis(
            totalDx = 0f,
            totalDy = -120f,
            touchSlopPx = touchSlop,
            startedAboveChassis = false,
            isOnAlbumPage = true,
            startProExpand = 0f,
            isCapturing = false,
        )
        assertNotEquals(PicoGestureAxis.VERTICAL_EXPAND_TO_PRO, albumVerticalUp)
    }

    // ================= 2. 全屏专业相机顶部/取景区向下滑稳定触发收起 =================

    @Test
    fun proFullscreenTopAndViewfinderPullDown_reliablyCollapsesAndRespectsDialLock() {
        val touchSlop = 24f

        // 顶部/取景区明显向下滑：dx = 0, dy = +400 → 锁定下拉并稳定触发收起（绝不回弹 STAY_PRO）
        assertTrue(
            "dx=0, dy=+400 必须锁定 Pro 下拉收起通道",
            DualFormGestureRoutingContract.shouldLockProPullDown(
                totalDx = 0f,
                totalDy = 400f,
                touchSlopPx = touchSlop,
                isDialOrWheelActive = false,
                isCapturing = false,
            ),
        )
        val release400On2400 = DualFormGestureRoutingContract.resolveProPullDownReleaseAction(
            totalPullDownPx = 400f,
            velocityDownPxPerSec = 0f,
            screenHeightPx = 2400f,
            touchSlopPx = touchSlop,
        )
        assertNotEquals("dy=+400 在 2400px 屏高下必须稳定收起", ProReturnAction.STAY_PRO, release400On2400)
        assertEquals(ProReturnAction.COLLAPSE_TO_PICO, release400On2400)

        val release400On1920 = DualFormGestureRoutingContract.resolveProPullDownReleaseAction(
            totalPullDownPx = 400f,
            velocityDownPxPerSec = 0f,
            screenHeightPx = 1920f,
            touchSlopPx = touchSlop,
        )
        assertEquals(ProReturnAction.CLOSE_TO_GALLERY, release400On1920)

        // 真机长距离下拉（540,300 -> 540,1600, dy = +1300）→ 直接收起回首页画廊
        val release1300 = DualFormGestureRoutingContract.resolveProPullDownReleaseAction(
            totalPullDownPx = 1300f,
            velocityDownPxPerSec = 620f,
            screenHeightPx = 2400f,
            touchSlopPx = touchSlop,
        )
        assertEquals(ProReturnAction.CLOSE_TO_GALLERY, release1300)

        // 横向滑电光紫滚轮（dx = 180, dy = 45）→ 不满足 dy > |dx| * 1.35f，绝不误触下拉
        assertFalse(
            DualFormGestureRoutingContract.shouldLockProPullDown(
                totalDx = 180f,
                totalDy = 45f,
                touchSlopPx = touchSlop,
                isDialOrWheelActive = false,
                isCapturing = false,
            ),
        )

        // 拨盘/滚轮操作中 → 绝不抢占下拉
        assertFalse(
            DualFormGestureRoutingContract.shouldLockProPullDown(
                totalDx = 0f,
                totalDy = 400f,
                touchSlopPx = touchSlop,
                isDialOrWheelActive = true,
                isCapturing = false,
            ),
        )

        // 轻微误触松手（dy = 50px, vy = 0）→ 平滑回弹保持专业相机
        assertEquals(
            ProReturnAction.STAY_PRO,
            DualFormGestureRoutingContract.resolveProPullDownReleaseAction(
                totalPullDownPx = 50f,
                velocityDownPxPerSec = 0f,
                screenHeightPx = 2400f,
                touchSlopPx = touchSlop,
            ),
        )
    }

    // ================= 3. 双指捏合仅更新硬件变焦，绝不折叠专业相机 =================

    @Test
    fun pinchZoom_updatesZoomRatioWithinRangeAndNeverMutatesProExpand() {
        // 外扩放大：1.0x * 1.5 -> 1.5x
        assertEquals(
            1.5f,
            DualFormGestureRoutingContract.computePinchZoomRatio(
                currentZoomRatio = 1.0f,
                zoomFactor = 1.5f,
                minZoom = 0.5f,
                maxZoom = 5.0f,
            ),
            1e-4f,
        )

        // 内捏缩小：2.0x * 0.5 -> 1.0x（不低于 minZoom）
        assertEquals(
            1.0f,
            DualFormGestureRoutingContract.computePinchZoomRatio(
                currentZoomRatio = 2.0f,
                zoomFactor = 0.5f,
                minZoom = 0.5f,
                maxZoom = 5.0f,
            ),
            1e-4f,
        )

        // 边界钳位与 NaN/Infinity 防御
        assertEquals(
            5.0f,
            DualFormGestureRoutingContract.computePinchZoomRatio(
                currentZoomRatio = 4.0f,
                zoomFactor = 3.0f,
                minZoom = 0.5f,
                maxZoom = 5.0f,
            ),
            1e-4f,
        )
        assertEquals(
            0.5f,
            DualFormGestureRoutingContract.computePinchZoomRatio(
                currentZoomRatio = 0.8f,
                zoomFactor = 0.2f,
                minZoom = 0.5f,
                maxZoom = 5.0f,
            ),
            1e-4f,
        )
        assertEquals(
            1.5f,
            DualFormGestureRoutingContract.computePinchZoomRatio(
                currentZoomRatio = 1.5f,
                zoomFactor = Float.NaN,
                minZoom = 0.5f,
                maxZoom = 5.0f,
            ),
            1e-4f,
        )

        // 接入 CameraHardwareSession 实测：捏合仅更新 session.zoomRatio
        val session = CameraHardwareSession()
        session.configureHardwareZoomRange(minZoom = 0.5f, maxZoom = 5.0f)
        val nextZoom = DualFormGestureRoutingContract.computePinchZoomRatio(
            currentZoomRatio = session.zoomRatio,
            zoomFactor = 1.8f,
            minZoom = session.zoomRange.start,
            maxZoom = session.zoomRange.endInclusive,
        )
        session.updateZoom(nextZoom)
        assertEquals(1.8f, session.zoomRatio, 1e-4f)
    }

    // ================= 4. 源码接入与红线审计 =================

    @Test
    fun sourceAudit_pinchZoomNeverFoldsPro_collapseIconIsChevron_andZeroForbiddenTokens() {
        val hostFile = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt")
        assertTrue("DualFormCameraHost.kt 必须存在", hostFile.exists())
        val src = hostFile.readText()

        // 1. 外层双指捏合块必须接入 computePinchZoomRatio 与 session.updateZoom，绝不能再操控 proExpandAnim.snapTo 或 onCollapseToPico()
        val pinchStart = src.indexOf(".pointerInput(cameraMode, session)")
        assertTrue("必须存在双指硬件变焦 pointerInput(cameraMode, session)", pinchStart >= 0)
        val pinchSlice = src.substring(pinchStart, minOf(src.length, pinchStart + 1800))
        assertTrue("双指捏合必须调用 computePinchZoomRatio", pinchSlice.contains("DualFormGestureRoutingContract.computePinchZoomRatio("))
        assertTrue("双指捏合必须调用 session.updateZoom", pinchSlice.contains("session.updateZoom("))
        assertFalse("双指捏合严禁再调用 proExpandAnim.snapTo", pinchSlice.contains("proExpandAnim.snapTo("))
        assertFalse("双指捏合严禁再调用 onCollapseToPico()", pinchSlice.contains("onCollapseToPico()"))
        assertFalse("双指捏合严禁再调用 onExpandToPro()", pinchSlice.contains("onExpandToPro()"))

        // 2. 顶部「返回随身相机」按钮必须使用向下收起微弧箭头（drawPath + quadraticTo），彻底移除旧双滑块 drawCircle
        val collapseBtnStart = src.indexOf("accessibilityLabel = \"返回随身相机\"")
        assertTrue("必须保留返回随身相机按钮", collapseBtnStart >= 0)
        val nextBtnStart = src.indexOf("ProGraphiteCircleButton(", collapseBtnStart + 1)
        val collapseBtnEnd = if (nextBtnStart > collapseBtnStart) nextBtnStart else minOf(src.length, collapseBtnStart + 2600)
        val collapseBtnSlice = src.substring(collapseBtnStart, collapseBtnEnd)
        assertTrue("返回随身相机按钮必须绘制微弧箭头 drawPath", collapseBtnSlice.contains("drawPath("))
        assertTrue("返回随身相机按钮必须绘制微弧箭头 quadraticTo", collapseBtnSlice.contains("quadraticTo("))
        assertFalse("返回随身相机按钮严禁残留双滑块 drawCircle", collapseBtnSlice.contains("drawCircle("))

        // 3. 零违禁转场 API
        for (token in listOf("fadeIn(", "fadeOut(", "Crossfade(")) {
            assertFalse("DualFormCameraHost.kt 严禁包含 $token", src.contains(token))
        }
    }
}
