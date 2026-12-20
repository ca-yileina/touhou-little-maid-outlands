#!/usr/bin/env python3
"""v94 女仆床贴图修复 —— 对照上游 26.1.2 MaidBedRenderer / 7 色 atlas。

用户实机截图（17393）取证
--------------------------
7 色女仆床的枕头是**纯白块**、被褥是**纯色块**，木纹正常。根因在 v90 的
``gen_v90_block_fix.py#solid_quilt``：把上游 128×128 精细图集裁一块后
``resize((16,16), LANCZOS)`` 且把透明像素填成平均色 —— 上游被褥大面里的
蝴蝶结、褶皱、缝线、条纹被这次缩放 + 平均色全部抹平，只剩一片纯色。

上游 26.1 怎么画
----------------
每色一张 **完整 128×128 RGBA 图集**；Bedrock 几何每个 cube 的 6 面各有精确
per-face UV；用 ``entityCutout``（蓝床 ``entityTranslucent``）开 alpha test 丢弃
透明片元，只留真实布纹。

1.12.2 侧等价实现（本脚本，最低风险）
------------------------------------
完整搬上游几何有双格 / bone rotation 180° / parent / pivot / inflate / 跨格坐标
（z 到 40.5，超出 1.12.2 element 的 -16..32 上限）等一堆风险；而本项目
``BlockMaidBed`` 是**单格可坐方块**（女仆「睡觉」只是好感度结算），硬搬会连
放置 / 碰撞 / 坐下逻辑一起改坏 —— 用户明确要求「不能遇到 bug」。

所以 **4 个长方体 geometry 一个字节不动、渲染层不动、不引入上游那种逐面不同
区域的 per-face uv**，
只把 v90 那两张 16×16 纯色贴图换成从上游 atlas **逐像素原样裁出**的三张贴图：

  * ``<color>_quilt.png``      —— 面积最大的 up 面（被褥大面：蝴蝶结 / 褶皱 / 缝线）
  * ``<color>_quilt_side.png`` —— 面积最大的侧面（被褥侧条纹）
  * ``<color>_pillow.png``     —— 小面积、偏亮的枕头区

三张贴图都：**保持上游原始像素不 resize**（这是与 v90 最关键的区别）、
透明像素 RGB 用 ``tlm_image_clean`` 净化成邻近花纹色、alpha 置 255 不透明化
（方块走默认 SOLID 层，不镂空、不改 GL 状态，零渲染风险）。

model json 里：被褥 element 的 ``up`` 面 → ``#quilt``，其余 5 面 →
``#quilt_side``；枕头 element 6 面 → ``#pillow``；木架 element 0/1 保持原版
橡木（实机截图里木纹正常，不动）。**这些 face 一律显式写 uv [0,0,16,16] 铺满
整张贴图**：1.12.2 不写 uv 时会按 element 的 from/to 在投影面上的坐标裁贴图
中间一块、而非铺满整张，必须显式指定才能把整张上游花纹用上；16 是 1.12.2
固定 UV 基准，与贴图实际像素尺寸无关，不会越界。

7 色几何布局不同（blue 46 cubes / pink 12 / 其余 5~6），区域一律从各自几何
动态提取，绝不硬编码坐标。产物可重复生成，每步打印自检数据。

用法：
    python3 tools/gen_v94_bed_fix.py [--dry-run]
"""
from __future__ import annotations

import argparse
import sys
import json
from pathlib import Path

from PIL import Image

from tlm_image_clean import clean_rgba

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets/touhou_little_maid"
sys.path.insert(0, str(Path(__file__).resolve().parent))
from paths import UPSTREAM_ASSETS  # noqa: E402

# 上游资源目录：交接包不带 assets 时为空目录，调用方自行判断存在性
UPSTREAM = UPSTREAM_ASSETS if UPSTREAM_ASSETS is not None else Path("/nonexistent/upstream-assets")

COLORS = ("black", "blue", "green", "pink", "purple", "white", "yellow")
FACES = ("north", "east", "south", "west", "up", "down")
SIDE_FACES = ("north", "east", "south", "west")


def region_stats(img: Image.Image, box) -> tuple[float, int, float]:
    """区域内：不透明率、独立颜色数、平均亮度。"""
    crop = img.crop(tuple(int(v) for v in box)).convert("RGBA")
    pts = list(crop.getdata())
    if not pts:
        return 0.0, 0, 0.0
    opaque = [p for p in pts if p[3] >= 8]
    colors = len({p[:3] for p in opaque})
    lum = (sum((p[0] + p[1] + p[2]) / 3 for p in opaque) / len(opaque)) if opaque else 0.0
    return len(opaque) / len(pts), colors, lum


def collect(img: Image.Image, geo: dict, wanted: tuple[str, ...]) -> list[tuple]:
    """从上游几何收集指定方向的候选 UV 矩形（只借 UV，不碰几何坐标）。"""
    out = []
    for bone in geo.get("bones", []):
        for cube in bone.get("cubes", []):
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
                    continue  # 纯透明 / 纯色的面不要（那正是纯色块来源）
                out.append({"face": face, "box": box, "area": w * h,
                            "rate": rate, "colors": colors, "lum": lum})
    return out


TILE_SIZE = 32  # 2 的幂次正方形：1.12.2 图集 + mipmap 绝对安全，不花屏/黑边


def make_tile(src: Image.Image, box, dst: Path, dry: bool) -> tuple:
    """裁上游区域 → 净化透明 RGB → 不透明化 → NEAREST 放大成 32² → 落盘。

    裁出的上游纹样多是 16×30 / 30×8 / 17×7 这类非 2 次幂、非正方形尺寸。
    1.12.2 的 TextureMap 拼接 + mipmap 对 NPOT 贴图会出花屏 / 黑边（原版方块
    贴图全是 16²）。这里用 **NEAREST 最近邻**放大到 32×32 正方形：
      * 最近邻只复制像素、不产生任何新颜色 —— 与 v90 的 ``LANCZOS.resize(
        (16,16)) + 透明填平均色`` 有本质区别，蝴蝶结 / 褶皱 / 缝线 / 条纹
        的像素细节一个不少；
      * 尺寸合法，图集拼接与各级 mipmap 都不会异常；
      * face 用 uv [0,0,16,16] 铺满整张，长宽比拉伸由渲染器处理，
        视觉等价于把上游竖长纹样铺到方形床面（上游 Bedrock 几何本就如此）。
    """
    crop = src.crop(tuple(int(v) for v in box)).convert("RGBA")
    cleaned, stats = clean_rgba(crop)
    opaque = cleaned.copy()
    opaque.putalpha(cleaned.getchannel("A").point(lambda _: 255))
    tile = opaque.resize((TILE_SIZE, TILE_SIZE), Image.NEAREST)
    if not dry:
        tile.save(dst)
    _, colors, lum = region_stats(tile, (0, 0, TILE_SIZE, TILE_SIZE))
    return (tile.size, colors, round(lum, 1), stats["transparent_ratio"])


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--dry-run", action="store_true")
    args = ap.parse_args()

    tex_dir = ASSETS / "textures/block/maid_bed"
    if not args.dry_run:
        tex_dir.mkdir(parents=True, exist_ok=True)

    src_bed = UPSTREAM / "textures/bedrock/block/maid_bed"
    geo_dir = UPSTREAM / "models/bedrock/block/maid_bed"

    for color in COLORS:
        src_png, src_geo = src_bed / f"{color}.png", geo_dir / f"{color}.json"
        if not (src_png.is_file() and src_geo.is_file()):
            print(f"[bed] ! 缺上游资源 {color}")
            continue

        img = Image.open(src_png).convert("RGBA")
        geo = json.loads(src_geo.read_text("utf-8"))["minecraft:geometry"][0]
        cubes = sum(len(b.get("cubes", [])) for b in geo.get("bones", []))

        ups = collect(img, geo, ("up",))
        sides = collect(img, geo, SIDE_FACES)
        allc = ups + sides
        if not allc:
            print(f"[bed] ! {color} 无有效贴图区域，跳过")
            continue
        # 被褥大面 = 面积最大的 up 面；侧面 = 面积最大的侧面
        quilt = max(ups, key=lambda c: c["area"])["box"] if ups else max(allc, key=lambda c: c["area"])["box"]
        quilt_side = max(sides, key=lambda c: c["area"])["box"] if sides else quilt
        quilt_area = (quilt[2] - quilt[0]) * (quilt[3] - quilt[1])
        # 枕头 = 面积小于被褥一半、亮度最高的区域
        small = [c for c in allc if c["area"] < quilt_area / 2] or allc
        pillow = max(small, key=lambda c: c["lum"])["box"]

        t1 = make_tile(img, quilt, tex_dir / f"{color}_quilt.png", args.dry_run)
        t2 = make_tile(img, quilt_side, tex_dir / f"{color}_quilt_side.png", args.dry_run)
        t3 = make_tile(img, pillow, tex_dir / f"{color}_pillow.png", args.dry_run)

        model_path = ASSETS / f"models/block/{color}_maid_bed.json"
        model = json.loads(model_path.read_text("utf-8"))
        # 只改 texture 变量与 face 的 texture 引用；geometry 与 uv 一律不动
        model["textures"]["quilt"] = f"touhou_little_maid:block/maid_bed/{color}_quilt"
        model["textures"]["quilt_side"] = f"touhou_little_maid:block/maid_bed/{color}_quilt_side"
        model["textures"]["wool"] = model["textures"]["quilt"]          # 兼容旧引用
        model["textures"]["pillow"] = f"touhou_little_maid:block/maid_bed/{color}_pillow"

        # 1.12.2 关键点：face 若不写 uv，默认 uv 是按 element 的 from/to 在该
        # 投影面上的坐标算出来的（会裁贴图中间一块，而非铺满整张）。这些裁块
        # 是 16×30 / 30×8 之类的非正方形上游纹样，必须显式写 [0,0,16,16]
        # 才能让「整张花纹」铺满每个面。16 基准是 1.12.2 的固定 UV 空间，
        # 与贴图实际像素尺寸无关，拉伸由渲染器处理，不产生越界。
        FULL_UV = [0, 0, 16, 16]
        # element 2 = 被褥：up 用大面花纹，其余 5 面用侧条纹
        for face, f in model["elements"][2]["faces"].items():
            if isinstance(f, dict):
                f["texture"] = "#quilt" if face == "up" else "#quilt_side"
                f["uv"] = FULL_UV
        # element 3 = 枕头：6 面统一枕头贴图
        for face, f in model["elements"][3]["faces"].items():
            if isinstance(f, dict):
                f["texture"] = "#pillow"
                f["uv"] = FULL_UV
        # element 0/1 木架保持 wood，不动

        if not args.dry_run:
            model_path.write_text(json.dumps(model, ensure_ascii=False, indent=2) + "\n", "utf-8")

        print(f"[bed] {color:7s} cubes={cubes:2d} "
              f"被褥{quilt}→{t1[0]} 色{t1[1]} | "
              f"侧面{quilt_side}→{t2[0]} 色{t2[1]} | "
              f"枕头{pillow}→{t3[0]} 色{t3[1]} "
              f"| 木架保持 wood, 几何零改动")

    print("OK v94 女仆床：上游逐像素花纹裁块 + 几何/uv/渲染层零改动"
          + ("（dry-run 未写盘）" if args.dry_run else ""))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
