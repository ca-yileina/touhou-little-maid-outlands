package com.github.tartaricacid.touhoulittlemaid.sound;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import net.minecraft.util.ResourceLocation;

/**
 * <b>女仆语音事件表</b> —— 对齐 26.1 {@code init/InitSounds.java} 的 44 个 SoundEvent。
 *
 * <p>上游 1.21 用 {@code DeferredRegister<SoundEvent>} 注册 {@code maid.mode.idle} 这类
 * 固定 id，音频本体由客户端 {@code CustomSoundLoader} 按「语音包 id + 事件」动态换成
 * 真实 ogg。1.12.2 的 {@code SoundRegistry} 只认 {@code sounds.json} 里静态声明的键，
 * 因此移植时把「语音包」这一维直接编进键名：
 *
 * <pre>
 *   sounds.json 键                                 实际 ogg
 *   maid.mode.idle                    -> maid/empty                       (静音占位)
 *   maid.mode.idle.littlemaid_peco    -> littlemaid_peco/maid/mode/idle1..78
 *   maid.mode.idle.touhou_little_maid -> touhou_little_maid/maid/mode/idle1..39
 * </pre>
 *
 * <p>播放时用 {@link #resolve(String, String)} 把「事件 + 当前语音包」拼成真实
 * {@link ResourceLocation}。键不存在时 {@code SoundHandler} 静默丢弃，不会抛异常，
 * 所以未知语音包只会静音，不会崩客户端。
 *
 * <p>键名与 ogg 的对应关系由 {@code tools/port_sound_pack.py} 生成，两边必须同步改。
 */
public final class MaidSounds {

    // ---- 事件键：v31 起全部委托 MaidSoundCatalog，避免与命令/GUI 两处漂移 ----
    // 目录类是零 MC 依赖的单一来源；这里保留字段名是为了不改动所有既有调用点。
    public static final String MODE_IDLE = MaidSoundCatalog.MODE_IDLE;
    public static final String MODE_ATTACK = MaidSoundCatalog.MODE_ATTACK;
    public static final String MODE_RANGE_ATTACK = MaidSoundCatalog.MODE_RANGE_ATTACK;
    public static final String MODE_DANMAKU_ATTACK = MaidSoundCatalog.MODE_DANMAKU_ATTACK;
    public static final String MODE_FARM = MaidSoundCatalog.MODE_FARM;
    public static final String MODE_FEED = MaidSoundCatalog.MODE_FEED;
    public static final String MODE_SHEARS = MaidSoundCatalog.MODE_SHEARS;
    public static final String MODE_MILK = MaidSoundCatalog.MODE_MILK;
    public static final String MODE_TORCH = MaidSoundCatalog.MODE_TORCH;
    public static final String MODE_FEED_ANIMAL = MaidSoundCatalog.MODE_FEED_ANIMAL;
    public static final String MODE_EXTINGUISHING = MaidSoundCatalog.MODE_EXTINGUISHING;
    public static final String MODE_SNOW = MaidSoundCatalog.MODE_SNOW;
    public static final String MODE_BREAK = MaidSoundCatalog.MODE_BREAK;
    public static final String MODE_FURNACE = MaidSoundCatalog.MODE_FURNACE;
    public static final String MODE_BREWING = MaidSoundCatalog.MODE_BREWING;

    public static final String AI_FIND_TARGET = MaidSoundCatalog.AI_FIND_TARGET;
    public static final String AI_HURT = MaidSoundCatalog.AI_HURT;
    public static final String AI_HURT_FIRE = MaidSoundCatalog.AI_HURT_FIRE;
    public static final String AI_HURT_PLAYER = MaidSoundCatalog.AI_HURT_PLAYER;
    public static final String AI_TAMED = MaidSoundCatalog.AI_TAMED;
    public static final String AI_ITEM_GET = MaidSoundCatalog.AI_ITEM_GET;
    public static final String AI_DEATH = MaidSoundCatalog.AI_DEATH;
    public static final String AI_GAME_WIN = MaidSoundCatalog.AI_GAME_WIN;
    public static final String AI_GAME_LOST = MaidSoundCatalog.AI_GAME_LOST;

    public static final String ENV_HOT = MaidSoundCatalog.ENV_HOT;
    public static final String ENV_COLD = MaidSoundCatalog.ENV_COLD;
    public static final String ENV_RAIN = MaidSoundCatalog.ENV_RAIN;
    public static final String ENV_SNOW = MaidSoundCatalog.ENV_SNOW;
    public static final String ENV_MORNING = MaidSoundCatalog.ENV_MORNING;
    public static final String ENV_NIGHT = MaidSoundCatalog.ENV_NIGHT;

    /** 上游内置默认语音包 id（{@code tlm_custom_pack/touhou_little_maid-1.0.0}）。 */
    public static final String DEFAULT_PACK = MaidSoundCatalog.DEFAULT_PACK;

    private MaidSounds() {}

    /** 服务端 / 客户端共用的语音包 id 合法性检查（不校验包是否真的存在）。 */
    public static boolean isValidPackId(String packId) {
        return MaidSoundCatalog.isValidPackId(packId);
    }

    /**
     * 把「事件键 + 语音包」拼成 {@code sounds.json} 里真实存在的 id。
     *
     * <p>返回 {@code null} 表示这一组合没有资源，调用方应直接跳过播放。
     */
    public static ResourceLocation resolve(String baseKey, String packId) {
        if (baseKey == null || !isValidPackId(packId)) {
            return null;
        }
        return new ResourceLocation(TouhouLittleMaid.MOD_ID, baseKey + "." + packId);
    }
}
