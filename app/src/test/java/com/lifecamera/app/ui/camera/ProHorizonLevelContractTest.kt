package com.lifecamera.app.ui.camera

import com.lifecamera.app.ui.perf.CraftRenderTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pro 形态隐形重力水平仪与水平合焦棘轮触觉契约（[ProHorizonLevelContract]）单元测试，
 * 覆盖竖拍/横拍四向倾斜角计算、帧率无关低通滤波、平放静默守卫、`±1.2° / ±2.0°` 滞回防抖、
 * `450ms` 触觉冷却、`NaN`/`Infinity` 防御、`THERMAL_GUARD` 静默降载及全仓静态红线审计。
 */
class ProHorizonLevelContractTest {

    @Test
    fun computeFilteredRollDegrees_supportsAllFourCardinalOrientationsAccurately() {
        val g = 9.81f
        val deg6 = (6.0 * PI / 180.0)

        // 1. 竖拍直立（0°）顺时针微倾 6° -> rollOffsetDeg ≈ -6°
        val portraitTilt = ProHorizonLevelContract.computeFilteredRollDegrees(
            ax = -(g * sin(deg6)).toFloat(),
            ay = (g * cos(deg6)).toFloat(),
            az = 0f,
        )
        assertFalse("竖拍持机不应判定为平放", portraitTilt.isFlat)
        assertEquals(0, portraitTilt.cardinalOrientationDeg)
        assertEquals(-6.0f, portraitTilt.rollOffsetDeg, 0.05f)

        // 2. 横拍左倾（90°）顺时针微倾 6° -> rollOffsetDeg ≈ -6°
        val landscapeLeftTilt = ProHorizonLevelContract.computeFilteredRollDegrees(
            ax = (g * cos(deg6)).toFloat(),
            ay = (g * sin(deg6)).toFloat(),
            az = 0f,
        )
        assertFalse("横拍左倾持机不应判定为平放", landscapeLeftTilt.isFlat)
        assertEquals(90, landscapeLeftTilt.cardinalOrientationDeg)
        assertEquals(-6.0f, landscapeLeftTilt.rollOffsetDeg, 0.05f)

        // 3. 横拍右倾（270°）逆时针微倾 6° -> rollOffsetDeg ≈ +6°
        val landscapeRightTilt = ProHorizonLevelContract.computeFilteredRollDegrees(
            ax = -(g * cos(deg6)).toFloat(),
            ay = (g * sin(deg6)).toFloat(),
            az = 0f,
        )
        assertFalse("横拍右倾持机不应判定为平放", landscapeRightTilt.isFlat)
        assertEquals(270, landscapeRightTilt.cardinalOrientationDeg)
        assertEquals(6.0f, landscapeRightTilt.rollOffsetDeg, 0.05f)

        // 4. 倒置竖拍（180°）完全水平 -> rollOffsetDeg ≈ 0°
        val upsideDownLevel = ProHorizonLevelContract.computeFilteredRollDegrees(
            ax = 0f,
            ay = -g,
            az = 0f,
        )
        assertFalse(upsideDownLevel.isFlat)
        assertEquals(180, upsideDownLevel.cardinalOrientationDeg)
        assertEquals(0f, upsideDownLevel.rollOffsetDeg, 0.01f)
    }

    @Test
    fun computeFilteredRollDegrees_isFrameRateIndependentAcross60HzAnd120Hz() {
        val g = 9.81f
        val targetRad = 10.0 * PI / 180.0
        val ax = (g * sin(targetRad)).toFloat()
        val ay = (g * cos(targetRad)).toFloat()

        // 60Hz 运行 4 帧（总耗时 66.68ms）
        var deg60 = 0f
        repeat(4) {
            deg60 = ProHorizonLevelContract.computeFilteredRollDegrees(
                ax = ax,
                ay = ay,
                az = 0f,
                previousFilteredDeg = deg60,
                dtMs = 16.67f,
            ).rollOffsetDeg
        }

        // 120Hz 运行 8 帧（总耗时 66.68ms）
        var deg120 = 0f
        repeat(8) {
            deg120 = ProHorizonLevelContract.computeFilteredRollDegrees(
                ax = ax,
                ay = ay,
                az = 0f,
                previousFilteredDeg = deg120,
                dtMs = 8.335f,
            ).rollOffsetDeg
        }

        assertEquals("60Hz 与 120Hz 经过相同总时长后低通滤波收敛值必须一致", deg60, deg120, 0.02f)
        assertTrue("低通滤波应平滑向目标角收敛但不过冲", deg60 in 4.0f..9.9f)
    }

    @Test
    fun flatGuard_silencesHorizonLevelWhenFaceUpOrFaceDown() {
        // 朝上平放桌面（az = +9.81）
        val faceUp = ProHorizonLevelContract.computeFilteredRollDegrees(ax = 0.2f, ay = 0.3f, az = 9.81f)
        assertTrue("朝上平放桌面必须触发静默守卫", faceUp.isFlat)
        assertEquals(0f, faceUp.rollOffsetDeg, 1e-5f)

        val faceUpState = ProHorizonLevelContract.evaluateHorizonLevelState(faceUp, nowMs = 1000L)
        assertFalse(faceUpState.isVisible)
        assertEquals(0f, faceUpState.alpha, 1e-5f)
        assertFalse(faceUpState.isAligned)
        assertFalse(faceUpState.shouldTriggerLevelHaptic)

        // 朝下平放桌面（az = -9.81）
        val faceDown = ProHorizonLevelContract.computeFilteredRollDegrees(ax = -0.1f, ay = 0.1f, az = -9.81f)
        assertTrue("朝下平放桌面必须触发静默守卫", faceDown.isFlat)

        // 归一化 g 单位临界校验（|az| = 0.90g > 0.88g 静默；|az| = 0.80g <= 0.88g 正常激活）
        val nearFlat = ProHorizonLevelContract.computeFilteredRollDegrees(ax = 0f, ay = 0.435f, az = 0.90f)
        assertTrue("|az| > 0.88g 应静默", nearFlat.isFlat)

        val tiltedActive = ProHorizonLevelContract.computeFilteredRollDegrees(ax = 0f, ay = 0.60f, az = 0.80f)
        assertFalse("|az| <= 0.88g 应保持激活", tiltedActive.isFlat)
    }

    @Test
    fun evaluateHorizonLevelState_invisibleBeyond14DegAndSmoothlyRevealsInside14Deg() {
        val beyond = ProHorizonLevelContract.evaluateHorizonLevelState(
            sample = FilteredRollSample(rollOffsetDeg = 14.5f, isFlat = false),
            nowMs = 1000L,
        )
        assertFalse("超过 ±14° 必须完全隐身", beyond.isVisible)
        assertEquals(0f, beyond.alpha, 1e-5f)
        assertFalse(beyond.isAligned)
        assertFalse(beyond.shouldTriggerLevelHaptic)

        val edge12 = ProHorizonLevelContract.evaluateHorizonLevelState(
            sample = FilteredRollSample(rollOffsetDeg = -12.0f, isFlat = false),
            nowMs = 1020L,
        )
        assertTrue("进入 ±14° 后应平滑显现", edge12.isVisible)
        assertTrue("12° 处于渐变过渡带内", edge12.alpha in 0.45f..0.55f)
        assertFalse(edge12.isAligned)

        val clear6 = ProHorizonLevelContract.evaluateHorizonLevelState(
            sample = FilteredRollSample(rollOffsetDeg = 6.0f, isFlat = false),
            nowMs = 1040L,
        )
        assertTrue(clear6.isVisible)
        assertEquals(1f, clear6.alpha, 1e-5f)
        assertFalse(clear6.isAligned)
    }

    @Test
    fun evaluateHorizonLevelState_enforcesHysteresisBandAnd450msHapticCooldown() {
        // 1. 从 5° 倾斜进入，未对齐无触觉
        val s1 = ProHorizonLevelContract.evaluateHorizonLevelState(
            sample = FilteredRollSample(rollOffsetDeg = 5.0f, isFlat = false),
            previousState = ProHorizonLevelContract.HIDDEN_STATE,
            nowMs = 1000L,
        )
        assertTrue(s1.isVisible)
        assertFalse(s1.isAligned)
        assertFalse(s1.shouldTriggerLevelHaptic)

        // 2. 进入 1.5°（尚未触及 ±1.2° 进入线），保持未对齐
        val s2 = ProHorizonLevelContract.evaluateHorizonLevelState(
            sample = FilteredRollSample(rollOffsetDeg = 1.5f, isFlat = false),
            previousState = s1,
            nowMs = 1050L,
        )
        assertFalse("1.5° 未进入 ±1.2° 不得提前锁死", s2.isAligned)
        assertFalse(s2.shouldTriggerLevelHaptic)

        // 3. 进入 1.1°（<= 1.2°），锁死水平对齐态并单次触发轻触觉
        val s3 = ProHorizonLevelContract.evaluateHorizonLevelState(
            sample = FilteredRollSample(rollOffsetDeg = 1.1f, isFlat = false),
            previousState = s2,
            nowMs = 1100L,
        )
        assertTrue("进入 ±1.2° 必须锁死水平对齐态", s3.isAligned)
        assertEquals(1f, s3.alignmentBlend, 1e-5f)
        assertTrue("进入水平对齐态上升沿必须触发单次微触觉", s3.shouldTriggerLevelHaptic)

        // 4. 在 1.8°（介于 1.2° 与 2.0° 滞回带宽内）抖动，必须维持对齐态且零重复震动
        val s4 = ProHorizonLevelContract.evaluateHorizonLevelState(
            sample = FilteredRollSample(rollOffsetDeg = 1.8f, isFlat = false),
            previousState = s3,
            nowMs = 1200L,
        )
        assertTrue("滞回带宽内（<= 2.0°）必须保持锁死杜绝闪烁", s4.isAligned)
        assertFalse("驻留对齐态严禁重复触发触觉", s4.shouldTriggerLevelHaptic)

        // 5. 离开至 2.2°（> 2.0°），干净退出对齐态
        val s5 = ProHorizonLevelContract.evaluateHorizonLevelState(
            sample = FilteredRollSample(rollOffsetDeg = 2.2f, isFlat = false),
            previousState = s4,
            nowMs = 1300L,
        )
        assertFalse("超过 ±2.0° 必须退出对齐态", s5.isAligned)
        assertEquals(0f, s5.alignmentBlend, 1e-5f)
        assertFalse(s5.shouldTriggerLevelHaptic)

        // 6. 仅隔 250ms（< 450ms 冷却窗）再次进入 0.4°，视觉重新对齐但触觉被 450ms 冷却防抖拦截
        val s6 = ProHorizonLevelContract.evaluateHorizonLevelState(
            sample = FilteredRollSample(rollOffsetDeg = 0.4f, isFlat = false),
            previousState = s5,
            nowMs = 1350L,
        )
        assertTrue("视觉应立即恢复暖金对齐态", s6.isAligned)
        assertFalse("450ms 冷却窗内严禁重复触发触觉", s6.shouldTriggerLevelHaptic)

        // 7. 再次离开至 3.0°，并在超过 450ms 冷却窗后（1100 + 500 = 1600ms）重新进入 0.3°，正常恢复单次触发
        val s7 = ProHorizonLevelContract.evaluateHorizonLevelState(
            sample = FilteredRollSample(rollOffsetDeg = 3.0f, isFlat = false),
            previousState = s6,
            nowMs = 1500L,
        )
        assertFalse(s7.isAligned)

        val s8 = ProHorizonLevelContract.evaluateHorizonLevelState(
            sample = FilteredRollSample(rollOffsetDeg = 0.3f, isFlat = false),
            previousState = s7,
            nowMs = 1600L,
        )
        assertTrue(s8.isAligned)
        assertTrue("超过 450ms 冷却窗后再次对齐应恢复单次微触觉", s8.shouldTriggerLevelHaptic)
    }

    @Test
    fun contract_defendsNaNInfinityZeroVectorAndThermalGuardSilence() {
        val nanSample = ProHorizonLevelContract.computeFilteredRollDegrees(Float.NaN, 9.81f, 0f)
        assertTrue(nanSample.isFlat)
        assertEquals(0f, nanSample.rollOffsetDeg, 1e-5f)

        val infSample = ProHorizonLevelContract.computeFilteredRollDegrees(0f, Float.POSITIVE_INFINITY, 0f)
        assertTrue(infSample.isFlat)

        val zeroSample = ProHorizonLevelContract.computeFilteredRollDegrees(0f, 0f, 0f)
        assertTrue(zeroSample.isFlat)

        val badState = ProHorizonLevelContract.evaluateHorizonLevelState(
            sample = FilteredRollSample(rollOffsetDeg = Float.NaN, isFlat = false),
            nowMs = 2000L,
        )
        assertFalse(badState.isVisible)
        assertEquals(0f, badState.alpha, 1e-5f)
        assertFalse(badState.shouldTriggerLevelHaptic)

        // THERMAL_GUARD 热降级静默降载校验
        assertTrue(
            ProHorizonLevelContract.shouldEnableHorizonSensor(
                isProModeActive = true,
                isForeground = true,
                renderTier = CraftRenderTier.ULTRA,
            ),
        )
        assertTrue(
            ProHorizonLevelContract.shouldEnableHorizonSensor(
                isProModeActive = true,
                isForeground = true,
                renderTier = CraftRenderTier.BALANCED,
            ),
        )
        assertFalse(
            "THERMAL_GUARD 必须自动暂停传感器保持零功耗",
            ProHorizonLevelContract.shouldEnableHorizonSensor(
                isProModeActive = true,
                isForeground = true,
                renderTier = CraftRenderTier.THERMAL_GUARD,
            ),
        )
        assertFalse(
            "Pico 形态严禁启用水平仪传感器",
            ProHorizonLevelContract.shouldEnableHorizonSensor(
                isProModeActive = false,
                isForeground = true,
                renderTier = CraftRenderTier.ULTRA,
            ),
        )

        val thermalState = ProHorizonLevelContract.evaluateHorizonLevelState(
            sample = FilteredRollSample(rollOffsetDeg = 0.2f, isFlat = false),
            previousState = ProHorizonLevelContract.HIDDEN_STATE,
            nowMs = 3000L,
            renderTier = CraftRenderTier.THERMAL_GUARD,
        )
        assertFalse("THERMAL_GUARD 下水平仪必须静默隐藏", thermalState.isVisible)
        assertEquals(0f, thermalState.alpha, 1e-5f)
        assertFalse("THERMAL_GUARD 下严禁触发水平触觉", thermalState.shouldTriggerLevelHaptic)
    }

    @Test
    fun globalRedlineAudit_andProHorizonWiringVerification() {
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

        // Pico 蓝宝石取景框零文字、零水平线红线校验
        val picoSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/camera/PicoCamPortableOverlay.kt").readText()
        val sapphireFnStart = picoSrc.indexOf("internal fun PicoSapphireViewfinderOverlay(")
        assertTrue("应存在 PicoSapphireViewfinderOverlay", sapphireFnStart >= 0)
        assertFalse(
            "PicoSapphireViewfinderOverlay 严禁渲染任何 Text(",
            picoSrc.substring(sapphireFnStart).contains("Text("),
        )
        assertFalse(
            "Pico 取景覆层严禁接入水平仪",
            picoSrc.contains("ProHorizonLevelOverlay"),
        )

        // Pro 水平仪全链路接入、零文字渲染与既有第 57/60 轮契约保留校验
        val cameraScreenSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/camera/NotBoringCameraScreen.kt").readText()
        val horizonFnStart = cameraScreenSrc.indexOf("internal fun ProHorizonLevelOverlay(")
        val horizonFnEnd = cameraScreenSrc.indexOf("internal fun ProGridModeToggleButton(", startIndex = horizonFnStart.coerceAtLeast(0))
        assertTrue("NotBoringCameraScreen 必须实现 ProHorizonLevelOverlay", horizonFnStart >= 0 && horizonFnEnd > horizonFnStart)
        val horizonFnBody = cameraScreenSrc.substring(horizonFnStart, horizonFnEnd)
        assertTrue("ProHorizonLevelOverlay 必须使用 drawWithCache 零每帧分配绘制", horizonFnBody.contains("drawWithCache"))
        assertFalse("ProHorizonLevelOverlay 严禁渲染任何 Text(", horizonFnBody.contains("Text("))

        val tactileSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/audio/TactileEngine.kt").readText()
        assertTrue("TactileEngine 必须提供 rememberProHorizonLevelState", tactileSrc.contains("fun rememberProHorizonLevelState("))
        assertTrue("TactileEngine 必须接入 shouldEnableHorizonSensor 守卫 THERMAL_GUARD", tactileSrc.contains("shouldEnableHorizonSensor("))

        val hostSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        assertTrue("DualFormCameraHost 必须接入 rememberProHorizonLevelState", hostSrc.contains("rememberProHorizonLevelState("))
        assertTrue("DualFormCameraHost 必须挂载 ProHorizonLevelOverlay", hostSrc.contains("ProHorizonLevelOverlay("))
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
                    val ch = src[i]
                    if (ch == '\\') {
                        i += 2
                        continue
                    }
                    if (ch == '"') {
                        i++
                        break
                    }
                    i++
                }
                results.add(src.substring(start, i.coerceAtMost(n)))
                continue
            }
            i++
        }
        return results
    }
}
