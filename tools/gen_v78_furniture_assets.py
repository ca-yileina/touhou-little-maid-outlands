#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
生成 v78 三件家具的 1.12.2 资源（可重跑，追随上游换贴图时改这里即可）。

背景：v77 之前 garage_kit / picnic_basket / snack_cabinet 是
ItemBlockPlaceholder（右键只弹提示）。v78 把它们升级成真 BlockItem +
TileEntity 容器，但 1.12.2 需要一整套资源才能正常显示：
blockstates / models/block / textures/block / item 模型 / lang / recipe。

贴图取自 26.1.2 分发资源，统一缩放成 32×32 像素风（NEAREST）。
上游贴图是 GeckoLib 模型用的大图，直接拿来做 cube_all 会糊，缩放后更清楚。

用法：python3 tools/gen_v78_furniture_assets.py
"""

from __future__ import annotations

import json
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
MOD = "touhou_little_maid"
ASSETS = ROOT / "src/main/resources/assets" / MOD
UPSTREAM = Path("/workspace/tlm-26.1.2-sources/extracted/assets/touhou_little_maid/textures")

# id -> (上游贴图相对路径, 中文名, 英文名字, 容量)
FURNITURE = {
    "garage_kit": ("bedrock/block/statue_base.png", "手办展示台", "Maid Figurine Stand", 9),
    "picnic_basket": ("bedrock/block/picnic_mat.png", "野餐篮", "Picnic Basket", 9),
    "snack_cabinet": ("bedrock/block/snack_cabinet.png", "零食柜", "Snack Cabinet", 27),
}

RECIPES = {
    "garage_kit": [
        {"item": "minecraft:clay_ball"}, {"item": "minecraft:brick"},
        {"item": "minecraft:stone_slab", "data": 0},
    ],
    "picnic_basket": [
        {"item": "minecraft:chest"}, {"item": "minecraft:wool", "data": 4},
        {"item": "minecraft:planks", "data": 0},
    ],
    "snack_cabinet": [
        {"item": "minecraft:chest"}, {"item": "minecraft:planks", "data": 0},
        {"item": "minecraft:apple"},
    ],
}


def write_json(path: Path, data: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"  JSON  {path.relative_to(ROOT)}")


def main() -> None:
    print("生成 v78 家具资源")
    for item_id, (tex_rel, zh, en, capacity) in FURNITURE.items():
        # 1) 方块贴图：上游大图 → 32×32 像素风
        src = UPSTREAM / tex_rel
        if not src.exists():
            raise SystemExit(f"缺上游贴图：{src}")
        im = Image.open(src).convert("RGBA")
        im = im.resize((32, 32), Image.NEAREST)
        dst = ASSETS / "textures/block" / f"{item_id}.png"
        dst.parent.mkdir(parents=True, exist_ok=True)
        im.save(dst)
        print(f"  PNG   {dst.relative_to(ROOT)} (32x32, 容量 {capacity})")

        # 2) blockstates：1.12.2 无属性方块用 "normal"；
        #    model 不能写 block/ 前缀（Forge 会自动补，写了变成 block/block/）
        write_json(ASSETS / "blockstates" / f"{item_id}.json", {
            "variants": {"normal": {"model": f"{MOD}:{item_id}"}}
        })

        # 3) 方块模型：简单立方体，六面同贴图
        write_json(ASSETS / "models/block" / f"{item_id}.json", {
            "parent": "block/cube_all",
            "textures": {"all": f"{MOD}:block/{item_id}"}
        })

        # 4) 配方（生存模式也能拿到）
        write_json(ASSETS / "recipes" / f"{item_id}.json", {
            "type": "minecraft:crafting_shapeless",
            "ingredients": RECIPES[item_id],
            "result": {"item": f"{MOD}:{item_id}", "count": 1}
        })

    # 5) garage_kit 的 item 图标：早期用 statue_base（白色展台面）当图标，
    #    在物品栏里只是一块白框，看不出是"手办"。现改由 gen_item_icons_fix.py
    #    统一生成"红发女仆手办站在展台上"的 16x16 图标（单一数据源，避免脚本互相覆盖）。
    #    这里只负责 item 模型注册；贴图本身请用 python3 tools/gen_item_icons_fix.py 生成。
    write_json(ASSETS / "models/item/garage_kit.json", {
        "parent": "item/generated",
        "textures": {"layer0": f"{MOD}:item/garage_kit"}
    })

    # 6) lang：ItemBlock 的名字走 tile.<mod>.<id>.name
    for lang, names in (("zh_cn", {k: v[1] for k, v in FURNITURE.items()}),
                        ("en_us", {k: v[2] for k, v in FURNITURE.items()})):
        p = ASSETS / "lang" / f"{lang}.lang"
        text = p.read_text(encoding="utf-8")
        lines = ["", "# v78 家具储物方块"]
        for item_id, name in names.items():
            key = f"tile.{MOD}.{item_id}.name={name}"
            if key not in text:
                lines.append(key)
        storage = ("container.touhou_little_maid.storage=家具储物"
                   if lang == "zh_cn" else "container.touhou_little_maid.storage=Furniture Storage")
        if "container.touhou_little_maid.storage=" not in text:
            lines.append(storage)
        if len(lines) > 2:
            p.write_text(text.rstrip() + "\n" + "\n".join(lines) + "\n", encoding="utf-8")
            print(f"  LANG  {p.relative_to(ROOT)} 追加 {len(lines) - 2} 行")

    print("完成。请跑 tools/check_project_integrity.py --strict 复核。")


if __name__ == "__main__":
    main()
