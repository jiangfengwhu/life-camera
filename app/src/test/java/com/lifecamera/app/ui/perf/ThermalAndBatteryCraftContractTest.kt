package com.lifecamera.app.ui.perf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ThermalAndBatteryCraftContractTest {

    private val contract = ThermalAndBatteryCraftContract

    @Test
    fun resolveRenderTierCoversAllThermalStatusesFromNoneToShutdown() {
        assertEquals(
            "正常温度且非省电、非低电量应为 ULTRA",
            CraftRenderTier.ULTRA,
            contract.resolveRenderTier(
                thermalStatus = contract.THERMAL_STATUS_NONE,
                isPowerSaveMode = false,
                batteryPercent = 82,
            ),
        )
        assertEquals(
            "THERMAL_STATUS_LIGHT 应自动温和降载至 BALANCED",
            CraftRenderTier.BALANCED,
            contract.resolveRenderTier(
                thermalStatus = contract.THERMAL_STATUS_LIGHT,
                isPowerSaveMode = false,
                batteryPercent = 82,
            ),
        )
        assertEquals(
            "THERMAL_STATUS_MODERATE 应保持 BALANCED",
            CraftRenderTier.BALANCED,
            contract.resolveRenderTier(
                thermalStatus = contract.THERMAL_STATUS_MODERATE,
                isPowerSaveMode = false,
                batteryPercent = 82,
            ),
        )

        val severeAndAbove = intArrayOf(
            contract.THERMAL_STATUS_SEVERE,
            contract.THERMAL_STATUS_CRITICAL,
            contract.THERMAL_STATUS_EMERGENCY,
            contract.THERMAL_STATUS_SHUTDOWN,
        )
        for (status in severeAndAbove) {
            assertEquals(
                "热状态=$status（SEVERE 及以上）必须进入 THERMAL_GUARD 保护相机与机身降温",
                CraftRenderTier.THERMAL_GUARD,
                contract.resolveRenderTier(
                    thermalStatus = status,
                    isPowerSaveMode = false,
                    batteryPercent = 95,
                ),
            )
            assertEquals(
                "重度发热叠加省电模式仍必须维持最高保护档 THERMAL_GUARD",
                CraftRenderTier.THERMAL_GUARD,
                contract.resolveRenderTier(
                    thermalStatus = status,
                    isPowerSaveMode = true,
                    batteryPercent = 10,
                ),
            )
        }
    }

    @Test
    fun resolveRenderTierHandlesPowerSaveModeAndLowBatteryBoundaries() {
        assertEquals(
            "开启系统省电模式且温度正常时应降载至 BALANCED",
            CraftRenderTier.BALANCED,
            contract.resolveRenderTier(
                thermalStatus = contract.THERMAL_STATUS_NONE,
                isPowerSaveMode = true,
                batteryPercent = 90,
            ),
        )
        assertEquals(
            "省电模式开启且电量未知（null）时也应降载至 BALANCED",
            CraftRenderTier.BALANCED,
            contract.resolveRenderTier(
                thermalStatus = contract.THERMAL_STATUS_NONE,
                isPowerSaveMode = true,
                batteryPercent = null,
            ),
        )

        // 低电量边界：0%..15% -> BALANCED；16%..100% / null -> ULTRA
        for (lowPct in intArrayOf(0, 1, 5, 14, 15)) {
            assertEquals(
                "电量=$lowPct%（≤15%）应温和降载至 BALANCED",
                CraftRenderTier.BALANCED,
                contract.resolveRenderTier(
                    thermalStatus = contract.THERMAL_STATUS_NONE,
                    isPowerSaveMode = false,
                    batteryPercent = lowPct,
                ),
            )
        }
        for (normalPct in arrayOf<Int?>(16, 20, 50, 100, null)) {
            assertEquals(
                "电量=$normalPct（>15% 或未知）且常温非省电应保持 ULTRA",
                CraftRenderTier.ULTRA,
                contract.resolveRenderTier(
                    thermalStatus = contract.THERMAL_STATUS_NONE,
                    isPowerSaveMode = false,
                    batteryPercent = normalPct,
                ),
            )
        }
    }

    @Test
    fun resolveRenderTierDefendsNegativeAndOutOfRangeInputs() {
        assertEquals(
            "负热状态应安全归零为 NONE -> ULTRA",
            CraftRenderTier.ULTRA,
            contract.resolveRenderTier(
                thermalStatus = -1,
                isPowerSaveMode = false,
                batteryPercent = 80,
            ),
        )
        assertEquals(
            "Int.MIN_VALUE 热状态应安全防御不崩溃",
            CraftRenderTier.ULTRA,
            contract.resolveRenderTier(
                thermalStatus = Int.MIN_VALUE,
                isPowerSaveMode = false,
                batteryPercent = 80,
            ),
        )
        assertEquals(
            "超过 SHUTDOWN 的未来热状态值（如 7 / Int.MAX_VALUE）必须安全进入 THERMAL_GUARD",
            CraftRenderTier.THERMAL_GUARD,
            contract.resolveRenderTier(
                thermalStatus = 7,
                isPowerSaveMode = false,
                batteryPercent = 80,
            ),
        )
        assertEquals(
            "Int.MAX_VALUE 热状态必须安全进入 THERMAL_GUARD",
            CraftRenderTier.THERMAL_GUARD,
            contract.resolveRenderTier(
                thermalStatus = Int.MAX_VALUE,
                isPowerSaveMode = false,
                batteryPercent = 80,
            ),
        )

        // 负数电量（如 BatteryManager 未知读数 -1 / Int.MIN_VALUE）与超界电量（>100）不得触发误降载
        for (abnormalPct in intArrayOf(-1, -50, Int.MIN_VALUE, 101, 250, Int.MAX_VALUE)) {
            assertEquals(
                "异常/超界电量读数=$abnormalPct 不应导致误降载",
                CraftRenderTier.ULTRA,
                contract.resolveRenderTier(
                    thermalStatus = contract.THERMAL_STATUS_NONE,
                    isPowerSaveMode = false,
                    batteryPercent = abnormalPct,
                ),
            )
        }
    }

    @Test
    fun budgetForDefinesExactTierBudgetsAndMonotonicDegradation() {
        val ultra = contract.budgetFor(CraftRenderTier.ULTRA)
        val balanced = contract.budgetFor(CraftRenderTier.BALANCED)
        val guard = contract.budgetFor(CraftRenderTier.THERMAL_GUARD)

        assertEquals(CraftRenderTier.ULTRA, ultra.tier)
        assertEquals(1.0f, ultra.starlightTimeScale, 1e-6f)
        assertEquals(60, ultra.starlightTargetFps)
        assertEquals(16L, ultra.gyroMinIntervalMs)
        assertTrue(ultra.enableGyroParallax)
        assertTrue(ultra.enableAmbientAuraMotion)

        assertEquals(CraftRenderTier.BALANCED, balanced.tier)
        assertEquals(0.5f, balanced.starlightTimeScale, 1e-6f)
        assertEquals(30, balanced.starlightTargetFps)
        assertEquals(33L, balanced.gyroMinIntervalMs)
        assertTrue(balanced.enableGyroParallax)
        assertTrue(balanced.enableAmbientAuraMotion)

        assertEquals(CraftRenderTier.THERMAL_GUARD, guard.tier)
        assertEquals(0.0f, guard.starlightTimeScale, 1e-6f)
        assertEquals(0, guard.starlightTargetFps)
        assertFalse(guard.enableGyroParallax)
        assertFalse(guard.enableAmbientAuraMotion)

        // 单调降载不变量验证
        assertTrue(ultra.starlightTimeScale > balanced.starlightTimeScale)
        assertTrue(balanced.starlightTimeScale > guard.starlightTimeScale)
        assertTrue(ultra.starlightTargetFps > balanced.starlightTargetFps)
        assertTrue(balanced.starlightTargetFps > guard.starlightTargetFps)
        assertTrue(ultra.gyroMinIntervalMs < balanced.gyroMinIntervalMs)
        assertTrue(balanced.gyroMinIntervalMs < guard.gyroMinIntervalMs)
    }

    @Test
    fun shouldThrottleStarlightFrameAndDeltaMathAreAccurate() {
        val ultra = contract.budgetFor(CraftRenderTier.ULTRA)
        val balanced = contract.budgetFor(CraftRenderTier.BALANCED)
        val guard = contract.budgetFor(CraftRenderTier.THERMAL_GUARD)

        // ULTRA (60fps -> minInterval = 16ms)
        assertTrue("负帧间隔应安全节流", contract.shouldThrottleStarlightFrame(-10L, ultra))
        assertTrue("120Hz 半帧（8ms）在 60fps 预算下应节流", contract.shouldThrottleStarlightFrame(8L, ultra))
        assertTrue("15ms 未达 16ms 阈值应节流", contract.shouldThrottleStarlightFrame(15L, ultra))
        assertFalse("16ms 达到 60fps 节拍应放行", contract.shouldThrottleStarlightFrame(16L, ultra))
        assertFalse("33ms 超过 60fps 节拍应放行", contract.shouldThrottleStarlightFrame(33L, ultra))

        // BALANCED (30fps -> minInterval = 33ms)
        assertTrue("60Hz 单帧（16ms）在 30fps 预算下应跳过", contract.shouldThrottleStarlightFrame(16L, balanced))
        assertTrue("32ms 未达 33ms 阈值应跳过", contract.shouldThrottleStarlightFrame(32L, balanced))
        assertFalse("33ms 达到 30fps 节拍应放行", contract.shouldThrottleStarlightFrame(33L, balanced))
        assertFalse("66ms 超过 30fps 节拍应放行", contract.shouldThrottleStarlightFrame(66L, balanced))

        // THERMAL_GUARD (0fps / 0.0f scale -> 恒定节流零重绘)
        assertTrue(contract.shouldThrottleStarlightFrame(0L, guard))
        assertTrue(contract.shouldThrottleStarlightFrame(16L, guard))
        assertTrue(contract.shouldThrottleStarlightFrame(1000L, guard))
        assertTrue(contract.shouldThrottleStarlightFrame(Long.MAX_VALUE, guard))

        // 时间步进增量与上限钳位
        assertEquals(0.016f, contract.computeStarlightDeltaSeconds(16L, ultra), 1e-6f)
        assertEquals(0.0165f, contract.computeStarlightDeltaSeconds(33L, balanced), 1e-6f)
        assertEquals(0.0f, contract.computeStarlightDeltaSeconds(33L, guard), 1e-6f)
        assertEquals(0.0f, contract.computeStarlightDeltaSeconds(-5L, ultra), 1e-6f)
        assertEquals(
            contract.MAX_STARLIGHT_STEP_MS / 1000f,
            contract.computeStarlightDeltaSeconds(5000L, ultra),
            1e-6f,
        )

        // 陀螺仪软件节流判定
        assertFalse(contract.shouldAcceptGyroSample(15L, ultra))
        assertTrue(contract.shouldAcceptGyroSample(16L, ultra))
        assertFalse(contract.shouldAcceptGyroSample(16L, balanced))
        assertTrue(contract.shouldAcceptGyroSample(33L, balanced))
        assertFalse(contract.shouldAcceptGyroSample(10_000L, guard))
        assertFalse(contract.shouldAcceptGyroSample(-1L, ultra))
    }

    @Test
    fun staticSourceAuditVerifiesThermalWiringAndRedLines() {
        val mainActivitySrc = File("src/main/java/com/lifecamera/app/MainActivity.kt").readText()
        val observerSrc = File("src/main/java/com/lifecamera/app/ui/perf/SystemThermalObserver.kt").readText()
        val contractSrc = File("src/main/java/com/lifecamera/app/ui/perf/ThermalAndBatteryCraftContract.kt").readText()
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        val tactileSrc = File("src/main/java/com/lifecamera/app/audio/TactileEngine.kt").readText()
        val cameraPrefSrc = File("src/main/java/com/lifecamera/app/data/CameraPreferenceContract.kt").readText()

        // 1. MainActivity 生命周期挂载与预算分发审计
        assertTrue(
            "MainActivity 必须实例化并接入 SystemThermalObserver",
            mainActivitySrc.contains("SystemThermalObserver(context)"),
        )
        assertTrue(
            "MainActivity 必须在 ON_START 启动热状态监听并在 ON_STOP 释放监听",
            mainActivitySrc.contains("Lifecycle.Event.ON_START") &&
                mainActivitySrc.contains("thermalObserver.start()") &&
                mainActivitySrc.contains("Lifecycle.Event.ON_STOP") &&
                mainActivitySrc.contains("thermalObserver.stop()"),
        )
        assertTrue(
            "MainActivity 必须在 ON_DESTROY 与 onDispose 幂等销毁热状态观察器",
            mainActivitySrc.contains("thermalObserver.dispose()"),
        )
        assertTrue(
            "MainActivity 必须将热预算透传给 rememberGyroTilt 与画廊/详情页",
            mainActivitySrc.contains("enabled = craftRenderBudget.enableGyroParallax") &&
                mainActivitySrc.contains("minSampleIntervalMs = craftRenderBudget.gyroMinIntervalMs") &&
                mainActivitySrc.contains("craftRenderBudget = craftRenderBudget"),
        )

        // 2. SystemThermalObserver 零泄漏与系统 API 审计
        assertTrue(
            "SystemThermalObserver 必须使用 PowerManager.addThermalStatusListener 与 isPowerSaveMode",
            observerSrc.contains("addThermalStatusListener") &&
                observerSrc.contains("removeThermalStatusListener") &&
                observerSrc.contains("isPowerSaveMode") &&
                observerSrc.contains("StateFlow<CraftRenderBudget>"),
        )
        assertTrue(
            "SystemThermalObserver 必须遵循 StructuredConcurrencyContract 的幂等释放守卫",
            observerSrc.contains("ResourceLifecycleController") &&
                observerSrc.contains("IdempotentResourceGuard"),
        )

        // 3. 星空顶、氛围光与陀螺仪接入审计
        assertTrue(
            "MuseumGalleryScreen 必须接入 ThermalAndBatteryCraftContract.shouldThrottleStarlightFrame",
            gallerySrc.contains("ThermalAndBatteryCraftContract.shouldThrottleStarlightFrame") &&
                gallerySrc.contains("craftRenderBudget.enableAmbientAuraMotion"),
        )
        assertTrue(
            "MuseumExhibitDetailScreen 必须接入 ThermalAndBatteryCraftContract.shouldThrottleStarlightFrame",
            detailSrc.contains("ThermalAndBatteryCraftContract.shouldThrottleStarlightFrame"),
        )
        assertTrue(
            "TactileEngine.rememberGyroTilt 必须接入 ThermalAndBatteryCraftContract.shouldAcceptGyroSample",
            tactileSrc.contains("ThermalAndBatteryCraftContract.shouldAcceptGyroSample"),
        )

        // 4. 零 fadeIn/fadeOut/Crossfade 红线审计
        val auditedFiles = listOf(
            "ThermalAndBatteryCraftContract.kt" to contractSrc,
            "SystemThermalObserver.kt" to observerSrc,
            "MainActivity.kt" to mainActivitySrc,
            "MuseumGalleryScreen.kt" to gallerySrc,
            "MuseumExhibitDetailScreen.kt" to detailSrc,
        )
        for ((name, src) in auditedFiles) {
            assertFalse(
                "$name 严禁引入 fadeIn / fadeOut / Crossfade",
                src.contains("fadeIn(") || src.contains("fadeOut(") || src.contains("Crossfade("),
            )
        }

        // 5. 零设置页开关侵入审计（完全静默感知，不向偏好设置注入任何热管理开关）
        assertFalse(
            "CameraPreferenceContract 绝不可新增任何热管理或省电模式手动开关",
            cameraPrefSrc.contains("thermal", ignoreCase = true) ||
                cameraPrefSrc.contains("powerSave", ignoreCase = true),
        )
    }
}
