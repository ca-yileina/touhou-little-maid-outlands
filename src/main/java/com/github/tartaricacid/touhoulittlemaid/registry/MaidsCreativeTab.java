package com.github.tartaricacid.touhoulittlemaid.registry;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.ItemStack;

/**
 * <b>独立的创造模式物品栏</b> —— 对应 26.1 {@code InitItems} 里挂的自定义页签。
 *
 * <p>为什么不复用 {@code CreativeTabs.MISC}：本工程注册 56 个物品，
 * 全部塞进「杂项」会和其他模组的杂项混在一起，翻找成本极高；
 * 上游本来就有独立页签，这里对齐即可。
 *
 * <p><b>1.12.2 契约</b>：{@code CreativeTabs} 是抽象类，唯一的抽象方法是
 * {@code createIcon()}（返回页签图标），构造只有 {@code (int index, String label)}
 * 一种 —— 没有 1.16+ 的 {@code CreativeModeTab.builder()}。
 *
 * <p><b>实测踩过的坑</b>：早期这里写死 {@code index = 100}，理由是「排在原版
 * 12 个页签之后」。但 1.12.2 的 {@code CreativeTabs(int, String)} 会把静态数组
 * {@code CREATIVE_TAB_ARRAY} 扩容到 {@code index + 1}，中间 12..99 全是
 * <b>null 空洞</b>；{@code GuiContainerCreative} 遍历页签时取到 null 会直接
 * NPE（{@code isMouseOverTab}: "tab is null"），而且 {@code getTabPage() =
 * index / 10} 把页签推到第 10 页，玩家根本翻不到。
 * 实测真实客户端崩溃报告：{@code crash-2026-11-08_00.35.18-client.txt}。
 * 正确做法是取 {@code CREATIVE_TAB_ARRAY.length}（原版初始化完是 12），
 * 只往后追加一格，不留空洞。
 *
 * <p><b>类初始化顺序</b>：{@link MaidItems#configure} 调
 * {@code setCreativeTab(INSTANCE)} 会触发本类初始化，所以
 * {@code createIcon()} 里才去取 {@code MAID_SPAWN_EGG}（运行时调用），
 * 而不是写在静态字段里 —— 否则两个类互相依赖会拿到 null。
 */
public final class MaidsCreativeTab extends CreativeTabs {

    /** 本页签的索引（原版 12 个页签之后的第一格）。扩展页签据此 +1，保证不跳号。 */
    public static final int INDEX = CreativeTabs.CREATIVE_TAB_ARRAY.length;

    public static final MaidsCreativeTab INSTANCE = new MaidsCreativeTab();

    private MaidsCreativeTab() {
        // 追加到原版页签之后，绝不用大整数制造 null 空洞（见类注释）
        super(INDEX, TouhouLittleMaid.MOD_ID);
    }

    /**
     * 手办（garage_kit）：上游是带 GeckoLib 模型的展示方块，本阶段不移植玩法。
     * 注册保留只为「旧存档不弹缺失方块」，但玩家侧必须拿不到 ——
     * 配方已删，这里再从创造栏过滤掉，避免变成一个没有意义的 9 格储物箱。
     */
    @Override
    public void displayAllRelevantItems(net.minecraft.util.NonNullList<ItemStack> items) {
        super.displayAllRelevantItems(items);
        // 对齐 26.1 InitCreativeTabs：安装 Patchouli 时把《记忆中的幻想乡》放进本页签首位。
        if (net.minecraftforge.fml.common.Loader.isModLoaded("patchouli")) {
            ItemStack guide = com.github.tartaricacid.touhoulittlemaid.compat.patchouli
                    .GuideBookGift.createGuideBook();
            if (!guide.isEmpty()) items.add(guide);
        }
        items.removeIf(stack -> !stack.isEmpty()
                && stack.getItem() == MaidItems.GARAGE_KIT);
        // 对齐 26.1 InitCreativeTabs.addEnchantmentBook：把 4 本御币附魔书放进创造栏。
        // 上游用内置附魔；1.12.2 用 EnchantedBook + StoredEnchantments NBT 表达。
        // build178：新增 multishot 对齐上游自机狙 3 发小扇形。
        items.add(com.github.tartaricacid.touhoulittlemaid.enchantment.TLMEnchantments
                .book(com.github.tartaricacid.touhoulittlemaid.enchantment.TLMEnchantments.IMPEDING));
        items.add(com.github.tartaricacid.touhoulittlemaid.enchantment.TLMEnchantments
                .book(com.github.tartaricacid.touhoulittlemaid.enchantment.TLMEnchantments.SPEEDY));
        items.add(com.github.tartaricacid.touhoulittlemaid.enchantment.TLMEnchantments
                .book(com.github.tartaricacid.touhoulittlemaid.enchantment.TLMEnchantments.ENDERS_ENDER));
        items.add(com.github.tartaricacid.touhoulittlemaid.enchantment.TLMEnchantments
                .book(com.github.tartaricacid.touhoulittlemaid.enchantment.TLMEnchantments.MULTISHOT));
    }

    @Override
    public ItemStack createIcon() {
        return new ItemStack(MaidItems.MAID_SPAWN_EGG);
    }

    // 页签显示名不需要覆写：1.12.2 的默认实现是
    // "itemGroup." + getTabLabel()，而构造时传入的 label 就是 MOD_ID，
    // 拼出来正好是 lang 里的 itemGroup.touhou_little_maid。
}
