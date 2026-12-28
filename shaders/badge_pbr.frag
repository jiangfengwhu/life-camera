#version 460 core

#include <flutter/runtime_effect.glsl>

// Uniform layout (float indices):
// 0..1: uSize (px)
// 2..3: uLightTilt (-1..1, smoothed by motor 2.0 spring + gyroscope/pointer)
// 4:    uTime (seconds)
// 5:    uRarity (0=Vellum, 1=Gilded, 2=Obsidian, 3=Prismatic)
// 6:    uPatina (0.0=FirstCast, 0.5=Tempered, 1.0=Heirloom)
// 7:    uRevealFlash (0..1 awakening caustic sweep)
uniform vec2 uSize;
uniform vec2 uLightTilt;
uniform float uTime;
uniform float uRarity;
uniform float uPatina;
uniform float uRevealFlash;

uniform sampler2D uAlbedoTex;
uniform sampler2D uNormalTex;

out vec4 fragColor;

const float PI = 3.14159265359;

// GGX / Trowbridge-Reitz normal distribution function
float distributionGGX(float nDotH, float roughness) {
  float a = roughness * roughness;
  float a2 = a * a;
  float denom = (nDotH * nDotH) * (a2 - 1.0) + 1.0;
  return a2 / max(PI * denom * denom, 0.0001);
}

// Physical thin-film spectral interference approximation (museum mother-of-pearl / black opal)
vec3 thinFilmIridescence(float nDotV, float slope, float phaseShift) {
  float opd = 2.6 * (1.0 - nDotV) + slope * 1.45 + phaseShift;
  vec3 spectral = 0.5 + 0.5 * cos(6.28318 * (opd * 0.55 + vec3(0.00, 0.33, 0.67)));
  // Refine palette so it feels like luxury opal/prism glass, not harsh neon RGB
  return mix(vec3(0.76, 0.84, 0.98), spectral, 0.72);
}

void main() {
  vec2 rawUv = FlutterFragCoord().xy / max(uSize, vec2(1.0));
  float inBounds = step(0.0, rawUv.x) * step(rawUv.x, 1.0) * step(0.0, rawUv.y) * step(rawUv.y, 1.0);
  vec2 uv = clamp(rawUv, vec2(0.001), vec2(0.999));

  // Initial normal sample for subtle parallax relief offset
  vec4 nRaw0 = texture(uNormalTex, uv);
  vec2 parallaxUv = clamp(uv + uLightTilt * (1.0 - nRaw0.b) * 0.012, vec2(0.001), vec2(0.999));

  vec4 albedoSample = texture(uAlbedoTex, parallaxUv);
  vec4 normalSample = texture(uNormalTex, parallaxUv);

  float alpha = albedoSample.a * inBounds;
  float safeAlpha = max(alpha, 0.005);

  // Un-premultiply albedo in case texture decoder premultiplied RGB
  vec3 baseColor = albedoSample.rgb / safeAlpha;

  // Unpack tangent-space normal
  vec3 N = normalize(vec3(
    (normalSample.r * 2.0 - 1.0) * 1.25,
    (normalSample.g * 2.0 - 1.0) * 1.25,
    max(normalSample.b * 2.0 - 1.0, 0.14)
  ));

  // View vector gently shifts with physical tilt
  vec3 V = normalize(vec3(-uLightTilt.x * 0.45, -uLightTilt.y * 0.45, 1.0));
  float nDotV = clamp(dot(N, V), 0.001, 1.0);

  // Primary warm tungsten key light + opposing cool museum rim light
  vec3 L1 = normalize(vec3(uLightTilt.x * 1.35 + 0.18, uLightTilt.y * 1.35 - 0.34, 1.18));
  vec3 L2 = normalize(vec3(-uLightTilt.x * 0.85 - 0.55, -uLightTilt.y * 0.85 + 0.52, 0.72));

  vec3 H1 = normalize(L1 + V);
  vec3 H2 = normalize(L2 + V);

  float nDotL1 = max(dot(N, L1), 0.0);
  float nDotL2 = max(dot(N, L2), 0.0);
  float nDotH1 = max(dot(N, H1), 0.0);
  float nDotH2 = max(dot(N, H2), 0.0);

  // Material parameters per rarity tier
  float roughness = 0.62;
  float metallic = 0.08;
  vec3 keyLightCol = vec3(1.00, 0.94, 0.85);
  vec3 rimLightCol = vec3(0.76, 0.73, 0.68);
  vec3 fresnelTint = vec3(0.92, 0.86, 0.76);
  float specBoost = 0.55;

  if (uRarity > 0.5 && uRarity < 1.5) {
    // Tier II: Gilded (Forged 18K brushed brass)
    roughness = 0.27;
    metallic = 0.86;
    keyLightCol = vec3(1.00, 0.92, 0.72);
    rimLightCol = vec3(0.96, 0.78, 0.46);
    fresnelTint = vec3(1.00, 0.86, 0.56);
    specBoost = 1.25;
  } else if (uRarity >= 1.5 && uRarity < 2.5) {
    // Tier III: Obsidian (Polished volcanic glass + silver/amber filigree)
    roughness = 0.15;
    metallic = 0.68;
    keyLightCol = vec3(0.92, 0.97, 1.00);
    rimLightCol = vec3(0.45, 0.85, 0.82);
    fresnelTint = vec3(0.60, 0.90, 0.88);
    specBoost = 1.55;
  } else if (uRarity >= 2.5) {
    // Tier IV: Prismatic (Thin-film iridescent relic crystal)
    roughness = 0.12;
    metallic = 0.82;
    keyLightCol = vec3(0.98, 0.96, 1.00);
    rimLightCol = vec3(0.76, 0.82, 1.00);
    fresnelTint = vec3(0.88, 0.92, 1.00);
    specBoost = 1.75;
  }

  // Patina evolution deepens luster & polishes micro-roughness slightly
  roughness = max(0.08, roughness - uPatina * 0.06);

  // Schlick Fresnel
  vec3 F0 = mix(vec3(0.05), baseColor, metallic);
  float fresnelFactor = pow(1.0 - nDotV, 4.2);
  vec3 F = F0 + (1.0 - F0) * fresnelFactor;

  // GGX microfacet specular lobes
  float D1 = distributionGGX(nDotH1, roughness);
  float D2 = distributionGGX(nDotH2, min(roughness + 0.16, 0.85));

  // Brushed anisotropic shimmer for Gilded tier
  vec2 centered = uv - vec2(0.5);
  float radialAngle = atan(centered.y, centered.x);
  float aniso = 1.0;
  if (uRarity > 0.5 && uRarity < 1.5) {
    aniso = 0.88 + 0.24 * sin(radialAngle * 6.0 + uLightTilt.x * 3.0);
  }

  vec3 diffuse = baseColor * (1.0 - metallic * 0.55) * (0.28 + nDotL1 * 0.72 * keyLightCol + nDotL2 * 0.28 * rimLightCol);
  vec3 spec1 = F * D1 * nDotL1 * keyLightCol * specBoost * aniso * 0.36;
  vec3 spec2 = fresnelTint * D2 * nDotL2 * rimLightCol * 0.22;

  // Rim edge glow
  float edgeSlope = clamp(1.0 - N.z, 0.0, 1.0);
  vec3 rimGlow = fresnelTint * fresnelFactor * (0.28 + edgeSlope * 0.85);

  vec3 color = diffuse + spec1 + spec2 + rimGlow * 0.48;

  // Tier IV Prismatic: thin-film interference dancing across sculpted bevels
  if (uRarity >= 2.5) {
    float wave = sin(uv.x * 5.0 - uv.y * 4.0 + uTime * 1.15) * 0.22;
    vec3 irid = thinFilmIridescence(nDotV, edgeSlope + dot(N.xy, uLightTilt), wave + uTime * 0.12);
    color += irid * (0.26 * fresnelFactor + 0.42 * edgeSlope + 0.20 * D1 * 0.15);
  }

  // Patina warm heirloom seam illumination (grows as life repeats resonate with this relic)
  if (uPatina > 0.01) {
    float pulse = 0.82 + 0.18 * sin(uTime * 1.8);
    vec3 patinaCol = (uRarity >= 2.5) ? vec3(0.82, 0.90, 1.0) : vec3(0.96, 0.78, 0.44);
    color += patinaCol * edgeSlope * uPatina * 0.42 * pulse;
  }

  // Ceremonial awakening caustic light sweep
  if (uRevealFlash > 0.001) {
    float sweepPos = mix(-0.7, 1.7, 1.0 - uRevealFlash);
    float band = exp(-pow((uv.x * 0.8 + uv.y * 0.6 - sweepPos) * 5.5, 2.0));
    color += mix(vec3(1.0, 0.95, 0.86), fresnelTint, 0.35) * band * uRevealFlash * (1.2 + edgeSlope * 1.5);
  }

  // Gentle ACES-like filmic roll-off so highlights feel luminous, never clipped
  color = color / (color + vec3(0.85)) * 1.75;

  float visible = step(0.005, alpha);
  fragColor = vec4(color * alpha * visible, alpha * visible);
}
