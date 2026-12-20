#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM build159 —— 寻路卡死修复的行为级契约（纯函数仿真，不依赖 Minecraft）。

针对玩家反馈「女仆有时候一直卡在一个地方不动」，验证四处咬合逻辑矛盾已闭环：

  根因1 越卡越不救：旧 hasIntent = 有路径||MoveHelper跑，寻路失败(noPath)时为 false
         → 自救关闭。修：主判据改为目标层 wantsMovement（她本该在动）。
  根因2 recoveries 归零：旧 clearPath 后 noPath→意图丢失→reset→计数清零。
         修：意图不再依赖导航器状态，clearPath 不打断计数。
  根因3 FOLLOW 落空：旧全局层在 FOLLOW 时 reset 排除，FOLLOW 卡住没人管。
         修：全局层覆盖所有场景，含 FOLLOW。
  根因4 二级兜底死代码：旧 dist>12 与 FollowGoal 的 dist>startDistance+4 互斥。
         修：阈值降到 6，补上 dist 6~10 盲区。

同时给出「修复前/后」对照仿真，证明旧逻辑在典型卡死输入下确实失效、新逻辑确实生效。
用法：python3 tools/verify_stuck_fix_build159.py
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
BRAIN = PKG / "entity/MaidBrainAi.java"
SCHED = PKG / "entity/ai/MaidGoalScheduler.java"
GOALS = PKG / "entity/ai/MaidGoals.java"
REC = PKG / "entity/ai/MaidStuckRecovery.java"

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


# ---------------------------------------------------------------------------
# A. 源码契约：四处改动必须真实存在
# ---------------------------------------------------------------------------
def source_contract():
    print("[A] 源码契约（改动真实存在）")
    brain = BRAIN.read_text(encoding="utf-8")
    sched = SCHED.read_text(encoding="utf-8")
    goals = GOALS.read_text(encoding="utf-8")
    rec = REC.read_text(encoding="utf-8")

    # 根因1：意图主判据 = 目标层
    check("根因1 MaidBrainAi 用 wantsMovement 作为意图主判据",
          "scheduler.wantsMovement()" in brain)
    check("根因1 导航器状态降级为补充判据（保留兼容）",
          "!maid.getNavigator().noPath()" in brain and "maid.getMoveHelper().isUpdating()" in brain)
    check("根因1 scheduler 提供 wantsMovement 读 running.requiresMovement()",
          "public boolean wantsMovement()" in sched
          and "running != null && running.requiresMovement()" in sched)

    # 根因2：clearPath 不打断计数 —— 意图来源已不依赖导航器路径
    # build160：判据收敛到 MaidStuckRecovery.hasIntent 纯函数（单一调用点）
    check("根因2 意图判据收敛到 hasIntent 纯函数（clearPath 不打断计数）",
          "MaidStuckRecovery.hasIntent(goalState, scheduler.wantsMovement()," in brain
          and brain.count("MaidStuckRecovery.hasIntent(goalState,") == 1)

    # build160 新增：COMBAT 站桩误跳防护
    check("build160 MaidStuckRecovery 提供四参 hasIntent 纯函数",
          "hasIntent(String goalState, boolean wantsMovement," in rec)
    check("build160 COMBAT_STATE 常量存在",
          'COMBAT_STATE = "COMBAT"' in rec)
    check("build160 COMBAT 分支只用 hasPath||moveHelperBusy（排除站桩）",
          "if (COMBAT_STATE.equals(goalState)) {\n            return hasPath || moveHelperBusy;\n        }" in rec)

    # 根因3：FOLLOW 纳入全局自救
    check("根因3 不再对 FOLLOW 做 stuck.reset() 排除",
          "MaidStuckRecovery.FOLLOW_STATE.equals(goalState)" not in brain)
    check("根因3 stuck.tick 无条件驱动（覆盖所有 goalState）",
          "stuck.tick(maid, hasIntent," in brain)
    check("根因3 FollowGoal 私有 stuckTimer/tickStuck 已删除（避免双重自救）",
          "private int stuckTimer;" not in goals
          and "private void tickStuck(" not in goals
          and "\n            tickStuck(maid, dist);" not in goals)

    # 根因4：二级兜底阈值可达
    check("根因4 TELEPORT_DISTANCE 降到 6.0（复活二级兜底）",
          "TELEPORT_DISTANCE = 6.0D" in rec)
    check("根因4 shouldTeleport 仍限定 FOLLOW + 次数超限 + 距离",
          "FOLLOW_STATE.equals(goalState)" in rec
          and "recoveries >= MAX_RECOVERIES" in rec
          and "ownerDistance > TELEPORT_DISTANCE" in rec)


# ---------------------------------------------------------------------------
# B. 行为仿真：对照旧逻辑，证明修复不是「看起来改了」
# ---------------------------------------------------------------------------
def old_has_intent(has_path: bool, move_helper_busy: bool) -> bool:
    """修复前：MaidBrainAi 第 258 行的判据。"""
    return has_path or move_helper_busy


def new_has_intent(goal_wants_move: bool, has_path: bool, move_helper_busy: bool) -> bool:
    """修复后（build159，通用场景）：wantsMovement 为主，导航器状态为补充。"""
    return goal_wants_move or has_path or move_helper_busy


def build160_has_intent(goal_state: str, goal_wants_move: bool,
                        has_path: bool, move_helper_busy: bool) -> bool:
    """build160 最终判据：COMBAT 走专用分支（不读 wantsMovement）。"""
    if goal_state == "COMBAT":
        return has_path or move_helper_busy
    return goal_wants_move or has_path or move_helper_busy


def old_should_teleport(goal_state: str, recoveries: int, owner_dist: float) -> bool:
    """修复前：dist > 12，与 FollowGoal 即时传送(dist>10)互斥。"""
    return goal_state == "FOLLOW" and recoveries >= 3 and owner_dist > 12.0


def new_should_teleport(goal_state: str, recoveries: int, owner_dist: float) -> bool:
    """修复后：dist > 6，补上 6~10 盲区。"""
    return goal_state == "FOLLOW" and recoveries >= 3 and owner_dist > 6.0


def behavior_sim():
    print("[B] 行为仿真（修复前 vs 修复后）")

    # 场景1：寻路失败卡死 —— Goal 想移动(工作/拾取)，但 noPath 且 MoveHelper 空闲
    check("场景1 旧逻辑把寻路失败判为『无意图』（复现 bug）",
          old_has_intent(has_path=False, move_helper_busy=False) is False)
    check("场景1 新逻辑仍识别为『有意图』→ 自救启动",
          new_has_intent(goal_wants_move=True, has_path=False, move_helper_busy=False) is True)

    # 场景2：站桩/待机 —— Goal 不需要移动(LOOK/REST)，无路径
    check("场景2 新逻辑不误判站桩为卡住（requiresMovement=false）",
          new_has_intent(goal_wants_move=False, has_path=False, move_helper_busy=False) is False)

    # 场景3：clearPath 后 —— Goal 仍 running、仍要求移动，意图不应丢失
    check("场景3 clearPath 后 wantsMovement 仍为真 → recoveries 可累积",
          new_has_intent(goal_wants_move=True, has_path=False, move_helper_busy=False) is True)

    # 场景4：FOLLOW 卡在 dist=8（旧：既不即时传送(>10)，二级也不触发(>12)）
    check("场景4 旧逻辑 dist=8 二级兜底失效（复现死代码）",
          old_should_teleport("FOLLOW", 3, 8.0) is False)
    check("场景4 新逻辑 dist=8 二级兜底触发（补上盲区）",
          new_should_teleport("FOLLOW", 3, 8.0) is True)

    # 场景5：非 FOLLOW 场景永不传送（工作/战斗卡住应重选目标，不拽回主人）
    check("场景5 新逻辑 WORK 场景不传送",
          new_should_teleport("WORK", 3, 8.0) is False)

    # 场景6：次数未达上限不传送
    check("场景6 新逻辑 recoveries<3 不传送",
          new_should_teleport("FOLLOW", 2, 8.0) is False)

    # -----------------------------------------------------------------------
    # build160 新增：COMBAT 站桩误跳对照
    # -----------------------------------------------------------------------
    print("[C] build160 站桩误跳防护（行为对照）")

    # COMBAT 站桩挥击：goal 要求移动(默认 true)，但 clearPath 后无路径、无直走
    check("站桩 旧判据(build159) 误判为有意图（复现误跳 bug）",
          new_has_intent(goal_wants_move=True, has_path=False, move_helper_busy=False) is True)
    check("站桩 build160 判为无意图 → 不误跳",
          build160_has_intent("COMBAT", True, False, False) is False)

    # COMBAT 追击不可达目标：noPath=true —— 同样应排除，交给 60tick 放弃机制
    check("追击不可达 build160 不介入（交给 AttackTaskExecutor 放弃重选）",
          build160_has_intent("COMBAT", True, False, False) is False)

    # COMBAT 有路径却走不动（卡台阶/栅栏）：hasPath=true —— 必须保留 jump 自救
    check("卡台阶 build160 仍判有意图 → jump 重算保留",
          build160_has_intent("COMBAT", True, True, False) is True)
    check("直走兜底推进中 build160 判有意图",
          build160_has_intent("COMBAT", True, False, True) is True)

    # 非 COMBAT 的通用场景不受 build160 影响（FOLLOW/WORK 仍用 wantsMovement 主判据）
    check("FOLLOW 场景 build160 仍识别意图（无回归）",
          build160_has_intent("FOLLOW", True, False, False) is True)
    check("WORK 场景 build160 仍识别意图（无回归）",
          build160_has_intent("WORK", True, False, False) is True)


def main():
    print("=== build159 寻路卡死修复 · 行为级契约 ===")
    source_contract()
    behavior_sim()
    print("")
    print(f"VERDICT  PASS={PASS} FAIL={FAIL}")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
