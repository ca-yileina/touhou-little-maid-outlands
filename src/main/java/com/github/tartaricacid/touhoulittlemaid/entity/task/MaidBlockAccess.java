package com.github.tartaricacid.touhoulittlemaid.entity.task;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.event.ForgeEventFactory;

/**
 * <b>女仆能否破坏这一格方块</b>（r16）—— 对齐 26.1
 * {@code MaidWorldInteractionManager.canDestroyBlock}：
 * <pre>
 *   block.canEntityDestroy(state, level, pos, maid) &amp;&amp; onEntityDestroyBlock(maid, pos, state)
 * </pre>
 *
 * <p><b>刻意不看 {@code mobGriefing} 规则</b>（r16 勘误）：上游 26.1 全源码对
 * {@code mobGriefing} <b>零引用</b>。女仆是玩家亲手安排的工人，收田 / 扫雪不该被
 * 「生物破坏方块」这条给苦力怕和末影人准备的规则管住。build219 起加在任务入口的
 * {@code getMobGriefingEvent} 整体门控，注释写的是「上游 26.1 也有此门控」——该前提
 * 不成立；实际后果是任何关掉该规则的世界 / 服务器（防苦力怕炸坑时非常常见）里，
 * 耕作 / 割草 / 收瓜 / 甘蔗 / 可可 / 扫雪六类女仆<b>全部原地罢工</b>，玩家只看到
 * 「选了任务却站着不动」。
 *
 * <p>领地保护类模组仍可逐格取消 {@code LivingDestroyBlockEvent}，保护能力不降级。
 */
public final class MaidBlockAccess {

    private MaidBlockAccess() {}

    /** 收割 / 破坏前逐格调用；被方块自身或事件拒绝时返回 false。 */
    public static boolean canDestroy(EntityMaid maid, World world, BlockPos pos) {
        if (maid == null || world == null || pos == null) return false;
        IBlockState state = world.getBlockState(pos);
        return state.getBlock().canEntityDestroy(state, world, pos, maid)
                && ForgeEventFactory.onEntityDestroyBlock(maid, pos, state);
    }
}
