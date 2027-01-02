package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.block.BlockPicnicMat;
import com.github.tartaricacid.touhoulittlemaid.block.PicnicMatNbt;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiHandler;
import com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.NonNullList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

import java.util.List;

/**
 * 野餐篮物品（对齐 26.1.2 {@code ItemPicnicBasket}）。
 *
 * <p>绑定方块是 {@code picnic_mat}（5×5 野餐垫），物品注册名仍是 {@code picnic_basket}：
 * <ul>
 *   <li>主手右键空气：打开 9 格食物栏（GUI ID 5，y=-1 标识手持容器）；</li>
 *   <li>右键地面：检查以点击目标格上方为基准（侧放则向法线外一格）的 5×5 区域可铺时，
 *       铺成 5×5 野餐垫并把篮内食物转入中心 TE，非创造模式消耗 1 个篮子。</li>
 * </ul>
 *
 * <p>旧存档已放置的 {@code touhou_little_maid:picnic_basket} 方块保持原储物箱玩法不动。
 */
public class ItemPicnicBasket extends ItemBlock {

    private static final String NS_TAG = "PicnicBasket";
    private static final String ITEMS_KEY = "Items";

    public ItemPicnicBasket(Block picnicMatBlock) {
        super(picnicMatBlock);
        this.setMaxStackSize(1);
        this.setTranslationKey(TouhouLittleMaid.MOD_ID + ".picnic_basket");
    }

    @Override
    public String getItemStackDisplayName(ItemStack stack) {
        return new net.minecraft.util.text.TextComponentTranslation(
                "item.touhou_little_maid.picnic_basket.name").getFormattedText();
    }

    @Override
    public String getTranslationKey(ItemStack stack) {
        return "item.touhou_little_maid.picnic_basket";
    }

    @Override
    public net.minecraft.creativetab.CreativeTabs getCreativeTab() {
        return com.github.tartaricacid.touhoulittlemaid.registry.MaidsCreativeTabExtra.INSTANCE;
    }

    @Override
    public ActionResult<ItemStack> onItemRightClick(World worldIn, EntityPlayer playerIn, EnumHand handIn) {
        ItemStack stack = playerIn.getHeldItem(handIn);
        if (handIn != EnumHand.MAIN_HAND) {
            return new ActionResult<>(EnumActionResult.PASS, stack);
        }
        if (!worldIn.isRemote && playerIn instanceof net.minecraft.entity.player.EntityPlayerMP) {
            playerIn.openGui(TouhouLittleMaid.INSTANCE, MaidGuiHandler.GUI_PICNIC_BASKET,
                    worldIn, -1, playerIn.inventory.currentItem, 0);
        }
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }

    @Override
    public EnumActionResult onItemUse(EntityPlayer player, World worldIn, BlockPos pos,
                                      EnumHand hand, net.minecraft.util.EnumFacing facing,
                                      float hitX, float hitY, float hitZ) {
        if (hand != EnumHand.MAIN_HAND || player.isSneaking()) return EnumActionResult.PASS;
        // 点击地面顶面时铺在地表上方一格（center 本身为空气、下方 pos 为实心地表）；
        // 点击侧面时铺在点击面外侧相邻格。center 与 25 格中心完全一致。
        BlockPos center = facing == net.minecraft.util.EnumFacing.UP ? pos.up() : pos.offset(facing);
        if (worldIn.getBlockState(center).getBlock() == MaidBlocks.PICNIC_MAT) {
            if (!worldIn.isRemote) {
                player.openGui(TouhouLittleMaid.INSTANCE, MaidGuiHandler.GUI_PICNIC_BASKET,
                        worldIn, center.getX(), center.getY(), center.getZ());
            }
            return EnumActionResult.SUCCESS;
        }
        if (worldIn.isRemote) return EnumActionResult.SUCCESS;
        if (!BlockPicnicMat.canPlace(worldIn, center)) {
            player.sendMessage(new TextComponentTranslation(
                    "message.touhou_little_maid.picnic.space_blocked"));
            return EnumActionResult.FAIL;
        }
        ItemStack stack = player.getHeldItem(hand);
        NonNullList<ItemStack> raw = getItems(stack);
        NonNullList<ItemStack> items = PicnicMatNbt.createStacks();
        for (int i = 0; i < raw.size() && i < 9; i++) {
            ItemStack s = raw.get(i);
            if (!s.isEmpty() && s.getItem() instanceof net.minecraft.item.ItemFood) items.set(i, s);
        }
        if (!BlockPicnicMat.placeMat(worldIn, center, player.getHorizontalFacing().getOpposite(), items)) {
            player.sendMessage(new TextComponentTranslation(
                    "message.touhou_little_maid.picnic.space_blocked"));
            return EnumActionResult.FAIL;
        }
        if (!player.isCreative()) stack.shrink(1);
        player.swingArm(hand);
        return EnumActionResult.SUCCESS;
    }

    public static NonNullList<ItemStack> getItems(ItemStack basket) {
        NBTTagCompound tag = basket.getTagCompound();
        NBTTagCompound ns = tag != null ? tag.getCompoundTag(NS_TAG) : null;
        NBTTagCompound wrapper = new NBTTagCompound();
        if (ns != null && ns.hasKey(ITEMS_KEY)) wrapper.setTag("Items", ns.getTag(ITEMS_KEY));
        return PicnicMatNbt.readList(wrapper);
    }

    public static void setItems(ItemStack basket, NonNullList<ItemStack> stacks) {
        NBTTagCompound tag = basket.getTagCompound();
        if (tag == null) tag = new NBTTagCompound();
        NBTTagCompound ns = tag.getCompoundTag(NS_TAG);
        if (ns == null) ns = new NBTTagCompound();
        ns.setTag(ITEMS_KEY, PicnicMatNbt.writeList(stacks));
        tag.setTag(NS_TAG, ns);
        basket.setTagCompound(tag);
    }

    @Override
    public void addInformation(ItemStack stack, World worldIn, List<String> tooltip, net.minecraft.client.util.ITooltipFlag flagIn) {
        NonNullList<ItemStack> items = getItems(stack);
        int count = 0;
        for (ItemStack s : items) if (!s.isEmpty()) count++;
        tooltip.add(new TextComponentTranslation(
                "item.touhou_little_maid.picnic_basket.tip").getFormattedText());
        if (count > 0) {
            StringBuilder sb = new StringBuilder();
            int shown = 0;
            for (ItemStack s : items) {
                if (s.isEmpty()) continue;
                if (shown++ >= 5) {
                    sb.append("…");
                    break;
                }
                if (sb.length() > 0) sb.append(", ");
                sb.append(s.getDisplayName()).append("×").append(s.getCount());
            }
            tooltip.add(sb.toString());
        }
        super.addInformation(stack, worldIn, tooltip, flagIn);
    }
}
