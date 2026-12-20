package com.github.tartaricacid.touhoulittlemaid.internal;

import com.github.tartaricacid.touhoulittlemaid.api.LittleMaidAPI;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.task.MaidTaskExecutors;
import com.github.tartaricacid.touhoulittlemaid.item.bauble.BaubleManager;
import com.github.tartaricacid.touhoulittlemaid.item.bauble.MaidBaubleEffect;
import net.minecraft.item.ItemStack;

/**
 * {@link LittleMaidAPI} 的内部实现：把已经稳定存在的 Manager 能力委托出去。
 *
 * <p>这里不含任何新逻辑——每个方法都是对现有公开 Manager 方法的直接转发，
 * 因此 API 表面与内部行为永远一致，不会出现「API 说有、实际没有」的漂移。
 * 约束照旧：本包只允许被 api 层调用，业务代码不得反向依赖 internal。
 */
public final class LittleMaidAPIImpl implements LittleMaidAPI {

    @Override
    public boolean isBauble(ItemStack stack) {
        return BaubleManager.isBauble(stack);
    }

    @Override
    public MaidBaubleEffect getBaubleEffect(ItemStack stack) {
        return BaubleManager.get(stack);
    }

    @Override
    public boolean hasTask(String taskId) {
        return MaidTaskExecutors.has(taskId);
    }

    @Override
    public int taskCount() {
        return MaidTaskExecutors.count();
    }

    @Override
    public boolean isMuted(EntityMaid maid) {
        return BaubleManager.isMuted(maid);
    }
}
