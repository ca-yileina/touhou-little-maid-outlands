package com.github.tartaricacid.touhoulittlemaid.skin;

import java.util.Locale;

/**
 * <b>旧皮肤 ID 归一 / 迁移</b> —— 移植 1.12.2 老存档与旧格式皮肤包时，
 * 把历史上出现过的多种 modelId 写法归一成 26.1 {@code Identifier} 规范。
 *
 * <p>背景：1.13 以前没有 DataFixerUpper，老存档里的皮肤 id 可能是：
 * <ul>
 *   <li>裸路径：{@code hakurei_reimu}、{@code reimu_hakurei.png}；</li>
 *   <li>旧命名空间缩写：{@code tlm:hakurei_reimu}（现为 {@code touhou_little_maid:}）；</li>
 *   <li>带完整资源前缀：{@code assets/touhou_little_maid/textures/entity/reimu.png}；</li>
 *   <li>带 {@code models/entity/} 或 {@code textures/entity/} 路径段；</li>
 *   <li>大写（Identifier 规范要求小写）。</li>
 * </ul>
 * 这些写法如果不归一，{@code MaidModelCatalog.find} 会查不到 → 静默回落到
 * 默认皮肤，玩家看到的就是"旧皮肤全没了"。
 *
 * <p>本类零 MC 依赖（只吃字符串），可在服务端 / 客户端 / 契约脚本里共用。
 */
public final class LegacySkinId {

    private LegacySkinId() {}

    /** 旧命名空间缩写 → 现行命名空间。 */
    private static final String[] NS_ALIASES = {
            "tlm:", "tlm_maid:", "touhoulittlemaid:", "touhou_little_maid_old:"
    };

    /**
     * 归一一个可能来自老存档 / 旧皮肤包的 modelId。
     * 不认识的形状原样返回（去掉首尾空白），交由调用方决定回落策略。
     */
    public static String normalize(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.isEmpty()) return null;

        // 1) 去掉资源目录前缀，例如 assets/<domain>/ 或 textures/entity/ 或 models/entity/
        int slash = s.lastIndexOf('/');
        if (slash >= 0) s = s.substring(slash + 1);

        // 2) 去文件扩展名（.png / .json / .geo.json）
        s = s.replaceFirst("\\.(png|json)$", "");

        // 3) 分离 namespace 和 path，namespace 归一
        int colon = s.indexOf(':');
        String ns = colon >= 0 ? s.substring(0, colon) : null;
        String path = colon >= 0 ? s.substring(colon + 1) : s;
        if (ns != null) {
            String low = ns.toLowerCase(Locale.ROOT);
            if ("tlm".equals(low) || "tlm_maid".equals(low) || "touhoulittlemaid".equals(low)) {
                ns = "touhou_little_maid";
            } else {
                ns = low;
            }
        }

        // 4) path 一律小写（Identifier 规范）
        path = path.toLowerCase(Locale.ROOT);
        String out = ns != null ? ns + ":" + path : path;
        return out.isEmpty() ? null : out;
    }

    /**
     * 老存档里老式皮肤键名候选（按优先级），供 {@code MaidNbt} 迁移读使用。
     * 新格式写在 {@code TLMData.model_id}，老版本可能写在实体 NBT 根级。
     */
    public static final String[] LEGACY_NBT_KEYS = {
            "ModelId", "SkinId", "ModelID", "model_id", "skin", "model"
    };
}
