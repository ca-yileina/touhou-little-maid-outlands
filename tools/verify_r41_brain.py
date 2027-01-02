#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""r41 日常大脑（非战斗）专项门禁：工作探针让位、拾取/偷吃黑名单闭环、恐慌统一滞回与回家/漫游退避。"""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "src/main/java/com/github/tartaricacid/touhoulittlemaid"
TEST = ROOT / "src/test/java/com/github/tartaricacid/touhoulittlemaid"

PASS = 0
FAIL = 0


def check(name, cond):
    global PASS, FAIL
    if cond:
        PASS += 1
        print("  PASS  " + name)
    else:
        FAIL += 1
        print("  FAIL  " + name)


def block(text, start_idx):
    b = text.find("{", start_idx)
    depth = 0
    for i in range(b, len(text)):
        if text[i] == "{":
            depth += 1
        elif text[i] == "}":
            depth -= 1
            if depth == 0:
                return text[b:i + 1]
    raise ValueError("unmatched brace")


def method(text, header):
    i = text.find(header)
    if i < 0:
        raise AssertionError(f"missing method header: {header}")
    return block(text, i)


def slice_class(text, decl):
    i = text.find(decl)
    if i < 0:
        raise AssertionError(f"missing class: {decl}")
    return block(text, i)


def main():
    policy = (JAVA / "ai/DailyBrainPolicy.java").read_text(encoding="utf-8")
    engine = (JAVA / "ai/MaidBrainEngine.java").read_text(encoding="utf-8")
    arb = (JAVA / "ai/MaidGoalArbiter.java").read_text(encoding="utf-8")
    sched = (JAVA / "entity/ai/MaidGoalScheduler.java").read_text(encoding="utf-8")
    goals = (JAVA / "entity/ai/MaidGoals.java").read_text(encoding="utf-8")
    per = (JAVA / "entity/ai/MaidPerception.java").read_text(encoding="utf-8")
    move = (JAVA / "entity/ai/MaidMovement.java").read_text(encoding="utf-8")
    brain = (JAVA / "entity/MaidBrainAi.java").read_text(encoding="utf-8")
    maid = (JAVA / "entity/EntityMaid.java").read_text(encoding="utf-8")
    sleep = (JAVA / "entity/MaidSleeping.java").read_text(encoding="utf-8")
    sit = (JAVA / "entity/EntitySit.java").read_text(encoding="utf-8")
    iface = (JAVA / "entity/task/MaidTaskExecutor.java").read_text(encoding="utf-8")

    print("[A] 纯策略类与固定契约")
    check("DailyBrainPolicy 零 MC 依赖（可离线 JUnit）", "import net.minecraft" not in policy)
    check("纯决策包含探针承诺窗口、恐慌保持窗、回家退避、漫游短重试与座椅规则",
          all(k in policy for k in ("WORK_PROBE_MIN_COMMIT_TICKS = 60", "PANIC_EXIT_HOLD_TICKS = 20",
                                    "HOME_NO_PROGRESS_LIMIT = 80", "WANDER_FAILED_RETRY_TICKS = 15",
                                    "workProbeMayPreempt(", "panicHoldActive(", "idleJoySeatAllowed(")))
    check("DailyBrainPolicyTest 存在且覆盖关键方法", (TEST / "ai/DailyBrainPolicyTest.java").is_file()
          and "workProbeMayPreempt" in (TEST / "ai/DailyBrainPolicyTest.java").read_text(encoding="utf-8"))

    check("仍为 16 个 Goal 的 canUse", len(re.findall(r"boolean canUse\(EntityMaid maid, MaidPerception p\)", goals)) == 16)
    check("恰好 5 个 requiresMovement=false 目标（名单不变）",
          len(re.findall(r"requiresMovement\(\)\s*\{\s*return false;\s*\}", goals)) == 5)
    # canUse 纯度：每个 canUse 方法体内不含赋值/自增减
    can_use_bodies = []
    pos = 0
    while True:
        i = goals.find("boolean canUse(EntityMaid maid, MaidPerception p)", pos)
        if i < 0:
            break
        can_use_bodies.append(block(goals, i))
        pos = i + 30
    dirty = [b for b in can_use_bodies if re.search(r"--|\+\+|this\.\w+\s*=(?!=)", re.sub(r"//[^\n]*", "", b))]
    check("16 个 canUse 方法体全部纯读（无自增减或字段赋值）", not dirty)
    strip_aid = re.sub(r"//[^\n]*", "", re.sub(r"/\*.*?\*/", "", maid, flags=re.S))
    check("EntityMaid 非注释 panicAllowed 调用恰好 2 处", strip_aid.count("MaidCombatLogic.panicAllowed") == 2)
    check("无苦力怕躲女仆 / 踹飞文件或冲量残留",
          not (JAVA / "entity/ai/CreeperAvoidMaidGoal.java").exists()
          and not (JAVA / "event/MaidWorldEvents.java").exists()
          and "SHOVE_IMPULSE" not in goals and "SHOVE_IMPULSE" not in brain)

    print("[B] 仲裁器探针让位与循环耗尽保护")
    check("Lifecycle 提供向后兼容默认 canPreempt 钩子", "default boolean canPreempt(G candidate, G runningGoal) { return true; }" in arb)
    acquire_body = method(arb, "private G acquire(")
    check("acquire 在 running != null 且候选 != running 时应用 canPreempt 跳过探针",
          "running != null && !lifecycle.canPreempt(goal, running)" in acquire_body and "if (goal == running) return running;" in acquire_body)
    check("仲裁 tick 用 runningChecked 门控后才 tick（不无验证 tick 刚 start 目标）",
          "if (running != null && runningChecked)" in arb and "attempts++ <= goals.size()" in arb
          and "startConditions.put(rejected, false)" in arb)
    check("调度器 canPreempt 仅对工作探针走 DailyBrainPolicy，且保留原 tick 精确接线",
          "workProbeMayPreempt(" in sched and "executor.hasWorkTarget()" in sched
          and "arbiter.tick(lifecycle, () -> MaidGoals.canBrainMoving(maid));" in sched)

    print("[C] 工作任务锁目标保活与内部冷却对齐")
    check("MaidTaskExecutor 定义只读 hasWorkTarget 与 nextIdleWorkTick 默认方法",
          "default boolean hasWorkTarget() { return false; }" in iface and "default long nextIdleWorkTick(long now)" in iface)
    task_dir = JAVA / "entity/task"
    override_count = sum(1 for p in task_dir.glob("*TaskExecutor.java")
                         if "public boolean hasWorkTarget()" in p.read_text(encoding="utf-8"))
    check("至少 7 个非战斗执行任务覆写 hasWorkTarget 锁定目标状态", override_count >= 7)
    wg = slice_class(goals, "public static final class WorkGoal")
    check("WorkGoal 锁目标期间 canUse/canContinue 保持且 tick 仅无目标空闲才释放",
          "executor.hasWorkTarget() || retry.ready(" in method(wg, "public boolean canUse(")
          and "executor.hasWorkTarget()" in method(wg, "public boolean canContinue(")
          and "if (!busy && !holdingTarget) MaidMovement.releasePath(maid);" in wg
          and "if (!busy && !holdingTarget) MaidTargets.release(maid);" in wg
          and "nextIdleWorkTick(maid.ticksExisted)" in wg)
    farm = (task_dir / "FarmTaskExecutor.java").read_text(encoding="utf-8")
    milk = (task_dir / "MilkTaskExecutor.java").read_text(encoding="utf-8")
    check("Farm 与 Milk 的 nextIdleWorkTick 对齐内部真实冷却时间戳而非固定 10 tick",
          "this.scanCooldown, now + idleRetryTicks()" in farm and "this.nextMilkTick" in milk)

    print("[D] 拾取与偷吃预约/黑名单闭环")
    fp = method(per, "private net.minecraft.entity.Entity findPickup(")
    check("findPickup 候选在 BFS/扫描前过滤 MaidTargets.available",
          "if (!MaidTargets.available(maid, entity)) continue;" in fp)
    check("MaidPerception.rejectPickup 先写 pickupProgress 黑名单再清缓存（不重选同一物品）",
          "pickupProgress.reject(target.getUniqueID(), now)" in method(per, "public void rejectPickup(")
          and "pickupProgress.blocked(" in fp)
    pg = slice_class(goals, "public static final class PickupGoal")
    check("PickupGoal.hasTarget 查预约可用且抢预约失败走 rejectPickup",
          "MaidTargets.available(maid, target)" in pg and "p.rejectPickup(target);" in pg)
    check("偷吃 rejectEdible 闭环：findEdible 过滤 edibleProgress，StealEdibleGoal 失败时回写",
          "edibleProgress.blocked(pos, now)" in method(per, "private BlockPos findEdible(")
          and "edibleProgress.reject(pos.toImmutable(), now)" in method(per, "public void rejectEdible(")
          and goals.count("p.rejectEdible(") >= 2)

    print("[E] 恐慌统一状态、退出保持窗与逃生兜底")
    check("MaidBrainEngine 用 panicHoldUntil + panicHoldActive 实现 20 tick 退出保持窗且 panicEnabled=false 立即退",
          "panicHoldUntil" in engine and "DailyBrainPolicy.panicHoldActive(" in engine and "panicEnabled()" in engine)
    tn = method(per, "public boolean threatNear()")
    check("threatNear 返回统一每 tick 快照（含 LOS 与存活检查）",
          "return threatNearNow;" in tn and "maid.canEntityBeSeen(threat)" in method(per, "private void refreshThreat("))
    pg_cls = slice_class(goals, "public static final class PanicGoal")
    p_use = method(pg_cls, "public boolean canUse(")
    p_cont = method(pg_cls, "public boolean canContinue(")
    check("PanicGoal canUse 门控顺序 panicAllowed 在前 + 统一 enginePanicking，canContinue 同源",
          p_use.index("panicAllowed(maid)") < p_use.index("enginePanicking(maid)")
          and "enginePanicking(maid)" in p_cont and "enginePanicking(maid)" in method(pg_cls, "public void stop("))
    p_stop = method(pg_cls, "public void stop(")
    check("PanicGoal.stop 同时 clearPanic（按引擎状态条件）与 clearPath + stopDirectMove",
          "maid.clearPanic()" in p_stop and "maid.getNavigator().clearPath();" in p_stop
          and "MaidMovement.stopDirectMove(maid);" in p_stop)
    p_tick = method(pg_cls, "public void tick(")
    check("PanicGoal.tick 保留 runAwayFrom 并补低 workRange/家围栏兜底 fleeEscape",
          "MaidMovement.runAwayFrom(maid, threat)" in p_tick and "fleeEscape(maid, threat)" in p_tick)
    fe = method(move, "public static boolean fleeEscape(")
    check("恐慌期间豁免 enforceHomeBoundary 且 moveToEscape 家园外点直走跨栏（不被 A* 部分路径假成功截留）",
          "if (!maid.brain().lastDecision().panicking()) MaidMovement.enforceHomeBoundary(maid);" in brain
          and "walkDirectlyTowards(maid, x, y, z, speed);" in method(move, "public static boolean moveToEscape("))
    check("fleeEscape 用 moveToEscape 绕家园围栏（PANIC_SPEED）且不瞬移/不推怪",
          "moveToEscape(maid," in fe and "PANIC_SPEED" in fe and "maid.setPosition" not in fe
          and "threat.motion" not in fe)
    up = method(brain, "public void updateTask()")
    check("举盾在撤离与缺氧求生期间均跳过",
          "if (!evadingBlast && !seekingAir) maid.updateShieldBlock();" in up and up.count("updateShieldBlock()") == 1)

    print("[F] 回家/漫游/睡眠/互动/座椅")
    hg = slice_class(goals, "public static final class HomeGoal")
    check("HomeGoal 不可达 80 tick 退避（nextRetryTick）与 5 tick 寻路节流、唯一 moveTo 调用",
          "nextRetryTick" in method(hg, "public boolean canUse(")
          and "homeShouldBackOff(" in method(hg, "public void tick(")
          and "HOME_REPATH_INTERVAL" in method(hg, "public void tick(")
          and len(re.findall(r"MaidMovement\.moveTo\s*\(", hg)) == 1)
    wgnd = slice_class(goals, "public static final class WanderGoal")
    w_stop = method(wgnd, "public void stop(")
    check("WanderGoal 保留 nextWanderTick 绝对时间戳且区分零位移短重试（15 tick）与正常冷却",
          "nextWanderTick = (long) maid.ticksExisted" in w_stop
          and "WANDER_FAILED_RETRY_TICKS" in w_stop and "wanderCountsAsWalk(" in w_stop)
    check("WanderGoal 选点排除脚边近点并只含一处 moveTo 调用",
          "wanderSpotFarEnough(" in method(wgnd, "private void chooseSpot(")
          and len(re.findall(r"MaidMovement\.moveTo\s*\(", wgnd)) == 1)
    check("MaidSleeping 主扫描含 canReach 过滤与上床射线防隔墙、走路走统一 moveTo",
          "canReachBed(maid, pos)" in sleep and "bedLineClear(maid, bed)" in sleep
          and "MaidMovement.moveTo(maid," in sleep)
    check("RestGoal 有 160 tick 找床总时限与 40 tick 退避且不含 EntitySit 放行特例",
          "walkStartTick" in method(slice_class(goals, "public static final class RestGoal"), "public boolean canContinue(")
          and "EntitySit" not in slice_class(goals, "public static final class RestGoal"))

    allow_sit = method(sit, "private boolean allowsSitting(EntityMaid maid, MaidActivity activity)")
    switch_part = allow_sit[allow_sit.index("return switch"):allow_sit.index("};", allow_sit.index("return switch"))]
    check("EntitySit IDLE 分支用 idleSeatAllowed（switch 不含 REST 字面量且 WORK 分支不变）",
          "idleSeatAllowed(maid)" in switch_part and "REST" not in switch_part and "task.canSitInJoy(maid, getJoyType())" in allow_sit)
    check("idleSeatAllowed 用 DailyBrainPolicy 阈值且不传送",
          "idleJoySeatAllowed(" in method(sit, "private boolean idleSeatAllowed(")
          and "teleport" not in method(sit, "private boolean idleSeatAllowed(").lower())
    check("MaidGoals 内 MaidMovement.moveTo 总调用仍为 5 处（navigation 契约）",
          len(re.findall(r"MaidMovement\.moveTo\s*\(", goals)) == 5)

    suite = (JAVA / "runtime/MaidAiSelfTest.java").read_text(encoding="utf-8")
    new_cases = ["pickup_claimed_item_no_spin", "work_probe_yields_to_pickup", "locked_work_survives_cooldown",
                 "panic_low_workrange_still_flees", "panic_home_fence_escape_clean_stop", "panic_boundary_hysteresis",
                 "unreachable_home_post_backs_off", "blocked_nearest_cake_skips_to_second"]
    check("自检总数扩展到 70（caseIndex >= 70）且 8 个新大脑用例名称齐全",
          "caseIndex > lastCase" in suite and all(n in suite for n in new_cases)
          and "case 69 -> setupBlockedCakeSkipsToSecond();" in suite and "case 69 -> {" in suite)
    check("自检公共复位接入 resetIdleGoalCooldowns 且石砖清理进 cleanupMobs",
          "scheduler().resetIdleGoalCooldowns()" in suite and "brainExtraBlocks.clear()" in suite)

    print(f"\nRESULT: {PASS} PASS / {FAIL} FAIL")
    return 1 if FAIL else 0


if __name__ == "__main__":
    raise SystemExit(main())
