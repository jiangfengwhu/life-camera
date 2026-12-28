#!/usr/bin/env python3
"""Physically-based procedural renderer for 3D Collector's Atelier Desk objects.

Generates four 512x512 transparent RGBA PNGs in `assets/objects/`:
1. `relic_box_walnut.png` — 3D top-down walnut wood & brass-clasp badge box
2. `camera_rangefinder_top.png` — 3D top-down vintage brass rangefinder camera
3. `astrolabe_watch_brass.png` — 3D top-down brass astrolabe pocket watch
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
) -> tuple[float, float, float]:
    """Warm top-left tungsten atelier lamp + cool right fill softbox PBR model."""
    # Key light from top-left desk lamp
    l1x, l1y, l1z = normalize3(-0.56, -0.60, 0.78)
    # Cool gallery fill from bottom-right
    l2x, l2y, l2z = normalize3(0.62, 0.50, 0.58)
    vx, vy, vz = 0.0, 0.0, 1.0

    ndotl1 = max(0.0, nx * l1x + ny * l1y + nz * l1z)
    ndotl2 = max(0.0, nx * l2x + ny * l2y + nz * l2z)
    ndotv = max(0.05, nz)

    h1x, h1y, h1z = normalize3(l1x + vx, l1y + vy, l1z + vz)
    h2x, h2y, h2z = normalize3(l2x + vx, l2y + vy, l2z + vz)
    ndoth1 = max(0.0, nx * h1x + ny * h1y + nz * h1z)
    ndoth2 = max(0.0, nx * h2x + ny * h2y + nz * h2z)

    ry = 2.0 * ndotv * ny - vy
    rx = 2.0 * ndotv * nx - vx
    sky_t = clamp(0.52 - ry * 0.55 - rx * 0.22)
    band = math.exp(-((ry + 0.34) ** 2) * 5.2) * 0.44
    env_r = lerp(0.28, 1.02, sky_t) + band * 1.08
    env_g = lerp(0.22, 0.88, sky_t) + band * 0.92
    env_b = lerp(0.15, 0.66, sky_t) + band * 0.66

    spec_pow1 = lerp(110.0, 12.0, roughness)
    spec_pow2 = lerp(55.0, 10.0, roughness)
    spec1 = (ndoth1 ** spec_pow1) * (1.30 - roughness * 0.72) * aniso
    spec2 = (ndoth2 ** spec_pow2) * (0.42 - roughness * 0.20)
    fresnel = (1.0 - ndotv) ** 3.8

    br, bg, bb = base_rgb
    diff = (0.28 + 0.60 * ndotl1 + 0.20 * ndotl2) * (1.0 - metallic * 0.46)
    r = br * diff + br * env_r * metallic * 0.60 + lerp(1.0, br, 0.40) * spec1 + 0.95 * spec2 + br * fresnel * 0.32
    g = bg * diff + bg * env_g * metallic * 0.60 + lerp(0.95, bg, 0.40) * spec1 + 0.84 * spec2 + bg * fresnel * 0.28
    b = bb * diff + bb * env_b * metallic * 0.60 + lerp(0.84, bb, 0.40) * spec1 + 0.62 * spec2 + bb * fresnel * 0.20

    # Filmic tone map
    r = r / (r + 0.74) * 1.56
    g = g / (g + 0.74) * 1.56
    b = b / (b + 0.74) * 1.56
    return clamp(r), clamp(g), clamp(b)


def walnut_color(x: float, y: float) -> tuple[float, float, float]:
    """Rich organic dark walnut wood grain with subtle cathedral figure."""
    wave = math.sin(y * 0.085 + math.sin(x * 0.022) * 2.4 + math.cos(y * 0.03) * 1.2)
    fine = math.sin(y * 0.45 + x * 0.03) * 0.5 + 0.5
    grain = 0.5 + 0.5 * wave
    t = clamp(grain * 0.72 + fine * 0.28)
    r = lerp(0.18, 0.36, t)
    g = lerp(0.105, 0.225, t)
    b = lerp(0.068, 0.145, t)
    return r, g, b


def generate_relic_box_walnut() -> Image.Image:
    """512x512 3D top-down walnut specimen box with brass corner brackets & front clasp."""
    buf = bytearray(SIZE * SIZE * 4)
    brass = (0.88, 0.70, 0.40)
    brass_bright = (0.95, 0.80, 0.52)
    brass_dark = (0.64, 0.48, 0.24)

    for y in range(SIZE):
        py = y - HALF + 0.5
        row_off = y * SIZE * 4
        for x in range(SIZE):
            px = x - HALF + 0.5

            # Main walnut box body (rounded rectangle)
            d_box = sd_rounded_box(px, py - 4.0, 198.0, 162.0, 22.0)
            # Front brass clasp protruding slightly at bottom center
            d_clasp = sd_rounded_box(px, py - 166.0, 34.0, 17.0, 6.0)
            # Rear brass hinges at top edge
            d_hinge_l = sd_rounded_box(px + 95.0, py + 162.0, 22.0, 9.0, 3.0)
            d_hinge_r = sd_rounded_box(px - 95.0, py + 162.0, 22.0, 9.0, 3.0)

            d_all = min(d_box, d_clasp, d_hinge_l, d_hinge_r)
            if d_all > 1.8:
                continue

            alpha = clamp((1.8 - d_all) / 3.2)
            r = g = b = 0.0

            if d_clasp <= 1.2:
                # Front machined brass clasp with keyhole rivet
                nx = clamp(px / 34.0, -1.0, 1.0) * 0.42
                ny = clamp((py - 166.0) / 17.0, -1.0, 1.0) * 0.55
                nx, ny, nz = normalize3(nx, ny, 0.82)
                dist_pin = math.hypot(px, py - 167.0)
                if dist_pin < 6.5:
                    nx, ny, nz = normalize3(px * 0.12, (py - 167.0) * 0.12, 0.85)
                    r, g, b = shade_pbr(nx, ny, nz, brass_bright, 0.16, 0.94)
                else:
                    brush = 0.94 + 0.06 * math.sin(px * 1.4)
                    r, g, b = shade_pbr(nx, ny, nz, (brass[0] * brush, brass[1] * brush, brass[2] * brush), 0.24, 0.92)
            elif d_hinge_l <= 1.0 or d_hinge_r <= 1.0:
                hy = (py + 162.0) / 9.0
                nx, ny, nz = normalize3(0.0, hy * 0.65, 0.78)
                r, g, b = shade_pbr(nx, ny, nz, brass_dark, 0.28, 0.90)
            else:
                # Walnut lid + mitered bevel + brass corner brackets + recessed central brass plaque
                # Bevel normal near outer edge
                bevel_t = smoothstep(-26.0, 0.0, d_box)
                bx_n = (1.0 if px > 0 else -1.0) * smoothstep(166.0, 198.0, abs(px))
                by_n = (1.0 if (py - 4.0) > 0 else -1.0) * smoothstep(130.0, 162.0, abs(py - 4.0))
                nx, ny, nz = normalize3(bx_n * 0.52 * bevel_t, by_n * 0.52 * bevel_t, 0.90)

                # Brass L-shaped corner brackets
                in_corner = (abs(px) > 136.0 and abs(py - 4.0) > 100.0) and (
                    abs(px) > 174.0 or abs(py - 4.0) > 138.0
                )
                # Decorative brass inlay hairline frame
                d_inlay = abs(sd_rounded_box(px, py - 4.0, 166.0, 130.0, 12.0))
                # Central recessed brushed brass nameplate frame
                d_plaque = sd_rounded_box(px, py - 8.0, 86.0, 38.0, 6.0)

                if in_corner:
                    # Corner bracket with tiny rivets
                    rivet_d = min(
                        math.hypot(abs(px) - 183.0, abs(py - 4.0) - 122.0),
                        math.hypot(abs(px) - 156.0, abs(py - 4.0) - 148.0),
                    )
                    if rivet_d < 4.5:
                        r, g, b = shade_pbr(nx * 0.5, ny * 0.5, 0.92, brass_bright, 0.14, 0.95)
                    else:
                        brush = 0.95 + 0.05 * math.sin((px + py) * 0.9)
                        r, g, b = shade_pbr(nx, ny, nz, (brass[0] * brush, brass[1] * brush, brass[2] * brush), 0.22, 0.92)
                elif d_plaque <= 0.0:
                    # Brushed brass nameplate inlaid into the lid
                    edge_t = smoothstep(-5.0, 0.0, d_plaque)
                    pnx, pny, pnz = normalize3(
                        (-1.0 if px > 0 else 1.0) * edge_t * 0.35,
                        (-1.0 if (py - 8.0) > 0 else 1.0) * edge_t * 0.35,
                        0.92,
                    )
                    brush = 0.92 + 0.08 * math.sin(py * 2.1 + math.sin(px * 0.08))
                    # Two tiny brass mounting rivets on left/right of plaque
                    rivet_d = min(
                        math.hypot(px + 72.0, py - 8.0),
                        math.hypot(px - 72.0, py - 8.0),
                    )
                    if rivet_d < 4.2:
                        r, g, b = shade_pbr(-0.25, -0.25, 0.94, brass_bright, 0.14, 0.96)
                    else:
                        r, g, b = shade_pbr(pnx, pny, pnz, (brass[0] * brush, brass[1] * brush, brass[2] * brush), 0.25, 0.90)
                elif d_inlay < 1.8:
                    r, g, b = shade_pbr(nx, ny, nz, brass_bright, 0.18, 0.92)
                else:
                    wr, wg, wb = walnut_color(px, py)
                    # Subtle satin lacquer polish on walnut wood
                    # Slight recessed groove shadow near plaque
                    plaque_ao = 0.78 + 0.22 * smoothstep(0.0, 10.0, d_plaque)
                    r, g, b = shade_pbr(nx, ny, nz, (wr * plaque_ao, wg * plaque_ao, wb * plaque_ao), 0.38, 0.14)

                # Front lid seam line (gives 3D box thickness cue)
                if 138.0 < (py - 4.0) < 142.0 and abs(px) < 186.0:
                    r *= 0.45
                    g *= 0.45
                    b *= 0.45

            idx = row_off + x * 4
            buf[idx] = int(clamp(r) * 255)
            buf[idx + 1] = int(clamp(g) * 255)
            buf[idx + 2] = int(clamp(b) * 255)
            buf[idx + 3] = int(alpha * 255)

    return Image.frombytes("RGBA", (SIZE, SIZE), bytes(buf))


def generate_camera_rangefinder_top() -> Image.Image:
    """512x512 3D top-down vintage brass & black-lacquer rangefinder camera."""
    buf = bytearray(SIZE * SIZE * 4)
    brass = (0.89, 0.72, 0.42)
    brass_bright = (0.96, 0.83, 0.54)
    black_paint = (0.11, 0.105, 0.102)
    gunmetal = (0.24, 0.23, 0.22)

    for y in range(SIZE):
        py = y - HALF + 0.5
        row_off = y * SIZE * 4
        for x in range(SIZE):
            px = x - HALF + 0.5

            # Camera top plate body (classic rounded Leica M silhouette)
            d_body = sd_rounded_box(px, py - 24.0, 212.0, 96.0, 56.0)
            # Protruding optical lens barrel at front (top of image, py < -72)
            d_lens_base = sd_rounded_box(px, py + 94.0, 74.0, 48.0, 10.0)
            d_lens_ring = sd_rounded_box(px, py + 132.0, 64.0, 26.0, 8.0)
            # Film advance lever arm on right rear
            d_lever = sd_rounded_box(px - 156.0, py - 98.0, 38.0, 14.0, 10.0)
            # Strap lugs on left & right
            d_lug_l = math.hypot(px + 216.0, py - 24.0) - 11.0
            d_lug_r = math.hypot(px - 216.0, py - 24.0) - 11.0

            d_all = min(d_body, d_lens_base, d_lens_ring, d_lever, d_lug_l, d_lug_r)
            if d_all > 1.8:
                continue

            alpha = clamp((1.8 - d_all) / 3.2)

            # Component coordinates
            dist_shutter = math.hypot(px - 134.0, py - 14.0)
            dist_speed_dial = math.hypot(px - 56.0, py - 22.0)
            dist_rewind = math.hypot(px + 138.0, py - 24.0)
            d_shoe = sd_rounded_box(px + 14.0, py - 22.0, 34.0, 34.0, 4.0)

            if d_lens_ring <= 1.0 and d_body > 0.0:
                # Front anodized lens barrel ring + knurled focus grip
                nx = clamp(px / 64.0, -1.0, 1.0) * 0.85
                knurl = 0.86 + 0.14 * math.sin(px * 0.95)
                # Subtle cyan/violet optical AR coating glint on front rim
                if py < -148.0:
                    nx2, ny2, nz2 = normalize3(nx, -0.45, 0.72)
                    r, g, b = shade_pbr(nx2, ny2, nz2, (0.16, 0.28, 0.34), 0.12, 0.85)
                else:
                    nx2, ny2, nz2 = normalize3(nx, -0.15, max(0.25, math.sqrt(max(0.05, 1.0 - nx * nx * 0.7))))
                    r, g, b = shade_pbr(nx2, ny2, nz2, (black_paint[0] * knurl, black_paint[1] * knurl, black_paint[2] * knurl), 0.30, 0.55)
            elif d_lens_base <= 1.0 and d_body > 0.0:
                # Machined brass & black aperture barrel
                nx = clamp(px / 74.0, -1.0, 1.0) * 0.82
                nz = math.sqrt(max(0.10, 1.0 - nx * nx * 0.68))
                nx2, ny2, nz2 = normalize3(nx, -0.10, nz)
                # Brass aperture accent ring band
                if -112.0 < py < -96.0:
                    knurl = 0.92 + 0.08 * math.sin(px * 1.3)
                    r, g, b = shade_pbr(nx2, ny2, nz2, (brass[0] * knurl, brass[1] * knurl, brass[2] * knurl), 0.22, 0.92)
                else:
                    r, g, b = shade_pbr(nx2, ny2, nz2, gunmetal, 0.28, 0.65)
            elif d_body <= 1.2:
                # Main brushed antique brass top deck
                bevel_t = smoothstep(-22.0, 0.0, d_body)
                ux = clamp(px / 212.0, -1.0, 1.0)
                uy = clamp((py - 24.0) / 96.0, -1.0, 1.0)
                nx, ny, nz = normalize3(ux * 0.45 * bevel_t, uy * 0.45 * bevel_t, 0.92)

                # Inner black vulcanite grip step along back edge
                if dist_shutter < 31.0:
                    # Red ruby shutter release button inside brass collar
                    t = dist_shutter / 31.0
                    sux = (px - 134.0) / max(dist_shutter, 1e-6)
                    suy = (py - 14.0) / max(dist_shutter, 1e-6)
                    if dist_shutter > 20.0:
                        knurl = 0.90 + 0.10 * math.sin(math.atan2(suy, sux) * 32.0)
                        snx, sny, snz = normalize3(sux * 0.55, suy * 0.55, 0.80)
                        r, g, b = shade_pbr(snx, sny, snz, (brass_bright[0] * knurl, brass_bright[1] * knurl, brass_bright[2] * knurl), 0.18, 0.94)
                    else:
                        dt = dist_shutter / 20.0
                        snx, sny, snz = normalize3(sux * dt * 0.72, suy * dt * 0.72, math.sqrt(max(0.1, 1.0 - dt * dt * 0.55)))
                        r, g, b = shade_pbr(snx, sny, snz, (0.76, 0.16, 0.14), 0.12, 0.20)
                elif dist_speed_dial < 32.0:
                    # Shutter speed dial (black anodized with brass rim)
                    sux = (px - 56.0) / max(dist_speed_dial, 1e-6)
                    suy = (py - 22.0) / max(dist_speed_dial, 1e-6)
                    ang = math.atan2(suy, sux)
                    if dist_speed_dial > 26.0:
                        knurl = 0.88 + 0.12 * math.sin(ang * 36.0)
                        snx, sny, snz = normalize3(sux * 0.5, suy * 0.5, 0.85)
                        r, g, b = shade_pbr(snx, sny, snz, (brass[0] * knurl, brass[1] * knurl, brass[2] * knurl), 0.22, 0.92)
                    else:
                        snx, sny, snz = normalize3(sux * 0.12, suy * 0.12, 0.98)
                        # Fine radial index ticks
                        tick = 1.0 if (17.0 < dist_speed_dial < 23.0 and abs(math.sin(ang * 6.0)) < 0.08) else 0.0
                        base = brass_bright if tick > 0.5 else black_paint
                        r, g, b = shade_pbr(snx, sny, snz, base, 0.26, 0.65)
                elif dist_rewind < 30.0:
                    # Film rewind crank drum on left shoulder
                    sux = (px + 138.0) / max(dist_rewind, 1e-6)
                    suy = (py - 24.0) / max(dist_rewind, 1e-6)
                    ang = math.atan2(suy, sux)
                    knurl = 0.90 + 0.10 * math.sin(ang * 28.0) if dist_rewind > 22.0 else 1.0
                    snx, sny, snz = normalize3(sux * 0.42, suy * 0.42, 0.88)
                    # Slanted crank arm across drum
                    if abs(px + 138.0 - (py - 24.0) * 0.35) < 5.5 and dist_rewind < 21.0:
                        r, g, b = shade_pbr(-0.3, -0.2, 0.92, brass_bright, 0.16, 0.95)
                    else:
                        r, g, b = shade_pbr(snx, sny, snz, (gunmetal[0] * knurl, gunmetal[1] * knurl, gunmetal[2] * knurl), 0.26, 0.80)
                elif d_shoe <= 0.0:
                    # Classic cold-shoe accessory rail in center
                    is_rail = abs(px + 14.0) > 22.0 or (py - 22.0) < -22.0
                    base = brass_bright if is_rail else (0.14, 0.135, 0.13)
                    r, g, b = shade_pbr(nx, ny, nz, base, 0.22 if is_rail else 0.40, 0.88 if is_rail else 0.45)
                else:
                    # Brushed antique brass top deck with horizontal satin grain
                    brush = 0.94 + 0.06 * math.sin(py * 1.9 + math.sin(px * 0.05))
                    # Subtle black-lacquer rear rim accent
                    if py > 98.0:
                        r, g, b = shade_pbr(nx, ny, nz, black_paint, 0.32, 0.35)
                    else:
                        r, g, b = shade_pbr(nx, ny, nz, (brass[0] * brush, brass[1] * brush, brass[2] * brush), 0.22, 0.92)
            elif d_lever <= 1.2:
                # Mechanical film advance lever
                r, g, b = shade_pbr(-0.2, -0.3, 0.92, black_paint, 0.25, 0.45)
            else:
                # Brass strap lugs
                r, g, b = shade_pbr(-0.3, -0.3, 0.90, brass, 0.22, 0.92)

            idx = row_off + x * 4
            buf[idx] = int(clamp(r) * 255)
            buf[idx + 1] = int(clamp(g) * 255)
            buf[idx + 2] = int(clamp(b) * 255)
            buf[idx + 3] = int(alpha * 255)

    return Image.frombytes("RGBA", (SIZE, SIZE), bytes(buf))


def generate_astrolabe_watch_brass() -> Image.Image:
    """512x512 3D top-down brass astrolabe pocket watch with midnight sunburst dial."""
    buf = bytearray(SIZE * SIZE * 4)
    brass = (0.89, 0.72, 0.41)
    brass_bright = (0.97, 0.85, 0.56)
    midnight = (0.06, 0.09, 0.15)
    midnight_hi = (0.12, 0.18, 0.28)

    cy = 22.0  # Shift watch body slightly down to leave room for top crown & bow
    outer_r = 196.0
    bezel_inner = 166.0

    for y in range(SIZE):
        py = y - HALF + 0.5
        row_off = y * SIZE * 4
        for x in range(SIZE):
            px = x - HALF + 0.5

            dist = math.hypot(px, py - cy)
            # Crown stem at 12 o'clock
            d_stem = sd_rounded_box(px, py + 190.0, 20.0, 18.0, 5.0)
            # Top bow ring above crown
            bow_d = abs(math.hypot(px, py + 210.0) - 34.0) - 6.5
            d_body = dist - outer_r

            d_all = min(d_body, d_stem, bow_d)
            if d_all > 1.8:
                continue

            alpha = clamp((1.8 - d_all) / 3.2)

            if d_body <= 1.2:
                ang = math.atan2(py - cy, px)
                ux = px / max(dist, 1e-6)
                uy = (py - cy) / max(dist, 1e-6)
                if dist >= bezel_inner:
                    # Domed brushed antique brass pocket watch bezel
                    t = (dist - bezel_inner) / (outer_r - bezel_inner)
                    slope = (t - 0.45) * 1.15
                    nx, ny, nz = normalize3(ux * slope, uy * slope, 0.80)
                    aniso = 0.88 + 0.24 * (math.cos(ang * 2.0 + 0.7) ** 2)
                    r, g, b = shade_pbr(nx, ny, nz, brass, 0.18, 0.94, aniso=aniso)
                else:
                    # Deep midnight-navy sunburst celestial astrolabe dial under domed crystal
                    t = dist / bezel_inner
                    sunburst = 0.5 + 0.5 * math.cos(ang * 4.0 - 0.8)
                    dr = lerp(midnight[0], midnight_hi[0], sunburst * (1.0 - t * 0.45))
                    dg = lerp(midnight[1], midnight_hi[1], sunburst * (1.0 - t * 0.45))
                    db = lerp(midnight[2], midnight_hi[2], sunburst * (1.0 - t * 0.45))

                    # Golden astrolabe celestial orbits & 12 hour markers
                    is_gold_detail = False
                    # Outer minute track ring & inner celestial ecliptic ring
                    if abs(dist - 150.0) < 1.3 or abs(dist - 104.0) < 1.1:
                        is_gold_detail = True
                    # Off-center ecliptic astrolabe ring
                    ecliptic_d = math.hypot(px - 16.0, (py - cy) + 18.0)
                    if abs(ecliptic_d - 82.0) < 1.35:
                        is_gold_detail = True
                    # 12 golden hour indices
                    hour_sector = abs(math.sin(ang * 6.0))
                    if 132.0 < dist < 148.0 and hour_sector < 0.055:
                        is_gold_detail = True

                    # Watch hands (10:10 classic horology pose)
                    # Hour hand pointing ~10 o'clock (-2.55 rad), minute hand ~2 o'clock (-0.52 rad)
                    lx = px
                    ly = py - cy
                    # Distance to hour hand segment
                    h_ang = -2.55
                    h_proj = lx * math.cos(h_ang) + ly * math.sin(h_ang)
                    h_perp = abs(-lx * math.sin(h_ang) + ly * math.cos(h_ang))
                    if -14.0 < h_proj < 88.0 and h_perp < lerp(5.2, 1.8, clamp(h_proj / 88.0)):
                        is_gold_detail = True
                    # Minute hand segment
                    m_ang = -0.52
                    m_proj = lx * math.cos(m_ang) + ly * math.sin(m_ang)
                    m_perp = abs(-lx * math.sin(m_ang) + ly * math.cos(m_ang))
                    if -18.0 < m_proj < 126.0 and m_perp < lerp(4.0, 1.3, clamp(m_proj / 126.0)):
                        is_gold_detail = True
                    # Center pinion cap
                    if dist < 10.5:
                        is_gold_detail = True

                    if is_gold_detail:
                        r, g, b = shade_pbr(-0.15, -0.20, 0.96, brass_bright, 0.16, 0.94)
                    else:
                        # Subtle inner bezel recess AO
                        recess_ao = smoothstep(1.0, 0.85, t)
                        r, g, b = dr * (0.55 + 0.45 * recess_ao), dg * (0.55 + 0.45 * recess_ao), db * (0.55 + 0.45 * recess_ao)

                    # Domed sapphire crystal reflection glaze across top-left arc
                    dome_nx = ux * t * 0.42
                    dome_ny = uy * t * 0.42
                    dome_nz = math.sqrt(max(0.2, 1.0 - dome_nx * dome_nx - dome_ny * dome_ny))
                    hx, hy, hz = normalize3(-0.48, -0.56, 1.75)
                    glass_spec = max(0.0, dome_nx * hx + dome_ny * hy + dome_nz * hz) ** 34.0
                    r = clamp(r + glass_spec * 0.42)
                    g = clamp(g + glass_spec * 0.44)
                    b = clamp(b + glass_spec * 0.48)
            elif d_stem <= 1.2:
                knurl = 0.86 + 0.14 * math.sin(px * 1.4)
                nx, ny, nz = normalize3(clamp(px / 20.0, -1.0, 1.0) * 0.65, -0.25, 0.72)
                r, g, b = shade_pbr(nx, ny, nz, (brass[0] * knurl, brass[1] * knurl, brass[2] * knurl), 0.24, 0.92)
            else:
                # Top bow ring
                r, g, b = shade_pbr(-0.25, -0.35, 0.90, brass_bright, 0.18, 0.94)

            idx = row_off + x * 4
            buf[idx] = int(clamp(r) * 255)
            buf[idx + 1] = int(clamp(g) * 255)
            buf[idx + 2] = int(clamp(b) * 255)
            buf[idx + 3] = int(alpha * 255)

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
                # Stepped lathe-turned brass flange
                t = (dist - collar_r) / (knurl_r - collar_r)
                lathe = 0.93 + 0.07 * math.sin(dist * 3.1)
                slope = math.sin(t * math.pi) * 0.45
                nx, ny, nz = normalize3(ux * slope, uy * slope, 0.88)
                r, g, b = shade_pbr(nx, ny, nz, (brass_bright[0] * lathe, brass_bright[1] * lathe, brass_bright[2] * lathe), 0.16, 0.95, aniso=aniso)
            elif dist >= neck_r:
                # Recessed shadow neck under the central finial handle
                t = (dist - neck_r) / (collar_r - neck_r)
                nx, ny, nz = normalize3(-ux * 0.6, -uy * 0.6, 0.78)
                ao = 0.48 + 0.52 * t
                r, g, b = shade_pbr(nx, ny, nz, (brass_deep[0] * ao, brass_deep[1] * ao, brass_deep[2] * ao), 0.28, 0.92, aniso=aniso)
            else:
                # Polished convex brass finial handle dome
                t = clamp(dist / neck_r)
                dome_z = math.sqrt(max(0.08, 1.0 - t * t * 0.75))
                nx, ny, nz = normalize3(ux * t * 0.82, uy * t * 0.82, dome_z)
                # Subtle engraved ring on top of finial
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
