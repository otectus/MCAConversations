package dev.otectus.mcaconversations;

import net.minecraftforge.common.ForgeConfigSpec;
import org.apache.commons.lang3.tuple.Pair;

import dev.otectus.mcaconversations.season.CalendarSource;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Forge common + client configuration. See CONFIG.md for the user-facing documentation. */
public final class McaConversationsConfig {

    /** Client-side motion profile. Kept in the common config holder so config loading is server-safe. */
    public enum MotionMode {
        FULL,
        REDUCED,
        OFF
    }

    /**
     * What an attacked villager is free to do once the discussion has been torn down (spec §11.4).
     *
     * <p>The discussion ends either way; that is not what this chooses. It chooses what happens next:
     * NATIVE_COMBAT leaves MCA's own reaction alone, which is what keeps a guard a guard, and RETREAT
     * asks even a combat profession to break away from the attacker first.
     *
     * <p>Declared with the setting rather than with the behaviour so the key exists in the file from
     * the version that introduces it; the attack interruption that reads it is 1.7.1 slice 5.
     */
    public enum AttackedBehavior {
        /** MCA decides: a guard fights back, a farmer panics. The default. */
        NATIVE_COMBAT,
        /** Break away from the attacker whatever the profession would ordinarily do. */
        RETREAT
    }

    /**
     * Which dialogue menu the player sees. Kept here beside {@link MotionMode} so the enum stays
     * free of client imports: the client package may not be referenced from common code.
     */
    public enum DialogueMenuStyle {
        CINEMATIC,
        RESPONSIVE,
        MINIMAL,
        MCA_ORIGINAL
    }

    /** How the villager's line is revealed. Opt-in: the base experience shows it at once. */
    public enum QuestionReveal { OFF, NORMAL, FAST }

    /** How Conversations coordinates overlapping simulation domains when both Townstead and Heartstead are present. */
    public enum HeartsteadTownsteadPolicy {
        AUTO,
        PREFER_TOWNSTEAD,
        PREFER_HEARTSTEAD,
        SEPARATE
    }

    /** Which mod owns the primary villager interaction interface when Heartstead is installed. */
    public enum HeartsteadInteractionOwnership {
        UNIFIED_CONVERSATIONS,
        HEARTSTEAD_NATIVE,
        SEPARATE_MENUS,
        COMPAT_NO_UI_REPLACEMENT
    }

    /** Which mod renders world-space overhead villager speech bubbles when Heartstead is installed. */
    public enum HeartsteadSpeechBubbleOwner {
        CONVERSATIONS,
        HEARTSTEAD,
        COEXIST_STACKED
    }

    /** Which mod has animation priority when Conversations expressions and Heartstead poses interact. */
    public enum HeartsteadAnimationOwner {
        COORDINATED,
        HEARTSTEAD_PRIORITY,
        CONVERSATIONS_PRIORITY
    }

    public static final DialogueMenuStyle DEFAULT_DIALOGUE_MENU_STYLE = DialogueMenuStyle.CINEMATIC;

    /** The motion profile for an absent {@code motionMode}; see {@link #DEFAULT_DIALOGUE_MENU_STYLE}. */
    public static final MotionMode DEFAULT_MOTION_MODE = MotionMode.REDUCED;

    public static final Common COMMON;
    public static final ForgeConfigSpec COMMON_SPEC;
    public static final Server SERVER;
    public static final ForgeConfigSpec SERVER_SPEC;
    public static final Client CLIENT;
    public static final ForgeConfigSpec CLIENT_SPEC;

    static {
        final Pair<Common, ForgeConfigSpec> common = new ForgeConfigSpec.Builder().configure(Common::new);
        COMMON = common.getLeft();
        COMMON_SPEC = common.getRight();

        final Pair<Server, ForgeConfigSpec> server = new ForgeConfigSpec.Builder().configure(Server::new);
        SERVER = server.getLeft();
        SERVER_SPEC = server.getRight();

        final Pair<Client, ForgeConfigSpec> client = new ForgeConfigSpec.Builder().configure(Client::new);
        CLIENT = client.getLeft();
        CLIENT_SPEC = client.getRight();
    }

    private McaConversationsConfig() {
    }

    /** Raw ids already reported as unknown, bounded so a hostile datapack cannot grow it without end. */
    private static final Set<String> WARNED_UNKNOWN_FEATURES = ConcurrentHashMap.newKeySet();
    private static final int MAX_WARNED_UNKNOWN_FEATURES = 64;

    /** Reads a feature switch. See {@link FeatureId} for what each id decides. */
    public static boolean isFeatureEnabled(FeatureId feature) {
        return feature != null && feature.read();
    }

    /**
     * Resolves a raw feature id used by the {@code conversations_enabled}/{@code conversations_disabled}
     * dialogue conditions and answers its switch.
     *
     * <p>An id {@link FeatureId} does not know is an invalid reference and reads as <b>disabled</b>,
     * reported once per distinct id. It used to count as enabled, which made a typo permanently
     * unswitchable rather than merely wrong.
     */
    public static boolean isFeatureEnabled(String feature) {
        FeatureId resolved = FeatureId.parse(feature).orElse(null);
        if (resolved == null) {
            warnUnknownFeature(feature);
            return false;
        }
        return resolved.read();
    }

    /** Reports an unrecognised feature id once, and only while the bounded set has room. */
    public static void warnUnknownFeature(String feature) {
        String key = feature == null ? "" : feature.trim().toLowerCase(Locale.ROOT);
        if (WARNED_UNKNOWN_FEATURES.size() < MAX_WARNED_UNKNOWN_FEATURES
                && WARNED_UNKNOWN_FEATURES.add(key)) {
            McaConversations.LOGGER.warn(
                    "Unknown feature id '{}' — it names no switch, so it reads as disabled everywhere", feature);
        }
    }

    /**
     * Reads a feature switch without ever throwing.
     *
     * <p>{@link #isFeatureEnabled} is called from dialogue conditions, where a config read happens
     * inside MCA's selection loop and a config that has not loaded yet (a datapack reload during world
     * creation) would otherwise propagate. This wrapper answers {@code fallback} in that window rather
     * than taking the reload with it.
     */
    public static boolean dynamicFeature(FeatureId feature, boolean fallback) {
        try {
            return isFeatureEnabled(feature);
        } catch (Throwable t) {
            return fallback;
        }
    }

    /** The legacy string entry point, with the same never-throw contract. */
    public static boolean dynamicFeature(String feature, boolean fallback) {
        try {
            return isFeatureEnabled(feature);
        } catch (Throwable t) {
            return fallback;
        }
    }

    /** An int from the living-histories sections, with the same never-throw contract. */
    public static int dynamicInt(ForgeConfigSpec.IntValue value, int fallback) {
        try {
            Integer current = value.get();
            return current == null ? fallback : current;
        } catch (Throwable t) {
            return fallback;
        }
    }

    /**
     * How the hub is reached from MCA's interaction screen. Read through this accessor so callers
     * agree across a config reload and a value the spec cannot parse degrades to the default
     * instead of throwing inside a mixin.
     */
    public static HubEntryMode hubEntryMode() {
        try {
            HubEntryMode mode = COMMON.hubEntryMode.get();
            return mode == null ? HubEntryMode.ADDITIVE : mode;
        } catch (Throwable t) {
            return HubEntryMode.ADDITIVE;
        }
    }

    /**
     * Whether native MCA dialogue selections and in-GUI actions keep the Conversations GUI open
     * and route villager replies into its speech bubble rather than closing out to chat.
     */
    public static boolean keepDialogueGuiOpen() {
        return read(COMMON.keepDialogueGuiOpen::get, true);
    }

    // ---------------------------------------------------------------------------------------------
    // Server values
    //
    // Everything the server decides and the client has to agree with lives in SERVER_SPEC: it is
    // stored per world under serverconfig/ and Forge synchronises it to every connected client, so a
    // radius or a budget means the same thing on both sides of a connection. COMMON keeps what is
    // genuinely per-installation (feature switches, debug flags) and CLIENT keeps presentation.
    //
    // Every read goes through an accessor here rather than touching SERVER directly, for the same
    // reason dynamicFeature exists: these are read from dialogue conditions and from entity ticks, and
    // a server spec that has not loaded yet - world creation, a datapack reload before the world is
    // up, or a value the spec cannot parse - throws out of get(). The accessor answers the documented
    // default in that window instead of taking the caller with it.
    // ---------------------------------------------------------------------------------------------

    /** A server int, never throwing: an unloaded or unparsable spec reads as {@code fallback}. */
    private static int serverInt(ForgeConfigSpec.IntValue value, int fallback) {
        try {
            Integer current = value.get();
            return current == null ? fallback : current;
        } catch (Throwable t) {
            return fallback;
        }
    }

    /** A server double, with the same never-throw contract. */
    private static double serverDouble(ForgeConfigSpec.DoubleValue value, double fallback) {
        try {
            Double current = value.get();
            return current == null ? fallback : current;
        } catch (Throwable t) {
            return fallback;
        }
    }

    /** A server boolean, with the same never-throw contract. */
    private static boolean serverBool(ForgeConfigSpec.BooleanValue value, boolean fallback) {
        try {
            Boolean current = value.get();
            return current == null ? fallback : current;
        } catch (Throwable t) {
            return fallback;
        }
    }

    /** A server enum, with the same never-throw contract. */
    private static <T extends Enum<T>> T serverEnum(ForgeConfigSpec.EnumValue<T> value, T fallback) {
        try {
            T current = value.get();
            return current == null ? fallback : current;
        } catch (Throwable t) {
            return fallback;
        }
    }

    /** chatModeRadius, or 12.0 while the server spec is unavailable. */
    public static double chatModeRadius() {
        return serverDouble(SERVER.chatModeRadius, 12.0);
    }

    /** chatModeAddressedRadius, or 24.0 while the server spec is unavailable. */
    public static double chatModeAddressedRadius() {
        return serverDouble(SERVER.chatModeAddressedRadius, 24.0);
    }

    /** chatModeGreetChance, or 0.35 while the server spec is unavailable. */
    public static double chatModeGreetChance() {
        return serverDouble(SERVER.chatModeGreetChance, 0.35);
    }

    /** chatModeAttentionTicks, or 600 while the server spec is unavailable. */
    public static int chatModeAttentionTicks() {
        return serverInt(SERVER.chatModeAttentionTicks, 600);
    }

    /** chatModeStickinessTicks, or 600 while the server spec is unavailable. */
    public static int chatModeStickinessTicks() {
        return serverInt(SERVER.chatModeStickinessTicks, 600);
    }

    /** maxInitiativesPerVillagerPlayerDay, or 1 while the server spec is unavailable. */
    public static int maxInitiativesPerVillagerPlayerDay() {
        return serverInt(SERVER.maxInitiativesPerVillagerPlayerDay, 1);
    }

    /** dynamicTopicSlots, or 3 while the server spec is unavailable. */
    public static int dynamicTopicSlots() {
        return serverInt(SERVER.dynamicTopicSlots, 3);
    }

    /** hideExhaustedTopics, or true while the server spec is unavailable. */
    public static boolean hideExhaustedTopics() {
        return serverBool(SERVER.hideExhaustedTopics, true);
    }

    /** initiativeCooldownTicks, or 300 while the server spec is unavailable. */
    public static int initiativeCooldownTicks() {
        return serverInt(SERVER.initiativeCooldownTicks, 300);
    }

    /** firstLoadGracefulFallback, or true while the common spec is unavailable. */
    public static boolean firstLoadGracefulFallback() {
        return read(COMMON.firstLoadGracefulFallback::get, true);
    }

    /** conversationHeartMultiplier, or 1.0 while the server spec is unavailable. */
    public static double conversationHeartMultiplier() {
        return serverDouble(SERVER.conversationHeartMultiplier, 1.0);
    }

    /** conversationDailyPositiveCap, or 8 while the server spec is unavailable. */
    public static int conversationDailyPositiveCap() {
        return serverInt(SERVER.conversationDailyPositiveCap, 8);
    }

    /** conversationDailyNegativeCap, or 10 while the server spec is unavailable. */
    public static int conversationDailyNegativeCap() {
        return serverInt(SERVER.conversationDailyNegativeCap, 10);
    }

    /** strongerNegativeOutcomes, or false while the server spec is unavailable. */
    public static boolean strongerNegativeOutcomes() {
        return serverBool(SERVER.strongerNegativeOutcomes, false);
    }

    /** conversationSessionTimeoutTicks, or 1200 while the server spec is unavailable. */
    public static int conversationSessionTimeoutTicks() {
        return serverInt(SERVER.conversationSessionTimeoutTicks, 1200);
    }

    /** continueDistance, or 16.0 while the server spec is unavailable. */
    public static double continueDistance() {
        return serverDouble(SERVER.continueDistance, 16.0);
    }

    /** immediateCloseDistance, or 24.0 while the server spec is unavailable. */
    public static double immediateCloseDistance() {
        return serverDouble(SERVER.immediateCloseDistance, 24.0);
    }

    /** distanceGraceTicks, or 20 while the server spec is unavailable. */
    public static int distanceGraceTicks() {
        return serverInt(SERVER.distanceGraceTicks, 20);
    }

    /** guiLeaseTicks, or 100 while the server spec is unavailable. */
    public static int guiLeaseTicks() {
        return serverInt(SERVER.guiLeaseTicks, 100);
    }

    /** relationshipAwareDialogue, or true while the server spec is unavailable. */
    public static boolean relationshipAwareDialogue() {
        return serverBool(SERVER.relationshipAwareDialogue, true);
    }

    /** legacyRelationshipMigration, or true while the server spec is unavailable. */
    public static boolean legacyRelationshipMigration() {
        return serverBool(SERVER.legacyRelationshipMigration, true);
    }

    /** The band thresholds, normalised into a coherent ladder; the defaults while unavailable. */
    public static dev.otectus.mcaconversations.conversation.SocialThresholds socialThresholds() {
        dev.otectus.mcaconversations.conversation.SocialThresholds d =
                dev.otectus.mcaconversations.conversation.SocialThresholds.DEFAULTS;
        return new dev.otectus.mcaconversations.conversation.SocialThresholds(
                serverInt(SERVER.acquaintanceFamiliarity, d.acquaintanceFamiliarity()),
                serverInt(SERVER.acquaintanceDays, d.acquaintanceDays()),
                serverInt(SERVER.friendHearts, d.friendHearts()),
                serverInt(SERVER.friendFamiliarity, d.friendFamiliarity()),
                serverInt(SERVER.friendDays, d.friendDays()),
                serverInt(SERVER.confidantHearts, d.confidantHearts()),
                serverInt(SERVER.confidantFamiliarity, d.confidantFamiliarity()),
                serverInt(SERVER.confidantDays, d.confidantDays()),
                serverInt(SERVER.confidantTrustMargin, d.confidantTrustMargin()));
    }

    /** ambientPlayerCooldownTicks, or 200 while the server spec is unavailable. */
    public static int ambientPlayerCooldownTicks() {
        return serverInt(SERVER.ambientPlayerCooldownTicks, 200);
    }

    /** holdVillagerDuringInteraction, or true while the server spec is unavailable. */
    public static boolean holdVillagerDuringInteraction() {
        return serverBool(SERVER.holdVillagerDuringInteraction, true);
    }

    /** attackReopenDelayTicks, or 100 while the server spec is unavailable. */
    public static int attackReopenDelayTicks() {
        return serverInt(SERVER.attackReopenDelayTicks, 100);
    }

    /** attackedBehavior, or NATIVE_COMBAT while the server spec is unavailable. */
    public static AttackedBehavior attackedBehavior() {
        return serverEnum(SERVER.attackedBehavior, AttackedBehavior.NATIVE_COMBAT);
    }

    /** interruptOnImmediateDanger, or true while the server spec is unavailable. */
    public static boolean interruptOnImmediateDanger() {
        return serverBool(SERVER.interruptOnImmediateDanger, true);
    }

    /** dispositionGainMultiplier, or 1.0 while the server spec is unavailable. */
    public static double dispositionGainMultiplier() {
        return serverDouble(SERVER.dispositionGainMultiplier, 1.0);
    }

    /** dispositionDecayMultiplier, or 1.0 while the server spec is unavailable. */
    public static double dispositionDecayMultiplier() {
        return serverDouble(SERVER.dispositionDecayMultiplier, 1.0);
    }

    /** dispositionDailyAxisCap, or 8 while the server spec is unavailable. */
    public static int dispositionDailyAxisCap() {
        return serverInt(SERVER.dispositionDailyAxisCap, 8);
    }

    /** dispositionStaleDays, or 0 while the server spec is unavailable. */
    public static int dispositionStaleDays() {
        return serverInt(SERVER.dispositionStaleDays, 0);
    }

    /** episodeRetentionDays, or 32 while the server spec is unavailable. */
    public static int episodeRetentionDays() {
        return serverInt(SERVER.episodeRetentionDays, 32);
    }

    /** activeEpisodeCap, or 6 while the server spec is unavailable. */
    public static int activeEpisodeCap() {
        return serverInt(SERVER.activeEpisodeCap, 6);
    }

    /** resolvedEpisodeCap, or 24 while the server spec is unavailable. */
    public static int resolvedEpisodeCap() {
        return serverInt(SERVER.resolvedEpisodeCap, 24);
    }

    /** openThreadCapPerPair, or 8 while the server spec is unavailable. */
    public static int openThreadCapPerPair() {
        return serverInt(SERVER.openThreadCapPerPair, 8);
    }

    /** commitmentCapPerPair, or 8 while the server spec is unavailable. */
    public static int commitmentCapPerPair() {
        return serverInt(SERVER.commitmentCapPerPair, 8);
    }

    /** playerClaimCapPerPair, or 16 while the server spec is unavailable. */
    public static int playerClaimCapPerPair() {
        return serverInt(SERVER.playerClaimCapPerPair, 16);
    }

    /** socialEdgeCapPerVillager, or 16 while the server spec is unavailable. */
    public static int socialEdgeCapPerVillager() {
        return serverInt(SERVER.socialEdgeCapPerVillager, 16);
    }

    /** topicRecencyCapPerPair, or 32 while the server spec is unavailable. */
    public static int topicRecencyCapPerPair() {
        return serverInt(SERVER.topicRecencyCapPerPair, 32);
    }

    public static final class Common {
        public final ForgeConfigSpec.EnumValue<HubEntryMode> hubEntryMode;
        public final ForgeConfigSpec.BooleanValue keepDialogueGuiOpen;
        public final ForgeConfigSpec.BooleanValue enableTopics;
        public final ForgeConfigSpec.BooleanValue enableStates;
        public final ForgeConfigSpec.BooleanValue enableTemplates;
        public final ForgeConfigSpec.BooleanValue enableGossip;
        public final ForgeConfigSpec.BooleanValue enableQuests;
        public final ForgeConfigSpec.BooleanValue enableCrime;
        public final ForgeConfigSpec.BooleanValue enableBranching;

        public final ForgeConfigSpec.BooleanValue debugBranching;

        public final ForgeConfigSpec.IntValue giftMemoryPerPlayerCap;
        public final ForgeConfigSpec.IntValue gratitudeWindowTicks;

        public final ForgeConfigSpec.IntValue stateGriefWindowTicks;
        public final ForgeConfigSpec.IntValue stateElatedWindowTicks;
        public final ForgeConfigSpec.IntValue stateAnnoyedWindowTicks;
        public final ForgeConfigSpec.IntValue stateSmittenWindowTicks;
        public final ForgeConfigSpec.IntValue stateProudWindowTicks;
        public final ForgeConfigSpec.IntValue stateSmittenMinHearts;

        public final ForgeConfigSpec.BooleanValue enableWeatherLines;
        public final ForgeConfigSpec.BooleanValue enableSeasonLines;
        public final ForgeConfigSpec.BooleanValue enableHolidayLines;
        public final ForgeConfigSpec.IntValue seasonYearLengthDays;

        public final ForgeConfigSpec.IntValue gossipScanIntervalTicks;
        public final ForgeConfigSpec.IntValue gossipRetentionDays;
        public final ForgeConfigSpec.IntValue maxEventsPerVillage;
        public final ForgeConfigSpec.BooleanValue detectMarriage;
        public final ForgeConfigSpec.BooleanValue detectDivorce;
        public final ForgeConfigSpec.BooleanValue detectDeath;
        public final ForgeConfigSpec.BooleanValue detectBirth;
        public final ForgeConfigSpec.BooleanValue detectArrival;
        public final ForgeConfigSpec.BooleanValue detectDeparture;

        public final ForgeConfigSpec.BooleanValue enableDispositions;
        public final ForgeConfigSpec.BooleanValue enableChecks;
        public final ForgeConfigSpec.BooleanValue enableCheckTiers;
        public final ForgeConfigSpec.BooleanValue debugRpg;

        public final ForgeConfigSpec.BooleanValue enableChatMode;
        public final ForgeConfigSpec.BooleanValue chatModeDefaultOn;
        public final ForgeConfigSpec.DoubleValue chatModeLookConeDegrees;
        public final ForgeConfigSpec.IntValue chatModeMaxResponders;
        public final ForgeConfigSpec.DoubleValue chatModeMinScore;
        public final ForgeConfigSpec.DoubleValue chatModeAmbientMinScore;
        public final ForgeConfigSpec.IntValue chatModeReplyDelayTicks;
        public final ForgeConfigSpec.IntValue chatModeCooldownTicks;
        public final ForgeConfigSpec.BooleanValue chatModePublicReplies;
        public final ForgeConfigSpec.BooleanValue chatModeShowHeartChanges;
        public final ForgeConfigSpec.ConfigValue<String> chatModeMessageFormat;
        public final ForgeConfigSpec.IntValue chatModeMuteTicks;
        public final ForgeConfigSpec.BooleanValue chatModeInsultDetection;
        public final ForgeConfigSpec.BooleanValue chatModeLocalChat;
        public final ForgeConfigSpec.BooleanValue chatModeGreetOnApproach;
        public final ForgeConfigSpec.BooleanValue chatModeTypingAttention;

        public final ForgeConfigSpec.BooleanValue townsteadEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadContentEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadContextConditionsEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadContextCheckFitEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadReactionsEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadEmotionEffectsEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadScheduleRespectEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadTypedChatDialogueTrackingEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadGiftNeedObservationEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadGossipEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadCustomPersonalityProfilesEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadWorkTopicsEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadHangoutContextEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadCultureTopicsEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadThermalDialogueEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadChronicleImportsEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadChroniclePublicationsEnabled;
        public final ForgeConfigSpec.EnumValue<CalendarSource> calendarSource;
        public final ForgeConfigSpec.BooleanValue useLegacyHolidayFallbackWithTownstead;
        public final ForgeConfigSpec.IntValue townsteadMaxCheckFit;
        public final ForgeConfigSpec.IntValue townsteadContextCacheTicks;
        public final ForgeConfigSpec.IntValue townsteadNeedCrisisCooldownDays;
        public final ForgeConfigSpec.IntValue townsteadBuildingRemovalConfirmScans;
        public final ForgeConfigSpec.BooleanValue townsteadDebug;

        public final ForgeConfigSpec.BooleanValue capitalsEnabled;
        public final ForgeConfigSpec.BooleanValue capitalTopicsEnabled;
        public final ForgeConfigSpec.BooleanValue capitalNewsEnabled;
        public final ForgeConfigSpec.IntValue capitalNewsPollSeconds;
        public final ForgeConfigSpec.IntValue capitalNewsMaxPerPoll;
        public final ForgeConfigSpec.BooleanValue capitalDiplomacyTalkEnabled;
        public final ForgeConfigSpec.BooleanValue capitalRoleRemarkEnabled;
        public final ForgeConfigSpec.IntValue capitalRoleRemarkDays;
        public final ForgeConfigSpec.IntValue capitalsContextCacheTicks;
        public final ForgeConfigSpec.BooleanValue capitalsDebug;

        // --- MCA: Mob Compatibility (species & role personality) -----------------------------
        public final ForgeConfigSpec.BooleanValue mobCompatEnabled;
        public final ForgeConfigSpec.BooleanValue mobCompatSpeciesVoices;
        public final ForgeConfigSpec.BooleanValue mobCompatSpeciesMannerisms;
        public final ForgeConfigSpec.BooleanValue mobCompatSpeciesTopics;
        public final ForgeConfigSpec.BooleanValue mobCompatSpeciesBehavior;
        public final ForgeConfigSpec.BooleanValue mobCompatRootGreetings;
        public final ForgeConfigSpec.BooleanValue mobCompatSurrenderDialogue;
        public final ForgeConfigSpec.BooleanValue mobCompatSurrenderGossip;
        public final ForgeConfigSpec.BooleanValue mobCompatSurrenderMemories;
        public final ForgeConfigSpec.BooleanValue mobCompatFantasyFactionsTopics;
        public final ForgeConfigSpec.BooleanValue mobCompatMillagerTopics;
        public final ForgeConfigSpec.BooleanValue mobCompatFantasyFactionsVoices;
        public final ForgeConfigSpec.BooleanValue mobCompatMillagerVoices;
        public final ForgeConfigSpec.ConfigValue<java.util.List<? extends String>> mobCompatExcludedActorTypes;

        // --- Heartstead (pueblovivo) ---------------------------------------------------------------
        public final ForgeConfigSpec.BooleanValue heartsteadEnabled;
        public final ForgeConfigSpec.BooleanValue heartsteadNeedsSync;
        public final ForgeConfigSpec.BooleanValue heartsteadMoodWriteback;
        public final ForgeConfigSpec.BooleanValue heartsteadPersonalityFacets;
        public final ForgeConfigSpec.BooleanValue heartsteadRelationshipSync;
        public final ForgeConfigSpec.BooleanValue heartsteadMemoryIngest;
        public final ForgeConfigSpec.BooleanValue heartsteadScheduleAwareness;
        public final ForgeConfigSpec.BooleanValue heartsteadActivitiesAndInvitations;
        public final ForgeConfigSpec.BooleanValue heartsteadNpcGroupCoordination;
        public final ForgeConfigSpec.BooleanValue heartsteadBusinessesEnabled;
        public final ForgeConfigSpec.BooleanValue heartsteadPetsZooEnabled;
        public final ForgeConfigSpec.BooleanValue heartsteadSettlementsEnabled;
        public final ForgeConfigSpec.BooleanValue heartsteadQuestsEnabled;
        public final ForgeConfigSpec.BooleanValue heartsteadRpgEnabled;
        public final ForgeConfigSpec.BooleanValue heartsteadChatDeduplication;
        public final ForgeConfigSpec.BooleanValue heartsteadGiftDeduplication;
        public final ForgeConfigSpec.EnumValue<HeartsteadTownsteadPolicy> heartsteadTownsteadPolicy;
        public final ForgeConfigSpec.IntValue heartsteadSweepBatchSize;
        public final ForgeConfigSpec.IntValue heartsteadActionCooldownTicks;
        public final ForgeConfigSpec.IntValue heartsteadMoodletCooldownTicks;
        public final ForgeConfigSpec.DoubleValue heartsteadAutonomousFrequencyScale;
        public final ForgeConfigSpec.BooleanValue heartsteadDebugLogging;

        // --- MCA: Romantic Expansion ---------------------------------------------------------------
        public final ForgeConfigSpec.BooleanValue romanticExpansionEnabled;
        public final ForgeConfigSpec.BooleanValue romanticExpansionDialogueTopics;
        public final ForgeConfigSpec.BooleanValue romanticExpansionConfidantMemory;
        public final ForgeConfigSpec.BooleanValue romanticExpansionQuietDuringPairedActivity;
        public final ForgeConfigSpec.BooleanValue romanticExpansionDebugLogging;

        // --- MCA Social Expansion ------------------------------------------------------------------
        public final ForgeConfigSpec.BooleanValue socialExpansionEnabled;
        public final ForgeConfigSpec.BooleanValue socialExpansionDialogueContinuity;
        public final ForgeConfigSpec.BooleanValue socialExpansionConflictIntegration;
        public final ForgeConfigSpec.BooleanValue socialExpansionContextualContactRoute;
        public final ForgeConfigSpec.IntValue socialExpansionSyncIntervalTicks;
        public final ForgeConfigSpec.BooleanValue socialExpansionDebugLogging;

        // --- Vampirism & Werewolves ----------------------------------------------------------------
        public final ForgeConfigSpec.BooleanValue vampirismEnabled;
        public final ForgeConfigSpec.BooleanValue vampirismTopicsEnabled;
        public final ForgeConfigSpec.BooleanValue vampirismNativeNpcDialogueEnabled;
        public final ForgeConfigSpec.BooleanValue vampirismDebugLogging;

        public final ForgeConfigSpec.BooleanValue werewolvesEnabled;
        public final ForgeConfigSpec.BooleanValue werewolvesTopicsEnabled;
        public final ForgeConfigSpec.BooleanValue werewolvesNativeNpcDialogueEnabled;
        public final ForgeConfigSpec.BooleanValue werewolvesDebugLogging;

        // --- Living histories (spec §22.5) ---------------------------------------------------------
        public final ForgeConfigSpec.BooleanValue dynamicEnabled;
        public final ForgeConfigSpec.BooleanValue identityEnabled;
        public final ForgeConfigSpec.BooleanValue episodesEnabled;
        public final ForgeConfigSpec.BooleanValue socialOpinionsEnabled;
        public final ForgeConfigSpec.BooleanValue villageCultureEnabled;
        public final ForgeConfigSpec.BooleanValue firstLoadGracefulFallback;
        public final ForgeConfigSpec.BooleanValue debugDirector;

        public final ForgeConfigSpec.BooleanValue historyEnabled;

        public final ForgeConfigSpec.BooleanValue groupEnabled;
        public final ForgeConfigSpec.IntValue groupMaxSpeakers;

        public final ForgeConfigSpec.BooleanValue debugLogging;
        // [expressions] (1.8.3)
        public final ForgeConfigSpec.BooleanValue expressionsEnabled;
        public final ForgeConfigSpec.EnumValue<dev.otectus.mcaconversations.expression.ExpressionPolicy.Backend> expressionBackend;
        public final ForgeConfigSpec.EnumValue<dev.otectus.mcaconversations.expression.ExpressionPolicy.OutcomeExpressions> outcomeExpressions;
        public final ForgeConfigSpec.EnumValue<dev.otectus.mcaconversations.expression.ExpressionPolicy.Intensity> expressionIntensity;
        public final ForgeConfigSpec.BooleanValue ambientExpressions;
        public final ForgeConfigSpec.IntValue directedExpressionCooldownTicks;
        public final ForgeConfigSpec.IntValue ambientExpressionCooldownTicks;
        public final ForgeConfigSpec.IntValue invitationCooldownTicks;
        public final ForgeConfigSpec.IntValue ambientExpressionBudget;
        public final ForgeConfigSpec.BooleanValue playerEmoteResponses;
        public final ForgeConfigSpec.IntValue playerEmoteRadius;
        public final ForgeConfigSpec.IntValue playerEmoteCooldownTicks;
        public final ForgeConfigSpec.BooleanValue expressionDebug;
        // [attention] (1.8.3)
        public final ForgeConfigSpec.BooleanValue attentionEnabled;
        public final ForgeConfigSpec.IntValue attentionInterestDistance;
        public final ForgeConfigSpec.IntValue attentionSnoozeTicks;
        public final ForgeConfigSpec.BooleanValue attentionReminders;
        public final ForgeConfigSpec.BooleanValue attentionInvitations;
        public final ForgeConfigSpec.BooleanValue attentionDebug;

        Common(ForgeConfigSpec.Builder b) {
            b.push("features");
            hubEntryMode = b.comment(
                    "How the Conversations hub is reached from MCA's villager interaction screen.",
                    "  ADDITIVE (default) - MCA's 'Chat' button keeps its own behaviour and Conversations",
                    "                       appears as a SEPARATE button. Both are available.",
                    "  REPLACE            - MCA's 'Chat' button opens the Conversations hub instead, and the",
                    "                       separate button is hidden (this was the 0.2.0-0.9.x behaviour).",
                    "  HIDDEN             - No Conversations button; MCA's Chat is untouched. Gossip, memory,",
                    "                       chat mode and every other feature still run.",
                    "Replaces the old boolean 'replaceChatWithConversations'. This is about the interaction",
                    "SCREEN only - it is unrelated to enableChatMode (talking to villagers in normal chat),",
                    "and no mode affects MCA's own AI chat, which never routes through the dialogue system.")
                    .defineEnum("hubEntryMode", HubEntryMode.ADDITIVE);
            keepDialogueGuiOpen = b.comment(
                    "Keep the Conversations GUI open after clicking native MCA dialogue buttons",
                    "(Chat, Rumors, Tell joke, Tell story, Hug, Flirt, Kiss, Apologize, Rock Paper Scissors, etc.)",
                    "and non-screen-switching actions/work buttons, displaying the villager's response inside",
                    "the Conversations GUI instead of closing out to chat. Trade, Inventory, and deliberate",
                    "exits (Esc/Close) still close or switch screens as expected.")
                    .define("keepDialogueGuiOpen", true);
            enableTopics = b.comment("Enable the Conversations conversation topics (heart-gated personal questions).")
                    .define("enableTopics", true);
            enableStates = b.comment("Enable conversation states (e.g. gratitude after a gift influences dialogue).")
                    .define("enableStates", true);
            enableTemplates = b.comment("Enable personalized (templated) lines, e.g. referencing the last gift by name.")
                    .define("enableTemplates", true);
            enableGossip = b.comment("Enable village gossip (villagers mention marriages, births, deaths of others).")
                    .define("enableGossip", true);
            enableQuests = b.comment(
                    "Enable MCA: Quests integration (only active when the 'mcaquests' mod is installed):",
                    "villagers acknowledge available/active/completed quests in conversation, finished quests",
                    "seed gossip + memory, and quest lines can speak in the villager's personality.")
                    .define("enableQuests", true);
            enableCrime = b.comment(
                    "Enable MCA: Crime integration (only active when the 'mcacrime' mod is installed):",
                    "villagers can gate lines on whether you are wanted, your band or custody",
                    "(conversations_crime_* conditions, crime.* context fields), witnesses remember what",
                    "they saw you do, and a guard's challenge speaks in the guard's own personality.")
                    .define("enableCrime", true);
            enableBranching = b.comment(
                    "Enable branching conversations (1.1.0): a topic opens a short authored exchange in which",
                    "the villager answers and YOU choose what to say back, and your reply — not the act of",
                    "asking — is what moves hearts. When false, every converted topic falls back to its",
                    "legacy one-line result and returns to its category, exactly as in 1.0.0. Turning this",
                    "off never leaves an empty page: each starter carries an explicit legacy fallback result.")
                    .define("enableBranching", true);
            b.pop();

            b.push("gift");
            giftMemoryPerPlayerCap = b.comment("Most recent gifts remembered per player (oldest dropped first).")
                    .defineInRange("giftMemoryPerPlayerCap", 16, 1, 256);
            gratitudeWindowTicks = b.comment("How long (game ticks) a villager stays 'grateful' after an accepted gift (24000 = 1 MC day).")
                    .defineInRange("gratitudeWindowTicks", 24000, 1200, 168000);
            b.pop();

            b.push("states");
            b.comment("Conversation states (moods) are short-lived flags an event leaves on a villager that colour",
                    "its dialogue for a while. All require enableStates; each value is a duration in game ticks",
                    "(24000 = 1 MC day). Set a window to its minimum to make a state effectively momentary.");
            stateGriefWindowTicks = b.comment("How long residents stay 'grieving' after a death in their village.")
                    .defineInRange("stateGriefWindowTicks", 48000, 1200, 168000);
            stateElatedWindowTicks = b.comment("How long residents stay 'elated' after a birth or marriage in their village.")
                    .defineInRange("stateElatedWindowTicks", 24000, 1200, 168000);
            stateAnnoyedWindowTicks = b.comment("How long a villager stays 'annoyed' at a player who struck it.")
                    .defineInRange("stateAnnoyedWindowTicks", 12000, 1200, 168000);
            stateSmittenWindowTicks = b.comment("How long a villager stays 'smitten' with a player after a gift given while very fond.")
                    .defineInRange("stateSmittenWindowTicks", 24000, 1200, 168000);
            stateProudWindowTicks = b.comment("How long a villager stays 'proud' of a player after they complete a quest for it (needs MCA: Quests).")
                    .defineInRange("stateProudWindowTicks", 24000, 1200, 168000);
            stateSmittenMinHearts = b.comment("Minimum hearts at gift time for the gift to also make the villager 'smitten' (as well as grateful).")
                    .defineInRange("stateSmittenMinHearts", 100, 1, 1000);
            b.pop();

            b.push("world");
            enableWeatherLines = b.comment(
                    "Enable weather-aware conversation lines — villagers can remark on rain and storms,",
                    "and the 'weather' template variable resolves to the current sky. Gates the",
                    "conversations_weather dialogue condition and the 'world' feature flag.")
                    .define("enableWeatherLines", true);
            enableSeasonLines = b.comment(
                    "Enable season-aware conversation lines — villagers can remark on the time of year, and",
                    "the 'season' template variable resolves to spring/summer/autumn/winter. When Serene",
                    "Seasons is installed the season is read from it; otherwise it is derived from the world",
                    "day via seasonYearLengthDays. Gates the conversations_season dialogue condition.")
                    .define("enableSeasonLines", true);
            enableHolidayLines = b.comment(
                    "Enable festival-day conversation lines — villagers can remark on calendar holidays",
                    "(spring bloom, midsummer, harvest festival, midwinter), and the 'holiday' template",
                    "variable resolves to the current festival (or 'none'). Holidays are always calendar-based",
                    "(seasonYearLengthDays), independent of Serene Seasons. Gates the conversations_holiday condition.")
                    .define("enableHolidayLines", true);
            seasonYearLengthDays = b.comment(
                    "Length of a full year in MC days, used to derive the calendar season (without Serene",
                    "Seasons) and all holiday dates. Split into four equal quarters starting at spring on day 0.",
                    "The default 96 matches Serene Seasons' default 24-day seasons.")
                    .defineInRange("seasonYearLengthDays", 96, 4, 4096);
            b.pop();

            b.push("gossip");
            gossipScanIntervalTicks = b.comment("Ticks between village relationship scans for gossip events (600 = 30s).")
                    .defineInRange("gossipScanIntervalTicks", 600, 100, 24000);
            gossipRetentionDays = b.comment("How many MC days a gossip event stays tellable before it expires.")
                    .defineInRange("gossipRetentionDays", 7, 1, 64);
            maxEventsPerVillage = b.comment("Maximum retained gossip events per village (oldest dropped first).")
                    .defineInRange("maxEventsPerVillage", 32, 4, 256);
            detectMarriage = b.define("detectMarriage", true);
            detectDivorce = b.define("detectDivorce", true);
            detectDeath = b.define("detectDeath", true);
            detectBirth = b.define("detectBirth", true);
            detectArrival = b.comment("Notice villagers moving INTO a village (residency-set diffing).")
                    .define("detectArrival", true);
            detectDeparture = b.comment("Notice villagers moving AWAY from a village for good (not deaths).")
                    .define("detectDeparture", true);
            b.pop();

            b.push("rpg");
            b.comment("The 1.0.0 RPG layer: an internal per-(villager, player) disposition vector (Trust, Respect,",
                    "Warmth, Attraction, Tension, Familiarity) that gates and voices dialogue, plus dialogue checks",
                    "with success tiers. Hearts remain MCA's sole visible relationship economy — the vector never",
                    "shows as a number and never grants hearts. Each toggle degrades to a documented simpler",
                    "behavior; everything off is exactly the 0.6.0 experience.");
            enableDispositions = b.comment(
                    "Master toggle for the disposition vector. When false, no vector state is read or written:",
                    "disposition-gated results never match (their authored fallbacks fire) and checks run on a",
                    "hearts-only formula.")
                    .define("enableDispositions", true);
            enableChecks = b.comment(
                    "Master toggle for dialogue checks. When false, checked stances resolve through their",
                    "authored plain fallback result (the 0.6.0-style single outcome).")
                    .define("enableChecks", true);
            enableCheckTiers = b.comment(
                    "Four-tier check outcomes (crit/success/partial/rebuff). When false, checks collapse to",
                    "binary success/rebuff at the same difficulty.")
                    .define("enableCheckTiers", true);
            debugRpg = b.comment(
                    "Verbose logging for disposition reads/writes, check inputs, tier selection, seed derivation.")
                    .define("debugRpg", false);
            b.pop();

            b.push("conversation");
            b.comment("The branching-conversation economy (1.1.0). Hearts move on what you SAY BACK, never on",
                    "asking a question, navigating, or leaving. Every heart change from a conversation passes",
                    "through a guarded ledger: an authored delta is scaled by the multiplier, clamped by the",
                    "depth class's per-conversation budget, clamped again by the per-day budget, diminished on",
                    "repeat (full -> half -> nothing for the same decision on the same day), and applied at most",
                    "once per transaction. Milestone outcomes fire once ever. These caps stay active even when",
                    "the disposition vector is switched off.");
            debugBranching = b.comment(
                    "Verbose logging for the branching layer: topic and node transitions, decision ids, check",
                    "inputs and tier, requested vs applied hearts, disposition deltas, and arc/milestone moves.")
                    .define("debugBranching", false);
            b.pop();

            b.push("chat");
            b.comment("Chat-only mode: a second frontend to the same dialogue engine. Players talk to villagers",
                    "by typing in the vanilla chat box and villagers answer in chat, in their own voice,",
                    "applying the identical heart gates, cooldowns, dispositions, moods, checks, and gossip as",
                    "the interact GUI. No AI/LLM — all matching is deterministic and datapack-driven.",
                    "On by default since 0.8.0; set enableChatMode=false for the pre-chat-mode experience.");
            enableChatMode = b.comment(
                    "Master switch. When false, no chat listener work happens and behavior is unchanged.")
                    .define("enableChatMode", true);
            chatModeDefaultOn = b.comment(
                    "Whether players are opted in to chat mode before running '/conversations chat on'.")
                    .define("chatModeDefaultOn", true);
            chatModeLookConeDegrees = b.comment(
                    "Half-angle (degrees) of the look-at targeting cone. 0 disables look-at addressing.")
                    .defineInRange("chatModeLookConeDegrees", 25.0, 0.0, 90.0);
            chatModeMaxResponders = b.comment(
                    "Maximum villagers that may answer one ambient (unaddressed) message.")
                    .defineInRange("chatModeMaxResponders", 2, 1, 5);
            chatModeMinScore = b.comment(
                    "Confidence threshold (0-1) for addressed messages — lower favors recall (answer more often).")
                    .defineInRange("chatModeMinScore", 0.55, 0.0, 1.0);
            chatModeAmbientMinScore = b.comment(
                    "Stricter threshold (0-1) for ambient messages so eavesdropping villagers do not misfire on",
                    "player-to-player chatter. Raise on busy town-square servers.")
                    .defineInRange("chatModeAmbientMinScore", 0.75, 0.0, 1.0);
            chatModeReplyDelayTicks = b.comment(
                    "Base humanized delay (game ticks) before a villager's reply appears (scaled up by line length).")
                    .defineInRange("chatModeReplyDelayTicks", 15, 0, 100);
            chatModeCooldownTicks = b.comment(
                    "Per-player floor (game ticks) between processed chat messages (anti-spam).")
                    .defineInRange("chatModeCooldownTicks", 40, 0, 1200);
            chatModePublicReplies = b.comment(
                    "When true (default), a villager's reply is also shown to other players near the villager",
                    "(roleplay feel). When false, only the speaking player sees it (whisper model, GUI parity).")
                    .define("chatModePublicReplies", true);
            chatModeShowHeartChanges = b.comment(
                    "Append a subtle '(+2 heart)'-style suffix to lines for players who want heart-change feedback.")
                    .define("chatModeShowHeartChanges", true);
            chatModeMessageFormat = b.comment(
                    "Chat line template: %1$s = villager name, %2$s = the line. Defaults to MCA's",
                    "\"%1$s: %2$s\" style; vanilla player-chat servers may prefer e.g. \"<%1$s> %2$s\".")
                    .define("chatModeMessageFormat", "%1$s: %2$s");
            chatModeMuteTicks = b.comment(
                    "Duration (game ticks) of a 'stop talking' mute per villager->player pairing (6000 = 5 min).")
                    .defineInRange("chatModeMuteTicks", 6000, 200, 72000);
            chatModeInsultDetection = b.comment(
                    "Map obvious in-game insults to an in-character rebuke and an ANNOYED state (never censors chat).")
                    .define("chatModeInsultDetection", true);
            chatModeLocalChat = b.comment(
                    "EXPERIMENTAL: cancel and rebroadcast opted-in players' chat only within the addressed",
                    "radius (proximity/RP chat). This downgrades their messages to unsigned system messages",
                    "(disables client-side chat reporting for them; they are still logged to the server",
                    "console) and effectively removes global chat for opted-in players. Off by default since",
                    "0.8.1 — solo players and RP packs can safely enable it; on public servers understand the",
                    "chat-signing and moderation implications first. See the spec's chat-signing notes.")
                    .define("chatModeLocalChat", false);
            chatModeGreetOnApproach = b.comment(
                    "Villagers may proactively greet an opted-in player entering the radius (once per",
                    "villager per player per day; see chatModeGreetChance).")
                    .define("chatModeGreetOnApproach", true);
            chatModeTypingAttention = b.comment(
                    "Nearby villagers stop and look at a player while their chat screen is open (requires the",
                    "client half of this mod, which MCA already requires anyway).")
                    .define("chatModeTypingAttention", true);
            b.pop();

            b.push("townstead");
            townsteadEnabled = b.comment(
                    "Master switch for the optional Townstead integration. With Townstead absent this",
                    "changes nothing at all. With Townstead installed and this off, Conversations behaves",
                    "exactly as though it were absent: every Townstead condition scores 0, every Townstead",
                    "template variable falls back, and no Townstead state is read or written.")
                    .define("enabled", true);
            townsteadContentEnabled = b.comment(
                    "Offer the Townstead conversation topics (wellbeing, daily rhythm, work and mastery,",
                    "age and life, roots, home and place, community identity, calendar).")
                    .define("contentEnabled", true);
            townsteadContextConditionsEnabled = b.comment(
                    "Let the conversations_townstead* dialogue conditions read Townstead state. Off, they",
                    "all score 0 and authored fallback branches fire instead.")
                    .define("contextConditionsEnabled", true);
            townsteadContextCheckFitEnabled = b.comment(
                    "Let an authored townstead_fit block colour a dialogue check. Off, the term is exactly",
                    "0 and every check resolves precisely as it does without Townstead.")
                    .define("contextCheckFitEnabled", true);
            townsteadReactionsEnabled = b.comment(
                    "Fire Townstead reactions on conversation outcomes. Every bundled reaction is",
                    "heart-neutral. Townstead can only play a reaction through Emotecraft, so without that",
                    "mod this degrades to no reaction rather than to an error.")
                    .define("reactionsEnabled", true);
            townsteadEmotionEffectsEnabled = b.comment(
                    "Supply Conversations emotion tags inside Townstead's RPG dialogue typewriter. Client",
                    "side only, and never leaks markup into chat mode, system chat, TTS or base MCA UI.")
                    .define("emotionEffectsEnabled", true);
            townsteadScheduleRespectEnabled = b.comment(
                    "Let a villager's Townstead shift affect greetings, ambient replies, deep-topic",
                    "availability and how firmly chat mode holds their attention. Off, the existing rules",
                    "apply unchanged and a working villager is interrupted exactly as before.")
                    .define("scheduleRespectEnabled", true);
            townsteadTypedChatDialogueTrackingEnabled = b.comment(
                    "Tell Townstead when a typed-chat conversation opens and closes, so its",
                    "in_dialogue_with_player and dialogue_just_ended context tags are true for chat mode",
                    "as well as for the RPG screen.")
                    .define("typedChatDialogueTrackingEnabled", true);
            townsteadGiftNeedObservationEnabled = b.comment(
                    "After an accepted gift, re-read the villager's Townstead needs one tick later and only",
                    "then let gratitude lines claim the gift helped. Conversations never fills a need",
                    "itself; this only observes whether Townstead's own value improved.")
                    .define("giftNeedObservationEnabled", true);
            townsteadGossipEnabled = b.comment(
                    "Let the existing village gossip sweep also notice Townstead changes: need crises and",
                    "recoveries, profession progress, newly learned skills, life-stage and birthday",
                    "milestones, buildings appearing and disappearing, and village spirit shifting.")
                    .define("gossipEnabled", true);
            townsteadCustomPersonalityProfilesEnabled = b.comment(
                    "Match a Townstead custom personality to its exact interiority profile before falling",
                    "back to the MCA personality it is based on. Off, custom personalities always use their",
                    "MCA base profile.")
                    .define("customPersonalityProfilesEnabled", true);
            townsteadWorkTopicsEnabled = b.comment(
                    "Townstead 0.8.0+: let a villager talk about the worksite they run and its production",
                    "orders (what they are making, whether it is paused). Read-only; only what Townstead's",
                    "public API establishes is said. Also needs Townstead's careers and work systems on.")
                    .define("workTopicsEnabled", true);
            townsteadHangoutContextEnabled = b.comment(
                    "Townstead 0.8.0+: let a villager's hangout visit (on the way, there, interrupted) shape",
                    "what they say. Never moves, seats or releases the villager. Also needs Townstead's",
                    "hangouts system on.")
                    .define("hangoutContextEnabled", true);
            townsteadCultureTopicsEnabled = b.comment(
                    "Townstead 0.8.0+: let the settlement's Townstead culture inform village-culture talk.",
                    "Speaks of the settlement, never of a villager's own upbringing. Also needs Townstead's",
                    "cultures system on.")
                    .define("cultureTopicsEnabled", true);
            townsteadThermalDialogueEnabled = b.comment(
                    "Townstead 0.8.0+: cold and heat check-ins from a villager's published body-temperature",
                    "band. Never claims a coat, fire, drink or building will help. Only for villagers whose",
                    "temperature Townstead simulates.")
                    .define("thermalDialogueEnabled", true);
            townsteadChronicleImportsEnabled = b.comment(
                    "Townstead 0.8.0+: let a villager's known Chronicles stories (belief, not truth) colour",
                    "what they say they have heard. Wording only; never satisfies a condition that decides",
                    "rewards, quests or crime. Also needs Townstead's chronicles system on.")
                    .define("chronicleImportsEnabled", true);
            townsteadChroniclePublicationsEnabled = b.comment(
                    "Townstead 0.8.0+: record a committed Conversations milestone (a kept promise, a",
                    "reconciliation) as a Chronicle moment, at most once each. Also needs Townstead's",
                    "chronicles system on.")
                    .define("chroniclePublicationsEnabled", true);
            calendarSource = b.comment(
                    "Which mod decides the narrative date and season.",
                    "AUTO           - Townstead when healthy, then Serene Seasons, then the built-in calendar.",
                    "TOWNSTEAD      - Townstead only, falling back to the built-in calendar when absent.",
                    "SERENE_SEASONS - Serene Seasons only, falling back to the built-in calendar when absent.",
                    "BUILTIN        - always the built-in quarter-split of the world day.",
                    "Exactly one source ever answers, so two installed calendars cannot contradict",
                    "each other in the same conversation.")
                    .defineEnum("calendarSource", CalendarSource.AUTO);
            useLegacyHolidayFallbackWithTownstead = b.comment(
                    "When Townstead owns the calendar and no townstead_holidays mapping matches today,",
                    "fall back to the built-in fixed festival cycle. Off by default because that cycle is",
                    "keyed to Conversations' own year length and would land on unrelated dates in a",
                    "Townstead calendar.")
                    .define("useLegacyHolidayFallbackWithTownstead", false);
            townsteadMaxCheckFit = b.comment(
                    "Hard clamp on the townstead_fit dialogue-check term, in points. Kept below the",
                    "15-point tier margin so Townstead state can colour a borderline exchange without",
                    "deciding one on its own.")
                    .defineInRange("maxCheckFit", 8, 0, 14);
            townsteadContextCacheTicks = b.comment(
                    "How long a Townstead context read is reused by the chat scans, in ticks. Dialogue",
                    "evaluation always caches for exactly one tick regardless of this, because MCA scores",
                    "many candidate results for a single click.")
                    .defineInRange("contextCacheTicks", 20, 1, 100);
            townsteadNeedCrisisCooldownDays = b.comment(
                    "Days before the same villager can produce another need-crisis rumour, so a villager",
                    "hovering at the edge of hunger is news once rather than every sweep.")
                    .defineInRange("needCrisisCooldownDays", 2, 0, 60);
            townsteadBuildingRemovalConfirmScans = b.comment(
                    "How many consecutive sweeps must agree a known building is gone before that becomes",
                    "news. Guards against a reload or chunk-loading transient reading as a demolition.")
                    .defineInRange("buildingRemovalConfirmScans", 2, 1, 10);
            townsteadDebug = b.comment("Verbose logging for Townstead binding, context reads and reactions.")
                    .define("debug", false);
            b.pop();

            b.push("capitals");
            capitalsEnabled = b.comment(
                    "Master switch for the optional MCA Capitals integration. With Capitals absent this",
                    "changes nothing at all. With Capitals installed and this off, Conversations behaves",
                    "exactly as though it were absent: every capital context field is unavailable, every",
                    "capital topic self-hides, and no capital state is read.")
                    .define("enabled", true);
            capitalTopicsEnabled = b.comment(
                    "Offer the capital conversation topics (the crown, the court, houses, the realm).")
                    .define("topicsEnabled", true);
            capitalNewsEnabled = b.comment(
                    "Turn new chronicle entries and court changes into village gossip, so a coronation or",
                    "a declaration of war is something villagers bring up on their own.")
                    .define("newsEnabled", true);
            capitalNewsPollSeconds = b.comment(
                    "How often the chronicle is checked for new entries, in seconds. Independent of the",
                    "gossip sweep's own cadence; a capital's chronicle changes far less often than a",
                    "village does.")
                    .defineInRange("newsPollSeconds", 30, 5, 600);
            capitalNewsMaxPerPoll = b.comment(
                    "How many chronicle entries one poll may turn into gossip. A capital that generated a",
                    "burst of events while nobody was near should not flood the village with all of them.")
                    .defineInRange("newsMaxPerPoll", 3, 1, 20);
            capitalDiplomacyTalkEnabled = b.comment(
                    "Let villagers speak about wars, truces and alliances between capitals. Off, the",
                    "war and allied context fields stay unavailable and only domestic court talk remains.")
                    .define("diplomacyTalkEnabled", true);
            capitalRoleRemarkEnabled = b.comment(
                    "Let a villager whose title just changed remark on it when approached, once.")
                    .define("roleRemarkEnabled", true);
            capitalRoleRemarkDays = b.comment(
                    "How many days a title change stays fresh enough to be worth remarking on.")
                    .defineInRange("roleRemarkDays", 7, 1, 60);
            capitalsContextCacheTicks = b.comment(
                    "How long a resolved villager-to-capital lookup is reused, in ticks. 0 re-resolves",
                    "every read, which is correct but scans the capital registry far more often.")
                    .defineInRange("contextCacheTicks", 200, 0, 6000);
            capitalsDebug = b.comment("Verbose logging for the Capitals binding and context reads.")
                    .define("debug", false);
            b.pop();

            b.push("mobcompat");
            mobCompatEnabled = b.comment(
                    "Master switch for deep MCA: Mob Compatibility integration (requires optional mod mcamobcompat).",
                    "Gives Illagers, Witches, Ribbits, Dwarves, Goblins, Kobolds, Sea Dwellers, Wandering Traders,",
                    "Arcane Wizards, Guards, Recruits, and Workers authentic species voices, topics, mannerisms,",
                    "and behavioral tendencies. When false, MobCompat proxies behave like standard villagers.")
                    .define("enabled", true);
            mobCompatSpeciesVoices = b.comment(
                    "Remap chat-mode greetings, farewells, insults, and reactions to species- and role-specific lines.")
                    .define("speciesVoices", true);
            mobCompatSpeciesMannerisms = b.comment(
                    "Wrap selected non-species dialogue lines in subtle, register-aware species mannerisms.")
                    .define("speciesMannerisms", true);
            mobCompatSpeciesTopics = b.comment(
                    "Enable the dedicated MobCompat species conversation category and multi-scene species topics.")
                    .define("speciesTopics", true);
            mobCompatSpeciesBehavior = b.comment(
                    "Apply species behavioral tendencies (greeting cadence, reply latency, disposition scaling, gesture restraint).")
                    .define("speciesBehavior", true);
            mobCompatRootGreetings = b.comment(
                    "Use species- and role-aware root dialogue greetings when opening MCA interaction screens.")
                    .define("rootGreetings", true);
            mobCompatSurrenderDialogue = b.comment(
                    "Enable contextual surrender dialogue, in-dialogue redemption, and betrayal/redemption speech for MobCompat 0.4.1+.")
                    .define("surrenderDialogue", true);
            mobCompatSurrenderGossip = b.comment(
                    "Seed village gossip and trigger nearby villager witness reactions/opinions when outlaws surrender, betray truce, or redeem.")
                    .define("surrenderGossip", true);
            mobCompatSurrenderMemories = b.comment(
                    "Record lasting MCA, SocialMemory, Relationship, Disposition, and Emotion memories from MobCompat surrender and redemption encounters.")
                    .define("surrenderMemories", true);
            mobCompatFantasyFactionsTopics = b.comment(
                    "Enable Fantasy Knights & Factions (villagerpatrols) dialogue topics when MobCompat bridges them.")
                    .define("fantasyFactionsTopics", true);
            mobCompatMillagerTopics = b.comment(
                    "Enable Millager (Village Defenders) dialogue topics when MobCompat bridges them.")
                    .define("millagerTopics", true);
            mobCompatFantasyFactionsVoices = b.comment(
                    "Enable Fantasy Knights & Factions (villagerpatrols) voice pools and root greetings.")
                    .define("fantasyFactionsVoices", true);
            mobCompatMillagerVoices = b.comment(
                    "Enable Millager (Village Defenders) voice pools and root greetings.")
                    .define("millagerVoices", true);
            mobCompatExcludedActorTypes = b.comment(
                    "Optional list of native entity type IDs (e.g. 'villagerpatrols:orc', 'millager:breacher') excluded from Conversations MobCompat profiles and topics.")
                    .defineListAllowEmpty(java.util.List.of("excludedActorTypes"), java.util.List::of,
                            v -> v instanceof String s && !s.isBlank());
            b.pop();

            b.push("heartstead");
            heartsteadEnabled = b.comment(
                    "Master switch for deep optional Heartstead (mod id 'pueblovivo') integration.",
                    "When false or when Heartstead is absent, Conversations runs completely standalone.")
                    .define("enabled", true);
            heartsteadNeedsSync = b.comment(
                    "Synchronize Heartstead villager needs (hunger, energy, social, fun, comfort) and moodlets",
                    "into Conversations emotions and dialogue context, respecting Townstead ownership when loaded.")
                    .define("needsSync", true);
            heartsteadMoodWriteback = b.comment(
                    "Allow meaningful conversation responses to apply bounded Heartstead moodlets and reactions.",
                    "Never refills physical hunger or energy through dialogue.")
                    .define("moodWriteback", true);
            heartsteadPersonalityFacets = b.comment(
                    "Enrich villager voice, initiative, and outing affinity from Heartstead tastes, skills, and chronotype",
                    "without altering existing Conversations PersonalityVector seeds.")
                    .define("personalityFacets", true);
            heartsteadRelationshipSync = b.comment(
                    "Expose Heartstead NPC friendships, rivalries, crushes, and conflicts in Conversations social graphs",
                    "without duplicating MCA hearts.")
                    .define("relationshipSync", true);
            heartsteadMemoryIngest = b.comment(
                    "Ingest verified Heartstead life events (meals, outings, favors, pets, settlement milestones) into",
                    "Living Histories, Social Memories, and village gossip with deduplication.")
                    .define("memoryIngest", true);
            heartsteadScheduleAwareness = b.comment(
                    "Respect Heartstead schedules, active tasks, and urgent needs during initiative checks and dialogue.")
                    .define("scheduleAwareness", true);
            heartsteadActivitiesAndInvitations = b.comment(
                    "Enable shared Heartstead-backed invitations and outings (dining out, fishing, strolls, zoo, pets, dates).")
                    .define("activitiesAndInvitations", true);
            heartsteadNpcGroupCoordination = b.comment(
                    "Coordinate Heartstead autonomous NPC encounters and plaza gatherings with Conversations group dialogue",
                    "and prevent overlapping autonomous social triggers.")
                    .define("npcGroupCoordination", true);
            heartsteadBusinessesEnabled = b.comment(
                    "Expose Heartstead restaurants, cafes, bakeries, taverns, sushi spots, reviews, and chef roles in dialogue.")
                    .define("businessesEnabled", true);
            heartsteadPetsZooEnabled = b.comment(
                    "Expose Heartstead pet care, village pets, and zoo habitats/stars in dialogue and outings.")
                    .define("petsZooEnabled", true);
            heartsteadSettlementsEnabled = b.comment(
                    "Expose Heartstead living house levels, village rank tiers, and clan identity in dialogue and gossip.")
                    .define("settlementsEnabled", true);
            heartsteadQuestsEnabled = b.comment(
                    "Integrate Heartstead villager favors (offer, accept, progress, complete, abandon) with dialogue and",
                    "coordinate cleanly with MCA: Quests without duplicating rewards.")
                    .define("questsEnabled", true);
            heartsteadRpgEnabled = b.comment(
                    "Expose Heartstead RPG combat classes, skills, soldier status, and troop orders in dialogue and respect active combat.")
                    .define("rpgEnabled", true);
            heartsteadChatDeduplication = b.comment(
                    "Prevent Heartstead Talk.onChat from double-replying or double-awarding hearts on messages already handled by Chat Mode.")
                    .define("chatDeduplication", true);
            heartsteadGiftDeduplication = b.comment(
                    "Deduplicate gift memories and provenance when both Heartstead Gifts and Conversations record an accepted gift.")
                    .define("giftDeduplication", true);
            heartsteadTownsteadPolicy = b.comment(
                    "Provider authority when both Townstead and Heartstead are installed:",
                    "  AUTO              - Townstead owns hunger/fatigue/thirst/temp/shift; Heartstead owns social/fun/comfort/activities.",
                    "  PREFER_TOWNSTEAD  - Prefer Townstead for all overlapping physiological/schedule state.",
                    "  PREFER_HEARTSTEAD - Prefer Heartstead views where both mods expose data.",
                    "  SEPARATE          - Surface non-conflicting summaries from both without cross-suppression.")
                    .defineEnum("townsteadPolicy", HeartsteadTownsteadPolicy.AUTO);
            heartsteadSweepBatchSize = b.comment(
                    "Maximum loaded villagers inspected per bounded Heartstead ingestion sweep step.")
                    .defineInRange("sweepBatchSize", 16, 4, 64);
            heartsteadActionCooldownTicks = b.comment(
                    "Minimum ticks between server-side Heartstead social/moodlet dialogue mutations per pair.")
                    .defineInRange("actionCooldownTicks", 2400, 200, 24000);
            heartsteadMoodletCooldownTicks = b.comment(
                    "Minimum ticks between moodlet writebacks from Conversations onto the same villager.")
                    .defineInRange("moodletCooldownTicks", 2400, 200, 24000);
            heartsteadAutonomousFrequencyScale = b.comment(
                    "While Heartstead is active and activitiesAndInvitations is on, scales how often villagers offer",
                    "invitations, on top of [social20] invitationFrequencyMultiplier. 0 stops them.")
                    .defineInRange("autonomousFrequencyScale", 1.0D, 0.0D, 2.0D);
            heartsteadDebugLogging = b.comment("Verbose diagnostics for Heartstead binding, caching, and event ingestion.")
                    .define("debugLogging", false);
            b.pop();

            // --- MCA: Romantic Expansion ----------------------------------------------------------
            b.push("romantic_expansion");
            romanticExpansionEnabled = b.comment(
                    "Master switch for optional MCA: Romantic Expansion (mcaromanticexpansion) integration.",
                    "When false or when mcaromanticexpansion is absent, romantic player-to-player dialogue,",
                    "confidant follow-ups, and UI/camera coordination stay cleanly inactive.")
                    .define("enabled", true);
            romanticExpansionDialogueTopics = b.comment(
                    "Enable villager dialogue branches reacting to confirmed player-to-player engagement,",
                    "weddings, shared umbrella walks, family news, and separation.")
                    .define("dialogueTopics", true);
            romanticExpansionConfidantMemory = b.comment(
                    "Allow trusted villagers to remember disclosures privately (listening vs advice preference,",
                    "wedding follow-up, and rainy-day shared-umbrella recall) without public gossip leaks.")
                    .define("confidantMemory", true);
            romanticExpansionQuietDuringPairedActivity = b.comment(
                    "Suppress NPC proactive initiatives toward players currently sharing an umbrella or",
                    "participating in a Romantic Expansion carry interaction.")
                    .define("quietDuringPairedActivity", true);
            romanticExpansionDebugLogging = b.comment(
                    "Verbose diagnostics for Romantic Expansion binding, event verification, and reconciliation.")
                    .define("debugLogging", false);
            b.pop();

            // --- MCA Social Expansion -------------------------------------------------------------
            b.push("social_expansion");
            socialExpansionEnabled = b.comment(
                    "Master switch for optional MCA Social Expansion (mcasocial) integration.",
                    "When false or when mcasocial is absent, remote contact continuity, conflict steps,",
                    "and contextual contact routing stay inactive and mcasocial runs untouched.")
                    .define("enabled", true);
            socialExpansionDialogueContinuity = b.comment(
                    "Surface completed remote exchanges, reunions, reconciliation check-ins, and discovered",
                    "preferences inside in-person Conversations topics without bypassing discovery or deletion rules.")
                    .define("dialogueContinuity", true);
            socialExpansionConflictIntegration = b.comment(
                    "Allow in-person Conversations dialogue to acknowledge Social Expansion tension and delegate",
                    "apology/reconciliation attempts once through mcasocial's own validated handlers.")
                    .define("conflictIntegration", true);
            socialExpansionContextualContactRoute = b.comment(
                    "Allow one validated contextual shortcut to open a live Social Expansion contact screen",
                    "only when the player holds a required social device and the contact is active.")
                    .define("contextualContactRoute", true);
            socialExpansionSyncIntervalTicks = b.comment(
                    "Server ticks between bounded online-player sweeps checking mcasocial completed exchanges,",
                    "reconciliation moments, death archival, and deleted/forgotten contacts.")
                    .defineInRange("syncIntervalTicks", 40, 20, 200);
            socialExpansionDebugLogging = b.comment(
                    "Verbose diagnostics for Social Expansion binding, event ingestion, and deletion purges.")
                    .define("debugLogging", false);
            b.pop();

            // --- Vampirism --------------------------------------------------------------------------
            b.push("vampirism");
            vampirismEnabled = b.comment(
                    "Master switch for optional Vampirism integration (factions, village control, native NPC dialogue, and topics).",
                    "When false or when Vampirism is absent, Vampirism-specific dialogue and hooks are disabled cleanly.")
                    .define("enabled", true);
            vampirismTopicsEnabled = b.comment(
                    "Enable Vampirism-gated conversation topics, scenes, and Chat Mode intents on eligible MCA villagers.")
                    .define("topicsEnabled", true);
            vampirismNativeNpcDialogueEnabled = b.comment(
                    "Allow scoped native conversation dialogue with eligible non-MCA Vampirism Hunters and Vampires when no MCA or Townstead flow owns them.")
                    .define("nativeNpcDialogueEnabled", true);
            vampirismDebugLogging = b.comment("Verbose diagnostics for Vampirism binding, snapshot resolution, and native NPC dialogue.")
                    .define("debugLogging", false);
            b.pop();

            // --- Werewolves -------------------------------------------------------------------------
            b.push("werewolves");
            werewolvesEnabled = b.comment(
                    "Master switch for optional Werewolves integration (forms, full-moon awareness, native NPC dialogue, and topics).",
                    "When false or when Werewolves is absent, Werewolves-specific dialogue and hooks are disabled cleanly.")
                    .define("enabled", true);
            werewolvesTopicsEnabled = b.comment(
                    "Enable Werewolves-gated conversation topics, scenes, and Chat Mode intents on eligible MCA villagers.")
                    .define("topicsEnabled", true);
            werewolvesNativeNpcDialogueEnabled = b.comment(
                    "Allow scoped native conversation dialogue with eligible non-MCA human-form Werewolves when no MCA or Townstead flow owns them.")
                    .define("nativeNpcDialogueEnabled", true);
            werewolvesDebugLogging = b.comment("Verbose diagnostics for Werewolves binding, form checks, and native NPC dialogue.")
                    .define("debugLogging", false);
            b.pop();

            // --- Living histories -------------------------------------------------------------------
            //
            // Every switch here has an OFF state that reproduces the static conversation exactly, because
            // the whole layer is additive: with dynamic.enabled=false the complete hand-authored corpus is
            // selected by the same static routers it always was, and nothing new is read, written or generated
            // (spec §22.5). The caps below may be lowered but never raised past the hard limits the
            // stores enforce for themselves.
            b.push("dynamic");
            dynamicEnabled = b.comment(
                    "Master switch for the living-histories layer: stable villager identity,",
                    "typed episodes and threads, and the conversation director that chooses which authored",
                    "scene fits this villager, on this day, after this history.",
                    "When false, topics are selected by the static routers alone and no new state is read or written.")
                    .define("enabled", true);
            identityEnabled = b.comment(
                    "Give each villager a small set of stable anchors - two interests, two values, a comfort,",
                    "an aversion, and a work, social and disclosure style - generated once from the world seed",
                    "and their UUID, then never rerolled. This is what makes two farmers different people.",
                    "When false, no profile is generated or persisted and scene selection is identity-neutral.")
                    .define("identityEnabled", true);
            episodesEnabled = b.comment(
                    "Let villagers carry concrete situations between conversations - a damaged book, a wet",
                    "field, a repair that is still blocked - with real states that change and can be resumed.",
                    "When false, only evergreen scenes are selected and no commitment is ever created.")
                    .define("episodesEnabled", true);
            socialOpinionsEnabled = b.comment(
                    "Allow bounded, caused opinions of named neighbours ('Tomas was late, twice').",
                    "Never a full resident-by-resident graph: an edge needs a family tie, shared work or an",
                    "observed event. When false, only MCA's authoritative family and village relations are used.")
                    .define("socialOpinionsEnabled", true);
            villageCultureEnabled = b.comment(
                    "Give each village a few shared tokens - a tradition, a public value, a current debate -",
                    "that its residents can agree or disagree about. When false, villages have no culture and",
                    "residents speak only for themselves.")
                    .define("villageCultureEnabled", true);
            firstLoadGracefulFallback = b.comment(
                    "When true, if a third-party datapack fails validation during initial server startup",
                    "(before any good bundle has ever committed), quarantine only the offending external",
                    "pack(s) and boot with the bundled and remaining valid packs instead of disabling",
                    "all dialogue content until /reload.")
                    .define("firstLoadGracefulFallback", true);
            debugDirector = b.comment(
                    "Log why each scene was chosen: candidate counts, every non-zero score term, the",
                    "rejected finalists and the decisive reason each was dropped. Verbose; for authoring.")
                    .define("debugDirector", false);
            b.pop();

            b.push("history");
            historyEnabled = b.comment(
                    "Persist typed episodes, shared threads, trackable commitments, player claims and social",
                    "opinions to data/mcaconversations_history.dat. When false, nothing new is written and the",
                    "existing arcs, milestones, affection budgets and disposition vectors are untouched.")
                    .define("enabled", true);
            b.pop();

            b.push("group");
            groupEnabled = b.comment(
                    "Allow a second and third villager to join a conversation with a contracted interjection.",
                    "Off by default: group scenes are chat-mode only for now and every interjection must",
                    "answer the line before it and have a real reason to know what it says.")
                    .define("enabled", false);
            groupMaxSpeakers = b.comment("Hard cap on speakers in one group scene, including the lead villager.")
                    .defineInRange("maxSpeakers", 3, 2, 3);
            b.pop();

            b.push("expressions");
            expressionsEnabled = b.comment(
                    "Villager gestures (1.8.3): short, meaning-bound animations played when a reply, greeting or",
                    "farewell is actually delivered. Cosmetic only: a gesture never changes hearts, quests, needs",
                    "or schedules. False sends no expression events at all; dialogue is unaffected.")
                    .define("enabled", true);
            expressionBackend = b.comment(
                    "Who plays the gestures this mod derives.",
                    "NATIVE           - Conversations' own playback (bundled clips, no Emotecraft needed). Townstead's",
                    "                   own poses keep priority, and an explicit conversations_townstead_react in a",
                    "                   datapack is still delegated to Townstead when the moment is public. The default.",
                    "TOWNSTEAD_LEGACY - the pre-1.8.3 behaviour: derived reactions go to Townstead (public moments",
                    "                   only, and never 'hurt'; private ones play nothing) and nothing plays natively.",
                    "NONE             - no gestures from either.")
                    .defineEnum("backend", dev.otectus.mcaconversations.expression.ExpressionPolicy.Backend.NATIVE);
            outcomeExpressions = b.comment(
                    "Whether reply, greeting and farewell gestures play.",
                    "FOLLOW_LEGACY_SWITCH - play them only while [townstead] reactionsEnabled is true (its default),",
                    "                       so a server that switched the old reactions off is not silently",
                    "                       switched back on under a new name. Set ON to choose the new gestures",
                    "                       deliberately with the old switch off.",
                    "ON / OFF             - decide here, regardless of the old switch.")
                    .defineEnum("outcomeExpressions",
                            dev.otectus.mcaconversations.expression.ExpressionPolicy.OutcomeExpressions.FOLLOW_LEGACY_SWITCH);
            expressionIntensity = b.comment(
                    "RESTRAINED keeps every gesture to the short curated variant. EXPRESSIVE lets the shipped rules",
                    "pick a larger variant for warm, outgoing personalities; reserved personalities stay restrained.")
                    .defineEnum("intensity", dev.otectus.mcaconversations.expression.ExpressionPolicy.Intensity.RESTRAINED);
            ambientExpressions = b.comment(
                    "Greetings, farewells, gift gratitude and attention invitations may gesture. They share the",
                    "per-player ambient budget below, so a walk through a village is not a parade.")
                    .define("ambientExpressions", true);
            directedExpressionCooldownTicks = b.comment(
                    "Minimum ticks between two reply gestures from one villager.")
                    .defineInRange("directedCooldownTicks", 40, 0, 1200);
            ambientExpressionCooldownTicks = b.comment(
                    "Minimum ticks between two ambient gestures from one villager.")
                    .defineInRange("ambientCooldownTicks", 120, 0, 6000);
            invitationCooldownTicks = b.comment(
                    "Minimum ticks between two invitation gestures from one villager toward the same player.")
                    .defineInRange("invitationCooldownTicks", 600, 200, 24000);
            ambientExpressionBudget = b.comment(
                    "Ambient gestures any one player may be shown per minute (1200 ticks), across all villagers.")
                    .defineInRange("ambientBudgetPerMinute", 6, 0, 60);
            playerEmoteResponses = b.comment(
                    "Let one idle villager who knows a player answer an Emotecraft emote that player plays nearby:",
                    "a wave with a nod or a wave back, a clap with a clap. Off by default. Needs Emotecraft on the",
                    "server, which reports each emote from the player's own connection; only emotes a",
                    "conversation_expressions rule names by UUID are answered, never one recognised by its name.",
                    "The answer is an ambient gesture (the cooldown and budget above). Cosmetic only: it never",
                    "changes hearts, quests or reputation.")
                    .define("playerEmoteResponses", false);
            playerEmoteRadius = b.comment(
                    "Blocks within which a villager may answer a player's emote; the villager must also see them.")
                    .defineInRange("playerEmoteRadius", 8, 2, 16);
            playerEmoteCooldownTicks = b.comment(
                    "Minimum ticks between two of one player's emotes that villagers consider at all.")
                    .defineInRange("playerEmoteCooldownTicks", 100, 20, 1200);
            expressionDebug = b.comment("Log each started gesture (villager uuid, profile, trigger). Off by default.")
                    .define("debug", false);
            b.pop();

            b.push("attention");
            attentionEnabled = b.comment(
                    "Attention signals (1.8.3): a small icon bubble over a villager who has something new and",
                    "currently reachable to talk about with this player - a continued thread, a promise come due,",
                    "a new stage of a conversation, a need. Evaluated per player; nothing is sent to a player who",
                    "is not eligible. False computes and sends nothing.")
                    .define("enabled", true);
            attentionInterestDistance = b.comment(
                    "Blocks around each player within which villagers are considered. Never changes interaction",
                    "reach; clients may draw over a shorter distance.")
                    .defineInRange("interestDistance", 16, 4, 48);
            attentionSnoozeTicks = b.comment(
                    "Default length of 'Remind me later', in game ticks (6000 = five minutes at 20 TPS). A rule",
                    "may set its own. Snoozing keeps the signal new; it only hides it.")
                    .defineInRange("snoozeTicks", 6000, 200, 72000);
            attentionReminders = b.comment(
                    "After a matter's current line was heard, keep a quiet, non-pulsing reminder bubble while it is",
                    "unresolved. Off by default: heard matters stay reachable from the conversation menu instead.")
                    .define("unresolvedReminders", false);
            attentionInvitations = b.comment(
                    "Let a villager with an eligible signal make one modest 'over here' gesture toward a nearby",
                    "player who is looking their way, at most once per invitation cooldown. Shares the ambient budget.")
                    .define("invitations", true);
            attentionDebug = b.comment("Log attention candidate decisions. Aggregate counters are always kept.")
                    .define("debug", false);
            b.pop();

            b.push("debug");
            debugLogging = b.comment("Verbose logging for gossip detection and dialogue condition evaluation.")
                    .define("debugLogging", false);
            b.pop();
        }
    }

    /**
     * Gameplay values the server owns and Forge synchronises to every client.
     *
     * <p>Moved here in 1.5.0 from {@code mcaconversations-common.toml}. A COMMON spec is loaded on
     * both sides and synchronised on neither, so a client and a server could disagree about how far a
     * villager hears, how many hearts a day a conversation may pay, or how often a villager may speak
     * first — all of which are decisions the server has to make alone. Read these through the
     * accessors on {@link McaConversationsConfig}, never directly: this spec is unavailable until a
     * world is loaded, and every one of these values is read from a dialogue condition or an entity
     * tick where a throw would take the caller with it.
     */
    public static final class Server {
        public final ForgeConfigSpec.DoubleValue chatModeRadius;
        public final ForgeConfigSpec.DoubleValue chatModeAddressedRadius;
        public final ForgeConfigSpec.IntValue chatModeStickinessTicks;
        public final ForgeConfigSpec.DoubleValue chatModeGreetChance;
        public final ForgeConfigSpec.IntValue chatModeAttentionTicks;

        public final ForgeConfigSpec.DoubleValue conversationHeartMultiplier;
        public final ForgeConfigSpec.IntValue conversationDailyPositiveCap;
        public final ForgeConfigSpec.IntValue conversationDailyNegativeCap;
        public final ForgeConfigSpec.BooleanValue strongerNegativeOutcomes;
        public final ForgeConfigSpec.IntValue conversationSessionTimeoutTicks;
        public final ForgeConfigSpec.DoubleValue continueDistance;
        public final ForgeConfigSpec.DoubleValue immediateCloseDistance;
        public final ForgeConfigSpec.IntValue distanceGraceTicks;
        public final ForgeConfigSpec.IntValue guiLeaseTicks;
        public final ForgeConfigSpec.BooleanValue holdVillagerDuringInteraction;
        public final ForgeConfigSpec.IntValue attackReopenDelayTicks;
        public final ForgeConfigSpec.EnumValue<AttackedBehavior> attackedBehavior;
        public final ForgeConfigSpec.BooleanValue interruptOnImmediateDanger;

        public final ForgeConfigSpec.BooleanValue relationshipAwareDialogue;
        public final ForgeConfigSpec.BooleanValue legacyRelationshipMigration;
        public final ForgeConfigSpec.IntValue acquaintanceFamiliarity;
        public final ForgeConfigSpec.IntValue acquaintanceDays;
        public final ForgeConfigSpec.IntValue friendHearts;
        public final ForgeConfigSpec.IntValue friendFamiliarity;
        public final ForgeConfigSpec.IntValue friendDays;
        public final ForgeConfigSpec.IntValue confidantHearts;
        public final ForgeConfigSpec.IntValue confidantFamiliarity;
        public final ForgeConfigSpec.IntValue confidantDays;
        public final ForgeConfigSpec.IntValue confidantTrustMargin;
        public final ForgeConfigSpec.IntValue ambientPlayerCooldownTicks;

        public final ForgeConfigSpec.DoubleValue dispositionGainMultiplier;
        public final ForgeConfigSpec.DoubleValue dispositionDecayMultiplier;
        public final ForgeConfigSpec.IntValue dispositionDailyAxisCap;
        public final ForgeConfigSpec.IntValue dispositionStaleDays;

        public final ForgeConfigSpec.IntValue maxInitiativesPerVillagerPlayerDay;
        public final ForgeConfigSpec.IntValue initiativeCooldownTicks;
        public final ForgeConfigSpec.IntValue dynamicTopicSlots;

        public final ForgeConfigSpec.IntValue episodeRetentionDays;
        public final ForgeConfigSpec.IntValue activeEpisodeCap;
        public final ForgeConfigSpec.IntValue resolvedEpisodeCap;
        public final ForgeConfigSpec.IntValue openThreadCapPerPair;
        public final ForgeConfigSpec.IntValue commitmentCapPerPair;
        public final ForgeConfigSpec.IntValue playerClaimCapPerPair;
        public final ForgeConfigSpec.IntValue socialEdgeCapPerVillager;
        public final ForgeConfigSpec.IntValue topicRecencyCapPerPair;

        public final ForgeConfigSpec.BooleanValue hideExhaustedTopics;

        // 2.0.0: Living social world settings
        public final ForgeConfigSpec.BooleanValue enableSocialJournal;
        public final ForgeConfigSpec.BooleanValue enableSocialInitiative;
        public final ForgeConfigSpec.DoubleValue invitationFrequencyMultiplier;
        public final ForgeConfigSpec.DoubleValue emotionDecayMultiplier;
        public final ForgeConfigSpec.DoubleValue memoryRetentionMultiplier;
        public final ForgeConfigSpec.BooleanValue enableNpcToNpcRelationships;
        public final ForgeConfigSpec.DoubleValue relationshipProgressionMultiplier;
        public final ForgeConfigSpec.BooleanValue enableSharedActivities;
        public final ForgeConfigSpec.BooleanValue enableRumorPropagation;
        public final ForgeConfigSpec.IntValue correspondenceDailyCap;
        public final ForgeConfigSpec.BooleanValue enableGroupConversations;
        public final ForgeConfigSpec.BooleanValue enableOffscreenSocialDevelopment;
        public final ForgeConfigSpec.IntValue socialEventBudgetPerTick;
        public final ForgeConfigSpec.BooleanValue pauseSocialClocksWhenServerEmpty;
        public final ForgeConfigSpec.BooleanValue allowBackgroundCivicAdvancement;
        public final ForgeConfigSpec.IntValue personalGraceDays;
        public final ForgeConfigSpec.IntValue backpressureDeferThresholdMicros;
        public final ForgeConfigSpec.IntValue backpressureShedThresholdMicros;

        Server(ForgeConfigSpec.Builder b) {
            b.comment("Values the server decides for everyone connected to it. Stored per world under",
                    "serverconfig/ and synchronised to clients, so hearing distance, heart budgets and",
                    "villager initiative mean the same thing on both sides of a connection.",
                    "",
                    "MIGRATING FROM 1.4.x: these keys used to live in mcaconversations-common.toml. Copy any",
                    "value you had customised into this file; the old entries are ignored and can be deleted.");

            b.push("chat");
            b.comment("How far a villager hears and how long its attention lasts. These decide whether a",
                    "villager answers at all, so the server owns them.");
            chatModeRadius = b.comment(
                    "Ambient hearing radius (blocks) for unaddressed messages - villagers this close may",
                    "answer a message that clearly matches a topic but names no one.")
                    .defineInRange("chatModeRadius", 12.0, 1.0, 64.0);
            chatModeAddressedRadius = b.comment(
                    "Radius (blocks) when the villager is named or the sticky conversation partner",
                    "('calling out' across the square). Larger than the ambient radius.")
                    .defineInRange("chatModeAddressedRadius", 24.0, 1.0, 96.0);
            chatModeStickinessTicks = b.comment(
                    "How long (game ticks) the last conversation partner stays the default target (600 = 30s).")
                    .defineInRange("chatModeStickinessTicks", 600, 0, 72000);
            chatModeGreetChance = b.comment(
                    "Chance (0-1) that a given villager greets a given player on a given day. Scaled by",
                    "personality (outgoing villagers greet more, reserved ones less); deterministic per day,",
                    "so re-entering the radius never re-rolls. 1.0 = everyone always greets.")
                    .defineInRange("chatModeGreetChance", 0.35, 0.0, 1.0);
            chatModeAttentionTicks = b.comment(
                    "How long (game ticks) a villager keeps standing with its conversation partner after the",
                    "last exchange before wandering off (600 = 30s; refreshed per exchange; 0 disables).")
                    .defineInRange("chatModeAttentionTicks", 600, 0, 72000);
            b.pop();

            b.push("conversation");
            b.comment("The heart economy. Every conversation-sourced heart change passes through these caps,",
                    "which stay active even when the disposition vector is switched off.");
            conversationHeartMultiplier = b.comment(
                    "Scale on every conversation-sourced heart change, positive and negative. 0 makes",
                    "conversation heart-neutral (the trees still play, the vector and arcs still move).")
                    .defineInRange("conversationHeartMultiplier", 1.0, 0.0, 4.0);
            conversationDailyPositiveCap = b.comment(
                    "Per-villager, per-player, per-MC-day ceiling on hearts GAINED from conversation.",
                    "Counted separately from the negative budget, so antagonising a villager can never",
                    "manufacture extra room to earn hearts back.")
                    .defineInRange("conversationDailyPositiveCap", 8, 0, 100);
            conversationDailyNegativeCap = b.comment(
                    "Per-villager, per-player, per-MC-day floor on hearts LOST to conversation (as a positive",
                    "number). Stops rage-baiting a villager to farm reconciliation content.")
                    .defineInRange("conversationDailyNegativeCap", 10, 0, 100);
            strongerNegativeOutcomes = b.comment(
                    "Double the authored negative deltas (before the caps) for players who want dismissiveness",
                    "and boundary-pushing to bite harder. Positive outcomes are unaffected.")
                    .define("strongerNegativeOutcomes", false);
            conversationSessionTimeoutTicks = b.comment(
                    "How long (game ticks) a conversation session survives without activity before it expires",
                    "and its per-conversation budget resets (1200 = 60 s). Sessions are transient and never",
                    "persist across a restart; arcs, milestones and the daily budgets do.")
                    .defineInRange("conversationSessionTimeoutTicks", 1200, 200, 24000);
            continueDistance = b.comment(
                    "How far apart (blocks) a player and a villager may be and go on talking. Measured",
                    "in three dimensions and inclusive: standing exactly this far apart is still in range.",
                    "This is the CONTINUED distance only - opening an interaction still needs MCA's own",
                    "reach, so raising this never lets anybody start a conversation from further away.",
                    "The chat frontend keeps its own hearing radii above; they are a different question.")
                    .defineInRange("continueDistance", 16.0, 1.0, 64.0);
            immediateCloseDistance = b.comment(
                    "Past this distance (blocks) the conversation ends at once, with no grace period.",
                    "Values below continueDistance are raised to it, which simply removes the grace band.")
                    .defineInRange("immediateCloseDistance", 24.0, 1.0, 128.0);
            distanceGraceTicks = b.comment(
                    "How long (game ticks) a player may stand between continueDistance and",
                    "immediateCloseDistance before the conversation ends (20 = 1 s). The window stays",
                    "readable during the grace, but no answer or topic change may run from out there,",
                    "and walking back inside clears the timer. 0 ends the conversation immediately.")
                    .defineInRange("distanceGraceTicks", 20, 0, 1200);
            guiLeaseTicks = b.comment(
                    "How long (game ticks) a dialogue window may go without saying it is still open",
                    "before the server releases the villager (100 = 5 s, several heartbeat intervals).",
                    "This is what frees a villager from a client that crashed or a window that vanished;",
                    "reading for minutes renews it continuously and never expires. 0 disables the lease,",
                    "which means only an explicit close, distance or death ever releases the villager.")
                    .defineInRange("guiLeaseTicks", 100, 0, 24000);
            holdVillagerDuringInteraction = b.comment(
                    "Hold a villager still and facing you while you are talking to them. Turning this off",
                    "only gives up the movement hold; every lifecycle rule above still applies.")
                    .define("holdVillagerDuringInteraction", true);
            attackReopenDelayTicks = b.comment(
                    "How long (game ticks) after an attack before that villager will talk again",
                    "(100 = 5 s). Ongoing danger keeps refusing regardless of this number.")
                    .defineInRange("attackReopenDelayTicks", 100, 0, 24000);
            attackedBehavior = b.comment(
                    "What a villager is free to do after an attack ends the conversation.",
                    "NATIVE_COMBAT - leave MCA's own reaction alone; a guard fights back. The default.",
                    "RETREAT       - break away from the attacker whatever the profession would do.")
                    .defineEnum("attackedBehavior", AttackedBehavior.NATIVE_COMBAT);
            interruptOnImmediateDanger = b.comment(
                    "End the conversation when the villager is in immediate danger, so they are free to",
                    "flee rather than standing in a fight to finish a sentence.")
                    .define("interruptOnImmediateDanger", true);
            b.pop();

            b.push("social");
            b.comment("How well a villager knows you. Hearts stay MCA's one visible relationship number; these",
                    "settings decide what a villager may assume about you, so a first meeting sounds like one.");
            relationshipAwareDialogue = b.comment(
                    "Let familiarity and repeated meetings, not hearts alone, decide how close a villager",
                    "treats you. Off keeps the older heart-only bands. Family roles, ruptures and the",
                    "stranger-safe greetings apply either way.")
                    .define("relationshipAwareDialogue", true);
            legacyRelationshipMigration = b.comment(
                    "In a world that existed before this mod tracked relationships in it (an upgrade from before",
                    "1.8.0, an MCA world adding this mod, or one that ran with history off), treat a villager",
                    "who already had positive hearts with you, or is family, as someone you know - once, the",
                    "first time you speak. No meeting, date or shared memory is invented. Zero-heart pairs stay",
                    "strangers, and a brand-new world never imports anything.")
                    .define("legacyRelationshipMigration", true);
            acquaintanceFamiliarity = b.comment("Familiarity needed before a villager counts you as an acquaintance.")
                    .defineInRange("acquaintanceFamiliarity", 8, 0, 100);
            acquaintanceDays = b.comment("Separate days with a real exchange needed for acquaintance.")
                    .defineInRange("acquaintanceDays", 2, 1, 365);
            friendHearts = b.comment("Hearts needed for friendship. Hearts alone are never enough.")
                    .defineInRange("friendHearts", 60, 1, 100);
            friendFamiliarity = b.comment("Familiarity needed for friendship (raised to at least the acquaintance value).")
                    .defineInRange("friendFamiliarity", 20, 0, 100);
            friendDays = b.comment("Separate days with a real exchange needed for friendship.")
                    .defineInRange("friendDays", 4, 1, 365);
            confidantHearts = b.comment("Hearts needed before a villager confides in you.")
                    .defineInRange("confidantHearts", 80, 1, 100);
            confidantFamiliarity = b.comment("Familiarity needed before a villager confides in you.")
                    .defineInRange("confidantFamiliarity", 40, 0, 100);
            confidantDays = b.comment("Separate days with a real exchange needed before a villager confides in you.")
                    .defineInRange("confidantDays", 8, 1, 365);
            confidantTrustMargin = b.comment(
                    "How far above their personality's resting trust a villager must trust you to confide.",
                    "Ignored while the disposition vector is switched off.")
                    .defineInRange("confidantTrustMargin", 10, 0, 100);
            ambientPlayerCooldownTicks = b.comment(
                    "After one villager greets you as you pass, how long (game ticks) before any other",
                    "villager may (200 = 10 s). Crossing a busy square gets a greeting, not a chorus.",
                    "Each villager still greets you at most once a day.")
                    .defineInRange("ambientPlayerCooldownTicks", 200, 0, 24000);
            b.pop();

            b.push("rpg");
            b.comment("Movement and decay of the hidden disposition vector. Whether the vector and the checks",
                    "exist at all stays in the common file; only the numbers are here.");
            dispositionGainMultiplier = b.comment("Scale on all disposition gains and losses (0 freezes the vector).")
                    .defineInRange("dispositionGainMultiplier", 1.0, 0.0, 4.0);
            dispositionDecayMultiplier = b.comment(
                    "Scale on disposition decay toward the personality baseline (0 = values never drift back).")
                    .defineInRange("dispositionDecayMultiplier", 1.0, 0.0, 4.0);
            dispositionDailyAxisCap = b.comment(
                    "Per-axis, per-MC-day cap on total disposition movement from conversations (anti-farming).")
                    .defineInRange("dispositionDailyAxisCap", 8, 1, 50);
            dispositionStaleDays = b.comment(
                    "Prune disposition records untouched for this many MC days (0 = only prune on villager death).")
                    .defineInRange("dispositionStaleDays", 0, 0, 365);
            b.pop();

            b.push("dynamic");
            b.comment("How often a villager may speak first, and how much of the hub is contextual.");
            maxInitiativesPerVillagerPlayerDay = b.comment(
                    "How many times a day one villager may open a conversation with one player unprompted.",
                    "Urgent acute-state lines and genuine episode state changes may still bypass this, but",
                    "never the short real-time cooldown. 0 disables villager initiative entirely.")
                    .defineInRange("maxInitiativesPerVillagerPlayerDay", 1, 0, 8);
            initiativeCooldownTicks = b.comment(
                    "Real-time floor (game ticks) between two unprompted lines from the same villager to the",
                    "same player, whatever the daily budget still allows (300 = 15 s). This is the backstop",
                    "that stops a villager talking at somebody standing next to them; the daily budget is",
                    "what keeps the day quiet.")
                    .defineInRange("initiativeCooldownTicks", 300, 20, 24000);
            dynamicTopicSlots = b.comment(
                    "How many context-specific entries may appear above the six fixed hub categories",
                    "(Continue..., What's on your mind?, Ask about...). 0 keeps the six fixed categories alone.")
                    .defineInRange("dynamicTopicSlots", 3, 0, 3);
            b.pop();

            b.push("topics");
            b.comment("Which catalog topics a villager still offers a player.");
            hideExhaustedTopics = b.comment(
                    "Hide a catalog topic from a villager's list once this player has discussed it with",
                    "this villager to the end: the villager answered at least one real reply inside the",
                    "topic and the player then left it through the dialogue (the leave answer, or an",
                    "answer that returns to the category). Leaving on the opening page, closing the",
                    "screen, walking away or being brushed off does not count. Tracked per player and",
                    "per villager: other villagers still offer the topic, and other players still get it",
                    "from this villager. Completion is always recorded, so switching this back on hides",
                    "topics that were finished while it was off. Topics flagged \"repeatable\" in the",
                    "conversation catalog (news, weather, check-ins and the like) are never hidden.")
                    .define("hideExhaustedTopics", true);
            b.pop();

            b.push("history");
            b.comment("Storage bounds for persistent narrative state. These may be lowered but never raised",
                    "past the hard limits the stores enforce for themselves (see HistoryCaps).");
            episodeRetentionDays = b.comment(
                    "How many in-game days a resolved episode stays available for callbacks before it is",
                    "compressed to a milestone token and pruned.")
                    .defineInRange("episodeRetentionDays", 32, 1, 365);
            activeEpisodeCap = b.comment(
                    "Most simultaneously active or blocked episodes one villager may carry. Beyond this the",
                    "lowest-salience one is abandoned; an episode a live thread references is never pruned.")
                    .defineInRange("activeEpisodeCap", 6, 1, 32);
            resolvedEpisodeCap = b.comment("Most resolved episodes one villager keeps as remembered history.")
                    .defineInRange("resolvedEpisodeCap", 24, 1, 128);
            openThreadCapPerPair = b.comment(
                    "Most open conversation threads between one villager and one player. Only the highest",
                    "priority item in each category is ever offered, so this is a storage bound, not a menu size.")
                    .defineInRange("openThreadCapPerPair", 8, 1, 32);
            commitmentCapPerPair = b.comment("Most tracked promises between one villager and one player.")
                    .defineInRange("commitmentCapPerPair", 8, 1, 32);
            playerClaimCapPerPair = b.comment(
                    "Most things a player has explicitly told one villager about themselves that are remembered.")
                    .defineInRange("playerClaimCapPerPair", 16, 1, 64);
            socialEdgeCapPerVillager = b.comment(
                    "Most explicit opinions one villager may hold about named neighbours.")
                    .defineInRange("socialEdgeCapPerVillager", 16, 1, 64);
            topicRecencyCapPerPair = b.comment(
                    "How many recent scenes, subjects and rhetorical shapes are remembered per pair for",
                    "repetition suppression.")
                    .defineInRange("topicRecencyCapPerPair", 32, 4, 128);
            b.pop();

            b.push("social20");
            b.comment("MCA: Conversations 2.0 Living Social World server-side policies and scalability budgets.");
            enableSocialJournal = b.comment("Enable Social Journal server commands and synchronization.")
                    .define("enableSocialJournal", true);
            enableSocialInitiative = b.comment("Allow NPCs to gently initiate greetings, news, and invitations when calm.")
                    .define("enableSocialInitiative", true);
            invitationFrequencyMultiplier = b.comment("Scale on NPC-issued social invitations.")
                    .defineInRange("invitationFrequencyMultiplier", 1.0, 0.0, 4.0);
            emotionDecayMultiplier = b.comment("Scale on emotional state half-life decay toward mundane contentment.")
                    .defineInRange("emotionDecayMultiplier", 1.0, 0.1, 4.0);
            memoryRetentionMultiplier = b.comment("Scale on memory retention duration before decay/consolidation.")
                    .defineInRange("memoryRetentionMultiplier", 1.0, 0.25, 4.0);
            enableNpcToNpcRelationships = b.comment("Allow staggered autonomous NPC-to-NPC social development.")
                    .define("enableNpcToNpcRelationships", true);
            relationshipProgressionMultiplier = b.comment("Scale on multidimensional relationship growth.")
                    .defineInRange("relationshipProgressionMultiplier", 1.0, 0.0, 4.0);
            enableSharedActivities = b.comment("Allow shared activities and structured social games.")
                    .define("enableSharedActivities", true);
            enableRumorPropagation = b.comment("Allow settlement-contained propagation of public news and rumors.")
                    .define("enableRumorPropagation", true);
            correspondenceDailyCap = b.comment("Maximum letters delivered per player per Minecraft day.")
                    .defineInRange("correspondenceDailyCap", 2, 0, 16);
            enableGroupConversations = b.comment("Allow bounded multi-participant conversations.")
                    .define("enableGroupConversations", true);
            enableOffscreenSocialDevelopment = b.comment("Allow lightweight offscreen correspondence and abstract progression.")
                    .define("enableOffscreenSocialDevelopment", true);
            socialEventBudgetPerTick = b.comment("Maximum queued social bus events drained per server tick.")
                    .defineInRange("socialEventBudgetPerTick", 32, 4, 256);
            pauseSocialClocksWhenServerEmpty = b.comment(
                    "Pause ambient/offscreen social clock advancement when zero players are online so idle servers never generate a disaster backlog.")
                    .define("pauseSocialClocksWhenServerEmpty", true);
            allowBackgroundCivicAdvancement = b.comment(
                    "Allow bounded civic clock progression even while the server has zero online players.")
                    .define("allowBackgroundCivicAdvancement", false);
            personalGraceDays = b.comment(
                    "Active player days of personal grace before missed social commitments trigger gentle follow-up reminders.")
                    .defineInRange("personalGraceDays", 3, 1, 30);
            backpressureDeferThresholdMicros = b.comment(
                    "Microseconds per SOCIAL_SYSTEMS pass above which non-urgent ambient rumor sweeps are deferred.")
                    .defineInRange("backpressureDeferThresholdMicros", 2500, 200, 50000);
            backpressureShedThresholdMicros = b.comment(
                    "Microseconds per SOCIAL_SYSTEMS pass above which decorative NPC social pulses are shed while preserving interactive actions and transfers.")
                    .defineInRange("backpressureShedThresholdMicros", 5000, 500, 100000);
            b.pop();
        }
    }

    public static final class Client {
        public final ForgeConfigSpec.BooleanValue numberedResponses;
        public final ForgeConfigSpec.EnumValue<DialogueMenuStyle> dialogueMenuStyle;
        public final ForgeConfigSpec.BooleanValue numericResponseShortcuts;
        public final ForgeConfigSpec.BooleanValue chatNumericShortcuts;
        public final ForgeConfigSpec.BooleanValue showResponseControlHints;
        public final ForgeConfigSpec.EnumValue<MotionMode> motionMode;
        public final ForgeConfigSpec.DoubleValue uiSoundVolume;
        public final ForgeConfigSpec.BooleanValue speakerNameAccent;
        public final ForgeConfigSpec.BooleanValue showSpeakerPortrait;
        public final ForgeConfigSpec.EnumValue<QuestionReveal> questionRevealMode;
        public final ForgeConfigSpec.IntValue deliveredHistoryEntries;
        public final ForgeConfigSpec.BooleanValue overrideTownsteadDialogueGui;
        public final ForgeConfigSpec.BooleanValue showNativeSettingsButton;
        public final ForgeConfigSpec.BooleanValue chatModeSpeech;
        // [expressions] / [signals] (1.8.3)
        public final ForgeConfigSpec.EnumValue<VillagerGestures> villagerGestures;
        public final ForgeConfigSpec.BooleanValue attentionBubbles;
        public final ForgeConfigSpec.IntValue bubbleDistance;
        public final ForgeConfigSpec.IntValue maxVisibleBubbles;
        public final ForgeConfigSpec.DoubleValue bubbleScale;
        public final ForgeConfigSpec.DoubleValue bubbleOpacity;
        public final ForgeConfigSpec.BooleanValue highContrastBubbles;
        public final ForgeConfigSpec.ConfigValue<java.util.List<? extends String>> mutedSignalCategories;
        public final ForgeConfigSpec.BooleanValue spokenLineBubbles;
        public final ForgeConfigSpec.IntValue spokenLineTicks;
        public final ForgeConfigSpec.BooleanValue bubbleAvoidCeiling;
        // 2.0.0: Cinematic camera, accessibility, and journal preferences
        public final ForgeConfigSpec.BooleanValue cinematicCameraEnabled;
        public final ForgeConfigSpec.DoubleValue cinematicFovOffset;
        public final ForgeConfigSpec.DoubleValue cinematicSmoothness;
        public final ForgeConfigSpec.BooleanValue cinematicYieldToTownstead;
        public final ForgeConfigSpec.BooleanValue cinematicHideHud;
        public final ForgeConfigSpec.BooleanValue cinematicAutoOpenDialogue;
        public final ForgeConfigSpec.BooleanValue cinematicShowPortrait;
        public final ForgeConfigSpec.BooleanValue socialJournalEnabled;
        public final ForgeConfigSpec.DoubleValue dialogueScale;
        public final ForgeConfigSpec.DoubleValue textSpeedMultiplier;
        // [emotions] (2.0.1)
        public final ForgeConfigSpec.BooleanValue emotionalDialogueEnabled;
        public final ForgeConfigSpec.BooleanValue emotionAnimationsEnabled;
        public final ForgeConfigSpec.DoubleValue emotionAnimationIntensity;
        public final ForgeConfigSpec.DoubleValue emotionAnimationDurationSeconds;
        public final ForgeConfigSpec.BooleanValue emotionTypewriterPacing;
        public final ForgeConfigSpec.BooleanValue emotionChatFormatting;
        // [heartstead] (2.0.3)
        public final ForgeConfigSpec.EnumValue<HeartsteadInteractionOwnership> heartsteadInteractionOwnership;
        public final ForgeConfigSpec.EnumValue<HeartsteadSpeechBubbleOwner> heartsteadSpeechBubbleOwner;
        public final ForgeConfigSpec.EnumValue<HeartsteadAnimationOwner> heartsteadAnimationOwner;
        public final ForgeConfigSpec.BooleanValue heartsteadSyncFacialExpressions;
        public final ForgeConfigSpec.BooleanValue heartsteadSuppressDuplicateVoices;
        public final ForgeConfigSpec.BooleanValue heartsteadShowInNeedsStrip;
        public final ForgeConfigSpec.BooleanValue heartsteadShowInInfoDrawer;
        public final ForgeConfigSpec.BooleanValue heartsteadYieldCameraToAerial;
        // [romantic_expansion] (2.0.3)
        public final ForgeConfigSpec.BooleanValue romanticExpansionYieldHudAndCamera;
        // [social_expansion] (2.0.3)
        public final ForgeConfigSpec.BooleanValue socialExpansionShowContextualAction;
        public final ForgeConfigSpec.BooleanValue socialExpansionYieldCameraToScreens;
        // [kingdoms] (2.1.0, display-only client toggles; never grant server authority)
        public final ForgeConfigSpec.BooleanValue showKingdomsCategories;
        public final ForgeConfigSpec.BooleanValue showKingdomsBadges;

        Client(ForgeConfigSpec.Builder b) {
            b.push("display");
            numberedResponses = b.comment(
                    "Legacy compatibility switch from 1.4.x/1.5.1. False always restores MCA's original",
                    "dialogue UI. New installations should normally leave this true and use",
                    "dialogueMenuStyle instead.")
                    .define("numberedResponses", true);
            dialogueMenuStyle = b.comment(
                    "Dialogue menu presentation.",
                    "CINEMATIC    - the medieval-fantasy RPG dialogue interface (default since 2.0.0):",
                    "               parchment dialogue box, category sidebar, live villager framing,",
                    "               and dynamic keybind hints.",
                    "RESPONSIVE   - the 1.5.1 MCA: Conversations responsive card.",
                    "MINIMAL      - the same menu with flat graphics.",
                    "MCA_ORIGINAL - let MCA Reborn draw and control its original dialogue menu.",
                    "An existing config file already states this key, so upgrading never changes it.")
                    .defineEnum("dialogueMenuStyle", DEFAULT_DIALOGUE_MENU_STYLE);
            numericResponseShortcuts = b.comment(
                    "Allow number keys to select visible choices while a dialogue screen owns focus.",
                    "Disabled automatically when numberedResponses is false so invisible mappings never exist.")
                    .define("numericResponseShortcuts", true);
            chatNumericShortcuts = b.comment(
                    "Let an unmodified digit select a pending chat response when the chat input is empty.")
                    .define("chatNumericShortcuts", true);
            showResponseControlHints = b.comment(
                    "Show the compact keyboard and paging hint below the response list.")
                    .define("showResponseControlHints", true);
            motionMode = b.comment(
                    "Conversation motion: FULL uses short state-driven movement, REDUCED fades the card",
                    "in and out and changes everything else immediately, and OFF changes visual state",
                    "immediately. OFF is the canonical way to disable every dialogue animation.",
                    "REDUCED is recommended, and the default for a key that is absent since 1.7.0 (it",
                    "was FULL before). An existing config file already states this key and keeps it.",
                    "This covers the effects MCA: Conversations draws; Townstead keeps its own screen,",
                    "camera work and typewriter.")
                    .defineEnum("motionMode", DEFAULT_MOTION_MODE);
            uiSoundVolume = b.comment(
                    "Volume multiplier for response focus, page and confirmation sounds. Zero disables them.")
                    .defineInRange("uiSoundVolume", 0.65D, 0.0D, 1.0D);
            speakerNameAccent = b.comment(
                    "Render an unambiguous speaking villager name in the active accent color and bold weight.")
                    .define("speakerNameAccent", true);
            showSpeakerPortrait = b.comment(
                    "Frame the speaking villager in the card header. Hidden automatically on panels",
                    "too narrow to give up the reading width, and whenever the villager is unavailable.",
                    "Shown only where the style supports it; MINIMAL intentionally omits it.")
                    .define("showSpeakerPortrait", true);
            questionRevealMode = b.comment(
                    "How the villager's line appears: OFF shows it at once, NORMAL uses a steady",
                    "typewriter cadence, and FAST reveals it over a few ticks. Ignored when",
                    "motionMode is OFF and under MCA_ORIGINAL; any input completes it immediately.")
                    .defineEnum("questionRevealMode", QuestionReveal.OFF);
            deliveredHistoryEntries = b.comment(
                    "How many delivered lines and sent responses the dialogue card's history drawer",
                    "keeps in memory. The drawer is collapsed by default, holds only what this client",
                    "actually received, is cleared on disconnect and world change, and is never written",
                    "to disk or exported. 0 disables the drawer entirely.")
                    .defineInRange("deliveredHistoryEntries", 64, 0, 256);
            overrideTownsteadDialogueGui = b.comment(
                    "Which dialogue menu interface this client uses when Townstead is installed (controls",
                    "presentation only; saved MCA: Conversations style/motion preferences and Townstead",
                    "gameplay remain intact without altering Townstead's files).",
                    "true  = MCA: Conversations dialogue menu and camera framing (default for new installs)",
                    "false = Townstead RPG dialogue screen (RpgDialogueScreen) when Townstead's own",
                    "        [dialogue] useRpgDialogue setting is enabled (falls back gracefully if disabled).",
                    "Townstead Costume NPCs and Personas always preserve their specialized interaction flow.")
                    .define("overrideTownsteadDialogueGui", true);
            showNativeSettingsButton = b.comment(
                    "Show a small, unobtrusive Conversation Settings button in the corner of MCA's native",
                    "InteractScreen while Original MCA style is active (or while no custom dialogue card",
                    "is on screen) so players can always return to Cinematic, Responsive, or Minimal",
                    "without editing config files. Even when false, the Conversation Settings keybind",
                    "and /conversations client settings remain available.")
                    .define("showNativeSettingsButton", true);
            b.pop();

            b.push("speech");
            chatModeSpeech = b.comment(
                    "Hand chat-mode villager lines (typed conversations, greetings) to MCA Reborn's own",
                    "speech, once each, exactly as MCA speaks lines in its interaction screen: silent with",
                    "the MCA Voices resource pack (it has no recordings for these lines), spoken with",
                    "MCA's online text-to-speech. Off by default. A nearby player who overhears a",
                    "public reply hears it spoken too, and each listening client sends its own request",
                    "to an online backend. Options blocks and heart feedback are never spoken.")
                    .define("chatModeSpeech", false);
            b.pop();

            b.push("expressions");
            villagerGestures = b.comment(
                    "Villager gestures on this client.",
                    "FOLLOW_MOTION - follow [display] motionMode: FULL plays them as authored, REDUCED plays a",
                    "                smaller version, OFF plays none. The default; motionMode itself is unchanged.",
                    "ON            - play them as authored whatever motionMode says.",
                    "OFF           - play none. The server is told, and stops sending them to this client.")
                    .defineEnum("villagerGestures", VillagerGestures.FOLLOW_MOTION);
            b.pop();

            b.push("signals");
            attentionBubbles = b.comment(
                    "Draw attention bubbles over villagers who have something new for you. False hides them all",
                    "and tells the server to stop sending them; the conversation menu still marks new entries.")
                    .define("attentionBubbles", true);
            bubbleDistance = b.comment(
                    "Blocks within which bubbles are drawn; they fade over the last two. The server's interest",
                    "distance and normal entity tracking limit this further.")
                    .defineInRange("bubbleDistance", 12, 4, 32);
            maxVisibleBubbles = b.comment(
                    "Most bubbles drawn at once. The villager you are looking at or talking to comes first, then",
                    "urgency and distance. 0 draws none.")
                    .defineInRange("maxVisibleBubbles", 8, 0, 16);
            bubbleScale = b.comment("Size multiplier for bubbles.")
                    .defineInRange("bubbleScale", 1.0D, 0.5D, 2.0D);
            bubbleOpacity = b.comment("Bubble opacity.")
                    .defineInRange("bubbleOpacity", 1.0D, 0.2D, 1.0D);
            highContrastBubbles = b.comment("Use the dark, high-contrast bubble frame.")
                    .define("highContrast", false);
            mutedSignalCategories = b.comment(
                    "Signal categories never drawn on this client (for example [\"news\", \"work\"]). Cosmetic:",
                    "nothing about the villager or the conversation changes. Known categories: warning, follow_up,",
                    "romance, friendship, family, gratitude, concern, food, drink, rest, temperature, quest, work,",
                    "news, general.")
                    .defineListAllowEmpty(java.util.List.of("mutedCategories"), java.util.List::of,
                            value -> value instanceof String text && text.matches("[a-z_]{1,32}"));
            spokenLineBubbles = b.comment(
                    "When true (default), show ALL MCA villager messages (MCA: Conversations, MCA Reborn,",
                    "Townstead, and other MCA add-ons) as overhead speech bubbles and keep them out of",
                    "the chat log. Interactive Chat Mode options, player chat, and system notices remain",
                    "in chat; dialogue GUI lines stay on screen without duplicating to chat. Set false to",
                    "restore traditional chat messages.")
                    .define("spokenLineBubbles", true);
            spokenLineTicks = b.comment(
                    "Base duration a spoken-line bubble stays, in client ticks (20 = one second).",
                    "Longer messages automatically extend up to +360 ticks (+18s) for comfortable reading.")
                    .defineInRange("spokenLineTicks", 240, 40, 1200);
            bubbleAvoidCeiling = b.comment(
                    "Automatically detect when blocks or overhangs above a villager obscure their overhead",
                    "speech or attention bubble, and shift the bubble off to the villager's clearest side",
                    "for readability indoors and under low roofs.")
                    .define("bubbleAvoidCeiling", true);
            b.pop();

            b.push("camera");
            cinematicCameraEnabled = b.comment(
                    "Enable smooth over-the-shoulder/speaker cinematic camera framing in CINEMATIC dialogue mode.",
                    "Automatically respects MotionMode.OFF, yields to Townstead screens, and pulls in on walls.")
                    .define("cinematicCameraEnabled", true);
            cinematicFovOffset = b.comment("Subtle FOV delta applied while cinematic framing is active.")
                    .defineInRange("cinematicFovOffset", -10.0D, -25.0D, 0.0D);
            cinematicSmoothness = b.comment("Camera interpolation smoothing factor per frame.")
                    .defineInRange("cinematicSmoothness", 0.18D, 0.05D, 1.0D);
            cinematicYieldToTownstead = b.comment("Yield cinematic camera control whenever Townstead draws its own screen.")
                    .define("cinematicYieldToTownstead", true);
            cinematicHideHud = b.comment("Hide crosshair and distracting HUD bars while the CINEMATIC dialogue interface is open.")
                    .define("cinematicHideHud", true);
            cinematicAutoOpenDialogue = b.comment("Automatically open the villager's conversation choices when entering CINEMATIC mode.")
                    .define("cinematicAutoOpenDialogue", true);
            cinematicShowPortrait = b.comment("Show the live villager bust portrait beside the speaker nameplate in CINEMATIC mode.")
                    .define("cinematicShowPortrait", true);
            b.pop();

            b.push("accessibility");
            dialogueScale = b.comment("Scale multiplier for conversation overlays where adjustable.")
                    .defineInRange("dialogueScale", 1.0D, 0.75D, 1.5D);
            textSpeedMultiplier = b.comment("Multiplier for question text reveal speed when reveal mode is enabled.")
                    .defineInRange("textSpeedMultiplier", 1.0D, 0.5D, 3.0D);
            b.pop();

            b.push("journal");
            socialJournalEnabled = b.comment("Allow opening the restrained player social journal (default key J).")
                    .define("socialJournalEnabled", true);
            b.pop();

            b.push("emotions");
            emotionalDialogueEnabled = b.comment(
                    "Interpret inline emotion tags (such as <happy>, <sad>, <nervous>) and render",
                    "restrained fantasy-RPG colors and typography. Raw markup is always stripped",
                    "from player-facing dialogue even when disabled.")
                    .define("emotionalDialogueEnabled", true);
            emotionAnimationsEnabled = b.comment(
                    "Enable subtle per-glyph emotional text animations inside dialogue screens and",
                    "FULL-motion spoken-line bubbles. Automatically disabled when motionMode is OFF.")
                    .define("emotionAnimationsEnabled", true);
            emotionAnimationIntensity = b.comment(
                    "Multiplier for glyph displacement and pulse amplitude (0.0 = static, 1.0 = default).")
                    .defineInRange("emotionAnimationIntensity", 1.0D, 0.0D, 1.5D);
            emotionAnimationDurationSeconds = b.comment(
                    "Maximum seconds an ongoing emotion animation plays per line before settling",
                    "smoothly to rest (0.0 = continuous while the line stays open; REDUCED motion caps at 2.5s).")
                    .defineInRange("emotionAnimationDurationSeconds", 6.0D, 0.0D, 60.0D);
            emotionTypewriterPacing = b.comment(
                    "Modulate question reveal speed with emotion cadence, punctuation pauses, and",
                    "deterministic variance when questionRevealMode is NORMAL or FAST.")
                    .define("emotionTypewriterPacing", true);
            emotionChatFormatting = b.comment(
                    "Apply static restrained emotion formatting to villager lines in chat, proximity",
                    "chat, and spoken-line bubbles when emotionalDialogueEnabled is true.")
                    .define("emotionChatFormatting", true);
            b.pop();

            b.push("heartstead");
            heartsteadInteractionOwnership = b.comment(
                    "Controls dialogue UI ownership when Heartstead is installed:",
                    "  UNIFIED_CONVERSATIONS    - Default: Conversations owns the dialogue screen & embeds Heartstead actions/quests/RPG.",
                    "  HEARTSTEAD_NATIVE        - Yield dialogue UI to Heartstead's bottom box, radial menu, and info sheet.",
                    "  SEPARATE_MENUS           - Default to Conversations UI with an in-screen toggle to view Heartstead's native UI.",
                    "  COMPAT_NO_UI_REPLACEMENT - Suppress conflicting Heartstead/Conversations overlays without custom UI embedding.")
                    .defineEnum("interactionOwnership", HeartsteadInteractionOwnership.UNIFIED_CONVERSATIONS);
            heartsteadSpeechBubbleOwner = b.comment(
                    "Controls overhead villager speech bubble ownership when both mods are installed:",
                    "  CONVERSATIONS   - Conversations renders spoken lines cleanly (suppressing duplicate Heartstead speech bubbles).",
                    "  HEARTSTEAD      - Heartstead renders spoken bubbles.",
                    "  COEXIST_STACKED - Allow both and offset Conversations bubbles above active Heartstead bubbles.")
                    .defineEnum("speechBubbleOwner", HeartsteadSpeechBubbleOwner.CONVERSATIONS);
            heartsteadAnimationOwner = b.comment(
                    "Controls body animation priority between Conversations expressions and Heartstead Animator:",
                    "  COORDINATED            - Heartstead active gestures/work win; Conversations poses apply during calm speech.",
                    "  HEARTSTEAD_PRIORITY    - Always prefer Heartstead body animations.",
                    "  CONVERSATIONS_PRIORITY - Prefer Conversations expressions over non-combat Heartstead idles.")
                    .defineEnum("animationOwner", HeartsteadAnimationOwner.COORDINATED);
            heartsteadSyncFacialExpressions = b.comment(
                    "Mirror Conversations emotions and speaking lip-sync into Heartstead's villager face textures.")
                    .define("syncFacialExpressions", true);
            heartsteadSuppressDuplicateVoices = b.comment(
                    "Suppress Heartstead's duplicate MCA villager voice triggers when Conversations/MCA speech already handles the line.")
                    .define("suppressDuplicateVoices", true);
            heartsteadShowInNeedsStrip = b.comment(
                    "Show Heartstead Social/Fun/Comfort indicators inside the CINEMATIC Ambient Needs Strip.")
                    .define("showInNeedsStrip", true);
            heartsteadShowInInfoDrawer = b.comment(
                    "Show Heartstead needs, moodlets, skills, tastes, venue/pet/settlement status, and RPG info in the CINEMATIC Info Drawer.")
                    .define("showInInfoDrawer", true);
            heartsteadYieldCameraToAerial = b.comment(
                    "Automatically yield Conversations cinematic camera framing when Heartstead's Sims-style Aerial View or gesture camera is active.")
                    .define("yieldCameraToAerial", true);
            b.pop();

            b.push("romantic_expansion");
            romanticExpansionYieldHudAndCamera = b.comment(
                    "Yield Conversations cinematic camera, pose, and focus cleanly while a Romantic Expansion",
                    "proposal, bouquet, love letter, shared umbrella request, carry request, or marriage screen is active.")
                    .define("yieldHudAndCamera", true);
            b.pop();

            b.push("social_expansion");
            socialExpansionShowContextualAction = b.comment(
                    "Show one contextual header action in CINEMATIC dialogue to open the villager's native",
                    "Social Expansion contact interface when holding a valid social device.")
                    .define("showContextualAction", true);
            socialExpansionYieldCameraToScreens = b.comment(
                    "Yield Conversations cinematic camera and focus cleanly whenever a Social Expansion screen is open.")
                    .define("yieldCameraToScreens", true);
            b.pop();

            b.push("kingdoms");
            showKingdomsCategories = b.comment(
                    "Display contextual MCA: Kingdoms 0.6+ governance tabs (Local Affairs, Politics, Diplomacy,",
                    "Treasury, Justice, Defence) inside villager dialogue when applicable. Display-only; server",
                    "permissions and eligibility are always enforced by MCA: Kingdoms.")
                    .define("showKingdomsCategories", true);
            showKingdomsBadges = b.comment(
                    "Display unread/status badges on contextual MCA: Kingdoms governance tabs and options.")
                    .define("showKingdomsBadges", true);
            b.pop();
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Expressions and attention (1.8.3). Same never-throw contract as every accessor above.
    // ---------------------------------------------------------------------------------------------

    /** Client-side gesture preference. */
    public enum VillagerGestures {
        FOLLOW_MOTION, ON, OFF
    }

    private static <T> T read(java.util.function.Supplier<T> value, T fallback) {
        try {
            T current = value.get();
            return current == null ? fallback : current;
        } catch (Throwable t) {
            return fallback;
        }
    }

    public static boolean expressionsEnabled() {
        return read(COMMON.expressionsEnabled::get, true);
    }

    public static dev.otectus.mcaconversations.expression.ExpressionPolicy.Backend expressionBackend() {
        if (!expressionsEnabled()) {
            return dev.otectus.mcaconversations.expression.ExpressionPolicy.Backend.NONE;
        }
        return read(COMMON.expressionBackend::get, dev.otectus.mcaconversations.expression.ExpressionPolicy.Backend.NATIVE);
    }

    /**
     * Whether reply, greeting and farewell gestures play, resolving FOLLOW_LEGACY_SWITCH against the
     * stored {@code [townstead] reactionsEnabled} value (not Townstead's presence): an administrator's
     * explicit "no reactions" carries over to the new gestures until they choose otherwise.
     */
    public static boolean outcomeExpressionsOn() {
        if (!expressionsEnabled()) {
            return false;
        }
        return switch (read(COMMON.outcomeExpressions::get,
                dev.otectus.mcaconversations.expression.ExpressionPolicy.OutcomeExpressions.FOLLOW_LEGACY_SWITCH)) {
            case ON -> true;
            case OFF -> false;
            case FOLLOW_LEGACY_SWITCH -> read(COMMON.townsteadReactionsEnabled::get, true);
        };
    }

    public static dev.otectus.mcaconversations.expression.ExpressionPolicy.Intensity expressionIntensity() {
        return read(COMMON.expressionIntensity::get,
                dev.otectus.mcaconversations.expression.ExpressionPolicy.Intensity.RESTRAINED);
    }

    public static boolean ambientExpressionsEnabled() {
        return read(COMMON.ambientExpressions::get, true);
    }

    public static dev.otectus.mcaconversations.expression.ExpressionCooldowns.Limits expressionLimits() {
        var defaults = dev.otectus.mcaconversations.expression.ExpressionCooldowns.Limits.DEFAULTS;
        return new dev.otectus.mcaconversations.expression.ExpressionCooldowns.Limits(
                read(COMMON.directedExpressionCooldownTicks::get, defaults.directedTicks()),
                read(COMMON.ambientExpressionCooldownTicks::get, defaults.ambientTicks()),
                read(COMMON.invitationCooldownTicks::get, defaults.invitationTicks()),
                read(COMMON.ambientExpressionBudget::get, defaults.ambientBudget()),
                defaults.ambientWindowTicks());
    }

    public static boolean expressionDebug() {
        return read(COMMON.expressionDebug::get, false);
    }

    /** {@code [expressions] playerEmoteResponses}: off whenever unreadable, like the default. */
    public static boolean playerEmoteResponses() {
        return read(COMMON.playerEmoteResponses::get, false);
    }

    public static int playerEmoteRadius() {
        return read(COMMON.playerEmoteRadius::get, 8);
    }

    public static int playerEmoteCooldownTicks() {
        return read(COMMON.playerEmoteCooldownTicks::get, 100);
    }

    public static boolean attentionEnabled() {
        return read(COMMON.attentionEnabled::get, true);
    }

    public static int attentionInterestDistance() {
        return read(COMMON.attentionInterestDistance::get, 16);
    }

    public static int attentionSnoozeTicks() {
        return read(COMMON.attentionSnoozeTicks::get, 6000);
    }

    public static boolean attentionReminders() {
        return read(COMMON.attentionReminders::get, false);
    }

    public static boolean attentionInvitations() {
        return read(COMMON.attentionInvitations::get, true);
    }

    public static boolean attentionDebug() {
        return read(COMMON.attentionDebug::get, false);
    }

    /** {@code [display] motionMode} as this client has it; REDUCED when unreadable. */
    public static MotionMode motionMode() {
        return read(CLIENT.motionMode::get, DEFAULT_MOTION_MODE);
    }

    /**
     * How strongly this client plays villager gestures: 1 as authored, a smaller value for reduced
     * motion, 0 for none. FOLLOW_MOTION maps REDUCED to 0.7 and OFF to 0, so the existing reduced
     * default never silently becomes full motion.
     */
    public static float gestureAmplitude() {
        return switch (read(CLIENT.villagerGestures::get, VillagerGestures.FOLLOW_MOTION)) {
            case ON -> 1.0F;
            case OFF -> 0.0F;
            case FOLLOW_MOTION -> switch (motionMode()) {
                case FULL -> 1.0F;
                case REDUCED -> 0.7F;
                case OFF -> 0.0F;
            };
        };
    }

    public static boolean attentionBubbles() {
        return read(CLIENT.attentionBubbles::get, true);
    }

    public static int bubbleDistance() {
        return read(CLIENT.bubbleDistance::get, 12);
    }

    public static int maxVisibleBubbles() {
        return read(CLIENT.maxVisibleBubbles::get, 8);
    }

    public static double bubbleScale() {
        return read(CLIENT.bubbleScale::get, 1.0D);
    }

    public static double bubbleOpacity() {
        return read(CLIENT.bubbleOpacity::get, 1.0D);
    }

    public static boolean highContrastBubbles() {
        return read(CLIENT.highContrastBubbles::get, false);
    }

    public static java.util.Set<String> mutedSignalCategories() {
        java.util.List<? extends String> raw = read(CLIENT.mutedSignalCategories::get, java.util.List.of());
        return java.util.Set.copyOf(raw);
    }

    /** {@code [signals] spokenLineBubbles}: on whenever unreadable, like the default. */
    public static boolean spokenLineBubbles() {
        return read(CLIENT.spokenLineBubbles::get, true);
    }

    /** {@code [chat] chatModeMessageFormat} as configured; {@code "%1$s: %2$s"} when unreadable. */
    public static String chatModeMessageFormat() {
        return read(COMMON.chatModeMessageFormat::get, "%1$s: %2$s");
    }

    public static int spokenLineTicks() {
        return read(CLIENT.spokenLineTicks::get, 240);
    }

    /** {@code [signals] bubbleAvoidCeiling}: true whenever the client spec cannot be read. */
    public static boolean bubbleAvoidCeiling() {
        return read(CLIENT.bubbleAvoidCeiling::get, true);
    }

    /** {@code [display] overrideTownsteadDialogueGui}; true whenever the client spec cannot be read. */
    public static boolean overrideTownsteadDialogueGui() {
        return read(CLIENT.overrideTownsteadDialogueGui::get, true);
    }

    /** {@code [display] showNativeSettingsButton}; true whenever the client spec cannot be read. */
    public static boolean showNativeSettingsButton() {
        return read(CLIENT.showNativeSettingsButton::get, true);
    }

    /** {@code [speech] chatModeSpeech}; false whenever the client spec cannot be read. */
    public static boolean chatModeSpeech() {
        try {
            return CLIENT.chatModeSpeech.get();
        } catch (Throwable notLoaded) {
            return false;
        }
    }

    // --- 2.0.0 Client & Server never-throw accessors -----------------------------------------------

    public static boolean cinematicCameraEnabled() {
        return read(CLIENT.cinematicCameraEnabled::get, true);
    }

    public static double cinematicFovOffset() {
        return read(CLIENT.cinematicFovOffset::get, -10.0D);
    }

    public static double cinematicSmoothness() {
        return read(CLIENT.cinematicSmoothness::get, 0.18D);
    }

    public static boolean cinematicYieldToTownstead() {
        return read(CLIENT.cinematicYieldToTownstead::get, true);
    }

    public static boolean cinematicHideHud() {
        return read(CLIENT.cinematicHideHud::get, true);
    }

    public static boolean cinematicAutoOpenDialogue() {
        return read(CLIENT.cinematicAutoOpenDialogue::get, true);
    }

    public static boolean cinematicShowPortrait() {
        return read(CLIENT.cinematicShowPortrait::get, true);
    }

    public static double dialogueScale() {
        return read(CLIENT.dialogueScale::get, 1.0D);
    }

    public static double textSpeedMultiplier() {
        return read(CLIENT.textSpeedMultiplier::get, 1.0D);
    }

    public static boolean socialJournalEnabled() {
        return read(CLIENT.socialJournalEnabled::get, true);
    }

    public static boolean emotionalDialogueEnabled() {
        return read(CLIENT.emotionalDialogueEnabled::get, true);
    }

    public static boolean emotionAnimationsEnabled() {
        return read(CLIENT.emotionAnimationsEnabled::get, true);
    }

    public static boolean showKingdomsCategories() {
        return read(CLIENT.showKingdomsCategories::get, true);
    }

    public static boolean showKingdomsBadges() {
        return read(CLIENT.showKingdomsBadges::get, true);
    }

    public static double emotionAnimationIntensity() {
        return read(CLIENT.emotionAnimationIntensity::get, 1.0D);
    }

    public static double emotionAnimationDurationSeconds() {
        return read(CLIENT.emotionAnimationDurationSeconds::get, 6.0D);
    }

    public static boolean emotionTypewriterPacing() {
        return read(CLIENT.emotionTypewriterPacing::get, true);
    }

    public static boolean emotionChatFormatting() {
        return read(CLIENT.emotionChatFormatting::get, true);
    }

    public static boolean enableSocialJournal() {
        return serverBool(SERVER.enableSocialJournal, true);
    }

    public static boolean enableSocialInitiative() {
        return serverBool(SERVER.enableSocialInitiative, true);
    }

    public static double invitationFrequencyMultiplier() {
        return serverDouble(SERVER.invitationFrequencyMultiplier, 1.0D);
    }

    public static double emotionDecayMultiplier() {
        return serverDouble(SERVER.emotionDecayMultiplier, 1.0D);
    }

    public static double memoryRetentionMultiplier() {
        return serverDouble(SERVER.memoryRetentionMultiplier, 1.0D);
    }

    public static boolean enableNpcToNpcRelationships() {
        return serverBool(SERVER.enableNpcToNpcRelationships, true);
    }

    public static double relationshipProgressionMultiplier() {
        return serverDouble(SERVER.relationshipProgressionMultiplier, 1.0D);
    }

    public static boolean enableSharedActivities() {
        return serverBool(SERVER.enableSharedActivities, true);
    }

    public static boolean enableRumorPropagation() {
        return serverBool(SERVER.enableRumorPropagation, true);
    }

    public static int correspondenceDailyCap() {
        return serverInt(SERVER.correspondenceDailyCap, 2);
    }

    public static boolean enableGroupConversations() {
        return serverBool(SERVER.enableGroupConversations, true);
    }

    public static boolean enableOffscreenSocialDevelopment() {
        return serverBool(SERVER.enableOffscreenSocialDevelopment, true);
    }

    public static int socialEventBudgetPerTick() {
        return serverInt(SERVER.socialEventBudgetPerTick, 32);
    }

    public static boolean pauseSocialClocksWhenServerEmpty() {
        return serverBool(SERVER.pauseSocialClocksWhenServerEmpty, true);
    }

    public static boolean allowBackgroundCivicAdvancement() {
        return serverBool(SERVER.allowBackgroundCivicAdvancement, false);
    }

    public static int personalGraceDays() {
        return serverInt(SERVER.personalGraceDays, 3);
    }

    public static int backpressureDeferThresholdMicros() {
        return serverInt(SERVER.backpressureDeferThresholdMicros, 2500);
    }

    public static int backpressureShedThresholdMicros() {
        return serverInt(SERVER.backpressureShedThresholdMicros, 5000);
    }

    public static boolean mobCompatEnabled() {
        return read(COMMON.mobCompatEnabled::get, true);
    }

    public static boolean mobCompatVoicesEnabled() {
        return mobCompatEnabled() && read(COMMON.mobCompatSpeciesVoices::get, true);
    }

    public static boolean mobCompatMannerismsEnabled() {
        return mobCompatEnabled() && read(COMMON.mobCompatSpeciesMannerisms::get, true);
    }

    public static boolean mobCompatTopicsEnabled() {
        return mobCompatEnabled() && read(COMMON.mobCompatSpeciesTopics::get, true);
    }

    public static boolean mobCompatBehaviorEnabled() {
        return mobCompatEnabled() && read(COMMON.mobCompatSpeciesBehavior::get, true);
    }

    public static boolean mobCompatRootGreetingsEnabled() {
        return mobCompatEnabled() && read(COMMON.mobCompatRootGreetings::get, true);
    }

    public static boolean mobCompatSurrenderDialogueEnabled() {
        return mobCompatEnabled() && read(COMMON.mobCompatSurrenderDialogue::get, true);
    }

    public static boolean mobCompatSurrenderGossipEnabled() {
        return mobCompatEnabled() && read(COMMON.mobCompatSurrenderGossip::get, true);
    }

    public static boolean mobCompatSurrenderMemoriesEnabled() {
        return mobCompatEnabled() && read(COMMON.mobCompatSurrenderMemories::get, true);
    }

    public static boolean mobCompatFantasyFactionsTopics() {
        return mobCompatTopicsEnabled() && read(COMMON.mobCompatFantasyFactionsTopics::get, true);
    }

    public static boolean mobCompatMillagerTopics() {
        return mobCompatTopicsEnabled() && read(COMMON.mobCompatMillagerTopics::get, true);
    }

    public static boolean mobCompatFantasyFactionsVoices() {
        return mobCompatVoicesEnabled() && read(COMMON.mobCompatFantasyFactionsVoices::get, true);
    }

    public static boolean mobCompatMillagerVoices() {
        return mobCompatVoicesEnabled() && read(COMMON.mobCompatMillagerVoices::get, true);
    }

    public static java.util.Set<String> mobCompatExcludedActorTypes() {
        java.util.List<? extends String> raw = read(COMMON.mobCompatExcludedActorTypes::get, java.util.List.of());
        if (raw == null || raw.isEmpty()) {
            return java.util.Set.of();
        }
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        for (String item : raw) {
            if (item != null && !item.isBlank()) {
                out.add(item.trim().toLowerCase(java.util.Locale.ROOT));
            }
        }
        return java.util.Set.copyOf(out);
    }

    // --- Heartstead (2.0.3) never-throw accessors ------------------------------------------------

    public static boolean heartsteadEnabled() {
        return read(COMMON.heartsteadEnabled::get, true);
    }

    public static boolean heartsteadNeedsSync() {
        return heartsteadEnabled() && read(COMMON.heartsteadNeedsSync::get, true);
    }

    public static boolean heartsteadMoodWriteback() {
        return heartsteadEnabled() && read(COMMON.heartsteadMoodWriteback::get, true);
    }

    public static boolean heartsteadPersonalityFacets() {
        return heartsteadEnabled() && read(COMMON.heartsteadPersonalityFacets::get, true);
    }

    public static boolean heartsteadRelationshipSync() {
        return heartsteadEnabled() && read(COMMON.heartsteadRelationshipSync::get, true);
    }

    public static boolean heartsteadMemoryIngest() {
        return heartsteadEnabled() && read(COMMON.heartsteadMemoryIngest::get, true);
    }

    public static boolean heartsteadScheduleAwareness() {
        return heartsteadEnabled() && read(COMMON.heartsteadScheduleAwareness::get, true);
    }

    public static boolean heartsteadActivitiesAndInvitations() {
        return heartsteadEnabled() && read(COMMON.heartsteadActivitiesAndInvitations::get, true);
    }

    public static boolean heartsteadNpcGroupCoordination() {
        return heartsteadEnabled() && read(COMMON.heartsteadNpcGroupCoordination::get, true);
    }

    public static boolean heartsteadBusinessesEnabled() {
        return heartsteadEnabled() && read(COMMON.heartsteadBusinessesEnabled::get, true);
    }

    public static boolean heartsteadPetsZooEnabled() {
        return heartsteadEnabled() && read(COMMON.heartsteadPetsZooEnabled::get, true);
    }

    public static boolean heartsteadSettlementsEnabled() {
        return heartsteadEnabled() && read(COMMON.heartsteadSettlementsEnabled::get, true);
    }

    public static boolean heartsteadQuestsEnabled() {
        return heartsteadEnabled() && read(COMMON.heartsteadQuestsEnabled::get, true);
    }

    public static boolean heartsteadRpgEnabled() {
        return heartsteadEnabled() && read(COMMON.heartsteadRpgEnabled::get, true);
    }

    public static boolean heartsteadChatDeduplication() {
        return heartsteadEnabled() && read(COMMON.heartsteadChatDeduplication::get, true);
    }

    public static boolean heartsteadGiftDeduplication() {
        return heartsteadEnabled() && read(COMMON.heartsteadGiftDeduplication::get, true);
    }

    public static HeartsteadTownsteadPolicy heartsteadTownsteadPolicy() {
        return read(COMMON.heartsteadTownsteadPolicy::get, HeartsteadTownsteadPolicy.AUTO);
    }

    public static int heartsteadSweepBatchSize() {
        return read(COMMON.heartsteadSweepBatchSize::get, 16);
    }

    public static int heartsteadActionCooldownTicks() {
        return read(COMMON.heartsteadActionCooldownTicks::get, 2400);
    }

    public static int heartsteadMoodletCooldownTicks() {
        return read(COMMON.heartsteadMoodletCooldownTicks::get, 2400);
    }

    public static double heartsteadAutonomousFrequencyScale() {
        return read(COMMON.heartsteadAutonomousFrequencyScale::get, 1.0D);
    }

    public static boolean heartsteadDebugLogging() {
        return read(COMMON.heartsteadDebugLogging::get, false);
    }

    public static HeartsteadInteractionOwnership heartsteadInteractionOwnership() {
        return read(CLIENT.heartsteadInteractionOwnership::get,
                HeartsteadInteractionOwnership.UNIFIED_CONVERSATIONS);
    }

    public static HeartsteadSpeechBubbleOwner heartsteadSpeechBubbleOwner() {
        return read(CLIENT.heartsteadSpeechBubbleOwner::get, HeartsteadSpeechBubbleOwner.CONVERSATIONS);
    }

    public static HeartsteadAnimationOwner heartsteadAnimationOwner() {
        return read(CLIENT.heartsteadAnimationOwner::get, HeartsteadAnimationOwner.COORDINATED);
    }

    public static boolean heartsteadSyncFacialExpressions() {
        return read(CLIENT.heartsteadSyncFacialExpressions::get, true);
    }

    public static boolean heartsteadSuppressDuplicateVoices() {
        return read(CLIENT.heartsteadSuppressDuplicateVoices::get, true);
    }

    public static boolean heartsteadShowInNeedsStrip() {
        return read(CLIENT.heartsteadShowInNeedsStrip::get, true);
    }

    public static boolean heartsteadShowInInfoDrawer() {
        return read(CLIENT.heartsteadShowInInfoDrawer::get, true);
    }

    public static boolean heartsteadYieldCameraToAerial() {
        return read(CLIENT.heartsteadYieldCameraToAerial::get, true);
    }

    public static boolean vampirismEnabled() {
        return read(COMMON.vampirismEnabled::get, true);
    }

    public static boolean vampirismTopicsEnabled() {
        return vampirismEnabled() && read(COMMON.vampirismTopicsEnabled::get, true);
    }

    public static boolean vampirismNativeNpcDialogueEnabled() {
        return vampirismEnabled() && read(COMMON.vampirismNativeNpcDialogueEnabled::get, true);
    }

    public static boolean vampirismDebugLogging() {
        return read(COMMON.vampirismDebugLogging::get, false);
    }

    public static boolean werewolvesEnabled() {
        return read(COMMON.werewolvesEnabled::get, true);
    }

    public static boolean werewolvesTopicsEnabled() {
        return werewolvesEnabled() && read(COMMON.werewolvesTopicsEnabled::get, true);
    }

    public static boolean werewolvesNativeNpcDialogueEnabled() {
        return werewolvesEnabled() && read(COMMON.werewolvesNativeNpcDialogueEnabled::get, true);
    }

    public static boolean werewolvesDebugLogging() {
        return read(COMMON.werewolvesDebugLogging::get, false);
    }

    // --- MCA: Romantic Expansion (2.0.3) never-throw accessors -----------------------------------

    public static boolean romanticExpansionEnabled() {
        return read(COMMON.romanticExpansionEnabled::get, true);
    }

    public static boolean romanticExpansionDialogueTopics() {
        return romanticExpansionEnabled() && read(COMMON.romanticExpansionDialogueTopics::get, true);
    }

    public static boolean romanticExpansionConfidantMemory() {
        return romanticExpansionEnabled() && read(COMMON.romanticExpansionConfidantMemory::get, true);
    }

    public static boolean romanticExpansionQuietDuringPairedActivity() {
        return romanticExpansionEnabled() && read(COMMON.romanticExpansionQuietDuringPairedActivity::get, true);
    }

    public static boolean romanticExpansionDebugLogging() {
        return read(COMMON.romanticExpansionDebugLogging::get, false);
    }

    public static boolean romanticExpansionYieldHudAndCamera() {
        return read(CLIENT.romanticExpansionYieldHudAndCamera::get, true);
    }

    // --- MCA Social Expansion (2.0.3) never-throw accessors -------------------------------------

    public static boolean socialExpansionEnabled() {
        return read(COMMON.socialExpansionEnabled::get, true);
    }

    public static boolean socialExpansionDialogueContinuity() {
        return socialExpansionEnabled() && read(COMMON.socialExpansionDialogueContinuity::get, true);
    }

    public static boolean socialExpansionConflictIntegration() {
        return socialExpansionEnabled() && read(COMMON.socialExpansionConflictIntegration::get, true);
    }

    public static boolean socialExpansionContextualContactRoute() {
        return socialExpansionEnabled() && read(COMMON.socialExpansionContextualContactRoute::get, true);
    }

    public static int socialExpansionSyncIntervalTicks() {
        return read(COMMON.socialExpansionSyncIntervalTicks::get, 40);
    }

    public static boolean socialExpansionDebugLogging() {
        return read(COMMON.socialExpansionDebugLogging::get, false);
    }

    public static boolean socialExpansionShowContextualAction() {
        return read(CLIENT.socialExpansionShowContextualAction::get, true);
    }

    public static boolean socialExpansionYieldCameraToScreens() {
        return read(CLIENT.socialExpansionYieldCameraToScreens::get, true);
    }
}
