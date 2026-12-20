package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.Locale;

/**
 * 对齐 26.1 {@code entity/ai/brain/MaidSchedule} 的日程模式。
 *
 * <p>26.1 里它是 {@code StringRepresentable} 枚举，通过 EnvironmentAttribute
 * 把 DAY/NIGHT/ALL 映射到不同的 Brain Activity；1.12.2 没有 Brain 体系，
 * 这里保留同样的三个语义值，由 {@code MaidTaskState} 的有限状态机在 tick 中判定。
 *
 * <p><b>v100：补齐 26.1 的 24000 tick 三态时间轴。</b>上游的真实日程不是
 * 「白天 / 夜晚」二分，而是 {@code data/touhou_little_maid/timeline/maid_schedule.json}
 * 里按世界时间排布的关键帧（{@code period_ticks = 24000}）：
 * <pre>
 *   ALL    : 0        → work   （全天工作）
 *   DAY    : 0        → work
 *            12000    → idle   （傍晚待命）
 *            16000    → rest   （入夜休息）
 *   NIGHT  : 0        → rest   （后半夜休息）
 *            8000     → idle   （清晨待命）
 *            12000    → work   （白天工作）
 * </pre>
 * v49~v99 只用一个 {@code World.isDaytime()} 布尔把整切成 WORK / REST 两段，
 * 结果 {@code IDLE} 活动在 ALL 与 DAY 日程下<b>永远不可达</b>，女仆没有
 * 「傍晚闲下来」这一档，玩法明显生硬。{@link #phaseAt(long)} 把上游关键帧
 * 原样落到 1.12.2，{@code BrainContext.dayTime()} 提供精确世界时间。
 */
public enum MaidSchedule26 {
    DAY, NIGHT, ALL;

    /** 26.1 {@code maid_schedule.json} 的 {@code period_ticks}。 */
    public static final long PERIOD_TICKS = 24000L;

    /** DAY 日程：0..12000 work，12000..16000 idle，16000..24000 rest。 */
    public static final long DAY_IDLE_AT = 12000L;
    public static final long DAY_REST_AT = 16000L;

    /** NIGHT 日程：0..8000 rest，8000..12000 idle，12000..24000 work。 */
    public static final long NIGHT_IDLE_AT = 8000L;
    public static final long NIGHT_WORK_AT = 12000L;

    /** 上游 timeline 的三种 {@code Activity} 值（{@code minecraft:work/idle/rest}）。 */
    public enum Phase { WORK, IDLE, REST }

    /** 对齐 26.1 的 {@code getSerializedName()}。 */
    public String serializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static MaidSchedule26 fromSerialized(String raw) {
        return valueOf(raw.toUpperCase(Locale.ROOT));
    }

    /**
     * <b>按世界时间取当前活动档位</b>（v100）—— 26.1
     * {@code EnvironmentAttribute<Activity>} 的 1.12.2 等价实现。
     *
     * <p>{@code dayTime} 允许是任意 long（服务器 {@code getWorldTime()} 会一直累加，
     * {@code /time set} 也能改），这里先 {@code floorMod} 归一到 [0, 24000)，
     * 与上游 timeline 的取模语义一致。
     */
    public Phase phaseAt(long dayTime) {
        long t = Math.floorMod(dayTime, PERIOD_TICKS);
        return switch (this) {
            case ALL -> Phase.WORK;
            case DAY -> t < DAY_IDLE_AT ? Phase.WORK
                    : (t < DAY_REST_AT ? Phase.IDLE : Phase.REST);
            case NIGHT -> t < NIGHT_IDLE_AT ? Phase.REST
                    : (t < NIGHT_WORK_AT ? Phase.IDLE : Phase.WORK);
        };
    }

    /**
     * 该日程下当前是否应当工作（isDay 由世界的白天判定提供）。
     *
     * <p>v100 起委托给 {@link #phaseAt(long)}，用「白天 6000 / 夜晚 18000」
     * 两个代表时刻判定，保证与三态时间轴不再出现两套互相矛盾的结论；
     * 但这个方法只用于离线自测与界面显示，真机决策一律走 {@code phaseAt}。
     */
    public boolean activeAt(boolean isDay) {
        return phaseAt(isDay ? 6000L : 18000L) == Phase.WORK;
    }
}
