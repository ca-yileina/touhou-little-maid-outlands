#!/usr/bin/env python3
"""生成椅子实体贴图（1.12.2 程序化模型的 Box-UV 展开图）。

上游 26.1.2 的椅子走 ``ChairModels`` + bedrock 资源包，默认模型 id 是
``touhou_little_maid:cushion``（坐垫）。本交接包只带 Java 与 data json，
**没有任何 chair 的 geo / 贴图**，因此 ``ModelChair`` 用长方体拼一把木椅，
本脚本按 ``ModelRenderer`` 的 Box-UV 规则生成对应区域：

    | 部件   | 尺寸(dx,dy,dz) | 展开尺寸 2(dx+dz) x (dy+dz) | 区域              |
    |--------|----------------|------------------------------|-------------------|
    | 座面   | 14,2,14        | 56 x 16                      | (0, 0)            |
    | 腿 x4  | 2,6,2          | 8 x 8                        | (0/8/16/24, 16)   |
    | 靠背   | 14,10,2        | 32 x 12                      | (0, 24)           |

注意四条腿必须各占一块 UV —— ``ModelRenderer`` 的多个 ``addBox`` 共用同一个
textureOffset，会互相覆盖，这也是 ``ModelChair`` 里腿要拆成四个 renderer 的原因。

座面用布色、腿与靠背用木色，呼应上游默认模型 ``cushion`` 的「坐垫」语义。

用法::

    python3 tools/gen_chair_assets.py            # 写入资源目录
    python3 tools/gen_chair_assets.py --preview  # 额外输出 4x 放大预览
"""

from __future__ import annotations

import argparse
import random
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
TEXTURE = ROOT / "src/main/resources/assets/touhou_little_maid/textures/entity/chair.png"

SIZE = 64

# Box-UV 区域：(x, y, w, h)
SEAT = (0, 0, 56, 16)
BACK = (0, 24, 32, 12)
LEGS = [(0, 16, 8, 8), (8, 16, 8, 8), (16, 16, 8, 8), (24, 16, 8, 8)]


def _shade(color: tuple[int, int, int], factor: float) -> tuple[int, int, int, int]:
    return (
        max(0, min(255, int(color[0] * factor))),
        max(0, min(255, int(color[1] * factor))),
        max(0, min(255, int(color[2] * factor))),
        255,
    )


def _cloth(draw: ImageDraw.ImageDraw, box: tuple[int, int, int, int], rng: random.Random) -> None:
    """座面：织物底色 + 稀疏织纹，四周压暗一圈读作包边。"""
    x, y, w, h = box
    base = (176, 72, 84)
    draw.rectangle((x, y, x + w - 1, y + h - 1), fill=_shade(base, 1.0))
    # 织纹：细密短竖线，交替明暗
    for yy in range(y, y + h):
        for xx in range(x, x + w):
            if (xx + yy) % 4 == 0:
                draw.point((xx, yy), fill=_shade(base, rng.uniform(0.86, 0.94)))
    # 包边
    draw.rectangle((x, y, x + w - 1, y + h - 1), outline=_shade(base, 0.62))
    draw.rectangle((x + 1, y + 1, x + w - 2, y + h - 2), outline=_shade(base, 1.12))


def _wood(draw: ImageDraw.ImageDraw, box: tuple[int, int, int, int], rng: random.Random) -> None:
    """木料：深棕底 + 横向木纹 + 两侧压暗。"""
    x, y, w, h = box
    base = (124, 82, 48)
    draw.rectangle((x, y, x + w - 1, y + h - 1), fill=_shade(base, 1.0))
    for _ in range(max(3, h // 2)):
        yy = y + rng.randrange(h)
        length = rng.randrange(max(1, w // 3), w)
        xx = x + rng.randrange(0, max(1, w - length))
        draw.line((xx, yy, xx + length, yy), fill=_shade(base, rng.uniform(0.74, 0.90)))
    draw.line((x, y, x, y + h - 1), fill=_shade(base, 0.66))
    draw.line((x + w - 1, y, x + w - 1, y + h - 1), fill=_shade(base, 0.72))


def build() -> Image.Image:
    # 固定种子：重复生成逐字节一致，贴图可以被 SHA256 校验
    rng = random.Random(0xC4A12)
    image = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    _cloth(draw, SEAT, rng)
    _wood(draw, BACK, rng)
    for leg in LEGS:
        _wood(draw, leg, rng)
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
        preview = ROOT / "build" / "chair_preview.png"
        preview.parent.mkdir(parents=True, exist_ok=True)
        image.resize((SIZE * 4, SIZE * 4), Image.NEAREST).save(preview)
        print(f"wrote {preview.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
