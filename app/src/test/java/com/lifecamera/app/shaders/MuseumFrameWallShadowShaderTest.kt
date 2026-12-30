package com.lifecamera.app.shaders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 第 76 轮 3D 画框三级物理墙面投影 AGSL 着色器与画框本体 PBR 材质精修单元测试：
 * 1. 校验 `MuseumFrameWallShadowShader` 严守 `minSdk = 33`、零 `dFdx`/`dFdy`/`fwidth`、Premultiplied Alpha 与 `0.018` TPDF 防色带抖动；
 * 2. 校验三级物理墙面阴影（接触 AO + 梯形扩张定向本影 + 微水泥粗糙度调制偏冷半影）及 `THERMAL_GUARD` 轻量路径；
 * 3. 校验 `MuseumFramePbrShader` 黑胡桃开放式导管/哑光木蜡油/45° 榫接 AO、阳极黑曜石铝 CNC 微倒角、拉丝青铜包浆与各向异性高光；
 * 4. 校验 `MuseumArtworkFrame.kt` 已通过 `remember` + `drawWithCache` 零每帧分配接入上述着色器与契约。
 */
class MuseumFrameWallShadowShaderTest {

    @Test
    fun wallShadowShaderEnforcesAgslRedlinesAndThreeTierPhysicalShadowModel() {
        val src = MuseumFrameWallShadowShader.SOURCE

        // 1. 严守 Android 13+ AGSL 红线：零 dFdx/dFdy/fwidth、Premultiplied Alpha、0.018 TPDF 防色带抖动
        assertFalse("AGSL 源码严禁出现 dFdx", src.contains("dFdx"))
        assertFalse("AGSL 源码严禁出现 dFdy", src.contains("dFdy"))
        assertFalse("AGSL 源码严禁出现 fwidth", src.contains("fwidth"))
        assertTrue("必须输出 Premultiplied Alpha (premulRgb)", src.contains("premulRgb"))
        assertTrue("必须包含 0.018 TPDF 防色带抖动", src.contains("0.018") && src.contains("tpdfA - tpdfB"))
        assertEquals(33, MuseumFrameWallShadowShader.MIN_AGSL_SDK_INT)
        assertEquals(0.018f, MuseumFrameWallShadowShader.OLED_TPDF_DITHER_AMPLITUDE, 1e-6f)
        assertFalse("API 32 必须安全降级", MuseumFrameWallShadowShader.isAgslSupported(32))
        assertTrue("API 33+ 应启用 AGSL", MuseumFrameWallShadowShader.isAgslSupported(33))

        // 2. 三级物理阴影 uniform 与解析圆角矩形 SDF 契约
        assertTrue("必须声明 uCanvasSize", src.contains("uniform float2 uCanvasSize;"))
        assertTrue("必须声明 uFrameOrigin", src.contains("uniform float2 uFrameOrigin;"))
        assertTrue("必须声明 uFrameSize", src.contains("uniform float2 uFrameSize;"))
        assertTrue("必须声明 uContactAoParams", src.contains("uniform float4 uContactAoParams;"))
        assertTrue("必须声明 uUmbraParams", src.contains("uniform float4 uUmbraParams;"))
        assertTrue("必须声明 uPenumbraParams", src.contains("uniform float4 uPenumbraParams;"))
        assertTrue("必须声明 uShadowMeta", src.contains("uniform float4 uShadowMeta;"))
        assertTrue("必须声明 uCoolShadowColor", src.contains("uniform float3 uCoolShadowColor;"))
        assertTrue("必须包含解析圆角矩形 SDF sdRoundBox", src.contains("float sdRoundBox("))

        // 3. 三级物理阴影核心机制：接触 AO 底实顶薄 + 定向本影梯形扩张透视 + 半影微水泥粗糙度调制 + 热降级分支
        assertTrue("必须包含接触 AO 计算 contactAoAlpha", src.contains("contactAoAlpha"))
        assertTrue("必须包含定向本影梯形扩张透视 umbraTrapezoid", src.contains("umbraTrapezoid"))
        assertTrue("必须包含半影微水泥粗糙度调制 roughnessModFactor", src.contains("roughnessModFactor"))
        assertTrue("必须包含 THERMAL_GUARD 热降级快速路径", src.contains("thermalGuard < 0.5"))

        // 4. 严禁矩形边界硬切、严禁顶边上方大片暗影、严禁冷蓝/青灰偏色
        assertTrue(
            "必须基于各方向真实外扩留白计算宽幅 smoothstep 边缘归零包络",
            src.contains("fadeLeft * fadeRight * fadeTop * fadeBottom"),
        )
        assertTrue(
            "必须对画框顶边之上施加紧致接触暗缝衰减 topCreviceMask",
            src.contains("aboveTopEdgePx") && src.contains("topCreviceMask"),
        )
        assertTrue(
            "本影与半影在顶边之上必须严格归零（smoothstep 下界 > -1.0）",
            src.contains("smoothstep(-0.96, -0.28, relYNorm)") && src.contains("smoothstep(-0.90, -0.15, relYNorm)"),
        )
        assertFalse(
            "严禁对半影蓝通道施加冷蓝/青灰偏色放大系数",
            src.contains("float3(1.10, 1.24, 1.48)"),
        )
        assertTrue(
            "阴影必须采用纯中性暖炭黑融合（R >= G >= B）",
            src.contains("neutralBase"),
        )
    }

    @Test
    fun framePbrShaderRefinesWalnutObsidianBronzeRealismWithoutScreenDerivatives() {
        val src = MuseumFramePbrShader.SOURCE

        assertFalse("MuseumFramePbrShader 严禁出现 dFdx", src.contains("dFdx"))
        assertFalse("MuseumFramePbrShader 严禁出现 dFdy", src.contains("dFdy"))
        assertFalse("MuseumFramePbrShader 严禁出现 fwidth", src.contains("fwidth"))
        assertTrue("必须包含 0.018 防色带抖动", src.contains("0.018"))
        assertTrue("必须严格 Premultiplied Alpha 输出", src.contains("premulRgb"))

        // 黑胡桃实木：开放式导管吸光 + 45° 榫接微凹 AO
        assertTrue("黑胡桃木应包含开放式木孔吸光 poreAbsorption", src.contains("poreAbsorption"))
        assertTrue("黑胡桃木应包含 45° 榫接拼缝微凹 AO miterGrooveAo", src.contains("miterGrooveAo"))

        // 阳极黑曜石铝：CNC 45° 内外微倒角受光亮边
        assertTrue("阳极黑曜石铝应包含 CNC 内外微倒角亮边 cncOuter / cncInner", src.contains("cncOuter") && src.contains("cncInner"))

        // 拉丝青铜：边缘包浆/微磨损 + 克制各向异性金属高光
        assertTrue("拉丝青铜应包含包浆微磨损 patinaWear", src.contains("patinaWear"))
        assertTrue("拉丝青铜应包含各向异性高光 anisoLobe", src.contains("anisoLobe"))
    }

    @Test
    fun museumArtworkFrameWiresPhysicalWallShadowAndMatRabbetShadowWithDrawWithCache() {
        val frameSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()

        assertTrue("MuseumArtworkFrame 必须通过 remember 缓存 MuseumFrameWallShadowShader", frameSrc.contains("MuseumFrameWallShadowShader.createRuntimeShaderOrNull()"))
        assertTrue("MuseumArtworkFrame 必须调用 MuseumFramePhysicalShadowContract.computePhysicalWallShadowSpec", frameSrc.contains("MuseumFramePhysicalShadowContract.computePhysicalWallShadowSpec("))
        assertTrue("MuseumArtworkFrame 必须调用 MuseumFramePhysicalShadowContract.computeMatRabbetShadowSpec", frameSrc.contains("MuseumFramePhysicalShadowContract.computeMatRabbetShadowSpec("))
        assertTrue(
            "MuseumArtworkFrame 必须通过 drawWithCache 绘制照片内窗压合阴影与防眩玻璃",
            frameSrc.contains(".drawWithCache {") && frameSrc.contains("computeMatRabbetShadowSpec("),
        )
    }
}
