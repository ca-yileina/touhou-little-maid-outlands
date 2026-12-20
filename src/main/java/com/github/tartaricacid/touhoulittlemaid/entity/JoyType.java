package com.github.tartaricacid.touhoulittlemaid.entity;

/**
 * <b>娱乐方块的好感度类型</b>——对齐 26.1
 * {@code entity/favorability/Type} 里的 5 个常量。
 *
 * <p>上游把 type 名直接写进 {@code EntitySit} 的同步数据，坐着的时候按名字查表。
 * 这里用枚举承担同一职责：type 名是<b>存档里会出现的字符串</b>，
 * 改动会破坏老存档，所以 {@link #typeName} 必须与上游逐字一致。
 *
 * <p>{@code cooldownMillis} 的单位是<b>毫秒</b>。上游 {@code Type} 的第三个参数
 * 是 <b>tick 数</b>（{@code FavorabilityManager.Time.tick()} 每服务端 tick 减 1，
 * 20 tick/秒），故换算成毫秒必须 ×50。用真实时间而不是 tick，是因为坐垫实体
 * 可能被反复创建，冷却必须挂在女仆身上跨实体实例生效。
 *
 * <p><b>build239 修复</b>：此前 BOOKSHELF/COMPUTER/.../SLEEP 及三种 WIN 直接把
 * 上游的 tick 数当毫秒用（24000 → 24 秒而非 20 分钟），比 WORK_MEAL/HOME_MEAL
 * 那几项（已正确 ×50）快 50 倍，导致 +2/+8 好感可被几十倍速刷满，连带经验、
 * 血量与伤害档位一起虚高。现统一按 tick×50 换算，与上游一致。
 */
public enum JoyType {

    BOOKSHELF("BookShelf", 2, 1_200_000),
    COMPUTER("Computer", 2, 1_200_000),
    KEYBOARD("Keyboard", 2, 1_200_000),
    GOMOKU("Gomoku", 2, 1_200_000),
    /**
     * 三种棋的<b>获胜</b>奖励——对齐 26.1 {@code FavorabilityTiers26} 的
     * {@code GomokuWin}(+8) / {@code CChessWin}(+4) / {@code WChessWin}(+4)。
     *
     * <p><b>build219 修复</b>：{@code TileEntityGomoku/ChineseChess/WChess} 早已在玩家获胜时
     * 调用 {@code maid.applyJoy("...Win")}，但枚举里一直缺这三项，{@code byName} 返回 null，
     * 导致赢棋的额外好感与经验奖励静默失效。typeName 必须与 tile 调用点逐字一致。
     */
    GOMOKU_WIN("GomokuWin", 8, 600_000),
    CCHESS_WIN("CChessWin", 4, 900_000),
    /** 上游 Type.WCHESS_WIN 与 Type.CCHESS_WIN 共用 typeName "CChessWin"，冷却与点数一致。 */
    WCHESS_WIN("CChessWin", 4, 900_000),
    /** 上游三种棋的坐姿娱乐共用 Type.GOMOKU（typeName "Gomoku"）。 */
    CCHESS("Gomoku", 2, 1_200_000),
    WCHESS("Gomoku", 2, 1_200_000),
    SLEEP("Sleep", 2, 1_200_000),
    /** 26.1 {@code Type.WORK_MEAL}：吃工作餐 +1 好感，冷却 3 分钟（3600 tick）。 */
    WORK_MEAL("WorkMeal", 1, 180_000),
    /**
     * 26.1 {@code Type.HOME_MEAL}：女仆在家餐点取食 +1 好感，冷却 1 分钟（1200 tick）。
     * 对齐 {@code DefaultMaidHomeMeal} / {@code MaidHomeMealTask}。
     */
    HOME_MEAL("HomeMeal", 1, 60_000),
    /**
     * 26.1 {@code Type.ON_HOME_MEAL}：坐上野餐垫那一刻的 +1 好感，冷却 20 分钟（24000 tick）。
     * 上游由 {@code BlockPicnicMat.startMaidSit} 触发；本工程在 HomeMealGoal 坐下时触发。
     */
    ON_HOME_MEAL("OnHomeMeal", 1, 1_200_000),
    /** 26.1 {@code Type.STEAL_EDIBLE_BLOCK}：偷吃方块食物 +1 好感，冷却 3 分钟（3600 tick）。 */
    STEAL_EDIBLE_BLOCK("StealEdibleBlock", 1, 180_000);

    private final String typeName;
    private final int point;
    private final long cooldownMillis;

    JoyType(String typeName, int point, long cooldownMillis) {
        this.typeName = typeName;
        this.point = point;
        this.cooldownMillis = cooldownMillis;
    }

    public String typeName() {
        return this.typeName;
    }

    public int point() {
        return this.point;
    }

    public long cooldownMillis() {
        return this.cooldownMillis;
    }

    /** 存档里存的是字符串；认不出来时返回 {@code null}，调用方按「不加好感度」处理。 */
    public static JoyType byName(String name) {
        for (JoyType type : values()) {
            if (type.typeName.equals(name)) {
                return type;
            }
        }
        return null;
    }
}
