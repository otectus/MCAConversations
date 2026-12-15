package dev.otectus.mcaconversations.social.invitation;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Per-player quiet/DND controls governing voluntary initiatives and social invitations without
 * penalizing relationships when toggled.
 */
public final class PlayerQuietPreferences {

    public static final int MAX_PLAYERS = 512;

    public record Entry(
            boolean doNotDisturb,
            Set<String> mutedSettlements,
            Set<UUID> mutedVillagers,
            boolean quietHoursOnly) {

        public static final Entry DEFAULT = new Entry(false, Set.of(), Set.of(), false);

        public Entry {
            mutedSettlements = mutedSettlements == null ? Set.of() : Set.copyOf(mutedSettlements);
            mutedVillagers = mutedVillagers == null ? Set.of() : Set.copyOf(mutedVillagers);
        }

        public boolean isSuppressedFor(UUID villagerId, Optional<String> settlementId, boolean inNightQuietHours) {
            if (doNotDisturb) {
                return true;
            }
            if (quietHoursOnly && inNightQuietHours) {
                return true;
            }
            if (villagerId != null && mutedVillagers.contains(villagerId)) {
                return true;
            }
            return settlementId != null && settlementId.isPresent()
                    && mutedSettlements.contains(settlementId.get().trim().toLowerCase(Locale.ROOT));
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putBoolean("dnd", doNotDisturb);
            tag.putBoolean("quiet_hours", quietHoursOnly);
            ListTag settlements = new ListTag();
            for (String s : new TreeSet<>(mutedSettlements)) {
                settlements.add(StringTag.valueOf(s));
            }
            tag.put("muted_settlements", settlements);
            ListTag villagers = new ListTag();
            TreeSet<String> sortedIds = new TreeSet<>();
            mutedVillagers.forEach(u -> sortedIds.add(u.toString()));
            sortedIds.forEach(s -> villagers.add(StringTag.valueOf(s)));
            tag.put("muted_villagers", villagers);
            return tag;
        }

        public static Entry load(CompoundTag tag) {
            if (tag == null) {
                return DEFAULT;
            }
            Set<String> settlements = new LinkedHashSet<>();
            if (tag.contains("muted_settlements", Tag.TAG_LIST)) {
                ListTag list = tag.getList("muted_settlements", Tag.TAG_STRING);
                for (int i = 0; i < list.size(); i++) {
                    String s = list.getString(i).trim().toLowerCase(Locale.ROOT);
                    if (!s.isBlank()) {
                        settlements.add(s);
                    }
                }
            }
            Set<UUID> villagers = new LinkedHashSet<>();
            if (tag.contains("muted_villagers", Tag.TAG_LIST)) {
                ListTag list = tag.getList("muted_villagers", Tag.TAG_STRING);
                for (int i = 0; i < list.size(); i++) {
                    try {
                        villagers.add(UUID.fromString(list.getString(i)));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            return new Entry(tag.getBoolean("dnd"), settlements, villagers, tag.getBoolean("quiet_hours"));
        }
    }

    private final Map<UUID, Entry> entries = new LinkedHashMap<>();

    public synchronized Entry get(UUID playerId) {
        return playerId == null ? Entry.DEFAULT : entries.getOrDefault(playerId, Entry.DEFAULT);
    }

    public synchronized void put(UUID playerId, Entry entry) {
        if (playerId == null || entry == null) {
            return;
        }
        if (!entries.containsKey(playerId) && entries.size() >= MAX_PLAYERS) {
            var it = entries.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        entries.put(playerId, entry);
    }

    public synchronized Entry setDoNotDisturb(UUID playerId, boolean dnd) {
        Entry cur = get(playerId);
        Entry next = new Entry(dnd, cur.mutedSettlements(), cur.mutedVillagers(), cur.quietHoursOnly());
        put(playerId, next);
        return next;
    }

    public synchronized Entry muteSettlement(UUID playerId, String settlementId, boolean mute) {
        Entry cur = get(playerId);
        Set<String> nextSettlements = new LinkedHashSet<>(cur.mutedSettlements());
        if (settlementId != null && !settlementId.isBlank()) {
            String norm = settlementId.trim().toLowerCase(Locale.ROOT);
            if (mute) {
                nextSettlements.add(norm);
            } else {
                nextSettlements.remove(norm);
            }
        }
        Entry next = new Entry(cur.doNotDisturb(), nextSettlements, cur.mutedVillagers(), cur.quietHoursOnly());
        put(playerId, next);
        return next;
    }

    public synchronized Entry muteVillager(UUID playerId, UUID villagerId, boolean mute) {
        Entry cur = get(playerId);
        Set<UUID> nextVillagers = new LinkedHashSet<>(cur.mutedVillagers());
        if (villagerId != null) {
            if (mute) {
                nextVillagers.add(villagerId);
            } else {
                nextVillagers.remove(villagerId);
            }
        }
        Entry next = new Entry(cur.doNotDisturb(), cur.mutedSettlements(), nextVillagers, cur.quietHoursOnly());
        put(playerId, next);
        return next;
    }

    public synchronized Entry setQuietHoursOnly(UUID playerId, boolean quietHoursOnly) {
        Entry cur = get(playerId);
        Entry next = new Entry(cur.doNotDisturb(), cur.mutedSettlements(), cur.mutedVillagers(), quietHoursOnly);
        put(playerId, next);
        return next;
    }

    public synchronized CompoundTag save() {
        CompoundTag root = new CompoundTag();
        for (Map.Entry<UUID, Entry> e : entries.entrySet()) {
            root.put(e.getKey().toString(), e.getValue().save());
        }
        return root;
    }

    public synchronized void loadFrom(CompoundTag root) {
        entries.clear();
        if (root == null) {
            return;
        }
        for (String uuidKey : root.getAllKeys()) {
            try {
                UUID playerId = UUID.fromString(uuidKey);
                if (root.contains(uuidKey, Tag.TAG_COMPOUND)) {
                    entries.put(playerId, Entry.load(root.getCompound(uuidKey)));
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
    }
}
