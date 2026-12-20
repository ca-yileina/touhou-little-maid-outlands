#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 上游 26.1.2 对齐契约校验 (build 124)

把三轮「对照上游补齐」的改动固化为源码契约断言，防止后续被改回去
（历史教训：产品代码前进而校验脚本停留旧版，导致 11 个假失败）。

覆盖的上游对齐点：
  A. 呼吸：MaidBreathAirTask 的 waterBreathing + hasDrownBauble 两道 early-return
  B. 可偷吃方块：IMaidEdibleBlock 注册表 -> 1.12.2 OreDictionary "cake" 等价
  C. POI 可达性：EntityMaid.canPathReach -> MaidPathNavigate.canReach 纯探测
  D. 手持物：上游两手持层不做二次缩放（无恒等式/无死常量）
  E. 离线预览工具 check_held_item.py 语义对齐 v114/v117

不依赖 Minecraft / 第三方库，只读源码。

用法: python3 tools/verify_upstream_parity.py
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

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


def read(rel):
    return (PKG / rel).read_text(encoding="utf-8")


def group_breath():
    print("[A] 呼吸对齐 MaidBreathAirTask")
    src = read("entity/MaidBrainAi.java")
    check("水肺药水用资源名取 Potion（避开字段映射）",
          'getPotionFromResourceLocation("water_breathing")' in src)
    check("水肺药水 isPotionActive early-return",
          "maid.isPotionActive(waterBreathing)" in src)
    check("防溺护符遍历饰品栏判定",
          "stack.getItem() == MaidItems.DROWN_PROTECT_BAUBLE" in src
          and "MaidBaubleInventory baubles = maid.getMaidBauble()" in src)
    check("缺氧上浮受 hasWaterBreathing 门控",
          "maid.getAir() < 100" in src and "!hasWaterBreathing(maid)" in src)


def group_edible():
    print("[B] 可偷吃方块 OreDictionary 等价")
    perc = read("entity/ai/MaidPerception.java")
    goals = read("entity/ai/MaidGoals.java")
    check("isEdibleCake 工具方法存在且走 'cake' 标签",
          "public static boolean isEdibleCake(IBlockState state)" in perc
          and 'OreDictionary.getOres("cake")' in perc)
    check("findEdible 不再硬编码 == Blocks.CAKE",
          "isEdibleCake(maid.world.getBlockState(pos))" in perc)
    check("StealEdibleGoal.canContinue/tick 用 isEdibleCake",
          goals.count("MaidPerception.isEdibleCake(state)") >= 1
          and "MaidPerception.isEdibleCake(maid.world.getBlockState(this.target))" in goals)
    check("非 BITES 蛋糕一口移除（防 withProperty 异常）",
          "MaidPerception.isBiteCake(state)" in goals
          and "maid.world.setBlockToAir(this.target)" in goals)


def group_reach():
    print("[C] POI 可达性 canPathReach 等价")
    nav = read("entity/ai/navigation/MaidPathNavigate.java")
    move = read("entity/ai/MaidMovement.java")
    joy = read("entity/JoySeating.java")
    board = read("entity/task/BoardGamesTaskExecutor.java")
    goals = read("entity/ai/MaidGoals.java")
    check("MaidPathNavigate.canReach 纯探测存在",
          "public boolean canReach(BlockPos target)" in nav
          and "probeFinder().findPath" in nav
          and "getFinalPathPoint()" in nav)
    check("canReach 不碰 currentPath/targetPos（无副作用注释）",
          "无副作用" in nav)
    check("MaidMovement.canReach 委托包装",
          "public static boolean canReach(EntityMaid maid, BlockPos target)" in move
          and "instanceof MaidPathNavigate nav" in move)
    check("目标筛选接入可达性（单点用 canReach，多候选用 BFS）",
          "MaidMovement.canReach(maid, pos)" in joy
          and "MaidMovement.canReach(maid, pos)" in goals
          and "MaidReachability.nearest" in board)


def group_held():
    print("[D] 手持物无二次缩放")
    src = read("client/LayerMaidEquipment.java")
    check("无 gecko 恒等式缩放",
          "1.0F : 1.0F" not in src and "float s = HELD_SCALE;" in src)
    check("无未使用的 BEDROCK_HELD_SCALE 死常量",
          "BEDROCK_HELD_SCALE" not in src)
    check("上游语义注释在案",
          "都不做二次缩放" in src)


def group_tool():
    print("[E] 离线工具语义对齐 v114/v117")
    src = (ROOT / "tools/check_held_item.py").read_text(encoding="utf-8")
    check("手心取 bone pivot（v114）",
          'bone.get("pivot")' in src and "def hand_point(bone):" in src)
    check("偏移走 HELD_TY/HELD_TZ（0.125 / +0.525，y-up 修正符号）",
          "HELD_TY = 0.125" in src and "HELD_TZ = 0.525" in src
          and "HELD_TZ = -0.525" not in src
          and "is_positioning(bone)" in src)
    check("无 v102 cube 最低顶点手心残留",
          "maxy" not in src and "- 0.8" not in src)


if __name__ == "__main__":
    group_breath()
    group_edible()
    group_reach()
    group_held()
    group_tool()
    print("")
    print("总计: %d 通过 / %d 失败" % (PASS, FAIL))
    sys.exit(0 if FAIL == 0 else 1)
