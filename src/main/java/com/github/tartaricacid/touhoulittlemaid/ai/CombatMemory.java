package com.github.tartaricacid.touhoulittlemaid.ai;

/** 战斗事件按来源实体的年龄计算，追击预算只在执行战斗的帧内推进。 */
public final class CombatMemory {
    public static final int EVENT_TICKS = 100;
    private static final int LOST_SIGHT_LIMIT = 80;
    private static final int DETOUR_LIMIT = 160;
    private int blind;
    private int detour;
    private double nearest = Double.POSITIVE_INFINITY;

    /** 1.12.2 的两个攻击时间戳均由对应实体的 ticksExisted 写入。 */
    public static int age(int actorTick, int eventTick) {
        int elapsed = actorTick - eventTick;
        return elapsed >= 0 && elapsed < EVENT_TICKS ? elapsed : Integer.MAX_VALUE;
    }

    /** 同时遇袭时保留当前目标；旧事件不压过明显更新的威胁。 */
    public static <T> T defend(T current, T selfThreat, int selfAge, T ownerThreat, int ownerAge) {
        if (selfThreat == null || selfAge >= EVENT_TICKS) {
            return ownerAge < EVENT_TICKS ? ownerThreat : null;
        }
        if (ownerThreat == null || ownerAge >= EVENT_TICKS) return selfThreat;
        if (Math.abs(ownerAge - selfAge) <= 5) {
            return current == ownerThreat ? ownerThreat : selfThreat;
        }
        return ownerAge < selfAge ? ownerThreat : selfThreat;
    }

    /** 位移能给正常绕障留时间，但不能无限续期。 */
    public boolean exhausted(boolean visible, boolean inReach, double distance) {
        if (visible && inReach) {
            reset();
            return false;
        }
        blind = visible ? 0 : blind + 1;
        if (distance < nearest - 0.25D) {
            nearest = distance;
            detour = 0;
        } else {
            detour++;
        }
        return blind >= LOST_SIGHT_LIMIT || detour >= DETOUR_LIMIT;
    }

    public void reset() {
        nearest = Double.POSITIVE_INFINITY;
        blind = 0;
        detour = 0;
    }
}
