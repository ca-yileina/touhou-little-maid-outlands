#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build169 生物 AI bug 批量修复门禁

以官方上游 26.1.2 为事实源，固化 11 个确定性 AI bug 的修复：
  G1  equipFromBackpack 物品复制（丢剩余量而非整叠）
  G2  breathTick 溺水路径丢失后重发（状态机死锁）
  G3  speedy 附魔冷却不被 ranged() 覆盖
  G4  fleeFrom 空威胁时朝背离朝向跑（方向反转）
  G5  canEnterDoors 恒 true（关门配置不误伤已开的门）
  G6  妖精隔墙顶墙：无视线时停目标/不纯水平推进
  G7  FeedOwner 喂食冷却
  G8  HOME_MEAL 失败路径写退避
  G9  苦力怕膨胀期不计入追击放弃计时
  G10 canReach 不提前拒绝 pos.up() 在界内的情况
  G11 反击/护主/协同目标补视线+家园门控

只读源码文本，不依赖 Minecraft。用法: python3 tools/verify_ai_bugfix_batch.py
"""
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
        print(f"  PASS  {name}")
    else:
        FAIL += 1
        print(f"  FAIL  {name}" + (f"  [{detail}]" if detail else ""))


def read(rel):
    p = PKG / rel
    return p.read_text(encoding="utf-8") if p.exists() else ""


def strip_comments(s):
    s = re.sub(r"/\*.*?\*/", "", s, flags=re.S)
    return re.sub(r"//[^\n]*", "", s)


def method_body(src, header):
    i = src.find(header)
    if i < 0:
        return ""
    j = src.find("{", i)
    if j < 0:
        return ""
    d = 0
    for k in range(j, len(src)):
        if src[k] == "{":
            d += 1
        elif src[k] == "}":
            d -= 1
            if d == 0:
                return src[j:k + 1]
    return src[j:]


def main():
    entity_maid = strip_comments(read("entity/EntityMaid.java"))
    brain = strip_comments(read("entity/MaidBrainAi.java"))
    atk = strip_comments(read("entity/task/AttackTaskExecutor.java"))
    movement = strip_comments(read("entity/ai/MaidMovement.java"))
    pathnav = strip_comments(read("entity/ai/navigation/MaidPathNavigate.java"))
    fairy = strip_comments(read("entity/ai/FairyAttackGoal.java"))
    feed = strip_comments(read("entity/task/FeedOwnerTaskExecutor.java"))
    goals = strip_comments(read("entity/ai/MaidGoals.java"))
    combat = strip_comments(read("entity/ai/MaidCombatLogic.java"))
    reach = strip_comments(read("entity/ai/navigation/MaidReachability.java"))

    print("G1. equipFromBackpack 物品复制")
    eq = method_body(entity_maid, "equipFromBackpack(")
    check("absorb 返回值被接收（不再丢整叠）",
          bool(re.search(r"(int\s+\w+\s*=\s*.*absorb\(main\)|absorb\(main\)\s*>\s*0)", eq))
          and "entityDropItem(main" not in eq
          and bool(re.search(r"setCount\([^)]*(notAbsorbed|remaining|rest)", eq)),
          "仍在 entityDropItem(main) 丢整叠")
    check("absorb 后清空主手（否则无匹配工具时物品复制）",
          len(re.findall(r"setHeldItem\(EnumHand\.MAIN_HAND,\s*ItemStack\.EMPTY\)", eq)) >= 1,
          "absorb 不修改入参，主手未清空仍会复制")

    print("G2. breathTick 溺水路径丢失重发")
    breath = method_body(brain, "breathTick(")
    check("breathTarget 非null 分支有 noPath 重发 tryMoveToXYZ",
          "noPath" in breath and "tryMoveToXYZ" in breath
          and breath.find("noPath") > breath.find("breathTarget != null"),
          "锁定目标后路径丢失未重发")

    print("G3. speedy 附魔冷却不被覆盖")
    rng = method_body(atk, "private boolean ranged(")
    fire = method_body(atk, "private void fire(")
    # build170：弹幕逻辑从 fire() 抽到 fireDanmaku()，speedy 现同时进弹速与冷却。
    # 合并两个方法体判断，避免门禁绑定旧的方法边界。
    fire_all = fire + method_body(atk, "private void fireDanmaku(")
    check("fire/f fireDanmaku 里设 speedy 缩短冷却",
          "speedy" in fire_all and "attackCooldown" in fire_all)
    check("ranged() 不无条件覆盖 fire 设的冷却",
          not re.search(r"fire\(maid,\s*target\);\s*this\.attackCooldown\s*=\s*this\.ranged\.cooldown\(\)", rng),
          "fire() 返回后仍被 ranged.cooldown() 覆盖")

    print("G4. fleeFrom 空威胁方向")
    flee = method_body(movement, "fleeFrom(")
    # 正确：cx = pos + sin(yaw)*6, cz = pos - cos(yaw)*6 （背离 forward）
    check("else 分支朝 -forward（dx=+sin, dz=-cos）",
          bool(re.search(r"dx\s*=\s*Math\.sin\([^)]*yaw", flee))
          and bool(re.search(r"dz\s*=\s*-Math\.cos\([^)]*yaw", flee)),
          "仍在朝 forward 冲")

    print("G5. canEnterDoors 恒 true")
    apply = method_body(entity_maid, "applyOpenDoor(")
    setenter = method_body(pathnav, "setEnterDoors(")
    check("applyOpenDoor 不再用配置下发 setEnterDoors(false)",
          "setEnterDoors(open)" not in apply,
          "仍 setEnterDoors(open)")
    check("applyOpenDoor 显式 setEnterDoors(true) 恒开",
          "setEnterDoors(true)" in apply,
          "canEnterDoors 仍随配置关闭，已开的门会变 BLOCKED")

    print("G6. 妖精隔墙顶墙")
    should = method_body(fairy, "shouldExecute(")
    cont = method_body(fairy, "shouldContinueExecuting(")
    check("shouldExecute 不再用裸距离||绕过视线",
          not re.search(r"canSee\([^)]*\)\s*\|\|\s*distance\s*<=", should),
          "仍 canSee||distance<= 使隔墙近距启动")
    check("shouldContinueExecuting 有连续无视线放弃目标兜底",
          "canSee" in cont and "setAttackTarget(null)" in cont
          and ("noSightTicks" in cont or "GIVEUP" in cont),
          "无视线时仍永久顶墙追击")

    print("G7. FeedOwner 喂食冷却")
    feedtick = method_body(feed, "tick(")
    check("FeedOwner 有冷却字段",
          "cooldown" in feed.lower() or "nextFeed" in feed or "lastFeed" in feed,
          "无任何冷却字段")
    check("tick 内检查并写入冷却",
          "cooldown" in feedtick.lower() or "nextFeed" in feedtick or "lastFeed" in feedtick)

    print("G8. HOME_MEAL 失败路径退避")
    # 从 HomeMealGoal 类起点截到文件末尾，检查 MISS_COOLDOWN 退避写入 >= 2 处（start 失败 + stop）
    hm_start = goals.find("final class HomeMealGoal")
    hm = goals[hm_start:] if hm_start >= 0 else ""
    check("MISS_COOLDOWN 退避常量存在", "MISS_COOLDOWN" in hm)
    check("start 失败与 stop 都写退避（>=2 处）",
          len(re.findall(r"cooldownUntil\s*=\s*[^;]*ticksExisted\s*\+\s*MISS_COOLDOWN", hm)) >= 2,
          "失败路径不写退避，每 tick 反复横跳")
    check("tick 内餐点失效分支统一走 missAndClear 退避",
          "missAndClear" in hm and hm.count("missAndClear(maid)") >= 3,
          "tick 里 target=null 直接 return 仍每 tick 重扫")

    print("G9. 攻击任务无苦力怕专属分支（对齐上游由苦力怕避让 + 女仆恐慌处理）")
    giveup = atk[atk.find("chaseNoPathTicks"):atk.find("return canShoot")]
    check("攻击执行器不再写苦力怕专属退避/计时例外",
          "creeperFusing" not in atk and "isCreeperFusing" not in atk
          and "approaching" in giveup and "needsRepath" in atk,
          "仍残留旧苦力怕专属分支")

    print("G10. canReach 边界漏判")
    canreach = method_body(reach, "canReach(BlockPos")
    check("不在 inBounds 失败时立即 return（先判 keyUp）",
          not bool(re.search(r"if\s*\(!inBounds\([^{;]*\)\)\s*return false;", canreach)),
          "仍在 inBounds 失败时提前 return false")

    print("G11. 反击目标补家园门控（保留隔墙记仇语义）")
    findtgt = method_body(combat, "findAttackTarget(")
    priority = method_body(combat, "private static EntityLivingBase priorityTarget(")
    leash = method_body(combat, "public static boolean withinAttackLeash(")
    check("反击、护主和协同在选择和持续锁定时都检查家园边界",
          "priorityTarget(maid, false)" in findtgt and "priorityTarget(maid, true)" in combat
          and all("withinAttackLeash(maid, " + name + ")" in priority
                  for name in ("attacker", "ownerAttacker", "ownerTarget"))
          and "MaidPerception.withinHome(maid, target.getPosition())" in leash,
          "反击/护主目标只做 isValidTarget+距离，会追出家园 24 格")

    print()
    print(f"{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
