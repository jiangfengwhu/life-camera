package com.lifecamera.app.ui.museum

import com.lifecamera.app.shaders.MuseumMicroCementWallShader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * 第 69 轮「美术馆深炭灰微水泥展墙 + 顶部轨道射灯」纯 Kotlin 契约与红线单元测试：
 * 1. AGSL 着色器红线静态守卫（零 dFdx/dFdy/fwidth、Premultiplied Alpha、0.018 TPDF 防色带抖动、解析梯度法线、零分配缓存）；
 * 2. 3D 画框双层物理投影（贴墙 AO 接触影 + 柔焦投射影）的水平镜像对称性、范围钳位、热降级静态回退与 NaN/Infinity 防御；
 * 3. 照片主色在微水泥墙面上的 OKLab 低饱和度漫反射衰减（严格 <= 12%、高饱和/纯白/纯黑均克制高雅不发脏泛白）；
 * 4. 首页画廊与详情页彻底移除「劳斯莱斯星空顶」与星空文案的回归断言。
 */
class MuseumWallLightingContractTest {

    private val contract = MuseumWallLightingContract

    @Test
    fun microCementWallAgslShaderEnforcesAllProductionRedlines() {
        val src = MuseumMicroCementWallShader.SOURCE

        // 1. Android 13+ AGSL 严格零屏幕空间导数红线
        assertFalse("微水泥 AGSL 严禁出现 dFdx", src.contains("dFdx"))
        assertFalse("微水泥 AGSL 严禁出现 dFdy", src.contains("dFdy"))
        assertFalse("微水泥 AGSL 严禁出现 fwidth", src.contains("fwidth"))

        // 2. 必要物理 uniform 契约
        assertTrue("必须声明 uResolution", src.contains("uniform float2 uResolution;"))
        assertTrue("必须声明 uGyroTilt", src.contains("uniform float2 uGyroTilt;"))
        assertTrue("必须声明 uSwipeOffset", src.contains("uniform float uSwipeOffset;"))
        assertTrue("必须声明 uPhotoTintColor", src.contains("uniform float3 uPhotoTintColor;"))
        assertTrue("必须声明 uPhotoBounceStrength", src.contains("uniform float uPhotoBounceStrength;"))
        assertTrue("必须声明 uDimAmount", src.contains("uniform float uDimAmount;"))
        assertTrue("必须声明 uSpotlightIntensity", src.contains("uniform float uSpotlightIntensity;"))

        // 3. 解析梯度微水泥法线（多层低频抹灰云纹 + 高频细矿砂颗粒）
        assertTrue("必须包含解析梯度噪声 valueNoiseWithDeriv", src.contains("valueNoiseWithDeriv"))
        assertTrue("必须包含低频手工抹灰云纹 trowelPlasterFbm", src.contains("trowelPlasterFbm"))
        assertTrue("必须包含高频极细矿砂颗粒 fineMineralGrit", src.contains("fineMineralGrit"))

        // 4. 首尔圣水洞暖香草奶油哑光画纸基底（#FBF8F1 ~ #F5EFE4）与午后窗边自然日光
        assertTrue("必须包含 #FBF8F1 香草奶油顶部受光色 vanillaTop", src.contains("vanillaTop"))
        assertTrue("必须包含 #F5EFE4 暖奶油底部过渡色 vanillaBot", src.contains("vanillaBot"))
        assertTrue("必须包含午后窗边柔光 windowBloom", src.contains("windowBloom"))

        // 5. 照片主色漫反射严格限制 <= 0.12、0.018 TPDF 抖动与 Premultiplied Alpha 输出
        assertEquals(0.12f, MuseumMicroCementWallShader.MAX_PHOTO_BOUNCE_RATIO, 1e-6f)
        assertEquals(0.018f, MuseumMicroCementWallShader.OLED_TPDF_DITHER_AMPLITUDE, 1e-6f)
        assertEquals(33, MuseumMicroCementWallShader.MIN_AGSL_SDK_INT)
        assertTrue("着色器内必须将 uPhotoBounceStrength 钳位至 0.12", src.contains("clamp(uPhotoBounceStrength, 0.0, 0.12)"))
        assertTrue("必须包含 0.018 TPDF 防色带抖动", src.contains("0.018") && src.contains("tpdfA - tpdfB"))
        assertTrue("必须严格 Premultiplied Alpha 输出", src.contains("premulRgb"))

        // 6. 零每帧分配预烘焙纹理缓存与热降级冻结源码守卫
        val shaderFileSrc = File("src/main/java/com/lifecamera/app/shaders/MuseumMicroCementWallShader.kt").readText()
        assertTrue(
            "MuseumMicroCementWallShader 必须通过 MicroCementWallTextureCache 与 drawImage 缓存复用预烘焙微水泥纹理",
            shaderFileSrc.contains("MicroCementWallTextureCache") &&
                shaderFileSrc.contains("drawImage("),
        )
        assertTrue("必须使用 drawWithCache 避免每帧重复构造画刷", shaderFileSrc.contains("drawWithCache"))
        assertTrue("必须支持 isThermalGuard 热降级冻结陀螺仪刷新", shaderFileSrc.contains("isThermalGuard"))
        assertFalse("API < 33 必须安全降级返回 null", MuseumMicroCementWallShader.isAgslSupported(32))
        assertTrue("API 33+ 应启用 AGSL", MuseumMicroCementWallShader.isAgslSupported(33))
    }

    @Test
    fun frameWallShadowSpecMaintainsHorizontalSymmetryAndStrictClamping() {
        // 1. 水平镜像对称性校验（正负陀螺仪倾角与正负 3D 旋转角产出精确相反的水平阴影偏移）
        val tiltSamples = listOf(0.15f, 0.45f, 0.85f, 1.0f)
        val rotSamples = listOf(0f, 8f, 22f, 40f)
        for (tx in tiltSamples) {
            for (rot in rotSamples) {
                val pos = contract.computeFrameWallShadowSpec(
                    gyroTiltX = tx,
                    gyroTiltY = 0.2f,
                    cardRotationYDeg = rot,
                    enableDynamicLight = true,
                )
                val neg = contract.computeFrameWallShadowSpec(
                    gyroTiltX = -tx,
                    gyroTiltY = 0.2f,
                    cardRotationYDeg = -rot,
                    enableDynamicLight = true,
                )
                assertEquals(
                    "柔焦投射影水平偏移必须镜像对称 (tx=$tx, rot=$rot)",
                    -pos.castOffsetXDp,
                    neg.castOffsetXDp,
                    1e-5f,
                )
                assertEquals(
                    "贴墙 AO 接触影水平偏移必须镜像对称 (tx=$tx, rot=$rot)",
                    -pos.aoOffsetXDp,
                    neg.aoOffsetXDp,
                    1e-5f,
                )
                assertEquals(
                    "对称水平倾角下垂直投射影偏移应一致 (tx=$tx, rot=$rot)",
                    pos.castOffsetYDp,
                    neg.castOffsetYDp,
                    1e-5f,
                )
                assertTrue("动态耦合态 isDynamic 必须为 true", pos.isDynamic && neg.isDynamic)
            }
        }

        // 2. 零倾角/零旋转时严格水平居中、垂直向下投射
        val centered = contract.computeFrameWallShadowSpec(
            gyroTiltX = 0f,
            gyroTiltY = 0f,
            cardRotationYDeg = 0f,
            enableDynamicLight = true,
        )
        assertEquals(0f, centered.castOffsetXDp, 1e-6f)
        assertEquals(0f, centered.aoOffsetXDp, 1e-6f)
        assertTrue("顶部轨道射灯投射影必须向下偏移", centered.castOffsetYDp > 0f)
        assertTrue("贴墙 AO 接触影必须紧贴底缘向下微偏", centered.aoOffsetYDp > 0f && centered.aoOffsetYDp < centered.castOffsetYDp)

        // 3. 极端越界输入严格范围钳位校验
        val extremeInputs = listOf(-999f, -50f, -1f, 0f, 1f, 50f, 999f)
        for (gx in extremeInputs) {
            for (gy in extremeInputs) {
                for (rot in listOf(-180f, -45f, 0f, 45f, 180f)) {
                    val spec = contract.computeFrameWallShadowSpec(
                        gyroTiltX = gx,
                        gyroTiltY = gy,
                        cardRotationYDeg = rot,
                        spotlightAngleDeg = if (gx > 0f) 120f else -30f,
                        enableDynamicLight = true,
                    )
                    assertShadowSpecInValidRange(spec)
                }
            }
        }
    }

    @Test
    fun frameWallShadowSpecHandlesThermalGuardAndNonFiniteInputsSafely() {
        // 1. THERMAL_GUARD 静态回退：无论陀螺仪与旋转角如何变化，均冻结为静态居中投影
        val staticA = contract.computeFrameWallShadowSpec(
            gyroTiltX = 0.9f,
            gyroTiltY = -0.8f,
            cardRotationYDeg = 35f,
            enableDynamicLight = false,
        )
        val staticB = contract.computeFrameWallShadowSpec(
            gyroTiltX = -0.7f,
            gyroTiltY = 0.6f,
            cardRotationYDeg = -28f,
            enableDynamicLight = false,
        )
        assertFalse("热降级态 isDynamic 必须为 false", staticA.isDynamic)
        assertEquals(staticA, staticB)
        assertEquals(contract.STATIC_WALL_SHADOW_SPEC, staticA)
        assertEquals(0f, staticA.castOffsetXDp, 1e-6f)
        assertEquals(0f, staticA.aoOffsetXDp, 1e-6f)

        // 2. NaN / +Infinity / -Infinity 全面防御
        val nonFiniteSpec = contract.computeFrameWallShadowSpec(
            gyroTiltX = Float.NaN,
            gyroTiltY = Float.POSITIVE_INFINITY,
            cardRotationYDeg = Float.NEGATIVE_INFINITY,
            spotlightAngleDeg = Float.NaN,
            enableDynamicLight = true,
        )
        assertShadowSpecInValidRange(nonFiniteSpec)
        assertEquals(0f, nonFiniteSpec.castOffsetXDp, 1e-6f)
        assertEquals(0f, nonFiniteSpec.aoOffsetXDp, 1e-6f)
        assertEquals(0f, contract.computeClampedWallSwipeOffset(Float.NaN), 1e-6f)
        assertEquals(0f, contract.computeClampedWallSwipeOffset(Float.POSITIVE_INFINITY), 1e-6f)
        assertEquals(1f, contract.computeClampedWallSwipeOffset(10f), 1e-6f)
        assertEquals(-1f, contract.computeClampedWallSwipeOffset(-10f), 1e-6f)
    }

    @Test
    fun wallPhotoBounceTintAttenuatesExtremeColorsAndEnforcesTwelvePercentCap() {
        // 1. 无照片或 null 必须安全归零
        assertEquals(0f, contract.computeWallPhotoBounceTint(null, hasPhoto = true).bounceRatio, 1e-6f)
        assertEquals(0f, contract.computeWallPhotoBounceTint(0xFFFF0000.toInt(), hasPhoto = false).bounceRatio, 1e-6f)
        assertEquals(0f, contract.computeWallPhotoBounceTint(0xFF00FF00.toInt(), hasPhoto = true, maxBounceRatio = 0f).bounceRatio, 1e-6f)

        // 2. 极端高饱和霓虹色、纯白、纯黑与超界 maxBounceRatio / NaN 防御
        val extremeColors = listOf(
            0xFFFF0000.toInt(), // 纯霓虹红
            0xFF00FF00.toInt(), // 纯荧光绿
            0xFF0000FF.toInt(), // 纯电光蓝
            0xFFFF00FF.toInt(), // 纯品红
            0xFFFFFF00.toInt(), // 纯荧光黄
            0xFFFFFFFF.toInt(), // 纯白
            0xFF000000.toInt(), // 纯黑
            0xFF808080.toInt(), // 中性灰
        )
        for (argb in extremeColors) {
            val rawOklab = AmbientAuraInterpolationContract.argbToOklab(argb)
            val rawChroma = kotlin.math.sqrt(rawOklab.a * rawOklab.a + rawOklab.b * rawOklab.b)

            val tint = contract.computeWallPhotoBounceTint(
                photoDominantArgb = argb,
                hasPhoto = true,
                maxBounceRatio = 0.85f, // 故意传入远超 12% 的越界值
            )
            assertTrue(
                "墙面漫反射比例必须严格 <= 12%: ${tint.bounceRatio}",
                tint.bounceRatio in 0f..contract.MAX_WALL_BOUNCE_RATIO,
            )
            assertTrue(
                "OKLab 衰减后彩度必须严格 <= ${contract.MAX_BOUNCE_OKLAB_CHROMA}: ${tint.attenuatedChroma}",
                tint.attenuatedChroma <= contract.MAX_BOUNCE_OKLAB_CHROMA + 1e-4f,
            )
            if (rawChroma > 0.08f) {
                assertTrue(
                    "高饱和照片彩度必须被显著衰减 (raw=$rawChroma, attenuated=${tint.attenuatedChroma})",
                    tint.attenuatedChroma < rawChroma * 0.50f,
                )
            }
            val outOklab = AmbientAuraInterpolationContract.argbToOklab(tint.tintArgb)
            assertTrue(
                "衰减后明度必须控制在哑光温润区间避免泛白或发脏: ${outOklab.l}",
                outOklab.l in (contract.MIN_BOUNCE_OKLAB_LIGHTNESS - 0.03f)..(contract.MAX_BOUNCE_OKLAB_LIGHTNESS + 0.03f),
            )
            assertTrue(tint.red in 0f..1f && tint.green in 0f..1f && tint.blue in 0f..1f)

            // NaN / Infinity maxBounceRatio 防御
            val nanTint = contract.computeWallPhotoBounceTint(argb, hasPhoto = true, maxBounceRatio = Float.NaN)
            assertTrue(nanTint.bounceRatio in 0f..contract.MAX_WALL_BOUNCE_RATIO)
            val infTint = contract.computeWallPhotoBounceTint(argb, hasPhoto = true, maxBounceRatio = Float.POSITIVE_INFINITY)
            assertTrue(infTint.bounceRatio in 0f..contract.MAX_WALL_BOUNCE_RATIO)
        }
    }

    @Test
    fun galleryAndDetailScreensRemoveStarlightHeadlinerAndWireMicroCementWall() {
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        val frameSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()

        // 1. 首页画廊已彻底停用并移除星空顶、旧版霓虹光晕与 STARLIGHT GALLERY 星空字样
        assertFalse(
            "MuseumGalleryScreen 严禁再调用 starlightHeadlinerBackground",
            gallerySrc.contains("starlightHeadlinerBackground"),
        )
        assertFalse(
            "MuseumGalleryScreen 严禁再调用 photoAmbientAuraOverlay",
            gallerySrc.contains("photoAmbientAuraOverlay"),
        )
        assertFalse(
            "MuseumGalleryScreen 严禁再残留 STARLIGHT GALLERY 星空字样",
            gallerySrc.contains("STARLIGHT GALLERY", ignoreCase = true),
        )
        assertTrue(
            "MuseumGalleryScreen 必须接入 museumMicroCementWallBackground",
            gallerySrc.contains(".museumMicroCementWallBackground("),
        )
        assertTrue(
            "MuseumGalleryScreen 必须通过 MuseumWallLightingContract.computeWallPhotoBounceTint 计算墙面漫反射",
            gallerySrc.contains("MuseumWallLightingContract.computeWallPhotoBounceTint("),
        )
        assertTrue(
            "MuseumGalleryScreen 空态必须使用当代美术馆空挂画位组件 MuseumEmptyGalleryWallStage",
            gallerySrc.contains("MuseumEmptyGalleryWallStage("),
        )

        // 2. 展品详情页深背景已彻底移除星空顶并切换为深炭灰微水泥展墙
        assertFalse(
            "MuseumExhibitDetailScreen 严禁再调用 starlightHeadlinerBackground",
            detailSrc.contains("starlightHeadlinerBackground"),
        )
        assertTrue(
            "MuseumExhibitDetailScreen 必须接入 museumMicroCementWallBackground",
            detailSrc.contains(".museumMicroCementWallBackground("),
        )

        // 3. 3D 画框背后挂载 MuseumWallLightingContract.computeFrameWallShadowSpec + drawWithCache 零每帧分配
        assertTrue(
            "MuseumArtworkFrame 必须调用 MuseumWallLightingContract.computeFrameWallShadowSpec",
            frameSrc.contains("MuseumWallLightingContract.computeFrameWallShadowSpec("),
        )
        assertTrue(
            "MuseumArtworkFrame 墙面双层物理投影必须使用 drawWithCache 并在绘制阶段计算 wallShadowSpec",
            frameSrc.contains(".drawWithCache {") && frameSrc.contains("computeFrameWallShadowSpec("),
        )

        assertTrue(
            "MuseumGalleryScreen 必须通过 MuseumWallLightingContract.computeMicroCementWallMaterialSpec 计算微水泥材质规格",
            gallerySrc.contains("MuseumWallLightingContract.computeMicroCementWallMaterialSpec("),
        )
        assertTrue(
            "MuseumExhibitDetailScreen 必须通过 MuseumWallLightingContract.computeMicroCementWallMaterialSpec 计算微水泥材质规格",
            detailSrc.contains("MuseumWallLightingContract.computeMicroCementWallMaterialSpec("),
        )

        // 4. 严禁 fadeIn/fadeOut/Crossfade 红线保持洁净
        assertFalse(gallerySrc.contains("fadeIn(") || gallerySrc.contains("fadeOut(") || gallerySrc.contains("Crossfade("))
        assertFalse(detailSrc.contains("fadeIn(") || detailSrc.contains("fadeOut(") || detailSrc.contains("Crossfade("))
    }

    @Test
    fun microCementWallMaterialSpecIsDeterministicAndSafeAcrossNormalThermalGuardAndNonFiniteBounds() {
        // 1. 正常渲染态默认参数与区间校验
        val normalDefault = contract.computeMicroCementWallMaterialSpec()
        assertEquals(contract.DEFAULT_WALL_MATERIAL_SPEC, normalDefault)
        assertFalse(normalDefault.isThermalGuard)
        assertEquals(0.76f, normalDefault.minRoughness, 1e-6f)
        assertEquals(0.95f, normalDefault.maxRoughness, 1e-6f)
        assertMaterialSpecInValidRange(normalDefault)

        // 2. THERMAL_GUARD 热降级态确定性简化参数校验（仍保持清晰可见粗糙度增益）
        val thermalA = contract.computeMicroCementWallMaterialSpec(
            surfaceRoughnessGain = 1.40f,
            trowelScale = contract.DEFAULT_TROWEL_SCALE,
            spotlightZOffset = 0.20f,
            isThermalGuard = true,
        )
        val thermalB = contract.computeMicroCementWallMaterialSpec(
            surfaceRoughnessGain = 0.60f,
            trowelScale = contract.DEFAULT_TROWEL_SCALE,
            spotlightZOffset = 0.50f,
            isThermalGuard = true,
        )
        assertTrue(thermalA.isThermalGuard && thermalB.isThermalGuard)
        assertEquals(contract.THERMAL_GUARD_WALL_MATERIAL_SPEC, thermalA)
        assertEquals(thermalA, thermalB)
        assertTrue("热降级态粗糙度增益应保持可见砂感 (> 0.8f)", thermalA.surfaceRoughnessGain > 0.8f)
        assertMaterialSpecInValidRange(thermalA)

        // 3. NaN / +Infinity / -Infinity / 极端越界输入安全钳位与确定性校验
        val nonFiniteNormal = contract.computeMicroCementWallMaterialSpec(
            surfaceRoughnessGain = Float.NaN,
            trowelScale = Float.POSITIVE_INFINITY,
            spotlightZOffset = Float.NEGATIVE_INFINITY,
            isThermalGuard = false,
        )
        assertEquals(contract.DEFAULT_WALL_MATERIAL_SPEC, nonFiniteNormal)
        assertMaterialSpecInValidRange(nonFiniteNormal)

        val nonFiniteThermal = contract.computeMicroCementWallMaterialSpec(
            surfaceRoughnessGain = Float.NaN,
            trowelScale = Float.NaN,
            spotlightZOffset = Float.POSITIVE_INFINITY,
            isThermalGuard = true,
        )
        assertEquals(contract.THERMAL_GUARD_WALL_MATERIAL_SPEC, nonFiniteThermal)
        assertMaterialSpecInValidRange(nonFiniteThermal)

        val extremeLow = contract.computeMicroCementWallMaterialSpec(
            surfaceRoughnessGain = -100f,
            trowelScale = -50f,
            spotlightZOffset = -10f,
            isThermalGuard = false,
        )
        assertEquals(contract.MIN_SURFACE_ROUGHNESS_GAIN, extremeLow.surfaceRoughnessGain, 1e-6f)
        assertEquals(contract.MIN_TROWEL_SCALE, extremeLow.trowelScale, 1e-6f)
        assertEquals(contract.MIN_SPOTLIGHT_Z_OFFSET, extremeLow.spotlightZOffset, 1e-6f)
        assertMaterialSpecInValidRange(extremeLow)

        val extremeHigh = contract.computeMicroCementWallMaterialSpec(
            surfaceRoughnessGain = 999f,
            trowelScale = 999f,
            spotlightZOffset = 999f,
            isThermalGuard = false,
        )
        assertEquals(contract.MAX_SURFACE_ROUGHNESS_GAIN, extremeHigh.surfaceRoughnessGain, 1e-6f)
        assertEquals(contract.MAX_TROWEL_SCALE, extremeHigh.trowelScale, 1e-6f)
        assertEquals(contract.MAX_SPOTLIGHT_Z_OFFSET, extremeHigh.spotlightZOffset, 1e-6f)
        assertMaterialSpecInValidRange(extremeHigh)
    }

    private fun assertMaterialSpecInValidRange(spec: MicroCementWallMaterialSpec) {
        assertTrue(
            spec.surfaceRoughnessGain.isFinite() &&
                spec.surfaceRoughnessGain in contract.MIN_SURFACE_ROUGHNESS_GAIN..contract.MAX_SURFACE_ROUGHNESS_GAIN,
        )
        assertTrue(
            spec.trowelScale.isFinite() &&
                spec.trowelScale in contract.MIN_TROWEL_SCALE..contract.MAX_TROWEL_SCALE,
        )
        assertTrue(
            spec.spotlightZOffset.isFinite() &&
                spec.spotlightZOffset in contract.MIN_SPOTLIGHT_Z_OFFSET..contract.MAX_SPOTLIGHT_Z_OFFSET,
        )
        assertTrue(spec.minRoughness in 0.70f..0.85f && spec.maxRoughness in 0.90f..1.0f)
        assertTrue(spec.minRoughness < spec.maxRoughness)
    }

    private fun assertShadowSpecInValidRange(spec: FrameWallShadowSpec) {
        assertTrue(spec.aoOffsetXDp.isFinite() && abs(spec.aoOffsetXDp) <= contract.MAX_AO_OFFSET_X_DP + 1e-5f)
        assertTrue(spec.aoOffsetYDp.isFinite() && spec.aoOffsetYDp in contract.MIN_AO_OFFSET_Y_DP..contract.MAX_AO_OFFSET_Y_DP)
        assertTrue(spec.aoSpreadDp.isFinite() && spec.aoSpreadDp in contract.MIN_AO_SPREAD_DP..contract.MAX_AO_SPREAD_DP)
        assertTrue(spec.aoAlpha.isFinite() && spec.aoAlpha in contract.MIN_AO_ALPHA..contract.MAX_AO_ALPHA)
        assertTrue(spec.castOffsetXDp.isFinite() && abs(spec.castOffsetXDp) <= contract.MAX_CAST_OFFSET_X_DP + 1e-5f)
        assertTrue(spec.castOffsetYDp.isFinite() && spec.castOffsetYDp in contract.MIN_CAST_OFFSET_Y_DP..contract.MAX_CAST_OFFSET_Y_DP)
        assertTrue(spec.castSpreadXDp.isFinite() && spec.castSpreadXDp in contract.MIN_CAST_SPREAD_X_DP..contract.MAX_CAST_SPREAD_X_DP)
        assertTrue(spec.castSpreadYDp.isFinite() && spec.castSpreadYDp in contract.MIN_CAST_SPREAD_Y_DP..contract.MAX_CAST_SPREAD_Y_DP)
        assertTrue(spec.castAlpha.isFinite() && spec.castAlpha in contract.MIN_CAST_ALPHA..contract.MAX_CAST_ALPHA)
        assertTrue(spec.castSoftLayers >= 1)
    }
}
