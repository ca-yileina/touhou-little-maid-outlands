#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
v73 寻路回归校验（可复现，只读源码 + 纯 Python 行为仿真）。

两部分：
  A. 源码契约：确认 v73 的接线真实存在，且旧调用点已统一到兜底入口。
  B. 行为仿真：用【从源码解析出来的真实常量】驱动一个简化 1.12.2 A*，
     对比「修复前（原版默认）」与「修复后（v73）」在同场景下的走法。

仿真不是自证预言：WATER 代价、stepHeight、canSwim、危险格类型全部从
Java 源码里读出来再喂给模型。若有人把 WATER 改回 8.0F，场景一会重新
变成「绕行/进水停摆」，脚本就会 FAIL。

运行： python3 tools/verify_navigation.py    （退出码 0 = 全绿）
"""
import re
import sys
import heapq
import shutil
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src" / "main" / "java" / "com" / "github" / "tartaricacid" / "touhoulittlemaid"
NAV = SRC / "entity" / "ai" / "navigation"

PASS = 0
FAIL = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print(f"  [OK]   {name}")
    else:
        FAIL += 1
        print(f"  [FAIL] {name}" + (f"  <- {detail}" if detail else ""))


def method_body(source, signature):
    """按大括号配对切出方法体（含签名行）。找不到签名返回 None。

    源码里的注释含 {} 会干扰，所以先剥掉行注释与注释块再切片；
    字符串字面量在本文件关注的方法里不含大括号，不做处理。
    """
    stripped = re.sub(r"/\*.*?\*/", "", source, flags=re.S)
    stripped = re.sub(r"//[^\n]*", "", stripped)
    at = stripped.find(signature)
    if at < 0:
        return None
    open_at = stripped.find("{", at)
    if open_at < 0:
        return None
    depth = 0
    for i in range(open_at, len(stripped)):
        if stripped[i] == "{":
            depth += 1
        elif stripped[i] == "}":
            depth -= 1
            if depth == 0:
                return stripped[open_at:i + 1]
    return None


def read(p):
    return p.read_text(encoding="utf-8", errors="replace")


def build_files():
    return {
        "maid": read(SRC / "entity" / "EntityMaid.java"),
        "nav": read(NAV / "MaidPathNavigate.java"),
        "proc": read(NAV / "MaidWalkNodeProcessor.java"),
        "move": read(SRC / "entity" / "ai" / "MaidMovement.java"),
        "goals": read(SRC / "entity" / "ai" / "MaidGoals.java"),
        "doors": read(SRC / "entity" / "ai" / "MaidDoors.java"),
    }


# ---------------------------------------------------------------- A. 契约
def part_a(f):
    print("\n[A] 源码契约检查")
    check("EntityMaid 覆盖 createNavigator 且返回 MaidPathNavigate",
          re.search(r"protected\s+PathNavigate\s+createNavigator\s*\([^)]*\)\s*\{[^}]*new\s+MaidPathNavigate", f["maid"], re.S) is not None)
    check("EntityMaid 导入 MaidPathNavigate / PathNavigate / PathNodeType",
          all(x in f["maid"] for x in ("import com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidPathNavigate;",
                                        "import net.minecraft.pathfinding.PathNavigate;",
                                        "import net.minecraft.pathfinding.PathNodeType;")))
    check("MaidPathNavigate 继承 PathNavigateGround 并替换 nodeProcessor",
          "extends PathNavigateGround" in f["nav"] and "new MaidWalkNodeProcessor()" in f["nav"]
          and re.search(r"return\s+new\s+PathFinder\s*\(", f["nav"]) is not None)
    check("MaidPathNavigate 构造与 getPathFinder 均开 canSwim",
          len(re.findall(r"setCanSwim\s*\(\s*true\s*\)", f["nav"])) >= 2)
    check("MaidWalkNodeProcessor 继承 WalkNodeProcessor 并覆盖 4 参数判定",
          "extends WalkNodeProcessor" in f["proc"]
          and re.search(r"public\s+PathNodeType\s+getPathNodeType\s*\(\s*IBlockAccess", f["proc"]) is not None)
    check("危险格改判 DAMAGE_OTHER 且复用 MaidMovement.isHazard",
          "PathNodeType.DAMAGE_OTHER" in f["proc"] and "MaidMovement.isHazard" in f["proc"])
    check("只升级 OPEN/WALKABLE，不动门/栅栏语义",
          "type != PathNodeType.OPEN && type != PathNodeType.WALKABLE" in f["proc"])
    check("开门配置的 instanceof PathNavigateGround 仍兼容（子类）",
          "instanceof net.minecraft.pathfinding.PathNavigateGround" in f["maid"])
    # build176：moveTo 的方法体里多了「零进展自停」分支（含 {} 嵌套），
    # 旧的 [^}]* 连写正则会被第一个右花括号截断。这里改成真正的方法体切片 +
    # 顺序断言，判据比原来更强：不仅要求「先寻路后直走」，还要求直走被
    # stopDirectMove / DIRECT_STUCK_TICKS 保护，不能是无条件推送。
    # r16：moveTo 拆成「家模式围栏」+ moveToUnchecked（寻路 / 直走兜底）；
    # 引爆规避走不受围栏约束的 moveToEscape（守家女仆不能被拦在杀伤圈里），
    # 两个入口共用同一段兜底，下面的顺序 / 自停断言落在 moveToUnchecked 上。
    move_body = method_body(f["move"], "public static boolean moveTo(")
    unchecked_body = method_body(f["move"], "private static boolean moveToUnchecked(")
    escape_body = method_body(f["move"], "public static boolean moveToEscape(")
    check("MaidMovement.moveTo / moveToUnchecked / moveToEscape 方法体可定位",
          move_body is not None and unchecked_body is not None and escape_body is not None,
          "找不到 moveTo / moveToUnchecked / moveToEscape 方法体")
    move_body = move_body or ""
    unchecked_body = unchecked_body or ""
    escape_body = escape_body or ""
    check("moveTo 保留家模式围栏（指向家园外的目标直接拒绝），寻路只委托给 moveToUnchecked",
          "isHomeModeEnable()" in move_body
          and "return moveToUnchecked(maid, x, y, z, speed);" in move_body
          and "tryMoveToXYZ" not in move_body)
    check("moveToEscape 只给保命反射用：家园外落点直走跨栏在前，moveToUnchecked 寻路/直走兜底在后",
          "walkDirectlyTowards(maid, x, y, z, speed);" in escape_body
          and "return moveToUnchecked(maid, x, y, z, speed);" in escape_body
          and escape_body.index("walkDirectlyTowards(maid, x, y, z, speed);") < escape_body.index("return moveToUnchecked(")
          and "tryMoveToXYZ" not in escape_body)
    move_body = unchecked_body
    check("MaidMovement.moveTo 先寻路、失败才直走",
          "tryMoveToXYZ" in move_body
          and "walkDirectlyTowards" in move_body
          and move_body.index("tryMoveToXYZ") < move_body.index("walkDirectlyTowards"))
    check("直走兜底受零进展自停保护（不能无条件顶墙）",
          "shouldStopOnNoProgress" in move_body
          and "stopDirectMove" in move_body
          and "DIRECT_STUCK_TICKS" in f["move"])
    check("A* 成功时清空直走观测，避免旧窗口延续到下一次寻路",
          "clearDirectState(maid)" in move_body)
    move_call_count = len(re.findall(r"\bmoveTo(?:Escape)?\s*\(\s*maid\s*,", f["move"]))
    # r53：撤离失败兜底直接用 walkDirectlyTowards，避免普通 A* 截断导致回到爆炸圈；
    # 统一导航入口计数从历史 7 处调整为 6，正常日常落点仍必须经 moveTo / moveToEscape。
    check("普通落点经统一导航；优先选经爆炸圈检查的直走，最后才走保命兜底",
          move_call_count == 5 and "fallbackBlasts.routeSafe" in f["move"]
          and "escapeRouteSafe" in f["move"]
          and "walkDirectlyTowards(maid, maid.posX + away.x" in f["move"],
          f"普通统一入口 {move_call_count} 处")
    # v119 起新增 HomeMealGoal（优先级 19，对齐 26.1 MaidHomeMealTask），
    # build257 起 PICKUP 也改走 MaidMovement.moveTo（目标可能是经验球/箭/P 点，
    # 不是 EntityLivingBase，无法用 tryMoveToEntityLiving），目标层 5 处。
    goal_move_calls = len(re.findall(r"MaidMovement\.moveTo\s*\(", f["goals"]))
    check("MaidGoals 的 HOME/STEAL/HOME_MEAL/WANDER/PICKUP 改用 MaidMovement.moveTo",
          goal_move_calls == 5, f"实际 {goal_move_calls} 处（应为 5，含 HomeMealGoal 与 PICKUP）")
    move_internal = len(re.findall(r"getNavigator\(\)\.tryMoveToXYZ", f["move"]))
    goals_raw = len(re.findall(r"getNavigator\(\)\.tryMoveToXYZ", f["goals"]))
    check("移动层仅统一入口保留 1 次 tryMoveToXYZ，目标层 0 残留",
          move_internal == 1 and goals_raw == 0,
          f"move={move_internal} goals={goals_raw}")
    check("MaidMovement 类注释已同步 v73，不与代码矛盾", "v73" in f["move"])


# ------------------------------------------------- 从源码解析真实常量
def parse_constants(f):
    w = re.search(r"setPathPriority\s*\(\s*PathNodeType\.WATER\s*,\s*([\d.]+)[fF]?\s*\)", f["maid"])
    s = re.search(r"stepHeight\s*=\s*([\d.]+)[fF]?\s*;", f["maid"])
    return {
        "water_cost": float(w.group(1)) if w else None,
        "step_height": float(s.group(1)) if s else None,
        "can_swim": "setCanSwim(true)" in f["nav"],
        "hazard_blocked": "PathNodeType.DAMAGE_OTHER" in f["proc"],
    }


def mc_water_default_from_jar():
    """可选：反编译 MC jar 读 WATER 默认 priority，证明 8.0F 不是编的。"""
    javap = shutil.which("javap") or "/opt/jdk25/bin/javap"
    if not Path(javap).exists():
        return None
    cands = list(Path("/root/.gradle/caches/unimined/maven/net/minecraft").rglob("minecraft-outlands-*.jar"))
    for jar in cands[:3]:
        try:
            out = subprocess.run([javap, "-c", "-p", "-classpath", str(jar),
                                  "net.minecraft.pathfinding.PathNodeType"],
                                 capture_output=True, text=True, timeout=30).stdout
            # javap 输出形如： "// String WATER" ... "// float 8.0f"
            m = re.search(r"//\s*String\s+WATER\b.*?//\s*float\s+([\d.]+)f", out, re.S)
            if m:
                return float(m.group(1))
        except Exception:
            pass
    return None


# ---------------------------------------------------------------- B. 仿真
W, H = 14, 5
LAND, WATER, LAVA, HAZARD, STEP = ".", "~", "L", "!", "^"


def grid_scenario(kind):
    g = [[LAND for _ in range(W)] for _ in range(H)]
    if kind == "water":
        # x=5..9 整列是水（唯一的横向通路），没有绕行余地
        for x in range(5, 10):
            for y in range(H):
                g[y][x] = WATER
    elif kind == "step":
        # x=6 整列是 1 格高台阶：A* 会生成 y+1 节点，物理能否上去看 stepHeight
        for y in range(H):
            g[y][6] = STEP
    elif kind == "hazard":
        # 直线捷径 x=2..11,y=2 穿过岩浆块（危险），上下各有一条干净绕行路
        for x in range(2, 12):
            g[2][x] = HAZARD
    return g


def node_cost(cell, cfg, after):
    """该格的额外代价；返回 None 表示不可通行。"""
    if cell == LAND:
        return 0.0
    if cell == WATER:
        return cfg["water_cost"] if after else 8.0  # 8.0 = 1.12.2 默认（javap 实读）
    if cell == LAVA:
        return None  # 原版 LAVA priority=-1，A* 直接排除
    if cell == HAZARD:
        # 原版 MAGMA=WALKABLE / FIRE=OPEN（代价 0）；v73 改判 DAMAGE_OTHER(-1)
        return None if (after and cfg["hazard_blocked"]) else 0.0
    if cell == STEP:
        return 0.0
    return 0.0


def dijkstra(g, cfg, after):
    """简化 1.12.2 A*：4 邻接，代价 = 1 + node_cost；返回 (路径, 总代价)。"""
    # 坐标统一为 (x, y)：起点左端 (0,2)，终点右端 (W-1,2)
    start, goal = (0, 2), (W - 1, 2)
    dist = {start: 0.0}
    prev = {}
    pq = [(0.0, start)]
    while pq:
        d, (x, y) = heapq.heappop(pq)
        if d != dist.get((x, y)):
            continue
        if (x, y) == goal:
            break
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nx, ny = x + dx, y + dy
            if not (0 <= nx < W and 0 <= ny < H):
                continue
            c = node_cost(g[ny][nx], cfg, after)
            if c is None:
                continue
            nd = d + 1.0 + c
            if nd < dist.get((nx, ny), float("inf")):
                dist[(nx, ny)] = nd
                prev[(nx, ny)] = (x, y)
                heapq.heappush(pq, (nd, (nx, ny)))
    if goal not in dist:
        return None, float("inf")
    path, cur = [], goal
    while cur != start:
        path.append(cur)
        cur = prev[cur]
    path.append(start)
    path.reverse()
    return path, dist[goal]


def walk(path, g, cfg, after):
    """沿路径推进：返回 (是否到达, 停摆原因, 经过的格子类型集合)。"""
    seen = set()
    for i, (x, y) in enumerate(path):
        cell = g[y][x]
        seen.add(cell)
        if cell == WATER and not (after and cfg["can_swim"]):
            # 原版 canNavigate(): !onGround && !canSwim -> false，寻路整个停摆
            return False, "进水后 canNavigate()=false 停摆", seen
        if cell == STEP and not (after and cfg["step_height"] is not None and cfg["step_height"] >= 1.0):
            # A* 有 y+1 节点，但 stepHeight 0.6 物理上迈不上 1 格整方块
            return False, "跳节点存在但 stepHeight<1.0 卡在障碍前", seen
        if cell == HAZARD and (after and cfg["hazard_blocked"]):
            return False, "路径不应经过危险格", seen
    return True, "", seen


def part_b(f, cfg):
    print("\n[B] 行为仿真（常量取自源码，修复前 = 1.12.2 原版默认）")
    print(f"  解析到的 v73 常量: WATER代价={cfg['water_cost']}  "
          f"stepHeight={cfg['step_height']}  canSwim={cfg['can_swim']}  "
          f"危险格阻断={cfg['hazard_blocked']}")

    check("WATER 代价已从原版 8.0F 降到 0（对齐上游 setPathfindingMalus）",
          cfg["water_cost"] is not None and cfg["water_cost"] == 0.0,
          f"读到 {cfg['water_cost']}")
    check("stepHeight 提到 1.0F（让 A* 的 y+1 节点物理可达）",
          cfg["step_height"] is not None and cfg["step_height"] >= 1.0)
    check("canSwim 已开启（水中 canNavigate 不再停摆）", cfg["can_swim"])
    check("危险格已改判为不可通行", cfg["hazard_blocked"])

    mc = mc_water_default_from_jar()
    if mc is not None:
        check(f"MC jar 反汇编确认 WATER 默认 = 8.0F（实读 {mc}）", abs(mc - 8.0) < 0.01)
    else:
        print("  [skip] 未找到 MC jar / javap，WATER 默认 8.0F 采用已记录的反汇编值")

    # 场景 1：跨水
    g = grid_scenario("water")
    p0, d0 = dijkstra(g, cfg, False)
    p1, d1 = dijkstra(g, cfg, True)
    a0, r0, s0 = walk(p0, g, cfg, False) if p0 else (False, "A* 无路径", set())
    a1, r1, s1 = walk(p1, g, cfg, True) if p1 else (False, "A* 无路径", set())
    print(f"  · 跨水场景    修复前: 到达={a0} 代价={d0:.1f} ({r0})")
    print(f"                修复后: 到达={a1} 代价={d1:.1f} 经过水={WATER in s1}")
    check("修复前女仆进水后卡住（玩家可见的『不跨水』）", not a0 and "停摆" in r0)
    check("修复后成功横穿水域且经过水格", a1 and WATER in s1)
    check("修复后跨水路径总代价显著下降", d1 < d0)

    # 场景 2：跳 1 格
    g = grid_scenario("step")
    p0, _ = dijkstra(g, cfg, False)
    p1, _ = dijkstra(g, cfg, True)
    a0, r0, _ = walk(p0, g, cfg, False) if p0 else (False, "A* 无路径", set())
    a1, r1, _ = walk(p1, g, cfg, True) if p1 else (False, "A* 无路径", set())
    print(f"  · 跳1格场景   修复前: 到达={a0} ({r0})")
    print(f"                修复后: 到达={a1}")
    check("修复前 A* 有路但物理卡在 1 格障碍前", p0 is not None and not a0 and "stepHeight" in r0)
    check("修复后能迈过 1 格障碍", a1)

    # 场景 3：危险绕行
    g = grid_scenario("hazard")
    p0, d0 = dijkstra(g, cfg, False)
    p1, d1 = dijkstra(g, cfg, True)
    a0, _, s0 = walk(p0, g, cfg, False) if p0 else (False, "A* 无路径", set())
    a1, _, s1 = walk(p1, g, cfg, True) if p1 else (False, "A* 无路径", set())
    print(f"  · 危险绕行    修复前: 经过危险格={HAZARD in s0} 代价={d0:.1f}")
    print(f"                修复后: 经过危险格={HAZARD in s1} 代价={d1:.1f}")
    check("修复前 A* 会抄岩浆块近路", HAZARD in s0)
    check("修复后路径完全避开危险格仍能到达", a1 and HAZARD not in s1)
    check("绕行代价高于原来的危险近路（说明确实绕了）", d1 > d0)

    # 兜底入口仿真
    check("寻路失败时 moveTo 会退化成直走（源码契约）",
          "walkDirectlyTowards(maid, x, y, z, speed)" in f["move"])


def main():
    print("=" * 68)
    print(" v73 寻路回归校验 · 源码契约 + 行为仿真")
    print("=" * 68)
    need = [NAV / "MaidPathNavigate.java", NAV / "MaidWalkNodeProcessor.java",
            SRC / "entity" / "EntityMaid.java", SRC / "entity" / "ai" / "MaidMovement.java"]
    missing = [str(p) for p in need if not p.exists()]
    if missing:
        print("缺少文件:", missing)
        sys.exit(2)
    f = build_files()
    part_a(f)
    part_b(f, parse_constants(f))
    print("-" * 68)
    print(f" 合计: {PASS} 通过 / {FAIL} 失败")
    print("=" * 68)
    sys.exit(1 if FAIL else 0)


if __name__ == "__main__":
    main()
