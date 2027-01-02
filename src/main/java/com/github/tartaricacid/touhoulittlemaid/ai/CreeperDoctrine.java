package com.github.tartaricacid.touhoulittlemaid.ai;

/**
 * <b>苦力怕处置条令</b>（r35，零 MC 依赖，可离线单测）。
 *
 * <p>上游 26.1 对苦力怕只有一条「苦力怕躲女仆」（{@code AvoidEntityGoal}），
 * 1.12.2 的苦力怕不躲女仆，原版引信又只在靠近<b>它自己的攻击目标</b>时点燃，
 * 所以女仆贴脸挥剑时经常与苦力怕同归于尽，或者把爆炸带到主人/基地旁。
 * 本工程不再移植「苦力怕怕女仆」，也不再用速度冲量「踹飞」苦力怕（那会瞬移），
 * 而是由女仆按下面这套条令处理苦力怕：
 *
 * <ol>
 *   <li><b>先手清除</b>：战斗女仆优先处理附近的未点燃苦力怕（{@link #proactiveThreat}）。</li>
 *   <li><b>引信点燃后二选一</b>：
 *       <ul>
 *         <li>{@link #canFinish} 成立（按剩余血量/伤害/冷却/移动时间算得完，且引信还来得及）
 *             → 不撤，持续砍到死，爆炸不会发生；</li>
 *         <li>否则任何女仆（含攻击任务）都撤到杀伤圈外（{@link #insideBlast}），
 *             等它炸完或引信熄灭再恢复。</li>
 *       </ul>
 *   </li>
 *   <li><b>苦力怕前刺距离</b>：女仆近战对苦力怕的触及取 {@link #CREEPER_MELEE_REACH}（3 格，
 *       与原版玩家触及一致；女仆基础触及 2 格够不到在 3 格点引信的苦力怕）。</li>
 *   <li><b>近战不追引信</b>：近战女仆对已点燃、又算不完（砍不死）的苦力怕保持
 *       {@link #STANDOFF_BUFFER} 额外距离，不主动贴近（见 {@code MaidCombatLogic.meleeTick}）。</li>
 * </ol>
 *
 * <p>实体与导航动作在 {@code entity.ai.MaidCreeperDefense}，本类只回答纯数值问题。
 */
public final class CreeperDoctrine {

    /** 普通苦力怕爆炸半径（1.12.2 威力 3，伤害在 6 格外归零）。 */
    public static final double BLAST_RADIUS = 6.0D;

    /** 高压苦力怕（闪电）爆炸半径。 */
    public static final double POWERED_BLAST_RADIUS = 12.0D;

    /** 杀伤圈余量：爆炸中心在脚下，碰撞箱/身高/网络延迟都要留出空间。 */
    public static final double BLAST_MARGIN = 1.0D;

    /** 1.12.2 {@code EntityCreeper.fuseTime}：引信点燃后 30 tick 爆炸。 */
    public static final int FUSE_TICKS = 30;

    /**
     * 补刀时间余量（tick）。首次看到引信可能比实际点燃晚 1~2 tick，
     * 实体更新顺序也有先后；留 3 tick 保证最后一刀落在爆炸之前。
     */
    public static final int FINISH_MARGIN = 3;

    /** 近战对苦力怕的触及（格）：至少 3 格，才能赶在 3 格引信点燃时先手命中。 */
    public static final double CREEPER_MELEE_REACH = 3.0D;

    /** 已点燃苦力怕的安全距离外再留的缓冲（格）：近战不贴近、远程保持射击距离。 */
    public static final double STANDOFF_BUFFER = 2.0D;

    /** 未点燃苦力怕进入这个距离（格）就被战斗女仆优先处理。 */
    public static final double PROACTIVE_RADIUS = 12.0D;

    /** 估算追到触及内所需的每 tick 位移（保守值，避免把「差一点够不到」当成可补刀）。 */
    private static final double APPROACH_SPEED = 0.2D;

    private CreeperDoctrine() {}

    /** 该苦力怕的杀伤圈半径（含余量）：普通 7，高压 13。 */
    public static double blastRadius(boolean powered) {
        return (powered ? POWERED_BLAST_RADIUS : BLAST_RADIUS) + BLAST_MARGIN;
    }

    /** 是否在杀伤圈内：引信已点燃，且距离严格小于 {@link #blastRadius}。 */
    public static boolean insideBlast(double distanceSq, boolean swelling, boolean powered) {
        double radius = blastRadius(powered);
        return swelling && distanceSq >= 0.0D && distanceSq < radius * radius;
    }

    /** 是否已经撤到杀伤圈之外（含边界）。 */
    public static boolean clear(double distanceSq, boolean powered) {
        double radius = blastRadius(powered);
        return distanceSq >= radius * radius;
    }

    /**
     * 候选里最紧迫的一只：需要躲的里面离得最近的。三个数组按下标对应，
     * 以最短数组长度作为本轮快照大小；没有完整且需要躲的候选返回 {@code -1}。
     */
    public static int mostUrgent(double[] distanceSq, boolean[] swelling, boolean[] powered) {
        int count = Math.min(distanceSq.length, Math.min(swelling.length, powered.length));
        int best = -1;
        for (int i = 0; i < count; i++) {
            if (!insideBlast(distanceSq[i], swelling[i], powered[i])) continue;
            if (best < 0 || distanceSq[i] < distanceSq[best]) best = i;
        }
        return best;
    }

    /** 引信剩余 tick：{@code fuseTime - timeSinceIgnited}，夹在 [0, fuseTime]。 */
    public static int remainingFuse(int fuseTime, int elapsed) {
        int fuse = Math.max(1, fuseTime);
        int used = Math.max(0, elapsed);
        return Math.max(0, Math.min(fuse, fuse - used));
    }

    /** 砍死目标还需要几刀；伤害/血量非法时返回 {@code -1}。 */
    public static int hitsNeeded(float targetHealth, float damage) {
        if (!(damage > 0.0F) || !(targetHealth > 0.0F) || Float.isNaN(damage) || Float.isNaN(targetHealth)) {
            return -1;
        }
        double hits = Math.ceil(targetHealth / damage);
        if (hits > 1000.0D) return -1;
        return (int) hits;
    }

    /**
     * 从当前位置开始、按当前冷却连续攻击，砍死目标所需的 tick 数（最后一刀落下的时刻）；
     * 无法完成（伤害/血量/距离非法或数值溢出）返回 {@code -1}。
     *
     * <p>公式：{@code cooldownRemaining + travelTicks + (hits - 1) * cooldownTicks}。
     * 第一刀在「冷却 + 走到触及内」后落下，之后每 {@code cooldownTicks} 一刀。
     */
    public static int ticksToKill(double distanceSq, double reach, float damage, float targetHealth,
                                  int cooldownRemaining, int cooldownTicks) {
        if (!(distanceSq >= 0.0D) || !(reach > 0.0D) || Double.isNaN(distanceSq) || Double.isNaN(reach)) {
            return -1;
        }
        int hits = hitsNeeded(targetHealth, damage);
        if (hits <= 0) return -1;
        int cooldown = Math.max(1, cooldownTicks);
        int firstDelay = Math.max(0, cooldownRemaining);
        double dist = Math.sqrt(distanceSq);
        int travel = dist <= reach ? 0 : (int) Math.ceil((dist - reach) / APPROACH_SPEED);
        long total = (long) firstDelay + travel + (long) (hits - 1) * cooldown;
        if (total > Integer.MAX_VALUE) return -1;
        return (int) total;
    }

    /**
     * <b>算得完就不跑</b>：按当前血量/伤害/冷却/距离，能在引信烧完前连续砍死，
     * 且留出 {@link #FINISH_MARGIN} 余量。NaN 一律判否。
     */
    public static boolean canFinish(double distanceSq, double reach, float damage, float targetHealth,
                                    int cooldownRemaining, int cooldownTicks, int fuseRemaining) {
        int need = ticksToKill(distanceSq, reach, damage, targetHealth, cooldownRemaining, cooldownTicks);
        if (need < 0) return false;
        return fuseRemaining >= FINISH_MARGIN && need <= fuseRemaining - FINISH_MARGIN;
    }

    /** 候选落点是否同时避开快照中所有点燃苦力怕的三维杀伤圈。 */
    public static boolean clearOfAllBlasts(double x, double y, double z,
                                           double[] threatX, double[] threatY, double[] threatZ,
                                           boolean[] swelling, boolean[] powered) {
        if (!validThreatSnapshot(threatX, threatY, threatZ, swelling, powered)
                || !finitePoint(x, y, z)) return false;
        for (int i = 0; i < threatX.length; i++) {
            if (!swelling[i]) continue;
            if (!finitePoint(threatX[i], threatY[i], threatZ[i])) return false;
            double dx = x - threatX[i];
            double dy = y - threatY[i];
            double dz = z - threatZ[i];
            double radius = blastRadius(powered[i]);
            if (dx * dx + dy * dy + dz * dz < radius * radius) return false;
        }
        return true;
    }

    /**
     * 检查从当前位置到路线点序列的每条三维线段，是否避开所有点燃苦力怕的爆炸球。
     * 若起点已经在某只苦力怕的圈内，只允许向外撤离；终点必须在所有圈外。
     * 任意快照或路线数组不完整、坐标非法时失败关闭。
     */
    public static boolean escapeRouteSafe(double startX, double startY, double startZ,
                                          double[] pathX, double[] pathY, double[] pathZ,
                                          double[] threatX, double[] threatY, double[] threatZ,
                                          boolean[] swelling, boolean[] powered) {
        if (!validThreatSnapshot(threatX, threatY, threatZ, swelling, powered)
                || pathX == null || pathY == null || pathZ == null || pathX.length == 0
                || pathX.length != pathY.length || pathX.length != pathZ.length
                || !finitePoint(startX, startY, startZ)) return false;

        int end = pathX.length - 1;
        if (!clearOfAllBlasts(pathX[end], pathY[end], pathZ[end],
                threatX, threatY, threatZ, swelling, powered)) return false;

        double fromX = startX;
        double fromY = startY;
        double fromZ = startZ;
        for (int point = 0; point < pathX.length; point++) {
            double toX = pathX[point];
            double toY = pathY[point];
            double toZ = pathZ[point];
            if (!finitePoint(toX, toY, toZ)) return false;
            if (fromX == toX && fromY == toY && fromZ == toZ) continue;
            for (int threat = 0; threat < threatX.length; threat++) {
                if (!swelling[threat]) continue;
                double radius = blastRadius(powered[threat]);
                double radiusSq = radius * radius;
                double fromDx = fromX - threatX[threat];
                double fromDy = fromY - threatY[threat];
                double fromDz = fromZ - threatZ[threat];
                double fromSq = fromDx * fromDx + fromDy * fromDy + fromDz * fromDz;
                if (fromSq < radiusSq) {
                    double moveX = toX - fromX;
                    double moveY = toY - fromY;
                    double moveZ = toZ - fromZ;
                    double toDx = toX - threatX[threat];
                    double toDy = toY - threatY[threat];
                    double toDz = toZ - threatZ[threat];
                    double toSq = toDx * toDx + toDy * toDy + toDz * toDz;
                    if (moveX * fromDx + moveY * fromDy + moveZ * fromDz < -1.0E-9D
                            || toSq <= fromSq + 1.0E-9D) return false;
                } else if (segmentDistanceSq(fromX, fromY, fromZ, toX, toY, toZ,
                        threatX[threat], threatY[threat], threatZ[threat]) < radiusSq) {
                    return false;
                }
            }
            fromX = toX;
            fromY = toY;
            fromZ = toZ;
        }
        return true;
    }

    private static boolean validThreatSnapshot(double[] threatX, double[] threatY, double[] threatZ,
                                               boolean[] swelling, boolean[] powered) {
        return threatX != null && threatY != null && threatZ != null && swelling != null && powered != null
                && threatX.length == threatY.length && threatX.length == threatZ.length
                && threatX.length == swelling.length && threatX.length == powered.length;
    }

    private static boolean finitePoint(double x, double y, double z) {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
    }

    private static double segmentDistanceSq(double fromX, double fromY, double fromZ,
                                            double toX, double toY, double toZ,
                                            double pointX, double pointY, double pointZ) {
        double dx = toX - fromX;
        double dy = toY - fromY;
        double dz = toZ - fromZ;
        double lengthSq = dx * dx + dy * dy + dz * dz;
        double t = lengthSq <= 1.0E-12D ? 0.0D
                : Math.max(0.0D, Math.min(1.0D,
                ((pointX - fromX) * dx + (pointY - fromY) * dy + (pointZ - fromZ) * dz) / lengthSq));
        double nearestX = fromX + dx * t;
        double nearestY = fromY + dy * t;
        double nearestZ = fromZ + dz * t;
        double nearestDx = nearestX - pointX;
        double nearestDy = nearestY - pointY;
        double nearestDz = nearestZ - pointZ;
        return nearestDx * nearestDx + nearestDy * nearestDy + nearestDz * nearestDz;
    }

    /** 未点燃、且在先手清除范围内。已点燃的走补刀/撤离条令，不按先手处理。 */
    public static boolean proactiveThreat(double distanceSq, boolean swelling) {
        return !swelling && distanceSq >= 0.0D && distanceSq <= PROACTIVE_RADIUS * PROACTIVE_RADIUS;
    }

    /**
     * 近战是否应保持距离：目标已点燃、又砍不死，且距离小于
     * {@code blastRadius + STANDOFF_BUFFER}（普通 9 格 / 高压 15 格）。
     */
    public static boolean keepStandoff(double distanceSq, boolean swelling, boolean powered, boolean canFinish) {
        if (!swelling || canFinish) return false;
        double keep = blastRadius(powered) + STANDOFF_BUFFER;
        return distanceSq < keep * keep;
    }
}
