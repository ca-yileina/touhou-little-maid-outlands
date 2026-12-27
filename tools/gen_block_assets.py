#!/usr/bin/env python3
"""生成娱乐方块与女仆床的 1.12.2 资源（blockstate / 模型 / 物品模型 / 本地化）。

为什么方块本体用简化几何
------------------------
26.1 的这些方块是 **BlockEntityRenderer + GeckoLib bedrock 模型** 渲染的，
`textures/bedrock/block/*.png` 是 256×256 的 **UV 展开图**（书架 249 个 bone、
键盘 30+ 个 cube），直接贴到 1.12.2 的方块面上会完全花掉。

把 bedrock 模型转成 1.12.2 的 JSON 模型也不可行：1.12.2 的 element 只支持
单轴、±22.5° 倍数的旋转，而 bedrock 那边是任意轴任意角度 + 父子骨骼链。

所以方块本体做的是「形状简化、贴图用原版」：
  - 碰撞箱与坐垫位置严格照上游 VoxelShape（这部分进游戏能直接验证）
  - 外观是等价的简化几何，颜色对得上，但**不是**像素级还原

※ 1.12.2 关键坑：模型 JSON 里不带 namespace 的贴图路径会解析到 **mod 自己的
  domain**（assets/touhou_little_maid/textures/...），不是 minecraft 的。
  所以原版贴图必须写成 `minecraft:blocks/xxx`，否则方块整体紫黑。

为什么方块物品用上游 2D 图标
--------------------------
上游 26.1.2 对这 10 个方块的 **物品形态全部用 `item/generated` + 2D 图标**
（assets/touhou_little_maid/models/item/<id>.json 里 layer0 = item/<id>）。
早期本脚本给它们套了 `parent: touhou_little_maid:block/<id>` 的 3D 方块模型，
既和上游不一致，又因为方块模型贴图缺失而在物品栏里显示成紫黑格。
现在改为零改写直拷上游的 2D 图标、动画 mcmeta 与物品模型，与上游一致。
"""
from __future__ import annotations

import json
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "src/main/resources/assets/touhou_little_maid"

UPSTREAM = Path("/workspace/tlm-26.1.2-sources/extracted/assets/touhou_little_maid")
UP_ITEM_TEXTURES = UPSTREAM / "textures/item"
UP_ITEM_MODELS = UPSTREAM / "models/item"

# 原版 1.12.2 贴图，必须显式带 minecraft: namespace
BEDS = {
    "pink": "minecraft:blocks/wool_colored_pink",
    "white": "minecraft:blocks/wool_colored_white",
    "black": "minecraft:blocks/wool_colored_black",
    "yellow": "minecraft:blocks/wool_colored_yellow",
    "blue": "minecraft:blocks/wool_colored_blue",
    "green": "minecraft:blocks/wool_colored_green",
    "purple": "minecraft:blocks/wool_colored_purple",
}

# 方块名 -> 中文名
NAMES_ZH = {
    "bookshelf": "书架",
    "keyboard": "电子琴",
    "computer": "电脑",
    "pink_maid_bed": "粉色女仆床",
    "white_maid_bed": "白色女仆床",
    "black_maid_bed": "黑色女仆床",
    "yellow_maid_bed": "黄色女仆床",
    "blue_maid_bed": "蓝色女仆床",
    "green_maid_bed": "绿色女仆床",
    "purple_maid_bed": "紫色女仆床",
}

NAMES_EN = {
    "bookshelf": "Bookshelf",
    "keyboard": "Keyboard",
    "computer": "Computer",
    "pink_maid_bed": "Pink Maid Bed",
    "white_maid_bed": "White Maid Bed",
    "black_maid_bed": "Black Maid Bed",
    "yellow_maid_bed": "Yellow Maid Bed",
    "blue_maid_bed": "Blue Maid Bed",
    "green_maid_bed": "Green Maid Bed",
    "purple_maid_bed": "Purple Maid Bed",
}

FACING_VARIANTS = {
    "north": 0,
    "east": 90,
    "south": 180,
    "west": 270,
}


def cube(fr, to, tex, top=None, bottom=None) -> dict:
    """一个立方体 element。tex 是贴图变量名，top/bottom 可单独覆盖。"""
    def face(t: str) -> dict:
        return {"texture": t}

    return {
        "from": fr,
        "to": to,
        "faces": {
            "down": face(bottom or tex),
            "up": face(top or tex),
            "north": face(tex),
            "south": face(tex),
            "west": face(tex),
            "east": face(tex),
        },
    }


def bed_model(color: str, wool: str) -> dict:
    return {
        "textures": {
            "particle": wool,
            "wood": "minecraft:blocks/planks_oak",
            "wool": wool,
        },
        "elements": [
            # 床架：4 像素高的木框，与上游 9 像素总高对应
            cube([0, 0, 0], [16, 4, 16], "wood"),
            # 床垫：从 4 到 9 像素，四周略缩进，看起来有厚度
            cube([1, 4, 1], [15, 9, 15], "wool"),
        ],
    }


def bookshelf_model() -> dict:
    return {
        "textures": {
            "particle": "minecraft:blocks/bookshelf",
            "all": "minecraft:blocks/bookshelf",
        },
        "elements": [cube([1, 0, 1], [15, 5, 15], "all")],
    }


def keyboard_model() -> dict:
    return {
        "textures": {
            "particle": "minecraft:blocks/wool_colored_black",
            "body": "minecraft:blocks/wool_colored_black",
            "keys": "minecraft:blocks/coal_block",
        },
        "elements": [
            # 底座 8×8，与上游碰撞箱一致
            cube([4, 0, 4], [12, 2, 12], "body"),
            # 键区：略小一圈的上层，用煤块做深色键盘质感
            cube([4.5, 2, 4.5], [11.5, 2.8, 11.5], "keys"),
            # 后仰的「屏幕」细条
            cube([4, 2, 4], [12, 10, 4.5], "body"),
        ],
    }


def computer_model() -> dict:
    return {
        "textures": {
            "particle": "minecraft:blocks/iron_block",
            "body": "minecraft:blocks/iron_block",
            "screen": "minecraft:blocks/lapis_block",
        },
        "elements": [
            # 底座
            cube([0, 0, 0], [16, 3, 16], "body"),
            # 立柱
            cube([6, 3, 6], [10, 9, 10], "body"),
            # 屏幕（正面朝 north）
            cube([1, 9, 1], [15, 12, 15], "body", top="screen"),
            # 顶盖
            cube([0, 12, 0], [16, 14, 16], "body"),
        ],
    }


def blockstate(model_ref: str) -> dict:
    # 键必须是 "facing=north" 这种「属性=值」形式。
    # 只写 "north" 的话，1.12.2 认不出来，方块会直接渲染成紫黑格。
    # model 值不带 "block/"：1.12.2 的 ModelLoader 会自动补 "models/block/" 前缀。
    return {
        "variants": {
            f"facing={name}": ({"model": model_ref} if rot == 0 else {"model": model_ref, "y": rot})
            for name, rot in FACING_VARIANTS.items()
        }
    }


def sync_block_item_icon(block_id: str) -> int:
    """方块物品形态：零改写直拷上游 26.1.2 的 2D 图标 / 动画 mcmeta / 物品模型。

    返回写出的文件数。上游缺失时抛错，不静默生成占位图（避免又出现紫黑格）。
    """
    png = UP_ITEM_TEXTURES / f"{block_id}.png"
    if not png.exists():
        raise SystemExit(f"上游缺少方块物品图标：{png}")
    out_dir = RES / "textures/item"
    out_dir.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(png, out_dir / f"{block_id}.png")
    count = 1

    mcmeta = UP_ITEM_TEXTURES / f"{block_id}.png.mcmeta"
    if mcmeta.exists():
        shutil.copyfile(mcmeta, out_dir / f"{block_id}.png.mcmeta")
        count += 1

    up_model = UP_ITEM_MODELS / f"{block_id}.json"
    out_model = RES / "models/item" / f"{block_id}.json"
    if up_model.exists():
        data = json.loads(up_model.read_text(encoding="utf-8"))
        # 只接受上游的 2D 图标模型；3D / 手持模型留给方块本体
        if data.get("parent") != "item/generated":
            data = {"parent": "item/generated",
                    "textures": {"layer0": f"touhou_little_maid:item/{block_id}"}}
    else:
        data = {"parent": "item/generated",
                "textures": {"layer0": f"touhou_little_maid:item/{block_id}"}}
    write_json(out_model, data)
    count += 1
    return count


def write_json(path: Path, data: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def append_lang(fname: str, entries: dict[str, str]) -> int:
    path = RES / "lang" / fname
    lines = path.read_text(encoding="utf-8").splitlines() if path.exists() else []
    existing = {ln.split("=", 1)[0] for ln in lines if "=" in ln}
    added = [f"{k}={v}" for k, v in entries.items() if k not in existing]
    if added:
        path.write_text("\n".join(lines + added) + "\n", encoding="utf-8")
    return len(added)


def main() -> int:
    models = RES / "models" / "block"
    states = RES / "blockstates"

    written = 0
    icons = 0

    # 1) 三个娱乐方块
    for block_id, model in (
        ("bookshelf", bookshelf_model()),
        ("keyboard", keyboard_model()),
        ("computer", computer_model()),
    ):
        write_json(models / f"{block_id}.json", model)
        write_json(states / f"{block_id}.json",
                   blockstate(f"touhou_little_maid:{block_id}"))
        icons += sync_block_item_icon(block_id)
        written += 2

    # 2) 7 色女仆床
    for color, wool in BEDS.items():
        block_id = f"{color}_maid_bed"
        write_json(models / f"{block_id}.json", bed_model(color, wool))
        write_json(states / f"{block_id}.json",
                   blockstate(f"touhou_little_maid:{block_id}"))
        icons += sync_block_item_icon(block_id)
        written += 2

    # 3) 本地化：方块名走 tile.* 键（1.12.2 的 Block#getLocalizedName 拼的是这个）
    zh = {f"tile.touhou_little_maid.{k}.name": v for k, v in NAMES_ZH.items()}
    en = {f"tile.touhou_little_maid.{k}.name": v for k, v in NAMES_EN.items()}
    zh_added = append_lang("zh_cn.lang", zh)
    en_added = append_lang("en_us.lang", en)

    print(f"写出 {written} 个方块资源，另同步 {icons} 个上游物品图标/模型/mcmeta 文件")
    print(f"本地化：zh_cn 追加 {zh_added} 行，en_us 追加 {en_added} 行")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
