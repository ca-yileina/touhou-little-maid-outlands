#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build 257 体验修复回归门禁。

锁住本轮针对真实游玩反馈的 7 个行为契约：
  1. 手持任意物品右键自家女仆仍能打开 GUI（命名牌 / 拴绳先走原版交互）
  2. INIT 魂符不能被当成「收纳石板」把女仆收走
  3. 睡姿动画优先级高于 attacked；浅水不播水平游泳
  4. 坐垫乘客挂点 -0.125（避免下沉穿模）
  5. 攻击目标离开岗位 / 主人工作半径后停手
  6. 拾取目标覆盖经验球 / 箭 / P 点，而不只是掉落物
  7. 任务列表支持滚轮翻页

这些断言只校验源码契约；真机手感仍需客户端验证。
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

fails = 0


def check(name, ok, detail=""):
    global fails
    if ok:
        print(f"  PASS  {name}")
    else:
        fails += 1
        print(f"  FAIL  {name}" + (f"  {detail}" if detail else ""))


def read(rel):
    return (PKG / rel).read_text(encoding="utf-8")


def strip_comments(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def between(text, start, end):
    a = text.index(start)
    return text[a:text.index(end, a)]


def main():
    maid = strip_comments(read("entity/EntityMaid.java"))
    goals = strip_comments(read("entity/ai/MaidGoals.java"))
    perception = strip_comments(read("entity/ai/MaidPerception.java"))
    pickup = strip_comments(read("entity/task/MaidItemPickup.java"))
    sit = strip_comments(read("entity/EntitySit.java"))
    gui = strip_comments(read("client/GuiMaidMain.java"))

    print("[1] 任意手持物右键开 GUI")
    interact = between(maid, "public boolean processInteract", "private boolean applyHeldItem")
    check("先给原版交互（命名牌 / 拴绳）机会",
          "super.processInteract(player, hand)" in interact)
    idx = interact.index("this.getDistanceSq(player) <= 64.0D")
    gui_branch = interact[max(0, idx - 300):idx]
    check("GUI 分支不再要求空手",
          "held.isEmpty()" not in gui_branch)

    print("[2] INIT 魂符不收纳女仆")
    check("只有 EMPTY 石板触发 capture",
          "ItemSmartSlab.Type.EMPTY) {" in maid
          and "slab.type() != com.github.tartaricacid.touhoulittlemaid.item.ItemSmartSlab.Type.HAS_MAID" not in maid)

    print("[3] 动画优先级与浅水门控")
    pose = between(maid, "private PlayState poseController", "if (!want.equals")
    check("sleep 判定排在 attacked 之前",
          pose.index("maid.isInBed()") < pose.index("maid.hurtTime > 0"))
    check("游泳用 visuallySwimming 分流 swim / swim_stand",
          "visuallySwimming" in pose and "swim_stand" in pose)

    print("[4] 坐垫乘客挂点")
    check("EntitySit 挂点 -0.125",
          re.search(r"getMountedYOffset\(\)\s*\{\s*return -0\.125D;", sit) is not None)

    print("[5] 战斗 leash")
    combat = between(goals, "public static final class CombatGoal", "public static final class RestGoal")
    check("canContinue 计算岗位 / 主人半径",
          "MaidCombatLogic.withinAttackLeash(maid, target)" in combat
          and "withinAttackLeash(EntityMaid maid, EntityLivingBase target)" in
          read("entity/ai/MaidCombatLogic.java"))
    check("超出半径清目标，避免边界抖动",
          "maid.setAttackTarget(null);" in combat)

    print("[6] 拾取目标泛化")
    check("感知层候选为 Entity + isPickupTarget",
          "getEntitiesWithinAABB(net.minecraft.entity.Entity.class" in perception
          and "isPickupTarget(maid, entity)" in perception)
    check("拾取类型覆盖经验球 / 箭 / P 点",
          "EntityXPOrb" in pickup and "EntityArrow" in pickup and "EntityPowerPoint" in pickup)
    check("PickupGoal 用 XYZ 且经 MaidMovement 统一入口",
          "MaidMovement.moveTo(maid, target.posX" in goals)

    print("[7] 任务列表滚轮翻页")
    check("GuiMaidMain 覆写 handleMouseInput 并读滚轮",
          "public void handleMouseInput()" in gui and "getEventDWheel()" in gui)
    check("滚轮只在任务列表展开时生效",
          "taskListOpen" in between(gui, "public void handleMouseInput", "super.handleMouseInput()"))

    print()
    print(f"结果：{7 - fails if fails <= 7 else 0} 组 / {fails} 项失败" if fails
          else "结果：7 组体验契约全部通过")
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
