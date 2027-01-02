package com.github.tartaricacid.touhoulittlemaid;

import com.github.tartaricacid.touhoulittlemaid.ai.MaidBrainEngine;
import com.github.tartaricacid.touhoulittlemaid.api.LittleMaidAPI;
import com.github.tartaricacid.touhoulittlemaid.bridge.FlatteningBridge;
import com.github.tartaricacid.touhoulittlemaid.command.CommandMaidSkin;
import com.github.tartaricacid.touhoulittlemaid.entity.task.MaidTaskExecutors;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiHandler;
import com.github.tartaricacid.touhoulittlemaid.internal.LittleMaidAPIImpl;
import com.github.tartaricacid.touhoulittlemaid.model.MaidModelSpec;
import com.github.tartaricacid.touhoulittlemaid.network.MaidSkinNetwork;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidGlobalConfigSpec;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidPlaybook;
import com.github.tartaricacid.touhoulittlemaid.proxy.CommonProxy;
import com.github.tartaricacid.touhoulittlemaid.registry.MaidRegistries;
import com.github.tartaricacid.touhoulittlemaid.runtime.MaidRuntimeSelfTest;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackManager;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackSource;
import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.common.config.Property;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.Mod.EventHandler;
import net.minecraftforge.fml.common.Mod.Instance;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPostInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * 车万女仆 1.12.2 / <b>Outlands</b> —— 现代 Java 重写版主类。
 *
 * <p><b>玩法来源</b>：{@code TouhouLittleMaid/TouhouLittleMaid-26.1} 的真实源码
 * （本地参考副本 {@code tlm-26.1-reference/}，由 {@code tools/fetch_261_reference.py}
 * 拉取 1522 个 Java 文件）。老 1.12.2 项目只用于核对 Forge API 形状，
 * <b>不再作为玩法来源</b>。工程内的 {@code playbook/} 包由
 * {@code tools/gen_261_playbook.py} 直接从 26.1 源码生成，启动时自检一致性。
 *
 * <p><b>为什么这里还是 {@code net.minecraftforge.*}</b>：Outlands 是
 * 1.12.2 Forge/Cleanroom fork，重构的是加载器与工具链，类库层仍是
 * {@code @Mod} / {@code RegistryEvent} / Entity / Item / TileEntity。
 * 抛弃的是 Java 8、ForgeGradle、JCenter、proxy 双份与历史兼容包袱，
 * 不是类名本身。不借 26.1 的 DeferredRegister / Brain / DataComponent /
 * Codec / net.neoforged.* —— 这些在 1.12.2 必须由 FSM、NBTTagCompound、
 * Capability、EntityAITasks 等价重写。
 *
 * <p><b>状态</b>：P1 地基 + P2 玩法蓝本已落地并通过编译、JUnit 与
 * headless server 生命周期验证；实体/AI/GUI/网络/渲染等具体实现仍待逐项移植。
 */
@Mod(
        modid = TouhouLittleMaid.MOD_ID,
        name = TouhouLittleMaid.NAME,
        version = TouhouLittleMaid.VERSION,
        useMetadata = true,
        acceptedMinecraftVersions = "[1.12.2]",
        // SauriaLib 提供 software.bernie.geckolib3.*（compileOnly，不打包进本 jar）。
        // 缺它时 EntityMaid 会在 preInit 注册网络包阶段抛 NoClassDefFoundError，
        // 声明硬依赖后 FML 会给出明确的 MissingModsException 而非隐晦崩溃。
        dependencies = "required-after:geckolib3;"
)
public final class TouhouLittleMaid {

    public static final String MOD_ID = "touhou_little_maid";
    public static final String NAME = "Touhou Little Maid";
    public static final String VERSION = "2.0.0-outlands";

    /** 现代 Java：record 承载不可变元数据，替代旧项目散落的 static final 常量串。 */
    public record ModMeta(String id, String name, String version, int mappingVersion) {}

    public static final ModMeta META = new ModMeta(MOD_ID, NAME, VERSION, 39);
    public static final Logger LOGGER = LogManager.getLogger(NAME);

    @Instance(MOD_ID)
    public static TouhouLittleMaid INSTANCE;

    /**
     * <b>运行时皮肤包系统</b>（对齐 26.1 {@code client/download/*} 全链路）。
     * 服务端与客户端共用同一实例：服务端校验 modelId / 执行命令，
     * 客户端额外绑定动态贴图。零 MC 依赖的核心在 {@code skin/} 包。
     */
    public static SkinPackManager SKINS;

    /** 服务端下发的皮肤包 ZIP 直链（对齐 {@code ServerConfig.CLIENT_PACK_DOWNLOAD_URLS}）。 */
    public static List<String> SERVER_PACK_URLS = List.of();

    /**
     * <b>配置持久层</b>：{@code config/touhou_little_maid.cfg} 的句柄。
     *
     * <p>此前它是 {@code onPreInit} 的局部变量，读完就丢 —— 于是「改配置」只能靠
     * 手动编辑文件再重启。{@code /tlm config set} 与全局配置 GUI 都需要
     * 「校验 → 写 Property → 落盘 → 回读静态字段」这条链，句柄必须活到运行期。
     *
     * <p>只在服务端主线程（命令）与客户端主线程（GUI）使用，不跨线程。
     */
    public static Configuration CONFIG;

    /** 是否允许换肤（对齐 {@code MaidConfig.MAID_CHANGE_MODEL}，默认 true）。 */
    public static boolean ALLOW_MODEL_CHANGE = true;

    /**
     * 开局是否赠送魂符（对齐 26.1 {@code MiscConfig.GIVE_SMART_SLAB}，默认 true）。
     * 上游通过隐藏进度 + 战利品表发放，1.12.2 改成「首次登录给一次」，
     * 语义相同：每个玩家、每个存档只给一次。
     */
    public static boolean GIVE_SMART_SLAB = true;

    /**
     * 首次登录是否赠送《记忆中的幻想乡》手册（对齐大佬版 GIVE_PATCHOULI_BOOK）。
     * 仅装了 Patchouli 时生效；build244 从写死 true 改为可配置。
     */
    public static boolean GIVE_PATCHOULI_BOOK = true;

    /**
     * 女仆五子棋是否仅限主人（对齐大佬版 MaidGomokuOwnerLimit，默认 true）。
     * 关闭后任何人都能与女仆对弈。
     */
    public static boolean MAID_GOMOKU_OWNER_LIMIT = true;

    /**
     * 敌对生物死亡是否掉落 P 点（祭坛的「燃料」）。
     *
     * <p>对齐上游：只有 {@code EntityFairy} 实现 {@code IHasPowerPoint}，只有妖精掉
     * P 点。妖精已接入主世界自然生成（FairySpawnHandler），生态有稳定来源。
     * 原版 {@code IMob} 概率掉落是本地兼容项，<b>默认关闭</b>；想更快攒能量可手动开启。
     */
    public static boolean POWER_FROM_VANILLA_MOBS = false;

    /** 敌对生物掉 P 点的概率（0~1）。默认 0.35，避免刷怪塔把祭坛成本压到零。 */
    public static float POWER_MOB_CHANCE = 0.35F;

    /** 每点最大生命折算的 P 点。仅用于可选的原版 IMob 掉落兼容项。 */
    public static float POWER_PER_MOB_HEALTH = 0.8F;

    /**
     * 表情气泡总开关（对齐 26.1 {@code MaidConfig.ENABLE_EMOJI}）。默认开。
     */
    public static boolean ENABLE_EMOTE = true;

    /**
     * 表情气泡检查间隔 tick（对齐 26.1 {@code MaidConfig.EMOJI_CHECK_RATE}）。默认 200 tick（10 秒）。
     */
    public static int EMOJI_CHECK_RATE = 200;

    /** r61：已加载女仆的自动备份间隔（秒），由存档写入线程异步落盘。 */
    public static int MAID_BACKUP_INTERVAL_SECONDS = 180;

    /** r61：每只女仆最多保留的备份份数，超过后清理最旧文件。 */
    public static int MAID_BACKUP_MAX_COUNT = 3;

    /**
     * 符号表情相对颜文字的权重（对齐 26.1 {@code MaidConfig.IMAGE_EMOJI_WEIGHT}）。
     * 颜文字权重固定 100，符号表情按此值占比。默认 50（符号:颜文字 = 1:2）。
     */
    public static int EMOJI_SYMBOL_WEIGHT = 50;

    /**
     * 妖精死亡掉落的 P 点数（对齐上游 {@code MiscConfig.MaidFairyPowerPoint}，默认 0.16）。
     *
     * <p>上游 {@code getPowerPoint() = (int)(MaidFairyPowerPoint × 100)} = 16，幼体 ×2。
     * 与生物血量无关。独立配置键（{@code power.FairyPowerPoint}），由
     * {@code FairySpawnHandler.reload()} 读取；不放进 7 项全局表，避免破坏表驱动的门禁。
     */
    public static float FAIRY_POWER_POINT = 0.16F;

    /**
     * 启动时是否自动拉取在线 {@code info.json}。默认关闭，避免离线/无网环境
     * 在启动期卡顿；可用 {@code /tlm skin refresh} 手动触发，或配置开启。
     */
    public static boolean AUTO_FETCH_INFO = false;

    // ---- r45：模型引擎开关（客户端渲染项；环境变量 TLM_MODEL_CONTROLLER / TLM_BEDROCK_ANIM_POS
    //      设为 1 时无视配置强制开，留给自检与 A/B 取证）。渲染线程每帧读，写成 volatile。
    /** BEDROCK 动画控制器状态机（.animation_controllers.json）是否启用，默认关。 */
    public static volatile boolean BEDROCK_ANIM_CONTROLLER = false;
    /** BEDROCK 动画位置轨道是否写回骨骼，默认关（轴向/单位仍待真机 A/B 定论）。 */
    public static volatile boolean BEDROCK_ANIM_POSITION = false;
    /**
     * BEDROCK 关键帧扩展语义（pre/post 双侧、clip 级混合权重、缩放轨道）是否启用，默认开。
     * 这是 r45 收编并发改动的应急开关：关掉即回到 r43/r44 的旧行为。
     */
    public static volatile boolean BEDROCK_CLIP_EXTENDED = true;

    /**
     * 物理侧隔离：客户端注入 {@code ClientProxy}（注册 RenderMaid），
     * 专用服务端注入 {@code CommonProxy}，因此服务端不会加载任何
     * {@code net.minecraft.client.*} 类。
     */
    @SidedProxy(
            clientSide = "com.github.tartaricacid.touhoulittlemaid.client.ClientProxy",
            serverSide = "com.github.tartaricacid.touhoulittlemaid.proxy.CommonProxy",
            modId = MOD_ID)
    public static CommonProxy PROXY;

    @EventHandler
    public void onPreInit(FMLPreInitializationEvent event) {
        LittleMaidAPI.setInstance(new LittleMaidAPIImpl());
        // 26.1 玩法蓝本自检：任务/物品/方块/实体/Brain/数据槽清单必须与上游源码一致
        var playbook = MaidPlaybook.bootstrap();
        // 扁平化适配层自检：契约鸿沟、命名空间 ID 注册计划、NBT 降级、Brain→AI 映射
        var flattening = FlatteningBridge.bootstrap();
        // 26.1 Brain 决策引擎自检：8 活动 / 41 行为表
        var brainSummary = MaidBrainEngine.bootstrap();
        // AI 契约自检（v49）：CORE + PANIC 的每个上游行为都必须有可执行目标
        var uncovered = com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidGoals.validateCoverage();
        if (uncovered.isEmpty()) {
            LOGGER.info("[TLM/ai] 目标覆盖完整：CORE+PANIC 全部 {} 个上游行为都有执行目标",
                    com.github.tartaricacid.touhoulittlemaid.entity.ai.MaidGoals
                            .coveredUpstreamNames().size());
        } else {
            LOGGER.warn("[TLM/ai] 以下上游行为没有执行目标: {}", uncovered);
        }
        // 女仆模型规格自检：12 部件 UV 不越界不重叠、8 种姿态（含乞食 BEG）齐全
        String modelSummary = MaidModelSpec.validate();

        // 皮肤包配置（对齐 26.1 ServerConfig.ClientPackDownloadUrls / MaidConfig.MaidChangeModel）
        // 7 个配置项的键名/类别/默认值/注释全部来自 MaidGlobalConfigSpec：
        // 读（这里）、写（applyGlobalConfig）、展示（GUI/命令）共用同一张表，
        // 不会出现「配置文件里叫 A、代码里读 B」这种静默失效。
        File configFile = event.getSuggestedConfigurationFile();
        Configuration cfg = new Configuration(configFile);
        CONFIG = cfg;
        loadGlobalConfig(cfg);

        // 运行时皮肤包系统：建目录 + 扫描 tlm_custom_pack/（本地包立即生效）
        Path gameDir = event.getModConfigurationDirectory().getParentFile().toPath();
        SKINS = SkinPackManager.bootstrap(gameDir, SkinPackSource.upstream());
        // 换肤网络包（客户端 GUI → 服务端 setModelId）
        MaidSkinNetwork.init();
        // 祭坛网络包（服务端 → 客户端 P 点数值）
        com.github.tartaricacid.touhoulittlemaid.network.MaidNetwork.init();

        MaidRegistries.bootstrap();
        // 成就系统：自定义 maid_event trigger 必须在服务器加载成就 JSON 前注册
        com.github.tartaricacid.touhoulittlemaid.advancements.MaidEventTrigger.register();
        // 任务执行器：把 21 个任务 id 映射到真实动作实现
        MaidTaskExecutors.bootstrap();
        // 开局赠送魂符（对齐 26.1 advancement/give_smart_slab）
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
                new com.github.tartaricacid.touhoulittlemaid.event.MaidPlayerEvents());
        // 成就事件：女仆击杀计数 / Boss / 妖精
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
                new com.github.tartaricacid.touhoulittlemaid.event.MaidAchievementEvents());
        // 女仆友伤兜底：远程箭矢/弹幕不误伤主人、同伴和自家宠物
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
                new com.github.tartaricacid.touhoulittlemaid.event.MaidCombatEvents());
        // 祭坛交互 + P 点掉落
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
                new com.github.tartaricacid.touhoulittlemaid.event.MaidAltarEvents());
        // 动物加入世界：让动物也跟随拿着诱饵的女仆（对齐 26.1 onAnimalJoinWorld）
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
                new com.github.tartaricacid.touhoulittlemaid.event.MaidAnimalEvents());
        // build214：Patchouli 图鉴赠书（Patchouli 缺席时安全短路）
        com.github.tartaricacid.touhoulittlemaid.compat.patchouli.GuideBookGift.register();
        // 妖精自然生成（对齐 26.1 MobSpawnInfoRegistry + checkFairySpawnRules）
        com.github.tartaricacid.touhoulittlemaid.event.FairySpawnHandler.reload();
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
                new com.github.tartaricacid.touhoulittlemaid.event.FairySpawnHandler());
        // 容器屏路由：主界面与背包屏都走 openGui（共用 ContainerMaidBackpack）；换肤/下载仍是纯 Screen
        NetworkRegistry.INSTANCE.registerGuiHandler(this, new MaidGuiHandler());
        if (PROXY != null) PROXY.preInit();
        String side = PROXY == null ? "n/a" : PROXY.sideName();
        String renderer = PROXY == null ? "n/a" : PROXY.rendererDescription();
        LOGGER.info("""
                {} {} / Outlands 1.12.2 bootstrapping
                  toolchain : Java 25 (native, no Jabel)
                  mapping   : stable_{}
                  blueprint : TouhouLittleMaid-26.1 source-verified
                  playbook  : {}
                  flattening: {}
                  brain     : {}  [26.1 Brain 语义重建, 非照搬 Brain 类]
                  render    : {} / {}
                  tasks     : {}  [攻击 / 耕作 / 剪毛 / 挤奶 / 喂食 / 灭火 / 火把 / 扫雪 / 空闲 已接实体动作]
                  altar     : {} 条配方 / 6 可放置位 / 8×6×8 多方块 / P 点能量（/tlm altar test 真实路径自检）
                  skins     : {}  [info.json 双线路 / CRC32 / ZIP 包 / 动态贴图]
                  side      : {}
                  strategy  : 26.1 玩法语义照抄 / 1.12.2 平台契约重写 (重写式回移植)
                  script    : NekoJS / GraalJS [1.12.2 产物实测: 引擎就绪]
                """, META.name(), META.version(), META.mappingVersion(),
                MaidPlaybook.oneLine(playbook), FlatteningBridge.oneLine(flattening),
                MaidBrainEngine.oneLine(brainSummary), modelSummary, renderer,
                MaidTaskExecutors.oneLine(),
                com.github.tartaricacid.touhoulittlemaid.crafting.AltarRecipes.ALL.size(),
                SKINS.oneLine(), side);
    }

    // ==================================================================
    // 全局配置：读 / 写 / 展示
    // ==================================================================

    /**
     * 把 {@code .cfg} 里的 7 项读进静态字段。
     *
     * <p>这是全工程唯一一处「表 → Configuration」的转换：键名、类别、默认值、
     * 注释与范围都从 {@link MaidGlobalConfigSpec#ENTRIES} 取，不再手写第二份字符串。
     */
    private static void loadGlobalConfig(Configuration cfg) {
        for (MaidGlobalConfigSpec.Entry e : MaidGlobalConfigSpec.ENTRIES) {
            switch (e.kind()) {
                case BOOL -> applyBool(e.key(), cfg.getBoolean(
                        e.key(), e.category(), e.defaultBool(), e.comment()));
                case INT -> applyInt(e.key(), cfg.getInt(
                        e.key(), e.category(), e.defaultInt(), e.minInt(), e.maxInt(), e.comment()));
                case FLOAT -> applyFloat(e.key(), cfg.getFloat(
                        e.key(), e.category(), e.defaultFloat(), e.min(), e.max(), e.comment()));
                case STRING_LIST -> SERVER_PACK_URLS = List.copyOf(Arrays.asList(cfg.getStringList(
                        e.key(), e.category(), e.defaultList().toArray(String[]::new), e.comment())));
            }
        }
        if (cfg.hasChanged()) {
            cfg.save();
        }
    }

    /**
     * 从磁盘重读全部配置项（{@code /tlm config reload}）。
     *
     * <p>手工编辑过 {@code .cfg} 后不必重启服务端：{@code Configuration#load()}
     * 会重新解析文件，随后套用静态字段。下一秒的逻辑就读到新值。
     */
    public static void reloadGlobalConfig() {
        Configuration cfg = CONFIG;
        if (cfg == null) return;
        cfg.load();
        loadGlobalConfig(cfg);
        com.github.tartaricacid.touhoulittlemaid.event.FairySpawnHandler.reload();
        LOGGER.info("[TLM/config] 已从磁盘重载 {} 项", MaidGlobalConfigSpec.ENTRIES.size());
    }

    /**
     * 写入一项配置：校验 → 写 Property → 落盘 → <b>从 Property 回读</b>静态字段。
     *
     * <p>回读不能省：只写 Property 不更新静态字段，游戏逻辑读到的还是旧值；
     * 只改静态字段不写 Property，重启就丢。这里让文件与内存走同一条路，
     * 保证「GUI 上看到的 = 文件里的 = 逻辑实际用的」。
     *
     * <p>浮点越界会被 {@link MaidGlobalConfigSpec#parse} 拒绝而不是 clamp，
     * 于是玩家能立刻看到「范围是 0 ~ 1」，而不是下次打开发现值被悄悄改掉。
     *
     * @return 成功时 {@code value} 是归一化后的文本；失败时 {@code message} 可直接显示给玩家
     */
    public static MaidGlobalConfigSpec.Result applyGlobalConfig(String key, String raw) {
        MaidGlobalConfigSpec.Entry e = MaidGlobalConfigSpec.byKey(key);
        if (e == null) {
            return MaidGlobalConfigSpec.Result.fail(
                    "未知配置项: " + key + "（可用: " + MaidGlobalConfigSpec.keyList() + "）");
        }
        MaidGlobalConfigSpec.Result parsed = MaidGlobalConfigSpec.parse(e, raw);
        if (!parsed.ok()) {
            return parsed;
        }
        Configuration cfg = CONFIG;
        if (cfg == null) {
            return MaidGlobalConfigSpec.Result.fail("配置尚未初始化（模组还没完成 preInit）");
        }
        Property property = cfg.getCategory(e.category()).get(e.key());
        if (property == null) {
            // 理论上 loadGlobalConfig 已创建过。走到这里说明「表」与「加载」漂移了，
            // 直接说清楚，不要静默写到一个新建的孤儿 Property 上。
            return MaidGlobalConfigSpec.Result.fail("配置文件里没有 "
                    + e.category() + "." + e.key() + "，请检查 MaidGlobalConfigSpec");
        }
        switch (e.kind()) {
            case BOOL -> property.setValue(Boolean.parseBoolean(parsed.value()));
            case INT -> property.setValue(Integer.parseInt(parsed.value()));
            case FLOAT -> property.setValue(Double.parseDouble(parsed.value()));
            case STRING_LIST -> property.setValues(
                    MaidGlobalConfigSpec.splitList(parsed.value()).toArray(String[]::new));
        }
        cfg.save();
        // 回读：以持久层为准，避免上面 setValue 的隐式转换与内存值不一致
        switch (e.kind()) {
            case BOOL -> applyBool(e.key(), property.getBoolean());
            case INT -> applyInt(e.key(), property.getInt());
            case FLOAT -> applyFloat(e.key(), (float) property.getDouble());
            case STRING_LIST -> SERVER_PACK_URLS = List.copyOf(Arrays.asList(property.getStringList()));
        }
        LOGGER.info("[TLM/config] {} = {}  ({} / {})",
                e.key(), parsed.value(), e.category(), e.kind());
        return parsed;
    }

    /**
     * 读取某项当前值（归一化文本），供 GUI 与命令显示。
     *
     * <p>取的是<b>静态字段</b>而不是 Configuration：静态字段才是运行时真正被逻辑
     * 读取的那份。若两者不一致，以静态字段为准才能如实反映玩家现在的行为。
     */
    public static MaidGlobalConfigSpec.Result currentValue(String key) {
        MaidGlobalConfigSpec.Entry e = MaidGlobalConfigSpec.byKey(key);
        if (e == null) {
            return MaidGlobalConfigSpec.Result.fail(
                    "未知配置项: " + key + "（可用: " + MaidGlobalConfigSpec.keyList() + "）");
        }
        return switch (e.kind()) {
            case BOOL -> MaidGlobalConfigSpec.Result.ok(String.valueOf(currentBool(e.key())));
            case INT -> MaidGlobalConfigSpec.Result.ok(String.valueOf(currentInt(e.key())));
            case FLOAT -> MaidGlobalConfigSpec.Result.ok(
                    MaidGlobalConfigSpec.trimFloat(currentFloat(e.key())));
            case STRING_LIST -> MaidGlobalConfigSpec.Result.ok(
                    MaidGlobalConfigSpec.joinList(SERVER_PACK_URLS));
        };
    }

    /** 把布尔项落到对应静态字段；键名与 {@link MaidGlobalConfigSpec} 一一对应。 */
    private static void applyBool(String key, boolean value) {
        switch (key) {
            case "MaidChangeModel" -> ALLOW_MODEL_CHANGE = value;
            case "AutoFetchInfo" -> AUTO_FETCH_INFO = value;
            case "GiveSmartSlab" -> GIVE_SMART_SLAB = value;
            case "GivePatchouliBook" -> GIVE_PATCHOULI_BOOK = value;
            case "MaidGomokuOwnerLimit" -> MAID_GOMOKU_OWNER_LIMIT = value;
            case "PowerFromVanillaMobs" -> POWER_FROM_VANILLA_MOBS = value;
            case "EnableEmoji" -> ENABLE_EMOTE = value;
            case "BedrockAnimController" -> BEDROCK_ANIM_CONTROLLER = value;
            case "BedrockAnimPosition" -> BEDROCK_ANIM_POSITION = value;
            case "BedrockClipExtended" -> BEDROCK_CLIP_EXTENDED = value;
            default -> LOGGER.warn("[TLM/config] 表里多了一个没有落点的布尔项: {}（已忽略）", key);
        }
    }

    /** 把浮点项落到对应静态字段。 */
    private static void applyFloat(String key, float value) {
        switch (key) {
            case "PowerMobChance" -> POWER_MOB_CHANCE = value;
            case "PowerPerMobHealth" -> POWER_PER_MOB_HEALTH = value;
            case "EmojiCheckRate" -> EMOJI_CHECK_RATE = Math.max(1, (int) value);
            case "EmojiSymbolWeight" -> EMOJI_SYMBOL_WEIGHT = Math.max(0, (int) value);
            default -> LOGGER.warn("[TLM/config] 表里多了一个没有落点的浮点项: {}（已忽略）", key);
        }
    }

    /** 把整数项落到对应静态字段。 */
    private static void applyInt(String key, int value) {
        switch (key) {
            case "MaidBackupIntervalSeconds" -> MAID_BACKUP_INTERVAL_SECONDS = value;
            case "MaidBackupMaxCount" -> MAID_BACKUP_MAX_COUNT = value;
            default -> LOGGER.warn("[TLM/config] 表里多了一个没有落点的整数项: {}（已忽略）", key);
        }
    }

    private static boolean currentBool(String key) {
        return switch (key) {
            case "MaidChangeModel" -> ALLOW_MODEL_CHANGE;
            case "AutoFetchInfo" -> AUTO_FETCH_INFO;
            case "GiveSmartSlab" -> GIVE_SMART_SLAB;
            case "GivePatchouliBook" -> GIVE_PATCHOULI_BOOK;
            case "MaidGomokuOwnerLimit" -> MAID_GOMOKU_OWNER_LIMIT;
            case "PowerFromVanillaMobs" -> POWER_FROM_VANILLA_MOBS;
            case "EnableEmoji" -> ENABLE_EMOTE;
            case "BedrockAnimController" -> BEDROCK_ANIM_CONTROLLER;
            case "BedrockAnimPosition" -> BEDROCK_ANIM_POSITION;
            case "BedrockClipExtended" -> BEDROCK_CLIP_EXTENDED;
            default -> false;
        };
    }

    private static float currentFloat(String key) {
        return switch (key) {
            case "PowerMobChance" -> POWER_MOB_CHANCE;
            case "PowerPerMobHealth" -> POWER_PER_MOB_HEALTH;
            case "EmojiCheckRate" -> EMOJI_CHECK_RATE;
            case "EmojiSymbolWeight" -> EMOJI_SYMBOL_WEIGHT;
            default -> 0.0F;
        };
    }

    private static int currentInt(String key) {
        return switch (key) {
            case "MaidBackupIntervalSeconds" -> MAID_BACKUP_INTERVAL_SECONDS;
            case "MaidBackupMaxCount" -> MAID_BACKUP_MAX_COUNT;
            default -> 0;
        };
    }

    @EventHandler
    public void onInit(FMLInitializationEvent event) {
        // 回读注册中心计数：若 > 0，说明 RegistryEvent.Register<Item> 在本生命周期里
        // 被 FML 真实派发、物品真的进了注册表，而不是只停留在「编译通过」。
        LOGGER.info("[TLM/lifecycle] init: {} item(s) / {} block(s) / {} entity(s) registered",
                MaidRegistries.registeredItemCount(), MaidRegistries.registeredBlockCount(),
                MaidRegistries.registeredEntityCount());
        // 运行时验证真实 NBTTagCompound 读写链路（不依赖 World / 实体实例）
        if (!MaidRuntimeSelfTest.verify(LOGGER))
            LOGGER.warn("[TLM/lifecycle] NBTTagCompound self-test FAILED");
        LOGGER.info("[TLM/lifecycle] skin packs: {}", SKINS == null ? "n/a" : SKINS.oneLine());
        // build213：注册表已填充，接入依赖外部 Mod 的条件任务（FFD 采蜜）。
        com.github.tartaricacid.touhoulittlemaid.entity.task.MaidTaskExecutors.registerContentBridges();
        LOGGER.info("[TLM/lifecycle] task executors: {}",
                com.github.tartaricacid.touhoulittlemaid.entity.task.MaidTaskExecutors.oneLine());
        // 手册祭坛多方块预览：此时 Patchouli preInit 已就绪，注册后手册可用「眼睛」实景对齐
        com.github.tartaricacid.touhoulittlemaid.compat.patchouli.MultiblockRegistry.init();
        // P2 继续：任务行为、容器、网络同步、L3 模型渲染
    }

    @EventHandler
    public void onServerStarting(FMLServerStartingEvent event) {
        event.registerServerCommand(new CommandMaidSkin());
        LOGGER.info("[TLM/lifecycle] 注册 /tlm 命令 (skin|sound|give|sit|altar|power|config|backup)");
        // 女仆 AI 真机自检：仅在 TLM_AI_SELFTEST=1 时注册，正常游戏零开销
        com.github.tartaricacid.touhoulittlemaid.runtime.MaidAiSelfTest.installIfRequested(event.getServer());
    }

    /** r61：停服前给已入队的备份短暂落盘窗口，不因磁盘慢而无限拖延关闭。 */
    @EventHandler
    public void onServerStopping(net.minecraftforge.fml.common.event.FMLServerStoppingEvent event) {
        com.github.tartaricacid.touhoulittlemaid.world.backups.MaidBackupsManager
                .awaitPending(2000L);
    }

    /**
     * <b>祭坛真实路径自检</b>：由环境变量 {@code TLM_SELFTEST=1} 触发，
     * 在服务器真正启动完成后（世界已加载）跑一遍完整链路。
     *
     * <p>为什么不放在 {@code onInit}：那里连 World 都没有，只能测纯数据；
     * 而这里建的是真方块、真 TE、真事件、真 EntityItem —— 这才是
     * 「实际测试」而不是「冒烟」。
     */
    @EventHandler
    public void onServerStarted(net.minecraftforge.fml.common.event.FMLServerStartedEvent event) {
        // r48：启动期检查祭坛配方材料映射是否出现「永远合不出来」的死配方
        java.util.List<String> deadAltar = com.github.tartaricacid.touhoulittlemaid.crafting
                .AltarCrafting.deadIngredients();
        if (!deadAltar.isEmpty()) {
            LOGGER.warn("[TLM/altar] 发现 {} 个死材料（对应配方永远合不出来）: {}",
                    deadAltar.size(), deadAltar);
        }
        if (!"1".equals(System.getenv("TLM_SELFTEST"))) {
            return;
        }
        net.minecraft.server.MinecraftServer server =
                net.minecraftforge.fml.common.FMLCommonHandler.instance().getMinecraftServerInstance();
        LOGGER.info("[TLM/selftest] TLM_SELFTEST=1，开始祭坛真实路径自检");
        com.github.tartaricacid.touhoulittlemaid.command.CommandMaidAltar.runSelfTest(server, server);
    }

    @EventHandler
    public void onPostInit(FMLPostInitializationEvent event) {
        // P3/P4：联动适配、脚本内容层加载、功能差集收敛
    }
}
