package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.block.BlockMaidBed;
import com.github.tartaricacid.touhoulittlemaid.block.TileEntityJoy;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

import java.util.HashMap;
import java.util.Map;

/**
 * <b>女仆床 TESR —— 对齐上游 26.1.2 {@code MaidBedRenderer}</b>。
 *
 * <p>上游 {@code MaidBedRenderer.submit} 在 HEAD 的 BlockEntity 上用
 * {@code SimpleBedrockModel} + {@code RenderTypes.entityCutout}（蓝床用
 * {@code entityTranslucent}）画整张跨两格 Bedrock 网格。v90~v95 把它压成
 * 1.12.2 block model JSON（轴对齐长方体 + UV 0..16），128×128 atlas 的
 * 斜面屋檐 / 荷叶边 / 木纹被褥全部丢失，成为用户截图里的纯色块。
 *
 * <p>v96 改走与上游相同的渲染路径：
 * <ul>
 *   <li>{@code BlockEntityRenderer.submit} → {@code TileEntitySpecialRenderer.render}</li>
 *   <li>{@code PoseStack} + {@code Axis.YN.rotationDegrees(rotation*90)}
 *       → {@code GlStateManager.translate/rotate}（绕方块中心）</li>
 *   <li>{@code RenderTypes.entityCutout(texture)} → {@code alphaFunc(GL_GREATER, 0.1)}
 *       + 关闭 blend；蓝床 {@code entityTranslucent} → 开 blend</li>
 *   <li>{@code SubmitNodeCollector.submitModel} → {@code Tessellator} 画
 *       {@code GL_QUADS}（POSITION_TEX_COLOR，任意 UV 指向 128×128 atlas）</li>
 * </ul>
 *
 * <p><b>承载点</b>：本项目 {@link BlockMaidBed#createNewTileEntity} 只在
 * <b>FOOT</b> 返回 {@link TileEntityJoy}（女仆睡眠逻辑依赖它），上游在 HEAD。
 * 因此这里绑定 {@code TileEntityJoy}，只在 FOOT 画一次整张模型，并把模型
 * 沿局部 +Z 平移一格（{@link #BED_Z_OFFSET}），使 FOOT 成为原点、HEAD 落在
 * FACING 相邻格，避免两格各画一次造成重影。
 *
 * <p>quad 已由 {@code tools/gen_v96_bedrock_bed.py} 复刻上游
 * {@code T(0.5,1.5,-0.5)·S(-1,-1,1)} 与 bone/cube rotation 编译好；把上游 det=+1
 * 变换折叠成 det=-1 的 place() 后，脚本对每个 quad 无条件倒序一次以恢复朝外绕序，
 * 使本类可像上游 entityCutout 那样安全启用背面剔除。本类只补 FACING 旋转与承载点平移。
 */
public class RenderMaidBed extends TileEntitySpecialRenderer<TileEntityJoy> {

    /** FOOT 为原点时，模型沿局部 +Z 平移的格数（上游 TE 在 HEAD）。 */
    private static final double BED_Z_OFFSET = 1.0D;

    private static final Map<String, ResourceLocation> TEXTURES = new HashMap<>();

    /** 书架/电脑/键盘的 3D 模型（与床共用 TileEntityJoy，按方块分派）。 */
    private static final RenderJoyDecor JOY_DECOR = new RenderJoyDecor();

    static {
        for (String c : new String[]{"black", "blue", "green", "pink", "purple", "white", "yellow"}) {
            TEXTURES.put(c, new ResourceLocation(
                    "touhou_little_maid", "textures/bedrock/block/maid_bed/" + c + ".png"));
        }
    }

    @Override
    public void render(TileEntityJoy te, double x, double y, double z,
                       float partialTicks, int destroyStage, float alpha) {
        World world = te.getWorld();
        if (world == null) {
            return;
        }
        IBlockState state = world.getBlockState(te.getPos());
        if (!(state.getBlock() instanceof BlockMaidBed)) {
            // TileEntityJoy 也用于书架 / 键盘 / 电脑 / 棋盘游戏；棋盘有各自
            // 绑定的 RenderGameBoard，书架/电脑/键盘由 RenderJoyDecor 画 3D 模型。
            if (JOY_DECOR != null) {
                JOY_DECOR.render(te, x, y, z, partialTicks, destroyStage, alpha);
            }
            return;
        }
        if (state.getValue(BlockMaidBed.PART) != BlockMaidBed.Part.FOOT) {
            return;
        }
        String color = ((BlockMaidBed) state.getBlock()).color();
        BedrockBedModel model = BedrockBedModel.get(color);
        if (model.quads.isEmpty()) {
            return;
        }
        ResourceLocation texture = TEXTURES.get(color);
        if (texture == null) {
            return;
        }

        boolean translucent = "blue".equals(color);
        EnumFacing facing = state.getValue(BlockMaidBed.FACING);
        // 上游 rotateAround(Axis.YN.rotationDegrees(d * 90), 0.5, 0, 0.5)：
        // d = get2DDataValue()（与 1.12.2 getHorizontalIndex 同值：南0/西1/北2/东3），
        // 绕 -Y 旋转等价于 GL 角 -d*90 → 南 0 / 西 -90 / 北 180 / 东 90。
        float yaw = switch (facing) {
            case NORTH -> 180.0F;
            case SOUTH -> 0.0F;
            case WEST -> -90.0F;
            case EAST -> 90.0F;
            default -> 0.0F;
        };

        boolean wasCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        int wasCullFace = GL11.glGetInteger(GL11.GL_CULL_FACE_MODE);
        boolean wasLighting = GL11.glIsEnabled(GL11.GL_LIGHTING);
        boolean wasTexture2D = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        boolean wasAlpha = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
        int wasAlphaFunc = GL11.glGetInteger(GL11.GL_ALPHA_TEST_FUNC);
        float wasAlphaRef = GL11.glGetFloat(GL11.GL_ALPHA_TEST_REF);
        boolean wasBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        // build 137：blendFunc / alphaFunc / polygonOffset 也必须快照。此前只存了开关，
        // 退出时既不恢复 func/ref，wasBlend=true 时 blend 开关也没恢复，polygonOffset
        // 若进入前已开启则被无条件 disable —— 直接污染同帧后续实体/方块的渲染
        // （alpha 阈值被改成 0.1/0.01 → 站立俯视时采样到 atlas 透明区被丢弃 → 透明）。
        // GlStateManager.blendFunc(src,dst) 内部对 RGB/alpha 设同一组因子，
        // 故读一组 RGB 即可对称复原（进入时床也是用 blendFunc 非 separate）。
        int wasBlendSrc = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        int wasBlendDst = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        // r47：separate blending 的 alpha 分量也要快照，退出时 blendFunc 会覆盖 alpha 因子
        int wasBlendSrcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        int wasBlendDstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        boolean wasPolygonOffset = GL11.glIsEnabled(GL11.GL_POLYGON_OFFSET_FILL);
        float wasOffsetFactor = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_FACTOR);
        float wasOffsetUnits = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_UNITS);
        boolean wasDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        // 保存 atlas 纹理过滤原值，渲染后必须恢复，否则污染全局 3D 纹理采样
        Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
        int oldMinFilter = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER);
        int oldMagFilter = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER);

        GlStateManager.pushMatrix();
        try {
        // build 135 根因修复：上游 simplebedrockmodel 的 S(-1,-1,1) det=+1 保持
        // 绕序朝外；本地把它折叠成 place() 后只剩 X 镜像 det=-1，导致所有 quad
        // 绕序被翻转（面朝内）。gen_v96_bedrock_bed.py 现在对每个 quad 无条件倒序
        // [v0,v3,v2,v1]（含零厚度贴片，同受 det=-1 影响），把朝内面精确恢复朝外。
        // 因此这里必须与上游 entityCutout 一致启用背面剔除：只剔背面、保留完整
        // 正面。此前 disableCull 让朝内的「顶面」在深度上落后于朝外底面，与共面
        // 被褥层一起在 alpha cutout 下竞争，产生棋盘格条纹 + 站立俯视时采样到
        // atlas 透明区被丢弃而露背景（透明）；而绕序未修就 cullFace(BACK) 则把
        // 顶面整片剔掉，表现为紫黑「错误方块」。两者同源于绕序，现已一并修复。
        GlStateManager.enableCull();
        GlStateManager.cullFace(GlStateManager.CullFace.BACK);
        GlStateManager.disableLighting();   // 用上游 atlas 自带明暗 + 面亮度
        GlStateManager.enableTexture2D();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.enableAlpha();
        if (translucent) {
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GlStateManager.alphaFunc(GL11.GL_GREATER, 0.01F);
            GlStateManager.depthMask(false);   // 半透明层不写深度，避免遮挡后续透明层
        } else {
            GlStateManager.disableBlend();
            GlStateManager.depthMask(true);
            // entityCutout：alpha 低于阈值直接丢弃片元
            GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1F);
        }
        // 叠层（床板/被褥/装饰）多处空间极近，给整批 quad 一个深度偏移，
        // 使它们稳定按绘制顺序压盖，消除残余共面竞争（不剔除后仍可能同深度）。
        GlStateManager.enablePolygonOffset();
        GlStateManager.doPolygonOffset(-1.0F, -1.0F);

        // 128×128 atlas 用 NEAREST，避免 UV 边界与透明像素渗色
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);

        // 绕方块中心旋转（上游 rotateAround 的 pivot 是 (0.5, 0, 0.5)）
        GlStateManager.translate(x + 0.5D, y, z + 0.5D);
        GlStateManager.rotate(yaw, 0.0F, 1.0F, 0.0F);
        GlStateManager.translate(-0.5D, 0.0D, -0.5D);
        GlStateManager.translate(0.0D, 0.0D, BED_Z_OFFSET);

        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();
        // build 144：世界光照。此前直接把 geo 烘出的面亮度 q.light 当最终亮度，
        // 床在漆黑的地洞里也全亮，看起来像「发白的色块」而不是有体积的家具 ——
        // 上游 submitModel 是带 LightTexture 的。这里把 getCombinedLight 折成
        // 0.30..1.0 的系数乘上去，只改顶点色，不动 GL 光照状态与 lightmap 单元，
        // 不给同帧后续渲染留状态污染。
        int packedLight = world.getCombinedLight(te.getPos(), 0);
        int skyLight = (packedLight >> 20) & 0xF;
        int blockLight = (packedLight >> 4) & 0xF;
        float worldBrightness = 0.30F + 0.70F * (Math.max(skyLight, blockLight) / 15.0F);

        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        for (BedrockBedModel.Quad q : model.quads) {
            float l = Math.min(1.0F, q.light * worldBrightness);
            for (int i = 0; i < 4; i++) {
                buf.pos(q.v[i][0], q.v[i][1], q.v[i][2])
                        .tex(q.uv[i][0], q.uv[i][1])
                        .color(l, l, l, 1.0F)
                        .endVertex();
            }
        }
        tess.draw();
        } finally {
        // 恢复状态（TESR 与世界渲染共享 GL 状态，必须逐项对称恢复原值）
        // build173：这段恢复放进 finally —— 上面任一 GL/绘制步骤抛异常时，
        // 仍保证 popMatrix 与全部状态复原，避免矩阵栈失衡 + alpha/blend/depth
        // 残留污染同帧后续渲染。
        // build 137：此前这里只存了开关、没存 func/ref/factor/blendFunc，导致
        // 本 TESR 之后所有渲染继承被改写的 alpha 阈值与混合因子，是"站上去透明
        // /画面被污染"的代码根因。现在进入时快照的每一项都在此精确复原。
        // 纹理过滤：必须恢复原值，否则之后所有纹理被强制 NEAREST（全场景锯齿）。
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, oldMinFilter);
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, oldMagFilter);
        // polygonOffset：恢复 factor/units 与开关（进入前已开启时不能无条件 disable）
        GlStateManager.doPolygonOffset(wasOffsetFactor, wasOffsetUnits);
        if (wasPolygonOffset) {
            GlStateManager.enablePolygonOffset();
        } else {
            GlStateManager.disablePolygonOffset();
        }
        GlStateManager.depthMask(wasDepthMask);
        // blend：先恢复混合因子，再按进入前开关恢复（原逻辑 wasBlend=true 时未恢复）
        GlStateManager.tryBlendFuncSeparate(
                wasBlendSrc, wasBlendDst, wasBlendSrcAlpha, wasBlendDstAlpha);
        if (wasBlend) {
            GlStateManager.enableBlend();
        } else {
            GlStateManager.disableBlend();
        }
        // alpha：恢复阈值函数与参考值，再按进入前开关恢复（此前 func/ref 完全没恢复）
        GlStateManager.alphaFunc(wasAlphaFunc, wasAlphaRef);
        if (wasAlpha) {
            GlStateManager.enableAlpha();
        } else {
            GlStateManager.disableAlpha();
        }
        if (wasLighting) {
            GlStateManager.enableLighting();
        }
        if (!wasTexture2D) {
            GlStateManager.disableTexture2D();
        }
        // 恢复面剔除：渲染期强制 enableCull + cullFace(BACK)，退出时按进入前原值
        // 恢复开关与剔除面模式，避免污染后续实体渲染。
        // build173：退出恢复必须走 GlStateManager.cullFace(枚举)，不能用
        // GL11 的 glCullFace(int) 直写 —— 后者绕过 GlStateManager 内部的
        // cullFaceMode 缓存，导致缓存停在 BACK 而 GL 实际是旧模式，同帧后续
        // cullFace(BACK) 被短路跳过 → 剔正面错乱、背面穿透。
        GlStateManager.cullFace(cullFaceFromGl(wasCullFace));
        if (!wasCull) {
            GlStateManager.disableCull();
        }
        GlStateManager.popMatrix();
        }
    }

    /** 把 GL_CULL_FACE_MODE 的整数值映射回 GlStateManager 枚举（对齐其缓存）。 */
    private static GlStateManager.CullFace cullFaceFromGl(int mode) {
        for (GlStateManager.CullFace f : GlStateManager.CullFace.values()) {
            if (f.mode == mode) {
                return f;
            }
        }
        return GlStateManager.CullFace.BACK;
    }

    @Override
    public boolean isGlobalRenderer(TileEntityJoy te) {
        // 模型跨两格，方块自身剔除盒只覆盖 FOOT；全局渲染避免 HEAD 侧的
        // 屋檐/被褥在 FOOT 离开视锥时被整块剔除
        return true;
    }
}
