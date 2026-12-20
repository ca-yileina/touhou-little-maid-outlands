package com.github.tartaricacid.touhoulittlemaid.block;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.init.MobEffects;
import net.minecraft.potion.PotionEffect;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;

import java.util.List;

/**
 * <b>女仆信标的方块实体</b> —— 对齐 26.1 {@code BlockEntityMaidBeacon} 的 buff 部分。
 *
 * <p>每 60 tick 给 12 格内的女仆补满血并续 3 秒抗性。刻意<b>只作用于
 * {@link EntityMaid}</b>：上游的信标是「女仆专用设施」，给玩家加 buff 会让
 * 玩家蹲在女仆信标旁边而不是去打怪，语义就偏了。
 *
 * <p>抗性用短时长 + 高频续期的组合，而不是一次给 600 tick：
 * 玩家拆掉信标后 buff 应该在 3 秒内消失，而不是继续挂 30 秒。
 */
public final class TileEntityMaidBeacon extends TileEntity implements net.minecraft.util.ITickable {

    private static final double RADIUS = 12.0D;
    private static final int INTERVAL = 60;
    private static final int RESISTANCE_TICKS = 60;

    private int cooldown = 0;

    @Override
    public void update() {
        if (this.world == null || this.world.isRemote) {
            return;
        }
        if (--this.cooldown > 0) {
            return;
        }
        this.cooldown = INTERVAL;
        buffNearbyMaids();
    }

    private void buffNearbyMaids() {
        BlockPos pos = this.getPos();
        AxisAlignedBB box = new AxisAlignedBB(pos).grow(RADIUS);
        List<EntityMaid> maids = this.world.getEntitiesWithinAABB(EntityMaid.class, box);
        for (EntityMaid maid : maids) {
            if (maid.isDead) continue;
            // 满血时也续抗性，否则站在信标旁边等于没效果
            float max = (float) maid.getEntityAttribute(SharedMonsterAttributes.MAX_HEALTH)
                    .getAttributeValue();
            if (maid.getHealth() < max) {
                maid.heal(1.0F);
            }
            maid.addPotionEffect(new PotionEffect(
                    MobEffects.RESISTANCE, RESISTANCE_TICKS, 0, true, false));
        }
    }

    @Override
    public boolean shouldRefresh(net.minecraft.world.World world,
                                 BlockPos pos, net.minecraft.block.state.IBlockState oldState,
                                 net.minecraft.block.state.IBlockState newState) {
        return oldState.getBlock() != newState.getBlock();
    }

    @Override
    public double getMaxRenderDistanceSquared() {
        // 信标有光柱感，远一点也要渲染
        return 64.0D * 64.0D;
    }
}
