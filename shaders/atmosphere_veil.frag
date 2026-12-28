#version 460 core

#include <flutter/runtime_effect.glsl>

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

void main() {
  vec2 frag = FlutterFragCoord().xy;
  vec2 uv = frag / max(uSize, vec2(1.0));
  vec2 p = (uv - 0.5) * vec2(uSize.x / max(uSize.y, 1.0), 1.0);

  // Obsidian darkroom base
  vec3 base = vec3(0.043, 0.039, 0.035);

  // Slow organic warm darkroom light drift
  float t = uTime * 0.24;
  float n1 = sin(p.x * 2.6 + t) * cos(p.y * 2.1 - t * 0.7);
  float n2 = sin((p.x - p.y) * 3.4 - t * 1.1) * 0.5;
  float mist = smoothstep(-0.8, 1.2, n1 + n2);

  // Soft upper-left tungsten darkroom safelight wash
  float glowA = exp(-dot(p - vec2(-0.22, -0.34), p - vec2(-0.22, -0.34)) * 2.1);
  float glowB = exp(-dot(p - vec2(0.28, 0.30), p - vec2(0.28, 0.30)) * 2.5);

  vec3 col = base;
  col += uAccentColor * glowA * (0.085 + 0.03 * mist);
  col += vec3(0.32, 0.26, 0.20) * glowB * 0.055;

  // Decision model semantic scanning caustic developing bath
  if (uScanIntensity > 0.001) {
    float waveY = fract(uTime * 0.38);
    float scanBand = exp(-pow((uv.y - waveY) * 7.0, 2.0));
    float ripple = 0.5 + 0.5 * sin(length(p) * 14.0 - uTime * 3.6 + n1 * 2.2);
    float centerHalo = exp(-dot(p, p) * 3.2);
    col += uAccentColor * (scanBand * 0.16 + centerHalo * ripple * 0.20) * uScanIntensity;
  }

  // Radial darkroom vignette
  float vig = clamp(1.0 - dot(p, p) * 0.65, 0.28, 1.0);
  col *= vig;

  // Subtle 35mm silver-halide film grain
  float grain = (hash12(frag + fract(uTime) * 100.0) - 0.5) * 0.022;
  col = clamp(col + grain, 0.0, 1.0);

  fragColor = vec4(col, 1.0);
}
