package com.github.tartaricacid.touhoulittlemaid.entity;

import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.MobEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.network.datasync.DataSerializers;
import net.minecraft.network.datasync.EntityDataManager;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

import java.util.List;
import java.util.UUID;

/**
 * <b>魔理沙的扫帚</b> —— 对齐 26.1 {@code entity/item/EntityBroom}。
 *
 * <p>此前本物品只是「30 秒速度 II + 跳跃提升 II」的降级等价（见
 * {@code ItemPlaceable}），可是物品说明、指南书页和 lang 里的
 * {@code message.touhou_little_maid.broom.unable_fly} 都写着
 * 「需要女仆也坐在上面才能飞」——文案与实现长期不一致。本类补上真正的载具实体：
 *
 * <ul>
 *   <li><b>双人座</b>：玩家在前、女仆在后；只有两者都在上面才受控飞行，
 *       与上游 {@code travel()} 的 {@code player && maid} 双人前置一致。</li>
 *   <li><b>女仆自动登乘</b>：玩家坐上后，同主人、未骑乘、未坐下的女仆会被
 *       自动拉上来（上游 {@code pushEntities()} 的语义）。</li>
 *   <li><b>操控</b>：WASD 平移、鼠标俯仰控制升降（与指南书描述一致）。
 *       1.12.2 没有自定义按键，<b>潜行即下车</b>由原版
 *       {@code EntityPlayer#updateRidden} 完成，不额外造轮子。</li>
 *   <li><b>无人时缓降</b>：没有玩家操控就缓慢落地，不会永远悬空。</li>
 * </ul>
 *
 * <p><b>1.12.2 的同步方式</b>：与船一致——客户端模拟、{@code CPacketVehicleMove}
 * 回传服务端（{@code Entity#canPassengerSteer()} 默认在客户端对真实玩家返回 true）。
 * 服务端只负责女仆登乘/下车与掉落，不重复算一份物理，避免两端互相拉扯。
 */
public class EntityBroom extends Entity {

    /**
     * 主人 UUID 以字符串同步。
     *
     * <p>1.12.2 的 {@code OPTIONAL_UNIQUE_ID} 用的是 Guava {@code Optional}，
     * 与项目其它地方统一用 java.util 的写法混用容易踩类型推断的坑；
     * 这里用最朴素的 STRING（空串 = 无主），序列化/同步都直观。
     */
    private static final DataParameter<String> OWNER =
            EntityDataManager.createKey(EntityBroom.class, DataSerializers.STRING);

    /** 上游 {@code sized(1.375, 0.5625)}。 */
    public static final float WIDTH = 1.375F;
    public static final float HEIGHT = 0.5625F;

    /** 上游 {@code canAddPassenger}: {@code getPassengers().size() < 2}。 */
    public static final int MAX_PASSENGERS = 2;

    /** 座位高度：模型手柄上表面约 0.5 格，坐姿略低一点更贴合。 */
    private static final double SEAT_Y = 0.45D;

    /** 前后座位偏移（沿实体朝向）。 */
    private static final double FRONT_SEAT = 0.16D;
    private static final double BACK_SEAT = -0.38D;

    private static final double GRAVITY = 0.04D;
    private static final double TERMINAL_FALL = -0.45D;

    /** 没有女仆时的提示节流（tick）。 */
    private static final int WARN_INTERVAL = 60;
    private static final int BOARD_INTERVAL = 10;

    public EntityBroom(World worldIn) {
        super(worldIn);
        this.setSize(WIDTH, HEIGHT);
        // 扫帚不受重力：升降完全由乘员输入决定；没人时由 fall() 手动缓降
        this.setNoGravity(true);
        this.preventEntitySpawning = false;
    }

    public EntityBroom(World worldIn, double x, double y, double z) {
        this(worldIn);
        this.setPosition(x, y, z);
    }

    @Override
    protected void entityInit() {
        this.dataManager.register(OWNER, "");
    }

    // ------------------------------------------------------------------
    // 主人（放置扫帚的玩家）
    // ------------------------------------------------------------------

    public UUID getOwnerId() {
        String raw = this.dataManager.get(OWNER);
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public void setOwner(EntityPlayer player) {
        this.dataManager.set(OWNER, player == null ? "" : player.getUniqueID().toString());
    }

    /** 服务端解析主人实体；主人离线/跨维度时返回 null。 */
    public EntityPlayer getOwner() {
        UUID id = this.getOwnerId();
        return id == null ? null : this.world.getPlayerEntityByUUID(id);
    }

    // ------------------------------------------------------------------
    // 每 tick
    // ------------------------------------------------------------------

    @Override
    public void onUpdate() {
        super.onUpdate();

        Entity controller = this.getControllingPassenger();

        if (this.world.isRemote) {
            // 客户端负责飞行模拟（与船一致），服务端通过 CPacketVehicleMove 收位置
            if (controller instanceof EntityPlayer) {
                this.fallDistance = 0.0F;
                if (this.hasMaidPassenger()) {
                    this.fly((EntityPlayer) controller);
                } else {
                    this.fall(); // 上游：没有女仆就飞不起来
                }
            }
            return;
        }

        if (controller instanceof EntityPlayer) {
            this.fallDistance = 0.0F;
            if (!this.hasMaidPassenger()) {
                EntityPlayer player = (EntityPlayer) controller;
                if (this.ticksExisted % BOARD_INTERVAL == 0) {
                    this.boardNearbyMaid(player);
                }
                // 每 3 秒提醒一次「需要女仆」，别每 tick 刷屏
                if (this.ticksExisted % WARN_INTERVAL == 0 && !this.hasMaidPassenger()) {
                    player.sendStatusMessage(
                            new TextComponentTranslation("message.touhou_little_maid.broom.unable_fly"), true);
                }
            }
            return;
        }

        // 玩家不在：女仆不能单独留在扫帚上（上游只有玩家操控时才飞）
        if (this.isBeingRidden()) {
            this.ejectMaid();
            return;
        }
        this.fall();
    }

    /** 双人都在：按玩家输入飞行。只在客户端调用。 */
    private void fly(EntityPlayer player) {
        float yaw = player.rotationYaw;
        this.rotationYaw = yaw;
        this.rotationPitch = player.rotationPitch;

        // 升降只由鼠标俯仰决定（与指南书 `patchouli...broom` 一致）。
        // 刻意不读跳跃键：1.12.2 的 isJumping 是 protected，唯一能读的
        // EntityPlayerSP 是客户端类，写进通用实体会让专用服务器在链接期
        // 解析不到该类。速度药水按上游每级 +25%，但不改变「必须有女仆」的前置。
        int speedLevel = player.isPotionActive(MobEffects.SPEED)
                ? player.getActivePotionEffect(MobEffects.SPEED).getAmplifier() + 1 : 0;
        double[] target = BroomFlight.targetMotion(
                yaw, this.rotationPitch, player.moveForward, player.moveStrafing, speedLevel);
        double targetX = target[0];
        double targetY = target[1];
        double targetZ = target[2];

        // 插值而不是直接赋值：急停/转向不会像瞬移
        this.motionX += (targetX - this.motionX) * 0.35D;
        this.motionZ += (targetZ - this.motionZ) * 0.35D;
        this.motionY += (targetY - this.motionY) * 0.30D;

        this.move(net.minecraft.entity.MoverType.SELF, this.motionX, this.motionY, this.motionZ);

        // 撞墙后清零，避免贴墙持续蓄力
        if (this.collidedHorizontally) {
            this.motionX *= 0.2D;
            this.motionZ *= 0.2D;
        }
        if (this.collidedVertically) {
            this.motionY = 0.0D;
        }
        this.fallDistance = 0.0F;
    }

    /** 无人操控/没有女仆时缓降。 */
    private void fall() {
        this.motionY -= GRAVITY;
        if (this.motionY < TERMINAL_FALL) {
            this.motionY = TERMINAL_FALL;
        }
        this.motionX *= 0.90D;
        this.motionZ *= 0.90D;
        this.move(net.minecraft.entity.MoverType.SELF, this.motionX, this.motionY, this.motionZ);
        if (this.onGround) {
            this.motionY = 0.0D;
            this.motionX *= 0.5D;
            this.motionZ *= 0.5D;
        }
    }

    // ------------------------------------------------------------------
    // 乘客
    // ------------------------------------------------------------------

    /** 只有玩家能操控（上游 {@code getControllingPassenger}）。 */
    @Override
    public Entity getControllingPassenger() {
        List<Entity> passengers = this.getPassengers();
        if (passengers.isEmpty()) {
            return null;
        }
        Entity first = passengers.get(0);
        return first instanceof EntityPlayer ? first : null;
    }

    /** 1.12.2 的乘客上限钩子是 {@code canFitPassenger}（没有 1.16+ 的 canAddPassenger）。 */
    @Override
    protected boolean canFitPassenger(Entity passenger) {
        return this.getPassengers().size() < MAX_PASSENGERS;
    }

    /**
     * 双人座定位：玩家在前、女仆在后，都坐在手柄上。
     *
     * <p>1.12.2 由乘客的 {@code updateRidden()} 回调到这里（见
     * {@code Entity#updateRidden}），所以不用自己遍历乘客。
     */
    @Override
    public void updatePassenger(Entity passenger) {
        if (!this.isPassenger(passenger)) {
            return;
        }
        List<Entity> passengers = this.getPassengers();
        int index = passengers.indexOf(passenger);
        double offset = index <= 0 ? FRONT_SEAT : BACK_SEAT;
        float rad = this.rotationYaw * 0.017453292F;

        double x = this.posX - MathHelper.sin(rad) * offset;
        double z = this.posZ + MathHelper.cos(rad) * offset;
        passenger.setPosition(x, this.posY + SEAT_Y + passenger.getYOffset(), z);

        // 女仆的 updateRidden 只处理「骑玩家」的朝向；骑扫帚时在这里统一，
        // 否则飞行中她仍会按自己的 AI 朝向左右张望。
        if (passenger instanceof EntityMaid) {
            EntityMaid maid = (EntityMaid) passenger;
            maid.rotationYaw = this.rotationYaw;
            maid.rotationYawHead = this.rotationYaw;
            maid.renderYawOffset = this.rotationYaw;
        }
    }

    @Override
    public boolean processInitialInteract(EntityPlayer player, EnumHand hand) {
        if (this.world.isRemote) {
            return true;
        }
        // 已经有人操控时不再往上叠人，避免把主人挤下车
        if (this.getControllingPassenger() != null || this.getPassengers().size() >= MAX_PASSENGERS) {
            return true;
        }
        if (player.isSneaking()) {
            return false;
        }
        player.startRiding(this);
        return true;
    }

    @Override
    public boolean canBeCollidedWith() {
        return !this.isDead;
    }

    @Override
    public boolean canBePushed() {
        return false;
    }

    public boolean hasMaidPassenger() {
        for (Entity passenger : this.getPassengers()) {
            if (passenger instanceof EntityMaid && !passenger.isDead) {
                return true;
            }
        }
        return false;
    }

    /** 玩家坐上后，把附近符合条件的第一只女仆拉上来（对齐上游 pushEntities）。 */
    private void boardNearbyMaid(EntityPlayer player) {
        if (this.getPassengers().size() >= MAX_PASSENGERS) {
            return;
        }
        AxisAlignedBB box = this.getEntityBoundingBox().grow(1.0D, 1.0D, 1.0D);
        List<EntityMaid> maids = this.world.getEntitiesWithinAABB(EntityMaid.class, box);
        for (EntityMaid maid : maids) {
            if (this.canMaidRide(maid, player)) {
                maid.startRiding(this, true);
                return;
            }
        }
    }

    private boolean canMaidRide(EntityMaid maid, EntityPlayer player) {
        if (maid.isDead || maid.isRiding() || maid.isSitting() || maid.isInBed()) {
            return false;
        }
        UUID ownerId = this.getOwnerId();
        UUID required = ownerId != null ? ownerId : player.getUniqueID();
        return maid.isTamed() && required.equals(maid.getOwnerId());
    }

    private void ejectMaid() {
        for (Entity passenger : this.getPassengers()) {
            if (passenger instanceof EntityMaid) {
                passenger.dismountRidingEntity();
                return;
            }
        }
    }

    // ------------------------------------------------------------------
    // 破坏与掉落
    // ------------------------------------------------------------------

    @Override
    public boolean attackEntityFrom(DamageSource source, float amount) {
        if (this.world.isRemote || this.isDead) {
            return false;
        }
        this.setDead();
        if (this.world.getGameRules().getBoolean("doEntityDrops")) {
            this.entityDropItem(new ItemStack(MaidItems.BROOM), 0.0F);
        }
        return true;
    }

    @Override
    protected void readEntityFromNBT(NBTTagCompound compound) {
        this.dataManager.set(OWNER, compound.hasKey("Owner", 8) ? compound.getString("Owner") : "");
    }

    @Override
    protected void writeEntityToNBT(NBTTagCompound compound) {
        UUID id = this.getOwnerId();
        if (id != null) {
            compound.setString("Owner", id.toString());
        }
    }
}
