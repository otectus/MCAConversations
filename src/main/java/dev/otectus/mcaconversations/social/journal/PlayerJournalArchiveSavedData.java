package dev.otectus.mcaconversations.social.journal;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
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

    private static SavedData.Factory<PlayerJournalArchiveSavedData> factory() {
        return new SavedData.Factory<>(
                PlayerJournalArchiveSavedData::new,
                (tag, registries) -> load(tag),
                null);
    }

    public static PlayerJournalArchiveSavedData get(MinecraftServer server, UUID playerId) {
        return server.overworld().getDataStorage().computeIfAbsent(factory(), dataName(playerId));
    }

    public static PlayerJournalArchiveSavedData peek(MinecraftServer server, UUID playerId) {
        if (server == null || server.overworld() == null || playerId == null) {
            return null;
        }
        return server.overworld().getDataStorage().get(factory(), dataName(playerId));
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
