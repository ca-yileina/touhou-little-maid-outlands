#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 P 点 4×4 图集贴图（对齐上游 EntityPowerPointRenderer 的 64×64 / 16 格）。

上游 power_point.png 是 4×4 图集，每格一个「P 点宝珠」图标；
EntityPowerPointRenderer 按 getIcon() 的 remainder=idx%4, quotient=idx/4 取 UV。
1.12.2 侧 RenderPowerPoint 用同一公式分档。

每格画一颗径向渐变的发光宝珠，颜色随档位从暗红递进到亮金（10 档，
对应 EntityPowerPoint.getIconIndex 的 1..10；11..15 复用最高档）。
边缘 alpha 软衰减，配合渲染端 alpha=128 半透明叠加出光晕。
"""
from pathlib import Path

from PIL import Image, ImageDraw

OUT = (Path(__file__).resolve().parents[1]
       / "src/main/resources/assets/touhou_little_maid/textures/entity/power_point.png")

CELL = 16
GRID = 4
SIZE = CELL * GRID  # 64

# 10 档主色（由低到高：暗红→绯红→橙→金→亮金），每档中心更亮、辉光更强
TIERS = [
    (150, 40, 40),    # 1
    (190, 50, 45),    # 2
    (220, 75, 40),    # 3
    (235, 110, 40),   # 4
    (240, 150, 50),   # 5
    (245, 185, 60),   # 6
    (250, 210, 80),   # 7
    (255, 228, 110),  # 8
    (255, 242, 150),  # 9
    (255, 250, 205),  # 10
]


def tier_color(idx):
    """idx 是 getIconIndex 返回的 1..10；图集格号 0..15。"""
    t = max(1, min(10, idx))
    return TIERS[t - 1]


def draw_cell(img, cell_idx):
    r, g, b = tier_color(cell_idx if cell_idx >= 1 else 1)
    ox, oy = (cell_idx % GRID) * CELL, (cell_idx // GRID) * CELL
    cx, cy = ox + CELL / 2.0, oy + CELL / 2.0
    px = img.load()
    for y in range(CELL):
        for x in range(CELL):
            dx, dy = (ox + x) - cx, (oy + y) - cy
            dist = (dx * dx + dy * dy) ** 0.5
            # 核心半径随档位略增（1→5.0px，10→6.6px）
            core = 5.0 + (min(10, max(1, cell_idx)) - 1) * 0.18
            if dist <= core:
                # 核心：中心接近白，边缘为主色
                k = dist / core
                cr = int(r + (255 - r) * (1 - k) * 0.55)
                cg = int(g + (255 - g) * (1 - k) * 0.55)
                cb = int(b + (255 - b) * (1 - k) * 0.55)
                a = 255
            elif dist <= 7.5:
                # 光晕：alpha 软衰减
                k = (dist - core) / (7.5 - core)
                cr, cg, cb = r, g, b
                a = int(150 * (1 - k))
            else:
                cr, cg, cb, a = 0, 0, 0, 0
            px[ox + x, oy + y] = (cr, cg, cb, a)
    # 中心十字星芒，强化"灵点"观感
    d = ImageDraw.Draw(img)
    star = 70 if cell_idx >= 8 else 45
    d.line((cx - 2, cy, cx + 2, cy), fill=(255, 255, 255, star))
    d.line((cx, cy - 2, cx, cy + 2), fill=(255, 255, 255, star))


def main():
    OUT.parent.mkdir(parents=True, exist_ok=True)
    img = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    for i in range(GRID * GRID):
        draw_cell(img, i)
    img.save(OUT)
    print(f"wrote {OUT} ({img.size[0]}x{img.size[1]}, {GRID}x{GRID} atlas)")


if __name__ == "__main__":
    main()
