#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build216 契约：backport.5 资源层遗漏补全（本轮"继续融合"成果）。

build210–215 聚焦 Java 代码功能与 bug 修复，从未对资源树做全量 diff。
本轮补上以三类有确凿证据的缺失：
  1. Patchouli 手册 34 处 textures/book/*.png 引用全部缺文件 → 显示黑紫缺失贴图；
     从 backport 补齐 16 张插图。
  2. zh_cn/en_us 各缺 38 个语言键（全局配置 10 项 / 模型包页签 / 手册），
     GUI 会显示 gui.touhou_little_maid.global.* 原始键名 → 补齐到 1613 键。
  3. models/item/chair.json 从 3D builtin/entity 退化为静态 2D 图标（与
     chair_show 重复）；CHAIR 是 ItemPlaceable 可放置椅子，恢复 3D 手持渲染。
  4. model_pack_tabs.json + memorizable_gensokyo 配方 + 5 个 maid_icon 图标。

每项从资源/源码语义验证，不依赖外部 Mod。
"""
from __future__ import annotations

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "src/main/resources/assets/touhou_little_maid"
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
PASS = 0
FAIL = 0


def check(name: str, ok: bool) -> None:
    global PASS, FAIL
    if ok:
        PASS += 1
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}")


def lang_keys(path: Path) -> set[str]:
    keys = set()
    for line in path.read_text(encoding="utf-8").splitlines():
        s = line.strip()
        if "=" in s and not s.startswith("#"):
            keys.add(s.split("=", 1)[0])
    return keys


print("=== 1. Patchouli 手册插图引用完整性 ===")
book_dir = RES / "textures/book"
refs: set[str] = set()
for f in (RES / "patchouli_books").rglob("*.json"):
    try:
        data = json.loads(f.read_text(encoding="utf-8"))
    except json.JSONDecodeError:
        continue
    for s in re.findall(r"touhou_little_maid:textures/book/([A-Za-z0-9_.-]+\.png)", f.read_text(encoding="utf-8")):
        refs.add(s)
check(f"手册引用了 {len(refs)} 张 book 插图（>=14，手办/凿子条目暂缓后）", len(refs) >= 14)
missing = sorted(r for r in refs if not (book_dir / r).is_file())
check(f"全部插图有对应文件（缺 {len(missing)}）", not missing)
if missing:
    print("    缺失:", missing[:20])
essential = ["altar.png", "backpack.png", "bed.png", "gomoku.png", "home.png", "skin.png",
             "task_button.png", "schedule_button.png", "fox_scroll.png", "slime.png"]
check("关键插图齐全", all((book_dir / e).is_file() for e in essential))

print("\n=== 2. 语言键对齐 ===")
zh = lang_keys(RES / "lang/zh_cn.lang")
en = lang_keys(RES / "lang/en_us.lang")
check(f"zh_cn 达 1613 键（现 {len(zh)}）", len(zh) >= 1613)
check(f"en_us 达 1613 键（现 {len(en)}）", len(en) >= 1613)
check("中英键集一致", zh == en)
# 全局配置 10 项：每项都要有 name 与 desc
spec = (PKG / "playbook/MaidGlobalConfigSpec.java").read_text(encoding="utf-8")
entries = set(re.findall(r'Entry\.\w+\("([A-Za-z0-9]+)"', spec))
check(f"全局配置项解析出 {len(entries)} 项（>=10）", len(entries) >= 10)
no_name = sorted(k for k in entries if f"gui.touhou_little_maid.global.{k}" not in zh)
no_desc = sorted(k for k in entries if f"gui.touhou_little_maid.global.{k}.desc" not in zh)
check(f"所有全局项有 name 键（缺 {len(no_name)}）", not no_name)
if no_name:
    print("    缺 name:", no_name)
check(f"所有全局项有 desc 键（缺 {len(no_desc)}）", not no_desc)
if no_desc:
    print("    缺 desc:", no_desc)
# 模型包页签键
pack_keys = ["pack.touhou_little_maid.maid.name", "pack.touhou_little_maid.maid.desc",
             "maid_pack.minecraft_15th.name", "maid_pack.touhou_little_maid_seihou.name",
             "maid_pack.authors_and_credits.name"]
check("模型包页签语言键齐全", all(k in zh for k in pack_keys))

print("\n=== 3. chair 物品 3D 渲染恢复 ===")
chair = json.loads((RES / "models/item/chair.json").read_text(encoding="utf-8"))
check("chair.json parent=builtin/entity（3D 渲染）", chair.get("parent") == "builtin/entity")
check("chair.json 含 display 多视角调校", "display" in chair and "gui" in chair.get("display", {})
      and "thirdperson_righthand" in chair.get("display", {}))
check("particle 贴图 cushion 存在", (RES / "textures/chair/cushion.png").is_file())
check("chair_show 2D 图标仍保留（专用物品用）", (RES / "models/item/chair_show.json").is_file())

print("\n=== 4. 模型页签 / 配方 / 图标 ===")
tabs = RES / "model_pack_tabs.json"
check("model_pack_tabs.json 存在", tabs.is_file())
if tabs.is_file():
    t = json.loads(tabs.read_text(encoding="utf-8"))
    check(f"页签定义 {len(t)} 个（>=4）", len(t) >= 4)
    check("页签引用 maid_icon 图标", any("maid_icon.png" in x.get("icon", "") for x in t))
check("memorizable_gensokyo 配方存在", (RES / "recipes/memorizable_gensokyo.json").is_file())
icon_ns = ["touhou_little_maid", "touhou_little_maid_old", "touhou_little_maid_seihou", "authors_and_credits", "geckolib"]
check("5 个 maid_icon 图标齐全", all(
    (ROOT / f"src/main/resources/assets/{n}/textures/maid_icon.png").is_file() for n in icon_ns))

print("\n=== 5. 诚实边界：不可静态验证的增强未引入 ===")
wiz = (PKG / "compat/WizardryCompat.java").read_text(encoding="utf-8")
check("Wizardry 保持核心链路（未引入脆弱猜测反射）",
      "SpellCastEvent" not in wiz and "canBeCastBy" not in wiz and "applyUpgrade" not in wiz)

print(f"\nVERDICT: {PASS} PASS / {FAIL} FAIL")
sys.exit(1 if FAIL else 0)
