#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 战斗目标选择契约校验 (build 145)

背景（对比上游 26.1.2）：

1. `IAttackTask.findFirstValidAttackTarget` 找的是
   `NEAREST_VISIBLE_LIVING_ENTITIES` 里「canAttack 且 isWithinHome」的最近一只，
   而 `canAttack` 还排除了 ArmorStand / 本模组实体 / Player / 有主宠物 /
   `MaidNoAttack` 命名的生物。
2. `MaidPathFindingBFS` 把「可达性」做成一次 BFS 扩散，任务与索敌共享；
   本地 build128 是「可见候选逐个 A* + 6 次预算」，预算外的候选永远不评估。
3. `MaidAttackStrafingTask` 的走位以武器最大射程为界；近战分支
   `MaidMeleeAttack` 只在 `isWithinMeleeAttackRange` 成立时挥击。

本脚本固化 build145 的取舍：

  A. MaidCombatLogic：BFS 索敌 / 家园过滤 / MaidNoAttack / ArmorStand / 飞行目标探测点
  B. AttackTaskExecutor：追击超时 / reach 按实际攻击方式取 / 苦力怕距离统一 / 只在有弓时换弓
  C. 反向断言：旧版的 6 次 A* 预算与 reachProbePos 已经消失

只读源码，不依赖 Minecraft。用法: python3 tools/verify_combat_reach.py
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
COMBAT = PKG / "entity/ai/MaidCombatLogic.java"
EXEC = PKG / "entity/task/AttackTaskExecutor.java"
REACH = PKG / "entity/ai/navigation/MaidReachability.java"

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


def strip_comments(src: str) -> str:
    out = []
    i, n = 0, len(src)
    while i < n:
        if src.startswith("//", i):
            j = src.find("\n", i)
            i = n if j < 0 else j
        elif src.startswith("/*", i):
            j = src.find("*/", i + 2)
            i = n if j < 0 else j + 2
        elif src[i] == '"':
            j = i + 1
            while j < n:
                if src[j] == "\\":
                    j += 2
                elif src[j] == '"':
                    break
                else:
                    j += 1
            out.append(src[i:j + 1])
            i = j + 1
        else:
            out.append(src[i])
            i += 1
    return "".join(out)


def group_combat():
    print("[A] MaidCombatLogic 目标选择")
    src = COMBAT.read_text(encoding="utf-8")
    code = strip_comments(src)

    check("引入 MaidReachability", "import com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidReachability;" in src)
    check("MaidNoAttack 常量与上游一致", 'MAID_NO_ATTACK_TAG = "MaidNoAttack"' in code)
    check("排除盔甲架", "target instanceof EntityArmorStand" in code)
    check("命名牌前缀过滤", "customName.startsWith(MAID_NO_ATTACK_TAG)" in code)
    leash_start = code.find("public static boolean withinAttackLeash(")
    leash_end = code.find("public static ", leash_start + 10)
    leash = code[leash_start:leash_end if leash_end > 0 else len(code)]
    scan = code.split("public static EntityLivingBase scanNearestVisible(", 1)[1].split("visible.isEmpty()", 1)[0]
    check("扫描通过统一攻击范围检查家园边界；远程按射程不受家园限制",
          "if (!withinAttackLeash(maid, candidate)) continue;" in scan
          and "!MaidPerception.withinHome(maid, target.getPosition())" in leash
          and "CombatRange26.isRangedTask(maid.getTaskId())" in leash)
    check("一次 BFS 覆盖扫描区域", "MaidReachability.around(maid, (int) Math.ceil(range), SCAN_Y_RANGE)" in code)
    # build182：可达性从「硬过滤」改为「优先」。上游 findFirstValidAttackTarget 是
    # findClosest(canAttack && isWithinHome)，没有 BFS 可达性要求；旧版 reach 起点
    # 无效就 return null，导致僵尸贴脸 0.9 格也索敌为空（真机 found=null）。
    check("BFS 不可用时不再直接放弃",
          "if (!reach.isUsable()) return null;" not in code)
    check("BFS 不可用/全不可达时退回最近可见候选",
          "return visible.get(0).entity;" in code)
    check("飞行目标探测点复用 probePos", "reach.canReach(MaidReachability.probePos(maid, s.entity))" in code)
    check("垂直半径常量化", "SCAN_Y_RANGE = 6" in code)

    # 排序与敌对加权是 build128 的核心，不能被 BFS 改造覆盖掉
    check("候选按分数排序", "visible.sort(Comparator.comparingDouble" in code)
    check("敌对生物与护主/苦力怕接入统一效用评分", "utilityOf(maid, candidate)" in code and "TargetScore.combatUtility" in code)
    check("空候选直接返回（不建 BFS）", "if (visible.isEmpty()) return null;" in code)
    check("BFS 用 try-with-resources 释放", "try (MaidReachability reach = MaidReachability.around" in code)

    # 分层不变：合法性判定不掺距离/视线/家园
    valid = code[code.find("public static boolean isValidTarget"):code.find("private static boolean isProvoked")]
    check("isValidTarget 仍不判距离/视线/家园",
          "canEntityBeSeen" not in valid and "getDistance" not in valid and "withinHome" not in valid)

    # 反向断言：旧实现的两个特征必须消失
    check("反向：6 次 A* 预算已移除", "REACH_PROBE_BUDGET" not in code)
    check("反向：局部 reachProbePos 已移除", "private static BlockPos reachProbePos" not in code)
    check("反向：不再逐候选跑 A*", "MaidMovement.canReach(maid" not in code)


def group_exec():
    print("[B] AttackTaskExecutor 追击与远程")
    src = EXEC.read_text(encoding="utf-8")
    code = strip_comments(src)

    check("追击计时字段", "private int chaseNoPathTicks;" in code)
    check("放弃阈值常量 = 60", "CHASE_GIVEUP_TICKS = 60" in code)
    check("无路径及只能走到墙边的部分路径均按实际接近进度计时",
          "distance < bestDistance - 0.25D" in code
          and "++this.chaseNoPathTicks >= CHASE_GIVEUP_TICKS" in code
          and "!approaching" in code
          and "bestDistance = distance;" in code)
    # build181：放弃重选时用 forceAttackTargetRescan() 强制下一 tick 立即重扫，
    # 取代旧的 scanCooldown = 0（后者配合 20~39 tick 的 SCAN_BASE，是攻击欲望低的根因）
    # build243：无参版改为带参版（清空目标前显式传入被放弃目标，修复黑名单死代码）
    check("超阈值清目标重选",
          "maid.setAttackTarget(null);" in code
          and ("maid.forceAttackTargetRescan();" in code
               or "maid.forceAttackTargetRescan(target);" in code
               or "this.scanCooldown = 0;" in code))
    check("reach 按能否射击取（远程 searchRange / 近战 meleeReach）",
          "double reach = canShoot ? searchRange(maid) : MaidCombatLogic.meleeReach(maid, target);" in code)
    check("canShoot 在 reach 之前算出", code.find("boolean canShoot") < code.find("double reach = canShoot"))
    check("reset 复位追击计时",
          code.find("this.chaseNoPathTicks = 0;") < code.find("public void reset()") + 400)

    # build214：从 has(Items.BOW) 升级为遍历背包 + 武器判定；
    # r38：补武器上移为 MaidCombatLogic.ensureTaskWeapon（遍历背包 + equipFromBackpack +
    # AttackTaskExecutor.isTaskWeapon 谓词），并在 tick 开头、canShoot 之前执行。
    logic = (PKG / "entity/ai/MaidCombatLogic.java").read_text(encoding="utf-8")
    check("只在背包有可用武器时换武器（ensureTaskWeapon + isTaskWeapon 遍历）",
          "if (!MaidCombatLogic.ensureTaskWeapon(maid))" in code
          and "maid.equipFromBackpack(" in logic
          and "AttackTaskExecutor.isTaskWeapon(taskId, stack)" in logic)
    check("换弓后重新判定 canShoot", code.find("ensureTaskWeapon(maid)") < code.find("boolean canShoot"))
    check("攻击执行器无苦力怕专属退避（上游由苦力怕避让目标 + 女仆恐慌处理）",
          "isCreeperFusing" not in code
          and "nearestFusingCreeper" not in code
          and "CREEPER_SAFE_DISTANCE" not in code)
    check("远程走位 strafing 保留", "strafeClockwise" in code and "this.strafeTime >= 20" in code)
    # build181：旧的 20~39 tick 随机化重扫被统一索敌入口（5 tick 时间戳）取代，
    # 这条断言的是已修复的缺陷本身 —— 改为断言新入口，避免契约锁死旧行为。
    check("重新索敌走统一入口（5 tick 时间戳，取代旧的随机化长节流）",
          "maid.tryRefreshAttackTarget();" in code
          and "SCAN_BASE + maid.getRNG().nextInt(SCAN_BASE)" not in code)


def group_reach():
    print("[C] MaidReachability 结构")
    src = REACH.read_text(encoding="utf-8")
    code = strip_comments(src)
    check("节点上限常量", "MAX_NODES = 8192" in code)
    check("visited 去重（fastutil 长整集合）", "LongOpenHashSet" in code)
    check("惰性扩散（while 循环里 poll）", "PathPoint node = this.queue.poll();" in code)
    check("范围过滤委托纯函数 ReachRange26",
          "ReachRange26.inRange(this.center.getX()" in code
          and "public static boolean inRange(" in (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/playbook/ReachRange26.java").read_text(encoding="utf-8"))
    check("展开复用 findPathOptions", "this.processor.findPathOptions(" in code)
    check("候选方块按距离排序", "candidates.sort(Comparator.comparingDouble(maid::getDistanceSqToCenter))" in code)
    check("候选实体按距离排序", "candidates.sort(Comparator.comparingDouble(maid::getDistanceSq))" in code)
    check("探测点支持悬空目标", "public static BlockPos probePos" in code)
    check("close 清空容器", "this.queue.clear();" in code and "this.visited.clear();" in code)


def main():
    print("=== 战斗目标选择契约校验 (build 145) ===")
    group_combat()
    group_exec()
    group_reach()
    print("")
    print(f"VERDICT  PASS={PASS} FAIL={FAIL}")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
