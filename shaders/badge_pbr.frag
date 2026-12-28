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

// GGX / Trowbridge-Reitz Normal Distribution Function
float distributionGGX(float nDotH, float roughness) {
  float a = roughness * roughness;
  float a2 = a * a;
  float denom = (nDotH * nDotH) * (a2 - 1.0) + 1.0;
  return a2 / max(PI * denom * denom, 0.0001);
}

// Smith Schlick-GGX Geometry Masking-Shadowing Function
float geometrySchlickGGX(float nDotV, float roughness) {
  float r = roughness + 1.0;
  float k = (r * r) / 8.0;
  return nDotV / max(nDotV * (1.0 - k) + k, 0.0001);
}

float geometrySmith(float nDotV, float nDotL, float roughness) {
  return geometrySchlickGGX(nDotV, roughness) * geometrySchlickGGX(nDotL, roughness);
}

// Schlick Fresnel approximation
vec3 fresnelSchlick(float cosTheta, vec3 F0) {
  return F0 + (1.0 - F0) * pow(clamp(1.0 - cosTheta, 0.0, 1.0), 5.0);
}

// Physical thin-film spectral interference (museum mother-of-pearl / black opal)
vec3 thinFilmIridescence(float nDotV, float slope, float phaseShift) {
  float opd = 2.8 * (1.0 - nDotV) + slope * 1.55 + phaseShift;
  vec3 spectral = 0.5 + 0.5 * cos(6.28318 * (opd * 0.56 + vec3(0.00, 0.33, 0.67)));
  return mix(vec3(0.80, 0.87, 1.00), spectral, 0.74);
}

// Full Cook-Torrance microfacet specular lobe
vec3 cookTorranceSpecular(
  float nDotV,
  float nDotL,
  float nDotH,
  float hDotV,
  float roughness,
  vec3 F0
) {
  float D = distributionGGX(nDotH, roughness);
  float G = geometrySmith(nDotV, nDotL, roughness);
  vec3 F = fresnelSchlick(hDotV, F0);
  float denom = max(4.0 * nDotV * nDotL, 0.001);
  return (D * G * F) / denom;
}

void main() {
  vec2 rawUv = FlutterFragCoord().xy / max(uSize, vec2(1.0));
  float inBounds = step(0.0, rawUv.x) * step(rawUv.x, 1.0) *
                   step(0.0, rawUv.y) * step(rawUv.y, 1.0);
  vec2 uv = clamp(rawUv, vec2(0.001), vec2(0.999));

  // Two-step normal micro-parallax depth offset driven by physical tilt
  vec4 nRaw0 = texture(uNormalTex, uv);
  float h0 = 1.0 - clamp(nRaw0.b, 0.0, 1.0);
  vec2 step1Uv = clamp(uv + uLightTilt * h0 * 0.011, vec2(0.001), vec2(0.999));
  vec4 nRaw1 = texture(uNormalTex, step1Uv);
  float h1 = 1.0 - clamp(nRaw1.b, 0.0, 1.0);
  vec2 parallaxUv = clamp(
    uv + uLightTilt * ((h0 + h1) * 0.5) * 0.017,
    vec2(0.001),
    vec2(0.999)
  );

  vec4 albedoSample = texture(uAlbedoTex, parallaxUv);
  vec4 normalSample = texture(uNormalTex, parallaxUv);

  float alpha = albedoSample.a * inBounds;
  float safeAlpha = max(alpha, 0.005);

  // Un-premultiply albedo in case texture decoder premultiplied RGB
  vec3 baseColor = albedoSample.rgb / safeAlpha;

  // Unpack sculpted tangent-space normal with enhanced relief crispness
  vec3 N = normalize(vec3(
    (normalSample.r * 2.0 - 1.0) * 1.38,
    (normalSample.g * 2.0 - 1.0) * 1.38,
    max(normalSample.b * 2.0 - 1.0, 0.12)
  ));
  // Smooth macro dome normal for clearcoat lacquer reflection
  vec2 dome = (uv - vec2(0.5)) * 2.0;
  vec3 Ncoat = normalize(mix(N, normalize(vec3(dome * 0.28, 1.0)), 0.55));

  // View vector shifts organically with physical tilt
  vec3 V = normalize(vec3(-uLightTilt.x * 0.48, -uLightTilt.y * 0.48, 1.0));
  float nDotV = clamp(dot(N, V), 0.001, 1.0);
  float nCoatDotV = clamp(dot(Ncoat, V), 0.001, 1.0);

  // Museum three-point lighting: warm tungsten key + cool architectural rim + zenith fill
  vec3 L1 = normalize(vec3(uLightTilt.x * 1.42 + 0.22, uLightTilt.y * 1.42 - 0.36, 1.15));
  vec3 L2 = normalize(vec3(-uLightTilt.x * 0.90 - 0.58, -uLightTilt.y * 0.90 + 0.54, 0.72));
  vec3 H1 = normalize(L1 + V);
  vec3 H2 = normalize(L2 + V);

  float nDotL1 = max(dot(N, L1), 0.0);
  float nDotL2 = max(dot(N, L2), 0.0);
  float nDotH1 = max(dot(N, H1), 0.0);
  float nDotH2 = max(dot(N, H2), 0.0);
  float h1DotV = max(dot(H1, V), 0.0);
  float h2DotV = max(dot(H2, V), 0.0);

  // Distinct physical material profiles per rarity tier
  // Tier I: Vellum (素笺 - warm artisanal porcelain/paper relief)
  float roughness = 0.56;
  float metallic = 0.06;
  float clearcoat = 0.16;
  float clearcoatRough = 0.34;
  vec3 keyLightCol = vec3(1.00, 0.95, 0.87);
  vec3 rimLightCol = vec3(0.80, 0.76, 0.70);
  vec3 fresnelTint = vec3(0.95, 0.88, 0.78);
  float specBoost = 0.72;

  if (uRarity > 0.5 && uRarity < 1.5) {
    // Tier II: Gilded (鎏金 - forged 18K brushed antique brass)
    roughness = 0.25;
    metallic = 0.90;
    clearcoat = 0.42;
    clearcoatRough = 0.16;
    keyLightCol = vec3(1.00, 0.92, 0.70);
    rimLightCol = vec3(0.96, 0.78, 0.44);
    fresnelTint = vec3(1.00, 0.86, 0.52);
    specBoost = 1.38;
  } else if (uRarity >= 1.5 && uRarity < 2.5) {
    // Tier III: Obsidian (曜石 - mirror-polished volcanic glass + jade rim)
    roughness = 0.14;
    metallic = 0.64;
    clearcoat = 0.82;
    clearcoatRough = 0.08;
    keyLightCol = vec3(0.92, 0.98, 1.00);
    rimLightCol = vec3(0.42, 0.88, 0.84);
    fresnelTint = vec3(0.55, 0.94, 0.90);
    specBoost = 1.55;
  } else if (uRarity >= 2.5) {
    // Tier IV: Prismatic (溯光 - thin-film iridescent crystal relic)
    roughness = 0.11;
    metallic = 0.84;
    clearcoat = 0.92;
    clearcoatRough = 0.07;
    keyLightCol = vec3(0.98, 0.97, 1.00);
    rimLightCol = vec3(0.76, 0.84, 1.00);
    fresnelTint = vec3(0.88, 0.93, 1.00);
    specBoost = 1.72;
  }

  // Heirloom patina evolution polishes micro-roughness and enriches clearcoat lacquer
  roughness = max(0.07, roughness - uPatina * 0.055);
  clearcoat = clamp(clearcoat + uPatina * 0.28, 0.0, 1.0);
  clearcoatRough = max(0.06, clearcoatRough - uPatina * 0.05);

  // Dielectric vs metallic base reflectance F0
  vec3 F0 = mix(vec3(0.045), baseColor, metallic);

  // Anisotropic radial brushed-metal shimmer for Gilded brass
  float radialAngle = atan(dome.y, dome.x);
  float aniso = 1.0;
  if (uRarity > 0.5 && uRarity < 1.5) {
    aniso = 0.86 + 0.28 * sin(radialAngle * 6.0 + uLightTilt.x * 3.2);
  }

  // Cook-Torrance GGX specular lobes for key + rim lights
  vec3 spec1 = cookTorranceSpecular(nDotV, nDotL1, nDotH1, h1DotV, roughness, F0) *
               nDotL1 * keyLightCol * specBoost * aniso * 0.68;
  vec3 spec2 = cookTorranceSpecular(nDotV, nDotL2, nDotH2, h2DotV, min(roughness + 0.14, 0.85), F0) *
               nDotL2 * rimLightCol * 0.42;

  // Clearcoat (清漆包浆光泽) dielectric lacquer layer over sculpted surface
  float nCoatDotL1 = max(dot(Ncoat, L1), 0.0);
  float nCoatDotH1 = max(dot(Ncoat, H1), 0.0);
  float Dcoat = distributionGGX(nCoatDotH1, clearcoatRough);
  float Fcoat = 0.04 + 0.96 * pow(clamp(1.0 - nCoatDotV, 0.0, 1.0), 5.0);
  vec3 coatSpec = vec3(1.0, 0.98, 0.94) * Dcoat * nCoatDotL1 * clearcoat * (0.20 + Fcoat * 0.65);

  // Energy-conserving diffuse term
  vec3 kS = fresnelSchlick(nDotV, F0);
  vec3 kD = (vec3(1.0) - kS) * (1.0 - metallic * 0.72);
  vec3 diffuse = kD * baseColor * (0.28 + nDotL1 * 0.76 * keyLightCol + nDotL2 * 0.26 * rimLightCol);

  // Schlick Fresnel grazing edge rim reflection
  float edgeSlope = clamp(1.0 - N.z, 0.0, 1.0);
  float fresnelEdge = pow(clamp(1.0 - nDotV, 0.0, 1.0), 4.0);
  vec3 rimGlow = fresnelTint * fresnelEdge * (0.26 + edgeSlope * 0.92);

  vec3 color = diffuse + spec1 + spec2 + coatSpec * 0.34 + rimGlow * 0.46;

  // Tier IV Prismatic: thin-film spectral dispersion dancing across sculpted bevels
  if (uRarity >= 2.5) {
    float wave = sin(uv.x * 5.2 - uv.y * 4.1 + uTime * 1.15) * 0.22;
    vec3 irid = thinFilmIridescence(
      nDotV,
      edgeSlope + dot(N.xy, uLightTilt),
      wave + uTime * 0.12
    );
    color += irid * (0.28 * fresnelEdge + 0.44 * edgeSlope + 0.18 * Dcoat * 0.12);
  }

  // Heirloom patina warm seam luster
  if (uPatina > 0.01) {
    float pulse = 0.84 + 0.16 * sin(uTime * 1.7);
    vec3 patinaCol = (uRarity >= 2.5)
      ? vec3(0.84, 0.92, 1.00)
      : vec3(0.98, 0.80, 0.46);
    color += patinaCol * edgeSlope * uPatina * 0.40 * pulse;
  }

  // Ceremonial awakening caustic light sweep
  if (uRevealFlash > 0.001) {
    float sweepPos = mix(-0.7, 1.7, 1.0 - uRevealFlash);
    float band = exp(-pow((uv.x * 0.8 + uv.y * 0.6 - sweepPos) * 5.5, 2.0));
    color += mix(vec3(1.0, 0.95, 0.86), fresnelTint, 0.35) *
             band * uRevealFlash * (1.2 + edgeSlope * 1.5);
  }

  // Filmic ACES-like highlight roll-off
  color = color / (color + vec3(0.85)) * 1.78;

  float visible = step(0.005, alpha);
  fragColor = vec4(color * alpha * visible, alpha * visible);
}
