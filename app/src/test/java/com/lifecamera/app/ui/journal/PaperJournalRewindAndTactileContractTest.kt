package com.lifecamera.app.ui.journal

import com.lifecamera.app.data.PhotoExifSnapshot
import com.lifecamera.app.data.PhotoRarity
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.tactile.AudioEnvironmentSnapshot
import com.lifecamera.app.ui.tactile.AudioModeRespectContract
import com.lifecamera.app.ui.tactile.SystemRingerMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 第 84 轮：iOS Paper 全屏手账详情页三期单元测试：
 * - 双指旋转 Rewind 撤销/重做启动滞回、逆时针/顺时针步进累积、NaN/Infinity 与极端角速度防御、与贴纸选中/放大态/捏合缩放互斥仲裁；
 * - 实体画具触觉与声景防抖节流、静音/震动/免打扰/通话礼貌降载与热降级降载；
 * - 角落极简 EXIF/稀有度微胶囊异常 1mm 焦段净化、零悬孤 · 与沉浸态隐藏规则；
 * - 源码静态红线审计（零 fadeIn/fadeOut/Crossfade、零 PICO · 35MM、drawWithCache 零分配接入与全链路集成）。
 */
class PaperJournalRewindAndTactileContractTest {

    @Test
    fun rewindGestureRespectsHysteresisThresholdAndStepsCounterClockwiseUndoAndClockwiseRedo() {
        // 1. 小于 22° 启动阈值时不进入 Rewind 模式
        var state = PaperRewindGestureState.IDLE
        val smallRot = PaperRewindGestureSpec.advance(
            state = state,
            rotationDeltaDeg = -18f,
            zoomFactor = 1.0f,
            canUndo = true,
            canRedo = false,
            undoDepth = 3,
            redoDepth = 0,
        )
        assertFalse("未超过 22° 阈值不得进入 Rewind 模式", smallRot.state.isActive)
        assertEquals(0, smallRot.undoStepsToApply)
        assertEquals(0, smallRot.redoStepsToApply)
        state = smallRot.state

        // 2. 继续逆时针累积至 -26°（跨过 22° 阈值，溢出 -4°）-> 激活 Rewind 但尚未满 34° 步距
        val enterRes = PaperRewindGestureSpec.advance(
            state = state,
            rotationDeltaDeg = -8f,
            zoomFactor = 1.0f,
            canUndo = true,
            canRedo = false,
            undoDepth = 3,
            redoDepth = 0,
        )
        assertTrue("跨越 22° 后必须进入 Rewind 激活态", enterRes.state.isActive)
        assertEquals(PaperRewindDirection.UNDO, enterRes.state.direction)
        assertEquals(0, enterRes.undoStepsToApply)
        assertTrue("进入 Rewind 后必须消费指针防冲突", enterRes.shouldConsumePointer)
        state = enterRes.state

        // 3. 再逆时针旋转 -32°（连同溢出 -4° 共 -36° >= 34°）-> 触发 1 步 UNDO
        val undo1 = PaperRewindGestureSpec.advance(
            state = state,
            rotationDeltaDeg = -32f,
            zoomFactor = 1.0f,
            canUndo = true,
            canRedo = false,
            undoDepth = 3,
            redoDepth = 0,
        )
        assertEquals("累计满 34° 必须触发 1 步撤销", 1, undo1.undoStepsToApply)
        assertEquals(0, undo1.redoStepsToApply)
        assertEquals(PaperRewindDirection.UNDO, undo1.state.direction)
        state = undo1.state

        // 4. 再逆时针旋转 -34° -> 触发第 2 步 UNDO
        val undo2 = PaperRewindGestureSpec.advance(
            state = state,
            rotationDeltaDeg = -34f,
            zoomFactor = 1.0f,
            canUndo = true,
            canRedo = true,
            undoDepth = 2,
            redoDepth = 1,
        )
        assertEquals(1, undo2.undoStepsToApply)
        state = undo2.state

        // 5. 反向顺时针旋转 +40° -> 触发 1 步 REDO
        val redo1 = PaperRewindGestureSpec.advance(
            state = state,
            rotationDeltaDeg = 40f,
            zoomFactor = 1.0f,
            canUndo = true,
            canRedo = true,
            undoDepth = 1,
            redoDepth = 2,
        )
        assertEquals(0, redo1.undoStepsToApply)
        assertEquals("顺时针满 34° 必须触发 1 步重做", 1, redo1.redoStepsToApply)
        assertEquals(PaperRewindDirection.REDO, redo1.state.direction)
        state = redo1.state

        // 6. 校验弧形微指示器几何与等宽 tnum 刻度文本
        val arc = PaperRewindGestureSpec.computeArcGeometry(state = state, undoDepth = 2, redoDepth = 1)
        assertTrue(arc.isVisible)
        assertTrue("顺时针重做弧扫角应为正值", arc.sweepAngleDeg > 0f)
        assertEquals("+1", arc.labelText)
        assertTrue(arc.tickCount in 1..PaperRewindGestureSpec.ARC_MAX_TICKS)
    }

    @Test
    fun rewindGestureDefendsNaNInfinityExtremeAngularSpikesAndArbitratesConflicts() {
        // 1. 互斥仲裁：选中贴纸、画布放大 (>1.02x)、托盘收起或文字编辑时严禁激活 Rewind
        assertFalse(
            "选中贴纸/便签时禁止进入 Rewind",
            PaperRewindGestureSpec.canEngageRewind(
                selectedLayerId = "sticker_1",
                canvasScale = 1.0f,
                isDrawingEnabled = true,
            ),
        )
        assertFalse(
            "画布处于放大态时禁止进入 Rewind",
            PaperRewindGestureSpec.canEngageRewind(
                selectedLayerId = null,
                canvasScale = 1.5f,
                isDrawingEnabled = true,
            ),
        )
        assertFalse(
            "非有限画布倍率时禁止进入 Rewind",
            PaperRewindGestureSpec.canEngageRewind(
                selectedLayerId = null,
                canvasScale = Float.NaN,
                isDrawingEnabled = true,
            ),
        )
        assertFalse(
            "编辑文字或关闭绘制态时禁止进入 Rewind",
            PaperRewindGestureSpec.canEngageRewind(
                selectedLayerId = null,
                canvasScale = 1.0f,
                isDrawingEnabled = false,
            ),
        )
        assertTrue(
            "未选中图层且画布 1.0x 且处于创作态时允许进入 Rewind",
            PaperRewindGestureSpec.canEngageRewind(
                selectedLayerId = null,
                canvasScale = 1.0f,
                isDrawingEnabled = true,
            ),
        )

        // 2. 启动前若双指明显捏合缩放（>= 8%），立即礼让给放大镜缩放
        val pinchYield = PaperRewindGestureSpec.advance(
            state = PaperRewindGestureState.IDLE,
            rotationDeltaDeg = -5f,
            zoomFactor = 1.12f,
            canUndo = true,
            canRedo = false,
            undoDepth = 4,
            redoDepth = 0,
        )
        assertTrue("明显捏合缩放必须标记 abortedByZoom 礼让放大镜", pinchYield.state.abortedByZoom)
        assertFalse(pinchYield.state.isActive)
        assertFalse(pinchYield.shouldConsumePointer)

        // 3. NaN / Infinity 与单帧极端角速度跳变（如 -360°）防御
        assertEquals(0f, PaperRewindGestureSpec.sanitizeRotationDeltaDeg(Float.NaN), 0.0001f)
        assertEquals(0f, PaperRewindGestureSpec.sanitizeRotationDeltaDeg(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(0f, PaperRewindGestureSpec.sanitizeRotationDeltaDeg(Float.NEGATIVE_INFINITY), 0.0001f)
        assertEquals(
            -PaperRewindGestureSpec.MAX_SINGLE_FRAME_ROTATION_DEG,
            PaperRewindGestureSpec.sanitizeRotationDeltaDeg(-360f),
            0.0001f,
        )

        val spikeRes = PaperRewindGestureSpec.advance(
            state = PaperRewindGestureState.IDLE,
            rotationDeltaDeg = Float.NaN,
            zoomFactor = Float.POSITIVE_INFINITY,
            canUndo = true,
            canRedo = true,
            undoDepth = 5,
            redoDepth = 5,
        )
        assertFalse(spikeRes.state.isActive)
        assertEquals(0, spikeRes.undoStepsToApply)
        assertEquals(0, spikeRes.redoStepsToApply)
        assertTrue(spikeRes.state.accumulatedEntryDeg.isFinite())

        // 4. 历史栈底边界阻尼：canUndo = false 时不返回无效撤销步并标记 hitBoundary
        val atBoundary = PaperRewindGestureSpec.advance(
            state = PaperRewindGestureState(isActive = true, direction = PaperRewindDirection.UNDO),
            rotationDeltaDeg = -40f,
            canUndo = false,
            canRedo = false,
            undoDepth = 0,
            redoDepth = 0,
        )
        assertEquals(0, atBoundary.undoStepsToApply)
        assertTrue("栈底继续逆时针应触发边界阻尼标记", atBoundary.state.hitBoundary)
    }

    @Test
    fun tactileCueSpecEnforcesThrottlingSilentPolitenessAndThermalDegradation() {
        val normalPolicy = AudioModeRespectContract.resolveTactilePolicy(
            AudioEnvironmentSnapshot(
                ringerMode = SystemRingerMode.NORMAL,
                mediaVolumeFraction = 0.8f,
                hapticsEnabledBySystem = true,
            ),
        )
        val silentPolicy = AudioModeRespectContract.resolveTactilePolicy(
            AudioEnvironmentSnapshot(
                ringerMode = SystemRingerMode.SILENT,
                mediaVolumeFraction = 0.8f,
                hapticsEnabledBySystem = true,
            ),
        )
        val callPolicy = AudioModeRespectContract.resolveTactilePolicy(
            AudioEnvironmentSnapshot(
                ringerMode = SystemRingerMode.NORMAL,
                isInCommunicationCall = true,
                hapticsEnabledBySystem = true,
            ),
        )

        // 1. 常规响铃态：5 类触觉全部正常触发
        for (cue in PaperTactileCue.entries) {
            val plan = PaperTactileCueSpec.resolveDispatchPlan(
                cue = cue,
                dispatchPolicy = normalPolicy,
                renderTier = CraftRenderTier.ULTRA,
                nowMs = 1000L,
                lastTriggeredMs = 0L,
            )
            assertFalse("首次触发不应被节流: $cue", plan.isThrottled)
            assertTrue("正常态应允许触觉: $cue", plan.shouldPlayHaptic)
            assertTrue("正常态应允许声景: $cue", plan.shouldPlaySound)
            assertTrue("触觉强度应为正有限值: $cue", plan.hapticIntensity > 0f)
            assertTrue("声景增益应为正有限值: $cue", plan.soundGain > 0f)
        }

        // 2. 双指 Rewind 棘轮步进防抖节流（< 48ms 拦截，>= 48ms 放行）
        val throttledRewind = PaperTactileCueSpec.resolveDispatchPlan(
            cue = PaperTactileCue.REWIND_STEP,
            dispatchPolicy = normalPolicy,
            nowMs = 1020L,
            lastTriggeredMs = 1000L,
        )
        assertTrue("20ms 内连续 Rewind 必须被防抖节流", throttledRewind.isThrottled)
        assertFalse(throttledRewind.shouldPlayHaptic)
        assertFalse(throttledRewind.shouldPlaySound)

        val allowedRewind = PaperTactileCueSpec.resolveDispatchPlan(
            cue = PaperTactileCue.REWIND_STEP,
            dispatchPolicy = normalPolicy,
            nowMs = 1050L,
            lastTriggeredMs = 1000L,
        )
        assertFalse("超过 48ms 节流窗后应放行 Rewind 棘轮", allowedRewind.isThrottled)
        assertTrue(allowedRewind.shouldPlayHaptic)

        // 3. 系统静音模式：静默机械声景，温柔保留微触觉
        val silentPlan = PaperTactileCueSpec.resolveDispatchPlan(
            cue = PaperTactileCue.TOOL_SWITCH,
            dispatchPolicy = silentPolicy,
            nowMs = 2000L,
            lastTriggeredMs = 0L,
        )
        assertFalse("静音模式下严禁播放外放声景", silentPlan.shouldPlaySound)
        assertEquals(0f, silentPlan.soundGain, 0.0001f)
        assertTrue("静音模式下仍应温柔保留微触觉", silentPlan.shouldPlayHaptic)

        // 4. 通话态：声音与触觉双双礼貌静默
        val callPlan = PaperTactileCueSpec.resolveDispatchPlan(
            cue = PaperTactileCue.STICKER_PLACE,
            dispatchPolicy = callPolicy,
            nowMs = 3000L,
            lastTriggeredMs = 0L,
        )
        assertFalse("通话中严禁声景", callPlan.shouldPlaySound)
        assertFalse("通话中严禁触觉打扰", callPlan.shouldPlayHaptic)

        // 5. 热降级（THERMAL_GUARD）：礼貌降低触觉与声景强度
        val ultraPlan = PaperTactileCueSpec.resolveDispatchPlan(
            cue = PaperTactileCue.TRAY_TOGGLE,
            dispatchPolicy = normalPolicy,
            renderTier = CraftRenderTier.ULTRA,
            nowMs = 4000L,
            lastTriggeredMs = 0L,
        )
        val thermalPlan = PaperTactileCueSpec.resolveDispatchPlan(
            cue = PaperTactileCue.TRAY_TOGGLE,
            dispatchPolicy = normalPolicy,
            renderTier = CraftRenderTier.THERMAL_GUARD,
            nowMs = 4000L,
            lastTriggeredMs = 0L,
        )
        assertTrue(
            "热降级档位触觉强度应低于 ULTRA 档位",
            thermalPlan.hapticIntensity < ultraPlan.hapticIntensity,
        )
        assertTrue(
            "热降级档位声景增益应低于 ULTRA 档位",
            thermalPlan.soundGain < ultraPlan.soundGain,
        )
    }

    @Test
    fun cornerMetadataPillSanitizesEmulatorFocalLengthOrphanDotsAndHidesInImmersiveMode() {
        // 1. 过滤模拟器异常 1mm 焦段并严禁出现悬孤 ·
        val emulatorExif = PhotoExifSnapshot(
            focalLengthMm = "1mm",
            aperture = "f/1.8",
            shutterSpeed = "1/250s",
            iso = "ISO 100",
            cameraModel = "Pixel Emulator",
            resolution = "3024 × 4032",
        )
        val sanitized = PaperCornerMetadataPillSpec.sanitizeExifSnapshotForPill(emulatorExif)
        assertNull("模拟器异常 1mm 焦段必须被净化过滤", sanitized.focalLengthMm)
        val summary = PaperCornerMetadataPillSpec.buildExpandedExifSummary(emulatorExif)
        assertFalse("净化后的光学摘要严禁包含 1mm: $summary", summary.contains("1mm"))
        assertFalse("净化后的光学摘要严禁以悬孤 · 开头: $summary", summary.trim().startsWith("·"))
        assertFalse("净化后的光学摘要严禁以悬孤 · 结尾: $summary", summary.trim().endsWith("·"))
        assertEquals("f/1.8 · 1/250s · ISO 100", summary)

        // 2. 合法等效焦段（如 28mm）完整保留
        val realExif = PhotoExifSnapshot(
            focalLengthMm = "28mm",
            aperture = "f/2.0",
            shutterSpeed = "1/500s",
            iso = "ISO 64",
        )
        assertEquals("28mm · f/2.0 · 1/500s · ISO 64", PaperCornerMetadataPillSpec.buildExpandedExifSummary(realExif))

        // 3. 收起态紧凑微标拼装：零悬孤 ·
        assertEquals(
            "12.30 · f/1.8",
            PaperCornerMetadataPillSpec.buildCompactPillLabel("2026.12.30", emulatorExif),
        )
        assertEquals(
            "12.30",
            PaperCornerMetadataPillSpec.buildCompactPillLabel("2026.12.30", PhotoExifSnapshot()),
        )
        assertEquals(
            "f/2.0",
            PaperCornerMetadataPillSpec.buildCompactPillLabel("  ·  ", realExif),
        )
        assertEquals(
            "",
            PaperCornerMetadataPillSpec.buildCompactPillLabel(" · ", PhotoExifSnapshot()),
        )

        // 4. 稀有度微光点规格与模型构建
        val model = PaperCornerMetadataPillSpec.buildModel(
            rarity = PhotoRarity.EPIC,
            captureDateLabel = "2026.12.30",
            exifSnapshot = realExif,
            isExpanded = false,
        )
        assertEquals(6f, model.rarityDotDiameterDp, 0.001f)
        assertEquals(PhotoRarity.EPIC, model.rarity)
        assertTrue(model.accessibilityDescription.contains("史诗"))

        // 5. 沉浸态隐藏仲裁规则
        assertTrue(
            "常规创作未放大态应展示角落微胶囊",
            PaperCornerMetadataPillSpec.shouldShowPill(
                isTrayExpanded = true,
                isCanvasZoomed = false,
                isRewindActive = false,
                isEditingTextNote = false,
            ),
        )
        assertFalse(
            "沉浸态（托盘收起）必须隐藏角落微胶囊",
            PaperCornerMetadataPillSpec.shouldShowPill(
                isTrayExpanded = false,
                isCanvasZoomed = false,
                isRewindActive = false,
            ),
        )
        assertFalse(
            "画布放大态必须隐藏角落微胶囊",
            PaperCornerMetadataPillSpec.shouldShowPill(
                isTrayExpanded = true,
                isCanvasZoomed = true,
                isRewindActive = false,
            ),
        )
        assertFalse(
            "双指 Rewind 激活态必须隐藏角落微胶囊",
            PaperCornerMetadataPillSpec.shouldShowPill(
                isTrayExpanded = true,
                isCanvasZoomed = false,
                isRewindActive = true,
            ),
        )
        assertFalse(
            "文字便签编辑态必须隐藏角落微胶囊",
            PaperCornerMetadataPillSpec.shouldShowPill(
                isTrayExpanded = true,
                isCanvasZoomed = false,
                isRewindActive = false,
                isEditingTextNote = true,
            ),
        )
    }

    @Test
    fun sourceStaticAuditEnforcesZeroFadeAndFullPipelineIntegration() {
        val auditedFiles = listOf(
            "src/main/java/com/lifecamera/app/ui/journal/PaperJournalRewindAndTactileContract.kt",
            "src/main/java/com/lifecamera/app/ui/journal/PaperJournalCanvasOverlay.kt",
            "src/main/java/com/lifecamera/app/ui/journal/PaperToolTray.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "src/main/java/com/lifecamera/app/audio/TactileEngine.kt",
        )
        for (path in auditedFiles) {
            val file = File(path)
            assertTrue("源码文件必须存在: $path", file.exists())
            val src = file.readText(Charsets.UTF_8)
            assertFalse("$path 严禁使用 fadeIn(", src.contains("fadeIn("))
            assertFalse("$path 严禁使用 fadeOut(", src.contains("fadeOut("))
            assertFalse("$path 严禁使用 Crossfade(", src.contains("Crossfade("))
            assertFalse("$path 严禁出现 PICO · 35MM", src.contains("PICO · 35MM"))
        }

        val overlaySrc = File("src/main/java/com/lifecamera/app/ui/journal/PaperJournalCanvasOverlay.kt").readText()
        assertTrue("PaperJournalCanvasOverlay 必须接入 PaperRewindGestureSpec", overlaySrc.contains("PaperRewindGestureSpec.advance("))
        assertTrue("PaperJournalCanvasOverlay 必须使用 drawWithCache 零分配绘制 Rewind 弧形指示器", overlaySrc.contains("drawWithCache"))

        val tactileSrc = File("src/main/java/com/lifecamera/app/audio/TactileEngine.kt").readText()
        assertTrue("TactileEngine 必须提供 playPaperJournalCue", tactileSrc.contains("fun playPaperJournalCue("))

        val traySrc = File("src/main/java/com/lifecamera/app/ui/journal/PaperToolTray.kt").readText()
        assertTrue("PaperToolTray 必须接入 PaperTactileCue.TOOL_SWITCH", traySrc.contains("PaperTactileCue.TOOL_SWITCH"))
        assertTrue("PaperToolTray 必须接入 PaperTactileCue.INK_SELECT", traySrc.contains("PaperTactileCue.INK_SELECT"))
        assertTrue("PaperToolTray 必须接入 PaperTactileCue.STICKER_PLACE", traySrc.contains("PaperTactileCue.STICKER_PLACE"))
        assertTrue("PaperToolTray 必须接入 PaperTactileCue.TRAY_TOGGLE", traySrc.contains("PaperTactileCue.TRAY_TOGGLE"))

        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        assertTrue("MuseumExhibitDetailScreen 必须接入 PaperCornerMetadataPillSpec", detailSrc.contains("PaperCornerMetadataPillSpec"))
        assertTrue("MuseumExhibitDetailScreen 必须接入 onRewindUndo", detailSrc.contains("onRewindUndo ="))
        assertTrue("MuseumExhibitDetailScreen 必须接入 onRewindRedo", detailSrc.contains("onRewindRedo ="))
    }
}
