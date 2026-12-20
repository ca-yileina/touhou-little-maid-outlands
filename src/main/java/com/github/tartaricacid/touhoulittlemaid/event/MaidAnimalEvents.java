package com.github.tartaricacid.touhoulittlemaid.event;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidTemptGoal;
import net.minecraft.entity.EntityCreature;
import net.minecraft.entity.ai.EntityAITasks;
import net.minecraft.entity.ai.EntityAITempt;
import net.minecraft.item.Item;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * <b>动物加入世界事件</b> —— 对齐 26.1 {@code EntityJoinWorldEvent.onAnimalJoinWorld}。
 *
 * <p>上游为有 {@code TemptGoal} 的动物增加 {@code MaidTemptGoal}：
 * 动物不只跟着拿食物的玩家走，也会跟着拿着同样食物的女仆走。这里在服务端实体加入世界时找到动物已有的
 * {@link EntityAITempt}，读出它的速度 / 诱饵物品集合 / 是否被移动吓退，
 * 以同一优先级补挂一个 {@link MaidTemptGoal}；原版目标保留，玩家引诱不变。
 *
 * <p>{@code EntityAITempt} 的三个字段是私有的：先按 MCP 名（开发环境）读，
 * 失败再按 SRG 名（Outlands 运行时）读；都读不到就安静跳过，不影响原版行为。
 */
public final class MaidAnimalEvents {
    /** 1.12.2 {@code EntityAITempt} 字段名：MCP 名在前，SRG 名在后。 */
    private static final String[] SPEED_NAMES = {"speed", "field_75282_b"};
    private static final String[] ITEM_NAMES = {"temptItem", "field_151484_k"};
    private static final String[] SCARED_NAMES = {"scaredByPlayerMovement", "field_75285_l"};

    private record Settings(int priority, double speed, boolean scared) {}

    @SubscribeEvent
    public void onEntityJoinWorld(EntityJoinWorldEvent event) {
        if (event.getWorld() == null || event.getWorld().isRemote) return;
        if (!(event.getEntity() instanceof EntityCreature creature) || creature instanceof EntityMaid) return;
        EntityAITasks tasks = creature.tasks;
        if (tasks == null) return;
        // 1.12.2 的猪和兔子把诱饵拆成多个目标。相同参数共用一次搜索和冷却，
        // 不同优先级、速度或受惊规则仍独立。遍历结束后再修改任务列表。
        Map<Settings, Set<Item>> groups = new LinkedHashMap<>();
        for (EntityAITasks.EntityAITaskEntry entry : tasks.taskEntries) {
            if (entry.action instanceof MaidTemptGoal) return;
            if (!(entry.action instanceof EntityAITempt tempt)) continue;
            if (!(read(tempt, SPEED_NAMES) instanceof Double speed)
                    || !(read(tempt, ITEM_NAMES) instanceof Set<?> items)
                    || !(read(tempt, SCARED_NAMES) instanceof Boolean scared)) continue;
            Settings settings = new Settings(entry.priority, speed, scared);
            for (Object item : items) {
                if (item instanceof Item bait) {
                    groups.computeIfAbsent(settings, key -> new HashSet<>()).add(bait);
                }
            }
        }
        groups.forEach((settings, items) -> tasks.addTask(settings.priority(),
                new MaidTemptGoal(creature, settings.speed(), items, settings.scared())));
    }

    private static Object read(Object target, String[] names) {
        for (String name : names) {
            try {
                Field field = EntityAITempt.class.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target);
            } catch (ReflectiveOperationException ignored) {
                // 试下一个名字
            }
        }
        return null;
    }
}
