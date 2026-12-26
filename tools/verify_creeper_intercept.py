#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r35 苦力怕条令「不瞬移 + 护主锁定」门禁（源码锚定，非 Python 自证）。

背景：r35 早期版本为了让女仆把主人从爆炸圈里「踹开」，直接给苦力怕 motion 加
0.6→2.0 冲量；2.0 会让苦力怕在一脚内滑出 7 格，视觉上就是瞬移。现已彻底删除
速度冲量方案，改为：
  - 主人被已点燃苦力怕威胁时，战斗女仆优先把该苦力怕设为目标；
  - 近战靠 3 格苦力怕触及 + 多刀时间计算（CreeperDoctrine.canFinish）在引信内砍死；
  - 算不完就撤离，绝不给苦力怕直接加速度。
本门禁只断言 Java 源码里的真实接线/契约，不重抄逻辑。行为仍需真机确认。
"""
import os, re, sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "src", "main", "java", "com", "github", "tartaricacid", "touhoulittlemaid")

PASS = 0
FAIL = 0


def read(*rel):
    with open(os.path.join(SRC, *rel), encoding="utf-8") as f:
        return f.read()


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}  {detail}")


def main():
    doctrine = read("ai", "CreeperDoctrine.java")
    defense = read("entity", "ai", "MaidCreeperDefense.java")
    brain = read("entity", "MaidBrainAi.java")

    print("[1] 不瞬移：删除速度冲量踹飞方案")
    check("CreeperDoctrine 无 canShove / SHOVE_REACH / shoveClearsOwner",
          "canShove" not in doctrine and "SHOVE_REACH" not in doctrine
          and "shoveClearsOwner" not in doctrine)
    check("MaidCreeperDefense 无 SHOVE_IMPULSE / canShove / shoveAwayFrom",
          "SHOVE_IMPULSE" not in defense and "canShove" not in defense
          and "shoveAwayFrom" not in defense)
    check("MaidCreeperDefense 不给苦力怕写 motion/velocityChanged",
          "creeper.motionX" not in defense and "creeper.motionZ" not in defense
          and "creeper.velocityChanged" not in defense)
    check("MaidBrainAi 无 shoveCooldown / SHOVE_COOLDOWN_TICKS / canShove",
          "shoveCooldown" not in brain and "SHOVE_COOLDOWN_TICKS" not in brain
          and "canShove" not in brain and "shoveAwayFrom" not in brain)
    check("生产代码无 TLM_CREEPER_INTERCEPT 开关",
          "TLM_CREEPER_INTERCEPT" not in doctrine + defense + brain)

    print("[2] 苦力怕近战触及 3 格（3 格引信点与玩家一致）")
    m = re.search(r"CREEPER_MELEE_REACH\s*=\s*([0-9.]+)D", doctrine)
    check("CREEPER_MELEE_REACH = 3.0", m is not None and m.group(1) == "3.0", m.group(1) if m else "未找到")
    combat = read("entity", "ai", "MaidCombatLogic.java")
    check("MaidCombatLogic.meleeReach(maid, target) 对苦力怕取 max(基础, 3)",
          "meleeReach(EntityMaid maid, EntityLivingBase target)" in combat
          and "target instanceof EntityCreeper" in combat
          and "CreeperDoctrine.CREEPER_MELEE_REACH" in combat)
    check("meleeTick 使用目标相关触及", "double reach = meleeReach(maid, target);" in combat)
    check("AttackTaskExecutor 使用目标相关触及", "MaidCombatLogic.meleeReach(maid, target)" in read("entity", "task", "AttackTaskExecutor.java"))
    check("MaidCreeperDefense.canFinish 使用目标相关触及与多刀时间",
          "meleeReach(maid, creeper)" in defense and "meleeCooldown(maid, creeper)" in defense
          and "CreeperDoctrine.canFinish(" in defense)

    print("[3] 主人圈内：只做目标锁定，不推苦力怕")
    check("ownerThreat 以主人为中心扫描（不是女仆自己）",
          "public static EntityCreeper ownerThreat(EntityMaid maid)" in defense
          and "owner.getEntityBoundingBox().grow(reach)" in defense)
    check("ownerThreat 复用 mostUrgent + armed",
          "CreeperDoctrine.mostUrgent" in defense and "swelling[i] = armed(creeper)" in defense)
    idx = brain.find("private void tickCreeperDefense()")
    check("tickCreeperDefense 存在", idx != -1)
    seg = brain[idx:idx + 2600] if idx != -1 else ""
    check("自己安全但主人在圈内：战斗女仆锁定该苦力怕",
          "MaidCreeperDefense.ownerThreat(maid)" in seg
          and "MaidCombatLogic.isCombatTask(maid)" in seg
          and "maid.pinCreeperTarget(threat);" in seg)
    check("圈内分支只判 canFinish/撤离，不调用任何推离",
          "MaidCreeperDefense.canFinish(maid, danger)" in seg
          and "MaidCreeperDefense.evade(maid, danger)" in seg)

    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
