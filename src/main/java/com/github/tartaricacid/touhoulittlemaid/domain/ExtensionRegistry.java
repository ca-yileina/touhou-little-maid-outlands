package com.github.tartaricacid.touhoulittlemaid.domain;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * 泛型扩展点注册表（纯 Java，线程安全）。
 *
 * <p><b>对应 26.1</b>：那边的 {@code api/} 扩展点 + NekoJS 插件机制。
 * 1.12.2 没有等价设施，这里落成一个薄的、可独立测试的注册表：
 * 第三方模组与 L2 脚本只往这里挂实现，核心层只按优先级顺序分发，
 * 彼此不直接依赖 —— 这正是「功能齐全但要可扩展」的关键。
 *
 * <p>注意 record 是静态嵌套类型，不能引用外层泛型 {@code T}，
 * 因此自带类型参数 {@code E}。
 */
public final class ExtensionRegistry<T> {

    /** 一条扩展点：id 唯一、priority 越大越先执行、payload 为实现体。 */
    public record Extension<E>(String id, int priority, E payload)
            implements Comparable<Extension<E>> {

        public Extension {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(payload, "payload");
        }

        @Override
        public int compareTo(Extension<E> other) {
            int byPriority = Integer.compare(other.priority, priority); // 高优先级在前
            return byPriority != 0 ? byPriority : id.compareTo(other.id);
        }
    }

    private final Map<String, Extension<T>> byId = new ConcurrentHashMap<>();

    /** 重复 id 直接抛异常：扩展点冲突必须在启动期暴露，而不是静默丢一个。 */
    public void register(String id, int priority, T payload) {
        var extension = new Extension<>(id, priority, payload);
        if (byId.putIfAbsent(id, extension) != null)
            throw new IllegalStateException("扩展点 id 重复注册: " + id);
    }

    public Optional<T> get(String id) {
        return Optional.ofNullable(byId.get(id)).map(Extension::payload);
    }

    /** 按优先级、再按 id 稳定排序；返回不可变列表。 */
    public List<Extension<T>> ordered() {
        return byId.values().stream().sorted().toList();
    }

    /** 顺序分发并收集结果，供脚本层桥接（例如问每个插件「这个配方要不要改」）。 */
    public <R> List<R> dispatch(Function<Extension<T>, R> action) {
        return ordered().stream().map(action).toList();
    }

    public Map<String, Extension<T>> snapshot() { return Map.copyOf(byId); }
    public int size() { return byId.size(); }
    public void clear() { byId.clear(); }
}
