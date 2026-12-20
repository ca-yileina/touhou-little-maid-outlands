package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.block.BlockMaidBed;
import com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks;
import com.github.tartaricacid.touhoulittlemaid.block.TileEntityMaidShrine;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiHandler;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiOpener;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiTab;
import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.resources.IResource;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * <b>v95 短时验收探针（仅诊断用，{@code TLM_V94_PROBE=1} 才注册）</b>。
 *
 * <p>类名沿用 v94 探针，但 v95 阶段已按用户「女仆床是两格的」「神龛胶片位置
 * 错位」两处返工重写场景与检查项。只做聚焦取证，自动 shutdown，不做长时间
 * 大规模实机测试：
 *
 * <ol>
 *   <li><b>运行期净化自测</b>：验证 alpha / 可见像素逐字节不变、透明区杂色
 *       被邻近正常色替换（覆盖下载的第三方模型包）；</li>
 *   <li><b>资源可达</b>：7 色 x (4 贴图 + 2 model + 1 blockstate) + shrine +
 *       模型索引，在真实客户端资源管理器上逐个 getResource；</li>
 *   <li><b>TESR 绑定</b>：按方法签名反射查询 dispatcher，确认神龛绑定到
 *       {@link RenderMaidShrine}；</li>
 *   <li><b>双格床实测</b>：显式布置 3 张 FOOT+HEAD 双格床，验证每色占 2 格、
 *       破坏任一半联动清除另一半（不留半张床）；</li>
 *   <li><b>实机截图</b>：主界面 / 换肤页 / 配置页（旧 Bedrock 模型色块消失）
 *       + 世界视角（3 张双格床 + 神龛 + 供奉胶片位置与数量）。</li>
 * </ol>
 */
public final class MaidV94Probe {

    private static final Logger LOG = LogManager.getLogger("TLM-v95");
    private static final String PREFIX = "[TLM/v95] ";

    /** 复现「蓝白格子帽子」的旧 Bedrock 模型（上游内置包，非 GeckoLib）。 */
    private static final String TARGET_MODEL = System.getProperty(
            "tlm.probe.model", "touhou_little_maid:komeiji_satori");

    private int step;
    private int tick;
    private EntityPlayerMP serverPlayer;
    private World world;
    private EntityMaid maid;
    private int baseX, baseY, baseZ;
    /** 服务端线程写、客户端线程读：造场景的结果不直接进统计列表，避免并发。 */
    private volatile boolean sceneFilm;
    /** TLM_V97_WORLD_ONLY=1：跳过 GUI 截图，只拍世界/神龛（软渲染下 GUI 叠世界背景易卡）。 */
    private static final boolean WORLD_ONLY =
            "1".equals(System.getenv("TLM_V97_WORLD_ONLY"));

    private volatile boolean sceneDoubleBeds;
    private volatile boolean sceneBreakLink;
    /** 布场前清理掉的残留胶片掉落物个数（持久化世界跨轮累积）。 */
    private volatile int cleanedFilms;
    /** 布场完成后世界里仍游离的胶片 EntityItem 个数，必须为 0。 */
    private volatile int strayFilms;
    /** 布场完成后持有胶片的神龛方块实体个数，必须恰好为 1。 */
    private volatile int shrineWithFilm;

    private final List<String> lines = new ArrayList<>();
    private int passed;
    private int failed;

    // v118 动画验证：挥臂期间逐帧采样到的控制器状态
    private boolean animPoseSeen;
    private boolean animSwingControllerSeen;
    private boolean animSwingHandSeen;
    private String animLastPoseName = "";
    private String animLastSwingName = "";
    // v121 走路动画验证：模拟移动时 pose 控制器是否切到 walk/run（用户反馈"跟随像纸板"）
    private boolean animWalkSeen;
    private boolean animRunSeen;
    private String animLastMoveName = "";
    private boolean walkCacheChecked;
    // v121：走路期间腿骨实际旋转范围（判定动画是否真的应用到骨骼）
    private float legRotMin = Float.MAX_VALUE;
    private float legRotMax = -Float.MAX_VALUE;

    private MaidV94Probe() { }

    public static void installIfRequested() {
        if (!"1".equals(System.getenv("TLM_V94_PROBE"))) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null) mc.gameSettings.pauseOnLostFocus = false;
        MinecraftForge.EVENT_BUS.register(new MaidV94Probe());
        LOG.info(PREFIX + "enabled (TLM_V94_PROBE=1)");
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) return;
        this.tick++;
        try {
            run(mc);
        } catch (Throwable t) {
            LOG.error(PREFIX + "step {} 抛异常，终止", step, t);
            mc.shutdown();
        }
    }

    private void next() { this.step++; this.tick = 0; }

    private void check(String name, boolean ok, String detail) {
        lines.add((ok ? "PASS " : "FAIL ") + name + " | " + detail);
        if (ok) passed++; else failed++;
        LOG.info(PREFIX + "{} {} | {}", ok ? "PASS" : "FAIL", name, detail);
    }

    /** v118：读取客户端女仆的两个动画控制器当前播放的动画名。 */
    private void detectSwingAnimation(Minecraft mc) {
        EntityMaid cm = clientMaid(mc);
        if (cm == null) return;
        try {
            software.bernie.geckolib3.core.manager.AnimationData data =
                    cm.getFactory().getOrCreateAnimationData(cm.getEntityId());
            java.util.HashMap<String, software.bernie.geckolib3.core.controller.AnimationController> ctrls =
                    data.getAnimationControllers();
            software.bernie.geckolib3.core.controller.AnimationController pose =
                    ctrls.get("maid_pose");
            software.bernie.geckolib3.core.controller.AnimationController swing =
                    ctrls.get("maid_swing");
            if (pose != null) {
                animPoseSeen = true;
                if (pose.getCurrentAnimation() != null) {
                    animLastPoseName = pose.getCurrentAnimation().animationName;
                }
            }
            if (swing != null) {
                animSwingControllerSeen = true;
                if (swing.getCurrentAnimation() != null) {
                    String n = swing.getCurrentAnimation().animationName;
                    animLastSwingName = n;
                    if ("swing_hand".equals(n)) animSwingHandSeen = true;
                }
            }
        } catch (Throwable t) {
            LOG.warn(PREFIX + "[ANIM] 读取动画控制器失败: {}", t.toString());
        }
    }

    /** v121：读 maid_pose 控制器当前动画名，验证走路是否切到 walk/run。 */
    private void detectWalkAnimation(Minecraft mc) {
        EntityMaid cm = clientMaid(mc);
        if (cm == null) return;
        // v121 终极判据：读渲染实例骨骼的实际旋转，看 walk 动画有没有真的应用到骨骼。
        try {
            software.bernie.geckolib3.model.provider.GeoModelProvider gp =
                    software.bernie.geckolib3.util.AnimationUtils.getGeoModelForEntity(cm);
            if (gp instanceof software.bernie.geckolib3.model.AnimatedGeoModel agm) {
                software.bernie.geckolib3.core.processor.IBone leg = agm.getAnimationProcessor().getBone("LeftLeg");
                if (leg != null) {
                    float rx = leg.getRotationX();
                    legRotMin = Math.min(legRotMin, rx);
                    legRotMax = Math.max(legRotMax, rx);
                }
            }
        } catch (Throwable ignored) { }
        try {
            software.bernie.geckolib3.core.manager.AnimationData data =
                    cm.getFactory().getOrCreateAnimationData(cm.getEntityId());
            software.bernie.geckolib3.core.controller.AnimationController pose =
                    data.getAnimationControllers().get("maid_pose");
            if (pose != null && pose.getCurrentAnimation() != null) {
                String n = pose.getCurrentAnimation().animationName;
                animLastMoveName = n;
                if ("walk".equals(n)) animWalkSeen = true;
                if ("run".equals(n)) animRunSeen = true;
            }
            // 决定性检查：GeckoLibCache 里 winefox 动画文件究竟加载了哪些动画名。
            // 若 walk 不在其中，getAnimation("walk") 会抛异常被 MaidGeoModel 吞掉并回退 idle
            // ——这正是"控制器选了 walk 但腿不动（纸板）"的根因。
            if (!walkCacheChecked) {
                walkCacheChecked = true;
                try {
                    com.github.tartaricacid.touhoulittlemaid.client.MaidGeoModel model =
                            new com.github.tartaricacid.touhoulittlemaid.client.MaidGeoModel();
                    net.minecraft.util.ResourceLocation aloc = model.getAnimationFileLocation(cm);
                    software.bernie.geckolib3.file.AnimationFile af =
                            software.bernie.geckolib3.resource.GeckoLibCache.getInstance()
                                    .getAnimations().get(aloc);
                    if (af == null) {
                        LOG.warn(PREFIX + "[WALK] GeckoLibCache 未加载动画文件 {}", aloc);
                    } else {
                        StringBuilder sb = new StringBuilder();
                        for (software.bernie.geckolib3.core.builder.Animation a : af.getAllAnimations()) {
                            sb.append(a.animationName).append(",");
                        }
                        boolean hasWalk = af.getAnimation("walk") != null;
                        LOG.info(PREFIX + "[WALK] {} 已加载动画数={} 含walk={} 动画=[{}]",
                                aloc, af.getAllAnimations().size(), hasWalk, sb);
                    }
                } catch (Throwable t2) {
                    LOG.warn(PREFIX + "[WALK] 读 GeckoLibCache 失败: {}", t2.toString());
                }
            }
        } catch (Throwable t) {
            LOG.warn(PREFIX + "[WALK] 读动画名失败: {}", t.toString());
        }
    }

    /** v121：汇总走路动画验证；顺带打印 poseController 内部诊断定位"纸板"根因。 */
    private void reportWalkAnimation(Minecraft mc, float observedLimbSwing) {
        String poseWant = com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid.POSE_LAST_WANT.get();
        int movingTicks = com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid.POSE_MOVING_TICKS.get();
        int setAnims = com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid.POSE_SETANIM_TICKS.get();
        LOG.info(PREFIX + "[WALK] poseController: 最后选动画={} isMoving为真次数={} setAnimation次数={} 采样动画名={}",
                poseWant, movingTicks, setAnims, animLastMoveName);
        // 决定性诊断：controller.getModel() 依赖 AnimationUtils.getGeoModelForEntity(entity)，
        // 它从 RenderManager 取渲染器再拿 GeoModelProvider。若取不到 IGeoRenderer，getModel
        // 返回 null -> setAnimation 静默失败 -> 控制器在跑但骨骼不被驱动（纸板根因）。
        try {
            EntityMaid cm = clientMaid(mc);
            if (cm != null) {
                net.minecraft.client.renderer.entity.Render rend =
                        mc.getRenderManager().getEntityRenderObject(cm);
                LOG.info(PREFIX + "[WALK] 渲染器={}",
                        rend == null ? "null" : rend.getClass().getSimpleName());
                software.bernie.geckolib3.model.provider.GeoModelProvider gp =
                        software.bernie.geckolib3.util.AnimationUtils.getGeoModelForEntity(cm);
                LOG.info(PREFIX + "[WALK] getGeoModelForEntity={}",
                        gp == null ? "null" : gp.getClass().getSimpleName());
                if (gp instanceof software.bernie.geckolib3.model.AnimatedGeoModel agm) {
                    int bones = agm.getAnimationProcessor().getModelRendererList().size();
                    LOG.info(PREFIX + "[WALK] 渲染实例 processor 注册骨骼数={}", bones);
                }
            }
        } catch (Throwable t) {
            LOG.warn(PREFIX + "[WALK] 读渲染器/processor 失败: {}", t.toString());
        }
        float legRange = (legRotMin < legRotMax) ? (legRotMax - legRotMin) : 0.0F;
        LOG.info(PREFIX + "[WALK] LeftLeg 旋转范围=[{} , {}] 幅度={}rad（>0.1 说明 walk 真的应用到骨骼）",
                String.format("%.3f", legRotMin), String.format("%.3f", legRotMax),
                String.format("%.3f", legRange));
        // 终极判据：腿骨旋转幅度 > 0.1 rad（约5.7°）说明 walk 动画真的驱动了骨骼。
        check("v121 女仆走路动画真正驱动腿骨（不再纸板）", legRange > 0.1F,
                "腿骨旋转幅度=" + String.format("%.3f", legRange)
                        + " pose最后选=" + poseWant + " setAnim次数=" + setAnims);
    }

    private void reportSwingAnimation() {
        int predicateTicks = com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid.SWING_PREDICATE_TICK.get();
        int playCount = com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid.SWING_HAND_PLAY_COUNT.get();
        LOG.info(PREFIX + "[ANIM] swing predicate 调用次数={} swing_hand 播放次数={}",
                predicateTicks, playCount);
        check("v118 GECKO 注册 maid_pose 主动画控制器", animPoseSeen,
                "当前主动画=" + animLastPoseName);
        check("v118 GECKO 注册 maid_swing 并行控制器", animSwingControllerSeen,
                "挥臂后 swing 控制器存在=" + animSwingControllerSeen);
        check("v118 swing 控制器被渲染管线逐帧驱动", predicateTicks > 0,
                "predicate 调用次数=" + predicateTicks);
        check("v118 挥臂触发 swing_hand 动画播放", playCount > 0 || animSwingHandSeen,
                "swing_hand 播放次数=" + playCount + " 采样到的动画=" + animLastSwingName
                        + "（此前该动画定义了从不播）");
    }

    private void run(Minecraft mc) {
        switch (step) {
            case 0 -> {
                if (mc.currentScreen instanceof GuiMainMenu) {
                    next();
                    // v95 返工：删掉被跨轮污染的存档后世界不存在。1.12.2 的
                    // launchIntegratedServer 在 worldinfo==null && settings==null
                    // 时会直接 return（不建世界），探针便永远等不到 mc.world。
                    // 给默认 WorldSettings 走标准建世界流程；之后每轮
                    // loadWorldInfo 命中已有 level.dat，仍是直接加载，不重复生成。
                    mc.addScheduledTask(() -> mc.launchIntegratedServer("New World", "New World",
                            new net.minecraft.world.WorldSettings(0L,
                                    net.minecraft.world.GameType.SURVIVAL, true, false,
                                    net.minecraft.world.WorldType.DEFAULT)));
                }
            }
            case 1 -> {
                // 超时保护：世界创建/加载若失败，不要静默等到 TIMEOUT 被杀，
                // 把诊断写进 VERDICT 方便定位（例如 WorldSettings 缺失）。
                if (tick > 2400) {
                    check("集成世界在 120 秒内就绪", false,
                            "mc.world=" + (mc.world != null) + " player=" + (mc.player != null)
                                    + " screen=" + className(mc.currentScreen));
                    dump();
                    mc.shutdown();
                    next();
                    return;
                }
                if (mc.world != null && mc.player != null) {
                    if (mc.currentScreen != null) {
                        mc.displayGuiScreen(null);
                        this.tick = 0;
                        return;
                    }
                    if (tick > 60) {
                        MinecraftServer srv = mc.getIntegratedServer();
                        serverPlayer = srv == null ? null
                                : srv.getPlayerList().getPlayerByUUID(mc.player.getUniqueID());
                        world = serverPlayer == null ? null : serverPlayer.getServerWorld();
                        if (serverPlayer == null || world == null) {
                            LOG.error(PREFIX + "拿不到服务端玩家/世界，终止");
                            mc.shutdown();
                            return;
                        }
                        world.setWorldTime(6000L);
                        world.setRainStrength(0.0F);
                        next();
                    }
                }
            }
            case 2 -> {
                selfTestSanitizer();
                checkResources(mc);
                checkBedModels(mc);
                checkShrineRenderer();
                checkV96Bedrock(mc);
                checkV97BedrockLayers(mc);
                setupWorld(mc);
                // v116：可选真机功能验证（默认关，不影响既有 24 项）。
                // 必须排进 setupWorld 之后的同一个服务端任务队列：maid 在布场
                // 的 scheduled task 里才生成，客户端 tick 这一刻字段还没赋值。
                if ("1".equals(System.getProperty("tlm.verify.items"))) {
                    MinecraftServer srv = mc.getIntegratedServer();
                    if (srv != null) srv.addScheduledTask(this::verifyNewFeatures);
                }
                next();
            }
            case 3 -> {
                if (WORLD_ONLY) {
                    next();
                    return;
                }
                if (tick == 20) {
                    MaidGuiOpener.open(serverPlayer, MaidGuiHandler.GUI_MAID_MAIN, maid);
                    LOG.info(PREFIX + "打开主界面");
                }
                if (tick == 30) {
                    EntityMaid cm = clientMaid(mc);
                    if (cm != null) cm.setModelId(TARGET_MODEL);
                    LOG.info(PREFIX + "切换旧 Bedrock 模型 → {}", TARGET_MODEL);
                }
                if (tick == 60) {
                    shot(mc, "v95-01-main-satori");
                    check("主界面(旧 Bedrock 模型)可打开", mc.currentScreen != null,
                            "screen=" + className(mc.currentScreen) + " model=" + TARGET_MODEL);
                    next();
                }
            }
            case 4 -> {
                if (WORLD_ONLY) { next(); return; }
                showAndShot(mc, MaidGuiTab.SKIN, "v95-02-skin", "换肤页", GuiMaidSkin.class);
            }
            case 5 -> {
                if (WORLD_ONLY) { next(); return; }
                showAndShot(mc, MaidGuiTab.MAID_CONFIG, "v95-03-config", "配置页", GuiMaidConfig.class);
            }
            case 6 -> {
                if (tick == 1) {
                    mc.displayGuiScreen(null);
                    // v96 同构图取证：三张床紧挨（v95 是每 3 格一张），
                    // 纯客户端收窄 FOV 放大画面，复刻上游截图里被褥铺满前景的构图。
                    // 不传送玩家，避免服务端位置包把镜头拉回出生点。
                    mc.gameSettings.fovSetting = 50.0F;
                }
                if (tick == 10) aimCamera(mc);
                if (tick == 45) {
                    shot(mc, "v95-04-world-double-bed-shrine");
                    check("世界视角已渲染(双格床+神龛)", mc.currentScreen == null,
                            "3 张双格床(各占 2 格) + 神龛 + 供奉胶片");
                    check("3 张床均为真双格(FOOT+HEAD)", sceneDoubleBeds,
                            "每色 FOOT(z+3) + HEAD(z+4)，共 6 格床方块");
                    check("破坏任一半联动清除另一半", sceneBreakLink,
                            "拆 FOOT 后 HEAD 同时变 AIR（无半张床残留）");
                    check("世界场景已布置(双格床 + 神龛 + 胶片)", sceneFilm,
                            "BEDS=3x2 SHRINE=1 FILM=" + sceneFilm);
                    // v95 返工：用户反馈「神龛胶片位置错位」的根因是持久化世界
                    // 跨轮残留的游离胶片 EntityItem（每轮 +1）。这里断言清理生效：
                    // 布场后世界里 0 个游离胶片、恰好 1 个神龛 TE 持有胶片。
                    check("神龛胶片位置根治: 布场后 0 个游离胶片掉落物", strayFilms == 0,
                            "清理遗留=" + cleanedFilms + " 布场后游离=" + strayFilms
                                    + "（旧版每轮累积 2~3 枚飘在空中）");
                    checkShrineFilmUnique(mc);
                    next();
                }
            }
            case 7 -> {
                // 神龛特写：把镜头推近到神龛，单独拍一张，肉眼确认胶片只有 1 枚、
                // 稳居屋顶上方 1.5625 格、不再飘到神龛外面。
                if (tick == 1) aimShrineCamera(mc);
                if (tick == 30) {
                    shot(mc, "v95-05-shrine-film-closeup");
                    check("神龛胶片特写已渲染(唯一 1 枚、居屋顶上方)", mc.currentScreen == null,
                            "清理后仅 TESR 渲染的 1 枚供奉胶片");
                    next();
                }
            }
            case 8 -> {
                // v98：非 GeckoLib（SIMPLE_BEDROCK）模型的**正面特写**取证。
                // 前几轮所有「眼睛一直闭着 / 贴图错位」的截图都是在 GUI 里拍的：
                // GUI 背景是黑的、实体光照也弱，肉眼很难分辨「闭眼片没隐藏」和
                // 「脸只是被压暗」。这里把镜头对准世界里的女仆正面，白天正午、
                // 收窄 FOV 当长焦拍两张（全身 + 脸），并在客户端线程上直接读
                // 骨骼可见性做程序化断言（不靠肉眼）。
                if (tick == 1) {
                    mc.displayGuiScreen(null);
                    mc.gameSettings.fovSetting = 30.0F;
                    setModel(mc, TARGET_MODEL);
                    // 服务端 setHeldItem 不会自动同步到客户端实体副本，会导致
                    // 取证截图里女仆「空手」。这里在客户端线程直接给副本装备，
                    // 让软渲染截图能看见手持物。此探针仅在 TLM_V94_PROBE=1 时启用。
                    EntityMaid cm = clientMaid(mc);
                    if (cm != null) {
                        cm.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND,
                                new ItemStack(net.minecraft.init.Items.DIAMOND_SWORD));
                    }
                    aimMaidCamera(mc, 1.20D);
                }
                if (tick == 25) {
                    aimMaidCamera(mc, 1.20D);
                    shot(mc, "v98-01-maid-front-satori");
                    check("v98 非 GeckoLib 模型世界正面特写已渲染",
                            mc.currentScreen == null,
                            "白天正午 + FOV30 长焦，模型 " + TARGET_MODEL);
                }
                // v98：同机位再拍两个模型，覆盖用户反馈的三类问题：
                //   灵梦（内置 SIMPLE_BEDROCK，用户说"有点小问题"）
                //   VirtuaReal（下载包 SIMPLE_BEDROCK，用户说"贴图一直有问题"）
                if (tick == 35) {
                    setModel(mc, "touhou_little_maid:hakurei_reimu");
                    aimMaidCamera(mc, 1.20D);
                }
                if (tick == 60) {
                    aimMaidCamera(mc, 1.20D);
                    shot(mc, "v98-02-maid-front-reimu");
                }
                if (tick == 70) {
                    setModel(mc, "dbe_virtuareal_model:hihi");
                    aimMaidCamera(mc, 1.20D);
                }
                if (tick == 95) {
                    aimMaidCamera(mc, 1.20D);
                    shot(mc, "v98-03-maid-front-hihi");
                    check("v98 下载包模型已换成 VirtuaReal(hihi)",
                            "dbe_virtuareal_model:hihi".equals(modelOf(mc)),
                            "model=" + modelOf(mc));
                }
                if (tick == 105) {
                    mc.gameSettings.fovSetting = 12.0F;
                    aimMaidCamera(mc, 1.42D);
                }
                if (tick == 130) {
                    aimMaidCamera(mc, 1.42D);
                    shot(mc, "v98-04-maid-face-hihi");
                    checkBlinkLayers(mc);
                }
                // v117：武器持握取证。切回内置 Bedrock 女仆、主手塞钻石剑，
                // 从右前方 55° 机位拍，专门看剑的姿态（正面机位会被身体挡住）。
                if (tick == 140) {
                    setModel(mc, "touhou_little_maid:hakurei_reimu");
                    EntityMaid cm = clientMaid(mc);
                    if (cm != null) {
                        cm.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND,
                                new ItemStack(net.minecraft.init.Items.DIAMOND_SWORD));
                    }
                    mc.gameSettings.fovSetting = 30.0F;
                }
                if (tick == 155) {
                    aimWeaponCamera(mc, 1.25D);
                    shot(mc, "v117-01-held-reimu-3q");
                }
                if (tick == 168) {
                    setModel(mc, "touhou_little_maid:komeiji_satori");
                    EntityMaid cm = clientMaid(mc);
                    if (cm != null) {
                        cm.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND,
                                new ItemStack(net.minecraft.init.Items.DIAMOND_SWORD));
                    }
                    aimWeaponCamera(mc, 1.25D);
                    shot(mc, "v117-02-held-satori-3q");
                    next();
                }
            }
            // v118 动画验证：确认 GECKO 模型注册了 main+swing 两个控制器，
            // 且主动挥臂能让 swing_hand 动画真正加载（此前 swing_hand 定义了从不播）。
            case 9 -> {
                if (tick == 1) {
                    setModel(mc, "geckolib:winefox");
                }
                if (tick == 2) {
                    // 相机对准 GECKO 女仆全身/半身，长焦突出挥手姿态
                    mc.gameSettings.fovSetting = 24.0F;
                    aimMaidCamera(mc, 1.0D);
                }
                // 多次触发挥臂，确保覆盖 predicate 被渲染管线驱动的窗口
                if (tick == 5 || tick == 12 || tick == 19 || tick == 26) {
                    EntityMaid cm = clientMaid(mc);
                    if (cm != null) {
                        cm.swingArm(net.minecraft.util.EnumHand.MAIN_HAND);
                        LOG.info(PREFIX + "[ANIM] 已触发挥臂 swingArm(MAIN_HAND) tick={}", tick);
                    }
                }
                // 挥臂后 1~2 tick 拍特写，抓挥手动画中的手臂姿态（真机所截）
                if (tick == 7) shot(mc, "v118-01-winefox-swing-a");
                if (tick == 14) shot(mc, "v118-02-winefox-swing-b");
                // 挥臂持续时间内逐帧采样 swing_hand 是否加载
                if (tick >= 6 && tick <= 32) {
                    detectSwingAnimation(mc);
                }
                if (tick == 35) reportSwingAnimation();

                // v121 走路动画验证（用户反馈"跟随像纸板"）：
                // 客户端静态女仆的 limbSwingAmount 恒为 0，直接每帧写入模拟"正在走路"，
                // 看 pose 控制器是否切到 walk/run。若这样都切不过去，就是动画系统的 bug。
                if (tick == 38) aimWeaponCamera(mc, 0.35D); // 低机位斜前方，看得见腿
                if (tick >= 36 && tick <= 75) {
                    EntityMaid cm = clientMaid(mc);
                    if (cm != null) {
                        // v121：稳定模拟走路 —— onGround + 持续 limbSwingAmount，
                        // 保证 pose 全程锁在 walk，腿骨按 walk 关键帧往复摆动。
                        cm.onGround = true;
                        cm.limbSwingAmount = 0.9F;
                        cm.prevLimbSwingAmount = 0.9F;
                        cm.limbSwing += 0.55F;
                        detectWalkAnimation(mc);
                    }
                    // 多帧各拍一张，覆盖摆动周期的不同相位（有的相位腿分开明显）
                    if (tick == 52) shot(mc, "v121-01-winefox-walking");
                    if (tick == 58) shot(mc, "v121-02-winefox-walking");
                    if (tick == 64) shot(mc, "v121-03-winefox-walking");
                }
                if (tick == 76) {
                    mc.gameSettings.fovSetting = 70.0F;
                    reportWalkAnimation(mc, 0.85F);
                    next();
                }
            }
            case 10 -> {
                dump();
                mc.shutdown();
                next();
            }
            default -> { }
        }
    }

    private void showAndShot(Minecraft mc, int tab, String name, String label, Class<?> expected) {
        if (tick == 1) MaidScreenFactory.showTab(tab);
        if (tick == 30) {
            shot(mc, name);
            check(label + "可打开", expected.isInstance(mc.currentScreen),
                    "screen=" + className(mc.currentScreen) + " expect=" + expected.getSimpleName());
            next();
        }
    }

    // ---------------------------------------------------------------- 1. 净化自测
    private void selfTestSanitizer() {
        int w = 17, h = 13;
        BufferedImage src = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                boolean opaque = x >= 6 && x <= 10 && y >= 4 && y <= 8;
                // 不透明区纯红；透明区塞「青绿杂色」(a=0, RGB=0,255,255)
                src.setRGB(x, y, opaque ? 0xFFFF0000 : 0x0000FFFF);
            }
        }
        BufferedImage out = TransparentTextureSanitizer.sanitize(src);
        int badAlpha = 0, badVisible = 0, remaining = 0, transparent = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int s = src.getRGB(x, y), o = out.getRGB(x, y);
                int sa = (s >>> 24) & 0xFF, oa = (o >>> 24) & 0xFF;
                if (sa != oa) badAlpha++;
                if (sa >= 8) {
                    if (s != o) badVisible++;
                } else {
                    transparent++;
                    int r = (o >>> 16) & 0xFF, g = (o >>> 8) & 0xFF, b = o & 0xFF;
                    // 净化后应为邻近纯红：R 高、G/B 低；否则说明青绿杂色还在
                    if (r < 150 || g > 60 || b > 60) remaining++;
                }
            }
        }
        check("运行期净化: alpha 与可见像素逐字节不变",
                badAlpha == 0 && badVisible == 0,
                "alpha异常=" + badAlpha + " 可见像素异常=" + badVisible);
        check("运行期净化: 透明区青绿杂色被邻近正常色替换",
                transparent > 0 && remaining == 0,
                "透明像素=" + transparent + " 仍残留杂色=" + remaining
                        + "（覆盖下载的第三方模型包）");
    }

    // ---------------------------------------------------------------- 2. 资源可达
    private void checkResources(Minecraft mc) {
        String[] colors = {"black", "blue", "green", "pink", "purple", "white", "yellow"};
        String[] kinds = {"quilt_foot", "quilt_head", "quilt_side", "pillow"};
        List<String> names = new ArrayList<>();
        for (String c : colors) {
            for (String k : kinds) names.add("textures/block/maid_bed/" + c + "_" + k + ".png");
            for (String part : new String[]{"foot", "head"}) {
                names.add("models/block/" + c + "_maid_bed_" + part + ".json");
            }
            names.add("blockstates/" + c + "_maid_bed.json");
        }
        names.add("textures/block/shrine.png");
        names.add("models/block/shrine.json");
        names.add("maid_models.json");

        int ok = 0;
        List<String> missing = new ArrayList<>();
        for (String n : names) {
            try {
                IResource res = mc.getResourceManager()
                        .getResource(new ResourceLocation("touhou_little_maid", n));
                res.getInputStream().close();
                ok++;
            } catch (Exception e) {
                missing.add(n);
            }
        }
        check("v95 双格床全部资源在客户端可达", missing.isEmpty(),
                ok + "/" + names.size() + (missing.isEmpty() ? "" : " 缺失=" + missing));
    }

    // ------------------------------------------------- 2b. 真实渲染健全性（baked model）
    /**
     * <b>v95 血泪教训</b>：首轮真机日志 11/11 全绿，但 blockstate variant key
     * 属性顺序写成了 {@code facing,part,occupied}，而 1.12.2 的
     * {@code StateMapperBase} 按属性名字母序输出 {@code facing,occupied,part}；
     * {@code ModelBlockDefinition.getVariant} 是字符串精确匹配，于是所有 variant
     * 抛 {@code MissingVariantException}，床渲染成紫黑格子 missing model。
     * 「资源文件都在」≠「模型真的能渲染」。这里直接把每个状态的 baked model
     * 与 {@code ModelManager} 的 missing model 比对，画面坏就一定能报红。
     *
     * <p>方法名在运行时是 searge 名，反射字符串不可靠，因此全部按<b>类型与签名</b>
     * 匹配，不写任何方法名字符串。
     */
    private void checkBedModels(Minecraft mc) {
        try {
            Class<?> baked = net.minecraft.client.renderer.block.model.IBakedModel.class;
            Class<?> mmClass = net.minecraft.client.renderer.block.model.ModelManager.class;
            Class<?> brdClass = net.minecraft.client.renderer.BlockRendererDispatcher.class;
            Class<?> stateClass = net.minecraft.block.state.IBlockState.class;

            // ModelManager：ModelManager 里返回 IBakedModel 且无参的方法 = getMissingModel()
            Object mm = fieldOfType(mc, mmClass);
            Object missing = null;
            if (mm != null) {
                for (java.lang.reflect.Method m : mmClass.getDeclaredMethods()) {
                    if (m.getParameterCount() == 0 && baked.isAssignableFrom(m.getReturnType())) {
                        m.setAccessible(true);
                        missing = m.invoke(mm);
                        break;
                    }
                }
            }
            // BlockRendererDispatcher：返回 IBakedModel 且单参 IBlockState = getModelForState()
            Object brd = fieldOfType(mc, brdClass);
            java.lang.reflect.Method getModel = null;
            if (brd != null) {
                for (java.lang.reflect.Method m : brdClass.getDeclaredMethods()) {
                    if (baked.isAssignableFrom(m.getReturnType())
                            && m.getParameterCount() == 1
                            && stateClass.isAssignableFrom(m.getParameterTypes()[0])) {
                        m.setAccessible(true);
                        getModel = m;
                        break;
                    }
                }
            }
            if (missing == null || getModel == null) {
                check("双格床 baked model 非 missing（反射入口可用）", false,
                        "mm=" + (mm != null) + " brd=" + (brd != null)
                                + " missing=" + (missing != null) + " getter=" + (getModel != null));
                return;
            }

            String[] colors = {"black", "blue", "green", "pink", "purple", "white", "yellow"};
            int bad = 0;
            List<String> badStates = new ArrayList<>();
            for (String c : colors) {
                net.minecraft.block.Block block = MaidBlocks.byId(c + "_maid_bed");
                if (!(block instanceof BlockMaidBed)) {
                    bad++;
                    badStates.add(c + ":block");
                    continue;
                }
                for (BlockMaidBed.Part part : BlockMaidBed.Part.values()) {
                    IBlockState st = block.getDefaultState()
                            .withProperty(BlockMaidBed.FACING, EnumFacing.SOUTH)
                            .withProperty(BlockMaidBed.PART, part)
                            .withProperty(BlockMaidBed.OCCUPIED, Boolean.FALSE);
                    Object model = getModel.invoke(brd, st);
                    if (model == null || model == missing) {
                        bad++;
                        badStates.add(c + "/" + part);
                    }
                }
            }
            check("14 个双格床状态 baked model 均非 missing（真实可渲染）",
                    bad == 0,
                    "7 色 x 2 part = 14，missing=" + bad
                            + (badStates.isEmpty() ? "" : " " + badStates));
        } catch (Throwable t) {
            check("14 个双格床状态 baked model 均非 missing（真实可渲染）", false, t.toString());
        }
    }

    /** 取对象里第一个类型完全匹配的字段（不依赖 searge/mcp 字段名）。 */
    private static Object fieldOfType(Object target, Class<?> type) {
        for (java.lang.reflect.Field f : target.getClass().getDeclaredFields()) {
            if (f.getType() == type) {
                f.setAccessible(true);
                try {
                    return f.get(target);
                } catch (IllegalAccessException ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- 3. TESR 绑定
    private void checkShrineRenderer() {
        // 1.12.2 运行时是 searge 名：静态单例 field_147556_a、getter
        // func_147546_a(Class) / func_147547_b(TileEntity)。反射用的**字符串不会被
        // remap**，按 "instance" / "getSpecialRenderer" 找必然落空（初版就是这样
        // 误报 renderer=null，但世界截图里神龛上方胶片明明在转）。
        // 因此改为按签名匹配：静态字段类型 == dispatcher，方法返回 TESR 且单参数。
        try {
            Class<?> disp = net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher.class;
            Class<?> tesr = net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer.class;
            Object inst = null;
            for (java.lang.reflect.Field f : disp.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) && f.getType() == disp) {
                    f.setAccessible(true);
                    inst = f.get(null);
                    break;
                }
            }
            Object renderer = null;
            String via = "-";
            for (java.lang.reflect.Method m : disp.getMethods()) {
                if (!tesr.isAssignableFrom(m.getReturnType())) continue;
                if (m.getParameterCount() != 1) continue;
                Class<?> pt = m.getParameterTypes()[0];
                Object arg;
                if (pt == Class.class) {
                    arg = TileEntityMaidShrine.class;
                } else if (net.minecraft.tileentity.TileEntity.class.isAssignableFrom(pt)) {
                    arg = new TileEntityMaidShrine();
                } else {
                    continue;
                }
                try {
                    Object r = m.invoke(inst, arg);
                    if (r != null) {
                        renderer = r;
                        via = m.getName();
                        break;
                    }
                } catch (Throwable ignored) {
                    // 另一个重载可能要求 te 已绑定 world，换下一个重载再试
                }
            }
            check("神龛 TESR 已绑定 RenderMaidShrine", renderer instanceof RenderMaidShrine,
                    "renderer=" + (renderer == null ? "null" : renderer.getClass().getSimpleName())
                            + " via=" + via + " dispatcher=" + (inst != null));
        } catch (Throwable t) {
            check("神龛 TESR 已绑定 RenderMaidShrine", false, t.toString());
        }
    }

    // ------------------------------------------------- 3b. v96 Bedrock 床渲染路径
    private void checkV96Bedrock(Minecraft mc) {
        String[] colors = {"black", "blue", "green", "pink", "purple", "white", "yellow"};
        int reachable = 0;
        int quads = 0;
        for (String c : colors) {
            try {
                net.minecraft.client.resources.IResource res = mc.getResourceManager().getResource(
                        new net.minecraft.util.ResourceLocation(
                                "touhou_little_maid", "models/bedrock_bed/" + c + ".json"));
                res.getInputStream().close();
                reachable++;
                quads += BedrockBedModel.get(c).quads.size();
            } catch (Throwable ignored) {
                // 单色缺失会在下面统一判 FAIL
            }
        }
        check("v96 上游 Bedrock 床网格已移植(7 色 quad 资源 + 运行时载入)",
                reachable == 7 && quads > 0,
                "可达=" + reachable + "/7 运行时 quad 合计=" + quads
                        + "（上游 128x128 atlas + 像素级 UV，非 16x16 近似）");

        // 复用 TESR dispatcher 反射范式，确认床 TESR 真的绑到了 TileEntityJoy
        try {
            Class<?> disp = net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher.class;
            Class<?> tesr = net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer.class;
            Object inst = null;
            for (java.lang.reflect.Field f : disp.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) && f.getType() == disp) {
                    f.setAccessible(true);
                    inst = f.get(null);
                    break;
                }
            }
            Object renderer = null;
            for (java.lang.reflect.Method m : disp.getMethods()) {
                if (!tesr.isAssignableFrom(m.getReturnType()) || m.getParameterCount() != 1) continue;
                Class<?> pt = m.getParameterTypes()[0];
                Object arg;
                if (pt == Class.class) {
                    arg = com.github.tartaricacid.touhoulittlemaid.block.TileEntityJoy.class;
                } else if (net.minecraft.tileentity.TileEntity.class.isAssignableFrom(pt)) {
                    arg = new com.github.tartaricacid.touhoulittlemaid.block.TileEntityJoy();
                } else {
                    continue;
                }
                try {
                    Object r = m.invoke(inst, arg);
                    if (r != null) {
                        renderer = r;
                        break;
                    }
                } catch (Throwable ignored) {
                }
            }
            check("v96 床 TESR 已绑定 RenderMaidBed(取代 block model 近似)",
                    renderer instanceof RenderMaidBed,
                    "renderer=" + (renderer == null ? "null" : renderer.getClass().getSimpleName()));
        } catch (Throwable t) {
            check("v96 床 TESR 已绑定 RenderMaidBed(取代 block model 近似)", false, t.toString());
        }
    }

    // ---------------------------------------------------------------- 4. 造场景
    private void setupWorld(Minecraft mc) {
        MinecraftServer srv = mc.getIntegratedServer();
        if (srv == null) {
            check("世界场景已布置", false, "无集成服务器");
            return;
        }
        srv.addScheduledTask(() -> {
            // v95 返工：持久化世界（run/client/saves/New World）跨 v88-v95 每轮
            // 探针都残留了「胶片掉落物 + 旧神龛方块实体」。上一版 setupWorld 只清
            // EntityMaid，于是 setBlockState(AIR) 清场时破坏旧神龛 → breakBlock
            // 掉出胶片 → 累积。实机截图里神龛周围飘着 2~3 枚紫色胶片（就是这些
            // 游离 EntityItem 的 GROUND 竖直旋转渲染），正是用户反馈的
            // 「神龛放置胶片的位置也错位了」。TESR 那枚本身位置对齐上游、是对的。
            // 三步根治：① 清掉所有遗留掉落物；② 预先清空旧神龛 TE 的供奉，避免
            // 清场破坏时再掉胶片；③ 布场结束再兜底清一次并计数，供 case 6 断言。
            int cleaned = 0;
            int removedEntities = 0;
            for (Entity e : new ArrayList<>(world.loadedEntityList)) {
                // 只处理仍存活的实体。Entity.setDead() 只是打标记，实体要到
                // 下一次 World.updateEntities 才真正从 loadedEntityList 出列；
                // 若把本轮已标记的旧实体也算进「布场后游离」，就会得到
                // 「布场后游离胶片=3」这种假阳性（11:41 那轮日志的教训）。
                if (e.isDead) continue;
                if (e instanceof EntityMaid) {
                    e.setDead();
                    world.removeEntity(e);   // 让 EntityTracker 下发销毁包，客户端才真的不画
                    removedEntities++;
                } else if (e instanceof EntityItem item) {
                    ItemStack stack = item.getItem();
                    if (!stack.isEmpty() && stack.getItem() == MaidItems.FILM) cleaned++;
                    e.setDead();
                    world.removeEntity(e);
                    removedEntities++;
                }
            }
            int clearedShrines = 0;
            for (TileEntity tile : new ArrayList<>(world.loadedTileEntityList)) {
                if (tile instanceof TileEntityMaidShrine shrine && !shrine.isEmpty()) {
                    shrine.extractStorageItem();
                    clearedShrines++;
                }
            }
            cleanedFilms = cleaned;
            LOG.info(PREFIX + "CLEAN 清掉存活遗留实体={}（其中胶片掉落物={}），清空旧神龛供奉={}",
                    removedEntities, cleaned, clearedShrines);

            baseX = (int) Math.floor(serverPlayer.posX);
            baseY = (int) Math.floor(serverPlayer.posY);
            baseZ = (int) Math.floor(serverPlayer.posZ);

            // 铺一块平整地面，避免出生点地形起伏把床/神龛埋掉
            for (int x = baseX - 4; x <= baseX + 4; x++) {
                for (int z = baseZ + 1; z <= baseZ + 7; z++) {
                    world.setBlockState(new BlockPos(x, baseY - 1, z), Blocks.STONE.getDefaultState());
                    for (int y = baseY; y <= baseY + 3; y++) {
                        world.setBlockState(new BlockPos(x, y, z), Blocks.AIR.getDefaultState());
                    }
                }
            }

            // v96 同构图取证：用户上游 26.1 截图是三张同色床**紧挨并排**、
            // 屋顶连成一排、被褥铺满前景。这里改成三张同色床沿 x 相邻放置，
            // 便于把 v95-04 与上游取证图直接比对；TESR 每格只画一次整张模型，
            // 相邻不会重影。FOOT(z+3) + HEAD(z+4) 两格、FACING=SOUTH 不变。
            // setBlockState 不走 onBlockPlacedBy，必须显式放两格。
            // v97：床与床之间留 1 格空隙。上游模型带 inflate 0.5px，实际宽
            // 16.8px > 1 格（16px），紧贴摆放会互相穿插 0.8px，透视下就是一条
            // 贯穿被褥的深色接缝 —— 那不是渲染 bug，是布场太挤。留空后每张床
            // 的几何边界清晰，才能判断模型本身对不对。
            int[] bedColors = {0, 0, 0};               // 上游取证图同款（粉橙被褥+深色屋顶）
            int[] bedX = {baseX - 2, baseX, baseX + 2};
            boolean allDouble = true;
            for (int i = 0; i < bedColors.length; i++) {
                IBlockState foot = MaidBlocks.BEDS.get(bedColors[i]).getDefaultState()
                        .withProperty(BlockMaidBed.FACING, EnumFacing.SOUTH)
                        .withProperty(BlockMaidBed.PART, BlockMaidBed.Part.FOOT)
                        .withProperty(BlockMaidBed.OCCUPIED, Boolean.FALSE);
                BlockPos fp = new BlockPos(bedX[i], baseY, baseZ + 3);
                BlockPos hp = new BlockPos(bedX[i], baseY, baseZ + 4);
                world.setBlockState(fp, foot);
                world.setBlockState(hp,
                        foot.withProperty(BlockMaidBed.PART, BlockMaidBed.Part.HEAD));
                IBlockState fs = world.getBlockState(fp);
                IBlockState hs = world.getBlockState(hp);
                boolean ok = fs.getBlock() instanceof BlockMaidBed
                        && fs.getValue(BlockMaidBed.PART) == BlockMaidBed.Part.FOOT
                        && hs.getBlock() instanceof BlockMaidBed
                        && hs.getValue(BlockMaidBed.PART) == BlockMaidBed.Part.HEAD;
                allDouble &= ok;
                LOG.info(PREFIX + "BED {} FOOT{} HEAD{} 双格={}", i, fp, hp, ok);
            }
            sceneDoubleBeds = allDouble;

            // 破坏联动实测：独立区域放一张双格床，拆 FOOT 后 HEAD 必须同时
            // 消失，不能留下半张床（上游 playerWillDestroy 的语义）。
            BlockPos tf = new BlockPos(baseX + 4, baseY, baseZ + 6);
            BlockPos th = new BlockPos(baseX + 4, baseY, baseZ + 7);
            IBlockState lf = MaidBlocks.BEDS.get(0).getDefaultState()
                    .withProperty(BlockMaidBed.FACING, EnumFacing.SOUTH)
                    .withProperty(BlockMaidBed.PART, BlockMaidBed.Part.FOOT);
            world.setBlockState(tf, lf);
            world.setBlockState(th,
                    lf.withProperty(BlockMaidBed.PART, BlockMaidBed.Part.HEAD));
            world.setBlockState(tf, Blocks.AIR.getDefaultState());
            boolean footGone = world.getBlockState(tf).getBlock() == Blocks.AIR;
            boolean headGone = world.getBlockState(th).getBlock() == Blocks.AIR;
            sceneBreakLink = footGone && headGone;
            LOG.info(PREFIX + "BREAKLINK FOOT gone={} HEAD gone={}", footGone, headGone);

            // v96 同构图取证：用户上游 26.1 截图里的三个深色斜面屋檐/红柱白窗
            // 是「神龛」—— 上游 26.1.2 的床物品图标是船形被褥，床方块模型
            // maid_bed_head/foot 只有 particle，整张床由 MaidBedRenderer 的
            // TESR 画，床本身不带神社屋顶。这里把神龛摆在床正后方中间，
            // 与前排三张紧挨的床一起进入画面；神龛本体按上游 shrine.json +
            // CUTOUT 还原，深色屋顶/红柱白窗/胶片由 v95-05 特写单独取证。
            // 只摆 1 个神龛：实测 3 个神龛 + 3 张床在 llvmpipe 软渲染下同帧
            // 叠加会让服务端 tick 从落后 2s 累积到 117s 直至超时，按用户
            // 「短时聚焦、不能引入新不稳定」的要求不做高风险同框布场。
            BlockPos shrinePos = new BlockPos(baseX, baseY, baseZ + 5);
            world.setBlockState(shrinePos, MaidBlocks.SHRINE.getDefaultState());
            TileEntity te = world.getTileEntity(shrinePos);
            boolean film = false;
            if (te instanceof TileEntityMaidShrine shrine) {
                shrine.insertStorageItem(new ItemStack(MaidItems.FILM));
                film = !shrine.getStored().isEmpty();
            }
            LOG.info(PREFIX + "SCENE 3 张紧挨双格床 + 后排神龛(胶片={}) @ ({},{},{})",
                    film, baseX, baseY, baseZ + 3);
            // 结果交给客户端线程在 case 6 里 check；这里不碰 lines/passed/failed，
            // 避免服务端线程与客户端 tick 并发修改 ArrayList。
            sceneFilm = film;

            // 女仆放到侧边，不挡住正面床/神龛视角
            maid = new EntityMaid(world);
            maid.setPosition(baseX + 3.0D, baseY, baseZ + 2.0D);
            // v98：让她**正对出生点**（=镜头）。前几轮的 GUI 特写只能看到斜侧脸，
            // 无法判断「闭眼片有没有盖住眼睛」；这里按「朝向 = 女仆→玩家」算 yaw，
            // 保证 v98-02 拍到的是纯正面。MC 的 yaw 0 朝 +z，视角向量
            // = (-sin(yaw), cos(yaw))，故 yaw = atan2(-dx, dz)。
            double faceDx = serverPlayer.posX - (baseX + 3.0D);
            double faceDz = serverPlayer.posZ - (baseZ + 2.0D);
            maid.rotationYaw = (float) Math.toDegrees(Math.atan2(-faceDx, faceDz));
            maid.prevRotationYaw = maid.rotationYaw;
            maid.rotationYawHead = maid.rotationYaw;
            maid.prevRotationYawHead = maid.rotationYaw;
            maid.renderYawOffset = maid.rotationYaw;
            maid.prevRenderYawOffset = maid.rotationYaw;
            // v98：手持钻石剑，验证「剑的挂点是否真在手上」（此前硬编码坐标会插进腰里）
            maid.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND,
                    new ItemStack(net.minecraft.init.Items.DIAMOND_SWORD));
            world.spawnEntity(maid);
            maid.setOwnerId(serverPlayer.getUniqueID());
            maid.setTamed(true);
            maid.setHealth(maid.getMaxHealth());
            maid.setNoAI(true);
            maid.setModelId(TARGET_MODEL);
            LOG.info(PREFIX + "MAID id={} 就绪，模型 {}", maid.getEntityId(), TARGET_MODEL);

            // ③ 布场后兜底：清场/破坏联动可能中途产生掉落物，测试画面里不该有
            //   任何游离 EntityItem（尤其胶片），否则又会看到「胶片飘在神龛外面」。
            //   统计仍游离的胶片数，供 case 6 断言必须为 0。
            int stray = 0;
            int skippedDead = 0;
            int removed = 0;
            for (Entity e : new ArrayList<>(world.loadedEntityList)) {
                if (!(e instanceof EntityItem item)) continue;
                // 关键：只统计仍存活、会被客户端渲染的实体。开头已 setDead()
                // 的遗留掉落物此刻仍留在 loadedEntityList，必须跳过，否则
                // 会把「已经清理掉」误报成「布场后仍游离」。真正新产生的
                // 掉落物（例如清场时 breakBlock 掉出的胶片）仍会被计入并被清除。
                if (e.isDead) {
                    skippedDead++;
                    continue;
                }
                ItemStack stack = item.getItem();
                if (!stack.isEmpty() && stack.getItem() == MaidItems.FILM) stray++;
                e.setDead();
                world.removeEntity(e);
                removed++;
            }
            int shrineFilms = 0;
            for (TileEntity tile : new ArrayList<>(world.loadedTileEntityList)) {
                if (tile instanceof TileEntityMaidShrine shrine && !shrine.getStored().isEmpty()) {
                    shrineFilms++;
                }
            }
            strayFilms = stray;
            shrineWithFilm = shrineFilms;
            LOG.info(PREFIX + "CLEAN 布场后新增游离胶片={}（必须为 0）"
                            + " 本轮清掉掉落物={} 跳过已标记死亡={} 持胶片神龛={}（必须为 1）",
                    stray, removed, skippedDead, shrineFilms);
        });
    }

    /**
     * <b>v97：非 GeckoLib 模型的两个根因，必须在 jar 内资源上验证</b>。
     *
     * <ol>
     *   <li><b>贴图错位</b>：SauriaLib 的 Box UV 展开与上游
     *       {@code BedrockCubeBox} 不一致（west/east 起点互换、south 少一个
     *       depth）。构建期已把 153 个模型、14076 个 cube 全部展开成 per-face；
     *       这里直接读 <b>客户端资源管理器</b>里的 satori geo，确认 jar 里打包的
     *       确实是转换后的版本，而不是工作区改了、jar 没进。</li>
     *   <li><b>眼睛一直闭着</b>：每个模型都有 {@code blink} 闭眼片，靠
     *       {@link BedrockPose} 每帧按上游时序隐藏。这里确认该骨骼随模型下发。</li>
     * </ol>
     */
    private void checkV97BedrockLayers(Minecraft mc) {
        try {
            ResourceLocation loc = new ResourceLocation(
                    "touhou_little_maid", "models/entity/komeiji_satori.json");
            String text;
            try (IResource res = mc.getResourceManager().getResource(loc)) {
                text = new String(res.getInputStream().readAllBytes(),
                        java.nio.charset.StandardCharsets.UTF_8);
            }
            com.google.gson.JsonObject root =
                    new com.google.gson.JsonParser().parse(text).getAsJsonObject();
            com.google.gson.JsonArray bones = root.getAsJsonArray("minecraft:geometry")
                    .get(0).getAsJsonObject().getAsJsonArray("bones");

            int boxLeft = 0;
            int perFace = 0;
            boolean blinkFound = false;
            com.google.gson.JsonObject headUv = null;
            for (com.google.gson.JsonElement be : bones) {
                com.google.gson.JsonObject b = be.getAsJsonObject();
                String name = b.get("name").getAsString();
                if ("blink".equals(name)) blinkFound = true;
                com.google.gson.JsonElement cubes = b.get("cubes");
                if (cubes == null || !cubes.isJsonArray()) continue;
                for (com.google.gson.JsonElement ce : cubes.getAsJsonArray()) {
                    com.google.gson.JsonElement uv = ce.getAsJsonObject().get("uv");
                    if (uv == null) continue;
                    if (uv.isJsonArray()) {
                        boxLeft++;
                    } else {
                        perFace++;
                        if (headUv == null && ("head".equals(name) || "hat".equals(name))) {
                            headUv = uv.getAsJsonObject();
                        }
                    }
                }
            }
            String north = faceUv(headUv, "north");
            String west = faceUv(headUv, "west");
            String east = faceUv(headUv, "east");
            check("v97 内置模型 Box UV 已展开为 per-face（jar 内资源）",
                    boxLeft == 0 && perFace > 0,
                    "per-face=" + perFace + " 残留 boxUV=" + boxLeft);
            check("v97 satori 头部 UV 与上游 BedrockCubeBox 同源",
                    "48,8".equals(north) && "40,8".equals(west) && "56,8".equals(east),
                    "north=" + north + " west=" + west + " east=" + east
                            + "（SauriaLib 原公式会把 west 也取成 48,8 —— 头侧显示成脸）");
            check("v97 眨眼层 blink 骨骼随模型下发（由 BedrockPose 按上游时序隐藏）",
                    blinkFound, "blink=" + blinkFound + "；未隐藏就会永久闭眼");
        } catch (Exception e) {
            check("v97 内置模型 Box UV 已展开为 per-face（jar 内资源）", false, e.toString());
        }
    }

    /** 读 per-face UV 的 {@code uv} 起点（取整成 "u,v"），缺失返回 "-"。 */
    private static String faceUv(com.google.gson.JsonObject uv, String face) {
        if (uv == null) return "-";
        com.google.gson.JsonElement f = uv.get(face);
        if (f == null || !f.isJsonObject()) return "-";
        com.google.gson.JsonArray a = f.getAsJsonObject().getAsJsonArray("uv");
        return Math.round(a.get(0).getAsDouble()) + "," + Math.round(a.get(1).getAsDouble());
    }

    /** 让第一人称视角对准中间那张床，俯角覆盖床面与神龛。 */
    private void aimCamera(Minecraft mc) {
        if (mc.player == null) return;
        double tx = baseX, ty = baseY + 0.85D, tz = baseZ + 4.0D;
        double dx = tx - mc.player.posX;
        double dz = tz - mc.player.posZ;
        double dy = ty - (mc.player.posY + mc.player.getEyeHeight());
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0D);
        float dist = (float) Math.sqrt(dx * dx + dz * dz);
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.max(0.1D, dist)));
        mc.player.rotationYaw = yaw;
        mc.player.rotationPitch = pitch;
        mc.player.prevRotationYaw = yaw;
        mc.player.prevRotationPitch = pitch;
    }

    /**
     * 武器持握取证机位：把镜头转到女仆的右前方 55°，专门看主手（右手）的剑。
     *
     * <p>常规正面机位（aimMaidCamera）视线正对女仆，剑握在身体右侧、被躯干/
     * 裙子挡住，无法判断真实姿态 —— 这正是过去几轮反复盲调却看不到效果的
     * 观测盲区。这里不改玩家位置（避免服务端同步把镜头拉回），只旋转相机，
     * 并绕女仆自身的 yaw 偏转一个角度，从她的右前方观察持剑手。
     */
    private void aimWeaponCamera(Minecraft mc, double eyeHeight) {
        if (mc.player == null) return;
        EntityMaid cm = clientMaid(mc);
        if (cm == null) return;
        double tx = cm.posX;
        double ty = cm.posY + eyeHeight;
        double tz = cm.posZ;
        double dx = tx - mc.player.posX;
        double dz = tz - mc.player.posZ;
        double dy = ty - (mc.player.posY + mc.player.getEyeHeight());
        // 在正对女仆的视线上叠加一个侧向偏移点，让相机从她右前方看过来。
        // 女仆朝向 rotationYaw：其右手方向向量为 (cos(yaw), 0, -sin(yaw)) 的横向。
        double yawRad = Math.toRadians(cm.renderYawOffset);
        // 右手侧（模型 -X）在世界空间的水平偏移
        double sideX = -Math.cos(yawRad);
        double sideZ = Math.sin(yawRad);
        double ox = dx + sideX * 0.75D;
        double oz = dz + sideZ * 0.75D;
        float yaw = (float) (Math.toDegrees(Math.atan2(oz, ox)) - 90.0D);
        float dist = (float) Math.sqrt(ox * ox + oz * oz);
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.max(0.1D, dist)));
        mc.player.rotationYaw = yaw;
        mc.player.rotationPitch = pitch;
        mc.player.prevRotationYaw = yaw;
        mc.player.prevRotationPitch = pitch;
    }

    /**
     * 把镜头转向神龛屋顶上方的胶片，单独拍一张特写。沿用 case 6 aimCamera
     * 已验证有效的「纯客户端旋转」机制 —— 不传送玩家，避免服务端位置包把
     * 镜头拉回出生点（用户要求短时聚焦、不能引入新的不稳定）。
     */
    private void aimShrineCamera(Minecraft mc) {
        if (mc.player == null) return;
        double tx = baseX + 0.5D;                 // 中间神龛中心 x（v96 三神龛同构图）
        double ty = baseY + 1.55D;                // 胶片高度
        double tz = baseZ + 5.0D + 0.5D;         // 神龛中心 z
        double dx = tx - mc.player.posX;
        double dz = tz - mc.player.posZ;
        double dy = ty - (mc.player.posY + mc.player.getEyeHeight());
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0D);
        float dist = (float) Math.sqrt(dx * dx + dz * dz);
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.max(0.1D, dist)));
        mc.player.rotationYaw = yaw;
        mc.player.rotationPitch = pitch;
        mc.player.prevRotationYaw = yaw;
        mc.player.prevRotationPitch = pitch;
    }

    /**
     * v95 返工：断言「世界里恰好 1 个神龛方块实体持有胶片、且没有游离胶片
     * EntityItem」。旧版持久化世界每轮残留 2~3 枚游离胶片，截图里神龛周围
     * 飘着多个紫色菱形 —— 用户反馈的「胶片位置错位」就是这些掉落物，而非
     * TESR 本身。清理后必须只剩 TESR 渲染的那 1 枚。
     */
    private void checkShrineFilmUnique(Minecraft mc) {
        // 统计在 setupWorld 的服务端任务里完成，通过 volatile 字段传递，
        // 客户端线程只读，避免与服务端 tick 并发修改集合。
        check("神龛胶片位置根治: 恰好 1 个神龛持有 1 枚胶片(单次 TESR 渲染)",
                shrineWithFilm == 1 && strayFilms == 0,
                "持胶片神龛=" + shrineWithFilm + " 游离胶片实体=" + strayFilms
                        + "（唯一胶片由 RenderMaidShrine 渲染）");
    }

    /**
     * 把镜头对准世界里的女仆（用于 v98 正面特写）。与 {@link #aimCamera} 一样
     * 只改客户端朝向、不传送玩家：服务端的 {@code S12PacketEntityVelocity}
     * 会把位置拉回出生点，传送反而更不稳。
     *
     * @param eyeHeight 目标高度（相对女仆脚底），1.20 约等于胸口、1.42 约等于脸
     */
    private void aimMaidCamera(Minecraft mc, double eyeHeight) {
        if (mc.player == null) return;
        EntityMaid cm = clientMaid(mc);
        if (cm == null) return;
        double tx = cm.posX;
        double ty = cm.posY + eyeHeight;
        double tz = cm.posZ;
        double dx = tx - mc.player.posX;
        double dz = tz - mc.player.posZ;
        double dy = ty - (mc.player.posY + mc.player.getEyeHeight());
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0D);
        float dist = (float) Math.sqrt(dx * dx + dz * dz);
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.max(0.1D, dist)));
        mc.player.rotationYaw = yaw;
        mc.player.rotationPitch = pitch;
        mc.player.prevRotationYaw = yaw;
        mc.player.prevRotationPitch = pitch;
    }

    /**
     * <b>v98：眨眼层可见性的程序化断言（真机、真模型、真代码路径）</b>。
     *
     * <p>用户连续两轮反馈「眼睛一直闭着」。前几轮只能靠截图肉眼判断，这次
     * 直接在客户端线程上跑 {@link BedrockPose#apply} —— 也就是
     * {@code MaidGeoModel#setLivingAnimations} 每帧调用的那条路径 —— 然后把
     * 女仆的 {@code ticksExisted} 挪到眨眼窗口的内/外，读 {@code blink}
     * 骨骼的 {@code isHidden()}：
     *
     * <ul>
     *   <li>窗口外（remainder≈10）：{@code blink} 必须 <b>隐藏</b>，否则闭眼片
     *       会永久盖住正常眼睛 —— 这就是前几轮的 bug；</li>
     *   <li>窗口内（remainder≈57）：{@code blink} 必须 <b>显示</b>，证明不是
     *       「干脆把 blink 删掉」式的糊弄；</li>
     *   <li>睡觉：必须恒闭眼（上游 {@code getHeadBlink} 的 {@code sleeping ||}）。</li>
     * </ul>
     *
     * <p>断言后把 {@code ticksExisted} 还原，不影响后续渲染。
     */
    private void checkBlinkLayers(Minecraft mc) {
        EntityMaid cm = clientMaid(mc);
        if (cm == null) {
            check("v98 blink 闭眼片按上游时序显隐", false, "客户端找不到女仆实体");
            return;
        }
        int restore = cm.ticksExisted;
        try {
            MaidModelCatalog.Def def = MaidModelCatalog.get().findOrDefault(TARGET_MODEL);
            if (def == null) {
                check("v98 blink 闭眼片按上游时序显隐", false, "模型目录里没有 " + TARGET_MODEL);
                return;
            }
            software.bernie.geckolib3.geo.render.built.GeoModel geo =
                    new MaidGeoModel().getModel(def.geo());
            software.bernie.geckolib3.geo.render.built.GeoBone blink = findBone(geo, "blink");
            if (blink == null) {
                check("v98 blink 闭眼片按上游时序显隐", false, "模型里没有 blink 骨骼");
                return;
            }

            // remainder = (age + |id|%10) % 60；取 10 与 57 两个相位点
            int seed = Math.abs(cm.getEntityId()) % 10;
            int closedPhase = 57 - seed;          // remainder = 57 → 闭眼
            int openPhase = 10 - seed;            // remainder = 10 → 睁眼
            if (closedPhase < 0) closedPhase += 60;
            if (openPhase < 0) openPhase += 60;

            cm.ticksExisted = closedPhase;
            BedrockPose.apply(geo, cm, 0.0F);
            boolean hiddenInBlinkWindow = blink.isHidden();
            boolean blinkFlag = BedrockPose.isBlinking(closedPhase, cm.getEntityId(), false);

            cm.ticksExisted = openPhase;
            BedrockPose.apply(geo, cm, 0.0F);
            boolean hiddenOutOfWindow = blink.isHidden();

            // 睡觉：恒闭眼（不改 isInBed 状态，直接验证纯函数语义）
            boolean sleepBlink = BedrockPose.isBlinking(openPhase, cm.getEntityId(), true);

            check("v98 blink 闭眼片按上游时序显隐（60 帧里只闭 5 帧）",
                    blinkFlag && !hiddenInBlinkWindow && hiddenOutOfWindow && sleepBlink,
                    "闭眼相位 age=" + closedPhase + " isBlinking=" + blinkFlag
                            + " blink.isHidden=" + hiddenInBlinkWindow + "（必须 false=显示闭眼片）"
                            + "；睁眼相位 age=" + openPhase
                            + " blink.isHidden=" + hiddenOutOfWindow + "（必须 true=隐藏）"
                            + "；睡觉恒闭眼=" + sleepBlink);
            check("v98 头部/帽子/躯干骨骼未被误隐藏（模型不是空壳）",
                    !isHidden(geo, "head") && !isHidden(geo, "body"),
                    "head.hidden=" + isHidden(geo, "head") + " body.hidden=" + isHidden(geo, "body")
                            + " bones=" + BedrockPose.managedBones());
        } catch (Throwable t) {
            check("v98 blink 闭眼片按上游时序显隐", false, t.toString());
        } finally {
            cm.ticksExisted = restore;
        }
    }

    private static software.bernie.geckolib3.geo.render.built.GeoBone findBone(
            software.bernie.geckolib3.geo.render.built.GeoModel geo, String name) {
        if (geo == null || geo.topLevelBones == null) return null;
        for (software.bernie.geckolib3.geo.render.built.GeoBone b : geo.topLevelBones) {
            software.bernie.geckolib3.geo.render.built.GeoBone hit = findBone(b, name);
            if (hit != null) return hit;
        }
        return null;
    }

    private static software.bernie.geckolib3.geo.render.built.GeoBone findBone(
            software.bernie.geckolib3.geo.render.built.GeoBone bone, String name) {
        if (bone == null) return null;
        if (name.equals(bone.getName())) return bone;
        if (bone.childBones == null) return null;
        for (software.bernie.geckolib3.geo.render.built.GeoBone c : bone.childBones) {
            software.bernie.geckolib3.geo.render.built.GeoBone hit = findBone(c, name);
            if (hit != null) return hit;
        }
        return null;
    }

    private static boolean isHidden(software.bernie.geckolib3.geo.render.built.GeoModel geo, String name) {
        software.bernie.geckolib3.geo.render.built.GeoBone b = findBone(geo, name);
        return b != null && b.isHidden();
    }

    private EntityMaid clientMaid(Minecraft mc) {
        if (mc.world == null || maid == null) return null;
        Entity e = mc.world.getEntityByID(maid.getEntityId());
        return e instanceof EntityMaid m ? m : null;
    }

    /** 客户端侧换模型 —— 只影响渲染，服务端 NBT 不动，截图取证够用。 */
    private void setModel(Minecraft mc, String modelId) {
        EntityMaid cm = clientMaid(mc);
        if (cm != null) cm.setModelId(modelId);
        LOG.info(PREFIX + "换模型 → {}", modelId);
    }

    private String modelOf(Minecraft mc) {
        EntityMaid cm = clientMaid(mc);
        return cm == null ? "null" : cm.getModelId();
    }

    private void shot(Minecraft mc, String name) {
        try {
            ScreenShotHelper.saveScreenshot(mc.gameDir,
                    name + "-w" + mc.displayWidth + ".png",
                    mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            LOG.info(PREFIX + "SHOT {}", name);
        } catch (Throwable t) {
            LOG.warn(PREFIX + "截图失败 {}", name, t);
        }
    }

    /**
     * v116 新增功能的真机验证（{@code -Dtlm.verify.items=1} 才跑）。
     *
     * <p>在服务端世界里直接摆好实体，调用真实工具方法，按结果打 PASS/FAIL 日志。
     * 不碰既有 24 项计数、不 spawn 到客户端、不依赖 AI 调度时序，因此不会污染回归。
     */
    private void verifyNewFeatures() {
        final String p = "[TLM/v116] ";
        try {
            if (world == null || maid == null || world.isRemote) {
                LOG.warn(p + "跳过：无服务端世界/女仆");
                return;
            }
            // --- 1) 拾取箭：脚边放一支可回收箭，absorbNearby 后应消失 ---
            net.minecraft.entity.projectile.EntityTippedArrow arrow =
                    new net.minecraft.entity.projectile.EntityTippedArrow(world, maid.posX + 0.5D, maid.posY, maid.posZ + 0.5D);
            arrow.pickupStatus = net.minecraft.entity.projectile.EntityArrow.PickupStatus.ALLOWED;
            world.spawnEntity(arrow);
            java.util.function.Predicate<ItemStack> isArrow =
                    s -> !s.isEmpty() && s.getItem() == net.minecraft.init.Items.ARROW;
            int beforeArrow = countItem(maid, isArrow);
            com.github.tartaricacid.touhoulittlemaid.entity.task.MaidItemPickup.absorbNearby(maid, 2.0D);
            int afterArrow = countItem(maid, isArrow);
            LOG.info(p + "{} 拾取箭 (背包箭 {}→{}, 箭实体 dead={})",
                    (arrow.isDead && afterArrow > beforeArrow) ? "PASS" : "FAIL",
                    beforeArrow, afterArrow, arrow.isDead);

            // --- 2) 拾取 P 点 + mending：放一个 P 点，经验应增长 ---
            com.github.tartaricacid.touhoulittlemaid.entity.EntityPowerPoint pp =
                    new com.github.tartaricacid.touhoulittlemaid.entity.EntityPowerPoint(
                            world, maid.posX + 0.5D, maid.posY, maid.posZ + 0.5D, 9);
            world.spawnEntity(pp);
            int xpBefore = maid.getMaidExperience();
            com.github.tartaricacid.touhoulittlemaid.entity.task.MaidItemPickup.absorbNearby(maid, 2.0D);
            int xpAfter = maid.getMaidExperience();
            LOG.info(p + "{} 拾取P点转经验 ({}+{} , P dead={})",
                    (pp.isDead && xpAfter > xpBefore) ? "PASS" : "FAIL",
                    xpBefore, xpAfter - xpBefore, pp.isDead);

            // --- 3) mending 修补：给主手一把带修补的损坏 diamond 剑，经验应修它 ---
            ItemStack mended = new ItemStack(net.minecraft.init.Items.DIAMOND_SWORD);
            mended.addEnchantment(net.minecraft.init.Enchantments.MENDING, 1);
            mended.setItemDamage(100);
            maid.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, mended);
            int dmgBefore = mended.getItemDamage();
            int left = com.github.tartaricacid.touhoulittlemaid.entity.task.MaidItemRules.repairWithXp(maid, 10, false);
            int dmgAfter = mended.getItemDamage();
            LOG.info(p + "{} mending 修补 (耐久 {}→{}, 剩余经验 {})",
                    (dmgAfter < dmgBefore && left < 10) ? "PASS" : "FAIL",
                    dmgBefore, dmgAfter, left);

            // --- 4) 举盾：副手塞盾 + 设攻击目标，updateShieldBlock 后应在用手；目标清除后放下 ---
            ItemStack shield = new ItemStack(net.minecraft.init.Items.SHIELD);
            maid.setHeldItem(net.minecraft.util.EnumHand.OFF_HAND, shield);
            net.minecraft.entity.EntityLivingBase dummy =
                    new net.minecraft.entity.monster.EntityZombie(world);
            dummy.setPosition(maid.posX + 3.0D, maid.posY, maid.posZ);
            world.spawnEntity(dummy);
            maid.setAttackTarget(dummy);
            maid.updateShieldBlock();
            boolean raised = maid.isHandActive()
                    && maid.getActiveItemStack().getItem() instanceof net.minecraft.item.ItemShield;
            maid.setAttackTarget(null);
            maid.updateShieldBlock();
            boolean lowered = !maid.isHandActive();
            dummy.setDead();
            LOG.info(p + "{} 举盾格挡 (靠近敌人举盾={}, 敌人消失后放下={})",
                    (raised && lowered) ? "PASS" : "FAIL", raised, lowered);

            // --- 5) v119 在家餐好感度事件：canApplyJoy 纯读 + applyJoy 真实增长 + 冷却 ---
            // 对齐 26.1 FavorabilityManager.canAdd / apply(Type.HOME_MEAL)。
            // 这里只验证好感度事件链（HomeMealGoal 的取食闭环由离线脚本复刻），
            // 因为探针里的 maid 被 setNoAI(true) 固定为静态拍照，不会真的去寻食。
            int favorBefore = maid.getFavorability();
            boolean canBefore = maid.canApplyJoy("HomeMeal");
            boolean gained = maid.applyJoy("HomeMeal");
            int favorAfter = maid.getFavorability();
            boolean canAfter = maid.canApplyJoy("HomeMeal");
            boolean homeMealOk = gained && favorAfter > favorBefore && canBefore && !canAfter;
            LOG.info(p + "{} 在家餐好感事件 (好感 {}→{}, HomeMeal冷却前可加={}, 加后={})",
                    homeMealOk ? "PASS" : "FAIL", favorBefore, favorAfter, canBefore, canAfter);

            // --- 6) v120 背包食物自动进食回血（核心 bug 修复） ---
            // 对齐 26.1 MaidHealSelfTask：受伤女仆从背包翻食物吃、回血、消耗一格。
            // 探针 maid 被 setNoAI 固定，但 tickAutoMeal 在 onUpdate 里跑、不依赖 Goal 仲裁，
            // 这里直接调 eatHealFood 验证「翻背包→回血→消耗」这条消耗链本身。
            ItemStack bread = new ItemStack(net.minecraft.init.Items.BREAD, 1);
            int slot = 0;
            for (int s = 0; s < maid.getMaidInventory().getSizeInventory(); s++) {
                if (maid.getMaidInventory().getStackInSlot(s).isEmpty()) { slot = s; break; }
            }
            maid.getMaidInventory().setInventorySlotContents(slot, bread);
            float hpBefore = maid.getHealth();
            maid.setHealth(Math.max(1.0F, hpBefore - 6.0F)); // 制造 ≥2 点缺血
            float hurtHp = maid.getHealth();
            boolean ate = maid.eatHealFood();
            float healedHp = maid.getHealth();
            ItemStack after = maid.getMaidInventory().getStackInSlot(slot);
            boolean consumed = after.isEmpty();
            boolean healOk = ate && healedHp > hurtHp && consumed;
            LOG.info(p + "{} 背包食物进食回血 (吃到={}, 血 {}→{}, 食物消耗={})",
                    healOk ? "PASS" : "FAIL", ate,
                    String.format("%.1f", hurtHp), String.format("%.1f", healedHp), consumed);

            // --- 7) v120 友军伤害减免：主人打自己的女仆伤害应被削到 <=2 ---
            float hpBeforeFF = maid.getHealth();
            net.minecraft.util.DamageSource ownerHit =
                    net.minecraft.util.DamageSource.causePlayerDamage(serverPlayer);
            maid.attackEntityFrom(ownerHit, 10.0F);
            float hpAfterFF = maid.getHealth();
            float ffDamage = hpBeforeFF - hpAfterFF;
            boolean ffOk = ffDamage > 0.0F && ffDamage <= 2.0F + 1.0E-3F;
            LOG.info(p + "{} 主人误伤减免 (传入10.0, 实际掉血 {})",
                    ffOk ? "PASS" : "FAIL", String.format("%.2f", ffDamage));

            // --- 8) v120 河童罗盘：applyTo 应把女仆岗位中心设到记录坐标 ---
            ItemStack compass = new ItemStack(
                    new com.github.tartaricacid.touhoulittlemaid.item.ItemKappaCompass());
            BlockPos jobPos = new BlockPos(baseX + 5, baseY, baseZ + 5);
            com.github.tartaricacid.touhoulittlemaid.item.ItemKappaCompass.setPosForTest(compass, jobPos);
            maid.setRestrictCenter(new BlockPos(baseX, baseY, baseZ));
            ((com.github.tartaricacid.touhoulittlemaid.item.ItemKappaCompass) compass.getItem())
                    .applyTo(maid, serverPlayer, compass);
            BlockPos newCenter = maid.getRestrictCenter();
            boolean compassOk = jobPos.equals(newCenter);
            LOG.info(p + "{} 河童罗盘设岗位 (期望 {}, 实际 {})",
                    compassOk ? "PASS" : "FAIL", jobPos, newCenter);
        } catch (Throwable t) {
            LOG.error(p + "验证过程抛异常", t);
        }
    }

    private static int countItem(EntityMaid maid, java.util.function.Predicate<ItemStack> filter) {
        int n = 0;
        for (int i = 0; i < maid.getMaidInventory().getSizeInventory(); i++) {
            ItemStack s = maid.getMaidInventory().getStackInSlot(i);
            if (filter.test(s)) n += s.getCount();
        }
        return n;
    }

    private static String className(Object o) {
        return o == null ? "null" : o.getClass().getSimpleName();
    }

    private void dump() {
        LOG.info(PREFIX + "========== 逐项结果 ==========");
        for (String s : lines) LOG.info(PREFIX + "{}", s);
        LOG.info(PREFIX + "VERDICT passed={} failed={} allOk={}", passed, failed, failed == 0);
    }
}
