package com.lifecamera.app.ui.album

import com.lifecamera.app.ui.theme.ContrastTypographyContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.math.abs

class DarkroomLoupePeekContractTest {

    private fun utcEpochSec(
        year: Int,
        month: Int,
        day: Int,
        hour: Int = 16,
        minute: Int = 15,
    ): Long = LocalDateTime.of(year, month, day, hour, minute, 0).toEpochSecond(ZoneOffset.UTC)

    @Test
    fun canActivatePeekEnforcesMultiSelectAndDateScrubberMutualExclusion() {
        val contract = DarkroomLoupePeekContract

        // 仅在单选浏览态且非日期滑条拖拽态下允许长按激活
        assertTrue(contract.canActivatePeek(isMultiSelectMode = false, isScrubbingDate = false))

        // 多选模式、日期滑条拖拽态、或两者同时存在时严格禁止激活
        assertFalse(contract.canActivatePeek(isMultiSelectMode = true, isScrubbingDate = false))
        assertFalse(contract.canActivatePeek(isMultiSelectMode = false, isScrubbingDate = true))
        assertFalse(contract.canActivatePeek(isMultiSelectMode = true, isScrubbingDate = true))
    }

    @Test
    fun activateAndDismissPeekManageStateAndSanitizeMalformedInputs() {
        val contract = DarkroomLoupePeekContract
        val epoch = utcEpochSec(2026, 12, 30, 16, 15)

        val active = contract.activatePeek(
            photoId = 108L,
            uriString = "  content://media/external/images/media/108  ",
            widthPx = 3000,
            heightPx = 4000,
            dateTakenEpochSec = epoch,
        )
        assertTrue(active.isActive)
        assertEquals(108L, active.photoId)
        assertEquals("content://media/external/images/media/108", active.uriString)
        assertEquals(3000, active.widthPx)
        assertEquals(4000, active.heightPx)
        assertEquals(epoch, active.dateTakenEpochSec)

        // 空 URI 安全回退为非激活态
        val blankUri = contract.activatePeek(
            photoId = 109L,
            uriString = "   ",
            widthPx = 3000,
            heightPx = 4000,
            dateTakenEpochSec = epoch,
        )
        assertFalse(blankUri.isActive)
        assertEquals("", blankUri.uriString)

        // 负数宽高与非法/溢出时间戳自动清洗归零，不抛异常
        val sanitized = contract.activatePeek(
            photoId = 110L,
            uriString = "content://media/external/images/media/110",
            widthPx = -120,
            heightPx = -400,
            dateTakenEpochSec = Long.MAX_VALUE,
        )
        assertTrue(sanitized.isActive)
        assertEquals(0, sanitized.widthPx)
        assertEquals(0, sanitized.heightPx)
        assertEquals(0L, sanitized.dateTakenEpochSec)

        // dismissPeek 彻底复位
        val dismissed = contract.dismissPeek()
        assertFalse(dismissed.isActive)
        assertEquals(0L, dismissed.photoId)
        assertEquals("", dismissed.uriString)
    }

    @Test
    fun computeLoupePreviewBoundsClampsAspectRatiosAndPreservesDistortionFreeBreathingRoom() {
        val contract = DarkroomLoupePeekContract
        val containerW = 390f
        val containerH = 844f

        // 1. 极端超宽画幅（4000x1000 -> 4.0）安全钳位至 1.78f
        val ultraWide = contract.computeLoupePreviewBounds(
            photoWidthPx = 4000,
            photoHeightPx = 1000,
            containerWidthDp = containerW,
            containerHeightDp = containerH,
        )
        assertEquals(contract.MAX_ASPECT_RATIO, ultraWide.clampedAspectRatio, 0.0001f)
        assertEquals(ultraWide.clampedAspectRatio, ultraWide.widthDp / ultraWide.heightDp, 0.001f)
        assertTrue(ultraWide.widthDp <= containerW - contract.HORIZONTAL_MARGIN_DP * 2f + 0.01f)
        assertTrue(ultraWide.heightDp <= containerH * 0.72f + 0.01f)

        // 2. 极端超长竖图（900x4000 -> 0.225）安全钳位至 0.56f，并保持上下呼吸留白
        val ultraTall = contract.computeLoupePreviewBounds(
            photoWidthPx = 900,
            photoHeightPx = 4000,
            containerWidthDp = containerW,
            containerHeightDp = containerH,
        )
        assertEquals(contract.MIN_ASPECT_RATIO, ultraTall.clampedAspectRatio, 0.0001f)
        assertEquals(ultraTall.clampedAspectRatio, ultraTall.widthDp / ultraTall.heightDp, 0.001f)
        assertTrue(
            "竖长图必须保留充足上下呼吸留白",
            containerH - ultraTall.heightDp >= contract.VERTICAL_BREATHING_RESERVED_DP,
        )

        // 3. 标准 3:4、1:1、16:9 严格无畸变且面积视觉均衡
        val portrait34 = contract.computeLoupePreviewBounds(3000, 4000, containerW, containerH)
        val square11 = contract.computeLoupePreviewBounds(2400, 2400, containerW, containerH)
        val landscape169 = contract.computeLoupePreviewBounds(3840, 2160, containerW, containerH)

        for (b in listOf(portrait34, square11, landscape169)) {
            assertTrue(b.widthDp > 0f && b.heightDp > 0f)
            assertTrue(b.widthDp.isFinite() && b.heightDp.isFinite())
            assertTrue(
                "输出尺寸必须严格保持无畸变宽高比",
                abs((b.widthDp / b.heightDp) - b.clampedAspectRatio) < 0.001f,
            )
            assertTrue(b.widthDp <= containerW - contract.HORIZONTAL_MARGIN_DP * 2f + 0.01f)
            assertTrue(b.heightDp <= containerH - contract.VERTICAL_BREATHING_RESERVED_DP + 0.01f)
        }

        // 4. 缺失或负数尺寸安全回退为默认 3:4
        val zeroDims = contract.computeLoupePreviewBounds(0, 0, containerW, containerH)
        val negativeDims = contract.computeLoupePreviewBounds(-300, 400, containerW, containerH)
        assertEquals(contract.DEFAULT_ASPECT_RATIO, zeroDims.clampedAspectRatio, 0.0001f)
        assertEquals(contract.DEFAULT_ASPECT_RATIO, negativeDims.clampedAspectRatio, 0.0001f)
        assertEquals(zeroDims.widthDp, negativeDims.widthDp, 0.001f)
        assertEquals(zeroDims.heightDp, negativeDims.heightDp, 0.001f)

        // 5. 容器尺寸异常（0/负数/NaN/Infinity）安全归零，绝不产生 NaN
        for ((cw, ch) in listOf(0f to 800f, 390f to -10f, Float.NaN to 800f, 390f to Float.POSITIVE_INFINITY)) {
            val invalid = contract.computeLoupePreviewBounds(3000, 4000, cw, ch)
            assertEquals(0f, invalid.widthDp, 0.0001f)
            assertEquals(0f, invalid.heightDp, 0.0001f)
            assertFalse(invalid.widthDp.isNaN())
            assertFalse(invalid.heightDp.isNaN())
        }
    }

    @Test
    fun formatDarkroomPeekCaptionFormatsTnumMetadataAndDegradesGracefully() {
        val contract = DarkroomLoupePeekContract
        val epoch = utcEpochSec(2026, 12, 30, 16, 15)

        // 标准 3:4 完整单行元信息
        assertEquals(
            "2026.12.30 · 16:15 · 3:4",
            contract.formatDarkroomPeekCaption(
                dateTakenEpochSec = epoch,
                widthPx = 3000,
                heightPx = 4000,
                zoneId = ZoneOffset.UTC,
            ),
        )

        // 16:9 横图与 1:1 方图
        assertEquals(
            "2026.12.30 · 16:15 · 16:9",
            contract.formatDarkroomPeekCaption(epoch, 3840, 2160, ZoneOffset.UTC),
        )
        assertEquals(
            "2026.12.30 · 16:15 · 1:1",
            contract.formatDarkroomPeekCaption(epoch, 2048, 2048, ZoneOffset.UTC),
        )

        // 缺失或异常尺寸时优雅降级为纯日期时刻，绝不出现 0×0 或 NaN
        val missingSizeCaption = contract.formatDarkroomPeekCaption(epoch, 0, 0, ZoneOffset.UTC)
        assertEquals("2026.12.30 · 16:15", missingSizeCaption)
        assertFalse(missingSizeCaption.contains("0×0"))
        assertFalse(missingSizeCaption.contains("NaN"))

        val negativeSizeCaption = contract.formatDarkroomPeekCaption(epoch, -500, 1200, ZoneOffset.UTC)
        assertEquals("2026.12.30 · 16:15", negativeSizeCaption)

        // 异常时间戳时优雅降级为纯画幅比例或空串
        assertEquals("3:4", contract.formatDarkroomPeekCaption(0L, 3000, 4000, ZoneOffset.UTC))
        assertEquals("3:4", contract.formatDarkroomPeekCaption(-100L, 3000, 4000, ZoneOffset.UTC))
        assertEquals("3:4", contract.formatDarkroomPeekCaption(Long.MAX_VALUE, 3000, 4000, ZoneOffset.UTC))
        assertEquals("", contract.formatDarkroomPeekCaption(0L, 0, 0, ZoneOffset.UTC))
    }

    @Test
    fun accessibilitySemanticsAndContrastMeetRedlines() {
        val contract = DarkroomLoupePeekContract
        val epoch = utcEpochSec(2026, 12, 30, 16, 15)

        assertEquals(
            "暗房检片预览，2026年12月30日，松手关闭预览",
            contract.formatPeekAccessibilityDescription(epoch, ZoneOffset.UTC),
        )
        assertEquals(
            "暗房检片预览，松手关闭预览",
            contract.formatPeekAccessibilityDescription(0L, ZoneOffset.UTC),
        )
        assertEquals(
            "暗房检片预览，松手关闭预览",
            contract.formatPeekAccessibilityDescription(Long.MAX_VALUE, ZoneOffset.UTC),
        )
        assertTrue(contract.formatPeekActionAccessibilityDescription().contains("选入画廊"))

        // 「选入画廊」微胶囊必须满足 WCAG AAA 对比度与 >= 48dp 触控热区
        assertTrue(
            "选入画廊微胶囊主文字必须满足 WCAG AAA 对比度",
            ContrastTypographyContract.meetsWcagAaaNormalText(
                fgArgb = ContrastTypographyContract.GALLERY_TEXT_PRIMARY_ARGB,
                bgArgb = contract.LOUPE_ACTION_CAPSULE_BG_ARGB,
            ),
        )
        assertTrue(
            "检片元信息文字在纯黑磨砂遮罩上必须满足 WCAG AAA 对比度",
            ContrastTypographyContract.meetsWcagAaaNormalText(
                fgArgb = ContrastTypographyContract.GALLERY_TEXT_SECONDARY_ARGB,
                bgArgb = contract.LOUPE_SCRIM_SURFACE_ARGB,
            ),
        )
        assertTrue(
            "选入画廊微胶囊触控热区必须 >= 48dp",
            contract.LOUPE_ACTION_TOUCH_MIN_DP >= 48f,
        )
    }

}
