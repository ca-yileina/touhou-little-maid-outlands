"""检查候选筛选、执行时预约和中断释放的实际接入位置。"""
from pathlib import Path
entity = Path(__file__).resolve().parents[1] / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity"
def source(path):
    return (entity / (path + ".java")).read_text()
for task in ("Farm", "Torch", "Snow", "Fishing", "BoardGames", "Milk", "Shear", "FeedAnimal", "Honey"):
    text = source("task/" + task + "TaskExecutor")
    assert "MaidTargets.available(maid," in text and "MaidTargets.take(maid," in text, task
for file in ("JoySeating", "MaidSleeping"):
    text = source(file)
    assert text.count("MaidTargets.available(maid,") >= 2 and "MaidTargets.take(maid," in text, file
assert source("task/MaidItemPickup").count("MaidTargets.available(maid,") >= 5
assert "MaidTargets.take(maid, target)" in source("ai/MaidGoals")
assert "if (goal.requiresMovement()) MaidTargets.release(maid);" in source("ai/MaidGoalScheduler")
assert "if (!busy && !holdingTarget) MaidTargets.release(maid);" in source("ai/MaidGoals")
for name in ("onRemovedFromWorld()", "onDeath(DamageSource cause)", "resetTaskExecutors()"):
    assert "MaidTargets.release(this);" in source("EntityMaid").split("public void " + name, 1)[1].split("}", 1)[0]
print("PASS 工作、床位、娱乐、拾取与生命周期清理")
