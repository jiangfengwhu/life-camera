package com.lifecamera.app.ui.camera

import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.tactile.AudioEnvironmentSnapshot
import com.lifecamera.app.ui.tactile.SystemRingerMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * 第 60 轮（里程碑 6）Pro 光学游标刻度滚轮磁吸归零与机械快门触觉/声学耦合契约单测，
 * 并同步执行里程碑 6 全局静态红线回归审计。
 */
class ProOpticalDialAndHapticsContractTest {

    @Test
    fun evMagneticSnap_isContinuousMonotonicAndSnapsCleanlyAtZeroCenter() {
        val sampleCount = 800
        var prevSnapped = Float.NEGATIVE_INFINITY
        val step = (ProOpticalDialAndHapticsContract.EV_MAX - ProOpticalDialAndHapticsContract.EV_MIN) / sampleCount

        for (i in 0..sampleCount) {
            val raw = ProOpticalDialAndHapticsContract.EV_MIN + i * step
            val res = ProOpticalDialAndHapticsContract.computeEvMagneticSnap(raw)

            assertTrue("snappedValue 必须有限且位于合法范围: ${res.snappedValue}", res.snappedValue.isFinite())
            assertTrue(
                "snappedValue 不得越界: ${res.snappedValue}",
                res.snappedValue in ProOpticalDialAndHapticsContract.EV_MIN..ProOpticalDialAndHapticsContract.EV_MAX,
            )
            if (prevSnapped.isFinite()) {
                assertTrue(
                    "磁吸映射必须单调不减: prev=$prevSnapped, curr=${res.snappedValue}, raw=$raw",
                    res.snappedValue >= prevSnapped - 1e-5f,
                )
                // 相邻极细步进（0.005 EV）之间绝不允许出现阶跃跳变（连续性验证）
                val jump = abs(res.snappedValue - prevSnapped)
                assertTrue(
                    "磁吸死区与连续区衔接必须 C0 连续无跳变: jump=$jump at raw=$raw",
                    jump <= 0.025f,
                )
            }
            if (abs(raw) <= ProOpticalDialAndHapticsContract.EV_MAGNETIC_DEAD_ZONE - 1e-4f) {
                assertEquals(0f, res.snappedValue, 1e-5f)
                assertTrue("死区内必须标记 isSnappedToAnchor", res.isSnappedToAnchor)
                assertTrue("死区内必须标记 isZeroCenter", res.isZeroCenter)
                assertEquals(1f, res.resistanceFactor, 1e-5f)
            }
            prevSnapped = res.snappedValue
        }

        // 零点附近微阻力过渡带应将输出温和拉向 0.0 EV
        val inPullZone = ProOpticalDialAndHapticsContract.computeEvMagneticSnap(0.12f)
        assertFalse(inPullZone.isSnappedToAnchor)
        assertTrue("微阻力过渡带应温和向中心靠拢: ${inPullZone.snappedValue} < 0.12", inPullZone.snappedValue < 0.12f)
        assertTrue("微阻力系数位于 (0, 1)", inPullZone.resistanceFactor in 0.01f..0.99f)

        // 离开过渡带后严格回归 1:1 线性连续值
        val outsidePull = ProOpticalDialAndHapticsContract.computeEvMagneticSnap(1.25f)
        assertEquals(1.25f, outsidePull.snappedValue, 1e-5f)
        assertEquals(0f, outsidePull.resistanceFactor, 1e-5f)
    }

    @Test
    fun zoomAndManualFocusMagneticSnap_clampAnchorsToHardwareRangeAndRemainContinuous() {
        // 标准多摄范围 [0.5f, 5.0f]，1.0 / 2.0 / 3.0 三个默认锚点全部有效
        val snap1x = ProOpticalDialAndHapticsContract.computeZoomMagneticSnap(1.03f, minZoom = 0.5f, maxZoom = 5.0f)
        assertEquals(1.0f, snap1x.snappedValue, 1e-5f)
        assertTrue(snap1x.isSnappedToAnchor)
        assertTrue("1.0x 为主摄归零中心", snap1x.isZeroCenter)

        val snap2x = ProOpticalDialAndHapticsContract.computeZoomMagneticSnap(1.97f, minZoom = 0.5f, maxZoom = 5.0f)
        assertEquals(2.0f, snap2x.snappedValue, 1e-5f)
        assertTrue(snap2x.isSnappedToAnchor)
        assertFalse("2.0x 为非零点主锚点", snap2x.isZeroCenter)

        val snap3x = ProOpticalDialAndHapticsContract.computeZoomMagneticSnap(3.02f, minZoom = 0.5f, maxZoom = 5.0f)
        assertEquals(3.0f, snap3x.snappedValue, 1e-5f)
        assertTrue(snap3x.isSnappedToAnchor)

        // 单摄受限焦段 [1.0f, 2.2f]：3.0x 锚点自动过滤，绝不越界
        val restricted = ProOpticalDialAndHapticsContract.computeZoomMagneticSnap(3.5f, minZoom = 1.0f, maxZoom = 2.2f)
        assertEquals(2.2f, restricted.snappedValue, 1e-5f)

        // 连续扫描 [0.5f, 5.0f] 验证全局单调无阶跃跳变
        var prevZoom = 0f
        for (i in 0..450) {
            val raw = 0.5f + i * 0.01f
            val res = ProOpticalDialAndHapticsContract.computeZoomMagneticSnap(raw, minZoom = 0.5f, maxZoom = 5.0f)
            if (i > 0) {
                assertTrue("变焦磁吸映射必须单调不减", res.snappedValue >= prevZoom - 1e-5f)
                assertTrue("变焦磁吸映射不得出现跳变", abs(res.snappedValue - prevZoom) <= 0.04f)
            }
            prevZoom = res.snappedValue
        }

        // 手动对焦标尺 [0f, 1f] 在 0f / 0.5f / 1.0f 均支持精准磁吸
        val mfInf = ProOpticalDialAndHapticsContract.computeManualFocusMagneticSnap(0.99f)
        assertEquals(1.0f, mfInf.snappedValue, 1e-5f)
        assertTrue(mfInf.isZeroCenter)
    }

    @Test
    fun computeMagneticDialSnap_defendsNonFiniteAndDegenerateRanges() {
        val nanEv = ProOpticalDialAndHapticsContract.computeEvMagneticSnap(Float.NaN)
        assertEquals(0f, nanEv.snappedValue, 1e-5f)
        assertTrue(nanEv.isZeroCenter)

        val posInfEv = ProOpticalDialAndHapticsContract.computeEvMagneticSnap(Float.POSITIVE_INFINITY)
        assertEquals(0f, posInfEv.snappedValue, 1e-5f)

        val negInfEv = ProOpticalDialAndHapticsContract.computeEvMagneticSnap(Float.NEGATIVE_INFINITY)
        assertEquals(0f, negInfEv.snappedValue, 1e-5f)

        // 反转范围 min > max、零步进与非有限锚点防御
        val inverted = ProOpticalDialAndHapticsContract.computeMagneticDialSnap(
            rawValue = 0.5f,
            minValue = 2.0f,
            maxValue = -2.0f,
            step = -0.1f,
            anchors = listOf(Float.NaN, Float.POSITIVE_INFINITY, 0.0f),
            deadZone = Float.NaN,
            pullZone = -1f,
        )
        assertTrue(inverted.snappedValue.isFinite())
        assertTrue(inverted.snappedValue in -2.0f..2.0f)

        // 单点退化范围 min == max
        val degenerate = ProOpticalDialAndHapticsContract.computeZoomMagneticSnap(
            rawZoom = Float.NaN,
            minZoom = 1.0f,
            maxZoom = 1.0f,
        )
        assertEquals(1.0f, degenerate.snappedValue, 1e-5f)
    }

    @Test
    fun computeTickEmphasisAndTnumReadoutFormatters_areStableAndHierarchyClear() {
        val majorCenter = ProOpticalDialAndHapticsContract.computeTickEmphasis(0f, DialTickKind.MAJOR, isActiveTick = false)
        val halfCenter = ProOpticalDialAndHapticsContract.computeTickEmphasis(0f, DialTickKind.HALF, isActiveTick = false)
        val fineCenter = ProOpticalDialAndHapticsContract.computeTickEmphasis(0f, DialTickKind.FINE, isActiveTick = false)
        val majorEdge = ProOpticalDialAndHapticsContract.computeTickEmphasis(1f, DialTickKind.MAJOR, isActiveTick = false)
        val activeTick = ProOpticalDialAndHapticsContract.computeTickEmphasis(0f, DialTickKind.FINE, isActiveTick = true)

        assertTrue("主刻度应高于半档刻度", majorCenter.heightFraction > halfCenter.heightFraction)
        assertTrue("半档刻度应高于细刻度", halfCenter.heightFraction > fineCenter.heightFraction)
        assertTrue("中心准星处应比边缘更亮", majorCenter.alpha > majorEdge.alpha)
        assertTrue("中心准星提亮权重应高于边缘", majorCenter.centerHighlight > majorEdge.centerHighlight)
        assertEquals(1f, activeTick.alpha, 1e-5f)
        assertEquals(1.65f, activeTick.strokeScale, 1e-5f)

        // 非有限距离输入防御
        val nanTick = ProOpticalDialAndHapticsContract.computeTickEmphasis(Float.NaN, DialTickKind.FINE)
        assertTrue(nanTick.alpha in ProOpticalDialAndHapticsContract.TICK_MIN_ALPHA..1f)

        // 等宽 tnum EV 读数校验（严格杜绝 -0.0 EV）
        assertEquals("0.0 EV", ProOpticalDialAndHapticsContract.formatEvReadout(0f))
        assertEquals("0.0 EV", ProOpticalDialAndHapticsContract.formatEvReadout(-0.0f))
        assertEquals("0.0 EV", ProOpticalDialAndHapticsContract.formatEvReadout(-0.04f))
        assertEquals("+0.7 EV", ProOpticalDialAndHapticsContract.formatEvReadout(0.7f))
        assertEquals("-1.3 EV", ProOpticalDialAndHapticsContract.formatEvReadout(-1.3f))
        assertEquals("0.0 EV", ProOpticalDialAndHapticsContract.formatEvReadout(Float.NaN))

        // 等宽 tnum 变焦读数校验（恒定一位小数加 ×）
        assertEquals("0.5×", ProOpticalDialAndHapticsContract.formatZoomReadout(0.5f))
        assertEquals("1.0×", ProOpticalDialAndHapticsContract.formatZoomReadout(1.0f))
        assertEquals("2.0×", ProOpticalDialAndHapticsContract.formatZoomReadout(2.0f))
        assertEquals("3.0×", ProOpticalDialAndHapticsContract.formatZoomReadout(3.0f))
        assertEquals("1.0×", ProOpticalDialAndHapticsContract.formatZoomReadout(Float.NaN))
        assertEquals("1.0×", ProOpticalDialAndHapticsContract.formatZoomReadout(-2.5f))
    }

    @Test
    fun dialDetentHapticEvaluator_throttlesRapidDragAndEmitsDoubleClickAtZeroCenter() {
        val evaluator = DialDetentHapticEvaluator(
            minIntervalMs = 24L,
            zeroCenterMinIntervalMs = 64L,
        )

        // 首帧仅初始化不触发
        val initSnap = ProOpticalDialAndHapticsContract.computeEvMagneticSnap(-0.6f)
        assertFalse(evaluator.evaluate(initSnap, nowMs = 1000L).shouldTrigger)

        // 停留在同一刻度不触发
        val sameSnap = ProOpticalDialAndHapticsContract.computeEvMagneticSnap(-0.61f)
        assertFalse(evaluator.evaluate(sameSnap, nowMs = 1050L).shouldTrigger)

        // 跨越刻度整档 -> 触发 FINE_TICK
        val nextSnap = ProOpticalDialAndHapticsContract.computeEvMagneticSnap(-0.5f)
        val tick1 = evaluator.evaluate(nextSnap, nowMs = 1060L, velocityNormalized = 0.4f)
        assertEquals(DialDetentHapticKind.FINE_TICK, tick1.kind)
        assertTrue(tick1.shouldTrigger)

        // 仅隔 8ms 高频拖拽跨越下一刻度 -> 被 24ms 防抖窗口拦截，杜绝马达糊成一片
        val rapidSnap = ProOpticalDialAndHapticsContract.computeEvMagneticSnap(-0.4f)
        val throttled = evaluator.evaluate(rapidSnap, nowMs = 1068L, velocityNormalized = 0.9f)
        assertEquals(DialDetentHapticKind.NONE, throttled.kind)
        assertFalse(throttled.shouldTrigger)

        // 超过 24ms 后跨越刻度 -> 正常放行
        val laterSnap = ProOpticalDialAndHapticsContract.computeEvMagneticSnap(-0.2f)
        val tick2 = evaluator.evaluate(laterSnap, nowMs = 1100L, velocityNormalized = 0.5f)
        assertEquals(DialDetentHapticKind.FINE_TICK, tick2.kind)

        // 仅隔 10ms 立即命中 0.0 EV 磁吸归零中心 -> 穿透普通节流窗，给予独特清脆双击确认
        val zeroSnap = ProOpticalDialAndHapticsContract.computeEvMagneticSnap(0.02f)
        val zeroConfirm = evaluator.evaluate(zeroSnap, nowMs = 1110L, velocityNormalized = 0.5f)
        assertEquals(DialDetentHapticKind.ZERO_CENTER_DOUBLE_CLICK, zeroConfirm.kind)
        assertTrue(zeroConfirm.shouldTrigger)

        // 继续停留在零点死区内不重复触发双击
        val stillZero = ProOpticalDialAndHapticsContract.computeEvMagneticSnap(-0.02f)
        assertEquals(DialDetentHapticKind.NONE, evaluator.evaluate(stillZero, nowMs = 1200L).kind)
    }

    @Test
    fun resolveShutterTactileProfile_enforcesZeroAudioInSilentModesAndScalesWithThermalTier() {
        // 1. 响铃正常模式 + ULTRA 热档位：半按仅微触觉零音频，全按双段触觉 + 轻快门声
        val normalEnv = AudioEnvironmentSnapshot(
            ringerMode = SystemRingerMode.NORMAL,
            mediaVolumeFraction = 0.9f,
            hapticsEnabledBySystem = true,
        )
        val halfPress = ProOpticalDialAndHapticsContract.resolveShutterTactileProfile(
            stage = ShutterPressStage.HALF_PRESS_PRELOAD,
            audioEnv = normalEnv,
            renderTier = CraftRenderTier.ULTRA,
        )
        assertTrue("半按预压应开启微触觉", halfPress.enableHaptics)
        assertTrue("半按预压触觉强度克制", halfPress.hapticScale in 0.20f..0.45f)
        assertFalse("半按预压严格零快门音", halfPress.enableAudio)
        assertEquals(0f, halfPress.audioGain, 1e-5f)

        val fullUltra = ProOpticalDialAndHapticsContract.resolveShutterTactileProfile(
            stage = ShutterPressStage.FULL_PRESS_RELEASE,
            audioEnv = normalEnv,
            renderTier = CraftRenderTier.ULTRA,
        )
        val fullBalanced = ProOpticalDialAndHapticsContract.resolveShutterTactileProfile(
            stage = ShutterPressStage.FULL_PRESS_RELEASE,
            audioEnv = normalEnv,
            renderTier = CraftRenderTier.BALANCED,
        )
        val fullThermalGuard = ProOpticalDialAndHapticsContract.resolveShutterTactileProfile(
            stage = ShutterPressStage.FULL_PRESS_RELEASE,
            audioEnv = normalEnv,
            renderTier = CraftRenderTier.THERMAL_GUARD,
        )
        assertTrue(fullUltra.enableAudio && fullUltra.audioGain > 0f)
        assertTrue("热降级必须单调温和收敛触觉强度", fullUltra.hapticScale > fullBalanced.hapticScale && fullBalanced.hapticScale > fullThermalGuard.hapticScale)
        assertTrue("热降级必须单调温和收敛快门声增益", fullUltra.audioGain > fullBalanced.audioGain && fullBalanced.audioGain > fullThermalGuard.audioGain)
        assertTrue("重度热降级仍须保留清晰触觉确认", fullThermalGuard.enableHaptics && fullThermalGuard.hapticScale >= 0.5f)

        // 2. 通话 / 零媒体音量：严格零外放噪音；震动/静音/免打扰只要媒体音量 > 0 应正常出声
        val silentEnvs = listOf(
            AudioEnvironmentSnapshot(isInCommunicationCall = true),
            AudioEnvironmentSnapshot(mediaVolumeFraction = 0f),
        )
        for (env in silentEnvs) {
            val profile = ProOpticalDialAndHapticsContract.resolveShutterTactileProfile(
                stage = ShutterPressStage.FULL_PRESS_RELEASE,
                audioEnv = env,
                renderTier = CraftRenderTier.ULTRA,
            )
            assertFalse("通话/零媒体音量下严禁播放外放快门音: $env", profile.enableAudio)
            assertEquals("通话/零媒体音量下音频增益必须为 0: $env", 0f, profile.audioGain, 1e-5f)
        }
        val audibleMediaEnvs = listOf(
            AudioEnvironmentSnapshot(ringerMode = SystemRingerMode.SILENT, mediaVolumeFraction = 0.8f),
            AudioEnvironmentSnapshot(ringerMode = SystemRingerMode.VIBRATE, mediaVolumeFraction = 0.8f),
            AudioEnvironmentSnapshot(isDndBlockingSounds = true, mediaVolumeFraction = 0.8f),
        )
        for (env in audibleMediaEnvs) {
            val profile = ProOpticalDialAndHapticsContract.resolveShutterTactileProfile(
                stage = ShutterPressStage.FULL_PRESS_RELEASE,
                audioEnv = env,
                renderTier = CraftRenderTier.ULTRA,
            )
            assertTrue("USAGE_MEDIA 下媒体音量 > 0 且未通话时应正常播放快门音: $env", profile.enableAudio)
            assertTrue("USAGE_MEDIA 下媒体音量 > 0 时快门音增益应大于 0: $env", profile.audioGain > 0f)
        }

        // 便捷静音重载校验
        val silentByFlag = ProOpticalDialAndHapticsContract.resolveShutterTactileProfile(
            stage = ShutterPressStage.FULL_PRESS_RELEASE,
            isSilentMode = true,
            renderTier = CraftRenderTier.BALANCED,
        )
        assertFalse(silentByFlag.enableAudio)
        assertEquals(0f, silentByFlag.audioGain, 1e-5f)
        assertTrue("静音模式下仍可保留礼貌微触觉", silentByFlag.enableHaptics)
    }

    @Test
    fun milestone6GlobalRedlineAudit_zeroFadeZeroSettingsZeroHundredZeroFirstTimeAndZeroPicoText() {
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

            // 1. 全仓零 fadeIn / fadeOut / Crossfade
            for (token in forbiddenFadeTokens) {
                assertFalse("$relPath 严禁出现禁用淡入淡出原语 $token", src.contains(token))
            }

            // 2. 全仓零设置页入口
            for (token in forbiddenSettingsTokens) {
                assertFalse("$relPath 严禁出现设置页入口 $token", src.contains(token))
            }

            // 3. 全仓零 /100 百分制分母
            assertFalse("$relPath 严禁出现百分制分母 /100", src.contains("/100"))

            // 4. 全仓用户可见字符串字面量严禁出现「第一次/初次/首次」（排除 PhotoRatingEngine 内置禁用词过滤器声明）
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

        // 5. 严格守卫 Pico 蓝宝石取景框内零文字、零参数条红线
        val picoSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/camera/PicoCamPortableOverlay.kt").readText()
        val sapphireFnStart = picoSrc.indexOf("internal fun PicoSapphireViewfinderOverlay(")
        assertTrue("应存在 PicoSapphireViewfinderOverlay", sapphireFnStart >= 0)
        assertFalse(
            "PicoSapphireViewfinderOverlay 严禁渲染任何 Text(",
            picoSrc.substring(sapphireFnStart).contains("Text("),
        )

        // 6. 校验第 60 轮全链路真实接入，且第 57 轮 PiP 安全区与 Pro AE/AF 锁定无冲突保留
        val cameraScreenSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/camera/NotBoringCameraScreen.kt").readText()
        assertTrue("ProAmberVerticalExposureWheel 必须接入 computeEvMagneticSnap", cameraScreenSrc.contains("computeEvMagneticSnap("))
        assertTrue("ProVerticalZoomSlider 必须接入 computeZoomMagneticSnap", cameraScreenSrc.contains("computeZoomMagneticSnap("))
        assertTrue("Pro 游标刻度尺必须接入 computeTickEmphasis", cameraScreenSrc.contains("computeTickEmphasis("))
        assertTrue("Pro EV 悬浮胶囊必须接入 formatEvReadout", cameraScreenSrc.contains("formatEvReadout("))
        assertTrue("Pro 变焦刻度尺与胶囊必须接入 formatZoomReadout", cameraScreenSrc.contains("formatZoomReadout("))
        assertTrue("Pro 滚轮与滑槽必须接入 DialDetentHapticEvaluator", cameraScreenSrc.contains("DialDetentHapticEvaluator("))
        assertTrue("Pro 滚轮归零必须接入 playDialZeroCenterConfirm", cameraScreenSrc.contains("playDialZeroCenterConfirm()"))

        val tactileSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/audio/TactileEngine.kt").readText()
        assertTrue("TactileEngine 必须接入 resolveShutterTactileProfile", tactileSrc.contains("resolveShutterTactileProfile("))
        assertTrue("TactileEngine 必须提供 playProShutterHalfPress", tactileSrc.contains("fun playProShutterHalfPress("))
        assertTrue("TactileEngine 必须提供 playDialZeroCenterConfirm", tactileSrc.contains("fun playDialZeroCenterConfirm("))

        val hostSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        assertTrue("DualFormCameraHost 必须接入 playProShutterHalfPress", hostSrc.contains("playProShutterHalfPress("))
        assertTrue("DualFormCameraHost 必须保留第 57 轮 Pro 长按 onLongPress AE/AF 锁定", hostSrc.contains("onLongPress ="))

        val pipSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/camera/DualCameraViewfinderOverlay.kt").readText()
        assertTrue("DualSecondaryPipWindow 必须保留第 57 轮多画幅安全区联动", pipSrc.contains("computePipBoundsForAspectRatio("))
        assertNotNull(File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/camera/ProOpticalDialAndHapticsContract.kt"))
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
            // 跳过单行注释
            if (c == '/' && i + 1 < n && src[i + 1] == '/') {
                i += 2
                while (i < n && src[i] != '\n') i++
                continue
            }
            // 跳过块注释
            if (c == '/' && i + 1 < n && src[i + 1] == '*') {
                i += 2
                while (i + 1 < n && !(src[i] == '*' && src[i + 1] == '/')) i++
                i += 2
                continue
            }
            // 三引号原始字符串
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
            // 普通双引号字符串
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
