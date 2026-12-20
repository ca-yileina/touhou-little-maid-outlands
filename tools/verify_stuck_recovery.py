#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 全局寻路卡住自救契约校验 (build 128)

固化 MaidTeleportManager 正交对齐实现：
  - MaidStuckRecovery 工具类：三段式（门控 / 一级跳跃重算 / 二级传送）纯函数
  - MaidBrainAi 接线：正交驱动、FOLLOW 让位、导航意图门控、坐/骑/睡排除

不依赖 Minecraft，只读源码。用法: python3 tools/verify_stuck_recovery.py
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
RECOVERY = PKG / "entity/ai/MaidStuckRecovery.java"
BRAIN = PKG / "entity/MaidBrainAi.java"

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


def group_tool():
    print("[A] MaidStuckRecovery 工具类")
    src = RECOVERY.read_text(encoding="utf-8")
    check("STUCK_TICKS = 40（对齐 FollowGoal 窗口）", "STUCK_TICKS = 40" in src)
    check("MIN_MOVEMENT = 0.5", "MIN_MOVEMENT = 0.5D" in src)
    check("MAX_RECOVERIES = 3", "MAX_RECOVERIES = 3" in src)
    # build159：阈值从 12 下调到 6 —— 旧值与 FollowGoal 的 dist>startDistance+4
    # 即时传送互斥，导致全局二级兜底成为永不可达的死代码。
    check("TELEPORT_DISTANCE = 6（build159 复活二级兜底）", "TELEPORT_DISTANCE = 6.0D" in src)
    # 纯函数存在
    check("hasNavigationIntent 是纯函数 (boolean 形参)",
          "hasNavigationIntent(boolean hasPath, boolean moveHelperBusy)" in src)
    check("hasNavigationIntent 用 hasPath || moveHelperBusy",
          "return hasPath || moveHelperBusy;" in src)
    # build160：hasIntent 总判据纯函数 + COMBAT 专用例外
    check("COMBAT_STATE 常量存在（build160 站桩误跳防护）",
          'COMBAT_STATE = "COMBAT"' in src)
    check("hasIntent 是四参纯函数（build160）",
          "hasIntent(String goalState, boolean wantsMovement," in src)
    check("hasIntent 对 COMBAT 走专用分支",
          "if (COMBAT_STATE.equals(goalState))" in src)
    check("COMBAT 分支只看 hasPath || moveHelperBusy（不读 wantsMovement）",
          "if (COMBAT_STATE.equals(goalState)) {\n            return hasPath || moveHelperBusy;\n        }" in src)
    check("通用分支仍以 wantsMovement 为主判据",
          "return wantsMovement || hasPath || moveHelperBusy;" in src)
    check("canMonitor 是纯函数", 
          "canMonitor(boolean hasIntent, boolean sitting, boolean riding, boolean sleeping)" in src)
    check("canMonitor 排除坐/骑/睡",
          "hasIntent && !sitting && !riding && !sleeping" in src)
    check("shouldTeleport 是纯函数",
          "shouldTeleport(String goalState, int recoveries, double ownerDistance)" in src)
    # shouldTeleport 只在 FOLLOW + 超限 + 距离远
    check("shouldTeleport 限定 FOLLOW 场景", "FOLLOW_STATE.equals(goalState)" in src)
    check("shouldTeleport 检查连续次数超限", "recoveries >= MAX_RECOVERIES" in src)
    check("shouldTeleport 检查主人距离", "ownerDistance > TELEPORT_DISTANCE" in src)
    # 一级自救动作
    check("一级自救：跳跃", "getJumpHelper().setJumping()" in src)
    check("一级自救：清路径强制重算", "getNavigator().clearPath()" in src)
    check("位移正常时清零连续计数", "recoveries = 0;" in src)
    # 二级传送
    check("二级兜底调用 teleportToOwner", "MaidMovement.teleportToOwner(maid)" in src)
    check("传送成功后重置观测", "if (MaidMovement.teleportToOwner(maid))" in src)
    check("reset 清空三个状态", 
          src.count("reset") >= 2 and "initialized = false;" in src)
    # 自检读取
    check("提供 recoveries() 自检入口", "public int recoveries()" in src)


def group_brain():
    print("[B] MaidBrainAi 正交接线")
    src = BRAIN.read_text(encoding="utf-8")
    check("持有 MaidStuckRecovery 实例", "new MaidStuckRecovery()" in src)
    check("import MaidStuckRecovery", "import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidStuckRecovery;" in src)
    check("提供 stuck() 自检入口", "public MaidStuckRecovery stuck()" in src)
    check("在目标仲裁之后驱动", 
          "scheduler.tickGoals();" in src and src.find("stuck.tick(maid") > src.find("scheduler.tickGoals();"))
    check("FOLLOW 纳入全局自救（build159 不再 reset 排除）",
          "stuck.tick(maid, hasIntent," in src
          and "MaidStuckRecovery.FOLLOW_STATE.equals(goalState)" not in src)
    check("意图主判据 = 目标层 wantsMovement（修越卡越不救）",
          "scheduler.wantsMovement()" in src)
    check("意图判据收敛到 MaidStuckRecovery.hasIntent 纯函数（build160）",
          "MaidStuckRecovery.hasIntent(goalState, scheduler.wantsMovement()," in src)
    check("COMBAT 场景通过 goalState 传入统一判据（单一调用点，不另写分支）",
          src.count("MaidStuckRecovery.hasIntent(goalState,") == 1)
    check("导航器状态降为补充判据",
          "scheduler.wantsMovement()" in src
          and "!maid.getNavigator().noPath()" in src
          and "maid.getMoveHelper().isUpdating()" in src)
    check("传入坐/骑/睡门控",
          "maid.isSitting(), maid.isRiding(), maid.isInBed()" in src)


def group_scheduler():
    print("[C] MaidGoalScheduler 意图信号（build159 新增）")
    src = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/"
           "entity/ai/MaidGoalScheduler.java").read_text(encoding="utf-8")
    check("提供 wantsMovement() 纯读 running 目标",
          "public boolean wantsMovement()" in src)
    check("wantsMovement 基于 running.requiresMovement()",
          "running != null && running.requiresMovement()" in src)
    goals_src = (PKG / "entity/ai/MaidGoals.java").read_text(encoding="utf-8")
    check("MaidGoals.FollowGoal 不再声明私有 stuckTimer 字段（避免双重自救）",
          "private int stuckTimer;" not in goals_src
          and "private static final int STUCK_TICKS" not in goals_src)


def main():
    print("=== 全局寻路卡住自救契约校验 (build 128) ===")
    group_tool()
    group_brain()
    group_scheduler()
    print("")
    print(f"VERDICT  PASS={PASS} FAIL={FAIL}")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
