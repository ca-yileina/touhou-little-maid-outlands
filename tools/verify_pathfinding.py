#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 寻路层契约校验 (build 145)

对比上游 26.1.2 `MaidNodeEvaluator` / `MaidPathNavigation` / `MaidPathFindingBFS`，
本地 build144 及之前的寻路层有三处真实缺口：

  1. **关闭的门 = 墙。** 1.12.2 的两个开关名字会骗人：
       setEnterDoors(true)  -> nodeProcessor.setCanEnterDoors（只表示门洞不是墙）
       setBreakDoors(true)  -> nodeProcessor.setCanOpenDoors（才允许穿过关闭的门）
     旧版只调了前者，A* 从一开始就把门判 BLOCKED，`MaidDoors` 的开门代码
     永远等不到执行机会（真机 case open_door 的 doorsOpened=0 的根因）。
  2. **关闭的栅栏门 = FENCE。** 原版 `WalkNodeProcessor#getPathNodeTypeRaw`
     对 `BlockFenceGate && !OPEN` 返回 FENCE（priority -1）。上游按
     `DOOR_WOOD_CLOSED` 处理，配置允许时可穿。
  3. **家园半径没进寻路层。** 上游 `MaidNodeEvaluator` 对
     `isWithinHome(pos)==false` 直接 BLOCKED；本地只在目标选择层限制，
     A* 仍会把女仆带出工作区。

另有性能/正确性问题：`canReach` 每次新建未配置的 nodeProcessor（门判死），
且多目标场景逐个跑 A*。上游用 `MaidPathFindingBFS` 一次扩散覆盖整片区域。

本脚本固化的契约：

  A. MaidPathNavigate：四开关同步 / probeFinder 复用 / canReach 不再新建处理器
  B. MaidWalkNodeProcessor：栅栏门 / 家园边界 / 危险方块（旧能力不得丢失）
  C. MaidReachability：与主寻路同配置 / 起点无效语义
  D. EntityMaid.applyOpenDoor：两个开关都下发
  E. 任务执行器：9 个找点路径都接了可达性
  F. 感知层拾取：服务端走 BFS，客户端与脚边物品走价格更低的短路

只读源码，不依赖 Minecraft。用法: python3 tools/verify_pathfinding.py
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
NAV = PKG / "entity/ai/navigation/MaidPathNavigate.java"
NODE = PKG / "entity/ai/navigation/MaidWalkNodeProcessor.java"
REACH = PKG / "entity/ai/navigation/MaidReachability.java"
MAID = PKG / "entity/EntityMaid.java"
PERCEPTION = PKG / "entity/ai/MaidPerception.java"

TASK_FILES = {
    "农活": "FarmTaskExecutor.java",
    # 灭火改为对着火实体喷射/走近主人，不再按半径扫描方块，无需可达性候选筛选
    "火把": "TorchTaskExecutor.java",
    "扫雪": "SnowTaskExecutor.java",
    "棋盘": "BoardGamesTaskExecutor.java",
    "挤奶": "MilkTaskExecutor.java",
    "剪羊毛": "ShearTaskExecutor.java",
    "喂动物": "FeedAnimalTaskExecutor.java",
    "捡物品": "MaidItemPickup.java",
}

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


def strip_comments(src: str) -> str:
    out = []
    i, n = 0, len(src)
    while i < n:
        if src.startswith("//", i):
            j = src.find("\n", i)
            i = n if j < 0 else j
        elif src.startswith("/*", i):
            j = src.find("*/", i + 2)
            i = n if j < 0 else j + 2
        elif src[i] == '"':
            j = i + 1
            while j < n:
                if src[j] == "\\":
                    j += 2
                elif src[j] == '"':
                    break
                else:
                    j += 1
            out.append(src[i:j + 1])
            i = j + 1
        else:
            out.append(src[i])
            i += 1
    return "".join(out)


def group_nav():
    print("[A] MaidPathNavigate")
    src = NAV.read_text(encoding="utf-8")
    code = strip_comments(src)

    check("覆写 setBreakDoors", "public void setBreakDoors(boolean breakDoors)" in code)
    check("setBreakDoors 调 super", "super.setBreakDoors(breakDoors);" in code)
    check("记录 breakDoors 字段", "this.breakDoors = breakDoors;" in code)
    check("setEnterDoors 不再连带改栅栏门（独立配置位）",
          "this.setOpenFenceGate(enterDoors);" not in code)
    check("setEnterDoors 调 super", "super.setEnterDoors(enterDoors);" in code)
    check("记录 enterDoors 字段", "this.enterDoors = enterDoors;" in code)
    check("setCanSwim 调 super 并记录", "super.setCanSwim(canSwim);" in code and "this.canSwim = canSwim;" in code)

    check("新车处理器四开关齐全",
          all(s in code for s in [
              "processor.setCanEnterDoors(this.enterDoors);",
              "processor.setCanOpenDoors(this.breakDoors);",
              "processor.setCanSwim(this.canSwim);",
              "processor.setOpenFenceGate(this.openFenceGate);",
          ]))
    check("probeFinder 持久化", "private PathFinder probeFinder;" in code)
    check("配置变更使 probe 失效", code.count("this.probeFinder = null;") >= 3)
    check("canReach 用 probeFinder", "this.probeFinder().findPath(" in code)
    check("反向：canReach 不再每次 getPathFinder()", "this.getPathFinder().findPath(" not in code)

    # 构造期约束：getPathFinder 里不能读子类字段（那时还没初始化）
    finder = code[code.find("protected PathFinder getPathFinder()"):]
    finder = finder[:finder.find("\n    }")]
    check("getPathFinder 不读子类字段（构造期安全）",
          "this.enterDoors" not in finder and "this.breakDoors" not in finder
          and "this.openFenceGate" not in finder)
    check("getPathFinder 仍安装 MaidWalkNodeProcessor", "new MaidWalkNodeProcessor()" in finder)


def group_node():
    print("[B] MaidWalkNodeProcessor")
    src = NODE.read_text(encoding="utf-8")
    code = strip_comments(src)

    check("覆写 getPathNodeTypeRaw", "protected PathNodeType getPathNodeTypeRaw(" in code)
    check("栅栏门只认 BlockFenceGate", "state.getBlock() instanceof BlockFenceGate" in code)
    check("关闭判断用 OPEN 属性", "!state.getValue(BlockFenceGate.OPEN)" in code)
    check("放行返回 DOOR_OPEN", "return PathNodeType.DOOR_OPEN;" in code)
    check("开关字段默认放行", "private boolean openFenceGate = true;" in code)
    check("setter 存在", "public void setOpenFenceGate(boolean openFenceGate)" in code)

    check("覆写 init 刷新家园缓存", "public void init(IBlockAccess world, EntityLiving entity)" in code)
    check("只在家模式启用", "maid.isHomeModeEnable()" in code)
    check("ORIGIN 视为不限制", "BlockPos.ORIGIN.equals(center)" in code)
    check("自身在范围内才设边界", "if (!MaidPerception.withinHome(maid, self)) return;" in code)
    check("范围外返回 BLOCKED", "return PathNodeType.BLOCKED;" in code)

    # 旧能力：危险方块改判 DAMAGE_OTHER，不能被这一轮覆盖掉
    check("危险方块判定仍在", "MaidMovement.isHazard(state)" in code)
    check("危险格返回 DAMAGE_OTHER", "return PathNodeType.DAMAGE_OTHER;" in code)
    check("只升级 OPEN/WALKABLE", "type != PathNodeType.OPEN && type != PathNodeType.WALKABLE" in code)


def group_reach():
    print("[C] MaidReachability")
    src = REACH.read_text(encoding="utf-8")
    code = strip_comments(src)

    check("优先取导航器配置", "maid.getNavigator() instanceof MaidPathNavigate nav" in code)
    check("退化为默认处理器", ": new MaidWalkNodeProcessor();" in code)
    check("init 后取起点", "start = this.processor.getStart();" in code)
    check("起点入 visited 与队列", "this.visited.add(key(start.x, start.y, start.z));" in code)
    check("起点为空直接 finished", "this.finished = true;" in code)
    check("isUsable 以 origin 为准", "return this.origin != null;" in code)
    # build168 修复边界漏判：不再对 pos 提前 inBounds 剪枝，改为 pos / pos.up() 任一在界内即继续 BFS
    check("canReach 不提前拒绝 pos.up() 在界内的情况",
          "if (!inBounds(pos.getX(), pos.getY(), pos.getZ())) return false;" not in code
          and "keyUp" in code)
    check("目标自身或其上一格", "this.visited.contains(keyUp)" in code)
    check("probePos 向下最多 12 格", "for (int d = 1; d <= 12; d++)" in code)


def group_maid():
    print("[D] EntityMaid.applyOpenDoor")
    src = MAID.read_text(encoding="utf-8")
    code = strip_comments(src)
    start = code.find("private void applyOpenDoor(com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26 settings)")
    body = code[start:start + 700]
    # build168 修复关门误伤：setEnterDoors 恒 true，不再随 open 下发 false
    check("setEnterDoors 恒 true（关门不误伤已开的门）",
          "ground.setEnterDoors(true);" in body)
    check("setBreakDoors 由 openDoor 配置下发", "ground.setBreakDoors(settings.openDoor());" in body)
    check("栅栏门由独立 FENCE_GATE 配置位下发",
          "maidNav.setOpenFenceGate(settings.enabled(" in body
          and "MaidConfigData26.Flag.FENCE_GATE" in body)
    check("仍只对 PathNavigateGround 生效", "instanceof net.minecraft.pathfinding.PathNavigateGround" in body)


def group_tasks():
    print("[E] 任务执行器接入可达性")
    for label, fname in TASK_FILES.items():
        p = PKG / "entity/task" / fname
        src = p.read_text(encoding="utf-8")
        code = strip_comments(src)
        ok = ("MaidReachability.nearest(" in code or "MaidReachability.nearestEntity(" in code
              or "MaidReachability.around(" in code)
        check(f"{label}（{fname}）", ok)
        if ok:
            # 反向断言：旧的距离取最近不能残留
            check(f"{label}：不再只按距离取最近",
                  "double bestDist = Double.MAX_VALUE;" not in code)


def group_perception():
    print("[F] 感知层拾取（MaidPerception.findPickup）")
    src = PERCEPTION.read_text(encoding="utf-8")
    code = strip_comments(src)
    start = code.find("private net.minecraft.entity.Entity findPickup(EntityMaid maid)")
    check("findPickup 存在", start >= 0)
    if start < 0:
        return
    end = code.find("private static", start + 10)
    body = code[start:end if end > start else len(code)]

    check("候选收集成列表（不再一边扫一边取最近）",
          "List<net.minecraft.entity.Entity> candidates = new ArrayList<>();" in body)
    check("服务端走 BFS 可达性", "MaidReachability.nearestEntity(maid, candidates, radius, 4)" in body)
    check("旧的距离取最近已删除", "double bestDist = Double.MAX_VALUE;" not in body)

    i_sort = body.find("candidates.sort(")
    i_near = body.find("net.minecraft.entity.Entity nearest = candidates.get(0);")
    i_near_short = body.find("maid.getDistanceSq(nearest) <= 2.25D")
    i_client = body.find("if (maid.world.isRemote) return nearest;")
    i_bfs = body.find("MaidReachability.nearestEntity(")
    check("先按距离排序", i_sort >= 0)
    check("取最近候选", i_near > i_sort >= 0)
    # 顺序契约：短路必须都在 BFS 之前，否则等于没短路
    check("脚边短路在 BFS 之前", 0 <= i_near_short < i_bfs)
    check("客户端分流在 BFS 之前", 0 <= i_client < i_bfs)
    check("最后才跑 BFS", i_bfs > i_client >= 0)


def main():
    print("=== 寻路层契约校验 (build 145) ===")
    group_nav()
    group_node()
    group_reach()
    group_maid()
    group_tasks()
    group_perception()
    print("")
    print(f"VERDICT  PASS={PASS} FAIL={FAIL}")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
