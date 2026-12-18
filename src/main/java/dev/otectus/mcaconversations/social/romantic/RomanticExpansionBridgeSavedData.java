package dev.otectus.mcaconversations.social.romantic;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Versioned, bounded Conversations-owned SavedData storing reconciled Romantic Expansion milestones
 * and strictly per-(player, villager) confidant disclosure states. Never touches third-party saves.
 */
public final class RomanticExpansionBridgeSavedData extends SavedData {

    public static final String DATA_NAME = "mcaconversations_romantic_bridge";
    public static final int SCHEMA_VERSION = 1;
    private static final int MAX_PLAYERS = 256;
    private static final int MAX_CONFIDANTS_PER_PLAYER = 64;
    private static final int MAX_TX_MARKERS = 64;

    public enum ListeningPreference {
        UNKNOWN,
        LISTEN,
        ADVICE
    }

    public enum UmbrellaMood {
        NONE,
        FOND,
        MISHAP
    }

    public static final class ConfidantState {
        public int confidedEngagementOccurrence = 0;
        public ListeningPreference listeningPreference = ListeningPreference.UNKNOWN;
        public int confidedWeddingOccurrence = 0;
        public int followedUpWeddingOccurrence = 0;
        public int confidedUmbrellaEpisode = 0;
        public UmbrellaMood umbrellaMood = UmbrellaMood.NONE;
        public int followedUpRainyUmbrellaEpisode = 0;
        public int confidedSeparationOccurrence = 0;

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("engOcc", confidedEngagementOccurrence);
            t.putString("pref", listeningPreference.name());
            t.putInt("wedOcc", confidedWeddingOccurrence);
            t.putInt("wedFollowOcc", followedUpWeddingOccurrence);
            t.putInt("umbEp", confidedUmbrellaEpisode);
            t.putString("umbMood", umbrellaMood.name());
            t.putInt("umbFollowEp", followedUpRainyUmbrellaEpisode);
            t.putInt("sepOcc", confidedSeparationOccurrence);
            return t;
        }

        public static ConfidantState load(CompoundTag t) {
            ConfidantState c = new ConfidantState();
            if (t == null) {
                return c;
            }
            c.confidedEngagementOccurrence = t.getInt("engOcc");
            try {
                c.listeningPreference = ListeningPreference.valueOf(t.getString("pref"));
            } catch (IllegalArgumentException ignored) {
                c.listeningPreference = ListeningPreference.UNKNOWN;
            }
            c.confidedWeddingOccurrence = t.getInt("wedOcc");
            c.followedUpWeddingOccurrence = t.getInt("wedFollowOcc");
            c.confidedUmbrellaEpisode = t.getInt("umbEp");
            try {
                c.umbrellaMood = UmbrellaMood.valueOf(t.getString("umbMood"));
            } catch (IllegalArgumentException ignored) {
                c.umbrellaMood = UmbrellaMood.NONE;
            }
            c.followedUpRainyUmbrellaEpisode = t.getInt("umbFollowEp");
            c.confidedSeparationOccurrence = t.getInt("sepOcc");
            return c;
        }
    }

    public static final class PlayerState {
        public boolean seeded = false;
        @Nullable public UUID partnerUuid;
        public String relationshipState = "single";
        public int engagementOccurrence = 0;
        public int marriageOccurrence = 0;
        public int separationOccurrence = 0;
        public long separatedDay = -1L;
        public boolean engagedViaExpansion = false;
        public int umbrellaEpisodeCount = 0;
        public long lastUmbrellaDay = -1L;
        @Nullable public UUID lastUmbrellaPartnerUuid;
        public long lastBouquetDay = -1L;
        public String lastGestureKind = "";
        public String lastRomanticEventId = "";
        public long lastRomanticEventDay = -1L;
        public final Set<String> processedTransactions = new LinkedHashSet<>();
        public final Map<UUID, ConfidantState> confidants = new LinkedHashMap<>();

        public boolean markTransaction(String key) {
            if (key == null || key.isBlank()) {
                return false;
            }
            if (processedTransactions.contains(key)) {
                return false;
            }
            if (processedTransactions.size() >= MAX_TX_MARKERS) {
                Iterator<String> it = processedTransactions.iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                }
            }
            processedTransactions.add(key);
            return true;
        }

        public ConfidantState confidant(UUID villagerUuid, boolean create) {
            ConfidantState existing = confidants.get(villagerUuid);
            if (existing != null || !create) {
                return existing;
            }
            if (confidants.size() >= MAX_CONFIDANTS_PER_PLAYER) {
                Iterator<UUID> it = confidants.keySet().iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                }
            }
            ConfidantState fresh = new ConfidantState();
            confidants.put(villagerUuid, fresh);
            return fresh;
        }

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putBoolean("seeded", seeded);
            if (partnerUuid != null) {
                t.putUUID("partner", partnerUuid);
            }
            t.putString("relState", relationshipState);
            t.putInt("engOcc", engagementOccurrence);
            t.putInt("marOcc", marriageOccurrence);
            t.putInt("sepOcc", separationOccurrence);
            t.putLong("sepDay", separatedDay);
            t.putBoolean("engExp", engagedViaExpansion);
            t.putInt("umbCount", umbrellaEpisodeCount);
            t.putLong("umbDay", lastUmbrellaDay);
            if (lastUmbrellaPartnerUuid != null) {
                t.putUUID("umbPartner", lastUmbrellaPartnerUuid);
            }
            t.putLong("bouquetDay", lastBouquetDay);
            t.putString("gesture", lastGestureKind);
            t.putString("romEvent", lastRomanticEventId);
            t.putLong("romEventDay", lastRomanticEventDay);

            ListTag txList = new ListTag();
            for (String tx : processedTransactions) {
                txList.add(StringTag.valueOf(tx));
            }
            t.put("tx", txList);

            ListTag confList = new ListTag();
            for (Map.Entry<UUID, ConfidantState> e : confidants.entrySet()) {
                CompoundTag ct = e.getValue().save();
                ct.putUUID("villager", e.getKey());
                confList.add(ct);
            }
            t.put("confidants", confList);
            return t;
        }

        public static PlayerState load(CompoundTag t) {
            PlayerState p = new PlayerState();
            if (t == null) {
                return p;
            }
            p.seeded = t.getBoolean("seeded");
            p.partnerUuid = t.hasUUID("partner") ? t.getUUID("partner") : null;
            p.relationshipState = t.getString("relState");
            if (p.relationshipState.isBlank()) {
                p.relationshipState = "single";
            }
            p.engagementOccurrence = t.getInt("engOcc");
            p.marriageOccurrence = t.getInt("marOcc");
            p.separationOccurrence = t.getInt("sepOcc");
            p.separatedDay = t.contains("sepDay", Tag.TAG_LONG) ? t.getLong("sepDay") : -1L;
            p.engagedViaExpansion = t.getBoolean("engExp");
            p.umbrellaEpisodeCount = t.getInt("umbCount");
            p.lastUmbrellaDay = t.contains("umbDay", Tag.TAG_LONG) ? t.getLong("umbDay") : -1L;
            p.lastUmbrellaPartnerUuid = t.hasUUID("umbPartner") ? t.getUUID("umbPartner") : null;
            p.lastBouquetDay = t.contains("bouquetDay", Tag.TAG_LONG) ? t.getLong("bouquetDay") : -1L;
            p.lastGestureKind = t.getString("gesture");
            p.lastRomanticEventId = t.getString("romEvent");
            p.lastRomanticEventDay = t.contains("romEventDay", Tag.TAG_LONG) ? t.getLong("romEventDay") : -1L;
            if (t.contains("tx", Tag.TAG_LIST)) {
                ListTag txList = t.getList("tx", Tag.TAG_STRING);
                for (int i = 0; i < txList.size(); i++) {
                    p.processedTransactions.add(txList.getString(i));
                }
            }
            if (t.contains("confidants", Tag.TAG_LIST)) {
                ListTag confList = t.getList("confidants", Tag.TAG_COMPOUND);
                for (int i = 0; i < confList.size(); i++) {
                    CompoundTag ct = confList.getCompound(i);
                    if (ct.hasUUID("villager")) {
                        p.confidants.put(ct.getUUID("villager"), ConfidantState.load(ct));
                    }
                }
            }
            return p;
        }
    }

    private final Map<UUID, PlayerState> players = new LinkedHashMap<>();

    private RomanticExpansionBridgeSavedData() {
    }

    public static RomanticExpansionBridgeSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(
                        RomanticExpansionBridgeSavedData::new,
                        (tag, registries) -> load(tag),
                        null),
                DATA_NAME);
    }

    public static RomanticExpansionBridgeSavedData createEmptyForTest() {
        return new RomanticExpansionBridgeSavedData();
    }

    public Optional<PlayerState> peekPlayer(@Nullable UUID playerUuid) {
        return playerUuid == null ? Optional.empty() : Optional.ofNullable(players.get(playerUuid));
    }

    public PlayerState getOrCreatePlayer(UUID playerUuid) {
        PlayerState existing = players.get(playerUuid);
        if (existing != null) {
            return existing;
        }
        if (players.size() >= MAX_PLAYERS) {
            Iterator<UUID> it = players.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        PlayerState fresh = new PlayerState();
        players.put(playerUuid, fresh);
        setDirty();
        return fresh;
    }

    public void markModified() {
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return save(tag);
    }

    public CompoundTag save(CompoundTag tag) {
        tag.putInt("schema", SCHEMA_VERSION);
        ListTag list = new ListTag();
        for (Map.Entry<UUID, PlayerState> e : players.entrySet()) {
            CompoundTag pt = e.getValue().save();
            pt.putUUID("player", e.getKey());
            list.add(pt);
        }
        tag.put("players", list);
        return tag;
    }

    public static RomanticExpansionBridgeSavedData load(CompoundTag tag) {
        RomanticExpansionBridgeSavedData data = new RomanticExpansionBridgeSavedData();
        if (tag == null || !tag.contains("players", Tag.TAG_LIST)) {
            return data;
        }
        ListTag list = tag.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag pt = list.getCompound(i);
            if (pt.hasUUID("player")) {
                data.players.put(pt.getUUID("player"), PlayerState.load(pt));
            }
        }
        return data;
    }
}
