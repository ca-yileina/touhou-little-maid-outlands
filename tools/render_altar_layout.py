#!/usr/bin/env python3
"""把 26.1 的祭坛结构画成分层对照图。

数据来源是 MaidAltarStructure 里的 SOUTH 布局（即上游 altar_north.nbt），
和游戏里实际判定用的是同一份常量 —— 图不会和代码脱节。

输出：/workspace/tlm-altar-layout-preview.png
"""

from __future__ import annotations

import pathlib
import re

from PIL import Image, ImageDraw, ImageFont

ROOT = pathlib.Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/block/MaidAltarStructure.java"
OUT = pathlib.Path("/workspace/tlm-altar-layout-preview.png")

FONT_PATH = "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"

CELL = 34
PAD = 14
TITLE_H = 26
COLS = 3

C_BG = (15, 17, 21)
C_PANEL = (23, 26, 33)
C_GRID = (42, 49, 64)
C_AIR = (28, 32, 40)
C_LOG = (150, 108, 62)
C_WOOL = (196, 60, 60)
C_TEXT = (230, 233, 239)
C_DIM = (152, 162, 179)
C_STAR = (255, 226, 90)


def parse_cells() -> list[tuple[int, int, int, str]]:
    src = SRC.read_text(encoding="utf-8")
    block = re.search(r"static final Cell\[\] SOUTH = \{(.*?)\};", src, re.S)
    if not block:
        raise SystemExit("MaidAltarStructure.java 里找不到 SOUTH 布局")
    cells = []
    for x, y, z, kind in re.findall(r"new Cell\((\d+), (\d+), (\d+), Kind\.(\w+)\)", block.group(1)):
        cells.append((int(x), int(y), int(z), kind))
    if len(cells) != 38:
        raise SystemExit(f"解析到 {len(cells)} 个方块，期望 38")
    return cells


def font(size: int) -> ImageFont.FreeTypeFont:
    return ImageFont.truetype(FONT_PATH, size)


def main() -> int:
    cells = parse_cells()
    by_layer: dict[int, dict[tuple[int, int], str]] = {}
    for x, y, z, kind in cells:
        by_layer.setdefault(y, {})[(x, z)] = kind

    board = 8 * CELL
    tile_w = board + PAD * 2
    tile_h = board + PAD * 2 + TITLE_H
    rows = 2
    width = COLS * tile_w + PAD * 4
    height = rows * tile_h + PAD * 4 + 250

    img = Image.new("RGB", (width, height), C_BG)
    d = ImageDraw.Draw(img)

    f_title = font(16)
    f_small = font(12)
    f_note = font(14)

    d.text((PAD * 2, PAD * 2), "祭坛结构（8 × 6 × 8，共 38 个方块，SOUTH 朝向）",
           font=font(22), fill=C_TEXT)
    d.text((PAD * 2, PAD * 2 + 34),
           "棕 = 原木（任意 logWood）  红 = 红羊毛 / 红混凝土   ★ = 御币要点击的那块（第 4 层中间偏左）",
           font=f_note, fill=C_DIM)

    top = PAD * 4 + 60
    for layer in range(6):
        row, col = divmod(layer, COLS)
        ox = PAD * 2 + col * (tile_w + PAD)
        oy = top + row * (tile_h + PAD)

        d.rectangle([ox, oy, ox + tile_w, oy + tile_h], fill=C_PANEL, outline=C_GRID)
        d.text((ox + PAD, oy + 6), f"y = {layer}" + ("（地面层）" if layer == 0 else ""),
               font=f_title, fill=C_TEXT)

        gx, gy = ox + PAD, oy + TITLE_H + PAD
        for ix in range(8):
            for iz in range(8):
                x0 = gx + ix * CELL
                y0 = gy + iz * CELL
                kind = by_layer.get(layer, {}).get((ix, iz))
                if kind == "PILLAR":
                    fill = C_LOG
                elif kind == "TORII":
                    fill = C_WOOL
                else:
                    fill = C_AIR
                d.rectangle([x0, y0, x0 + CELL, y0 + CELL], fill=fill, outline=C_GRID)

                if kind == "PILLAR" and layer == 2:
                    d.text((x0 + CELL // 2 - 4, y0 + CELL // 2 - 7), "▲", font=f_small, fill=C_TEXT)

        # 点击位置：altar_north 的 (3,3,7)
        if layer == 3:
            x0 = gx + 3 * CELL
            y0 = gy + 7 * CELL
            d.rectangle([x0 + 1, y0 + 1, x0 + CELL - 1, y0 + CELL - 1],
                        outline=C_STAR, width=3)
            d.text((x0 + 8, y0 + 6), "★", font=font(18), fill=C_STAR)

    notes = [
        "搭法：先立 6 根 3 格高的原木柱，再用红羊毛搭鸟居",
        "      两根立柱(x=2,5) + y=3 横梁 + y=4 两短柱 + y=5 横梁",
        "▲ = 柱顶，共 6 个可放置位：右键放材料，空手或潜行右键取回",
        "★ = 御币点击点：站在 z 较小的一侧、面朝鸟居，点第 4 层中间偏左那块羊毛",
    ]
    ty = top + rows * (tile_h + PAD) + PAD
    for i, line in enumerate(notes):
        d.text((PAD * 2, ty + i * 24), line, font=f_note, fill=C_DIM)

    img.save(OUT)
    print(f"已生成 {OUT}  ({img.width}×{img.height})")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
