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

    public static final int FILTER_ALL = 0;
    public static final int FILTER_FRIENDS = 1;
    public static final int FILTER_FAMILY = 2;
    public static final int FILTER_IN_MEMORY = 3;

    public static final int SORT_RECENT = 0;
    public static final int SORT_NAME = 1;
    public static final int SORT_RELATIONSHIP = 2;

    /** Per-player remembered pagination & People query cursor across all three paginated collections. */
    public record PageSelection(
            int notesPage,
            int invitesPage,
            int lettersPage,
            String searchQuery,
            int filterMode,
            int sortMode) {
        public static final PageSelection FIRST = new PageSelection(0, 0, 0, "", FILTER_ALL, SORT_RECENT);

        public PageSelection(int notesPage, int invitesPage, int lettersPage) {
            this(notesPage, invitesPage, lettersPage, "", FILTER_ALL, SORT_RECENT);
        }

        public PageSelection {
            notesPage = Math.max(0, notesPage);
            invitesPage = Math.max(0, invitesPage);
            lettersPage = Math.max(0, lettersPage);
            searchQuery = searchQuery == null ? "" : searchQuery.trim();
            filterMode = Math.max(FILTER_ALL, Math.min(FILTER_IN_MEMORY, filterMode));
            sortMode = Math.max(SORT_RECENT, Math.min(SORT_RELATIONSHIP, sortMode));
        }
    }

    private static final int MAX_DEDUPE_ENTRIES = 1024;
    private static final int MAX_TRACE_PLAYERS = 256;
    private static final int MIN_COLLECTION_SLICE_BYTES = 1024;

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

    private static final java.util.Set<UUID> DIRTY_SYNC_PLAYERS =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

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
        LAST_PAGES_BY_PLAYER.clear();
        DIRTY_SYNC_PLAYERS.clear();
    }

    /** Queues a coalesced end-of-tick journal sync push for {@code playerId} (max 1/tick). */
    public static void markPlayerDirty(UUID playerId) {
        if (playerId != null) {
            DIRTY_SYNC_PLAYERS.add(playerId);
        }
    }

    /** Flushes coalesced journal updates to online players at tick end (server thread only). */
    public static void flushDirtySyncs(MinecraftServer server) {
        if (server == null || DIRTY_SYNC_PLAYERS.isEmpty()) {
            return;
        }
        List<UUID> pending = new ArrayList<>(DIRTY_SYNC_PLAYERS);
        DIRTY_SYNC_PLAYERS.clear();
        for (UUID playerId : pending) {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player != null && !player.hasDisconnected()) {
                sendSyncTo(player);
            }
        }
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
        markPlayerDirty(player.getUUID());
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
        return dev.otectus.mcaconversations.social.CanonicalActorIds.of(villager);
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
        if (McaCompat.isEngagedWith(villager, playerId)) {
            return "engaged";
        }
        if (McaCompat.isPromisedTo(villager, playerId)) {
            return "promised";
        }
        McaCompat.PlayerPartnerView partner = McaCompat.playerPartner(player);
        if (partner.partnerUuid().map(id -> id.equals(canonicalId) || id.equals(villager.getUUID())).orElse(false)) {
            if (partner.marriedToVillager()) {
                return "spouse";
            }
            if (partner.engagedWithVillager()) {
                return "promised".equals(partner.relationshipState()) ? "promised" : "engaged";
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
        markPlayerDirty(player.getUUID());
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

    /**
     * Pure helper: lazily reconciles deceased/revived flags on an archived player journal BEFORE
     * hot restoration clears the archived marker.
     */
    public static int reconcileArchivedDeceasedIfNeededPure(
            SocialLifeSavedData life,
            UUID playerId,
            java.util.function.Predicate<UUID> isDeceased) {
        if (life == null || playerId == null || isDeceased == null || !life.isPlayerArchived(playerId)) {
            return 0;
        }
        return life.reconcilePlayerDeceasedFlags(playerId, isDeceased);
    }

    /** Runs idempotent existing-save recovery for {@code player} if not yet completed or pending refs exist. */
    public static RecoveryReport reconcilePlayerJournalIfNeeded(ServerPlayer player) {
        if (player == null || player.getServer() == null || player.hasDisconnected()) {
            return new RecoveryReport(0, 0, 0, 0);
        }
        MinecraftServer server = player.getServer();
        SocialLifeSavedData life = SocialLifeSavedData.get(server);
        UUID playerId = player.getUUID();
        // Always reconcile deceased/revived flags on archived journals BEFORE any early return or
        // journalForPlayer() call clears archivedPlayerIds.
        int archivedDeceasedUpdated = reconcileArchivedDeceasedIfNeededPure(
                life, playerId, id -> McaCompat.isDeceased(player.serverLevel(), id));
        if (archivedDeceasedUpdated > 0) {
            markPlayerDirty(playerId);
        }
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

        // Lazily reconcile deceased flags on restored archived journals against MCA FamilyTree.
        if (life.isPlayerArchived(playerId)) {
            life.reconcilePlayerDeceasedFlags(playerId, id -> McaCompat.isDeceased(level, id));
        }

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

        // Recovery v2: recover MCA FamilyTree relatives (children, parents, siblings) non-destructively.
        Set<UUID> familyIds = new LinkedHashSet<>();
        familyIds.addAll(McaCompat.getChildren(level, playerId));
        familyIds.addAll(McaCompat.getParents(level, playerId));
        familyIds.addAll(McaCompat.getSiblings(level, playerId));
        for (UUID relId : familyIds) {
            if (relId == null || relId.equals(playerId) || McaCompat.isFamilyNodePlayer(level, relId)
                    || life.isNotePruned(playerId, relId)) {
                continue;
            }
            RecoveryMetadata meta = resolveRecoveryMetadata(server, level, player, relId);
            if (meta != null && meta.authoritativeNameAvailable()) {
                boolean existed = life.note(playerId, meta.canonicalId()).isPresent();
                recordDisclosurePure(
                        life, playerId, meta.canonicalId(), meta.displayName(), meta.profession(),
                        meta.settlement(), Optional.empty(), Optional.empty(), Optional.empty(),
                        Optional.empty(), Optional.empty(),
                        "acquaintance".equals(meta.relationshipLabel()) ? "family_member" : meta.relationshipLabel(),
                        today, false, DisclosedNpcNote.UNKNOWN_DAY, DisclosedNpcNote.UNKNOWN_DAY, true);
                if (meta.deceased()) {
                    life.onVillagerRemoved(meta.canonicalId());
                }
                if (!existed) {
                    recoveredPartner++;
                }
            }
        }

        // Recovery v2: recover pairs from DispositionSavedData, RelationshipSavedData, and GiftMemory.
        Set<UUID> auxiliaryIds = new LinkedHashSet<>();
        try {
            var dispData = dev.otectus.mcaconversations.disposition.DispositionSavedData.get(server);
            for (UUID vid : dispData.villagerIds()) {
                if (dispData.get(vid, playerId).isPresent()) {
                    auxiliaryIds.add(vid);
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            var relData = dev.otectus.mcaconversations.social.relationship.RelationshipSavedData.get(server);
            auxiliaryIds.addAll(relData.villagerIdsForPlayer(playerId));
        } catch (Throwable ignored) {
        }
        try {
            var gifts = dev.otectus.mcaconversations.gift.ConversationsAttachments.giftMemory(player);
            if (gifts != null) {
                auxiliaryIds.addAll(gifts.villagerIds());
            }
        } catch (Throwable ignored) {
        }
        for (UUID auxId : auxiliaryIds) {
            if (auxId == null || life.isNotePruned(playerId, auxId)) {
                continue;
            }
            RecoveryMetadata meta = resolveRecoveryMetadata(server, level, player, auxId);
            if (meta == null) {
                life.addPendingRecoveryRef(playerId, auxId);
                continue;
            }
            if (life.isNotePruned(playerId, meta.canonicalId())) {
                continue;
            }
            boolean existed = life.note(playerId, meta.canonicalId()).isPresent();
            if (!meta.authoritativeNameAvailable() && !existed) {
                life.addPendingRecoveryRef(playerId, meta.canonicalId());
                continue;
            }
            recordDisclosurePure(
                    life, playerId, meta.canonicalId(), meta.displayName(), meta.profession(),
                    meta.settlement(), Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.empty(), Optional.empty(), meta.relationshipLabel(),
                    today, false, DisclosedNpcNote.UNKNOWN_DAY, DisclosedNpcNote.UNKNOWN_DAY, true);
            if (meta.deceased()) {
                life.onVillagerRemoved(meta.canonicalId());
            }
            if (!existed) {
                recoveredHistory++;
            }
        }

        // Recovery v2: scan nearby already-loaded MCA villagers with existing MCA Memories (0 chunk loads).
        try {
            var nearby = level.getEntities(player, player.getBoundingBox().inflate(64.0D),
                    e -> e.isAlive() && McaCompat.isMcaVillager(e));
            for (Entity v : nearby) {
                if (recoverLoadedVillagerWithMcaMemory(server, level, v, player, life, today)) {
                    recoveredHistory++;
                }
            }
        } catch (Throwable ignored) {
        }

        // Retry any previously pending unloaded references (preserving firstMetDay separately from lastSpokenDay).
        for (UUID pendingId : new ArrayList<>(life.pendingRecoveryRefs(playerId))) {
            RecoveryMetadata meta = resolveRecoveryMetadata(server, level, player, pendingId);
            if (meta != null && meta.authoritativeNameAvailable()) {
                Optional<PairHistory> pair = histOpt.flatMap(h -> h.peek(pendingId))
                        .flatMap(vh -> vh.peekPair(playerId));
                long spokenDay = pair.map(PairHistory::lastTalkedDay).filter(OptionalLong::isPresent)
                        .map(OptionalLong::getAsLong).orElse(DisclosedNpcNote.UNKNOWN_DAY);
                long firstMetDay = pair.map(PairHistory::firstMetDay).filter(OptionalLong::isPresent)
                        .map(OptionalLong::getAsLong).orElse(spokenDay);
                recordDisclosurePure(
                        life, playerId, meta.canonicalId(), meta.displayName(), meta.profession(),
                        meta.settlement(), Optional.empty(), Optional.empty(), Optional.empty(),
                        Optional.empty(), Optional.empty(), meta.relationshipLabel(),
                        today, false, firstMetDay, spokenDay, true);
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
                true);
        if (McaCompat.isDeceased(level, canonicalId)) {
            life.onVillagerRemoved(canonicalId);
        }
        life.removePendingRecoveryRef(player.getUUID(), canonicalId);
        return existed ? 0 : 1;
    }

    private static boolean recoverLoadedVillagerWithMcaMemory(
            MinecraftServer server,
            ServerLevel level,
            Entity villager,
            ServerPlayer player,
            SocialLifeSavedData life,
            long today) {
        if (villager == null || player == null || !isJournalEligibleSpeaker(villager, player)) {
            return false;
        }
        UUID canonicalId = resolveCanonicalCharacterId(villager);
        UUID playerId = player.getUUID();
        if (life.note(playerId, canonicalId).isPresent() || life.isNotePruned(playerId, canonicalId)) {
            return false;
        }
        int hearts = McaCompat.getHearts(player, villager);
        long lastSeen = McaCompat.lastSeenTick(villager, player).orElse(0L);
        int fatigue = McaCompat.interactionFatigue(villager, player).orElse(0);
        boolean partnerOrFamily = McaCompat.isMarriedToPlayer(villager, playerId)
                || McaCompat.isEngagedWith(villager, playerId)
                || McaCompat.isPromisedTo(villager, playerId)
                || McaCompat.isRelative(level, canonicalId, playerId);
        if (hearts == 0 && lastSeen <= 0L && fatigue <= 0 && !partnerOrFamily) {
            return false;
        }
        String safeName = resolveSafeDisplayName(villager, player);
        String prof = resolveProfessionToken(villager);
        Optional<String> settlement = resolveSafeSettlement(villager, player);
        String relLabel = resolveAuthoritativeRelationshipLabel(level, villager, canonicalId, player);
        recordDisclosurePure(
                life, playerId, canonicalId, safeName, prof, settlement,
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                relLabel, today, false, DisclosedNpcNote.UNKNOWN_DAY, DisclosedNpcNote.UNKNOWN_DAY, true);
        return true;
    }

    /** Reconciles a single newly-loaded villager that was previously queued in {@code pendingRecoveryRefs}. */
    private static boolean reconcileSinglePendingVillager(
            ServerLevel level,
            Entity villager,
            ServerPlayer player,
            SocialLifeSavedData life,
            UUID canonicalId,
            long today) {
        UUID playerId = player.getUUID();
        life.removePendingRecoveryRef(playerId, canonicalId);
        if (!canonicalId.equals(villager.getUUID())) {
            life.removePendingRecoveryRef(playerId, villager.getUUID());
        }
        if (!isJournalEligibleSpeaker(villager, player) || life.isNotePruned(playerId, canonicalId)) {
            return false;
        }
        String safeName = resolveSafeDisplayName(villager, player);
        if (safeName.isBlank()) {
            return false;
        }
        String prof = resolveProfessionToken(villager);
        Optional<String> settlement = resolveSafeSettlement(villager, player);
        String relLabel = resolveAuthoritativeRelationshipLabel(level, villager, canonicalId, player);
        recordDisclosurePure(
                life, playerId, canonicalId, safeName, prof, settlement,
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                relLabel, today, false, DisclosedNpcNote.UNKNOWN_DAY, DisclosedNpcNote.UNKNOWN_DAY, true);
        return true;
    }

    /** Retries pending unloaded recovery references and opportunistically backfills pre-existing MCA memories. */
    public static void onVillagerLoaded(MinecraftServer server, Entity villager) {
        if (server == null || villager == null
                || !dev.otectus.mcaconversations.social.CanonicalActorIds.isSocialActor(villager)) {
            return;
        }
        UUID canonicalId = resolveCanonicalCharacterId(villager);
        SocialLifeSavedData life = SocialLifeSavedData.get(server);
        long today = WorldClock.gameDay(server);
        // Verified alive: clear any stale deceased mark (e.g., Staff of Life revival) and mark ONLY
        // players whose deceased flag actually transitioned from deceased -> alive.
        Set<UUID> revivedForPlayers = (villager.isAlive() && !villager.isRemoved())
                ? life.onVillagerRevivedAffected(canonicalId)
                : Set.of();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID playerId = player.getUUID();
            boolean dirty = revivedForPlayers.contains(playerId);
            Set<UUID> pending = life.pendingRecoveryRefs(playerId);
            if (pending.contains(canonicalId) || pending.contains(villager.getUUID())) {
                if (reconcileSinglePendingVillager(player.serverLevel(), villager, player, life, canonicalId, today)) {
                    dirty = true;
                }
            } else if (villager.level() == player.serverLevel() && McaCompat.isMcaVillager(villager)
                    && recoverLoadedVillagerWithMcaMemory(server, player.serverLevel(), villager, player, life, today)) {
                dirty = true;
            }
            if (dirty) {
                markPlayerDirty(playerId);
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
        return findLoadedEntity(server, null, id, null);
    }

    private static Entity findLoadedEntity(
            MinecraftServer server,
            @javax.annotation.Nullable ServerLevel preferredLevel,
            UUID id,
            @javax.annotation.Nullable Map<UUID, Optional<Entity>> cache) {
        if (server == null || id == null) {
            return null;
        }
        if (cache != null) {
            Optional<Entity> cached = cache.get(id);
            if (cached != null) {
                return cached.orElse(null);
            }
        }
        Entity found = preferredLevel != null ? preferredLevel.getEntity(id) : null;
        if (found == null) {
            for (ServerLevel lvl : server.getAllLevels()) {
                if (lvl == preferredLevel) {
                    continue;
                }
                found = lvl.getEntity(id);
                if (found != null) {
                    break;
                }
            }
        }
        if (cache != null) {
            cache.put(id, Optional.ofNullable(found));
        }
        return found;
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
        return buildSyncPacket(level, playerId, 0L, 0, 0, 0);
    }

    public static SocialJournalSyncS2CPacket buildSyncPacket(ServerLevel level, UUID playerId, int requestedPage) {
        return buildSyncPacket(level, playerId, 0L, requestedPage, 0, 0);
    }

    public static SocialJournalSyncS2CPacket buildSyncPacket(
            ServerLevel level,
            UUID playerId,
            long requestId,
            int notesPage,
            int invitesPage,
            int lettersPage) {
        return buildSyncPacket(level, playerId, requestId, notesPage, invitesPage, lettersPage,
                "", FILTER_ALL, SORT_RECENT);
    }

    public static SocialJournalSyncS2CPacket buildSyncPacket(
            ServerLevel level,
            UUID playerId,
            long requestId,
            int notesPage,
            int invitesPage,
            int lettersPage,
            String searchQuery,
            int filterMode,
            int sortMode) {
        return buildSyncPacket(level, playerId, requestId, notesPage, invitesPage, lettersPage,
                searchQuery, filterMode, sortMode, null);
    }

    private static SocialJournalSyncS2CPacket buildSyncPacket(
            ServerLevel level,
            UUID playerId,
            long requestId,
            int notesPage,
            int invitesPage,
            int lettersPage,
            String searchQuery,
            int filterMode,
            int sortMode,
            @javax.annotation.Nullable Map<UUID, Optional<Entity>> loadedCache) {
        if (level == null || level.getServer() == null || playerId == null) {
            return new SocialJournalSyncS2CPacket(
                    0L, Math.max(0L, requestId), 0, 1, 0, 1, 0, 1,
                    0, 0, 0, 0, 0, 0, 0L, List.of(), List.of(), List.of());
        }
        MinecraftServer server = level.getServer();
        ServerPlayer reader = server.getPlayerList().getPlayer(playerId);
        SocialLifeSavedData life = SocialLifeSavedData.get(server);
        if (reader != null) {
            refreshLiveNotesForPlayer(server, level, reader, life, loadedCache);
        }
        // Rechecked at every send: note names, settlements, letters, and invitations are masked for
        // this reader on projection, and blocked issuers are excluded before counts are computed.
        CorrespondencePolicy.GiverCache givers = new CorrespondencePolicy.GiverCache();
        return buildSyncPacketPure(life, playerId,
                requestId, notesPage, invitesPage, lettersPage,
                searchQuery, filterMode, sortMode,
                note -> presentNoteForViewer(reader, note),
                letter -> LetterSenders.present(server, reader, letter),
                invitation -> CorrespondencePolicy.contact(
                        server, invitation.issuerVillagerId(), playerId, givers).blocked()
                        ? Optional.empty()
                        : Optional.of(AudienceNames.forViewer(reader, invitation.settlementName().orElse("")).orElse("")),
                issuerId -> resolveInviteIssuerName(server, level, reader, life, playerId, issuerId));
    }

    /**
     * Overlays live MCA authoritative state (marriage/divorce, profession, rename, settlement,
     * deceased/revived) onto stored notes with zero chunk loading so stale labels never persist.
     */
    private static void refreshLiveNotesForPlayer(
            MinecraftServer server,
            ServerLevel level,
            ServerPlayer player,
            SocialLifeSavedData life,
            @javax.annotation.Nullable Map<UUID, Optional<Entity>> loadedCache) {
        UUID playerId = player.getUUID();
        Map<UUID, DisclosedNpcNote> existingNotes = life.journalForPlayer(playerId);
        if (existingNotes.isEmpty()) {
            return;
        }
        McaCompat.PlayerPartnerView partner = McaCompat.playerPartner(player);
        long today = WorldClock.gameDay(server);
        for (DisclosedNpcNote note : existingNotes.values()) {
            UUID npcId = note.villagerId();
            Entity loaded = findLoadedEntity(server, level, npcId, loadedCache);
            String nextName = note.displayName();
            String nextProf = note.knownProfession();
            Optional<String> nextSettlement = note.lastKnownSettlement();
            String nextRel = note.relationshipLabelKey();
            boolean nextDeceased = note.deceased();

            if (loaded != null && loaded.isAlive() && !loaded.isRemoved()) {
                nextDeceased = false;
                String liveName = resolveSafeDisplayName(loaded, player);
                if (!liveName.isBlank() && !"Villager".equals(liveName)) {
                    nextName = liveName;
                }
                String liveProf = resolveProfessionToken(loaded);
                if (!liveProf.isBlank() && (!"villager".equals(liveProf) || nextProf.isBlank())) {
                    nextProf = liveProf;
                }
                Optional<String> liveSett = resolveSafeSettlement(loaded, player);
                if (liveSett.isPresent()) {
                    nextSettlement = liveSett;
                }
                nextRel = resolveAuthoritativeRelationshipLabel(level, loaded, npcId, player);
            } else {
                boolean treeDead = McaCompat.isDeceased(level, npcId);
                if (treeDead) {
                    nextDeceased = true;
                }
                Optional<String> treeName = McaCompat.familyTreeName(level, npcId).filter(s -> !s.isBlank());
                if (treeName.isPresent() && (nextName.isBlank() || "Villager".equals(nextName))) {
                    nextName = AudienceNames.forViewer(player, treeName.get()).orElse(LetterSenders.NEUTRAL_KEY);
                }
                boolean isCurrentPartner = partner.partnerUuid().map(npcId::equals).orElse(false)
                        && (partner.marriedToVillager() || partner.engagedWithVillager());
                if (isCurrentPartner) {
                    nextRel = partner.marriedToVillager()
                            ? "spouse"
                            : ("promised".equals(partner.relationshipState()) ? "promised" : "engaged");
                } else if ("spouse".equals(nextRel) || "engaged".equals(nextRel) || "promised".equals(nextRel)) {
                    // Authoritative MCA divorce/breakup while entity was unloaded: demote cleanly.
                    nextRel = "former_partner";
                }
            }

            if (!nextName.equals(note.displayName())
                    || !nextProf.equals(note.knownProfession())
                    || !nextSettlement.equals(note.lastKnownSettlement())
                    || !nextRel.equals(note.relationshipLabelKey())
                    || nextDeceased != note.deceased()) {
                DisclosedNpcNote refreshed = new DisclosedNpcNote(
                        npcId, nextName, nextProf, nextSettlement,
                        note.disclosedInterests(), note.disclosedAmbition(),
                        note.knownFamilyLinks(), nextRel,
                        note.sharedMemoryKeys(), note.milestoneKeys(),
                        note.firstMetDay(), note.lastSpokenDay(), nextDeceased);
                life.putBackfilledNote(playerId, refreshed, Math.max(0L, today));
            }
        }
    }

    private static String resolveInviteIssuerName(
            MinecraftServer server,
            ServerLevel level,
            ServerPlayer reader,
            SocialLifeSavedData life,
            UUID playerId,
            UUID issuerId) {
        if (issuerId == null) {
            return LetterSenders.NEUTRAL_KEY;
        }
        Optional<DisclosedNpcNote> note = life.note(playerId, issuerId);
        if (note.isPresent() && !note.get().displayName().isBlank()) {
            String raw = note.get().displayName();
            return LetterSenders.NEUTRAL_KEY.equals(raw)
                    ? LetterSenders.NEUTRAL_KEY
                    : AudienceNames.forViewer(reader, raw).orElse(LetterSenders.NEUTRAL_KEY);
        }
        Entity loaded = findLoadedEntityAcrossLevels(server, issuerId);
        if (loaded != null) {
            return resolveSafeDisplayName(loaded, reader);
        }
        Optional<String> tree = McaCompat.familyTreeName(level, issuerId).filter(s -> !s.isBlank());
        if (tree.isPresent()) {
            return AudienceNames.forViewer(reader, tree.get()).orElse(LetterSenders.NEUTRAL_KEY);
        }
        return LetterSenders.NEUTRAL_KEY;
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
        return buildSyncPacketPure(data, playerId, 0L, 0, 0, 0);
    }

    public static SocialJournalSyncS2CPacket buildSyncPacketPure(SocialLifeSavedData data, UUID playerId, int requestedPage) {
        return buildSyncPacketPure(data, playerId, 0L, requestedPage, 0, 0);
    }

    public static SocialJournalSyncS2CPacket buildSyncPacketPure(
            SocialLifeSavedData data,
            UUID playerId,
            long requestId,
            int notesPage,
            int invitesPage,
            int lettersPage) {
        return buildSyncPacketPure(data, playerId, requestId, notesPage, invitesPage, lettersPage,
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
        return buildSyncPacketPure(data, playerId, 0L, 0, 0, 0, NotePresentation::passthrough, present, invitationSettlement);
    }

    /** Backwards-compatible 6-argument pure sync builder (notes page only, requestId=0). */
    public static SocialJournalSyncS2CPacket buildSyncPacketPure(
            SocialLifeSavedData data,
            UUID playerId,
            int requestedPage,
            Function<DisclosedNpcNote, NotePresentation> notePresenter,
            Function<LetterRecord, LetterSenders.Presentation> present,
            Function<InvitationRecord, Optional<String>> invitationSettlement) {
        return buildSyncPacketPure(data, playerId, 0L, requestedPage, 0, 0,
                notePresenter, present, invitationSettlement);
    }

    public static SocialJournalSyncS2CPacket buildSyncPacketPure(
            SocialLifeSavedData data,
            UUID playerId,
            long requestId,
            int requestedNotesPage,
            int requestedInvitesPage,
            int requestedLettersPage,
            Function<DisclosedNpcNote, NotePresentation> notePresenter,
            Function<LetterRecord, LetterSenders.Presentation> present,
            Function<InvitationRecord, Optional<String>> invitationSettlement) {
        return buildSyncPacketPure(data, playerId, requestId,
                requestedNotesPage, requestedInvitesPage, requestedLettersPage,
                "", FILTER_ALL, SORT_RECENT,
                notePresenter, present, invitationSettlement,
                issuerId -> data.note(playerId, issuerId).map(DisclosedNpcNote::displayName).orElse(""));
    }

    /**
     * Full pure sync builder (Protocol 13): projects, searches, filters, and sorts People notes,
     * projects Invitations (with masked issuerName + locationHint) and Letters, computes global
     * summary totals strictly after visibility filtering, and paginates ALL THREE collections
     * contiguously within {@link SocialJournalSyncS2CPacket#MAX_ENCODED_BYTES} with zero silent drops.
     */
    public static SocialJournalSyncS2CPacket buildSyncPacketPure(
            SocialLifeSavedData data,
            UUID playerId,
            long requestId,
            int requestedNotesPage,
            int requestedInvitesPage,
            int requestedLettersPage,
            String searchQuery,
            int filterMode,
            int sortMode,
            Function<DisclosedNpcNote, NotePresentation> notePresenter,
            Function<LetterRecord, LetterSenders.Presentation> present,
            Function<InvitationRecord, Optional<String>> invitationSettlement,
            Function<UUID, String> inviteIssuerNameResolver) {
        List<DisclosedNpcNote> allPlayerNotes = new ArrayList<>(data.journalForPlayer(playerId).values());
        allPlayerNotes.sort(noteComparator(sortMode));

        String normQuery = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        List<DisclosedNpcNote> visibleNotes = new ArrayList<>(allPlayerNotes.size());
        List<SocialJournalSyncS2CPacket.NoteEntry> allNoteEntries = new ArrayList<>(allPlayerNotes.size());
        for (DisclosedNpcNote n : allPlayerNotes) {
            NotePresentation shown = notePresenter.apply(n);
            if (shown == null || !shown.visible()) {
                continue;
            }
            visibleNotes.add(n);
            if (!matchesFilterAndQuery(n, shown, normQuery, filterMode)) {
                continue;
            }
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
        List<InvitationRecord> eligibleInvites = new ArrayList<>();
        Map<UUID, String> inviteSettlements = new java.util.HashMap<>();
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
            eligibleInvites.add(inv);
            inviteSettlements.put(inv.invitationId(), settlement.get());
        }
        eligibleInvites.sort(Comparator
                .comparing((InvitationRecord i) -> !i.state().isOpen())
                .thenComparing(Comparator.comparingLong(InvitationRecord::issuedGameDay).reversed())
                .thenComparing(InvitationRecord::invitationId));
        List<SocialJournalSyncS2CPacket.InviteEntry> allInviteEntries = new ArrayList<>(eligibleInvites.size());
        for (InvitationRecord inv : eligibleInvites) {
            String issuerName = inviteIssuerNameResolver == null
                    ? "" : Optional.ofNullable(inviteIssuerNameResolver.apply(inv.issuerVillagerId())).orElse("");
            String locHint = inv.proposedLocation()
                    .map(pos -> pos.getX() + ", " + pos.getY() + ", " + pos.getZ())
                    .orElse("");
            allInviteEntries.add(new SocialJournalSyncS2CPacket.InviteEntry(
                    inv.invitationId(),
                    inv.issuerVillagerId(),
                    issuerName,
                    inv.kind().key(),
                    inv.state().name().toLowerCase(Locale.ROOT),
                    inviteSettlements.getOrDefault(inv.invitationId(), ""),
                    locHint,
                    inv.issuedGameDay(),
                    inv.expiryDay(),
                    inv.strictCommitment(),
                    inv.noteKey().orElse("")));
        }

        List<LetterRecord> visibleDeliveredLetters = new ArrayList<>();
        for (LetterRecord letter : data.lettersForPlayer(playerId)) {
            if (letter.delivered()) {
                visibleDeliveredLetters.add(letter);
            }
        }
        List<LetterRecord> sortedLetters = new ArrayList<>(visibleDeliveredLetters);
        sortedLetters.sort(Comparator
                .comparing(LetterRecord::read)
                .thenComparing((LetterRecord l) -> l.attachments().isEmpty() || l.attachmentsClaimed())
                .thenComparing(Comparator.comparingLong(LetterRecord::sentGameDay).reversed())
                .thenComparing(LetterRecord::letterId));
        long latestDay = data.lastJournalUpdateDay(playerId);
        List<SocialJournalSyncS2CPacket.LetterEntry> allLetterEntries = new ArrayList<>(sortedLetters.size());
        for (LetterRecord letter : sortedLetters) {
            LetterSenders.Presentation shown = present.apply(letter);
            boolean hasAttachment = !letter.attachments().isEmpty();
            boolean lateEligible = letter.playerReplyKey().isEmpty()
                    && (letter.lifecycleState() == dev.otectus.mcaconversations.api.v1.model.LetterLifecycleState.LATE_PIVOTED_FOLLOWUP
                    || (latestDay > 0L && letter.sentGameDay() + 3L < latestDay));
            allLetterEntries.add(new SocialJournalSyncS2CPacket.LetterEntry(
                    letter.letterId(),
                    letter.senderVillagerId(),
                    shown.sender(),
                    letter.kind().key(),
                    shown.subject(),
                    shown.body(),
                    shown.settlement(),
                    letter.sentGameDay(),
                    letter.read(),
                    letter.playerReplyKey().orElse(""),
                    hasAttachment,
                    letter.attachmentsClaimed(),
                    lateEligible));
        }

        SocialJournalSummaryView summary = summarizeFiltered(
                visibleNotes, visibleOpenInvites, visibleDeliveredLetters,
                playerId, latestDay);
        long revision = data.journalRevision(playerId);
        long safeReqId = Math.max(0L, requestId);

        int headerReserve = SocialJournalSyncS2CPacket.measureHeaderBytes(
                revision, safeReqId,
                SocialJournalSyncS2CPacket.MAX_PAGES - 1, SocialJournalSyncS2CPacket.MAX_PAGES,
                SocialJournalSyncS2CPacket.MAX_PAGES - 1, SocialJournalSyncS2CPacket.MAX_PAGES,
                SocialJournalSyncS2CPacket.MAX_PAGES - 1, SocialJournalSyncS2CPacket.MAX_PAGES,
                summary.knownIndividuals(), summary.friendsCount(), summary.familyCount(),
                summary.professionalContactsCount(), summary.pendingInvitationsCount(),
                summary.unreadLettersCount(), summary.lastUpdatedDay());
        int totalBodyBudget = Math.max(3 * MIN_COLLECTION_SLICE_BYTES,
                SocialJournalSyncS2CPacket.MAX_ENCODED_BYTES - headerReserve - 32);

        int notesTotalBytes = totalNoteBytes(allNoteEntries);
        int invitesTotalBytes = totalInviteBytes(allInviteEntries);
        int lettersTotalBytes = totalLetterBytes(allLetterEntries);
        int notesNeed = allNoteEntries.isEmpty() ? 0 : Math.max(1, notesTotalBytes);
        int invitesNeed = allInviteEntries.isEmpty() ? 0 : Math.max(1, invitesTotalBytes);
        int lettersNeed = allLetterEntries.isEmpty() ? 0 : Math.max(1, lettersTotalBytes);

        // Shrink budget and re-paginate cleanly if exact serialized bytes ever exceed MAX_ENCODED_BYTES
        // so zero entries are ever silently dropped across page boundaries.
        SocialJournalSyncS2CPacket packet = null;
        for (int attempt = 0; attempt < 5; attempt++) {
            int[] slices = allocateCollectionBudgets(totalBodyBudget, notesNeed, invitesNeed, lettersNeed);
            List<List<SocialJournalSyncS2CPacket.NoteEntry>> notePages = paginateNotes(allNoteEntries, slices[0]);
            List<List<SocialJournalSyncS2CPacket.InviteEntry>> invitePages = paginateInvites(allInviteEntries, slices[1]);
            List<List<SocialJournalSyncS2CPacket.LetterEntry>> letterPages = paginateLetters(allLetterEntries, slices[2]);

            if (notePages.size() > SocialJournalSyncS2CPacket.MAX_PAGES) {
                notePages = notePages.subList(0, SocialJournalSyncS2CPacket.MAX_PAGES);
            }
            if (invitePages.size() > SocialJournalSyncS2CPacket.MAX_PAGES) {
                invitePages = invitePages.subList(0, SocialJournalSyncS2CPacket.MAX_PAGES);
            }
            if (letterPages.size() > SocialJournalSyncS2CPacket.MAX_PAGES) {
                letterPages = letterPages.subList(0, SocialJournalSyncS2CPacket.MAX_PAGES);
            }

            int notePageCount = Math.max(1, notePages.size());
            int notePageIdx = Math.max(0, Math.min(notePageCount - 1, requestedNotesPage));
            int invitePageCount = Math.max(1, invitePages.size());
            int invitePageIdx = Math.max(0, Math.min(invitePageCount - 1, requestedInvitesPage));
            int letterPageCount = Math.max(1, letterPages.size());
            int letterPageIdx = Math.max(0, Math.min(letterPageCount - 1, requestedLettersPage));

            packet = new SocialJournalSyncS2CPacket(
                    revision, safeReqId,
                    notePageIdx, notePageCount,
                    invitePageIdx, invitePageCount,
                    letterPageIdx, letterPageCount,
                    summary.knownIndividuals(),
                    summary.friendsCount(),
                    summary.familyCount(),
                    summary.professionalContactsCount(),
                    summary.pendingInvitationsCount(),
                    summary.unreadLettersCount(),
                    summary.lastUpdatedDay(),
                    notePages.isEmpty() ? List.of() : notePages.get(notePageIdx),
                    invitePages.isEmpty() ? List.of() : invitePages.get(invitePageIdx),
                    letterPages.isEmpty() ? List.of() : letterPages.get(letterPageIdx));

            int encoded = SocialJournalSyncS2CPacket.measureEncodedBytes(packet);
            if (encoded <= SocialJournalSyncS2CPacket.MAX_ENCODED_BYTES) {
                return packet;
            }
            int overshoot = (encoded - SocialJournalSyncS2CPacket.MAX_ENCODED_BYTES) + 128;
            totalBodyBudget = Math.max(3 * MIN_COLLECTION_SLICE_BYTES, totalBodyBudget - overshoot);
        }
        return packet;
    }

    private static Comparator<DisclosedNpcNote> noteComparator(int sortMode) {
        if (sortMode == SORT_NAME) {
            return Comparator
                    .comparing((DisclosedNpcNote n) -> n.displayName() == null ? "" : n.displayName().toLowerCase(Locale.ROOT))
                    .thenComparing(DisclosedNpcNote::villagerId);
        }
        if (sortMode == SORT_RELATIONSHIP) {
            return Comparator
                    .comparingInt((DisclosedNpcNote n) -> relationshipSortRank(n.relationshipLabelKey())).reversed()
                    .thenComparing(n -> n.displayName() == null ? "" : n.displayName().toLowerCase(Locale.ROOT))
                    .thenComparing(DisclosedNpcNote::villagerId);
        }
        return STABLE_NOTE_ORDER;
    }

    private static int relationshipSortRank(String label) {
        if (label == null) return 0;
        return switch (label) {
            case "spouse", "romantic_partner" -> 100;
            case "engaged", "promised" -> 90;
            case "family_member" -> 85;
            case "confidant" -> 80;
            case "close_friend" -> 70;
            case "friend" -> 60;
            case "mentor", "apprentice", "business_associate", "neighbor" -> 45;
            case "acquaintance" -> 30;
            case "former_partner" -> 20;
            case "rival" -> 10;
            case "adversary" -> 5;
            default -> 0;
        };
    }

    private static boolean matchesFilterAndQuery(
            DisclosedNpcNote n, NotePresentation shown, String normQuery, int filterMode) {
        String lbl = n.relationshipLabelKey();
        boolean passesFilter = switch (filterMode) {
            case FILTER_FRIENDS -> !n.deceased() && ("friend".equals(lbl) || "close_friend".equals(lbl)
                    || "confidant".equals(lbl) || "mentor".equals(lbl)
                    || "apprentice".equals(lbl) || "business_associate".equals(lbl) || "neighbor".equals(lbl));
            case FILTER_FAMILY -> "spouse".equals(lbl) || "engaged".equals(lbl) || "promised".equals(lbl)
                    || "family_member".equals(lbl) || "romantic_partner".equals(lbl)
                    || !n.knownFamilyLinks().isEmpty();
            case FILTER_IN_MEMORY -> n.deceased();
            default -> true;
        };
        if (!passesFilter) {
            return false;
        }
        if (normQuery.isEmpty()) {
            return true;
        }
        String name = shown.displayName() == null ? "" : shown.displayName().toLowerCase(Locale.ROOT);
        String sett = shown.settlementName() == null ? "" : shown.settlementName().toLowerCase(Locale.ROOT);
        String prof = n.knownProfession() == null ? "" : n.knownProfession().toLowerCase(Locale.ROOT);
        return name.contains(normQuery) || sett.contains(normQuery) || prof.contains(normQuery)
                || (lbl != null && lbl.toLowerCase(Locale.ROOT).contains(normQuery));
    }

    /**
     * Allocates per-collection page byte budgets so sparse tabs do not starve active tabs while
     * populated tabs each receive a guaranteed minimum slice and the sum never exceeds {@code totalBudget}.
     */
    static int[] allocateCollectionBudgets(int totalBudget, int notesNeed, int invitesNeed, int lettersNeed) {
        int[] needs = {Math.max(0, notesNeed), Math.max(0, invitesNeed), Math.max(0, lettersNeed)};
        int[] weights = {46, 27, 27};
        int[] alloc = new int[3];
        long sumNeeds = (long) needs[0] + needs[1] + needs[2];
        if (sumNeeds <= totalBudget) {
            alloc[1] = needs[1];
            alloc[2] = needs[2];
            int used = alloc[1] + alloc[2];
            alloc[0] = Math.max(needs[0], Math.max(MIN_COLLECTION_SLICE_BYTES, totalBudget - used));
            return alloc;
        }
        int remaining = totalBudget;
        int activeWeight = 0;
        for (int i = 0; i < 3; i++) {
            if (needs[i] > 0) {
                int floor = Math.min(needs[i], MIN_COLLECTION_SLICE_BYTES);
                alloc[i] = floor;
                remaining -= floor;
                if (needs[i] > alloc[i]) {
                    activeWeight += weights[i];
                }
            }
        }
        // Two passes: distribute proportionally, capping at each collection's need, then redistribute surplus.
        for (int pass = 0; pass < 3 && remaining > 0 && activeWeight > 0; pass++) {
            int nextActiveWeight = 0;
            int roundPool = remaining;
            for (int i = 0; i < 3; i++) {
                int deficit = needs[i] - alloc[i];
                if (deficit <= 0) {
                    continue;
                }
                int share = (int) Math.min(deficit, ((long) roundPool * weights[i]) / activeWeight);
                if (share > 0) {
                    alloc[i] += share;
                    remaining -= share;
                }
                if (needs[i] > alloc[i]) {
                    nextActiveWeight += weights[i];
                }
            }
            if (roundPool == remaining) {
                // Give leftover rounding dust to the first still-hungry collection.
                for (int i = 0; i < 3 && remaining > 0; i++) {
                    int deficit = needs[i] - alloc[i];
                    if (deficit > 0) {
                        int give = Math.min(deficit, remaining);
                        alloc[i] += give;
                        remaining -= give;
                    }
                }
                break;
            }
            activeWeight = nextActiveWeight;
        }
        return alloc;
    }

    private static int totalNoteBytes(List<SocialJournalSyncS2CPacket.NoteEntry> list) {
        int sum = 0;
        for (var e : list) {
            sum += SocialJournalSyncS2CPacket.measureNoteBytes(e);
        }
        return sum;
    }

    private static int totalInviteBytes(List<SocialJournalSyncS2CPacket.InviteEntry> list) {
        int sum = 0;
        for (var e : list) {
            sum += SocialJournalSyncS2CPacket.measureInviteBytes(e);
        }
        return sum;
    }

    private static int totalLetterBytes(List<SocialJournalSyncS2CPacket.LetterEntry> list) {
        int sum = 0;
        for (var e : list) {
            sum += SocialJournalSyncS2CPacket.measureLetterBytes(e);
        }
        return sum;
    }

    static List<List<SocialJournalSyncS2CPacket.NoteEntry>> paginateNotes(
            List<SocialJournalSyncS2CPacket.NoteEntry> allNotes,
            int byteBudget) {
        if (allNotes == null || allNotes.isEmpty()) {
            return List.of(List.of());
        }
        int safeBudget = Math.max(MIN_COLLECTION_SLICE_BYTES, byteBudget);
        List<List<SocialJournalSyncS2CPacket.NoteEntry>> pages = new ArrayList<>();
        List<SocialJournalSyncS2CPacket.NoteEntry> current = new ArrayList<>();
        int currentBytes = 0;
        for (SocialJournalSyncS2CPacket.NoteEntry raw : allNotes) {
            SocialJournalSyncS2CPacket.NoteEntry entry = raw.fitWithinByteBudget(safeBudget);
            int entryBytes = SocialJournalSyncS2CPacket.measureNoteBytes(entry);
            if (!current.isEmpty()
                    && (current.size() >= SocialJournalSyncS2CPacket.MAX_NOTES
                    || currentBytes + entryBytes > safeBudget)) {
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

    static List<List<SocialJournalSyncS2CPacket.InviteEntry>> paginateInvites(
            List<SocialJournalSyncS2CPacket.InviteEntry> allInvites,
            int byteBudget) {
        if (allInvites == null || allInvites.isEmpty()) {
            return List.of(List.of());
        }
        int safeBudget = Math.max(MIN_COLLECTION_SLICE_BYTES, byteBudget);
        List<List<SocialJournalSyncS2CPacket.InviteEntry>> pages = new ArrayList<>();
        List<SocialJournalSyncS2CPacket.InviteEntry> current = new ArrayList<>();
        int currentBytes = 0;
        for (SocialJournalSyncS2CPacket.InviteEntry raw : allInvites) {
            SocialJournalSyncS2CPacket.InviteEntry entry = raw.fitWithinByteBudget(safeBudget);
            int entryBytes = SocialJournalSyncS2CPacket.measureInviteBytes(entry);
            if (!current.isEmpty()
                    && (current.size() >= SocialJournalSyncS2CPacket.MAX_INVITES
                    || currentBytes + entryBytes > safeBudget)) {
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

    static List<List<SocialJournalSyncS2CPacket.LetterEntry>> paginateLetters(
            List<SocialJournalSyncS2CPacket.LetterEntry> allLetters,
            int byteBudget) {
        if (allLetters == null || allLetters.isEmpty()) {
            return List.of(List.of());
        }
        int safeBudget = Math.max(MIN_COLLECTION_SLICE_BYTES, byteBudget);
        List<List<SocialJournalSyncS2CPacket.LetterEntry>> pages = new ArrayList<>();
        List<SocialJournalSyncS2CPacket.LetterEntry> current = new ArrayList<>();
        int currentBytes = 0;
        for (SocialJournalSyncS2CPacket.LetterEntry raw : allLetters) {
            SocialJournalSyncS2CPacket.LetterEntry entry = raw.fitWithinByteBudget(safeBudget);
            int entryBytes = SocialJournalSyncS2CPacket.measureLetterBytes(entry);
            if (!current.isEmpty()
                    && (current.size() >= SocialJournalSyncS2CPacket.MAX_LETTERS
                    || currentBytes + entryBytes > safeBudget)) {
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
        return buildRunecraftSyncPacket(player, null);
    }

    private static SocialRunecraftSyncS2CPacket buildRunecraftSyncPacket(
            ServerPlayer player,
            @javax.annotation.Nullable Map<UUID, Optional<Entity>> loadedCache) {
        if (player == null || player.getServer() == null) {
            return new SocialRunecraftSyncS2CPacket(List.of(), List.of(), false, false, List.of(), List.of(), "");
        }
        var server = player.getServer();
        ServerLevel level = player.serverLevel();
        var life = SocialLifeSavedData.get(server);
        var memories = SocialMemorySavedData.get(server);
        var sites = SiteInstitutionSavedData.get(server);
        long businessDay = SocialClockGovernor.businessDay(server);

        java.util.OptionalInt nearestVillage = McaCompat.findNearestVillageId(level, player.blockPosition(), 96);
        Optional<String> settlementId = nearestVillage.isPresent()
                ? Optional.of(level.dimension().location() + "|" + nearestVillage.getAsInt())
                : Optional.empty();
        String settlementName = nearestVillage.isPresent()
                ? McaCompat.getVillageName(level, nearestVillage.getAsInt())
                        .flatMap(name -> AudienceNames.forViewer(player, name))
                        .orElse("")
                : "";

        dev.otectus.mcaconversations.social.relationship.RelationshipRecord bestPersonalRel = null;
        var relData = dev.otectus.mcaconversations.social.relationship.RelationshipSavedData.get(server);
        for (UUID npcId : life.journalForPlayer(player.getUUID()).keySet()) {
            var recOpt = relData.peek(npcId, player.getUUID());
            if (recOpt.isPresent()) {
                var rec = recOpt.get();
                if (bestPersonalRel == null
                        || rec.get(dev.otectus.mcaconversations.social.relationship.RelationshipDimension.TRUST)
                        > bestPersonalRel.get(dev.otectus.mcaconversations.social.relationship.RelationshipDimension.TRUST)) {
                    bestPersonalRel = rec;
                }
            }
        }

        var standingMap = SixAudienceStandingResolver.resolveActive(
                level, player, settlementId, bestPersonalRel, loadedCache);
        List<SocialRunecraftSyncS2CPacket.StandingSummaryEntry> standing = new ArrayList<>();
        for (var view : standingMap.values()) {
            standing.add(new SocialRunecraftSyncS2CPacket.StandingSummaryEntry(
                    view.audience().key(),
                    view.standingBandKey(),
                    view.primaryReasonKey().orElse(""),
                    view.confidentialPersonalTrustSeparated()));
        }

        List<SocialRunecraftSyncS2CPacket.ReturnCardEntry> cards = new ArrayList<>();
        MinecraftServer cardServer = player.getServer();
        CorrespondencePolicy.GiverCache givers = new CorrespondencePolicy.GiverCache();
        for (var card : ReturnSummaryService.buildLetterCards(
                life, memories, sites, player.getUUID(),
                PerspectiveVoiceRenderer.Voice.SETTLEMENT_CHRONICLER, businessDay,
                letter -> {
                    if (!letter.delivered() && dev.otectus.mcaconversations.compat.policy.PersonaAccess.modern()) {
                        return Optional.empty();
                    }
                    var shown = LetterSenders.present(cardServer, player, letter);
                    return shown.senderVisible()
                            ? Optional.of(new ReturnSummaryService.LetterCardText(
                                    shown.sender(), shown.settlement(), shown.subject()))
                            : Optional.empty();
                },
                inv -> {
                    if (CorrespondencePolicy.contact(cardServer, inv.issuerVillagerId(), player.getUUID(), givers).blocked()) {
                        return Optional.empty();
                    }
                    String issuer = resolveInviteIssuerName(cardServer, level, player, life, player.getUUID(), inv.issuerVillagerId());
                    String sett = AudienceNames.forViewer(player, inv.settlementName().orElse("")).orElse("");
                    return Optional.of(new ReturnSummaryService.InviteCardText(
                            issuer, sett, "mcaconversations.invitation." + inv.kind().key()));
                })) {
            cards.add(new SocialRunecraftSyncS2CPacket.ReturnCardEntry(
                    card.cardId(), card.proseLine(), card.recordedDay(),
                    card.templateKey(), card.actorLabel(), card.settlementLabel(), card.detailKey()));
        }

        var quiet = life.quietPreferences().get(player.getUUID());
        List<String> choiceIds = SocialActivityOrchestrator.activeSessionForPlayer(player.getUUID())
                .map(s -> SocialActivityOrchestrator.availableMicroChoices(s.activityId())
                        .stream().map(c -> c.choiceId()).toList())
                .orElse(List.of());

        return new SocialRunecraftSyncS2CPacket(
                standing, cards, quiet.doNotDisturb(), quiet.quietHoursOnly(),
                List.copyOf(quiet.mutedSettlements()), choiceIds, settlementName);
    }

    private static final Map<UUID, PageSelection> LAST_PAGES_BY_PLAYER =
            new java.util.concurrent.ConcurrentHashMap<>();

    public static void clearPlayerPage(UUID playerId) {
        if (playerId != null) {
            LAST_PAGES_BY_PLAYER.remove(playerId);
            LAST_TRACE.remove(playerId);
            DIRTY_SYNC_PLAYERS.remove(playerId);
        }
    }

    public static PageSelection currentPagesFor(UUID playerId) {
        return playerId == null ? PageSelection.FIRST
                : LAST_PAGES_BY_PLAYER.getOrDefault(playerId, PageSelection.FIRST);
    }

    public static void sendSyncTo(ServerPlayer player) {
        if (player == null) {
            return;
        }
        PageSelection pages = currentPagesFor(player.getUUID());
        sendSyncTo(player, 0L, pages.notesPage(), pages.invitesPage(), pages.lettersPage(),
                pages.searchQuery(), pages.filterMode(), pages.sortMode());
    }

    public static void sendSyncTo(ServerPlayer player, int notesPage) {
        if (player == null) {
            return;
        }
        PageSelection prev = currentPagesFor(player.getUUID());
        sendSyncTo(player, 0L, notesPage, prev.invitesPage(), prev.lettersPage(),
                prev.searchQuery(), prev.filterMode(), prev.sortMode());
    }

    public static void sendSyncTo(
            ServerPlayer player,
            long requestId,
            int notesPage,
            int invitesPage,
            int lettersPage) {
        if (player == null) {
            return;
        }
        PageSelection prev = currentPagesFor(player.getUUID());
        sendSyncTo(player, requestId, notesPage, invitesPage, lettersPage,
                prev.searchQuery(), prev.filterMode(), prev.sortMode());
    }

    public static void sendSyncTo(
            ServerPlayer player,
            long requestId,
            int notesPage,
            int invitesPage,
            int lettersPage,
            String searchQuery,
            int filterMode,
            int sortMode) {
        if (player == null || player.hasDisconnected()) {
            return;
        }
        Map<UUID, Optional<Entity>> loadedCache = new java.util.HashMap<>();
        SocialJournalSyncS2CPacket packet = buildSyncPacket(
                player.serverLevel(), player.getUUID(), requestId,
                notesPage, invitesPage, lettersPage,
                searchQuery, filterMode, sortMode, loadedCache);
        LAST_PAGES_BY_PLAYER.put(player.getUUID(), new PageSelection(
                packet.pageIndex(), packet.invitesPageIndex(), packet.lettersPageIndex(),
                searchQuery, filterMode, sortMode));
        // Standard journal sync stays completely independent of Runecraft sync.
        ConversationsNetwork.sendJournalSync(player, packet);
        try {
            ConversationsNetwork.sendRunecraftSync(player, buildRunecraftSyncPacket(player, loadedCache));
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Optional Runecraft social sync skipped", t);
        }
    }

    public static void openJournalFor(ServerPlayer player, int tab) {
        if (player == null || player.hasDisconnected()) {
            return;
        }
        reconcilePlayerJournalIfNeeded(player);
        sendSyncTo(player, 0L, 0, 0, 0);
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
