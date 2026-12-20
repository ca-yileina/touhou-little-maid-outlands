package com.github.tartaricacid.touhoulittlemaid.playbook;

/**
 * <b>工作半径换算（零 MC 依赖，可脱离游戏单测）</b> —— 对齐 26.1
 * {@code entity/data/TaskData.restrictRadius} 与
 * {@code MaidConfig.MaidNonHomeRange} 的语义。
 *
 * <p><b>v31 之前的缺陷</b>：{@code EntityMaid} 里 {@code RESTRICT_RADIUS}
 * 已经通过 {@code EntityDataManager} 同步、也写进了 NBT，但 8 个任务执行器
 * 全都用各自的硬编码 {@code SEARCH_RANGE} 常量，参数面板就算做出来也
 * 不会有任何效果 —— 这正是「任务配置是假的」的根因。
 *
 * <p><b>换算规则（刻意保留默认行为）</b>：
 * <ul>
 *   <li>玩家没改过（存的是默认值 {@value #DEFAULT}）时，返回该任务自己的
 *       {@code taskDefault} 半径（攻击 16 / 灭火 9 / 火把 6 / 其余 8）。
 *       这样 v32 不会改变任何已经真机验证过的默认行为；</li>
 *   <li>玩家在任务配置页调过之后，一律返回 clamp 后的配置值，
 *       所有执行器统一按它扫描 —— 参数真正生效；</li>
 *   <li>上下界 [{@value #MIN}, {@value #MAX}]：下限保证女仆还能干活，
 *       上限防止把半径设成几百格导致每 tick 遍历上万方块卡服。</li>
 * </ul>
 *
 * <p>把「默认是各任务自带半径」写进一个方法而不是散落在 8 个执行器里，
 * 是为了让 {@code tools/verify_v32.py} 与 JUnit 都能直接校验这条规则。
 */
public final class WorkRange26 {

    /** 与 {@link TaskData26#DEFAULT_RESTRICT_RADIUS} 保持一致。 */
    public static final int DEFAULT = TaskData26.DEFAULT_RESTRICT_RADIUS;
    /** 允许玩家设置的最小工作半径。 */
    public static final int MIN = 2;
    /** 允许玩家设置的最大工作半径（防止大范围扫描卡服）。 */
    public static final int MAX = 32;

    private WorkRange26() {}

    /** 把任意输入夹到合法区间；{@code setRestrictRadius} 与网络包共用。 */
    public static int clamp(int raw) {
        return Math.max(MIN, Math.min(MAX, raw));
    }

    /**
     * 执行器实际使用的扫描半径。
     *
     * @param configured  女仆身上存的配置值（{@code getRestrictRadius()}）
     * @param taskDefault 该任务 v31 之前的硬编码半径
     */
    public static double effective(int configured, double taskDefault) {
        return configured == DEFAULT ? taskDefault : clamp(configured);
    }

    /** 供 {@code BlockPos.getAllInBox} 等需要 int 半径的调用点使用。 */
    public static int effectiveInt(int configured, int taskDefault) {
        return configured == DEFAULT ? taskDefault : clamp(configured);
    }

    /** 界面上显示的档位文字。 */
    public static String label(int configured) {
        return configured == DEFAULT
                ? DEFAULT + "（默认·各任务自带）"
                : clamp(configured) + " 格";
    }
}
