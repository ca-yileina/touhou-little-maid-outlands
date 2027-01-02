package com.github.tartaricacid.touhoulittlemaid.world.backups;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MaidBackupFileOpsTest {

    @TempDir
    Path tempDir;

    @Test
    void atomicWriteReplacesTargetWithoutLeavingTemporaryFiles() throws Exception {
        Path target = tempDir.resolve("owner").resolve("2027-01-01-00-00-00.dat");
        MaidBackupFileOps.writeAtomic(target,
                out -> out.write("first".getBytes(StandardCharsets.UTF_8)));
        MaidBackupFileOps.writeAtomic(target,
                out -> out.write("second".getBytes(StandardCharsets.UTF_8)));

        assertEquals("second", Files.readString(target));
        try (var files = Files.list(target.getParent())) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void failedWriteKeepsOldTargetAndCleansTempFile() throws Exception {
        Path target = tempDir.resolve("backup.dat");
        byte[] old = "old".getBytes(StandardCharsets.UTF_8);
        Files.write(target, old);

        assertThrows(IOException.class, () -> MaidBackupFileOps.writeAtomic(target, out -> {
            out.write("partial".getBytes(StandardCharsets.UTF_8));
            throw new IOException("disk full");
        }));

        assertArrayEquals(old, Files.readAllBytes(target));
        assertTrue(Files.list(tempDir).noneMatch(p -> p.getFileName().toString().endsWith(".tmp")));
    }

    @Test
    void readEnforcesSizeLimitBeforeDecoding() throws Exception {
        Path target = tempDir.resolve("large.dat");
        byte[] data = new byte[32];
        Arrays.fill(data, (byte) 7);
        Files.write(target, data);

        IOException error = assertThrows(IOException.class,
                () -> MaidBackupFileOps.read(target, 16, in -> in.readAllBytes()));
        assertTrue(error.getMessage().contains("too large"));
        assertArrayEquals(data, MaidBackupFileOps.read(target, 32, in -> in.readAllBytes()));
    }
}
