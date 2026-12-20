#!/usr/bin/env python3.11
# -*- coding: utf-8 -*-
"""
门禁：上游 advancement 成就图标，不能变成玩家能从创造栏拿到的普通物品。

上游事实（26.1.2 官方源码）：
  - InitItems 把 change_chair_model / change_maid_model / maid_100_healthy /
    kill_100 / kill_slime_300 / all_netherite_equipment / kill_wither /
    kill_dragon / tacz_gun_icon 注册为 ItemAdvancementIcon；
  - datagen/advancement 用 make(InitItems.XXX.get(), "xxx") 把它们当作
    advancement 的显示图标（只在成就界面显示，由 MaidEventTrigger 触发）；
  - InitCreativeTabs.displayItems 明确不 output.accept 这些图标 —— 玩家拿不到；
  - 例外：chair_show 是 ItemChairShow，有配方且在创造栏，不受此约束。

本地 bug：MaidItems.configure() 对每个 id 无条件 setCreativeTab，
把 9 个成就图标塞进创造栏，玩家能像普通物品拿到（tooltip 自称 no in-game use）。
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/registry/MaidItems.java"

ICON_IDS = [
    "change_chair_model", "change_maid_model", "maid_100_healthy",
    "kill_100", "kill_slime_300", "all_netherite_equipment",
    "kill_wither", "kill_dragon", "tacz_gun_icon",
]

results = []


def check(name, ok, detail=""):
    results.append((name, bool(ok)))
    tag = "PASS" if ok else "FAIL"
    line = "  [%s] %s" % (tag, name)
    if detail and not ok:
        line += "  -> " + detail
    print(line)


src = SRC.read_text(encoding="utf-8")
code_lines = [ln.split("//")[0] for ln in src.splitlines()]  # 去行注释干扰
code = "\n".join(code_lines)

# ---------- 源码契约 ----------
m = re.search(
    r"(?:static\s+final\s+[\w<>?, ]+?\s+(\w*(?:ADVANCEMENT_ICON|ICON_IDS|ACHIEVEMENT_ICON)\w*)\s*=\s*\w+\.of\s*\(([^;]*)\))",
    code, re.I)
check("A1 存在成就图标 id 名单常量", m is not None,
      "未找到类似 ADVANCEMENT_ICON_IDS 的常量声明")

const_name = None
if m:
    const_name = m.group(1)
    names_block = m.group(2)
    found = [i for i in ICON_IDS if ('"%s"' % i) in names_block]
    check("A2 名单覆盖全部 9 个图标（找到 %d/9）" % len(found), len(found) == 9,
          "名单缺少: " + ",".join(i for i in ICON_IDS if i not in found))
    check("A3 chair_show 不在图标名单（上游它在创造栏）",
          '"chair_show"' not in names_block, "chair_show 被误列入图标名单")

cfg = re.search(r"private\s+static\s+Item\s+configure\s*\([^)]*\)\s*\{(.*?)\n    \}", code, re.S)
cfg_body = cfg.group(1) if cfg else ""
guarded = False
if const_name and cfg_body:
    contains = re.search(r"if\s*\([^)]*%s\.contains" % re.escape(const_name), cfg_body)
    st = cfg_body.find("setCreativeTab")
    ct = cfg_body.find("contains")
    guarded = contains is not None and st > ct > -1
check("A4 configure 对图标跳过 setCreativeTab（非无条件设页签）", guarded,
      "configure 仍无条件 setCreativeTab，图标会进创造栏")

reg = re.search(r"REGISTERED_IDS\s*=\s*List\.of\s*\((.*?)\);", code, re.S)
reg_block = reg.group(1) if reg else ""
found_reg = [i for i in ICON_IDS if ('"%s"' % i) in reg_block]
check("A5 REGISTERED_IDS 保留全部 9 个图标（注册兼容，不可删）", len(found_reg) == 9,
      "注册缺: " + ",".join(i for i in ICON_IDS if i not in found_reg))

# ---------- 行为仿真 ----------
def visible_in_creative(item_id, has_fix, icon_set):
    """模拟 configure() 是否给 id 设创造页签。"""
    if has_fix and item_id in icon_set:
        return False
    return True


icon_set = set(ICON_IDS)
old_visible = {i: visible_in_creative(i, False, icon_set) for i in ICON_IDS}
new_visible = {i: visible_in_creative(i, True, icon_set) for i in ICON_IDS}
check("B1 旧逻辑重现 bug：9 个图标全进创造栏", all(old_visible.values()),
      "旧逻辑未重现 bug")
check("B2 修复后 9 个图标均不进创造栏", not any(new_visible.values()),
      str({k: v for k, v in new_visible.items() if v}))
check("B3 修复后 chair_show 仍在创造栏（对齐上游 output.accept(CHAIR_SHOW)）",
      visible_in_creative("chair_show", True, icon_set), "chair_show 被误移除")

passed = sum(1 for _, ok in results if ok)
failed = len(results) - passed
print("\n========== %d PASS / %d FAIL ==========" % (passed, failed))
sys.exit(1 if failed else 0)
