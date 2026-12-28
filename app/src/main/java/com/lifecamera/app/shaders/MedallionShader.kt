package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import org.intellij.lang.annotations.Language

/**
 * 真 PBR 法线贴图 1:1 圆形金属浮雕徽章 AGSL 着色器：
 * - 通过 RuntimeShader.setInputShader 接入对应徽章的 uAlbedo 与 uNormal 切线空间法线贴图
 * - 解压法线 N = normalize(normalTex.rgb * 2.0 - 1.0)，叠加 3D 立体金属外环倒角与车削滚花
 * - 结合全局左上 40° 主光 + 陀螺仪倾斜向量计算真实漫反射、Blinn-Phong 双层高光、菲涅尔边缘金属反光与微箔折射
 */
object MedallionShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform shader uAlbedo;
        uniform shader uNormal;
        uniform float2 uResolution;
        uniform float2 uTilt;
        uniform float uTime;
        uniform float uRarity;

        float3 thinFilmPalette(float phase) {
            return 0.55 + 0.45 * cos(6.28318 * (phase + float3(0.0, 0.33, 0.67)));
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 p = (fragCoord / res) * 2.0 - 1.0;
            float r = length(p);

            // 严格 1:1 圆形抗锯齿裁切
            float mask = 1.0 - smoothstep(0.972, 1.0, r);
            if (mask <= 0.001) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            // 采样真实 Albedo 与切线空间 Normal 贴图
            half4 albedoSample = uAlbedo.eval(fragCoord);
            half4 normalSample = uNormal.eval(fragCoord);
            float3 albedo = float3(albedoSample.rgb);
            float3 texNormal = normalize(float3(normalSample.rgb) * 2.0 - 1.0);

            // 3D 立体金属外环倒角 + 内嵌沟槽 + 精密车削齿纹法线
            float outerRimMask = smoothstep(0.82, 0.90, r);
            float outerBevelSlope = smoothstep(0.80, 0.90, r) - 1.65 * smoothstep(0.91, 0.99, r);
            float innerGroove = exp(-pow((r - 0.80) * 32.0, 2.0)) * 0.55;
            float angle = atan(p.y, p.x);
            float knurl = sin(angle * 64.0) * smoothstep(0.86, 0.96, r) * 0.14;

            float2 radial = (r > 0.001) ? (p / r) : float2(0.0, 0.0);
            float3 rimNormal = normalize(float3(
                radial.x * (outerBevelSlope * 0.72 - innerGroove * 0.48 + knurl) + p.x * 0.18,
                radial.y * (outerBevelSlope * 0.72 - innerGroove * 0.48 + knurl) + p.y * 0.18,
                0.92
            ));

            // 内部区域使用真实切线空间法线，外环区域融合 3D 立体金属倒角法线
            float3 N = normalize(mix(
                normalize(float3(texNormal.xy * 1.35 + radial * (-innerGroove * 0.35), max(texNormal.z, 0.25))),
                rimNormal,
                outerRimMask * 0.85
            ));

            // 全局左上 40° 主光源 + 陀螺仪动态倾斜向量
            float3 lightDir = normalize(float3(
                -0.62 + uTilt.x * 0.88,
                -0.54 + uTilt.y * 0.88,
                0.76
            ));
            // 右下柔和暖环境反射补光
            float3 fillDir = normalize(float3(0.55 - uTilt.x * 0.3, 0.62 - uTilt.y * 0.3, 0.56));
            float3 viewDir = float3(0.0, 0.0, 1.0);
            float3 halfVec = normalize(lightDir + viewDir);

            float ndotl = max(dot(N, lightDir), 0.0);
            float ndotFill = max(dot(N, fillDir), 0.0);
            float ndoth = max(dot(N, halfVec), 0.0);
            float ndotv = max(dot(N, viewDir), 0.0);

            // Blinn-Phong 双层金属高光 + 边缘菲涅尔金属反光
            float specTight = pow(ndoth, 52.0);
            float specBroad = pow(ndoth, 12.0);
            float fresnel = pow(1.0 - ndotv, 3.0) * smoothstep(0.42, 0.97, r);

            // 按稀有度区分金属外环与反射色温：0 = 缎银、1 = 铸金、2 = 棱镜鎏金
            float3 silverRim = float3(0.84, 0.82, 0.78);
            float3 goldRim   = float3(0.93, 0.75, 0.38);
            float3 metalTint = mix(silverRim, goldRim, clamp(uRarity * 0.65 + 0.35, 0.0, 1.0));

            // 外环与内盘基色融合（保留浮雕原画色彩饱和度，杜绝泛白蒙层）
            float3 surfaceBase = mix(albedo, mix(albedo, metalTint, 0.58), outerRimMask);

            // 真实 PBR 漫反射 + 环境光 + 暖色补光
            float ambient = 0.42;
            float3 litColor = surfaceBase * (ambient + 0.68 * ndotl)
                + surfaceBase * float3(1.00, 0.94, 0.84) * ndotFill * 0.20;

            // 内嵌暗沟槽微弱环境遮蔽（Contact AO）
            litColor *= (1.0 - innerGroove * 0.24);

            // 金属镜面高光与菲涅尔反光
            float3 specColor = mix(float3(1.0, 0.98, 0.92), metalTint, 0.35);
            litColor += specColor * specBroad * (0.24 + outerRimMask * 0.22);
            litColor += float3(1.0, 0.98, 0.93) * specTight * (0.68 + outerRimMask * 0.35);

            // 稀有度驱动的微妙全息微箔折射（集中于高光与边缘菲涅尔）
            float foilPhase = dot(p, float2(1.3, 0.95)) + uTilt.x * 1.15 + uTilt.y * 0.85 + uTime * 0.06;
            float3 holo = thinFilmPalette(foilPhase);
            float holoWeight = mix(0.08, 0.34, clamp(uRarity * 0.5, 0.0, 1.0));
            litColor += mix(metalTint, holo, 0.45) * fresnel * (0.42 + holoWeight * 0.55);
            litColor += holo * specBroad * holoWeight * 0.26;

            // 左上 40° 金属外缘锐利高光与右下暗边立体厚度
            float edgeBevel = smoothstep(0.89, 0.98, r);
            float rimLight = clamp(dot(normalize(p + float2(0.0001)), float2(-0.64, -0.76)), 0.0, 1.0);
            float rimDark  = clamp(dot(normalize(p + float2(0.0001)), float2(0.64, 0.76)), 0.0, 1.0);
            litColor += float3(1.0, 0.97, 0.90) * edgeBevel * rimLight * 0.28;
            litColor *= (1.0 - edgeBevel * rimDark * 0.22);

            return half4(half3(clamp(litColor, 0.0, 1.0)), half(mask));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}
