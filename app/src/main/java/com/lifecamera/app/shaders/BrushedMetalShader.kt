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

            // 根据 uMetalMode 选择基础暗阶、亮阶与釉面光泽权重
            float3 darkCol = float3(0.84, 0.81, 0.76);
            float3 lightCol = float3(0.98, 0.96, 0.92);
            float enamelBoost = 0.0;
            float grainScale = 0.045;

            if (uMetalMode < 0.5) {
                // 0: 浅雾钛银（亮色工业金属）
                darkCol = float3(0.75, 0.78, 0.83);
                lightCol = float3(0.94, 0.96, 0.99);
            } else if (uMetalMode < 1.5) {
                // 1: 浅雾灰白精钢
                darkCol = float3(0.82, 0.84, 0.87);
                lightCol = float3(0.96, 0.97, 0.98);
            } else if (uMetalMode < 2.5) {
                // 2: 明亮向日葵金黄（替代旧沉暗黄铜）
                darkCol = float3(0.88, 0.60, 0.02);
                lightCol = float3(1.00, 0.87, 0.42);
                enamelBoost = 0.25;
            } else if (uMetalMode < 3.5) {
                // 3: 奶油白/浅雾灰白 (#F5F0E6) 拉丝阳极氧化铝机身
                darkCol = float3(0.91, 0.88, 0.83);
                lightCol = float3(0.99, 0.98, 0.95);
                grainScale = 0.032;
            } else if (uMetalMode < 4.5) {
                // 4: 克莱因钴蓝 (#2563EB) 彩色阳极氧化铝
                darkCol = float3(0.10, 0.31, 0.82);
                lightCol = float3(0.32, 0.58, 1.00);
                enamelBoost = 0.35;
                grainScale = 0.038;
            } else if (uMetalMode < 5.5) {
                // 5: 薄荷翡翠绿 (#2EC4B6 / #34D399) 烤漆釉面
                darkCol = float3(0.08, 0.67, 0.60);
                lightCol = float3(0.36, 0.91, 0.81);
                enamelBoost = 0.55;
                grainScale = 0.022;
            } else if (uMetalMode < 6.5) {
                // 6: 向日葵明黄 (#FFB703 / #FFD166) 车削阳极氧化金
                darkCol = float3(0.91, 0.62, 0.01);
                lightCol = float3(1.00, 0.88, 0.46);
                enamelBoost = 0.38;
                grainScale = 0.030;
            } else {
                // 7: 电光爱马仕橙 (#FF5A1F) 烤漆釉面
                darkCol = float3(0.86, 0.24, 0.05);
                lightCol = float3(1.00, 0.52, 0.30);
                enamelBoost = 0.55;
                grainScale = 0.024;
            }

            // 随滚轮与陀螺仪流动的各向异性高光带
            float sweepCenter = fract(0.35 + uLightOffset * 0.22 + uTilt.x * 0.24);
            float bandDist = abs(uv.x - sweepCenter);
            float primarySpec = exp(-bandDist * bandDist * 15.0);
            float secondarySpec = exp(-pow(uv.x - (1.0 - sweepCenter * 0.78), 2.0) * 9.0) * 0.38;

            // 立体倒角与阳光顶部清漆釉面反光
            float bevel = 0.90 + 0.10 * sin(uv.y * 3.14159);
            float3 color = mix(darkCol, lightCol, clamp(0.34 + primarySpec * 0.58 + secondarySpec, 0.0, 1.0));
            color *= bevel;

            // 烤漆釉面通透白光（阳光反射弧）
            float glossBand = exp(-pow((uv.y - 0.18 + uTilt.y * 0.08) * 6.5, 2.0)) * (0.45 + 0.55 * primarySpec);
            color += float3(1.0, 0.99, 0.97) * glossBand * enamelBoost * 0.32;

            // 细腻阳极氧化拉丝颗粒
            color += float3(brushed * (grainScale + primarySpec * 0.025));

            // 顶部边缘清晰阳光高光边
            float topRim = smoothstep(0.07, 0.0, uv.y) * 0.22;
            color += float3(1.0, 0.99, 0.96) * topRim;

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
