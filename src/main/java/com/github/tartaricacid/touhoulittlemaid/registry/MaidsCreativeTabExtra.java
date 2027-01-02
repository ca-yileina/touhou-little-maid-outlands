package com.github.tartaricacid.touhoulittlemaid.registry;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.ItemStack;

/**
 * <b>第二个创造页签：方块与饰品</b>。
 *
 * <p>为什么必须拆：1.12.2 的 {@code GuiContainerCreative} 每页签只用一个
 * 45 格的 {@code InventoryBasic}（{@code basicInventory}，硬编码 45），
 * <b>没有高版本那种页内滚动</b>。实测（{@code /tlm} 取证器打印）：
 * 本模组注册 66 个物品、66 个都挂了页签，但页签里只能放下 45 个，
 * 剩下 21 个在创造模式里<b>根本看不到</b> —— 玩家会以为物品丢了。
 *
 * <p>所以按 1.12.2 模组的通行做法拆成两个页签：
 * 主页签放工具/生成蛋/背包/魂符/相机等 42 个常用物品，
 * 本页签放 14 个方块物品 + 10 个饰品，各不超过 45。
 *
 * <p><b>索引必须紧挨着主页签</b>：{@code CreativeTabs(int, String)} 会把静态数组
 * 扩容到 {@code index + 1}，中间留空会变成 {@code null} 元素，
 * {@code GuiContainerCreative} 遍历时直接 NPE（本工程踩过一次，见
 * {@link MaidsCreativeTab} 类注释）。这里取主页签 index + 1，不跳号。
 */
public final class MaidsCreativeTabExtra extends CreativeTabs {

    public static final int INDEX = MaidsCreativeTabChair.INDEX + 1;

    public static final MaidsCreativeTabExtra INSTANCE = new MaidsCreativeTabExtra();

    private MaidsCreativeTabExtra() {
        // 引用 MaidsCreativeTabChair.INDEX 会先完成主页签 + 坐垫页签的类初始化
        // （把数组扩到 14），因此这里拿到的 index 一定是坐垫 + 1，不留 null 空洞。
        super(INDEX, TouhouLittleMaid.MOD_ID + "_extra");
    }

    @Override
    public void displayAllRelevantItems(net.minecraft.util.NonNullList<ItemStack> items) {
        super.displayAllRelevantItems(items);
        // r52：坐垫页签只放前 45 个变体，溢出的尾部（next_update_model / geckolib 系）
        // 放这里，保证全部模型在创造栏可见（上游单页可滚动，1.12.2 不行）。
        com.github.tartaricacid.touhoulittlemaid.entity.ChairVariant[] all =
                com.github.tartaricacid.touhoulittlemaid.entity.ChairVariant.values();
        for (int i = com.github.tartaricacid.touhoulittlemaid.item.ItemPlaceable.CHAIR_PAGE_CAPACITY;
             i < all.length; i++) {
            ItemStack stack = new ItemStack(MaidItems.CHAIR);
            all[i].apply(stack);
            items.add(stack);
        }
    }

    @Override
    public ItemStack createIcon() {
        return new ItemStack(MaidItems.BOOKSHELF_ITEM);
    }
}
