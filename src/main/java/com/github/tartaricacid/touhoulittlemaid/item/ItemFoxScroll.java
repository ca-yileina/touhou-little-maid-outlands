package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;

import java.util.List;

/**
 * <b>寻回卷轴</b> —— 对齐 26.1 {@code item/ItemFoxScroll}。
 *
 * <p>上游两个行为：
 * <ol>
 *   <li>右键打开跨维度列表：红卷轴列自己的女仆，白卷轴列墓碑；</li>
 *   <li>{@code TrackInfo} 追踪：<b>右键女仆</b>把她的坐标与维度写进卷轴 NBT，
 *       tooltip 显示「已追踪 · 维度 / 坐标」，方便玩家标记某只女仆后按图索骥。</li>
 * </ol>
 *
 * <p>1.12.2 没有 {@code MaidWorldData} 跨维度索引和那个 GUI，因此列表退化成
 * <b>聊天列表</b>（列出本世界已加载的女仆 / 附近掉落的理解），但每一项都是
 * 真实扫描结果。TrackInfo 用 {@link NBTTagCompound} 等价落地——维度在 1.12.2
 * 是 int id（{@code player.dimension}），不是 26.1 的 Identifier。
 *
 * <p>右键女仆的转调走 {@code EntityMaid.applyHeldItem}（1.12.2 的
 * {@code itemInteractionForEntity} 不透传，见项目内同类物品的处理）。
 */
public final class ItemFoxScroll extends Item {

    /** 追踪信息在卷轴 NBT 里的键（一个 compound：dim/x/y/z）。 */
    public static final String TAG_TRACK = "FoxScrollTrack";

    private final boolean tombstone;

    /** @param tombstone true = 白狐卷轴（墓碑），false = 红狐卷轴（女仆） */
    public ItemFoxScroll(boolean tombstone) {
        this.tombstone = tombstone;
        this.setMaxStackSize(1);
    }

    @Override
    public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
        ItemStack stack = player.getHeldItem(hand);
        if (hand != EnumHand.MAIN_HAND) {
            return new ActionResult<>(EnumActionResult.PASS, stack);
        }
        if (world.isRemote) return new ActionResult<>(EnumActionResult.SUCCESS, stack);
        boolean ok = sendFoxScrollGui(world, player, this.tombstone);
        if (!ok) {
            // 兜底（获取不到 Server 时）仍保留信息反馈
            if (this.tombstone) listTombstones(world, player);
            else listMaids(world, player);
        }
        if (this.tombstone) {
            MaidAchievements.trigger(player, MaidAchievements.USE_WHITE_FOX_SCROLL);
        } else {
            MaidAchievements.trigger(player, MaidAchievements.USE_RED_FOX_SCROLL);
        }
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }

    public boolean isTombstoneScroll() { return this.tombstone; }

    /** 服务端构建合并后的跨维度列表并推送打开 GUI。 */
    public static boolean sendFoxScrollGui(World world, EntityPlayer player, boolean tombstone) {
        if (!(player instanceof net.minecraft.entity.player.EntityPlayerMP mp)) return false;
        if (!(world instanceof net.minecraft.world.WorldServer)) return false;
        com.github.tartaricacid.touhoulittlemaid.world.MaidWorldData data =
                com.github.tartaricacid.touhoulittlemaid.world.MaidWorldData.get(world.getMinecraftServer());
        if (data == null) return false;
        java.util.List<com.github.tartaricacid.touhoulittlemaid.world.MaidWorldData.Record> records =
                tombstone
                        ? data.mergedTombs(world.getMinecraftServer(), player.getUniqueID(), player.posX, player.posZ)
                        : data.mergedMaids(world.getMinecraftServer(), player.getUniqueID(), player.posX, player.posZ);
        java.util.List<com.github.tartaricacid.touhoulittlemaid.network.FoxScrollPackage.Entry> entries = new java.util.ArrayList<>();
        for (com.github.tartaricacid.touhoulittlemaid.world.MaidWorldData.Record r : records) {
            entries.add(new com.github.tartaricacid.touhoulittlemaid.network.FoxScrollPackage.Entry(
                    r.dim, r.x, r.y, r.z, r.name, r.timestamp));
        }
        com.github.tartaricacid.touhoulittlemaid.network.MaidSkinNetwork.CHANNEL.sendTo(
                new com.github.tartaricacid.touhoulittlemaid.network.FoxScrollPackage(tombstone, entries), mp);
        return true;
    }

    /**
     * 右键自己的女仆：把坐标 + 维度写进卷轴的 TrackInfo（v126 升级）。
     *
     * <p>对齐上游 {@code ItemFoxScroll.setTrackInfo}。潜行右键清除追踪。
     * 由 {@code EntityMaid.applyHeldItem} 显式转调。
     *
     * @return 恒为 true（消费交互，避免继续落到开 GUI 分支）
     */
    public boolean applyTo(EntityMaid maid, EntityPlayer player, ItemStack stack) {
        if (player.world.isRemote) return true;
        if (!maid.isOwner(player)) {
            send(player, "message.touhou_little_maid.fox_scroll.not_yours");
            return true;
        }
        if (player.isSneaking()) {
            NBTTagCompound ns = TlmNbt.rootForRead(stack);
            if (ns != null) ns.removeTag(TAG_TRACK);
            if (stack.hasTagCompound()) stack.getTagCompound().removeTag(TAG_TRACK);
            send(player, "message.touhou_little_maid.fox_scroll.track_cleared");
            return true;
        }
        BlockPos p = maid.getPosition();
        setTrackInfo(stack, player.dimension, p);
        send(player, "message.touhou_little_maid.fox_scroll.tracked",
                maid.getName(), player.dimension, p.getX(), p.getY(), p.getZ());
        return true;
    }

    /** 写入追踪信息（静态，便于独立校验 / 复用）。写进命名空间子标签。 */
    public static void setTrackInfo(ItemStack stack, int dimension, BlockPos pos) {
        NBTTagCompound track = new NBTTagCompound();
        track.setInteger("dim", dimension);
        track.setInteger("x", pos.getX());
        track.setInteger("y", pos.getY());
        track.setInteger("z", pos.getZ());
        TlmNbt.rootForWrite(stack).setTag(TAG_TRACK, track);
    }

    public static void setTrackDimension(ItemStack stack, int dimension, int x, int y, int z) {
        NBTTagCompound track = new NBTTagCompound();
        track.setInteger("dim", dimension);
        track.setInteger("x", x);
        track.setInteger("y", y);
        track.setInteger("z", z);
        TlmNbt.rootForWrite(stack).setTag(TAG_TRACK, track);
    }

    /** 读取追踪信息；命名空间优先、旧根键兼容，无记录返回 null。 */
    public static NBTTagCompound getTrackInfo(ItemStack stack) {
        NBTTagCompound ns = TlmNbt.rootForRead(stack);
        if (ns != null && ns.hasKey(TAG_TRACK, 10)) return ns.getCompoundTag(TAG_TRACK);
        if (stack.hasTagCompound() && stack.getTagCompound().hasKey(TAG_TRACK, 10)) {
            return stack.getTagCompound().getCompoundTag(TAG_TRACK);
        }
        return null;
    }

    @Override
    public void addInformation(ItemStack stack, World worldIn, List<String> tooltip,
                               net.minecraft.client.util.ITooltipFlag flagIn) {
        NBTTagCompound track = getTrackInfo(stack);
        if (track != null) {
            tooltip.add(TextFormatting.GOLD + net.minecraft.client.resources.I18n.format(
                    "tooltip.touhou_little_maid.fox_scroll.tracked", track.getInteger("dim")));
            tooltip.add(TextFormatting.RED + "  " + net.minecraft.client.resources.I18n.format(
                    "tooltip.touhou_little_maid.fox_scroll.coord",
                    track.getInteger("x"), track.getInteger("y"), track.getInteger("z")));
            tooltip.add(TextFormatting.GRAY + "  " + net.minecraft.client.resources.I18n.format(
                    "tooltip.touhou_little_maid.fox_scroll.clear_hint"));
        } else {
            tooltip.add(TextFormatting.GRAY + net.minecraft.client.resources.I18n.format(this.tombstone
                    ? "tooltip.touhou_little_maid.fox_scroll.usage_tombstone"
                    : "tooltip.touhou_little_maid.fox_scroll.usage_maid"));
        }
    }

    private static void listMaids(World world, EntityPlayer player) {
        int n = 0;
        for (Entity e : world.loadedEntityList) {
            if (!(e instanceof EntityMaid maid) || maid.isDead || !maid.isOwner(player)) continue;
            BlockPos p = maid.getPosition();
            int dist = (int) Math.sqrt(maid.getDistanceSq(player));
            send(player, "message.touhou_little_maid.fox_scroll.red_entry",
                    maid.getName(), p.getX(), p.getY(), p.getZ(), dist,
                    (int) maid.getHealth(), (int) maid.getMaxHealth());
            n++;
        }
        send(player, n == 0
                ? "message.touhou_little_maid.fox_scroll.red_none"
                : "message.touhou_little_maid.fox_scroll.red_count", n);
    }

    private static void listTombstones(World world, EntityPlayer player) {
        int n = 0;
        // 1) 玩家背包里装着的女仆
        for (ItemStack stack : player.inventory.mainInventory) {
            if (MaidStore.hasMaid(stack)) {
                send(player, "message.touhou_little_maid.fox_scroll.white_backpack",
                        MaidStore.maidName(stack), stack.getDisplayName());
                n++;
            }
        }
        // 2) 附近地面上的掉落胶片 / 照片 / 石板
        for (Entity e : world.loadedEntityList) {
            if (!(e instanceof EntityItem drop) || drop.isDead) continue;
            if (drop.getDistanceSq(player) > 64.0D * 64.0D) continue;
            ItemStack stack = drop.getItem();
            if (!MaidStore.hasMaid(stack)) continue;
            BlockPos p = drop.getPosition();
            send(player, "message.touhou_little_maid.fox_scroll.white_ground",
                    MaidStore.maidName(stack), p.getX(), p.getY(), p.getZ());
            n++;
        }
        // 3) 女仆墓碑（对齐 26.1：白狐卷轴列出女仆墓碑）
        for (Entity e : world.loadedEntityList) {
            if (!(e instanceof com.github.tartaricacid.touhoulittlemaid.entity.EntityTombstone tomb)
                    || tomb.isDead) continue;
            if (tomb.getDistanceSq(player) > 64.0D * 64.0D) continue;
            BlockPos p = tomb.getPosition();
            send(player, "message.touhou_little_maid.fox_scroll.white_tombstone",
                    tomb.getMaidName().getUnformattedText(), p.getX(), p.getY(), p.getZ());
            n++;
        }
        send(player, n == 0
                ? "message.touhou_little_maid.fox_scroll.white_none"
                : "message.touhou_little_maid.fox_scroll.white_count", n);
    }

    private static void send(EntityPlayer player, String key, Object... args) {
        player.sendMessage(new TextComponentTranslation(key, args));
    }
}
