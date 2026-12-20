package com.github.tartaricacid.touhoulittlemaid.item.bauble;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.item.ItemStack;
import net.minecraft.util.DamageSource;

/**
 * 效果基类：给全部回调一个安全的默认实现，子类只覆写自己关心的那一个。
 * 与上游 {@code IMaidBauble} 的 default 方法分层一致。
 */
public abstract class AbstractBauble implements MaidBaubleEffect {

    @Override
    public boolean onInjured(EntityMaid maid, ItemStack bauble, DamageSource source, float damage) {
        return false;
    }

    @Override
    public boolean onDeath(EntityMaid maid, ItemStack bauble, DamageSource source) {
        return false;
    }

    @Override
    public void onTick(EntityMaid maid, ItemStack bauble) { }

    @Override
    public boolean mutes(EntityMaid maid, ItemStack bauble) { return false; }

    /**
     * 消耗 1 点耐久（对齐上游 {@code maid.hurtAndBreak(baubleItem, 1)}）。
     * 不可损坏饰品返回 false —— 它们本来就靠「存在即生效」，不该被扣掉。
     */
    protected final boolean consume(EntityMaid maid, ItemStack bauble) {
        return maid.getMaidBauble().damage(bauble);
    }
}
