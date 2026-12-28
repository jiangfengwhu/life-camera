#!/usr/bin/env python3
"""Physically-based procedural renderer for 3D Collector's Atelier Desk objects.

Upgraded to 18-degree elevated studio perspective with genuine 3D side-wall
thickness, crisp specular bevel rims, multi-coated optical glass reflections,
and soft baked contact ambient occlusion.

Generates four 512x512 transparent RGBA PNGs in `assets/objects/`:
1. `relic_box_walnut.png` — 3D elevated walnut wood & brass-clasp badge box
2. `camera_rangefinder_top.png` — 3D elevated vintage brass & leatherette rangefinder camera
3. `astrolabe_watch_brass.png` — 3D elevated brass astrolabe pocket watch
4. `brass_stamp_seal.png` — 3D lathe-turned brass stamp seal for Awakening Ceremony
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


def sd_rounded_box(px: float, py: float, bx: float, by: float, r: float) -> float:
    qx = abs(px) - bx + r
    qy = abs(py) - by + r
    return math.hypot(max(qx, 0.0), max(qy, 0.0)) + min(max(qx, qy), 0.0) - r


def shade_pbr(
    nx: float,
    ny: float,
    nz: float,
    base_rgb: tuple[float, float, float],
    roughness: float,
    metallic: float = 0.9,
    aniso: float = 1.0,
    rim_boost: float = 0.36,
) -> tuple[float, float, float]:
    """Warm top-left tungsten atelier lamp + cool right fill + crisp specular rim."""
    l1x, l1y, l1z = normalize3(-0.54, -0.62, 0.78)
    l2x, l2y, l2z = normalize3(0.64, 0.44, 0.56)
    l3x, l3y, l3z = normalize3(-0.12, -0.88, 0.45)  # Top rim grazing light
    vx, vy, vz = 0.0, 0.0, 1.0

    ndotl1 = max(0.0, nx * l1x + ny * l1y + nz * l1z)
    ndotl2 = max(0.0, nx * l2x + ny * l2y + nz * l2z)
    ndotl3 = max(0.0, nx * l3x + ny * l3y + nz * l3z)
    ndotv = max(0.04, nz)

    h1x, h1y, h1z = normalize3(l1x + vx, l1y + vy, l1z + vz)
    h2x, h2y, h2z = normalize3(l2x + vx, l2y + vy, l2z + vz)
    h3x, h3y, h3z = normalize3(l3x + vx, l3y + vy, l3z + vz)
    ndoth1 = max(0.0, nx * h1x + ny * h1y + nz * h1z)
    ndoth2 = max(0.0, nx * h2x + ny * h2y + nz * h2z)
    ndoth3 = max(0.0, nx * h3x + ny * h3y + nz * h3z)

    ry = 2.0 * ndotv * ny - vy
    rx = 2.0 * ndotv * nx - vx
    sky_t = clamp(0.50 - ry * 0.55 - rx * 0.22)
    band = math.exp(-((ry + 0.32) ** 2) * 5.8) * 0.46
    env_r = lerp(0.22, 1.02, sky_t) + band * 1.12
    env_g = lerp(0.18, 0.88, sky_t) + band * 0.94
    env_b = lerp(0.13, 0.66, sky_t) + band * 0.68

    spec_pow1 = lerp(135.0, 14.0, roughness)
    spec_pow2 = lerp(65.0, 12.0, roughness)
    spec_pow3 = lerp(90.0, 18.0, roughness)
    spec1 = (ndoth1 ** spec_pow1) * (1.35 - roughness * 0.72) * aniso
    spec2 = (ndoth2 ** spec_pow2) * (0.42 - roughness * 0.20)
    spec3 = (ndoth3 ** spec_pow3) * (0.65 - roughness * 0.35) * rim_boost
    fresnel = (1.0 - ndotv) ** 3.4

    br, bg, bb = base_rgb
    diff = (0.24 + 0.62 * ndotl1 + 0.18 * ndotl2 + 0.10 * ndotl3) * (1.0 - metallic * 0.48)
    r = (
        br * diff
        + br * env_r * metallic * 0.62
        + lerp(1.0, br, 0.38) * (spec1 + spec3)
        + 0.92 * spec2
        + lerp(0.95, br, 0.5) * fresnel * rim_boost
    )
    g = (
        bg * diff
        + bg * env_g * metallic * 0.62
        + lerp(0.95, bg, 0.38) * (spec1 + spec3)
        + 0.84 * spec2
        + lerp(0.88, bg, 0.5) * fresnel * rim_boost
    )
    b = (
        bb * diff
        + bb * env_b * metallic * 0.62
        + lerp(0.84, bb, 0.38) * (spec1 + spec3)
        + 0.68 * spec2
        + lerp(0.75, bb, 0.5) * fresnel * rim_boost
    )

    # Filmic ACES-like tone map
    r = r / (r + 0.76) * 1.54
    g = g / (g + 0.76) * 1.54
    b = b / (b + 0.76) * 1.54
    return clamp(r), clamp(g), clamp(b)


def walnut_color(x: float, y: float, dark_shift: float = 1.0) -> tuple[float, float, float]:
    """Rich organic dark walnut wood grain with subtle cathedral figure."""
    wave = math.sin(y * 0.088 + math.sin(x * 0.022) * 2.6 + math.cos(y * 0.032) * 1.3)
    fine = math.sin(y * 0.48 + x * 0.035) * 0.5 + 0.5
    pores = math.sin(x * 0.9 + y * 0.15) * 0.5 + 0.5
    grain = 0.5 + 0.5 * wave
    t = clamp(grain * 0.68 + fine * 0.24 + pores * 0.08)
    r = lerp(0.15, 0.35, t) * dark_shift
    g = lerp(0.085, 0.21, t) * dark_shift
    b = lerp(0.052, 0.13, t) * dark_shift
    return r, g, b


def vulcanite_pebble(x: float, y: float) -> tuple[float, float, float]:
    """Tactile pebbled black Leica vulcanite leatherette micro-normal perturbation."""
    gx = math.sin(x * 0.82 + math.sin(y * 0.35) * 1.2)
    gy = math.sin(y * 0.82 + math.cos(x * 0.35) * 1.2)
    bump = gx * gy
    return gx * 0.18, gy * 0.18, 0.92 + 0.08 * bump


def generate_relic_box_walnut() -> Image.Image:
    """512x512 18-deg elevated 3D walnut specimen box with thick front wall,
    mitered lid, brass corner brackets, smooth inlaid plaque, and 3D wrap clasp."""
    buf = bytearray(SIZE * SIZE * 4)
    brass = (0.87, 0.69, 0.38)
    brass_bright = (0.96, 0.82, 0.52)
    brass_dark = (0.58, 0.43, 0.20)

    for y in range(SIZE):
        py = y - HALF + 0.5
        row_off = y * SIZE * 4
        for x in range(SIZE):
            px = x - HALF + 0.5

            # Baked soft contact AO shadow beneath the 3D box base
            d_shadow = sd_rounded_box(px - 6.0, py - 146.0, 204.0, 56.0, 28.0)
            shadow_a = 0.0
            if d_shadow < 34.0:
                shadow_a = (1.0 - smoothstep(-8.0, 34.0, d_shadow)) * 0.56

            # 3D Elevated Geometry:
            # 1) Upper beveled walnut lid (shifted up, slightly foreshortened)
            lid_cy = -36.0
            d_lid = sd_rounded_box(px, py - lid_cy, 196.0, 124.0, 20.0)
            # 2) Thick 3D front vertical box wall below the lid
            wall_cy = 104.0
            d_wall = sd_rounded_box(px, py - wall_cy, 192.0, 62.0, 18.0)
            # 3) Rear brass hinges peeking over top edge of lid
            d_hinge_l = sd_rounded_box(px + 98.0, py + 162.0, 22.0, 8.0, 3.0)
            d_hinge_r = sd_rounded_box(px - 98.0, py + 162.0, 22.0, 8.0, 3.0)
            # 4) 3D wrap-around brass front clasp spanning lid edge down onto front wall
            d_clasp = sd_rounded_box(px, py - 106.0, 34.0, 34.0, 7.0)

            d_solid = min(d_lid, d_wall, d_hinge_l, d_hinge_r, d_clasp)

            if d_solid > 1.8:
                if shadow_a > 0.004:
                    idx = row_off + x * 4
                    buf[idx] = 8
                    buf[idx + 1] = 5
                    buf[idx + 2] = 3
                    buf[idx + 3] = int(shadow_a * 255)
                continue

            alpha = clamp((1.8 - d_solid) / 3.0)
            r = g = b = 0.0

            if d_clasp <= 1.0:
                # 3D stepped brass clasp with upper tongue + lower lock plate + domed latch pin
                clasp_y = py - 106.0
                c_nx = clamp(px / 34.0, -1.0, 1.0) * 0.45
                c_ny = clamp(clasp_y / 34.0, -1.0, 1.0) * 0.42
                if clasp_y < -8.0:
                    # Upper tongue wrapping from lid lip
                    nx, ny, nz = normalize3(c_nx, -0.32 + c_ny * 0.3, 0.85)
                    brush = 0.94 + 0.06 * math.sin(px * 1.4)
                    r, g, b = shade_pbr(nx, ny, nz, (brass_bright[0] * brush, brass_bright[1] * brush, brass_bright[2] * brush), 0.18, 0.94)
                else:
                    # Front vertical clasp face
                    dist_pin = math.hypot(px, clasp_y - 10.0)
                    if dist_pin < 9.5:
                        pt = dist_pin / 9.5
                        nx, ny, nz = normalize3(px / 9.5 * 0.72, (clasp_y - 10.0) / 9.5 * 0.72, math.sqrt(max(0.1, 1.0 - pt * pt * 0.55)))
                        r, g, b = shade_pbr(nx, ny, nz, brass_bright, 0.12, 0.96)
                    else:
                        nx, ny, nz = normalize3(c_nx, 0.25 + c_ny * 0.3, 0.82)
                        brush = 0.93 + 0.07 * math.sin(px * 1.5)
                        r, g, b = shade_pbr(nx, ny, nz, (brass[0] * brush, brass[1] * brush, brass[2] * brush), 0.24, 0.92)
                # Horizontal hinge crease across clasp
                if -9.5 < clasp_y < -6.5:
                    r *= 0.42
                    g *= 0.42
                    b *= 0.42
            elif d_lid <= 1.0:
                # Upper 3D beveled walnut lid (tilted 18 deg toward viewer)
                ly = py - lid_cy
                bevel_t = smoothstep(-22.0, 0.0, d_lid)
                bx_n = (1.0 if px > 0 else -1.0) * smoothstep(168.0, 196.0, abs(px))
                by_n = (1.0 if ly > 0 else -1.0) * smoothstep(98.0, 124.0, abs(ly))
                nx, ny, nz = normalize3(bx_n * 0.56 * bevel_t, -0.18 + by_n * 0.56 * bevel_t, 0.88)

                in_corner = (abs(px) > 136.0 and abs(ly) > 74.0) and (
                    abs(px) > 172.0 or abs(ly) > 102.0
                )
                d_inlay = abs(sd_rounded_box(px, ly, 166.0, 96.0, 11.0))
                d_plaque = sd_rounded_box(px, ly - 2.0, 88.0, 34.0, 5.5)

                if in_corner:
                    rivet_d = min(
                        math.hypot(abs(px) - 182.0, abs(ly) - 88.0),
                        math.hypot(abs(px) - 154.0, abs(ly) - 112.0),
                    )
                    if rivet_d < 4.5:
                        r, g, b = shade_pbr(-0.22, -0.28, 0.94, brass_bright, 0.14, 0.96)
                    else:
                        brush = 0.94 + 0.06 * math.sin((px + py) * 0.85)
                        r, g, b = shade_pbr(nx, ny, nz, (brass[0] * brush, brass[1] * brush, brass[2] * brush), 0.20, 0.93)
                elif d_plaque <= 0.0:
                    # Smooth continuous brushed brass nameplate (no center seam!)
                    edge_t = smoothstep(-4.5, 0.0, d_plaque)
                    # Smooth gradient normal at plaque border
                    pnx = clamp(px / 88.0, -1.0, 1.0) * edge_t * 0.28
                    pny = clamp((ly - 2.0) / 34.0, -1.0, 1.0) * edge_t * 0.28 - 0.14
                    pnx, pny, pnz = normalize3(pnx, pny, 0.95)
                    brush = 0.93 + 0.07 * math.sin(py * 2.2 + math.sin(px * 0.05))
                    rivet_d = min(
                        math.hypot(px + 73.0, ly - 2.0),
                        math.hypot(px - 73.0, ly - 2.0),
                    )
                    if rivet_d < 4.4:
                        r, g, b = shade_pbr(-0.28, -0.32, 0.90, brass_bright, 0.12, 0.96)
                    else:
                        r, g, b = shade_pbr(pnx, pny, pnz, (brass[0] * brush, brass[1] * brush, brass[2] * brush), 0.22, 0.92)
                elif d_inlay < 1.8:
                    r, g, b = shade_pbr(nx, ny, nz, brass_bright, 0.16, 0.94)
                else:
                    wr, wg, wb = walnut_color(px, py * 1.15)
                    plaque_ao = 0.72 + 0.28 * smoothstep(0.0, 12.0, d_plaque)
                    r, g, b = shade_pbr(nx, ny, nz, (wr * plaque_ao, wg * plaque_ao, wb * plaque_ao), 0.34, 0.16)

                # Crisp warm specular rim along front-bottom lip of the lid
                if 116.0 < ly < 123.0 and abs(px) < 184.0:
                    r = clamp(r + 0.16)
                    g = clamp(g + 0.13)
                    b = clamp(b + 0.08)
            elif d_wall <= 1.0:
                # Thick 3D front vertical walnut box wall (shaded darker for true 3D depth)
                wy = py - wall_cy
                wall_t = clamp((wy + 62.0) / 124.0)
                side_n = clamp(px / 192.0, -1.0, 1.0) ** 3 * 0.55
                nx, ny, nz = normalize3(side_n, 0.52, 0.65)
                # Shadow cast immediately below the overhanging lid
                lid_cast_ao = 0.38 + 0.62 * smoothstep(82.0, 114.0, py)
                # Lower brass corner protectors on front wall
                if abs(px) > 152.0 and py > 118.0:
                    brush = 0.92 + 0.08 * math.sin(px * 1.1)
                    r, g, b = shade_pbr(nx, ny, nz, (brass_dark[0] * brush, brass_dark[1] * brush, brass_dark[2] * brush), 0.26, 0.90)
                else:
                    wr, wg, wb = walnut_color(px * 0.9, py * 0.65, dark_shift=0.72)
                    # Subtle horizontal brass molding strip near base
                    if 150.0 < py < 156.0 and abs(px) < 182.0:
                        r, g, b = shade_pbr(nx, ny, nz, brass_dark, 0.24, 0.90)
                    else:
                        r, g, b = shade_pbr(nx, ny, nz, (wr, wg, wb), 0.42, 0.12)
                r *= lid_cast_ao
                g *= lid_cast_ao
                b *= lid_cast_ao
                # Contact AO near bottom edge
                bottom_ao = 1.0 - 0.30 * smoothstep(148.0, 166.0, py)
                r *= bottom_ao
                g *= bottom_ao
                b *= bottom_ao
                # Cast shadow from front clasp onto front wall
                clasp_shadow = smoothstep(0.0, 14.0, sd_rounded_box(px - 4.0, py - 112.0, 34.0, 34.0, 7.0))
                r *= (0.55 + 0.45 * clasp_shadow)
                g *= (0.55 + 0.45 * clasp_shadow)
                b *= (0.55 + 0.45 * clasp_shadow)
            else:
                # Rear brass hinges
                hy = (py + 162.0) / 8.0
                nx, ny, nz = normalize3(0.0, hy * 0.65, 0.78)
                r, g, b = shade_pbr(nx, ny, nz, brass_dark, 0.26, 0.90)

            out_a = alpha + shadow_a * (1.0 - alpha)
            out_r = (r * alpha + (8.0 / 255.0) * shadow_a * (1.0 - alpha)) / max(out_a, 1e-6)
            out_g = (g * alpha + (5.0 / 255.0) * shadow_a * (1.0 - alpha)) / max(out_a, 1e-6)
            out_b = (b * alpha + (3.0 / 255.0) * shadow_a * (1.0 - alpha)) / max(out_a, 1e-6)

            idx = row_off + x * 4
            buf[idx] = int(clamp(out_r) * 255)
            buf[idx + 1] = int(clamp(out_g) * 255)
            buf[idx + 2] = int(clamp(out_b) * 255)
            buf[idx + 3] = int(clamp(out_a) * 255)

    return Image.frombytes("RGBA", (SIZE, SIZE), bytes(buf))


def generate_camera_rangefinder_top() -> Image.Image:
    """512x512 18-deg elevated 3D vintage rangefinder camera (Leica M / Dazz Cam /
    Not Boring Camera inspired): brushed brass top plate + pebbled black vulcanite
    front body + protruding multi-stepped ribbed lens with multi-layer blue/emerald
    optical glass coating + contact AO."""
    buf = bytearray(SIZE * SIZE * 4)
    brass = (0.89, 0.72, 0.41)
    brass_bright = (0.97, 0.84, 0.54)
    brass_dark = (0.58, 0.43, 0.20)
    black_body = (0.10, 0.098, 0.105)
    gunmetal = (0.22, 0.215, 0.22)

    # Lens center on the 3D front face (protruding forward & slightly downward)
    lens_cx = 12.0
    lens_cy = 48.0

    for y in range(SIZE):
        py = y - HALF + 0.5
        row_off = y * SIZE * 4
        for x in range(SIZE):
            px = x - HALF + 0.5

            # Soft contact AO shadow beneath camera base
            d_shadow = sd_rounded_box(px - 6.0, py - 154.0, 212.0, 42.0, 24.0)
            shadow_a = 0.0
            if d_shadow < 34.0:
                shadow_a = (1.0 - smoothstep(-8.0, 34.0, d_shadow)) * 0.62

            # Main 3D camera body (front face + top deck combined silhouette)
            d_body = sd_rounded_box(px, py - 18.0, 208.0, 134.0, 36.0)
            # Top protruding shutter button & speed dial & rewind crank on upper deck
            d_shutter_top = sd_rounded_box(px - 134.0, py + 122.0, 22.0, 14.0, 6.0)
            d_dial_top = sd_rounded_box(px - 66.0, py + 120.0, 28.0, 11.0, 4.0)
            d_rewind_top = sd_rounded_box(px + 136.0, py + 120.0, 26.0, 12.0, 5.0)
            # Strap lugs
            d_lug_l = math.hypot(px + 212.0, py + 12.0) - 10.5
            d_lug_r = math.hypot(px - 212.0, py + 12.0) - 10.5

            # Protruding 3D circular lens barrel (with subtle downward perspective shift for front rim)
            dist_lens_base = math.hypot(px - lens_cx, (py - (lens_cy - 6.0)) * 1.04)
            dist_lens_front = math.hypot(px - lens_cx, (py - (lens_cy + 10.0)) * 1.02)
            d_lens_outer = dist_lens_base - 96.0
            d_lens_front = dist_lens_front - 84.0

            d_solid = min(
                d_body, d_shutter_top, d_dial_top, d_rewind_top,
                d_lug_l, d_lug_r, d_lens_outer, d_lens_front
            )

            if d_solid > 1.8:
                if shadow_a > 0.004:
                    idx = row_off + x * 4
                    buf[idx] = 7
                    buf[idx + 1] = 5
                    buf[idx + 2] = 4
                    buf[idx + 3] = int(shadow_a * 255)
                continue

            alpha = clamp((1.8 - d_solid) / 3.0)
            r = g = b = 0.0

            # Priority 1: Protruding 3D Front Lens Element & Ribbed Barrel
            if dist_lens_front <= 84.5:
                lx = px - lens_cx
                ly = py - (lens_cy + 10.0)
                dist = math.hypot(lx, ly)
                ang = math.atan2(ly, lx)
                ux = lx / max(dist, 1e-6)
                uy = ly / max(dist, 1e-6)
                tx = -uy
                ty = ux

                if dist > 67.0:
                    # Sculpted ribbed anodized focus ring (inspired by Not Boring Camera & Leica)
                    t = (dist - 67.0) / 17.5
                    rib = math.sin(ang * 36.0)
                    rib_slope = math.cos(ang * 36.0) * 0.55
                    nx, ny, nz = normalize3(ux * (0.4 + t * 0.45) + tx * rib_slope, uy * (0.4 + t * 0.45) + ty * rib_slope, 0.72)
                    ao = 0.72 + 0.28 * (0.5 + 0.5 * rib)
                    # Warm copper/brass chamfer accent at inner edge of focus ring
                    if dist < 71.0:
                        r, g, b = shade_pbr(nx, ny, nz, (brass[0] * ao, brass[1] * ao, brass[2] * ao), 0.18, 0.94)
                    else:
                        r, g, b = shade_pbr(nx, ny, nz, (gunmetal[0] * ao, gunmetal[1] * ao, gunmetal[2] * ao), 0.26, 0.72)
                elif dist > 54.0:
                    # Stepped matte-black optical lens baffle & engraved barrel ring
                    t = (dist - 54.0) / 13.0
                    nx, ny, nz = normalize3(-ux * 0.35, -uy * 0.35, 0.92)
                    ring_tick = 1.0 if (59.0 < dist < 62.5 and abs(math.sin(ang * 18.0)) < 0.15) else 0.0
                    base = brass_bright if ring_tick > 0.5 else (0.07, 0.07, 0.078)
                    r, g, b = shade_pbr(nx, ny, nz, base, 0.28, 0.50)
                else:
                    # Multi-coated convex optical glass lens element!
                    gt = dist / 54.0
                    dome_z = math.sqrt(max(0.12, 1.0 - gt * gt * 0.65))
                    gnx, gny, gnz = normalize3(ux * gt * 0.78, uy * gt * 0.78, dome_z)

                    # Deep dark aperture cavity + subtle 8-blade iris silhouette inside
                    iris_r = 22.0 + 1.8 * math.cos(ang * 8.0)
                    if dist < iris_r:
                        # Deep optical black pupil with subtle inner cyan element glow
                        pupil_t = dist / max(iris_r, 1e-6)
                        r = lerp(0.015, 0.03, pupil_t)
                        g = lerp(0.025, 0.05, pupil_t)
                        b = lerp(0.04, 0.07, pupil_t)
                    else:
                        # Inner matte aperture blades with slight metallic sheen
                        blade_shade = 0.045 + 0.015 * math.sin(ang * 8.0 + 0.4)
                        r, g, b = blade_shade, blade_shade * 1.04, blade_shade * 1.12

                    # Multi-layer AR optical coating iridescence (emerald-green + sapphire-blue + violet)
                    ar_band1 = math.exp(-((lx * 0.7 + ly * 0.7 + 22.0) ** 2) / 480.0)
                    ar_band2 = math.exp(-((lx * 0.6 - ly * 0.8 - 18.0) ** 2) / 520.0)
                    fresnel_g = (1.0 - max(0.0, gnz)) ** 2.2
                    r += ar_band1 * 0.06 + ar_band2 * 0.16 + fresnel_g * 0.08
                    g += ar_band1 * 0.34 + ar_band2 * 0.12 + fresnel_g * 0.24
                    b += ar_band1 * 0.30 + ar_band2 * 0.38 + fresnel_g * 0.36

                    # Sharp curved studio softbox specular highlight (top-left arc)
                    h1x, h1y, h1z = normalize3(-0.46, -0.52, 1.55)
                    spec_main = max(0.0, gnx * h1x + gny * h1y + gnz * h1z) ** 68.0
                    # Secondary pinpoint reflection (bottom-right)
                    h2x, h2y, h2z = normalize3(0.45, 0.42, 1.55)
                    spec_pin = max(0.0, gnx * h2x + gny * h2y + gnz * h2z) ** 120.0
                    r = clamp(r + spec_main * 0.92 + spec_pin * 0.45)
                    g = clamp(g + spec_main * 0.96 + spec_pin * 0.55)
                    b = clamp(b + spec_main * 1.00 + spec_pin * 0.72)

                    # Inner bezel recess AO at glass perimeter
                    glass_ao = smoothstep(1.0, 0.82, gt)
                    r *= (0.45 + 0.55 * glass_ao)
                    g *= (0.45 + 0.55 * glass_ao)
                    b *= (0.45 + 0.55 * glass_ao)

            elif dist_lens_base <= 96.5:
                # Stepped rear cylindrical lens mount barrel (brushed brass collar + anodized sleeve)
                lx = px - lens_cx
                ly = py - (lens_cy - 6.0)
                dist = math.hypot(lx, ly)
                ang = math.atan2(ly, lx)
                ux = lx / max(dist, 1e-6)
                uy = ly / max(dist, 1e-6)
                nx, ny, nz = normalize3(ux * 0.78, uy * 0.78, 0.58)
                if dist > 86.0:
                    # Machined brass mounting flange ring
                    aniso = 0.88 + 0.24 * (math.cos(ang * 2.0 + 0.6) ** 2)
                    r, g, b = shade_pbr(nx, ny, nz, brass_bright, 0.16, 0.95, aniso=aniso)
                else:
                    # Deep dark satin barrel wall connecting front ring to flange
                    r, g, b = shade_pbr(nx, ny, nz, (0.14, 0.135, 0.14), 0.30, 0.68)

            elif d_body <= 1.0:
                # 3D Camera Body split into:
                # - Upper brushed antique brass top plate (py < -28)
                # - Middle pebbled black vulcanite leatherette wrap (-28 <= py < 126)
                # - Lower machined brass baseplate trim (py >= 126)
                bevel_t = smoothstep(-20.0, 0.0, d_body)
                ux = clamp(px / 208.0, -1.0, 1.0)
                uy = clamp((py - 18.0) / 134.0, -1.0, 1.0)

                if py < -28.0:
                    # Brushed brass top plate + front chamfer
                    top_deck_split = -72.0
                    if py < top_deck_split:
                        # Top horizontal deck (tilted 18 deg)
                        nx, ny, nz = normalize3(ux * 0.42 * bevel_t, -0.32 + uy * 0.25, 0.88)
                        brush = 0.94 + 0.06 * math.sin(py * 2.1 + math.sin(px * 0.05))
                        r, g, b = shade_pbr(nx, ny, nz, (brass_bright[0] * brush, brass_bright[1] * brush, brass_bright[2] * brush), 0.18, 0.94)
                    else:
                        # Front vertical brass upper housing (holds rangefinder windows!)
                        nx, ny, nz = normalize3(ux * 0.45 * bevel_t, 0.14, 0.88)
                        # Rangefinder optical viewfinder window (left-front)
                        d_vf = sd_rounded_box(px + 126.0, py + 48.0, 30.0, 17.0, 4.0)
                        # Secondary brightline illumination window
                        d_rf = sd_rounded_box(px + 56.0, py + 48.0, 14.0, 13.0, 3.0)
                        # Classic red enamel Leica-style badge dot on upper right
                        d_dot = math.hypot(px - 134.0, py + 48.0) - 12.5

                        if d_vf <= 0.0:
                            # Recessed multi-coated rangefinder glass window
                            vfx = (px + 126.0) / 30.0
                            vfy = (py + 48.0) / 17.0
                            glint = math.exp(-((vfx + vfy + 0.45) ** 2) * 5.0)
                            r = clamp(0.05 + glint * 0.22)
                            g = clamp(0.11 + glint * 0.36)
                            b = clamp(0.16 + glint * 0.42)
                            if d_vf > -2.6:
                                r, g, b = shade_pbr(-0.3, -0.3, 0.88, brass_dark, 0.25, 0.90)
                        elif d_rf <= 0.0:
                            # Frosted ribbed rangefinder illumination window
                            rib = 0.80 + 0.20 * math.sin(px * 1.8)
                            r, g, b = 0.56 * rib, 0.52 * rib, 0.46 * rib
                            if d_rf > -2.2:
                                r, g, b = shade_pbr(-0.2, -0.2, 0.90, brass_dark, 0.26, 0.90)
                        elif d_dot <= 0.0:
                            dt = math.hypot(px - 134.0, py + 48.0) / 12.5
                            dnx, dny, dnz = normalize3((px - 134.0) / 12.5 * 0.65, (py + 48.0) / 12.5 * 0.65, math.sqrt(max(0.1, 1.0 - dt * dt * 0.5)))
                            r, g, b = shade_pbr(dnx, dny, dnz, (0.76, 0.14, 0.12), 0.12, 0.18)
                        else:
                            brush = 0.94 + 0.06 * math.sin(py * 2.0 + math.sin(px * 0.06))
                            r, g, b = shade_pbr(nx, ny, nz, (brass[0] * brush, brass[1] * brush, brass[2] * brush), 0.20, 0.93)
                    # Crisp horizontal specular crease between top deck and front brass plate
                    if -75.0 < py < -70.0:
                        r = clamp(r + 0.22)
                        g = clamp(g + 0.19)
                        b = clamp(b + 0.12)
                elif py < 126.0:
                    # Pebbled black vulcanite leatherette body wrap
                    pnx, pny, pnz = vulcanite_pebble(px, py)
                    nx, ny, nz = normalize3(ux * 0.55 * bevel_t + pnx, 0.18 + pny, 0.85 * pnz)
                    r, g, b = shade_pbr(nx, ny, nz, black_body, 0.48, 0.18, rim_boost=0.22)
                    # Dark seam right below brass top plate
                    if py < -23.0:
                        seam_t = smoothstep(-28.0, -23.0, py)
                        r *= (0.45 + 0.55 * seam_t)
                        g *= (0.45 + 0.55 * seam_t)
                        b *= (0.45 + 0.55 * seam_t)
                    # Realistic soft drop shadow cast by the protruding lens barrel onto the leatherette
                    lens_sh_d = math.hypot(px - (lens_cx + 12.0), (py - (lens_cy + 16.0)) * 1.02) - 96.0
                    if lens_sh_d < 22.0:
                        sh = 0.34 + 0.66 * smoothstep(-4.0, 22.0, lens_sh_d)
                        r *= sh
                        g *= sh
                        b *= sh
                else:
                    # Machined brass bottom baseplate trim
                    nx, ny, nz = normalize3(ux * 0.52 * bevel_t, 0.48, 0.72)
                    brush = 0.94 + 0.06 * math.sin(px * 0.8)
                    r, g, b = shade_pbr(nx, ny, nz, (brass[0] * brush, brass[1] * brush, brass[2] * brush), 0.22, 0.92)
                    bottom_ao = 1.0 - 0.35 * smoothstep(138.0, 152.0, py)
                    r *= bottom_ao
                    g *= bottom_ao
                    b *= bottom_ao

            elif d_shutter_top <= 1.0:
                # Raised ruby-red shutter button in brass collar on top right
                sx = (px - 134.0) / 22.0
                if abs(px - 134.0) < 13.0 and py < -123.0:
                    nx, ny, nz = normalize3(sx * 0.6, -0.35, 0.75)
                    r, g, b = shade_pbr(nx, ny, nz, (0.78, 0.15, 0.13), 0.14, 0.18)
                else:
                    knurl = 0.88 + 0.12 * math.sin(px * 1.6)
                    nx, ny, nz = normalize3(sx * 0.75, -0.15, 0.65)
                    r, g, b = shade_pbr(nx, ny, nz, (brass_bright[0] * knurl, brass_bright[1] * knurl, brass_bright[2] * knurl), 0.18, 0.94)
            elif d_dial_top <= 1.0:
                # Knurled shutter speed dial protruding from top plate
                dx = (px - 66.0) / 28.0
                knurl = 0.84 + 0.16 * math.sin(px * 1.8)
                nx, ny, nz = normalize3(dx * 0.78, -0.20, 0.62)
                r, g, b = shade_pbr(nx, ny, nz, (gunmetal[0] * knurl, gunmetal[1] * knurl, gunmetal[2] * knurl), 0.26, 0.78)
            elif d_rewind_top <= 1.0:
                # Knurled brass rewind drum on top left
                rx = (px + 136.0) / 26.0
                knurl = 0.86 + 0.14 * math.sin(px * 1.7)
                nx, ny, nz = normalize3(rx * 0.75, -0.20, 0.64)
                r, g, b = shade_pbr(nx, ny, nz, (brass[0] * knurl, brass[1] * knurl, brass[2] * knurl), 0.22, 0.92)
            else:
                # Brass strap lugs
                r, g, b = shade_pbr(-0.3, -0.25, 0.90, brass, 0.20, 0.92)

            out_a = alpha + shadow_a * (1.0 - alpha)
            out_r = (r * alpha + (7.0 / 255.0) * shadow_a * (1.0 - alpha)) / max(out_a, 1e-6)
            out_g = (g * alpha + (5.0 / 255.0) * shadow_a * (1.0 - alpha)) / max(out_a, 1e-6)
            out_b = (b * alpha + (4.0 / 255.0) * shadow_a * (1.0 - alpha)) / max(out_a, 1e-6)

            idx = row_off + x * 4
            buf[idx] = int(clamp(out_r) * 255)
            buf[idx + 1] = int(clamp(out_g) * 255)
            buf[idx + 2] = int(clamp(out_b) * 255)
            buf[idx + 3] = int(clamp(out_a) * 255)

    return Image.frombytes("RGBA", (SIZE, SIZE), bytes(buf))


def generate_astrolabe_watch_brass() -> Image.Image:
    """512x512 18-deg elevated 3D brass astrolabe pocket watch with fluted lower
    case side wall, midnight sunburst celestial dial, domed sapphire crystal,
    and properly shaded metallic winding crown & bow."""
    buf = bytearray(SIZE * SIZE * 4)
    brass = (0.88, 0.70, 0.39)
    brass_bright = (0.96, 0.83, 0.52)
    brass_dark = (0.58, 0.43, 0.20)
    midnight = (0.045, 0.075, 0.14)
    midnight_hi = (0.11, 0.175, 0.29)

    # Top face center & elliptical foreshortening (~18 deg tilt)
    cy_top = 18.0
    cy_side = 42.0  # Lower fluted case side wall shifted downward for 3D thickness
    y_squash = 1.06
    outer_r = 188.0
    bezel_inner = 156.0

    for y in range(SIZE):
        py = y - HALF + 0.5
        row_off = y * SIZE * 4
        for x in range(SIZE):
            px = x - HALF + 0.5

            # Soft contact AO shadow beneath watch base
            d_shadow = math.hypot((px - 8.0) * 0.95, (py - 178.0) * 2.2) - 178.0
            shadow_a = 0.0
            if d_shadow < 34.0:
                shadow_a = (1.0 - smoothstep(-10.0, 34.0, d_shadow)) * 0.58

            dist_top = math.hypot(px, (py - cy_top) * y_squash)
            dist_side = math.hypot(px, (py - cy_side) * y_squash)
            d_top = dist_top - outer_r
            d_side = dist_side - outer_r

            # Winding crown stem & bow at 12 o'clock
            d_stem = sd_rounded_box(px, py + 178.0, 21.0, 17.0, 5.0)
            bow_dist = math.hypot(px, py + 206.0)
            d_bow = abs(bow_dist - 32.0) - 6.8

            d_solid = min(d_top, d_side, d_stem, d_bow)
            if d_solid > 1.8:
                if shadow_a > 0.004:
                    idx = row_off + x * 4
                    buf[idx] = 8
                    buf[idx + 1] = 5
                    buf[idx + 2] = 3
                    buf[idx + 3] = int(shadow_a * 255)
                continue

            alpha = clamp((1.8 - d_solid) / 3.0)
            r = g = b = 0.0

            if d_top <= 1.0:
                ly = (py - cy_top) * y_squash
                ang = math.atan2(ly, px)
                ux = px / max(dist_top, 1e-6)
                uy = ly / max(dist_top, 1e-6)

                if dist_top >= bezel_inner:
                    # Domed brushed antique brass bezel with crisp specular bevel rim
                    t = (dist_top - bezel_inner) / (outer_r - bezel_inner)
                    slope = (t - 0.42) * 1.25
                    nx, ny, nz = normalize3(ux * slope, uy * slope - 0.14, 0.78)
                    aniso = 0.86 + 0.28 * (math.cos(ang * 2.0 + 0.7) ** 2)
                    r, g, b = shade_pbr(nx, ny, nz, brass, 0.16, 0.95, aniso=aniso, rim_boost=0.45)
                else:
                    # Recessed midnight-navy sunburst astrolabe dial under domed sapphire
                    t = dist_top / bezel_inner
                    sunburst = 0.5 + 0.5 * math.cos(ang * 4.0 - 0.8)
                    dr = lerp(midnight[0], midnight_hi[0], sunburst * (1.0 - t * 0.42))
                    dg = lerp(midnight[1], midnight_hi[1], sunburst * (1.0 - t * 0.42))
                    db = lerp(midnight[2], midnight_hi[2], sunburst * (1.0 - t * 0.42))

                    is_gold = False
                    # Outer minute track & inner celestial meridian rings
                    if abs(dist_top - 142.0) < 1.3 or abs(dist_top - 96.0) < 1.1:
                        is_gold = True
                    # Off-center golden ecliptic astrolabe orbit
                    ecliptic_d = math.hypot(px - 16.0, ly + 18.0)
                    if abs(ecliptic_d - 78.0) < 1.4:
                        is_gold = True
                    # 12 golden hour indices
                    if 124.0 < dist_top < 140.0 and abs(math.sin(ang * 6.0)) < 0.055:
                        is_gold = True

                    # Classic 10:10 dauphine hands with subtle drop shadow on dial
                    h_ang = -2.55
                    h_proj = px * math.cos(h_ang) + ly * math.sin(h_ang)
                    h_perp = abs(-px * math.sin(h_ang) + ly * math.cos(h_ang))
                    if -14.0 < h_proj < 84.0 and h_perp < lerp(5.4, 1.6, clamp(h_proj / 84.0)):
                        is_gold = True

                    m_ang = -0.52
                    m_proj = px * math.cos(m_ang) + ly * math.sin(m_ang)
                    m_perp = abs(-px * math.sin(m_ang) + ly * math.cos(m_ang))
                    if -18.0 < m_proj < 120.0 and m_perp < lerp(4.2, 1.3, clamp(m_proj / 120.0)):
                        is_gold = True

                    if dist_top < 11.0:
                        is_gold = True

                    if is_gold:
                        r, g, b = shade_pbr(-0.18, -0.24, 0.94, brass_bright, 0.14, 0.95)
                    else:
                        recess_ao = smoothstep(1.0, 0.80, t)
                        r = dr * (0.48 + 0.52 * recess_ao)
                        g = dg * (0.48 + 0.52 * recess_ao)
                        b = db * (0.48 + 0.52 * recess_ao)

                    # Multi-coated domed sapphire crystal reflection (softbox arc + cyan AR edge)
                    dome_nx = ux * t * 0.52
                    dome_ny = uy * t * 0.52
                    dome_nz = math.sqrt(max(0.18, 1.0 - dome_nx * dome_nx - dome_ny * dome_ny))
                    hx, hy, hz = normalize3(-0.46, -0.54, 1.65)
                    glass_spec = max(0.0, dome_nx * hx + dome_ny * hy + dome_nz * hz) ** 44.0
                    ar_rim = (t ** 3.2) * 0.16
                    r = clamp(r + glass_spec * 0.58 + ar_rim * 0.15)
                    g = clamp(g + glass_spec * 0.62 + ar_rim * 0.55)
                    b = clamp(b + glass_spec * 0.68 + ar_rim * 0.85)

            elif d_side <= 1.0:
                # 3D fluted coin-edge brass case side wall visible below bezel
                ang = math.atan2((py - cy_side) * y_squash, px)
                flute = 0.82 + 0.18 * math.sin(px * 0.55)
                sx = clamp(px / outer_r, -1.0, 1.0)
                nx, ny, nz = normalize3(sx * 0.72, 0.56, 0.42)
                r, g, b = shade_pbr(nx, ny, nz, (brass_dark[0] * flute, brass_dark[1] * flute, brass_dark[2] * flute), 0.24, 0.92)
                # Under-bezel overhang shadow
                overhang = smoothstep(outer_r - 2.0, outer_r + 14.0, dist_top)
                r *= (0.48 + 0.52 * overhang)
                g *= (0.48 + 0.52 * overhang)
                b *= (0.48 + 0.52 * overhang)

            elif d_stem <= 1.0:
                # Knurled brass winding crown
                knurl = 0.84 + 0.16 * math.sin(px * 1.5)
                nx, ny, nz = normalize3(clamp(px / 21.0, -1.0, 1.0) * 0.68, -0.22, 0.70)
                r, g, b = shade_pbr(nx, ny, nz, (brass[0] * knurl, brass[1] * knurl, brass[2] * knurl), 0.22, 0.93)

            else:
                # Properly shaded 3D cylindrical brass bow ring (no blown-out white!)
                radial_off = (bow_dist - 32.0) / 6.8
                bux = px / max(bow_dist, 1e-6)
                buy = (py + 206.0) / max(bow_dist, 1e-6)
                nx, ny, nz = normalize3(bux * radial_off * 0.72, buy * radial_off * 0.72 - 0.15, math.sqrt(max(0.2, 1.0 - radial_off * radial_off * 0.55)))
                r, g, b = shade_pbr(nx, ny, nz, brass, 0.20, 0.92, rim_boost=0.25)

            out_a = alpha + shadow_a * (1.0 - alpha)
            out_r = (r * alpha + (8.0 / 255.0) * shadow_a * (1.0 - alpha)) / max(out_a, 1e-6)
            out_g = (g * alpha + (5.0 / 255.0) * shadow_a * (1.0 - alpha)) / max(out_a, 1e-6)
            out_b = (b * alpha + (3.0 / 255.0) * shadow_a * (1.0 - alpha)) / max(out_a, 1e-6)

            idx = row_off + x * 4
            buf[idx] = int(clamp(out_r) * 255)
            buf[idx + 1] = int(clamp(out_g) * 255)
            buf[idx + 2] = int(clamp(out_b) * 255)
            buf[idx + 3] = int(clamp(out_a) * 255)

    return Image.frombytes("RGBA", (SIZE, SIZE), bytes(buf))


def generate_brass_stamp_seal() -> Image.Image:
    """512x512 3D top-down lathe-turned antique brass stamp seal for Interactive Stamp Ritual."""
    buf = bytearray(SIZE * SIZE * 4)
    brass = (0.90, 0.72, 0.41)
    brass_bright = (0.98, 0.85, 0.56)
    brass_deep = (0.68, 0.51, 0.25)

    outer_r = 228.0
    knurl_r = 198.0
    collar_r = 148.0
    neck_r = 112.0
    knob_r = 88.0

    for y in range(SIZE):
        py = y - HALF + 0.5
        row_off = y * SIZE * 4
        for x in range(SIZE):
            px = x - HALF + 0.5
            dist = math.hypot(px, py)
            ang = math.atan2(py, px)

            knurl_wave = math.sin(ang * 64.0) if dist > knurl_r else 0.0
            edge = (outer_r + knurl_wave * 2.0) - dist
            if edge <= -1.5:
                continue

            alpha = clamp((edge + 1.5) / 3.0)
            ux = px / max(dist, 1e-6)
            uy = py / max(dist, 1e-6)
            tx = -uy
            ty = ux
            aniso = 0.86 + 0.28 * (math.cos(ang * 2.0 + 0.8) ** 2)

            if dist >= knurl_r:
                t = clamp((dist - knurl_r) / (outer_r - knurl_r))
                tooth = math.cos(ang * 64.0) * 0.65
                nx, ny, nz = normalize3(ux * (t - 0.3) * 0.8 + tx * tooth, uy * (t - 0.3) * 0.8 + ty * tooth, 0.80)
                ao = 0.80 + 0.20 * (0.5 + 0.5 * knurl_wave)
                r, g, b = shade_pbr(nx, ny, nz, (brass[0] * ao, brass[1] * ao, brass[2] * ao), 0.24, 0.94, aniso=aniso)
            elif dist >= collar_r:
                t = (dist - collar_r) / (knurl_r - collar_r)
                lathe = 0.93 + 0.07 * math.sin(dist * 3.1)
                slope = math.sin(t * math.pi) * 0.45
                nx, ny, nz = normalize3(ux * slope, uy * slope, 0.88)
                r, g, b = shade_pbr(nx, ny, nz, (brass_bright[0] * lathe, brass_bright[1] * lathe, brass_bright[2] * lathe), 0.16, 0.95, aniso=aniso)
            elif dist >= neck_r:
                t = (dist - neck_r) / (collar_r - neck_r)
                nx, ny, nz = normalize3(-ux * 0.6, -uy * 0.6, 0.78)
                ao = 0.48 + 0.52 * t
                r, g, b = shade_pbr(nx, ny, nz, (brass_deep[0] * ao, brass_deep[1] * ao, brass_deep[2] * ao), 0.28, 0.92, aniso=aniso)
            else:
                t = clamp(dist / neck_r)
                dome_z = math.sqrt(max(0.08, 1.0 - t * t * 0.75))
                nx, ny, nz = normalize3(ux * t * 0.82, uy * t * 0.82, dome_z)
                ring = 0.82 if abs(dist - knob_r * 0.62) < 2.2 else 1.0
                r, g, b = shade_pbr(nx, ny, nz, (brass_bright[0] * ring, brass_bright[1] * ring, brass_bright[2] * ring), 0.13, 0.96, aniso=aniso)

            idx = row_off + x * 4
            buf[idx] = int(clamp(r) * 255)
            buf[idx + 1] = int(clamp(g) * 255)
            buf[idx + 2] = int(clamp(b) * 255)
            buf[idx + 3] = int(alpha * 255)

    return Image.frombytes("RGBA", (SIZE, SIZE), bytes(buf))


def main() -> None:
    os.makedirs(OUT_DIR, exist_ok=True)
    jobs = [
        ("relic_box_walnut.png", generate_relic_box_walnut),
        ("camera_rangefinder_top.png", generate_camera_rangefinder_top),
        ("astrolabe_watch_brass.png", generate_astrolabe_watch_brass),
        ("brass_stamp_seal.png", generate_brass_stamp_seal),
    ]
    for filename, fn in jobs:
        out_path = os.path.join(OUT_DIR, filename)
        print(f"Rendering {filename}...")
        img = fn()
        img.save(out_path, "PNG")
        print(f"Saved {out_path} ({img.size})")


if __name__ == "__main__":
    main()
