// 由 tools/gen_261_playbook.py 从 TouhouLittleMaid/TouhouLittleMaid-26.1 真实源码自动生成。
// 请勿手改：重新运行生成脚本即可与上游同步。
package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 26.1 {@code entity/task/TaskManager} 注册的 21 个内置任务的真实蓝本。 */
public final class MaidTaskIds {

    public enum Group { ATTACK, RANGED, FARM, FEED, GENERAL }

    /** 落到 1.12.2 时的可行性分类（依据 MC 各版本内容事实）。 */
    public enum PortStatus { DIRECT, REWRITE, NEEDS_MC_ITEM, MOD_CONTENT }

    public record Spec(String uid, String implClass, String apiInterface, String iconItem,
                       Group group, PortStatus status, String note) {}

    public static final String DEFAULT_TASK_ID = "idle";

    /** 顺序按 26.1 的 api 任务接口族分组，组内按 uid 排序。 */
    public static final List<Spec> ALL = List.of(
        new Spec("attack", "TaskAttack", "IAttackTask", "DIAMOND_SWORD", Group.ATTACK, PortStatus.DIRECT, "近战攻击；EntityAIAttackMelee 等价"),
        new Spec("feed_animal", "TaskFeedAnimal", "IAttackTask", "WHEAT", Group.ATTACK, PortStatus.DIRECT, "喂动物"),
        new Spec("cocoa", "TaskCocoa", "IFarmTask", "COCOA_BEANS", Group.FARM, PortStatus.DIRECT, "可可豆 1.12.2 存在"),
        new Spec("farm", "TaskNormalFarm", "IFarmTask", "IRON_HOE", Group.FARM, PortStatus.DIRECT, "常规耕作；Tag/BlockState 判定需换成 1.12.2 的 Block 判定"),
        new Spec("grass", "TaskGrass", "IFarmTask", "SHORT_GRASS", Group.FARM, PortStatus.REWRITE, "26.1 用 SHORT_GRASS(1.20+)，1.12.2 需改判 tallgrass/double_plant"),
        new Spec("melon", "TaskMelon", "IFarmTask", "MELON_SLICE", Group.FARM, PortStatus.DIRECT, "西瓜 1.12.2 存在"),
        new Spec("snow", "TaskSnow", "IFarmTask", "SNOWBALL", Group.FARM, PortStatus.DIRECT, "雪球 1.12.2 存在"),
        new Spec("sugar_cane", "TaskSugarCane", "IFarmTask", "SUGAR_CANE", Group.FARM, PortStatus.DIRECT, "甘蔗 1.12.2 存在"),
        new Spec("feed", "TaskFeedOwner", "IFeedTask", "COOKED_BEEF", Group.FEED, PortStatus.DIRECT, "喂主人"),
        new Spec("board_games", "TaskBoardGames", "IMaidTask", "GOMOKU", Group.GENERAL, PortStatus.REWRITE, "三种棋盘方块已移植；对局 AI 未移植，女仆会坐下并结算好感度"),
        new Spec("extinguishing", "TaskExtinguishing", "IMaidTask", "EXTINGUISHER", Group.GENERAL, PortStatus.REWRITE, "灭火依赖模组实体 EntityExtinguishingAgent，可重写"),
        new Spec("fishing", "TaskFishing", "IMaidTask", "FISHING_ROD", Group.GENERAL, PortStatus.DIRECT, "钓鱼；26.1 有 FishingTypeManager 扩展点"),
        new Spec("honey", "TaskHoney", "IMaidTask", "HONEY_BOTTLE", Group.GENERAL, PortStatus.NEEDS_MC_ITEM, "蜂蜜瓶/蜂巢是 1.15 内容"),
        new Spec("idle", "TaskIdle", "IMaidTask", "FEATHER", Group.GENERAL, PortStatus.DIRECT, "默认待机；1.12.2 直接可用"),
        new Spec("milk", "TaskMilk", "IMaidTask", "MILK_BUCKET", Group.GENERAL, PortStatus.DIRECT, "挤奶"),
        new Spec("shears", "TaskShears", "IMaidTask", "SHEARS", Group.GENERAL, PortStatus.DIRECT, "剪羊毛"),
        new Spec("torch", "TaskTorch", "IMaidTask", "TORCH", Group.GENERAL, PortStatus.DIRECT, "插火把"),
        new Spec("crossbow_attack", "TaskCrossBowAttack", "IRangedAttackTask", "CROSSBOW", Group.RANGED, PortStatus.NEEDS_MC_ITEM, "弩是 1.14 内容；需自制物品或降级为弓"),
        new Spec("danmaku_attack", "TaskDanmakuAttack", "IRangedAttackTask", "HAKUREI_GOHEI", Group.RANGED, PortStatus.MOD_CONTENT, "弹幕依赖模组物品御币，1.12.2 可自建实体实现"),
        new Spec("ranged_attack", "TaskBowAttack", "IRangedAttackTask", "BOW", Group.RANGED, PortStatus.DIRECT, "弓；EntityAIArrowAttack 等价（26.1 类名 TaskBowAttack）"),
        new Spec("trident_attack", "TaskTridentAttack", "IRangedAttackTask", "TRIDENT", Group.RANGED, PortStatus.NEEDS_MC_ITEM, "三叉戟是 1.13 内容；需自制投掷物")
    );

    public static final Map<String, Spec> BY_ID = Map.copyOf(
            ALL.stream().collect(Collectors.toMap(Spec::uid, Function.identity())));

    public static int size() { return ALL.size(); }
    public static long count(PortStatus status) {
        return ALL.stream().filter(s -> s.status() == status).count();
    }

    private MaidTaskIds() {}
}
