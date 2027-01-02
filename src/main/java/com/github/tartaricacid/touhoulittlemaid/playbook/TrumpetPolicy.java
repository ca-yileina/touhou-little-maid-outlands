package com.github.tartaricacid.touhoulittlemaid.playbook;

/**
 * 小号（trumpet）安全召唤落点纯规则（零 MC 依赖）。
 */
public final class TrumpetPolicy {

    public static final int CHARGE_TICKS = 20;
    public static final int COOLDOWN_TICKS = 200;

    /** 玩家周围的候选偏移 (dx, dz)，按由近到远排序，最多 24 个候选。 */
    public static final int[][] OFFSETS = {
        {0, 0},
        {-1, -1}, {1, -1}, {-1, 1}, {1, 1},
        {-2, 0}, {2, 0}, {0, -2}, {0, 2},
        {-2, -1}, {2, -1}, {-2, 1}, {2, 1},
        {-1, -2}, {1, -2}, {-1, 2}, {1, 2},
        {-2, -2}, {2, -2}, {-2, 2}, {2, 2},
        {-3, 0}, {3, 0}, {0, -3}, {0, 3}
    };

    /** 每个 (dx,dz) 列尝试的纵向偏移，保证多女仆能分层站在楼梯/平台上。 */
    public static final int[] DY_ORDER = {0, 1, -1, 2, 3, -2};

    private TrumpetPolicy() {
    }
}
