#version 460 core

#include <flutter/runtime_effect.glsl>

// Hyper-realistic heavyweight cotton rag & archival Xuan/journal paper shader (120Hz iOS/Android).
// Renders multi-scale cold-pressed cotton grain, organic mulberry/linen fibers & cellulose flecks,
// micro-relief raking sunlight with subtle blind-embossed / warm foil book-cover sheen,
// curved Smyth-sewn left bookbinding spine gutter shadow, stacked right page edges,
// and optional circular paper deboss indentation beneath an embossed seal.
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

// 3-octave rotated fBm for organic cotton pulp clouds & cold-pressed tooth
float paperFbm(vec2 p) {
  float value = 0.0;
  float amp = 0.5;
  mat2 rot = mat2(0.80, -0.60, 0.60, 0.80);
  for (int i = 0; i < 3; i++) {
    value += amp * valueNoise(p);
    p = rot * p * 2.04 + vec2(13.7, 29.1);
    amp *= 0.5;
  }
  return value;
}

// Organic Xuan / hand-journal mulberry & linen fiber heightfield
float paperHeight(vec2 frag, float seed) {
  vec2 seedOffset = vec2(seed * 37.0, seed * 19.0);
  vec2 baseCoord = frag * 0.34 + seedOffset;

  // Multi-scale cotton pulp & fine tooth
  float pulp = paperFbm(baseCoord * 0.14);
  float fineGrain = valueNoise(baseCoord * 1.25);

  // Anisotropic woven linen & organic curved Xuan mulberry fibers
  float hFiber = valueNoise(vec2(frag.x * 0.038, frag.y * 0.58) + seed * 11.0);
  float vFiber = valueNoise(vec2(frag.x * 0.54, frag.y * 0.036) + seed * 23.0);
  vec2 diagA = mat2(0.866, -0.5, 0.5, 0.866) * frag;
  float xuanStrand = valueNoise(vec2(diagA.x * 0.024, diagA.y * 0.42) + seed * 41.0);
  float xuanFiber = smoothstep(0.66, 0.92, xuanStrand);

  return (pulp - 0.5) * 0.52 +
      (fineGrain - 0.5) * 0.28 +
      (hFiber + vFiber - 1.0) * 0.22 +
      xuanFiber * 0.18;
}

void main() {
  vec2 frag = FlutterFragCoord().xy;
  vec2 uv = frag / max(uSize, vec2(1.0));
  float aspect = uSize.y / max(uSize.x, 1.0);

  // Warm museum cotton rag / Xuan journal base tone (#EFE7D8 -> #E3D6C0)
  vec3 warmIvory = vec3(0.955, 0.924, 0.868);
  vec3 agedCream = vec3(0.910, 0.862, 0.788);
  vec3 deckleWarm = vec3(0.868, 0.808, 0.722);

  float pageGrad = smoothstep(0.0, 1.0, uv.y * 0.72 + uv.x * 0.28);
  vec3 paper = mix(warmIvory, agedCream, pageGrad);

  // Organic multi-scale paper height & micro-relief raking normal
  float hC = paperHeight(frag, uSeed);
  float hX = paperHeight(frag + vec2(1.4, 0.0), uSeed);
  float hY = paperHeight(frag + vec2(0.0, 1.4), uSeed);
  vec3 microNormal = normalize(vec3((hC - hX) * 1.45, (hC - hY) * 1.45, 1.0));

  // Subtle natural plant cellulose / bark micro-flecks typical of handmade archival journal paper
  float fleckNoise = valueNoise(frag * 0.48 + vec2(uSeed * 71.0, uSeed * 53.0));
  float fleckMask = smoothstep(0.895, 0.965, fleckNoise) *
      smoothstep(0.55, 0.92, valueNoise(frag * 0.09 + uSeed * 17.0));
  paper = mix(paper, vec3(0.70, 0.61, 0.49), fleckMask * 0.14);

  // Directional raking window sunlight across paper fibers (reacts to gyroscope & page curl)
  vec2 lightPos = vec2(0.28 + uTilt.x * 0.26, 0.18 + uTilt.y * 0.22 - uPageTurn * 0.18);
  vec2 toLight = (lightPos - uv) * vec2(1.0, aspect);
  float distToLight = length(toLight);
  float sunWash = exp(-distToLight * 1.25);

  vec3 lightDir = normalize(vec3(toLight.x * 1.4, toLight.y * 1.4, 0.85));
  float rakingDiffuse = dot(microNormal, lightDir);
  vec3 viewDir = normalize(vec3(-uTilt.x * 0.35, -uTilt.y * 0.35, 1.0));
  vec3 halfVec = normalize(lightDir + viewDir);
  float satinSheen = pow(max(dot(microNormal, halfVec), 0.0), 18.0);

  // Warm sunlight + tactile micro-relief tooth + subtle paper satin/foil sheen
  paper += vec3(0.048, 0.038, 0.020) * sunWash;
  paper += vec3(hC * 0.050 + (rakingDiffuse - 0.78) * 0.036) * (0.90 + 0.35 * sunWash);
  paper += vec3(0.034, 0.027, 0.015) * satinSheen * (0.35 + 0.65 * sunWash);

  // Authentic Smyth-sewn left bookbinding spine gutter shadow + embossed fold crease & subtle foil catchlight
  float spineCurve = exp(-uv.x * 24.0);
  float spineDeep = exp(-uv.x * 74.0);
  float creaseLine = exp(-pow((uv.x - 0.048) * 250.0, 2.0));
  float creaseHighlight = exp(-pow((uv.x - 0.0525) * 230.0, 2.0));
  float spineTiltGlow = clamp(0.65 + uTilt.x * 0.45, 0.25, 1.15);

  paper *= (1.0 - spineCurve * 0.165 - spineDeep * 0.19);
  paper -= vec3(0.048, 0.042, 0.036) * creaseLine;
  paper += vec3(0.034, 0.028, 0.020) * creaseHighlight * spineTiltGlow;

  // Subtle blind-debossed archival folio frame margin along the hardcover page
  float marginX = min(abs(uv.x - 0.085), abs(uv.x - 0.945));
  float marginY = min(abs(uv.y - 0.042), abs(uv.y - 0.958));
  float inFrameX = step(0.085, uv.x) * step(uv.x, 0.945);
  float inFrameY = step(0.042, uv.y) * step(uv.y, 0.958);
  float frameDeboss = max(
      exp(-pow(marginX * 420.0, 2.0)) * inFrameY,
      exp(-pow(marginY * 420.0, 2.0)) * inFrameX);
  float frameFoil = max(
      exp(-pow((marginX - 0.0022) * 420.0, 2.0)) * inFrameY,
      exp(-pow((marginY - 0.0018) * 420.0, 2.0)) * inFrameX);
  paper -= vec3(0.022, 0.019, 0.015) * frameDeboss * 0.55;
  paper += vec3(0.024, 0.019, 0.012) * frameFoil * (0.35 + 0.45 * sunWash);

  // Right edge subtle deckle warmth & stacked archival page thickness lines
  float rightEdge = smoothstep(0.950, 1.0, uv.x);
  float stack1 = exp(-pow((uv.x - 0.985) * 520.0, 2.0));
  float stack2 = exp(-pow((uv.x - 0.992) * 520.0, 2.0));
  float stack3 = exp(-pow((uv.x - 0.997) * 560.0, 2.0));
  paper = mix(paper, deckleWarm, rightEdge * 0.24);
  paper *= (1.0 - rightEdge * 0.08);
  paper -= vec3(0.075, 0.068, 0.058) * (stack1 * 0.65 + stack2 * 0.85 + stack3 * 0.70);

  // Top & bottom ultra-soft physical page turn shadow when swiping
  float turnShadow = abs(uPageTurn) * 0.17;
  float edgeShadow = (uPageTurn > 0.0)
      ? smoothstep(0.54, 1.0, uv.y) * turnShadow
      : smoothstep(0.46, 0.0, uv.y) * turnShadow;
  paper *= (1.0 - edgeShadow);

  // Optional debossed circular indentation on cotton paper beneath an embossed seal
  // with subtle blind-embossed rim catchlight & warm antique foil luster
  float hasSeal = step(0.0, uSealCenterUv.x);
  vec2 sealDelta = (uv - uSealCenterUv) * vec2(uSize.x / max(uSize.y, 1.0), 1.0);
  float sealDist = length(sealDelta);
  float debossOuter = exp(-pow((sealDist - 0.057) * 92.0, 2.0)) * hasSeal;
  float debossBevel = exp(-pow((sealDist - 0.051) * 140.0, 2.0)) * hasSeal;
  float debossInner = smoothstep(0.060, 0.044, sealDist) * hasSeal;
  vec2 light2D = normalize(vec2(-0.68 + uTilt.x * 0.35, -0.72 + uTilt.y * 0.35));
  float dirFactor = clamp(dot(normalize(sealDelta + vec2(0.0001)), light2D), -1.0, 1.0);
  paper -= vec3(0.046, 0.041, 0.035) * debossInner * 0.56;
  paper += vec3(0.038, 0.032, 0.022) * debossOuter * (-dirFactor);
  paper += vec3(0.032, 0.024, 0.012) * debossBevel * max(-dirFactor, 0.0);

  // Soft warm archival corner vignette
  vec2 centered = uv - 0.5;
  float radial = dot(centered, centered);
  float vig = 1.0 - radial * 0.17;
  vec3 warmVignetteTint = mix(vec3(1.0), vec3(0.96, 0.93, 0.89), clamp(radial * 1.4, 0.0, 1.0));
  paper = clamp(paper * vig * warmVignetteTint, 0.0, 1.0);

  fragColor = vec4(paper, 1.0);
}
