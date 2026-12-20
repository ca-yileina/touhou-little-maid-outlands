package com.github.tartaricacid.touhoulittlemaid.entity.ai;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.entity.ai.EntityAIAvoidEntity;
import net.minecraft.entity.monster.EntityCreeper;

/**
 * <b>苦力怕避开女仆</b> —— 对齐 26.1
 * {@code event/EntityJoinWorldEvent.onCreeperJoinWorld}：
 * {@code creeper.goalSelector.addGoal(1, new AvoidEntityGoal<>(creeper, EntityMaid.class, 6, 1, 1.2))}。
 *
 * <p>1.12.2 的 {@link EntityAIAvoidEntity} 参数完全对应：避开距离 6 格，
 * 远距离速度倍率 1.0，近距离（7 格内）速度倍率 1.2。优先级 1 高于苦力怕
 * 自身的膨胀（2）与近战（4），因此苦力怕会优先躲开女仆而不是贴脸引爆。
 */
public final class CreeperAvoidMaidGoal extends EntityAIAvoidEntity<EntityMaid> {
    public static final float AVOID_DISTANCE = 6.0F;
    public static final double FAR_SPEED = 1.0D;
    public static final double NEAR_SPEED = 1.2D;

    public CreeperAvoidMaidGoal(EntityCreeper creeper) {
        super(creeper, EntityMaid.class, AVOID_DISTANCE, FAR_SPEED, NEAR_SPEED);
    }
}
