package com.github.tartaricacid.touhoulittlemaid.registry;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityBroom;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityChair;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityFairy;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityPowerPoint;
import com.github.tartaricacid.touhoulittlemaid.entity.EntitySit;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityTombstone;
import com.github.tartaricacid.touhoulittlemaid.entity.projectile.EntityThrowPowerPoint;
import com.github.tartaricacid.touhoulittlemaid.entity.projectile.MaidFishingHook;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.registry.EntityEntry;
import net.minecraftforge.fml.common.registry.EntityEntryBuilder;

import java.util.List;

/**
 * 实体注册（1.12.2 形状）。
 *
 * <p>26.1 用 {@code DeferredRegister<EntityType<?>>} + {@code EntityType.Builder}；
 * 1.12.2 走 {@code RegistryEvent.Register<EntityEntry>} + {@link EntityEntryBuilder}。
 * 这里同样<b>不写死数字注册 ID</b>（{@code id(rl, 0)} 由 Forge 分配网络 id），
 * 与 v11「注册计划不用数字 ID」的策略一致。
 *
 * <p>{@code name} 用 {@code touhou_little_maid.maid}，对应本地化键
 * {@code entity.touhou_little_maid.maid.name}。
 */
public final class MaidEntities {

    public static final ResourceLocation ID =
            new ResourceLocation(TouhouLittleMaid.MOD_ID, "maid");

    public static final EntityEntry MAID = EntityEntryBuilder.<EntityMaid>create()
            .entity(EntityMaid.class)
            .id(ID, 0)
            .name(TouhouLittleMaid.MOD_ID + ".maid")
            .tracker(64, 3, true)
            .build();

    /**
     * P 点实体（对齐 26.1 {@code entity/item/EntityPowerPoint}）。
     *
     * <p>跟踪范围 6 格、每 20 tick 更新一次 —— 与上游
     * {@code sized(0.5,0.5).clientTrackingRange(6).updateInterval(20)} 一致。
     * 这个实体数量可能很大（一只僵尸炸出 2~3 个），更新间隔必须放宽，
     * 否则刷怪塔一开就会把带宽吃满。
     */
    public static final EntityEntry POWER_POINT = EntityEntryBuilder.<EntityPowerPoint>create()
            .entity(EntityPowerPoint.class)
            .id(new ResourceLocation(TouhouLittleMaid.MOD_ID, "power_point"), 1)
            .name(TouhouLittleMaid.MOD_ID + ".power_point")
            .tracker(6, 20, true)
            .build();

    /**
     * 坐垫实体（对齐 26.1 {@code entity/item/EntitySit}）。
     *
     * <p>上游 {@code sized(0.5, 0.1).clientTrackingRange(10)}。这里跟踪范围取 10 格：
     * 坐垫只在方块上方存在几秒，范围再大纯属浪费带宽。
     */
    public static final EntityEntry SIT = EntityEntryBuilder.<EntitySit>create()
            .entity(EntitySit.class)
            .id(new ResourceLocation(TouhouLittleMaid.MOD_ID, "sit"), 2)
            .name(TouhouLittleMaid.MOD_ID + ".sit")
            .tracker(10, 20, false)
            .build();

    /**
     * 女仆妖精（对齐 26.1 {@code EntityFairy}）。
     *
     * <p>飞行敌对怪物，跟踪范围 64、每 3 tick 更新（沿用 MAID 的常规怪物参数）。
     * 死亡掉 P 点由 {@code MaidAltarEvents} 的通用 IMob 机制覆盖。
     */
    public static final EntityEntry FAIRY = EntityEntryBuilder.<EntityFairy>create()
            .entity(EntityFairy.class)
            .id(new ResourceLocation(TouhouLittleMaid.MOD_ID, "fairy"), 3)
            .name(TouhouLittleMaid.MOD_ID + ".fairy")
            .tracker(64, 3, true)
            .build();

    /**
     * 魔理沙的扫帚（对齐 26.1 {@code entity/item/EntityBroom}）。
     *
     * <p>跟踪范围 10、每 3 tick 更新 —— 与上游
     * {@code sized(1.375,0.5625).clientTrackingRange(10)} 一致。飞行载具的位置
     * 变化快，更新间隔不能像 P 点那样放到 20 tick，否则第三人称看会明显拖影。
     */
    public static final EntityEntry BROOM = EntityEntryBuilder.<EntityBroom>create()
            .entity(EntityBroom.class)
            .id(new ResourceLocation(TouhouLittleMaid.MOD_ID, "broom"), 4)
            .name(TouhouLittleMaid.MOD_ID + ".broom")
            .tracker(10, 3, true)
            .build();

    /**
     * 椅子 / 坐垫（v142，对齐 26.1 {@code entity/item/EntityChair}）。
     *
     * <p>跟踪范围 10、每 10 tick 更新 —— 椅子是静止放置物，位置几乎不变，
     * 更新间隔放宽一半也不会有拖影；跟踪范围与上游 {@code clientTrackingRange(10)} 一致。
     * 第三个参数 {@code sendVelocityUpdates} 取 {@code false}：椅子没有速度，
     * 发速度包纯属浪费带宽（与 {@link #SIT} 同理）。
     */
    public static final EntityEntry CHAIR = EntityEntryBuilder.<EntityChair>create()
            .entity(EntityChair.class)
            .id(new ResourceLocation(TouhouLittleMaid.MOD_ID, "chair"), 5)
            .name(TouhouLittleMaid.MOD_ID + ".chair")
            .tracker(10, 10, false)
            .build();

    /**
     * 投掷 P 点（对齐 26.1 {@code EntityThrowPowerPoint}）。
     *
     * <p><b>build180 修「扔出后有延迟」</b>：上游是
     * {@code clientTrackingRange(4).updateInterval(10)}，靠 26.1 的渲染状态插值
     * 缓存把 10 tick 一次的位置更新抹平；1.12.2 没有这套插值，直接用 (4,10)
     * 的后果是客户端每 0.5 秒才收到一次位置 —— 投掷物初速 0.7 格/tick，
     * 10 tick 飞 7 格早已超出 4 格跟踪范围，玩家看到的是「右键后没动静、落地
     * 才突然出现」的延迟感。改为范围 16、每 tick 同步，用同步频率补偿缺失的
     * 插值，飞行轨迹连续，消除延迟观感。跟踪范围同时放宽以免高速飞出被剔除。
     */
    public static final EntityEntry THROW_POWER_POINT = EntityEntryBuilder.<EntityThrowPowerPoint>create()
            .entity(EntityThrowPowerPoint.class)
            .id(new ResourceLocation(TouhouLittleMaid.MOD_ID, "throw_power_point"), 6)
            .name(TouhouLittleMaid.MOD_ID + ".throw_power_point")
            .tracker(16, 1, true)
            .build();

    /** build176：御币弹幕投射物（对齐上游 EntityDanmaku），替代箭矢。 */
    public static final EntityEntry DANMAKU = EntityEntryBuilder.<com.github.tartaricacid.touhoulittlemaid.entity.projectile.EntityDanmaku>create()
            .entity(com.github.tartaricacid.touhoulittlemaid.entity.projectile.EntityDanmaku.class)
            .id(new ResourceLocation(TouhouLittleMaid.MOD_ID, "danmaku"), 7)
            .name(TouhouLittleMaid.MOD_ID + ".danmaku")
            .tracker(4, 10, true)
            .build();

    /** build212：女仆专属钓鱼浮漂；位置每 tick 同步，客户端据此绘制鱼线与浮漂。 */
    public static final EntityEntry FISHING_HOOK = EntityEntryBuilder.<MaidFishingHook>create()
            .entity(MaidFishingHook.class)
            .id(new ResourceLocation(TouhouLittleMaid.MOD_ID, "fishing_hook"), 8)
            .name(TouhouLittleMaid.MOD_ID + ".fishing_hook")
            .tracker(16, 1, true)
            .build();

    /**
     * 女仆墓碑（对齐 26.1 {@code entity/item/EntityTombstone}）。
     * 上游 {@code sized(0.8, 1.2).clientTrackingRange(10)}，静态放置物无需速度同步。
     */
    public static final EntityEntry TOMBSTONE = EntityEntryBuilder.<EntityTombstone>create()
            .entity(EntityTombstone.class)
            .id(new ResourceLocation(TouhouLittleMaid.MOD_ID, "tombstone"), 9)
            .name(TouhouLittleMaid.MOD_ID + ".tombstone")
            .tracker(10, 10, false)
            .build();

    /** 全部实体，顺序即注册顺序。 */
    public static final List<EntityEntry> ALL = List.of(MAID, POWER_POINT, SIT, FAIRY, BROOM, CHAIR,
            THROW_POWER_POINT, DANMAKU, FISHING_HOOK, TOMBSTONE);

    private MaidEntities() {}
}
