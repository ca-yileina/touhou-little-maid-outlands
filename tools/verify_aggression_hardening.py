#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 攻击欲望加固契约 (build181)

用户反馈「实机测试女仆攻击欲望太低」「战斗逻辑最影响体验」。

对照上游 26.1 实证：
  - 上游攻击行为 = StartAttacking.create(hasWeapon, findFirstValidAttackTarget)
    + StopAttackingIfTargetInvalid + MaidMeleeAttack，在 WORK 活动的 Priority 5。
  - StartAttacking 每 tick 从 sensor 缓存(NearVisibleLivingEntities)决策，
    sensor 周期性刷新缓存；「决策频率」与「扫描频率」解耦。
  - 攻击目标一旦发现立即写 ATTACK_TARGET 记忆，后续行为每 tick 读它。

本地 build180 的差距（攻击欲望低的根因）：
  - 没有单一索敌入口，索敌散在 3 处：FollowGoal.busyFighting(每10tick取模)、
    CombatGoal.canUse(每10tick取模)、AttackTaskExecutor(20~39tick取模)。
  - 取模节流遇 acquire() 短路会错过窗口，空等整个周期；怪死后最长 2 秒
    才重新索敌。

build181 修复：
  - EntityMaid.tryRefreshAttackTarget() 统一索敌入口（对齐 StartAttacking 单一职责）。
  - 时间戳判据「距上次扫描>=5 tick」，短路后下次调用立即补扫。
  - 三处调用者全部改走统一入口，移除各自节流常量/字段。

本契约做源码级断言，不依赖 Minecraft 运行时。
用法: python3 tools/verify_aggression_hardening.py
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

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


def main():
    maid = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/EntityMaid.java").read_text(encoding="utf-8")
    combat = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/ai/MaidCombatLogic.java").read_text(encoding="utf-8")
    goals = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/ai/MaidGoals.java").read_text(encoding="utf-8")
    execu = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/task/AttackTaskExecutor.java").read_text(encoding="utf-8")
    brain_ai = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/MaidBrainAi.java").read_text(encoding="utf-8")

    print("== 单一索敌入口（对齐上游 StartAttacking）==")
    check("A1 统一入口存在且返回「是否持有合法目标」",
          "public boolean tryRefreshAttackTarget()" in maid)
    check("A2 入口复用 MaidCombatLogic.isValidTarget/findAttackTarget（不复制索敌逻辑）",
          "MaidCombatLogic" in maid and "findAttackTarget(this)" in maid)
    check("A3 发现目标后立即 setAttackTarget（写记忆，对齐 ATTACK_TARGET）",
          "this.setAttackTarget(target);" in maid)
    check("A4 强制重扫方法存在（放弃不可达目标时用）",
          "public void forceAttackTargetRescan()" in maid)

    print("\n== 时间戳判据（消除取模错过窗口）==")
    check("T1 用 tick 差判据而非绝对取模",
          "this.ticksExisted - this.lastTargetScanTick >=" in maid)
    check("T2 间隔常量为 5 tick（0.25s，与感知层一致）",
          "TARGET_SCAN_INTERVAL = 5" in maid)
    check("T3 字段是服务端纯逻辑状态（无 dataManager 同步）",
          "lastTargetScanTick" in maid
          and "dataManager.register(LAST_TARGET" not in maid)
    check("T4 无旧的独立取模节流（10/20~39 tick）残留",
          "FOLLOW_SCAN_INTERVAL" not in goals
          and "COMBAT_SCAN_INTERVAL" not in goals
          and "nextInt(SCAN_BASE)" not in execu)

    print("\n== 三处调用者全部收敛 ==")
    check("C1 Brain 决策前主动刷新战斗目标",
          "refreshAttackTarget(maid)" in brain_ai
          and brain_ai.index("refreshAttackTarget(maid)") < brain_ai.index("scheduler.tickGoals()"))
    check("C2 CombatGoal / FollowGoal 判定不再写目标黑板",
          "return maid.tryRefreshAttackTarget();" not in goals
          and "if (maid.tryRefreshAttackTarget())" not in goals
          and "withinAttackLeash(maid, target)" in goals)
    check("C3 执行器失效重扫走统一入口",
          "maid.tryRefreshAttackTarget();" in execu)
    # build243：无参版改为带参版（清空目标前显式传入被放弃目标，修复黑名单死代码）
    check("C4 执行器放弃重选强制立即重扫",
          "maid.forceAttackTargetRescan();" in execu
          or "maid.forceAttackTargetRescan(target);" in execu)

    print("\n== 战斗主体未被破坏（回归保护）==")
    check("R1 三层索敌仍在（反击/护主/扫描）",
          "getRevengeTarget()" in combat
          and "getLastAttackedEntity()" in combat
          and "scanNearestVisible" in combat)
    check("R2 近战冷却按攻速换算仍在",
          "meleeCooldown" in combat and "ATTACK_SPEED" in combat)
    check("R3 举盾格挡仍每 tick 驱动",
          "updateShieldBlock()" in maid or "updateShieldBlock" in maid)
    all_java = "".join(f.read_text(encoding="utf-8") for f in (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid").rglob("*.java"))
    check("R4 r35：苦力怕躲女仆已删除，改由女仆苦力怕条令（CreeperDoctrine/MaidCreeperDefense）",
          "extends EntityAIAvoidEntity<EntityMaid>" not in all_java
          and "CreeperAvoidMaidGoal" not in all_java
          and "isCreeperFusing" not in combat
          and "CREEPER_SAFE_DISTANCE" not in combat
          and "8.0D * 8.0D" in combat
          and "MaidCreeperDefense" in all_java)
    check("R5 横扫攻击仍在",
          "sweepAttack" in combat)

    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
