package com.github.tartaricacid.touhoulittlemaid.entity;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.FairyAttackGoal;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.IRangedAttackMob;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.EntityAILookIdle;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.entity.ai.EntityAINearestAttackableTarget;
import net.minecraft.entity.ai.EntityAIWander;
import net.minecraft.entity.ai.EntityAIWatchClosest;
import net.minecraft.entity.monster.EntityMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.network.datasync.DataSerializers;
import net.minecraft.network.datasync.EntityDataManager;
import net.minecraft.util.DamageSource;
import net.minecraft.util.SoundEvent;
import net.minecraft.world.World;

import java.util.UUID;

/**
 * <b>女仆妖精</b> —— 对齐 26.1 {@code entity/monster/EntityFairy}。
 *
 * <p>上游：飞行敌对怪物，远程弹幕攻击玩家 / 女仆，死亡掉 P 点，
 * 18 种发色 + 5% Rick 彩蛋 + 10% 幼体（尺寸×0.75、双倍 P 点）。本版按 1.12.2
 * 设施语义对齐：
 * <ul>
 *   <li>继承 {@link EntityMob}（1.12.2 的 {@code EntityFlying} 不接入标准 AI
 *       系统，AI 类都要求 {@code EntityCreature}；用 EntityMob 才有完整
 *       tasks / 寻路 / IMob 标记）。悬空用无重力 + 每 tick 高度补偿模拟；</li>
 *   <li>远程攻击用本模组的 {@code EntityDanmaku}（无重力彩色弹丸）表达上游
 *       {@code DanmakuShoot} 弹幕；build177 起不再拿 {@link net.minecraft.entity.projectile.EntityTippedArrow}
 *       冒充（箭有重力、会插地、贴图是箭，与弹幕观感差别太大）。build 131 起对齐
 *       {@code FairyAttackGoal} 的「保持 6 格 / 悬停蓄力 20 tick / 旁观创造过滤」与
 *       {@code performRangedAttack} 的「难度伤害 + 90% 瞄准单发 / 10% 三连扇形」；</li>
 *   <li>{@code FairyType}（18 发色）与幼体标记存 dataManager + NBT；</li>
 *   <li><b>P 点掉落</b>由 {@code MaidAltarEvents.onLivingDeath} 的妖精专用必掉
 *       分支承担（对齐上游 {@code IHasPowerPoint}：不受普通怪概率/开关限制、
 *       幼体双倍）。</li>
 * </ul>
 *
 * <p>渲染（build 153）：{@code GeoRenderFairy} 用上游三个 bedrock 模型
 * （成年 {@code new_maid_fairy} / 幼体 {@code baby_maid_fairy}）+ 18 档发色
 * 贴图渲染，姿态由 {@code FairyGeoModel} 按上游 {@code EntityFairyModel#setupAnim}
 * 的 cos 公式程序化摆动（扇翅、摆臂、眨眼、悬空前倾）。上游
 * {@code USE_NEW_MAID_FAIRY_MODEL} 默认为 true，即默认就用新模型，故此处
 * 直接对齐该默认值，不额外做旧模型开关。
 *
 * @upstream 26.1 entity/monster/EntityFairy.java + FairyType.java
 */
public class EntityFairy extends EntityMob
        implements IRangedAttackMob, software.bernie.geckolib3.core.IAnimatable {

    private static final DataParameter<Integer> FAIRY_TYPE =
            EntityDataManager.createKey(EntityFairy.class, DataSerializers.VARINT);
    private static final DataParameter<Boolean> BABY =
            EntityDataManager.createKey(EntityFairy.class, DataSerializers.BOOLEAN);

    /** 与上游 FairyType 的 18 档发色一一对应（ordinal）。 */
    public static final String[] TYPE_NAMES = {
            "black", "orange", "white", "yellow", "brown", "red", "green", "blue",
            "pink", "lime", "cyan", "purple", "gray", "light_gray", "light_blue",
            "magenta", "light_purple", "gold"
    };

    private static final String RICK = "rick";

    /**
     * GeckoLib 动画数据容器。
     *
     * <p>妖精<b>没有</b> GeckoLib 动画文件 —— 上游也是程序化摆动（模型类里的
     * cos 公式），不是关键帧动画。但 {@code GeoEntityRenderer} 的泛型要求
     * {@code T extends EntityLivingBase & IAnimatable}，所以必须实现接口；
     * 控制器注册为空，{@code AnimationProcessor} 不会跑任何动画。
     */
    private final software.bernie.geckolib3.core.manager.AnimationFactory animationFactory =
            new software.bernie.geckolib3.core.manager.AnimationFactory(this);

    /** 上游 {@code AIMED_SHOT_PROBABILITY}：90% 瞄准射 / 10% 三连扇形。 */
    public static final float AIMED_SHOT_PROBABILITY = 0.9F;
    /** 上游 {@code performRangedAttack} 的难度基础伤害。 */
    public static final float DAMAGE_EASY = 1.0F;
    public static final float DAMAGE_NORMAL = 1.5F;
    public static final float DAMAGE_HARD = 2.0F;
    /** 上游 {@code registerGoals} 的 minDistance / speed。 */
    public static final double ATTACK_MIN_DISTANCE = 6.0D;
    public static final double ATTACK_SPEED = 1.0D;
    /** 上游 {@code SPEED_MODIFIER_BABY}：幼体 +0.2 乘算基础速度。 */
    public static final double BABY_SPEED_BONUS = 0.2D;
    /** 1.12.2 无 FLYING_SPEED 的实际移动语义（给 EntityFlying 用），用 MOVEMENT_SPEED 乘算等价。 */
    public static final int ATTR_OP_MULTIPLY_BASE = 1;
    private static final UUID BABY_SPEED_UUID =
            UUID.fromString("6f5a3c10-1b2d-4e7f-9a31-1c0d4e8f2b60");

    /**
     * 纯函数：难度 → 弹幕基础伤害（对齐上游 performRangedAttack 的 switch）。
     * 抽出来供离线契约校验，不依赖 Minecraft 实例。
     */
    public static float damageBase(EnumDifficulty difficulty) {
        if (difficulty == EnumDifficulty.HARD) return DAMAGE_HARD;
        if (difficulty == EnumDifficulty.NORMAL) return DAMAGE_NORMAL;
        return DAMAGE_EASY;
    }

    /**
     * 纯函数：上游 {@code FairyAttackGoal} 的 distanceFactor = 1 - distance / minDistance。
     * 越接近 minDistance 下界伤害越高（上限 1.0，下限 0）。
     */
    public static float distanceFactor(float distance, float minDistance) {
        if (minDistance <= 0.0F) return 0.0F;
        float percent = distance / minDistance;
        if (percent < 0.0F) percent = 0.0F;
        if (percent > 1.0F) percent = 1.0F;
        return 1.0F - percent;
    }

    /**
     * 目标选择过滤：创造 / 旁观玩家不作为妖精的攻击目标。
     *
     * <p>上游 {@code FairyAttackGoal#canContinueToUse} 就要求
     * {@code !player.isCreative() && !player.isSpectator()}。只把过滤放在攻击目标里
     * 会让「选择器选中 → 攻击目标放弃」每 tick 循环一次，妖精原地抽搐；
     * 这里做成纯函数，同时供选择器与离线契约使用。
     */
    public static boolean isTargetablePlayer(EntityPlayer player) {
        return player != null && !player.isCreative() && !player.isSpectator();
    }

    public EntityFairy(World worldIn) {
        super(worldIn);
        this.setSize(0.6F, 1.5F);
        // 悬空：无重力，靠 onUpdate 的高度补偿维持飞行高度
        this.setNoGravity(true);
    }

    @Override
    protected void entityInit() {
        super.entityInit();
        this.dataManager.register(FAIRY_TYPE, 0);
        this.dataManager.register(BABY, false);
    }

    @Override
    protected void initEntityAI() {
        // 对齐上游 26.1.2 registerGoals：专用 FairyAttackGoal（保持 6 格、悬停蓄力、
        // 旁观/创造过滤）。此前用 vanilla EntityAIAttackRanged（32 格贴脸连射），
        // 手感与上游弹幕战完全不同——这是 build 131 修掉的移植缺口。
        this.tasks.addTask(1, new FairyAttackGoal(this, ATTACK_MIN_DISTANCE, ATTACK_SPEED));
        this.tasks.addTask(3, new EntityAIWander(this, 1.0D));
        this.tasks.addTask(4, new EntityAIWatchClosest(this, EntityPlayer.class, 8.0F));
        this.tasks.addTask(5, new EntityAIWatchClosest(this, EntityMaid.class, 8.0F));
        this.tasks.addTask(6, new EntityAILookIdle(this));
        // 创造 / 旁观玩家在建目标阶段就排除。
        //
        // 只在 FairyAttackGoal 里排除是不够的：目标选择每 tick 会把创造玩家重新
        // 选成 attackTarget，attack goal 下一 tick 判定「不可攻击」→ 清目标 →
        // 再被选中，循环往复。表现是妖精围着创造玩家原地抽搐、反复起停，
        // 既不攻击也不游荡。这里把过滤前移到选择器，从源头断掉。
        this.targetTasks.addTask(1, new EntityAINearestAttackableTarget<>(
                this, EntityPlayer.class, 10, true, false, EntityFairy::isTargetablePlayer));
        this.targetTasks.addTask(2, new EntityAINearestAttackableTarget<>(this, EntityMaid.class, true));
    }

    @Override
    protected void applyEntityAttributes() {
        super.applyEntityAttributes();
        this.getEntityAttribute(SharedMonsterAttributes.MAX_HEALTH).setBaseValue(20.0D);
        this.getEntityAttribute(SharedMonsterAttributes.MOVEMENT_SPEED).setBaseValue(0.5D);
        this.getEntityAttribute(SharedMonsterAttributes.FOLLOW_RANGE).setBaseValue(32.0D);
    }

    /**
     * 悬停高度基准。
     *
     * <p>有攻击目标时以目标高度为准（略高 1.5 格，符合「空中骚扰」的上游观感），
     * 没有目标时回到海平面 +2。旧实现固定用海平面，导致在高山/洞穴生成的妖精
     * 要么永远吊在 y=64 打不到山下的人，要么在 y=100 悬着不下来 ——
     * 玩家既够不到也拉不开距离，属于「看得见摸不着」的体验 Bug。
     */
    private double flightFloor() {
        EntityLivingBase target = this.getAttackTarget();
        if (target != null) {
            return target.posY + 1.5D;
        }
        return this.world.getSeaLevel() + 2.0D;
    }

    /**
     * 悬空模拟：妖精不到地面不落地。
     *
     * <p>高度做<b>双向</b>收敛 —— 低于基准升、明显高于基准降、进入死区后阻尼归零。
     * 旧实现只有「低了才升 + 高了把 motionY 归零」，等于把当前高度当成新基准：
     * 被击退顶到高空后不会下来，在高处生成后也不会下降，玩家近战够不到、
     * 箭又因下坠打不中，妖精变成挂在天上的靶子。现在下降分支让它主动回到目标高度，
     * 上升分支仍保留 0.08 的限速，被击退不会一路冲顶。
     */
    @Override
    public void onUpdate() {
        super.onUpdate();
        if (this.world.isRemote) return;
        double diff = flightFloor() - this.posY;
        if (diff > 0.05D) {
            // 需要上升：限速，避免被击退后一路冲顶
            this.motionY = Math.min(0.08D, this.motionY + 0.01D);
        } else if (diff < -0.75D) {
            // 明显高于基准：主动下降（旧实现缺这一支）
            this.motionY = Math.max(-0.08D, this.motionY - 0.01D);
        } else {
            // 死区内阻尼收敛，避免在基准高度上下来回抖
            this.motionY *= 0.5D;
            if (Math.abs(this.motionY) < 0.004D) this.motionY = 0.0D;
        }
    }

    /** 对齐上游 finalizeSpawn：随机发色 + 5% Rick + 10% 幼体。 */
    @Override
    public net.minecraft.entity.IEntityLivingData onInitialSpawn(
            net.minecraft.world.DifficultyInstance difficulty,
            net.minecraft.entity.IEntityLivingData livingData) {
        net.minecraft.entity.IEntityLivingData result = super.onInitialSpawn(difficulty, livingData);
        this.setFairyType(this.rand.nextInt(TYPE_NAMES.length));
        if (this.rand.nextInt(20) == 0) {
            this.setCustomNameTag(RICK);
            this.setAlwaysRenderNameTag(true);
        }
        this.setBaby(this.rand.nextInt(10) == 0);
        return result;
    }

    // ------------------------------------------------------------------
    // 远程攻击（对齐上游 performRangedAttack：三连扇形弹幕）
    // ------------------------------------------------------------------

    @Override
    public void attackEntityWithRangedAttack(EntityLivingBase target, float distanceFactor) {
        // 对齐上游 26.1.2 performRangedAttack：难度基础伤害 + distanceFactor，
        // 90% 瞄准单发 / 10% 三连扇形。build177 起弹丸改用本模组的
        // EntityDanmaku（与上游 DanmakuShoot 语义一致：无重力、彩色、直飞），
        // 不再用 EntityTippedArrow 冒充箭矢。
        float base = damageBase(this.world.getDifficulty());
        float damage = distanceFactor + base;
        if (this.rand.nextFloat() <= AIMED_SHOT_PROBABILITY) {
            spawnDanmaku(target, damage, 0.0F);
        } else {
            // 上游 fanShapedShot：setFanNum(3).setYawTotal(Math.PI / 6) → 3 发、总扇形 30°。
            for (int i = -1; i <= 1; i++) {
                spawnDanmaku(target, damage + 0.5F, i * 15.0F);
            }
        }
        this.playSound(SoundEvents.ENTITY_SHULKER_SHOOT, 1.0F,
                1.0F / (this.getRNG().nextFloat() * 0.4F + 0.8F));
    }

    /** build179：妖精弹幕配色改为上游 13 色枚举 + 4 型图集。 */

    /**
     * 生成一枚朝目标直飞的弹幕；{@code yawOffsetDeg} 用于扇形散布，0 为瞄准单发。
     *
     * <p>与女仆 {@code AttackTaskExecutor#fireDanmaku} 用同一套弹道解算：
     * 方向向量 = (cos yaw·cos pitch, sin pitch, sin yaw·cos pitch)，
     * 直接喂给 {@code EntityDanmaku#shoot(vx, vy, vz, speed, inaccuracy)}。
     */
    private void spawnDanmaku(EntityLivingBase target, double damage, float yawOffsetDeg) {
        double ox = this.posX;
        double oy = this.posY + this.getEyeHeight() - 0.1D;
        double oz = this.posZ;
        double dx = target.posX - ox;
        double dy = target.posY + target.height * 0.5D - oy;
        double dz = target.posZ - oz;
        double horiz = Math.max(0.001D, Math.sqrt(dx * dx + dz * dz));
        double yaw = Math.atan2(dz, dx) + Math.toRadians(yawOffsetDeg);
        double pitch = Math.atan2(dy, horiz);
        double vx = Math.cos(yaw) * Math.cos(pitch);
        double vy = Math.sin(pitch);
        double vz = Math.sin(yaw) * Math.cos(pitch);

        com.github.tartaricacid.touhoulittlemaid.entity.projectile.EntityDanmaku pellet =
                new com.github.tartaricacid.touhoulittlemaid.entity.projectile.EntityDanmaku(this.world, this);
        pellet.setPosition(ox, oy, oz);
        pellet.setDamage((float) damage);
        // 对齐上游 setRandomColor().setRandomType()：每颗弹随机 13 色 × 4 型。
        pellet.setColor(com.github.tartaricacid.touhoulittlemaid.entity.projectile.DanmakuColor
                .random(this.getRNG()));
        pellet.setDanmakuType(com.github.tartaricacid.touhoulittlemaid.entity.projectile.DanmakuType
                .random(this.getRNG()));
        pellet.shoot(vx, vy, vz, FAIRY_DANMAKU_SPEED, 0.5F);
        this.world.spawnEntity(pellet);
    }

    /** 妖精弹速（上游 speed ≈ 1.2；女仆御币按 speedy 附魔可到 0.9×(1+n)）。 */
    private static final float FAIRY_DANMAKU_SPEED = 1.2F;

    @Override
    public void setSwingingArms(boolean swingingArms) {
        // 妖精无手臂骨骼，空实现即可
    }

    // ------------------------------------------------------------------
    // 发色 / 幼体（dataManager + NBT）
    // ------------------------------------------------------------------

    public int getFairyType() { return this.dataManager.get(FAIRY_TYPE); }

    public void setFairyType(int ordinal) {
        this.dataManager.set(FAIRY_TYPE,
                ((ordinal % TYPE_NAMES.length) + TYPE_NAMES.length) % TYPE_NAMES.length);
    }

    public boolean isBaby() { return this.dataManager.get(BABY); }

    public void setBaby(boolean baby) {
        this.dataManager.set(BABY, baby);
        this.setSize(baby ? 0.45F : 0.6F, baby ? 1.13F : 1.5F);
        // 对齐上游 setBaby：幼体加 0.2 乘算基础速度 modifier。上游用 FLYING_SPEED，
        // 但 1.12.2 的 FLYING_SPEED 只被 EntityFlying 读取、本地用 EntityMob + 无重力模拟，
        // 故改用 MOVEMENT_SPEED（本地实际移动速度来源）乘算，语义等价且真的影响寻路。
        // 属性只在服务端维护（对齐上游 !level.isClientSide() 守卫）。
        if (!this.world.isRemote) {
            IAttributeInstance speed = this.getEntityAttribute(SharedMonsterAttributes.MOVEMENT_SPEED);
            if (speed != null) {
                speed.removeModifier(BABY_SPEED_UUID);
                if (baby) {
                    speed.applyModifier(new AttributeModifier(
                            BABY_SPEED_UUID, "Fairy baby speed", BABY_SPEED_BONUS, ATTR_OP_MULTIPLY_BASE));
                }
            }
        }
    }

    /** 纯函数：幼体 modifier 的 operation（1=乘算基础），供离线校验。 */
    public static int babySpeedOperation() { return ATTR_OP_MULTIPLY_BASE; }

    @Override
    public boolean isChild() { return this.isBaby(); }

    /**
     * 空实现：妖精的姿态全部由 {@code FairyGeoModel#setLivingAnimations}
     * 按上游 cos 公式程序化计算，没有关键帧动画需要控制器驱动。
     */
    @Override
    public void registerControllers(software.bernie.geckolib3.core.manager.AnimationData data) {
        // 故意留空，原因见上
    }

    @Override
    public software.bernie.geckolib3.core.manager.AnimationFactory getFactory() {
        return this.animationFactory;
    }

    /**
     * 5% 彩蛋：自定义名恰为 {@code rick} 时换用 rick 贴图。
     *
     * <p>对齐上游 {@code EntityBabyFairyRenderer/NewEntityFairyRenderer} 的
     * {@code EntityFairy.RICK.equals(entity.getName().getString().toLowerCase())}；
     * 这里额外要求 {@code hasCustomName()}，避免实体类型显示名被翻译成 rick
     * 时误触发（1.12.2 的 {@code getName()} 会回落到类型名）。
     */
    public boolean isRick() {
        return this.hasCustomName()
                && RICK.equals(this.getCustomNameTag().toLowerCase(java.util.Locale.ENGLISH));
    }

    @Override
    protected SoundEvent getAmbientSound() { return SoundEvents.ENTITY_BAT_AMBIENT; }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.ENTITY_BAT_HURT; }

    @Override
    protected SoundEvent getDeathSound() { return SoundEvents.ENTITY_BAT_DEATH; }

    @Override
    public void writeEntityToNBT(NBTTagCompound compound) {
        super.writeEntityToNBT(compound);
        compound.setInteger("FairyType", this.getFairyType());
        compound.setBoolean("IsBaby", this.isBaby());
    }

    @Override
    public void readEntityFromNBT(NBTTagCompound compound) {
        super.readEntityFromNBT(compound);
        if (compound.hasKey("FairyType")) this.setFairyType(compound.getInteger("FairyType"));
        if (compound.hasKey("IsBaby")) this.setBaby(compound.getBoolean("IsBaby"));
    }
}
