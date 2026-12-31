#!/usr/bin/env python3
"""
离线 3D PBR 摄影棚烘焙管线 (Offline 3D PBR Studio Asset Baker)
=============================================================
基于纯标准 numpy + Pillow，采用：
- 真 3D 高度场法线（解析/有限差分梯度）
- Studio HDRI 摄影棚柔光箱 IBL 环境反射（主柔光箱 + 侧补光板 + 暗旗板对比 + 桌面暖反弹）
- Cook-Torrance GGX 微表面高光 + Fresnel Schlick + 能量守恒漫反射
- 各向异性车削拉丝金属（同心车削转盘 / 圆柱沉孔钕磁铁）
- 多尺度腔体 AO + 物理接触阴影 + 亚克力透光焦散投影
- Filmic ACES 色调映射 + TPDF 三角防色带抖动
- 严格零卡通黑描边！

运行方式：
    python3 scripts/generate_pbr_ui_assets.py

输出目录：
    app/src/main/res/drawable-nodpi/pbr_*.webp
"""

from __future__ import annotations

import math
import os
import sys
import time
from pathlib import Path
from typing import Tuple

import numpy as np
from PIL import Image, ImageFilter

REPO_ROOT = Path(__file__).resolve().parent.parent
OUT_DIR = REPO_ROOT / "app" / "src" / "main" / "res" / "drawable-nodpi"
PREVIEW_DIR = Path("/tmp")

RNG = np.random.default_rng(20260420)


# =============================================================================
# 1. 基础数学、SDF 与图像滤波工具
# =============================================================================

def clamp01(x: np.ndarray) -> np.ndarray:
    return np.clip(x, 0.0, 1.0)


def smoothstep(edge0: float, edge1: float, x: np.ndarray) -> np.ndarray:
    t = np.clip((x - edge0) / (edge1 - edge0 + 1e-12), 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


def mix(a, b, t):
    return a * (1.0 - t) + b * t


def sd_rounded_box(
    px: np.ndarray,
    py: np.ndarray,
    cx: float,
    cy: float,
    hx: float,
    hy: float,
    r: float,
) -> np.ndarray:
    """精确 2D 圆角矩形有符号距离场（像素单位，内部为负）。"""
    qx = np.abs(px - cx) - (hx - r)
    qy = np.abs(py - cy) - (hy - r)
    outside = np.hypot(np.maximum(qx, 0.0), np.maximum(qy, 0.0))
    inside = np.minimum(np.maximum(qx, qy), 0.0)
    return outside + inside - r


def sd_box_rect(
    px: np.ndarray,
    py: np.ndarray,
    left: float,
    top: float,
    right: float,
    bottom: float,
    r: float,
) -> np.ndarray:
    cx = 0.5 * (left + right)
    cy = 0.5 * (top + bottom)
    hx = 0.5 * (right - left)
    hy = 0.5 * (bottom - top)
    return sd_rounded_box(px, py, cx, cy, hx, hy, r)


def sd_segment(
    px: np.ndarray,
    py: np.ndarray,
    ax: float,
    ay: float,
    bx: float,
    by: float,
) -> np.ndarray:
    pax = px - ax
    pay = py - ay
    bax = bx - ax
    bay = by - ay
    denom = bax * bax + bay * bay + 1e-12
    h = np.clip((pax * bax + pay * bay) / denom, 0.0, 1.0)
    return np.hypot(pax - bax * h, pay - bay * h)


def sd_triangle(
    px: np.ndarray,
    py: np.ndarray,
    p0: Tuple[float, float],
    p1: Tuple[float, float],
    p2: Tuple[float, float],
) -> np.ndarray:
    """精确 2D 实心三角形有符号距离场（内部为负）。"""
    pts = [p0, p1, p2]
    d_min = np.full_like(px, 1e9)
    sign_prod = np.full_like(px, -1e9)
    for i in range(3):
        ax, ay = pts[i]
        bx, by = pts[(i + 1) % 3]
        ex, ey = bx - ax, by - ay
        wx, wy = px - ax, py - ay
        t = np.clip((wx * ex + wy * ey) / (ex * ex + ey * ey + 1e-12), 0.0, 1.0)
        dx = wx - ex * t
        dy = wy - ey * t
        d_min = np.minimum(d_min, dx * dx + dy * dy)
    # Winding / half-plane test (assumes clockwise in image coords y-down)
    s0 = (px - p0[0]) * (p1[1] - p0[1]) - (py - p0[1]) * (p1[0] - p0[0])
    s1 = (px - p1[0]) * (p2[1] - p1[1]) - (py - p1[1]) * (p2[0] - p1[0])
    s2 = (px - p2[0]) * (p0[1] - p2[1]) - (py - p2[1]) * (p0[0] - p2[0])
    inside = ((s0 >= 0) & (s1 >= 0) & (s2 >= 0)) | ((s0 <= 0) & (s1 <= 0) & (s2 <= 0))
    dist = np.sqrt(d_min)
    return np.where(inside, -dist, dist)


def gaussian_blur_f32(arr: np.ndarray, radius: float) -> np.ndarray:
    """精确 float32 高斯模糊（基于 reflect 填充 + 2D RFFT，零 8-bit 量化损失且支持任意大半径）。"""
    sigma = float(radius)
    if sigma <= 0.05:
        return arr.astype(np.float32, copy=True)
    h, w = arr.shape
    pad = min(int(math.ceil(sigma * 3.0)), max(h, w))
    padded = np.pad(arr.astype(np.float32), ((pad, pad), (pad, pad)), mode="edge")
    ph, pw = padded.shape
    fy = np.fft.fftfreq(ph).astype(np.float32)
    fx = np.fft.rfftfreq(pw).astype(np.float32)
    # 2D separable Gaussian transfer function in frequency domain
    gy = np.exp(-2.0 * (np.pi * sigma * fy) ** 2).astype(np.float32)
    gx = np.exp(-2.0 * (np.pi * sigma * fx) ** 2).astype(np.float32)
    spec = np.fft.rfft2(padded)
    spec *= gy[:, None] * gx[None, :]
    out = np.fft.irfft2(spec, s=(ph, pw)).astype(np.float32)
    return out[pad : pad + h, pad : pad + w]


def value_noise_2d(h: int, w: int, grid_h: int, grid_w: int, seed: int) -> np.ndarray:
    """双三次/双线性平滑插值程序噪声，用于棉纸纤维、洞石孔隙与喷砂微粒。"""
    rng = np.random.default_rng(seed)
    base = rng.random((grid_h, grid_w), dtype=np.float32)
    img = Image.fromarray(base, mode="F")
    up = img.resize((w, h), resample=Image.Resampling.BICUBIC)
    return np.asarray(up, dtype=np.float32)


def fbm_noise(h: int, w: int, base_cells: int = 8, octaves: int = 4, seed: int = 42) -> np.ndarray:
    acc = np.zeros((h, w), dtype=np.float32)
    amp = 0.5
    total = 0.0
    for i in range(octaves):
        scale = base_cells * (2 ** i)
        gh = max(2, min(h, int(scale * h / max(w, h))))
        gw = max(2, min(w, int(scale * w / max(w, h))))
        acc += amp * value_noise_2d(h, w, gh, gw, seed + i * 97)
        total += amp
        amp *= 0.5
    return acc / max(total, 1e-6)


def make_grid(w: int, h: int) -> Tuple[np.ndarray, np.ndarray]:
    xs = np.arange(w, dtype=np.float32) + 0.5
    ys = np.arange(h, dtype=np.float32) + 0.5
    return np.meshgrid(xs, ys)


# =============================================================================
# 2. 3D 高度场法线 + Studio HDRI IBL + Cook-Torrance GGX + ACES Filmic
# =============================================================================

def normals_from_height(height: np.ndarray, strength: float = 1.0) -> Tuple[np.ndarray, np.ndarray, np.ndarray]:
    """从 2D 高度场精确计算单位 3D 法线 (nx, ny, nz)，y 轴向下（屏幕坐标）。"""
    gy, gx = np.gradient(height.astype(np.float32))
    nx = -gx * strength
    ny = -gy * strength
    nz = np.ones_like(nx, dtype=np.float32)
    inv_len = 1.0 / np.sqrt(nx * nx + ny * ny + nz * nz + 1e-12)
    return nx * inv_len, ny * inv_len, nz * inv_len


def normalize3(x: np.ndarray, y: np.ndarray, z: np.ndarray) -> Tuple[np.ndarray, np.ndarray, np.ndarray]:
    inv = 1.0 / np.sqrt(x * x + y * y + z * z + 1e-12)
    return x * inv, y * inv, z * inv


def sample_studio_hdri(
    rx: np.ndarray,
    ry: np.ndarray,
    rz: np.ndarray,
    roughness: np.ndarray | float,
) -> np.ndarray:
    """
    解析 Studio HDRI 摄影棚穹顶环境贴图（返回线性 HDR RGB, shape (H, W, 3)）：
    - 左上大面积主柔光箱（5200K 暖白漫射柔光，照亮左上倒角与弧面）
    - 顶部柔和天光带
    - 右侧冷暖微补光反光板
    - 中段暗色摄影棚黑旗板（塑造镀铬与釉面陶瓷的真实高级明暗对比）
    - 下方暖洞石桌面反弹光
    """
    r = np.clip(roughness, 0.03, 1.0)
    # 柔光箱边缘随粗糙度自然软化
    soft_exp = 1.0 / (r * r * 1.8 + 0.06)

    # 基础柔棚穹顶渐变（上暖白、中中性灰、下暖石反弹）
    up_t = clamp01(-ry * 0.5 + 0.5)
    base = np.empty(rx.shape + (3,), dtype=np.float32)
    # 下方桌面反弹暖米灰 -> 上方棚顶浅暖白
    base[..., 0] = mix(0.46, 0.86, up_t)
    base[..., 1] = mix(0.43, 0.84, up_t)
    base[..., 2] = mix(0.39, 0.81, up_t)

    # 1. 主柔光箱（左上偏前：方向 (-0.52, -0.58, 0.63)）
    lx1, ly1, lz1 = -0.52, -0.58, 0.63
    d1 = np.maximum(rx * lx1 + ry * ly1 + rz * lz1, 0.0)
    # 矩形柔光箱软边近似
    sb1 = smoothstep(0.56 - 0.36 * r, 0.92, d1)
    sb1_core = np.power(d1, np.clip(soft_exp * 0.55, 1.5, 42.0))
    key_boost = (sb1 * 1.35 + sb1_core * 1.15) * (1.0 - 0.38 * r)
    base[..., 0] += key_boost * 1.05
    base[..., 1] += key_boost * 1.01
    base[..., 2] += key_boost * 0.95

    # 2. 右上辅助长条柔光灯（Rim/Fill Strip：(0.68, -0.35, 0.64)）
    lx2, ly2, lz2 = 0.68, -0.35, 0.64
    d2 = np.maximum(rx * lx2 + ry * ly2 + rz * lz2, 0.0)
    sb2 = smoothstep(0.68 - 0.30 * r, 0.96, d2) * (1.0 - 0.45 * r)
    base[..., 0] += sb2 * 0.58
    base[..., 1] += sb2 * 0.60
    base[..., 2] += sb2 * 0.64

    # 3. 摄影棚黑旗板暗带（Horizon Negative Fill，塑造金属/陶瓷立体反射对比）
    neg_band = np.exp(-((ry - 0.12) / (0.22 + 0.35 * r)) ** 2) * (1.0 - 0.65 * r)
    base *= (1.0 - 0.42 * neg_band)[..., None]

    # 4. 底部柔和暖洞石回光（Bounce Card：(0.15, 0.78, 0.60)）
    d3 = np.maximum(rx * 0.15 + ry * 0.78 + rz * 0.60, 0.0)
    bounce = np.power(d3, 2.2) * 0.24
    base[..., 0] += bounce * 1.08
    base[..., 1] += bounce * 0.98
    base[..., 2] += bounce * 0.85

    return base


def pbr_shade(
    nx: np.ndarray,
    ny: np.ndarray,
    nz: np.ndarray,
    albedo: np.ndarray,
    roughness: np.ndarray | float,
    metallic: np.ndarray | float,
    ao: np.ndarray | float = 1.0,
    aniso_tangent: Tuple[np.ndarray, np.ndarray] | None = None,
    aniso_strength: float = 0.0,
    exposure: float = 1.0,
) -> np.ndarray:
    """
    物理 Cook-Torrance GGX + Studio HDRI IBL 渲染内核（正交摄影棚视角 V=(0,0,1)）。
    返回线性 HDR RGB (H, W, 3)。
    """
    r = np.clip(roughness, 0.04, 0.98).astype(np.float32) if isinstance(roughness, np.ndarray) else np.full_like(nx, float(np.clip(roughness, 0.04, 0.98)))
    m = np.clip(metallic, 0.0, 1.0).astype(np.float32) if isinstance(metallic, np.ndarray) else np.full_like(nx, float(np.clip(metallic, 0.0, 1.0)))
    ao_arr = ao if isinstance(ao, np.ndarray) else np.full_like(nx, float(ao))

    # 视线 V = (0, 0, 1)
    ndotv = np.clip(nz, 0.001, 1.0)
    # 反射向量 R = 2(N·V)N - V
    rx = 2.0 * ndotv * nx
    ry = 2.0 * ndotv * ny
    rz = 2.0 * ndotv * nz - 1.0

    # F0 基础反射率
    f0 = mix(np.array([0.04, 0.04, 0.04], dtype=np.float32), albedo, m[..., None])
    # Schlick Fresnel (考虑粗糙度衰减)
    fresnel_pow = np.power(1.0 - ndotv, 5.0)[..., None]
    f_ibl = f0 + (np.maximum(1.0 - r[..., None], f0) - f0) * fresnel_pow

    # 1. IBL 漫反射 + 镜面环境反射
    irradiance = sample_studio_hdri(nx, ny, nz, np.full_like(r, 0.92))
    spec_env = sample_studio_hdri(rx, ry, rz, r)

    kd = (1.0 - f_ibl) * (1.0 - m[..., None])
    # 漫反射柔和乘以 AO；镜面反射用近似 specular AO
    spec_ao = clamp01(np.power(ndotv + ao_arr, np.exp2(-16.0 * r - 1.0)) - 1.0 + ao_arr)
    color = (kd * albedo * irradiance * 0.72) * ao_arr[..., None] + spec_env * f_ibl * spec_ao[..., None] * 0.85

    # 2. 两盏摄影棚主定向柔光灯 GGX 镜面 + 漫反射
    lights = [
        # (dir_x, dir_y, dir_z, rgb, intensity)
        (-0.46, -0.56, 0.69, np.array([1.04, 1.00, 0.94], dtype=np.float32), 0.78),
        (0.62, -0.28, 0.73, np.array([0.92, 0.95, 1.02], dtype=np.float32), 0.30),
    ]
    alpha_g = r * r
    alpha2 = alpha_g * alpha_g
    k_g = ((r + 1.0) ** 2) / 8.0
    g_v = ndotv / (ndotv * (1.0 - k_g) + k_g + 1e-6)

    for lx, ly, lz, lcol, lint in lights:
        ndotl = np.clip(nx * lx + ny * ly + nz * lz, 0.0, 1.0)
        # Half vector H = normalize(L + V)
        hx, hy, hz = normalize3(
            np.full_like(nx, lx),
            np.full_like(ny, ly),
            np.full_like(nz, lz + 1.0),
        )
        ndoth = np.clip(nx * hx + ny * hy + nz * hz, 0.0, 1.0)
        vdoth = np.clip(hz, 0.0, 1.0)

        if aniso_tangent is not None and aniso_strength > 0.01:
            tx, ty = aniso_tangent
            bx, by = -ty, tx
            tdoth = tx * hx + ty * hy
            bdoth = bx * hx + by * hy
            at = np.clip(alpha_g * (1.0 + aniso_strength * 2.2), 0.03, 0.95)
            ab = np.clip(alpha_g * (1.0 - aniso_strength * 0.72), 0.02, 0.95)
            denom_a = (tdoth * tdoth) / (at * at + 1e-6) + (bdoth * bdoth) / (ab * ab + 1e-6) + ndoth * ndoth
            d_term = 1.0 / (math.pi * at * ab * denom_a * denom_a + 1e-6)
        else:
            denom = ndoth * ndoth * (alpha2 - 1.0) + 1.0
            d_term = alpha2 / (math.pi * denom * denom + 1e-6)

        g_l = ndotl / (ndotl * (1.0 - k_g) + k_g + 1e-6)
        g_term = g_v * g_l
        f_term = f0 + (1.0 - f0) * (np.power(1.0 - vdoth, 5.0)[..., None])

        spec = (d_term * g_term / (4.0 * ndotv * ndotl + 0.001))[..., None] * f_term
        # 限制极端微表面尖峰，防止 WebP 压缩振铃
        spec = np.minimum(spec, 3.5)
        diff = (1.0 - f_term) * (1.0 - m[..., None]) * albedo / math.pi

        radiance = (lcol * lint)[None, None, :]
        color += (diff * ao_arr[..., None] + spec * spec_ao[..., None]) * radiance * ndotl[..., None]

    return color * exposure


def aces_tonemap_to_srgb_u8(
    hdr_rgb: np.ndarray,
    alpha: np.ndarray | None = None,
    dither_amp: float = 0.0038,
) -> np.ndarray:
    """ACES Filmic 色调映射 + sRGB 伽马 + TPDF 三角抖动，返回 uint8 RGB 或 RGBA。"""
    x = np.maximum(hdr_rgb, 0.0)
    a, b, c, d, e = 2.51, 0.03, 2.43, 0.59, 0.14
    mapped = np.clip((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0)
    # 精确 sRGB 传递函数
    srgb = np.where(
        mapped <= 0.0031308,
        mapped * 12.92,
        1.055 * np.power(np.maximum(mapped, 1e-7), 1.0 / 2.4) - 0.055,
    )
    # TPDF 三角抖动消除 8-bit 渐晕色带
    h, w, _ = srgb.shape
    tpdf = (RNG.random((h, w, 1), dtype=np.float32) - RNG.random((h, w, 1), dtype=np.float32)) * dither_amp
    srgb = np.clip(srgb + tpdf, 0.0, 1.0)
    rgb_u8 = np.rint(srgb * 255.0).astype(np.uint8)
    if alpha is None:
        return rgb_u8
    a_u8 = np.rint(np.clip(alpha, 0.0, 1.0) * 255.0).astype(np.uint8)
    return np.dstack([rgb_u8, a_u8])


def linear_color(hex_str: str) -> np.ndarray:
    h = hex_str.lstrip("#")
    srgb = np.array([int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16)], dtype=np.float32) / 255.0
    return np.where(srgb <= 0.04045, srgb / 12.92, np.power((srgb + 0.055) / 1.055, 2.4)).astype(np.float32)


def compose_over_rgba(
    dst_rgb: np.ndarray,
    dst_a: np.ndarray,
    src_rgb: np.ndarray,
    src_a: np.ndarray,
) -> Tuple[np.ndarray, np.ndarray]:
    """线性空间标准 Porter-Duff Source-Over 合成。"""
    sa = clamp01(src_a)[..., None]
    da = clamp01(dst_a)[..., None]
    out_a = sa + da * (1.0 - sa)
    out_rgb = (src_rgb * sa + dst_rgb * da * (1.0 - sa)) / np.maximum(out_a, 1e-6)
    return out_rgb, out_a[..., 0]


def save_webp(rgba_or_rgb: np.ndarray, filename: str, quality: int = 92) -> Tuple[Path, int]:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    path = OUT_DIR / filename
    mode = "RGBA" if rgba_or_rgb.shape[2] == 4 else "RGB"
    img = Image.fromarray(rgba_or_rgb, mode=mode)
    img.save(path, format="WEBP", quality=quality, method=6)
    return path, path.stat().st_size


# =============================================================================
# 3. 烘焙资产 1：日光洞石摄影棚桌面 (720 x 1600)
# =============================================================================

def bake_studio_desk_bg() -> Tuple[str, np.ndarray]:
    w, h = 720, 1600
    px, py = make_grid(w, h)
    u = px / w
    v = py / h

    # 暖洞石 / 建筑灰泥多尺度肌理高度场
    macro = fbm_noise(h, w, base_cells=5, octaves=4, seed=101)
    medium = fbm_noise(h, w, base_cells=26, octaves=3, seed=202)
    fine = value_noise_2d(h, w, h // 2, w // 2, seed=303)
    # 洞石水平微矿脉与微小孔隙
    vein = np.sin((v * 18.0 + macro * 3.8 + medium * 0.9) * math.pi) * 0.5 + 0.5
    pits = smoothstep(0.76, 0.94, medium) * (1.0 - smoothstep(0.55, 0.85, fine))

    height = macro * 0.55 + medium * 0.25 + fine * 0.08 - pits * 0.22 + vein * 0.06
    nx, ny, nz = normals_from_height(height, strength=0.65)

    # 暖灰洞石基底（与浅米白相卡拉开高级明暗反差，绝不发灰发平）
    col_light = linear_color("#D8CEBE")
    col_mid = linear_color("#C5B9A6")
    col_vein = linear_color("#B5A792")
    albedo = mix(col_mid[None, None, :], col_light[None, None, :], clamp01(macro * 0.9 + 0.1)[..., None])
    albedo = mix(albedo, col_vein[None, None, :], (vein * 0.28 + pits * 0.42)[..., None])

    roughness = clamp01(0.72 + medium * 0.14 + pits * 0.12)
    ao = clamp01(1.0 - pits * 0.22)
    hdr = pbr_shade(nx, ny, nz, albedo, roughness, metallic=0.0, ao=ao, exposure=0.95)

    # 午后斜向百叶窗漫射日光 Gobo 投影（左上至右下清晰柔焦光带 + 高级暖暗部反差）
    diag = u * 0.80 + v * 0.44
    slats = (
        0.58 * np.sin((diag * 4.4 - 0.35) * math.pi)
        + 0.28 * np.sin((diag * 8.8 + 0.60) * math.pi)
        + 0.14
    )
    gobo = smoothstep(-0.32, 0.48, slats)
    sun_falloff = smoothstep(1.36, 0.06, u * 0.60 + v * 0.72)
    light_field = 0.62 + 0.54 * (gobo * 0.74 + 0.26) * (0.42 + 0.58 * sun_falloff)
    tint_sun = np.array([1.07, 1.02, 0.93], dtype=np.float32)
    tint_shade = np.array([0.88, 0.91, 0.97], dtype=np.float32)
    gobo_tint = mix(tint_shade[None, None, :], tint_sun[None, None, :], clamp01((light_field - 0.62) / 0.54)[..., None])
    hdr = hdr * light_field[..., None] * gobo_tint

    # 四角极轻微自然渐晕，聚焦桌面中央展品
    vignette = 1.0 - 0.18 * ((u - 0.5) ** 2 * 1.45 + (v - 0.48) ** 2 * 1.15)
    hdr *= clamp01(vignette)[..., None]

    rgb_u8 = aces_tonemap_to_srgb_u8(hdr, alpha=None, dither_amp=0.0045)
    return "pbr_studio_desk_bg.webp", rgb_u8


# =============================================================================
# 4. 烘焙资产 2：首页 3 款 3D 实体相卡 (900 x 1120, base + overlay 双层)
# =============================================================================

def _make_card_shadow(
    sd_card: np.ndarray,
    px: np.ndarray,
    py: np.ndarray,
    w: int,
    h: int,
    left: float,
    top: float,
    right: float,
    bottom: float,
    radius: float,
    contact_alpha: float = 0.30,
    cast_alpha: float = 0.24,
    cast_dx: float = 16.0,
    cast_dy: float = 28.0,
    cast_blur: float = 26.0,
) -> Tuple[np.ndarray, np.ndarray]:
    """物理双层摄影棚接触影 + 定向软影（仅存在于相卡外部，线性色 + alpha）。"""
    # 1. 紧贴边缘的接触影 AO
    sd_contact = sd_box_rect(px - 2.5, py - 5.5, left, top, right, bottom, radius)
    mask_contact = smoothstep(2.0, -2.0, sd_contact)
    mask_contact = gaussian_blur_f32(mask_contact, radius=5.5)

    # 2. 定向摄影棚柔和投影
    sd_cast = sd_box_rect(px - cast_dx, py - cast_dy, left, top, right, bottom, radius)
    mask_cast = smoothstep(2.0, -2.0, sd_cast)
    mask_cast = gaussian_blur_f32(mask_cast, radius=cast_blur)

    # 3. 远距广域漫射环境影
    sd_amb = sd_box_rect(px - cast_dx * 0.55, py - cast_dy * 0.72, left - 4, top - 2, right + 4, bottom + 6, radius + 6)
    mask_amb = gaussian_blur_f32(smoothstep(2.0, -2.0, sd_amb), radius=cast_blur * 1.65)

    shadow_a = clamp01(mask_contact * contact_alpha + mask_cast * cast_alpha + mask_amb * (cast_alpha * 0.42))
    # 暖调深棕炭阴影色（绝非死黑）
    shadow_col = np.broadcast_to(linear_color("#2C241C")[None, None, :], (h, w, 3)).copy()
    return shadow_col, shadow_a


def bake_carrier_polaroid() -> list[Tuple[str, np.ndarray]]:
    """
    拍立得 350gsm 厚棉相纸 (900 x 1120):
    - Card body: x=[0.08..0.92], y=[0.055..0.915], corner r=34px
    - Photo well: x=[0.135..0.865], y=[0.105..0.745], corner r=16px (宽下巴!)
    """
    w, h = 900, 1120
    px, py = make_grid(w, h)
    c_l, c_r, c_t, c_b, c_rad = w * 0.08, w * 0.92, h * 0.055, h * 0.915, 34.0
    p_l, p_r, p_t, p_b, p_rad = w * 0.135, w * 0.865, h * 0.105, h * 0.745, 16.0

    sd_card = sd_box_rect(px, py, c_l, c_t, c_r, c_b, c_rad)
    sd_well = sd_box_rect(px, py, p_l, p_t, p_r, p_b, p_rad)
    card_mask = smoothstep(1.2, -1.2, sd_card)

    # 阴影层
    sh_rgb, sh_a = _make_card_shadow(sd_card, px, py, w, h, c_l, c_t, c_r, c_b, c_rad, contact_alpha=0.28, cast_alpha=0.22, cast_dx=14.0, cast_dy=26.0, cast_blur=24.0)

    # 350gsm 厚棉相纸 3D 高度场：
    # 外缘 4.5px 切纸微倒角 + 内部压凹照片槽（depth = 3.2px） + 细腻棉纸纤维
    bevel_outer = smoothstep(0.0, -7.5, sd_card)
    bevel_outer = np.sqrt(clamp01(bevel_outer))  # 柔和切纸圆棱
    well_recess = smoothstep(5.5, -3.0, sd_well)  # 压凹内槽斜坡
    fiber_coarse = fbm_noise(h, w, base_cells=18, octaves=3, seed=401)
    fiber_fine = value_noise_2d(h, w, h // 2, w // 2, seed=402)
    # 轻微自然纸面拱起微曲度（中心略微丰润）
    cx, cy = 0.5 * (c_l + c_r), 0.5 * (c_t + c_b)
    crown = 1.0 - 0.18 * (((px - cx) / (0.5 * (c_r - c_l))) ** 2 + ((py - cy) / (0.5 * (c_b - c_t))) ** 2)

    height = bevel_outer * 6.0 - well_recess * 3.4 + crown * 1.2 + fiber_coarse * 0.24 + fiber_fine * 0.08
    nx, ny, nz = normals_from_height(height, strength=0.72)

    # 纯净暖棉纸白（严禁偏红脏色！）
    paper_hi = linear_color("#FCF9F3")
    paper_lo = linear_color("#F3ECE0")
    albedo = mix(paper_lo[None, None, :], paper_hi[None, None, :], clamp01(0.4 + fiber_coarse * 0.6)[..., None])

    # 内槽 AO（照片压凹槽边缘物理微影）
    well_edge_ao = 1.0 - 0.16 * np.exp(-((sd_well + 1.5) / 6.0) ** 2)
    well_inner_shadow = 1.0 - 0.10 * smoothstep(2.0, -2.0, sd_well) * (
        smoothstep(p_t + 26.0, p_t, py) * 0.85 + smoothstep(p_l + 20.0, p_l, px) * 0.55
    )
    ao = clamp01(well_edge_ao * well_inner_shadow)
    roughness = clamp01(0.76 + fiber_fine * 0.10)

    card_hdr = pbr_shade(nx, ny, nz, albedo, roughness, metallic=0.0, ao=ao, exposure=1.08)

    # 左上纯净切纸亮棱（物理受光边缘高光，无偏红杂色）
    edge_band = np.exp(-((sd_card + 2.2) / 2.2) ** 2)
    top_left_fac = clamp01((-nx * 0.7 - ny * 0.7) * 1.1)
    card_hdr += (edge_band * top_left_fac * 0.28)[..., None] * np.array([1.0, 1.0, 0.99], dtype=np.float32)

    out_rgb, out_a = compose_over_rgba(sh_rgb, sh_a, card_hdr, card_mask)
    base_rgba = aces_tonemap_to_srgb_u8(out_rgb, out_a)

    # Overlay 层：极克制的相纸微乳剂斜向柔光反光 + 照片内槽左上轻压内影
    well_mask = smoothstep(1.0, -1.0, sd_well)
    u = (px - p_l) / (p_r - p_l)
    v = (py - p_t) / (p_b - p_t)
    # 柔光箱在相纸微光泽乳剂上的广角柔和斜反光
    sheen_diag = np.exp(-((u * 0.82 + v * 0.56 - 0.44) / 0.24) ** 2) * smoothstep(1.05, 0.0, v)
    sheen_a = clamp01(sheen_diag * 0.085) * well_mask
    sheen_rgb = np.broadcast_to(linear_color("#FFFDF8")[None, None, :], (h, w, 3)).copy()

    # 照片上边缘与左边缘极柔和物理压槽投影（叠加在真实照片之上，让照片真正嵌在纸槽里）
    top_in = smoothstep(p_t + 16.0, p_t, py) * 0.22
    left_in = smoothstep(p_l + 12.0, p_l, px) * 0.14
    bot_in = smoothstep(p_b - 6.0, p_b, py) * 0.06
    in_shadow_a = clamp01(top_in + left_in + bot_in) * well_mask
    in_shadow_rgb = np.broadcast_to(linear_color("#231D16")[None, None, :], (h, w, 3)).copy()

    ov_rgb, ov_a = compose_over_rgba(in_shadow_rgb, in_shadow_a, sheen_rgb, sheen_a)
    overlay_rgba = aces_tonemap_to_srgb_u8(ov_rgb, ov_a)

    return [
        ("pbr_carrier_polaroid_base.webp", base_rgba),
        ("pbr_carrier_polaroid_overlay.webp", overlay_rgba),
    ]


def bake_carrier_acrylic() -> list[Tuple[str, np.ndarray]]:
    """
    12mm 光学 PMMA 亚克力磁吸块 (900 x 1120):
    - Card body: x=[0.08..0.92], y=[0.055..0.915], corner r=34px
    - Photo well: x=[0.145..0.855], y=[0.115..0.855], corner r=16px
    - Overlay 含 12mm 厚光学玻璃双层折射侧壁 + 柔光窗影 + 4 颗车削拉丝圆柱钕磁铁！
    """
    w, h = 900, 1120
    px, py = make_grid(w, h)
    c_l, c_r, c_t, c_b, c_rad = w * 0.08, w * 0.92, h * 0.055, h * 0.915, 34.0
    p_l, p_r, p_t, p_b, p_rad = w * 0.145, w * 0.855, h * 0.115, h * 0.855, 16.0

    sd_card = sd_box_rect(px, py, c_l, c_t, c_r, c_b, c_rad)
    sd_well = sd_box_rect(px, py, p_l, p_t, p_r, p_b, p_rad)
    card_mask = smoothstep(1.2, -1.2, sd_card)

    # 1. Base 层：透光暖色焦散投影（中心微亮透光 + 玻璃边缘暗吸收影）+ 12mm 厚度底托 + 白边棉纸衬底
    sd_cast = sd_box_rect(px - 18.0, py - 30.0, c_l, c_t, c_r, c_b, c_rad)
    outer_ring = smoothstep(6.0, -4.0, sd_cast) - smoothstep(-14.0, -34.0, sd_cast) * 0.52
    cast_mask = gaussian_blur_f32(clamp01(outer_ring), radius=20.0)
    contact_edge = gaussian_blur_f32(
        smoothstep(3.0, -3.0, sd_box_rect(px - 3.0, py - 6.0, c_l, c_t, c_r, c_b, c_rad)),
        radius=6.0,
    )
    sh_a = clamp01(cast_mask * 0.28 + contact_edge * 0.22)
    sh_rgb = np.broadcast_to(linear_color("#2A3038")[None, None, :], (h, w, 3)).copy()

    # 透光暖白焦散微光（落在右下阴影内部）
    sd_caustic = sd_box_rect(px - 22.0, py - 34.0, c_l + 32, c_t + 32, c_r - 32, c_b - 32, c_rad)
    caustic_m = gaussian_blur_f32(smoothstep(4.0, -18.0, sd_caustic), radius=24.0) * (1.0 - card_mask)
    caustic_rgb = np.broadcast_to(linear_color("#FFF7E6")[None, None, :], (h, w, 3)).copy()
    sh_rgb, sh_a = compose_over_rgba(sh_rgb, sh_a, caustic_rgb, caustic_m * 0.22)

    # 亚克力透明底托（边缘略带微冰青光学折射厚度 + 内部悬浮棉白衬纸）
    pmma_base_col = linear_color("#ECF2F7")
    pmma_edge_col = linear_color("#C9D8E6")
    edge_depth = smoothstep(-26.0, 0.0, sd_card)
    base_col = mix(pmma_base_col[None, None, :], pmma_edge_col[None, None, :], edge_depth[..., None] * 0.65)
    # 亚克力底托半透明感（边缘更通透，中间垫着棉纸衬底）
    mat_sd = sd_box_rect(px, py, p_l - 14.0, p_t - 14.0, p_r + 14.0, p_b + 14.0, p_rad + 6.0)
    mat_mask = smoothstep(1.2, -1.2, mat_sd)
    mat_paper_col = linear_color("#FAF8F4")
    # 衬纸微影
    mat_sh = gaussian_blur_f32(smoothstep(1.0, -2.0, sd_box_rect(px - 3.0, py - 5.0, p_l - 14.0, p_t - 14.0, p_r + 14.0, p_b + 14.0, p_rad + 6.0)), radius=6.0)
    base_col = base_col * (1.0 - mat_sh[..., None] * 0.14)
    base_col = mix(base_col, mat_paper_col[None, None, :], mat_mask[..., None])
    base_alpha_card = mix(0.68, 0.98, mat_mask) * card_mask

    # 12mm 厚光学玻璃右下实体折射底壁
    thickness_sd = sd_box_rect(px - 5.0, py - 6.0, c_l, c_t, c_r, c_b, c_rad)
    thick_wall = smoothstep(1.0, -1.0, thickness_sd) * (1.0 - card_mask)
    thick_col = np.broadcast_to(linear_color("#D5E1EC")[None, None, :], (h, w, 3)).copy()

    out_rgb, out_a = compose_over_rgba(sh_rgb, sh_a, thick_col, thick_wall * 0.85)
    out_rgb, out_a = compose_over_rgba(out_rgb, out_a, base_col, base_alpha_card)
    base_rgba = aces_tonemap_to_srgb_u8(out_rgb, out_a)

    # 2. Overlay 层：12mm 厚光学玻璃双层折射侧壁 + 玻璃表面斜向柔光窗影 + 4 颗车削拉丝圆柱钕磁铁
    ov_rgb = np.zeros((h, w, 3), dtype=np.float32)
    ov_a = np.zeros((h, w), dtype=np.float32)

    # 2a. 外圈 12mm 光学玻璃双层 Fresnel 折射倒角壁
    outer_bevel = np.exp(-((sd_card + 4.0) / 4.2) ** 2) * card_mask
    inner_refract = np.exp(-((sd_card + 16.0) / 3.8) ** 2) * card_mask
    # 左上亮棱 + 右下冰白内全反射
    u = (px - c_l) / (c_r - c_l)
    v = (py - c_t) / (c_b - c_t)
    tl_bias = smoothstep(1.15, -0.15, u + v)
    br_bias = smoothstep(0.85, 1.95, u + v)
    rim_a = clamp01(outer_bevel * (0.28 + 0.52 * tl_bias) + inner_refract * (0.14 + 0.24 * br_bias))
    rim_col = mix(linear_color("#DCEAF8")[None, None, :], linear_color("#FFFFFF")[None, None, :], tl_bias[..., None])
    ov_rgb, ov_a = compose_over_rgba(ov_rgb, ov_a, rim_col, rim_a)

    # 2b. 亚克力正面广角柔光窗影（克制通透，不遮挡照片清晰度）
    glass_diag1 = np.exp(-((u * 0.78 + v * 0.52 - 0.36) / 0.16) ** 2) * smoothstep(0.92, 0.02, v)
    glass_diag2 = np.exp(-((u * 0.78 + v * 0.52 - 0.62) / 0.055) ** 2) * smoothstep(0.80, 0.05, v)
    glass_a = clamp01((glass_diag1 * 0.11 + glass_diag2 * 0.065) * card_mask)
    glass_col = np.broadcast_to(linear_color("#F7FBFF")[None, None, :], (h, w, 3)).copy()
    ov_rgb, ov_a = compose_over_rgba(ov_rgb, ov_a, glass_col, glass_a)

    # 2c. 4 颗车削拉丝圆柱钕磁铁（真实压在照片四角之上，带沉孔 AO 与锥面各向异性金属反光！）
    mag_r = 21.0
    mag_positions = [
        (c_l + 44.0, c_t + 44.0),
        (c_r - 44.0, c_t + 44.0),
        (c_l + 44.0, c_b - 44.0),
        (c_r - 44.0, c_b - 44.0),
    ]
    for mx, my in mag_positions:
        dx = px - mx
        dy = py - my
        dist = np.hypot(dx, dy)
        # 沉孔暗影 + 磁铁向右下投射的微影
        sh_dist = np.hypot(px - (mx + 3.5), py - (my + 5.0))
        mag_sh = smoothstep(mag_r + 8.0, mag_r - 2.0, sh_dist) * 0.38
        bore_ao = np.exp(-((dist - mag_r - 1.2) / 2.6) ** 2) * 0.42
        ov_rgb, ov_a = compose_over_rgba(
            ov_rgb, ov_a,
            np.broadcast_to(linear_color("#1B2028")[None, None, :], (h, w, 3)),
            clamp01(mag_sh + bore_ao),
        )

        # 圆柱钕磁铁 3D 高度场（外倒角 + 微凹车削中心 + 精细同心车纹）
        mag_mask = smoothstep(mag_r + 1.0, mag_r - 1.0, dist)
        r_norm = clamp01(dist / mag_r)
        chamfer = smoothstep(1.0, 0.80, r_norm)
        concentric = np.sin(dist * 1.9) * 0.06
        mag_h = chamfer * 4.5 + (1.0 - r_norm * r_norm) * 0.6 + concentric
        mnx, mny, mnz = normals_from_height(mag_h, strength=1.15)
        # 同心切线用于各向异性车削拉丝高光
        inv_d = 1.0 / np.maximum(dist, 1e-4)
        tx, ty = -dy * inv_d, dx * inv_d
        chrome_albedo = np.broadcast_to(linear_color("#CFD5DC")[None, None, :], (h, w, 3)).copy()
        mag_hdr = pbr_shade(
            mnx, mny, mnz,
            albedo=chrome_albedo,
            roughness=0.22 + 0.08 * r_norm,
            metallic=0.95,
            ao=clamp01(0.86 + 0.14 * chamfer),
            aniso_tangent=(tx, ty),
            aniso_strength=0.65,
            exposure=1.05,
        )
        ov_rgb, ov_a = compose_over_rgba(ov_rgb, ov_a, mag_hdr, mag_mask)

    overlay_rgba = aces_tonemap_to_srgb_u8(ov_rgb, ov_a)
    return [
        ("pbr_carrier_acrylic_base.webp", base_rgba),
        ("pbr_carrier_acrylic_overlay.webp", overlay_rgba),
    ]


def bake_carrier_ceramic() -> list[Tuple[str, np.ndarray]]:
    """
    釉面陶瓷雕塑画框 (900 x 1120):
    - Card body: x=[0.08..0.92], y=[0.055..0.915], corner r=46px
    - Photo well: x=[0.165..0.835], y=[0.135..0.835], corner r=18px
    - 3D 饱满弧面倒角暖白釉面陶瓷 + Studio HDRI 柔光箱高光反射带 + 深凹卡纸内窗
    """
    w, h = 900, 1120
    px, py = make_grid(w, h)
    c_l, c_r, c_t, c_b, c_rad = w * 0.08, w * 0.92, h * 0.055, h * 0.915, 46.0
    p_l, p_r, p_t, p_b, p_rad = w * 0.165, w * 0.835, h * 0.135, h * 0.835, 18.0

    sd_card = sd_box_rect(px, py, c_l, c_t, c_r, c_b, c_rad)
    sd_well = sd_box_rect(px, py, p_l, p_t, p_r, p_b, p_rad)
    card_mask = smoothstep(1.2, -1.2, sd_card)

    sh_rgb, sh_a = _make_card_shadow(sd_card, px, py, w, h, c_l, c_t, c_r, c_b, c_rad, contact_alpha=0.34, cast_alpha=0.25, cast_dx=16.0, cast_dy=28.0, cast_blur=26.0)

    # 饱满枕形 3D 弧面陶瓷高度场（外缘圆润枕形拱起，内缘平滑深凹下沉至照片窗）
    outer_profile = np.sin(clamp01(-sd_card / 44.0) * (math.pi * 0.5))
    inner_profile = smoothstep(-2.0, 26.0, sd_well)
    # 陶瓷微手工釉面波纹（极轻微，增加真实手作陶瓷光泽变化）
    glaze_wave = fbm_noise(h, w, base_cells=10, octaves=3, seed=505)
    height = outer_profile * 22.0 * (0.28 + 0.72 * inner_profile) + glaze_wave * 0.45
    nx, ny, nz = normals_from_height(height, strength=0.95)

    # 暖奶白釉面陶瓷基色（微暖瓷釉）
    glaze_hi = linear_color("#FAF5EB")
    glaze_lo = linear_color("#EFE6D6")
    albedo = mix(glaze_lo[None, None, :], glaze_hi[None, None, :], clamp01(0.35 + glaze_wave * 0.65)[..., None])

    # 深凹卡纸内窗 AO
    well_ao = 1.0 - 0.28 * np.exp(-((sd_well + 3.0) / 9.5) ** 2)
    outer_rim_ao = 0.88 + 0.12 * smoothstep(0.0, -18.0, sd_card)
    ao = clamp01(well_ao * outer_rim_ao)

    # 陶瓷清漆高光泽低粗糙度 (roughness ~ 0.16)
    roughness = clamp01(0.15 + glaze_wave * 0.05)
    ceramic_hdr = pbr_shade(nx, ny, nz, albedo, roughness, metallic=0.0, ao=ao, exposure=1.02)

    out_rgb, out_a = compose_over_rgba(sh_rgb, sh_a, ceramic_hdr, card_mask)
    base_rgba = aces_tonemap_to_srgb_u8(out_rgb, out_a)

    # Overlay：釉面微高光反光层 + 深凹陶瓷内壁投射至照片边缘的柔和阴影
    well_mask = smoothstep(1.0, -1.0, sd_well)
    u = (px - p_l) / (p_r - p_l)
    v = (py - p_t) / (p_b - p_t)
    top_in = smoothstep(p_t + 22.0, p_t, py) * 0.28
    left_in = smoothstep(p_l + 16.0, p_l, px) * 0.18
    in_sh_a = clamp01(top_in + left_in) * well_mask
    in_sh_rgb = np.broadcast_to(linear_color("#241D15")[None, None, :], (h, w, 3)).copy()

    # 极淡柔和陶瓷玻璃微反光
    glaze_sheen = np.exp(-((u * 0.80 + v * 0.50 - 0.42) / 0.22) ** 2) * smoothstep(0.95, 0.0, v) * 0.07 * well_mask
    glaze_col = np.broadcast_to(linear_color("#FFFDF9")[None, None, :], (h, w, 3)).copy()
    ov_rgb, ov_a = compose_over_rgba(in_sh_rgb, in_sh_a, glaze_col, glaze_sheen)
    overlay_rgba = aces_tonemap_to_srgb_u8(ov_rgb, ov_a)

    return [
        ("pbr_carrier_ceramic_base.webp", base_rgba),
        ("pbr_carrier_ceramic_overlay.webp", overlay_rgba),
    ]


# =============================================================================
# 5. 烘焙资产 3：首页 4x4 实体精装活页插袋相册 (四层分离资产)
# =============================================================================

def bake_album_assets() -> list[Tuple[str, np.ndarray]]:
    """
    四层分离资产，支持真实 3D 翻页：
    1. pbr_album_hardcover_base.webp (900 x 1400): 暖燕麦色 MUJI 编织亚麻精装硬壳封面 + 右侧 3 层微错位叠页厚度
    2. pbr_album_page_sheet.webp (840 x 1320): 重磅米白档案级相册内页 + 16 格 4x4 3:4 实体插袋压槽 + 超声波热压焊缝线
    3. pbr_album_pp_sheen_overlay.webp (840 x 1320): 透明 PP 护膜广角窗影反光
    4. pbr_album_chrome_rings.webp (240 x 1320): 左侧 3 组 3D 镜面镀铬双环活页铁丝 + 穿孔暗影 + 金属接触影
    """
    results = []

    # --- 1. pbr_album_hardcover_base.webp (900 x 1400) ---
    w, h = 900, 1400
    px, py = make_grid(w, h)
    b_l, b_r, b_t, b_b, b_rad = w * 0.055, w * 0.915, h * 0.030, h * 0.945, 26.0
    sd_cover = sd_box_rect(px, py, b_l, b_t, b_r, b_b, b_rad)
    cover_mask = smoothstep(1.2, -1.2, sd_cover)

    sh_rgb, sh_a = _make_card_shadow(sd_cover, px, py, w, h, b_l, b_t, b_r + 14.0, b_b, b_rad, contact_alpha=0.38, cast_alpha=0.28, cast_dx=18.0, cast_dy=30.0, cast_blur=28.0)

    # MUJI 编织亚麻经纬高度场
    warp = np.sin(px * 0.85 + fbm_noise(h, w, 24, 2, 601) * 1.4)
    weft = np.sin(py * 0.85 + fbm_noise(h, w, 24, 2, 602) * 1.4)
    weave = (warp * 0.5 + 0.5) * 0.55 + (weft * 0.5 + 0.5) * 0.45
    slub = fbm_noise(h, w, base_cells=14, octaves=3, seed=603)
    bevel = np.sqrt(clamp01(smoothstep(0.0, -14.0, sd_cover)))
    # 左侧书脊压槽（x ~ b_l + 68）
    spine_groove = np.exp(-((px - (b_l + 68.0)) / 9.0) ** 2)
    height = bevel * 10.0 - spine_groove * 2.2 + weave * 0.42 + slub * 0.30
    nx, ny, nz = normals_from_height(height, strength=0.95)

    # 暖燕麦色亚麻织物基底
    oat_hi = linear_color("#CFC2AD")
    oat_lo = linear_color("#B7A78E")
    albedo = mix(oat_lo[None, None, :], oat_hi[None, None, :], clamp01(weave * 0.5 + slub * 0.5)[..., None])
    ao = clamp01((1.0 - spine_groove * 0.24) * (0.90 + 0.10 * bevel))
    cover_hdr = pbr_shade(nx, ny, nz, albedo, roughness=0.86, metallic=0.0, ao=ao, exposure=1.02)

    out_rgb, out_a = compose_over_rgba(sh_rgb, sh_a, cover_hdr, cover_mask)

    # 右侧 3 层微错位叠页厚度（露出于硬壳右缘内侧）
    for idx, (dx_off, tint_hex) in enumerate([(14.0, "#DED6C7"), (9.0, "#EAE3D6"), (4.0, "#F5EFE4")]):
        sd_pg = sd_box_rect(px, py, b_l + 24.0, b_t + 16.0 + idx * 1.5, b_r + dx_off - 4.0, b_b - 16.0 - idx * 1.5, 16.0)
        pg_m = smoothstep(1.0, -1.0, sd_pg)
        # 仅在硬壳右边缘露出条带并附带微影
        pg_strip = pg_m * smoothstep(b_r - 22.0, b_r - 12.0, px)
        pg_col = np.broadcast_to(linear_color(tint_hex)[None, None, :], (h, w, 3)).copy()
        # 纸页边缘微阴影
        edge_sh = 1.0 - 0.18 * smoothstep(-4.0, 0.5, sd_pg)
        out_rgb, out_a = compose_over_rgba(out_rgb, out_a, pg_col * edge_sh[..., None], pg_strip)

    results.append(("pbr_album_hardcover_base.webp", aces_tonemap_to_srgb_u8(out_rgb, out_a)))

    # --- 2. pbr_album_page_sheet.webp (840 x 1320) ---
    pw, ph = 840, 1320
    px, py = make_grid(pw, ph)
    sd_page = sd_box_rect(px, py, 6.0, 8.0, pw - 8.0, ph - 8.0, 18.0)
    page_mask = smoothstep(1.0, -1.0, sd_page)

    # 档案级棉麻纸页基色 + 左侧书脊弧面自然落影
    fiber = fbm_noise(ph, pw, base_cells=20, octaves=3, seed=610)
    spine_curve = 1.0 - np.exp(-((np.maximum(px - 6.0, 0.0)) / 56.0) ** 1.6)
    page_h = spine_curve * 4.0 + fiber * 0.18

    # 16 格 4x4 实体插袋（精准 UV 布局，与 Kotlin PbrAssetLayoutSpec 100% 同步！）
    # 网格区域：x=[0.135..0.945], y=[0.055..0.945]
    gx0, gx1 = pw * 0.135, pw * 0.945
    gy0, gy1 = ph * 0.055, ph * 0.945
    gap_x = pw * 0.020
    gap_y = ph * 0.018
    cell_w = (gx1 - gx0 - gap_x * 3.0) / 4.0
    cell_h = (gy1 - gy0 - gap_y * 3.0) / 4.0

    pocket_recess = np.zeros((ph, pw), dtype=np.float32)
    weld_lines = np.zeros((ph, pw), dtype=np.float32)
    top_lip_hl = np.zeros((ph, pw), dtype=np.float32)
    for r in range(4):
        for c in range(4):
            cx0 = gx0 + c * (cell_w + gap_x)
            cy0 = gy0 + r * (cell_h + gap_y)
            cx1 = cx0 + cell_w
            cy1 = cy0 + cell_h
            sd_slot = sd_box_rect(px, py, cx0, cy0, cx1, cy1, 10.0)
            pocket_recess = np.maximum(pocket_recess, smoothstep(3.0, -3.5, sd_slot))
            # 极细腻超声波热压焊缝线（左、右、底三边微压痕）
            weld = np.exp(-((sd_slot - 2.2) / 1.5) ** 2) * smoothstep(cy0 + 8.0, cy0 + 18.0, py)
            weld_lines = np.maximum(weld_lines, weld)
            # 顶部插袋开口极克制微高光唇线
            lip = np.exp(-((py - (cy0 + 1.5)) / 1.4) ** 2) * smoothstep(cx0 + 6.0, cx0 + 16.0, px) * smoothstep(cx1 - 6.0, cx1 - 16.0, px)
            top_lip_hl = np.maximum(top_lip_hl, lip)

    page_h = page_h - pocket_recess * 2.8 - weld_lines * 0.72
    nx, ny, nz = normals_from_height(page_h, strength=0.95)

    p_hi = linear_color("#FAF6EE")
    p_lo = linear_color("#EDE5D7")
    slot_bg = linear_color("#E2D8C7")
    albedo = mix(p_lo[None, None, :], p_hi[None, None, :], clamp01(0.35 + fiber * 0.65)[..., None])
    albedo = mix(albedo, slot_bg[None, None, :], (pocket_recess * 0.74)[..., None])

    # 左侧书脊弧面落影 + 焊缝压槽微 AO
    spine_ao = 0.72 + 0.28 * smoothstep(8.0, 96.0, px)
    ao = clamp01(spine_ao * (1.0 - weld_lines * 0.22) * (1.0 - pocket_recess * 0.08))
    page_hdr = pbr_shade(nx, ny, nz, albedo, roughness=0.76, metallic=0.0, ao=ao, exposure=1.05)

    # 顶部开口柔白微高光
    page_hdr += (top_lip_hl * 0.22)[..., None] * np.array([1.0, 0.99, 0.97], dtype=np.float32)

    # 左侧 3 组双环穿孔（对应 chrome rings y = 0.19, 0.50, 0.81，每组上下双孔）
    hole_x = pw * 0.058
    hole_r = 12.5
    hole_cut = np.ones((ph, pw), dtype=np.float32)
    for hy_frac in (0.19, 0.50, 0.81):
        for dy_pair in (-22.0, 22.0):
            hy = ph * hy_frac + dy_pair
            d_h = np.hypot(px - hole_x, py - hy)
            # 穿孔边缘纸壁微暗影
            rim_ao = 1.0 - 0.30 * np.exp(-((d_h - hole_r - 2.0) / 3.0) ** 2)
            page_hdr *= rim_ao[..., None]
            hole_cut = np.minimum(hole_cut, smoothstep(hole_r - 1.0, hole_r + 1.0, d_h))

    results.append(("pbr_album_page_sheet.webp", aces_tonemap_to_srgb_u8(page_hdr, page_mask * hole_cut)))

    # --- 3. pbr_album_pp_sheen_overlay.webp (840 x 1320) ---
    u = px / pw
    v = py / ph
    # 广角摄影棚柔光窗影（自然柔和，绝无硬边假白斜条）
    soft_window = np.exp(-((u * 0.82 + v * 0.42 - 0.50) / 0.24) ** 2) * smoothstep(0.96, 0.04, v)
    secondary_glint = np.exp(-((u * 0.82 + v * 0.42 - 0.74) / 0.08) ** 2) * smoothstep(0.86, 0.10, v)
    subtle_wave = 0.86 + 0.14 * np.sin((u * 5.0 - v * 3.0) * math.pi)
    pp_a = clamp01((soft_window * 0.145 * subtle_wave + secondary_glint * 0.08 + top_lip_hl * 0.18) * page_mask * smoothstep(0.10, 0.15, u))
    pp_rgb = np.broadcast_to(linear_color("#FAFCFF")[None, None, :], (ph, pw, 3)).copy()
    results.append(("pbr_album_pp_sheen_overlay.webp", aces_tonemap_to_srgb_u8(pp_rgb, pp_a)))

    # --- 4. pbr_album_chrome_rings.webp (240 x 1320) ---
    rw, rh = 240, 1320
    rpx, rpy = make_grid(rw, rh)
    ring_rgb = np.zeros((rh, rw, 3), dtype=np.float32)
    ring_a = np.zeros((rh, rw), dtype=np.float32)

    # 3 组 3D 镜面镀铬双环活页铁丝（y = 0.19, 0.50, 0.81，每组上下两根弯管）
    x_start = 8.0
    x_end = 158.0
    tube_r = 12.2
    for hy_frac in (0.19, 0.50, 0.81):
        for dy_pair in (-22.0, 22.0):
            cy = rh * hy_frac + dy_pair
            # 1. 穿孔内暗影 + 铁丝投射到纸页上的柔和金属接触影
            d_sh = sd_segment(rpx, rpy, x_start + 8.0, cy + 10.0, x_end + 4.0, cy + 14.0)
            sh_m = gaussian_blur_f32(smoothstep(tube_r + 3.5, tube_r - 2.0, d_sh), radius=8.5)
            ring_rgb, ring_a = compose_over_rgba(
                ring_rgb, ring_a,
                np.broadcast_to(linear_color("#201B16")[None, None, :], (rh, rw, 3)),
                sh_m * 0.44,
            )

            # 2. 3D 圆柱弯管高度场（横截面半圆柱 + 两端自然弯入穿孔）
            d_seg = sd_segment(rpx, rpy, x_start, cy, x_end, cy)
            tube_mask = smoothstep(tube_r + 1.0, tube_r - 1.0, d_seg)
            ny_c = np.clip((rpy - cy) / tube_r, -0.98, 0.98)
            t_x = clamp01((rpx - x_start) / (x_end - x_start))
            nx_c = (t_x - 0.5) * 0.65
            nz_c = np.sqrt(np.maximum(1.0 - nx_c * nx_c - ny_c * ny_c, 0.04))
            nx_c, ny_c, nz_c = normalize3(nx_c, ny_c, nz_c)

            chrome_col = np.broadcast_to(linear_color("#E8ECF2")[None, None, :], (rh, rw, 3)).copy()
            end_ao = 0.52 + 0.48 * smoothstep(1.0, 0.76, t_x) * smoothstep(0.0, 0.16, t_x)
            tube_hdr = pbr_shade(nx_c, ny_c, nz_c, chrome_col, roughness=0.075, metallic=0.98, ao=end_ao, exposure=1.12)
            # 沿金属管上缘增加清晰摄影棚条形灯高光线
            spec_line = np.exp(-((ny_c + 0.42) / 0.14) ** 2) * (0.55 * end_ao)
            tube_hdr += spec_line[..., None]
            ring_rgb, ring_a = compose_over_rgba(ring_rgb, ring_a, tube_hdr, tube_mask)

    results.append(("pbr_album_chrome_rings.webp", aces_tonemap_to_srgb_u8(ring_rgb, ring_a)))
    return results


# =============================================================================
# 6. 烘焙资产 4：详情页背面棉麻明信片 + Teenage Engineering TP-7 留声机
# =============================================================================

def bake_postcard_linen_back() -> Tuple[str, np.ndarray]:
    """pbr_postcard_linen_back.webp (900 x 1260): 400gsm 厚重棉麻手工明信片背面。"""
    w, h = 900, 1260
    px, py = make_grid(w, h)
    c_l, c_r, c_t, c_b, c_rad = w * 0.04, w * 0.96, h * 0.025, h * 0.965, 32.0
    sd_card = sd_box_rect(px, py, c_l, c_t, c_r, c_b, c_rad)
    card_mask = smoothstep(1.2, -1.2, sd_card)

    sh_rgb, sh_a = _make_card_shadow(sd_card, px, py, w, h, c_l, c_t, c_r, c_b, c_rad, contact_alpha=0.28, cast_alpha=0.20, cast_dx=10.0, cast_dy=18.0, cast_blur=20.0)

    # 400gsm 棉麻手工纸纤维高度场
    macro = fbm_noise(h, w, base_cells=14, octaves=4, seed=701)
    fine = value_noise_2d(h, w, h // 2, w // 2, seed=702)
    linen_h = np.sin(px * 0.65 + macro * 1.5) * 0.08 + np.sin(py * 0.65 + macro * 1.5) * 0.08
    bevel = np.sqrt(clamp01(smoothstep(0.0, -7.5, sd_card)))

    # 右上角压凹邮票角框 (极克制无墨盲压印)
    st_l, st_r, st_t, st_b = w * 0.77, w * 0.905, h * 0.095, h * 0.215
    sd_stamp = sd_box_rect(px, py, st_l, st_t, st_r, st_b, 8.0)
    stamp_groove = np.exp(-((sd_stamp) / 1.8) ** 2)

    # 上半部微凹手写信线槽 (6 条极细腻无墨凹槽)
    line_grooves = np.zeros((h, w), dtype=np.float32)
    lx0, lx1 = w * 0.095, w * 0.905
    x_in_line = smoothstep(lx0 - 2.0, lx0 + 4.0, px) * smoothstep(lx1 + 2.0, lx1 - 4.0, px)
    for i in range(6):
        ly = h * (0.195 + i * 0.056)
        # 前两行避让右上邮票框
        row_x1 = w * 0.73 if i < 2 else lx1
        x_row = smoothstep(lx0 - 2.0, lx0 + 4.0, px) * smoothstep(row_x1 + 2.0, row_x1 - 4.0, px)
        line_grooves = np.maximum(line_grooves, np.exp(-((py - ly) / 1.35) ** 2) * x_row)

    height = bevel * 6.5 + macro * 0.30 + fine * 0.12 + linen_h - stamp_groove * 0.95 - line_grooves * 0.72
    nx, ny, nz = normals_from_height(height, strength=0.88)

    p_hi = linear_color("#FAF5EB")
    p_lo = linear_color("#ECE3D3")
    albedo = mix(p_lo[None, None, :], p_hi[None, None, :], clamp01(0.35 + macro * 0.65)[..., None])
    ao = clamp01(1.0 - stamp_groove * 0.14 - line_grooves * 0.12)
    hdr = pbr_shade(nx, ny, nz, albedo, roughness=0.80, metallic=0.0, ao=ao, exposure=1.06)

    # 左上切纸亮棱
    edge_band = np.exp(-((sd_card + 2.0) / 2.2) ** 2)
    tl_fac = clamp01((-nx * 0.7 - ny * 0.7) * 1.1)
    hdr += (edge_band * tl_fac * 0.24)[..., None]

    out_rgb, out_a = compose_over_rgba(sh_rgb, sh_a, hdr, card_mask)
    return "pbr_postcard_linen_back.webp", aces_tonemap_to_srgb_u8(out_rgb, out_a)


def bake_tp7_assets() -> list[Tuple[str, np.ndarray]]:
    """
    Teenage Engineering TP-7 级铝制微型留声机全套分离资产（严禁卡通黑描边！）：
    - pbr_tp7_chassis.webp (960 x 440): 中灰银喷砂阳极氧化铝机身 + 2px 精密转盘缝 + 齐平蓝宝石 OLED 窗 + 橙色微标 + 键槽
    - pbr_tp7_platter.webp (360 x 360): 3D 同心车削拉丝铝转盘 + 对角蚀刻刻度线 + 镜面暗铬圆毂 + 3 颗微螺钉
    - pbr_tp7_key_{rec,play,stop}_{up,down}.webp (220 x 140)
    """
    results = []

    # --- 1. pbr_tp7_chassis.webp (960 x 440) ---
    w, h = 960, 440
    px, py = make_grid(w, h)
    c_l, c_r, c_t, c_b, c_rad = 18.0, w - 18.0, 14.0, h - 22.0, 28.0
    sd_body = sd_box_rect(px, py, c_l, c_t, c_r, c_b, c_rad)
    body_mask = smoothstep(1.2, -1.2, sd_body)

    # 精密嵌入棉纸的微阴影（柔和，无黑描边）
    sh_rgb, sh_a = _make_card_shadow(sd_body, px, py, w, h, c_l, c_t, c_r, c_b, c_rad, contact_alpha=0.34, cast_alpha=0.20, cast_dx=4.0, cast_dy=10.0, cast_blur=10.0)

    # CNC 极细倒角 + 微米级喷砂肌理 + 转盘精密沉孔缝 + 右下 3 键精密槽
    bevel = np.sqrt(clamp01(smoothstep(0.0, -9.0, sd_body)))
    bead_blast = value_noise_2d(h, w, h, w, seed=801) * 0.65 + value_noise_2d(h, w, h // 2, w // 2, seed=802) * 0.35

    # 转盘精密沉孔 (cx = 0.245*w = 235.2, cy = 0.49*h = 215.6, r = 166px)
    pl_cx, pl_cy, pl_r = w * 0.245, h * 0.49, 168.0
    d_pl = np.hypot(px - pl_cx, py - pl_cy)
    pl_well = smoothstep(pl_r + 3.0, pl_r - 2.0, d_pl)
    pl_seam = np.exp(-((d_pl - pl_r) / 2.2) ** 2)

    # 3 个精密键槽 (x=[0.475..0.935], y=[0.60..0.88])
    kw_x0, kw_x1 = w * 0.475, w * 0.935
    kw_y0, kw_y1 = h * 0.60, h * 0.88
    key_gap = 12.0
    key_w = (kw_x1 - kw_x0 - key_gap * 2.0) / 3.0
    key_well_mask = np.zeros((h, w), dtype=np.float32)
    for k in range(3):
        kx0 = kw_x0 + k * (key_w + key_gap)
        kx1 = kx0 + key_w
        sd_kw = sd_box_rect(px, py, kx0, kw_y0, kx1, kw_y1, 14.0)
        key_well_mask = np.maximum(key_well_mask, smoothstep(2.0, -2.0, sd_kw))

    height = bevel * 7.5 - pl_well * 5.0 - key_well_mask * 3.8 + bead_blast * 0.14
    nx, ny, nz = normals_from_height(height, strength=0.88)

    # TP-7 标志性中灰银喷砂阳极氧化铝 (#D0D3D7)
    alu_hi = linear_color("#D9DCE0")
    alu_lo = linear_color("#C5C9CE")
    albedo = mix(alu_lo[None, None, :], alu_hi[None, None, :], bead_blast[..., None])
    # 沉孔内部为精密深灰阳极铝底槽
    well_col = linear_color("#2C2F34")
    albedo = mix(albedo, well_col[None, None, :], clamp01(pl_well * 0.92 + key_well_mask * 0.88)[..., None])

    ao = clamp01(1.0 - pl_seam * 0.55 - key_well_mask * 0.35)
    roughness = clamp01(0.30 + bead_blast * 0.08 + pl_well * 0.25)
    metallic = mix(0.84, 0.45, clamp01(pl_well + key_well_mask))
    chassis_hdr = pbr_shade(nx, ny, nz, albedo, roughness=roughness, metallic=metallic, ao=ao, exposure=1.02)

    # CNC 极细倒角亮棱
    cnc_rim = np.exp(-((sd_body + 2.5) / 2.2) ** 2) * clamp01((-nx * 0.7 - ny * 0.7) * 1.2)
    chassis_hdr += (cnc_rim * 0.45)[..., None]

    # 右侧齐平纯黑蓝宝石玻璃 OLED 窗 (x=[0.475..0.935], y=[0.14..0.52], r=14px)
    ol_l, ol_r, ol_t, ol_b = w * 0.475, w * 0.935, h * 0.14, h * 0.52
    sd_oled = sd_box_rect(px, py, ol_l, ol_t, ol_r, ol_b, 14.0)
    oled_mask = smoothstep(1.0, -1.0, sd_oled)
    oled_rim_ao = 1.0 - 0.32 * np.exp(-((sd_oled - 1.2) / 2.0) ** 2)
    chassis_hdr *= oled_rim_ao[..., None]

    # 蓝宝石黑玻璃 + 极精致斜向光学反光
    u_ol = (px - ol_l) / (ol_r - ol_l)
    v_ol = (py - ol_t) / (ol_b - ol_t)
    oled_col = np.broadcast_to(linear_color("#0B0C0E")[None, None, :], (h, w, 3)).copy()
    sapphire_glint = np.exp(-((u_ol * 0.70 + v_ol * 0.55 - 0.32) / 0.14) ** 2) * smoothstep(0.85, 0.0, v_ol) * 0.085
    oled_col += sapphire_glint[..., None] * np.array([0.85, 0.92, 1.05], dtype=np.float32)
    # 齐平玻璃内微亮边
    oled_inner_edge = np.exp(-((sd_oled + 1.5) / 1.4) ** 2) * smoothstep(ol_b, ol_t, py) * 0.08
    oled_col += oled_inner_edge[..., None]
    chassis_hdr = mix(chassis_hdr, oled_col, oled_mask[..., None])

    # 右上角 TE 标志性朱橙色精密微标 (cx=0.925*w, cy=0.075*h, r=6px)
    pip_d = np.hypot(px - w * 0.925, py - h * 0.082)
    pip_m = smoothstep(6.5, 5.0, pip_d)
    pip_col = linear_color("#FF4E2A")[None, None, :] * (0.85 + 0.30 * smoothstep(6.0, 0.0, np.hypot(px - (w * 0.925 - 1.5), py - (h * 0.082 - 1.5))))[..., None]
    chassis_hdr = mix(chassis_hdr, pip_col, pip_m[..., None])

    # 左侧 4 颗精密微型内六角机壳点阵装饰孔（TP-7 工业语言）
    for sy in (0.10, 0.88):
        for sx in (0.06, 0.42):
            sd_dot = np.hypot(px - w * sx, py - h * sy)
            chassis_hdr *= (1.0 - 0.42 * smoothstep(4.2, 2.2, sd_dot))[..., None]

    out_rgb, out_a = compose_over_rgba(sh_rgb, sh_a, chassis_hdr, body_mask)
    results.append(("pbr_tp7_chassis.webp", aces_tonemap_to_srgb_u8(out_rgb, out_a)))

    # --- 2. pbr_tp7_platter.webp (360 x 360) ---
    pw = ph = 360
    px, py = make_grid(pw, ph)
    cx = cy = pw * 0.5
    dx, dy = px - cx, py - cy
    dist = np.hypot(dx, dy)
    outer_r = 166.0
    platter_mask = smoothstep(outer_r + 1.0, outer_r - 1.0, dist)

    # 3D 同心车削拉丝铝转盘高度场
    r_norm = clamp01(dist / outer_r)
    rim_bevel = smoothstep(1.0, 0.93, r_norm)
    # 细密同心车削纹路
    lathe_grooves = np.sin(dist * 1.45) * 0.14 + np.sin(dist * 3.1) * 0.05
    # 中心镜面暗铬圆毂 (r = 44px)
    hub_r = 44.0
    hub_step = smoothstep(hub_r + 2.5, hub_r - 1.5, dist)
    hub_dome = np.sqrt(np.maximum(1.0 - (dist / hub_r) ** 2, 0.0)) * hub_step
    # 对角蚀刻刻度线 (上方 12 点钟位置，从 r=56 到 r=148)
    d_tick = sd_segment(px, py, cx, cy - 56.0, cx, cy - 146.0)
    tick_mask = smoothstep(3.4, 1.8, d_tick)

    pl_h = rim_bevel * 5.0 + lathe_grooves * (1.0 - hub_step) + hub_dome * 3.8 - tick_mask * 1.2
    nx, ny, nz = normals_from_height(pl_h, strength=0.92)

    inv_d = 1.0 / np.maximum(dist, 1e-4)
    tx, ty = -dy * inv_d, dx * inv_d

    alu_col = np.broadcast_to(linear_color("#D8DCE0")[None, None, :], (ph, pw, 3)).copy()
    hub_col = np.broadcast_to(linear_color("#3A3E44")[None, None, :], (ph, pw, 3)).copy()
    tick_col = np.broadcast_to(linear_color("#FF4E2A")[None, None, :], (ph, pw, 3)).copy()

    albedo = mix(alu_col, hub_col, hub_step[..., None])
    albedo = mix(albedo, tick_col, tick_mask[..., None])
    rough = mix(0.24, 0.12, hub_step)
    metal = mix(0.90, 0.96, hub_step)
    metal = mix(metal, 0.05, tick_mask)
    ao = clamp01(1.0 - np.exp(-((dist - hub_r) / 3.0) ** 2) * 0.40 - tick_mask * 0.20)

    pl_hdr = pbr_shade(
        nx, ny, nz,
        albedo=albedo,
        roughness=rough,
        metallic=metal,
        ao=ao,
        aniso_tangent=(tx, ty),
        aniso_strength=0.72,
        exposure=1.06,
    )

    # 3 颗精密不锈钢微螺钉（围绕中心圆毂 120° 均布，r = 25px）
    for k in range(3):
        ang = math.radians(k * 120.0 - 90.0)
        sx = cx + math.cos(ang) * 25.0
        sy = cy + math.sin(ang) * 25.0
        sd_s = np.hypot(px - sx, py - sy)
        screw_m = smoothstep(5.5, 4.2, sd_s)
        slot_m = smoothstep(1.2, 0.4, sd_segment(px, py, sx - 2.8, sy, sx + 2.8, sy)) * screw_m
        screw_col = linear_color("#BFC5CC")[None, None, :] * (1.0 - slot_m * 0.65)[..., None]
        pl_hdr = mix(pl_hdr, screw_col, screw_m[..., None])

    results.append(("pbr_tp7_platter.webp", aces_tonemap_to_srgb_u8(pl_hdr, platter_mask)))

    # --- 3. 3 枚 TP-7 3D 铝制实体键帽 (rec / play / stop × up / down, 220 x 140) ---
    for kind in ("rec", "play", "stop"):
        for state in ("up", "down"):
            kw, kh = 220, 140
            px, py = make_grid(kw, kh)
            is_down = state == "down"
            # 抬起态保留底部 10px 3D 立体侧壁；按下态真实下沉 7px 且顶部缝隙阴影加深
            top_y = 14.0 if is_down else 7.0
            bot_y = kh - 10.0 if is_down else kh - 17.0
            k_l, k_r, k_rad = 10.0, kw - 10.0, 18.0

            sd_top = sd_box_rect(px, py, k_l, top_y, k_r, bot_y, k_rad)
            sd_wall = sd_box_rect(px, py, k_l, top_y + 4.0, k_r, kh - 8.0, k_rad)
            top_mask = smoothstep(1.0, -1.0, sd_top)
            wall_mask = smoothstep(1.0, -1.0, sd_wall)

            # 键帽底部垂直侧壁
            wall_col = np.broadcast_to(linear_color("#8E939A")[None, None, :], (kh, kw, 3)).copy()
            # 按下态顶部缝隙暗影
            base_rgb = np.zeros((kh, kw, 3), dtype=np.float32)
            base_a = np.zeros((kh, kw), dtype=np.float32)
            if is_down:
                sd_gap = sd_box_rect(px, py, k_l - 2.0, 5.0, k_r + 2.0, top_y + 8.0, k_rad)
                gap_sh = smoothstep(2.0, -4.0, sd_gap) * 0.48
                base_rgb, base_a = compose_over_rgba(base_rgb, base_a, np.broadcast_to(linear_color("#181A1E")[None, None, :], (kh, kw, 3)), gap_sh)
            base_rgb, base_a = compose_over_rgba(base_rgb, base_a, wall_col, wall_mask)

            # 键帽顶面（微凹手指指肚贴合弧面 + CNC 倒角 + 喷砂微粒）
            bevel = np.sqrt(clamp01(smoothstep(0.0, -8.0, sd_top)))
            dish = (((px - kw * 0.5) / (kw * 0.45)) ** 2 + ((py - 0.5 * (top_y + bot_y)) / (kh * 0.42)) ** 2)
            grain = value_noise_2d(kh, kw, kh, kw, seed=850 + hash(kind) % 30)
            kh_field = bevel * 6.0 + dish * 1.1 + grain * 0.10
            nx, ny, nz = normals_from_height(kh_field, strength=0.85)

            key_albedo_hex = "#D4D8DC" if is_down else "#E4E7EB"
            albedo = np.broadcast_to(linear_color(key_albedo_hex)[None, None, :], (kh, kw, 3)).copy()
            # 按下态顶部柔和受阴影压暗
            top_shadow = (1.0 - 0.24 * smoothstep(top_y + 22.0, top_y, py)) if is_down else 1.0
            key_hdr = pbr_shade(nx, ny, nz, albedo, roughness=0.28 + grain * 0.06, metallic=0.82, ao=top_shadow, exposure=0.96 if is_down else 1.04)

            # 顶部 CNC 倒角高光
            rim_hl = np.exp(-((sd_top + 2.0) / 1.8) ** 2) * clamp01((-ny * 0.85 - nx * 0.35)) * (0.22 if is_down else 0.52)
            key_hdr += rim_hl[..., None]

            # 键帽中央标志性蚀刻符号
            icx, icy = kw * 0.5, 0.5 * (top_y + bot_y)
            if kind == "rec":
                # TE 标志性朱红珐琅凹点
                dr = np.hypot(px - icx, py - icy)
                dot_m = smoothstep(17.5, 15.8, dr)
                dot_hl = smoothstep(14.0, 0.0, np.hypot(px - (icx - 4.0), py - (icy - 4.5)))
                enamel = linear_color("#EB3B23")[None, None, :] * (0.85 + 0.32 * dot_hl)[..., None]
                key_hdr = mix(key_hdr, enamel, dot_m[..., None])
            elif kind == "play":
                # 蚀刻深灰三角符号
                tri = sd_triangle(px, py, (icx - 13.0, icy - 16.0), (icx + 19.0, icy), (icx - 13.0, icy + 16.0))
                sym_m = smoothstep(1.2, -1.2, tri)
                key_hdr = mix(key_hdr, linear_color("#34373D")[None, None, :], sym_m[..., None])
            else:
                # 蚀刻深灰圆角方块符号
                sq = sd_rounded_box(px, py, icx, icy, 14.0, 14.0, 3.0)
                sym_m = smoothstep(1.2, -1.2, sq)
                key_hdr = mix(key_hdr, linear_color("#34373D")[None, None, :], sym_m[..., None])

            out_rgb, out_a = compose_over_rgba(base_rgb, base_a, key_hdr, top_mask)
            results.append((f"pbr_tp7_key_{kind}_{state}.webp", aces_tonemap_to_srgb_u8(out_rgb, out_a)))

    return results


# =============================================================================
# 7. 烘焙资产 5：顶部下拉「选片台」背光灯箱 + 全部 3D 精工实体控件
# =============================================================================

def bake_lightbox_and_controls() -> list[Tuple[str, np.ndarray]]:
    results = []

    # --- 1. pbr_lightbox_tray.webp (900 x 1280) ---
    w, h = 900, 1280
    px, py = make_grid(w, h)
    # 顶部齐平锚定，底部大圆角 46px
    sd_tray = sd_box_rect(px, py, 4.0, -50.0, w - 4.0, h - 10.0, 46.0)
    tray_mask = smoothstep(1.2, -1.2, sd_tray)

    # CNC 喷砂银铝外框（宽 ~22px）+ 内凹暗槽 AO + 温润乳白透光背光灯箱内盘
    bevel = np.sqrt(clamp01(smoothstep(0.0, -16.0, sd_tray)))
    sd_diffuser = sd_box_rect(px, py, 24.0, -30.0, w - 24.0, h - 30.0, 34.0)
    diffuser_mask = smoothstep(2.0, -2.0, sd_diffuser)
    bezel_groove = np.exp(-((sd_diffuser) / 3.2) ** 2)
    frosted = value_noise_2d(h, w, h // 2, w // 2, seed=901) * 0.5 + fbm_noise(h, w, 18, 2, 902) * 0.5
    height = bevel * 8.0 - diffuser_mask * 3.5 + frosted * 0.14
    nx, ny, nz = normals_from_height(height, strength=0.82)

    u, v = px / w, py / h
    dist2 = ((u - 0.5) * 1.12) ** 2 + ((v - 0.52) * 0.92) ** 2
    backlight = np.exp(-dist2 * 1.35)

    frame_band = 1.0 - diffuser_mask
    milk_hi = linear_color("#FFFDF8")
    milk_lo = linear_color("#EAE3D6")
    alu_frame = linear_color("#CBC8C1")
    albedo = mix(milk_lo[None, None, :], milk_hi[None, None, :], clamp01(0.28 + backlight * 0.72)[..., None])
    albedo = mix(albedo, alu_frame[None, None, :], frame_band[..., None])

    top_ao = (0.90 + 0.10 * smoothstep(0.0, 96.0, py)) * (1.0 - bezel_groove * 0.28)
    hdr = pbr_shade(nx, ny, nz, albedo, roughness=mix(0.42, 0.26, frame_band), metallic=frame_band * 0.72, ao=top_ao, exposure=1.06)
    hdr += (backlight * 0.16 * diffuser_mask)[..., None] * np.array([1.03, 0.99, 0.92], dtype=np.float32)

    bot_hl = np.exp(-((sd_tray + 5.0) / 3.5) ** 2) * smoothstep(h * 0.85, h * 0.98, py)
    hdr += (bot_hl * 0.34)[..., None]

    results.append(("pbr_lightbox_tray.webp", aces_tonemap_to_srgb_u8(hdr, tray_mask)))

    # --- 2. pbr_btn_pill_up/down.webp (320 x 112) ---
    for state in ("up", "down"):
        bw, bh = 320, 112
        px, py = make_grid(bw, bh)
        is_down = state == "down"
        ty = 16.0 if is_down else 10.0
        by = bh - 12.0 if is_down else bh - 18.0
        rad = (by - ty) * 0.5

        sd_btn = sd_box_rect(px, py, 12.0, ty, bw - 12.0, by, rad)
        btn_mask = smoothstep(1.0, -1.0, sd_btn)

        # 柔和接触影（按下态收缩贴合）
        sh_dy = 3.0 if is_down else 9.0
        sh_blur = 4.0 if is_down else 8.5
        sd_sh = sd_box_rect(px - 1.5, py - sh_dy, 12.0, ty, bw - 12.0, by, rad)
        sh_a = gaussian_blur_f32(smoothstep(1.5, -1.5, sd_sh), radius=sh_blur) * (0.20 if is_down else 0.28)
        sh_rgb = np.broadcast_to(linear_color("#2B251E")[None, None, :], (bh, bw, 3)).copy()

        # 3D 侧壁
        sd_wall = sd_box_rect(px, py, 12.0, ty + 3.0, bw - 12.0, bh - 11.0, rad)
        wall_m = smoothstep(1.0, -1.0, sd_wall)
        wall_col = np.broadcast_to(linear_color("#C5BDB0")[None, None, :], (bh, bw, 3)).copy()
        out_rgb, out_a = compose_over_rgba(sh_rgb, sh_a, wall_col, wall_m)

        # CNC 精工银铝/暖瓷胶囊顶面
        bevel = np.sqrt(clamp01(smoothstep(0.0, -10.0, sd_btn)))
        grain = value_noise_2d(bh, bw, bh, bw, seed=910)
        kh_f = bevel * 6.0 + grain * 0.08
        nx, ny, nz = normals_from_height(kh_f, strength=0.82)
        albedo_hex = "#E9E3D8" if is_down else "#F7F3EB"
        albedo = np.broadcast_to(linear_color(albedo_hex)[None, None, :], (bh, bw, 3)).copy()
        top_ao = (1.0 - 0.16 * smoothstep(ty + 18.0, ty, py)) if is_down else 1.0
        hdr = pbr_shade(nx, ny, nz, albedo, roughness=0.28, metallic=0.18, ao=top_ao, exposure=0.98 if is_down else 1.05)
        rim = np.exp(-((sd_btn + 2.2) / 1.8) ** 2) * clamp01(-ny * 0.85 - nx * 0.3) * (0.18 if is_down else 0.45)
        hdr += rim[..., None]

        out_rgb, out_a = compose_over_rgba(out_rgb, out_a, hdr, btn_mask)
        results.append((f"pbr_btn_pill_{state}.webp", aces_tonemap_to_srgb_u8(out_rgb, out_a)))

    # --- 3. pbr_btn_circle_up/down.webp (160 x 160) ---
    for state in ("up", "down"):
        cw = ch = 160
        px, py = make_grid(cw, ch)
        is_down = state == "down"
        cx = cw * 0.5
        cy = ch * 0.5 + (3.5 if is_down else -1.5)
        r = 62.0
        d = np.hypot(px - cx, py - cy)
        mask = smoothstep(r + 1.0, r - 1.0, d)

        sh_d = np.hypot(px - (cx + 2.0), py - (cy + (4.0 if is_down else 10.0)))
        sh_a = gaussian_blur_f32(smoothstep(r + 2.0, r - 2.0, sh_d), radius=4.5 if is_down else 9.0) * (0.22 if is_down else 0.30)
        sh_rgb = np.broadcast_to(linear_color("#2B251E")[None, None, :], (ch, cw, 3)).copy()

        # 3D 圆柱侧壁
        wall_d = np.hypot(px - cx, py - (cy + (2.0 if is_down else 6.0)))
        wall_m = smoothstep(r + 1.0, r - 1.0, wall_d)
        wall_col = np.broadcast_to(linear_color("#C2BAB0")[None, None, :], (ch, cw, 3)).copy()
        out_rgb, out_a = compose_over_rgba(sh_rgb, sh_a, wall_col, wall_m)

        # CNC 精工圆钮顶面（轻微指肚内凹弧面 + 外圈亮倒角）
        rn = clamp01(d / r)
        bevel = np.sqrt(clamp01(smoothstep(1.0, 0.84, rn)))
        dish = rn * rn * 0.85
        grain = value_noise_2d(ch, cw, ch, cw, seed=920)
        ch_f = bevel * 6.5 + dish + grain * 0.08
        nx, ny, nz = normals_from_height(ch_f, strength=0.88)
        albedo_hex = "#E8E2D7" if is_down else "#F7F3EC"
        albedo = np.broadcast_to(linear_color(albedo_hex)[None, None, :], (ch, cw, 3)).copy()
        top_ao = (1.0 - 0.18 * smoothstep(cy, cy - r, py)) if is_down else 1.0
        hdr = pbr_shade(nx, ny, nz, albedo, roughness=0.25, metallic=0.22, ao=top_ao, exposure=0.98 if is_down else 1.06)
        rim = np.exp(-((d - (r - 2.2)) / 1.8) ** 2) * clamp01(-ny * 0.78 - nx * 0.45) * (0.20 if is_down else 0.50)
        hdr += rim[..., None]

        out_rgb, out_a = compose_over_rgba(out_rgb, out_a, hdr, mask)
        results.append((f"pbr_btn_circle_{state}.webp", aces_tonemap_to_srgb_u8(out_rgb, out_a)))

    # --- 4. 3 枚微缩 3D 实体材质圆片色票 (160 x 160) ---
    for kind in ("polaroid", "acrylic", "ceramic"):
        sw = sh = 160
        px, py = make_grid(sw, sh)
        cx = cy = sw * 0.5
        r = 62.0
        d = np.hypot(px - cx, py - cy)
        mask = smoothstep(r + 1.0, r - 1.0, d)
        rn = clamp01(d / r)

        # 柔和接触影
        sh_d = np.hypot(px - (cx + 2.5), py - (cy + 7.5))
        sh_a = gaussian_blur_f32(smoothstep(r + 2.0, r - 2.0, sh_d), radius=7.5) * 0.28
        sh_rgb = np.broadcast_to(linear_color("#2B241C")[None, None, :], (sh, sw, 3)).copy()

        if kind == "polaroid":
            fiber = fbm_noise(sh, sw, base_cells=12, octaves=3, seed=931)
            bevel = np.sqrt(clamp01(smoothstep(1.0, 0.86, rn)))
            # 微缩拍立得凹窗特征
            well = smoothstep(2.0, -2.0, sd_box_rect(px, py, cx - 26, cy - 30, cx + 26, cy + 16, 4.0))
            hf = bevel * 5.0 - well * 1.8 + fiber * 0.25
            nx, ny, nz = normals_from_height(hf, strength=0.85)
            albedo = mix(linear_color("#F2EAE0")[None, None, :], linear_color("#FCF9F3")[None, None, :], fiber[..., None])
            albedo = mix(albedo, linear_color("#DFD6C7")[None, None, :], (well * 0.55)[..., None])
            hdr = pbr_shade(nx, ny, nz, albedo, roughness=0.78, metallic=0.0, ao=1.0 - well * 0.14, exposure=1.08)
        elif kind == "acrylic":
            bevel = np.sqrt(clamp01(smoothstep(1.0, 0.82, rn)))
            hf = bevel * 7.5
            nx, ny, nz = normals_from_height(hf, strength=1.0)
            albedo = mix(linear_color("#D5E4F4")[None, None, :], linear_color("#F3F8FE")[None, None, :], smoothstep(1.0, 0.35, rn)[..., None])
            hdr = pbr_shade(nx, ny, nz, albedo, roughness=0.10, metallic=0.08, ao=1.0, exposure=1.06)
            # 玻璃斜向窗影 + 1 颗微缩钕磁铁点缀
            diag = np.exp(-(((px - cx) * 0.7 + (py - cy) * 0.7 + 14.0) / 14.0) ** 2) * 0.32
            hdr += diag[..., None]
            # 微缩拉丝磁铁
            md = np.hypot(px - (cx + 22.0), py - (cy - 22.0))
            mm = smoothstep(10.5, 9.0, md)
            mh = np.sqrt(np.maximum(1.0 - (md / 10.0) ** 2, 0.0)) * 3.0
            mnx, mny, mnz = normals_from_height(mh, strength=1.0)
            mhdr = pbr_shade(mnx, mny, mnz, np.broadcast_to(linear_color("#D2D7DE")[None, None, :], (sh, sw, 3)), roughness=0.20, metallic=0.95, exposure=1.08)
            hdr = mix(hdr, mhdr, mm[..., None])
        else:
            # 釉面陶瓷：饱满圆润枕形高光弧面
            dome = np.sin(clamp01(1.0 - rn) * (math.pi * 0.5))
            wave = fbm_noise(sh, sw, base_cells=8, octaves=2, seed=933)
            hf = dome * 16.0 + wave * 0.3
            nx, ny, nz = normals_from_height(hf, strength=1.05)
            albedo = mix(linear_color("#EFE4D2")[None, None, :], linear_color("#FAF4E8")[None, None, :], wave[..., None])
            hdr = pbr_shade(nx, ny, nz, albedo, roughness=0.14, metallic=0.0, ao=0.90 + 0.10 * dome, exposure=1.04)

        out_rgb, out_a = compose_over_rgba(sh_rgb, sh_a, hdr, mask)
        results.append((f"pbr_swatch_{kind}.webp", aces_tonemap_to_srgb_u8(out_rgb, out_a)))

    return results


# =============================================================================
# 8. 生成合成验收总览图（方便人工微距视觉审查）
# =============================================================================

def generate_contact_sheet(baked: list[Tuple[str, np.ndarray]]) -> None:
    """将全部资产平铺在暖灰棋盘/摄影棚背景上，保存至 /tmp/pbr_assets_contact_sheet.png 供目视验收。"""
    cols = 4
    cell_w, cell_h = 320, 340
    rows = math.ceil(len(baked) / cols)
    sheet = Image.new("RGB", (cols * cell_w, rows * cell_h), (212, 204, 192))

    for idx, (name, arr) in enumerate(baked):
        r, c = divmod(idx, cols)
        x0, y0 = c * cell_w, r * cell_h
        img = Image.fromarray(arr, mode="RGBA" if arr.shape[2] == 4 else "RGB")
        img.thumbnail((cell_w - 28, cell_h - 44), Image.Resampling.LANCZOS)
        ox = x0 + (cell_w - img.width) // 2
        oy = y0 + (cell_h - 24 - img.height) // 2 + 12
        if img.mode == "RGBA":
            sheet.paste(img, (ox, oy), img)
        else:
            sheet.paste(img, (ox, oy))

    out_path = PREVIEW_DIR / "pbr_assets_contact_sheet.png"
    sheet.save(out_path)
    print(f"[Preview] Saved contact sheet: {out_path} ({sheet.size[0]}x{sheet.size[1]})")


def main() -> int:
    t0 = time.time()
    print(f"Baking 3D PBR Studio UI assets into: {OUT_DIR}")

    baked: list[Tuple[str, np.ndarray]] = []
    baked.append(bake_studio_desk_bg())
    baked.extend(bake_carrier_polaroid())
    baked.extend(bake_carrier_acrylic())
    baked.extend(bake_carrier_ceramic())
    baked.extend(bake_album_assets())
    baked.append(bake_postcard_linen_back())
    baked.extend(bake_tp7_assets())
    baked.extend(bake_lightbox_and_controls())

    total_bytes = 0
    for filename, arr in baked:
        # 背景与大面积平滑渐变使用 quality=92，微距硬件/小控件使用 quality=94
        q = 90 if arr.shape[0] * arr.shape[1] >= 900 * 1100 else 94
        path, size = save_webp(arr, filename, quality=q)
        total_bytes += size
        print(f"  - {filename:38s} {arr.shape[1]:4d}x{arr.shape[0]:4d} ({arr.shape[2]}ch) -> {size / 1024:6.1f} KB")

    generate_contact_sheet(baked)
    elapsed = time.time() - t0
    print(f"\nDone! Baked {len(baked)} assets, total size = {total_bytes / (1024 * 1024):.2f} MB in {elapsed:.1f}s.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
