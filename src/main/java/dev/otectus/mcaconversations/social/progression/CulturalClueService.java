package dev.otectus.mcaconversations.social.progression;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Tracks organic cultural and heritage clues unlocked per player without stereotyping or
 * hard-locking identity to starting origins (CONV-206).
 */
public final class CulturalClueService {

    public static final int MAX_PLAYERS = 256;
    public static final int MAX_CLUES_PER_PLAYER = 64;

    private final Map<UUID, Set<String>> playerClues = new LinkedHashMap<>();

    public synchronized boolean unlockClue(UUID playerId, String clueId) {
        if (playerId == null || clueId == null || clueId.isBlank()) {
            return false;
        }
        String norm = clueId.trim().toLowerCase(Locale.ROOT);
        Set<String> set = playerClues.get(playerId);
        if (set == null) {
            if (playerClues.size() >= MAX_PLAYERS) {
                var it = playerClues.keySet().iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                }
            }
            set = new LinkedHashSet<>();
            playerClues.put(playerId, set);
        }
        if (set.size() >= MAX_CLUES_PER_PLAYER && !set.contains(norm)) {
            var it = set.iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        return set.add(norm);
    }

    public synchronized boolean hasClue(UUID playerId, String clueId) {
        if (playerId == null || clueId == null || clueId.isBlank()) {
            return false;
        }
        Set<String> set = playerClues.get(playerId);
        return set != null && set.contains(clueId.trim().toLowerCase(Locale.ROOT));
    }

    public synchronized Set<String> cluesFor(UUID playerId) {
        Set<String> set = playerId == null ? null : playerClues.get(playerId);
        return set == null ? Set.of() : Set.copyOf(set);
    }

    public synchronized CompoundTag save() {
        CompoundTag root = new CompoundTag();
        for (Map.Entry<UUID, Set<String>> e : playerClues.entrySet()) {
            ListTag list = new ListTag();
            for (String clue : new TreeSet<>(e.getValue())) {
                list.add(StringTag.valueOf(clue));
            }
            root.put(e.getKey().toString(), list);
        }
        return root;
    }

    public synchronized void loadFrom(CompoundTag root) {
        playerClues.clear();
        if (root == null) {
            return;
        }
        for (String uuidKey : root.getAllKeys()) {
            try {
                UUID id = UUID.fromString(uuidKey);
                if (root.contains(uuidKey, Tag.TAG_LIST)) {
                    ListTag list = root.getList(uuidKey, Tag.TAG_STRING);
                    Set<String> set = new LinkedHashSet<>();
                    for (int i = 0; i < list.size() && set.size() < MAX_CLUES_PER_PLAYER; i++) {
                        String c = list.getString(i).trim().toLowerCase(Locale.ROOT);
                        if (!c.isBlank()) {
                            set.add(c);
                        }
                    }
                    playerClues.put(id, set);
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
    }
}
