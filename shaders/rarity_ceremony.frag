#version 460 core

#include <flutter/runtime_effect.glsl>

// Cinematic awakening ceremony & liquid-glass/foil reveal shader.
// Combines domain-warped liquid-glass shimmer, chromatic shockwave dispersion,
// drifting gilded/prismatic foil sparks, and warm 35mm darkroom film grain.
//
// Uniform layout:
// 0..1: uSize
// 2:    uProgress (0..1 awakening timeline: 0..0.36 collapse, 0.36..1.0 impact & bloom)
// 3:    uRarity (0=Vellum, 1=Gilded, 2=Obsidian, 3=Prismatic)
// 4:    uTime
uniform vec2 uSize;
uniform float uProgress;
uniform float uRarity;
uniform float uTime;

out vec4 fragColor;

float hash12(vec2 p) {
  vec3 p3 = fract(vec3(p.xyx) * 0.1031);
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.x + p3.y) * p3.z);
}

float valueNoise(vec2 p) {
  vec2 i = floor(p);
  vec2 f = fract(p);
  vec2 u = f * f * (3.0 - 2.0 * f);
  return mix(
      mix(hash12(i), hash12(i + vec2(1.0, 0.0)), u.x),
      mix(hash12(i + vec2(0.0, 1.0)), hash12(i + vec2(1.0, 1.0)), u.x),
      u.y);
}

float fbm(vec2 p) {
  float value = 0.0;
  float amp = 0.5;
  mat2 rot = mat2(0.80, 0.60, -0.60, 0.80);
  for (int i = 0; i < 3; i++) {
    value += amp * valueNoise(p);
    p = rot * p * 2.05 + vec2(11.3, 23.7);
    amp *= 0.5;
  }
  return value;
}

vec3 rarityPalette(float rarity, float angle, float radius, float t) {
  if (rarity < 0.5) {
    return mix(vec3(0.90, 0.84, 0.74), vec3(0.98, 0.92, 0.82), 0.5 + 0.5 * sin(angle * 2.0 + t * 0.8));
  } else if (rarity < 1.5) {
    return mix(vec3(0.94, 0.75, 0.40), vec3(1.00, 0.88, 0.58), 0.5 + 0.5 * sin(angle * 3.0 - t));
  } else if (rarity < 2.5) {
    return mix(vec3(0.42, 0.86, 0.82), vec3(0.94, 0.70, 0.40), 0.5 + 0.5 * sin(angle * 2.0 + t));
  } else {
    // Prismatic opal liquid-glass dispersion
    vec3 prism = 0.5 + 0.5 * cos(6.28318 * (radius * 0.88 - t * 0.35 + angle / 6.28318 + vec3(0.0, 0.33, 0.67)));
    return mix(vec3(0.88, 0.91, 1.0), prism, 0.80);
  }
}

void main() {
  vec2 frag = FlutterFragCoord().xy;
  vec2 uv = frag / max(uSize, vec2(1.0));
  vec2 p = (uv - 0.5) * vec2(uSize.x / max(uSize.y, 1.0), 1.0);

  float r = length(p);
  float angle = atan(p.y, p.x + 0.00001);

  // Liquid-glass domain-warped caustic shimmer field
  float liquidField = fbm(p * 3.2 + vec2(uTime * 0.35, -uTime * 0.25));
  float foilShimmer = pow(clamp(0.5 + 0.5 * sin(r * 16.0 - uTime * 2.2 + liquidField * 4.5), 0.0, 1.0), 3.0);

  vec3 tint = rarityPalette(uRarity, angle, r, uTime);
  vec3 warmDarkroom = vec3(0.96, 0.84, 0.66);

  float alpha = 0.0;
  vec3 col = vec3(0.0);

  // Phase 1: Anticipation liquid-light slit & inward foil pull (0.0 -> 0.36)
  if (uProgress < 0.36) {
    float pt = clamp(uProgress / 0.36, 0.0, 1.0);
    float collapseR = mix(0.64, 0.035, pt * pt);
    float ring = exp(-pow((r - collapseR + (liquidField - 0.5) * 0.025) * 26.0, 2.0)) * (0.28 + pt * 0.72);
    float slit = exp(-abs(p.y + (liquidField - 0.5) * 0.015) * mix(92.0, 20.0, pt)) *
        exp(-abs(p.x) * 3.2) * pt * (0.45 + uRarity * 0.25);
    float core = exp(-r * r * mix(16.0, 56.0, pt)) * pt;
    float energy = ring * 0.58 + slit + core * 0.85 + foilShimmer * core * 0.35;
    col = mix(tint, warmDarkroom, 0.18) * energy;
    alpha = clamp(energy * 0.88, 0.0, 0.96);
  } else {
    // Phase 2: Impact liquid-glass shockwave + lingering volumetric museum halo (0.36 -> 1.0)
    float bt = clamp((uProgress - 0.36) / 0.64, 0.0, 1.0);
    float waveR = mix(0.03, 0.90, 1.0 - pow(max(1.0 - bt, 0.0), 2.4));
    float waveFade = pow(max(1.0 - bt, 0.0), 1.32);

    // Primary liquid-glass shockwave ring with organic caustic wobble & chromatic dispersion
    float ringWidth = mix(30.0, 15.0, bt);
    float wobble = (liquidField - 0.5) * 0.024;
    float disp = 0.0085 * (0.5 + uRarity);
    float ringR = exp(-pow((r - waveR + wobble) * ringWidth, 2.0));
    float ringG = exp(-pow((r - waveR + wobble + disp) * ringWidth, 2.0));
    float ringB = exp(-pow((r - waveR + wobble + disp * 2.0) * ringWidth, 2.0));
    vec3 shockCol = vec3(ringR, ringG, ringB) * tint * waveFade * (0.70 + uRarity * 0.36);

    // Secondary fine resonance foil ring for Epic / Mythic
    float ring2 = 0.0;
    if (uRarity >= 1.5) {
      float waveR2 = max(0.0, waveR - 0.11);
      ring2 = exp(-pow((r - waveR2 - wobble * 0.5) * 38.0, 2.0)) * waveFade * 0.58;
    }

    // Subtle volumetric rotating museum rays + liquid-glass caustic sheen behind the medallion
    float rayCount = 6.0 + floor(uRarity) * 4.0;
    float rays = pow(max(0.5 + 0.5 * cos(angle * rayCount + uTime * 0.52 + liquidField * 0.8), 0.0), 4.0);
    float halo = exp(-r * r * 5.0) * (0.32 + 0.28 * rays * (0.45 + uRarity * 0.28) + foilShimmer * 0.14);
    float sustain = mix(1.0, 0.54, smoothstep(0.15, 1.0, bt));

    // Delicate drifting archival foil sparks expanding gently after impact
    vec2 sparkGrid = floor((p * 11.0) - normalize(p + vec2(0.0001)) * bt * 2.2);
    float sparkRnd = hash12(sparkGrid);
    float sparkDist = length(fract((p * 11.0) - normalize(p + vec2(0.0001)) * bt * 2.2) - 0.5);
    float spark = smoothstep(0.14, 0.0, sparkDist) * step(0.86, sparkRnd) *
        exp(-r * 2.8) * waveFade * (0.5 + 0.5 * sin(uTime * 5.0 + sparkRnd * 20.0));

    col = shockCol + tint * (ring2 + halo * sustain) + mix(tint, warmDarkroom, 0.45) * spark * 0.75;

    // Warm darkroom tungsten glow & subtle 35mm film grain for archival richness
    float grain = (hash12(frag + fract(uTime * 0.6) * 100.0) - 0.5) * 0.032;
    col = max(col + col * grain * 2.2, vec3(0.0));
    col = col / (col + vec3(0.95)) * 1.55;
    alpha = clamp(length(col) * 0.74, 0.0, 0.94);
  }

  fragColor = vec4(col * alpha, alpha);
}
