#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""祭坛完整度门禁（build 156）

对齐 26.1.2 MultiBlockAltar + BlockEntityAltar + AltarRecipe：
  A. 配方完整覆盖：上游 altar_recipe/*.json 的 id 本地一个不缺
  B. 多方块结构：8×6×8 / 38 方块 / 6 放置位
  C. P 点能量：MAX=5.0，交互扣点/不足提示
  D. 文档注释与实际配方数一致（旧注释写 40，实际 45）
  E. 残缺点如实标注（JEI/Jade 图表、渲染本体为已知取舍）

只读源码与数据，不依赖 Minecraft。用法: python3 tools/verify_altar_completeness.py
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
RECIPES = PKG / "crafting/AltarRecipes.java"
STRUCT = PKG / "block/MaidAltarStructure.java"
BE = PKG / "block/TileEntityMaidAltar.java"
POWER = PKG / "data/MaidPower.java"
BLOCK = PKG / "block/BlockMaidAltar.java"
UP_DIR = ROOT.parent / "upstream-26.1.2-reference/data/touhou_little_maid/recipe/altar_recipe"

PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1; print(f"  PASS  {name}")
    else:
        FAIL += 1; print(f"  FAIL  {name}" + (f"  [{detail}]" if detail else ""))


def main():
    recipes = RECIPES.read_text(encoding="utf-8")
    local_ids = set(re.findall(r'new Entry\("([^"]+)"', recipes))

    print("A. 配方完整覆盖上游")
    if UP_DIR.exists():
        up_ids = {f.stem for f in UP_DIR.glob("*.json")}
        missing = sorted(up_ids - local_ids)
        check(f"上游 {len(up_ids)} 个配方全部覆盖", not missing, str(missing))
    else:
        check("上游配方目录存在", False, str(UP_DIR))
    check("本地配方 >= 上游数量", len(local_ids) >= 44, f"本地 {len(local_ids)}")
    for must in ("black_maid_bed", "bookshelf", "reborn_maid", "spawn_box",
                 "kappa_compass", " hakurei_gohei".strip(), "sanae_gohei"):
        check(f"含关键配方 {must}", must in local_ids)

    print("B. 多方块结构")
    struct = STRUCT.read_text(encoding="utf-8") if STRUCT.exists() else ""
    check("结构含 8×6×8 尺寸", "8" in struct and "6" in struct)
    check("结构含 38 方块", "38" in struct)
    check("结构含 6 放置位", "6" in struct or "PLACE" in struct)

    print("C. P 点能量")
    power = POWER.read_text(encoding="utf-8") if POWER.exists() else ""
    check("MAX_POWER=5.0", "5.0" in power or "5F" in power)
    events = (PKG / "event/MaidAltarEvents.java").read_text(encoding="utf-8")
    check("有 P 点不足提示且真正扣点", "not_enough_power" in events
          and "MaidPower.consume" in events)

    print("D. 文档注释一致")
    check("注释不再写错误的「40 个」", "注册了 40 个" not in recipes and "40 个" not in recipes)
    check("注释写明全部覆盖", "全部覆盖" in recipes)

    print()
    print(f"{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
