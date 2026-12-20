#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""P点掉落语义对齐上游门禁（build 156）

对齐 26.1.2 IHasPowerPoint + EntityFairy.getPowerPoint：
  - 妖精必掉固定值：int(MaidFairyPowerPoint × 100)，默认 0.16 → 16；幼体 ×2 = 32
  - 不依赖生物最大生命 / 血量换算（上游与血量无关）
  - 受 doMobLoot 游戏规则控制（上游 GameRules.MOB_DROPS）
  - 上游只有妖精掉 P 点：通用 IMob 概率掉落默认关闭（保留配置开关给想轻松的玩家）

本地旧实现：妖精用 getMaxHealth()×POWER_PER_MOB_HEALTH，通用怪默认开概率掉。
只读源码，不依赖 Minecraft。用法: python3 tools/verify_power_point_semantics.py
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
EVENTS = PKG / "event/MaidAltarEvents.java"
MAIN = PKG / "TouhouLittleMaid.java"
SPEC = PKG / "playbook/MaidGlobalConfigSpec.java"
ZH = ROOT / "src/main/resources/assets/touhou_little_maid/lang/zh_cn.lang"

PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1; print(f"  PASS  {name}")
    else:
        FAIL += 1; print(f"  FAIL  {name}" + (f"  [{detail}]" if detail else ""))


def strip_comments(s):
    s = re.sub(r"/\*.*?\*/", "", s, flags=re.S)
    return re.sub(r"//[^\n]*", "", s)


def main():
    ev = strip_comments(EVENTS.read_text(encoding="utf-8"))
    main_src = strip_comments(MAIN.read_text(encoding="utf-8"))
    spec = SPEC.read_text(encoding="utf-8")

    print("A. 妖精固定值掉落（对齐上游 0.16×100=16）")
    check("有妖精专用掉落分支", "fairyTotal" in ev and "EntityFairy" in ev)
    check("幼体双倍保留", "isBaby() ? 2 : 1" in ev)
    check("妖精不再用 getMaxHealth 换算",
          not re.search(r"fairyTotal[^;]*getMaxHealth", ev))
    check("引用妖精 P 点配置", "FAIRY_POWER_POINT" in ev or "FairyPowerPoint" in ev)
    check("配置默认 0.16",
          bool(re.search(r"FAIRY_POWER_POINT\s*=\s*0\.16", main_src))
          or "0.16" in ev)

    print("B. doMobLoot 游戏规则（对齐上游 MOB_DROPS）")
    check("检查 doMobLoot", "doMobLoot" in ev)

    print("C. 通用怪掉落默认关闭（上游只有妖精掉）")
    check("POWER_FROM_VANILLA_MOBS 字段默认 false",
          bool(re.search(r"POWER_FROM_VANILLA_MOBS\s*=\s*false", main_src)))
    check("全局配置表默认 false",
          bool(re.search(r'bool\("PowerFromVanillaMobs",\s*"power",\s*false', spec)))
    check("保留通用怪掉落开关（可回滚）", "POWER_MOB_CHANCE" in ev and "POWER_FROM_VANILLA_MOBS" in ev)

    print("D. 纯逻辑复算")
    check("0.16×100 = 16", int(0.16 * 100) == 16)
    check("幼体 16×2 = 32", int(0.16 * 100) * 2 == 32)

    print()
    print(f"{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
