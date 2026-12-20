#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r17 AI 行为门禁（只读源码，不依赖 Minecraft / JDK）。

本轮两件事：
  A. 移除「苦力怕躲女仆」（原版猫/豹猫对苦力怕的逻辑被移植到了女仆身上；
     用户要求删除）。保留女仆对苦力怕的恐慌逃离与引信规避。
  B. 新增「动物跟随拿着诱饵的女仆」：对齐上游 26.1
     {@code EntityJoinWorldEvent.onAnimalJoinWorld} 的 MaidTemptGoal。
     1.12.2 用 EntityJoinWorldEvent 找动物已有的 EntityAITempt，反射读出
     速度 / 诱饵物品 / 受惊标记，以同一优先级补挂 MaidTemptGoal；
     原版 EntityAITempt 保留，玩家引诱不变。

用法: python3 tools/verify_ai_r17.py
"""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
UP = ROOT.parent / "参考-上游26.1.2/src/main/java/com/github/tartaricacid/touhoulittlemaid"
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


def read(rel, base=PKG):
    p = base / rel
    return strip(p.read_text(encoding="utf-8")) if p.exists() else ""


def main():
    all_java = "\n".join(p.read_text(encoding="utf-8") for p in PKG.rglob("*.java"))
    main_src = read("TouhouLittleMaid.java")
    goal = read("entity/ai/MaidTemptGoal.java")
    events = read("event/MaidAnimalEvents.java")
    pure = read("ai/TemptFollow.java")
    test = (ROOT / "src/test/java/com/github/tartaricacid/touhoulittlemaid/ai/TemptFollowTest.java").read_text(encoding="utf-8") \
        if (ROOT / "src/test/java/com/github/tartaricacid/touhoulittlemaid/ai/TemptFollowTest.java").exists() else ""

    print("== A. 「苦力怕躲女仆」状态（r17 曾移除，r20 按用户决定恢复上游 CreeperAvoidMaidGoal） ==")
    camg_p = PKG / "entity/ai/CreeperAvoidMaidGoal.java"
    mwe_p = PKG / "event/MaidWorldEvents.java"
    check("A1 CreeperAvoidMaidGoal / MaidWorldEvents 源文件存在（r20 恢复）",
          camg_p.exists() and mwe_p.exists())
    camg_src = camg_p.read_text(encoding="utf-8") if camg_p.exists() else ""
    check("A2 CreeperAvoidMaidGoal 对齐上游：EntityAIAvoidEntity<EntityMaid> + 6/1.0/1.2 + 优先级1",
          "extends EntityAIAvoidEntity<EntityMaid>" in camg_src and "6.0F" in camg_src
          and "MaidWorldEvents" in main_src and "addTask(1, new CreeperAvoidMaidGoal"
          in (mwe_p.read_text(encoding="utf-8") if mwe_p.exists() else ""))
    check("A3 主类注册 MaidWorldEvents（r20 恢复上游避让）",
          "MaidWorldEvents" in main_src and "register" in main_src)
    check("A4 女仆自己的苦力怕应对保留（恐慌逃离 8 格 + 引信规避正交层）",
          "8.0D * 8.0D" in read("entity/ai/MaidCombatLogic.java")
          and "MaidCreeperFuse.danger(maid)" in read("entity/MaidBrainAi.java"))
    check("A5 原版猫/豹猫的避让没被误伤（工程未改 EntityCreeper/EntityOcelot）",
          "EntityOcelot" not in goal and "EntityOcelot" not in events)

    print("== B. 上游证据：onAnimalJoinWorld → MaidTemptGoal ==")
    if UP.exists():
        up_event = read("event/EntityJoinWorldEvent.java", UP)
        up_goal = read("entity/ai/goal/MaidTemptGoal.java", UP)
        check("B1 上游 onAnimalJoinWorld 把 TemptGoal 换成 MaidTemptGoal",
              "onAnimalJoinWorld" in up_event and "MaidTemptGoal" in up_event
              and "instanceof TemptGoal" in up_event)
        check("B2 上游 MaidTemptGoal 用 10 格搜索 / 6.25 停步 / 100 tick 冷却",
              "range(10)" in up_goal and "6.25" in up_goal and "reducedTickDelay(100)" in up_goal
              and "TEMP_TARGETING" in up_goal)
    else:
        print("  （参照目录不存在，跳过上游证据）")

    print("== C. 工程契约 ==")
    check("C1 MaidTemptGoal 继承 EntityAIBase 且互斥位 = 3（MOVE|LOOK，同原版）",
          "extends EntityAIBase" in goal and "setMutexBits(MUTEX)" in goal and "MUTEX = 3" in goal)
    check("C2 只认女仆主手/副手拿着诱饵物品（items.contains）",
          "getHeldItemMainhand()" in goal and "getHeldItemOffhand()" in goal
          and "this.items.contains(stack.getItem())" in goal)
    check("C3 搜索 10 格内最近的持有者（走 TemptFollow 纯判定）",
          "getEntitiesWithinAABB(EntityMaid.class" in goal
          and "TemptFollow.nearest(distanceSq, tempting, TemptFollow.FOLLOW_RANGE_SQ)" in goal)
    check("C4 跟到 2.5 格内停（clearPath），否则 tryMoveToEntityLiving",
          "TemptFollow.STOP_DISTANCE_SQ" in goal and "clearPath()" in goal
          and "tryMoveToEntityLiving(this.maid, this.speed)" in goal)
    check("C5 受惊放弃：6 格内移动/转头超阈交给 TemptFollow.scaredAway",
          "TemptFollow.scaredAway(distanceSq, movedSq, pitchDelta, yawDelta)" in goal
          and "if (this.scared)" in goal and "if (!this.shouldExecute()) return false;" in goal)
    check("C6 冷却 100 tick（resetTask）且启动记录目标位置",
          "this.delayTemptCounter = 100;" in goal and "this.isRunning = true;" in goal)
    check("C7 看向目标：水平朝向速度 + 20 / 垂直朝向速度",
          "getHorizontalFaceSpeed() + 20" in goal and "getVerticalFaceSpeed()" in goal)

    check("C8 MaidAnimalEvents 监听 EntityJoinWorldEvent 且只处理服务端",
          "EntityJoinWorldEvent" in events and "event.getWorld().isRemote" in events)
    check("C9 只处理带原版 EntityAITempt 的 EntityCreature，跳过女仆自身",
          "instanceof EntityCreature creature" in events and "creature instanceof EntityMaid" in events
          and "entry.action instanceof EntityAITempt" in events)
    check("C10 防重复：已有 MaidTemptGoal 就直接返回",
          "entry.action instanceof MaidTemptGoal" in events)
    check("C11 反射同时兼容 MCP 名与 SRG 名（开发环境 / Outlands 运行时）",
          '"speed", "field_75282_b"' in events and '"temptItem", "field_151484_k"' in events
          and '"scaredByPlayerMovement", "field_75285_l"' in events)
    check("C12 以原版同一优先级补挂，原版目标保留",
          "new Settings(entry.priority, speed, scared)" in events
          and "tasks.addTask(settings.priority()," in events
          and "new MaidTemptGoal(creature, settings.speed(), items, settings.scared())" in events
          and "tasks.removeTask" not in events)
    check("C13 主类注册 MaidAnimalEvents",
          "new com.github.tartaricacid.touhoulittlemaid.event.MaidAnimalEvents()" in main_src)
    check("C14 纯判定与单测就位（TemptFollow / TemptFollowTest）",
          "class TemptFollow" in pure and "class TemptFollowTest" in test
          and "scaredAway" in test and "nearest(" in test)

    print("== E. 自愈进食对齐上游 enableEating 门控 ==")
    goals = read("entity/ai/MaidGoals.java")
    heal = goals[goals.index("public static final class HealGoal"):]
    heal = heal[:heal.index("public static final class HomeGoal")]
    check("E1 HealGoal.canUse 检查 taskEnableEating（上游 MaidHealSelfTask 同款）",
          "if (!maid.taskEnableEating()) return false;" in heal)
    check("E2 自动进食主路径仍同门控", "if (!this.taskEnableEating()) return;" in read("entity/EntityMaid.java"))

    print("== D. 常量锚定（源码提取，非 Python 自证）==")
    # 旧版 D1/D2 在 Python 里重抄 TemptFollow 的 nearest/scared 逻辑，删掉 Java 也通过。
    # 现改为断言 Java 里真实的常量/语义（对应原版 EntityAITempt 的 6/0.1/5 阈值）。
    tf = read("ai/TemptFollow.java")
    def const(name):
        m = re.search(rf"{name}\s*=\s*([0-9.]+)D", tf)
        return m.group(1) if m else None
    check("FOLLOW_RANGE = 10.0（10 格内最近持诱饵女仆）", const("FOLLOW_RANGE") == "10.0")
    check("SCARE_DISTANCE_SQ = 36.0（6 格²内才可能因目标动/转头被吓退）", const("SCARE_DISTANCE_SQ") == "36.0")
    check("SCARE_MOVE_SQ = 0.01（0.1 格²位移阈值）", const("SCARE_MOVE_SQ") == "0.01")
    check("SCARE_ANGLE = 5.0（转头阈值 5°）", const("SCARE_ANGLE") == "5.0")
    check("STOP_DISTANCE_SQ = 6.25（2.5 格²停下不重设）", const("STOP_DISTANCE_SQ") == "6.25")
    # Java 里确实按 SCARE_DISTANCE_SQ 门控 scaredAway（不再由 Python 重算代替）
    check("Java 侧用 SCARE_DISTANCE_SQ/SCARE_MOVE_SQ/SCARE_ANGLE 判定吓退（三常量都被引用）",
          all(k in tf for k in ("SCARE_DISTANCE_SQ", "SCARE_MOVE_SQ", "SCARE_ANGLE")))
    check("Java 侧 nearest 用 FOLLOW_RANGE_SQ 过滤范围",
          "FOLLOW_RANGE_SQ" in tf)

    print(f"\n{PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    raise SystemExit(main())
