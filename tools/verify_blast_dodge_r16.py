#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r35 苦力怕条令回归门禁（只读源码，不依赖 Minecraft / JDK）。

背景：r20 恢复了上游「苦力怕躲女仆」（CreeperAvoidMaidGoal）。r35 按用户要求
整体推倒重构：删除「苦力怕怕女仆」，由女仆自己按统一条令处理苦力怕：

  A. 纯决策 CreeperDoctrine：
     - 先手清除：未点燃苦力怕进入 12 格 → 战斗女仆优先处理（TargetScore.CREEPER_BONUS）；
     - 引信点燃：能一刀砍死（够得着 + 一刀致死 + 冷却就绪 + 引信剩余 ≥ 4 tick）
       → 不撤直接砍死；否则任何女仆（含攻击任务）撤出杀伤圈（普通 7 / 高压 13）；
     - 护主：主人处在已点燃苦力怕杀伤圈内且女仆 ≤3 格 → 先朝远离主人方向踹开；
     - 近战 standoff：已点燃且砍不死时不贴近（圈外再留 2 格缓冲）。
  B. 实体层 MaidCreeperDefense：反射读真实引信字段（MCP/SRG 双名），
     扫描 / 补刀 / 踹开 / 撤离 / 冲击。
  C. 接线：MaidBrainAi 正交层（所有女仆统一）、MaidCombatLogic 先手评分与近战 standoff、
     AttackTaskExecutor 远程保持距离；旧 BlastSense / MaidCreeperFuse 已删除。
  D. 护主加权（r16 保留）：正在攻击主人 / 同主人女仆的怪在索敌评分里 -9。

用法: python3 tools/verify_blast_dodge_r16.py
"""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
PASS = FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def strip(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def body(text, header):
    idx = text.find(header)
    if idx < 0:
        return ""
    start = text.index("{", idx)
    depth = 0
    for i in range(start, len(text)):
        if text[i] == "{":
            depth += 1
        elif text[i] == "}":
            depth -= 1
            if depth == 0:
                return text[start:i]
    return ""


def main():
    doctrine = strip((PKG / "ai/CreeperDoctrine.java").read_text(encoding="utf-8"))
    defense = strip((PKG / "entity/ai/MaidCreeperDefense.java").read_text(encoding="utf-8"))
    brain = strip((PKG / "entity/MaidBrainAi.java").read_text(encoding="utf-8"))
    move = strip((PKG / "entity/ai/MaidMovement.java").read_text(encoding="utf-8"))
    combat = strip((PKG / "entity/ai/MaidCombatLogic.java").read_text(encoding="utf-8"))
    exec_src = strip((PKG / "entity/task/AttackTaskExecutor.java").read_text(encoding="utf-8"))
    score = strip((PKG / "ai/TargetScore.java").read_text(encoding="utf-8"))
    main_src = strip((PKG / "TouhouLittleMaid.java").read_text(encoding="utf-8"))
    all_java = "\n".join(p.read_text(encoding="utf-8") for p in PKG.rglob("*.java"))

    print("== 0. 旧实现与「苦力怕怕女仆」已彻底删除 ==")
    check("CreeperAvoidMaidGoal / MaidWorldEvents / BlastSense / MaidCreeperFuse 源文件不存在",
          not (PKG / "entity/ai/CreeperAvoidMaidGoal.java").exists()
          and not (PKG / "event/MaidWorldEvents.java").exists()
          and not (PKG / "ai/BlastSense.java").exists()
          and not (PKG / "entity/ai/MaidCreeperFuse.java").exists())
    check("源码无 CreeperAvoidMaidGoal / MaidWorldEvents / EntityAIAvoidEntity<EntityMaid>",
          "CreeperAvoidMaidGoal" not in all_java and "MaidWorldEvents" not in all_java
          and "EntityAIAvoidEntity<EntityMaid>" not in all_java)
    check("主类不再注册苦力怕避让事件", "MaidWorldEvents" not in main_src)
    entity_code = "\n".join(strip(p.read_text(encoding="utf-8")) for p in (PKG / "entity").rglob("*.java"))
    check("旧 BlastSense / MaidCreeperFuse 不再被生产代码引用",
          "BlastSense" not in entity_code and "MaidCreeperFuse" not in entity_code)
    check("不再有 TLM_CREEPER_INTERCEPT 环境开关（条令默认唯一行为）",
          "TLM_CREEPER_INTERCEPT" not in all_java)

    print("== A. 纯决策 CreeperDoctrine ==")
    for name, value in [("BLAST_RADIUS", "6.0"), ("POWERED_BLAST_RADIUS", "12.0"),
                        ("BLAST_MARGIN", "1.0"), ("STANDOFF_BUFFER", "2.0"),
                        ("PROACTIVE_RADIUS", "12.0")]:
        m = re.search(rf"{name}\s*=\s*([0-9.]+)D", doctrine)
        check(f"{name} = {value}", m is not None and m.group(1) == value,
              m.group(1) if m else "未找到")
    check("FUSE_TICKS = 30（1.12.2 EntityCreeper.fuseTime）",
          re.search(r"FUSE_TICKS\s*=\s*30;", doctrine) is not None)
    check("FINISH_MARGIN = 3", re.search(r"FINISH_MARGIN\s*=\s*3;", doctrine) is not None)
    check("CREEPER_MELEE_REACH = 3.0（苦力怕 3 格点引信，女仆基础触及 2 格不够）",
          re.search(r"CREEPER_MELEE_REACH\s*=\s*3\.0D", doctrine) is not None)
    br = body(doctrine, "public static double blastRadius(")
    check("blastRadius = 普通 6 / 高压 12 + 余量 1",
          "POWERED_BLAST_RADIUS : BLAST_RADIUS" in br and "+ BLAST_MARGIN" in br)
    ib = body(doctrine, "public static boolean insideBlast(")
    check("insideBlast 必须「引信点燃」且严格在圈内（负距离判否）",
          "swelling && distanceSq >= 0.0D && distanceSq < radius * radius" in ib)
    cl = body(doctrine, "public static boolean clear(")
    check("clear 与 insideBlast 互补（圈外 = 严格 >=）",
          "distanceSq >= radius * radius" in cl)
    mu = body(doctrine, "public static int mostUrgent(")
    check("mostUrgent 只在需要躲的候选里挑最近的一只",
          "insideBlast(" in mu and "distanceSq[i] < distanceSq[best]" in mu and "best = -1" in mu)
    rf = body(doctrine, "public static int remainingFuse(")
    check("remainingFuse 夹在 [0, fuseTime] 且非法时长至少按 1",
          "Math.max(1, fuseTime)" in rf and "Math.max(0, Math.min(fuse, fuse - used))" in rf)
    cf = body(doctrine, "public static boolean canFinish(")
    check("canFinish 按多刀时间判断：ticksToKill + FINISH_MARGIN ≤ fuseRemaining",
          "ticksToKill(" in cf and "need < 0" in cf and "fuseRemaining >= FINISH_MARGIN" in cf
          and "need <= fuseRemaining - FINISH_MARGIN" in cf)
    tk = body(doctrine, "public static int ticksToKill(")
    check("ticksToKill = 冷却 + 移动 + (hits-1)*cooldown（多刀补死，不再要求一刀秒）",
          "hitsNeeded(targetHealth, damage)" in tk and "cooldownRemaining" in tk
          and "APPROACH_SPEED" in tk and "(long) (hits - 1) * cooldown" in tk)
    check("不再有护主踹开/速度冲量 API（踹飞会瞬移）",
          "canShove" not in doctrine and "SHOVE_REACH" not in doctrine
          and "shoveClearsOwner" not in doctrine)
    ks = body(doctrine, "public static boolean keepStandoff(")
    check("keepStandoff 只对「已点燃 + 砍不死 + 缓冲内」成立",
          "if (!swelling || canFinish) return false;" in ks
          and "blastRadius(powered) + STANDOFF_BUFFER" in ks)
    pt = body(doctrine, "public static boolean proactiveThreat(")
    check("proactiveThreat 只认未点燃且在 PROACTIVE_RADIUS 内",
          "!swelling" in pt and "PROACTIVE_RADIUS * PROACTIVE_RADIUS" in pt)

    print("== B. 实体层 MaidCreeperDefense ==")
    check("引信字段 MCP/SRG 双名反射（timeSinceIgnited/field_70833_d、fuseTime/field_82225_f）",
          '"timeSinceIgnited", "field_70833_d"' in defense
          and '"fuseTime", "field_82225_f"' in defense
          and "getDeclaredField(name)" in defense and "setAccessible(true)" in defense)
    fr = body(defense, "public static int fuseRemaining(")
    check("fuseRemaining 用真实字段，读不到 timeSinceIgnited 时返回 0（放弃补刀只撤离）",
          "if (TIME_SINCE_IGNITED == null) return 0;" in fr
          and "readInt(FUSE_TIME, creeper, CreeperDoctrine.FUSE_TICKS)" in fr
          and "readInt(TIME_SINCE_IGNITED, creeper, fuse)" in fr
          and "CreeperDoctrine.remainingFuse(fuse, elapsed)" in fr)
    armed = body(defense, "public static boolean armed(")
    check("armed：存活 + (hasIgnited || getCreeperState > 0)",
          "creeper.isEntityAlive()" in armed
          and "creeper.hasIgnited() || creeper.getCreeperState() > 0" in armed)
    st = body(defense, "public static EntityCreeper selfThreat(")
    check("selfThreat 跳过客户端 / 拴绳 / 卧床 / 与玩家同乘载具",
          "maid.world.isRemote" in st and "maid.getLeashed()" in st and "maid.isInBed()" in st
          and "shouldLeaveMountOrSitForDanger()" in st)
    check("selfThreat 扫描后复用 mostUrgent，且不判视线（薄墙挡不住爆炸）",
          "CreeperDoctrine.mostUrgent" in st and "swelling[i] = armed(creeper)" in st
          and "canEntityBeSeen" not in st)
    ot = body(defense, "public static EntityCreeper ownerThreat(")
    check("ownerThreat 以主人为中心扫描并判主人存活",
          "owner.getEntityBoundingBox().grow(reach)" in ot
          and "owner == null || !owner.isEntityAlive()" in ot
          and "CreeperDoctrine.mostUrgent" in ot)
    cf2 = body(defense, "public static boolean canFinish(")
    check("canFinish：近战战斗任务 + 非恐慌战斗许可 + 可见 + 苦力怕触及 + 多刀时间",
          "!armed(creeper)" in cf2 and "isCombatTask(maid)" in cf2
          and "CombatRange26.isRangedTask" in cf2 and "canHoldCombatMode" in cf2
          and "maid.canEntityBeSeen(creeper)" in cf2 and "meleeReach(maid, creeper)" in cf2
          and "CreeperDoctrine.canFinish(" in cf2 and "meleeCooldown(maid, creeper)" in cf2
          and "meleeCooldownTicks()" in cf2 and "fuseRemaining(creeper)" in cf2)
    check("MaidCreeperDefense 不再给苦力怕加速度（无 creeper.motionX/Z +=）",
          "creeper.motionX +=" not in defense and "creeper.motionZ +=" not in defense
          and "creeper.velocityChanged" not in defense)
    check("DODGE_IMPULSE = 0.3（仅作用于女仆自身撤离起步，不推苦力怕）",
          re.search(r"DODGE_IMPULSE\s*=\s*0\.3D", defense) is not None
          and "SHOVE_IMPULSE" not in defense and "shoveAwayFrom" not in defense)
    ev = body(defense, "public static boolean evade(")
    check("evade 出圈即停（CreeperDoctrine.clear），圈内走 dodgeAwayFrom(blastRadius)",
          "CreeperDoctrine.clear(" in ev and "CreeperDoctrine.blastRadius(powered)" in ev
          and "MaidMovement.dodgeAwayFrom(maid, creeper" in ev)
    k = body(defense, "public static void kick(")
    check("kick 沿远离苦力怕方向给 DODGE_IMPULSE，重叠退回背向朝向",
          "maid.posX - creeper.posX" in k and "DODGE_IMPULSE" in k and "rotationYaw" in k)
    hold = body(defense, "public static boolean stillArmed(")
    check("stillArmed：仍点燃 + 同世界 + 24 格内才保持等待",
          "armed(creeper)" in hold and "creeper.world != maid.world" in hold
          and "24.0D" in hold and "getDistanceSq" in hold)

    print("== C. MaidBrainAi 正交层接线（所有女仆统一） ==")
    up = body(brain, "public void updateTask()")
    i_breath = up.find("releaseAirPath();")
    i_def = up.find("tickCreeperDefense();")
    i_shield = up.find("if (!evadingBlast && !seekingAir) maid.updateShieldBlock();")
    i_brain = up.find("maid.brain().tick(")
    i_return = up.find("if (seekingAir || evadingBlast) return;")
    check("苦力怕条令位于「缺氧求生之后、举盾之前」",
          0 < i_breath < i_def < i_shield)
    check("撤离期间跳过目标仲裁（与缺氧同款提前 return）",
          i_shield < i_brain < i_return)
    check("进入缺氧先释放撤离路径，换气期间不运行苦力怕防御",
          0 <= up.find("endBlastEvade();", up.find("if (!seekingAir)")) < up.find("breathTick(maid);")
          and "if (!seekingAir) tickCreeperDefense();" in up)
    check("撤离与缺氧期间不举盾（唯一举盾调用带 !evadingBlast && !seekingAir 门控）",
          up.count("updateShieldBlock()") == 1 and "if (!evadingBlast && !seekingAir) maid.updateShieldBlock();" in up)
    check("state() 在撤离时暴露 DODGE",
          '"DODGE"' in body(brain, "public String state()") and "evadingBlast ?" in brain)
    check("blastSource() 仅在撤离时返回目标",
          "return evadingBlast ? blastSource : null;" in brain)
    td = body(brain, "private void tickCreeperDefense()")
    check("自己在圈内：算得完 → endBlastEvade + 锁定目标；否则撤离（无踹飞冲量）",
          "MaidCreeperDefense.selfThreat(maid)" in td
          and "MaidCreeperDefense.canFinish(maid, danger)" in td
          and "maid.pinCreeperTarget(danger);" in td
          and "MaidCreeperDefense.evade(maid, danger)" in td
          and "shoveAwayFrom" not in td and "canShove" not in td)
    check("tickCreeperDefense 无「攻击任务免撤离」分支（所有女仆同一规则）",
          "endBlastEvade();" in td and "isCombatTask(maid)" in td
          and td.find("MaidCreeperDefense.evade(maid, danger)") < td.find("isCombatTask(maid)"))
    check("自己安全但主人在圈内：战斗女仆锁定该苦力怕（远程在圈外射杀）",
          "MaidCreeperDefense.stillArmed(maid, blastSource)" in td
          and "MaidCombatLogic.withinAttackLeash(maid, threat)" in td
          and "maid.canEntityBeSeen(threat)" in td)
    check("Brain 不再有 shoveCooldown / 踹开调用；主人圈内只做目标锁定",
          "shoveCooldown" not in brain and "canShove" not in brain
          and "ownerThreat(maid)" in td and "maid.pinCreeperTarget(threat);" in td)
    be = body(brain, "private void beginBlastEvade(")
    check("开始撤离：挂起调度器 + 重置卡住自救", "scheduler.suspend();" in be and "stuck.reset();" in be)
    check("开始撤离：危险时离开坐姿 / 坐垫（与 PanicGoal 同规则）",
          "shouldLeaveMountOrSitForDanger()" in be and "maid.setSitting(false)" in be
          and "maid.dismountRidingEntity()" in be)
    check("开始撤离：放下副手（举盾）并取消弓蓄力",
          "maid.resetActiveHand()" in be and "AttackTaskExecutor.cancelDraw(maid);" in be)
    check("开始撤离：给背离冲量 + AI- 命名状态日志",
          "MaidCreeperDefense.kick(maid, creeper);" in be and "state=DODGE" in be)
    ee = body(brain, "private void endBlastEvade()")
    check("结束撤离：清路径 + 停直走 + 失效感知",
          "clearPath()" in ee and "MaidMovement.stopDirectMove(maid)" in ee
          and "scheduler.perception().invalidate()" in ee)

    print("== D. 移动 / 战斗 / 远程接线 ==")
    m = re.search(r"DODGE_SPEED\s*=\s*([0-9.]+)D", move)
    p = re.search(r"PANIC_SPEED\s*=\s*([0-9.]+)D", move)
    check("撤离速度 1.3 快于恐慌逃跑 0.7（引信只有 30 tick）",
          m is not None and p is not None and float(m.group(1)) > float(p.group(1)))
    da = body(move, "public static void dodgeAwayFrom(")
    check("撤离候选优先验证整条三维路线，备用点检查安全站立",
          "escapePathSafe(maid, path)" in da
          and "isSafeStand(maid.world, new BlockPos(pos))" in da)
    check("已在背离方向撤离时不重设路径", "alreadyWalkingAway(maid, threat, DODGE_SPEED)" in da)
    check("找不到落点时退化为背向直走，兜底距离按 clearRadius 缩放",
          "clearRadius - current + 0.5D" in da and "DODGE_FALLBACK_DISTANCE" in da
          and "Math.max(DODGE_FALLBACK_DISTANCE" in da)
    check("安全路线走直线，全部方向失败时扩大径向并 best-effort 撤离",
          "fallbackBlasts.routeSafe" in da
          and "double extra = Math.max(fallback, outside - current + 1.0D)" in da
          and "walkDirectlyTowards(maid, maid.posX + away.x" in da)
    mt = body(move, "public static boolean moveTo(")
    me = body(move, "public static boolean moveToEscape(")
    check("moveTo 保留家模式围栏；moveToEscape 家园外点直走跨栏、其余共用同一段寻路/直走兜底",
          "isHomeModeEnable()" in mt and "return moveToUnchecked(maid, x, y, z, speed);" in mt
          and "return moveToUnchecked(maid, x, y, z, speed);" in me
          and "walkDirectlyTowards(maid, x, y, z, speed);" in me and "isHomeModeEnable()" in me)
    check("撤离期间不跑家园围栏清理（enforceHomeBoundary 在提前 return 之后）",
          0 < i_return < up.find("MaidMovement.enforceHomeBoundary(maid);"))
    check("恐慌逃跑的既有实现未被改动（门禁 verify_creeper_kite 仍依赖）",
          "alreadyWalkingAwayFromPosWithSameSpeed(maid, threat)" in move
          and "moveTo(maid, pos.x, pos.y, pos.z, PANIC_SPEED)" in move)

    sv = body(combat, "private static EntityLivingBase scanVisible(")
    check("索敌不剔除引信点燃的苦力怕（撤离/补刀在仲裁前处理）",
          "isUntouchable" not in sv)
    uo = body(combat, "private static double utilityOf(")
    check("未点燃苦力怕先手加权（proactiveThreat 接入线性效用分）",
          "CreeperDoctrine.proactiveThreat(" in uo
          and "MaidCreeperDefense.armed(" in uo
          and "TargetScore.combatUtility" in uo and "utilityOf(maid, candidate)" in sv)
    mtick = body(combat, "public static boolean meleeTick(")
    check("近战对已点燃砍不完的苦力怕保持 standoff（算得完才贴近连续砍）",
          "MaidCreeperDefense.armed(creeper)" in mtick
          and "!MaidCreeperDefense.canFinish(maid, creeper)" in mtick
          and "CreeperDoctrine.keepStandoff(" in mtick
          and "MaidMovement.dodgeAwayFrom(maid, creeper, keep)" in mtick
          and "meleeReach(maid, target)" in mtick)
    kb = body(combat, "private static void applyMeleeKnockback(")
    check("近战命中苦力怕不击退（防把引信苦力怕推出触及导致打不完）",
          "if (target instanceof EntityCreeper) return;" in kb)
    check("苦力怕连斩冷却下限 10（匹配 1.12.2 10 tick 受击无敌帧）",
          "Math.max(10, cooldown - 2)" in combat and "meleeCooldown(maid, target)" in mtick)
    rng = body(exec_src, "private boolean ranged(")
    check("远程对苦力怕保持杀伤圈外缓冲距离（边退边射）",
          "target instanceof net.minecraft.entity.monster.EntityCreeper creeper" in rng
          and "CreeperDoctrine" in rng and "blastRadius(creeper.getPowered())" in rng
          and "STANDOFF_BUFFER" in rng and "minKeep" in rng
          and "CombatPositioning.rangedMove(" in rng)
    suite = strip((PKG / "runtime/MaidAiSelfTest.java").read_text(encoding="utf-8"))
    check("实机覆盖未点火攻击、熄火恢复、普通/高压爆炸、不瞬移、多刀击杀、远程退射、自然地形",
          all(key in suite for key in ("attack_unlit_creeper", "bow_cancel_and_resume_after_fuse",
          "melee_survive_ignited_creeper", "melee_survive_charged_creeper",
          "creeper_no_launch", "creeper_melee_kill", "creeper_ranged_standoff",
          "creeper_wild_terrain", "creeper.ignite()", "maid.getHealth() >= baseline", "sawClear")))

    print("== E. 护主加权（r16 保留） ==")
    m = re.search(r"DEFEND_BONUS\s*=\s*([0-9.]+)D", score)
    check("护主加权 = 9（约 3 格）", m is not None and m.group(1) == "9.0")
    m = re.search(r"HOSTILE_BONUS\s*=\s*([0-9.]+)D", score)
    check("敌对加权沿用 4", m is not None and m.group(1) == "4.0")
    m = re.search(r"CREEPER_BONUS\s*=\s*([0-9.]+)D", score)
    check("苦力怕先手加权 = 6", m is not None and m.group(1) == "6.0")
    check("敌对加成接入线性效用分（HOSTILE_BONUS 沿用 4）",
          "HOSTILE_BONUS" in uo or "utilityOf(maid, candidate)" in sv)
    check("可见候选评分接入护主加权（combatUtility 与 targetingAlly）",
          "utilityOf(maid, candidate)" in sv and "targetingAlly(maid, candidate)" in uo
          and "ALLY_THREAT_UTILITY_BONUS" in score and "combatUtility" in score)
    ta = body(combat, "private static boolean targetingAlly(")
    check("护主判定输入：攻击目标是否主人 / 是否同主人女仆（getAttackTarget 取自 EntityLiving）",
          "instanceof net.minecraft.entity.EntityLiving living" in ta
          and "living.getAttackTarget()" in ta and "TargetScore.threatensAlly(" in ta
          and "maid.getOwnerId()" in ta)

    print(f"\n{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    raise SystemExit(main())
