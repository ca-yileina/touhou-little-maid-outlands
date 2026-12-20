package com.github.tartaricacid.touhoulittlemaid.playbook;

/**
 * 战斗距离 / 弹道 / 蓄力数值 —— 对齐 26.1.2 上游默认值。
 *
 * <p>上游把远程射程放在 MaidConfig：BowRange=48、CrossbowRange=64、
 * DanmakuRange=64、TridentRange=48；1.12.2 侧此前所有攻击任务共用
 * 16 格的近战工作半径，远程女仆只能贴到 14~16 格才开火。这里按任务
 * 拆开默认搜索半径，并把走位基准、弓蓄力、弹幕伤害/弹速/精度收成纯函数，
 * 便于 JUnit 直接验证。
 */
public final class CombatRange26 {
    public static final double MELEE_SEARCH = 16.0D;
    public static final double BOW_SEARCH = 48.0D;
    public static final double CROSSBOW_SEARCH = 64.0D;
    public static final double DANMAKU_SEARCH = 64.0D;
    public static final double TRIDENT_SEARCH = 48.0D;

    public static final double BOW_STRAFE = 15.0D;
    public static final double CROSSBOW_STRAFE = 8.0D;
    public static final double DANMAKU_STRAFE = 15.0D;
    public static final double TRIDENT_STRAFE = 8.0D;

    public static final int BOW_DRAW_BASE = 20;
    public static final int BOW_DRAW_QUICK_CHARGE_STEP = 5;

    public static final float DANMAKU_BASE_SPEED = 0.6F;
    public static final float DANMAKU_DISTANCE_SPEED_CAP = 2.4F;
    public static final float DANMAKU_SINGLE = 2.0F;
    public static final float DANMAKU_MULTISHOT = 2.2F;
    public static final float DANMAKU_FAN = 2.2F;
    public static final float DANMAKU_WIDE_FAN = 2.5F;

    /** 上游近战要求严格小于触及距离。远程保留包含射程端点的判定。 */
    public static boolean needsApproach(double distance, double reach, boolean ranged, boolean visible) {
        return !visible || !(ranged ? distance <= reach : distance < reach);
    }

    private CombatRange26() {}

    /** 是否是四个远程攻击任务。 */
    public static boolean isRangedTask(String taskId) {
        String id = taskId == null ? "" : taskId;
        return "ranged_attack".equals(id) || "crossbow_attack".equals(id)
                || "danmaku_attack".equals(id) || "trident_attack".equals(id);
    }

    /**
     * 目标搜索 / 攻击锁定的水平半径。
     * 远程任务固定使用上游武器射程（MaidConfig.BOW_RANGE 等），不随工作半径缩放；
     * 近战任务才使用配置后的工作半径（meleeRange）。
     */
    public static double searchRadius(String taskId, int configuredRadius, double meleeRange) {
        String id = taskId == null ? "" : taskId;
        return switch (id) {
            case "ranged_attack" -> BOW_SEARCH;
            case "crossbow_attack" -> CROSSBOW_SEARCH;
            case "danmaku_attack" -> DANMAKU_SEARCH;
            case "trident_attack" -> TRIDENT_SEARCH;
            default -> meleeRange;
        };
    }

    /** 走位时希望维持的距离（上游武器 default projectile range / 三叉戟岗位半径 8）。 */
    public static double strafeRange(String taskId) {
        String id = taskId == null ? "" : taskId;
        return switch (id) {
            case "ranged_attack" -> BOW_STRAFE;
            case "crossbow_attack" -> CROSSBOW_STRAFE;
            case "danmaku_attack" -> DANMAKU_STRAFE;
            case "trident_attack" -> TRIDENT_STRAFE;
            default -> MELEE_SEARCH;
        };
    }

    /** 弓蓄力 tick：上游 20 - quickCharge*5，等级 > 4 立即满蓄力。 */
    public static int bowDrawTicks(int quickCharge) {
        if (quickCharge > 4) return 0;
        return Math.max(0, BOW_DRAW_BASE - Math.max(0, quickCharge) * BOW_DRAW_QUICK_CHARGE_STEP);
    }

    /** 26.1 TaskDanmakuAttack 的三档基础伤害倍率（distanceFactor 取满蓄力 1.0）。 */
    public static float danmakuDamage(float baseAttack, int enemyCount, boolean multishot) {
        if (enemyCount <= 1) {
            return baseAttack * (multishot ? DANMAKU_MULTISHOT : DANMAKU_SINGLE);
        }
        if (enemyCount <= 5) return baseAttack * DANMAKU_FAN;
        return baseAttack * DANMAKU_WIDE_FAN;
    }

    /** 弹幕速度：0.3 * (distanceFactor + 1) * (speedy + 1) + 距离加成。 */
    public static float danmakuSpeedLevel(int speedLevel, double distance) {
        double boost = Math.max(0.0D, Math.min(DANMAKU_DISTANCE_SPEED_CAP, distance / 40.0D - 0.4D));
        return (float) (DANMAKU_BASE_SPEED * Math.max(1, speedLevel) + boost);
    }

    public static float danmakuSpeed(int speedy, double distance) {
        return danmakuSpeedLevel(speedy + 1, distance);
    }

    /** 弹幕散布：上游写成 (1 - clamp(distance/100, 0, 0.8)) / 5。 */
    public static float danmakuInaccuracy(double distance) {
        double t = Math.max(0.0D, Math.min(0.8D, distance / 100.0D));
        return (float) ((1.0D - t) / 5.0D);
    }

    /** 箭矢散布：上游 1 - clamp(distance/100, 0, 0.9)。 */
    public static float bowInaccuracy(double distance) {
        double t = Math.max(0.0D, Math.min(0.9D, distance / 100.0D));
        return (float) (1.0D - t);
    }

    /** 箭矢初速：上游 clamp(distance / 10, 1.6, 3.2)。 */
    public static float bowArrowSpeed(double distance) {
        return (float) Math.max(1.6D, Math.min(3.2D, distance / 10.0D));
    }
}
