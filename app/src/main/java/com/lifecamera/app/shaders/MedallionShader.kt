package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import org.intellij.lang.annotations.Language

/**
 * 真 PBR 法线贴图 1:1 圆形金属浮雕徽章 AGSL 着色器（7 级稀有度同构分色升级）：
 * - 通过 RuntimeShader.setInputShader 接入对应徽章的 uAlbedo 与 uNormal 切线空间法线贴图
 * - 耦合实时 3D 旋转角 uRotYRad / uRotXRad 与过冲扫光脉冲 uSweepBoost
 * - 接收 7 级稀有度金属色温 uMetalTint、棱缘高光 uHighlightTint 与薄膜干涉权重 uPrismFactor
 * - 严格零 dFdx / dFdy，输出 Premultiplied Alpha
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
        uniform float uRotYRad;
        uniform float uRotXRad;
        uniform float uSweepBoost;
        uniform float3 uMetalTint;
        uniform float3 uHighlightTint;
        uniform float uPrismFactor;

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

            // 采样真实 Albedo 与切线空间 Normal 贴图（对 BitmapShader 预乘 Alpha 做反预乘消除边缘黑边）
            half4 albedoSample = uAlbedo.eval(fragCoord);
            half4 normalSample = uNormal.eval(fragCoord);
            float3 albedo = clamp(float3(albedoSample.rgb) / max(float(albedoSample.a), 0.001), 0.0, 1.0);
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

            // 内部区域使用真实切线空间法线并强化浮雕对比度，外环区域融合 3D 立体金属倒角法线
            float3 N = normalize(mix(
                normalize(float3(texNormal.xy * 1.55 + radial * (-innerGroove * 0.35), max(texNormal.z, 0.22))),
                rimNormal,
                outerRimMask * 0.85
            ));

            // 按实时 uRotYRad / uRotXRad 旋转切线法线得到 N_rot
            float cy = cos(uRotYRad);
            float sy = sin(uRotYRad);
            float3 N_y = float3(N.x * cy + N.z * sy, N.y, -N.x * sy + N.z * cy);
            float cx = cos(uRotXRad);
            float sx = sin(uRotXRad);
            float3 N_rot = normalize(float3(N_y.x, N_y.y * cx - N_y.z * sx, N_y.y * sx + N_y.z * cx));
            // 背面翻转观察时保持法线朝向观察者半空间
            if (N_rot.z < 0.0) {
                N_rot = float3(-N_rot.x, N_rot.y, -N_rot.z);
            }

            // 斜上方主光源耦合旋转角与陀螺仪微倾
            float3 L = normalize(float3(
                0.45 + 0.35 * sin(uRotYRad * 2.0) + uTilt.x * 0.42,
                -0.55 + uTilt.y * 0.42,
                0.72
            ));
            // 柔和环境反射补光
            float3 fillDir = normalize(float3(-0.55 - uTilt.x * 0.25, 0.62 - uTilt.y * 0.25, 0.56));
            float3 V = float3(0.0, 0.0, 1.0);
            float3 H = normalize(L + V);

            float ndotl = max(dot(N_rot, L), 0.0);
            float ndotFill = max(dot(N_rot, fillDir), 0.0);
            float ndoth = max(dot(N_rot, H), 0.0);
            float ndotv = max(dot(N_rot, V), 0.0);

            // 7 级稀有度抛光梯度（uRarity 0.0 哑光绸缎 → 2.0 镜面精铸）
            float rarityNorm = clamp(uRarity * 0.5, 0.0, 1.0);
            float polishGain = mix(0.68, 1.16, rarityNorm);

            // 双峰金属高光：specBroad (24.0) + specSharp (120.0, 受 uSweepBoost 与抛光梯度增强)
            float specBroad = pow(ndoth, 24.0);
            float specSharp = pow(ndoth, 120.0) * (1.0 + uSweepBoost * 1.65);

            // 过冲扫光斜向高光带
            float sweepDiag = exp(-pow((p.x * 0.72 + p.y * 0.68 - sin(uRotYRad * 3.0) * 0.25) * 4.2, 2.0));
            float sweepGlint = sweepDiag * uSweepBoost * (0.55 + 0.45 * outerRimMask);

            // 掠射角菲涅尔侧棱反光
            float fresnel = pow(1.0 - ndotv, 3.2) * (0.35 + 0.55 * abs(sy));

            // 7 级稀有度金属色温与高光棱
            float3 metalTint = uMetalTint;
            float3 highlightTint = uHighlightTint;
            float prism = clamp(uPrismFactor, 0.0, 1.0);

            // 外环与内盘基色融合（外环强映射稀有度金属，内盘微染金属气韵）
            float3 innerBase = mix(albedo, albedo * mix(float3(1.0), metalTint * 1.12, 0.22), 0.52);
            float3 surfaceBase = mix(innerBase, mix(albedo, metalTint, 0.76), outerRimMask);

            // 真实 PBR 漫反射 + 收敛环境光 + 浮雕凹槽环境遮蔽（Relief AO），避免中心高光过曝发白
            float ambient = 0.34;
            float reliefAo = clamp(0.76 + 0.24 * max(texNormal.z, 0.0), 0.72, 1.0);
            float3 litColor = surfaceBase * (ambient + 0.62 * ndotl) * reliefAo
                + surfaceBase * mix(float3(1.00, 0.96, 0.90), highlightTint, 0.45) * ndotFill * 0.18;

            // 内嵌暗沟槽微弱环境遮蔽（Contact AO）
            litColor *= (1.0 - innerGroove * 0.26);

            // 双峰金属镜面高光、扫光绽放与菲涅尔侧棱反光（中心收敛、外环强化）
            float3 specColor = mix(highlightTint, metalTint, 0.30);
            litColor += specColor * specBroad * (0.20 + outerRimMask * 0.26) * polishGain;
            litColor += highlightTint * specSharp * (0.52 + outerRimMask * 0.40) * polishGain;
            litColor += highlightTint * sweepGlint * (0.85 + 0.20 * rarityNorm);

            // 稀有度驱动的薄膜干涉全息流光（prism == 0.0 时严格零彩虹渗色）
            float foilPhase = dot(p, float2(1.35, 0.95)) + uTilt.x * 1.25 + uTilt.y * 0.90 + uRotYRad * 0.50 + uTime * 0.08;
            float3 holo = thinFilmPalette(foilPhase);
            litColor += mix(metalTint, holo, prism * 0.85) * fresnel * (0.38 + prism * 0.58) * polishGain;
            litColor += holo * specBroad * (prism * 0.46);
            litColor += holo * sweepGlint * prism * 0.48;

            // 金属外缘锐利高光与暗边立体厚度（增强明亮日光奶白底盘上的轻 3D 珠宝糖果通透对比度）
            float edgeBevel = smoothstep(0.88, 0.98, r);
            float rimLight = clamp(dot(normalize(p + float2(0.0001)), float2(-0.64, -0.76)), 0.0, 1.0);
            float rimDark  = clamp(dot(normalize(p + float2(0.0001)), float2(0.64, 0.76)), 0.0, 1.0);
            float3 jewelRimHighlight = mix(highlightTint, float3(1.0, 1.0, 1.0), 0.25);
            litColor += jewelRimHighlight * edgeBevel * rimLight * (0.40 + uSweepBoost * 0.36);
            litColor *= (1.0 - edgeBevel * rimDark * 0.26);

            float3 premulRgb = clamp(litColor, 0.0, 1.0) * mask;
            return half4(half3(premulRgb), half(mask));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}
