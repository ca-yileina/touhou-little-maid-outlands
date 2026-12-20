package com.github.tartaricacid.touhoulittlemaid.entity.task;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.inventory.MaidEquipmentInventory;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.init.Enchantments;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;

/**
 * <b>物品拾取与修补规则</b> —— 对齐 26.1 {@code MaidItemManager} 里几段纯逻辑。
 *
 * <p>这里只放「不需要新贴图/模型、也不碰渲染」的规则，逐条对标上游：
 * <ul>
 *   <li>{@link #repairWithXp} ← 上游 {@code pickupXPOrb} / {@code pickupPowerPoint}
 *       的经验修补：经验优先修身上带 {@code MENDING} 的损坏装备，剩余才折算经验；</li>
 *   <li>{@link #pickRepairable} 选出一件带修补且损坏的装备（随机，和上游一致）。</li>
 * </ul>
 *
 * <p>1.12.2 的修补语义：每 1 点经验修 2 点耐久，消耗一半经验
 * （{@code repair = min(xp * 2, damage)}，{@code xp -= repair / 2}），
 * 与 {@code EntityXPOrb} 被玩家拾取时的原版公式一致。上游
 * {@code getXpRepairRatio()} 在 1.12.2 对应固定比率 2。
 */
public final class MaidItemRules {

    private MaidItemRules() {}

    /**
     * 用经验修补女仆身上的装备，返回修补后<b>剩余</b>的经验值。
     *
     * @param maid 女仆
     * @param xp   可用经验
     * @param includeBackpack true 时连背包一起扫（P 点），false 只扫装备+手持+饰品（普通经验球）
     */
    public static int repairWithXp(EntityMaid maid, int xp, boolean includeBackpack) {
        if (xp <= 0 || maid.world == null || maid.world.isRemote) return xp;
        ItemStack target = pickRepairable(maid, includeBackpack);
        if (target.isEmpty()) return xp;

        int damage = target.getItemDamage();
        int repair = com.github.tartaricacid.touhoulittlemaid.domain.XpRepair.repairAmount(xp, damage);
        target.setItemDamage(damage - repair);
        return com.github.tartaricacid.touhoulittlemaid.domain.XpRepair.leftoverXp(xp, damage);
    }

    /**
     * 从身上随机挑一件「带修补附魔且已损坏」的装备。
     * 扫描范围对齐上游：普通经验球扫护甲+主副手+饰品，P 点额外扫背包。
     */
    public static ItemStack pickRepairable(EntityMaid maid, boolean includeBackpack) {
        java.util.List<ItemStack> candidates = new java.util.ArrayList<>();
        collectRepairable(candidates, maid.getHeldItemMainhand());
        collectRepairable(candidates, maid.getHeldItemOffhand());

        MaidEquipmentInventory equip = maid.getMaidEquipment();
        if (equip != null) {
            for (int i = 0; i < equip.getSizeInventory(); i++) {
                collectRepairable(candidates, equip.getStackInSlot(i));
            }
        }
        if (includeBackpack) {
            for (int i = 0; i < maid.getMaidInventory().getSizeInventory(); i++) {
                collectRepairable(candidates, maid.getMaidInventory().getStackInSlot(i));
            }
        }
        if (candidates.isEmpty()) return ItemStack.EMPTY;
        return candidates.get(maid.getRNG().nextInt(candidates.size()));
    }

    private static void collectRepairable(java.util.List<ItemStack> out, ItemStack stack) {
        if (stack.isEmpty() || !stack.isItemStackDamageable() || stack.getItemDamage() <= 0) return;
        if (EnchantmentHelper.getEnchantmentLevel(Enchantments.MENDING, stack) > 0) {
            out.add(stack);
        }
    }

    /** 副手是否举着盾（对齐 26.1 {@code maid.canUseShield()}）。 */
    public static boolean isOffhandShield(EntityMaid maid) {
        ItemStack off = maid.getHeldItem(EnumHand.OFF_HAND);
        return !off.isEmpty() && off.getItem() instanceof net.minecraft.item.ItemShield;
    }
}
