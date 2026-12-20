package com.github.tartaricacid.touhoulittlemaid.skin;

import com.github.tartaricacid.touhoulittlemaid.domain.Json;

import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * <b>一条皮肤包下载信息</b> —— 逐字对齐 26.1
 * {@code client/download/pojo/DownloadInfo} 的全部 {@code @SerializedName} 字段。
 *
 * <p>26.1 用 Gson + 可变 POJO（含 {@code volatile status}）；这里按 现代 Java 重写为
 * <b>不可变 record</b>，把可变状态外移到 {@link SkinPackCatalog} 的状态表，
 * 这样同一条下载信息可以安全地在 GUI、下载线程、注册表之间共享。
 *
 * <p>字段对照（上游 → 本类）：
 * {@code file_name/file_size/checksum/upload_time/name/version/url/desc/license/
 * website/keyword/old_version/author/type/language} 全部保留，
 * 字段名与大小写按 26.1 的 JSON 键名解析，不擅自增删。
 *
 * <p>{@code url} 是<b>相对路径</b>，真实下载链接由
 * {@link SkinPackSource#pack(String, boolean)} 用 {@code rootUrl.resolve(url)} 拼出 ——
 * 这正是用户所说的「游戏内取得了下载链接」：{@code info.json} 本身就是一个
 * 下载链接清单，而不是把每个皮肤直接塞进 jar。
 */
public record SkinPackInfo(
        String fileName,
        long fileSize,
        long checksum,
        long uploadTime,
        String name,
        String version,
        String url,
        String desc,
        String license,
        String website,
        String keyword,
        List<Long> oldVersion,
        List<String> author,
        List<String> type,
        Map<String, Map<String, String>> language) {

    private static final String[] UNITS = {"B", "kB", "MB", "GB", "TB"};
    // 质量门禁 P1：SimpleDateFormat 非线程安全；皮肤目录解析可能并发（下载线程 + 渲染线程），
    // 用 ThreadLocal 隔离，避免日期串位或 NumberFormatException。
    private static final ThreadLocal<SimpleDateFormat> DATE_FORMAT =
            ThreadLocal.withInitial(() -> new SimpleDateFormat("yyyy-MM-dd HH:mm:ss"));

    public SkinPackInfo {
        fileName = fileName == null ? "" : fileName;
        name = name == null ? "" : name;
        version = version == null ? "" : version;
        url = url == null ? "" : url;
        desc = desc == null ? "" : desc;
        license = (license == null || license.isBlank()) ? "All Right Reserved" : license;
        website = website == null ? "" : website;
        keyword = keyword == null ? "" : keyword.toLowerCase(Locale.ROOT);
        oldVersion = oldVersion == null ? List.of() : List.copyOf(oldVersion);
        author = author == null ? List.of() : List.copyOf(author);
        type = type == null ? List.of() : List.copyOf(type);
        language = language == null ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(language));
    }

    /** 对齐上游 {@code hasType(TypeEnum)}：{@code type} 数组里含小写类型名。 */
    public boolean hasType(SkinPackType packType) {
        return type.contains(packType.serializedName());
    }

    /**
     * 取本地化名称。
     *
     * <p>{@code info.json} 的 {@code name} 是 <b>翻译键</b>（如
     * {@code tlm.yingbai_arknights_pack.name}），真正的文本在 {@code language} 词典里。
     * 上游靠 {@code Component.translatable(name)} 走客户端语言表；1.12.2 的
     * {@code I18n} 无法动态注册词典，所以这里直接按语言查 {@code language}，
     * 再按 zh_cn → en_us → 原值 的顺序回退。
     */
    public String displayName(String langCode) {
        String v = lookup(name, langCode);
        // 没有词典条目时 name 本身可能就是可读文本，原样返回
        return v != null ? v : name;
    }

    /** 取本地化描述，规则同 {@link #displayName(String)}。 */
    public String displayDesc(String langCode) {
        String v = lookup(desc, langCode);
        return v != null ? v : "";
    }

    private String lookup(String key, String langCode) {
        if (key == null || key.isBlank() || language.isEmpty()) return null;
        for (String code : new String[]{langCode, "zh_cn", "en_us"}) {
            if (code == null) continue;
            Map<String, String> table = language.get(code);
            if (table != null && table.containsKey(key)) {
                return table.get(key);
            }
        }
        return null;
    }

    /** 对齐上游 {@code getTypeCount()}。 */
    public int typeCount() { return type.size(); }

    /** 对齐上游 {@code readableFileSize}（来自 StackOverflow 5599842）。 */
    public String formattedSize() {
        if (fileSize <= 0) return "0";
        int digitGroups = (int) (Math.log10(fileSize) / Math.log10(1024));
        // build238：钳制到 UNITS 范围。异常的 info.json（如 file_size=1e18）会让
        // digitGroups=5 越界抛 ArrayIndexOutOfBoundsException；本方法在下载页每帧
        // GUI 渲染（PackInfoButton.drawButton）中被调用且无 try/catch，一条坏数据
        // 即可让下载页打开即崩。上游同样没有钳制，我们加这道防御。
        digitGroups = Math.max(0, Math.min(digitGroups, UNITS.length - 1));
        return new DecimalFormat("#,##0.#").format(fileSize / Math.pow(1024, digitGroups))
                + " " + UNITS[digitGroups];
    }

    /** 对齐上游 {@code decorate()} 里的 {@code formatData}。 */
    public String formattedDate() {
        return DATE_FORMAT.get().format(new Date(uploadTime));
    }

    /**
     * 从 {@code info.json} 的一个数组元素解析。用工程内 {@link Json}（零依赖、
     * sealed + 模式匹配），替代上游的 Gson —— 属平台契约重写，字段语义不变。
     */
    public static SkinPackInfo fromJson(Json.Obj obj) {
        return new SkinPackInfo(
                obj.str("file_name", ""),
                num(obj.get("file_size")),
                num(obj.get("checksum")),
                num(obj.get("upload_time")),
                obj.str("name", ""),
                obj.str("version", ""),
                obj.str("url", ""),
                obj.str("desc", ""),
                obj.str("license", null),
                obj.str("website", ""),
                obj.str("keyword", ""),
                longs(obj.get("old_version")),
                obj.strings("author"),
                obj.strings("type"),
                languages(obj.get("language")));
    }

    private static long num(Json.Value value) {
        return value instanceof Json.Num n ? (long) n.value() : 0L;
    }

    private static List<Long> longs(Json.Value value) {
        if (!(value instanceof Json.Arr arr)) return List.of();
        var out = new ArrayList<Long>();
        for (Json.Value v : arr.elements()) {
            if (v instanceof Json.Num n) out.add((long) n.value());
        }
        return List.copyOf(out);
    }

    private static Map<String, Map<String, String>> languages(Json.Value value) {
        if (!(value instanceof Json.Obj obj)) return Map.of();
        var out = new LinkedHashMap<String, Map<String, String>>();
        for (var entry : obj.members().entrySet()) {
            if (entry.getValue() instanceof Json.Obj inner) {
                var m = new LinkedHashMap<String, String>();
                for (var kv : inner.members().entrySet()) {
                    if (kv.getValue() instanceof Json.Str s) m.put(kv.getKey(), s.value());
                }
                out.put(entry.getKey(), Collections.unmodifiableMap(m));
            }
        }
        return out;
    }
}
