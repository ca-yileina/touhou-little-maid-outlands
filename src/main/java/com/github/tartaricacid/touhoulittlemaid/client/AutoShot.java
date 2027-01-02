package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip;
import com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClipPlayer;
import com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockController;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiTab;
import com.github.tartaricacid.touhoulittlemaid.inventory.ContainerMaidBackpack;
import com.github.tartaricacid.touhoulittlemaid.registry.MaidsCreativeTab;
import com.github.tartaricacid.touhoulittlemaid.registry.MaidsCreativeTabExtra;
import com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks;
import net.minecraft.init.Blocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.util.text.ITextComponent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

/**
 * <b>无头实机取证器（仅测试用，不参与正常玩法）</b>。
 *
 * <p>本沙箱的 Xvfb 上，SDL3 后端不接收 {@code xdotool} 合成的 XTEST 事件
 * （用「按 F2 是否生成截图」做过对照：键盘鼠标都进不去，而同一台 X 服务器上
 * 自建测试窗口能正常收到 XTEST 事件）。所以「能不能进游戏」与「能不能用鼠标点
 * GUI」是两件事，后者在这个环境里做不到。
 *
 * <p>于是改由客户端自己推进：自动加载存档 → 打开创造物品栏并切到本模组页签
 * → 滚到第二屏 → 打开女仆主界面 → 切任务设置页，每一步用
 * {@link ScreenShotHelper} 存一张真实帧缓冲截图。
 *
 * <p><b>两条铁律</b>（都是踩过的坑）：
 * <ol>
 *   <li>状态推进必须在 {@link TickEvent.ClientTickEvent}（主 tick 线程）里做。
 *       曾经放在 RenderTick 里调 {@code launchIntegratedServer}，
 *       直接把渲染线程堵死，客户端 3 分半后 {@code Connection Lost: Timed out}。</li>
 *   <li>无头环境窗口永远没有焦点，1.12.2 会自动暂停并把 {@code currentScreen}
 *       设成 {@link GuiIngameMenu}，所以每一步都要主动关掉暂停屏。</li>
 * </ol>
 *
 * <p><b>开关</b>：运行目录下存在 {@code tlm-autoshot.txt} 才启用。
 */
public final class AutoShot {

    private static final Logger LOG = LogManager.getLogger("TLM-autoshot");

    private static final String FLAG_FILE = "tlm-autoshot.txt";

    /**
     * AI 取证模式：{@code TLM_AI_SELFTEST=1} 时只加载存档、等自检跑完、
     * 拍三张图就退出，不去点创造栏和各个 GUI。
     *
     * <p>为什么要单独一条路径：正常取证流程会打开 6 个 GUI，而 1.12.2 的单人游戏
     * 在 GUI 打开时会<b>暂停整合服务端</b> —— 女仆 AI 的 tick 直接停住，
     * 自检用例永远走不完。AI 模式不碰 GUI，让服务端连续跑。
     */
    private static final boolean AI_MODE = "1".equals(System.getenv("TLM_AI_SELFTEST"));

    /** 家具建模取证：AI 自检结束后在玩家面前放三个家具方块拍特写，验证 Bedrock 3D 建模。 */
    private static final boolean FURNITURE_PROBE = "1".equals(System.getenv("TLM_FURNITURE_PROBE"));

    /** 纯家具取证：不跑 AI 自检，加载世界后直接在出生点布场拍特写，避免自检瞬移/夜晚时间污染画面。 */
    private static final boolean FURNITURE_ONLY = "1".equals(System.getenv("TLM_FURNITURE_ONLY"));

    /**
     * 明亮展台取证（build195）：新建干净世界 → 正午高台 → 摆出多只不同皮肤女仆、
     * 三件家具与头顶表情 → 玩家后退俯视拍清晰合影。
     *
     * <p>为什么单独一条路径：AI 模式强制夜晚（防僵尸日晒）且玩家在地下出生点，
     * 出图偏暗；本模式不为自检服务，只求「看得清」，故用正午 + γ1.5 + 高空石台 +
     * 多模型女仆静态陈列，专供交付给玩家的验收图。
     */
    private static final boolean SHOWCASE = "1".equals(System.getenv("TLM_SHOWCASE"));

    /**
     * build211：棋盘取证。复用展台的石台与光照，但只摆三张棋盘、不摆女仆和家具，
     * 相机改成俯视棋盘 —— 棋盘是 2 像素厚的面片，平视只会拍到一条线。
     */
    private static final boolean SHOWCASE_BOARD = "1".equals(System.getenv("TLM_SHOWCASE_BOARD"));

    /** r58：野餐 / 雕像 / 手办展示与第 4 手办创造页签截图取证（TLM_LIFE_PROBE=1）。 */
    private static final boolean LIFE_PROBE = "1".equals(System.getenv("TLM_LIFE_PROBE"));
    private int lifeStep;
    private int lifeTick;
    private boolean lifeStageScheduled;
    private volatile boolean lifeStageDone;
    private net.minecraft.util.math.BlockPos lifeBase;
    private final java.util.List<EntityMaid> lifeProbeMaids = new java.util.ArrayList<>();

    /** r59：三槽岗位 / 河童罗盘 / 狐卷轴 / 小号召回截图取证（TLM_SCHEDULE_PROBE=1）。 */
    private static final boolean SCHEDULE_PROBE = "1".equals(System.getenv("TLM_SCHEDULE_PROBE"));
    private int schedStep;
    private int schedTick;
    private boolean schedStageScheduled;
    private volatile boolean schedStageDone;
    private net.minecraft.util.math.BlockPos schedBase;
    private java.util.UUID schedMaidUuid;
    private final java.util.List<java.util.UUID> schedMaidIds = new java.util.ArrayList<>();

    /**
     * r45：界面取证（{@code TLM_UI_SHOT=1}，只在 AI 自检模式下生效）。自检跑完、关服前，
     * 在正午高空石台上依次拍 6 张：御币 P 点 HUD、准星对着女仆的操作提示、攻击目标配置页、
     * 全局配置页、同一机位同一女仆「关键帧扩展语义」开 / 关各一张。只拍照和写日志，
     * 不参与判定；任何一步出错都跳到下一步，不影响前面的自检结果。
     */
    private static final boolean UI_SHOTS = "1".equals(System.getenv("TLM_UI_SHOT"));

    /** 界面取证里有配置页开着的步骤：stepAi 顶部的「保持无 GUI」守卫对它们放行。 */
    private boolean uiGuiOpen;
    private int uiStep;
    private int uiTick;
    private int uiTotal;
    private int uiShots;
    private int uiAimTries;
    private EntityMaid uiMaid;
    /** 服务端生成的女仆实体 id（服务端线程写、客户端线程读）；-1 = 还没生成。 */
    private volatile int uiMaidServerId = -1;
    private double uiMaidX, uiMaidY, uiMaidZ;
    private double uiCamX, uiCamY, uiCamZ;
    private float uiPitch;
    private ItemStack uiWant;
    /** A/B 之前「关键帧扩展语义」开关的原值，拍完还原。 */
    private boolean uiCfgExtended;
    /** 打开配置页那一刻的 uiTick，用来安排「拍 → 等 → 关」。 */
    private int uiOpenedAt;
    /** 攻击目标面板的示例配置：7 条，第 2 页留 1 条。 */
    private static final String[] UI_ATTACK_IDS = {"minecraft:zombie", "minecraft:skeleton",
            "minecraft:creeper", "minecraft:spider", "minecraft:enderman", "minecraft:wolf",
            "minecraft:zombie_pigman"};

    /** 展台已布置完成标记。 */
    private boolean showcaseDone;
    // 仅自动取证启用。三只实体轮换全部内置模型，覆盖跨类型切换与帧间状态污染。
    private static final boolean CATALOG_SHOTS = "1".equals(System.getenv("TLM_SHOWCASE_CATALOG"));
    private List<String> catalogIds;
    private int catalogOffset;
    private int catalogFrames;
    private boolean catalogAssigned;

    private int phase = 0;
    private int aiPhase = 0;
    private boolean furniturePlaced;
    /** r37 取证：神龛坐标 / 展台中心与朝向，供近景神龛与 72 格远景观测复用。 */
    private int shrineStageX;
    private int shrineStageY;
    private int shrineStageZ;
    private double stageCenterX;
    private double stageCenterY;
    private double stageCenterZ;
    private double stageForwardX;
    private double stageForwardZ;
    private float stageYaw;

    /** AI 模式是否已经调低画质（只做一次，避免每 tick 改设置）。 */
    private boolean aiTuned;
    private int tick = 0;
    /** 待拍照的名字：tick 线程置位，渲染回调消费（保证截到已画完的帧）。 */
    private String pendingShot;

    /** build187：世界内取证的固定摄像台原点（只算一次，否则每 tick 叠加会飞天）。 */
    private net.minecraft.util.math.BlockPos stagePos;
    /** 打开 GUI 用的女仆实体（没有就现场生成）。 */
    private EntityMaid maid;

    private AutoShot() {}

    /** 由 {@link ClientProxy#preInit()} 调用；没有标志文件时什么都不做。 */
    public static void install() {
        Minecraft mc = Minecraft.getMinecraft();
        File flag = mc == null ? null : new File(mc.gameDir, FLAG_FILE);
        if (flag == null || !flag.isFile()) {
            return;
        }
        // 无头环境没有焦点，必须关掉「失焦自动暂停」，否则世界一进去就暂停
        mc.gameSettings.pauseOnLostFocus = false;
        MinecraftForge.EVENT_BUS.register(new AutoShot());
        LOG.info("[autoshot] 已启用，标志文件 = {}", flag.getAbsolutePath());
    }

    /** 状态推进：主 tick 线程。 */
    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return;
        }
        tick++;
        // 取证期间玩家必须活着：存档在山洞里，流程跑 40 秒足够被僵尸/岩浆
        // 打死（连续两轮 a11 之后「You died」，后续世界内取证全部作废）。
        // 免伤 + 每次回满，并清掉敌对生物，保证截图链路完整。
        if (mc.world != null && mc.player != null && !mc.player.isDead) {
            mc.player.capabilities.disableDamage = true;
            if (mc.player.getHealth() < 20.0F) mc.player.setHealth(20.0F);
            if (tick % 20 == 0) {
                for (net.minecraft.entity.monster.EntityMob mob : mc.world.getEntities(
                        net.minecraft.entity.monster.EntityMob.class,
                        e -> e != null && e.isEntityAlive() && e.getDistance(mc.player) < 24.0F)) {
                    mob.setDead();
                }
            }
        }
        if (tick % 100 == 0) {
            LOG.info("[autoshot] 状态 phase={} tick={} world={} player={} screen={}",
                    phase, tick,
                    mc.world == null ? "null" : mc.world.getWorldInfo().getWorldName(),
                    mc.player == null ? "null" : mc.player.getName(),
                    mc.currentScreen == null ? "null" : mc.currentScreen.getClass().getSimpleName());
        }
        try {
            step(mc);
            // 表情必须放在客户端 tick 的最后写：服务端 MaidEmote.tick 会随机
            // 改写 dataManager 并同步下来，若我们在 tick 中途设置，下一帧
            // 渲染前就被服务端值覆盖，实机表现为「怎么设都不冒气泡」。
            if ((phase == 24 || phase == 25) && maid != null) {
                maid.setEmote(com.github.tartaricacid.touhoulittlemaid.emote.MaidEmote
                        .encode("K", phase == 24 ? "(^_^)" : "♪", maid.ticksExisted + 600));
            }
        } catch (Throwable t) {
            LOG.error("[autoshot] phase {} 抛异常，中止", phase, t);
            phase = 99;
        }
    }

    /** 拍照：渲染帧结束之后，拿到的才是这一帧真正画出来的内容。 */
    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        // 展台模式：在渲染【开始前】钳制相机，保证这一帧用的是展台视角。
        // ClientTick END 的钳制可能被随后到达的服务端位置同步包覆盖，渲染前
        // 再钳一次是最后一道保险（截图取的是本帧帧缓冲，改晚了就来不及）。
        if (LIFE_PROBE && lifeStageDone && lifeBase != null
                && event.phase == TickEvent.Phase.START && mc != null && mc.player != null
                && mc.currentScreen == null) {
            pinCamera(mc);
            mc.player.motionX = 0.0D;
            mc.player.motionY = 0.0D;
            mc.player.motionZ = 0.0D;
        }
        if (SCHEDULE_PROBE && schedStageDone && schedBase != null
                && event.phase == TickEvent.Phase.START && mc != null && mc.player != null
                && mc.currentScreen == null
                && ((schedStep >= 1 && schedStep <= 2) || (schedStep == 4 && schedTick >= 35))) {
            pinCamera(mc);
            mc.player.motionX = 0.0D;
            mc.player.motionY = 0.0D;
            mc.player.motionZ = 0.0D;
        }
        if ((SHOWCASE || SHOWCASE_BOARD) && showcaseDone && event.phase == TickEvent.Phase.START
                && mc != null && mc.player != null) {
            pinCamera(mc);
        }
        if (event.phase == TickEvent.Phase.END && CATALOG_SHOTS && SHOWCASE && catalogAssigned
                && ++catalogFrames >= (catalogOffset == 0 ? 30 : 5)) {
            int end = Math.min(catalogOffset + showcaseMaids.size(), catalogIds.size());
            pendingShot = "catalog-%03d".formatted(catalogOffset / showcaseMaids.size());
            LOG.info("[TLM/catalog] {} ids={}", pendingShot, catalogIds.subList(catalogOffset, end));
            catalogOffset = end;
            catalogAssigned = false;
        }
        if (event.phase != TickEvent.Phase.END || pendingShot == null) {
            return;
        }
        String name = pendingShot;
        pendingShot = null;
        try {
            if (LIFE_PROBE) {
                LOG.info("[autoshot-life] 保存截图 {} 相机 pos=({}, {}, {}) yaw={} pitch={}",
                        name, mc.player.posX, mc.player.posY, mc.player.posZ,
                        mc.player.rotationYaw, mc.player.rotationPitch);
            }
            ITextComponent msg = ScreenShotHelper.saveScreenshot(
                    mc.gameDir, name + ".png",
                    mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            LOG.info("[autoshot] 截图 {} -> {}", name, msg == null ? "?" : msg.getUnformattedText());
        } catch (Throwable t) {
            LOG.error("[autoshot] 截图 {} 失败", name, t);
        }
    }

    private void step(Minecraft mc) throws Exception {
        if (LIFE_PROBE) {
            stepLifeProbe(mc);
            return;
        }
        if (SCHEDULE_PROBE) {
            stepScheduleProbe(mc);
            return;
        }
        if (SHOWCASE) {
            stepShowcase(mc);
            return;
        }
        if (AI_MODE) {
            stepAi(mc);
            return;
        }
        if (FURNITURE_ONLY && phase == 99) {
            if (tick > 40) {
                LOG.info("[autoshot-furniture] 纯家具取证结束，关闭客户端");
                mc.shutdown();
            }
            return;
        }
        switch (phase) {
            case 0 -> {
                if (mc.currentScreen instanceof GuiMainMenu) {
                    LOG.info("[autoshot] 主菜单就绪 → 加载存档 New World");
                    next(1);
                    // 放到下一 tick 执行，避免在事件回调里同步阻塞
                    mc.addScheduledTask(() -> mc.launchIntegratedServer("New World", "New World", null));
                }
            }
            case 1 -> {
                // 关掉加载屏/暂停屏，等世界与玩家都就绪后停 60 tick 让区块渲染完
                if (mc.world != null && mc.player != null) {
                    if (mc.currentScreen != null) {
                        LOG.info("[autoshot] 关闭遮挡屏 {}", mc.currentScreen.getClass().getSimpleName());
                        mc.displayGuiScreen(null);
                        tick = 0;
                        return;
                    }
                    if (tick > 60) {
                        LOG.info("[autoshot] 已进入世界 {} / 维度 {} / 创造={}",
                                mc.world.getWorldInfo().getWorldName(),
                                mc.player.dimension, mc.player.isCreative());
                        if (FURNITURE_ONLY) {
                            // 纯家具取证：跳过后续 GUI 链，直接进家具布场阶段
                            tuneForHeadless(mc);
                            tick = 0;
                            next(2);
                            return;
                        }
                        pendingShot = "a01-inworld";
                        next(2);
                    }
                }
            }
            case 2 -> {
                if (FURNITURE_ONLY) {
                    // 纯家具取证：布场 → 正午 → 截图 → 退出，全在出生点完成
                    if (!furniturePlaced && tick > 10) {
                        placeFurnitureStage(mc);
                        furniturePlaced = true;
                        tick = 0;
                    } else if (furniturePlaced && tick > 10) {
                        pendingShot = "furniture-3d-model";
                        furniturePlaced = false;
                        next(99);  // 等待截图落盘后退出
                        tick = 0;
                    }
                    return;
                }
                if (tick > 20) {
                    // 生存存档里 new GuiContainerCreative 会被替换成 GuiInventory，
                    // 后续 phase 3/4 永远等不到 GuiContainerCreative，整条取证链卡死。
                    // 背包取证不依赖创造页签，直接跳到女仆主界面。
                    if (!mc.player.isCreative()) {
                        LOG.info("[autoshot] 非创造模式：跳过创造物品栏，直接开始背包取证");
                        openMaidGui(mc);
                        setBackpackAndReopen(mc, 0, "无包");
                        next(6);
                        return;
                    }
                    GuiContainerCreative gui = new GuiContainerCreative(mc.player);
                    mc.displayGuiScreen(gui);
                    selectTab(gui, MaidsCreativeTab.INSTANCE);
                    LOG.info("[autoshot] 创造物品栏已打开，选中页签 index={}", gui.getSelectedTabIndex());
                    logTabContents();
                    next(3);
                }
            }
            case 3 -> {
                if (tick > 40) {
                    pendingShot = "a02-creative-tlm-p1";
                    next(4);
                }
            }
            case 4 -> {
                // 1.12.2 每页签只有 45 格，方块/饰品在第二个页签里
                if (tick > 20 && mc.currentScreen instanceof GuiContainerCreative gui2) {
                    selectTab(gui2, MaidsCreativeTabExtra.INSTANCE);
                    LOG.info("[autoshot] 已切到第二页签 index={}", gui2.getSelectedTabIndex());
                    logTabContents();
                    pendingShot = "a03-creative-extra";
                    next(5);
                }
            }
            case 5 -> {
                if (tick > 30) {
                    // 先确定为「无包」，否则 a04 拍到的是存档里女仆的原有等级，
                    // 三档对比里就少了「一条锁带都不该有 / 三条都该有」的起点。
                    openMaidGui(mc);
                    setBackpackAndReopen(mc, 0, "无包");
                    next(6);
                }
            }
            case 6 -> {
                if (tick > 50) {
                    pendingShot = "a04-maid-main-gui-nobag";
                    next(7);
                }
            }
            // v36：同一只女仆依次换 无包 / 小包 / 大包 三档，验证「未解锁格子」的显隐
            case 7 -> {
                if (tick > 25) {
                    setBackpackAndReopen(mc, 1, "小背包");
                    next(8);
                }
            }
            case 8 -> {
                if (tick > 40) {
                    pendingShot = "a05-maid-main-gui-small";
                    next(9);
                }
            }
            case 9 -> {
                if (tick > 25) {
                    setBackpackAndReopen(mc, 3, "大背包");
                    next(10);
                }
            }
            case 10 -> {
                if (tick > 40) {
                    pendingShot = "a06-maid-main-gui-big";
                    next(11);
                }
            }
            case 11 -> {
                if (tick > 25) {
                    // 本轮实机反馈的重点是「女仆配置界面」文字重叠；取证切到这一页。
                    MaidScreenFactory.showTab(MaidGuiTab.MAID_CONFIG);
                    next(12);
                }
            }
            case 12 -> {
                if (tick > 40) {
                    pendingShot = "a07-maid-task-config";
                    next(13);
                }
            }
            case 13 -> {
                // v37：不再直接退出，接着取证「模型下载」整条链路
                if (tick > 25) {
                    MaidScreenFactory.showTab(MaidGuiTab.DOWNLOAD);
                    LOG.info("[autoshot] 已切到下载页，等待 info.json 拉取");
                    next(14);
                }
            }
            case 14 -> {
                // info.json 约 145 KB，双线路 1 秒内可回；留 12 秒余量
                if (tick > 240) {
                    var skins = TouhouLittleMaid.SKINS;
                    int size = skins == null ? -1 : skins.catalog().size();
                    LOG.info("[autoshot] 下载页条目数 = {}（state={}）",
                            size, skins == null ? "n/a" : skins.infoState());
                    pendingShot = "a08-download-list";
                    if (skins != null) {
                        var target = skins.catalog().all().stream()
                                .filter(i -> i.fileName().startsWith("dbe_virtuareal"))
                                .findFirst().orElse(null);
                        if (target != null && skins.catalog().statusOf(target)
                                != com.github.tartaricacid.touhoulittlemaid.skin.SkinPackStatus.DOWNLOADED) {
                            LOG.info("[autoshot] 开始下载 {}（{}）",
                                    target.fileName(), target.formattedSize());
                            skins.download(target);
                        }
                    }
                    next(15);
                }
            }
            case 15 -> {
                // 先给 a08 留出截图时间，否则 pendingShot 会被 a09 覆盖（v43 丢图原因）
                if (tick <= 20) break;
                var skins = TouhouLittleMaid.SKINS;
                boolean done = skins != null
                        && skins.registry().has("dbe_virtuareal_model:yukisyo");
                if (done || tick > 1200) {
                    LOG.info("[autoshot] 下载结束 done={} tick={} registry={}", done, tick,
                            skins == null ? "n/a" : skins.registry().oneLine());
                    pendingShot = "a09-download-done";
                    next(16);
                }
            }
            case 16 -> {
                if (tick > 30) {
                    if (maid != null) {
                        maid.setModelId("dbe_virtuareal_model:yukisyo");
                        LOG.info("[autoshot] 换肤到下载模型: {}", maid.getModelId());
                    }
                    openMaidGui(mc);
                    next(17);
                }
            }
            case 17 -> {
                if (tick > 60) {
                    pendingShot = "a10-downloaded-model-in-gui";
                    next(18);
                }
            }
            case 18 -> {
                if (tick > 30) {
                    // v42：在世界里摆出三种棋盘，验证方块模型/贴图/碰撞箱
                    if (mc.player != null && mc.world != null) {
                        net.minecraft.util.math.BlockPos base = mc.player.getPosition()
                                .offset(mc.player.getHorizontalFacing(), 3);
                        mc.world.setBlockState(base,
                                com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.GOMOKU
                                        .getDefaultState());
                        mc.world.setBlockState(base.east(),
                                com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.CCHESS
                                        .getDefaultState());
                        mc.world.setBlockState(base.west(),
                                com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.WCHESS
                                        .getDefaultState());
                        LOG.info("[autoshot] 已在 {} 摆放 gomoku / cchess / wchess", base);
                    }
                    mc.displayGuiScreen(null);
                    next(19);
                }
            }
            case 19 -> {
                if (tick > 50) {
                    // 低头一点看地面上的棋盘
                    if (mc.player != null) mc.player.rotationPitch = 45.0F;
                    pendingShot = "a11-board-blocks";
                    next(20);
                }
            }
            case 20 -> {
                if (tick == 1) stagePos = null;
                if (mc.player == null || mc.player.isDead || mc.player.getHealth() <= 0.0F) {
                    LOG.error("[autoshot] 玩家已死亡，世界内取证无法继续（跳过并关闭）");
                    mc.shutdown();
                    return;
                }
                // 世界内背包/表情取证：GUI 里的立绘是正面，看不到背上的 3D 模型，
                // 也看不出气泡锚点的高度。这里把女仆固定在玩家正前方，
                // 先背对镜头拍三档背包，再转正面拍头顶气泡。
                if (mc.player != null) {
                    mc.player.rotationPitch = 0.0F;
                    mc.player.setSneaking(false);
                }
                hideOtherMaids(mc);
                if (maid != null) {
                    maid.setBackpackLevel(1);
                    maid.setEmote("");
                }
                pinMaid(mc, true);
                if (tick > 35) {
                    LOG.info("[autoshot] {} 前：level={} pos=({},{},{}) rot={}", "b01-backpack-small-back",
                            maid == null ? -1 : maid.getBackpackLevel(),
                            maid == null ? 0 : (int) maid.posX,
                            maid == null ? 0 : (int) maid.posY,
                            maid == null ? 0 : (int) maid.posZ,
                            maid == null ? 0 : (int) maid.rotationYaw);
                    pendingShot = "b01-backpack-small-back";
                    next(21);
                }
            }
            case 21 -> {
                hideOtherMaids(mc);
                pinMaid(mc, true);
                if (maid != null) maid.setBackpackLevel(2);
                if (tick > 35) {
                    LOG.info("[autoshot] {} 前：level={} pos=({},{},{}) rot={}", "b02-backpack-middle-back",
                            maid == null ? -1 : maid.getBackpackLevel(),
                            maid == null ? 0 : (int) maid.posX,
                            maid == null ? 0 : (int) maid.posY,
                            maid == null ? 0 : (int) maid.posZ,
                            maid == null ? 0 : (int) maid.rotationYaw);
                    pendingShot = "b02-backpack-middle-back";
                    next(22);
                }
            }
            case 22 -> {
                hideOtherMaids(mc);
                pinMaid(mc, true);
                if (maid != null) maid.setBackpackLevel(3);
                if (tick > 35) {
                    LOG.info("[autoshot] {} 前：level={} pos=({},{},{}) rot={}", "b03-backpack-big-back",
                            maid == null ? -1 : maid.getBackpackLevel(),
                            maid == null ? 0 : (int) maid.posX,
                            maid == null ? 0 : (int) maid.posY,
                            maid == null ? 0 : (int) maid.posZ,
                            maid == null ? 0 : (int) maid.rotationYaw);
                    pendingShot = "b03-backpack-big-back";
                    next(23);
                }
            }
            case 23 -> {
                // 0 档：确认「没背包就没有模型」，排除背包模型一直画着的可能
                pinMaid(mc, true);
                if (maid != null) maid.setBackpackLevel(0);
                if (tick > 35) {
                    LOG.info("[autoshot] {} 前：level={} pos=({},{},{}) rot={}", "b04-backpack-none-back",
                            maid == null ? -1 : maid.getBackpackLevel(),
                            maid == null ? 0 : (int) maid.posX,
                            maid == null ? 0 : (int) maid.posY,
                            maid == null ? 0 : (int) maid.posZ,
                            maid == null ? 0 : (int) maid.rotationYaw);
                    pendingShot = "b04-backpack-none-back";
                    next(24);
                }
            }
            case 24 -> {
                // 转正面 + 头顶气泡：验证锚点是否落在模型最高点之上
                pinMaid(mc, false);
                if (maid != null) {
                    maid.setBackpackLevel(3);
                    maid.setEmote(com.github.tartaricacid.touhoulittlemaid.emote.MaidEmote
                            .encode("K", "(^_^)", maid.ticksExisted + 900));
                }
                if (tick > 45) {
                    LOG.info("[autoshot] b05 前 emote='{}' level={}", maid == null ? "null" : maid.getEmote(),
                            maid == null ? -1 : maid.getBackpackLevel());
                    pendingShot = "b05-emote-overhead";
                    next(25);
                }
            }
            case 25 -> {
                // 侧面 45°：同时看背包厚度与气泡侧向位置
                pinMaid(mc, true);
                if (mc.player != null) {
                    mc.player.setPosition(mc.player.posX + 2.2D, mc.player.posY,
                            mc.player.posZ - 1.6D);
                    mc.player.rotationYaw = 205.0F;
                    mc.player.prevRotationYaw = 205.0F;
                }
                if (maid != null && maid.ticksExisted % 20 == 0) {
                    maid.setEmote(com.github.tartaricacid.touhoulittlemaid.emote.MaidEmote
                            .encodeImage(7, maid.ticksExisted + 900));
                }
                if (tick > 45) {
                    pendingShot = "b06-emote-side";
                    next(26);
                }
            }
            case 26 -> {
                if (tick > 30) {
                    LOG.info("[autoshot] 取证完成，关闭客户端");
                    mc.shutdown();
                }
            }
            default -> {
                // 99 = 已出错
            }
        }
    }

    /**
     * 明亮展台取证状态机（build195，{@link #SHOWCASE}）。
     *
     * <p>不跑 AI 自检、不碰 GUI（除最后一张背包图），全程正午 + γ1.5，
     * 目标是给玩家交付「看得清」的验收图：多皮肤女仆合影、头顶表情、
     * 三件 3D 家具特写、女仆主界面背包显示。
     */

    // ==================================================================
    // build211：棋盘取证（TLM_SHOWCASE_BOARD=1）
    // ==================================================================

    /**
     * 三张棋盘的单独取证流程。
     *
     * <p>为什么要单独一条路径：棋盘是 2 像素厚的面片 + 棋子 mesh，展台那套
     * 「平视女仆」的机位只会把棋盘拍成一条细线。这里复用石台与正午光照，
     * 只摆三张棋盘，相机改成俯视。
     */
    private void stepBoard(Minecraft mc) {
        switch (phase) {
            case 0 -> {
                if (mc.currentScreen instanceof GuiMainMenu) {
                    LOG.info("[autoshot-board] 主菜单就绪 → 加载存档 New World");
                    next(1);
                    mc.addScheduledTask(() -> mc.launchIntegratedServer("New World", "New World", null));
                }
            }
            case 1 -> {
                if (mc.world == null || mc.player == null) return;
                if (mc.currentScreen != null) { mc.displayGuiScreen(null); return; }
                if (tick <= 40) return;
                mc.gameSettings.pauseOnLostFocus = false;
                mc.gameSettings.gammaSetting = 1.5F;
                mc.gameSettings.renderDistanceChunks = 4;
                // 新世界会弹「WASD 移动」教学浮层，挡在截图右上角
                mc.gameSettings.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
                mc.getToastGui().clear();
                try {
                    buildShowcaseStage(mc);
                    // 展台会顺手摆三只女仆和家具，棋盘取证不要它们挡镜头
                    for (EntityMaid m : showcaseMaids) {
                        if (m != null) m.setDead();
                    }
                    showcaseMaids.clear();
                    buildBoardStage(mc);
                } catch (Throwable t) {
                    LOG.error("[autoshot-board] 布场失败", t);
                    mc.shutdown();
                    return;
                }
                showcaseDone = true;
                LOG.info("[autoshot-board] 棋盘布场就绪，开始取证");
                next(2);
            }
            // 每个阶段进场的第一个 tick 换机位，等 20 tick 让插值稳定再拍 ——
            // 截图在 RenderTick END 取帧，同一 tick 里既改相机又挂 pendingShot
            // 会把「上一张的机位」拍成「下一张」。
            case 2 -> {
                mc.getToastGui().clear();
                if (tick == 1) aimAt(stageBx, stageBy, stageBz - 2, 8.0D, 7.0D);
                else if (tick > 25) { pendingShot = "board-01-overview"; next(3); }
            }
            case 3 -> {
                mc.getToastGui().clear();
                if (tick == 1) aimAt(stageBx - 4, stageBy, stageBz - 2, 2.6D, 2.6D);
                else if (tick > 22) { pendingShot = "board-02-gomoku"; next(4); }
            }
            case 4 -> {
                mc.getToastGui().clear();
                if (tick == 1) aimAt(stageBx, stageBy, stageBz - 2, 2.6D, 2.6D);
                else if (tick > 22) { pendingShot = "board-03-cchess"; next(5); }
            }
            case 5 -> {
                mc.getToastGui().clear();
                if (tick == 1) aimAt(stageBx + 4, stageBy, stageBz - 2, 2.6D, 2.6D);
                else if (tick > 22) { pendingShot = "board-04-wchess"; next(6); }
            }
            case 6 -> {
                if (tick > 40) {
                    LOG.info("[autoshot-board] 棋盘取证完成，关闭客户端");
                    mc.shutdown();
                }
            }
            default -> { }
        }
    }

    /**
     * 把相机放到目标点斜上方 dist 格处俯视。
     *
     * @param dist   水平距离（沿 -Z）
     * @param height 高出目标的高度
     */
    private void aimAt(double tx, double ty, double tz, double dist, double height) {
        camX = tx;
        camY = ty + height;
        camZ = tz - dist;
        // look(yaw=0) = (0, +1)，即朝 +Z：相机在 -Z 侧看过去正好对着目标
        camYaw = 0.0F;
        camPitch = (float) Math.toDegrees(Math.atan2(height, dist));
    }

    /**
     * 摆三张棋盘。中国象棋/国际象棋的方块实体一构造就是完整起始局面，
     * 不用额外灌数据；五子棋是空盘，这里塞几颗子好看出「棋子也是 mesh」。
     */
    private void buildBoardStage(Minecraft mc) {
        net.minecraft.world.World world = mc.world;
        if (world == null) return;
        net.minecraft.block.Block[] blocks = {
                com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.GOMOKU,
                com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.CCHESS,
                com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.WCHESS};
        int[] offsets = {-4, 0, 4};
        for (int i = 0; i < blocks.length; i++) {
            net.minecraft.util.math.BlockPos pos =
                    new net.minecraft.util.math.BlockPos(stageBx + offsets[i], stageBy, stageBz - 2);
            world.setBlockState(pos, blocks[i].getDefaultState(), 3);
            LOG.info("[autoshot-board] 放置棋盘 #{} {} -> {}  block={} te={} renderType={}",
                    i, blocks[i].getRegistryName(), pos, world.getBlockState(pos).getBlock().getClass().getSimpleName(),
                    world.getTileEntity(pos), world.getBlockState(pos).getRenderType());
        }
        // 五子棋：灌 6 颗子（走的是存档同一条 readFromNBT，不额外开测试入口）
        net.minecraft.util.math.BlockPos gomokuPos =
                new net.minecraft.util.math.BlockPos(stageBx - 4, stageBy, stageBz - 2);
        net.minecraft.tileentity.TileEntity te = world.getTileEntity(gomokuPos);
        if (te instanceof com.github.tartaricacid.touhoulittlemaid.block.TileEntityGomoku board) {
            byte[] flat = new byte[15 * 15];
            int[][] stones = {{7, 7}, {8, 8}, {6, 8}, {8, 6}, {9, 9}, {6, 6}};
            for (int i = 0; i < stones.length; i++) {
                flat[stones[i][1] * 15 + stones[i][0]] = (byte) (i % 2 == 0 ? 1 : 2);
            }
            net.minecraft.nbt.NBTTagCompound nbt = new net.minecraft.nbt.NBTTagCompound();
            // 坐标必须写：TileEntity.readFromNBT 会用 tag 里的 x/y/z 覆盖 pos，
            // 缺了就变成 (0,0,0) —— 渲染时被判成 300 格外直接剔除，看着像「棋盘不画」。
            nbt.setInteger("x", gomokuPos.getX());
            nbt.setInteger("y", gomokuPos.getY());
            nbt.setInteger("z", gomokuPos.getZ());
            nbt.setByteArray("ChessData", flat);
            nbt.setInteger("LatestChessPoint", 9 * 15 + 9);
            nbt.setBoolean("PlayerTurn", true);
            nbt.setString("Outcome", "playing");
            board.readFromNBT(nbt);
            LOG.info("[autoshot-board] 五子棋灌入 {} 颗子", stones.length);
        } else {
            LOG.warn("[autoshot-board] 五子棋方块实体类型不符: {}", te);
        }
    }

    private void stepLifeProbe(Minecraft mc) {
        if (phase == 0) {
            if (mc.currentScreen instanceof GuiMainMenu) {
                phase = 1;
                tick = 0;
                mc.addScheduledTask(() -> mc.launchIntegratedServer("New World", "New World", null));
            }
            return;
        }
        if (mc.world == null || mc.player == null) return;
        if (mc.currentScreen != null && !((lifeStep == 4 || (lifeStep == 5 && pendingShot != null)) && mc.currentScreen instanceof GuiContainerCreative)) {
            mc.displayGuiScreen(null);
        }
        lifeTick++;
        if (lifeTick > 1800) {
            LOG.error("[autoshot-life] 超时退出 step={}", lifeStep);
            mc.shutdown();
            return;
        }
        try {
            switch (lifeStep) {
                case 0 -> {
                    if (lifeTick < 80) return;
                    mc.gameSettings.gammaSetting = 1.5F;
                    mc.gameSettings.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
                    mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
                    if (!lifeStageScheduled) {
                        lifeStageScheduled = true;
                        onServer(mc, (sw, sp) -> buildLifeStage(sw, sp));
                        return;
                    }
                    if (!lifeStageDone) return;
                    lifeStep = 1;
                    lifeTick = 0;
                }
                case 1 -> {
                    pinLifeCameraAt(mc, lifeBase.getX() - 1.0D, lifeBase.getY() + 4.5D, lifeBase.getZ() - 7.5D, lifeBase.getX() + 0.5D, lifeBase.getY() + 0.8D, lifeBase.getZ() + 0.5D);
                    if (lifeTick == 45) {
                        pendingShot = "r58-life-picnic";
                        lifeStep = 2;
                        lifeTick = 0;
                    }
                }
                case 2 -> {
                    if (lifeTick == 20) {
                        for (CreativeTabs tab : new CreativeTabs[]{MaidsCreativeTab.INSTANCE, com.github.tartaricacid.touhoulittlemaid.registry.MaidsCreativeTabChair.INSTANCE,
                                MaidsCreativeTabExtra.INSTANCE}) {
                            net.minecraft.util.NonNullList<ItemStack> list = net.minecraft.util.NonNullList.create();
                            tab.displayAllRelevantItems(list);
                            LOG.info("[autoshot-life] tab={} index={} items={}", tab.getTabLabel(), tab.getIndex(), list.size());
                        }
                        GuiContainerCreative gui = new GuiContainerCreative(mc.player);
                        mc.displayGuiScreen(gui);
                    }
                    if (lifeTick == 55) {
                        pendingShot = "r58-life-tab3";
                        lifeStep = 3;
                        lifeTick = 0;
                    }
                }
                case 3 -> {
                    if (pendingShot == null) {
                        LOG.info("[autoshot-life] 全部截图完成，关闭客户端");
                        mc.shutdown();
                    }
                }
                default -> mc.shutdown();
            }
        } catch (Throwable t) {
            LOG.error("[autoshot-life] 步骤异常", t);
            mc.shutdown();
        }
    }

    private void stepScheduleProbe(Minecraft mc) {
        if (phase == 0) {
            if (mc.currentScreen instanceof GuiMainMenu) {
                phase = 1;
                tick = 0;
                mc.addScheduledTask(() -> mc.launchIntegratedServer("New World", "New World", null));
            }
            return;
        }
        if (mc.world == null || mc.player == null) return;
        schedTick++;
        if (schedTick > 1800) {
            LOG.error("[autoshot-sched] 超时退出 schedStep={}", schedStep);
            mc.shutdown();
            return;
        }
        try {
            switch (schedStep) {
                case 0 -> {
                    if (schedTick < 80) return;
                    mc.gameSettings.gammaSetting = 1.5F;
                    mc.gameSettings.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
                    mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
                    if (!schedStageScheduled) {
                        schedStageScheduled = true;
                        onServer(mc, (sw, sp) -> buildScheduleStage(sw, sp));
                        return;
                    }
                    if (!schedStageDone || schedMaidUuid == null) return;
                    com.github.tartaricacid.touhoulittlemaid.network.ClientSchedulePosCache.put(
                            new com.github.tartaricacid.touhoulittlemaid.network.ClientSchedulePosCache.Snapshot(
                            schedMaidUuid, true, 0,
                            new int[]{schedBase.getX(), schedBase.getY(), schedBase.getZ() - 4},
                            new int[]{schedBase.getX() + 5, schedBase.getY(), schedBase.getZ() + 3},
                            new int[]{schedBase.getX() - 5, schedBase.getY(), schedBase.getZ() + 3},
                            12, 6, 6));
                    mc.displayGuiScreen(new GuiCheckSchedulePos(0, schedMaidUuid));
                    schedStep = 1;
                    schedTick = 0;
                }
                case 1 -> {
                    if (schedTick == 25) {
                        pendingShot = "r59-schedule-gui";
                    } else if (schedTick == 45) {
                        mc.displayGuiScreen(null);
                        schedStep = 2;
                        schedTick = 0;
                    }
                }
                case 2 -> {
                    pinLifeCameraAt(mc,
                            schedBase.getX() + 0.5D, schedBase.getY() + 13.5D, schedBase.getZ() - 16.5D,
                            schedBase.getX() + 0.5D, schedBase.getY() + 0.6D, schedBase.getZ() + 1.0D);
                    if (schedTick == 35) {
                        pendingShot = "r59-home-three-slots";
                    } else if (schedTick == 60) {
                        onServer(mc, (sw, sp) -> {
                            java.util.List<com.github.tartaricacid.touhoulittlemaid.network.FoxScrollPackage.Entry> entries =
                                    new java.util.ArrayList<>();
                            entries.add(new com.github.tartaricacid.touhoulittlemaid.network.FoxScrollPackage.Entry(
                                    0, schedBase.getX() + 5, schedBase.getY(), schedBase.getZ() + 3, "灵梦", 1L));
                            entries.add(new com.github.tartaricacid.touhoulittlemaid.network.FoxScrollPackage.Entry(
                                    0, schedBase.getX() - 8, schedBase.getY(), schedBase.getZ() + 12, "魔理沙", 2L));
                            entries.add(new com.github.tartaricacid.touhoulittlemaid.network.FoxScrollPackage.Entry(
                                    -1, 128, 64, -256, "下界巡查·咲夜", 3L));
                            entries.add(new com.github.tartaricacid.touhoulittlemaid.network.FoxScrollPackage.Entry(
                                    1, -320, 70, 410, "末地采集·帕秋莉", 4L));
                            com.github.tartaricacid.touhoulittlemaid.network.MaidSkinNetwork.CHANNEL.sendTo(
                                    new com.github.tartaricacid.touhoulittlemaid.network.FoxScrollPackage(false, entries), sp);
                        });
                        schedStep = 3;
                        schedTick = 0;
                    }
                }
                case 3 -> {
                    if (schedTick == 40) {
                        pendingShot = "r59-fox-scroll-gui";
                    } else if (schedTick == 65) {
                        mc.displayGuiScreen(null);
                        schedStep = 4;
                        schedTick = 0;
                    }
                }
                case 4 -> {
                    if (schedTick == 20) {
                        onServer(mc, (sw, sp) -> {
                            net.minecraft.item.Item trumpetItem = net.minecraft.item.Item.REGISTRY.getObject(
                                    new net.minecraft.util.ResourceLocation("touhou_little_maid", "trumpet"));
                            net.minecraft.item.ItemStack trumpet = new net.minecraft.item.ItemStack(trumpetItem);
                            sp.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, trumpet);
                            net.minecraft.util.math.BlockPos playerPos = sp.getPosition();
                            java.util.Set<Long> used = new java.util.HashSet<>();
                            for (EntityMaid m : sw.getEntities(EntityMaid.class, e -> e.isEntityAlive())) {
                                m.setHomeModeEnable(false);
                                m.getNavigator().clearPath();
                                net.minecraft.util.math.BlockPos spot =
                                        com.github.tartaricacid.touhoulittlemaid.entity.ai.TeleportSafety
                                                .findTrumpetSpot(sw, playerPos, used);
                                if (spot != null) {
                                    m.setPositionAndUpdate(spot.getX() + 0.5D, spot.getY(), spot.getZ() + 0.5D);
                                }
                            }
                            sp.getCooldownTracker().setCooldown(trumpetItem, 200);
                        });
                    }
                    if (schedTick == 35) {
                        pinLifeCameraAt(mc,
                                schedBase.getX() + 0.5D, schedBase.getY() + 9.5D, schedBase.getZ() - 11.5D,
                                schedBase.getX() + 0.5D, schedBase.getY() + 0.8D, schedBase.getZ() + 0.5D);
                    }
                    if (schedTick == 55) {
                        pinLifeCameraAt(mc,
                                schedBase.getX() + 0.5D, schedBase.getY() + 9.5D, schedBase.getZ() - 11.5D,
                                schedBase.getX() + 0.5D, schedBase.getY() + 0.8D, schedBase.getZ() + 0.5D);
                        pendingShot = "r59-trumpet-recall";
                    } else if (schedTick == 75 && pendingShot == null) {
                        LOG.info("[autoshot-sched] 全部截图完成，关闭客户端");
                        mc.shutdown();
                    }
                }
                default -> mc.shutdown();
            }
        } catch (Throwable t) {
            LOG.error("[autoshot-sched] 步骤异常", t);
            mc.shutdown();
        }
    }

    private void buildScheduleStage(net.minecraft.world.WorldServer sw,
                                    net.minecraft.entity.player.EntityPlayerMP sp) {
        int bx = net.minecraft.util.math.MathHelper.floor(sp.posX) + 40;
        int bz = net.minecraft.util.math.MathHelper.floor(sp.posZ);
        int by = 110;
        schedBase = new net.minecraft.util.math.BlockPos(bx, by, bz);
        for (int dx = -24; dx <= 24; dx++) {
            for (int dz = -24; dz <= 24; dz++) {
                for (int dy = -2; dy <= 22; dy++) {
                    net.minecraft.util.math.BlockPos p = new net.minecraft.util.math.BlockPos(bx + dx, by + dy, bz + dz);
                    sw.setBlockState(p, dy < 0 ? Blocks.STONE.getDefaultState() : Blocks.AIR.getDefaultState(), 2);
                }
            }
        }
        for (int dx = -24; dx <= 24; dx++) {
            for (int dz = -24; dz <= 24; dz++) {
                sw.setBlockState(new net.minecraft.util.math.BlockPos(bx + dx, by - 1, bz + dz),
                        Blocks.GRASS.getDefaultState(), 3);
            }
        }
        sw.setWorldTime(6000L);
        sp.setPositionAndUpdate(bx + 0.5D, by + 0.05D, bz + 0.5D);
        sp.setRotationYawHead(0.0F);

        net.minecraft.util.math.BlockPos work = new net.minecraft.util.math.BlockPos(bx, by, bz - 4);
        net.minecraft.util.math.BlockPos idle = new net.minecraft.util.math.BlockPos(bx + 5, by, bz + 3);
        net.minecraft.util.math.BlockPos rest = new net.minecraft.util.math.BlockPos(bx - 5, by, bz + 3);
        // 用信标/矿石砖标记三槽位置，便于肉眼对照三槽半径
        for (int dx = -12; dx <= 12; dx++) {
            sw.setBlockState(new net.minecraft.util.math.BlockPos(bx + dx, by, bz - 4),
                    net.minecraft.init.Blocks.GOLD_BLOCK.getDefaultState(), 3);
        }
        for (int dz = -6; dz <= 6; dz++) {
            sw.setBlockState(new net.minecraft.util.math.BlockPos(bx + 5, by, bz + dz),
                    net.minecraft.init.Blocks.EMERALD_BLOCK.getDefaultState(), 3);
            sw.setBlockState(new net.minecraft.util.math.BlockPos(bx - 5, by, bz + dz),
                    net.minecraft.init.Blocks.DIAMOND_BLOCK.getDefaultState(), 3);
        }
        String[] models = {"touhou_little_maid:hakurei_reimu", "touhou_little_maid:kirisame_marisa",
                "touhou_little_maid:patchouli_knowledge"};
        String[] names = {"灵梦·岗位示范", "魔理沙·休息点", "帕秋莉·睡眠点"};
        net.minecraft.util.math.BlockPos[] spots = {work, idle, rest};
        for (int i = 0; i < 3; i++) {
            EntityMaid m = new EntityMaid(sw);
            m.setTamed(true);
            m.setOwnerId(sp.getUniqueID());
            m.setCustomNameTag(names[i]);
            m.setModelId(models[i]);
            m.setPosition(spots[i].getX() + 0.5D, by + 0.05D, spots[i].getZ() + 0.5D);
            m.brainAi().scheduler().suspend();
            m.getSchedulePos().writeFromCompass(work, idle, rest, sw.provider.getDimension());
            m.getSchedulePos().workPos = work;
            m.getSchedulePos().idlePos = idle;
            m.getSchedulePos().sleepPos = rest;
            m.setHomeModeEnable(true);
            sw.spawnEntity(m);
            schedMaidIds.add(m.getUniqueID());
            if (i == 0) schedMaidUuid = m.getUniqueID();
        }
        // 再把其中两只挪到距家 35 格处，方便第 4 张小号安全召回演示
        for (int i = 1; i < 3; i++) {
            EntityMaid m = sw.getEntityFromUuid(schedMaidIds.get(i)) instanceof EntityMaid em ? em : null;
            if (m != null) {
                m.setPositionAndUpdate(bx + 32.5D + i * 3, by + 0.05D, bz + 30.5D);
            }
        }
        net.minecraft.item.Item compassItem = net.minecraft.item.Item.REGISTRY.getObject(
                new net.minecraft.util.ResourceLocation("touhou_little_maid", "kappa_compass"));
        net.minecraft.item.ItemStack compass = new net.minecraft.item.ItemStack(compassItem);
        com.github.tartaricacid.touhoulittlemaid.item.ItemKappaCompass.putSlotForTest(compass, 0, work);
        com.github.tartaricacid.touhoulittlemaid.item.ItemKappaCompass.putSlotForTest(compass, 1, idle);
        com.github.tartaricacid.touhoulittlemaid.item.ItemKappaCompass.putSlotForTest(compass, 2, rest);
        sp.inventory.setInventorySlotContents(0, compass);
        schedStageDone = true;
    }

    private void pinLifeCamera(Minecraft mc, double x, double y, double z, float yaw, float pitch) {
        camX = x;
        camY = y;
        camZ = z;
        camYaw = yaw;
        camPitch = pitch;
        teleportCamera(mc, x, y, z, yaw, pitch);
        mc.player.setInvisible(true);
        mc.ingameGUI.getChatGUI().clearChatMessages(true);
        mc.player.inventory.setItemStack(ItemStack.EMPTY);
        mc.player.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, ItemStack.EMPTY);
        mc.player.setHeldItem(net.minecraft.util.EnumHand.OFF_HAND, ItemStack.EMPTY);
    }

    private void pinLifeCameraAt(Minecraft mc, double x, double y, double z,
                                 double tx, double ty, double tz) {
        double dx = tx - x;
        double dy = ty - y;
        double dz = tz - z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) Math.toDegrees(Math.atan2(-dy, horiz));
        pinLifeCamera(mc, x, y, z, yaw, pitch);
    }

    private void buildLifeStage(net.minecraft.world.WorldServer sw, net.minecraft.entity.player.EntityPlayerMP sp) {
        int bx = net.minecraft.util.math.MathHelper.floor(sp.posX) + 40;
        int bz = net.minecraft.util.math.MathHelper.floor(sp.posZ);
        int by = 110;
        lifeBase = new net.minecraft.util.math.BlockPos(bx, by, bz);
        for (int dx = -12; dx <= 34; dx++) {
            for (int dz = -12; dz <= 30; dz++) {
                for (int dy = -2; dy <= 18; dy++) {
                    net.minecraft.util.math.BlockPos p = new net.minecraft.util.math.BlockPos(bx + dx, by + dy, bz + dz);
                    sw.setBlockState(p, dy < 0 ? Blocks.STONE.getDefaultState() : Blocks.AIR.getDefaultState(), 2);
                }
            }
        }
        for (int dx = -12; dx <= 34; dx++) {
            for (int dz = -12; dz <= 30; dz++) {
                sw.setBlockState(new net.minecraft.util.math.BlockPos(bx + dx, by - 1, bz + dz),
                        Blocks.GRASS.getDefaultState(), 3);
            }
        }
        sw.setWorldTime(6000L);

        net.minecraft.util.NonNullList<ItemStack> foods = com.github.tartaricacid.touhoulittlemaid.block.PicnicMatNbt.createStacks();
        foods.set(0, new ItemStack(net.minecraft.init.Items.BREAD, 8));
        foods.set(1, new ItemStack(net.minecraft.init.Items.COOKED_PORKCHOP, 6));
        foods.set(2, new ItemStack(net.minecraft.init.Items.CAKE, 2));
        foods.set(4, new ItemStack(net.minecraft.init.Items.COOKIE, 12));
        foods.set(6, new ItemStack(net.minecraft.init.Items.APPLE, 5));
        com.github.tartaricacid.touhoulittlemaid.block.BlockPicnicMat.placeMat(sw,
                lifeBase, net.minecraft.util.EnumFacing.SOUTH, foods);
        String[] sitModels = {"touhou_little_maid:hakurei_reimu", "touhou_little_maid:kirisame_marisa"};
        int[] seats = {0, 1};
        for (int i = 0; i < seats.length; i++) {
            EntityMaid m = new EntityMaid(sw);
            m.setTamed(true);
            m.setModelId(sitModels[i]);
            m.setPosition(lifeBase.getX() + 0.5D + (seats[i] == 0 ? 2 : -2), lifeBase.getY() + 0.0625D,
                    lifeBase.getZ() + 0.5D + 2.5D);
            m.brainAi().scheduler().suspend();
            sw.spawnEntity(m);
            lifeProbeMaids.add(m);
            com.github.tartaricacid.touhoulittlemaid.block.BlockPicnicMat.startMaidSit(m, lifeBase, seats[i]);
        }

        LOG.info("[autoshot-life] 生活布场完成 base={}", lifeBase);
        lifeStageDone = true;
    }

    private void stepShowcase(Minecraft mc) {
        if (SHOWCASE_BOARD) {
            stepBoard(mc);
            return;
        }
        if (phase == 0) {
            if (mc.currentScreen instanceof GuiMainMenu) {
                LOG.info("[autoshot-showcase] 主菜单就绪 → 加载存档 New World");
                next(1);
                // 与已验证出图的 FURNITURE_ONLY 走同一条路径：加载已有存档，
                // 新建世界时 tick40 玩家位置还在生成中，硬编码高空传送会被服务端
                // spawn 同步覆盖，导致相机停在地表格不见展台。
                mc.addScheduledTask(() -> mc.launchIntegratedServer("New World", "New World", null));
            }
            return;
        }
        if (phase == 1) {
            if (mc.world == null || mc.player == null) return;
            if (mc.currentScreen != null) { mc.displayGuiScreen(null); return; }
            if (tick > 40) {
                mc.gameSettings.pauseOnLostFocus = false;
                mc.gameSettings.gammaSetting = 1.5F;
                mc.gameSettings.renderDistanceChunks = 4;
                // 新世界会弹「WASD 移动」教学浮层，挡在截图右上角
                mc.gameSettings.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
                mc.getToastGui().clear();
                try {
                    buildShowcaseStage(mc);
                    showcaseDone = true;
                } catch (Throwable t) {
                    LOG.error("[autoshot-showcase] 布场失败", t);
                    mc.shutdown();
                    return;
                }
                LOG.info("[autoshot-showcase] 展台就绪，开始取证");
                // r43：模型引擎数值自检（输出 [TLM/model-check] PASS|FAIL）。
                if ("1".equals(System.getenv("TLM_MODEL_ENGINE_CHECK"))) {
                    checkModelEngine();
                }
                next(2);
            }
            return;
        }
        // build200：GUI 必须在 phase 4（打开）与 phase 5（拍照）全程保留。
        // 原条件 phase!=4 会在 phase 5 每帧把刚打开的 GUI 关掉，导致 showcase-03
        // 拍到的是世界画面而非女仆主界面立绘。phase 6 起恢复关闭，进入家具取景。
        // build200-final：GUI 关闭必须等 showcase-03 截图真正保存（pendingShot 被
        // RenderTick END 消费）之后。截图在 RenderTick END 取帧缓冲，若 phase 6 的
        // ClientTick 先把 GUI 关了，截图就是「世界画面 + 热键栏」而非立绘。
        // pendingShot != null 时保持 GUI，待截图保存清空后再统一关闭。
        if (mc.currentScreen != null && phase != 4 && phase != 5 && pendingShot == null) {
            mc.displayGuiScreen(null);
        }
        // 集成服务端每 tick 会用权威位置把客户端玩家拉回出生点，导致相机钻进展台
        // 地板/墙里。展台就绪后每个 tick 重新钳制到相机点（拍照那几帧尤其关键）。
        if (showcaseDone && phase >= 2 && mc.player != null) {
            pinCamera(mc);
            pinShowcaseMaids();
        }
        if (CATALOG_SHOTS && phase == 2) {
            if (pendingShot != null) return;
            if (catalogIds == null) {
                MaidModelCatalog catalog = MaidModelCatalog.get();
                boolean custom = "1".equals(System.getenv("TLM_SHOWCASE_CUSTOM"));
                catalogIds = custom ? catalog.customModelIds() : catalog.modelIds();
                if (custom && !showcaseMaids.isEmpty()) checkBedrockPose(showcaseMaids.getFirst());
                if (custom && catalogIds.isEmpty()) {
                    LOG.error("[TLM/catalog] 未找到第三方模型，请检查 tlm_custom_pack");
                    mc.shutdown();
                    return;
                }
            }
            if (catalogOffset >= catalogIds.size()) {
                LOG.info("[TLM/catalog] finished models={}", catalogIds.size());
                mc.shutdown();
                return;
            }
            int count = Math.min(showcaseMaids.size(), catalogIds.size() - catalogOffset);
            if (!catalogAssigned) {
                catalogFrames = 0;
                catalogAssigned = true;
                for (int i = 0; i < showcaseMaids.size(); i++) {
                    var model = showcaseMaids.get(i);
                    model.setInvisible(i >= count);
                    if (i < count) model.setModelId(catalogIds.get(catalogOffset + i));
                    model.setEmote("");
                }
            }
            return;
        }
        // 表情要每 tick 在客户端末段刷，避免服务端 MaidEmote.tick 覆盖
        if (showcaseDone && (phase == 2 || phase == 3)) {
            for (EntityMaid m : showcaseMaids) {
                if (m != null && m.isEntityAlive()) {
                    m.setEmote(com.github.tartaricacid.touhoulittlemaid.emote.MaidEmote
                            .encode("K", phase == 2 ? "(^_^)" : "♪", m.ticksExisted + 2000));
                }
            }
        }
        switch (phase) {
            case 2 -> {
                if (tick > 25) { pendingShot = "showcase-01-maids"; next(3); }
            }
            case 3 -> {
                if (tick > 25) { pendingShot = "showcase-02-emote"; next(4); }
            }
            case 4 -> {
                if (tick > 15) {
                    // 打开女仆主界面拍背包显示（三档锁格）
                    try { openMaidGui(mc); } catch (Throwable t) {
                        LOG.error("[autoshot-showcase] 打开女仆 GUI 失败", t);
                    }
                    // build226 换肤页取证：TLM_SKIN_GUI=1 时切到 SKIN 页，
                    // 验证缩略图/大预览的 Bedrock 贴图绑定（白裙问题定位）。
                    if ("1".equals(System.getenv("TLM_SKIN_GUI"))) {
                        try {
                            com.github.tartaricacid.touhoulittlemaid.client.MaidScreenFactory
                                    .showTab(com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiTab.SKIN);
                            LOG.info("[autoshot-showcase] 已切到换肤页 GuiMaidSkin");
                            // TLM_SKIN_SEARCH：让缩略图列表只显示指定模型的皮肤（定位白裙问题）。
                            String kw = System.getenv("TLM_SKIN_SEARCH");
                            if (kw != null && !kw.isBlank()
                                    && mc.currentScreen instanceof com.github.tartaricacid.touhoulittlemaid.client.GuiMaidSkin skin) {
                                var sess = skin.session;
                                sess.setSearchMode(true);
                                sess.setSearchText(kw);
                                // 本地展台实体没有服务器 ID。走真实的点选逻辑，避免预览退回默认模型。
                                int index = sess.skinPageModels().indexOf(maid.getModelId());
                                if (index >= 0) LOG.info("[autoshot-showcase] 选中皮肤 {}", sess.selectSkin(index));
                                skin.initGui();
                                LOG.info("[autoshot-showcase] 换肤页已按 '{}' 过滤缩略图", kw);
                            }
                        } catch (Throwable t) {
                            LOG.error("[autoshot-showcase] 切换肤页失败", t);
                        }
                    }
                    next(5);
                }
            }
            case 5 -> {
                if (tick > 40) {
                    // 取证修正：GUI 必须保留到本帧 END 的截图保存之后。
                    // 此前在这里立刻 displayGuiScreen(null)，同一帧 END 保存到的
                    // 是「已关闭 GUI 的世界画面」，showcase-03 永远拍不到立绘。
                    pendingShot = "1".equals(System.getenv("TLM_SKIN_GUI"))
                            ? "showcase-03-skin" : "showcase-03-backpack";
                    next(6);
                }
            }
            case 6 -> {
                // GUI 关闭交给顶部统一守卫（pendingShot==null 时才关），确保
                // showcase-03 截图保存前 GUI 一直开着。这里只负责家具取景。
                if (tick > 15 && pendingShot == null) { pendingShot = "showcase-04-furniture"; next(7); }
            }
            case 7 -> {
                if (tick > 40) {
                    LOG.info("[autoshot-showcase] 取证完成，关闭客户端");
                    mc.shutdown();
                }
            }
            default -> { }
        }
    }

    /** 第三方展台专用。非零初始角能区分上游的直接赋值与初始角叠加。 */
    private static void checkBedrockPose(EntityMaid maid) {
        var model = com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockNativeModel.parse("""
                {"geometry.model":{"bones":[
                  {"name":"head","rotation":[10,20,30]},
                  {"name":"headExtraA","rotation":[10,20,30]},
                  {"name":"armLeftExtraA","rotation":[10,20,30]},
                  {"name":"legRightExtraA","rotation":[10,20,30]},
                  {"name":"armRight","rotation":[10,20,30]},
                  {"name":"armRightVertical","rotation":[10,20,30]}
                ]}}
                """, "pose-check");
        String base = "touhou_little_maid:animation/maid/default/";
        var scripts = List.of(base + "head/default.js", base + "head/music_shake.js",
                base + "head/extra.js", base + "arm/extra.js", base + "leg/extra.js", base + "arm/vertical.js");
        for (float yaw : new float[]{37, -28}) {
            BedrockAnimation.apply(model, maid, 0.5F, scripts, new BedrockAnimation.RenderFrame(0, 0.5F, yaw, 12));
            var extra = model.byName.get("headExtraA");
            var arm = model.byName.get("armLeftExtraA");
            var leg = model.byName.get("legRightExtraA");
            var vertical = model.byName.get("armRightVertical");
            double error = Math.abs(model.byName.get("head").ry - Math.toRadians(yaw))
                    + Math.abs(extra.rx - Math.toRadians(12)) + Math.abs(extra.ry - Math.toRadians(yaw))
                    + Math.abs(arm.rx + 0.35F) + Math.abs(arm.ry)
                    + Math.abs(leg.rx + 0.15F) + Math.abs(leg.ry) + Math.abs(leg.rz)
                    + Math.abs(vertical.rx + Math.toRadians(10)) + Math.abs(vertical.rz + Math.toRadians(30));
            if (!(error < 1e-5)) throw new AssertionError("Bedrock pose error=" + error);
            LOG.info("[TLM/pose-check] PASS yaw={} error={}", yaw, error);
        }
    }

    /**
     * r43：模型引擎数值自检（TLM_MODEL_ENGINE_CHECK=1 时执行，全新世界启动即跑一次）。
     * 全部是确定性数学/契约断言，不依赖像素：
     * 1) MolangEval 关键子集（三元/比较/math.sin 角度制/别名 canonicalization）；
     * 2) BedrockController 解析与状态转移（q.ground_speed 驱动的 idle→walk）；
     * 3) 目录 clip resolver 修复验证：内置 BEDROCK 模型 findOrDefault 可命中，
     *    且运行时合成条目（含 animation_controllers / animation JSON）能编译出非空 clip/controller；
     * 4) BedrockClip 新格式（pre/post、lerp_mode=hold、scale 轨道）采样值；
     * 5) MaidGeoBatch.needsBlend pass 位掩码（pass 3 也要混合）；
     * 6) r45 关键帧扩展写回（{@code BedrockClipPlayer}：片段权重、缩放从 1 混合、
     *    pre/post）与应急回退（{@code BedrockClipExtended} 关掉后重解析 = r43 语义）；
     * 7) r45 多控制器：两个控制器各自求值、初始 {@code on_entry} / 离开时 {@code on_exit}、
     *    {@code {"walk":"query.ground_speed"}} 简写层的权重；
     * 8) r45 配置开关接进引擎：{@code BedrockAnimation#syncToggles} 翻转语义并作废已解析的 clip；
     * 9) r45 真实数据扫描：目录里全部 BEDROCK 条目的 clip + jar 内自带的 animation.json，
     *    每条动画逐骨骼采样，旋转 / 位移 / 缩放必须是有限数，缩放落在 [0.01, 50]。
     * 失败打 [TLM/model-check] FAIL 并置 modelCheckFailed，成功打 PASS。
     */
    private static boolean modelCheckDone;
    static boolean modelCheckFailed;

    private static void checkModelEngine() {
        if (modelCheckDone) return;
        modelCheckDone = true;
        double error = 0.0D;
        StringBuilder note = new StringBuilder();
        try {
            // 1) MolangEval
            var vars = com.github.tartaricacid.touhoulittlemaid.client.bedrock
                    .MolangEval.standardVars(2.0D, 30.0D, -10.0D, 10.0D, 20.0D, 0.5D, 0.0D, false, true, false);
            error += Math.abs(com.github.tartaricacid.touhoulittlemaid.client.bedrock.MolangEval
                    .eval("math.sin(90)", vars) - 1.0D);
            error += Math.abs(com.github.tartaricacid.touhoulittlemaid.client.bedrock.MolangEval
                    .eval("(query.health/query.max_health) < 0.6 ? 3 : 1", vars) - 3.0D);
            error += Math.abs(com.github.tartaricacid.touhoulittlemaid.client.bedrock.MolangEval
                    .eval("q.anim_time + v.zero", java.util.Map.of("query.anim_time", 1.5D)) - 1.5D);
            // 2) BedrockController
            var ctrlJson = com.google.gson.JsonParser.parseString("""
                    {"format_version":"1.8.0","animation_controllers":{
                      "controller.animation.tlm.maid":{"initial_state":"idle","states":{
                        "idle":{"animations":["idle"],"transitions":[{"walk":"query.ground_speed > 0.05"}]},
                        "walk":{"animations":[{"animation":"walk","blend_weight":"query.ground_speed"}]}}}}}
                    """).getAsJsonObject();
            var ctrl = com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockController.parse(ctrlJson);
            var rt = new com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockController.Runtime(ctrl);
            var stepIdle = rt.step("controller.animation.tlm.maid", java.util.Map.of("query.ground_speed", 0.0D));
            if (!"idle".equals(stepIdle.state())) { error += 1; note.append("idle-state;"); }
            var stepWalk = rt.step("controller.animation.tlm.maid", java.util.Map.of("query.ground_speed", 0.5D));
            if (!"walk".equals(stepWalk.state())) { error += 1; note.append("walk-transition;"); }
            if (stepWalk.layers().isEmpty() || Math.abs(stepWalk.layers().getFirst().weight() - 0.5D) > 1e-6D) {
                error += 1; note.append("blend-weight;");
            }
            // 3) 目录 clip resolver：内置 BEDROCK 条目 findOrDefault 命中且 bedrockClip 不抛
            var catalog = MaidModelCatalog.get();
            MaidModelCatalog.Def d = null;
            for (String id : catalog.modelIds()) {
                var cand = catalog.findOrDefault(id);
                if (cand != null && cand.isBedrock()) { d = cand; break; }
            }
            if (d == null) { error += 1; note.append("no-bedrock-def;"); }
            else {
                if (catalog.findOrDefault(d.modelId()) != d) { error += 1; note.append("resolver-miss;"); }
                var clip = catalog.bedrockClip(d);   // 内置条目无 animation.json → 空 clip，但不得抛
                if (clip == null) { error += 1; note.append("clip-null;"); }
            }
            // 4) BedrockClip 新格式采样
            var clipJson = com.google.gson.JsonParser.parseString("""
                    {"animations":{"a":{"animation_length":1,"bones":{"head":{
                      "rotation":{"lerp_mode":"hold","0.0":[10,0,0],"1.0":[20,0,0]},
                      "position":{"0.0":{"post":[0,2,0]},"1.0":{"vector":[0,3,0]}},
                      "scale":{"0.0":[1,1,1],"1.0":[2,2,2]}}}}}}
                    """).getAsJsonObject();
            var clip = com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip.parse(clipJson);
            var sHold = clip.sample("a", 0.5F).get("head");
            if (sHold == null || Math.abs(sHold.rotDeg[0] - 10.0F) > 1e-3F) { error += 1; note.append("hold-curve;"); }
            if (sHold == null || Math.abs(sHold.pos[1] - 2.5F) > 1e-3F) { error += 1; note.append("pre-post;"); }
            var sc = clip.sampleScale("a", 0.5F).get("head");
            if (sc == null || Math.abs(sc[0] - 1.5F) > 1e-3F) { error += 1; note.append("scale-track;"); }
            // 5) pass 混合位掩码
            if (!com.github.tartaricacid.touhoulittlemaid.client.MaidGeoBatch.needsBlend(3)
                    || com.github.tartaricacid.touhoulittlemaid.client.MaidGeoBatch.needsBlend(1)
                    || !com.github.tartaricacid.touhoulittlemaid.client.MaidGeoBatch.needsBlend(2)) {
                error += 1; note.append("blend-mask;");
            }
            // 6) r45 关键帧扩展写回 + 应急回退
            var probeJson = com.google.gson.JsonParser.parseString("""
                    {"animations":{
                      "a":{"animation_length":1,"blend_weight":0.5,"bones":{"body":{
                        "rotation":{"0.0":[0,0,0],"1.0":[90,0,0]},
                        "scale":{"0.0":[1,1,1],"1.0":[3,3,3]}}}},
                      "b":{"animation_length":1,"bones":{"body":{
                        "rotation":{"0.0":{"pre":[0,0,0],"post":[10,0,0]},"1.0":[20,0,0]}}}}}}
                    """).getAsJsonObject();
            var probe = new ProbeBone("body");
            BedrockClipPlayer.apply(BedrockClip.parse(probeJson),
                    "a", 0.5F, 1.0F, java.util.Map.of(), n -> probe, false, 16.0F);
            // 扩展开：45° × 片段权重 0.5 = 22.5°；缩放 2 从 1 按权重 0.5 混合 = 1.5
            if (Math.abs(probe.rotX() - (float) Math.toRadians(22.5D)) > 1e-5F
                    || Math.abs(probe.scaleX() - 1.5F) > 1e-5F
                    || Math.abs(probe.scaleZ() - 1.5F) > 1e-5F) {
                error += 1; note.append("ext-apply;");
            }
            var prePostOn = BedrockClip.parse(probeJson);
            // 关键帧时刻起取 post：t=0 → 10°，t=0.5 → post(10°)~下一关键帧 pre(20°) 的中点
            if (Math.abs(prePostOn.sample("b", 0.0F).get("body").rotDeg[0] - 10.0F) > 1e-3F
                    || Math.abs(prePostOn.sample("b", 0.5F).get("body").rotDeg[0] - 15.0F) > 1e-3F) {
                error += 1; note.append("pre-post-on;");
            }
            boolean extendedBefore = BedrockClip.isExtended();
            try {
                BedrockClip.setExtended(false);
                // 回退语义只体现在「关掉之后重解析」的 clip 上（syncToggles 负责作废旧 clip）
                var legacy = BedrockClip.parse(probeJson);
                if (Math.abs(legacy.sample("b", 0.0F).get("body").rotDeg[0]) > 1e-3F
                        || Math.abs(legacy.sample("b", 0.5F).get("body").rotDeg[0] - 10.0F) > 1e-3F) {
                    error += 1; note.append("pre-post-off;");
                }
                var legacyBone = new ProbeBone("body");
                BedrockClipPlayer.apply(legacy, "a", 0.5F, 1.0F, java.util.Map.of(),
                        n -> legacyBone, false, 16.0F);
                // 旧语义：片段权重恒 1（45° 全量写回），缩放轨道不写回
                if (Math.abs(legacyBone.rotX() - (float) Math.toRadians(45.0D)) > 1e-5F
                        || Math.abs(legacyBone.scaleX() - 1.0F) > 1e-6F) {
                    error += 1; note.append("legacy-apply;");
                }
            } finally {
                BedrockClip.setExtended(extendedBefore);
            }
            // 7) r45 多控制器 / on_entry / on_exit / 简写层
            var multi = BedrockController.parse(com.google.gson.JsonParser.parseString("""
                            {"format_version":"1.8.0","animation_controllers":{
                              "controller.animation.tlm.a":{"initial_state":"idle","states":{
                                "idle":{"animations":["idle"],"on_entry":["v.seen = 1;"],
                                        "transitions":[{"walk":"query.go > 0.5"}]},
                                "walk":{"animations":[{"walk":"query.ground_speed","run":"0.25"}],
                                        "on_exit":["v.left = v.left + 1;"],
                                        "transitions":[{"idle":"query.go < 0.5"}]}}},
                              "controller.animation.tlm.b":{"states":{"base":{"animations":["base"]}}}}}
                            """).getAsJsonObject());
            var multiNames = new java.util.ArrayList<>(multi.controllerNames());
            if (multiNames.size() != 2 || !multiNames.contains("controller.animation.tlm.a")
                    || !multiNames.contains("controller.animation.tlm.b")) {
                error += 1; note.append("multi-names;");
            }
            // 显式 initial_state；没写时取第一个声明的状态
            if (!"idle".equals(multi.initialState("controller.animation.tlm.a"))
                    || !"base".equals(multi.initialState("controller.animation.tlm.b"))) {
                error += 1; note.append("initial-state;");
            }
            var multiRt = new BedrockController.Runtime(multi);
            // 第一帧先执行初始状态的 on_entry（v.seen = 1），不满足转移条件则停在 idle
            var ma1 = multiRt.step("controller.animation.tlm.a", java.util.Map.of("query.go", 0.0D));
            if (!"idle".equals(ma1.state()) || ma1.layers().size() != 1
                    || Math.abs(multiRt.variables(java.util.Map.of()).getOrDefault("v.seen", 0.0D) - 1.0D) > 1e-9D) {
                error += 1; note.append("initial-on-entry;");
            }
            // go=1 → 走到 walk；简写层 {"walk":"query.ground_speed","run":"0.25"} 按声明顺序给出 0.8 / 0.25
            var ma2 = multiRt.step("controller.animation.tlm.a",
                    java.util.Map.of("query.go", 1.0D, "query.ground_speed", 0.8D));
            if (!"walk".equals(ma2.state()) || ma2.layers().size() != 2
                    || !"walk".equals(ma2.layers().get(0).animation())
                    || Math.abs(ma2.layers().get(0).weight() - 0.8D) > 1e-6D
                    || !"run".equals(ma2.layers().get(1).animation())
                    || Math.abs(ma2.layers().get(1).weight() - 0.25D) > 1e-6D) {
                error += 1; note.append("shorthand-layers;");
            }
            // 第二个控制器独立求值，不与 a 共享状态
            var mb1 = multiRt.step("controller.animation.tlm.b", java.util.Map.of());
            if (!"base".equals(mb1.state()) || mb1.layers().size() != 1
                    || Math.abs(mb1.layers().getFirst().weight() - 1.0D) > 1e-9D) {
                error += 1; note.append("second-controller;");
            }
            // go=0 → 离开 walk 时执行 on_exit（v.left + 1），回到 idle
            var ma3 = multiRt.step("controller.animation.tlm.a", java.util.Map.of("query.go", 0.0D));
            if (!"idle".equals(ma3.state()) || ma3.layers().size() != 1
                    || Math.abs(multiRt.variables(java.util.Map.of()).getOrDefault("v.left", 0.0D) - 1.0D) > 1e-9D) {
                error += 1; note.append("on-exit;");
            }
            // 8) 配置开关接进引擎：syncToggles 翻转语义；有可缓存 clip 的条目时，旧 clip 必须被作废
            boolean cfgExtended = TouhouLittleMaid.BEDROCK_CLIP_EXTENDED;
            MaidModelCatalog.Def cacheable = null;
            for (String id : catalog.modelIds()) {
                var cand = catalog.findOrDefault(id);
                if (cand != null && cand.isBedrock() && cand.animation() != null) { cacheable = cand; break; }
            }
            try {
                var cached = cacheable == null ? null : catalog.bedrockClip(cacheable);
                TouhouLittleMaid.BEDROCK_CLIP_EXTENDED = false;
                BedrockAnimation.syncToggles();
                if (BedrockClip.isExtended()) { error += 1; note.append("toggle-off;"); }
                TouhouLittleMaid.BEDROCK_CLIP_EXTENDED = true;
                BedrockAnimation.syncToggles();
                if (!BedrockClip.isExtended()) { error += 1; note.append("toggle-on;"); }
                if (cacheable != null && catalog.bedrockClip(cacheable) == cached) {
                    error += 1; note.append("clip-not-invalidated;");
                }
            } finally {
                TouhouLittleMaid.BEDROCK_CLIP_EXTENDED = cfgExtended;
                BedrockAnimation.syncToggles();
            }
            // 8b) r47 BEDROCK 引擎 P0 断言：脚本路径→状态 pick、字符串关键帧、扩展 math、头部符号
            var r47Anims = new java.util.LinkedHashSet<>(java.util.List.of(
                    "animation.maid.idle", "animation.maid.walk", "animation.maid.attack"));
            String r47Picked = com.github.tartaricacid.touhoulittlemaid.client.bedrock
                    .BedrockAnimState.pick(java.util.List.of(
                            "touhou_little_maid:animation/maid/default/head/default.js",
                            "touhou_little_maid:animation/maid/default/arm/swing.js"), r47Anims);
            if (!"animation.maid.attack".equals(r47Picked)) {
                error += 1; note.append("r47-script-pick;");
            }
            var r47ClipJson = com.google.gson.JsonParser.parseString("""
                    {"animations":{"a":{"animation_length":1,"bones":{"head":{
                      "rotation":{"0.0":"query.anim_time * 20","1.0":"query.anim_time * 40"}}}}}}
                    """).getAsJsonObject();
            var r47Clip = com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockClip.parse(r47ClipJson);
            var r47Mid = r47Clip.sample("a", 0.5F, java.util.Map.of(), 0.5F).get("head");
            if (r47Mid == null || Math.abs(r47Mid.rotDeg[0] - 15.0F) > 1e-3F) {
                error += 1; note.append("r47-molang-keyframe;");
            }
            if (Math.abs(com.github.tartaricacid.touhoulittlemaid.client.bedrock.MolangEval
                    .eval("math.mod(7, 5)", java.util.Map.of()) - 2.0D) > 1e-9D
                    || Math.abs(com.github.tartaricacid.touhoulittlemaid.client.bedrock.MolangEval
                    .eval("math.unknown_fn(5)", java.util.Map.of())) > 1e-9D
                    || Math.abs(vars.get("ysm.head_yaw") + 30.0D) > 1e-9D) {
                error += 1; note.append("r47-molang-ext;");
            }
            // 9) 真实数据扫描：目录里全部 BEDROCK 条目实际使用的 clip（含运行时皮肤包）
            //    + jar 内自带的 animation.json
            int bedrockDefs = 0, nonEmpty = 0, anims = 0, scaleTracks = 0, bad = 0;
            for (String id : catalog.modelIds()) {
                var cand = catalog.findOrDefault(id);
                if (cand == null || !cand.isBedrock()) continue;
                bedrockDefs++;
                int[] stats = scanRealClip(catalog.bedrockClip(cand));
                if (stats[0] > 0) nonEmpty++;
                anims += stats[0];
                scaleTracks += stats[1];
                bad += stats[2];
            }
            for (String path : new String[]{"touhou_little_maid:animations/chair/qingluka.animation.json"}) {
                try {
                    var res = Minecraft.getMinecraft().getResourceManager()
                            .getResource(new net.minecraft.util.ResourceLocation(path));
                    int[] stats = scanRealClip(BedrockClip.parse(com.google.gson.JsonParser
                            .parseString(drainUtf8(res.getInputStream())).getAsJsonObject()));
                    if (stats[0] > 0) nonEmpty++;
                    anims += stats[0];
                    scaleTracks += stats[1];
                    bad += stats[2];
                } catch (Throwable tex) {
                    bad++;
                    note.append("real-read:").append(path).append(';');
                }
            }
            if (bedrockDefs == 0) { error += 1; note.append("no-bedrock-entries;"); }
            if (bad > 0) { error += 1; note.append("real-samples:").append(bad).append(';'); }
            LOG.info("[TLM/model-check] real-scan bedrockEntries={} nonEmptyClips={} animations={} "
                    + "scaleTracks={} bad={}", bedrockDefs, nonEmpty, anims, scaleTracks, bad);
        } catch (Throwable err) {
            error = -1;
            note.append(err.getClass().getName()).append(':').append(err.getMessage());
        }
        if (error > 0.0D || error < -0.5D) {
            modelCheckFailed = true;
            LOG.error("[TLM/model-check] FAIL error={} {}", error, note);
        } else {
            LOG.info("[TLM/model-check] PASS molang+controller+clip+blend all ok");
        }
    }

    private static String drainUtf8(java.io.InputStream in) throws java.io.IOException {
        try (in) {
            return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    /**
     * r45：把一份 clip 的每条动画在 8 个时刻逐骨骼采样，返回
     * {@code {动画数, 带缩放轨道的动画数, 非法样本 (动画, 时刻) 数}}。
     * 非法 = 旋转、位移、缩放出现 NaN/无穷，或缩放不在 [0.01, 50]。
     */
    private static int[] scanRealClip(BedrockClip clip) {
        int[] out = {0, 0, 0};
        if (clip == null || clip.isEmpty()) return out;
        float[] times = {0.0F, 0.25F, 0.5F, 0.75F, 1.0F, 2.0F, 4.0F, 8.0F};
        for (String anim : clip.names()) {
            out[0]++;
            boolean hasScale = false;
            for (float t : times) {
                boolean badHere = false;
                for (var e : clip.sample(anim, t).entrySet()) {
                    var s = e.getValue();
                    if (s.scale != null) hasScale = true;
                    if (!sane(s.rotDeg, false) || !sane(s.pos, false) || !sane(s.scale, true)) badHere = true;
                }
                if (badHere) out[2]++;
            }
            if (hasScale) out[1]++;
        }
        return out;
    }

    private static boolean sane(float[] v, boolean isScale) {
        if (v == null) return true;
        for (float x : v) {
            if (!Float.isFinite(x)) return false;
            if (isScale && (x < 0.01F || x > 50.0F)) return false;
        }
        return true;
    }

    /** {@link com.github.tartaricacid.touhoulittlemaid.client.bedrock.AnimBone} 的最小实现：只记数值。 */
    private static final class ProbeBone
            implements com.github.tartaricacid.touhoulittlemaid.client.bedrock.AnimBone {
        private final String name;
        private float rx, ry, rz, px, py, pz, sx = 1.0F, sy = 1.0F, sz = 1.0F;
        private boolean hidden;

        ProbeBone(String name) { this.name = name; }

        @Override public String name() { return name; }
        @Override public float rotX() { return rx; }
        @Override public void rotX(float rad) { rx = rad; }
        @Override public float rotY() { return ry; }
        @Override public void rotY(float rad) { ry = rad; }
        @Override public float rotZ() { return rz; }
        @Override public void rotZ(float rad) { rz = rad; }
        @Override public float posX() { return px; }
        @Override public void posX(float value) { px = value; }
        @Override public float posY() { return py; }
        @Override public void posY(float value) { py = value; }
        @Override public float posZ() { return pz; }
        @Override public void posZ(float value) { pz = value; }
        @Override public float scaleX() { return sx; }
        @Override public void scaleX(float value) { sx = value; }
        @Override public float scaleY() { return sy; }
        @Override public void scaleY(float value) { sy = value; }
        @Override public float scaleZ() { return sz; }
        @Override public void scaleZ(float value) { sz = value; }
        @Override public boolean hidden() { return hidden; }
        @Override public void hidden(boolean value) { hidden = value; }
        @Override public int ownCubeCount() { return 0; }
        @Override public List<? extends com.github.tartaricacid.touhoulittlemaid.client.bedrock.AnimBone>
                children() { return List.of(); }
        @Override public com.github.tartaricacid.touhoulittlemaid.client.bedrock.AnimBone parent() { return null; }
        @Override public float[] initialTransform() { return new float[0]; }
    }

    /** 本轮展台布下的女仆，供表情刷新与 GUI 取证复用。 */
    private final java.util.List<EntityMaid> showcaseMaids = new java.util.ArrayList<>();

    /**
     * build200：每 tick 把展台女仆钉在布场坐标与朝向上。
     *
     * <p>服务端每 tick 会用权威位置/朝向同步覆盖客户端设置；且 MC 渲染用
     * {@code prevPos + (pos-prevPos)*partialTick} 插值，只写 pos 会在半路画出来。
     * 与 {@link #pinCamera(Minecraft)} 同理，pos 与 prevPos、朝向与 prev 朝向必须
     * 一起钳制，截图那几帧才会稳定显示完整女仆。
     */
    private void pinShowcaseMaids() {
        for (EntityMaid m : showcaseMaids) {
            if (m == null) continue;
            // build227 取证：TLM_SHOWCASE_WALK=1 时注入走路动画状态，复现实机动画态
            // 的渲染（静态展台 limbSwingAmount 恒 0，测不出动画驱动的骨骼错乱）。
            // 方案与 MaidV94Probe v121 走路验证一致。
            if ("1".equals(System.getenv("TLM_SHOWCASE_WALK"))) {
                m.onGround = true;
                m.limbSwingAmount = 0.9F;
                m.prevLimbSwingAmount = 0.9F;
                m.limbSwing += 0.55F;
            }
            m.prevPosX = m.posX;
            m.prevPosY = m.posY;
            m.prevPosZ = m.posZ;
            // build234 背面取证：TLM_SHOWCASE_BACK=1 让女仆背对相机（yaw=camYaw），
            // 用于复现/排查背面视角的白色撕裂与内面穿透。默认仍面朝相机，玩法零影响。
            boolean backMode = "1".equals(System.getenv("TLM_SHOWCASE_BACK"));
            // build235 多角度取证：TLM_SHOWCASE_YAW 任意角度偏移（度），叠加在基础朝向上，
            // 用于验证 cull FRONT 薄片在 45°/90°/135° 等中间视角有无盲区。默认 0，玩法零影响。
            float y = camYaw + (backMode ? 0.0F : 180.0F);
            String yawOffEnv = System.getenv("TLM_SHOWCASE_YAW");
            if (yawOffEnv != null && !yawOffEnv.isEmpty()) {
                try { y += Float.parseFloat(yawOffEnv); } catch (NumberFormatException ignored) {}
            }
            // 固定测试姿态，便于比较抬头时下颌、帽檐和头发的遮挡。
            String pitchEnv = System.getenv("TLM_SHOWCASE_HEAD_PITCH");
            if (pitchEnv != null) {
                try {
                    float pitch = Float.parseFloat(pitchEnv);
                    if (Float.isFinite(pitch)) m.prevRotationPitch = m.rotationPitch = pitch;
                } catch (NumberFormatException ignored) {}
            }
            m.rotationYaw = y;
            m.rotationYawHead = y;
            m.prevRotationYaw = y;
            m.prevRotationYawHead = y;
            m.renderYawOffset = y;
            m.prevRenderYawOffset = y;
            m.motionX = 0.0D;
            m.motionY = 0.0D;
            m.motionZ = 0.0D;
        }
    }

    /** 展台相机点：每 tick 钳制玩家位置，对抗集成服务端的位置同步回拉。 */
    private double camX, camY, camZ;

    /** build211 棋盘取证：石台原点（世界坐标），用于摆放棋盘与计算俯视机位。 */
    private int stageBx, stageBy, stageBz;
    private float camYaw, camPitch;

    /**
     * 把相机钉在展台点。必须同时写 prevPos/prevRotation：MC 渲染实体位置用
     * {@code prevPos + (pos - prevPos) * partialTick} 插值，只写 pos 时 prevPos
     * 还是旧值，渲染帧会把相机插到半路（表现为「相机朝天/钻墙、看不到展台」）。
     */
    private void pinCamera(Minecraft mc) {
        net.minecraft.entity.player.EntityPlayer p = mc.player;
        if (p == null) return;
        p.setPositionAndRotation(camX, camY, camZ, camYaw, camPitch);
        p.prevPosX = camX;
        p.prevPosY = camY;
        p.prevPosZ = camZ;
        p.prevRotationYaw = camYaw;
        p.prevRotationPitch = camPitch;
        // 服务端权威位置也要跟上，否则下一 tick 同步包会把客户端拉回出生点。
        if (mc.getIntegratedServer() != null) {
            for (net.minecraft.entity.player.EntityPlayerMP sp
                    : mc.getIntegratedServer().getPlayerList().getPlayers()) {
                sp.setPositionAndRotation(camX, camY, camZ, camYaw, camPitch);
                sp.prevPosX = camX;
                sp.prevPosY = camY;
                sp.prevPosZ = camZ;
                sp.prevRotationYaw = camYaw;
                sp.prevRotationPitch = camPitch;
            }
        }
    }

    /**
     * r37：相机瞬移 —— 同时写客户端与集成服务端权威位置（含 prevPos/prevRotation），
     * 并让服务端把位置回包发给客户端。只改客户端会在一两 tick 后被服务端同步拉回，
     * 截图就拍到旧机位（之前 46 格远景只拍到天空的根因）。
     */
    private void teleportCamera(Minecraft mc, double x, double y, double z, float yaw, float pitch) {
        net.minecraft.entity.player.EntityPlayer p = mc.player;
        if (p == null) return;
        p.setPositionAndRotation(x, y, z, yaw, pitch);
        p.prevPosX = x;
        p.prevPosY = y;
        p.prevPosZ = z;
        p.prevRotationYaw = yaw;
        p.prevRotationPitch = pitch;
        p.motionX = 0.0D;
        p.motionY = 0.0D;
        p.motionZ = 0.0D;
        if (mc.getIntegratedServer() != null) {
            for (net.minecraft.entity.player.EntityPlayerMP sp
                    : mc.getIntegratedServer().getPlayerList().getPlayers()) {
                sp.setPositionAndRotation(x, y, z, yaw, pitch);
                sp.prevPosX = x;
                sp.prevPosY = y;
                sp.prevPosZ = z;
                sp.prevRotationYaw = yaw;
                sp.prevRotationPitch = pitch;
                sp.motionX = 0.0D;
                sp.motionY = 0.0D;
                sp.motionZ = 0.0D;
                sp.connection.setPlayerLocation(x, y, z, yaw, pitch);
            }
        }
    }

    /**
     * 明亮展台布景：高空正午石台 + 前排三件 3D 家具 + 中排多皮肤女仆静态陈列 +
     * 玩家后退俯视。清掉大片空间确保无墙体遮挡，时间锁 6000（正午）、γ1.5。
     */
    private void buildShowcaseStage(Minecraft mc) {
        net.minecraft.entity.player.EntityPlayer player = mc.player;
        net.minecraft.world.World world = mc.world;
        if (player == null || world == null) return;

        // 与 placeFurnitureStage 完全同一套坐标：玩家当前朝向的前向量，
        // 展台放在玩家正前方，玩家后退俯视。yaw 只算一次，前/右向量自洽。
        // build231 取证：TLM_SHOWCASE_HAT=1 强制 yaw=0，消除存档玩家朝向漂移，
        // 让 A/B 两次运行的机位/女仆位置逐像素一致（确定性对比的前提）。
        boolean hatMode = "1".equals(System.getenv("TLM_SHOWCASE_HAT"));
        float yaw = hatMode ? 0.0F : player.rotationYaw;
        if (CATALOG_SHOTS) {
            yaw = 0;
            mc.gameSettings.hideGUI = true;
        }
        double fx = -net.minecraft.util.math.MathHelper.sin(yaw * 0.017453292F);
        double fz = net.minecraft.util.math.MathHelper.cos(yaw * 0.017453292F);
        double rx = fz, rz = -fx;
        // 展台中心 = 玩家前方 5 格；高度抬到 max(100, 玩家+30) 避开地形遮挡
        double cx = player.posX + fx * 5.0D;
        double cz = player.posZ + fz * 5.0D;
        int bx = net.minecraft.util.math.MathHelper.floor(cx);
        int bz = net.minecraft.util.math.MathHelper.floor(cz);
        // 比玩家高 12 格：避开地表树冠/洞穴遮挡，又不至于进云端吃雾效。
        int by = net.minecraft.util.math.MathHelper.floor(player.posY) + 12;
        this.stageBx = bx;
        this.stageBy = by;
        this.stageBz = bz;

        // 清出 21×21×10 开阔空间 + 铺石台地面（15×11）
        for (int dx = -10; dx <= 10; dx++) {
            for (int dz = -10; dz <= 10; dz++) {
                for (int dy = -2; dy <= 8; dy++) {
                    world.setBlockToAir(new net.minecraft.util.math.BlockPos(bx + dx, by + dy, bz + dz));
                }
            }
        }
        for (int dx = -7; dx <= 7; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                world.setBlockState(new net.minecraft.util.math.BlockPos(bx + dx, by - 1, bz + dz),
                        Blocks.STONE.getDefaultState(), 3);
            }
        }
        // 背景墙放在展台【远离相机】的一侧（+forward）。相机在 -forward 侧朝
        // +forward 看，必须保证「相机 → 女仆/家具 → 墙」的顺序；若墙放在
        // -forward（相机与展台之间）会整面挡住镜头，只剩一堵白墙。
        for (int dx = -7; dx <= 7; dx++) {
            for (int dy = 0; dy <= 5; dy++) {
                // build200：背景墙随家具后移到 forward=+6，始终留在女仆后方，
                // 避免家具/墙挡住镜头；相机在 -forward 侧朝 +forward 看。
                int wx = bx - (int) (rx * dx) + (int) (fx * 6.0D);
                int wz = bz - (int) (rz * dx) + (int) (fz * 6.0D);
                world.setBlockState(new net.minecraft.util.math.BlockPos(wx, by + dy, wz),
                        Blocks.QUARTZ_BLOCK.getDefaultState(), 3);
            }
        }

        // 两件 3D 家具横向排在展台（右向量），女仆再往后半格，避免遮挡
        net.minecraft.block.Block[] furniture = {MaidBlocks.PICNIC_BASKET, MaidBlocks.SNACK_CABINET};
        for (int i = 0; !CATALOG_SHOTS && i < furniture.length; i++) {
            // build200：家具改铺到女仆【后方】（离相机更远的 +forward 侧），
            // 相机在 -forward 侧，forward 值越大离相机越远。原来家具在 forward=0、
            // 女仆在 forward=+1.5，家具正好夹在相机与女仆之间，把女仆下半身挡住，
            // 实机表现为「缺腿 / 缺裙摆」的假象。
            int x = bx + (int) (fx * 3.2D) + (int) (rx * (i == 0 ? -1 : 1) * 1.5D);
            int z = bz + (int) (fz * 3.2D) + (int) (rz * (i == 0 ? -1 : 1) * 1.5D);
            world.setBlockState(new net.minecraft.util.math.BlockPos(x, by, z),
                    furniture[i].getDefaultState(), 3);
        }

        showcaseMaids.clear();
        java.util.List<String> ids = pickShowcaseSkins();
        // build231 取证：hatMode 只放 1 个 Elaina 且横向居中，镜头正对帽顶花环，
        // 避免三女仆横向排布让目标偏出画面中心。
        int maidCount = hatMode ? 1 : 3;
        for (int i = 0; i < maidCount; i++) {
            EntityMaid m = EntityMaid.createTamed(world, player);
            // 女仆站在家具后排（forward +1），横向三等分
            // build200：女仆前移到 forward=+1.0，站到家具(+3.2)与墙(+6)之前，
            // 保证镜头里女仆完整无遮挡。
            // build231：hatMode 时横向偏移为 0（(i-(maidCount-1)/2.0)*2.2，单女仆即 0）。
            double lateral = (i - (maidCount - 1) / 2.0D) * 2.2D;
            m.setPosition(cx + fx * 1.0D + rx * lateral + 0.5D,
                    by + 1.0D, cz + fz * 1.0D + rz * lateral + 0.5D);
            m.setNoAI(true);
            // build200 朝向修正：MC 的 rotationYaw=0 朝 +Z，look=(-sin,cos)。
            // 相机在 -forward 侧、look 朝 +forward；女仆要面朝相机（朝 -forward），
            // 即 look 与相机相反 → rotationYaw = yaw+180（原代码用 yaw，导致女仆背对镜头）。
            m.rotationYaw = yaw + 180.0F;
            // build200：渲染朝向三件套必须一起设，否则 renderYawOffset 残留 0 会让
            // 身体/手臂按默认朝向摆，头部却朝相机，出现「扭头背身」的假象。
            m.rotationYawHead = yaw + 180.0F;
            m.prevRotationYaw = yaw + 180.0F;
            m.prevRotationYawHead = yaw + 180.0F;
            m.renderYawOffset = yaw + 180.0F;
            m.prevRenderYawOffset = yaw + 180.0F;
            if (i < ids.size()) m.setModelId(ids.get(i));
            // build210 取证开关：让展台女仆坐下。坐姿是动画脚本独有的结果
            // （leg 旋转 ±65° + 整体下沉 0.3 格），静态渲染绝对摆不出来，
            // 用来验证「原生引擎真的在跑动画」而不是几何碰巧站得对。
            if ("1".equals(System.getenv("TLM_SHOWCASE_SIT"))) m.setSitting(true);
            world.spawnEntity(m);
            showcaseMaids.add(m);
            LOG.info("[autoshot-showcase] 女仆 #{} skin={} pos=({},{},{})",
                    i, m.getModelId(), m.posX, m.posY, m.posZ);
        }

        // 正午 + 玩家退到展台前方（-forward）8 格、抬高 3 格俯视 20°
        world.setWorldTime(6000L);
        // 客户端 world 是 WorldClient，强转 WorldServer 会 CCE；走集成服务端设时间
        if (mc.getIntegratedServer() != null && mc.getIntegratedServer().getWorld(0) != null) {
            mc.getIntegratedServer().getWorld(0).setWorldTime(6000L);
        }
        player.capabilities.disableDamage = true;
        // build227 取证：TLM_SHOWCASE_CLOSE=1 把相机拉到展台背后贴脸 2 格，
        // 复现用户实机「第三人称贴脸跟随」视角（用户反馈的就是这个机位下错乱）。
        boolean close = "1".equals(System.getenv("TLM_SHOWCASE_CLOSE"));
        float dist = hatMode ? 1.7F : (close ? 2.0F : 6.0F);
        double camHeight = hatMode ? 2.2D : (close ? 1.9D : 1.6D);
        // build231b 取证：允许脚本覆盖相机距离/高度，拍「女仆完整全身 + 展台」全景。
        // 默认行为不变（hatMode 仍是帽顶特写），只有显式设环境变量才生效。
        String dEnv = System.getenv("TLM_SHOWCASE_DIST");
        if (dEnv != null && !dEnv.isBlank()) {
            try { dist = Float.parseFloat(dEnv); } catch (NumberFormatException ignored) {}
        }
        String hEnv = System.getenv("TLM_SHOWCASE_CAMY");
        if (hEnv != null && !hEnv.isBlank()) {
            try { camHeight = Double.parseDouble(hEnv); } catch (NumberFormatException ignored) {}
        }
        if (hatMode && !CATALOG_SHOTS) {
            // 单人近景与实体共用半格偏移，保证衣物左右两侧的观察角相同。
            cx += 0.5;
            cz += 0.5;
        }
        if (CATALOG_SHOTS) {
            cx += 0.5;
            cz += 0.5;
            dist = 2.25F;
            camHeight = 0.55;
            world.setWorldTime(6000L);
        }
        camX = cx - fx * dist;
        camZ = cz - fz * dist;
        // 相机与女仆眼睛同高、pitch=0 平视：准星正对女仆头部，彻底规避
        // 「pitch 正负号在不同版本含义相反」导致的朝天/钻地问题。
        camY = by + camHeight;
        // build200 朝向修正（实机坐标实测）：
        //   MC 中 rotationYaw=0 时 look=(0,+1) 朝 +Z，look(yaw)=(-sin(yaw),cos(yaw))。
        //   相机站在展台 -forward 侧，要看展台必须朝 +forward = (fx,fz)。
        //   令 look(camYaw)=(fx,fz)=(−sin yaw,cos yaw) ⇒ camYaw=yaw。
        //   原代码 camYaw=yaw+180 使相机 look 与「相机→女仆」向量点积 -0.996（完全背对），
        //   所以取证只拍到天空与展台背后的石墙，女仆一个都看不到。
        camYaw = yaw;
        camPitch = 0.0F;
        player.setPositionAndRotation(camX, camY, camZ, camYaw, camPitch);
        LOG.info("[autoshot-showcase] 布场完成: 正午, γ={}, 女仆={}, 家具={}, 相机=({},{},{}) yaw={}",
                mc.gameSettings.gammaSetting, showcaseMaids.size(), furniture.length,
                camX, camY, camZ, yaw);
    }

    /** 挑 3 个差异化的女仆皮肤：优先 geckolib 前缀，确定性排序避免每轮不同。 */
    private java.util.List<String> pickShowcaseSkins() {
        java.util.List<String> out = new java.util.ArrayList<>();
        // 定向取证：TLM_SKIN_IDS=ns:id,ns:id,... 时强制使用指定皮肤（调试第三方包用）。
        // 默认不设该变量时保持原有「优先 geckolib、首/中/尾」逻辑不变。
        String forced = System.getenv("TLM_SKIN_IDS");
        if (forced != null && !forced.isBlank()) {
            for (String id : forced.split(",")) {
                String trimmed = id.trim();
                if (!trimmed.isEmpty()) out.add(trimmed);
            }
            LOG.info("[autoshot-showcase] 展台皮肤(强制指定) = {}", out);
            return out;
        }
        try {
            java.util.List<String> all = com.github.tartaricacid.touhoulittlemaid.client.MaidModelCatalog
                    .get().modelIds();
            java.util.List<String> gecko = all.stream()
                    .filter(s -> s.startsWith("geckolib:"))
                    .sorted()
                    .toList();
            java.util.List<String> pool = gecko.size() >= 3 ? gecko : all.stream().sorted().toList();
            // 均匀取 3 个（首 / 中 / 尾），保证模型差异明显
            int n = pool.size();
            if (n > 0) out.add(pool.get(0));
            if (n > 1) out.add(pool.get(n / 2));
            if (n > 2) out.add(pool.get(n - 1));
        } catch (Throwable t) {
            LOG.warn("[autoshot-showcase] 取皮肤列表失败，使用默认皮肤: {}", t.toString());
        }
        LOG.info("[autoshot-showcase] 展台皮肤 = {}", out);
        return out;
    }

    /**
     * AI 取证：不打开任何 GUI（会暂停整合服务端），只等自检用例按 tick 走完。
     *
     * <p>时间轴按 {@code MaidAiSelfTest} 的预算算：7 个用例合计约 725 tick，
     * 加上场地搭建与用例间隔，1400 tick（约 70 秒）足够。
     */
    private void stepAi(Minecraft mc) {
        if (System.getenv("TLM_AI_SELFTEST_SAVE") != null && phase > 0
                && com.github.tartaricacid.touhoulittlemaid.runtime.MaidAiSelfTest.isCompleted()
                && (phase > 1 || mc.currentScreen instanceof net.minecraft.client.gui.GuiDisconnected)) {
            mc.shutdown();
            return;
        }
        if (phase == 0) {
            if (mc.currentScreen instanceof GuiMainMenu) {
                LOG.info("[autoshot-ai] 主菜单就绪 → 新建干净存档（避免旧世界淹水/残留污染自检）");
                next(1);
                // 传 WorldSettings 强制新建世界：传 null 会去加载旧存档，
                // 旧存档若被上轮自检的淹水场地/实体残留污染，初始条件不确定。
                boolean flat = "flat".equalsIgnoreCase(System.getenv("TLM_TEST_WORLD"));
                net.minecraft.world.WorldType worldType = flat
                        ? net.minecraft.world.WorldType.FLAT : net.minecraft.world.WorldType.DEFAULT;
                String save = System.getenv("TLM_AI_SELFTEST_SAVE");
                String folder = save != null && save.matches("tlm-ai-selftest[.][a-zA-Z0-9]+") ? save : "New World";
                LOG.info("[autoshot-ai] 世界类型 = {}，存档 = {}", flat ? "FLAT（超平坦）" : "DEFAULT（真实地形）", folder);
                net.minecraft.world.WorldSettings settings = new net.minecraft.world.WorldSettings(
                        20261124L,
                        net.minecraft.world.GameType.CREATIVE,
                        false,
                        false,
                        worldType);
                mc.addScheduledTask(() -> mc.launchIntegratedServer(folder, folder, settings));
            }
            return;
        }
        if (phase == 1) {
            if (mc.world == null || mc.player == null) return;
            if (mc.currentScreen != null) {
                mc.displayGuiScreen(null);
                return;
            }
            if (tick > 40) {
                tuneForHeadless(mc);
                LOG.info("[autoshot-ai] 已进入世界 {}，等待自检", mc.world.getWorldInfo().getWorldName());
                next(2);
            }
            return;
        }
        // 世界内：保持无 GUI，按 tick 拍照
        // （r45 界面取证拍攻击目标配置页的那一步例外：配置页必须开着才拍得到）
        if (mc.currentScreen != null && !(UI_SHOTS && uiGuiOpen)) {
            mc.displayGuiScreen(null);
        }
        switch (aiPhase) {
            case 0 -> {
                if (tick > 80) {
                    pendingShot = "ai-01-spawn";
                    aiPhase = 1;
                    tick = 0;
                }
            }
            case 1 -> {
                // 等自检真正跑完（r40 已扩到 62 题），主判据仍是 MaidAiSelfTest.isCompleted()。
                // 兜底上限提到 7200 tick（6 分钟），防止更多用例的总时长超过旧 3600 兜底被中途截图关服。
                if (com.github.tartaricacid.touhoulittlemaid.runtime.MaidAiSelfTest.isCompleted()
                        || tick > 7200) {
                    LOG.info("[autoshot-ai] GECKO swing plays={} samples={}",
                            EntityMaid.SWING_HAND_PLAY_COUNT.get(), EntityMaid.SWING_PREDICATE_TICK.get());
                    // r43：模型引擎数值自检（Molang/控制器/clip resolver/BedrockClip 新格式/pass 掩码），
                    // 确定性数学断言，输出 [TLM/model-check] PASS|FAIL 供日志门禁解析。
                    if ("1".equals(System.getenv("TLM_MODEL_ENGINE_CHECK"))) {
                        checkModelEngine();
                    }
                    pendingShot = "ai-02-mid";
                    aiPhase = 2;
                    tick = 0;
                }
            }
            case 3 -> {
                // r37 取证（顺序）：
                //   ai-05-shrine-front / ai-06-shrine-back：神龛正面 / 背面近景，验证朝向；
                //   ai-04-far：视距调到 6 区块（96 格）后把相机拉到展台前 72 格，
                //     距离已超过默认 64 格 TESR 剔除半径，验证「靠远了不消失」
                //     （Outlands 的 RenderGlobal 无 isGlobalRenderer 通道：只按
                //     getRenderBoundingBox 视锥剔除 + getMaxRenderDistanceSquared 距离剔除）。
                if (mc.player == null) {
                    return;
                }
                if (tick == 2) {
                    // 把时间锁回正午（服务端 + 客户端），避免自检跑完已入夜拍成黑图
                    mc.world.setWorldTime(6000L);
                    if (mc.getIntegratedServer() != null && mc.getIntegratedServer().getWorld(0) != null) {
                        mc.getIntegratedServer().getWorld(0).setWorldTime(6000L);
                    }
                } else if (tick >= 4 && tick <= 12) {
                    // 神龛默认 facing=north（正面朝北 = -Z），相机站在北侧朝南看它；
                    // 每 tick 重钉一次，抵消重力/服务端位置同步。
                    teleportCamera(mc, shrineStageX + 0.5D, shrineStageY + 1.6D,
                            shrineStageZ - 4.2D, 0.0F, 18.0F);
                    if (tick == 10) {
                        pendingShot = "ai-05-shrine-front";
                    }
                } else if (tick >= 14 && tick <= 22) {
                    teleportCamera(mc, shrineStageX + 0.5D, shrineStageY + 1.6D,
                            shrineStageZ + 4.2D, 180.0F, 18.0F);
                    if (tick == 20) {
                        pendingShot = "ai-06-shrine-back";
                    }
                } else if (tick >= 26) {
                    if (tick == 26) {
                        mc.gameSettings.renderDistanceChunks = 6;
                        mc.renderGlobal.loadRenderers();
                    }
                    if (tick >= 28) {
                        double cx = stageCenterX - stageForwardX * 72.0D;
                        double cz = stageCenterZ - stageForwardZ * 72.0D;
                        teleportCamera(mc, cx, stageCenterY + 20.0D, cz, stageYaw, 16.0F);
                    }
                    if (tick == 90) {
                        pendingShot = "ai-04-far";
                    }
                }
                if (tick > 100) {
                    LOG.info("[autoshot-furniture] 家具取证结束，关闭客户端");
                    mc.shutdown();
                }
            }
            default -> {
                // 家具建模取证：自检跑完后，在玩家面前排开三个家具方块并拍特写。
                // 验证 garage_kit / picnic_basket / snack_cabinet 的 Bedrock 3D 网格
                // 真机可见（用户反馈「只有贴图、放出来没有建模」）。
                if (FURNITURE_PROBE) {
                    if (!furniturePlaced && tick > 20) {
                        try {
                            placeFurnitureStage(mc);
                            furniturePlaced = true;
                            tick = 0;
                        } catch (Throwable t) {
                            LOG.error("[autoshot-furniture] 布场失败", t);
                            LOG.info("[autoshot-ai] 关闭客户端");
                            mc.shutdown();
                        }
                    } else if (furniturePlaced && tick > 6) {
                        pendingShot = "ai-03-furniture";
                        furniturePlaced = false;  // 防止 repeat
                        aiPhase = 3;
                        tick = 0;
                    }
                    return;
                }
                if (UI_SHOTS) {
                    stepUiShots(mc);
                    return;
                }
                if (tick > 900) {
                    LOG.info("[autoshot-ai] AI 取证结束，关闭客户端");
                    mc.shutdown();
                }
            }
        }
    }

    /**
     * r45 界面取证的状态机（{@link #UI_SHOTS}）。每步用 {@link #uiTick} 计时，
     * {@code uiTick == N} 的那一 tick 触发动作；{@link #pendingShot} 在渲染帧末落盘。
     * 顶部有 1200 tick 的总兜底，任何一步卡住都会关服，不会把这一轮真机跑挂。
     *
     * <p>步骤：0 布场 → 1 备好御币与 P 点 → 2 拍 P 点 → 3 拍操作提示 → 4 服务端写任务与
     * 攻击目标表 → 5 等同步后开攻击目标页 → 6 拍 → 7 开全局配置页 → 8 拍 →
     * 9 / 10 同一机位同一女仆拍「关键帧扩展语义」开 / 关。
     */
    private void stepUiShots(Minecraft mc) {
        if (mc.world == null || mc.player == null) return;
        uiTick++;
        if (++uiTotal > 1200) {
            LOG.error("[TLM/ui-shot] FAIL 超时：uiStep={} 已拍 {} 张，关闭客户端", uiStep, uiShots);
            mc.shutdown();
            return;
        }
        // 女仆在服务端生成：等生成包到了，再按实体 id 取客户端那份（与配置页的查找方式一致）
        if (uiMaid == null && uiMaidServerId >= 0
                && mc.world.getEntityByID(uiMaidServerId) instanceof EntityMaid synced) {
            uiMaid = synced;
            LOG.info("[TLM/ui-shot] 客户端已收到女仆 entityId={} model={}",
                    synced.getEntityId(), synced.getModelId());
            if (uiStep == 1) uiTick = 0;
        }
        try {
            switch (uiStep) {
                case 0 -> {
                    // 等 ai-02-mid 那张落盘再布场，别把自检的收尾画面挡掉
                    if (tick < 20 || pendingShot != null) return;
                    uiCfgExtended = TouhouLittleMaid.BEDROCK_CLIP_EXTENDED;
                    // 新建世界的「WASD 移动」教程气泡会盖在界面右上角，取证期间关掉
                    try {
                        mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
                    } catch (Throwable ignored) {
                        // 关不掉也只是画面右上角多一块气泡
                    }
                    buildUiStage(mc);
                    uiStep = 1;
                    uiTick = 0;
                }
                case 1 -> {
                    pinUiScene(mc);
                    if (uiMaid == null) return;   // 生成包未到；超过总兜底会自动关服
                    // 进场就把御币和 P 点准备好：P 点走真实的 服务端 set → 包 → clientValue 链路
                    if (uiTick == 1) {
                        holdItem(mc, new ItemStack(
                                com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.HAKUREI_GOHEI));
                        onServer(mc, (sw, sp) -> com.github.tartaricacid.touhoulittlemaid.data.MaidPower
                                .set(sp, 3.42F));
                    }
                    // 等模型贴图加载 + 服务端把位置 / P 点同步过来
                    if (uiTick > 60) { uiStep = 2; uiTick = 0; }
                }
                case 2 -> {
                    pinUiScene(mc);
                    if (uiTick == 20) {
                        LOG.info("[TLM/ui-shot] power-hud held={} power={} thirdPerson={} hideGUI={}",
                                mc.player.getHeldItemMainhand(),
                                com.github.tartaricacid.touhoulittlemaid.data.MaidPower.clientValue,
                                mc.gameSettings.thirdPersonView, mc.gameSettings.hideGUI);
                        pendingShot = "ui-01-power-hud";
                        uiShots++;
                    }
                    if (uiTick > 40 && pendingShot == null) {
                        holdItem(mc, new ItemStack(net.minecraft.init.Items.GOLDEN_APPLE));
                        uiStep = 3;
                        uiTick = 0;
                        uiAimTries = 0;
                    }
                }
                case 3 -> {
                    pinUiScene(mc);
                    // 准星必须真的命中女仆（mc.objectMouseOver 是渲染帧里算的）：
                    // 没命中就上下微调俯仰，最多试 12 次
                    var hit = mc.objectMouseOver;
                    boolean onMaid = hit != null && hit.typeOfHit == net.minecraft.util.math.RayTraceResult.Type.ENTITY
                            && hit.entityHit == uiMaid;
                    if (!onMaid && uiTick % 5 == 0 && uiAimTries < 12) {
                        uiPitch += (uiAimTries & 1) == 0 ? 2.0F : -3.0F;
                        uiAimTries++;
                    }
                    if ((onMaid && uiTick >= 10) || uiTick > 120) {
                        LOG.info("[TLM/ui-shot] tips hit={} held={} pitch={} tries={}",
                                onMaid, mc.player.getHeldItemMainhand(), uiPitch, uiAimTries);
                        pendingShot = "ui-02-tips";
                        uiShots++;
                        uiStep = 4;
                        uiTick = 0;
                    }
                }
                case 4 -> {
                    pinUiScene(mc);
                    if (uiTick > 20 && pendingShot == null) {
                        holdItem(mc, ItemStack.EMPTY);
                        // 任务 id 与攻击目标表在服务端写，经数据槽同步到客户端（与正常玩法同一条链路）
                        onServer(mc, (sw, sp) -> {
                            if (!(sw.getEntityByID(uiMaidServerId) instanceof EntityMaid m)) return;
                            m.setTaskId("attack");
                            for (String id : UI_ATTACK_IDS) {
                                m.setAttackType(id, attackTypeOf(id));
                            }
                        });
                        uiStep = 5;
                        uiTick = 0;
                    }
                }
                case 5 -> {
                    pinUiScene(mc);
                    // 等客户端真的收到任务 id 与整张攻击目标表再开页
                    boolean synced = uiMaid != null && "attack".equals(uiMaid.getTaskId())
                            && uiMaid.syncedAttackGroups().size() == UI_ATTACK_IDS.length;
                    if ((synced && uiTick >= 10) || uiTick > 100) {
                        LOG.info("[TLM/ui-shot] attack-panel opening task={} groups={}",
                                uiMaid == null ? "?" : uiMaid.getTaskId(),
                                uiMaid == null ? -1 : uiMaid.syncedAttackGroups().size());
                        openUiScreen(mc, new GuiMaidTaskConfig(
                                MaidScreenFactory.newSession(uiMaidServerId)));
                        uiStep = 6;
                    }
                }
                case 6 -> shotUiScreen(mc, "ui-03-attack-panel", 7);
                case 7 -> {
                    if (uiTick >= 10) {
                        LOG.info("[TLM/ui-shot] global-config opening entries={}",
                                com.github.tartaricacid.touhoulittlemaid.playbook.MaidGlobalConfigSpec
                                        .ENTRIES.size());
                        openUiScreen(mc, new GuiGlobalConfig(MaidScreenFactory.newSession(uiMaidServerId)));
                        uiStep = 8;
                    }
                }
                case 8 -> shotUiScreen(mc, "ui-04-global-config", 9);
                case 9 -> {
                    pinUiScene(mc);
                    if (uiTick == 1) {
                        // A/B 换成目录里第一个原生 BEDROCK 模型：关键帧扩展只作用于这条渲染链
                        var def = firstBedrockDef();
                        if (def != null) uiMaid.setModelId(def.modelId());
                        TouhouLittleMaid.BEDROCK_CLIP_EXTENDED = true;
                        LOG.info("[TLM/ui-shot] ab-model={} bedrock={} clipEmpty={}", uiMaid.getModelId(),
                                def != null,
                                def == null || MaidModelCatalog.get().bedrockClip(def).isEmpty());
                    }
                    if (uiTick == 60) {
                        LOG.info("[TLM/ui-shot] ab-scale-on extended={}", BedrockClip.isExtended());
                        pendingShot = "ab-scale-on";
                        uiShots++;
                    }
                    if (uiTick > 80 && pendingShot == null) {
                        // 与全局配置 GUI 同一条路径：改开关 → 下一帧渲染时 syncToggles 作废旧 clip
                        TouhouLittleMaid.BEDROCK_CLIP_EXTENDED = false;
                        uiStep = 10;
                        uiTick = 0;
                    }
                }
                case 10 -> {
                    pinUiScene(mc);
                    if (uiTick == 40) {
                        LOG.info("[TLM/ui-shot] ab-scale-off extended={}", BedrockClip.isExtended());
                        pendingShot = "ab-scale-off";
                        uiShots++;
                    }
                    if (uiTick > 60 && pendingShot == null) {
                        uiStep = 11;
                        uiTick = 0;
                    }
                }
                default -> {
                    TouhouLittleMaid.BEDROCK_CLIP_EXTENDED = uiCfgExtended;
                    LOG.info("[TLM/ui-shot] 界面取证结束，共 {} 张，关闭客户端", uiShots);
                    mc.shutdown();
                }
            }
        } catch (Throwable t) {
            // 取证流程不参与判定：出错就记下来跳过后面所有配置页步骤、直接去拍 A/B，
            // 别让整个 run 卡死；开关一律还原成布场前的值
            LOG.error("[TLM/ui-shot] FAIL uiStep={} 抛异常，跳过后续界面步骤", uiStep, t);
            if (mc.currentScreen != null) mc.displayGuiScreen(null);
            uiGuiOpen = false;
            TouhouLittleMaid.BEDROCK_CLIP_EXTENDED = uiCfgExtended;
            uiStep = uiStep < 9 ? 9 : uiStep + 1;
            uiTick = 0;
        }
    }

    private static com.github.tartaricacid.touhoulittlemaid.playbook.MonsterType26 attackTypeOf(String id) {
        return switch (id) {
            case "minecraft:spider", "minecraft:enderman", "minecraft:zombie_pigman" ->
                    com.github.tartaricacid.touhoulittlemaid.playbook.MonsterType26.NEUTRAL;
            case "minecraft:wolf" ->
                    com.github.tartaricacid.touhoulittlemaid.playbook.MonsterType26.FRIENDLY;
            default -> com.github.tartaricacid.touhoulittlemaid.playbook.MonsterType26.HOSTILE;
        };
    }

    /** 打开一张配置页（包一层，见 {@link ParkedMouseScreen}），记下开页时刻。 */
    private void openUiScreen(Minecraft mc, net.minecraft.client.gui.GuiScreen screen) {
        mc.displayGuiScreen(new ParkedMouseScreen(screen));
        uiGuiOpen = true;
        uiOpenedAt = uiTick;
    }

    /** 配置页开着时的节奏：打开后 40 tick 拍一张，落盘后再关页；超过 120 tick 强制关。 */
    private void shotUiScreen(Minecraft mc, String name, int next) {
        int since = uiTick - uiOpenedAt;
        if (since == 40) {
            pendingShot = name;
            uiShots++;
        }
        if ((since > 60 && pendingShot == null) || since > 120) {
            mc.displayGuiScreen(null);
            uiGuiOpen = false;
            uiStep = next;
            uiTick = 0;
        }
    }

    /**
     * r45 界面取证布场：正午高空石台（避开自检留下的地形 / 水位 / 残留实体），
     * 玩家站石台一端平视，女仆站在正前方 3 格、面向镜头，身后一道石英墙做背景。
     * 石台在客户端与服务端各铺一份（服务端那份让服务端玩家与女仆站得住）。
     *
     * <p><b>女仆必须在服务端生成</b>：客户端本地 {@code spawnEntity} 的实体不进客户端的
     * 实体 id 索引，配置页按会话里的 id 找不到她，会回落成只读的普通页面（r45 第一轮
     * 真机拍到的就是这个假象）。服务端生成 → 生成包 → 客户端实体，与正常玩法同链路。
     */
    private void buildUiStage(Minecraft mc) {
        net.minecraft.entity.player.EntityPlayer player = mc.player;
        int bx = net.minecraft.util.math.MathHelper.floor(player.posX) + 64;
        int bz = net.minecraft.util.math.MathHelper.floor(player.posZ);
        int by = 120;
        // 相机 yaw=0 朝 +Z；女仆中心 (bx+0.5, by+0.75, bz+3.5)，眼睛到女仆中心 3 格
        uiCamX = bx + 0.5D;
        uiCamY = by;
        uiCamZ = bz + 0.5D;
        uiMaidX = bx + 0.5D;
        uiMaidY = by;
        uiMaidZ = bz + 3.5D;
        uiPitch = (float) Math.toDegrees(Math.atan2(1.62D - 0.75D, 3.0D));

        java.util.List<net.minecraft.util.math.BlockPos> air = new java.util.ArrayList<>();
        java.util.List<net.minecraft.util.math.BlockPos> floor = new java.util.ArrayList<>();
        java.util.List<net.minecraft.util.math.BlockPos> wall = new java.util.ArrayList<>();
        for (int dx = -10; dx <= 10; dx++) {
            for (int dz = -10; dz <= 10; dz++) {
                for (int dy = -2; dy <= 8; dy++) {
                    air.add(new net.minecraft.util.math.BlockPos(bx + dx, by + dy, bz + dz));
                }
            }
        }
        for (int dx = -7; dx <= 7; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                floor.add(new net.minecraft.util.math.BlockPos(bx + dx, by - 1, bz + dz));
            }
        }
        for (int dx = -7; dx <= 7; dx++) {
            for (int dy = 0; dy <= 5; dy++) {
                wall.add(new net.minecraft.util.math.BlockPos(bx + dx, by + dy, bz + 9));
            }
        }
        mc.world.setWorldTime(6000L);
        for (var p : air) mc.world.setBlockToAir(p);
        for (var p : floor) mc.world.setBlockState(p, Blocks.STONE.getDefaultState(), 3);
        for (var p : wall) mc.world.setBlockState(p, Blocks.QUARTZ_BLOCK.getDefaultState(), 3);
        var server = mc.getIntegratedServer();
        if (server != null) {
            server.addScheduledTask(() -> {
                var sw = server.getWorld(0);
                if (sw == null) return;
                sw.setWorldTime(6000L);
                for (var p : air) sw.setBlockToAir(p);
                for (var p : floor) sw.setBlockState(p, Blocks.STONE.getDefaultState(), 3);
                for (var p : wall) sw.setBlockState(p, Blocks.QUARTZ_BLOCK.getDefaultState(), 3);
            });
            // 石台之后（同一队列，先铺后生成）在服务端生成女仆
            onServer(mc, (sw, sp) -> {
                EntityMaid m = EntityMaid.createTamed(sw, sp);
                m.setPosition(uiMaidX, uiMaidY, uiMaidZ);
                m.setNoAI(true);
                // 女仆面向镜头：yaw=0 朝 +Z，镜头在 -Z 侧 → 180。渲染朝向三件套一起设。
                m.rotationYaw = 180.0F;
                m.rotationYawHead = 180.0F;
                m.renderYawOffset = 180.0F;
                sw.spawnEntity(m);
                uiMaidServerId = m.getEntityId();
            });
        }
        teleportCamera(mc, uiCamX, uiCamY, uiCamZ, 0.0F, uiPitch);
        LOG.info("[TLM/ui-shot] 布场完成: 石台=({},{},{}) 相机=({},{},{}) pitch={} server={}",
                bx, by, bz, uiCamX, uiCamY, uiCamZ, uiPitch, server != null);
    }

    /** 界面取证每 tick 把相机与女仆钉回布场坐标（服务端位置同步会覆盖客户端设置）。 */
    private void pinUiScene(Minecraft mc) {
        teleportCamera(mc, uiCamX, uiCamY, uiCamZ, 0.0F, uiPitch);
        // 主手物品被服务端同步回空时立即补回（HUD 读的是客户端这份）
        ItemStack held = mc.player.getHeldItemMainhand();
        if (uiWant != null && !ItemStack.areItemStacksEqual(held, uiWant)) {
            mc.player.inventory.mainInventory.set(mc.player.inventory.currentItem, uiWant.copy());
        }
        if (uiMaid == null || uiMaid.isDead) return;
        uiMaid.setPosition(uiMaidX, uiMaidY, uiMaidZ);
        uiMaid.prevPosX = uiMaid.posX;
        uiMaid.prevPosY = uiMaid.posY;
        uiMaid.prevPosZ = uiMaid.posZ;
        uiMaid.prevRotationYaw = uiMaid.rotationYaw;
        uiMaid.prevRotationYawHead = uiMaid.rotationYawHead;
        uiMaid.prevRenderYawOffset = uiMaid.renderYawOffset;
        uiMaid.motionX = 0.0D;
        uiMaid.motionY = 0.0D;
        uiMaid.motionZ = 0.0D;
    }

    /** 主手换成指定物品：客户端立即生效，服务端同步一份，避免下一 tick 被同步回去。 */
    private void holdItem(Minecraft mc, ItemStack stack) {
        uiWant = stack;
        mc.player.inventory.mainInventory.set(mc.player.inventory.currentItem, stack.copy());
        onServer(mc, (sw, sp) -> sp.inventory.mainInventory.set(sp.inventory.currentItem, stack.copy()));
    }

    /** 在整合服务端线程上执行（单人世界的世界 / 玩家数据只能在那里改）。 */
    private static void onServer(Minecraft mc,
                                 java.util.function.BiConsumer<net.minecraft.world.WorldServer,
                                         net.minecraft.entity.player.EntityPlayerMP> action) {
        var server = mc.getIntegratedServer();
        if (server == null) return;
        server.addScheduledTask(() -> {
            var sw = server.getWorld(0);
            if (sw == null) return;
            for (var sp : server.getPlayerList().getPlayers()) action.accept(sw, sp);
        });
    }

    /** 目录里第一个原生 BEDROCK 模型（关键帧扩展只作用于这条渲染链）。 */
    private static MaidModelCatalog.Def firstBedrockDef() {
        var catalog = MaidModelCatalog.get();
        for (String id : catalog.modelIds()) {
            var cand = catalog.findOrDefault(id);
            if (cand != null && cand.isBedrock()) return cand;
        }
        return null;
    }

    /**
     * 取证用包装屏：内部页面照常初始化与绘制，只是绘制坐标传画面外的点。
     * 截图时鼠标正好停在屏幕中央、也就是面板上，悬浮提示会盖住半张配置页。
     * 只在 {@link #UI_SHOTS} 里用，不转发鼠标键盘输入。
     */
    private static final class ParkedMouseScreen extends net.minecraft.client.gui.GuiScreen {
        private final net.minecraft.client.gui.GuiScreen inner;

        ParkedMouseScreen(net.minecraft.client.gui.GuiScreen inner) { this.inner = inner; }

        @Override
        public void initGui() {
            inner.setWorldAndResolution(this.mc, this.width, this.height);
        }

        @Override
        public void updateScreen() {
            inner.updateScreen();
        }

        @Override
        public void drawScreen(int mouseX, int mouseY, float partialTicks) {
            inner.drawScreen(-1000, -1000, partialTicks);
        }

        @Override
        public boolean doesGuiPauseGame() { return true; }

        @Override
        public void onGuiClosed() {
            inner.onGuiClosed();
        }
    }

    /**
     * 家具建模取证专用布场：在玩家正前方铺一座 3×5 的干燥石台，台上并排放
     * picnic_basket / snack_cabinet，玩家后退俯视拍特写。
     * 自检结束后调用，不影响 AI 用例；只在此探针开启时触发。
     */
    private void placeFurnitureStage(Minecraft mc) {
        net.minecraft.entity.player.EntityPlayer player = mc.player;
        net.minecraft.world.World world = mc.world;
        if (player == null || world == null) return;

        int bx = net.minecraft.util.math.MathHelper.floor(player.posX);
        // 抬到高空开阔处：出生点地形复杂（洞穴/墙体遮挡），在 y=100 布场保证
        // 视野无遮挡、天空光照充足，截图能清楚看到家具 3D 网格。
        int by = Math.max(100, net.minecraft.util.math.MathHelper.floor(player.posY) + 30);
        int bz = net.minecraft.util.math.MathHelper.floor(player.posZ);
        // 玩家朝向正前方的水平方向
        float yaw = player.rotationYaw;
        // 清空大范围空间，确保无墙体遮挡
        for (int dx = -12; dx <= 12; dx++) {
            for (int dz = -12; dz <= 12; dz++) {
                for (int dy = -1; dy <= 7; dy++) {
                    world.setBlockToAir(new net.minecraft.util.math.BlockPos(bx + dx, by + dy, bz + dz));
                }
            }
        }
        mc.gameSettings.gammaSetting = 1.5F;
        double fx = -net.minecraft.util.math.MathHelper.sin(yaw * 0.017453292F);
        double fz = net.minecraft.util.math.MathHelper.cos(yaw * 0.017453292F);

        // 2 个方块放在玩家前方 4 格、横向 -1/1
        net.minecraft.util.math.BlockPos[] spots = new net.minecraft.util.math.BlockPos[2];
        double px = player.posX + fx * 4.0D;
        double pz = player.posZ + fz * 4.0D;
        double rx = fz;   // 右向量
        double rz = -fx;
        net.minecraft.block.Block[] blocks = {MaidBlocks.PICNIC_BASKET, MaidBlocks.SNACK_CABINET};
        for (int i = 0; i < 2; i++) {
            int x = net.minecraft.util.math.MathHelper.floor(px + rx * (i == 0 ? -1 : 1) * 1.5D);
            int z = net.minecraft.util.math.MathHelper.floor(pz + rz * (i == 0 ? -1 : 1) * 1.5D);
            // 铺实心基座 + 清上方空间，保证干燥、家具不陷方块
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    world.setBlockState(new net.minecraft.util.math.BlockPos(x + dx, by - 1, z + dz),
                            Blocks.STONE.getDefaultState(), 3);
                    world.setBlockToAir(new net.minecraft.util.math.BlockPos(x + dx, by, z + dz));
                    world.setBlockToAir(new net.minecraft.util.math.BlockPos(x + dx, by + 1, z + dz));
                }
            }
            spots[i] = new net.minecraft.util.math.BlockPos(x, by, z);
            world.setBlockState(spots[i], blocks[i].getDefaultState(), 3);
        }
        // r36 探针扩展：后排再摆 书架/电脑/键盘、信标、稻草人、墓碑，验证
        // Bedrock 3D 模型 + CUTOUT 层 + 墓碑渲染；玩家手里拿御币验证 3D 手持模型。
        net.minecraft.block.Block[] extra = {MaidBlocks.BOOKSHELF, MaidBlocks.COMPUTER,
                MaidBlocks.KEYBOARD, MaidBlocks.MAID_BEACON, MaidBlocks.SCARECROW,
                MaidBlocks.MODEL_SWITCHER};

        double ex = px + fx * 3.2D;
        double ez = pz + fz * 3.2D;
        for (int i = 0; i < extra.length; i++) {
            int x = net.minecraft.util.math.MathHelper.floor(ex + rx * (i - 2.5) * 2.0D);
            int z = net.minecraft.util.math.MathHelper.floor(ez + rz * (i - 2.5) * 2.0D);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    world.setBlockState(new net.minecraft.util.math.BlockPos(x + dx, by - 1, z + dz),
                            Blocks.STONE.getDefaultState(), 3);
                    for (int dy = 0; dy <= 3; dy++) {
                        world.setBlockToAir(new net.minecraft.util.math.BlockPos(x + dx, by + dy, z + dz));
                    }
                }
            }
            world.setBlockState(new net.minecraft.util.math.BlockPos(x, by, z),
                    extra[i].getDefaultState(), 3);
        }
        // r37 取证：神龛放在后阵北侧 10.5 格的空地上（离后阵 5 格以上，
        // 这样北侧机位看向神龛正面时不会被电脑/书架挡住视线）
        int sxp = net.minecraft.util.math.MathHelper.floor(ex - rx * 10.5D);
        int szp = net.minecraft.util.math.MathHelper.floor(ez - rz * 10.5D);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                world.setBlockState(new net.minecraft.util.math.BlockPos(sxp + dx, by - 1, szp + dz),
                        Blocks.STONE.getDefaultState(), 3);
                for (int dy = 0; dy <= 3; dy++) {
                    world.setBlockToAir(new net.minecraft.util.math.BlockPos(sxp + dx, by + dy, szp + dz));
                }
            }
        }
        world.setBlockState(new net.minecraft.util.math.BlockPos(sxp, by, szp),
                MaidBlocks.SHRINE.getDefaultState(), 3);
        // 墓碑放在最右侧（+rx 方向再远一点），主人 = 当前玩家
        int tx = net.minecraft.util.math.MathHelper.floor(px + rx * 4.5D + fx * 3.2D);
        int tz = net.minecraft.util.math.MathHelper.floor(pz + rz * 4.5D + fz * 3.2D);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                world.setBlockState(new net.minecraft.util.math.BlockPos(tx + dx, by - 1, tz + dz),
                        Blocks.STONE.getDefaultState(), 3);
                world.setBlockToAir(new net.minecraft.util.math.BlockPos(tx + dx, by, tz + dz));
                world.setBlockToAir(new net.minecraft.util.math.BlockPos(tx + dx, by + 1, tz + dz));
            }
        }
        com.github.tartaricacid.touhoulittlemaid.entity.EntityTombstone tomb =
                new com.github.tartaricacid.touhoulittlemaid.entity.EntityTombstone(world,
                        player.getUniqueID(), tx + 0.5D, by, tz + 0.5D);
        tomb.setMaidName(new net.minecraft.util.text.TextComponentString("Maid"));
        world.spawnEntity(tomb);
        // 手里的御币：验证第一人称 3D 手持模型（hotbar 槽 0）
        net.minecraft.item.ItemStack gohei = new net.minecraft.item.ItemStack(
                com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.HAKUREI_GOHEI);
        player.inventory.mainInventory.set(0, gohei);
        player.inventory.currentItem = 0;

        // r36b：为验证朝向，两件家具分别朝向 西/东；零食柜上方放蛋糕 → 显示 full 部件。
        world.setBlockState(spots[1].up(), net.minecraft.init.Blocks.CAKE.getDefaultState(), 3);
        world.setBlockState(spots[0], MaidBlocks.PICNIC_BASKET.getDefaultState()
                .withProperty(net.minecraft.block.BlockHorizontal.FACING, net.minecraft.util.EnumFacing.WEST), 3);
        world.setBlockState(spots[1], MaidBlocks.SNACK_CABINET.getDefaultState()
                .withProperty(net.minecraft.block.BlockHorizontal.FACING, net.minecraft.util.EnumFacing.EAST), 3);

        // r37 取证锚点：记下神龛位置与展台中心/朝向，供后续近景与远景截图定位。
        shrineStageX = sxp;
        shrineStageY = by;
        shrineStageZ = szp;
        stageCenterX = px;
        stageCenterY = by;
        stageCenterZ = pz;
        stageForwardX = fx;
        stageForwardZ = fz;
        stageYaw = yaw;

        // 正午 + 玩家退到阵列前方 6 格、抬高 3 格俯视，保证能看清 3 个家具
        world.setWorldTime(6000L);
        double standX = px - fx * 6.0D;
        double standZ = pz - fz * 6.0D;
        player.setPositionAndRotation(standX, by + 3.0D, standZ, yaw, 20.0F);
        LOG.info("[autoshot-furniture] 已布场 3 个家具: {} / {} / {}，玩家站位 ({},{},{})，时间={}",
                spots[0], spots[1], spots[2], standX, by + 3.0D, standZ, world.getWorldTime());
    }

    /**
     * 把渲染负担压到最低。
     *
     * <p>AI 自检完全不需要画面质量，但软件渲染（无 GPU 的 Xvfb）里视距和
     * 平滑光照占了绝大部分 CPU。这里把视距降到 2 区块、关掉云雾与粒子，
     * 让服务端 tick 拿到足够的时间片 —— 之前那些「用例超时、结果时好时坏」
     * 有一部分就是渲染把服务端饿出来的。
     */
    private void tuneForHeadless(Minecraft mc) {
        if (aiTuned) return;
        aiTuned = true;
        mc.gameSettings.renderDistanceChunks = 2;
        mc.gameSettings.fancyGraphics = false;
        mc.gameSettings.ambientOcclusion = 0;
        mc.gameSettings.particleSetting = 2;
        mc.gameSettings.clouds = 0;
        mc.gameSettings.entityShadows = false;
        mc.renderGlobal.loadRenderers();
        LOG.info("[autoshot-ai] 画质已下调：视距=2 区块，粒子/云雾/阴影关闭");
    }

    private void next(int nextPhase) {
        phase = nextPhase;
        tick = 0;
    }

    /**
     * {@code GuiContainerCreative#setCurrentCreativeTab} 私有，只能反射。
     * r18：正式环境类名/方法名是 SRG（func_147050_b），字符串反射不会被 remap，
     * 所以 MCP 名之后要再试 SRG 名。
     */
    private void selectTab(GuiContainerCreative gui, CreativeTabs tab) throws Exception {
        Method m = null;
        for (String name : new String[]{"setCurrentCreativeTab", "func_147050_b"}) {
            try {
                m = GuiContainerCreative.class.getDeclaredMethod(name, CreativeTabs.class);
                break;
            } catch (NoSuchMethodException ignored) {
                // 试下一个名字
            }
        }
        if (m == null) throw new NoSuchMethodException("setCurrentCreativeTab/func_147050_b");
        m.setAccessible(true);
        if (Modifier.isStatic(m.getModifiers())) {
            m.invoke(null, tab);
        } else {
            m.invoke(gui, tab);
        }
    }

    /** 统计当前页签实际装了多少物品（排查「注册 66 个但页签只显示 45 个」）。 */
    private void logTabContents() {
        try {
            // r18：MCP 名 basicInventory / 运行时 SRG 名 field_147060_v 都试
            Field bf = null;
            for (String name : new String[]{"basicInventory", "field_147060_v"}) {
                try {
                    bf = GuiContainerCreative.class.getDeclaredField(name);
                    break;
                } catch (NoSuchFieldException ignored) {
                    // 试下一个名字
                }
            }
            if (bf == null) return;
            bf.setAccessible(true);
            Object inv = bf.get(null);
            if (!(inv instanceof net.minecraft.inventory.InventoryBasic basic)) {
                return;
            }
            int total = basic.getSizeInventory();
            int filled = 0;
            for (int i = 0; i < total; i++) {
                if (!basic.getStackInSlot(i).isEmpty()) {
                    filled++;
                }
            }
            LOG.info("[autoshot] 页签容量={} 实际物品={} 需要滚动={}", total, filled, filled > 45);
            dumpMissingFromTab();
        } catch (Throwable t) {
            LOG.warn("[autoshot] 统计页签物品失败: {}", t.toString());
        }
    }

    /** 页签实际能显示哪些物品、哪些注册了却进不去（排查 66 注册 vs 45 显示）。 */
    private void dumpMissingFromTab() {
        try {
            net.minecraft.util.NonNullList<net.minecraft.item.ItemStack> list =
                    net.minecraft.util.NonNullList.create();
            MaidsCreativeTab.INSTANCE.displayAllRelevantItems(list);
            LOG.info("[autoshot] 页签可显示物品总数={}", list.size());

            java.util.Set<String> shown = new java.util.HashSet<>();
            for (net.minecraft.item.ItemStack s : list) {
                net.minecraft.util.ResourceLocation rn = s.getItem().getRegistryName();
                if (rn != null) {
                    shown.add(rn.getPath());
                }
            }
            int missing = 0;
            for (net.minecraft.item.Item item : net.minecraftforge.fml.common.registry.ForgeRegistries.ITEMS) {
                net.minecraft.util.ResourceLocation rn = item.getRegistryName();
                if (rn == null || !rn.getNamespace().equals("touhou_little_maid")) {
                    continue;
                }
                if (!shown.contains(rn.getPath())) {
                    missing++;
                    LOG.info("[autoshot] 未进入页签: {}", rn.getPath());
                }
            }
            LOG.info("[autoshot] 注册但不在页签的物品数={}", missing);
        } catch (Throwable t) {
            LOG.warn("[autoshot] 统计缺失物品失败: {}", t.toString());
        }
    }

    /**
     * 取证期间把除 {@link #maid} 外的女仆全部设为不可见。
     *
     * <p>存档里另一只女仆可能站在镜头前把验证对象完全挡住（build186 的
     * b03 就是这样：画面中央是另一只没背包的女仆，被误判成「模型没渲染」）。
     * 客户端实体列表会随区块加载变化，所以每 tick 清一次，不能只做一次。
     */
    private void hideOtherMaids(Minecraft mc) {
        if (mc.world == null || maid == null) return;
        // 不能用 setInvisible：它写的是 dataManager 的 FLAGS，服务端每 tick
        // 都会把客户端值覆盖回去（实测隐藏后画面里照样站着）。直接从客户端
        // 世界移除，渲染层立刻不再遍历到它。
        java.util.List<EntityMaid> others = mc.world.getEntities(EntityMaid.class,
                e -> e != null && e != maid && e.isEntityAlive());
        for (EntityMaid other : others) {
            mc.world.removeEntity(other);
        }
    }

    /**
     * 把女仆钉在玩家正前方 3 格，并固定朝向。
     *
     * <p>背包模型只存在于女仆背后，GUI 的正面立绘拍不到；只有绕到世界里的
     * 背面视角才能验证「模型是否渲染、是否贴在背上、高度是否正确」。
     * 单人整合服务器的位置权威在服务端，客户端每 tick 设置一次才能保持
     * 截图瞬间的姿态（女仆 AI 自己也会走动）。
     *
     * @param backToPlayer true = 女仆与玩家同向，镜头看到背面；false = 面对镜头
     */
    private void pinMaid(Minecraft mc, boolean backToPlayer) {
        if (maid == null || mc.player == null || mc.world == null) return;

        // 【不动玩家，只清出视线通道】
        //
        // 之前把玩家 setPosition 到空中摄像台，单人服务端反复拉回 + 掉落，
        // 连续两轮拍到「You died」。玩家位置是全流程里最不该碰的状态。
        // 现在保持玩家原地，只在他面朝的方向清一条 1×3 宽、5 格高的通道，
        // 女仆站在通道尽头；地形是山就凿开山，是墙就凿穿墙。
        float look = mc.player.rotationYaw;
        double rad = Math.toRadians(look);
        double dx = -Math.sin(rad);
        double dz = Math.cos(rad);
        net.minecraft.util.math.BlockPos base = mc.player.getPosition();

        // 质量门禁 Critical（SpotBugs FL_FLOATS_AS_LOOP_COUNTERS）：改用整数计数器
        // i=0..7，d=i*0.5，迭代次数固定 8 次，消除浮点累加的精度隐患。
        for (int i = 0; i <= 7; i++) {
            double d = i * 0.5D;
            for (int lat = -1; lat <= 1; lat++) {
                for (int dy = 0; dy <= 4; dy++) {
                    int x = base.getX() + (int) Math.round(dx * d)
                            + (int) Math.round(-dz * lat);
                    int z = base.getZ() + (int) Math.round(dz * d)
                            + (int) Math.round(dx * lat);
                    mc.world.setBlockToAir(new net.minecraft.util.math.BlockPos(
                            x, base.getY() + dy, z));
                }
            }
        }

        int mx = base.getX() + (int) Math.round(dx * 2.2D);
        int mz = base.getZ() + (int) Math.round(dz * 2.2D);
        for (int ax = -1; ax <= 1; ax++) {
            for (int az = -1; az <= 1; az++) {
                mc.world.setBlockState(new net.minecraft.util.math.BlockPos(
                                mx + ax, base.getY() - 1, mz + az),
                        net.minecraft.init.Blocks.STONE.getDefaultState());
            }
        }

        // build195 根因修复：MC 渲染实体位置用 prevPos + (pos-prevPos)*partialTick
        // 插值。旧版只 setPosition 写 pos，prevPos 仍是服务端上一 tick 的旧值，
        // 插值把女仆画在「原地↔目标」半路，镜头里常常整个拍空（b01~b06 全是
        // 树林、没有女仆）。必须把 prevPos 一并钉住，渲染帧才会用目标坐标。
        maid.setPosition(mx + 0.5D, base.getY(), mz + 0.5D);
        maid.prevPosX = maid.posX;
        maid.prevPosY = maid.posY;
        maid.prevPosZ = maid.posZ;
        float yaw = look + (backToPlayer ? 0.0F : 180.0F);
        maid.rotationYaw = yaw;
        maid.rotationYawHead = yaw;
        maid.renderYawOffset = yaw;
        maid.prevRenderYawOffset = yaw;
        maid.prevRotationYawHead = yaw;
        maid.prevRotationYaw = yaw;
        maid.motionX = 0.0D;
        maid.motionY = 0.0D;
        maid.motionZ = 0.0D;

        // 通道里有水/岩浆或怪物时仍可能受伤，取证期间直接免伤 + 回满
        mc.player.capabilities.disableDamage = true;
        if (mc.player.getHealth() < 20.0F) mc.player.setHealth(20.0F);
    }

    /** 换背包等级并重建容器 —— 槽位数量变了，旧 Container 的 slots 列表必须重来。 */
    private void setBackpackAndReopen(Minecraft mc, int level, String label) {
        if (maid == null) return;
        maid.setBackpackLevel(level);
        LOG.info("[autoshot] 背包等级={}（{}）容量={} 格", level, label,
                maid.getMaidInventory().getSizeInventory());
        openMaidGui(mc);
    }

    /** 打开女仆主界面：优先用世界里已有的女仆，没有就现场生成一只。 */
    private void openMaidGui(Minecraft mc) {
        if (mc.world == null || mc.player == null) {
            return;
        }
        mc.displayGuiScreen(null);

        // 定向取证：优先用展台里的指定皮肤女仆（如 Elaina），确保 GUI 立绘渲染的是目标皮肤。
        if ("1".equals(System.getenv("TLM_GUI_USE_SHOWCASE"))
                && !showcaseMaids.isEmpty() && showcaseMaids.get(0) != null) {
            maid = showcaseMaids.get(0);
        }

        if (maid == null || maid.isDead) {
            List<EntityMaid> list = mc.world.getEntities(EntityMaid.class, e -> e.isEntityAlive());
            if (!list.isEmpty()) {
                maid = list.get(0);
            } else {
                EntityMaid spawned = EntityMaid.createTamed(mc.world, mc.player);
                spawned.setPosition(mc.player.posX + 1.6D, mc.player.posY, mc.player.posZ);
                mc.world.spawnEntity(spawned);
                maid = spawned;
                LOG.info("[autoshot] 世界内没有女仆，已现场生成一只");
            }
        }

        // v42 取证：把任务清空，验证「未选择 → 自动回落空闲」并显示图标+名字
        maid.setTaskId("");
        // 取证专用：展台女仆在客户端本地 spawn，实体 ID 可能失效导致 GUI 立绘黑框；
        // 直接把实体引用交给 GUI，绕开 getEntityByID（正常游戏恒 null，零影响）。
        com.github.tartaricacid.touhoulittlemaid.client.GuiMaidMain.setAutoshotMaidRef(maid);
        ContainerMaidBackpack container = new ContainerMaidBackpack(mc.player.inventory, maid);
        mc.displayGuiScreen(new GuiMaidMain(MaidScreenFactory.newSession(maid.getEntityId()), container));
        LOG.info("[autoshot] 女仆主界面已打开：entityId={} model={}",
                maid.getEntityId(), maid.getModelId());
    }

}
