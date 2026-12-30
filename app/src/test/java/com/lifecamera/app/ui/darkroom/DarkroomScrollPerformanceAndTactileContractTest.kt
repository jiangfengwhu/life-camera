package com.lifecamera.app.ui.darkroom

import com.lifecamera.app.ui.perf.CraftRenderTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第 90/100 轮（里程碑 9）暗房底片库大库预取与触觉声景防抖契约单元测试：
 * 1. `ULTRA`（FULL 满血档）、`BALANCED`、`THERMAL_GUARD` 三档预取窗口大小与方向优先级；
 * 2. 越界索引、反向索引、空库及 `NaN`/`Infinity` 非有限值全量防御；
 * 3. 单格缩略图解码边长严格收敛在 `240px..420px`，杜绝 4000px 原图直塞暗房小格；
 * 4. 暗房多选切换、全选/清空、删除确认、长按放大镜与批导入完成的 `>= 42ms` 防抖、静音零声响及热降级风暴抑制。
 */
class DarkroomScrollPerformanceAndTactileContractTest {

    @Test
    fun prefetchWindow_ultraTier_prefetches6AheadAndRetains3BehindForward() {
        val spec = DarkroomScrollPerformanceAndTactileContract.computeDarkroomPrefetchWindow(
            firstVisibleIndex = 20,
            lastVisibleIndex = 31,
            totalCount = 240,
            scrollDirection = DarkroomScrollDirection.FORWARD,
            renderTier = CraftRenderTier.ULTRA,
        )

        assertEquals(20, spec.visibleStartIndex)
        assertEquals(31, spec.visibleEndIndex)
        assertEquals(6, spec.aheadCount)
        assertEquals(3, spec.behindCount)
        assertFalse(spec.isThermalThrottled)
        assertEquals(
            listOf(32, 33, 34, 35, 36, 37, 19, 18, 17),
            spec.prefetchIndices,
        )
        assertEquals(17, spec.prefetchStartIndex)
        assertEquals(37, spec.prefetchEndIndex)
    }

    @Test
    fun prefetchWindow_ultraTier_backwardDirectionPrioritizesEarlierIndices() {
        val spec = DarkroomScrollPerformanceAndTactileContract.computeDarkroomPrefetchWindow(
            firstVisibleIndex = 30,
            lastVisibleIndex = 41,
            totalCount = 200,
            scrollDirection = DarkroomScrollDirection.BACKWARD,
            renderTier = CraftRenderTier.ULTRA,
        )

        assertEquals(
            listOf(29, 28, 27, 26, 25, 24, 42, 43, 44),
            spec.prefetchIndices,
        )
        assertEquals(24, spec.prefetchStartIndex)
        assertEquals(44, spec.prefetchEndIndex)
    }

    @Test
    fun prefetchWindow_balancedTier_scalesTo4AheadAnd2Behind() {
        val spec = DarkroomScrollPerformanceAndTactileContract.computeDarkroomPrefetchWindow(
            firstVisibleIndex = 10,
            lastVisibleIndex = 21,
            totalCount = 150,
            scrollDirection = DarkroomScrollDirection.FORWARD,
            renderTier = CraftRenderTier.BALANCED,
        )

        assertEquals(4, spec.aheadCount)
        assertEquals(2, spec.behindCount)
        assertFalse(spec.isThermalThrottled)
        assertEquals(listOf(22, 23, 24, 25, 9, 8), spec.prefetchIndices)
    }

    @Test
    fun prefetchWindow_thermalGuardTier_shrinksTo2AheadAnd1Behind() {
        val spec = DarkroomScrollPerformanceAndTactileContract.computeDarkroomPrefetchWindow(
            firstVisibleIndex = 50,
            lastVisibleIndex = 61,
            totalCount = 180,
            scrollDirection = DarkroomScrollDirection.FORWARD,
            renderTier = CraftRenderTier.THERMAL_GUARD,
        )

        assertEquals(2, spec.aheadCount)
        assertEquals(1, spec.behindCount)
        assertTrue(spec.isThermalThrottled)
        assertEquals(listOf(62, 63, 49), spec.prefetchIndices)
        assertEquals(49, spec.prefetchStartIndex)
        assertEquals(63, spec.prefetchEndIndex)
    }

    @Test
    fun prefetchWindow_handlesEmptyLibraryOutOfBoundsAndReversedIndicesSafely() {
        val emptySpec = DarkroomScrollPerformanceAndTactileContract.computeDarkroomPrefetchWindow(
            firstVisibleIndex = 0,
            lastVisibleIndex = 5,
            totalCount = 0,
        )
        assertFalse(emptySpec.hasPrefetchWork)
        assertTrue(emptySpec.prefetchIndices.isEmpty())
        assertEquals(-1, emptySpec.visibleStartIndex)
        assertEquals(-1, emptySpec.prefetchStartIndex)

        val negativeTotalSpec = DarkroomScrollPerformanceAndTactileContract.computeDarkroomPrefetchWindow(
            firstVisibleIndex = -10,
            lastVisibleIndex = 99,
            totalCount = -5,
        )
        assertTrue(negativeTotalSpec.prefetchIndices.isEmpty())

        val outOfBoundsReversedSpec = DarkroomScrollPerformanceAndTactileContract.computeDarkroomPrefetchWindow(
            firstVisibleIndex = 999,
            lastVisibleIndex = -25,
            totalCount = 5,
            scrollDirection = DarkroomScrollDirection.FORWARD,
            renderTier = CraftRenderTier.ULTRA,
        )
        assertEquals(0, outOfBoundsReversedSpec.visibleStartIndex)
        assertEquals(4, outOfBoundsReversedSpec.visibleEndIndex)
        assertTrue(outOfBoundsReversedSpec.prefetchIndices.isEmpty())

        val tailBoundarySpec = DarkroomScrollPerformanceAndTactileContract.computeDarkroomPrefetchWindow(
            firstVisibleIndex = 96,
            lastVisibleIndex = 120,
            totalCount = 100,
            scrollDirection = DarkroomScrollDirection.FORWARD,
            renderTier = CraftRenderTier.ULTRA,
        )
        assertEquals(96, tailBoundarySpec.visibleStartIndex)
        assertEquals(99, tailBoundarySpec.visibleEndIndex)
        assertEquals(listOf(95, 94, 93), tailBoundarySpec.prefetchIndices)
        assertTrue(tailBoundarySpec.prefetchIndices.all { it in 0 until 100 })
    }

    @Test
    fun thumbnailDecodeBudget_alwaysClampedBetween240And420PxAndGuardsNonFiniteInputs() {
        val extremeInputs = listOf(
            Triple(Float.NaN, Float.POSITIVE_INFINITY, 3),
            Triple(Float.NEGATIVE_INFINITY, Float.NaN, 4),
            Triple(0f, -2f, 0),
            Triple(2000f, 5f, 2),
            Triple(240f, 1f, 6),
            Triple(412f, 3.5f, 3),
            Triple(390f, 3f, 4),
        )
        for (tier in CraftRenderTier.entries) {
            for ((screenWidth, density, cols) in extremeInputs) {
                val dims = DarkroomScrollPerformanceAndTactileContract.computeThumbnailDecodeDimensions(
                    screenWidthDp = screenWidth,
                    density = density,
                    columnCount = cols,
                    renderTier = tier,
                    horizontalPaddingDp = Float.NaN,
                    spacingDp = Float.POSITIVE_INFINITY,
                    aspectRatio = Float.NaN,
                )
                assertTrue(
                    "解码长边必须严格落在 240..420px，实际=${dims.maxEdgePx}",
                    dims.maxEdgePx in 240..420,
                )
                assertTrue(dims.widthPx in 1..420)
                assertTrue(dims.heightPx in 1..420)
            }
        }

        // 热降级档位解码长边不得大于满血档
        val ultraEdge = DarkroomScrollPerformanceAndTactileContract.computeTargetThumbnailEdgePx(
            columnWidthDp = 96f,
            density = 3f,
            renderTier = CraftRenderTier.ULTRA,
        )
        val thermalEdge = DarkroomScrollPerformanceAndTactileContract.computeTargetThumbnailEdgePx(
            columnWidthDp = 96f,
            density = 3f,
            renderTier = CraftRenderTier.THERMAL_GUARD,
        )
        assertTrue(ultraEdge in 240..420)
        assertTrue(thermalEdge in 240..420)
        assertTrue("热降级档位解码像素应不高于满血档", thermalEdge <= ultraEdge)
    }

    @Test
    fun tactilePulse_enforcesAtLeast42msDebounceAndVelocityAdaptation() {
        for (event in DarkroomTactileEvent.entries) {
            val first = DarkroomScrollPerformanceAndTactileContract.evaluateDarkroomTactilePulse(
                event = event,
                nowMs = 1000L,
                lastTriggeredMs = 0L,
                renderTier = CraftRenderTier.ULTRA,
            )
            assertTrue("最小防抖间隔必须 >= 42ms", first.minDebounceIntervalMs >= 42L)
            assertTrue(first.shouldEmitHaptic)
            assertTrue(first.shouldEmitSound)
            assertFalse(first.suppressedByDebounce)
        }

        // 41ms 触发应被防抖拦截，42ms 应放行
        val blockedAt41ms = DarkroomScrollPerformanceAndTactileContract.evaluateDarkroomTactilePulse(
            event = DarkroomTactileEvent.MULTI_SELECT_TOGGLE,
            nowMs = 1041L,
            lastTriggeredMs = 1000L,
            renderTier = CraftRenderTier.ULTRA,
        )
        assertTrue(blockedAt41ms.suppressedByDebounce)
        assertFalse(blockedAt41ms.shouldEmitHaptic)
        assertFalse(blockedAt41ms.shouldEmitSound)

        val allowedAt42ms = DarkroomScrollPerformanceAndTactileContract.evaluateDarkroomTactilePulse(
            event = DarkroomTactileEvent.MULTI_SELECT_TOGGLE,
            nowMs = 1042L,
            lastTriggeredMs = 1000L,
            renderTier = CraftRenderTier.ULTRA,
        )
        assertFalse(allowedAt42ms.suppressedByDebounce)
        assertTrue(allowedAt42ms.shouldEmitHaptic)

        // 高速滑动时自动延长防抖间隔，且防御 NaN/Infinity 速度
        val fastScrollSpec = DarkroomScrollPerformanceAndTactileContract.evaluateDarkroomTactilePulse(
            event = DarkroomTactileEvent.MULTI_SELECT_TOGGLE,
            nowMs = 1050L,
            lastTriggeredMs = 1000L,
            scrollVelocityPxPerSec = 3600f,
        )
        assertTrue(fastScrollSpec.minDebounceIntervalMs > 42L)
        assertTrue(fastScrollSpec.suppressedByDebounce)

        val nonFiniteVelocitySpec = DarkroomScrollPerformanceAndTactileContract.evaluateDarkroomTactilePulse(
            event = DarkroomTactileEvent.MULTI_SELECT_TOGGLE,
            nowMs = 2000L,
            lastTriggeredMs = 1000L,
            scrollVelocityPxPerSec = Float.NaN,
        )
        assertTrue(nonFiniteVelocitySpec.shouldEmitHaptic)
        assertEquals(42L, nonFiniteVelocitySpec.minDebounceIntervalMs)
    }

    @Test
    fun tactilePulse_silentModeZeroSoundPreservesGentleHaptic() {
        val normal = DarkroomScrollPerformanceAndTactileContract.evaluateDarkroomTactilePulse(
            event = DarkroomTactileEvent.LOUPE_PEEK_ACTIVATE,
            nowMs = 2000L,
            lastTriggeredMs = 0L,
            isSilentMode = false,
        )
        val silent = DarkroomScrollPerformanceAndTactileContract.evaluateDarkroomTactilePulse(
            event = DarkroomTactileEvent.LOUPE_PEEK_ACTIVATE,
            nowMs = 2000L,
            lastTriggeredMs = 0L,
            isSilentMode = true,
        )

        assertTrue(silent.isSilentMode)
        assertFalse("静音态必须零声响", silent.shouldEmitSound)
        assertEquals(0f, silent.soundVolume, 0.0001f)
        assertTrue("静音态必须保留轻柔触觉", silent.shouldEmitHaptic)
        assertTrue("静音态触觉应轻柔克制", silent.hapticIntensity in 0.20f..normal.hapticIntensity)
    }

    @Test
    fun tactilePulse_thermalGuardSuppressesHighFrequencyTactileStorm() {
        val stormBlocked = DarkroomScrollPerformanceAndTactileContract.evaluateDarkroomTactilePulse(
            event = DarkroomTactileEvent.MULTI_SELECT_TOGGLE,
            nowMs = 2000L,
            lastTriggeredMs = 1500L,
            renderTier = CraftRenderTier.THERMAL_GUARD,
            recentPulseCountInWindow = DarkroomScrollPerformanceAndTactileContract.THERMAL_STORM_MAX_PULSES_IN_WINDOW,
        )
        assertTrue("THERMAL_GUARD 高频连续脉冲必须被风暴守卫抑制", stormBlocked.suppressedByThermalStorm)
        assertFalse(stormBlocked.shouldEmitHaptic)
        assertFalse(stormBlocked.shouldEmitSound)

        // 离散关键确认（如批量导入完成 / 删除确认）在热降级且满足防抖时仍保留轻柔触觉确认、关闭外放机械声
        val discreteConfirm = DarkroomScrollPerformanceAndTactileContract.evaluateDarkroomTactilePulse(
            event = DarkroomTactileEvent.BATCH_IMPORT_COMPLETE,
            nowMs = 2500L,
            lastTriggeredMs = 1500L,
            renderTier = CraftRenderTier.THERMAL_GUARD,
            recentPulseCountInWindow = 4,
        )
        assertFalse(discreteConfirm.suppressedByThermalStorm)
        assertTrue(discreteConfirm.shouldEmitHaptic)
        assertFalse(discreteConfirm.shouldEmitSound)
        assertTrue(discreteConfirm.minDebounceIntervalMs >= DarkroomScrollPerformanceAndTactileContract.THERMAL_GUARD_MIN_DEBOUNCE_MS)
    }
}
