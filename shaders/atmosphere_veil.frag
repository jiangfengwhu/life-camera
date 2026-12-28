#version 460 core

#include <flutter/runtime_effect.glsl>

// Breathing obsidian darkroom & celestial velvet atmosphere shader.
// Uses Book of Shaders domain-warped fBm nebula drift, soft organic ripples,
// subtle low-contrast starfield/celestial dust, and liquid-light scanning waves.
//
// Uniform layout:
// 0..1: uSize
// 2:    uTime
// 3:    uScanIntensity (0=ambient darkroom, 1=Decision semantic resonance scanning)
// 4..6: uAccentColor (RGB)
uniform vec2 uSize;
uniform float uTime;
uniform float uScanIntensity;
uniform vec3 uAccentColor;

out vec4 fragColor;

float hash12(vec2 p) {
  vec3 p3 = fract(vec3(p.xyx) * 0.1031);
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.x + p3.y) * p3.z);
}

vec2 hash22(vec2 p) {
  vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.xx + p3.yz) * p3.zy);
}

float valueNoise(vec2 p) {
  vec2 i = floor(p);
  vec2 f = fract(p);
  vec2 u = f * f * (3.0 - 2.0 * f);
  float a = hash12(i);
  float b = hash12(i + vec2(1.0, 0.0));
  float c = hash12(i + vec2(0.0, 1.0));
  float d = hash12(i + vec2(1.0, 1.0));
  return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

// Book of Shaders 4-octave rotated fBm
float fbm(vec2 p) {
  float value = 0.0;
  float amp = 0.5;
  mat2 rot = mat2(0.80, 0.60, -0.60, 0.80);
  for (int i = 0; i < 4; i++) {
    value += amp * valueNoise(p);
    p = rot * p * 2.02 + vec2(17.1, 31.7);
    amp *= 0.5;
  }
  return value;
}

// Subtle low-contrast celestial starfield & floating archival gold/silver dust
float starLayer(vec2 p, float scale, float density, float t) {
  vec2 gv = fract(p * scale) - 0.5;
  vec2 id = floor(p * scale);
  vec2 rnd = hash22(id);
  float spawn = step(density, rnd.x);
  vec2 starPos = (rnd - 0.5) * 0.68;
  float d = length(gv - starPos);
  float twinkle = 0.55 + 0.45 * sin(t * (1.1 + rnd.y * 2.2) + rnd.x * 6.28318);
  float core = smoothstep(0.095, 0.0, d);
  return core * core * spawn * twinkle;
}

void main() {
  vec2 frag = FlutterFragCoord().xy;
  vec2 uv = frag / max(uSize, vec2(1.0));
  float aspect = uSize.x / max(uSize.y, 1.0);
  vec2 p = (uv - 0.5) * vec2(aspect, 1.0);

  // Deep obsidian velvet darkroom base
  vec3 base = vec3(0.039, 0.036, 0.033);

  // Slow domain-warped fBm nebula & mist drift
  float t = uTime * 0.14;
  vec2 warp = vec2(
      fbm(p * 1.85 + vec2(t * 0.65, -t * 0.42)),
      fbm(p * 1.85 + vec2(-t * 0.38, t * 0.54) + vec2(5.2, 1.3)));
  float nebula = fbm(p * 2.35 + (warp - 0.5) * 1.15 + vec2(t * 0.25, t * 0.18));
  float mist = smoothstep(0.24, 0.84, nebula);

  // Soft organic concentric darkroom ripples
  float ripplePhase = length(p * vec2(0.95, 1.15)) * 7.5 - uTime * 0.52 + (warp.x - 0.5) * 2.4;
  float softRipple = (0.5 + 0.5 * sin(ripplePhase)) * exp(-dot(p, p) * 2.2);

  // Upper-left celestial/tungsten safelight wash & opposing warm archival glow
  vec2 lightA = vec2(-0.24 + sin(t * 0.8) * 0.04, -0.32 + cos(t * 0.6) * 0.03);
  vec2 lightB = vec2(0.28 + cos(t * 0.7) * 0.03, 0.28 + sin(t * 0.5) * 0.04);
  float glowA = exp(-dot(p - lightA, p - lightA) * 2.0);
  float glowB = exp(-dot(p - lightB, p - lightB) * 2.4);

  vec3 col = base;
  col += uAccentColor * glowA * (0.072 + 0.048 * mist);
  col += uAccentColor * mist * 0.028;
  col += vec3(0.34, 0.27, 0.20) * glowB * (0.045 + 0.025 * warp.y);
  col += mix(uAccentColor, vec3(0.86, 0.78, 0.66), 0.45) * softRipple * 0.022;

  // Subtle multi-layer celestial dust & distant micro-stars
  float starsFar = starLayer(p + vec2(t * 0.03, -t * 0.02), 18.0, 0.84, uTime);
  float starsNear = starLayer(p + vec2(-t * 0.05, t * 0.035) + vec2(3.7, 9.1), 10.5, 0.88, uTime * 0.8);
  vec3 starTint = mix(vec3(0.92, 0.86, 0.76), uAccentColor + vec3(0.22), 0.45);
  col += starTint * (starsFar * 0.14 + starsNear * 0.11) * (0.55 + 0.45 * mist);

  // Decision model semantic scanning caustic developing bath
  if (uScanIntensity > 0.001) {
    float waveY = fract(uTime * 0.34);
    float distortedY = uv.y + (warp.x - 0.5) * 0.045;
    float scanBand = exp(-pow((distortedY - waveY) * 6.8, 2.0));
    float scanRipple = 0.5 + 0.5 * sin(length(p) * 14.5 - uTime * 3.4 + (warp.y - 0.5) * 3.2);
    float centerHalo = exp(-dot(p, p) * 2.9);
    vec3 scanCol = mix(uAccentColor, vec3(1.0, 0.92, 0.78), 0.25);
    col += scanCol * (scanBand * 0.15 + centerHalo * scanRipple * 0.18 + mist * 0.04) * uScanIntensity;
  }

  // Smooth radial obsidian vignette
  float vig = clamp(1.0 - dot(p, p) * 0.62, 0.28, 1.0);
  col *= vig;

  // Subtle 35mm silver-halide film grain
  float grain = (hash12(frag + fract(uTime * 0.5) * 100.0) - 0.5) * 0.020;
  col = clamp(col + grain, 0.0, 1.0);

  fragColor = vec4(col, 1.0);
}
