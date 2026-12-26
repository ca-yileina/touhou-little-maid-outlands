"""检查战斗记忆、骑乘活动和发射前友军判定的实际接入。"""
from pathlib import Path
entity = Path(__file__).resolve().parents[1] / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity"
logic = (entity / "ai/MaidCombatLogic.java").read_text()
attack = (entity / "task/AttackTaskExecutor.java").read_text()
brain = (entity / "MaidBrainAi.java").read_text()
ride = brain.split("private void tickPassenger()", 1)[1].split("private void endPassenger()", 1)[0]
assert "activity == MaidActivity.RIDE_WORK && task instanceof AttackTaskExecutor" in ride
assert ride.index("refreshAttackTarget(maid)") < ride.index("attack.tick(maid)")
assert "stopRideCombat();" in brain.split("private void endPassenger()", 1)[1]
assert "maid.tickMeleeCooldown()" in ride and "maid.updateShieldBlock()" in ride
assert "passengerCanEngage(maid, candidate)" in logic
assert "target != maid.getRidingEntity()" in logic
assert "if (maid.isRiding()) return false;" in logic.split("public static boolean meleeTick(",1)[1]
ranged = attack.split("private boolean ranged(",1)[1].split("private double searchRange(",1)[0]
assert ranged.index("if (maid.isRiding()) return false;") < ranged.index("tryMoveToEntityLiving(")
assert ranged.index("if (maid.isRiding()) {") < ranged.index("else if (move.pathApproach())") < ranged.index(".strafe(forward, side)")
assert "pursuit.exhausted(" in attack and "pursuit.reset();" in attack
assert "CombatMemory.defend(" in logic
for source, timer in (("maid","getRevengeTimer"), ("owner","getRevengeTimer"), ("owner","getLastAttackedEntityTime")):
    assert logic.count(f"CombatMemory.age({source}.ticksExisted, {source}.{timer}())") >= 2
assert "box.calculateIntercept(start, end)" in logic and "isFriendlyFire(maid, other)" in logic
assert all("allyInLine(maid, target)" in part for part in ranged.split("fire(maid, target);")[:-1])
print("PASS 事件时限、追击重置、骑乘战斗、发射前友军判定")
