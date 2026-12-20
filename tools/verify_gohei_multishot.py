#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 御币 multishot + impeding 语义对齐契约 (build178)

用户反馈「御币功能和上游完全不一样」。对照 26.1 TaskDanmakuAttack：
  1. 自机狙（敌≤1）带 MULTISHOT 时发 3 发 / π/12 小扇形（本地此前固定单发）；
  2. impeding 由弹丸命中时挂缓慢（本地此前发射瞬间给主目标 addPotionEffect，
     弹幕没飞到就减速、扇形其余目标吃不到 —— 与上游不符且重复）。
build178 修：新增御币限定 multishot 附魔 + 自机狙三发；删发射瞬间减速。

用法: python3 tools/verify_gohei_multishot.py
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
ENC = PKG / "enchantment/TLMEnchantments.java"
EXEC = PKG / "entity/task/AttackTaskExecutor.java"
DANMAKU = PKG / "entity/projectile/EntityDanmaku.java"
TAB = PKG / "registry/MaidsCreativeTab.java"

passed = failed = 0


def check(name, cond, why=""):
    global passed, failed
    if cond:
        passed += 1
        print("  PASS  " + name)
    else:
        failed += 1
        print("  FAIL  " + name + (("  <- " + why) if why else ""))


def main():
    print("== 附魔定义契约 ==")
    e = ENC.read_text(encoding="utf-8")
    check("E1 定义 MULTISHOT 附魔", "MULTISHOT = new GoheiEnchantment" in e)
    check("E2 multishot getter", "int multishot(ItemStack" in e)
    check("E3 注册含 MULTISHOT", "registerAll(IMPEDING, SPEEDY, ENDERS_ENDER, MULTISHOT)" in e)

    print("\n== 自机狙三发契约 ==")
    x = EXEC.read_text(encoding="utf-8")
    check("F1 读 multishot 等级", ".multishot(main)" in x)
    check("F2 自机狙有 multishot 时发 3 发", "multishot > 0 ? 3 : 1" in x)
    check("F3 小扇形 π/12", "Math.PI / 12" in x)

    print("\n== impeding 语义契约 ==")
    # 发射函数里不应再有 target.addPotionEffect（应交给弹丸命中时）——忽略注释行
    import re
    code_only = "\n".join(l for l in x.splitlines() if not l.strip().startswith("//"))
    seg = code_only[code_only.find("private void fireDanmaku"):]
    check("I1 发射瞬间不再直接给目标挂缓慢", "target.addPotionEffect" not in seg)
    check("I2 impeding 写入每颗弹丸", "setImpedingLevel(impeding)" in x)
    d = DANMAKU.read_text(encoding="utf-8")
    check("I3 弹丸命中时才挂缓慢", "onImpact" in d and "SLOWNESS" in d)

    print("\n== 创造栏契约 ==")
    t = TAB.read_text(encoding="utf-8")
    check("C1 multishot 附魔书入创造栏", "TLMEnchantments.MULTISHOT" in t)

    print(f"\n结果: {passed} PASS / {failed} FAIL")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
