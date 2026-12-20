package com.github.tartaricacid.touhoulittlemaid.skin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * <b>运行时皮肤注册表</b> —— 对齐 26.1
 * {@code MaidModels / ChairModels} 单例与 {@code CustomPackLoader.reloadPacks()}。
 *
 * <p>关键语义（这就是「能方便换皮肤」的底层）：
 * <ul>
 *   <li>皮肤<b>不写死在 jar 里</b>，而是从 {@code tlm_custom_pack/} 动态扫描；</li>
 *   <li>下载完一个 ZIP → {@link #reload(Path)} → 新皮肤立刻出现在可切换列表；</li>
 *   <li>{@code modelId → SkinEntry} 是全局唯一索引，渲染器按实体上的
 *       {@code modelId} 查表取贴图（对齐 {@code EntityMaid.setModelId}）；</li>
 *   <li>默认包排在最前（对齐 {@code MAID_MODELS.sortPackList()}）。</li>
 * </ul>
 *
 * <p>本类零 MC 依赖：贴图以 {@code byte[]} 保存，客户端再由
 * {@code client/SkinTextureBinder} 注册成 1.12.2 的 {@code DynamicTexture}。
 * 这样服务端也能加载注册表（用于校验 modelId 合法性），不会触发
 * {@code NoClassDefFoundError}。
 */
public final class SkinPackRegistry {

    /** 默认包排最前，与 26.1 {@code sortPackList()} 一致。 */
    public static final String DEFAULT_PACK = "touhou_little_maid-1.0.0";

    private final Map<String, SkinPack.SkinEntry> byModelId = new ConcurrentHashMap<>();
    private final Map<String, SkinPack> packs = new ConcurrentHashMap<>();
    private volatile int lastErrorCount;
    /**
     * 内容版本号：每次注册/重载自增。渲染层靠它判断「皮肤表变了吗」，
     * 变了才重建 GeckoLib 的 modelId → geo 索引，避免每帧扫注册表。
     */
    private volatile int version;
    /**
     * 内置默认包（对齐 26.1 {@code CommonDefaultPack}）。{@link #reload} 清空后
     * 会重新注入，保证 {@code /tlm skin refresh} / 服务端下发 URL 之后默认模型
     * 不会被抹掉。由 Common 侧 {@link SkinPackManager#bootstrap} 设置，
     * 服务端与客户端共用同一份 id 清单。
     */
    private volatile SkinPack builtin;

    public Optional<SkinPack.SkinEntry> find(String modelId) {
        if (modelId == null) return Optional.empty();
        return Optional.ofNullable(byModelId.get(modelId));
    }

    public boolean has(String modelId) { return modelId != null && byModelId.containsKey(modelId); }

    public List<String> modelIds() {
        return byModelId.keySet().stream().sorted().toList();
    }

    public List<String> packIds() {
        return packs.keySet().stream().sorted().toList();
    }

    /** 内容版本号，用于渲染层缓存失效。 */
    public int version() { return version; }

    public int skinCount() { return byModelId.size(); }
    public int packCount() { return packs.size(); }
    public int lastErrorCount() { return lastErrorCount; }

    public Map<String, SkinPack> packs() { return Map.copyOf(packs); }

    /** 注册一个已解析的包（热加载单个包，对齐 {@code readModelFromZipFile}）。 */
    public void register(SkinPack pack) {
        if (pack == null) return;
        packs.put(pack.packId(), pack);
        for (SkinPack.SkinEntry e : pack.models()) byModelId.put(e.modelId(), e);
        version++;
    }

    /**
     * 设置内置默认包并立即注入。客户端会在 {@code preInit} 用带真实 PNG 的
     * 版本再调用一次（同一 packId 覆盖），服务端只保留 id 清单用于校验。
     */
    public void setBuiltin(SkinPack pack) {
        this.builtin = pack;
        register(pack);
    }

    public SkinPack builtin() { return builtin; }

    /** 对齐 {@code CustomPackLoader.reloadPacks()}：清空全部后重扫，再补回内置默认包。 */
    public int reload(Path packFolder) {
        byModelId.clear();
        packs.clear();
        // v91：图标是旁路仓库，跟注册表一起清空，避免已删除的包残留旧头像
        SkinPackIconStore.clear();
        lastErrorCount = 0;
        version++;
        // 内置默认包不属于磁盘上的 tlm_custom_pack/，清空后必须显式补回，
        // 否则一次 refresh 就会让换肤页回到 0 个皮肤（真实缺陷）。
        register(builtin);
        if (packFolder == null || !Files.isDirectory(packFolder)) return skinCount();

        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.list(packFolder)) {
            s.filter(p -> Files.isDirectory(p)
                    || p.getFileName().toString().endsWith(".zip")).forEach(files::add);
        } catch (IOException e) {
            lastErrorCount++;
            return skinCount();
        }

        // 默认包最前，其余按文件名（namespace）字典序，对齐上游 sortPackList
        files.sort(Comparator.comparing((Path p) -> !p.getFileName().toString().startsWith(DEFAULT_PACK))
                .thenComparing(p -> p.getFileName().toString()));

        var loaded = new ArrayList<SkinPack>();
        for (Path p : files) {
            if (p.toString().endsWith(".zip") && !SkinPackReader.isZipFile(p)) {
                lastErrorCount++;
                continue;
            }
            try {
                loaded.add(SkinPackReader.read(p));
            } catch (IOException | RuntimeException ex) {
                lastErrorCount++;
            }
        }
        loaded.forEach(this::register);
        return skinCount();
    }

    /** 本地已装 ZIP 的 CRC32 → 文件名，供 {@link SkinPackCatalog#applyLocalCrc32}。 */
    public static Map<Long, String> localCrc32(Path packFolder) {
        var m = new ConcurrentHashMap<Long, String>();
        if (packFolder == null || !Files.isDirectory(packFolder)) return m;
        try (Stream<Path> s = Files.list(packFolder)) {
            for (Path p : s.filter(Files::isRegularFile)
                    .filter(x -> x.getFileName().toString().endsWith(".zip")).toList()) {
                try {
                    m.put(crc32(Files.readAllBytes(p)), p.getFileName().toString());
                } catch (IOException ignored) {
                    // 对齐上游：损坏文件跳过，不阻断整个扫描
                }
            }
        } catch (IOException ignored) {
            // 目录不可读时返回空表
        }
        return m;
    }

    /** CRC32 以无符号 long 返回，与上游 {@code FileUtils.checksumCRC32} 一致。 */
    public static long crc32(byte[] data) {
        var crc = new java.util.zip.CRC32();
        crc.update(data);
        return crc.getValue();
    }

    public String oneLine() {
        return packCount() + " 个皮肤包 / " + skinCount() + " 个可切换皮肤"
                + (lastErrorCount > 0 ? " / " + lastErrorCount + " 个损坏包" : "");
    }
}
