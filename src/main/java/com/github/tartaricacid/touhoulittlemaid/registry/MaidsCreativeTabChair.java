package com.github.tartaricacid.touhoulittlemaid.registry;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.ItemStack;

/**
 * <b>坐垫页签</b>（对齐 26.1.2 {@code InitCreativeTabs.CHAIR_TAB}）。
 *
 * <p>上游把 56 种坐垫模型单独放「车万女仆丨坐垫」页签（{@code ItemChair.fillItemCategory}），
 * 本地此前把 {@code chair} 挂在主页签，{@code ItemPlaceable.getSubItems} 一次展开 56 个变体，
 * 直接把 45 格的主页签挤爆（上游单页可滚动、1.12.2 不行），创造栏观感与上游完全不同。
 * 拆分后主页签恢复为「常用物品 + 手册 + 附魔书」，坐垫独占一页，与上游一致。
 *
 * <p>索引必须紧挨 {@link MaidsCreativeTab}（不留 null 空洞，见其类注释）。
 */
public final class MaidsCreativeTabChair extends CreativeTabs {

    /** 紧挨主页签的下一格。 */
    public static final int INDEX = MaidsCreativeTab.INDEX + 1;

    public static final MaidsCreativeTabChair INSTANCE = new MaidsCreativeTabChair();

    private MaidsCreativeTabChair() {
        super(INDEX, TouhouLittleMaid.MOD_ID + "_chair");
    }

    @Override
    public ItemStack createIcon() {
        return new ItemStack(MaidItems.CHAIR);
    }
}
