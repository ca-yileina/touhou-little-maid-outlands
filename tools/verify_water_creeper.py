#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""女仆水中行为 / 苦力怕处理回归门禁（build265）。

只读源码 + 纯 Python 行为仿真，不需要 Minecraft 运行时。
用法: python3 tools/verify_water_creeper.py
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


def strip_comments(s):
    s = re.sub(r"/\*.*?\*/", "", s, flags=re.S)
    return re.sub(r"//[^\n]*", "", s)


def main():
    water = read("entity/ai/MaidWater.java")
    brain = strip_comments(read("entity/MaidBrainAi.java"))
    maid_raw = read("entity/EntityMaid.java")
    maid = strip_comments(maid_raw)
    animation = strip_comments(read("client/BedrockAnimation.java"))
    movement = strip_comments(read("entity/ai/MaidMovement.java"))
    combat = strip_comments(read("entity/ai/MaidCombatLogic.java"))
    exec_src = strip_comments(read("entity/task/AttackTaskExecutor.java"))
    goals = strip_comments(read("entity/ai/MaidGoals.java"))
    vehicle = strip_comments(read("entity/ai/MaidVehicleFollow.java"))

    print("[1] 水中正交层：不再对浅水无条件加 motionY")
    check("MaidBrainAi 移除 motionY += 0.045D",
          "motionY += 0.045D" not in brain)
    check("MaidBrainAi 每 tick 调用 MaidWater.tick(maid)",
          "MaidWater.tick(maid)" in brain)
    check("MaidWater 有 0.8 蹬水概率常量",
          "SURFACE_JUMP_CHANCE = 0.8D" in water)
    check("MaidWater 用眼睛入水判据（isInsideOfMaterial WATER）",
          "public static boolean eyeUnderwater(EntityMaid maid)" in water
          and "maid.isInsideOfMaterial(Material.WATER)" in water)
    check("MaidWater 眼睛入水时持续蹬水",
          "if (eyeUnderwater(maid)) {" in water
          and "maid.getJumpHelper().setJumping();" in water)
    check("MaidWater 路径需要上岸时主动蹬水",
          "public static boolean pathNeedsStepUp(EntityMaid maid)" in water
          and "if (pathNeedsStepUp(maid)) {" in water)
    check("MaidWater 浅水 onGround 不施加随机蹬水",
          "boolean swimmingOrIdle = swimming || maid.getNavigator().noPath();" in water
          and "if (!maid.onGround && swimmingOrIdle" in water
          and "maid.getRNG().nextFloat() < SURFACE_JUMP_CHANCE" in water)
    check("MaidWater 主动游泳判定排除坐/骑/睡/离地限制",
          "public static boolean wantsToSwim(EntityMaid maid)" in water
          and "maid.onGround" in water and "maid.isRiding()" in water
          and "maid.isSitting()" in water and "maid.isInBed()" in water)
    check("MaidWater 路径水路判定支持水面空气 + 下方水",
          "public static boolean isWaterCell(World world, BlockPos pos)" in water
          and "pos.down()).getMaterial() == Material.WATER" in water)

    print("[2] 主动游泳同步标志与动画门控")
    check("EntityMaid 新增 WATER_SWIMMING DataParameter",
          "DataParameter<Boolean> WATER_SWIMMING" in maid
          and "dataManager.register(WATER_SWIMMING, false)" in maid)
    check("EntityMaid 暴露 isWaterSwimming/setWaterSwimming",
          "public boolean isWaterSwimming()" in maid
          and "public void setWaterSwimming(boolean value)" in maid)
    check("EntityMaid 游水时不受水流推挤（对齐 isPushedByFluid）",
          "public boolean isPushedByWater()" in maid
          and "return !this.isWaterSwimming();" in maid)
    flat_anim = re.sub(r"\s+", " ", maid)
    check("tickAnimWeights 游泳判据含 isWaterSwimming",
          "awake && !isRiding() && isWaterSwimming() && isInWater() && !onGround" in flat_anim)
    check("poseController 游泳判据含 isWaterSwimming",
          "!maid.isRiding() && maid.isWaterSwimming() && !maid.onGround" in maid)
    flat_ba = re.sub(r"\s+", " ", animation)
    check("原生动画 Ctx.visuallySwimming 含 isWaterSwimming",
          "maid.isWaterSwimming() && maid.isInWater() && !maid.onGround" in flat_ba)
    check("MaidWater.tick 写入同步标志 setWaterSwimming",
          "maid.setWaterSwimming(swimming);" in water)

    print("[3] r35：删除「苦力怕躲女仆」，女仆用统一苦力怕条令应对")
    main_src = read("TouhouLittleMaid.java")
    all_java = "".join(f.read_text(encoding="utf-8") for f in PKG.rglob("*.java"))
    check("CreeperAvoidMaidGoal / MaidWorldEvents 源文件不存在",
          not (PKG / "entity/ai/CreeperAvoidMaidGoal.java").exists()
          and not (PKG / "event/MaidWorldEvents.java").exists())
    check("源码无 EntityAIAvoidEntity<EntityMaid> / CreeperAvoidMaidGoal",
          "EntityAIAvoidEntity<EntityMaid>" not in all_java
          and "CreeperAvoidMaidGoal" not in all_java)
    check("主类不再注册 MaidWorldEvents", "MaidWorldEvents" not in main_src)
    check("苦力怕条令纯决策与实体层就位",
          (PKG / "ai/CreeperDoctrine.java").exists()
          and (PKG / "entity/ai/MaidCreeperDefense.java").exists())

    print("[4] 女仆恐慌逃跑对齐 MaidHostilesSensor + MaidRunAwayTask")
    check("nearestThreat 只认 8 格内可见苦力怕",
          "8.0D * 8.0D" in combat
          and "getEntitiesWithinAABB(EntityCreeper.class" in combat
          and "maid.canEntityBeSeen(creeper)" in combat)
    check("runAwayFrom 使用 0.7 速度与垂直 7 格",
          "PANIC_SPEED = 0.7D" in movement
          and "PANIC_VERTICAL_RANGE = 7" in movement)
    check("runAwayFrom 距离 >= homeRadius 不跑",
          "maid.getDistanceSq(threat) >= (double) radius * radius" in movement)
    check("runAwayFrom 调 1.12.2 等价背离点生成（10 次尝试）",
          "findRandomTargetBlockAwayFrom(maid, radius, PANIC_VERTICAL_RANGE, avoid)" in movement
          and "for (int i = 0; i < 10; i++)" in movement)
    check("alreadyWalkingAwayFromPosWithSameSpeed 对齐（同速 + 点积 <0）",
          "alreadyWalkingAwayFromPosWithSameSpeed(maid, threat)" in movement
          and "Math.abs(maid.getMoveHelper().getSpeed() - PANIC_SPEED)" in movement
          and "tx * ax + tz * az < 0.0D" in movement)
    check("PanicGoal.start 走 shouldLeaveMountOrSitForDanger，不人为延长恐慌计时",
          "if (maid.shouldLeaveMountOrSitForDanger())" in goals
          and "triggerPanic(120)" not in goals)
    check("PanicGoal.tick 调 runAwayFrom（含低 workRange 兜底 fleeEscape），结束走统一引擎 panic 决策",
          "MaidMovement.runAwayFrom(maid, threat);" in goals and "fleeEscape(maid, threat)" in goals
          and goals.count("enginePanicking(maid)") >= 3)
    check("EntityMaid.shouldLeaveMountOrSitForDanger 保留玩家控制同乘载具",
          "public boolean shouldLeaveMountOrSitForDanger()" in maid
          and "vehicle.getControllingPassenger() instanceof EntityPlayer" in maid)
    check("MaidVehicleFollow 危险下车受同一判定门控",
          "maid.shouldLeaveMountOrSitForDanger()" in vehicle)

    print("[5] 攻击任务不再有苦力怕专属退避分支")
    check("MaidCombatLogic 移除 isCreeperFusing / nearestFusingCreeper / CREEPER_SAFE_DISTANCE",
          "isCreeperFusing" not in combat
          and "nearestFusingCreeper" not in combat
          and "CREEPER_SAFE_DISTANCE" not in combat
          and "retreatFrom" not in combat)
    check("AttackTaskExecutor 移除苦力怕专属退避/蓄力中断分支",
          "isCreeperFusing" not in exec_src
          and "nearbyFusingCreeper" not in exec_src
          and "CREEPER_SAFE_DISTANCE" not in exec_src
          and "retreatFrom" not in exec_src)
    check("MaidMovement 移除旧 backAway/retreatFrom/findEscapeSpot",
          "backAway" not in movement
          and "retreatFrom" not in movement
          and "findEscapeSpot" not in movement)

    print("[6] 行为常量（源码锚定，非 Python 自证）")
    # 审计发现旧版 [6] 在 Python 里重抄 0.8/6.0/7.0/8.0/10 的自证函数，删掉 Java 也照样绿，
    # 是虚假覆盖。现改为直接从 Java 源码提取真实常量断言。
    water_src = read("entity/ai/MaidWater.java")
    move_src2 = read("entity/ai/MaidMovement.java")
    doctrine_src = read("ai/CreeperDoctrine.java")

    m = re.search(r"SURFACE_JUMP_CHANCE\s*=\s*([0-9.]+)D", water_src)
    check("MaidWater 蹬水概率 = 0.8（对齐上游 MaidSwimJumpTask(0.8f)）",
          m is not None and m.group(1) == "0.8", m.group(1) if m else "未找到")
    check("MaidWater 仅对深水/需迈步蹬水（浅水不每 tick 上顶）",
          "isInWater" in water_src and "onGround" in water_src)

    br = re.search(r"BLAST_RADIUS\s*=\s*([0-9.]+)D", doctrine_src)
    pr = re.search(r"POWERED_BLAST_RADIUS\s*=\s*([0-9.]+)D", doctrine_src)
    mg = re.search(r"BLAST_MARGIN\s*=\s*([0-9.]+)D", doctrine_src)
    check("苦力怕条令：普通爆炸半径 6 / 高压 12 / 余量 1",
          br is not None and br.group(1) == "6.0"
          and pr is not None and pr.group(1) == "12.0"
          and mg is not None and mg.group(1) == "1.0")
    check("苦力怕条令：引信 30 tick + 补刀余量 3 tick",
          re.search(r"FUSE_TICKS\s*=\s*30;", doctrine_src) is not None
          and re.search(r"FINISH_MARGIN\s*=\s*3;", doctrine_src) is not None)
    check("CreeperDoctrine 不依赖 Minecraft 类（可离线单测）",
          "import net.minecraft" not in doctrine_src)

    ps = re.search(r"PANIC_SPEED\s*=\s*([0-9.]+)D", move_src2)
    pv = re.search(r"PANIC_VERTICAL_RANGE\s*=\s*(\d+)", move_src2)
    check("恐慌逃离速度 = 0.7（对齐上游 getPosAway 0.7）",
          ps is not None and ps.group(1) == "0.7", ps.group(1) if ps else "未找到")
    check("恐慌竖向范围 = 7（对齐上游 getPosAway(..., 7, ...)）",
          pv is not None and pv.group(1) == "7", pv.group(1) if pv else "未找到")
    check("背离点最多 10 次尝试（runAwayFrom for i<10）",
          re.search(r"for\s*\(int i = 0; i < 10; i\+\+\)", move_src2) is not None)
    check("恐慌半径按 getWorkRange() 而非硬编码 8",
          "getWorkRange()" in move_src2 and re.search(r"i < 8", move_src2) is None)
    check("威胁方向用点积判定同速背离（不再无脑重设）",
          "alreadyWalkingAwayFromPosWithSameSpeed" in move_src2)

    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
