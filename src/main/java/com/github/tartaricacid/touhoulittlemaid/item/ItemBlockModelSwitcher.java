package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.block.BlockModelSwitcherBlock;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

/**
 * <b>模型切换器的物品形态</b> —— 方块与物品都能开女仆界面。
 *
 * <p>上游 26.1 的 {@code model_switcher} 是纯方块，没有手持形态。1.12.2 侧
 * 保留「拿在手上右键空气也能打开」的便利，因为本工程早期版本就是把它做成物品的，
 * 玩家习惯已经形成；同时放下后右键方块同样有效（走
 * {@link BlockModelSwitcherBlock#onBlockActivated}）。
 *
 * <p>会不会「右键方块」时误触发这里？不会。1.12.2 的右键流程是
 * {@code onItemUse} 先跑，放置成功就直接返回，根本走不到 {@code onItemRightClick}。
 * 所以这里只处理「对着空气按右键」。
 */
public final class ItemBlockModelSwitcher extends ItemBlock {

    private static final double SEARCH_RADIUS = 8.0D;

    public ItemBlockModelSwitcher(BlockModelSwitcherBlock block) {
        super(block);
        this.setMaxStackSize(1);
    }

    @Override
    public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
        ItemStack stack = player.getHeldItem(hand);
        if (world.isRemote) {
            // 客户端返回 SUCCESS 才会挥手臂；服务端负责真正的发包
            return new ActionResult<>(EnumActionResult.SUCCESS, stack);
        }
        if (!(player instanceof EntityPlayerMP serverPlayer)) {
            return new ActionResult<>(EnumActionResult.PASS, stack);
        }
        EntityMaid maid = findNearestOwnMaid(world, player);
        if (maid == null) {
            serverPlayer.sendMessage(new TextComponentTranslation(
                    "message.touhou_little_maid.model_switcher.no_maid_item"));
            return new ActionResult<>(EnumActionResult.FAIL, stack);
        }
        // 统一走 MaidGuiOpener：它会做「实体是否已同步到客户端」校验，
        // 并在 openGui 的 y 通道带上容量（v92 槽数兜底，防物品消失）
        com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiOpener.open(
                serverPlayer,
                com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiHandler.GUI_MAID_MAIN,
                maid);
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }

    private static EntityMaid findNearestOwnMaid(World world, EntityPlayer player) {
        AxisAlignedBB box = player.getEntityBoundingBox().grow(SEARCH_RADIUS);
        EntityMaid best = null;
        double bestDist = Double.MAX_VALUE;
        for (EntityMaid maid : world.getEntitiesWithinAABB(EntityMaid.class, box)) {
            if (!maid.isTamed() || !maid.isOwner(player) || maid.isDead) continue;
            double d = maid.getDistanceSq(player);
            if (d < bestDist) { bestDist = d; best = maid; }
        }
        return best;
    }
}
