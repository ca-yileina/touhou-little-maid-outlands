package com.github.tartaricacid.touhoulittlemaid.bridge;

import com.github.tartaricacid.touhoulittlemaid.playbook.MaidRegistryIds;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * <b>扁平化里被误解最深的一层：命名空间 ID 其实不用翻译。</b>
 *
 * <p>26.1 用 {@code net.minecraft.resources.Identifier}（1.21.2 起由
 * {@code ResourceLocation} 重命名），1.12.2 用
 * {@code net.minecraft.util.ResourceLocation}。两者都是
 * {@code namespace:path} 字符串，语义一致 —— 工程里 {@code MaidItems} 已经
 * 用 {@code new ResourceLocation(MOD_ID, name)} 真实注册过物品并跑通生命周期。
 *
 * <p><b>真正被扁平化改掉的不是「名字」，而是「名字怎么落到存档」</b>：
 * 1.12.2 的注册表底层仍是数字 ID + metadata（方块变体最多 16 个值），
 * 而 1.13 起数字 ID 退场、变体不再受 16 值限制、物品子类型由 damage value
 * 改为独立 ID / 数据组件。因此本适配层显式做出两条决策：
 * <ol>
 *   <li>70 物品 / 22 方块 / 12 实体 <b>各注册为独立 id</b>，不使用 item damage
 *       表达子类型 —— 这正是 26.1 的写法，在 1.12.2 同样合法，只是必须走
 *       {@code RegistryEvent.Register<T>} 而非 {@code DeferredRegister}；</li>
 *   <li>存档里不写任何数字 ID，只写 {@code namespace:path} 字符串（由
 *       {@link NbtCodec} 承担），这样未来若换到扁平化后的版本无需 DFU 迁移。</li>
 * </ol>
 *
 * <p>以 26.1 的 7 色女仆床为例：上游是 7 个独立方块 id
 * （pink/white/black/yellow/blue/green/purple_maid_bed），1.12.2 原版床靠
 * metadata 区分颜色，但<b>模组自定义方块完全可以注册 7 个独立 id</b>，
 * 不受 16 值预算约束 —— 这就是「借上游语义、换注册机制」的典型落地。
 *
 * <p>另需注意：<b>同一个 {@code namespace:path} 可以同时出现在物品注册表和
 * 方块注册表</b>（26.1 里 {@code maid_beacon}、{@code gomoku}、7 色床等都是
 * 物品/方块同名）。Forge 的 {@code RegistryNamespaced<Block>} 与
 * {@code RegistryNamespaced<Item>} 是两套独立注册表，扁平化后的
 * {@code Registries.BLOCK} / {@code Registries.ITEM} 同理，因此这并不是 id 冲突，
 * 判重必须在单个注册表内部做。
 */
public final class NamespacedId112 {

    public static final String MOD_NAMESPACE = "touhou_little_maid";

    /** 1.12.2 单个方块/物品可用的 metadata 变体上限，扁平化后已取消。 */
    public static final int LEGACY_METADATA_BUDGET = 16;

    private static final Pattern SEGMENT = Pattern.compile("[a-z0-9_]+");

    /** 与 1.12.2 {@code net.minecraft.util.ResourceLocation} 等价的纯数据表示。 */
    public record Id(String namespace, String path) {
        public Id {
            Objects.requireNonNull(namespace, "namespace");
            Objects.requireNonNull(path, "path");
            if (!SEGMENT.matcher(namespace).matches() || !SEGMENT.matcher(path).matches())
                throw new IllegalArgumentException("非法命名空间 ID: " + namespace + ":" + path);
        }

        /** 直接喂给 {@code new ResourceLocation(ns, path)} 的字符串形式。 */
        public String resourceLocation() {
            return namespace + ":" + path;
        }
    }

    private NamespacedId112() {}

    /** 解析 {@code ns:path}；裸 path 一律归属本模组命名空间。 */
    public static Id of(String raw) {
        Objects.requireNonNull(raw, "raw");
        int colon = raw.indexOf(':');
        if (colon < 0) return new Id(MOD_NAMESPACE, raw);
        return new Id(raw.substring(0, colon), raw.substring(colon + 1));
    }

    /** 26.1 的 70 个物品在 1.12.2 的注册计划（逐项独立 id）。 */
    public static List<Id> itemPlan() {
        return plan(MaidRegistryIds.ITEMS);
    }

    /** 26.1 的 22 个方块在 1.12.2 的注册计划（逐项独立 id）。 */
    public static List<Id> blockPlan() {
        return plan(MaidRegistryIds.BLOCKS);
    }

    /** 26.1 的 12 个实体在 1.12.2 的注册计划。 */
    public static List<Id> entityPlan() {
        return plan(MaidRegistryIds.ENTITIES);
    }

    /**
     * 本工程<b>刻意不使用</b> damage value 表达子类型。
     * 返回 false 即代表「按扁平化后的独立 ID 风格注册」，规避 16 值上限。
     */
    public static boolean usesDamageVariants() {
        return false;
    }

    /** 若按 1.12.2 老写法把变体塞进 metadata，7 色床 + 3 档背包会吃掉多少预算。 */
    public static Map<String, Integer> legacyVariantPressure() {
        var m = new LinkedHashMap<String, Integer>();
        m.put("maid_bed (7 色)", 7);
        m.put("maid_backpack (3 档)", 3);
        m.put("合计", 10);
        return Collections.unmodifiableMap(m);
    }

    public static int totalPlanSize() {
        return MaidRegistryIds.ITEMS.size() + MaidRegistryIds.BLOCKS.size()
                + MaidRegistryIds.ENTITIES.size();
    }

    private static List<Id> plan(List<String> ids) {
        var out = new ArrayList<Id>(ids.size());
        for (String id : ids) out.add(of(id));
        return List.copyOf(out);
    }
}
