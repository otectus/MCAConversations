package dev.otectus.mcaconversations.social.journal;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.api.v1.model.RelationshipView;
import dev.otectus.mcaconversations.api.v1.model.SocialJournalSummaryView;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatPersons;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver;
import dev.otectus.mcaconversations.compat.policy.AudienceNames;
import dev.otectus.mcaconversations.compat.policy.CorrespondencePolicy;
import dev.otectus.mcaconversations.history.ConversationHistorySavedData;
import dev.otectus.mcaconversations.history.ConversationHistoryStore;
import dev.otectus.mcaconversations.history.PairHistory;
import dev.otectus.mcaconversations.history.VillagerHistory;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import dev.otectus.mcaconversations.network.OpenSocialJournalS2CPacket;
import dev.otectus.mcaconversations.network.SocialJournalSyncS2CPacket;
import dev.otectus.mcaconversations.network.SocialRunecraftSyncS2CPacket;
import dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator;
import dev.otectus.mcaconversations.social.chronicle.PerspectiveVoiceRenderer;
import dev.otectus.mcaconversations.social.chronicle.ReturnSummaryService;
import dev.otectus.mcaconversations.social.clock.SocialClockGovernor;
import dev.otectus.mcaconversations.social.correspondence.LetterRecord;
import dev.otectus.mcaconversations.social.correspondence.LetterSenders;
import dev.otectus.mcaconversations.social.institution.SiteInstitutionSavedData;
import dev.otectus.mcaconversations.social.invitation.InvitationRecord;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import dev.otectus.mcaconversations.social.relationship.RelationshipRole;
import dev.otectus.mcaconversations.social.relationship.RelationshipService;
import dev.otectus.mcaconversations.social.standing.SixAudienceStandingResolver;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * Restrained player social journal service recording strictly what villagers have actually shared
 * or disclosed. Never exposes hidden personality numbers, private secrets, or raw score meters.
 */
public final class SocialJournalService {

    /** Kind of verified contact boundary updating the player's Known People list. */
    public enum ContactKind {
        /** A player-directed spoken reply in dialogue cards, classic MCA, cinematic, or Chat Mode. */
        SPOKEN_EXCHANGE,
        /** An accepted gift given directly by the player. */
        ACCEPTED_GIFT,
        /** An authoritative MCA engagement, marriage, or family relationship link. */
        RELATIONSHIP_LINK
    }

    /** Projection of a stored note for one viewer (applies AudienceNames / Persona masking on read). */
    public record NotePresentation(boolean visible, String displayName, String settlementName) {
        public static NotePresentation passthrough(DisclosedNpcNote note) {
            return new NotePresentation(true, note.displayName(), note.lastKnownSettlement().orElse(""));
        }
    }

    /** Bounded diagnostic summary for {@code /conversations journal inspect}. */
    public record RecoveryReport(
            int recoveredFromHistory,
            int recoveredFromPartner,
            int pendingUnloaded,
            int totalNotes) {
    }

    /** Bounded per-player trace of the last contact upsert/skip for diagnostics. */
    public record ContactTrace(String source, String outcome, long gameTick, int noteCountAfter) {
    }

    private static final int MAX_DEDUPE_ENTRIES = 1024;
    private static final int MAX_TRACE_PLAYERS = 256;
    private static final int MAX_NOTES_BUDGET_RESERVE_BYTES = 4096;

    /** (player|canonicalNpc|kind) -> last gameTick recorded; deduplicates multi-callback turns. */
    private static final Map<String, Long> RECENT_CONTACTS = Collections.synchronizedMap(
            new LinkedHashMap<>(128, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
                    return size() > MAX_DEDUPE_ENTRIES;
                }
            });

    private static final Map<UUID, ContactTrace> LAST_TRACE = Collections.synchronizedMap(
            new LinkedHashMap<>(64, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<UUID, ContactTrace> eldest) {
                    return size() > MAX_TRACE_PLAYERS;
                }
            });

    private static final Comparator<DisclosedNpcNote> STABLE_NOTE_ORDER = Comparator
            .comparingLong(DisclosedNpcNote::lastSpokenDay).reversed()
            .thenComparing(Comparator.comparingLong(DisclosedNpcNote::firstMetDay).reversed())
            .thenComparing(n -> n.displayName() == null ? "" : n.displayName().toLowerCase(Locale.ROOT))
            .thenComparing(DisclosedNpcNote::villagerId);

    private SocialJournalService() {
    }

    public static void reset() {
        RECENT_CONTACTS.clear();
        LAST_TRACE.clear();
    }

    public static Optional<ContactTrace> lastContactTrace(UUID playerId) {
        return playerId == null ? Optional.empty() : Optional.ofNullable(LAST_TRACE.get(playerId));
    }

    /**
     * Single server-side contact upsert at the verified interaction success boundary.
     * Covers GUI dialogue cards, classic MCA replies, cinematic, Chat Mode, accepted gifts,
     * and verified companion interactions without duplicating or leaking restricted actors.
     */
    public static boolean recordInteractionContact(Entity villager, ServerPlayer player, ContactKind kind) {
        if (villager == null || player == null || kind == null
                || player.hasDisconnected() || villager.level() == null || villager.level().isClientSide()) {
            return false;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        long nowTick = server.overworld().getGameTime();
        // Exclude non-social / hostile / suspended / visual-only / non-permitted MobCompat actors.
        if (!isJournalEligibleSpeaker(villager, player)) {
            recordTrace(player.getUUID(), kind.name(), "skipped:ineligible_speaker", nowTick,
                    SocialLifeSavedData.get(server).journalForPlayer(player.getUUID()).size());
            return false;
        }

        UUID canonicalId = resolveCanonicalCharacterId(villager);
        String dedupeKey = player.getUUID() + "|" + canonicalId + "|" + kind.name();
        Long lastTick = RECENT_CONTACTS.get(dedupeKey);
        if (lastTick != null && lastTick == nowTick) {
            return false;
        }
        RECENT_CONTACTS.put(dedupeKey, nowTick);

        ServerLevel level = player.serverLevel();
        long today = WorldClock.gameDay(server);
        SocialLifeSavedData data = SocialLifeSavedData.get(server);
        data.removePendingRecoveryRef(player.getUUID(), canonicalId);

        String displayName = resolveSafeDisplayName(villager, player);
        String profession = resolveProfessionToken(villager);
        Optional<String> settlement = resolveSafeSettlement(villager, player);
        String relLabel = resolveAuthoritativeRelationshipLabel(level, villager, canonicalId, player);

        boolean spoken = kind == ContactKind.SPOKEN_EXCHANGE;
        DisclosedNpcNote updated = recordDisclosurePure(
                data,
                player.getUUID(),
                canonicalId,
                displayName,
                profession,
                settlement,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                relLabel,
                today,
                spoken,
                today,
                spoken ? today : DisclosedNpcNote.UNKNOWN_DAY,
                false);

        int count = data.journalForPlayer(player.getUUID()).size();
        recordTrace(player.getUUID(), kind.name(), "upserted", nowTick, count);
        if (McaConversationsConfig.COMMON.debugLogging.get()) {
            McaConversations.LOGGER.debug(
                    "SocialJournal contact upsert: source={}, player={}, person={}, rel={}, notes={}",
                    kind, shortId(player.getUUID()), shortId(canonicalId), updated.relationshipLabelKey(), count);
        }
        return true;
    }

    private static boolean isJournalEligibleSpeaker(Entity villager, ServerPlayer player) {
        if (villager == null || !villager.isAlive() || villager.isRemoved()) {
            return false;
        }
        if (MobCompatBridge.isLoaded()) {
            if (MobCompatPersons.isNonSocialPerson(villager) && !MobCompatBridge.isCalmlySurrendered(villager)) {
                return false;
            }
            Optional<Boolean> maySocialize = MobCompatBridge.maySocialize(villager, player);
            if (maySocialize.isPresent() && !maySocialize.get()) {
                return false;
            }
        }
        return McaCompat.isMcaVillager(villager) || MobCompatResolver.profileOf(villager).isPresent();
    }

    public static UUID resolveCanonicalCharacterId(Entity villager) {
        if (villager == null) {
            return new UUID(0L, 0L);
        }
        return MobCompatBridge.canonicalCharacterUuid(villager).orElse(villager.getUUID());
    }

    private static String resolveSafeDisplayName(Entity villager, ServerPlayer player) {
        String raw = McaCompat.getVillagerName(villager)
                .filter(s -> !s.isBlank())
                .orElseGet(() -> {
                    Component comp = villager.getDisplayName();
                    return comp == null ? "" : comp.getString();
                });
        if (raw.isBlank()) {
            return "Villager";
        }
        return AudienceNames.forViewer(player, raw).orElse(LetterSenders.NEUTRAL_KEY);
    }

    private static Optional<String> resolveSafeSettlement(Entity villager, ServerPlayer player) {
        Optional<String> raw = McaCompat.getHomeVillageName(villager).filter(s -> !s.isBlank());
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        return AudienceNames.forViewer(player, raw.get()).filter(s -> !s.isBlank());
    }

    private static String resolveProfessionToken(Entity villager) {
        Optional<String> mobCompatRole = MobCompatResolver.profileOf(villager)
                .map(p -> p.subRole().id());
        if (mobCompatRole.isPresent()) {
            return mobCompatRole.get();
        }
        Optional<String> profId = McaCompat.getProfessionId(villager).filter(s -> !s.isBlank());
        if (profId.isPresent()) {
            String raw = profId.get();
            int colon = raw.indexOf(':');
            return colon >= 0 ? raw.substring(colon + 1) : raw;
        }
        return McaCompat.getProfessionText(villager)
                .map(Component::getString)
                .filter(s -> !s.isBlank())
                .orElse("villager");
    }

    private static String resolveAuthoritativeRelationshipLabel(
            ServerLevel level,
            Entity villager,
            UUID canonicalId,
            ServerPlayer player) {
        UUID playerId = player.getUUID();
        if (McaCompat.isMarriedToPlayer(villager, playerId)) {
            return "spouse";
        }
        if (McaCompat.isEngagedWith(villager, playerId) || McaCompat.isPromisedTo(villager, playerId)) {
            return "engaged";
        }
        McaCompat.PlayerPartnerView partner = McaCompat.playerPartner(player);
        if (partner.partnerUuid().map(id -> id.equals(canonicalId) || id.equals(villager.getUUID())).orElse(false)) {
            if (partner.marriedToVillager()) {
                return "spouse";
            }
            if (partner.engagedWithVillager()) {
                return "engaged";
            }
        }
        if (McaCompat.getParents(level, canonicalId).contains(playerId)
                || McaCompat.getChildren(level, canonicalId).contains(playerId)
                || McaCompat.getSiblings(level, canonicalId).contains(playerId)) {
            return "family_member";
        }
        RelationshipView rel = RelationshipService.inspect(level.getServer(), villager, player);
        String described = describeRelationship(rel);
        if (!"stranger".equals(described)) {
            return described;
        }
        return "acquaintance";
    }

    public static void recordDisclosure(
            ServerLevel level,
            UUID villagerId,
            ServerPlayer player,
            String displayName,
            String knownProfession,
            Optional<String> settlementName,
            Optional<String> disclosedInterest,
            Optional<String> disclosedAmbition,
            Optional<String> familyLink,
            Optional<String> sharedMemoryKey,
            Optional<String> milestoneKey) {
        if (level == null || level.getServer() == null || villagerId == null || player == null) {
            return;
        }
        Entity loaded = level.getEntity(villagerId);
        UUID canonicalId = loaded != null ? resolveCanonicalCharacterId(loaded) : villagerId;
        long today = WorldClock.gameDay(level.getServer());
        SocialLifeSavedData data = SocialLifeSavedData.get(level.getServer());
        String relLabel;
        if (loaded != null) {
            relLabel = resolveAuthoritativeRelationshipLabel(level, loaded, canonicalId, player);
        } else {
            RelationshipView rel = RelationshipService.inspectById(level, canonicalId, player.getUUID())
                    .orElse(null);
            relLabel = describeRelationship(rel);
            if ("stranger".equals(relLabel)) {
                McaCompat.PlayerPartnerView partner = McaCompat.playerPartner(player);
                if (partner.partnerUuid().map(canonicalId::equals).orElse(false)) {
                    relLabel = partner.marriedToVillager() ? "spouse" : "engaged";
                }
            }
        }
        String maskedName = (displayName != null && !displayName.isBlank())
                ? AudienceNames.forViewer(player, displayName).orElse(LetterSenders.NEUTRAL_KEY)
                : displayName;
        Optional<String> maskedSettlement = settlementName == null ? Optional.empty()
                : settlementName.flatMap(s -> AudienceNames.forViewer(player, s)).filter(s -> !s.isBlank());

        recordDisclosurePure(
                data,
                player.getUUID(),
                canonicalId,
                maskedName,
                knownProfession,
                maskedSettlement,
                disclosedInterest,
                disclosedAmbition,
                familyLink,
                sharedMemoryKey,
                milestoneKey,
                relLabel,
                today,
                true,
                today,
                today,
                false);
    }

    /** Backwards-compatible 13-argument pure disclosure writer (treats call as spoken on {@code today}). */
    public static DisclosedNpcNote recordDisclosurePure(
            SocialLifeSavedData data,
            UUID playerId,
            UUID villagerId,
            String displayName,
            String knownProfession,
            Optional<String> settlementName,
            Optional<String> disclosedInterest,
            Optional<String> disclosedAmbition,
            Optional<String> familyLink,
            Optional<String> sharedMemoryKey,
            Optional<String> milestoneKey,
            String relationshipLabelKey,
            long today) {
        return recordDisclosurePure(
                data, playerId, villagerId, displayName, knownProfession, settlementName,
                disclosedInterest, disclosedAmbition, familyLink, sharedMemoryKey, milestoneKey,
                relationshipLabelKey, today, true, today, today, false);
    }

    /**
     * Full pure disclosure/contact merger preserving day 0, explicit {@link DisclosedNpcNote#UNKNOWN_DAY},
     * non-spoken contact updates (gifts/engagement/recovery), and never downgrading known relationships
     * to {@code "stranger"}.
     */
    public static DisclosedNpcNote recordDisclosurePure(
            SocialLifeSavedData data,
            UUID playerId,
            UUID villagerId,
            String displayName,
            String knownProfession,
            Optional<String> settlementName,
            Optional<String> disclosedInterest,
            Optional<String> disclosedAmbition,
            Optional<String> familyLink,
            Optional<String> sharedMemoryKey,
            Optional<String> milestoneKey,
            String relationshipLabelKey,
            long today,
            boolean updateLastSpoken,
            long incomingFirstMetDay,
            long incomingLastSpokenDay,
            boolean backfill) {
        Optional<DisclosedNpcNote> existingOpt = data.note(playerId, villagerId);
        DisclosedNpcNote existing = existingOpt.orElse(null);

        String resolvedName;
        if (backfill && existing != null && !existing.displayName().isBlank()) {
            resolvedName = existing.displayName();
        } else {
            resolvedName = (displayName != null && !displayName.isBlank())
                    ? displayName
                    : (existing != null && !existing.displayName().isBlank() ? existing.displayName() : "Villager");
        }

        String resolvedProf = (knownProfession != null && !knownProfession.isBlank()
                && (!"villager".equals(knownProfession) || existing == null || existing.knownProfession().isBlank()))
                ? knownProfession
                : (existing != null && !existing.knownProfession().isBlank() ? existing.knownProfession() : "villager");

        Optional<String> resolvedSettlement = (settlementName != null && settlementName.isPresent()
                && !settlementName.get().isBlank())
                ? settlementName
                : (existing != null ? existing.lastKnownSettlement() : Optional.empty());

        Set<String> interests = existing == null
                ? new LinkedHashSet<>() : new LinkedHashSet<>(existing.disclosedInterests());
        if (disclosedInterest != null) {
            disclosedInterest.filter(s -> !s.isBlank()).ifPresent(interests::add);
        }

        Optional<String> resolvedAmbition = (disclosedAmbition != null && disclosedAmbition.isPresent()
                && !disclosedAmbition.get().isBlank())
                ? disclosedAmbition
                : (existing != null ? existing.disclosedAmbition() : Optional.empty());

        Set<String> family = existing == null
                ? new LinkedHashSet<>() : new LinkedHashSet<>(existing.knownFamilyLinks());
        if (familyLink != null) {
            familyLink.filter(s -> !s.isBlank()).ifPresent(family::add);
        }

        List<String> memories = existing == null
                ? new ArrayList<>() : new ArrayList<>(existing.sharedMemoryKeys());
        if (sharedMemoryKey != null && sharedMemoryKey.isPresent() && !sharedMemoryKey.get().isBlank()) {
            String key = sharedMemoryKey.get();
            if (!memories.contains(key)) {
                memories.add(key);
                while (memories.size() > DisclosedNpcNote.MAX_SHARED_MEMORY_KEYS) {
                    memories.remove(0);
                }
            }
        }

        List<String> milestones = existing == null
                ? new ArrayList<>() : new ArrayList<>(existing.milestoneKeys());
        if (milestoneKey != null && milestoneKey.isPresent() && !milestoneKey.get().isBlank()) {
            String key = milestoneKey.get();
            if (!milestones.contains(key)) {
                milestones.add(key);
                while (milestones.size() > DisclosedNpcNote.MAX_MILESTONE_KEYS) {
                    milestones.remove(0);
                }
            }
        }

        // Preserve day 0 (>= 0L) and UNKNOWN_DAY (-1L); keep earliest trustworthy first meeting.
        long existingFirst = existing == null ? DisclosedNpcNote.UNKNOWN_DAY : existing.firstMetDay();
        long firstMet;
        if (existingFirst >= 0L && incomingFirstMetDay >= 0L) {
            firstMet = Math.min(existingFirst, incomingFirstMetDay);
        } else if (existingFirst >= 0L) {
            firstMet = existingFirst;
        } else {
            firstMet = incomingFirstMetDay >= 0L ? incomingFirstMetDay : DisclosedNpcNote.UNKNOWN_DAY;
        }

        // Only advance lastSpokenDay on actual spoken exchanges or known historical talk dates.
        long existingSpoken = existing == null ? DisclosedNpcNote.UNKNOWN_DAY : existing.lastSpokenDay();
        long lastSpoken;
        if (updateLastSpoken && incomingLastSpokenDay >= 0L) {
            lastSpoken = existingSpoken >= 0L
                    ? Math.max(existingSpoken, incomingLastSpokenDay)
                    : incomingLastSpokenDay;
        } else if (backfill && incomingLastSpokenDay >= 0L) {
            lastSpoken = existingSpoken >= 0L
                    ? Math.max(existingSpoken, incomingLastSpokenDay)
                    : incomingLastSpokenDay;
        } else {
            lastSpoken = existingSpoken;
        }

        String safeRelLabel = mergeRelationshipLabel(
                existing == null ? null : existing.relationshipLabelKey(),
                relationshipLabelKey,
                backfill);

        DisclosedNpcNote next = new DisclosedNpcNote(
                villagerId,
                resolvedName,
                resolvedProf,
                resolvedSettlement,
                interests,
                resolvedAmbition,
                family,
                safeRelLabel,
                memories,
                milestones,
                firstMet,
                lastSpoken,
                existing != null && existing.deceased());
        if (backfill) {
            data.putBackfilledNote(playerId, next, Math.max(0L, today));
        } else {
            data.putNote(playerId, next, Math.max(0L, today));
        }
        return next;
    }

    /**
     * Merges relationship labels without overwriting an authoritative or established relationship
     * with absent/{@code "stranger"} information, while still allowing live transitions (e.g.
     * breakup/divorce changing {@code "spouse"}/{@code "engaged"} back to {@code "acquaintance"}
     * or {@code "rival"} on a live non-backfill interaction).
     */
    static String mergeRelationshipLabel(String existing, String incoming, boolean backfill) {
        String normIncoming = incoming == null ? "" : incoming.trim().toLowerCase(Locale.ROOT);
        String normExisting = existing == null ? "" : existing.trim().toLowerCase(Locale.ROOT);
        if (normIncoming.isEmpty() || "stranger".equals(normIncoming)) {
            if (!normExisting.isEmpty() && !"stranger".equals(normExisting)) {
                return normExisting;
            }
            return "acquaintance";
        }
        if (backfill && !normExisting.isEmpty() && !"stranger".equals(normExisting)
                && "acquaintance".equals(normIncoming)) {
            return normExisting;
        }
        return normIncoming;
    }

    // --- Existing-save journal recovery (idempotent, non-creating, zero progression) --------------

    /** Runs idempotent existing-save recovery for {@code player} if not yet completed or pending refs exist. */
    public static RecoveryReport reconcilePlayerJournalIfNeeded(ServerPlayer player) {
        if (player == null || player.getServer() == null || player.hasDisconnected()) {
            return new RecoveryReport(0, 0, 0, 0);
        }
        MinecraftServer server = player.getServer();
        SocialLifeSavedData life = SocialLifeSavedData.get(server);
        UUID playerId = player.getUUID();
        boolean needsFull = life.journalRecoveryVersion(playerId) < SocialLifeSavedData.CURRENT_JOURNAL_RECOVERY_VERSION;
        Set<UUID> pending = life.pendingRecoveryRefs(playerId);
        if (!needsFull && pending.isEmpty()) {
            // Still verify authoritative partner link in case engagement happened via pure MCA since last sync.
            int partnerRecovered = recoverAuthoritativePartner(server, player, life);
            return new RecoveryReport(0, partnerRecovered, 0, life.journalForPlayer(playerId).size());
        }
        return reconcilePlayerJournal(player);
    }

    /**
     * Bounded, resumable, idempotent reconciliation for existing 2.0.2/2.0.3 or MCA-only saves.
     * Reads history strictly via non-creating accessors, never forces chunk loads, and never
     * grants hearts, quests, greetings, timers, or news consumption.
     */
    public static RecoveryReport reconcilePlayerJournal(ServerPlayer player) {
        if (player == null || player.getServer() == null) {
            return new RecoveryReport(0, 0, 0, 0);
        }
        MinecraftServer server = player.getServer();
        ServerLevel level = player.serverLevel();
        SocialLifeSavedData life = SocialLifeSavedData.get(server);
        UUID playerId = player.getUUID();
        long today = WorldClock.gameDay(server);

        int recoveredPartner = recoverAuthoritativePartner(server, player, life);
        int recoveredHistory = 0;

        Optional<ConversationHistorySavedData> histOpt = ConversationHistorySavedData.peek(server);
        if (histOpt.isPresent()) {
            ConversationHistoryStore store = histOpt.get().store();
            recoveredHistory = reconcileFromHistoryStorePure(
                    life,
                    store,
                    playerId,
                    today,
                    villagerId -> resolveRecoveryMetadata(server, level, player, villagerId));
        }

        // Retry any previously pending unloaded references.
        for (UUID pendingId : new ArrayList<>(life.pendingRecoveryRefs(playerId))) {
            RecoveryMetadata meta = resolveRecoveryMetadata(server, level, player, pendingId);
            if (meta != null && meta.authoritativeNameAvailable()) {
                Optional<PairHistory> pair = histOpt.flatMap(h -> h.peek(pendingId))
                        .flatMap(vh -> vh.peekPair(playerId));
                long spokenDay = pair.map(PairHistory::lastTalkedDay).filter(OptionalLong::isPresent)
                        .map(OptionalLong::getAsLong).orElse(DisclosedNpcNote.UNKNOWN_DAY);
                recordDisclosurePure(
                        life, playerId, meta.canonicalId(), meta.displayName(), meta.profession(),
                        meta.settlement(), Optional.empty(), Optional.empty(), Optional.empty(),
                        Optional.empty(), Optional.empty(), meta.relationshipLabel(),
                        today, false, spokenDay, spokenDay, true);
                if (meta.deceased()) {
                    life.onVillagerRemoved(meta.canonicalId());
                }
                life.removePendingRecoveryRef(playerId, pendingId);
            }
        }

        life.setJournalRecoveryVersion(playerId, SocialLifeSavedData.CURRENT_JOURNAL_RECOVERY_VERSION);
        return new RecoveryReport(
                recoveredHistory,
                recoveredPartner,
                life.pendingRecoveryRefs(playerId).size(),
                life.journalForPlayer(playerId).size());
    }

    /** Metadata resolved non-destructively (no chunk loading) for an existing-save contact. */
    public record RecoveryMetadata(
            UUID canonicalId,
            String displayName,
            String profession,
            Optional<String> settlement,
            String relationshipLabel,
            boolean authoritativeNameAvailable,
            boolean deceased) {
    }

    /** Pure, deterministic history-store reconciliation testable without a live Minecraft server. */
    public static int reconcileFromHistoryStorePure(
            SocialLifeSavedData life,
            ConversationHistoryStore store,
            UUID playerId,
            long today,
            Function<UUID, RecoveryMetadata> metadataResolver) {
        if (life == null || store == null || playerId == null || metadataResolver == null) {
            return 0;
        }
        int recovered = 0;
        for (UUID villagerId : store.villagerIds()) {
            Optional<VillagerHistory> vhOpt = store.peek(villagerId);
            if (vhOpt.isEmpty()) {
                continue;
            }
            Optional<PairHistory> pairOpt = vhOpt.get().peekPair(playerId);
            if (pairOpt.isEmpty() || !hasAuthoritativeContactEvidence(pairOpt.get())) {
                continue;
            }
            PairHistory pair = pairOpt.get();
            if (life.isNotePruned(playerId, villagerId)) {
                continue;
            }
            long firstMet = pair.firstMetDay().isPresent()
                    ? pair.firstMetDay().getAsLong()
                    : (pair.lastTalkedDay().isPresent()
                            ? pair.lastTalkedDay().getAsLong()
                            : DisclosedNpcNote.UNKNOWN_DAY);
            long lastTalked = pair.lastTalkedDay().isPresent()
                    ? pair.lastTalkedDay().getAsLong()
                    : DisclosedNpcNote.UNKNOWN_DAY;
            RecoveryMetadata meta = metadataResolver.apply(villagerId);
            if (meta == null) {
                life.addPendingRecoveryRef(playerId, villagerId);
                continue;
            }
            UUID canonicalId = meta.canonicalId() != null ? meta.canonicalId() : villagerId;
            if (life.isNotePruned(playerId, canonicalId)) {
                continue;
            }
            boolean alreadyPresent = life.note(playerId, canonicalId).isPresent();
            if (!meta.authoritativeNameAvailable() && !alreadyPresent) {
                life.addPendingRecoveryRef(playerId, canonicalId);
                continue;
            }
            recordDisclosurePure(
                    life,
                    playerId,
                    canonicalId,
                    meta.displayName(),
                    meta.profession(),
                    meta.settlement(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    meta.relationshipLabel(),
                    today,
                    false,
                    firstMet,
                    lastTalked,
                    true);
            if (meta.deceased()) {
                life.onVillagerRemoved(canonicalId);
            }
            life.removePendingRecoveryRef(playerId, villagerId);
            life.removePendingRecoveryRef(playerId, canonicalId);
            if (!alreadyPresent) {
                recovered++;
            }
        }
        return recovered;
    }

    /** True iff {@code pair} carries genuine spoken/contact evidence rather than a bare empty object. */
    public static boolean hasAuthoritativeContactEvidence(PairHistory pair) {
        if (pair == null) {
            return false;
        }
        if (pair.contactDays() > 0 || pair.lastTalkedDay().isPresent() || pair.firstMetDay().isPresent()) {
            return true;
        }
        return pair.recency() != null
                && !pair.recency().equals(dev.otectus.mcaconversations.history.TopicRecencyRecord.EMPTY);
    }

    private static int recoverAuthoritativePartner(MinecraftServer server, ServerPlayer player, SocialLifeSavedData life) {
        McaCompat.PlayerPartnerView partner = McaCompat.playerPartner(player);
        if (partner.partnerUuid().isEmpty() || partner.partnerIsPlayer()
                || (!partner.engagedWithVillager() && !partner.marriedToVillager())) {
            return 0;
        }
        UUID partnerId = partner.partnerUuid().get();
        ServerLevel level = player.serverLevel();
        Entity loaded = findLoadedEntityAcrossLevels(server, partnerId);
        UUID canonicalId = loaded != null ? resolveCanonicalCharacterId(loaded) : partnerId;
        String label = partner.marriedToVillager() ? "spouse" : "engaged";

        String rawName = partner.partnerName().filter(s -> !s.isBlank())
                .or(() -> loaded != null ? McaCompat.getVillagerName(loaded).filter(s -> !s.isBlank()) : Optional.empty())
                .or(() -> McaCompat.familyTreeName(level, canonicalId).filter(s -> !s.isBlank()))
                .orElse("");
        if (rawName.isBlank() && life.note(player.getUUID(), canonicalId).isEmpty()) {
            life.addPendingRecoveryRef(player.getUUID(), canonicalId);
            return 0;
        }
        String safeName = rawName.isBlank() ? "" : AudienceNames.forViewer(player, rawName).orElse(LetterSenders.NEUTRAL_KEY);
        String prof = loaded != null ? resolveProfessionToken(loaded)
                : McaCompat.getFamilyTreeProfessionId(level, canonicalId)
                .map(p -> p.contains(":") ? p.substring(p.indexOf(':') + 1) : p)
                .orElse("villager");
        Optional<String> settlement = loaded != null ? resolveSafeSettlement(loaded, player) : Optional.empty();
        long today = WorldClock.gameDay(server);

        boolean existed = life.note(player.getUUID(), canonicalId).isPresent();
        recordDisclosurePure(
                life,
                player.getUUID(),
                canonicalId,
                safeName,
                prof,
                settlement,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                label,
                today,
                false,
                DisclosedNpcNote.UNKNOWN_DAY,
                DisclosedNpcNote.UNKNOWN_DAY,
                false);
        if (McaCompat.isDeceased(level, canonicalId)) {
            life.onVillagerRemoved(canonicalId);
        }
        life.removePendingRecoveryRef(player.getUUID(), canonicalId);
        return existed ? 0 : 1;
    }

    /** Retries pending unloaded recovery references when a villager entity joins a level. */
    public static void onVillagerLoaded(MinecraftServer server, Entity villager) {
        if (server == null || villager == null || !McaCompat.isMcaVillager(villager)) {
            return;
        }
        UUID canonicalId = resolveCanonicalCharacterId(villager);
        SocialLifeSavedData life = SocialLifeSavedData.get(server);
        // Verified alive: clear any stale deceased mark (e.g., Staff of Life revival).
        if (villager.isAlive() && !villager.isRemoved()) {
            life.onVillagerRevived(canonicalId);
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Set<UUID> pending = life.pendingRecoveryRefs(player.getUUID());
            if (pending.contains(canonicalId) || pending.contains(villager.getUUID())) {
                reconcilePlayerJournal(player);
            }
        }
    }

    private static RecoveryMetadata resolveRecoveryMetadata(
            MinecraftServer server,
            ServerLevel level,
            ServerPlayer player,
            UUID villagerId) {
        Entity loaded = findLoadedEntityAcrossLevels(server, villagerId);
        UUID canonicalId = loaded != null ? resolveCanonicalCharacterId(loaded) : villagerId;
        Optional<DisclosedNpcNote> existing = SocialLifeSavedData.get(server).note(player.getUUID(), canonicalId);

        String name = existing.map(DisclosedNpcNote::displayName).filter(s -> !s.isBlank()).orElse("");
        if (name.isBlank() && loaded != null) {
            name = resolveSafeDisplayName(loaded, player);
        }
        if (name.isBlank()) {
            Optional<String> treeName = McaCompat.familyTreeName(level, canonicalId).filter(s -> !s.isBlank());
            if (treeName.isPresent()) {
                name = AudienceNames.forViewer(player, treeName.get()).orElse(LetterSenders.NEUTRAL_KEY);
            }
        }
        boolean hasAuthoritativeName = !name.isBlank();
        String prof = loaded != null ? resolveProfessionToken(loaded)
                : McaCompat.getFamilyTreeProfessionId(level, canonicalId)
                .map(p -> p.contains(":") ? p.substring(p.indexOf(':') + 1) : p)
                .orElse(existing.map(DisclosedNpcNote::knownProfession).orElse("villager"));
        Optional<String> settlement = loaded != null ? resolveSafeSettlement(loaded, player) : Optional.empty();
        String relLabel = loaded != null
                ? resolveAuthoritativeRelationshipLabel(level, loaded, canonicalId, player)
                : RelationshipService.inspectById(level, canonicalId, player.getUUID())
                        .map(SocialJournalService::describeRelationship)
                        .orElse("acquaintance");
        boolean deceased = McaCompat.isDeceased(level, canonicalId);
        return new RecoveryMetadata(canonicalId, name, prof, settlement, relLabel, hasAuthoritativeName, deceased);
    }

    private static Entity findLoadedEntityAcrossLevels(MinecraftServer server, UUID id) {
        if (server == null || id == null) {
            return null;
        }
        for (ServerLevel lvl : server.getAllLevels()) {
            Entity e = lvl.getEntity(id);
            if (e != null) {
                return e;
            }
        }
        return null;
    }

    // --- Summaries & projection ------------------------------------------------------------------

    public static SocialJournalSummaryView summarize(ServerLevel level, UUID playerId) {
        if (level == null || level.getServer() == null || playerId == null) {
            return new SocialJournalSummaryView(playerId, 0, 0, 0, 0, 0, 0, 0, 0, 0L);
        }
        return summarizePure(SocialLifeSavedData.get(level.getServer()), playerId);
    }

    public static SocialJournalSummaryView summarizePure(SocialLifeSavedData data, UUID playerId) {
        if (data == null || playerId == null) {
            return new SocialJournalSummaryView(playerId, 0, 0, 0, 0, 0, 0, 0, 0, 0L);
        }
        return summarizeFiltered(
                new ArrayList<>(data.journalForPlayer(playerId).values()),
                data.allInvitations().stream()
                        .filter(inv -> inv.state().isOpen() && inv.participantIds().contains(playerId))
                        .toList(),
                data.lettersForPlayer(playerId).stream()
                        .filter(LetterRecord::delivered)
                        .toList(),
                playerId,
                data.lastJournalUpdateDay(playerId));
    }

    private static SocialJournalSummaryView summarizeFiltered(
            List<DisclosedNpcNote> visibleNotes,
            List<InvitationRecord> visibleOpenInvites,
            List<LetterRecord> visibleDeliveredLetters,
            UUID playerId,
            long updatedDay) {
        int friends = 0;
        int family = 0;
        int professional = 0;
        int memories = 0;
        int milestones = 0;
        for (DisclosedNpcNote note : visibleNotes) {
            String lbl = note.relationshipLabelKey();
            if ("friend".equals(lbl) || "close_friend".equals(lbl) || "confidant".equals(lbl)) {
                friends++;
            }
            if ("family_member".equals(lbl) || "spouse".equals(lbl) || "engaged".equals(lbl)
                    || "romantic_partner".equals(lbl) || !note.knownFamilyLinks().isEmpty()) {
                family++;
            }
            if ("business_associate".equals(lbl) || "mentor".equals(lbl) || "apprentice".equals(lbl)) {
                professional++;
            }
            memories += note.sharedMemoryKeys().size();
            milestones += note.milestoneKeys().size();
        }
        int unreadLetters = 0;
        for (LetterRecord letter : visibleDeliveredLetters) {
            if (!letter.read()) {
                unreadLetters++;
            }
        }
        return new SocialJournalSummaryView(
                playerId,
                visibleNotes.size(),
                friends,
                family,
                professional,
                visibleOpenInvites.size(),
                unreadLetters,
                memories,
                milestones,
                updatedDay);
    }

    /** Translates internal dimensional/role state into human prose rather than numeric meters. */
    public static String describeRelationship(RelationshipView view) {
        if (view == null || view.activeRoles() == null) {
            return "stranger";
        }
        Set<String> roles = view.activeRoles();
        if (roles.contains(RelationshipRole.ROMANTIC_PARTNER.key())) return "romantic_partner";
        if (roles.contains(RelationshipRole.FAMILY_MEMBER.key())) return "family_member";
        if (roles.contains(RelationshipRole.CONFIDANT.key())) return "confidant";
        if (roles.contains(RelationshipRole.CLOSE_FRIEND.key())) return "close_friend";
        if (roles.contains(RelationshipRole.FRIEND.key())) return "friend";
        if (roles.contains(RelationshipRole.MENTOR.key())) return "mentor";
        if (roles.contains(RelationshipRole.APPRENTICE.key())) return "apprentice";
        if (roles.contains(RelationshipRole.BUSINESS_ASSOCIATE.key())) return "business_associate";
        if (roles.contains(RelationshipRole.NEIGHBOR.key())) return "neighbor";
        if (roles.contains(RelationshipRole.RIVAL.key())) return "rival";
        if (roles.contains(RelationshipRole.ADVERSARY.key())) return "adversary";
        if (roles.contains(RelationshipRole.ACQUAINTANCE.key())) return "acquaintance";
        return "stranger";
    }

    public static SocialJournalSyncS2CPacket buildSyncPacket(ServerLevel level, UUID playerId) {
        return buildSyncPacket(level, playerId, 0);
    }

    public static SocialJournalSyncS2CPacket buildSyncPacket(ServerLevel level, UUID playerId, int requestedPage) {
        if (level == null || level.getServer() == null || playerId == null) {
            return new SocialJournalSyncS2CPacket(0L, 0, 1, 0, 0, 0, 0, 0, 0, 0L, List.of(), List.of(), List.of());
        }
        MinecraftServer server = level.getServer();
        ServerPlayer reader = server.getPlayerList().getPlayer(playerId);
        // Rechecked at every send: note names, settlements, letters, and invitations are masked for
        // this reader on projection, and blocked issuers are excluded before counts are computed.
        CorrespondencePolicy.GiverCache givers = new CorrespondencePolicy.GiverCache();
        return buildSyncPacketPure(SocialLifeSavedData.get(server), playerId, requestedPage,
                note -> presentNoteForViewer(reader, note),
                letter -> LetterSenders.present(server, reader, letter),
                invitation -> CorrespondencePolicy.contact(
                        server, invitation.issuerVillagerId(), playerId, givers).blocked()
                        ? Optional.empty()
                        : Optional.of(AudienceNames.forViewer(reader, invitation.settlementName().orElse("")).orElse("")));
    }

    private static NotePresentation presentNoteForViewer(ServerPlayer reader, DisclosedNpcNote note) {
        String rawName = note.displayName();
        String shownName;
        if (LetterSenders.NEUTRAL_KEY.equals(rawName)) {
            shownName = LetterSenders.NEUTRAL_KEY;
        } else {
            shownName = AudienceNames.forViewer(reader, rawName).orElse(LetterSenders.NEUTRAL_KEY);
        }
        String shownSettlement = note.lastKnownSettlement()
                .flatMap(s -> AudienceNames.forViewer(reader, s))
                .orElse("");
        return new NotePresentation(true, shownName, shownSettlement);
    }

    public static SocialJournalSyncS2CPacket buildSyncPacketPure(SocialLifeSavedData data, UUID playerId) {
        return buildSyncPacketPure(data, playerId, 0);
    }

    public static SocialJournalSyncS2CPacket buildSyncPacketPure(SocialLifeSavedData data, UUID playerId, int requestedPage) {
        return buildSyncPacketPure(data, playerId, requestedPage,
                NotePresentation::passthrough,
                letter -> new LetterSenders.Presentation(true,
                        letter.senderName(), letter.subjectKey(), letter.bodyKey(),
                        letter.settlementName().orElse("")),
                invitation -> Optional.of(invitation.settlementName().orElse("")));
    }

    /** Backwards-compatible 4-argument pure sync builder (page 0, passthrough note presentation). */
    public static SocialJournalSyncS2CPacket buildSyncPacketPure(
            SocialLifeSavedData data,
            UUID playerId,
            Function<LetterRecord, LetterSenders.Presentation> present,
            Function<InvitationRecord, Optional<String>> invitationSettlement) {
        return buildSyncPacketPure(data, playerId, 0, NotePresentation::passthrough, present, invitationSettlement);
    }

    /**
     * Full pure sync builder: filters and projects notes, invitations, and letters for the viewer,
     * computes totals strictly after filtering, sorts notes deterministically, and paginates within
     * both count and UTF-8 byte bounds so every permitted entry is reachable.
     */
    public static SocialJournalSyncS2CPacket buildSyncPacketPure(
            SocialLifeSavedData data,
            UUID playerId,
            int requestedPage,
            Function<DisclosedNpcNote, NotePresentation> notePresenter,
            Function<LetterRecord, LetterSenders.Presentation> present,
            Function<InvitationRecord, Optional<String>> invitationSettlement) {
        List<DisclosedNpcNote> sortedNotes = new ArrayList<>(data.journalForPlayer(playerId).values());
        sortedNotes.sort(STABLE_NOTE_ORDER);

        List<DisclosedNpcNote> visibleNotes = new ArrayList<>(sortedNotes.size());
        List<SocialJournalSyncS2CPacket.NoteEntry> allNoteEntries = new ArrayList<>(sortedNotes.size());
        for (DisclosedNpcNote n : sortedNotes) {
            NotePresentation shown = notePresenter.apply(n);
            if (shown == null || !shown.visible()) {
                continue;
            }
            visibleNotes.add(n);
            allNoteEntries.add(new SocialJournalSyncS2CPacket.NoteEntry(
                    n.villagerId(),
                    shown.displayName(),
                    n.knownProfession(),
                    shown.settlementName(),
                    n.relationshipLabelKey(),
                    n.disclosedAmbition().orElse(""),
                    List.copyOf(n.disclosedInterests()),
                    List.copyOf(n.knownFamilyLinks()),
                    n.sharedMemoryKeys(),
                    n.milestoneKeys(),
                    n.firstMetDay(),
                    n.lastSpokenDay(),
                    n.deceased()));
        }

        List<InvitationRecord> visibleOpenInvites = new ArrayList<>();
        List<SocialJournalSyncS2CPacket.InviteEntry> inviteEntries = new ArrayList<>();
        for (InvitationRecord inv : data.allInvitations()) {
            if (!inv.participantIds().contains(playerId)) {
                continue;
            }
            Optional<String> settlement = invitationSettlement.apply(inv);
            if (settlement.isEmpty()) {
                continue;
            }
            if (inv.state().isOpen()) {
                visibleOpenInvites.add(inv);
            }
            if (inviteEntries.size() < SocialJournalSyncS2CPacket.MAX_INVITES) {
                inviteEntries.add(new SocialJournalSyncS2CPacket.InviteEntry(
                        inv.invitationId(),
                        inv.issuerVillagerId(),
                        inv.kind().key(),
                        inv.state().name().toLowerCase(Locale.ROOT),
                        settlement.get(),
                        inv.issuedGameDay(),
                        inv.expiryDay(),
                        inv.strictCommitment(),
                        inv.noteKey().orElse("")));
            }
        }

        List<LetterRecord> visibleDeliveredLetters = new ArrayList<>();
        List<SocialJournalSyncS2CPacket.LetterEntry> letterEntries = new ArrayList<>();
        for (LetterRecord letter : data.lettersForPlayer(playerId)) {
            if (!letter.delivered()) {
                continue;
            }
            visibleDeliveredLetters.add(letter);
            if (letterEntries.size() < SocialJournalSyncS2CPacket.MAX_LETTERS) {
                LetterSenders.Presentation shown = present.apply(letter);
                letterEntries.add(new SocialJournalSyncS2CPacket.LetterEntry(
                        letter.letterId(),
                        letter.senderVillagerId(),
                        shown.sender(),
                        letter.kind().key(),
                        shown.subject(),
                        shown.body(),
                        shown.settlement(),
                        letter.sentGameDay(),
                        letter.read(),
                        letter.playerReplyKey().orElse("")));
            }
        }

        SocialJournalSummaryView summary = summarizeFiltered(
                visibleNotes, visibleOpenInvites, visibleDeliveredLetters,
                playerId, data.lastJournalUpdateDay(playerId));

        // Paginate note entries under BOTH MAX_NOTES and MAX_ENCODED_BYTES so no note is dropped.
        int noteByteBudget = Math.max(4096,
                SocialJournalSyncS2CPacket.MAX_ENCODED_BYTES - MAX_NOTES_BUDGET_RESERVE_BYTES);
        List<List<SocialJournalSyncS2CPacket.NoteEntry>> pages = paginateNotes(allNoteEntries, noteByteBudget);
        int pageCount = Math.max(1, pages.size());
        int pageIndex = Math.max(0, Math.min(pageCount - 1, requestedPage));
        List<SocialJournalSyncS2CPacket.NoteEntry> pageNotes = pages.isEmpty() ? List.of() : pages.get(pageIndex);

        return new SocialJournalSyncS2CPacket(
                data.journalRevision(playerId),
                pageIndex,
                pageCount,
                summary.knownIndividuals(),
                summary.friendsCount(),
                summary.familyCount(),
                summary.professionalContactsCount(),
                summary.pendingInvitationsCount(),
                summary.unreadLettersCount(),
                summary.lastUpdatedDay(),
                pageNotes,
                inviteEntries,
                letterEntries);
    }

    static List<List<SocialJournalSyncS2CPacket.NoteEntry>> paginateNotes(
            List<SocialJournalSyncS2CPacket.NoteEntry> allNotes,
            int byteBudget) {
        if (allNotes == null || allNotes.isEmpty()) {
            return List.of(List.of());
        }
        List<List<SocialJournalSyncS2CPacket.NoteEntry>> pages = new ArrayList<>();
        List<SocialJournalSyncS2CPacket.NoteEntry> current = new ArrayList<>();
        int currentBytes = 0;
        for (SocialJournalSyncS2CPacket.NoteEntry entry : allNotes) {
            int entryBytes = entry.estimatedEncodedBytes();
            if (!current.isEmpty()
                    && (current.size() >= SocialJournalSyncS2CPacket.MAX_NOTES
                    || currentBytes + entryBytes > byteBudget)) {
                pages.add(List.copyOf(current));
                current = new ArrayList<>();
                currentBytes = 0;
            }
            current.add(entry);
            currentBytes += entryBytes;
        }
        if (!current.isEmpty()) {
            pages.add(List.copyOf(current));
        }
        return pages;
    }

    public static SocialRunecraftSyncS2CPacket buildRunecraftSyncPacket(ServerPlayer player) {
        if (player == null || player.getServer() == null) {
            return new SocialRunecraftSyncS2CPacket(List.of(), List.of(), false, false, List.of(), List.of());
        }
        var server = player.getServer();
        var life = SocialLifeSavedData.get(server);
        var memories = SocialMemorySavedData.get(server);
        var sites = SiteInstitutionSavedData.get(server);
        long businessDay = SocialClockGovernor.businessDay(server);

        var standingMap = SixAudienceStandingResolver.resolveAll(
                player.serverLevel(), player, Optional.empty(), null);
        List<SocialRunecraftSyncS2CPacket.StandingSummaryEntry> standing = new ArrayList<>();
        for (var view : standingMap.values()) {
            standing.add(new SocialRunecraftSyncS2CPacket.StandingSummaryEntry(
                    view.audience().key(),
                    view.standingBandKey(),
                    view.primaryReasonKey().orElse("")));
        }

        List<SocialRunecraftSyncS2CPacket.ReturnCardEntry> cards = new ArrayList<>();
        MinecraftServer cardServer = player.getServer();
        for (var card : ReturnSummaryService.buildLetterCards(
                life, memories, sites, player.getUUID(),
                PerspectiveVoiceRenderer.Voice.SETTLEMENT_CHRONICLER, businessDay,
                letter -> {
                    if (!letter.delivered() && dev.otectus.mcaconversations.compat.policy.PersonaAccess.modern()) {
                        return Optional.empty();
                    }
                    var shown = LetterSenders.present(cardServer, player, letter);
                    return shown.senderVisible() && !LetterSenders.NEUTRAL_KEY.equals(shown.sender())
                            ? Optional.of(new ReturnSummaryService.LetterCardText(
                                    shown.sender(), shown.settlement(), shown.subject()))
                            : Optional.empty();
                })) {
            cards.add(new SocialRunecraftSyncS2CPacket.ReturnCardEntry(
                    card.cardId(), card.proseLine(), card.recordedDay()));
        }

        var quiet = life.quietPreferences().get(player.getUUID());
        List<String> choiceIds = SocialActivityOrchestrator.activeSessionForPlayer(player.getUUID())
                .map(s -> SocialActivityOrchestrator.availableMicroChoices(s.activityId())
                        .stream().map(c -> c.choiceId()).toList())
                .orElse(List.of());

        return new SocialRunecraftSyncS2CPacket(
                standing, cards, quiet.doNotDisturb(), quiet.quietHoursOnly(),
                List.copyOf(quiet.mutedSettlements()), choiceIds);
    }

    public static void sendSyncTo(ServerPlayer player) {
        sendSyncTo(player, 0);
    }

    public static void sendSyncTo(ServerPlayer player, int pageIndex) {
        if (player == null || player.hasDisconnected()) {
            return;
        }
        // Standard journal sync stays completely independent of Runecraft sync.
        ConversationsNetwork.sendJournalSync(player, buildSyncPacket(player.serverLevel(), player.getUUID(), pageIndex));
        try {
            ConversationsNetwork.sendRunecraftSync(player, buildRunecraftSyncPacket(player));
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Optional Runecraft social sync skipped", t);
        }
    }

    public static void openJournalFor(ServerPlayer player, int tab) {
        if (player == null || player.hasDisconnected()) {
            return;
        }
        reconcilePlayerJournalIfNeeded(player);
        sendSyncTo(player, 0);
        ConversationsNetwork.sendOpenJournal(player, new OpenSocialJournalS2CPacket(tab));
    }

    private static void recordTrace(UUID playerId, String source, String outcome, long tick, int count) {
        if (playerId != null) {
            LAST_TRACE.put(playerId, new ContactTrace(source, outcome, tick, count));
        }
    }

    private static String shortId(UUID id) {
        return id == null ? "-" : id.toString().substring(0, 8);
    }
}
