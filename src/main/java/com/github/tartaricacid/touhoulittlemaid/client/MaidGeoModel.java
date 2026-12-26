package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import net.minecraft.util.ResourceLocation;
import software.bernie.geckolib3.core.IAnimatable;
import software.bernie.geckolib3.core.builder.Animation;
import software.bernie.geckolib3.core.processor.AnimationProcessor;
import software.bernie.geckolib3.geo.exception.GeoModelException;
import software.bernie.geckolib3.geo.raw.pojo.Converter;
import software.bernie.geckolib3.geo.raw.pojo.RawGeoModel;
import software.bernie.geckolib3.geo.raw.tree.RawGeometryTree;
import software.bernie.geckolib3.geo.render.GeoBuilder;
import software.bernie.geckolib3.geo.render.built.GeoBone;
import software.bernie.geckolib3.geo.render.built.GeoModel;
import software.bernie.geckolib3.model.AnimatedGeoModel;

/**
 * <b>把 26.1 的 {@code modelId → 真实 geo 模型} 语义接到 SauriaLib</b>。
 *
 * <p>26.1 用内嵌 GeckoLib3 的 {@code GeoModel} 按 {@code ProfileData.modelId}
 * 动态换骨骼模型；1.12.2 侧这里用 SauriaLib（GeckoLib 3 的 Cleanroom 分叉）
 * 的 {@link AnimatedGeoModel}，三个 ResourceLocation 全部来自
 * {@link MaidModelCatalog}，也就是上游默认皮肤包转换后的真实资源。
 *
 * <p><b>下载包的几何</b>：{@link DynamicGeoStore} 里存的是 ZIP 中
 * {@code models/entity/*.json} 的字节。GeckoLib 默认只会用
 * {@code IResourceManager} 读磁盘资源，因此这里覆写
 * {@link #getModel(ResourceLocation)}：命中内存仓库时自己走
 * {@code Converter → RawGeometryTree → GeoBuilder} 三步解析，
 * 与 SauriaLib 对磁盘 geo 的处理完全同一条路径，只是数据源换成字节数组。
 */
public final class MaidGeoModel extends AnimatedGeoModel<EntityMaid> {

    /** 下载包的几何解析失败时，回落到内置模型，避免一帧一个异常。 */
    private static final java.util.Set<String> BROKEN_GEO =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * 构建期已验证真实存在的兜底资源（winefox）。渲染热路径上任何一次查表失败
     * 都必须拿到这套资源，而不是 null —— null 贴图就是玩家看到的紫色棋盘。
     */
    private static final ResourceLocation FALLBACK_TEX =
            new ResourceLocation("geckolib", "textures/entity/winefox.png");
    private static final ResourceLocation FALLBACK_GEO =
            new ResourceLocation("geckolib", "geo/winefox.json");
    private static final ResourceLocation FALLBACK_ANIM =
            new ResourceLocation("geckolib", "animations/winefox.json");
    static final ResourceLocation COMMON_ANIM =
            new ResourceLocation("touhou_little_maid", "animations/maid_common.json");

    static Animation commonClip(String name) {
        var file = software.bernie.geckolib3.resource.GeckoLibCache.getInstance()
                .getAnimations().get(COMMON_ANIM);
        return file == null ? null : file.getAnimation(name);
    }

    @Override
    public ResourceLocation getModelLocation(EntityMaid maid) {
        MaidModelCatalog.Def d = MaidModelCatalog.get().findOrDefault(maid.getModelId());
        return d == null ? FALLBACK_GEO : d.geo();
    }

    @Override
    public ResourceLocation getTextureLocation(EntityMaid maid) {
        MaidModelCatalog.Def d = MaidModelCatalog.get().findOrDefault(maid.getModelId());
        return d == null ? FALLBACK_TEX : d.texture();
    }

    @Override
    public ResourceLocation getAnimationFileLocation(EntityMaid maid) {
        MaidModelCatalog.Def d = MaidModelCatalog.get().findOrDefault(maid.getModelId());
        if (d == null) return FALLBACK_ANIM;
        // 下载包通常不带 GeckoLib 动画文件；返回内置默认动画，
        // 骨骼名对不上时只是没有动作，不会崩，也不会让女仆变成「滑行人偶」。
        ResourceLocation anim = d.animation() != null ? d.animation() : MaidModelCatalog.get().defaultAnimation();
        return anim != null ? anim : FALLBACK_ANIM;
    }

    /**
     * <b>每帧姿态入口</b>（v99：按模型的脚本列表驱动）。
     *
     * <p>GeckoLib 会先在这一步里把骨骼复位到初始快照、再按动画文件求值；
     * 对 {@code is_gecko:false} 的 SIMPLE_BEDROCK 模型（234 个内置皮肤里
     * 207 个是这一类）没有 GeckoLib 动画文件，姿态由上游
     * {@code animation/maid/default/**.js} 那套脚本驱动。v98 把它们全部丢弃，
     * 只留一个硬编码了十余根骨骼的 {@link BedrockPose}；v99 起改由
     * {@link BedrockAnimation} 按<b>每个模型自己的脚本列表</b>逐条求值。
     *
     * <p>注意：这里必须拿到「本次真正要渲染的那个 GeoModel」——
     * {@code IGeoRenderer#render} 直接遍历它的 topLevelBones，改别的骨骼
     * 等于改到上一个模型的骨头上。
     */
    @Override
    @SuppressWarnings("rawtypes")
    public void setLivingAnimations(EntityMaid maid, Integer uniqueID,
                                    software.bernie.geckolib3.core.event.predicate.AnimationEvent event) {
        MaidModelCatalog.Def d = MaidModelCatalog.get().findOrDefault(maid.getModelId());
        maid.refreshAnimationModel(d);
        float partial = event == null ? 0.0F : event.getPartialTick();
        updateMolangContext(maid, partial);
        super.setLivingAnimations(maid, uniqueID, event);
        try {
            if (d == null || !d.isBedrock()) return;
            GeoModel geo = getModel(getModelLocation(maid));
            BedrockAnimation.apply(geo, maid, partial, MaidModelCatalog.get().scriptsFor(d));
        } catch (Throwable t) {
            // 姿态算错绝不能连累渲染线程：吞掉，模型退化成静态姿势
            if (POSE_FAILED.add(maid.getModelId())) {
                TouhouLittleMaid.LOGGER.warn("[TLM/bedrock] 姿态计算失败，模型 {} 退化为静态: {}",
                        maid.getModelId(), t.toString());
            }
        }
    }

    /** 姿态异常只记一次，避免每帧刷日志。 */
    /** r43：换包/重载后清空姿态失败去重集合与注册失败标记，让新包有机会重新求值。 */
    public static void clearPoseFailureCache() {
        POSE_FAILED.clear();
        REGISTER_FAILED.set(false);
    }

    private static final java.util.Set<String> POSE_FAILED =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * <b>几何加载（v93 重写，这是「模型加载不出来」的关键修复）</b>。
     *
     * <p>v92 及之前这里只处理「内存仓库里的下载模型」，其余一律
     * {@code super.getModel(location)}。而 SauriaLib 的
     * {@code GeoModelProvider#getModel} <b>只查 {@code GeckoLibCache}</b> ——
     * 那张表是 GeckoLib 启动时自己扫 {@code assets/<ns>/geo/**.json} 填的，
     * <b>不会扫 {@code assets/<ns>/models/entity/**.json}</b>。
     * 于是上游那 207 个 SIMPLE_BEDROCK 模型（路径全在 {@code models/entity/} 下）
     * 一查就是 {@code GeoModelException: Could not find model}，
     * 渲染器兜底退化成旧的 12 方块模型 —— 玩家看到的就是「模型根本没支持」。
     *
     * <p>现在统一成三条来源，全部走同一套 {@code Converter → RawGeometryTree →
     * GeoBuilder}（也就是 SauriaLib 自己解析磁盘 geo 的那条链路，只是数据源换了）：
     * <ol>
     *   <li>{@link DynamicGeoStore}（下载包，字节在内存）→ 解析；</li>
     *   <li>类路径资源（内置 234 个模型）→ 用 {@code ResourceManager} 读字节再解析；</li>
     *   <li>都拿不到/解析失败 → 回落内置 GeckoLib 几何，绝不抛异常给渲染线程。</li>
     * </ol>
     */
    @Override
    public GeoModel getModel(ResourceLocation location) {
        if (location == null) {
            // v99：以前每帧都重新解析一次内置 geo（LayerMaidEquipment 热路径），
            // 现在缓存起来，且同样要走骨骼注册。
            GeoModel fallback = nullModelFallback;
            if (fallback == null) {
                fallback = builtinGeoModel(null);
                if (fallback != null) nullModelFallback = fallback;
            }
            return registerBones(fallback);
        }
        GeoModel cached = MODEL_CACHE.get(location.toString());
        if (cached != null) return registerBones(cached);

        DynamicGeoStore store = DynamicGeoStore.get();
        byte[] bytes = store.bytesOf(location);
        // v201：来自 DynamicGeoStore 的是下载包（legacy/bedrock 原语义），需要旋转补偿；
        //   readResourceText 的是内置 per-face 模型（构建期已按 SauriaLib 语义调好），
        //   实测补偿会破坏内置皮肤（marisa 双臂错乱），绝不能补偿。
        boolean isDynamic = bytes != null;
        String json = isDynamic ? new String(bytes, java.nio.charset.StandardCharsets.UTF_8)
                : readResourceText(location);
        if (json == null) {
            if (BROKEN_GEO.add(location.toString())) {
                TouhouLittleMaid.LOGGER.warn("[TLM/gecko] 找不到几何资源 {}，回落内置模型", location);
            }
            return registerBones(cachedFallback(location));
        }
        try {
            // 幂等净化：内置模型在构建期已处理过，下载包在注册时处理过，
            // 这里再走一遍只为兜住「有人手工往 assets 里塞了原始 geo」的情况。
            if (!isDynamic) {
                json = new String(GeoCompat.adapt(json.getBytes(java.nio.charset.StandardCharsets.UTF_8), false),
                        java.nio.charset.StandardCharsets.UTF_8);
            }
            // build204：撤销 build203 的旋转补偿。
            //   依据真实字节码复核：SauriaLib/GeckoLib 的 geo 格式本身就是 Bedrock
            //   语义（内置 geckolib 模型 pivot=[0,25,0] 原样渲染正常即铁证），
            //   上游 simplebedrockmodel 的 convertRotation 也只做度→弧度、不取负。
            //   build203 的「X/Z 取负补偿」建立在错误的坐标推导上，且 elaina 有 273
            //   个带 rotation 的骨骼，补偿会把它们全部转错 —— 正是用户看到的
            //   「一堆图形错误」。rotation/pivot 一律原样透传，绝不补偿。
            RawGeoModel raw = Converter.fromJsonString(json);
            RawGeometryTree tree = RawGeometryTree.parseHierarchy(raw, location);
            GeoModel model = new GeoBuilder().constructGeoModel(tree);
            MODEL_CACHE.put(location.toString(), model);
            return registerBones(model);
        } catch (Exception e) {
            if (BROKEN_GEO.add(location.toString())) {
                TouhouLittleMaid.LOGGER.warn("[TLM/gecko] 几何解析失败，回落内置模型 {}: {}",
                        location, e.toString());
            }
            return registerBones(cachedFallback(location));
        }
    }

    /**
     * r19：坏几何的兜底模型只构建一次并写进 {@link #MODEL_CACHE}。
     *
     * <p>旧实现每次调用都重新读磁盘 / 重新解析内置默认几何并返回新的 GeoModel；
     * 下载包里只要有一个坏模型，渲染热路径就会每帧全量解析 + 重建骨骼快照。
     */
    private GeoModel cachedFallback(ResourceLocation failed) {
        GeoModel fallback = builtinGeoModel(failed);
        if (fallback != null) MODEL_CACHE.put(failed.toString(), fallback);
        return fallback;
    }

    /**
     * build211：加载<b>棋盘</b>方块几何（{@code models/bedrock/block/*.json}）。
     *
     * <p>与女仆模型走同一条解析链，但有两处必须分开：
     * <ul>
     *   <li>几何适配换成 {@code GeoCompat.adaptBoard}（up/down 面对调）；</li>
     *   <li><b>不调 {@code registerBones}</b> —— 那是给动画控制器注册骨骼用的，
     *       棋盘没有动画，塞进女仆的 {@code animationProcessor} 只会让
     *       {@code modelRendererList} 混进无关骨骼。</li>
     * </ul>
     */
    GeoModel getBoardModel(ResourceLocation location) {
        String key = "board:" + location;
        GeoModel cached = BOARD_CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        String json = readResourceText(location);
        if (json == null) {
            if (BROKEN_GEO.add(key)) {
                TouhouLittleMaid.LOGGER.warn("[TLM/gecko] 找不到棋盘几何 {}，该方块不渲染", location);
            }
            return null;
        }
        try {
            json = new String(GeoCompat.adaptBoard(json.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                    java.nio.charset.StandardCharsets.UTF_8);
            RawGeoModel raw = Converter.fromJsonString(json);
            RawGeometryTree tree = RawGeometryTree.parseHierarchy(raw, location);
            GeoModel model = new GeoBuilder().constructGeoModel(tree);
            BOARD_CACHE.put(key, model);
            return model;
        } catch (Exception e) {
            if (BROKEN_GEO.add(key)) {
                TouhouLittleMaid.LOGGER.warn("[TLM/gecko] 棋盘几何解析失败 {}: {}", location, e.toString());
            }
            return null;
        }
    }

    /**
     * <b>v99 核心修复：「女仆没动画」的直接根因</b>。
     *
     * <p>SauriaLib 只在 {@code AnimatedGeoModel#getModel} 里做这件事：
     * <pre>{@code
     * if (model != currentModel) {
     *     animationProcessor.clearModelRendererList();
     *     for (GeoBone bone : model.topLevelBones) registerBone(bone);
     *     currentModel = model;
     * }
     * }</pre>
     * 而 {@code AnimatedGeoModel#setLivingAnimations} 只有
     * {@code !modelRendererList.isEmpty()} 时才会调用 {@code tickAnimation}。
     *
     * <p>v98 覆写了 {@link #getModel(ResourceLocation)} 却从不调用
     * {@code super.getModel()}，于是 {@code modelRendererList} 永远是空的，
     * 所有 GeckoLib 动画控制器（{@code EntityMaid#poseController}）从未被驱动
     * —— 这就是「女仆到现在也没有动画」的真正原因，和姿态公式、动画文件都无关。
     *
     * <p>这里不能改成 {@code super.getModel(location)}（它会去 GeckoLibCache 查
     * {@code assets/<ns>/geo/}，而 207 个 Bedrock 模型在 {@code models/entity/} 下，
     * 查不到会抛 {@link GeoModelException}），因此按上游逻辑原样复现注册过程。
     * 只在「模型对象变了」时重新注册，与 SauriaLib 原生行为一致。
     */
    private GeoModel registerBones(GeoModel model) {
        if (model == null || model == registeredModel) return model;
        try {
            AnimationProcessor<?> processor = getAnimationProcessor();
            if (processor != null) {
                // 骨骼刚解析完、还没被任何动画改过，此时捕获的初始变换最干净
                BedrockAnimation.captureInitial(model);
                processor.clearModelRendererList();
                if (model.topLevelBones != null) {
                    for (GeoBone bone : model.topLevelBones) registerBone(bone);
                }
                registeredModel = model;
            }
        } catch (Throwable t) {
            if (REGISTER_FAILED.compareAndSet(false, true)) {
                TouhouLittleMaid.LOGGER.warn("[TLM/gecko] 骨骼注册失败，动画可能无法驱动: {}", t.toString());
            }
        }
        return model;
    }

    /**
     * v99：动画名兜底。上游 27 个 GeckoLib 动画文件并不是每份都含全部动画名，
     * 万一 {@code poseController} 挑了一个不存在的名字，这里回退到 idle，
     * 避免 {@code AnimationController} 拿着空壳 Animation 跑。
     */
    @Override
    public Animation getAnimation(String name, IAnimatable animatable) {
        if (animatable instanceof EntityMaid maid) {
            var clips = MaidModelCatalog.get().runtimeClips(maid.getModelId());
            if (clips != null) {
                Animation clip = clips.get(name);
                if (clip != null) return clip;
                Animation common = commonClip(name);
                if (common != null) return common;
                Animation idle = clips.get("idle");
                return idle != null ? idle : commonClip("idle");
            }
        }
        try {
            Animation found = super.getAnimation(name, animatable);
            if (found != null) return found;
        } catch (Throwable ignored) {
            // 模型专属文件缺片段时继续查公共动作库。
        }
        Animation common = commonClip(name);
        if (common != null) return common;
        try {
            return super.getAnimation("idle", animatable);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 为公共动作库提供每只女仆独立的运行时表达式，避免多实体共享 Molang 状态串味。 */
    private static void updateMolangContext(EntityMaid maid, float partial) {
        var cache = software.bernie.geckolib3.resource.GeckoLibCache.getInstance();
        if (cache == null || cache.parser == null) return;
        float bodyYaw = maid.prevRenderYawOffset + partial
                * net.minecraft.util.math.MathHelper.wrapDegrees(maid.renderYawOffset - maid.prevRenderYawOffset);
        float headYaw = maid.prevRotationYawHead + partial
                * net.minecraft.util.math.MathHelper.wrapDegrees(maid.rotationYawHead - maid.prevRotationYawHead);
        float pitch = maid.prevRotationPitch + partial * (maid.rotationPitch - maid.prevRotationPitch);
        float yawOffset = net.minecraft.util.math.MathHelper.wrapDegrees(headYaw - bodyYaw);
        var parser = cache.parser;
        // r19：对齐上游 YSMBinding / QueryBinding —— 两者都绑定到 EntityModelData：
        //   headPitch = -xRot（负号：向上为正），netHeadYaw = -(头相对躯干偏航)。
        // 旧实现直接塞 +pitch / +yawOffset，且 query.head_x/y_rotation 轴也颠倒了
        // （上游 head_x_rotation=netHeadYaw、head_y_rotation=headPitch），28 个内置
        // GECKO 动画里的头发/裙摆/身体随视线运动全部反相或错轴。
        parser.setValue("ysm.head_yaw", -yawOffset);
        parser.setValue("ysm.head_pitch", -pitch);
        parser.setValue("variable.tlm_mainhand_is_bow", maid.getHeldItemMainhand().getItem() == net.minecraft.init.Items.BOW ? 1 : 0);
        parser.setValue("ysm.has_mainhand", maid.getHeldItemMainhand().isEmpty() ? 0 : 1);
        parser.setValue("ysm.has_offhand", maid.getHeldItemOffhand().isEmpty() ? 0 : 1);
        parser.setValue("ysm.has_helmet", maid.getItemStackFromSlot(net.minecraft.inventory.EntityEquipmentSlot.HEAD).isEmpty() ? 0 : 1);
        parser.setValue("ysm.has_elytra", maid.getItemStackFromSlot(net.minecraft.inventory.EntityEquipmentSlot.CHEST).getItem() == net.minecraft.init.Items.ELYTRA ? 1 : 0);
        parser.setValue("ysm.is_close_eyes", BedrockPose.isBlinking(maid.ticksExisted + partial, maid.getEntityId(), maid.isInBed()) ? 1 : 0);
        parser.setValue("ysm.food_level", maid.getHunger());
        parser.setValue("ysm.first_person_mod_hide", 0);
        // r19：对齐上游 MoveInputVariable —— 输入向量由「上一 tick 位移」相对当前朝向
        // 投影得到。旧实现读 moveForward/moveStrafing：那是服务端 AI 写入、不参与同步的
        // 字段，客户端渲染时恒为 0，动画里按 input_vertical（前进/后退）区分的分支永不触发。
        double moveX = maid.posX - maid.prevPosX;
        double moveZ = maid.posZ - maid.prevPosZ;
        double inputVertical = 0.0D;
        double inputHorizontal = 0.0D;
        if (moveX * moveX + moveZ * moveZ >= 1.0E-8D) {
            double moveAngle = Math.toDegrees(Math.atan2(moveZ, moveX));
            double entityYaw = 90.0D - net.minecraft.util.math.MathHelper.wrapDegrees(-headYaw);
            double relative = net.minecraft.util.math.MathHelper.wrapDegrees((float) (moveAngle - entityYaw));
            inputVertical = Math.cos(Math.toRadians(relative));
            inputHorizontal = Math.sin(Math.toRadians(relative));
        }
        parser.setValue("ysm.input_vertical", inputVertical);
        parser.setValue("ysm.input_horizontal", inputHorizontal);
        parser.setValue("query.is_jumping", maid.onGround ? 0 : 1);
        parser.setValue("query.life_time", (maid.ticksExisted + partial) / 20F);
        parser.setValue("query.vertical_speed", 20 * (maid.posY - maid.prevPosY));
        parser.setValue("query.head_x_rotation", -yawOffset);
        parser.setValue("query.head_y_rotation", -pitch);
        parser.setValue("query.body_y_rotation", bodyYaw);
    }

    /** 从类路径资源读 geo 文本；不存在返回 {@code null}（不抛异常）。 */
    private static String readResourceText(ResourceLocation location) {
        try {
            var res = net.minecraft.client.Minecraft.getMinecraft()
                    .getResourceManager().getResource(location);
            try (var in = res.getInputStream()) {
                return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            return null;
        }
    }

    /** 解析内置默认 geo 作为任何坏几何的兜底；{@code failed} 用于避免自引用死循环。 */
    private GeoModel builtinGeoModel(ResourceLocation failed) {
        ResourceLocation builtin = MaidModelCatalog.get().defaultGeo();
        if (builtin == null || builtin.equals(failed)) return null;
        GeoModel cached = nullModelFallback;
        if (cached != null) return cached;
        try {
            String json = readResourceText(builtin);
            if (json == null) return null;
            RawGeoModel raw = Converter.fromJsonString(json);
            RawGeometryTree tree = RawGeometryTree.parseHierarchy(raw, builtin);
            GeoModel model = new GeoBuilder().constructGeoModel(tree);
            nullModelFallback = model;
            return model;
        } catch (Exception e) {
            return null;
        }
    }

    /** 解析结果的进程内缓存：GeckoLib 自己的缓存只覆盖 {@code geo/} 目录，不能指望。 */
    private static final java.util.Map<String, GeoModel> MODEL_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** build211：棋盘几何单独一份缓存（不注册骨骼，见 {@link #getBoardModel}）。 */
    private static final java.util.Map<String, GeoModel> BOARD_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** 已经把骨骼注册进 {@code AnimationProcessor} 的那个 GeoModel（避免每帧重复注册）。 */
    private volatile GeoModel registeredModel;
    /** {@code getModel(null)} 的兜底几何缓存（v99：以前每帧重新解析一次）。 */
    private volatile GeoModel nullModelFallback;
    /** 骨骼注册异常只记一次。 */
    private static final java.util.concurrent.atomic.AtomicBoolean REGISTER_FAILED =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    /**
     * 换肤包热加载时清缓存 —— 否则 {@code tlm_dynamic:*} 路径还是旧的几何。
     *
     * <p>只清「动态命名空间」的条目：内置模型是 jar 里的静态资源，
     * 每次 refresh 都重新解析 234 个模型纯属浪费。
     */
    public static void clearDynamicCache() {
        MODEL_CACHE.keySet().removeIf(k -> k.startsWith(DynamicGeoStore.NAMESPACE + ":"));
        BROKEN_GEO.removeIf(k -> k.startsWith(DynamicGeoStore.NAMESPACE + ":"));
    }
}
