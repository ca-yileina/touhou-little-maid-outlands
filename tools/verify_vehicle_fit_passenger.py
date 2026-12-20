#!/usr/bin/env python3.11
"""
门禁：女仆跟随主人上载具时，必须让原版 canFitPassenger 检查座位容量，
不得用 startRiding(vehicle, true) 的 force=true 绕过（会把女仆强行塞进满座
的船/矿车，乘客模型重叠、载具异常）。

原版 Entity.startRiding(Entity, boolean force) 字节码（javap -c 已核实）：
    if (!ForgeEventFactory.canMountEntity(...)) return false;
    if (force == 0) {
        if (!canBeRidden(vehicle) || !vehicle.canFitPassenger(this)) return false;
    }
    // force != 0 -> 直接跳过上面两项，强行挂载
    ...
无参 startRiding(Entity) 内部以 force=false 调用重载，保留满座检查。

检查：源码契约 + 行为仿真（force=true 会让满座船被塞入，force=false 不会）。
"""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/ai/MaidVehicleFollow.java"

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


print("=== 源码契约（MaidVehicleFollow 上载具）===")
src = SRC.read_text(encoding="utf-8")
compact = re.sub(r"\s+", "", src)

check("A1 不存在 startRiding(..., true) 强制挂载",
      re.search(r"startRiding\([^)]*,\s*true\s*\)", compact) is None,
      "仍以 force=true 绕过 canFitPassenger")
check("A2 使用保留满座检查的 startRiding(vehicle) 或无 force 形式",
      re.search(r"startRiding\(\s*ownerVehicle\s*\)", compact) is not None
      or re.search(r"startRiding\([^,)]+,\s*false\s*\)", compact) is not None,
      "未见 startRiding(ownerVehicle) / force=false")

print("=== 行为仿真（原版 startRiding 分支）===")


def vanilla_start_riding(force, can_fit):
    """复刻原版字节码：force 为真跳过 canFitPassenger。"""
    if not can_fit and force == 0:
        return False  # 42-55 行 return false
    return True  # 58 行挂载成功


# 满座船：canFitPassenger=false
check("B1 满座船 + force=true → 仍被强行塞入（旧代码缺陷）",
      vanilla_start_riding(1, False) is True,
      "force=true 未绕过检查？与字节码不符")
check("B2 满座船 + force=false → 正确拒绝（修复目标）",
      vanilla_start_riding(0, False) is False,
      "force=false 应拒绝满座")
check("B3 有空座无论 force 都允许",
      vanilla_start_riding(1, True) and vanilla_start_riding(0, True),
      "有空座应始终允许")

print(f"\n========== 结果: {PASS} PASS / {FAIL} FAIL ==========")
raise SystemExit(1 if FAIL else 0)
