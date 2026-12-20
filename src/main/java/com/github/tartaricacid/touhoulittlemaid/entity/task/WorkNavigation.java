package com.github.tartaricacid.touhoulittlemaid.entity.task;

import com.github.tartaricacid.touhoulittlemaid.ai.ApproachMemory;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.math.BlockPos;

import java.util.UUID;

/** 每个工作执行器独立持有，只有实际发起追踪时才推进停滞计数。 */
final class WorkNavigation {
    private WorkNavigation() {}

    static boolean walk(EntityMaid maid, BlockPos pos, ApproachMemory<BlockPos> memory, double speed) {
        if (!memory.observe(pos, Math.sqrt(maid.getDistanceSqToCenter(pos)), maid.ticksExisted)) return false;
        if (maid.getNavigator().tryMoveToXYZ(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, speed)) return true;
        memory.reject(pos, maid.ticksExisted);
        return false;
    }

    static boolean follow(EntityMaid maid, EntityLivingBase target, ApproachMemory<UUID> memory) {
        UUID id = target.getUniqueID();
        if (!memory.observe(id, maid.getDistance(target), maid.ticksExisted)) return false;
        if (maid.getNavigator().tryMoveToEntityLiving(target, 1.0D)) return true;
        memory.reject(id, maid.ticksExisted);
        return false;
    }
}
