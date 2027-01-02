package com.github.tartaricacid.touhoulittlemaid.playbook;

/**
 * 三槽岗位点与半径纯规则（零 MC 依赖，供 JUnit 直测）。
 *
 * <p>对齐上游 26.1 {@code SchedulePos} + {@code ItemKappaCompass.getPoint}：
 * WORK / IDLE / REST 三档活动各有一个岗位点与半径（默认 12 / 6 / 6）；
 * 缺槽回退顺序为「当前槽 → IDLE → WORK」（WORK 槽缺时只回退 IDLE，不回退 REST），
 * {@code ALL} 日程恒映射到 WORK。
 */
public final class MaidSchedulePosPolicy {

    public static final int DEFAULT_WORK_RADIUS = 12;
    public static final int DEFAULT_IDLE_RADIUS = 6;
    public static final int DEFAULT_REST_RADIUS = 6;

    public static final int WORK_RADIUS_MIN = 3;
    public static final int WORK_RADIUS_MAX = 64;
    public static final int IDLE_RADIUS_MIN = 3;
    public static final int IDLE_RADIUS_MAX = 32;
    public static final int REST_RADIUS_MIN = 3;
    public static final int REST_RADIUS_MAX = 32;

    public enum Slot {
        WORK(DEFAULT_WORK_RADIUS),
        IDLE(DEFAULT_IDLE_RADIUS),
        REST(DEFAULT_REST_RADIUS);

        private final int defaultRadius;

        Slot(int defaultRadius) {
            this.defaultRadius = defaultRadius;
        }

        public int defaultRadius() {
            return defaultRadius;
        }
    }

    public record Target(int x, int y, int z, int radius, Slot slot, boolean exact) {
    }

    private MaidSchedulePosPolicy() {
    }

    public static Slot slotForPhase(MaidSchedule26.Phase phase) {
        if (phase == null) return Slot.WORK;
        return switch (phase) {
            case WORK -> Slot.WORK;
            case IDLE -> Slot.IDLE;
            case REST -> Slot.REST;
        };
    }

    public static Slot slotForDayTime(MaidSchedule26 schedule, long dayTime) {
        MaidSchedule26 sched = schedule == null ? MaidSchedule26.ALL : schedule;
        return slotForPhase(sched.phaseAt(dayTime));
    }

    public static int defaultRadius(Slot slot) {
        return (slot == null ? Slot.WORK : slot).defaultRadius();
    }

    public static int clampRadius(Slot slot, int raw) {
        Slot s = slot == null ? Slot.WORK : slot;
        return switch (s) {
            case WORK -> Math.max(WORK_RADIUS_MIN, Math.min(WORK_RADIUS_MAX, raw));
            case IDLE -> Math.max(IDLE_RADIUS_MIN, Math.min(IDLE_RADIUS_MAX, raw));
            case REST -> Math.max(REST_RADIUS_MIN, Math.min(REST_RADIUS_MAX, raw));
        };
    }

    /**
     * 按上游 {@code getPoint} 回退顺序选岗位点：当前槽缺失 → IDLE → WORK。
     * 三个坐标参数均为 int[3]，null 代表该槽未写入。
     */
    public static Target resolve(Slot wanted, int[] work, int[] idle, int[] rest,
                                 int workRadius, int idleRadius, int restRadius) {
        Slot slot = wanted == null ? Slot.WORK : wanted;
        int[] found = null;
        int r = defaultRadius(slot);
        boolean exact = false;
        switch (slot) {
            case WORK:
                if (work != null) {
                    found = work;
                    r = workRadius;
                    exact = true;
                } else if (idle != null) {
                    found = idle;
                    r = idleRadius;
                }
                break;
            case IDLE:
                if (idle != null) {
                    found = idle;
                    r = idleRadius;
                    exact = true;
                } else if (work != null) {
                    found = work;
                    r = workRadius;
                }
                break;
            case REST:
            default:
                if (rest != null) {
                    found = rest;
                    r = restRadius;
                    exact = true;
                } else if (idle != null) {
                    found = idle;
                    r = idleRadius;
                } else if (work != null) {
                    found = work;
                    r = workRadius;
                }
                break;
        }
        if (found == null) return null;
        return new Target(found[0], found[1], found[2], clampRadius(slot, r), slot, exact);
    }

    /** 对齐上游 SchedulePos：距当前岗位平方距离 > (radius + 4)^2 才需要回岗。 */
    public static boolean needsReturn(double distanceSq, int radius) {
        double limit = radius + 4.0D;
        return distanceSq > limit * limit;
    }

    /** 距离超过 max(64, 4*radius) 时优先走安全传送而非长距离硬寻路。 */
    public static double teleportThreshold(int radius) {
        return Math.max(64.0D, radius * 4.0D);
    }
}
