package com.lifecamera.app.ui.museum

import com.lifecamera.app.shaders.MuseumMicroCementWallShader
import com.lifecamera.app.shaders.PhotoDissolveRebuildShader
import com.lifecamera.app.ui.camera.CameraShutterCeremonyContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * 第 70 轮「美术馆展墙物理建筑工艺精雕 + 里程碑 7 全仓红线大审计」单元测试：
 * 1. `computeTrackLampApertureSpec`：顶部极边缘哑光阳极黑铝轨道与 3600K 出光口微光斑几何、水平对称性、热降级静态化与 NaN/Infinity/极端屏宽防御；
 * 2. `computeGalleryWallSpotlightFocus`：多画幅（1:1 / 3:4 / 4:3 / 16:9 / 9:16）黄金照度焦心偏移与 3D 侧卡深度投影柔和衰减单调性；
 * 3. `computeDetailWallContinuityAlpha`：首页微水泥展墙 ↔ 杂志详情页光影连贯性（零突兀亮度跳变、放大压暗、下拉回亮）；
 * 4. 源码接入校验与里程碑 7 全仓静态红线审计。
 */
class MuseumArchitectureCraftContractTest {

    private val contract = MuseumArchitectureCraftContract

    @Test
    fun trackLampApertureSpecRespectsSafeTopClearanceSymmetryAndThermalGuard() {
        // 1. 常规屏宽下：轨道位于顶部极边缘，左右居中避让状态栏时钟与系统图标
        val standard = contract.computeTrackLampApertureSpec(
            topSafeInsetDp = 36f,
            canvasWidthDp = 412f,
            swipeOffset = 0f,
            gyroTiltX = 0f,
            enableDynamicLight = true,
        )
        assertFalse(standard.isStaticThermalGuard)
        assertEquals(0f, standard.horizontalShiftDp, 1e-6f)
        assertEquals(206f, standard.apertureCenterXDp, 1e-4f)
        assertTrue("轨道起始横坐标须留白避开左上时钟", standard.railStartXDp >= 60f)
        assertTrue("轨道结束横坐标须留白避开右上系统图标", standard.railEndXDp <= 412f - 60f)
        assertTrue("轨道纵坐标须贴近顶部极边缘", standard.railTopYDp in 0.5f..4f)
        assertTrue(
            "3600K 出光口透明度须保持极克制范围",
            standard.apertureAlpha in contract.MIN_APERTURE_ALPHA..contract.MAX_APERTURE_ALPHA,
        )

        // 2. 水平镜像对称性校验（正负 swipeOffset 与 gyroTiltX 产生精确相反的横向微位移）
        for (swipe in listOf(0.2f, 0.6f, 1.0f)) {
            for (tiltX in listOf(0.15f, 0.55f, 1.0f)) {
                val pos = contract.computeTrackLampApertureSpec(
                    topSafeInsetDp = 32f,
                    canvasWidthDp = 390f,
                    swipeOffset = swipe,
                    gyroTiltX = tiltX,
                    enableDynamicLight = true,
                )
                val neg = contract.computeTrackLampApertureSpec(
                    topSafeInsetDp = 32f,
                    canvasWidthDp = 390f,
                    swipeOffset = -swipe,
                    gyroTiltX = -tiltX,
                    enableDynamicLight = true,
                )
                assertEquals(
                    "出光口横向微位移须严格水平镜像对称 (swipe=$swipe, tiltX=$tiltX)",
                    -pos.horizontalShiftDp,
                    neg.horizontalShiftDp,
                    1e-5f,
                )
                assertTrue(abs(pos.horizontalShiftDp) <= contract.MAX_APERTURE_SHIFT_DP + 1e-5f)
            }
        }

        // 3. THERMAL_GUARD 热降级静态化：无论滑动与陀螺仪如何剧烈变化，输出完全冻结且水平位移归零
        val thermalA = contract.computeTrackLampApertureSpec(
            topSafeInsetDp = 34f,
            canvasWidthDp = 400f,
            swipeOffset = 0.95f,
            gyroTiltX = -0.88f,
            enableDynamicLight = false,
        )
        val thermalB = contract.computeTrackLampApertureSpec(
            topSafeInsetDp = 34f,
            canvasWidthDp = 400f,
            swipeOffset = -0.75f,
            gyroTiltX = 0.92f,
            enableDynamicLight = false,
        )
        assertTrue("热降级态 isStaticThermalGuard 必须为 true", thermalA.isStaticThermalGuard)
        assertEquals(thermalA, thermalB)
        assertEquals(0f, thermalA.horizontalShiftDp, 1e-6f)
        assertEquals(contract.DEFAULT_STATIC_APERTURE_ALPHA, thermalA.apertureAlpha, 1e-6f)

        // 4. NaN / Infinity 与极端屏宽防御
        val extremeWidths = listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -100f, 0f, 80f, 240f, 412f, 840f, 5000f)
        for (w in extremeWidths) {
            val spec = contract.computeTrackLampApertureSpec(
                topSafeInsetDp = if (w.isFinite() && w > 0f) w * 0.1f else Float.NaN,
                canvasWidthDp = w,
                swipeOffset = Float.NaN,
                gyroTiltX = Float.POSITIVE_INFINITY,
                enableDynamicLight = true,
            )
            assertTrue(spec.railTopYDp.isFinite() && spec.railTopYDp > 0f)
            assertTrue(spec.railStartXDp.isFinite() && spec.railEndXDp.isFinite() && spec.railEndXDp > spec.railStartXDp)
            assertTrue(spec.apertureCenterXDp.isFinite() && spec.apertureCenterYDp.isFinite())
            assertTrue(spec.apertureRadiusDp in contract.MIN_APERTURE_RADIUS_DP..contract.MAX_APERTURE_RADIUS_DP)
            assertTrue(spec.coreRadiusDp in contract.MIN_CORE_RADIUS_DP..contract.MAX_CORE_RADIUS_DP)
            assertTrue(spec.apertureAlpha in contract.MIN_APERTURE_ALPHA..contract.MAX_APERTURE_ALPHA)
            assertTrue(spec.overlayHeightDp.isFinite() && spec.overlayHeightDp > 0f)
            assertEquals(0f, spec.horizontalShiftDp, 1e-6f)
        }
    }

    @Test
    fun galleryWallSpotlightFocusAdaptsToMultiAspectAndAttenuatesSideCardShadows() {
        // 1. 多画幅（9:16、3:4、1:1、4:3、16:9）焦心纵坐标与光锥展宽倍率单调递进
        val portraitTall = contract.computeGalleryWallSpotlightFocus(9f / 16f, slotOffset = 0f)
        val portrait34 = contract.computeGalleryWallSpotlightFocus(3f / 4f, slotOffset = 0f)
        val square11 = contract.computeGalleryWallSpotlightFocus(1f, slotOffset = 0f)
        val landscape43 = contract.computeGalleryWallSpotlightFocus(4f / 3f, slotOffset = 0f)
        val landscape169 = contract.computeGalleryWallSpotlightFocus(16f / 9f, slotOffset = 0f)

        assertEquals(CuratedAspectClass.PORTRAIT_TALL, portraitTall.aspectClass)
        assertEquals(CuratedAspectClass.PORTRAIT_3_4, portrait34.aspectClass)
        assertEquals(CuratedAspectClass.SQUARE_1_1, square11.aspectClass)
        assertEquals(CuratedAspectClass.LANDSCAPE_4_3, landscape43.aspectClass)
        assertEquals(CuratedAspectClass.LANDSCAPE_WIDE, landscape169.aspectClass)

        assertTrue(
            "画幅从竖幅到宽幅，射灯焦心应从偏上平滑过渡至微沉居中",
            portraitTall.focusCenterYNormalized < portrait34.focusCenterYNormalized &&
                portrait34.focusCenterYNormalized < square11.focusCenterYNormalized &&
                square11.focusCenterYNormalized < landscape43.focusCenterYNormalized &&
                landscape43.focusCenterYNormalized < landscape169.focusCenterYNormalized,
        )
        assertTrue(
            "画幅从竖幅到宽幅，射灯光锥展宽应平滑递增",
            portraitTall.focusConeSpreadScale < portrait34.focusConeSpreadScale &&
                portrait34.focusConeSpreadScale < square11.focusConeSpreadScale &&
                square11.focusConeSpreadScale < landscape43.focusConeSpreadScale &&
                landscape43.focusConeSpreadScale < landscape169.focusConeSpreadScale,
        )

        // 2. 焦点卡（slotOffset == 0f）无衰减
        assertEquals(1f, square11.sideCardAoAttenuation, 1e-6f)
        assertEquals(1f, square11.sideCardCastAlphaAttenuation, 1e-6f)
        assertEquals(1f, square11.sideCardCastSpreadMultiplier, 1e-6f)

        // 3. 3D 卡组侧卡深度投影衰减单调性与左右对称性
        val slot0 = contract.computeGalleryWallSpotlightFocus(3f / 4f, slotOffset = 0f)
        val slotHalf = contract.computeGalleryWallSpotlightFocus(3f / 4f, slotOffset = 0.5f)
        val slotOne = contract.computeGalleryWallSpotlightFocus(3f / 4f, slotOffset = 1.0f)
        val slotNegOne = contract.computeGalleryWallSpotlightFocus(3f / 4f, slotOffset = -1.0f)
        val slotTwo = contract.computeGalleryWallSpotlightFocus(3f / 4f, slotOffset = 2.0f)

        assertEquals(slotOne, slotNegOne)
        assertTrue(
            "退远侧卡贴墙 AO 接触影须单调平滑衰减",
            slot0.sideCardAoAttenuation > slotHalf.sideCardAoAttenuation &&
                slotHalf.sideCardAoAttenuation > slotOne.sideCardAoAttenuation &&
                slotOne.sideCardAoAttenuation > slotTwo.sideCardAoAttenuation,
        )
        assertTrue(
            "退远侧卡柔焦投射影透明度须单调平滑衰减",
            slot0.sideCardCastAlphaAttenuation > slotHalf.sideCardCastAlphaAttenuation &&
                slotHalf.sideCardCastAlphaAttenuation > slotOne.sideCardCastAlphaAttenuation &&
                slotOne.sideCardCastAlphaAttenuation > slotTwo.sideCardCastAlphaAttenuation,
        )
        assertTrue(
            "退远侧卡柔焦投射影羽化扩散倍率须单调递增",
            slot0.sideCardCastSpreadMultiplier < slotHalf.sideCardCastSpreadMultiplier &&
                slotHalf.sideCardCastSpreadMultiplier < slotOne.sideCardCastSpreadMultiplier &&
                slotOne.sideCardCastSpreadMultiplier < slotTwo.sideCardCastSpreadMultiplier,
        )
        assertEquals(contract.MIN_SIDE_CARD_AO_ATTENUATION, slotTwo.sideCardAoAttenuation, 1e-5f)
        assertEquals(contract.MIN_SIDE_CARD_CAST_ALPHA_ATTENUATION, slotTwo.sideCardCastAlphaAttenuation, 1e-5f)
        assertEquals(contract.MAX_SIDE_CARD_CAST_SPREAD_MULTIPLIER, slotTwo.sideCardCastSpreadMultiplier, 1e-5f)

        // 4. NaN / Infinity / 负值防御
        val nonFinite = contract.computeGalleryWallSpotlightFocus(
            photoAspectRatio = Float.NaN,
            slotOffset = Float.POSITIVE_INFINITY,
        )
        assertTrue(nonFinite.focusCenterYNormalized in contract.MIN_FOCUS_CENTER_Y..contract.MAX_FOCUS_CENTER_Y)
        assertTrue(nonFinite.focusConeSpreadScale in contract.MIN_FOCUS_SPREAD_SCALE..contract.MAX_FOCUS_SPREAD_SCALE)
        assertEquals(1f, nonFinite.sideCardAoAttenuation, 1e-6f)
        assertEquals(1f, nonFinite.sideCardCastAlphaAttenuation, 1e-6f)
        assertEquals(1f, nonFinite.sideCardCastSpreadMultiplier, 1e-6f)
    }

    @Test
    fun detailWallContinuityAlphaPreservesSmoothGalleryToDetailLighting() {
        val entryContinuity = contract.computeDetailWallContinuityAlpha(
            curatorialRetreat = 0f,
            pullDismissProgress = 0f,
            isEditing = false,
        )
        val entryDim = contract.computeDetailWallDimAmount(entryContinuity)
        val entrySpotlight = contract.computeDetailSpotlightIntensity(entryContinuity)

        assertEquals(contract.BASE_DETAIL_WALL_CONTINUITY_ALPHA, entryContinuity, 1e-6f)
        assertTrue("初入详情页展墙压暗应温和克制，避免与首页亮度断层: $entryDim", entryDim <= 0.20f)
        assertTrue("初入详情页 3600K 顶灯应平滑承接首页照度: $entrySpotlight", entrySpotlight >= 0.88f)

        // 双指放大检视时平滑退让压暗
        val zoomedContinuity = contract.computeDetailWallContinuityAlpha(
            curatorialRetreat = 1f,
            pullDismissProgress = 0f,
            isEditing = false,
        )
        assertTrue(zoomedContinuity < entryContinuity)
        assertTrue(contract.computeDetailWallDimAmount(zoomedContinuity) > entryDim)
        assertTrue(contract.computeDetailSpotlightIntensity(zoomedContinuity) < entrySpotlight)

        // 编辑态微幅收敛展墙亮度以突出排印
        val editingContinuity = contract.computeDetailWallContinuityAlpha(
            curatorialRetreat = 0f,
            pullDismissProgress = 0f,
            isEditing = true,
        )
        assertTrue(editingContinuity < entryContinuity)

        // 下拉退回画廊时平滑回升趋近首页展墙亮度
        val dismissingContinuity = contract.computeDetailWallContinuityAlpha(
            curatorialRetreat = 0f,
            pullDismissProgress = 0.85f,
            isEditing = false,
        )
        assertTrue(dismissingContinuity > entryContinuity)
        assertTrue(contract.computeDetailWallDimAmount(dismissingContinuity) < entryDim)

        // NaN / Infinity 防御
        val nanContinuity = contract.computeDetailWallContinuityAlpha(
            curatorialRetreat = Float.NaN,
            pullDismissProgress = Float.NEGATIVE_INFINITY,
            isEditing = false,
        )
        assertTrue(nanContinuity in contract.MIN_DETAIL_WALL_CONTINUITY_ALPHA..contract.MAX_DETAIL_WALL_CONTINUITY_ALPHA)
        assertTrue(contract.computeDetailWallDimAmount(Float.NaN).isFinite())
        assertTrue(contract.computeDetailSpotlightIntensity(Float.POSITIVE_INFINITY).isFinite())
    }

    @Test
    fun architectureCraftIsWiredZeroAllocAndMilestone7RedlinesHold() {
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        val frameSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()
        val wallShaderSrc = MuseumMicroCementWallShader.SOURCE

        // 1. 建筑工艺精雕接入校验
        assertTrue(
            "MuseumGalleryScreen 必须挂载 MuseumTopTrackLampApertureOverlay",
            gallerySrc.contains("MuseumTopTrackLampApertureOverlay(") &&
                gallerySrc.contains("MuseumArchitectureCraftContract.computeTrackLampApertureSpec("),
        )
        assertTrue(
            "顶部建筑射灯轨道必须使用 drawWithCache 零每帧分配",
            gallerySrc.contains("private fun MuseumTopTrackLampApertureOverlay") &&
                gallerySrc.contains(".drawWithCache {"),
        )
        assertTrue(
            "MuseumArtworkFrame 必须接入侧卡深度投影衰减",
            frameSrc.contains("MuseumArchitectureCraftContract.computeGalleryWallSpotlightFocus(") &&
                frameSrc.contains("deckSlotOffset"),
        )
        assertTrue(
            "MuseumExhibitDetailScreen 必须接入展墙光影连贯性契约",
            detailSrc.contains("MuseumArchitectureCraftContract.computeDetailWallContinuityAlpha("),
        )
        assertTrue(
            "MuseumMicroCementWallShader 必须支持多画幅焦心与光锥展宽 uniform",
            wallShaderSrc.contains("uniform float uFocusCenterY;") &&
                wallShaderSrc.contains("uniform float uFocusSpreadScale;"),
        )

        // 2. 里程碑 7 核心红线联合审计
        assertFalse("首页严禁星空顶", gallerySrc.contains("starlightHeadlinerBackground"))
        assertFalse("详情页严禁星空顶", detailSrc.contains("starlightHeadlinerBackground"))
        assertFalse("首页照片下方严禁渲染 MuseumBrassPlaque", gallerySrc.contains("MuseumBrassPlaque("))
        assertFalse("首页照片下方严禁渲染 DevelopingStarlightBadge", gallerySrc.contains("DevelopingStarlightBadge("))
        assertFalse("首页照片下方严禁残留「上滑拍一张」文案", gallerySrc.contains("上滑拍一张"))
        assertFalse("双形态相机必须彻底零白屏闪光", CameraShutterCeremonyContract.ALLOW_WHITE_SCREEN_FLASH)
        assertTrue(
            "像素针漏斗显影必须具备内窗硬件裁切",
            frameSrc.contains(".clipToBounds()") &&
                frameSrc.contains("clip = true") &&
                frameSrc.contains("shape = RectangleShape"),
        )
        assertTrue(
            "像素针漏斗显影着色器必须具备 0.018 TPDF 与 Premultiplied Alpha",
            PhotoDissolveRebuildShader.SOURCE.contains("0.018") &&
                PhotoDissolveRebuildShader.SOURCE.contains("premulRgb"),
        )
    }
}
