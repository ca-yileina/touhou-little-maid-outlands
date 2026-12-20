package com.github.tartaricacid.touhoulittlemaid.domain;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 模型包 / 皮肤包元数据（纯 Java）。
 *
 * <p><b>这是资源转换层的 Java 侧落脚点</b>：26.1 的模型包用现代 pack.mcmeta /
 * 数据驱动清单描述；1.12.2 没有那套格式，但我们保留「一个 manifest 描述
 * 一个包」的结构，用 {@link Json} 读入后转成这里的 record。
 * {@link #supports(String)}、{@link #needsMigration()} 就是转换脚本要问的两个问题。
 *
 * <p>合规：模型 / 贴图 / 语音为 CC BY-NC-SA 4.0，
 * 所以 {@code license} 默认填该协议且不允许静默丢掉 —— 搬运时署名信息要保留。
 */
public record ModelPackMeta(
        String packId,
        String name,
        String author,
        String license,
        List<String> modelIds,
        int formatVersion,
        String targetGameVersion) {

    public static final int CURRENT_FORMAT = 2;
    private static final Pattern ID_PATTERN = Pattern.compile("[a-z0-9_-]+");

    public ModelPackMeta {
        Objects.requireNonNull(packId, "packId");
        if (!ID_PATTERN.matcher(packId).matches())
            throw new IllegalArgumentException("非法模型包 id: " + packId);
        name = (name == null || name.isBlank()) ? packId : name;
        author = (author == null || author.isBlank()) ? "unknown" : author;
        license = (license == null || license.isBlank()) ? "CC BY-NC-SA 4.0" : license;
        if (formatVersion < 1)
            throw new IllegalArgumentException("formatVersion 必须 >= 1");
        modelIds = modelIds == null ? List.of() : List.copyOf(modelIds);
        targetGameVersion = (targetGameVersion == null || targetGameVersion.isBlank())
                ? "1.12.2" : targetGameVersion;
    }

    /** 该包是否适用于给定游戏版本；"any" 表示不限版本。 */
    public boolean supports(String gameVersion) {
        return "any".equalsIgnoreCase(targetGameVersion)
                || targetGameVersion.equals(gameVersion);
    }

    /** 旧格式包是否需要走一次迁移（由 tools/ 下的转换脚本处理）。 */
    public boolean needsMigration() { return formatVersion < CURRENT_FORMAT; }

    public static ModelPackMeta fromJson(Json.Obj obj) {
        return new ModelPackMeta(
                obj.str("packId", ""),
                obj.str("name", null),
                obj.str("author", null),
                obj.str("license", null),
                obj.strings("models"),
                obj.integer("formatVersion", 1),
                obj.str("mcVersion", null));
    }

    public Json.Obj toJson() {
        var m = new LinkedHashMap<String, Json.Value>();
        m.put("packId", new Json.Str(packId));
        m.put("name", new Json.Str(name));
        m.put("author", new Json.Str(author));
        m.put("license", new Json.Str(license));
        m.put("models", new Json.Arr(modelIds.stream()
                .map(id -> (Json.Value) new Json.Str(id)).toList()));
        m.put("formatVersion", new Json.Num(formatVersion));
        m.put("mcVersion", new Json.Str(targetGameVersion));
        return new Json.Obj(m);
    }
}
