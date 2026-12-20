#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
AI 加固门禁（第三轮）——修复两个能导致「女仆原地不动」的确凿 bug：

A. ESCAPE(HazardGoal) 不可达安全点死锁
   escapeHazard 找安全点只验方块能站、不验走得过去。选到隔墙点时
   moveTo 退化直走顶墙，但 escapeHazard 仍返回 true → giveUpAt 永不推进
   → priority 0 的 ESCAPE 永久霸占调度器 → 饿死所有其他 Goal。
   修复契约：
   - escapeHazard 里对候选安全点调用 canReach 验证可达；
   - 不可达时按「找不到安全点」处理（返回 false 让调用方推进 giveUpAt）；
   - HazardGoal 增加运行超时兜底（连续 running 超过阈值强制让位）。

B. CombatGoal 无目标仍永久占位
   canUse 只判 isCombatTask && !sitting && working，无敌人时 COMBAT(5) 恒 running，
   饿死所有更低优先级 Goal，且 hasIntent 特判让自救层不介入 → 战斗女仆永站桩。
   修复契约：
   - CombatGoal.canUse 增加「有有效攻击目标」判据。

旧代码本门禁全部 FAIL；修复后应全 PASS。
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
GOALS = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/ai/MaidGoals.java"
MOVE = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/ai/MaidMovement.java"

passed = 0
failed = 0


def check(name, cond, why=""):
    global passed, failed
    if cond:
        passed += 1
        print(f"  PASS  {name}")
    else:
        failed += 1
        print(f"  FAIL  {name}" + (f"  ← {why}" if why else ""))


def method_body(src, header_regex, max_lines=70):
    m = re.search(header_regex, src, re.M)
    if not m:
        return ""
    start = m.start()
    # 从方法声明后的第一个 { 开始配平
    brace = src.find("{", m.end() - 1)
    if brace < 0:
        return ""
    depth = 0
    for i in range(brace, min(len(src), brace + max_lines * 200)):
        if src[i] == "{":
            depth += 1
        elif src[i] == "}":
            depth -= 1
            if depth == 0:
                return src[start:i + 1]
    return src[brace:brace + max_lines * 120]


goals = GOALS.read_text(encoding="utf-8")
move = MOVE.read_text(encoding="utf-8")

print("A. ESCAPE 不可达安全点死锁")
escape = method_body(move, r"public static boolean escapeHazard\(EntityMaid maid\)")
# 修复：escapeHazard 内出现 canReach 校验
check("escapeHazard 校验安全点可达性",
      "canReach" in escape,
      "选到隔墙安全点仍返回 true → ESCAPE 永久霸占")
# 可达性校验作用于 safe 候选点（canReach(maid, safe...) 或先算可达再 moveTo）
check("canReach 作用于候选安全点",
      bool(re.search(r"canReach\s*\([^;]*safe", escape)),
      "canReach 调用必须使用候选安全点坐标")

hz = method_body(goals, r"public static final class HazardGoal implements MaidGoal", 120)
# 修复：HazardGoal 用 start() 记录起始 tick，canContinue 里判定运行超时兜底
# （不能只靠 giveUpAt —— 那是「找不到安全点」的退避，不是「安全点找到但走不到」的兜底）
check("HazardGoal 有运行超时兜底字段",
      bool(re.search(r"(hazardStartTick|escapeStartTick|runStartTick|HAZARD_TIMEOUT|ESCAPE_TIMEOUT)", hz)),
      "仅靠 giveUpAt 无法覆盖「找到安全点但走不到」的永久占位")
check("HazardGoal canContinue 含超时判定",
      "canContinue" in hz and re.search(r"(hazardStartTick|escapeStartTick|runStartTick).*canContinue|canContinue.*(Timeout|TIMEOUT|runStartTick|hazardStartTick|escapeStartTick)",
                                        hz, re.S) is not None
      or ("canContinue" in hz and re.search(r"ticksExisted\s*-\s*\w*[Ss]tart\w*\s*[<>]", hz) is not None),
      "canContinue 未用起始 tick 做超时兜底")

print("B. CombatGoal 无目标占位")
combat = method_body(goals, r"public static final class CombatGoal implements MaidGoal", 45)
combat_use = method_body(combat, r"public boolean canUse\(EntityMaid maid, MaidPerception p\)")
# canUse 必须要求「有合法攻击目标」才接管，避免无敌人时 COMBAT 恒 running
# build181：目标判据统一收敛到 maid.tryRefreshAttackTarget()（内部含
# getAttackTarget/isValidTarget/findAttackTarget），旧版是内联 getAttackTarget。
has_target = bool(re.search(r"tryRefreshAttackTarget|getAttackTarget\s*\(\s*\)|findAttackTarget|hasAttackTarget", combat_use))
check("CombatGoal.canUse 要求有效攻击目标",
      has_target,
      "无敌人时 COMBAT 仍 running 饿死所有低优先级 Goal")

print("=" * 60)
print(f"{passed} PASS / {failed} FAIL")
sys.exit(0 if failed == 0 else 1)
