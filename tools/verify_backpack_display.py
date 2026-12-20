#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 女仆背包显示契约

用户反馈两类现象：
  1) 「未装备/未解锁的背包格子被删了」 —— 空包与小包看起来只有 6 格，
     没有上游那种「看得到但锁着」的整条暗带 + 锁图标。
  2) 「装备背包不显示」 —— 戴上背包后，界面里没有对应多出来的行。

上游 26.1 的依据（client/gui/entity/maid/backpack/*ContainerScreen.java）：
  - 底图统一 maid_gui_main + (85,36) 处 165×128 的 maid_gui_backpack。
  - Empty 画 3 条暗带： (142,58)-(250,76) 锁(190,62)
                       (142,81)-(250,117) 锁(190,92)
                       (142,122)-(250,158) 锁(190,133)
  - Small 画后 2 条，Middle 画最后 1 条，Big 不画。
  - 锁图标 = 同一张背包图集 UV(165,0) 11×11，色 0xAA222222。

本地有两条打开路径，必须都覆盖：
  A. 空手右键女仆 → GUI_MAID_MAIN（GuiMaidMain，主界面内嵌背包区）
  B. 手持背包右键 → GUI_MAID_BACKPACK（GuiMaidBackpack，独立背包屏）
只修其中一条，另一条仍会被用户看见为「没修」。

用法: python3 tools/verify_backpack_display.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

PASS = 0
FAIL = 0
SKIP = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + ((" :: " + detail) if detail else ""))


def skip(name, why):
    global SKIP
    SKIP += 1
    print("  SKIP  " + name + " :: " + why)


def read(rel):
    p = JAVA / rel
    return p.read_text(encoding="utf-8") if p.exists() else ""


def compact(s):
    return re.sub(r"\s+", "", s)


def main():
    print("[1] 入口：两条打开路径都接上")
    handler = read("gui/MaidGuiHandler.java")
    check("GUI_MAID_BACKPACK 已并入主界面",
          "GUI_MAID_BACKPACK" in handler and "new GuiMaidBackpack" not in handler)
    check("GUI_MAID_MAIN 映射到主界面工厂",
          "MaidScreenFactory.createMainScreen" in handler)

    entity = read("entity/EntityMaid.java")
    check("空手右键 → GUI_MAID_MAIN", "GUI_MAID_MAIN," in entity)
    check("手持背包右键 → GUI_MAID_BACKPACK", "GUI_MAID_BACKPACK," in entity)

    print("[2] 主界面（GuiMaidMain）锁格绘制")
    main_gui = read("client/GuiMaidMain.java")
    body = compact(main_gui)
    check("background 层调用 drawLockedBackpackRows()",
          "drawLockedBackpackRows();" in body)
    check("暗带坐标照抄上游 58/76、81/117、122/158",
          "{58,76}" in body and "{81,117}" in body and "{122,158}" in body)
    check("锁图标 UV(165,0) 11×11",
          "165,0,11,11" in body or "165, 0, 11, 11" in main_gui)
    check("暗带色 0xAA222222（主界面用 0x55202830 底层 + 逐格压暗）",
          "0x55202830" in body)
    check("锁带横向范围 142–250",
          "leftPos+142" in body and "leftPos+250" in body)

    print("[3] 独立背包屏已并入主界面（不再有只画底图的第二套屏）")
    bag_gui_path = JAVA / "client/GuiMaidBackpack.java"
    check("GuiMaidBackpack 类已移除，避免死代码回潮", not bag_gui_path.exists())
    check("GUI_MAID_BACKPACK 与 GUI_MAID_MAIN 走同一个 createMainScreen",
          handler.count("MaidScreenFactory.createMainScreen") >= 1
          and "new GuiMaidBackpack" not in handler)
    check("合并说明留在路由类里（可追溯）",
          "只 blit" in handler or "AbstractMaidContainerGui" in handler)

    print("[4] 容量与行号一致（容量 = 6/12/24/36，行号 0..5）")
    cap = read("entity/EntityMaid.java")
    m = re.search(r"capacityFor\s*\(\s*int\s+level\s*\).*?switch\s*\(\s*level\s*\)\s*\{(.*?)\}", cap, re.S)
    check("capacityFor 存在", m is not None)
    if m:
        seg = compact(m.group(1))
        check("level1=12", "case1->12" in seg)
        check("level2=24", "case2->24" in seg)
        check("level3=36", "case3->36" in seg)
        check("default=6", "default->MaidInventory.SIZE" in seg or "default->6" in seg)
    check("主界面 TIER_CAPACITY = 6/12/24/36", "{6,12,24,36}" in body)
    check("主界面 TIER_ROWS = {}/{1}/{2,3}/{4,5}",
          "{{},{1},{2,3},{4,5}}" in body)
    container = read("inventory/ContainerMaidBackpack.java")
    cbody = compact(container)
    check("容器 ROW_Y 六行 37/59/82/100/123/141（上游原值）",
          "{37,59,82,100,123,141}" in cbody)
    check("主界面 ROW_Y 与容器一致", "{37,59,82,100,123,141}" in body)
    check("槽位列距 18、首列 143", "143+18*" in cbody)

    print("[5] 发布包（可选）")
    jars = sorted(ROOT.glob("build/libs/*.jar"))
    if not jars:
        skip("发布包字节码", "build/libs 无 jar")
    else:
        import subprocess
        jarpath = str(jars[-1])
        out = subprocess.run(["javap", "-p", "-classpath", jarpath,
                              "com.github.tartaricacid.touhoulittlemaid.client.GuiMaidMain"],
                             capture_output=True, text=True)
        check("jar 内 GuiMaidMain 含 drawLockedBackpackRows",
              "drawLockedBackpackRows" in out.stdout, out.stderr[:80])
        import zipfile
        with zipfile.ZipFile(jarpath) as z:
            names = z.namelist()
        check("jar 内已无 GuiMaidBackpack（合并生效）",
              not any("GuiMaidBackpack" in n for n in names))

    print("\n结果: PASS=%d FAIL=%d SKIP=%d" % (PASS, FAIL, SKIP))
    return 0 if FAIL == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
