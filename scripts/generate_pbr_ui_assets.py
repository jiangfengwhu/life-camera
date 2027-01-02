#!/usr/bin/env python3
"""
离线 2× 超采样 3D PBR UI 资产烘焙管线 (1:1 对标 docs/copied-reference/ 成品 App)
================================================================================
纯 Pillow 零外部依赖，采用 2× 超采样抗锯齿（LANCZOS 下采样）与精确明快奶白色域校准，
彻底消除旧版 ACES 暗压导致的发灰发脏与锯齿黑边，1:1 还原：
1. 首页（Fomz + Tezza + Not Boring Vibes）：通透暖奶白柔光桌面 + 拍立得厚白卡 / 光学亚克力 / 釉面陶瓷相框；
2. 4×4 相册（Popsa + instax UP!）：奶白精装书页 + 叠页厚边 + 镀铬活页环 + 16 格浅暖灰虚框空槽 + PP 护膜斜向反光；
3. 选片台（Popsa + Darkroom）：亮色奶白圆角抽屉面板 + 柔和底影；
4. 详情页背面（Fomz #8 + Retro #3 + MD Vinyl #2/#3/#7 + TP-7 金属键）：
   奶白棉纸明信片 + MD Vinyl 亮色底座 / 黑胶旋转唱盘 / 独立分层 3D 唱臂 + TP-7 喷砂铝双态物理按键。

运行方式：
    python3 scripts/generate_pbr_ui_assets.py

输出目录：
    app/src/main/res/drawable-nodpi/pbr_*.webp
预览拼图：
    /tmp/pbr_assets_preview.png
"""

from __future__ import annotations

import math
import random
import time
from pathlib import Path
from typing import List, Sequence, Tuple

from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

REPO_ROOT = Path(__file__).resolve().parent.parent
OUT_DIR = REPO_ROOT / "app" / "src" / "main" / "res" / "drawable-nodpi"
PREVIEW_PATH = Path("/tmp/pbr_assets_preview.png")

SS = 2  # 2× 超采样抗锯齿倍率


# =============================================================================
# 1. 基础色彩、超采样画布、双层日光软影与微噪点工具
# =============================================================================

def hex_rgb(code: str) -> Tuple[int, int, int]:
    h = code.lstrip("#")
    return int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16)


def hex_rgba(code: str, alpha: int = 255) -> Tuple[int, int, int, int]:
    r, g, b = hex_rgb(code)
    return r, g, b, alpha


def lerp(a: float, b: float, t: float) -> float:
    return a + (b - a) * t


def lerp_rgb(c0: Tuple[int, int, int], c1: Tuple[int, int, int], t: float) -> Tuple[int, int, int]:
    t = max(0.0, min(1.0, t))
    return (
        int(round(c0[0] + (c1[0] - c0[0]) * t)),
        int(round(c0[1] + (c1[1] - c0[1]) * t)),
        int(round(c0[2] + (c1[2] - c0[2]) * t)),
    )


def clamp255(v: float) -> int:
    return 0 if v < 0 else (255 if v > 255 else int(round(v)))


def downsample(img: Image.Image, target_w: int, target_h: int) -> Image.Image:
    if img.size == (target_w, target_h):
        return img
    return img.resize((target_w, target_h), Image.Resampling.LANCZOS)


def save_webp(img: Image.Image, filename: str, quality: int = 92) -> Tuple[Path, int]:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    path = OUT_DIR / filename
    img.save(path, format="WEBP", quality=quality, method=6)
    return path, path.stat().st_size


def make_vertical_gradient(
    w: int,
    h: int,
    top_rgb: Tuple[int, int, int],
    bot_rgb: Tuple[int, int, int],
) -> Image.Image:
    """生成平滑垂直渐变 RGB 图（极速列拉伸，零色带）。"""
    strip = Image.new("RGB", (1, h))
    px = strip.load()
    denom = max(h - 1, 1)
    for y in range(h):
        px[0, y] = lerp_rgb(top_rgb, bot_rgb, y / denom)
    return strip.resize((w, h), Image.Resampling.BILINEAR)


def make_linear_gradient_rgba(
    w: int,
    h: int,
    c0: Tuple[int, int, int, int],
    c1: Tuple[int, int, int, int],
    angle_deg: float = 135.0,
) -> Image.Image:
    """生成任意角度线性渐变 RGBA 图（低分辨率构造后双三次放大，丝滑无噪）。"""
    gw, gh = max(24, w // 8), max(24, h // 8)
    rad = math.radians(angle_deg)
    dx, dy = math.cos(rad), math.sin(rad)
    img = Image.new("RGBA", (gw, gh))
    px = img.load()
    cx, cy = (gw - 1) * 0.5, (gh - 1) * 0.5
    span = abs(dx) * gw + abs(dy) * gh
    inv_span = 1.0 / max(span, 1.0)
    for y in range(gh):
        for x in range(gw):
            proj = ((x - cx) * dx + (y - cy) * dy) * inv_span + 0.5
            t = max(0.0, min(1.0, proj))
            px[x, y] = (
                int(round(lerp(c0[0], c1[0], t))),
                int(round(lerp(c0[1], c1[1], t))),
                int(round(lerp(c0[2], c1[2], t))),
                int(round(lerp(c0[3], c1[3], t))),
            )
    return img.resize((w, h), Image.Resampling.BICUBIC)


def add_subtle_paper_grain(img: Image.Image, strength: float = 3.0, seed: int = 2026) -> Image.Image:
    """叠加极细腻暖纸微粒（TPDF 轻抖动，彻底消除 8-bit 渐变色带且不显脏）。"""
    rng = random.Random(seed)
    w, h = img.size
    # 生成可平铺的 256x256 微粒贴片再平铺，速度极快
    tw, th = min(w, 256), min(h, 256)
    noise_tile = Image.new("L", (tw, th))
    data = [clamp255(128 + (rng.random() - rng.random()) * strength * 2.0) for _ in range(tw * th)]
    noise_tile.putdata(data)
    noise_full = Image.new("L", (w, h))
    for y in range(0, h, th):
        for x in range(0, w, tw):
            noise_full.paste(noise_tile, (x, y))

    if img.mode == "RGB":
        r, g, b = img.split()
        r = ImageChops.add(r, noise_full, offset=-128)
        g = ImageChops.add(g, noise_full, offset=-128)
        b = ImageChops.add(b, noise_full, offset=-128)
        return Image.merge("RGB", (r, g, b))
    else:
        r, g, b, a = img.split()
        r = ImageChops.add(r, noise_full, offset=-128)
        g = ImageChops.add(g, noise_full, offset=-128)
        b = ImageChops.add(b, noise_full, offset=-128)
        return Image.merge("RGBA", (r, g, b, a))


def apply_edge_cosine_feather_mask(
    img: Image.Image,
    feather_fraction: float = 0.14,
    edges: Sequence[str] = ("top", "bottom", "left", "right"),
    zero_guard_px: int = 6 * SS,
) -> Image.Image:
    """
    四边平滑余弦羽化衰减罩（Edge Cosine Feather Mask）：
    对指定外缘 10%–14% 区域施加 `0.5 * (1 - cos(pi * t))` 平滑衰减，并在最外沿保留
    `zero_guard_px` 严格零 alpha 缓冲，确保离线烘焙的高斯模糊软影在触及 WebP 画布边缘前
    数学级归零，彻底消除暖奶油白桌面上的微弱矩形裁切边（Shadow Bounding-Box Seam）。
    """
    w, h = img.size
    edge_set = set(edges)
    fw = max(zero_guard_px + 2, int(round(w * feather_fraction)))
    fh = max(zero_guard_px + 2, int(round(h * feather_fraction)))

    def axis_weights(length: int, span: int, fade_start: bool, fade_end: bool) -> List[int]:
        weights = [255] * length
        eff_span = max(span - zero_guard_px, 1)
        if fade_start:
            for i in range(min(span, length)):
                if i < zero_guard_px:
                    weights[i] = 0
                else:
                    t = (i - zero_guard_px) / eff_span
                    w_val = 0.5 * (1.0 - math.cos(math.pi * t))
                    weights[i] = clamp255(weights[i] * w_val)
        if fade_end:
            for i in range(max(0, length - span), length):
                dist = (length - 1) - i
                if dist < zero_guard_px:
                    weights[i] = 0
                else:
                    t = (dist - zero_guard_px) / eff_span
                    w_val = 0.5 * (1.0 - math.cos(math.pi * t))
                    weights[i] = clamp255(weights[i] * w_val)
        return weights

    wx = axis_weights(w, fw, "left" in edge_set, "right" in edge_set)
    wy = axis_weights(h, fh, "top" in edge_set, "bottom" in edge_set)

    mask_x = Image.new("L", (w, 1))
    mask_x.putdata(wx)
    mask_x = mask_x.resize((w, h), Image.Resampling.NEAREST)

    mask_y = Image.new("L", (1, h))
    mask_y.putdata(wy)
    mask_y = mask_y.resize((w, h), Image.Resampling.NEAREST)

    feather_mask = ImageChops.multiply(mask_x, mask_y)
    r, g, b, a = img.convert("RGBA").split()
    a = ImageChops.multiply(a, feather_mask)
    return Image.merge("RGBA", (r, g, b, a))


def draw_dual_daylight_shadow(
    canvas: Image.Image,
    bbox: Tuple[int, int, int, int],
    radius: int,
    contact_dy: int = 6,
    contact_blur: float = 8.0,
    contact_alpha: int = 44,
    cast_dx: int = 6,
    cast_dy: int = 24,
    cast_blur: float = 34.0,
    cast_alpha: int = 34,
    shadow_rgb: Tuple[int, int, int] = (78, 66, 52),
    feather_fraction: float = 0.14,
) -> Image.Image:
    """Not Boring Vibes 风格通透双层日光软影：紧贴底部 Crisp 接触影 + 宽阔空气感漫反射落影，外缘余弦羽化归零。"""
    w, h = canvas.size
    x0, y0, x1, y1 = bbox

    # 1. 远距广域漫射落影
    cast_layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d1 = ImageDraw.Draw(cast_layer)
    d1.rounded_rectangle(
        (x0 + cast_dx, y0 + cast_dy, x1 + cast_dx, y1 + cast_dy),
        radius=radius,
        fill=(*shadow_rgb, cast_alpha),
    )
    cast_layer = cast_layer.filter(ImageFilter.GaussianBlur(cast_blur))

    # 2. 紧贴底部的 Crisp 接触影
    contact_layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d2 = ImageDraw.Draw(contact_layer)
    d2.rounded_rectangle(
        (x0 + 1, y0 + contact_dy, x1 - 1, y1 + contact_dy),
        radius=radius,
        fill=(*shadow_rgb, contact_alpha),
    )
    contact_layer = contact_layer.filter(ImageFilter.GaussianBlur(contact_blur))

    shadow_combined = Image.alpha_composite(cast_layer, contact_layer)
    if feather_fraction > 0.0:
        shadow_combined = apply_edge_cosine_feather_mask(
            shadow_combined,
            feather_fraction=feather_fraction,
        )
    return Image.alpha_composite(canvas, shadow_combined)


def rounded_rect_mask(w: int, h: int, bbox: Tuple[int, int, int, int], radius: int) -> Image.Image:
    m = Image.new("L", (w, h), 0)
    ImageDraw.Draw(m).rounded_rectangle(bbox, radius=radius, fill=255)
    return m


def apply_3d_bevel_highlights(
    canvas: Image.Image,
    bbox: Tuple[int, int, int, int],
    radius: int,
    top_highlight_alpha: int = 185,
    bottom_shade_alpha: int = 38,
    bevel_width: int = 4,
) -> Image.Image:
    """为 3D 实体边缘叠加柔和的左上日光倒角高光与右下微弱落暗（零卡通黑线）。"""
    w, h = canvas.size
    x0, y0, x1, y1 = bbox
    mask = rounded_rect_mask(w, h, bbox, radius)

    # 顶部柔光高光带
    hi = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    dh = ImageDraw.Draw(hi)
    dh.rounded_rectangle((x0, y0, x1, y1), radius=radius, outline=(255, 255, 255, top_highlight_alpha), width=bevel_width)
    # 仅保留上左区域高光
    hi_grad = make_linear_gradient_rgba(w, h, (255, 255, 255, 255), (255, 255, 255, 0), angle_deg=140.0)
    hi_a = ImageChops.multiply(hi.split()[3], hi_grad.split()[3])
    hi_a = ImageChops.multiply(hi_a, mask)
    hi.putalpha(hi_a.filter(ImageFilter.GaussianBlur(1.2)))
    out = Image.alpha_composite(canvas, hi)

    # 右下极轻暖暗倒角
    sh = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ds = ImageDraw.Draw(sh)
    ds.rounded_rectangle((x0, y0, x1, y1), radius=radius, outline=(120, 108, 92, bottom_shade_alpha), width=bevel_width)
    sh_grad = make_linear_gradient_rgba(w, h, (255, 255, 255, 0), (255, 255, 255, 255), angle_deg=140.0)
    sh_a = ImageChops.multiply(sh.split()[3], sh_grad.split()[3])
    sh_a = ImageChops.multiply(sh_a, mask)
    sh.putalpha(sh_a.filter(ImageFilter.GaussianBlur(1.5)))
    out = Image.alpha_composite(out, sh)
    return out


# =============================================================================
# 2. 模块 1：明快奶白柔光画廊桌面 (720 x 1600) — Fomz + Tezza
# =============================================================================

def bake_studio_desk_bg() -> Tuple[str, Image.Image]:
    """
    通透暖奶白柔光棉麻画廊桌面：
    #F7F3EC（左上柔光）→ #EFE8DD（右下微暖），注入极克制的细微暖感棉麻纸纹
    与柔和斜向摄影棚窗光衰减，让大面积留白更具高级画廊实体桌感。
    """
    w, h = 720, 1600
    base = make_linear_gradient_rgba(
        w, h, hex_rgba("#F8F4ED", 255), hex_rgba("#EDE6DA", 255), angle_deg=132.0
    )

    # 左上角柔和斜向摄影棚窗光衰减（主窗光斜贯桌面，自然过渡至右下暖暗）
    window_beam = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    dw = ImageDraw.Draw(window_beam)
    dw.polygon(
        [
            (-int(w * 0.12), -int(h * 0.04)),
            (int(w * 0.88), -int(h * 0.04)),
            (int(w * 0.42), int(h * 0.62)),
            (-int(w * 0.12), int(h * 0.44)),
        ],
        fill=(255, 253, 248, 66),
    )
    window_beam = window_beam.filter(ImageFilter.GaussianBlur(135))
    base = Image.alpha_composite(base, window_beam)

    # 中上部极克制斜射窗边日光柔光斑与微弱自然光晕（提升开屏画廊大片氛围，严守零文字/零 Logo）
    sun_dapple = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    dsun = ImageDraw.Draw(sun_dapple)
    # 主斜射窗格柔光斑（左上向中右缓倾）
    dsun.polygon(
        [
            (int(w * 0.06), int(h * 0.08)),
            (int(w * 0.66), int(h * 0.02)),
            (int(w * 0.94), int(h * 0.34)),
            (int(w * 0.30), int(h * 0.42)),
        ],
        fill=(255, 253, 247, 36),
    )
    # 次斜射窗格柔光斑（微弱分离形成自然百叶/窗棂日光层次）
    dsun.polygon(
        [
            (int(w * 0.18), int(h * 0.36)),
            (int(w * 0.78), int(h * 0.28)),
            (int(w * 1.02), int(h * 0.56)),
            (int(w * 0.42), int(h * 0.64)),
        ],
        fill=(255, 252, 244, 24),
    )
    # 中上部微弱自然日光漫反射光晕
    dsun.ellipse(
        (int(w * 0.08), int(h * 0.12), int(w * 0.92), int(h * 0.56)),
        fill=(255, 254, 249, 22),
    )
    sun_dapple = sun_dapple.filter(ImageFilter.GaussianBlur(95))
    base = Image.alpha_composite(base, sun_dapple)

    # 右下柔和窗光衰减暗角（克制暖调，衬托居中白色拍立得立体浮感）
    falloff = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    df = ImageDraw.Draw(falloff)
    df.ellipse(
        (int(w * 0.18), int(h * 0.56), int(w * 1.32), int(h * 1.18)),
        fill=(196, 184, 168, 34),
    )
    falloff = falloff.filter(ImageFilter.GaussianBlur(145))
    base = Image.alpha_composite(base, falloff)

    # 极克制的细微暖感棉麻纸纹（横纵交织微丝 + 细纸粒）
    weave_tile = Image.new("L", (64, 64), 128)
    wpx = weave_tile.load()
    rng_w = random.Random(108)
    for ty in range(64):
        row_bias = (1 if (ty % 3 == 0) else -1) * 1.1
        for tx in range(64):
            col_bias = (1 if (tx % 3 == 1) else -1) * 1.1
            jitter = (rng_w.random() - 0.5) * 1.6
            wpx[tx, ty] = clamp255(128.0 + row_bias + col_bias + jitter)
    weave_full = Image.new("L", (w, h))
    for y in range(0, h, 64):
        for x in range(0, w, 64):
            weave_full.paste(weave_tile, (x, y))
    r, g, b, _ = base.split()
    rgb = Image.merge(
        "RGB",
        (
            ImageChops.add(r, weave_full, offset=-128),
            ImageChops.add(g, weave_full, offset=-128),
            ImageChops.add(b, weave_full, offset=-128),
        ),
    )
    rgb = add_subtle_paper_grain(rgb, strength=2.4, seed=101)
    return "pbr_studio_desk_bg.webp", rgb


# =============================================================================
# 3. 模块 1：首页 3 款 3D 实体相卡 (900 x 1120, base + overlay 双层)
# =============================================================================

def bake_carrier_polaroid() -> List[Tuple[str, Image.Image]]:
    """
    Fomz 经典拍立得厚白卡 (900 x 1120, 2× 超采样):
    - Card body: x=[0.075..0.925], y=[0.048..0.918], corner r=26px (干净利落微圆角)
    - Photo well: x=[0.130..0.870], y=[0.098..0.742], corner r=4px (~2dp 物理压槽内窗)
    - 3% 细腻冷压棉纸颗粒 + 顶部 1.5dp 柔亮高光倒角 + 底部暖灰暗边 + 1.5dp 内窗压槽内阴影
    """
    tw, th = 900, 1120
    w, h = tw * SS, th * SS
    c_box = (int(w * 0.075), int(h * 0.048), int(w * 0.925), int(h * 0.918))
    p_box = (int(w * 0.130), int(h * 0.098), int(w * 0.870), int(h * 0.742))
    c_rad, p_rad = 26 * SS, 4 * SS

    # --- BASE ---
    base = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    base = draw_dual_daylight_shadow(
        base, c_box, radius=c_rad,
        contact_dy=6 * SS, contact_blur=9 * SS, contact_alpha=48,
        cast_dx=6 * SS, cast_dy=26 * SS, cast_blur=36 * SS, cast_alpha=36,
        shadow_rgb=(82, 70, 56),
    )

    # 纯净暖奶白冷压棉纸厚卡本体 (#FFFEFB → #F7F2E9) + 3% 细腻冷压棉纸颗粒
    card_grad = make_linear_gradient_rgba(
        w, h, hex_rgba("#FFFEFB", 255), hex_rgba("#F7F2E9", 255), angle_deg=155.0
    )
    # 约 3% 冷压棉纸微颗粒（主细粒 + 柔和纤维起伏，告别白塑料板感）
    card_grad = add_subtle_paper_grain(card_grad, strength=4.6, seed=201)
    fiber_coarse = add_subtle_paper_grain(
        Image.new("RGBA", (w // 2, h // 2), (128, 128, 128, 255)),
        strength=2.4,
        seed=209,
    ).resize((w, h), Image.Resampling.BILINEAR)
    r, g, b, a = card_grad.split()
    fr = fiber_coarse.split()[0]
    card_grad = Image.merge(
        "RGBA",
        (
            ImageChops.add(r, fr, offset=-128),
            ImageChops.add(g, fr, offset=-128),
            ImageChops.add(b, fr, offset=-128),
            a,
        ),
    )

    card_mask = rounded_rect_mask(w, h, c_box, c_rad)
    card_layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    card_layer.paste(card_grad, (0, 0), card_mask)
    base = Image.alpha_composite(base, card_layer)

    # 沿完整 RoundRect 圆角路径连续绘制顶部 1dp 暖白受光切面与底部 1dp 暗部裁纸边，彻底消除左右圆角截断接缝
    top_chamfer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(top_chamfer).rounded_rectangle(
        c_box,
        radius=c_rad,
        outline=(255, 254, 251, 228),
        width=3 * SS,
    )
    top_grad = make_linear_gradient_rgba(w, h, (255, 255, 255, 255), (255, 255, 255, 0), angle_deg=90.0)
    # 沿顶边与左右上圆角平滑衰减，避免任何硬截断线
    top_mask_strip = Image.new("L", (1, h), 0)
    tpx = top_mask_strip.load()
    y_top_end = c_box[1] + c_rad + 14 * SS
    for y_idx in range(c_box[1], min(h, y_top_end)):
        t = (y_idx - c_box[1]) / max(float(y_top_end - c_box[1]), 1.0)
        tpx[0, y_idx] = clamp255(255.0 * math.pow(1.0 - t, 1.65))
    top_falloff = top_mask_strip.resize((w, h), Image.Resampling.NEAREST)
    top_chamfer = top_chamfer.filter(ImageFilter.GaussianBlur(0.8 * SS))
    top_chamfer.putalpha(ImageChops.multiply(ImageChops.multiply(top_chamfer.split()[3], top_falloff), card_mask))
    base = Image.alpha_composite(base, top_chamfer)

    bot_cut = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(bot_cut).rounded_rectangle(
        c_box,
        radius=c_rad,
        outline=(136, 122, 106, 82),
        width=3 * SS,
    )
    bot_mask_strip = Image.new("L", (1, h), 0)
    bpx = bot_mask_strip.load()
    y_bot_start = max(0, c_box[3] - c_rad - 14 * SS)
    for y_idx in range(y_bot_start, min(h, c_box[3] + 1)):
        t = (c_box[3] - y_idx) / max(float(c_box[3] - y_bot_start), 1.0)
        bpx[0, y_idx] = clamp255(255.0 * math.pow(1.0 - t, 1.65))
    bot_falloff = bot_mask_strip.resize((w, h), Image.Resampling.NEAREST)
    bot_cut = bot_cut.filter(ImageFilter.GaussianBlur(0.9 * SS))
    bot_cut.putalpha(ImageChops.multiply(ImageChops.multiply(bot_cut.split()[3], bot_falloff), card_mask))
    base = Image.alpha_composite(base, bot_cut)

    # 照片内槽极浅暖底（未加载图片时过渡自然）
    well_mask = rounded_rect_mask(w, h, p_box, p_rad)
    well_fill = Image.new("RGBA", (w, h), hex_rgba("#EAE3D8", 255))
    base.paste(well_fill, (0, 0), well_mask)

    # --- OVERLAY (照片内窗 1.5dp 物理压槽内阴影 + 30° 宽幅低对比相纸镜面柔光带 + 下右缘压切纸棱微光) ---
    overlay = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    # 0. 相片视窗表面极柔和的 30° 宽幅低对比光面相纸镜面柔光带（严格裁切于照片内窗，增强光面相纸与哑光棉卡层次）
    gloss_sheen = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    dgl = ImageDraw.Draw(gloss_sheen)
    pw_px = p_box[2] - p_box[0]
    ph_px = p_box[3] - p_box[1]
    # 30° 宽幅主镜面柔光带（tan(30°) ≈ 0.577）
    dgl.polygon(
        [
            (p_box[0] + int(pw_px * 0.08), p_box[1]),
            (p_box[0] + int(pw_px * 0.62), p_box[1]),
            (p_box[0] + int(pw_px * 0.24), p_box[3]),
            (p_box[0], p_box[1] + int(ph_px * 0.52)),
        ],
        fill=(255, 254, 251, 14),
    )
    # 30° 平行次级细柔光丝带（增强真实富士光面相纸漫反射质感）
    dgl.polygon(
        [
            (p_box[0] + int(pw_px * 0.72), p_box[1]),
            (p_box[0] + int(pw_px * 0.88), p_box[1]),
            (p_box[0] + int(pw_px * 0.52), p_box[3]),
            (p_box[0] + int(pw_px * 0.38), p_box[3]),
        ],
        fill=(255, 254, 251, 10),
    )
    gloss_sheen = gloss_sheen.filter(ImageFilter.GaussianBlur(24 * SS))
    gloss_sheen.putalpha(ImageChops.multiply(gloss_sheen.split()[3], well_mask))
    overlay = Image.alpha_composite(overlay, gloss_sheen)

    # 1. 上/左侧 1.5dp 物理压凹内影（厚卡纸窗框遮光）
    inner_sh = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    dsh = ImageDraw.Draw(inner_sh)
    dsh.rounded_rectangle(
        (p_box[0] - 1 * SS, p_box[1] - 1 * SS, p_box[2] + 3 * SS, p_box[3] + 3 * SS),
        radius=p_rad + 2 * SS,
        outline=(66, 56, 44, 96),
        width=5 * SS,
    )
    inner_sh = inner_sh.filter(ImageFilter.GaussianBlur(2.8 * SS))
    # 仅保留左上偏重压槽影
    sh_dir = make_linear_gradient_rgba(w, h, (255, 255, 255, 255), (255, 255, 255, 72), angle_deg=135.0)
    inner_sh.putalpha(ImageChops.multiply(inner_sh.split()[3], sh_dir.split()[3]))
    overlay.paste(inner_sh, (0, 0), well_mask)

    # 2. 内槽边缘锐利压槽切线（微细 AO 线）
    crisp_rim = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(crisp_rim).rounded_rectangle(
        p_box,
        radius=p_rad,
        outline=(84, 72, 58, 62),
        width=1 * SS,
    )
    overlay = Image.alpha_composite(overlay, crisp_rim)

    # 3. 内槽下/右缘极细白纸反光压痕棱线
    rim_hi = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    drh = ImageDraw.Draw(rim_hi)
    drh.rounded_rectangle(
        (p_box[0] - 1 * SS, p_box[1] - 1 * SS, p_box[2] + 1 * SS, p_box[3] + 1 * SS),
        radius=p_rad + 1 * SS,
        outline=(255, 254, 250, 175),
        width=2 * SS,
    )
    rh_grad = make_linear_gradient_rgba(w, h, (255, 255, 255, 0), (255, 255, 255, 255), angle_deg=138.0)
    rim_hi.putalpha(ImageChops.multiply(rim_hi.split()[3], rh_grad.split()[3]))
    overlay = Image.alpha_composite(overlay, rim_hi)

    return [
        ("pbr_carrier_polaroid_base.webp", downsample(base, tw, th)),
        ("pbr_carrier_polaroid_overlay.webp", downsample(overlay, tw, th)),
    ]


def _draw_neodymium_magnet(overlay: Image.Image, cx: int, cy: int, r: int) -> Image.Image:
    """绘制一颗高精度拉丝车削钕磁铁（含沉孔柔影与拉丝金属环高光）。"""
    w, h = overlay.size
    mag = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(mag)
    # 沉孔微影
    d.ellipse((cx - r - 2 * SS, cy - r - 1 * SS, cx + r + 2 * SS, cy + r + 3 * SS), fill=(72, 78, 88, 52))
    mag = mag.filter(ImageFilter.GaussianBlur(2.0 * SS))

    body = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    db = ImageDraw.Draw(body)
    # 外金属倒角环
    db.ellipse((cx - r, cy - r, cx + r, cy + r), fill=(214, 219, 226, 240))
    # 内拉丝圆盘（亮银微渐变感）
    ri = int(r * 0.80)
    db.ellipse((cx - ri, cy - ri, cx + ri, cy + ri), fill=(236, 240, 245, 248))
    # 左上高光弧
    rh = int(r * 0.56)
    db.ellipse((cx - rh - int(r * 0.14), cy - rh - int(r * 0.14), cx + rh - int(r * 0.14), cy + rh - int(r * 0.14)), fill=(255, 255, 255, 165))
    # 极细同心车削环
    db.ellipse((cx - int(r * 0.62), cy - int(r * 0.62), cx + int(r * 0.62), cy + int(r * 0.62)), outline=(168, 176, 188, 95), width=SS)
    db.ellipse((cx - r, cy - r, cx + r, cy + r), outline=(255, 255, 255, 180), width=SS)

    out = Image.alpha_composite(overlay, mag)
    return Image.alpha_composite(out, body)


def bake_carrier_acrylic() -> List[Tuple[str, Image.Image]]:
    """
    12mm 光学透明 PMMA 亚克力磁吸块 (900 x 1120, 2× 超采样):
    - Card body: x=[0.075..0.925], y=[0.048..0.918], corner r=34px
    - Photo well: x=[0.145..0.855], y=[0.115..0.855], corner r=12px
    """
    tw, th = 900, 1120
    w, h = tw * SS, th * SS
    c_box = (int(w * 0.075), int(h * 0.048), int(w * 0.925), int(h * 0.918))
    p_box = (int(w * 0.145), int(h * 0.115), int(w * 0.855), int(h * 0.855))
    c_rad, p_rad = 34 * SS, 12 * SS

    # --- BASE ---
    base = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    # 亚克力透光柔影（比纸卡更清澈通透）
    base = draw_dual_daylight_shadow(
        base, c_box, radius=c_rad,
        contact_dy=5 * SS, contact_blur=8 * SS, contact_alpha=36,
        cast_dx=7 * SS, cast_dy=24 * SS, cast_blur=34 * SS, cast_alpha=28,
        shadow_rgb=(88, 96, 108),
    )

    # 透明厚亚克力基体（温润中性高透乳白，去除生硬冷灰蓝偏色）
    body_grad = make_linear_gradient_rgba(
        w, h, (253, 252, 249, 224), (244, 242, 238, 214), angle_deg=142.0
    )
    card_mask = rounded_rect_mask(w, h, c_box, c_rad)
    body_layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    body_layer.paste(body_grad, (0, 0), card_mask)
    base = Image.alpha_composite(base, body_layer)

    # 光学厚边折射带（外框内缩双层温润高透边缘）
    refract = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    dr = ImageDraw.Draw(refract)
    dr.rounded_rectangle(c_box, radius=c_rad, outline=(255, 254, 250, 220), width=6 * SS)
    dr.rounded_rectangle(
        (c_box[0] + 7 * SS, c_box[1] + 7 * SS, c_box[2] - 7 * SS, c_box[3] - 7 * SS),
        radius=c_rad - 6 * SS,
        outline=(216, 212, 204, 96),
        width=3 * SS,
    )
    refract = refract.filter(ImageFilter.GaussianBlur(1.8 * SS))
    base = Image.alpha_composite(base, refract)

    # --- OVERLAY (柔和漫射玻璃光泽 + 精工低存在感磁吸点) ---
    overlay = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    # 柔和漫射光学玻璃光泽（告别生硬斜切塑料反光条）
    sheen = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ds = ImageDraw.Draw(sheen)
    ds.ellipse(
        (int(w * -0.05), int(h * -0.05), int(w * 0.56), int(h * 0.42)),
        fill=(255, 254, 250, 26),
    )
    sheen = sheen.filter(ImageFilter.GaussianBlur(42 * SS))
    sheen.putalpha(ImageChops.multiply(sheen.split()[3], card_mask))
    overlay = Image.alpha_composite(overlay, sheen)

    # 外缘清亮高光环
    overlay = apply_3d_bevel_highlights(overlay, c_box, c_rad, top_highlight_alpha=225, bottom_shade_alpha=36, bevel_width=3 * SS)

    # 四颗精工微缩香槟银磁铁（更克制精致，不显突兀圆环）
    mx_l = int(w * 0.112)
    mx_r = int(w * 0.888)
    my_t = int(h * 0.084)
    my_b = int(h * 0.882)
    mr = int(12 * SS)
    for cx, cy in [(mx_l, my_t), (mx_r, my_t), (mx_l, my_b), (mx_r, my_b)]:
        overlay = _draw_neodymium_magnet(overlay, cx, cy, mr)

    return [
        ("pbr_carrier_acrylic_base.webp", downsample(base, tw, th)),
        ("pbr_carrier_acrylic_overlay.webp", downsample(overlay, tw, th)),
    ]


def bake_carrier_ceramic() -> List[Tuple[str, Image.Image]]:
    """
    温润白釉陶瓷雕塑相框 (900 x 1120, 2× 超采样):
    - Card body: x=[0.075..0.925], y=[0.048..0.918], corner r=42px (柔和饱满瓷釉圆角)
    - Photo well: x=[0.160..0.840], y=[0.130..0.835], corner r=14px
    """
    tw, th = 900, 1120
    w, h = tw * SS, th * SS
    c_box = (int(w * 0.075), int(h * 0.048), int(w * 0.925), int(h * 0.918))
    p_box = (int(w * 0.160), int(h * 0.130), int(w * 0.840), int(h * 0.835))
    c_rad, p_rad = 42 * SS, 14 * SS

    # --- BASE ---
    base = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    base = draw_dual_daylight_shadow(
        base, c_box, radius=c_rad,
        contact_dy=7 * SS, contact_blur=10 * SS, contact_alpha=48,
        cast_dx=6 * SS, cast_dy=28 * SS, cast_blur=38 * SS, cast_alpha=36,
        shadow_rgb=(84, 72, 58),
    )

    # 温润暖白瓷釉基体 (#FFFDF9 → #F3ECE0)
    glaze = make_linear_gradient_rgba(
        w, h, hex_rgba("#FFFDF9", 255), hex_rgba("#F2EAE0", 255), angle_deg=148.0
    )
    card_mask = rounded_rect_mask(w, h, c_box, c_rad)
    body = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    body.paste(glaze, (0, 0), card_mask)
    base = Image.alpha_composite(base, body)

    # 陶瓷饱满圆润凸面高光环（左上温润釉光 + 右下柔阴影）
    pillow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    dp = ImageDraw.Draw(pillow)
    dp.rounded_rectangle(
        (c_box[0] + 8 * SS, c_box[1] + 8 * SS, c_box[2] - 8 * SS, c_box[3] - 8 * SS),
        radius=c_rad - 6 * SS,
        outline=(255, 255, 255, 210),
        width=12 * SS,
    )
    pillow = pillow.filter(ImageFilter.GaussianBlur(8 * SS))
    p_grad = make_linear_gradient_rgba(w, h, (255, 255, 255, 255), (255, 255, 255, 20), angle_deg=140.0)
    pillow.putalpha(ImageChops.multiply(ImageChops.multiply(pillow.split()[3], p_grad.split()[3]), card_mask))
    base = Image.alpha_composite(base, pillow)

    base = apply_3d_bevel_highlights(base, c_box, c_rad, top_highlight_alpha=225, bottom_shade_alpha=46, bevel_width=4 * SS)

    # 内凹瓷框窗槽
    well_mask = rounded_rect_mask(w, h, p_box, p_rad)
    base.paste(Image.new("RGBA", (w, h), hex_rgba("#EBE4D8", 255)), (0, 0), well_mask)

    # --- OVERLAY (陶瓷内框弧面沉降阴影 + 柔和釉面反光) ---
    overlay = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    inner_sh = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    dsh = ImageDraw.Draw(inner_sh)
    dsh.rounded_rectangle(
        (p_box[0] - 4 * SS, p_box[1] - 4 * SS, p_box[2] + 4 * SS, p_box[3] + 4 * SS),
        radius=p_rad + 4 * SS,
        outline=(92, 80, 66, 68),
        width=5 * SS,
    )
    inner_sh = inner_sh.filter(ImageFilter.GaussianBlur(3.2 * SS))
    overlay.paste(inner_sh, (0, 0), well_mask)

    # 窗槽下右缘温润陶瓷釉面反光
    rim = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    dr = ImageDraw.Draw(rim)
    dr.rounded_rectangle(p_box, radius=p_rad, outline=(255, 254, 250, 170), width=2 * SS)
    r_grad = make_linear_gradient_rgba(w, h, (255, 255, 255, 0), (255, 255, 255, 255), angle_deg=140.0)
    rim.putalpha(ImageChops.multiply(rim.split()[3], r_grad.split()[3]))
    overlay = Image.alpha_composite(overlay, rim)

    return [
        ("pbr_carrier_ceramic_base.webp", downsample(base, tw, th)),
        ("pbr_carrier_ceramic_overlay.webp", downsample(overlay, tw, th)),
    ]


# =============================================================================
# 4. 模块 2：4×4 精装相册 — Popsa 奶白精装书 + instax UP! 16 格插袋
# =============================================================================

def bake_album_assets() -> List[Tuple[str, Image.Image]]:
    """
    1. pbr_album_hardcover_base.webp (900 x 1400): Popsa 奶白精装硬壳底衬 + 右侧微叠页厚边 + 柔和落影
    2. pbr_album_page_sheet.webp (840 x 1320): 干净明亮奶白书页 (#FAF7F2) + 书脊折痕 + 16 格克制浅暖灰压痕虚框
    3. pbr_album_chrome_rings.webp (240 x 1320): 3 组精致轻柔镀铬活页环
    4. pbr_album_pp_sheen_overlay.webp (840 x 1320): instax UP! 通透 PP 护膜柔和斜向反光
    """
    results: List[Tuple[str, Image.Image]] = []

    # --- 1. Hardcover Base (900 x 1400) ---
    tw, th = 900, 1400
    w, h = tw * SS, th * SS
    cover_box = (int(w * 0.042), int(h * 0.024), int(w * 0.946), int(h * 0.960))
    c_rad = 26 * SS

    hc = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    hc = draw_dual_daylight_shadow(
        hc, cover_box, radius=c_rad,
        contact_dy=6 * SS, contact_blur=9 * SS, contact_alpha=44,
        cast_dx=8 * SS, cast_dy=24 * SS, cast_blur=34 * SS, cast_alpha=34,
        shadow_rgb=(84, 72, 58),
    )

    # 奶白暖亚麻精装封面底衬 (#F3EDE4 → #E7DFD2) + 高频棉麻/细荔枝皮凹凸法线微纹理
    cov_grad = make_linear_gradient_rgba(
        w, h, hex_rgba("#F3EDE4", 255), hex_rgba("#E7DFD2", 255), angle_deg=150.0
    )
    # 叠加高频棉麻织纹 + 细荔枝皮微凹凸明暗法线感
    linen_tile = Image.new("L", (48, 48), 128)
    lpx = linen_tile.load()
    rng_l = random.Random(307)
    for ty in range(48):
        for tx in range(48):
            weave = math.sin(tx * 1.57) * 2.1 + math.sin(ty * 1.57) * 2.1
            pebble = math.sin((tx + ty * 0.7) * 0.9) * math.cos((tx * 0.6 - ty) * 0.9) * 2.4
            jitter = (rng_l.random() - 0.5) * 2.2
            lpx[tx, ty] = clamp255(128.0 + weave + pebble + jitter)
    linen_full = Image.new("L", (w, h))
    for y in range(0, h, 48):
        for x in range(0, w, 48):
            linen_full.paste(linen_tile, (x, y))
    cr_, cg_, cb_, ca_ = cov_grad.split()
    cov_grad = Image.merge(
        "RGBA",
        (
            ImageChops.add(cr_, linen_full, offset=-128),
            ImageChops.add(cg_, linen_full, offset=-128),
            ImageChops.add(cb_, linen_full, offset=-128),
            ca_,
        ),
    )
    cov_grad = add_subtle_paper_grain(cov_grad, strength=2.6, seed=301)
    cov_mask = rounded_rect_mask(w, h, cover_box, c_rad)
    cov_layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    cov_layer.paste(cov_grad, (0, 0), cov_mask)
    hc = Image.alpha_composite(hc, cov_layer)

    # 左侧硬壳书脊精装布纹与柔和折痕暗槽（保留清晰高频亚麻织纹与微法线，彻底消除光滑塑料感）
    sp_x = cover_box[0] + int((cover_box[2] - cover_box[0]) * 0.058)
    spine_cloth = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    # 书脊底色略深于封面以呈现自然圆弧背阴，同时叠加与封面同源的高频亚麻织纹
    spine_tint = make_linear_gradient_rgba(
        w, h, hex_rgba("#EAE2D5", 255), hex_rgba("#DDD3C4", 255), angle_deg=150.0
    )
    sr_, sg_, sb_, sa_ = spine_tint.split()
    spine_tint = Image.merge(
        "RGBA",
        (
            ImageChops.add(sr_, linen_full, offset=-128),
            ImageChops.add(sg_, linen_full, offset=-128),
            ImageChops.add(sb_, linen_full, offset=-128),
            sa_,
        ),
    )
    spine_tint = add_subtle_paper_grain(spine_tint, strength=3.0, seed=313)
    spine_strip_mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(spine_strip_mask).rectangle((cover_box[0], cover_box[1], sp_x, cover_box[3]), fill=255)
    spine_strip_mask = ImageChops.multiply(spine_strip_mask, cov_mask)
    spine_cloth.paste(spine_tint, (0, 0), spine_strip_mask)
    hc = Image.alpha_composite(hc, spine_cloth)

    # 书脊柔和折痕暗槽与微亮折棱（不遮盖布纹肌理）
    hc_spine = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    dhs = ImageDraw.Draw(hc_spine)
    dhs.line((sp_x - 2 * SS, cover_box[1], sp_x - 2 * SS, cover_box[3]), fill=(116, 102, 86, 56), width=3 * SS)
    dhs.line((sp_x + 1 * SS, cover_box[1], sp_x + 1 * SS, cover_box[3]), fill=(92, 78, 64, 92), width=2 * SS)
    dhs.line((sp_x + 4 * SS, cover_box[1], sp_x + 4 * SS, cover_box[3]), fill=(255, 253, 248, 138), width=2 * SS)
    hc_spine = hc_spine.filter(ImageFilter.GaussianBlur(1.6 * SS))
    hc_spine.putalpha(ImageChops.multiply(hc_spine.split()[3], cov_mask))
    hc = Image.alpha_composite(hc, hc_spine)

    hc = apply_3d_bevel_highlights(hc, cover_box, c_rad, top_highlight_alpha=185, bottom_shade_alpha=46, bevel_width=3 * SS)

    # 注：右下丝绸书签带改由 HomePhysicalAlbumGrid.kt 动态层承载以支持翻页/切视图 ±2.5° 弹性微摆

    # 右侧真实 3 层微叠页纸厚层次（Popsa 实体书质感）
    d_hc = ImageDraw.Draw(hc)
    for i, (dx, col) in enumerate([(22 * SS, "#EFEAE0"), (14 * SS, "#F5F1E9"), (6 * SS, "#F9F6F0")]):
        rx0 = int(w * 0.870) + dx - 24 * SS
        ry0 = int(h * 0.040) + i * 2 * SS
        rx1 = int(w * 0.902) + dx
        ry1 = int(h * 0.934) + i * 2 * SS
        d_hc.rounded_rectangle((rx0, ry0, rx1, ry1), radius=14 * SS, fill=hex_rgba(col, 255), outline=hex_rgba("#D6CEC0", 160), width=SS)

    results.append(("pbr_album_hardcover_base.webp", downsample(hc, tw, th)))

    # --- 2. Page Sheet (840 x 1320) ---
    pw, ph = 840, 1320
    sw, sh = pw * SS, ph * SS
    page_box = (0, 0, sw - 1, sh - 1)
    p_rad = 20 * SS

    page = Image.new("RGBA", (sw, sh), (0, 0, 0, 0))
    p_grad = make_linear_gradient_rgba(
        sw, sh, hex_rgba("#FCF9F4", 255), hex_rgba("#F7F3EB", 255), angle_deg=155.0
    )
    p_grad = add_subtle_paper_grain(p_grad, strength=1.8, seed=302)
    p_mask = rounded_rect_mask(sw, sh, page_box, p_rad)
    page.paste(p_grad, (0, 0), p_mask)

    # 左侧精致装订书脊折痕光影（柔和立体不发黑）
    spine_sh = Image.new("RGBA", (sw, sh), (0, 0, 0, 0))
    ds = ImageDraw.Draw(spine_sh)
    spine_x = int(sw * 0.095)
    ds.rectangle((0, 0, spine_x, sh), fill=(168, 156, 140, 26))
    ds.line((spine_x, 0, spine_x, sh), fill=(154, 142, 126, 52), width=2 * SS)
    ds.line((spine_x + 3 * SS, 0, spine_x + 3 * SS, sh), fill=(255, 255, 255, 165), width=2 * SS)
    spine_sh = spine_sh.filter(ImageFilter.GaussianBlur(2.2 * SS))
    spine_sh.putalpha(ImageChops.multiply(spine_sh.split()[3], p_mask))
    page = Image.alpha_composite(page, spine_sh)

    # 左侧 3 组活页环穿孔（强化深色内壁 AO 与穿孔立体遮挡感）
    hole_ao = Image.new("RGBA", (sw, sh), (0, 0, 0, 0))
    dao = ImageDraw.Draw(hole_ao)
    hole_x = int(sw * 0.056)
    hole_r = int(11.5 * SS)
    for gy in (0.19, 0.50, 0.81):
        for dy_frac in (-0.026, 0.026):
            hy = int(sh * (gy + dy_frac))
            dao.ellipse(
                (hole_x - hole_r - 3 * SS, hy - hole_r - 2 * SS, hole_x + hole_r + 4 * SS, hy + hole_r + 4 * SS),
                fill=(78, 66, 54, 72),
            )
    hole_ao = hole_ao.filter(ImageFilter.GaussianBlur(3.2 * SS))
    hole_ao.putalpha(ImageChops.multiply(hole_ao.split()[3], p_mask))
    page = Image.alpha_composite(page, hole_ao)

    dp = ImageDraw.Draw(page)
    for gy in (0.19, 0.50, 0.81):
        for dy_frac in (-0.026, 0.026):
            hy = int(sh * (gy + dy_frac))
            # 纸孔深色内壁 AO 环（加深孔内接触 AO，承接暖香槟金活页环插孔）
            dp.ellipse(
                (hole_x - hole_r, hy - hole_r, hole_x + hole_r, hy + hole_r),
                fill=hex_rgba("#7C6E5E", 255),
                outline=hex_rgba("#6A5D4F", 242),
                width=SS,
            )
            # 内孔深槽（向右偏移形成纸厚内壁立体遮挡）
            inner_r = int(hole_r * 0.76)
            dp.ellipse(
                (hole_x - inner_r + 1 * SS, hy - inner_r + 1 * SS, hole_x + inner_r + 1 * SS, hy + inner_r + 1 * SS),
                fill=hex_rgba("#A89B8B", 255),
            )
            # 纸孔右下半缘反光高光
            dp.arc(
                (hole_x - hole_r - SS, hy - hole_r - SS, hole_x + hole_r + SS, hy + hole_r + SS),
                start=20,
                end=110,
                fill=(255, 253, 248, 175),
                width=SS,
            )

    # 16 格 4×4 物理半透明 PP 透明插袋槽位（微缩左右外边距与列间距以略微拓宽单格风景画幅，与 PbrAssetLayoutSpec 1:1 对齐）
    gx0, gy0, gx1, gy1 = sw * 0.128, sh * 0.052, sw * 0.954, sh * 0.948
    gap_x, gap_y = sw * 0.015, sh * 0.015
    cell_w = (gx1 - gx0 - gap_x * 3) / 4.0
    cell_h = (gy1 - gy0 - gap_y * 3) / 4.0

    pocket_layer = Image.new("RGBA", (sw, sh), (0, 0, 0, 0))
    dpl = ImageDraw.Draw(pocket_layer)

    for row in range(4):
        for col in range(4):
            cx0 = int(round(gx0 + col * (cell_w + gap_x)))
            cy0 = int(round(gy0 + row * (cell_h + gap_y)))
            cx1 = int(round(cx0 + cell_w))
            cy1 = int(round(cy0 + cell_h))
            prad = 7 * SS

            # 1. 半透明 PP 膜贴合纸面后的极柔和冷暖微光底（移除逐格重复斜向反光，交由全页统一 35° PP 护膜层承担）
            dpl.rounded_rectangle(
                (cx0, cy0, cx1, cy1),
                radius=prad,
                fill=(242, 238, 230, 168),
                outline=(216, 209, 198, 140),
                width=SS,
            )
            # 2. PP 袋顶部插口微高光线 + 底部极浅热压压痕边
            dpl.line(
                (cx0 + prad, cy0 + 2 * SS, cx1 - prad, cy0 + 2 * SS),
                fill=(255, 254, 251, 205),
                width=SS + 1,
            )
            dpl.line(
                (cx0 + prad, cy1 - 2 * SS, cx1 - prad, cy1 - 2 * SS),
                fill=(204, 196, 184, 128),
                width=SS,
            )

            # 3. 四角极浅超声波热压焊点 / 压痕微点
            w_pad = 6 * SS
            wr = 2 * SS
            for wx, wy in [
                (cx0 + w_pad, cy0 + w_pad),
                (cx1 - w_pad, cy0 + w_pad),
                (cx0 + w_pad, cy1 - w_pad),
                (cx1 - w_pad, cy1 - w_pad),
            ]:
                dpl.ellipse((wx - wr, wy - wr, wx + wr, wy + wr), fill=(198, 190, 178, 114))
                dpl.ellipse((wx - wr + SS, wy - wr + SS, wx + wr, wy + wr), fill=(255, 254, 251, 126))

    page = Image.alpha_composite(page, pocket_layer)

    page = apply_3d_bevel_highlights(page, page_box, p_rad, top_highlight_alpha=180, bottom_shade_alpha=28, bevel_width=2 * SS)
    results.append(("pbr_album_page_sheet.webp", downsample(page, pw, ph)))

    # --- 3. True 3D Curved Brushed Warm-Champagne / Titanium Twin Rings (240 x 1320) ---
    # 精准几何校正：
    # - 书页穿孔中心在 page_sheet 的 x = 0.056 * pageW；
    # - HomePhysicalAlbumGrid 中环图宽 ringsW = pageW * (240/840)，左偏 0.28 * ringsW；
    # - 因此穿孔洞心严格位于环图 u = 0.28 + 0.056 * (840 / 240) = 0.476！
    # - 左外弧微收贴近硬壳边沿（u = 0.205），右端收口精准锚定并裁切插入纸孔洞心内部（u <= 0.492），
    #   绝对不越过纸孔悬停在右侧白纸上；材质统一为与声波徽章同源的拉丝暖雾香槟金/钛金。
    rw, rh = 240, 1320
    rsw, rsh = rw * SS, rh * SS
    rings = Image.new("RGBA", (rsw, rsh), (0, 0, 0, 0))
    ring_sh = Image.new("RGBA", (rsw, rsh), (0, 0, 0, 0))
    drs = ImageDraw.Draw(ring_sh)

    hole_center_u = 0.476
    ring_clip_right_x = int(rsw * (hole_center_u + 0.016))  # 严格位于纸孔内缘左侧，杜绝任何像素越过纸孔

    def _ring_arc_points(rx0: float, rx1: float, cy: float, arch_lift: float, y_offset: float = 0.0, steps: int = 24) -> List[Tuple[float, float]]:
        pts: List[Tuple[float, float]] = []
        for s in range(steps + 1):
            t = s / float(steps)
            px_val = rx0 + (rx1 - rx0) * t
            # 非对称 3D 拱弧：左端贴合硬壳外沿弧起，中段形成 3D 拱峰，右端向下弯折精准扎入纸孔洞心
            arch = math.sin(math.pow(t, 0.80) * math.pi) * arch_lift
            plunge = (t * t) * 4.0 * SS
            py_val = cy - arch + plunge + y_offset
            pts.append((px_val, py_val))
        return pts

    for gy in (0.19, 0.50, 0.81):
        for dy_frac in (-0.026, 0.026):
            cy = float(rsh * (gy + dy_frac))
            rx0, rx1 = float(rsw * 0.205), float(rsw * hole_center_u)
            thick = int(9.5 * SS)
            # 弧形环下方的暖调柔和落影
            sh_pts = _ring_arc_points(rx0 + 3 * SS, rx1 + 1 * SS, cy + 8 * SS, arch_lift=6.8 * SS)
            drs.line(sh_pts, fill=(64, 52, 40, 66), width=thick, joint="curve")
            # 右端伸入纸孔洞心处的强化接触 AO 阴影（严格收束于纸孔内部）
            hole_y = cy + 3.2 * SS
            drs.ellipse(
                (rx1 - 8 * SS, hole_y - thick * 0.65, rx1 + 5 * SS, hole_y + thick * 0.72),
                fill=(42, 34, 26, 172),
            )
    ring_sh = ring_sh.filter(ImageFilter.GaussianBlur(3.8 * SS))
    rings = Image.alpha_composite(rings, ring_sh)

    # 绘制 3D 弧形拉丝暖雾香槟金/钛金金属管（与声波徽章同源色温）
    tube_layer = Image.new("RGBA", (rsw, rsh), (0, 0, 0, 0))
    dr = ImageDraw.Draw(tube_layer)
    for gy in (0.19, 0.50, 0.81):
        for dy_frac in (-0.026, 0.026):
            cy = float(rsh * (gy + dy_frac))
            rx0, rx1 = float(rsw * 0.205), float(rsw * hole_center_u)
            thick = int(9.5 * SS)
            arch_lift = 9.5 * SS

            # 1. 底层拉丝暖雾香槟钛金基底弧管 (#D5C3A8)
            base_pts = _ring_arc_points(rx0, rx1, cy, arch_lift=arch_lift)
            dr.line(base_pts, fill=hex_rgba("#D5C3A8", 255), width=thick, joint="curve")
            # 左端柔和圆弧包边（贴合硬壳边沿绕向书背）
            lx, ly = base_pts[0]
            dr.ellipse((lx - thick * 0.48, ly - thick * 0.48, lx + thick * 0.48, ly + thick * 0.48), fill=hex_rgba("#C8B496", 255))

            # 2. 上半段暖香槟柔亮反射带 (#F2E6D2)
            hi_pts = _ring_arc_points(rx0 + 2 * SS, rx1 - 1 * SS, cy, arch_lift=arch_lift, y_offset=-1.7 * SS)
            dr.line(hi_pts, fill=hex_rgba("#F2E6D2", 255), width=int(thick * 0.54), joint="curve")

            # 3. 顶部锐利镜面暖白香槟高光丝 (#FFFDF8)
            spec_pts = _ring_arc_points(rx0 + 4 * SS, rx1 - 3 * SS, cy, arch_lift=arch_lift, y_offset=-2.8 * SS)
            dr.line(spec_pts, fill=(255, 253, 248, 248), width=max(2, int(2.0 * SS)), joint="curve")

            # 4. 中腹深暖青铜钛金环境反射暗带 (#6F5D48) — 赋予真实金属弯管圆柱体积感
            dark_pts = _ring_arc_points(rx0 + 2 * SS, rx1, cy, arch_lift=arch_lift, y_offset=1.9 * SS)
            dr.line(dark_pts, fill=hex_rgba("#6F5D48", 220), width=max(2, int(2.2 * SS)), joint="curve")

            # 5. 下缘二次暖香槟金漫反光带 (#DECAA9)
            bounce_pts = _ring_arc_points(rx0 + 3 * SS, rx1 - 2 * SS, cy, arch_lift=arch_lift, y_offset=3.4 * SS)
            dr.line(bounce_pts, fill=hex_rgba("#DECAA9", 210), width=max(2, int(1.5 * SS)), joint="curve")

            # 6. 右端弯折扎入纸孔洞心的深压暗收口 AO
            ex, ey = base_pts[-1]
            dr.ellipse(
                (ex - 5 * SS, ey - thick * 0.46, ex + 2 * SS, ey + thick * 0.46),
                fill=(52, 42, 32, 185),
            )

    # 严格裁切右侧收口，确保活页环在纸孔洞心内部终止，绝对不越过纸孔悬停在右侧白纸上
    plunge_clip = Image.new("L", (rsw, rsh), 0)
    ImageDraw.Draw(plunge_clip).rectangle((0, 0, ring_clip_right_x, rsh), fill=255)
    plunge_clip = plunge_clip.filter(ImageFilter.GaussianBlur(0.8 * SS))
    tube_layer.putalpha(ImageChops.multiply(tube_layer.split()[3], plunge_clip))
    rings = Image.alpha_composite(rings, tube_layer)
    results.append(("pbr_album_chrome_rings.webp", downsample(rings, rw, rh)))

    # --- 4. Unified 35° Full-Page PP Protective Sleeve Sheen Overlay (840 x 1320) ---
    # 覆盖整个 4×4 活页插袋层的统一 35° 斜向透明 PP 薄膜柔和环境反光（有照与空槽共享同一片连续膜面）
    sheen = Image.new("RGBA", (sw, sh), (0, 0, 0, 0))
    dsh = ImageDraw.Draw(sheen)
    # 主 35° 斜向广角窗影柔光带（从左上偏中斜贯至右下）
    dsh.polygon(
        [
            (int(sw * 0.14), int(sh * 0.04)),
            (int(sw * 0.48), int(sh * 0.04)),
            (int(sw * 0.16), int(sh * 0.56)),
            (int(sw * 0.06), int(sh * 0.42)),
        ],
        fill=(255, 254, 252, 42),
    )
    # 次 35° 平行柔和反光折痕带（横跨中下部有照与空槽区域）
    dsh.polygon(
        [
            (int(sw * 0.62), int(sh * 0.08)),
            (int(sw * 0.96), int(sh * 0.08)),
            (int(sw * 0.42), int(sh * 0.96)),
            (int(sw * 0.22), int(sh * 0.96)),
        ],
        fill=(255, 254, 252, 30),
    )
    # 细微 35° 边缘亮丝（增强高透薄膜轻盈存在感）
    dsh.line(
        (int(sw * 0.54), int(sh * 0.05), int(sw * 0.12), int(sh * 0.72)),
        fill=(255, 255, 255, 28),
        width=8 * SS,
    )
    sheen = sheen.filter(ImageFilter.GaussianBlur(26 * SS))
    # 精准限制在 4×4 插袋覆盖区及书页圆角内
    pocket_sheet_mask = rounded_rect_mask(
        sw, sh, (int(sw * 0.118), int(sh * 0.042), int(sw * 0.962), int(sh * 0.958)), 12 * SS
    )
    sheen.putalpha(ImageChops.multiply(ImageChops.multiply(sheen.split()[3], p_mask), pocket_sheet_mask))
    results.append(("pbr_album_pp_sheen_overlay.webp", downsample(sheen, pw, ph)))

    return results


# =============================================================================
# 5. 模块 3：系统相册选取抽屉外壳 (900 x 1200) — Popsa 亮色奶白面板
# =============================================================================

def bake_lightbox_tray() -> Tuple[str, Image.Image]:
    """
    细腻磨砂亚克力看片灯箱托盘 (#FCF9F4 → #F4F0E8)：
    顶部微透明折射高光边 + 细腻磨砂亚克力微粒 + 底部厚亚克力透光唇边 + 柔和底部落影。
    """
    tw, th = 900, 1200
    w, h = tw * SS, th * SS
    rad = 36 * SS
    # 底部留出阴影空间
    box = (0, -rad, w - 1, h - 38 * SS)

    out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    # 柔和底部落影
    sh = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(sh).rounded_rectangle(
        (4 * SS, 0, w - 4 * SS, h - 24 * SS),
        radius=rad,
        fill=(68, 60, 50, 44),
    )
    sh = sh.filter(ImageFilter.GaussianBlur(18 * SS))
    sh = apply_edge_cosine_feather_mask(sh, feather_fraction=0.12, edges=("bottom",))
    out = Image.alpha_composite(out, sh)

    # 细腻磨砂亚克力灯箱漫射面板 (#FCF9F4 → #F5F1EA) + 细腻磨砂颗粒
    panel = make_vertical_gradient(w, h, hex_rgb("#FCF9F4"), hex_rgb("#F4F0E8")).convert("RGBA")
    panel = add_subtle_paper_grain(panel, strength=2.6, seed=355)
    mask = rounded_rect_mask(w, h, box, rad)
    layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    layer.paste(panel, (0, 0), mask)
    out = Image.alpha_composite(out, layer)

    # 顶部微透明亚克力折射高光边（灯箱漫射柔光透出感）
    top_refract = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    dtr = ImageDraw.Draw(top_refract)
    dtr.rectangle((0, 0, w, 18 * SS), fill=(255, 255, 253, 96))
    dtr.line((0, 4 * SS, w, 4 * SS), fill=(255, 255, 255, 190), width=2 * SS)
    top_refract = top_refract.filter(ImageFilter.GaussianBlur(3.2 * SS))
    top_refract.putalpha(ImageChops.multiply(top_refract.split()[3], mask))
    out = Image.alpha_composite(out, top_refract)

    # 底部净化：彻底移除 3 道冷灰横条，改为纯净奶白磨砂亚克力底面 + 仅 1 道极克制 1px 暖白内折射微高光
    inner_refract = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(inner_refract).rounded_rectangle(
        (1 * SS, -rad, w - 2 * SS, box[3] - 1 * SS),
        radius=rad - 1 * SS,
        outline=(255, 254, 251, 138),
        width=1 * SS,
    )
    # 仅保留底缘附近 1px 暖白内折射微高光，让居中内凹拉手独立落于纯净奶白唇边
    bot_refract_strip = Image.new("L", (1, h), 0)
    brpx = bot_refract_strip.load()
    br_start = max(0, box[3] - rad - 8 * SS)
    for y_idx in range(br_start, min(h, box[3] + 1)):
        t = (box[3] - y_idx) / max(float(box[3] - br_start), 1.0)
        brpx[0, y_idx] = clamp255(255.0 * math.pow(1.0 - t, 1.4))
    inner_refract.putalpha(
        ImageChops.multiply(
            ImageChops.multiply(inner_refract.split()[3], bot_refract_strip.resize((w, h), Image.Resampling.NEAREST)),
            mask,
        )
    )
    out = Image.alpha_composite(out, inner_refract)

    return "pbr_lightbox_tray.webp", downsample(out, tw, th)


# =============================================================================
# 6. 模块 4：详情页背面棉纸明信片 (900 x 1320) — Fomz #8 + Retro #3
# =============================================================================

def bake_postcard_linen_back() -> Tuple[str, Image.Image]:
    """
    温润奶白棉纸净版明信片 (900 x 1120，与正面拍立得严格 1:1 等高锚点对齐)：
    - 细腻冷压棉纸肌理
    - 上半书写区精致柔和横线 (#E4DBD0，严格对齐 28dp 衬线体书写基线)
    - 右上角淡雅复古邮戳圆环（100% 无遮挡完整展示）
    - 通透双层日光软影
    """
    tw, th = 900, 1120
    w, h = tw * SS, th * SS
    c_box = (int(w * 0.045), int(h * 0.028), int(w * 0.955), int(h * 0.956))
    c_rad = 26 * SS

    out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    out = draw_dual_daylight_shadow(
        out, c_box, radius=c_rad,
        contact_dy=6 * SS, contact_blur=9 * SS, contact_alpha=44,
        cast_dx=6 * SS, cast_dy=24 * SS, cast_blur=34 * SS, cast_alpha=34,
        shadow_rgb=(82, 70, 56),
    )

    # 温润奶白棉纸底 (#FCF9F4 → #F7F2E9) + 冷压棉纸微颗粒
    paper = make_linear_gradient_rgba(
        w, h, hex_rgba("#FCF9F4", 255), hex_rgba("#F7F2E9", 255), angle_deg=155.0
    )
    paper = add_subtle_paper_grain(paper, strength=3.4, seed=401)
    mask = rounded_rect_mask(w, h, c_box, c_rad)
    body = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    body.paste(paper, (0, 0), mask)
    out = Image.alpha_composite(out, body)

    d = ImageDraw.Draw(out)

    # 上半区精致横线书写区（5 条活版凹压 Letterpress 信线：主压痕线 + 清晰 0.5px 暖白压凹高光，与 PbrAssetLayoutSpec 1:1 对齐）
    line_x0, line_x1 = int(w * 0.115), int(w * 0.885)
    for i in range(5):
        ly = int(h * (0.220 + i * 0.0635))
        d.line((line_x0, ly, line_x1, ly), fill=hex_rgba("#D4C7B7", 204), width=SS + 1)
        # 活版凹压 0.5px（2× 超采样下 1px）高清晰暖白压凹高光
        d.line((line_x0, ly + SS + 1, line_x1, ly + SS + 1), fill=(255, 255, 252, 248), width=1)

    # 右上留白区完整复古邮戳圆环 + 微型压印刻字（POST XIANGSU MEMOIR）与细密波纹邮线（暖棕灰墨色浓度 +15% + 橡胶印章不均印泥颗粒质感）
    pm_cx, pm_cy = int(w * 0.805), int(h * 0.108)
    pm_col = hex_rgba("#A69177", 154)
    pm_ink_soft = hex_rgba("#A08C73", 134)
    stamp_layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ds_stamp = ImageDraw.Draw(stamp_layer)
    ds_stamp.ellipse((pm_cx - 46 * SS, pm_cy - 46 * SS, pm_cx + 46 * SS, pm_cy + 46 * SS), outline=pm_col, width=2 * SS)
    ds_stamp.ellipse((pm_cx - 35 * SS, pm_cy - 35 * SS, pm_cx + 35 * SS, pm_cy + 35 * SS), outline=pm_col, width=SS)
    # 邮戳中央双细横杠与微型压印刻字（POST / XIANGSU / MEMOIR）
    ds_stamp.line((pm_cx - 31 * SS, pm_cy - 11 * SS, pm_cx + 31 * SS, pm_cy - 11 * SS), fill=pm_ink_soft, width=SS)
    ds_stamp.line((pm_cx - 31 * SS, pm_cy + 11 * SS, pm_cx + 31 * SS, pm_cy + 11 * SS), fill=pm_ink_soft, width=SS)

    def _load_stamp_font(px_size: int) -> ImageFont.ImageFont:
        for font_path in (
            "/usr/share/fonts/truetype/dejavu/DejaVuSerif.ttf",
            "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
            "/usr/share/fonts/truetype/liberation/LiberationSerif-Regular.ttf",
        ):
            if Path(font_path).is_file():
                try:
                    return ImageFont.truetype(font_path, px_size)
                except OSError:
                    pass
        return ImageFont.load_default()

    font_main = _load_stamp_font(9 * SS)
    font_sub = _load_stamp_font(7 * SS)
    ds_stamp.text((pm_cx, pm_cy), "XIANGSU", fill=hex_rgba("#99846B", 152), font=font_main, anchor="mm")
    ds_stamp.text((pm_cx, pm_cy - 22 * SS), "POST", fill=hex_rgba("#A28D74", 134), font=font_sub, anchor="mm")
    ds_stamp.text((pm_cx, pm_cy + 22 * SS), "MEMOIR", fill=hex_rgba("#A28D74", 128), font=font_sub, anchor="mm")
    for sx in (-39 * SS, 39 * SS):
        ds_stamp.ellipse((pm_cx + sx - 2 * SS, pm_cy - 2 * SS, pm_cx + sx + 2 * SS, pm_cy + 2 * SS), fill=pm_ink_soft)

    # 三条细密正弦波纹邮戳消邮线
    for k in (-1, 0, 1):
        base_y = pm_cy + k * 11 * SS
        pts: List[Tuple[int, int]] = []
        for step in range(25):
            t = step / 24.0
            wx = int(pm_cx - 98 * SS + t * 48 * SS)
            wy = int(base_y + math.sin(t * math.pi * 4.0) * 2.4 * SS)
            pts.append((wx, wy))
        ds_stamp.line(pts, fill=hex_rgba("#AA967C", 120), width=SS + 1, joint="curve")

    # 橡胶印章不均印泥颗粒肌理（真实手工盖章纤维吸墨 + 轻微露白斑点）
    ink_tile = Image.new("L", (64, 64), 220)
    rng_ink = random.Random(419)
    ipx = ink_tile.load()
    for ty in range(64):
        for tx in range(64):
            grain = (rng_ink.random() - 0.5) * 86.0
            pinhole = -62.0 if rng_ink.random() < 0.065 else 0.0
            mottle = 208.0 + math.sin(tx * 0.45 + ty * 0.31) * 28.0 + grain + pinhole
            ipx[tx, ty] = clamp255(max(108.0, min(255.0, mottle)))
    ink_tile = ink_tile.filter(ImageFilter.GaussianBlur(0.55))
    ink_mask = Image.new("L", (w, h), 255)
    sx0, sy0 = max(0, pm_cx - 110 * SS), max(0, pm_cy - 60 * SS)
    sx1, sy1 = min(w, pm_cx + 60 * SS), min(h, pm_cy + 60 * SS)
    for y in range(sy0, sy1, 64):
        for x in range(sx0, sx1, 64):
            ink_mask.paste(ink_tile, (x, y))
    sr, sg, sb, sa = stamp_layer.split()
    stamp_layer = Image.merge("RGBA", (sr, sg, sb, ImageChops.multiply(sa, ink_mask)))
    out = Image.alpha_composite(out, stamp_layer)

    out = apply_3d_bevel_highlights(out, c_box, c_rad, top_highlight_alpha=215, bottom_shade_alpha=42, bevel_width=3 * SS)
    return "pbr_postcard_linen_back.webp", downsample(out, tw, th)


# =============================================================================
# 7. 模块 4：MD Vinyl 留声机 + 独立分层 3D 唱臂 + TP-7 喷砂铝物理双态按键
# =============================================================================

def bake_mdvinyl_and_tp7_assets() -> List[Tuple[str, Image.Image]]:
    """
    1. pbr_tp7_chassis.webp (960 x 440): MD Vinyl 亮色奶白精工留声机底座（左圆盘凹槽 + 右上唱臂枢轴座 + 右下 TP-7 齐平键槽）
    2. pbr_tp7_platter.webp (384 x 384): MD Vinyl 高精度黑胶旋转唱盘（同心微纹 + 对称扇面高光 + 中心暖白/朱红唱片贴标 + 镀铬主轴）
    3. pbr_mdvinyl_tonearm.webp (200 x 360): 独立分层 3D 唱臂（枢轴在 (100, 60)，可随播放/录音平滑旋转落针）
    4. pbr_tp7_key_{rec,play,stop}_{up,down}.webp (148 x 124): TP-7 齐平喷砂铝物理双态按键
    """
    results: List[Tuple[str, Image.Image]] = []

    # --- 1. MD Vinyl Bright Cream Plinth Chassis (960 x 440) ---
    tw, th = 960, 440
    w, h = tw * SS, th * SS
    c_box = (int(w * 0.020), int(h * 0.042), int(w * 0.980), int(h * 0.928))
    c_rad = 32 * SS

    ch = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ch = draw_dual_daylight_shadow(
        ch, c_box, radius=c_rad,
        contact_dy=4 * SS, contact_blur=7 * SS, contact_alpha=46,
        cast_dx=4 * SS, cast_dy=14 * SS, cast_blur=20 * SS, cast_alpha=32,
        shadow_rgb=(78, 68, 56),
    )

    # 喷砂阳极氧化铝雕塑底座 (#F6F2EA → #E6DFD2) + 3% 细腻喷砂阳极氧化铝双频微颗粒与 R 角顶部高光
    deck_grad = make_linear_gradient_rgba(
        w, h, hex_rgba("#F6F2EA", 255), hex_rgba("#E6DFD2", 255), angle_deg=150.0
    )
    deck_grad = add_subtle_paper_grain(deck_grad, strength=5.4, seed=501)
    bead_fine = add_subtle_paper_grain(
        Image.new("RGBA", (w // 2, h // 2), (128, 128, 128, 255)),
        strength=2.2,
        seed=509,
    ).resize((w, h), Image.Resampling.BILINEAR)
    dr_, dg_, db_, da_ = deck_grad.split()
    bf = bead_fine.split()[0]
    deck_grad = Image.merge(
        "RGBA",
        (
            ImageChops.add(dr_, bf, offset=-128),
            ImageChops.add(dg_, bf, offset=-128),
            ImageChops.add(db_, bf, offset=-128),
            da_,
        ),
    )
    deck_mask = rounded_rect_mask(w, h, c_box, c_rad)
    deck_layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    deck_layer.paste(deck_grad, (0, 0), deck_mask)
    ch = Image.alpha_composite(ch, deck_layer)
    # R 角顶部强金属倒角高光 + 右下厚重阳极铝底边
    ch = apply_3d_bevel_highlights(ch, c_box, c_rad, top_highlight_alpha=245, bottom_shade_alpha=62, bevel_width=4 * SS)
    top_rim = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(top_rim).rounded_rectangle(
        (c_box[0] + 2 * SS, c_box[1] + 2 * SS, c_box[2] - 2 * SS, c_box[1] + 10 * SS),
        radius=c_rad - 2 * SS,
        fill=(255, 254, 250, 72),
    )
    top_rim = top_rim.filter(ImageFilter.GaussianBlur(2.2 * SS))
    top_rim.putalpha(ImageChops.multiply(top_rim.split()[3], deck_mask))
    ch = Image.alpha_composite(ch, top_rim)

    d = ImageDraw.Draw(ch)

    # 左侧圆形黑胶唱盘沉降井（精确对齐 center=(0.245, 0.49), diameter=0.775*H）
    pcx = int(w * 0.245)
    pcy = int(h * 0.490)
    pr = int(h * 0.775 * 0.5 + 8 * SS)
    # 沉降井柔影
    d.ellipse((pcx - pr, pcy - pr, pcx + pr, pcy + pr), fill=hex_rgba("#DDD6C9", 255), outline=hex_rgba("#C8BFB0", 220), width=2 * SS)
    d.ellipse((pcx - pr + 3 * SS, pcy - pr + 3 * SS, pcx + pr - 3 * SS, pcy + pr - 3 * SS), fill=hex_rgba("#D2C9BA", 255))
    # 右下井缘高光
    well_hi = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(well_hi).ellipse((pcx - pr, pcy - pr, pcx + pr, pcy + pr), outline=(255, 255, 255, 205), width=2 * SS)
    wh_grad = make_linear_gradient_rgba(w, h, (255, 255, 255, 0), (255, 255, 255, 255), angle_deg=135.0)
    well_hi.putalpha(ImageChops.multiply(well_hi.split()[3], wh_grad.split()[3]))
    ch = Image.alpha_composite(ch, well_hi)

    # 中右上精致唱臂枢轴凹槽（CNC 多环立体轴座）
    d = ImageDraw.Draw(ch)
    ax, ay = int(w * 0.425), int(h * 0.255)
    d.rounded_rectangle(
        (ax - 24 * SS, ay - 26 * SS, ax + 24 * SS, ay + 44 * SS),
        radius=24 * SS,
        fill=hex_rgba("#E4DDD0", 255),
        outline=hex_rgba("#C7BEB0", 205),
        width=2 * SS,
    )
    d.ellipse((ax - 16 * SS, ay - 16 * SS, ax + 16 * SS, ay + 16 * SS), fill=hex_rgba("#CEC6B8", 255), outline=(255, 254, 250, 185), width=2 * SS)
    d.ellipse((ax - 9 * SS, ay - 9 * SS, ax + 9 * SS, ay + 9 * SS), fill=hex_rgba("#ABA294", 255))

    # 右上状态屏：2dp 内凹微绿/暖灰液晶玻璃盖板 + 极淡斜角玻璃反光
    ox0, oy0, ox1, oy1 = int(w * 0.495), int(h * 0.145), int(w * 0.938), int(h * 0.495)
    lcd_rad = 14 * SS
    lcd_box = (ox0, oy0, ox1, oy1)
    lcd_mask = rounded_rect_mask(w, h, lcd_box, lcd_rad)
    # 微绿/暖灰复古液晶底色 (#DFE3DA → #D2D8CC)
    lcd_grad = make_linear_gradient_rgba(w, h, hex_rgba("#E0E4DB", 255), hex_rgba("#D1D7CB", 255), angle_deg=152.0)
    lcd_layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    lcd_layer.paste(lcd_grad, (0, 0), lcd_mask)
    ch = Image.alpha_composite(ch, lcd_layer)
    # 2dp 物理内凹顶/左阴影
    lcd_sh = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(lcd_sh).rounded_rectangle(
        (ox0 - 1 * SS, oy0 - 1 * SS, ox1 + 3 * SS, oy1 + 3 * SS),
        radius=lcd_rad + 2 * SS,
        outline=(74, 78, 68, 112),
        width=5 * SS,
    )
    lcd_sh = lcd_sh.filter(ImageFilter.GaussianBlur(2.6 * SS))
    lcd_sh.putalpha(ImageChops.multiply(lcd_sh.split()[3], lcd_mask))
    ch = Image.alpha_composite(ch, lcd_sh)
    # 极淡斜角玻璃盖板反光
    lcd_glare = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    lw_px = ox1 - ox0
    lh_px = oy1 - oy0
    ImageDraw.Draw(lcd_glare).polygon(
        [
            (ox0 + int(lw_px * 0.06), oy0),
            (ox0 + int(lw_px * 0.44), oy0),
            (ox0 + int(lw_px * 0.20), oy1),
            (ox0, oy1),
        ],
        fill=(255, 255, 252, 46),
    )
    lcd_glare = lcd_glare.filter(ImageFilter.GaussianBlur(5 * SS))
    lcd_glare.putalpha(ImageChops.multiply(lcd_glare.split()[3], lcd_mask))
    ch = Image.alpha_composite(ch, lcd_glare)
    # 液晶窗外框微倒角（下右缘亮线 + 细描边）
    d = ImageDraw.Draw(ch)
    d.rounded_rectangle(lcd_box, radius=lcd_rad, outline=hex_rgba("#BEB8AA", 195), width=2 * SS)
    d.line((ox0 + lcd_rad, oy1 + SS, ox1 - lcd_rad, oy1 + SS), fill=(255, 254, 250, 175), width=SS)

    # 右下 TP-7 三颗物理按键齐平凹槽（加深内槽阴影层次）
    kx0, ky0, kx1, ky1 = int(w * 0.492), int(h * 0.575), int(w * 0.940), int(h * 0.878)
    d.rounded_rectangle((kx0, ky0, kx1, ky1), radius=16 * SS, fill=hex_rgba("#D4CCC0", 255), outline=hex_rgba("#C2B9AA", 205), width=2 * SS)
    d.line((kx0 + 16 * SS, ky1 + SS, kx1 - 16 * SS, ky1 + SS), fill=(255, 254, 250, 175), width=SS)

    results.append(("pbr_tp7_chassis.webp", downsample(ch, tw, th)))

    # --- 2. MD Vinyl High-Precision Black Vinyl Platter (384 x 384) ---
    ptw = 384
    ps = ptw * SS
    cx = cy = ps * 0.5
    outer_r = ps * 0.472
    vinyl_r = ps * 0.448
    label_r = ps * 0.190
    spindle_r = ps * 0.028

    platter = Image.new("RGBA", (ps, ps), (0, 0, 0, 0))
    px = platter.load()

    # 逐像素渲染高精度黑胶同心微纹 + 双对称扇面光学高光（对标 mdvinyl_07_light_vinyl.jpg）
    for y in range(ps):
        dy = y - cy
        for x in range(ps):
            dx = x - cx
            r = math.hypot(dx, dy)
            if r > outer_r + 1.5:
                continue

            if r > vinyl_r:
                # 外圈拉丝铝转盘环（同心车削微纹 + 阶梯倒角高光）
                edge_a = clamp255(255.0 * max(0.0, min(1.0, (outer_r + 1.0 - r) / 2.0)))
                ang = math.atan2(dy, dx)
                rim_hi = 0.5 + 0.5 * math.cos(ang * 2.0 + 0.78)
                rim_brush = math.sin(r * 2.2) * 5.0
                bevel_boost = 18.0 if (outer_r - r) < 2.2 * SS else (
                    -16.0 if (r - vinyl_r) < 1.8 * SS else 0.0
                )
                v = 196.0 + 42.0 * rim_hi + rim_brush + bevel_boost
                px[x, y] = (clamp255(v), clamp255(v - 1), clamp255(v - 3), edge_a)
            elif r > label_r * 1.11:
                # 黑胶唱片沟槽区：深缎面黑胶 + 多频同心微纹 + 2 道极细同心哑光音轨分隔带 + 经典对角双扇面高光
                ang = math.atan2(dy, dx)
                # 双对称 45° 高光扇面反光（左上与右下高光扇，对比度强化约 30%）
                aniso = math.pow(abs(math.cos(ang * 2.0 - 0.88)), 4.5)
                secondary = math.pow(abs(math.cos(ang * 2.0 + 0.65)), 9.0) * 0.38
                # 高频同心微纹
                groove = 0.5 + 0.5 * math.sin(r * 0.92) * 0.6 + 0.25 * math.sin(r * 0.28 + 1.1)
                # 2 道极细同心哑光音轨分隔带（死蜡静音带）
                rn = (r - label_r * 1.11) / max(vinyl_r - label_r * 1.11, 1.0)
                is_divider = (0.335 < rn < 0.362) or (0.675 < rn < 0.702)
                if is_divider:
                    track_band = 0.22
                    groove_mod = 0.15
                    divider_matte = 4.5
                else:
                    track_band = 1.0
                    groove_mod = 1.0
                    divider_matte = 0.0
                spec = (aniso * 78.0 + secondary * 36.0) * (0.55 + 0.45 * groove * groove_mod) * track_band
                # 唱片外缘轻微倒角提亮
                rim_boost = 20.0 * max(0.0, 1.0 - (vinyl_r - r) / (5.0 * SS))
                base_v = 23.0 + groove * 8.0 * groove_mod + spec + rim_boost + divider_matte
                px[x, y] = (clamp255(base_v), clamp255(base_v + 0.5), clamp255(base_v + 2.5), 255)
            elif r > label_r:
                # 盘芯外圈径向拉丝铝环（Radial Brushed Aluminum Hub Ring）
                ang = math.atan2(dy, dx)
                radial_brush = math.sin(ang * 64.0) * 6.5 + math.sin(ang * 128.0 + r * 0.25) * 3.5
                hub_aniso = 0.5 + 0.5 * math.cos(ang * 2.0 - 0.72)
                hub_bevel = -22.0 if (r - label_r) < 1.8 * SS else (
                    -18.0 if (label_r * 1.11 - r) < 1.6 * SS else 0.0
                )
                hv = 178.0 + 44.0 * hub_aniso + radial_brush + hub_bevel
                px[x, y] = (clamp255(hv), clamp255(hv - 1.5), clamp255(hv - 4.0), 255)
            elif r > spindle_r:
                # 中心精致唱片贴标（奶白暖米 + 朱红装饰环，旋转时视觉辨识度极佳）
                rn = r / label_r
                ang = math.atan2(dy, dx)
                if rn > 0.92:
                    # 贴标外缘深凹细边
                    px[x, y] = (46, 42, 38, 255)
                elif 0.76 < rn < 0.84:
                    # 朱红细环
                    px[x, y] = (218, 72, 48, 255)
                else:
                    # 奶白暖纸贴标 + 一枚旋转方向小定位标，让 60fps 旋转肉眼清晰可见
                    dot_x = cx + label_r * 0.52
                    dot_y = cy
                    if math.hypot(x - dot_x, y - dot_y) < 5.5 * SS:
                        px[x, y] = (218, 72, 48, 255)
                    else:
                        sh = 248.0 - 10.0 * (dy / label_r)
                        px[x, y] = (clamp255(sh), clamp255(sh - 4), clamp255(sh - 11), 255)
            else:
                # 中心镀铬主轴
                ang = math.atan2(dy, dx)
                v = 188 + 56 * math.cos(ang + 0.8)
                px[x, y] = (clamp255(v), clamp255(v), clamp255(v + 4), 255)

    results.append(("pbr_tp7_platter.webp", downsample(platter, ptw, ptw)))

    # --- 3. MD Vinyl Independent 3D Layered Tonearm (200 x 360) ---
    # 枢轴中心锚定在 (0.50, 0.18)，垂直向下微倾，Compose 用 TransformOrigin(0.5f, 0.18f) + rotationZ 摆动落针！
    atw, ath = 200, 360
    aw, ah = atw * SS, ath * SS
    arm_canvas = Image.new("RGBA", (aw, ah), (0, 0, 0, 0))
    pvx, pvy = int(aw * 0.50), int(ah * 0.18)
    head_x, head_y = int(aw * 0.44), int(ah * 0.80)

    # 先绘制唱臂双层立体落影（远距柔影 + 紧贴接触影）
    arm_sh = Image.new("RGBA", (aw, ah), (0, 0, 0, 0))
    dsh = ImageDraw.Draw(arm_sh)
    sdx, sdy = 8 * SS, 12 * SS
    dsh.ellipse((pvx - 28 * SS + sdx, pvy - 28 * SS + sdy, pvx + 28 * SS + sdx, pvy + 28 * SS + sdy), fill=(48, 42, 36, 72))
    dsh.line((pvx + sdx, pvy + 14 * SS + sdy, head_x + sdx, head_y + sdy), fill=(48, 42, 36, 66), width=12 * SS)
    dsh.rounded_rectangle((head_x - 16 * SS + sdx, head_y - 12 * SS + sdy, head_x + 14 * SS + sdx, head_y + 36 * SS + sdy), radius=6 * SS, fill=(48, 42, 36, 76))
    arm_sh = arm_sh.filter(ImageFilter.GaussianBlur(7 * SS))
    arm_canvas = Image.alpha_composite(arm_canvas, arm_sh)

    da = ImageDraw.Draw(arm_canvas)
    # 1. 拉丝铝细直管（带左亮右暗 3D 圆柱高光与右侧暗边）
    da.line((pvx, pvy + 10 * SS, head_x, head_y), fill=(156, 160, 166, 255), width=12 * SS)
    da.line((pvx - 1 * SS, pvy + 10 * SS, head_x - 1 * SS, head_y), fill=(224, 228, 234, 255), width=6 * SS)
    da.line((pvx - 2.5 * SS, pvy + 10 * SS, head_x - 2.5 * SS, head_y), fill=(255, 255, 255, 245), width=2 * SS)

    # 2. 顶部立体金属枢轴（CNC 阳极铝万向节轴承座 + 拉丝镀铬环 + 配重块）
    # 外圈深炭底座
    da.ellipse((pvx - 27 * SS, pvy - 27 * SS, pvx + 27 * SS, pvy + 27 * SS), fill=(44, 46, 50, 255), outline=(112, 116, 124, 220), width=2 * SS)
    # 中圈拉丝钛金/银色轴承环
    da.ellipse((pvx - 20 * SS, pvy - 20 * SS, pvx + 20 * SS, pvy + 20 * SS), fill=(196, 192, 184, 255), outline=(255, 254, 250, 230), width=2 * SS)
    # 内圈深炭万向轴芯 + 顶部车削高光帽
    da.ellipse((pvx - 12 * SS, pvy - 12 * SS, pvx + 12 * SS, pvy + 12 * SS), fill=(38, 40, 44, 255))
    da.ellipse((pvx - 6 * SS, pvy - 7 * SS, pvx + 5 * SS, pvy + 4 * SS), fill=(142, 146, 152, 230))
    da.ellipse((pvx - 4 * SS, pvy - 5 * SS, pvx + 1 * SS, pvy), fill=(245, 246, 248, 220))
    # 顶部圆柱配重块（带防滑车削纹）
    da.rounded_rectangle((pvx - 14 * SS, pvy - 36 * SS, pvx + 14 * SS, pvy - 20 * SS), radius=5 * SS, fill=(52, 54, 58, 255), outline=(104, 108, 114, 180), width=SS)
    da.line((pvx - 11 * SS, pvy - 31 * SS, pvx + 11 * SS, pvy - 31 * SS), fill=(96, 100, 106, 180), width=SS)
    da.line((pvx - 11 * SS, pvy - 26 * SS, pvx + 11 * SS, pvy - 26 * SS), fill=(34, 36, 40, 200), width=SS)
    # 枢轴连接套筒
    da.rounded_rectangle((pvx - 8 * SS, pvy + 16 * SS, pvx + 8 * SS, pvy + 34 * SS), radius=3 * SS, fill=(42, 44, 48, 255))

    # 3. 底部倾斜唱头与唱针（对标 mdvinyl_02/03/07 经典黑胶唱头）
    # 唱头套管
    da.line((head_x + 1 * SS, head_y - 12 * SS, head_x - 2 * SS, head_y + 8 * SS), fill=(40, 42, 46, 255), width=15 * SS)
    # 唱头本体（略微向左内倾，指向黑胶纹路切线）
    cart_poly = [
        (head_x - 10 * SS, head_y - 4 * SS),
        (head_x + 12 * SS, head_y + 4 * SS),
        (head_x - 4 * SS, head_y + 40 * SS),
        (head_x - 24 * SS, head_y + 30 * SS),
    ]
    da.polygon(cart_poly, fill=(32, 34, 38, 255))
    # 唱头顶部 3D 斜面高光棱面 + 两颗精工微螺丝细节
    facet_poly = [
        (head_x - 9 * SS, head_y - 3 * SS),
        (head_x + 11 * SS, head_y + 4 * SS),
        (head_x + 6 * SS, head_y + 15 * SS),
        (head_x - 13 * SS, head_y + 7 * SS),
    ]
    da.polygon(facet_poly, fill=(58, 62, 68, 255))
    da.line((head_x - 8 * SS, head_y - 2 * SS, head_x + 10 * SS, head_y + 5 * SS), fill=(138, 144, 154, 235), width=2 * SS)
    da.line((head_x - 13 * SS, head_y + 7 * SS, head_x - 23 * SS, head_y + 29 * SS), fill=(86, 90, 98, 185), width=SS)
    # 两颗微缩拉丝银色固定螺丝
    for sx, sy in ((head_x - 11 * SS, head_y + 16 * SS), (head_x - 2 * SS, head_y + 20 * SS)):
        da.ellipse((sx - 3 * SS, sy - 3 * SS, sx + 3 * SS, sy + 3 * SS), fill=(178, 182, 188, 255), outline=(22, 24, 28, 220), width=SS)
        da.line((sx - 2 * SS, sy, sx + 2 * SS, sy), fill=(68, 72, 78, 220), width=SS)
    # 唱头手指拨柄（右侧细小金属拨杆 + 顶部微高光）
    da.line((head_x + 6 * SS, head_y + 18 * SS, head_x + 20 * SS, head_y + 24 * SS), fill=(52, 54, 60, 255), width=4 * SS)
    da.line((head_x + 6 * SS, head_y + 17 * SS, head_x + 19 * SS, head_y + 22 * SS), fill=(130, 134, 142, 180), width=SS)
    # 细微朱红唱针尖点缀
    da.ellipse((head_x - 16 * SS, head_y + 32 * SS, head_x - 10 * SS, head_y + 38 * SS), fill=hex_rgba("#E04630", 255))

    results.append(("pbr_mdvinyl_tonearm.webp", downsample(arm_canvas, atw, ath)))

    # --- 4. TP-7 Flush Bead-Blasted Aluminum Physical Keys (148 x 124, up & down) ---
    kw, kh = 148, 124
    ksw, ksh = kw * SS, kh * SS

    for key_name in ("rec", "play", "stop"):
        for state in ("up", "down"):
            is_down = state == "down"
            img = Image.new("RGBA", (ksw, ksh), (0, 0, 0, 0))
            pad_x, pad_y = 8 * SS, 8 * SS
            dy_shift = 3 * SS if is_down else 0
            kbox = (pad_x, pad_y + dy_shift, ksw - pad_x, ksh - pad_y + dy_shift - (3 * SS if not is_down else 0))
            krad = 18 * SS

            if not is_down:
                img = draw_dual_daylight_shadow(
                    img, kbox, radius=krad,
                    contact_dy=3 * SS, contact_blur=4 * SS, contact_alpha=54,
                    cast_dx=1 * SS, cast_dy=6 * SS, cast_blur=8 * SS, cast_alpha=36,
                    shadow_rgb=(70, 62, 52),
                )

            c_top = "#DDD7CC" if is_down else "#F8F5EF"
            c_bot = "#CFC8BC" if is_down else "#EAE4DA"
            kgrad = make_linear_gradient_rgba(ksw, ksh, hex_rgba(c_top, 255), hex_rgba(c_bot, 255), angle_deg=150.0)
            kgrad = add_subtle_paper_grain(kgrad, strength=2.4, seed=510 + (1 if is_down else 0))
            kmask = rounded_rect_mask(ksw, ksh, kbox, krad)
            klayer = Image.new("RGBA", (ksw, ksh), (0, 0, 0, 0))
            klayer.paste(kgrad, (0, 0), kmask)
            img = Image.alpha_composite(img, klayer)

            # 微凹球面指腹键帽质感（中心柔暗凹面 + 下缘微亮回光）
            dish = Image.new("RGBA", (ksw, ksh), (0, 0, 0, 0))
            dd = ImageDraw.Draw(dish)
            dcx = (kbox[0] + kbox[2]) // 2
            dcy = (kbox[1] + kbox[3]) // 2
            drx = int((kbox[2] - kbox[0]) * 0.36)
            dry = int((kbox[3] - kbox[1]) * 0.34)
            dd.ellipse(
                (dcx - drx, dcy - dry - 2 * SS, dcx + drx, dcy + dry - 2 * SS),
                fill=(132, 122, 108, 42 if is_down else 28),
            )
            dd.ellipse(
                (dcx - int(drx * 0.78), dcy - int(dry * 0.55) + 4 * SS, dcx + int(drx * 0.78), dcy + int(dry * 0.85) + 4 * SS),
                fill=(255, 254, 250, 34 if is_down else 48),
            )
            dish = dish.filter(ImageFilter.GaussianBlur(7 * SS))
            dish.putalpha(ImageChops.multiply(dish.split()[3], kmask))
            img = Image.alpha_composite(img, dish)

            # 按下锁定态增加顶部内凹阴影（强化真实机械下陷感）
            if is_down:
                in_sh = Image.new("RGBA", (ksw, ksh), (0, 0, 0, 0))
                ImageDraw.Draw(in_sh).rounded_rectangle(
                    (kbox[0] - 1 * SS, kbox[1] - 1 * SS, kbox[2] + 3 * SS, kbox[3] + 3 * SS),
                    radius=krad + 2 * SS,
                    outline=(72, 64, 54, 118),
                    width=5 * SS,
                )
                in_sh = in_sh.filter(ImageFilter.GaussianBlur(2.6 * SS))
                in_sh.putalpha(ImageChops.multiply(in_sh.split()[3], kmask))
                img = Image.alpha_composite(img, in_sh)

            img = apply_3d_bevel_highlights(
                img, kbox, krad,
                top_highlight_alpha=90 if is_down else 242,
                bottom_shade_alpha=72 if is_down else 46,
                bevel_width=2 * SS,
            )

            dk = ImageDraw.Draw(img)
            mcx = (kbox[0] + kbox[2]) // 2
            mcy = (kbox[1] + kbox[3]) // 2

            if key_name == "rec":
                # 精致哑光朱红凹印 / 小红宝石指示灯（彻底消除过大的浅粉高光斑）
                rr = 14 * SS
                # 极浅物理凹印外缘影与下沿微亮倒角
                dk.ellipse((mcx - rr - 2 * SS, mcy - rr - 2 * SS, mcx + rr + 2 * SS, mcy + rr + 2 * SS), fill=(116, 104, 92, 96))
                dk.arc(
                    (mcx - rr - 2 * SS, mcy - rr - 2 * SS, mcx + rr + 2 * SS, mcy + rr + 2 * SS),
                    start=25,
                    end=135,
                    fill=(255, 254, 250, 165),
                    width=SS,
                )
                # 哑光朱红深邃核心
                dk.ellipse((mcx - rr, mcy - rr, mcx + rr, mcy + rr), fill=hex_rgba("#C93826", 255))
                dk.ellipse((mcx - rr + 2 * SS, mcy - rr + 2 * SS, mcx + rr - 2 * SS, mcy + rr - 2 * SS), fill=hex_rgba("#D8422E", 255))
                # 极微小克制的红宝石针尖反光点
                dk.ellipse((mcx - 5 * SS, mcy - 6 * SS, mcx - 2 * SS, mcy - 3 * SS), fill=(255, 224, 216, 140))
            elif key_name == "play":
                # 精致深炭实心播放三角
                s = 15 * SS
                tri = [(mcx - int(s * 0.65), mcy - s), (mcx + int(s * 0.95), mcy), (mcx - int(s * 0.65), mcy + s)]
                dk.polygon(tri, fill=hex_rgba("#38332E", 255))
            else:
                # 精致深炭圆角停止方块
                s = 13 * SS
                dk.rounded_rectangle((mcx - s, mcy - s, mcx + s, mcy + s), radius=3 * SS, fill=hex_rgba("#38332E", 255))

            results.append((f"pbr_tp7_key_{key_name}_{state}.webp", downsample(img, kw, kh)))

    return results


# =============================================================================
# 8. 通用 3D 奶白实体圆钮 / 胶囊键 / 材质色票
# =============================================================================

def bake_common_buttons_and_swatches() -> List[Tuple[str, Image.Image]]:
    results: List[Tuple[str, Image.Image]] = []

    # 1. Circle Buttons (128 x 128, up & down)
    cw = 128
    cs = cw * SS
    for state in ("up", "down"):
        is_down = state == "down"
        img = Image.new("RGBA", (cs, cs), (0, 0, 0, 0))
        pad = 14 * SS
        dy = 2 * SS if is_down else 0
        box = (pad, pad + dy, cs - pad, cs - pad + dy)
        rad = (box[2] - box[0]) // 2

        if not is_down:
            img = draw_dual_daylight_shadow(
                img, box, radius=rad,
                contact_dy=3 * SS, contact_blur=5 * SS, contact_alpha=46,
                cast_dx=2 * SS, cast_dy=8 * SS, cast_blur=11 * SS, cast_alpha=32,
                shadow_rgb=(82, 70, 56),
            )
        c_top = "#EAE4DA" if is_down else "#FFFEFB"
        c_bot = "#E1D9CC" if is_down else "#F3EEE5"
        grad = make_linear_gradient_rgba(cs, cs, hex_rgba(c_top, 255), hex_rgba(c_bot, 255), angle_deg=148.0)
        grad = add_subtle_paper_grain(grad, strength=2.2, seed=601 + (1 if is_down else 0))
        mask = rounded_rect_mask(cs, cs, box, rad)
        layer = Image.new("RGBA", (cs, cs), (0, 0, 0, 0))
        layer.paste(grad, (0, 0), mask)
        img = Image.alpha_composite(img, layer)
        # 微凹陶瓷按钮面（轻柔内凹中心暗面 + 下缘回光）
        dish = Image.new("RGBA", (cs, cs), (0, 0, 0, 0))
        dd = ImageDraw.Draw(dish)
        ccx = (box[0] + box[2]) // 2
        ccy = (box[1] + box[3]) // 2
        cr = int((box[2] - box[0]) * 0.34)
        dd.ellipse((ccx - cr, ccy - cr - 2 * SS, ccx + cr, ccy + cr - 2 * SS), fill=(138, 128, 114, 34 if is_down else 22))
        dd.ellipse((ccx - int(cr * 0.8), ccy - int(cr * 0.5) + 4 * SS, ccx + int(cr * 0.8), ccy + int(cr * 0.9) + 4 * SS), fill=(255, 254, 250, 30 if is_down else 44))
        dish = dish.filter(ImageFilter.GaussianBlur(6 * SS))
        dish.putalpha(ImageChops.multiply(dish.split()[3], mask))
        img = Image.alpha_composite(img, dish)
        img = apply_3d_bevel_highlights(img, box, rad, top_highlight_alpha=125 if is_down else 235, bottom_shade_alpha=44, bevel_width=2 * SS)
        results.append((f"pbr_btn_circle_{state}.webp", downsample(img, cw, cw)))

    # 2. Pill Buttons (280 x 112, up & down)
    pw, ph = 280, 112
    psw, psh = pw * SS, ph * SS
    for state in ("up", "down"):
        is_down = state == "down"
        img = Image.new("RGBA", (psw, psh), (0, 0, 0, 0))
        pad_x, pad_y = 12 * SS, 14 * SS
        dy = 2 * SS if is_down else 0
        box = (pad_x, pad_y + dy, psw - pad_x, psh - pad_y + dy)
        rad = (box[3] - box[1]) // 2

        if not is_down:
            img = draw_dual_daylight_shadow(
                img, box, radius=rad,
                contact_dy=2 * SS, contact_blur=4 * SS, contact_alpha=28,
                cast_dx=1 * SS, cast_dy=6 * SS, cast_blur=9 * SS, cast_alpha=20,
                shadow_rgb=(112, 96, 78),
            )
        c_top = "#EDE6DB" if is_down else "#FFFEFB"
        c_bot = "#E4DBCE" if is_down else "#F6F1E8"
        grad = make_linear_gradient_rgba(psw, psh, hex_rgba(c_top, 255), hex_rgba(c_bot, 255), angle_deg=150.0)
        mask = rounded_rect_mask(psw, psh, box, rad)
        layer = Image.new("RGBA", (psw, psh), (0, 0, 0, 0))
        layer.paste(grad, (0, 0), mask)
        img = Image.alpha_composite(img, layer)
        # 温润暖羊皮纸柔化描边（替代冷灰描边，与奶白光桌顶栏和谐共融）
        parchment_rim = Image.new("RGBA", (psw, psh), (0, 0, 0, 0))
        ImageDraw.Draw(parchment_rim).rounded_rectangle(
            box,
            radius=rad,
            outline=hex_rgba("#DFD3C2", 148 if not is_down else 172),
            width=1 * SS,
        )
        img = Image.alpha_composite(img, parchment_rim)
        img = apply_3d_bevel_highlights(img, box, rad, top_highlight_alpha=125 if is_down else 220, bottom_shade_alpha=22, bevel_width=2 * SS)
        results.append((f"pbr_btn_pill_{state}.webp", downsample(img, pw, ph)))

    # 3. Carrier Material Swatches (120 x 120)
    sw_size = 120
    ss_s = sw_size * SS
    swatch_specs = [
        ("polaroid", "#FFFEFB", "#F3EDE2", "#D8CFC0"),
        ("acrylic", "#F2F8FF", "#DCE9F8", "#B4CBE4"),
        ("ceramic", "#FFF8EC", "#F1E3CE", "#D8C4A8"),
    ]
    for name, c0, c1, inner_col in swatch_specs:
        img = Image.new("RGBA", (ss_s, ss_s), (0, 0, 0, 0))
        pad = 14 * SS
        box = (pad, pad, ss_s - pad, ss_s - pad)
        rad = (box[2] - box[0]) // 2
        img = draw_dual_daylight_shadow(
            img, box, radius=rad,
            contact_dy=3 * SS, contact_blur=5 * SS, contact_alpha=48,
            cast_dx=2 * SS, cast_dy=7 * SS, cast_blur=10 * SS, cast_alpha=32,
            shadow_rgb=(82, 70, 56),
        )
        grad = make_linear_gradient_rgba(ss_s, ss_s, hex_rgba(c0, 255), hex_rgba(c1, 255), angle_deg=142.0)
        mask = rounded_rect_mask(ss_s, ss_s, box, rad)
        layer = Image.new("RGBA", (ss_s, ss_s), (0, 0, 0, 0))
        layer.paste(grad, (0, 0), mask)
        img = Image.alpha_composite(img, layer)
        # 中心微缩材质特征标识
        ds = ImageDraw.Draw(img)
        if name == "polaroid":
            ds.rounded_rectangle((38 * SS, 34 * SS, 82 * SS, 74 * SS), radius=4 * SS, fill=hex_rgba(inner_col, 150))
        elif name == "acrylic":
            for mx, my in [(36 * SS, 36 * SS), (84 * SS, 36 * SS), (36 * SS, 84 * SS), (84 * SS, 84 * SS)]:
                ds.ellipse((mx - 4 * SS, my - 4 * SS, mx + 4 * SS, my + 4 * SS), fill=(176, 190, 208, 220))
        else:
            ds.ellipse((34 * SS, 34 * SS, 86 * SS, 86 * SS), outline=(255, 255, 255, 200), width=4 * SS)
        img = apply_3d_bevel_highlights(img, box, rad, top_highlight_alpha=235, bottom_shade_alpha=44, bevel_width=2 * SS)
        results.append((f"pbr_swatch_{name}.webp", downsample(img, sw_size, sw_size)))

    # 4. Detail Floating Dock Base (640 x 148) — 单层温润暖雾陶瓷磨砂胶囊（直接承载 1.5dp 无框线性图标，完整圆角连续倒角）
    dw, dh = 640, 148
    dsw, dsh = dw * SS, dh * SS
    dock = Image.new("RGBA", (dsw, dsh), (0, 0, 0, 0))
    dbox = (24 * SS, 18 * SS, dsw - 24 * SS, dsh - 26 * SS)
    drad = (dbox[3] - dbox[1]) // 2
    dock = draw_dual_daylight_shadow(
        dock, dbox, radius=drad,
        contact_dy=4 * SS, contact_blur=6 * SS, contact_alpha=38,
        cast_dx=0, cast_dy=10 * SS, cast_blur=14 * SS, cast_alpha=26,
        shadow_rgb=(84, 72, 58),
        feather_fraction=0.16,
    )
    dock_grad = make_linear_gradient_rgba(dsw, dsh, hex_rgba("#FDFBF7", 248), hex_rgba("#F1ECE2", 246), angle_deg=165.0)
    dock_grad = add_subtle_paper_grain(dock_grad, strength=2.8, seed=701)
    dmask = rounded_rect_mask(dsw, dsh, dbox, drad)
    dlayer = Image.new("RGBA", (dsw, dsh), (0, 0, 0, 0))
    dlayer.paste(dock_grad, (0, 0), dmask)
    dock = Image.alpha_composite(dock, dlayer)
    dock = apply_3d_bevel_highlights(dock, dbox, drad, top_highlight_alpha=235, bottom_shade_alpha=42, bevel_width=3 * SS)
    results.append(("pbr_detail_dock_base.webp", downsample(dock, dw, dh)))

    # 5. Detail Dock Pressed / Active Warm-Sand Concave Well (112 x 112, up & down)
    # 极浅温润内凹暖沙圆槽（仅在按压态或背面锁定态呈现，取消未激活态外圈双圆环嵌套）
    dkw = 112
    dks = dkw * SS
    for state in ("up", "down"):
        is_down = state == "down"
        kimg = Image.new("RGBA", (dks, dks), (0, 0, 0, 0))
        if is_down:
            cap_pad = 15 * SS
            cap_box = (cap_pad, cap_pad, dks - cap_pad, dks - cap_pad)
            cap_rad = (cap_box[2] - cap_box[0]) // 2
            cap_mask = rounded_rect_mask(dks, dks, cap_box, cap_rad)
            # 极浅温润暖沙内凹圆槽 (#EBE3D6 → #F3EDE3)
            well_grad = make_linear_gradient_rgba(
                dks, dks, hex_rgba("#E7DFD2", 215), hex_rgba("#F4EFE6", 190), angle_deg=155.0
            )
            well_layer = Image.new("RGBA", (dks, dks), (0, 0, 0, 0))
            well_layer.paste(well_grad, (0, 0), cap_mask)
            kimg = Image.alpha_composite(kimg, well_layer)

            # 顶部极浅内凹柔影 + 底缘极微暖白回光
            in_sh = Image.new("RGBA", (dks, dks), (0, 0, 0, 0))
            ImageDraw.Draw(in_sh).ellipse(
                (cap_box[0] - 1 * SS, cap_box[1] - 1 * SS, cap_box[2] + 2 * SS, cap_box[3] + 2 * SS),
                outline=(128, 114, 96, 72),
                width=3 * SS,
            )
            in_sh = in_sh.filter(ImageFilter.GaussianBlur(2.8 * SS))
            in_sh.putalpha(ImageChops.multiply(in_sh.split()[3], cap_mask))
            kimg = Image.alpha_composite(kimg, in_sh)

            bot_hi = Image.new("RGBA", (dks, dks), (0, 0, 0, 0))
            ImageDraw.Draw(bot_hi).arc(
                (cap_box[0] + SS, cap_box[1] + SS, cap_box[2] - SS, cap_box[3] - SS),
                start=25,
                end=155,
                fill=(255, 254, 251, 145),
                width=2 * SS,
            )
            bot_hi = bot_hi.filter(ImageFilter.GaussianBlur(1.4 * SS))
            kimg = Image.alpha_composite(kimg, bot_hi)
        else:
            # 未激活态保留超轻隐形柔和微晕（保留 32 张 PBR 资产完整性，详情页未激活态直接无框呈现）
            cap_pad = 16 * SS
            cap_box = (cap_pad, cap_pad, dks - cap_pad, dks - cap_pad)
            soft_halo = Image.new("RGBA", (dks, dks), (0, 0, 0, 0))
            ImageDraw.Draw(soft_halo).ellipse(cap_box, fill=(255, 254, 251, 14))
            soft_halo = soft_halo.filter(ImageFilter.GaussianBlur(4.0 * SS))
            kimg = Image.alpha_composite(kimg, soft_halo)
        results.append((f"pbr_dock_key_{state}.webp", downsample(kimg, dkw, dkw)))

    return results


# =============================================================================
# 8B. Popsa 3D 精装画册跨页与 Fomz 暗房写信详情页 PBR 离线烘焙资产
# =============================================================================

def bake_popsa_photobook_assets() -> List[Tuple[str, Image.Image]]:
    """
    精雕 Popsa 3D 精装画册跨页资产：
    - pbr_popsa_gallery_bg.webp：温润高级日韩影棚珍珠奶白渐变 (#F9F7F3 -> #EFECE6，彻底去冷紫)
    - pbr_photobook_spread_base.webp：3D 立体精装硬壳布纹飘口 + 5 层渐暗纸摞书口阶梯线 + 编织拱形堵头布 headband + 双层工作室投影
    - pbr_photobook_spine_overlay.webp：单一非对称余弦衰减书脊曲面阴影（0dp alpha=0.26 → 18dp 0.07 → 36dp 归零）+ 44dp 拱起峰顶 +3% 暖白柔光
    - pbr_popsa_btn_small.webp / pbr_popsa_btn_shutter.webp：底部 3 枚纯白悬浮圆钮（含中央双环快门钮）
    """
    results: List[Tuple[str, Image.Image]] = []

    # 1. 温润高级日韩影棚珍珠奶白渐变背景 (#F9F7F3 -> #EFECE6，彻底去除冷紫偏色)
    bg_w, bg_h = 720, 1280
    bg = make_vertical_gradient(bg_w, bg_h, hex_rgb("#F9F7F3"), hex_rgb("#EFECE6")).convert("RGBA")
    # 顶部中央柔和影棚顶箱暖白主光
    key_light = Image.new("RGBA", (bg_w, bg_h), (0, 0, 0, 0))
    ImageDraw.Draw(key_light).ellipse(
        (-int(bg_w * 0.14), -int(bg_h * 0.10), int(bg_w * 1.14), int(bg_h * 0.60)),
        fill=(255, 254, 250, 140),
    )
    key_light = key_light.filter(ImageFilter.GaussianBlur(100))
    bg = Image.alpha_composite(bg, key_light)

    # 下半部极柔和暖珍珠漫射氛围（零冷紫、零偏灰）
    warm_bounce = Image.new("RGBA", (bg_w, bg_h), (0, 0, 0, 0))
    ImageDraw.Draw(warm_bounce).ellipse(
        (-int(bg_w * 0.18), int(bg_h * 0.56), int(bg_w * 0.88), int(bg_h * 1.16)),
        fill=(238, 233, 224, 68),
    )
    ImageDraw.Draw(warm_bounce).ellipse(
        (int(bg_w * 0.32), int(bg_h * 0.48), int(bg_w * 1.22), int(bg_h * 1.14)),
        fill=(242, 237, 228, 62),
    )
    warm_bounce = warm_bounce.filter(ImageFilter.GaussianBlur(115))
    bg = Image.alpha_composite(bg, warm_bounce)
    bg_rgb = add_subtle_paper_grain(bg.convert("RGB"), strength=1.6, seed=7701)
    results.append(("pbr_popsa_gallery_bg.webp", bg_rgb))

    # 2. 3D 精装画册跨页底衬 (1200 x 920)
    bw, bh = 1200, 920
    sw, sh = bw * SS, bh * SS
    book = Image.new("RGBA", (sw, sh), (0, 0, 0, 0))

    # 硬壳封面外轮廓（适度放大占幅，同时四周预留安全软影缓冲确保 4px 外缘 max_alpha == 0）
    cover_box = (int(sw * 0.056), int(sh * 0.070), int(sw * 0.944), int(sh * 0.892))
    cover_rad = 14 * SS
    # 双层工作室投影：近距接触 AO 影 + 宽域暖灰漫射落影
    book = draw_dual_daylight_shadow(
        book,
        cover_box,
        radius=cover_rad,
        contact_dy=6 * SS,
        contact_blur=8.5 * SS,
        contact_alpha=54,
        cast_dx=0,
        cast_dy=22 * SS,
        cast_blur=34.0 * SS,
        cast_alpha=42,
        shadow_rgb=(74, 66, 56),
        feather_fraction=0.095,
    )

    # 精装硬壳实体布纹飘口（overhang，默认珍珠棉麻白 #F7F5F0 → #EAE5DC，叠加细密棉麻织纹）
    cover_mask = rounded_rect_mask(sw, sh, cover_box, cover_rad)
    cover_grad = make_linear_gradient_rgba(
        sw, sh, hex_rgba("#F7F5F0", 255), hex_rgba("#E8E3D9", 255), angle_deg=162.0
    )
    cloth_tile = Image.new("L", (48, 48), 128)
    cpx = cloth_tile.load()
    rng_cloth = random.Random(7711)
    for ty in range(48):
        for tx in range(48):
            weave = (1.6 if ty % 2 == 0 else -1.6) + (1.4 if tx % 3 == 0 else -1.0)
            cpx[tx, ty] = clamp255(128.0 + weave + (rng_cloth.random() - 0.5) * 2.2)
    cloth_full = Image.new("L", (sw, sh))
    for y in range(0, sh, 48):
        for x in range(0, sw, 48):
            cloth_full.paste(cloth_tile, (x, y))
    cr_, cg_, cb_, ca_ = cover_grad.split()
    cover_grad = Image.merge(
        "RGBA",
        (
            ImageChops.add(cr_, cloth_full, offset=-128),
            ImageChops.add(cg_, cloth_full, offset=-128),
            ImageChops.add(cb_, cloth_full, offset=-128),
            ca_,
        ),
    )
    cover_layer = Image.new("RGBA", (sw, sh), (0, 0, 0, 0))
    cover_layer.paste(cover_grad, (0, 0), cover_mask)
    cover_draw = ImageDraw.Draw(cover_layer)
    # 硬壳顶缘暖白受光边 + 底缘微压暗切边
    cover_draw.rounded_rectangle(
        (cover_box[0] + 1 * SS, cover_box[1] + 1 * SS, cover_box[2] - 1 * SS, cover_box[3] - 1 * SS),
        radius=cover_rad - 1 * SS,
        outline=(255, 254, 250, 210),
        width=2 * SS,
    )
    book = Image.alpha_composite(book, cover_layer)

    # 顶层摊开暖白铜版艺术纸跨页（严格对应 PbrAssetLayoutSpec.PHOTOBOOK_SPREAD_RECT）
    spread_box = (int(sw * 0.088), int(sh * 0.098), int(sw * 0.912), int(sh * 0.856))
    spread_rad = 4 * SS

    # 左右与底部 5 层 0.6dp 渐暗实体纸摞阶梯线（精准位于硬壳飘口内侧至跨页外缘之间）
    stack_steps = 5
    for step in range(stack_steps):
        frac = (stack_steps - 1 - step) / max(stack_steps - 1, 1)  # 1.0 最底层 -> 0.0 最顶层
        extra_x = int(round(lerp(2 * SS, 14 * SS, frac)))
        extra_top = int(round(lerp(1 * SS, 6 * SS, frac)))
        extra_bot = int(round(lerp(2 * SS, 15 * SS, frac)))
        page_stack_box = (
            spread_box[0] - extra_x,
            spread_box[1] - extra_top,
            spread_box[2] + extra_x,
            spread_box[3] + extra_bot,
        )
        # 逐层渐暗暖纸切口色（最底略暗、越近顶页越亮）
        shade_r = int(round(lerp(248, 224, frac)))
        shade_g = int(round(lerp(245, 219, frac)))
        shade_b = int(round(lerp(239, 211, frac)))
        line_r = int(round(lerp(212, 184, frac)))
        line_g = int(round(lerp(206, 177, frac)))
        line_b = int(round(lerp(196, 166, frac)))
        stack_layer = Image.new("RGBA", (sw, sh), (0, 0, 0, 0))
        sd = ImageDraw.Draw(stack_layer)
        sd.rounded_rectangle(
            page_stack_box,
            radius=5 * SS,
            fill=(shade_r, shade_g, shade_b, 255),
            outline=(line_r, line_g, line_b, 215),
            width=max(1, int(round(1.2 * SS))),
        )
        book = Image.alpha_composite(book, stack_layer)

    # 顶层摊开纯净暖白艺术纸跨页
    spread_mask = rounded_rect_mask(sw, sh, spread_box, spread_rad)
    spread_grad = make_linear_gradient_rgba(
        sw, sh, hex_rgba("#FCFBF8", 255), hex_rgba("#F7F5F0", 255), angle_deg=120.0
    )
    spread_layer = Image.new("RGBA", (sw, sh), (0, 0, 0, 0))
    spread_layer.paste(spread_grad, (0, 0), spread_mask)
    book = Image.alpha_composite(book, spread_layer)

    # 彻底删除原扁平灰色圆片！改为精致暗纹编织拱形堵头布 headband（约 14dp 宽 × 4dp 高，位于中缝底缘）
    mid_x = (spread_box[0] + spread_box[2]) // 2
    hb_half_w = 18 * SS  # 总宽 36px (≈ 14dp)
    hb_h = 10 * SS       # 高 10px (≈ 4dp)
    hb_top = spread_box[3] + 2 * SS
    hb_box = (mid_x - hb_half_w, hb_top, mid_x + hb_half_w, hb_top + hb_h)
    headband = Image.new("RGBA", (sw, sh), (0, 0, 0, 0))
    hd_draw = ImageDraw.Draw(headband)
    # 拱形堵头布暗纹底色（暖驼亚麻色，轻柔自然贴合书脊底口）
    hd_draw.pieslice(
        (hb_box[0], hb_box[1] - hb_h // 2, hb_box[2], hb_box[3] + hb_h // 2),
        start=0,
        end=180,
        fill=hex_rgba("#C8BFB1", 230),
    )
    # 精致斜向编织纹路（每隔 4px 交替暖象牙与浅褐丝线）
    hb_mask = Image.new("L", (sw, sh), 0)
    ImageDraw.Draw(hb_mask).pieslice(
        (hb_box[0], hb_box[1] - hb_h // 2, hb_box[2], hb_box[3] + hb_h // 2),
        start=0,
        end=180,
        fill=255,
    )
    weave_hb = Image.new("RGBA", (sw, sh), (0, 0, 0, 0))
    wd = ImageDraw.Draw(weave_hb)
    for idx, wx in enumerate(range(hb_box[0] - hb_h, hb_box[2] + hb_h, 4 * SS)):
        col = hex_rgba("#EAE3D7", 175) if idx % 2 == 0 else hex_rgba("#8F8576", 135)
        wd.line([(wx, hb_box[1] - 2 * SS), (wx + hb_h, hb_box[3] + 2 * SS)], fill=col, width=max(1, int(1.5 * SS)))
    weave_hb.putalpha(ImageChops.multiply(weave_hb.split()[3], hb_mask))
    headband = Image.alpha_composite(headband, weave_hb)
    # 堵头布上缘细微接触暗线
    hd_draw = ImageDraw.Draw(headband)
    hd_draw.line([(hb_box[0] + 2 * SS, hb_box[1]), (hb_box[2] - 2 * SS, hb_box[1])], fill=(86, 78, 66, 95), width=SS)
    headband.putalpha(ImageChops.multiply(headband.split()[3], cover_mask))
    book = Image.alpha_composite(book, headband)

    book = apply_edge_cosine_feather_mask(book, feather_fraction=0.05, zero_guard_px=6 * SS)
    results.append(("pbr_photobook_spread_base.webp", downsample(book, bw, bh)))

    # 3. 中央书脊单一非对称余弦衰减曲面阴影 + 44dp 拱起峰顶 +3% 暖白柔光 (1200 x 920)
    # 彻底删除空态时书脊两侧两条生硬假灰竖柱阴影！
    spine_ov = Image.new("RGBA", (sw, sh), (0, 0, 0, 0))
    ov_px = spine_ov.load()
    x0, y0, x1, y1 = spread_box
    cx = (x0 + x1) // 2
    spread_w_px = max(x1 - x0, 1)
    # 按 1dp ≈ spread_w / 320 换算，确保 18dp / 36dp / 44dp 物理曲率比例精确
    dp_px = spread_w_px / 320.0
    r_zero_left = 34.0 * dp_px   # 左侧 34dp 归零（轻微非对称）
    r_zero_right = 38.0 * dp_px  # 右侧 38dp 归零（受光方向微偏左，右侧影略宽）
    peak_hi_dist = 44.0 * dp_px  # 44dp 处纸页拱起峰顶
    peak_hi_sigma = 18.0 * dp_px

    # 先构建单行 1px 高度渐变条再垂直拉伸，极速且零噪点、绝对平滑
    row_strip = Image.new("RGBA", (sw, 1), (0, 0, 0, 0))
    rpx = row_strip.load()
    for x in range(x0, x1):
        dx = x - cx
        adx = abs(dx)
        r_zero = r_zero_left if dx < 0 else r_zero_right

        # 非对称余弦衰减曲面阴影：0dp alpha=0.26 (66) -> 18dp alpha≈0.07 (18) -> 36dp alpha=0
        if adx < r_zero:
            u = adx / max(r_zero, 1.0)
            # 0.5*(1+cos(pi*u)) 的 1.95 次幂在 u=0 为 1.0，u=0.5 (18dp) 为 0.258 -> 0.26*0.258 ≈ 0.067 (~0.07)，u=1.0 (36dp) 为 0
            curve = math.pow(0.5 * (1.0 + math.cos(math.pi * u)), 1.95)
            # 左侧受光略强衰减稍轻，右侧微深形成真实单向棚灯立体感
            side_mul = 0.94 if dx < 0 else 1.04
            sh_alpha = clamp255(255.0 * 0.26 * curve * side_mul)
            if sh_alpha > 0:
                # 温润暖褐灰书脊影（绝不发冷紫）
                rpx[x, 0] = (58, 52, 46, sh_alpha)
        else:
            # 44dp 纸页拱起峰顶叠加 +3% 暖白柔光（平滑高斯钟形，无任何硬边）
            dist_from_peak = (adx - peak_hi_dist) / max(peak_hi_sigma, 1.0)
            hi_curve = math.exp(-0.5 * dist_from_peak * dist_from_peak)
            hi_alpha = clamp255(255.0 * 0.035 * hi_curve)
            if hi_alpha > 0:
                rpx[x, 0] = (255, 253, 248, hi_alpha)

    # 将 1px 条带平滑平铺至整个跨页高度，并严格裁切于 spread_mask 内
    stretched = row_strip.resize((sw, y1 - y0), Image.Resampling.NEAREST)
    spine_ov.paste(stretched, (0, y0))
    spine_ov.putalpha(ImageChops.multiply(spine_ov.split()[3], spread_mask))
    results.append(("pbr_photobook_spine_overlay.webp", downsample(spine_ov, bw, bh)))

    # 4. Popsa 底部小纯白悬浮圆钮 (160 x 160)
    sm_w = 160
    sm_s = sm_w * SS
    sm_img = Image.new("RGBA", (sm_s, sm_s), (0, 0, 0, 0))
    sm_pad = int(sm_s * 0.17)
    sm_box = (sm_pad, sm_pad - 3 * SS, sm_s - sm_pad, sm_s - sm_pad - 3 * SS)
    sm_rad = (sm_box[2] - sm_box[0]) // 2
    sm_img = draw_dual_daylight_shadow(
        sm_img,
        sm_box,
        radius=sm_rad,
        contact_dy=4 * SS,
        contact_blur=5.0 * SS,
        contact_alpha=36,
        cast_dx=0,
        cast_dy=10 * SS,
        cast_blur=14.0 * SS,
        cast_alpha=34,
        shadow_rgb=(76, 68, 58),
        feather_fraction=0.14,
    )
    sm_mask = rounded_rect_mask(sm_s, sm_s, sm_box, sm_rad)
    sm_grad = make_linear_gradient_rgba(
        sm_s, sm_s, hex_rgba("#FFFFFF", 255), hex_rgba("#F7F5F0", 255), angle_deg=150.0
    )
    sm_body = Image.new("RGBA", (sm_s, sm_s), (0, 0, 0, 0))
    sm_body.paste(sm_grad, (0, 0), sm_mask)
    ImageDraw.Draw(sm_body).ellipse(
        (sm_box[0] + SS, sm_box[1] + SS, sm_box[2] - SS, sm_box[3] - SS),
        outline=(255, 255, 255, 240),
        width=2 * SS,
    )
    sm_img = Image.alpha_composite(sm_img, sm_body)
    sm_img = apply_edge_cosine_feather_mask(sm_img, feather_fraction=0.10, zero_guard_px=6 * SS)
    results.append(("pbr_popsa_btn_small.webp", downsample(sm_img, sm_w, sm_w)))

    # 5. Popsa 底部中央纯白双环快门大圆钮 (240 x 240)
    lg_w = 240
    lg_s = lg_w * SS
    lg_img = Image.new("RGBA", (lg_s, lg_s), (0, 0, 0, 0))
    lg_pad = int(lg_s * 0.14)
    lg_box = (lg_pad, lg_pad - 4 * SS, lg_s - lg_pad, lg_s - lg_pad - 4 * SS)
    lg_rad = (lg_box[2] - lg_box[0]) // 2
    lg_img = draw_dual_daylight_shadow(
        lg_img,
        lg_box,
        radius=lg_rad,
        contact_dy=5 * SS,
        contact_blur=7.0 * SS,
        contact_alpha=42,
        cast_dx=0,
        cast_dy=13 * SS,
        cast_blur=18.0 * SS,
        cast_alpha=40,
        shadow_rgb=(74, 66, 56),
        feather_fraction=0.13,
    )
    lg_mask = rounded_rect_mask(lg_s, lg_s, lg_box, lg_rad)
    lg_grad = make_linear_gradient_rgba(
        lg_s, lg_s, hex_rgba("#FFFFFF", 255), hex_rgba("#F5F2EC", 255), angle_deg=145.0
    )
    lg_body = Image.new("RGBA", (lg_s, lg_s), (0, 0, 0, 0))
    lg_body.paste(lg_grad, (0, 0), lg_mask)
    groove_pad = 13 * SS
    groove_box = (
        lg_box[0] + groove_pad,
        lg_box[1] + groove_pad,
        lg_box[2] - groove_pad,
        lg_box[3] - groove_pad,
    )
    gd = ImageDraw.Draw(lg_body)
    gd.ellipse(groove_box, outline=(218, 212, 202, 225), width=4 * SS)
    gd.ellipse(
        (groove_box[0] + 3 * SS, groove_box[1] + 3 * SS, groove_box[2] - 3 * SS, groove_box[3] - 3 * SS),
        fill=(255, 255, 255, 255),
        outline=(238, 234, 226, 235),
        width=2 * SS,
    )
    lg_img = Image.alpha_composite(lg_img, lg_body)
    lg_img = apply_edge_cosine_feather_mask(lg_img, feather_fraction=0.09, zero_guard_px=6 * SS)
    results.append(("pbr_popsa_btn_shutter.webp", downsample(lg_img, lg_w, lg_w)))

    return results


def bake_fomz_detail_assets() -> List[Tuple[str, Image.Image]]:
    """
    精雕 Fomz 暗房写信详情页 PBR 离线资产：
    - pbr_fomz_darkroom_bg.webp：深邃哑光暗房炭黑底色 (#141414) + 极细微哑光颗粒
    - pbr_fomz_paper_surface.webp：暖棉象牙白相纸纤维微噪贴图 (#F8F6F1，2.5% 高频纸纤维微噪)
    - pbr_fomz_style_1_film.webp ~ pbr_fomz_style_5_story.webp：全面重绘的 5 枚高质感实体微缩相纸风格卡
    """
    results: List[Tuple[str, Image.Image]] = []

    # 1. 深邃哑光暗房炭黑底色 (720 x 1280)
    dw, dh = 720, 1280
    dark_bg = make_vertical_gradient(dw, dh, hex_rgb("#161617"), hex_rgb("#111112"))
    dark_bg = add_subtle_paper_grain(dark_bg, strength=4.2, seed=8804)
    results.append(("pbr_fomz_darkroom_bg.webp", dark_bg))

    # 2. 轻量暖棉象牙白相纸纤维微噪贴图 (512 x 640, #F8F6F1 + 2.5% 高频纸纤维微噪)
    pw, ph = 512, 640
    paper = make_linear_gradient_rgba(
        pw, ph, hex_rgba("#FAF8F3", 255), hex_rgba("#F4F0E8", 255), angle_deg=148.0
    ).convert("RGB")
    # 高频棉纸细纤维（64x64 平铺微纤维 + 2.5% TPDF 细腻纸粒）
    fiber_tile = Image.new("L", (64, 64), 128)
    fpx = fiber_tile.load()
    rng_f = random.Random(8812)
    for ty in range(64):
        for tx in range(64):
            # 交错棉纸短纤维起伏
            f_val = math.sin((tx * 0.72 + ty * 0.18)) * 1.4 + math.cos((tx * 0.22 - ty * 0.68)) * 1.2
            jitter = (rng_f.random() - rng_f.random()) * 4.2
            fpx[tx, ty] = clamp255(128.0 + f_val + jitter)
    fiber_full = Image.new("L", (pw, ph))
    for y in range(0, ph, 64):
        for x in range(0, pw, 64):
            fiber_full.paste(fiber_tile, (x, y))
    pr, pg, pb = paper.split()
    paper = Image.merge(
        "RGB",
        (
            ImageChops.add(pr, fiber_full, offset=-128),
            ImageChops.add(pg, fiber_full, offset=-128),
            ImageChops.add(pb, fiber_full, offset=-128),
        ),
    )
    paper = add_subtle_paper_grain(paper, strength=3.2, seed=8819)
    results.append(("pbr_fomz_paper_surface.webp", paper))

    # 3. 5 枚高质感实体微缩相纸风格缩略卡 (180 x 224, 2× 超采样)
    tw, th = 180, 224
    tsw, tsh = tw * SS, th * SS
    card_box = (0, 0, tsw - 1, tsh - 1)
    card_rad = 14 * SS
    card_mask = rounded_rect_mask(tsw, tsh, card_box, card_rad)

    def finalize_thumb(layer: Image.Image) -> Image.Image:
        # 统一叠加 0.5dp 顶部暖白受光边与底部微压暗切边，增强实体厚卡微缩质感
        edge_layer = Image.new("RGBA", (tsw, tsh), (0, 0, 0, 0))
        ed = ImageDraw.Draw(edge_layer)
        ed.line([(card_rad, 1 * SS), (tsw - card_rad, 1 * SS)], fill=(255, 253, 248, 120), width=1 * SS)
        ed.line([(card_rad, tsh - 2 * SS), (tsw - card_rad, tsh - 2 * SS)], fill=(30, 26, 22, 90), width=2 * SS)
        layer = Image.alpha_composite(layer, edge_layer)
        out = Image.new("RGBA", (tsw, tsh), (0, 0, 0, 0))
        out.paste(layer, (0, 0), card_mask)
        return downsample(out, tw, th)

    def draw_recessed_aperture(target: Image.Image, box: Tuple[int, int, int, int], rad: int, fill_top: str, fill_bot: str) -> Image.Image:
        """绘制带 2dp 内凹接触影的微缩照片窗槽。"""
        ap_mask = rounded_rect_mask(tsw, tsh, box, rad)
        ap_grad = make_linear_gradient_rgba(tsw, tsh, hex_rgba(fill_top, 255), hex_rgba(fill_bot, 255), angle_deg=145.0)
        ap_layer = Image.new("RGBA", (tsw, tsh), (0, 0, 0, 0))
        ap_layer.paste(ap_grad, (0, 0), ap_mask)
        out = Image.alpha_composite(target, ap_layer)
        in_sh = Image.new("RGBA", (tsw, tsh), (0, 0, 0, 0))
        ImageDraw.Draw(in_sh).rounded_rectangle(
            (box[0] - 1 * SS, box[1] - 1 * SS, box[2] + 2 * SS, box[3] + 2 * SS),
            radius=rad + 1 * SS,
            outline=(12, 10, 8, 140),
            width=3 * SS,
        )
        in_sh = in_sh.filter(ImageFilter.GaussianBlur(1.8 * SS))
        in_sh.putalpha(ImageChops.multiply(in_sh.split()[3], ap_mask))
        return Image.alpha_composite(out, in_sh)

    # 卡 1：经典黑胶片齿孔框 (Film Strip)
    c1 = make_linear_gradient_rgba(tsw, tsh, hex_rgba("#232220", 255), hex_rgba("#161514", 255), angle_deg=155.0)
    c1 = add_subtle_paper_grain(c1, strength=3.0, seed=8901)
    d1 = ImageDraw.Draw(c1)
    # 顶部与底部胶片齿孔（精致圆角穿孔 + 微亮内缘）
    for i in range(5):
        sx = int(tsw * (0.08 + i * 0.195))
        d1.rounded_rectangle((sx, int(tsh * 0.045), sx + 18 * SS, int(tsh * 0.095)), radius=3 * SS, fill=hex_rgba("#D8D2C6", 225))
        d1.rounded_rectangle((sx, int(tsh * 0.905), sx + 18 * SS, int(tsh * 0.955)), radius=3 * SS, fill=hex_rgba("#D8D2C6", 225))
    # 暗金胶片编号细线
    d1.line([(int(tsw * 0.12), int(tsh * 0.128)), (int(tsw * 0.36), int(tsh * 0.128))], fill=hex_rgba("#D4A843", 175), width=2 * SS)
    d1.line([(int(tsw * 0.64), int(tsh * 0.872)), (int(tsw * 0.88), int(tsh * 0.872))], fill=hex_rgba("#D4A843", 175), width=2 * SS)
    c1 = draw_recessed_aperture(c1, (int(tsw * 0.08), int(tsh * 0.16), int(tsw * 0.92), int(tsh * 0.84)), 3 * SS, "#2E2B28", "#181716")
    results.append(("pbr_fomz_style_1_film.webp", finalize_thumb(c1)))

    # 卡 2：暖象牙白拍立得宽下巴 (Polaroid)
    c2 = make_linear_gradient_rgba(tsw, tsh, hex_rgba("#FAF8F3", 255), hex_rgba("#EFEAE0", 255), angle_deg=152.0)
    c2 = add_subtle_paper_grain(c2, strength=3.2, seed=8902)
    c2 = draw_recessed_aperture(c2, (int(tsw * 0.09), int(tsh * 0.085), int(tsw * 0.91), int(tsh * 0.72)), 4 * SS, "#2D2A26", "#1C1A18")
    d2 = ImageDraw.Draw(c2)
    # 拍立得宽下巴左侧细微日期暗印 + 右侧暖金迷你黑胶点
    d2.line([(int(tsw * 0.12), int(tsh * 0.84)), (int(tsw * 0.48), int(tsh * 0.84))], fill=hex_rgba("#9E9588", 185), width=2 * SS)
    vcx, vcy, vr = int(tsw * 0.83), int(tsh * 0.84), 8 * SS
    d2.ellipse((vcx - vr, vcy - vr, vcx + vr, vcy + vr), outline=hex_rgba("#C99738", 220), width=2 * SS)
    d2.ellipse((vcx - 2 * SS, vcy - 2 * SS, vcx + 2 * SS, vcy + 2 * SS), fill=hex_rgba("#C99738", 220))
    results.append(("pbr_fomz_style_2_polaroid.webp", finalize_thumb(c2)))

    # 卡 3：复古暖杏亚麻暗金框（彻底替换原粉雾星光低幼渐变卡）
    c3 = make_linear_gradient_rgba(tsw, tsh, hex_rgba("#F2E7D8", 255), hex_rgba("#E4D4BE", 255), angle_deg=148.0)
    c3 = add_subtle_paper_grain(c3, strength=3.8, seed=8903)
    # 细密亚麻经纬暗纹
    d3 = ImageDraw.Draw(c3)
    for ly in range(0, tsh, 6 * SS):
        d3.line([(0, ly), (tsw, ly)], fill=(176, 154, 124, 22), width=1 * SS)
    for lx in range(0, tsw, 8 * SS):
        d3.line([(lx, 0), (lx, tsh)], fill=(176, 154, 124, 18), width=1 * SS)
    # 复古双层拉丝暗金细线装帧框
    d3.rounded_rectangle(
        (int(tsw * 0.06), int(tsh * 0.055), int(tsw * 0.94), int(tsh * 0.945)),
        radius=8 * SS,
        outline=hex_rgba("#B8924C", 210),
        width=2 * SS,
    )
    d3.rounded_rectangle(
        (int(tsw * 0.095), int(tsh * 0.085), int(tsw * 0.905), int(tsh * 0.915)),
        radius=5 * SS,
        outline=hex_rgba("#C9A86A", 145),
        width=1 * SS,
    )
    c3 = draw_recessed_aperture(c3, (int(tsw * 0.145), int(tsh * 0.135), int(tsw * 0.855), int(tsh * 0.775)), 3 * SS, "#302A24", "#1E1A16")
    d3 = ImageDraw.Draw(c3)
    d3.line([(int(tsw * 0.30), int(tsh * 0.855)), (int(tsw * 0.70), int(tsh * 0.855))], fill=hex_rgba("#9E7D44", 195), width=2 * SS)
    results.append(("pbr_fomz_style_3_blush.webp", finalize_thumb(c3)))

    # 卡 4：复古活版邮戳明信片 (Postcard)
    c4 = make_linear_gradient_rgba(tsw, tsh, hex_rgba("#FAF7F0", 255), hex_rgba("#EFE9DD", 255), angle_deg=158.0)
    c4 = add_subtle_paper_grain(c4, strength=3.4, seed=8904)
    d4 = ImageDraw.Draw(c4)
    # 活版压印 5 格邮编框
    box_w = int(tsw * 0.095)
    box_h = int(tsh * 0.072)
    for i in range(5):
        bx = int(tsw * 0.10) + i * (box_w + 4 * SS)
        by = int(tsh * 0.085)
        d4.rectangle((bx, by, bx + box_w, by + box_h), outline=hex_rgba("#9E9486", 195), width=max(1, int(1.4 * SS)))
    # 极淡手工信笺横线
    for row in range(4):
        ry = int(tsh * (0.28 + row * 0.115))
        d4.line([(int(tsw * 0.10), ry), (int(tsw * 0.90), ry)], fill=hex_rgba("#D6CDC0", 175), width=1 * SS)
    # 右下角复古双环活版邮戳 + 波形销票线
    st_cx, st_cy, st_r = int(tsw * 0.76), int(tsh * 0.81), int(tsw * 0.14)
    d4.ellipse((st_cx - st_r, st_cy - st_r, st_cx + st_r, st_cy + st_r), outline=hex_rgba("#8F7C64", 205), width=2 * SS)
    d4.ellipse((st_cx - st_r + 5 * SS, st_cy - st_r + 5 * SS, st_cx + st_r - 5 * SS, st_cy + st_r - 5 * SS), outline=hex_rgba("#8F7C64", 155), width=1 * SS)
    d4.line([(st_cx - st_r + 4 * SS, st_cy), (st_cx + st_r - 4 * SS, st_cy)], fill=hex_rgba("#8F7C64", 175), width=1 * SS)
    for wy in (-4 * SS, 0, 4 * SS):
        d4.line([(int(tsw * 0.12), st_cy + wy), (st_cx - st_r - 6 * SS, st_cy + wy)], fill=hex_rgba("#A89E8E", 140), width=1 * SS)
    results.append(("pbr_fomz_style_4_postcard.webp", finalize_thumb(c4)))

    # 卡 5：极简杂志宽边白卡 (Magazine Story)
    c5 = make_linear_gradient_rgba(tsw, tsh, hex_rgba("#FAF9F5", 255), hex_rgba("#F1EFE9", 255), angle_deg=142.0)
    c5 = add_subtle_paper_grain(c5, strength=2.6, seed=8905)
    # 极简画廊宽白边比例（四周大呼吸留白 + 精致居中写真窗）
    c5 = draw_recessed_aperture(c5, (int(tsw * 0.16), int(tsh * 0.15), int(tsw * 0.84), int(tsh * 0.78)), 2 * SS, "#292826", "#1A1918")
    d5 = ImageDraw.Draw(c5)
    # 极简杂志底标双细线
    d5.line([(int(tsw * 0.16), int(tsh * 0.865)), (int(tsw * 0.44), int(tsh * 0.865))], fill=hex_rgba("#8E8A82", 180), width=2 * SS)
    d5.line([(int(tsw * 0.72), int(tsh * 0.865)), (int(tsw * 0.84), int(tsh * 0.865))], fill=hex_rgba("#B5AEA2", 160), width=2 * SS)
    results.append(("pbr_fomz_style_5_story.webp", finalize_thumb(c5)))

    return results


# =============================================================================
# 8.5 暖阳灰泥墙 3D 四面旋转明信片架 PBR 资产（1:1 复刻 docs/书架.mp4）
# =============================================================================

def bake_postcard_rack_assets() -> List[Tuple[str, Image.Image]]:
    """
    烘焙 5 份 3D 四面旋转明信片架离线 PBR 资产（总包严格控制在 2 MB 预算内）：
    1. pbr_rack_sunlit_wall.webp：地中海暖阳灰泥墙 + 斜射窗光 + 顶部 22% 暖奶油柔雾渐隐；
    2. pbr_rack_center_pole.webp：中央竖直拉丝铬钢圆柱立杆；
    3. pbr_rack_wire_pocket.webp：镀铬双横丝 + 两侧回折立丝插槽前栏网框（4px 外缘零 alpha）；
    4. pbr_postcard_kraft_back.webp：复古再生微点纹米褐明信片背面纸底（#DAC3A6 / #E0CEB7）；
    5. pbr_postcard_stamp_frame.webp：复古齿孔邮票边框 + 波浪形黑色油墨邮戳圆印（4px 外缘零 alpha）。
    """
    results: List[Tuple[str, Image.Image]] = []

    # ------------------------------------------------------------------
    # 1. pbr_rack_sunlit_wall.webp (540 x 1170, < 60 KB)
    # ------------------------------------------------------------------
    ww, wh = 540, 1170
    # 贴近蓝本 docs/书架.mp4 k00 的暖阳灰泥墙色板：
    # 受光高光 #F3DFC1 -> 中调暖杏 #DFB990 -> 暗部暖陶土 #C49B70
    gw, gh = 180, 390
    wall_low = Image.new("RGB", (gw, gh))
    wpx = wall_low.load()
    c_wall_lit = hex_rgb("#F3DFC1")
    c_wall_base = hex_rgb("#DFB990")
    c_wall_shade = hex_rgb("#C49B70")

    for y in range(gh):
        ny = y / max(gh - 1, 1)
        for x in range(gw):
            nx = x / max(gw - 1, 1)
            # 左上受光暖亮 -> 中段暖杏 -> 右下暖陶土暗部
            diag = 0.46 * nx + 0.54 * ny
            if diag < 0.48:
                base = lerp_rgb(c_wall_lit, c_wall_base, diag / 0.48)
            else:
                base = lerp_rgb(c_wall_base, c_wall_shade, (diag - 0.48) / 0.52)

            r, g, b = float(base[0]), float(base[1]), float(base[2])

            # 极细微灰泥/壁纸起伏肌理（自然不脏）
            plaster_wave = (
                0.5 * math.sin(nx * 10.5 + ny * 7.2)
                + 0.3 * math.cos(nx * 18.0 - ny * 13.5)
                + 0.2 * math.sin(nx * 27.0 + ny * 21.0)
            ) * 1.8
            r += plaster_wave
            g += plaster_wave * 0.94
            b += plaster_wave * 0.88
            wpx[x, y] = (clamp255(r), clamp255(g), clamp255(b))

    wall_rgba = wall_low.resize((ww, wh), Image.Resampling.BICUBIC).convert("RGBA")

    # 低频多尺度石灰灰泥斑驳感（双线性上采样低频噪声 sigma=18px，幅值 ±6 RGB，消除纯数字线性渐变感）
    plaster_rng = random.Random(91011)
    coarse_w, coarse_h = max(12, ww // 22), max(24, wh // 22)
    coarse_raw = [plaster_rng.uniform(-1.0, 1.0) for _ in range(coarse_w * coarse_h)]
    coarse_mean = sum(coarse_raw) / len(coarse_raw)
    coarse_l = Image.new("L", (coarse_w, coarse_h))
    coarse_l.putdata([clamp255(128.0 + (v - coarse_mean) * 64.0) for v in coarse_raw])
    coarse_up = coarse_l.resize((ww, wh), Image.Resampling.BILINEAR).filter(ImageFilter.GaussianBlur(18))

    mid_w, mid_h = max(24, ww // 9), max(48, wh // 9)
    mid_raw = [plaster_rng.uniform(-1.0, 1.0) for _ in range(mid_w * mid_h)]
    mid_mean = sum(mid_raw) / len(mid_raw)
    mid_l = Image.new("L", (mid_w, mid_h))
    mid_l.putdata([clamp255(128.0 + (v - mid_mean) * 48.0) for v in mid_raw])
    mid_up = mid_l.resize((ww, wh), Image.Resampling.BILINEAR).filter(ImageFilter.GaussianBlur(7))

    # 融合双尺度噪声并归一化到约 ±6 RGB（暖石灰通道微调）
    c_bytes = coarse_up.tobytes()
    m_bytes = mid_up.tobytes()
    comb = [0.72 * (c_bytes[i] - 128) + 0.28 * (m_bytes[i] - 128) for i in range(ww * wh)]
    max_abs = max(max(abs(v) for v in comb), 1.0)
    scale_amp = 6.0 / max_abs
    mottle_r = Image.new("L", (ww, wh))
    mottle_g = Image.new("L", (ww, wh))
    mottle_b = Image.new("L", (ww, wh))
    mottle_r.putdata([clamp255(128.0 + v * scale_amp) for v in comb])
    mottle_g.putdata([clamp255(128.0 + v * scale_amp * 0.94) for v in comb])
    mottle_b.putdata([clamp255(128.0 + v * scale_amp * 0.86) for v in comb])
    wr, wg, wb, wa = wall_rgba.split()
    wr = ImageChops.add(wr, mottle_r, offset=-128)
    wg = ImageChops.add(wg, mottle_g, offset=-128)
    wb = ImageChops.add(wb, mottle_b, offset=-128)
    wall_rgba = Image.merge("RGBA", (wr, wg, wb, wa))

    # 2 道柔和斜向午后窗棂光影带（倾斜角约 -38°，从左上斜向右下方，tan(38°) ≈ 0.781）
    slope_tan = math.tan(math.radians(38.0))
    # 1) 主暗影带：穿过画面左中至右下，宽度约屏宽 22%，高斯模糊半径 26px，压暗约 13% 呈暖赭棕 #BC9A74
    main_shadow_layer = Image.new("RGBA", (ww, wh), (0, 0, 0, 0))
    d_sh = ImageDraw.Draw(main_shadow_layer)
    # 以水平宽度 22% 屏宽换算沿法线带宽（垂直跨度 dy ≈ band_w / sin(38°)）
    band_w_px = ww * 0.22
    band_dy = band_w_px / math.sin(math.radians(38.0))
    y_left_mid = wh * 0.36
    y_right_mid = y_left_mid + ww * slope_tan
    d_sh.polygon(
        [
            (-60, int(y_left_mid - 60 * slope_tan - band_dy * 0.5)),
            (ww + 60, int(y_right_mid + 60 * slope_tan - band_dy * 0.5)),
            (ww + 60, int(y_right_mid + 60 * slope_tan + band_dy * 0.5)),
            (-60, int(y_left_mid - 60 * slope_tan + band_dy * 0.5)),
        ],
        fill=hex_rgba("#BC9A74", int(round(255 * 0.48))),
    )
    # 右下角极轻柔二次窗框远影
    y_left_low = wh * 0.84
    y_right_low = y_left_low + ww * slope_tan
    d_sh.polygon(
        [
            (-60, int(y_left_low - 60 * slope_tan - band_dy * 0.42)),
            (ww + 60, int(y_right_low + 60 * slope_tan - band_dy * 0.42)),
            (ww + 60, int(y_right_low + 60 * slope_tan + band_dy * 0.42)),
            (-60, int(y_left_low - 60 * slope_tan + band_dy * 0.42)),
        ],
        fill=hex_rgba("#BC9A74", int(round(255 * 0.32))),
    )
    main_shadow_layer = main_shadow_layer.filter(ImageFilter.GaussianBlur(26))
    wall_rgba = Image.alpha_composite(wall_rgba, main_shadow_layer)

    # 2) 次级亮光带：同倾角 -38° 斜切书架中上部，提升午后暖金空气感
    sun_beam_layer = Image.new("RGBA", (ww, wh), (0, 0, 0, 0))
    d_sun = ImageDraw.Draw(sun_beam_layer)
    beam_dy = (ww * 0.24) / math.sin(math.radians(38.0))
    y_beam_left = wh * 0.14
    y_beam_right = y_beam_left + ww * slope_tan
    d_sun.polygon(
        [
            (-60, int(y_beam_left - 60 * slope_tan - beam_dy * 0.5)),
            (ww + 60, int(y_beam_right + 60 * slope_tan - beam_dy * 0.5)),
            (ww + 60, int(y_beam_right + 60 * slope_tan + beam_dy * 0.5)),
            (-60, int(y_beam_left - 60 * slope_tan + beam_dy * 0.5)),
        ],
        fill=hex_rgba("#F5E2C6", int(round(255 * 0.34))),
    )
    # 主暗影带下方再配一条轻柔斜射暖光，强化窗格明暗节奏
    y_beam2_left = wh * 0.62
    y_beam2_right = y_beam2_left + ww * slope_tan
    d_sun.polygon(
        [
            (-60, int(y_beam2_left - 60 * slope_tan - beam_dy * 0.38)),
            (ww + 60, int(y_beam2_right + 60 * slope_tan - beam_dy * 0.38)),
            (ww + 60, int(y_beam2_right + 60 * slope_tan + beam_dy * 0.38)),
            (-60, int(y_beam2_left - 60 * slope_tan + beam_dy * 0.38)),
        ],
        fill=hex_rgba("#F2DCBE", int(round(255 * 0.24))),
    )
    sun_beam_layer = sun_beam_layer.filter(ImageFilter.GaussianBlur(28))
    wall_rgba = Image.alpha_composite(wall_rgba, sun_beam_layer)

    # 2.5) 金属架体柔和环境投影（x ∈ [0.34, 0.78], y ∈ [0.22, 0.96]，右下偏移 (+18px, +14px)，模糊 24px，alpha 0.11，#6E4E30）
    rack_ambient_shadow = Image.new("RGBA", (ww, wh), (0, 0, 0, 0))
    d_rack_sh = ImageDraw.Draw(rack_ambient_shadow)
    d_rack_sh.rounded_rectangle(
        (
            int(round(ww * 0.34)) + 18,
            int(round(wh * 0.22)) + 14,
            int(round(ww * 0.78)) + 18,
            int(round(wh * 0.96)) + 14,
        ),
        radius=36,
        fill=hex_rgba("#6E4E30", int(round(255 * 0.11))),
    )
    rack_ambient_shadow = rack_ambient_shadow.filter(ImageFilter.GaussianBlur(24))
    wall_rgba = Image.alpha_composite(wall_rgba, rack_ambient_shadow)

    # 2.6) 3D 金属架底部方形底座与中轴下段「落地环境漫反射软影」
    #      x ∈ [0.22, 0.80], y ∈ [0.76, 0.90]，中心微偏右下 (+14px, +18px)，
    #      GaussianBlur(radius=30px)，#4E361E alpha 0.09，令金属架在视觉上真实锚定于暖阳空间
    rack_base_ao_shadow = Image.new("RGBA", (ww, wh), (0, 0, 0, 0))
    d_base_ao = ImageDraw.Draw(rack_base_ao_shadow)
    d_base_ao.ellipse(
        (
            int(round(ww * 0.22)) + 14,
            int(round(wh * 0.76)) + 18,
            int(round(ww * 0.80)) + 14,
            int(round(wh * 0.90)) + 18,
        ),
        fill=hex_rgba("#4E361E", int(round(255 * 0.09))),
    )
    rack_base_ao_shadow = rack_base_ao_shadow.filter(ImageFilter.GaussianBlur(30))
    wall_rgba = Image.alpha_composite(wall_rgba, rack_base_ao_shadow)

    # 3) 顶部标题区 0%~22% 空气感水平双色平滑雾层：
    #    左上 x < 0.45 偏向暖奶油白 #F1E3D1，右上 x > 0.55 融入柔和淡陶土粉雾 #DDBEB0
    mist_low = Image.new("RGBA", (gw, gh), (0, 0, 0, 0))
    mpx = mist_low.load()
    c_mist_left = hex_rgb("#F1E3D1")
    c_mist_right = hex_rgb("#DDBEB0")
    mist_limit_y = int(gh * 0.24)
    for y in range(mist_limit_y):
        ny = y / max(gh - 1, 1)
        # 0%~22% 向下平滑渐隐
        t = max(0.0, min(1.0, (0.22 - ny) / 0.22))
        smooth_t = t * t * (3.0 - 2.0 * t)
        for x in range(gw):
            nx = x / max(gw - 1, 1)
            # 水平双色平滑过渡：x < 0.45 为暖奶油白 #F1E3D1，x > 0.55 为淡陶土粉雾 #DDBEB0
            ht = max(0.0, min(1.0, (nx - 0.45) / 0.10))
            smooth_ht = ht * ht * (3.0 - 2.0 * ht)
            rgb = lerp_rgb(c_mist_left, c_mist_right, smooth_ht)
            center_glow = math.exp(-(((nx - 0.54) / 0.40) ** 2 + ((ny - 0.085) / 0.095) ** 2))
            alpha = clamp255(255.0 * smooth_t * (0.80 + 0.12 * center_glow))
            mpx[x, y] = (rgb[0], rgb[1], rgb[2], alpha)
    mist_layer = mist_low.resize((ww, wh), Image.Resampling.BICUBIC)
    wall_rgba = Image.alpha_composite(wall_rgba, mist_layer)

    wall_img = wall_rgba.convert("RGB")
    # 极细微灰泥/微颗粒壁纸肌理（幅度 ±3.5 RGB，自然不脏）
    wall_img = add_subtle_paper_grain(wall_img, strength=1.75, seed=9101)
    results.append(("pbr_rack_sunlit_wall.webp", wall_img))

    # ------------------------------------------------------------------
    # 2. pbr_rack_center_pole.webp (64 x 1024 RGBA, 左右外沿 4px 严格 max_alpha == 0)
    # ------------------------------------------------------------------
    pw, ph = 64, 1024
    pole_strip = Image.new("RGBA", (pw, 1))
    ppx = pole_strip.load()
    # 对齐蓝本 k00 粉质哑光铝管：
    # 左右外缘提亮至暖铝灰（左缘 #726D66、右缘 #645F59），主漫反射亮带拉宽至 #ACA7A0 -> #BEB8AF；
    # 保留受光左侧 18% #D9C2A5 暖墙弹射光；左右外沿 4px 严格零 alpha + 1.5px 平滑抗锯齿过渡
    c_left_edge = hex_rgb("#726D66")
    c_left_hi = hex_rgb("#ACA7A0")
    c_mid_body = hex_rgb("#B5B0A8")
    c_right_hi = hex_rgb("#BEB8AF")
    c_right_soft = hex_rgb("#7A756E")
    c_right_edge = hex_rgb("#645F59")
    c_wall_bounce = hex_rgb("#D9C2A5")
    profile = [
        (0.00, c_left_edge),
        (0.16, c_left_hi),
        (0.44, c_mid_body),
        (0.68, c_right_hi),
        (0.84, c_right_soft),
        (1.00, c_right_edge),
    ]
    guard_px = 4
    aa_px = 1.5
    tube_span = max((pw - 1) - 2 * guard_px, 1)
    for x in range(pw):
        if x < guard_px or x >= pw - guard_px:
            ppx[x, 0] = (*c_left_edge, 0) if x < guard_px else (*c_right_edge, 0)
            continue
        u = (x - guard_px) / tube_span
        rgb = profile[-1][1]
        for idx in range(len(profile) - 1):
            u0, c0 = profile[idx]
            u1, c1 = profile[idx + 1]
            if u0 <= u <= u1:
                t = (u - u0) / max(u1 - u0, 1e-6)
                rgb = lerp_rgb(c0, c1, t)
                break
        # 受光左侧 u ∈ [0.08, 0.28] 平滑混入 18% 暖阳墙面弹射光 #D9C2A5
        if 0.04 <= u <= 0.34:
            if u < 0.08:
                bt = (u - 0.04) / 0.04
                bounce_w = 0.18 * (bt * bt * (3.0 - 2.0 * bt))
            elif u <= 0.28:
                bounce_w = 0.18
            else:
                bt = (0.34 - u) / 0.06
                bounce_w = 0.18 * (bt * bt * (3.0 - 2.0 * bt))
            rgb = lerp_rgb(rgb, c_wall_bounce, bounce_w)
        # 管体左右外沿 1.5px 平滑抗锯齿过渡
        dist_edge = min(x - guard_px, (pw - 1 - guard_px) - x) + 0.5
        if dist_edge < aa_px:
            at = max(0.0, min(1.0, dist_edge / aa_px))
            alpha_edge = clamp255(255.0 * (at * at * (3.0 - 2.0 * at)))
        else:
            alpha_edge = 255
        ppx[x, 0] = (rgb[0], rgb[1], rgb[2], alpha_edge)
    pole_img = pole_strip.resize((pw, ph), Image.Resampling.BILINEAR)
    # 纵向柔光衰减曲线（顶部 y=0.14 保持 1.08× 柔雾亮灰，中下部 y=0.55..0.95 平滑过渡至 0.90× 模拟卡片遮挡 AO）
    # 同时保留顶部 0% ~ 14% 平滑垂直渐隐至完全透明
    pole_px = pole_img.load()
    fade_h = max(int(round(ph * 0.14)), 1)
    for y in range(ph):
        ny = y / max(ph - 1, 1)
        if ny <= 0.14:
            v_gain = 1.08
        elif ny <= 0.55:
            vt = (ny - 0.14) / (0.55 - 0.14)
            sv = vt * vt * (3.0 - 2.0 * vt)
            v_gain = lerp(1.08, 1.00, sv)
        elif ny <= 0.95:
            vt = (ny - 0.55) / (0.95 - 0.55)
            sv = vt * vt * (3.0 - 2.0 * vt)
            v_gain = lerp(1.00, 0.90, sv)
        else:
            v_gain = 0.90

        if y < fade_h:
            ft = y / fade_h
            alpha_fade = ft * ft * (3.0 - 2.0 * ft)
        else:
            alpha_fade = 1.0

        for x in range(pw):
            pr, pg, pb, pa = pole_px[x, y]
            pole_px[x, y] = (
                clamp255(pr * v_gain),
                clamp255(pg * v_gain),
                clamp255(pb * v_gain),
                int(round(pa * alpha_fade)),
            )
    pole_img = add_subtle_paper_grain(pole_img, strength=1.5, seed=9102)
    results.append(("pbr_rack_center_pole.webp", pole_img))

    # ------------------------------------------------------------------
    # 3. pbr_rack_wire_pocket.webp (360 x 150 RGBA, 4px 外缘严格 max_alpha == 0)
    # ------------------------------------------------------------------
    kw, kh = 360, 150
    ksw, ksh = kw * SS, kh * SS
    pocket = Image.new("RGBA", (ksw, ksh), (0, 0, 0, 0))

    margin_x = 18 * SS
    margin_top = 22 * SS
    margin_bot = 20 * SS
    left_x = margin_x
    right_x = ksw - margin_x
    top_bar_y = margin_top + 16 * SS
    bot_bar_y = ksh - margin_bot - 12 * SS
    # 底沿承托双横丝（前底丝 + 稍偏上内侧的承托底丝，托住明信片下缘）
    support_bar_y = bot_bar_y - 10 * SS
    # 镀铬丝条增粗至 3.2~3.5px 立体金属管状（超采样后约 6.8~7px）
    wire_w = max(5, int(6.8 * SS))

    # 柔和投射阴影层（位于金属丝下方，边缘余弦羽化确保 4px 外缘严格零 alpha）
    sh_layer = Image.new("RGBA", (ksw, ksh), (0, 0, 0, 0))
    sh_draw = ImageDraw.Draw(sh_layer)
    sh_off_y = 6 * SS
    sh_col = (56, 42, 28, 102)
    sh_draw.line([(left_x, top_bar_y + sh_off_y), (right_x, top_bar_y + sh_off_y)], fill=sh_col, width=wire_w + 2 * SS)
    sh_draw.line([(left_x, bot_bar_y + sh_off_y), (right_x, bot_bar_y + sh_off_y)], fill=sh_col, width=wire_w + 2 * SS)
    sh_draw.line([(left_x, top_bar_y + sh_off_y), (left_x, bot_bar_y + sh_off_y)], fill=sh_col, width=wire_w + SS)
    sh_draw.line([(right_x, top_bar_y + sh_off_y), (right_x, bot_bar_y + sh_off_y)], fill=sh_col, width=wire_w + SS)
    sh_layer = sh_layer.filter(ImageFilter.GaussianBlur(3.2 * SS))
    sh_layer = apply_edge_cosine_feather_mask(sh_layer, feather_fraction=0.14, zero_guard_px=6 * SS)
    pocket = Image.alpha_composite(pocket, sh_layer)

    # 镀铬金属管状三段渐变绘制工具（#4A4743 暗底 -> #6E6A64 过渡 -> #F5F4F0 圆柱高光）
    wire_layer = Image.new("RGBA", (ksw, ksh), (0, 0, 0, 0))
    wd = ImageDraw.Draw(wire_layer)

    def draw_chrome_tube(p0: Tuple[int, int], p1: Tuple[int, int], thickness: int, horizontal: bool = True) -> None:
        # 1. 深暗金属轮廓底边 (#4A4743)
        off_dark = (0, max(1, int(1.3 * SS))) if horizontal else (max(1, int(1.3 * SS)), 0)
        wd.line(
            [(p0[0] + off_dark[0], p0[1] + off_dark[1]), (p1[0] + off_dark[0], p1[1] + off_dark[1])],
            fill=(74, 71, 67, 245),
            width=thickness,
        )
        # 2. 中灰铬钢管身 (#6E6A64 -> #A4A099)
        wd.line([p0, p1], fill=(110, 106, 100, 252), width=thickness)
        wd.line([p0, p1], fill=(172, 168, 162, 250), width=max(2, int(thickness * 0.72)))
        # 3. 顶部圆柱亮白高光反射 (#F5F4F0)
        hi_off = (0, -max(1, int(0.9 * SS))) if horizontal else (-max(1, int(0.9 * SS)), 0)
        wd.line(
            [(p0[0] + hi_off[0], p0[1] + hi_off[1]), (p1[0] + hi_off[0], p1[1] + hi_off[1])],
            fill=(245, 244, 240, 250),
            width=max(2, int(thickness * 0.36)),
        )

    # 两侧 U 形折弯向后回折支撑丝（完整立体托篮纵深）
    return_dx = 15 * SS
    return_dy = -13 * SS
    back_wire_w = max(4, int(wire_w * 0.80))
    draw_chrome_tube((left_x, top_bar_y), (left_x + return_dx, top_bar_y + return_dy), back_wire_w, horizontal=False)
    draw_chrome_tube((right_x, top_bar_y), (right_x - return_dx, top_bar_y + return_dy), back_wire_w, horizontal=False)
    draw_chrome_tube((left_x, bot_bar_y), (left_x + return_dx, bot_bar_y + return_dy), back_wire_w, horizontal=False)
    draw_chrome_tube((right_x, bot_bar_y), (right_x - return_dx, bot_bar_y + return_dy), back_wire_w, horizontal=False)
    # U 形后侧立丝
    draw_chrome_tube(
        (left_x + return_dx, top_bar_y + return_dy),
        (left_x + return_dx, bot_bar_y + return_dy),
        max(3, int(wire_w * 0.70)),
        horizontal=False,
    )
    draw_chrome_tube(
        (right_x - return_dx, top_bar_y + return_dy),
        (right_x - return_dx, bot_bar_y + return_dy),
        max(3, int(wire_w * 0.70)),
        horizontal=False,
    )

    # 底沿内侧承托横丝（构成双横丝托底）
    draw_chrome_tube(
        (left_x + return_dx, support_bar_y),
        (right_x - return_dx, support_bar_y),
        max(4, int(wire_w * 0.78)),
        horizontal=True,
    )

    # 前景 U 形左右立丝 + 上下主横丝
    draw_chrome_tube((left_x, top_bar_y), (left_x, bot_bar_y), wire_w, horizontal=False)
    draw_chrome_tube((right_x, top_bar_y), (right_x, bot_bar_y), wire_w, horizontal=False)
    draw_chrome_tube((left_x, top_bar_y), (right_x, top_bar_y), wire_w, horizontal=True)
    draw_chrome_tube((left_x, bot_bar_y), (right_x, bot_bar_y), wire_w, horizontal=True)

    # 四角圆润金属折弯焊点高光
    for cx, cy in ((left_x, top_bar_y), (right_x, top_bar_y), (left_x, bot_bar_y), (right_x, bot_bar_y)):
        r = wire_w // 2 + SS
        wd.ellipse((cx - r, cy - r, cx + r, cy + r), fill=(110, 106, 100, 250))
        r_hi = max(2, r - SS)
        wd.ellipse((cx - r_hi, cy - r_hi, cx + r_hi, cy + r_hi), fill=(245, 244, 240, 248))

    wire_layer = apply_edge_cosine_feather_mask(wire_layer, feather_fraction=0.08, zero_guard_px=6 * SS)
    pocket = Image.alpha_composite(pocket, wire_layer)
    pocket_out = downsample(pocket, kw, kh)
    results.append(("pbr_rack_wire_pocket.webp", pocket_out))

    # ------------------------------------------------------------------
    # 4. pbr_postcard_kraft_back.webp (560 x 812 RGB)
    # ------------------------------------------------------------------
    bw, bh = 560, 812
    # 精确复刻 docs/书架.mp4 k12_9.05s.png 复古再生微点纹米褐卡纸 (#E0CEB7 -> #DAC3A6)
    kraft = make_linear_gradient_rgba(bw, bh, hex_rgba("#E1D0BA", 255), hex_rgba("#D8C1A4", 255), angle_deg=150.0).convert("RGB")
    kraft = add_subtle_paper_grain(kraft, strength=4.2, seed=9104)

    # 真实细腻再生纸纤维斑点（深棕微点 + 浅燕麦微点 + 细短纸纤维）
    rng = random.Random(91040)
    kdraw = ImageDraw.Draw(kraft, "RGBA")
    for _ in range(1600):
        fx = rng.randint(0, bw - 1)
        fy = rng.randint(0, bh - 1)
        if rng.random() < 0.68:
            # 深褐再生纤维微点
            col = (rng.randint(115, 148), rng.randint(96, 122), rng.randint(74, 96), rng.randint(36, 86))
        else:
            # 浅米纸浆微点
            col = (rng.randint(232, 246), rng.randint(220, 236), rng.randint(200, 218), rng.randint(34, 72))
        rad = 1 if rng.random() < 0.82 else 2
        if rad == 1:
            kdraw.point((fx, fy), fill=col)
        else:
            kdraw.ellipse((fx, fy, fx + 1, fy + 1), fill=col)

    for _ in range(140):
        fx = rng.randint(4, bw - 5)
        fy = rng.randint(4, bh - 5)
        ang = rng.uniform(0.0, math.pi * 2.0)
        ln = rng.uniform(2.5, 6.5)
        kdraw.line(
            [(fx, fy), (fx + math.cos(ang) * ln, fy + math.sin(ang) * ln)],
            fill=(136, 114, 88, rng.randint(26, 52)),
            width=1,
        )

    # 左上 38° 对角微卷受光渐变 + 纤维微起伏光影场：
    # 左上角提亮 +3.5% 暖白纸面受光（#F8EFE2 alpha 0.05），右下角压暗 -5.5% 柔和纸角垂影（#5A432B alpha 0.06）
    curl_w, curl_h = max(32, bw // 4), max(32, bh // 4)
    rad38 = math.radians(38.0)
    dx38, dy38 = math.cos(rad38), math.sin(rad38)
    span38 = abs(dx38) * (curl_w - 1) + abs(dy38) * (curl_h - 1)
    inv_span38 = 1.0 / max(span38, 1.0)
    lit_layer_low = Image.new("RGBA", (curl_w, curl_h), (0, 0, 0, 0))
    shade_layer_low = Image.new("RGBA", (curl_w, curl_h), (0, 0, 0, 0))
    lit_px = lit_layer_low.load()
    shade_px = shade_layer_low.load()
    c_paper_lit = hex_rgb("#F8EFE2")
    c_paper_shade = hex_rgb("#5A432B")
    lit_max_a = 255.0 * 0.05
    shade_max_a = 255.0 * 0.06

    # 同时构造极柔和的纸面微卷明度系数（+3.5% 左上 -> -5.5% 右下 + 低频纤维微起伏）
    k_rgba = kraft.convert("RGBA")
    kp = k_rgba.load()
    for cy in range(curl_h):
        ny = cy / max(curl_h - 1, 1)
        for cx in range(curl_w):
            nx = cx / max(curl_w - 1, 1)
            proj = (cx * dx38 + cy * dy38) * inv_span38
            proj = max(0.0, min(1.0, proj))
            # 左上角微卷受光（proj < 0.56 平滑衰减）
            tl_t = max(0.0, min(1.0, (0.56 - proj) / 0.56))
            tl_smooth = tl_t * tl_t * (3.0 - 2.0 * tl_t)
            # 右下角微卷垂影（proj > 0.44 平滑增强）
            br_t = max(0.0, min(1.0, (proj - 0.44) / 0.56))
            br_smooth = br_t * br_t * (3.0 - 2.0 * br_t)
            # 低频纸张纤维微起伏（消除背面中段平坦贴图感）
            fiber_ripple = 0.5 + 0.5 * math.sin(nx * 9.5 + ny * 6.8) * math.cos(nx * 5.2 - ny * 8.4)
            lit_a = clamp255(lit_max_a * tl_smooth * (0.88 + 0.12 * fiber_ripple))
            shade_a = clamp255(shade_max_a * br_smooth * (0.90 + 0.10 * (1.0 - fiber_ripple)))
            lit_px[cx, cy] = (c_paper_lit[0], c_paper_lit[1], c_paper_lit[2], lit_a)
            shade_px[cx, cy] = (c_paper_shade[0], c_paper_shade[1], c_paper_shade[2], shade_a)

    # 应用 +3.5% 左上提亮与 -5.5% 右下压暗的物理受光曲面调制（低分构造后双三次上采样）
    gain_low = Image.new("L", (curl_w, curl_h))
    gpx = gain_low.load()
    for cy in range(curl_h):
        ny = cy / max(curl_h - 1, 1)
        for cx in range(curl_w):
            nx = cx / max(curl_w - 1, 1)
            proj = max(0.0, min(1.0, (cx * dx38 + cy * dy38) * inv_span38))
            tl_t = max(0.0, min(1.0, (0.52 - proj) / 0.52))
            br_t = max(0.0, min(1.0, (proj - 0.48) / 0.52))
            tl_s = tl_t * tl_t * (3.0 - 2.0 * tl_t)
            br_s = br_t * br_t * (3.0 - 2.0 * br_t)
            undulation = 0.004 * math.sin(nx * 8.0 + ny * 5.5)
            # 128 代表 1.000 增益，±1 对应约 0.25% 亮度变化
            delta_frac = 0.035 * tl_s - 0.055 * br_s + undulation
            gpx[cx, cy] = clamp255(128.0 + delta_frac * 400.0)
    gain_full = gain_low.resize((bw, bh), Image.Resampling.BICUBIC)
    gain_bytes = gain_full.tobytes()
    r_ch, g_ch, b_ch, a_ch = k_rgba.split()
    r_bytes = r_ch.tobytes()
    g_bytes = g_ch.tobytes()
    b_bytes = b_ch.tobytes()
    r_mod = bytearray(bw * bh)
    g_mod = bytearray(bw * bh)
    b_mod = bytearray(bw * bh)
    for i in range(bw * bh):
        mult = 1.0 + (gain_bytes[i] - 128) / 400.0
        rv = int(r_bytes[i] * mult + 0.5)
        gv = int(g_bytes[i] * mult + 0.5)
        bv = int(b_bytes[i] * mult + 0.5)
        r_mod[i] = 0 if rv < 0 else (255 if rv > 255 else rv)
        g_mod[i] = 0 if gv < 0 else (255 if gv > 255 else gv)
        b_mod[i] = 0 if bv < 0 else (255 if bv > 255 else bv)
    k_rgba = Image.merge(
        "RGBA",
        (
            Image.frombytes("L", (bw, bh), bytes(r_mod)),
            Image.frombytes("L", (bw, bh), bytes(g_mod)),
            Image.frombytes("L", (bw, bh), bytes(b_mod)),
            a_ch,
        ),
    )

    lit_layer = lit_layer_low.resize((bw, bh), Image.Resampling.BICUBIC)
    shade_layer = shade_layer_low.resize((bw, bh), Image.Resampling.BICUBIC)
    k_rgba = Image.alpha_composite(k_rgba, lit_layer)
    k_rgba = Image.alpha_composite(k_rgba, shade_layer)

    # 卡片最外 6px 边缘：2× 超采样绘制 1.5px 极细纸张裁切微高光（左上）与微暗边（右下）
    edge_ss = Image.new("RGBA", (bw * SS, bh * SS), (0, 0, 0, 0))
    ed = ImageDraw.Draw(edge_ss)
    ew, eh = bw * SS, bh * SS
    cut_inset = int(round(3.0 * SS))   # 位于最外 6px 裁切带内侧
    cut_w = int(round(1.5 * SS))       # 1.5px 极细纸张裁切倒角线
    # 外缘微弱裁纸厚度底框
    ed.rectangle((0, 0, ew - 1, eh - 1), outline=(146, 124, 98, 92), width=2 * SS)
    # 左上 1.5px 纸张裁切微高光
    ed.line([(cut_inset, cut_inset), (ew - cut_inset - 1, cut_inset)], fill=hex_rgba("#F8EFE2", 148), width=cut_w)
    ed.line([(cut_inset, cut_inset), (cut_inset, eh - cut_inset - 1)], fill=hex_rgba("#F8EFE2", 118), width=cut_w)
    # 右下 1.5px 纸张裁切微暗边
    ed.line([(cut_inset, eh - cut_inset - 1), (ew - cut_inset - 1, eh - cut_inset - 1)], fill=hex_rgba("#5A432B", 132), width=cut_w)
    ed.line([(ew - cut_inset - 1, cut_inset), (ew - cut_inset - 1, eh - cut_inset - 1)], fill=hex_rgba("#5A432B", 108), width=cut_w)
    edge_layer = downsample(edge_ss, bw, bh)
    kraft = Image.alpha_composite(k_rgba, edge_layer).convert("RGB")
    results.append(("pbr_postcard_kraft_back.webp", kraft))

    # ------------------------------------------------------------------
    # 5. pbr_postcard_stamp_frame.webp (320 x 210 RGBA, 4px 外缘严格 max_alpha == 0)
    # ------------------------------------------------------------------
    sw, sh = 320, 210
    ssw, ssh = sw * SS, sh * SS
    stamp_canvas = Image.new("RGBA", (ssw, ssh), (0, 0, 0, 0))

    # 右侧复古齿孔邮票纸框（内部相片窗透明镂空，直接叠在迷你照片缩略图上）
    st_l, st_t = int(ssw * 0.42), int(ssh * 0.12)
    st_r, st_b = int(ssw * 0.94), int(ssh * 0.88)
    border_t = int(11 * SS)

    stamp_paper = Image.new("RGBA", (ssw, ssh), (0, 0, 0, 0))
    sp_draw = ImageDraw.Draw(stamp_paper)
    sp_draw.rectangle((st_l, st_t, st_r, st_b), fill=hex_rgba("#F2E9DB", 250))

    # 内部照片窗透明抠空（保留邮票四边齿孔白边）
    inner_l, inner_t = st_l + border_t, st_t + border_t
    inner_r, inner_b = st_r - border_t, st_b - border_t
    sp_draw.rectangle((inner_l, inner_t, inner_r, inner_b), fill=(0, 0, 0, 0))
    # 内框细暗边
    sp_draw.rectangle((inner_l - SS, inner_t - SS, inner_r + SS, inner_b + SS), outline=(145, 130, 110, 110), width=SS)

    # 四边复古圆形邮票齿孔裁切
    perf_r = int(4.2 * SS)
    perf_step = int(12.5 * SS)
    for px_pos in range(st_l + perf_step // 2, st_r, perf_step):
        sp_draw.ellipse((px_pos - perf_r, st_t - perf_r, px_pos + perf_r, st_t + perf_r), fill=(0, 0, 0, 0))
        sp_draw.ellipse((px_pos - perf_r, st_b - perf_r, px_pos + perf_r, st_b + perf_r), fill=(0, 0, 0, 0))
    for py_pos in range(st_t + perf_step // 2, st_b, perf_step):
        sp_draw.ellipse((st_l - perf_r, py_pos - perf_r, st_l + perf_r, py_pos + perf_r), fill=(0, 0, 0, 0))
        sp_draw.ellipse((st_r - perf_r, py_pos - perf_r, st_r + perf_r, py_pos + perf_r), fill=(0, 0, 0, 0))

    # 邮票纸边微弱投影
    st_sh = Image.new("RGBA", (ssw, ssh), (0, 0, 0, 0))
    st_sh.paste((66, 52, 38, 72), (2 * SS, 3 * SS), stamp_paper.split()[3])
    st_sh = st_sh.filter(ImageFilter.GaussianBlur(2.4 * SS))
    stamp_canvas = Image.alpha_composite(stamp_canvas, st_sh)
    stamp_canvas = Image.alpha_composite(stamp_canvas, stamp_paper)

    # 邮票齿孔内框底部与右侧叠加 1.5px 柔和纸张贴合投影（#5A4733, alpha 0.24）
    inner_sh = Image.new("RGBA", (ssw, ssh), (0, 0, 0, 0))
    ish_draw = ImageDraw.Draw(inner_sh)
    inner_sh_w = max(2, int(round(1.5 * SS)))
    inner_sh_col = hex_rgba("#5A4733", int(round(255 * 0.24)))
    ish_draw.line(
        [(inner_l, inner_b - inner_sh_w // 2), (inner_r, inner_b - inner_sh_w // 2)],
        fill=inner_sh_col,
        width=inner_sh_w,
    )
    ish_draw.line(
        [(inner_r - inner_sh_w // 2, inner_t), (inner_r - inner_sh_w // 2, inner_b)],
        fill=inner_sh_col,
        width=inner_sh_w,
    )
    inner_sh = inner_sh.filter(ImageFilter.GaussianBlur(0.75 * SS))
    stamp_canvas = Image.alpha_composite(stamp_canvas, inner_sh)

    # 左侧叠加波浪形黑色油墨销票线 + 双环圆形邮戳（复刻 k12_9.05s.png）
    ink_layer = Image.new("RGBA", (ssw, ssh), (0, 0, 0, 0))
    idraw = ImageDraw.Draw(ink_layer)
    # 油墨基色加深至复古炭墨 #26211C（alpha 185..205）
    ink = hex_rgba("#26211C", 205)
    ink_soft = hex_rgba("#26211C", 185)

    # 双环圆形邮戳圆印（压在邮票左侧）
    pcx, pcy = int(ssw * 0.40), int(ssh * 0.56)
    pr_outer = int(ssh * 0.30)
    pr_inner = int(ssh * 0.22)
    idraw.ellipse((pcx - pr_outer, pcy - pr_outer, pcx + pr_outer, pcy + pr_outer), outline=ink, width=int(2.2 * SS))
    idraw.ellipse((pcx - pr_inner, pcy - pr_inner, pcx + pr_inner, pcy + pr_inner), outline=ink_soft, width=int(1.4 * SS))
    # 邮戳中心横栏双线
    bar_dy = int(11 * SS)
    idraw.line([(pcx - pr_inner + 3 * SS, pcy - bar_dy), (pcx + pr_inner - 3 * SS, pcy - bar_dy)], fill=ink_soft, width=int(1.3 * SS))
    idraw.line([(pcx - pr_inner + 3 * SS, pcy + bar_dy), (pcx + pr_inner - 3 * SS, pcy + bar_dy)], fill=ink_soft, width=int(1.3 * SS))

    # 5 条平行的复古波浪销票油墨线（独立绘制并对圆心文字区 r < 0.72 * pr_inner 乘以 0.18 避让衰减）
    wave_layer = Image.new("RGBA", (ssw, ssh), (0, 0, 0, 0))
    wdraw = ImageDraw.Draw(wave_layer)
    wave_start_x = int(ssw * 0.08)
    wave_end_x = int(ssw * 0.88)
    for row in range(5):
        base_y = int(ssh * (0.31 + row * 0.10))
        pts = []
        steps = 48
        for step in range(steps + 1):
            t = step / steps
            wx = wave_start_x + t * (wave_end_x - wave_start_x)
            wy = base_y + math.sin(t * math.pi * 6.0) * (5.2 * SS)
            pts.append((wx, wy))
        wdraw.line(pts, fill=ink_soft, width=int(1.7 * SS))

    # 圆心文字区波浪线避让罩：r < 0.72 * pr_inner 衰减至 0.18，避免与 XIANGSU 与日期叠字粘连
    r_avoid = 0.72 * pr_inner
    r_fade_end = 0.84 * pr_inner
    wave_px = wave_layer.load()
    y_min = max(0, int(pcy - r_fade_end) - 2)
    y_max = min(ssh, int(pcy + r_fade_end) + 2)
    x_min = max(0, int(pcx - r_fade_end) - 2)
    x_max = min(ssw, int(pcx + r_fade_end) + 2)
    for y in range(y_min, y_max):
        dy = y - pcy
        for x in range(x_min, x_max):
            wr, wg, wb, wa = wave_px[x, y]
            if wa == 0:
                continue
            r = math.hypot(x - pcx, dy)
            if r < r_avoid:
                att = 0.18
            elif r < r_fade_end:
                ft = (r - r_avoid) / max(r_fade_end - r_avoid, 1e-6)
                att = lerp(0.18, 1.0, ft * ft * (3.0 - 2.0 * ft))
            else:
                att = 1.0
            wave_px[x, y] = (wr, wg, wb, clamp255(wa * att))

    ink_layer = Image.alpha_composite(ink_layer, wave_layer)

    # 橡皮章按压粗纹棉纸肌理：高频棉纸纤维遮罩（随机微断 6% 像素，避免塑料感同时增强油墨反差）+ 0.4px 墨水毛细晕染
    ink_rng = random.Random(91051)
    fiber_mask = Image.new("L", (ssw, ssh))
    fiber_data = [
        0 if ink_rng.random() < 0.06 else clamp255(255.0 * (0.72 + 0.28 * ink_rng.random()))
        for _ in range(ssw * ssh)
    ]
    fiber_mask.putdata(fiber_data)
    ink_alpha = ImageChops.multiply(ink_layer.split()[3], fiber_mask)
    ink_textured = ink_layer.copy()
    ink_textured.putalpha(ink_alpha)
    # 0.4px 轻微墨水毛细晕染（2× 超采样下对应 0.4 * SS）
    ink_bleed = ink_textured.filter(ImageFilter.GaussianBlur(0.4 * SS))
    bleed_a = ink_bleed.split()[3].point(lambda a: int(round(a * 0.55)))
    ink_bleed.putalpha(bleed_a)
    ink_final = Image.alpha_composite(ink_bleed, ink_textured)

    stamp_canvas = Image.alpha_composite(stamp_canvas, ink_final)
    stamp_canvas = apply_edge_cosine_feather_mask(stamp_canvas, feather_fraction=0.06, zero_guard_px=6 * SS)
    results.append(("pbr_postcard_stamp_frame.webp", downsample(stamp_canvas, sw, sh)))

    return results


# =============================================================================
# 8B. 高精度 3D 拟物卡式磁带（明信片背面语音录音机）
# =============================================================================

def bake_cassette_3d_assets() -> List[Tuple[str, Image.Image]]:
    """
    烘焙 3D 实体卡式磁带机身（pbr_cassette_body_3d.webp）与 3D 六齿旋转卷轴（pbr_cassette_reel_3d.webp）：
    - 复古半透明奶油/暖琥珀聚碳酸酯外壳，立体斜切倒角边、四角十字沉头螺丝、底部磁头梯形桥与定位孔
    - 柔和双层接触阴影 + 顶部手写贴纸带 + 中央烟熏玻璃带窗（带磁带桥与斜向玻璃高光）
    - 独立 3D 六齿齿轮卷轴，支持运行时平滑旋转动画
    """
    results: List[Tuple[str, Image.Image]] = []

    # 1. 3D 磁带机身 (640 x 408)
    bw, bh = 640, 408
    bsw, bsh = bw * SS, bh * SS
    canvas = Image.new("RGBA", (bsw, bsh), (0, 0, 0, 0))

    sx0, sy0 = 36 * SS, 28 * SS
    sx1, sy1 = (bw - 36) * SS, (bh - 34) * SS
    srad = 22 * SS
    sbox = (sx0, sy0, sx1, sy1)

    # 紧贴磁带外壳圆角倒角轮廓的双层接触影（完全替代 Compose 外层矩形 .shadow，杜绝幽灵方框）：
    # 1) 漫反射软影：offset=(+1px, +5px), GaussianBlur(radius=6px), #3A2816, alpha 0.24
    diffuse_sh = Image.new("RGBA", (bsw, bsh), (0, 0, 0, 0))
    ImageDraw.Draw(diffuse_sh).rounded_rectangle(
        (sx0 + 1 * SS, sy0 + 5 * SS, sx1 + 1 * SS, sy1 + 5 * SS),
        radius=srad,
        fill=hex_rgba("#3A2816", int(round(255 * 0.24))),
    )
    diffuse_sh = diffuse_sh.filter(ImageFilter.GaussianBlur(6.0 * SS))

    # 2) 底边贴合暗线：offset=(0, +2px), #261A0E, alpha 0.40
    contact_line_sh = Image.new("RGBA", (bsw, bsh), (0, 0, 0, 0))
    ImageDraw.Draw(contact_line_sh).rounded_rectangle(
        (sx0, sy0 + 2 * SS, sx1, sy1 + 2 * SS),
        radius=srad,
        fill=hex_rgba("#261A0E", int(round(255 * 0.40))),
    )
    contact_line_sh = contact_line_sh.filter(ImageFilter.GaussianBlur(1.0 * SS))

    cassette_sh = Image.alpha_composite(diffuse_sh, contact_line_sh)
    cassette_sh = apply_edge_cosine_feather_mask(cassette_sh, feather_fraction=0.05, zero_guard_px=6 * SS)
    canvas = Image.alpha_composite(canvas, cassette_sh)

    # 复古半透明暖奶油/浅琥珀磨砂外壳主体
    shell_grad = make_linear_gradient_rgba(
        bsw,
        bsh,
        hex_rgba("#F6EFE3", 252),
        hex_rgba("#E4D5BF", 252),
        angle_deg=155.0,
    )
    shell_grad = add_subtle_paper_grain(shell_grad, strength=2.6, seed=771)
    shell_mask = rounded_rect_mask(bsw, bsh, sbox, srad)
    shell_layer = Image.new("RGBA", (bsw, bsh), (0, 0, 0, 0))
    shell_layer.paste(shell_grad, (0, 0), shell_mask)
    canvas = Image.alpha_composite(canvas, shell_layer)

    # 外壳内部微透暖琥珀光晕（模拟半透明磨砂塑料边缘透光感）
    inner_glow = Image.new("RGBA", (bsw, bsh), (0, 0, 0, 0))
    igd = ImageDraw.Draw(inner_glow)
    igd.rounded_rectangle(
        (sx0 + 10 * SS, sy0 + 10 * SS, sx1 - 10 * SS, sy1 - 10 * SS),
        radius=16 * SS,
        outline=(255, 250, 240, 115),
        width=4 * SS,
    )
    igd.rounded_rectangle(
        (sx0 + 16 * SS, sy0 + 16 * SS, sx1 - 16 * SS, sy1 - 16 * SS),
        radius=12 * SS,
        outline=(168, 146, 120, 72),
        width=2 * SS,
    )
    inner_glow = inner_glow.filter(ImageFilter.GaussianBlur(1.4 * SS))
    canvas = Image.alpha_composite(canvas, inner_glow)

    # 3D 外壳立体斜切高光与底边暗棱
    canvas = apply_3d_bevel_highlights(
        canvas,
        sbox,
        srad,
        top_highlight_alpha=245,
        bottom_shade_alpha=72,
        bevel_width=3 * SS,
    )

    # 顶部复古纸质标签贴纸区（与明信片暖白纸感一致）
    lx0, ly0 = sx0 + 34 * SS, sy0 + 24 * SS
    lx1, ly1 = sx1 - 34 * SS, sy0 + 236 * SS
    lrad = 12 * SS
    lbox = (lx0, ly0, lx1, ly1)

    label_sh = Image.new("RGBA", (bsw, bsh), (0, 0, 0, 0))
    ImageDraw.Draw(label_sh).rounded_rectangle(
        (lx0, ly0 + 2 * SS, lx1, ly1 + 3 * SS),
        radius=lrad,
        fill=(92, 76, 58, 52),
    )
    label_sh = label_sh.filter(ImageFilter.GaussianBlur(2.5 * SS))
    canvas = Image.alpha_composite(canvas, label_sh)

    label_grad = make_linear_gradient_rgba(
        bsw,
        bsh,
        hex_rgba("#FCF8F0", 255),
        hex_rgba("#F4EBDC", 255),
        angle_deg=172.0,
    )
    label_grad = add_subtle_paper_grain(label_grad, strength=2.2, seed=773)
    label_mask = rounded_rect_mask(bsw, bsh, lbox, lrad)
    label_layer = Image.new("RGBA", (bsw, bsh), (0, 0, 0, 0))
    label_layer.paste(label_grad, (0, 0), label_mask)
    canvas = Image.alpha_composite(canvas, label_layer)

    # 标签顶部双色复古饰带（暖焦糖琥珀 + 陶土细线）
    stripe_layer = Image.new("RGBA", (bsw, bsh), (0, 0, 0, 0))
    sd = ImageDraw.Draw(stripe_layer)
    sd.rectangle((lx0, ly0, lx1, ly0 + 18 * SS), fill=hex_rgba("#D68A4A", 232))
    sd.rectangle((lx0, ly0 + 18 * SS, lx1, ly0 + 24 * SS), fill=hex_rgba("#B65336", 215))
    # 细横纹装饰线（手写标签质感）
    sd.line([(lx0 + 20 * SS, ly0 + 54 * SS), (lx1 - 20 * SS, ly0 + 54 * SS)], fill=(186, 170, 148, 125), width=SS)
    stripe_layer.putalpha(ImageChops.multiply(stripe_layer.split()[3], label_mask))
    canvas = Image.alpha_composite(canvas, stripe_layer)

    # 标签细边框
    d_body = ImageDraw.Draw(canvas)
    d_body.rounded_rectangle(lbox, radius=lrad, outline=(196, 180, 158, 155), width=int(1.4 * SS))

    # 中央烟熏玻璃透明带窗（凹陷带槽 + 左右卷轴槽 + 磁带桥）
    wx0, wy0 = sx0 + 96 * SS, sy0 + 114 * SS
    wx1, wy1 = sx1 - 96 * SS, sy0 + 216 * SS
    wrad = 50 * SS
    wbox = (wx0, wy0, wx1, wy1)

    # 带窗外圈立体倒角凹槽
    d_body.rounded_rectangle(
        (wx0 - 4 * SS, wy0 - 4 * SS, wx1 + 4 * SS, wy1 + 4 * SS),
        radius=wrad + 4 * SS,
        fill=(146, 128, 108, 120),
    )
    d_body.rounded_rectangle(
        (wx0 - 2 * SS, wy0 - 2 * SS, wx1 + 2 * SS, wy1 + 3 * SS),
        radius=wrad + 2 * SS,
        outline=(255, 252, 245, 185),
        width=2 * SS,
    )

    # 烟熏深琥珀褐半透明玻璃内腔（由死黑调为深琥珀烟熏褐 #1E1915）
    win_grad = make_linear_gradient_rgba(
        bsw,
        bsh,
        hex_rgba("#27201B", 248),
        hex_rgba("#1E1915", 252),
        angle_deg=168.0,
    )
    win_mask = rounded_rect_mask(bsw, bsh, wbox, wrad)
    win_layer = Image.new("RGBA", (bsw, bsh), (0, 0, 0, 0))
    win_layer.paste(win_grad, (0, 0), win_mask)
    canvas = Image.alpha_composite(canvas, win_layer)

    # 带窗内部：中央磁带计量窗（透明玻璃桥 + 细刻度线）
    d_win = ImageDraw.Draw(canvas)
    center_wx0, center_wy0 = sx0 + 218 * SS, wy0 + 16 * SS
    center_wx1, center_wy1 = sx1 - 218 * SS, wy1 - 16 * SS
    d_win.rounded_rectangle(
        (center_wx0, center_wy0, center_wx1, center_wy1),
        radius=10 * SS,
        fill=(48, 39, 32, 225),
        outline=(96, 82, 68, 150),
        width=int(1.4 * SS),
    )
    # 磁带计量细刻度线
    for tick_idx in range(7):
        tx = int(lerp(center_wx0 + 14 * SS, center_wx1 - 14 * SS, tick_idx / 6.0))
        th_len = 12 * SS if tick_idx % 3 == 0 else 7 * SS
        d_win.line(
            [(tx, center_wy0 + 8 * SS), (tx, center_wy0 + 8 * SS + th_len)],
            fill=(228, 212, 188, 165),
            width=int(1.5 * SS),
        )
    # 左右卷轴槽深琥珀烟熏褐底座（移除硬灰 1px 静态圆线，避免与旋转卷轴视觉打架）
    left_rx = int(round(bsw * 0.325))
    right_rx = int(round(bsw * 0.675))
    reel_ry = int(round(bsh * 0.495))
    well_r = 44 * SS
    for rx in (left_rx, right_rx):
        d_win.ellipse(
            (rx - well_r, reel_ry - well_r, rx + well_r, reel_ry + well_r),
            fill=hex_rgba("#1E1915", 255),
        )

    # 窗内上沿 4px 深凹内阴影（#090706, alpha 0.78），严格裁剪在 win_mask 内
    win_top_sh = Image.new("RGBA", (bsw, bsh), (0, 0, 0, 0))
    wt_draw = ImageDraw.Draw(win_top_sh)
    wt_draw.rectangle(
        (wx0, wy0 - 2 * SS, wx1, wy0 + 4 * SS),
        fill=hex_rgba("#090706", int(round(255 * 0.78))),
    )
    win_top_sh = win_top_sh.filter(ImageFilter.GaussianBlur(2.2 * SS))
    win_top_sh.putalpha(ImageChops.multiply(win_top_sh.split()[3], win_mask))
    canvas = Image.alpha_composite(canvas, win_top_sh)

    # 烟熏亚克力窗内 28° 柔和双锋玻璃反光（主带 14px #FFF6E8 alpha 0.09 + 细锋 3px alpha 0.18，严格裁剪在带窗内部）
    glint_slant = (wy1 - wy0) * math.tan(math.radians(28.0))
    wide_glint = Image.new("RGBA", (bsw, bsh), (0, 0, 0, 0))
    wgd = ImageDraw.Draw(wide_glint)
    w_x0 = wx0 + 86 * SS
    w_band = 14 * SS
    wgd.polygon(
        [
            (w_x0, wy0),
            (w_x0 + w_band, wy0),
            (w_x0 + w_band - glint_slant, wy1),
            (w_x0 - glint_slant, wy1),
        ],
        fill=hex_rgba("#FFF6E8", int(round(255 * 0.09))),
    )
    wide_glint = wide_glint.filter(ImageFilter.GaussianBlur(2.2 * SS))
    wide_glint.putalpha(ImageChops.multiply(wide_glint.split()[3], win_mask))
    canvas = Image.alpha_composite(canvas, wide_glint)

    narrow_glint = Image.new("RGBA", (bsw, bsh), (0, 0, 0, 0))
    ngd = ImageDraw.Draw(narrow_glint)
    n_x0 = wx0 + 108 * SS
    n_band = 3 * SS
    ngd.polygon(
        [
            (n_x0, wy0),
            (n_x0 + n_band, wy0),
            (n_x0 + n_band - glint_slant, wy1),
            (n_x0 - glint_slant, wy1),
        ],
        fill=hex_rgba("#FFF6E8", int(round(255 * 0.18))),
    )
    narrow_glint = narrow_glint.filter(ImageFilter.GaussianBlur(0.8 * SS))
    narrow_glint.putalpha(ImageChops.multiply(narrow_glint.split()[3], win_mask))
    canvas = Image.alpha_composite(canvas, narrow_glint)

    # 底部 3D 立体梯形磁头桥（Trapezoid Head Bridge）
    bridge_top_y = sy1 - 76 * SS
    bridge_bot_y = sy1 - 4 * SS
    trap_pts = [
        (sx0 + 112 * SS, bridge_top_y),
        (sx1 - 112 * SS, bridge_top_y),
        (sx1 - 84 * SS, bridge_bot_y),
        (sx0 + 84 * SS, bridge_bot_y),
    ]
    bridge_mask = Image.new("L", (bsw, bsh), 0)
    ImageDraw.Draw(bridge_mask).polygon(trap_pts, fill=255)

    bridge_sh = Image.new("RGBA", (bsw, bsh), (0, 0, 0, 0))
    ImageDraw.Draw(bridge_sh).polygon(
        [(x, y - 3 * SS) for (x, y) in trap_pts],
        fill=(88, 72, 56, 78),
    )
    bridge_sh = bridge_sh.filter(ImageFilter.GaussianBlur(3.2 * SS))
    canvas = Image.alpha_composite(canvas, bridge_sh)

    bridge_grad = make_linear_gradient_rgba(
        bsw,
        bsh,
        hex_rgba("#EFE4D2", 255),
        hex_rgba("#D8C6AC", 255),
        angle_deg=175.0,
    )
    bridge_layer = Image.new("RGBA", (bsw, bsh), (0, 0, 0, 0))
    bridge_layer.paste(bridge_grad, (0, 0), bridge_mask)
    canvas = Image.alpha_composite(canvas, bridge_layer)

    d_bridge = ImageDraw.Draw(canvas)
    # 梯形顶边高光线
    d_bridge.line([trap_pts[0], trap_pts[1]], fill=(255, 252, 245, 210), width=2 * SS)
    d_bridge.line([trap_pts[0], trap_pts[3]], fill=(255, 250, 242, 165), width=2 * SS)
    d_bridge.line([trap_pts[1], trap_pts[2]], fill=(142, 124, 102, 140), width=2 * SS)

    # 磁头桥底部标准定位圆孔与方形引导孔
    hole_y = bridge_bot_y - 24 * SS
    center_x = bsw // 2
    for hx, hr in (
        (center_x - 108 * SS, 10 * SS),
        (center_x + 108 * SS, 10 * SS),
        (center_x - 54 * SS, 8 * SS),
        (center_x + 54 * SS, 8 * SS),
    ):
        d_bridge.ellipse(
            (hx - hr - 2 * SS, hole_y - hr - 2 * SS, hx + hr + 2 * SS, hole_y + hr + 2 * SS),
            fill=(152, 134, 112, 115),
        )
        d_bridge.ellipse(
            (hx - hr, hole_y - hr, hx + hr, hole_y + hr),
            fill=(44, 36, 30, 240),
            outline=(255, 250, 242, 140),
            width=SS,
        )

    # 四角 + 底部中央精致十字沉头螺丝（3D 金属质感）
    def draw_phillips_screw(draw_obj: ImageDraw.ImageDraw, cx: int, cy: int, r: int) -> None:
        # 沉孔阴影
        draw_obj.ellipse((cx - r - 2 * SS, cy - r - 2 * SS, cx + r + 2 * SS, cy + r + 2 * SS), fill=(116, 100, 82, 125))
        # 金属螺帽主体
        draw_obj.ellipse((cx - r, cy - r, cx + r, cy + r), fill=(198, 190, 178, 255))
        draw_obj.arc((cx - r, cy - r, cx + r, cy + r), start=200, end=350, fill=(255, 254, 250, 220), width=int(1.6 * SS))
        draw_obj.arc((cx - r, cy - r, cx + r, cy + r), start=20, end=160, fill=(104, 94, 82, 170), width=int(1.4 * SS))
        # 十字凹槽
        slot = int(r * 0.62)
        draw_obj.line([(cx - slot, cy), (cx + slot, cy)], fill=(86, 76, 66, 235), width=int(2.2 * SS))
        draw_obj.line([(cx, cy - slot), (cx, cy + slot)], fill=(86, 76, 66, 235), width=int(2.2 * SS))

    screw_r = 9 * SS
    for scx, scy in (
        (sx0 + 22 * SS, sy0 + 22 * SS),
        (sx1 - 22 * SS, sy0 + 22 * SS),
        (sx0 + 22 * SS, sy1 - 22 * SS),
        (sx1 - 22 * SS, sy1 - 22 * SS),
        (center_x, bridge_top_y + 18 * SS),
    ):
        draw_phillips_screw(d_bridge, scx, scy, screw_r)

    canvas = apply_edge_cosine_feather_mask(canvas, feather_fraction=0.05, zero_guard_px=6 * SS)
    results.append(("pbr_cassette_body_3d.webp", downsample(canvas, bw, bh)))

    # 2. 3D 六齿旋转齿轮卷轴 (160 x 160)
    rw = 160
    rsw = rw * SS
    reel = Image.new("RGBA", (rsw, rsw), (0, 0, 0, 0))
    rcx, rcy = rsw // 2, rsw // 2
    dr = ImageDraw.Draw(reel)

    # 外圈深氧化铁棕黑磁带盘绕区（叠加 2 瓣对称氧化铁暖褐径向丝光 #4A3628 alpha 0.28 + 细微同心磁带环纹）
    tape_r = 66 * SS
    hub_r = 46 * SS
    c_tape_hi = hex_rgb("#382A20")
    c_tape_lo = hex_rgb("#211812")
    c_oxide_silk = hex_rgb("#4A3628")
    aniso_axis = math.radians(-38.0)
    reel_px = reel.load()
    r_outer_sq = float(tape_r * tape_r)
    r_inner_sq = float((hub_r - 2 * SS) * (hub_r - 2 * SS))
    for y in range(max(0, rcy - tape_r - 1), min(rsw, rcy + tape_r + 2)):
        dy = y - rcy
        dy2 = dy * dy
        for x in range(max(0, rcx - tape_r - 1), min(rsw, rcx + tape_r + 2)):
            dx = x - rcx
            d2 = dx * dx + dy2
            if d2 <= r_outer_sq and d2 >= r_inner_sq:
                dist = math.sqrt(d2)
                theta = math.atan2(dy, dx)
                # 双瓣各向异性径向高光（cos^2 形成对称双丝绸高光瓣）
                lobe = math.cos(theta - aniso_axis) ** 2
                lobe = lobe * lobe * 0.85 + lobe * 0.15
                # 叠加极细微紧绕同心磁带环纹
                groove = 0.5 + 0.5 * math.sin(dist * (math.pi / (2.4 * SS)))
                t_col = max(0.0, min(1.0, lobe * 0.86 + groove * 0.14))
                tr, tg, tb = lerp_rgb(c_tape_lo, c_tape_hi, t_col)
                # 2 瓣对称氧化铁暖褐径向丝光（#4A3628, alpha 0.28）
                silk_alpha = 0.28 * (math.cos(theta - aniso_axis) ** 4)
                tr, tg, tb = lerp_rgb((tr, tg, tb), c_oxide_silk, silk_alpha)
                edge_a = 255 if dist <= tape_r - 1.0 else clamp255(255.0 * max(0.0, tape_r - dist + 1.0))
                reel_px[x, y] = (tr, tg, tb, edge_a)

    # 象牙白 3D 塑料卷轴法兰盘
    dr.ellipse((rcx - hub_r - 2 * SS, rcy - hub_r - 2 * SS, rcx + hub_r + 2 * SS, rcy + hub_r + 2 * SS), fill=(18, 14, 10, 165))
    dr.ellipse((rcx - hub_r, rcy - hub_r, rcx + hub_r, rcy + hub_r), fill=hex_rgba("#F5EFE4", 255))
    # 法兰盘立体斜切高光/暗弧
    dr.arc((rcx - hub_r, rcy - hub_r, rcx + hub_r, rcy + hub_r), start=205, end=345, fill=(255, 255, 252, 235), width=2 * SS)
    dr.arc((rcx - hub_r, rcy - hub_r, rcx + hub_r, rcy + hub_r), start=25, end=165, fill=(176, 160, 140, 185), width=2 * SS)

    # 3 个扇形定位孔（让旋转时的角速度感极度清晰）
    for k in range(3):
        ang = math.radians(k * 120.0 + 30.0)
        px = rcx + int(round(math.cos(ang) * 34 * SS))
        py = rcy + int(round(math.sin(ang) * 34 * SS))
        kr = 5.5 * SS
        dr.ellipse((px - kr, py - kr, px + kr, py + kr), fill=(52, 42, 34, 235), outline=(218, 206, 188, 180), width=SS)

    # 内轴心深色腔洞 + 白齿轴心内壁 2px 深暖灰沉孔 AO（#1E1A16, alpha 0.65）+ 6 个经典卡式磁带内啮合齿牙
    bore_r = 25 * SS
    dr.ellipse((rcx - bore_r, rcy - bore_r, rcx + bore_r, rcy + bore_r), fill=(26, 20, 16, 255))
    dr.ellipse((rcx - bore_r, rcy - bore_r, rcx + bore_r, rcy + bore_r), outline=(188, 174, 154, 210), width=int(1.6 * SS))

    bore_ao_layer = Image.new("RGBA", (rsw, rsw), (0, 0, 0, 0))
    bao_draw = ImageDraw.Draw(bore_ao_layer)
    bao_draw.ellipse(
        (rcx - bore_r, rcy - bore_r, rcx + bore_r, rcy + bore_r),
        outline=hex_rgba("#1E1A16", int(round(255 * 0.65))),
        width=2 * SS,
    )
    bore_ao_layer = bore_ao_layer.filter(ImageFilter.GaussianBlur(0.8 * SS))
    reel = Image.alpha_composite(reel, bore_ao_layer)
    dr = ImageDraw.Draw(reel)

    for tooth_idx in range(6):
        ang = math.radians(tooth_idx * 60.0)
        cos_a, sin_a = math.cos(ang), math.sin(ang)
        perp_x, perp_y = -sin_a, cos_a
        r_outer = bore_r + 2 * SS
        r_inner = 13 * SS
        half_w = 3.6 * SS
        pts = [
            (rcx + cos_a * r_outer - perp_x * half_w, rcy + sin_a * r_outer - perp_y * half_w),
            (rcx + cos_a * r_outer + perp_x * half_w, rcy + sin_a * r_outer + perp_y * half_w),
            (rcx + cos_a * r_inner + perp_x * (half_w * 0.78), rcy + sin_a * r_inner + perp_y * (half_w * 0.78)),
            (rcx + cos_a * r_inner - perp_x * (half_w * 0.78), rcy + sin_a * r_inner - perp_y * (half_w * 0.78)),
        ]
        dr.polygon(pts, fill=hex_rgba("#F2EADF", 255), outline=(168, 154, 136, 215))

    # 中心细金属光泽环
    inner_ring_r = 10 * SS
    dr.ellipse(
        (rcx - inner_ring_r, rcy - inner_ring_r, rcx + inner_ring_r, rcy + inner_ring_r),
        outline=(118, 102, 86, 150),
        width=SS,
    )

    reel = apply_edge_cosine_feather_mask(reel, feather_fraction=0.08, zero_guard_px=6 * SS)
    results.append(("pbr_cassette_reel_3d.webp", downsample(reel, rw, rw)))

    return results


def bake_postcard_float_shadow() -> Tuple[str, Image.Image]:
    """
    详情抽出卡离线烘焙「3cm 方向性暖棕悬空软影」兜底资产（256 x 360 RGBA）：
    - 模拟左上 38° 主光向右下投射 (+8px, +14px) 的双层暖棕软影：
      1) 核心软影：GaussianBlur(r=12px), #23160A, alpha 0.36
      2) 漫散软影：GaussianBlur(r=26px), #3A2614, alpha 0.22
    - 外沿施加余弦羽化与 6px 严格零 alpha 缓冲，保证 1× 输出外沿 4px max_alpha == 0。
    """
    tw, th = 256, 360
    w, h = tw * SS, th * SS
    # 明信片卡片在阴影画布中的居中投影主体区（172 x 250，宽高比 0.688 对齐 0.69f）
    cx0, cy0 = 42 * SS, 55 * SS
    cx1, cy1 = 214 * SS, 305 * SS
    crad = 4 * SS
    shift_x, shift_y = 8 * SS, 14 * SS
    shifted_box = (cx0 + shift_x, cy0 + shift_y, cx1 + shift_x, cy1 + shift_y)

    # 1. 远距漫散暖棕软影 (r=26px, #3A2614, alpha 0.22)
    diffuse = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(diffuse).rounded_rectangle(
        shifted_box,
        radius=crad,
        fill=hex_rgba("#3A2614", int(round(255 * 0.22))),
    )
    diffuse = diffuse.filter(ImageFilter.GaussianBlur(26.0 * SS))

    # 2. 核心暖棕悬空软影 (r=12px, #23160A, alpha 0.36)
    core = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(core).rounded_rectangle(
        shifted_box,
        radius=crad,
        fill=hex_rgba("#23160A", int(round(255 * 0.36))),
    )
    core = core.filter(ImageFilter.GaussianBlur(12.0 * SS))

    shadow = Image.alpha_composite(diffuse, core)
    shadow = apply_edge_cosine_feather_mask(
        shadow,
        feather_fraction=0.14,
        zero_guard_px=6 * SS,
    )
    return "pbr_postcard_float_shadow.webp", downsample(shadow, tw, th)


def bake_round33_postcard_and_flange_assets() -> List[Tuple[str, Image.Image]]:
    """
    Round 33/100：离线 2× 超采样烘焙 4 张实体明信片 350gsm+ 立体纸芯/冷压相纸框/丝绒镀膜与底座拉丝镀铬法兰 PBR 资产（纯 Pillow 零外部依赖）：
    1. pbr_postcard_edge_core.webp (192x280)：350gsm 暖棉纸多层纤维裁切侧壁纹理（#E2D4BC -> #BFA88A）
    2. pbr_postcard_front_frame.webp (414x600)：冷压 350gsm 厚棉纸正面相纸框（细腻棉纸纤维 + 四边 1.5px 压纹裁切斜面 + 照片内窗 1dp 压痕微影）
    3. pbr_photo_matte_sheen.webp (320x464)：哈内姆勒艺术微喷丝绒相纸 38° 斜向漫反射镀膜（外圈 4px 严格零 alpha）
    4. pbr_rack_base_flange.webp (160x120)：书架底部中心拉丝镀铬微倒角法兰盘（外圈 4px 严格零 alpha）
    """
    results: List[Tuple[str, Image.Image]] = []

    # ------------------------------------------------------------------
    # 1. pbr_postcard_edge_core.webp (192 x 280)
    # ------------------------------------------------------------------
    ec_tw, ec_th = 192, 280
    ec_w, ec_h = ec_tw * SS, ec_th * SS
    ec_rng = random.Random(3301)
    c_light = hex_rgb("#E2D4BC")
    c_dark = hex_rgb("#BFA88A")
    ec_buf = bytearray(ec_w * ec_h * 4)
    rim = max(2, int(round(3.5 * SS)))
    ply_x = [
        math.sin((x / max(1, ec_w - 1)) * math.pi * 26.0) * 3.8
        + math.sin((x / max(1, ec_w - 1)) * math.pi * 64.0 + 0.7) * 1.9
        for x in range(ec_w)
    ]
    x_norm_list = [x / max(1, ec_w - 1) for x in range(ec_w)]
    idx = 0
    for y in range(ec_h):
        yn = y / max(1, ec_h - 1)
        py = math.sin(yn * math.pi * 34.0) * 2.6 + math.sin(yn * math.pi * 88.0 + 1.3) * 1.4
        rim_y = 0.0
        if y < rim:
            rim_y = 16.0 * (1.0 - y / float(rim))
        elif y >= ec_h - rim:
            rim_y = -22.0 * ((y - (ec_h - rim) + 1) / float(rim))
        for x in range(ec_w):
            xn = x_norm_list[x]
            diag = min(1.0, max(0.0, 0.55 * yn + 0.45 * xn))
            r0 = c_light[0] + (c_dark[0] - c_light[0]) * diag
            g0 = c_light[1] + (c_dark[1] - c_light[1]) * diag
            b0 = c_light[2] + (c_dark[2] - c_light[2]) * diag
            rim_x = 0.0
            if x < rim:
                rim_x = 11.0 * (1.0 - x / float(rim))
            elif x >= ec_w - rim:
                rim_x = -18.0 * ((x - (ec_w - rim) + 1) / float(rim))
            grain = ec_rng.gauss(0.0, 3.8)
            speck = -14.0 if ec_rng.random() > 0.988 else 0.0
            delta = ply_x[x] + py + rim_x + rim_y + grain + speck
            ec_buf[idx] = clamp255(r0 + delta)
            ec_buf[idx + 1] = clamp255(g0 + delta)
            ec_buf[idx + 2] = clamp255(b0 + delta)
            ec_buf[idx + 3] = 255
            idx += 4
    ec_img = Image.frombytes("RGBA", (ec_w, ec_h), bytes(ec_buf))
    results.append(("pbr_postcard_edge_core.webp", downsample(ec_img, ec_tw, ec_th)))

    # ------------------------------------------------------------------
    # 2. pbr_postcard_front_frame.webp (414 x 600, aspect 0.69)
    # ------------------------------------------------------------------
    ff_tw, ff_th = 414, 600
    ff_w, ff_h = ff_tw * SS, ff_th * SS
    ff_rng = random.Random(3302)
    f_top = hex_rgb("#F5EFE4")
    f_bot = hex_rgb("#E8DDCA")

    # 生成低频冷压棉絮柔波纹理并平滑放大
    cw, ch = ff_w // 4, ff_h // 4
    coarse_bytes = bytes(clamp255(128.0 + ff_rng.gauss(0.0, 6.0)) for _ in range(cw * ch))
    coarse_img = Image.frombytes("L", (cw, ch), coarse_bytes).resize((ff_w, ff_h), Image.Resampling.BICUBIC)
    coarse_data = coarse_img.tobytes()

    bev = max(2, int(round(1.8 * SS)))
    ff_buf = bytearray(ff_w * ff_h * 4)
    fx_list = [x / max(1, ff_w - 1) for x in range(ff_w)]
    idx = 0
    c_idx = 0
    for y in range(ff_h):
        fy = y / max(1, ff_h - 1)
        by = 0.0
        if y < bev:
            by = 15.0 * (1.0 - y / float(bev)) + 2.0
        elif y >= ff_h - bev:
            by = -(18.0 * ((y - (ff_h - bev) + 1) / float(bev)) + 2.0)
        for x in range(ff_w):
            fx = fx_list[x]
            diag = min(1.0, max(0.0, 0.48 * fx + 0.52 * fy))
            r0 = f_top[0] + (f_bot[0] - f_top[0]) * diag
            g0 = f_top[1] + (f_bot[1] - f_top[1]) * diag
            b0 = f_top[2] + (f_bot[2] - f_top[2]) * diag
            bx = 0.0
            if x < bev:
                bx = 12.0 * (1.0 - x / float(bev)) + 1.5
            elif x >= ff_w - bev:
                bx = -(15.0 * ((x - (ff_w - bev) + 1) / float(bev)) + 1.5)
            c_delta = (coarse_data[c_idx] - 128.0) * 0.45
            fine = ff_rng.gauss(0.0, 2.0)
            speck = 1.0 if ff_rng.random() > 0.994 else 0.0
            delta = bx + by + c_delta + fine
            ff_buf[idx] = clamp255(r0 + delta - speck * 11.0)
            ff_buf[idx + 1] = clamp255(g0 + delta - speck * 14.0)
            ff_buf[idx + 2] = clamp255(b0 + delta - speck * 18.0)
            ff_buf[idx + 3] = 255
            idx += 4
            c_idx += 1
    ff_img = Image.frombytes("RGBA", (ff_w, ff_h), bytes(ff_buf))

    # 照片内窗 1dp 压痕微影（左上内压暗边 + 右下受光微亮边）
    inset_x = int(round(ff_w * 0.040))
    inset_y = int(round(ff_h * 0.028))
    deboss_layer = Image.new("RGBA", (ff_w, ff_h), (0, 0, 0, 0))
    d_draw = ImageDraw.Draw(deboss_layer)
    d_draw.line(
        [(inset_x, inset_y), (ff_w - inset_x, inset_y)],
        fill=hex_rgba("#9B866C", 74),
        width=max(2, int(round(1.4 * SS))),
    )
    d_draw.line(
        [(inset_x, inset_y), (inset_x, ff_h - inset_y)],
        fill=hex_rgba("#9B866C", 64),
        width=max(2, int(round(1.4 * SS))),
    )
    d_draw.line(
        [(inset_x, ff_h - inset_y), (ff_w - inset_x, ff_h - inset_y)],
        fill=hex_rgba("#FFFDF8", 110),
        width=max(2, int(round(1.2 * SS))),
    )
    d_draw.line(
        [(ff_w - inset_x, inset_y), (ff_w - inset_x, ff_h - inset_y)],
        fill=hex_rgba("#FFFDF8", 95),
        width=max(2, int(round(1.2 * SS))),
    )
    deboss_layer = deboss_layer.filter(ImageFilter.GaussianBlur(0.85 * SS))
    ff_img = Image.alpha_composite(ff_img, deboss_layer)
    results.append(("pbr_postcard_front_frame.webp", downsample(ff_img, ff_tw, ff_th)))

    # ------------------------------------------------------------------
    # 3. pbr_photo_matte_sheen.webp (320 x 464 RGBA, 外圈 4px 零 alpha)
    # ------------------------------------------------------------------
    ms_tw, ms_th = 320, 464
    ms_w, ms_h = ms_tw * SS, ms_th * SS
    ms_rng = random.Random(3303)
    cos38 = math.cos(math.radians(38.0))
    sin38 = math.sin(math.radians(38.0))
    mx_cos = [(x / max(1, ms_w - 1)) * cos38 for x in range(ms_w)]
    ms_buf = bytearray(ms_w * ms_h * 4)
    idx = 0
    for y in range(ms_h):
        my_sin = (y / max(1, ms_h - 1)) * sin38
        for x in range(ms_w):
            proj = mx_cos[x] + my_sin
            d1 = (proj - 0.42) / 0.24
            d2 = (proj - 0.92) / 0.20
            band1 = math.exp(-(d1 * d1))
            band2 = 0.45 * math.exp(-(d2 * d2))
            grain = ms_rng.gauss(0.0, 0.04)
            sheen = min(1.0, max(0.0, 0.18 + 0.72 * band1 + 0.35 * band2 + grain))
            ms_buf[idx] = 255
            ms_buf[idx + 1] = 250
            ms_buf[idx + 2] = 241
            ms_buf[idx + 3] = clamp255(sheen * 215.0)
            idx += 4
    ms_img = Image.frombytes("RGBA", (ms_w, ms_h), bytes(ms_buf))
    ms_img = apply_edge_cosine_feather_mask(
        ms_img,
        feather_fraction=0.06,
        zero_guard_px=5 * SS,
    )
    results.append(("pbr_photo_matte_sheen.webp", downsample(ms_img, ms_tw, ms_th)))

    # ------------------------------------------------------------------
    # 4. pbr_rack_base_flange.webp (160 x 120 RGBA, 外圈 4px 零 alpha)
    # ------------------------------------------------------------------
    fl_tw, fl_th = 160, 120
    fl_w, fl_h = fl_tw * SS, fl_th * SS
    fl_cx, fl_cy = fl_w * 0.5, fl_h * 0.52
    rx_outer, ry_outer = fl_w * 0.34, fl_h * 0.25
    rx_inner, ry_inner = fl_w * 0.145, fl_h * 0.11

    fl_shadow = Image.new("RGBA", (fl_w, fl_h), (0, 0, 0, 0))
    ImageDraw.Draw(fl_shadow).ellipse(
        (
            fl_cx - rx_outer * 1.06 + 2 * SS,
            fl_cy - ry_outer * 1.02 + 4 * SS,
            fl_cx + rx_outer * 1.06 + 2 * SS,
            fl_cy + ry_outer * 1.02 + 4 * SS,
        ),
        fill=hex_rgba("#2B2016", 115),
    )
    fl_shadow = fl_shadow.filter(ImageFilter.GaussianBlur(5.5 * SS))

    rad38 = math.radians(38.0)
    fl_buf = bytearray(fl_w * fl_h * 4)
    idx = 0
    for y in range(fl_h):
        ny = (y - fl_cy) / ry_outer
        for x in range(fl_w):
            nx = (x - fl_cx) / rx_outer
            r_ell = math.hypot(nx, ny)
            if r_ell >= 1.05:
                fl_buf[idx] = 0
                fl_buf[idx + 1] = 0
                fl_buf[idx + 2] = 0
                fl_buf[idx + 3] = 0
                idx += 4
                continue
            theta = math.atan2(ny, nx)
            aniso = 0.5 + 0.5 * math.cos(2.0 * (theta + rad38))
            lathe_rings = math.sin(r_ell * 36.0) * 7.5
            light_grad = max(-1.0, min(1.0, -0.55 * nx - 0.65 * ny)) * 26.0
            base_luma = 162.0 + aniso * 54.0 + light_grad + lathe_rings
            bevel_mask = min(1.0, max(0.0, (r_ell - 0.84) / 0.16))
            base_luma -= bevel_mask * (28.0 + max(0.0, ny) * 44.0)
            collar_mask = min(1.0, max(0.0, (0.46 - r_ell) / 0.08))
            d_collar = (r_ell - 0.44) / 0.045
            collar_ring = math.exp(-(d_collar * d_collar))
            base_luma += collar_mask * 12.0 + collar_ring * (18.0 - 28.0 * max(-0.5, min(1.0, ny)))
            disc_alpha = min(1.0, max(0.0, (1.0 - r_ell) * 24.0))
            fl_buf[idx] = clamp255(base_luma + 4.0)
            fl_buf[idx + 1] = clamp255(base_luma + 1.0)
            fl_buf[idx + 2] = clamp255(base_luma - 5.0)
            fl_buf[idx + 3] = clamp255(disc_alpha * 255.0)
            idx += 4
    fl_disc = Image.frombytes("RGBA", (fl_w, fl_h), bytes(fl_buf))

    fl_hi = Image.new("RGBA", (fl_w, fl_h), (0, 0, 0, 0))
    ImageDraw.Draw(fl_hi).arc(
        (fl_cx - rx_outer * 0.94, fl_cy - ry_outer * 0.94, fl_cx + rx_outer * 0.94, fl_cy + ry_outer * 0.94),
        start=185,
        end=345,
        fill=hex_rgba("#FFFDF8", 175),
        width=max(2, int(round(1.4 * SS))),
    )
    ImageDraw.Draw(fl_hi).ellipse(
        (fl_cx - rx_inner, fl_cy - ry_inner, fl_cx + rx_inner, fl_cy + ry_inner),
        outline=hex_rgba("#3B332A", 110),
        width=max(2, int(round(1.3 * SS))),
    )
    fl_hi = fl_hi.filter(ImageFilter.GaussianBlur(0.6 * SS))

    fl_comp = Image.alpha_composite(fl_shadow, fl_disc)
    fl_comp = Image.alpha_composite(fl_comp, fl_hi)
    fl_comp = apply_edge_cosine_feather_mask(
        fl_comp,
        feather_fraction=0.10,
        zero_guard_px=6 * SS,
    )
    results.append(("pbr_rack_base_flange.webp", downsample(fl_comp, fl_tw, fl_th)))

    return results


def bake_round36_postcard_back_assets() -> List[Tuple[str, Image.Image]]:
    """
    Round 36 明信片背面极简 PBR 精密资产（全部 2× 超采样，外沿 >= 4px 严格 max_alpha == 0）：
    1. pbr_btn_edit_well.webp           (144×144) — 凹槽金属/陶瓷微开关底座（内壁 AO + 底缘微反光）
    2. pbr_btn_edit_keycap_idle.webp    (144×144) — 凸起拉丝黄铜/暖胶木立体键帽（精雕细钢笔尖 + 熄灭态微 LED）
    3. pbr_btn_edit_keycap_active.webp  (144×144) — 下陷锁定态立体键帽（精雕对勾 + 暖琥珀 #C26442 微 LED 光晕）
    4. pbr_cassette_strip_shell.webp    (640×120) — 46dp 极简阳极氧化暖枪灰拉丝铝细条磁带机身 + 内六角定位点
    5. pbr_cassette_micro_reel.webp     (80×80)   — 精雕 6 齿微卷轴（graphicsLayer 零重组匀速旋转）
    6. pbr_cassette_strip_glass.webp    (360×80)  — 烟熏亚克力 38° 斜向玻璃折光覆盖层
    """
    results: List[Tuple[str, Image.Image]] = []
    guard = 6 * SS  # 下采样后 6px 严格零 alpha，稳妥满足 >= 4px 契约

    # -------------------------------------------------------------------------
    # 1. pbr_btn_edit_well.webp (144x144)
    # -------------------------------------------------------------------------
    tw, th = 144, 144
    w, h = tw * SS, th * SS
    cx, cy = w * 0.5, h * 0.5
    well_r = int(round(w * 0.40))
    well_img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    buf = bytearray(w * h * 4)
    idx = 0
    for y in range(h):
        dy = (y - cy) / well_r
        for x in range(w):
            dx = (x - cx) / well_r
            r = math.hypot(dx, dy)
            if r <= 1.08:
                if r <= 0.90:
                    # 凹槽内底：顶部内壁 AO 深暗，底部受暖漫反射微亮
                    t = max(0.0, min(1.0, (dy + 0.90) / 1.80))
                    edge_ao = max(0.0, (r - 0.62) / 0.28)
                    ao_dark = edge_ao * edge_ao * (1.0 - t * 0.55) * 42.0
                    base_r = lerp(118.0, 174.0, t) - ao_dark
                    base_g = lerp(104.0, 156.0, t) - ao_dark * 0.95
                    base_b = lerp(88.0, 134.0, t) - ao_dark * 0.88
                    a = 248
                elif r <= 1.02:
                    # 精密 CNC 倒角外环：下缘承接顶光反光，上缘微暗压
                    bevel_t = (r - 0.90) / 0.12
                    light_dot = (-dx * 0.42 + dy * 0.91)
                    luma = 152.0 + light_dot * 44.0 - abs(bevel_t - 0.5) * 18.0
                    base_r = luma + 14.0
                    base_g = luma + 4.0
                    base_b = luma - 10.0
                    a = 245
                else:
                    # 外沿抗锯齿过渡
                    aa = max(0.0, min(1.0, (1.08 - r) / 0.06))
                    base_r, base_g, base_b = 112.0, 96.0, 78.0
                    a = int(round(aa * 140.0))
                buf[idx] = clamp255(base_r)
                buf[idx + 1] = clamp255(base_g)
                buf[idx + 2] = clamp255(base_b)
                buf[idx + 3] = clamp255(a)
            idx += 4
    well_img = Image.frombytes("RGBA", (w, h), bytes(buf))
    well_img = add_subtle_paper_grain(well_img, strength=1.8, seed=3601)
    well_img = apply_edge_cosine_feather_mask(well_img, feather_fraction=0.10, zero_guard_px=guard)
    results.append(("pbr_btn_edit_well.webp", downsample(well_img, tw, th)))

    # -------------------------------------------------------------------------
    # Helper: 立体拉丝黄铜/暖胶木圆键帽基础层
    # -------------------------------------------------------------------------
    def render_edit_keycap(active: bool) -> Image.Image:
        kw, kh = tw * SS, th * SS
        kcx = kw * 0.5
        kcy = kh * (0.515 if active else 0.485)
        cap_r = kw * 0.345
        skirt_dy = int(round((2.2 if active else 5.2) * SS))

        # 1) 接触影
        sh = Image.new("RGBA", (kw, kh), (0, 0, 0, 0))
        sd = ImageDraw.Draw(sh)
        sh_dy = int(round((3.0 if active else 7.0) * SS))
        sd.ellipse(
            (kcx - cap_r * 1.03, kcy - cap_r * 0.96 + sh_dy, kcx + cap_r * 1.03, kcy + cap_r * 1.04 + sh_dy),
            fill=(44, 32, 20, 96 if active else 128),
        )
        sh = sh.filter(ImageFilter.GaussianBlur(radius=(3.2 if active else 5.0) * SS))

        # 2) 立体侧壁裙边（2dp 实体厚度）
        skirt = Image.new("RGBA", (kw, kh), (0, 0, 0, 0))
        sk_buf = bytearray(kw * kh * 4)
        sidx = 0
        for y in range(kh):
            for x in range(kw):
                dx = (x - kcx) / cap_r
                dy = (y - (kcy + skirt_dy)) / cap_r
                r = math.hypot(dx, dy)
                if r <= 1.015:
                    aa = 1.0 if r <= 0.985 else max(0.0, (1.015 - r) / 0.03)
                    shade = 0.5 + 0.5 * (-dx * 0.55 - dy * 0.35)
                    if active:
                        sr = lerp(88.0, 142.0, shade)
                        sg = lerp(74.0, 122.0, shade)
                        sb = lerp(58.0, 98.0, shade)
                    else:
                        sr = lerp(110.0, 174.0, shade)
                        sg = lerp(94.0, 152.0, shade)
                        sb = lerp(74.0, 122.0, shade)
                    sk_buf[sidx] = clamp255(sr)
                    sk_buf[sidx + 1] = clamp255(sg)
                    sk_buf[sidx + 2] = clamp255(sb)
                    sk_buf[sidx + 3] = clamp255(aa * 255.0)
                sidx += 4
        skirt = Image.frombytes("RGBA", (kw, kh), bytes(sk_buf))

        # 3) 顶面微凸拉丝黄铜/暖胶木帽面 + 0.75dp 顶部倒角高光
        cap_buf = bytearray(kw * kh * 4)
        cidx = 0
        for y in range(kh):
            for x in range(kw):
                dx = (x - kcx) / cap_r
                dy = (y - kcy) / cap_r
                r = math.hypot(dx, dy)
                if r <= 1.015:
                    aa = 1.0 if r <= 0.985 else max(0.0, (1.015 - r) / 0.03)
                    # 同心车削拉丝微纹 + 左上主光
                    ang = math.atan2(dy, dx)
                    brushed = math.sin(r * 58.0) * 2.2 + math.cos(ang * 2.0 + 0.85) * 4.0
                    dome = max(0.0, 1.0 - r * r) ** 0.5
                    light = (-dx * 0.45 - dy * 0.62 + dome * 0.55)
                    t = max(0.0, min(1.0, (light + 0.45) / 1.45))
                    if active:
                        cr = lerp(164.0, 218.0, t) + brushed
                        cg = lerp(146.0, 198.0, t) + brushed * 0.92
                        cb = lerp(122.0, 168.0, t) + brushed * 0.82
                    else:
                        cr = lerp(188.0, 244.0, t) + brushed
                        cg = lerp(172.0, 232.0, t) + brushed * 0.94
                        cb = lerp(148.0, 210.0, t) + brushed * 0.86
                    # 0.75dp 顶面外沿倒角高光
                    if 0.88 <= r <= 0.99:
                        rim_k = math.sin(((r - 0.88) / 0.11) * math.pi)
                        top_k = max(0.0, -dy * 0.78 - dx * 0.35 + 0.25)
                        spec = rim_k * top_k * (46.0 if not active else 30.0)
                        cr += spec
                        cg += spec * 0.98
                        cb += spec * 0.92
                    cap_buf[cidx] = clamp255(cr)
                    cap_buf[cidx + 1] = clamp255(cg)
                    cap_buf[cidx + 2] = clamp255(cb)
                    cap_buf[cidx + 3] = clamp255(aa * 255.0)
                cidx += 4
        cap = Image.frombytes("RGBA", (kw, kh), bytes(cap_buf))

        comp = Image.alpha_composite(sh, skirt)
        comp = Image.alpha_composite(comp, cap)

        # 4) 顶面精雕图标（idle: 精雕细钢笔尖；active: 精雕对勾）+ 微钻孔 LED
        icon_layer = Image.new("RGBA", (kw, kh), (0, 0, 0, 0))
        d = ImageDraw.Draw(icon_layer)
        engrave_dark = (52, 42, 33, 235) if not active else (28, 21, 15, 252)
        engrave_hi = (255, 250, 242, 130) if not active else (255, 251, 244, 175)

        if not active:
            # 精雕细钢笔尖（斜 45° 朝左下，带笔尖开缝与气孔）
            nib_cx, nib_cy = kcx, kcy - 2.0 * SS
            s = cap_r * 0.44
            # 外轮廓菱形笔尖
            pts = [
                (nib_cx - s * 0.62, nib_cy + s * 0.62),  # 笔尖点
                (nib_cx - s * 0.42, nib_cy - s * 0.12),  # 左肩
                (nib_cx + s * 0.18, nib_cy - s * 0.68),  # 笔尾左
                (nib_cx + s * 0.68, nib_cy - s * 0.18),  # 笔尾右
                (nib_cx + s * 0.12, nib_cy + s * 0.42),  # 右肩
            ]
            # 微倒角高光底描（+1.2px 下移营造 CNC 阴刻深度）
            hi_pts = [(px + 1.0 * SS, py + 1.2 * SS) for (px, py) in pts]
            d.polygon(hi_pts, outline=engrave_hi)
            d.line(hi_pts + [hi_pts[0]], fill=engrave_hi, width=max(2, int(round(1.9 * SS))), joint="curve")
            d.line(pts + [pts[0]], fill=engrave_dark, width=max(2, int(round(1.9 * SS))), joint="curve")
            # 笔尖中缝 + 气孔圆点
            d.line(
                [(nib_cx - s * 0.56, nib_cy + s * 0.56), (nib_cx - s * 0.02, nib_cy + s * 0.02)],
                fill=engrave_dark,
                width=max(2, int(round(1.5 * SS))),
            )
            hr = 2.4 * SS
            d.ellipse(
                (nib_cx - hr, nib_cy - hr, nib_cx + hr, nib_cy + hr),
                fill=engrave_dark,
            )
        else:
            # 精雕对勾 ✓（Round 39 微上移 ~1.dp / 2× 超采样 4px 并略微加粗描边，拉开与下方 #E06338 暖琥珀微灯的呼吸间距）
            ck_cx, ck_cy = kcx, kcy - 4.2 * SS
            s = cap_r * 0.44
            ck_pts = [
                (ck_cx - s * 0.58, ck_cy + s * 0.02),
                (ck_cx - s * 0.12, ck_cy + s * 0.48),
                (ck_cx + s * 0.66, ck_cy - s * 0.44),
            ]
            hi_pts = [(px + 1.0 * SS, py + 1.3 * SS) for (px, py) in ck_pts]
            d.line(hi_pts, fill=engrave_hi, width=max(5, int(round(3.6 * SS))), joint="curve")
            d.line(ck_pts, fill=engrave_dark, width=max(5, int(round(3.6 * SS))), joint="curve")

        # 5) 底部居中微钻孔 LED（idle 熄灭暗孔 / active 点亮暖琥珀 #E06338 核心亮点 + 柔和暖光晕）
        led_x = kcx
        led_y = kcy + cap_r * 0.64
        led_r = (3.3 if active else 2.6) * SS
        if active:
            glow = Image.new("RGBA", (kw, kh), (0, 0, 0, 0))
            gd = ImageDraw.Draw(glow)
            gd.ellipse(
                (led_x - led_r * 3.8, led_y - led_r * 3.8, led_x + led_r * 3.8, led_y + led_r * 3.8),
                fill=(224, 99, 56, 200),
            )
            glow = glow.filter(ImageFilter.GaussianBlur(radius=4.4 * SS))
            comp = Image.alpha_composite(comp, glow)
            # 微孔暗边环增强光点边界对比
            d.ellipse(
                (led_x - led_r * 1.32, led_y - led_r * 1.32, led_x + led_r * 1.32, led_y + led_r * 1.32),
                fill=(62, 34, 22, 235),
            )
            # #E06338 暖琥珀/赤陶核心亮点
            d.ellipse(
                (led_x - led_r * 1.12, led_y - led_r * 1.12, led_x + led_r * 1.12, led_y + led_r * 1.12),
                fill=(224, 99, 56, 255),
            )
            d.ellipse(
                (led_x - led_r * 0.56, led_y - led_r * 0.56, led_x + led_r * 0.56, led_y + led_r * 0.56),
                fill=(255, 224, 186, 252),
            )
        else:
            d.ellipse(
                (led_x - led_r * 1.05, led_y - led_r * 1.05, led_x + led_r * 1.05, led_y + led_r * 1.05),
                fill=(76, 66, 56, 210),
                outline=(255, 250, 242, 110),
                width=max(1, int(round(0.8 * SS))),
            )

        comp = Image.alpha_composite(comp, icon_layer)
        comp = add_subtle_paper_grain(comp, strength=1.5, seed=3602 if not active else 3603)
        comp = apply_edge_cosine_feather_mask(comp, feather_fraction=0.09, zero_guard_px=guard)
        return downsample(comp, tw, th)

    results.append(("pbr_btn_edit_keycap_idle.webp", render_edit_keycap(active=False)))
    results.append(("pbr_btn_edit_keycap_active.webp", render_edit_keycap(active=True)))

    # -------------------------------------------------------------------------
    # 4. pbr_cassette_strip_shell.webp (640x120) — 46dp 极简阳极氧化拉丝铝细条机身
    # -------------------------------------------------------------------------
    sw, sh_t = 640, 120
    cw, ch = sw * SS, sh_t * SS
    pad_x = 8 * SS
    pad_y = 8 * SS
    bx0, by0, bx1, by1 = pad_x, pad_y, cw - pad_x, ch - pad_y - 2 * SS
    rad = int(round(20 * SS))

    shell_canvas = Image.new("RGBA", (cw, ch), (0, 0, 0, 0))
    # 柔和底缘接触影
    sh_layer = Image.new("RGBA", (cw, ch), (0, 0, 0, 0))
    ImageDraw.Draw(sh_layer).rounded_rectangle(
        (bx0 + 1 * SS, by0 + 3 * SS, bx1 - 1 * SS, by1 + 4 * SS),
        radius=rad,
        fill=(38, 28, 18, 92),
    )
    sh_layer = sh_layer.filter(ImageFilter.GaussianBlur(radius=2.6 * SS))
    sh_layer = apply_edge_cosine_feather_mask(sh_layer, feather_fraction=0.02, zero_guard_px=5 * SS)
    shell_canvas = Image.alpha_composite(shell_canvas, sh_layer)

    # 暖枪灰/阳极氧化拉丝铝机身渐变
    body_mask = Image.new("L", (cw, ch), 0)
    ImageDraw.Draw(body_mask).rounded_rectangle((bx0, by0, bx1, by1), radius=rad, fill=255)

    body_grad = make_vertical_gradient(cw, ch, hex_rgb("#4C4742"), hex_rgb("#2F2B27")).convert("RGBA")
    # 水平拉丝微纹理（极细腻，不脏不花）
    rng = random.Random(3604)
    brush_strip = Image.new("L", (1, ch))
    bdata = [clamp255(128 + (rng.random() - rng.random()) * 7.5) for _ in range(ch)]
    brush_strip.putdata(bdata)
    brush_full = brush_strip.resize((cw, ch), Image.Resampling.NEAREST)
    br, bg, bb, ba = body_grad.split()
    br = ImageChops.add(br, brush_full, offset=-128)
    bg = ImageChops.add(bg, brush_full, offset=-128)
    bb = ImageChops.add(bb, brush_full, offset=-128)
    body_img = Image.merge("RGBA", (br, bg, bb, body_mask))
    shell_canvas = Image.alpha_composite(shell_canvas, body_img)

    # 顶缘 1px 金属倒角高光 + 底缘深暗倒角 + 两端微缩内六角定位点
    rim = Image.new("RGBA", (cw, ch), (0, 0, 0, 0))
    rd = ImageDraw.Draw(rim)
    rd.rounded_rectangle(
        (bx0 + 1, by0 + 1, bx1 - 1, by1 - 1),
        radius=max(2, rad - 1),
        outline=(235, 224, 210, 72),
        width=max(2, int(round(1.0 * SS))),
    )
    # 顶部高光线
    rd.line(
        [(bx0 + rad, by0 + int(round(1.5 * SS))), (bx1 - rad, by0 + int(round(1.5 * SS)))],
        fill=(255, 248, 238, 125),
        width=max(2, int(round(1.1 * SS))),
    )
    # 底部暗缘线
    rd.line(
        [(bx0 + rad, by1 - int(round(1.5 * SS))), (bx1 - rad, by1 - int(round(1.5 * SS)))],
        fill=(18, 15, 12, 165),
        width=max(2, int(round(1.2 * SS))),
    )

    # 两端微缩内六角定位螺丝（左右各 1 枚，极精致）
    for sx in (bx0 + 9 * SS, bx1 - 9 * SS):
        sy = (by0 + by1) * 0.5
        sr = 3.2 * SS
        rd.ellipse(
            (sx - sr, sy - sr, sx + sr, sy + sr),
            fill=(34, 30, 27, 230),
            outline=(158, 148, 136, 120),
            width=max(1, int(round(0.75 * SS))),
        )
        hex_r = 1.7 * SS
        hex_pts = [
            (sx + hex_r * math.cos(math.radians(60 * k + 30)), sy + hex_r * math.sin(math.radians(60 * k + 30)))
            for k in range(6)
        ]
        rd.polygon(hex_pts, fill=(20, 17, 15, 240))

    shell_canvas = Image.alpha_composite(shell_canvas, rim)
    shell_canvas = apply_edge_cosine_feather_mask(shell_canvas, feather_fraction=0.012, zero_guard_px=5 * SS)
    results.append(("pbr_cassette_strip_shell.webp", downsample(shell_canvas, sw, sh_t)))

    # -------------------------------------------------------------------------
    # 5. pbr_cassette_micro_reel.webp (80x80) — 精雕 6 齿微卷轴
    # -------------------------------------------------------------------------
    rw = 80
    rcw = rw * SS
    rcx = rcy = rcw * 0.5
    outer_r = rcw * 0.40
    hub_r = rcw * 0.27
    bore_r = rcw * 0.135
    reel_buf = bytearray(rcw * rcw * 4)
    ridx = 0
    for y in range(rcw):
        dy = y - rcy
        for x in range(rcw):
            dx = x - rcx
            r = math.hypot(dx, dy)
            if r <= outer_r + 1.5:
                ang = math.atan2(dy, dx)
                if r > hub_r:
                    # 深氧化铁磁带卷绕环
                    aa = 1.0 if r <= outer_r - 1.0 else max(0.0, (outer_r + 1.5 - r) / 2.5)
                    wind = math.sin(r * 1.4) * 5.0
                    light = (-dx / max(outer_r, 1.0)) * 0.35 - (dy / max(outer_r, 1.0)) * 0.55
                    cr = 58.0 + light * 22.0 + wind
                    cg = 46.0 + light * 18.0 + wind * 0.85
                    cb = 38.0 + light * 14.0 + wind * 0.72
                    a = int(round(aa * 255.0))
                elif r > bore_r:
                    # 银白/象牙精密 6 齿轴心
                    tooth = math.cos(ang * 6.0)
                    in_notch = (r < bore_r + (hub_r - bore_r) * 0.56) and (tooth > 0.36)
                    if in_notch:
                        cr, cg, cb = 28.0, 24.0, 21.0
                    else:
                        light = (-dx / max(hub_r, 1.0)) * 0.45 - (dy / max(hub_r, 1.0)) * 0.65
                        cr = 224.0 + light * 24.0
                        cg = 216.0 + light * 22.0
                        cb = 204.0 + light * 18.0
                    a = 255
                else:
                    # 中心轴孔
                    cr, cg, cb = 22.0, 19.0, 17.0
                    a = 255
                reel_buf[ridx] = clamp255(cr)
                reel_buf[ridx + 1] = clamp255(cg)
                reel_buf[ridx + 2] = clamp255(cb)
                reel_buf[ridx + 3] = clamp255(a)
            ridx += 4
    reel_img = Image.frombytes("RGBA", (rcw, rcw), bytes(reel_buf))
    reel_img = apply_edge_cosine_feather_mask(reel_img, feather_fraction=0.10, zero_guard_px=guard)
    results.append(("pbr_cassette_micro_reel.webp", downsample(reel_img, rw, rw)))

    # -------------------------------------------------------------------------
    # 6. pbr_cassette_strip_glass.webp (360x80) — 烟熏亚克力 38° 斜向折光覆盖层
    # -------------------------------------------------------------------------
    gw, gh = 360, 80
    gcw, gch = gw * SS, gh * SS
    gpad = 8 * SS
    gx0, gy0, gx1, gy1 = gpad, gpad, gcw - gpad, gch - gpad
    grad_rad = math.radians(38.0)
    ux, uy = math.cos(grad_rad), math.sin(grad_rad)
    gbuf = bytearray(gcw * gch * 4)
    gidx = 0
    rad_g = 10 * SS
    gmask = Image.new("L", (gcw, gch), 0)
    ImageDraw.Draw(gmask).rounded_rectangle((gx0, gy0, gx1, gy1), radius=rad_g, fill=255)
    gmask_px = gmask.load()
    span_w = max(gx1 - gx0, 1)
    span_h = max(gy1 - gy0, 1)
    for y in range(gch):
        ny = (y - gy0) / span_h
        for x in range(gcw):
            m = gmask_px[x, y]
            if m > 0:
                nx = (x - gx0) / span_w
                # 38° 斜向双条玻璃高光带
                proj = nx * ux + ny * uy * 0.45
                band1 = math.exp(-((proj - 0.34) / 0.065) ** 2)
                band2 = math.exp(-((proj - 0.50) / 0.025) ** 2) * 0.65
                top_rim = math.exp(-((ny) / 0.14) ** 2) * 0.28
                spec = min(1.0, band1 * 0.34 + band2 * 0.26 + top_rim * 0.22)
                # 顶部内凹微暗烟熏边缘
                smoked_top = max(0.0, 1.0 - ny * 4.5) * 0.26
                if spec > smoked_top:
                    r_c, g_c, b_c = 255.0, 250.0, 242.0
                    a_c = spec * 155.0 * (m / 255.0)
                else:
                    r_c, g_c, b_c = 18.0, 15.0, 13.0
                    a_c = smoked_top * 140.0 * (m / 255.0)
                gbuf[gidx] = clamp255(r_c)
                gbuf[gidx + 1] = clamp255(g_c)
                gbuf[gidx + 2] = clamp255(b_c)
                gbuf[gidx + 3] = clamp255(a_c)
            gidx += 4
    glass_img = Image.frombytes("RGBA", (gcw, gch), bytes(gbuf))
    glass_img = apply_edge_cosine_feather_mask(glass_img, feather_fraction=0.06, zero_guard_px=guard)
    results.append(("pbr_cassette_strip_glass.webp", downsample(glass_img, gw, gh)))

    return results


def bake_round37_hardware_buttons_and_pbr_assets() -> List[Tuple[str, Image.Image]]:
    """
    Round 37 全站 4 层极致拟物 PBR 实体硬件按键 + 铭牌 + 暗房磨砂相纸（全部 2× 超采样，外沿 >= 4px 严格 max_alpha == 0）：
    1. pbr_btn_pill_obsidian_well.webp  (320×112) — 精密 CNC 凹槽底座（内壁 AO + 底缘微反光）
    2. pbr_btn_pill_obsidian_cap.webp   (320×112) — 黑曜石阳极氧化拉丝铝实体长键帽（1px 金属折光亮边 + 2.5dp 裙边）
    3. pbr_btn_pill_ivory_cap.webp      (320×112) — 暖象牙微哑陶瓷立体长键帽
    4. pbr_btn_pill_brass_cap.webp      (320×112) — 暖黄铜车削金属立体长键帽
    5. pbr_btn_round_metal_cap.webp     (144×144) — 车削拉丝圆键帽（与 pbr_btn_edit_well 精准配对）
    6. pbr_toggle_track_recessed.webp   (360×96)  — 精密内陷金属滑槽（内壁 AO + 槽底微反光）
    7. pbr_toggle_thumb_knurled.webp    (200×84)  — 滚花拉丝金属实体拨钮滑块
    8. pbr_badge_brushed_plaque.webp    (360×88)  — 温暖香槟哑光拉丝金属/微磨砂亚克力物理铭牌
    9. pbr_darkroom_matte_grain.webp    (540×720) — 暗房哑光黑胶微粒纸肌理 PBR
    """
    results: List[Tuple[str, Image.Image]] = []
    guard = 6 * SS  # 下采样后外沿 6px 严格零 alpha，稳妥满足 >= 4px 契约

    def pill_sdf(px: float, py: float, cx: float, cy: float, half_straight: float, radius: float) -> float:
        dx = abs(px - cx) - half_straight
        if dx < 0.0:
            dx = 0.0
        dy = py - cy
        return math.hypot(dx, dy) - radius

    # -------------------------------------------------------------------------
    # 1. pbr_btn_pill_obsidian_well.webp (320×112)
    # -------------------------------------------------------------------------
    tw, th = 320, 112
    w, h = tw * SS, th * SS
    cx, cy = w * 0.5, h * 0.5
    well_r = h * 0.365
    well_half_s = w * 0.5 - well_r - 12.0 * SS
    buf = bytearray(w * h * 4)
    idx = 0
    for y in range(h):
        ny = (y - cy) / well_r
        for x in range(w):
            d = pill_sdf(x, y, cx, cy, well_half_s, well_r)
            if d <= 4.5 * SS:
                if d <= 0.0:
                    t = max(0.0, min(1.0, (ny + 1.0) * 0.5))
                    wall = max(0.0, 1.0 + d / (10.0 * SS))
                    ao = wall * wall * (1.0 - t * 0.52) * 34.0
                    br = lerp(34.0, 62.0, t) - ao
                    bg = lerp(30.0, 54.0, t) - ao * 0.95
                    bb = lerp(26.0, 46.0, t) - ao * 0.88
                    a = 248
                elif d <= 2.4 * SS:
                    bevel_k = 1.0 - abs(d / (2.4 * SS) - 0.5) * 1.6
                    top_light = max(-1.0, min(1.0, ny))
                    luma = 78.0 + top_light * 44.0 + bevel_k * 12.0
                    br, bg, bb = luma + 8.0, luma + 3.0, luma - 4.0
                    a = 242
                else:
                    aa = max(0.0, min(1.0, (4.5 * SS - d) / (2.1 * SS)))
                    br, bg, bb = 38.0, 32.0, 26.0
                    a = int(round(aa * 110.0))
                buf[idx] = clamp255(br)
                buf[idx + 1] = clamp255(bg)
                buf[idx + 2] = clamp255(bb)
                buf[idx + 3] = clamp255(a)
            idx += 4
    well_img = Image.frombytes("RGBA", (w, h), bytes(buf))
    well_img = add_subtle_paper_grain(well_img, strength=1.4, seed=3701)
    well_img = apply_edge_cosine_feather_mask(well_img, feather_fraction=0.08, zero_guard_px=guard)
    results.append(("pbr_btn_pill_obsidian_well.webp", downsample(well_img, tw, th)))

    # -------------------------------------------------------------------------
    # Helper: 立体微拱车削长键帽（OBSIDIAN / IVORY / BRASS）
    # -------------------------------------------------------------------------
    def bake_pill_cap(
        top_rgb: Tuple[float, float, float],
        bot_rgb: Tuple[float, float, float],
        skirt_top_rgb: Tuple[float, float, float],
        skirt_bot_rgb: Tuple[float, float, float],
        spec_strength: float,
        brush_strength: float,
        skirt_dy_px: float,
        seed: int,
    ) -> Image.Image:
        kw, kh = tw * SS, th * SS
        kcx = kw * 0.5
        kcy = kh * 0.468
        cap_r = kh * 0.325
        cap_half_s = kw * 0.5 - cap_r - 15.0 * SS
        skirt_shift = skirt_dy_px * SS

        sh = Image.new("RGBA", (kw, kh), (0, 0, 0, 0))
        sd = ImageDraw.Draw(sh)
        sh_bbox = (
            kcx - cap_half_s - cap_r,
            kcy - cap_r + skirt_shift + 2.0 * SS,
            kcx + cap_half_s + cap_r,
            kcy + cap_r + skirt_shift + 4.5 * SS,
        )
        sd.rounded_rectangle(sh_bbox, radius=int(round(cap_r)), fill=(22, 16, 10, 128))
        sh = sh.filter(ImageFilter.GaussianBlur(radius=4.2 * SS))

        sk_buf = bytearray(kw * kh * 4)
        sidx = 0
        for y in range(kh):
            for x in range(kw):
                d = pill_sdf(x, y, kcx, kcy + skirt_shift, cap_half_s, cap_r)
                if d <= 1.2 * SS:
                    aa = 1.0 if d <= -0.4 * SS else max(0.0, (1.2 * SS - d) / (1.6 * SS))
                    nx = max(-1.0, min(1.0, (x - kcx) / max(1.0, cap_half_s + cap_r)))
                    shade = 0.5 + 0.5 * (-nx * 0.45)
                    sk_buf[sidx] = clamp255(lerp(skirt_bot_rgb[0], skirt_top_rgb[0], shade))
                    sk_buf[sidx + 1] = clamp255(lerp(skirt_bot_rgb[1], skirt_top_rgb[1], shade))
                    sk_buf[sidx + 2] = clamp255(lerp(skirt_bot_rgb[2], skirt_top_rgb[2], shade))
                    sk_buf[sidx + 3] = clamp255(aa * 255.0)
                sidx += 4
        skirt = Image.frombytes("RGBA", (kw, kh), bytes(sk_buf))

        cap_buf = bytearray(kw * kh * 4)
        cidx = 0
        for y in range(kh):
            ny = (y - kcy) / cap_r
            row_brush = (math.sin(y * 0.95) * 0.65 + math.sin(y * 2.35 + 1.1) * 0.35) * brush_strength
            for x in range(kw):
                d = pill_sdf(x, y, kcx, kcy, cap_half_s, cap_r)
                if d <= 1.2 * SS:
                    aa = 1.0 if d <= -0.4 * SS else max(0.0, (1.2 * SS - d) / (1.6 * SS))
                    nx = max(-1.0, min(1.0, (x - kcx) / max(1.0, cap_half_s + cap_r)))
                    dome = max(0.0, 1.0 - ny * ny * 0.62 - nx * nx * 0.14) ** 0.5
                    t = max(0.0, min(1.0, (ny + 1.0) * 0.5 - dome * 0.16 + nx * 0.08))
                    cr = lerp(top_rgb[0], bot_rgb[0], t) + row_brush
                    cg = lerp(top_rgb[1], bot_rgb[1], t) + row_brush * 0.96
                    cb = lerp(top_rgb[2], bot_rgb[2], t) + row_brush * 0.90
                    if -3.6 * SS <= d <= 0.0:
                        rim_k = math.sin(((d + 3.6 * SS) / (3.6 * SS)) * math.pi)
                        top_k = max(0.0, -ny * 0.85 - nx * 0.18 + 0.18)
                        spec = rim_k * top_k * spec_strength
                        cr += spec
                        cg += spec * 0.98
                        cb += spec * 0.94
                        bot_k = max(0.0, ny * 0.85 - 0.15)
                        cr -= rim_k * bot_k * 16.0
                        cg -= rim_k * bot_k * 16.0
                        cb -= rim_k * bot_k * 16.0
                    cap_buf[cidx] = clamp255(cr)
                    cap_buf[cidx + 1] = clamp255(cg)
                    cap_buf[cidx + 2] = clamp255(cb)
                    cap_buf[cidx + 3] = clamp255(aa * 255.0)
                cidx += 4
        cap = Image.frombytes("RGBA", (kw, kh), bytes(cap_buf))

        out = Image.new("RGBA", (kw, kh), (0, 0, 0, 0))
        out = Image.alpha_composite(out, sh)
        out = Image.alpha_composite(out, skirt)
        out = Image.alpha_composite(out, cap)
        out = add_subtle_paper_grain(out, strength=1.5, seed=seed)
        out = apply_edge_cosine_feather_mask(out, feather_fraction=0.08, zero_guard_px=guard)
        return downsample(out, tw, th)

    # 2. pbr_btn_pill_obsidian_cap.webp (320×112) — 黑曜石阳极氧化拉丝铝实体长键帽
    results.append((
        "pbr_btn_pill_obsidian_cap.webp",
        bake_pill_cap(
            top_rgb=(64.0, 59.0, 54.0),
            bot_rgb=(28.0, 25.0, 22.0),
            skirt_top_rgb=(36.0, 32.0, 28.0),
            skirt_bot_rgb=(14.0, 12.0, 10.0),
            spec_strength=74.0,
            brush_strength=3.2,
            skirt_dy_px=5.2,
            seed=3702,
        ),
    ))

    # 3. pbr_btn_pill_ivory_cap.webp (320×112) — 暖象牙微哑陶瓷立体长键帽
    results.append((
        "pbr_btn_pill_ivory_cap.webp",
        bake_pill_cap(
            top_rgb=(252.0, 248.0, 241.0),
            bot_rgb=(228.0, 217.0, 202.0),
            skirt_top_rgb=(196.0, 181.0, 161.0),
            skirt_bot_rgb=(156.0, 140.0, 120.0),
            spec_strength=42.0,
            brush_strength=1.1,
            skirt_dy_px=4.8,
            seed=3703,
        ),
    ))

    # 4. pbr_btn_pill_brass_cap.webp (320×112) — 暖黄铜/暖赤陶黄铜车削金属立体长键帽
    results.append((
        "pbr_btn_pill_brass_cap.webp",
        bake_pill_cap(
            top_rgb=(224.0, 192.0, 140.0),
            bot_rgb=(176.0, 134.0, 78.0),
            skirt_top_rgb=(144.0, 104.0, 54.0),
            skirt_bot_rgb=(96.0, 66.0, 32.0),
            spec_strength=68.0,
            brush_strength=3.6,
            skirt_dy_px=4.8,
            seed=3704,
        ),
    ))

    # -------------------------------------------------------------------------
    # 5. pbr_btn_round_metal_cap.webp (144×144) — 车削拉丝圆键帽
    # -------------------------------------------------------------------------
    rtw, rth = 144, 144
    rw, rh = rtw * SS, rth * SS
    rcx, rcy = rw * 0.5, rh * 0.482
    rcap_r = rw * 0.352
    rskirt_dy = int(round(4.6 * SS))

    rsh = Image.new("RGBA", (rw, rh), (0, 0, 0, 0))
    rsd = ImageDraw.Draw(rsh)
    rsd.ellipse(
        (rcx - rcap_r * 1.03, rcy - rcap_r * 0.96 + 6.2 * SS, rcx + rcap_r * 1.03, rcy + rcap_r * 1.04 + 6.2 * SS),
        fill=(34, 24, 16, 124),
    )
    rsh = rsh.filter(ImageFilter.GaussianBlur(radius=4.5 * SS))

    rsk_buf = bytearray(rw * rh * 4)
    ridx = 0
    for y in range(rh):
        for x in range(rw):
            dx = (x - rcx) / rcap_r
            dy = (y - (rcy + rskirt_dy)) / rcap_r
            rr = math.hypot(dx, dy)
            if rr <= 1.015:
                aa = 1.0 if rr <= 0.985 else max(0.0, (1.015 - rr) / 0.03)
                shade = 0.5 + 0.5 * (-dx * 0.52 - dy * 0.35)
                rsk_buf[ridx] = clamp255(lerp(112.0, 178.0, shade))
                rsk_buf[ridx + 1] = clamp255(lerp(100.0, 164.0, shade))
                rsk_buf[ridx + 2] = clamp255(lerp(86.0, 144.0, shade))
                rsk_buf[ridx + 3] = clamp255(aa * 255.0)
            ridx += 4
    rskirt = Image.frombytes("RGBA", (rw, rh), bytes(rsk_buf))

    rcap_buf = bytearray(rw * rh * 4)
    rcidx = 0
    for y in range(rh):
        for x in range(rw):
            dx = (x - rcx) / rcap_r
            dy = (y - rcy) / rcap_r
            rr = math.hypot(dx, dy)
            if rr <= 1.015:
                aa = 1.0 if rr <= 0.985 else max(0.0, (1.015 - rr) / 0.03)
                ang = math.atan2(dy, dx)
                lathe = math.sin(rr * 64.0) * 2.4 + math.cos(ang * 2.0 + 0.85) * 5.2
                dome = max(0.0, 1.0 - rr * rr) ** 0.5
                light = (-dx * 0.42 - dy * 0.64 + dome * 0.52)
                t = max(0.0, min(1.0, (light + 0.42) / 1.44))
                cr = lerp(194.0, 246.0, t) + lathe
                cg = lerp(183.0, 238.0, t) + lathe * 0.96
                cb = lerp(168.0, 224.0, t) + lathe * 0.90
                if 0.87 <= rr <= 0.99:
                    rim_k = math.sin(((rr - 0.87) / 0.12) * math.pi)
                    top_k = max(0.0, -dy * 0.80 - dx * 0.32 + 0.24)
                    spec = rim_k * top_k * 52.0
                    cr += spec
                    cg += spec * 0.98
                    cb += spec * 0.94
                rcap_buf[rcidx] = clamp255(cr)
                rcap_buf[rcidx + 1] = clamp255(cg)
                rcap_buf[rcidx + 2] = clamp255(cb)
                rcap_buf[rcidx + 3] = clamp255(aa * 255.0)
            rcidx += 4
    rcap = Image.frombytes("RGBA", (rw, rh), bytes(rcap_buf))

    round_out = Image.new("RGBA", (rw, rh), (0, 0, 0, 0))
    round_out = Image.alpha_composite(round_out, rsh)
    round_out = Image.alpha_composite(round_out, rskirt)
    round_out = Image.alpha_composite(round_out, rcap)
    round_out = add_subtle_paper_grain(round_out, strength=1.5, seed=3705)
    round_out = apply_edge_cosine_feather_mask(round_out, feather_fraction=0.10, zero_guard_px=guard)
    results.append(("pbr_btn_round_metal_cap.webp", downsample(round_out, rtw, rth)))

    # -------------------------------------------------------------------------
    # 6. pbr_toggle_track_recessed.webp (360×96) — 精密内陷金属滑槽
    # -------------------------------------------------------------------------
    ttw, tth = 360, 96
    w, h = ttw * SS, tth * SS
    cx, cy = w * 0.5, h * 0.5
    tr = h * 0.375
    t_half_s = w * 0.5 - tr - 11.0 * SS
    tbuf = bytearray(w * h * 4)
    idx = 0
    for y in range(h):
        ny = (y - cy) / tr
        for x in range(w):
            d = pill_sdf(x, y, cx, cy, t_half_s, tr)
            if d <= 4.0 * SS:
                if d <= 0.0:
                    t = max(0.0, min(1.0, (ny + 1.0) * 0.5))
                    wall = max(0.0, 1.0 + d / (9.0 * SS))
                    ao = wall * wall * (1.0 - t * 0.58) * 32.0
                    groove = math.sin(y * 1.4) * 1.4
                    br = lerp(30.0, 58.0, t) - ao + groove
                    bg = lerp(25.0, 48.0, t) - ao * 0.95 + groove * 0.9
                    bb = lerp(21.0, 40.0, t) - ao * 0.88 + groove * 0.8
                    a = 248
                elif d <= 2.2 * SS:
                    bevel_k = 1.0 - abs(d / (2.2 * SS) - 0.5) * 1.6
                    top_light = max(-1.0, min(1.0, ny))
                    luma = 74.0 + top_light * 46.0 + bevel_k * 12.0
                    br, bg, bb = luma + 10.0, luma + 4.0, luma - 4.0
                    a = 244
                else:
                    aa = max(0.0, min(1.0, (4.0 * SS - d) / (1.8 * SS)))
                    br, bg, bb = 30.0, 24.0, 19.0
                    a = int(round(aa * 100.0))
                tbuf[idx] = clamp255(br)
                tbuf[idx + 1] = clamp255(bg)
                tbuf[idx + 2] = clamp255(bb)
                tbuf[idx + 3] = clamp255(a)
            idx += 4
    track_img = Image.frombytes("RGBA", (w, h), bytes(tbuf))
    track_img = add_subtle_paper_grain(track_img, strength=1.4, seed=3706)
    track_img = apply_edge_cosine_feather_mask(track_img, feather_fraction=0.08, zero_guard_px=guard)
    results.append(("pbr_toggle_track_recessed.webp", downsample(track_img, ttw, tth)))

    # -------------------------------------------------------------------------
    # 7. pbr_toggle_thumb_knurled.webp (200×84) — 滚花拉丝金属实体拨钮滑块
    # -------------------------------------------------------------------------
    kttw, ktth = 200, 84
    w, h = kttw * SS, ktth * SS
    cx, cy = w * 0.5, h * 0.470
    kr = h * 0.340
    k_half_s = w * 0.5 - kr - 12.0 * SS
    k_skirt_dy = 3.8 * SS

    ksh = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ksd = ImageDraw.Draw(ksh)
    ksd.rounded_rectangle(
        (cx - k_half_s - kr, cy - kr + k_skirt_dy + 1.5 * SS, cx + k_half_s + kr, cy + kr + k_skirt_dy + 3.5 * SS),
        radius=int(round(kr)),
        fill=(18, 12, 8, 120),
    )
    ksh = ksh.filter(ImageFilter.GaussianBlur(radius=3.2 * SS))

    ksk_buf = bytearray(w * h * 4)
    idx = 0
    for y in range(h):
        for x in range(w):
            d = pill_sdf(x, y, cx, cy + k_skirt_dy, k_half_s, kr)
            if d <= 1.2 * SS:
                aa = 1.0 if d <= -0.4 * SS else max(0.0, (1.2 * SS - d) / (1.6 * SS))
                nx = max(-1.0, min(1.0, (x - cx) / max(1.0, k_half_s + kr)))
                shade = 0.5 + 0.5 * (-nx * 0.45)
                ksk_buf[idx] = clamp255(lerp(154.0, 196.0, shade))
                ksk_buf[idx + 1] = clamp255(lerp(140.0, 182.0, shade))
                ksk_buf[idx + 2] = clamp255(lerp(122.0, 162.0, shade))
                ksk_buf[idx + 3] = clamp255(aa * 255.0)
            idx += 4
    kskirt = Image.frombytes("RGBA", (w, h), bytes(ksk_buf))

    kcap_buf = bytearray(w * h * 4)
    idx = 0
    for y in range(h):
        ny = (y - cy) / kr
        row_brush = math.sin(y * 1.15) * 1.6
        for x in range(w):
            d = pill_sdf(x, y, cx, cy, k_half_s, kr)
            if d <= 1.2 * SS:
                aa = 1.0 if d <= -0.4 * SS else max(0.0, (1.2 * SS - d) / (1.6 * SS))
                nx = max(-1.0, min(1.0, (x - cx) / max(1.0, k_half_s + kr)))
                dome = max(0.0, 1.0 - ny * ny * 0.55 - nx * nx * 0.16) ** 0.5
                t = max(0.0, min(1.0, (ny + 1.0) * 0.5 - dome * 0.15 + nx * 0.08))
                cr = lerp(250.0, 224.0, t) + row_brush
                cg = lerp(244.0, 214.0, t) + row_brush * 0.95
                cb = lerp(234.0, 198.0, t) + row_brush * 0.90
                abs_nx = abs(nx)
                if 0.60 <= abs_nx <= 0.89 and abs(ny) <= 0.62:
                    # Round 38: 拨钮左右两侧各 3 条清晰竖向机加工滚花防滑棱线（高光峰 + 暗槽谷）
                    y_env = math.cos((ny / 0.62) * math.pi * 0.5) ** 0.7
                    ridge_delta = 0.0
                    for rc in (0.66, 0.75, 0.84):
                        u = (abs_nx - rc) / 0.034
                        if -1.0 <= u <= 1.0:
                            # 左侧受光高光棱、右侧背光暗槽，形成一眼可辨的 CNC 滚花立体感
                            side_u = u if nx >= 0.0 else -u
                            groove = -math.sin(side_u * math.pi) * 38.0
                            crest = (1.0 - abs(side_u)) * 10.0
                            ridge_delta = (groove + crest) * y_env
                            break
                    if ridge_delta != 0.0:
                        cr += ridge_delta
                        cg += ridge_delta * 0.96
                        cb += ridge_delta * 0.90
                if -3.0 * SS <= d <= 0.0:
                    rim_k = math.sin(((d + 3.0 * SS) / (3.0 * SS)) * math.pi)
                    top_k = max(0.0, -ny * 0.82 - nx * 0.18 + 0.20)
                    spec = rim_k * top_k * 44.0
                    cr += spec
                    cg += spec * 0.98
                    cb += spec * 0.94
                kcap_buf[idx] = clamp255(cr)
                kcap_buf[idx + 1] = clamp255(cg)
                kcap_buf[idx + 2] = clamp255(cb)
                kcap_buf[idx + 3] = clamp255(aa * 255.0)
            idx += 4
    kcap = Image.frombytes("RGBA", (w, h), bytes(kcap_buf))

    thumb_out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    thumb_out = Image.alpha_composite(thumb_out, ksh)
    thumb_out = Image.alpha_composite(thumb_out, kskirt)
    thumb_out = Image.alpha_composite(thumb_out, kcap)
    thumb_out = add_subtle_paper_grain(thumb_out, strength=1.2, seed=3707)
    thumb_out = apply_edge_cosine_feather_mask(thumb_out, feather_fraction=0.08, zero_guard_px=guard)
    results.append(("pbr_toggle_thumb_knurled.webp", downsample(thumb_out, kttw, ktth)))

    # -------------------------------------------------------------------------
    # 8. pbr_badge_brushed_plaque.webp (360×88) — 温暖香槟哑光拉丝金属/微磨砂亚克力铭牌
    # -------------------------------------------------------------------------
    ptw, pth = 360, 88
    w, h = ptw * SS, pth * SS
    cx, cy = w * 0.5, h * 0.475
    pr = h * 0.345
    p_half_s = w * 0.5 - pr - 12.0 * SS

    psh = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    psd = ImageDraw.Draw(psh)
    psd.rounded_rectangle(
        (cx - p_half_s - pr, cy - pr + 3.2 * SS, cx + p_half_s + pr, cy + pr + 5.2 * SS),
        radius=int(round(pr)),
        fill=(64, 48, 32, 76),
    )
    psh = psh.filter(ImageFilter.GaussianBlur(radius=3.5 * SS))

    pbuf = bytearray(w * h * 4)
    idx = 0
    rivet_lx = cx - p_half_s - pr * 0.36
    rivet_rx = cx + p_half_s + pr * 0.36
    rivet_r = 3.2 * SS
    for y in range(h):
        ny = (y - cy) / pr
        row_brush = (math.sin(y * 1.1) * 0.65 + math.sin(y * 2.8 + 0.7) * 0.35) * 2.4
        for x in range(w):
            d = pill_sdf(x, y, cx, cy, p_half_s, pr)
            if d <= 1.2 * SS:
                aa = 1.0 if d <= -0.4 * SS else max(0.0, (1.2 * SS - d) / (1.6 * SS))
                nx = max(-1.0, min(1.0, (x - cx) / max(1.0, p_half_s + pr)))
                diag = max(0.0, min(1.0, 0.48 + ny * 0.38 + nx * 0.16))
                cr = lerp(236.0, 206.0, diag) + row_brush
                cg = lerp(223.0, 189.0, diag) + row_brush * 0.94
                cb = lerp(204.0, 166.0, diag) + row_brush * 0.86
                if -3.0 * SS <= d <= 0.0:
                    rim_k = math.sin(((d + 3.0 * SS) / (3.0 * SS)) * math.pi)
                    top_k = max(0.0, -ny * 0.82 - nx * 0.18 + 0.22)
                    bot_k = max(0.0, ny * 0.85 - 0.18)
                    spec = rim_k * top_k * 42.0
                    cr += spec - rim_k * bot_k * 24.0
                    cg += spec * 0.98 - rim_k * bot_k * 22.0
                    cb += spec * 0.92 - rim_k * bot_k * 20.0
                for rvx in (rivet_lx, rivet_rx):
                    rd = math.hypot(x - rvx, y - cy)
                    if rd <= rivet_r * 1.35:
                        if rd <= rivet_r:
                            r_dot = (-(x - rvx) * 0.45 - (y - cy) * 0.72) / rivet_r
                            cr = lerp(164.0, 232.0, max(0.0, min(1.0, 0.5 + r_dot * 0.5)))
                            cg = lerp(146.0, 218.0, max(0.0, min(1.0, 0.5 + r_dot * 0.5)))
                            cb = lerp(124.0, 194.0, max(0.0, min(1.0, 0.5 + r_dot * 0.5)))
                        else:
                            cr -= 18.0
                            cg -= 18.0
                            cb -= 16.0
                pbuf[idx] = clamp255(cr)
                pbuf[idx + 1] = clamp255(cg)
                pbuf[idx + 2] = clamp255(cb)
                pbuf[idx + 3] = clamp255(aa * 238.0)
            idx += 4
    plaque_body = Image.frombytes("RGBA", (w, h), bytes(pbuf))
    plaque_out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    plaque_out = Image.alpha_composite(plaque_out, psh)
    plaque_out = Image.alpha_composite(plaque_out, plaque_body)
    plaque_out = add_subtle_paper_grain(plaque_out, strength=1.5, seed=3708)
    plaque_out = apply_edge_cosine_feather_mask(plaque_out, feather_fraction=0.08, zero_guard_px=guard)
    results.append(("pbr_badge_brushed_plaque.webp", downsample(plaque_out, ptw, pth)))

    # -------------------------------------------------------------------------
    # 9. pbr_darkroom_matte_grain.webp (540×720) — 暗房哑光黑胶微粒纸肌理 PBR
    # -------------------------------------------------------------------------
    dtw, dth = 540, 720
    dw, dh = dtw * SS, dth * SS
    dark_base = make_vertical_gradient(
        dw,
        dh,
        (34, 30, 26),
        (20, 17, 15),
    ).convert("RGBA")

    glow = Image.new("RGBA", (dw, dh), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse((-dw * 0.22, -dh * 0.14, dw * 0.92, dh * 0.62), fill=(214, 184, 144, 22))
    glow = glow.filter(ImageFilter.GaussianBlur(radius=110 * SS))
    dark_base = Image.alpha_composite(dark_base, glow)

    fine_noise = Image.effect_noise((dw, dh), 14.0)
    coarse_noise = Image.effect_noise((dw // 4, dh // 4), 10.0).resize((dw, dh), Image.Resampling.BILINEAR)
    mixed_noise = ImageChops.blend(fine_noise, coarse_noise, 0.35)
    r_ch, g_ch, b_ch, a_ch = dark_base.split()
    noise_warm_r = mixed_noise.point(lambda v: clamp255(128 + (v - 128) * 0.24))
    noise_warm_g = mixed_noise.point(lambda v: clamp255(128 + (v - 128) * 0.22))
    noise_warm_b = mixed_noise.point(lambda v: clamp255(128 + (v - 128) * 0.19))
    r_ch = ImageChops.add(r_ch, noise_warm_r, scale=1.0, offset=-128)
    g_ch = ImageChops.add(g_ch, noise_warm_g, scale=1.0, offset=-128)
    b_ch = ImageChops.add(b_ch, noise_warm_b, scale=1.0, offset=-128)
    dark_grain = Image.merge("RGBA", (r_ch, g_ch, b_ch, a_ch))
    dark_grain = apply_edge_cosine_feather_mask(dark_grain, feather_fraction=0.04, zero_guard_px=guard)
    results.append(("pbr_darkroom_matte_grain.webp", downsample(dark_grain, dtw, dth)))

    return results


def bake_round38_wide_terracotta_bar_assets() -> List[Tuple[str, Image.Image]]:
    """
    Round 38 宽比例通栏暖古铜陶土 PBR 硬件长键（2× 超采样，外沿 >= 4px 严格 max_alpha == 0）：
    1. pbr_btn_bar_terracotta_well.webp (640×112) — 宽比例通栏 CNC 精密凹槽底座，端头圆角饱满不拉扁
    2. pbr_btn_bar_terracotta_cap.webp  (640×112) — 暖古铜陶土阳极氧化金属键帽（与 #C25B3A 呼应，带顶缘 1px 拉丝高光倒角与 2.2dp 立体裙边）
    """
    results: List[Tuple[str, Image.Image]] = []
    guard = 6 * SS  # 下采样后外沿 6px 严格零 alpha，稳妥满足 >= 4px 契约

    def pill_sdf(px: float, py: float, cx: float, cy: float, half_straight: float, radius: float) -> float:
        dx = abs(px - cx) - half_straight
        if dx < 0.0:
            dx = 0.0
        dy = py - cy
        return math.hypot(dx, dy) - radius

    tw, th = 640, 112
    w, h = tw * SS, th * SS
    cx, cy = w * 0.5, h * 0.5

    # 1. pbr_btn_bar_terracotta_well.webp (640×112) — 宽比例暖深古铜 CNC 凹槽底座
    well_r = h * 0.365
    well_half_s = w * 0.5 - well_r - 12.0 * SS
    wbuf = bytearray(w * h * 4)
    idx = 0
    for y in range(h):
        ny = (y - cy) / well_r
        for x in range(w):
            d = pill_sdf(x, y, cx, cy, well_half_s, well_r)
            if d <= 4.5 * SS:
                if d <= 0.0:
                    t = max(0.0, min(1.0, (ny + 1.0) * 0.5))
                    wall = max(0.0, 1.0 + d / (10.0 * SS))
                    ao = wall * wall * (1.0 - t * 0.52) * 32.0
                    br = lerp(46.0, 74.0, t) - ao
                    bg = lerp(32.0, 52.0, t) - ao * 0.92
                    bb = lerp(26.0, 42.0, t) - ao * 0.85
                    a = 248
                elif d <= 2.4 * SS:
                    bevel_k = 1.0 - abs(d / (2.4 * SS) - 0.5) * 1.6
                    top_light = max(-1.0, min(1.0, ny))
                    luma = 84.0 + top_light * 44.0 + bevel_k * 12.0
                    br, bg, bb = luma + 14.0, luma + 4.0, luma - 6.0
                    a = 242
                else:
                    aa = max(0.0, min(1.0, (4.5 * SS - d) / (2.1 * SS)))
                    br, bg, bb = 44.0, 31.0, 24.0
                    a = int(round(aa * 108.0))
                wbuf[idx] = clamp255(br)
                wbuf[idx + 1] = clamp255(bg)
                wbuf[idx + 2] = clamp255(bb)
                wbuf[idx + 3] = clamp255(a)
            idx += 4
    well_img = Image.frombytes("RGBA", (w, h), bytes(wbuf))
    well_img = add_subtle_paper_grain(well_img, strength=1.3, seed=3801)
    well_img = apply_edge_cosine_feather_mask(well_img, feather_fraction=0.04, zero_guard_px=guard)
    results.append(("pbr_btn_bar_terracotta_well.webp", downsample(well_img, tw, th)))

    # 2. pbr_btn_bar_terracotta_cap.webp (640×112) — 暖古铜陶土阳极氧化金属键帽
    kcx = w * 0.5
    kcy = h * 0.468
    cap_r = h * 0.325
    cap_half_s = w * 0.5 - cap_r - 15.0 * SS
    skirt_shift = 4.6 * SS  # ~2.2dp 立体侧壁裙边

    sh = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    sd = ImageDraw.Draw(sh)
    sh_bbox = (
        kcx - cap_half_s - cap_r,
        kcy - cap_r + skirt_shift + 2.0 * SS,
        kcx + cap_half_s + cap_r,
        kcy + cap_r + skirt_shift + 4.5 * SS,
    )
    sd.rounded_rectangle(sh_bbox, radius=int(round(cap_r)), fill=(32, 18, 12, 124))
    sh = sh.filter(ImageFilter.GaussianBlur(radius=4.0 * SS))

    top_rgb = (206.0, 108.0, 74.0)       # 暖古铜陶土顶面受光（与 #C25B3A 自然呼应）
    bot_rgb = (154.0, 66.0, 42.0)        # 暖古铜陶土底面深沉阳极氧化金属
    skirt_top_rgb = (128.0, 54.0, 34.0)  # 立体侧壁受光面
    skirt_bot_rgb = (82.0, 32.0, 20.0)   # 立体侧壁暗面

    sk_buf = bytearray(w * h * 4)
    sidx = 0
    for y in range(h):
        for x in range(w):
            d = pill_sdf(x, y, kcx, kcy + skirt_shift, cap_half_s, cap_r)
            if d <= 1.2 * SS:
                aa = 1.0 if d <= -0.4 * SS else max(0.0, (1.2 * SS - d) / (1.6 * SS))
                nx = max(-1.0, min(1.0, (x - kcx) / max(1.0, cap_half_s + cap_r)))
                shade = 0.5 + 0.5 * (-nx * 0.42)
                sk_buf[sidx] = clamp255(lerp(skirt_bot_rgb[0], skirt_top_rgb[0], shade))
                sk_buf[sidx + 1] = clamp255(lerp(skirt_bot_rgb[1], skirt_top_rgb[1], shade))
                sk_buf[sidx + 2] = clamp255(lerp(skirt_bot_rgb[2], skirt_top_rgb[2], shade))
                sk_buf[sidx + 3] = clamp255(aa * 255.0)
            sidx += 4
    skirt = Image.frombytes("RGBA", (w, h), bytes(sk_buf))

    cap_buf = bytearray(w * h * 4)
    cidx = 0
    for y in range(h):
        ny = (y - kcy) / cap_r
        row_brush = (math.sin(y * 0.95) * 0.65 + math.sin(y * 2.35 + 1.1) * 0.35) * 2.6
        for x in range(w):
            d = pill_sdf(x, y, kcx, kcy, cap_half_s, cap_r)
            if d <= 1.2 * SS:
                aa = 1.0 if d <= -0.4 * SS else max(0.0, (1.2 * SS - d) / (1.6 * SS))
                nx = max(-1.0, min(1.0, (x - kcx) / max(1.0, cap_half_s + cap_r)))
                dome = max(0.0, 1.0 - ny * ny * 0.60 - nx * nx * 0.08) ** 0.5
                t = max(0.0, min(1.0, (ny + 1.0) * 0.5 - dome * 0.14 + nx * 0.06))
                cr = lerp(top_rgb[0], bot_rgb[0], t) + row_brush
                cg = lerp(top_rgb[1], bot_rgb[1], t) + row_brush * 0.88
                cb = lerp(top_rgb[2], bot_rgb[2], t) + row_brush * 0.78
                # 顶部 1px 拉丝高光倒角与底沿微暗收口
                if -3.4 * SS <= d <= 0.0:
                    rim_k = math.sin(((d + 3.4 * SS) / (3.4 * SS)) * math.pi)
                    top_k = max(0.0, -ny * 0.88 - nx * 0.14 + 0.16)
                    spec = rim_k * top_k * 64.0
                    cr += spec
                    cg += spec * 0.84
                    cb += spec * 0.72
                    bot_k = max(0.0, ny * 0.85 - 0.15)
                    cr -= rim_k * bot_k * 18.0
                    cg -= rim_k * bot_k * 15.0
                    cb -= rim_k * bot_k * 12.0
                cap_buf[cidx] = clamp255(cr)
                cap_buf[cidx + 1] = clamp255(cg)
                cap_buf[cidx + 2] = clamp255(cb)
                cap_buf[cidx + 3] = clamp255(aa * 255.0)
            cidx += 4
    cap = Image.frombytes("RGBA", (w, h), bytes(cap_buf))

    cap_out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    cap_out = Image.alpha_composite(cap_out, sh)
    cap_out = Image.alpha_composite(cap_out, skirt)
    cap_out = Image.alpha_composite(cap_out, cap)
    cap_out = add_subtle_paper_grain(cap_out, strength=1.4, seed=3802)
    cap_out = apply_edge_cosine_feather_mask(cap_out, feather_fraction=0.04, zero_guard_px=guard)
    results.append(("pbr_btn_bar_terracotta_cap.webp", downsample(cap_out, tw, th)))

    return results


def bake_round55_wide_ivory_bar_assets() -> List[Tuple[str, Image.Image]]:
    """
    Round 55 宽比例通栏暖象牙微哑陶瓷 PBR 硬件长键帽（2× 超采样，外沿 >= 4px 严格 max_alpha == 0）：
    - pbr_btn_bar_ivory_cap.webp (640×112) — 与 pbr_btn_bar_terracotta_cap.webp 同源 640×112 宽比例几何，
      搭配暖象牙微哑陶瓷材质（与 pbr_btn_pill_ivory_cap.webp 同源色阶），彻底消除通栏禁用态左右圆角拉伸畸变。
    """
    results: List[Tuple[str, Image.Image]] = []
    guard = 6 * SS  # 下采样后外沿 6px 严格零 alpha，稳妥满足 >= 4px 契约

    def pill_sdf(px: float, py: float, cx: float, cy: float, half_straight: float, radius: float) -> float:
        dx = abs(px - cx) - half_straight
        if dx < 0.0:
            dx = 0.0
        dy = py - cy
        return math.hypot(dx, dy) - radius

    tw, th = 640, 112
    w, h = tw * SS, th * SS
    kcx = w * 0.5
    kcy = h * 0.468
    cap_r = h * 0.325
    cap_half_s = w * 0.5 - cap_r - 15.0 * SS
    skirt_shift = 4.6 * SS  # ~2.2dp 立体侧壁裙边，与陶土宽条长键一致

    sh = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    sd = ImageDraw.Draw(sh)
    sh_bbox = (
        kcx - cap_half_s - cap_r,
        kcy - cap_r + skirt_shift + 2.0 * SS,
        kcx + cap_half_s + cap_r,
        kcy + cap_r + skirt_shift + 4.5 * SS,
    )
    sd.rounded_rectangle(sh_bbox, radius=int(round(cap_r)), fill=(28, 22, 16, 116))
    sh = sh.filter(ImageFilter.GaussianBlur(radius=4.0 * SS))

    top_rgb = (252.0, 248.0, 241.0)       # 暖象牙微哑陶瓷受光顶面
    bot_rgb = (228.0, 217.0, 202.0)       # 暖象牙微哑陶瓷底面过渡
    skirt_top_rgb = (196.0, 181.0, 161.0) # 立体侧壁受光面
    skirt_bot_rgb = (156.0, 140.0, 120.0) # 立体侧壁暗面

    sk_buf = bytearray(w * h * 4)
    sidx = 0
    for y in range(h):
        for x in range(w):
            d = pill_sdf(x, y, kcx, kcy + skirt_shift, cap_half_s, cap_r)
            if d <= 1.2 * SS:
                aa = 1.0 if d <= -0.4 * SS else max(0.0, (1.2 * SS - d) / (1.6 * SS))
                nx = max(-1.0, min(1.0, (x - kcx) / max(1.0, cap_half_s + cap_r)))
                shade = 0.5 + 0.5 * (-nx * 0.42)
                sk_buf[sidx] = clamp255(lerp(skirt_bot_rgb[0], skirt_top_rgb[0], shade))
                sk_buf[sidx + 1] = clamp255(lerp(skirt_bot_rgb[1], skirt_top_rgb[1], shade))
                sk_buf[sidx + 2] = clamp255(lerp(skirt_bot_rgb[2], skirt_top_rgb[2], shade))
                sk_buf[sidx + 3] = clamp255(aa * 255.0)
            sidx += 4
    skirt = Image.frombytes("RGBA", (w, h), bytes(sk_buf))

    cap_buf = bytearray(w * h * 4)
    cidx = 0
    for y in range(h):
        ny = (y - kcy) / cap_r
        row_brush = (math.sin(y * 0.95) * 0.65 + math.sin(y * 2.35 + 1.1) * 0.35) * 1.1
        for x in range(w):
            d = pill_sdf(x, y, kcx, kcy, cap_half_s, cap_r)
            if d <= 1.2 * SS:
                aa = 1.0 if d <= -0.4 * SS else max(0.0, (1.2 * SS - d) / (1.6 * SS))
                nx = max(-1.0, min(1.0, (x - kcx) / max(1.0, cap_half_s + cap_r)))
                dome = max(0.0, 1.0 - ny * ny * 0.60 - nx * nx * 0.08) ** 0.5
                t = max(0.0, min(1.0, (ny + 1.0) * 0.5 - dome * 0.14 + nx * 0.06))
                cr = lerp(top_rgb[0], bot_rgb[0], t) + row_brush
                cg = lerp(top_rgb[1], bot_rgb[1], t) + row_brush * 0.96
                cb = lerp(top_rgb[2], bot_rgb[2], t) + row_brush * 0.90
                if -3.4 * SS <= d <= 0.0:
                    rim_k = math.sin(((d + 3.4 * SS) / (3.4 * SS)) * math.pi)
                    top_k = max(0.0, -ny * 0.88 - nx * 0.14 + 0.16)
                    spec = rim_k * top_k * 42.0
                    cr += spec
                    cg += spec * 0.98
                    cb += spec * 0.94
                    bot_k = max(0.0, ny * 0.85 - 0.15)
                    cr -= rim_k * bot_k * 16.0
                    cg -= rim_k * bot_k * 16.0
                    cb -= rim_k * bot_k * 16.0
                cap_buf[cidx] = clamp255(cr)
                cap_buf[cidx + 1] = clamp255(cg)
                cap_buf[cidx + 2] = clamp255(cb)
                cap_buf[cidx + 3] = clamp255(aa * 255.0)
            cidx += 4
    cap = Image.frombytes("RGBA", (w, h), bytes(cap_buf))

    cap_out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    cap_out = Image.alpha_composite(cap_out, sh)
    cap_out = Image.alpha_composite(cap_out, skirt)
    cap_out = Image.alpha_composite(cap_out, cap)
    cap_out = add_subtle_paper_grain(cap_out, strength=1.4, seed=5501)
    cap_out = apply_edge_cosine_feather_mask(cap_out, feather_fraction=0.04, zero_guard_px=guard)
    results.append(("pbr_btn_bar_ivory_cap.webp", downsample(cap_out, tw, th)))

    return results


# =============================================================================
# 9. 可视化校验拼图生成 (/tmp/pbr_assets_preview.png)
# =============================================================================

def generate_preview_sheet(assets: dict[str, Image.Image]) -> None:
    """将核心模块烘焙资产（含暖阳灰泥墙 3D 明信片架、复古邮票背面与 3D 拟物磁带）合成为高清校验拼图。"""
    w, h = 1600, 1120
    desk = assets["pbr_rack_sunlit_wall.webp"].resize((w, h), Image.Resampling.LANCZOS).convert("RGBA")

    def paste_fit(src: Image.Image, x: int, y: int, target_w: int, target_h: int) -> None:
        resized = src.convert("RGBA").resize((target_w, target_h), Image.Resampling.LANCZOS)
        desk.alpha_composite(resized, (x, y))

    # 左侧：3D 明信片架暖阳墙 + 中央拉丝铬钢立杆 + 双层镀铬丝网插槽预览
    paste_fit(assets["pbr_rack_center_pole.webp"], 388, 0, 28, h)
    for row_y in (220, 520, 820):
        paste_fit(assets["pbr_rack_wire_pocket.webp"], 150, row_y, 220, 92)
        paste_fit(assets["pbr_rack_wire_pocket.webp"], 430, row_y, 220, 92)

    # 右侧：复古微点纹米褐明信片背面 + 齿孔邮票与波浪邮戳 + 底部 46dp 极简 PBR 细条磁带预览
    paste_fit(assets["pbr_postcard_kraft_back.webp"], 860, 140, 560, 812)
    paste_fit(assets["pbr_postcard_stamp_frame.webp"], 1140, 185, 250, 164)
    paste_fit(assets["pbr_btn_edit_well.webp"], 910, 742, 68, 68)
    paste_fit(assets["pbr_btn_edit_keycap_idle.webp"], 910, 742, 68, 68)
    cas_x, cas_y, cas_w, cas_h = 900, 830, 480, 90
    paste_fit(assets["pbr_cassette_strip_shell.webp"], cas_x, cas_y, cas_w, cas_h)
    paste_fit(assets["pbr_cassette_micro_reel.webp"], cas_x + 140, cas_y + 27, 36, 36)
    paste_fit(assets["pbr_cassette_micro_reel.webp"], cas_x + 250, cas_y + 27, 36, 36)
    paste_fit(assets["pbr_cassette_strip_glass.webp"], cas_x + 115, cas_y + 21, 220, 48)

    desk.convert("RGB").save(PREVIEW_PATH, format="PNG")


def main() -> None:
    t0 = time.perf_counter()
    all_assets: List[Tuple[str, Image.Image]] = []

    print("[PBR Baker] 正在以 2× 超采样烘焙全套离线 PBR 资产（含 3D 四面旋转明信片架与 Round 36 细条磁带/物理微开关）...")
    all_assets.append(bake_studio_desk_bg())
    all_assets.extend(bake_carrier_polaroid())
    all_assets.extend(bake_carrier_acrylic())
    all_assets.extend(bake_carrier_ceramic())
    all_assets.extend(bake_album_assets())
    all_assets.append(bake_lightbox_tray())
    all_assets.append(bake_postcard_linen_back())
    all_assets.extend(bake_mdvinyl_and_tp7_assets())
    all_assets.extend(bake_common_buttons_and_swatches())
    all_assets.extend(bake_popsa_photobook_assets())
    all_assets.extend(bake_fomz_detail_assets())
    all_assets.extend(bake_postcard_rack_assets())
    all_assets.append(bake_postcard_float_shadow())
    all_assets.extend(bake_round33_postcard_and_flange_assets())
    all_assets.extend(bake_round36_postcard_back_assets())
    all_assets.extend(bake_round37_hardware_buttons_and_pbr_assets())
    all_assets.extend(bake_round38_wide_terracotta_bar_assets())
    all_assets.extend(bake_round55_wide_ivory_bar_assets())

    total_bytes = 0
    asset_map: dict[str, Image.Image] = {}
    for name, img in all_assets:
        path, size = save_webp(img, name, quality=92)
        total_bytes += size
        asset_map[name] = img
        print(f"  ✓ {name:34s} {img.size[0]:4d}x{img.size[1]:<4d}  {size / 1024:6.1f} KB")

    generate_preview_sheet(asset_map)

    # 回读磁盘 WebP 执行 4px 外缘零 alpha 严格校验（根绝相框 90° 硬直角投影底块）
    edge_check_assets = [
        "pbr_carrier_polaroid_base.webp",
        "pbr_carrier_polaroid_overlay.webp",
        "pbr_carrier_acrylic_base.webp",
        "pbr_carrier_acrylic_overlay.webp",
        "pbr_carrier_ceramic_base.webp",
        "pbr_carrier_ceramic_overlay.webp",
        "pbr_postcard_linen_back.webp",
        "pbr_album_hardcover_base.webp",
        "pbr_tp7_chassis.webp",
        "pbr_detail_dock_base.webp",
        "pbr_btn_circle_up.webp",
        "pbr_btn_pill_up.webp",
        "pbr_swatch_polaroid.webp",
        "pbr_swatch_acrylic.webp",
        "pbr_swatch_ceramic.webp",
        "pbr_tp7_key_rec_up.webp",
        "pbr_tp7_key_play_up.webp",
        "pbr_tp7_key_stop_up.webp",
        "pbr_photobook_spread_base.webp",
        "pbr_popsa_btn_small.webp",
        "pbr_popsa_btn_shutter.webp",
        "pbr_rack_wire_pocket.webp",
        "pbr_postcard_stamp_frame.webp",
        "pbr_postcard_float_shadow.webp",
        "pbr_photo_matte_sheen.webp",
        "pbr_rack_base_flange.webp",
        "pbr_btn_edit_well.webp",
        "pbr_btn_edit_keycap_idle.webp",
        "pbr_btn_edit_keycap_active.webp",
        "pbr_cassette_strip_shell.webp",
        "pbr_cassette_micro_reel.webp",
        "pbr_cassette_strip_glass.webp",
        "pbr_btn_pill_obsidian_well.webp",
        "pbr_btn_pill_obsidian_cap.webp",
        "pbr_btn_pill_ivory_cap.webp",
        "pbr_btn_pill_brass_cap.webp",
        "pbr_btn_round_metal_cap.webp",
        "pbr_toggle_track_recessed.webp",
        "pbr_toggle_thumb_knurled.webp",
        "pbr_badge_brushed_plaque.webp",
        "pbr_darkroom_matte_grain.webp",
        "pbr_btn_bar_terracotta_well.webp",
        "pbr_btn_bar_terracotta_cap.webp",
        "pbr_btn_bar_ivory_cap.webp",
    ]
    edge_failures: List[str] = []
    band = 4
    for fname in edge_check_assets:
        im = Image.open(OUT_DIR / fname).convert("RGBA")
        iw, ih = im.size
        alpha = im.split()[3]
        top_max = max(alpha.crop((0, 0, iw, band)).getdata())
        bot_max = max(alpha.crop((0, ih - band, iw, ih)).getdata())
        left_max = max(alpha.crop((0, 0, band, ih)).getdata())
        right_max = max(alpha.crop((iw - band, 0, iw, ih)).getdata())
        if max(top_max, bot_max, left_max, right_max) != 0:
            edge_failures.append(f"{fname}: T={top_max} B={bot_max} L={left_max} R={right_max}")

    if edge_failures:
        raise RuntimeError("4px edge zero-alpha check failed:\n  " + "\n  ".join(edge_failures))

    if total_bytes >= 2_000_000:
        raise RuntimeError(f"Total PBR WebP size {total_bytes} exceeds 2 MB budget")

    elapsed = time.perf_counter() - t0
    print(f"[PBR Baker] 4px 四边零 alpha 校验全部通过 ({len(edge_check_assets)} 份资产 max_alpha == 0)！")
    print(f"[PBR Baker] 全部 {len(all_assets)} 份资产烘焙完成！总大小: {total_bytes / 1024:.1f} KB ({total_bytes / (1024 * 1024):.2f} MB)，耗时 {elapsed:.2f}s")
    print(f"[PBR Baker] 视觉校验拼图已输出至: {PREVIEW_PATH}")


if __name__ == "__main__":
    main()
