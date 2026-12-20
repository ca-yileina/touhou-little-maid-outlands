package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

/**
 * <b>女仆护符</b>（本工程早期遗留物品，不在上游 26.1 注册清单里）。
 *
 * <p>v75 之前它是纯 {@code new Item()} 空壳。既然保留在注册清单里，就给它一个
 * 与「护符」语义相符的真实行为：右键为 32 格内所有自己的女仆各恢复 2 点生命，
 * 并播报数量。这样注册清单里不再有任何「只有图标、点了没反应」的物品。
 */
public final class ItemMaidCharm extends Item {

    public ItemMaidCharm() {
        this.setMaxStackSize(1);
    }

    @Override
    public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
        ItemStack stack = player.getHeldItem(hand);
        if (world.isRemote) return new ActionResult<>(EnumActionResult.SUCCESS, stack);

        int healed = 0;
        for (Entity e : world.loadedEntityList) {
            if (!(e instanceof EntityMaid maid) || maid.isDead || !maid.isOwner(player)) continue;
            if (maid.getDistanceSq(player) > 32.0D * 32.0D) continue;
            maid.heal(2.0F);
            healed++;
        }
        player.sendMessage(new TextComponentTranslation(healed == 0
                ? "message.touhou_little_maid.maid_charm.none"
                : "message.touhou_little_maid.maid_charm.healed", healed));
        player.getCooldownTracker().setCooldown(this, 60);
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }
}
