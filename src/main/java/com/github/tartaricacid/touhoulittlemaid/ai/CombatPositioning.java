package com.github.tartaricacid.touhoulittlemaid.ai;

/**
 * r40 远程距离保持带与侧移纯函数（零 Minecraft 依赖）。
 *
 * <p>替换本地从上游继承的 {@code 0.2/0.5} 阈值模式：旧模式把 {@code forward} 三元式写成
 * {@code strafeBackwards ? -0.5 : 0.5}，导致弓在 7.5 格以外一直朝怪推进、在 3~7.5 格拉锯，
 * 弩更是在 1.6~4 格贴脸。这里改成显式保持带：
 * <ul>
 *   <li>{@code distance < retreatLine}（含苦力怕 9/15 与引雷 6 格底线）→ {@code forward=-0.55} 边退边打；</li>
 *   <li>{@code retreatLine <= distance <= holdAbove}（武器保持带内且可见）→ {@code forward=0} 纯横向侧移；</li>
 *   <li>{@code distance > holdAbove} 但仍在武器射程内且可见 → 寻路接近（实体层走 A*，进带即停）；</li>
 *   <li>超出武器射程或视线丢失超过宽限 → 寻路接近，实体层负责取消拉弓。</li>
 * </ul>
 *
 * <p>约定：返回记录的 {@code forward} 正数朝目标、负数背离目标；传给原版
 * {@code EntityMoveHelper.strafe(forward, strafe)} 时保持同序（javap 已核 1.12.2 参数表）。
 */
public final class CombatPositioning {

    /** 弓因短暂遮挡（柱/树/门）保持拉弓的最大无视线 tick 数；执行器的 10 tick 换目标仍优先。 */
    public static final int BOW_SIGHT_GRACE = 24;

    /** 侧移/退避落点探测距离（格）。 */
    public static final double STRAFE_PROBE_DISTANCE = 1.1D;

    /** 射击时允许的移动前向分量与纯横移速度分量。 */
    public static final float BACK_OFF_FORWARD = -0.55F;
    public static final float LATERAL_STRAFE = 0.5F;

    public record RangedMove(float forward, float strafe, boolean pathApproach, boolean retreating) {
        public static final RangedMove PATH_APPROACH = new RangedMove(0.0F, 0.0F, true, false);
        public static final RangedMove STOP = new RangedMove(0.0F, 0.0F, false, false);
    }

    private CombatPositioning() {}

    /** 任务基础后退线（格），不含苦力怕/引雷动态底线。 */
    public static double baseRetreatLine(String taskId) {
        return switch (taskId == null ? "" : taskId) {
            case "crossbow_attack", "trident_attack" -> 6.0D;
            default -> 7.5D; // bow / danmaku / 未知远程默认
        };
    }

    /** 任务保持带外沿：超过它就走寻路接近，不再慢慢往前蹭。 */
    public static double holdAbove(String taskId) {
        return switch (taskId == null ? "" : taskId) {
            case "crossbow_attack", "trident_attack" -> 13.0D;
            default -> 18.0D; // bow / danmaku
        };
    }

    /** 综合最小保持距离（苦力怕 9/15、引雷 6 格等底线取最大）。 */
    public static double effectiveRetreatLine(String taskId, double minKeepDistance) {
        return Math.max(baseRetreatLine(taskId), Math.max(0.0D, minKeepDistance));
    }

    /**
     * 远程每 tick 走位决策（只在武器射程内、保持/后退逻辑由本类给出）。
     *
     * @param visible 是否看见目标（弓蓄力短暂遮挡期间 visible=false 时不走寻路冲撞，原地慢侧移保持拉弓）
     * @param minKeepDistance 苦力怕/引雷等最小保持底线（无则传 0）
     * @param clockwise 当前偏好的侧移方向（true 对应 strafe 正方向）
     * @param positiveSideSafe / negativeSideSafe 实体层对 strafe 正/负两个方向落点安全的探测结果
     */
    public static RangedMove rangedMove(String taskId, double distance, double searchRange,
                                        boolean visible, double minKeepDistance,
                                        boolean clockwise,
                                        boolean positiveSideSafe, boolean negativeSideSafe) {
        if (!(distance >= 0.0D) || Double.isNaN(distance)) return RangedMove.PATH_APPROACH;
        if (distance > searchRange) return RangedMove.PATH_APPROACH;

        double retreatLine = effectiveRetreatLine(taskId, minKeepDistance);
        float side = chooseSideStrafe(clockwise, positiveSideSafe, negativeSideSafe);

        if (distance < retreatLine) {
            return new RangedMove(BACK_OFF_FORWARD, side, false, true);
        }
        if (!visible) {
            // 弓视线宽限期内：径向不前冲也不退远，只做安全横移找视角，拉弓不中断。
            return new RangedMove(0.0F, side, false, false);
        }
        if (distance <= holdAbove(taskId)) {
            return new RangedMove(0.0F, side, false, false);
        }
        return RangedMove.PATH_APPROACH;
    }

    /**
     * 弓是否应放弃当前蓄力：只有超出射程、或连续看不见超过宽限才取消。
     * 短暂遮挡期间不返回 true（实体层保证未恢复视线不发射）。
     */
    public static boolean shouldAbortBowDraw(double distance, double searchRange, int unseenTicks) {
        return distance > searchRange || unseenTicks >= BOW_SIGHT_GRACE;
    }

    /** 根据正/负侧移方向安全性选择 strafe 分量；两侧都危险返回 0（不侧移）。 */
    public static float chooseSideStrafe(boolean clockwise, boolean positiveSideSafe, boolean negativeSideSafe) {
        if (clockwise) {
            if (positiveSideSafe) return LATERAL_STRAFE;
            return negativeSideSafe ? -LATERAL_STRAFE : 0.0F;
        } else {
            if (negativeSideSafe) return -LATERAL_STRAFE;
            return positiveSideSafe ? LATERAL_STRAFE : 0.0F;
        }
    }

    /** 侧移向量（与 MC rotationYaw 约定一致：前向 = (-sin yaw, cos yaw)，正 strafe = (cos yaw, sin yaw)）。 */
    public static double strafeVectorX(float yawDegrees, float forward, float strafe) {
        double r = Math.toRadians(yawDegrees);
        return forward * -Math.sin(r) + strafe * Math.cos(r);
    }

    public static double strafeVectorZ(float yawDegrees, float forward, float strafe) {
        double r = Math.toRadians(yawDegrees);
        return forward * Math.cos(r) + strafe * Math.sin(r);
    }

    /** 选点偏移后应翻转侧移方向：优先方向不安全而另一方向安全。 */
    public static boolean shouldFlipStrafeDirection(boolean clockwise, boolean positiveSideSafe, boolean negativeSideSafe) {
        return chooseSideStrafe(clockwise, positiveSideSafe, negativeSideSafe)
                * (clockwise ? 1.0F : -1.0F) < 0.0F;
    }

    /** 后方落点不安全（悬崖/岩浆）时不往后退：退避分量清零，只保留安全的横移。 */
    public static RangedMove clampBackSafety(RangedMove move, boolean backSafe) {
        if (move == null || !move.retreating() || backSafe) return move;
        return new RangedMove(0.0F, move.strafe(), false, true);
    }

    public record Lead(double dx, double dz) {}

    /** 无重力直线弹的简单线性提前量：按目标每 tick 位移外推飞行时间，夹住异常速度防瞬移误判。 */
    public static Lead linearLead(double targetMotionX, double targetMotionZ, double distance, double arrowSpeed) {
        double speed = Math.max(0.5D, Math.min(4.0D, arrowSpeed));
        double ticks = Math.min(30.0D, Math.max(0.0D, distance) / speed);
        double mx = Math.max(-0.6D, Math.min(0.6D, targetMotionX));
        double mz = Math.max(-0.6D, Math.min(0.6D, targetMotionZ));
        return new Lead(mx * ticks * 0.75D, mz * ticks * 0.75D);
    }
}
