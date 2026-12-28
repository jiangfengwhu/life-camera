#version 460 core

#include <flutter/runtime_effect.glsl>

// Hyper-realistic heavyweight cotton rag album page shader (120Hz iOS/Android).
// Renders cold-pressed cotton paper tooth, subtle woven linen fibers, curved
// Smyth-sewn left bookbinding spine gutter shadow, stacked right page edges,
// directional window sunlight reacting to tilt/page-turn, and optional
// circular paper deboss indentation beneath an embossed seal.
//
// Uniform layout:
// 0..1: uSize (px)
// 2..3: uTilt (-1..1 device tilt / scroll velocity for living paper light)
// 4:    uPageTurn (-1..1 page turn offset during vertical scroll)
// 5:    uSeed (per-page organic fiber variation)
// 6..7: uSealCenterUv (normalized UV of embossed seal, or -1 if none)
uniform vec2 uSize;
uniform vec2 uTilt;
uniform float uPageTurn;
uniform float uSeed;
uniform vec2 uSealCenterUv;

out vec4 fragColor;

float hash21(vec2 p) {
  p = fract(p * vec2(123.34, 456.21));
  p += dot(p, p + 45.32);
  return fract(p.x * p.y);
}

float valueNoise(vec2 p) {
  vec2 i = floor(p);
  vec2 f = fract(p);
  vec2 u = f * f * (3.0 - 2.0 * f);
  float a = hash21(i);
  float b = hash21(i + vec2(1.0, 0.0));
  float c = hash21(i + vec2(0.0, 1.0));
  float d = hash21(i + vec2(1.0, 1.0));
  return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

void main() {
  vec2 frag = FlutterFragCoord().xy;
  vec2 uv = frag / max(uSize, vec2(1.0));

  // Warm museum cotton rag paper base tone (#EAE1D2)
  vec3 warmIvory = vec3(0.922, 0.888, 0.832);
  vec3 agedCream = vec3(0.878, 0.834, 0.768);
  vec3 paper = mix(warmIvory, agedCream, smoothstep(0.0, 1.0, uv.y * 0.75 + uv.x * 0.25));

  // Multi-scale cold-pressed cotton paper tooth & delicate horizontal/vertical linen fibers
  vec2 texCoord = frag * 0.34 + vec2(uSeed * 37.0, uSeed * 19.0);
  float coarseTooth = valueNoise(texCoord * 0.16);
  float fineGrain = valueNoise(texCoord * 1.15);
  float hFiber = valueNoise(vec2(frag.x * 0.045, frag.y * 0.62) + uSeed * 11.0);
  float vFiber = valueNoise(vec2(frag.x * 0.58, frag.y * 0.04) + uSeed * 23.0);
  float tooth = (coarseTooth - 0.5) * 0.036 + (fineGrain - 0.5) * 0.026 + (hFiber + vFiber - 1.0) * 0.015;

  // Directional raking sunlight across paper fibers (shifts with gyroscope / page curl)
  vec2 lightPos = vec2(0.28 + uTilt.x * 0.25, 0.18 + uTilt.y * 0.22 - uPageTurn * 0.18);
  float distToLight = length((uv - lightPos) * vec2(1.0, uSize.y / max(uSize.x, 1.0)));
  float sunWash = exp(-distToLight * 1.35);
  paper += vec3(0.048, 0.040, 0.026) * sunWash;
  paper += vec3(tooth) * (0.95 + 0.35 * sunWash);

  // Authentic Smyth-sewn left bookbinding spine gutter shadow + subtle fold crease highlight
  float spineCurve = exp(-uv.x * 26.0);
  float spineDeep = exp(-uv.x * 78.0);
  float creaseLine = exp(-pow((uv.x - 0.048) * 260.0, 2.0));
  float creaseHighlight = exp(-pow((uv.x - 0.052) * 240.0, 2.0));
  paper *= (1.0 - spineCurve * 0.16 - spineDeep * 0.18);
  paper -= vec3(0.045, 0.040, 0.035) * creaseLine;
  paper += vec3(0.028, 0.024, 0.020) * creaseHighlight;

  // Right edge subtle deckle shadow & stacked archival page thickness lines
  float rightEdge = smoothstep(0.955, 1.0, uv.x);
  float stack1 = exp(-pow((uv.x - 0.986) * 520.0, 2.0));
  float stack2 = exp(-pow((uv.x - 0.993) * 520.0, 2.0));
  paper *= (1.0 - rightEdge * 0.085);
  paper -= vec3(0.075, 0.068, 0.060) * (stack1 * 0.7 + stack2 * 0.9);

  // Top & bottom ultra-soft physical page turn shadow when swiping
  float turnShadow = abs(uPageTurn) * 0.16;
  float edgeShadow = (uPageTurn > 0.0)
      ? smoothstep(0.55, 1.0, uv.y) * turnShadow
      : smoothstep(0.45, 0.0, uv.y) * turnShadow;
  paper *= (1.0 - edgeShadow);

  // Optional debossed circular indentation on cotton paper beneath an embossed seal
  float hasSeal = step(0.0, uSealCenterUv.x);
  vec2 sealDelta = (uv - uSealCenterUv) * vec2(uSize.x / max(uSize.y, 1.0), 1.0);
  float sealDist = length(sealDelta);
  float debossOuter = exp(-pow((sealDist - 0.056) * 95.0, 2.0)) * hasSeal;
  float debossInner = smoothstep(0.060, 0.046, sealDist) * hasSeal;
  // Upper-left shadow inside deboss + lower-right paper rim catchlight
  float dirFactor = clamp(dot(normalize(sealDelta + vec2(0.0001)), normalize(vec2(-0.7, -0.7))), -1.0, 1.0);
  paper -= vec3(0.042, 0.038, 0.034) * debossInner * 0.55;
  paper += vec3(0.032, 0.028, 0.022) * debossOuter * (-dirFactor);

  // Subtle warm archival corner vignette
  vec2 centered = uv - 0.5;
  float vig = 1.0 - dot(centered, centered) * 0.14;
  paper = clamp(paper * vig, 0.0, 1.0);

  fragColor = vec4(paper, 1.0);
}
