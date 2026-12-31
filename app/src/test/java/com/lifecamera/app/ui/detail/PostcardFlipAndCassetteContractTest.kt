package com.lifecamera.app.ui.detail

import com.lifecamera.app.data.VoiceMemoStorage
import com.lifecamera.app.shaders.PostcardCottonPaperShader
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
        assertTrue(justBefore90.liftScale < 1f)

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
    fun redlineAudit_agslShaderDetailScreenAndTwoFixes() {
        // 1. Postcard cotton paper AGSL zero derivatives & TPDF & Premultiplied Alpha
        assertFalse(PostcardCottonPaperShader.SOURCE.contains("dFdx"))
        assertFalse(PostcardCottonPaperShader.SOURCE.contains("dFdy"))
        assertFalse(PostcardCottonPaperShader.SOURCE.contains("fwidth"))
        assertTrue(PostcardCottonPaperShader.SOURCE.contains("0.018"))
        assertTrue(PostcardCottonPaperShader.SOURCE.contains("half4(half3(premulRgb), half(outAlpha))"))

        // 2. Fix #1: MuseumArtworkFrame zero innerParallaxDevelopBlend
        val frameSrc = resolveProjectFile(
            "app/src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt",
        ).readText()
        assertFalse(frameSrc.contains("innerParallaxDevelopBlend"))
        assertTrue(frameSrc.contains("isDeveloping = false"))

        // 3. Fix #2: MachinedHardwareCapShader clean isotropic satin (zero diagonal bowtie slash)
        val capShaderSrc = resolveProjectFile(
            "app/src/main/java/com/lifecamera/app/shaders/MachinedHardwareCapShader.kt",
        ).readText()
        assertFalse(capShaderSrc.contains("float roughT = 0.19;"))
        assertFalse(capShaderSrc.contains("float roughB = 0.56;"))
        assertTrue(capShaderSrc.contains("float roughB = roughT;"))

        // 4. Detail screen + PostcardBackAndCassetteDeck redlines (zero fade/Crossfade, zero legacy brand)
        val detailSrc = resolveProjectFile(
            "app/src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
        ).readText()
        val backSrc = resolveProjectFile(
            "app/src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt",
        ).readText()
        for (src in listOf(detailSrc, backSrc)) {
            assertFalse(src.contains("fadeIn("))
            assertFalse(src.contains("fadeOut("))
            assertFalse(src.contains("Crossfade("))
            assertFalse(src.contains("人生相机"))
            assertFalse(src.contains("无印相机"))
            assertFalse(src.contains("PICO · 35MM"))
        }
        assertTrue(detailSrc.contains("isTrayExpanded = false"))
        assertTrue(detailSrc.contains("cameraDistance = PostcardFlipAndCassetteContract.CAMERA_DISTANCE_FACTOR"))
        assertTrue(detailSrc.contains("FrontPhotoPageCurlHint("))
        assertTrue(detailSrc.contains("PostcardBackSurface("))
        assertTrue(detailSrc.contains("audioController.stopAndReleaseAll("))

        // 5. AndroidManifest declares RECORD_AUDIO + optional microphone feature
        val manifestSrc = resolveProjectFile("app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifestSrc.contains("android.permission.RECORD_AUDIO"))
        assertTrue(manifestSrc.contains("android.hardware.microphone"))
    }
}
