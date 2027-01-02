package com.github.tartaricacid.touhoulittlemaid.playbook;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MaidBackupPolicyTest {

    @Test
    void intervalTicksUsesSafeBoundedRange() {
        assertEquals(3600, MaidBackupPolicy.intervalTicks(180));
        assertThrows(IllegalArgumentException.class,
                () -> MaidBackupPolicy.intervalTicks(MaidBackupPolicy.MIN_INTERVAL_SECONDS - 1));
        assertThrows(IllegalArgumentException.class,
                () -> MaidBackupPolicy.intervalTicks(MaidBackupPolicy.MAX_INTERVAL_SECONDS + 1));
    }

    @Test
    void dueTickUsesNonNegativeHashOffsetEvenForMinValue() {
        int ticks = MaidBackupPolicy.intervalTicks(5);
        for (int hash : List.of(Integer.MIN_VALUE, -1, 0, 1, Integer.MAX_VALUE)) {
            int offset = Math.floorMod(hash, ticks);
            assertTrue(MaidBackupPolicy.isDue(100L * ticks + offset, hash, 5));
            assertFalse(MaidBackupPolicy.isDue(100L * ticks + offset + 1, hash, 5));
        }
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        int offset = Math.floorMod(id.hashCode(), ticks);
        assertTrue(MaidBackupPolicy.isDue(ticks + offset, id, 5));
    }

    @Test
    void fileNameIsUtcSecondResolutionAndCollisionSafe() {
        long epoch = Instant.parse("2027-01-01T00:00:00Z").toEpochMilli();
        assertEquals("2027-01-01-00-00-00.dat",
                MaidBackupPolicy.nextFileName(epoch, Set.of()));
        assertEquals("2027-01-01-00-00-00-2.dat",
                MaidBackupPolicy.nextFileName(epoch, Set.of("2027-01-01-00-00-00.dat")));
        assertEquals("2027-01-01-00-00-00-3.dat",
                MaidBackupPolicy.nextFileName(epoch, Set.of(
                        "2027-01-01-00-00-00.dat", "2027-01-01-00-00-00-2.dat")));
    }

    @Test
    void fileNamesCannotEscapeTheMaidDirectory() {
        assertTrue(MaidBackupPolicy.isValidFileName("2027-01-01-00-00-00.dat"));
        assertTrue(MaidBackupPolicy.isValidFileName("2027-01-01-00-00-00-12.dat"));
        assertFalse(MaidBackupPolicy.isValidFileName("../../secret.dat"));
        assertFalse(MaidBackupPolicy.isValidFileName("2027-01-01-00-00-00.dat/evil"));
        assertFalse(MaidBackupPolicy.isValidFileName("index.dat"));
        assertFalse(MaidBackupPolicy.isValidFileName(null));
    }

    @Test
    void retentionKeepsNewestByTimestampNotLexicographicName() {
        var retention = MaidBackupPolicy.retention(List.of(
                new MaidBackupPolicy.BackupFile("a.dat", 100),
                new MaidBackupPolicy.BackupFile("b.dat", 300),
                new MaidBackupPolicy.BackupFile("c.dat", 200)), 2);
        assertEquals(List.of("b.dat", "c.dat"),
                retention.keep().stream().map(MaidBackupPolicy.BackupFile::name).toList());
        assertEquals(List.of("a.dat"),
                retention.delete().stream().map(MaidBackupPolicy.BackupFile::name).toList());
    }

    @Test
    void newFileIsProtectedEvenWhenClockMovedBackwards() {
        var retention = MaidBackupPolicy.retentionProtected(List.of(
                new MaidBackupPolicy.BackupFile("new.dat", 100),
                new MaidBackupPolicy.BackupFile("old.dat", 300),
                new MaidBackupPolicy.BackupFile("older.dat", 200)), 2, "new.dat");
        assertEquals(Set.of("new.dat", "old.dat"),
                Set.copyOf(retention.keep().stream().map(MaidBackupPolicy.BackupFile::name).toList()));
        assertEquals(List.of("older.dat"),
                retention.delete().stream().map(MaidBackupPolicy.BackupFile::name).toList());
    }
}
