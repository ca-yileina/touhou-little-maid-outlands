#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""重绘"贴图不完善"的物品图标 —— 可重跑，路径相对本脚本，纯生成无随机。

修复对象：
  1. garage_kit.png —— 旧版用 statue_base（白色展台面）当图标，看不出是"手办"，
     纯色白框草稿。这里手绘一个"红发女仆手办站在展台上"的 16x16 像素图标。
  2. kill_slime_300.png —— 保留已修好的手绘史莱姆图标（从 gen_achievement_icon.py
     迁入同一份逻辑），避免旧脚本路径指向已归档的 /workspace/tlm-maid 而失效。

背景：早期多个 gen_*.py 硬编码 /workspace/tlm-maid（旧工程，已归档）或
/workspace/tlm2/...（不存在的路径），导致贴图无法重生成。本脚本统一用
__file__ 相对定位活跃工程 /workspace/tlm-build177/tlm-maid，作为图标修复的
单一数据源。上游 26.1.2 的 kill_slime_300 是无 alpha 的 32x32 精细图，
直接覆盖到 1.12.2 物品栏会出现实心底色，故不采用。

用法：python3 tools/gen_item_icons_fix.py
"""
from __future__ import annotations

from pathlib import Path

from PIL import Image

# 相对本脚本定位活跃工程：tools/ -> 工程根 -> assets/textures
TEXTURES = Path(__file__).resolve().parents[1] / "src/main/resources/assets/touhou_little_maid/textures"


def figurine_icon() -> Image.Image:
    """16x16：红发女仆手办站在木质展台上（garage_kit 物品图标）。"""
    rows = [
        "................",
        "......HHHH......",
        ".....HhhhhH.....",
        ".....HFffFH.....",
        ".....HFeFFH.....",
        ".....HFffFH.....",
        "......FFFF......",
        ".....WBWWBW.....",
        "....WWBWWBWW....",
        "...WWWBWWBWWW...",
        "...WWBBWWBBWW...",
        "..WWWBBWWBBWWW..",
        "...DDDDDDDDDD...",
        "..DDDggggggDDD..",
        "...dDDDDDDDDd...",
        "..dddddddddddd..",
    ]
    pal = {
        '.': (0, 0, 0, 0),
        'H': (198, 72, 88, 255), 'h': (150, 48, 66, 255),
        'F': (247, 214, 186, 255), 'f': (247, 214, 186, 255),
        'e': (48, 36, 52, 255),
        'W': (240, 240, 244, 255), 'B': (48, 44, 60, 255),
        'D': (150, 108, 76, 255), 'd': (96, 64, 44, 255),
        'g': (204, 156, 110, 255),
    }
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            px[x, y] = pal[ch]
    return im


def slime_kill_icon() -> Image.Image:
    """16x16：绿色史莱姆 + 头顶小星 + 右上奖章（kill_slime_300 成就图标）。"""
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    body = (94, 178, 78, 255)
    body_dark = (66, 138, 54, 255)
    body_hi = (140, 214, 120, 255)
    for y in range(4, 15):
        for x in range(1, 15):
            if (x in (1, 14)) and (y in (4, 14)):
                continue
            px[x, y] = body
    for x in range(2, 14):
        px[x, 4] = body_hi
    for y in range(5, 14):
        px[1, y] = body_dark
        px[14, y] = body_dark
    px[5, 8] = (30, 30, 30, 255)
    px[10, 8] = (30, 30, 30, 255)
    px[7, 10] = (30, 30, 30, 255)
    px[8, 10] = (30, 30, 30, 255)
    star = (255, 214, 72, 255)
    px[8, 1] = star
    px[7, 2] = star
    px[9, 2] = star
    px[8, 3] = star
    medal = (226, 78, 78, 255)
    gold = (255, 200, 80, 255)
    for x, y in [(12, 2), (13, 2), (14, 2), (12, 3), (13, 3), (14, 3)]:
        px[x, y] = medal
    px[13, 2] = gold
    px[12, 4] = gold
    px[13, 4] = gold
    px[14, 4] = gold
    return im


def main() -> None:
    targets = {
        "item/garage_kit.png": figurine_icon(),
        "item/kill_slime_300.png": slime_kill_icon(),
    }
    for rel, im in targets.items():
        path = TEXTURES / rel
        path.parent.mkdir(parents=True, exist_ok=True)
        im.save(path)
        print(f"WROTE {path.relative_to(TEXTURES.parent.parent.parent)}  {im.size} {im.mode}")


if __name__ == "__main__":
    main()
