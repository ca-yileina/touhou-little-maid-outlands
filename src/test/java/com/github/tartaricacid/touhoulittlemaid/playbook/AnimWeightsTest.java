package com.github.tartaricacid.touhoulittlemaid.playbook;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link AnimWeights} 的过渡契约（不启动 Minecraft）。
 *
 * <p>三个函数一旦写错，表现都是「动画还是僵」：
 * <ul>
 *   <li>{@code approach} 若越过目标，权重会在 0/1 之间过冲再弹回，
 *       坐着坐着腿抽一下；</li>
 *   <li>{@code approach} 若用指数逼近，永远差一点，姿势软绵绵地漂；</li>
 *   <li>{@code lerp} 若不夹紧 partial，渲染线程偶发传入越界值时姿态会瞬移。</li>
 * </ul>
 * 这些在游戏里都只是"看起来怪"，不会有异常、不会有日志，所以必须靠单测钉死。
 */
class AnimWeightsTest {

    private static final float EPS = 1.0E-6F;

    @Test
    void approachReachesTargetInFixedSteps() {
        float w = 0.0F;
        for (int i = 0; i < 4; i++) {
            w = AnimWeights.approach(w, 1.0F, 0.25F);
        }
        assertEquals(1.0F, w, EPS, "0.25 步长应在 4 tick 后到达 1");
    }

    @Test
    void approachDoesNotOvershoot() {
        // 0.9 + 0.25 若不做夹紧会到 1.15，坐姿会「过头再回弹」
        assertEquals(1.0F, AnimWeights.approach(0.9F, 1.0F, 0.25F), EPS);
        assertEquals(0.0F, AnimWeights.approach(0.1F, 0.0F, 0.25F), EPS);
    }

    @Test
    void approachIsSymmetric() {
        assertEquals(0.75F, AnimWeights.approach(1.0F, 0.0F, 0.25F), EPS, "退出状态同速");
        assertEquals(0.25F, AnimWeights.approach(0.0F, 1.0F, 0.25F), EPS);
    }

    @Test
    void approachKeepsValueWhenAlreadyThere() {
        assertEquals(1.0F, AnimWeights.approach(1.0F, 1.0F, 0.25F), EPS);
        assertEquals(0.0F, AnimWeights.approach(0.0F, 0.0F, 0.25F), EPS);
    }

    @Test
    void approachStaysWithinZeroOne() {
        float w = 0.0F;
        for (int i = 0; i < 40; i++) {
            w = AnimWeights.approach(w, (i / 7) % 2 == 0 ? 1.0F : 0.0F, 0.25F);
            assertTrue(w >= 0.0F && w <= 1.0F, "权重越界会在 lerp 里放大成过冲");
        }
    }

    @Test
    void lerpHitsBothEnds() {
        assertEquals(0.4F, AnimWeights.lerp(0.4F, 0.8F, 0.0F), EPS, "partial=0 取上一 tick");
        assertEquals(0.8F, AnimWeights.lerp(0.4F, 0.8F, 1.0F), EPS, "partial=1 取本 tick");
        assertEquals(0.6F, AnimWeights.lerp(0.4F, 0.8F, 0.5F), EPS);
    }

    @Test
    void lerpClampsPartial() {
        assertEquals(0.4F, AnimWeights.lerp(0.4F, 0.8F, -1.0F), EPS, "负 partial 不得外推");
        assertEquals(0.8F, AnimWeights.lerp(0.4F, 0.8F, 2.0F), EPS, "越界 partial 不得外推");
    }

    @Test
    void maxPicksLarger() {
        assertEquals(0.9F, AnimWeights.max(0.3F, 0.9F), EPS);
        assertEquals(0.9F, AnimWeights.max(0.9F, 0.3F), EPS);
        assertEquals(0.0F, AnimWeights.max(0.0F, 0.0F), EPS);
    }
}
