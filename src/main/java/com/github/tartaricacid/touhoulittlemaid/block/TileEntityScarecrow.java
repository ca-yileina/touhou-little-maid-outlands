package com.github.tartaricacid.touhoulittlemaid.block;

import net.minecraft.entity.monster.EntityMob;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.List;

/**
 * <b>稻草人的方块实体</b> —— 对齐 26.1 {@code BlockEntityScarecrow} 的「驱怪」职责。
 *
 * <p>每 10 tick 扫一次 8 格半径内的 {@code EntityMob}，把它沿「远离稻草人」的方向
 * 挪一小步。选位移而不是 {@code addPotionEffect(SLOWNESS)} 的原因：
 * <ul>
 *   <li>缓慢只降低移速，怪物还是会贴到玩家脸上；位移才是「走不近」，语义对；</li>
 *   <li>缓慢会作用到范围内的所有生物，包括玩家的女仆和宠物 —— 上游只针对敌对生物。</li>
 * </ul>
 *
 * <p><b>为什么不用 {@code motionX += v}</b>：1.12.2 的 {@code EntityLiving} 每个
 * tick 都由 {@code EntityMoveHelper}/{@code PathNavigate} 重写 motion，外部加的速度
 * 会在下一 tick 被抹掉，实测推不动僵尸（僵尸照样一路小跑到玩家面前）。改成
 * {@link net.minecraft.entity.Entity#move(MoverType, double, double, double)}
 * 直接改坐标 —— 它会走碰撞检测，不会被 AI 覆盖，且不会把怪物塞进方块里。
 *
 * <p>节流到 10 tick（0.15 格 / 0.5 秒 ≈ 0.3 格每秒）：每 tick 推会让怪物抖动得像筛糠，
 * 而且白耗性能。
 */
public final class TileEntityScarecrow extends TileEntity implements net.minecraft.util.ITickable {

    private static final double RADIUS = 8.0D;
    private static final double STEP = 0.15D;
    private static final int INTERVAL = 10;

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
        pushMobsAway();
    }

    private void pushMobsAway() {
        BlockPos pos = this.getPos();
        AxisAlignedBB box = new AxisAlignedBB(pos).grow(RADIUS);
        List<EntityMob> mobs = this.world.getEntitiesWithinAABB(EntityMob.class, box);
        if (mobs.isEmpty()) {
            return;
        }
        Vec3d center = new Vec3d(pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 0.5D);
        for (EntityMob mob : mobs) {
            Vec3d away = mob.getPositionVector().subtract(center);
            double len = away.length();
            if (len < 0.01D) {
                // 正好站在方块里：朝随机水平方向推，避免除零
                away = new Vec3d(mob.getRNG().nextDouble() - 0.5D, 0.0D,
                        mob.getRNG().nextDouble() - 0.5D);
                len = Math.max(away.length(), 0.01D);
            }
            double beforeX = mob.posX;
            double beforeZ = mob.posZ;
            // 直接位移（带碰撞），不走 motion：AI 每 tick 都会重写 motion
            mob.move(net.minecraft.entity.MoverType.SELF,
                    away.x / len * STEP, 0.0D, away.z / len * STEP);
            // 只推水平，不抬升：不然怪物会被弹起来
            // debug 级别：正常游玩不刷屏，排查「为什么怪物还是贴脸」时打开 logger 即可
            com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.LOGGER.debug(
                    "[TLM/scarecrow] {} @{} 被推离 ({}, {}, {}): ({}, {}) -> ({}, {})",
                    mob.getName(), pos,
                    String.format("%.2f", center.x), String.format("%.2f", center.y),
                    String.format("%.2f", center.z),
                    String.format("%.3f", beforeX), String.format("%.3f", beforeZ),
                    String.format("%.3f", mob.posX), String.format("%.3f", mob.posZ));
        }
    }

    @Override
    public boolean shouldRefresh(net.minecraft.world.World world,
                                 BlockPos pos, net.minecraft.block.state.IBlockState oldState,
                                 net.minecraft.block.state.IBlockState newState) {
        // 只换朝向时不要重建 TE，否则冷却和白名单全丢
        return oldState.getBlock() != newState.getBlock();
    }
}
