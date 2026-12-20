package com.github.tartaricacid.touhoulittlemaid.skin;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * <b>一个已加载的皮肤包</b> —— 对齐 26.1
 * {@code client/resource/pojo/CustomModelPack} + {@code MaidModelInfo}。
 *
 * <p><b>两代格式并存</b>：
 * <ul>
 *   <li><b>上游 26.1 格式</b>（{@code tlm_custom_pack/} 里下载来的真实包）：
 *       {@code assets/<domain>/maid_model.json} + Bedrock {@code .geo.json} 几何 +
 *       {@code textures/entity/*.png}。{@link SkinEntry#geometryJson()} 保留几何字节，
 *       客户端由 {@code DynamicGeoStore} 直接喂给 SauriaLib（GeckoLib 3），
 *       因此<b>骨骼模型是原样渲染的</b>，不是「只换一张贴图」。</li>
 *   <li><b>工程早期的自制格式</b>（根目录 {@code pack.json} + 一张贴图）：
 *       没有几何，渲染时沿用内置模型。保留读取只为兼容旧测试与内置包。</li>
 * </ul>
 * 共同保留的<b>玩法语义</b>：一个包可含多个皮肤、每个皮肤有稳定
 * {@code model_id}、玩家按 id 切换、包可热加载/卸载。
 *
 * <p>合规：对齐工程内 {@code ModelPackMeta} 的约定，{@code license} 必须保留，
 * 不允许静默丢弃署名信息（上游 {@code DownloadInfo.license} 默认
 * {@code "All Right Reserved"}）。
 */
public record SkinPack(
        String packId,
        String packName,
        List<String> author,
        List<String> description,
        String version,
        String date,
        String license,
        List<SkinEntry> models,
        String assetPrefix) {

    public SkinPack {
        if (packId == null || packId.isBlank())
            throw new IllegalArgumentException("pack id 不能为空");
        packName = (packName == null || packName.isBlank()) ? packId : packName;
        author = author == null ? List.of() : List.copyOf(author);
        description = description == null ? List.of() : List.copyOf(description);
        version = version == null ? "" : version;
        date = date == null ? "" : date;
        license = (license == null || license.isBlank()) ? "All Right Reserved" : license;
        models = models == null ? List.of() : List.copyOf(models);
        // 上游包 = assets/<domain>/；旧自制包没有资源前缀，几何沿用内置模型
        assetPrefix = assetPrefix == null ? "" : assetPrefix;
    }

    /** 兼容旧调用点（无资源前缀）。 */
    public SkinPack(String packId, String packName, List<String> author, List<String> description,
                    String version, String date, String license, List<SkinEntry> models) {
        this(packId, packName, author, description, version, date, license, models, "");
    }

    public int skinCount() { return models.size(); }

    /**
     * 26.1 {@code MaidModelInfo#isGeckoModel()} 的两条模型渲染路径。
     *
     * <p>上游 {@code MaidPackLoader#loadMaidElement} 按 {@code is_gecko} 分流：
     * {@code true} 走 {@code GeckoContainer}（GeckoLib 骨骼 + .animation.json），
     * {@code false}（<b>字段缺省时的默认值</b>）走
     * {@code CustomPackBedrockModelParser → EntityMaidModel}（SIMPLE_BEDROCK），
     * 动画由一组固定的 {@code animation/maid/default/**.js} Molang 脚本驱动。
     *
     * <p>绝大多数第三方模型包（含用户实机里的 {@code dbe_virtuareal_model}、
     * {@code genshin_impact_models}）都<b>不写 is_gecko</b>，因此是 BEDROCK。
     * 移植到 1.12.2 时曾把两类模型一律当 GECKO 硬塞进 SauriaLib，
     * 导致 legacy 几何里的 cube 级 pivot/rotation 被错误展开成巨大扇形面片
     * （实机截图里挡住状态栏的橙红弧形）。这里把类型显式带回来，
     * 让渲染侧按类型选择几何适配策略。
     */
    public enum ModelKind { GECKO, BEDROCK }

    /** 保留清单顺序。GECKO 保存 JSON，BEDROCK 只保留注册脚本名，不执行外部代码。 */
    public record AnimationSource(String id, String json) {}

    /** 一个可切换的皮肤条目。 */
    public record SkinEntry(String modelId, String name, byte[] texturePng,
                            byte[] geometryJson, float scale, String description,
                            ModelKind kind, List<AnimationSource> animations,
                            boolean showBackpack, boolean showCustomHead, float itemScale) {

        public SkinEntry(String modelId, String name, byte[] texturePng, byte[] geometryJson,
                         float scale, String description, ModelKind kind, List<AnimationSource> animations,
                         boolean showBackpack, boolean showCustomHead) {
            this(modelId, name, texturePng, geometryJson, scale, description, kind, animations,
                    showBackpack, showCustomHead, 1.0F);
        }

        public SkinEntry(String modelId, String name, byte[] texturePng, byte[] geometryJson,
                         float scale, String description, ModelKind kind) {
            this(modelId, name, texturePng, geometryJson, scale, description, kind, List.of(), true, true);
        }

        public SkinEntry {
            animations = List.copyOf(animations);
            if (modelId == null || modelId.isBlank())
                throw new IllegalArgumentException("model_id 不能为空");
            texturePng = texturePng == null ? new byte[0] : texturePng.clone();
            geometryJson = geometryJson == null ? new byte[0] : geometryJson.clone();
            if (!Float.isFinite(scale) || scale <= 0.0F) scale = 1.0F;
            if (!Float.isFinite(itemScale) || itemScale <= 0.0F) itemScale = 1.0F;
            description = description == null ? "" : description;
            // 26.1 的 is_gecko 缺省为 false，缺省即 BEDROCK（SIMPLE_BEDROCK）
            kind = kind == null ? ModelKind.BEDROCK : kind;
        }

        /** 兼容旧调用点：只有贴图的皮肤（内置 12 方块模型 / 自制 pack.json）。 */
        public SkinEntry(String modelId, String name, byte[] texturePng) {
            this(modelId, name, texturePng, null, 1.0F, "", ModelKind.BEDROCK);
        }

        /**
         * 读 PNG 的真实像素尺寸，读不到返回 {@code null}。
         *
         * <p>用途只有一个：第三方包的 {@code description.texture_width/height}
         * 经常与贴图实际尺寸不符（漏写、写默认 64、或从别的模型复制），
         * 一旦 UV 超出声明尺寸，采样就会整体落到贴图的空白区 —— 实机表现
         * 就是「整只女仆发白、但帽檐袖口还有点颜色」。详见
         * {@code GeoCompat#applyActualTextureSize}。
         */
        public int[] textureSize() {
            if (texturePng.length == 0) return null;
            try (java.io.ByteArrayInputStream in =
                         new java.io.ByteArrayInputStream(texturePng)) {
                java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(in);
                if (img == null || img.getWidth() <= 0 || img.getHeight() <= 0) return null;
                return new int[]{img.getWidth(), img.getHeight()};
            } catch (Throwable ignored) {
                // 精简 JRE 没有 ImageIO / AWT：静默跳过，退回声明尺寸
                return null;
            }
        }

        /** 旧六参构造：按 26.1 缺省规则视为 BEDROCK。 */
        public SkinEntry(String modelId, String name, byte[] texturePng,
                         byte[] geometryJson, float scale, String description) {
            this(modelId, name, texturePng, geometryJson, scale, description, ModelKind.BEDROCK);
        }

        public boolean isGecko() { return kind == ModelKind.GECKO; }

        /** 是否有可用的贴图字节；没有贴图的条目只能沿用内置贴图。 */
        public boolean hasTexture() { return texturePng.length > 0; }

        @Override public byte[] texturePng() { return texturePng.clone(); }

        @Override public byte[] geometryJson() { return geometryJson.clone(); }

        /** 是否带 Bedrock 几何（上游 geo 模型包）；没有则用内置模型几何 + 本条目的贴图。 */
        public boolean hasGeometry() { return geometryJson.length > 0; }

        /** byte[] 需要按内容比较，否则 record 自动 equals 会按引用判等。 */
        @Override
        public boolean equals(Object o) {
            return o instanceof SkinEntry e
                    && modelId.equals(e.modelId)
                    && name.equals(e.name)
                    && Float.compare(scale, e.scale) == 0
                    && Float.compare(itemScale, e.itemScale) == 0
                    && description.equals(e.description)
                    && kind == e.kind
                    && showBackpack == e.showBackpack && showCustomHead == e.showCustomHead
                    && animations.equals(e.animations)
                    && Arrays.equals(texturePng, e.texturePng)
                    && Arrays.equals(geometryJson, e.geometryJson);
        }

        @Override
        public int hashCode() {
            int h = modelId.hashCode() * 31 + name.hashCode();
            h = h * 31 + Arrays.hashCode(texturePng);
            h = h * 31 + Arrays.hashCode(geometryJson);
            h = h * 31 + Float.floatToIntBits(scale);
            h = h * 31 + description.hashCode();
            return java.util.Objects.hash(h, kind, animations, showBackpack, showCustomHead, itemScale);
        }
    }

    /** 供 GUI / 命令展示的紧凑信息。 */
    public Map<String, String> summary() {
        return Map.of(
                "packId", packId,
                "packName", packName,
                "version", version,
                "license", license,
                "skins", Integer.toString(skinCount()));
    }
}
