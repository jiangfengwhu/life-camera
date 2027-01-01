#!/usr/bin/env python3
"""将修改前（Before）与修改后（After）的 Compose 实渲截图拼接为带中文标头的高清并排对比图。"""

from __future__ import annotations

import argparse
from pathlib import Path
from typing import List, Tuple

from PIL import Image, ImageDraw, ImageFont

PAGE_LABELS = {
    "01_home_rack.png": "01 · 首页 3D 明信片架（有声微章 & 底部相机热区）",
    "02_detail_front.png": "02 · 明信片正面详情（声波微胶囊 & 顶栏一键分享）",
    "03_detail_back_readonly.png": "03 · 明信片背面只读态（轻点故事区零摩擦直写）",
    "04_detail_back_edit.png": "04 · 明信片背面编辑态（深炭墨完成胶囊 & 手写高亮）",
    "05_pico_album.png": "05 · Pico 嵌入式奶白暖调相册（柔化降噪 & 一键清空）",
    "06_share_card_preview.png": "06 · 3:4 双面明信片晒图成片预览（保存相册 & 分享好友）",
    "07_share_card_darkroom.png": "07 · 3:4 暗房黑胶晒图预览（暖金倒角 & EXIF 摄影志微标）",
    "08_share_card_no_story.png": "08 · 3:4 零文案徕卡画幅晒图预览（1120f 大画幅 & 落款）",
}

BG_COLOR = (244, 237, 226)        # 暖米纸底色
CARD_BG = (252, 248, 241)         # 面板暖白底
BORDER_COLOR = (214, 200, 182)    # 柔和暖砂描边
INK_PRIMARY = (34, 27, 21)        # 主炭墨字色
INK_MUTED = (104, 89, 74)         # 次要暖褐字色
BEFORE_BADGE_BG = (118, 106, 94)  # 修改前标签暖灰
AFTER_BADGE_BG = (182, 82, 54)    # 修改后标签暖陶土红
BADGE_FG = (255, 250, 244)


def load_chinese_font(size: int, bold: bool = False) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    repo_root = Path(__file__).resolve().parent.parent
    candidates = [
        str(repo_root / "app/src/main/res/font/lxgw_wenkai.ttf"),
        "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc" if bold else "/usr/share/fonts/opentype/noto/NotoSerifCJK-Regular.ttc",
        "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc",
        "/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc",
    ]
    for path in candidates:
        if Path(path).is_file():
            try:
                return ImageFont.truetype(path, size=size)
            except OSError:
                continue
    return ImageFont.load_default()


def resize_to_height(img: Image.Image, target_h: int) -> Image.Image:
    if img.height == target_h:
        return img
    ratio = target_h / float(img.height)
    new_w = max(1, int(round(img.width * ratio)))
    return img.resize((new_w, target_h), Image.Resampling.LANCZOS)


def draw_badge(
    draw: ImageDraw.ImageDraw,
    x: int,
    y: int,
    text: str,
    bg: Tuple[int, int, int],
    font: ImageFont.FreeTypeFont | ImageFont.ImageFont,
) -> int:
    bbox = draw.textbbox((0, 0), text, font=font)
    tw = bbox[2] - bbox[0]
    th = bbox[3] - bbox[1]
    pad_x, pad_y = 14, 7
    rect = (x, y, x + tw + pad_x * 2, y + th + pad_y * 2)
    draw.rounded_rectangle(rect, radius=14, fill=bg)
    draw.text((x + pad_x, y + pad_y - bbox[1]), text, fill=BADGE_FG, font=font)
    return rect[2] - rect[0]


def build_pair_image(
    before_img: Image.Image,
    after_img: Image.Image,
    title: str,
    round_label: str,
    target_height: int = 920,
) -> Image.Image:
    b_img = resize_to_height(before_img.convert("RGB"), target_height)
    a_img = resize_to_height(after_img.convert("RGB"), target_height)

    pad = 28
    gap = 28
    header_h = 98
    sub_header_h = 46

    total_w = pad * 2 + b_img.width + gap + a_img.width
    total_h = header_h + sub_header_h + target_height + pad

    canvas = Image.new("RGB", (total_w, total_h), BG_COLOR)
    draw = ImageDraw.Draw(canvas)

    scale = min(1.0, target_height / 920.0)
    title_font = load_chinese_font(max(16, int(round(25 * scale))), bold=True)
    sub_font = load_chinese_font(max(12, int(round(16 * scale))), bold=False)
    badge_font = load_chinese_font(max(13, int(round(17 * scale))), bold=True)

    # 顶部标题区
    draw.text((pad, 20), f"{round_label} · {title}", fill=INK_PRIMARY, font=title_font)
    draw.text(
        (pad, 56),
        "左侧：修改前 (Before)  vs  右侧：修改后 (After) · Robolectric Native Graphics 实渲",
        fill=INK_MUTED,
        font=sub_font,
    )
    draw.line([(pad, header_h - 8), (total_w - pad, header_h - 8)], fill=BORDER_COLOR, width=2)

    # 左右列标签
    left_x = pad
    right_x = pad + b_img.width + gap
    badge_y = header_h + 4
    draw_badge(draw, left_x, badge_y, "修改前 (Before)", BEFORE_BADGE_BG, badge_font)
    draw_badge(draw, right_x, badge_y, "修改后 (After)", AFTER_BADGE_BG, badge_font)

    # 贴图与外框
    img_y = header_h + sub_header_h
    for x, img in ((left_x, b_img), (right_x, a_img)):
        draw.rounded_rectangle(
            (x - 3, img_y - 3, x + img.width + 3, img_y + img.height + 3),
            radius=12,
            fill=CARD_BG,
            outline=BORDER_COLOR,
            width=2,
        )
        canvas.paste(img, (x, img_y))

    return canvas


def build_overview_image(
    pairs: List[Tuple[str, Image.Image, Image.Image]],
    round_label: str,
    row_height: int = 620,
) -> Image.Image:
    rendered_rows = [
        build_pair_image(
            before_img=b_img,
            after_img=a_img,
            title=PAGE_LABELS.get(name, name),
            round_label=round_label,
            target_height=row_height,
        )
        for name, b_img, a_img in pairs
    ]
    if not rendered_rows:
        raise RuntimeError("未找到可拼接的同名对比截图。")

    gap = 20
    max_w = max(r.width for r in rendered_rows)
    total_h = sum(r.height for r in rendered_rows) + gap * (len(rendered_rows) - 1)
    overview = Image.new("RGB", (max_w, total_h), BG_COLOR)
    y = 0
    for row in rendered_rows:
        overview.paste(row, ((max_w - row.width) // 2, y))
        y += row.height + gap
    return overview


def build_missing_before_placeholder(size: Tuple[int, int], file_name: str) -> Image.Image:
    w, h = size
    placeholder = Image.new("RGB", (w, h), CARD_BG)
    draw = ImageDraw.Draw(placeholder)
    title_font = load_chinese_font(max(18, int(round(w * 0.045))), bold=True)
    sub_font = load_chinese_font(max(14, int(round(w * 0.032))), bold=False)
    lines = [
        "修改前无此页面",
        "（本轮新增实渲覆盖）",
        file_name,
    ]
    fonts = [title_font, sub_font, sub_font]
    colors = [INK_PRIMARY, INK_MUTED, INK_MUTED]
    line_heights = []
    for line, font in zip(lines, fonts):
        bbox = draw.textbbox((0, 0), line, font=font)
        line_heights.append((bbox[2] - bbox[0], bbox[3] - bbox[1], bbox[1]))
    total_text_h = sum(item[1] for item in line_heights) + 18 * (len(lines) - 1)
    y = (h - total_text_h) // 2
    for line, font, color, (tw, th, top_offset) in zip(lines, fonts, colors, line_heights):
        draw.text(((w - tw) // 2, y - top_offset), line, fill=color, font=font)
        y += th + 18
    return placeholder


def main() -> None:
    parser = argparse.ArgumentParser(description="拼接 Compose UI 修改前后并排对比截图")
    parser.add_argument("--before", required=True, type=Path, help="修改前截图目录")
    parser.add_argument("--after", required=True, type=Path, help="修改后截图目录")
    parser.add_argument("--out", required=True, type=Path, help="对比图输出目录")
    parser.add_argument("--round", default="Round 24/100", help="轮次标头文案")
    args = parser.parse_args()

    args.out.mkdir(parents=True, exist_ok=True)
    before_names = {p.name for p in args.before.glob("*.png")}
    after_names = {p.name for p in args.after.glob("*.png")}
    all_names = sorted(before_names | after_names)
    pairs: List[Tuple[str, Image.Image, Image.Image]] = []

    for name in all_names:
        b_path = args.before / name
        a_path = args.after / name
        if not a_path.is_file():
            continue
        a_img = Image.open(a_path)
        if b_path.is_file():
            b_img = Image.open(b_path)
        else:
            b_img = build_missing_before_placeholder(a_img.size, name)
        pairs.append((name, b_img, a_img))

        stem = Path(name).stem
        single_pair = build_pair_image(
            before_img=b_img,
            after_img=a_img,
            title=PAGE_LABELS.get(name, name),
            round_label=args.round,
            target_height=920,
        )
        single_pair.save(args.out / f"compare_{stem}.png", optimize=True)

    overview = build_overview_image(pairs, round_label=args.round, row_height=620)
    overview.save(args.out / "before_after_overview.png", optimize=True)
    print(f"成功生成 {len(pairs)} 张单页对比图及总览图：{args.out}")


if __name__ == "__main__":
    main()
