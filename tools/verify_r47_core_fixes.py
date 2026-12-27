#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r47 核心修复专项门禁：女仆 AI/战斗 P0 + BEDROCK 动画引擎 P0 + P1 性能/渲染细节。

只读源码与资源，不依赖 Minecraft。用法: python3 tools/verify_r47_core_fixes.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
TEST = ROOT / "src/test/java/com/github/tartaricacid/touhoulittlemaid"
PASS = FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def read(root, *parts):
    return (root.joinpath(*parts)).read_text(encoding="utf-8")


def main():
    logic = read(PKG, "entity/ai/MaidCombatLogic.java")
    creeper = read(PKG, "entity/ai/MaidCreeperDefense.java")
    brain = read(PKG, "entity/MaidBrainAi.java")
    feed = read(PKG, "entity/task/FeedOwnerTaskExecutor.java")
    danmaku = read(PKG, "entity/projectile/EntityDanmaku.java")
    mem = read(PKG, "ai/CombatMemory.java")
    anim = read(PKG, "client/BedrockAnimation.java")
    state = read(PKG, "client/bedrock/BedrockAnimState.java")
    clip = read(PKG, "client/bedrock/BedrockClip.java")
    molang = read(PKG, "client/bedrock/MolangEval.java")

    print("[A] 女仆 AI/战斗 P0")
    check("坐姿 WORK 不再因 proactiveAllowed 一刀切早退",
          "if (CombatPolicy.proactiveAllowed(activity)) return false;" not in logic
          and "if (!CombatPolicy.canHoldCombatMode(activity) || maid.getLeashed()) return false;" in logic)
    check("普通重扫保护当前护主目标（ownerThreat 门槛）",
          "boolean ownerThreat = isOwnerThreatTarget(maid, target);" in logic
          and "(!ownerThreat || isOwnerThreatTarget(maid, best))" in logic)
    check("CombatMemory.defend 6 参重载并入 ownerAssist",
          "public static <T> T defend(T current, T selfThreat, int selfAge, T ownerThreat, int ownerAge," in mem
          and "ownerAssist" in mem
          and "r47OwnerAssistJoinsDefendChannelAndBeatsSelfThreat" in read(TEST, "ai/CombatMemoryTest.java"))
    check("isOwnerThreatTarget / targetingAlly 纳入 ownerAssist",
          "owner.getLastAttackedEntity()" in logic[logic.find("private static boolean isOwnerThreatTarget"):][:1200]
          and "public static <T> T defend(" in mem)
    check("passengerCanEngage 近战复用 meleeInStrikeRange",
          "|| meleeInStrikeRange(maid, target));" in logic)
    check("多苦力怕 allBlastThreatsFinishable 接入 Brain",
          "public static boolean allBlastThreatsFinishable(EntityMaid maid)" in creeper
          and "MaidCreeperDefense.allBlastThreatsFinishable(maid)" in brain)
    check("FeedOwnerTaskExecutor abort 释放目标与寻路",
          "private boolean abort(EntityMaid maid)" in feed
          and "MaidTargets.release(maid)" in feed
          and feed.count("abort(maid)") >= 8)
    check("EntityDanmaku 撞投掷者 setDead",
          "if (hit == this.getThrower()) {" in danmaku
          and "this.setDead();" in danmaku[danmaku.find("if (hit == this.getThrower())"):][:200])
    check("热路径走 canSeeCached（scanVisible/nearestThreat/eligibleEvent/passengerCanEngage）",
          "if (!canSeeCached(maid, candidate)) continue;" in logic
          and "canSeeCached(maid, creeper)" in logic
          and "(!visible || canSeeCached(maid, target))" in logic
          and "canSeeCached(maid, target)" in logic[logic.find("private static boolean passengerCanEngage"):][:400])

    print("[B] BEDROCK 动画引擎 P0")
    check("BedrockAnimState 支持脚本路径 → canonical 状态",
          "public static String canonicalizeScript(String script)" in state
          and "public static List<String> statesFromScripts(List<String> scripts)" in state
          and "canonicalizeStateOrScript(raw)" in state)
    check("applyClips 用脚本状态 pick + controller 开启时不叠加字母序 fallback",
          "BedrockAnimState.pick(scripts, clip.names())" in anim
          and "if (controllerEnabled()) return;" in anim)
    check("片段时钟按动画切换重置（ClipClock / clipTimeTicks）",
          "private static final class ClipClock" in anim
          and "float clipTimeTicks(EntityMaid maid, String animation, float ageTicks," in anim
          and "clipTimeTicks(maid, name, ageTicks, looping)" in anim)
    check("控制器变量传给普通片段层",
          "Map<String, Double> controllerVars = applyControllers(c, clip, scripts, c.age, maid);" in anim
          and "if (controllerVars != null) vars.putAll(controllerVars);" in anim)
    check("BedrockClip 支持 Molang 字符串关键帧",
          "isNumericString" in clip and "putExpr(bt, channel, t, kv.getAsString());" in clip
          and "sampleExpr(bt.exprRot, v, 0f)" in clip
          and "sample(String clipName, float timeSeconds, Map<String, Double> vars, float exprTime)" in clip)
    check("MolangEval 扩展 math 函数与 math.e，未知函数返回 0",
          "case \"math.mod\"" in molang and "case \"math.ln\"" in molang
          and "case \"math.trunc\"" in molang and "case \"math.lerprotate\"" in molang
          and "if (\"math.e\".equals(name)) return Math.E;" in molang
          and "r47：未知函数不再把第一个参数透传成荒唐数值" in molang)
    check("头部角度符号与 GECKO 对齐（负值）",
          'm.put("query.head_x_rotation", -headYawDeg);' in molang
          and 'm.put("query.head_y_rotation", -headPitchDeg);' in molang
          and 'm.put("ysm.head_yaw", -headYawDeg);' in molang
          and 'm.put("ysm.head_pitch", -headPitchDeg);' in molang)
    check("r47 JUnit 覆盖脚本 pick / 字符串关键帧 / 扩展 math",
          "r47ScriptPathsResolveToStatesSoPickIsNotDead" in read(TEST, "client/bedrock/BedrockAnimStateTest.java")
          and "r47MolangStringKeyframesAreEvaluatedPerFrame" in read(TEST, "client/bedrock/BedrockClipFormatTest.java")
          and "r47ExtendedMathFunctionsMatchUpstreamSemantics" in read(TEST, "client/bedrock/MolangEvalTest.java"))

    print("[C] P1 性能与渲染细节")
    executor = read(PKG, "entity/task/AttackTaskExecutor.java")
    goals = read(PKG, "entity/ai/MaidGoals.java")
    check("弹幕加 linearLead 提前量 + 64m 计数节流",
          "CombatPositioning.linearLead(target.posX - target.prevPosX" in executor
          and "DANMAKU_COUNT_INTERVAL" in executor
          and "lastDanmakuEnemyCount" in executor)
    check("SnowballGoal canUse 6 tick 纯读节流（静态弱表，不写 canUse 字段）",
          "CAN_USE_CACHE" in goals and "if (stamp != null && now - stamp[0] < 6L && now >= stamp[0])" in goals
          and "rememberCanUse(maid" in goals)
    for name in ("RenderMaidBed.java", "RenderBedrockFurniture.java", "RenderJoyDecor.java"):
        src = read(PKG, "client", name)
        check(f"{name} 恢复 separate blend 的 alpha 因子",
              "wasBlendSrcAlpha" in src and "wasBlendDstAlpha" in src
              and "tryBlendFuncSeparate(" in src
              and "blendFunc(wasBlendSrc, wasBlendDst)" not in src)
    native = read(PKG, "client/NativeEquipmentLayer.java")
    check("NativeEquipmentLayer 接入 SlashBlade 渲染",
          "SlashBladeModelRenderer.accepts(stack)" in native
          and "SlashBladeModelRenderer.render(maid, stack, mainHand" in native
          and "BLADE_WAIST_BONES" in native)
    check("BedrockAnimation 模糊骨骼解析确定性排序",
          "java.util.Collections.sort(candidates);" in anim)
    check("BedrockFurnitureModel 缓存可失效并挂资源重载监听",
          "public static void clearCache()" in read(PKG, "client/BedrockFurnitureModel.java")
          and "BedrockFurnitureModel.clearCache()" in read(PKG, "client/ClientProxy.java"))

    print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
