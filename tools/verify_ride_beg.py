"""骑乘乞食只允许更新姿态和视线，不能恢复地面导航。"""
from pathlib import Path

entity = Path(__file__).resolve().parents[1] / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity"
brain = (entity / "MaidBrainAi.java").read_text()
goals = (entity / "ai/MaidGoals.java").read_text()
ride = goals.split("public static void tickRiding(", 1)[1].split("\n        }", 1)[0]
for token in ("isSpectator()", "isEntityAlive()", "owner.world == maid.world",
              "< BEG_RANGE * BEG_RANGE", "getHeldItemMainhand()", "isTemptation",
              "withinHome", "canEntityBeSeen", "setBegging(beg)", "setLookPositionWithEntity"):
    assert token in ride, token
for token in ("getNavigator", "MaidMovement", "dismount", "startRiding"):
    assert token not in ride, token
assert brain.count("scheduler.suspend();\n            releaseAirPath();\n            endBlastEvade();\n            stuck.reset();\n            tickPassenger();") == 2
assert "endPassenger();\n        maid.tickMeleeCooldown();" in brain
assert "MaidGoals.BegGoal.tickRiding(maid);" in brain
assert "stopRideFishing();\n        clearRideBegging();" in brain
assert "if (rideBegging) maid.setBegging(false);" in brain
print("PASS 骑乘乞食过滤、导航隔离与下车清理")
