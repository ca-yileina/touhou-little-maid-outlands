package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiTab;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPack;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackRegistry;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengl.GL11;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * <b>v88 验收探针（仅诊断用，TLM_V88_PROBE=1 才注册）</b>。
 *
 * <p>针对本轮 4 个实机问题逐一取证：
 * <ol>
 *   <li><b>非 GeckoLib 模型支持</b>：审计 {@code tlm_custom_pack/} 里每个
 *       {@link SkinPack.SkinEntry} 的 {@code ModelKind}，统计 GECKO / BEDROCK /
 *       仅贴图三类；对 BEDROCK 几何跑 {@link GeoCompat#adapt(byte[], boolean)}，
 *       确认 cube 级 {@code pivot/rotation/inflate} 已被剥掉（就是彩虹弧的根因）。</li>
 *   <li><b>运行时模型索引</b>：调 {@link MaidModelCatalog#find} 触发 rebuildRuntime，
 *       确认 BEDROCK / 仅贴图模型都进了索引而没被整条丢弃。</li>
 *   <li><b>4 个界面截图</b>：主界面 / 换肤 / 配置 / 声音，逐个打开截图，
 *       供人工与像素级比对（页签空白、文字压线、右上角溢出、彩虹弧）。</li>
 *   <li><b>裁剪闭环</b>：每张界面截图后检查 {@code GL_SCISSOR_TEST} 已关闭，
 *       确认 {@link GuiClip} 的 begin/end 成对、不会污染后续绘制。</li>
 * </ol>
 */
public final class MaidV88Probe {

    private static final Logger LOG = LogManager.getLogger("TLM-v88");
    private static final String PREFIX = "[TLM/v88] ";

    private int step;
    private int tick;
    private EntityPlayerMP serverPlayer;
    private World world;
    private EntityMaid maid;
    private String bedrockModelId;

    private final List<String> lines = new ArrayList<>();
    private int passed;
    private int failed;

    private MaidV88Probe() { }

    public static void installIfRequested() {
        if (!"1".equals(System.getenv("TLM_V88_PROBE"))) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null) mc.gameSettings.pauseOnLostFocus = false;
        MinecraftForge.EVENT_BUS.register(new MaidV88Probe());
        LOG.info(PREFIX + "enabled (TLM_V88_PROBE=1)");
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

    private void run(Minecraft mc) {
        switch (step) {
            case 0 -> {
                if (mc.currentScreen instanceof GuiMainMenu) {
                    next();
                    mc.addScheduledTask(() -> mc.launchIntegratedServer("New World", "New World", null));
                }
            }
            case 1 -> {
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
                        next();
                    }
                }
            }
            case 2 -> { spawnMaid(); next(); }
            // ---- 模型支持审计 + v91 声音资源链路取证（不依赖 GUI）----
            case 3 -> { auditModelKinds(); verifySounds(mc); next(); }
            // ---- 主界面：先默认模型，再切到 Bedrock 模型验证裁剪不崩 ----
            case 4 -> {
                if (tick == 20) {
                    com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiOpener.open(
                            serverPlayer,
                            com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiHandler.GUI_MAID_MAIN,
                            maid);
                }
                if (tick == 55) {
                    shot(mc, "v88-00-main-default");
                    check("主界面(默认模型)可打开", mc.currentScreen != null,
                            "screen=" + className(mc.currentScreen));
                    checkScissorClosed("主界面默认模型");
                    // 切到 Bedrock 模型：直接改客户端实体，下一帧主界面预览会重绘
                    if (bedrockModelId != null) {
                        EntityMaid clientMaid = clientMaid(mc);
                        if (clientMaid != null) {
                            clientMaid.setModelId(bedrockModelId);
                            LOG.info(PREFIX + "已切到 Bedrock 模型 {}", bedrockModelId);
                        }
                    }
                }
                if (tick == 85) {
                    shot(mc, "v88-01-main-bedrock");
                    check("主界面(Bedrock 模型)不崩", mc.currentScreen != null,
                            "model=" + bedrockModelId + " screen=" + className(mc.currentScreen));
                    checkScissorClosed("主界面 Bedrock 模型");
                    // 保留当前主界面容器屏与会话；此处不要再 openMain()：
                    // 它会发 requestMainGui，服务端回包的 GuiMaidMain 会盖掉下一步的子页。
                    next();
                }
            }
            // ---- 4 个页签界面截图 ----
            // 换肤页与其余页一致，走真实用户路径 showTab(SKIN)：从主界面容器屏
            // detachContainer 后切到纯客户端 Screen。直接构造 GuiMaidSkin 虽然能画，
            // 但 openMain() 发出的 requestMainGui 回包会把它覆盖成 GuiMaidMain，
            // 既截不到换肤页，也验证不到玩家真实点击路径。
            case 5 -> showAndShot(mc, MaidGuiTab.SKIN, "v88-10-skin", "换肤页", GuiMaidSkin.class);
            case 6 -> showAndShot(mc, MaidGuiTab.MAID_CONFIG, "v88-11-config", "配置页", GuiMaidConfig.class);
            case 7 -> showAndShot(mc, MaidGuiTab.SOUND_PACK, "v88-12-sound", "声音页", GuiMaidSoundPack.class);
            case 8 -> showAndShot(mc, MaidGuiTab.TASK_CONFIG, "v88-13-task", "任务页", GuiMaidTaskConfig.class);
            case 9 -> {
                dump();
                mc.shutdown();
                next();
            }
            default -> { }
        }
    }

    private void showAndShot(Minecraft mc, int tab, String shotName, String label, Class<?> expected) {
        if (tick == 1) {
            com.github.tartaricacid.touhoulittlemaid.client.MaidScreenFactory.showTab(tab);
        }
        if (tick == 30) {
            shot(mc, shotName);
            boolean ok = expected.isInstance(mc.currentScreen);
            check(label + "可打开", ok,
                    "screen=" + className(mc.currentScreen) + " expect=" + expected.getSimpleName());
            checkScissorClosed(label);
            next();
        }
    }

    private void checkScissorClosed(String where) {
        boolean leak = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        check(where + " 裁剪已闭环", !leak,
                leak ? "GL_SCISSOR_TEST 仍开启（GuiClip.end 漏了）" : "scissor=off");
    }

    /**
     * 统计模型包类型，并对 BEDROCK 几何验证 cube 级 rotation/pivot/inflate 已剥离。
     */
    private void auditModelKinds() {
        SkinPackRegistry reg = TouhouLittleMaid.SKINS == null
                ? null : TouhouLittleMaid.SKINS.registry();
        if (reg == null) {
            check("模型注册表可用", false, "SKINS/registry=null");
            return;
        }
        int gecko = 0, bedrock = 0, textureOnly = 0, geoBedrock = 0;
        int cubeClean = 0, cubeDirty = 0;
        for (SkinPack pack : reg.packs().values()) {
            for (SkinPack.SkinEntry e : pack.models()) {
                if (e.isGecko()) gecko++; else bedrock++;
                if (!e.hasGeometry()) { textureOnly++; continue; }
                if (e.isGecko()) continue;
                geoBedrock++;
                byte[] adapted = GeoCompat.adapt(e.geometryJson(), true);
                int[] rc = countCubeTransforms(adapted);
                cubeClean += rc[0];
                cubeDirty += rc[1];
            }
        }
        LOG.info(PREFIX + "MODEL KINDS gecko={} bedrock={} textureOnly={} geoBedrock={}",
                gecko, bedrock, textureOnly, geoBedrock);
        check("存在非 GeckoLib(BEDROCK) 模型", bedrock > 0,
                "bedrock=" + bedrock + " (textureOnly=" + textureOnly + ")");
        check("Bedrock 几何 cube 级变换已剥离", cubeDirty == 0 && geoBedrock > 0,
                "含几何的Bedrock=" + geoBedrock + " 干净cube=" + cubeClean + " 残留变换cube=" + cubeDirty);

        // 运行时索引：触发 rebuildRuntime，确认仅贴图模型不再被丢弃
        int runtimeHits = 0;
        for (SkinPack pack : reg.packs().values()) {
            for (SkinPack.SkinEntry e : pack.models()) {
                if (MaidModelCatalog.get().find(e.modelId()) != null) runtimeHits++;
            }
        }
        int totalModels = gecko + bedrock;
        check("运行时模型索引覆盖全部模型", runtimeHits >= totalModels,
                "索引命中=" + runtimeHits + " / 模型总数=" + totalModels);

        // 找一个带几何的 Bedrock 模型，供主界面切换验证
        for (SkinPack pack : reg.packs().values()) {
            for (SkinPack.SkinEntry e : pack.models()) {
                if (!e.isGecko() && e.hasGeometry() && bedrockModelId == null) {
                    bedrockModelId = e.modelId();
                }
            }
        }
        LOG.info(PREFIX + "BEDROCK 切换目标 = {}", bedrockModelId);
    }

    /**
     * <b>v91：「女仆没有声音」根因取证</b>。
     *
     * <p>1.12.2 {@code SoundHandler.validateSoundResource()} 会按
     * {@code Sound#getSoundAsOggLocation()} 拼出的
     * {@code <domain>:sounds/<path>.ogg} 去资源管理器里找 ogg，找不到就丢弃
     * 该 sound —— 事件下 0 条声音即完全静音。v91 之前 {@code sounds.json}
     * 的 452 个 {@code name} 全部不带命名空间，被解析成 {@code minecraft:} 域，
     * 因此全被丢弃。这里在<b>真实客户端资源管理器</b>上逐个复算一遍，
     * 确认修复后每个 ogg 都可达。
     */
    private void verifySounds(Minecraft mc) {
        try {
            net.minecraft.util.ResourceLocation jsonLoc = new net.minecraft.util.ResourceLocation(
                    TouhouLittleMaid.MOD_ID, "sounds.json");
            String text;
            try (net.minecraft.client.resources.IResource res =
                         mc.getResourceManager().getResource(jsonLoc);
                 java.io.InputStream in = res.getInputStream()) {
                text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            JsonObject root = JsonParser.parseString(text).getAsJsonObject();
            int total = 0, reachable = 0, missing = 0;
            List<String> samples = new ArrayList<>();
            for (var entry : root.entrySet()) {
                if (!entry.getValue().isJsonObject()) continue;
                JsonArray sounds = entry.getValue().getAsJsonObject().getAsJsonArray("sounds");
                if (sounds == null) continue;
                for (JsonElement s : sounds) {
                    String name = null;
                    if (s.isJsonPrimitive()) name = s.getAsString();
                    else if (s.isJsonObject() && s.getAsJsonObject().has("name")) {
                        name = s.getAsJsonObject().get("name").getAsString();
                    }
                    if (name == null || name.isBlank()) continue;
                    total++;
                    // 与 1.12.2 Sound#getSoundAsOggLocation 完全同构
                    String domain = name.contains(":")
                            ? name.substring(0, name.indexOf(':')) : "minecraft";
                    String path = name.contains(":")
                            ? name.substring(name.indexOf(':') + 1) : name;
                    net.minecraft.util.ResourceLocation ogg = new net.minecraft.util.ResourceLocation(
                            domain, "sounds/" + path + ".ogg");
                    try (net.minecraft.client.resources.IResource ignored =
                                 mc.getResourceManager().getResource(ogg)) {
                        reachable++;
                    } catch (Exception ex) {
                        missing++;
                        if (samples.size() < 3) samples.add(ogg.toString());
                    }
                }
            }
            check("女仆声音资源链路可达(v91)", total > 0 && missing == 0,
                    "sounds.json 事件=" + root.size() + " 声音=" + total
                            + " 可达=" + reachable + " 缺失=" + missing
                            + (samples.isEmpty() ? "" : " 例=" + samples));
        } catch (Throwable t) {
            check("女仆声音资源链路可达(v91)", false, "验证异常 " + t);
        }
    }

    /** 返回 [不含变换的 cube 数, 仍含 pivot/rotation/inflate 的 cube 数]。 */
    private static int[] countCubeTransforms(byte[] geoJson) {
        int[] result = {0, 0};
        try {
            JsonElement parsed = JsonParser.parseString(new String(geoJson, StandardCharsets.UTF_8));
            if (!parsed.isJsonObject()) return result;
            JsonObject root = parsed.getAsJsonObject();
            if (root.has("minecraft:geometry") && root.get("minecraft:geometry").isJsonArray()) {
                for (JsonElement g : root.getAsJsonArray("minecraft:geometry")) {
                    if (g.isJsonObject()) countBones(g.getAsJsonObject().get("bones"), result);
                }
            }
            countBones(root.get("bones"), result);
        } catch (Exception ex) {
            LOG.warn(PREFIX + "几何解析异常 {}", ex.toString());
        }
        return result;
    }

    private static void countBones(JsonElement bones, int[] result) {
        if (bones == null || !bones.isJsonArray()) return;
        for (JsonElement b : bones.getAsJsonArray()) {
            if (!b.isJsonObject()) continue;
            JsonObject bone = b.getAsJsonObject();
            JsonElement cubes = bone.get("cubes");
            if (cubes != null && cubes.isJsonArray()) {
                for (JsonElement c : cubes.getAsJsonArray()) {
                    if (!c.isJsonObject()) continue;
                    JsonObject cube = c.getAsJsonObject();
                    boolean dirty = cube.has("pivot") || cube.has("rotation") || cube.has("inflate");
                    if (dirty) result[1]++; else result[0]++;
                }
            }
            countBones(bone.get("children"), result);
        }
    }

    private static String className(Object o) {
        return o == null ? "null" : o.getClass().getSimpleName();
    }

    private EntityMaid clientMaid(Minecraft mc) {
        if (mc.world == null || maid == null) return null;
        net.minecraft.entity.Entity e = mc.world.getEntityByID(maid.getEntityId());
        return e instanceof EntityMaid m ? m : null;
    }

    private void spawnMaid() {
        for (net.minecraft.entity.Entity e : new ArrayList<>(world.loadedEntityList)) {
            if (e instanceof EntityMaid old) old.setDead();
        }
        maid = new EntityMaid(world);
        maid.setPosition(serverPlayer.posX, serverPlayer.posY, serverPlayer.posZ + 2.0D);
        maid.rotationYaw = 180.0F;
        world.spawnEntity(maid);
        maid.setOwnerId(serverPlayer.getUniqueID());
        maid.setTamed(true);
        maid.setHealth(maid.getMaxHealth());
        maid.setNoAI(true);
        LOG.info(PREFIX + "MAID id={} 就绪", maid.getEntityId());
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

    private void dump() {
        LOG.info(PREFIX + "========== 逐项结果 ==========");
        for (String s : lines) LOG.info(PREFIX + "{}", s);
        LOG.info(PREFIX + "VERDICT passed={} failed={} allOk={}", passed, failed, failed == 0);
    }
}
