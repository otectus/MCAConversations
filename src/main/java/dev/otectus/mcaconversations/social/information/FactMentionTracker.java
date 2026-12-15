package dev.otectus.mcaconversations.social.information;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Per-speaker fact mention cooldown ledger keyed by {@code (speakerUuid, playerUuid, factId)}
 * (Runecraft Ch. 06: avoid repeating every fact on every visit unless explicitly asked or amended).
 */
public final class FactMentionTracker {

    public static final int MAX_ENTRIES = 2048;
    public static final long DEFAULT_COOLDOWN_DAYS = 2L;

    public record MentionKey(UUID speakerUuid, UUID playerUuid, String factId) {
        public MentionKey {
            factId = factId == null ? "" : factId.trim().toLowerCase(Locale.ROOT);
        }
    }

    public record MentionState(long lastMentionedMonotonicDay, int seenRevision) {
    }

    private final Map<MentionKey, MentionState> entries = Collections.synchronizedMap(
            new LinkedHashMap<>(64, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<MentionKey, MentionState> eldest) {
                    return size() > MAX_ENTRIES;
                }
            });

    public boolean shouldSuppress(
            UUID speakerUuid,
            UUID playerUuid,
            String factId,
            int currentRevision,
            long monotonicBusinessDay,
            long cooldownDays,
            boolean explicitInquiry) {
        if (explicitInquiry || speakerUuid == null || playerUuid == null || factId == null || factId.isBlank()) {
            return false;
        }
        MentionState state = entries.get(new MentionKey(speakerUuid, playerUuid, factId));
        if (state == null) {
            return false;
        }
        if (currentRevision > state.seenRevision()) {
            return false;
        }
        long elapsed = Math.max(0L, monotonicBusinessDay - state.lastMentionedMonotonicDay());
        return elapsed < Math.max(1L, cooldownDays);
    }

    public void recordMention(UUID speakerUuid, UUID playerUuid, String factId, long monotonicBusinessDay, int revision) {
        if (speakerUuid == null || playerUuid == null || factId == null || factId.isBlank()) {
            return;
        }
        entries.put(new MentionKey(speakerUuid, playerUuid, factId),
                new MentionState(Math.max(0L, monotonicBusinessDay), Math.max(0, revision)));
    }

    public Optional<MentionState> get(UUID speakerUuid, UUID playerUuid, String factId) {
        if (speakerUuid == null || playerUuid == null || factId == null || factId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(entries.get(new MentionKey(speakerUuid, playerUuid, factId)));
    }

    public int size() {
        return entries.size();
    }

    public void clear() {
        entries.clear();
    }

    public ListTag save() {
        ListTag list = new ListTag();
        synchronized (entries) {
            for (Map.Entry<MentionKey, MentionState> entry : entries.entrySet()) {
                CompoundTag row = new CompoundTag();
                row.putUUID("speaker", entry.getKey().speakerUuid());
                row.putUUID("player", entry.getKey().playerUuid());
                row.putString("fact", entry.getKey().factId());
                row.putLong("day", entry.getValue().lastMentionedMonotonicDay());
                row.putInt("rev", entry.getValue().seenRevision());
                list.add(row);
            }
        }
        return list;
    }

    public void load(ListTag list) {
        entries.clear();
        if (list == null) {
            return;
        }
        for (int i = 0; i < list.size() && i < MAX_ENTRIES; i++) {
            CompoundTag row = list.getCompound(i);
            if (!row.hasUUID("speaker") || !row.hasUUID("player")) {
                continue;
            }
            String fact = row.getString("fact");
            if (fact == null || fact.isBlank()) {
                continue;
            }
            entries.put(
                    new MentionKey(row.getUUID("speaker"), row.getUUID("player"), fact),
                    new MentionState(row.getLong("day"), row.getInt("rev")));
        }
    }
}
