package com.lifecamera.app.shaders

import com.lifecamera.app.ui.museum.MuseumWallLightingContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 第 75 轮深炭灰微水泥展墙 AGSL PBR 重构单元测试：
 * 1. 校验三频真实物理高度场 `cementHeight(posPx)`（宏观批刀抹灰层 + 中频矿泥气孔与骨料层 + 高频像素级矿砂颗粒层）；
 * 2. 校验中心差分程序化三维法线扰动（`dhdx` / `dhdy` / `bumpScale`）且严格零 `dFdx`/`dFdy`/`fwidth`；
 * 3. 校验 3600K 轨道射灯 3D 掠射光 `dot(N, L)`、Oren-Nayar 粗糙漫反射、空间粗糙度 `0.76..0.95` 与 Cavity AO；
 * 4. 校验 Premultiplied Alpha、`0.018` TPDF 防色带抖动、`uPhotoBounceStrength <= 0.12` 与 `THERMAL_GUARD` 热降级简化路径。
 */
class MuseumMicroCementWallShaderTest {

    @Test
    fun shaderSourceContainsThreeFrequencyHeightfieldAndFiniteDifferenceNormalsWithoutScreenDerivatives() {
        val src = MuseumMicroCementWallShader.SOURCE

        // 严格零屏幕空间偏导函数红线（含注释）
        assertFalse("AGSL 源码严禁包含 dFdx", src.contains("dFdx"))
        assertFalse("AGSL 源码严禁包含 dFdy", src.contains("dFdy"))
        assertFalse("AGSL 源码严禁包含 fwidth", src.contains("fwidth"))

        // 三频真实物理高度场函数与三层核心组件
        assertTrue("必须包含三频高度场函数 cementHeight(float2 posPx)", src.contains("float cementHeight(float2 posPx)"))
        assertTrue("必须包含宏观批刀抹灰层 trowelPlasterFbm", src.contains("float3 trowelPlasterFbm(float2 p)"))
        assertTrue("必须包含中频矿泥气孔与骨料层 mesoAggregateAndPores", src.contains("float3 mesoAggregateAndPores(float2 posPx)"))
        assertTrue("必须包含高频像素级矿砂颗粒层 fineMineralGrit", src.contains("float3 fineMineralGrit(float2 wallPx)"))

        // 中心差分三维扰动法线计算（Finite-Difference Procedural Heightfield Normal）
        assertTrue("必须通过中心差分计算 dhdx", src.contains("dhdx = (hR - hL) / (2.0 * eps)"))
        assertTrue("必须通过中心差分计算 dhdy", src.contains("dhdy = (hU - hD) / (2.0 * eps)"))
        assertTrue("必须使用 bumpScale 构造三维扰动法线 N", src.contains("bumpScale") && src.contains("float3 N = normalize("))
    }

    @Test
    fun shaderSourceImplementsGrazingLightOrenNayarCavityAoAndThermalGuardPath() {
        val src = MuseumMicroCementWallShader.SOURCE

        // PBR 材质与掠射光物理 uniform 契约
        assertTrue("必须声明 uSurfaceRoughnessGain", src.contains("uniform float uSurfaceRoughnessGain;"))
        assertTrue("必须声明 uTrowelScale", src.contains("uniform float uTrowelScale;"))
        assertTrue("必须声明 uSpotlightZOffset", src.contains("uniform float uSpotlightZOffset;"))
        assertTrue("必须声明 uThermalGuard", src.contains("uniform float uThermalGuard;"))

        // 3D 掠射光 dot(N, L)、Oren-Nayar 粗糙漫反射、空间粗糙度 0.76..0.95 与 Cavity AO
        assertTrue("必须计算 3D 掠射光 dot(N, L)", src.contains("dot(N, L)"))
        assertTrue("必须实现 Oren-Nayar 粗糙漫反射", src.contains("orenNayar"))
        assertTrue("必须包含空间变化粗糙度 0.76..0.95", src.contains("0.76") && src.contains("0.95") && src.contains("roughness"))
        assertTrue("必须包含局部凹腔吸光 cavityAo", src.contains("cavityAo"))
        assertTrue("必须包含颗粒掠射微自阴影 grainShadowFactor", src.contains("grainShadowFactor"))
        assertTrue("必须包含 3600K 轨道射灯色温 warmTrack3600K", src.contains("warmTrack3600K"))

        // 红线守卫：<= 12% 漫反射、0.018 TPDF 抖动、Premultiplied Alpha、热降级路径
        assertTrue("必须将照片漫反射比例钳位至 <= 0.12", src.contains("clamp(uPhotoBounceStrength, 0.0, 0.12)"))
        assertTrue("必须包含 0.018 TPDF 抖动", src.contains("0.018") && src.contains("tpdfA - tpdfB"))
        assertTrue("必须严格 Premultiplied Alpha 输出", src.contains("premulRgb"))
        assertTrue("必须包含 uThermalGuard 热降级简化路径", src.contains("uThermalGuard") && src.contains("thermal < 0.5"))

        // 常量与 SDK 版本守卫
        assertEquals(33, MuseumMicroCementWallShader.MIN_AGSL_SDK_INT)
        assertEquals(0.018f, MuseumMicroCementWallShader.OLED_TPDF_DITHER_AMPLITUDE, 1e-6f)
        assertEquals(MuseumWallLightingContract.MAX_WALL_BOUNCE_RATIO, MuseumMicroCementWallShader.MAX_PHOTO_BOUNCE_RATIO, 1e-6f)
        assertFalse(MuseumMicroCementWallShader.isAgslSupported(32))
        assertTrue(MuseumMicroCementWallShader.isAgslSupported(33))
    }

    @Test
    fun compositeShaderIsUltraLightweightAndModifierUsesPrebakedTextureCacheWithDeferredGyro() {
        val compositeSrc = MuseumMicroCementWallShader.COMPOSITE_SOURCE

        // 轻量合成着色器严禁包含 dFdx/dFdy/fwidth 与重型每帧 fBM / Voronoi / 中心差分计算
        assertFalse("COMPOSITE_SOURCE 严禁包含 dFdx", compositeSrc.contains("dFdx"))
        assertFalse("COMPOSITE_SOURCE 严禁包含 dFdy", compositeSrc.contains("dFdy"))
        assertFalse("COMPOSITE_SOURCE 严禁包含 fwidth", compositeSrc.contains("fwidth"))
        assertFalse("COMPOSITE_SOURCE 严禁每帧运行重型 cementHeight", compositeSrc.contains("cementHeight"))
        assertFalse("COMPOSITE_SOURCE 严禁每帧运行重型 trowelPlasterFbm", compositeSrc.contains("trowelPlasterFbm"))
        assertFalse("COMPOSITE_SOURCE 严禁每帧运行重型 mesoAggregateAndPores", compositeSrc.contains("mesoAggregateAndPores"))

        // 轻量合成着色器必须采样预烘焙纹理并守住 <= 12% 照片漫反射、0.018 TPDF 抖动与 Premultiplied Alpha 红线
        assertTrue("COMPOSITE_SOURCE 必须采样预烘焙纹理 uBakedWall", compositeSrc.contains("uniform shader uBakedWall;") && compositeSrc.contains("uBakedWall.eval("))
        assertTrue("COMPOSITE_SOURCE 必须将照片漫反射比例钳位至 <= 0.12", compositeSrc.contains("clamp(uPhotoBounceStrength, 0.0, 0.12)"))
        assertTrue("COMPOSITE_SOURCE 必须包含 0.018 TPDF 防色带抖动", compositeSrc.contains("0.018") && compositeSrc.contains("tpdfA - tpdfB"))
        assertTrue("COMPOSITE_SOURCE 必须严格 Premultiplied Alpha 输出", compositeSrc.contains("premulRgb"))

        // 校验离线烘焙器尺寸计算与像素生成（纯 Kotlin JVM 确定性输出深炭灰像素）
        val (bakeW, bakeH) = MuseumMicroCementWallBaker.computeBakedDimensions(1080f, 2400f)
        assertTrue("烘焙宽度应为半分辨率量化值且 <= MAX_BAKED_WIDTH_PX", bakeW in 128..MuseumMicroCementWallBaker.MAX_BAKED_WIDTH_PX)
        assertTrue("烘焙高度应为半分辨率量化值且 <= MAX_BAKED_HEIGHT_PX", bakeH in 128..MuseumMicroCementWallBaker.MAX_BAKED_HEIGHT_PX)
        val samplePixels = MuseumMicroCementWallBaker.bakeStaticWallPixels(
            width = 32,
            height = 48,
        )
        assertEquals(32 * 48, samplePixels.size)
        val centerArgb = samplePixels[24 * 32 + 16]
        val centerAlpha = (centerArgb ushr 24) and 0xFF
        val centerR = (centerArgb ushr 16) and 0xFF
        assertEquals("烘焙像素 Alpha 必须为不透明 255", 255, centerAlpha)
        assertTrue("烘焙像素应为深炭灰微水泥色调（R ∈ 10..80）", centerR in 10..80)

        val ktSrc = File("src/main/java/com/lifecamera/app/shaders/MuseumMicroCementWallShader.kt").readText()
        assertTrue("必须通过 remember 缓存 RuntimeShader", ktSrc.contains("val shader = remember"))
        assertTrue("必须通过 remember(shader) 缓存 ShaderBrush", ktSrc.contains("val brush = remember(shader)"))
        assertTrue("必须使用 drawWithCache", ktSrc.contains("drawWithCache"))
        assertTrue("必须接入 MicroCementWallTextureCache 预烘焙纹理缓存", ktSrc.contains("MicroCementWallTextureCache"))
        assertTrue("必须在 Dispatchers.Default 后台线程执行离线纹理烘焙", ktSrc.contains("Dispatchers.Default"))
        assertTrue("必须通过 uBakedWall 绑定 BitmapShader", ktSrc.contains("\"uBakedWall\""))
        assertTrue("必须支持延迟读取陀螺仪 gyroTiltXProvider 避免 Composable 重组", ktSrc.contains("gyroTiltXProvider"))
    }
}
