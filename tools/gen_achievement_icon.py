#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""重绘成就图标 textures/item/kill_slime_300.png。

v81 图标墙审计发现这张贴图是纯随机噪点（不是画错，是根本没画）。
手办展示台（garage_kit）已按用户要求整体下线，本脚本不再生成它的贴图。
纯生成、无随机、重复运行结果一致。

注意：图标修复现已统一收敛到 tools/gen_item_icons_fix.py（含本脚本的
slime_kill_icon 逻辑），本脚本保留仅为历史兼容。路径已改为相对本脚本定位，
不再硬编码已归档的 /workspace/tlm-maid。
"""
from __future__ import annotations

from pathlib import Path

from PIL import Image

ASSETS = Path(__file__).resolve().parents[1] / "src/main/resources/assets/touhou_little_maid/textures"


def slime_kill_icon() -> Image.Image:
    """16×16：绿色史莱姆 + 头顶小星 + 右下「300」。"""
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()

    body = (94, 178, 78, 255)
    body_dark = (66, 138, 54, 255)
    body_hi = (140, 214, 120, 255)

    # 圆角身体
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

    # 眼睛 + 嘴
    px[5, 8] = (30, 30, 30, 255)
    px[10, 8] = (30, 30, 30, 255)
    px[7, 10] = (30, 30, 30, 255)
    px[8, 10] = (30, 30, 30, 255)

    # 头顶小星
    star = (255, 214, 72, 255)
    px[8, 1] = star
    px[7, 2] = star
    px[9, 2] = star
    px[8, 3] = star

    # 右上角小奖章（16×16 里塞三个数字会糊成一团，用奖章代替更好认）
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
    slime = slime_kill_icon()
    path = ASSETS / "item/kill_slime_300.png"
    path.parent.mkdir(parents=True, exist_ok=True)
    slime.save(path)
    print(f"{path.relative_to(ASSETS.parent.parent.parent.parent)} -> {slime.size}")


if __name__ == "__main__":
    main()
