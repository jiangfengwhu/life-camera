#version 460 core

#include <flutter/runtime_effect.glsl>

// Physical enamel-pin / wax-seal / forged-medallion 2D Normal-Mapped PBR shader.
// Features Cook-Torrance GGX specular + Smith geometry attenuation, clearcoat enamel glaze,
// brushed metal / hammered foil micro-grain, holographic thin-film iridescence for rarer tiers,
// and crisp tilt-reactive rim/bevel lighting.
//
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

float hash21(vec2 p) {
  p = fract(p * vec2(234.34, 435.345));
  p += dot(p, p + 34.23);
  return fract(p.x * p.y);
}

float valueNoise(vec2 p) {
  vec2 i = floor(p);
  vec2 f = fract(p);
  vec2 u = f * f * (3.0 - 2.0 * f);
  return mix(
      mix(hash21(i), hash21(i + vec2(1.0, 0.0)), u.x),
      mix(hash21(i + vec2(0.0, 1.0)), hash21(i + vec2(1.0, 1.0)), u.x),
      u.y);
}

// GGX / Trowbridge-Reitz normal distribution function
float distributionGGX(float nDotH, float roughness) {
  float a = roughness * roughness;
  float a2 = a * a;
  float denom = (nDotH * nDotH) * (a2 - 1.0) + 1.0;
  return a2 / max(PI * denom * denom, 0.0001);
}

// Smith Schlick-GGX geometry term for realistic microfacet self-shadowing
float geometrySchlickGGX(float nDotX, float roughness) {
  float r = roughness + 1.0;
  float k = (r * r) / 8.0;
  return nDotX / max(nDotX * (1.0 - k) + k, 0.0001);
}

float geometrySmith(float nDotV, float nDotL, float roughness) {
  return geometrySchlickGGX(nDotV, roughness) * geometrySchlickGGX(nDotL, roughness);
}

// Physical thin-film spectral interference approximation (museum mother-of-pearl / black opal)
vec3 thinFilmIridescence(float nDotV, float slope, float phaseShift) {
  float opd = 3.1 * (1.0 - nDotV) + slope * 1.85 + phaseShift;
  vec3 spectral = 0.5 + 0.5 * cos(6.28318 * (opd * 0.62 + vec3(0.00, 0.33, 0.67)));
  // Luxury opal/prism glass palette with crisp chromatic separation
  return mix(vec3(0.72, 0.80, 0.98), spectral, 0.88);
}

void main() {
  vec2 rawUv = FlutterFragCoord().xy / max(uSize, vec2(1.0));
  float inBounds = step(0.0, rawUv.x) * step(rawUv.x, 1.0) * step(0.0, rawUv.y) * step(rawUv.y, 1.0);
  vec2 uv = clamp(rawUv, vec2(0.001), vec2(0.999));

  // Initial normal sample for subtle parallax relief offset
  vec4 nRaw0 = texture(uNormalTex, uv);
  vec2 parallaxUv = clamp(uv + uLightTilt * (1.0 - nRaw0.b) * 0.014, vec2(0.001), vec2(0.999));

  vec4 albedoSample = texture(uAlbedoTex, parallaxUv);
  vec4 normalSample = texture(uNormalTex, parallaxUv);

  float alpha = albedoSample.a * inBounds;
  float safeAlpha = max(alpha, 0.005);

  // Un-premultiply albedo in case texture decoder premultiplied RGB
  vec3 baseColor = albedoSample.rgb / safeAlpha;

  // Unpack tangent-space normal
  vec3 baseN = normalize(vec3(
      (normalSample.r * 2.0 - 1.0) * 1.28,
      (normalSample.g * 2.0 - 1.0) * 1.28,
      max(normalSample.b * 2.0 - 1.0, 0.14)));

  // Procedural brushed metal / hammered foil micro-grain perturbation
  vec2 centered = uv - vec2(0.5);
  float radialDist = length(centered);
  float radialAngle = atan(centered.y, centered.x + 0.00001);
  float brushedRing = valueNoise(vec2(radialDist * 92.0, radialAngle * 6.0));
  float foilMicro = valueNoise(uv * 115.0) - 0.5;
  float grainStrength = (uRarity < 0.5) ? 0.055 : (uRarity < 1.5 ? 0.085 : 0.045);

  vec2 tangentDir = vec2(-sin(radialAngle), cos(radialAngle));
  vec3 N = normalize(baseN + vec3(
      tangentDir * (brushedRing - 0.5) * grainStrength + vec2(foilMicro * grainStrength * 0.6),
      0.0));

  // View vector smoothly responds to gyroscope / pointer tilt
  vec3 V = normalize(vec3(-uLightTilt.x * 0.48, -uLightTilt.y * 0.48, 1.0));
  float nDotV = clamp(dot(N, V), 0.001, 1.0);
  float baseNDotV = clamp(dot(baseN, V), 0.001, 1.0);

  // Primary warm tungsten key light + opposing cool museum rim light + soft top fill
  vec3 L1 = normalize(vec3(uLightTilt.x * 1.40 + 0.20, uLightTilt.y * 1.40 - 0.34, 1.15));
  vec3 L2 = normalize(vec3(-uLightTilt.x * 0.90 - 0.58, -uLightTilt.y * 0.90 + 0.50, 0.68));
  vec3 L3 = normalize(vec3(uLightTilt.x * 0.45, -0.78 + uLightTilt.y * 0.35, 0.85));

  vec3 H1 = normalize(L1 + V);
  vec3 H2 = normalize(L2 + V);
  vec3 H3 = normalize(L3 + V);

  float nDotL1 = max(dot(N, L1), 0.0);
  float nDotL2 = max(dot(N, L2), 0.0);
  float nDotH1 = max(dot(N, H1), 0.0);
  float nDotH2 = max(dot(N, H2), 0.0);
  float baseNDotH1 = max(dot(baseN, H1), 0.0);
  float baseNDotH3 = max(dot(baseN, H3), 0.0);

  // Material parameters per rarity tier
  float roughness = 0.54;
  float metallic = 0.14;
  float clearcoat = 0.38; // Wax-seal / glazed ceramic enamel coat
  vec3 keyLightCol = vec3(1.00, 0.95, 0.86);
  vec3 rimLightCol = vec3(0.80, 0.76, 0.70);
  vec3 fresnelTint = vec3(0.94, 0.88, 0.78);
  float specBoost = 0.72;

  if (uRarity > 0.5 && uRarity < 1.5) {
    // Tier II: Gilded (Forged 18K brushed brass + warm cloisonne enamel)
    roughness = 0.25;
    metallic = 0.88;
    clearcoat = 0.55;
    keyLightCol = vec3(1.00, 0.93, 0.74);
    rimLightCol = vec3(0.98, 0.80, 0.48);
    fresnelTint = vec3(1.00, 0.88, 0.58);
    specBoost = 1.38;
  } else if (uRarity >= 1.5 && uRarity < 2.5) {
    // Tier III: Obsidian (Polished volcanic glass + silver/teal enamel filigree)
    roughness = 0.14;
    metallic = 0.72;
    clearcoat = 0.82;
    keyLightCol = vec3(0.94, 0.98, 1.00);
    rimLightCol = vec3(0.46, 0.88, 0.84);
    fresnelTint = vec3(0.62, 0.92, 0.90);
    specBoost = 1.65;
  } else if (uRarity >= 2.5) {
    // Tier IV: Prismatic (Holographic thin-film iridescent relic crystal)
    roughness = 0.11;
    metallic = 0.84;
    clearcoat = 0.92;
    keyLightCol = vec3(0.99, 0.97, 1.00);
    rimLightCol = vec3(0.78, 0.84, 1.00);
    fresnelTint = vec3(0.90, 0.93, 1.00);
    specBoost = 1.85;
  }

  // Patina evolution deepens luster & polishes micro-roughness slightly
  roughness = max(0.08, roughness - uPatina * 0.055);

  // Schlick Fresnel
  vec3 F0 = mix(vec3(0.05), baseColor, metallic);
  float fresnelFactor = pow(max(1.0 - nDotV, 0.0), 4.0);
  vec3 F = F0 + (1.0 - F0) * fresnelFactor;

  // Cook-Torrance microfacet specular lobes
  float D1 = distributionGGX(nDotH1, roughness);
  float G1 = geometrySmith(nDotV, max(nDotL1, 0.001), roughness);
  float denom1 = max(4.0 * nDotV * max(nDotL1, 0.001), 0.05);
  vec3 cookTorrance1 = (F * D1 * G1) / denom1;

  float D2 = distributionGGX(nDotH2, min(roughness + 0.15, 0.85));

  // Brushed radial anisotropic shimmer (strongest on Gilded brass & metallic foil)
  float anisoWave = 0.86 + 0.28 * sin(radialAngle * 6.0 + uLightTilt.x * 3.4 - uLightTilt.y * 1.8);
  float aniso = (uRarity > 0.5 && uRarity < 1.5)
      ? anisoWave
      : mix(1.0, anisoWave, 0.22);

  // Clearcoat enamel lacquer highlight (uses smooth unperturbed base normal for glossy pin glaze)
  float coatD = distributionGGX(baseNDotH1, 0.095) * 0.28 + distributionGGX(baseNDotH3, 0.14) * 0.12;
  float coatFresnel = 0.04 + 0.96 * pow(max(1.0 - baseNDotV, 0.0), 5.0);
  vec3 clearcoatSpec = mix(vec3(1.0, 0.98, 0.95), fresnelTint, 0.25) *
      coatD * coatFresnel * clearcoat * (0.55 + 0.45 * nDotL1);

  vec3 diffuse = baseColor * (1.0 - metallic * 0.55) *
      (0.27 + nDotL1 * 0.72 * keyLightCol + nDotL2 * 0.28 * rimLightCol);
  vec3 spec1 = cookTorrance1 * nDotL1 * keyLightCol * specBoost * aniso * 0.95;
  vec3 spec2 = fresnelTint * D2 * nDotL2 * rimLightCol * 0.24;

  // Crisp bevel & grazing rim lighting reacting smoothly to tilt
  float edgeSlope = clamp(1.0 - baseN.z, 0.0, 1.0);
  float bevelCatch = pow(max(dot(normalize(vec3(baseN.xy, 0.25)), L1), 0.0), 3.0) * edgeSlope;
  vec3 rimGlow = fresnelTint * (fresnelFactor * (0.30 + edgeSlope * 0.90) + bevelCatch * 0.55);

  vec3 color = diffuse + spec1 + spec2 + clearcoatSpec + rimGlow * 0.52;

  // Subtle metallic foil micro-sparkle on tilted bevels for Gilded+ tiers
  if (uRarity >= 0.5) {
    float sparkle = smoothstep(0.76, 0.98, valueNoise(uv * 95.0 + uLightTilt * 2.2));
    color += keyLightCol * sparkle * (0.10 + 0.16 * edgeSlope) * nDotL1;
  }

  // Tier III Obsidian: subtle dichromatic mother-of-pearl / teal-gold edge sheen
  if (uRarity >= 1.5 && uRarity < 2.5) {
    vec3 obsidianIrid = thinFilmIridescence(nDotV, edgeSlope * 0.8 + dot(N.xy, uLightTilt), uTime * 0.08);
    color += obsidianIrid * (0.14 * fresnelFactor + 0.22 * edgeSlope);
  }

  // Tier IV Prismatic: rich holographic thin-film dichroic foil dancing across face & sculpted bevels
  if (uRarity >= 2.5) {
    float wave = sin(uv.x * 5.6 - uv.y * 4.8 + uTime * 1.15) * 0.28;
    float holoAngle = dot(N.xy, uLightTilt * 1.55) + radialDist * 0.95 + (uv.x - uv.y) * 0.85;
    vec3 irid = thinFilmIridescence(nDotV, edgeSlope + holoAngle, wave + uTime * 0.14);
    // Modulate the metallic/enamel surface itself with dichroic foil tint so light albedos stay chromatically rich
    color = mix(color, color * mix(vec3(0.78), irid * 1.38, 0.78), 0.52 + 0.30 * edgeSlope);
    color += irid * (0.24 * fresnelFactor + 0.38 * edgeSlope + 0.18 * min(D1 * 0.12, 1.0));
  }

  // Patina warm heirloom seam illumination (grows as life repeats resonate with this relic)
  if (uPatina > 0.01) {
    float pulse = 0.84 + 0.16 * sin(uTime * 1.7);
    vec3 patinaCol = (uRarity >= 2.5) ? vec3(0.84, 0.91, 1.0) : vec3(0.97, 0.80, 0.46);
    color += patinaCol * edgeSlope * uPatina * 0.44 * pulse;
  }

  // Ceremonial awakening caustic light sweep
  if (uRevealFlash > 0.001) {
    float sweepPos = mix(-0.7, 1.7, 1.0 - uRevealFlash);
    float band = exp(-pow((uv.x * 0.8 + uv.y * 0.6 - sweepPos) * 5.5, 2.0));
    color += mix(vec3(1.0, 0.95, 0.86), fresnelTint, 0.35) * band * uRevealFlash * (1.25 + edgeSlope * 1.55);
  }

  // Gentle ACES-like filmic roll-off so highlights feel luminous, never harshly clipped
  color = color / (color + vec3(0.85)) * 1.78;

  float visible = step(0.005, alpha);
  fragColor = vec4(color * alpha * visible, alpha * visible);
}
