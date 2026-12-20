package com.github.tartaricacid.touhoulittlemaid.item;

import net.minecraft.item.Item;

/**
 * <b>女仆背包（小 / 中 / 大）</b> —— 对应 26.1 的
 * {@code maid_backpack_small} / {@code maid_backpack_middle} / {@code maid_backpack_big}。
 *
 * <p>上游这三个 id 共用 {@code ItemMaidBackpack} 一个类，容量差异来自
 * {@code BackpackLevel} 枚举与不同的 {@code ItemStackHandler}。本工程同样共用一个类，
 * 由构造参数 {@link Tier} 携带等级，等级决定女仆身上的格数：
 * <table border="1">
 *   <tr><th>档位</th><th>id</th><th>格数</th></tr>
 *   <tr><td>SMALL</td><td>{@code maid_backpack_small}</td><td>6</td></tr>
 *   <tr><td>MIDDLE</td><td>{@code maid_backpack_middle}</td><td>12</td></tr>
 *   <tr><td>BIG</td><td>{@code maid_backpack_big}</td><td>24</td></tr>
 * </table>
 *
 * <p><b>行为不在物品里</b>：与好感度工具同理，1.12.2 的 {@code onItemRightClick}
 * 拿不到被右键的实体，装备 / 打开背包都挂在
 * {@link com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid#processInteract}。
 * 物品只负责声明自己是几档。
 */
public final class ItemMaidBackpack extends Item {

    public enum Tier {
        SMALL(1, 6),
        MIDDLE(2, 12),
        BIG(3, 24);

        private final int level;
        private final int slots;

        Tier(int level, int slots) {
            this.level = level;
            this.slots = slots;
        }

        public int level() { return this.level; }

        public int slots() { return this.slots; }
    }

    private final Tier tier;

    public ItemMaidBackpack(Tier tier) {
        this.tier = tier;
        this.setMaxStackSize(1);
    }

    public Tier tier() { return this.tier; }

    public int level() { return this.tier.level(); }

    public int slots() { return this.tier.slots(); }
}
