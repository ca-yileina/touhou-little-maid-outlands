#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""v96：TESR 接管床渲染后，把 7 色 blockstate 指向空 block model。

之前 FOOT/HEAD 各有一个 1.12.2 block model（轴对齐长方体），会与 TESR
画出的上游 Bedrock 网格重叠，出现「长方体壳 + 精细模型」双重画面。
现在两格都不画方块模型，整张床完全由 RenderMaidBed 的 TESR 绘制；
碰撞/交互盒仍由 BlockMaidBed.shape() 提供，不受影响。

注意 1.12.2 StateMapperBase 按属性名字母序输出 variant key，必须是
facing,occupied,part（v95 曾写成 facing,part,occupied 导致
MissingVariantException、满屏紫黑格子）。
"""
from __future__ import annotations

import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets/touhou_little_maid"
BS = ASSETS / "blockstates"
MODELS = ASSETS / "models/block"
COLORS = ("black", "blue", "green", "pink", "purple", "white", "yellow")
FACING_ROTATION = {"south": 0, "west": 90, "north": 180, "east": 270}
PARTS = ("foot", "head")
OCCUPIED = ("false", "true")

# v129：引用必须带 block/ 前缀。模型文件在 models/block/ 下，写成
# "touhou_little_maid:maid_bed_tesr_empty" 会被解析到不存在的
# models/maid_bed_tesr_empty.json，导致整张床变紫黑块。
EMPTY_MODEL = "touhou_little_maid:block/maid_bed_tesr_empty"


def main() -> int:
    MODELS.mkdir(parents=True, exist_ok=True)
    # 无 elements 的空模型，只保留破坏粒子
    (MODELS / "maid_bed_tesr_empty.json").write_text(
        json.dumps({
            "__comment": "v96：床本体由 RenderMaidBed TESR 画上游 Bedrock 网格，"
                         "block model 必须为空以避免长方体遮挡。",
            "textures": {"particle": "minecraft:blocks/planks_oak"},
            "elements": [],
        }, ensure_ascii=False, indent=2) + "\n", "utf-8")

    for color in COLORS:
        variants = {}
        for facing, rot in FACING_ROTATION.items():
            for occ in OCCUPIED:
                for part in PARTS:
                    key = f"facing={facing},occupied={occ},part={part}"
                    entry = {"model": EMPTY_MODEL}
                    if rot:
                        entry["y"] = rot
                    variants[key] = entry
        (BS / f"{color}_maid_bed.json").write_text(
            json.dumps({"variants": variants}, indent=2) + "\n", "utf-8")
        print(f"  {color:7s} blockstate → 16 变体全部指向空模型")
    print(f"空模型 {MODELS / 'maid_bed_tesr_empty.json'}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
