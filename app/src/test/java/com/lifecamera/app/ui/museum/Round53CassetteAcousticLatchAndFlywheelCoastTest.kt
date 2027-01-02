package com.lifecamera.app.ui.museum

import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Round 53（Batch 14 动效与触觉物理 · 背面微缩磁带条防串音机械声学锁扣与停播 180ms 飞轮惯性滑行）纯 JVM 单元测试：
 * 1. 声学策略契约校验：播放/暂停带 VELVET_LATCH @ 0.56f、开始录音及录音态严格静音零音频触发、重录带 DIAL_TICK @ 0.46f；
 * 2. 停播飞轮惯性滑行契约校验：正常态 16f / 180ms，系统降动效态 0f 瞬停；
 * 3. 源码 graphicsLayer 延迟读值、零重组、零常驻协程与全仓工程红线校验。
 */
class Round53CassetteAcousticLatchAndFlywheelCoastTest {

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/java").isDirectory -> cwd
            File(cwd, "app/src/main/java").isDirectory -> File(cwd, "app")
            else -> cwd
        }
    }

    private fun readSource(relativePath: String): String {
        val file = File(resolveAppRoot(), relativePath)
        assertTrue("Expected source file to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    @Test
    fun acousticPolicySeparatesPlaybackLatchSilentRecordAndReRecordTick() {
        // 1. 播放态（有语音、未录音、当前未播放 -> 点击开始播放）触发 VELVET_LATCH @ 0.56f + CLICK
        val playPolicy = resolveCassettePrimaryAcousticPolicy(
            hasVoiceMemo = true,
            isRecording = false,
            isPlaying = false,
        )
        assertEquals(MechanicalSound.VELVET_LATCH, playPolicy.sound)
        assertEquals(HapticCue.CLICK, playPolicy.haptic)
        assertEquals(0.56f, playPolicy.volume, 1e-6f)

        // 2. 暂停态（有语音、未录音、当前播放中 -> 点击暂停播放）同样触发 VELVET_LATCH @ 0.56f + CLICK
        val pausePolicy = resolveCassettePrimaryAcousticPolicy(
            hasVoiceMemo = true,
            isRecording = false,
            isPlaying = true,
        )
        assertEquals(MechanicalSound.VELVET_LATCH, pausePolicy.sound)
        assertEquals(HapticCue.CLICK, pausePolicy.haptic)
        assertEquals(0.56f, pausePolicy.volume, 1e-6f)

        // 3. 开始录音态（无语音、未录音 -> 点击开始录音）严格静音零音频，仅保留 HapticCue.CLICK 防串音
        val startRecordPolicy = resolveCassettePrimaryAcousticPolicy(
            hasVoiceMemo = false,
            isRecording = false,
            isPlaying = false,
        )
        assertNull("开始录音态严禁触发任何音频，避免麦克风录进按键串音", startRecordPolicy.sound)
        assertEquals(HapticCue.CLICK, startRecordPolicy.haptic)
        assertEquals(0f, startRecordPolicy.volume, 1e-6f)

        // 4. 录音中点击停止录音态同样严格静音零音频，仅保留 HapticCue.CLICK 防尾音串音
        val stopRecordPolicy = resolveCassettePrimaryAcousticPolicy(
            hasVoiceMemo = true,
            isRecording = true,
            isPlaying = false,
        )
        assertNull("录音进行中严禁触发任何音频，避免麦克风录进停录按键声", stopRecordPolicy.sound)
        assertEquals(HapticCue.CLICK, stopRecordPolicy.haptic)
        assertEquals(0f, stopRecordPolicy.volume, 1e-6f)

        // 5. 次级重录微键触发 DIAL_TICK @ 0.46f + CLICK，与主控圆钮清晰区分音色与音量
        val reRecordPolicy = resolveCassetteReRecordAcousticPolicy()
        assertEquals(MechanicalSound.DIAL_TICK, reRecordPolicy.sound)
        assertEquals(HapticCue.CLICK, reRecordPolicy.haptic)
        assertEquals(0.46f, reRecordPolicy.volume, 1e-6f)
        assertNotEquals("重录微键与主控圆钮应区分机械音色", playPolicy.sound, reRecordPolicy.sound)
    }

    @Test
    fun flywheelStopCoastContractReturns16Deg180MsNormallyAndZeroUnderReducedMotion() {
        assertEquals(16f, CASSETTE_STOP_COAST_DEG, 1e-6f)
        assertEquals(180, CASSETTE_STOP_COAST_DURATION_MS)

        // 正常动效态：停播触发 16° 飞轮惯性滑行
        assertEquals(16f, resolveCassetteStopCoastDeltaDeg(useInstantDeckSnap = false), 1e-6f)

        // 系统降动效态：严格返回 0f 瞬停
        assertEquals(0f, resolveCassetteStopCoastDeltaDeg(useInstantDeckSnap = true), 1e-6f)
    }

    @Test
    fun sourceContractVerifiesDeferredGraphicsLayerCoastZeroRecompAndRedlines() {
        val deckSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")

        val deckStart = deckSrc.indexOf("private fun PostcardCassetteTapeDeck(")
        val primaryStart = deckSrc.indexOf("private fun CassetteStripPrimaryRoundButton(")
        val reRecordStart = deckSrc.indexOf("private fun CassetteStripReRecordMicroButton(")
        assertTrue(
            "PostcardBackAndCassetteDeck.kt 必须包含 PostcardCassetteTapeDeck 与双按键定义",
            deckStart > 0 && primaryStart > deckStart && reRecordStart > primaryStart,
        )

        val deckBody = deckSrc.substring(deckStart, primaryStart)
        val primaryBody = deckSrc.substring(primaryStart, reRecordStart)
        val reRecordBody = deckSrc.substring(reRecordStart)

        // 1. 停播飞轮惯性滑行状态与一次性 LaunchedEffect 减速契约（零常驻协程）
        assertTrue(
            "PostcardCassetteTapeDeck 必须声明 reelCoastOffsetDeg = remember { Animatable(0f) }",
            deckBody.contains("val reelCoastOffsetDeg = remember { Animatable(0f) }"),
        )
        assertTrue(
            "PostcardCassetteTapeDeck 必须在 isPlaying 由 true 转为 false 时调用 resolveCassetteStopCoastDeltaDeg 并执行 180ms FastOutSlowInEasing 一次性滑行",
            deckBody.contains("val stoppedFromPlaying = wasPlaying && !isPlaying") &&
                deckBody.contains("resolveCassetteStopCoastDeltaDeg(useInstantDeckSnap = useInstantDeckSnap)") &&
                deckBody.contains("reelCoastOffsetDeg.animateTo(") &&
                deckBody.contains("durationMillis = CASSETTE_STOP_COAST_DURATION_MS") &&
                deckBody.contains("easing = FastOutSlowInEasing"),
        )
        assertFalse(
            "停播滑行不得引入常驻 while (true) 协程循环",
            deckBody.contains("while (true)"),
        )

        // 2. 左右 16dp 微卷轴均在现有 graphicsLayer 内延迟叠加 reelCoastOffsetDeg.value（零重组）
        assertTrue(
            "左微卷轴须在 graphicsLayer 内延迟叠加 reelCoastOffsetDeg.value",
            deckBody.contains("rotationZ = reelAngleDegProvider() + reelCoastOffsetDeg.value"),
        )
        assertTrue(
            "右微卷轴须在 graphicsLayer 内延迟叠加 reelCoastOffsetDeg.value",
            deckBody.contains("computeRightReelAngleDeg(reelAngleDegProvider()) +") &&
                deckBody.contains("reelCoastOffsetDeg.value"),
        )
        assertFalse(
            "不得在组合阶段直读 reelCoastOffsetDeg.value 引发重组",
            deckBody.contains("val coastDeg = reelCoastOffsetDeg.value"),
        )

        // 3. 主控圆钮与重录微键声学锁扣接入校验
        assertTrue(
            "CassetteStripPrimaryRoundButton 必须通过 resolveCassettePrimaryAcousticPolicy 分发声学与防串音静音触觉",
            primaryBody.contains("resolveCassettePrimaryAcousticPolicy(") &&
                primaryBody.contains("tactile?.feedback(") &&
                primaryBody.contains("tactile?.haptic(acousticPolicy.haptic)"),
        )
        assertTrue(
            "CassetteStripReRecordMicroButton 必须通过 resolveCassetteReRecordAcousticPolicy 分发 DIAL_TICK 机械声学",
            reRecordBody.contains("resolveCassetteReRecordAcousticPolicy()") &&
                reRecordBody.contains("tactile?.feedback("),
        )

        // 4. 工程红线校验（零新增 Compose 绘制画布、零禁用渐隐转场、全仓 PBR 资产 < 1.5 MB）
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("PostcardBackAndCassetteDeck.kt 严禁新增 Compose 绘制画布", deckSrc.contains(forbiddenCanvas))
        assertFalse("PostcardBackAndCassetteDeck.kt 严禁使用淡入转场", deckSrc.contains(forbiddenFadeIn))
        assertFalse("PostcardBackAndCassetteDeck.kt 严禁使用淡出转场", deckSrc.contains(forbiddenFadeOut))
        assertFalse("PostcardBackAndCassetteDeck.kt 严禁使用交叉淡变", deckSrc.contains(forbiddenCrossfade))

        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全仓 PBR 总包体 (${totalPbrBytes / 1024} KB) 须严格 < 1.5 MB",
            totalPbrBytes in 1L until 1_500_000L,
        )
    }
}
