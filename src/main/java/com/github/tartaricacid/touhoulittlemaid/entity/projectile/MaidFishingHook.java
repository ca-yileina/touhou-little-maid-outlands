package com.github.tartaricacid.touhoulittlemaid.entity.projectile;

import com.github.tartaricacid.touhoulittlemaid.compat.FfdFishing;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.block.material.Material;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.Entity;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.network.datasync.DataSerializers;
import net.minecraft.network.datasync.EntityDataManager;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

/** A maid's short-lived fishing float. Server tracking also supplies the client its rod owner. */
public final class MaidFishingHook extends Entity {
    private static final DataParameter<Integer> OWNER = EntityDataManager.createKey(MaidFishingHook.class, DataSerializers.VARINT);
    private static final int CAST_TICKS = 8;
    private BlockPos water;
    private Vec3d start;
    private ItemStack rod;
    private int wait, approach, bite;
    private boolean stayedOpen = true;
    private long lastWorkTick;
    private final int reelAfter = 2 + rand.nextInt(9);

    public MaidFishingHook(World world) {
        super(world);
        setSize(0.25F, 0.25F);
        noClip = true;
    }

    public MaidFishingHook(EntityMaid maid, BlockPos water, ItemStack rod) {
        this(maid.world);
        this.rod = rod;
        this.water = water;
        dataManager.set(OWNER, maid.getEntityId());
        start = maid.getPositionVector().add(0, maid.getEyeHeight() * 0.8, 0);
        setPosition(start.x, start.y, start.z);
        wait = Math.max(1, 100 + rand.nextInt(501) - 100 * EnchantmentHelper.getFishingSpeedBonus(rod));
        approach = 20 + rand.nextInt(61);
        keepCasting();
    }

    @Override protected void entityInit() { dataManager.register(OWNER, -1); }
    @Override protected void readEntityFromNBT(NBTTagCompound unused) { setDead(); }
    @Override protected void writeEntityToNBT(NBTTagCompound unused) { }
    @Override public boolean writeToNBTOptional(NBTTagCompound unused) { return false; }

    public EntityMaid getMaidOwner() {
        Entity entity = world.getEntityByID(dataManager.get(OWNER));
        return entity instanceof EntityMaid ? (EntityMaid) entity : null;
    }

    public boolean isSameCast(ItemStack held) { return !isDead && held == rod; }
    /** Keep the real float for custom events; FFD's native loot predicate needs its player's hook type. */
    public Entity getFishingLootEntity() {
        if (FfdFishing.isAvailable() && world instanceof WorldServer && water != null) {
            return FfdFishing.makeLootHook((WorldServer) world, water, stayedOpen);
        }
        return this;
    }

    public boolean shouldReel() { return bite >= reelAfter; }
    public void keepCasting() { lastWorkTick = world.getTotalWorldTime(); }

    @Override
    public void onUpdate() {
        super.onUpdate();
        if (!(world instanceof WorldServer)) return;
        EntityMaid maid = getMaidOwner();
        if (maid == null || !maid.isEntityAlive() || !isSameCast(maid.getHeldItemMainhand())
                || !"fishing".equals(maid.getTaskId()) || world.getTotalWorldTime() - lastWorkTick > 1
                || water == null || !world.isBlockLoaded(water) || maid.getDistanceSq(this) > 1024
                || world.getBlockState(water).getMaterial() != Material.WATER || !world.isAirBlock(water.up())) {
            setDead();
            return;
        }
        double x = water.getX() + 0.5, y = water.getY() + 0.88, z = water.getZ() + 0.5;
        if (ticksExisted <= CAST_TICKS) {
            double t = (double) ticksExisted / CAST_TICKS;
            setPosition(start.x + (x - start.x) * t, start.y + (y - start.y) * t + 2 * t * (1 - t),
                    start.z + (z - start.z) * t);
            return;
        }

        // FFD resets the check while waiting, then remembers any obstruction during approach or bite.
        if (wait <= 0 && stayedOpen && FfdFishing.isAvailable()) stayedOpen = FfdFishing.isOpen(world, water);
        int speed = 1;
        if (rand.nextFloat() < 0.25F && world.isRainingAt(water.up())) speed++;
        if (rand.nextFloat() < 0.5F && !world.canSeeSky(water.up())) speed--;
        if (wait > 0) {
            wait -= speed;
        } else if (approach > 0) {
            approach -= speed;
            if (ticksExisted % 4 == 0) particles(EnumParticleTypes.WATER_WAKE, 2);
            if (approach <= 0) {
                playSound(SoundEvents.ENTITY_BOBBER_SPLASH, 0.25F, 1.0F);
                particles(EnumParticleTypes.WATER_BUBBLE, 6);
            }
        } else {
            bite++;
        }
        setPosition(x, y + (bite > 0 ? -0.2 : 0.025 * Math.sin(ticksExisted * 0.3)), z);
    }

    private void particles(EnumParticleTypes type, int count) {
        ((WorldServer) world).spawnParticle(type, posX, posY + 0.05, posZ, count, 0.12, 0.02, 0.12, 0.01);
    }
}
