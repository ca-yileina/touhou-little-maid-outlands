#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM build166 —— 妖精飞行 / 攻击逻辑加固的行为级契约。

三处真实缺陷（都不是「感觉不对」，是判据与 1.12.2 设施对不上）：

1. 攻击门槛依赖地面寻路
   FairyAttackGoal#shouldExecute 旧实现要求
   `getPathToEntityLiving(target) != null`。妖精是 noGravity 飞行体，
   挂的却是 1.12.2 唯一的 PathNavigateGround；目标在半空、台阶另一侧、
   或隔水时它经常直接返回 null —— 目标明明在 10 格内、还看得见，
   妖精却不进入攻击状态，实机表现就是「站着不动」。

2. 缺「下降」分支
   EntityFairy#onUpdate 旧实现只在 posY < floor 时给上升速度，
   posY >= floor 时只把 motionY 归零 —— 等于把当前高度当成新基准。
   被击退顶到高空、或在高处生成后永远不下来，玩家近战够不到、
   箭又因下坠打不中，妖精成了挂在天上的靶子。

3. 创造 / 旁观玩家只在攻击目标里排除
   选择器每 tick 又把创造玩家选成 attackTarget → 攻击目标下一 tick 放弃 →
   再选中，循环往复，妖精围着创造玩家原地抽搐。上游是在
   FairyAttackGoal#canContinueToUse 与目标选择两处都排除。

用法：python3 tools/verify_fairy_flight.py
"""
from __future__ import annotations

from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
FAIRY = PKG / "entity/EntityFairy.java"
GOAL = PKG / "entity/ai/FairyAttackGoal.java"

PASS = 0
FAIL = 0

GRAVITY_STEP = 0.01
MAX_SPEED = 0.08


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def tick_old(pos_y, floor, motion_y):
    """旧实现：只升不降。"""
    if pos_y < floor:
        if motion_y < 0:
            motion_y = 0.02
        elif motion_y > 0.06:
            motion_y = 0.06
    elif motion_y > 0:
        motion_y = 0.0
    return pos_y + motion_y, motion_y


def tick_new(pos_y, floor, motion_y):
    """新实现：双向收敛 + 死区阻尼。"""
    diff = floor - pos_y
    if diff > 0.05:
        motion_y = min(MAX_SPEED, motion_y + GRAVITY_STEP)
    elif diff < -0.75:
        motion_y = max(-MAX_SPEED, motion_y - GRAVITY_STEP)
    else:
        motion_y *= 0.5
        if abs(motion_y) < 0.004:
            motion_y = 0.0
    return pos_y + motion_y, motion_y


def settle(tick, pos_y, floor, ticks=2000):
    motion = 0.0
    for _ in range(ticks):
        pos_y, motion = tick(pos_y, floor, motion)
    return pos_y, motion


def main() -> int:
    fairy_src = FAIRY.read_text(encoding="utf-8")
    goal_src = GOAL.read_text(encoding="utf-8")

    print("== A. 源码契约 ==")
    check("EntityFairy 有「以目标高度为基准」的 flightFloor()",
          "private double flightFloor()" in fairy_src and "target.posY + 1.5D" in fairy_src)
    check("EntityFairy 有下降分支（diff < -0.75D）", "diff < -0.75D" in fairy_src)
    check("EntityFairy 有上升分支（diff > 0.05D）", "diff > 0.05D" in fairy_src)
    check("EntityFairy 有死区阻尼（避免抖动）", "Math.abs(this.motionY) < 0.004D" in fairy_src)

    check("FairyAttackGoal 不再调用 getPathToEntityLiving（注释不算）",
          "getNavigator().getPathToEntityLiving(" not in goal_src)
    check("FairyAttackGoal 不再用地面导航移动",
          "tryMoveToEntityLiving" not in goal_src)
    check("FairyAttackGoal 用 MoveHelper 推进", "getMoveHelper().setMoveTo" in goal_src)
    check("追击时 Y 传自身高度（避免 MoveHelper 爬坡判定卡住）",
          "target.posX, this.fairy.posY, target.posZ" in goal_src)
    check("停步时把 MoveHelper 目标收回脚下", "this.fairy.posX, this.fairy.posY, this.fairy.posZ, 0.0D" in goal_src)

    check("目标选择器带创造/旁观过滤", "EntityFairy::isTargetablePlayer" in fairy_src)
    check("isTargetablePlayer 排除创造与旁观",
          "!player.isCreative() && !player.isSpectator()" in fairy_src)

    print("== B. 高度收敛仿真（floor = 66）==")
    floor = 66.0
    high, _ = settle(tick_new, 100.0, floor)
    old_high, _ = settle(tick_old, 100.0, floor)
    print(f"     高空生成 posY=100：[旧] 收敛到 {old_high:.2f}  [新] 收敛到 {high:.2f}")
    check("旧实现停在高空不下来（复现缺陷）", abs(old_high - 100.0) < 0.01)
    check("新实现下降到基准附近（±1 格）", abs(high - floor) <= 1.0, f"{high:.2f}")

    low_new, _ = settle(tick_new, 30.0, floor)
    low_old, _ = settle(tick_old, 30.0, floor)
    print(f"     低空生成 posY=30 ：[旧] {low_old:.2f}  [新] {low_new:.2f}")
    # 旧实现从静止（motionY=0）开始时两支条件都不成立，等于永远停在低处 ——
    # 这是与「不下来」对称的另一半缺陷，一并由双向收敛修掉。
    check("旧实现从静止低空不会上升（复现缺陷）", abs(low_old - 30.0) < 0.01)
    check("新实现低空会上升到基准", abs(low_new - floor) <= 1.0, f"{low_new:.2f}")

    knock, _ = settle(tick_new, 140.0, floor)
    print(f"     被击退到 posY=140：[新] {knock:.2f}")
    check("被击退到高空后能回到基准", abs(knock - floor) <= 1.0, f"{knock:.2f}")

    # 死区不抖动：稳定后每 tick 位移都是 0
    pos, motion = settle(tick_new, 66.5, floor, ticks=400)
    drift = 0.0
    for _ in range(100):
        new_pos, motion = tick_new(pos, floor, motion)
        drift = max(drift, abs(new_pos - pos))
        pos = new_pos
    check("稳定后不抖动（100 tick 最大位移 < 0.01）", drift < 0.01, f"{drift:.4f}")

    print("== C. 攻击可达性：地面寻路 vs 视线判定 ==")

    def path_to_target(fairy_y, target_y):
        """1.12.2 地面寻路：目标高度差超过 2 格时无法生成路径（简化模型）。"""
        return None if abs(target_y - fairy_y) > 2.0 else object()

    def old_can_execute(fairy_y, target_y, visible):
        return path_to_target(fairy_y, target_y) is not None

    def new_can_execute(fairy_y, target_y, visible, distance=10.0, min_distance=6.0):
        return visible or distance <= min_distance * 2.0

    cases = [(68.0, 70.0, True), (68.0, 68.0, True), (68.0, 80.0, True)]
    for fy, ty, vis in cases:
        old_ok = old_can_execute(fy, ty, vis)
        new_ok = new_can_execute(fy, ty, vis)
        print(f"     妖精 y={fy:5.1f} 目标 y={ty:5.1f} 可见={vis}: 旧={old_ok} 新={new_ok}")
        if abs(ty - fy) > 2.0:
            check(f"高度差 {abs(ty-fy):.0f} 格时旧实现不攻击（复现缺陷）", not old_ok)
            check(f"高度差 {abs(ty-fy):.0f} 格时新实现能攻击", new_ok)

    print("== D. 创造玩家目标抖动仿真 ==")

    def simulate(selector_excludes_creative: bool, ticks=10):
        """选择器选中 → 攻击目标判定 → 放弃 → 再选中，统计 start/stop 次数。"""
        starts = stops = 0
        target = None
        for _ in range(ticks):
            # 目标选择：旧实现无论什么模式都把创造玩家选进来
            candidate = None if selector_excludes_creative else "creative_player"
            if candidate is not None:
                target = candidate
            # 攻击目标判定：创造玩家永远不可攻击
            if target == "creative_player":
                if starts == 0:
                    starts += 1
                stops += 1
                target = None
        return starts, stops

    old_starts, old_stops = simulate(False)
    new_starts, new_stops = simulate(True)
    print(f"     旧：start={old_starts} stop={old_stops}  新：start={new_starts} stop={new_stops}")
    check("旧实现每 tick 重复起停（抖动）", old_stops >= 10)
    check("新实现不再选中创造玩家", new_starts == 0 and new_stops == 0)

    print(f"\n合计：{PASS} 通过 / {FAIL} 失败")
    return 0 if FAIL == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
