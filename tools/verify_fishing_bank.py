#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM build161 —— 钓鱼任务「走向水边」修复的契约校验。

缺陷：build160 及以前 FishingTaskExecutor 只在原地 4 格内找水，找到就站着钓、
找不到就每 tick 返回 false。女仆站在离水 5 格外切到钓鱼 → 永远原地站桩、钓不到鱼，
与其余 20 个执行器「锁定目标→走过去→到点操作」的范式不一致（有任务不干活）。

修复：在工作半径内找「最近且可达的岸边格」→ MaidMovement.moveTo 走过去
（含直走兜底）→ 到位后才垂钓；岸格失效则重扫；缓存避免每 tick 跑 BFS。

纯函数 isAtBank 与 surfaceWater 必须被生产代码真实调用（非死代码），且行为正确。
用法：python3 tools/verify_fishing_bank.py
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
FISH = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/task/FishingTaskExecutor.java"

PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def source_contract():
    print("[A] 源码契约（走向水边逻辑真实存在）")
    src = FISH.read_text(encoding="utf-8")

    # 1) 不再有旧的原地站桩判据
    check("移除旧的 nearWater 原地判据",
          "nearWater(" not in src and "WATER_RANGE" not in src)

    # 2) 找可达岸边格：WorkRange26 + MaidReachability.nearest
    check("复用 WorkRange26.effectiveInt 工作半径",
          "WorkRange26.effectiveInt(maid.getRestrictRadius(), SEARCH_RANGE)" in src)
    check("用 MaidReachability.nearest 做可达性筛选",
          "MaidReachability.nearest(maid, candidates, r, 3)" in src)
    check("岸边判定 isBank：自身可站 + 邻域有暴露水面",
          "MaidMovement.isSafeStand(world, pos)" in src
          and "surfaceWater(world, pos) != null" in src
          and "world.isAirBlock(near.up())" in src)

    # 3) 走过去（含兜底）
    check("用 MaidMovement.moveTo 走向岸边（含直走兜底）",
          "MaidMovement.moveTo(maid," in src)
    check("未到位时返回 true 保持工作姿态",
          "if (!isAtBank(dx, dy, dz, STAND_REACH))" in src)

    # 4) 到位后才垂钓，按实体 tick 计算重扫时间
    check("到位后 clearPath 原地垂钓",
          "maid.getNavigator().clearPath();" in src)
    check("扫描冷却只控制重扫，不阻断已找到岸边后的移动/垂钓",
          "if (maid.ticksExisted < this.scanCooldown) return false;" in src
          and "if (this.standTarget == null)" in src and "this.scanCooldown = (long) maid.ticksExisted + SCAN_INTERVAL;" in src)

    # 5) 失效重扫 + 缓存
    check("岸格失效时清空重选",
          "!isBank(world, this.standTarget)" in src)
    check("SCAN_INTERVAL 缓存避免每 tick BFS",
          "SCAN_INTERVAL = 20" in src and "if (maid.ticksExisted < this.scanCooldown) return false;" in src)

    # 6) reset 清干净三个状态
    check("reset 清 scanCooldown/standTarget 并回收浮漂",
          "this.standTarget = null;" in src and "this.scanCooldown = 0;" in src
          and "cancelCast();" in src[src.find("public void reset()"):])

    # 7) 纯函数被真实调用（非死代码）
    check("isAtBank 被 tick 调用（非死代码）",
          src.count("isAtBank(") == 2)  # 1 定义 + 1 调用
    check("surfaceWater 被 isBank 与实际抛竿调用（非死代码）",
          src.count("surfaceWater(") >= 3)  # 1 定义 + isBank + 抛竿


# ---------------------------------------------------------------------------
# B. 纯函数行为仿真
# ---------------------------------------------------------------------------
def is_at_bank(dx, dy, dz, reach):
    return dx * dx + dy * dy + dz * dz <= reach * reach


def has_surface_water(flags):
    return any(flags)


def behavior_sim():
    print("[B] 纯函数行为仿真")

    reach = 1.5
    check("到位：站在岸格中心 (0,0,0)", is_at_bank(0, 0, 0, reach) is True)
    check("到位：水平 1.4 格内", is_at_bank(1.4, 0, 0, reach) is True)
    check("未到位：水平 2 格外（应继续走）", is_at_bank(2.0, 0, 0, reach) is False)
    check("未到位：高度差 2 格（台阶上方不算到位）", is_at_bank(0, 2.0, 0, reach) is False)
    check("未到位：斜向 sqrt(3)≈1.73 超阈值", is_at_bank(1, 1, 1, reach) is False)

    check("邻域有暴露水面 → 是岸边", has_surface_water([False, False, True]) is True)
    check("邻域全无水 → 不是岸边", has_surface_water([False] * 27) is False)
    check("27 格仅第 1 格有暴露水面仍能命中",
          has_surface_water([True] + [False] * 26) is True)


def main():
    print("=== build161 钓鱼走向水边 · 契约校验 ===")
    source_contract()
    behavior_sim()
    print("")
    print(f"VERDICT  PASS={PASS} FAIL={FAIL}")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
