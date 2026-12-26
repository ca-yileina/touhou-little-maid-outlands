package com.github.tartaricacid.touhoulittlemaid.compat;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.bridge.FarmersFutureDelight;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemArrow;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.registry.ForgeRegistries;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Constructor;
import java.util.Map;

/**
 * 在 Forge 填充物品注册表后绑定 FFD 的 Mob 武器 API（build214）。
 *
 * <p>完全反射实现：本模块<b>不 import 任何 FFD 类</b>，因此当前工程（build.gradle 无
 * 外部 Mod 依赖）可零成本编译。FFD 缺席或 API 不兼容时，{@code isXxxAvailable()}
 * 返回 false，任务保持「切了但不干活」的诚实空实现。
 *
 * <p>关键取舍：只查找 server/common 都存在的描述符，把 FFD 的 client-only tooltip
 * 方法挡在专用服务器之外（见 {@link #isCrossbowAvailable()}）。弩的蓄力/装填/发射
 * 走 {@code MethodHandle}，三叉戟走反射构造其 {@code EntityArrow} 子类。
 *
 * <p>Java 25 打磨：局部 {@code var}、{@code instanceof} 模式匹配、switch 表达式，
 * 语义与 backport.5 逐条对齐。
 */
public final class FfdRangedWeapons {
    private static Item crossbow;
    private static Item trident;
    private static MethodHandle isCharged;
    private static MethodHandle chargeDuration;
    private static MethodHandle loadProjectile;
    private static MethodHandle fireLoaded;
    private static Constructor<? extends EntityArrow> thrownTrident;
    private static boolean crossbowChecked;
    private static boolean tridentChecked;

    private FfdRangedWeapons() {}

    public static boolean isCrossbowAvailable() {
        if (!crossbowChecked) {
            crossbowChecked = true;
            Item item = FarmersFutureDelight.item("crossbow");
            if (item != null) {
                try {
                    var type = item.getClass();
                    // ItemCrossbow 另有 client-only tooltip 方法；只查这些描述符
                    // 即可让专用服务器不加载客户端 API。
                    MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                    isCharged = lookup.findStatic(type, "isCharged",
                            MethodType.methodType(boolean.class, ItemStack.class));
                    chargeDuration = lookup.findStatic(type, "getChargeDuration",
                            MethodType.methodType(int.class, ItemStack.class));
                    loadProjectile = lookup.findStatic(type, "loadProjectileForMob",
                            MethodType.methodType(void.class, ItemStack.class, ItemStack.class));
                    fireLoaded = lookup.findVirtual(type, "fireLoadedProjectiles",
                                    MethodType.methodType(void.class, World.class, EntityLivingBase.class,
                                            ItemStack.class, float.class))
                            .bindTo(item);
                    crossbow = item;
                } catch (ReflectiveOperationException | LinkageError e) {
                    disableCrossbow(e);
                }
            }
        }
        return crossbow != null;
    }

    public static boolean isTridentAvailable() {
        if (!tridentChecked) {
            tridentChecked = true;
            Item item = FarmersFutureDelight.item("trident");
            if (item != null) {
                try {
                    var type = Class.forName("xy177.farmersfuturedelight.common.entity.EntityTrident");
                    thrownTrident = type.asSubclass(EntityArrow.class)
                            .getConstructor(World.class, EntityLivingBase.class, ItemStack.class);
                    trident = item;
                } catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
                    disableTrident(e);
                }
            }
        }
        return trident != null;
    }

    public static boolean isCrossbow(ItemStack stack) {
        return crossbow != null && !stack.isEmpty() && stack.getItem() == crossbow;
    }

    public static boolean isTrident(ItemStack stack) {
        return trident != null && !stack.isEmpty() && stack.getItem() == trident;
    }

    /** 调度前置：远程任务是否有可用弹药/蓄能，避免进入攻击循环空转。 */
    public static boolean canAttack(EntityMaid maid) {
        var task = maid.getTaskId();
        if (!"trident_attack".equals(task) && !"crossbow_attack".equals(task)) return true;
        boolean needsTrident = "trident_attack".equals(task);
        var weapon = maid.getHeldItemMainhand();
        if (!(needsTrident ? isTrident(weapon) : isCrossbow(weapon))) {
            Item needed = needsTrident ? trident : crossbow;
            if (needed == null) return false;
            int slot = maid.getMaidInventory().findSlot(needed);
            if (slot < 0) return false;
            weapon = maid.getMaidInventory().getStackInSlot(slot);
        }
        return needsTrident || charged(weapon) || !ammunition(maid).isEmpty();
    }

    private static boolean isAmmo(ItemStack stack) {
        return !stack.isEmpty()
                && (stack.getItem() instanceof ItemArrow || stack.getItem() == Items.FIREWORKS);
    }

    private static ItemStack ammunition(EntityMaid maid) {
        var offhand = maid.getHeldItemOffhand();
        if (isAmmo(offhand)) return offhand;
        var inv = maid.getMaidInventory();
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            var stack = inv.getStackInSlot(i);
            if (isAmmo(stack)) return stack;
        }
        return ItemStack.EMPTY;
    }

    private static boolean charged(ItemStack weapon) {
        try {
            return (boolean) isCharged.invokeExact(weapon);
        } catch (Throwable e) {
            handleCallFailure(e);
            return false;
        }
    }

    /** r40：只读查询主手 FFD 弩是否已装填（已装填弹不受背包后续断粮影响）。 */
    public static boolean isCrossbowLoaded(ItemStack weapon) {
        return isCrossbow(weapon) && charged(weapon);
    }

    /** r40：主手 FFD 弩当前是否还能推进真实装填/击发（已装填或有弹）。 */
    public static boolean canUseCrossbowNow(EntityMaid maid) {
        var weapon = maid.getHeldItemMainhand();
        return isCrossbow(weapon) && (charged(weapon) || !ammunition(maid).isEmpty());
    }

    /**
     * 目标可见时调用；返回给执行器的冷却步进（装填步进 1、装完即射 0、击发后间隔见 WeaponCadence）。
     * r40：删除上游「装完干等 20~39 tick」与「已装填但手 active 就空放一次等 20~39 tick」。
     * 装填途中返回短步进由执行器推进，且不在加载阶段挥臂（挥臂只在真正 fireLoaded 时触发）。
     */
    public static int useCrossbow(EntityMaid maid, EntityLivingBase target) {
        var weapon = maid.getHeldItemMainhand();
        if (!isCrossbow(weapon)) return com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.crossbowLoadingStep();
        try {
            boolean using = maid.isHandActive() && maid.getActiveHand() == EnumHand.MAIN_HAND
                    && maid.getActiveItemStack() == weapon;
            if ((boolean) isCharged.invokeExact(weapon)) {
                if (using) maid.resetActiveHand();
                double dx = target.posX - maid.posX;
                double dz = target.posZ - maid.posZ;
                double distance = Math.sqrt(dx * dx + dz * dz);
                double dy = target.posY + target.height * 0.5D - (maid.posY + maid.getEyeHeight());
                maid.rotationYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
                maid.rotationPitch = (float) -Math.toDegrees(Math.atan2(dy + distance * 0.08D, distance));
                fireLoaded.invokeExact(maid.world, (EntityLivingBase) maid, weapon, 1.6F);
                maid.swingArm(EnumHand.MAIN_HAND);
                return com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.crossbowShotInterval(0);
            }
            var ammo = ammunition(maid);
            if (ammo.isEmpty()) {
                cancelCharge(maid);
                return com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.crossbowLoadingStep();
            }
            if (!using) {
                if (!maid.isHandActive()) maid.setActiveHand(EnumHand.MAIN_HAND);
                return com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.crossbowLoadingStep();
            }
            int elapsed = weapon.getMaxItemUseDuration() - maid.getItemInUseCount();
            if (elapsed < (int) chargeDuration.invokeExact(weapon)) {
                return com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.crossbowLoadingStep();
            }
            // FFD 只查非玩家 mob 的双手；背包弹药用它自己的 mob API 装填。
            loadProjectile.invokeExact(weapon, ammo);
            ammo.shrink(1);
            maid.getMaidInventory().markDirty();
            maid.resetActiveHand();
            play(maid, "item.crossbow.loading_end");
            return com.github.tartaricacid.touhoulittlemaid.ai.WeaponCadence.crossbowLoadedReadyDelay();
        } catch (Throwable e) {
            cancelCharge(maid);
            handleCallFailure(e);
            return 1;
        }
    }

    public static void cancelCharge(EntityMaid maid) {
        if (maid.isHandActive()
                && (isCrossbow(maid.getActiveItemStack()) || isTrident(maid.getActiveItemStack()))) {
            maid.resetActiveHand();
        }
    }

    public static int useTrident(EntityMaid maid, EntityLivingBase target) {
        var held = maid.getHeldItemMainhand();
        if (!isTrident(held)) return 1;
        if (!maid.isHandActive()) {
            maid.setActiveHand(EnumHand.MAIN_HAND);
            return 1;
        }
        // build218：补回大佬版的「身份判断」守卫——active item 必须是手里这把三叉戟，
        // 否则主手拿着三叉戟、却在用别的东西（或 useCount 恰好满足阈值）时会无蓄力误投。
        if (maid.getActiveItemStack() != held) return 1;
        if (held.getMaxItemUseDuration() - maid.getItemInUseCount() < 30) return 1;
        maid.resetActiveHand();
        var copy = held.copy();
        Map<Enchantment, Integer> enchantments = EnchantmentHelper.getEnchantments(copy);
        // 26.1 语义：忠诚只从投掷物副本移除。
        if (enchantments.keySet().removeIf(enchantment -> enchantment != null
                && enchantment.getRegistryName() != null
                && "loyalty".equals(enchantment.getRegistryName().getPath()))) {
            EnchantmentHelper.setEnchantments(enchantments, copy);
        }
        try {
            EntityArrow projectile = thrownTrident.newInstance(maid.world, maid, copy);
            double dx = target.posX - maid.posX;
            double dz = target.posZ - maid.posZ;
            float distance = maid.getDistance(target);
            float speed = MathHelper.clamp(distance / 10F, 1.6F, 3.2F);
            float spread = 1F - MathHelper.clamp(distance / 100F, 0F, 0.9F);
            // FFD 每 tick 重置 noGravity，按其原生飞行弧线补偿。
            double travelTicks = Math.sqrt(dx * dx + dz * dz) / speed;
            double dy = target.posY + target.getEyeHeight() - projectile.posY
                    + 0.025D * travelTicks * Math.max(0D, travelTicks - 1D);
            projectile.shoot(dx, dy, dz, speed, spread);
            projectile.pickupStatus = EntityArrow.PickupStatus.CREATIVE_ONLY;
            if (!maid.world.spawnEntity(projectile)) return 20;
            maid.damageMainHand(1);
            maid.swingArm(EnumHand.MAIN_HAND);
            play(maid, "item.trident.throw");
            return 20;
        } catch (ReflectiveOperationException | LinkageError e) {
            disableTrident(e);
            return 20;
        }
    }

    private static void play(EntityMaid maid, String path) {
        SoundEvent sound = ForgeRegistries.SOUND_EVENTS.getValue(
                new ResourceLocation("farmers_future_delight", path));
        if (sound != null) maid.playSound(sound, 1F, 1F);
    }

    private static void handleCallFailure(Throwable cause) {
        if (cause instanceof Error err && !(cause instanceof LinkageError)) throw err;
        disableCrossbow(cause);
    }

    private static void disableCrossbow(Throwable cause) {
        crossbow = null;
        TouhouLittleMaid.LOGGER.warn("Incompatible Farmer's Future Delight crossbow API", cause);
    }

    private static void disableTrident(Throwable cause) {
        trident = null;
        TouhouLittleMaid.LOGGER.warn("Incompatible Farmer's Future Delight trident API", cause);
    }
}
