package dev.otectus.mcaconversations.social.journal;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Bounded, persisted per-player ledger of delivered village-news / state-change notices.
 *
 * <p>Separates <em>announcement</em> (this player has already been hailed about revision R of
 * source event S, so neither this villager nor 19 village witnesses should repeat the unsolicited
 * teaser) from <em>understanding</em> (the underlying episode stays passively follow-upable via the
 * menu/chat until the player actually asks about it or explicitly dismisses it).
 */
public final class StateChangeNoticeLedger {

    public static final int MAX_PLAYERS = 512;
    public static final int MAX_NOTICES_PER_PLAYER = 256;

    /** Persisted record of one delivered unsolicited notice for a player. */
    public record DeliveredNotice(
            String sourceEventKey,
            String revision,
            UUID speakerId,
            UUID episodeId,
            String topic,
            String domainKey,
            long deliveredDay,
            long expiresDay,
            boolean acknowledged) {

        public DeliveredNotice {
            sourceEventKey = norm(sourceEventKey);
            revision = norm(revision);
            topic = norm(topic);
            domainKey = norm(domainKey);
        }

        public DeliveredNotice acknowledge() {
            return acknowledged ? this : new DeliveredNotice(
                    sourceEventKey, revision, speakerId, episodeId, topic, domainKey,
                    deliveredDay, expiresDay, true);
        }

        public boolean isExpired(long today) {
            return expiresDay >= 0L && today > expiresDay;
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("source", sourceEventKey);
            tag.putString("rev", revision);
            if (speakerId != null) {
                tag.putUUID("speaker", speakerId);
            }
            if (episodeId != null) {
                tag.putUUID("episode", episodeId);
            }
            tag.putString("topic", topic);
            tag.putString("domain", domainKey);
            tag.putLong("delivered", deliveredDay);
            tag.putLong("expires", expiresDay);
            tag.putBoolean("ack", acknowledged);
            return tag;
        }

        public static DeliveredNotice load(CompoundTag tag) {
            if (tag == null) {
                return null;
            }
            String source = tag.getString("source");
            String rev = tag.getString("rev");
            if (source.isBlank() || rev.isBlank()) {
                return null;
            }
            return new DeliveredNotice(
                    source,
                    rev,
                    tag.hasUUID("speaker") ? tag.getUUID("speaker") : null,
                    tag.hasUUID("episode") ? tag.getUUID("episode") : null,
                    tag.getString("topic"),
                    tag.getString("domain"),
                    tag.getLong("delivered"),
                    tag.contains("expires", Tag.TAG_LONG) ? tag.getLong("expires") : -1L,
                    tag.getBoolean("ack"));
        }
    }

    /** playerId -> (sourceEventKey -> DeliveredNotice). */
    private final Map<UUID, Map<String, DeliveredNotice>> byPlayer = new LinkedHashMap<>();

    public boolean hasDelivered(UUID playerId, String sourceEventKey, String revision) {
        if (playerId == null || sourceEventKey == null || revision == null) {
            return false;
        }
        Map<String, DeliveredNotice> map = byPlayer.get(playerId);
        if (map == null) {
            return false;
        }
        DeliveredNotice existing = map.get(norm(sourceEventKey));
        return existing != null && existing.revision().equals(norm(revision));
    }

    public boolean hasDeliveredForEpisode(UUID playerId, UUID speakerId, UUID episodeId, String revision) {
        if (playerId == null || episodeId == null || revision == null) {
            return false;
        }
        Map<String, DeliveredNotice> map = byPlayer.get(playerId);
        if (map == null) {
            return false;
        }
        String normRev = norm(revision);
        for (DeliveredNotice notice : map.values()) {
            if (episodeId.equals(notice.episodeId())
                    && (speakerId == null || speakerId.equals(notice.speakerId()))
                    && normRev.equals(notice.revision())) {
                return true;
            }
        }
        return false;
    }

    /** Records that an unsolicited notice was actually delivered to {@code playerId}. */
    public boolean recordDelivered(UUID playerId, DeliveredNotice notice) {
        if (playerId == null || notice == null || notice.sourceEventKey().isBlank() || notice.revision().isBlank()) {
            return false;
        }
        if (!byPlayer.containsKey(playerId) && byPlayer.size() >= MAX_PLAYERS) {
            Iterator<UUID> it = byPlayer.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        Map<String, DeliveredNotice> map = byPlayer.computeIfAbsent(playerId, k -> new LinkedHashMap<>());
        if (!map.containsKey(notice.sourceEventKey()) && map.size() >= MAX_NOTICES_PER_PLAYER) {
            evictOldest(map);
        }
        map.put(notice.sourceEventKey(), notice);
        return true;
    }

    /**
     * Marks any passive follow-up for {@code (playerId, speakerId, topic)} as acknowledged once the
     * player actually engages with that subject. Unrelated small talk leaves other notices intact.
     */
    public boolean acknowledgeTopic(UUID playerId, UUID speakerId, String topic) {
        if (playerId == null || topic == null || topic.isBlank()) {
            return false;
        }
        Map<String, DeliveredNotice> map = byPlayer.get(playerId);
        if (map == null || map.isEmpty()) {
            return false;
        }
        String normTopic = norm(topic);
        boolean changed = false;
        for (Map.Entry<String, DeliveredNotice> entry : map.entrySet()) {
            DeliveredNotice n = entry.getValue();
            if (!n.acknowledged()
                    && normTopic.equals(n.topic())
                    && (speakerId == null || speakerId.equals(n.speakerId()))) {
                entry.setValue(n.acknowledge());
                changed = true;
            }
        }
        return changed;
    }

    /** Returns the most recent unacknowledged passive follow-up for {@code (playerId, speakerId)}. */
    public Optional<DeliveredNotice> activeFollowUp(UUID playerId, UUID speakerId, long today) {
        if (playerId == null || speakerId == null) {
            return Optional.empty();
        }
        Map<String, DeliveredNotice> map = byPlayer.get(playerId);
        if (map == null || map.isEmpty()) {
            return Optional.empty();
        }
        DeliveredNotice best = null;
        for (DeliveredNotice notice : map.values()) {
            if (notice.acknowledged() || notice.isExpired(today) || !speakerId.equals(notice.speakerId())) {
                continue;
            }
            if (best == null || notice.deliveredDay() >= best.deliveredDay()) {
                best = notice;
            }
        }
        return Optional.ofNullable(best);
    }

    public int countForPlayer(UUID playerId) {
        Map<String, DeliveredNotice> map = playerId == null ? null : byPlayer.get(playerId);
        return map == null ? 0 : map.size();
    }

    public int pruneExpired(long today) {
        int removed = 0;
        for (Map<String, DeliveredNotice> map : byPlayer.values()) {
            for (Iterator<Map.Entry<String, DeliveredNotice>> it = map.entrySet().iterator(); it.hasNext(); ) {
                DeliveredNotice n = it.next().getValue();
                if (n.isExpired(today) && n.acknowledged()) {
                    it.remove();
                    removed++;
                }
            }
        }
        return removed;
    }

    private static void evictOldest(Map<String, DeliveredNotice> map) {
        String victim = null;
        long oldestDay = Long.MAX_VALUE;
        for (Map.Entry<String, DeliveredNotice> entry : map.entrySet()) {
            DeliveredNotice n = entry.getValue();
            long score = n.deliveredDay() - (n.acknowledged() ? 10_000L : 0L);
            if (victim == null || score < oldestDay) {
                victim = entry.getKey();
                oldestDay = score;
            }
        }
        if (victim != null) {
            map.remove(victim);
        }
    }

    public CompoundTag save() {
        CompoundTag root = new CompoundTag();
        ListTag players = new ListTag();
        for (Map.Entry<UUID, Map<String, DeliveredNotice>> entry : new TreeMap<>(byPlayer).entrySet()) {
            CompoundTag pTag = new CompoundTag();
            pTag.putUUID("player", entry.getKey());
            ListTag list = new ListTag();
            for (DeliveredNotice notice : new TreeMap<>(entry.getValue()).values()) {
                list.add(notice.save());
            }
            pTag.put("items", list);
            players.add(pTag);
        }
        root.put("players", players);
        return root;
    }

    public void loadFrom(CompoundTag root) {
        byPlayer.clear();
        if (root == null || !root.contains("players", Tag.TAG_LIST)) {
            return;
        }
        ListTag players = root.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < players.size() && byPlayer.size() < MAX_PLAYERS; i++) {
            CompoundTag pTag = players.getCompound(i);
            if (!pTag.hasUUID("player") || !pTag.contains("items", Tag.TAG_LIST)) {
                continue;
            }
            UUID playerId = pTag.getUUID("player");
            Map<String, DeliveredNotice> map = byPlayer.computeIfAbsent(playerId, k -> new LinkedHashMap<>());
            ListTag items = pTag.getList("items", Tag.TAG_COMPOUND);
            for (int j = 0; j < items.size() && map.size() < MAX_NOTICES_PER_PLAYER; j++) {
                DeliveredNotice notice = DeliveredNotice.load(items.getCompound(j));
                if (notice != null) {
                    map.put(notice.sourceEventKey(), notice);
                }
            }
        }
    }

    private static String norm(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }
}
