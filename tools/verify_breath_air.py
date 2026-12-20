#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 溺水主动找空气契约校验 (build 125)

固化 MaidBreathAirTask + MaidPathFindingBFS 对齐实现：
  - MaidBreathAir 工具类：givesAir / candidates 纯函数，顺序由近到远
  - MaidBrainAi：breathTick 接线、可达探测、限流、脱离清除、上浮兜底

不依赖 Minecraft，只读源码。用法: python3 tools/verify_breath_air.py
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
AIR = PKG / "entity/ai/MaidBreathAir.java"
BRAIN = PKG / "entity/MaidBrainAi.java"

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


def group_tool():
    print("[A] MaidBreathAir 工具类")
    src = AIR.read_text(encoding="utf-8")
    check("givesAir 是 public static boolean",
          "public static boolean givesAir(World world, BlockPos pos)" in src)
    check("givesAir 排除流体 (isLiquid)", "material.isLiquid()" in src)
    check("givesAir 排除碰撞 (NULL_AABB)",
          "getCollisionBoundingBox(world, pos) == Block.NULL_AABB" in src)
    check("candidates 是纯函数 (无 World 形参)",
          "candidates(BlockPos center, int seaLevel, int radius)" in src)
    check("搜索半径对齐上游 16", "AIR_SEARCH_RANGE = 16" in src)
    check("海平面邻域对齐上游 2 (5x5)", "SEA_LEVEL_OFFSET = 2" in src)
    # 顺序：向上(center.up) -> 海平面上方(seaLevel + 1) -> 5x5 -> 水平同心环
    up = src.find("center.up(dy)")
    sea = src.find("seaLevel + 1")
    ring = src.find("Math.max(Math.abs(dx), Math.abs(dz)) == r")
    check("候选顺序：向上 < 海平面 < 水平环",
          -1 < up < sea < ring, f"up={up} sea={sea} ring={ring}")
    check("水平环按半径递增 (r=1..radius)", "for (int r = 1; r <= radius; r++)" in src)


def group_brain():
    print("[B] MaidBrainAi 接线")
    src = BRAIN.read_text(encoding="utf-8")
    check("缺氧条件保留药水门控",
          "maid.getAir() < 100" in src and "!hasWaterBreathing(maid)" in src)
    check("调用 breathTick 主动找空气", "breathTick(maid);" in src)
    check("定义 breathTick 方法", "private void breathTick(EntityMaid maid)" in src)
    check("定义 findBreathTarget 方法",
          "private BlockPos findBreathTarget(EntityMaid maid, World world)" in src)
    check("可达性用 MaidPathNavigate.canReach 纯探测",
          "MaidPathNavigate nav" in src and "nav.canReach(pos)" in src)
    check("canReach 有单帧限流预算", "BREATH_REACH_BUDGET" in src and "--budget <= 0" in src)
    check("命中后用 tryMoveToXYZ 游过去", "tryMoveToXYZ(" in src)
    check("脱离缺氧清除锁定目标", "breathTarget = null;" in src and "breathScanCooldown = 0;" in src)
    check("保留上浮兜底 (无目标 0.12 / 有目标 0.04)",
          "breathTarget == null ? 0.12D : 0.04D" in src)
    check("扫描有冷却 (RESCAN_INTERVAL)",
          "MaidBreathAir.RESCAN_INTERVAL" in src and "--breathScanCooldown <= 0" in src)


def main():
    group_tool()
    group_brain()
    print(f"\nVERDICT: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
