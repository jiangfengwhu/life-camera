#version 460 core

#include <flutter/runtime_effect.glsl>

// Uniform layout:
// 0..1: uSize
// 2:    uProgress (0..1 awakening timeline: 0..0.34 collapse, 0.34..1.0 impact & bloom)
// 3:    uRarity (0=Vellum, 1=Gilded, 2=Obsidian, 3=Prismatic)
// 4:    uTime
uniform vec2 uSize;
uniform float uProgress;
uniform float uRarity;
uniform float uTime;

out vec4 fragColor;

vec3 rarityPalette(float rarity, float angle, float radius, float t) {
  if (rarity < 0.5) {
    return vec3(0.88, 0.82, 0.72); // Vellum warm ivory
  } else if (rarity < 1.5) {
    return vec3(0.95, 0.76, 0.42); // Gilded antique brass
  } else if (rarity < 2.5) {
    return mix(vec3(0.42, 0.85, 0.82), vec3(0.92, 0.68, 0.38), 0.5 + 0.5 * sin(angle * 2.0 + t));
  } else {
    // Prismatic opal dispersion
    vec3 prism = 0.5 + 0.5 * cos(6.28318 * (radius * 0.85 - t * 0.35 + angle / 6.28318 + vec3(0.0, 0.33, 0.67)));
    return mix(vec3(0.86, 0.90, 1.0), prism, 0.78);
  }
}

void main() {
  vec2 uv = FlutterFragCoord().xy / max(uSize, vec2(1.0));
  vec2 p = (uv - 0.5) * vec2(uSize.x / max(uSize.y, 1.0), 1.0);

  float r = length(p);
  float angle = atan(p.y, p.x);
  vec3 tint = rarityPalette(uRarity, angle, r, uTime);

  float alpha = 0.0;
  vec3 col = vec3(0.0);

  // Phase 1: Anticipation light slit & inward pull (0.0 -> 0.36)
  if (uProgress < 0.36) {
    float pt = uProgress / 0.36;
    float collapseR = mix(0.62, 0.04, pt * pt);
    float ring = exp(-pow((r - collapseR) * 26.0, 2.0)) * (0.25 + pt * 0.75);
    float slit = exp(-abs(p.y) * mix(90.0, 22.0, pt)) * exp(-abs(p.x) * 3.5) * pt * (0.4 + uRarity * 0.25);
    float core = exp(-r * r * mix(16.0, 58.0, pt)) * pt;
    float energy = ring * 0.55 + slit + core * 0.8;
    col = tint * energy;
    alpha = clamp(energy * 0.85, 0.0, 0.95);
  } else {
    // Phase 2: Impact shockwave + lingering volumetric museum halo (0.36 -> 1.0)
    float bt = (uProgress - 0.36) / 0.64;
    float waveR = mix(0.03, 0.88, 1.0 - pow(1.0 - bt, 2.4));
    float waveFade = pow(1.0 - bt, 1.35);

    // Primary shockwave ring (with chromatic dispersion on Tier III/IV)
    float ringWidth = mix(30.0, 16.0, bt);
    float ringR = exp(-pow((r - waveR) * ringWidth, 2.0));
    float ringG = exp(-pow((r - waveR + 0.008 * uRarity) * ringWidth, 2.0));
    float ringB = exp(-pow((r - waveR + 0.016 * uRarity) * ringWidth, 2.0));
    vec3 shockCol = vec3(ringR, ringG, ringB) * tint * waveFade * (0.65 + uRarity * 0.35);

    // Secondary fine resonance ring for Epic / Mythic
    float ring2 = 0.0;
    if (uRarity >= 1.5) {
      float waveR2 = max(0.0, waveR - 0.12);
      ring2 = exp(-pow((r - waveR2) * 38.0, 2.0)) * waveFade * 0.55;
    }

    // Subtle volumetric rotating rays behind the medallion
    float rayCount = 6.0 + floor(uRarity) * 4.0;
    float rays = pow(0.5 + 0.5 * cos(angle * rayCount + uTime * 0.55), 4.0);
    float halo = exp(-r * r * 5.2) * (0.32 + 0.28 * rays * (0.4 + uRarity * 0.3));
    float sustain = mix(1.0, 0.52, smoothstep(0.15, 1.0, bt));

    col = shockCol + tint * (ring2 + halo * sustain);
    alpha = clamp(length(col) * 0.72, 0.0, 0.92);
  }

  fragColor = vec4(col * alpha, alpha);
}
