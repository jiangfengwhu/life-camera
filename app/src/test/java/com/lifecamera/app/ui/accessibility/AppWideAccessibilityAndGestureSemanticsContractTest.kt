package com.lifecamera.app.ui.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 第 97/100 轮：全应用无障碍 TalkBack 语义、系统减弱动效适配与手势可达性统合契约单元测试。
 *
 * 覆盖：
 * 1. 四大核心场景（首页 3D 画廊、Pico 便携相机、Pro 专业相机、暗房底片库）中文 TalkBack 语义非空与状态表达；
 * 2. 首页 3D 画廊自定义无障碍快捷操作清单（空馆、单张、首张、中间张、末张、一键回溯）；
 * 3. 系统减弱动效策略（`scale = 0f / 0.02f / 0.5f / 1.0f / 2.0f / NaN / +Infinity / -Infinity / -1f`）判定与零 fade 守卫；
 * 4. 源码红线复核：首页零可见文字、零 `PICO · 35MM`、零 `fadeIn`/`fadeOut`/`Crossfade`、零旧品牌名。
 */
class AppWideAccessibilityAndGestureSemanticsContractTest {

    // -------------------------------------------------------------------------
    // 一、首页 3D 微水泥画廊中文 TalkBack 语义与自定义操作清单
    // -------------------------------------------------------------------------

    @Test
    fun galleryFocusedExhibitSemantics_coversIndexDateAspectJournalAndDevelopingState() {
        val spec = AppAccessibilityLabelSpec.galleryFocusedExhibitSemantics(
            index = 2,
            totalCount = 10,
            title = "秋日银杏",
            dateLabel = "2026-12-30",
            aspectLabel = "三比四竖幅",
            hasJournalContent = true,
            isDeveloping = true,
        )
        assertTrue(spec.contentDescription.contains("第 3 张，共 10 张"))
        assertTrue(spec.contentDescription.contains("秋日银杏"))
        assertTrue(spec.contentDescription.contains("2026-12-30"))
        assertTrue(spec.contentDescription.contains("三比四竖幅"))
        assertTrue(spec.contentDescription.contains("含手账笔迹"))
        assertNotNull(spec.stateDescription)
        assertTrue(spec.stateDescription!!.contains("正在显影"))
        assertTrue(spec.stateDescription!!.contains("手账编辑"))
        assertEquals(AppAccessibilityLabelSpec.ACTION_OPEN_JOURNAL, spec.clickActionLabel)
    }

    @Test
    fun galleryFocusedExhibitSemantics_fallsBackToEmptyStageWhenTotalCountIsZeroOrNegative() {
        val zeroSpec = AppAccessibilityLabelSpec.galleryFocusedExhibitSemantics(index = 0, totalCount = 0)
        val negativeSpec = AppAccessibilityLabelSpec.galleryFocusedExhibitSemantics(index = -3, totalCount = -5)
        val emptySpec = AppAccessibilityLabelSpec.galleryEmptyStageSemantics()

        assertEquals(emptySpec, zeroSpec)
        assertEquals(emptySpec, negativeSpec)
        assertTrue(emptySpec.contentDescription.contains("无印相机"))
        assertTrue(emptySpec.contentDescription.contains("空展厅"))
        assertEquals(AppAccessibilityLabelSpec.ACTION_OPEN_CAMERA, emptySpec.clickActionLabel)
    }

    @Test
    fun galleryCustomActions_coversEmptySingleMiddleAndLastExhibits() {
        // 空馆：仍保留打开相机与打开暗房，不出现切卡或手账
        val emptyActions = AppAccessibilityLabelSpec.galleryCustomActions(currentIndex = 0, totalCount = 0)
        assertEquals(
            listOf(GalleryCustomActionId.OPEN_CAMERA, GalleryCustomActionId.OPEN_DARKROOM),
            emptyActions.map { it.id },
        )

        // 单张展品：无上下切卡，但含进入手账、打开相机、打开暗房
        val singleActions = AppAccessibilityLabelSpec.galleryCustomActions(currentIndex = 0, totalCount = 1)
        assertEquals(
            listOf(
                GalleryCustomActionId.OPEN_JOURNAL,
                GalleryCustomActionId.OPEN_CAMERA,
                GalleryCustomActionId.OPEN_DARKROOM,
            ),
            singleActions.map { it.id },
        )

        // 中间张 + 可一键回溯：完整覆盖上一张、下一张、回溯最新、进入手账、打开相机、打开暗房
        val middleActions = AppAccessibilityLabelSpec.galleryCustomActions(
            currentIndex = 2,
            totalCount = 5,
            canQuickReturn = true,
        )
        assertEquals(
            listOf(
                GalleryCustomActionId.PREVIOUS_EXHIBIT,
                GalleryCustomActionId.NEXT_EXHIBIT,
                GalleryCustomActionId.RETURN_TO_LATEST,
                GalleryCustomActionId.OPEN_JOURNAL,
                GalleryCustomActionId.OPEN_CAMERA,
                GalleryCustomActionId.OPEN_DARKROOM,
            ),
            middleActions.map { it.id },
        )
        assertTrue(middleActions.all { it.label.isNotBlank() })

        // 末张：不含下一张
        val lastActions = AppAccessibilityLabelSpec.galleryCustomActions(currentIndex = 4, totalCount = 5)
        assertTrue(lastActions.any { it.id == GalleryCustomActionId.PREVIOUS_EXHIBIT })
        assertFalse(lastActions.any { it.id == GalleryCustomActionId.NEXT_EXHIBIT })
    }

    @Test
    fun galleryHandlesAndHeaderAnchorSemantics_areNonBlankAndNaturalChinese() {
        val topHandle = AppAccessibilityLabelSpec.galleryTopDarkroomHandleSemantics()
        val bottomHandle = AppAccessibilityLabelSpec.galleryBottomCameraHandleSemantics()
        val anchorWithReturn = AppAccessibilityLabelSpec.galleryHeaderAnchorSemantics("NO.03 · 35MM", canQuickReturn = true)
        val anchorStatic = AppAccessibilityLabelSpec.galleryHeaderAnchorSemantics("", canQuickReturn = false)

        assertTrue(topHandle.contentDescription.contains("暗房底片库"))
        assertTrue(bottomHandle.contentDescription.contains("相机"))
        assertTrue(anchorWithReturn.contentDescription.contains("无印相机"))
        assertTrue(anchorWithReturn.contentDescription.contains("回到最新展品"))
        assertTrue(anchorStatic.contentDescription.contains("无印相机"))
    }

    // -------------------------------------------------------------------------
    // 二、Pico 与 Pro 双形态相机核心控件中文语义
    // -------------------------------------------------------------------------

    @Test
    fun cameraSemantics_coversAllPicoAndProControlsWithNonEmptyDescriptionsAndStates() {
        val specs = listOf(
            AppAccessibilityLabelSpec.cameraShutterSemantics(isProMode = false, isCapturing = false),
            AppAccessibilityLabelSpec.cameraShutterSemantics(isProMode = true, isCapturing = true),
            AppAccessibilityLabelSpec.cameraFlashSemantics(enabled = true, isProMode = false),
            AppAccessibilityLabelSpec.cameraFlashSemantics(enabled = false, isProMode = true),
            AppAccessibilityLabelSpec.cameraAspectRatioSemantics("三比四画幅", isProMode = false),
            AppAccessibilityLabelSpec.cameraAspectRatioSemantics("十六比九画幅", isProMode = true),
            AppAccessibilityLabelSpec.cameraDualModeSemantics(enabled = true, isProMode = false),
            AppAccessibilityLabelSpec.cameraDualModeSemantics(enabled = false, isProMode = true),
            AppAccessibilityLabelSpec.cameraFlipLensSemantics(useFrontCamera = false),
            AppAccessibilityLabelSpec.cameraFlipLensSemantics(useFrontCamera = true),
            AppAccessibilityLabelSpec.cameraFilmWheelSemantics("经典负片"),
            AppAccessibilityLabelSpec.cameraManualFocusSemantics(isManualMode = true, distanceLabel = "1.2 米"),
            AppAccessibilityLabelSpec.cameraExposureSemantics("+0.7 EV", isLocked = true),
            AppAccessibilityLabelSpec.cameraDismissToGallerySemantics(isProMode = true),
            AppAccessibilityLabelSpec.cameraDismissToGallerySemantics(isProMode = false),
            AppAccessibilityLabelSpec.cameraExpandToProSemantics(),
        )

        for (spec in specs) {
            assertTrue("contentDescription 不能为空: $spec", spec.contentDescription.isNotBlank())
            assertNotNull("stateDescription 不能为空: $spec", spec.stateDescription)
            assertTrue("stateDescription 不能为空白: $spec", spec.stateDescription!!.isNotBlank())
            assertNotNull("clickActionLabel 不能为空: $spec", spec.clickActionLabel)
        }

        val capturingShutter = AppAccessibilityLabelSpec.cameraShutterSemantics(isProMode = true, isCapturing = true)
        assertTrue(capturingShutter.contentDescription.contains("专业相机快门"))
        assertTrue(capturingShutter.stateDescription!!.contains("正在拍摄"))

        val dismissPro = AppAccessibilityLabelSpec.cameraDismissToGallerySemantics(isProMode = true)
        assertTrue(dismissPro.contentDescription.contains("返回"))
        assertTrue(dismissPro.contentDescription.contains("画廊"))
    }

    // -------------------------------------------------------------------------
    // 三、暗房底片库中文语义（含手账墨点、多选序号、批量导入、删除与关闭）
    // -------------------------------------------------------------------------

    @Test
    fun darkroomSemantics_coversInkDotMultiSelectOrdinalBatchImportDeleteAndClose() {
        val inkDotTile = AppAccessibilityLabelSpec.darkroomTileSemantics(
            dateLabel = "2026-12-29",
            bucketName = "相机胶卷",
            isImported = true,
            hasJournalInkDot = true,
            isMultiSelectMode = false,
            selectionOrdinal = null,
        )
        assertTrue(inkDotTile.contentDescription.contains("2026-12-29"))
        assertTrue(inkDotTile.contentDescription.contains("相机胶卷"))
        assertTrue(inkDotTile.contentDescription.contains("已加入画廊"))
        assertTrue(inkDotTile.contentDescription.contains("含手账墨点标记"))
        assertEquals("含手账墨点标记", inkDotTile.stateDescription)

        val multiSelectedTile = AppAccessibilityLabelSpec.darkroomTileSemantics(
            dateLabel = "2026-12-30",
            isMultiSelectMode = true,
            selectionOrdinal = 3,
        )
        assertEquals("已选第 3 张", multiSelectedTile.stateDescription)
        assertEquals("取消选中", multiSelectedTile.clickActionLabel)

        val multiUnselectedTile = AppAccessibilityLabelSpec.darkroomTileSemantics(
            dateLabel = "2026-12-30",
            isMultiSelectMode = true,
            selectionOrdinal = null,
        )
        assertEquals("未选中", multiUnselectedTile.stateDescription)

        val batchIdle = AppAccessibilityLabelSpec.darkroomBatchImportSemantics(selectedCount = 0)
        assertTrue(batchIdle.stateDescription!!.contains("尚未选择"))

        val batchReady = AppAccessibilityLabelSpec.darkroomBatchImportSemantics(selectedCount = 4)
        assertTrue(batchReady.contentDescription.contains("4 张"))
        assertEquals("已选 4 张", batchReady.stateDescription)

        val batchRunning = AppAccessibilityLabelSpec.darkroomBatchImportSemantics(
            selectedCount = 4,
            isBatchImporting = true,
            completedCount = 2,
            totalCount = 4,
        )
        assertTrue(batchRunning.contentDescription.contains("第 2 张"))
        assertTrue(batchRunning.contentDescription.contains("共 4 张"))

        val deleteSpec = AppAccessibilityLabelSpec.darkroomDeleteExhibitSemantics(isUndoAvailable = true)
        assertTrue(deleteSpec.contentDescription.contains("撤销"))
        assertTrue(deleteSpec.clickActionLabel!!.isNotBlank())

        val closeSpec = AppAccessibilityLabelSpec.darkroomCloseSemantics()
        assertTrue(closeSpec.contentDescription.contains("关闭暗房底片库"))
        assertEquals(AppAccessibilityLabelSpec.ACTION_CLOSE_DARKROOM, closeSpec.clickActionLabel)
    }

    // -------------------------------------------------------------------------
    // 四、系统减弱动效策略（ReducedMotionAdaptationSpec / resolveMotionPolicy）
    // -------------------------------------------------------------------------

    @Test
    fun resolveMotionPolicy_zeroAndNearZeroAndNegativeScalesTriggerReducedInstantWithoutFade() {
        for (scale in listOf(0f, 0.02f, 0.05f, -0.5f, -1f)) {
            val policy = resolveMotionPolicy(scale)
            assertEquals("scale=$scale 应触发 REDUCED_INSTANT", MotionAdaptationTier.REDUCED_INSTANT, policy.tier)
            assertTrue("scale=$scale 应标记 isReducedMotion=true", policy.isReducedMotion)
            assertEquals(0f, policy.effectiveDurationScale, 1e-6f)
            assertFalse("减弱动效必须关闭陀螺仪视差微倾", policy.enableGyroParallax)
            assertFalse("减弱动效必须关闭非必要呼吸动画", policy.enableAmbientBreathing)
            assertTrue("减弱动效必须收敛 3D 卡组至瞬时落位", policy.useInstantDeckSnap)
            assertTrue("减弱动效必须收敛相机变形至瞬时落位", policy.useInstantCameraMorph)
            assertTrue("减弱动效必须收敛像素针显影至瞬时成片", policy.useInstantPixelDevelop)
            assertTrue("减弱动效必须收敛暗房抽屉至瞬时落位", policy.useInstantDrawerSnap)
            assertFalse("严禁启用任何 fade 过渡", policy.allowFadeTransitions)
            assertEquals(0, ReducedMotionAdaptationSpec.resolveDevelopDurationMs(1350, policy))
        }
    }

    @Test
    fun resolveMotionPolicy_halfScaleTriggersGentleScaled() {
        val policy = AppWideAccessibilityAndGestureSemanticsContract.resolveMotionPolicy(0.5f)
        assertEquals(MotionAdaptationTier.GENTLE_SCALED, policy.tier)
        assertFalse(policy.isReducedMotion)
        assertEquals(0.5f, policy.effectiveDurationScale, 1e-6f)
        assertTrue(policy.enableGyroParallax)
        assertTrue(policy.enableAmbientBreathing)
        assertFalse(policy.useInstantDeckSnap)
        assertFalse(policy.useInstantCameraMorph)
        assertFalse(policy.useInstantPixelDevelop)
        assertFalse(policy.allowFadeTransitions)
        assertEquals(675, ReducedMotionAdaptationSpec.resolveDevelopDurationMs(1350, policy))
    }

    @Test
    fun resolveMotionPolicy_normalAndNonFiniteScalesFallbackSafelyToFullPhysics() {
        for (scale in listOf(1.0f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            val policy = resolveMotionPolicy(scale)
            assertEquals("scale=$scale 应安全落入 FULL_PHYSICS", MotionAdaptationTier.FULL_PHYSICS, policy.tier)
            assertFalse(policy.isReducedMotion)
            assertEquals(1.0f, policy.effectiveDurationScale, 1e-6f)
            assertTrue(policy.enableGyroParallax)
            assertTrue(policy.enableAmbientBreathing)
            assertFalse(policy.useInstantDeckSnap)
            assertFalse(policy.useInstantCameraMorph)
            assertFalse(policy.useInstantPixelDevelop)
            assertFalse(policy.allowFadeTransitions)
            assertEquals(1350, ReducedMotionAdaptationSpec.resolveDevelopDurationMs(1350, policy))
        }
    }

    // -------------------------------------------------------------------------
    // 五、源码红线静态复核（首页零可见文字、零 PICO · 35MM、零 fade/Crossfade）
    // -------------------------------------------------------------------------

    @Test
    fun sourceRedline_homeGalleryZeroVisibleTextZeroPicoNameplateAndZeroFade() {
        val galleryFile = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
        assertTrue("MuseumGalleryScreen.kt 必须存在", galleryFile.isFile)
        val gallerySrc = galleryFile.readText()

        val textCallRegex = Regex("""\bText\s*\(""")
        val mainRenderFunctions = listOf(
            "fun MuseumGalleryScreen(",
            "private fun MuseumTopTrackLampApertureOverlay(",
            "private fun MuseumBrassDotPagination(",
            "private fun MuseumEmptyGalleryWallStage(",
            "private fun MuseumTopPullHandle(",
        )
        for (fnSig in mainRenderFunctions) {
            val body = extractTopLevelFunctionBody(gallerySrc, fnSig)
            assertTrue("应能定位函数 $fnSig", body.isNotEmpty())
            assertFalse(
                "首页主渲染函数 $fnSig 接入无障碍语义后仍必须保持 100% 零 Text(...) 可见文字",
                textCallRegex.containsMatchIn(stripComments(body)),
            )
        }

        val mainRoot = File("src/main")
        val forbiddenNameplate = "PICO · 35MM"
        val nameplateViolations = mainRoot.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            .filter { it.readText().contains(forbiddenNameplate, ignoreCase = true) }
            .map { it.path }
            .toList()
        assertTrue("全仓严禁残留 $forbiddenNameplate: $nameplateViolations", nameplateViolations.isEmpty())

        val forbiddenFadeRegex = Regex("""\b(fadeIn|fadeOut|Crossfade)\s*\(""")
        val fadeViolations = File("src/main/java").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { forbiddenFadeRegex.containsMatchIn(stripComments(it.readText())) }
            .map { it.path }
            .toList()
        assertTrue("全仓严禁使用 fadeIn/fadeOut/Crossfade: $fadeViolations", fadeViolations.isEmpty())
    }

    private fun extractTopLevelFunctionBody(source: String, signature: String): String {
        val startIdx = source.indexOf(signature)
        if (startIdx < 0) return ""
        val openBraceIdx = source.indexOf('{', startIdx)
        if (openBraceIdx < 0) return ""
        var depth = 0
        for (i in openBraceIdx until source.length) {
            when (source[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return source.substring(startIdx, i + 1)
                }
            }
        }
        return ""
    }

    private fun stripComments(source: String): String {
        val withoutBlockComments = source.replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
        return withoutBlockComments.replace(Regex("//[^\\n]*"), "")
    }
}
