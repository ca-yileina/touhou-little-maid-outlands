package com.github.tartaricacid.touhoulittlemaid.entity;

import com.github.tartaricacid.touhoulittlemaid.data.MaidPower;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.registry.IEntityAdditionalSpawnData;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * <b>P 点实体</b>—— 对齐 26.1 {@code entity/item/EntityPowerPoint}。
 *
 * <p>妖精死亡时炸成一地会飘的小光点，玩家走过去自动吸过来，碰到就加 P 点。
 * 1.12.2 没有 {@code EntityType} + {@code SynchedEntityData}，这里把
 * 「值 / 血量 / 存在时间」直接写成普通字段并用 {@link IEntityAdditionalSpawnData}
 * 在生成包里带过去 —— 效果等价，且比自定义 DATA_WATCHER 索引更不容易错位。
 *
 * <p>数值语义：{@code value} 是 P 点的「整数值」，100 点 = 1.0 Power。
 * 上游 {@code getPowerValue} 会把一个大数拆成 1/3/5/7/9 的小点，
 * 本项目沿用同一套拆分，保证地上看到的是「一把小点」而不是一个巨块。
 */
public class EntityPowerPoint extends Entity implements IEntityAdditionalSpawnData {

    private static final int MAX_AGE = 6000;
    private static final double ATTRACT_DISTANCE = 8.0D;

    /** 存在的 tick 数。与上游字段同名，NBT 键也一致。 */
    public int tickCount;
    public int age;
    public int throwTime;
    public int value;

    private int health = 5;
    private EntityPlayer followingPlayer;

    public EntityPowerPoint(World world) {
        super(world);
        this.setSize(0.25F, 0.25F);
        this.noClip = false;
    }

    public EntityPowerPoint(World world, double x, double y, double z, int value) {
        this(world);
        this.setPosition(x, y, z);
        this.rotationYaw = this.rand.nextFloat() * 360.0F;
        this.motionX = (this.rand.nextDouble() * 0.2D - 0.1D) * 2.0D;
        this.motionY = this.rand.nextDouble() * 0.2D * 2.0D;
        this.motionZ = (this.rand.nextDouble() * 0.2D - 0.1D) * 2.0D;
        this.value = value;
    }

    /**
     * 把一个大数值拆成上游分档，<b>逐字对齐 26.1 {@code EntityPowerPoint.getPowerValue}</b>。
     *
     * <p>上游分档为 485/385/285/185/89/34/13/7/5/3/1（注意 36→34、17→13 这两处
     * 返回值与阈值不同，是上游真实行为）。build178 之前只有 9/7/5/3/1，右键 P 点
     * 炸出的数值与上游完全不同 —— 本版改为完整 11 档，保证「右键炸出的 P 点经验」
     * 与上游一致。拆出来的每个点单独生成实体，视觉上是一把散开的小光点。
     */
    public static int splitValue(int powerValue) {
        if (powerValue >= 485) return 485;
        if (powerValue >= 385) return 385;
        if (powerValue >= 285) return 285;
        if (powerValue >= 185) return 185;
        if (powerValue >= 89) return 89;
        if (powerValue >= 36) return 34;
        if (powerValue >= 17) return 13;
        if (powerValue >= 7) return 7;
        if (powerValue >= 5) return 5;
        return powerValue >= 3 ? 3 : 1;
    }

    /** 4 P = 1 XP，对齐上游（P 点溢出上限后按这个比率转经验）。 */
    public static int powerToXp(int powerValue) {
        return powerValue / 4;
    }

    @Override
    protected void entityInit() {
        // 无同步字段：值通过生成包携带，之后不再变化
    }

    @Override
    public void onUpdate() {
        this.prevPosX = this.posX;
        this.prevPosY = this.posY;
        this.prevPosZ = this.posZ;

        if (this.throwTime > 0) {
            --this.throwTime;
        }

        // 1) 流体 / 重力
        if (this.isInWater()) {
            this.motionX *= 0.99D;
            this.motionY = Math.min(this.motionY + 0.0005D, 0.06D);
            this.motionZ *= 0.99D;
        } else if (!this.hasNoGravity()) {
            this.motionY -= 0.03D;
        }

        if (this.isInLava()) {
            this.motionX = (this.rand.nextDouble() - this.rand.nextDouble()) * 0.2D;
            this.motionY = 0.2D;
            this.motionZ = (this.rand.nextDouble() - this.rand.nextDouble()) * 0.2D;
        }

        // 2) 被玩家吸引：距离越近吸力越强（平方衰减，和上游一致）
        this.attract();

        // 3) 位移 + 地面摩擦
        this.move(net.minecraft.entity.MoverType.SELF, this.motionX, this.motionY, this.motionZ);
        double slip = 0.98D;
        if (this.onGround) {
            slip = this.world.getBlockState(
                    new net.minecraft.util.math.BlockPos(this.posX, this.posY - 0.01D, this.posZ))
                    .getBlock().slipperiness * 0.98D;
        }
        this.motionX *= slip;
        this.motionY *= 0.98D;
        this.motionZ *= slip;
        if (this.onGround) {
            this.motionY *= -0.9D;
        }

        ++this.tickCount;
        ++this.age;
        if (this.age >= MAX_AGE) {
            this.setDead();
        }
    }

    private void attract() {
        // 每 20 tick 重挑一次目标，避免每 tick 全服搜玩家
        if (this.ticksExisted % 20 == 0 || this.followingPlayer == null) {
            this.followingPlayer = this.world.getClosestPlayerToEntity(this, ATTRACT_DISTANCE);
        }
        EntityPlayer player = this.followingPlayer;
        if (player == null || player.isSpectator() || !player.isEntityAlive()) {
            this.followingPlayer = null;
            return;
        }

        double dx = player.posX - this.posX;
        double dy = player.posY + player.getEyeHeight() / 2.0D - this.posY;
        double dz = player.posZ - this.posZ;
        double length = MathHelper.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < ATTRACT_DISTANCE && length > 0.05D) {
            double factor = 1.0D - length / ATTRACT_DISTANCE;
            double pull = factor * factor * 0.1D;
            this.motionX += dx / length * pull;
            this.motionY += dy / length * pull;
            this.motionZ += dz / length * pull;
        }
    }

    @Override
    public void onCollideWithPlayer(EntityPlayer player) {
        if (this.world.isRemote || this.isDead) {
            return;
        }
        // 生成后 10 tick 内不许吸，否则一炸出来就被脚下玩家瞬间收走，看不到飘的过程
        if (this.throwTime > 0 || player.xpCooldown > 0) {
            return;
        }
        player.xpCooldown = 2;
        this.collect(player);
    }

    /** 被玩家拾取：加 P 点，溢出部分按 4P = 1XP 转经验。 */
    private void collect(EntityPlayer player) {
        if (this.value > 0) {
            float before = MaidPower.get(player);
            float gain = this.value / 100.0F;
            if (before + gain > MaidPower.MAX) {
                MaidPower.set(player, MaidPower.MAX);
                // 对齐上游：P 点补满后仍按整颗 P 点数值折算经验（不是只算溢出部分）
                player.addExperience(powerToXp(this.value));
            } else {
                MaidPower.add(player, gain);
            }
        }
        com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.trigger(
                player, com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements.PICKUP_POWER_POINT);

        // 拾取表现：一小团云 + 经验音效（上游用自定义音效，本地暂用原版等价物）
        for (int i = 0; i < 5; i++) {
            this.world.spawnParticle(EnumParticleTypes.CLOUD,
                    this.posX + this.rand.nextFloat() - 0.5D,
                    this.posY + this.rand.nextFloat() - 0.5D,
                    this.posZ + this.rand.nextFloat() - 0.5D,
                    0.0D, 0.0D, 0.0D);
        }
        this.world.playSound(null, this.posX, this.posY, this.posZ,
                net.minecraft.init.SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP,
                SoundCategory.PLAYERS, 0.4F, 1.6F + this.rand.nextFloat() * 0.2F);
        this.setDead();
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    public boolean canBePushed() {
        return false;
    }

    @Override
    public boolean attackEntityFrom(DamageSource source, float amount) {
        // 上游：P 点有 5 点血，能被砍掉（防止满地乱飘卡服）
        if (this.world.isRemote || this.isDead) {
            return false;
        }
        this.health -= (int) amount;
        if (this.health <= 0) {
            this.setDead();
        }
        return true;
    }

    @Override
    protected void readEntityFromNBT(NBTTagCompound compound) {
        this.health = compound.getShort("Health");
        this.age = compound.getShort("Age");
        this.value = compound.getShort("Value");
    }

    @Override
    protected void writeEntityToNBT(NBTTagCompound compound) {
        compound.setShort("Health", (short) this.health);
        compound.setShort("Age", (short) this.age);
        compound.setShort("Value", (short) this.value);
    }

    @Override
    public void writeSpawnData(ByteBuf buffer) {
        buffer.writeInt(this.value);
    }

    @Override
    public void readSpawnData(ByteBuf additionalData) {
        this.value = additionalData.readInt();
    }

    /** 供渲染器取图标等级 —— 逐字对齐上游 {@code EntityPowerPoint.getIcon()}。 */
    @SideOnly(Side.CLIENT)
    public int getIconIndex() {
        if (this.value >= 485) return 10;
        if (this.value >= 385) return 9;
        if (this.value >= 285) return 8;
        if (this.value >= 185) return 7;
        if (this.value >= 89) return 6;
        if (this.value >= 36) return 5;
        if (this.value >= 17) return 4;
        if (this.value >= 7) return 3;
        if (this.value >= 5) return 2;
        return this.value >= 3 ? 1 : 0;
    }

    /** 渲染用：P 点当作一个小物品展示。 */
    @SideOnly(Side.CLIENT)
    public ItemStack iconStack() {
        return new ItemStack(com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.POWER_POINT);
    }

    @SideOnly(Side.CLIENT)
    public AxisAlignedBB renderBox() {
        return this.getEntityBoundingBox();
    }

    @SideOnly(Side.CLIENT)
    public SoundEvent pickupSound() {
        return net.minecraft.init.SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP;
    }
}
