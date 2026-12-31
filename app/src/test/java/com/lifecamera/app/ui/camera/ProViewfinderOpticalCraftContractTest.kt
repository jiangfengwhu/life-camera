package com.lifecamera.app.ui.camera

import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.tactile.AudioEnvironmentSnapshot
import com.lifecamera.app.ui.tactile.SystemRingerMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 第 71 轮 Pro 相机光学取景框精密黑曜石机加工内框、陀螺仪防眩蓝宝石镀膜微光与
 * 胶片色系瞬态光学印章契约（[ProViewfinderOpticalCraftContract]）单元测试：
 * 覆盖多画幅几何、蓝宝石镀膜 `<= 0.065f` 上限与中心 `75%` 通透守卫、
 * 胶片瞬态印章 `1100ms` 曲线单调性与连续快拨续期、`>= 45ms` 拨盘微震防抖与静音礼貌尊重、
 * `THERMAL_GUARD` 与 `NaN`/`Infinity` 防御，以及 Pico 零侵入与全仓静态红线断言。
 */
class ProViewfinderOpticalCraftContractTest {

    @Test
    fun computeProBezelOpticalSpec_supportsAllFourAspectRatiosWithValidMachinedGeometry() {
        val dimensionsByRatio = mapOf(
            CameraAspectRatio.RATIO_1_1 to (320f to 320f),
            CameraAspectRatio.RATIO_3_4 to (320f to 426.67f),
            CameraAspectRatio.RATIO_4_3 to (360f to 270f),
            CameraAspectRatio.RATIO_16_9 to (360f to 202.5f),
        )

        for ((ratio, dims) in dimensionsByRatio) {
            val (w, h) = dims
            val spec = ProViewfinderOpticalCraftContract.computeProBezelOpticalSpec(
                aspectRatio = ratio,
                viewfinderWidthDp = w,
                viewfinderHeightDp = h,
                gyroTiltX = 0.35f,
                gyroTiltY = -0.25f,
                renderTier = CraftRenderTier.ULTRA,
            )

            assertEquals(ratio, spec.aspectRatio)
            assertFalse("ULTRA 档位不应静态化", spec.isThermalStatic)
            assertEquals(
                "四角蚀刻光学基准短角标线宽必须为 0.5dp",
                ProViewfinderOpticalCraftContract.CORNER_MARK_STROKE_DP,
                spec.cornerMarkStrokeDp,
                1e-5f,
            )
            assertTrue(
                "内倒角阴影宽度应在合理区间内: ${spec.innerShadowWidthDp}",
                spec.innerShadowWidthDp in ProViewfinderOpticalCraftContract.INNER_SHADOW_MIN_DP..ProViewfinderOpticalCraftContract.INNER_SHADOW_MAX_DP,
            )
            assertTrue("内倒角阴影透明度应在克制区间内", spec.innerShadowAlpha in 0.24f..0.42f)
            assertTrue("四角短角标臂长应为正且不侵入中心构图区", spec.cornerMarkArmLengthDp in 3.5f..ProViewfinderOpticalCraftContract.CORNER_MARK_ARM_MAX_DP)
            assertTrue("中心全通透占比必须 >= 0.75f", spec.centerClearFraction >= 0.75f)
            assertTrue(
                "外缘蓝宝石掠射带宽必须 <= 0.125f",
                spec.sheenBandWidthFraction <= ProViewfinderOpticalCraftContract.MAX_PERIMETER_BAND_FRACTION,
            )
            assertTrue(
                "蓝宝石防眩镀膜最大不透明度必须严格 <= 0.065f",
                spec.sheenMaxAlpha in 0f..ProViewfinderOpticalCraftContract.MAX_SAPPHIRE_SHEEN_ALPHA,
            )
        }
    }

    @Test
    fun sapphireSheen_enforcesMaxAlphaCapAndCenter75PercentZeroOcclusion() {
        val extremeTilts = listOf(-1f, -0.7f, 0f, 0.7f, 1f, 99f, -99f)
        for (ratio in CameraAspectRatio.entries) {
            for (tier in CraftRenderTier.entries) {
                for (tx in extremeTilts) {
                    for (ty in extremeTilts) {
                        val spec = ProViewfinderOpticalCraftContract.computeProBezelOpticalSpec(
                            aspectRatio = ratio,
                            viewfinderWidthDp = 340f,
                            viewfinderHeightDp = 340f / ratio.ratioFloat,
                            gyroTiltX = tx,
                            gyroTiltY = ty,
                            renderTier = tier,
                        )
                        assertTrue(
                            "任意倾角/画幅/热档位下 sheenMaxAlpha 严禁超过 0.065f: ${spec.sheenMaxAlpha}",
                            spec.sheenMaxAlpha <= ProViewfinderOpticalCraftContract.MAX_SAPPHIRE_SHEEN_ALPHA + 1e-6f,
                        )
                        assertTrue("centerClearFraction 必须 >= 0.75f", spec.centerClearFraction >= 0.75f)

                        // 网格采样中心 75% 构图区（[0.125, 0.875] × [0.125, 0.875]）：必须严格为 0f
                        val centerSamples = listOf(0.125f, 0.25f, 0.50f, 0.75f, 0.875f)
                        for (nx in centerSamples) {
                            for (ny in centerSamples) {
                                val alpha = ProViewfinderOpticalCraftContract.sampleSapphireSheenAlphaAt(
                                    normalizedX = nx,
                                    normalizedY = ny,
                                    spec = spec,
                                )
                                assertEquals(
                                    "中心 75% 构图区 ($nx, $ny) 必须严格全通透零遮挡",
                                    0f,
                                    alpha,
                                    1e-6f,
                                )
                            }
                        }

                        // 外缘掠射点允许极克制镀膜微光，但永不超过 0.065f
                        val edgeAlpha = ProViewfinderOpticalCraftContract.sampleSapphireSheenAlphaAt(
                            normalizedX = 0.01f,
                            normalizedY = 0.50f,
                            spec = spec,
                        )
                        assertTrue("极外缘应有微弱蓝宝石掠射高光", edgeAlpha > 0f)
                        assertTrue(
                            "极外缘掠射高光严禁超过 0.065f",
                            edgeAlpha <= ProViewfinderOpticalCraftContract.MAX_SAPPHIRE_SHEEN_ALPHA + 1e-6f,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun computeProBezelOpticalSpec_staticizesUnderThermalGuardAndDefendsNonFiniteInputs() {
        val thermalA = ProViewfinderOpticalCraftContract.computeProBezelOpticalSpec(
            aspectRatio = CameraAspectRatio.RATIO_3_4,
            viewfinderWidthDp = 320f,
            viewfinderHeightDp = 426f,
            gyroTiltX = -0.95f,
            gyroTiltY = 0.88f,
            renderTier = CraftRenderTier.THERMAL_GUARD,
        )
        val thermalB = ProViewfinderOpticalCraftContract.computeProBezelOpticalSpec(
            aspectRatio = CameraAspectRatio.RATIO_3_4,
            viewfinderWidthDp = 320f,
            viewfinderHeightDp = 426f,
            gyroTiltX = 0.92f,
            gyroTiltY = -0.77f,
            renderTier = CraftRenderTier.THERMAL_GUARD,
        )
        assertTrue("THERMAL_GUARD 必须自动静态化", thermalA.isThermalStatic)
        assertEquals("THERMAL_GUARD 下不同陀螺仪倾角必须输出完全一致的静态规格", thermalA, thermalB)
        assertEquals(0f, thermalA.sheenCenterOffsetX, 1e-5f)
        assertEquals(0f, thermalA.sheenCenterOffsetY, 1e-5f)
        assertEquals(
            ProViewfinderOpticalCraftContract.STATIC_SHEEN_ANGLE_DEG,
            thermalA.sheenAngleDeg,
            1e-5f,
        )

        // NaN / Infinity / 极端负尺寸 / 零尺寸防御
        val corruptedInputs = listOf(
            Triple(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY),
            Triple(0f, -100f, Float.NaN),
            Triple(1e9f, 1e-5f, Float.POSITIVE_INFINITY),
        )
        for ((w, h, tilt) in corruptedInputs) {
            val safe = ProViewfinderOpticalCraftContract.computeProBezelOpticalSpec(
                aspectRatio = CameraAspectRatio.RATIO_16_9,
                viewfinderWidthDp = w,
                viewfinderHeightDp = h,
                gyroTiltX = tilt,
                gyroTiltY = -tilt,
                renderTier = CraftRenderTier.ULTRA,
            )
            assertTrue("innerShadowWidthDp 必须有限", safe.innerShadowWidthDp.isFinite())
            assertTrue("innerShadowAlpha 必须有限", safe.innerShadowAlpha.isFinite())
            assertTrue("cornerMarkArmLengthDp 必须有限", safe.cornerMarkArmLengthDp.isFinite())
            assertTrue("sheenMaxAlpha 必须有限且 <= 0.065f", safe.sheenMaxAlpha.isFinite() && safe.sheenMaxAlpha <= 0.065f)
            assertTrue("sheenAngleDeg 必须有限", safe.sheenAngleDeg.isFinite())
            assertTrue("centerClearFraction 必须 >= 0.75f", safe.centerClearFraction >= 0.75f)
        }
    }

    @Test
    fun filmStockToastAlpha_isMonotonicAcross1100msAndAutoDismissesCleanly() {
        assertEquals("OPTICAL RAW", ProViewfinderOpticalCraftContract.formatFilmStockStampLabel(FilmStyle.CLASSIC))
        assertEquals("PORTRA 400", ProViewfinderOpticalCraftContract.formatFilmStockStampLabel(FilmStyle.WES))
        assertEquals("CLASSIC CHROME", ProViewfinderOpticalCraftContract.formatFilmStockStampLabel(FilmStyle.FUJI))
        assertEquals("TRI-X 400", ProViewfinderOpticalCraftContract.formatFilmStockStampLabel(FilmStyle.BW))
        assertEquals("CINESTILL 800T", ProViewfinderOpticalCraftContract.formatFilmStockStampLabel("CINESTILL_800T"))

        // 负时刻与隐藏态必须严格返回 0f
        assertEquals(0f, ProViewfinderOpticalCraftContract.computeFilmStockIndicatorAlpha(-10L), 1e-6f)
        assertEquals(0f, ProViewfinderOpticalCraftContract.computeFilmStockIndicatorAlpha(FilmStockToastState.HIDDEN, 500L), 1e-6f)

        // 1. 进场段 0..140ms 严格单调非递减 0f -> 1f
        var prevEnter = -1f
        for (ms in 0L..ProViewfinderOpticalCraftContract.FILM_STOCK_TOAST_ENTER_MS step 10L) {
            val a = ProViewfinderOpticalCraftContract.computeFilmStockIndicatorAlpha(ms)
            assertTrue("进场段 ${ms}ms 透明度必须单调非递减: prev=$prevEnter, cur=$a", a >= prevEnter - 1e-6f)
            prevEnter = a
        }
        assertEquals(0f, ProViewfinderOpticalCraftContract.computeFilmStockIndicatorAlpha(0L), 1e-6f)
        assertEquals(1f, ProViewfinderOpticalCraftContract.computeFilmStockIndicatorAlpha(ProViewfinderOpticalCraftContract.FILM_STOCK_TOAST_ENTER_MS), 1e-6f)

        // 2. 驻留段 140..860ms 恒定 1f
        for (ms in ProViewfinderOpticalCraftContract.FILM_STOCK_TOAST_ENTER_MS..ProViewfinderOpticalCraftContract.FILM_STOCK_TOAST_HOLD_END_MS step 60L) {
            assertEquals("驻留段 ${ms}ms 必须恒定 1f", 1f, ProViewfinderOpticalCraftContract.computeFilmStockIndicatorAlpha(ms), 1e-6f)
        }

        // 3. 收起段 860..1100ms 严格单调非递增 1f -> 0f
        var prevExit = 2f
        for (ms in ProViewfinderOpticalCraftContract.FILM_STOCK_TOAST_HOLD_END_MS..ProViewfinderOpticalCraftContract.FILM_STOCK_TOAST_DURATION_MS step 10L) {
            val a = ProViewfinderOpticalCraftContract.computeFilmStockIndicatorAlpha(ms)
            assertTrue("收起段 ${ms}ms 透明度必须单调非递增: prev=$prevExit, cur=$a", a <= prevExit + 1e-6f)
            prevExit = a
        }

        // 4. 满 1100ms 及之后严格为 0f，绝不常驻遮挡画面
        assertEquals(0f, ProViewfinderOpticalCraftContract.computeFilmStockIndicatorAlpha(1100L), 1e-6f)
        assertEquals(0f, ProViewfinderOpticalCraftContract.computeFilmStockIndicatorAlpha(2500L), 1e-6f)
    }

    @Test
    fun filmStockToast_rapidFlickRenewsSmoothlyWithoutFlickerDrop() {
        val t0 = 10_000L
        val first = ProViewfinderOpticalCraftContract.triggerFilmStockToast(
            previousState = FilmStockToastState.HIDDEN,
            style = FilmStyle.WES,
            nowMs = t0,
        )
        assertTrue(first.isVisible)
        assertFalse(first.isRenewed)
        assertEquals("PORTRA 400", first.stockLabel)

        // 500ms 后（正处于高位驻留态）连续快拨切到 TRI-X 400
        val t1 = t0 + 500L
        val renewed = ProViewfinderOpticalCraftContract.triggerFilmStockToast(
            previousState = first,
            style = FilmStyle.BW,
            nowMs = t1,
        )
        assertTrue(renewed.isVisible)
        assertTrue("连续快拨期间必须标记为平滑续期态", renewed.isRenewed)
        assertEquals("TRI-X 400", renewed.stockLabel)
        assertEquals(first.generation + 1, renewed.generation)

        // 续期瞬间 (elapsed = 0ms) 严禁跌落至 0f 闪烁，必须保持高位平滑衔接
        val alphaAtRenewal = ProViewfinderOpticalCraftContract.computeFilmStockIndicatorAlpha(renewed, t1)
        assertTrue(
            "连续快拨续期瞬间透明度必须 >= 0.85f 杜绝闪烁，实测=$alphaAtRenewal",
            alphaAtRenewal >= ProViewfinderOpticalCraftContract.FILM_STOCK_RENEWAL_FLOOR_ALPHA,
        )
        // 原 1100ms 窗口到期（t0 + 1100ms = t1 + 600ms）时，因已续期仍应稳健可见
        assertEquals(1f, ProViewfinderOpticalCraftContract.computeFilmStockIndicatorAlpha(renewed, t0 + 1100L), 1e-6f)
        // 续期后的完整 1100ms 到期（t1 + 1100ms）后严格自动收起
        assertTrue(ProViewfinderOpticalCraftContract.isFilmStockToastExpired(renewed, t1 + 1100L))
        assertEquals(0f, ProViewfinderOpticalCraftContract.computeFilmStockIndicatorAlpha(renewed, t1 + 1100L), 1e-6f)
    }

    @Test
    fun shouldTriggerFilmStockDetent_enforces45msDebounceAndRespectsSilentMode() {
        // 首次触发允许
        assertTrue(
            ProViewfinderOpticalCraftContract.shouldTriggerFilmStockDetent(
                nowMs = 1000L,
                lastTriggerMs = Long.MIN_VALUE,
            ),
        )
        // 44ms 内连续快拨必须节流拦截（即使调用方传入更小值也严格守卫 >= 45ms）
        assertFalse(
            ProViewfinderOpticalCraftContract.shouldTriggerFilmStockDetent(
                nowMs = 1044L,
                lastTriggerMs = 1000L,
                minIntervalMs = 10L,
            ),
        )
        // 满 45ms 后放行
        assertTrue(
            ProViewfinderOpticalCraftContract.shouldTriggerFilmStockDetent(
                nowMs = 1045L,
                lastTriggerMs = 1000L,
            ),
        )
        // 静音模式下要求发声时严格拒绝
        assertFalse(
            ProViewfinderOpticalCraftContract.shouldTriggerFilmStockDetent(
                nowMs = 1200L,
                lastTriggerMs = 1000L,
                isSilentMode = true,
                requireAudibleSound = true,
            ),
        )
        // 通话中严格静默
        assertFalse(
            ProViewfinderOpticalCraftContract.shouldTriggerFilmStockDetent(
                nowMs = 1200L,
                lastTriggerMs = 1000L,
                isInCommunicationCall = true,
            ),
        )

        // 完整声学与触觉协调决策：媒体音量为 0 时音频严格关闭且增益归零，触觉按礼貌策略温柔保留
        val silentDecision = ProViewfinderOpticalCraftContract.resolveFilmStockDetentDecision(
            nowMs = 1100L,
            lastTriggerMs = 1000L,
            audioEnv = AudioEnvironmentSnapshot(
                ringerMode = SystemRingerMode.SILENT,
                mediaVolumeFraction = 0f,
                hapticsEnabledBySystem = true,
            ),
        )
        assertFalse("媒体音量为 0 时严禁播放拨盘机械声效", silentDecision.shouldTriggerAudio)
        assertEquals(0f, silentDecision.audioGain, 1e-6f)
        assertTrue("媒体音量为 0 时系统允许触觉时可温柔保留微震", silentDecision.shouldTriggerHaptic)
        assertEquals(1100L, silentDecision.nextLastTriggerMs)

        // 45ms 冷却窗内同时阻断音频与微震
        val throttledDecision = ProViewfinderOpticalCraftContract.resolveFilmStockDetentDecision(
            nowMs = 1130L,
            lastTriggerMs = 1100L,
            audioEnv = AudioEnvironmentSnapshot(ringerMode = SystemRingerMode.NORMAL),
        )
        assertFalse(throttledDecision.shouldTriggerAudio)
        assertFalse(throttledDecision.shouldTriggerHaptic)
        assertEquals(1100L, throttledDecision.nextLastTriggerMs)
    }

    @Test
    fun staticRedlineGuard_proOpticalCraftWiringAndPicoZeroIntrusion() {
        val projectRoot = locateProjectRoot()

        // 1. Pico 取景覆层严格零侵入
        val picoSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/camera/PicoCamPortableOverlay.kt").readText()
        assertFalse("Pico 取景覆层严禁引用 ProOpticalBezelOverlay", picoSrc.contains("ProOpticalBezelOverlay"))
        assertFalse("Pico 取景覆层严禁引用 ProFilmStockOpticalStamp", picoSrc.contains("ProFilmStockOpticalStamp"))
        assertFalse("Pico 取景覆层严禁引用 ProViewfinderOpticalCraftContract", picoSrc.contains("ProViewfinderOpticalCraftContract"))

        // 2. NotBoringCameraScreen 必须使用 drawWithCache 零每帧分配绘制 ProOpticalBezelOverlay 且零 Text(
        val screenSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/camera/NotBoringCameraScreen.kt").readText()
        val bezelStart = screenSrc.indexOf("internal fun ProOpticalBezelOverlay(")
        val stampStart = screenSrc.indexOf("internal fun ProFilmStockOpticalStamp(")
        assertTrue("NotBoringCameraScreen 必须实现 ProOpticalBezelOverlay 与 ProFilmStockOpticalStamp", bezelStart >= 0 && stampStart > bezelStart)
        val bezelBody = screenSrc.substring(bezelStart, stampStart)
        val stampBody = screenSrc.substring(stampStart)
        assertTrue("ProOpticalBezelOverlay 必须使用 drawWithCache 零每帧分配", bezelBody.contains("drawWithCache"))
        assertFalse("ProOpticalBezelOverlay 严禁渲染任何 Text(", bezelBody.contains("Text("))
        assertTrue("ProFilmStockOpticalStamp 必须采用 graphicsLayer { alpha }", stampBody.contains("graphicsLayer"))
        assertTrue("ProFilmStockOpticalStamp 必须启用 tnum 等宽数字", stampBody.contains("fontFeatureSettings = \"tnum\""))
        assertTrue("ProElectricPurpleLutWheel 必须接入 shouldTriggerFilmStockDetent", screenSrc.contains("shouldTriggerFilmStockDetent("))

        // 3. DualFormCameraHost 全链路接入并保留既有第 67 / 65 / 60 / 57 轮核心能力
        val hostSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        assertTrue("DualFormCameraHost 必须挂载 ProOpticalBezelOverlay", hostSrc.contains("ProOpticalBezelOverlay("))
        assertTrue("DualFormCameraHost 必须挂载 ProFilmStockOpticalStamp", hostSrc.contains("ProFilmStockOpticalStamp("))
        assertTrue("DualFormCameraHost 必须接入 triggerFilmStockToast", hostSrc.contains("triggerFilmStockToast("))
        assertTrue("DualFormCameraHost 必须保留第 67 轮镜间机械快门瞬暗覆层", hostSrc.contains("LeafShutterBlackoutOverlay("))
        assertTrue("DualFormCameraHost 必须保留第 65 轮隐形重力水平仪", hostSrc.contains("ProHorizonLevelOverlay("))

        // 4. 严禁禁用渐隐动画原语
        val contractSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/camera/ProViewfinderOpticalCraftContract.kt").readText()
        val forbiddenTokens = listOf("fade" + "In(", "fade" + "Out(", "Cross" + "fade(")
        for (token in forbiddenTokens) {
            assertFalse("ProViewfinderOpticalCraftContract 严禁使用 $token", contractSrc.contains(token))
            assertFalse("ProOpticalBezelOverlay 严禁使用 $token", bezelBody.contains(token))
            assertFalse("ProFilmStockOpticalStamp 严禁使用 $token", stampBody.contains(token))
        }
    }

    @Test
    fun proViewfinderOverlayLayoutGuaranteesZeroOverlapAcrossAllFourAspectRatios() {
        val containerWidthDp = 360f
        val containerHeightDp = 480f
        val dualModes = listOf(false, true)
        val zoomModes = listOf(false, true)

        for (ratio in CameraAspectRatio.entries) {
            val (vfW, vfH) = CameraAspectRatioContract.computeViewfinderBounds(
                containerWidthDp = containerWidthDp,
                containerHeightDp = containerHeightDp,
                ratio = ratio,
            )
            for (dual in dualModes) {
                for (zoom in zoomModes) {
                    val layout = ProViewfinderOpticalCraftContract.computeProViewfinderOverlayLayout(
                        aspectRatio = ratio,
                        viewfinderWidthDp = vfW,
                        viewfinderHeightDp = vfH,
                        isDualCameraEnabled = dual,
                        isZoomCapsuleVisible = zoom,
                        isStyleRulerVisible = true,
                    )

                    // 1. 顶部控制行（含画幅按钮）与滤镜说明刻度尺之间必须留足 >= 12dp 垂直呼吸间距且严格零重叠
                    val verticalGap = layout.styleRulerRect.topDp - layout.topLeftControlRect.bottomDp
                    assertTrue(
                        "画幅 ${ratio.id} 下顶栏画幅按钮与滤镜说明垂直间距(${verticalGap}dp)必须 >= 12dp",
                        verticalGap >= ProViewfinderOpticalCraftContract.TOP_BAR_TO_FILTER_HUD_MIN_GAP_DP - 1e-4f,
                    )
                    assertFalse(
                        "画幅 ${ratio.id} 下顶栏画幅按钮绝不可与滤镜风格刻度尺重叠",
                        layout.topLeftControlRect.overlaps(layout.styleRulerRect),
                    )
                    assertFalse(
                        "画幅 ${ratio.id} 下右上角双摄钮绝不可与滤镜风格刻度尺重叠",
                        layout.topRightDualToggleRect.overlaps(layout.styleRulerRect),
                    )

                    // 2. 胶片色系瞬态光学微印章与顶栏画幅按钮、滤镜说明刻度尺、底部曝光栏严格零重叠
                    assertFalse(
                        "画幅 ${ratio.id} 下胶片光学微印章绝不可与顶栏画幅按钮重叠",
                        layout.filmStockStampRect.overlaps(layout.topLeftControlRect),
                    )
                    assertFalse(
                        "画幅 ${ratio.id} 下胶片光学微印章绝不可与滤镜风格刻度尺重叠",
                        layout.filmStockStampRect.overlaps(layout.styleRulerRect),
                    )
                    assertFalse(
                        "画幅 ${ratio.id} 下胶片光学微印章绝不可与底部曝光参数栏重叠",
                        layout.filmStockStampRect.overlaps(layout.bottomExposureHudRect),
                    )
                }
            }
        }
    }

    private fun locateProjectRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return if (File(cwd, "app/src/main/java").exists()) cwd else cwd.parentFile ?: cwd
    }
}
