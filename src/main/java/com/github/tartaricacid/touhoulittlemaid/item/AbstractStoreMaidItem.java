package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.playbook.MaidStoreSpec;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.List;

/**
 * <b>装着女仆的物品基类</b> —— 严格对齐 26.1 {@code item/AbstractStoreMaidItem}。
 *
 * <p>照片（{@link ItemPhoto}）与胶片（{@link ItemFilm}）都继承它，共用：
 * <ul>
 *   <li>掉落物保护：永不消失、发光、免疫火焰/岩浆、掉进虚空被顶回（{@link #onEntityItemUpdate}）</li>
 *   <li>tooltip 显示女仆名 / 「无数据」（{@link #addInformation}）</li>
 *   <li>供子类调用的「放出女仆」辅助方法（{@link #placeMaidOnGround}）</li>
 * </ul>
 *
 * <p><b>上游分工（v76 起严格对齐）</b>：上游基类只有 {@code spawnFromStore} 这个
 * 辅助方法，<b>没有</b> {@code useOn}；右键放置只写在 {@code ItemPhoto.useOn} 里；
 * {@code ItemFilm} 完全没有右键逻辑，复活统一由 {@code BlockShrine} 调用
 * {@code ItemFilm.filmToMaid} 完成。
 *
 * <p>v75 曾在基类实现 {@code onItemUse} 并让两者共用，再用钩子让胶片 PASS 掉 ——
 * 这既与上游包结构不符，也让胶片残留一条根本不该存在的右键分支。
 * v76 已彻底删除该分支：基类不再 override {@code onItemUse}，
 * 只保留 {@link #placeMaidOnGround} 供 {@code ItemPhoto} 显式调用。
 *
 * @upstream 26.1 item/AbstractStoreMaidItem
 * @parity EQUIVALENT —— 1.12.2 无 Item.Properties / DataComponent，
 *         owner 校验、NBT 读写、冷却统一收敛到 {@link MaidStore}。
 */
public abstract class AbstractStoreMaidItem extends Item {

    /** tooltip 里「无数据」用的语言键，子类给自己的那条。 */
    protected abstract String noDataKey();

    /** tooltip 里「女仆名」用的语言键（带一个 %s）。 */
    protected String maidNameKey() {
        return "tooltips.touhou_little_maid.photo.maid.desc";
    }

    /** 是否恒带附魔光效：胶片 upstream {@code isFoil=true}，照片按是否有数据。 */
    protected boolean alwaysFoil() { return false; }

    @Override
    public boolean hasEffect(ItemStack stack) {
        return alwaysFoil() || MaidStore.hasMaid(stack);
    }

    /** 装着女仆的掉落物不能消失 / 烧毁 / 掉进虚空。 */
    @Override
    public boolean onEntityItemUpdate(EntityItem entity) {
        if (MaidStore.hasMaid(entity.getItem())) {
            MaidStore.guardDroppedItem(entity);
        }
        return super.onEntityItemUpdate(entity);
    }

    /**
     * 上游 {@code spawnFromStore} 的 1.12.2 等价：把物品里的女仆放到方块上表面。
     *
     * <p><b>本方法不注册任何右键入口</b>，只有显式 override {@code onItemUse} 的子类
     * 才会触发。上游同样如此（基类提供辅助方法，{@code ItemPhoto.useOn} 负责调用）。
     * 仅服务端实际生成，成功后消耗 1 个物品并加冷却。
     */
    protected final EnumActionResult placeMaidOnGround(EntityPlayer player, World world,
                                                       BlockPos pos, EnumHand hand,
                                                       EnumFacing facing) {
        ItemStack stack = player.getHeldItem(hand);
        if (!MaidStore.hasMaid(stack)) {
            MaidStore.message(player, "message.touhou_little_maid.photo.have_no_nbt_data");
            return EnumActionResult.FAIL;
        }
        if (facing != EnumFacing.UP || MaidStore.notSuitableForPlace(world, pos)) {
            MaidStore.message(player, "message.touhou_little_maid.photo.not_suitable_for_place_maid");
            return EnumActionResult.PASS;
        }
        if (world.isRemote) return EnumActionResult.SUCCESS;

        boolean ok = MaidStore.spawn(world, pos, stack, player);
        if (ok) {
            stack.shrink(1);
            player.getCooldownTracker().setCooldown(this, MaidStoreSpec.STORE_COOLDOWN_TICKS);
        }
        return ok ? EnumActionResult.SUCCESS : EnumActionResult.FAIL;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, World worldIn, List<String> tooltip,
                               net.minecraft.client.util.ITooltipFlag flagIn) {
        if (MaidStore.hasMaid(stack)) {
            String name = MaidStore.maidName(stack);
            tooltip.add(TextFormatting.GRAY + net.minecraft.client.resources.I18n.format(
                    maidNameKey(), name == null || name.isEmpty()
                            ? net.minecraft.client.resources.I18n.format(
                                    "tooltips.touhou_little_maid.smart_slab.maid_name.unknown")
                            : name));
        } else {
            tooltip.add(TextFormatting.DARK_RED
                    + net.minecraft.client.resources.I18n.format(noDataKey()));
        }
    }
}
