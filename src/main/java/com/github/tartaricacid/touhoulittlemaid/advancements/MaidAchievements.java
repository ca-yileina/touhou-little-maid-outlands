package com.github.tartaricacid.touhoulittlemaid.advancements;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import java.util.UUID;

/**
 * <b>成就触发门面</b> —— 业务代码只需调用 {@link #trigger} / {@link #triggerForOwner}，
 * 不必关心 criterion trigger 的内部结构。
 *
 * <p>事件名常量逐条对齐上游 26.1 {@code advancements/maid/TriggerType} 与
 * {@code InitTrigger}，保证 54 个成就的 JSON 里 {@code "event": "xxx"} 都能命中。
 *
 * <p><b>服务端上下文约束</b>：成就只能授予服务端玩家（{@link EntityPlayerMP}）。
 * 客户端调用会被 {@link MaidEventTrigger#trigger} 直接忽略，因此埋点可以无脑调用，
 * 无需在每个调用点写 isRemote 判断（但为省开销，工具类自己做一层判断）。
 */
public final class MaidAchievements {

    // ---- 基础 ----
    public static final String BUILD_ALTAR = "build_altar";
    public static final String TAMED_MAID = "tamed_maid";
    public static final String PICKUP_POWER_POINT = "pickup_power_point";
    public static final String CHANGE_MAID_MODEL = "change_maid_model";
    public static final String CHANGE_MAID_SOUND = "change_maid_sound";
    public static final String CHANGE_CHAIR_MODEL = "change_chair_model";

    // ---- 女仆基础 ----
    public static final String SWITCH_TASK = "switch_task";
    public static final String SWITCH_SCHEDULE = "switch_schedule";
    public static final String MAID_BACKPACK = "maid_backpack";
    public static final String MAID_FARM = "maid_farm";
    public static final String MAID_FEED_ANIMAL = "maid_feed_animal";
    public static final String MAID_FEED_PLAYER = "maid_feed_player";
    public static final String MAID_KILL_MOB = "maid_kill_mob";
    public static final String MAID_FISHING = "maid_fishing";
    public static final String PICKUP_MAID = "pickup_maid";
    public static final String TAKE_MAID_XP = "take_maid_xp";
    public static final String CLEAR_MAID_EFFECTS = "clear_maid_effects";
    public static final String USE_PROTECT_BAUBLE = "use_protect_bauble";
    public static final String USE_NIMBLE_FABRIC = "use_nimble_fabric";
    public static final String USE_ITEM_MAGNET_BAUBLE = "use_item_magnet_bauble";
    public static final String USE_UNDEAD_BAUBLE = "use_undead_bauble";
    public static final String USE_WIRELESS_IO = "use_wireless_io";
    public static final String PHOTO_MAID = "photo_maid";
    public static final String CHISEL_STATUE = "chisel_statue";
    public static final String SHRINE_REBORN_MAID = "shrine_reborn_maid";
    public static final String USE_SERVANT_BELL = "use_servant_bell";
    public static final String USE_TRUMPET = "use_trumpet";
    public static final String USE_RED_FOX_SCROLL = "use_red_fox_scroll";
    public static final String USE_WHITE_FOX_SCROLL = "use_white_fox_scroll";

    // ---- 好感度 ----
    public static final String FAVORABILITY_INCREASED = "favorability_increased";
    public static final String FAVORABILITY_INCREASED_MAX = "favorability_increased_max";
    public static final String MAID_SIT_JOY = "maid_sit_joy";
    public static final String MAID_PICNIC_EAT = "maid_picnic_eat";
    public static final String WIN_GOMOKU = "win_gomoku";
    public static final String WIN_CCHESS = "win_cchess";
    public static final String WIN_WCHESS = "win_wchess";
    public static final String MAID_SLEEP = "maid_sleep";

    // ---- 挑战 ----
    public static final String ANY_EQUIPMENT = "any_equipment";
    public static final String EAT_ENCHANTED_GOLDEN_APPLE = "eat_enchanted_golden_apple";
    public static final String ALL_NETHERITE_EQUIPMENT = "all_netherite_equipment";
    public static final String LIGHTNING_BOLT = "lightning_bolt";
    public static final String MAID_100_HEALTHY = "maid_100_healthy";
    public static final String KILL_100 = "kill_100";
    public static final String KILL_SLIME_300 = "kill_slime_300";
    public static final String MAID_FISHING_ENCHANTED_BOOK = "maid_fishing_enchanted_book";
    public static final String TAMED_MAID_FROM_STRUCTURE = "tamed_maid_from_structure";
    public static final String KILL_WITHER = "kill_wither";
    public static final String KILL_DRAGON = "kill_dragon";

    // ---- 本地额外（P 点拾取等，无对应上游 lang 的跳过） ----
    public static final String PICKUP_GARAGE_KIT = "pickup_garage_kit";
    public static final String REBORN_MAID = "reborn_maid";

    // ---- 上游非 maid_event 成就转成的事件名（合成/击杀妖精等） ----
    public static final String CRAFT_GOHEI = "craft_gohei";
    public static final String CRAFT_CHAIR = "craft_chair";
    public static final String KILL_MAID_FAIRY = "kill_maid_fairy";

    private MaidAchievements() {}

    /** 直接对服务端玩家触发一个事件。客户端/空玩家安全忽略。 */
    public static void trigger(EntityPlayer player, String eventName) {
        if (player instanceof EntityPlayerMP mp) {
            MaidEventTrigger.INSTANCE.trigger(mp, eventName);
        }
    }

    /**
     * 对女仆的主人触发一个事件。主人必须在线且在同一世界（按 UUID 精确匹配），
     * 避免多人服里张冠李戴。找不到主人时安全忽略。
     */
    public static void triggerForOwner(EntityMaid maid, String eventName) {
        if (maid == null || maid.world == null || maid.world.isRemote) return;
        EntityLivingBase owner = maid.getOwner();
        UUID ownerId = owner != null ? owner.getUniqueID() : maid.getOwnerId();
        if (ownerId == null) return;

        MinecraftServer server = maid.getServer();
        if (server == null) return;
        EntityPlayerMP mp = server.getPlayerList().getPlayerByUUID(ownerId);
        if (mp != null) MaidEventTrigger.INSTANCE.trigger(mp, eventName);
    }
}
