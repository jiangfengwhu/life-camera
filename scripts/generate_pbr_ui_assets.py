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

from PIL import Image, ImageChops, ImageDraw, ImageFilter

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
    feather_fraction: float = 0.12,
    edges: Sequence[str] = ("top", "bottom", "left", "right"),
    zero_guard_px: int = 2 * SS,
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
    feather_fraction: float = 0.12,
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
    通透暖奶白柔光画廊桌面：
    #F7F3EC（左上柔光）→ #EFE9DF（右下微暖），带极细腻柔光过渡与极轻暖纸肌理，
    彻底告别泥色洞石与暗脏条纹。
    """
    w, h = 720, 1600
    base = make_vertical_gradient(w, h, hex_rgb("#F7F3EC"), hex_rgb("#EFE9DF")).convert("RGBA")

    # 左上角通透柔光窗漫射光晕（干净高级、不发白过曝）
    glow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    dg = ImageDraw.Draw(glow)
    dg.ellipse((-int(w * 0.25), -int(h * 0.08), int(w * 0.95), int(h * 0.56)), fill=(255, 253, 249, 78))
    glow = glow.filter(ImageFilter.GaussianBlur(140))
    base = Image.alpha_composite(base, glow)

    # 中央偏下极轻暖米承托渐变，让白色相卡轮廓利落分明
    warm_center = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    dc = ImageDraw.Draw(warm_center)
    dc.ellipse((int(w * 0.05), int(h * 0.30), int(w * 0.95), int(h * 0.92)), fill=(235, 227, 214, 34))
    warm_center = warm_center.filter(ImageFilter.GaussianBlur(120))
    base = Image.alpha_composite(base, warm_center)

    rgb = add_subtle_paper_grain(base.convert("RGB"), strength=2.2, seed=101)
    return "pbr_studio_desk_bg.webp", rgb


# =============================================================================
# 3. 模块 1：首页 3 款 3D 实体相卡 (900 x 1120, base + overlay 双层)
# =============================================================================

def bake_carrier_polaroid() -> List[Tuple[str, Image.Image]]:
    """
    Fomz 经典拍立得厚白卡 (900 x 1120, 2× 超采样):
    - Card body: x=[0.075..0.925], y=[0.048..0.918], corner r=26px (干净利落微圆角)
    - Photo well: x=[0.130..0.870], y=[0.098..0.742], corner r=8px (上左右等宽窄白边 + 底部宽下巴)
    """
    tw, th = 900, 1120
    w, h = tw * SS, th * SS
    c_box = (int(w * 0.075), int(h * 0.048), int(w * 0.925), int(h * 0.918))
    p_box = (int(w * 0.130), int(h * 0.098), int(w * 0.870), int(h * 0.742))
    c_rad, p_rad = 26 * SS, 8 * SS

    # --- BASE ---
    base = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    base = draw_dual_daylight_shadow(
        base, c_box, radius=c_rad,
        contact_dy=6 * SS, contact_blur=9 * SS, contact_alpha=46,
        cast_dx=6 * SS, cast_dy=26 * SS, cast_blur=36 * SS, cast_alpha=36,
        shadow_rgb=(82, 70, 56),
    )

    # 纯净暖白厚卡本体 (#FFFEFB → #F9F5EE)
    card_grad = make_linear_gradient_rgba(
        w, h, hex_rgba("#FFFEFB", 255), hex_rgba("#F8F4EC", 255), angle_deg=155.0
    )
    card_grad = add_subtle_paper_grain(card_grad, strength=1.8, seed=201)
    card_mask = rounded_rect_mask(w, h, c_box, c_rad)
    card_layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    card_layer.paste(card_grad, (0, 0), card_mask)
    base = Image.alpha_composite(base, card_layer)

    # 3D 倒角高光与纸张厚度下沿
    base = apply_3d_bevel_highlights(base, c_box, c_rad, top_highlight_alpha=215, bottom_shade_alpha=42, bevel_width=3 * SS)

    # 照片内槽极浅暖底（未加载图片时过渡自然）
    well_mask = rounded_rect_mask(w, h, p_box, p_rad)
    well_fill = Image.new("RGBA", (w, h), hex_rgba("#EDE7DD", 255))
    base.paste(well_fill, (0, 0), well_mask)

    # --- OVERLAY (照片内框极细物理压痕凹槽 + 顶部轻内影) ---
    overlay = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    # 内槽上方/左侧极细物理压凹内影
    inner_sh = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    dsh = ImageDraw.Draw(inner_sh)
    dsh.rounded_rectangle(
        (p_box[0] - 2 * SS, p_box[1] - 2 * SS, p_box[2] + 2 * SS, p_box[3] + 2 * SS),
        radius=p_rad + 2 * SS,
        outline=(86, 74, 60, 56),
        width=3 * SS,
    )
    inner_sh = inner_sh.filter(ImageFilter.GaussianBlur(2.2 * SS))
    # 裁剪到照片槽内部形成内凹影
    overlay.paste(inner_sh, (0, 0), well_mask)

    # 内槽下/右缘极细白纸反光压痕棱线
    rim_hi = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    drh = ImageDraw.Draw(rim_hi)
    drh.rounded_rectangle(
        (p_box[0], p_box[1], p_box[2], p_box[3]),
        radius=p_rad,
        outline=(255, 255, 255, 130),
        width=1 * SS,
    )
    # 仅保留下右缘微光
    rh_grad = make_linear_gradient_rgba(w, h, (255, 255, 255, 0), (255, 255, 255, 255), angle_deg=140.0)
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

    # 透明厚亚克力基体（高透乳白微冰蓝折射）
    body_grad = make_linear_gradient_rgba(
        w, h, (250, 253, 255, 224), (235, 242, 249, 214), angle_deg=142.0
    )
    card_mask = rounded_rect_mask(w, h, c_box, c_rad)
    body_layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    body_layer.paste(body_grad, (0, 0), card_mask)
    base = Image.alpha_composite(base, body_layer)

    # 光学厚边折射带（外框内缩双层高透边缘）
    refract = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    dr = ImageDraw.Draw(refract)
    dr.rounded_rectangle(c_box, radius=c_rad, outline=(255, 255, 255, 225), width=6 * SS)
    dr.rounded_rectangle(
        (c_box[0] + 7 * SS, c_box[1] + 7 * SS, c_box[2] - 7 * SS, c_box[3] - 7 * SS),
        radius=c_rad - 6 * SS,
        outline=(196, 214, 232, 110),
        width=3 * SS,
    )
    refract = refract.filter(ImageFilter.GaussianBlur(1.5 * SS))
    base = Image.alpha_composite(base, refract)

    # --- OVERLAY (亚克力表层斜向玻璃光泽 + 4 颗车削钕磁铁) ---
    overlay = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    # 柔和斜向光学玻璃反光条
    sheen = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ds = ImageDraw.Draw(sheen)
    ds.polygon(
        [
            (int(w * 0.08), int(h * 0.05)),
            (int(w * 0.42), int(h * 0.05)),
            (int(w * 0.16), int(h * 0.62)),
            (int(w * 0.08), int(h * 0.46)),
        ],
        fill=(255, 255, 255, 42),
    )
    sheen = sheen.filter(ImageFilter.GaussianBlur(22 * SS))
    sheen.putalpha(ImageChops.multiply(sheen.split()[3], card_mask))
    overlay = Image.alpha_composite(overlay, sheen)

    # 外缘清亮高光环
    overlay = apply_3d_bevel_highlights(overlay, c_box, c_rad, top_highlight_alpha=235, bottom_shade_alpha=36, bevel_width=3 * SS)

    # 四颗拉丝钕磁铁（居中于亚克力四角边带）
    mx_l = int(w * 0.112)
    mx_r = int(w * 0.888)
    my_t = int(h * 0.084)
    my_b = int(h * 0.882)
    mr = int(16 * SS)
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

    # 奶白暖亚麻精装封面底衬 (#F2ECE2 → #E7DFD2)
    cov_grad = make_linear_gradient_rgba(
        w, h, hex_rgba("#F3EDE4", 255), hex_rgba("#E8E0D3", 255), angle_deg=150.0
    )
    cov_grad = add_subtle_paper_grain(cov_grad, strength=2.4, seed=301)
    cov_mask = rounded_rect_mask(w, h, cover_box, c_rad)
    cov_layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    cov_layer.paste(cov_grad, (0, 0), cov_mask)
    hc = Image.alpha_composite(hc, cov_layer)
    hc = apply_3d_bevel_highlights(hc, cover_box, c_rad, top_highlight_alpha=185, bottom_shade_alpha=42, bevel_width=3 * SS)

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

    # 左侧 3 组活页环穿孔（干净浅暖灰内圈，不死黑）
    dp = ImageDraw.Draw(page)
    hole_x = int(sw * 0.056)
    hole_r = int(11 * SS)
    for gy in (0.19, 0.50, 0.81):
        for dy_frac in (-0.026, 0.026):
            hy = int(sh * (gy + dy_frac))
            dp.ellipse((hole_x - hole_r, hy - hole_r, hole_x + hole_r, hy + hole_r), fill=hex_rgba("#DDD5C8", 255), outline=hex_rgba("#C8BEB0", 200), width=SS)
            dp.ellipse((hole_x - int(hole_r * 0.72), hy - int(hole_r * 0.72), hole_x + int(hole_r * 0.72), hy + int(hole_r * 0.72)), fill=hex_rgba("#ECE6DC", 255))

    # 16 格 4×4 空槽位：极克制的浅暖灰压痕虚框（干净利落，绝不发黑发脏）
    gx0, gy0, gx1, gy1 = sw * 0.135, sh * 0.055, sw * 0.945, sh * 0.945
    gap_x, gap_y = sw * 0.020, sh * 0.018
    cell_w = (gx1 - gx0 - gap_x * 3) / 4.0
    cell_h = (gy1 - gy0 - gap_y * 3) / 4.0

    for row in range(4):
        for col in range(4):
            cx0 = int(round(gx0 + col * (cell_w + gap_x)))
            cy0 = int(round(gy0 + row * (cell_h + gap_y)))
            cx1 = int(round(cx0 + cell_w))
            cy1 = int(round(cy0 + cell_h))
            # 极浅暖灰压痕底
            dp.rounded_rectangle((cx0, cy0, cx1, cy1), radius=8 * SS, fill=hex_rgba("#F2EDE4", 215))
            # 精致克制的浅暖灰虚线边（四个边断续短线段）
            dash_col = hex_rgba("#D5CCBE", 205)
            dash_len = 9 * SS
            dash_gap = 7 * SS
            pad = 2 * SS
            # 上下边
            x = cx0 + 10 * SS
            while x < cx1 - 10 * SS:
                ex = min(x + dash_len, cx1 - 10 * SS)
                dp.line((x, cy0 + pad, ex, cy0 + pad), fill=dash_col, width=SS + 1)
                dp.line((x, cy1 - pad, ex, cy1 - pad), fill=dash_col, width=SS + 1)
                x += dash_len + dash_gap
            # 左右边
            y = cy0 + 10 * SS
            while y < cy1 - 10 * SS:
                ey = min(y + dash_len, cy1 - 10 * SS)
                dp.line((cx0 + pad, y, cx0 + pad, ey), fill=dash_col, width=SS + 1)
                dp.line((cx1 - pad, y, cx1 - pad, ey), fill=dash_col, width=SS + 1)
                y += dash_len + dash_gap

    page = apply_3d_bevel_highlights(page, page_box, p_rad, top_highlight_alpha=180, bottom_shade_alpha=28, bevel_width=2 * SS)
    results.append(("pbr_album_page_sheet.webp", downsample(page, pw, ph)))

    # --- 3. Chrome Twin Rings (240 x 1320) ---
    rw, rh = 240, 1320
    rsw, rsh = rw * SS, rh * SS
    rings = Image.new("RGBA", (rsw, rsh), (0, 0, 0, 0))
    # 先画轻柔落影
    ring_sh = Image.new("RGBA", (rsw, rsh), (0, 0, 0, 0))
    drs = ImageDraw.Draw(ring_sh)
    for gy in (0.19, 0.50, 0.81):
        for dy_frac in (-0.026, 0.026):
            cy = int(rsh * (gy + dy_frac))
            rx0, rx1 = int(rsw * 0.14), int(rsw * 0.72)
            thick = int(11 * SS)
            drs.rounded_rectangle((rx0 + 4 * SS, cy - thick // 2 + 7 * SS, rx1 + 4 * SS, cy + thick // 2 + 7 * SS), radius=thick // 2, fill=(78, 68, 56, 52))
    ring_sh = ring_sh.filter(ImageFilter.GaussianBlur(5 * SS))
    rings = Image.alpha_composite(rings, ring_sh)

    # 轻柔镀铬金属双环本体（多段高光圆柱渐变）
    dr = ImageDraw.Draw(rings)
    for gy in (0.19, 0.50, 0.81):
        for dy_frac in (-0.026, 0.026):
            cy = int(rsh * (gy + dy_frac))
            rx0, rx1 = int(rsw * 0.14), int(rsw * 0.72)
            thick = int(11 * SS)
            # 底层柔和镀铬银灰
            dr.rounded_rectangle((rx0, cy - thick // 2, rx1, cy + thick // 2), radius=thick // 2, fill=(192, 196, 202, 255))
            # 上半部柔亮白银
            dr.rounded_rectangle((rx0 + 2 * SS, cy - thick // 2 + SS, rx1 - 2 * SS, cy + SS), radius=thick // 3, fill=(238, 241, 245, 255))
            # 顶部镜面高光细条
            dr.rounded_rectangle((rx0 + 8 * SS, cy - thick // 2 + 2 * SS, rx1 - 10 * SS, cy - thick // 2 + 4 * SS), radius=SS, fill=(255, 255, 255, 245))
            # 下缘极轻暗带增强圆柱体积
            dr.rounded_rectangle((rx0 + 4 * SS, cy + thick // 2 - 3 * SS, rx1 - 4 * SS, cy + thick // 2 - SS), radius=SS, fill=(144, 148, 154, 185))
    results.append(("pbr_album_chrome_rings.webp", downsample(rings, rw, rh)))

    # --- 4. PP Protective Sleeve Sheen Overlay (840 x 1320) ---
    sheen = Image.new("RGBA", (sw, sh), (0, 0, 0, 0))
    dsh = ImageDraw.Draw(sheen)
    # 两条极轻柔斜向通透窗影高光（instax UP! 护膜质感）
    dsh.polygon(
        [(int(sw * 0.10), 0), (int(sw * 0.44), 0), (int(sw * 0.12), int(sh * 0.56)), (0, int(sh * 0.36))],
        fill=(255, 255, 255, 34),
    )
    dsh.polygon(
        [(int(sw * 0.62), int(sh * 0.14)), (int(sw * 0.94), int(sh * 0.14)), (int(sw * 0.42), int(sh * 0.96)), (int(sw * 0.24), int(sh * 0.96))],
        fill=(255, 255, 255, 22),
    )
    sheen = sheen.filter(ImageFilter.GaussianBlur(28 * SS))
    sheen.putalpha(ImageChops.multiply(sheen.split()[3], p_mask))
    results.append(("pbr_album_pp_sheen_overlay.webp", downsample(sheen, pw, ph)))

    return results


# =============================================================================
# 5. 模块 3：系统相册选取抽屉外壳 (900 x 1200) — Popsa 亮色奶白面板
# =============================================================================

def bake_lightbox_tray() -> Tuple[str, Image.Image]:
    """
    Popsa 亮色奶白圆角抽屉外壳 (#FAF8F5)，底部大圆角 + 轻盈柔和阴影，
    彻底取代旧版工业铝框暗盒。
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
        fill=(62, 54, 44, 46),
    )
    sh = sh.filter(ImageFilter.GaussianBlur(18 * SS))
    sh = apply_edge_cosine_feather_mask(sh, feather_fraction=0.12, edges=("bottom",))
    out = Image.alpha_composite(out, sh)

    # 干净暖白抽屉面板 (#FAF8F5 → #F6F3EE)
    panel = make_vertical_gradient(w, h, hex_rgb("#FAF8F5"), hex_rgb("#F5F2EC")).convert("RGBA")
    mask = rounded_rect_mask(w, h, box, rad)
    layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    layer.paste(panel, (0, 0), mask)
    out = Image.alpha_composite(out, layer)

    # 底部极细暖灰收边高光
    edge = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(edge).rounded_rectangle(box, radius=rad, outline=(218, 210, 198, 165), width=2 * SS)
    out = Image.alpha_composite(out, edge)

    return "pbr_lightbox_tray.webp", downsample(out, tw, th)


# =============================================================================
# 6. 模块 4：详情页背面棉纸明信片 (900 x 1320) — Fomz #8 + Retro #3
# =============================================================================

def bake_postcard_linen_back() -> Tuple[str, Image.Image]:
    """
    温润奶白棉纸明信片 (#FCF9F4)：
    - 极细微棉纸肌理
    - 上半书写区精致柔和横线 (#E6DDD0)
    - 右上角淡雅复古邮戳圆环与邮票压痕角框
    - 通透双层日光软影
    """
    tw, th = 900, 1320
    w, h = tw * SS, th * SS
    c_box = (int(w * 0.045), int(h * 0.024), int(w * 0.955), int(h * 0.962))
    c_rad = 26 * SS

    out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    out = draw_dual_daylight_shadow(
        out, c_box, radius=c_rad,
        contact_dy=6 * SS, contact_blur=9 * SS, contact_alpha=44,
        cast_dx=6 * SS, cast_dy=24 * SS, cast_blur=34 * SS, cast_alpha=34,
        shadow_rgb=(82, 70, 56),
    )

    # 温润奶白棉纸底 (#FCF9F4 → #F7F2E9)
    paper = make_linear_gradient_rgba(
        w, h, hex_rgba("#FCF9F4", 255), hex_rgba("#F7F2E9", 255), angle_deg=155.0
    )
    paper = add_subtle_paper_grain(paper, strength=2.6, seed=401)
    mask = rounded_rect_mask(w, h, c_box, c_rad)
    body = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    body.paste(paper, (0, 0), mask)
    out = Image.alpha_composite(out, body)

    d = ImageDraw.Draw(out)

    # 上半区精致横线书写区（6 条柔和暖灰信线，对齐 BasicTextField 行高）
    line_x0, line_x1 = int(w * 0.11), int(w * 0.89)
    for i in range(6):
        ly = int(h * (0.145 + i * 0.056))
        d.line((line_x0, ly, line_x1, ly), fill=hex_rgba("#E4DBD0", 185), width=SS + 1)

    # 右上内侧留白区淡雅复古邮戳圆环装饰（向左微调，与最右上角 ↺ 翻面圆钮保持清晰间距、零重叠）
    pm_cx, pm_cy = int(w * 0.705), int(h * 0.092)
    pm_col = hex_rgba("#C8B9A6", 110)
    d.ellipse((pm_cx - 46 * SS, pm_cy - 46 * SS, pm_cx + 46 * SS, pm_cy + 46 * SS), outline=pm_col, width=2 * SS)
    d.ellipse((pm_cx - 34 * SS, pm_cy - 34 * SS, pm_cx + 34 * SS, pm_cy + 34 * SS), outline=pm_col, width=SS)
    # 三条极淡邮戳波浪横纹
    for k in (-1, 0, 1):
        wy = pm_cy + k * 11 * SS
        d.line((pm_cx - 88 * SS, wy, pm_cx - 48 * SS, wy), fill=hex_rgba("#C8B9A6", 82), width=SS + 1)

    out = apply_3d_bevel_highlights(out, c_box, c_rad, top_highlight_alpha=210, bottom_shade_alpha=38, bevel_width=3 * SS)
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

    # 亮色奶白/暖银雕塑底座 (#F5F1E9 → #EAE3D7)
    deck_grad = make_linear_gradient_rgba(
        w, h, hex_rgba("#F6F2EA", 255), hex_rgba("#E9E2D6", 255), angle_deg=150.0
    )
    deck_grad = add_subtle_paper_grain(deck_grad, strength=1.8, seed=501)
    deck_mask = rounded_rect_mask(w, h, c_box, c_rad)
    deck_layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    deck_layer.paste(deck_grad, (0, 0), deck_mask)
    ch = Image.alpha_composite(ch, deck_layer)
    ch = apply_3d_bevel_highlights(ch, c_box, c_rad, top_highlight_alpha=225, bottom_shade_alpha=48, bevel_width=3 * SS)

    d = ImageDraw.Draw(ch)

    # 左侧圆形黑胶唱盘沉降井（精确对齐 center=(0.245, 0.49), diameter=0.775*H）
    pcx = int(w * 0.245)
    pcy = int(h * 0.490)
    pr = int(h * 0.775 * 0.5 + 8 * SS)
    # 沉降井柔影
    d.ellipse((pcx - pr, pcy - pr, pcx + pr, pcy + pr), fill=hex_rgba("#DFD8CC", 255), outline=hex_rgba("#CFC7B9", 210), width=2 * SS)
    d.ellipse((pcx - pr + 3 * SS, pcy - pr + 3 * SS, pcx + pr - 3 * SS, pcy + pr - 3 * SS), fill=hex_rgba("#D6CEC0", 255))
    # 右下井缘高光
    well_hi = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(well_hi).ellipse((pcx - pr, pcy - pr, pcx + pr, pcy + pr), outline=(255, 255, 255, 195), width=2 * SS)
    wh_grad = make_linear_gradient_rgba(w, h, (255, 255, 255, 0), (255, 255, 255, 255), angle_deg=135.0)
    well_hi.putalpha(ImageChops.multiply(well_hi.split()[3], wh_grad.split()[3]))
    ch = Image.alpha_composite(ch, well_hi)

    # 中右上精致唱臂枢轴凹槽（对标 mdvinyl_02/03/07 跑道圆角凹环）
    d = ImageDraw.Draw(ch)
    ax, ay = int(w * 0.425), int(h * 0.255)
    d.rounded_rectangle(
        (ax - 24 * SS, ay - 26 * SS, ax + 24 * SS, ay + 44 * SS),
        radius=24 * SS,
        fill=hex_rgba("#EAE3D7", 255),
        outline=hex_rgba("#CFC7B9", 190),
        width=2 * SS,
    )
    d.ellipse((ax - 14 * SS, ay - 14 * SS, ax + 14 * SS, ay + 14 * SS), fill=hex_rgba("#D5CEC2", 255), outline=(255, 255, 255, 160), width=SS)

    # 右上极简时间读数窗（亮色微凹拉丝金属面板，取代旧版纯黑 OLED 块，与明信片浑然一体）
    ox0, oy0, ox1, oy1 = int(w * 0.495), int(h * 0.145), int(w * 0.938), int(h * 0.495)
    d.rounded_rectangle((ox0, oy0, ox1, oy1), radius=14 * SS, fill=hex_rgba("#EFEAE0", 255), outline=hex_rgba("#D5CDC0", 195), width=2 * SS)
    d.rounded_rectangle((ox0 + 2 * SS, oy0 + 2 * SS, ox1 - 2 * SS, oy1 - 2 * SS), radius=12 * SS, outline=(255, 255, 255, 145), width=SS)

    # 右下 TP-7 三颗物理按键齐平凹槽
    kx0, ky0, kx1, ky1 = int(w * 0.492), int(h * 0.575), int(w * 0.940), int(h * 0.878)
    d.rounded_rectangle((kx0, ky0, kx1, ky1), radius=16 * SS, fill=hex_rgba("#DCD5C8", 255), outline=hex_rgba("#CCC3B4", 180), width=2 * SS)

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
                # 外圈拉丝铝唱盘边缘
                edge_a = clamp255(255.0 * max(0.0, min(1.0, (outer_r + 1.0 - r) / 2.0)))
                ang = math.atan2(dy, dx)
                rim_hi = 0.5 + 0.5 * math.cos(ang + 0.78)
                v = 198 + 44 * rim_hi
                px[x, y] = (clamp255(v), clamp255(v - 1), clamp255(v - 3), edge_a)
            elif r > label_r:
                # 黑胶唱片沟槽区：深缎面黑胶 + 多频同心微纹 + 经典对角双扇面高光
                ang = math.atan2(dy, dx)
                # 双对称扇面反光（左上与右下高光扇）
                aniso = math.pow(abs(math.cos(ang * 2.0 - 0.88)), 5.0)
                secondary = math.pow(abs(math.cos(ang * 2.0 + 0.65)), 10.0) * 0.35
                # 高频同心微纹
                groove = 0.5 + 0.5 * math.sin(r * 0.92) * 0.6 + 0.25 * math.sin(r * 0.28 + 1.1)
                # 音轨间隔静音带
                track_band = 1.0
                rn = (r - label_r) / max(vinyl_r - label_r, 1.0)
                if 0.34 < rn < 0.365 or 0.69 < rn < 0.71:
                    track_band = 0.45
                spec = (aniso * 58.0 + secondary * 28.0) * (0.55 + 0.45 * groove) * track_band
                # 唱片外缘轻微倒角提亮
                rim_boost = 20.0 * max(0.0, 1.0 - (vinyl_r - r) / (5.0 * SS))
                base_v = 24.0 + groove * 8.0 + spec + rim_boost
                px[x, y] = (clamp255(base_v), clamp255(base_v + 0.5), clamp255(base_v + 2.5), 255)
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

    # 先绘制唱臂柔和落影
    arm_sh = Image.new("RGBA", (aw, ah), (0, 0, 0, 0))
    dsh = ImageDraw.Draw(arm_sh)
    sdx, sdy = 6 * SS, 10 * SS
    dsh.rounded_rectangle((pvx - 22 * SS + sdx, pvy - 24 * SS + sdy, pvx + 22 * SS + sdx, pvy + 22 * SS + sdy), radius=8 * SS, fill=(52, 46, 40, 56))
    dsh.line((pvx + sdx, pvy + 14 * SS + sdy, head_x + sdx, head_y + sdy), fill=(52, 46, 40, 52), width=11 * SS)
    dsh.rounded_rectangle((head_x - 14 * SS + sdx, head_y - 12 * SS + sdy, head_x + 12 * SS + sdx, head_y + 34 * SS + sdy), radius=6 * SS, fill=(52, 46, 40, 60))
    arm_sh = arm_sh.filter(ImageFilter.GaussianBlur(6 * SS))
    arm_canvas = Image.alpha_composite(arm_canvas, arm_sh)

    da = ImageDraw.Draw(arm_canvas)
    # 1. 拉丝铝细直管（带左亮右暗 3D 圆柱高光）
    da.line((pvx, pvy + 10 * SS, head_x, head_y), fill=(176, 180, 186, 255), width=11 * SS)
    da.line((pvx - 1 * SS, pvy + 10 * SS, head_x - 1 * SS, head_y), fill=(232, 236, 242, 255), width=5 * SS)
    da.line((pvx - 2 * SS, pvy + 10 * SS, head_x - 2 * SS, head_y), fill=(255, 255, 255, 235), width=2 * SS)

    # 2. 顶部深炭阳极氧化铝枢轴与配重块（对标 mdvinyl_02/07 黑色机械枢轴）
    da.rounded_rectangle((pvx - 24 * SS, pvy - 20 * SS, pvx + 22 * SS, pvy + 18 * SS), radius=7 * SS, fill=(36, 38, 42, 255))
    da.rounded_rectangle((pvx - 22 * SS, pvy - 18 * SS, pvx + 20 * SS, pvy - 8 * SS), radius=4 * SS, fill=(68, 72, 78, 220))
    # 枢轴圆柱顶帽
    da.rounded_rectangle((pvx - 13 * SS, pvy - 28 * SS, pvx + 13 * SS, pvy - 16 * SS), radius=5 * SS, fill=(50, 53, 58, 255))
    # 枢轴连接套筒
    da.rounded_rectangle((pvx - 8 * SS, pvy + 14 * SS, pvx + 8 * SS, pvy + 32 * SS), radius=3 * SS, fill=(42, 44, 48, 255))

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
    # 唱头顶部高光棱线
    da.line((head_x - 8 * SS, head_y - 1 * SS, head_x + 10 * SS, head_y + 6 * SS), fill=(92, 96, 104, 210), width=2 * SS)
    # 唱头手指拨柄（右侧细小金属拨杆）
    da.line((head_x + 6 * SS, head_y + 18 * SS, head_x + 20 * SS, head_y + 24 * SS), fill=(52, 54, 60, 255), width=4 * SS)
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

            c_top = "#E4DFD6" if is_down else "#F7F4EE"
            c_bot = "#D9D3C8" if is_down else "#EAE4DA"
            kgrad = make_linear_gradient_rgba(ksw, ksh, hex_rgba(c_top, 255), hex_rgba(c_bot, 255), angle_deg=150.0)
            kgrad = add_subtle_paper_grain(kgrad, strength=1.6, seed=510 + (1 if is_down else 0))
            kmask = rounded_rect_mask(ksw, ksh, kbox, krad)
            klayer = Image.new("RGBA", (ksw, ksh), (0, 0, 0, 0))
            klayer.paste(kgrad, (0, 0), kmask)
            img = Image.alpha_composite(img, klayer)
            img = apply_3d_bevel_highlights(
                img, kbox, krad,
                top_highlight_alpha=120 if is_down else 235,
                bottom_shade_alpha=56 if is_down else 42,
                bevel_width=2 * SS,
            )

            dk = ImageDraw.Draw(img)
            mcx = (kbox[0] + kbox[2]) // 2
            mcy = (kbox[1] + kbox[3]) // 2

            if key_name == "rec":
                # TP-7 标志性朱红圆点录制键
                rr = 16 * SS
                dk.ellipse((mcx - rr, mcy - rr, mcx + rr, mcy + rr), fill=hex_rgba("#DF442E", 255))
                dk.ellipse((mcx - rr + 3 * SS, mcy - rr + 2 * SS, mcx + rr - 7 * SS, mcy + rr - 8 * SS), fill=(255, 148, 128, 110))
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
        mask = rounded_rect_mask(cs, cs, box, rad)
        layer = Image.new("RGBA", (cs, cs), (0, 0, 0, 0))
        layer.paste(grad, (0, 0), mask)
        img = Image.alpha_composite(img, layer)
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
                contact_dy=3 * SS, contact_blur=5 * SS, contact_alpha=44,
                cast_dx=2 * SS, cast_dy=8 * SS, cast_blur=10 * SS, cast_alpha=30,
                shadow_rgb=(82, 70, 56),
            )
        c_top = "#EAE3D8" if is_down else "#FFFEFB"
        c_bot = "#E0D8CA" if is_down else "#F3EEE5"
        grad = make_linear_gradient_rgba(psw, psh, hex_rgba(c_top, 255), hex_rgba(c_bot, 255), angle_deg=150.0)
        mask = rounded_rect_mask(psw, psh, box, rad)
        layer = Image.new("RGBA", (psw, psh), (0, 0, 0, 0))
        layer.paste(grad, (0, 0), mask)
        img = Image.alpha_composite(img, layer)
        img = apply_3d_bevel_highlights(img, box, rad, top_highlight_alpha=125 if is_down else 235, bottom_shade_alpha=42, bevel_width=2 * SS)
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

    return results


# =============================================================================
# 9. 可视化校验拼图生成 (/tmp/pbr_assets_preview.png)
# =============================================================================

def generate_preview_sheet(assets: dict[str, Image.Image]) -> None:
    """将核心 4 大模块烘焙资产合成为高清校验拼图，便于肉眼审查配色、阴影与清晰度。"""
    w, h = 1600, 1120
    desk = assets["pbr_studio_desk_bg.webp"].resize((w, h), Image.Resampling.LANCZOS).convert("RGBA")

    def paste_fit(src: Image.Image, x: int, y: int, target_w: int, target_h: int) -> None:
        resized = src.convert("RGBA").resize((target_w, target_h), Image.Resampling.LANCZOS)
        desk.alpha_composite(resized, (x, y))

    # 左上：Fomz 拍立得厚白卡
    paste_fit(assets["pbr_carrier_polaroid_base.webp"], 40, 40, 340, 423)
    paste_fit(assets["pbr_carrier_polaroid_overlay.webp"], 40, 40, 340, 423)

    # 中上：光学亚克力磁吸块 + 釉面陶瓷
    paste_fit(assets["pbr_carrier_acrylic_base.webp"], 410, 40, 340, 423)
    paste_fit(assets["pbr_carrier_acrylic_overlay.webp"], 410, 40, 340, 423)
    paste_fit(assets["pbr_carrier_ceramic_base.webp"], 780, 40, 340, 423)
    paste_fit(assets["pbr_carrier_ceramic_overlay.webp"], 780, 40, 340, 423)

    # 右侧：Popsa 4×4 精装相册（硬壳 + 书页 + PP 护膜 + 镀铬环）
    bx, by, bw, bh = 1150, 40, 410, 638
    paste_fit(assets["pbr_album_hardcover_base.webp"], bx, by, bw, bh)
    px = bx + int(bw * 0.058)
    py = by + int(bh * 0.036)
    pw = int(bw * (0.902 - 0.058))
    ph = int(bh * (0.936 - 0.036))
    paste_fit(assets["pbr_album_page_sheet.webp"], px, py, pw, ph)
    paste_fit(assets["pbr_album_pp_sheen_overlay.webp"], px, py, pw, ph)
    rw = int(pw * (240 / 840))
    paste_fit(assets["pbr_album_chrome_rings.webp"], px - int(rw * 0.30), py, rw, ph)

    # 左下：明信片棉纸背面
    paste_fit(assets["pbr_postcard_linen_back.webp"], 40, 495, 410, 600)

    # 中下：MD Vinyl 留声机 + 黑胶唱盘 + 独立 3D 唱臂 + TP-7 物理按键
    mx, my, mw, mh = 490, 520, 620, 284
    paste_fit(assets["pbr_tp7_chassis.webp"], mx, my, mw, mh)
    pd = int(mh * 0.775)
    paste_fit(assets["pbr_tp7_platter.webp"], mx + int(mw * 0.245) - pd // 2, my + int(mh * 0.49) - pd // 2, pd, pd)
    # 独立唱臂摆落示意
    arm_w, arm_h = int(mw * 0.145), int(mh * 0.72)
    paste_fit(assets["pbr_mdvinyl_tonearm.webp"], mx + int(mw * 0.425) - arm_w // 2, my + int(mh * 0.255) - int(arm_h * 0.18), arm_w, arm_h)
    # 三颗 TP-7 铝键
    kx0 = mx + int(mw * 0.495)
    ky0 = my + int(mh * 0.595)
    kw = int(mw * 0.138)
    kh = int(mh * 0.265)
    paste_fit(assets["pbr_tp7_key_rec_up.webp"], kx0, ky0, kw, kh)
    paste_fit(assets["pbr_tp7_key_play_up.webp"], kx0 + kw + 6, ky0, kw, kh)
    paste_fit(assets["pbr_tp7_key_stop_up.webp"], kx0 + (kw + 6) * 2, ky0, kw, kh)

    # 底部按钮与色票展示
    paste_fit(assets["pbr_btn_circle_up.webp"], 500, 845, 76, 76)
    paste_fit(assets["pbr_btn_circle_down.webp"], 590, 845, 76, 76)
    paste_fit(assets["pbr_btn_pill_up.webp"], 685, 853, 150, 60)
    paste_fit(assets["pbr_btn_pill_down.webp"], 850, 853, 150, 60)
    paste_fit(assets["pbr_swatch_polaroid.webp"], 500, 955, 74, 74)
    paste_fit(assets["pbr_swatch_acrylic.webp"], 590, 955, 74, 74)
    paste_fit(assets["pbr_swatch_ceramic.webp"], 680, 955, 74, 74)
    # Popsa 选片台抽屉缩略
    paste_fit(assets["pbr_lightbox_tray.webp"], 1165, 715, 380, 365)

    desk.convert("RGB").save(PREVIEW_PATH, format="PNG")


def main() -> None:
    t0 = time.perf_counter()
    all_assets: List[Tuple[str, Image.Image]] = []

    print("[PBR Baker] 正在以 2× 超采样烘焙明快奶白 3D PBR 资产...")
    all_assets.append(bake_studio_desk_bg())
    all_assets.extend(bake_carrier_polaroid())
    all_assets.extend(bake_carrier_acrylic())
    all_assets.extend(bake_carrier_ceramic())
    all_assets.extend(bake_album_assets())
    all_assets.append(bake_lightbox_tray())
    all_assets.append(bake_postcard_linen_back())
    all_assets.extend(bake_mdvinyl_and_tp7_assets())
    all_assets.extend(bake_common_buttons_and_swatches())

    total_bytes = 0
    asset_map: dict[str, Image.Image] = {}
    for name, img in all_assets:
        path, size = save_webp(img, name, quality=92)
        total_bytes += size
        asset_map[name] = img
        print(f"  ✓ {name:34s} {img.size[0]:4d}x{img.size[1]:<4d}  {size / 1024:6.1f} KB")

    generate_preview_sheet(asset_map)
    elapsed = time.perf_counter() - t0
    print(f"[PBR Baker] 全部 {len(all_assets)} 份资产烘焙完成！总大小: {total_bytes / 1024:.1f} KB ({total_bytes / (1024 * 1024):.2f} MB)，耗时 {elapsed:.2f}s")
    print(f"[PBR Baker] 视觉校验拼图已输出至: {PREVIEW_PATH}")


if __name__ == "__main__":
    main()
