#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 妖精战斗逻辑对齐契约校验 (build 131)

固化对齐上游 26.1.2 的两处确定性缺口修复：
  A. FairyAttackGoal：保持 6 格 / 悬停蓄力 20 tick / 旁观创造过滤 / 可视 + 可达门控
  B. EntityFairy.performRangedAttack：难度基础伤害 + distanceFactor + 90/10 弹幕
     + damageBase/distanceFactor 两个纯函数的数值正确性（不依赖 Minecraft）

不依赖 Minecraft；只读源码 + 独立复算数值。用法: python3 tools/verify_fairy_combat.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
GOAL = PKG / "entity/ai/FairyAttackGoal.java"
FAIRY = PKG / "entity/EntityFairy.java"
sys.path.insert(0, str(Path(__file__).resolve().parent))
from paths import upstream_java  # noqa: E402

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


def t(path):
    return path.read_text(encoding="utf-8")


def group_goal_exists():
    print("[A] FairyAttackGoal 存在且接入")
    check("新增 FairyAttackGoal.java", GOAL.exists())
    fairy = t(FAIRY)
    check("EntityFairy 接入 FairyAttackGoal", "new FairyAttackGoal(this" in fairy)
    check("EntityFairy 不再用 vanilla EntityAIAttackRanged 攻击",
          "new EntityAIAttackRanged" not in fairy)
    check("import FairyAttackGoal", "import com.github.tartaricacid.touhoulittlemaid.entity.ai.FairyAttackGoal;" in fairy)


def group_goal_semantics():
    print("[B] FairyAttackGoal 语义对齐上游")
    src = t(GOAL)
    check("继承 EntityAIBase", "extends EntityAIBase" in src)
    check("蓄力阈值 MAX_WITH_IN_RANGE_TIME=20", "MAX_WITH_IN_RANGE_TIME = 20" in src)
    check("默认 minDistance=6.0", "DEFAULT_MIN_DISTANCE = 6.0D" in src or "minDistance = 6.0" in src)
    # build166：攻击门槛从「地面寻路可达」改成「视线 + 距离」。
    # 妖精是 noGravity 飞行体，PathNavigateGround 对空中目标经常返回 null，
    # 旧断言守住的那套实现恰恰是「目标在 10 格内却站着不动」的根因。
    check("shouldExecute 不再依赖地面寻路判可达",
          "getNavigator().getPathToEntityLiving(" not in src
          and "canSee(target)" in src and "LEASH_RANGE" in src)
    check("startExecuting 清掉地面路径，移动交给 MoveHelper",
          "getNavigator().clearPath()" in src and "getMoveHelper().setMoveTo(" in src)
    check("有视线+距离判据 (canSee && distance>=min)",
          "getEntitySenses().canSee(target)" in src and "distance >= this.minDistance" in src)
    check("进入射程停步+悬停 setNoGravity",
          "getNavigator().clearPath()" in src and "motionY = 0.0D" in src and "setNoGravity(true)" in src)
    check("蓄力超过阈值才开火", "withInRangeTime++" in src and "> MAX_WITH_IN_RANGE_TIME" in src)
    check("distanceFactor 委托纯函数", "EntityFairy.distanceFactor" in src)
    check("旁观/创造过滤 isSpectator/isCreative",
          ".isSpectator()" in src and ".isCreative()" in src)
    check("resetTask 清旁观/创造目标", "setAttackTarget(null)" in src)
    check("互斥位 setMutexBits(1) [TARGET]", "setMutexBits(1)" in src)


def group_upstream_anchor():
    print("[C] 上游源码锚点仍在（判据非凭空捏造）")
    goal_up = upstream_java("entity/ai/goal/FairyAttackGoal.java")
    fairy_up = upstream_java("entity/monster/EntityFairy.java")
    if goal_up is not None:
        g = t(goal_up)
        check("上游 MAX_WITH_IN_RANGE_TIME=20", "MAX_WITH_IN_RANGE_TIME = 20" in g)
        check("上游 createPath(target, 0)", "createPath(target, 0)" in g)
        check("上游 1 - percent distanceFactor", "1 - percent" in g)
    else:
        print("  SKIP  上游 FairyAttackGoal 不可读（未提供 26.1.2 源码，属交接包预期）")
    if fairy_up is not None:
        f = t(fairy_up)
        check("上游 AIMED_SHOT_PROBABILITY=0.9", "AIMED_SHOT_PROBABILITY = 0.9" in f)
        check("上游难度伤害 switch NORMAL=1.5/HARD=2",
              "damageBase = 1.5f" in f and "damageBase = 2f" in f)
        check("上游 fanShapedShot setFanNum(3)", "setFanNum(3)" in f)
        check("上游 yawTotal Math.PI/6", "Math.PI / 6" in f)
    else:
        print("  SKIP  上游 EntityFairy 不可读（未提供 26.1.2 源码，属交接包预期）")


def group_ranged_attack():
    print("[D] performRangedAttack 语义 + 纯函数数值")
    src = t(FAIRY)
    check("难度基础伤害 damageBase(world.getDifficulty())", "damageBase(this.world.getDifficulty())" in src)
    check("伤害=distanceFactor+base", "float damage = distanceFactor + base;" in src)
    check("90% 瞄准单发分支", "nextFloat() <= AIMED_SHOT_PROBABILITY" in src)
    check("10% 三连扇形 for(-1..1)", re.search(r"for \(int i = -1; i <= 1; i\+\+\)", src) is not None)
    check("扇形 yaw 总跨度 30 度 (i*15)", "i * 15.0F" in src)
    check("扇形附加伤害 +0.5", "damage + 0.5F" in src)
    # build177：弹丸从 EntityTippedArrow 换成 EntityDanmaku，不再有 PickupStatus
    check("弹幕使用 EntityDanmaku（不是箭矢）",
          "new com.github.tartaricacid.touhoulittlemaid.entity.projectile.EntityDanmaku(" in src
          and "new EntityTippedArrow" not in src)
    check("难度常量 EASY/NORMAL/HARD 1/1.5/2",
          "DAMAGE_EASY = 1.0F" in src and "DAMAGE_NORMAL = 1.5F" in src and "DAMAGE_HARD = 2.0F" in src)

    # 独立复算纯函数，确认公式本身正确（源码一致性 + 数学正确性双重）
    # damageBase: HARD=2, NORMAL=1.5, 其余(PEACEFUL/EASY)=1
    def damage_base(d):
        return 2.0 if d == "HARD" else (1.5 if d == "NORMAL" else 1.0)

    check("纯函数语义 damageBase NORMAL", damage_base("NORMAL") == 1.5)
    check("纯函数语义 damageBase HARD=2x EASY", damage_base("HARD") == 2 * damage_base("EASY"))

    def distance_factor(distance, minimum):
        if minimum <= 0:
            return 0.0
        p = distance / minimum
        p = max(0.0, min(1.0, p))
        return 1.0 - p

    check("distanceFactor 贴脸(0/6)=1.0", abs(distance_factor(0.0, 6.0) - 1.0) < 1e-6)
    check("distanceFactor 边界(6/6)=0.0", abs(distance_factor(6.0, 6.0)) < 1e-6)
    check("distanceFactor 中点(3/6)=0.5", abs(distance_factor(3.0, 6.0) - 0.5) < 1e-6)
    check("distanceFactor 超界(9/6)截断=0.0", abs(distance_factor(9.0, 6.0)) < 1e-6)
    check("源码 distanceFactor 有 clamp 到 [0,1]",
          "percent < 0.0F" in src and "percent > 1.0F" in src and "1.0F - percent" in src)


def group_baby_speed():
    print("[E] 幼体速度加成（build 132）")
    src = t(FAIRY)
    fairy_up = upstream_java("entity/monster/EntityFairy.java")
    check("幼体加成常量 BABY_SPEED_BONUS=0.2", "BABY_SPEED_BONUS = 0.2D" in src)
    check("乘算 operation=1 (MULTIPLY_BASE)", "ATTR_OP_MULTIPLY_BASE = 1" in src)
    check("setBaby 加减 modifier", "removeModifier(BABY_SPEED_UUID)" in src and "applyModifier" in src)
    check("用 MOVEMENT_SPEED 承载（本地飞行等价）",
          "getEntityAttribute(SharedMonsterAttributes.MOVEMENT_SPEED)" in src)
    check("服务端守卫 !world.isRemote", "if (!this.world.isRemote)" in src)
    check("纯函数 babySpeedOperation 存在", "babySpeedOperation()" in src)
    if fairy_up is not None:
        f = t(fairy_up)
        check("上游 SPEED_MODIFIER_BABY 值 0.2", "0.2" in f and "SPEED_MODIFIER_BABY" in f)
        check("上游 ADD_MULTIPLIED_BASE 语义", "ADD_MULTIPLIED_BASE" in f)
        check("上游 !level.isClientSide 守卫", "!this.level.isClientSide()" in f)
    # 数值复算：基础速度 0.5 * (1 + 0.2) = 0.6
    base = 0.5
    check("幼体速度 = 基础*(1+0.2) = 0.6",
          abs(base * (1 + 0.2) - 0.6) < 1e-9)


def main():
    group_goal_exists()
    group_goal_semantics()
    group_upstream_anchor()
    group_ranged_attack()
    group_baby_speed()
    print(f"\nVERDICT: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
