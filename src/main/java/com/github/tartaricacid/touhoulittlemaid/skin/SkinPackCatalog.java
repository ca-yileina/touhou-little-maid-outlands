package com.github.tartaricacid.touhoulittlemaid.skin;

import com.github.tartaricacid.touhoulittlemaid.domain.Json;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * <b>下载信息目录</b> —— 对齐 26.1 {@code InfoGetManager} 的
 * {@code DOWNLOAD_INFO_LIST_ALL/MAID/CHAIR/SOUND} 分类 +
 * {@code ModelDownloadGui.checkDownloadInfo()} 的 CRC32 状态判定 +
 * {@code initShowInfos()} 的分类/搜索/分页。
 *
 * <p>上游状态是 {@code DownloadInfo} 里的 {@code volatile status} 字段；
 * 这里把状态外移到线程安全的 {@code fileName → status} 表，
 * 让 {@link SkinPackInfo} 保持不可变（见该类说明）。
 */
public final class SkinPackCatalog {

    /**
     * 目录内容。用 {@code volatile} 是为了支持 {@link #updateFrom(SkinPackCatalog)}
     * 原地替换：GUI 打开时拿到的是同一个 catalog 引用，刷新 info.json 后
     * 已打开的界面能立刻看到新条目，而不是继续读旧快照。
     */
    private volatile List<SkinPackInfo> all;
    private volatile Map<SkinPackType, List<SkinPackInfo>> byType;
    private final Map<String, SkinPackStatus> statuses = new ConcurrentHashMap<>();
    /** 下载进度百分比（0~100），对齐上游 {@code DownloadInfo.downloadProgress}；-1 表示无进度。 */
    private final Map<String, Integer> progress = new ConcurrentHashMap<>();

    private SkinPackCatalog(List<SkinPackInfo> all) {
        this.all = List.copyOf(all);
        this.byType = index(this.all);
        this.all.forEach(i -> statuses.put(i.fileName(), SkinPackStatus.NOT_DOWNLOAD));
    }

    private static Map<SkinPackType, List<SkinPackInfo>> index(List<SkinPackInfo> all) {
        var m = new EnumMap<SkinPackType, List<SkinPackInfo>>(SkinPackType.class);
        for (SkinPackType t : SkinPackType.values()) {
            m.put(t, all.stream().filter(i -> i.hasType(t)).toList());
        }
        return Collections.unmodifiableMap(m);
    }

    /**
     * 用新解析的目录原地替换内容（对齐上游 {@code DOWNLOAD_INFO_LIST_ALL = ...}
     * 的重新赋值，但保留引用，避免 GUI 持有失效快照）。
     *
     * <p>下载中的条目状态会保留：正在下载的包不会因为一次目录刷新而变回「未下载」。
     */
    public void updateFrom(SkinPackCatalog fresh) {
        if (fresh == null || fresh == this) return;
        this.all = fresh.all;
        this.byType = fresh.byType;
        Map<String, SkinPackStatus> downloading = new ConcurrentHashMap<>();
        statuses.forEach((k, v) -> {
            if (v == SkinPackStatus.DOWNLOADING) downloading.put(k, v);
        });
        // build238：去掉 statuses.clear() + putAll 的"空窗期"。那个三步序列在
        // clear 之后、putAll 之前，GUI 线程读 statusOf 会拿到默认 NOT_DOWNLOAD，
        // 表现为按钮状态瞬间闪回"未下载"。改为：逐条覆盖 fresh 的状态，
        // 再用当前 DOWNLOADING 状态覆盖回去（正在下载的包不被目录刷新打断）。
        // ConcurrentHashMap 单次 put/get 原子，逐条覆盖不会出现"整表空"的中间态。
        fresh.statuses.forEach(statuses::put);
        downloading.forEach(statuses::put);
        // 清掉 fresh 中已不存在、且当前也没在下载的孤儿 key，避免状态表无界增长。
        statuses.keySet().removeIf(k -> !fresh.statuses.containsKey(k) && !downloading.containsKey(k));
    }

    /** 解析 {@code info.json}（顶层数组）；元素逐条走 {@link SkinPackInfo#fromJson}。 */
    public static SkinPackCatalog parse(String infoJsonText) {
        Json.Value root = Json.parse(infoJsonText);
        if (!(root instanceof Json.Arr arr)) {
            throw new IllegalArgumentException("info.json 顶层必须是数组");
        }
        var list = new ArrayList<SkinPackInfo>();
        for (Json.Value v : arr.elements()) {
            if (v instanceof Json.Obj obj) list.add(SkinPackInfo.fromJson(obj));
        }
        return new SkinPackCatalog(list);
    }

    public List<SkinPackInfo> all() { return all; }

    /** 对齐 {@code InfoGetManager.getTypedDownloadInfoList}。 */
    public List<SkinPackInfo> typed(SkinPackType type) {
        return byType.getOrDefault(type, List.of());
    }

    public int size() { return all.size(); }

    public SkinPackStatus statusOf(SkinPackInfo info) {
        return statuses.getOrDefault(info.fileName(), SkinPackStatus.NOT_DOWNLOAD);
    }

    public void setStatus(SkinPackInfo info, SkinPackStatus status) {
        statuses.put(info.fileName(), status);
    }

    public boolean isDownloading(String fileName) {
        return statuses.get(fileName) == SkinPackStatus.DOWNLOADING;
    }

    /**
     * 写下载进度（0~100）。GUI 每个 tick 轮询 {@link #progressOf} 画橙色进度条，
     * 对齐上游 {@code PackInfoButton} 里 {@code info.getDownloadProgress()} 的用法。
     */
    public void setProgress(String fileName, int percent) {
        progress.put(fileName, Math.max(0, Math.min(100, percent)));
    }

    /** 返回 0~100；没有进行中的下载时返回 -1（与上游默认值一致）。 */
    public int progressOf(String fileName) {
        Integer p = progress.get(fileName);
        return p == null ? -1 : p;
    }

    public void clearProgress(String fileName) {
        progress.remove(fileName);
    }

    /**
     * 对齐 {@code ModelDownloadGui.checkDownloadInfo()}：用本地已装 ZIP 的
     * CRC32 集合判断每个条目的状态。{@code DOWNLOADING} 状态保持不变。
     */
    public void applyLocalCrc32(Map<Long, String> crc32ToFile) {
        for (SkinPackInfo info : all) {
            if (statusOf(info) != SkinPackStatus.DOWNLOADING) {
                setStatus(info, SkinPackStatus.NOT_DOWNLOAD);
            }
            for (Long crc : crc32ToFile.keySet()) {
                if (crc == info.checksum()) {
                    setStatus(info, SkinPackStatus.DOWNLOADED);
                    break;
                }
                if (info.oldVersion().contains(crc)) {
                    setStatus(info, SkinPackStatus.NEED_UPDATE);
                    break;
                }
            }
        }
    }

    /** 对齐 {@code initShowInfos()}：分类 + keyword 过滤 + 分页（上游每页 4 条）。 */
    public List<SkinPackInfo> page(SkinPackType type, String keyword, int page, int perPage) {
        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        List<SkinPackInfo> base = (type == null ? all : typed(type)).stream()
                .filter(i -> kw.isBlank() || matches(i, kw))
                .toList();
        int from = Math.max(0, page) * perPage;
        return from >= base.size() ? List.of()
                : base.subList(from, Math.min(base.size(), from + perPage));
    }

    /**
     * 关键词匹配。上游只查 {@code info.getKeyword()}；这里额外允许作者与
     * 「本身就是可读名称」的 {@code name} 命中——{@code name} 若是 {@code tlm.xxx.name}
     * 这类翻译键就跳过，避免搜 "name" 把整张表都命中。
     */
    private static boolean matches(SkinPackInfo info, String kw) {
        if (info.keyword().contains(kw)) return true;
        for (String author : info.author()) {
            if (author.toLowerCase(Locale.ROOT).contains(kw)) return true;
        }
        String name = info.name();
        return !name.startsWith("tlm.") && name.toLowerCase(Locale.ROOT).contains(kw);
    }

    /** 统计各状态数量，供启动自检 / 命令输出。 */
    public Map<SkinPackStatus, Integer> statusCounts() {
        var m = new EnumMap<SkinPackStatus, Integer>(SkinPackStatus.class);
        for (SkinPackStatus s : SkinPackStatus.values()) m.put(s, 0);
        for (SkinPackStatus s : statuses.values()) m.merge(s, 1, Integer::sum);
        return m;
    }

    public String oneLine() {
        return size() + " 条下载信息 / MAID " + typed(SkinPackType.MAID).size()
                + " / CHAIR " + typed(SkinPackType.CHAIR).size()
                + " / SOUND " + typed(SkinPackType.SOUND).size();
    }
}
