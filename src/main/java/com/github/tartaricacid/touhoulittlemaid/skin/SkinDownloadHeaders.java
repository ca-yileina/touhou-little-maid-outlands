package com.github.tartaricacid.touhoulittlemaid.skin;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * <b>下载请求头</b> —— 逐字对齐 26.1
 * {@code InfoGetManager.getDownloadHeaders()} 的 7 个头。
 *
 * <p>上游从 {@code Minecraft.getInstance().getUser()} /
 * {@code SharedConstants.getCurrentVersion()} / {@code ModList} 取值；
 * 1.12.2 侧没有这些类（且本层刻意零 MC 依赖），因此由调用方把等价信息传进来。
 *
 * <p><b>唯一的平台重写点</b>：{@code X-NeoForge-Version} 在 1.12.2 不存在，
 * 改为 {@code X-Forge-Version}，承载同样的「加载器版本」语义；同时额外加一个
 * {@code X-TLM-Platform} 标明是 Outlands 1.12.2，便于 CDN 侧做版本分流。
 * 其余 6 个头名与上游完全一致。
 */
public final class SkinDownloadHeaders {

    public static final String H_USERNAME = "X-Minecraft-Username";
    public static final String H_UUID = "X-Minecraft-UUID";
    public static final String H_VERSION = "X-Minecraft-Version";
    public static final String H_VERSION_ID = "X-Minecraft-Version-ID";
    /** 上游是 {@code X-NeoForge-Version}；1.12.2 平台重写为 Forge。 */
    public static final String H_LOADER = "X-Forge-Version";
    public static final String H_TLM_VERSION = "X-TLM-Version";
    public static final String H_USER_AGENT = "User-Agent";
    /** 本移植版新增，用于 CDN 区分 26.1 与 1.12.2 回移植。 */
    public static final String H_PLATFORM = "X-TLM-Platform";

    private SkinDownloadHeaders() {}

    public static Map<String, String> of(String username, String uuid,
                                         String mcVersion, String mcVersionId,
                                         String loaderVersion, String tlmVersion) {
        var m = new LinkedHashMap<String, String>();
        m.put(H_USERNAME, nvl(username));
        m.put(H_UUID, nvl(uuid));
        m.put(H_VERSION, nvl(mcVersion));
        m.put(H_VERSION_ID, nvl(mcVersionId));
        m.put(H_LOADER, nvl(loaderVersion));
        m.put(H_TLM_VERSION, nvl(tlmVersion));
        m.put(H_USER_AGENT, "Minecraft Java/" + nvl(mcVersion));
        m.put(H_PLATFORM, "Outlands/1.12.2 (Java 25 backport)");
        return Map.copyOf(m);
    }

    /** 匿名头，用于离线测试 / 服务端直链下载。 */
    public static Map<String, String> anonymous() {
        // backport.5 对齐：版本串从主类常量动态取，避免 jar 升级后请求头仍报旧版本。
        return of("TLM112Backport", "00000000000000000000000000000000",
                "1.12.2", "1.12.2", "Outlands-Java25",
                com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid.VERSION);
    }

    private static String nvl(String s) { return s == null ? "" : s; }
}
