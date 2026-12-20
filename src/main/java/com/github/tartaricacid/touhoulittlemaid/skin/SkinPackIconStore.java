package com.github.tartaricacid.touhoulittlemaid.skin;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * <b>资源包图标字节仓库（v91 换肤页包头像用）</b> —— 零 MC 依赖。
 *
 * <p>上游 26.1 的 {@code maid_model.json} 支持 {@code icon} 字段，指向包内
 * 一张 PNG（实测 {@code "icon": "dbe_virtuareal_model:textures/maid_icon.png"}，
 * 即 32×32 的像素女仆头像）；{@code AbstractModelGui#drawTabIcon} 会把它
 * 画在顶部每个包页签里。1.12.2 侧把这份字节透传到本仓库，客户端再由
 * {@code client/SkinTextureBinder#bindPackIcon} 绑成 {@code DynamicTexture}。
 *
 * <p><b>为什么不放进 {@link SkinPack} record</b>：{@code SkinPack} 有 8/9 参
 * 两套兼容构造，被 7 处调用点（含 4 处单测）依赖；给它加一个 {@code byte[]}
 * component 会改变自动生成的 {@code equals/hashCode/toString}（byte[] 按引用
 * 判等），有回归风险。图标属于「可选的展示资源」，用按 packId 索引的旁路
 * 仓库最干净，也和「皮肤 PNG 走 SkinTextureBinder 绑定」的分层对称。
 *
 * <p>本类只在 {@code skin} 包，服务端也可安全加载，不引用任何
 * {@code net.minecraft} 类型。
 */
public final class SkinPackIconStore {

    private static final Map<String, byte[]> ICONS = new ConcurrentHashMap<>();

    private SkinPackIconStore() {}

    /** 存一个包图标；{@code null / 空字节} 表示「该包没有图标」，会清掉旧值。 */
    public static void put(String packId, byte[] png) {
        if (packId == null || packId.isBlank()) return;
        if (png == null || png.length == 0) {
            ICONS.remove(packId);
        } else {
            ICONS.put(packId, png.clone());
        }
    }

    /** 取包图标字节（返回副本）；没有图标返回 {@code null}。 */
    public static byte[] get(String packId) {
        if (packId == null) return null;
        byte[] bytes = ICONS.get(packId);
        return bytes == null ? null : bytes.clone();
    }

    public static boolean has(String packId) {
        return packId != null && ICONS.containsKey(packId);
    }

    /** 重扫 {@code tlm_custom_pack/} 前调用，避免已删除的包残留旧图标。 */
    public static void clear() { ICONS.clear(); }

    public static int size() { return ICONS.size(); }

    /** 仅供调试 / 自测快照。 */
    public static Set<String> packIds() { return Set.copyOf(ICONS.keySet()); }
}
