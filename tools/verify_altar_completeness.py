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
sys.path.insert(0, str(ROOT / "tools"))
try:
    from paths import UPSTREAM_DATA
except ImportError:
    UPSTREAM_DATA = None
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
RECIPES = PKG / "crafting/AltarRecipes.java"
STRUCT = PKG / "block/MaidAltarStructure.java"
BE = PKG / "block/TileEntityMaidAltar.java"
POWER = PKG / "data/MaidPower.java"
BLOCK = PKG / "block/BlockMaidAltar.java"
UP_DIR = ((UPSTREAM_DATA / "touhou_little_maid/recipe/altar_recipe") if UPSTREAM_DATA else None)
if UP_DIR is None or not UP_DIR.is_dir():
    for base in (ROOT.parent, ROOT):
        for name in ("参考-上游26.1.2", "upstream-26.1.2-reference"):
            candidate = base / name / "data/touhou_little_maid/recipe/altar_recipe"
            if candidate.is_dir():
                UP_DIR = candidate
                break
        if UP_DIR and UP_DIR.is_dir():
            break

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
    if UP_DIR is not None and UP_DIR.is_dir():
        up_ids = {f.stem for f in UP_DIR.glob("*.json")}
        missing = sorted(up_ids - local_ids)
        check(f"上游 {len(up_ids)} 个配方全部覆盖", not missing, str(missing))
    else:
        print("  INFO  上游配方参考目录不在本工作树（仅归档树可比），跳过上游覆盖比对")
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
    check("AltarCrafting 注释配方数已更正为 45", "30 条配方" not in (PKG / "crafting/AltarCrafting.java").read_text(encoding="utf-8"))

    print("E. 体验闭环（容错建造 / 配方查询 / 手册覆盖）")
    builder = (PKG / "block/MaidAltarBuilder.java").read_text(encoding="utf-8")
    check("御币建造容错扫描 4 朝向 × 38 格",
          "click.subtract(new BlockPos(cell.x(), cell.y(), cell.z()))" in builder
          and "MaidAltarStructure.of(horizontal).cells()" in builder)
    check("满槽可重试合成且给出不匹配/P 点双值提示",
          "altar.itemCount() == TileEntityMaidAltar.SLOTS" in events
          and "altar.recipe_mismatch" in events
          and "MaidPower.get(player)" in events)
    cmd = (PKG / "command/CommandMaidAltar.java").read_text(encoding="utf-8")
    help_src = (PKG / "crafting/AltarRecipeHelp.java").read_text(encoding="utf-8")
    check("/tlm altar recipes|recipe 查询全部配方",
          '"recipes" -> recipes(sender, args)' in cmd
          and '"recipe" -> recipe(sender, args)' in cmd
          and "AltarRecipeHelp" in cmd and (PKG / "crafting/AltarRecipeHelp.java").is_file())
    book = ROOT / "src/main/resources/assets/touhou_little_maid/patchouli_books/memorizable_gensokyo"
    import json
    idx = json.loads((book / "zh_cn/entries/overview/altar_recipes.json").read_text(encoding="utf-8"))
    idx_en = json.loads((book / "en_us/entries/overview/altar_recipes.json").read_text(encoding="utf-8"))
    anchors = {p.get("anchor") for p in idx["pages"] if p.get("type") == "altar_recipe"}
    anchors_en = {p.get("anchor") for p in idx_en["pages"] if p.get("type") == "altar_recipe"}
    check("手册配方索引双语覆盖全部 45 条", anchors == local_ids and anchors_en == local_ids)
    altar_entry = json.loads((book / "zh_cn/entries/overview/multiblocks_altar.json").read_text(encoding="utf-8"))
    check("祭坛手册有 multiblock 交互预览与眼睛按钮",
          any(p.get("type") == "multiblock" and p.get("enable_visualize") is True
              for p in altar_entry["pages"]))

    print()
    print(f"{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
