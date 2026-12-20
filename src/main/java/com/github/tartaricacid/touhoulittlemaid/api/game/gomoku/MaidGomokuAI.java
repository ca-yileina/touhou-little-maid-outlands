package com.github.tartaricacid.touhoulittlemaid.api.game.gomoku;

/** Adapted from Touhou Little Maid 26.1.2 MaidGomokuAI. Each search owns its mutable AI engine. */
public final class MaidGomokuAI {
    private MaidGomokuAI() {}

    public static int rank(int wins) {
        return wins <= 2 ? 1 : wins <= 8 ? 2 : wins <= 24 ? 3 : 4;
    }

    public static int next(byte[][] grid, int x, int z, int wins) {
        int rank = rank(wins);
        int[] depths = {1,4,6,8};
        int[] threatDepths = {6,6,8,10};
        AIService.AIConfig config = new AIService.AIConfig(depths[rank-1], 10, false, rank >= 3 ? 1 : 0, threatDepths[rank-1]);
        Point reply = new ZhiZhangAIService(config).getPoint(grid, new Point(x, z, Point.BLACK));
        return reply == null ? -1 : reply.y * 15 + reply.x;
    }

    /**
     * 获取棋局状态
     */
    public static Statue getStatue(byte[][] chessData, Point point) {
        int rows = chessData[0].length;
        int cols = chessData.length;
        int x = point.x;
        int y = point.y;
        int type = point.type;

        // 横轴
        int k = 1;
        for (int i = 1; i < 5; i++) {
            int preX = x - i;
            if (preX < 0) {
                break;
            }
            if (chessData[preX][y] != type) {
                break;
            }
            if (++k == 5) {
                return Statue.WIN;
            }
        }
        for (int i = 1; i < 5; i++) {
            int nextX = x + i;
            if (nextX > rows - 1) {
                break;
            }
            if (chessData[nextX][y] != type) {
                break;
            }
            if (++k == 5) {
                return Statue.WIN;
            }
        }

        // 纵轴
        k = 1;
        for (int i = 1; i < 5; i++) {
            int preY = y - i;
            if (preY < 0) {
                break;
            }
            if (chessData[x][preY] != type) {
                break;
            }
            if (++k == 5) {
                return Statue.WIN;
            }
        }
        for (int i = 1; i < 5; i++) {
            int nextY = y + i;
            if (nextY > cols - 1) {
                break;
            }
            if (chessData[x][nextY] != type) {
                break;
            }
            if (++k == 5) {
                return Statue.WIN;
            }
        }

        // 左对角线
        k = 1;
        for (int i = 1; i < 5; i++) {
            int preX = x - i;
            int preY = y - i;
            if (preX < 0 || preY < 0) {
                break;
            }
            if (chessData[preX][preY] != type) {
                break;
            }
            if (++k == 5) {
                return Statue.WIN;
            }
        }
        for (int i = 1; i < 5; i++) {
            int nextX = x + i;
            int nextY = y + i;
            if (nextX > rows - 1 || nextY > cols - 1) {
                break;
            }
            if (chessData[nextX][nextY] != type) {
                break;
            }
            if (++k == 5) {
                return Statue.WIN;
            }
        }

        // 右对角线
        k = 1;
        for (int i = 1; i < 5; i++) {
            int nextX = x + i;
            int preY = y - i;
            if (nextX > rows - 1 || preY < 0) {
                break;
            }
            if (chessData[nextX][preY] != type) {
                break;
            }
            if (++k == 5) {
                return Statue.WIN;
            }
        }
        for (int i = 1; i < 5; i++) {
            int preX = x - i;
            int nextY = y + i;
            if (preX < 0 || nextY > cols - 1) {
                break;
            }
            if (chessData[preX][nextY] != type) {
                break;
            }
            if (++k == 5) {
                return Statue.WIN;
            }
        }

        // 判断棋盘是否已满
        for (byte[] chessDatum : chessData) {
            for (int j = 0; j < rows; j++) {
                if (chessDatum[j] == 0) {
                    // 还有空位，游戏继续
                    return Statue.IN_PROGRESS;
                }
            }
        }

        return Statue.DRAW;
    }
}
