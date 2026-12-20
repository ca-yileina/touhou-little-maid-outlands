package com.github.tartaricacid.touhoulittlemaid.entity.task;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidPerception;
import com.github.tartaricacid.touhoulittlemaid.item.ItemExtinguisher;
import net.minecraft.block.BlockFire;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.EntityMob;
import net.minecraft.entity.passive.EntityTameable;
import net.minecraft.init.SoundEvents;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EnumHand;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * <b>灭火任务</b> —— 对齐 26.1 {@code TaskExtinguishing + MaidExtinguishingTask}
 * 与 {@code EntityExtinguishingAgent}。
 *
 * <p>上游目标不是无主的火焰方块，而是<b>着火的实体会员</b>：
 * <ul>
 *   <li>主人在家园内且着火：走到 2 格内朝主人位置喷出灭火代理；</li>
 *   <li>女仆自身着火：立即朝自己位置喷出代理；</li>
 *   <li>2×1×2 内有其他着火的 {@code TamableAnimal}：朝女仆位置喷出代理。</li>
 * </ul>
 * 代理持续 60 tick：第 5 tick 清除 2×1×2 范围内实体火焰与 5×3×5 范围内火焰方块，
 * 随后每 5 tick 对缓存下来的火焰免疫怪物造成 2 点魔法伤害。
 *
 * <p>1.12.2 侧把代理表现为本执行器内的短生命周期喷雾场（{@link Spray}），
 * 不新增实体注册与渲染资源，但行为时序、范围、伤害和消耗与上游一致。
 * 灭火器必须真的在主手（没有就从背包取），每次喷出消耗 1 点耐久。
 */
public final class ExtinguishTaskExecutor implements MaidTaskExecutor {

    private static final int CHECK_INTERVAL = 12;
    private static final double OWNER_REACH = 2.0D;
    private static final double WALK_SPEED = 0.6D;
    private static final int SPRAY_LIFE = 3 * 20;
    private static final int SPRAY_FIRE_AGE = 5;
    private static final int SPRAY_DAMAGE_INTERVAL = 5;

    private long nextCheckTick;
    private final List<Spray> sprays = new ArrayList<>();

    private static final class Spray {
        final BlockPos center;
        int age;
        List<EntityMob> fireImmune = List.of();

        Spray(BlockPos center) {
            this.center = center.toImmutable();
        }
    }

    @Override public int idleRetryTicks() { return 2; }

    @Override
    public String taskId() { return "extinguishing"; }

    @Override
    public boolean tick(EntityMaid maid) {
        World world = maid.world;
        if (world == null || world.isRemote) return false;

        tickSprays(world);

        // 前提：主手有灭火器。没有就从背包拿，还没有就停止新喷射（已存在的喷雾继续生效）
        if (!maid.equipFromBackpack(s -> s.getItem() instanceof ItemExtinguisher)) {
            return !sprays.isEmpty();
        }

        boolean busy = false;
        boolean spawned = false;
        boolean canSpray = maid.ticksExisted >= nextCheckTick;

        EntityLivingBase owner = maid.getOwner();
        if (owner != null && owner.isEntityAlive() && owner.isBurning()
                && MaidPerception.withinHome(maid, owner.getPosition())) {
            busy = true;
            if (maid.getDistance(owner) <= OWNER_REACH) {
                maid.getNavigator().clearPath();
                if (canSpray) {
                    spawnSpray(world, owner.posX, owner.posY, owner.posZ);
                    damageExtinguisher(maid);
                    spawned = true;
                }
            } else {
                maid.getLookHelper().setLookPositionWithEntity(owner, 30.0F, 30.0F);
                if (maid.getNavigator().noPath() || maid.ticksExisted % 5 == 0) {
                    maid.getNavigator().tryMoveToEntityLiving(owner, WALK_SPEED);
                }
            }
        }

        if (!spawned && maid.isBurning()) {
            busy = true;
            if (canSpray) {
                spawnSpray(world, maid.posX, maid.posY, maid.posZ);
                damageExtinguisher(maid);
                spawned = true;
            }
        }

        if (!spawned) {
            List<EntityTameable> tameables = world.getEntitiesWithinAABB(EntityTameable.class,
                    maid.getEntityBoundingBox().grow(2.0D, 1.0D, 2.0D),
                    e -> e != maid && e.isEntityAlive() && e.isBurning());
            if (!tameables.isEmpty()) {
                busy = true;
                if (canSpray) {
                    spawnSpray(world, maid.posX, maid.posY, maid.posZ);
                    damageExtinguisher(maid);
                    spawned = true;
                }
            }
        }

        if (spawned) {
            nextCheckTick = (long) maid.ticksExisted + CHECK_INTERVAL + maid.getRNG().nextInt(CHECK_INTERVAL);
        }
        return busy || !sprays.isEmpty();
    }

    private void spawnSpray(World world, double x, double y, double z) {
        BlockPos center = new BlockPos(x, y, z);
        sprays.add(new Spray(center));
        world.playSound(null, center, SoundEvents.BLOCK_FIRE_EXTINGUISH,
                SoundCategory.BLOCKS, 0.6F, 1.0F);
    }

    private static void damageExtinguisher(EntityMaid maid) {
        maid.swingArm(EnumHand.MAIN_HAND);
        maid.damageMainHand(1);
    }

    private void tickSprays(World world) {
        if (sprays.isEmpty()) return;
        Iterator<Spray> it = sprays.iterator();
        while (it.hasNext()) {
            Spray spray = it.next();
            spray.age++;
            if (spray.age > SPRAY_LIFE) {
                it.remove();
                continue;
            }
            if (spray.age == SPRAY_FIRE_AGE) {
                removeBlockFire(world, spray.center);
                removeEntityFire(world, spray.center, spray);
            }
            if (spray.age % SPRAY_DAMAGE_INTERVAL == 0 && !spray.fireImmune.isEmpty()) {
                for (EntityMob mob : spray.fireImmune) {
                    if (mob != null && mob.isEntityAlive() && mob.world == world) {
                        mob.attackEntityFrom(DamageSource.MAGIC, 2.0F);
                    }
                }
            }
            if (spray.age % 10 == 0) {
                world.spawnParticle(EnumParticleTypes.CLOUD,
                        spray.center.getX() + 0.5D + (world.rand.nextDouble() - 0.5D) * 2.0D,
                        spray.center.getY() + 0.5D + world.rand.nextDouble() * 0.5D,
                        spray.center.getZ() + 0.5D + (world.rand.nextDouble() - 0.5D) * 2.0D,
                        0.0D, 0.1D, 0.0D);
            }
        }
    }

    private static void removeBlockFire(World world, BlockPos center) {
        BlockPos min = center.add(-2, -1, -2);
        BlockPos max = center.add(2, 1, 2);
        for (BlockPos pos : BlockPos.getAllInBox(min, max)) {
            if (world.getBlockState(pos).getBlock() instanceof BlockFire) {
                world.setBlockToAir(pos);
            }
        }
    }

    private static void removeEntityFire(World world, BlockPos center, Spray spray) {
        AxisAlignedBB box = new AxisAlignedBB(center).grow(2.0D, 1.0D, 2.0D);
        List<EntityLivingBase> entities = world.getEntitiesWithinAABB(EntityLivingBase.class, box);
        for (EntityLivingBase entity : entities) {
            entity.extinguish();
        }
        spray.fireImmune = new ArrayList<>(world.getEntitiesWithinAABB(EntityMob.class, box,
                net.minecraft.entity.Entity::isImmuneToFire));
    }

    @Override
    public void reset() {
        sprays.clear();
        nextCheckTick = 0;
    }
}
