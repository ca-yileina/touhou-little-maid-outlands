package com.github.tartaricacid.touhoulittlemaid.entity.task;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.entity.projectile.EntityTippedArrow;
import net.minecraft.init.Enchantments;
import net.minecraft.item.ItemArrow;
import net.minecraft.item.ItemBow;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.registry.ForgeRegistries;

/**
 * <b>真实弓箭弹道</b>（build213）—— 对齐 26.1 {@code TaskBowAttack} / backport.5
 * {@code MaidBowAttack} 的弹药与附魔语义，移植为纯静态 helper，避免引入与动画/睡姿
 * 系统耦合的蓄力状态机。
 *
 * <p>提供的精华：
 * <ul>
 *   <li>{@link #ammunition}：弹药来自副手或背包里的真实 {@link ItemArrow}；</li>
 *   <li>{@link #createArrow}：用真实箭矢类型生成弹丸，并交给弓的 {@code customizeArrow}
 *       处理（如 tipped arrow 的药水效果）；</li>
 *   <li>{@link #applyEnchantments}：力量加伤、击退、火焰、无限（不消耗弹药）；</li>
 *   <li>{@link #quickCharge}：FFD / futuremc 的 quick_charge 附魔缩短射击冷却。</li>
 * </ul>
 *
 * <p>本类<b>不改变</b> {@code AttackTaskExecutor} 的走位、索敌、无重力直线弹道与冷却骨架：
 * 有弹药时用真实箭矢并消耗，无弹药时回退 {@link EntityTippedArrow}（兼容既有「魔法箭」体验），
 * 属于渐进增强而非推翻重来。
 */
final class MaidBowAttack {

    private MaidBowAttack() { }

    /** 缓存 quick_charge 附魔实例（注册表填充后首次访问时解析，缺席返回 null）。 */
    private static final class QuickCharge {
        static final Enchantment FFD = byId("farmers_future_delight", "quick_charge");
        static final Enchantment FUTURE_MC = byId("futuremc", "quick_charge");

        private static Enchantment byId(String namespace, String path) {
            return ForgeRegistries.ENCHANTMENTS.getValue(new ResourceLocation(namespace, path));
        }
    }

    /** 从副手开始、其次背包，找第一堆箭矢。 */
    static ItemStack ammunition(EntityMaid maid) {
        ItemStack offhand = maid.getHeldItemOffhand();
        if (!offhand.isEmpty() && offhand.getItem() instanceof ItemArrow) return offhand;
        for (int i = 0; i < maid.getMaidInventory().getSizeInventory(); i++) {
            ItemStack stack = maid.getMaidInventory().getStackInSlot(i);
            if (!stack.isEmpty() && stack.getItem() instanceof ItemArrow) return stack;
        }
        return ItemStack.EMPTY;
    }

    static boolean hasAmmunition(EntityMaid maid) {
        return !ammunition(maid).isEmpty();
    }

    /**
     * 生成弹丸：有真实箭矢则用其类型创建并交给弓定制，否则回退 tipped arrow。
     * 绝不返回 {@code null}。
     */
    static EntityArrow createArrow(EntityMaid maid, ItemStack bow, ItemStack ammo) {
        World world = maid.world;
        EntityArrow arrow = null;
        if (!ammo.isEmpty() && ammo.getItem() instanceof ItemArrow) {
            arrow = ((ItemArrow) ammo.getItem()).createArrow(world, ammo, maid);
            if (arrow != null && bow.getItem() instanceof ItemBow) {
                EntityArrow customized = ((ItemBow) bow.getItem()).customizeArrow(arrow);
                arrow = customized == null ? arrow : customized;
            }
        }
        return arrow == null ? new EntityTippedArrow(world, maid) : arrow;
    }

    /**
     * 应用弓附魔，返回是否「无限」（调用方据此决定是否消耗弹药）。
     * 伤害基准由调用方按好感度设置，这里只叠加力量附魔。
     */
    static boolean applyEnchantments(ItemStack bow, EntityArrow arrow, double baseDamage) {
        int power = EnchantmentHelper.getEnchantmentLevel(Enchantments.POWER, bow);
        int punch = EnchantmentHelper.getEnchantmentLevel(Enchantments.PUNCH, bow);
        boolean flame = EnchantmentHelper.getEnchantmentLevel(Enchantments.FLAME, bow) > 0;
        boolean infinite = EnchantmentHelper.getEnchantmentLevel(Enchantments.INFINITY, bow) > 0;

        arrow.setDamage(Math.max(1.0D, baseDamage) + (power > 0 ? 0.5D * (power + 1) : 0.0D));
        if (punch > 0) arrow.setKnockbackStrength(punch);
        if (flame) arrow.setFire(100);
        arrow.pickupStatus = infinite
                ? EntityArrow.PickupStatus.CREATIVE_ONLY
                : EntityArrow.PickupStatus.ALLOWED;
        return infinite;
    }

    /** 消耗一堆弹药；无限附魔时不消耗。 */
    static void consume(EntityMaid maid, ItemStack ammo, boolean infinite) {
        if (infinite || ammo.isEmpty()) return;
        ammo.shrink(1);
        // 背包里的堆需要标记 dirty；副手/装备栏由原版同步，无需额外处理。
        java.util.stream.IntStream.range(0, maid.getMaidInventory().getSizeInventory())
                .filter(i -> maid.getMaidInventory().getStackInSlot(i) == ammo)
                .findFirst()
                .ifPresent(i -> maid.getMaidInventory().markDirty());
    }

    /** quick_charge 附魔总等级（取 FFD 与 futuremc 的较大值）。 */
    static int quickCharge(ItemStack bow) {
        int ffd = QuickCharge.FFD == null ? 0 : EnchantmentHelper.getEnchantmentLevel(QuickCharge.FFD, bow);
        int future = QuickCharge.FUTURE_MC == null ? 0 : EnchantmentHelper.getEnchantmentLevel(QuickCharge.FUTURE_MC, bow);
        return Math.max(ffd, future);
    }
}
