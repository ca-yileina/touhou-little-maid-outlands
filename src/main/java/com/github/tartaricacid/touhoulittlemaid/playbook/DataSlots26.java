package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 对齐 26.1 {@code entity/data/} 的 8 个 DataAttachment 槽位。
 *
 * <p>26.1 用 {@code AttachmentType + Codec + StreamCodec} 同时解决存档、
 * 网络同步和客户端缓存；1.12.2 没有这套设施，必须拆成三种落地方式：
 * 实体 NBT、Capability（可跨模组读写）、EntityDataManager（自动同步的少量标志位）。
 * 本表把「哪个槽走哪条路」显式化，避免后续散落在十几个类里各写一套。
 */
public final class DataSlots26 {

    public enum Target {
        /** 写进实体 NBTTagCompound，存档持久化。 */
        ENTITY_NBT,
        /** 做成 Capability，供第三方模组与 L2 脚本层读写。 */
        CAPABILITY,
        /** 用 EntityDataManager 的 DataParameter 自动同步到客户端。 */
        DATA_MANAGER
    }

    public record Slot(String name, String fields, Target target, String note) {}

    public static final List<Slot> ALL = List.of(
            new Slot("AnimationData", "long booleanValue",
                    Target.DATA_MANAGER, "9 个动画标志位打包成 long（begging/charging/swinging/aiming 等）"),
            new Slot("AttackListData", "Map<Identifier, MonsterType> attackGroups",
                    Target.CAPABILITY, "攻击目标黑白名单，需跨模组扩展"),
            new Slot("BackpackData", "String type",
                    Target.ENTITY_NBT, "背包类型 id（empty/small/middle/big）"),
            new Slot("ConfigData", "long booleanValue, PickType pickupType, float soundFreq",
                    Target.DATA_MANAGER, "9 个开关位 + 拾取类型 + 语音频率"),
            new Slot("GameData", "Object2IntArrayMap<String> winCounts, byte gameStatue",
                    Target.ENTITY_NBT, "棋类胜场统计"),
            new Slot("ProfileData", "String modelId, String soundPackId",
                    Target.ENTITY_NBT, "模型包与音效包 id，L3 渲染层消费"),
            new Slot("StatsData", "int hunger, int favorability, int experience, boolean struckByLightning",
                    Target.ENTITY_NBT, "饥饿/好感/经验/雷击标记"),
            new Slot("TaskData", "String taskId, MaidSchedule schedule, BlockPos restrictCenter, int restrictRadius",
                    Target.CAPABILITY, "任务与工作范围，GUI 与脚本层都要改")
    );

    public static final Map<String, Slot> BY_NAME = Map.copyOf(
            ALL.stream().collect(Collectors.toMap(Slot::name, Function.identity())));

    public static int size() { return ALL.size(); }

    private DataSlots26() {}
}
