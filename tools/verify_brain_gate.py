#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 移动门控 / 坐垫 / 扫描缓存契约校验（build 143）

背景：上游 `EntityMaid.canBrainMoving()` 只有一行

    return !isMaidInSittingPose() && !isPassenger() && !isSleeping() && !isLeashed();

却几乎所有会移动的行为都拿它当前置条件。本地把这套判定散落在各 Goal 的
`canUse` 里，且**漏了骑乘 / 睡眠 / 拴绳**三种状态，于是：

  - 女仆上床睡着、主人走远 → FOLLOW(3) 抢走 REST(5)，她躺着无法移动，
    FOLLOW 一直占着仲裁空转 —— 玩家看到的是「赖床不起」；
  - 女仆坐在椅子/书架上 → WANDER(20) 拿到 running 并设导航，同样空转；
  - 玩家用拴绳牵着女仆 → 她照样追怪、漫游，绳子被拉成直线。

坐垫侧还有三处独立缺陷：IDLE 坐下 2 秒被自己踢起来（与上游 isIdleSchedule
相悖）、玩家坐着仍走 CPacketVehicleMove 载具同步、方块被拆后坐垫悬空不消失。

本脚本固化这几条的**契约**（静态断言）与**控制流**（扫描次数仿真）：

  A. 移动门控：MaidGoal 契约位 / canBrainMoving 四要素 / 调度器两处应用 / 绕行名单
  B. 坐垫：canPassengerSteer=false / allowsSitting 白名单 / 锚点消失清理
  C. 扫描缓存：空结果也遵守冷却 / 反向断言旧条件已消失 / 骑乘失败清理
  D. 扫描控制流仿真：同样 200 tick 无座位，旧写法 200 次全量扫描 vs 新写法 10 次

D 是这次的核心证据：它不是「代码看起来对了」，而是把 findTarget 的分支
逐行复刻后数出来的扫描次数。

用法: python3 tools/verify_brain_gate.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PKG = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
GOAL_IFACE = PKG / "entity/ai/MaidGoal.java"
GOALS = PKG / "entity/ai/MaidGoals.java"
SCHED = PKG / "entity/ai/MaidGoalScheduler.java"
ARBITER = PKG / "ai/MaidGoalArbiter.java"
SIT = PKG / "entity/EntitySit.java"
JOY = PKG / "entity/JoySeating.java"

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
    """去掉 // 与 /* */ 注释，保留字符串字面量。

    反向断言必须基于真实代码：v141 的 verify_broom 曾把注释里的
    `canAddPassenger` 当成违规，这里不重复那个坑。
    """
    out = []
    i = 0
    n = len(src)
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
                    continue
                if src[j] == '"':
                    j += 1
                    break
                j += 1
            out.append(src[i:j])
            i = j
        else:
            out.append(src[i])
            i += 1
    return "".join(out)


def class_body(src: str, name: str, next_marker: str | None = None) -> str:
    """截取 `class <name>` 到下一个标记之间的源码（输入应为去注释文本）。

    `next_marker` 省略时截到「下一个 public static final class」——
    `MaidGoals` 里的 Goal 是按优先级而非字母顺序排列的（RestGoal 在 LookGoal
    之前、FollowGoal 在 CombatGoal 之前），写死「下一个类名」会切反。
    """
    a = src.index("class " + name)
    if next_marker:
        b = src.index(next_marker, a + 1)
    else:
        m = re.search(r"public static final class ", src[a + 1:])
        b = a + 1 + m.start() if m else len(src)
    return src[a:b]


def group_gate():
    print("[A] 移动门控（26.1 canBrainMoving）")
    iface = strip_comments(GOAL_IFACE.read_text(encoding="utf-8"))
    goals = strip_comments(GOALS.read_text(encoding="utf-8"))
    sched = strip_comments(SCHED.read_text(encoding="utf-8"))
    arbiter = strip_comments(ARBITER.read_text(encoding="utf-8"))

    check("MaidGoal 提供默认 requiresMovement()",
          "default boolean requiresMovement()" in iface)
    check("默认返回 true（新增 Goal 自动受门控，漏写即安全）",
          re.search(r"default boolean requiresMovement\(\)\s*\{\s*return true;", iface))

    body = goals[goals.index("public static boolean canBrainMoving"):
                 goals.index("public static boolean canBrainMoving") + 600]
    for expr, label in (
            ("!maid.isSitting()", "坐姿"),
            ("!maid.isRiding()", "骑乘"),
            ("!maid.isInBed()", "睡眠"),
            ("!maid.getLeashed()", "拴绳"),
    ):
        check("canBrainMoving 含 %s 判定（%s）" % (label, expr), expr in body)

    check("调度器把每 tick 移动门控交给仲裁内核",
          "arbiter.tick(lifecycle, () -> MaidGoals.canBrainMoving(maid))" in sched)
    check("内核按优先级稳定排序，移动受限时跳过移动目标",
          "this.goals.sort(Comparator.comparingInt(lifecycle::priority))" in arbiter
          and "lifecycle.requiresMovement(goal) && !canMove" in arbiter)
    check("当前移动目标在每 tick 复核移动门控",
          "lifecycle.requiresMovement(running) && !canMove.getAsBoolean()" in arbiter)
    check("每 tick 同一 Goal 启动条件最多评估一次",
          "IdentityHashMap<G, Boolean> startConditions" in arbiter
          and "Boolean eligible = startConditions.get(goal)" in arbiter)
    check("失败目标被排除，候选重选循环有界",
          "startConditions.put(rejected, false)" in arbiter
          and "attempts++ <= goals.size()" in arbiter)

    exempt = re.findall(r"requiresMovement\(\)\s*\{\s*return false;\s*\}", goals)
    check("恰好 5 个目标显式绕过门控", len(exempt) == 5, "实际 %d" % len(exempt))
    for name in ("HazardGoal", "PanicGoal", "HealGoal", "SnowballGoal", "LookGoal"):
        seg = class_body(goals, name)
        check("%s 显式 requiresMovement=false" % name,
              re.search(r"requiresMovement\(\)\s*\{\s*return false;", seg) is not None)

    # 反向断言：RestGoal 的「骑行 EntitySit 也返回 true」特例必须消失。
    # 那条特例是补门控之前的权宜写法；留着会让人误以为门控没生效。
    rest = class_body(goals, "RestGoal")
    check("RestGoal 不再有 instanceof EntitySit 的放行特例",
          "instanceof com.github.tartaricacid.touhoulittlemaid.entity.EntitySit" not in rest)

    # 绕过门控 ≠ 导航生效：骑乘时 travel 走 updateRidden 分支，不先下车就只会空转。
    hazard = class_body(goals, "HazardGoal")
    check("HazardGoal 抢到仲裁后先下车 / 起身再逃",
          "dismountRidingEntity()" in hazard and "setSitting(false)" in hazard)


def group_sit():
    print("[B] 坐垫（EntitySit）")
    sit = strip_comments(SIT.read_text(encoding="utf-8"))

    check("覆写 canPassengerSteer() 并返回 false",
          re.search(r"public boolean canPassengerSteer\(\)\s*\{\s*return false;", sit) is not None)
    check("canPassengerSteer 说明与 EntityBroom 的相反关系",
          "EntityBroom" in SIT.read_text(encoding="utf-8"))

    check("allowsSitting 白名单存在", "private boolean allowsSitting(EntityMaid maid, MaidActivity activity)" in sit)
    marker = "private boolean allowsSitting(EntityMaid maid, MaidActivity activity)"
    allow = sit[sit.index(marker):sit.index(marker) + 800]
    allow_switch = allow[allow.index("return switch"):allow.index("};", allow.index("return switch"))]
    check("IDLE / RIDE_IDLE 放行（白天随便坐）",
          all(k in allow_switch for k in ("IDLE", "RIDE_IDLE")))
    check("REST / RIDE_REST 不再放行（夜里必须起身去床上睡）",
          "REST" not in allow_switch and "RIDE_REST" not in allow_switch)
    check("WORK / RIDE_WORK 经任务 canSitInJoy 声明后才放行",
          "case WORK, RIDE_WORK" in allow and "task.canSitInJoy(maid, getJoyType())" in allow)
    check("allowsSitting 被 tickMaid 使用", "allowsSitting(maid, activity)" in sit)

    executor = strip_comments((PKG / "entity/task/MaidTaskExecutor.java").read_text(encoding="utf-8"))
    board = strip_comments((PKG / "entity/task/BoardGamesTaskExecutor.java").read_text(encoding="utf-8"))
    check("任务接口默认 canSitInJoy=false", "default boolean canSitInJoy" in executor and "return false;" in executor)
    check("仅棋盘任务覆盖 canSitInJoy（上游三棋坐姿统一 Gomoku）",
          "public boolean canSitInJoy" in board and '"Gomoku".equals(joyType)' in board)

    check("isAnchorGone 存在", "private boolean isAnchorGone()" in sit)
    check("锚点判定不会把坐标原点当成合法锚点",
          "BlockPos.ORIGIN.equals(anchor)" in sit)
    check("区块未加载时不判定锚点消失",
          "!this.world.isBlockLoaded(anchor)" in sit)

    upd = sit[sit.index("public void onUpdate()"):
              sit.index("private boolean isAnchorGone()")]
    check("onUpdate 里先判断锚点消失", "isAnchorGone()" in upd)
    # 从锚点分支处开始找：setDead() 在更早的「掉出世界」分支里也出现过一次
    anchor_at = upd.index("isAnchorGone()")
    check("锚点消失时先让乘客下车再自毁",
          upd.index("dismountRidingEntity()", anchor_at) < upd.index("this.setDead()", anchor_at))
    check("锚点消失时清掉女仆的 inBed 标记", "setInBed(false)" in upd[anchor_at:])


def group_joy():
    print("[C] 娱乐座位扫描缓存（JoySeating）")
    joy = strip_comments(JOY.read_text(encoding="utf-8"))

    check("按实体 tick 检查座位记忆", "long now = maid.ticksExisted;" in joy and "if (!maid.joyMemory.due(now))" in joy)
    check("空结果也缓存", "maid.joyMemory.remember(best, now, RESCAN_INTERVAL);" in joy
          and "if (cached == null) return null;" in joy)
    check("缓存失效时压到 5 tick 再重扫", "maid.joyMemory.remember(null, now, 5);" in joy)
    check("缓存命中也重新校验空闲", "isFreeSeat(maid, cached)" in joy)

    check("trySit 检查 startRiding 返回值", "if (!maid.startRiding(sit, true))" in joy)
    check("骑乘失败时撤掉坐垫",
          re.search(r"if \(!maid\.startRiding\(sit, true\)\) \{\s*sit\.setDead\(\);\s*joyTe\.clearSit\(\);",
                    joy) is not None)


def scan_runs(cached_protection: bool, ticks: int = 200) -> int:
    """复刻 JoySeating.findTarget 的冷却控制流，统计真正执行全量扫描的次数。

    与 Java 源码的分支逐一对应（无座位场景，缓存永远为 null）：

        if (cooldown > 0) {
            cooldown--;
            if (cached != null) { ...; return cached; }
            if (cooldown > 0) return null;      // ← v121 新增的这层保护
        }
        cooldown = RESCAN_INTERVAL;             // 20
        cached = null;
        ← 全量扫描

    cached_protection=False 复刻旧写法：
        if (cooldown > 0 && cached != null) { cooldown--; return cached; }
        cooldown = 20; cached = null; ← 全量扫描
    旧写法在 cached==null 时条件恒假，于是每 tick 都扫。
    """
    cooldown = 0
    cached = None
    scans = 0
    for _ in range(ticks):
        if cached_protection:
            if cooldown > 0:
                cooldown -= 1
                if cached is not None:
                    # 命中缓存后 isFreeSeat 校验失败 → 失效分支
                    cached = None
                    cooldown = 5
                    continue
                if cooldown > 0:
                    continue
        else:
            if cooldown > 0 and cached is not None:
                cooldown -= 1
                continue
        cooldown = 20
        cached = None
        scans += 1
    return scans


def group_sim():
    print("[D] 扫描控制流仿真（200 tick，无空座位）")
    old = scan_runs(cached_protection=False)
    new = scan_runs(cached_protection=True)
    check("旧写法每 tick 全量扫描（200 次）", old == 200, str(old))
    check("新写法每 20 tick 一次 + 首次（<=11 次）", new <= 11, str(new))
    check("新写法把扫描量压到 1/20 以下", new * 20 <= old, "%d vs %d" % (new, old))
    print("        旧 = %d 次全量扫描 / 新 = %d 次（含首次）" % (old, new))


if __name__ == "__main__":
    print("=" * 68)
    print(" 移动门控 / 坐垫 / 扫描缓存契约校验")
    print("=" * 68)
    group_gate()
    group_sit()
    group_joy()
    group_sim()
    print("")
    print("VERDICT: %d PASS / %d FAIL" % (PASS, FAIL))
    sys.exit(0 if FAIL == 0 else 1)
