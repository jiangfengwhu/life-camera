package com.lifecamera.app.ui.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Round 46 留声短片 3.0s 平台保底、0.3s 末尾余韵尾帧、暗房压制进度微光底纹与辅助行微距呼吸收口纯 JVM 单测套件：
 * 1. 验证 [VoicePostcardVideoSpec] 3.0s 最短时长保底与 0.3s（7 帧）末尾余韵尾帧（总时长、总帧数、常规帧 vs 余韵帧、卷轴停稳、LED 定格、计时定格、严格单调 PTS）；
 * 2. 验证导出完成直达分享文案（`✓ 已存 · 点此分享` / 紧凑三模块 `✓ 点此分享`）与进度文案单行零截断；
 * 3. 验证黑曜石微胶囊暖琥珀进度底纹零重组（`graphicsLayer` + `TransformOrigin(0f, 0.5f)` + `#D89D58 @ 0.22f`）与三模块辅助行间距微收反哺；
 * 4. 验证全仓红线（零新增 `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、PBR 资产总体积 `< 1.5 MB`）。
 */
class Round46VoiceVideoOutroAndConversionPolishTest {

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
    fun minDuration3sAndOutroHoldFramesSpecContract() {
        // 1. 3.0s 短视频平台 100% 兼容保底 + 0.3s 静态余韵尾帧常量
        assertEquals(3_000L, VoicePostcardVideoSpec.MIN_DURATION_MS)
        assertEquals(60_000L, VoicePostcardVideoSpec.MAX_DURATION_MS)
        assertEquals(300L, VoicePostcardVideoSpec.OUTRO_HOLD_MS)
        assertTrue(
            "余韵尾帧 LED 定格亮度须落在柔和呼吸区间内",
            VoicePostcardVideoSpec.OUTRO_HOLD_LED_ALPHA in
                VoicePostcardVideoSpec.LED_MIN_ALPHA..VoicePostcardVideoSpec.LED_MAX_ALPHA,
        )

        // 2. 超短留声夹紧至 3.0s，叠加 0.3s 余韵尾帧总时长 3.3s
        assertEquals(3_000L, VoicePostcardVideoSpec.clampDurationMs(-100L))
        assertEquals(3_000L, VoicePostcardVideoSpec.clampDurationMs(0L))
        assertEquals(3_000L, VoicePostcardVideoSpec.clampDurationMs(1_500L))
        assertEquals(3_000L, VoicePostcardVideoSpec.clampDurationMs(2_999L))
        assertEquals(3_000L, VoicePostcardVideoSpec.clampDurationMs(3_000L))
        assertEquals(3_300L, VoicePostcardVideoSpec.computeTotalVideoDurationMs(1_500L))
        assertEquals(14_300L, VoicePostcardVideoSpec.computeTotalVideoDurationMs(14_000L))
        assertEquals(60_300L, VoicePostcardVideoSpec.computeTotalVideoDurationMs(90_000L))

        // 3. 帧数精确计算（24fps 下 0.3s = 7 帧余韵尾帧）
        assertEquals(7, VoicePostcardVideoSpec.computeOutroHoldFrames())
        assertEquals(72, VoicePostcardVideoSpec.computeActiveFrames(1_500L))
        assertEquals(79, VoicePostcardVideoSpec.computeTotalFrames(1_500L))
        assertEquals(336, VoicePostcardVideoSpec.computeActiveFrames(14_000L))
        assertEquals(343, VoicePostcardVideoSpec.computeTotalFrames(14_000L))

        // 4. 遍历超短留声（1.5s → 3.0s + 0.3s）与常规留声（14.0s + 0.3s）全帧，验证单调 PTS 与余韵尾帧停稳
        for (rawDurationMs in listOf(1_500L, 14_000L)) {
            val clampedDurationMs = VoicePostcardVideoSpec.clampDurationMs(rawDurationMs)
            val activeFrames = VoicePostcardVideoSpec.computeActiveFrames(rawDurationMs)
            val outroFrames = VoicePostcardVideoSpec.computeOutroHoldFrames()
            val totalFrames = VoicePostcardVideoSpec.computeTotalFrames(rawDurationMs)
            assertEquals(activeFrames + outroFrames, totalFrames)

            var prevPtsUs = -1L
            var prevActiveLeftAngle = -1f
            var outroAnchorLeftAngle: Float? = null
            var outroAnchorRightAngle: Float? = null
            var outroCount = 0

            for (i in 0 until totalFrames) {
                val frame = VoicePostcardVideoSpec.computeFrameParams(
                    frameIndex = i,
                    totalFrames = totalFrames,
                    durationMs = rawDurationMs,
                )
                assertTrue("全片 PTS 必须严格单调递增（duration=$rawDurationMs, frame=$i）", frame.ptsUs > prevPtsUs)
                prevPtsUs = frame.ptsUs

                if (i < activeFrames) {
                    assertFalse("常规帧 isOutroHoldFrame 须为 false（frame=$i）", frame.isOutroHoldFrame)
                    assertTrue("常规帧左卷轴角度须严格递增（frame=$i）", frame.leftReelAngleDeg > prevActiveLeftAngle)
                    prevActiveLeftAngle = frame.leftReelAngleDeg
                } else {
                    outroCount++
                    assertTrue("余韵尾帧 isOutroHoldFrame 须为 true（frame=$i）", frame.isOutroHoldFrame)
                    assertEquals("余韵尾帧计时须定格在总语音时长", clampedDurationMs, frame.elapsedMs)
                    assertEquals(
                        "余韵尾帧暖琥珀 LED 须保持柔和定格亮度",
                        VoicePostcardVideoSpec.OUTRO_HOLD_LED_ALPHA,
                        frame.ledPulseAlpha,
                        0.0001f,
                    )
                    assertTrue(
                        "余韵尾帧终点角度须自然承接末常规帧不倒转",
                        frame.leftReelAngleDeg >= prevActiveLeftAngle,
                    )
                    if (outroAnchorLeftAngle == null) {
                        outroAnchorLeftAngle = frame.leftReelAngleDeg
                        outroAnchorRightAngle = frame.rightReelAngleDeg
                    } else {
                        assertEquals("所有余韵尾帧左卷轴须完全停稳在终点角度", outroAnchorLeftAngle, frame.leftReelAngleDeg, 0.0001f)
                        assertEquals("所有余韵尾帧右卷轴须完全停稳在终点角度", outroAnchorRightAngle!!, frame.rightReelAngleDeg, 0.0001f)
                    }
                    assertEquals(
                        "余韵尾帧右卷轴仍严格满足 28° + 1.07x 差速关系",
                        VoicePostcardVideoSpec.computeRightReelAngleDeg(frame.leftReelAngleDeg),
                        frame.rightReelAngleDeg,
                        0.001f,
                    )
                }

                if (i == totalFrames - 1) {
                    assertEquals("末帧 progressFraction 须收敛至 1.0f", 1.0f, frame.progressFraction, 0.0001f)
                }
            }
            assertEquals("末尾余韵尾帧数量须精确为 7 帧", 7, outroCount)
        }
    }

    @Test
    fun videoActionLabelFormatsAllPhasesAndCompactLayoutCleanly() {
        assertEquals(
            "留声短片",
            VoicePostcardVideoSpec.formatVideoActionLabel(VoiceVideoExportPhase.IDLE, 0f, compactThreeWayRow = false),
        )
        assertEquals(
            "留声短片",
            VoicePostcardVideoSpec.formatVideoActionLabel(VoiceVideoExportPhase.IDLE, 0.5f, compactThreeWayRow = true),
        )
        assertEquals(
            "生成中 0%",
            VoicePostcardVideoSpec.formatVideoActionLabel(VoiceVideoExportPhase.EXPORTING, 0f, compactThreeWayRow = true),
        )
        assertEquals(
            "生成中 42%",
            VoicePostcardVideoSpec.formatVideoActionLabel(VoiceVideoExportPhase.EXPORTING, 0.42f, compactThreeWayRow = true),
        )
        assertEquals(
            "生成中 99%",
            VoicePostcardVideoSpec.formatVideoActionLabel(VoiceVideoExportPhase.EXPORTING, 1.0f, compactThreeWayRow = false),
        )
        assertEquals(
            "生成中 0%",
            VoicePostcardVideoSpec.formatVideoActionLabel(VoiceVideoExportPhase.EXPORTING, Float.NaN, compactThreeWayRow = false),
        )

        val fullSavedLabel = VoicePostcardVideoSpec.formatVideoActionLabel(
            VoiceVideoExportPhase.SAVED,
            1f,
            compactThreeWayRow = false,
        )
        val compactSavedLabel = VoicePostcardVideoSpec.formatVideoActionLabel(
            VoiceVideoExportPhase.SAVED,
            1f,
            compactThreeWayRow = true,
        )
        assertEquals("✓ 已存 · 点此分享", fullSavedLabel)
        assertEquals("✓ 点此分享", compactSavedLabel)
        assertFalse("已存分享文案不得包含换行符", fullSavedLabel.contains('\n'))
        assertFalse("紧凑已存分享文案不得包含换行符", compactSavedLabel.contains('\n'))
        assertTrue("紧凑已存分享文案须精炼不撑爆三模块宽度", compactSavedLabel.length <= 6)
    }

    @Test
    fun amberProgressOverlayAndAuxRowBreathingStaticContracts() {
        val repoRoot = resolveRepoRoot()
        val detailSrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
        ).readText()
        val controlsSrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt",
        ).readText()
        val exporterSrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/detail/VoicePostcardVideoExporter.kt",
        ).readText()

        val overlayStart = detailSrc.indexOf("private fun ShareCardPreviewOverlay(")
        assertTrue("应存在 ShareCardPreviewOverlay 定义", overlayStart > 0)
        val overlaySlice = detailSrc.substring(overlayStart)

        // 1. 导出态暖琥珀微光进度底纹：纯 Box + graphicsLayer scaleX + TransformOrigin(0f, 0.5f) + #D89D58@0.22f
        assertTrue(
            "PbrHardwarePillButton 须提供 capOverlayContent 内层裁切插槽",
            controlsSrc.contains("capOverlayContent: (@Composable BoxScope.() -> Unit)? = null") &&
                controlsSrc.contains("capOverlayContent?.invoke(this)"),
        )
        assertTrue(
            "ShareCardPreviewOverlay 须通过 animateFloatAsState 驱动进度微光底纹",
            overlaySlice.contains("val videoExportProgressAnimState = animateFloatAsState("),
        )
        assertTrue(
            "暖琥珀进度底纹须采用 graphicsLayer scaleX + TransformOrigin(0f, 0.5f) 零重组驱动",
            overlaySlice.contains("scaleX = videoExportProgressAnimState.value.coerceIn(0f, 1f)") &&
                overlaySlice.contains("transformOrigin = TransformOrigin(0f, 0.5f)") &&
                overlaySlice.contains("Color(0xFFD89D58).copy(alpha = 0.22f)"),
        )

        // 2. 导出后直达分享引导文案与单行防截断保护
        assertTrue(
            "ShareCardPreviewOverlay 须接入 VoicePostcardVideoSpec.formatVideoActionLabel 并约束单行",
            overlaySlice.contains("VoicePostcardVideoSpec.formatVideoActionLabel(") &&
                overlaySlice.contains("overflow = TextOverflow.Ellipsis"),
        )
        assertTrue(
            "VoicePostcardVideoExporter 须以 totalVideoDurationMs 发布相册与返回成功时长",
            exporterSrc.contains("val totalVideoDurationMs = VoicePostcardVideoSpec.computeTotalVideoDurationMs(clampedDurationMs)") &&
                exporterSrc.contains("durationMs = totalVideoDurationMs"),
        )

        // 3. 06/07 三模块辅助行呼吸微收（10.dp → 8.dp）并将富余宽度反哺左侧滚花滑块（64.dp → 66.dp）
        assertTrue(
            "三模块辅助行水平间距须微收至 8.dp 并反哺左侧滚花滑块单格宽度至 66.dp",
            overlaySlice.contains("val styleTabWidthDp = if (hasCompactThreeWayAuxRow) 66.dp else 82.dp") &&
                overlaySlice.contains("val auxRowSpacingDp = if (hasCompactThreeWayAuxRow) 8.dp else 10.dp") &&
                overlaySlice.contains("Arrangement.spacedBy(auxRowSpacingDp)"),
        )
    }

    @Test
    fun globalRedLinesZeroCanvasZeroFadeAndPbrAssetBudgetUnder1500KB() {
        val repoRoot = resolveRepoRoot()
        val composeCanvasRegex = Regex("""(?<![A-Za-z0-9_])Canvas\s*\(""")
        val filesToAudit = listOf(
            "app/src/main/java/com/lifecamera/app/ui/detail/VoicePostcardVideoExporter.kt",
            "app/src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt",
            "app/src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
        )
        for (relPath in filesToAudit) {
            val content = File(repoRoot, relPath).readText()
            assertFalse("$relPath 不得包含 Compose Canvas(", composeCanvasRegex.containsMatchIn(content))
            assertFalse("$relPath 不得包含 fadeIn(", content.contains("fadeIn("))
            assertFalse("$relPath 不得包含 fadeOut(", content.contains("fadeOut("))
            assertFalse("$relPath 不得包含 Crossfade(", content.contains("Crossfade("))
        }

        // PBR 离线资产总体积红线 < 1.5 MB
        val drawableDir = File(repoRoot, "app/src/main/res/drawable-nodpi")
        val pbrFiles = drawableDir.listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?: emptyArray()
        assertTrue("drawable-nodpi 须包含 pbr_*.webp 离线烘焙资产", pbrFiles.isNotEmpty())
        val totalBytes = pbrFiles.sumOf { it.length() }
        assertTrue(
            "PBR 资产总体积须保持 < 1.5 MB（实测 ${totalBytes / 1024} KB）",
            totalBytes < 1_500_000L,
        )
    }
}
