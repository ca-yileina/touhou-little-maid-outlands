#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r16 女仆战斗自保回归门禁（只读源码，不依赖 Minecraft / JDK）。

固化本轮两项玩家可见的行为改动（纯逻辑的数值契约由 JUnit
``BlastSenseTest`` / ``TargetScoreTest`` 覆盖，这里只固化「接线」）：

  A. 引爆规避（正交层）：苦力怕引信点燃且女仆在杀伤圈内 → 挂起调度器、
     放下举盾/拉弓、背离冲量 + 全速撤离；引信结束自动恢复。
     背景：上游只做了「苦力怕躲女仆」，攻击任务无专属退避；1.12.2 苦力怕
     按它与玩家的距离点引信，女仆贴脸挥剑会被一起炸死（实机日志两次
     「女仆被爬行者炸死了」）。
     r24 起攻击任务仍免疫普通恐慌，但不再忽略已点燃的引信。
     未点火的苦力怕可正常攻击，灭火后允许重新交战。
  B. 护主加权：正在攻击主人 / 同主人女仆的怪在索敌评分里 -9（约 3 格），
     既有的敌对加权 -4 保持不变。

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
    """取 header 起到同缩进右花括号之间的方法体（已去注释）。"""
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
    sense = strip((PKG / "ai/BlastSense.java").read_text(encoding="utf-8"))
    fuse = strip((PKG / "entity/ai/MaidCreeperFuse.java").read_text(encoding="utf-8"))
    brain = strip((PKG / "entity/MaidBrainAi.java").read_text(encoding="utf-8"))
    move = strip((PKG / "entity/ai/MaidMovement.java").read_text(encoding="utf-8"))
    combat = strip((PKG / "entity/ai/MaidCombatLogic.java").read_text(encoding="utf-8"))
    score = strip((PKG / "ai/TargetScore.java").read_text(encoding="utf-8"))

    print("== A. 引爆规避 ==")

    # ---------- 纯判定常量 ----------
    m = re.search(r"BLAST_RADIUS\s*=\s*([0-9.]+)D", sense)
    check("普通苦力怕爆炸半径 = 6（1.12.2 威力 3 × 2）", m is not None and m.group(1) == "6.0")
    m = re.search(r"POWERED_BLAST_RADIUS\s*=\s*([0-9.]+)D", sense)
    check("高压苦力怕爆炸半径 = 12（威力翻倍）", m is not None and m.group(1) == "12.0")
    m = re.search(r"MARGIN\s*=\s*([0-9.]+)D", sense)
    check("杀伤圈余量 = 1 格", m is not None and m.group(1) == "1.0")
    md = body(sense, "static boolean mustDodge(")
    check("mustDodge 必须同时满足「引信点燃」且「圈内」（严格 <）",
          "swelling &&" in md and "distanceSq < dangerRadius(powered) * dangerRadius(powered)" in md)
    ic = body(sense, "static boolean isClear(")
    check("isClear 与 mustDodge 互补（圈外 = 严格 >=）",
          "distanceSq >= dangerRadius(powered) * dangerRadius(powered)" in ic)
    mu = body(sense, "static int mostUrgent(")
    check("mostUrgent 只在需要躲的候选里挑最近的一只",
          "mustDodge(" in mu and "distanceSq[i] < distanceSq[best]" in mu and "best = -1" in mu)

    # ---------- 实体层 ----------
    d = body(fuse, "public static EntityCreeper danger(")
    check("danger 跳过客户端 / 拴绳 / 卧床 / 与玩家同乘载具",
          "maid.world.isRemote" in d and "maid.getLeashed()" in d and "maid.isInBed()" in d
          and "shouldLeaveMountOrSitForDanger()" in d)
    armed = body(fuse, "static boolean armed(")
    check("普通膨胀和主动点燃都属于危险，死亡后解除",
          "armed(creeper)" in d and "getPowered()" in d and "creeper.isEntityAlive()" in armed
          and "creeper.hasIgnited() || creeper.getCreeperState() > 0" in armed)
    check("danger 不判视线（薄墙挡不住爆炸，宁可多躲一次）", "canEntityBeSeen" not in d)
    r = body(fuse, "public static boolean retreat(")
    check("retreat 出圈即停（isClear），圈内走 dodgeAwayFrom",
          "BlastSense.isClear(" in r and "MaidMovement.dodgeAwayFrom(maid, creeper, clearRadius)" in r)
    k = body(fuse, "public static void kick(")
    check("起步冲量沿「远离苦力怕」方向，重叠时退回背向朝向",
          "maid.posX - creeper.posX" in k and "DODGE_IMPULSE" in k and "rotationYaw" in k)

    # ---------- 调度接线 ----------
    up = body(brain, "public void updateTask()")
    i_breath = up.find("releaseAirPath();")
    i_fuse = up.find("MaidCreeperFuse.danger(maid)")
    i_shield = up.find("if (!dodgingBlast) maid.updateShieldBlock();")
    i_brain = up.find("maid.brain().tick(")
    i_return = up.find("if (seekingAir || dodgingBlast) return;")
    check("引爆规避层位于「缺氧求生之后、举盾之前」",
          0 < i_breath < i_fuse < i_shield)
    check("撤离期间跳过目标仲裁（与缺氧同款提前 return）",
          i_shield < i_brain < i_return and "if (seekingAir) return;" not in up)
    check("撤离期间不举盾（举盾会把移动压到 20%）：updateTask 内唯一的举盾调用带门控",
          up.count("updateShieldBlock()") == 1
          and "if (!dodgingBlast) maid.updateShieldBlock();" in up)
    check("危险解除时统一收尾", "endBlastDodge();" in up and "beginBlastDodge(danger);" in up)
    check("攻击型女仆死磕苦力怕：isCombatTask 短路引爆规避（对齐上游 IAttackTask.enablePanic=false）",
          "isCombatTask(maid)" in up[:i_fuse] and "if (seekingAir)" in up[:i_fuse]
          and i_fuse < up.find("MaidCreeperFuse.retreat(maid, danger)") < i_return)
    b = body(brain, "private void beginBlastDodge(")
    check("开始撤离：挂起调度器 + 重置卡住自救", "scheduler.suspend();" in b and "stuck.reset();" in b)
    check("开始撤离：危险时离开坐姿 / 坐垫（与 PanicGoal 同规则）",
          "shouldLeaveMountOrSitForDanger()" in b and "maid.setSitting(false)" in b
          and "maid.dismountRidingEntity()" in b)
    check("开始撤离：放下副手（举盾）并取消弓蓄力",
          "maid.resetActiveHand()" in b and "AttackTaskExecutor.cancelDraw(maid);" in b)
    check("开始撤离：给背离冲量", "MaidCreeperFuse.kick(maid, creeper);" in b)
    check("撤离开始有 AI- 命名女仆的状态日志", "state=DODGE" in b)
    e = body(brain, "private void endBlastDodge()")
    check("结束撤离：清路径 + 停直走 + 失效感知", "clearPath()" in e
          and "MaidMovement.stopDirectMove(maid)" in e and "scheduler.perception().invalidate()" in e)
    check("state() 暴露 DODGE 供自检读取", '"DODGE"' in body(brain, "public String state()"))

    # ---------- 移动 ----------
    m = re.search(r"DODGE_SPEED\s*=\s*([0-9.]+)D", move)
    p = re.search(r"PANIC_SPEED\s*=\s*([0-9.]+)D", move)
    check("撤离速度 1.3 快于恐慌逃跑 0.7（引信只有 30 tick）",
          m is not None and p is not None and float(m.group(1)) > float(p.group(1)))
    da = body(move, "public static void dodgeAwayFrom(")
    check("撤离落点必须在杀伤圈外", "dx * dx + dz * dz < clearSq" in da)
    check("撤离落点必须是安全站立点", "isSafeStand(maid.world, new BlockPos(pos))" in da)
    check("已在背离方向撤离时不重设路径", "alreadyWalkingAway(maid, threat, DODGE_SPEED)" in da)
    # r19：兜底距离不再写死 6 格，按 clearRadius 缩放（高压苦力怕 13 格圈贴身时退 6 格仍在圈内）。
    check("找不到落点时退化为背向直走（不站桩挨炸），且兜底距离按 clearRadius 缩放",
          "clearRadius - current + 0.5D" in da and "DODGE_FALLBACK_DISTANCE" in da
          and "Math.max(DODGE_FALLBACK_DISTANCE" in da)
    # 自查补漏：moveTo 在家模式下拒绝一切指向家园外的目标（守家的攻击女仆最常被炸）。
    check("撤离不受家模式围栏约束：两处落点都走 moveToEscape",
          da.count("moveToEscape(") == 2 and "moveTo(" not in da)
    mt = body(move, "public static boolean moveTo(")
    me = body(move, "public static boolean moveToEscape(")
    check("moveTo 保留家模式围栏；moveToEscape 跳过围栏后与 moveTo 共用同一段寻路 / 直走兜底",
          "isHomeModeEnable()" in mt and "return moveToUnchecked(maid, x, y, z, speed);" in mt
          and "isHomeModeEnable()" not in me and "return moveToUnchecked(maid, x, y, z, speed);" in me)
    check("撤离期间不跑家园围栏清理（enforceHomeBoundary 在提前 return 之后）",
          0 < i_return < up.find("MaidMovement.enforceHomeBoundary(maid);"))
    check("恐慌逃跑的既有实现未被改动（门禁 verify_creeper_kite 仍依赖）",
          "alreadyWalkingAwayFromPosWithSameSpeed(maid, threat)" in move
          and "moveTo(maid, pos.x, pos.y, pos.z, PANIC_SPEED)" in move)

    # ---------- 索敌 ----------
    sv = body(combat, "private static EntityLivingBase scanVisible(")
    # r17 修正：攻击女仆必须能打苦力怕 —— scanVisible 不再把点燃的苦力怕剔除
    # （旧 isUntouchable 与引爆规避叠加 = 近战女仆打不死苦力怕的死循环）。
    check("索敌不再剔除引信点燃的苦力怕（撤离在仲裁前处理）",
          "isUntouchable" not in sv)

    # 保留旧伤害估算函数的数值检查，不能再据此阻止撤离。
    check("引信总长 = 30 tick（1.12.2 EntityCreeper.fuseTime）",
          re.search(r"FUSE_TICKS\s*=\s*30;", sense) is not None)
    cf = body(sense, "static boolean canFinish(")
    check("canFinish 四条件缺一不可：够得着 / 一刀致死 / 冷却就绪 / 引信来得及",
          "distanceSq < reach * reach" in cf and "damage >= targetHealth" in cf
          and "cooldownRemaining > 0" in cf and "FUSE_TICKS - Math.max(0, fuseAge) >= FINISH_MARGIN" in cf)
    check("攻击型引信分支改为不后撤（endBlastDodge），canFinish 不再是 updateTask 主路径",
          "MaidCombatLogic.isCombatTask(maid)" in up and "endBlastDodge();" in up
          and "canFinish(maid, danger" not in up)
    hold = body(fuse, "public static boolean stillArmed(")
    check("越过伤害范围后等待熄火，不立即恢复追击",
          "MaidCreeperFuse.stillArmed(maid, blastSource)" in up and "armed(creeper)" in hold
          and "creeper.world != maid.world" in hold and "getDistanceSq" in hold)
    check("冲刺在退出和等待时都释放，原有冲刺状态保留",
          "if (!maid.isSprinting())" in up and "maid.setSprinting(true)" in up
          and "stopDodgeSprint();" in up and "stopDodgeSprint();" in e
          and "if (startedDodgeSprint) maid.setSprinting(false)" in brain)
    check("优先背向撤离，复核路径末端和起步安全性",
          "Math.atan2" in da and "getFinalPathPoint()" in da and "isSafeStand(maid.world, goal)" in da
          and "safeDirectStep" in k)
    suite = strip((PKG / "runtime/MaidAiSelfTest.java").read_text(encoding="utf-8"))
    check("实机覆盖未点火攻击、熄火恢复、普通和高压爆炸",
          all(key in suite for key in ("attack_unlit_creeper", "bow_cancel_and_resume_after_fuse",
          "melee_survive_ignited_creeper", "melee_survive_charged_creeper", "creeper.ignite()",
          "maid.getHealth() >= baseline", "sawClear", "creeper.isDead")))

    print("== B. 护主加权 ==")
    m = re.search(r"DEFEND_BONUS\s*=\s*([0-9.]+)D", score)
    check("护主加权 = 9（约 3 格）", m is not None and m.group(1) == "9.0")
    m = re.search(r"HOSTILE_BONUS\s*=\s*([0-9.]+)D", score)
    check("敌对加权沿用 4", m is not None and m.group(1) == "4.0")
    check("既有敌对加权 -4 原样保留（门禁 verify_combat_reach 仍依赖）",
          "score -= 4.0D" in sv)
    check("可见候选评分接入护主加权",
          "targetingAlly(maid, candidate)" in sv and "TargetScore.DEFEND_BONUS" in sv)
    ta = body(combat, "private static boolean targetingAlly(")
    check("护主判定输入：攻击目标是否主人 / 是否同主人女仆（getAttackTarget 取自 EntityLiving）",
          "instanceof net.minecraft.entity.EntityLiving living" in ta
          and "living.getAttackTarget()" in ta and "TargetScore.threatensAlly(" in ta
          and "maid.getOwnerId()" in ta)

    print(f"\n{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    raise SystemExit(main())
