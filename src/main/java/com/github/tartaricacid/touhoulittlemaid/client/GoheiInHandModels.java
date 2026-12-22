package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.registry.MaidItems;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.block.model.ItemOverrideList;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.item.Item;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.ModelBakeEvent;
import net.minecraftforge.client.model.PerspectiveMapWrapper;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.apache.commons.lang3.tuple.Pair;

import javax.vecmath.Matrix4f;
import java.util.List;

/**
 * <b>御币手持 3D 模型分派</b>（对齐 26.1 {@code items/*_gohei.json} 的
 * {@code display_context} select：GUI 用 2D 图标，其余上下文用 3D 手持模型）。
 *
 * <p>1.12.2 一个物品元数据只能绑定一个 inventory 模型，无法按
 * {@code TransformType} 选文件；这里在 {@link ModelBakeEvent} 里给两个御币的
 * 烘焙结果套一层包装：{@link IBakedModel#handlePerspective} 在
 * {@code GUI} 时返回原 2D 图标模型（保持物品栏/创造页签的平面图标），
 * 在第三人称/第一人称/地面等上下文返回 {@code models/item/<name>_in_hand.json}
 * 烘焙出的 3D 模型（含上游 display 旋转/位移）。
 *
 * <p>in-hand 模型文件与贴图由上游 26.1.2 直接移植，仅把 uv 从 32 像素空间
 * 缩放到 1.12.2 的 16 空间（见 {@code models/item/*_gohei_in_hand.json}）。
 */
@Mod.EventBusSubscriber(modid = com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.MOD_ID,
        value = Side.CLIENT)
public final class GoheiInHandModels {

    private GoheiInHandModels() {}

    /** 供 ItemModelRegistrar 在 ModelRegistryEvent 里注册变体名。 */
    public static void registerVariants() {
        registerVariant(MaidItems.HAKUREI_GOHEI, "hakurei_gohei_in_hand");
        registerVariant(MaidItems.SANAE_GOHEI, "sanae_gohei_in_hand");
    }

    private static void registerVariant(Item item, String variantPath) {
        if (item == null) return;
        ResourceLocation loc = new ResourceLocation(
                com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.MOD_ID, variantPath);
        net.minecraft.client.renderer.block.model.ModelBakery.registerItemVariants(item, loc);
    }

    @SubscribeEvent
    public static void onModelBake(ModelBakeEvent event) {
        wrap(event, "hakurei_gohei", "hakurei_gohei_in_hand");
        wrap(event, "sanae_gohei", "sanae_gohei_in_hand");
    }

    private static void wrap(ModelBakeEvent event, String itemName, String inHandName) {
        String ns = com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.MOD_ID;
        ModelResourceLocation baseLoc = new ModelResourceLocation(ns + ":" + itemName, "inventory");
        ModelResourceLocation handLoc = new ModelResourceLocation(ns + ":" + inHandName, "inventory");
        IBakedModel base = event.getModelRegistry().getObject(baseLoc);
        IBakedModel inHand = event.getModelRegistry().getObject(handLoc);
        if (base == null || inHand == null) {
            return;
        }
        event.getModelRegistry().putObject(baseLoc, new PerspectiveDispatchModel(base, inHand));
    }

    /**
     * GUI 返回 {@code flat}（2D 图标），其余上下文返回 {@code hand}（3D 模型）。
     * 两者的显示矩阵都来自各自烘焙模型（PerspectiveMapWrapper）。
     */
    private static final class PerspectiveDispatchModel implements IBakedModel {
        private final IBakedModel flat;
        private final IBakedModel hand;

        PerspectiveDispatchModel(IBakedModel flat, IBakedModel hand) {
            this.flat = flat;
            this.hand = hand;
        }

        @Override
        public Pair<? extends IBakedModel, Matrix4f> handlePerspective(
                ItemCameraTransforms.TransformType type) {
            IBakedModel chosen = type == ItemCameraTransforms.TransformType.GUI ? this.flat : this.hand;
            Pair<? extends IBakedModel, Matrix4f> pair = chosen.handlePerspective(type);
            // 直接返回 chosen 作为结果模型，避免二次分派又落回本包装类
            return Pair.of(chosen, pair.getRight());
        }

        @Override
        public List<BakedQuad> getQuads(net.minecraft.block.state.IBlockState state, EnumFacing side, long rand) {
            return this.flat.getQuads(state, side, rand);
        }

        @Override
        public boolean isAmbientOcclusion() {
            return this.flat.isAmbientOcclusion();
        }

        @Override
        public boolean isGui3d() {
            return this.flat.isGui3d();
        }

        @Override
        public boolean isBuiltInRenderer() {
            return this.flat.isBuiltInRenderer();
        }

        @Override
        public TextureAtlasSprite getParticleTexture() {
            return this.flat.getParticleTexture();
        }

        @Override
        public ItemCameraTransforms getItemCameraTransforms() {
            return this.flat.getItemCameraTransforms();
        }

        @Override
        public ItemOverrideList getOverrides() {
            return this.flat.getOverrides();
        }
    }
}
