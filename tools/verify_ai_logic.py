#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TLM 1.12.2 Outlands - 自研生物 AI 逻辑回归校验 (v71)

两部分，都不需要 Minecraft / 第三方库:

  A. 源码契约检查
     直接读 src/main/java, 断言 v71 的修复确实落在真实源码里,
     并防止 canUse 再次出现自减/赋值副作用(本次多数 bug 的共同根因)。

  B. 行为仿真
     用 Python 精确复刻 MaidGoalScheduler.tickGoals() 的抢占算法,
     以「修复前 / 修复后」两套规则跑同一批场景, 输出可观测指标对比。
     复刻的是算法结构(优先级短路、running 短路、同 tick 二次 acquire、stop 回调),
     不是伪造真机结果。

用法: python3 tools/verify_ai_logic.py
"""
from __future__ import annotations

import re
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


def strip_comments(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def method_bodies(src, signature):
    """抽出所有匹配 signature 的方法体(正则以 { 结尾, 花括号配对)。"""
    out = []
    for m in re.finditer(signature, src):
        start = m.end()
        depth = 1
        i = start
        while i < len(src) and depth:
            if src[i] == "{":
                depth += 1
            elif src[i] == "}":
                depth -= 1
            i += 1
        out.append(src[start:i - 1])
    return out


def slice_class(src, begin, end):
    return src[src.index(begin):src.index(end)]


# ---------------------------------------------------------------------------
# A. 源码契约检查
# ---------------------------------------------------------------------------

def source_contracts():
    print("-- A. 源码契约检查(读真实源码, 防回归) --")
    goals = read("entity/ai/MaidGoals.java")
    sched = read("entity/ai/MaidGoalScheduler.java")
    arbiter = read("ai/MaidGoalArbiter.java")
    brain_ai = read("entity/MaidBrainAi.java")
    combat = read("entity/ai/MaidCombatLogic.java")
    maid = read("entity/EntityMaid.java")
    doors = read("entity/ai/MaidDoors.java")
    engine = read("ai/MaidBrainEngine.java")
    # v101：仓库根目录（tlm-maid/）与上一级（旧工作区布局）都支持，
    # 这样仓库可直接作为 GitHub 根目录，不必依赖外层目录结构。
    guide_path = ROOT / "SOURCE-GUIDE.md"
    if not guide_path.exists():
        guide_path = ROOT.parent / "SOURCE-GUIDE.md"
    guide = guide_path.read_text(encoding="utf-8")

    # 1) 所有 canUse 必须是纯读
    bodies = method_bodies(goals, r"boolean canUse\(EntityMaid maid, MaidPerception p\)\s*\{")
    check("16 个 Goal 均实现 canUse", len(bodies) == 16, "实际 %d" % len(bodies))
    dirty = []
    for b in bodies:
        code = strip_comments(b)
        if re.search(r"--|\+\+|this\.\w+\s*=(?!=)", code):
            dirty.append(code.strip().replace("\n", " ")[:80])
    check("所有 canUse 无自减/赋值副作用", not dirty, "; ".join(dirty))

    # 2) 冷却改为绝对 tick 时间戳
    code_goals = strip_comments(goals)
    check("Goal 冷却使用绝对 tick 时间戳",
          "cooldownUntil" in goals and "nextWanderTick" in goals
          and not re.search(r"--cooldown|cooldown--", code_goals))
    check("canUse 里不再写 this.target",
          not re.search(r"boolean canUse[\s\S]{0,400}?this\.target\s*=", goals))

    # 3) WanderGoal: start 选点, tick 不再重选
    wander = slice_class(goals, "class WanderGoal", "class LookGoal")
    w_tick = method_bodies(wander, r"void tick\(EntityMaid maid, MaidPerception p\)\s*\{")
    check("WanderGoal.tick 不再每 tick 重设路径",
          len(w_tick) == 1 and "tryMoveToXYZ" not in strip_comments(w_tick[0]))
    check("WanderGoal 在 start 里选落点",
          "chooseSpot" in wander and "void start(EntityMaid maid" in wander)
    check("WanderGoal 冷却在 stop 里排队",
          "nextWanderTick = (long) maid.ticksExisted" in wander)

    # 4) 入水上浮正交化
    check("SwimGoal 已从仲裁表移除",
          "new SwimGoal()" not in goals and "class SwimGoal" not in goals)
    water_src = read("entity/ai/MaidWater.java") if (PKG / "entity/ai/MaidWater.java").exists() else ""
    check("入水上浮收敛到 MaidBrainAi 正交层 MaidWater",
          "MaidWater.tick(maid)" in brain_ai and "motionY += 0.045D" not in brain_ai
          and "SURFACE_JUMP_CHANCE" in water_src and "eyeUnderwater" in water_src)
    check("BreathAir 两个上游行为在 HANDLED_ELSEWHERE 声明",
          '"MaidBreathAirTask"' in goals and '"MaidBreathAirStopTask"' in goals)
    check("SOURCE-GUIDE 目标数同步为 16",
          "16 个 Goal" in guide and "15 个 Goal" not in guide)

    # 5) 调度器缓存 + 骑乘挂起
    check("仲裁内核按对象身份缓存每 tick 的 canUse",
          "IdentityHashMap<G, Boolean> startConditions" in arbiter
          and "startConditions.put(rejected, false)" in arbiter)
    check("失败候选本 tick 不会再次启动，仲裁循环有界",
          "startConditions.clear()" in arbiter and "attempts++ <= goals.size()" in arbiter)
    check("Goal 仲裁与 MC 适配层分离",
          "MaidGoalArbiter<MaidGoal>" in sched and "arbiter.tick(lifecycle" in sched)
    check("新增 suspend() 且在骑乘短路调用",
          "public void suspend()" in sched and "scheduler.suspend()" in brain_ai)
    suspend_body = sched[sched.index("public void suspend()"):]
    check("suspend 委托内核停止目标并清路径/感知",
          all(k in suspend_body[:700] for k in
              ("arbiter.suspend(lifecycle)", "clearPath", "perception.invalidate")))

    # 6) enablePanic 三处统一
    check("MaidCombatLogic 提供统一 panicAllowed",
          "public static boolean panicAllowed(EntityMaid maid)" in combat)
    check("战斗索敌在仲裁前主动刷新，Goal 条件保持纯读",
          "refreshAttackTarget(maid)" in brain_ai
          and "return maid.tryRefreshAttackTarget();" not in goals
          and "if (maid.tryRefreshAttackTarget())" not in goals)
    check("Follow / Combat 使用同一攻击活动半径",
          "withinAttackLeash(maid, target)" in goals
          and "withinAttackLeash(EntityMaid maid, EntityLivingBase target)" in combat)
    check("EntityMaid 两处判定均委托(BrainContext + 受伤反射)",
          strip_comments(maid).count("MaidCombatLogic.panicAllowed") == 2)
    check("PanicGoal 委托同一判定", "MaidCombatLogic.panicAllowed" in goals)

    # 7) PanicGoal 门控顺序 + stop 清理
    panic = slice_class(goals, "class PanicGoal", "class FollowGoal")
    p_can = method_bodies(panic, r"boolean canUse\(EntityMaid maid, MaidPerception p\)\s*\{")[0]
    p_code = strip_comments(p_can)
    check("PanicGoal.canUse panicAllowed 门控早于统一引擎 panic 状态放行",
          "panicAllowed" in p_code and "enginePanicking(maid)" in p_code
          and p_code.index("panicAllowed") < p_code.index("enginePanicking(maid)"))
    check("PanicGoal.stop 清恐慌计时与逃跑路径",
          "maid.clearPanic()" in panic and "clearPath()" in panic)

    # 8) 其它两处
    check("MaidDoors 超时强制关门不再被避让挡住", "if (!expired) {" in doors)
    check("PANIC 恢复同步节流时间戳",
          "lastScheduleUpdate = ctx.gameTick()" in engine)


# ---------------------------------------------------------------------------
# B. 行为仿真
# ---------------------------------------------------------------------------

class World:
    def __init__(self):
        self.tick = 0
        self.in_water = False
        self.riding = False
        # v121：区分「坐垫骑乘」与「普通载具」。普通载具在 MaidBrainAi 里直接
        # suspend（调度器不跑）；EntitySit 走 keepTickingWhileRiding，调度器照跑，
        # 靠 canBrainMoving 门控拦住移动类目标。
        self.ride_is_seat = False
        self.sitting = False
        self.sleeping = False
        self.leashed = False
        self.owner_dist = 20.0
        self.owner_temptation = False
        self.panic_enabled = True
        self.panic_ticks = 0
        self.task_combat = False
        self.hurt = 0.0
        self.has_food = True
        self.path = False
        self.path_calls = 0
        self.begging = False
        self.follow_ticks = 0
        self.combat_ticks = 0
        self.flee_ticks = 0
        self.heal_ticks = 0
        self.heal_cooldown = 30
        self.heal_until = 30
        self.heal_canuse_calls = 0
        # v121 场景用
        self.hazard = False
        self.hazard_ticks = 0
        self.follow_path_calls = 0
        self.wander_ticks = 0

    def set_path(self):
        self.path = True
        self.path_calls += 1

    def clear_path(self):
        self.path = False


class Goal:
    def __init__(self, name, prio, can_use, can_continue=None,
                 on_start=None, on_tick=None, on_stop=None, requires_movement=True):
        self.name = name
        self.prio = prio
        self._cu = can_use
        self._cc = can_continue
        self._start = on_start
        self._tick = on_tick
        self._stop = on_stop
        # v121：对应 MaidGoal.requiresMovement()。默认 True，只有保命/恐慌/
        # 看主人/进食四个目标在 Java 侧显式覆写为 false。
        self.requires_movement = requires_movement

    def can_use(self, w):
        return self._cu(w)

    def can_continue(self, w):
        return self._cc(w) if self._cc else self.can_use(w)

    def start(self, w):
        if self._start:
            self._start(w)

    def tick(self, w):
        if self._tick:
            self._tick(w)

    def stop(self, w):
        if self._stop:
            self._stop(w)


class Scheduler:
    """精确复刻 MaidGoalScheduler.tickGoals()/acquire() 的控制流。"""

    def __init__(self, goals, cfg, w):
        self.goals = sorted(goals, key=lambda g: g.prio)
        self.cfg = cfg
        self.w = w
        self.running = None
        self.cache = {}

    def can_use_cached(self, g):
        if not self.cfg["cache"]:
            return g.can_use(self.w)
        if g.name in self.cache:
            return self.cache[g.name]
        v = g.can_use(self.w)
        self.cache[g.name] = v
        return v

    def acquire(self, can_move, rejected):
        for g in self.goals:
            if g is self.running:
                return self.running
            if g.name in rejected:
                continue
            # v121：canBrainMoving 门控。位置与 Java 一致 —— running 短路在前，
            # 因此正在跑的目标即使被门控挡住，也要由 tick_goals 的复核停掉它。
            if self.cfg["move_gate"] and g.requires_movement and not can_move:
                continue
            if self.can_use_cached(g):
                return g
        return None

    def can_move(self):
        """对应 MaidGoals.canBrainMoving()：坐姿 / 骑乘 / 睡眠 / 拴绳 四者任一即不可动。"""
        if not self.cfg["move_gate"]:
            return True
        w = self.w
        return not (w.sitting or w.riding or w.sleeping or w.leashed)

    def tick_goals(self):
        self.cache.clear()
        # 保留旧版调度器作为对照组。旧行为在 running 失效后清空缓存并重选，
        # 同 tick 重启失败目标，随后仍执行一次 tick。
        if not self.cfg["cache"]:
            can_move = self.can_move()
            nxt = self.acquire(can_move, set())
            if nxt is not self.running:
                if self.running is not None:
                    self.running.stop(self.w)
                self.running = nxt
                if self.running is not None:
                    self.running.start(self.w)
            if self.running is not None and (
                    not self.running.can_continue(self.w)
                    or (self.cfg["move_gate"] and self.running.requires_movement and not can_move)):
                self.running.stop(self.w)
                self.running = None
                self.cache.clear()
                again = self.acquire(can_move, set())
                if again is not None:
                    self.running = again
                    again.start(self.w)
            if self.running is not None:
                self.running.tick(self.w)
            return

        rejected = set()
        can_move = self.can_move()
        nxt = self.acquire(can_move, rejected)
        if nxt is not self.running:
            if self.running is not None:
                self.running.stop(self.w)
            self.running = nxt
            if self.running is not None:
                self.running.start(self.w)
        attempts = 0
        while self.running is not None and attempts <= len(self.goals) and (
                (self.cfg["move_gate"] and self.running.requires_movement and not self.can_move())
                or not self.running.can_continue(self.w)):
            attempts += 1
            failed = self.running
            failed.stop(self.w)
            self.running = None
            rejected.add(failed.name)
            self.cache[failed.name] = False
            again = self.acquire(self.can_move(), rejected)
            if again is None:
                break
            self.running = again
            self.running.start(self.w)
        if self.running is not None:
            self.running.tick(self.w)

    def suspend(self):
        if self.running is not None:
            self.running.stop(self.w)
            self.running = None
        self.cache.clear()
        self.w.clear_path()


def brain_tick(sched, w, cfg):
    w.tick += 1
    # 普通载具：MaidBrainAi 直接 suspend，调度器整段不跑。
    # 坐垫（EntitySit）：keepTickingWhileRiding 为 true，照跑调度器，
    # 由 canBrainMoving 门控拦住移动类目标 —— 这正是 v121 的修复点。
    if w.riding and not w.ride_is_seat:
        if cfg["suspend"]:
            sched.suspend()
        return
    sched.tick_goals()


OLD = dict(cache=False, wander_reselect=True, cooldown="decrement",
           swim_goal=True, suspend=False, panic_gate=False, move_gate=False)
NEW = dict(cache=True, wander_reselect=False, cooldown="absolute",
           swim_goal=False, suspend=True, panic_gate=True, move_gate=True)


def scene_wander(cfg):
    """A. 漫游: 统计 200 tick 内导航路径被重设的次数。"""
    w = World()

    def choose(w):
        w.set_path()

    g = Goal("WANDER", 20,
             can_use=lambda w: not w.riding,
             can_continue=lambda w: w.path,
             on_start=None if cfg["wander_reselect"] else choose,
             on_tick=choose if cfg["wander_reselect"] else None)
    s = Scheduler([g], cfg, w)
    for _ in range(200):
        brain_tick(s, w, cfg)
    return w.path_calls


def scene_cooldown_freeze(cfg):
    """B. 冷却冻结: 高优先级目标连跑 100 tick 时, 低优先级目标的冷却是否推进。"""
    w = World()
    w.hurt = 4.0
    w.has_food = True
    w.heal_cooldown = 30
    w.heal_until = 30

    def heal_cu(w):
        w.heal_canuse_calls += 1
        if cfg["cooldown"] == "decrement":
            if w.heal_cooldown > 0:
                w.heal_cooldown -= 1
                return False
        elif w.tick < w.heal_until:
            return False
        return w.hurt >= 2.0 and w.has_food and w.tick % 10 == 0

    follow = Goal("FOLLOW", 3, lambda w: w.owner_dist > 4.0,
                  on_tick=lambda w: setattr(w, "follow_ticks", w.follow_ticks + 1))
    heal = Goal("HEAL", 4, heal_cu, can_continue=lambda w: True,
                on_tick=lambda w: setattr(w, "heal_ticks", w.heal_ticks + 1))
    s = Scheduler([follow, heal], cfg, w)
    for t in range(120):
        w.owner_dist = 20.0 if t < 100 else 1.0
        brain_tick(s, w, cfg)
    return w.heal_ticks, w.heal_canuse_calls


def scene_double_decrement(cfg):
    """C. 同 tick 二次 acquire: 冷却从 30 走到 0 实际耗时(tick)。"""
    w = World()
    w.heal_cooldown = 30
    w.heal_until = 31

    def g1_cu(w):
        if cfg["cooldown"] == "decrement":
            if w.heal_cooldown > 0:
                w.heal_cooldown -= 1
            return False
        return w.tick < w.heal_until

    g1 = Goal("G1", 0, g1_cu)
    g2 = Goal("G2", 1, lambda w: True, can_continue=lambda w: False)
    s = Scheduler([g1, g2], cfg, w)
    ready = None
    for _ in range(60):
        brain_tick(s, w, cfg)
        if ready is None:
            if cfg["cooldown"] == "decrement" and w.heal_cooldown <= 0:
                ready = w.tick
            elif cfg["cooldown"] == "absolute" and w.tick >= w.heal_until:
                ready = w.tick
    return ready


def scene_swim_lock(cfg):
    """D. 入水锁死: 浅水中 200 tick 内跟随目标实际跑了多少 tick。"""
    w = World()
    w.in_water = True
    goals = []
    if cfg["swim_goal"]:
        goals.append(Goal("SWIM", 0, lambda w: w.in_water,
                          on_tick=lambda w: None))
    goals.append(Goal("FOLLOW", 3, lambda w: w.owner_dist > 4.0,
                      on_tick=lambda w: setattr(w, "follow_ticks", w.follow_ticks + 1)))
    s = Scheduler(goals, cfg, w)
    for _ in range(200):
        brain_tick(s, w, cfg)
    return w.follow_ticks


def scene_ride_residual(cfg):
    """E. 骑乘挂起: 上船第 20 tick 采样乞食姿态与 running 是否残留。"""
    w = World()
    w.owner_temptation = True
    w.owner_dist = 3.0
    beg = Goal("BEG", 12,
               can_use=lambda w: w.owner_temptation and w.owner_dist <= 6.0,
               on_start=lambda w: setattr(w, "begging", True),
               # 真实 BegGoal.tick(): 距离 > 2 时 tryMoveToEntityLiving 会留下路径
               on_tick=lambda w: w.set_path() if w.owner_dist > 2.0 else None,
               on_stop=lambda w: setattr(w, "begging", False))
    s = Scheduler([beg], cfg, w)
    sample = None
    for t in range(120):
        w.riding = 50 <= t < 90
        brain_tick(s, w, cfg)
        if t == 70:
            sample = (w.begging, s.running.name if s.running else None, w.path)
    return sample


def scene_panic_gate(cfg):
    """F. enablePanic: 攻击任务女仆受击后, 战斗与逃跑各占多少 tick。"""
    w = World()
    w.task_combat = True
    w.panic_ticks = 140
    w.panic_enabled = False

    def flee_cu(w):
        if cfg["panic_gate"] and not w.panic_enabled:
            return False
        return w.panic_ticks > 0

    flee = Goal("FLEE", 1, flee_cu,
                on_tick=lambda w: setattr(w, "flee_ticks", w.flee_ticks + 1))
    combat = Goal("COMBAT", 5, lambda w: w.task_combat,
                  on_tick=lambda w: setattr(w, "combat_ticks", w.combat_ticks + 1))
    s = Scheduler([flee, combat], cfg, w)
    for _ in range(100):
        brain_tick(s, w, cfg)
    return w.flee_ticks, w.combat_ticks


def scene_bed_stuck(cfg):
    """G. 赖床: REST 已上床、主人走远, 200 tick 内 FOLLOW 实际执行多少 tick。

    旧版: FOLLOW(3) 的 canUse 只看 isSitting / homeMode, 不看 isPassenger /
    isSleeping, 于是抢走 REST(5), 给躺在床上的女仆设导航 —— 她动不了,
    FOLLOW 一直占着 running 空转, 玩家看到的就是「赖床不起」。
    新版: canBrainMoving 拦住 FOLLOW, running 为空, 女仆安静睡着。
    """
    w = World()
    w.riding = True
    w.ride_is_seat = True
    w.sleeping = True
    w.owner_dist = 20.0

    follow = Goal("FOLLOW", 3,
                  can_use=lambda w: not w.sitting and w.owner_dist > 4.0,
                  on_tick=lambda w: setattr(w, "follow_ticks", w.follow_ticks + 1))
    rest = Goal("REST", 5, can_use=lambda w: True)
    s = Scheduler([follow, rest], cfg, w)
    for _ in range(200):
        brain_tick(s, w, cfg)
    return w.follow_ticks


def scene_seat_stuck(cfg):
    """H. 坐姿漫游: IDLE 坐在椅垫上, 200 tick 内 WANDER 占 running 多少 tick。"""
    w = World()
    w.riding = True
    w.ride_is_seat = True

    wander = Goal("WANDER", 20, can_use=lambda w: True,
                  on_tick=lambda w: setattr(w, "wander_ticks", w.wander_ticks + 1))
    s = Scheduler([wander], cfg, w)
    for _ in range(200):
        brain_tick(s, w, cfg)
    return w.wander_ticks


def scene_escape_while_seated(cfg):
    """I. 坐姿保命: 坐在椅垫上踩到火, 30 tick 内 ESCAPE 执行 tick 数。

    保命目标 requiresMovement=false, 必须绕过门控 —— 否则女仆会坐在火里不动。
    """
    w = World()
    w.riding = True
    w.ride_is_seat = True
    w.hazard = True

    escape = Goal("ESCAPE", 0, can_use=lambda w: w.hazard,
                  on_tick=lambda w: setattr(w, "hazard_ticks", w.hazard_ticks + 1),
                  requires_movement=False)
    s = Scheduler([escape], cfg, w)
    for _ in range(30):
        brain_tick(s, w, cfg)
    return w.hazard_ticks


def scene_flee_while_seated(cfg):
    """J. 坐姿恐慌: 坐着被苦力怕贴脸, 30 tick 内 FLEE 执行 tick 数。"""
    w = World()
    w.riding = True
    w.ride_is_seat = True
    w.panic_ticks = 120

    flee = Goal("FLEE", 1, can_use=lambda w: w.panic_ticks > 0,
                on_tick=lambda w: setattr(w, "flee_ticks", w.flee_ticks + 1),
                requires_movement=False)
    s = Scheduler([flee], cfg, w)
    for _ in range(30):
        brain_tick(s, w, cfg)
    return w.flee_ticks


def behavioral():
    print("")
    print("-- B. 行为仿真(同一场景, 修复前 vs 修复后) --")
    rows = []

    o = scene_wander(OLD)
    n = scene_wander(NEW)
    rows.append(("A 漫游 200tick 路径重设次数", o, n))
    check("A 修复前每 tick 重设路径(>=190)", o >= 190, str(o))
    check("A 修复后只设一次(<=2)", n <= 2, str(n))

    oh, oc = scene_cooldown_freeze(OLD)
    nh, nc = scene_cooldown_freeze(NEW)
    rows.append(("B 跟随 100tick 后自愈触发次数", oh, nh))
    check("B 修复前冷却冻结导致不自愈", oh == 0, str(oh))
    check("B 修复后按时间正常触发", nh > 0, str(nh))

    od = scene_double_decrement(OLD)
    nd = scene_double_decrement(NEW)
    rows.append(("C 30tick 冷却实际耗时(tick)", od, nd))
    check("C 修复前被同 tick 双扣(约 15)", od <= 16, str(od))
    check("C 修复后严格按游戏时间(>=30)", nd >= 30, str(nd))

    os_ = scene_swim_lock(OLD)
    ns = scene_swim_lock(NEW)
    rows.append(("D 浅水中 200tick 跟随执行 tick", os_, ns))
    check("D 修复前入水即锁死仲裁", os_ == 0, str(os_))
    check("D 修复后跟随不受影响", ns >= 190, str(ns))

    or_ = scene_ride_residual(OLD)
    nr = scene_ride_residual(NEW)
    rows.append(("E 骑乘中残留 (begging,running,path)", str(or_), str(nr)))
    check("E 修复前姿态/目标/路径全残留", or_ == (True, "BEG", True), str(or_))
    check("E 修复后 suspend 全部复位", nr == (False, None, False), str(nr))

    op, oc2 = scene_panic_gate(OLD)
    np_, nc2 = scene_panic_gate(NEW)
    rows.append(("F 攻击任务 (逃跑tick,战斗tick)", "(%d,%d)" % (op, oc2),
                 "(%d,%d)" % (np_, nc2)))
    check("F 修复前攻击任务被抢走弃战", op > 0 and oc2 == 0, str((op, oc2)))
    check("F 修复后门控生效继续战斗", np_ == 0 and nc2 > 0, str((np_, nc2)))

    ofb = scene_bed_stuck(OLD)
    nfb = scene_bed_stuck(NEW)
    rows.append(("G 赖床 200tick 内 FOLLOW 空转 tick", ofb, nfb))
    check("G 修复前上床后被 FOLLOW 抢占并空转", ofb >= 190, str(ofb))
    check("G 修复后移动门控拦住 FOLLOW", nfb == 0, str(nfb))

    ow = scene_seat_stuck(OLD)
    nw = scene_seat_stuck(NEW)
    rows.append(("H 坐姿 200tick 内 WANDER 占 running", ow, nw))
    check("H 修复前坐姿下 WANDER 仍占着仲裁", ow >= 190, str(ow))
    check("H 修复后坐姿下 WANDER 被门控挡住", nw == 0, str(nw))

    oi = scene_escape_while_seated(NEW)
    rows.append(("I 坐姿踩火 30tick ESCAPE tick", "-", oi))
    check("I 保命目标不被门控挡住（坐姿也能逃火）", oi == 30, str(oi))

    oj = scene_flee_while_seated(NEW)
    rows.append(("J 坐姿恐慌 30tick FLEE tick", "-", oj))
    check("J 恐慌目标不被门控挡住（坐着也能起身逃）", oj == 30, str(oj))

    print("")
    print("  %-38s %-22s %-22s" % ("指标", "修复前", "修复后"))
    print("  " + "-" * 84)
    for name, a, b in rows:
        print("  %-38s %-22s %-22s" % (name, a, b))


if __name__ == "__main__":
    source_contracts()
    behavioral()
    print("")
    print("总计: %d 通过 / %d 失败" % (PASS, FAIL))
    sys.exit(0 if FAIL == 0 else 1)
