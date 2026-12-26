package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import software.bernie.geckolib3.core.util.Color;
import software.bernie.geckolib3.file.GeoModelLoader;
import software.bernie.geckolib3.geo.render.built.GeoBone;
import software.bernie.geckolib3.geo.render.built.GeoModel;
import software.bernie.geckolib3.renderers.geo.GeoLayerRenderer;
import software.bernie.geckolib3.renderers.geo.IGeoRenderer;
import software.bernie.geckolib3.util.MatrixStack;

/**
 * <b>女仆装备外观层</b> —— 只负责「手持物」和「背包」这两样能在模型上看见的东西。
 *
 * <p><b>为什么需要这一层</b>：1.12.2 的 {@code RenderLiving} 不会自动挂
 * {@code LayerHeldItem}（那是 {@code RenderBiped} 自己加的），而女仆用的是
 * GeckoLib 的 {@code GeoEntityRenderer}，没有装备层 —— 于是手里的剑、背上的背包
 * 只存在于数据里，模型上永远是空的。
 *
 * <p><b>为什么不渲染护甲</b>：上游 {@code winefox.geo.json} 里没有任何 armor 骨骼
 * （只有自带盔甲件的模型才会在模型上显示盔甲，见 26.1 的
 * {@code MaidArmorAnimation.HELMET_PARTS = {"helmet"}}）。女仆的头发体积远大于
 * 7 像素的头骨，套一个 {@code ModelBiped} 头盔只会变成一坨白方块盖住脸，
 * 既不还原上游也不好看。护甲的作用体现在数值上（护甲值/减伤/耐久），
 * 那部分在 {@code MaidCombatLogic} 与 {@code EntityMaid#damageArmor} 里。
 *
 * <p><b>坐标与尺度</b>：挂载点复用 geo 模型自带的定位骨骼或手臂骨骼 pivot，
 * 模型 1 像素 = 1/16 格。背包是独立的 Bedrock 3D 模型，按像素空间渲染后
 * 统一 {@code scale(1/16)}；它会随女仆 {@code render_entity_scale}（0.65）
 * 一起缩放，与上游一致。
 *
 * <p><b>两套模型的挂点与变换</b>：上游 26.1 对 GECKO / BEDROCK 有两套互不相同
 * 的装备层实现，本层按 {@code MaidModelCatalog.Def} 分流。GECKO 用
 * {@code RightHandLocator} 一类精确定位骨骼；BEDROCK 用普通手臂骨骼
 * （或 {@code armRightPositioningBone}）。两者最终都落到各自骨骼的 pivot，
 * 高度一致（≈1.04 格），真机验证新旧模型手上的剑都完整、大小正常、脱离躯干。
 */
public final class LayerMaidEquipment extends GeoLayerRenderer<EntityMaid> {

    private static final float PX = 1.0F / 16.0F;

    /** 上游 geo 模型里的挂载点（像素）—— 仅在骨骼缺失时兜底。 */
    private static final float HAND_X = 3.525F;
    private static final float HAND_Y = 16.275F;
    private static final float HAND_Z = 0.05F;
    private static final float BACKPACK_Y = 29.0F;

    /**
     * 主手/副手骨骼候选名。
     *
     * <p><b>为什么不能写死坐标</b>：内置 Bedrock 模型的手臂 pivot 有 8 种以上
     * （{@code [-3,17.5,0]} 110 个、{@code [-3,17,0]} 14 个、{@code [-2.5,16.5,0]}
     * ……），下载包模型的骨骼名又是 {@code RightArm} / {@code RightForeArm}
     * 这种 GeckoLib 命名。定位骨骼（{@code armRightPositioningBone}）排在候选表最前，
     * 有就优先用，没有自然落到普通手臂骨骼。
     */
    private static final String[] MAIN_HAND_BONES =
            {"armRightPositioningBone", "armRight", "RightHand", "RightHandLocator",
                    "RightForeArm", "RightArm", "right_arm", "rightArm"};
    private static final String[] OFF_HAND_BONES =
            {"armLeftPositioningBone", "armLeft", "LeftHand", "LeftHandLocator",
                    "LeftForeArm", "LeftArm", "left_arm", "leftArm"};

    /** build214: 拔刀剑剑鞘挂在腰间骨骼上，缺失时退回固定偏移。 */
    private static final String[] BLADE_WAIST_BONES = {"DownBody", "body", "Body"};

    /**
     * <b>GECKO 模型专用挂点 —— 上游 {@code GeoLocatorType.RIGHT_HAND}。</b>
     *
     * <p>上游 26.1.2 {@code GeckoLayerMaidHeld#submit} 不是去猜手臂骨骼的顶点，
     * 而是直接取 geo 里 {@code RightHandLocator} / {@code LeftHandLocator} 这两根
     * <b>定位骨骼</b>的 pivot 作为握持点。内置 27 个 GECKO 模型全部带这两根骨骼
     * （{@code pivot = [-3.525, 16.275, 0.05]}）。SauriaLib 没有上游的 locator
     * group API，但 locator 骨骼照样会被解析成普通 {@link GeoBone}，直接用名字找即可。
     */
    private static final String[] GECKO_MAIN_BONES =
            {"RightHandLocator", "RightHand", "RightForeArm", "RightArm"};
    private static final String[] GECKO_OFF_BONES =
            {"LeftHandLocator", "LeftHand", "LeftForeArm", "LeftArm"};

    /** GECKO 模型的背包定位骨骼：对齐上游 {@code GeoLocatorType.BACKPACK}。 */
    private static final String BACKPACK_LOCATOR = "BackpackLocator";

    /**
     * 手持物缩放基准，必须是 1.0：上游把物品画在「模型空间」，模型整体的
     * {@code render_entity_scale}(0.65) 已经把物品一起缩过，物品与女仆的相对大小
     * 是 1:1。再额外放大会让一把剑比女仆半身还宽、插进裙子。
     */
    private static final float HELD_SCALE = 1.0F;

    /**
     * BEDROCK 手持偏移 —— 变换<b>顺序</b>与上游 26.1.2 {@code LayerMaidHeldItem} 一致，
     * <b>数值需按 SauriaLib 的 y-up 空间修正符号</b>。
     *
     * <p>上游链（y-down 模型空间）：
     * <pre>
     *   translateToHand(armRight)                     // 肩关节 pivot + 旋转
     *   rotate X -90; rotate Y 180
     *   if (定位骨骼) translate(0, 0.125, -0.0625)     // 定位骨骼就在手心
     *   else          translate(±1/16, 0.125, -0.525)  // 沿手臂滑到手心
     * </pre>
     *
     * <p><b>为什么数值不能照抄</b>：SauriaLib 的 {@code rotationPointY = +pivot.y}
     * 是 y-up，而上游是 y-down。经 {@code rotate X -90} 后，平移的局部 z 映射到
     * 世界 <b>-y</b>，于是上游的「向下 0.525」在本空间必须写成 {@code +0.525}。
     * 照抄 {@code -0.525} 会把物品从手心抬到脖子（实测 1.619 格 vs 手心 0.569 格）。
     *
     * <p>历史：v117 写过 {@code -0.35}，当时靠真机扫参凑出来，方向同样是反的，
     * 只是偏得少一点；那时还没有上游源码，也没法用真实 MatrixStack 验证。
     * 定位骨骼那一支（{@code 0.125 / -0.0625}）符号正好正确，保持原值。
     */
    private static final float HELD_POS_Y = 0.125F;
    private static final float HELD_POS_Z = -0.0625F;
    private static final float HELD_ARM_Y = 0.125F;
    /**
     * 沿手臂滑向手心的距离。
     *
     * <p><b>符号与上游相反，这是坐标系差异，不是抄错</b>：上游 26.1 的
     * Bedrock 模型空间是 <b>y-down</b>，{@code -0.525} 在那里是「沿手臂向下
     * 0.525 格」；SauriaLib 是 <b>y-up</b>（{@code rotationPointY = +pivot.y}），
     * 经 {@code rotate X -90 → rotate Y 180} 后世界 Y 偏移变成 {@code -z}，
     * 照抄 {@code -0.525} 会把物品顶到脖子。
     *
     * <p>真实 MatrixStack 实测（armRight pivot 17.5px）：
     * <pre>
     *   z = -0.525 → 物品原点 y = 1.619 格（25.9px，脖子）  ✗
     *   z = +0.525 → 物品原点 y = 0.569 格（ 9.1px，手心）  ✓
     * </pre>
     * 手心实测在 9.5px，17.5px 的肩关节减去 8px 正好落下 —— 与 v117 当初
     * 「0.5 格」的推导结论一致，只是当时的符号也被同一坐标系问题误导了。
     */
    private static final float HELD_ARM_Z = 0.525F;

    public LayerMaidEquipment(IGeoRenderer<EntityMaid> renderer) {
        super(renderer);
    }

    /** {@code LayerRenderer} 接口入口：GeckoLib 的层列表按这个方法式签名调用。 */
    @Override
    public void doRenderLayer(EntityMaid maid, float limbSwing, float limbSwingAmount,
                              float partialTicks, float ageInTicks, float netHeadYaw,
                              float headPitch, float scale) {
        render(maid, limbSwing, limbSwingAmount, partialTicks, ageInTicks,
                netHeadYaw, headPitch, Color.WHITE);
    }

    @Override
    public void render(EntityMaid maid, float limbSwing, float limbSwingAmount,
                       float partialTicks, float ageInTicks, float netHeadYaw,
                       float headPitch, Color color) {
        // 当前装备层没有床上专用握点；入睡时继续按站姿骨骼绘制会悬在床外。
        if (maid.isInBed()) return;
        renderHeldItem(maid, maid.getHeldItemMainhand(), true);
        renderHeldItem(maid, maid.getHeldItemOffhand(), false);
        renderBackpack(maid);
    }

    // ------------------------------------------------------------------
    // 手持物
    // ------------------------------------------------------------------

    private void renderHeldItem(EntityMaid maid, ItemStack stack, boolean mainHand) {
        if (stack.isEmpty()) return;

        // 按 26.1 的模型类型选挂点与变换：
        //   GECKO   → GeckoLayerMaidHeld（locator + 只有 -90°X，无 180°Y）
        //   BEDROCK → LayerMaidHeldItem（-90°X + 180°Y，区分 positioning bone）
        MaidModelCatalog.Def def = MaidModelCatalog.get().findOrDefault(maid.getModelId());
        boolean gecko = def != null && !def.isBedrock();
        String[] candidates = gecko
                ? (mainHand ? GECKO_MAIN_BONES : GECKO_OFF_BONES)
                : (mainHand ? MAIN_HAND_BONES : OFF_HAND_BONES);
        HandFrame hand = handFrame(maid, candidates);

        // 这一段会改 cull / blend / alphaFunc / depthMask / 光照，而 popMatrix
        // 只还原矩阵、不还原这些开关。以前它们会一路泄漏到后续实体的渲染，
        // 表现为「装了一只拿剑的女仆之后，整个世界都不剔除背面了」——帧率掉、
        // 方块内部透出来。pushAttrib/popAttrib 是 1.12.2 恢复整组状态的标准做法
        // （RenderLivingBase 的装备层同样这么写）。
        GlStateManager.pushAttrib();
        GlStateManager.pushMatrix();

        try {
            // build214：拔刀剑走 SlashBlade 自己的 BladeModelManager 渲染剑身 + 发光部件，
            // 两个回调分别把「掌心」和「腰间」的骨骼矩阵压栈。命中后直接 return，
            // 不进入下面的通用物品变换 —— 这样 build210 精心调校的 GECKO/BEDROCK
            // 矩阵链路对普通物品完全不变。Mod 缺席时 accepts() 恒 false。
            if (SlashBladeModelRenderer.accepts(stack)
                    && SlashBladeModelRenderer.render(maid, stack, mainHand,
                        () -> {
                            if (hand == null) {
                                GlStateManager.translate((mainHand ? -HAND_X : HAND_X) * PX, HAND_Y * PX, HAND_Z * PX);
                            } else {
                                applyMatrix(hand.matrix);
                                if (!hand.positioning) {
                                    GlStateManager.translate((mainHand ? 1 : -1) * PX, -7 * PX, 0);
                                }
                            }
                        },
                        () -> {
                            HandFrame torso = handFrame(maid, BLADE_WAIST_BONES);
                            if (torso == null) GlStateManager.translate(0, 0.85F, 0);
                            else applyMatrix(torso.matrix);
                            GlStateManager.translate(mainHand ? -0.36F : 0.36F, 0, 0);
                        })) {
                return;
            }

            if (hand != null) {
                // 直接把 SauriaLib 算出的骨骼链矩阵压进 GL：位置、旋转、镜像、
                // 骨骼缩放一次到位，与 renderRecursively 画手臂用的是同一个矩阵。
                // 旧实现把 3×3 旋转矩阵拆成 ZYX 欧拉角再重放，遇到 Bedrock 的
                // X 镜像（translate(GeoBone) 对 X 取负）行列式为负，分解出的角度
                // 是错的 —— 物品会朝错误方向偏出去。
                applyMatrix(hand.matrix);
            } else {
                GlStateManager.translate((mainHand ? -HAND_X : HAND_X) * PX,
                        HAND_Y * PX, HAND_Z * PX);
            }

            if (gecko) {
                // GECKO：严格对齐上游 GeckoLayerMaidHeld.renderArmWithItem：
                //   poseStack.translate(0, -0.0625, -0.1); rotate X -90;
                // 位移在 rotate 之前 → 落在 locator 局部系（与上游 poseStack 同语义）。
                GlStateManager.translate(0.0F, -0.0625F, -0.1F);
                GlStateManager.rotate(-90.0F, 1.0F, 0.0F, 0.0F);
            } else {
                // BEDROCK：严格对齐上游 LayerMaidHeldItem.renderArmWithItem 的
                // 变换顺序 rotate X -90 → rotate Y 180 → translate(...)。上游用
                // PoseStack、这里用 GlStateManager，二者都是后乘，语义一致。
                GlStateManager.rotate(-90.0F, 1.0F, 0.0F, 0.0F);
                GlStateManager.rotate(180.0F, 0.0F, 1.0F, 0.0F);
                if (hand == null || hand.positioning) {
                    // 定位骨骼本身就是手心，只做上游的微调。
                    //
                    // hand == null（骨骼缺失，位置来自 HAND_* 兜底常量）也走这支：
                    // 兜底常量 HAND_Y=16.275 取的就是手心，再按「从肩下滑 0.525」
                    // 处理会变成 7.9px（大腿），所以必须用定位骨骼的微调量。
                    GlStateManager.translate(0.0F, HELD_POS_Y, HELD_POS_Z);
                } else {
                    // 手臂骨骼的 pivot 是肩关节，沿手臂滑到手心
                    GlStateManager.translate((mainHand ? 1.0F : -1.0F) / 16.0F,
                            HELD_ARM_Y, HELD_ARM_Z);
                }
            }
            // 上游两个手持层（LayerMaidHeldItem / GeckoLayerMaidHeld）都不做二次缩放：
            // 物品画在模型空间，模型整体 render_entity_scale 已一并缩放。GECKO 与
            // BEDROCK 统一用 HELD_SCALE=1.0，不再留已失效的分支补偿常量。
            float s = HELD_SCALE;
            GlStateManager.scale(s, s, s);

            // 装备层是在 SauriaLib IGeoRenderer.render() 之后被调用的，而 render()
            // 会改 blend / depthMask / alpha 状态且未完全恢复。vanilla 的
            // LayerHeldItem 跑在 RenderLiving 主流程里，那些状态本来就是对的。
            // 这里必须先把画物品所需的 GL 状态显式复位，否则 renderItemSide 画出来的
            // 东西可能是全透明 / 不写深度，画面里就没有剑。
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.disableBlend();
            GlStateManager.enableAlpha();
            GlStateManager.alphaFunc(org.lwjgl.opengl.GL11.GL_GREATER, 0.1F);
            GlStateManager.enableDepth();
            GlStateManager.depthMask(true);
            GlStateManager.disableCull();
            RenderHelper.enableStandardItemLighting();
            // 副手要用 LEFT_HAND：物品 json 的 thirdperson_lefthand 与 righthand 是两套
            // display 变换（镜像 + 位置），一律套右手会让副手物品反着挂、位置也不对。
            Minecraft.getMinecraft().getItemRenderer().renderItemSide(maid, stack,
                    mainHand ? ItemCameraTransforms.TransformType.THIRD_PERSON_RIGHT_HAND
                            : ItemCameraTransforms.TransformType.THIRD_PERSON_LEFT_HAND,
                    !mainHand);
        } finally {
            GlStateManager.popMatrix();
            RenderHelper.disableStandardItemLighting();
            GlStateManager.popAttrib();
        }
    }

    // ------------------------------------------------------------------
    // 手臂挂点
    // ------------------------------------------------------------------

    /**
     * 构建「挂点骨骼」在模型空间的完整变换矩阵。
     *
     * <p><b>为什么直接返回矩阵而不是位置 + 欧拉角</b>：
     * <ul>
     *   <li>SauriaLib 的 {@code MatrixStack.translate(GeoBone)} 对 X 取负
     *       （Bedrock 的 X 镜像），完整矩阵的行列式为负；拆成 ZYX 欧拉角时
     *       镜像无法表达，物品会转向错误方向。</li>
     *   <li>骨骼链里可能带非 1 缩放，归一化再分解会丢掉缩放信息。</li>
     *   <li>直接把同一份矩阵压进 GL，与 {@code renderRecursively} 画手臂
     *       逐位一致，不再有「算出来的位置和画出来的手臂差一截」.</li>
     * </ul>
     *
     * <p><b>为什么不再单独 transform rotationPoint</b>：矩阵链的平移分量
     * 本身就是挂点（最后一根骨骼停在 pivot 上）。若再取一次
     * {@code rotationPoint} 乘进去，等于把 pivot 加两遍，物品会偏到肩侧。
     * 旧实现正是这么写的，这是「手持物位置严重错误」的一个直接原因。
     *
     * <p><b>但不能照抄 renderRecursively 的 moveBackFromPivot</b>：那一对
     * {@code moveToPivot/moveBackFromPivot} 是给「cube 顶点为绝对坐标」的
     * 绘制流程用的，成对调用后平移恒为 0。挂点需要的是「停在 pivot」的矩阵，
     * 详见下方循环内的注释与实测数据。
     */
    private HandFrame handFrame(EntityMaid maid, String[] candidates) {
        try {
            GeoModel model = getEntityModel().getModel(getEntityModel().getModelLocation(maid));
            if (model == null) return null;
            GeoBone bone = null;
            for (String name : candidates) {
                bone = findBone(model, name);
                if (bone != null) break;
            }
            if (bone == null) return null;

            // 定位骨骼只是「标记点」，握持点就是它自己的 pivot：
            //   GECKO   → RightHandLocator / LeftHandLocator
            //   BEDROCK → armRightPositioningBone / armLeftPositioningBone
            //
            // 【判据只认骨骼名，绝不看有没有 cube】
            // 上游 EntityMaidModel#hasArmPositioningModel 就是
            // `modelMap.get("armRightPositioningBone") != null`，
            // 与 cube 数量无关。曾用「无 cube 也算定位骨骼」兜底，结果把
            // clownpiece / yuugen_magan 判错：这两个模型的 armRight 是**空容器**
            // （只有 chestPlate 之类的子骨骼），pivot [-3,17.5,0] 就是肩关节，
            // 一旦按定位骨骼处理，物品会挂在肩膀上而不是手心。
            String boneName = bone.getName();
            boolean namedLocator = boneName != null
                    && (boneName.endsWith("PositioningBone") || boneName.endsWith("Locator"));
            // *Hand 骨骼（winefox 的 RightHand 有 1 个 cube）pivot 就在手心，
            // 与定位骨骼同义；locator 被模型树过滤掉时靠它兜底。
            boolean handBone = boneName != null && boneName.endsWith("Hand");
            boolean positioning = namedLocator || handBone;
            return frameForBone(bone, positioning);
        } catch (Throwable t) {
            // 渲染层绝不能让异常冒泡，缺骨骼就退回兜底常量
            return null;
        }
    }

    /**
     * 构建任意骨骼（含 locator）在模型空间的完整变换矩阵，停在骨骼 pivot。
     * 与 {@code handFrame} 共用同一套骨骼链逻辑；用于 GECKO 背包定位骨骼。
     */
    private static HandFrame frameForBone(GeoBone bone, boolean positioning) {
        if (bone == null) return null;
        try {
            // 根 → 叶依次应用骨骼链（内置 Bedrock 模型的 arm 是顶层，链长为 1；
            // GeckoLib 模型的 RightArm 有父骨骼，链更长）
            //
            // 必须防环：SauriaLib 的 GeoBone.parent 在顶层骨骼上并不保证是 null
            // （部分构建路径把它初始化成 this），直接 for 循环会原地打转。
            // 这段每帧每只手都会跑，一旦死循环就是整个客户端卡死。用
            // IdentityHashMap 记录已访问节点，再兜一层深度上限。
            java.util.ArrayList<GeoBone> chain = new java.util.ArrayList<>();
            java.util.Set<GeoBone> seen = java.util.Collections.newSetFromMap(
                    new java.util.IdentityHashMap<GeoBone, Boolean>());
            for (GeoBone b = bone; b != null && seen.add(b); b = b.parent) {
                chain.add(0, b);
                if (chain.size() > 64) break;
            }
            MatrixStack ms = new MatrixStack();
            for (int i = 0; i < chain.size(); i++) {
                GeoBone b = chain.get(i);
                ms.translate(b);
                ms.moveToPivot(b);
                ms.rotate(b);
                ms.scale(b);
                // 【最后一根骨骼刻意不做 moveBackFromPivot】
                //
                // renderRecursively 里 moveToPivot / moveBackFromPivot 是成对的，
                // 两者抵消后矩阵平移分量恒为 0 —— 因为 GeoCube 的顶点本身就是
                // 模型的绝对坐标，骨骼只负责「绕 pivot 旋转」。若照抄那对调用，
                // 得到的矩阵平移就是 0，物品会被画在模型原点（脚底）。
                // 实测（真实 MatrixStack，winefox RightHand 12 层链）：
                //   含 moveBack  → translate(0, 0, 0)
                //   停在 pivot   → translate(0.2203, 1.0172, 0.0031)  ← 手心
                // 所以只对祖先骨骼回退，最后一根停在 pivot 上，平移分量才是挂点。
                if (i < chain.size() - 1) {
                    ms.moveBackFromPivot(b);
                }
            }
            // getModelMatrix() 返回栈顶引用，拷贝一份避免后续被复用污染。
            return new HandFrame(new javax.vecmath.Matrix4f(ms.getModelMatrix()), positioning);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 渲染线程复用的矩阵缓冲。
     *
     * <p>每帧每只手都会调用 {@link #applyMatrix}，若每次都
     * {@code BufferUtils.createFloatBuffer(16)} 就是每秒上百个 DirectByteBuffer；
     * 直接内存要等 GC 回收，长时间挂机后本地内存会持续抬升。复用一块即可。
     */
    private static final ThreadLocal<java.nio.FloatBuffer> MATRIX_BUF =
            ThreadLocal.withInitial(() -> org.lwjgl.BufferUtils.createFloatBuffer(16));

    /**
     * 把 vecmath 矩阵压进 GL。vecmath 内部按 row-major 存 {@code m00..m33}，
     * OpenGL / {@code glMultMatrix} 要 column-major，这里显式转置展开。
     */
    private static void applyMatrix(javax.vecmath.Matrix4f m) {
        java.nio.FloatBuffer buf = MATRIX_BUF.get();
        buf.clear();
        buf.put(m.m00).put(m.m10).put(m.m20).put(m.m30)
           .put(m.m01).put(m.m11).put(m.m21).put(m.m31)
           .put(m.m02).put(m.m12).put(m.m22).put(m.m32)
           .put(m.m03).put(m.m13).put(m.m23).put(m.m33);
        buf.flip();
        GlStateManager.multMatrix(buf);
    }

    /** 握持点：模型空间的完整骨骼变换矩阵 + 是否定位骨骼。 */
    private static final class HandFrame {
        final javax.vecmath.Matrix4f matrix;
        /** 是否来自定位骨骼（决定 BEDROCK 分支用哪套局部偏移）。 */
        final boolean positioning;

        HandFrame(javax.vecmath.Matrix4f matrix, boolean positioning) {
            this.matrix = matrix;
            this.positioning = positioning;
        }
    }

    private static GeoBone findBone(GeoModel model, String name) {
        if (model == null || model.topLevelBones == null) return null;
        for (GeoBone bone : model.topLevelBones) {
            GeoBone found = findBone(bone, name);
            if (found != null) return found;
        }
        return null;
    }

    private static GeoBone findBone(GeoBone bone, String name) {
        return findBone(bone, name, 0);
    }

    /**
     * 递归查找骨骼，带深度上限：SauriaLib 的 {@code childBones} 在异常构建
     * 路径上可能出现自引用 / 环，裸递归会栈溢出或原地打转。宁可返回 null
     * 退回兜底常量，也不能让客户端卡住。
     */
    private static GeoBone findBone(GeoBone bone, String name, int depth) {
        if (bone == null || depth > 64) return null;
        if (name.equals(bone.getName())) return bone;
        if (bone.childBones != null) {
            for (GeoBone child : bone.childBones) {
                GeoBone found = findBone(child, name, depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // 背包
    // ------------------------------------------------------------------

    private void renderBackpack(EntityMaid maid) {
        if (!maid.getConfigData().enabled(
                com.github.tartaricacid.touhoulittlemaid.playbook.MaidConfigData26.Flag.BACKPACK)) return;
        int level = maid.getBackpackLevel();
        if (level <= 0 || level > 3) return;

        // 旧皮肤修复：上游个别模型（如 geckolib:genjii）清单里 show_backpack=false，
        // 表示这个皮肤不该显示背包；旧实现无条件渲染，导致旧皮肤外观不对。
        MaidModelCatalog.Def skinDef = MaidModelCatalog.get().findOrDefault(maid.getModelId());
        if (skinDef != null && !skinDef.showBackpack()) return;

        GeoModel model = BackpackModels.model(level);
        if (model == null) return;

        boolean gecko = skinDef != null && !skinDef.isBedrock();
        GlStateManager.pushAttrib();
        GlStateManager.pushMatrix();
        try {
            if (gecko) {
                // GECKO 模型通过 BackpackLocator 定位骨骼（GeoLocatorType.BACKPACK）
                // 挂载，而不是猜固定偏移。
                //
                // 上游 GeckoLayerMaidBackpack：locator.translate(0, 1, 0.25) 后
                // rotate Z 180°，作用对象是 SimpleBedrockEntityModel 的 y-down 网格
                // （JSON 点 y_j → 网格 y_v = 24px - y_j），因此最终世界坐标为
                //   locatorY + 16px + (y_j - 24px) = locatorY - 8px + y_j。
                // 本机本地背包经 SauriaLib GeoModelLoader 直接加载为 y-up/x 镜像网格
                // （网格 y 就是 y_j），Z180 对 y/x 的翻转已经由加载器做好，所以只需
                // 平移：translate(0, -0.5, 0.25)（-0.5 格 = -8px）。
                // 之前误写成 -1.0（-16px），整包比上游低 8px，大包压到腰臀。
                // 旧实现忽略 locator，走通用 translate(0, 0.45, 4px)，更低。
                GeoBone locator = findBackpackLocator(maid);
                if (locator == null) return;
                HandFrame frame = frameForBone(locator, true);
                if (frame == null) return;
                applyMatrix(frame.matrix);
                GlStateManager.translate(0.0F, -0.5F, 0.25F);
            } else {
                // BEDROCK 路径（及 legacy 回退）：走 backpackPositioningBone /
                // 实测常量标定。无定位骨骼时用 0.45 格（SauriaLib y-up 空间；
                // 原生 y-down 路径在 NativeEquipmentLayer 使用上游 -0.5）。
                GlStateManager.translate(backpackAnchorX(maid),
                        backpackAnchorY(maid) + trunkOffsetY(maid),
                        backpackAnchorZ(maid));
                // 上游 LayerMaidBackpack 的 scale(1.01) —— 避免背包与身体表面
                // 完全共面产生 z-fighting（伴随视角移动闪烁的黑边）。
                GlStateManager.scale(1.01F, 1.01F, 1.01F);
            }
            // 【这里不做任何缩放 —— 实机对照得出的唯一结论】
            //
            // 两组实拍：
            //   有 scale(PX) → 背包一个像素都不出现（四档截图完全一致，
            //                  骨骼/贴图/透明度全部正常，几何却没进 GPU）；
            //   无 scale(PX) → 背包正常出现在背上，尺寸与女仆比例合理。
            // GeoCube 解析阶段已把像素换算成格（three ldc 0.0625d），
            // 外部再压 1/16 等于把它缩到 0.05 格，肉眼不可见。
            // translate 的 0.8125 / 0.25 本来就是格单位，与顶点空间一致。

            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            Minecraft.getMinecraft().getTextureManager().bindTexture(BackpackModels.texture(level));
            BackpackModels.RENDERER.draw(model, 1, 1, 1, 1);
        } finally {
            GlStateManager.popMatrix();
            GlStateManager.popAttrib();
        }
    }

    /** 在当前渲染模型的骨骼树里查找 GECKO 背包定位骨骼（支持数字后缀），找不到返回 null。 */
    private GeoBone findBackpackLocator(EntityMaid maid) {
        try {
            GeoModel model = getEntityModel().getModel(getEntityModel().getModelLocation(maid));
            if (model == null || model.topLevelBones == null) return null;
            for (GeoBone bone : model.topLevelBones) {
                GeoBone found = findLocatorRecursive(bone, 0);
                if (found != null) return found;
            }
        } catch (Throwable ignored) {
            // 读不到模型就不画背包（与上游 visitLocatorGroup 空组行为一致）
        }
        return null;
    }

    private static GeoBone findLocatorRecursive(GeoBone bone, int depth) {
        if (bone == null || depth > 64) return null;
        String name = bone.getName();
        if (name != null && name.startsWith(BACKPACK_LOCATOR)) {
            String suffix = name.substring(BACKPACK_LOCATOR.length());
            boolean numeric = true;
            for (int i = 0; i < suffix.length(); i++) {
                if (!Character.isDigit(suffix.charAt(i))) { numeric = false; break; }
            }
            if (numeric) return bone;
        }
        if (bone.childBones != null) {
            for (GeoBone child : bone.childBones) {
                GeoBone found = findLocatorRecursive(child, depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    /**
     * 背包底部的 Y（模型空间，格）。
     *
     * <p>有 {@code backpackPositioningBone} 的模型按上游 BEDROCK 公式换算
     * （{@code (pivotY - 23 + 8) / 16}），没有则用 13px 常量。
     * 公式里的 23/8 是上游背包模型的原点补偿，本地模型 cube 从 0 起算，
     * 效果等价于「包体上沿贴住定位点」。
     */
    private float backpackAnchorY(EntityMaid maid) {
        try {
            GeoModel model = getEntityModel().getModel(getEntityModel().getModelLocation(maid));
            GeoBone anchor = findBone(model, "backpackPositioningBone");
            if (anchor != null) {
                return (anchor.rotationPointY - 23.0F + 8.0F) * PX;
            }
        } catch (Throwable ignored) {
            // 读不到模型就走常量
        }
        // 实拍标定：包底 0.45 格时小包落在肩胛、大包顶到后脑下缘；
        // 0.8125（13px）会把大包顶到头顶以上（build187 b03 实拍）。
        return 0.45F;
    }

    /**
     * 定位骨骼的 X 偏移（格）。上游 {@code LayerMaidBackpack} 用 {@code x*0.0625}；
     * 无定位骨骼时保持 0（主流模型实拍标定不变）。
     */
    private float backpackAnchorX(EntityMaid maid) {
        try {
            GeoModel model = getEntityModel().getModel(getEntityModel().getModelLocation(maid));
            GeoBone anchor = findBone(model, "backpackPositioningBone");
            if (anchor != null) return anchor.rotationPointX * PX;
        } catch (Throwable ignored) {
            // 读不到模型就走 0
        }
        return 0.0F;
    }

    /**
     * 定位骨骼的 Z 偏移（格）。上游用 {@code (z+4)*0.0625}；无定位骨骼时
     * 保持写死 4px（= {@code 4.0F*PX}），与既有实拍标定一致。
     */
    private float backpackAnchorZ(EntityMaid maid) {
        try {
            GeoModel model = getEntityModel().getModel(getEntityModel().getModelLocation(maid));
            GeoBone anchor = findBone(model, "backpackPositioningBone");
            if (anchor != null) return (anchor.rotationPointZ + 4.0F) * PX;
        } catch (Throwable ignored) {
            // 读不到模型就走 4px
        }
        return 4.0F * PX;
    }

    /**
     * 三档背包的 bedrock 模型 / 贴图缓存。
     *
     * <p>此前项目里只有 {@code item/generated} 的 2D 图标，渲染出来是一张
     * 纸片 —— 这是「佩戴背包显示严重错误」的根因。上游是独立的 3D 模型
     * （{@code models/bedrock/entity/backpack/*.json}），本类按档位懒加载并缓存。
     */
    private static final class BackpackModels {
        private static final ResourceLocation[] GEO = {
                null,
                rl("models/bedrock/backpack/small_backpack.json"),
                rl("models/bedrock/backpack/middle_backpack.json"),
                rl("models/bedrock/backpack/big_backpack.json"),
        };
        private static final ResourceLocation[] TEX = {
                null,
                rl("textures/item/backpack_small_3d.png"),
                rl("textures/item/backpack_middle_3d.png"),
                rl("textures/item/backpack_big_3d.png"),
        };
        private static final java.util.Map<Integer, GeoModel> CACHE = new java.util.HashMap<>();
        /** r45：加载失败只告警一次的记录；此前每帧重试并各打一行 WARN。 */
        private static final java.util.Set<Integer> LOAD_WARNED = new java.util.HashSet<>();

        private static final MaidGeoBatch RENDERER = new MaidGeoBatch();

        static ResourceLocation texture(int level) {
            return TEX[level];
        }

        static GeoModel model(int level) {
            GeoModel cached = CACHE.get(level);
            if (cached != null) return cached;
            try {
                GeoModel loaded = new GeoModelLoader().loadModel(
                        Minecraft.getMinecraft().getResourceManager(), GEO[level]);
                if (loaded == null) return null;
                CACHE.put(level, loaded);
                return loaded;
            } catch (Throwable t) {
                // 模型缺失只记一次，退回不渲染背包，绝不让渲染层崩客户端
                if (LOAD_WARNED.add(level)) {
                    TouhouLittleMaid.LOGGER.warn("[TLM/gecko] 背包模型 {} 加载失败: {}",
                            GEO[level], t.toString());
                }
                return null;
            }
        }

        private static ResourceLocation rl(String path) {
            return new ResourceLocation(TouhouLittleMaid.MOD_ID, path);
        }
    }

    /**
     * 躯干骨骼<b>相对站立姿态</b>的 Y 位移（模型空间，格）。
     *
     * <p>{@code BedrockAnimation.apply} 每帧先 {@code resetToInitial}，脚本再用
     * {@code setPositionY(init + delta)} 写回，所以 {@code getPositionY()} 是
     * <b>绝对值</b>，包含骨骼 pivot（默认模型 body.pivotY = 10.5px）。直接乘
     * PX 会把「pivot 本身」当成下沉量，背包整体抬高 0.66 格贴到后脑。
     * 必须减去 {@link BedrockAnimation#initialPositionY(GeoBone)}。
     *
     * <p>读不到 {@code body} 时退回第一根顶层骨骼（无腿模型的顶层可能是
     * {@code head}，位移量相同，因为下沉作用于全部 roots）。
     */
    private float trunkOffsetY(EntityMaid maid) {
        try {
            GeoModel model = getEntityModel().getModel(getEntityModel().getModelLocation(maid));
            if (model == null || model.topLevelBones == null) return 0.0F;
            GeoBone trunk = findBone(model, "body");
            if (trunk == null) {
                trunk = model.topLevelBones.isEmpty() ? null : model.topLevelBones.get(0);
            }
            if (trunk == null) return 0.0F;
            float delta = trunk.getPositionY() - BedrockAnimation.initialPositionY(trunk);
            // 防御：异常模型可能给出离谱值（几百像素），夹到 ±2 格
            float limit = 2.0F / PX;
            if (delta > limit) delta = limit;
            if (delta < -limit) delta = -limit;
            return delta * PX;
        } catch (Throwable t) {
            return 0.0F;
        }
    }

    @Override
    public boolean shouldCombineTextures() {
        return false;
    }
}
