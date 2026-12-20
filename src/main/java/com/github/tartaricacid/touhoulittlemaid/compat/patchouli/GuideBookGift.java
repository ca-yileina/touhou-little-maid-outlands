package com.github.tartaricacid.touhoulittlemaid.compat.patchouli;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.items.ItemHandlerHelper;

/**
 * Patchouli 图鉴赠书（build214）。
 *
 * <p>玩家首次登录且装了 Patchouli 时赠送「幻想乡记事」图鉴，玩家持久化 NBT
 * 标记防重复，背包已有同书则不再塞。零硬依赖：{@code guide_book} 用
 * {@link Item#getByNameOrId} 按名取，Patchouli 缺席时安全短路。
 *
 * <p>与 backport 的差异：当前工程事件用显式注册（{@code MinecraftForge.EVENT_BUS}），
 * 故这里不用 {@code @Mod.EventBusSubscriber}，由 {@code TouhouLittleMaid#onInit}
 * 注册实例（见 {@link #register()}）。
 */
public final class GuideBookGift {
    /**
     * 是否启用登录赠书。build244：从写死 true 改为读取全局配置
     * {@link TouhouLittleMaid#GIVE_PATCHOULI_BOOK}，与大佬版 GIVE_PATCHOULI_BOOK 语义一致。
     * 保留本方法便于门禁与测试断言，且避免在事件回调里散落字段引用。
     */
    public static boolean isEnabled() {
        return TouhouLittleMaid.GIVE_PATCHOULI_BOOK;
    }

    private static final String RECEIVED = "TLMGensokyoGuideReceived";
    public static final String BOOK_ID = "touhou_little_maid:memorizable_gensokyo";

    /** Patchouli 是否已安装（零硬依赖）。 */
    public static boolean isPatchouliLoaded() {
        return Loader.isModLoaded("patchouli");
    }

    /**
     * 构造绑定到本模组图鉴的 {@code patchouli:guide_book} 物品堆。
     * Patchouli 缺席或物品未注册时返回 {@link ItemStack#EMPTY}。
     */
    public static ItemStack createGuideBook() {
        Item item = Item.getByNameOrId("patchouli:guide_book");
        if (item == null || item == Items.AIR) return ItemStack.EMPTY;
        ItemStack guide = new ItemStack(item);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("patchouli:book", BOOK_ID);
        guide.setTagCompound(tag);
        return guide;
    }

    private GuideBookGift() {}

    /** 供主类在 onInit 注册事件实例。 */
    public static void register() {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(INSTANCE);
    }

    private static final GuideBookGift INSTANCE = new GuideBookGift();

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.player instanceof EntityPlayerMP) || !isPatchouliLoaded()
                || !isEnabled()) return;

        var player = event.player;
        NBTTagCompound data = player.getEntityData();
        NBTTagCompound persisted = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        if (persisted.getBoolean(RECEIVED)) return;

        var guide = createGuideBook();
        if (guide.isEmpty()) return;
        Item item = guide.getItem();
        for (int slot = 0; slot < player.inventory.getSizeInventory(); slot++) {
            var stack = player.inventory.getStackInSlot(slot);
            if (stack.getItem() == item && stack.hasTagCompound()
                    && BOOK_ID.equals(stack.getTagCompound().getString("patchouli:book"))) {
                guide = ItemStack.EMPTY;
                break;
            }
        }
        if (!guide.isEmpty()) ItemHandlerHelper.giveItemToPlayer(player, guide);
        persisted.setBoolean(RECEIVED, true);
        data.setTag(EntityPlayer.PERSISTED_NBT_TAG, persisted);
    }
}
