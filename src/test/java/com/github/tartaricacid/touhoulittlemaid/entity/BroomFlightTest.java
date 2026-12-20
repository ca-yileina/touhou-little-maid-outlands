package com.github.tartaricacid.touhoulittlemaid.entity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link BroomFlight} 的数值契约测试（不启动 Minecraft）。
 *
 * <p>扫帚「往反方向飞」在游戏里很难靠肉眼定位，因此把 yaw 旋转方向、
 * 俯仰升降正负、速度药水倍率三条最容易写反的公式固化成断言。
 */
class BroomFlightTest {

    private static final double EPS = 1e-9;

    @Test
    void forwardAtYawZeroGoesPositiveZ() {
        double[] v = BroomFlight.targetMotion(0.0F, 10.0F, 1.0D, 0.0D, 0);
        assertEquals(0.0D, v[0], EPS, "yaw=0 不应有 X 分量");
        assertEquals(BroomFlight.BASE_SPEED, v[2], EPS, "yaw=0 向前应走 +Z");
        assertEquals(0.0D, v[1], EPS, "平视时垂直速度应为 0");
    }

    @Test
    void forwardAtYawNinetyGoesNegativeX() {
        double[] v = BroomFlight.targetMotion(90.0F, 10.0F, 1.0D, 0.0D, 0);
        assertEquals(-BroomFlight.BASE_SPEED, v[0], EPS, "yaw=90 向前应走 -X（西方）");
        assertEquals(0.0D, v[2], EPS);
    }

    @Test
    void backwardGoesNegativeZ() {
        double[] v = BroomFlight.targetMotion(0.0F, 10.0F, -1.0D, 0.0D, 0);
        assertTrue(v[2] < 0.0D, "后退应为 -Z");
    }

    @Test
    void strafeUsesStrafeSpeed() {
        double[] v = BroomFlight.targetMotion(0.0F, 10.0F, 0.0D, 1.0D, 0);
        assertEquals(BroomFlight.STRAFE_SPEED, v[0], EPS, "yaw=0 向左应为 -X 方向的反向（+X）");
        assertEquals(0.0D, v[2], EPS);
    }

    @Test
    void lookingUpClimbsAndLookingDownDives() {
        assertTrue(BroomFlight.lift(-30.0F) > 0.0D, "抬头（pitch<10）应上升");
        assertTrue(BroomFlight.lift(45.0F) < 0.0D, "低头（pitch>10）应下降");
        assertEquals(0.0D, BroomFlight.lift(10.0F), EPS, "平视基准角应为 0");
    }

    @Test
    void speedPotionMultipliesHorizontalOnly() {
        double[] base = BroomFlight.targetMotion(0.0F, 10.0F, 1.0D, 0.0D, 0);
        double[] one = BroomFlight.targetMotion(0.0F, 10.0F, 1.0D, 0.0D, 1);
        double[] two = BroomFlight.targetMotion(0.0F, 10.0F, 1.0D, 0.0D, 2);

        assertEquals(base[2] * 1.25D, one[2], EPS, "速度 I 应 ×1.25");
        assertEquals(base[2] * 1.50D, two[2], EPS, "速度 II 应 ×1.5");
        assertEquals(0.0D, one[1], EPS, "速度药水不应改变垂直速度");
    }

    @Test
    void zeroInputHoversAtLevelPitch() {
        double[] v = BroomFlight.targetMotion(0.0F, 10.0F, 0.0D, 0.0D, 0);
        assertEquals(0.0D, v[0], EPS);
        assertEquals(0.0D, v[1], EPS);
        assertEquals(0.0D, v[2], EPS);
    }
}
