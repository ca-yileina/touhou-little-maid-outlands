#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""饰品栏好感度分级解锁门禁（build 155）

固化对齐上游 26.1.2 BaubleContainer.addBackpackInv 的确定性缺口修复：

  等级 0/1：只开前 2 行（10 格）
  等级 2  ：开前 4 行（20 格）
  等级 3+ ：全开 6 行（30 格）

此前本地 30 格全开（DEGRADED），低好感女仆也能塞满饰品栏。本门禁确认：
  A. 容器按 FavorabilityTiers26.tierFor(favorability).level() 只添加解锁行的槽
  B. 快速搬运的「饰品栏区间」按实际解锁槽数算，不越界污染玩家背包
  C. GUI 对未解锁行画遮罩 + need_favorability_level tooltip（对齐上游坐标）
  D. 语言键存在（中英）
  E. 过时 DEGRADED 注释已更新

纯逻辑部分独立复算 tierFor → 行数映射（不依赖 Minecraft）。
用法: python3 tools/verify_bauble_favor_unlock.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
CONTAINER = PKG / "inventory/ContainerMaidBauble.java"
INVENTORY = PKG / "inventory/MaidBaubleInventory.java"
GUI = PKG / "client/GuiMaidBauble.java"
GUI_OPENER = PKG / "gui/MaidGuiOpener.java"
GUI_HANDLER = PKG / "gui/MaidGuiHandler.java"
TIERS = PKG / "playbook/FavorabilityTiers26.java"
LANG_ZH = ROOT / "src/main/resources/assets/touhou_little_maid/lang/zh_cn.lang"
LANG_EN = ROOT / "src/main/resources/assets/touhou_little_maid/lang/en_us.lang"

PASS = 0
FAIL = 0


def check(name: str, cond: bool, detail: str = "") -> None:
    global PASS, FAIL
    if cond:
        PASS += 1
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}" + (f"  [{detail}]" if detail else ""))


def strip_comments(src: str) -> str:
    src = re.sub(r"/\*.*?\*/", "", src, flags=re.S)
    src = re.sub(r"//[^\n]*", "", src)
    return src


def read(path: Path, clean: bool = True) -> str:
    if not path.exists():
        return ""
    return strip_comments(path.read_text(encoding="utf-8")) if clean else path.read_text(encoding="utf-8")


def method_body(src: str, header_fragment: str) -> str:
    i = src.find(header_fragment)
    if i < 0:
        return ""
    j = src.find("{", i)
    if j < 0:
        return ""
    depth = 0
    for k in range(j, len(src)):
        if src[k] == "{":
            depth += 1
        elif src[k] == "}":
            depth -= 1
            if depth == 0:
                return src[j:k + 1]
    return src[j:]


def main() -> int:
    c_src = read(CONTAINER)
    g_src = read(GUI)

    print("A. 容器按好感度等级只加解锁行的槽")
    check("容器引用 FavorabilityTiers26", "FavorabilityTiers26" in c_src)
    check("容器读好感度 getFavorability()", "getFavorability()" in c_src)
    rows_for = method_body(c_src, "static int rowsFor")
    check("rowsFor 用等级算解锁行数（F. 段纯函数）",
          "level" in rows_for.lower() or "tier" in rows_for.lower())
    check("等级 0/1 只开 2 行的判断存在",
          bool(re.search(r"level\s*<=\s*1", rows_for)) or "return 2" in rows_for)
    check("等级 2 只开 4 行的判断存在",
          bool(re.search(r"level\s*==\s*2", rows_for)) or "return 4" in rows_for)
    add_slots = method_body(c_src, "addBaubleSlots")
    check("槽位索引按行计算 index = x + y*5",
          bool(re.search(r"index\s*=\s*x\s*\+\s*y\s*\*\s*5", add_slots))
          or "x + y * COLUMNS" in add_slots or "y * 5 + x" in add_slots)
    check("容器暴露解锁槽数供 GUI/搬运使用",
          "unlocked" in c_src.lower() and "public int" in c_src)

    print("B. 快速搬运不越界污染玩家背包")
    transfer = method_body(c_src, "transferStackInSlot")
    check("搬运用实际解锁槽数而非全量 BAUBLE_SLOTS",
          "unlocked" in transfer.lower() or "baubleSlotCount" in transfer
          or re.search(r"mergeItemStack\(stack,\s*0,\s*\w*[Uu]nlocked", transfer) is not None,
          "仍写死 0..BAUBLE_SLOTS 会让锁定区落到玩家背包槽")

    print("B2. 槽数时序兜底（对齐背包 v92，防物品消失）")
    opener = read(GUI_OPENER)
    handler = read(GUI_HANDLER)
    check("存在纯函数 rowsFor 供两侧共享", "rowsFor(" in c_src and "static int rowsFor" in c_src)
    check("MaidGuiOpener 把饰品栏行数编码进 y 通道",
          "GUI_MAID_BAUBLE" in opener and "rowsFor" in opener
          and "capacity =" in opener)
    check("服务端容器用 y 行数构造",
          "GUI_MAID_BAUBLE" in handler and "ContainerMaidBauble" in handler
          and re.search(r"ContainerMaidBauble\(\s*player\.inventory\s*,\s*maid\s*,\s*y\s*\)", handler) is not None)
    check("构造器对非法 y 回退到好感度推算",
          "unlockedRows == 2" in c_src and "rowsFor(maid.getFavorability())" in c_src)

    print("C. GUI 遮罩 + tooltip（对齐上游坐标）")
    check("GUI 读等级/解锁槽数", "unlocked" in g_src.lower() or "Favorability" in g_src)
    bg = method_body(g_src, "drawGuiContainerBackgroundLayer")
    check("未解锁区画 0xaa 暗色遮罩",
          "0xaa222222" in bg or "0xAA222222" in bg
          or bool(re.search(r"0xaa[0-9a-fA-F]{6}", bg)))
    check("遮罩坐标含上游 y=81/117 区间",
          "81" in bg and "117" in bg)
    fg = method_body(g_src, "drawGuiContainerForegroundLayer")
    check("悬停未解锁区弹 need_favorability_level 提示",
          "need_favorability_level" in g_src
          and ("drawHoveringText" in fg or "drawCreativeTabHoveringText" in fg))

    print("D. 语言键（中英齐备）")
    for lang in (LANG_ZH, LANG_EN):
        raw = read(lang, clean=False)
        check(f"{lang.name} 有 need_favorability_level",
              "gui.touhou_little_maid.bauble_button.need_favorability_level=" in raw)

    print("E. 过时 DEGRADED 注释已更新")
    item_bauble = PKG / "item/ItemBauble.java"
    items = PKG / "registry/MaidItems.java"
    for path, tag in ((INVENTORY, "MaidBaubleInventory"), (CONTAINER, "ContainerMaidBauble")):
        raw = read(path, clean=False)
        check(f"{tag} 不再声称好感度解锁未实现",
              "解锁门槛简化为全开" not in raw and "好感度分级解锁未实现" not in raw)
    check("ItemBauble 不再声称饰品栏固定 6 格全开",
          "6 格全开" not in read(item_bauble, clean=False))
    check("MaidItems 不再声称妖精尚未移植",
          "EntityFairy} 尚未移植" not in read(items, clean=False))

    print("F. 纯逻辑复算 tierFor -> 解锁行数")
    tier_points = [0, 64, 192, 384]
    def level_for(favor: int) -> int:
        lvl = 0
        for i, p in enumerate(tier_points):
            if favor >= p:
                lvl = i
        return lvl
    def rows_for(level: int) -> int:
        if level <= 1: return 2
        if level == 2: return 4
        return 6
    cases = [(0, 2), (63, 2), (64, 2), (191, 2), (192, 4), (383, 4), (384, 6), (1000, 6)]
    for favor, want_rows in cases:
        check(f"好感={favor} -> {level_for(favor)}级 -> {want_rows}行",
              rows_for(level_for(favor)) == want_rows)

    print()
    print(f"{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
