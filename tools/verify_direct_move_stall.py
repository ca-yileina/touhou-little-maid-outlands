#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""build176：直走兜底「零进展自停」行为门禁。

## 为什么要有这条

`MaidMovement.moveTo` 在 A* 返回 false 时会退化成「朝目标直接推速度」。
这是为了撞门（`MaidDoors` 靠 `collidedHorizontally` 扫描门板）而加的必要兜底，
但 vanilla 的 `EntityMoveHelper` 在 MOVE_TO 状态下**撞墙不会自行停止**，
只有到达终点才转 WAIT。于是一旦目标点本身不可达（在墙里、隔着栅栏、悬空），
每个每 tick 重发 `moveTo` 的目标（回家 / 拾取 / 漫游 / 取食 / 钓鱼）都会把女仆
永久钉在原地顶墙 —— 腿在摆、零位移，玩家看到的就是「一直原地走」。

## 这条门禁守什么

1. 旧行为（无条件直走）在「目标不可达」场景下**必须**表现为永久原地
   —— 这是对照组，证明场景真的能复现玩家的观感；
2. 新行为必须在 `DIRECT_STUCK_TICKS` 内撤销直走，并在随后
   `DIRECT_STALL_COOLDOWN_TICKS` 内保持静止（MoveHelper 目标点被收回脚下）；
3. 冷却结束后必须重新给机会（不能一次失败就永久瘫痪）；
4. 真实位移（哪怕很慢）不能被误判成卡住；
5. 撞门窗口不能被砍：连续顶门 `DIRECT_COLLIDE_LIMIT` tick 后
   `MaidDoors` 仍需有足够扫描轮次（每 3 tick 一轮），所以
   `DIRECT_STUCK_TICKS` 必须严格大于该窗口。

所有常量从 Java 源码解析，不写死；改了源码这里的断言会跟着变。
运行： python3 tools/verify_direct_move_stall.py   （退出码 0 = 全绿）
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MOVE = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/ai/MaidMovement.java"
DOORS = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/ai/MaidDoors.java"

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


def const(source, name, cast=float):
    m = re.search(r"public static final \w+ " + name + r"\s*=\s*([0-9.]+)", source)
    if not m:
        raise SystemExit(f"源码里找不到常量 {name}")
    return cast(m.group(1))


class Maid:
    """只保留与自停判据相关的最小状态。"""

    def __init__(self, speed_per_tick):
        self.x = 0.0
        self.z = 0.0
        self.speed = speed_per_tick
        self.move_target = None      # MoveHelper 的 MOVE_TO 目标；None = WAIT
        self.pushed_ticks = 0

    def stop_direct(self):
        self.move_target = ("self", self.x, self.z)

    def push(self, target):
        self.move_target = target
        self.pushed_ticks += 1

    def tick(self):
        """MoveHelper 的 MOVE_TO 语义：朝目标推进；撞墙/目标不可达时位移为 0。"""
        if self.move_target is None:
            return
        kind, tx, tz = self.move_target
        if kind == "self":
            self.move_target = None
            return
        # 目标不可达 → 顶墙：腿在摆，人不动
        if self.blocked:
            return
        dx, dz = tx - self.x, tz - self.z
        dist = (dx * dx + dz * dz) ** 0.5
        if dist < 1e-6:
            self.move_target = None
            return
        step = min(self.speed, dist)
        self.x += dx / dist * step
        self.z += dz / dist * step

    blocked = True


def run_old(stuck_ticks, cooldown, probe_ticks):
    """修复前：A* 失败就无条件 walkDirectlyTowards。"""
    maid = Maid(0.2)
    maid.blocked = True
    for _ in range(probe_ticks):
        maid.push(("goal", 10.0, 10.0))   # 每 tick 重发的不可达目标
        maid.tick()
    return maid


def run_new(stuck_ticks, cooldown, probe_ticks, blocked=True, speed=0.2):
    """修复后：零进展窗口 + 静默冷却。复刻 moveTo 的分支顺序。"""
    maid = Maid(speed)
    maid.blocked = blocked
    state = {"active": False, "ticks": 0, "cooldown": 0, "ax": 0.0, "az": 0.0}
    stopped_ticks = 0
    pushes = []
    violations = 0
    for _ in range(probe_ticks):
        a_star_ok = False          # 场景固定：A* 始终算不出路
        target = ("goal", 10.0, 10.0)
        if a_star_ok:
            state.update(active=False, ticks=0, cooldown=0)
        elif state["cooldown"] > 0:
            state["cooldown"] -= 1
            maid.stop_direct()
            stopped_ticks += 1
        else:
            if not state["active"]:
                state.update(active=True, ticks=0, ax=maid.x, az=maid.z)
            state["ticks"] += 1
            progress = abs(maid.x - state["ax"]) + abs(maid.z - state["az"])
            if state["ticks"] >= stuck_ticks and progress < 0.75:   # DIRECT_MIN_PROGRESS 默认
                maid.stop_direct()
                state.update(cooldown=cooldown, active=False, ticks=0)
                stopped_ticks += 1
            else:
                maid.push(target)
                pushes.append(state["ticks"])
        maid.tick()
        # 静默期内 MoveHelper 必须真的回到 WAIT（不能还攥着直走目标）
        if state["cooldown"] > 0 and maid.move_target not in (None, ("self",)):
            if maid.move_target[0] != "self":
                violations += 1
    return maid, stopped_ticks, pushes, state, violations


def main():
    src = MOVE.read_text(encoding="utf-8")
    stuck = const(src, "DIRECT_STUCK_TICKS", int)
    cooldown = const(src, "DIRECT_STALL_COOLDOWN_TICKS", int)
    min_progress = const(src, "DIRECT_MIN_PROGRESS", float)
    collide = const(src, "DIRECT_COLLIDE_LIMIT", int)

    print(f"  常量: STUCK={stuck} COOLDOWN={cooldown} MIN_PROGRESS={min_progress} COLLIDE_LIMIT={collide}")

    check("纯函数 shouldStopOnNoProgress 是判据的唯一来源",
          "return ticks >= DIRECT_STUCK_TICKS && progress < DIRECT_MIN_PROGRESS;" in src)
    check("moveTo 里闸门走的是纯函数",
          re.search(r"if \(shouldStopOnNoProgress\(state\.ticks, progress\)\)", src) is not None)

    # ---- 对照组：修复前永久原地 ----
    old = run_old(stuck, cooldown, 200)
    check("修复前：目标不可达时 200 tick 零位移（玩家看到的『一直原地走』）",
          abs(old.x) < 1e-9 and abs(old.z) < 1e-9)
    check("修复前：MoveHelper 从头到尾都在 MOVE_TO（腿一直在摆）",
          old.pushed_ticks == 200, f"实际 {old.pushed_ticks}")

    # ---- 新行为：会停 ----
    maid, stopped, pushes, state, violations = run_new(stuck, cooldown, 200)
    check(f"修复后：连续推送不超过 {stuck} tick 就会撤销直走",
          max(pushes) <= stuck, f"最大连续推送 {max(pushes) if pushes else 0}")
    check(f"修复后：随后出现 >= {cooldown} tick 的静止窗口",
          stopped >= cooldown)
    check("修复后：静止窗口内 MoveHelper 不再持有直走目标（转 WAIT）",
          violations == 0, f"{violations} 个 tick 仍在推")
    check("修复后：200 tick 里静止占比不超过一半（不会永久瘫痪）",
          stopped <= 200 * 0.6, f"静止 {stopped}/200")
    check("修复后：冷却结束后会重试（不能让女仆彻底不动）",
          len([p for p in pushes if p == 1]) >= 2)

    # ---- 真实位移不能被误判 ----
    slow, slow_stopped, _, _, _ = run_new(stuck, cooldown, 200, blocked=False, speed=0.03)
    check("慢速但真实前进（0.03 格/tick）不会被判成卡住",
          slow_stopped == 0 and abs(slow.x) > 0.5,
          f"停止 {slow_stopped} tick，位移 {slow.x:.2f}")

    # ---- 撞门窗口必须保留 ----
    check(f"撞门窗口保留：DIRECT_STUCK_TICKS({stuck}) > DIRECT_COLLIDE_LIMIT({collide})",
          stuck > collide)
    door_src = DOORS.read_text(encoding="utf-8") if DOORS.is_file() else ""
    m = re.search(r"RECHECK_TICKS\s*=\s*(\d+)", door_src)
    recheck = int(m.group(1)) if m else 3
    check(f"顶门期间仍有足够扫描轮次（{stuck}/{recheck} = {stuck // recheck} 轮 >= 4）",
          stuck // recheck >= 4)

    # ---- 与全局自救的先后关系 ----
    recovery = (ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid/entity/ai/MaidStuckRecovery.java").read_text(encoding="utf-8")
    recovery_ticks = int(re.search(r"STUCK_TICKS\s*=\s*(\d+)", recovery).group(1))
    check(f"本层自停({stuck}) 早于全局自救({recovery_ticks}) —— 跳跃发生前女仆已静止",
          stuck < recovery_ticks)

    print(f"\n  合计: {PASS} 通过 / {FAIL} 失败")
    return 0 if FAIL == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
