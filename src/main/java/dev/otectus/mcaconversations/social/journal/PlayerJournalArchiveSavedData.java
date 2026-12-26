package dev.otectus.mcaconversations.social.journal;

import net.minecraft.core.HolderLookup;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Durable per-player overflow archive for {@link SocialLifeSavedData} when a server exceeds the
 * hot in-memory player cap ({@link SocialLifeSavedData#MAX_PLAYERS_JOURNAL}). Ensures the 257th
 * player never silently destroys another player's durable journal.
 */
public final class PlayerJournalArchiveSavedData extends SavedData {

    private static final String PREFIX = "mcaconversations_journal_";

    private final Map<UUID, DisclosedNpcNote> notes = new LinkedHashMap<>();
    private long lastUpdatedDay;

    private PlayerJournalArchiveSavedData() {
    }

    public static String dataName(UUID playerId) {
        return PREFIX + playerId.toString().replace("-", "");
    }

    // The UUID filename is the durable index, including shards omitted by old bounded manifests.
    // DimensionDataStorage retains every lookup for the server lifetime, even negative lookups.
    static Path path(Path directory, UUID id) {
        return directory.resolve(dataName(id) + ".dat");
    }

    static CompoundTag read(Path directory, UUID id) {
        Path file = path(directory, id);
        if (Files.notExists(file)) {
            return null;
        }
        try {
            CompoundTag root = NbtIo.readCompressed(file, net.minecraft.nbt.NbtAccounter.create(64L << 20));
            CompoundTag data = root.getCompound("data");
            if (!(data.get("notes") instanceof ListTag list)
                    || (!list.isEmpty() && list.getElementType() != Tag.TAG_COMPOUND)
                    || (data.contains("player") && (!data.hasUUID("player") || !id.equals(data.getUUID("player"))))
                    || data.getList("notes", Tag.TAG_COMPOUND).size() != load(data).notes.size()) {
                throw new IOException("Invalid journal or mismatched player");
            }
            return data;
        } catch (IOException e) {
            // An unreadable shard must never be mistaken for an empty journal.
            throw new UncheckedIOException("Cannot read journal " + file, e);
        }
    }

    static void write(Path directory, UUID id, Map<UUID, DisclosedNpcNote> notes, long day, CompoundTag metadata) {
        Path file = path(directory, id);
        var shard = new PlayerJournalArchiveSavedData();
        shard.store(notes, day);
        CompoundTag data = shard.save(new CompoundTag());
        data.putUUID("player", id);
        data.put("metadata", metadata);
        CompoundTag root = new CompoundTag();
        root.put("data", data);
        NbtUtils.addCurrentDataVersion(root);
        try {
            Files.createDirectories(directory);
            Path tmp = Files.createTempFile(directory, dataName(id), ".tmp");
            try {
                NbtIo.writeCompressed(root, tmp);
                Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(tmp);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot archive journal " + file, e);
        }
    }

    public Map<UUID, DisclosedNpcNote> notes() {
        return Map.copyOf(notes);
    }

    public long lastUpdatedDay() {
        return lastUpdatedDay;
    }

    public void store(Map<UUID, DisclosedNpcNote> incoming, long updatedDay) {
        notes.clear();
        if (incoming != null) {
            notes.putAll(incoming);
        }
        this.lastUpdatedDay = updatedDay;
        setDirty();
    }

    public boolean isEmpty() {
        return notes.isEmpty();
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        return save(root);
    }

    public CompoundTag save(CompoundTag root) {
        root.putLong("updated", lastUpdatedDay);
        ListTag list = new ListTag();
        for (DisclosedNpcNote note : new TreeMap<>(notes).values()) {
            list.add(note.save());
        }
        root.put("notes", list);
        return root;
    }

    public static PlayerJournalArchiveSavedData load(CompoundTag root) {
        PlayerJournalArchiveSavedData data = new PlayerJournalArchiveSavedData();
        if (root == null) {
            return data;
        }
        data.lastUpdatedDay = root.getLong("updated");
        if (root.contains("notes", Tag.TAG_LIST)) {
            ListTag list = root.getList("notes", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                DisclosedNpcNote note = DisclosedNpcNote.load(list.getCompound(i));
                if (note != null) {
                    data.notes.put(note.villagerId(), note);
                }
            }
        }
        return data;
    }
}
