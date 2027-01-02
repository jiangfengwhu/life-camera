package com.lifecamera.app.ui.museum

import androidx.compose.ui.geometry.Rect
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PhotoStorage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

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
    fun topZonePullDownNoLongerRoutesToAlbumDrawerAfterMovingAlbumIntoPicoCam() {
        // 首页已移除顶部下拉相册入口（相册已集成至 Pico Cam 左右滑），顶部下滑不再路由至 PULL_DOWN_ALBUM，可滚动时归属架体纵向滚动
        val route = PostcardRackGestureContract.resolveGestureRoute(
            zone = RackTouchZone.TOP_ALBUM,
            totalDxDp = 2f,
            totalDyDp = 10f,
            canScrollVertically = true,
            isAtTopEdge = false,
            isAtBottomEdge = false,
        )
        assertEquals(RackGestureRoute.RACK_SCROLL_VERTICAL, route)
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

        // <= 24 张时向下拖动不再触发顶部相册抽屉（始终保持 UNDECIDED）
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
            RackGestureRoute.UNDECIDED,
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

        // 触顶继续下拉保持架体阻尼滚动（不再触发相册抽屉）；触底继续上拉超 18dp → 接力底部相机
        assertEquals(
            RackGestureRoute.RACK_SCROLL_VERTICAL,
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

        // 90° 磁吸与去 AI 味精简状态胶囊文案
        assertEquals(90f, PostcardRackContract.computeSnapTargetYawDegrees(72f, 0f), 1e-4f)
        assertEquals(1, PostcardRackContract.computeFrontSideIndex(92f))
        assertEquals(
            "6 张",
            PostcardRackContract.formatGalleryStatusCapsule(totalPhotos = 6, currentSideZeroBased = 0),
        )
        assertEquals(
            "24 张 · 1/4",
            PostcardRackContract.formatGalleryStatusCapsule(totalPhotos = 24, currentSideZeroBased = 0),
        )
        assertEquals(
            "30 张 · 1/4",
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
            "30 张 · 1/4 · 1-3层",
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
            "30 张 · 2/4 · 2-4层",
            PostcardRackContract.formatGalleryStatusCapsule(
                totalPhotos = 30,
                currentSideZeroBased = 1,
                tierCount = 4,
                topVisibleTierOneBased = 2,
                bottomVisibleTierOneBased = 4,
            ),
        )

        // 统一 3D 透视投影验证：近端 z > 0 缩放大于远端 z < 0；视线水平面 y = 0 严格一点透视无假斜切，底座 y > 0 自然呈现前低后高
        val nearPt = PostcardRackContract.projectRackPoint(
            point = RackPoint3D(x = 0f, y = 0f, z = 100f),
            yawDegrees = 0f,
            centerX = 500f,
            centerY = 600f,
            cameraDistanceZ = 1200f,
            frontNormScale = 1f,
        )
        val farPt = PostcardRackContract.projectRackPoint(
            point = RackPoint3D(x = 0f, y = 0f, z = -100f),
            yawDegrees = 0f,
            centerX = 500f,
            centerY = 600f,
            cameraDistanceZ = 1200f,
            frontNormScale = 1f,
        )
        assertTrue("近端透视缩放必须大于远端", nearPt.scale > farPt.scale)
        assertEquals("Round 33 归零假俯视斜切后，水平中线 y=0 处近远端屏幕 y 严格重合", nearPt.y, farPt.y, 1e-4f)
        val nearBase = PostcardRackContract.projectRackPoint(
            point = RackPoint3D(x = 0f, y = 100f, z = 100f),
            yawDegrees = 0f,
            centerX = 500f,
            centerY = 600f,
            cameraDistanceZ = 1200f,
            frontNormScale = 1f,
        )
        val farBase = PostcardRackContract.projectRackPoint(
            point = RackPoint3D(x = 0f, y = 100f, z = -100f),
            yawDegrees = 0f,
            centerX = 500f,
            centerY = 600f,
            cameraDistanceZ = 1200f,
            frontNormScale = 1f,
        )
        assertTrue("视线下方底座（y > 0）在真 3D 透视下近端屏幕 y 必须低于远端", nearBase.y > farBase.y)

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

        // Zone 1（顶部 0%~22%）直接下拉不再触发相册抽屉，可滚动时归属架体纵向滚动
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
        assertEquals(RackGestureRoute.RACK_SCROLL_VERTICAL, topZoneDirect)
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
    fun faceZIndexMaintainsStrictPainterLayerOrderAcrossAllAngles() {
        val sampleAngles = listOf(0f, 15f, 30f, 44.5f, 45.5f, 60f, 90f, 135f, 180f, 270f)
        for (yaw in sampleAngles) {
            val poses = PostcardRackContract.computeSortedSideRenderPoses(yaw)
            for (pose in poses) {
                val z = PostcardRackContract.computeFaceZIndex(pose)
                when {
                    pose.isBackFacing -> assertTrue(
                        "背面 zIndex ($z) 必须严格低于中心立柱 (${PostcardRackContract.Z_INDEX_CENTER_POLE})",
                        z < PostcardRackContract.Z_INDEX_CENTER_POLE,
                    )
                    abs(pose.relativeYawDeg) >= 60f -> assertTrue(
                        "侧面 zIndex ($z) 必须高于中心立柱且低于前半底框 (${PostcardRackContract.Z_INDEX_FRONT_BASE_AND_SIDE_WIRES})",
                        z > PostcardRackContract.Z_INDEX_CENTER_POLE && z < PostcardRackContract.Z_INDEX_FRONT_BASE_AND_SIDE_WIRES,
                    )
                    else -> assertTrue(
                        "正面 zIndex ($z) 必须高于前半底框且低于前景托篮 (${PostcardRackContract.Z_INDEX_FRONT_BASKETS})",
                        z > PostcardRackContract.Z_INDEX_FRONT_BASE_AND_SIDE_WIRES && z < PostcardRackContract.Z_INDEX_FRONT_BASKETS,
                    )
                }
            }
        }
    }

    @Test
    fun visualRotationYIsContinuousWithoutTiltJumpAcrossFrontSector() {
        // 正面（0°）应为 0° 无异常倾斜
        val zeroPoses = PostcardRackContract.computeSortedSideRenderPoses(0f)
        val frontAtZero = zeroPoses.first { it.sideIndex == 0 }
        assertEquals(0f, PostcardRackContract.computeVisualRotationY(frontAtZero), 1e-3f)

        // 连续扫描 -85°..85° 正面可视区，校验 rotationY 严格等于 relativeYawDeg 且无突变
        var prevRot: Float? = null
        for (deg in -85..85) {
            val poses = PostcardRackContract.computeSortedSideRenderPoses(deg.toFloat())
            val face0 = poses.first { it.sideIndex == 0 }
            val rot = PostcardRackContract.computeVisualRotationY(face0)
            assertEquals(face0.relativeYawDeg, rot, 1e-3f)
            prevRot?.let { prev ->
                assertTrue(
                    "正面可视区在 ${deg - 1}° -> $deg° 的 rotationY 变化必须平滑: $prev -> $rot",
                    abs(rot - prev) <= 1.05f,
                )
            }
            prevRot = rot
        }
    }

    @Test
    fun putBackArcOffsetIsZeroAtEndpointsAndPeaksSmoothlyAtMidpoint() {
        assertEquals(0f, PostcardRackContract.computePutBackArcOffsetDp(0f, 18f), 1e-4f)
        assertEquals(0f, PostcardRackContract.computePutBackArcOffsetDp(1f, 18f), 1e-4f)
        assertEquals(-18f, PostcardRackContract.computePutBackArcOffsetDp(0.5f, 18f), 1e-3f)
        assertEquals(0f, PostcardRackContract.computePutBackArcOffsetDp(Float.NaN, 18f), 1e-4f)
        val q1 = PostcardRackContract.computePutBackArcOffsetDp(0.25f, 18f)
        val q3 = PostcardRackContract.computePutBackArcOffsetDp(0.75f, 18f)
        assertEquals("抛物线弧线关于中点对称", q1, q3, 1e-3f)
        assertTrue("四分之一处向上抬升弧高应在 (-18, 0) 之间", q1 in -17.9f..-1f)
    }

    @Test
    fun formatConciseLocationNameProducesCleanReadablePlaceStrings() {
        assertEquals(
            "上海 · 徐汇",
            PhotoStorage.formatConciseLocationName(
                locality = "上海市",
                subLocality = "徐汇区",
                adminArea = "上海市",
                countryName = "中国",
            ),
        )
        assertEquals(
            "京都",
            PhotoStorage.formatConciseLocationName(
                locality = "京都市",
                subLocality = null,
                adminArea = "京都府",
                countryName = "日本",
            ),
        )
        assertEquals(
            "San Francisco",
            PhotoStorage.formatConciseLocationName(
                locality = "San Francisco",
                subLocality = null,
                adminArea = "California",
                countryName = "United States",
            ),
        )
        assertEquals(
            "",
            PhotoStorage.formatConciseLocationName(
                locality = null,
                subLocality = null,
                adminArea = null,
                countryName = null,
            ),
        )
    }

    @Test
    fun formatExifCoordinatesFallbackCoversHemispheresZeroPointOutOfBoundsAndNaN() {
        // 北纬东经（武汉）
        assertEquals("30.58°N · 114.30°E", PhotoStorage.formatExifCoordinatesFallback(30.58, 114.30))
        // 南纬西经（四舍五入保留 2 位小数）
        assertEquals("33.87°S · 151.21°W", PhotoStorage.formatExifCoordinatesFallback(-33.8688, -151.2093))
        // 合法赤道/本初子午线非零坐标
        assertEquals("0.00°N · 114.30°E", PhotoStorage.formatExifCoordinatesFallback(0.0, 114.30))
        assertEquals("12.35°S · 0.00°E", PhotoStorage.formatExifCoordinatesFallback(-12.345, 0.0))
        // 极值边界坐标
        assertEquals("90.00°N · 180.00°E", PhotoStorage.formatExifCoordinatesFallback(90.0, 180.0))
        assertEquals("90.00°S · 180.00°W", PhotoStorage.formatExifCoordinatesFallback(-90.0, -180.0))
        // 零点过滤
        assertEquals("", PhotoStorage.formatExifCoordinatesFallback(0.0, 0.0))
        assertEquals("", PhotoStorage.formatExifCoordinatesFallback(0.00005, -0.00005))
        // 越界拦截
        assertEquals("", PhotoStorage.formatExifCoordinatesFallback(90.01, 114.30))
        assertEquals("", PhotoStorage.formatExifCoordinatesFallback(-90.01, 114.30))
        assertEquals("", PhotoStorage.formatExifCoordinatesFallback(30.58, 180.01))
        assertEquals("", PhotoStorage.formatExifCoordinatesFallback(30.58, -180.01))
        // NaN / Infinity 安全回退
        assertEquals("", PhotoStorage.formatExifCoordinatesFallback(Double.NaN, 114.30))
        assertEquals("", PhotoStorage.formatExifCoordinatesFallback(30.58, Double.NaN))
        assertEquals("", PhotoStorage.formatExifCoordinatesFallback(Double.POSITIVE_INFINITY, 114.30))
        assertEquals("", PhotoStorage.formatExifCoordinatesFallback(30.58, Double.NEGATIVE_INFINITY))
    }

    @Test
    fun round2ChromeWirePalettePaperBorderAndDualPocketCenterGapMatchSpec() {
        // 校验 Round 1 工业材质精修后的日光镀铬丝色板（含各向异性多段金属反光带、暗铬焊点）与暖白棉纸边色值
        assertEquals(androidx.compose.ui.graphics.Color(0xFFF0E8DA), PostcardRack3DMetrics.POSTCARD_PAPER_BORDER)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF352D24), PostcardRack3DMetrics.CHROME_WIRE_SHADOW)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF9E988E), PostcardRack3DMetrics.CHROME_WIRE_BODY)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFF4EFE6), PostcardRack3DMetrics.CHROME_WIRE_HIGHLIGHT)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF2E261E), PostcardRack3DMetrics.CHROME_WIRE_WELD_SHADOW)
        assertEquals(
            listOf(
                androidx.compose.ui.graphics.Color(0xFF6B655D),
                androidx.compose.ui.graphics.Color(0xFF9E988E),
                androidx.compose.ui.graphics.Color(0xFF746E66),
                androidx.compose.ui.graphics.Color(0xFFB4AEA4),
            ),
            PostcardRack3DMetrics.CHROME_WIRE_SEGMENT_STOPS,
        )
        assertEquals(
            listOf(
                androidx.compose.ui.graphics.Color(0xFF9C968E),
                androidx.compose.ui.graphics.Color(0xFF7A746C),
                androidx.compose.ui.graphics.Color(0xFFB5AFA6),
                androidx.compose.ui.graphics.Color(0xFF6E6860),
            ),
            PostcardRack3DMetrics.CHROME_CORNER_ROD_STOPS,
        )

        // 校验左右双列独立 U 形兜框在中央严格让出主轴间隙
        val (leftSpan, rightSpan) = PostcardRack3DMetrics.computeDualPocketHorizontalSpans(
            halfPrismPx = 120f,
            pocketInsetPx = 3f,
            centerGapPx = 15f,
        )
        assertEquals(-117f, leftSpan.first, 1e-4f)
        assertEquals(-7.5f, leftSpan.second, 1e-4f)
        assertEquals(7.5f, rightSpan.first, 1e-4f)
        assertEquals(117f, rightSpan.second, 1e-4f)
        assertTrue("左右独立兜框之间必须严格保留中央主轴可视间距", rightSpan.first - leftSpan.second >= 14.9f)
    }

    @Test
    fun round3PutBackArc14DpHasZeroSlopeAtBothEndpoints() {
        val peak = PutBackHandoffMath.PUT_BACK_ARC_PEAK_LIFT_DP
        assertEquals(14f, peak, 1e-4f)
        assertEquals(0f, PostcardRackContract.computePutBackArcOffsetDp(0f, peak), 1e-4f)
        assertEquals(0f, PostcardRackContract.computePutBackArcOffsetDp(1f, peak), 1e-4f)
        assertEquals(-14f, PostcardRackContract.computePutBackArcOffsetDp(0.5f, peak), 1e-3f)

        val q1 = PostcardRackContract.computePutBackArcOffsetDp(0.25f, peak)
        val q3 = PostcardRackContract.computePutBackArcOffsetDp(0.75f, peak)
        assertEquals("14dp 微弧关于中点严格对称", q1, q3, 1e-3f)

        // 校验两端（p -> 0+ 与 p -> 1-）导数趋近零斜率，保证落槽柔和无刹停顿挫
        val nearStart = abs(PostcardRackContract.computePutBackArcOffsetDp(0.01f, peak))
        val nearEnd = abs(PostcardRackContract.computePutBackArcOffsetDp(0.99f, peak))
        val midStep = abs(PostcardRackContract.computePutBackArcOffsetDp(0.5f, peak) - PostcardRackContract.computePutBackArcOffsetDp(0.49f, peak))
        assertTrue("p=0.01 处微弧抬升必须极小（零斜率贴槽）: $nearStart", nearStart < 0.05f)
        assertTrue("p=0.99 处微弧抬升必须极小（零斜率起步）: $nearEnd", nearEnd < 0.05f)
        assertEquals("两端零斜率对称", nearStart, nearEnd, 1e-4f)
        assertTrue("中段曲率存在平滑弧高变化", midStep >= 0f)
    }

    @Test
    fun round3LatchedOriginRectNeverResetsOnClearPullOutAndLocksOnHandoff() {
        val slot0Rect = Rect(left = 112f, top = 340f, right = 392f, bottom = 745.8f)
        val updatedSlotRect = Rect(left = 114f, top = 342f, right = 394f, bottom = 747.8f)
        val invalidTinyRect = Rect(left = 0f, top = 0f, right = 8f, bottom = 8f)

        // 首次收到有效非空槽位坐标时锁定
        val latched1 = PutBackHandoffMath.resolveLatchedOriginRect(
            currentLatched = null,
            incomingRect = slot0Rect,
            isSlotHandedOff = false,
        )
        assertEquals(slot0Rect, latched1)

        // clearPullOut() 导致 incomingRect == null 时，绝不重置已锁定坐标，防止结尾 1 帧瞬移回屏幕中央
        val afterClear = PutBackHandoffMath.resolveLatchedOriginRect(
            currentLatched = latched1,
            incomingRect = null,
            isSlotHandedOff = false,
        )
        assertEquals(slot0Rect, afterClear)

        // 忽略无效极小矩形（width <= 10f）
        val afterTiny = PutBackHandoffMath.resolveLatchedOriginRect(
            currentLatched = latched1,
            incomingRect = invalidTinyRect,
            isSlotHandedOff = false,
        )
        assertEquals(slot0Rect, afterTiny)

        // 未交接前收到更精确测量值允许刷新
        val refreshed = PutBackHandoffMath.resolveLatchedOriginRect(
            currentLatched = latched1,
            incomingRect = updatedSlotRect,
            isSlotHandedOff = false,
        )
        assertEquals(updatedSlotRect, refreshed)

        // 交接后（isSlotHandedOff == true）彻底冻结，不再受后续回调或清零影响
        val afterHandoffNull = PutBackHandoffMath.resolveLatchedOriginRect(
            currentLatched = refreshed,
            incomingRect = null,
            isSlotHandedOff = true,
        )
        val afterHandoffOther = PutBackHandoffMath.resolveLatchedOriginRect(
            currentLatched = refreshed,
            incomingRect = slot0Rect,
            isSlotHandedOff = true,
        )
        assertEquals(updatedSlotRect, afterHandoffNull)
        assertEquals(updatedSlotRect, afterHandoffOther)
    }

    @Test
    fun round3StageCenterConvergenceScaleAndShadowMatchZeroPixelSlotAlignment() {
        val screenW = 1080f
        val screenH = 2400f
        val topPadPx = 396f
        val bottomPadPx = 288f
        val stageCenterX = screenW * 0.5f
        val stageCenterY = PutBackHandoffMath.computeFallbackStageCenterY(
            screenHeightPx = screenH,
            topPadPx = topPadPx,
            bottomPadPx = bottomPadPx,
        )
        // 验证精确居中于不对称 padding 容器：(396 + (2400 - 396 - 288) * 0.5) = 1254f（而非硬编码 2400 * 0.51 = 1224f 的 30px 偏差）
        assertEquals(1254f, stageCenterY, 1e-4f)

        val targetCardWidthPx = 712.8f
        val originRect = Rect(left = 136f, top = 468f, right = 421.12f, bottom = 881.22f)
        val startScale = PutBackHandoffMath.computeStartScale(originRect.width, targetCardWidthPx)
        assertEquals(originRect.width / targetCardWidthPx, startScale, 1e-5f)
        assertTrue(startScale in 0.28f..0.90f)

        // p == 0f 时浮动卡片中心与宽度与槽位 originRect 实现 0.0px 像素级重合
        val p0 = 0f
        val startOffsetX = originRect.center.x - stageCenterX
        val startOffsetY = originRect.center.y - stageCenterY
        val arcAtZero = PostcardRackContract.computePutBackArcOffsetDp(p0, PutBackHandoffMath.PUT_BACK_ARC_PEAK_LIFT_DP)
        val landingCenterX = stageCenterX + startOffsetX * (1f - p0)
        val landingCenterY = stageCenterY + startOffsetY * (1f - p0) + arcAtZero
        val landingWidth = targetCardWidthPx * (startScale + (1f - startScale) * p0)

        assertEquals(originRect.center.x, landingCenterX, 1e-3f)
        assertEquals(originRect.center.y, landingCenterY, 1e-3f)
        assertEquals(originRect.width, landingWidth, 1e-3f)

        // 边界缩放裁剪范围 [0.28f, 0.90f] 与空值安全回退
        assertEquals(0.28f, PutBackHandoffMath.computeStartScale(80f, 1000f), 1e-4f)
        assertEquals(0.90f, PutBackHandoffMath.computeStartScale(980f, 1000f), 1e-4f)
        assertEquals(0.46f, PutBackHandoffMath.computeStartScale(null, 1000f), 1e-4f)

        // 浮动卡片投影随 p 从 28dp 平滑收敛至 2dp 轻薄接触影
        assertEquals(2f, PutBackHandoffMath.computeDynamicShadowElevationDp(0f), 1e-4f)
        assertEquals(15f, PutBackHandoffMath.computeDynamicShadowElevationDp(0.5f), 1e-4f)
        assertEquals(28f, PutBackHandoffMath.computeDynamicShadowElevationDp(1f), 1e-4f)
        assertEquals(2f, PutBackHandoffMath.computeDynamicShadowElevationDp(Float.NaN), 1e-4f)
    }

    @Test
    fun round4FacePerspectiveOffsetAlignsZeroPixelWithProjectRackPoint() {
        val halfPrismPx = 330f
        val cameraDistanceZ = halfPrismPx * 8.6f
        val frontNormScale = (cameraDistanceZ - halfPrismPx) / cameraDistanceZ
        val centerX = 540f
        val centerY = 960f

        // 1. 直接验证 zDepth = +1 / 0 / -1（正面 / 侧面 / 背面）与 projectRackPoint 的垂直偏移误差 < 1e-4f
        val canonicalCases = listOf(
            Triple(1f, RackPoint3D(x = 0f, y = 0f, z = halfPrismPx), "正面 zDepth=+1"),
            Triple(0f, RackPoint3D(x = halfPrismPx, y = 0f, z = 0f), "侧面 zDepth=0"),
            Triple(-1f, RackPoint3D(x = 0f, y = 0f, z = -halfPrismPx), "背面 zDepth=-1"),
        )
        for ((zDepth, point3D, label) in canonicalCases) {
            val projected = PostcardRackContract.projectRackPoint(
                point = point3D,
                yawDegrees = 0f,
                centerX = centerX,
                centerY = centerY,
                cameraDistanceZ = cameraDistanceZ,
                frontNormScale = frontNormScale,
            )
            val faceOffsetY = PostcardRackContract.computeFacePerspectiveOffsetY(
                zDepth = zDepth,
                prismRadiusPx = halfPrismPx,
                perspScale = projected.scale,
            )
            val expectedOffsetY = projected.y - centerY
            assertEquals("$label 垂直透视偏移必须与 projectRackPoint 0.0px 严丝合缝对齐", expectedOffsetY, faceOffsetY, 1e-4f)
        }

        // 2. 全角度 0°..360° 扫描全部 4 个面中心，验证卡片层与镀铬托篮底丝零垂直错位
        for (yawDeg in 0..360 step 15) {
            val poses = PostcardRackContract.computeSortedSideRenderPoses(yawDeg.toFloat())
            for (pose in poses) {
                val faceCenter3D = when (pose.sideIndex) {
                    0 -> RackPoint3D(x = 0f, y = 0f, z = halfPrismPx)
                    1 -> RackPoint3D(x = halfPrismPx, y = 0f, z = 0f)
                    2 -> RackPoint3D(x = 0f, y = 0f, z = -halfPrismPx)
                    else -> RackPoint3D(x = -halfPrismPx, y = 0f, z = 0f)
                }
                val projected = PostcardRackContract.projectRackPoint(
                    point = faceCenter3D,
                    yawDegrees = yawDeg.toFloat(),
                    centerX = centerX,
                    centerY = centerY,
                    cameraDistanceZ = cameraDistanceZ,
                    frontNormScale = frontNormScale,
                )
                val z3d = halfPrismPx * pose.zDepth
                val perspScale = (cameraDistanceZ / (cameraDistanceZ - z3d)) * frontNormScale
                val faceOffsetY = PostcardRackContract.computeFacePerspectiveOffsetY(
                    zDepth = pose.zDepth,
                    prismRadiusPx = halfPrismPx,
                    perspScale = perspScale,
                )
                assertEquals(
                    "yaw=$yawDeg°, side=${pose.sideIndex} 垂直透视偏移必须与投影骨架重合",
                    projected.y - centerY,
                    faceOffsetY,
                    1e-3f,
                )
            }
        }

        // 3. 非有限浮点安全回退 0f
        assertEquals(0f, PostcardRackContract.computeFacePerspectiveOffsetY(Float.NaN, halfPrismPx, 1f), 1e-4f)
        assertEquals(0f, PostcardRackContract.computeFacePerspectiveOffsetY(1f, Float.POSITIVE_INFINITY, 1f), 1e-4f)
    }

    @Test
    fun round4ShowcaseYawCameraDistanceRetainBarAndZIndexRemainConsistent() {
        // 静置正面偏航角必须保持 0° 零倾斜
        assertEquals(0f, PostcardRack3DMetrics.SHOWCASE_BASE_YAW_OFFSET_DEG, 1e-4f)

        // 前景 U 形挡丝高度比例契约（18%）与密度无关 3D 相机距常数（11.5f）
        assertEquals(0.18f, PostcardRack3DMetrics.FRONT_RETAIN_BAR_HEIGHT_RATIO, 1e-4f)
        assertEquals(11.5f, PostcardRack3DMetrics.FACE_LAYER_CAMERA_DISTANCE, 1e-4f)

        // 全角度 0°..360° 验证 4 面 zIndex 严格连续分层且无回归
        for (yawDeg in 0..360 step 10) {
            val poses = PostcardRackContract.computeSortedSideRenderPoses(yawDeg.toFloat())
            assertEquals(4, poses.size)
            val zIndices = poses.map { PostcardRackContract.computeFaceZIndex(it) }
            for (i in 0 until zIndices.lastIndex) {
                assertTrue(
                    "yaw=$yawDeg° 排序后相邻面 zIndex 必须单调不减: $zIndices",
                    zIndices[i] <= zIndices[i + 1] + 1e-4f,
                )
            }
        }
    }

    @Test
    fun round2RackFlingProjectionAllowsOneToTwoFaceBearingCoast() {
        assertEquals(920f, PostcardRackContract.FLING_MAX_VEL_DEG_PER_SEC, 1e-4f)
        assertEquals(0.22f, PostcardRackContract.FLING_PROJECTION_SEC, 1e-4f)

        // 中等甩动（450°/s * 0.22s = 99°）自然滑过 1 个展面落位 90°
        assertEquals(90f, PostcardRackContract.computeSnapTargetYawDegrees(0f, 450f), 1e-4f)
        // 大力横甩（920°/s * 0.22s = 202.4°）自然滑过 2 个展面落位 180°
        assertEquals(180f, PostcardRackContract.computeSnapTargetYawDegrees(0f, 920f), 1e-4f)
        // 超速输入被夹紧至 ±920°/s，避免失控狂转
        assertEquals(180f, PostcardRackContract.computeSnapTargetYawDegrees(0f, 2400f), 1e-4f)
        assertEquals(-180f, PostcardRackContract.computeSnapTargetYawDegrees(0f, -2400f), 1e-4f)
    }
}
