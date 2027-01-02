package com.github.tartaricacid.touhoulittlemaid.item;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiHandler;
import com.github.tartaricacid.touhoulittlemaid.network.WirelessIOSyncPacket;
import com.github.tartaricacid.touhoulittlemaid.playbook.WirelessIOFilterPolicy;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.ArrayList;
import java.util.List;

/**
 * <b>无线 IO</b> —— 对齐 26.1 {@code item/ItemWirelessIO}。
 *
 * <p>绑定容器后，装备在女仆饰品栏的无线 IO 每 100 tick 在女仆背包与绑定容器之间
 * 真实搬运物品（数量守恒）。右键空气打开物流配置界面：9 格过滤幽灵槽、白名单 /
 * 黑名单切换、搬运方向切换与女仆背包槽位禁用配置。
 *
 * <p>兼容：没有新过滤 NBT 的老物品视为“未配置过滤器 = 全部放行”，保持 r59 前
 * 行为；在界面里保存过过滤模式或过滤槽后按上游白 / 黑名单语义执行。
 *
 * @upstream 26.1 item/ItemWirelessIO + item/bauble/WirelessIOBauble
 * @parity EQUIVALENT —— 过滤 / 黑白名单 / 槽位禁用 / 搬运均落地
 */
public final class ItemWirelessIO extends Item {

    private static final String TAG = "IOBinding";
    /** true = 女仆背包 → 容器；false（默认）= 容器 → 女仆背包。 */
    private static final String TAG_DIRECTION = "IOMaidToChest";
    private static final String TAG_FILTER_MODE = "IOFilterBlacklist";
    private static final String TAG_FILTERS = "IOFilterList";
    private static final String TAG_SLOT_CONFIG = "IOSlotConfig";
    private static final String TAG_FILTER_CONFIGURED = "IOFilterConfigured";
    private static final String TAG_FILTER_SLOT = "Slot";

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
            clearBinding(stack);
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
        if (hand != EnumHand.MAIN_HAND) {
            return new ActionResult<>(EnumActionResult.PASS, stack);
        }
        if (!world.isRemote) {
            if (player.isSneaking()) {
                BlockPos p = getPos(stack);
                if (p != null) {
                    boolean toChest = toggleDirection(stack);
                    send(player, "message.touhou_little_maid.wireless_io.direction_changed",
                            directionComponent(toChest));
                } else {
                    send(player, "message.touhou_little_maid.wireless_io.binding_missing");
                }
            } else if (player instanceof EntityPlayerMP mp) {
                player.openGui(TouhouLittleMaid.INSTANCE, MaidGuiHandler.GUI_WIRELESS_IO, world, 0, 0, 0);
                WirelessIOSyncPacket.send(mp, stack);
            }
        }
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, World world, List<String> tooltip, ITooltipFlag flag) {
        BlockPos p = getPos(stack);
        tooltip.add(TextFormatting.GRAY + (p == null
                ? I18n.format("tooltips.touhou_little_maid.wireless_io.binding_pos.none")
                : I18n.format("tooltips.touhou_little_maid.wireless_io.binding_pos.has",
                        p.getX(), p.getY(), p.getZ())));
        tooltip.add(TextFormatting.GOLD + I18n.format(isMaidToChest(stack)
                ? "tooltips.touhou_little_maid.wireless_io.io_mode.input"
                : "tooltips.touhou_little_maid.wireless_io.io_mode.output"));
        tooltip.add(TextFormatting.GOLD + I18n.format(isBlacklist(stack)
                ? "tooltips.touhou_little_maid.wireless_io.filter_mode.blacklist"
                : "tooltips.touhou_little_maid.wireless_io.filter_mode.whitelist")
                + (isFilterConfigured(stack) ? ""
                : "  " + I18n.format("tooltips.touhou_little_maid.wireless_io.filter_unconfigured")));
        tooltip.add(TextFormatting.GRAY
                + I18n.format("tooltips.touhou_little_maid.wireless_io.usage.2"));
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

    private static void clearBinding(ItemStack stack) {
        NBTTagCompound ns = TlmNbt.rootForRead(stack);
        if (ns != null) ns.removeTag(TAG);
        if (stack.hasTagCompound()) stack.getTagCompound().removeTag(TAG);
    }

    /** 供 {@code WirelessIOBauble} 读取绑定坐标，跨包需要 public。 */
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

    public static void setMaidToChest(ItemStack stack, boolean maidToChest) {
        tag(stack).setBoolean(TAG_DIRECTION, maidToChest);
    }

    /** 切换方向并返回切换后的值。 */
    public static boolean toggleDirection(ItemStack stack) {
        boolean next = !isMaidToChest(stack);
        setMaidToChest(stack, next);
        return next;
    }

    public static boolean isBlacklist(ItemStack stack) {
        NBTTagCompound t = readTag(stack);
        return t != null && t.getBoolean(TAG_FILTER_MODE);
    }

    public static void setBlacklist(ItemStack stack, boolean blacklist) {
        tag(stack).setBoolean(TAG_FILTER_MODE, blacklist);
    }

    /** 是否曾经在 GUI 里保存过过滤配置；false 时保持旧版“全部放行”。 */
    public static boolean isFilterConfigured(ItemStack stack) {
        NBTTagCompound t = readTag(stack);
        return t != null && t.getBoolean(TAG_FILTER_CONFIGURED);
    }

    public static void setFilterConfigured(ItemStack stack, boolean configured) {
        tag(stack).setBoolean(TAG_FILTER_CONFIGURED, configured);
    }

    /** 9 格过滤列表（空槽为 ItemStack.EMPTY）。返回副本，修改不会回写 NBT。 */
    public static ItemStack[] getFilters(ItemStack stack) {
        ItemStack[] out = new ItemStack[WirelessIOFilterPolicy.FILTER_SLOTS];
        for (int i = 0; i < out.length; i++) out[i] = ItemStack.EMPTY;
        NBTTagCompound t = readTag(stack);
        if (t == null || !t.hasKey(TAG_FILTERS, 9)) return out;
        NBTTagList list = t.getTagList(TAG_FILTERS, 10);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound c = list.getCompoundTagAt(i);
            int slot = c.getInteger(TAG_FILTER_SLOT);
            if (slot < 0 || slot >= out.length) continue;
            ItemStack s = new ItemStack(c);
            if (s.isEmpty()) continue;
            ItemStack one = s.copy();
            one.setCount(1);
            out[slot] = one;
        }
        return out;
    }

    public static ItemStack getFilter(ItemStack stack, int index) {
        if (index < 0 || index >= WirelessIOFilterPolicy.FILTER_SLOTS) return ItemStack.EMPTY;
        return getFilters(stack)[index];
    }

    public static void setFilter(ItemStack stack, int index, ItemStack filter) {
        if (index < 0 || index >= WirelessIOFilterPolicy.FILTER_SLOTS) return;
        ItemStack[] filters = getFilters(stack);
        if (filter == null || filter.isEmpty() || WirelessIOFilterPolicy.normalizeFilterCount(filter.getCount()) == 0) {
            filters[index] = ItemStack.EMPTY;
        } else {
            ItemStack one = filter.copy();
            one.setCount(1);
            filters[index] = one;
        }
        writeFilters(stack, filters);
    }

    /** 把候选物品放进第一个空过滤槽（模拟上游 shift 点击加入过滤标记）。 */
    public static boolean addFilterSlot(ItemStack stack, ItemStack candidate) {
        if (candidate == null || candidate.isEmpty()) return false;
        if (candidate.getItem() instanceof ItemWirelessIO) return false;
        ItemStack[] filters = getFilters(stack);
        for (int i = 0; i < filters.length; i++) {
            if (filters[i].isEmpty()) {
                ItemStack one = candidate.copy();
                one.setCount(1);
                filters[i] = one;
                writeFilters(stack, filters);
                return true;
            }
        }
        return false;
    }

    private static void writeFilters(ItemStack stack, ItemStack[] filters) {
        NBTTagList list = new NBTTagList();
        for (int i = 0; i < filters.length; i++) {
            ItemStack s = filters[i];
            if (s == null || s.isEmpty()) continue;
            ItemStack one = s.copy();
            one.setCount(1);
            NBTTagCompound c = new NBTTagCompound();
            c.setInteger(TAG_FILTER_SLOT, i);
            one.writeToNBT(c);
            list.appendTag(c);
        }
        tag(stack).setTag(TAG_FILTERS, list);
    }

    /** 36 格女仆背包禁用表（true = 不参与搬运）。 */
    public static boolean[] getSlotConfig(ItemStack stack) {
        NBTTagCompound t = readTag(stack);
        if (t == null || !t.hasKey(TAG_SLOT_CONFIG, 7)) {
            return WirelessIOFilterPolicy.padSlotConfig(null);
        }
        return WirelessIOFilterPolicy.decodeSlotConfig(t.getByteArray(TAG_SLOT_CONFIG));
    }

    public static void setSlotConfig(ItemStack stack, boolean[] disabled) {
        tag(stack).setByteArray(TAG_SLOT_CONFIG, WirelessIOFilterPolicy.encodeSlotConfig(disabled));
    }

    /** 过滤判定：供搬运引擎直接调用；未配置的旧物品始终放行。 */
    public static boolean allowsMove(ItemStack source, ItemStack ioStack) {
        if (source == null || source.isEmpty()) return false;
        List<WirelessIOFilterPolicy.FilterKey> keys = new ArrayList<>();
        for (ItemStack f : getFilters(ioStack)) {
            if (f.isEmpty()) continue;
            keys.add(new WirelessIOFilterPolicy.FilterKey(registryId(f), f.getMetadata()));
        }
        return WirelessIOFilterPolicy.allowMove(isFilterConfigured(ioStack), isBlacklist(ioStack),
                registryId(source), source.getMetadata(), keys);
    }

    private static String registryId(ItemStack stack) {
        ResourceLocation id = stack.getItem().getRegistryName();
        return id == null ? "" : id.toString();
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
