"""检查工作目标的选择、追踪、重置是否使用同一份接近记忆。"""
from pathlib import Path

entity = Path(__file__).resolve().parents[1] / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity"
tasks = entity / "task"
for name in ("Farm", "BoardGames", "Torch", "Snow", "Honey", "Fishing", "FeedAnimal", "Milk", "Shear"):
    src = (tasks / (name + "TaskExecutor.java")).read_text()
    assert "private final ApproachMemory<" in src, name
    assert "approach.blocked(" in src, name
    assert "approach.clear();" in src.split("public void reset()", 1)[1].split("}", 1)[0], name
    assert "approach.resetProgress();" in src, name
    if name == "Fishing":
        assert "approach.observe(standTarget" in src and "MaidMovement.moveTo(maid," in src
    elif name in ("FeedAnimal", "Milk", "Shear"):
        assert "WorkNavigation.follow(maid," in src and "getUniqueID(), maid.ticksExisted" in src, name
    else:
        assert "WorkNavigation.walk(maid," in src, name
    print("PASS", name)
nav = (tasks / "WorkNavigation.java").read_text()
assert nav.count("memory.reject(") == 2 and nav.count("memory.observe(") == 2
perception = (entity / "ai/MaidPerception.java").read_text()
assert "pickupProgress.blocked(entity.getUniqueID(), now)" in perception
assert "pickupProgress.observe(target.getUniqueID()" in perception
print("PASS 工作导航与拾取记忆")
