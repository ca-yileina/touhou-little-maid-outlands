package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.UUID;

/**
 * 5×5 野餐垫的纯座位/占地规则（零 Minecraft 依赖）。
 *
 * <p>上游垫子铺 5×5 共 25 格（中心 ±2 格），四个角座位索引 0..3 对应
 * {@code sitPosition} 偏移（相对中心外扩 2 格），座位 UUID 记在中心 TE 的
 * 4 元数组里。这里集中定义 25 格偏移、四角座位坐标、满员判定与自动起身的
 * 座位存活 tick 上限，便于单测和真机自检共用同一份契约。
 */
public final class PicnicSeatPolicy {

    public static final int RADIUS = 2;
    public static final int SIDE_LENGTH = 5;
    public static final int CELL_COUNT = 25;
    public static final int SEAT_COUNT = 4;
    public static final int MAX_SIT_TICKS = 240;
    public static final double ARRIVE_SQ = 2.4D * 2.4D;

    private static final int[][] SEAT_OFFSETS = {
            {2, 2}, {-2, 2}, {-2, -2}, {2, -2}
    };

    private PicnicSeatPolicy() {
    }

    public static int[][] cellOffsets() {
        int[][] out = new int[CELL_COUNT][2];
        int idx = 0;
        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                out[idx++] = new int[]{dx, dz};
            }
        }
        return out;
    }

    public static double seatOffsetX(int seatIndex) {
        checkIndex(seatIndex);
        return SEAT_OFFSETS[seatIndex][0];
    }

    public static double seatOffsetZ(int seatIndex) {
        checkIndex(seatIndex);
        return SEAT_OFFSETS[seatIndex][1];
    }

    /** 面向垫子中心的水平 yaw（MC 约定：+Z 为 0，+X 为 90）。 */
    public static float yawFacingCenter(int seatIndex) {
        checkIndex(seatIndex);
        double dx = -SEAT_OFFSETS[seatIndex][0];
        double dz = -SEAT_OFFSETS[seatIndex][1];
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    public static boolean withinHomeRadius(double dx, double dz, double radius) {
        return dx * dx + dz * dz <= radius * radius;
    }

    public static int findFreeSeatIndex(UUID[] seats, boolean[] alive) {
        for (int i = 0; i < SEAT_COUNT; i++) {
            UUID id = seats != null && i < seats.length ? seats[i] : null;
            boolean occupied = id != null && (alive == null || i >= alive.length || alive[i]);
            if (!occupied) {
                return i;
            }
        }
        return -1;
    }

    public static boolean shouldAutoDismount(int ticksExistedOnSeat, boolean anchorAlive, boolean inDanger) {
        return inDanger || !anchorAlive || ticksExistedOnSeat >= MAX_SIT_TICKS;
    }

    private static void checkIndex(int index) {
        if (index < 0 || index >= SEAT_COUNT) {
            throw new IllegalArgumentException("seatIndex=" + index);
        }
    }
}
