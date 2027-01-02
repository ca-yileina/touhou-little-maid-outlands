package com.github.tartaricacid.touhoulittlemaid.playbook;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * r61 女仆备份的纯规则：写盘时机、文件名、保留份数与读取边界。
 *
 * <p>这些规则不碰 Minecraft 类，既能直接单测，也避免时间计算、轮换顺序等细节散落在
 * tick 和文件线程里。真正的实体序列化与磁盘操作分别在 {@code MaidBackupStore} 与服务层完成。
 */
public final class MaidBackupPolicy {

    private MaidBackupPolicy() {}

    public static final int DEFAULT_INTERVAL_SECONDS = 180;
    public static final int MIN_INTERVAL_SECONDS = 5;
    public static final int MAX_INTERVAL_SECONDS = 86400;
    public static final int DEFAULT_MAX_COUNT = 3;
    public static final int MIN_MAX_COUNT = 1;
    public static final int MAX_MAX_COUNT = 64;
    public static final long MAX_BACKUP_BYTES = 32L * 1024L * 1024L;

    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter
            .ofPattern("yyyy-MM-dd-HH-mm-ss")
            .withZone(ZoneOffset.UTC);
    private static final Pattern FILE_NAME = Pattern.compile(
            "\\d{4}-\\d{2}-\\d{2}-\\d{2}-\\d{2}-\\d{2}(?:-\\d+)?\\.dat");

    /** 一份已有备份的最小元数据，供轮换排序使用。 */
    public record BackupFile(String name, long capturedAt) {}

    /** 一次轮换的保留与删除清单。 */
    public record Retention(List<BackupFile> keep, List<BackupFile> delete) {}

    /** 把已校验的秒数换成 tick；范围本身受配置解析器保护，这里再挡一次非法调用。 */
    public static int intervalTicks(int seconds) {
        if (seconds < MIN_INTERVAL_SECONDS || seconds > MAX_INTERVAL_SECONDS) {
            throw new IllegalArgumentException("backup interval out of range: " + seconds);
        }
        return Math.multiplyExact(seconds, 20);
    }

    /**
     * 以 UUID 哈希在间隔内错峰；{@link Integer#MIN_VALUE} 也能得到非负偏移。
     * 使用世界总 tick，因而只随服务端推进，不受客户端时钟或现实时间影响。
     */
    public static boolean isDue(long gameTime, UUID maidId, int intervalSeconds) {
        return maidId != null && isDue(gameTime, maidId.hashCode(), intervalSeconds);
    }

    public static boolean isDue(long gameTime, int maidHash, int intervalSeconds) {
        int ticks = intervalTicks(intervalSeconds);
        int offset = Math.floorMod(maidHash, ticks);
        return Math.floorMod(gameTime, ticks) == offset;
    }

    /**
     * 生成 UTC 秒级名称；同一秒已有文件时追加 {@code -2}、{@code -3}……
     * 名称只由服务端时间生成，不拼接玩家输入。
     */
    public static String nextFileName(long capturedAt, Set<String> existing) {
        String stem = FILE_TIME.format(Instant.ofEpochMilli(capturedAt));
        int suffix = 1;
        while (true) {
            String name = stem + (suffix == 1 ? "" : "-" + suffix) + ".dat";
            if (existing == null || !existing.contains(name)) return name;
            suffix++;
        }
    }

    /** 命令参数只能是一个受控备份文件名，不能带目录或通配符。 */
    public static boolean isValidFileName(String name) {
        return name != null && FILE_NAME.matcher(name).matches();
    }

    /**
     * 按采集时间保留最新 N 份。时间相同的文件以名称倒序作确定性次序；新写入的文件由调用方
     * 明确保护，不在此处靠时间猜测。
     */
    public static Retention retention(List<BackupFile> files, int maxCount) {
        List<BackupFile> sorted = new ArrayList<>();
        if (files != null) {
            for (BackupFile file : files) {
                if (file != null && file.name() != null) sorted.add(file);
            }
        }
        sorted.sort(Comparator.comparingLong(BackupFile::capturedAt).reversed()
                .thenComparing(BackupFile::name, Comparator.reverseOrder()));
        int keepCount = Math.max(MIN_MAX_COUNT, Math.min(MAX_MAX_COUNT, maxCount));
        int boundary = Math.min(keepCount, sorted.size());
        return new Retention(List.copyOf(sorted.subList(0, boundary)),
                List.copyOf(sorted.subList(boundary, sorted.size())));
    }

    /**
     * 新备份刚成功落盘时使用：即便系统时钟回拨导致它比旧文件“更旧”，也必须保住这一份；
     * 其余名额仍按采集时间从新到旧选取，总数不超过上限。
     */
    public static Retention retentionProtected(List<BackupFile> files, int maxCount,
                                               String protectedName) {
        List<BackupFile> all = new ArrayList<>();
        if (files != null) {
            for (BackupFile file : files) {
                if (file != null && file.name() != null) all.add(file);
            }
        }
        all.sort(Comparator.comparingLong(BackupFile::capturedAt).reversed()
                .thenComparing(BackupFile::name, Comparator.reverseOrder()));
        int limit = Math.max(MIN_MAX_COUNT, Math.min(MAX_MAX_COUNT, maxCount));
        List<BackupFile> keep = new ArrayList<>();
        for (BackupFile file : all) {
            if (protectedName != null && protectedName.equals(file.name())) {
                keep.add(file);
                break;
            }
        }
        for (BackupFile file : all) {
            if (keep.size() >= limit) break;
            if (protectedName != null && protectedName.equals(file.name())) continue;
            keep.add(file);
        }
        keep.sort(Comparator.comparingLong(BackupFile::capturedAt).reversed()
                .thenComparing(BackupFile::name, Comparator.reverseOrder()));
        List<BackupFile> delete = new ArrayList<>(all);
        delete.removeAll(keep);
        return new Retention(List.copyOf(keep), List.copyOf(delete));
    }
}
