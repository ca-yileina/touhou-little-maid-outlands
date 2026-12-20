package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockNativeModel;
import com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockNativeRenderer;
import com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockNativeStore;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.renderer.entity.RenderLiving;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.util.ResourceLocation;

/**
 * <b>原生 Bedrock 女仆渲染器</b> —— 绕开 SauriaLib，用与上游 26.1.2
 * {@code simplebedrockmodel} 同构的引擎渲染 legacy/bedrock 模型。
 *
 * <p>继承 {@link RenderLiving} 只为了复用它对实体朝向、坐姿、影子、缩放的标准处理；
 * 几何绘制在 {@link #renderModel} 里完全交给 {@link BedrockNativeRenderer}。
 * 贴图仍由 {@link #getEntityTexture} 走目录/皮肤包绑定（框架自动 bindTexture）。
 *
 * <p>BEDROCK 默认走原生渲染。用 {@code -Dtlm.legacyBedrock=1} 对照 SauriaLib 路径。
 */
public final class RenderMaidNative extends RenderLiving<EntityMaid> {

    /** 空模型占位：RenderLiving 需要 ModelBase，但几何我们自己画。 */
    private static final ModelBase EMPTY = new ModelBase() {};

    /** 已警告过"原生引擎不支持"的 GECKO 模型，避免每帧刷日志。 */
    private static final java.util.Set<String> BROKEN_GECKO =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    public RenderMaidNative(RenderManager manager) {
        super(manager, EMPTY, 0.5F);
    }

    /** 是否显式强制 BEDROCK 走原生引擎，与分派入口共用解析规则。 */
    public static boolean enabled() {
        return GeoRenderMaid.forceNativeBedrock();
    }

    BedrockNativeModel resolve(EntityMaid maid) {
        MaidModelCatalog.Def d = MaidModelCatalog.get().findOrDefault(maid.getModelId());
        return d.isBedrock() ? BedrockNativeStore.get(d.geo()) : null;
    }

    @Override
    protected ResourceLocation getEntityTexture(EntityMaid maid) {
        MaidModelCatalog.Def d = MaidModelCatalog.get().findOrDefault(maid.getModelId());
        if (d != null && d.texture() != null) return d.texture();
        ResourceLocation dyn = SkinTextureBinder.get().bind(maid.getModelId());
        if (dyn != null) return dyn;
        return new ResourceLocation("geckolib", "textures/entity/winefox.png");
    }

    /**
     * build224：原生引擎路径同样要共享主路径的入睡床位变换。本渲染器继承 RenderLiving
     * 复用标准朝向处理，若不覆写这里，入睡女仆在原生引擎下会保持直立姿势（装备层
     * 却已躺倒）。缩放由外层 GeoRenderMaid.renderNative 通过 GL 矩阵处理，这里传 1.0F。
     */
    @Override
    protected void applyRotations(EntityMaid maid, float age, float bodyYaw, float partialTicks) {
        if (!MaidBedPose.apply(maid, GeoRenderMaid.scaleOf(maid))) {
            super.applyRotations(maid, age, bodyYaw, partialTicks);
        }
    }

    // 直接传递渲染帧的插值因子。长时间运行后 ageInTicks 的浮点精度会丢失小数。
    private float framePartial;

    @Override
    public void doRender(EntityMaid maid, double x, double y, double z, float yaw, float partialTicks) {
        float saved = framePartial;
        framePartial = partialTicks;
        try {
            super.doRender(maid, x, y, z, yaw, partialTicks);
        } finally {
            framePartial = saved;
        }
    }

    @Override
    protected void renderModel(EntityMaid maid, float limbSwing, float limbSwingAmount,
                               float ageInTicks, float netHeadYaw, float headPitch, float scaleFactor) {
        MaidModelCatalog.Def d = MaidModelCatalog.get().findOrDefault(maid.getModelId());
        if (d == null || d.geo() == null) return;
        // P1-1 防护：原生引擎是 BEDROCK 专用的 A/B 验证模式。GECKO 模型走 GeckoLib
        // 语义（动画控制器 + 扩展字段），与原生 Bedrock 编译链不同构——用原生引擎渲染
        // 会产生错误几何/动画缺失。这里明确跳过并记一次警告，不静默渲染错。
        if (d.kind() == com.github.tartaricacid.touhoulittlemaid.skin.SkinPack.ModelKind.GECKO) {
            // build253：正常路径下本类不会被注册为 GECKO 的渲染器（ClientProxy 唯一入口
            // 是 GeoRenderMaid，且 useNative 首因子是 bedrock）。若因旧配置残留仍走到
            // 这里，renderModel 拿不到世界坐标无法委托 SauriaLib；真正的兜底在覆写的
            // doRender() 中完成。这里仅记录一次，避免静默。
            if (BROKEN_GECKO.add(maid.getModelId())) {
                com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.LOGGER.warn(
                        "[TLM/native] 模型 {} 是 GECKO 类型，原生引擎不支持。"
                                + "请检查渲染器注册。TLM_NATIVE_RENDER 仅作用于 BEDROCK，GECKO 应经 GeoRenderMaid 走 SauriaLib。",
                        maid.getModelId());
            }
            return;
        }
        BedrockNativeModel model = BedrockNativeStore.get(d.geo());
        if (model == null) return;
        // P3-1：countQuads 只在 debug 分支内计算，避免每帧无谓递归
        if (maid.ticksExisted % 100 == 0 && "1".equals(System.getenv("TLM_NATIVE_RENDER"))) {
            int quadCount = countQuads(model.root);
            com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.LOGGER.info(
                    "[TLM/nativeDbg] model={} kind={} tex={} quads={} texW={} texH={}",
                    maid.getModelId(), d.kind(), getEntityTexture(maid), quadCount, model.texWidth, model.texHeight);
        }
        // 显式绑定贴图：空 ModelBase 可能让 RenderLiving 的自动绑定失效，
        // 缺贴图时 quad 采样默认白贴图 → GUI 立绘全白、世界全黑。
        net.minecraft.client.Minecraft.getMinecraft().getTextureManager()
                .bindTexture(getEntityTexture(maid));
        // build210：接上动画。脚本引擎（BedrockAnimation）与 SauriaLib 路径共用
        // 同一份实现，只是骨骼换成原生 Node —— 之前这里传 null，模型是静态雕像。
        java.util.List<String> scripts = MaidModelCatalog.get().scriptsFor(d);
        var frame = new BedrockAnimation.RenderFrame(limbSwing, limbSwingAmount, netHeadYaw, headPitch);
        // try/finally 保证绘制抛异常时也对称复原 GL 状态，不污染同帧后续实体。
        BedrockNativeRenderer.beginCutout();
        try {
            BedrockNativeRenderer.render(model,
                    m -> BedrockAnimation.apply(m, maid, framePartial, scripts, frame));
        } finally {
            BedrockNativeRenderer.endCutout();
        }
        // build241：原生路径补装备层（手持物 + 背包）。必须在 endCutout 之后调用：
        // 此时 GL 状态已复原到 RenderLiving 基线，装备层内部各自 pushAttrib/popAttrib
        // 管理物品与背包 cutout。动画已在上面 render() 内 apply 到 model，故挂点矩阵
        // 带上了本帧的骨骼姿态，手持物随手臂动画移动。
        NativeEquipmentLayer.render(maid, model);
    }

    private static int countQuads(BedrockNativeModel.Node n) {
        int c = n.quads.size();
        for (BedrockNativeModel.Node child : n.children) c += countQuads(child);
        return c;
    }

    // build210：不覆盖 canRenderName —— 原来恒 true 会让「只走原生引擎」的女仆
    // 多出一块“女仆”名牌，而默认 SauriaLib 路径（GeoEntityRenderer）根本不画名牌，
    // 同一个实体换引擎就多一行字，属于可见的不一致。交回 RenderLiving 默认语义
    // （只有自定义名才显示）。

}
