package com.github.tartaricacid.touhoulittlemaid.skin;

import java.net.URI;

/**
 * <b>下载源与目录契约</b> —— 逐字对齐 26.1
 * {@code client/download/InfoGetManager} 的常量区。
 *
 * <p>上游真实常量（保留为文档化契约，绝不硬编码进运行时默认值）：
 * <pre>
 *   线路1 CDN  : https://tlmdl.cfpa.team/          （PCL 作者宅魂 Kill 提供）
 *   线路2 备份 : http://tlm.cfpa.team:29434/       （原文件地址）
 *   info.json  : ROOT_URL + "info.json"
 *   info 上限  : 1 MiB
 *   包上限    : 25 MiB（与 Mojang 皮肤下载上限一致）
 *   根目录    : config/{@code touhou_little_maid}
 *   缓存      : config/{@code touhou_little_maid}/file/
 *   模型包    : {@code tlm_custom_pack/}（对齐 CustomPackLoader.PACK_FOLDER）
 * </pre>
 *
 * <p><b>1.12.2 侧的平台重写</b>：上游把 CDN 写死在类里；这里做成可注入的
 * {@link URI} 对，默认走 {@link #upstream()}，但允许服务端配置 / 局域网镜像 /
 * 离线测试覆盖。这既保留了「双线路 + resolve 相对 url」的完整语义，
 * 又不把第三方 CDN 绑死进移植版（合规与可用性考虑）。
 *
 * <p>真实下载链接 = {@code rootUrl.resolve(info.url())}，与上游
 * {@code URI.create(rootUrl).resolve(info.getUrl()).toURL()} 完全一致。
 */
public final class SkinPackSource {

    public static final String UPSTREAM_PRIMARY = "https://tlmdl.cfpa.team/";
    public static final String UPSTREAM_BACKUP = "http://tlm.cfpa.team:29434/";
    public static final String INFO_JSON = "info.json";
    public static final int INFO_MAX_FILE_SIZE = 1024 * 1024;
    public static final int PACK_MAX_FILE_SIZE = 25 * 1024 * 1024;

    /** 对齐 {@code InfoGetManager.getRootPath()} 的 gameDir/config/{modid}。 */
    public static final String CONFIG_FOLDER = "config/touhou_little_maid";
    /** 对齐 {@code PACK_FOLDER = ROOT_FOLDER.resolve("file")}（下载缓存）。 */
    public static final String CACHE_FOLDER = "file";
    /** 对齐 {@code CustomPackLoader.PACK_FOLDER = gameDir/tlm_custom_pack}。 */
    public static final String MODEL_PACK_FOLDER = "tlm_custom_pack";

    private final URI primary;
    private final URI backup;

    public SkinPackSource(URI primary, URI backup) {
        this.primary = requireTrailingSlash(primary, "primary");
        this.backup = requireTrailingSlash(backup, "backup");
    }

    /** 26.1 的内置双线路。 */
    public static SkinPackSource upstream() {
        return new SkinPackSource(URI.create(UPSTREAM_PRIMARY), URI.create(UPSTREAM_BACKUP));
    }

    /** 单线路（线路2 = 线路1），用于本地镜像 / 端到端测试。 */
    public static SkinPackSource single(URI base) {
        return new SkinPackSource(base, base);
    }

    public URI primary() { return primary; }
    public URI backup() { return backup; }

    /** {@code info.json} 的 URL；线路1 失败由下载器自动切到本方法的 backup=true。 */
    public URI infoJson(boolean useBackup) {
        return (useBackup ? backup : primary).resolve(INFO_JSON);
    }

    /**
     * 由 {@link SkinPackInfo#url()} 拼出真实下载链接。
     * 绝对 URL 原样返回（对齐 {@code ClientPackDownloadManager} 的直链下载）。
     */
    public URI pack(String url, boolean useBackup) {
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("皮肤包下载 url 不能为空");
        }
        URI direct = URI.create(url);
        if (direct.isAbsolute()) return direct;
        return (useBackup ? backup : primary).resolve(url);
    }

    public int infoMaxSize() { return INFO_MAX_FILE_SIZE; }
    public int packMaxSize() { return PACK_MAX_FILE_SIZE; }

    private static URI requireTrailingSlash(URI uri, String label) {
        if (uri == null) throw new IllegalArgumentException(label + " 不能为 null");
        String s = uri.toString();
        return s.endsWith("/") ? uri : URI.create(s + "/");
    }

    @Override
    public String toString() {
        return "SkinPackSource[primary=" + primary + ", backup=" + backup + "]";
    }
}
