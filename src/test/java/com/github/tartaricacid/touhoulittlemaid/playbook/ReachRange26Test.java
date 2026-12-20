package com.github.tartaricacid.touhoulittlemaid.playbook;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link ReachRange26#inRange} 的边界契约（不启动 Minecraft）。
 *
 * <p>BFS 的范围剪枝一旦写错，表现是「离得近的作物永远扫不到」或
 * 「BFS 扩散到半径外把主线程拖住」，两种都很难在游戏里一眼看出来。
 * 这里把方形水平边界、垂直边界、以及「恰好等于半径」的包含关系钉死。
 */
class ReachRange26Test {

    @Test
    void centerIsAlwaysInRange() {
        assertTrue(ReachRange26.inRange(0, 64, 0, 16, 6, 0, 64, 0));
    }

    @Test
    void horizontalBoundaryIsInclusive() {
        assertTrue(ReachRange26.inRange(0, 64, 0, 16, 6, 16, 64, 0), "+X 边界应包含");
        assertTrue(ReachRange26.inRange(0, 64, 0, 16, 6, 0, 64, -16), "-Z 边界应包含");
        assertFalse(ReachRange26.inRange(0, 64, 0, 16, 6, 17, 64, 0), "+X 越界一格应排除");
        assertFalse(ReachRange26.inRange(0, 64, 0, 16, 6, 0, 64, 17), "+Z 越界一格应排除");
    }

    @Test
    void verticalBoundaryIsInclusive() {
        assertTrue(ReachRange26.inRange(0, 64, 0, 16, 6, 0, 70, 0), "+Y 边界应包含");
        assertFalse(ReachRange26.inRange(0, 64, 0, 16, 6, 0, 71, 0), "+Y 越界一格应排除");
        assertTrue(ReachRange26.inRange(0, 64, 0, 16, 6, 0, 58, 0), "-Y 边界应包含");
        assertFalse(ReachRange26.inRange(0, 64, 0, 16, 6, 0, 57, 0), "-Y 越界一格应排除");
    }

    @Test
    void horizontalIsSquareNotCircle() {
        // 方形四角（16,16）必须收进来；圆形剪枝会把它排除
        assertTrue(ReachRange26.inRange(0, 64, 0, 16, 6, 16, 64, 16));
    }

    @Test
    void negativeCentersWork() {
        assertTrue(ReachRange26.inRange(-30, 12, -30, 4, 2, -34, 14, -26));
        assertFalse(ReachRange26.inRange(-30, 12, -30, 4, 2, -35, 14, -26));
    }
}
