package com.github.tartaricacid.touhoulittlemaid.skin;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * <b>内置默认模型包（Common 侧）</b> —— 对齐 26.1.2 的
 * {@code CommonDefaultPack.initCommonDefaultPack()}。
 *
 * <p>上游把默认女仆模型包内嵌在 jar 里，由 Common 层在<b>服务端与客户端
 * 都执行</b>的初始化阶段注册，因此专用服务端也能校验 modelId、换肤页
 * 热加载后默认包不会被清掉。1.12.2 侧之前把这件事只放进了
 * {@code ClientProxy.preInit}（纯客户端），导致两个真实缺陷：
 * <ol>
 *   <li>专用服务端 {@code isValidModelId} 拒绝全部 {@code geckolib:*} 模型，
 *       换肤包 / {@code /tlm skin set} 静默失败；</li>
 *   <li>{@link SkinPackRegistry#reload} 会清空注册表，客户端注入的 27 个
 *       内置模型在 {@code /tlm skin refresh} 或服务端下发 URL 后全部消失，
 *       换肤页重新变空。</li>
 * </ol>
 *
 * <p>本类<b>零 MC 依赖</b>：只读 jar 内 {@code assets/touhou_little_maid/
 * maid_models.json}（由 {@code tools/convert_gecko_pack.py} 从上游默认包生成），
 * 产出只有 modelId 的 {@link SkinPack}（贴图字节留空，服务端不需要 PNG；
 * 客户端在 {@code ClientProxy} 里再把真实 PNG 补进注册表）。
 * 这样服务端与客户端拿到的是同一份 id 清单，校验口径一致。
 */
public final class BuiltinModelPack {

    /** 与 SkinPackRegistry.DEFAULT_PACK、MaidModelCatalog.registerBuiltin 保持一致。 */
    public static final String PACK_ID = "touhou_little_maid-1.0.0";

    private static final String RESOURCE =
            "/assets/touhou_little_maid/maid_models.json";

    /** 资源缺失时的兜底（与索引首个模型一致，保证永远有一个可渲染的 id）。 */
    private static final String FALLBACK_DEFAULT_ID = "geckolib:winefox";

    /** 缓存默认模型 id：读一次 jar 资源即可，服务端/客户端通用。 */
    private static volatile String defaultId;

    private BuiltinModelPack() {}

    /**
     * 内置目录里的第一个真实模型 id。
     *
     * <p><b>v93 起</b>内置目录由 {@code tools/convert_bedrock_packs.py} 扩展到
     * 234 个模型（27 GeckoLib + 207 SIMPLE_BEDROCK，后者由
     * {@code client/BedrockPose} 提供程序化姿态），因此「可渲染 id」不再局限于
     * {@code geckolib:*} —— 上游的 {@code touhou_little_maid:hakurei_reimu}
     * 这类老 id 现在也能正常显示。
     *
     * <p><b>注意</b>：不修改 {@code ProfileData26.DEFAULT_MODEL_ID} —— 那是
     * 对齐 26.1 ProfileData 的语义默认值，领域层测试断言了它；这里只在
     * 实体层做「渲染可用 id」的规整。
     */
    public static String defaultId() {
        String cached = defaultId;
        if (cached != null) return cached;
        SkinPack pack = load();
        String id = (pack != null && !pack.models().isEmpty())
                ? pack.models().get(0).modelId() : FALLBACK_DEFAULT_ID;
        defaultId = id;
        return id;
    }

    /**
     * 读 jar 资源生成内置包；读取/解析失败时返回 {@code null}（只记日志由调用方处理，
     * 绝不抛异常阻断启动）。用 {@link Class#getResourceAsStream} 而非
     * {@code Minecraft.getMinecraft().getResourceManager()}，保证服务端可加载。
     */
    public static SkinPack load() {
        try (InputStream in = BuiltinModelPack.class.getResourceAsStream(RESOURCE)) {
            if (in == null) return null;
            String text = readAll(in);
            JsonObject root = JsonParser.parseString(text).getAsJsonObject();
            if (!root.has("models") || !root.get("models").isJsonArray()) return null;
            List<SkinPack.SkinEntry> entries = new ArrayList<>();
            for (JsonElement el : root.getAsJsonArray("models")) {
                JsonObject o = el.getAsJsonObject();
                if (!o.has("model_id") || o.get("model_id").isJsonNull()) continue;
                String id = o.get("model_id").getAsString();
                if (id.isBlank()) continue;
                // 服务端只需要 id 用于校验/列举；贴图字节由客户端补。
                entries.add(new SkinPack.SkinEntry(id, id, new byte[0]));
            }
            if (entries.isEmpty()) return null;
            return new SkinPack(
                    PACK_ID,
                    "内置默认模型包 (GeckoLib)",
                    List.of("TartaricAcid", "模型包贡献者"),
                    List.of("来自 TouhouLittleMaid 26.1.2 内置默认皮肤包"),
                    "1.0.0", "2026-11-08",
                    "CC BY-NC-SA 4.0 (美术) / MIT (代码)",
                    entries);
        } catch (Exception ex) {
            return null;
        }
    }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
}
