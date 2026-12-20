package com.github.tartaricacid.touhoulittlemaid.domain;

import com.github.tartaricacid.touhoulittlemaid.ai.BrainContext;
import com.github.tartaricacid.touhoulittlemaid.ai.BrainDecision;
import com.github.tartaricacid.touhoulittlemaid.ai.MaidActivity;
import com.github.tartaricacid.touhoulittlemaid.ai.MaidBrainEngine;
import com.github.tartaricacid.touhoulittlemaid.playbook.BrainTaskInjection26;
import com.github.tartaricacid.touhoulittlemaid.playbook.BrainWiring26;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidSchedule26;

/**
 * 26.1 Brain 决策引擎自测（v49 架构，零 Minecraft 依赖，可由 verify-core.sh 直接跑）。
 *
 * <p><b>v68 重写说明</b>：v49 把「假大脑」删掉了 —— {@code MaidMemory /
 * MaidMemoryKey / MaidSensors / MaidSensorType} 四个类，以及 {@code BrainDecision}
 * 的 {@code runningBehaviors() / expiredMemories()} 等 11 个「无人读取」的字段
 * 全部移除，真正的行为交给 {@code entity.ai.MaidGoalScheduler} 的抢占式 Goal。
 * 但旧版测试没有同步删除，导致 {@code gradle build} 的 {@code compileTestJava}
 * 报 100+ 个 cannot find symbol —— 这是 v68 交付包编译失败的根因。
 *
 * <p>本测试改为对齐 v49 真实存在的 API，覆盖：
 * <ol>
 *   <li>启动期一致性自检（{@code bootstrap / validate}）：8 活动、41 条上游行为、
 *       12 记忆类型、4 传感器、21 任务 uid、53 条任务注入行为</li>
 *   <li>上游接线表与任务注入表的数量 / 枚举 / 优先级区间</li>
 *   <li>{@code scheduleActivity}：DAY / NIGHT / ALL × 昼夜 → WORK / IDLE / REST，
 *       以及坐姿 / 骑乘切到 RIDE_* 变体</li>
 *   <li>{@code tick}：PANIC 抢占与威胁消退后的回落、20 tick 日程节流、
 *       {@code scheduleChanges} 计数、{@code lastDecision}</li>
 *   <li>{@code BrainDecision}：{@code work() / rest() / poseName() / oneLine()}</li>
 * </ol>
 * 独立成类，只由 {@link DomainSelfTest} 汇总失败数；保持 {@code run()} /
 * {@code passed()} 接口不变，其它测试与 JUnit 桥接无需改动。
 */
public final class MaidBrainEngineSelfTest {

    private static int passed;
    private static int failed;

    private MaidBrainEngineSelfTest() {}

    private static void check(boolean condition, String name) {
        if (condition) { passed++; System.out.println("  PASS  " + name); }
        else { failed++; System.out.println("  FAIL  " + name); }
    }

    private static void eq(Object expected, Object actual, String name) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        if (!ok) System.out.println("        expected=" + expected + "  actual=" + actual);
        check(ok, name);
    }

    public static int passed() { return passed; }

    /** 以 defaults() 为底构造上下文；v49 的 BrainContext 只有 8 个字段。 */
    private static BrainContext ctx(long tick, boolean day, MaidSchedule26 schedule,
                                    boolean sitting, boolean riding, boolean panicEnabled,
                                    boolean hurtPanic, boolean threatNear) {
        return new BrainContext(tick, day, schedule, sitting, riding,
                panicEnabled, hurtPanic, threatNear);
    }

    /** 白天、ALL 日程、无威胁的正常上下文。 */
    private static BrainContext plain(long tick) {
        return ctx(tick, true, MaidSchedule26.ALL, false, false, true, false, false);
    }

    /** v100：带精确世界时间的真机上下文（9 参数构造）。 */
    private static BrainContext timedCtx(long tick, long dayTime, MaidSchedule26 schedule,
                                         boolean sitting, boolean riding) {
        return new BrainContext(tick, dayTime < 12000L, schedule, sitting, riding,
                true, false, false, dayTime);
    }

    private static BrainContext timed(long tick, long dayTime, MaidSchedule26 schedule) {
        return timedCtx(tick, dayTime, schedule, false, false);
    }

    public static int run() {
        passed = 0;
        failed = 0;
        System.out.println("-- 26.1 Brain 决策引擎 (ai / v49 活动状态机) --");

        // ---- 1) 启动期一致性自检 ----
        MaidBrainEngine.Summary s = MaidBrainEngine.bootstrap();
        eq(8, s.activities(), "26.1 getActivities() 8 个活动");
        eq(41, s.behaviors(), "MaidBrain.java 静态行为 41 条");
        eq(12, s.memories(), "getMemoryTypes() 12 个记忆模块");
        eq(4, s.sensors(), "getSensorTypes() 4 个传感器");
        eq(8, MaidActivity.values().length, "活动枚举 8 个");
        eq(8, BrainWiring26.ActivityKey.values().length, "接线表 ActivityKey 8 个");
        eq(0, BrainWiring26.MIN_PRIORITY, "26.1 最小行为优先级 0");
        eq(99, BrainWiring26.MAX_PRIORITY, "26.1 最大行为优先级 99");
        eq(41, BrainWiring26.SOURCE_BEHAVIOR_COUNT, "上游行为锚点 41");
        eq(BrainWiring26.SOURCE_BEHAVIOR_COUNT, BrainWiring26.behaviorCount(),
                "行为表条数与上游锚点一致（防止空表）");
        eq(21, BrainTaskInjection26.size(), "任务注入表 21 个 uid");
        eq(21, BrainTaskInjection26.TASK_IDS.size(), "TASK_IDS 21 个");
        eq(53, BrainTaskInjection26.behaviorCount(), "任务注入表 53 条行为");
        eq(53, BrainTaskInjection26.SOURCE_INJECTION_COUNT, "注入行为数与上游锚点一致");
        check(BrainTaskInjection26.TASK_IDS.stream()
                        .allMatch(id -> !BrainTaskInjection26.of(id).isEmpty()),
                "21 个任务每个都有注入行为");
        check(BrainWiring26.BEHAVIORS.stream()
                        .allMatch(b -> b.priority() >= BrainWiring26.MIN_PRIORITY
                                && b.priority() <= BrainWiring26.MAX_PRIORITY),
                "全部行为优先级落在 0..99");
        check(BrainWiring26.BEHAVIORS.stream()
                        .allMatch(b -> b.upstreamClass() != null && !b.upstreamClass().isEmpty()),
                "每条行为都有上游类名（防止伪造空表）");
        // 真实契约：按 Activity 分组登记（对应上游 26.1 的 ActivityData.create），
        // 但**不是**按 priority 排序 —— MaidUpdateActivityFromSchedule(99) 在
        // RIDE_WORK / WORK 组里被刻意放在组首（常驻调度器先注册），之后才是
        // p=6/7/20 的常规行为。强加「升序」会误判这份上游原始顺序。
        // 因此只校验：8 个活动组齐全、每组非空、日程更新行为在需要它的组里存在。
        var groups = new java.util.EnumMap<BrainWiring26.ActivityKey, Integer>(
                BrainWiring26.ActivityKey.class);
        boolean hasScheduleUpdater = false;
        for (BrainWiring26.Behavior b : BrainWiring26.BEHAVIORS) {
            groups.merge(b.activity(), 1, Integer::sum);
            if ("MaidUpdateActivityFromSchedule".equals(b.upstreamClass())) {
                hasScheduleUpdater = true;
            }
        }
        check(groups.size() == 8, "8 个活动组都有行为登记");
        check(groups.values().stream().allMatch(n -> n >= 1), "每个活动组至少 1 条行为");
        check(hasScheduleUpdater, "含上游 MaidUpdateActivityFromSchedule 日程更新行为");

        // ---- 2) 日程 → 活动（对齐 EnvironmentAttribute<Activity>） ----
        eq(MaidActivity.WORK, MaidBrainEngine.scheduleActivity(
                plain(0)), "ALL 日程白天 → WORK");
        eq(MaidActivity.WORK, MaidBrainEngine.scheduleActivity(
                ctx(0, false, MaidSchedule26.ALL, false, false, true, false, false)),
                "ALL 日程夜里 → WORK");
        eq(MaidActivity.WORK, MaidBrainEngine.scheduleActivity(
                ctx(0, true, MaidSchedule26.DAY, false, false, true, false, false)),
                "DAY 班白天 → WORK");
        eq(MaidActivity.REST, MaidBrainEngine.scheduleActivity(
                ctx(0, false, MaidSchedule26.DAY, false, false, true, false, false)),
                "DAY 班夜里 → REST");
        eq(MaidActivity.IDLE, MaidBrainEngine.scheduleActivity(
                ctx(0, true, MaidSchedule26.NIGHT, false, false, true, false, false)),
                "NIGHT 班白天 → IDLE");
        eq(MaidActivity.WORK, MaidBrainEngine.scheduleActivity(
                ctx(0, false, MaidSchedule26.NIGHT, false, false, true, false, false)),
                "NIGHT 班夜里 → WORK");
        eq(MaidActivity.RIDE_WORK, MaidBrainEngine.scheduleActivity(
                ctx(0, true, MaidSchedule26.ALL, false, true, true, false, false)),
                "骑乘态 → RIDE_WORK");
        eq(MaidActivity.RIDE_IDLE, MaidBrainEngine.scheduleActivity(
                ctx(0, true, MaidSchedule26.NIGHT, true, false, true, false, false)),
                "坐姿 + NIGHT 班白天 → RIDE_IDLE");
        eq(MaidSchedule26.DAY, MaidSchedule26.fromSerialized("day"), "日程反序列化 day");
        eq("all", MaidSchedule26.ALL.serializedName(), "日程序列化 all");
        check(MaidSchedule26.DAY.activeAt(true) && !MaidSchedule26.DAY.activeAt(false),
                "DAY 日程只在白天激活");
        check(MaidSchedule26.NIGHT.activeAt(false) && !MaidSchedule26.NIGHT.activeAt(true),
                "NIGHT 日程只在夜里激活");
        check(MaidSchedule26.ALL.activeAt(true) && MaidSchedule26.ALL.activeAt(false),
                "ALL 日程昼夜都激活");
        check(MaidActivity.CORE.alwaysActive() && !MaidActivity.WORK.alwaysActive(),
                "仅 CORE 是常驻活动");
        check(MaidActivity.RIDE_WORK.isRide() && !MaidActivity.WORK.isRide(),
                "RIDE_* 判定");
        eq(MaidActivity.RIDE_REST, MaidActivity.REST.toRideVariant(), "REST → RIDE_REST 变体");

        // ---- 2b) v100：26.1 的 24000 tick 三态关键帧时间轴 ----
        // 上游 maid_schedule.json：period 24000；DAY=work/idle/rest，
        // NIGHT=rest/idle/work，ALL=全天 work。这里逐点比对关键帧与边界。
        eq(MaidSchedule26.Phase.WORK, MaidSchedule26.ALL.phaseAt(0L), "ALL @0 → WORK");
        eq(MaidSchedule26.Phase.WORK, MaidSchedule26.ALL.phaseAt(23999L), "ALL @23999 → WORK");
        eq(MaidSchedule26.Phase.WORK, MaidSchedule26.DAY.phaseAt(0L), "DAY @0 → WORK");
        eq(MaidSchedule26.Phase.WORK, MaidSchedule26.DAY.phaseAt(11999L), "DAY @11999 → WORK");
        eq(MaidSchedule26.Phase.IDLE, MaidSchedule26.DAY.phaseAt(12000L), "DAY @12000 → IDLE");
        eq(MaidSchedule26.Phase.IDLE, MaidSchedule26.DAY.phaseAt(15999L), "DAY @15999 → IDLE");
        eq(MaidSchedule26.Phase.REST, MaidSchedule26.DAY.phaseAt(16000L), "DAY @16000 → REST");
        eq(MaidSchedule26.Phase.REST, MaidSchedule26.DAY.phaseAt(23999L), "DAY @23999 → REST");
        eq(MaidSchedule26.Phase.REST, MaidSchedule26.NIGHT.phaseAt(0L), "NIGHT @0 → REST");
        eq(MaidSchedule26.Phase.REST, MaidSchedule26.NIGHT.phaseAt(7999L), "NIGHT @7999 → REST");
        eq(MaidSchedule26.Phase.IDLE, MaidSchedule26.NIGHT.phaseAt(8000L), "NIGHT @8000 → IDLE");
        eq(MaidSchedule26.Phase.IDLE, MaidSchedule26.NIGHT.phaseAt(11999L), "NIGHT @11999 → IDLE");
        eq(MaidSchedule26.Phase.WORK, MaidSchedule26.NIGHT.phaseAt(12000L), "NIGHT @12000 → WORK");
        eq(MaidSchedule26.Phase.WORK, MaidSchedule26.NIGHT.phaseAt(23999L), "NIGHT @23999 → WORK");
        eq(MaidSchedule26.Phase.WORK, MaidSchedule26.DAY.phaseAt(24000L), "dayTime 归一：24000 ≡ 0");
        // 上游 data/touhou_little_maid/timeline/maid_schedule.json：
        //   NIGHT 在 12000 → work 之后没有后续关键帧，所以 23999 仍是 WORK；
        //   DAY   在 16000 → rest 之后没有后续关键帧，所以 23999 是 REST。
        // floorMod(-1, 24000) = 23999，必须等于上一条同刻断言的结果。
        // v100 初稿这里把 NIGHT 的期望误写成 REST（记成了 DAY 的收尾档），
        // 与紧邻的 "NIGHT @23999 → WORK" 自相矛盾；按上游 timeline 修正，
        // 并补一条 DAY 的对照，让两条轨道的收尾档位都被负向归一验证覆盖。
        eq(MaidSchedule26.Phase.WORK, MaidSchedule26.NIGHT.phaseAt(-1L),
                "dayTime 归一：负值 floorMod 到 23999（NIGHT 收尾 WORK）");
        eq(MaidSchedule26.Phase.REST, MaidSchedule26.DAY.phaseAt(-1L),
                "dayTime 归一：负值 floorMod 到 23999（DAY 收尾 REST）");
        check(MaidSchedule26.DAY_IDLE_AT < MaidSchedule26.DAY_REST_AT
                        && MaidSchedule26.NIGHT_IDLE_AT < MaidSchedule26.NIGHT_WORK_AT,
                "两组关键帧顺序与上游 timeline 一致");
        eq(MaidActivity.IDLE, MaidActivity.forSchedule(MaidSchedule26.DAY, 13000L),
                "三态映射：DAY 傍晚 → IDLE 活动");
        eq(MaidActivity.REST, MaidActivity.forSchedule(MaidSchedule26.NIGHT, 1000L),
                "三态映射：NIGHT 后半夜 → REST 活动");
        eq(MaidActivity.WORK, MaidActivity.forSchedule(MaidSchedule26.ALL, 20000L),
                "三态映射：ALL 全天 → WORK 活动");
        // 真机 9 参数上下文（带 dayTime）走三态；旧 8 参数走退化路径
        eq(MaidActivity.IDLE, MaidBrainEngine.scheduleActivity(
                timed(0L, 13000L, MaidSchedule26.DAY)), "真机上下文：DAY 傍晚进 IDLE");
        eq(MaidActivity.RIDE_IDLE, MaidBrainEngine.scheduleActivity(
                timedCtx(0L, 13000L, MaidSchedule26.DAY, true, false)),
                "真机上下文：坐姿 + DAY 傍晚 → RIDE_IDLE");
        check(!BrainContext.defaults().hasDayTime(), "8 参数默认上下文无精确时间");
        check(timed(0L, 0L, MaidSchedule26.ALL).hasDayTime(), "9 参数上下文带精确时间");
        // 退化路径仍与 v49 一致（防止三态改造误伤离线自检）
        eq(MaidActivity.WORK, MaidBrainEngine.scheduleActivity(plain(0)), "退化路径：ALL 白天 → WORK");
        eq(MaidActivity.REST, MaidBrainEngine.scheduleActivity(
                ctx(0, false, MaidSchedule26.DAY, false, false, true, false, false)),
                "退化路径：DAY 夜里 → REST");

        // ---- 3) tick 决策与 BrainDecision 语义 ----
        var engine = new MaidBrainEngine();
        BrainDecision d = engine.tick(plain(0));
        eq(MaidActivity.WORK, d.activity(), "默认 ALL 日程首 tick 活动为 WORK");
        check(d.work(), "WORK 决策 work=true");
        check(!d.rest(), "WORK 决策 rest=false");
        eq("WORK", d.poseName(), "WORK 渲染姿态");
        check(!d.panicking(), "无威胁时 panicking=false");
        eq(d, engine.lastDecision(), "lastDecision 与 tick 返回值一致");
        check(MaidBrainEngine.oneLine(s).contains("活动"), "统计摘要 oneLine 含活动数");
        check(d.oneLine().contains("WORK"), "决策摘要 oneLine 含活动名");

        // DAY 班夜里首 tick 会触发首次日程计算（lastScheduleUpdate 初值极小）→ REST
        BrainDecision rest = new MaidBrainEngine().tick(
                ctx(0, false, MaidSchedule26.DAY, false, false, true, false, false));
        eq(MaidActivity.REST, rest.activity(), "DAY 班夜里首 tick → REST");
        check(rest.rest(), "REST 决策 rest=true");
        check(!rest.work(), "REST 决策 work=false");
        eq("REST", rest.poseName(), "REST 渲染姿态");
        check(new BrainDecision(MaidActivity.RIDE_WORK, false).work(),
                "RIDE_WORK 仍属工作态");
        check(new BrainDecision(MaidActivity.RIDE_REST, false).rest(),
                "RIDE_REST 仍属休息态");
        eq("RIDE", new BrainDecision(MaidActivity.RIDE_IDLE, false).poseName(),
                "RIDE_* 渲染姿态统一为 RIDE");

        // ---- 4) PANIC 抢占与威胁消退后的回落 ----
        var pEngine = new MaidBrainEngine();
        BrainDecision panic = pEngine.tick(
                ctx(0, true, MaidSchedule26.ALL, false, false, true, true, false));
        eq(MaidActivity.PANIC, panic.activity(), "受伤 → PANIC 抢占 WORK");
        check(panic.panicking(), "PANIC 决策 panicking=true");
        eq("PANIC", panic.poseName(), "PANIC 渲染姿态");
        check(!panic.work(), "PANIC 不属于工作态");
        BrainDecision threat = new MaidBrainEngine().tick(
                ctx(0, true, MaidSchedule26.ALL, false, false, true, false, true));
        eq(MaidActivity.PANIC, threat.activity(), "即时威胁同样触发 PANIC");
        BrainDecision noPanic = new MaidBrainEngine().tick(
                ctx(0, true, MaidSchedule26.ALL, false, false, false, true, true));
        check(!noPanic.panicking(), "enablePanic=false 时不进入慌乱");
        eq(MaidActivity.WORK, noPanic.activity(), "关闭慌乱后按日程得到 WORK");

        long changesOnPanic = pEngine.scheduleChanges();
        BrainDecision last = null;
        for (long t = 1; t <= 130; t++) {
            last = pEngine.tick(plain(t));
        }
        check(!last.panicking(), "威胁消退后退出 PANIC");
        eq(MaidActivity.WORK, last.activity(), "退出 PANIC 后回到日程活动 WORK");
        check(pEngine.scheduleChanges() > changesOnPanic, "PANIC 回落计入 scheduleChanges");

        var transitions = new MaidBrainEngine();
        transitions.tick(timed(100, 18000, MaidSchedule26.DAY));
        eq(MaidActivity.WORK, transitions.tick(timed(101, 18000, MaidSchedule26.ALL)).activity(), "手动换班当帧生效");
        eq(MaidActivity.RIDE_WORK, transitions.tick(timedCtx(102, 18000, MaidSchedule26.ALL, true, false)).activity(), "坐下立即切骑乘变体");
        eq(MaidActivity.WORK, transitions.tick(timed(103, 18000, MaidSchedule26.ALL)).activity(), "起身立即退出骑乘变体");
        eq(MaidActivity.RIDE_REST, transitions.tick(timedCtx(104, 18000, MaidSchedule26.DAY, false, true)).activity(), "骑乘与改班同帧");
        eq(MaidActivity.REST, transitions.tick(timed(105, 18000, MaidSchedule26.DAY)).activity(), "下车立即可找床");
        eq(MaidActivity.WORK, transitions.tick(timed(2, 6000, MaidSchedule26.DAY)).activity(), "切世界时间回退后重新决策");

        // ---- 5) 20 tick 日程节流 ----
        var sEngine = new MaidBrainEngine();
        sEngine.tick(ctx(0, true, MaidSchedule26.DAY, false, false, true, false, false));
        eq(MaidActivity.WORK, sEngine.activity(), "DAY 班白天首 tick → WORK");
        // 前 19 tick 即使世界已入夜，也不该切活动（节流未到）
        for (long t = 1; t < MaidBrainEngine.SCHEDULE_UPDATE_INTERVAL; t++) {
            sEngine.tick(ctx(t, false, MaidSchedule26.DAY, false, false, true, false, false));
        }
        eq(MaidActivity.WORK, sEngine.activity(), "未满 20 tick 不切换日程活动");
        for (long t = MaidBrainEngine.SCHEDULE_UPDATE_INTERVAL; t <= 45; t++) {
            sEngine.tick(ctx(t, false, MaidSchedule26.DAY, false, false, true, false, false));
        }
        check(sEngine.scheduleChanges() >= 1, "20 tick 节流触发日程活动切换");
        eq(MaidActivity.REST, sEngine.activity(), "DAY 班切到夜里 → REST");
        eq(20L, MaidBrainEngine.SCHEDULE_UPDATE_INTERVAL, "节流常量对齐上游 gameTime - last > 20L");

        // ---- 6) RIDE 分支不移动 ----
        var rideEngine = new MaidBrainEngine();
        BrainDecision ride = rideEngine.tick(
                ctx(0, true, MaidSchedule26.ALL, false, true, true, false, false));
        eq(MaidActivity.RIDE_WORK, ride.activity(), "骑乘态首 tick → RIDE_WORK");
        check(ride.work(), "RIDE_WORK 仍判为工作态");
        eq("RIDE", ride.poseName(), "RIDE_WORK 渲染姿态为 RIDE");

        System.out.println("  小计: " + passed + " 通过 / " + failed + " 失败");
        return failed;
    }
}
