package com.github.tartaricacid.touhoulittlemaid.skin;

import com.github.tartaricacid.touhoulittlemaid.domain.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * <b>皮肤包读取器</b> —— 对齐 26.1
 * {@code CustomPackLoader.readModelFromZipFile} / {@code CustomPackReader}
 * + {@code PackLoaderHelper.loadPack} + {@code ZipFileCheck.isZipFile}。
 *
 * <p><b>支持两种包格式</b>：
 * <ol>
 *   <li><b>上游 26.1 格式（下载来的真实包）</b>：
 *       {@code assets/<domain>/maid_model.json} + {@code models/entity/*.json}
 *       + {@code textures/entity/*.png} + {@code lang/*.lang}。
 *       这是 {@code info.json} 里 169 个资源包的统一结构，
 *       {@code model/texture} 缺省时按 {@code model_id} 推导（与
 *       {@code MaidModelInfo.decorate()} 完全一致）。</li>
 *   <li><b>工程早期的自制格式</b>：根目录 {@code pack.json} + 一张贴图，
 *       没有几何。保留读取是为了不让已有测试/内置包失效。</li>
 * </ol>
 *
 * <p>ZIP 与文件夹走完全相同的逻辑：都先收敛成 {@code Map<资源路径, byte[]>}。
 */
public final class SkinPackReader {

    /** 旧自制清单。 */
    public static final String MANIFEST = "pack.json";
    /** 上游 26.1 每个 domain 的清单文件名（{@code MaidModels.getJsonFileName()}）。 */
    public static final String UPSTREAM_MANIFEST = "maid_model.json";

    private static final byte[] PNG_MAGIC = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
    private static final Pattern MODEL_ID = Pattern.compile("[a-z0-9_.:/-]+");
    /** {@code assets/<domain>/maid_model.json}。 */
    private static final Pattern DOMAIN_MANIFEST =
            Pattern.compile("^assets/([\\w.\\-]+)/" + UPSTREAM_MANIFEST + "$");

    private SkinPackReader() {}

    /** 对齐 {@code ZipFileCheck.isZipFile}：能打开且至少含一个条目即视为完整 ZIP。 */
    public static boolean isZipFile(Path file) {
        if (!Files.isRegularFile(file)) return false;
        try (ZipFile zip = new ZipFile(file.toFile())) {
            return zip.size() > 0;
        } catch (IOException e) {
            return false;
        }
    }

    public static SkinPack read(Path root) throws IOException {
        return Files.isDirectory(root) ? readFolder(root) : readZip(root);
    }

    public static SkinPack readZip(Path zipPath) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipFile zip = new ZipFile(zipPath.toFile())) {
            var it = zip.entries();
            while (it.hasMoreElements()) {
                ZipEntry e = it.nextElement();
                if (e.isDirectory()) continue;
                // 防 ZIP Slip：拒绝绝对路径与 .. 路径
                if (e.getName().startsWith("/") || e.getName().contains("..")) continue;
                try (var in = zip.getInputStream(e)) {
                    entries.put(e.getName(), in.readAllBytes());
                }
            }
        }
        return parse(entries, packIdOf(zipPath));
    }

    public static SkinPack readFolder(Path folder) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (Stream<Path> paths = Files.walk(folder)) {
            for (Path p : paths.filter(Files::isRegularFile).toList()) {
                entries.put(folder.relativize(p).toString().replace('\\', '/'),
                        Files.readAllBytes(p));
            }
        }
        return parse(entries, packIdOf(folder));
    }

    /**
     * 解析包内容。优先识别上游 {@code assets/<domain>/maid_model.json}，
     * 其次回落到旧的根目录 {@code pack.json}。
     *
     * @param packId 包 id（ZIP 文件名 / 文件夹名），用于日志与错误信息
     */
    public static SkinPack parse(Map<String, byte[]> entries, String packId) throws IOException {
        SkinPack upstream = parseUpstream(entries, packId);
        if (upstream != null) return upstream;
        return parseLegacy(entries, packId);
    }

    // ------------------------------------------------------------ 上游 26.1 格式

    /**
     * 解析 {@code assets/<domain>/maid_model.json}。一个 ZIP 可以含多个 domain，
     * 上游会为每个 domain 生成一个包；这里取第一个能解析出模型的 domain
     * （下载来的包实际都是单 domain，多 domain 的 zip 属于手工拼装）。
     */
    private static SkinPack parseUpstream(Map<String, byte[]> entries, String packId) throws IOException {
        List<String> domains = new ArrayList<>();
        for (String key : entries.keySet()) {
            Matcher m = DOMAIN_MANIFEST.matcher(key);
            if (m.matches()) domains.add(m.group(1));
        }
        if (domains.isEmpty()) return null;

        IOException last = null;
        for (String domain : domains) {
            try {
                SkinPack pack = parseDomain(entries, domain);
                if (pack != null && pack.skinCount() > 0) return pack;
            } catch (IOException e) {
                last = e;
            }
        }
        if (last != null) throw last;
        throw new IOException("maid_model.json 里没有可用模型: " + packId);
    }

    private static SkinPack parseDomain(Map<String, byte[]> entries, String domain) throws IOException {
        byte[] manifest = entries.get("assets/" + domain + "/" + UPSTREAM_MANIFEST);
        if (manifest == null) return null;

        Json.Obj obj = Json.parseObject(new String(manifest, StandardCharsets.UTF_8));
        Map<String, String> lang = readLang(entries, domain);

        String packName = localize(obj.str("pack_name", domain), lang, domain);
        Json.Value listValue = obj.get("model_list");
        var models = new ArrayList<SkinPack.SkinEntry>();
        if (listValue instanceof Json.Arr list) {
            for (Json.Value v : list.elements()) {
                if (!(v instanceof Json.Obj m)) continue;
                SkinPack.SkinEntry entry = parseModel(entries, domain, m, lang);
                if (entry != null) models.add(entry);
            }
        }
        if (models.isEmpty()) return null;

        String prefix = "assets/" + domain + "/";
        List<String> authors = obj.strings("author");
        List<String> desc = obj.strings("description");
        if (desc.isEmpty()) {
            String d = obj.str("description", "");
            if (!d.isBlank()) desc = List.of(d);
        }

        // v91 换肤页包头像：上游 maid_model.json 的 icon 字段指向包内 PNG。
        // 解析失败不抛异常，GUI 会回落 empty_model_pack_icon.png。
        SkinPackIconStore.put(domain, resolveIcon(entries, domain, obj.str("icon", "")));

        return new SkinPack(
                domain,
                packName,
                authors,
                desc.stream().map(s -> localize(s, lang, domain)).toList(),
                obj.str("version", ""),
                obj.str("date", ""),
                obj.str("license", null),
                models,
                prefix);
    }

    /**
     * 单个模型条目。字段缺省规则与 {@code MaidModelInfo.decorate()} 一致：
     * <pre>
     *   model   = models/entity/&lt;path&gt;.json
     *   texture = textures/entity/&lt;path&gt;.png
     *   name    = {model.&lt;ns&gt;.&lt;path&gt;.name}
     * </pre>
     */
    private static SkinPack.SkinEntry parseModel(Map<String, byte[]> entries, String domain,
                                                 Json.Obj m, Map<String, String> lang) {
        String modelId = m.str("model_id", "");
        if (!MODEL_ID.matcher(modelId).matches()) return null;

        String path = modelId.contains(":") ? modelId.substring(modelId.indexOf(':') + 1) : modelId;
        String ns = modelId.contains(":") ? modelId.substring(0, modelId.indexOf(':')) : domain;

        String modelPath = m.str("model", ns + ":models/entity/" + path + ".json");
        String texturePath = m.str("texture", ns + ":textures/entity/" + path + ".png");
        byte[] png = resource(entries, domain, texturePath);
        if (png == null || !isPng(png)) return null;
        byte[] geo = resource(entries, domain, modelPath);
        String nameKey = m.str("name", "{model." + ns + "." + path + ".name}");
        String name = localize(nameKey, lang, path);
        List<String> descParts = m.strings("description");
        String desc = descParts.isEmpty() ? "" : String.join("\n", descParts);
        desc = localize(desc, lang, "");

        float scale = (float) m.number("render_entity_scale", 1.0D);

        // 26.1 MaidModelInfo 的 is_gecko：缺省 false = SIMPLE_BEDROCK（Legacy）。
        // 之前这一层不读该字段，所有第三方包都被当成 Gecko 模型送进 SauriaLib，
        // legacy 几何里的 cube 级 pivot/rotation 被展开成巨大扇形面片，
        // 实机里就是挡住女仆主界面状态栏的橙红弧形。这里把类型如实带下去。
        boolean gecko = m.bool("is_gecko", false);
        SkinPack.ModelKind kind = gecko ? SkinPack.ModelKind.GECKO : SkinPack.ModelKind.BEDROCK;

        // 没有几何字节的模型也要保留：26.1 的 legacy 包允许只给贴图，
        // 几何由内置的 EntityMaidModel 提供。旧实现会因 hasGeometry()==false
        // 在 MaidModelCatalog.rebuildRuntime 里被整条丢弃，导致换肤页少一大半模型。
        List<String> refs = m.get("animation") instanceof Json.Str single
                ? List.of(single.value()) : m.strings("animation");
        List<SkinPack.AnimationSource> animations = new ArrayList<>();
        for (String ref : refs) {
            // r43：BEDROCK 包也保留 .json 动画原文（此前只给 GECKO 读 JSON，
            // 导致原生引擎拿不到第三方动画时间轴，只能跑 Java 脚本）。
            if (ref.endsWith(".json")) {
                byte[] data = resource(entries, domain, ref);
                if (data != null) animations.add(new SkinPack.AnimationSource(ref, new String(data, StandardCharsets.UTF_8)));
            } else if (!gecko && ref.endsWith(".js")) {
                animations.add(new SkinPack.AnimationSource(ref, ""));
            }
        }
        return new SkinPack.SkinEntry(modelId, name, png, geo, scale, desc, kind, animations,
                m.bool("show_backpack", true), m.bool("show_custom_head", true),
                (float) m.number("render_item_scale", 1.0D));
    }

    /** 同一 ZIP 可有多套同名资源。显式命名空间先精确匹配，再兼容旧包的本地写法。 */
    private static byte[] resource(Map<String, byte[]> entries, String domain, String ref) {
        int colon = ref.indexOf(':');
        String ns = colon < 0 ? domain : ref.substring(0, colon);
        String path = normalize(ref, ns);
        if (path.isEmpty()) return null;
        byte[] direct = entries.get("assets/" + ns + "/" + path);
        if (direct != null) return direct;
        return entries.get("assets/" + domain + "/" + path);
    }

    /**
     * 上游模型路径可能写成 {@code namespace:models/entity/x.json}、
     * {@code assets/<domain>/...} 或省略 {@code .json} 后缀。
     *
     * <p>旧皮肤修复：旧实现不去 {@code assets/<domain>/} 前缀，而 {@link #resolveIcon}
     * 却去了 —— 旧包把贴图写成 {@code assets/xxx/textures/entity/y.png} 时，
     * 这里拼出的查找路径翻倍导致整条 skin 被丢弃。这里与 resolveIcon 保持一致。
     */
    private static String normalize(String raw, String domain) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) return s;
        if (s.contains(":")) s = s.substring(s.indexOf(':') + 1);
        if (s.startsWith("/")) s = s.substring(1);
        if (s.startsWith("assets/")) s = s.substring("assets/".length());
        if (domain != null && s.startsWith(domain + "/")) s = s.substring(domain.length() + 1);
        return s;
    }

    /**
     * v91：解析资源包图标 PNG 字节，供换肤页顶部「包头像」使用。
     *
     * <p>上游 26.1 {@code CustomModelPack.icon} 是 {@code Identifier}，形如
     * {@code dbe_virtuareal_model:textures/maid_icon.png}，等价资源路径
     * {@code assets/<domain>/textures/maid_icon.png}。字段缺省（很多老包不写）
     * 时按社区约定试几个常见文件名；全都没有就返回 {@code null}，由 GUI
     * 回落内置的 {@code empty_model_pack_icon.png}。
     *
     * <p>只做「找得到且是 PNG」的浅校验，真正的解码在客户端
     * {@code SkinTextureBinder} 里做并兜底，避免一个坏图标让整包加载失败。
     */
    private static byte[] resolveIcon(Map<String, byte[]> entries, String domain, String iconRef) {
        String root = "assets/" + domain + "/";
        List<String> candidates = new ArrayList<>();

        String s = iconRef == null ? "" : iconRef.trim();
        if (!s.isEmpty()) {
            if (s.contains(":")) s = s.substring(s.indexOf(':') + 1);
            if (s.startsWith("/")) s = s.substring(1);
            if (s.startsWith("assets/")) s = s.substring("assets/".length());
            if (s.startsWith(domain + "/")) s = s.substring(domain.length() + 1);
            if (!s.isEmpty()) candidates.add(s);
        }
        // 缺省 / 显式路径找不到时的常见约定
        candidates.add("textures/maid_icon.png");
        candidates.add("textures/icon.png");
        candidates.add("maid_icon.png");
        candidates.add("icon.png");
        candidates.add("pack.png");

        for (String candidate : candidates) {
            byte[] data = findEntry(entries, root, candidate);
            if (data != null && isPng(data)) return data;
        }
        return null;
    }

    private static byte[] findEntry(Map<String, byte[]> entries, String root, String path) {
        if (path.isEmpty()) return null;
        byte[] direct = entries.get(root + path);
        if (direct != null) return direct;
        for (var e : entries.entrySet()) {
            if (e.getKey().endsWith("/" + path)) return e.getValue();
        }
        return null;
    }

    /**
     * 读皮肤包语言文件：{@code assets/<domain>/lang/<code>.json}（26.1 上游格式）
     * 或 {@code .lang}（1.12.2 格式），中文优先、英文兜底。
     *
     * <p>旧皮肤修复：26.1 真实皮肤包（含 touhou_little_maid_old）的语言文件是
     * {@code lang/zh_cn.json}，旧实现只找 {@code .lang} → 名字退化成英文 slug
     * （如 reimu_hakurei 而非"博丽灵梦"）。上游 LanguageLoader 同时认两种后缀，
     * 这里对齐：先试 .json，再试 .lang。
     */
    private static Map<String, String> readLang(Map<String, byte[]> entries, String domain) {
        for (String code : new String[]{"zh_cn", "en_us"}) {
            // 26.1 上游格式：lang/<code>.json
            byte[] jsonData = entries.get("assets/" + domain + "/lang/" + code + ".json");
            if (jsonData != null) {
                try {
                    Json.Obj obj = Json.parseObject(new String(jsonData, StandardCharsets.UTF_8));
                    Map<String, String> map = new LinkedHashMap<>();
                    for (var e : obj.members().entrySet()) {
                        if (e.getValue() instanceof Json.Str s && !s.value().isBlank()) {
                            map.put(e.getKey(), s.value());
                        }
                    }
                    if (!map.isEmpty()) return map;
                } catch (RuntimeException ignored) {
                    // JSON 解析失败则继续尝试 .lang
                }
            }
            // 1.12.2 传统格式：lang/<code>.lang
            byte[] data = entries.get("assets/" + domain + "/lang/" + code + ".lang");
            if (data == null) continue;
            Map<String, String> map = new LinkedHashMap<>();
            String text = new String(data, StandardCharsets.UTF_8);
            for (String line : text.split("\\r?\\n")) {
                String t = line.trim();
                if (t.isEmpty() || t.startsWith("#")) continue;
                int eq = t.indexOf('=');
                if (eq <= 0) continue;
                map.put(t.substring(0, eq).trim(), t.substring(eq + 1).trim());
            }
            if (!map.isEmpty()) return map;
        }
        return Map.of();
    }

    /**
     * 把 {@code {model.xxx.name}} 这类花括号引用替换成包内 lang 的文本。
     * 找不到时退化成最后一段（{@code yukisyo}），至少不是一串 key。
     */
    private static String localize(String raw, Map<String, String> lang, String fallback) {
        if (raw == null || raw.isBlank()) return fallback == null ? "" : fallback;
        String s = raw.trim();
        if (!s.startsWith("{") || !s.endsWith("}")) return s;
        String key = s.substring(1, s.length() - 1);
        String value = lang.get(key);
        if (value != null && !value.isBlank()) return value;
        // 没有语言条目：取 key 的倒数第二段（model.<ns>.<name>.name → <name>）
        int dot = key.lastIndexOf('.');
        String trimmed = dot > 0 ? key.substring(0, dot) : key;
        int dot2 = trimmed.lastIndexOf('.');
        return dot2 > 0 ? trimmed.substring(dot2 + 1) : trimmed;
    }

    // ------------------------------------------------------------ 旧自制格式

    private static SkinPack parseLegacy(Map<String, byte[]> entries, String packId) throws IOException {
        byte[] manifest = entries.get(MANIFEST);
        if (manifest == null) {
            // 兼容包内带一层目录前缀的常见 ZIP 结构
            for (var e : entries.entrySet()) {
                if (e.getKey().endsWith("/" + MANIFEST)) { manifest = e.getValue(); break; }
            }
        }
        if (manifest == null) {
            throw new IOException("皮肤包缺少 " + UPSTREAM_MANIFEST + " 或 " + MANIFEST + ": " + packId);
        }

        Json.Obj obj = Json.parseObject(new String(manifest, StandardCharsets.UTF_8));
        Json.Value listValue = obj.get("model_list");
        if (!(listValue instanceof Json.Arr list) || list.elements().isEmpty()) {
            throw new IOException("皮肤包 model_list 为空: " + packId);
        }

        var models = new ArrayList<SkinPack.SkinEntry>();
        for (Json.Value v : list.elements()) {
            if (!(v instanceof Json.Obj m)) continue;
            String modelId = m.str("model_id", "");
            if (!MODEL_ID.matcher(modelId).matches()) {
                throw new IOException("非法 model_id: '" + modelId + "' @ " + packId);
            }
            String texturePath = m.str("texture", "");
            byte[] png = entries.get(texturePath);
            if (png == null) {
                for (var e : entries.entrySet()) {
                    if (e.getKey().endsWith("/" + texturePath)) { png = e.getValue(); break; }
                }
            }
            if (png == null || !isPng(png)) {
                throw new IOException("贴图缺失或不是 PNG: " + texturePath + " @ " + packId);
            }
            String name = m.str("name", modelId);
            models.add(new SkinPack.SkinEntry(modelId, name, png));
        }
        if (models.isEmpty()) throw new IOException("皮肤包无有效皮肤: " + packId);

        return new SkinPack(
                packId,
                obj.str("pack_name", null),
                obj.strings("author"),
                obj.strings("description"),
                obj.str("version", ""),
                obj.str("date", ""),
                obj.str("license", null),
                models);
    }

    private static boolean isPng(byte[] data) {
        if (data.length < PNG_MAGIC.length) return false;
        for (int i = 0; i < PNG_MAGIC.length; i++) {
            if (data[i] != PNG_MAGIC[i]) return false;
        }
        return true;
    }

    private static String packIdOf(Path path) {
        String n = path.getFileName().toString();
        return n.toLowerCase(Locale.ROOT).endsWith(".zip") ? n.substring(0, n.length() - 4) : n;
    }
}
