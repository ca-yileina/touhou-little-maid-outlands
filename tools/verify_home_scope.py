#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands — 目标筛选家园一致性契约校验（最终轮）

背景：MaidPerception.withinHome() 的注释明确声明「供拾取/乞食/偷吃/睡眠共用同一份
规则」，MaidJoyTask 上游也对座位做 isWithinHome。但审计发现本地 findEdible 与
JoySeating.findTarget 两处目标筛选漏掉该判定，导致设了家园范围的女仆仍会为家园外的
蛋糕/坐垫越界跑走。本脚本把「所有目标筛选统一家园过滤」固化成可执行断言，防回归。

只读源码，不依赖 Minecraft。用法: python3 tools/verify_home_scope.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"

PERCEPT = PKG / "entity/ai/MaidPerception.java"
JOY = PKG / "entity/JoySeating.java"
GOALS = PKG / "entity/ai/MaidGoals.java"
SLEEP = PKG / "entity/MaidSleeping.java"
NODEPROC = PKG / "entity/ai/navigation/MaidWalkNodeProcessor.java"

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


def read(p: Path) -> str:
    return p.read_text(encoding="utf-8")


def strip_comments(src: str) -> str:
    """去掉 // 行注释与 /* */ 块注释，避免注释里的 withinHome 字样造成假阳性。"""
    src = re.sub(r"/\*.*?\*/", "", src, flags=re.S)
    src = re.sub(r"//[^\n]*", "", src)
    return src


def method_body(src: str, signature: str) -> str:
    """按方法签名截取方法体（花括号配平），返回纯代码（去注释）。"""
    idx = src.find(signature)
    if idx < 0:
        return ""
    brace = src.find("{", idx)
    if brace < 0:
        return ""
    depth = 0
    for i in range(brace, len(src)):
        if src[i] == "{":
            depth += 1
        elif src[i] == "}":
            depth -= 1
            if depth == 0:
                return strip_comments(src[brace:i + 1])
    return ""


def group_within_home_definition():
    print("[A] withinHome 单一真源")
    src = strip_comments(read(PERCEPT))
    check("withinHome 在 MaidPerception 定义为 public static",
          "public static boolean withinHome(EntityMaid maid, BlockPos pos)" in src)
    check("withinHome 处理未设家园 (ORIGIN -> true)",
          "BlockPos.ORIGIN.equals(center)" in src)
    check("withinHome 处理半径<=0 (-> true)",
          "r <= 0.0D" in src)
    check("withinHome 用 distanceSq < r*r（r15 对齐上游 EntityMaid:647 严格小于，不再 <=）",
          "center.distanceSq(pos) < r * r" in src
          and "center.distanceSq(pos) <= r * r" not in src)


def group_pathfinding_parity():
    print("[A2] 寻路层与 withinHome 严格同判据")
    np = strip_comments(read(NODEPROC))
    # 上游 MaidNodeEvaluator.java:91 复用同一个 isWithinHome(pos)；本地在节点处理器里
    # 内联了一份等价判定，必须与 MaidPerception.withinHome 的 `distanceSq < r*r` 完全一致：
    # 可通行 ⟺ < r*r，故边界格（== r*r）应 BLOCKED，判据用 `>= radiusSq` 屏蔽。
    check("节点处理器家园屏蔽用 distanceSq >= homeRadiusSq（可通行 < r*r，与 withinHome 一致）",
          "homeCenter.distanceSq(pos) >= this.homeRadiusSq" in np
          and "homeCenter.distanceSq(pos) > this.homeRadiusSq" not in np)
    check("节点处理器 init 复用 MaidPerception.withinHome 作为自身在域内的门控",
          "MaidPerception.withinHome(maid, self)" in np)


def group_five_filters():
    print("[B] 五类目标筛选统一家园过滤")
    p = strip_comments(read(PERCEPT))

    # 1) 拾取目标（build257 起为 Entity：掉落物 / 箭 / 经验球 / P 点）
    pick = method_body(read(PERCEPT), "private net.minecraft.entity.Entity findPickup(EntityMaid maid)")
    check("pickup 有 withinHome", "withinHome(maid, new BlockPos(entity))" in pick)

    # 2) 可偷吃方块（本轮修复点）
    edible = method_body(read(PERCEPT), "private static BlockPos findEdible(EntityMaid maid)")
    check("edible 有 withinHome（本轮修复）", "withinHome(maid, pos)" in edible,
          "findEdible 必须对候选蛋糕做家园过滤")

    # 3) 在家餐方块
    goals = read(GOALS)
    meal_finder = method_body(goals, "private static BlockPos findMealBlock(EntityMaid maid)")
    meal_valid = method_body(goals, "private static boolean isValidMealBlock(EntityMaid maid, BlockPos pos)")
    check("meal-finder 有 withinHome", "withinHome(maid, pos)" in meal_finder)
    check("meal-valid 有 withinHome", "withinHome(maid, pos)" in meal_valid)

    # 4) 睡眠床
    sleep = strip_comments(read(SLEEP))
    check("sleep 委托 MaidPerception.withinHome",
          "MaidPerception" in sleep and "withinHome(maid, pos)" in sleep)

    # 5) 娱乐座位（本轮修复点）
    joy = read(JOY)
    joy_target = method_body(joy, "private static BlockPos findTarget(EntityMaid maid)")
    check("joy-seat 有 withinHome（本轮修复）",
          "MaidPerception.withinHome(maid, pos)" in joy_target,
          "JoySeating.findTarget 必须对坐垫做家园过滤")


def group_fix_precision():
    print("[C] 修复精度：判定在扫描循环内、先于距离/占用筛选")
    edible = method_body(read(PERCEPT), "private static BlockPos findEdible(EntityMaid maid)")
    joy = method_body(read(JOY), "private static BlockPos findTarget(EntityMaid maid)")

    # 修复必须落在循环体内（getAllInBox / loadedTileEntityList 之后），不是方法开头的空判断
    check("edible: withinHome 在 getAllInBox 扫描循环内",
          "getAllInBox" in edible and "withinHome(maid, pos)" in edible
          and edible.find("withinHome(maid, pos)") > edible.find("getAllInBox"))
    check("joy: withinHome 在 loadedTileEntityList 循环内",
          "loadedTileEntityList" in joy and "MaidPerception.withinHome(maid, pos)" in joy
          and joy.find("MaidPerception.withinHome(maid, pos)") > joy.find("loadedTileEntityList"))

    # 顺序：edible 家园过滤应先于「非家模式主人 8 格」过滤
    iw = edible.find("withinHome(maid, pos)")
    i8 = edible.find("> 64.0D")
    check("edible: 家园过滤先于非家模式 8 格过滤", 0 <= iw < i8, f"withinHome={iw} 8格={i8}")

    # 顺序：joy 家园过滤应先于距离筛选
    jiw = joy.find("MaidPerception.withinHome(maid, pos)")
    jdist = joy.find("maid.getDistanceSqToCenter(pos)")
    check("joy: 家园过滤先于距离筛选", 0 <= jiw < jdist, f"withinHome={jiw} dist={jdist}")


def group_no_overreach():
    print("[D] 不过度修改：未引入 canReach 性能退化改动；enableEating 门控对齐上游")
    per = read(PERCEPT)
    # canReach 在感知层 findEdible 中不应新增（与 findPickup 同属轻量层，避免多候选 A*）
    edible = method_body(per, "private static BlockPos findEdible(EntityMaid maid)")
    check("findEdible 未在轻量感知层引入 canReach（避免多候选 A*）",
          "canReach" not in edible)
    # r17 勘误：旧断言写「enableEating 上游默认 true 且无覆盖，本地不应硬造」——
    # 上游 MaidHealSelfTask.checkExtraStartConditions 明确要求
    # maid.getTask().enableEating(maid)；本地 EntityMaid.taskEnableEating() 与之等价
    # （默认 true、任务可覆盖）。HealGoal.start() 直接调 eatHealFood()，缺门控时
    # 禁用进食的任务仍能借它吃背包食物，r17 已补上。
    goals_src = read(GOALS)
    heal = goals_src[goals_src.index("public static final class HealGoal"):]
    heal = heal[:heal.index("public static final class HomeGoal")]
    check("HealGoal 对齐上游 MaidHealSelfTask：检查 taskEnableEating（r17 补齐）",
          "if (!maid.taskEnableEating()) return false;" in heal)


def main():
    group_within_home_definition()
    group_pathfinding_parity()
    group_five_filters()
    group_fix_precision()
    group_no_overreach()
    print(f"\nVERDICT: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
