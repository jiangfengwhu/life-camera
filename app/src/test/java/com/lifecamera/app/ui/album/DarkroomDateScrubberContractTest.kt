package com.lifecamera.app.ui.album

import com.lifecamera.app.ui.theme.ContrastTypographyContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneOffset

class DarkroomDateScrubberContractTest {

    private fun utcEpochSec(year: Int, month: Int, day: Int, hour: Int = 12): Long {
        return LocalDateTime.of(year, month, day, hour, 0, 0).toEpochSecond(ZoneOffset.UTC)
    }

    @Test
    fun shouldShowDateScrubberEnforcesMinimumLibrarySizeAndViewportRatio() {
        val contract = DarkroomDateScrubberContract

        // 小库严格隐藏，保持画面极致纯净
        assertFalse(contract.shouldShowDateScrubber(totalItems = 0, visibleItemCount = 12))
        assertFalse(contract.shouldShowDateScrubber(totalItems = 18, visibleItemCount = 9))
        assertFalse(contract.shouldShowDateScrubber(totalItems = 35, visibleItemCount = 12))

        // 可见数量异常（<= 0）时安全隐藏
        assertFalse(contract.shouldShowDateScrubber(totalItems = 120, visibleItemCount = 0))
        assertFalse(contract.shouldShowDateScrubber(totalItems = 120, visibleItemCount = -4))

        // 达到 36 张且 >= 可见数量 1.8 倍时激活
        assertTrue(contract.shouldShowDateScrubber(totalItems = 36, visibleItemCount = 20))
        assertFalse(contract.shouldShowDateScrubber(totalItems = 36, visibleItemCount = 21))

        // 百张以上大库稳定激活
        assertTrue(contract.shouldShowDateScrubber(totalItems = 180, visibleItemCount = 15))
        assertTrue(contract.shouldShowDateScrubber(totalItems = 1200, visibleItemCount = 24))
    }

    @Test
    fun buildDateAnchorsMergesYearMonthsAndDefendsAgainstMalformedTimestamps() {
        val timestamps = listOf(
            0L, // 异常 0 值
            -86400L, // 异常负值
            utcEpochSec(2026, 12, 28), // idx 2 -> 2026.12
            utcEpochSec(2026, 12, 10), // idx 3 -> 同月归并
            utcEpochSec(2026, 11, 20), // idx 4 -> 2026.11
            Long.MAX_VALUE, // 溢出异常值
            utcEpochSec(2026, 12, 1), // idx 6 -> 未排序重复旧月，不重复建锚点
            utcEpochSec(2025, 3, 15), // idx 7 -> 2025.03
            Long.MIN_VALUE, // 负溢出异常值
        )

        val anchors = DarkroomDateScrubberContract.buildDateAnchors(
            timestampsEpochSec = timestamps,
            zoneId = ZoneOffset.UTC,
        )

        assertEquals(3, anchors.size)
        assertEquals(DarkroomDateAnchor(firstItemIndex = 2, year = 2026, month = 12, label = "2026.12"), anchors[0])
        assertEquals(DarkroomDateAnchor(firstItemIndex = 4, year = 2026, month = 11, label = "2026.11"), anchors[1])
        assertEquals(DarkroomDateAnchor(firstItemIndex = 7, year = 2025, month = 3, label = "2025.03"), anchors[2])

        // 全空或全异常时间戳安全返回空列表，绝不抛异常
        assertTrue(DarkroomDateScrubberContract.buildDateAnchors(emptyList(), ZoneOffset.UTC).isEmpty())
        assertTrue(
            DarkroomDateScrubberContract.buildDateAnchors(
                listOf(0L, -1L, Long.MIN_VALUE, Long.MAX_VALUE),
                ZoneOffset.UTC,
            ).isEmpty(),
        )
    }

    @Test
    fun thumbFractionAndTargetIndexMapBidirectionallyWithStrictClamping() {
        val contract = DarkroomDateScrubberContract

        // computeThumbFraction 边界与正常比例
        assertEquals(0f, contract.computeThumbFraction(firstVisibleIndex = 0, totalItems = 100, visibleItemCount = 12), 0.0001f)
        assertEquals(0.5f, contract.computeThumbFraction(firstVisibleIndex = 44, totalItems = 100, visibleItemCount = 12), 0.0001f)
        assertEquals(1f, contract.computeThumbFraction(firstVisibleIndex = 88, totalItems = 100, visibleItemCount = 12), 0.0001f)
        assertEquals(1f, contract.computeThumbFraction(firstVisibleIndex = 140, totalItems = 100, visibleItemCount = 12), 0.0001f)
        assertEquals(0f, contract.computeThumbFraction(firstVisibleIndex = -10, totalItems = 100, visibleItemCount = 12), 0.0001f)
        assertEquals(0f, contract.computeThumbFraction(firstVisibleIndex = 5, totalItems = 10, visibleItemCount = 12), 0.0001f)
        assertEquals(0f, contract.computeThumbFraction(firstVisibleIndex = 0, totalItems = 0, visibleItemCount = 0), 0.0001f)

        // resolveTargetIndexFromFraction 边界与非有限浮点防护
        assertEquals(0, contract.resolveTargetIndexFromFraction(fraction = 0f, totalItems = 200))
        assertEquals(199, contract.resolveTargetIndexFromFraction(fraction = 1f, totalItems = 200))
        assertEquals(100, contract.resolveTargetIndexFromFraction(fraction = 0.5f, totalItems = 200))
        assertEquals(0, contract.resolveTargetIndexFromFraction(fraction = -0.35f, totalItems = 200))
        assertEquals(199, contract.resolveTargetIndexFromFraction(fraction = 1.45f, totalItems = 200))
        assertEquals(0, contract.resolveTargetIndexFromFraction(fraction = Float.NaN, totalItems = 200))
        assertEquals(0, contract.resolveTargetIndexFromFraction(fraction = Float.POSITIVE_INFINITY, totalItems = 200))
        assertEquals(0, contract.resolveTargetIndexFromFraction(fraction = 0.6f, totalItems = 0))
        assertEquals(0, contract.resolveTargetIndexFromFraction(fraction = 0.6f, totalItems = 1))
    }

    @Test
    fun resolveDateLabelAndMonthBoundaryCrossingDebounceHaptics() {
        val anchors = listOf(
            DarkroomDateAnchor(firstItemIndex = 0, year = 2026, month = 12, label = "2026.12"),
            DarkroomDateAnchor(firstItemIndex = 18, year = 2026, month = 11, label = "2026.11"),
            DarkroomDateAnchor(firstItemIndex = 46, year = 2026, month = 10, label = "2026.10"),
        )

        assertEquals("2026.12", DarkroomDateScrubberContract.resolveDateLabelForIndex(-5, anchors))
        assertEquals("2026.12", DarkroomDateScrubberContract.resolveDateLabelForIndex(0, anchors))
        assertEquals("2026.12", DarkroomDateScrubberContract.resolveDateLabelForIndex(17, anchors))
        assertEquals("2026.11", DarkroomDateScrubberContract.resolveDateLabelForIndex(18, anchors))
        assertEquals("2026.11", DarkroomDateScrubberContract.resolveDateLabelForIndex(45, anchors))
        assertEquals("2026.10", DarkroomDateScrubberContract.resolveDateLabelForIndex(46, anchors))
        assertEquals("2026.10", DarkroomDateScrubberContract.resolveDateLabelForIndex(999, anchors))
        assertEquals("", DarkroomDateScrubberContract.resolveDateLabelForIndex(5, emptyList()))

        // 跨月触觉防抖：起手 null 不误震，同月滑动不震，跨月瞬间精准触发一次
        assertFalse(DarkroomDateScrubberContract.hasMonthBoundaryCrossed(null, "2026.12"))
        assertFalse(DarkroomDateScrubberContract.hasMonthBoundaryCrossed("", "2026.12"))
        assertFalse(DarkroomDateScrubberContract.hasMonthBoundaryCrossed("2026.12", ""))
        assertFalse(DarkroomDateScrubberContract.hasMonthBoundaryCrossed("2026.12", "2026.12"))
        assertFalse(DarkroomDateScrubberContract.hasMonthBoundaryCrossed(" 2026.12 ", "2026.12"))
        assertTrue(DarkroomDateScrubberContract.hasMonthBoundaryCrossed("2026.12", "2026.11"))
        assertTrue(DarkroomDateScrubberContract.hasMonthBoundaryCrossed("2026.11", "2025.03"))
    }

    @Test
    fun accessibilityCopyAndCapsuleContrastMeetRedlines() {
        assertEquals(
            "快速按月份定位底片，当前 2026 年 12 月",
            DarkroomDateScrubberContract.formatAccessibilityDescription("2026.12"),
        )
        assertEquals(
            "快速按月份定位底片，当前 2025 年 3 月",
            DarkroomDateScrubberContract.formatAccessibilityDescription("2025.03"),
        )
        assertEquals(
            "快速按月份定位底片",
            DarkroomDateScrubberContract.formatAccessibilityDescription(""),
        )

        // 月份磨砂胶囊：暖象牙白文字叠加深黑磨砂底色必须满足 WCAG AAA 对比度
        assertTrue(
            "日期胶囊必须满足 WCAG AAA 对比度",
            ContrastTypographyContract.meetsWcagAaaNormalText(
                fgArgb = ContrastTypographyContract.GALLERY_TEXT_PRIMARY_ARGB,
                bgArgb = DarkroomDateScrubberContract.CAPSULE_SURFACE_ARGB,
            ),
        )
        assertTrue(
            "滑条隐形触控热区必须 >= 48dp",
            DarkroomDateScrubberContract.TOUCH_TARGET_MIN_DP >= 48f,
        )
    }

    @Test
    fun darkroomDateScrubberStaticSourceAuditPasses() {
        val contractSrc = File("src/main/java/com/lifecamera/app/ui/album/DarkroomDateScrubberContract.kt").readText()
        val drawerSrc = File("src/main/java/com/lifecamera/app/ui/album/DarkroomContactSheetDrawer.kt").readText()

        // 确认暗房抽屉完整接入日期快速滑条契约
        assertTrue("DarkroomContactSheetDrawer 必须接入 DarkroomDateScrubberContract", drawerSrc.contains("DarkroomDateScrubberContract"))
        assertTrue("必须接入 shouldShowDateScrubber", drawerSrc.contains("DarkroomDateScrubberContract.shouldShowDateScrubber("))
        assertTrue("必须接入 buildDateAnchors", drawerSrc.contains("DarkroomDateScrubberContract.buildDateAnchors("))
        assertTrue("必须接入 computeThumbFraction", drawerSrc.contains("DarkroomDateScrubberContract.computeThumbFraction("))
        assertTrue("必须接入 resolveTargetIndexFromFraction", drawerSrc.contains("DarkroomDateScrubberContract.resolveTargetIndexFromFraction("))
        assertTrue("必须接入 resolveDateLabelForIndex", drawerSrc.contains("DarkroomDateScrubberContract.resolveDateLabelForIndex("))
        assertTrue("必须接入 hasMonthBoundaryCrossed", drawerSrc.contains("DarkroomDateScrubberContract.hasMonthBoundaryCrossed("))
        assertTrue("必须接入 formatAccessibilityDescription", drawerSrc.contains("DarkroomDateScrubberContract.formatAccessibilityDescription("))
        assertTrue("必须使用 LazyVerticalGridState.scrollToItem 实现瞬时定位", drawerSrc.contains("gridState.scrollToItem(targetIndex)"))
        assertTrue("必须复用 TactileEngine 触发跨月机械棘轮微震", drawerSrc.contains("tactile.playKnurledWheelTick("))
        assertTrue("必须保障 >= 48.dp 隐形触控热区", drawerSrc.contains("DarkroomDateScrubberContract.TOUCH_TARGET_MIN_DP"))
        assertTrue("必须保留 DarkroomNestedScrollContract 嵌套滚动仲裁", drawerSrc.contains("DarkroomNestedScrollContract"))

        // 零 fadeIn / fadeOut / Crossfade 红线
        assertFalse("DarkroomContactSheetDrawer 严禁使用 fadeIn(", drawerSrc.contains("fadeIn("))
        assertFalse("DarkroomContactSheetDrawer 严禁使用 fadeOut(", drawerSrc.contains("fadeOut("))
        assertFalse("DarkroomContactSheetDrawer 严禁使用 Crossfade(", drawerSrc.contains("Crossfade("))

        // 零禁用词红线
        val forbidden = listOf("/100", "第一次", "初次", "首次", "乌丝栏", "宣纸", "朱砂", "跋文", "展签", "入馆", "合匣")
        for (word in forbidden) {
            assertFalse("DarkroomDateScrubberContract 严禁包含禁用词 '$word'", contractSrc.contains(word))
            assertFalse("DarkroomContactSheetDrawer 严禁包含禁用词 '$word'", drawerSrc.contains(word))
        }
    }
}
