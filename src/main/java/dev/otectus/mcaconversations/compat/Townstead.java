package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.season.CalendarSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * The one question every Townstead consumer asks — is it live, and may this feature use it — and the
 * per-villager state they all read from (Townstead spec §5, §7; plan "Adapter and state").
 *
 * <p>Always loaded and free of any Townstead type: it only ever talks to {@link TownsteadBridge},
 * whose no-op holder answers empty views when Townstead is absent. Every config read here is
 * never-throw, because conditions are scored from datapack reloads and entity ticks that can run
 * before the common config has loaded.
 *
 * <h2>Three caches, kept apart</h2>
 *
 * <ul>
 *   <li><b>Entity state</b> — keyed by server lifecycle ({@link ServerEpoch}), dimension and villager
 *       UUID, stamped with the content/settings {@link #generation()}: the snapshot, needs, career,
 *       work, hangout, village and Persona reads.</li>
 *   <li><b>Viewer facts</b> — the same key plus the viewing player, for one tick only: Townstead's
 *       player-relationship and held-item tags differ per player and must never share an answer.</li>
 *   <li><b>Village state</b> — keyed by lifecycle, dimension and MCA village id, because MCA allocates
 *       village ids per dimension.</li>
 * </ul>
 *
 * <p>All are bounded and lazy. They are dropped on server stop, invalidated per villager or village by
 * Townstead's events, and invalidated wholesale when the {@link #generation()} moves: a content reload
 * committing, or the world's Switchboard changing.
 */
public final class Townstead {

    /** Snapshots live this many ticks unless a caller asks for longer (chat scans do). */
    private static final int EVALUATION_TICKS = 1;
    /** A bound on each cache, so a village of thousands cannot grow one without limit. */
    private static final int MAX_CACHED = 512;
    /** Careers and production change on events, not on ticks; re-read at most this often. */
    private static final int CAREER_TICKS = 200;
    private static final int WORK_TICKS = 100;
    private static final int HANGOUT_TICKS = 20;
    private static final int VILLAGE_TICKS = 600;
    /** Without an event feed the Switchboard is re-read at most this often. */
    private static final int SETTINGS_POLL_TICKS = 200;
    /** After a failed Switchboard read, retry this soon. */
    private static final int SETTINGS_RETRY_TICKS = 40;
    /** Most queued Townstead signals; the oldest are dropped, and counted, past this. */
    static final int MAX_PENDING = 1024;

    private static final Map<EntityKey, Cached<TownsteadSnapshot>> CACHE = new ConcurrentHashMap<>();
    private static final Map<EntityKey, Cached<TownsteadNeedsView>> NEEDS = new ConcurrentHashMap<>();
    private static final Map<EntityKey, Cached<TownsteadCareerView>> CAREERS = new ConcurrentHashMap<>();
    private static final Map<EntityKey, Cached<TownsteadWorkView>> WORK = new ConcurrentHashMap<>();
    private static final Map<EntityKey, Cached<TownsteadHangoutView>> HANGOUTS = new ConcurrentHashMap<>();
    private static final Map<EntityKey, Cached<TownsteadVillageView>> VILLAGES = new ConcurrentHashMap<>();
    private static final Map<ViewerKey, Cached<Set<String>>> VIEWER_TAGS = new ConcurrentHashMap<>();
    private static final Map<VillageKey, Cached<TownsteadSpiritView>> SPIRITS = new ConcurrentHashMap<>();
    private static final Map<VillageKey, Cached<TownsteadGovernanceView>> GOVERNANCE = new ConcurrentHashMap<>();
    private static final AtomicLong HITS = new AtomicLong();
    private static final AtomicLong MISSES = new AtomicLong();
    private static final AtomicLong GENERATION = new AtomicLong();

    private static volatile TownsteadSettingsView settings = TownsteadSettingsView.NONE;
    private static volatile long settingsReadTick = Long.MIN_VALUE;
    private static volatile AutoCloseable subscription = () -> {
    };
    private static volatile boolean subscribed;

    private static final ArrayDeque<TownsteadSignal> PENDING = new ArrayDeque<>();
    private static final AtomicLong SIGNALS = new AtomicLong();
    private static final AtomicLong DROPPED = new AtomicLong();
    private static final List<BiConsumer<MinecraftServer, TownsteadSignal>> DRAINERS = new CopyOnWriteArrayList<>();

    /** Cache counters since the last {@link #clearCaches()}, for the status command. */
    public record CacheStats(long hits, long misses, int size, int viewerEntries, int villageEntries,
                             int pendingSignals, long signals, long droppedSignals, boolean subscribed,
                             long generation) {

        /** The pre-1.8.2 three-counter shape. */
        public CacheStats(long hits, long misses, int size) {
            this(hits, misses, size, 0, 0, 0, 0L, 0L, false, 0L);
        }
    }

    record EntityKey(long epoch, String dimension, UUID uuid) {
    }

    record ViewerKey(long epoch, String dimension, UUID villager, UUID viewer) {
    }

    record VillageKey(long epoch, String dimension, int villageId) {
    }

    private record Cached<T>(long gameTime, int ttl, long generation, T value) {
        boolean fresh(long now, int wanted) {
            return generation == GENERATION.get() && now >= gameTime && now - gameTime < Math.min(wanted, ttl);
        }
    }

    private Townstead() {
    }

    public static TownsteadBridge bridge() {
        return TownsteadBridge.Holder.get();
    }

    public static boolean isLoaded() {
        try {
            return net.neoforged.fml.ModList.get() != null
                    && net.neoforged.fml.ModList.get().isLoaded("townstead");
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Townstead is installed, bound at least partly, and the integration is switched on. */
    public static boolean active() {
        try {
            return bool(() -> McaConversationsConfig.COMMON.townsteadEnabled.get(), true)
                    && bridge().isAvailable();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean has(TownsteadCapability capability) {
        return active() && bridge().has(capability);
    }

    // --- The world's Switchboard ----------------------------------------------------------------

    /** The Switchboard as last read: {@link TownsteadSettingsView#NONE} without a settings API. */
    public static TownsteadSettingsView settings() {
        return settings;
    }

    /**
     * Whether one Townstead system runs in this world, combined with whether the integration is live.
     * Unknown systems, and every system on a build with no Switchboard, read as on.
     */
    public static boolean system(String system) {
        return active() && settings.systemEnabled(system);
    }

    /** Re-reads the Switchboard now. Called at server start (no event fires for a world load) and on change. */
    public static void refreshSettings(MinecraftServer server) {
        if (server == null || !active() || !bridge().has(TownsteadCapability.READ_SETTINGS)) {
            settings = TownsteadSettingsView.NONE;
            return;
        }
        TownsteadSettingsView before = settings;
        TownsteadSettingsView now = bridge().settings(server);
        settings = now;
        settingsReadTick = server.getTickCount();
        if (!now.disabled().equals(before.disabled()) || now.source() != before.source()
                || !now.systems().equals(before.systems())
                || now.npcConversations() != before.npcConversations()) {
            bumpGeneration();
            if (now.source() == TownsteadSettingsView.Source.KNOWN) {
                dev.otectus.mcaconversations.compat.state.TownsteadIntegrationLedger.switchboard(
                        now.disabled(), now.systems(), server.overworld().getGameTime());
            }
        }
    }

    /**
     * Reconciles the Switchboard on a slow cadence, with or without an event feed: an event can be
     * missed (a failed subscription, a dropped queue entry), and the read is cheap. After a failed
     * read it retries sooner, so a transient failure does not leave content off for ten seconds.
     */
    public static void pollSettings(MinecraftServer server) {
        if (server == null || !active() || !bridge().has(TownsteadCapability.READ_SETTINGS)) {
            return;
        }
        long tick = server.getTickCount();
        int interval = settings.source() == TownsteadSettingsView.Source.FAILED
                ? SETTINGS_RETRY_TICKS : SETTINGS_POLL_TICKS;
        if (settingsReadTick == Long.MIN_VALUE || tick - settingsReadTick >= interval) {
            refreshSettings(server);
        }
    }

    // --- Feature switches -----------------------------------------------------------------------

    public static boolean contentEnabled() {
        return active() && bool(() -> McaConversationsConfig.COMMON.townsteadContentEnabled.get(), true);
    }

    public static boolean conditionsEnabled() {
        return active() && bool(() -> McaConversationsConfig.COMMON.townsteadContextConditionsEnabled.get(), true);
    }

    public static boolean checkFitEnabled() {
        return active() && bool(() -> McaConversationsConfig.COMMON.townsteadContextCheckFitEnabled.get(), true);
    }

    /** Reactions also need the world's {@code reactions} system on. */
    public static boolean reactionsEnabled() {
        return active() && bool(() -> McaConversationsConfig.COMMON.townsteadReactionsEnabled.get(), true)
                && system(TownsteadSystems.REACTIONS);
    }

    public static boolean emotionEffectsEnabled() {
        return bool(() -> McaConversationsConfig.COMMON.townsteadEmotionEffectsEnabled.get(), true);
    }

    /**
     * Conversations' own {@code scheduleRespectEnabled} switch, whatever the world's systems: off, a
     * villager's Townstead day changes nothing about greetings, ambient replies, topics or holds.
     */
    public static boolean attentionRespectEnabled() {
        return active() && bool(() -> McaConversationsConfig.COMMON.townsteadScheduleRespectEnabled.get(), true);
    }

    /** A shift only means something while the world's {@code shifts} system runs. */
    public static boolean scheduleRespectEnabled() {
        return active() && bool(() -> McaConversationsConfig.COMMON.townsteadScheduleRespectEnabled.get(), true)
                && system(TownsteadSystems.SHIFTS);
    }

    public static boolean dialogueTrackingEnabled() {
        return active()
                && bool(() -> McaConversationsConfig.COMMON.townsteadTypedChatDialogueTrackingEnabled.get(), true);
    }

    public static boolean giftNeedObservationEnabled() {
        return active() && bool(() -> McaConversationsConfig.COMMON.townsteadGiftNeedObservationEnabled.get(), true);
    }

    public static boolean gossipEnabled() {
        return active() && bool(() -> McaConversationsConfig.COMMON.townsteadGossipEnabled.get(), true);
    }

    public static boolean customPersonalityProfilesEnabled() {
        return active()
                && bool(() -> McaConversationsConfig.COMMON.townsteadCustomPersonalityProfilesEnabled.get(), true);
    }

    /** Career and tier talk: the world's {@code careers} system must run. */
    public static boolean careersEnabled() {
        return contentEnabled() && system(TownsteadSystems.CAREERS);
    }

    /** "What are you working on?": the {@code work} system and its own switch. */
    public static boolean workTopicsEnabled() {
        return careersEnabled() && system(TownsteadSystems.WORK)
                && bool(() -> McaConversationsConfig.COMMON.townsteadWorkTopicsEnabled.get(), true);
    }

    /** Hangout venue and phase as conversation context. */
    public static boolean hangoutContextEnabled() {
        return contentEnabled() && system(TownsteadSystems.HANGOUTS)
                && bool(() -> McaConversationsConfig.COMMON.townsteadHangoutContextEnabled.get(), true);
    }

    /** Settlement culture as conversation context. */
    public static boolean cultureTopicsEnabled() {
        return contentEnabled() && system(TownsteadSystems.CULTURES)
                && bool(() -> McaConversationsConfig.COMMON.townsteadCultureTopicsEnabled.get(), true);
    }

    /** Cold and heat check-ins. */
    public static boolean thermalDialogueEnabled() {
        return contentEnabled()
                && bool(() -> McaConversationsConfig.COMMON.townsteadThermalDialogueEnabled.get(), true);
    }

    /** Reading what villagers have heard from Chronicles, for wording only. */
    public static boolean chronicleImportsEnabled() {
        return active() && system(TownsteadSystems.CHRONICLES)
                && bool(() -> McaConversationsConfig.COMMON.townsteadChronicleImportsEnabled.get(), true);
    }

    /** Recording committed Conversations milestones as Chronicle moments. */
    public static boolean chroniclePublicationsEnabled() {
        return active() && system(TownsteadSystems.CHRONICLES)
                && bool(() -> McaConversationsConfig.COMMON.townsteadChroniclePublicationsEnabled.get(), true);
    }

    /** Politics as context: the world's {@code politics} system must run. */
    public static boolean politicsEnabled() {
        return contentEnabled() && system(TownsteadSystems.POLITICS);
    }

    /** Townstead's calendar answers only while its {@code calendar} system runs in this world. */
    public static boolean calendarAvailable() {
        return has(TownsteadCapability.READ_CALENDAR) && system(TownsteadSystems.CALENDAR);
    }

    public static CalendarSource calendarSource() {
        try {
            CalendarSource source = McaConversationsConfig.COMMON.calendarSource.get();
            return source == null ? CalendarSource.AUTO : source;
        } catch (Throwable t) {
            return CalendarSource.AUTO;
        }
    }

    public static boolean legacyHolidayFallback() {
        return bool(() -> McaConversationsConfig.COMMON.useLegacyHolidayFallbackWithTownstead.get(), false);
    }

    public static int maxCheckFit() {
        return integer(() -> McaConversationsConfig.COMMON.townsteadMaxCheckFit.get(), 8);
    }

    public static int contextCacheTicks() {
        return Math.max(1, integer(() -> McaConversationsConfig.COMMON.townsteadContextCacheTicks.get(), 20));
    }

    public static int needCrisisCooldownDays() {
        return integer(() -> McaConversationsConfig.COMMON.townsteadNeedCrisisCooldownDays.get(), 2);
    }

    public static int buildingRemovalConfirmScans() {
        return Math.max(1, integer(() -> McaConversationsConfig.COMMON.townsteadBuildingRemovalConfirmScans.get(), 2));
    }

    public static boolean debug() {
        return bool(() -> McaConversationsConfig.COMMON.townsteadDebug.get(), false);
    }

    // --- Entity state ---------------------------------------------------------------------------

    /** This villager's snapshot for the current evaluation (one tick). */
    public static TownsteadSnapshot snapshot(Entity villager) {
        return snapshot(villager, EVALUATION_TICKS);
    }

    /**
     * This villager's snapshot, reused for up to {@code ttlTicks}. {@link TownsteadSnapshot#EMPTY}
     * when Townstead is not active or there is no villager.
     */
    public static TownsteadSnapshot snapshot(Entity villager, int ttlTicks) {
        if (villager == null || villager.level() == null || !active()) {
            return TownsteadSnapshot.EMPTY;
        }
        return cached(CACHE, key(villager), villager, Math.max(1, ttlTicks), () -> read(villager), true);
    }

    /**
     * A snapshot this cache already holds for {@code villager} that was read after {@code sinceTick},
     * or null. Reads nothing: it lets a longer-lived consumer notice that somebody else's fresh read
     * changed what it cached, at no cost of its own.
     */
    public static TownsteadSnapshot cachedNewerThan(Entity villager, long sinceTick) {
        if (villager == null || villager.level() == null) {
            return null;
        }
        Cached<TownsteadSnapshot> cached = CACHE.get(key(villager));
        return cached != null && cached.generation() == GENERATION.get() && cached.gameTime() > sinceTick
                ? cached.value() : null;
    }

    /** Just the needs, read on their own where the adapter can: attention and gift checks use this. */
    public static TownsteadNeedsView needs(Entity villager, int ttlTicks) {
        if (villager == null || villager.level() == null || !has(TownsteadCapability.READ_NEEDS)) {
            return TownsteadNeedsView.EMPTY;
        }
        return cached(NEEDS, key(villager), villager, Math.max(1, ttlTicks), () -> bridge().needs(villager), false);
    }

    /** The villager's career; {@link TownsteadCareerView#EMPTY} unless careers are bound and running. */
    public static TownsteadCareerView career(Entity villager) {
        if (villager == null || villager.level() == null || !has(TownsteadCapability.READ_CAREER)
                || !system(TownsteadSystems.CAREERS)) {
            return TownsteadCareerView.EMPTY;
        }
        return cached(CAREERS, key(villager), villager, CAREER_TICKS, () -> bridge().career(villager), false);
    }

    /** What the villager is producing; {@link TownsteadWorkView#EMPTY} unless work is bound and running. */
    public static TownsteadWorkView work(Entity villager) {
        if (villager == null || villager.level() == null || !has(TownsteadCapability.READ_WORK)
                || !system(TownsteadSystems.WORK)) {
            return TownsteadWorkView.EMPTY;
        }
        return cached(WORK, key(villager), villager, WORK_TICKS, () -> bridge().work(villager), false);
    }

    /** The villager's hangout visit; {@link TownsteadHangoutView#EMPTY} unless hangouts are bound and running. */
    public static TownsteadHangoutView hangout(Entity villager) {
        if (villager == null || villager.level() == null || !has(TownsteadCapability.READ_HANGOUTS)
                || !system(TownsteadSystems.HANGOUTS)) {
            return TownsteadHangoutView.EMPTY;
        }
        return cached(HANGOUTS, key(villager), villager, HANGOUT_TICKS, () -> bridge().hangout(villager), false);
    }

    /** The villager's home village with its culture; {@link TownsteadVillageView#EMPTY} when unbound. */
    public static TownsteadVillageView village(Entity villager) {
        if (villager == null || villager.level() == null || !has(TownsteadCapability.READ_VILLAGE)) {
            return TownsteadVillageView.EMPTY;
        }
        return cached(VILLAGES, key(villager), villager, VILLAGE_TICKS, () -> bridge().village(villager), false);
    }

    /**
     * Whether the villager is an authored Persona, read fresh (no cache: an authorization must never
     * ride a cached negative). Independent of {@code townsteadEnabled}: recognition is a safety read,
     * not content. {@link TownsteadPersonaView#UNKNOWN} when unbound or unreadable. Policy decisions go
     * through {@link dev.otectus.mcaconversations.compat.policy.InteractionPolicy}, not this.
     */
    public static TownsteadPersonaView persona(Entity villager) {
        if (villager == null || villager.level() == null || !bridge().has(TownsteadCapability.STORY_POLICY)) {
            return TownsteadPersonaView.UNKNOWN;
        }
        try {
            return bridge().persona(villager);
        } catch (Throwable t) {
            return TownsteadPersonaView.UNKNOWN;
        }
    }

    // --- Viewer facts ---------------------------------------------------------------------------

    /**
     * Townstead's context tags as {@code viewer} sees them. With API v1 the relationship and held-item
     * tags are computed for that one player, cached for a single tick. Without it (the legacy adapter,
     * or no viewer) the villager-wide tags are returned with every viewer-dependent tag removed,
     * because Townstead derived those from whoever happened to be nearby.
     */
    public static Set<String> tagsFor(Entity villager, ServerPlayer viewer) {
        if (villager == null || villager.level() == null || !active()) {
            return Set.of();
        }
        if (viewer == null || !bridge().has(TownsteadCapability.VIEWER_CONTEXT_TAGS)) {
            return withoutViewerTags(snapshot(villager).tags());
        }
        ViewerKey key = new ViewerKey(ServerEpoch.current(), dimension(villager), villager.getUUID(), viewer.getUUID());
        long now = villager.level().getGameTime();
        Cached<Set<String>> cached = VIEWER_TAGS.get(key);
        if (cached != null && cached.fresh(now, EVALUATION_TICKS)) {
            HITS.incrementAndGet();
            return cached.value();
        }
        MISSES.incrementAndGet();
        Set<String> tags;
        try {
            tags = Set.copyOf(bridge().contextTags(villager, viewer));
        } catch (Throwable t) {
            tags = Set.of();
        }
        if (VIEWER_TAGS.size() >= MAX_CACHED) {
            VIEWER_TAGS.clear();
        }
        VIEWER_TAGS.put(key, new Cached<>(now, EVALUATION_TICKS, GENERATION.get(), tags));
        return tags;
    }

    /** Townstead's player-relationship and held-item tags: derived from whoever is nearby. */
    public static boolean viewerDependent(String tag) {
        return tag != null && (tag.startsWith("near_player_") || tag.equals("being_watched_by_player")
                || tag.startsWith("player_holding"));
    }

    static Set<String> withoutViewerTags(Set<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return Set.of();
        }
        Set<String> out = new HashSet<>(tags);
        out.removeIf(Townstead::viewerDependent);
        return Set.copyOf(out);
    }

    /**
     * The name {@code viewer} knows this text's Personas by: a told-only family name is removed until
     * Townstead says the viewer was told it. Identity when Persona masking is not bound.
     */
    public static String nameFor(ServerPlayer viewer, String text) {
        return dev.otectus.mcaconversations.compat.policy.AudienceNames.forViewer(viewer, text)
                .orElseGet(() -> dev.otectus.mcaconversations.compat.policy.AudienceNames.neutral().getString());
    }

    /**
     * As {@link #nameFor}, for text that can reach anyone: every told-only family name is hidden, and
     * a text that cannot be masked comes back as the neutral reference, never raw.
     */
    public static UnaryOperator<String> publicNameMask(MinecraftServer server) {
        return text -> dev.otectus.mcaconversations.compat.policy.AudienceNames.forAnyone(server, text)
                .orElseGet(() -> dev.otectus.mcaconversations.compat.policy.AudienceNames.neutral().getString());
    }

    // --- Village state --------------------------------------------------------------------------

    /** One village's spirit, keyed by dimension and id; {@link TownsteadSpiritView#EMPTY} when unknown. */
    public static TownsteadSpiritView spirit(ServerLevel level, int villageId) {
        if (level == null || villageId < 0 || !has(TownsteadCapability.READ_SPIRIT) || !system(TownsteadSystems.SPIRIT)) {
            return TownsteadSpiritView.EMPTY;
        }
        return cachedVillage(SPIRITS, level, villageId, () -> bridge().spiritForVillage(level, villageId));
    }

    /** Who governs one village; {@link TownsteadGovernanceView#EMPTY} when unknown or politics is off. */
    public static TownsteadGovernanceView governance(ServerLevel level, int villageId) {
        if (level == null || villageId < 0 || !has(TownsteadCapability.READ_POLITICS)
                || !system(TownsteadSystems.POLITICS)) {
            return TownsteadGovernanceView.EMPTY;
        }
        return cachedVillage(GOVERNANCE, level, villageId, () -> bridge().governance(level, villageId));
    }

    // --- Invalidation and lifecycle -------------------------------------------------------------

    /** The content and settings generation every cached entry is stamped with. */
    public static long generation() {
        return GENERATION.get();
    }

    /** A content reload committed, or the Switchboard changed: nothing cached before may be served. */
    public static void bumpGeneration() {
        GENERATION.incrementAndGet();
    }

    /** Forgets everything cached about one villager, in every dimension. */
    public static void invalidate(UUID villager) {
        if (villager == null) {
            return;
        }
        for (Map<EntityKey, ?> cache : List.<Map<EntityKey, ?>>of(CACHE, NEEDS, CAREERS, WORK, HANGOUTS, VILLAGES)) {
            cache.keySet().removeIf(key -> key.uuid().equals(villager));
        }
        VIEWER_TAGS.keySet().removeIf(key -> key.villager().equals(villager));
        dev.otectus.mcaconversations.compat.policy.PersonaAccess.invalidate(villager);
    }

    /** Forgets one villager's viewer-dependent facts: a relationship just moved. */
    public static void invalidateViewerFacts(UUID villager) {
        if (villager != null) {
            VIEWER_TAGS.keySet().removeIf(key -> key.villager().equals(villager));
        }
    }

    /** Forgets one village's cached state. {@code dimension} is a dimension id such as {@code minecraft:overworld}. */
    public static void invalidateVillage(String dimension, int villageId) {
        SPIRITS.keySet().removeIf(key -> key.villageId() == villageId && key.dimension().equals(dimension));
        GOVERNANCE.keySet().removeIf(key -> key.villageId() == villageId && key.dimension().equals(dimension));
    }

    /** Forgets every villager's work view: a worksite appeared or went. */
    public static void invalidateWork() {
        WORK.clear();
    }

    /** Drops every cached read: server stop, config change, or a test. */
    public static void clearCaches() {
        for (Map<?, ?> cache : List.<Map<?, ?>>of(CACHE, NEEDS, CAREERS, WORK, HANGOUTS, VILLAGES,
                VIEWER_TAGS, SPIRITS, GOVERNANCE)) {
            cache.clear();
        }
        dev.otectus.mcaconversations.compat.policy.PersonaAccess.clear();
        HITS.set(0L);
        MISSES.set(0L);
    }

    public static CacheStats cacheStats() {
        int pending;
        synchronized (PENDING) {
            pending = PENDING.size();
        }
        return new CacheStats(HITS.get(), MISSES.get(), CACHE.size(), VIEWER_TAGS.size(),
                SPIRITS.size() + GOVERNANCE.size(), pending, SIGNALS.get(), DROPPED.get(), subscribed,
                GENERATION.get());
    }

    /**
     * A world started: read the Switchboard (Townstead posts no settings event for a world load) and
     * subscribe to Townstead's events. Called after {@link ServerEpoch#advance()}.
     */
    public static void serverStarted(MinecraftServer server) {
        clearCaches();
        synchronized (PENDING) {
            PENDING.clear();
        }
        closeSubscription();
        settings = TownsteadSettingsView.NONE;
        settingsReadTick = Long.MIN_VALUE;
        try {
            bridge().resetRuntimeHealth();
        } catch (Throwable ignored) {
            // A bridge that cannot reset keeps its withdrawals; nothing is widened by that.
        }
        // Conversations' own durable state: opened whether or not Townstead is here, never reset by its removal.
        dev.otectus.mcaconversations.compat.state.TownsteadIntegrationLedger.serverStarted(server);
        dev.otectus.mcaconversations.compat.state.TownsteadIntegrationLedger.prune(server.overworld().getGameTime());
        if (!active()) {
            return;
        }
        refreshSettings(server);
        if (bridge().has(TownsteadCapability.EVENTS)) {
            try {
                subscription = bridge().subscribeEvents(Townstead::onSignal);
                // Only listeners that were actually installed count: a pass that installed nothing
                // must leave polling on, and gift attribution must not assume an event will come.
                TownsteadBridge.SubscriptionReport report = bridge().lastSubscription();
                subscribed = report.live() > 0 || report == TownsteadBridge.SubscriptionReport.NONE
                        && !"api-v1".equals(bridge().adapter());
                if (report.failed() > 0) {
                    McaConversations.LOGGER.warn("Townstead event subscriptions: {} live, {} failed ({}); the "
                            + "missing kinds are reconciled by polling.", report.live(), report.failed(),
                            report.failedKinds());
                }
            } catch (Throwable t) {
                McaConversations.LOGGER.warn("Could not subscribe to Townstead's events; state is polled instead.", t);
                subscription = () -> {
                };
                subscribed = false;
            }
        }
    }

    /** A world stopped: release every subscription and forget every queued signal and cached read. */
    public static void serverStopped() {
        dev.otectus.mcaconversations.compat.state.TownsteadIntegrationLedger.serverStopped();
        closeSubscription();
        synchronized (PENDING) {
            PENDING.clear();
        }
        settings = TownsteadSettingsView.NONE;
        settingsReadTick = Long.MIN_VALUE;
        clearCaches();
    }

    private static void closeSubscription() {
        AutoCloseable current = subscription;
        subscription = () -> {
        };
        subscribed = false;
        try {
            current.close();
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Closing Townstead event subscriptions failed", t);
        }
    }

    // --- Events ---------------------------------------------------------------------------------

    /** Registers a consumer for drained signals. Set up once, at mod construction. */
    public static void onSignals(BiConsumer<MinecraftServer, TownsteadSignal> drainer) {
        if (drainer != null) {
            DRAINERS.add(drainer);
        }
    }

    /**
     * Townstead's listener: runs synchronously on the server thread right after the change committed.
     * Only invalidates and enqueues; narrative work happens when the queue is drained on the next tick.
     */
    static void onSignal(TownsteadSignal signal) {
        if (signal == null) {
            return;
        }
        SIGNALS.incrementAndGet();
        try {
            invalidateFor(signal);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Townstead invalidation for {} failed", signal.kind(), t);
        }
        synchronized (PENDING) {
            if (PENDING.size() >= MAX_PENDING) {
                PENDING.pollFirst();
                DROPPED.incrementAndGet();
            }
            PENDING.addLast(signal);
        }
    }

    /** Test seam for {@link #onSignal}. */
    public static void acceptForTest(TownsteadSignal signal) {
        onSignal(signal);
    }

    private static void invalidateFor(TownsteadSignal signal) {
        switch (signal.kind()) {
            case SETTINGS_CHANGED -> {
                // The world's operator changed what runs here; read it back before the next choice.
                bumpGeneration();
                settingsReadTick = Long.MIN_VALUE;
            }
            case BUILDING_ESTABLISHED, BUILDING_REMOVED, BUILDING_UPGRADED, SPIRIT_CHANGED, VILLAGE_NEEDS_BAND ->
                    invalidateVillage(signal.dimension(), signal.villageId());
            case WORKSITE_REGISTERED, WORKSITE_REMOVED -> invalidateWork();
            case DIALOGUE_OPENED, DIALOGUE_CLOSED -> invalidateViewerFacts(signal.subject());
            case CALENDAR_ROLLOVER, CHRONICLE_RECORDED, CONVERSATION_HELD -> {
                // Nothing per villager to forget: the calendar is read live, Chronicles are not cached.
            }
            default -> {
                if (signal.hasSubject()) {
                    invalidate(signal.subject());
                }
            }
        }
    }

    /**
     * Hands up to {@code budget} queued signals to the registered drainers, oldest first, on the server
     * thread at the end of a tick. A settings change is read back first, so a drained signal is judged
     * against the Switchboard it was raised under.
     */
    public static int drain(MinecraftServer server, int budget) {
        if (server != null && settingsReadTick == Long.MIN_VALUE && active()
                && bridge().has(TownsteadCapability.READ_SETTINGS)) {
            refreshSettings(server);
        }
        int handled = 0;
        while (handled < budget) {
            TownsteadSignal next;
            synchronized (PENDING) {
                next = PENDING.pollFirst();
            }
            if (next == null) {
                break;
            }
            handled++;
            for (BiConsumer<MinecraftServer, TownsteadSignal> drainer : DRAINERS) {
                try {
                    drainer.accept(server, next);
                } catch (Throwable t) {
                    McaConversations.LOGGER.debug("A Townstead signal consumer failed on {}", next.kind(), t);
                }
            }
        }
        return handled;
    }

    /** True while Townstead's event feed is subscribed, so polling can defer to it. */
    public static boolean eventsLive() {
        return subscribed && active();
    }

    // --- internals ------------------------------------------------------------------------------

    private static EntityKey key(Entity villager) {
        return new EntityKey(ServerEpoch.current(), dimension(villager), villager.getUUID());
    }

    static String dimension(Entity entity) {
        try {
            return entity.level().dimension().location().toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private static <T> T cached(Map<EntityKey, Cached<T>> cache, EntityKey key, Entity villager, int ttl,
                                Supplier<T> read, boolean countStats) {
        long now = villager.level().getGameTime();
        Cached<T> cached = cache.get(key);
        if (cached != null && cached.fresh(now, ttl)) {
            if (countStats) {
                HITS.incrementAndGet();
            }
            return cached.value();
        }
        if (countStats) {
            MISSES.incrementAndGet();
        }
        T fresh = read.get();
        if (cache.size() >= MAX_CACHED) {
            cache.clear();
        }
        cache.put(key, new Cached<>(now, ttl, GENERATION.get(), fresh));
        return fresh;
    }

    private static <T> T cachedVillage(Map<VillageKey, Cached<T>> cache, ServerLevel level, int villageId,
                                       Supplier<T> read) {
        VillageKey key = new VillageKey(ServerEpoch.current(), level.dimension().location().toString(), villageId);
        long now = level.getGameTime();
        int ttl = contextCacheTicks();
        Cached<T> cached = cache.get(key);
        if (cached != null && cached.fresh(now, ttl)) {
            return cached.value();
        }
        T fresh = read.get();
        if (cache.size() >= MAX_CACHED) {
            cache.clear();
        }
        cache.put(key, new Cached<>(now, ttl, GENERATION.get(), fresh));
        return fresh;
    }

    private static TownsteadSnapshot read(Entity villager) {
        TownsteadBridge bridge = bridge();
        Supplier<TownsteadVillagerView> view = () -> bridge.has(TownsteadCapability.READ_VILLAGER)
                ? bridge.villager(villager) : TownsteadVillagerView.EMPTY;
        TownsteadSnapshot[] self = new TownsteadSnapshot[1];
        self[0] = new TownsteadSnapshot(true,
                view,
                () -> calendarAvailable() && villager.getServer() != null
                        ? bridge.calendar(villager.getServer()) : TownsteadCalendarView.EMPTY,
                () -> bridge.has(TownsteadCapability.READ_BUILDING) && villager.level() instanceof ServerLevel level
                        ? bridge.buildingAt(level, villager.blockPosition()) : TownsteadBuildingView.EMPTY,
                () -> {
                    if (!bridge.has(TownsteadCapability.READ_ROOT) || !system(TownsteadSystems.ROOTS)) {
                        return TownsteadRootView.EMPTY;
                    }
                    ResourceLocation id = ResourceLocation.tryParse(self[0].villager().life().rootId());
                    return id == null ? TownsteadRootView.EMPTY : bridge.root(id);
                },
                () -> {
                    if (!(villager.level() instanceof ServerLevel level)) {
                        return TownsteadSpiritView.EMPTY;
                    }
                    OptionalInt village = McaCompat.getHomeVillageId(villager);
                    return village.isPresent() ? spirit(level, village.getAsInt()) : TownsteadSpiritView.EMPTY;
                },
                () -> bridge.has(TownsteadCapability.READ_CONTEXT_TAGS) ? bridge.contextTags(villager) : Set.of(),
                () -> career(villager),
                () -> work(villager),
                () -> hangout(villager),
                () -> village(villager),
                () -> {
                    if (!(villager.level() instanceof ServerLevel level)) {
                        return TownsteadGovernanceView.EMPTY;
                    }
                    OptionalInt village = McaCompat.getHomeVillageId(villager);
                    return village.isPresent() ? governance(level, village.getAsInt()) : TownsteadGovernanceView.EMPTY;
                });
        return self[0];
    }

    private static volatile boolean canTalkResolved;
    private static volatile java.lang.reflect.Method canTalkMethod;
    private static volatile java.lang.reflect.Method entityStatesResolveMethod;
    private static volatile java.lang.reflect.Method stateResolvedActiveMethod;
    private static volatile java.lang.reflect.Method stateResolvedAmountMethod;

    /**
     * False when Townstead reports this entity's current biological/supernatural form cannot talk
     * (e.g. a transformed werewolf in Townstead). Checks both {@code StateForms.canTalk} and
     * {@code EntityStates.resolve(living, townstead_state:beast_form)} so state changes take
     * effect immediately before the next form-cache tick. Defaults {@code true} when absent.
     */
    public static boolean canTalk(Entity entity) {
        if (entity == null) {
            return false;
        }
        if (!isLoaded()) {
            return true;
        }
        if (!canTalkResolved) {
            synchronized (Townstead.class) {
                if (!canTalkResolved) {
                    ClassLoader loader = Townstead.class.getClassLoader();
                    try {
                        Class<?> stateForms = Class.forName(
                                "com.aetherianartificer.townstead.pheno.state.StateForms",
                                false, loader);
                        java.lang.reflect.Method m = stateForms.getDeclaredMethod("canTalk", Entity.class);
                        m.setAccessible(true);
                        canTalkMethod = m;
                    } catch (Throwable ignored) {
                        canTalkMethod = null;
                    }
                    try {
                        Class<?> entityStates = Class.forName(
                                "com.aetherianartificer.townstead.pheno.state.EntityStates",
                                false, loader);
                        Class<?> resolvedClass = Class.forName(
                                "com.aetherianartificer.townstead.pheno.state.EntityStates$Resolved",
                                false, loader);
                        entityStatesResolveMethod = entityStates.getMethod(
                                "resolve", LivingEntity.class, ResourceLocation.class);
                        stateResolvedActiveMethod = resolvedClass.getMethod("active");
                        stateResolvedAmountMethod = resolvedClass.getMethod("amount");
                    } catch (Throwable ignored) {
                        entityStatesResolveMethod = null;
                        stateResolvedActiveMethod = null;
                        stateResolvedAmountMethod = null;
                    }
                    canTalkResolved = true;
                }
            }
        }
        java.lang.reflect.Method m = canTalkMethod;
        if (m != null) {
            try {
                Object res = m.invoke(null, entity);
                if (Boolean.FALSE.equals(res)) {
                    return false;
                }
            } catch (Throwable ignored) {
            }
        }
        if (entity instanceof LivingEntity living
                && entityStatesResolveMethod != null
                && stateResolvedActiveMethod != null
                && stateResolvedAmountMethod != null) {
            try {
                ResourceLocation beastFormId = ResourceLocation.tryBuild("townstead_state", "beast_form");
                if (beastFormId != null) {
                    Object resolved = entityStatesResolveMethod.invoke(null, living, beastFormId);
                    if (resolved != null
                            && Boolean.TRUE.equals(stateResolvedActiveMethod.invoke(resolved))
                            && ((Number) stateResolvedAmountMethod.invoke(resolved)).doubleValue() >= 1.0D) {
                        return false;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return true;
    }

    private static boolean bool(Supplier<Boolean> read, boolean fallback) {
        try {
            Boolean value = read.get();
            return value == null ? fallback : value;
        } catch (Throwable t) {
            return fallback;
        }
    }

    private static int integer(Supplier<Integer> read, int fallback) {
        try {
            Integer value = read.get();
            return value == null ? fallback : value;
        } catch (Throwable t) {
            return fallback;
        }
    }
}
