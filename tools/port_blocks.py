#!/usr/bin/env python3
"""移植 26.1.2 的三个「普通模型」方块：model_switcher / maid_beacon / scarecrow。

为什么只做这三个：上游 23 个方块里有 11 个在 1.12.2 侧缺失，其中 8 个
（statue / garage_kit / gomoku / cchess / wchess / shrine / snack_cabinet /
picnic_mat）的几何是 GeckoLib Bedrock 模型 + BlockEntityRenderer，
1.12.2 的 BakedModel 管线吃不下，硬塞只会得到紫黑棋盘。
这三个的模型是标准 JSON elements，可以 1:1 转换。

两个必须处理的坑：

1. **贴图保持原分辨率**。上游 maid_beacon / scarecrow 的贴图是 128×128、
   64×64（Blockbench 的 texture_size），模型 uv 是 0..16 的归一化值。
   1.12.2 的 uv 也按「16 = 整张贴图」解释，所以**原图直接放进去就是对的**；
   早期版本误以为要压成 16×16，结果整张图集被糊成色块、狐像变成花柱子。

2. **blockstate 变体必须写全**。1.12.2 的 BlockStateLoader 找不到变体时
   不会报错，只会渲染 missing model。BlockTwoHigh 带 facing + half 两个
   属性 = 8 个组合，全部列出来。
"""
from __future__ import annotations

import json
import shutil
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
UP = Path("/workspace/tlm-26.1.2-sources/extracted/assets/touhou_little_maid")
ASSETS = ROOT / "src/main/resources/assets/touhou_little_maid"

# 1.12.2 的 ModelBlock 不认识这些字段（1.21 新增），保留会被 Gson 忽略但也无意义
DROP_KEYS = {"render_type", "texture_size", "credit", "gui_light", "ambientocclusion"}

FACINGS = ["north", "south", "west", "east"]


def copy_texture(name: str, target_size: int = 0) -> tuple[int, int]:
    """按原分辨率复制贴图。

    这里<b>不能</b>降采样：1.12.2 的 FaceBakery 把模型里的 uv 值当成
    「以 16 为分母的归一化坐标」（{@code sprite.getInterpolatedU(u)} 内部是
    {@code minU + (maxU-minU) * u / 16}），所以 0..16 永远铺满整张贴图，
    与贴图实际像素数无关。上游 128×128 / 64×64 的 Blockbench 图集带着
    0..10.5 这类小数 uv，直接放原图才能逐像素还原；压到 16×16 只会把
    整个图集糊成一团色块。
    """
    src = UP / "textures" / "block" / name
    dst = ASSETS / "textures" / "block" / name
    dst.parent.mkdir(parents=True, exist_ok=True)
    im = Image.open(src).convert("RGBA")
    before = im.size
    if target_size and im.size != (target_size, target_size):
        im = im.resize((target_size, target_size), Image.LANCZOS)
    im.save(dst)
    return before, im.size


def clean_model(obj):
    """递归剔除 1.12.2 不认识的字段。"""
    if isinstance(obj, dict):
        return {k: clean_model(v) for k, v in obj.items() if k not in DROP_KEYS}
    if isinstance(obj, list):
        return [clean_model(v) for v in obj]
    return obj


def copy_model(name: str) -> None:
    src = UP / "models" / "block" / f"{name}.json"
    dst = ASSETS / "models" / "block" / f"{name}.json"
    dst.parent.mkdir(parents=True, exist_ok=True)
    data = clean_model(json.loads(src.read_text(encoding="utf-8")))
    dst.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def write_blockstate(name: str, variants: dict) -> None:
    dst = ASSETS / "blockstates" / f"{name}.json"
    dst.parent.mkdir(parents=True, exist_ok=True)
    dst.write_text(
        json.dumps({"variants": variants}, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )


def write_item_model(name: str, texture: str) -> None:
    dst = ASSETS / "models" / "item" / f"{name}.json"
    dst.parent.mkdir(parents=True, exist_ok=True)
    # 物品形态直接用方块模型，比一张平面图标更接近上游（上游也是 block item）
    dst.write_text(
        json.dumps({"parent": f"touhou_little_maid:block/{texture}"},
                   ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )


def main() -> None:
    print("== 贴图 ==")
    for tex in ("model_switcher_1.png", "model_switcher_2.png", "model_switcher_3.png"):
        before, after = copy_texture(tex)
        print(f"  {tex:24s} {before} -> {after}")
    for tex in ("maid_beacon.png", "scarecrow_lower.png", "scarecrow_upper.png"):
        before, after = copy_texture(tex)
        print(f"  {tex:24s} {before} -> {after}  (保持原分辨率)")

    print("\n== 方块模型 ==")
    for model in ("model_switcher", "maid_beacon_down", "maid_beacon_up",
                  "scarecrow_lower", "scarecrow_upper"):
        copy_model(model)
        print(f"  models/block/{model}.json")

    print("\n== blockstate ==")
    # 两个必须踩过的坑：
    #  (1) model 值<b>不能</b>带 `block/` 前缀。1.12.2 的 ModelResourceLocation 会
    #      自己补 `models/block/`，写成 `touhou_little_maid:block/xxx` 会解析成
    #      `models/block/block/xxx.json`，日志报 LoaderException、方块紫黑。
    #  (2) key 的属性顺序：1.12.2 的 ModelBlockDefinition 用 BlockState.toString()
    # 作为变体名，而 BlockStateContainer 按「构造时传入的属性顺序」拼接，
    # BlockTwoHigh 里是 {FACING, HALF} —— 所以必须写 facing=...,half=...
    # 反过来写会在日志里刷 MissingVariantException，方块显示成紫黑。
    write_blockstate("model_switcher", {
        f"facing={f}": {"model": "touhou_little_maid:model_switcher"}
        for f in FACINGS
    })
    print("  model_switcher.json (4 变体)")

    # maid_beacon：两格高，facing 不影响外观，只需 half
    write_blockstate("maid_beacon", {
        f"facing={f},half={h}":
            {"model": f"touhou_little_maid:maid_beacon_{'down' if h == 'lower' else 'up'}"}
        for h in ("lower", "upper") for f in FACINGS
    })
    print("  maid_beacon.json (8 变体)")

    # scarecrow：两格高 + 朝向（上半格跟随下半格朝向）
    rot = {"south": 0, "north": 180, "east": 270, "west": 90}
    variants = {}
    for h in ("lower", "upper"):
        for f in FACINGS:
            v = {"model": f"touhou_little_maid:scarecrow_{h}"}
            if rot[f]:
                v["y"] = rot[f]
            variants[f"facing={f},half={h}"] = v
    write_blockstate("scarecrow", variants)
    print("  scarecrow.json (8 变体)")

    print("\n== 物品模型 ==")
    write_item_model("model_switcher", "model_switcher")
    write_item_model("maid_beacon", "maid_beacon_down")
    write_item_model("scarecrow", "scarecrow_lower")
    for n in ("model_switcher", "maid_beacon", "scarecrow"):
        print(f"  models/item/{n}.json")


if __name__ == "__main__":
    main()
