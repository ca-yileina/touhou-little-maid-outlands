#!/usr/bin/env python3
"""build194 契约：玩家可配置攻击目标类型功能 + 遗留完善项。"""
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1] / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
PASS = 0
FAIL = 0

def read(rel):
    return (ROOT / rel).read_text(encoding="utf-8")

def check(name, cond):
    global PASS, FAIL
    if cond: PASS += 1; print(f"  PASS  {name}")
    else: FAIL += 1; print(f"  FAIL  {name}")

print("== A1 MonsterType26 三档枚举 ==")
mt = read("playbook/MonsterType26.java")
check("A1a 三档 FRIENDLY/NEUTRAL/HOSTILE",
      all(x in mt for x in ("FRIENDLY", "NEUTRAL", "HOSTILE")))
check("A1b 提供 parse 兼容命令/GUI 输入", "public static MonsterType26 parse(" in mt)

print("== A2 EntityMaid attackGroups 字段与 NBT 持久化 ==")
maid = read("entity/EntityMaid.java")
check("A2a attackGroups 映射字段", "attackGroups" in maid and "MonsterType26" in maid)
check("A2b 访问器 attackTypeOf/setAttackType/attackGroups",
      all(x in maid for x in ("attackTypeOf(", "setAttackType(", "attackGroups()")))
check("A2c 写入 NBT 子标签", "compound.setTag(NBT_ATTACK_GROUPS, groups)" in maid)
check("A2d 读取 NBT 子标签", "compound.hasKey(NBT_ATTACK_GROUPS, 10)" in maid)

print("== A3 isValidTarget 查表判定 ==")
combat = read("entity/ai/MaidCombatLogic.java")
check("A3a 取实体 id 并查表", "EntityList.getEntityString(target)" in combat
      and "maid.attackTypeOf(entityId)" in combat)
check("A3b FRIENDLY 强制不打", "MonsterType26.FRIENDLY) {\n            return false;" in combat)
check("A3c HOSTILE 强制打", "MonsterType26.HOSTILE) {\n            return true;" in combat)
check("A3d 查表在硬性排除之后（玩家/主人不受配置影响）—— 顺序断言",
      combat.find("target instanceof EntityPlayer") < combat.find("attackTypeOf(entityId)"))

print("== A4 命令配置入口 ==")
cmd = read("command/CommandMaidAttack.java")
check("A4a 命令类存在且 owns/handle", "public static boolean owns(" in cmd and "public static void handle(" in cmd)
check("A4b 支持 list/set/clear/entity",
      all(x in cmd for x in ('"list" ->', '"set" ->', '"clear" ->', '"entity" ->')))
check("A4c 挂到主命令分发", "CommandMaidAttack.owns" in read("command/CommandMaidSkin.java"))
check("A4d 用法文本含 attack", "attack" in read("command/CommandMaidSkin.java"))

print("== A5 恐慌提前收尾 ==")
goals = read("entity/ai/MaidGoals.java")
check("A5a 威胁消失后按统一引擎恐慌保持窗退出", "enginePanicking(maid)" in goals and "lastDecision().panicking()" in goals)
check("A5b EntityMaid 提供只降不升方法",
      "void triggerPanicStopTo(" in maid and "this.panicTicks > maxTicks" in maid)

print("== A6 addon 饰品扩展点 ==")
bauble = read("item/bauble/BaubleManager.java")
check("A6a bind 改 public", "public static void bind(" in bauble)

print(f"\n结果: {PASS} PASS / {FAIL} FAIL")
sys.exit(1 if FAIL else 0)
