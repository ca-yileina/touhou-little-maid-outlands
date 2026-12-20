package com.github.tartaricacid.touhoulittlemaid.playbook;

/**
 * <b>可达性 BFS 的范围判定（零 MC 依赖，可脱离游戏单测）</b>。
 *
 * <p>把这段数学从 {@code MaidReachability} 里抽出来，原因与
 * {@link WorkRange26} 相同：BFS 的剪枝边界一旦写错，表现是「离得近的作物
 * 永远扫不到」或「扩散到半径外把主线程拖住」，两种都很难在游戏里一眼看出来，
 * 而纯函数可以在 JUnit 里逐格断言。
 *
 * <p><b>为什么水平用方形而不是圆形：</b>{@code WalkNodeProcessor} 的邻居
 * 扩展本身就是八方向网格，任务扫描也用 {@code BlockPos.getAllInBox}（方形）。
 * 用圆形剪枝会把方形四角上「明明走得到」的格子排除，造成漏点；上游
 * {@code MaidPathFindingBFS} 里圆形距离剪枝与方形坐标集合并存，本就不一致，
 * 这里统一取方形。
 */
public final class ReachRange26 {

    private ReachRange26() {}

    /**
     * 坐标是否落在以 {@code (centerX, centerY, centerZ)} 为中心、
     * 水平半径 {@code radius}、垂直半径 {@code yRange} 的方形区域内（边界包含）。
     */
    public static boolean inRange(int centerX, int centerY, int centerZ,
                                  int radius, int yRange,
                                  int x, int y, int z) {
        return Math.abs(x - centerX) <= radius
                && Math.abs(z - centerZ) <= radius
                && Math.abs(y - centerY) <= yRange;
    }
}
