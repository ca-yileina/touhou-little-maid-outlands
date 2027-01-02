#!/usr/bin/env python3
"""检查缺氧接管、有界水路搜索与退场契约。"""
from pathlib import Path

JAVA = Path(__file__).resolve().parents[1] / "src/main/java/com/github/tartaricacid/touhoulittlemaid"


def main() -> int:
    air = (JAVA / "entity/ai/MaidBreathAir.java").read_text(encoding="utf-8")
    brain = (JAVA / "entity/MaidBrainAi.java").read_text(encoding="utf-8")
    water_nav = (JAVA / "entity/ai/MaidWaterNav.java").read_text(encoding="utf-8")
    policy = (JAVA / "playbook/UnderwaterNavPolicy.java").read_text(encoding="utf-8")
    breath_policy = (JAVA / "entity/ai/MaidBreathPolicy.java").read_text(encoding="utf-8")
    movement = (JAVA / "entity/ai/MaidMovement.java").read_text(encoding="utf-8")
    nav = (JAVA / "entity/ai/navigation/MaidPathNavigate.java").read_text(encoding="utf-8")
    suite = (JAVA / "runtime/MaidAiSelfTest.java").read_text(encoding="utf-8")
    breath = brain.split("private void breathTick(", 1)[1].split("private void releaseAirPath()", 1)[0]
    potion = brain.split("private void startPotionDrinking(", 1)[1].split("private void clearBreathMovement(", 1)[0]
    checks = {
        "空气格必须已加载且位于世界内": "world.isBlockLoaded(pos)" in air and "world.getHeight()" in air,
        "空气格排除流体和碰撞": "material.isLiquid()" in air and "Block.NULL_AABB" in air,
        "从真实脚格六向扩散": "BlockPos start = new BlockPos(maid.posX, maid.getEntityBoundingBox().minY" in air
            and "current.offset(direction)" in air,
        "限搜索半径、去重且最多入队 2048 格": all(token in air for token in (
            "AIR_SEARCH_RANGE = 16", "NODE_BUDGET = 2048", "parent.containsKey(next)",
            "if (parent.size() >= NODE_BUDGET) break;")),
        "检查整身碰撞箱且只在可抬头呼吸时止步": "from.union(bodyAt(body, next))" in air
            and "canBreatheAt(world, body, current, maid.getEyeHeight())" in air,
        "逐节点跟随前校验水路仍可通行": "MaidBreathAir.canSwimTo(maid, next)" in breath,
        "正上方畅通时优先上浮": breath.index("MaidBreathAir.canSurface(maid)") < breath.index("MaidBreathAir.findRoute("),
        "节点超时与失败出口退避": all(token in breath for token in (
            "WAYPOINT_TIMEOUT", "failedBreathTarget = breathRoute.getLast()", "breathScanCooldown == 0",
            "MaidBreathAir.RESCAN_INTERVAL")) and "!current.equals(avoid)" in air,
        "水肺和护符继续豁免": all(token in brain for token in (
            "maid.getAir() < 100", "!hasWaterBreathing(maid)", "DROWN_PROTECT_BAUBLE", '"water_breathing"')),
        "独占移动，不使用地面 A*": all(token in breath for token in (
            "getNavigator().clearPath()", "BreathSearchPolicy.swimHorizontalSpeed", "MaidMovement.stopDirectMove"))
            and "tryMoveToXYZ" not in breath,
        "无路线保留上浮，侧向路线允许潜水": "Math.max(maid.motionY, 0.12D)" in breath
            and "BreathSearchPolicy.swimVerticalSpeed" in breath,
        "退场重置换气状态": "clearBreathMovement();" in brain.split("private void releaseAirPath()", 1)[1]
            and "breathWaypoint = 0" in breath and "breathRoute = List.of()" in breath,
        "真机覆盖竖井和有顶盖的侧向出口": "breath_exclusive_and_resume" in suite and "breath_covered_pool_side_exit" in suite,
        "换气滞回退出阈值 140 且水肺/离水即退出": all(token in policy for token in (
            "BREATH_RELEASE_AIR = 140", "shouldReleaseBreath")) and "shouldReleaseBreath(maid.getAir()" in brain,
        "缺氧途中禁止跟随传送回主人": "isSeekingAir()" in movement
            and "public boolean isSeekingAir() { return seekingAir; }" in brain,
        "水下三维寻路起点为真实脚格且六向相邻": "maid.getEntityBoundingBox().minY" in water_nav
            and "start.up()" in water_nav and "UnderwaterNavPolicy.neighborOffsets()" in water_nav
            and "WalkNodeProcessor" in water_nav and "WATER_NAV_BUDGET" in water_nav,
        "水下路线驱动时抑制地面浮水与直走兜底": "tickWaterFollow(maid)" in (JAVA / "entity/ai/MaidWater.java").read_text(encoding="utf-8")
            and "isWaterFollowMode()" in (JAVA / "entity/ai/MaidGoals.java").read_text(encoding="utf-8")
            and "tryMoveToWaterTarget" in nav,
        "水肺药水仅识别普通饮用型且排除喷溅/滞留": "stack.getItem() != Items.POTIONITEM" in breath_policy
            and '"water_breathing"' in breath_policy,
        "药水状态机交换安全且超时/离水可回退": all(token in brain for token in (
            "startPotionDrinking(maid)", "tickPotionDrinking(maid)", "abortPotionDrinking(maid)",
            "restoreSavedMainHand(maid, inventory)", "POTION_DRINK_TIMEOUT", "maid.setActiveHand(EnumHand.MAIN_HAND)",
            "if (maid.isHandActive()) maid.resetActiveHand();")) and "setInventorySlotContents(slot, main)" in brain
            and "splitStack" not in potion,
        "水中航行接管时不触发 MaidWater 顶盖下强上浮": "breathRoute.isEmpty() && !breathDrinking" in brain,
        "真机覆盖 r57 六题深水与换气场景": all(name in suite for name in (
            "underwater_start_stays_at_feet", "underwater_follow_vertical_shaft",
            "breath_no_teleport_when_owner_far", "breath_drink_water_breathing_potion",
            "underwater_melee_pursuit_swims_to_target", "breath_exempt_water_breathing_buff")),
    }
    for name, passed in checks.items():
        print(f"  {'PASS' if passed else 'FAIL'}  {name}")
    passed = sum(checks.values())
    failed = len(checks) - passed
    print(f"VERDICT: {passed} PASS / {failed} FAIL")
    return int(failed != 0)


if __name__ == "__main__":
    raise SystemExit(main())
