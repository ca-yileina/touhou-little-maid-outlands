package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.util.ResourceLocation;
import software.bernie.geckolib3.renderers.geo.GeoEntityRenderer;
import software.bernie.geckolib3.geo.render.built.GeoModel;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * <b>女仆的 GeckoLib 3 实体渲染器</b>（SauriaLib 提供）。
 *
 * <p>替代上一版 {@link RenderMaid}（RenderLiving + 自造 ModelBase）。
 * 上游 26.1 用 {@code GeoEntityRenderer} 渲染骨骼模型；这里用 SauriaLib
 * 的 1.12.2 同名类，几何来自 {@link MaidGeoModel}。
 *
 * <p><b>缩放</b>：上游 {@code maid_model.json} 的
 * {@code render_entity_scale: 0.65} 是按高版本实体尺寸标定的。1.12.2
 * 若不缩放，女仆会比玩家高出一倍。这里在 {@code doRender} 外层构造
 * {@code T(x)·S(s)·T(-x)} 矩阵：只缩小模型本身，实体的世界坐标保持
 * 不变（否则女仆会被缩放矩阵拉向原点）。
 *
 * <p>SauriaLib 的实体流程继续处理姿态、动画与装备。只接管模型顶点提交，
 * 将缺失面、骨骼可见性、发光与混合状态隔离到本次绘制。
 */
public final class GeoRenderMaid extends GeoEntityRenderer<EntityMaid> {

    private final MaidGeoBatch geometry = new MaidGeoBatch();

    @Override
    public void render(GeoModel model, EntityMaid maid, float partialTicks,
                       float red, float green, float blue, float alpha) {
        // r19：带 maid 的入口会补上「头看目标」增量，并记录显示包围盒供预览适配。
        geometry.draw(model, maid, partialTicks, red, green, blue, alpha);
    }

    /** 渲染期抛异常的模型 id：不再反复尝试 GeckoLib，避免每帧刷异常。 */
    private static final Set<String> BROKEN_MODELS = ConcurrentHashMap.newKeySet();

    /** 每轮资源加载中，每个模型的每条路径只记录一次。热路径只查已有集合，不拼接键。 */
    private enum Route {
        SAURIA, NATIVE, LEGACY, NATIVE_FAILED, LEGACY_FAILED;

        final Set<String> logged = ConcurrentHashMap.newKeySet();
    }

    private static void logRoute(Route route, String modelId, MaidModelCatalog.Def def, String reason) {
        if (route.logged.add(modelId)) {
            TouhouLittleMaid.LOGGER.info(
                    "[TLM/dispatch] requested={} resolved={} kind={} geo={} route={} reason={}",
                    modelId, def.modelId(), def.kind(), def.geo(), route, reason);
        }
    }

    /**
     * build208：换肤包热加载 / 重新下载后必须清空「坏模型」黑名单。
     *
     * <p>此前该集合一旦写入永不清除：某个 geo 因资源尚未就绪等瞬时异常被记为
     * BROKEN 后，即使用户换了包、重下了皮肤，这个 modelId 依然永久回退到旧
     * 12 方块模型 —— 表现为「换了皮肤没反应 / 某个皮肤一直是旧的」。这与
     * {@code MaidModelCatalog.rebuildRuntime()} 清理的其它缓存属于同一类失效，
     * 但 build206 修缓存失效时遗漏了这里。由 rebuildRuntime 在换包后调用。
     */
    public static void clearBrokenCache() {
        if (!BROKEN_MODELS.isEmpty()) {
            BROKEN_MODELS.clear();
        }
        for (Route route : Route.values()) route.logged.clear();
    }

    /** 旧 12 方块模型，仅在坏 geo 时兜底渲染。 */
    private RenderMaid fallback;

    /** BEDROCK 默认使用原生渲染器，首次绘制时创建。 */
    private RenderMaidNative nativeRenderer;

    /**
     * 强制走原生引擎的 modelId 列表（逗号分隔）。给「在 SauriaLib 下皮肤仍不对」
     * 的个别模型用：{@code -Dtlm.nativeModels=ns:id1,ns:id2} 或环境变量
     * {@code TLM_NATIVE_MODELS}。只对 BEDROCK 生效，GECKO 一律忽略。
     */
    private static final Set<String> FORCED_NATIVE = RenderOptions.modelIds(
            System.getProperty("tlm.nativeModels", ""), System.getenv("TLM_NATIVE_MODELS"));

    /**
     * build253：全局原生 A/B 开关（{@code TLM_NATIVE_RENDER=1} /
     * {@code -Dtlm.nativeRender=1}）。
     *
     * <p>此前该开关在 {@link ClientProxy} 里把 {@link RenderMaidNative} 注册成
     * <b>唯一</b>实体渲染器，绕开本类的智能分派 —— 而 {@code RenderMaidNative}
     * 对 GECKO 模型直接 return，导致所有 GECKO 女仆（含内置 winefox）变「空气」。
     * 这正是用户「把 Geo 改成原生引擎后 GECKO 全部不显示 / 变回旧模型」的根因。
     *
     * <p>现在全局开关收敛到本类内部，语义被明确限定为<b>只对 BEDROCK 生效</b>：
     * 打开时强制所有 BEDROCK 走原生引擎（保留 A/B 取证能力），GECKO 恒走
     * SauriaLib，任何开关组合下都不可能进原生空气路径。与本类既有契约
     * 「GECKO 永不走原生引擎」一致。
     */
    static boolean forceNativeBedrock() {
        return renderFlag("tlm.nativeRender", "TLM_NATIVE_RENDER");
    }

    private static boolean renderFlag(String property, String environment) {
        return RenderOptions.enabled(System.getProperty(property), System.getenv(environment));
    }

    public GeoRenderMaid(RenderManager manager) {
        super(manager, new MaidGeoModel());
        // 真正生效的是这个渲染器：装备层必须挂在这里，挂在 RenderMaid 上没人调用。
        this.addLayer(new LayerMaidEquipment(this));
    }

    @Override
    protected void applyRotations(EntityMaid maid, float age, float bodyYaw, float partialTicks) {
        // 与装备层共享同一套床位变换：真正入睡才躺下，去床途中保持正常站姿。
        if (!MaidBedPose.apply(maid, scaleOf(maid))) {
            super.applyRotations(maid, age, bodyYaw, partialTicks);
        }
    }

    @Override
    public ResourceLocation getTextureLocation(EntityMaid maid) {
        MaidModelCatalog.Def d = MaidModelCatalog.get().findOrDefault(maid.getModelId());
        // 目录未就绪时 findOrDefault 现在会返回硬兜底 Def；这里再留一道保险，
        // 任何情况下都不把 null 交给渲染器（null 贴图 = 紫黑棋盘）。
        return d != null ? d.texture() : MaidModelCatalog.get().safeTexture();
    }

    @Override
    public void doRender(EntityMaid maid, double x, double y, double z,
                         float entityYaw, float partialTicks) {
        String modelId = maid.getModelId();
        // build167 一次性诊断：只对自定义名以 AI- 开头的女仆生效，正常游戏零开销。
        // 每 120 tick 打印一次，用于定位「没手」到底是 Geo 骨骼路径还是静默回退旧模型。
        if (maid.hasCustomName() && maid.getName().startsWith("AI-")
                && maid.ticksExisted % 120 == 0) {
            TouhouLittleMaid.LOGGER.info(
                    "[TLM/diag] maid render model={} geckoBroken={} geoReady={}",
                    modelId, BROKEN_MODELS.contains(modelId),
                    software.bernie.geckolib3.resource.GeckoLibCache.getInstance() != null);
        }
        // build226 修正：BEDROCK 模型（Elaina 等 207 个）必须用原生 Bedrock 引擎渲染，
        // 与上游 26.1.2 simplebedrockmodel 同构。SauriaLib/GeckoLib 是给真正的 GECKO
        // geo 模型用的；用它渲染 Bedrock 模型会导致 UV/骨骼映射不匹配 —— 白裙白下身、
        // 缺手缺腿。旧逻辑把 useNative 限定为「显式指定或渲染失败后」，而白裙/缺手
        // 不会抛异常，永远不会触发黑名单，于是所有 Bedrock 模型常驻错误引擎。
        // 现在 Bedrock 默认走原生引擎（已接 BedrockAnimation 动画 + 睡姿 + 贴图绑定），
        // GECKO 模型仍走 SauriaLib。仅当 -Dtlm.legacyBedrock=1 时回退旧行为以便 A/B。
        MaidModelCatalog.Def def = MaidModelCatalog.get().findOrDefault(modelId);
        boolean bedrock = def.isBedrock();
        boolean legacyBedrock = renderFlag("tlm.legacyBedrock", "TLM_LEGACY_BEDROCK");
        // build253：全局 A/B 开关（TLM_NATIVE_RENDER）现在只对 BEDROCK 生效。
        // 关键：useNative 的第一个因子必须是 bedrock —— GECKO 永远进不了原生引擎，
        // 从结构上杜绝「GECKO 被送进不支持它的原生路径→静默空气」。
        boolean useNative = bedrock
                && (forceNativeBedrock() || !legacyBedrock
                    || forced(modelId) || BROKEN_MODELS.contains(modelId));
        if (useNative) {
            // 自研绘制绕过了 RenderLivingBase.renderModel 的观察者可见性判断。
            // 在进入模型、装备和气泡的共同入口前过滤，保留描边与队友可见性。
            if (!renderOutlines && maid.isInvisible()) {
                var viewer = net.minecraft.client.Minecraft.getMinecraft().player;
                if (viewer == null || maid.isInvisibleToPlayer(viewer)) return;
            }
            logRoute(Route.NATIVE, modelId, def, BROKEN_MODELS.contains(modelId) ? "sauria-failed"
                    : legacyBedrock ? "forced" : "bedrock");
            renderNative(maid, x, y, z, entityYaw, partialTicks);
            return;
        }
        if (BROKEN_MODELS.contains(modelId)) {
            // GECKO 坏模型：原生引擎不支持，仍走旧 12 方块模型兜底。
            renderFallback(maid, x, y, z, entityYaw, partialTicks, "sauria-failed");
            return;
        }

        logRoute(Route.SAURIA, modelId, def, bedrock ? "legacy-bedrock" : "gecko");
        float s = scaleOf(maid);
        boolean scaled = Math.abs(s - 1.0F) >= 0.001F;
        if (scaled) {
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, z);
            GlStateManager.scale(s, s, s);
            GlStateManager.translate(-x, -y, -z);
        }
        try {
            super.doRender(maid, x, y, z, entityYaw, partialTicks);
            // r19：表情气泡必须在模型缩放矩阵之外画 —— 否则气泡大小会被
            // render_entity_scale 再乘一次（默认 winefox 0.65 → 小 35%），
            // 与原生路径 / 上游不一致。锚点高度按模型缩放换算到世界空间。
            if (scaled) {
                GlStateManager.popMatrix();
                scaled = false;
            }
            String emote = maid.getEmote();
            if (!emote.isEmpty()) MaidEmoteRenderer.render(maid, x, y + s * emoteAnchorY(maid), z, emote);
            return;
        } catch (Throwable t) {
            if (BROKEN_MODELS.add(modelId)) {
                TouhouLittleMaid.LOGGER.warn(
                        "[TLM/gecko] requested={} resolved={} kind={} failed=SAURIA fallback=LEGACY next={} error={}",
                        modelId, def.modelId(), def.kind(), bedrock ? "NATIVE" : "LEGACY", t.toString());
            }
        } finally {
            if (scaled) GlStateManager.popMatrix();
        }
        // 备用模型使用自己的尺寸，不能继承失败路径的缩放。
        renderFallback(maid, x, y, z, entityYaw, partialTicks, "sauria-failed");
    }

    /** 外层负责位置缩放和气泡，绘制失败时回退旧模型。 */
    private void renderNative(EntityMaid maid, double x, double y, double z,
                              float entityYaw, float partialTicks) {
        try {
            if (nativeRenderer == null) {
                nativeRenderer = new RenderMaidNative(this.renderManager);
            }
            // RenderLiving 会捕获 renderModel 内部的异常，需要在进入它之前确认几何。
            var model = nativeRenderer.resolve(maid);
            if (model == null) {
                // r43：几何解析失败/无可绘制面也要记入 NATIVE_FAILED，便于 [TLM/dispatch] 归因
                // （此前只有抛异常路径才记 failed=NATIVE，resolve()==null 表现为 route=NATIVE 后静默回退）。
                Route.NATIVE_FAILED.logged.add(maid.getModelId());
                renderFallback(maid, x, y, z, entityYaw, partialTicks, "native-unavailable");
                return;
            }
            float s = scaleOf(maid);
            boolean scaled = Math.abs(s - 1.0F) >= 0.001F;
            if (scaled) {
                GlStateManager.pushMatrix();
                GlStateManager.translate(x, y, z);
                GlStateManager.scale(s, s, s);
                GlStateManager.translate(-x, -y, -z);
            }
            try {
                nativeRenderer.doRender(maid, x, y, z, entityYaw, partialTicks);
                if (scaled) {
                    GlStateManager.popMatrix();
                    scaled = false;
                }
                String emote = maid.getEmote();
                if (!emote.isEmpty()) {
                    // r19：同 GECKO 路径，气泡不再被模型缩放矩阵放大/缩小。
                    MaidEmoteRenderer.render(maid, x, y + s * anchorY(maid, model.topPx()), z, emote);
                }
            } finally {
                if (scaled) GlStateManager.popMatrix();
            }
        } catch (Throwable t) {
            if (Route.NATIVE_FAILED.logged.add(maid.getModelId())) {
                TouhouLittleMaid.LOGGER.warn("[TLM/native] requested={} failed=NATIVE fallback=LEGACY error={}",
                        maid.getModelId(), t.toString());
            }
            renderFallback(maid, x, y, z, entityYaw, partialTicks, "native-failed");
        }
    }

    /** modelId 是否被显式指定走原生引擎（逗号分隔配置，已去重）。 */
    private static boolean forced(String modelId) {
        return FORCED_NATIVE.contains(modelId);
    }

    private void renderFallback(EntityMaid maid, double x, double y, double z,
                                float entityYaw, float partialTicks, String reason) {
        try {
            String modelId = maid.getModelId();
            logRoute(Route.LEGACY, modelId, MaidModelCatalog.get().findOrDefault(modelId), reason);
            if (fallback == null) fallback = new RenderMaid(this.renderManager);
            fallback.doRender(maid, x, y, z, entityYaw, partialTicks);
            String emote = maid.getEmote();
            if (!emote.isEmpty()) {
                MaidEmoteRenderer.render(maid, x, y + anchorY(maid, 32.0F), z, emote);
            }
        } catch (Throwable t) {
            if (Route.LEGACY_FAILED.logged.add(maid.getModelId())) {
                TouhouLittleMaid.LOGGER.warn("[TLM/dispatch] requested={} failed=LEGACY error={}",
                        maid.getModelId(), t.toString());
            }
        }
    }

    static float scaleOf(EntityMaid maid) {
        MaidModelCatalog.Def d = MaidModelCatalog.get().findOrDefault(maid.getModelId());
        if (d == null) return 1.0F;
        float s = d.scale();
        return !Float.isFinite(s) || s <= 0.01F || s > 4.0F ? 1.0F : s;
    }

    /**
     * 气泡锚点（模型空间，未乘 render_entity_scale）。
     *
     * <p>调用点在 {@code super.doRender} 之后、外层缩放矩阵 {@code popMatrix}
     * 之前，所以这里给的值会被 {@code scale(s)} 再乘一次。要得到世界高度
     * {@code topPx/16 * s}，传入值必须是 {@code topPx/16}。
     *
     * <p>坐姿时身体整体下沉，上游减 0.25 世界格；本空间需除以 scale，
     * 取 0.3 作近似（差距 < 2px，肉眼不可见）。
     */
    private float emoteAnchorY(EntityMaid maid) {
        float topPx = 0.0F;
        try {
            software.bernie.geckolib3.geo.render.built.GeoModel model =
                    getGeoModelProvider().getModel(getGeoModelProvider().getModelLocation(maid));
            topPx = MaidModelBounds.topPx(model);
        } catch (Throwable ignored) {
            // 模型读不到就退回默认模型高度，气泡宁可偏高一点也不能缺失
        }
        return anchorY(maid, topPx);
    }

    private static float anchorY(EntityMaid maid, float topPx) {
        float anchor = Math.max(topPx, 32.0F) / 16.0F + 0.25F;
        if (maid.isSitting()) anchor -= 0.3F;
        return anchor;
    }
}
