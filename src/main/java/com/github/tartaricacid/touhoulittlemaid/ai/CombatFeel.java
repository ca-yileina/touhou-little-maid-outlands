package com.github.tartaricacid.touhoulittlemaid.ai;

/**
 * <b>r44：近战手感与群战节奏纯决策</b>（零 MC 依赖，可离线 JUnit 直测）。
 *
 * <p>在 r40 {@link CombatPolicy} 的战斗许可/目标粘滞框架之上，专门补玩家实战体感的四个细节，
 * 不改动 {@code CombatPolicy} 既有方法与常量（保持 r40 门禁与 JUnit 基线不变）：
 * <ol>
 *   <li><b>宽体怪/低体怪有效触及</b>：蜘蛛宽 1.4m、中心跳起又拉高 3D 距离，按 3D 中心距
 *       严格 &lt;2.0 会把壳子已经贴脸的蜘蛛判成「够不着」；这里对超过标准半宽（0.3m）的体型
 *       按比例放宽中心距并给垂直容差，标准体型僵尸/苦力怕判定与原值完全一致；</li>
 *   <li><b>击退分级</b>：苦力怕 0、蜘蛛低击退（0.14 基础），避免「一刀击飞 → 追 → 再击飞」的跑步机；</li>
 *   <li><b>贴身反咬快速切换</b>：正咬我们的怪在近处（≤2.6m）或明显更近（≥1.8m）时快速切换，
 *       只要求 4 tick 最小持有防同帧横跳，不再死等普通目标 3m 效用差；</li>
 *   <li><b>爬墙悬挂判定 + 近战贴身让位给战斗</b>：悬空爬墙蜘蛛对近战判不可达；
 *       近战在 6m 内遇到贴身怪时 FOLLOW 立即让位，不拉回 8m 再冲出去。</li>
 * </ol>
 */
public final class CombatFeel {

    /** 原版人形怪（僵尸/骷髅/苦力怕）半宽基准：半宽 0.3 时不给额外中心距加成。 */
    public static final double STANDARD_HALF_WIDTH = 0.3D;

    /** 贴身反咬切换的最小持有 tick（防同帧两个怪交替咬人造成目标抖动）。 */
    public static final long BITE_SWITCH_MIN_HOLD = 4L;

    /** 贴身威胁半径（≤2.6m 正在咬我们的怪优先于远处目标）。 */
    public static final double CLOSE_BITER_DIST = 2.6D;

    /** 近战让 FOLLOW 让位的贴身怪距离上限（格）。 */
    public static final double MELEE_CLOSE_YIELD_DIST = 6.0D;

    /** 爬墙悬挂超出女仆脚下的最小垂直高度差（格）。 */
    public static final double WALL_CLIMBER_MIN_DY = 1.2D;

    private CombatFeel() {}

    /** 半宽超过 0.3 的宽体怪（如宽 1.4m 蜘蛛半宽 0.7）增加的中心距触及；普通体型增量为 0。 */
    public static double effectiveCenterReach(double baseReach, double targetHalfWidth) {
        double extra = Math.max(0.0D, targetHalfWidth - STANDARD_HALF_WIDTH);
        return Math.max(0.5D, baseReach) + extra;
    }

    /**
     * 近战是否够得着目标（hDistSq 为水平中心距平方，dy = target.posY - maid.posY）。
     * 水平按含体型宽度的有效中心距判定，垂直允许跳起/台阶小落差容差（1.0 + height*0.5）。
     */
    public static boolean meleeStrikeAllowed(double hDistSq, double dy, double baseReach,
                                             double targetHalfWidth, double targetHeight) {
        double limit = effectiveCenterReach(baseReach, targetHalfWidth);
        double maxDy = 1.0D + Math.max(0.2D, targetHeight) * 0.5D;
        return hDistSq < limit * limit && Math.abs(dy) <= maxDy;
    }

    /** 击退强度：苦力怕 0，蜘蛛 0.14 基础，其它 0.22 基础；击退附魔仍线性加成。 */
    public static float knockbackStrength(boolean creeper, boolean spider, int kbLevel) {
        if (creeper) return 0.0F;
        float base = spider ? 0.14F : 0.22F;
        return base + Math.max(0, kbLevel) * 0.4F;
    }

    /**
     * 是否应立即切向一只正在咬我们的更近候选怪。
     * 2m 与 3m 两个同时咬我们的普通怪距离差只有 1m，不会触发切换（保持目标粘滞）。
     */
    public static boolean shouldSwitchToCloserBiter(double currentDist, double candidateDist,
                                                    boolean candidateAttackingUs, long heldTicks) {
        if (!candidateAttackingUs || candidateDist < 0.0D) return false;
        if (heldTicks < BITE_SWITCH_MIN_HOLD) return false;
        if (currentDist < 0.0D || currentDist > 40.0D) return true;
        if (candidateDist <= CLOSE_BITER_DIST && currentDist > candidateDist + 1.2D) return true;
        return currentDist - candidateDist >= 1.8D;
    }

    /**
     * 爬墙/贴墙悬挂的怪对近战是否判为够不着：脚下没有实心支撑且明显高于女仆。
     * 只限制近战，不影响远程射击爬墙蜘蛛。
     */
    public static boolean wallClimberUnreachableForMelee(double targetY, double maidY, boolean solidBelow) {
        return !solidBelow && targetY - maidY > WALL_CLIMBER_MIN_DY;
    }

    /** 近战身边有 ≤6m 的贴身合法战斗目标时，是否应立即让 FOLLOW 交还给 COMBAT。 */
    public static boolean followYieldForCloseMelee(boolean rangedTask, double targetDist, boolean targetValid) {
        return !rangedTask && targetValid && targetDist >= 0.0D && targetDist <= MELEE_CLOSE_YIELD_DIST;
    }

    /**
     * 冷却窗口内目标往外漂时是否继续微步靠近（避免站定发呆被溜）。
     * 有效边距（水平中心距 - 半宽）在 [baseEdge, reach*1.15] 之间且可见时继续推进。
     */
    public static boolean microStepDuringCooldown(double centerDist, double targetHalfWidth,
                                                  double baseReach, boolean visible, boolean meleeReady) {
        if (meleeReady || !visible) return false;
        double limit = effectiveCenterReach(baseReach, targetHalfWidth);
        double trigger = Math.max(1.0D, limit - 0.3D);
        return centerDist >= trigger && centerDist <= limit + 1.5D;
    }
}
