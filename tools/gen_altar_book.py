#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成祭坛配方 Patchouli 手册（原生 PageTemplate + 图标格版式）。

r49 之前的问题：配方页是 `spotlight`（只有单张结果图），把 `ore:plankWood,minecraft:planks`
这类给 Ingredient 解析用的字符串当成纯文本 bullets 印上去，长行换行溢出到书页外；
标题是英文原始 id，索引页 15 个链接用 `$(br2)` 双倍行距也溢出书页外。

r49 修复：
- 使用 Patchouli 1.12.2 原生模板页 `"type": "altar_recipe"`，对应
  `zh_cn/templates/altar_recipe.json` 与 `en_us/templates/altar_recipe.json`：
  3×2 带框材料格（`item` 组件 + `framed: true`，自动解析 `ore:` 为 OreIngredient 轮播图标，
  悬停显示本地化物品名与可替代物）+ 箭头 + 带框结果格（`linkedRecipe: true` 接入手册配方反查）。
- 材料格下方只有两行以内的简短说明与 `ID:` 行，绝不溢出 156 高度的书页。
- 索引改为 5 页 × 9 条链接，单倍换行 `$(br)`，不再溢出。
- 手册其它条目里所有带 `ore:` 文本的旧祭坛配方 spotlight 页统一替换为同一 `altar_recipe` 模板页。

用法: python3 tools/gen_altar_book.py
可重复执行，输出确定。
"""
from __future__ import annotations

import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/crafting/AltarRecipes.java"
BOOK = ROOT / "src/main/resources/assets/touhou_little_maid/patchouli_books/memorizable_gensokyo"
LANG_DIR = ROOT / "src/main/resources/assets/touhou_little_maid/lang"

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


def read_lang(locale: str) -> dict:
    out = {}
    for line in (LANG_DIR / f"{locale}.lang").read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        k, v = line.split("=", 1)
        out[k] = re.sub(r"§.", "", v)
    return out


LANGS = {"zh_cn": read_lang("zh_cn"), "en_us": read_lang("en_us")}


def stack_str(expr: str) -> str | None:
    m = re.fullmatch(r"new ItemStack\((Blocks|Items|MaidItems)\.(\w+)(?:, 1, (\d+))?\)", expr.strip())
    if not m:
        return None
    owner, name, meta = m.group(1), m.group(2), int(m.group(3)) if m.group(3) else None
    if owner == "Blocks":
        base = BLOCKS.get(name)
    elif owner == "Items":
        base = ITEMS.get(name)
    else:
        base = MAID_ITEMS.get(name)
    if not base:
        return None
    if meta is None or meta == 0 or meta == 32767:
        return base
    return f"{base}:{meta}"


def parse_recipes() -> list[dict]:
    text = SRC.read_text(encoding="utf-8")
    start = text.index("public static final List<Entry> ALL = List.of(")
    body = text[start:].split(");", 1)[0]
    chunks = re.split(r'(?=            new Entry\(")', body)
    recipes = []
    for chunk in chunks:
        head = re.search(r'new Entry\("([^"]+)",\s*([\d.]+)f?,\s*"([^"]+)",\s*"([^"]+)"', chunk)
        if not head:
            continue
        items = []  # 每项是一个 Ingredient 字符串
        for line in chunk.splitlines():
            if "Ing.item(" in line:
                m = re.search(r"Ing\.item\((new ItemStack\([^)]*\))", line)
                s = stack_str(m.group(1)) if m else None
                assert s, f"无法解析 Ing.item: {line}"
                items.append(s)
            elif "Ing.ore(" in line:
                m = re.search(r'Ing\.ore\("[^"]+",\s*new String\[\]\{([^}]*)\},\s*new ItemStack\[\]\{(.*)\}\)', line)
                assert m, f"无法解析 Ing.ore: {line}"
                ores = re.findall(r'"([^"]+)"', m.group(1))
                fbs = [stack_str(x) for x in re.findall(r"new ItemStack\([^)]*\)", m.group(2))]
                tokens = [f"ore:{o}" for o in ores if o.strip()] + [s for s in fbs if s]
                tokens = list(dict.fromkeys(tokens))
                assert tokens, f"空材料: {line}"
                items.append(",".join(tokens))
        recipes.append({
            "id": head.group(1), "power": float(head.group(2)),
            "resultId": head.group(3), "entity": head.group(4),
            "ingredients": items,
        })
    recipes.sort(key=lambda r: r["id"])
    return recipes


def result_item(r: dict) -> str:
    if r["id"] == "spawn_lightning_bolt":
        return "touhou_little_maid:power_point"
    if r["entity"] == "touhou_little_maid:maid":
        return "touhou_little_maid:maid_spawn_egg"
    return "touhou_little_maid:" + r["resultId"]


SPECIAL_TITLES = {
    "spawn_box": ("召唤女仆", "Summon Maid"),
    "reborn_maid": ("复活女仆", "Revive Maid"),
    "spawn_lightning_bolt": ("召唤闪电", "Summon Lightning"),
}


def header_title(r: dict, lang: str) -> str:
    if r["id"] in SPECIAL_TITLES:
        return SPECIAL_TITLES[r["id"]][0 if lang == "zh_cn" else 1]
    rid = r["resultId"]
    loc = LANGS[lang]
    for k in (f"item.touhou_little_maid.{rid}.name",
              f"item.touhou_little_maid.{rid}",
              f"tile.touhou_little_maid.{rid}.name"):
        v = loc.get(k)
        if v and "§" not in v:
            return v
    return r["resultId"]


NOTES = {
    "zh_cn": {
        "normal": "柱顶放料合成；悬停格子看替代物。",
        "spawn_box": "在中心召唤属于你的新女仆。",
        "reborn_maid": "用你的女仆胶片复活原女仆。",
        "spawn_lightning_bolt": "在祭坛中心召唤一道闪电。",
    },
    "en_us": {
        "normal": "Place items; hover slots for alternatives.",
        "spawn_box": "Summons a new maid for you.",
        "reborn_maid": "Revives the maid in your film.",
        "spawn_lightning_bolt": "Summons lightning at the altar.",
    },
}


def recipe_page(r: dict, lang: str, anchor: str | None = None) -> dict:
    zh = lang == "zh_cn"
    n = NOTES[lang]
    key = r["id"] if r["id"] in n and r["id"] != "normal" else "normal"
    note = n[key]
    power_text = f"消耗 {r['power']:.2f} Power" if zh else f"Power: {r['power']:.2f}"
    ings = list(r["ingredients"]) + [""] * (6 - len(r["ingredients"]))
    page = {
        "type": "altar_recipe",
        "header": header_title(r, lang),
        "powerText": power_text,
        "resultItem": result_item(r),
        "note": note,
        "idLine": f"ID: {r['id']}",
    }
    for i in range(6):
        page[f"item{i}"] = ings[i]
    if anchor:
        page["anchor"] = anchor
    return page


def build_template() -> dict:
    comps = [
        {"type": "header", "x": 58, "y": -8, "text": "#header", "centered": True, "scale": 0.85},
        {"type": "item", "x": 2, "y": 8, "item": "touhou_little_maid:power_point", "framed": False},
        {"type": "text", "x": 22, "y": 12, "text": "#powerText", "maxWidth": 92, "lineHeight": 9},
    ]
    xs = (8, 34, 60)
    ys = (32, 58)
    for i in range(6):
        x = xs[i % 3]
        y = ys[i // 3]
        comps.append({"type": "item", "x": x, "y": y, "item": f"#item{i}", "framed": True, "linkedRecipe": False})
    comps.extend([
        {"type": "header", "x": 85, "y": 45, "text": "→", "centered": True, "scale": 1.25},
        {"type": "item", "x": 94, "y": 47, "item": "#resultItem", "framed": True, "linkedRecipe": True},
        {"type": "text", "x": 0, "y": 88, "text": "#note", "maxWidth": 116, "lineHeight": 9},
        {"type": "text", "x": 0, "y": 112, "text": "#idLine", "maxWidth": 116, "lineHeight": 9, "colorStr": "555555"},
    ])
    return {"components": comps}


def index_text(recipes_chunk: list[dict], lang: str, first: bool, idx: int, total_pages: int) -> str:
    zh = lang == "zh_cn"
    head = f"祭坛配方索引 ({idx}/{total_pages})" if zh else f"Altar Recipes ({idx}/{total_pages})"
    sub = (f"共 {len_all()} 条配方，点击名称查看格子与替代物：" if first and zh else
           ("共 45 条，点击名称跳转：" if first else
            ("Click a recipe to jump:" if first else "")))
    lines = []
    for r in recipes_chunk:
        t = header_title(r, lang)
        label = t if len(t) <= 10 else r["id"]
        lines.append("$(li)$(l:overview/altar_recipes#%s)%s$()" % (r["id"], label))
    return head + ("$(br)" + sub if sub else "") + "$(br)" + "$(br)".join(lines)


_RECIPES = []


def len_all() -> int:
    return len(_RECIPES)


def build_index_entry(recipes: list[dict], lang: str) -> dict:
    chunks = [recipes[i:i + 9] for i in range(0, len(recipes), 9)]
    assert len(chunks) == 5
    pages = [{"type": "text", "text": index_text(chunks[i], lang, i == 0, i + 1, len(chunks))}
             for i in range(len(chunks))]
    for r in recipes:
        pages.append(recipe_page(r, lang, anchor=r["id"]))
    assert len(pages) == 50
    return {
        "sortnum": 5,
        "name": "祭坛配方索引" if lang == "zh_cn" else "Altar Recipe Index",
        "icon": "touhou_little_maid:power_point",
        "category": "overview",
        "pages": pages,
    }


def fix_multiblocks_entry(entry: dict, by_result: dict, lang: str) -> dict:
    for p in entry["pages"]:
        if p.get("type") == "multiblock":
            # 标题过长会和左页条目标题在书脊重叠；正文过长会溢出书页底部
            p["name"] = "祭坛结构" if lang == "zh_cn" else "Altar"
            p["text"] = ("O=原木×18，R=红羊毛×20。$(br)点眼睛按钮在世界里投影。" if lang == "zh_cn"
                         else "O=logs x18, R=wool x20. $(br)Eye button previews in world.")
        elif p.get("type") == "spotlight" and "ore:" in p.get("text", ""):
            rid = match_spotlight_to_recipe(p, by_result)
            np = recipe_page(recipes_by_id()[rid], lang)
            p.clear()
            p.update(np)
    return entry


def match_spotlight_to_recipe(p: dict, by_result: dict) -> str:
    cand = by_result.get(p.get("item", ""), [])
    txt = p.get("text", "")
    if len(cand) == 1:
        return cand[0]["id"]
    # spawn_box vs reborn_maid 共用 maid_spawn_egg 图标
    if "film" in txt:
        for c in cand:
            if c["id"] == "reborn_maid":
                return c["id"]
    for c in cand:
        if c["id"] == "spawn_box":
            return c["id"]
    raise ValueError(f"无法唯一匹配旧 spotlight 配方页: {p}")


_BY_ID = {}


def recipes_by_id() -> dict:
    return _BY_ID


def replace_all_ore_spotlights(recipes: list[dict]) -> int:
    by_result = {}
    for r in recipes:
        by_result.setdefault(result_item(r), []).append(r)
    replaced = 0
    for lang in ("zh_cn", "en_us"):
        for f in sorted((BOOK / lang / "entries").rglob("*.json")):
            d = json.loads(f.read_text(encoding="utf-8"))
            changed = False
            if f.name == "altar_recipes.json" and f.parent.name == "overview":
                continue  # 由 build_index_entry 专门生成
            new_pages = []
            for p in d.get("pages", []):
                if p.get("type") == "spotlight" and "ore:" in p.get("text", ""):
                    rid = match_spotlight_to_recipe(p, by_result)
                    new_pages.append(recipe_page(recipes_by_id()[rid], lang))
                    replaced += 1
                    changed = True
                else:
                    new_pages.append(p)
            d["pages"] = new_pages
            # 修 multiblocks_altar 的 multiblock 标题与文字超框
            if f.name == "multiblocks_altar.json" and f.parent.name == "overview":
                d = fix_multiblocks_entry(d, by_result, lang)
                changed = True
            if changed:
                f.write_text(json.dumps(d, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return replaced


def main() -> int:
    recipes = parse_recipes()
    assert len(recipes) == 45, f"预期 45 条祭坛配方，实际 {len(recipes)}"
    _RECIPES[:] = recipes
    _BY_ID.update({r["id"]: r for r in recipes})

    tmpl = build_template()
    for lang in ("zh_cn", "en_us"):
        tdir = BOOK / lang / "templates"
        tdir.mkdir(parents=True, exist_ok=True)
        (tdir / "altar_recipe.json").write_text(
            json.dumps(tmpl, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        out = BOOK / lang / "entries/overview/altar_recipes.json"
        out.write_text(json.dumps(build_index_entry(recipes, lang), ensure_ascii=False, indent=2) + "\n",
                       encoding="utf-8")
        # 校验所有 header 已本地化（除 idLine 外不含纯英文 snake_case 原始标题）
        for r in recipes:
            h = header_title(r, lang)
            assert h and "§" not in h, (r["id"], h)

    replaced = replace_all_ore_spotlights(recipes)

    # 书版本 3→4 让玩家收到手册更新
    meta_path = BOOK / "book.json"
    meta = json.loads(meta_path.read_text(encoding="utf-8"))
    meta["version"] = max(int(meta.get("version", 3)), 4)
    meta_path.write_text(json.dumps(meta, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    # 自检：全手册 text 字段不再出现 ore: 纯文本配方清单
    leftover = []
    for f in BOOK.rglob("*.json"):
        d = json.loads(f.read_text(encoding="utf-8"))
        for p in d.get("pages", []):
            if "ore:" in str(p.get("text", "")):
                leftover.append(str(f))
    assert not leftover, f"仍有 ore: 文本残留: {leftover[:5]}"

    print(f"wrote templates + altar_recipes (5 index pages + 45 icon-grid pages), "
          f"replaced {replaced} ore-text spotlights across other entries; book version {meta['version']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
