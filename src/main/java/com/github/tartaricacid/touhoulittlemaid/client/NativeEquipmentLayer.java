package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockNativeModel;
import com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockNativeRenderer;
import com.github.tartaricacid.touhoulittlemaid.client.bedrock.BedrockNativeStore;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import javax.vecmath.Matrix4f;
import java.nio.FloatBuffer;

/**
 * <b>原生 Bedrock 女仆装备层</b> —— build241。
 *
 * <p><b>为什么需要</b>：build226 起 Bedrock 皮肤（250+/280，绝大多数）默认走原生
 * 引擎 {@link RenderMaidNative}，而原装备层 {@link LayerMaidEquipment} 完全绑定 GEO
 * 的 {@code GeoBone}，只挂在 {@code GeoRenderMaid} 的 GEO 分支。原生路径从无装备层
 * 调用，导致绝大多数皮肤手持物 / 背包全部丢失 —— 上游 26.1 的
 * {@code LayerMaidHeldItem}/{@code LayerMaidBackpack} 是明确功能，属实机可见倒退。
 *
 * <p><b>零 GEO 依赖</b>：本类完全走原生引擎 —— 骨骼挂点矩阵由
 * {@link BedrockNativeModel#posedAttachment(String)} 提供（与画手臂的变换链逐值一致），
 * 背包几何走 {@link BedrockNativeStore} + {@link BedrockNativeRenderer}。不再依赖
 * SauriaLib / GeckoLib，从而让 Bedrock 渲染主链彻底摆脱 GEO 绑带。
 *
 * <p><b>算法来源</b>：逐行复刻上游 26.1.2 {@code LayerMaidHeldItem} 与
 * {@code LayerMaidBackpack}。原生引擎本就是照上游 {@code simplebedrockmodel} 复刻的，
 * 故变换数值直接沿用上游；手持物沿用手持 GEO 层已真机验证的 y-up 符号修正。
 */
public final class NativeEquipmentLayer {

    private static final float PX = 1.0F / 16.0F;
    /** 弧度 → 度，与 BedrockNativeRenderer 一致（glRotate 收度）。 */
    private static final float RAD2DEG = (float) (180.0 / Math.PI);

    /** 手持物挂点骨骼候选（与 LayerMaidEquipment 一致，覆盖内置 + 下载包命名）。 */
    private static final String[] MAIN_HAND_BONES =
            {"armRightPositioningBone", "armRight", "RightHand", "RightHandLocator",
                    "RightForeArm", "RightArm", "right_arm", "rightArm"};
    private static final String[] OFF_HAND_BONES =
            {"armLeftPositioningBone", "armLeft", "LeftHand", "LeftHandLocator",
                    "LeftForeArm", "LeftArm", "left_arm", "leftArm"};
    /** r47：拔刀剑剑鞘挂点（与 GEO 层 LayerMaidEquipment 同名候选）。 */
    private static final String[] BLADE_WAIST_BONES = {"DownBody", "body", "Body"};

    // 手持物局部变换。
    //
    // build246 根因修复：本引擎 BedrockNativeModel 逐行复刻上游 BedrockModelUtil 的
    // convertPivot(y=24-pivot.y)/convertOrigin，是【y-down】模型空间，与上游 26.1
    // LayerMaidHeldItem 同源 —— 数值必须直接用上游符号，绝不能沿用 GEO 层为
    // SauriaLib【y-up】翻过的符号。GEO 层(LayerMaidEquipment)把上游 -0.525 翻成
    // +0.525 是对的（那里是 y-up），但照抄到原生 y-down 就会把物品推出模型。
    //
    // 真实 vecmath 1.5.2 数值验证（clocklalier 的 armRight pivot [-3,17.5,0]，
    // 顶层、无定位骨骼，代表 197/234 的普通模型）：
    //   本引擎手心 y-down = (24-9.5)/16 = 0.906 格
    //   Z=+0.525(旧,照抄GEO) -> 物品原点 y=-0.119 格（模型外、地面、完全脱手）✗
    //   Z=-0.525(上游)       -> 物品原点 y= 0.931 格（手心，偏差 0.025）      ✓
    // 同一矩阵链在 GEO y-up 下用 +0.525 得 0.569，与 GEO 层真机实测 0.569 逐值吻合。
    private static final float HELD_POS_Y = 0.125F;
    private static final float HELD_POS_Z = -0.0625F;
    private static final float HELD_ARM_Y = 0.125F;
    /** 沿手臂滑向手心。y-down 空间直接用上游 -0.525（上游 LayerMaidHeldItem:51）。 */
    private static final float HELD_ARM_Z = -0.525F;

    /** 三档背包的模型 / 贴图 ResourceLocation（与 LayerMaidEquipment.BackpackModels 同源）。 */
    private static final ResourceLocation[] BACKPACK_GEO = {
            null,
            rl("models/bedrock/backpack/small_backpack.json"),
            rl("models/bedrock/backpack/middle_backpack.json"),
            rl("models/bedrock/backpack/big_backpack.json"),
    };
    private static final ResourceLocation[] BACKPACK_TEX = {
            null,
            rl("textures/item/backpack_small_3d.png"),
            rl("textures/item/backpack_middle_3d.png"),
            rl("textures/item/backpack_big_3d.png"),
    };

    private static ResourceLocation rl(String path) {
        return new ResourceLocation(TouhouLittleMaid.MOD_ID, path);
    }

    /** 渲染线程复用的矩阵缓冲（避免每帧每只手创建 DirectByteBuffer）。 */
    private static final ThreadLocal<FloatBuffer> MATRIX_BUF =
            ThreadLocal.withInitial(() -> org.lwjgl.BufferUtils.createFloatBuffer(16));

    /**
     * 渲染全部原生装备。由 {@link RenderMaidNative#renderModel} 在几何绘制、
     * {@code BedrockNativeRenderer.endCutout()} 之后调用（此时 GL 状态已复原到 RenderLiving 基线）。
     */
    public static void render(EntityMaid maid, BedrockNativeModel model) {
        if (maid == null || model == null) return;
        try {
            // 入睡时骨骼按站姿绘制会悬在床外，与 GEO 层一致跳过
            if (maid.isInBed()) return;
            renderHeldItem(maid, model, maid.getHeldItemMainhand(), true);
            renderHeldItem(maid, model, maid.getHeldItemOffhand(), false);
            renderBackpack(maid, model);
        } catch (Throwable t) {
            // 渲染层绝不让异常冒泡到 game loop
            if (BROKEN_LOG.add(maid.getModelId())) {
                TouhouLittleMaid.LOGGER.warn("[TLM/nativeEquip] 装备层渲染失败 {}: {}",
                        maid.getModelId(), t.toString());
            }
        }
    }

    private static final java.util.Set<String> BROKEN_LOG =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    // ------------------------------------------------------------------
    // 手持物
    // ------------------------------------------------------------------
    private static void renderHeldItem(EntityMaid maid, BedrockNativeModel model,
                                       ItemStack stack, boolean mainHand) {
        if (stack == null || stack.isEmpty()) return;

        String[] candidates = mainHand ? MAIN_HAND_BONES : OFF_HAND_BONES;
        HandFrame hand = handFrame(model, candidates);
        // build251 修复 P2：上游 LayerMaidHeldItem:23,26 用 model.hasRightArm()/
        // hasLeftArm() 门控 —— 模型没有手臂骨骼就完全不画手持物。本机此前在
        // handFrame 返回 null（所有候选骨骼都不存在，如 touhou_little_maid_old/
        // genjii.json 只有 body/head/腿）时仍用固定 HAND_* 坐标画一个悬空物品，
        // 与上游可见行为不符。改为直接跳过。有手臂但无定位骨骼的模型仍命中
        // armRight/armLeft（hand.positioning=false），走正常普通手臂分支，不受影响。
        if (hand == null) return;

        GlStateManager.pushAttrib();
        GlStateManager.pushMatrix();
        try {
            // r47：拔刀剑在原生 BEDROCK（默认渲染路径）也走 SlashBlade 自己的模型，
            // 与 GEO 层 LayerMaidEquipment 同款回调：掌心 + 腰间。
            if (SlashBladeModelRenderer.accepts(stack)
                    && SlashBladeModelRenderer.render(maid, stack, mainHand,
                        () -> {
                            applyMatrix(hand.matrix);
                            GlStateManager.rotate(-90.0F, 1.0F, 0.0F, 0.0F);
                            GlStateManager.rotate(180.0F, 0.0F, 1.0F, 0.0F);
                            if (hand.positioning) {
                                GlStateManager.translate(0.0F, HELD_POS_Y, HELD_POS_Z);
                            } else {
                                GlStateManager.translate((mainHand ? 1.0F : -1.0F) * PX,
                                        HELD_ARM_Y, HELD_ARM_Z);
                            }
                        },
                        () -> {
                            HandFrame torso = handFrame(model, BLADE_WAIST_BONES);
                            if (torso == null) GlStateManager.translate(0, 0.85F, 0);
                            else applyMatrix(torso.matrix);
                            GlStateManager.translate(mainHand ? -0.36F : 0.36F, 0, 0);
                        })) {
                return;
            }

            applyMatrix(hand.matrix);

            // 上游 LayerMaidHeldItem.renderArmWithItem：rotate X-90 → rotate Y180 → translate
            GlStateManager.rotate(-90.0F, 1.0F, 0.0F, 0.0F);
            GlStateManager.rotate(180.0F, 0.0F, 1.0F, 0.0F);
            if (hand.positioning) {
                GlStateManager.translate(0.0F, HELD_POS_Y, HELD_POS_Z);
            } else {
                GlStateManager.translate((mainHand ? 1.0F : -1.0F) * PX,
                        HELD_ARM_Y, HELD_ARM_Z);
            }

            // 画物品所需 GL 状态（endCutout 后是 RenderLiving 基线，这里显式复位）
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.disableBlend();
            GlStateManager.enableAlpha();
            GlStateManager.alphaFunc(org.lwjgl.opengl.GL11.GL_GREATER, 0.1F);
            GlStateManager.enableDepth();
            GlStateManager.depthMask(true);
            GlStateManager.disableCull();
            RenderHelper.enableStandardItemLighting();
            Minecraft.getMinecraft().getItemRenderer().renderItemSide(maid, stack,
                    mainHand ? ItemCameraTransforms.TransformType.THIRD_PERSON_RIGHT_HAND
                            : ItemCameraTransforms.TransformType.THIRD_PERSON_LEFT_HAND,
                    !mainHand);
        } finally {
            RenderHelper.disableStandardItemLighting();
            GlStateManager.popMatrix();
            GlStateManager.popAttrib();
        }
    }

    /**
     * 构建手持骨骼的完整变换矩阵（模型原点 → 手心 pivot）。
     * {@link BedrockNativeModel#posedAttachment} 已复刻画手臂的变换链，这里只包装并判定
     * 是否定位骨骼。
     */
    private static HandFrame handFrame(BedrockNativeModel model, String[] candidates) {
        for (String name : candidates) {
            if (!model.hasBone(name)) continue;
            Matrix4f m = model.posedAttachment(name);
            if (m == null) continue;
            boolean positioning = name.endsWith("PositioningBone") || name.endsWith("Locator")
                    || name.endsWith("Hand");
            return new HandFrame(m, positioning);
        }
        return null;
    }

    /** 把 vecmath 矩阵（row-major m00..m33）转置成 GL column-major 后乘入。 */
    private static void applyMatrix(Matrix4f m) {
        FloatBuffer buf = MATRIX_BUF.get();
        buf.clear();
        buf.put(m.m00).put(m.m10).put(m.m20).put(m.m30)
           .put(m.m01).put(m.m11).put(m.m21).put(m.m31)
           .put(m.m02).put(m.m12).put(m.m22).put(m.m32)
           .put(m.m03).put(m.m13).put(m.m23).put(m.m33);
        buf.flip();
        GlStateManager.multMatrix(buf);
    }

    private static final class HandFrame {
        final Matrix4f matrix;
        final boolean positioning;

        HandFrame(Matrix4f matrix, boolean positioning) {
            this.matrix = matrix;
            this.positioning = positioning;
        }
    }

    // ------------------------------------------------------------------
    // 背包
    // ------------------------------------------------------------------
    private static void renderBackpack(EntityMaid maid, BedrockNativeModel model) {
        if (!maid.getConfigData().enabled(MaidConfigData26.Flag.BACKPACK)) return;
        int level = maid.getBackpackLevel();
        if (level <= 0 || level > 3) return;
        MaidModelCatalog.Def def = MaidModelCatalog.get().findOrDefault(maid.getModelId());
        if (def != null && !def.showBackpack()) return;

        BedrockNativeModel backpack = BedrockNativeStore.get(BACKPACK_GEO[level]);
        if (backpack == null) return;

        GlStateManager.pushAttrib();
        GlStateManager.pushMatrix();
        try {
            // build250 修复：应用虚拟 root 的整体变换，与上游 LayerMaidBackpack:31-34
            // 「root instanceof BedrockPart → root.translateAndRotate(poseStack)」对齐。
            // 背景：build242 删除了这段（当时 root 是恒等容器，删除确实等价），但
            // build248 让 __root__ 承载了游泳整体变换（rotX≈90° / offsetY / offsetZ）
            // 后，本引擎的 model.root 不再恒等 —— 手持物经 attachMatrix 的 parent
            // 链含 root 会自动跟随，背包却在 build242 后无任何 root 变换，导致游泳时
            // 背包保持直立、与已翻转的身体脱节。这里补回与 BedrockNativeRenderer.render
            // 逐值同构的 translate + Rz·Ry·Rx，仅当 root 有非零变换时生效，静止姿态
            // 零影响。注意【不能】拿 root.children.get(0) 冒充根骨骼（那是 head，
            // pivot y=18，build242 B1 已证会把背包抬高 0.375 格）。
            BedrockNativeModel.Node rootNode = model.root;
            GlStateManager.translate((rootNode.px + rootNode.ox) * PX,
                    (rootNode.py + rootNode.oy) * PX,
                    (rootNode.pz + rootNode.oz) * PX);
            if (rootNode.rx != 0.0F || rootNode.ry != 0.0F || rootNode.rz != 0.0F) {
                GlStateManager.rotate(rootNode.rz * RAD2DEG, 0.0F, 0.0F, 1.0F);
                GlStateManager.rotate(rootNode.ry * RAD2DEG, 0.0F, 1.0F, 0.0F);
                GlStateManager.rotate(rootNode.rx * RAD2DEG, 1.0F, 0.0F, 0.0F);
            }

            // build242 修复 B1 的保留部分：上游 LayerMaidBackpack 的 scale(1.01)，
            // 避免背包与身体表面 z-fighting。
            GlStateManager.scale(1.01F, 1.01F, 1.01F);

            BedrockNativeModel.Node anchor = model.byName.get("backpackPositioningBone");
            if (anchor != null) {
                // build251 修复 P1：上游 LayerMaidBackpack:38-40 用的是 BedrockPart 的
                // x/y/z，而它们在 NewModelReader:67-71 是 setPos(convertPivot(...)) 的
                // 【已转换】坐标：顶层骨骼 y=24-pivotY。本机 Node.px/py/pz 与之一一对应
                // （fillBone:451 顶层 v=(i==1)?(24-pivot):pivot），而 rawPy=pivotY 是原始
                // geo 值。此前误用 raw 导致公式 (rawPy-23+8) 与上游 (convertedY-23+8)
                // 符号相反：5 个内置模型（goliath_doll=21/mory_chan=22/pajinyi=23/
                // mai,mei=13）背包整体上浮，最高偏差 1.25 格（mory_chan）。
                // 改用 px/py/pz 与上游逐值同构；pivotY=12 的骨骼新旧恰好相等，无回退。
                GlStateManager.translate(anchor.px * PX,
                        (anchor.py - 23.0F + 8.0F) * PX,
                        (anchor.pz + 4.0F) * PX);
            } else {
                // 修复：无 backpackPositioningBone 的模型必须用上游原生 BEDROCK 分支的
                // translate(0, -0.5, 0.25)。原生引擎是 y-down 模型空间（顶点 y 向下增大，
                // 标准女仆模型 head y=-2..6 / body y=6..14 / 脚底 y=24），三档背包模型
                // 自带 root/body 变换后的 y 区间分别是 13..22 / 12..23.25 / 8.58..24：
                // 补 -0.5 格（-8px）后落在 5..14 / 4..15.25 / 0.58..16，正贴躯干与肩背；
                // 旧实现照搬 GEO(y-up) 层的 +0.45 格，在 y-down 里方向相反，把背包推到
                // 20.2..29.2 等脚底/地面以下位置，玩家看到的就是「装备背包显示错位」。
                GlStateManager.translate(0.0F, -0.5F, 0.25F);
            }

            // build242 修复 B2：坐下/起立时 body 骨骼随动画下沉（BedrockAnimation
            // 把 offsetY 写进 Node.oy = body.posY()，像素，基准 0）。GEO 装备层用
            // trunkOffsetY 让背包跟随；原生层此前漏了，坐下背包会浮在半空。这里
            // 读同一个 body 的 posY() 乘 PX 补上，并夹到 ±2 格防异常模型。
            BedrockNativeModel.Node body = model.byName.get("body");
            if (body == null && !model.root.children.isEmpty()) {
                body = model.root.children.get(0);
            }
            if (body != null) {
                float delta = body.posY() * PX;
                if (delta > 2.0F) delta = 2.0F;
                if (delta < -2.0F) delta = -2.0F;
                GlStateManager.translate(0.0F, delta, 0.0F);
            }

            Minecraft.getMinecraft().getTextureManager().bindTexture(BACKPACK_TEX[level]);
            BedrockNativeRenderer.beginCutout();
            try {
                BedrockNativeRenderer.render(backpack, null); // 背包无动画，静态姿态
            } finally {
                BedrockNativeRenderer.endCutout();
            }
        } finally {
            GlStateManager.popMatrix();
            GlStateManager.popAttrib();
        }
    }
}
