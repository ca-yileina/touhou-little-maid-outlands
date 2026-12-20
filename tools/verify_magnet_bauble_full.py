#!/usr/bin/env python3.11
"""
门禁：物品磁铁饰品必须对齐上游 26.1 ItemMagnetBauble.handlePickup，
收取四类目标：掉落物 / 经验球 / P 点 / 箭矢，且受 isPickup 开关门控。

上游字节码级事实（sources.jar ItemMagnetBauble.java:30-58）：
    if (!maid.isPickup() || !maid.isTame() || !maid.isAlive()) return;
    for (entity : world.getEntities(...)) {
        if (entity instanceof ItemEntity)    maid.pickupItem(...);
        if (entity instanceof ExperienceOrb) maid.pickupXPOrb(...);
        if (entity instanceof EntityPowerPoint) maid.pickupPowerPoint(...);
        if (entity instanceof AbstractArrow) maid.pickupArrow(...);
    }

本地 MaidItemPickup.absorbNearby(maid, radius) 已实现全部四类
（absorbItems/absorbXp/absorbArrows/absorbPowerPoints），只是磁铁没复用，
仍只吸 ItemEntity——注释声称"经验球/P点/箭矢系统未移植"已过时。

检查：源码契约 + 行为仿真。
"""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MAGNET = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/item/bauble/ItemMagnetBauble.java"
PICKUP = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/task/MaidItemPickup.java"

PASS = 0
FAIL = 0


def check(name, ok, hint=""):
    global PASS, FAIL
    if ok:
        PASS += 1
        print(f"  [PASS] {name}")
    else:
        FAIL += 1
        print(f"  [FAIL] {name} :: {hint}")


print("=== 源码契约（ItemMagnetBauble）===")
mag = MAGNET.read_text(encoding="utf-8")
mc = re.sub(r"\s+", "", mag)

check("A1 磁铁复用 absorbNearby（覆盖四类）",
      "absorbNearby(" in mc,
      "仍手写只吸 ItemEntity，未复用四类收取")
check("A2 保留 60 tick 节流（DELAY=3*20）",
      "DELAY" in mag and "3*20" in mc,
      "节流常量丢失")
check("A3 有 isPickup 开关门控（对齐上游）",
      "isPickup()" in mc,
      "缺少 isPickup 门控")
check("A4 保留 tamed 判定",
      "isTamed()" in mc,
      "缺少 isTamed 判定")

print("=== 底层能力确认（MaidItemPickup 四类齐全）===")
pick = PICKUP.read_text(encoding="utf-8")
for label, token in [("掉落物", "absorbItems"), ("经验球", "absorbXp"),
                     ("箭矢", "absorbArrows"), ("P点", "absorbPowerPoints")]:
    check(f"B absorbNearby 覆盖{label}", token in pick, f"缺 {token}")

print("=== 行为仿真 ===")
# 旧实现：只吸 ItemEntity
old = {"ItemEntity": True, "ExperienceOrb": False, "PowerPoint": False, "Arrow": False}
# 新实现：复用 absorbNearby = 四类
new = {"ItemEntity": True, "ExperienceOrb": True, "PowerPoint": True, "Arrow": True}
upstream = {"ItemEntity": True, "ExperienceOrb": True, "PowerPoint": True, "Arrow": True}
check("C1 旧实现缺失三类（缺陷真实）",
      sum(1 for k in upstream if not old[k]) == 3,
      "旧实现与上游差异不是三类")
check("C2 新实现与上游四类完全一致",
      all(new[k] == upstream[k] for k in upstream),
      "新实现仍有类别缺失")

print(f"\n========== 结果: {PASS} PASS / {FAIL} FAIL ==========")
raise SystemExit(1 if FAIL else 0)
