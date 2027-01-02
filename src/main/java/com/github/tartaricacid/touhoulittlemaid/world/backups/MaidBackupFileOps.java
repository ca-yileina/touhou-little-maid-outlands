package com.github.tartaricacid.touhoulittlemaid.world.backups;

import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 与 Minecraft / NBT 无关的备份文件原子操作，便于在零 MC 测试源集里验证失败回滚。
 * 编码器拿到的关闭操作只刷新封装流，不会提前关闭外层文件；外层在这里 fsync 后才替换目标文件。
 */
public final class MaidBackupFileOps {

    private static final String TEMP_PREFIX = ".tlm-backup-";
    private static final String TEMP_SUFFIX = ".tmp";

    private MaidBackupFileOps() {}

    @FunctionalInterface
    public interface StreamWriter {
        void write(OutputStream out) throws IOException;
    }

    @FunctionalInterface
    public interface StreamReader<T> {
        T read(InputStream in) throws IOException;
    }

    public static void writeAtomic(Path target, StreamWriter writer) throws IOException {
        Path parent = target.getParent();
        if (parent == null) throw new IOException("backup path has no parent");
        Files.createDirectories(parent);
        Path temp = Files.createTempFile(parent, TEMP_PREFIX, TEMP_SUFFIX);
        boolean moved = false;
        try {
            try (FileOutputStream file = new FileOutputStream(temp.toFile())) {
                OutputStream shielded = new FilterOutputStream(file) {
                    @Override
                    public void close() throws IOException {
                        flush();
                    }
                };
                writer.write(shielded);
                file.flush();
                file.getFD().sync();
            }
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            moved = true;
        } finally {
            if (!moved) Files.deleteIfExists(temp);
        }
    }

    public static <T> T read(Path path, long maxBytes, StreamReader<T> reader) throws IOException {
        if (path == null || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("backup file not found");
        }
        if (maxBytes > 0 && Files.size(path) > maxBytes) {
            throw new IOException("backup file is too large");
        }
        try (InputStream in = Files.newInputStream(path)) {
            return reader.read(in);
        }
    }
}
