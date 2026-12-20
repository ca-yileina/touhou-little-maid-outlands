#!/usr/bin/env python3
"""v95 双格女仆床 —— 修正 v94「单格床」的根本错误，对照上游 26.1.2。

v94 的错误
==========
v94 把上游整张跨两格的 Bedrock 床模型塞进一个 **单格** 4-element block
model，再从 atlas 裁三块缩成 32x32 贴上去。用户明确指出「女仆床是两格的」
—— 单格几何物理上就不是床，这是用「已知边界」搪塞，不是修复。

上游权威实现
============
``BlockMaidBed`` 是标准双格床：``BED_PART``(FOOT/HEAD) + ``FACING`` +
``OCCUPIED``；放置时在 FACING 相邻格生成 HEAD，破坏联动，只有 HEAD 有 BE。
``MaidBedRenderer`` 在 HEAD 的 BE 上画 **整张跨两格** 的
``SimpleBedrockModel``，贴图是 128x128 精细 atlas，``entityCutout``
（蓝床 ``entityTranslucent``）。

为什么不能把上游 geo 逐 cube 转成 1.12.2 block model
====================================================
上游 7 色模型 **坐标系各不相同**，且大量使用 1.12.2 element 无法表达的变换：

* purple 的 BONE A 有 ``rotation=[0,180,0]``、BONE B 有 ``parent=A``；
* pink 的 cube 带 ``rotation=[0,0,45]`` / ``[-45,0,0]`` + 独立 pivot；
* blue 有 46 个 cube、多层 parent、``rotation=[180,0,-90]`` 等；
* 各色 z 原点不同（purple 8.25..40.5、pink -7.5..23.5、blue -18..23）。

上游靠 ``SimpleBedrockModel`` 内部的骨骼矩阵把这些变换算好，1.12.2 的
block model element 只支持单轴固定角度 rotation，硬转会画歪。

本脚本采取的可行方案
====================
1. **几何**：每格一个 model，FOOT/HEAD 各 3~4 个长方体，双格拼成一张有
   床头板、枕头、被褥、床尾板的完整床；FOOT 在 pos，HEAD 在 +FACING，
   两个 model 的被褥都贯通本格 0..16，拼起来是连续被褥。
2. **贴图**：仍从上游 128x128 atlas **逐像素原样裁出**（v94 已验证的自适应
   区域识别，并改为递归遍历所有 bone）。曾试过把面积最大的被褥大面沿长边
   切两半分别给 FOOT / HEAD，但 7 色预览证实**下半几乎是纯色布底**
   （purple 纯紫 / yellow 纯橙 / white 纯白），会重新变成用户截图里的
   纯色块。因此改为 **两格各铺一次上游整块被褥大面**：1.12.2 双 model
   无法共享跨格 UV，重复铺同一纹样是等价且最稳的做法，两格都有
   蝴蝶结 / 菱形格纹 / 褶皱 / 缝线，且逐像素同源上游。
3. 裁块沿用 v94 的成熟管线：``clean_rgba`` 净化透明 RGB、alpha 置 255
   不透明化、NEAREST 放大成 32x32 正方形（2 次幂，图集 + mipmap 安全）、
   face 显式写 ``uv:[0,0,16,16]`` 铺满整张。贴图完全不透明，方块继续走
   默认 SOLID 层，无需改 GL 状态 / CUTOUT，零渲染风险。
4. 生成 7x2 个 model + 7 个 blockstate（facing x part x occupied 全变体，
   FOOT/HEAD 共用同一个 y 旋转把 +z 转到 FACING）。

运行：``python3 gen_v95_double_bed.py [--dry-run]``
"""

from __future__ import annotations

import argparse
import json
from pathlib import Path

from PIL import Image

from tlm_image_clean import clean_rgba

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets/touhou_little_maid"
UPSTREAM = Path("/workspace/tlm-26.1.2-sources/extracted/assets/touhou_little_maid")

COLORS = ("black", "blue", "green", "pink", "purple", "white", "yellow")
SIDE_FACES = ("north", "east", "south", "west")

# FOOT 的 model 定义在 z 0..16，HEAD 在 +z 方向；blockstate 的 y 旋转把
# +z 转到 FACING（1.12.2 y=90 把 +z 转成 -x）：
#   y=0   +z -> +z (south)   y=90  +z -> -x (west)
#   y=180 +z -> -z (north)   y=270 +z -> +x (east)
FACING_ROTATION = {"south": 0, "west": 90, "north": 180, "east": 270}
PARTS = ("foot", "head")
OCCUPIED = ("false", "true")

TILE_SIZE = 32
FULL_UV = [0, 0, 16, 16]
WOOD = "minecraft:blocks/planks_oak"


def iter_bones(geo: dict):
    """递归遍历所有 bone（v94 只遍历顶层，会漏 children 里的 cube）。"""
    def walk(bones):
        for bone in bones or []:
            yield bone
            yield from walk(bone.get("children"))

    yield from walk(geo.get("bones"))


def region_stats(img: Image.Image, box) -> tuple[float, int, float]:
    crop = img.crop(tuple(int(v) for v in box)).convert("RGBA")
    pts = list(crop.getdata())
    if not pts:
        return 0.0, 0, 0.0
    opaque = [p for p in pts if p[3] >= 8]
    colors = len({p[:3] for p in opaque})
    lum = (sum((p[0] + p[1] + p[2]) / 3 for p in opaque) / len(opaque)) if opaque else 0.0
    return len(opaque) / len(pts), colors, lum


def collect(img: Image.Image, geo: dict, wanted: tuple[str, ...]) -> list[dict]:
    """从上游几何收集指定方向的候选 UV 矩形（只借 UV，不碰几何坐标）。"""
    out = []
    for bone in iter_bones(geo):
        for cube in bone.get("cubes", []) or []:
            uv = cube.get("uv")
            if not isinstance(uv, dict):
                continue
            for face in wanted:
                sp = uv.get(face)
                if not isinstance(sp, dict) or "uv_size" not in sp:
                    continue
                u, v = sp["uv"]
                sw, sh = sp["uv_size"]
                x1, x2 = sorted((u, u + sw))
                y1, y2 = sorted((v, v + sh))
                box = (max(0, x1), max(0, y1), min(128, x2), min(128, y2))
                w, h = box[2] - box[0], box[3] - box[1]
                if w < 4 or h < 2:
                    continue
                rate, colors, lum = region_stats(img, box)
                if rate < 0.60 or colors < 2:
                    continue
                out.append({"face": face, "box": box, "area": w * h,
                            "rate": rate, "colors": colors, "lum": lum})
    return out


def split_quilt(box) -> tuple[tuple, tuple]:
    """FOOT / HEAD 各用上游整块被褥大面。

    上游这块 atlas 的上半是蝴蝶结 / 格纹 / 缝线，下半是纯色布底；沿长边
    切半会让 HEAD 变成纯色块（用户截图里投诉的正是这个）。1.12.2 的每格
    block model 只能引用自己的贴图，无法像上游那样用一整张跨两格 UV，
    所以两格各铺一次整块纹样：同源、有细节、零渲染风险。
    """
    return tuple(box), tuple(box)


def make_tile(src: Image.Image, box, dst: Path, dry: bool) -> tuple:
    """裁上游区域 → 净化透明 RGB → 不透明化 → NEAREST 放大成 32² → 落盘。"""
    crop = src.crop(tuple(int(v) for v in box)).convert("RGBA")
    cleaned, stats = clean_rgba(crop)
    opaque = cleaned.copy()
    opaque.putalpha(cleaned.getchannel("A").point(lambda _: 255))
    tile = opaque.resize((TILE_SIZE, TILE_SIZE), Image.NEAREST)
    if not dry:
        tile.save(dst)
    _, colors, lum = region_stats(tile, (0, 0, TILE_SIZE, TILE_SIZE))
    return (tile.size, colors, round(lum, 1), stats["transparent_ratio"])


def face(texture: str, uv=True) -> dict:
    d = {"texture": texture}
    if uv:
        d["uv"] = list(FULL_UV)
    return d


def element(frm, to, faces: dict) -> dict:
    return {"from": list(frm), "to": list(to), "faces": faces}


def build_model(color: str, part: str) -> dict:
    quilt = f"#quilt_{part}"
    side = "#quilt_side"
    pillow = "#pillow"
    textures = {
        "particle": WOOD,
        "wood": WOOD,
        "quilt_foot": f"touhou_little_maid:block/maid_bed/{color}_quilt_foot",
        "quilt_head": f"touhou_little_maid:block/maid_bed/{color}_quilt_head",
        "quilt_side": f"touhou_little_maid:block/maid_bed/{color}_quilt_side",
        "pillow": f"touhou_little_maid:block/maid_bed/{color}_pillow",
    }

    # 木底座：两格都有，保持上游橡木
    deck = element([0, 0, 0], [16, 3, 16],
                   {f: face("#wood", uv=False) for f in
                    ("down", "up", "north", "south", "west", "east")})

    # 被褥：贯通本格 z 0..16，两格拼成连续 32 长
    quilt_faces = {f: face(quilt if f == "up" else side)
                   for f in ("down", "up", "north", "south", "west", "east")}
    bed = element([1, 3, 0], [15, 7, 16], quilt_faces)

    if part == "foot":
        # 床尾板在 -z 外端（远离 HEAD）
        board = element([0, 3, 0], [16, 9, 2],
                        {f: face("#wood", uv=False) for f in
                         ("down", "up", "north", "south", "west", "east")})
        return {"textures": textures, "elements": [deck, board, bed]}

    # HEAD：床头板在 +z 外端，枕头靠床头
    board = element([0, 3, 14], [16, 9, 16],
                    {f: face("#wood", uv=False) for f in
                     ("down", "up", "north", "south", "west", "east")})
    pillow_el = element([2, 7, 9], [14, 9, 14],
                        {f: face(pillow) for f in
                         ("down", "up", "north", "south", "west", "east")})
    return {"textures": textures, "elements": [deck, board, bed, pillow_el]}


def build_blockstate(color: str) -> dict:
    variants = {}
    for facing, rot in FACING_ROTATION.items():
        for occ in OCCUPIED:
            for part in PARTS:
                # 1.12.2 BlockStateContainer.getProperties() 按属性名字母序输出，
                # ModelBlockDefinition.getVariant 用字符串精确匹配。三属性顺序必须是
                # facing,occupied,part —— 写成 facing,part,occupied 会全部
                # MissingVariantException，实机渲染成紫黑格子 missing model。
                key = f"facing={facing},occupied={occ},part={part}"
                entry = {"model": f"touhou_little_maid:{color}_maid_bed_{part}"}
                if rot:
                    entry["y"] = rot
                variants[key] = entry
    return {"variants": variants}


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--dry-run", action="store_true")
    args = ap.parse_args()

    tex_dir = ASSETS / "textures/block/maid_bed"
    model_dir = ASSETS / "models/block"
    state_dir = ASSETS / "blockstates"
    if not args.dry_run:
        for d in (tex_dir, model_dir, state_dir):
            d.mkdir(parents=True, exist_ok=True)

    src_bed = UPSTREAM / "textures/bedrock/block/maid_bed"
    geo_dir = UPSTREAM / "models/bedrock/block/maid_bed"

    for color in COLORS:
        src_png = src_bed / f"{color}.png"
        src_geo = geo_dir / f"{color}.json"
        img = Image.open(src_png).convert("RGBA")
        geo = json.loads(src_geo.read_text("utf-8"))["minecraft:geometry"][0]
        cubes = sum(len(b.get("cubes", []) or []) for b in iter_bones(geo))

        ups = collect(img, geo, ("up",))
        sides = collect(img, geo, SIDE_FACES)
        allc = ups + sides
        if not allc:
            raise RuntimeError(f"{color} 无有效贴图区域")

        quilt_box = max(ups, key=lambda c: c["area"])["box"] if ups else \
            max(allc, key=lambda c: c["area"])["box"]
        side_box = max(sides, key=lambda c: c["area"])["box"] if sides else quilt_box
        quilt_area = (quilt_box[2] - quilt_box[0]) * (quilt_box[3] - quilt_box[1])
        small = [c for c in allc if c["area"] < quilt_area / 2] or allc
        pillow_box = max(small, key=lambda c: c["lum"])["box"]

        foot_box, head_box = split_quilt(quilt_box)
        t_foot = make_tile(img, foot_box, tex_dir / f"{color}_quilt_foot.png", args.dry_run)
        t_head = make_tile(img, head_box, tex_dir / f"{color}_quilt_head.png", args.dry_run)
        t_side = make_tile(img, side_box, tex_dir / f"{color}_quilt_side.png", args.dry_run)
        t_pillow = make_tile(img, pillow_box, tex_dir / f"{color}_pillow.png", args.dry_run)

        if not args.dry_run:
            for part in PARTS:
                (model_dir / f"{color}_maid_bed_{part}.json").write_text(
                    json.dumps(build_model(color, part), ensure_ascii=False, indent=2) + "\n",
                    "utf-8")
            (state_dir / f"{color}_maid_bed.json").write_text(
                json.dumps(build_blockstate(color), ensure_ascii=False, indent=2) + "\n",
                "utf-8")

        print(f"  {color:7s} cube={cubes:2d} 被褥{quilt_box} → "
              f"FOOT{foot_box}({t_foot[1]}色) HEAD{head_box}({t_head[1]}色) | "
              f"侧{side_box}({t_side[1]}色) 枕{pillow_box}({t_pillow[1]}色)")

    print(f"OK v95 双格床：7 色 x (2 model + 1 blockstate + 4 贴图)"
          + ("（dry-run 未写盘）" if args.dry_run else " 已写盘"))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
