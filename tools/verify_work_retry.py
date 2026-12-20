"""工作重试、目标复核与骑乘钓鱼契约。"""
from pathlib import Path
entity = Path(__file__).resolve().parents[1] / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity"
def task(name):
    return (entity / "task" / (name + "TaskExecutor.java")).read_text()
for name, field in [("Farm","scanCooldown"), ("Snow","scanCooldown"), ("Torch","scanCooldown"),
                    ("BoardGames","scanCooldown"), ("Fishing","scanCooldown"), ("Shear","cooldown"), ("Honey","nextScan")]:
    src = task(name)
    assert f"maid.ticksExisted < this.{field}" in src, name
    assert f"this.{field} = (long) maid.ticksExisted +" in src, name
for name in ("Farm", "Snow", "Torch"):
    assert task(name).count("MaidMovement.isWorkSearchTargetAllowed") >= 2, name
ride = task("Fishing").split("public boolean tickRiding", 1)[1].split("private void reel", 1)[0]
for marker in ("withinHome", "isBlockLoaded", "isAirBlock", "rayTraceBlocks", "hook.keepCasting()", "reel(maid, world)", "isSameCast"):
    assert marker in ride, marker
for marker in ("getNavigator", "moveTo(", "dismount"):
    assert marker not in ride, marker
brain = (entity / "MaidBrainAi.java").read_text()
assert "activity == MaidActivity.RIDE_WORK && task instanceof FishingTaskExecutor" in brain
assert "perception.refreshRiding(maid)" in brain
print("PASS 工作冷却、目标复核、骑乘钓鱼与导航隔离")
