package dev.otectus.mcaconversations.social.budget;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Bounded per-player 64-entry ring buffer guaranteeing idempotent handling of C2S journal actions
 * such as attachment claims, invitation replies, and vouch requests against network retries or double clicks.
 */
public final class ClientActionIdempotencyBuffer {

    public static final int MAX_ENTRIES_PER_PLAYER = 64;
    public static final int MAX_PLAYERS = 256;

    private final Map<UUID, Deque<String>> perPlayer = new LinkedHashMap<>();

    /**
     * Checks whether {@code actionKey} was already processed for {@code playerId}; if not, records
     * it in the bounded ring buffer and returns {@code false}. Returns {@code true} if duplicate.
     */
    public synchronized boolean isDuplicateOrRecord(UUID playerId, String actionKey) {
        if (playerId == null || actionKey == null || actionKey.isBlank()) {
            return true;
        }
        String norm = actionKey.trim();
        Deque<String> queue = perPlayer.get(playerId);
        if (queue == null) {
            if (perPlayer.size() >= MAX_PLAYERS) {
                var it = perPlayer.keySet().iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                }
            }
            queue = new ArrayDeque<>(MAX_ENTRIES_PER_PLAYER);
            perPlayer.put(playerId, queue);
        }
        if (queue.contains(norm)) {
            return true;
        }
        while (queue.size() >= MAX_ENTRIES_PER_PLAYER) {
            queue.pollFirst();
        }
        queue.addLast(norm);
        return false;
    }

    public synchronized boolean contains(UUID playerId, String actionKey) {
        if (playerId == null || actionKey == null || actionKey.isBlank()) {
            return false;
        }
        Deque<String> queue = perPlayer.get(playerId);
        return queue != null && queue.contains(actionKey.trim());
    }

    public synchronized int sizeFor(UUID playerId) {
        Deque<String> queue = playerId == null ? null : perPlayer.get(playerId);
        return queue == null ? 0 : queue.size();
    }

    public synchronized CompoundTag save() {
        CompoundTag root = new CompoundTag();
        for (Map.Entry<UUID, Deque<String>> entry : perPlayer.entrySet()) {
            ListTag list = new ListTag();
            for (String key : entry.getValue()) {
                list.add(StringTag.valueOf(key));
            }
            root.put(entry.getKey().toString(), list);
        }
        return root;
    }

    public synchronized void loadFrom(CompoundTag root) {
        perPlayer.clear();
        if (root == null) {
            return;
        }
        for (String uuidKey : root.getAllKeys()) {
            UUID playerId;
            try {
                playerId = UUID.fromString(uuidKey);
            } catch (IllegalArgumentException ignored) {
                continue;
            }
            if (!root.contains(uuidKey, Tag.TAG_LIST)) {
                continue;
            }
            ListTag list = root.getList(uuidKey, Tag.TAG_STRING);
            Deque<String> queue = new ArrayDeque<>(MAX_ENTRIES_PER_PLAYER);
            int start = Math.max(0, list.size() - MAX_ENTRIES_PER_PLAYER);
            for (int i = start; i < list.size(); i++) {
                String k = list.getString(i);
                if (!k.isBlank()) {
                    queue.addLast(k);
                }
            }
            perPlayer.put(playerId, queue);
        }
    }
}
