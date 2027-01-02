package com.github.tartaricacid.touhoulittlemaid.world.backups;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.item.MaidStore;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidBackupPolicy;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * r61 女仆自动备份的服务层：服务端 tick 只负责选中和采集 NBT，所有磁盘操作在同一守护
 * 写线程执行。同一只女仆尚未开始的旧任务会被最新快照替换，避免堆积。
 */
public final class MaidBackupsManager {

    private static final Logger LOG = LogManager.getLogger("TLM/maid-backups");
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "TLM-Maid-Backups");
        thread.setDaemon(true);
        return thread;
    });
    private static final Map<String, SnapshotJob> PENDING = new ConcurrentHashMap<>();
    private static final AtomicBoolean WORKER_ACTIVE = new AtomicBoolean();

    private MaidBackupsManager() {}

    private record SnapshotJob(String key, Path root, MaidBackupStore.Snapshot snapshot) {}

    /**
     * 每 tick 的服务端入口。选中条件只看世界总 tick 与 UUID 哈希，不维护逐女仆计时器；
     * 改配置后下一 tick 就按新间隔计算，不需要迁移旧状态。
     */
    public static void tick(MinecraftServer server, EntityMaid maid) {
        if (server == null || maid == null || maid.world == null || maid.world.isRemote) return;
        UUID ownerId = maid.getOwnerId();
        if (ownerId == null || !maid.isTamed() || maid.isDead) return;
        int seconds = TouhouLittleMaid.MAID_BACKUP_INTERVAL_SECONDS;
        if (seconds < MaidBackupPolicy.MIN_INTERVAL_SECONDS
                || seconds > MaidBackupPolicy.MAX_INTERVAL_SECONDS) {
            return;
        }
        long gameTime = maid.world.getTotalWorldTime();
        if (!MaidBackupPolicy.isDue(gameTime, maid.getUniqueID(), seconds)) return;
        Path root = backupRoot(server);
        if (root == null) return;

        try {
            UUID maidId = maid.getUniqueID();
            NBTTagCompound entityTag = MaidStore.captureForBackup(maid);
            MaidBackupStore.Snapshot snapshot = new MaidBackupStore.Snapshot(
                    maidId, ownerId, maid.getName(), maid.world.provider.getDimension(),
                    maid.getPosition().getX(), maid.getPosition().getY(),
                    maid.getPosition().getZ(), System.currentTimeMillis(), gameTime, entityTag);
            String key = root + "|" + ownerId + "|" + maidId;
            PENDING.put(key, new SnapshotJob(key, root, snapshot));
            scheduleDrain();
        } catch (RuntimeException e) {
            LOG.warn("[TLM/backup] 采集女仆 {} 的快照失败: {}", maid.getUniqueID(), e.getMessage());
        }
    }

    /** 存档根目录下的固定目录；主世界不可用时明确返回 null，由调用方显示失败。 */
    public static Path backupRoot(MinecraftServer server) {
        if (server == null) return null;
        WorldServer overworld = server.getWorld(0);
        if (overworld == null || overworld.getSaveHandler() == null
                || overworld.getSaveHandler().getWorldDirectory() == null) {
            return null;
        }
        return overworld.getSaveHandler().getWorldDirectory().toPath()
                .toAbsolutePath().normalize().resolve("maid_backups");
    }

    public static CompletableFuture<List<MaidBackupStore.MaidSummary>> listMaids(
            MinecraftServer server, UUID ownerId) {
        Path root = backupRoot(server);
        return supplyIo(() -> MaidBackupStore.listMaids(root, ownerId));
    }

    public static CompletableFuture<List<MaidBackupStore.BackupInfo>> listBackups(
            MinecraftServer server, UUID ownerId, UUID maidId) {
        Path root = backupRoot(server);
        return supplyIo(() -> MaidBackupStore.listBackups(root, ownerId, maidId));
    }

    public static CompletableFuture<MaidBackupStore.Snapshot> readSnapshot(
            MinecraftServer server, UUID ownerId, UUID maidId, String fileName) {
        Path root = backupRoot(server);
        return supplyIo(() -> MaidBackupStore.readSnapshot(root, ownerId, maidId, fileName));
    }

    /**
     * 停止服务器时短暂等待已经入队的任务。提交一个屏障到单线程执行器即可排空此前的
     * 自动写入与查询；超时直接返回，不让未完成备份无限阻塞停服。
     */
    public static void awaitPending(long timeoutMillis) {
        try {
            IO.submit(() -> { }).get(Math.max(1L, timeoutMillis), TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            LOG.warn("[TLM/backup] 停服前未能在 {} ms 内排空备份任务", timeoutMillis);
        }
    }

    private static <T> CompletableFuture<T> supplyIo(IoSupplier<T> supplier) {
        try {
            return CompletableFuture.supplyAsync(() -> {
                try {
                    return supplier.get();
                } catch (IOException e) {
                    throw new CompletionException(e);
                }
            }, IO);
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private static void scheduleDrain() {
        if (!WORKER_ACTIVE.compareAndSet(false, true)) return;
        IO.execute(() -> {
            try {
                while (true) {
                    SnapshotJob job = pollOne();
                    if (job == null) break;
                    try {
                        MaidBackupStore.writeSnapshot(job.root(), job.snapshot(),
                                TouhouLittleMaid.MAID_BACKUP_MAX_COUNT);
                    } catch (IOException | RuntimeException e) {
                        LOG.warn("[TLM/backup] 保存女仆 {} 的备份失败: {}",
                                job.snapshot().sourceId(), e.getMessage());
                    }
                }
            } finally {
                WORKER_ACTIVE.set(false);
                if (!PENDING.isEmpty()) scheduleDrain();
            }
        });
    }

    private static SnapshotJob pollOne() {
        for (Map.Entry<String, SnapshotJob> entry : PENDING.entrySet()) {
            if (PENDING.remove(entry.getKey(), entry.getValue())) return entry.getValue();
        }
        return null;
    }

    @FunctionalInterface
    private interface IoSupplier<T> {
        T get() throws IOException;
    }
}
