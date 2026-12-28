#!/usr/bin/env python3
"""Procedural museum-grade 2D Badge Albedo + Tangent-Space Normal Map sculptor.

Generates 16 distinct 512x512 archetype relief sets (32 PNGs total: albedo +
Sobel tangent-space normal map) covering all 100 cloud-configured life
experiences, plus 4 cinematic 35mm film sample photographs.
"""

from __future__ import annotations

import math
import os
import random
from PIL import Image, ImageChops, ImageDraw, ImageFilter

OUT_BADGES = "/home/antigravity/vestige_app/assets/badges"
OUT_SAMPLES = "/home/antigravity/vestige_app/assets/samples"
SIZE = 512
CX = CY = SIZE // 2


def lerp(a: float, b: float, t: float) -> float:
    return a + (b - a) * t


def clamp(v: float, lo: float, hi: float) -> float:
    return lo if v < lo else (hi if v > hi else v)


def make_radial_base(outer_r: float = 228.0, style: str = "medallion") -> tuple[Image.Image, Image.Image]:
    """Create base medallion heightmap (0..255) and clean antialiased alpha mask."""
    h_bytes = bytearray(SIZE * SIZE)
    a_bytes = bytearray(SIZE * SIZE)
    rng = random.Random(42 if style == "medallion" else 99)

    for y in range(SIZE):
        dy = y - CY
        row = y * SIZE
        for x in range(SIZE):
            dx = x - CX
            dist = math.hypot(dx, dy)
            ang = math.atan2(dy, dx)

            if style == "wax":
                r_mod = outer_r + 6.5 * math.sin(ang * 5.0 + 0.4) + 3.5 * math.cos(ang * 9.0 - 0.8) + 2.0 * math.sin(ang * 13.0)
            elif style == "octa":
                sector = (ang % (math.pi / 4.0)) - (math.pi / 8.0)
                r_mod = outer_r * 0.94 / max(0.86, math.cos(sector * 0.88))
            else:
                r_mod = outer_r

            edge = r_mod - dist
            if edge <= -1.5:
                continue

            alpha = int(clamp((edge + 1.5) / 3.0, 0.0, 1.0) * 255)
            a_bytes[row + x] = alpha

            t = dist / max(r_mod, 1.0)
            if t > 0.90:
                bt = clamp((1.0 - t) / 0.10, 0.0, 1.0)
                base_h = 40.0 + 145.0 * math.sin(bt * math.pi * 0.5)
            elif t > 0.82:
                rt = (t - 0.82) / 0.08
                base_h = 160.0 + 48.0 * math.sin(rt * math.pi)
                if style == "milled":
                    base_h += 10.0 * math.sin(ang * 72.0)
                elif style == "faceted":
                    base_h += 14.0 * math.cos(ang * 24.0)
            elif t > 0.77:
                gt = (t - 0.77) / 0.05
                base_h = 105.0 + 45.0 * (1.0 - math.sin(gt * math.pi))
            else:
                base_h = 126.0 + 18.0 * (1.0 - (t / 0.77) ** 2)

            if style == "wax":
                grain = (rng.random() - 0.5) * 6.5
            elif style == "milled":
                grain = math.sin(dist * 1.45) * 3.0 + (rng.random() - 0.5) * 4.0
            else:
                grain = (rng.random() - 0.5) * 3.0

            h_bytes[row + x] = int(clamp(base_h + grain, 0.0, 255.0))

    h_img = Image.frombytes("L", (SIZE, SIZE), bytes(h_bytes))
    a_img = Image.frombytes("L", (SIZE, SIZE), bytes(a_bytes))
    return h_img, a_img


def draw_star(draw: ImageDraw.ImageDraw, cx: float, cy: float, r_out: float, r_in: float, points: int, fill: int) -> None:
    pts = []
    for i in range(points * 2):
        r = r_out if i % 2 == 0 else r_in
        a = -math.pi / 2 + i * math.pi / points
        pts.append((cx + math.cos(a) * r, cy + math.sin(a) * r))
    draw.polygon(pts, fill=fill)


def sculpt_motif(motif_id: str, base_h: Image.Image) -> tuple[Image.Image, Image.Image]:
    overlay = Image.new("L", (SIZE, SIZE), 0)
    carve = Image.new("L", (SIZE, SIZE), 0)
    od = ImageDraw.Draw(overlay)
    cd = ImageDraw.Draw(carve)

    if motif_id == "first_rain_coffee":
        for r, w, val in [(142, 4, 90), (110, 6, 130), (76, 8, 175), (42, 10, 210)]:
            od.ellipse([CX - r, CY - r + 14, CX + r, CY + r + 14], outline=val, width=w)
        for ox, oy, rad in [(-32, -52, 26), (0, -74, 34), (34, -48, 24)]:
            od.arc([CX + ox - rad, CY + oy - rad, CX + ox + rad, CY + oy + rad], 195, 345, fill=195, width=7)
        for rx, ry, ln in [(-115, -90, 44), (-65, -125, 36), (72, -110, 42), (118, -70, 34), (-98, 45, 32), (96, 52, 30)]:
            cd.line([CX + rx, CY + ry, CX + rx - ln * 0.35, CY + ry + ln], fill=130, width=4)
        od.polygon([(CX, CY - 14), (CX - 18, CY + 22), (CX + 18, CY + 22)], fill=230)
        od.ellipse([CX - 18, CY + 6, CX + 18, CY + 42], fill=230)

    elif motif_id == "midnight_transit":
        for i in range(36):
            a = i * math.tau / 36.0
            r0 = 148 if i % 3 == 0 else 156
            od.line([CX + math.cos(a) * r0, CY + math.sin(a) * r0, CX + math.cos(a) * 166, CY + math.sin(a) * 166],
                    fill=175 if i % 3 == 0 else 110, width=4 if i % 3 == 0 else 2)
        od.ellipse([CX - 10, CY - 122, CX + 82, CY - 30], fill=225)
        cd.ellipse([CX + 12, CY - 134, CX + 98, CY - 48], fill=215)
        od.line([CX - 136, CY + 24, CX + 136, CY + 24], fill=200, width=6)
        od.line([CX - 10, CY + 24, CX - 108, CY + 132], fill=215, width=8)
        od.line([CX + 10, CY + 24, CX + 108, CY + 132], fill=215, width=8)
        for k in range(1, 6):
            t = k / 5.5
            y = CY + 24 + (t ** 1.45) * 106
            half = 12 + (t ** 1.35) * 90
            od.line([CX - half, y, CX + half, y], fill=165, width=max(3, int(3 + t * 5)))

    elif motif_id == "golden_hour_sea":
        for i in range(16):
            a = -math.pi + i * (math.pi / 15.0)
            r1 = 152 if i % 2 == 0 else 124
            od.line([CX + math.cos(a) * 66, CY - 16 + math.sin(a) * 66, CX + math.cos(a) * r1, CY - 16 + math.sin(a) * r1],
                    fill=170 if i % 2 == 0 else 120, width=5)
        od.pieslice([CX - 58, CY - 74, CX + 58, CY + 42], 180, 360, fill=242)
        od.line([CX - 138, CY + 12, CX + 138, CY + 12], fill=210, width=6)
        for w_idx, wy in enumerate([24, 52, 80, 108]):
            pts = [(CX + sx, CY + wy + math.sin(sx * 0.055 + w_idx * 1.3) * (9.0 - w_idx * 1.2)) for sx in range(-136, 140, 8)]
            od.line(pts, fill=232 - w_idx * 20, width=9 - w_idx)
        for ry, rw in [(32, 46), (60, 34), (88, 24), (114, 16)]:
            od.rounded_rectangle([CX - rw, CY + ry - 4, CX + rw, CY + ry + 5], radius=4, fill=248)

    elif motif_id == "old_friend_reunion":
        od.ellipse([CX - 122, CY - 78, CX + 34, CY + 78], outline=220, width=14)
        od.ellipse([CX - 34, CY - 78, CX + 122, CY + 78], outline=220, width=14)
        od.ellipse([CX - 104, CY - 60, CX + 16, CY + 60], outline=140, width=3)
        od.ellipse([CX - 16, CY - 60, CX + 104, CY + 60], outline=140, width=3)
        draw_star(od, CX, CY, 44, 16, 4, 248)
        od.ellipse([CX - 13, CY - 13, CX + 13, CY + 13], fill=255)
        for i in range(12):
            a = i * math.tau / 12.0
            px, py = CX + math.cos(a) * 150, CY + math.sin(a) * 150
            od.ellipse([px - 5, py - 5, px + 5, py + 5], fill=185)

    elif motif_id == "solo_summit_dawn":
        od.ellipse([CX - 154, CY - 154, CX + 154, CY + 154], outline=170, width=4)
        od.ellipse([CX - 140, CY - 140, CX + 140, CY + 140], outline=115, width=2)
        od.polygon([(CX - 132, CY + 96), (CX - 54, CY - 28), (CX + 8, CY + 96)], fill=165)
        od.polygon([(CX - 8, CY + 96), (CX + 66, CY - 12), (CX + 134, CY + 96)], fill=150)
        od.polygon([(CX - 82, CY + 102), (CX, CY - 84), (CX + 82, CY + 102)], fill=235)
        od.line([(CX, CY - 84), (CX - 12, CY + 24), (CX + 8, CY + 102)], fill=255, width=6)
        draw_star(od, CX, CY - 114, 28, 8, 4, 250)
        od.line([CX - 126, CY + 106, CX + 126, CY + 106], fill=190, width=5)

    elif motif_id == "aurora_epiphany":
        for r, w, v in [(154, 4, 150), (132, 3, 185), (104, 2, 130)]:
            od.ellipse([CX - r, CY - r, CX + r, CY + r], outline=v, width=w)
        for rot_i in range(3):
            a0 = rot_i * math.pi / 3.0
            pts = []
            for s in range(73):
                t = s * math.tau / 72.0
                ex, ey = math.cos(t) * 140, math.sin(t) * 52
                pts.append((CX + ex * math.cos(a0) - ey * math.sin(a0), CY + ex * math.sin(a0) + ey * math.cos(a0)))
            od.line(pts, fill=195, width=5)
        od.polygon([(CX, CY - 96), (CX + 62, CY), (CX, CY + 96), (CX - 62, CY)], fill=170)
        od.polygon([(CX, CY - 68), (CX + 40, CY), (CX, CY + 68), (CX - 40, CY)], fill=215)
        od.line([(CX, CY - 96), (CX, CY + 96)], fill=255, width=5)
        od.line([(CX - 62, CY), (CX + 62, CY)], fill=245, width=4)
        draw_star(od, CX, CY, 44, 14, 8, 255)

    elif motif_id == "cloud_first_snow":
        od.ellipse([CX - 150, CY - 150, CX + 150, CY + 150], outline=160, width=4)
        for i in range(6):
            a = i * math.pi / 3.0 - math.pi / 2.0
            ux, uy = math.cos(a), math.sin(a)
            px, py = -uy, ux
            od.line([CX, CY, CX + ux * 136, CY + uy * 136], fill=238, width=8)
            for d, bl in [(56, 32), (92, 26), (118, 16)]:
                bx, by = CX + ux * d, CY + uy * d
                for sign in (-1, 1):
                    od.line([bx, by, bx + (ux * 0.58 + px * sign * 0.82) * bl, by + (uy * 0.58 + py * sign * 0.82) * bl], fill=220, width=5)
        hex_pts = [(CX + math.cos(i * math.pi / 3.0) * 34, CY + math.sin(i * math.pi / 3.0) * 34) for i in range(6)]
        od.polygon(hex_pts, fill=248)
        draw_star(od, CX, CY, 22, 9, 6, 255)

    elif motif_id == "first_steps":
        # Two tender sculpted baby footprints framed by a delicate botanical wheat wreath
        od.ellipse([CX - 148, CY - 148, CX + 148, CY + 148], outline=140, width=3)
        for side in (-1, 1):
            for k in range(7):
                a = math.pi * 0.55 + k * 0.25 if side == -1 else math.pi * 0.45 - k * 0.25
                px = CX + math.cos(a) * 138
                py = CY + math.sin(a) * 138
                od.ellipse([px - 10, py - 6, px + 10, py + 6], fill=170)
        # Left & right footprints
        for fx, fy, tilt_x in [(-38, 12, -1), (42, -14, 1)]:
            od.ellipse([CX + fx - 24, CY + fy - 24, CX + fx + 24, CY + fy + 38], fill=232)
            od.ellipse([CX + fx - 18, CY + fy + 24, CX + fx + 18, CY + fy + 64], fill=222)
            for ti, (tx, ty, tr) in enumerate([(-20, -40, 9), (-8, -48, 8), (5, -49, 7.5), (16, -44, 7), (25, -34, 6)]):
                cx_t = CX + fx + tx * tilt_x
                cy_t = CY + fy + ty
                od.ellipse([cx_t - tr, cy_t - tr, cx_t + tr, cy_t + tr], fill=240)
        draw_star(od, CX, CY - 118, 18, 6, 4, 215)

    elif motif_id == "sweet_icecream":
        # Summer waffle cone + swirling scoop + joyful sun-sparkle dots
        od.ellipse([CX - 146, CY - 146, CX + 146, CY + 146], outline=150, width=4)
        # Waffle cone
        od.polygon([(CX - 48, CY + 2), (CX + 48, CY + 2), (CX, CY + 126)], fill=215)
        for offset in (-26, 0, 26):
            cd.line([CX + offset - 20, CY + 10, CX + offset + 28, CY + 96], fill=95, width=3)
            cd.line([CX + offset + 20, CY + 10, CX + offset - 28, CY + 96], fill=95, width=3)
        # Double cream scoop + soft swirl crest
        od.ellipse([CX - 62, CY - 78, CX + 62, CY + 24], fill=242)
        od.ellipse([CX - 46, CY - 112, CX + 46, CY - 26], fill=250)
        od.ellipse([CX - 14, CY - 130, CX + 14, CY - 102], fill=255)
        # Sparkling stars around
        for sx, sy, sr in [(-96, -54, 16), (98, -42, 18), (-82, 58, 12), (86, 62, 14)]:
            draw_star(od, CX + sx, CY + sy, sr, sr * 0.36, 4, 210)

    elif motif_id == "flight_wings":
        # Stylized aviation wings + globe latitude/longitude meridian arcs + plane silhouette
        od.ellipse([CX - 150, CY - 150, CX + 150, CY + 150], outline=160, width=4)
        od.ellipse([CX - 106, CY - 106, CX + 106, CY + 106], outline=125, width=3)
        od.ellipse([CX - 54, CY - 106, CX + 54, CY + 106], outline=115, width=3)
        od.line([CX - 106, CY, CX + 106, CY], fill=115, width=3)
        # Sleek jet rising diagonally up-right
        od.polygon([(CX + 86, CY - 82), (CX + 18, CY - 2), (CX + 38, CY + 96), (CX + 12, CY + 78),
                    (CX - 16, CY + 18), (CX - 76, CY + 58), (CX - 88, CY + 46), (CX - 34, CY - 10),
                    (CX - 94, CY - 28), (CX - 76, CY - 46), (CX - 2, CY - 34)], fill=246)
        # Flight contrail arc
        od.arc([CX - 134, CY - 92, CX + 98, CY + 140], 110, 210, fill=195, width=5)

    elif motif_id == "highspeed_rail":
        # Aerodynamic bullet train nose + speed-line horizons + compass ring
        od.ellipse([CX - 150, CY - 150, CX + 150, CY + 150], outline=165, width=4)
        # Sleek speed lines
        for sy, sw in [(-78, 110), (-44, 128), (82, 126), (108, 92)]:
            od.line([CX - sw, CY + sy, CX + sw, CY + sy], fill=150, width=4)
        # Bullet train front contour
        od.polygon([(CX - 118, CY + 48), (CX - 74, CY - 34), (CX + 26, CY - 46), (CX + 116, CY + 18), (CX + 104, CY + 48)], fill=238)
        # Panoramic cockpit window groove
        cd.polygon([(CX - 24, CY - 28), (CX + 28, CY - 34), (CX + 76, CY - 2), (CX + 12, CY - 2)], fill=125)
        # Twin high-speed rails below
        od.line([CX - 126, CY + 58, CX + 126, CY + 58], fill=220, width=7)
        draw_star(od, CX + 72, CY - 88, 20, 7, 4, 230)

    elif motif_id == "landmark_pavilion":
        # Classical sweeping pavilion eaves + mountain arch + heritage seal frame
        od.rounded_rectangle([CX - 122, CY - 122, CX + 122, CY + 122], radius=22, outline=165, width=5)
        # Upper sweeping roof
        od.polygon([(CX, CY - 104), (CX + 98, CY - 38), (CX + 78, CY - 26), (CX - 78, CY - 26), (CX - 98, CY - 38)], fill=244)
        # Lower wider eave
        od.polygon([(CX - 82, CY - 16), (CX + 82, CY - 16), (CX + 112, CY + 24), (CX - 112, CY + 24)], fill=232)
        # Pillars
        for px in (-62, -22, 22, 62):
            od.rectangle([CX + px - 7, CY + 24, CX + px + 7, CY + 86], fill=215)
        # Stone plinth steps
        od.rectangle([CX - 96, CY + 86, CX + 96, CY + 102], fill=225)
        od.rectangle([CX - 112, CY + 102, CX + 112, CY + 116], fill=195)

    elif motif_id == "hearth_cuisine":
        # Warm ceramic bowl + chopsticks + rising hearth steam ribbons
        od.ellipse([CX - 146, CY - 146, CX + 146, CY + 146], outline=150, width=4)
        # Bowl body
        od.chord([CX - 102, CY - 58, CX + 102, CY + 116], 0, 180, fill=236)
        od.rectangle([CX - 48, CY + 106, CX + 48, CY + 122], fill=224)
        od.line([CX - 104, CY + 28, CX + 104, CY + 28], fill=250, width=7)
        # Rising aroma curves
        for ox in (-42, 0, 42):
            od.arc([CX + ox - 18, CY - 102, CX + ox + 18, CY - 14], 120, 260, fill=215, width=7)
            od.arc([CX + ox - 18, CY - 62, CX + ox + 18, CY + 10], 300, 80, fill=215, width=7)

    elif motif_id == "milestone_laurel":
        # Classical victory laurel wreath + central flame/torch milestone
        for side in (-1, 1):
            for k in range(9):
                a = math.pi * 0.62 + k * 0.22 if side == -1 else math.pi * 0.38 - k * 0.22
                px, py = CX + math.cos(a) * 130, CY + math.sin(a) * 130
                od.ellipse([px - 15, py - 9, px + 15, py + 9], fill=215)
        # Central sculpted torch / pillar + radiant crown star
        od.polygon([(CX - 16, CY + 96), (CX + 16, CY + 96), (CX + 26, CY - 18), (CX - 26, CY - 18)], fill=234)
        od.polygon([(CX - 36, CY - 18), (CX + 36, CY - 18), (CX + 24, CY - 4), (CX - 24, CY - 4)], fill=248)
        draw_star(od, CX, CY - 66, 46, 18, 4, 255)

    elif motif_id == "heart_bond":
        # Sculpted double-knot wax heart emblem + orbital halo
        od.ellipse([CX - 148, CY - 148, CX + 148, CY + 148], outline=155, width=4)
        od.ellipse([CX - 76, CY - 76, CX + 8, CY + 8], fill=236)
        od.ellipse([CX - 8, CY - 76, CX + 76, CY + 8], fill=236)
        od.polygon([(CX - 74, CY - 24), (CX + 74, CY - 24), (CX, CY + 98)], fill=236)
        # Inner sculpted luminous core
        draw_star(od, CX, CY - 12, 26, 10, 4, 255)
        for i in range(8):
            a = i * math.tau / 8.0
            od.ellipse([CX + math.cos(a) * 124 - 4, CY + math.sin(a) * 124 - 4, CX + math.cos(a) * 124 + 4, CY + math.sin(a) * 124 + 4], fill=190)

    elif motif_id == "arts_compass":
        # Vinyl record / theater aperture + quill/compass rose
        for r, w, v in [(148, 4, 155), (126, 3, 130), (104, 3, 145), (82, 3, 130)]:
            od.ellipse([CX - r, CY - r, CX + r, CY + r], outline=v, width=w)
        draw_star(od, CX, CY, 96, 22, 4, 240)
        draw_star(od, CX, CY, 62, 16, 8, 225)
        od.ellipse([CX - 24, CY - 24, CX + 24, CY + 24], fill=255)

    beveled_add = overlay.filter(ImageFilter.GaussianBlur(radius=3.2))
    beveled_sharp = overlay.filter(ImageFilter.GaussianBlur(radius=1.1))
    relief = ImageChops.blend(beveled_add, beveled_sharp, 0.45)
    beveled_carve = carve.filter(ImageFilter.GaussianBlur(radius=2.2))

    b_data = base_h.tobytes()
    r_data = relief.tobytes()
    c_data = beveled_carve.tobytes()
    out_h = bytearray(SIZE * SIZE)
    for i in range(SIZE * SIZE):
        v = b_data[i] + r_data[i] * 0.44 - c_data[i] * 0.34
        out_h[i] = 0 if v < 0 else (255 if v > 255 else int(v))

    return Image.frombytes("L", (SIZE, SIZE), bytes(out_h)), relief


def height_to_normal(height_img: Image.Image, alpha_img: Image.Image, strength: float = 3.8) -> Image.Image:
    h = height_img.filter(ImageFilter.GaussianBlur(radius=0.6))
    w, hh = h.size
    px = h.tobytes()
    apx = alpha_img.tobytes()
    out = bytearray(w * hh * 4)

    for y in range(hh):
        ym1 = max(0, y - 1) * w
        y0 = y * w
        yp1 = min(hh - 1, y + 1) * w
        for x in range(w):
            xm1 = max(0, x - 1)
            xp1 = min(w - 1, x + 1)
            idx = y0 + x
            a = apx[idx]
            o = idx * 4
            if a == 0:
                out[o] = 128
                out[o + 1] = 128
                out[o + 2] = 255
                out[o + 3] = 0
                continue

            tl, tc, tr = px[ym1 + xm1], px[ym1 + x], px[ym1 + xp1]
            ml, mr = px[y0 + xm1], px[y0 + xp1]
            bl, bc, br = px[yp1 + xm1], px[yp1 + x], px[yp1 + xp1]

            dx = ((tr + 2 * mr + br) - (tl + 2 * ml + bl)) / 1020.0
            dy = ((bl + 2 * bc + br) - (tl + 2 * tc + tr)) / 1020.0

            nx, ny, nz = -dx * strength, -dy * strength, 1.0
            inv_len = 1.0 / math.sqrt(nx * nx + ny * ny + nz * nz)
            out[o] = int(clamp((nx * inv_len * 0.5 + 0.5) * 255.0, 0.0, 255.0))
            out[o + 1] = int(clamp((ny * inv_len * 0.5 + 0.5) * 255.0, 0.0, 255.0))
            out[o + 2] = int(clamp((nz * inv_len * 0.5 + 0.5) * 255.0, 0.0, 255.0))
            out[o + 3] = a

    return Image.frombytes("RGBA", (w, hh), bytes(out))


def render_albedo(
    height_img: Image.Image,
    relief_img: Image.Image,
    alpha_img: Image.Image,
    palette: dict[str, tuple[int, int, int]],
) -> Image.Image:
    blurred = height_img.filter(ImageFilter.GaussianBlur(radius=8.0))
    h_b, bl_b, r_b, a_b = height_img.tobytes(), blurred.tobytes(), relief_img.tobytes(), alpha_img.tobytes()
    base_c, recess_c, crest_c = palette["base"], palette["recess"], palette["crest"]

    out = bytearray(SIZE * SIZE * 4)
    for i in range(SIZE * SIZE):
        a = a_b[i]
        o = i * 4
        if a == 0:
            continue
        h_val = h_b[i] / 255.0
        cav = clamp((h_b[i] - bl_b[i]) / 65.0, -1.0, 1.0)
        rel = r_b[i] / 255.0
        if cav < 0:
            t_rec = clamp(-cav * 0.85, 0.0, 1.0)
            cr, cg, cb = lerp(base_c[0], recess_c[0], t_rec), lerp(base_c[1], recess_c[1], t_rec), lerp(base_c[2], recess_c[2], t_rec)
        else:
            t_hi = clamp(cav * 0.55 + rel * 0.65, 0.0, 1.0)
            cr, cg, cb = lerp(base_c[0], crest_c[0], t_hi), lerp(base_c[1], crest_c[1], t_hi), lerp(base_c[2], crest_c[2], t_hi)

        shade = 1.06 - 0.14 * ((i // SIZE) / float(SIZE)) + (h_val - 0.5) * 0.12
        out[o] = int(clamp(cr * shade, 0.0, 255.0))
        out[o + 1] = int(clamp(cg * shade, 0.0, 255.0))
        out[o + 2] = int(clamp(cb * shade, 0.0, 255.0))
        out[o + 3] = a

    return Image.frombytes("RGBA", (SIZE, SIZE), bytes(out))


def main() -> None:
    os.makedirs(OUT_BADGES, exist_ok=True)
    specs = [
        ("first_rain_coffee", "wax", 3.4, {"base": (196, 184, 166), "recess": (108, 95, 81), "crest": (236, 227, 212)}),
        ("midnight_transit", "wax", 3.6, {"base": (176, 168, 156), "recess": (88, 84, 78), "crest": (224, 218, 206)}),
        ("golden_hour_sea", "milled", 4.2, {"base": (198, 156, 84), "recess": (96, 67, 28), "crest": (244, 216, 146)}),
        ("old_friend_reunion", "milled", 4.0, {"base": (188, 142, 82), "recess": (88, 58, 28), "crest": (238, 202, 138)}),
        ("solo_summit_dawn", "octa", 4.6, {"base": (34, 41, 48), "recess": (14, 17, 22), "crest": (196, 208, 214)}),
        ("aurora_epiphany", "faceted", 4.8, {"base": (36, 40, 62), "recess": (14, 16, 28), "crest": (204, 218, 246)}),
        ("cloud_first_snow", "octa", 4.4, {"base": (30, 42, 54), "recess": (12, 18, 26), "crest": (212, 232, 246)}),
        # 9 new archetype medallions for 100-experience catalog
        ("first_steps", "wax", 3.8, {"base": (204, 186, 158), "recess": (118, 98, 74), "crest": (244, 232, 208)}),
        ("sweet_icecream", "wax", 3.6, {"base": (198, 176, 162), "recess": (112, 90, 78), "crest": (242, 228, 218)}),
        ("flight_wings", "milled", 4.3, {"base": (192, 162, 102), "recess": (94, 72, 34), "crest": (244, 224, 166)}),
        ("highspeed_rail", "milled", 4.2, {"base": (172, 174, 176), "recess": (76, 80, 86), "crest": (234, 238, 242)}),
        ("landmark_pavilion", "milled", 4.4, {"base": (184, 128, 86), "recess": (86, 48, 28), "crest": (238, 194, 148)}),
        ("hearth_cuisine", "wax", 3.7, {"base": (194, 154, 114), "recess": (102, 68, 42), "crest": (240, 212, 178)}),
        ("milestone_laurel", "milled", 4.4, {"base": (206, 166, 86), "recess": (104, 74, 26), "crest": (250, 226, 154)}),
        ("heart_bond", "wax", 4.0, {"base": (166, 78, 72), "recess": (82, 30, 28), "crest": (228, 156, 142)}),
        ("arts_compass", "octa", 4.5, {"base": (44, 38, 52), "recess": (18, 14, 24), "crest": (212, 198, 228)}),
    ]

    for badge_id, style, strength, palette in specs:
        albedo_path = os.path.join(OUT_BADGES, f"{badge_id}_albedo.png")
        normal_path = os.path.join(OUT_BADGES, f"{badge_id}_normal.png")
        if os.path.exists(albedo_path) and os.path.exists(normal_path):
            print(f"Cached {badge_id}")
            continue
        base_h, alpha = make_radial_base(style=style)
        height_img, relief_img = sculpt_motif(badge_id, base_h)
        normal_img = height_to_normal(height_img, alpha, strength=strength)
        albedo_img = render_albedo(height_img, relief_img, alpha, palette)
        albedo_img.save(albedo_path, optimize=True)
        normal_img.save(normal_path, optimize=True)
        print(f"Generated {badge_id} (albedo + normal)")


if __name__ == "__main__":
    main()
