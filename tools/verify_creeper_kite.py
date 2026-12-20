#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 苦力怕处理对齐上游 26.1.2 契约校验

上游对苦力怕的处理是三件事（已逐项核对参考-上游26.1.2）：
  1. event/EntityJoinWorldEvent：苦力怕加入世界时给 creeper 加
     AvoidEntityGoal(EntityMaid, 距离6, 远速1.0, 近速1.2)，优先级 1；
     —— r17 按用户要求移除（那是原版「苦力怕躲猫/豹猫」的逻辑移植到女仆），
     本门禁 A 段改为断言它已彻底删除；
  2. MaidHostilesSensor：只把 8 格内「可见」苦力怕记为 NEAREST_HOSTILE；
  3. MaidPanicTask + MaidRunAwayTask / SetWalkTargetAwayFrom：
     enablePanic 任务（攻击/灭火之外）进入 PANIC，在 homeRadius 内从
     NEAREST_HOSTILE 背离方向随机选点（最多 10 次，垂直 7 格，速度 0.7），
     已经在同速背离行走时不重设；离座/下车遵守
     shouldLeaveMountOrSitForDanger（与玩家同乘玩家控制载具时不下车）。
攻击任务没有苦力怕专属退避分支——旧本地 backAway/isCreeperFusing/
retreatFrom 已移除，避免与上游行为分叉。

只读源码 + 纯 Python 行为仿真，不依赖 Minecraft。
用法: python3 tools/verify_creeper_kite.py
"""
from __future__ import annotations

import json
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


def strip_comments(s):
    s = re.sub(r"/\*.*?\*/", "", s, flags=re.S)
    return re.sub(r"//[^\n]*", "", s)


def main():
    main_src = read("TouhouLittleMaid.java")
    combat = strip_comments(read("entity/ai/MaidCombatLogic.java"))
    movement = strip_comments(read("entity/ai/MaidMovement.java"))
    goals = strip_comments(read("entity/ai/MaidGoals.java"))
    exec_src = strip_comments(read("entity/task/AttackTaskExecutor.java"))
    maid = strip_comments(read("entity/EntityMaid.java"))
    vehicle = strip_comments(read("entity/ai/MaidVehicleFollow.java"))

    print("[A] r20：恢复上游「苦力怕躲女仆」（CreeperAvoidMaidGoal，对齐 26.1 onCreeperJoinWorld）")
    all_java = "".join(f.read_text(encoding="utf-8") for f in PKG.rglob("*.java"))
    camg = (PKG / "entity/ai/CreeperAvoidMaidGoal.java")
    mwe = (PKG / "event/MaidWorldEvents.java")
    check("A1 CreeperAvoidMaidGoal / MaidWorldEvents 源文件已恢复",
          camg.exists() and mwe.exists())
    camg_src = camg.read_text(encoding="utf-8") if camg.exists() else ""
    mwe_src = mwe.read_text(encoding="utf-8") if mwe.exists() else ""
    check("A2 CreeperAvoidMaidGoal 继承 EntityAIAvoidEntity<EntityMaid>，6/1.0/1.2",
          "extends EntityAIAvoidEntity<EntityMaid>" in camg_src
          and "AVOID_DISTANCE = 6.0F" in camg_src
          and "FAR_SPEED = 1.0D" in camg_src and "NEAR_SPEED = 1.2D" in camg_src)
    check("A3 MaidWorldEvents 服务端 EntityJoinWorldEvent 注册到苦力怕 tasks 优先级 1（去重）",
          "EntityJoinWorldEvent" in mwe_src and "instanceof EntityCreeper" in mwe_src
          and "addTask(1, new CreeperAvoidMaidGoal" in mwe_src and "isRemote" in mwe_src)
    check("A4 主类注册 MaidWorldEvents 到事件总线",
          "new com.github.tartaricacid.touhoulittlemaid.event.MaidWorldEvents()" in main_src
          or "register(new MaidWorldEvents" in main_src)

    print("[B] MaidHostilesSensor：8 格内可见苦力怕")
    nearest = combat[combat.find("public static EntityLivingBase nearestThreat"):]
    nearest = nearest[:nearest.find("\n    }") + 6]
    check("B1 扫描半径 8 格", "8.0D * 8.0D" in nearest)
    check("B2 只认存活 + 可见的 EntityCreeper",
          "maid.world.getEntitiesWithinAABB(EntityCreeper.class" in nearest
          and "creeper.isEntityAlive()" in nearest and "maid.canEntityBeSeen(creeper)" in nearest)
    check("B3 取最近的一只", "nearestSq = distanceSq" in nearest)

    print("[C] MaidRunAwayTask / SetWalkTargetAwayFrom 对齐")
    check("C1 逃跑速度倍率 0.7、垂直搜索 7 格",
          "PANIC_SPEED = 0.7D" in movement and "PANIC_VERTICAL_RANGE = 7" in movement)
    check("C2 runAwayFrom 距离 >= homeRadius 不跑",
          "maid.getDistanceSq(threat) >= (double) radius * radius" in movement
          and "maid.getWorkRange()" in movement)
    check("C3 随机背离点：10 次尝试 + findRandomTargetBlockAwayFrom",
          "for (int i = 0; i < 10; i++)" in movement
          and "RandomPositionGenerator" in movement
          and "findRandomTargetBlockAwayFrom" in movement
          and "moveTo(maid, pos.x, pos.y, pos.z, PANIC_SPEED)" in movement)
    check("C4 已同速背离威胁走时不重设",
          "alreadyWalkingAwayFromPosWithSameSpeed(maid, threat)" in movement
          and "Math.abs(maid.getMoveHelper().getSpeed() - PANIC_SPEED)" in movement
          and "tx * ax + tz * az < 0.0D" in movement)
    check("C5 PanicGoal.start 用 shouldLeaveMountOrSitForDanger 门控起身/下车",
          "if (maid.shouldLeaveMountOrSitForDanger())" in goals
          and "maid.getNavigator().clearPath();" in goals)
    check("C6 不再人为延长 creeper 恐慌计时（不写 triggerPanic(120)）",
          "triggerPanic(120)" not in goals)
    check("C7 PanicGoal.tick 调 runAwayFrom",
          "MaidMovement.runAwayFrom(maid, threat);" in goals)
    check("C8 canContinue 结束条件沿用 p.threatNear()",
          goals.count("return p.threatNear();") >= 2)
    check("C9 shouldLeaveMountOrSitForDanger：玩家控制同乘载具不下车",
          "public boolean shouldLeaveMountOrSitForDanger()" in maid
          and "vehicle.getControllingPassenger() instanceof EntityPlayer" in maid
          and "return false;" in maid)
    check("C10 载具危险下车同样受 shouldLeaveMountOrSitForDanger 门控",
          "maid.shouldLeaveMountOrSitForDanger()" in vehicle)

    print("[D] 攻击任务移除苦力怕专属退避（对齐上游 TaskAttack）")
    for label, src in (("MaidCombatLogic", combat), ("AttackTaskExecutor", exec_src)):
        for token in ("isCreeperFusing", "nearestFusingCreeper", "CREEPER_SAFE_DISTANCE",
                      "retreatFrom", "creeperFusing"):
            check(f"D {label} 不含 {token}", token not in src)
    for token in ("backAway", "retreatFrom", "findEscapeSpot", "clearRetreat"):
        check(f"D MaidMovement 不含 {token}", token not in movement)
    check("D 攻击执行器遮挡判定只认可见（与上游 StartAttacking 一致）",
          "if (visible) {" in exec_src and "unseenTicks = 0;" in exec_src)

    print("[E] 行为常量（源码锚定，非 Python 自证）")
    # 审计发现旧版 [E] 是 Python 重抄的 should_run/already_away/pick_away/leave_for_danger
    # 自证函数，删掉 Java 也照样通过 → 假覆盖。现改为断言 Java 源码里的真实常量/调用点。
    mvm = read("entity/ai/MaidMovement.java")
    goals = read("entity/ai/MaidGoals.java")
    ent = read("entity/EntityMaid.java")

    check("恐慌半径按 getWorkRange()（非硬编码 8）",
          "getWorkRange()" in mvm and re.search(r"i\s*<\s*8", mvm) is None)
    check("runAwayFrom 最多 10 次尝试（for i<10）",
          re.search(r"for\s*\(int i = 0; i < 10; i\+\+\)", mvm) is not None)
    check("同速背离用点积判定（alreadyWalkingAwayFromPosWithSameSpeed）",
          "alreadyWalkingAwayFromPosWithSameSpeed" in mvm)
    check("shouldLeaveMountOrSitForDanger 存在且判定玩家控制载具（返回 false 不下车）",
          "shouldLeaveMountOrSitForDanger" in ent
          and "getControllingPassenger" in ent
          and "EntityPlayer" in ent)
    check("PanicGoal.start 走 shouldLeaveMountOrSitForDanger 决策（不再无条件 dismount）",
          "shouldLeaveMountOrSitForDanger" in goals)

    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
