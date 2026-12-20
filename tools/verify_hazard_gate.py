#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM build163 —— 危险地形自救「门控 / 执行判据一致」行为级契约。

真实缺陷：build158 给执行层 MaidMovement.escapeHazard 补了 feet.down() 检查
（女仆被推落到岩浆块 / 仙人掌顶端时，危险方块恰在脚正下方一格），但门控层
MaidPerception.checkHazard 仍只查 feet / feet.up。危险在 feet.down 时：
  checkHazard=false → HazardGoal.canUse=false → 目标不启动
  → escapeHazard 的 feet.down 补检永远走不到 → 女仆站在岩浆块上持续掉血不自救。

本契约做两件事：
  A. 源码契约：门控层与执行层都必须检查 feet.down()；
  B. 行为仿真：对「危险在脚下实体格」这一输入，旧判据漏报、新判据命中。

用法：python3 tools/verify_hazard_gate.py
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
PERCEPT = PKG / "entity/ai/MaidPerception.java"
MOVE = PKG / "entity/ai/MaidMovement.java"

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


def block_at(level, pos):
    """仿真世界：level 是 {BlockPos: 危险类型} 字典。"""
    return level.get(pos, "AIR")


def is_hazard(block):
    return block in {"FIRE", "LAVA", "FLOWING_LAVA", "CACTUS", "MAGMA"}


def check_hazard_gate(level, feet, burning=False, in_lava=False, check_down=False):
    """门控层判据仿真。check_down 切换修复前/后行为。"""
    if burning or in_lava:
        return True
    probe = [feet, (feet[0], feet[1] + 1, feet[2])]
    if check_down:
        probe.append((feet[0], feet[1] - 1, feet[2]))
    return any(is_hazard(block_at(level, p)) for p in probe)


def source_contract():
    print("[A] 源码契约（门控与执行判据一致）")
    percept = PERCEPT.read_text(encoding="utf-8")
    move = MOVE.read_text(encoding="utf-8")

    # 门控层：checkHazard 必须含 feet.down()
    chk_start = percept.find("private static boolean checkHazard")
    chk = percept[chk_start:percept.find("\n    }", chk_start)]
    check("门控 checkHazard 检查 feet.down()",
          "feet.down()" in chk, "build163 修复");
    check("门控 checkHazard 仍检查 feet 与 feet.up()",
          "isHazardBlock(maid, feet)" in chk and "isHazardBlock(maid, feet.up())" in chk)
    check("门控 checkHazard 保留 isBurning/isInLava 早退",
          "maid.isBurning()" in chk and "maid.isInLava()" in chk)

    # 执行层：escapeHazard 必须含 feet.down()（build158 已有，不能被回退）
    esc_start = move.find("public static boolean escapeHazard")
    esc = move[esc_start:move.find("\n    }", esc_start) + 6]
    check("执行 escapeHazard 检查 feet.down()（build158 未回退）",
          "feet.down()" in esc)

    # 两侧危险方块集合必须一致：MAGMA 是 build158 新增的关键项
    check("门控 isHazardBlock 含 MAGMA", "Blocks.MAGMA" in percept)
    check("执行 isHazard(Material) 隐含 magma 判定（MAGMA 方块入列）",
          "Blocks.MAGMA" in move)


def behavior_contract():
    print("[B] 行为仿真（旧判据漏报 / 新判据命中）")
    feet = (3, 64, 5)
    down = (3, 63, 5)

    # 场景1：女仆站在岩浆块顶端，危险方块在 feet.down
    level_magma_below = {down: "MAGMA"}
    old = check_hazard_gate(level_magma_below, feet, check_down=False)
    new = check_hazard_gate(level_magma_below, feet, check_down=True)
    check("脚下实体格=岩浆块：旧门控漏报（False）", old is False)
    check("脚下实体格=岩浆块：新门控命中（True）", new is True)

    # 场景2：仙人掌同理
    level_cactus_below = {down: "CACTUS"}
    check("脚下实体格=仙人掌：旧门控漏报",
          check_hazard_gate(level_cactus_below, feet, check_down=False) is False)
    check("脚下实体格=仙人掌：新门控命中",
          check_hazard_gate(level_cactus_below, feet, check_down=True) is True)

    # 场景3：危险在 feet / feet.up，旧新都命中（无回归）
    for label, pos in (("脚所在格", feet), ("头顶格", (3, 65, 5))):
        lvl = {pos: "FIRE"}
        check(f"危险在{label}：旧门控命中（无回归）",
              check_hazard_gate(lvl, feet, check_down=False) is True)
        check(f"危险在{label}：新门控命中（无回归）",
              check_hazard_gate(lvl, feet, check_down=True) is True)

    # 场景4：完全安全地面，旧新都不误报
    check("安全地面：新门控不误报",
          check_hazard_gate({}, feet, check_down=True) is False)

    # 场景5：燃烧早退优先于方块检查
    check("燃烧中：即使脚下安全也命中（早退）",
          check_hazard_gate({}, feet, burning=True, check_down=True) is True)


def main():
    print("== TLM build163 危险地形自救门控契约 ==")
    source_contract()
    behavior_contract()
    print(f"\n结果：{PASS} 通过 / {FAIL} 失败")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
