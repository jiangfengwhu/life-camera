package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ShaderBrush
import org.intellij.lang.annotations.Language

enum class MetalFinish(val modeValue: Float) {
    GUNMETAL_TITANIUM(0f),
    OBSIDIAN_STEEL(1f),
    ANTIQUE_BRASS(2f),
    CREAM_ANODIZED(3f),
    KLEIN_COBALT(4f),
    MINT_ENAMEL(5f),
    SUNFLOWER_GOLD(6f),
    ELECTRIC_ORANGE(7f),
}

/**
 * 彩色阳极氧化铝（Anodized Aluminum）与烤漆釉面（Glossy Enamel）AGSL 实时着色器。
 * 支持奶油白拉丝铝、克莱因钴蓝、薄荷翡翠绿烤漆、向日葵明黄金与电光爱马仕橙，随滚轮与陀螺仪产生细腻扫光。
 */
object BrushedMetalShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uMetalMode;
        uniform float uLightOffset;
        uniform float2 uTilt;

        float hash12(float2 p) {
            float3 p3 = fract(float3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;

            // 细腻水平拉丝纹理
            float rowNoise = hash12(float2(floor(fragCoord.y * 0.85), 11.7));
            float fineStreak = hash12(float2(floor(fragCoord.x * 0.08 + uLightOffset * 20.0), floor(fragCoord.y * 0.9)));
            float brushed = mix(rowNoise, fineStreak, 0.35) - 0.5;

            // 根据 uMetalMode 选择基础暗阶、亮阶与釉面光泽权重（确保银铝与暖白跨度达 16–22% 且 enamelBoost 非零）
            float3 darkCol = float3(0.76, 0.74, 0.70);
            float3 lightCol = float3(0.96, 0.95, 0.92);
            float enamelBoost = 0.24;
            float grainScale = 0.045;

            if (uMetalMode < 0.5) {
                // 0: 车削钛银（21% 明暗跨度）
                darkCol = float3(0.70, 0.73, 0.78);
                lightCol = float3(0.92, 0.95, 0.98);
                enamelBoost = 0.28;
                grainScale = 0.042;
            } else if (uMetalMode < 1.5) {
                // 1: 精密哑光银铝（20% 明暗跨度，滚花轮与嵌环核心材质）
                darkCol = float3(0.73, 0.75, 0.78);
                lightCol = float3(0.94, 0.95, 0.97);
                enamelBoost = 0.30;
                grainScale = 0.036;
            } else if (uMetalMode < 2.5) {
                // 2: 明亮向日葵金黄
                darkCol = float3(0.84, 0.55, 0.01);
                lightCol = float3(1.00, 0.87, 0.42);
                enamelBoost = 0.36;
            } else if (uMetalMode < 3.5) {
                // 3: CNC 暖象牙阳极氧化铝 (#F6F4EE，17% 明暗跨度，告别惨白平面)
                darkCol = float3(0.815, 0.798, 0.768);
                lightCol = float3(0.985, 0.978, 0.958);
                enamelBoost = 0.26;
                grainScale = 0.022;
            } else if (uMetalMode < 4.5) {
                // 4: 克莱因钴蓝 (#2563EB) 彩色阳极氧化铝
                darkCol = float3(0.10, 0.30, 0.80);
                lightCol = float3(0.32, 0.58, 1.00);
                enamelBoost = 0.42;
                grainScale = 0.038;
            } else if (uMetalMode < 5.5) {
                // 5: 薄荷翡翠绿 (#10B981) 烤漆釉面
                darkCol = float3(0.04, 0.58, 0.42);
                lightCol = float3(0.28, 0.86, 0.68);
                enamelBoost = 0.58;
                grainScale = 0.022;
            } else if (uMetalMode < 6.5) {
                // 6: 向日葵明黄 (#FFB703) 车削阳极氧化金
                darkCol = float3(0.86, 0.56, 0.01);
                lightCol = float3(1.00, 0.88, 0.44);
                enamelBoost = 0.42;
                grainScale = 0.030;
            } else {
                // 7: 电光橘红 (#FF4F17) 烤漆釉面
                darkCol = float3(0.84, 0.21, 0.03);
                lightCol = float3(1.00, 0.50, 0.26);
                enamelBoost = 0.58;
                grainScale = 0.024;
            }

            // 随滚轮与陀螺仪流动的各向异性高光带（结合全局左上 40° 主光）
            float sweepCenter = fract(0.30 + uLightOffset * 0.22 + uTilt.x * 0.24);
            float bandDist = abs(uv.x - sweepCenter);
            float primarySpec = exp(-bandDist * bandDist * 14.0);
            float secondarySpec = exp(-pow(uv.x - (1.0 - sweepCenter * 0.78), 2.0) * 9.0) * 0.38;

            // 左上 40° 立体斜光梯度 + 纵向曲面倒角
            float topLeftLight = clamp(1.0 - (uv.x * 0.42 + uv.y * 0.58), 0.0, 1.0);
            float bevel = 0.88 + 0.12 * sin(uv.y * 3.14159);
            float mixFactor = clamp(0.24 + topLeftLight * 0.34 + primarySpec * 0.46 + secondarySpec * 0.30, 0.0, 1.0);
            float3 color = mix(darkCol, lightCol, mixFactor);
            color *= bevel;

            // 烤漆釉面通透白光（阳光反射弧）
            float glossBand = exp(-pow((uv.y - 0.16 + uTilt.y * 0.08) * 6.2, 2.0)) * (0.45 + 0.55 * primarySpec);
            color += float3(1.0, 0.99, 0.97) * glossBand * enamelBoost * 0.36;

            // 细腻阳极氧化拉丝颗粒
            color += float3(brushed * (grainScale + primarySpec * 0.025));

            // 顶部边缘清晰阳光高光边 + 底部微暗倒角
            float topRim = smoothstep(0.06, 0.0, uv.y) * 0.24;
            float bottomShade = smoothstep(0.90, 1.0, uv.y) * 0.10;
            color += float3(1.0, 0.99, 0.96) * topRim;
            color *= (1.0 - bottomShade);

            return half4(half3(clamp(color, 0.0, 1.0)), half(1.0));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}

fun Modifier.brushedMetalBackground(
    finish: MetalFinish,
    lightOffset: Float = 0f,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
): Modifier = composed {
    val shader = remember { BrushedMetalShader.createRuntimeShader() }
    val brush = remember(shader) { ShaderBrush(shader) }
    drawBehind {
        shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("uMetalMode", finish.modeValue)
        shader.setFloatUniform("uLightOffset", lightOffset)
        shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
        drawRect(brush = brush)
    }
}
