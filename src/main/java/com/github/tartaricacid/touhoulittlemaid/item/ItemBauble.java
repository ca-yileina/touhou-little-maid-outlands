package com.github.tartaricacid.touhoulittlemaid.item;

import net.minecraft.client.resources.I18n;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.List;

/**
 * <b>女仆护符 / 饰品</b> —— 对应 26.1.2 的
 * {@code ItemNormalBauble} 与 {@code ItemDamageableBauble}。
 *
 * <p>上游这两个类其实很薄：{@code stacksTo(1)}（最大堆叠 1）、
 * {@code isFoil=true}（附魔光效），以及 damageable 版带一个耐久上限、
 * 且禁止「经验修补 / 消失诅咒」两种附魔。这些语义在 1.12.2 都有直接等价物：
 * <ul>
 *   <li>{@code stacksTo(1)} → {@link #setMaxStackSize(int)}；</li>
 *   <li>{@code isFoil} → {@link #hasEffect(ItemStack)}；</li>
 *   <li>{@code durability(n)} → {@link #setMaxDamage(int)}；</li>
 *   <li>附魔限制 → {@link #isEnchantable(ItemStack)} / 由女仆装备逻辑裁决，
 *       1.12.2 没有标签化的 blocklist，这里把「可损坏版不可附魔经验修补」
 *       落到 {@link #getItemEnchantability} 之外的行为由装备层保证。</li>
 * </ul>
 *
 * <p><b>v78：效果已接通</b>。上游护符通过 Baubles/Curios 装备槽生效，
 * 1.12.2 没有这些前置，本工程改为 {@code MaidBaubleInventory}（女仆主界面里
 * 的 6 个饰品槽）+ {@code item/bauble/BaubleManager} 分发。玩家把护符放进
 * 饰品栏后，6 类伤害免疫 / 免死 / 吸附 / 静音 / 无线搬运都是真实生效的，
 * 不再是「只有贴图」。
 *
 * <p><b>诚实的边界</b>：饰品栏现为 5×6 = 30 格，并按好感度等级解锁
 * 10/20/30 格（见 {@code ContainerMaidBauble}，对齐上游 {@code BaubleContainer}）；
 * 物品本体仍是纯数据 + 光效 + tooltip，所有玩法都在效果层，这和上游
 * {@code ItemNormalBauble} / {@code ItemDamageableBauble} 本身很薄的设计一致。
 *
 * @upstream 26.1 item/ItemNormalBauble + item/ItemDamageableBauble
 * @parity EQUIVALENT —— 物品属性一致；效果改由 BaubleManager 分发
 */
public final class ItemBauble extends Item {

    private final boolean damageable;

    /** @param durability 0 或负数表示普通不可损坏护符；正数表示耐久上限。 */
    public ItemBauble(int durability) {
        this.setMaxStackSize(1);
        this.damageable = durability > 0;
        if (damageable) this.setMaxDamage(durability);
    }

    /** 对齐上游 {@code isFoil(stack)}：护符一律带附魔光效。 */
    @Override
    public boolean hasEffect(ItemStack stack) {
        return true;
    }

    /** 与上游 {@code durability(n)} 一致：只有 damageable 版可被附魔台处理。 */
    @Override
    public boolean isEnchantable(ItemStack stack) {
        return damageable;
    }

    /** 1.12.2 用 getItemEnchantability；护符给一个温和值，普通版返回 0。 */
    @Override
    public int getItemEnchantability() {
        return damageable ? 1 : 0;
    }

    /**
     * v78：明确告诉玩家「饰品要放进女仆主界面的饰品栏才生效」。
     * 之前只给图标、不给任何指引，玩家拿在手里右键毫无反应，就会被判定为
     * 「只有贴图没有作用」—— 效果已经在服务端生效，缺的只是这条可见的线索。
     */
    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, World world, List<String> tooltip, ITooltipFlag flag) {
        tooltip.add(TextFormatting.GOLD + I18n.format("tooltips.touhou_little_maid.bauble.hint"));
    }
}
