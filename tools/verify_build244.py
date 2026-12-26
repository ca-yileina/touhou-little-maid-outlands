#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""TLM build244 —— 手册/配置功能补全的行为级契约。

本轮改动（对照大佬版 forge-ref + 上游 26.1.2 事实源）：

A. 表情配置 clientSide 回归 bug（P1）
   EnableEmoji / EmojiCheckRate / EmojiSymbolWeight 三项的表情气泡逻辑跑在
   服务端（MaidEmote.tick 由 EntityMaid 服务端 tick 调用，读 TouhouLittleMaid
   静态字段）。此前误标 clientSide=true，多人下客户端改了只写本地、服务端不生效。
   大佬版与上游均为服务端项 false。修复：三项改回 false。

B. 补回大佬版被砍掉的两个全局配置开关
   GivePatchouliBook：赠书从写死 true 改为读配置；MaidGomokuOwnerLimit：
   棋局从写死「仅主人」改为读配置（默认 true，行为不变）。
   两者需进入配置表 + TouhouLittleMaid 静态字段 + applyBool/currentBool 映射。

C. 拾取类型补回 previous（大佬版等价交互）
   pickType().previous() 数据层已存在，GUI 左端 24px 点击走 previous。

用法：
    python3 tools/verify_build244.py
    python3 tools/verify_build244.py --src /workspace/tlm2/build216   # 旧代码应 FAIL
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(sys.argv[sys.argv.index("--src") + 1]) if "--src" in sys.argv else Path(__file__).resolve().parent.parent
BASE = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
SPEC = BASE / "playbook/MaidGlobalConfigSpec.java"
MAIN = BASE / "TouhouLittleMaid.java"
GIFT = BASE / "compat/patchouli/GuideBookGift.java"
BOARD = BASE / "block/BlockBoardSurface.java"
GUI = BASE / "client/GuiMaidConfig.java"

PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def read(p: Path) -> str:
    try:
        return p.read_text(encoding="utf-8")
    except Exception:
        return ""


def main():
    spec = read(SPEC)
    main_src = read(MAIN)
    gift = read(GIFT)
    board = read(BOARD)
    gui = read(GUI)

    print("A. 表情三项 clientSide 服务端语义")
    for key in ("EnableEmoji", "EmojiCheckRate", "EmojiSymbolWeight"):
        # 抓该项 Entry 定义块（到下一行 Entry. 或列表结束），确认末参 clientSide=false。
        # 定义块内含中文注释与括号，故用非贪婪匹配到注释串收尾的 ", false)"。
        m = re.search(r'Entry\.(?:bool|floatRange)\(\s*"' + key + r'"[\s\S]*?",\s*(false|true)\)', spec)
        client_side = m.group(1) if m else None
        check(f"{key} 标为服务端项(clientSide=false)", client_side == "false",
              f"实际末参={client_side}")

    print("B. 两个大佬版配置开关进入全链路")
    for key in ("GivePatchouliBook", "MaidGomokuOwnerLimit"):
        check(f"配置表含 {key}", f'"{key}"' in spec)
        check(f"主类静态字段含 {key}",
              re.search(r'public static boolean\s+\w*' + key.upper(), main_src) is not None
              or key in main_src)
        check(f"applyBool 映射 {key}",
              bool(re.search(r'case "' + key + r'"\s*->\s*\w+\s*=\s*value', main_src)))
        check(f"currentBool 映射 {key}",
              bool(re.search(r'case "' + key + r'"\s*->\s*\w+\s*;', main_src)))

    print("B2. 赠书/棋局读配置而非写死")
    check("GuideBookGift 不再写死 ENABLED=true",
          "ENABLED = true" not in gift and "isEnabled()" in gift)
    check("GuideBookGift.isEnabled 读 GIVE_PATCHOULI_BOOK",
          "GIVE_PATCHOULI_BOOK" in gift)
    check("BlockBoardSurface.canPlayWith 读 MAID_GOMOKU_OWNER_LIMIT",
          "MAID_GOMOKU_OWNER_LIMIT" in board)
    check("棋局默认仍仅主人（守卫默认行为）",
          "MAID_GOMOKU_OWNER_LIMIT = true" in main_src)

    print("C. 拾取 previous")
    check("数据层 previous() 存在", "previous()" in read(BASE / "playbook/MaidConfigData26.java"))
    check("GUI 有 PickButton 左右分区", "class PickButton" in gui and "decrease" in gui)
    check("onButton 走 previous 分支", "previous()" in gui)

    # 期望项数从配置表本身解析（build244 时 12 项，r45 起 15 项）：
    # 再写死数字的话，每加一项配置就得同步改三个文件，漏一个这里就误报
    spec_text = read(BASE / "playbook/MaidGlobalConfigSpec.java")
    n_entries = len(set(re.findall(r'Entry\.\w+\("([A-Za-z0-9]+)"', spec_text)))
    check(f"配置表解析出 {n_entries} 项（>=12）", n_entries >= 12)
    print(f"D. 门禁/测试与配置表同步（{n_entries} 项）")
    gc = read(ROOT / "tools/verify_global_config.py")
    check(f"verify_global_config 期望 {n_entries} 项", f"len(entries) == {n_entries}" in gc)
    test = read(ROOT / "src/test/java/com/github/tartaricacid/touhoulittlemaid/playbook/MaidGlobalConfigSpecTest.java")
    check(f"单元测试期望 {n_entries} 项", f"assertEquals({n_entries}," in test)

    print(f"\n汇总：PASS={PASS}  FAIL={FAIL}")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
