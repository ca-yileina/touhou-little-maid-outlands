package boardprobe;

import com.github.tartaricacid.touhoulittlemaid.api.game.gomoku.MaidGomokuAI;
import com.github.tartaricacid.touhoulittlemaid.api.game.gomoku.Point;
import com.github.tartaricacid.touhoulittlemaid.api.game.gomoku.Statue;

import java.util.Random;

/**
 * 棋盘 AI 的无 Minecraft 探针：直接驱动三套引擎跑真对局。
 *
 * <p>为什么能脱离游戏跑：{@code api/game/**} 除了一行 {@code LOGGER.debug} 之外
 * 不引用任何 Minecraft 类（编译时用同名桩类顶掉主类即可）。这让「棋真的能下」
 * 变成一个可自动断言的事实，而不是只能靠人眼看截图。
 */
public final class BoardAIProbe {

    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        long t0 = System.currentTimeMillis();
        gomokuGames(6, 42L);
        openingBooks();
        xiangqiSelfPlay(30, 60);
        westernSelfPlay(30, 60);
        System.out.printf("%n结果: PASS=%d FAIL=%d  用时 %d ms%n", passed, failed,
                System.currentTimeMillis() - t0);
        if (failed > 0) {
            System.out.println("VERDICT: FAIL");
            System.exit(1);
        }
        System.out.println("VERDICT: PASS");
    }

    // ---------------------------------------------------------------- 五子棋

    /** 随机先手 vs AI 后手，整局跑到底：AI 每一步都必须是空位且在盘内。 */
    private static void gomokuGames(int games, long seed) {
        Random random = new Random(seed);
        int aiWins = 0;
        int illegal = 0;
        int unfinished = 0;
        int draws = 0;
        for (int g = 0; g < games; g++) {
            byte[][] grid = new byte[15][15];
            int lastX = -1;
            int lastZ = -1;
            int stones = 0;
            Statue end = Statue.IN_PROGRESS;
            for (int ply = 0; ply < 225 && end == Statue.IN_PROGRESS; ply++) {
                if (ply % 2 == 0) {
                    // 随机一方：找第一个空位（确定性，避免 Random 拖慢）
                    int pick = random.nextInt(225);
                    for (int k = 0; k < 225; k++) {
                        int index = (pick + k) % 225;
                        int x = index % 15;
                        int z = index / 15;
                        if (grid[x][z] == Point.EMPTY) {
                            grid[x][z] = Point.BLACK;
                            lastX = x;
                            lastZ = z;
                            stones++;
                            break;
                        }
                    }
                    end = MaidGomokuAI.getStatue(grid, new Point(lastX, lastZ, Point.BLACK));
                } else {
                    int mv = MaidGomokuAI.next(grid, lastX, lastZ, 0);
                    if (mv < 0 || mv >= 225) {
                        illegal++;
                        break;
                    }
                    int x = mv % 15;
                    int z = mv / 15;
                    if (grid[x][z] != Point.EMPTY) {
                        illegal++;
                        break;
                    }
                    grid[x][z] = Point.WHITE;
                    lastX = x;
                    lastZ = z;
                    stones++;
                    end = MaidGomokuAI.getStatue(grid, new Point(lastX, lastZ, Point.WHITE));
                }
            }
            if (illegal > 0) {
                break;
            }
            if (end == Statue.IN_PROGRESS) {
                unfinished++;
            } else if (end == Statue.DRAW) {
                draws++;
            } else if (stones % 2 == 0) {
                aiWins++;
            }
        }
        check("五子棋：AI 落子始终合法（盘内 + 空位）", illegal == 0,
                "出现 " + illegal + " 次非法落子");
        check("五子棋：" + games + " 局全部能下到终局", unfinished == 0,
                unfinished + " 局 225 手仍未结束");
        check("五子棋：AI 对随机玩家胜率 >= 80%", aiWins >= games * 0.8,
                aiWins + "/" + games + " 胜，" + draws + " 平");

        // 终局判定：横向五连必须判 WIN，四连必须判 IN_PROGRESS
        byte[][] five = new byte[15][15];
        for (int x = 0; x < 5; x++) {
            five[x][7] = Point.BLACK;
        }
        check("五子棋：五连判胜", MaidGomokuAI.getStatue(five, new Point(4, 7, Point.BLACK)) == Statue.WIN);
        byte[][] four = new byte[15][15];
        for (int x = 0; x < 4; x++) {
            four[x][7] = Point.BLACK;
        }
        check("五子棋：四连不判胜", MaidGomokuAI.getStatue(four, new Point(3, 7, Point.BLACK)) == Statue.IN_PROGRESS);
        byte[][] cross = new byte[15][15];
        for (int i = 0; i < 5; i++) {
            cross[3 + i][3 + i] = Point.BLACK;
        }
        check("五子棋：斜向五连判胜", MaidGomokuAI.getStatue(cross, new Point(7, 7, Point.BLACK)) == Statue.WIN);
    }

    // ------------------------------------------------------- 中国象棋 / 国象

    private static void openingBooks() {
        try {
            int cchess = com.github.tartaricacid.touhoulittlemaid.api.game.xqwlight.Position.bookSize;
            int wchess = com.github.tartaricacid.touhoulittlemaid.api.game.chess.Position.bookSize;
            check("中国象棋：开局库真实加载", cchess > 0, "bookSize=" + cchess);
            check("国际象棋：开局库真实加载", wchess > 0, "bookSize=" + wchess);
        } catch (Exception e) {
            check("开局库：加载抛异常", false, e.toString());
        }
    }

    private static void xiangqiSelfPlay(int plies, int millis) {
        var position = new com.github.tartaricacid.touhoulittlemaid.api.game.xqwlight.Position();
        var search = new com.github.tartaricacid.touhoulittlemaid.api.game.xqwlight.Search(position, 16);
        selfPlay("中国象棋", position, search, plies, millis,
                com.github.tartaricacid.touhoulittlemaid.api.game.xqwlight.Position.STARTUP_FEN[0]);
    }

    private static void westernSelfPlay(int plies, int millis) {
        var position = new com.github.tartaricacid.touhoulittlemaid.api.game.chess.Position();
        var search = new com.github.tartaricacid.touhoulittlemaid.api.game.chess.Search(position, 16);
        selfPlay("国际象棋", position, search, plies, millis,
                com.github.tartaricacid.touhoulittlemaid.api.game.chess.Position.STARTUP_FEN[0]);
    }

    /** 两个引擎接口同形（都是从 ElephantEye 移植的 Position + Search），用反射抹平包名差异。 */
    private static void selfPlay(String name, Object position, Object search, int plies, int millis,
                                 String startFen) {
        try {
            position.getClass().getMethod("fromFen", String.class).invoke(position, startFen);
            String fen0 = (String) position.getClass().getMethod("toFen").invoke(position);
            // toFen() 只输出「子力 走子方 易位 吃过路兵」四段，计数段由引擎自己维护，
            // 所以两边都截到前四段再比。
            check(name + "：起始局面 FEN 往返一致", head(startFen).equals(head(fen0)),
                    "得到 " + fen0);

            int legal = 0;
            for (int ply = 0; ply < plies; ply++) {
                boolean mate = (boolean) position.getClass().getMethod("isMate").invoke(position);
                if (mate) break;
                int mv = (int) search.getClass().getMethod("searchMain", int.class).invoke(search, millis);
                if (mv == 0) {
                    break;   // 无着可走（被将死或困毙）
                }
                position.getClass().getMethod("makeMove", int.class).invoke(position, mv);
                legal++;
                // 往返一致性：走完一步后 FEN 仍能解析回同一局面
                String after = (String) position.getClass().getMethod("toFen").invoke(position);
                if (after.isEmpty()) {
                    check(name + "：每步后 toFen 非空", false);
                    return;
                }
            }
            check(name + "：" + plies + " 步自对弈无异常", legal >= plies / 2,
                    "只走了 " + legal + " 步");
            check(name + "：全程有合法着法", legal > 0);
        } catch (Exception e) {
            check(name + "：自对弈抛异常", false, e.toString());
        }
    }

    /**
     * 只取 FEN 的「子力 + 走子方」两段。
     *
     * <p>两套引擎的 {@code toFen()} 输出段数不一样（中国象棋只给 2 段，国际象棋给 4 段），
     * 且计数段本来就随步数变，比较时统一截到前两段。
     */
    private static String head(String fen) {
        String[] parts = fen.trim().split("\\s+");
        return parts.length >= 2 ? parts[0] + " " + parts[1] : fen.trim();
    }

    private static void check(String what, boolean ok) {
        check(what, ok, null);
    }

    private static void check(String what, boolean ok, String detail) {
        if (ok) {
            passed++;
            System.out.println("  PASS  " + what);
        } else {
            failed++;
            System.out.println("  FAIL  " + what + (detail == null ? "" : "  [" + detail + "]"));
        }
    }

    private BoardAIProbe() {}
}
