package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.text.TextFormatting;

import java.util.List;

/**
 * <b>无线 IO</b> —— 对齐 26.1 {@code item/ItemWirelessIO}。
 *
 * <p>上游是「绑定容器 + GUI 配置槽位过滤 + 女仆与箱子之间搬运物品」的完整物流
 * 系统。<b>v78 起本物品同时是女仆饰品</b>（对齐 {@code BaubleManager} 把
 * wireless_io 绑到 {@code WirelessIOBauble}）：放进女仆饰品栏后，每 100 tick
 * 在女仆背包与绑定容器之间真实搬运物品，数量守恒。手持侧保留绑定 / 解绑 /
 * 查看 / 切换方向，潜行空手右键切换「容器→女仆」或「女仆→容器」。
 *
 * <p>仍属 DEGRADED：上游的过滤器 GUI、黑白名单、槽位禁用配置未移植；
 * 搬运本身已不再是「只有贴图」。
 *
 * @upstream 26.1 item/ItemWirelessIO + item/bauble/WirelessIOBauble
 * @parity DEGRADED —— 搬运真实生效，过滤器/槽位配置未移植
 */
public final class ItemWirelessIO extends Item {

    private static final String TAG = "IOBinding";
    /** v78：true = 女仆背包 → 容器；false（默认）= 容器 → 女仆背包。 */
    private static final String TAG_DIRECTION = "IOMaidToChest";

    public ItemWirelessIO() {
        this.setMaxStackSize(1);
    }

    @Override
    public EnumActionResult onItemUse(EntityPlayer player, World world, BlockPos pos,
                                      EnumHand hand, EnumFacing facing,
                                      float hitX, float hitY, float hitZ) {
        if (world.isRemote) return EnumActionResult.SUCCESS;
        ItemStack stack = player.getHeldItem(hand);
        if (player.isSneaking()) {
            clear(stack);
            send(player, "message.touhou_little_maid.wireless_io.unbound_sneak");
            return EnumActionResult.SUCCESS;
        }
        TileEntity te = world.getTileEntity(pos);
        if (!(te instanceof IInventory)) {
            send(player, "message.touhou_little_maid.wireless_io.not_container");
            return EnumActionResult.SUCCESS;
        }
        setPos(stack, pos);
        send(player, "message.touhou_little_maid.wireless_io.bound",
                pos.getX(), pos.getY(), pos.getZ());
        MaidAchievements.trigger(player, MaidAchievements.USE_WIRELESS_IO);
        return EnumActionResult.SUCCESS;
    }

    @Override
    public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
        ItemStack stack = player.getHeldItem(hand);
        if (!world.isRemote) {
            BlockPos p = getPos(stack);
            if (player.isSneaking() && p != null) {
                // v78：潜行空手右键切换搬运方向（不改动原有的「潜行右键容器=解绑」）
                boolean toChest = toggleDirection(stack);
                send(player, "message.touhou_little_maid.wireless_io.direction_changed",
                        directionComponent(toChest));
            } else if (p == null) {
                send(player, "message.touhou_little_maid.wireless_io.binding_missing");
            } else {
                double d = Math.sqrt(player.getDistanceSq(
                        p.getX() + 0.5D, p.getY() + 0.5D, p.getZ() + 0.5D));
                send(player, "message.touhou_little_maid.wireless_io.status",
                        p.getX(), p.getY(), p.getZ(), (int) d,
                        directionComponent(isMaidToChest(stack)));
            }
        }
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, World world, List<String> tooltip, ITooltipFlag flag) {
        BlockPos p = getPos(stack);
        tooltip.add(TextFormatting.GRAY + (p == null
                ? I18n.format("tooltips.touhou_little_maid.wireless_io.unbound")
                : I18n.format("tooltips.touhou_little_maid.wireless_io.bound",
                        p.getX(), p.getY(), p.getZ())));
        tooltip.add(TextFormatting.GOLD
                + I18n.format("tooltips.touhou_little_maid.wireless_io.direction"));
    }

    /** 写入用命名空间根：挂子标签，不整体覆盖，保住 ForgeCaps 与别的模组键。 */
    private static NBTTagCompound tag(ItemStack stack) {
        return TlmNbt.rootForWrite(stack);
    }

    /** 读取用根：命名空间优先，回落旧根级 tag（迁移老存档）。 */
    private static NBTTagCompound readTag(ItemStack stack) {
        NBTTagCompound ns = TlmNbt.rootForRead(stack);
        return ns != null ? ns : (stack.hasTagCompound() ? stack.getTagCompound() : null);
    }

    private static void setPos(ItemStack stack, BlockPos pos) {
        tag(stack).setIntArray(TAG, new int[]{pos.getX(), pos.getY(), pos.getZ()});
    }

    private static void clear(ItemStack stack) {
        // 同时清新旧位置，避免旧根级键残留复活。
        NBTTagCompound ns = TlmNbt.rootForRead(stack);
        if (ns != null) ns.removeTag(TAG);
        if (stack.hasTagCompound()) stack.getTagCompound().removeTag(TAG);
    }

    /** v78：供 {@code WirelessIOBauble} 读取绑定坐标，跨包需要 public。 */
    public static BlockPos getPos(ItemStack stack) {
        NBTTagCompound t = readTag(stack);
        if (t == null || !t.hasKey(TAG, 11)) return null;
        int[] a = t.getIntArray(TAG);
        return a.length == 3 ? new BlockPos(a[0], a[1], a[2]) : null;
    }

    /** 是否「女仆背包 → 容器」。默认 false（容器 → 女仆）。 */
    public static boolean isMaidToChest(ItemStack stack) {
        NBTTagCompound t = readTag(stack);
        return t != null && t.getBoolean(TAG_DIRECTION);
    }

    /** 切换方向并返回切换后的值。 */
    public static boolean toggleDirection(ItemStack stack) {
        boolean next = !isMaidToChest(stack);
        tag(stack).setBoolean(TAG_DIRECTION, next);
        return next;
    }

    private static TextComponentTranslation directionComponent(boolean maidToChest) {
        return new TextComponentTranslation(maidToChest
                ? "message.touhou_little_maid.wireless_io.direction.maid_to_chest"
                : "message.touhou_little_maid.wireless_io.direction.chest_to_maid");
    }

    private static void send(EntityPlayer player, String key, Object... args) {
        player.sendMessage(new TextComponentTranslation(key, args));
    }
}
