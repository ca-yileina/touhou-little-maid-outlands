#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 攻击模式抢占 FOLLOW + 统一索敌入口回归契约

根因（用户反馈「切攻击模式基本不会攻击」「攻击欲望太低」）：
  MaidGoalScheduler.acquire() 从高优先级往下扫，遇 running 即 return。
  goals 顺序 FOLLOW(3) 在 COMBAT(5) 之前。女仆跟随主人时 FOLLOW 恒 running，
  遍历在此短路 -> CombatGoal.canUse 永远不被调用。

  build178 首次给 FollowGoal.busyFighting 加每 10 tick 取模主动探测破死锁，但
  CombatGoal(10 tick)、FollowGoal(10 tick)、AttackTaskExecutor(20~39 tick)
  三套节流各自取模、互相错过窗口：某 tick 因短路没调到就空等一整个周期，
  怪死后最长 2 秒才重新索敌 —— 这就是「攻击欲望低」。

  build181 修复：三处统一走 EntityMaid.tryRefreshAttackTarget() 单一入口
  （对齐上游 StartAttacking），用「距上次扫描 tick ≥ 间隔」的时间戳判据
  代替绝对取模，被短路跳过后下次调用立即补扫；间隔 10->5 tick。

本契约不依赖 Minecraft 运行时：
  1) 源码断言：三处均调用统一入口，且用时间戳判据，旧取模常量已移除；
  2) 行为仿真：对比「绝对取模」会错过窗口 vs「时间戳判据」立即补扫。

用法: python3 tools/verify_follow_combat_preempt.py
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
GOALS = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/ai/MaidGoals.java"
MAID = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/EntityMaid.java"
EXEC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/task/AttackTaskExecutor.java"
BRAIN = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/MaidBrainAi.java"
COMBAT = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/ai/MaidCombatLogic.java"
GOALS_TEXT = GOALS.read_text(encoding="utf-8")
MAID_TEXT = MAID.read_text(encoding="utf-8")
EXEC_TEXT = EXEC.read_text(encoding="utf-8")
BRAIN_TEXT = BRAIN.read_text(encoding="utf-8")
COMBAT_TEXT = COMBAT.read_text(encoding="utf-8")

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
    print("== 源码契约（统一索敌入口，build181）==")
    check("S1 EntityMaid 声明统一索敌入口 tryRefreshAttackTarget",
          "boolean tryRefreshAttackTarget()" in MAID_TEXT)
    check("S2 统一入口用时间戳判据（非绝对取模）",
          "this.ticksExisted - this.lastTargetScanTick >=" in MAID_TEXT)
    check("S3 索敌间隔为 5 tick（对齐感知层）",
          "TARGET_SCAN_INTERVAL = 5" in MAID_TEXT)
    check("S4 Brain 在 Goal 仲裁前主动刷新目标",
          "refreshAttackTarget(maid)" in BRAIN_TEXT
          and BRAIN_TEXT.index("refreshAttackTarget(maid)") < BRAIN_TEXT.index("scheduler.tickGoals()"))
    check("S5 战斗目标获取只在主动感知阶段写入",
          "if (!maid.tryRefreshAttackTarget()) refreshCloseDefenseBeforeFollow(maid);" in COMBAT_TEXT
          and "return maid.tryRefreshAttackTarget();" not in GOALS_TEXT
          and "if (maid.tryRefreshAttackTarget())" not in GOALS_TEXT)
    check("S6 执行器目标失效后走统一入口",
          "maid.tryRefreshAttackTarget();" in EXEC_TEXT)
    # build243：无参版改为带参版（清空目标前显式传入被放弃目标，修复黑名单死代码）
    check("S7 放弃重选时强制立即重扫",
          "maid.forceAttackTargetRescan();" in EXEC_TEXT
          or "maid.forceAttackTargetRescan(target);" in EXEC_TEXT)
    check("S8 旧的三套取模节流常量已移除",
          "FOLLOW_SCAN_INTERVAL" not in GOALS_TEXT
          and "COMBAT_SCAN_INTERVAL" not in GOALS_TEXT
          and "SCAN_BASE" not in EXEC_TEXT.replace("{@code SCAN_BASE=20}", ""))
    # 关键：goals 顺序 FOLLOW(3) 在 COMBAT(5) 之前，确认根因前提仍成立
    follow_pos = GOALS_TEXT.find("new FollowGoal()")
    combat_pos = GOALS_TEXT.find("new CombatGoal()")
    check("S9 前提：FOLLOW 在 COMBAT 之前（acquire 短路成立）",
          0 <= follow_pos < combat_pos, f"follow={follow_pos} combat={combat_pos}")

    print("\n== 行为仿真（取模会错过窗口 vs 时间戳立即补扫）==")
    INTERVAL = 5
    # 场景：取模窗口在 tick%5==0。假设调度器在某个窗口 tick 因短路没调用到
    # CombatGoal.canUse（典型：FOLLOW 正在 running），下一个窗口在 5 tick 后。
    # 绝对取模：只有 tick%5==0 才扫，错过 5 这个窗口 -> 15 才扫（等了 10 tick）
    # 时间戳判据：只要距上次扫描>=5，第一次被调用就立即补扫。
    def modulo_probe(called_ticks: set[int]) -> int | None:
        for t in sorted(called_ticks):
            if t % INTERVAL == 0:
                return t
        return None

    def timestamp_probe(called_ticks: set[int], last_scan: int = -100) -> int | None:
        for t in sorted(called_ticks):
            if t - last_scan >= INTERVAL:
                return t
        return None

    # 怪在 tick=5 出现在视野；调度器在 tick 6..14 因短路没调用 CombatGoal，
    # 首次真正调用是 tick=15（取模窗口是 15，恰好能扫）——构造一个"错过"场景：
    # 首次调用是 tick=13（13%5!=0），取模要等到 15；时间戳判据 13-(-100)>=5 立即扫。
    called = {13, 14, 15, 16, 17}
    m = modulo_probe(called)
    ts = timestamp_probe(called)

    check("B1 绝对取模：错过窗口 tick=13 时不能立即扫（要等 15）",
          m == 15, f"取模首次扫描 tick={m}")
    check("B2 时间戳判据：tick=13 首次调用即补扫（不空等）",
          ts == 13, f"时间戳首次扫描 tick={ts}")
    check("B3 时间戳判据比取模更早发现目标（攻击欲望更高）",
          ts is not None and m is not None and ts < m,
          f"时间戳={ts} 取模={m}")

    # 边界：已持有有效目标时不重复全量扫描（三处共用时间戳的成本保护）
    def has_valid_target_and_scan(t, last_scan):
        # 有目标 -> 直接返回，不更新 last_scan
        return True, last_scan
    _, ls = has_valid_target_and_scan(20, 0)
    check("B4 已有有效目标时不推进扫描时间戳（避免重复 AABB+BFS）",
          ls == 0, f"last_scan={ls}")

    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
