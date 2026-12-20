package com.github.tartaricacid.touhoulittlemaid.event;

import com.github.tartaricacid.touhoulittlemaid.advancements.MaidAchievements;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityFairy;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.EntitySlime;
import net.minecraft.entity.boss.EntityWither;
import net.minecraft.entity.boss.EntityDragon;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * <b>成就事件监听器</b> —— 处理需要全局事件才能捕获的成就：
 * 女仆击杀生物（含计数型 kill_100 / kill_slime_300 / Boss / 妖精）。
 *
 * <p>为什么不埋在 {@code EntityMaid} 里：1.12.2 的击杀判定发生在被击杀实体的
 * {@code onDeath}，攻击方（女仆）拿不到"是否真的死了"的可靠信号。用 Forge 的
 * {@link LivingDeathEvent} + {@code DamageSource#getImmediateSource()} 判定元凶，
 * 是唯一能同时拿到"击杀者 / 被击杀者 / 主人"三方的干净位置。
 *
 * <p>计数存在主人的持久化 NBT（随存档走，重启不丢），达到阈值时触发对应成就。
 */
public final class MaidAchievementEvents {

    /** 玩家持久化 NBT 里的击杀计数键。 */
    private static final String TAG_STATS = "TLMAchievementStats";
    private static final String TAG_MAID_KILLS = "MaidKills";
    private static final String TAG_MAID_SLIME_KILLS = "MaidSlimeKills";

    /** 与上游成就阈值一致。 */
    private static final int KILL_100 = 100;
    private static final int KILL_SLIME_300 = 300;

    @SubscribeEvent
    public void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntityLiving().world.isRemote) return;

        Entity immediate = event.getSource().getImmediateSource();
        if (!(immediate instanceof EntityMaid maid)) return;

        EntityLivingBase victim = event.getEntityLiving();
        EntityPlayer owner = maid.getOwner() instanceof EntityPlayer p ? p : null;
        if (owner == null) return;

        // 每次女仆击杀都记
        MaidAchievements.trigger(owner, MaidAchievements.MAID_KILL_MOB);
        int kills = increment(owner, TAG_MAID_KILLS);
        if (kills >= KILL_100) {
            MaidAchievements.trigger(owner, MaidAchievements.KILL_100);
        }

        // 史莱姆 / 岩浆怪（EntityMagmaCube extends EntitySlime）
        if (victim instanceof EntitySlime) {
            int slimeKills = increment(owner, TAG_MAID_SLIME_KILLS);
            if (slimeKills >= KILL_SLIME_300) {
                MaidAchievements.trigger(owner, MaidAchievements.KILL_SLIME_300);
            }
        }

        // Boss 与妖精
        if (victim instanceof EntityWither) {
            MaidAchievements.trigger(owner, MaidAchievements.KILL_WITHER);
        } else if (victim instanceof EntityDragon) {
            MaidAchievements.trigger(owner, MaidAchievements.KILL_DRAGON);
        } else if (victim instanceof EntityFairy) {
            MaidAchievements.trigger(owner, MaidAchievements.KILL_MAID_FAIRY);
        }
    }

    /**
     * 合成成就：御币 / 坐垫（对齐上游 craft_gohei / craft_chair 两个 base 根成就）。
     * 1.12.2 没有 recipe_crafted criterion，用 Forge 的 ItemCraftedEvent 等价捕获。
     */
    @SubscribeEvent
    public void onItemCrafted(PlayerEvent.ItemCraftedEvent event) {
        if (event.player == null || event.player.world == null || event.player.world.isRemote) return;
        net.minecraft.item.ItemStack result = event.crafting;
        if (result.isEmpty() || result.getItem().getRegistryName() == null) return;
        String id = result.getItem().getRegistryName().toString();
        if ("touhou_little_maid:hakurei_gohei".equals(id)
                || "touhou_little_maid:sanae_gohei".equals(id)) {
            MaidAchievements.trigger(event.player, MaidAchievements.CRAFT_GOHEI);
        } else if ("touhou_little_maid:chair".equals(id)) {
            MaidAchievements.trigger(event.player, MaidAchievements.CRAFT_CHAIR);
        }
    }

    /** 递增玩家持久化计数，返回递增后的值。 */
    private static int increment(EntityPlayer player, String key) {
        NBTTagCompound data = player.getEntityData();
        NBTTagCompound persisted = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        NBTTagCompound stats = persisted.getCompoundTag(TAG_STATS);
        int value = stats.getInteger(key) + 1;
        stats.setInteger(key, value);
        persisted.setTag(TAG_STATS, stats);
        data.setTag(EntityPlayer.PERSISTED_NBT_TAG, persisted);
        return value;
    }
}
