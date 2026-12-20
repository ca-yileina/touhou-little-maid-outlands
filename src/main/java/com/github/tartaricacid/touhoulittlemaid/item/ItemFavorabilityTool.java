package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;

import java.util.List;

/**
 * <b>好感度工具</b> —— 对应 26.1 {@code InitItems} 的三个调试物品：
 * {@code favorability_tool_add} / {@code favorability_tool_reduce} / {@code favorability_tool_full}。
 *
 * <p>上游三者共用 {@code ItemFavorabilityTool}，只靠构造参数 {@code type} 区分，
 * 行为写在 {@code EntityMaid#mobInteract} 里（物品本身没有 {@code use} 逻辑）。
 * 本工程沿用同一分层：物品只持有类型，真正的结算在
 * {@link EntityMaid#applyFavorabilityTool(EntityPlayer, ItemStack)}。
 *
 * <p>为什么不在物品里做：1.12.2 的 {@code Item#onItemRightClick} 拿不到
 * 「被右键的实体」，只有 {@code processInteract} 那条链才拿得到，
 * 所以入口必须挂在实体侧。
 */
public final class ItemFavorabilityTool extends Item {

    /** 普通右键步长（对齐上游 point=64）；潜行右键为 1。 */
    public static final int STEP = 64;
    public static final int SNEAK_STEP = 1;

    public enum Type {
        ADD("add"),
        REDUCE("reduce"),
        FULL("full");

        private final String id;

        Type(String id) { this.id = id; }

        public String id() { return this.id; }
    }

    private final Type type;

    public ItemFavorabilityTool(Type type) {
        this.type = type;
        this.setMaxStackSize(1);
        // 上游是 Rarity.EPIC + isFoil：1.12.2 里没有 rarity，用附魔光效代替
        this.setHasSubtypes(false);
    }

    public Type type() { return this.type; }

    /** 供实体侧读取本次该加多少；full 由调用方直接拉到上限。 */
    public int delta() {
        return switch (this.type) {
            case ADD -> STEP;
            case REDUCE -> -STEP;
            case FULL -> 0;
        };
    }

    @Override
    public void addInformation(ItemStack stack, World worldIn, List<String> tooltip, ITooltipFlag flagIn) {
        tooltip.add(TextFormatting.GRAY + I18n.format(
                "tooltips.touhou_little_maid.favorability_tool." + this.type.id()));
    }

    /** 结算入口：返回 true 表示本次交互已被消费。 */
    public boolean apply(EntityMaid maid, EntityPlayer player) {
        if (maid.world.isRemote || !maid.isOwnedBy(player) || !maid.isTamed()) return false;

        int before = maid.getFavorability();
        int point = player.isSneaking() ? SNEAK_STEP : STEP;
        switch (this.type) {
            case ADD -> maid.addFavorability(point);
            case REDUCE -> maid.reduceFavorability(point);
            case FULL -> maid.addFavorability(EntityMaid.MAX_FAVORABILITY);
        }
        int after = maid.getFavorability();

        maid.playSound(SoundEvents.ENTITY_PLAYER_LEVELUP, 0.5F, maid.getRNG().nextFloat() * 0.1F + 0.9F);
        player.sendStatusMessage(new TextComponentTranslation(
                "message.touhou_little_maid.favorability_tool.changed",
                before, after, EntityMaid.MAX_FAVORABILITY), true);
        return true;
    }
}
