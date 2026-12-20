package com.github.tartaricacid.touhoulittlemaid.entity.projectile;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityPowerPoint;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.projectile.EntityThrowable;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.world.World;

/**
 * <b>投掷 P 点 —— 对齐上游 {@code EntityThrowPowerPoint}</b>。
 *
 * <p>上游 {@code extends ThrowableItemProjectile}，右键把 P 点像经验瓶一样抛出，
 * 命中后一次炸出 30~89 个分档小 P 点。1.12.2 用 {@link EntityThrowable} 等价实现：
 * {@code getGravityVelocity()=0.07} 抛物线，{@code onImpact} 服务端分裂 +
 * 治疗绿飞溅粒子，然后 {@code setDead()}。客户端渲染沿用 {@code RenderSnowball}
 * 拿 power_point 物品图标（飞行中的是一道红"P"，落地才散成光点，易辨认）。
 */
public final class EntityThrowPowerPoint extends EntityThrowable {

    /** 抛物线重力，与上游 getGravity()=0.07 一致（1.12.2 用 getGravityVelocity）。 */
    private static final float GRAVITY = 0.07F;

    public EntityThrowPowerPoint(World worldIn) {
        super(worldIn);
    }

    public EntityThrowPowerPoint(World worldIn, EntityLivingBase throwerIn) {
        super(worldIn, throwerIn);
    }

    public EntityThrowPowerPoint(World worldIn, double x, double y, double z) {
        super(worldIn, x, y, z);
    }

    @Override
    protected float getGravityVelocity() {
        return GRAVITY;
    }

    @Override
    protected void onImpact(RayTraceResult result) {
        if (this.world.isRemote) {
            return;
        }
        // 上游：PARTICLES_SPELL_POTION_SPLASH(治疗绿) + count=30+rand30+rand30
        int count = 30 + this.rand.nextInt(30) + this.rand.nextInt(30);
        for (int i = 0; i < 18; i++) {
            this.world.spawnParticle(EnumParticleTypes.SPELL_MOB,
                    this.posX + (this.rand.nextDouble() - 0.5D) * 0.6D,
                    this.posY + this.rand.nextDouble() * 0.4D,
                    this.posZ + (this.rand.nextDouble() - 0.5D) * 0.6D,
                    0.15D, 0.9D, 0.15D);
        }
        // 分裂成一把分档小 P 点（每个 EntityPowerPoint 自带随机初速散开）
        while (count > 0) {
            int value = EntityPowerPoint.splitValue(count);
            if (value <= 0) {
                break;
            }
            count -= value;
            this.world.spawnEntity(new EntityPowerPoint(this.world,
                    this.posX, this.posY, this.posZ, value));
        }
        this.setDead();
    }
}
