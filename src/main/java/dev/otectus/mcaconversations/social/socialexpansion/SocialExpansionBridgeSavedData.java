package dev.otectus.mcaconversations.social.socialexpansion;

import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Versioned, bounded Conversations-owned SavedData storing derived continuity markers for MCA
 * Social Expansion pairs. Supports explicit per-pair purging on Delete Contact / {@code /mcasocial forget}
 * while preserving all unrelated Conversations memories.
 */
public final class SocialExpansionBridgeSavedData extends SavedData {

    public static final String DATA_NAME = "mcaconversations_social_expansion_bridge";
    public static final int SCHEMA_VERSION = 1;
    public static final ResourceLocation MEMORY_SOURCE =
            ResourceLocation.tryBuild("mcaconversations", "social_expansion");
    public static final String JOURNAL_MEM_PREFIX = "mcaconversations.journal.socialexp.";
    public static final String JOURNAL_MILESTONE_PREFIX = "mcaconversations.milestone.socialexp_";

    private static final int MAX_PLAYERS = 256;
    private static final int MAX_PAIRS_PER_PLAYER = 256;

    public static final class PairState {
        public boolean seeded = false;
        public boolean knownContact = false;
        public boolean deceasedObserved = false;
        @Nullable public UUID lastCompletedMessageId;
        public String lastCompletedChannel = "";
        @Nullable public UUID continuedMessageId;
        public long lastConflictTime = 0L;
        public long lastReconciledMomentTime = 0L;
        public boolean reconciledCheckinPending = false;
        public long reconciledCheckinDoneTime = 0L;

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putBoolean("seeded", seeded);
            t.putBoolean("knownContact", knownContact);
            t.putBoolean("deceased", deceasedObserved);
            if (lastCompletedMessageId != null) {
                t.putUUID("lastMsg", lastCompletedMessageId);
            }
            t.putString("lastChan", lastCompletedChannel);
            if (continuedMessageId != null) {
                t.putUUID("contMsg", continuedMessageId);
            }
            t.putLong("lastConf", lastConflictTime);
            t.putLong("lastRec", lastReconciledMomentTime);
            t.putBoolean("recPending", reconciledCheckinPending);
            t.putLong("recDone", reconciledCheckinDoneTime);
            return t;
        }

        public static PairState load(CompoundTag t) {
            PairState ps = new PairState();
            if (t == null) {
                return ps;
            }
            ps.seeded = t.getBoolean("seeded");
            ps.knownContact = t.getBoolean("knownContact");
            ps.deceasedObserved = t.getBoolean("deceased");
            ps.lastCompletedMessageId = t.hasUUID("lastMsg") ? t.getUUID("lastMsg") : null;
            ps.lastCompletedChannel = t.getString("lastChan");
            ps.continuedMessageId = t.hasUUID("contMsg") ? t.getUUID("contMsg") : null;
            ps.lastConflictTime = t.getLong("lastConf");
            ps.lastReconciledMomentTime = t.getLong("lastRec");
            ps.reconciledCheckinPending = t.getBoolean("recPending");
            ps.reconciledCheckinDoneTime = t.getLong("recDone");
            return ps;
        }
    }

    private final Map<UUID, Map<UUID, PairState>> byPlayer = new LinkedHashMap<>();

    private SocialExpansionBridgeSavedData() {
    }

    public static SocialExpansionBridgeSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(
                        SocialExpansionBridgeSavedData::new,
                        (tag, registries) -> load(tag),
                        null),
                DATA_NAME);
    }

    public static SocialExpansionBridgeSavedData createEmptyForTest() {
        return new SocialExpansionBridgeSavedData();
    }

    public Optional<PairState> peekPair(UUID playerUuid, UUID villagerUuid) {
        if (playerUuid == null || villagerUuid == null) {
            return Optional.empty();
        }
        Map<UUID, PairState> map = byPlayer.get(playerUuid);
        return map == null ? Optional.empty() : Optional.ofNullable(map.get(villagerUuid));
    }

    public Map<UUID, PairState> pairsForPlayer(UUID playerUuid) {
        Map<UUID, PairState> map = byPlayer.get(playerUuid);
        return map == null ? Map.of() : Map.copyOf(map);
    }

    public PairState getOrCreatePair(UUID playerUuid, UUID villagerUuid) {
        if (!byPlayer.containsKey(playerUuid) && byPlayer.size() >= MAX_PLAYERS) {
            Iterator<UUID> it = byPlayer.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        Map<UUID, PairState> map = byPlayer.computeIfAbsent(playerUuid, k -> new LinkedHashMap<>());
        PairState existing = map.get(villagerUuid);
        if (existing != null) {
            return existing;
        }
        if (map.size() >= MAX_PAIRS_PER_PLAYER) {
            Iterator<UUID> it = map.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        PairState fresh = new PairState();
        map.put(villagerUuid, fresh);
        setDirty();
        return fresh;
    }

    /**
     * Purges ALL derived Social Expansion continuity state, Social Expansion memories, and cached
     * journal links for {@code (playerUuid, villagerUuid)}, preserving unrelated Conversations state.
     */
    public boolean purgePair(
            UUID playerUuid,
            UUID villagerUuid,
            @Nullable SocialLifeSavedData lifeData,
            @Nullable SocialMemorySavedData memData) {
        boolean changed = false;
        Map<UUID, PairState> map = byPlayer.get(playerUuid);
        if (map != null && map.remove(villagerUuid) != null) {
            changed = true;
            setDirty();
        }
        if (lifeData != null) {
            changed |= lifeData.stripNoteKeysByPrefix(
                    playerUuid, villagerUuid, JOURNAL_MEM_PREFIX, JOURNAL_MILESTONE_PREFIX);
        }
        if (memData != null) {
            changed |= memData.removePairMemoriesBySource(villagerUuid, playerUuid, MEMORY_SOURCE) > 0;
        }
        return changed;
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
        ListTag playersList = new ListTag();
        for (Map.Entry<UUID, Map<UUID, PairState>> pe : byPlayer.entrySet()) {
            CompoundTag pt = new CompoundTag();
            pt.putUUID("player", pe.getKey());
            ListTag pairsList = new ListTag();
            for (Map.Entry<UUID, PairState> ve : pe.getValue().entrySet()) {
                CompoundTag vt = ve.getValue().save();
                vt.putUUID("villager", ve.getKey());
                pairsList.add(vt);
            }
            pt.put("pairs", pairsList);
            playersList.add(pt);
        }
        tag.put("players", playersList);
        return tag;
    }

    public static SocialExpansionBridgeSavedData load(CompoundTag tag) {
        SocialExpansionBridgeSavedData data = new SocialExpansionBridgeSavedData();
        if (tag == null || !tag.contains("players", Tag.TAG_LIST)) {
            return data;
        }
        ListTag playersList = tag.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < playersList.size(); i++) {
            CompoundTag pt = playersList.getCompound(i);
            if (!pt.hasUUID("player") || !pt.contains("pairs", Tag.TAG_LIST)) {
                continue;
            }
            UUID pUuid = pt.getUUID("player");
            Map<UUID, PairState> map = data.byPlayer.computeIfAbsent(pUuid, k -> new LinkedHashMap<>());
            ListTag pairsList = pt.getList("pairs", Tag.TAG_COMPOUND);
            for (int j = 0; j < pairsList.size(); j++) {
                CompoundTag vt = pairsList.getCompound(j);
                if (vt.hasUUID("villager")) {
                    map.put(vt.getUUID("villager"), PairState.load(vt));
                }
            }
        }
        return data;
    }
}
