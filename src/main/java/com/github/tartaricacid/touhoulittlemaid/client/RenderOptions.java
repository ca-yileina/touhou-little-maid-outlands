package com.github.tartaricacid.touhoulittlemaid.client;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 启动器参数解析。独立于 Minecraft，便于离线核对 JVM 参数与环境变量的组合。 */
final class RenderOptions {
    private RenderOptions() {}

    static boolean enabled(String property, String environment) {
        // Boolean.getBoolean 只识别 true，启动器也常传 -Dkey=1。
        return "1".equals(property) || Boolean.parseBoolean(property) || "1".equals(environment);
    }

    static Set<String> modelIds(String property, String environment) {
        return Stream.of(property, environment)
                .filter(value -> value != null && !value.isEmpty())
                .flatMap(value -> Arrays.stream(value.split(",")))
                .map(String::trim).filter(id -> !id.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }
}
