#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""从 AltarRecipes.ALL 生成 Patchouli 1.12.2 可显示的祭坛配方索引条目。

上游 26.1.2 用自定义页面类型 `altar_recipe` + `AltarRecipeComponent` 显示祭坛配方，
1.12.2 若照搬需要把 Patchouli 变成编译期硬依赖。这里改用内建 `spotlight` 页面
（原手册里已有同类页面），按配方 id 设 anchor，再由索引页用 `$(l:...#id)` 链接过去。

用法: python3 tools/gen_altar_book.py
只写 zh_cn/en_us 的 overview/altar_recipes.json，可重复执行、输出确定。
"""

from __future__ import annotations

import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/crafting/AltarRecipes.java"
BOOK = ROOT / "src/main/resources/assets/touhou_little_maid/patchouli_books/memorizable_gensokyo"

# 1.12.2 注册名（标准原版方块/物品 + 本模组物品）
BLOCKS = {
    "CARPET": "minecraft:carpet", "CHEST": "minecraft:chest", "GLASS_PANE": "minecraft:glass_pane",
    "HAY_BLOCK": "minecraft:hay_block", "HOPPER": "minecraft:hopper", "LEVER": "minecraft:lever",
    "NOTEBLOCK": "minecraft:noteblock", "OBSIDIAN": "minecraft:obsidian",
    "PLANKS": "minecraft:planks", "QUARTZ_BLOCK": "minecraft:quartz_block",
    "STONE": "minecraft:stone", "WOOL": "minecraft:wool",
}
ITEMS = {
    "BLAZE_POWDER": "minecraft:blaze_powder", "BOOK": "minecraft:book",
    "CLAY_BALL": "minecraft:clay_ball", "COAL": "minecraft:coal",
    "COOKED_FISH": "minecraft:cooked_fish", "DIAMOND": "minecraft:diamond",
    "DYE": "minecraft:dye", "EMERALD": "minecraft:emerald",
    "ENDER_EYE": "minecraft:ender_eye", "ENDER_PEARL": "minecraft:ender_pearl",
    "FEATHER": "minecraft:feather", "FISH": "minecraft:fish",
    "GOLD_INGOT": "minecraft:gold_ingot", "GOLD_NUGGET": "minecraft:gold_nugget",
    "GUNPOWDER": "minecraft:gunpowder", "IRON_INGOT": "minecraft:iron_ingot",
    "NETHER_WART": "minecraft:nether_wart", "PAPER": "minecraft:paper",
    "REDSTONE": "minecraft:redstone", "REEDS": "minecraft:reeds",
    "SHIELD": "minecraft:shield", "STICK": "minecraft:stick", "SUGAR": "minecraft:sugar",
}
MAID_ITEMS = {"FILM": "touhou_little_maid:film"}
DYE_NAMES = {
    0: "minecraft:dye:0", 1: "minecraft:dye:1", 2: "minecraft:dye:2", 3: "minecraft:dye:3",
    4: "minecraft:dye:4", 5: "minecraft:dye:5", 6: "minecraft:dye:6", 7: "minecraft:dye:7",
    8: "minecraft:dye:8", 9: "minecraft:dye:9", 10: "minecraft:dye:10", 11: "minecraft:dye:11",
    12: "minecraft:dye:12", 13: "minecraft:dye:13", 14: "minecraft:dye:14", 15: "minecraft:dye:15",
}
WOOL_NAMES = {
    0: "minecraft:wool:0", 1: "minecraft:wool:1", 2: "minecraft:wool:2", 3: "minecraft:wool:3",
    4: "minecraft:wool:4", 5: "minecraft:wool:5", 6: "minecraft:wool:6", 7: "minecraft:wool:7",
    8: "minecraft:wool:8", 9: "minecraft:wool:9", 10: "minecraft:wool:10", 11: "minecraft:wool:11",
    12: "minecraft:wool:12", 13: "minecraft:wool:13", 14: "minecraft:wool:14", 15: "minecraft:wool:15",
}


def display_stack(expr: str) -> str | None:
    """把 new ItemStack(Blocks.PLANKS, 1, 32767) 这类表达式翻成 1.12.2 物品 id。"""
    m = re.fullmatch(r"new ItemStack\((Blocks|Items|MaidItems)\.(\w+)(?:, 1, (\d+))?\)", expr.strip())
    if not m:
        return None
    owner, name, meta = m.group(1), m.group(2), int(m.group(3)) if m.group(3) else None
    if owner == "Blocks":
        base = BLOCKS.get(name)
        if base == "minecraft:wool" and meta in WOOL_NAMES:
            return WOOL_NAMES[meta]
        return base
    if owner == "Items":
        base = ITEMS.get(name)
        if base == "minecraft:dye" and meta in DYE_NAMES:
            return DYE_NAMES[meta]
        return base
    return MAID_ITEMS.get(name)


def parse_ingredient(line: str) -> str:
    """从单行 Ing.item(...) / Ing.ore(...) 中取 1.12.2 可读材料名。"""
    m_item = re.search(r'Ing\.item\((new ItemStack\([^)]*\)),\s*"([^"]+)"\)', line)
    if m_item:
        return display_stack(m_item.group(1)) or m_item.group(2).removeprefix("#")
    m_ore = re.search(
        r'Ing\.ore\("[^"]+",\s*new String\[\]\{([^}]*)\},\s*'
        r'new ItemStack\[\]\{(.*)\}\)', line)
    if m_ore:
        fallbacks = re.findall(r'new ItemStack\([^)]*\)', m_ore.group(2))
        ids = [display_stack(x) for x in fallbacks]
        ids = [x for x in ids if x]
        raw_ores = m_ore.group(1).strip()
        ore = raw_ores.split(",")[0].strip().strip('"')
        if not ids:
            return f"ore:{ore}"
        # 多兜底（如鱼/熟鱼、多种木板）取第一项为主展示，其余作为备选附在后面
        primary = ids[0]
        rest = ",".join(ids[1:])
        label = f"ore:{ore},{primary}"
        return f"{label}（备选 {rest}）" if rest else label
    return "minecraft:book"


def parse_recipes() -> list[dict]:
    text = SRC.read_text(encoding="utf-8")
    start = text.index("public static final List<Entry> ALL = List.of(")
    body = text[start:].split(");", 1)[0]
    recipes = []
    chunks = re.split(r'(?=            new Entry\(")', body)
    for chunk in chunks:
        head = re.search(r'new Entry\("([^"]+)",\s*([\d.]+)f?,\s*"([^"]+)",\s*"([^"]+)"', chunk)
        if not head:
            continue
        ing_list = [parse_ingredient(line) for line in chunk.splitlines() if "Ing." in line]
        recipes.append({
            "id": head.group(1),
            "power": float(head.group(2)),
            "resultId": head.group(3),
            "entity": head.group(4),
            "ingredients": ing_list,
        })
    recipes.sort(key=lambda r: r["id"])
    return recipes


def result_item(r: dict) -> str:
    if r["id"] == "spawn_lightning_bolt":
        return "touhou_little_maid:power_point"
    if r["entity"] == "touhou_little_maid:maid":
        return "touhou_little_maid:maid_spawn_egg"
    return "touhou_little_maid:" + r["resultId"]


def result_title(r: dict, lang: str) -> str:
    if r["id"] == "spawn_box":
        return "召唤女仆" if lang == "zh_cn" else "Summon Maid"
    if r["id"] == "reborn_maid":
        return "复活女仆" if lang == "zh_cn" else "Revive Maid"
    if r["id"] == "spawn_lightning_bolt":
        return "生成闪电" if lang == "zh_cn" else "Summon Lightning"
    return r["resultId"]


def build_entry(recipes: list[dict], lang: str) -> dict:
    zh = lang == "zh_cn"
    pages = []
    chunks = [recipes[i:i + 15] for i in range(0, len(recipes), 15)]
    for ci, chunk in enumerate(chunks):
        lines = (
            ["祭坛配方索引（共 %d 条）" % len(recipes)] if zh
            else ["Altar Recipe Index (%d recipes)" % len(recipes)]
        )
        if ci == 0:
            lines.append(
                "点击配方名可跳到对应材料页；游戏内也可输入 /tlm altar recipes 分页查看，"
                "/tlm altar recipe <id> 查询 1.12.2 材料。" if zh else
                "Click a recipe name to jump to its ingredients; in-game use /tlm altar recipes "
                "to list them or /tlm altar recipe <id> for 1.12.2 item names."
            )
        lines.append("$(br2)" + "$(br2)".join(
            "$(li)$(l:overview/altar_recipes#%s)%s$()" % (r["id"], result_title(r, lang))
            + ("（%s）" % r["id"] if zh and result_title(r, lang) != r["id"] else "")
            for r in chunk))
        pages.append({"type": "text", "text": "".join(lines)})
    for r in recipes:
        cost = "消耗：%.2f Power" % r["power"] if zh else "Power: %.2f" % r["power"]
        text = cost + "$(br2)" + "$(br2)".join("$(li)" + ing for ing in r["ingredients"])
        pages.append({
            "type": "spotlight",
            "item": result_item(r),
            "title": result_title(r, lang),
            "anchor": r["id"],
            "text": text,
        })
    return {
        "sortnum": 5,
        "name": "祭坛配方索引" if zh else "Altar Recipe Index",
        "icon": "touhou_little_maid:power_point",
        "category": "overview",
        "pages": pages,
    }


def main() -> int:
    recipes = parse_recipes()
    assert len(recipes) == 45, f"预期 45 条祭坛配方，实际 {len(recipes)}"
    for lang in ("zh_cn", "en_us"):
        out = BOOK / lang / "entries/overview/altar_recipes.json"
        out.write_text(json.dumps(build_entry(recipes, lang), ensure_ascii=False, indent=2) + "\n",
                       encoding="utf-8")
        print(f"wrote {out} ({len(recipes)} recipes)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
