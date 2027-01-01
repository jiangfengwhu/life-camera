package com.lifecamera.app.ui.detail

import com.lifecamera.app.data.VoiceMemoStorage
import com.lifecamera.app.shaders.PbrGyroOpticsShader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PostcardFlipAndCassetteContractTest {

    private fun resolveProjectFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("..", relativePath),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Unable to locate project file: $relativePath")
    }

    @Test
    fun flipRenderState_switchesSharplyAt90DegreesWithZeroCrossfade() {
        val front = PostcardFlipAndCassetteContract.computeFlipRenderState(0f, reduceMotion = false)
        assertFalse(front.isBackVisible)
        assertEquals(1f, front.frontAlpha, 1e-4f)
        assertEquals(0f, front.backAlpha, 1e-4f)
        assertEquals(1f, front.liftScale, 1e-4f)

        val justBefore90 = PostcardFlipAndCassetteContract.computeFlipRenderState(89.5f, reduceMotion = false)
        assertFalse(justBefore90.isBackVisible)
        assertEquals(1f, justBefore90.frontAlpha, 1e-4f)
        assertEquals(0f, justBefore90.backAlpha, 1e-4f)
        assertTrue(justBefore90.liftScale > 1f)

        val at90 = PostcardFlipAndCassetteContract.computeFlipRenderState(90f, reduceMotion = false)
        assertTrue(at90.isBackVisible)
        assertEquals(0f, at90.frontAlpha, 1e-4f)
        assertEquals(1f, at90.backAlpha, 1e-4f)

        val back = PostcardFlipAndCassetteContract.computeFlipRenderState(180f, reduceMotion = false)
        assertTrue(back.isBackVisible)
        assertEquals(180f, back.rotationYDeg, 1e-4f)
        assertEquals(1f, back.liftScale, 1e-4f)
    }

    @Test
    fun flipRenderState_respectsReducedMotionInstantSnapAndNonFiniteGuards() {
        val reducedFront = PostcardFlipAndCassetteContract.computeFlipRenderState(45f, reduceMotion = true)
        assertFalse(reducedFront.isBackVisible)
        assertEquals(0f, reducedFront.rotationYDeg, 1e-4f)
        assertEquals(1f, reducedFront.liftScale, 1e-4f)
        assertEquals(0f, reducedFront.edgeSheenAlpha, 1e-4f)

        val reducedBack = PostcardFlipAndCassetteContract.computeFlipRenderState(120f, reduceMotion = true)
        assertTrue(reducedBack.isBackVisible)
        assertEquals(180f, reducedBack.rotationYDeg, 1e-4f)
        assertEquals(1f, reducedBack.liftScale, 1e-4f)

        val nanState = PostcardFlipAndCassetteContract.computeFlipRenderState(Float.NaN, reduceMotion = false)
        assertFalse(nanState.isBackVisible)
        assertEquals(0f, nanState.rotationYDeg, 1e-4f)
    }

    @Test
    fun storySanitizationAndPostmarkFormatting_preserveNewlinesAndFallbackBrand() {
        val raw = "第一行\r\n第二行\u0007\r第三行"
        assertEquals("第一行\n第二行\n第三行", PostcardFlipAndCassetteContract.sanitizeStoryText(raw))

        val huge = "a".repeat(PostcardFlipAndCassetteContract.MAX_STORY_LENGTH + 50)
        assertEquals(
            PostcardFlipAndCassetteContract.MAX_STORY_LENGTH,
            PostcardFlipAndCassetteContract.sanitizeStoryText(huge).length,
        )

        assertEquals("----.--.--", PostcardFlipAndCassetteContract.formatPostmarkDate(0L))
        assertEquals("像诉 · 邮笺", PostcardFlipAndCassetteContract.formatPostmarkLocation("   "))
        assertEquals("上海·安福路", PostcardFlipAndCassetteContract.formatPostmarkLocation(" 上海·安福路 "))
    }

    @Test
    fun cassetteReelSpeedSpoolRadiiTimerAndVuBars_followPhysicalContract() {
        assertTrue(PostcardFlipAndCassetteContract.computeReelRotationSpeedDegPerSec(CassetteDeckPhase.RECORDING) > 0f)
        assertTrue(PostcardFlipAndCassetteContract.computeReelRotationSpeedDegPerSec(CassetteDeckPhase.PLAYING) > 0f)
        assertEquals(0f, PostcardFlipAndCassetteContract.computeReelRotationSpeedDegPerSec(CassetteDeckPhase.PAUSED), 1e-4f)
        assertEquals(0f, PostcardFlipAndCassetteContract.computeReelRotationSpeedDegPerSec(CassetteDeckPhase.IDLE_EMPTY), 1e-4f)

        val startSpools = PostcardFlipAndCassetteContract.computeTapeSpoolRadii(0L, 60_000L)
        val endSpools = PostcardFlipAndCassetteContract.computeTapeSpoolRadii(60_000L, 60_000L)
        assertTrue("Left spool should shrink as tape advances", endSpools.leftRadiusFraction < startSpools.leftRadiusFraction)
        assertTrue("Right spool should grow as tape advances", endSpools.rightRadiusFraction > startSpools.rightRadiusFraction)

        assertEquals("00:00", PostcardFlipAndCassetteContract.formatCassetteTimer(0L))
        assertEquals("01:05", PostcardFlipAndCassetteContract.formatCassetteTimer(65_000L))
        assertEquals("00:00", PostcardFlipAndCassetteContract.formatCassetteTimer(-500L))

        val silentBars = PostcardFlipAndCassetteContract.normalizeAmplitudeToVuBars(0)
        val loudBars = PostcardFlipAndCassetteContract.normalizeAmplitudeToVuBars(24_000, phaseSeconds = 1.2f)
        assertEquals(PostcardFlipAndCassetteContract.DEFAULT_VU_BAR_COUNT, silentBars.size)
        assertEquals(PostcardFlipAndCassetteContract.DEFAULT_VU_BAR_COUNT, loudBars.size)
        assertTrue(loudBars.average() > silentBars.average())

        val playbackBars = PostcardFlipAndCassetteContract.synthesizePlaybackVuBars(12_345L)
        assertEquals(PostcardFlipAndCassetteContract.DEFAULT_VU_BAR_COUNT, playbackBars.size)
        assertTrue(playbackBars.all { it in 0.08f..0.96f })

        assertNotNull(PostcardFlipAndCassetteContract.computeUnavailableHint(CassetteDeckPhase.PERMISSION_DENIED))
        assertNotNull(PostcardFlipAndCassetteContract.computeUnavailableHint(CassetteDeckPhase.MIC_UNAVAILABLE))
        assertNotNull(PostcardFlipAndCassetteContract.computeUnavailableHint(CassetteDeckPhase.ERROR))
        assertNull(PostcardFlipAndCassetteContract.computeUnavailableHint(CassetteDeckPhase.IDLE_EMPTY))
        assertNull(PostcardFlipAndCassetteContract.computeUnavailableHint(CassetteDeckPhase.RECORDING))
    }

    @Test
    fun voiceMemoStorage_atomicCommitAndCleanup_preventsTraversalAndOrphans() {
        val tempDir = Files.createTempDirectory("xiangsu_voice_memo_test").toFile()
        try {
            val unsafeId = "../escape/photo 01"
            val safe = VoiceMemoStorage.sanitizePhotoId(unsafeId)
            assertFalse(safe.contains("/"))
            assertFalse(safe.contains("\\"))

            val tempFile = VoiceMemoStorage.tempRecordingFile(tempDir, unsafeId)
            tempFile.writeBytes(byteArrayOf(1, 2, 3, 4, 5))
            assertFalse(VoiceMemoStorage.hasVoiceMemoSync(tempDir, unsafeId))

            val committed = VoiceMemoStorage.commitTempRecordingSync(tempDir, unsafeId)
            assertNotNull(committed)
            assertTrue(VoiceMemoStorage.hasVoiceMemoSync(tempDir, unsafeId))
            assertFalse(tempFile.exists())

            assertTrue(VoiceMemoStorage.deleteVoiceMemoSync(tempDir, unsafeId))
            assertFalse(VoiceMemoStorage.hasVoiceMemoSync(tempDir, unsafeId))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun cassetteReelTorqueIntegratorAndDifferentialSpoolFollowPhysicalCurves() {
        assertEquals(150f, PostcardFlipAndCassetteContract.computeCassetteTargetReelVelocityDegPerSec(CassetteDeckPhase.RECORDING), 1e-4f)
        assertEquals(118f, PostcardFlipAndCassetteContract.computeCassetteTargetReelVelocityDegPerSec(CassetteDeckPhase.PLAYING), 1e-4f)
        assertEquals(0f, PostcardFlipAndCassetteContract.computeCassetteTargetReelVelocityDegPerSec(CassetteDeckPhase.PAUSED), 1e-4f)

        // 起转阶段（tauUp = 0.24s）：约 650ms 接近稳态转速 118°/s（> 90%）
        var vel = 0f
        repeat(40) {
            vel = PostcardFlipAndCassetteContract.stepCassetteReelVelocityDegPerSec(
                currentVelDegPerSec = vel,
                targetVelDegPerSec = 118f,
                dtSec = 1f / 60f,
            )
        }
        assertTrue("约 667ms 起转应已平滑接近稳态转速: $vel", vel in 105f..118f)

        // 断电滑行阶段（tauDown = 0.36s）：约 900ms 后应明显衰减，最终低于 1.2°/s 归零退出循环
        var coastVel = 118f
        repeat(54) {
            coastVel = PostcardFlipAndCassetteContract.stepCassetteReelVelocityDegPerSec(
                currentVelDegPerSec = coastVel,
                targetVelDegPerSec = 0f,
                dtSec = 1f / 60f,
            )
        }
        assertTrue("约 900ms 断电滑行应已大幅衰减至低速: $coastVel", coastVel in 5f..18f)

        repeat(180) {
            coastVel = PostcardFlipAndCassetteContract.stepCassetteReelVelocityDegPerSec(
                currentVelDegPerSec = coastVel,
                targetVelDegPerSec = 0f,
                dtSec = 1f / 60f,
            )
        }
        assertEquals("低于 1.2°/s 后必须精确归零，保障零后台功耗", 0f, coastVel, 1e-4f)

        // 右侧收带轮 1.07x 差速盘绕与 36000° 周期零跳变验证
        val r0 = PostcardFlipAndCassetteContract.computeRightReelAngleDeg(0f)
        val r100 = PostcardFlipAndCassetteContract.computeRightReelAngleDeg(100f)
        val rWrap = PostcardFlipAndCassetteContract.computeRightReelAngleDeg(PostcardFlipAndCassetteContract.CASSETTE_REEL_WRAP_PERIOD_DEG)
        assertEquals(22f, r0, 1e-4f)
        assertEquals(129f, r100, 1e-4f)
        assertEquals("36000° 取模点两侧差速角必须无缝连续", r0, rWrap, 1e-3f)
    }

    @Test
    fun interactive3dFlipRespects1To1Tracking18DegOvershootAnd360VelThreshold() {
        val cardW = 600f
        // 正面左滑半卡宽 -> 精准 90°
        assertEquals(90f, PostcardFlipAndCassetteContract.computeInteractiveFlipAngleDeg(0f, -300f, cardW), 1e-3f)
        // 正面右滑触发首端阻尼过冲，不超过 -18°
        val frontOvershoot = PostcardFlipAndCassetteContract.computeInteractiveFlipAngleDeg(0f, 900f, cardW)
        assertEquals(-18f, frontOvershoot, 1e-3f)
        // 背面左滑触发尾端阻尼过冲，不超过 198°
        val backOvershoot = PostcardFlipAndCassetteContract.computeInteractiveFlipAngleDeg(180f, -900f, cardW)
        assertEquals(198f, backOvershoot, 1e-3f)

        // 抬手判定：角速度 > 360°/s 优先按甩动方向，否则按 90° 中线
        assertTrue(PostcardFlipAndCassetteContract.resolveInteractiveFlipTargetBack(35f, 400f))
        assertFalse(PostcardFlipAndCassetteContract.resolveInteractiveFlipTargetBack(145f, -400f))
        assertTrue(PostcardFlipAndCassetteContract.resolveInteractiveFlipTargetBack(92f, 0f))
        assertFalse(PostcardFlipAndCassetteContract.resolveInteractiveFlipTargetBack(88f, 0f))
    }

}
