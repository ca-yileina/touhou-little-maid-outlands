#!/usr/bin/env python3
"""
防回归契约：女仆"攻击欲望低 / 跟随时不攻击"的代码级根因修复门禁。

固化两处对照上游 26.1 的真实差异：
  1. meleeCooldown：上游 (long)(cooldown / attackSpeed)，旧版多乘 4 倍；
  2. busyFighting：上游判"目标↔主人"距离，旧版错判"女仆↔主人"距离。
"""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

passed = failed = 0


def check(cond, msg):
    global passed, failed
    if cond:
        passed += 1
        print(f"  OK  {msg}")
    else:
        failed += 1
        print(f"  FAIL {msg}")


def strip_comments(s):
    s = re.sub(r"/\*.*?\*/", "", s, flags=re.S)
    return re.sub(r"//.*", "", s)


combat = strip_comments((SRC / "entity/ai/MaidCombatLogic.java").read_text(encoding="utf-8"))
goals = strip_comments((SRC / "entity/ai/MaidGoals.java").read_text(encoding="utf-8"))

print("=== 1. 近战冷却公式对齐上游 ===")
# 提取 meleeCooldown 方法体
m = re.search(r"int meleeCooldown\(EntityMaid maid\) \{(.*?)\n    \}", combat, re.S)
body = m.group(1) if m else ""
check("MELEE_COOLDOWN_BASE / attackSpeed" in body,
      "冷却 = cooldown / 真实攻速（不再先除 4）")
check("relativeSpeed" not in body, "已移除多乘 4 的 relativeSpeed 中间量")
check("attackSpeed / 4.0" not in body, "不再把攻速除以基础值 4")
check("Math.max(3L, Math.min(30L, cooldown))" in body or "(3" in body and "30" in body,
      "冷却夹在 [3,30] tick，正常武器按上游数值")

print("=== 2. 战斗让位判据对齐上游（目标↔主人）===")
m2 = re.search(r"boolean busyFighting\(EntityMaid maid, MaidPerception p\) \{(.*?)\n        \}", goals, re.S)
b2 = m2.group(1) if m2 else ""
check("COMBAT_FORCE_FOLLOW_DISTANCE" not in goals,
      "已删除错误的「女仆↔主人 10 格」硬切断常量")
check("withinAttackLeash(maid, target)" in b2 and "owner.getDistance(target)" in combat,
      "让位判据用「目标↔主人」距离（对齐 TaskAttack.farAway）")
check("p.ownerDistance() <= 10" not in b2 and "ownerDistance() <=" not in b2,
      "不再用「女仆↔主人」距离决定弃战")

print("=== 3. 上游常量基准 ===")
check("MELEE_COOLDOWN_BASE = 20" in combat, "冷却基准 20（对齐 MaidMeleeAttack.create(20)）")

print(f"\nRESULT: {passed} PASS / {failed} FAIL")
sys.exit(1 if failed else 0)
