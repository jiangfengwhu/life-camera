package com.lifecamera.app.ui.camera

import com.lifecamera.app.ui.perf.CraftRenderTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 光学镜间快门微暗瞬闪、取景微压缩与异常自愈契约（[CameraShutterCeremonyContract]）单元测试，
 * 覆盖默认/Pico/Pro 镜间快门瞬暗曲线边界与单调性、零白屏闪光守卫、`0.988×` 取景微压缩弹性、
 * `8000ms` 异常超时自愈、`THERMAL_GUARD` 热降级与双摄两段式拍录节奏、`NaN`/`Infinity` 防御及全仓静态红线审计。
 */
class CameraShutterCeremonyContractTest {

    @Test
    fun defaultLeafShutterCurve_hitsExactBoundariesAndIsStrictlyMonotonic() {
        val profile = CameraShutterCeremonyContract.DEFAULT_PROFILE
        assertEquals(130f, profile.totalDurationMs, 1e-4f)
        assertEquals(35f, profile.closeDurationMs, 1e-4f)
        assertEquals(0.78f, profile.peakBlackoutAlpha, 1e-4f)

        // 首尾边界严格为 0f（零像素残留）
        assertEquals(0f, CameraShutterCeremonyContract.computeLeafShutterBlackoutAlpha(0f, profile), 1e-5f)
        assertEquals(0f, CameraShutterCeremonyContract.computeLeafShutterBlackoutAlpha(130f, profile), 1e-5f)
        assertEquals(0f, CameraShutterCeremonyContract.computeLeafShutterBlackoutAlpha(180f, profile), 1e-5f)

        // 35ms 精确到达 0.78f 曜石黑峰值
        assertEquals(0.78f, CameraShutterCeremonyContract.computeLeafShutterBlackoutAlpha(35f, profile), 1e-4f)

        // 闭合段 0..35ms 严格单调递增
        var prev = 0f
        for (t in 1..35) {
            val alpha = CameraShutterCeremonyContract.computeLeafShutterBlackoutAlpha(t.toFloat(), profile)
            assertTrue("闭合段 t=${t}ms 必须严格递增: prev=$prev, cur=$alpha", alpha > prev)
            assertTrue("闭合段不得超过峰值 0.78f", alpha <= 0.78f + 1e-5f)
            prev = alpha
        }

        // 张开段 35..130ms 严格单调递减归 0f
        prev = CameraShutterCeremonyContract.computeLeafShutterBlackoutAlpha(35f, profile)
        for (t in 36..130) {
            val alpha = CameraShutterCeremonyContract.computeLeafShutterBlackoutAlpha(t.toFloat(), profile)
            assertTrue("张开段 t=${t}ms 必须严格递减: prev=$prev, cur=$alpha", alpha < prev)
            assertTrue("张开段不得为负", alpha >= 0f)
            prev = alpha
        }
        assertEquals(0f, prev, 1e-5f)
    }

    @Test
    fun picoAndProProfiles_distinguishDurationAndPeakAlphaCleanly() {
        val pico = CameraShutterCeremonyContract.resolveProfile(isProMode = false)
        val pro = CameraShutterCeremonyContract.resolveProfile(isProMode = true)

        assertEquals(110f, pico.totalDurationMs, 1e-4f)
        assertEquals(0.68f, pico.peakBlackoutAlpha, 1e-4f)
        assertEquals(135f, pro.totalDurationMs, 1e-4f)
        assertEquals(0.82f, pro.peakBlackoutAlpha, 1e-4f)

        // Pico 轻巧干脆：30ms 达峰 0.68f，110ms 彻底归零
        assertEquals(
            0.68f,
            CameraShutterCeremonyContract.computeLeafShutterBlackoutAlpha(pico.closeDurationMs, isProMode = false),
            1e-4f,
        )
        assertEquals(
            0f,
            CameraShutterCeremonyContract.computeLeafShutterBlackoutAlpha(110f, isProMode = false),
            1e-5f,
        )

        // Pro 沉稳精密：36ms 达峰 0.82f，110ms 仍在余韵回弹，135ms 彻底归零
        assertEquals(
            0.82f,
            CameraShutterCeremonyContract.computeLeafShutterBlackoutAlpha(pro.closeDurationMs, isProMode = true),
            1e-4f,
        )
        assertTrue(
            "Pro 110ms 处应仍保留微弱丝滑余韵",
            CameraShutterCeremonyContract.computeLeafShutterBlackoutAlpha(110f, isProMode = true) > 0.01f,
        )
        assertEquals(
            0f,
            CameraShutterCeremonyContract.computeLeafShutterBlackoutAlpha(135f, isProMode = true),
            1e-5f,
        )
    }

    @Test
    fun zeroWhiteScreenFlashGuard_enforcesDeepObsidianBlackoutOnly() {
        assertFalse(
            "严禁启用廉价纯白屏闪光",
            CameraShutterCeremonyContract.ALLOW_WHITE_SCREEN_FLASH,
        )
        val hex = CameraShutterCeremonyContract.OBSIDIAN_BLACKOUT_COLOR_HEX
        val r = (hex shr 16) and 0xFF
        val g = (hex shr 8) and 0xFF
        val b = hex and 0xFF
        assertTrue("曜石黑快门帘 RGB 通道均必须极暗 (<= 0x10)", r <= 0x10 && g <= 0x10 && b <= 0x10)
    }

    @Test
    fun viewfinderCompressionScale_dipsTo0988AndReboundsSmoothlyToOne() {
        val pro = CameraShutterCeremonyContract.PRO_PROFILE
        val pico = CameraShutterCeremonyContract.PICO_PROFILE

        assertEquals(1f, CameraShutterCeremonyContract.computeViewfinderCompressionScale(0f, pro), 1e-5f)
        assertEquals(
            0.988f,
            CameraShutterCeremonyContract.computeViewfinderCompressionScale(pro.closeDurationMs, pro),
            1e-4f,
        )
        assertEquals(1f, CameraShutterCeremonyContract.computeViewfinderCompressionScale(135f, pro), 1e-5f)

        assertEquals(
            0.990f,
            CameraShutterCeremonyContract.computeViewfinderCompressionScale(pico.closeDurationMs, pico),
            1e-4f,
        )
        assertEquals(1f, CameraShutterCeremonyContract.computeViewfinderCompressionScale(110f, pico), 1e-5f)

        // 闭合段单调下压，张开段单调回升，全程不越界 [0.988f, 1.0f]
        var prev = 1f
        for (t in 1..pro.closeDurationMs.toInt()) {
            val s = CameraShutterCeremonyContract.computeViewfinderCompressionScale(t.toFloat(), pro)
            assertTrue("闭合段压缩应单调下降: t=$t, prev=$prev, cur=$s", s < prev)
            assertTrue("微压缩不得低于 0.988f", s >= 0.988f - 1e-5f)
            prev = s
        }
        for (t in (pro.closeDurationMs.toInt() + 1)..pro.totalDurationMs.toInt()) {
            val s = CameraShutterCeremonyContract.computeViewfinderCompressionScale(t.toFloat(), pro)
            assertTrue("张开段回弹应单调回升: t=$t, prev=$prev, cur=$s", s > prev)
            assertTrue("回弹不得过冲超过 1.0f", s <= 1.0f + 1e-5f)
            prev = s
        }
        assertEquals(1f, prev, 1e-5f)
    }

    @Test
    fun stateMachine_enforcesReentrancyGuardAnd8000msTimeoutSelfHealing() {
        assertEquals(8_000L, CameraShutterCeremonyContract.SELF_HEAL_TIMEOUT_MS)

        // 1. 正常触发 Pro 快门
        val triggered = CameraShutterCeremonyContract.reduceShutterCeremony(
            ShutterCeremonyState.IDLE,
            ShutterCeremonyEvent.TriggerShutter(nowMs = 1_000L, isProMode = true),
        )
        assertEquals(ShutterCeremonyPhase.LEAF_SHUTTER_ACTIVE, triggered.phase)
        assertFalse("拍照期间严禁重入", triggered.canAcceptNewShutter)
        assertEquals(1L, triggered.generation)

        // 2. 高频连点重入拦截
        val duplicate = CameraShutterCeremonyContract.reduceShutterCeremony(
            triggered,
            ShutterCeremonyEvent.TriggerShutter(nowMs = 1_040L, isProMode = true),
        )
        assertEquals("活跃期间重入触发必须被忽略", triggered.generation, duplicate.generation)
        assertEquals(ShutterCeremonyPhase.LEAF_SHUTTER_ACTIVE, duplicate.phase)

        // 3. 36ms 处达到峰值曜石黑暗度与 0.988× 微压缩
        val atPeak = CameraShutterCeremonyContract.reduceShutterCeremony(
            triggered,
            ShutterCeremonyEvent.Tick(nowMs = 1_036L),
        )
        assertEquals(0.82f, atPeak.blackoutAlpha, 1e-4f)
        assertEquals(0.988f, atPeak.viewfinderScale, 1e-4f)

        // 4. 160ms 处瞬暗播完进入等待落盘态，黑幕彻底归零但仍锁定防重入
        val awaiting = CameraShutterCeremonyContract.reduceShutterCeremony(
            atPeak,
            ShutterCeremonyEvent.Tick(nowMs = 1_160L),
        )
        assertEquals(ShutterCeremonyPhase.AWAITING_PERSIST, awaiting.phase)
        assertEquals(0f, awaiting.blackoutAlpha, 1e-5f)
        assertEquals(1f, awaiting.viewfinderScale, 1e-5f)
        assertFalse(awaiting.canAcceptNewShutter)

        // 5. 7999ms 尚未超时，仍维持锁定
        val beforeTimeout = CameraShutterCeremonyContract.reduceShutterCeremony(
            awaiting,
            ShutterCeremonyEvent.Tick(nowMs = 8_999L),
        )
        assertEquals(ShutterCeremonyPhase.AWAITING_PERSIST, beforeTimeout.phase)
        assertFalse(beforeTimeout.selfHealedByTimeout)

        // 6. 8000ms 触发异常超时自愈：100% 复位至 IDLE、黑幕 0f、缩放 1f、重新允许快门触发
        val selfHealed = CameraShutterCeremonyContract.reduceShutterCeremony(
            beforeTimeout,
            ShutterCeremonyEvent.Tick(nowMs = 9_000L),
        )
        assertEquals(ShutterCeremonyPhase.IDLE, selfHealed.phase)
        assertEquals(0f, selfHealed.blackoutAlpha, 1e-5f)
        assertEquals(1f, selfHealed.viewfinderScale, 1e-5f)
        assertTrue(selfHealed.canAcceptNewShutter)
        assertTrue(selfHealed.selfHealedByTimeout)
        assertFalse(selfHealed.canDismissCameraForDevelop)

        // 7. 若在卡死态直接再次按快门且已超 8000ms，也必须自动自愈并接收新触发
        val recoveredByTap = CameraShutterCeremonyContract.reduceShutterCeremony(
            atPeak,
            ShutterCeremonyEvent.TriggerShutter(nowMs = 9_500L, isProMode = false),
        )
        assertEquals(ShutterCeremonyPhase.LEAF_SHUTTER_ACTIVE, recoveredByTap.phase)
        assertEquals(2L, recoveredByTap.generation)

        // 8. 拍照失败或取消立即归零复原
        val cancelled = CameraShutterCeremonyContract.reduceShutterCeremony(
            recoveredByTap,
            ShutterCeremonyEvent.CaptureFailedOrCancelled(nowMs = 9_520L),
        )
        assertEquals(ShutterCeremonyPhase.IDLE, cancelled.phase)
        assertEquals(0f, cancelled.blackoutAlpha, 1e-5f)
        assertEquals(1f, cancelled.viewfinderScale, 1e-5f)
        assertTrue(cancelled.canAcceptNewShutter)
    }

    @Test
    fun thermalGuardAndDualStageCapture_respectThrottleAndPreventPrematureDismiss() {
        // 1. THERMAL_GUARD 热降级档位仍保持有效单调曲线且峰值/时长收敛
        val ultraPeak = CameraShutterCeremonyContract.computeLeafShutterBlackoutAlpha(
            elapsedMs = CameraShutterCeremonyContract.PRO_CLOSE_DURATION_MS,
            isProMode = true,
            renderTier = CraftRenderTier.ULTRA,
        )
        val thermalCloseMs = CameraShutterCeremonyContract.PRO_PROFILE
            .effectiveCloseDurationMs(CraftRenderTier.THERMAL_GUARD)
        val thermalPeak = CameraShutterCeremonyContract.computeLeafShutterBlackoutAlpha(
            elapsedMs = thermalCloseMs,
            isProMode = true,
            renderTier = CraftRenderTier.THERMAL_GUARD,
        )
        assertTrue("THERMAL_GUARD 下峰值暗度应收敛且保持可见确认", thermalPeak in 0.45f..ultraPeak)
        val thermalTotalMs = CameraShutterCeremonyContract.PRO_PROFILE
            .effectiveTotalDurationMs(CraftRenderTier.THERMAL_GUARD)
        assertEquals(
            0f,
            CameraShutterCeremonyContract.computeLeafShutterBlackoutAlpha(
                elapsedMs = thermalTotalMs,
                isProMode = true,
                renderTier = CraftRenderTier.THERMAL_GUARD,
            ),
            1e-5f,
        )

        // 2. 双摄两段式拍录：第二帧未完成前严禁提前收起相机
        var state = CameraShutterCeremonyContract.reduceShutterCeremony(
            ShutterCeremonyState.IDLE,
            ShutterCeremonyEvent.TriggerShutter(
                nowMs = 2_000L,
                isProMode = true,
                isDualStageCapture = true,
                renderTier = CraftRenderTier.BALANCED,
            ),
        )
        state = CameraShutterCeremonyContract.reduceShutterCeremony(
            state,
            ShutterCeremonyEvent.DualStageFirstFrameCaptured(nowMs = 2_120L),
        )
        assertEquals(ShutterCeremonyPhase.DUAL_STAGE_SECOND_FRAME, state.phase)
        assertFalse(state.canDismissCameraForDevelop)

        // 即使过早收到 CapturePersisted，只要第二帧未完成就绝不放行收起
        val premature = CameraShutterCeremonyContract.reduceShutterCeremony(
            state,
            ShutterCeremonyEvent.CapturePersisted(nowMs = 2_180L),
        )
        assertEquals(ShutterCeremonyPhase.DUAL_STAGE_SECOND_FRAME, premature.phase)
        assertFalse("双摄第二帧未完成前严禁过早收起", premature.canDismissCameraForDevelop)

        // 第二帧完成后再落盘，干净复位并放行进入暗房显影
        val afterSecond = CameraShutterCeremonyContract.reduceShutterCeremony(
            premature,
            ShutterCeremonyEvent.DualStageSecondFrameCaptured(nowMs = 2_520L),
        )
        assertEquals(ShutterCeremonyPhase.AWAITING_PERSIST, afterSecond.phase)
        assertTrue(afterSecond.dualStageSecondFrameCompleted)

        val finished = CameraShutterCeremonyContract.reduceShutterCeremony(
            afterSecond,
            ShutterCeremonyEvent.CapturePersisted(nowMs = 2_650L),
        )
        assertEquals(ShutterCeremonyPhase.IDLE, finished.phase)
        assertTrue(finished.canAcceptNewShutter)
        assertTrue(finished.canDismissCameraForDevelop)
    }

    @Test
    fun contract_defendsNegativeNaNAndInfinityElapsedValues() {
        val badInputs = listOf(
            Float.NaN,
            Float.POSITIVE_INFINITY,
            Float.NEGATIVE_INFINITY,
            -0.01f,
            -500f,
        )
        for (bad in badInputs) {
            assertEquals(
                "非法耗时 $bad 必须返回 0f 黑幕",
                0f,
                CameraShutterCeremonyContract.computeLeafShutterBlackoutAlpha(bad, isProMode = true),
                1e-5f,
            )
            assertEquals(
                "非法耗时 $bad 必须返回 0f 黑幕（Pico）",
                0f,
                CameraShutterCeremonyContract.computeLeafShutterBlackoutAlpha(bad, isProMode = false),
                1e-5f,
            )
            assertEquals(
                "非法耗时 $bad 必须返回 1.0f 无畸变缩放",
                1f,
                CameraShutterCeremonyContract.computeViewfinderCompressionScale(bad, isProMode = true),
                1e-5f,
            )
        }
    }

    @Test
    fun globalRedlineAudit_andShutterCeremonyWiringVerification() {
        val projectRoot = locateProjectRoot()
        val mainSrcDir = File(projectRoot, "app/src/main/java")
        assertTrue("主源码目录应存在", mainSrcDir.exists() && mainSrcDir.isDirectory)

        val allKotlinFiles = mainSrcDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
        assertTrue("应扫描到全部主源码 Kotlin 文件", allKotlinFiles.size >= 40)

        val forbiddenFadeTokens = listOf("fadeIn(", "fadeOut(", "Crossfade(")
        val forbiddenSettingsTokens = listOf("SettingsScreen", "CameraSettingsSheet", "openCameraSettings(")
        val forbiddenFirstTimeTokens = listOf("第一次", "初次", "首次")

        for (file in allKotlinFiles) {
            val relPath = file.relativeTo(projectRoot).path
            val src = file.readText()

            for (token in forbiddenFadeTokens) {
                assertFalse("$relPath 严禁出现禁用淡入淡出原语 $token", src.contains(token))
            }
            for (token in forbiddenSettingsTokens) {
                assertFalse("$relPath 严禁出现设置页入口 $token", src.contains(token))
            }
            assertFalse("$relPath 严禁出现百分制分母 /100", src.contains("/100"))

            if (!relPath.endsWith("PhotoRatingEngine.kt")) {
                for (literal in extractKotlinStringLiterals(src)) {
                    for (word in forbiddenFirstTimeTokens) {
                        assertFalse(
                            "$relPath 字符串字面量严禁包含禁用词「$word」: $literal",
                            literal.contains(word),
                        )
                    }
                }
            }
        }

        // Pico 蓝宝石取景框零文字红线校验
        val picoSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/camera/PicoCamPortableOverlay.kt").readText()
        val sapphireFnStart = picoSrc.indexOf("internal fun PicoSapphireViewfinderOverlay(")
        assertTrue("应存在 PicoSapphireViewfinderOverlay", sapphireFnStart >= 0)
        assertFalse(
            "PicoSapphireViewfinderOverlay 严禁渲染任何 Text(",
            picoSrc.substring(sapphireFnStart).contains("Text("),
        )
        assertTrue(
            "Pico 快门脉冲必须接入 CameraShutterCeremonyContract",
            picoSrc.contains("CameraShutterCeremonyContract.PICO_PROFILE"),
        )

        // Pro 镜间快门覆层 drawWithCache 零分配与零文字校验
        val cameraScreenSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/camera/NotBoringCameraScreen.kt").readText()
        val blackoutFnStart = cameraScreenSrc.indexOf("internal fun LeafShutterBlackoutOverlay(")
        val blackoutFnEnd = cameraScreenSrc.indexOf("internal object OpticalFocusReticleContract", startIndex = blackoutFnStart.coerceAtLeast(0))
        assertTrue("NotBoringCameraScreen 必须实现 LeafShutterBlackoutOverlay", blackoutFnStart >= 0 && blackoutFnEnd > blackoutFnStart)
        val blackoutFnBody = cameraScreenSrc.substring(blackoutFnStart, blackoutFnEnd)
        assertTrue("LeafShutterBlackoutOverlay 必须使用 drawWithCache 零每帧分配绘制", blackoutFnBody.contains("drawWithCache"))
        assertFalse("LeafShutterBlackoutOverlay 严禁渲染任何 Text(", blackoutFnBody.contains("Text("))

        // DualFormCameraHost 全链路接线、零白屏闪光与既有契约零冲突校验
        val hostSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        assertFalse("DualFormCameraHost 严禁保留旧白屏闪光色值 0xFFFFF6E8", hostSrc.contains("0xFFFFF6E8"))
        assertTrue("DualFormCameraHost 必须挂载 LeafShutterBlackoutOverlay", hostSrc.contains("LeafShutterBlackoutOverlay("))
        assertTrue("DualFormCameraHost 必须接入 reduceShutterCeremony 状态机", hostSrc.contains("reduceShutterCeremony("))
        assertTrue("DualFormCameraHost 必须保留 Pro 隐形水平仪", hostSrc.contains("ProHorizonLevelOverlay("))
        assertTrue("DualFormCameraHost 必须保留 Pro 长按 AE/AF 锁定", hostSrc.contains("onLongPress ="))
    }

    private fun locateProjectRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return if (File(cwd, "app/src/main/java").exists()) cwd else cwd.parentFile ?: cwd
    }

    private fun extractKotlinStringLiterals(src: String): List<String> {
        val results = mutableListOf<String>()
        var i = 0
        val n = src.length
        while (i < n) {
            val c = src[i]
            if (c == '/' && i + 1 < n && src[i + 1] == '/') {
                i += 2
                while (i < n && src[i] != '\n') i++
                continue
            }
            if (c == '/' && i + 1 < n && src[i + 1] == '*') {
                i += 2
                while (i + 1 < n && !(src[i] == '*' && src[i + 1] == '/')) i++
                i += 2
                continue
            }
            if (c == '"' && i + 2 < n && src[i + 1] == '"' && src[i + 2] == '"') {
                val start = i
                i += 3
                val endIdx = src.indexOf("\"\"\"", startIndex = i)
                if (endIdx < 0) {
                    results.add(src.substring(start))
                    break
                }
                results.add(src.substring(start, endIdx + 3))
                i = endIdx + 3
                continue
            }
            if (c == '"') {
                val start = i
                i++
                while (i < n) {
                    if (src[i] == '\\' && i + 1 < n) {
                        i += 2
                        continue
                    }
                    if (src[i] == '"') {
                        i++
                        break
                    }
                    i++
                }
                results.add(src.substring(start, i))
                continue
            }
            i++
        }
        return results
    }
}
