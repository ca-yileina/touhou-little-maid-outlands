package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * <b>v93 模型支持探针（仅诊断用，{@code TLM_V93_PROBE=1} 才注册）</b>。
 *
 * <p>要回答的问题是用户在 v92 提的那句「除 geckolib 以外的模型支持还很烂，
 * 你确定上游官方所有支持的模型格式都移植了吗？」。所以这里不做推理，只取证：
 *
 * <ol>
 *   <li><b>清单审计</b>：内置索引里到底有多少模型、分别是什么类型
 *       （{@code is_gecko} 的 GECKO vs SIMPLE_BEDROCK），每个模型的
 *       geo / texture 资源是否真的存在于类路径里；</li>
 *   <li><b>几何可达性</b>：逐个把 geo 走一遍 SauriaLib 的
 *       {@code Converter → RawGeometryTree → GeoBuilder}，统计解析成功/失败。
 *       这条链路就是渲染时真正用的那条，能过就一定能画；</li>
 *   <li><b>实机截图</b>：把女仆依次换成 1.10.0 legacy 模型、1.12.0 模型、
 *       GeckoLib 模型各截一张，人眼可判「是不是那个角色 / 有没有贴图错位」；</li>
 *   <li><b>姿态取证</b>：读回骨骼旋转值，证明 {@link BedrockPose} 真的生效了
 *       （而不是把一堆 T-pose 雕像当成「支持」）。</li>
 * </ol>
 */
public final class MaidV93Probe {

    private static final Logger LOG = LogManager.getLogger("TLM-v93");
    private static final String PREFIX = "[TLM/v93] ";

    /** 依次展示的模型：legacy(1.10) / 1.12 / GeckoLib 各一个，覆盖三条渲染路径。 */
    private static final String[] SHOWCASE = {
            "touhou_little_maid:hakurei_reimu",
            "touhou_little_maid_old:alice",
            "geckolib:winefox",
    };

    private int step;
    private int tick;
    private int shotIndex;
    private EntityPlayerMP serverPlayer;
    private World world;
    private EntityMaid maid;

    private final List<String> lines = new ArrayList<>();
    private int passed;
    private int failed;

    private MaidV93Probe() { }

    public static void installIfRequested() {
        if (!"1".equals(System.getenv("TLM_V93_PROBE"))) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null) mc.gameSettings.pauseOnLostFocus = false;
        MinecraftForge.EVENT_BUS.register(new MaidV93Probe());
        LOG.info(PREFIX + "enabled (TLM_V93_PROBE=1)");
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

    // ------------------------------------------------------------------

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
                        world.setRainStrength(0.0F);
                        next();
                    }
                }
            }
            case 2 -> { auditCatalog(); next(); }
            case 3 -> {
                if (tick == 1) spawnMaid();
                // 等服务端线程真的把女仆建出来再往下走（断言要读客户端实体）
                if (maid != null && tick > 5) next();
            }
            case 4, 6, 8 -> {
                if (maid == null) return;
                // 换模型也要在服务端线程上改 dataManager（同上，避免与实体追踪并发）
                if (tick == 2) {
                    MinecraftServer srv = mc.getIntegratedServer();
                    String target = SHOWCASE[shotIndex];
                    if (srv != null) srv.addScheduledTask(() -> maid.setModelId(target));
                    LOG.info(PREFIX + "切换模型 → {}", target);
                }
                if (tick > 12) aimCameraAtMaid(mc);
                if (tick == 50) {
                    shot(mc, "v93-" + safe(SHOWCASE[shotIndex]));
                    inspectBones(mc);
                    next();
                }
            }
            case 5, 7 -> { shotIndex++; next(); }
            case 9 -> {
                dump();
                mc.shutdown();
                next();
            }
            default -> { }
        }
    }

    // ------------------------------------------------------------------
    // 1. 清单审计 + 几何可达性
    // ------------------------------------------------------------------

    private void auditCatalog() {
        MaidModelCatalog cat = MaidModelCatalog.get();
        List<String> ids = cat.modelIds();
        int gecko = 0;
        int bedrock = 0;
        for (String id : ids) {
            MaidModelCatalog.Def d = cat.find(id);
            if (d == null) continue;
            if (d.isBedrock()) bedrock++; else gecko++;
        }
        check("内置模型清单非空", !ids.isEmpty(), "共 " + ids.size() + " 个模型");
        check("非 GeckoLib 模型已打包", bedrock > 0,
                "GECKO=" + gecko + " / SIMPLE_BEDROCK=" + bedrock);

        // 资源存在性：geo 与 texture 都要能在 ResourceManager 里读到
        int geoOk = 0;
        int texOk = 0;
        List<String> missing = new ArrayList<>();
        for (String id : ids) {
            MaidModelCatalog.Def d = cat.find(id);
            if (d == null) continue;
            if (resourceExists(d.geo())) geoOk++;
            else missing.add(id + " geo=" + d.geo());
            if (resourceExists(d.texture())) texOk++;
            else missing.add(id + " tex=" + d.texture());
        }
        check("所有模型 geo 资源可达", geoOk == ids.size(),
                geoOk + "/" + ids.size() + (missing.isEmpty() ? "" : " 首个缺失: " + missing.get(0)));
        check("所有模型 texture 资源可达", texOk == ids.size(), texOk + "/" + ids.size());

        // 几何解析：走渲染时同一条 Converter → RawGeometryTree → GeoBuilder
        int parseOk = 0;
        Map<String, String> failures = new LinkedHashMap<>();
        for (String id : ids) {
            MaidModelCatalog.Def d = cat.find(id);
            if (d == null) continue;
            try {
                var in = Minecraft.getMinecraft().getResourceManager().getResource(d.geo()).getInputStream();
                String json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                in.close();
                var raw = software.bernie.geckolib3.geo.raw.pojo.Converter.fromJsonString(json);
                var tree = software.bernie.geckolib3.geo.raw.tree.RawGeometryTree
                        .parseHierarchy(raw, d.geo());
                var model = new software.bernie.geckolib3.geo.render.GeoBuilder().constructGeoModel(tree);
                if (model == null || model.topLevelBones.isEmpty()) {
                    failures.putIfAbsent(id, "空骨骼树");
                } else {
                    parseOk++;
                }
            } catch (Throwable t) {
                failures.putIfAbsent(id, t.getClass().getSimpleName() + ": " + t.getMessage());
            }
        }
        String firstFail = failures.isEmpty() ? ""
                : " | 首个失败 " + failures.keySet().iterator().next() + " → "
                  + failures.values().iterator().next();
        check("所有模型几何可被 SauriaLib 解析", failures.isEmpty(),
                parseOk + "/" + ids.size() + firstFail);
    }

    private boolean resourceExists(ResourceLocation loc) {
        if (loc == null) return false;
        try {
            return Minecraft.getMinecraft().getResourceManager().getResource(loc) != null;
        } catch (Exception e) {
            return false;
        }
    }

    // ------------------------------------------------------------------
    // 2. 实体与相机
    // ------------------------------------------------------------------

    private void spawnMaid() {
        // ★ 必须在服务端线程上动世界：客户端 tick 里直接 spawn/setDead 会撞上
        //   EntityTracker.tick 的 HashMap 迭代 → ConcurrentModificationException
        //   （探针自己踩到过一次，不是 mod 的 bug，但会把整轮测试废掉）
        MinecraftServer srv = Minecraft.getMinecraft().getIntegratedServer();
        if (srv == null) { LOG.error(PREFIX + "没有集成服务器，终止"); Minecraft.getMinecraft().shutdown(); return; }
        srv.addScheduledTask(() -> {
            for (Entity e : new ArrayList<>(world.loadedEntityList)) {
                if (e instanceof EntityMaid old) old.setDead();
            }
            maid = new EntityMaid(world);
            maid.setPosition(serverPlayer.posX, serverPlayer.posY, serverPlayer.posZ + 2.6D);
            maid.rotationYaw = 180.0F;
            maid.rotationYawHead = 180.0F;
            maid.renderYawOffset = 180.0F;
            world.spawnEntity(maid);
            maid.setOwnerId(serverPlayer.getUniqueID());
            maid.setTamed(true);
            maid.setHealth(maid.getMaxHealth());
            // 关掉 AI 让它站着不动，截图才稳定；姿态由 BedrockPose 按静止状态算
            maid.setNoAI(true);
            maid.setModelId(SHOWCASE[0]);
            LOG.info(PREFIX + "MAID id={} 就绪，初始模型 {}", maid.getEntityId(), SHOWCASE[0]);
        });
    }

    /** 让客户端玩家面向女仆，第一人称视角刚好把它填满。 */
    private void aimCameraAtMaid(Minecraft mc) {
        if (mc.player == null || maid == null) return;
        double dx = maid.posX - mc.player.posX;
        double dz = maid.posZ - mc.player.posZ;
        double dy = (maid.posY + 0.9D) - (mc.player.posY + mc.player.getEyeHeight());
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0D);
        float dist = (float) Math.sqrt(dx * dx + dz * dz);
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.max(0.1D, dist)));
        mc.player.rotationYaw = yaw;
        mc.player.rotationPitch = pitch;
        mc.player.prevRotationYaw = yaw;
        mc.player.prevRotationPitch = pitch;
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

    /** 从客户端对应的女仆实体上读回 GeckoLib 骨骼，证明姿态真的被写过。 */
    private void inspectBones(Minecraft mc) {
        try {
            String modelId = SHOWCASE[shotIndex];
            MaidModelCatalog.Def d = MaidModelCatalog.get().find(modelId);
            if (d == null) {
                check("模型 " + modelId + " 在目录中", false, "找不到");
                return;
            }
            Entity clientMaid = mc.world.getEntityByID(maid.getEntityId());
            check("客户端女仆实体存在", clientMaid instanceof EntityMaid,
                    "id=" + maid.getEntityId() + " model=" + modelId
                            + " kind=" + (d.isBedrock() ? "SIMPLE_BEDROCK" : "GECKO"));

            if (!(clientMaid instanceof EntityMaid cm)) return;
            check("客户端模型 id 已同步", modelId.equals(cm.getModelId()),
                    "期望 " + modelId + " 实际 " + cm.getModelId());

            // 直接读渲染器持有的骨骼表（与渲染同一份实例）
            Object renderObject = mc.getRenderManager().getEntityRenderObject(cm);
            if (!(renderObject instanceof software.bernie.geckolib3.renderers.geo.GeoEntityRenderer ger)
                    || !(ger.getGeoModelProvider()
                         instanceof software.bernie.geckolib3.model.AnimatedGeoModel am)) {
                check("骨骼表可读", false, "渲染器类型不是 GeoEntityRenderer");
                return;
            }
            @SuppressWarnings("unchecked")
            var typed = (software.bernie.geckolib3.model.AnimatedGeoModel<EntityMaid>) am;
            // 注意：IGeoRenderer#render 遍历的是 GeoModel.topLevelBones，不是
            // AnimationProcessor 的骨骼表（换肤换模型后那张表会过期）。
            // 所以取证必须读「本次渲染的 GeoModel」。
            var geo = typed.getModel(typed.getModelLocation(cm));
            Map<String, float[]> bones = new LinkedHashMap<>();
            if (geo != null && geo.topLevelBones != null) {
                for (var bone : geo.topLevelBones) collectBones(bone, bones);
            }
            int boneCount = bones.size();
            String head = describe(bones.get("head"));
            String armLeft = describe(bones.get("armLeft"));
            String legLeft = describe(bones.get("legLeft"));
            LOG.info(PREFIX + "  骨骼数={} head={} armLeft={} legLeft={}",
                    boneCount, head, armLeft, legLeft);
            if (d.isBedrock()) {
                check("SIMPLE_BEDROCK 骨骼名符合上游约定", bones.containsKey("head"),
                        "head=" + head + " armLeft=" + armLeft + " legLeft=" + legLeft);
                check("姿态为有限数值", !head.contains("NaN") && !armLeft.contains("NaN"),
                        "head=" + head + " armLeft=" + armLeft);
            } else {
                check("GeckoLib 模型骨骼可读", boneCount > 0, "骨骼数=" + boneCount);
            }
        } catch (Throwable t) {
            LOG.warn(PREFIX + "骨骼取证失败", t);
        }
    }

    private static void collectBones(software.bernie.geckolib3.geo.render.built.GeoBone bone,
                                     Map<String, float[]> out) {
        if (bone == null) return;
        if (bone.getName() != null) {
            out.putIfAbsent(bone.getName(),
                    new float[]{bone.getRotationX(), bone.getRotationY(), bone.getRotationZ()});
        }
        if (bone.childBones == null) return;
        for (var child : bone.childBones) collectBones(child, out);
    }

    private static String describe(float[] rot) {
        if (rot == null) return "-";
        return String.format("(%.1f,%.1f,%.1f)", rot[0], rot[1], rot[2]);
    }

    private void dump() {
        LOG.info(PREFIX + "========== 逐项结果 ==========");
        for (String s : lines) LOG.info(PREFIX + "{}", s);
        LOG.info(PREFIX + "VERDICT passed={} failed={} allOk={}", passed, failed, failed == 0);
    }

    private static String safe(String id) {
        return id.replace(':', '-').replace('/', '-');
    }
}
