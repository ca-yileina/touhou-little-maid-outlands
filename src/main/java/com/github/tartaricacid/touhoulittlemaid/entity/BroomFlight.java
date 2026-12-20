package com.github.tartaricacid.touhoulittlemaid.entity;

/**
 * <b>扫帚飞行输入的纯函数</b>（无 Minecraft 依赖，可直接单元测试）。
 *
 * <p>把 {@code EntityBroom#fly} 里「输入 → 目标速度」这一段抽出来，原因有三：
 * <ol>
 *   <li>它是整段飞行手感的核心，出错（yaw 旋转方向、俯仰正负、速度药水倍率）
 *       在游戏里只表现为「往反方向飞」，很难定位；</li>
 *   <li>纯函数可以在 JUnit 里逐条断言，不需要启动客户端；</li>
 *   <li>实体层只负责状态与碰撞，公式改动不会牵动乘客/渲染逻辑。</li>
 * </ol>
 *
 * <p>坐标约定与 {@code EntityLivingBase#moveFlying} 一致：yaw 0 为 +Z，
 * yaw 90 为 -X；pitch 正为俯视（所以抬头时 lift 为正）。
 */
public final class BroomFlight {

    /** 有前/后输入时的基础速度（格/tick）。 */
    public static final double BASE_SPEED = 0.45D;
    /** 只有左右平移时的基础速度。 */
    public static final double STRAFE_SPEED = 0.20D;
    /** 俯仰角到垂直速度的换算系数。 */
    public static final double PITCH_TO_LIFT = 0.42D;
    /** 速度药水每级的乘算加成（对齐上游 +25%/级）。 */
    public static final double SPEED_BONUS_PER_LEVEL = 0.25D;
    /** 平视基准角：pitch=10 时垂直速度为 0。 */
    public static final float LEVEL_PITCH = 10.0F;

    private BroomFlight() {
    }

    /** 俯仰 → 垂直目标速度；pitch=10 时为 0，抬头为正。 */
    public static double lift(float pitch) {
        return -(pitch - LEVEL_PITCH) / 180.0D * PITCH_TO_LIFT;
    }

    /** 速度药水倍率；0 级为 1.0，每级 +25%。 */
    public static double speedMultiplier(int speedLevel) {
        return speedLevel <= 0 ? 1.0D : 1.0D + SPEED_BONUS_PER_LEVEL * speedLevel;
    }

    /**
     * 输入 → 目标速度向量 {@code {x, y, z}}。
     *
     * @param yaw        实体朝向（度）
     * @param pitch      视角俯仰（度，正为俯视）
     * @param forward    前后输入（-1..1，来自 {@code player.moveForward}）
     * @param strafe     左右输入（-1..1，来自 {@code player.moveStrafing}）
     * @param speedLevel 速度药水等级（0 = 无）
     */
    public static double[] targetMotion(float yaw, float pitch, double forward,
                                        double strafe, int speedLevel) {
        double x = 0.0D;
        double z = 0.0D;
        if (forward != 0.0D || strafe != 0.0D) {
            double rad = Math.toRadians(yaw);
            double sin = Math.sin(rad);
            double cos = Math.cos(rad);
            double scale = forward != 0.0D ? BASE_SPEED : STRAFE_SPEED;
            x = (strafe * cos - forward * sin) * scale;
            z = (forward * cos + strafe * sin) * scale;
        }
        double multiplier = speedMultiplier(speedLevel);
        return new double[]{x * multiplier, lift(pitch), z * multiplier};
    }
}
