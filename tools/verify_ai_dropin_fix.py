#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build192 女仆生物 AI 对照上游 26.1.2 的 6 项确定性修复门禁

由三份对照审计报告（战斗 / 感知仲裁跟随 / addon）逐条验证后落地，
每一项都带文件:行号证据与上游语义对照，过滤掉「已实现/正常设计」的假阳性。

  F1 REST 无床无座时永久霸占 running（饿死漫游/在家餐）→ 退避让位
  F2 地面跟随未排除旁观者主人 → ownerStateConditions 对齐上游
  F3 远程箭矢有重力导致远距离打空 → setNoGravity(true) 对齐 TaskBowAttack
  F4 放弃不可达目标后立即重锁同一目标死循环 → 短期黑名单
  F5 HealGoal(4) 抢占战斗(5)并 clearPath 制造战斗空窗 → 降到同级+去清路径
  F6 backAway 零向量回退方向朝前而非背对 → 与 fleeFrom 统一

只读源码文本，不依赖 Minecraft。用法: python3 tools/verify_ai_dropin_fix.py
"""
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
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}" + (f"  [{detail}]" if detail else ""))


def read(rel):
    p = PKG / rel
    return p.read_text(encoding="utf-8") if p.exists() else ""


def block(src, marker, span=1400):
    """截取 marker 之后 span 字符，用于局部语义判定。"""
    i = src.find(marker)
    return src[i:i + span] if i >= 0 else ""


goals = read("entity/ai/MaidGoals.java")
perc = read("entity/ai/MaidPerception.java")
exec_ = read("entity/task/AttackTaskExecutor.java")
maid = read("entity/EntityMaid.java")
combat = read("entity/ai/MaidCombatLogic.java")
move = read("entity/ai/MaidMovement.java")

print("== F1 REST 无床无座退避 ==")
# RestGoal 类含大段注释，截取到下一个 Goal（HealGoal）之前
_rest_start = goals.find("public static final class RestGoal")
_rest_end = goals.find("public static final class HealGoal", _rest_start)
rest = goals[_rest_start:_rest_end]
check("F1a RestGoal 有退避字段 noRestSpotUntil", "noRestSpotUntil" in rest)
check("F1b 有退避常量 NO_REST_SPOT_COOLDOWN", "NO_REST_SPOT_COOLDOWN" in rest)
check("F1c canUse 在退避期内返回 false", "maid.ticksExisted < this.noRestSpotUntil" in rest)
check("F1d trySit 失败写退避", "this.noRestSpotUntil = (long) maid.ticksExisted + NO_REST_SPOT_COOLDOWN" in rest)
check("F1e 坐下清退避（可恢复）", "this.noRestSpotUntil = Long.MIN_VALUE" in rest)

print("== F2 旁观者主人过滤 ==")
refresh = block(perc, "public void refresh(EntityMaid maid)")
check("F2a refresh 内判 isSpectator", "isSpectator()" in refresh)
check("F2b 用 EntityPlayer 模式匹配（ owner 静态类型无该方法）",
      "instanceof net.minecraft.entity.player.EntityPlayer player && player.isSpectator()" in refresh)
check("F2c spectator 时把 owner 置 null", "this.owner = null" in refresh)

print("== F3 箭矢无重力 ==")
# build214：fire() 前部新增 FFD 弩/三叉戟与 Wizardry 法杖的 early-return 分派，
# 固定 span 截断会把弓箭弹道挤出窗口。改为从 fire() 到 fireDanmaku() 之间完整提取。
_fire_start = exec_.find("private void fire(EntityMaid maid, EntityLivingBase target)")
_fire_end = exec_.find("private void fireDanmaku(", _fire_start)
fire = exec_[_fire_start:_fire_end] if _fire_start >= 0 and _fire_end > _fire_start else ""
check("F3a fire() 调 setNoGravity(true)", "arrow.setNoGravity(true)" in fire)
check("F3b 移除旧的抛物线补偿 horiz*0.05", "horiz * 0.05D" not in fire)

print("== F4 放弃目标短期黑名单 ==")
check("F4a EntityMaid 有 abandonedTargets 字段", "abandonedTargets" in maid)
check("F4b 有屏蔽时长常量", "ABANDON_BLACKLIST_TICKS" in maid)
check("F4c forceAttackTargetRescan 写黑名单", "abandonedTargets.put" in maid)
check("F4d 惰性清理过期条目", "removeIf" in maid)
check("F4e 提供 isAbandonedTarget 查询", "public boolean isAbandonedTarget" in maid)
check("F4f 索敌扫描过滤已放弃目标", "maid.isAbandonedTarget(candidate)" in combat)

print("== F5 HealGoal 不打断战斗 ==")
create = block(goals, "public static List<MaidGoal> create()")
# CombatGoal 声明必须早于 HealGoal（同级按声明顺序先被 acquire）
check("F5a CombatGoal 声明在 HealGoal 之前",
      create.find("new CombatGoal()") < create.find("new HealGoal()"))
heal = block(goals, "public static final class HealGoal")
check("F5b HealGoal 优先级为 5（原 4）", "return 5;" in heal)
check("F5c HealGoal.tick 不再 clearPath", "clearPath()" not in heal)

print("== F6 逃离方向（backAway + fleeFrom threat 重合 fallback）==")
check("F6a 旧苦力怕专属 backAway 已移除（改由 runAwayFrom / MaidCreeperDefense）",
      "public static void backAway(" not in move)
all_java = "".join(p.read_text(encoding="utf-8") for p in PKG.rglob("*.java"))
check("F6b r35：苦力怕躲女仆已删除，改为女仆苦力怕条令（CreeperDoctrine/MaidCreeperDefense）",
      not (PKG / "entity/ai/CreeperAvoidMaidGoal.java").exists()
      and not (PKG / "event/MaidWorldEvents.java").exists()
      and "extends EntityAIAvoidEntity<EntityMaid>" not in all_java
      and (PKG / "ai/CreeperDoctrine.java").exists()
      and (PKG / "entity/ai/MaidCreeperDefense.java").exists())
flee = block(move, "public static void fleeFrom(")
check("F6d fleeFrom 无威胁分支仍朝 -forward（+sin/-cos）",
      "dx = Math.sin" in flee and "dz = -Math.cos" in flee)
check("F6e fleeFrom 不再有朝前回退 -sin/+cos",
      "dx = -Math.sin" not in flee)

print("== F7 addon 扩展点：自定义任务执行器注册 ==")
tasks = read("entity/task/MaidTaskExecutors.java")
check("F7a 提供公开 register 方法", "public static synchronized boolean register(" in tasks)
check("F7b 拒绝覆盖内置任务", "FACTORY.containsKey(taskId)" in tasks)
# build217：校验升级为 null + 长度 + 正则 + factory（比旧 isEmpty 检查更强）
check("F7c 拒绝非法 id/factory",
      "taskId == null || taskId.length() > 16383 || factory == null" in tasks
      and "ADDON_ID.matcher(taskId).matches()" in tasks)
check("F7d 注册后 create 可解析（共用 FACTORY）", "FACTORY.put(taskId, factory)" in tasks)

print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
sys.exit(1 if FAIL else 0)
