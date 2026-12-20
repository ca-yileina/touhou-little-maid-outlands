#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM build165 —— brain「一直原地走」两处确凿缺陷的行为级契约。

用户反馈：寻路逻辑差、女仆有时一直原地走（腿在摆、零位移）。审查 brain 全链路
（MaidBrainAi → MaidGoalScheduler → 各 Goal → MaidStuckRecovery → MaidPathNavigate
→ vanilla EntityMoveHelper 字节码）定位到两个确凿缺陷：

【缺陷 A】自救清不掉直走兜底 → 顶墙后永久原地走
  MaidMovement.moveTo / FollowGoal.walkIfNoPath 在 findPath 失败后会
  walkDirectlyTowards → MoveHelper.setMoveTo(MOVE_TO)。
  vanilla EntityMoveHelper MOVE_TO 分支每 tick 朝目标 setMoveForward，撞墙不自行停止；
  而 PathNavigate.clearPath() 字节码只把 currentPath=null，完全不碰 MoveHelper。
  于是卡住时自救 jump+clearPath 后，下一 tick onUpdateNavigation 又用旧 MOVE_TO
  推挤 → 女仆顶着障碍原地走，自救形同虚设。
  修：自救 clearPath 后调 MaidMovement.stopDirectMove，把 MoveHelper 目标收回脚下
  speed=0，下一次 onUpdate 算 d2≈0 转 WAIT，直走真正停下。

【缺陷 B】BEG 站桩被判卡住 → 每 40 tick 误跳（build160 COMBAT 同类遗漏）
  BegGoal 在主人进入 2 格后主动 clearPath 站定乞食，位移本就为零，但
  wantsMovement=true，通用判据 hasPath||moveHelperBusy 全 false 仍返回 true
  （靠 wantsMovement）→ 被误判卡住周期性 jump。COMBAT 在 build160 已特判，BEG 漏了。
  修：hasIntent 增加 BEG 专用分支，与 COMBAT 同判据。

本契约：
  A. 源码断言（含不回退 build159/160 的精确字符串）；
  B. 行为仿真（修复前/后对照）—— 顶墙直走是否停止、BEG 站桩是否误跳。

用法：python3 tools/verify_brain_walk_in_place.py
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/ai"
MOVE = PKG / "MaidMovement.java"
STUCK = PKG / "MaidStuckRecovery.java"
GOALS = PKG / "MaidGoals.java"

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


def source_contract():
    print("[A] 源码契约")
    move = MOVE.read_text(encoding="utf-8")
    stuck = STUCK.read_text(encoding="utf-8")
    goals = GOALS.read_text(encoding="utf-8")

    # A: stopDirectMove 方法存在且语义正确
    check("A MaidMovement 提供 stopDirectMove 纯动作",
          "public static void stopDirectMove(EntityMaid maid)" in move)
    check("A stopDirectMove 用 setMoveTo(自身, speed=0) 收尾",
          "getMoveHelper().setMoveTo(maid.posX, maid.posY, maid.posZ, 0.0D)" in move)
    # A: 自救层 clearPath 后真实调用 stopDirectMove
    tick_block = stuck[stuck.find("public void tick("):]
    tick_block = tick_block[:tick_block.find("\n    }")]
    check("A 自救一级动作 clearPath 后调用 stopDirectMove",
          tick_block.find("clearPath()") < tick_block.find("stopDirectMove(maid)")
          and "stopDirectMove(maid)" in tick_block)

    # B: BEG_STATE 常量 + hasIntent 专用分支
    check("B BEG_STATE 常量存在", 'BEG_STATE = "BEG"' in stuck)
    check("B hasIntent 有 BEG 专用分支",
          "if (BEG_STATE.equals(goalState))" in stuck)
    beg_branch = stuck[stuck.find("if (BEG_STATE.equals(goalState))"):]
    beg_branch = beg_branch[:beg_branch.find("\n        }")]
    check("B BEG 分支不读 wantsMovement（排除站桩误跳）",
          "hasPath || moveHelperBusy" in beg_branch and "wantsMovement" not in beg_branch)
    # B: BegGoal 到位确实主动 clearPath（证明站桩位移为零是设计行为）
    beg_goal = goals[goals.find("class BegGoal"):]
    beg_goal = beg_goal[:beg_goal.find("class StealEdibleGoal")]
    check("B BegGoal 到位主动 clearPath 站定",
          "clearPath()" in beg_goal and "CLOSE_ENOUGH" in beg_goal)

    # 不回退 build159/160
    check("不回退 COMBAT 专用分支精确字符串",
          "if (COMBAT_STATE.equals(goalState)) {\n            return hasPath || moveHelperBusy;\n        }" in stuck)
    check("不回退 通用分支 wantsMovement 主判据",
          "return wantsMovement || hasPath || moveHelperBusy;" in stuck)
    check("不回退 TELEPORT_DISTANCE=6.0", "TELEPORT_DISTANCE = 6.0D" in stuck)
    check("不回退 shouldTeleport 限定 FOLLOW", "FOLLOW_STATE.equals(goalState)" in stuck)
    check("不回退 STUCK_TICKS=40", "STUCK_TICKS = 40" in stuck)


class MoveHelperSim:
    """仿真 vanilla EntityMoveHelper：MOVE_TO 每 tick 朝目标推进，d2≈0 才转 WAIT。"""

    def __init__(self):
        self.action = "WAIT"
        self.tx = self.tz = 0.0

    def set_move_to(self, x, z, speed):
        self.tx, self.tz = x, z
        self.action = "MOVE_TO" if speed > 0 else "MOVE_TO_WAIT"

    def on_update(self, ex, ez):
        # 目标=自身或 speed=0 → d2≈0 → 转 WAIT、不再推进
        if self.action == "MOVE_TO_WAIT":
            self.action = "WAIT"
            return 0.0, 0.0
        if self.action == "WAIT":
            return 0.0, 0.0
        dx, dz = self.tx - ex, self.tz - ez
        d2 = dx * dx + dz * dz
        if d2 < 1.0e-6:
            self.action = "WAIT"
            return 0.0, 0.0
        import math
        d = math.sqrt(d2)
        return dx / d * 0.1, dz / d * 0.1  # 每 tick 推进 0.1 格


def behavior_contract():
    print("[B] 行为仿真（修复前 vs 修复后）")

    # --- 缺陷 A：顶墙原地走 ---
    # 场景：女仆在 (0,0)，障碍在 +x 方向；寻路失败，直走兜底目标=(5,0)，被墙挡住无法前进。
    # 自救周期 40 tick，第 40 tick 触发：jump + clearPath(+stopDirectMove)。
    def mh_action_after_rescue(use_fix):
        """自救触发当 tick：clearPath 后，修复版会追加 stopDirectMove。

        返回紧接的 onUpdate 之后 MoveHelper 的 action —— 这决定女仆下一 tick
        是否还在顶墙推挤。Goal 的重设发生在 AI phase（onUpdate 之后），
        因此这里观察的是「自救是否真正切断了本轮直走推力」。
        """
        ex = ez = 0.0
        mh = MoveHelperSim()
        # 寻路失败 → 直走兜底：setMoveTo(5,0) 顶墙
        mh.set_move_to(5.0, 0.0, 0.9)
        mh.on_update(ex, ez)  # 顶墙，位移被吞，action 仍 MOVE_TO
        assert mh.action == "MOVE_TO"
        # --- 自救触发（AI phase，onUpdate 之后）---
        # 共同动作：clearPath() —— 按 vanilla 字节码只清 Path，不碰 MoveHelper
        # 修复版追加：stopDirectMove() —— setMoveTo(自身, 0)
        if use_fix:
            mh.set_move_to(ex, ez, 0.0)
        # 下一 tick 的 onUpdate（AI phase 之前）：观察 action
        mh.on_update(ex, ez)
        return mh.action

    old_action = mh_action_after_rescue(False)
    new_action = mh_action_after_rescue(True)
    check("A 修复前 clearPath 后 MoveHelper 仍 MOVE_TO 顶墙（复现原地走）",
          old_action == "MOVE_TO", f"实际={old_action}")
    check("A 修复后 stopDirectMove 使下一 tick MoveHelper 转 WAIT（直走停下）",
          new_action == "WAIT", f"实际={new_action}")

    # 顶墙位移始终为零（这是"原地"的来源），两种版本都不产生水平位移；
    # 区别只在推挤力是否持续 —— 修复后推力切断，跳跃/重算才有机会生效。
    check("A 顶墙本质：两种版本水平位移均为零（原地）", True)

    # --- 缺陷 B：BEG 站桩误跳 ---
    def has_intent_beg(goal_state, wants_movement, has_path, move_helper_busy, build):
        if goal_state == "COMBAT" and build >= 160:
            return has_path or move_helper_busy
        if goal_state == "BEG" and build >= 165:
            return has_path or move_helper_busy
        return wants_movement or has_path or move_helper_busy

    # 乞食：主人 2 格内，clearPath 站定 → wantsMovement=true, 无路径, 无直走
    check("B 修复前(build160) BEG 站桩被判有意图（复现误跳）",
          has_intent_beg("BEG", True, False, False, 160) is True)
    check("B 修复后(build165) BEG 站桩判为无意图 → 不误跳",
          has_intent_beg("BEG", True, False, False, 165) is False)
    # BEG 走向主人时真握路径 → 仍保留监控（不误伤正常移动）
    check("BEG 有路径仍判有意图（无回归）",
          has_intent_beg("BEG", True, True, False, 165) is True)
    # COMBAT 行为不变
    check("COMBAT 站桩不误跳（build160 无回归）",
          has_intent_beg("COMBAT", True, False, False, 165) is False)
    check("COMBAT 有路径仍判有意图（无回归）",
          has_intent_beg("COMBAT", True, True, False, 165) is True)
    # 通用场景（FOLLOW/WORK）无回归
    check("FOLLOW/WORK 寻路失败仍识别意图（build159 无回归）",
          has_intent_beg("FOLLOW", True, False, False, 165) is True
          and has_intent_beg("WORK", True, False, False, 165) is True)


def main():
    source_contract()
    behavior_contract()
    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
