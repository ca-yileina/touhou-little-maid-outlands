package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.client.renderer.entity.RenderLiving;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.util.ResourceLocation;

import java.util.Locale;

/**
 * <b>女仆实体渲染器（1.12.2 {@code RenderLiving} 实现）</b>。
 *
 * <p>26.1 用 GeckoLib 3 的 {@code GeoEntityRenderer} + 模型包
 * （{@code modelId → 不同 .geo.json/.png}）。1.12.2 侧这里用 {@link ModelMaid}
 * 承载几何，并按 {@code EntityMaid.getModelId()} 取贴图。
 *
 * <p><b>皮肤包在线下载接入后</b>：优先查 {@link SkinTextureBinder}（把
 * {@code tlm_custom_pack/} 里下载来的皮肤 PNG 注册成 {@code DynamicTexture}），
 * 命中即用；未命中才回落到 jar 内 4 套程序生成的贴图。
 * 这就把 v13 里「4 套硬编码 + 字符串包含匹配」升级成 26.1 的真正语义：
 * <b>皮肤不写死在 jar，下载一个 ZIP 就多一批可切换外观</b>。
 *
 * <p>名字牌开启：驯服后能看到女仆自定义名，这也是玩家可感知的一环。
 */
public final class RenderMaid extends RenderLiving<EntityMaid> {

    private static final String TEX = "textures/entity/maid_";

    private static final ResourceLocation DEFAULT_TEXTURE =
            new ResourceLocation(TouhouLittleMaid.MOD_ID, TEX + "default.png");
    private static final ResourceLocation REIMU_TEXTURE =
            new ResourceLocation(TouhouLittleMaid.MOD_ID, TEX + "reimu.png");
    private static final ResourceLocation MARISA_TEXTURE =
            new ResourceLocation(TouhouLittleMaid.MOD_ID, TEX + "marisa.png");
    private static final ResourceLocation SAKUYA_TEXTURE =
            new ResourceLocation(TouhouLittleMaid.MOD_ID, TEX + "sakuya.png");

    public RenderMaid(RenderManager manager) {
        super(manager, new ModelMaid(), 0.5F);
    }

    /** 模型包 id → 贴图（对齐 26.1 ProfileData.modelId 的换装语义）。 */
    @Override
    protected ResourceLocation getEntityTexture(EntityMaid maid) {
        // 1) 运行时下载 / 本地安装的皮肤包（26.1 CustomPackLoader 语义）
        ResourceLocation dynamic = SkinTextureBinder.get().bind(maid.getModelId());
        if (dynamic != null) return dynamic;
        // 2) 回落：jar 内置的 4 套程序化贴图（离线也有外观）
        String id = maid.getModelId().toLowerCase(Locale.ROOT);
        if (id.contains("reimu")) return REIMU_TEXTURE;
        if (id.contains("marisa")) return MARISA_TEXTURE;
        if (id.contains("sakuya")) return SAKUYA_TEXTURE;
        return DEFAULT_TEXTURE;
    }

    /**
     * build224：兜底渲染器（坏 GECKO 模型走这条）必须和主路径 GeoRenderMaid 共享
     * 同一套入睡床位变换。此前这里遗漏，导致同一只入睡女仆用好模型躺下、用坏模型
     * 却站姿躺在床上，且装备层已躺倒、身体直立。
     */
    @Override
    protected void applyRotations(EntityMaid maid, float age, float bodyYaw, float partialTicks) {
        if (!MaidBedPose.apply(maid, 1.0F)) {
            super.applyRotations(maid, age, bodyYaw, partialTicks);
        }
    }

    @Override
    protected boolean canRenderName(EntityMaid maid) {
        return true;
    }
}
