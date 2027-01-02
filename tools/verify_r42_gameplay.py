#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r42 AI 玩法与任务补齐专项门禁：共享可达性缓存、数据化食物、家园餐兜底、雪球库存/陪玩、骑乘威胁反应与喂主人目标锁。"""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
TEST = ROOT / "src/test/java/com/github/tartaricacid/touhoulittlemaid"

PASS = 0
FAIL = 0


def check(name, cond):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name)


def block(text, start_idx):
    b = text.find("{", start_idx)
    depth = 0
    for i in range(b, len(text)):
        if text[i] == "{":
            depth += 1
        elif text[i] == "}":
            depth -= 1
            if depth == 0:
                return text[b:i + 1]
    raise ValueError("unmatched brace")


def method(text, header):
    i = text.find(header)
    if i < 0:
        raise AssertionError(f"missing method header: {header}")
    return block(text, i)


def slice_class(text, decl):
    i = text.find(decl)
    if i < 0:
        raise AssertionError(f"missing class: {decl}")
    return block(text, i)


def main():
    reach = (JAVA / "ai/ReachabilityPolicy.java").read_text(encoding="utf-8")
    food = (JAVA / "ai/MaidFoodPolicy.java").read_text(encoding="utf-8")
    perc = (JAVA / "entity/ai/MaidPerception.java").read_text(encoding="utf-8")
    goals = (JAVA / "entity/ai/MaidGoals.java").read_text(encoding="utf-8")
    brain = (JAVA / "entity/MaidBrainAi.java").read_text(encoding="utf-8")
    feed = (JAVA / "entity/task/FeedOwnerTaskExecutor.java").read_text(encoding="utf-8")
    suite = (JAVA / "runtime/MaidAiSelfTest.java").read_text(encoding="utf-8")

    print("[A] 纯策略类与离线 JUnit")
    check("ReachabilityPolicy 与 MaidFoodPolicy 零 MC 导入",
          "import net.minecraft" not in reach and "import net.minecraft" not in food)
    check("ReachabilityPolicy 绝对时间戳 TTL / 位置格失效 / 有容量上限且无自减冷却",
          all(k in reach for k in ("POSITIVE_TTL_TICKS = 120L", "NEGATIVE_TTL_TICKS = 80L",
                                   "MAX_ENTRIES = 32", "CELL_BLOCKS = 4",
                                   "sameNeighborhood(", "entryValid(", "record(", "reject(", "clear()")))
    check("MaidFoodPolicy 数据化诱惑食物与可食用 Ore 标签且可注册扩展",
          all(k in food for k in ("minecraft:apple", "minecraft:bread", "maid_edible",
                                  "isTemptation(", "isEdibleOre(", "registerTemptation(", "registerEdibleOre(")))
    rt = (TEST / "ai/ReachabilityPolicyTest.java").read_text(encoding="utf-8")
    ft = (TEST / "ai/MaidFoodPolicyTest.java").read_text(encoding="utf-8")
    check("ReachabilityPolicyTest 与 MaidFoodPolicyTest 存在且覆盖核心方法",
          "cacheIsBounded" in rt and "registrationIsCaseInsensitiveAndIdempotent" in ft)

    print("[B] 共享可达性 / POI 缓存接线")
    check("MaidPerception 持有共享缓存并提供 reachable/rejectReachable/recordReachable/edibleBlocked",
          "private final ReachabilityPolicy.Cache reachCache" in perc
          and all(k in perc for k in ("public boolean reachable(EntityMaid maid, BlockPos pos)",
                                      "public void rejectReachable(EntityMaid maid, BlockPos pos)",
                                      "public void recordReachable(EntityMaid maid, BlockPos pos, boolean reachable)",
                                      "public boolean edibleBlocked(BlockPos pos, long tick)",
                                      "public int reachableCacheSize()")))
    check("reachable 复用 withinHome 与 MaidMovement.canReach 且近距离免探测；forgetGround 清缓存",
          "if (!withinHome(maid, pos))" in method(perc, "public boolean reachable(EntityMaid maid, BlockPos pos)")
          and "MaidMovement.canReach(maid, key)" in perc
          and "<= 2.25D" in perc
          and "reachCache.clear();" in method(perc, "public void forgetGround()"))
    check("findEdible 使用共享缓存过滤已知不可达目标",
          "reachCache.get(pos.toLong(), now, cx, cz, homeMode)" in method(perc, "private BlockPos findEdible(EntityMaid maid)"))
    check("StealEdibleGoal/WanderGoal 写共享缓存且失败回写负结论",
          "p.reachable(maid, this.target)" in goals
          and "p.rejectReachable(maid, this.target)" in goals
          and "p.recordReachable(maid, spot, ok);" in method(
              slice_class(goals, "public static final class WanderGoal"), "private void chooseSpot("))

    print("[C] 数据化食物与在家餐扩展")
    check("isTemptation 走 Item.REGISTRY 资源名 + MaidFoodPolicy（不再硬编码 3 件）",
          "ResourceLocation name = Item.REGISTRY.getNameForObject(item)" in method(perc, "public static boolean isTemptation(ItemStack stack)")
          and "MaidFoodPolicy.isTemptation(" in perc)
    check("isEdibleCake 保留 cake OreDictionary 快速通道并叠加数据化标签",
          'OreDictionary.getOres("cake")' in method(perc, "public static boolean isEdibleCake(IBlockState state)")
          and "MaidFoodPolicy.edibleOres()" in perc
          and "public static boolean isEdibleBlock(IBlockState state)" in perc)
    hm = slice_class(goals, "public static final class HomeMealGoal")
    check("HomeMealGoal 含食物储物箱优先、可食用方块兜底与 BITES/黑名单语义",
          "MaidPerception.isEdibleBlock(mealState)" in hm
          and "MaidPerception.isBiteCake(mealState)" in hm
          and "p.rejectEdible(this.target)" in hm
          and "MaidPerception.isEdibleBlock(maid.world.getBlockState(pos))" in method(hm, "private static boolean isValidMealBlock(")
          and "p.reachable(maid, pos)" in method(hm, "private static BlockPos findMealBlock("))
    check("自检基座复位偷吃/在家餐长冷却，避免跨用例串味",
          "public void resetMealCooldowns()" in (JAVA / "entity/ai/MaidGoalScheduler.java").read_text(encoding="utf-8")
          and "scheduler().resetMealCooldowns();" in suite)
    check("HomeMealGoal 仍保留隔箱射线与 80 tick 停滞超时",
          "rayTraceBlocks(" in hm and "approachStalled(maid.ticksExisted, this.lastProgressTick, 80)" in hm
          and 'maid.applyJoy("OnHomeMeal")' in hm)

    print("[D] 雪球库存/主人陪玩、骑乘与喂主人")
    snow = slice_class(goals, "public static final class SnowballGoal")
    check("SnowballGoal 背包真实雪球消耗与主人手持雪球触发陪玩",
          "findInventorySnowball(" in snow and "inv.decrStackSize(this.inventorySnowballSlot, 1)" in snow
          and "ownerHoldsSnowball(maid)" in snow and "Items.SNOWBALL" in snow)
    check("SnowballGoal 仍保留 requiresMovement=false 与原有副手/冷却契约",
          "requiresMovement() { return false; }" in snow
          and "COOLDOWN_BASE = 50" in snow and "CHANCE_STOPPING = 1.0F / 32.0F" in snow)
    check("MaidBrainAi.tickPassenger 接入 RIDE_IDLE/RIDE_REST/PANIC 骑乘威胁注视与受惊表情",
          "rideThreatReaction(maid, perception)" in method(brain, "private void tickPassenger()")
          and "activity == MaidActivity.PANIC" in method(brain, "private void tickPassenger()")
          and "MaidEmote.onHurt(maid," in method(brain, "private void rideThreatReaction(")
          and "p.threatNear()" in method(brain, "private void rideThreatReaction("))
    check("FeedOwnerTaskExecutor 对齐 r41 锁目标与内部冷却契约并释放预约",
          "public boolean hasWorkTarget()" in feed
          and "public long nextIdleWorkTick(long now)" in feed
          and "MaidTargets.take(maid, player)" in feed
          and "MaidTargets.release(maid)" in feed)

    print("[E] 硬契约与自检扩容")
    check("仍为 16 个 Goal 的 canUse",
          len(re.findall(r"boolean canUse\(EntityMaid maid, MaidPerception p\)", goals)) == 16)
    check("恰好 5 个 requiresMovement=false 目标（名单不变）",
          len(re.findall(r"requiresMovement\(\)\s*\{\s*return false;\s*\}", goals)) == 5)
    can_use_bodies = []
    pos = 0
    while True:
        i = goals.find("boolean canUse(EntityMaid maid, MaidPerception p)", pos)
        if i < 0:
            break
        can_use_bodies.append(block(goals, i))
        pos = i + 30
    dirty = [b for b in can_use_bodies if re.search(r"--|\+\+|this\.\w+\s*=(?!=)", re.sub(r"//[^\n]*", "", b))]
    check("16 个 canUse 方法体全部纯读", not dirty)
    check("MaidGoals 内 MaidMovement.moveTo 仍为 5 处",
          len(re.findall(r"MaidMovement\.moveTo\s*\(", goals)) == 5)
    move = (JAVA / "entity/ai/MaidMovement.java").read_text(encoding="utf-8")
    check("MaidMovement 内 5 处普通统一落点入口；r53 有安全/保命两类撤离直走兜底",
          len(re.findall(r"\bmoveTo(?:Escape)?\s*\(\s*maid\s*,", move)) == 5
          and "fallbackBlasts.routeSafe" in move and "escapeRouteSafe" in move
          and "walkDirectlyTowards(maid, candidateX" in move
          and "walkDirectlyTowards(maid, maid.posX + away.x" in move)
    check("无苦力怕躲女仆 / 踹飞冲量残留",
          not (JAVA / "entity/ai/CreeperAvoidMaidGoal.java").exists()
          and not (JAVA / "event/MaidWorldEvents.java").exists()
          and "SHOVE_IMPULSE" not in goals and "SHOVE_IMPULSE" not in brain)
    new_cases = ["poi_negative_cache_skips_repeat_probe", "edible_ore_tag_block_is_stolen",
                 "home_meal_falls_back_to_edible_block", "beg_extended_temptation_item",
                 "snowball_inventory_consumption", "ride_idle_threat_reaction_clean",
                 "feed_owner_target_lock_no_probe", "home_meal_prefers_storage_over_edible"]
    check("自检扩至 86 题（r44 前为 78）（caseIndex >= 78）且 8 个新用例名称齐全",
          "caseIndex > lastCase" in suite and all(n in suite for n in new_cases)
          and "case 77 -> \"home_meal_prefers_storage_over_edible\"" in suite
          and "case 77 -> {" in suite)

    print(f"\nRESULT: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    raise SystemExit(main())
