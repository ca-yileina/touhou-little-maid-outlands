package com.github.tartaricacid.touhoulittlemaid.world.backups;

import com.github.tartaricacid.touhoulittlemaid.playbook.MaidBackupPolicy;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * r61 女仆备份的磁盘层。
 *
 * <p>目录固定为 {@code maid_backups/<owner>/index.dat} 与
 * {@code maid_backups/<owner>/<maid>/<time>.dat}。备份文件是权威数据；
 * {@code index.dat} 只是列表缓存，损坏、缺项或与目录不一致时会从备份重建。
 *
 * <p>所有写入都先落同目录临时文件、fsync 后原子替换。只有备份文件写入成功才刷新索引和
 * 轮换旧文件；刚写入的备份即使遇到系统时钟回拨也不会被当作最旧项删除。
 */
public final class MaidBackupStore {

    private static final Logger LOG = LogManager.getLogger("TLM/maid-backups");
    private static final int FORMAT = 1;
    private static final String INDEX_FILE = "index.dat";
    private static final String TEMP_PREFIX = ".tlm-backup-";
    private static final String TEMP_SUFFIX = ".tmp";

    private MaidBackupStore() {}

    /** 一份可以独立恢复的备份；{@link NBTTagCompound} 是女仆实体的持久状态。 */
    public record Snapshot(UUID sourceId, UUID ownerId, String maidName, int dimension,
                           int x, int y, int z, long capturedAt, long gameTime,
                           NBTTagCompound entityTag) {
        public NBTTagCompound entityCopy() {
            return entityTag.copy();
        }
    }

    /** 展示用备份条目。 */
    public record BackupInfo(String fileName, long capturedAt) {}

    /** 女仆目录的聚合条目。 */
    public record MaidSummary(UUID maidId, String name, int dimension, int x, int y, int z,
                              long lastCapturedAt, int backupCount) {}

    private record IndexBackup(String fileName, long capturedAt) {}

    private record IndexMaid(UUID maidId, String name, int dimension, int x, int y, int z,
                             long lastCapturedAt, List<IndexBackup> backups) {}

    private record IndexData(UUID ownerId, List<IndexMaid> maids) {}

    private record ScannedEntry(BackupInfo info, Snapshot snapshot) {}

    /**
     * 写一份备份并执行轮换。只抛出“新备份没有写成功”的错误；索引刷新、清理旧文件失败会
     * 记录日志但不会把已经成功的新备份报成失败。
     */
    public static void writeSnapshot(Path backupRoot, Snapshot snapshot, int maxCount) throws IOException {
        if (backupRoot == null || snapshot == null || snapshot.sourceId() == null
                || snapshot.ownerId() == null || snapshot.entityTag() == null) {
            throw new IOException("invalid maid backup snapshot");
        }
        Path ownerDir = ownerDir(backupRoot, snapshot.ownerId());
        Path maidDir = maidDir(backupRoot, snapshot.ownerId(), snapshot.sourceId());
        Files.createDirectories(maidDir);
        cleanTemporaryFiles(ownerDir);
        cleanTemporaryFiles(maidDir);

        Set<String> existing = new HashSet<>(validFileNames(maidDir));
        String fileName = MaidBackupPolicy.nextFileName(snapshot.capturedAt(), existing);
        NBTTagCompound encoded = snapshotToNbt(snapshot);
        writeNbtAtomic(maidDir.resolve(fileName), encoded);

        try {
            rotate(backupRoot, snapshot.ownerId(), snapshot.sourceId(), fileName, maxCount);
        } catch (IOException | RuntimeException e) {
            LOG.warn("[TLM/backup] 新备份已保存，但清理旧备份失败: {}", e.getMessage());
        }
        try {
            refreshIndex(backupRoot, snapshot.ownerId());
        } catch (IOException | RuntimeException e) {
            // 索引是缓存：下次查询会对目录做一致性检查并重建。
            LOG.warn("[TLM/backup] 备份已保存，但索引刷新失败: {}", e.getMessage());
        }
    }

    /**
     * 列出某玩家的女仆。索引与目录的文件名集合一致时直接读缓存，否则扫描并重建。
     */
    public static List<MaidSummary> listMaids(Path backupRoot, UUID ownerId) throws IOException {
        if (backupRoot == null || ownerId == null) return List.of();
        Path ownerDir = ownerDir(backupRoot, ownerId);
        if (!Files.isDirectory(ownerDir, LinkOption.NOFOLLOW_LINKS)) return List.of();

        IndexData cached = readIndex(ownerDir.resolve(INDEX_FILE), ownerId);
        if (cached != null && sameFileSet(cached, ownerDir)) {
            return summarize(cached);
        }
        IndexData rebuilt = scanOwner(ownerDir, ownerId);
        try {
            writeNbtAtomic(ownerDir.resolve(INDEX_FILE), indexToNbt(rebuilt));
        } catch (IOException | RuntimeException e) {
            LOG.warn("[TLM/backup] 索引重建后写回失败: {}", e.getMessage());
        }
        return summarize(rebuilt);
    }

    /** 列出指定女仆的备份；这里直接扫描目录，结果不依赖缓存是否最新。 */
    public static List<BackupInfo> listBackups(Path backupRoot, UUID ownerId, UUID maidId)
            throws IOException {
        Path dir = maidDir(backupRoot, ownerId, maidId);
        List<BackupInfo> out = new ArrayList<>();
        for (ScannedEntry entry : scanMaidDir(dir)) out.add(entry.info());
        return out;
    }

    /**
     * 读取一份备份并验证它与命令给出的主人、女仆目录一致。文件不存在、过大、损坏、身份
     * 不匹配统一抛出 IOException，调用方只向玩家显示本地化的失败原因。
     */
    public static Snapshot readSnapshot(Path backupRoot, UUID ownerId, UUID maidId, String fileName)
            throws IOException {
        if (!MaidBackupPolicy.isValidFileName(fileName)) {
            throw new IOException("invalid backup file name");
        }
        Path path = backupPath(backupRoot, ownerId, maidId, fileName);
        Snapshot snapshot = readSnapshotFile(path);
        if (!ownerId.equals(snapshot.ownerId()) || !maidId.equals(snapshot.sourceId())) {
            throw new IOException("backup identity mismatch");
        }
        return snapshot;
    }

    private static void rotate(Path backupRoot, UUID ownerId, UUID maidId, String protectedName,
                               int maxCount) throws IOException {
        List<MaidBackupPolicy.BackupFile> files = new ArrayList<>();
        for (ScannedEntry entry : scanMaidDir(maidDir(backupRoot, ownerId, maidId))) {
            files.add(new MaidBackupPolicy.BackupFile(entry.info().fileName(),
                    entry.info().capturedAt()));
        }
        MaidBackupPolicy.Retention plan =
                MaidBackupPolicy.retentionProtected(files, maxCount, protectedName);
        Path maidDir = maidDir(backupRoot, ownerId, maidId);
        for (MaidBackupPolicy.BackupFile file : plan.delete()) {
            if (protectedName.equals(file.name())) continue;
            try {
                Files.deleteIfExists(maidDir.resolve(file.name()));
            } catch (IOException e) {
                LOG.warn("[TLM/backup] 无法删除旧备份 {}: {}", file.name(), e.getMessage());
            }
        }
    }

    private static void refreshIndex(Path backupRoot, UUID ownerId) throws IOException {
        Path ownerDir = ownerDir(backupRoot, ownerId);
        if (!Files.isDirectory(ownerDir, LinkOption.NOFOLLOW_LINKS)) return;
        writeNbtAtomic(ownerDir.resolve(INDEX_FILE), indexToNbt(scanOwner(ownerDir, ownerId)));
    }

    private static IndexData scanOwner(Path ownerDir, UUID ownerId) throws IOException {
        List<IndexMaid> maids = new ArrayList<>();
        try (DirectoryStream<Path> directories = Files.newDirectoryStream(ownerDir)) {
            for (Path directory : directories) {
                if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) continue;
                UUID maidId = canonicalUuid(directory.getFileName().toString());
                if (maidId == null) continue;
                List<ScannedEntry> entries = scanMaidDir(directory);
                if (entries.isEmpty()) continue;
                ScannedEntry latest = entries.get(0);
                Snapshot snapshot = latest.snapshot();
                List<IndexBackup> backups = new ArrayList<>();
                for (ScannedEntry entry : entries) {
                    backups.add(new IndexBackup(entry.info().fileName(), entry.info().capturedAt()));
                }
                maids.add(new IndexMaid(maidId, snapshot.maidName(), snapshot.dimension(),
                        snapshot.x(), snapshot.y(), snapshot.z(), snapshot.capturedAt(),
                        List.copyOf(backups)));
            }
        }
        maids.sort(Comparator.comparingLong(IndexMaid::lastCapturedAt).reversed()
                .thenComparing(maid -> maid.maidId().toString()));
        return new IndexData(ownerId, List.copyOf(maids));
    }

    private static List<ScannedEntry> scanMaidDir(Path dir) throws IOException {
        List<ScannedEntry> out = new ArrayList<>();
        if (dir == null || !Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) return out;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir)) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                if (!MaidBackupPolicy.isValidFileName(name)
                        || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                try {
                    Snapshot snapshot = readSnapshotFile(file);
                    out.add(new ScannedEntry(new BackupInfo(name, snapshot.capturedAt()), snapshot));
                } catch (IOException | RuntimeException e) {
                    LOG.warn("[TLM/backup] 跳过损坏备份 {}: {}", file, e.getMessage());
                }
            }
        }
        out.sort(Comparator.comparingLong((ScannedEntry e) -> e.info().capturedAt()).reversed()
                .thenComparing(e -> e.info().fileName(), Comparator.reverseOrder()));
        return out;
    }

    private static Map<String, Set<String>> diskFileSet(Path ownerDir) throws IOException {
        Map<String, Set<String>> out = new HashMap<>();
        try (DirectoryStream<Path> directories = Files.newDirectoryStream(ownerDir)) {
            for (Path directory : directories) {
                if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) continue;
                String maidName = directory.getFileName().toString();
                if (canonicalUuid(maidName) == null) continue;
                out.put(maidName, new HashSet<>(validFileNames(directory)));
            }
        }
        return out;
    }

    private static boolean sameFileSet(IndexData index, Path ownerDir) {
        try {
            Map<String, Set<String>> disk = diskFileSet(ownerDir);
            Map<String, Set<String>> cached = new HashMap<>();
            for (IndexMaid maid : index.maids()) {
                Set<String> files = new HashSet<>();
                for (IndexBackup backup : maid.backups()) files.add(backup.fileName());
                cached.put(maid.maidId().toString(), files);
            }
            return disk.equals(cached);
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static List<String> validFileNames(Path dir) throws IOException {
        List<String> out = new ArrayList<>();
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) return out;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir)) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                if (MaidBackupPolicy.isValidFileName(name)
                        && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                    out.add(name);
                }
            }
        }
        return out;
    }

    private static List<MaidSummary> summarize(IndexData index) {
        List<MaidSummary> out = new ArrayList<>();
        for (IndexMaid maid : index.maids()) {
            out.add(new MaidSummary(maid.maidId(), maid.name(), maid.dimension(),
                    maid.x(), maid.y(), maid.z(), maid.lastCapturedAt(), maid.backups().size()));
        }
        return List.copyOf(out);
    }

    private static NBTTagCompound snapshotToNbt(Snapshot snapshot) {
        NBTTagCompound root = new NBTTagCompound();
        root.setInteger("Format", FORMAT);
        root.setString("SourceUUID", snapshot.sourceId().toString());
        root.setString("OwnerUUID", snapshot.ownerId().toString());
        root.setString("MaidName", snapshot.maidName() == null ? "" : snapshot.maidName());
        root.setInteger("Dimension", snapshot.dimension());
        root.setInteger("X", snapshot.x());
        root.setInteger("Y", snapshot.y());
        root.setInteger("Z", snapshot.z());
        root.setLong("CapturedAt", snapshot.capturedAt());
        root.setLong("GameTime", snapshot.gameTime());
        root.setTag("Entity", snapshot.entityCopy());
        return root;
    }

    private static Snapshot snapshotFromNbt(NBTTagCompound root) throws IOException {
        if (root == null || root.getInteger("Format") != FORMAT || !root.hasKey("Entity", 10)) {
            throw new IOException("unsupported maid backup format");
        }
        UUID sourceId = parseUuid(root.getString("SourceUUID"));
        UUID ownerId = parseUuid(root.getString("OwnerUUID"));
        if (sourceId == null || ownerId == null) throw new IOException("missing backup identity");
        return new Snapshot(sourceId, ownerId, root.getString("MaidName"),
                root.getInteger("Dimension"), root.getInteger("X"), root.getInteger("Y"),
                root.getInteger("Z"), root.getLong("CapturedAt"), root.getLong("GameTime"),
                root.getCompoundTag("Entity"));
    }

    private static NBTTagCompound indexToNbt(IndexData index) {
        NBTTagCompound root = new NBTTagCompound();
        root.setInteger("Format", FORMAT);
        root.setString("OwnerUUID", index.ownerId().toString());
        NBTTagList maids = new NBTTagList();
        for (IndexMaid maid : index.maids()) {
            NBTTagCompound tag = new NBTTagCompound();
            tag.setString("MaidUUID", maid.maidId().toString());
            tag.setString("Name", maid.name() == null ? "" : maid.name());
            tag.setInteger("Dimension", maid.dimension());
            tag.setInteger("X", maid.x());
            tag.setInteger("Y", maid.y());
            tag.setInteger("Z", maid.z());
            tag.setLong("LastCapturedAt", maid.lastCapturedAt());
            NBTTagList backups = new NBTTagList();
            for (IndexBackup backup : maid.backups()) {
                NBTTagCompound file = new NBTTagCompound();
                file.setString("File", backup.fileName());
                file.setLong("CapturedAt", backup.capturedAt());
                backups.appendTag(file);
            }
            tag.setTag("Backups", backups);
            maids.appendTag(tag);
        }
        root.setTag("Maids", maids);
        return root;
    }

    private static IndexData readIndex(Path path, UUID expectedOwner) {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return null;
        try {
            NBTTagCompound root = readNbt(path);
            UUID owner = parseUuid(root.getString("OwnerUUID"));
            if (root.getInteger("Format") != FORMAT || !expectedOwner.equals(owner)) return null;
            List<IndexMaid> maids = new ArrayList<>();
            NBTTagList list = root.getTagList("Maids", 10);
            for (int i = 0; i < list.tagCount(); i++) {
                NBTTagCompound tag = list.getCompoundTagAt(i);
                UUID maidId = parseUuid(tag.getString("MaidUUID"));
                if (maidId == null) return null;
                List<IndexBackup> backups = new ArrayList<>();
                NBTTagList files = tag.getTagList("Backups", 10);
                for (int j = 0; j < files.tagCount(); j++) {
                    NBTTagCompound file = files.getCompoundTagAt(j);
                    String name = file.getString("File");
                    if (!MaidBackupPolicy.isValidFileName(name)) return null;
                    backups.add(new IndexBackup(name, file.getLong("CapturedAt")));
                }
                maids.add(new IndexMaid(maidId, tag.getString("Name"),
                        tag.getInteger("Dimension"), tag.getInteger("X"), tag.getInteger("Y"),
                        tag.getInteger("Z"), tag.getLong("LastCapturedAt"), List.copyOf(backups)));
            }
            return new IndexData(owner, List.copyOf(maids));
        } catch (IOException | RuntimeException e) {
            LOG.warn("[TLM/backup] 索引不可读，将从备份重建: {}", path);
            return null;
        }
    }

    private static Snapshot readSnapshotFile(Path path) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("backup file not found");
        }
        if (Files.size(path) > MaidBackupPolicy.MAX_BACKUP_BYTES) {
            throw new IOException("backup file is too large");
        }
        return snapshotFromNbt(readNbt(path));
    }

    private static NBTTagCompound readNbt(Path path) throws IOException {
        return MaidBackupFileOps.read(path, MaidBackupPolicy.MAX_BACKUP_BYTES, raw -> {
            try (DataInputStream in = new DataInputStream(new GZIPInputStream(raw))) {
                return CompressedStreamTools.read(in);
            }
        });
    }

    private static void writeNbtAtomic(Path target, NBTTagCompound tag) throws IOException {
        MaidBackupFileOps.writeAtomic(target, raw -> {
            try (GZIPOutputStream gzip = new GZIPOutputStream(raw);
                 DataOutputStream out = new DataOutputStream(gzip)) {
                CompressedStreamTools.write(tag, out);
            }
        });
    }

    private static void cleanTemporaryFiles(Path dir) {
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) return;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir)) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                if (name.startsWith(TEMP_PREFIX) && name.endsWith(TEMP_SUFFIX)) {
                    try {
                        Files.deleteIfExists(file);
                    } catch (IOException ignored) {
                        // 临时文件不会进入列表；清理失败不阻塞正常备份。
                    }
                }
            }
        } catch (IOException ignored) {
            // 同上。
        }
    }

    private static Path ownerDir(Path root, UUID ownerId) {
        if (root == null || ownerId == null) throw new IllegalArgumentException("missing owner");
        return root.toAbsolutePath().normalize().resolve(ownerId.toString());
    }

    private static Path maidDir(Path root, UUID ownerId, UUID maidId) {
        if (maidId == null) throw new IllegalArgumentException("missing maid");
        return ownerDir(root, ownerId).resolve(maidId.toString());
    }

    private static Path backupPath(Path root, UUID ownerId, UUID maidId, String fileName) throws IOException {
        Path normalizedRoot = root.toAbsolutePath().normalize();
        Path maidDir = maidDir(root, ownerId, maidId).normalize();
        Path path = maidDir.resolve(fileName).normalize();
        if (!path.getParent().equals(maidDir) || !path.startsWith(normalizedRoot)) {
            throw new IOException("backup path escaped storage root");
        }
        return path;
    }

    private static UUID canonicalUuid(String raw) {
        UUID id = parseUuid(raw);
        return id != null && id.toString().equals(raw) ? id : null;
    }

    private static UUID parseUuid(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
