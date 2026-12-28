package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import org.intellij.lang.annotations.Language

/**
 * AGSL shader for 1:1 circular holographic metallic medallions.
 * Renders real-time PBR relief specular, Fresnel rim reflection, and holographic foil
 * micro-refraction driven by touch drag and gyroscope tilt.
 */
object MedallionShader {

    @Language("AGSL")
    const val SOURCE: String = """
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

            // Strictly 1:1 circular mask with anti-aliased edge
            float mask = 1.0 - smoothstep(0.965, 1.0, r);
            if (mask <= 0.001) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            // Procedural coin relief height: outer beveled rim + recessed inner field
            float outerBevel = smoothstep(0.78, 0.92, r) * (1.0 - smoothstep(0.92, 0.98, r));
            float innerRing = exp(-pow((r - 0.78) * 28.0, 2.0)) * 0.6;
            float angle = atan(p.y, p.x);
            float knurling = sin(angle * 48.0) * smoothstep(0.86, 0.95, r) * 0.08;

            // Approximate relief normal
            float2 radial = (r > 0.001) ? (p / r) : float2(0.0, 0.0);
            float slope = (outerBevel * 0.55 - innerRing * 0.45 + knurling);
            float3 normal = normalize(float3(
                radial.x * slope + p.x * 0.22,
                radial.y * slope + p.y * 0.22,
                1.0
            ));

            // Dynamic light direction driven by touch drag & gyroscope
            float3 lightDir = normalize(float3(
                -0.45 + uTilt.x * 0.95,
                -0.55 + uTilt.y * 0.95,
                0.82
            ));
            float3 viewDir = float3(0.0, 0.0, 1.0);
            float3 halfVec = normalize(lightDir + viewDir);

            float ndotl = max(dot(normal, lightDir), 0.0);
            float ndoth = max(dot(normal, halfVec), 0.0);
            float ndotv = max(dot(normal, viewDir), 0.0);

            // PBR specular + Fresnel rim reflection
            float specTight = pow(ndoth, 42.0);
            float specBroad = pow(ndoth, 9.0);
            float fresnel = pow(1.0 - ndotv, 3.2) * smoothstep(0.55, 0.96, r);

            // Base metallic tint by rarity: 0 = satin silver/vellum, 1 = antique gold, 2 = prismatic brass
            float3 silverTone = float3(0.72, 0.70, 0.66);
            float3 goldTone   = float3(0.84, 0.67, 0.35);
            float3 baseMetal  = mix(silverTone, goldTone, clamp(uRarity, 0.0, 1.0));

            // Holographic micro-foil iridescence
            float foilPhase = dot(p, float2(1.4, 0.9)) + uTilt.x * 1.1 + uTilt.y * 0.8 + uTime * 0.08;
            float3 holo = thinFilmPalette(foilPhase);
            float holoStrength = mix(0.14, 0.42, clamp(uRarity * 0.5, 0.0, 1.0));

            // Combine specular sheen and rim glint as translucent overlay for badge surface
            float3 sheenColor = baseMetal * (0.18 + 0.38 * ndotl)
                + baseMetal * specBroad * 0.35
                + float3(1.0, 0.96, 0.88) * specTight * 0.72
                + mix(baseMetal, holo, 0.65) * fresnel * (0.45 + holoStrength)
                + holo * specBroad * holoStrength * 0.6;

            // Keep center clearer so the underlying badge engraving shines through
            float rimBoost = smoothstep(0.68, 0.95, r);
            float alpha = clamp(0.16 + specTight * 0.68 + fresnel * 0.52 + rimBoost * 0.35, 0.0, 0.88) * mask;

            return half4(half3(clamp(sheenColor, 0.0, 1.0)), half(alpha));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}
