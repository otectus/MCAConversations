package dev.otectus.mcaconversations.social.journal;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class JournalShardsTest {
    private static DisclosedNpcNote note(int i) {
        return new DisclosedNpcNote(new UUID(1, i), "Friend " + i, "farmer",
                null, null, null, null, "friend", null, null, 1, 2, false);
    }

    @Test
    void discoverByUuidAfterRepeatedEvictionAndRestart(@TempDir Path directory) {
        net.minecraft.SharedConstants.tryDetectVersion();
        var data = SocialLifeSavedData.createEmptyForTest();
        data.attachArchives(directory);
        for (int i = 1; i <= 4096; i++) {
            UUID player = new UUID(0, i);
            data.putNote(player, note(i), 2);
            data.setJournalRecoveryVersion(player, 2);
            data.recordTopicUnlock(player, note(i).villagerId(), "first");
        }
        for (int pass = 0; pass < 2; pass++) {
            var saved = data.save(new CompoundTag());
            assertEquals(256, saved.getList("journals", 10).size());
            assertTrue(saved.getCompound("journal_revisions").size() <= 256);
            saved.remove("archived_player_ids");
            data = SocialLifeSavedData.load(saved);
            data.attachArchives(directory);
            for (int i = 1; i <= 4096; i++) {
                UUID player = new UUID(0, i);
                assertEquals(note(i), data.note(player, note(i).villagerId()).orElseThrow());
                assertEquals(2, data.journalRecoveryVersion(player));
                assertTrue(data.hasPersistedTopicUnlock(player, note(i).villagerId(), "first"));
                if (pass == 0) data.putNote(player, note(-i), 3);
                else assertEquals(note(-i), data.note(player, note(-i).villagerId()).orElseThrow());
            }
        }
    }

    @Test
    void failedArchiveDoesNotEvictTheOriginal(@TempDir Path directory) throws Exception {
        var data = SocialLifeSavedData.createEmptyForTest();
        for (int i = 1; i <= 256; i++) data.putNote(new UUID(0, i), note(i), 1);
        var blocked = directory.resolve("blocked");
        data.attachArchives(blocked);
        Files.createFile(blocked);
        assertThrows(java.io.UncheckedIOException.class, () -> data.putNote(new UUID(0, 257), note(257), 2));
        assertEquals(note(1), data.note(new UUID(0, 1), note(1).villagerId()).orElseThrow());
    }

    @Test void legacyInlineOverflowMigratesWithoutLosingNotesOrUnlocks(@TempDir Path directory) {
        net.minecraft.SharedConstants.tryDetectVersion();
        var legacy = SocialLifeSavedData.createEmptyForTest();
        for (int i = 1; i <= 320; i++) {
            var owner = new UUID(0, i);
            legacy.putNote(owner, note(i), i);
            legacy.recordTopicUnlock(owner, note(i).villagerId(), "first");
        }
        var inline = legacy.save(new CompoundTag());
        assertEquals(64, inline.getList("journals_archive", 10).size());
        var loaded = SocialLifeSavedData.load(inline);
        loaded.attachArchives(directory);
        var saved = loaded.save(new CompoundTag());
        assertFalse(saved.contains("journals_archive"));
        assertEquals(256, saved.getList("journals", 10).size());
        var restarted = SocialLifeSavedData.load(saved);
        restarted.attachArchives(directory);
        for (int i = 1; i <= 320; i++) {
            var owner = new UUID(0, i);
            assertTrue(restarted.hasPersistedTopicUnlock(owner, note(i).villagerId(), "first"));
            assertEquals(note(i), restarted.note(owner, note(i).villagerId()).orElseThrow());
        }
    }

    @Test void malformedShardIsNeverInterpretedAsAnEmptyJournal(@TempDir Path directory) throws Exception {
        var owner = UUID.randomUUID();
        var entries = new net.minecraft.nbt.ListTag();
        entries.add(net.minecraft.nbt.StringTag.valueOf("bad note"));
        var legacy = new CompoundTag();
        legacy.put("notes", entries);
        var root = new CompoundTag();
        root.put("data", legacy);
        var file = PlayerJournalArchiveSavedData.path(directory, owner);
        net.minecraft.nbt.NbtIo.writeCompressed(root, file.toFile());
        byte[] bytes = Files.readAllBytes(file);
        var data = SocialLifeSavedData.createEmptyForTest();
        data.attachArchives(directory);
        assertThrows(java.io.UncheckedIOException.class, () -> data.putNote(owner, note(1), 2));
        assertArrayEquals(bytes, Files.readAllBytes(file));
    }

    @Test void partialLegacyJournalRecoversOnlyMissingDisclosures(@TempDir Path directory) throws Exception {
        var data = SocialLifeSavedData.createEmptyForTest();
        UUID owner = new UUID(1, 1);
        data.putNote(owner, note(1), 4);
        data.markNotePruned(owner, note(3).villagerId());
        CompoundTag legacy = new CompoundTag();
        var entries = new net.minecraft.nbt.ListTag();
        entries.add(note(1).markDeceased().save());
        entries.add(note(2).save());
        entries.add(note(3).save());
        legacy.put("notes", entries);
        var root = new CompoundTag();
        root.put("data", legacy);
        net.minecraft.nbt.NbtIo.writeCompressed(root, PlayerJournalArchiveSavedData.path(directory, owner).toFile());
        data.attachArchives(directory);
        assertEquals(note(1), data.note(owner, note(1).villagerId()).orElseThrow());
        assertEquals(note(2), data.note(owner, note(2).villagerId()).orElseThrow());
        assertTrue(data.note(owner, note(3).villagerId()).isEmpty());
        assertTrue(data.journalForPlayer(UUID.randomUUID()).isEmpty());
    }
}
