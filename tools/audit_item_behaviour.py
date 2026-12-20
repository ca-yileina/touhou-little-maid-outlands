#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
物品交互入口静态审计。

回答一个具体问题：<b>哪些物品在任何右键场景下都不会有反应？</b>

真机冒烟（MaidV85Probe）只能测「对着空气右键 + 对着方块右键」，
覆盖不到「右键女仆」（走 {@code onEntityInteract}）和「右键特定方块」。
所以这里从源码侧补一刀：把 {@code MaidItems.build()} 里每个 id 的实现类找出来，
看它有没有重写以下任意一个入口：

  * {@code onItemRightClick}       —— 空手右键
  * {@code onItemUse}              —— 对 方块右键
  * {@code onItemUseFirst}
  * {@code itemInteractionForEntity} / {@code onEntityInteract} —— 右键生物
  * {@code onBlockPlacedBy} 之类不算（那是放置后回调）

一个都没有 = 这个物品<b>没有任何交互入口</b>，只能被动生效（饰品）或纯展示。
脚本会把它们分类，避免把「本来就该是图标」的东西报成 bug。
"""
from __future__ import annotations

import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
ITEMS = ROOT / "registry/MaidItems.java"
MAID_SRC = (ROOT / "entity/EntityMaid.java").read_text(encoding="utf-8")

ENTRY_PATTERNS = [
    "onItemRightClick",
    "onItemUse",
    "onItemUseFirst",
    "itemInteractionForEntity",
    "onEntityInteract",
    "onBlockActivated",
]

# 本来就「右键无反应」的类别：饰品靠放进饰品栏生效，成就图标是纯展示。
PASSIVE_PREFIX = ("explosion_protect_bauble", "fire_protect_bauble", "projectile_protect_bauble",
                  "magic_protect_bauble", "fall_protect_bauble", "drown_protect_bauble",
                  "ultramarine_orb_elixir", "nimble_fabric", "item_magnet_bauble", "mute_bauble")
ICON_IDS = ("chair_show", "change_chair_model", "change_maid_model", "maid_100_healthy",
            "kill_100", "kill_slime_300", "all_netherite_equipment", "kill_wither",
            "kill_dragon", "tacz_gun_icon")


def id_to_field(source: str) -> dict[str, str]:
    """build() 的 switch：case "a", "b" -> FIELD;  →  {id: FIELD}"""
    out: dict[str, str] = {}
    for m in re.finditer(r"case\s+((?:\s*\"[a-z0-9_]+\"\s*,?)+)\s*->\s*([A-Za-z_][\w.]*)", source):
        ids = re.findall(r'"([a-z0-9_]+)"', m.group(1))
        for i in ids:
            out[i] = m.group(2)
    return out


def field_to_class(source: str, field: str) -> str | None:
    """字段声明里找 `FIELD = new X(` / `FIELD = configure(new X(` / `FIELD = Foo.create(`。"""
    if field in ("configure",):
        return None
    m = re.search(r"\b%s\s*=\s*(.{0,200}?);" % re.escape(field), source, re.S)
    if not m:
        return None
    expr = m.group(1)
    n = re.search(r"new\s+([A-Za-z_][\w.]*)\s*\(", expr)
    return n.group(1) if n else None


def find_source(simple: str) -> Path | None:
    hits = list(ROOT.rglob(f"{simple}.java"))
    return hits[0] if hits else None


def main() -> None:
    src = ITEMS.read_text(encoding="utf-8")
    mapping = id_to_field(src)
    ids = [i for i in mapping if i != "garage_kit"]

    no_entry, passive, icons, unknown, ok = [], [], [], [], []
    for id_ in ids:
        cls = field_to_class(src, mapping[id_])
        if id_ in ICON_IDS:
            icons.append(id_)
            continue
        if id_.startswith(PASSIVE_PREFIX):
            passive.append(id_)
            continue
        if not cls:
            unknown.append(id_)
            continue
        simple = cls.split(".")[-1]
        path = find_source(simple)
        if path is None:
            unknown.append(f"{id_}({simple} 找不到源文件)")
            continue
        body = path.read_text(encoding="utf-8", errors="ignore")
        if any(p in body for p in ENTRY_PATTERNS):
            ok.append(f"{id_} -> {simple}")
            continue
        # 还有一种合法接线：物品只提供辅助方法，真正的入口在
        # EntityMaid#processInteract（玩家右键女仆时按手持物分发）。
        field = mapping[id_]
        if field in MAID_SRC or f"instanceof " in MAID_SRC and simple in MAID_SRC:
            ok.append(f"{id_} -> {simple}（右键女仆）")
        else:
            no_entry.append(f"{id_} -> {simple}")

    print(f"共检查 {len(ids)} 个物品 id")
    print(f"  有交互入口           : {len(ok)}")
    print(f"  被动饰品（不需要入口）: {len(passive)}")
    print(f"  纯展示图标           : {len(icons)}")
    print(f"  找不到实现类         : {len(unknown)}  {unknown}")
    print(f"\n★ 没有任何交互入口（需人工确认是否漏接）: {len(no_entry)}")
    for line in no_entry:
        print("   ", line)


if __name__ == "__main__":
    main()
