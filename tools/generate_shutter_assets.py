#!/usr/bin/env python3
"""Physically-based procedural renderer for machined Leica-inspired mechanical shutter assets.

Generates two 512x512 transparent RGBA PNGs in `assets/objects/`:
1. `shutter_ring_brass.png` — Static machined antique brass outer collar with:
   - 72 precision radial knurling teeth with 3D normal-mapped lighting
   - Concentric lathe-turning micro-grooves
   - 45-degree mirror-chamfered specular top bevel
   - Deep recessed black-lacquer shutter socket well
2. `shutter_core_knurled.png` — Depressible inner shutter core with:
   - Machined brass retaining lip with fine concentric lathe brushing
   - Dark anodized concave finger dish
   - Central convex ruby/cinnabar enamel jewel button with curved glass dome
     specular catchlight and warm internal subsurface glow
"""

from __future__ import annotations

import math
import os
from PIL import Image

REPO_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_DIR = os.path.join(REPO_ROOT, "assets", "objects")
SIZE = 512
HALF = SIZE / 2.0


def clamp(v: float, lo: float = 0.0, hi: float = 1.0) -> float:
    return lo if v < lo else (hi if v > hi else v)


def smoothstep(edge0: float, edge1: float, x: float) -> float:
    t = clamp((x - edge0) / max(edge1 - edge0, 1e-6))
    return t * t * (3.0 - 2.0 * t)


def lerp(a: float, b: float, t: float) -> float:
    return a + (b - a) * t


def normalize3(x: float, y: float, z: float) -> tuple[float, float, float]:
    inv = 1.0 / max(math.sqrt(x * x + y * y + z * z), 1e-6)
    return x * inv, y * inv, z * inv


def shade_metal(
    nx: float,
    ny: float,
    nz: float,
    base_rgb: tuple[float, float, float],
    roughness: float,
    aniso_angle: float,
    metallic: float = 0.92,
) -> tuple[float, float, float]:
    """Museum three-point studio softbox shading for machined brass & anodized alloy."""
    # Key light (top-left warm studio tungsten)
    l1x, l1y, l1z = normalize3(-0.52, -0.62, 0.78)
    # Rim light (bottom-right cool gallery fill)
    l2x, l2y, l2z = normalize3(0.65, 0.52, 0.55)
    # View vector (orthogonal + slight top bias)
    vx, vy, vz = 0.0, 0.0, 1.0

    ndotl1 = max(0.0, nx * l1x + ny * l1y + nz * l1z)
    ndotl2 = max(0.0, nx * l2x + ny * l2y + nz * l2z)
    ndotv = max(0.05, nx * vx + ny * vy + nz * vz)

    # Half vectors
    h1x, h1y, h1z = normalize3(l1x + vx, l1y + vy, l1z + vz)
    h2x, h2y, h2z = normalize3(l2x + vx, l2y + vy, l2z + vz)
    ndoth1 = max(0.0, nx * h1x + ny * h1y + nz * h1z)
    ndoth2 = max(0.0, nx * h2x + ny * h2y + nz * h2z)

    # Studio IBL reflection approximation (keeps brass luminous & warm, never muddy)
    rx = 2.0 * ndotv * nx - vx
    ry = 2.0 * ndotv * ny - vy
    sky_t = clamp(0.5 - ry * 0.55 - rx * 0.25)
    studio_band = math.exp(-((ry + 0.35) ** 2) * 5.0) * 0.42
    env_r = lerp(0.32, 1.02, sky_t) + studio_band * 1.05
    env_g = lerp(0.25, 0.90, sky_t) + studio_band * 0.92
    env_b = lerp(0.16, 0.68, sky_t) + studio_band * 0.68

    # Anisotropic lathe radial shimmer
    aniso = 0.88 + 0.24 * math.cos(aniso_angle * 2.0 + 0.85) ** 2

    spec_pow1 = lerp(120.0, 14.0, roughness)
    spec_pow2 = lerp(60.0, 10.0, roughness)
    spec1 = (ndoth1 ** spec_pow1) * (1.35 - roughness * 0.7) * aniso
    spec2 = (ndoth2 ** spec_pow2) * (0.48 - roughness * 0.22)

    fresnel = (1.0 - ndotv) ** 4.0

    br, bg, bb = base_rgb
    # Diffuse + IBL metallic reflection + sharp studio speculars
    r = br * (0.28 + 0.58 * ndotl1 + 0.22 * ndotl2) * (1.0 - metallic * 0.45)
    g = bg * (0.28 + 0.58 * ndotl1 + 0.22 * ndotl2) * (1.0 - metallic * 0.45)
    b = bb * (0.28 + 0.58 * ndotl1 + 0.22 * ndotl2) * (1.0 - metallic * 0.45)

    r += br * env_r * metallic * 0.62 + lerp(1.0, br, 0.42) * spec1 + 0.96 * spec2 + br * fresnel * 0.38
    g += bg * env_g * metallic * 0.62 + lerp(0.95, bg, 0.42) * spec1 + 0.84 * spec2 + bg * fresnel * 0.34
    b += bb * env_b * metallic * 0.62 + lerp(0.84, bb, 0.42) * spec1 + 0.60 * spec2 + bb * fresnel * 0.24

    # Filmic highlight compression
    r = r / (r + 0.72) * 1.58
    g = g / (g + 0.72) * 1.58
    b = b / (b + 0.72) * 1.58
    return clamp(r), clamp(g), clamp(b)


def generate_shutter_ring_brass() -> Image.Image:
    """Render 512x512 machined knurled antique brass outer shutter collar & deep socket."""
    buf = bytearray(SIZE * SIZE * 4)
    outer_r = 242.0
    knurl_inner = 208.0
    chamfer_inner = 186.0
    socket_lip = 172.0

    brass_warm = (0.88, 0.70, 0.40)
    brass_deep = (0.68, 0.51, 0.26)
    brass_bright = (0.96, 0.82, 0.53)
    obsidian_well = (0.10, 0.095, 0.092)

    for y in range(SIZE):
        dy = y - HALF + 0.5
        row_off = y * SIZE * 4
        for x in range(SIZE):
            dx = x - HALF + 0.5
            dist = math.hypot(dx, dy)
            ang = math.atan2(dy, dx)

            # Precision 72-tooth radial knurling silhouette modulation
            knurl_wave = math.sin(ang * 72.0)
            knurl_profile = outer_r + knurl_wave * 2.4
            edge = knurl_profile - dist
            if edge <= -1.5:
                continue

            alpha = clamp((edge + 1.5) / 3.0)
            ux = dx / max(dist, 1e-6)
            uy = dy / max(dist, 1e-6)
            # Tangent vector
            tx = -uy
            ty = ux

            if dist >= knurl_inner:
                # Outer machined knurled brass collar
                t = clamp((dist - knurl_inner) / (outer_r - knurl_inner))
                # Tangential slope from knurling teeth
                tooth_slope = math.cos(ang * 72.0) * 0.72
                # Radial curvature + outer lip bevel
                radial_slope = (t - 0.35) * 0.85
                nx, ny, nz = normalize3(
                    ux * radial_slope + tx * tooth_slope,
                    uy * radial_slope + ty * tooth_slope,
                    0.82,
                )
                # Fine concentric lathe micro-grooves
                groove = 0.94 + 0.06 * math.sin(dist * 2.6)
                valley_ao = 0.78 + 0.22 * (0.5 + 0.5 * knurl_wave)
                base = (
                    brass_warm[0] * groove * valley_ao,
                    brass_warm[1] * groove * valley_ao,
                    brass_warm[2] * groove * valley_ao,
                )
                r, g, b = shade_metal(nx, ny, nz, base, roughness=0.28, aniso_angle=ang)

            elif dist >= chamfer_inner:
                # 45-degree mirror-chamfered top specular bevel ring
                t = (dist - chamfer_inner) / (knurl_inner - chamfer_inner)
                # Steep inward-facing chamfer near inner edge, crown near middle
                slope = -0.68 * math.cos(t * math.pi)
                nx, ny, nz = normalize3(ux * slope, uy * slope, 0.76)
                lathe = 0.96 + 0.04 * math.sin(dist * 3.8)
                base = (
                    brass_bright[0] * lathe,
                    brass_bright[1] * lathe,
                    brass_bright[2] * lathe,
                )
                r, g, b = shade_metal(nx, ny, nz, base, roughness=0.14, aniso_angle=ang)

            elif dist >= socket_lip:
                # Recessed inner brass retaining shoulder stepping into the black socket
                t = (dist - socket_lip) / (chamfer_inner - socket_lip)
                nx, ny, nz = normalize3(-ux * 0.82, -uy * 0.82, 0.56)
                ao = 0.45 + 0.55 * t
                base = (brass_deep[0] * ao, brass_deep[1] * ao, brass_deep[2] * ao)
                r, g, b = shade_metal(nx, ny, nz, base, roughness=0.26, aniso_angle=ang)

            else:
                # Deep recessed black-lacquer mechanical shutter socket well
                t = dist / socket_lip
                # Inner cylindrical wall darkening + subtle bottom-right light catch
                wall_ao = smoothstep(1.0, 0.78, t)
                nx, ny, nz = normalize3(-ux * 0.35 * t, -uy * 0.35 * t, 0.94)
                r, g, b = shade_metal(
                    nx, ny, nz, obsidian_well, roughness=0.42, aniso_angle=ang, metallic=0.25
                )
                # Deep shadow cast from upper-left outer collar onto socket floor
                cast_shadow = clamp(1.0 - max(0.0, (-ux * 0.6 - uy * 0.7)) * (t ** 2.2) * 0.68)
                r *= (0.42 + 0.58 * wall_ao) * cast_shadow
                g *= (0.42 + 0.58 * wall_ao) * cast_shadow
                b *= (0.42 + 0.58 * wall_ao) * cast_shadow

            idx = row_off + x * 4
            buf[idx] = int(clamp(r) * 255)
            buf[idx + 1] = int(clamp(g) * 255)
            buf[idx + 2] = int(clamp(b) * 255)
            buf[idx + 3] = int(alpha * 255)

    return Image.frombytes("RGBA", (SIZE, SIZE), bytes(buf))


def generate_shutter_core_knurled() -> Image.Image:
    """Render 512x512 depressible shutter core with brass rim, concave dish & ruby jewel."""
    buf = bytearray(SIZE * SIZE * 4)
    core_outer = 172.0
    brass_rim_inner = 152.0
    dish_outer = 152.0
    jewel_bezel = 54.0
    jewel_r = 44.0

    brass_warm = (0.90, 0.72, 0.42)
    anodized_black = (0.14, 0.132, 0.128)

    for y in range(SIZE):
        dy = y - HALF + 0.5
        row_off = y * SIZE * 4
        for x in range(SIZE):
            dx = x - HALF + 0.5
            dist = math.hypot(dx, dy)
            ang = math.atan2(dy, dx)

            edge = core_outer - dist
            if edge <= -1.5:
                continue

            alpha = clamp((edge + 1.5) / 3.0)
            ux = dx / max(dist, 1e-6)
            uy = dy / max(dist, 1e-6)

            if dist >= brass_rim_inner:
                # Machined antique brass inner bezel with fine concentric lathe brushing
                t = (dist - brass_rim_inner) / (core_outer - brass_rim_inner)
                # Convex rounded chamfer across rim
                slope = (t - 0.48) * 1.15
                nx, ny, nz = normalize3(ux * slope, uy * slope, 0.78)
                lathe = 0.93 + 0.07 * math.sin(dist * 3.4)
                base = (
                    brass_warm[0] * lathe,
                    brass_warm[1] * lathe,
                    brass_warm[2] * lathe,
                )
                r, g, b = shade_metal(nx, ny, nz, base, roughness=0.18, aniso_angle=ang)

            elif dist >= jewel_bezel:
                # Dark anodized concave finger-rest dish with concentric machined micro-rings
                t = (dist - jewel_bezel) / (dish_outer - jewel_bezel)
                # Gently concave bowl normal pointing inward
                slope = -0.32 * (0.35 + 0.65 * t)
                nx, ny, nz = normalize3(ux * slope, uy * slope, 0.94)
                concentric = 0.92 + 0.08 * math.sin(dist * 2.2)
                base = (
                    anodized_black[0] * concentric,
                    anodized_black[1] * concentric,
                    anodized_black[2] * concentric,
                )
                r, g, b = shade_metal(
                    nx, ny, nz, base, roughness=0.30, aniso_angle=ang, metallic=0.45
                )
                # Subtle contact AO near outer brass lip and inner ruby bezel
                lip_ao = 0.62 + 0.38 * smoothstep(1.0, 0.86, t)
                inner_ao = 0.72 + 0.28 * smoothstep(0.0, 0.14, t)
                r *= lip_ao * inner_ao
                g *= lip_ao * inner_ao
                b *= lip_ao * inner_ao

            elif dist >= jewel_r:
                # Fine gold/brass bezel setting holding the ruby enamel cabochon
                t = (dist - jewel_r) / (jewel_bezel - jewel_r)
                slope = (t - 0.5) * 1.4
                nx, ny, nz = normalize3(ux * slope, uy * slope, 0.74)
                r, g, b = shade_metal(nx, ny, nz, (0.94, 0.78, 0.48), roughness=0.14, aniso_angle=ang)

            else:
                # Convex ruby / cinnabar Leica enamel dome with curved glass specular highlight
                t = clamp(dist / jewel_r)
                dome_z = math.sqrt(max(0.05, 1.0 - t * t * 0.78))
                nx, ny, nz = normalize3(ux * t * 0.88, uy * t * 0.88, dome_z)

                # Deep ruby/cinnabar enamel body with warm subsurface bottom-right internal glow
                l1x, l1y, l1z = normalize3(-0.55, -0.62, 0.76)
                h1x, h1y, h1z = normalize3(l1x, l1y, l1z + 1.0)
                ndotl = max(0.0, nx * l1x + ny * l1y + nz * l1z)
                ndoth = max(0.0, nx * h1x + ny * h1y + nz * h1z)

                # Internal caustics glow on opposite (bottom-right) side of glass cabochon
                caustic = max(0.0, ux * 0.58 + uy * 0.62) * (t ** 1.4) * 0.48
                # Rim darkening inside jewel edge
                edge_depth = 1.0 - 0.45 * (t ** 3.0)

                r = (0.58 + 0.36 * ndotl + caustic) * edge_depth
                g = (0.12 + 0.12 * ndotl + caustic * 0.32) * edge_depth
                b = (0.09 + 0.08 * ndotl + caustic * 0.18) * edge_depth

                # Crisp curved enamel glass dome specular highlight + secondary rim glint
                glass_spec = (ndoth ** 95.0) * 1.35 + (ndoth ** 22.0) * 0.24
                rim_fresnel = ((1.0 - dome_z) ** 3.2) * 0.28
                r = clamp(r + glass_spec * 1.0 + rim_fresnel * 0.95)
                g = clamp(g + glass_spec * 0.94 + rim_fresnel * 0.52)
                b = clamp(b + glass_spec * 0.88 + rim_fresnel * 0.40)

            idx = row_off + x * 4
            buf[idx] = int(clamp(r) * 255)
            buf[idx + 1] = int(clamp(g) * 255)
            buf[idx + 2] = int(clamp(b) * 255)
            buf[idx + 3] = int(alpha * 255)

    return Image.frombytes("RGBA", (SIZE, SIZE), bytes(buf))


def main() -> None:
    os.makedirs(OUT_DIR, exist_ok=True)
    ring_path = os.path.join(OUT_DIR, "shutter_ring_brass.png")
    core_path = os.path.join(OUT_DIR, "shutter_core_knurled.png")

    print("Rendering machined brass outer shutter collar...")
    ring_img = generate_shutter_ring_brass()
    ring_img.save(ring_path, "PNG")
    print(f"Saved {ring_path} ({ring_img.size})")

    print("Rendering knurled shutter core & ruby enamel dome...")
    core_img = generate_shutter_core_knurled()
    core_img.save(core_path, "PNG")
    print(f"Saved {core_path} ({core_img.size})")


if __name__ == "__main__":
    main()
