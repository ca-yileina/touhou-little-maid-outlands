package com.github.tartaricacid.touhoulittlemaid.playbook;

/**
 * 水下三维寻路与竖直推进的纯规则（零 Minecraft 依赖，便于 JUnit 直接验证）。
 */
public final class UnderwaterNavPolicy {

    /** 普通水下寻路搜索半径与节点预算（区别于缺氧换气的 16 / 2048）。 */
    public static final int WATER_NAV_RANGE = 24;
    public static final int WATER_NAV_BUDGET = 4096;

    /** 水下路径节点超时与重算间隔。 */
    public static final int NODE_TIMEOUT = 35;
    public static final int RESCAN_INTERVAL = 8;

    /** 缺氧连续不可解时的「安全余量」与已到达呼吸水面后的交还阈值。 */
    public static final int BREATH_TRIGGER_AIR = 100;
    public static final int BREATH_RELEASE_AIR = 140;
    public static final int POTION_TRIGGER_AIR = 80;
    public static final int LONG_BREATH_ROUTE_REMAINING = 12;

    private UnderwaterNavPolicy() {}

    /**
     * 水下相邻格纯几何过滤：只允许六向邻接，禁止「水中斜向上一格直接出水」的斜上岸边
     * （对齐上游 {@code MaidUnderWaterNodeEvaluator#isNeighborValid}）。
     */
    public static boolean isCardinalStep(int dx, int dy, int dz) {
        int manhattan = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
        return manhattan == 1;
    }

    /** 六向方向表（先水平后垂直，顺序固定便于稳定复现）。 */
    public static int[][] neighborOffsets() {
        return new int[][]{
                {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1},
                {0, 1, 0}, {0, -1, 0}
        };
    }

    /** 三维曼哈顿时长启发式，保证 A* 不会过度贪垂直。 */
    public static int heuristic(int x1, int y1, int z1, int x2, int y2, int z2) {
        return Math.abs(x1 - x2) + Math.abs(y1 - y2) + Math.abs(z1 - z2);
    }

    /** 水平距离容差判定：到达节点中心附近即可推进。 */
    public static boolean reachedNode(double dx, double dy, double dz) {
        return dx * dx + dz * dz < 0.09D && Math.abs(dy) < 0.45D;
    }

    /**
     * 缺氧接管退出阈值：补满到 {@link #BREATH_RELEASE_AIR} 才交还，避免刚过 100
     * 就被跟随拉回水底形成「换气—回潜—缺氧」抖动。
     */
    public static boolean shouldReleaseBreath(int air, boolean waterBreathingOrBauble,
                                              boolean inWater, boolean canBrainMoving) {
        if (!inWater || !canBrainMoving || waterBreathingOrBauble) return true;
        return air >= BREATH_RELEASE_AIR;
    }

    /**
     * 是否优先喝水肺药水：只在缺氧且无补氧路线（或剩余绕路很长）且空气低于
     * {@link #POTION_TRIGGER_AIR} 时饮用，避免把药水浪费在几步就能到的侧向出口上。
     */
    public static boolean shouldDrinkPotion(int air, boolean hasWaterBreathingOrBauble,
                                            boolean routeAvailable, int remainingWaypoints,
                                            boolean alreadyDrinking) {
        if (alreadyDrinking || hasWaterBreathingOrBauble || air >= POTION_TRIGGER_AIR || air < 0) {
            return false;
        }
        return !routeAvailable || remainingWaypoints > LONG_BREATH_ROUTE_REMAINING;
    }
}
