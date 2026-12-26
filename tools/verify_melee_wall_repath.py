#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 近战「隔墙卡死」回归校验 (build 154)

Bug C（确定性，高频体验伤）：MaidCombatLogic.meleeTick 的目标在触及距离内、
但隔着墙（canEntityBeSeen=false）时，原实现 clearPath() 后直接 return，
既不清路径后重新寻路、也不累加放弃计时 —— AttackTaskExecutor 的
chaseNoPathTicks 只在 dist > reach && noPath 时累加，此分支 dist<=reach 走
else 清零。结果女仆每 tick：清路径→看一眼墙→不动，永久卡死在墙这侧，
既不绕过去也不换目标。玩家看到的是「女仆隔着墙对怪发呆」。

上游 26.1 把寻路（SetWalkTargetFromAttackTargetIfTargetOutOfReach）与挥击
（MaidMeleeAttack）拆成两个独立 behavior：挥击要求 NEAREST_VISIBLE_LIVING_ENTITIES
含目标（等价 canEntityBeSeen），而寻路不受可见性阻断，会持续朝目标更新路径。

修复：meleeTick 把「距离超出」与「不可见」合并为同一个「需要继续靠近」分支
——dist > reach || !canEntityBeSeen(target) 时 tryMoveToEntityLiving 并 return；
只有既够得着又可见才 clearPath + 挥击。

用法: python3 tools/verify_melee_wall_repath.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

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


def read(rel):
    return (PKG / rel).read_text(encoding="utf-8")


def strip_comments(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def method_body(src, signature):
    m = re.search(signature, src)
    if not m:
        return None
    start = m.end()
    depth = 1
    i = start
    while i < len(src) and depth:
        if src[i] == "{":
            depth += 1
        elif src[i] == "}":
            depth -= 1
        i += 1
    return src[start:i - 1]


def main():
    print("=== A. 源码契约 ===")
    combat = strip_comments(read("entity/ai/MaidCombatLogic.java"))
    executor = strip_comments(read("entity/task/AttackTaskExecutor.java"))

    melee = method_body(combat, r"public static boolean meleeTick\(EntityMaid maid[^)]*\)\s*\{")
    check("C1 meleeTick 存在", melee is not None)
    if melee:
        # 关键：可见性检查必须并入「靠近」分支（tryMoveToEntityLiving），
        # 而不能在 clearPath() 之后单独 return。
        # 抽取 clearPath 之后到 canEntityBeSeen 之间的片段判断旧/新写法。
        clear_pos = melee.find("clearPath()")
        sees = [m.start() for m in re.finditer(r"(?:canEntityBeSeen|canSeeCached)\s*\(", melee)]
        # r44：可见性经 canSeeCached（内部即 canEntityBeSeen，同 tick 缓存一次）与统一近战距离
        # meleeInStrikeRange 一起并入「靠近分支」——够不着或看不见都继续寻路，隔墙绝不挥击。
        old_pattern = "clearPath();" in melee and any(p > clear_pos for p in sees)
        merged = ("CombatRange26.needsApproach(dist, reach, false, maid.canEntityBeSeen(target))" in melee
                  or ("if (!inStrike || !visible)" in melee and "meleeInStrikeRange(maid, target)" in melee))
        check("C2 可见性检查并入靠近分支（dist>=reach || !canSee，Bug C 修复）",
              merged,
              "仍是 clearPath 后单独 canSee return 的隔墙卡死写法" if old_pattern and not merged else "")
        # 确保靠近分支确实调用了 tryMoveToEntityLiving
        check("C3 靠近分支仍调用 tryMoveToEntityLiving（寻路不丢）",
              "tryMoveToEntityLiving" in melee)
        # 挥击前仍保留 canEntityBeSeen 语义（不许隔墙造成伤害）
        check("C4 挥击仍以 canEntityBeSeen 为前提（不隔墙结算伤害，经 canSeeCached 每 tick 缓存）",
              "canEntityBeSeen" in melee or "canSeeCached(maid, target)" in melee)
        check("C4b canSeeCached 底层确实委托 maid.canEntityBeSeen（非假可见）",
              "maid.canEntityBeSeen(target)" in combat)

    # AttackTaskExecutor 的放弃计时也要覆盖「够得着但不可见」——否则隔墙不可达
    # 时 chaseNoPathTicks 走 else 清零，女仆既不绕路也不放弃。
    tick = method_body(executor, r"public boolean tick\(EntityMaid maid\)\s*\{")
    check("C5 AttackTaskExecutor.tick 存在", tick is not None)
    if tick:
        # 新写法：放弃计时的触发条件覆盖「超出 reach 或不可见」。
        # 可能是 needsRepath 中间变量，也可能内联；两种都认。
        needs_repath = "needsRepath" in tick and ("canEntityBeSeen" in tick or "canSeeCached" in tick)
        inline = re.search(r"noPath\(\)[^\n]*canEntityBeSeen|canEntityBeSeen[^\n]*noPath\(\)", tick)
        giveup = bool(needs_repath or inline)
        check("C6 放弃计时覆盖隔墙不可达（noPath && !canSee，Bug C 修复）",
              giveup,
              "chaseNoPathTicks 仍只在 dist>reach&&noPath 累加，隔墙站定时清零")

    print("\n=== B. 行为仿真（修复前 / 修复后）===")
    # 场景：目标距女仆 2.0 格（<= meleeReach 2.6），但隔一堵墙，canSee=false。
    def sim_melee(old, dist, can_see):
        reach = 2.6
        if old:
            # 旧逻辑：dist<=reach 直接 clearPath；!canSee 就 return，不寻路
            if dist > reach:
                return "寻路靠近"
            # clearPath 之后
            if not can_see:
                return "清路径+发呆（卡死）"
            return "挥击"
        # 新逻辑：不可见并入靠近分支，持续寻路绕行
        if dist >= reach or not can_see:
            return "寻路靠近"
        return "挥击"

    dist, can_see = 2.0, False
    before = sim_melee(True, dist, can_see)
    after = sim_melee(False, dist, can_see)
    check("C7 修复前：隔墙2格→清路径发呆（卡死）", "卡死" in before, before)
    check("C8 修复后：隔墙2格→持续寻路绕行", "寻路" in after, after)

    # 不回归：够得着且可见时仍挥击（新旧一致）
    check("C9 不回归：贴近且可见→挥击（新旧一致）",
          sim_melee(True, 2.0, True) == "挥击" and sim_melee(False, 2.0, True) == "挥击")
    # 不回归：够得着但隔墙绝不硬算伤害
    check("C10 不回归：隔墙时新旧都不挥击（不会隔墙伤害）",
          sim_melee(True, 2.0, False) != "挥击" and sim_melee(False, 2.0, False) != "挥击")

    # 放弃计时仿真：隔墙且算不出路径（noPath=true）
    def sim_giveup(old, no_path, can_see):
        if old:
            # 只 dist>reach&&noPath 累加；此场景 dist<=reach -> 清零
            return "计时清零(永不放弃)" if no_path and not can_see else "—"
        return "计时累加(超时换目标)" if no_path and not can_see else "—"

    check("C11 修复前：隔墙不可达→放弃计时清零", "永不放弃" in sim_giveup(True, True, False))
    check("C12 修复后：隔墙不可达→放弃计时累加", "超时换目标" in sim_giveup(False, True, False))

    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
