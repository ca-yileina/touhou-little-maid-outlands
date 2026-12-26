package com.github.tartaricacid.touhoulittlemaid.ai;

import java.util.HashMap;
import java.util.Map;

/**
 * <b>r42：共享可达性 / POI 预判缓存的纯策略</b>（零 MC 依赖，可离线 JUnit 直测）。
 *
 * <p>1.12.2 没有上游的 {@code PoiManager}，过去每个 Goal 各自对「看得见但走不到」的
 * 方块反复跑 A*（{@code MaidMovement.canReach}）：同一块墙后蛋糕/储物箱/漫游点在
 * 不同 Goal 与不同 tick 之间被重复探测，既费 CPU 又会让女仆反复回头选同一死目标。
 * r41 的 {@code ApproachMemory} 只解决了单个目标的黑名单，这里补一层<b>短生命周期、
 * 跨 Goal 共享</b>的探测结果缓存。
 *
 * <p>设计要点：
 * <ul>
 *   <li>只缓存「无进展」的短时判定，正/负结果都带绝对 tick 到期时间（禁止自减冷却）；</li>
 *   <li>女仆位置按 {@link #CELL_BLOCKS} 格分格，移动超过相邻格即整体失效；家模式切换也失效，
 *       避免家园围栏状态变化后沿用旧结论；</li>
 *   <li>有容量上限，按到期时间与最早写入淘汰，不会随扫描半径无限增长；</li>
 *   <li>只缓存探测结果，绝不发起移动、不瞬移，也不改变 16 Goal / 5 非移动 Goal 契约。</li>
 * </ul>
 */
public final class ReachabilityPolicy {

    /** 位置分格粒度（格）：女仆离开当前格相邻范围就丢弃缓存。 */
    public static final int CELL_BLOCKS = 4;

    /** 可达（正）结果的缓存时长（tick）：短于任务冷却，避免陈旧路径判断。 */
    public static final long POSITIVE_TTL_TICKS = 120L;

    /** 不可达（负）结果的缓存时长（tick）：足够跨过一次重扫周期，又不会永久拉黑新通开的路径。 */
    public static final long NEGATIVE_TTL_TICKS = 80L;

    /** 单只女仆最多缓存多少个目标的探测结果。 */
    public static final int MAX_ENTRIES = 32;

    private ReachabilityPolicy() {}

    /** 把世界坐标换算成位置格索引（向下取整，负坐标同样单调）。 */
    public static int cellOf(double coord) {
        return (int) Math.floor(coord / CELL_BLOCKS);
    }

    /** 女仆是否仍在同一格或相邻格内（移动超过一格才判定为上下文变化）。 */
    public static boolean sameNeighborhood(int cellX, int cellZ, int cachedX, int cachedZ) {
        return Math.abs(cellX - cachedX) <= 1 && Math.abs(cellZ - cachedZ) <= 1;
    }

    /** 缓存条目是否仍然有效（绝对时钟、支持时钟回卷时直接判失效）。 */
    public static boolean entryValid(long now, long recordedAt, boolean reachable,
                                     int cellX, int cellZ, int cachedX, int cachedZ,
                                     boolean homeMode, boolean cachedHomeMode) {
        if (now < recordedAt) return false;
        if (homeMode != cachedHomeMode) return false;
        if (!sameNeighborhood(cellX, cellZ, cachedX, cachedZ)) return false;
        long ttl = reachable ? POSITIVE_TTL_TICKS : NEGATIVE_TTL_TICKS;
        return now - recordedAt < ttl;
    }

    /** 单只女仆的探测结果缓存；key 由调用方从方块坐标打包（如 {@code BlockPos#toLong}）。 */
    public static final class Cache {
        private final Map<Long, Entry> entries = new HashMap<>();

        /** 命中有效条目返回其可达性；未命中或已过期返回 {@code null}。 */
        public Boolean get(long key, long now, int cellX, int cellZ, boolean homeMode) {
            Entry e = entries.get(key);
            if (e == null) return null;
            if (!entryValid(now, e.recordedAt, e.reachable, cellX, cellZ,
                    e.cellX, e.cellZ, homeMode, e.homeMode)) {
                entries.remove(key);
                return null;
            }
            return e.reachable;
        }

        /** 记录一次真实探测结果；超容量时先清过期项，再清最早写入项。 */
        public void record(long key, boolean reachable, long now, int cellX, int cellZ, boolean homeMode) {
            if (entries.size() >= MAX_ENTRIES && !entries.containsKey(key)) {
                entries.entrySet().removeIf(e -> !entryValid(now, e.getValue().recordedAt,
                        e.getValue().reachable, cellX, cellZ, e.getValue().cellX,
                        e.getValue().cellZ, homeMode, e.getValue().homeMode));
                if (entries.size() >= MAX_ENTRIES) {
                    Long oldest = null;
                    long oldestAt = Long.MAX_VALUE;
                    for (Map.Entry<Long, Entry> e : entries.entrySet()) {
                        if (e.getValue().recordedAt < oldestAt) {
                            oldestAt = e.getValue().recordedAt;
                            oldest = e.getKey();
                        }
                    }
                    if (oldest != null) entries.remove(oldest);
                }
            }
            entries.put(key, new Entry(reachable, now, cellX, cellZ, homeMode));
        }

        /** 写一个短期「不可达」结论（例如 A* 失败或接近停滞时）。 */
        public void reject(long key, long now, int cellX, int cellZ, boolean homeMode) {
            record(key, false, now, cellX, cellZ, homeMode);
        }

        /** 立即作废某一条（方块被拆/被重新打开时）。 */
        public void forget(long key) {
            entries.remove(key);
        }

        public void clear() { entries.clear(); }

        public int size() { return entries.size(); }

        private record Entry(boolean reachable, long recordedAt,
                             int cellX, int cellZ, boolean homeMode) {}
    }
}
