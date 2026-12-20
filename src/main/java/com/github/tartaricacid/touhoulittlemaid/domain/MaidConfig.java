package com.github.tartaricacid.touhoulittlemaid.domain;

import java.util.LinkedHashMap;
import java.util.List;

/**
 * 集中配置（纯 Java）。
 *
 * <p><b>对应 26.1</b>：配置集中化 / Common-Server 分区 /
 * 数据驱动。老项目把配置常量散在十几个类里，这里收成一个 record，
 * 既可从 JSON 读入，也可由 L2 的 NekoJS 脚本层在启动时覆写。
 *
 * <p>紧凑构造器做区间校验，配置错误在启动期就抛出，
 * 而不是等到女仆行为异常时才发现。
 */
public record MaidConfig(
        int maxFavorability,
        double workRange,
        int restTicks,
        boolean scriptLayerEnabled,
        List<String> enabledPacks) {

    public MaidConfig {
        if (maxFavorability <= 0)
            throw new IllegalArgumentException("maxFavorability 必须为正");
        if (!(workRange > 0))   // 同时挡住 0、负数与 NaN
            throw new IllegalArgumentException("workRange 必须为正数");
        if (restTicks < 0)
            throw new IllegalArgumentException("restTicks 不能为负");
        enabledPacks = enabledPacks == null ? List.of() : List.copyOf(enabledPacks);
    }

    public static MaidConfig defaults() {
        return new MaidConfig(Favorability.MAX, 16.0, 100, true, List.of("default"));
    }

    public static MaidConfig fromJson(Json.Obj obj) {
        // 区分「没写 packs」与「显式写了空数组」：前者给默认包，后者尊重用户配置。
        List<String> packs = obj.get("packs") == null
                ? List.of("default")
                : obj.strings("packs");
        return new MaidConfig(
                obj.integer("maxFavorability", Favorability.MAX),
                obj.number("workRange", 16.0),
                obj.integer("restTicks", 100),
                obj.bool("scriptLayer", true),
                packs);
    }

    public Json.Obj toJson() {
        var m = new LinkedHashMap<String, Json.Value>();
        m.put("maxFavorability", new Json.Num(maxFavorability));
        m.put("workRange", new Json.Num(workRange));
        m.put("restTicks", new Json.Num(restTicks));
        m.put("scriptLayer", new Json.Bool(scriptLayerEnabled));
        m.put("packs", new Json.Arr(enabledPacks.stream()
                .map(pack -> (Json.Value) new Json.Str(pack)).toList()));
        return new Json.Obj(m);
    }
}
