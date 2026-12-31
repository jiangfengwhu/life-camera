package com.lifecamera.app.ui.museum

import com.lifecamera.app.data.MemoryRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3D 四面旋转明信片架三区零冲突手势热区、方向锁、边界接力与 3D 棱柱几何契约单元测试。
 */
class PostcardRackGestureContractTest {

    @Test
    fun touchZonesPartitionScreenStrictlyAt22And84Percent() {
        assertEquals(RackTouchZone.TOP_ALBUM, PostcardRackGestureContract.resolveTouchZone(0.0f))
        assertEquals(RackTouchZone.TOP_ALBUM, PostcardRackGestureContract.resolveTouchZone(0.12f))
        assertEquals(RackTouchZone.TOP_ALBUM, PostcardRackGestureContract.resolveTouchZone(0.22f))

        assertEquals(RackTouchZone.MIDDLE_RACK, PostcardRackGestureContract.resolveTouchZone(0.221f))
        assertEquals(RackTouchZone.MIDDLE_RACK, PostcardRackGestureContract.resolveTouchZone(0.50f))
        assertEquals(RackTouchZone.MIDDLE_RACK, PostcardRackGestureContract.resolveTouchZone(0.839f))

        assertEquals(RackTouchZone.BOTTOM_CAMERA, PostcardRackGestureContract.resolveTouchZone(0.84f))
        assertEquals(RackTouchZone.BOTTOM_CAMERA, PostcardRackGestureContract.resolveTouchZone(0.95f))
        assertEquals(RackTouchZone.BOTTOM_CAMERA, PostcardRackGestureContract.resolveTouchZone(1.0f))

        // 非有限浮点安全回退至中部热区
        assertEquals(RackTouchZone.MIDDLE_RACK, PostcardRackGestureContract.resolveTouchZone(Float.NaN))
    }

    @Test
    fun topZonePullDownUnconditionallyRoutesToAlbumDrawerRegardlessOfScrollState() {
        // 即使照片 > 24 张且架体处于中段可滚动状态，顶部热区下拉仍无条件拉出相册抽屉
        val route = PostcardRackGestureContract.resolveGestureRoute(
            zone = RackTouchZone.TOP_ALBUM,
            totalDxDp = 2f,
            totalDyDp = 10f,
            canScrollVertically = true,
            isAtTopEdge = false,
            isAtBottomEdge = false,
        )
        assertEquals(RackGestureRoute.PULL_DOWN_ALBUM, route)
    }

    @Test
    fun bottomZonePullUpUnconditionallyRoutesToCameraRegardlessOfScrollState() {
        // 即使照片 > 24 张且架体未触底，底部热区上滑仍无条件呼出底部相机
        val route = PostcardRackGestureContract.resolveGestureRoute(
            zone = RackTouchZone.BOTTOM_CAMERA,
            totalDxDp = -1.5f,
            totalDyDp = -10f,
            canScrollVertically = true,
            isAtTopEdge = false,
            isAtBottomEdge = false,
        )
        assertEquals(RackGestureRoute.PULL_UP_CAMERA, route)
    }

    @Test
    fun middleZoneRespects8DpSlopAndHorizontalDominanceAxisLock() {
        // 未超 8dp 保持 UNDECIDED，不误拦截点击抽卡
        val belowSlop = PostcardRackGestureContract.resolveGestureRoute(
            zone = RackTouchZone.MIDDLE_RACK,
            totalDxDp = 5f,
            totalDyDp = 6f,
            canScrollVertically = true,
            isAtTopEdge = false,
            isAtBottomEdge = false,
        )
        assertEquals(RackGestureRoute.UNDECIDED, belowSlop)

        // 横向主导（|dx| >= |dy| * 0.9f）锁定 3D 明信片架水平旋转
        val horizontalRoute = PostcardRackGestureContract.resolveGestureRoute(
            zone = RackTouchZone.MIDDLE_RACK,
            totalDxDp = 10f,
            totalDyDp = 10f, // 10 >= 10 * 0.9
            canScrollVertically = true,
            isAtTopEdge = false,
            isAtBottomEdge = false,
        )
        assertEquals(RackGestureRoute.RACK_ROTATE_HORIZONTAL, horizontalRoute)
    }

    @Test
    fun middleZoneWithUpTo24PhotosDoesNotScrollAndHandsOffPast18Dp() {
        assertFalse(PostcardRackGestureContract.canRackScrollVertically(0))
        assertFalse(PostcardRackGestureContract.canRackScrollVertically(24))

        // <= 24 张时向下拖动未满 18dp 保持 UNDECIDED，超 18dp 平滑接力顶部相册抽屉
        assertEquals(
            RackGestureRoute.UNDECIDED,
            PostcardRackGestureContract.resolveGestureRoute(
                zone = RackTouchZone.MIDDLE_RACK,
                totalDxDp = 1f,
                totalDyDp = 14f,
                canScrollVertically = false,
                isAtTopEdge = true,
                isAtBottomEdge = true,
            ),
        )
        assertEquals(
            RackGestureRoute.PULL_DOWN_ALBUM,
            PostcardRackGestureContract.resolveGestureRoute(
                zone = RackTouchZone.MIDDLE_RACK,
                totalDxDp = 1f,
                totalDyDp = 19f,
                canScrollVertically = false,
                isAtTopEdge = true,
                isAtBottomEdge = true,
            ),
        )

        // <= 24 张时向上拖动未满 18dp 保持 UNDECIDED，超 18dp 平滑接力底部相机
        assertEquals(
            RackGestureRoute.UNDECIDED,
            PostcardRackGestureContract.resolveGestureRoute(
                zone = RackTouchZone.MIDDLE_RACK,
                totalDxDp = 1f,
                totalDyDp = -15f,
                canScrollVertically = false,
                isAtTopEdge = true,
                isAtBottomEdge = true,
            ),
        )
        assertEquals(
            RackGestureRoute.PULL_UP_CAMERA,
            PostcardRackGestureContract.resolveGestureRoute(
                zone = RackTouchZone.MIDDLE_RACK,
                totalDxDp = 1f,
                totalDyDp = -18.5f,
                canScrollVertically = false,
                isAtTopEdge = true,
                isAtBottomEdge = true,
            ),
        )
    }

    @Test
    fun middleZoneWithMoreThan24PhotosScrollsVerticallyAndHandsOffAtEdges() {
        assertTrue(PostcardRackGestureContract.canRackScrollVertically(25))
        assertTrue(PostcardRackGestureContract.canRackScrollVertically(40))

        // 中段上下滚动均归属架体纵向滚动
        assertEquals(
            RackGestureRoute.RACK_SCROLL_VERTICAL,
            PostcardRackGestureContract.resolveGestureRoute(
                zone = RackTouchZone.MIDDLE_RACK,
                totalDxDp = 2f,
                totalDyDp = 12f,
                canScrollVertically = true,
                isAtTopEdge = false,
                isAtBottomEdge = false,
            ),
        )
        assertEquals(
            RackGestureRoute.RACK_SCROLL_VERTICAL,
            PostcardRackGestureContract.resolveGestureRoute(
                zone = RackTouchZone.MIDDLE_RACK,
                totalDxDp = 2f,
                totalDyDp = -12f,
                canScrollVertically = true,
                isAtTopEdge = false,
                isAtBottomEdge = false,
            ),
        )

        // 触顶继续下拉超 18dp → 接力系统相册；触底继续上拉超 18dp → 接力底部相机
        assertEquals(
            RackGestureRoute.PULL_DOWN_ALBUM,
            PostcardRackGestureContract.resolveGestureRoute(
                zone = RackTouchZone.MIDDLE_RACK,
                totalDxDp = 1f,
                totalDyDp = 20f,
                canScrollVertically = true,
                isAtTopEdge = true,
                isAtBottomEdge = false,
            ),
        )
        assertEquals(
            RackGestureRoute.PULL_UP_CAMERA,
            PostcardRackGestureContract.resolveGestureRoute(
                zone = RackTouchZone.MIDDLE_RACK,
                totalDxDp = 1f,
                totalDyDp = -20f,
                canScrollVertically = true,
                isAtTopEdge = false,
                isAtBottomEdge = true,
            ),
        )
    }

    @Test
    fun postcardRackGeometrySlotsSortingAndStatusCapsuleAreAccurate() {
        assertEquals(3, PostcardRackContract.computeTierCount(0))
        assertEquals(3, PostcardRackContract.computeTierCount(24))
        assertEquals(4, PostcardRackContract.computeTierCount(25))
        assertEquals(4, PostcardRackContract.computeTierCount(32))
        assertEquals(5, PostcardRackContract.computeTierCount(33))

        // 验证 0..47 所有照片索引与四面槽位严格双射互逆
        for (idx in 0 until 48) {
            val slot = PostcardRackContract.slotLocationForPhotoIndex(idx)
            val back = PostcardRackContract.photoIndexForSlot(slot.sideIndex, slot.tierIndex, slot.columnIndex)
            assertEquals("索引 $idx 与槽位 $slot 必须严格双射", idx, back)
        }

        // Painter's Algorithm 排序：最远背面在前，最前正面在末
        val posesAtZero = PostcardRackContract.computeSortedSideRenderPoses(0f)
        assertEquals(4, posesAtZero.size)
        assertEquals(2, posesAtZero.first().sideIndex) // 180° 背面最远
        assertTrue(posesAtZero.first().isBackFacing)
        assertEquals(0, posesAtZero.last().sideIndex) // 0° 正面最近
        assertFalse(posesAtZero.last().isBackFacing)

        // 90° 磁吸与状态胶囊文案（默认精简显示，仅当 >24 张且离开第 1 层或滚动中时补充层号）
        assertEquals(90f, PostcardRackContract.computeSnapTargetYawDegrees(72f, 0f), 1e-4f)
        assertEquals(1, PostcardRackContract.computeFrontSideIndex(92f))
        assertEquals(
            "24 张明信片 · 第 1 / 4 面",
            PostcardRackContract.formatGalleryStatusCapsule(totalPhotos = 24, currentSideZeroBased = 0),
        )
        assertEquals(
            "30 张明信片 · 第 1 / 4 面",
            PostcardRackContract.formatGalleryStatusCapsule(
                totalPhotos = 30,
                currentSideZeroBased = 0,
                tierCount = 4,
                topVisibleTierOneBased = 1,
                bottomVisibleTierOneBased = 3,
                isScrolling = false,
            ),
        )
        assertEquals(
            "30 张明信片 · 第 1 / 4 面 · 第 1-3 层",
            PostcardRackContract.formatGalleryStatusCapsule(
                totalPhotos = 30,
                currentSideZeroBased = 0,
                tierCount = 4,
                topVisibleTierOneBased = 1,
                bottomVisibleTierOneBased = 3,
                isScrolling = true,
            ),
        )
        assertEquals(
            "30 张明信片 · 第 2 / 4 面 · 第 2-4 层",
            PostcardRackContract.formatGalleryStatusCapsule(
                totalPhotos = 30,
                currentSideZeroBased = 1,
                tierCount = 4,
                topVisibleTierOneBased = 2,
                bottomVisibleTierOneBased = 4,
            ),
        )

        val records = (1..26).map {
            MemoryRecord(
                id = "m_$it",
                photoPath = "/tmp/m_$it.jpg",
                note = "",
                location = "",
                timestampMillis = 1_735_689_600_000L,
            )
        }
        val slot26 = PostcardRackContract.findSlotForRecordId(records, "m_26")
        assertEquals(PostcardSlotLocation(sideIndex = 0, tierIndex = 3, columnIndex = 1), slot26)
    }

    @Test
    fun middleZoneScrollingBackToTopNeverTriggersAlbumDrawerInSameSession() {
        // 非顶起手（startedAtTopEdge = false）滚回触顶瞬间（isAtTopEdge = true），即使累计位移超 18dp 也绝不触发相册抽屉
        val route = PostcardRackGestureContract.resolveGestureRoute(
            zone = RackTouchZone.MIDDLE_RACK,
            totalDxDp = 1f,
            totalDyDp = 42f,
            canScrollVertically = true,
            isAtTopEdge = true,
            isAtBottomEdge = false,
            startedAtTopEdge = false,
            startedAtBottomEdge = false,
        )
        assertEquals(RackGestureRoute.RACK_SCROLL_VERTICAL, route)

        // 橡皮筋过冲阻尼严格为 0.22f
        assertEquals(22f, PostcardRackGestureContract.computeRubberBandOverscrollDelta(100f), 1e-4f)
        assertEquals(0f, PostcardRackGestureContract.computeRubberBandOverscrollDelta(Float.NaN), 1e-4f)
    }

    @Test
    fun topEdgeCooldownBlocksMiddlePullDownFor220MsWhileTopZoneRemainsImmediate() {
        // 触顶松手后 0..219ms 内冷却锁激活，220ms 后自动解除
        assertTrue(PostcardRackGestureContract.isTopEdgeCooldownActive(nowUptimeMs = 1100L, lastTopEdgeReleaseUptimeMs = 1000L))
        assertTrue(PostcardRackGestureContract.isTopEdgeCooldownActive(nowUptimeMs = 1219L, lastTopEdgeReleaseUptimeMs = 1000L))
        assertFalse(PostcardRackGestureContract.isTopEdgeCooldownActive(nowUptimeMs = 1220L, lastTopEdgeReleaseUptimeMs = 1000L))
        assertFalse(PostcardRackGestureContract.isTopEdgeCooldownActive(nowUptimeMs = 1000L, lastTopEdgeReleaseUptimeMs = 0L))

        // 220ms 冷却锁内，中部起手即使已在顶部也绝不触发顶部相册抽屉
        val blockedMiddle = PostcardRackGestureContract.resolveGestureRoute(
            zone = RackTouchZone.MIDDLE_RACK,
            totalDxDp = 0f,
            totalDyDp = 36f,
            canScrollVertically = true,
            isAtTopEdge = true,
            isAtBottomEdge = false,
            startedAtTopEdge = true,
            startedAtBottomEdge = false,
            topEdgeCooldownActive = true,
        )
        assertEquals(RackGestureRoute.RACK_SCROLL_VERTICAL, blockedMiddle)

        // Zone 1（顶部 0%~22%）直接下拉不受 220ms 冷却锁影响，始终无条件拉出相册抽屉
        val topZoneDirect = PostcardRackGestureContract.resolveGestureRoute(
            zone = RackTouchZone.TOP_ALBUM,
            totalDxDp = 0f,
            totalDyDp = 12f,
            canScrollVertically = true,
            isAtTopEdge = true,
            isAtBottomEdge = false,
            startedAtTopEdge = true,
            startedAtBottomEdge = false,
            topEdgeCooldownActive = true,
        )
        assertEquals(RackGestureRoute.PULL_DOWN_ALBUM, topZoneDirect)
    }

    @Test
    fun middleZoneScrollingToBottomNeverTriggersCameraWhileBottomZoneRemainsImmediate() {
        // 非底起手（startedAtBottomEdge = false）滚至触底瞬间（isAtBottomEdge = true），绝不误拉底部相机
        val lockedScroll = PostcardRackGestureContract.resolveGestureRoute(
            zone = RackTouchZone.MIDDLE_RACK,
            totalDxDp = 1f,
            totalDyDp = -42f,
            canScrollVertically = true,
            isAtTopEdge = false,
            isAtBottomEdge = true,
            startedAtTopEdge = false,
            startedAtBottomEdge = false,
        )
        assertEquals(RackGestureRoute.RACK_SCROLL_VERTICAL, lockedScroll)

        // Zone 2（底部 84%~100%）起手上滑始终无条件直达 Pico Cam
        val bottomZoneDirect = PostcardRackGestureContract.resolveGestureRoute(
            zone = RackTouchZone.BOTTOM_CAMERA,
            totalDxDp = 1f,
            totalDyDp = -12f,
            canScrollVertically = true,
            isAtTopEdge = false,
            isAtBottomEdge = false,
            startedAtTopEdge = false,
            startedAtBottomEdge = false,
        )
        assertEquals(RackGestureRoute.PULL_UP_CAMERA, bottomZoneDirect)
    }

    @Test
    fun cornerRodsWeldSeamlesslyToRotatingBaseAndSplitFrontBackByZDepthAcross360Degrees() {
        val prismRadiusPx = 115f
        val cameraDistanceZPx = prismRadiusPx * 4.5f
        val frontNormScale = (cameraDistanceZPx - prismRadiusPx) / cameraDistanceZPx
        val baseCenterYPx = 920f

        // 遍历 0°..355° 任意旋转角，校验底框外边端点与四角立柱底端完全重合且前后分层严格成立
        for (deg in 0 until 360 step 15) {
            val yaw = deg.toFloat()
            val corners = PostcardRackContract.computeCornerProjections(
                effectiveYawDeg = yaw,
                prismRadiusPx = prismRadiusPx,
                cameraDistanceZPx = cameraDistanceZPx,
                frontNormScale = frontNormScale,
                baseCenterYPx = baseCenterYPx,
            )
            assertEquals("必须投影 4 根角立柱", 4, corners.size)

            val segments = PostcardRackContract.computeRotatingBaseSegments(corners, baseCenterYPx)
            val outerEdges = segments.filter { !it.isCrossStrut }
            val crossStruts = segments.filter { it.isCrossStrut }
            assertEquals("方形底框必须有 4 条外边", 4, outerEdges.size)
            assertEquals("方形底框必须有 4 条十字半幅拉杆", 4, crossStruts.size)

            // 每条外边的起止端点必须与对应角立柱底部顶点严格重合（零像素悬空/偏移）
            val orderedCorners = corners.sortedBy { it.cornerIndex }
            outerEdges.forEach { edge ->
                val c0 = orderedCorners[edge.segmentIndex]
                val c1 = orderedCorners[(edge.segmentIndex + 1) % 4]
                assertEquals("yaw=$yaw 边 ${edge.segmentIndex} 起点 X 必须与角立柱焊接重合", c0.screenX, edge.x0, 1e-3f)
                assertEquals("yaw=$yaw 边 ${edge.segmentIndex} 起点 Y 必须与角立柱焊接重合", c0.baseScreenY, edge.y0, 1e-3f)
                assertEquals("yaw=$yaw 边 ${edge.segmentIndex} 终点 X 必须与角立柱焊接重合", c1.screenX, edge.x1, 1e-3f)
                assertEquals("yaw=$yaw 边 ${edge.segmentIndex} 终点 Y 必须与角立柱焊接重合", c1.baseScreenY, edge.y1, 1e-3f)
            }

            // 至少存在位于中央主轴后方的边（midZ < 0）与位于中央主轴前方的边（midZ >= 0）
            assertTrue("yaw=$yaw 必须存在中央钢柱后方的底框外边", outerEdges.any { !it.isFrontOfPole })
            assertTrue("yaw=$yaw 必须存在中央钢柱前方的底框外边", outerEdges.any { it.isFrontOfPole })
        }

        // 校验 0° 静止正面：最前方横杆（315° -> 45°，edge 3）在主轴前方，最后方横杆（135° -> 225°，edge 1）在主轴后方
        val cornersAt0 = PostcardRackContract.computeCornerProjections(0f, prismRadiusPx, cameraDistanceZPx, frontNormScale, baseCenterYPx)
        val edgesAt0 = PostcardRackContract.computeRotatingBaseSegments(cornersAt0, baseCenterYPx).filter { !it.isCrossStrut }
        val backEdgeAt0 = edgesAt0.first { it.segmentIndex == 1 }
        val frontEdgeAt0 = edgesAt0.first { it.segmentIndex == 3 }
        assertFalse("0° 时后侧横杆必须在中央钢柱后方", backEdgeAt0.isFrontOfPole)
        assertTrue("0° 时前侧横杆必须在中央钢柱前方", frontEdgeAt0.isFrontOfPole)
        assertTrue("0° 时前侧横杆屏幕 Y 应低于后侧横杆（真实俯视透视）", frontEdgeAt0.y0 > backEdgeAt0.y0)

        // 校验 Wave 2 几何常量契约
        assertTrue("前排卡片微缩系数应在 5%~6% 范围内", PostcardRackContract.CARD_WIDTH_SHRINK_FACTOR in 0.94f..0.95f)
        assertTrue("侧翼 U 形托篮外扩应在 8~10dp 范围内", PostcardRackContract.SIDE_BASKET_OUTWARD_EXTRA_DP in 8f..10f)
        assertEquals("上下滚动羽化高度应为 20dp", 20f, PostcardRackContract.SCROLL_EDGE_FEATHER_DP, 1e-4f)
    }
}
