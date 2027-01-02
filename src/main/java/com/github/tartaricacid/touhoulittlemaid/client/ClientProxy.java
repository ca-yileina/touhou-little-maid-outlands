package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.proxy.CommonProxy;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.fml.client.registry.IRenderFactory;
import net.minecraftforge.fml.client.registry.RenderingRegistry;

/**
 * <b>客户端代理</b>：只在物理客户端被 {@code @SidedProxy} 实例化，
 * 负责注册实体渲染器。服务端加载不到本类，因此看不到
 * {@code RenderingRegistry} / {@code RenderMaid} / {@code ModelMaid}。
 *
 * <p>1.12.2 用 {@code RenderingRegistry.registerEntityRenderingHandler(
 * Class<T>, IRenderFactory<? super T>)}；26.1 用
 * {@code EntityRenderersEvent.RegisterRenderers} + {@code EntityType}。
 * 机制重写，语义一致：把实体类绑定到一个渲染器工厂。
 */
public final class ClientProxy extends CommonProxy {

    /**
     * 初始化 SauriaLib 的资源缓存。
     *
     * <p>SauriaLib 把 {@code GeckoLib.initialize()} 放在 example mod 的
     * preInit 里，而 {@code saurialib.cfg} 默认 {@code Enable Example Mod=false}，
     * 于是 {@code GeckoLib.hasInitialized} 永远是 false，{@code GeckoLibCache}
     * 既不注册 reload listener 也不扫描 geo/animations —— 渲染实体时直接抛
     * {@code "GeckoLib was never initialized!"}。这里在自己 mod 的客户端
     * preInit 里补上，并立即刷一次缓存，保证进世界前 geoModels 已就绪。
     */
    private static boolean initGeckoCache() {
        try {
            Class.forName("software.bernie.geckolib3.renderers.geo.GeoEntityRenderer");
            software.bernie.geckolib3.GeckoLib.initialize();
            software.bernie.geckolib3.resource.GeckoLibCache.getInstance().func_110549_a(
                    Minecraft.getMinecraft().getResourceManager());
            return true;
        } catch (Throwable t) {
            TouhouLittleMaid.LOGGER.warn("[TLM/gecko] SauriaLib 缓存初始化失败: {}", t.toString());
            return false;
        }
    }

    /** 只有 geo 模型缓存确实填充了，才敢用 GeoRenderMaid；否则回退旧渲染器。 */
    private static boolean geckoReady() {
        try {
            var models = software.bernie.geckolib3.resource.GeckoLibCache.getInstance().getGeoModels();
            return models != null && !models.isEmpty();
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public String sideName() { return "client"; }

    @Override
    public String rendererDescription() {
        return "RenderMaid + ModelMaid (12 parts / 7 poses) + 动态皮肤包贴图";
    }

    @Override
    public void preInit() {
        com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.CHAIR
                .setTileEntityItemStackRenderer(ChairModelRenderer.INSTANCE);
        // 上游 26.1.2 内置默认皮肤包（GeckoLib3 geo 模型）→ 1.12.2 资源布局。
        // 有可用模型且 SauriaLib 在 classpath 上，就用真实骨骼模型渲染女仆；
        // 否则自动回退到已验证可用的 RenderMaid，绝不让游戏因缺前置而崩。
        boolean cacheReady = initGeckoCache();
        MaidModelCatalog.get().load();
        // r47：资源重载（F3+T / 资源包切换）时清掉家具 Bedrock 网格缓存，避免旧模型残留。
        try {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
            if (mc != null && mc.getResourceManager()
                    instanceof net.minecraft.client.resources.IReloadableResourceManager rrm) {
                rrm.registerReloadListener(mgr -> BedrockFurnitureModel.clearCache());
            }
        } catch (Throwable ignored) {
            // 资源管理器尚未就绪时不影响启动
        }
        // v99：poseController 按「当前模型动画文件里真实存在的动画名」选状态，
        // 避免 27 个 GeckoLib 动画文件里缺某个名字时播空壳动画。
        EntityMaid.GECKO_MODEL_CHECK = MaidModelCatalog.get()::isGecko;
        EntityMaid.GECKO_ANIMATION_CHECK = MaidModelCatalog.get()::hasAnimation;
        // r28：把「modelId → 自带 animation.json 关键帧」解析器注入原生动画引擎。
        BedrockAnimation.setClipResolver(id -> {
            MaidModelCatalog.Def d = MaidModelCatalog.get().find(id);
            return d == null ? null : MaidModelCatalog.get().bedrockClip(d);
        });
        // r43：BEDROCK 皮肤包的 .animation_controllers.json 状态机解析器（默认 opt-in）。
        BedrockAnimation.setControllerResolver(MaidModelCatalog.get()::controllerFor);
        if (TouhouLittleMaid.SKINS != null) {
            MaidModelCatalog.get().registerBuiltin(TouhouLittleMaid.SKINS.registry());
        }
        // build253 根因修复：全局原生开关 TLM_NATIVE_RENDER=1 / -Dtlm.nativeRender=1
        // 曾在这里把 RenderMaidNative 注册成【唯一】实体渲染器，彻底绕开 GeoRenderMaid
        // 的智能分派。RenderMaidNative 只支持 BEDROCK，对 GECKO 模型直接 return，
        // 于是所有 GECKO 女仆（含内置 winefox）在开关残留时全部「消失 / 变回旧模型」。
        //
        // 现在无论开关如何，唯一注册入口都是 GeoRenderMaid：它按模型类型分派——
        // GECKO 恒走 SauriaLib；BEDROCK 在全局开关打开时强制走原生（A/B 取证语义
        // 已收敛到 GeoRenderMaid.forceNativeBedrock()）。这样 GECKO 在任何配置下
        // 都不可能被送进原生空气路径，与本模块「GECKO 永不走原生」的契约一致。
        if (MaidModelCatalog.get().isEmpty() || !cacheReady || !geckoReady()) {
            // 安全网：SauriaLib 缓存确实不可用时，SauriaLib 路径本身无法工作，
            // 只能回退旧 12 方块模型；这只影响极端环境（缺 SauriaLib / 缓存初始化失败）。
            RenderingRegistry.registerEntityRenderingHandler(
                    EntityMaid.class,
                    (IRenderFactory<EntityMaid>) RenderMaid::new);
            TouhouLittleMaid.LOGGER.warn(
                    "[TLM/client] GeckoLib/SauriaLib 缓存不可用，回退 RenderMaid 旧模型。"
                    + " 若你期望 GECKO 模型正常显示，请确认已安装 SauriaLib 3-3.2.0"
                    + "（modid geckolib3）且未禁用其 example mod 初始化");
        } else {
            RenderingRegistry.registerEntityRenderingHandler(
                    EntityMaid.class,
                    (IRenderFactory<EntityMaid>) GeoRenderMaid::new);
            TouhouLittleMaid.LOGGER.info(
                    "[TLM/client] 已注册 GeoRenderMaid：按模型类型智能分派渲染引擎"
                    + "（GECKO→SauriaLib，BEDROCK→原生/SauriaLib；全局原生开关仅作用于 BEDROCK）");
        }
        RenderingRegistry.registerEntityRenderingHandler(
                com.github.tartaricacid.touhoulittlemaid.entity.projectile.MaidFishingHook.class,
                (IRenderFactory<com.github.tartaricacid.touhoulittlemaid.entity.projectile.MaidFishingHook>)
                        RenderMaidFishingHook::new);
        // P 点实体：对齐上游的 4×4 图集 billboard 发光片（RenderPowerPoint）
        RenderingRegistry.registerEntityRenderingHandler(
                com.github.tartaricacid.touhoulittlemaid.entity.EntityPowerPoint.class,
                (IRenderFactory<com.github.tartaricacid.touhoulittlemaid.entity.EntityPowerPoint>)
                        RenderPowerPoint::new);

        // 投掷 P 点飞行物：对齐上游 ThrownItemRenderer，拿物品图标当飞行中的样子
        RenderingRegistry.registerEntityRenderingHandler(
                com.github.tartaricacid.touhoulittlemaid.entity.projectile.EntityThrowPowerPoint.class,
                (IRenderFactory<com.github.tartaricacid.touhoulittlemaid.entity.projectile.EntityThrowPowerPoint>)
                        manager -> new net.minecraft.client.renderer.entity.RenderSnowball<>(
                                manager, com.github.tartaricacid.touhoulittlemaid.registry.MaidItems.POWER_POINT,
                                net.minecraft.client.Minecraft.getMinecraft().getRenderItem()));

        // 御币弹幕（build176）：彩色发光 billboard 片，替代旧版拿箭矢冒充。
        RenderingRegistry.registerEntityRenderingHandler(
                com.github.tartaricacid.touhoulittlemaid.entity.projectile.EntityDanmaku.class,
                (IRenderFactory<com.github.tartaricacid.touhoulittlemaid.entity.projectile.EntityDanmaku>)
                        com.github.tartaricacid.touhoulittlemaid.client.RenderDanmaku::new);

        // 妖精实体（build 153）：上游 bedrock 骨骼模型 + 程序化摆动。
        // v126 曾用妖精蛋图标做精灵渲染（怕骨骼渲染崩客户端），结果是妖精
        // 看起来像一个飘着的蛋 —— 属于「做了却是残废功能」。现在模型资源齐全、
        // UV 已按上游公式展开、摆动公式逐项对齐，改为 GeoRenderFairy，
        // 并把 RenderFairy 保留为渲染异常时的兜底（见 GeoRenderFairy）。
        RenderingRegistry.registerEntityRenderingHandler(
                com.github.tartaricacid.touhoulittlemaid.entity.EntityFairy.class,
                (IRenderFactory<com.github.tartaricacid.touhoulittlemaid.entity.EntityFairy>)
                        GeoRenderFairy::new);

        // 魔理沙的扫帚：1.12.2 程序化三块长方体模型（见 ModelBroom），
        // 只在本类内使用 pushMatrix/popMatrix，不改全局 GL 状态。
        RenderingRegistry.registerEntityRenderingHandler(
                com.github.tartaricacid.touhoulittlemaid.entity.EntityBroom.class,
                (IRenderFactory<com.github.tartaricacid.touhoulittlemaid.entity.EntityBroom>)
                        RenderBroom::new);

        // 椅子：同样用程序化长方体近似（本包没有上游 chair 的 geo / 贴图）
        RenderingRegistry.registerEntityRenderingHandler(
                com.github.tartaricacid.touhoulittlemaid.entity.EntityChair.class,
                (IRenderFactory<com.github.tartaricacid.touhoulittlemaid.entity.EntityChair>)
                        RenderChair::new);
        // 女仆墓碑（对齐上游 EntityTombstoneRenderer）：Bedrock 模型 + 维度贴图 + 名字标签
        RenderingRegistry.registerEntityRenderingHandler(
                com.github.tartaricacid.touhoulittlemaid.entity.EntityTombstone.class,
                com.github.tartaricacid.touhoulittlemaid.client.RenderTombstone.FACTORY);

        // 祭坛：核心方块不可见，只渲染 6 个漂浮物品
        net.minecraftforge.fml.client.registry.ClientRegistry.bindTileEntitySpecialRenderer(
                com.github.tartaricacid.touhoulittlemaid.block.TileEntityMaidAltar.class,
                new RenderMaidAltar());
        // 祭坛 38 格替身的方块模型全部为空（外观由核心 TESR 画上游 Bedrock 模型），
        // 不映射会渲染成紫黑方块，这里显式告诉模型加载器「没有方块模型」。
        net.minecraftforge.client.model.ModelLoader.setCustomStateMapper(
                com.github.tartaricacid.touhoulittlemaid.block.MaidBlocks.ALTAR,
                blockIn -> java.util.Map.of());

        // v94 神龛供奉物品：对照上游 26.1 ShrineRenderer，本体由 shrine.json
        // + CUTOUT 层画，这里只补那枚旋转的胶片。此前完全没绑定 TESR，
        // 是用户反馈「神龛还没修好」的实际缺口。
        net.minecraftforge.fml.client.registry.ClientRegistry.bindTileEntitySpecialRenderer(
                com.github.tartaricacid.touhoulittlemaid.block.TileEntityMaidShrine.class,
                new RenderMaidShrine());

        // v96 女仆床：对齐上游 26.1.2 MaidBedRenderer，改由 TESR 直接画整张
        // 跨两格的 Bedrock 网格（128x128 atlas + 像素级 UV），不再用 1.12.2
        // block model 的轴对齐长方体近似。TileEntityJoy 为多个可坐方块共用，
        // RenderMaidBed 内部只在 FOOT 且方块为 BlockMaidBed 时绘制。
        net.minecraftforge.fml.client.registry.ClientRegistry.bindTileEntitySpecialRenderer(
                com.github.tartaricacid.touhoulittlemaid.block.TileEntityJoy.class,
                new RenderMaidBed());

        // build211 棋盘：三种棋盘各有自己的方块实体，必须<b>按具体类</b>绑定 ——
        // TileEntityRendererDispatcher 是「先精确匹配、再沿父类上溯」，三个棋盘实体
        // 都继承 TileEntityJoy，不单独绑就会落到上面的 RenderMaidBed 上，棋盘整块不画。
        net.minecraftforge.fml.client.registry.ClientRegistry.bindTileEntitySpecialRenderer(
                com.github.tartaricacid.touhoulittlemaid.block.TileEntityGomoku.class,
                new RenderGameBoard());
        net.minecraftforge.fml.client.registry.ClientRegistry.bindTileEntitySpecialRenderer(
                com.github.tartaricacid.touhoulittlemaid.block.TileEntityChineseChess.class,
                new RenderGameBoard());
        net.minecraftforge.fml.client.registry.ClientRegistry.bindTileEntitySpecialRenderer(
                com.github.tartaricacid.touhoulittlemaid.block.TileEntityWChess.class,
                new RenderGameBoard());

        // v191 家具 3D 建模：garage_kit / picnic_basket / snack_cabinet 三个方块此前
        // 只是 cube_all 单图立方体（用户反馈「只有贴图、放出来没有建模」）。改由 TESR
        // 直接画上游 26.1.2 Bedrock 网格（手办展台 / 野餐垫 / 零食柜），block model
        // 已改为空 elements 避免底色重叠。
        net.minecraftforge.fml.client.registry.ClientRegistry.bindTileEntitySpecialRenderer(
                com.github.tartaricacid.touhoulittlemaid.block.TileEntityMaidStorage.class,
                new RenderBedrockFurniture());

        // r58：野餐垫由 TESR 绘制外观（默认方块模型置空）；雕像与手办暂缓，后续完善
        net.minecraftforge.fml.client.registry.ClientRegistry.bindTileEntitySpecialRenderer(
                com.github.tartaricacid.touhoulittlemaid.block.TileEntityPicnicMat.class,
                new RenderPicnicMat());
        // P 点 HUD
        // r44：移除占位 P 点分段条 HUD（上游也仅在手持御币时画左上角小图标），P 点数据/同步/神龛消耗保留。
        // 首次进入世界时缺少 Patchouli 的聊天提示（对齐 26.1 PlayerLoggedInNotice）
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
                new com.github.tartaricacid.touhoulittlemaid.client.event.PlayerLoggedInNotice());
        // r45：手持御币时左上角显示 P 点（上游 ShowPowerOverlay 同条件同位置），
        // 以及准星指着女仆、手持可交互物品时的操作提示（上游 MaidTipsOverlay）。
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
                new com.github.tartaricacid.touhoulittlemaid.client.hud.GoheiPowerHud());
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
                new com.github.tartaricacid.touhoulittlemaid.client.hud.MaidTipsHud());

        // 皮肤包系统客户端接线：把下载/本地 ZIP 里的 PNG 绑定成 DynamicTexture，
        // 并按服务端配置下发 URL 列表自动下载（对齐 26.1 ClientPackDownloadManager）。
        SkinTextureBinder.get();
        // 旧皮肤热更新修复：皮肤表每次重载都让客户端贴图缓存失效，
        // 保证同 modelId 的旧皮肤包被替换后画面立即更新（命令/服务端下发都覆盖）。
        com.github.tartaricacid.touhoulittlemaid.skin.SkinPackManager
                .setSkinCacheInvalidator(SkinTextureBinder.get()::invalidate);
        if (TouhouLittleMaid.SKINS != null) {
            int downloaded = TouhouLittleMaid.SKINS.applyServerUrls(TouhouLittleMaid.SERVER_PACK_URLS);
            SkinTextureBinder.get().invalidate();
            if (TouhouLittleMaid.AUTO_FETCH_INFO) TouhouLittleMaid.SKINS.refreshInfo();
            TouhouLittleMaid.LOGGER.info(
                    "[TLM/client] 皮肤包系统就绪: 服务端下发下载 {} 个 / {}",
                    downloaded, TouhouLittleMaid.SKINS.oneLine());
        }

        TouhouLittleMaid.LOGGER.info(
                "[TLM/client] registered RenderMaid for EntityMaid ({})",
                rendererDescription());

        // v89 去冗余：v75~v87 及更早的一次性验收探针已归档到交付目录
        // 「历史代码归档/」，正式包不再编译它们。需要复跑历史用例时，把对应
        // 源文件拷回 client/ 并在此重新注册即可；它们本来就是 env-gated，
        // 正常游戏零开销，删掉只影响可复现性、不影响玩法。
        //
        // 保留两个通用取证/回归工具：
        //   AutoShot       —— 运行目录放 tlm-autoshot.txt 才生效的无头截图器
        //   MaidV88Probe   —— 当前唯一的真机回归探针（模型类型 / 4 界面 / 裁剪）
        AutoShot.install();
        MaidV88Probe.installIfRequested();
        // v92 数据损坏复现探针：仅 TLM_V92_PROBE=1 生效，正常游戏零开销
        MaidV92Probe.installIfRequested();
        // v93 模型格式探针：清单审计 + 几何可达性 + 三类模型实机截图
        MaidV93Probe.installIfRequested();
        // v94 短时验收探针：床/神龛/旧模型贴图修复取证 + 运行期净化自测
        // 仅 TLM_V94_PROBE=1 生效，自动 shutdown，正常游戏零开销
        MaidV94Probe.installIfRequested();
        // r49 祭坛外观与还原取证探针：仅 TLM_ALTAR_PROBE=1 生效，自动 shutdown
        AltarRenderProbe.installIfRequested();
        BookShotProbe.installIfRequested();
    }

    /**
     * S→C「打开女仆主 GUI」：调度回客户端主线程，用纯 Screen 栈打开，
     * <b>不调用</b> {@code player.openGui / GuiContainer}。
     */
    @Override
    public void onOpenMaidGui(int entityId) {
        Minecraft.getMinecraft().addScheduledTask(() -> MaidScreenFactory.openMain(entityId));
    }

    /**
     * {@code /tlm skin} 与模型切换器的快捷入口：先找玩家附近最近的已驯服女仆，
     * 找到就打开<b>同一个</b>主 GUI（与右键完全同链路）；找不到就明确提示，
     * 而不是打开一个 {@code maidId=-1} 的空界面。
     */
    @Override
    public void openChairGui(com.github.tartaricacid.touhoulittlemaid.entity.EntityChair chair) {
        Minecraft.getMinecraft().displayGuiScreen(new GuiChairModels(chair));
    }

    @Override
    public void openSkinGui() {
        Minecraft.getMinecraft().addScheduledTask(() -> {
            EntityMaid maid = findNearestTamedMaid();
            if (maid == null) {
                if (Minecraft.getMinecraft().player != null) {
                    Minecraft.getMinecraft().player.sendMessage(new TextComponentTranslation(
                            "message.touhou_little_maid.model_switcher.no_maid_client"));
                }
                return;
            }
            MaidScreenFactory.openMain(maid.getEntityId());
        });
    }

    /** 客户端才真正出声；把事件键 + 当前语音包解析成 sounds.json 里已注册的 id。 */
    @Override
    public void playMaidSound(net.minecraft.entity.Entity maid, String key) {
        if (maid instanceof EntityMaid) {
            MaidSoundPlayer.play((EntityMaid) maid, key);
        }
    }

    @Override
    public void onOpenFoxScroll(boolean tombstone,
                                java.util.List<com.github.tartaricacid.touhoulittlemaid.network.FoxScrollPackage.Entry> entries) {
        Minecraft mc = Minecraft.getMinecraft();
        mc.addScheduledTask(() -> {
            mc.displayGuiScreen(new GuiFoxScroll(tombstone, entries));
        });
    }

    @Override
    public void onWirelessIOSync(java.util.UUID playerId,
                                 com.github.tartaricacid.touhoulittlemaid.network.ClientWirelessIOState.Snapshot snapshot) {
        com.github.tartaricacid.touhoulittlemaid.network.ClientWirelessIOState.put(playerId, snapshot);
        Minecraft mc = Minecraft.getMinecraft();
        mc.addScheduledTask(() -> {
            if (mc.currentScreen instanceof GuiWirelessIO gui) {
                gui.refreshState();
            }
        });
    }

    private EntityMaid findNearestTamedMaid() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null || mc.player == null) return null;
        EntityMaid best = null;
        double bestDist = 64.0D;
        for (Entity entity : mc.world.loadedEntityList) {
            if (entity instanceof EntityMaid maid && maid.isTamed()) {
                double dist = maid.getDistanceSq(mc.player);
                if (dist <= bestDist) {
                    bestDist = dist;
                    best = maid;
                }
            }
        }
        return best;
    }

    @Override
    public String skinSummary() {
        return TouhouLittleMaid.SKINS == null ? "n/a" : TouhouLittleMaid.SKINS.oneLine();
    }
}
