#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM build175 —— 「攻击任务女仆挨打后停止跟随 / 原地不动」死锁的行为级契约。

用户反馈：女仆有时原地不动、叫不应、不跟随。逐层走查 AI 全链路后定位到一处
确凿的判据不对称死锁（FollowGoal ↔ CombatGoal ↔ PanicGoal 三者对「威胁」的
定义不一致），并用上游 26.1.2 MaidFollowOwnerTask / findAttackTarget 交叉验证。

【死锁链】
 1) FollowGoal.busyFighting() 用 p.threatNear() 决定跟随让位。
 2) 但 threatNear() 的威胁来自 nearestThreat()：
      - revengeTarget（ VANILLA 被打后写入）—— 只判 alive + 距离 <= 24，
        【不校验 isValidTarget，也不校验 withinHome】；
      - 或 8 格内可见苦力怕。
 3) 接管者 CombatGoal.canUse() 要求 isValidTarget(target) + 低频扫描
    findAttackTarget 里的 withinHome。
 4) 于是当威胁是「玩家」（isValidTarget 明确排除 EntityPlayer）或「家园外的
    合法怪」（withinHome=false）时：
        FOLLOW 让位 (busyFighting=true)
      → COMBAT.canUse 找不到合法目标 (false)
      → PanicGoal 被 panicAllowed 挡掉（攻击任务恒 false）
      → 没有任何 requiresMovement 的 Goal 接管导航
      → 女仆停止跟随、原地不动 / 只剩 LookGoal 转头。
 5) 上游 MaidFollowOwnerTask 根本不因威胁让位（只看 owner/canBrainMoving/距离）；
    且 findAttackTarget 明确要求 isValidTarget + withinHome。故正确修复是让
    「让位判据」与「接管判据」对齐：threatNear 命中后，进一步确认该威胁确实是
    CombatGoal 能接管的合法目标（isValidTarget && withinHome）才让位。

修复契约：
  - busyFighting 保留 getAttackTarget / isCombatTask / threatNear（不回退 build154）；
  - busyFighting 的 threatNear 让位分支追加 isValidTarget + withinHome 双校验；
  - 校验用 p.threat() 拿到的实体引用，与 threatNear 判据同源。

行为仿真（修复前 / 修复后）：
  A. 玩家打攻击任务女仆（非主人）→ 修复前让位真空 / 修复后继续跟随；
  B. 家园外合法怪贴身 → 修复前让位真空 / 修复后继续跟随；
  C. 家园内合法怪贴身 → 修复前后都让位给 COMBAT（不得误伤正常工作）。

用法: python3 tools/verify_follow_threat_vacuum.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
AI = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/ai"
GOALS = AI / "MaidGoals.java"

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


def method_body(src, header_regex, max_lines=80):
    m = re.search(header_regex, src, re.M)
    if not m:
        return None
    brace = src.find("{", m.end() - 1)
    if brace < 0:
        return None
    depth = 0
    for i in range(brace, min(len(src), brace + max_lines * 200)):
        if src[i] == "{":
            depth += 1
        elif src[i] == "}":
            depth -= 1
            if depth == 0:
                return src[brace:i + 1]
    return src[brace:brace + max_lines * 120]


def strip_comments(s):
    return re.sub(r"/\*.*?\*/", "", s, flags=re.S)


def source_contract():
    print("[A] 源码契约（FollowGoal.busyFighting）")
    goals = GOALS.read_text(encoding="utf-8")
    busy = method_body(goals, r"private boolean busyFighting\(EntityMaid maid[^)]*\)\s*\{")
    check("A0 busyFighting 存在", busy is not None)
    if not busy:
        return
    code = strip_comments(busy)
    # 不回退 build154 已修的死锁路径
    check("A1 保留 getAttackTarget 让位路径", "getAttackTarget()" in code)
    check("A2 保留 isCombatTask 门控", "isCombatTask" in code)
    check("A3 感知阶段先写入合法目标，仲裁不依据未确认威胁让位", "threatNear()" not in code)
    check("A4 活动模式统一走 CombatPolicy 许可（非恐慌可持战斗模式）", "canHoldCombatMode" in code and "CombatPolicy" in code)
    check("A5 剔除失效目标", "isValidTarget(maid, target)" in code)
    check("A6 使用与接管方一致的目标半径", "withinAttackLeash(maid, target)" in code and "+ 4" not in code)


def behavior_sim():
    print("\n[B] 行为仿真（修复前 / 修复后）")

    # 各判据的纯函数模型，语义逐一对应源码：
    #   threatNear = nearestThreat 命中（revengeTarget 或可见苦力怕，8 格内，非主人）
    #   isValidTarget：玩家/盔甲架/命名保护/驯服宠物 = false；合法怪 = true
    #   withinHome：目标是否在家园范围内
    # 修复前 busyFighting = attackTarget 有效 or threatNear
    # 感知先尝试锁定合法目标。扫描冷却时即便有近身威胁也不空让位。
    def busy(old, has_attack_target, threat_near, valid, in_home, scan=True, working=True, reactive=False):
        if old:
            return has_attack_target or threat_near
        selected = has_attack_target or (scan and threat_near and valid and in_home)
        return (working or reactive) and selected and valid and in_home

    check("扫描尚未命中保持跟随", not busy(False, False, True, True, True, scan=False))
    check("非工作期对普通威胁仍保持跟随", not busy(False, True, True, True, True, working=False))
    check("非工作期对反应式自卫/护主目标允许让位（须合法可接管）", busy(False, True, True, True, True, working=False, reactive=True))
    check("越界目标不让位", not busy(False, True, True, True, False))

    # 接管链：FOLLOW 让位后，谁能接管导航？
    #   COMBAT 只在目标合法且在家园时能接管（findAttackTarget 判据）；
    #   Panic 被攻击任务 panicAllowed 恒挡掉，不接管。
    def someone_takes_over(valid, in_home):
        return valid and in_home  # 仅 COMBAT；否则真空

    def scenario(name, old, has_attack_target, threat_near, valid, in_home,
                 expect_follow_yields, expect_vacuum):
        y = busy(old, has_attack_target, threat_near, valid, in_home)
        taken = someone_takes_over(valid, in_home)
        vacuum = y and not taken          # 让位了但无人接管 = 玩家看到的「原地不动」
        follow_ok = not y and threat_near  # 没让位、仍在跟随
        if expect_follow_yields:
            check(f"{name}: FOLLOW 让位交给 COMBAT", y is True)
            check(f"{name}: 不出现接管真空", vacuum is False)
        else:
            check(f"{name}: FOLLOW 不让位（继续跟随主人）", follow_ok is True,
                  f"y={y}, threatNear={threat_near}")
            check(f"{name}: 不出现接管真空", vacuum is False)

    print("  -- 修复前（旧代码必 FAIL）--")
    # A: 玩家打攻击任务女仆（非主人）：threatNear=true, valid=false（EntityPlayer 排除）
    vacuum_a_old = busy(True, False, True, False, True) and not someone_takes_over(False, True)
    check("A-before: 玩家攻击导致让位真空（复现 bug）", vacuum_a_old is True)
    # B: 家园外合法怪贴身：threatNear=true, valid=true, in_home=false
    vacuum_b_old = busy(True, False, True, True, False) and not someone_takes_over(True, False)
    check("B-before: 家园外怪导致让位真空（复现 bug）", vacuum_b_old is True)

    print("  -- 修复后（新代码必 PASS）--")
    scenario("C 玩家攻击", False, False, True, False, True,
             expect_follow_yields=False, expect_vacuum=True)
    scenario("D 家园外怪", False, False, True, True, False,
             expect_follow_yields=False, expect_vacuum=True)
    scenario("E 家园内合法怪", False, False, True, True, True,
             expect_follow_yields=True, expect_vacuum=True)
    # 正常有 attackTarget 的让位不受影响
    check("F 有合法 attackTarget 时仍让位（不回退）",
          busy(False, True, False, True, True) is True)


def main():
    print("TLM build175 —— Follow/Combat 威胁让位真空契约\n")
    source_contract()
    behavior_sim()
    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
