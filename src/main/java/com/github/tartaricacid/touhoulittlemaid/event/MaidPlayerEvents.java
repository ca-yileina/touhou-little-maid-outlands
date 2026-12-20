package com.github.tartaricacid.touhoulittlemaid.event;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.item.ItemSmartSlab;
import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * <b>开局赠送魂符</b> —— 对应 26.1 的
 * {@code advancement/give_smart_slab.json} + {@code GiveSmartSlabConfigTrigger}。
 *
 * <p>上游实现方式：一个 {@code tick} 触发的隐藏进度，奖励
 * {@code minecraft:advancement_reward} 战利品表，表内发放
 * {@code smart_slab_init}，并套一个 {@code set_init_maid_owner} 函数把
 * 主人 UUID 写进物品。触发条件受 {@code MiscConfig.GIVE_SMART_SLAB} 控制
 * （默认 true），文案是「当玩家首次加入游戏时，是否给予玩家一个魂符」。
 *
 * <p><b>1.12.2 为什么要换实现</b>：1.12.2 有进度，但没有自定义 CriterionTrigger
 * 注册 API 的便捷路径，也没有 Codec 化的战利品函数；为了一个「给一次物品」
 * 去写 trigger + loot table + 自定义 loot function 三件套，收益极低且更容易错。
 * 用 {@link PlayerLoggedInEvent} + 玩家持久化 NBT 标记，语义完全一致：
 * <b>每个玩家、每个存档、只给一次</b>。标记跟存档走，换存档/重启服务器都不会重复发。
 *
 * <p><b>为什么绑定 UUID</b>：上游 {@code set_init_maid_owner} 让魂符只对
 * 第一个拿到它的人生效，防止多人服里魂符被偷用。这里同样调用
 * {@link ItemSmartSlab#setInitOwner}，右键时会校验。
 */
public final class MaidPlayerEvents {

    /** 玩家持久化 NBT 里的「已领取」标记。 */
    private static final String TAG_GIFTED = "TLMInitSlabGifted";

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        EntityPlayer player = event.player;
        if (player == null || player.world == null || player.world.isRemote) return;

        // 持久化 P 点只在 MaidPower.set() 时推客户端；登录时存档已有值但
        // clientValue 仍是 0，导致 HUD 显示错误，直到下次 P 点变动才跳回真值。
        // 与赠符开关无关，必须在任何提前 return 之前同步。
        com.github.tartaricacid.touhoulittlemaid.data.MaidPower.syncToClient(player);

        if (!TouhouLittleMaid.GIVE_SMART_SLAB) return;

        // 玩家持久化数据：写在 "PlayerPersisted" 子标签里，随存档保存
        NBTTagCompound data = player.getEntityData();
        NBTTagCompound persisted = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        if (persisted.getBoolean(TAG_GIFTED)) return;

        // 老存档升级上来时，玩家可能已经自己拿到过魂符 —— 别再塞一个
        if (alreadyHasSlab(player)) {
            persisted.setBoolean(TAG_GIFTED, true);
            data.setTag(EntityPlayer.PERSISTED_NBT_TAG, persisted);
            return;
        }

        ItemStack slab = new ItemStack(MaidItems.SMART_SLAB_INIT);
        ItemSmartSlab.setInitOwner(slab, player.getUniqueID());
        if (!player.inventory.addItemStackToInventory(slab)) {
            player.dropItem(slab, false);
        }

        persisted.setBoolean(TAG_GIFTED, true);
        data.setTag(EntityPlayer.PERSISTED_NBT_TAG, persisted);
        TouhouLittleMaid.LOGGER.info("[TLM/gift] 已向 {} 发放开局魂符", player.getName());
        player.sendStatusMessage(new TextComponentTranslation(
                "message.touhou_little_maid.soul_spell.received"), false);
    }

    private static boolean alreadyHasSlab(EntityPlayer player) {
        for (ItemStack stack : player.inventory.mainInventory) {
            if (ItemSmartSlab.isSlab(stack)) return true;
        }
        for (ItemStack stack : player.inventory.offHandInventory) {
            if (ItemSmartSlab.isSlab(stack)) return true;
        }
        return false;
    }
}
