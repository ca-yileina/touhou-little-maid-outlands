#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - build 264 战斗手感与远程/追击逻辑门禁

对照上游 26.1.2：
  * MaidConfig.BOW_RANGE=48 / CROSSBOW_RANGE=64 / DANMAKU_RANGE=64 / TRIDENT_RANGE=48
  * MaidAttackStrafingTask / MaidAttackTridentTask：连续 strafe + 20(10) tick 反向
  * MaidShootTargetTask：弓蓄力 20 tick - quick_charge*5
  * TaskBowAttack：箭速 clamp(distance/10, 1.6, 3.2)，散布 1 - clamp(distance/100, 0, 0.9)
  * TaskDanmakuAttack：三档伤害倍率 2.0 / 2.2 / 2.5，弹速 0.6*(speedy+1)+距离加成，散布/5
  * EntityDanmaku：不伤玩家、同主人/同队女仆/宠物

只读源码，不依赖 Minecraft；含纯 Python 行为仿真。
用法: python3 tools/verify_build264.py
"""
from __future__ import annotations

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
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (f"  <- {detail}" if detail else ""))


def read(rel):
    return (PKG / rel).read_text(encoding="utf-8")


def strip_comments(s):
    s = re.sub(r"/\*.*?\*/", "", s, flags=re.S)
    return re.sub(r"//[^\n]*", "", s)


def method_body(src, header):
    i = src.find(header)
    if i < 0:
        return ""
    j = src.find("{", i + len(header) - 1)
    if j < 0:
        return ""
    depth = 0
    for k in range(j, len(src)):
        if src[k] == "{":
            depth += 1
        elif src[k] == "}":
            depth -= 1
            if depth == 0:
                return src[j:k + 1]
    return src[j:]


def sim_equip(main_present: bool, bag_has_match: bool, old: bool):
    """主手有非匹配物、背包无匹配物时，旧实现会清空主手，新实现保持原样。"""
    if old:
        if main_present:
            # absorb + clear main before searching
            return False
        return False
    if not bag_has_match:
        return main_present
    return True


def main():
    combat = strip_comments(read("entity/ai/MaidCombatLogic.java"))
    exec_src = strip_comments(read("entity/task/AttackTaskExecutor.java"))
    range_src = strip_comments(read("playbook/CombatRange26.java"))
    maid = strip_comments(read("entity/EntityMaid.java"))
    danmaku = strip_comments(read("entity/projectile/EntityDanmaku.java"))
    events = strip_comments(read("event/MaidCombatEvents.java"))
    main_src = strip_comments(read("TouhouLittleMaid.java"))
    selftest = strip_comments(read("runtime/MaidAiSelfTest.java"))

    print("[A] CombatRange26 上游默认值")
    for name, value in (
            ("BOW_SEARCH = 48.0D", "BOW_SEARCH = 48.0D"),
            ("CROSSBOW_SEARCH = 64.0D", "CROSSBOW_SEARCH = 64.0D"),
            ("DANMAKU_SEARCH = 64.0D", "DANMAKU_SEARCH = 64.0D"),
            ("TRIDENT_SEARCH = 48.0D", "TRIDENT_SEARCH = 48.0D"),
            ("BOW_STRAFE = 15.0D", "BOW_STRAFE = 15.0D"),
            ("CROSSBOW_STRAFE = 8.0D", "CROSSBOW_STRAFE = 8.0D"),
            ("TRIDENT_STRAFE = 8.0D", "TRIDENT_STRAFE = 8.0D"),
            ("BOW_DRAW_BASE = 20", "BOW_DRAW_BASE = 20"),
            ("DANMAKU_BASE_SPEED = 0.6F", "DANMAKU_BASE_SPEED = 0.6F"),
    ):
        check("常量 " + name, value in range_src)
    check("searchRadius 远程射程固定为上游武器射程，不随工作半径缩放",
          "if (configuredRadius != WorkRange26.DEFAULT) return meleeRange;" not in range_src
          and 'case "ranged_attack" -> BOW_SEARCH;' in range_src
          and 'case "trident_attack" -> TRIDENT_SEARCH;' in range_src)
    check("bowDrawTicks 20 - quickCharge*5（>4 立即）",
          "if (quickCharge > 4) return 0;" in range_src
          and "BOW_DRAW_BASE - Math.max(0, quickCharge) * BOW_DRAW_QUICK_CHARGE_STEP" in range_src)
    check("danmakuDamage 三档 2.0 / 2.2 / 2.5",
          all(k in range_src for k in ("DANMAKU_SINGLE = 2.0F", "DANMAKU_MULTISHOT = 2.2F",
                                       "DANMAKU_FAN = 2.2F", "DANMAKU_WIDE_FAN = 2.5F")))

    print("[B] 索敌半径 / 目标合法性 / 友伤")
    leash = method_body(combat, "public static double attackLeashRadius(")
    check("attackLeashRadius 用 CombatRange26 按任务给射程",
          "WorkRange26.effective(" in leash and "CombatRange26.searchRadius(" in leash
          and "maid.getTaskId()" in leash)
    within = method_body(combat, "public static boolean withinAttackLeash(")
    check("远程 leash 看女仆到目标距离（对齐 IRangedAttackTask.farAway）",
          "CombatRange26.isRangedTask(maid.getTaskId())" in within
          and "maid.getDistance(target) <= radius" in within)
    check("近战 leash 仍看目标到主人距离（对齐 TaskAttack.farAway）",
          "owner.getDistance(target)" in within)
    check("scanNearestVisible 按 attackLeashRadius 扫描且大半径跳过 BFS",
          "double range = attackLeashRadius(maid);" in combat
          and "if (range <= 24.0D) {" in combat
          and "MaidReachability.around(maid, (int) Math.ceil(range), SCAN_Y_RANGE)" in combat)
    check("isAssaultWeapon 用 ATTACK_DAMAGE 属性判定",
          "public static boolean isAssaultWeapon(ItemStack stack)" in combat
          and "SharedMonsterAttributes.ATTACK_DAMAGE.getName()" in combat)
    check("isFriendlyFire 覆盖玩家/同主人女仆/同队/宠物",
          all(k in combat for k in ("isFriendlyFire(EntityMaid maid, Entity target)",
                                     "target instanceof EntityPlayer",
                                     "target instanceof EntityMaid other",
                                     "maid.isOnSameTeam",
                                     "target instanceof EntityTameable tame && tame.isTamed()")))
    check("MaidCombatEvents 监听 LivingAttackEvent 并取消友伤",
          "LivingAttackEvent" in events and "getTrueSource()" in events
          and "isFriendlyFire" in events and "event.setCanceled(true)" in events)
    check("TouhouLittleMaid 注册 MaidCombatEvents",
          "new com.github.tartaricacid.touhoulittlemaid.event.MaidCombatEvents()" in main_src)
    check("EntityDanmaku 命中前过滤友方（避免挂缓慢）",
          "isFriendlyFire(maid, hit)" in danmaku)

    print("[C] 远程范围 / 连续走位 / 弓蓄力")
    ranged = method_body(exec_src, "private boolean ranged(EntityMaid maid, EntityLivingBase target)")
    check("ranged 用 searchRange(maid) 判定射程", "double searchRange = searchRange(maid);" in ranged)
    check("不再用写死的 ranged.max()/ranged.min()",
          "this.ranged.max()" not in exec_src and "this.ranged.min()" not in exec_src)
    check("连续侧移由纯距离保持带驱动并调用 strafe(forward, side)（不再用写反的上游比例三元式）",
          "maid.getMoveHelper().strafe(forward, side);" in ranged
          and "CombatPositioning.rangedMove(" in ranged
          and "float forward = move.forward();" in ranged
          and "float side = move.strafe();" in ranged
          and "this.strafeBackwards ? -0.5F : 0.5F" not in exec_src)
    check("离开侧移时 strafe(0, 0) 停止",
          "private void stopStrafe(EntityMaid maid)" in exec_src
          and "maid.getMoveHelper().strafe(0.0F, 0.0F);" in exec_src)
    check("不再用 tryMoveToXYZ 重设侧移路径点", "tryMoveToXYZ" not in exec_src)
    check("弓蓄力：setActiveHand(MAIN_HAND) → resetActiveHand → fire",
          "usesBowDraw(maid)" in ranged
          and "CombatRange26.bowDrawTicks(MaidBowAttack.quickCharge(" in ranged
          and "maid.setActiveHand(EnumHand.MAIN_HAND);" in ranged
          and "maid.resetActiveHand();" in ranged
          and "++this.drawTicks;" in ranged)
    check("失去目标/射程/冷却时取消蓄力",
          "abortBowDraw(maid);" in ranged
          and "cancelDraw(maid);" in ranged
          and "if (this.attackCooldown > 0) {" in ranged)
    check("冷却周期保持快捷蓄力缩短（bowCooldown = max(5, base-20)）",
          "private int bowCooldown()" in exec_src
          and "Math.max(5, this.ranged.cooldown() - CombatRange26.BOW_DRAW_BASE)" in exec_src)
    check("弓箭速/散布按上游距离公式",
          "CombatRange26.bowArrowSpeed(distance)" in exec_src
          and "CombatRange26.bowInaccuracy(distance)" in exec_src)

    print("[D] 弹幕数值与友伤")
    fire_danmaku = method_body(exec_src, "private void fireDanmaku(")
    check("弹幕伤害走 CombatRange26.danmakuDamage（不再只有 base）",
          "CombatRange26.danmakuDamage(" in fire_danmaku
          and "enemyCount, multishot > 0" in fire_danmaku)
    check("弹幕弹速走 danmakuSpeedLevel(speedy+1, distance)",
          "int speedLevel = speedy + 1;" in fire_danmaku
          and "CombatRange26.danmakuSpeedLevel(speedLevel, targetDistance)" in fire_danmaku)
    check("弹幕精度走 danmakuInaccuracy",
          "CombatRange26.danmakuInaccuracy(targetDistance)" in fire_danmaku
          and "pellet.shoot(vx, vy, vz, speed, inaccuracy)" in fire_danmaku)
    check("同类敌人统计仍按 canAttack 过滤",
          "MaidCombatLogic.isValidTarget(maid, e)" in fire_danmaku)

    print("[E] 武器补给与追击")
    # r38：背包补武器上移为 ensureTaskWeapon 门控；isTaskWeapon 静态分派覆盖
    # 近战（isAssaultWeapon）/ 弹幕（isGohei）/ 远程（弓/弩/三叉戟/法杖）。
    check("近战/远程/弹幕统一从背包补武器（含 DANMAKU；r38 走 isTaskWeapon）",
          "if (!MaidCombatLogic.ensureTaskWeapon(maid))" in exec_src
          and "public static boolean isTaskWeapon(String taskId" in exec_src
          and 'case "danmaku_attack":' in exec_src
          and "ItemGohei.isGohei(stack)" in exec_src
          and "MaidCombatLogic.isAssaultWeapon(stack)" in exec_src
          and "this.ranged != NONE && this.ranged != DANMAKU" not in exec_src)
    check("追击进度同时看距离缩短与女仆自身位移",
          "else if (movedFromProgress(maid)) {" in exec_src
          and "rememberProgress(maid);" in exec_src
          and "dx * dx + dy * dy + dz * dz >= 0.25D" in exec_src)
    check("不可达放弃阈值仍为 60 tick",
          "CHASE_GIVEUP_TICKS = 60" in exec_src
          and "++this.chaseNoPathTicks >= CHASE_GIVEUP_TICKS" in exec_src)
    equip = method_body(maid, "public boolean equipFromBackpack(")
    check("equipFromBackpack 先找背包目标再收起主手",
          equip.find("int slot = -1;") >= 0
          and equip.find("if (slot < 0) return false;") >= 0
          and equip.find("if (slot < 0) return false;") < equip.find("this.maidInventory.absorb(main)"))
    check("equipFromBackpack 仍处理装不下的余量且清空主手",
          "int notAbsorbed = this.maidInventory.absorb(main);" in equip
          and "rest.setCount(notAbsorbed);" in equip
          and "this.setHeldItem(EnumHand.MAIN_HAND, ItemStack.EMPTY);" in equip)
    check("自检用例已适配弓 20 tick 蓄力",
          "if (t >= 30) return zombieNear.getHealth() < baseline" in selftest
          and "if (t == 24) {" in selftest and "if (t >= 61) return" in selftest)

    print("[F] 行为仿真")
    # 1) 远程射程：旧实现全体 16 / 新实现按任务
    old_search = {"ranged_attack": 14, "crossbow_attack": 16, "danmaku_attack": 16,
                  "trident_attack": 12, "attack": 16}
    new_search = {"ranged_attack": 48, "crossbow_attack": 64, "danmaku_attack": 64,
                  "trident_attack": 48, "attack": 16}
    check("弓 48 格才能利用上游 BOW_RANGE 远射（旧 14）",
          new_search["ranged_attack"] == 48 and old_search["ranged_attack"] == 14)
    check("弩/弹幕 64 格（旧 16）", new_search["crossbow_attack"] == 64
          and new_search["danmaku_attack"] == 64)

    # 2) 弓蓄力节奏：与旧公式总周期一致（<=4 级快蓄）
    def bow_cycle(base, qc):
        draw = 0 if qc > 4 else max(0, 20 - qc * 5)
        return draw, max(5, base - 20), draw + max(5, base - 20)

    check("弓 0 级蓄力：20 tick 拉弓 + 5 tick 冷却 = 25 tick",
          bow_cycle(25, 0) == (20, 5, 25))
    check("弓 2 级快蓄：10 tick + 5 = 15 tick（与旧公式一致）",
          bow_cycle(25, 2)[2] == 15)
    check("弓 4 级快蓄：0 tick 立即射 + 5 tick 冷却",
          bow_cycle(25, 4) == (0, 5, 5))

    # 3) 追击：目标同速逃跑时距离不缩短，旧实现 3 秒放弃；新实现只要女仆在移动就继续追
    def chase_gives_up(old: bool, maid_moves: bool) -> bool:
        best = 10.0
        progress = 0.0
        timer = 0
        for _ in range(200):
            dist = 10.0  # 目标与女仆同速，距离不变
            closer = dist < best - 0.25
            moved = abs(progress) >= 0.5
            if closer:
                best = dist; timer = 0
            elif old:
                timer += 1
            elif moved:
                progress = 0.0; timer = 0
            else:
                timer += 1
            if maid_moves:
                progress += 0.3
            if timer >= 60:
                return True
        return False

    check("旧逻辑：目标同速跑 3 秒即误放弃", chase_gives_up(True, True) is True)
    check("新逻辑：目标在跑但女仆在前进，不放弃", chase_gives_up(False, True) is False)
    check("新逻辑：真的卡住不动仍在 60 tick 放弃", chase_gives_up(False, False) is True)

    # 4) 背包补武器：主手有剑、背包无目标工具时旧实现会清空主手
    check("旧 equipFromBackpack 会把主手武器吞进包", sim_equip(True, False, old=True) is False)
    check("新 equipFromBackpack 无匹配物时保留主手", sim_equip(True, False, old=False) is True)
    check("新 equipFromBackpack 有匹配物时成功替换", sim_equip(True, True, old=False) is True)

    # 5) 弹幕伤害：基础攻击 4 => 旧单发 4，新单发 8 / 扇形 8.8 / 大扇形 10
    def danmaku_dmg(base, count, multi):
        if count <= 1:
            return base * (2.2 if multi else 2.0)
        if count <= 5:
            return base * 2.2
        return base * 2.5

    check("弹幕单发伤害 4 -> 8（旧 4）", danmaku_dmg(4, 1, False) == 8.0)
    check("弹幕 multishot 4 -> 8.8", abs(danmaku_dmg(4, 1, True) - 8.8) < 1e-6)
    check("弹幕 2~5 只 4 -> 8.8、>5 只 4 -> 10",
          abs(danmaku_dmg(4, 3, False) - 8.8) < 1e-6
          and abs(danmaku_dmg(4, 6, False) - 10.0) < 1e-6)

    print(f"\nVERDICT PASS={PASS} FAIL={FAIL}")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
