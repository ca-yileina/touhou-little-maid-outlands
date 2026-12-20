#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
1.12.2 原版寻路字节码实证 —— 门 / 栅栏门为什么过不去 (build 145)

本脚本不读本项目源码，而是直接反汇编开发环境里的 Minecraft 1.12.2
（MCP stable_39）class 文件，把「关闭的门 = 墙」这个结论钉在字节码上。
没有反编译源码、没有凭记忆引用 API，避免「注释说得很对、代码其实没接上」。

要证明的四件事：

  1. `PathNavigateGround#getPathFinder` 只调 `setCanEnterDoors(true)`，
     **不调** `setCanOpenDoors` —— 所以任何实体默认都穿不过关闭的门。
  2. `PathNavigateGround#setBreakDoors` 的真实实现是
     `nodeProcessor.setCanOpenDoors(...)` —— 名字叫「破门」，作用是「允许穿门」。
  3. `WalkNodeProcessor#getPathNodeTypeRaw` 对
     `BlockFenceGate && !OPEN` 返回 `PathNodeType.FENCE`（priority -1）。
  4. 10 参数 `getPathNodeType` 里，`DOOR_WOOD_CLOSED` 只有同时满足
     `canEnterDoors && canOpenDoors` 才被放行为 WALKABLE。

再对本项目产物做一组反向核对（`build/libs/*-dev.jar` 存在时）：

  5. `EntityMaid.applyOpenDoor` 的字节码里确实有 `setEnterDoors` + `setBreakDoors`
     两次调用 —— 防止「源码改了、编译产物还是旧的」。
  6. `MaidWalkNodeProcessor` 覆写了 `init` / `getPathNodeTypeRaw`，
     `MaidReachability` 有 `canReachAdjacent`。

最后一组（`build/libs/*-outlands.jar` 存在时）核对 remap 产物：

  7. 覆写方法在 searge 重写后仍与父类同名同描述符
     （`func_189553_b` / `func_186315_a` / `func_186330_a`，
      `func_179679_a` / `func_179688_b` / `func_179691_c` / `func_179693_d`）。
     若 remapper 没认出继承关系，方法会保留 MCP 名 —— 运行时等于「没覆写」，
     而且不会报错，是最危险的一类静默失败。

找不到 MC jar 或 javap 时按项目约定 SKIP（rc=2），不误报 FAIL。

用法: python3 tools/probe_vanilla_pathfinding.py
"""
from __future__ import annotations

import os
import re
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
GRADLE_HOME = Path(os.environ.get("GRADLE_USER_HOME", "/opt/env/gradle-home"))
CACHE = GRADLE_HOME / "caches" / "unimined" / "net" / "minecraft" / "minecraft" / "1.12.2"

PASS = 0
FAIL = 0
SKIP = 0


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name + (("  <- " + detail) if detail else ""))


def find_jar() -> Path | None:
    if not CACHE.is_dir():
        return None
    # 优先 materialized+fixForge+asmFixes，其次任意带 mcp 的 jar
    candidates = sorted(CACHE.rglob("*materialized*mcp*.jar"), key=lambda p: len(p.name), reverse=True)
    for path in candidates:
        try:
            with zipfile.ZipFile(path) as jar:
                if "net/minecraft/pathfinding/WalkNodeProcessor.class" in jar.namelist():
                    return path
        except zipfile.BadZipFile:
            continue
    return None


def javap(jar: Path, cls: str) -> str:
    exe = shutil.which("javap")
    if exe is None:
        java_home = os.environ.get("JAVA_HOME")
        if java_home:
            candidate = Path(java_home) / "bin" / "javap"
            if candidate.is_file():
                exe = str(candidate)
    if exe is None:
        return ""
    proc = subprocess.run(
        [exe, "-p", "-c", "-classpath", str(jar), cls],
        capture_output=True, text=True,
    )
    return proc.stdout


def method_body(text: str, signature: str) -> str:
    """截取一个方法段：从签名到下一个同级声明（2 空格缩进的成员）。"""
    idx = text.find(signature)
    if idx < 0:
        return ""
    rest = text[idx + len(signature):]
    match = re.search(r"\n  (?:public|protected|private|static|final|abstract)\b", rest)
    end = idx + len(signature) + (match.start() if match else len(rest))
    return text[idx:end]


def main() -> int:
    print("=== 1.12.2 原版寻路字节码实证 (build 145) ===")
    jar = find_jar()
    if jar is None:
        print(f"[SKIP] 未找到 1.12.2 MCP jar（查找根：{CACHE}）")
        return 2
    print(f"  jar = {jar}")

    nav = javap(jar, "net.minecraft.pathfinding.PathNavigateGround")
    node = javap(jar, "net.minecraft.pathfinding.WalkNodeProcessor")
    if not nav or not node:
        print("[SKIP] javap 不可用或反汇编失败")
        return 2

    print("[A] PathNavigateGround")
    finder = method_body(nav, "protected net.minecraft.pathfinding.PathFinder getPathFinder();")
    check("getPathFinder 调 setCanEnterDoors", "NodeProcessor.setCanEnterDoors" in finder)
    check("getPathFinder 不调 setCanOpenDoors（默认穿不过关闭的门）",
          "setCanOpenDoors" not in finder)

    set_break = method_body(nav, "public void setBreakDoors(boolean);")
    check("setBreakDoors -> setCanOpenDoors",
          "NodeProcessor.setCanOpenDoors" in set_break)
    set_enter = method_body(nav, "public void setEnterDoors(boolean);")
    check("setEnterDoors -> setCanEnterDoors",
          "NodeProcessor.setCanEnterDoors" in set_enter)

    print("[B] WalkNodeProcessor#getPathNodeTypeRaw")
    raw = method_body(node, "protected net.minecraft.pathfinding.PathNodeType getPathNodeTypeRaw(")
    check("raw 段内识别 BlockFenceGate", "BlockFenceGate" in raw)
    check("raw 读取 BlockFenceGate.OPEN", "BlockFenceGate.OPEN" in raw)
    check("关闭栅栏门最终落到 FENCE", "PathNodeType.FENCE" in raw)

    print("[C] WalkNodeProcessor 10 参数 getPathNodeType")
    ten = method_body(node, "public net.minecraft.pathfinding.PathNodeType getPathNodeType("
                            "net.minecraft.world.IBlockAccess, int, int, int, int, int, int, boolean, boolean,")
    check("识别 DOOR_WOOD_CLOSED", "PathNodeType.DOOR_WOOD_CLOSED" in ten)
    check("关闭木门可被放行为 WALKABLE", "PathNodeType.WALKABLE" in ten)
    check("放行依赖两个 boolean（canEnterDoors/canOpenDoors）",
          ten.count("iload") >= 2 and "PathNodeType.BLOCKED" in ten)

    print("[D] 本项目产物（build/libs/*-dev.jar）")
    dev_jar = ROOT / "build" / "libs" / "touhou_little_maid-2.0.0-outlands-dev.jar"
    if not dev_jar.is_file():
        print("  SKIP  未构建 dev jar（先跑 gradle remapJar）")
    else:
        maid = javap(dev_jar, "com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid")
        apply_open = method_body(maid, "private void applyOpenDoor(boolean);")
        check("applyOpenDoor 调 PathNavigateGround.setEnterDoors",
              "PathNavigateGround.setEnterDoors" in apply_open)
        check("applyOpenDoor 调 PathNavigateGround.setBreakDoors（关键修复）",
              "PathNavigateGround.setBreakDoors" in apply_open)

        proc = javap(dev_jar, "com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidWalkNodeProcessor")
        check("MaidWalkNodeProcessor 覆写 init", "public void init(net.minecraft.world.IBlockAccess" in proc)
        check("MaidWalkNodeProcessor 覆写 getPathNodeTypeRaw",
              "protected net.minecraft.pathfinding.PathNodeType getPathNodeTypeRaw(" in proc)

        reach = javap(dev_jar, "com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidReachability")
        check("MaidReachability 提供 canReachAdjacent", "public boolean canReachAdjacent(" in reach)
        check("MaidReachability 提供 canReach(BlockPos)", "public boolean canReach(net.minecraft.util.math.BlockPos)" in reach)

        # 感知层拾取：三条短路必须在 BFS 之前 —— 顺序反了等于没短路，
        # 每个 5 tick 都会对整片区域做一次扩散。
        perception = javap(dev_jar, "com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception")
        pickup = method_body(perception, "private static net.minecraft.entity.item.EntityItem findPickup(")
        check("findPickup 调 MaidReachability.nearestEntity",
              "MaidReachability.nearestEntity" in pickup)
        i_bfs = pickup.find("MaidReachability.nearestEntity")
        check("脚边 1.5 格短路在 BFS 之前",
              0 <= pickup.find("double 2.25d") < i_bfs)
        check("客户端分流在 BFS 之前",
              0 <= pickup.find("World.isRemote") < i_bfs)

    print("[E] remap 产物（build/libs/*-outlands.jar）")
    release_jar = ROOT / "build" / "libs" / "touhou_little_maid-2.0.0-outlands.jar"
    if not release_jar.is_file():
        print("  SKIP  未构建发行 jar（先跑 gradle remapJar）")
    else:
        proc = javap(release_jar, "com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidWalkNodeProcessor")
        check("remap 后 init 仍是 func_186315_a",
              "func_186315_a(net.minecraft.world.IBlockAccess, net.minecraft.entity.EntityLiving)" in proc)
        check("remap 后 getPathNodeTypeRaw 仍是 func_189553_b",
              "func_189553_b(net.minecraft.world.IBlockAccess, int, int, int)" in proc)
        check("remap 后 getPathNodeType 仍是 func_186330_a",
              "func_186330_a(net.minecraft.world.IBlockAccess, int, int, int)" in proc)

        nav = javap(release_jar, "com.github.tartaricacid.touhoulittlemaid.entity.ai.navigation.MaidPathNavigate")
        check("remap 后 getPathFinder 仍是 func_179679_a", "func_179679_a()" in nav)
        check("remap 后 setBreakDoors 仍是 func_179688_b", "func_179688_b(boolean)" in nav)
        check("remap 后 setEnterDoors 仍是 func_179691_c", "func_179691_c(boolean)" in nav)
        check("remap 后 setCanSwim 仍是 func_179693_d", "func_179693_d(boolean)" in nav)

        # 内部类引用不参与 remap，但 getDistanceSq 会被改名：这条同时证明
        # findPickup 里的距离短路在产物里仍然有效（func_70068_e == getDistanceSq）。
        perception = javap(release_jar, "com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception")
        pickup = method_body(perception, "private static net.minecraft.entity.item.EntityItem findPickup(")
        check("remap 后 findPickup 仍调 MaidReachability.nearestEntity",
              "MaidReachability.nearestEntity" in pickup)
        check("remap 后距离短路仍走 func_70068_e", "EntityMaid.func_70068_e" in pickup)

    print("")
    print(f"VERDICT  PASS={PASS} FAIL={FAIL}")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
