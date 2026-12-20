package com.github.tartaricacid.touhoulittlemaid.item;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * <b>女仆照片</b> —— 严格对应 26.1 {@code item/ItemPhoto}。
 *
 * <p>相机（{@link ItemCamera}）对着自己的女仆拍照会产出一张装着女仆完整数据的照片；
 * 手持照片右键方块上表面即可把女仆原样放出。这是上游「跨维度 / 远距离搬运女仆」
 * 的核心手段。
 *
 * <p><b>上游分工</b>：{@code useOn} 只在 {@code ItemPhoto} 里，基类与 {@code ItemFilm}
 * 都没有。v76 把右键逻辑从基类搬到这里，与上游包结构一一对应。
 *
 * <p>与胶片（{@link ItemFilm}）的区别：照片是<b>主动搬运</b>，保留完整状态；
 * 胶片是<b>死亡掉落</b>，只能进神龛 / 祭坛复活，两者不可混用。
 *
 * @upstream 26.1 item/ItemPhoto
 * @parity EQUIVALENT —— 1.12.2 用 {@code onItemUse} 承接 {@code useOn}，
 *         {@code canFitInsideContainerItems=false} 以 {@code maxStackSize=1} 近似。
 */
public final class ItemPhoto extends AbstractStoreMaidItem {

    public ItemPhoto() {
        this.setMaxStackSize(1);
    }

    /** 上游 {@code ItemPhoto.useOn} 的 1.12.2 等价：只认 UP 面，其余交给辅助方法。 */
    @Override
    public EnumActionResult onItemUse(EntityPlayer player, World world, BlockPos pos,
                                      EnumHand hand, EnumFacing facing,
                                      float hitX, float hitY, float hitZ) {
        ItemStack held = player.getHeldItem(hand);
        if (held.isEmpty() || held.getItem() != this) return EnumActionResult.PASS;
        return placeMaidOnGround(player, world, pos, hand, facing);
    }

    @Override
    protected String noDataKey() {
        return "tooltips.touhou_little_maid.photo.no_data.desc";
    }

    @Override
    protected String maidNameKey() {
        return "tooltips.touhou_little_maid.photo.maid.desc";
    }
}
