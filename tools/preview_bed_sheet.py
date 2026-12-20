#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把 7 色女仆床的编译产物离线渲染成一张总览图（不需要启动游戏）。

用途：
  1. 本项目长期无法真机验证（runClient 在沙箱里拿不到 GL 上下文），
     这个脚本让「床长什么样」变成一张可以看、可以对比、可以进交付包的图。
  2. 贴图/UV 出问题时，总览图会立刻暴露（整片纯色、部件缺失、木纹错位）。

渲染委托给 tools/render_bed_preview.py（俯视 + 侧视），本脚本只做拼版与标注。

用法:
    python3 tools/preview_bed_sheet.py                # 输出 build/bed_sheet.png
    python3 tools/preview_bed_sheet.py out.png        # 指定输出
"""
from __future__ import annotations

import subprocess
import sys
import tempfile
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
COMPILED = ROOT / "src/main/resources/assets/touhou_little_maid/models/bedrock_bed"
TEXTURES = ROOT / "src/main/resources/assets/touhou_little_maid/textures/bedrock/block/maid_bed"
RENDERER = ROOT / "tools/render_bed_preview.py"

COLORS = ("black", "blue", "green", "pink", "purple", "white", "yellow")
SCALE = 28
LABEL_W = 92
PAD = 10


def render(color: str, view: str, out: Path) -> None:
    subprocess.run(
        [sys.executable, str(RENDERER),
         str(COMPILED / f"{color}.json"), str(TEXTURES / f"{color}.png"),
         str(out), "--view", view, "--scale", str(SCALE)],
        check=True, stdout=subprocess.DEVNULL,
    )


def main() -> int:
    out = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "build/bed_sheet.png"
    out.parent.mkdir(parents=True, exist_ok=True)

    with tempfile.TemporaryDirectory() as tmp:
        tops, sides = {}, {}
        for color in COLORS:
            t = Path(tmp) / f"{color}_top.png"
            s = Path(tmp) / f"{color}_side.png"
            render(color, "top", t)
            render(color, "side", s)
            tops[color] = Image.open(t).convert("RGBA")
            sides[color] = Image.open(s).convert("RGBA")

        cell_w = max(max(i.width for i in tops.values()), max(i.width for i in sides.values()))
        cell_h = max(max(i.height for i in tops.values()), max(i.height for i in sides.values()))
        width = LABEL_W + PAD + (cell_w + PAD) * 2 + PAD
        height = PAD + (cell_h + PAD) * len(COLORS)

        sheet = Image.new("RGBA", (width, height), (30, 30, 34, 255))
        dr = ImageDraw.Draw(sheet)
        for row, color in enumerate(COLORS):
            y = PAD + row * (cell_h + PAD)
            dr.text((8, y + cell_h // 2 - 6), color, fill=(235, 235, 240, 255))
            for col, img in ((0, tops[color]), (1, sides[color])):
                x = LABEL_W + PAD + col * (cell_w + PAD)
                # 棋盘底，便于看清透明区域
                for by in range(0, img.height, 8):
                    for bx in range(0, img.width, 8):
                        if ((bx // 8) + (by // 8)) % 2 == 0:
                            dr.rectangle([x + bx, y + by, x + bx + 7, y + by + 7],
                                         fill=(52, 52, 58, 255))
                sheet.alpha_composite(img, (x, y))

        sheet.convert("RGB").save(out)
        print(f"总览图已生成: {out}  ({sheet.width}x{sheet.height})")
        print(f"列：左=俯视(top)  右=侧视(side)；行：{' / '.join(COLORS)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
