package com.lifecamera.app.ui.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * Round 59 留声短片实体磁带机马达启停惯性滑行物理积分曲线纯 JVM 单测套件：
 * 1. 验证第 0 帧高转化封面态 100% 不变（`isCoverFrame`、`elapsedMs`、`COVER_FRAME_LED_ALPHA`、左 `0°` / 右 `28°`）；
 * 2. 验证全片双卷轴角度严格单调非减（常规播放段严格递增，末尾 7 帧余韵尾帧稳定驻停于减速终点角不倒退）；
 * 3. 验证起步 `0.25s` 帧间角增量 `<` 中段匀速帧间角增量 `>` 收尾 `0.25s` 帧间角增量，证明真实平滑启停曲线；
 * 4. 验证右卷轴 `1.07x` 差速 + `28°` 初始相位错位在每一帧恒成立；
 * 5. 验证极短音频（`0.5s` / `1.0s` / `3.0s`）与标准音频（`14s`）以及短时长对称夹紧与异常输入全边界零 NaN、零倒转；
 * 6. 验证收尾 `0.25s` 内暖琥珀 `ledPulseAlpha` 平滑收敛至 `OUTRO_HOLD_LED_ALPHA`，消除进入尾帧时的亮度突变。
 */
class Round59VoiceVideoMotorInertiaTest {

    private fun resolveRepoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(dir, "app/src/main/java/com/lifecamera/app/ui/detail/VoicePostcardVideoExporter.kt").isFile) {
                return dir
            }
            dir = dir.parentFile ?: return dir
        }
        return File(".").absoluteFile
    }

    @Test
    fun coverFrame0ContractRemainsCompletelyUnchanged() {
        assertEquals(0.25f, VoicePostcardVideoSpec.MOTOR_SPIN_UP_SEC, 0.0001f)
        assertEquals(0.25f, VoicePostcardVideoSpec.MOTOR_COAST_DOWN_SEC, 0.0001f)

        for (rawDurationMs in listOf(500L, 1_000L, 3_000L, 14_000L)) {
            val clampedDurationMs = VoicePostcardVideoSpec.clampDurationMs(rawDurationMs)
            val totalFrames = VoicePostcardVideoSpec.computeTotalFrames(rawDurationMs)
            val cover = VoicePostcardVideoSpec.computeFrameParams(
                frameIndex = 0,
                totalFrames = totalFrames,
                durationMs = rawDurationMs,
            )

            assertTrue("第 0 帧须保持 isCoverFrame == true（duration=$rawDurationMs）", cover.isCoverFrame)
            assertFalse("第 0 帧不得标记为余韵尾帧（duration=$rawDurationMs）", cover.isOutroHoldFrame)
            assertEquals("第 0 帧 elapsedMs 须等于夹紧语音总时长", clampedDurationMs, cover.elapsedMs)
            assertEquals(
                "第 0 帧 LED 透明度须保持 COVER_FRAME_LED_ALPHA (0.85f)",
                VoicePostcardVideoSpec.COVER_FRAME_LED_ALPHA,
                cover.ledPulseAlpha,
                0.0001f,
            )
            assertEquals("第 0 帧左卷轴角须保持 0°", 0f, cover.leftReelAngleDeg, 0.0001f)
            assertEquals("第 0 帧右卷轴角须保持 28°", 28f, cover.rightReelAngleDeg, 0.0001f)
            assertEquals("第 0 帧 PTS 须为 0us", 0L, cover.ptsUs)
        }
    }

    @Test
    fun motorSpinUpCruiseAndCoastDownCurveIsSmoothMonotonicAndDifferential() {
        val durationMs = 14_000L
        val fps = VoicePostcardVideoSpec.VIDEO_FPS
        val activeFrames = VoicePostcardVideoSpec.computeActiveFrames(durationMs, fps)
        val totalFrames = VoicePostcardVideoSpec.computeTotalFrames(durationMs, fps)

        val frames = (0 until totalFrames).map { idx ->
            VoicePostcardVideoSpec.computeFrameParams(
                frameIndex = idx,
                totalFrames = totalFrames,
                durationMs = durationMs,
                fps = fps,
            )
        }

        // 1. 全片双卷轴角度严格单调非减（常规帧严格递增，尾帧稳定驻停不倒退）+ 右卷轴 1.07x + 28° 恒成立
        for (i in frames.indices) {
            val curr = frames[i]
            assertTrue("左卷轴角度不得为 NaN 或 Infinity（frame=$i）", curr.leftReelAngleDeg.isFinite())
            assertTrue("右卷轴角度不得为 NaN 或 Infinity（frame=$i）", curr.rightReelAngleDeg.isFinite())
            assertEquals(
                "右卷轴须恒满足 28° + left * 1.07x（frame=$i）",
                28f + curr.leftReelAngleDeg * 1.07f,
                curr.rightReelAngleDeg,
                0.001f,
            )
            if (i > 0) {
                val prev = frames[i - 1]
                assertTrue("全片 ptsUs 须严格递增（frame=$i）", curr.ptsUs > prev.ptsUs)
                if (!curr.isOutroHoldFrame) {
                    assertTrue(
                        "常规帧左卷轴角度须严格递增（frame=$i: ${prev.leftReelAngleDeg} -> ${curr.leftReelAngleDeg}）",
                        curr.leftReelAngleDeg > prev.leftReelAngleDeg,
                    )
                    assertTrue(
                        "常规帧右卷轴角度须严格递增（frame=$i: ${prev.rightReelAngleDeg} -> ${curr.rightReelAngleDeg}）",
                        curr.rightReelAngleDeg > prev.rightReelAngleDeg,
                    )
                } else {
                    assertTrue(
                        "余韵尾帧左卷轴不得倒退（frame=$i: ${prev.leftReelAngleDeg} -> ${curr.leftReelAngleDeg}）",
                        curr.leftReelAngleDeg >= prev.leftReelAngleDeg,
                    )
                    assertTrue(
                        "余韵尾帧右卷轴不得倒退（frame=$i: ${prev.rightReelAngleDeg} -> ${curr.rightReelAngleDeg}）",
                        curr.rightReelAngleDeg >= prev.rightReelAngleDeg,
                    )
                }
            }
        }

        // 2. 起步 0.25s（前 6 帧）帧间角增量逐帧递增，且均严格小于中段匀速帧间角增量（5.0°/帧）
        val cruiseFrameIdx = activeFrames / 2
        val cruiseDelta = frames[cruiseFrameIdx].leftReelAngleDeg - frames[cruiseFrameIdx - 1].leftReelAngleDeg
        val expectedCruiseDelta = VoicePostcardVideoSpec.LEFT_REEL_DEG_PER_SEC / fps.toFloat()
        assertEquals("中段匀速帧间角增量须精准等于 120°/s ÷ 24fps = 5.0°", expectedCruiseDelta, cruiseDelta, 0.005f)

        val spinUpFrames = (VoicePostcardVideoSpec.MOTOR_SPIN_UP_SEC * fps).toInt() // 6 frames
        var prevSpinUpDelta = 0f
        for (i in 1..spinUpFrames) {
            val delta = frames[i].leftReelAngleDeg - frames[i - 1].leftReelAngleDeg
            assertTrue(
                "起步 0.25s 第 $i 帧增量（$delta°）须严格大于 0 且小于中段匀速增量（$cruiseDelta°）",
                delta > 0f && delta < cruiseDelta,
            )
            assertTrue(
                "起步加速段帧间角增量须逐帧加速（frame=$i: $prevSpinUpDelta° -> $delta°）",
                delta > prevSpinUpDelta,
            )
            prevSpinUpDelta = delta
        }

        // 3. 收尾 0.25s（最后 6 帧至尾帧）帧间角增量逐帧衰减，且均严格小于中段匀速增量
        val coastFrames = (VoicePostcardVideoSpec.MOTOR_COAST_DOWN_SEC * fps).toInt() // 6 frames
        var prevCoastDelta = cruiseDelta
        for (i in (activeFrames - coastFrames + 1) until activeFrames) {
            val delta = frames[i].leftReelAngleDeg - frames[i - 1].leftReelAngleDeg
            assertTrue(
                "收尾 0.25s 第 $i 帧增量（$delta°）须严格大于 0 且小于中段匀速增量（$cruiseDelta°）",
                delta > 0f && delta < cruiseDelta,
            )
            assertTrue(
                "收尾滑行段帧间角增量须逐帧减速（frame=$i: $prevCoastDelta° -> $delta°）",
                delta < prevCoastDelta,
            )
            prevCoastDelta = delta
        }

        // 4. 末常规帧至首余韵尾帧平滑滑行到位，随后 7 帧完全静止驻停在减速终点角
        val settleDelta = frames[activeFrames].leftReelAngleDeg - frames[activeFrames - 1].leftReelAngleDeg
        assertTrue(
            "末常规帧至首余韵尾帧滑行余量（$settleDelta°）须为极小正值并小于前一帧增量（$prevCoastDelta°）",
            settleDelta > 0f && settleDelta < prevCoastDelta,
        )
        val outroAnchorLeft = frames[activeFrames].leftReelAngleDeg
        val expectedFinalLeft = VoicePostcardVideoSpec.LEFT_REEL_DEG_PER_SEC *
            (14f - 0.5f * (VoicePostcardVideoSpec.MOTOR_SPIN_UP_SEC + VoicePostcardVideoSpec.MOTOR_COAST_DOWN_SEC))
        assertEquals("减速终点解析积分角度须精确匹配理论闭合解", expectedFinalLeft, outroAnchorLeft, 0.01f)
        for (i in activeFrames until totalFrames) {
            assertEquals("末尾 7 帧余韵尾帧须完全驻停在减速终点角", outroAnchorLeft, frames[i].leftReelAngleDeg, 0.0001f)
        }
    }

    @Test
    fun shortAndStandardDurationsAndUltraShortAnalyticalBoundariesHaveZeroNanAndZeroReversal() {
        // 1. 极短音频（0.5s / 1.0s / 3.0s）与标准音频（14s）完整帧序列边界验证
        for (rawDurationMs in listOf(500L, 1_000L, 3_000L, 14_000L)) {
            val activeFrames = VoicePostcardVideoSpec.computeActiveFrames(rawDurationMs)
            val totalFrames = VoicePostcardVideoSpec.computeTotalFrames(rawDurationMs)
            var prevLeft = -1f
            var prevRight = -1f

            for (i in 0 until totalFrames) {
                val frame = VoicePostcardVideoSpec.computeFrameParams(
                    frameIndex = i,
                    totalFrames = totalFrames,
                    durationMs = rawDurationMs,
                )
                assertTrue("leftReelAngleDeg 不得为 NaN（duration=$rawDurationMs, frame=$i）", frame.leftReelAngleDeg.isFinite())
                assertTrue("rightReelAngleDeg 不得为 NaN（duration=$rawDurationMs, frame=$i）", frame.rightReelAngleDeg.isFinite())
                assertTrue("ledPulseAlpha 不得为 NaN（duration=$rawDurationMs, frame=$i）", frame.ledPulseAlpha.isFinite())
                assertTrue(
                    "全片左卷轴不得倒转（duration=$rawDurationMs, frame=$i）",
                    if (i < activeFrames) frame.leftReelAngleDeg > prevLeft else frame.leftReelAngleDeg >= prevLeft,
                )
                assertTrue(
                    "全片右卷轴不得倒转（duration=$rawDurationMs, frame=$i）",
                    if (i < activeFrames) frame.rightReelAngleDeg > prevRight else frame.rightReelAngleDeg >= prevRight,
                )
                assertEquals(
                    "右卷轴差速恒成立（duration=$rawDurationMs, frame=$i）",
                    28f + frame.leftReelAngleDeg * 1.07f,
                    frame.rightReelAngleDeg,
                    0.001f,
                )
                prevLeft = frame.leftReelAngleDeg
                prevRight = frame.rightReelAngleDeg
            }
        }

        // 2. 直接验证解析积分在极短有效时长（< 0.5s，触发对称夹紧至 0.5*T）与异常输入下的零 NaN / 零倒转
        for (shortActiveSec in listOf(0.1f, 0.25f, 0.5f, 1.0f)) {
            var prevAngle = -1f
            val steps = 40
            for (s in 0..steps) {
                val t = shortActiveSec * (s.toFloat() / steps.toFloat())
                val angle = VoicePostcardVideoSpec.computeLeftReelAngleDeg(t, shortActiveSec)
                assertTrue("短时长解析积分不得出现 NaN（T=$shortActiveSec, t=$t）", angle.isFinite())
                if (s == 0) {
                    assertEquals(0f, angle, 0.0001f)
                } else {
                    assertTrue(
                        "短时长对称夹紧曲线须严格单调递增（T=$shortActiveSec, step=$s: $prevAngle -> $angle）",
                        angle > prevAngle,
                    )
                }
                prevAngle = angle
            }
            // 超出 T 后保持终点静止
            val afterEnd = VoicePostcardVideoSpec.computeLeftReelAngleDeg(shortActiveSec + 1.0f, shortActiveSec)
            assertEquals("超过 T 后角度须停稳在终点角", prevAngle, afterEnd, 0.0001f)
        }

        // 异常输入防御
        assertEquals(0f, VoicePostcardVideoSpec.computeLeftReelAngleDeg(Float.NaN, 3f), 0.0001f)
        assertEquals(0f, VoicePostcardVideoSpec.computeLeftReelAngleDeg(-1f, 3f), 0.0001f)
        assertEquals(0f, VoicePostcardVideoSpec.computeLeftReelAngleDeg(1f, 0f), 0.0001f)
        assertEquals(0f, VoicePostcardVideoSpec.computeLeftReelAngleDeg(1f, Float.NaN), 0.0001f)
        assertTrue(VoicePostcardVideoSpec.computeLeftReelAngleDeg(Float.POSITIVE_INFINITY, 3f).isFinite())
        assertTrue(VoicePostcardVideoSpec.computeActiveLedPulseAlpha(Float.NaN, 3f).isFinite())
        assertEquals(
            VoicePostcardVideoSpec.OUTRO_HOLD_LED_ALPHA,
            VoicePostcardVideoSpec.computeActiveLedPulseAlpha(Float.POSITIVE_INFINITY, 3f),
            0.0001f,
        )
    }

    @Test
    fun coastDownWindowSmoothlyConvergesLedAlphaToOutroHoldAlpha() {
        val durationMs = 14_000L
        val fps = VoicePostcardVideoSpec.VIDEO_FPS
        val activeFrames = VoicePostcardVideoSpec.computeActiveFrames(durationMs, fps)
        val totalFrames = VoicePostcardVideoSpec.computeTotalFrames(durationMs, fps)

        val lastActiveFrame = VoicePostcardVideoSpec.computeFrameParams(
            frameIndex = activeFrames - 1,
            totalFrames = totalFrames,
            durationMs = durationMs,
            fps = fps,
        )
        val firstOutroFrame = VoicePostcardVideoSpec.computeFrameParams(
            frameIndex = activeFrames,
            totalFrames = totalFrames,
            durationMs = durationMs,
            fps = fps,
        )

        assertEquals(
            "余韵尾帧 LED 亮度须精确等于 OUTRO_HOLD_LED_ALPHA",
            VoicePostcardVideoSpec.OUTRO_HOLD_LED_ALPHA,
            firstOutroFrame.ledPulseAlpha,
            0.0001f,
        )
        val transitionJump = abs(lastActiveFrame.ledPulseAlpha - firstOutroFrame.ledPulseAlpha)
        assertTrue(
            "末常规帧进入余韵尾帧时 LED 亮度跃变须极小（实测 $transitionJump）",
            transitionJump < 0.03f,
        )

        // 直接验证收尾 0.25s 窗内从纯呼吸值连续平滑收敛至 OUTRO_HOLD_LED_ALPHA
        val activeSec = 3.0f
        val coastStart = activeSec - VoicePostcardVideoSpec.MOTOR_COAST_DOWN_SEC
        assertEquals(
            "收尾窗起点须与常规余弦呼吸值完全连续",
            VoicePostcardVideoSpec.computeLedPulseAlpha(coastStart),
            VoicePostcardVideoSpec.computeActiveLedPulseAlpha(coastStart, activeSec),
            0.0001f,
        )
        assertEquals(
            "收尾窗终点须精确收敛至 OUTRO_HOLD_LED_ALPHA",
            VoicePostcardVideoSpec.OUTRO_HOLD_LED_ALPHA,
            VoicePostcardVideoSpec.computeActiveLedPulseAlpha(activeSec, activeSec),
            0.0001f,
        )
        var prevAlpha = VoicePostcardVideoSpec.computeActiveLedPulseAlpha(coastStart, activeSec)
        for (step in 1..20) {
            val t = coastStart + VoicePostcardVideoSpec.MOTOR_COAST_DOWN_SEC * (step / 20f)
            val alpha = VoicePostcardVideoSpec.computeActiveLedPulseAlpha(t, activeSec)
            assertTrue(
                "收尾窗内 LED alpha 须始终落在安全边界内（step=$step, alpha=$alpha）",
                alpha in VoicePostcardVideoSpec.LED_MIN_ALPHA..VoicePostcardVideoSpec.LED_MAX_ALPHA,
            )
            assertTrue(
                "收尾窗内相邻采样点 LED 亮度不得出现跳变（step=$step, delta=${abs(alpha - prevAlpha)}）",
                abs(alpha - prevAlpha) < 0.05f,
            )
            prevAlpha = alpha
        }
    }

    @Test
    fun exporterRemainsPureKotlinWithZeroComposeCanvasOrForbiddenFadeApis() {
        val exporterSrc = File(
            resolveRepoRoot(),
            "app/src/main/java/com/lifecamera/app/ui/detail/VoicePostcardVideoExporter.kt",
        ).readText()
        val composeCanvasRegex = Regex("""(?<![A-Za-z0-9_])Canvas\s*\(""")
        assertFalse("VoicePostcardVideoExporter 不得包含 Compose 绘图画布调用", composeCanvasRegex.containsMatchIn(exporterSrc))
        assertFalse("VoicePostcardVideoExporter 不得引入淡入动画接口", exporterSrc.contains("fade" + "In("))
        assertFalse("VoicePostcardVideoExporter 不得引入淡出动画接口", exporterSrc.contains("fade" + "Out("))
        assertFalse("VoicePostcardVideoExporter 不得引入交叉渐变接口", exporterSrc.contains("Cross" + "fade("))
    }
}
