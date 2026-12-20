#!/usr/bin/env python3
"""
成就埋点契约（build162）：验证触发基础设施完整 + 已埋点成就有真实调用点 +
未埋点清单符合预期（版本差异/无对应玩法）。纯源码契约，不启动游戏。
"""
import re
import glob
import sys

import os as _os
ROOT = _os.path.join(_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__))),
                     "src/main/java/com/github/tartaricacid/touhoulittlemaid")
passed = 0
failed = 0


def check(name, cond, detail=""):
    global passed, failed
    if cond:
        passed += 1
    else:
        failed += 1
        print(f"  FAIL: {name}" + (f" — {detail}" if detail else ""))


def main():
    # 1. 基础设施
    trigger = open(ROOT + "/advancements/MaidEventTrigger.java", encoding="utf-8").read()
    facade = open(ROOT + "/advancements/MaidAchievements.java", encoding="utf-8").read()
    main_cls = open(ROOT + "/TouhouLittleMaid.java", encoding="utf-8").read()

    check("MaidEventTrigger 实现 ICriterionTrigger", "implements ICriterionTrigger" in trigger)
    check("trigger id = maid_event", '"maid_event"' in trigger)
    check("trigger 有 grantCriterion 授权核心", "grantCriterion" in trigger)
    check("trigger 检查 isRemote（客户端不触发）", "isRemote" in trigger)
    check("MaidEventTrigger.register() 调用 CriteriaTriggers.register",
          "CriteriaTriggers.register" in trigger)
    check("主类 preInit 注册 trigger", "MaidEventTrigger.register()" in main_cls)
    check("主类注册 MaidAchievementEvents", "MaidAchievementEvents()" in main_cls)
    check("triggerForOwner 用 getServer + getPlayerByUUID",
          "getPlayerByUUID" in facade and "getServer()" in facade)

    # 2. 收集所有业务代码里的 MaidAchievements.<CONST> 触发调用
    all_java = "".join(
        open(f, encoding="utf-8").read()
        for f in glob.glob(ROOT + "/**/*.java", recursive=True)
        if not f.endswith("MaidAchievements.java")
    )
    triggered = set(re.findall(r"MaidAchievements\.([A-Z][A-Z0-9_]+)", all_java))

    # 期望已埋点的成就常量；数量随真实玩法扩展，不写死以免新功能接入后误报。
    expected = {
        "BUILD_ALTAR", "CRAFT_GOHEI", "CRAFT_CHAIR", "PICKUP_POWER_POINT",
        "CHANGE_MAID_MODEL", "SWITCH_TASK", "SWITCH_SCHEDULE", "MAID_BACKPACK",
        "MAID_FARM", "MAID_FEED_ANIMAL", "MAID_FEED_PLAYER", "MAID_KILL_MOB",
        "MAID_FISHING", "PICKUP_MAID", "TAKE_MAID_XP", "USE_PROTECT_BAUBLE",
        "USE_NIMBLE_FABRIC", "USE_ITEM_MAGNET_BAUBLE", "USE_UNDEAD_BAUBLE",
        "USE_WIRELESS_IO", "PHOTO_MAID", "CHISEL_STATUE", "SHRINE_REBORN_MAID",
        "USE_SERVANT_BELL", "USE_TRUMPET", "USE_RED_FOX_SCROLL", "USE_WHITE_FOX_SCROLL",
        "FAVORABILITY_INCREASED", "FAVORABILITY_INCREASED_MAX", "MAID_PICNIC_EAT",
        "MAID_SIT_JOY", "MAID_SLEEP", "ANY_EQUIPMENT", "EAT_ENCHANTED_GOLDEN_APPLE",
        "CLEAR_MAID_EFFECTS", "MAID_100_HEALTHY", "KILL_100", "KILL_SLIME_300", "KILL_WITHER",
        "KILL_DRAGON", "KILL_MAID_FAIRY", "LIGHTNING_BOLT",
        # build211：棋盘三棋种接通对局后，胜负判定会真的触发这三个成就
        "WIN_GOMOKU", "WIN_CCHESS", "WIN_WCHESS",
        # build212：真实钓鱼战利品与坐垫款式选择已接入成就
        "MAID_FISHING_ENCHANTED_BOOK", "CHANGE_CHAIR_MODEL",
    }
    # build215：玻璃瓶取经验玩法已从 backport.5 融合，TAKE_MAID_XP 现在有真实调用点。
    for const in expected:
        check(f"埋点存在: {const}", const in triggered, "未找到调用点")

    # 3. 未埋点清单符合预期（诚实标注：版本差异 / 无对应玩法）
    known_untriggered = {
        "ALL_NETHERITE_EQUIPMENT",   # 1.12.2 无下界合金材质
        "CHANGE_MAID_SOUND",         # 本项目无换女仆音色功能
        "PICKUP_GARAGE_KIT",         # garage_kit 是占位方块，玩家拿不到
        "TAMED_MAID_FROM_STRUCTURE",    # 无掠夺者前哨站女仆
        "REBORN_MAID",               # 祭坛复活由 BUILD_ALTAR 覆盖
    }
    for const in known_untriggered:
        check(f"未埋点符合预期: {const}", const not in triggered,
              "意外出现调用点，请复核")

    # 4. 击杀计数阈值
    evt = open(ROOT + "/event/MaidAchievementEvents.java", encoding="utf-8").read()
    check("击杀计数用持久化 NBT", "PERSISTED_NBT_TAG" in evt)
    check("kill_100 阈值 = 100", "KILL_100 = 100" in evt)
    check("kill_slime_300 阈值 = 300", "KILL_SLIME_300 = 300" in evt)
    check("Boss 判定 wither/dragon", "EntityWither" in evt and "EntityDragon" in evt)

    print(f"\n结果: PASS={passed} FAIL={failed}")
    print(f"VERDICT: {'PASS' if failed == 0 else 'FAIL'}")
    sys.exit(0 if failed == 0 else 1)


if __name__ == "__main__":
    main()
