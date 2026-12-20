#!/usr/bin/env python3
"""生成扫帚实体贴图（1.12.2 程序化模型的 Box-UV 展开图）。

上游 26.1.2 用的是 bedrock 的 ``broom.geo`` + ``broom.png``；本交接包只带
Java 与 data json，没有该模型资源，因此 ``ModelBroom`` 用三块长方体近似轮廓。
本脚本按 ``ModelRenderer`` 的 Box-UV 规则生成对应区域：

    | 部件   | 尺寸(dx,dy,dz) | 展开尺寸 2(dx+dz) x (dy+dz) | 区域       |
    |--------|----------------|------------------------------|------------|
    | 手柄   | 2,2,26         | 56 x 28                      | (0, 0)     |
    | 帚头   | 10,7,8         | 36 x 15                      | (0, 32)    |
    | 束带   | 4,4,3          | 14 x 7                       | (40, 32)   |

只要整块矩形被填满，六个面就都能采到正确的材质；条纹只是让木纹/稻草有方向感。

用法::

    python3 tools/gen_broom_assets.py            # 写入资源目录
    python3 tools/gen_broom_assets.py --preview  # 额外输出 4x 放大预览
"""

from __future__ import annotations

import argparse
import random
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
TEXTURE = ROOT / "src/main/resources/assets/touhou_little_maid/textures/entity/broom.png"

SIZE = 128

# Box-UV 区域：(x, y, w, h)
HANDLE = (0, 0, 56, 28)
BRISTLES = (0, 32, 36, 15)
BAND = (40, 32, 14, 7)


def _shade(color: tuple[int, int, int], factor: float) -> tuple[int, int, int, int]:
    return (
        max(0, min(255, int(color[0] * factor))),
        max(0, min(255, int(color[1] * factor))),
        max(0, min(255, int(color[2] * factor))),
        255,
    )


def _wood(draw: ImageDraw.ImageDraw, box: tuple[int, int, int, int], rng: random.Random) -> None:
    x, y, w, h = box
    base = (139, 90, 43)
    draw.rectangle((x, y, x + w - 1, y + h - 1), fill=_shade(base, 1.0))
    # 横向木纹：沿手柄长度方向（贴图 u 轴）拉长
    for _ in range(16):
        yy = y + rng.randrange(h)
        length = rng.randrange(w // 3, w)
        xx = x + rng.randrange(0, max(1, w - length))
        draw.line((xx, yy, xx + length, yy), fill=_shade(base, rng.uniform(0.72, 0.88)))
    # 两端压暗，视觉上像截断的木头
    draw.line((x, y, x, y + h - 1), fill=_shade(base, 0.65))
    draw.line((x + w - 1, y, x + w - 1, y + h - 1), fill=_shade(base, 0.7))


def _straw(draw: ImageDraw.ImageDraw, box: tuple[int, int, int, int], rng: random.Random) -> None:
    x, y, w, h = box
    base = (214, 178, 92)
    draw.rectangle((x, y, x + w - 1, y + h - 1), fill=_shade(base, 1.0))
    # 竖向草茎
    for xx in range(x, x + w):
        if rng.random() < 0.55:
            draw.line((xx, y, xx, y + h - 1), fill=_shade(base, rng.uniform(0.70, 1.08)))
    # 束口一端更暗
    draw.rectangle((x, y, x + w - 1, y + 2), fill=_shade(base, 0.68))
    draw.rectangle((x, y + h - 3, x + w - 1, y + h - 1), fill=_shade(base, 0.78))


def _band(draw: ImageDraw.ImageDraw, box: tuple[int, int, int, int]) -> None:
    x, y, w, h = box
    gold = (201, 162, 39)
    draw.rectangle((x, y, x + w - 1, y + h - 1), fill=_shade(gold, 1.0))
    draw.rectangle((x, y, x + w - 1, y + 1), fill=_shade(gold, 1.25))
    draw.rectangle((x, y + h - 2, x + w - 1, y + h - 1), fill=_shade(gold, 0.62))
    # 中间一道高光，读作金属箍
    draw.line((x, y + h // 2, x + w - 1, y + h // 2), fill=_shade(gold, 1.35))


def build() -> Image.Image:
    rng = random.Random(0xB00B)  # 固定种子：重复生成逐字节一致
    image = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    _wood(draw, HANDLE, rng)
    _straw(draw, BRISTLES, rng)
    _band(draw, BAND)
    return image


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--preview", action="store_true", help="额外输出 4x 放大预览")
    args = parser.parse_args()

    image = build()
    TEXTURE.parent.mkdir(parents=True, exist_ok=True)
    image.save(TEXTURE)
    print(f"wrote {TEXTURE.relative_to(ROOT)} ({image.width}x{image.height})")

    if args.preview:
        preview = ROOT / "build" / "broom_preview.png"
        preview.parent.mkdir(parents=True, exist_ok=True)
        image.resize((SIZE * 4, SIZE * 4), Image.NEAREST).save(preview)
        print(f"wrote {preview.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
