#!/usr/bin/env python3
"""
「像诉」(life-camera) Dither（有序抖动 / 半调点阵）风格光学镜头 Android 启动器图标生成器。

视觉体系：
- 呼应「像诉」全新「活泼亮色奶白 · 韩国流行风尚（Seongsu / Hannam Chic）」色板（XiangsuChicPalette）：
  * 背景：暖奶白石膏质感 (#FAF7F2 / #FFFDF9) + 细腻有序抖动纸感微点阵 (#EAE3D7)
  * 前景：深暖炭灰 (#1F1D1B / #2A2724 / #6E6862) 精密 Bayer 抖动与半调点阵构建光学镜头：
    - 外圈精工景深环（含柔珊瑚橘 #FF7E6B 精工对焦标点）
    - 透气奶白留白环（杜绝沉闷黑坨，48dp 小尺寸下依然轮廓分明）
    - 6 叶片机械光圈（4×4 Ordered Bayer Dither 方向光影 + 叶片接缝留白）
    - 通透镜片玻璃与中心瞳孔（晴空克莱因蓝 #4A8CFF 镀膜抖动反光 + 奶油黄 #FFE066 / 纯奶白 #FFFDF9 曲率双高光）
  * 单色层（Android 13+ Material You）：纯黑 (#000000) 高锐度点阵镜头与高光镂空

规范：
- Android Adaptive Icon：108dp 全画布，72dp 视口，66dp 安全区（r <= 33dp）。
  镜头主体严格控制在 r <= 30.2dp（直径 ~60.4dp），确保圆形/方圆/圆角矩形/水滴等任意裁切绝不切边。
- 输出 5 套标准密度：mdpi / hdpi / xhdpi / xxhdpi / xxxhdpi。
"""

from __future__ import annotations

import math
import os
from pathlib import Path
from typing import Tuple

from PIL import Image, ImageDraw, ImageFilter

# ---------------------------------------------------------------------------
# 「像诉」韩国 Chic 亮暖奶油色板（与 Theme.kt XiangsuChicPalette 严格对齐）
# ---------------------------------------------------------------------------
WARM_CREAM_WALL = (0xFA, 0xF7, 0xF2)      # #FAF7F2 主背景暖奶白
PURE_CREAM = (0xFF, 0xFD, 0xF9)           # #FFFDF9 纯奶白高光
WARM_CREAM_EDGE = (0xF3, 0xEC, 0xE1)      # #F3ECE1 柔和边缘石膏暖灰
CREAM_HAIRLINE = (0xE8, 0xDF, 0xD1)       # #E8DFD1 纸感微点阵 / 极细边框
CREAM_DOT_SOFT = (0xE4, 0xDA, 0xCA)       # #E4DACA 背景微弱点阵

WARM_GRAPHITE = (0x1F, 0x1D, 0x1B)        # #1F1D1B 深暖炭灰主墨
WARM_GRAPHITE_MID = (0x2A, 0x27, 0x24)    # #2A2724 深暖炭灰次墨
WARM_GRAPHITE_BODY = (0x45, 0x40, 0x3B)   # #45403B 镜筒中灰
WARM_GRAPHITE_MUTED = (0x75, 0x6E, 0x67)  # #756E67 景深环浅暖灰

SKY_KLEIN_BLUE = (0x4A, 0x8C, 0xFF)       # #4A8CFF 晴空克莱因蓝镀膜
SKY_KLEIN_DEEP = (0x2D, 0x6F, 0xE6)       # #2D6FE6 深克莱因蓝
SOFT_CORAL = (0xFF, 0x7E, 0x6B)           # #FF7E6B 柔珊瑚橘景深标点
BUTTER_YELLOW = (0xFF, 0xE0, 0x66)        # #FFE066 奶油黄镀膜高光

# 4x4 Ordered Bayer Dither 矩阵 (归一化到 [0, 1))
BAYER_4X4 = [
    [0 / 16.0, 8 / 16.0, 2 / 16.0, 10 / 16.0],
    [12 / 16.0, 4 / 16.0, 14 / 16.0, 6 / 16.0],
    [3 / 16.0, 11 / 16.0, 1 / 16.0, 9 / 16.0],
    [15 / 16.0, 7 / 16.0, 13 / 16.0, 5 / 16.0],
]

# Android 密度表：(目录后缀, 108dp 自适应层像素, 48dp 传统图标像素)
DENSITIES = [
    ("mdpi", 108, 48),
    ("hdpi", 162, 72),
    ("xhdpi", 216, 96),
    ("xxhdpi", 324, 144),
    ("xxxhdpi", 432, 192),
]


def clamp(v: float, lo: float = 0.0, hi: float = 1.0) -> float:
    return max(lo, min(hi, v))


def lerp_rgb(c1: Tuple[int, int, int], c2: Tuple[int, int, int], t: float) -> Tuple[int, int, int]:
    t = clamp(t)
    return (
        int(round(c1[0] + (c2[0] - c1[0]) * t)),
        int(round(c1[1] + (c2[1] - c1[1]) * t)),
        int(round(c1[2] + (c2[2] - c1[2]) * t)),
    )


def bayer_threshold(ix: int, iy: int) -> float:
    return BAYER_4X4[iy & 3][ix & 3]


def smoothstep(edge0: float, edge1: float, x: float) -> float:
    t = clamp((x - edge0) / (edge1 - edge0))
    return t * t * (3.0 - 2.0 * t)


def render_background(size: int) -> Image.Image:
    """
    渲染自适应背景层（108dp）：
    暖奶白石膏基底 (#FAF7F2 / #FFFDF9) + 边缘克制纸感有序微点阵。
    采用连续 smoothstep 柔光过渡，彻底避免色阶断层。
    """
    img = Image.new("RGBA", (size, size), (*WARM_CREAM_WALL, 255))
    px = img.load()

    # 1. 细腻暖奶白径向石膏光泽（左上柔光，右下极微暖灰，全程平滑过渡）
    for y in range(size):
        ydp = (y + 0.5) / size * 108.0
        for x in range(size):
            xdp = (x + 0.5) / size * 108.0
            d_light = math.hypot(xdp - 36.0, ydp - 34.0) / 108.0
            t1 = smoothstep(0.0, 0.58, d_light)
            t2 = smoothstep(0.45, 1.05, d_light)
            mid = lerp_rgb(PURE_CREAM, WARM_CREAM_WALL, t1)
            col = lerp_rgb(mid, WARM_CREAM_EDGE, t2 * 0.85)
            px[x, y] = (*col, 255)

    # 2. 极细腻有序微点阵（仅在镜头外围柔和浮现，保持中心透气干净）
    # 网格步长 2.25dp（108dp / 48 格），用 2x 超采样绘制微圆点保证清晰无锯齿
    ss = 2
    overlay = Image.new("RGBA", (size * ss, size * ss), (0, 0, 0, 0))
    draw = ImageDraw.Draw(overlay)
    step_dp = 2.25
    n_cells = int(round(108.0 / step_dp))
    scale = (size * ss) / 108.0

    for iy in range(n_cells):
        cy_dp = (iy + 0.5) * step_dp
        for ix in range(n_cells):
            cx_dp = (ix + 0.5) * step_dp
            dist = math.hypot(cx_dp - 54.0, cy_dp - 54.0)
            # 中心 30dp 内留净白；30dp~62dp 呈现极克制的纸感点阵渐变
            if dist < 30.0:
                continue
            density = smoothstep(30.0, 62.0, dist) * 0.44
            # 右下角点阵略微明显一点，呼应左上受光
            light_bias = ((cx_dp - 54.0) * 0.7 + (cy_dp - 54.0) * 0.7) / 96.0
            density = clamp(density + light_bias * 0.12)
            if density > bayer_threshold(ix, iy):
                r_px = 0.40 * scale
                cx_px = cx_dp * scale
                cy_px = cy_dp * scale
                alpha = int(round(clamp(0.42 + density * 0.65) * 180))
                draw.ellipse(
                    (cx_px - r_px, cy_px - r_px, cx_px + r_px, cy_px + r_px),
                    fill=(*CREAM_DOT_SOFT, alpha),
                )

    overlay = overlay.resize((size, size), Image.Resampling.LANCZOS)
    return Image.alpha_composite(img, overlay)


def is_blade_seam(dx: float, dy: float, r: float) -> bool:
    """
    判定 (dx, dy) 是否落在 6 叶片机械光圈的优雅切线接缝上。
    每片光圈叶片从内瞳孔切线向外弧形展开，留出极精致的透气缝隙。
    """
    if r < 11.4 or r > 22.0:
        return False
    # 6 片光圈：将点旋转到 6 个叶片的切线坐标系检查距离
    n_blades = 6
    # 切线从半径 r_inner=10.6 处出发，略带机械旋角
    r_tangent = 10.2
    seam_half_width = 0.72
    for k in range(n_blades):
        theta = k * (2.0 * math.pi / n_blades) - math.pi / 6.0
        # 叶片接缝射线起点在 (r_tangent * cos(theta), r_tangent * sin(theta))
        # 方向沿切线偏外（切向 + 略微径向展开）
        sx = r_tangent * math.cos(theta)
        sy = r_tangent * math.sin(theta)
        tx = -math.sin(theta) * 0.86 + math.cos(theta) * 0.51
        ty = math.cos(theta) * 0.86 + math.sin(theta) * 0.51
        vx = dx - sx
        vy = dy - sy
        proj = vx * tx + vy * ty
        if proj > -0.2:
            perp = abs(vx * (-ty) + vy * tx)
            if perp < seam_half_width:
                return True
    return False


def blade_index(dx: float, dy: float) -> int:
    """返回点所处的 6 叶片扇区索引，用于微调每片光圈叶片的受光灰度。"""
    angle = math.atan2(dy, dx) + math.pi / 6.0
    # 随半径略微旋扭，贴合切线叶片走势
    r = math.hypot(dx, dy)
    twist = (r - 11.5) * 0.045
    norm = (angle - twist) % (2.0 * math.pi)
    return int(norm / (2.0 * math.pi / 6.0)) % 6


def render_lens_layer(size: int, monochrome: bool = False) -> Image.Image:
    """
    渲染自适应前景层（color）或单色主题层（monochrome），画布 108dp：
    严格控制在 r <= 30.2dp（66dp 安全区半径 33dp 内留足 2.8dp 呼吸余量）。
    """
    # 使用 4x 超采样渲染锐利微点与精工圆环，再高质量下采样，确保点阵边缘锐利绝不发糊
    ss = 4
    canvas_size = size * ss
    img = Image.new("RGBA", (canvas_size, canvas_size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    scale = canvas_size / 108.0

    def dp(v: float) -> float:
        return v * scale

    def draw_circle(cx: float, cy: float, r: float, fill: Tuple[int, int, int, int]) -> None:
        draw.ellipse((dp(cx - r), dp(cy - r), dp(cx + r), dp(cy + r)), fill=fill)

    def draw_ring(cx: float, cy: float, r_mid: float, width: float, color: Tuple[int, int, int, int]) -> None:
        w_px = max(1, int(round(dp(width))))
        # Pillow ellipse stroke draws inward from bbox, so expand by width/2
        r_out = r_mid + width * 0.5
        draw.ellipse(
            (dp(cx - r_out), dp(cy - r_out), dp(cx + r_out), dp(cy + r_out)),
            outline=color,
            width=w_px,
        )

    cx, cy = 54.0, 54.0

    # -----------------------------------------------------------------------
    # 1. 最外圈精工镜筒轮廓环 (r = 29.0 .. 30.6 dp，严格在安全区 r=33dp 内)
    # -----------------------------------------------------------------------
    outer_col = (0, 0, 0, 255) if monochrome else (*WARM_GRAPHITE, 255)
    draw_ring(cx, cy, r_mid=29.75, width=1.60, color=outer_col)

    # -----------------------------------------------------------------------
    # 2. 外圈景深环 — 半调微点阵（Halftone Dot Matrix）+ 有序抖动受光
    #    r = 25.4 .. 28.4 dp，双圈交错半调圆点，左上轻盈、右下饱满
    # -----------------------------------------------------------------------
    # 柔珊瑚橘景深标点位于右上 1:30 方向 (-45 deg)
    coral_angle = -math.pi / 4.0
    coral_r = 26.85
    coral_x = cx + coral_r * math.cos(coral_angle)
    coral_y = cy + coral_r * math.sin(coral_angle)

    for ring_idx, ring_r in enumerate((25.85, 27.75)):
        n_dots = 36 if ring_idx == 0 else 44
        angle_offset = (math.pi / n_dots) if ring_idx == 1 else 0.0
        for i in range(n_dots):
            ang = i * (2.0 * math.pi / n_dots) + angle_offset
            px_dp = cx + ring_r * math.cos(ang)
            py_dp = cy + ring_r * math.sin(ang)

            # 为珊瑚橘景深标点留出干净呼吸区
            if math.hypot(px_dp - coral_x, py_dp - coral_y) < 3.2:
                continue

            # 左上角 (-135 deg) 受光，点径更轻巧；右下角 (+45 deg) 背光，点径更饱满
            light = math.cos(ang - math.pi / 4.0)  # -1 (左上亮) .. +1 (右下暗)
            t_shade = (light + 1.0) * 0.5  # 0 .. 1

            # 内圈采用有序隔点节奏（在受光面稀疏、背光面致密），外圈全程连贯高辨识
            if ring_idx == 0 and t_shade < 0.35 and (i % 2 == 0):
                continue

            base_r = 0.38 if ring_idx == 0 else 0.48
            dot_r = base_r + 0.34 * t_shade
            if monochrome:
                col = (0, 0, 0, 255)
            else:
                rgb = lerp_rgb(WARM_GRAPHITE_MUTED, WARM_GRAPHITE, clamp(0.30 + 0.70 * t_shade))
                col = (*rgb, 255)
            draw_circle(px_dp, py_dp, dot_r, col)

    # 韩国 Chic 柔珊瑚橘景深标点（单色模式下以精工饱满圆点呈现）
    if monochrome:
        draw_circle(coral_x, coral_y, 1.60, (0, 0, 0, 255))
    else:
        draw_circle(coral_x, coral_y, 1.72, (*SOFT_CORAL, 255))

    # -----------------------------------------------------------------------
    # 3. 透气留白环 (r = 22.8 .. 24.8 dp) — 刻意留透奶白背景，绝不形成沉闷黑坨
    #    仅在 12 / 3 / 6 / 9 点方向点缀极微细精密光学对准刻度
    # -----------------------------------------------------------------------
    for deg in (0, 90, 180, 270):
        rad = math.radians(deg)
        tx = cx + 23.85 * math.cos(rad)
        ty = cy + 23.85 * math.sin(rad)
        tick_col = (0, 0, 0, 255) if monochrome else (*WARM_GRAPHITE_MUTED, 215)
        draw_circle(tx, ty, 0.48, tick_col)

    # -----------------------------------------------------------------------
    # 4. 内镜筒框线 (r = 22.15 dp)
    # -----------------------------------------------------------------------
    inner_ring_col = (0, 0, 0, 255) if monochrome else (*WARM_GRAPHITE, 255)
    draw_ring(cx, cy, r_mid=22.15, width=1.25, color=inner_ring_col)

    # -----------------------------------------------------------------------
    # 5. 核心区域：6 叶片机械光圈 + 光学镜片玻璃 + 中心瞳孔
    #    采用严谨的 1.35dp 逻辑点阵栅格 + 4×4 Ordered Bayer Dither！
    #    在 48dp 桌面图标上，每颗点约 0.9dp，清晰锐利、质感高级。
    # -----------------------------------------------------------------------
    cell_dp = 1.35
    half_cells = int(math.ceil(22.0 / cell_dp)) + 1

    # 6 片光圈叶片的受光基准密度（拉开层次感，模拟左上柔光打在多面金属光圈叶片上）
    blade_tones = [0.74, 0.56, 0.44, 0.60, 0.78, 0.86]

    for iy in range(-half_cells, half_cells + 1):
        dy = iy * cell_dp
        for ix in range(-half_cells, half_cells + 1):
            dx = ix * cell_dp
            r = math.hypot(dx, dy)
            if r > 21.15:
                continue

            gx = ix + 100
            gy = iy + 100
            thresh = bayer_threshold(gx, gy)

            # ---- A. 多叶片机械光圈区 (r = 11.6 .. 21.15 dp) ----
            if r >= 11.6:
                if is_blade_seam(dx, dy, r):
                    # 叶片接缝留白，展现精工机械结构
                    continue

                b_idx = blade_index(dx, dy)
                base_tone = blade_tones[b_idx]
                # 左上亮、右下暗的柔和方向光梯度
                dir_shade = ((dx * 0.707 + dy * 0.707) / 21.0) * 0.16
                # 靠近光圈内沿略微加深轮廓
                radial_bias = 0.08 * (1.0 - clamp((r - 11.6) / 9.5))
                tone = clamp(base_tone + dir_shade + radial_bias, 0.25, 0.92)

                if tone > thresh:
                    # 半调微点半径随色调微妙变化，既有序抖动又具半调印刷高级感
                    dot_r = cell_dp * (0.35 + 0.13 * tone)
                    if monochrome:
                        col = (0, 0, 0, 255)
                    else:
                        rgb = lerp_rgb(WARM_GRAPHITE_BODY, WARM_GRAPHITE, clamp((tone - 0.35) / 0.55))
                        col = (*rgb, 255)
                    draw_circle(cx + dx, cy + dy, dot_r, col)
                continue

            # ---- B. 光学镜片玻璃区 (r < 11.6 dp) ----
            # 中心完整圆润瞳孔核 (r <= 4.7 dp) + 晴空克莱因蓝镀膜反光带 + 镜面曲率双高光

            # 1) 镜片曲率主高光（左上 10:30 镜面弧带）与副镀膜高光（右下 4:30 镜面弧带）
            d_main_glint = math.hypot(dx - (-5.2), dy - (-5.2))
            d_sub_glint = math.hypot(dx - 5.2, dy - 5.2)

            if d_main_glint < 2.35:
                # 单色模式此处镂空形成高光负空间；彩色模式稍后叠加奶油黄+纯奶白高光
                continue
            if d_sub_glint < 1.45:
                continue

            # 2) 中心通透瞳孔核 (r < 4.75 dp) — 保持完整圆润的光学核心
            if r < 4.75:
                pupil_tone = 0.94 - 0.12 * (r / 4.75)
                if pupil_tone > thresh * 0.80:
                    dot_r = cell_dp * 0.46
                    if monochrome:
                        col = (0, 0, 0, 255)
                    else:
                        blue_mix = clamp((r - 2.2) / 2.8) * 0.30
                        rgb = lerp_rgb(WARM_GRAPHITE, SKY_KLEIN_DEEP, blue_mix)
                        col = (*rgb, 255)
                    draw_circle(cx + dx, cy + dy, dot_r, col)
                continue

            # 3) 光学玻璃镀膜过渡带 (4.75 <= r < 11.6 dp)
            ang = math.atan2(dy, dx)
            coat_wave = max(
                0.0,
                math.cos(ang - (-3.0 * math.pi / 4.0)),
                0.78 * math.cos(ang - (math.pi / 4.0)),
            )
            glass_t = clamp((r - 4.75) / 6.85)

            if monochrome:
                mono_tone = 0.28 + 0.26 * (1.0 - glass_t) + 0.14 * coat_wave
                if mono_tone > thresh:
                    draw_circle(cx + dx, cy + dy, cell_dp * 0.38, (0, 0, 0, 255))
            else:
                if coat_wave > 0.24:
                    blue_tone = clamp(0.45 + 0.50 * coat_wave * (1.0 - 0.32 * glass_t))
                    if blue_tone > thresh:
                        dot_r = cell_dp * (0.37 + 0.12 * coat_wave)
                        rgb = lerp_rgb(SKY_KLEIN_DEEP, SKY_KLEIN_BLUE, coat_wave)
                        draw_circle(cx + dx, cy + dy, dot_r, (*rgb, 255))
                else:
                    dark_tone = clamp(0.44 * (1.0 - glass_t * 0.45))
                    if dark_tone > thresh:
                        dot_r = cell_dp * 0.37
                        rgb = lerp_rgb(WARM_GRAPHITE_MID, SKY_KLEIN_DEEP, 0.24)
                        draw_circle(cx + dx, cy + dy, dot_r, (*rgb, 255))

    # -----------------------------------------------------------------------
    # 6. 内光圈精工细环 (r = 11.45 dp) — 锁定瞳孔与机械叶片的清晰分界
    # -----------------------------------------------------------------------
    iris_ring_col = (0, 0, 0, 255) if monochrome else (*WARM_GRAPHITE, 245)
    draw_ring(cx, cy, r_mid=11.45, width=1.05, color=iris_ring_col)

    # -----------------------------------------------------------------------
    # 7. 镜片曲率双高光（彩色层：奶油黄镀膜晕 + 纯奶白锐利高光核）
    #    单色层通过上方已保留的镂空负空间体现高光，干净利落
    # -----------------------------------------------------------------------
    if not monochrome:
        draw_circle(cx - 5.2, cy - 5.2, 2.15, (*BUTTER_YELLOW, 255))
        draw_circle(cx - 5.45, cy - 5.45, 1.38, (*PURE_CREAM, 255))
        draw_circle(cx + 5.2, cy + 5.2, 1.15, (*BUTTER_YELLOW, 250))

    return img.resize((size, size), Image.Resampling.LANCZOS)


def crop_adaptive_viewport(composite_108: Image.Image, target_size: int) -> Image.Image:
    """将 108dp 合成图裁切出中央 72dp 视口并缩放到传统图标尺寸（48..192px）。"""
    s = composite_108.width
    margin = int(round(s * (18.0 / 108.0)))
    cropped = composite_108.crop((margin, margin, s - margin, s - margin))
    return cropped.resize((target_size, target_size), Image.Resampling.LANCZOS)


def apply_rounded_rect_mask(img: Image.Image, radius_ratio: float = 0.24) -> Image.Image:
    """生成带极细暖灰石膏边框的圆角方形传统图标。"""
    s = img.width
    ss = 4
    mask = Image.new("L", (s * ss, s * ss), 0)
    mdraw = ImageDraw.Draw(mask)
    r = int(round(s * ss * radius_ratio))
    mdraw.rounded_rectangle((0, 0, s * ss - 1, s * ss - 1), radius=r, fill=255)
    mask = mask.resize((s, s), Image.Resampling.LANCZOS)

    out = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    out.paste(img, (0, 0), mask)

    # 极细暖灰内边线，在白色桌面上也轮廓精致
    border_layer = Image.new("RGBA", (s * ss, s * ss), (0, 0, 0, 0))
    bdraw = ImageDraw.Draw(border_layer)
    stroke_w = max(2, int(round(s * ss * 0.015)))
    bdraw.rounded_rectangle(
        (stroke_w // 2, stroke_w // 2, s * ss - 1 - stroke_w // 2, s * ss - 1 - stroke_w // 2),
        radius=r,
        outline=(*CREAM_HAIRLINE, 210),
        width=stroke_w,
    )
    border_layer = border_layer.resize((s, s), Image.Resampling.LANCZOS)
    return Image.alpha_composite(out, border_layer)


def apply_circle_mask(img: Image.Image) -> Image.Image:
    """生成带极细暖灰石膏边框的圆形图标。"""
    s = img.width
    ss = 4
    mask = Image.new("L", (s * ss, s * ss), 0)
    mdraw = ImageDraw.Draw(mask)
    mdraw.ellipse((0, 0, s * ss - 1, s * ss - 1), fill=255)
    mask = mask.resize((s, s), Image.Resampling.LANCZOS)

    out = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    out.paste(img, (0, 0), mask)

    border_layer = Image.new("RGBA", (s * ss, s * ss), (0, 0, 0, 0))
    bdraw = ImageDraw.Draw(border_layer)
    stroke_w = max(2, int(round(s * ss * 0.015)))
    bdraw.ellipse(
        (stroke_w // 2, stroke_w // 2, s * ss - 1 - stroke_w // 2, s * ss - 1 - stroke_w // 2),
        outline=(*CREAM_HAIRLINE, 210),
        width=stroke_w,
    )
    border_layer = border_layer.resize((s, s), Image.Resampling.LANCZOS)
    return Image.alpha_composite(out, border_layer)


def apply_squircle_mask(img: Image.Image) -> Image.Image:
    """用于预览图中的 Android Squircle（超椭圆）裁切模拟。"""
    s = img.width
    mask = Image.new("L", (s, s), 0)
    mpx = mask.load()
    half = (s - 1) / 2.0
    n = 4.2  # 标准 Android Squircle 指数
    for y in range(s):
        ny = abs((y - half) / half)
        for x in range(s):
            nx = abs((x - half) / half)
            d = (nx ** n + ny ** n) ** (1.0 / n)
            if d <= 0.985:
                mpx[x, y] = 255
            elif d < 1.0:
                mpx[x, y] = int(round((1.0 - d) / 0.015 * 255))
    out = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    out.paste(img, (0, 0), mask)
    return out


def tint_monochrome(mono_108: Image.Image, bg_rgb: Tuple[int, int, int], fg_rgb: Tuple[int, int, int], target_size: int) -> Image.Image:
    """模拟 Android 13+ Material You 动态取色单色图标效果。"""
    s = mono_108.width
    bg = Image.new("RGBA", (s, s), (*bg_rgb, 255))
    tinted = Image.new("RGBA", (s, s), (*fg_rgb, 255))
    alpha = mono_108.split()[3]
    tinted.putalpha(alpha)
    comp = Image.alpha_composite(bg, tinted)
    return apply_circle_mask(crop_adaptive_viewport(comp, target_size))


def generate_preview_sheet(
    bg_432: Image.Image,
    fg_432: Image.Image,
    mono_432: Image.Image,
    output_path: Path,
) -> None:
    """生成高清晰视觉审校预览板（供人工与 PR 评审使用）。"""
    comp_432 = Image.alpha_composite(bg_432, fg_432)
    vp_220 = crop_adaptive_viewport(comp_432, 220)

    sheet = Image.new("RGBA", (1120, 760), (0xF2, 0xEE, 0xE7, 255))
    draw = ImageDraw.Draw(sheet)

    # 顶部标题区
    draw.rectangle((0, 0, 1120, 72), fill=(0x1F, 0x1D, 0x1B, 255))
    draw.text((32, 24), "XIANGSU (life-camera)  |  Dither Optical Lens Launcher Icon  |  Adaptive 108dp + Safe Zone 66dp + Material You", fill=(0xFA, 0xF7, 0xF2, 255))

    # 第一排：自适应三层分解 + 108dp 安全区网格 (4 张 216x216)
    row1_y = 104
    # 棋盘格辅助展示透明前景
    checker = Image.new("RGBA", (216, 216), (240, 240, 240, 255))
    cdraw = ImageDraw.Draw(checker)
    for cy_i in range(0, 216, 12):
        for cx_i in range(0, 216, 12):
            if ((cx_i // 12) + (cy_i // 12)) % 2 == 1:
                cdraw.rectangle((cx_i, cy_i, cx_i + 11, cy_i + 11), fill=(224, 224, 224, 255))

    bg_216 = bg_432.resize((216, 216), Image.Resampling.LANCZOS)
    fg_216 = Image.alpha_composite(checker, fg_432.resize((216, 216), Image.Resampling.LANCZOS))
    mono_216 = Image.alpha_composite(checker, mono_432.resize((216, 216), Image.Resampling.LANCZOS))

    # 合成图 + 72dp 视口框 + 66dp 安全区圆
    safe_216 = comp_432.resize((216, 216), Image.Resampling.LANCZOS)
    sdraw = ImageDraw.Draw(safe_216)
    # 72dp 视口 (36..180)
    sdraw.rectangle((36, 36, 180, 180), outline=(0x4A, 0x8C, 0xFF, 220), width=2)
    # 66dp 安全圆 (radius 66px at 216px canvas => 42..174)
    sdraw.ellipse((42, 42, 174, 174), outline=(0xFF, 0x7E, 0x6B, 230), width=2)

    cards_row1 = [
        ("Background (108dp)", bg_216),
        ("Foreground (108dp)", fg_216),
        ("Monochrome (API 33+)", mono_216),
        ("Composite + Safe Zone (66dp)", safe_216),
    ]
    for idx, (label, im) in enumerate(cards_row1):
        x = 36 + idx * 268
        sheet.paste(im, (x, row1_y))
        draw.rectangle((x, row1_y, x + 215, row1_y + 215), outline=(0xD6, 0xCE, 0xC2, 255), width=1)
        draw.text((x, row1_y + 224), label, fill=(0x3E, 0x3A, 0x36, 255))

    # 第二排：不同自适应裁切形态（Circle / Squircle / Rounded Square）+ Material You 单色预览
    row2_y = 382
    circle_160 = apply_circle_mask(crop_adaptive_viewport(comp_432, 160))
    squircle_160 = apply_squircle_mask(crop_adaptive_viewport(comp_432, 160))
    rounded_160 = apply_rounded_rect_mask(crop_adaptive_viewport(comp_432, 160), 0.24)
    my_blue = tint_monochrome(mono_432, (0xD6, 0xE6, 0xFF), (0x1B, 0x3E, 0x7A), 120)
    my_sage = tint_monochrome(mono_432, (0xD8, 0xEE, 0xE3), (0x1D, 0x4A, 0x38), 120)
    my_dark = tint_monochrome(mono_432, (0x2A, 0x28, 0x26), (0xF6, 0xE3, 0xC4), 120)

    shapes = [
        ("Circle Mask", circle_160, 48),
        ("Squircle Mask", squircle_160, 248),
        ("Rounded Square", rounded_160, 448),
    ]
    for label, im, x in shapes:
        sheet.paste(im, (x, row2_y), im)
        draw.text((x + 28, row2_y + 170), label, fill=(0x3E, 0x3A, 0x36, 255))

    # Material You 主题单色预览区
    draw.text((668, row2_y - 2), "Material You Themed Icons (Android 13+)", fill=(0x3E, 0x3A, 0x36, 255))
    sheet.paste(my_blue, (668, row2_y + 24), my_blue)
    sheet.paste(my_sage, (808, row2_y + 24), my_sage)
    sheet.paste(my_dark, (948, row2_y + 24), my_dark)
    draw.text((698, row2_y + 152), "Sky Blue", fill=(0x6E, 0x68, 0x62, 255))
    draw.text((846, row2_y + 152), "Mint", fill=(0x6E, 0x68, 0x62, 255))
    draw.text((974, row2_y + 152), "Dark Theme", fill=(0x6E, 0x68, 0x62, 255))

    # 第三排：真实 48dp / 72dp 桌面尺寸模拟（浅色壁纸 vs 深色壁纸对比）
    row3_y = 592
    # 浅色壁纸条
    draw.rounded_rectangle((36, row3_y, 540, row3_y + 132), radius=18, fill=(0xFF, 0xFD, 0xFA, 255), outline=(0xE3, 0xDA, 0xCB, 255), width=2)
    draw.text((56, row3_y + 14), "Light Wallpaper  (48px mdpi / 72px hdpi / 96px xhdpi)", fill=(0x6E, 0x68, 0x62, 255))
    # 深色壁纸条
    draw.rounded_rectangle((572, row3_y, 1084, row3_y + 132), radius=18, fill=(0x1C, 0x1B, 0x1A, 255), outline=(0x3A, 0x36, 0x33, 255), width=2)
    draw.text((592, row3_y + 14), "Dark Wallpaper   (48px mdpi / 72px hdpi / 96px xhdpi)", fill=(0xD6, 0xCE, 0xC2, 255))

    for box_x in (56, 592):
        ic48_sq = apply_rounded_rect_mask(crop_adaptive_viewport(comp_432, 48))
        ic48_rd = apply_circle_mask(crop_adaptive_viewport(comp_432, 48))
        ic72_sq = apply_rounded_rect_mask(crop_adaptive_viewport(comp_432, 72))
        ic96_rd = apply_circle_mask(crop_adaptive_viewport(comp_432, 96))
        sheet.paste(ic48_sq, (box_x + 12, row3_y + 58), ic48_sq)
        sheet.paste(ic48_rd, (box_x + 84, row3_y + 58), ic48_rd)
        sheet.paste(ic72_sq, (box_x + 164, row3_y + 44), ic72_sq)
        sheet.paste(ic96_rd, (box_x + 266, row3_y + 28), ic96_rd)

    output_path.parent.mkdir(parents=True, exist_ok=True)
    sheet.convert("RGB").save(output_path, "PNG", optimize=True)


def main() -> None:
    repo_root = Path(__file__).resolve().parent.parent
    res_dir = repo_root / "app" / "src" / "main" / "res"

    bg_432 = None
    fg_432 = None
    mono_432 = None

    for density, adaptive_px, legacy_px in DENSITIES:
        out_dir = res_dir / f"mipmap-{density}"
        out_dir.mkdir(parents=True, exist_ok=True)

        bg = render_background(adaptive_px)
        fg = render_lens_layer(adaptive_px, monochrome=False)
        mono = render_lens_layer(adaptive_px, monochrome=True)

        comp = Image.alpha_composite(bg, fg)
        vp = crop_adaptive_viewport(comp, legacy_px)
        ic_legacy = apply_rounded_rect_mask(vp, radius_ratio=0.24)
        ic_round = apply_circle_mask(vp)

        bg.save(out_dir / "ic_launcher_background.png", "PNG", optimize=True)
        fg.save(out_dir / "ic_launcher_foreground.png", "PNG", optimize=True)
        mono.save(out_dir / "ic_launcher_monochrome.png", "PNG", optimize=True)
        ic_legacy.save(out_dir / "ic_launcher.png", "PNG", optimize=True)
        ic_round.save(out_dir / "ic_launcher_round.png", "PNG", optimize=True)

        if density == "xxxhdpi":
            bg_432, fg_432, mono_432 = bg, fg, mono

        print(f"[OK] mipmap-{density}: adaptive={adaptive_px}px, legacy={legacy_px}px")

    preview_path = Path(os.environ.get("ICON_PREVIEW_PATH", "/tmp/dither_launcher_icon_preview.png"))
    assert bg_432 is not None and fg_432 is not None and mono_432 is not None
    generate_preview_sheet(bg_432, fg_432, mono_432, preview_path)
    print(f"[OK] Preview sheet written to {preview_path}")


if __name__ == "__main__":
    main()
