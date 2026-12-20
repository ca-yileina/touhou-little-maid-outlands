package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * <b>女仆胶片</b> —— 严格对应 26.1 {@code item/ItemFilm}。
 *
 * <p>上游 {@code ItemFilm} 只有两个静态方法：{@code maidToFilm}（女仆死亡时写出）
 * 与 {@code filmToMaid}（由 {@code BlockShrine} 调用，在神龛上方复活）。
 * <b>它本身没有任何右键放置 / 右键使用行为</b>。
 *
 * <p><b>v76 修正</b>：v75 虽让胶片右键 PASS，但基类仍留着一条右键放置分支和
 * 「提示去神龛」的钩子 —— 上游根本没有这套东西，属于冗余代码。现在彻底移除：
 * 基类不再 override {@code onItemUse}，本类也不再覆盖任何放置钩子，
 * 胶片右键走 {@code Item} 的默认行为（无任何反应）。
 * 复活统一由 {@link com.github.tartaricacid.touhoulittlemaid.block.BlockMaidShrine}
 * 或祭坛 {@code reborn_maid} 配方驱动。
 *
 * <p>胶片化（{@code film=true}）会剔除位置 / 血量中间态 / UUID，对齐上游
 * {@code sanitizeFilmMaidData}；背包、装备、好感度、任务、外观等身份与财产都保留。
 * 上游 {@code isFoil=true}：胶片恒带附魔光效。
 *
 * @upstream 26.1 item/ItemFilm
 * @parity FULL —— 两个静态入口 + 恒附魔 + tooltip；无右键逻辑（与上游一致）。
 */
public final class ItemFilm extends AbstractStoreMaidItem {

    public ItemFilm() {
        this.setMaxStackSize(1);
    }

    /** 从一只（正在死亡的）女仆生成胶片。供 {@code EntityMaid#onDeath} 调用。 */
    public static ItemStack maidToFilm(EntityMaid maid) {
        return MaidStore.create(MaidItems.FILM, maid, true);
    }

    /**
     * 上游 {@code ItemFilm.filmToMaid} 的 1.12.2 等价实现。
     *
     * <p>上游直接 {@code MaidItemStorageHelper.loadMaid} + {@code world.addFreshEntity}；
     * 这里复用 {@link MaidStore#spawn}，因为它已经统一处理了 owner 校验、死亡标记
     * 复位、血量兜底、岗位中心、粒子与音效（对应上游的 SpawnParticlePackage +
     * ALTAR_CRAFT 音效）。{@code pos} 传神龛所在格，spawn 内部会落到它上方一格。
     *
     * <p>复活失败（owner 不符 / 数据损坏）时<b>不吞掉胶片</b>，退回玩家背包或掉在
     * 原地，避免「女仆没回来、胶片也没了」。
     *
     * @return build221：是否真正复活成功。神龛据此决定发不发「人回来了」与成就——
     *         此前无论成败都报成功，导致别人捡到自己的胶片复活失败时空耗血量却
     *         收到成功提示与成就。
     */
    public static boolean filmToMaid(ItemStack film, World world, BlockPos pos, EntityPlayer player) {
        if (!MaidStore.hasMaid(film)) {
            MaidStore.message(player, "tooltips.touhou_little_maid.film.no_data.desc");
            return false;
        }
        if (MaidStore.spawn(world, pos, film, player)) {
            film.shrink(1);
            return true;
        }
        // spawn 已给玩家发过失败原因，这里只负责把胶片还回去
        ItemStack back = film.copy();
        if (!player.inventory.addItemStackToInventory(back)) {
            Block.spawnAsEntity(world, pos, back);
        }
        return false;
    }

    @Override
    protected boolean alwaysFoil() { return true; }

    @Override
    protected String noDataKey() {
        return "tooltips.touhou_little_maid.film.no_data.desc";
    }

    @Override
    protected String maidNameKey() {
        return "tooltips.touhou_little_maid.photo.maid.desc";
    }
}
