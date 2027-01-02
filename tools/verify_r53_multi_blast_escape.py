#!/usr/bin/env python3
"""检查撤离路线、终点与使用的威胁快照。"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
TEST = ROOT / "src/test/java/com/github/tartaricacid/touhoulittlemaid/ai/CreeperDoctrineTest.java"

def check(name: str, ok: bool) -> None:
    print(f"  {'PASS' if ok else 'FAIL'}  {name}")
    if not ok:
        raise SystemExit(1)


def main() -> None:
    doctrine = (JAVA / "ai/CreeperDoctrine.java").read_text(encoding="utf-8")
    movement = (JAVA / "entity/ai/MaidMovement.java").read_text(encoding="utf-8")
    tests = TEST.read_text(encoding="utf-8")
    start = movement.index("public static void dodgeAwayFrom(")
    end = movement.index("\n    /**", start + 1)
    dodge = movement[start:end]

    print("[r53/r55] 多点燃苦力怕撤离整条路径安全约束")
    check("每条候选路按全路径包围范围加高压半径收集威胁",
          "blastSnapshot(maid, pathX, pathY, pathZ)" in movement
          and "routeBounds.grow(radius)" in movement and "CreeperDoctrine.blastRadius(true)" in movement)
    check("纯策略清点所有仍点燃目标，使用各自普通/高压半径", 
          "clearOfAllBlasts" in doctrine and "blastRadius(powered[i])" in doctrine)
    check("实体层为每个威胁快照收集坐标、点燃状态和高压状态", 
          "getEntitiesWithinAABB(EntityCreeper.class" in movement
          and all(key in movement for key in ("x[i] = creeper.posX", "y[i] = creeper.posY",
              "z[i] = creeper.posZ", "armed[i] = MaidCreeperDefense.armed(creeper)",
              "powered[i] = creeper.getPowered()")))
    check("逃生路线以三维线段距离检查所有剩余路径段和爆炸球", 
          "segmentDistanceSq(fromX, fromY, fromZ, toX, toY, toZ" in doctrine
          and "getPathPointFromIndex(i)" in movement and "getCurrentPathIndex()" in movement)
    check("复用路径、径向 A* 路与随机候选均走路线安全判定", 
          "alreadyWalkingAway(maid, threat, DODGE_SPEED)" in dodge
          and "escapePathSafe(maid, existingPath)" in dodge
          and dodge.count("escapePathSafe(maid, path)") == 2)
    check("直走使用专用范围快照，先清旧导航，最后才尝试径向退路",
          ".grow(fallback, 0.0D, fallback)" in dodge and "fallbackBlasts.routeSafe" in dodge
          and dodge.index("getNavigator().clearPath()") < dodge.index("walkDirectlyTowards(")
          and "walkDirectlyTowards(maid, maid.posX + away.x" in dodge)
    check("策略单测覆盖中途穿圈、起点圈内、重入与错长快照", 
          all(name in tests for name in ("escapeRouteRejectsAnUnsafeIntermediateSegment",
              "escapeRouteLeavesStartingBlastAndRejectsReentry", "快照数组不匹配时失败关闭",
              "escapeRouteChecksThreeDimensionalNormalAndPoweredBlasts")))
    check("终点必须在所有爆炸圈外，且允许原地首节点",
          "clearOfAllBlasts(pathX[end], pathY[end], pathZ[end]" in doctrine
          and "escapeRouteRejectsPartialPathsAndAcceptsStationaryStartNode" in tests)
    print("RESULT: 8 PASS / 0 FAIL")


if __name__ == "__main__":
    main()
