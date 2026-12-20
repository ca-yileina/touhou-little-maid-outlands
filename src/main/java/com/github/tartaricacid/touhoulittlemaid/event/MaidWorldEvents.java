package com.github.tartaricacid.touhoulittlemaid.event;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.CreeperAvoidMaidGoal;
import net.minecraft.entity.ai.EntityAITasks;
import net.minecraft.entity.monster.EntityCreeper;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * <b>实体加入世界事件</b> —— 对齐 26.1 {@code event/EntityJoinWorldEvent}。
 *
 * <p>苦力怕加入世界时注册避开女仆的目标（距离 6 格、速度 1.0 / 1.2、优先级 1），
 * 这是上游「对苦力怕的处理」的核心：由苦力怕主动远离女仆，而不是让攻击女仆
 * 在战斗逻辑里写苦力怕专属退避。
 */
public final class MaidWorldEvents {

    @SubscribeEvent
    public void onEntityJoinWorld(EntityJoinWorldEvent event) {
        if (event.getWorld() == null || event.getWorld().isRemote) return;
        if (!(event.getEntity() instanceof EntityCreeper creeper)) return;
        for (EntityAITasks.EntityAITaskEntry entry : creeper.tasks.taskEntries) {
            if (entry.action instanceof CreeperAvoidMaidGoal) return;
        }
        creeper.tasks.addTask(1, new CreeperAvoidMaidGoal(creeper));
    }
}
