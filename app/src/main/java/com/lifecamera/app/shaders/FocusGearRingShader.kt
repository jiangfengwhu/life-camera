package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import org.intellij.lang.annotations.Language

/**
 * AGSL 3D 珊瑚红手动对焦齿轮环着色器（#F86E75，外沿 24 颗 3D 齿轮径向挤出）：
 * - 配合两段式 167ms 实体弹出：`uRingScale` 控制环体缩放，`uToothExtrusion` 控制外沿 24 齿 0.15 → 1.0 径向挤出
 * - `uRingAngleRad` 随用户环形拖拽实时旋转 24 齿与受光高光
 */
object FocusGearRingShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uRingAngleRad;
        uniform float uToothExtrusion; // 0.0..1.0（两段式：0.15 -> 1.0 径向挤出）
        uniform float uRingScale;      // 0.0..1.05 整体缩放

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 centered = (fragCoord - res * 0.5) / (min(res.x, res.y) * 0.5);
            float scale = max(uRingScale, 0.001);
            float2 p = centered / scale;

            float r = length(p);
            float angle = atan(p.y, p.x);

            // 24 颗外沿 3D 齿轮径向波形
            float toothWave = cos((angle + uRingAngleRad) * 24.0);
            float toothShape = smoothstep(-0.35, 0.45, toothWave);
            float toothHeight = 0.095 * clamp(uToothExtrusion, 0.0, 1.2) * toothShape;

            float innerRadius = 0.64;
            float outerRadius = 0.84 + toothHeight;

            // 抗锯齿环形遮罩
            float outerAlpha = 1.0 - smoothstep(outerRadius - 0.018, outerRadius + 0.012, r);
            float innerAlpha = smoothstep(innerRadius - 0.015, innerRadius + 0.015, r);
            float ringAlpha = clamp(outerAlpha * innerAlpha, 0.0, 1.0);

            if (ringAlpha < 0.004) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            // 珊瑚红基色（#F86E75）与暗部深珊瑚（#B83B44）及高光暖粉（#FFB1B5）
            float3 coralBase = float3(0.973, 0.431, 0.459);
            float3 coralDeep = float3(0.710, 0.215, 0.265);
            float3 coralSpec = float3(1.000, 0.745, 0.765);

            // 径向剖面微拱法线与左上方向受光
            float ringMid = (innerRadius + outerRadius) * 0.5;
            float radialNorm = clamp((r - ringMid) / max((outerRadius - innerRadius) * 0.5, 0.01), -1.0, 1.0);
            float crownZ = sqrt(max(1.0 - radialNorm * radialNorm * 0.75, 0.05));

            float2 lightDir = normalize(float2(-0.58, -0.81));
            float2 radialDir = (r > 0.001) ? (p / r) : float2(0.0, -1.0);
            float ndotl = clamp(dot(radialDir, lightDir) * 0.5 + 0.5, 0.0, 1.0);

            // 齿轮侧面方向光（齿壁立体切面）
            float toothSlope = -sin((angle + uRingAngleRad) * 24.0);
            float toothMask = smoothstep(0.80, 0.86, r);
            float toothLight = clamp(0.5 + 0.5 * toothSlope * clamp(uToothExtrusion, 0.0, 1.0), 0.0, 1.0);

            float3 col = mix(coralDeep, coralBase, clamp(0.32 + 0.48 * crownZ + 0.20 * ndotl, 0.0, 1.0));
            col = mix(col, mix(coralDeep, coralSpec, toothLight), toothMask * 0.58);

            // 顶弧玻璃微高光与内圈深凹阴影
            float specHighlight = pow(clamp(ndotl * crownZ, 0.0, 1.0), 5.0);
            col += coralSpec * (specHighlight * 0.32);

            float innerBevelShadow = 1.0 - smoothstep(innerRadius, innerRadius + 0.045, r);
            col *= (1.0 - innerBevelShadow * 0.34);

            // 顶部正中 12 点钟纯白基准刻线
            float topMark = smoothstep(0.035, 0.008, abs(p.x)) * step(0.0, -p.y) * smoothstep(0.66, 0.72, r) * (1.0 - smoothstep(0.79, 0.82, r));
            col = mix(col, float3(1.0, 1.0, 1.0), topMark * 0.85);

            // 严格执行 Premultiplied Alpha 输出，消除 24 齿抗锯齿边缘珊瑚红发光毛边
            return half4(half3(clamp(col, 0.0, 1.0) * ringAlpha), half(ringAlpha));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}
