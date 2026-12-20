#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
build168 契约：直走兜底撞墙自停（修「有走动画但零位移」）。

验证两条源码事实 + 一段行为仿真：
1. MaidMovement 定义了 DIRECT_COLLIDE_LIMIT / DIRECT_COOLDOWN_TICKS /
   shouldStopOnCollision，且 stopDirectMove 用 setMoveTo(脚下, 0.0D) 收尾。
2. FollowGoal.walkIfNoPath 真正调用了 shouldStopOnCollision 与 stopDirectMove，
   并维护冷却递减；撞墙未达阈值时仍保留直走（撞门窗口）。
3. 行为仿真：连续撞墙场景下，直走在阈值 tick 后停下并进入冷却，
   冷却期内不再重发；无墙场景直走持续。
"""
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MOV = os.path.join(ROOT, "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/ai/MaidMovement.java")
GOALS = os.path.join(ROOT, "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/ai/MaidGoals.java")

fail = []


def check(cond, msg):
    if not cond:
        fail.append(msg)


mov = open(MOV, encoding="utf-8").read()
goals = open(GOALS, encoding="utf-8").read()

# --- 1. MaidMovement 声明与收尾方式 ---
check("DIRECT_COLLIDE_LIMIT" in mov, "MaidMovement 缺 DIRECT_COLLIDE_LIMIT")
check("DIRECT_COOLDOWN_TICKS" in mov, "MaidMovement 缺 DIRECT_COOLDOWN_TICKS")
m_limit = re.search(r"DIRECT_COLLIDE_LIMIT\s*=\s*(\d+)", mov)
check(m_limit is not None, "DIRECT_COLLIDE_LIMIT 非整型常量")
limit = int(m_limit.group(1)) if m_limit else 0
check(limit > 0, "DIRECT_COLLIDE_LIMIT 必须为正")
m_cd = re.search(r"DIRECT_COOLDOWN_TICKS\s*=\s*(\d+)", mov)
cd = int(m_cd.group(1)) if m_cd else 0
check(cd > 0, "DIRECT_COOLDOWN_TICKS 必须为正")

m_stop = re.search(r"shouldStopOnCollision\s*\([^)]*\)\s*\{([^}]*)\}", mov)
check(m_stop is not None, "缺 shouldStopOnCollision 方法体")
if m_stop:
    check(">=" in m_stop.group(1), "shouldStopOnCollision 应使用 >= 阈值判据")

# stopDirectMove 用脚下 + 0 速度收尾（vanilla d2≈0 → WAIT）
stop_body = re.search(r"stopDirectMove\(EntityMaid maid\)\s*\{([^}]*)\}", mov)
check(stop_body is not None and "0.0D" in stop_body.group(1),
      "stopDirectMove 未把速度设为 0.0D")

# --- 2. FollowGoal 真用了这套机制 ---
check("shouldStopOnCollision" in goals, "FollowGoal 未调用 shouldStopOnCollision")
check("stopDirectMove" in goals, "FollowGoal 未调用 stopDirectMove")
check("directCooldown > 0" in goals, "FollowGoal 未做冷却门控")
check("directCooldown--" in goals, "FollowGoal 未每 tick 递减冷却")
check("collidedHorizontally" in goals, "FollowGoal 未检测 collidedHorizontally")

# --- 3. 行为仿真 ---
def simulate(collide_speed_true, ticks=80):
    """返回每 tick 是否下发了直走（True=推）。"""
    collide = collide_speed_true
    collide_ticks = 0
    cooldown = 0
    pushes = []
    for _ in range(ticks):
        if cooldown > 0:
            cooldown -= 1
        # noPath 恒为真的跟随场景
        if cooldown > 0:
            pushes.append(False)              # 冷却期内不重发
            continue
        if collide:
            collide_ticks += 1
            if collide_ticks >= limit:
                collide_ticks = 0
                cooldown = cd
                pushes.append(False)          # 撞墙达阈值 → 自停并进冷却
                continue
            pushes.append(True)               # 撞墙但未达阈值：仍推（撞门窗口）
        else:
            collide_ticks = 0
            pushes.append(True)               # 无墙 → 持续直走
    return pushes

# 撞墙场景：不应出现「永久顶墙」——观察窗口内必至少有一次自停
wall = simulate(True, ticks=100)
check(wall.count(False) > 0, "撞墙场景没有任何自停 tick（会永久顶墙）")
# 撞门窗口：自停前应先连续推 >=limit tick（给 MaidDoors 开门）
first_stop = wall.index(False) if False in wall else len(wall)
check(first_stop >= limit - 1, f"撞门窗口不足：自停发生在第 {first_stop} tick，期望 >={limit-1}")
# 自停后应进入冷却，连续多个 tick 不推
run = 0
max_run = 0
for p in wall:
    run = 0 if p else run + 1
    max_run = max(max_run, run)
check(max_run >= cd - 1, "撞墙后冷却期过短，未给 A* 重算留窗口")

# 无墙场景：应持续推（撞门/正常跟随不被误伤）
nowall = simulate(False, ticks=20)
check(all(nowall), "无墙场景直走被误停（撞门窗口丢失）")

if fail:
    print("FAIL  verify_direct_walk_stop")
    for f in fail:
        print("  -", f)
    sys.exit(1)
print(f"PASS  verify_direct_walk_stop  limit={limit} cooldown={cd}  "
      f"撞墙自停tick={wall.count(False)} 无墙持续推={all(nowall)}")
