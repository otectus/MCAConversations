package dev.otectus.mcaconversations.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * The seam to the optional Townstead integration (Townstead spec 5.1), built to the discipline
 * {@link ReputationBridge} and {@link QuestsBridge} already use in this mod.
 *
 * <p><b>Only {@code java.*} and {@code net.minecraft.*} types, plus Conversations' own
 * {@code Townstead*View} records, may appear in this interface.</b> The real implementation lives
 * under {@code compat.townstead} and is reached by name from {@link TownsteadCompat} only after
 * {@code ModList} confirms Townstead is present. Nothing here, nor anything reachable from here
 * without that check, may name a {@code com.aetherianartificer.townstead} type;
 * {@code NoTownsteadStaticLinkTest} enforces it.
 *
 * <p><b>Every method is total.</b> Reads return an empty view and writes return {@code false} rather
 * than throwing, because these are called from dialogue condition scoring, per-tick chat scans and
 * the heart-application path, where an exception would take a conversation, or a tick, with it. A
 * capability that fails to bind disables its own features and nothing else.
 *
 * <p>There is one deliberate difference from the sibling mods' bridges: the fallback is a real
 * {@link NoopTownsteadBridge} rather than a {@code null} facade, so query code never has to branch
 * around a missing root object (spec 5.2).
 */
public interface TownsteadBridge {

    /** How much of Townstead bound. {@link TownsteadStatus#ABSENT} when the mod is not installed. */
    TownsteadStatus status();

    /** The capabilities that bound. Empty when Townstead is absent. */
    Set<TownsteadCapability> capabilities();

    /** Townstead's declared mod version, or an empty string when it is not installed. */
    String detectedVersion();

    /**
     * Which MCA package root the installed Townstead was compiled against, when that could be
     * determined. Reported for diagnostics only; no code path ever branches on it.
     */
    Optional<String> variant();

    /**
     * Members that were expected but did not bind, named for a bug report, each with the reason it
     * failed. Empty when everything bound and when Townstead is absent: an absent mod is not a
     * partial binding.
     */
    default List<String> unresolvedMembers() {
        return List.of();
    }

    /**
     * Which adapter generation this bridge is: {@code none} when Townstead is absent, {@code legacy}
     * for the 0.7.x facade adapter, {@code api-v1} for Townstead's public versioned API. One adapter
     * is selected per runtime by detected contract, never both.
     */
    default String adapter() {
        return "none";
    }

    /** Townstead's API generation as it reported itself, or 0 for the legacy facade. */
    default int apiVersion() {
        return 0;
    }

    /** Townstead's additive API revision as it reported itself, or 0 for the legacy facade. */
    default int apiRevision() {
        return 0;
    }

    /**
     * Every capability this adapter declares, so status is measured against what this generation can
     * bind rather than against every constant: the legacy adapter declares the fourteen original ones.
     */
    default Set<TownsteadCapability> declaredCapabilities() {
        return TownsteadCapability.legacy();
    }

    /**
     * Why this bridge is degraded when it is: an unsupported API generation, a failed entry point.
     * Empty when it bound as intended. Diagnostics only.
     */
    default Optional<String> degradedReason() {
        return Optional.empty();
    }

    // ---------------------------------------------------------------------------------- reads

    /** Everything Townstead knows about this villager, or {@link TownsteadVillagerView#EMPTY}. */
    TownsteadVillagerView villager(Entity entity);

    /**
     * Just this villager's needs, cheaper than {@link #villager} where the adapter can read them alone
     * (API v1 {@code VillagersApi.needs}); attention and gift checks use this.
     */
    default TownsteadNeedsView needs(Entity villager) {
        return villager(villager).needs();
    }

    /** The server's Townstead calendar, or {@link TownsteadCalendarView#EMPTY}. */
    TownsteadCalendarView calendar(MinecraftServer server);

    /** The registered building at a position, or {@link TownsteadBuildingView#EMPTY}. */
    TownsteadBuildingView buildingAt(ServerLevel level, BlockPos pos);

    /** A root definition by id, or {@link TownsteadRootView#EMPTY}. */
    TownsteadRootView root(ResourceLocation id);

    /**
     * A personality definition by its Townstead id, resolving the custom display name and the MCA
     * base voice behind it. {@link TownsteadPersonalityView#EMPTY} for an unknown id.
     */
    TownsteadPersonalityView personality(String personalityId);

    /**
     * Spirit for one MCA village. Keyed by village id rather than by a resident entity because the
     * gossip sweep needs the spirit of a village whose residents may all be unloaded, and because
     * {@code McaCompat} already resolves villages by id.
     */
    TownsteadSpiritView spiritForVillage(ServerLevel level, int villageId);

    /**
     * Townstead's full resolved context-tag set for this villager (spec 8.3). Reused rather than
     * reimplemented: a partial duplicate would drift from the vocabulary packs are written against.
     *
     * <p>Note these tags are <b>not player-scoped</b>. Townstead derives the player-relationship and
     * held-item tags from its own scan, so two players talking to one villager see the same set.
     */
    Set<String> contextTags(Entity villager);

    /**
     * The same tags with the player-relationship and held-item tags computed for {@code viewer} alone
     * (API v1 {@code SocialApi.contextTags(level, villager, viewer)}), so two players beside one
     * villager each see their own. Bound only with {@link TownsteadCapability#VIEWER_CONTEXT_TAGS}.
     */
    default Set<String> contextTags(Entity villager, ServerPlayer viewer) {
        return Set.of();
    }

    // --- API v1 reads. Each answers its view's not-known value unless its capability bound. --------

    /** The world's effective Switchboard. {@link TownsteadSettingsView#NONE} without a settings API. */
    default TownsteadSettingsView settings(MinecraftServer server) {
        return TownsteadSettingsView.NONE;
    }

    /** Profession, real tier limits and career history ({@link TownsteadCapability#READ_CAREER}). */
    default TownsteadCareerView career(Entity villager) {
        return TownsteadCareerView.EMPTY;
    }

    /** The worksite this villager drives and its orders ({@link TownsteadCapability#READ_WORK}). */
    default TownsteadWorkView work(Entity villager) {
        return TownsteadWorkView.EMPTY;
    }

    /** The villager's current hangout visit ({@link TownsteadCapability#READ_HANGOUTS}). */
    default TownsteadHangoutView hangout(Entity villager) {
        return TownsteadHangoutView.EMPTY;
    }

    /**
     * The villager's own home village by dimension and id, with its culture
     * ({@link TownsteadCapability#READ_VILLAGE}). Townstead's {@code homeOf} falls back to the nearest
     * village; that fallback is reported with {@code resident == false} rather than as belonging.
     */
    default TownsteadVillageView village(Entity villager) {
        return TownsteadVillageView.EMPTY;
    }

    /** Who governs one settlement ({@link TownsteadCapability#READ_POLITICS}). */
    default TownsteadGovernanceView governance(ServerLevel level, int villageId) {
        return TownsteadGovernanceView.EMPTY;
    }

    /** Culture ids Townstead's registry knows, for validating a village's culture. */
    default Set<String> cultureIds() {
        return Set.of();
    }

    /** True when Townstead has an animation backend, so a reaction can actually play. */
    default boolean reactionsPlayable() {
        return reactionBackendCount() > 0;
    }

    // --- Chronicles (API v1). Truth may drive mechanics; belief only ever drives narrative. --------

    /** True when the Chronicles archive can be read at all. */
    default boolean archiveAvailable() {
        return false;
    }

    /**
     * Stories {@code knower} has heard, newest first, one page from {@code cursor} ({@code null} for the
     * first page, then a page's {@code next} unchanged). Completes on a Townstead reader thread;
     * the caller must hop back to the server thread before touching game state. Completes
     * exceptionally when the archive cannot be read, which is not the same as an empty page.
     */
    default CompletableFuture<TownsteadPage<TownsteadStoryView>> knownStories(UUID knower, Object cursor, int limit) {
        return CompletableFuture.failedFuture(new IllegalStateException("Chronicles are not bound"));
    }

    /**
     * Records a committed Conversations milestone as a Chronicle moment under {@code triggerKey}
     * (which must be in the {@code mcaconversations:} namespace). Townstead 0.8.0 increments the
     * named counter before it tries to produce a story, so an empty result is <em>not</em> proof that
     * nothing was recorded and must never be retried. At-most-once per call.
     */
    default OptionalLong emitChronicle(ServerLevel level, Entity actor, Entity other, String triggerKey,
                                       float magnitude, Map<String, String> params) {
        return OptionalLong.empty();
    }

    // --- Events (API v1) -------------------------------------------------------------------------

    /**
     * Subscribes {@code sink} to Townstead's event feed, each event already copied into a
     * {@link TownsteadSignal}. Listeners run synchronously on the server thread right after the change
     * commits, so the sink must only record and invalidate. Closing the result releases every
     * subscription; it is idempotent. A no-op handle when events are not bound.
     */
    default AutoCloseable subscribeEvents(Consumer<TownsteadSignal> sink) {
        return () -> {
        };
    }

    // --- Persona, story and costume ownership (exact-signature fallbacks; see TownsteadCapability) ---

    /** Whether this villager is an authored Persona. {@link TownsteadPersonaView#UNKNOWN} when unbound. */
    default TownsteadPersonaView persona(Entity villager) {
        return TownsteadPersonaView.UNKNOWN;
    }

    /**
     * Rewrites a told-only Persona's full name to their given name wherever {@code viewer} has not
     * been told the family name.
     *
     * <p>Identity for an adapter with no Personas to mask (the legacy facade, an absent mod).
     * {@code null} when this adapter has Personas but cannot mask them, and the returned operator
     * itself returns {@code null} for a text it failed to mask: a caller must then withhold the text,
     * never fall back to the raw string.
     */
    default UnaryOperator<String> nameMask(ServerPlayer viewer) {
        return UnaryOperator.identity();
    }

    /** As {@link #nameMask}, for text that can reach anyone: every told-only family name is hidden. */
    default UnaryOperator<String> publicNameMask(MinecraftServer server) {
        return UnaryOperator.identity();
    }

    /**
     * Whether Townstead offers {@code viewer} a story through this villager, or runs one with them.
     * Presence only. {@link TownsteadProbe#UNKNOWN} when unbound or unanswerable.
     */
    default TownsteadProbe storyOwns(ServerPlayer viewer, Entity villager) {
        return TownsteadProbe.UNKNOWN;
    }

    /** Whether this villager is in a running story scene, whoever it is with. */
    default TownsteadProbe inScene(Entity villager) {
        return TownsteadProbe.UNKNOWN;
    }

    /** Whether this ordinary villager is an on-duty Scribe whose Career Tree the player may open. */
    default TownsteadProbe careerTreeLink(Entity villager) {
        return TownsteadProbe.UNKNOWN;
    }

    /** Whether this entity is a costume host Townstead presents as a person. */
    default TownsteadProbe costumeHost(Entity entity) {
        return TownsteadProbe.UNKNOWN;
    }

    /**
     * Whether the villager with this UUID, loaded or not, is registered as one of Townstead's Personas.
     * Global membership only. Server thread only; {@link TownsteadProbe#UNKNOWN} when unbound, off the
     * server thread, or the read failed. {@code NO} means "not registered now": it says nothing about
     * stories, costumes or names.
     */
    default TownsteadProbe personaById(MinecraftServer server, UUID villager) {
        return TownsteadProbe.UNKNOWN;
    }

    /**
     * The villagers {@code player} currently has a non-complete story quest or contract with, as
     * Townstead's {@code StoryService.activeGivers} reports them. Empty {@code Optional} when the read is
     * unbound or failed; a present empty set is an established "none" (which includes the {@code stories}
     * system being switched off). Absence from the set is not proof of no story offer. Per player, never
     * shared; server thread only.
     */
    default Optional<Set<UUID>> storyGivers(ServerPlayer player) {
        return Optional.empty();
    }

    /** The skills this villager has learned, as namespaced id strings. Never {@code null}. */
    Set<String> learnedSkills(Entity villager);

    boolean hasSkill(Entity villager, String skillId);

    /** True when Townstead recognises this spirit id, so content can be linted against the real mod. */
    boolean isKnownSpirit(String spiritId);

    /**
     * True while Townstead is playing a reaction on this villager. Chat attention must not fight an
     * animation lock, so this is the first thing the attention policy asks.
     */
    boolean isReactionLocked(Entity villager, long gameTime);

    // --------------------------------------------------------------------------------- writes
    //
    // The only three things Conversations ever tells Townstead. None of them mutates needs,
    // schedules, professions, skills, roots, genes, the calendar, buildings or village spirit:
    // Townstead stays authoritative for every one of those (spec 1).

    /**
     * Play an authored, heart-neutral reaction for a conversation outcome. Fired with Townstead's
     * CONTEXT trigger source so its sleep, reaction-lock, cooldown, chance and movement gates all
     * stay active, and with the given tags in the reaction context because Townstead matches a
     * reaction's required_tags against exactly that set.
     *
     * @return true when Townstead actually played something; false when it declined, which is
     *         ordinary and must never disturb the conversation
     */
    boolean fireReaction(ServerLevel level, Entity villager, ServerPlayer player,
                         ResourceLocation reaction, Set<String> tags);

    /**
     * Tell Townstead the <b>measured</b> MCA heart delta after Conversations applied affection, so
     * its heart_increased and heart_decreased context tags are true. Never the authored, scaled or
     * granted figure: MCA doubles a negative for a sensitive villager, so only the measured number is
     * what the player actually received.
     */
    void markHeartChange(Entity villager, int measuredDelta, long gameTime);

    /** Mark a typed-chat conversation open, so Townstead emits its dialogue context tags. */
    void dialogueOpen(Entity villager, ServerPlayer player, long gameTime);

    /** Mark a typed-chat conversation closed. Idempotent; safe to call for an unopened villager. */
    void dialogueClose(Entity villager, ServerPlayer player, long gameTime);

    // --------------------------------------------------------------------------- diagnostics

    /**
     * How many reaction backends Townstead has registered right now. Zero means every reaction is
     * inert whatever else bound, because Townstead ships exactly one backend, for Emotecraft.
     * Diagnostics only: nothing decides behaviour from it, since the dispatcher checks it itself.
     */
    default int reactionBackendCount() {
        return 0;
    }

    /**
     * The reads that have failed this session, one line each ({@code site: exception}), so the
     * status command can name the broken seam without repeating a stack trace. Empty when none has.
     */
    default List<String> failedReads() {
        return List.of();
    }

    // --------------------------------------------------------------------------- convenience

    /** What one event subscription pass actually installed: live listeners and failed kinds. */
    record SubscriptionReport(int live, int failed, List<String> failedKinds) {
        public static final SubscriptionReport NONE = new SubscriptionReport(0, 0, List.of());

        public SubscriptionReport {
            failedKinds = failedKinds == null ? List.of() : List.copyOf(failedKinds);
        }
    }

    /** One failing call site: the sanitized cause class (never a message), how often, and when first. */
    record SiteFailure(String site, String causeClass, int count, long firstTick) {
    }

    /**
     * An immutable snapshot of what this adapter declared, resolved at bind time and can use now, what
     * it withdrew after a failure, its event subscriptions and its failing sites. Safe to print: it
     * names capabilities and exception classes only.
     */
    record BindingHealth(Set<TownsteadCapability> declared, Set<TownsteadCapability> resolved,
                         Set<TownsteadCapability> effective, Set<TownsteadCapability> withdrawn,
                         SubscriptionReport subscription, List<SiteFailure> failures, long generation) {

        public BindingHealth {
            declared = Set.copyOf(declared);
            resolved = Set.copyOf(resolved);
            effective = Set.copyOf(effective);
            withdrawn = Set.copyOf(withdrawn);
            subscription = subscription == null ? SubscriptionReport.NONE : subscription;
            failures = List.copyOf(failures);
        }

        /** Declared capabilities that never resolved against this build. */
        public Set<TownsteadCapability> unresolved() {
            java.util.Set<TownsteadCapability> out = new java.util.LinkedHashSet<>(declared);
            out.removeAll(resolved);
            return java.util.Collections.unmodifiableSet(out);
        }
    }

    /** The current {@link BindingHealth}. Adapters with per-site bookkeeping override this. */
    default BindingHealth bindingHealth(long generation) {
        java.util.Set<TownsteadCapability> resolved = new java.util.LinkedHashSet<>(capabilities());
        resolved.addAll(withdrawnCapabilities());
        return new BindingHealth(declaredCapabilities(), resolved, capabilities(), withdrawnCapabilities(),
                lastSubscription(), List.of(), generation);
    }

    /** The outcome of the most recent {@link #subscribeEvents}. */
    default SubscriptionReport lastSubscription() {
        return SubscriptionReport.NONE;
    }

    /** Capabilities withdrawn at runtime after a call failed in a way that cannot heal. */
    default Set<TownsteadCapability> withdrawnCapabilities() {
        return Set.of();
    }

    /** A world started: forget runtime withdrawals so a corrected install can recover. */
    default void resetRuntimeHealth() {
    }

    default boolean has(TownsteadCapability capability) {
        return capabilities().contains(capability);
    }

    /** True when Townstead is installed and at least its core facade bound. */
    default boolean isAvailable() {
        return status() == TownsteadStatus.FULL || status() == TownsteadStatus.PARTIAL;
    }

    /**
     * The live bridge. Never {@code null}: an absent Townstead is {@link NoopTownsteadBridge}, whose
     * every answer is the neutral one.
     */
    final class Holder {
        private static volatile TownsteadBridge instance = NoopTownsteadBridge.INSTANCE;

        private Holder() {
        }

        public static TownsteadBridge get() {
            return instance;
        }

        /** Set once from {@link TownsteadCompat#init()}; last writer wins. */
        public static void set(TownsteadBridge bridge) {
            instance = bridge == null ? NoopTownsteadBridge.INSTANCE : bridge;
        }
    }
}
