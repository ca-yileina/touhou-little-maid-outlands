package com.github.tartaricacid.touhoulittlemaid.event;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.block.TileEntityScarecrow;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityFairy;
import net.minecraft.entity.EnumCreatureType;
import net.minecraft.entity.monster.EntityZombie;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraftforge.event.entity.living.LivingSpawnEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.Event;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.List;

/**
 * <b>女仆妖精自然生成</b> —— 把上游 26.1.2 的两处刷怪注册接成真实功能。
 *
 * <p>此前 {@code EntityFairy} 实体、渲染、生成蛋、P 点掉落都已移植，但全项目
 * 没有任何 {@code addSpawn} / {@code EnumCreatureType} 调用，导致妖精只能通过
 * 生成蛋刷出来 —— 这是典型的「实体有了、生态没接」残废功能。本处理器对齐上游：
 * <ul>
 *   <li>{@code MobSpawnInfoRegistry.addMobSpawnInfo(LevelEvent.PotentialSpawns)}：
 *       只处理 {@code MobCategory.MONSTER}，维度不在黑名单，且当前群系能刷僵尸时，
 *       以权重 {@code MaidFairySpawnProbability}（默认 70，僵尸是 100）追加
 *       {@code SpawnerData(FAIRY, 2, 4)}；概率 {@code <= 0} 直接短路。</li>
 *   <li>{@code EntityFairy.checkFairySpawnRules}：标准怪物生成规则（1.12.2 由原版
 *       在 {@code CheckSpawn} 之前的亮度/难度检查保证）+ 稻草人 POI 范围内抑制。
 *       1.12.2 无 POI 空间索引，改为遍历 {@code world.loadedTileEntityList} 里的
 *       {@link TileEntityScarecrow}，范围对齐上游 {@code ScarecrowRange = 16 * 3}。</li>
 * </ul>
 *
 * <p>配置不塞进 {@code MaidGlobalConfigSpec} 的 7 项全局表（那张表被门禁钉死为
 * GUI 展示项）；对齐上游 {@code MiscConfig} 独立子配置，用 Forge
 * {@code Configuration} 的 {@code worldgen}（刷怪）与 {@code power}（P 点掉落）
 * 两个类别读写，并支持 {@code /tlm config reload}。
 *
 * @upstream 26.1 init/registry/MobSpawnInfoRegistry.java + entity/monster/EntityFairy.java
 */
public final class FairySpawnHandler {

    private static final String CATEGORY = "worldgen";
    private static final String KEY_PROBABILITY = "MaidFairySpawnProbability";
    private static final String KEY_BLACKLIST = "MaidFairyBlacklistDimension";

    /** 妖精 P 点掉落：上游同为 {@code MiscConfig} 下的独立项，这里单独一个类别。 */
    private static final String CATEGORY_POWER = "power";
    private static final String KEY_FAIRY_POWER = "FairyPowerPoint";
    /** 上游 {@code defineInRange("MaidFairyPowerPoint", 0.16, 0, MAX)} → (int)(0.16 × 100) = 16。 */
    private static final float DEFAULT_FAIRY_POWER = 0.16F;

    /** 上游 {@code defineInRange("MaidFairySpawnProbability", 70, 0, MAX)}；僵尸是 100。 */
    private static final int DEFAULT_PROBABILITY = 70;
    /** 上游 {@code SpawnerData(InitEntities.FAIRY.get(), 2, 4)}：min=2，max=4。 */
    private static final int MIN_SPAWN = 2;
    private static final int MAX_SPAWN = 4;
    /** 上游 {@code defineInRange("ScarecrowRange", 16 * 3, 0, MAX)}。 */
    private static final int SCARECROW_RANGE = 16 * 3;
    private static final int SCARECROW_RANGE_SQ = SCARECROW_RANGE * SCARECROW_RANGE;

    /** 上游 {@code MaidFairyBlacklistDimension} 默认值。 */
    private static final String[] DEFAULT_BLACKLIST = {
            "minecraft:the_nether", "minecraft:the_end", "twilightforest:twilight_forest"
    };

    private static int probability = DEFAULT_PROBABILITY;
    private static List<String> blacklist = List.of(DEFAULT_BLACKLIST);

    /** Forge 事件总线按实例注册，构造器必须可访问（本类无状态，仅持有静态配置）。 */
    public FairySpawnHandler() {}

    /**
     * 从 {@link TouhouLittleMaid#CONFIG} 读取刷怪与妖精 P 点配置。
     *
     * <p>在 preInit（CONFIG 就绪后）调用一次，并由 {@code /tlm config reload} 再次调用。
     * 事件回调只读静态字段，不在刷怪热路径上碰磁盘。
     */
    public static void reload() {
        var cfg = TouhouLittleMaid.CONFIG;
        if (cfg == null) return;
        probability = cfg.getInt(KEY_PROBABILITY, CATEGORY, DEFAULT_PROBABILITY, 0, Integer.MAX_VALUE,
                "Maid fairy spawn weight (zombie is 100, enderman is 10). 0 disables natural spawn.");
        blacklist = List.of(cfg.getStringList(KEY_BLACKLIST, CATEGORY, DEFAULT_BLACKLIST,
                "Dimensions where maid fairies never spawn naturally."));

        // 妖精死亡掉落的 P 点：独立 power 类别（对齐上游 MiscConfig.MaidFairyPowerPoint）。
        // 不放进 MaidGlobalConfigSpec 的 7 项表 —— 那张表是 GUI 展示项且被门禁钉死为唯一事实源。
        TouhouLittleMaid.FAIRY_POWER_POINT = cfg.getFloat(KEY_FAIRY_POWER, CATEGORY_POWER,
                DEFAULT_FAIRY_POWER, 0.0F, 5.0F,
                "Power points dropped by a maid fairy on death (×100, baby ×2). "
                        + "Upstream default 0.16 → 16 P.");

        if (cfg.hasChanged()) {
            cfg.save();
        }
    }

    /** 供自检 / 门禁读取当前概率，不暴露可变字段。 */
    public static int currentProbability() {
        return probability;
    }

    /** 供自检 / 门禁读取当前黑名单。 */
    public static List<String> currentBlacklist() {
        return blacklist;
    }

    @SubscribeEvent
    public void onPotentialSpawns(WorldEvent.PotentialSpawns event) {
        if (probability <= 0) return;
        if (event.getType() != EnumCreatureType.MONSTER) return;

        World world = event.getWorld();
        if (world == null || world.isRemote) return;
        if (isDimensionBlacklisted(world)) return;

        List<Biome.SpawnListEntry> list = event.getList();
        // 对齐上游：只有「这里本来就能刷僵尸」时才追加妖精，避免在没有怪物生态的群系凭空刷出。
        boolean canZombieSpawn = false;
        for (Biome.SpawnListEntry entry : list) {
            if (entry.entityClass == EntityZombie.class) {
                canZombieSpawn = true;
                break;
            }
        }
        if (!canZombieSpawn) return;

        list.add(new Biome.SpawnListEntry(EntityFairy.class, probability, MIN_SPAWN, MAX_SPAWN));
    }

    @SubscribeEvent
    public void onCheckSpawn(LivingSpawnEvent.CheckSpawn event) {
        if (!(event.getEntityLiving() instanceof EntityFairy)) return;
        World world = event.getWorld();
        if (world == null || world.isRemote) return;
        if (hasScarecrowNear(world, event.getX(), event.getY(), event.getZ())) {
            event.setResult(Event.Result.DENY);
        }
    }

    /** 对齐上游 {@code dimensionIsOkay} 取反：维度名归一化后是否命中黑名单。 */
    static boolean isDimensionBlacklisted(World world) {
        net.minecraft.world.DimensionType type = world.provider.getDimensionType();
        if (type == null || type.getName() == null) return false;
        String name = normalize(type.getName());
        for (String entry : blacklist) {
            if (entry != null && name.equals(normalize(entry))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 维度名归一化：上游用资源键 {@code minecraft:the_nether}，1.12.2 的
     * {@code DimensionType#getName()} 返回 {@code nether}；去掉命名空间与
     * {@code the_} 前缀后对齐。
     */
    static String normalize(String id) {
        String s = id.substring(id.indexOf(':') + 1);
        return s.startsWith("the_") ? s.substring(4) : s;
    }

    /** 1.12.2 无 POI，遍历已加载 TileEntity 判断稻草人是否在抑制范围内（平方距离，不开根）。 */
    private static boolean hasScarecrowNear(World world, float x, float y, float z) {
        for (TileEntity te : world.loadedTileEntityList) {
            if (te instanceof TileEntityScarecrow && !te.isInvalid()) {
                net.minecraft.util.math.BlockPos p = te.getPos();
                double dx = p.getX() + 0.5D - x;
                double dy = p.getY() + 0.5D - y;
                double dz = p.getZ() + 0.5D - z;
                if (dx * dx + dy * dy + dz * dz <= SCARECROW_RANGE_SQ) {
                    return true;
                }
            }
        }
        return false;
    }
}
