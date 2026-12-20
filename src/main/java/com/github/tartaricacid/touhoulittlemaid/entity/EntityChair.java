package com.github.tartaricacid.touhoulittlemaid.entity;

import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.network.datasync.DataSerializers;
import net.minecraft.network.datasync.EntityDataManager;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EnumHand;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

import java.util.List;
import java.util.UUID;

/** Placeable single-passenger chair whose synchronized variant controls its geometry and seat height. */
public class EntityChair extends Entity {

    private static final DataParameter<String> MODEL_ID =
            EntityDataManager.createKey(EntityChair.class, DataSerializers.STRING);

    /** 主人 UUID 以字符串同步 —— 与 {@link EntityBroom} 保持同一种写法，理由见那个类。 */
    private static final DataParameter<String> OWNER =
            EntityDataManager.createKey(EntityChair.class, DataSerializers.STRING);

    /** 上游 {@code sized(0.875, 0.5)}。 */
    public static final float WIDTH = 0.875F;
    public static final float HEIGHT = 0.5F;

    /** 女仆入座扫描间隔（tick）。0.5 秒内坐下，玩家察觉不到延迟。 */
    private static final int BOARD_INTERVAL = 10;

    /** 扫描半径：上游 {@code expandTowards(0, 0.5, 0)}，水平方向给 1 格容错。 */
    private static final double BOARD_RANGE = 1.0D;

    private boolean recovering;

    public EntityChair(World worldIn) {
        super(worldIn);
        this.setSize(WIDTH, HEIGHT);
        this.preventEntitySpawning = false;
    }

    public EntityChair(World worldIn, double x, double y, double z, float yaw) {
        this(worldIn);
        this.setPosition(x, y, z);
        this.rotationYaw = yaw;
        this.prevRotationYaw = yaw;
    }

    @Override
    protected void entityInit() {
        this.dataManager.register(OWNER, "");
        this.dataManager.register(MODEL_ID, ChairVariant.CUSHION.id);
    }

    // ------------------------------------------------------------------
    // 主人
    // ------------------------------------------------------------------

    public ChairVariant getVariant() {
        return ChairVariant.fromId(this.dataManager.get(MODEL_ID));
    }

    public void setVariant(ChairVariant variant) {
        this.dataManager.set(MODEL_ID, variant.id);
        setNoGravity(variant.noGravity);
        if (!variant.tameableCanRide && !world.isRemote) {
            for (Entity passenger : getPassengers()) {
                if (passenger instanceof EntityMaid) passenger.dismountRidingEntity();
            }
        }
    }

    public boolean canCustomize(EntityPlayer player) {
        return !isDead && !player.isSpectator() && player.capabilities.allowEdit
                && player.getDistanceSq(this) <= 36 && world.isBlockModifiable(player, getPosition());
    }

    public ItemStack asItem() {
        ItemStack stack = new ItemStack(MaidItems.CHAIR);
        getVariant().apply(stack);
        return stack;
    }

    @Override
    public ItemStack getPickedResult(net.minecraft.util.math.RayTraceResult target) {
        return asItem();
    }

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

    // ------------------------------------------------------------------
    // 每 tick：让附近空闲的女仆自己坐上来
    // ------------------------------------------------------------------

    @Override
    public void onUpdate() {
        super.onUpdate();

        if (this.world.isRemote) {
            return;
        }
        if (!hasNoGravity()) {
            motionY -= 0.08D;
            move(net.minecraft.entity.MoverType.SELF, 0, motionY, 0);
            motionY = onGround ? 0.0D : motionY * 0.98D;
        }
        if (this.ticksExisted % BOARD_INTERVAL == 0 && getVariant().tameableCanRide) {
            this.boardNearbyMaid();
        }
    }

    /**
     * 让 1 格内符合条件的第一只女仆坐下（对齐上游 {@code pushEntities}）。
     *
     * 只让同主、空闲的女仆自动入座。
     */
    private void boardNearbyMaid() {
        if (!this.getPassengers().isEmpty()) {
            return;
        }
        AxisAlignedBB box = this.getEntityBoundingBox().grow(BOARD_RANGE, 0.5D, BOARD_RANGE);
        List<EntityMaid> maids = this.world.getEntitiesWithinAABB(EntityMaid.class, box);
        for (EntityMaid maid : maids) {
            if (this.canMaidSit(maid)) {
                maid.startRiding(this, true);
                return;
            }
        }
    }

    private boolean canMaidSit(EntityMaid maid) {
        if (maid.isDead || maid.isRiding() || maid.isSitting() || maid.isInBed()) {
            return false;
        }
        // 别把正在干活的女仆从岗位上拽下来：上游有寻座 AI 负责时机，本地没有。
        if (maid.isWorking() || maid.getAttackTarget() != null) {
            return false;
        }
        UUID ownerId = this.getOwnerId();
        // 椅子没有主人（指令生成）时退化为「任意女仆都可坐」，与上游一致。
        return ownerId == null || ownerId.equals(maid.getOwnerId());
    }

    // ------------------------------------------------------------------
    // 乘客
    // ------------------------------------------------------------------

    @Override
    protected boolean canFitPassenger(Entity passenger) {
        return this.getPassengers().isEmpty();
    }

    /** 座位高度：1.12.2 的默认 {@code updatePassenger} 会读这个值定位乘客。 */
    @Override
    public double getMountedYOffset() {
        return getVariant().seatHeight + 0.125D;
    }

    @Override
    public void updatePassenger(Entity passenger) {
        super.updatePassenger(passenger);
        if (!this.isPassenger(passenger)) {
            return;
        }
        // 坐着的女仆跟着椅子朝向，否则她的 AI 会让脑袋四处转，看起来像没坐稳。
        if (passenger instanceof EntityMaid) {
            EntityMaid maid = (EntityMaid) passenger;
            maid.rotationYaw = this.rotationYaw;
            maid.rotationYawHead = this.rotationYaw;
            maid.renderYawOffset = this.rotationYaw;
        }
    }

    @Override
    public boolean processInitialInteract(EntityPlayer player, EnumHand hand) {
        if (player.isSneaking()) {
            if (hand == EnumHand.MAIN_HAND && world.isRemote && canCustomize(player)) {
                com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.PROXY.openChairGui(this);
            }
            return true;
        }
        if (world.isRemote || player.isRiding()) return true;
        if (!this.getPassengers().isEmpty()) {
            player.sendStatusMessage(
                    new TextComponentTranslation("message.touhou_little_maid.chair.occupied"), true);
            return true;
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

    // ------------------------------------------------------------------
    // 破坏与掉落
    // ------------------------------------------------------------------

    /** Only a targeted player attack can recover the chair. Sweeping and other damage bypass this hook. */
    @Override
    public boolean hitByEntity(Entity attacker) {
        if (!(attacker instanceof EntityPlayer)) return false;
        EntityPlayer player = (EntityPlayer) attacker;
        if (!world.isRemote && !isDead && !recovering && player.isSneaking()
                && !player.isSpectator() && player.capabilities.allowEdit
                && world.isBlockModifiable(player, getPosition())
                && !isEntityInvulnerable(DamageSource.causePlayerDamage(player))) {
            recover();
        }
        return true;
    }

    private void recover() {
        recovering = true;
        try {
            removePassengers();
            // Forge lets another mod cancel dismounting. Leave the chair in place in that case.
            if (!getPassengers().isEmpty()) return;
            if (world.getGameRules().getBoolean("doEntityDrops")) {
                EntityItem drop = new EntityItem(world, posX, posY, posZ, asItem());
                drop.setDefaultPickupDelay();
                if (!world.spawnEntity(drop)) return;
            }
            setDead();
            world.playSound(null, posX, posY, posZ, SoundEvents.BLOCK_CLOTH_BREAK, SoundCategory.BLOCKS, 1.0F, 1.0F);
        } finally {
            recovering = false;
        }
    }

    @Override
    protected void readEntityFromNBT(NBTTagCompound compound) {
        setVariant(ChairVariant.fromId(compound.getString(ChairVariant.MODEL_TAG)));
        this.dataManager.set(OWNER, compound.hasKey("Owner", 8) ? compound.getString("Owner") : "");
    }

    @Override
    protected void writeEntityToNBT(NBTTagCompound compound) {
        compound.setString(ChairVariant.MODEL_TAG, getVariant().id);
        UUID id = this.getOwnerId();
        if (id != null) {
            compound.setString("Owner", id.toString());
        }
    }
}
