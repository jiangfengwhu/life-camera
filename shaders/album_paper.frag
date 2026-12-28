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

  // Warm ivory Xuan paper gallery base tone (#F7F4EE -> #F1ECE2)
  vec3 warmIvory = vec3(0.969, 0.957, 0.933);
  vec3 softXuan = vec3(0.945, 0.925, 0.890);
  vec3 paper = mix(warmIvory, softXuan, smoothstep(0.0, 1.0, uv.y * 0.72 + uv.x * 0.28));

  // Delicate cold-pressed Xuan paper fibers (refined, never muddy)
  vec2 texCoord = frag * 0.36 + vec2(uSeed * 37.0, uSeed * 19.0);
  float coarseTooth = valueNoise(texCoord * 0.14);
  float fineGrain = valueNoise(texCoord * 1.20);
  float hFiber = valueNoise(vec2(frag.x * 0.04, frag.y * 0.65) + uSeed * 11.0);
  float vFiber = valueNoise(vec2(frag.x * 0.60, frag.y * 0.04) + uSeed * 23.0);
  float tooth = (coarseTooth - 0.5) * 0.018 + (fineGrain - 0.5) * 0.014 + (hFiber + vFiber - 1.0) * 0.009;

  // Soft gallery window raking light reacting subtly to tilt/page-turn
  vec2 lightPos = vec2(0.30 + uTilt.x * 0.24, 0.16 + uTilt.y * 0.20 - uPageTurn * 0.15);
  float distToLight = length((uv - lightPos) * vec2(1.0, uSize.y / max(uSize.x, 1.0)));
  float sunWash = exp(-distToLight * 1.45);
  paper += vec3(0.024, 0.021, 0.015) * sunWash;
  paper += vec3(tooth) * (0.90 + 0.25 * sunWash);

  // Sculpted 3D hardcover cloth-bound left spine arc + binding gutter shadow
  float spineCurve = exp(-uv.x * 24.0);
  float spineDeep = exp(-uv.x * 78.0);
  float spineHighlight = exp(-pow((uv.x - 0.018) * 95.0, 2.0));
  float creaseLine = exp(-pow((uv.x - 0.044) * 240.0, 2.0));
  float creaseHighlight = exp(-pow((uv.x - 0.050) * 210.0, 2.0));
  float linenWeave = (valueNoise(vec2(frag.x * 1.4, frag.y * 0.25)) - 0.5) * 0.025 * smoothstep(0.06, 0.0, uv.x);
  paper *= (1.0 - spineCurve * 0.088 - spineDeep * 0.11);
  paper += vec3(0.026, 0.023, 0.019) * spineHighlight + vec3(linenWeave);
  paper -= vec3(0.036, 0.032, 0.028) * creaseLine;
  paper += vec3(0.028, 0.025, 0.020) * creaseHighlight;

  // Crisp right edge multi-sheet stacked Xuan paper deckle & stepped shadows
  float rightEdge = smoothstep(0.955, 1.0, uv.x);
  float stack1 = exp(-pow((uv.x - 0.980) * 560.0, 2.0));
  float stack1Hi = exp(-pow((uv.x - 0.9825) * 560.0, 2.0));
  float stack2 = exp(-pow((uv.x - 0.988) * 560.0, 2.0));
  float stack2Hi = exp(-pow((uv.x - 0.9905) * 560.0, 2.0));
  float stack3 = exp(-pow((uv.x - 0.995) * 560.0, 2.0));
  paper *= (1.0 - rightEdge * 0.055);
  paper -= vec3(0.046, 0.042, 0.036) * (stack1 * 0.55 + stack2 * 0.75 + stack3 * 0.92);
  paper += vec3(0.026, 0.024, 0.020) * (stack1Hi * 0.65 + stack2Hi * 0.72);

  // Subtle horizontal page-turn shadow during swipe
  float turnShadow = abs(uPageTurn) * 0.09;
  float edgeShadow = (uPageTurn > 0.0)
      ? smoothstep(0.55, 1.0, uv.x) * turnShadow
      : smoothstep(0.45, 0.0, uv.x) * turnShadow;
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
