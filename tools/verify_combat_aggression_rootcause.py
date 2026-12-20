#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build182 战斗欲望根因回归契约。

锁定三处「女仆选了攻击任务却不打怪」的实证根因修复：

R1. MaidPerception.withinHome 必须在家模式关闭时直接放行 ——
    对齐上游 EntityMaid.isWithinHome → hasHome() = isHomeModeEnable()。
    旧实现只判 restrictCenter != ORIGIN，而刷怪蛋/魂符/号角在生成时就会写入
    restrictCenter，导致默认「家模式关闭」的女仆被出生点 8 格锁死，走出 8 格
    后索敌恒为 null。

R2. scanNearestVisible 的可达性 BFS 只能是「优先」，不能是硬过滤 ——
    上游 IAttackTask.findFirstValidAttackTarget 是 findClosest(canAttack &&
    isWithinHome)，没有 BFS 可达性要求。旧实现 reach.isUsable()==false 时直接
    return null，僵尸贴脸 0.9 格也会索敌为空（真机日志 found=null）。

R3. CombatGoal.stop 不得无条件清空 attackTarget ——
    否则追怪离主人超过 startDistance 被 FOLLOW(3) 抢占时，有效目标被清、
    follow 失去让位依据，形成「打一下就跑回主人」的抖动。

R4. 切任务必须清 attackTarget（配合 R3，避免旧目标串到新任务）。

R5. 战斗让位判据用「目标↔主人」距离（对齐上游 TaskAttack.farAway），
    不再用旧的错误常量 COMBAT_FORCE_FOLLOW_DISTANCE（女仆↔主人，判据对象搞反）。

R6. 自检必须保留 attack_home_offset 用例（家模式关闭 + 远家园点仍攻击）。
"""
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "src/main/java/com/github/tartaricacid/touhoulittlemaid")

results = []


def read(rel):
    with open(os.path.join(SRC, rel), encoding="utf-8") as f:
        return f.read()


def strip_comments(text):
    """剔除 // 与 /* */ 注释，避免断言匹配到注释里的说明文字。"""
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    text = re.sub(r"//[^\n]*", "", text)
    return text


def check(name, ok, msg=""):
    results.append((ok, name, msg))


perception = read("entity/ai/MaidPerception.java")
combat = read("entity/ai/MaidCombatLogic.java")
goals = read("entity/ai/MaidGoals.java")
maid = read("entity/EntityMaid.java")
test = read("runtime/MaidAiSelfTest.java")

# --- R1: withinHome 先判家模式 ---
p_clean = strip_comments(perception)
m = re.search(r"public static boolean withinHome\([^)]*\)\s*\{(.*?)\n    \}", p_clean, re.S)
body = m.group(1) if m else ""
first_stmt = ""
for line in body.splitlines():
    line = line.strip()
    if line and not line.startswith("@"):
        first_stmt = line
        break
check("R1 withinHome 首句判 isHomeModeEnable",
      "isHomeModeEnable()" in first_stmt and "return true" in first_stmt,
      "首句应为 if (!maid.isHomeModeEnable()) return true;  实际: " + first_stmt)

# --- R2: BFS 不能硬过滤 ---
c_clean = strip_comments(combat)
scan_start = c_clean.find("static EntityLivingBase scanNearestVisible(")
scan = c_clean[scan_start:].split("\n    }", 1)[0] if scan_start >= 0 else ""
if "return scanVisible(maid, null, 0);" in scan:
    scan = c_clean.split("private static EntityLivingBase scanVisible(", 1)[1].split("\n    }", 1)[0]
check("R2 scanNearestVisible 不再因 BFS 不可用直接 return null",
      "if (!reach.isUsable()) return null;" not in scan,
      "仍存在 reach.isUsable() 为 false 时直接放弃")
check("R2 BFS 之后有退化返回最近候选",
      0 <= scan.find("MaidReachability.around(") < scan.rfind("return visible.get(0).entity;"),
      "缺少 BFS 不可用/全部不可达时退回最近可见候选")

# --- R3: CombatGoal.stop 条件清目标 ---
g_clean = strip_comments(goals)
cg_idx = g_clean.find("class CombatGoal")
cg_body = g_clean[cg_idx:cg_idx + 6000] if cg_idx >= 0 else ""
stop_idx = cg_body.find("public void stop")
stop_body = cg_body[stop_idx:stop_idx + 600] if stop_idx >= 0 else ""
check("R3 CombatGoal.stop 只在目标失效时清空",
      "isValidTarget(maid, maid.getAttackTarget())" in stop_body
      and "setAttackTarget(null)" in stop_body,
      "stop 仍无条件清空 attackTarget")

# --- R4: 切任务清目标 ---
m4 = re.search(r"public void resetTaskExecutors\(\)\s*\{(.*?)\n    \}", strip_comments(maid), re.S)
r4 = m4.group(1) if m4 else ""
check("R4 resetTaskExecutors 清 attackTarget",
      "setAttackTarget(null)" in r4,
      "切任务未清攻击目标，旧目标会串到新任务")

# --- R5: 战斗让位判据对齐上游（目标↔主人），删除错误的女仆↔主人硬切断 ---
check("R5 让位判据用目标↔主人距离，已删错误常量",
      "COMBAT_FORCE_FOLLOW_DISTANCE" not in g_clean
      and "withinAttackLeash(maid, target)" in g_clean and "owner.getDistance(target)" in c_clean,
      "仍在使用错误的女仆↔主人距离判据 / 常量未删除")

# --- R6: 自检用例保留 ---
check("R6 自检保留 attack_home_offset 用例",
      '"attack_home_offset"' in test and "setupAttackHomeOffset" in test,
      "attack_home_offset 用例被移除")

failed = [r for r in results if not r[0]]
for ok, name, msg in results:
    print(("PASS  " if ok else "FAIL  ") + name + (("  <- " + msg) if msg and not ok else ""))
print()
print("结果: %d PASS / %d FAIL" % (len(results) - len(failed), len(failed)))
sys.exit(1 if failed else 0)
