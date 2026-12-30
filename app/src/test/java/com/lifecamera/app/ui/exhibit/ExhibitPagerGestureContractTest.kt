package com.lifecamera.app.ui.exhibit

import com.lifecamera.app.ui.accessibility.AccessibilitySemanticsContract
import com.lifecamera.app.ui.state.LifeCameraRootState
import com.lifecamera.app.ui.state.LifeCameraUiStateContract
import com.lifecamera.app.ui.state.RootOverlayStage
import com.lifecamera.app.ui.state.RootUiEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class ExhibitPagerGestureContractTest {

    @Test
    fun canStartHorizontalSwipeArbitratesLoupeEditingPickerAndCount() {
        val contract = ExhibitPagerGestureContract

        // 正常 1.0x / 临界 1.01x、非编辑态、画框选择器关闭、多展品允许切页
        assertTrue(
            contract.canStartHorizontalSwipe(
                loupeScale = 1.0f,
                isEditingNote = false,
                isFramePickerOpen = false,
                exhibitCount = 5,
            ),
        )
        assertTrue(
            contract.canStartHorizontalSwipe(
                loupeScale = 1.01f,
                isEditingNote = false,
                isFramePickerOpen = false,
                exhibitCount = 2,
            ),
        )

        // 放大态（> 1.01f）严格让渡给放大镜平移，禁止横滑切页
        assertFalse(
            contract.canStartHorizontalSwipe(
                loupeScale = 1.015f,
                isEditingNote = false,
                isFramePickerOpen = false,
                exhibitCount = 5,
            ),
        )
        assertFalse(
            contract.canStartHorizontalSwipe(
                loupeScale = 2.25f,
                isEditingNote = false,
                isFramePickerOpen = false,
                exhibitCount = 5,
            ),
        )

        // 编辑态或画框选择器打开时禁止横滑切页
        assertFalse(
            contract.canStartHorizontalSwipe(
                loupeScale = 1.0f,
                isEditingNote = true,
                isFramePickerOpen = false,
                exhibitCount = 5,
            ),
        )
        assertFalse(
            contract.canStartHorizontalSwipe(
                loupeScale = 1.0f,
                isEditingNote = false,
                isFramePickerOpen = true,
                exhibitCount = 5,
            ),
        )

        // 单展品或空展品禁止横滑切页
        assertFalse(
            contract.canStartHorizontalSwipe(
                loupeScale = 1.0f,
                isEditingNote = false,
                isFramePickerOpen = false,
                exhibitCount = 1,
            ),
        )
        assertFalse(
            contract.canStartHorizontalSwipe(
                loupeScale = 1.0f,
                isEditingNote = false,
                isFramePickerOpen = false,
                exhibitCount = 0,
            ),
        )
        assertFalse(
            contract.canStartHorizontalSwipe(
                loupeScale = 1.0f,
                isEditingNote = false,
                isFramePickerOpen = false,
                exhibitCount = -2,
            ),
        )

        // 非有限缩放倍率安全拒绝
        assertFalse(
            contract.canStartHorizontalSwipe(
                loupeScale = Float.NaN,
                isEditingNote = false,
                isFramePickerOpen = false,
                exhibitCount = 5,
            ),
        )
        assertFalse(
            contract.canStartHorizontalSwipe(
                loupeScale = Float.POSITIVE_INFINITY,
                isEditingNote = false,
                isFramePickerOpen = false,
                exhibitCount = 5,
            ),
        )
        assertFalse(
            contract.canStartHorizontalSwipe(
                loupeScale = Float.NEGATIVE_INFINITY,
                isEditingNote = false,
                isFramePickerOpen = false,
                exhibitCount = 5,
            ),
        )
    }

    @Test
    fun computeRubberBandOffsetIsMonotonicBoundedAtEdgesAndDirectInMiddle() {
        val contract = ExhibitPagerGestureContract
        val viewport = 1000f
        val maxOverscroll = viewport * ExhibitPagerGestureContract.RUBBER_BAND_MAX_FRACTION

        // 1. 首张继续右滑：严格单调递增、始终小于原始位移且不超过渐近上限
        val startDrags = listOf(40f, 120f, 300f, 700f, 2000f, 8000f)
        var prev = 0f
        for (raw in startDrags) {
            val damped = contract.computeRubberBandOffset(
                rawDragPx = raw,
                currentIndex = 0,
                totalCount = 6,
                viewportWidthPx = viewport,
            )
            assertTrue("首张右滑阻尼位移应为正: $damped", damped > 0f)
            assertTrue("首张右滑阻尼位移应严格单调递增: $damped > $prev", damped > prev)
            assertTrue("首张右滑阻尼位移应小于原始拖拽量: $damped < $raw", damped < raw)
            assertTrue("首张右滑阻尼位移不得超过渐近上限: $damped <= $maxOverscroll", damped <= maxOverscroll)
            prev = damped
        }

        // 2. 末张继续左滑：负向严格单调递减且幅值不超过渐近上限
        val endDrags = listOf(-40f, -120f, -300f, -700f, -2000f)
        var prevNeg = 0f
        for (raw in endDrags) {
            val damped = contract.computeRubberBandOffset(
                rawDragPx = raw,
                currentIndex = 5,
                totalCount = 6,
                viewportWidthPx = viewport,
            )
            assertTrue("末张左滑阻尼位移应为负: $damped", damped < 0f)
            assertTrue("末张左滑阻尼位移应单调递减: $damped < $prevNeg", damped < prevNeg)
            assertTrue("末张左滑阻尼幅值应小于原始拖拽幅值", abs(damped) < abs(raw))
            assertTrue("末张左滑阻尼幅值不得超过渐近上限", abs(damped) <= maxOverscroll)
            prevNeg = damped
        }

        // 3. 中间展品双向跟手 1:1，首张左滑与末张右滑同样 1:1
        assertEquals(260f, contract.computeRubberBandOffset(260f, currentIndex = 2, totalCount = 6, viewportWidthPx = viewport), 1e-4f)
        assertEquals(-260f, contract.computeRubberBandOffset(-260f, currentIndex = 2, totalCount = 6, viewportWidthPx = viewport), 1e-4f)
        assertEquals(-260f, contract.computeRubberBandOffset(-260f, currentIndex = 0, totalCount = 6, viewportWidthPx = viewport), 1e-4f)
        assertEquals(260f, contract.computeRubberBandOffset(260f, currentIndex = 5, totalCount = 6, viewportWidthPx = viewport), 1e-4f)

        // 4. 非有限值与非法视口安全归零
        assertEquals(0f, contract.computeRubberBandOffset(Float.NaN, 0, 5, viewport), 1e-6f)
        assertEquals(0f, contract.computeRubberBandOffset(Float.POSITIVE_INFINITY, 0, 5, viewport), 1e-6f)
        assertEquals(0f, contract.computeRubberBandOffset(Float.NEGATIVE_INFINITY, 4, 5, viewport), 1e-6f)
        assertEquals(0f, contract.computeRubberBandOffset(120f, 0, 5, 0f), 1e-6f)
        assertEquals(0f, contract.computeRubberBandOffset(120f, 0, 5, -500f), 1e-6f)
        assertEquals(0f, contract.computeRubberBandOffset(120f, 0, 5, Float.NaN), 1e-6f)
        assertEquals(0f, contract.computeRubberBandOffset(120f, 0, 0, viewport), 1e-6f)
    }

    @Test
    fun decideSwipeActionHandlesDistanceVelocityBoundariesAndNonFiniteValues() {
        val contract = ExhibitPagerGestureContract
        val viewport = 1000f

        // 位移不足阈值且速度不足 -> STAY
        assertEquals(
            ExhibitPagerAction.STAY,
            contract.decideSwipeAction(180f, 200f, viewport, currentIndex = 2, totalCount = 6),
        )
        assertEquals(
            ExhibitPagerAction.STAY,
            contract.decideSwipeAction(-180f, -200f, viewport, currentIndex = 2, totalCount = 6),
        )

        // 位移达到 22% 阈值 -> PREVIOUS / NEXT
        assertEquals(
            ExhibitPagerAction.PREVIOUS,
            contract.decideSwipeAction(220f, 0f, viewport, currentIndex = 2, totalCount = 6),
        )
        assertEquals(
            ExhibitPagerAction.NEXT,
            contract.decideSwipeAction(-220f, 0f, viewport, currentIndex = 2, totalCount = 6),
        )

        // 速度达到 650 px/s 甩动 -> PREVIOUS / NEXT
        assertEquals(
            ExhibitPagerAction.PREVIOUS,
            contract.decideSwipeAction(32f, 680f, viewport, currentIndex = 2, totalCount = 6),
        )
        assertEquals(
            ExhibitPagerAction.NEXT,
            contract.decideSwipeAction(-32f, -680f, viewport, currentIndex = 2, totalCount = 6),
        )

        // 严格尊重首尾边界
        assertEquals(
            ExhibitPagerAction.STAY,
            contract.decideSwipeAction(400f, 1200f, viewport, currentIndex = 0, totalCount = 6),
        )
        assertEquals(
            ExhibitPagerAction.STAY,
            contract.decideSwipeAction(-400f, -1200f, viewport, currentIndex = 5, totalCount = 6),
        )

        // 单展品与非法/非有限输入严格 STAY
        assertEquals(
            ExhibitPagerAction.STAY,
            contract.decideSwipeAction(-300f, -900f, viewport, currentIndex = 0, totalCount = 1),
        )
        assertEquals(
            ExhibitPagerAction.STAY,
            contract.decideSwipeAction(Float.NaN, 900f, viewport, currentIndex = 2, totalCount = 6),
        )
        assertEquals(
            ExhibitPagerAction.STAY,
            contract.decideSwipeAction(300f, Float.POSITIVE_INFINITY, viewport, currentIndex = 2, totalCount = 6),
        )
        assertEquals(
            ExhibitPagerAction.STAY,
            contract.decideSwipeAction(300f, 0f, -100f, currentIndex = 2, totalCount = 6),
        )
    }

    @Test
    fun resolveNextIndexAndComputeTransitionMotionAreClampedAndSafe() {
        val contract = ExhibitPagerGestureContract

        assertEquals(2, contract.resolveNextIndex(2, 5, ExhibitPagerAction.STAY))
        assertEquals(1, contract.resolveNextIndex(2, 5, ExhibitPagerAction.PREVIOUS))
        assertEquals(3, contract.resolveNextIndex(2, 5, ExhibitPagerAction.NEXT))
        assertEquals(0, contract.resolveNextIndex(0, 5, ExhibitPagerAction.PREVIOUS))
        assertEquals(4, contract.resolveNextIndex(4, 5, ExhibitPagerAction.NEXT))
        assertEquals(0, contract.resolveNextIndex(3, 0, ExhibitPagerAction.NEXT))

        // 静止态
        val rest = contract.computeTransitionMotion(0f, 1000f)
        assertEquals(0f, rest.dampedOffsetPx, 1e-5f)
        assertEquals(0f, rest.rotationYDeg, 1e-5f)
        assertEquals(1f, rest.scale, 1e-5f)
        assertFalse(rest.isEdgeDamped)

        // 半屏右滑
        val halfRight = contract.computeTransitionMotion(500f, 1000f)
        assertEquals(500f, halfRight.dampedOffsetPx, 1e-4f)
        assertEquals(2.0f, halfRight.rotationYDeg, 1e-4f)
        assertEquals(0.98f, halfRight.scale, 1e-4f)

        // 满屏左滑与超幅钳位（±4° 与 0.96f）
        val overLeft = contract.computeTransitionMotion(-1800f, 1000f, isEdgeDamped = true)
        assertEquals(-1000f, overLeft.dampedOffsetPx, 1e-4f)
        assertEquals(-4.0f, overLeft.rotationYDeg, 1e-4f)
        assertEquals(0.96f, overLeft.scale, 1e-4f)
        assertTrue(overLeft.isEdgeDamped)

        // 非有限值与非法视口安全兜底
        val nanMotion = contract.computeTransitionMotion(Float.NaN, 1000f)
        assertEquals(0f, nanMotion.dampedOffsetPx, 1e-6f)
        assertEquals(0f, nanMotion.rotationYDeg, 1e-6f)
        assertEquals(1f, nanMotion.scale, 1e-6f)

        val badViewportMotion = contract.computeTransitionMotion(200f, 0f)
        assertEquals(0f, badViewportMotion.dampedOffsetPx, 1e-6f)
        assertEquals(1f, badViewportMotion.scale, 1e-6f)

        // 等宽位次格式化
        assertEquals("03 / 12", contract.formatExhibitPositionCounter(2, 12))
        assertEquals("01 / 01", contract.formatExhibitPositionCounter(-5, 1))
        assertEquals("12 / 12", contract.formatExhibitPositionCounter(99, 12))
    }

    @Test
    fun lifeCameraUiStateContractSyncsSelectedExhibitIdAndActiveDeckIndexOnSwitch() {
        val stateContract = LifeCameraUiStateContract
        val initial = LifeCameraRootState(
            stage = RootOverlayStage.GALLERY,
            activeDeckIndex = 1,
        )

        // 1. 非详情页状态下忽略 SwitchExhibit，守护互斥不变量
        assertEquals(
            initial,
            stateContract.reduce(initial, RootUiEvent.SwitchExhibit(id = "exhibit_3", deckIndex = 3)),
        )

        // 2. 进入展品详情后切换至下一张展品，原子同步 selectedExhibitId 与 activeDeckIndex
        val opened = stateContract.reduce(initial, RootUiEvent.OpenExhibit("exhibit_1"))
        assertEquals(RootOverlayStage.EXHIBIT_DETAIL, opened.stage)
        assertEquals("exhibit_1", opened.selectedExhibitId)
        assertEquals(1, opened.activeDeckIndex)

        val switchedNext = stateContract.reduce(
            opened,
            RootUiEvent.SwitchExhibit(id = "exhibit_2", deckIndex = 2),
        )
        assertEquals(RootOverlayStage.EXHIBIT_DETAIL, switchedNext.stage)
        assertEquals("exhibit_2", switchedNext.selectedExhibitId)
        assertEquals(2, switchedNext.activeDeckIndex)
        assertTrue(stateContract.isInvariantSatisfied(switchedNext))

        // 3. 连续翻阅至第 5 张后关闭详情页，首页卡组精准停留在索引 4，零跳回旧索引
        val switchedTo4 = stateContract.reduce(
            switchedNext,
            RootUiEvent.SwitchExhibit(id = "exhibit_4", deckIndex = 4),
        )
        val closed = stateContract.reduce(switchedTo4, RootUiEvent.CloseExhibit)
        assertEquals(RootOverlayStage.GALLERY, closed.stage)
        assertEquals(null, closed.selectedExhibitId)
        assertEquals(4, closed.activeDeckIndex)
        assertTrue(stateContract.isInvariantSatisfied(closed))

        // 4. 负索引钳位与空 ID 拦截
        val clampedNeg = stateContract.reduce(
            switchedNext,
            RootUiEvent.SwitchExhibit(id = "exhibit_0", deckIndex = -3),
        )
        assertEquals(0, clampedNeg.activeDeckIndex)
        assertEquals("exhibit_0", clampedNeg.selectedExhibitId)

        assertEquals(
            switchedNext,
            stateContract.reduce(switchedNext, RootUiEvent.SwitchExhibit(id = "   ", deckIndex = 3)),
        )

        // 5. 进程重建快照保留切页后的新展品与索引
        val snapshot = stateContract.serializeRestoreSnapshot(switchedTo4)
        val restored = stateContract.restoreFromSnapshot(
            raw = snapshot,
            availableRecordIds = setOf("exhibit_0", "exhibit_1", "exhibit_2", "exhibit_3", "exhibit_4"),
        )
        assertEquals(RootOverlayStage.EXHIBIT_DETAIL, restored.stage)
        assertEquals("exhibit_4", restored.selectedExhibitId)
        assertEquals(4, restored.activeDeckIndex)
    }

    @Test
    fun exhibitDetailSwipePagerWiringAndAccessibilityRedLinesPass() {
        assertEquals("上一张展品", AccessibilitySemanticsContract.ACTION_PREVIOUS_EXHIBIT)
        assertEquals("下一张展品", AccessibilitySemanticsContract.ACTION_NEXT_EXHIBIT)
        assertEquals(
            "第 3 张，共 12 张展品",
            AccessibilitySemanticsContract.buildExhibitPositionDescription(2, 12),
        )

        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        assertTrue("MuseumExhibitDetailScreen 必须接入 ExhibitPagerGestureContract", detailSrc.contains("ExhibitPagerGestureContract"))
        assertTrue("MuseumExhibitDetailScreen 必须调用 canStartHorizontalSwipe 仲裁放大镜", detailSrc.contains("ExhibitPagerGestureContract.canStartHorizontalSwipe("))
        assertTrue("MuseumExhibitDetailScreen 必须调用 computeRubberBandOffset", detailSrc.contains("ExhibitPagerGestureContract.computeRubberBandOffset("))
        assertTrue("MuseumExhibitDetailScreen 必须调用 decideSwipeAction", detailSrc.contains("ExhibitPagerGestureContract.decideSwipeAction("))
        assertTrue("MuseumExhibitDetailScreen 必须调用 computeTransitionMotion", detailSrc.contains("ExhibitPagerGestureContract.computeTransitionMotion("))
        assertTrue("MuseumExhibitDetailScreen 必须触发机械拨轮切卡反馈", detailSrc.contains("tactile.playDeckCardDetent()"))
        assertTrue("MuseumExhibitDetailScreen 必须提供上一张/下一张展品 TalkBack 动作", detailSrc.contains("ACTION_PREVIOUS_EXHIBIT") && detailSrc.contains("ACTION_NEXT_EXHIBIT"))

        val mainSrc = File("src/main/java/com/lifecamera/app/MainActivity.kt").readText()
        assertTrue("MainActivity 必须通过 RootUiEvent.SwitchExhibit 同步详情页切页与首页索引", mainSrc.contains("RootUiEvent.SwitchExhibit("))
        assertTrue("MainActivity 必须透传 totalExhibitCount 与 onNavigateExhibit", mainSrc.contains("totalExhibitCount =") && mainSrc.contains("onNavigateExhibit ="))
    }
}
