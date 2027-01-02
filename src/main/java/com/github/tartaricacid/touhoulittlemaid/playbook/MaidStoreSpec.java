package com.github.tartaricacid.touhoulittlemaid.playbook;

/**
 * <b>女仆收纳玩法的「规格 / 常量」单一来源</b>（零 MC 依赖，可直接单测）。
 *
 * <p>26.1 上游把女仆塞进 {@code DataComponent MAID_INFO}，本版 1.12.2 用
 * {@link net.minecraft.nbt.NBTTagCompound}。这里只放<strong>键名与数值约定</strong>，
 * 不碰任何 MC 类型，好让 {@code DomainSelfTest} 验证「相机 / 照片 / 胶片 / 祭坛」
 * 四端用的是同一套键、不会各自漂移。
 *
 * <p>历史包袱：v21 的 {@code ItemSmartSlab} 用的是 {@link #TAG_LEGACY_STORED}
 * （{@code StoredMaid}）键。它已经验证可用、不能破坏老存档，所以收纳助手
 * <b>写新键、读两键</b>：新物品一律写 {@link #TAG_MAID_INFO}，读取时兼容老键。
 *
 * <p>{@link #TAG_MAID_INFO} 特意取名为 {@code MaidInfo}：上游组件名是
 * {@code MAID_INFO}，且祭坛 {@code MaidAltarEvents#spawnMaid} 早已硬编码读这个键
 * （只是当时「film 还没接相机」拿不到数据）。沿用它能让相机拍出的胶片
 * <b>直接被既有祭坛复活链路消费</b>，不必改祭坛的读取约定。
 */
public final class MaidStoreSpec {

    private MaidStoreSpec() {}

    /** 主收纳键：存女仆完整实体 NBT。对齐上游 MAID_INFO + 祭坛既有读取。 */
    public static final String TAG_MAID_INFO = "MaidInfo";
    /** 老石板 {@code ItemSmartSlab} 的收纳键，仅读取兼容，不再新写。 */
    public static final String TAG_LEGACY_STORED = "StoredMaid";
    /** 女仆显示名（tooltip 用，省得为显示名字反序列化整个实体）。 */
    public static final String TAG_MAID_NAME = "MaidName";

    /** 上游 {@code saveMaid} 写 NBT 前会关掉 home 模式，避免放出后传送回旧岗位。 */
    public static final boolean DISABLE_HOME_ON_STORE = true;

    /**
     * 「胶片化」时要剔除的<b>临时状态键</b>（对齐上游
     * {@code MaidItemStorageHelper.sanitizeFilmMaidData}）。
     *
     * <p>女仆死亡时这些字段处在「正在死」的中间态：位置在死亡点、血量 0、
     * 有受伤/死亡计时、UUID 指向已不存在的实体。带进胶片再复活会得到一个
     * 状态错乱的女仆。保留的则是「身份与财产」：TLMData（好感度/任务/模型）、
     * 背包、装备、OwnerUUID、CustomName、MaidConfig 等。
     *
     * <p>1.12.2 键名与上游 1.20+ 不同，这里按本版 {@code writeToNBT} 实际写出的键列；
     * 多列几个无害键不会误删数据，少列才会漏。血量不在此列 —— 由
     * {@code MaidStore.spawn} 统一兜底 {@code Health<=0 → 满血}，照片（非死亡）也受益。
     */
    public static final String[] STRIP_ON_FILM = {
            "Pos", "Motion", "Rotation", "FallDistance", "Fire", "Air",
            "OnGround", "Dimension", "HurtTime", "DeathTime", "HurtByTimestamp",
            "UUIDMost", "UUIDLeast", "Leash", "Passengers", "Portal", "SleepingX",
            "SleepingY", "SleepingZ"
    };

    /**
     * 从备份导出的照片放出时剔除的会话状态。保留主人、外观、库存、血量以及持久任务 /
     * 岗位设置；位置、速度和战斗 / 传送门中间态不能带到新的世界位置。
     */
    public static final String[] STRIP_ON_BACKUP_RESTORE = {
            "Pos", "Motion", "Rotation", "FallDistance", "Fire", "Air",
            "OnGround", "Dimension", "HurtTime", "DeathTime", "HurtByTimestamp",
            "UUIDMost", "UUIDLeast", "Leash", "Passengers", "Portal", "PortalCooldown",
            "SleepingX", "SleepingY", "SleepingZ", "HurtBy", "AttackTime"
    };

    /** 判断某 NBT 键是否应在胶片化时剔除。零依赖，供单测逐键验证。 */
    public static boolean shouldStrip(String key) {
        if (key == null) return false;
        for (String k : STRIP_ON_FILM) {
            if (k.equals(key)) return true;
        }
        return false;
    }

    // --- 玩法数值（对齐上游 26.1） ---

    /** 相机射线找女仆的最远距离（上游 ItemCamera.SEARCH_DISTANCE = 24）。 */
    public static final int CAMERA_RANGE = 24;
    /** 相机耐久（上游 durability(50)）。 */
    public static final int CAMERA_MAX_DAMAGE = 50;
    /** 相机 / 照片放出后的冷却 tick（上游 addCooldown(..., 20)）。 */
    public static final int STORE_COOLDOWN_TICKS = 20;
    /** 放出女仆时的爆炸粒子数（与 ItemSmartSlab.spawnEffect 对齐）。 */
    public static final int SPAWN_PARTICLE_COUNT = 12;
    /** 替身地藏赋予的无敌默认值（普通女仆 = false）。 */
    public static final boolean DEFAULT_INVULNERABLE = false;

    /** 三个键互不相同的自检辅助（供单测调用，避免手抄常量拼错）。 */
    public static boolean keysDistinct() {
        return !TAG_MAID_INFO.equals(TAG_LEGACY_STORED)
                && !TAG_MAID_INFO.equals(TAG_MAID_NAME)
                && !TAG_LEGACY_STORED.equals(TAG_MAID_NAME);
    }
}
