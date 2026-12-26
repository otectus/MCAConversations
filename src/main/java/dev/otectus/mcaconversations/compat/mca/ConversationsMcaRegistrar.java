package dev.otectus.mcaconversations.compat.mca;

import dev.otectus.mcaconversations.conversation.ConversationSession;
import dev.otectus.mcaconversations.compat.mca.McaHandles;
import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.FeatureId;
import dev.otectus.mcaconversations.check.CheckContextFactory;
import dev.otectus.mcaconversations.check.CheckDefinition;
import dev.otectus.mcaconversations.check.CheckResolver;
import dev.otectus.mcaconversations.check.CheckTier;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.CivicBridge;
import dev.otectus.mcaconversations.compat.QuestsBridge;
import dev.otectus.mcaconversations.conversation.ConversationCatalogLoader;
import dev.otectus.mcaconversations.conversation.ConversationSessions;
import dev.otectus.mcaconversations.conversation.SessionQuery;
import dev.otectus.mcaconversations.progress.BudgetQuery;
import dev.otectus.mcaconversations.conversation.DepthClass;
import dev.otectus.mcaconversations.conversation.BeatContract;
import dev.otectus.mcaconversations.conversation.BeatContractLoader;
import dev.otectus.mcaconversations.conversation.OutcomeFamily;
import dev.otectus.mcaconversations.conversation.RelationshipQuery;
import dev.otectus.mcaconversations.conversation.Relationships;
import dev.otectus.mcaconversations.conversation.SessionDirective;
import dev.otectus.mcaconversations.conversation.TopicEntry;
import dev.otectus.mcaconversations.progress.Affection;
import dev.otectus.mcaconversations.progress.BudgetQuery;
import dev.otectus.mcaconversations.progress.AffectionApply;
import dev.otectus.mcaconversations.progress.Progress;
import dev.otectus.mcaconversations.progress.ProgressApply;
import dev.otectus.mcaconversations.progress.ProgressQuery;
import dev.otectus.mcaconversations.disposition.DispositionApply;
import dev.otectus.mcaconversations.disposition.DispositionAxis;
import dev.otectus.mcaconversations.disposition.DispositionQuery;
import dev.otectus.mcaconversations.disposition.Dispositions;
import dev.otectus.mcaconversations.compat.quests.QuestConditionQuery;
import dev.otectus.mcaconversations.compat.quests.QuestOpenDirective;
import dev.otectus.mcaconversations.gossip.GossipConditionLogic;
import dev.otectus.mcaconversations.gossip.GossipQuery;
import dev.otectus.mcaconversations.gossip.GossipSayDirective;
import dev.otectus.mcaconversations.personality.PersonalityQuery;
import dev.otectus.mcaconversations.season.SeasonContext;
import dev.otectus.mcaconversations.state.MemoryIds;
import dev.otectus.mcaconversations.template.ConversationsSay;
import dev.otectus.mcaconversations.template.SayDirective;
import dev.otectus.mcaconversations.template.WorldContext;
import dev.otectus.mcaconversations.util.SafeParse;
import dev.otectus.mcaconversations.world.WorldQuery;
import net.minecraft.network.chat.Component;

/**
 * Registers this mod's dialogue conditions and actions into MCA's public static registries.
 * Only ever called through {@link dev.otectus.mcaconversations.compat.McaBridge#tryRegister()} (the
 * classloading gate). Lambdas implementing MCA functional interfaces are confined to this package.
 *
 * <p>Every adapter body is wrapped in {@code try/catch (Throwable)} returning a safe default so a
 * runtime failure can never break MCA's dialogue selection loop. Every <b>parser</b> is wrapped in
 * {@link SafeParse#orNull} because MCA's {@code Dialogues} loader has no error containment — a
 * throwing parser aborts the whole datapack reload and crashes world creation; malformed JSON
 * instead parses to null and the adapter degrades to a no-op action / never-matching condition.
 *
 * <p>Registered vocabulary (see DATAPACK.md):
 * <ul>
 *   <li>condition {@code conversations_enabled: "<feature>"} → 1 when the config feature is on</li>
 *   <li>condition {@code conversations_disabled: "<feature>"} → 1 when off (use with a large negative
 *       {@code chance} to sink a result when a feature is disabled)</li>
 *   <li>condition {@code conversations_gossip: {types?, max_age?}} → 1 when the villager has untold
 *       gossip for this player</li>
 *   <li>action {@code conversations_record: {id, var?, time?}} → writes a LongTermMemory flag (a second
 *       {@code remember} for results that need two)</li>
 *   <li>action {@code conversations_say: {phrase, vars?}} → templated in-dialogue line</li>
 *   <li>action {@code conversations_gossip_say: {types?, max_age?, phrase_prefix?}} → tells the next
 *       untold gossip event and marks it told</li>
 *   <li>condition {@code conversations_disposition: {axis, min?, max?}} → 1 while the decayed
 *       disposition axis lies in range (never for Attraction on romance-ineligible targets)</li>
 *   <li>condition {@code conversations_check: {id, tier, axis, difficulty}} → 1 when the seeded
 *       check resolver lands on this result's declared tier</li>
 *   <li>action {@code conversations_disposition_apply: {topic, deltas}} → moves disposition axes
 *       through the farming guards</li>
 *   <li>condition {@code conversations_progress: {arc|milestone|exclusive, …}} → 1 when the durable
 *       narrative ledger says so (arc stage in range, milestone set, exclusive side taken)</li>
 *   <li>action {@code conversations_session: {op, topic?, budget?, branch?}} → frames the exchange on
 *       the shared conversation session; never rewards anything itself</li>
 *   <li>condition {@code conversations_session: {topic?, branch?}} → 1 while the live session is
 *       inside that topic and/or branch, so sibling branches can share a node</li>
 *   <li>condition {@code conversations_budget: {axis, min?, max?, decision?}} → 1 while today's
 *       affection ledger for this villager and player lies in range, so a villager can voice the cap</li>
 *   <li>action {@code conversations_affection_apply: {decision, delta, budget?, policy?}} → the only
 *       guarded route to a heart change inside branching content</li>
 *   <li>action {@code conversations_progress_apply: {arc|milestone|exclusive, …}} (or an array) →
 *       moves arc stages, fires one-shot milestones, decides exclusive choices</li>
 * </ul>
 *
 * <p>The 1.4.0 living-histories vocabulary — {@code conversations_profile}, {@code conversations_context},
 * {@code conversations_episode}, {@code conversations_thread}, {@code conversations_commitment},
 * {@code conversations_claim}, {@code conversations_opinion}, {@code conversations_recent} and
 * {@code conversations_scene} — is registered by {@link LivingHistoriesRegistrar}, which this class
 * calls first. See DATAPACK.md for their shapes.
 */
public final class ConversationsMcaRegistrar {

    /**
     * Parses {@code conversations_expression}: a namespaced profile id or a semantic key, bare or in an
     * object with exactly one of {@code profile} / {@code semantic}. An unknown semantic or a malformed
     * id is refused; whether a named profile exists is the expression catalog's question, answered when
     * the event plays, so a pack may name a profile another pack supplies.
     */
    static dev.otectus.mcaconversations.conversation.ConversationOutcomes.ExpressionRequest expressionRequest(
            com.google.gson.JsonElement json) {
        String value;
        boolean profile;
        if (json != null && json.isJsonPrimitive()) {
            value = json.getAsString().trim();
            profile = value.contains(":");
        } else if (json != null && json.isJsonObject()) {
            var object = json.getAsJsonObject();
            for (String key : object.keySet()) {
                if (!key.equals("profile") && !key.equals("semantic")) {
                    throw new IllegalArgumentException("unknown conversations_expression field: " + key);
                }
            }
            if (object.has("profile") == object.has("semantic")) {
                throw new IllegalArgumentException("conversations_expression needs exactly one of profile, semantic");
            }
            profile = object.has("profile");
            value = (profile ? object.get("profile") : object.get("semantic")).getAsString().trim();
        } else {
            throw new IllegalArgumentException("conversations_expression needs a profile or a semantic");
        }
        if (profile) {
            if (!dev.otectus.mcaconversations.expression.ExpressionJson.isId(value)) {
                throw new IllegalArgumentException("conversations_expression profile is not a namespaced id: " + value);
            }
            return new dev.otectus.mcaconversations.conversation.ConversationOutcomes.ExpressionRequest(
                    java.util.Optional.of(value), java.util.Optional.empty());
        }
        var semantic = dev.otectus.mcaconversations.conversation.ReactionSemantic.byKey(value)
                .orElseThrow(() -> new IllegalArgumentException("unknown expression semantic: " + json));
        return new dev.otectus.mcaconversations.conversation.ConversationOutcomes.ExpressionRequest(
                java.util.Optional.empty(), java.util.Optional.of(semantic.key()));
    }

    /**
     * Parses {@code conversations_townstead_react}: a shipped semantic by key, or an explicit reaction
     * id with an optional semantic for its tag. An unknown semantic is refused rather than dropped.
     */
    static dev.otectus.mcaconversations.conversation.ConversationOutcomes.ReactionRequest reactionRequest(
            com.google.gson.JsonElement json) {
        String semantic = null;
        String reaction = null;
        if (json != null && json.isJsonPrimitive()) {
            semantic = json.getAsString();
        } else if (json != null && json.isJsonObject()) {
            for (String key : json.getAsJsonObject().keySet()) {
                if (!key.equals("semantic") && !key.equals("reaction")) {
                    throw new IllegalArgumentException("unknown conversations_townstead_react field: " + key);
                }
            }
            if (json.getAsJsonObject().has("semantic")) {
                semantic = json.getAsJsonObject().get("semantic").getAsString();
            }
            if (json.getAsJsonObject().has("reaction")) {
                reaction = json.getAsJsonObject().get("reaction").getAsString();
            }
        } else {
            throw new IllegalArgumentException("conversations_townstead_react needs a semantic or a reaction");
        }
        if (reaction == null) {
            var shipped = dev.otectus.mcaconversations.conversation.ReactionSemantic.byKey(semantic)
                    .orElseThrow(() -> new IllegalArgumentException("unknown reaction semantic: " + json));
            return new dev.otectus.mcaconversations.conversation.ConversationOutcomes.ReactionRequest(
                    net.minecraft.resources.ResourceLocation.tryParse(shipped.reactionId()), shipped.key());
        }
        net.minecraft.resources.ResourceLocation id = reaction.contains(":")
                ? net.minecraft.resources.ResourceLocation.tryParse(reaction) : null;
        if (id == null) {
            throw new IllegalArgumentException("reaction must be a namespaced id: " + reaction);
        }
        return new dev.otectus.mcaconversations.conversation.ConversationOutcomes.ReactionRequest(id,
                semantic == null || semantic.isBlank() ? id.getPath() : semantic);
    }

    /** A Townstead condition's score: 1 or 0, and 0 on any failure — never a thrown evaluation. */
    private static float townsteadScore(java.util.function.BooleanSupplier test) {
        try {
            return test.getAsBoolean() ? 1.0f : 0.0f;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Townstead condition failed; scoring 0", t);
            return 0.0f;
        }
    }

    private static void safeHeartsteadAction(
            dev.otectus.mcaconversations.compat.HeartsteadActions.ActionSpec spec,
            net.minecraft.world.entity.Entity villager,
            net.minecraft.server.level.ServerPlayer player) {
        try {
            dev.otectus.mcaconversations.compat.HeartsteadActions.execute(spec, villager, player);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Heartstead action failed; ignoring", t);
        }
    }

    private ConversationsMcaRegistrar() {
    }

    private static void recordOne(com.google.gson.JsonObject json,
                                  net.minecraft.world.entity.Entity villager,
                                  net.minecraft.server.level.ServerPlayer player) {
        // Reuse MCA's own id parsing so "var": "player" scoping matches remember/memory.
        String id = McaHandles.parseMemoryId(json, player);
        // Read before the write: a topic's "again" branch runs while its cooldown is still live and
        // re-records it, and that refresh is not another conversation about the topic.
        boolean questTopic = QuestsBridge.queries() != null && isTopicCooldown(id);
        boolean hadCooldown = questTopic && McaCompat.hasMemory(villager, id);
        if (json.has("time")) {
            McaCompat.remember(villager, id, json.get("time").getAsLong());
        } else {
            McaCompat.rememberForever(villager, id);
        }
        if (countsAsTopicConversation(id, hadCooldown)) {
            signalQuestTopic(id, villager, player);
        }
    }

    /** True for a {@code conversations_record} id that is a topic's cooldown flag. */
    static boolean isTopicCooldown(String id) {
        return id != null && id.startsWith(MemoryIds.PREFIX + "cooldown.");
    }

    /**
     * Whether writing this record is a new conversation about its topic, for MCA: Quests'
     * {@code talk_about}: a topic cooldown written while none was running. Every topic starter
     * records its cooldown, and so does its "again" branch — the one MCA picks <em>because</em> the
     * cooldown is still live — so counting every write let a player finish a "three heart-to-hearts"
     * objective by clicking the same topic three times in a minute.
     */
    static boolean countsAsTopicConversation(String id, boolean hadCooldown) {
        return isTopicCooldown(id) && !hadCooldown;
    }

    /**
     * When a topic's cooldown flag is newly written — i.e. the player just began that conversation — signal
     * any MCA: Quests {@code mcaconversations:talk_about} objective for it. Cooldowns are written through
     * {@code conversations_record} (topic-ever flags use MCA's native {@code remember}, which we can't hook),
     * and {@link #recordOne} only calls this for a cooldown that was not already running, so it fires once
     * per conversation about the topic and never for an "again" re-entry. No-op when Quests is absent.
     */
    private static void signalQuestTopic(String id, net.minecraft.world.entity.Entity villager,
                                         net.minecraft.server.level.ServerPlayer player) {
        QuestsBridge.QuestQueries q = QuestsBridge.queries();
        if (q == null) {
            return;
        }
        String cooldownPrefix = MemoryIds.PREFIX + "cooldown.";
        if (!id.startsWith(cooldownPrefix)) {
            return;
        }
        String topic = id.substring(cooldownPrefix.length());
        String scopeSuffix = "." + player.getUUID();
        if (topic.endsWith(scopeSuffix)) {
            topic = topic.substring(0, topic.length() - scopeSuffix.length());
        }
        try {
            q.signalTopicTalked(player, villager, topic);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("quest topic signal failed for {}; ignoring", id, t);
        }
    }

    /**
     * Reads a feature id for the two feature conditions, or null when the content names one that does
     * not exist. The unknown id is reported once by {@link McaConversationsConfig#warnUnknownFeature}.
     */
    private static FeatureId parseFeature(String condition, com.google.gson.JsonElement json) {
        String raw = SafeParse.orNull(condition, json, json::getAsString);
        if (raw == null) {
            return null;
        }
        FeatureId feature = FeatureId.parse(raw).orElse(null);
        if (feature == null) {
            McaConversationsConfig.warnUnknownFeature(raw);
        }
        return feature;
    }

    public static void register() {
        // The living-histories living-histories vocabulary lives in its own registrar: nine orthogonal entries
        // covering identity, context, episodes, threads, promises, claims, opinions, recency and the
        // preselected scene (spec §10.6).
        LivingHistoriesRegistrar.register();

        // --- Conditions (dialogue JSON shares the gift-predicate condition registry) ---

        // An id no FeatureId knows is an invalid reference, not a feature: it parses to null, so
        // conversations_enabled AND conversations_disabled both score 0 on it and a typo removes the
        // result rather than pinning it permanently on.
        McaHandles.registerCondition("conversations_enabled",
                (json, name) -> parseFeature("conversations_enabled", json),
                feature -> (villager, stack, player) -> {
                    try {
                        return McaConversationsConfig.isFeatureEnabled(feature) ? 1.0f : 0.0f;
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_enabled({}) failed; defaulting 0", feature, t);
                        return 0.0f;
                    }
                });

        McaHandles.registerCondition("conversations_disabled",
                (json, name) -> parseFeature("conversations_disabled", json),
                feature -> (villager, stack, player) -> {
                    try {
                        return feature != null && !McaConversationsConfig.isFeatureEnabled(feature) ? 1.0f : 0.0f;
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_disabled({}) failed; defaulting 0", feature, t);
                        return 0.0f;
                    }
                });

        McaHandles.registerCondition("conversations_gossip",
                (json, name) -> SafeParse.orNull("conversations_gossip", json,
                        () -> GossipQuery.fromJson(json.getAsJsonObject())),
                query -> (villager, stack, player) -> {
                    try {
                        return query != null && GossipConditionLogic.hasUntoldGossip(query, villager, player)
                                ? 1.0f : 0.0f;
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_gossip condition failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        McaHandles.registerCondition("conversations_weather",
                (json, name) -> SafeParse.orNull("conversations_weather", json,
                        () -> WorldQuery.fromJson(json.getAsJsonObject())),
                query -> (villager, stack, player) -> {
                    try {
                        if (query == null || !McaConversationsConfig.COMMON.enableWeatherLines.get()) {
                            return 0.0f;
                        }
                        String bucket = WorldContext.weatherBucket(
                                McaCompat.isRaining(villager), McaCompat.isThundering(villager));
                        return query.matches(bucket) ? 1.0f : 0.0f;
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_weather failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        McaHandles.registerCondition("conversations_season",
                (json, name) -> SafeParse.orNull("conversations_season", json,
                        () -> WorldQuery.fromJson(json.getAsJsonObject())),
                query -> (villager, stack, player) -> {
                    try {
                        if (query == null || !McaConversationsConfig.COMMON.enableSeasonLines.get()) {
                            return 0.0f;
                        }
                        return query.matches(SeasonContext.seasonBucket(villager)) ? 1.0f : 0.0f;
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_season failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        McaHandles.registerCondition("conversations_holiday",
                (json, name) -> SafeParse.orNull("conversations_holiday", json,
                        () -> WorldQuery.fromJson(json.getAsJsonObject())),
                query -> (villager, stack, player) -> {
                    try {
                        if (query == null || !McaConversationsConfig.COMMON.enableHolidayLines.get()) {
                            return 0.0f;
                        }
                        return query.matches(SeasonContext.holidayBucket(villager)) ? 1.0f : 0.0f;
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_holiday failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        // Personality gate. Replaces MCA's native "personality" condition throughout our content:
        // MCA parses that one with orElseThrow inside an uncontained datapack reload, so an id the
        // running MCA does not know (7.7 dropped witty/shy/lazy/grumpy/athletic) aborts world load.
        // This one is parse-safe and alias-aware, so a single authored id works on 7.6 and 7.7.
        McaHandles.registerCondition("conversations_personality",
                (json, name) -> SafeParse.orNull("conversations_personality", json,
                        () -> PersonalityQuery.fromJson(json)),
                query -> (villager, stack, player) -> {
                    try {
                        if (query == null) {
                            return 0.0f;
                        }
                        return McaCompat.getPersonality(villager)
                                .filter(query::matches)
                                .isPresent() ? 1.0f : 0.0f;
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_personality failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        // Lets dialogue ask "has this person earned this?" by name instead of by heart number. The
        // thresholds live in RelationshipBand and nowhere else (spec section 9.4), so raising what
        // "confidant" means is one edit rather than a search across the datapack. Fails closed: an
        // unreadable relationship is a stranger, and a stranger is told least.
        McaHandles.registerCondition("conversations_relationship",
                (json, name) -> SafeParse.orNull("conversations_relationship", json,
                        () -> RelationshipQuery.fromJson(json)),
                query -> (villager, stack, player) -> {
                    try {
                        if (query == null || player == null) {
                            return 0.0f;
                        }
                        return query.matches(Relationships.bandOf(villager, player)) ? 1.0f : 0.0f;
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_relationship failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        // 2.0.0 multidimensional relationship dimensions condition.
        McaHandles.registerCondition("conversations_relationship_v2",
                (json, name) -> SafeParse.orNull("conversations_relationship_v2", json,
                        () -> dev.otectus.mcaconversations.social.relationship.RelationshipService.DimensionCondition.fromJson(json)),
                query -> (villager, stack, player) -> {
                    try {
                        if (query == null || player == null || villager == null) {
                            return 0.0f;
                        }
                        var view = dev.otectus.mcaconversations.social.relationship.RelationshipService
                                .inspect(villager.getServer(), villager, player);
                        return query.matches(view) ? 1.0f : 0.0f;
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_relationship_v2 failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        // 2.0.0 coexisting relationship roles condition.
        McaHandles.registerCondition("conversations_role_v2",
                (json, name) -> SafeParse.orNull("conversations_role_v2", json,
                        () -> dev.otectus.mcaconversations.social.relationship.RelationshipService.RoleCondition.fromJson(json)),
                query -> (villager, stack, player) -> {
                    try {
                        if (query == null || player == null || villager == null) {
                            return 0.0f;
                        }
                        var view = dev.otectus.mcaconversations.social.relationship.RelationshipService
                                .inspect(villager.getServer(), villager, player);
                        return query.matches(view) ? 1.0f : 0.0f;
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_role_v2 failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        // Public SPI bridge: custom relationship condition registered by external mods/addons.
        McaHandles.registerCondition("conversations_custom_condition",
                (json, name) -> SafeParse.orNull("conversations_custom_condition", json,
                        () -> parseSpiInvocation(json, "id")),
                spec -> (villager, stack, player) -> {
                    try {
                        if (spec == null || player == null || villager == null
                                || !(villager.level() instanceof net.minecraft.server.level.ServerLevel level)) {
                            return 0.0f;
                        }
                        var provider = dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry
                                .instance().relationshipCondition(spec.id());
                        if (provider.isEmpty()) {
                            return 0.0f;
                        }
                        var rel = dev.otectus.mcaconversations.social.relationship.RelationshipService
                                .inspect(villager.getServer(), villager, player);
                        return provider.get().testCondition(level, villager.getUUID(), player, rel, spec.params())
                                ? 1.0f : 0.0f;
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_custom_condition failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        // Who the speaker's own family includes: {"has": "children"} (1.8.0, feedback remediation
        // WP-C2). Read from MCA's family tree by UUID; an unreadable tree has nobody in it.
        McaHandles.registerCondition("conversations_family",
                (json, name) -> SafeParse.orNull("conversations_family", json,
                        () -> dev.otectus.mcaconversations.conversation.FamilyRequirement.fromJson(json)),
                requirement -> (villager, stack, player) -> {
                    try {
                        return requirement != null && requirement.test(villager) ? 1.0f : 0.0f;
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_family failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        // Branch-level kingdom/faction selection. Parsing is Conversations-owned so a malformed
        // optional integration value is contained even when Kingdoms is absent; evaluation is
        // reflection-only and fails closed for every explicit restriction.
        McaHandles.registerCondition("conversations_kingdom",
                (json, name) -> SafeParse.orNull("conversations_kingdom", json,
                        () -> dev.otectus.mcaconversations.conversation.KingdomGateSpec.fromJson(json)),
                gate -> (villager, stack, player) -> {
                    try {
                        return gate != null && player != null
                                && dev.otectus.mcaconversations.compat.KingdomBridge
                                        .allows(gate, player, villager) ? 1.0f : 0.0f;
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_kingdom failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        // MCA: Kingdoms realms (1.8.4): reflection-only, scores 0 without Kingdoms' political conversation contract.
        McaHandles.registerCondition("conversations_realm",
                (json, name) -> SafeParse.orNull("conversations_realm", json,
                        () -> dev.otectus.mcaconversations.compat.RealmDialogue.condition(json)),
                query -> (villager, stack, player) -> {
                    try {
                        return query != null && player != null
                                && dev.otectus.mcaconversations.compat.RealmDialogue.test(query, player, villager) ? 1.0f : 0.0f;
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_realm failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        // --- Townstead (1.8.0). Registered whether or not Townstead is installed, so a pack using
        // them loads everywhere; each scores 0 unless Townstead is live and its context conditions
        // are switched on. Parsing is strict: a malformed query is refused, never read as "true".
        for (String type : dev.otectus.mcaconversations.compat.TownsteadConditions.TYPES) {
            McaHandles.registerCondition(type,
                    (json, name) -> SafeParse.orNull(type, json,
                            () -> dev.otectus.mcaconversations.compat.TownsteadConditions.parse(type, json)),
                    query -> (villager, stack, player) -> townsteadScore(() ->
                            dev.otectus.mcaconversations.compat.TownsteadConditions.test(query, villager, player)));
        }

        // --- Heartstead (2.0.3): pure-Minecraft condition queries, scoring 0 when pueblovivo is absent/off ---
        for (String type : dev.otectus.mcaconversations.compat.HeartsteadConditions.TYPES) {
            McaHandles.registerCondition(type,
                    (json, name) -> SafeParse.orNull(type, json,
                            () -> dev.otectus.mcaconversations.compat.HeartsteadConditions.parse(type, json)),
                    query -> (villager, stack, player) -> {
                        try {
                            return dev.otectus.mcaconversations.compat.HeartsteadConditions
                                    .test(query, villager, player) ? 1.0f : 0.0f;
                        } catch (Throwable t) {
                            McaConversations.LOGGER.debug("Heartstead condition {} failed; defaulting 0", type, t);
                            return 0.0f;
                        }
                    });
        }

        // --- RPG layer (1.0.0): disposition vector + dialogue checks ---

        // Matches while the decayed axis value lies in [min, max]. Never matches when the vector
        // subsystem is off (content authors an explicit fallback result; lint enforces it) and never
        // matches on Attraction for romance-ineligible targets, whatever range is asked for.
        McaHandles.registerCondition("conversations_disposition",
                (json, name) -> SafeParse.orNull("conversations_disposition", json,
                        () -> DispositionQuery.fromJson(json.getAsJsonObject())),
                query -> (villager, stack, player) -> {
                    try {
                        if (query == null || !McaConversationsConfig.COMMON.enableDispositions.get()) {
                            return 0.0f;
                        }
                        if (query.axis() == DispositionAxis.ATTRACTION
                                && !McaCompat.isRomanceEligible(villager, player)) {
                            return 0.0f;
                        }
                        return query.matches(Dispositions.axis(villager, player, query.axis())) ? 1.0f : 0.0f;
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_disposition failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        // Reads the live session the conversations_session ACTION writes. 114 shipped results set a
        // branch and nothing ever read one back, so content duplicated the branch into the node name
        // instead. Registered unconditionally: dialogue naming an unregistered key is a load error,
        // so a pack written for this must still load on a build that has it.
        McaHandles.registerCondition("conversations_session",
                (json, name) -> SafeParse.orNull("conversations_session", json,
                        () -> SessionQuery.fromJson(json.getAsJsonObject())),
                query -> (villager, stack, player) -> {
                    try {
                        if (query == null || player == null) {
                            return 0.0f;
                        }
                        long now = player.level().getGameTime();
                        return ConversationSessions.peek(player.getUUID(), now)
                                .filter(query::matches).isPresent() ? 1.0f : 0.0f;
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_session condition failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        // Reads today's affection ledger so the villager can voice the cap instead of the player
        // quietly receiving nothing once it is reached.
        McaHandles.registerCondition("conversations_budget",
                (json, name) -> SafeParse.orNull("conversations_budget", json,
                        () -> BudgetQuery.fromJson(json.getAsJsonObject())),
                query -> (villager, stack, player) -> {
                    try {
                        return Progress.matchesBudget(villager, player, query) ? 1.0f : 0.0f;
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_budget failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        // Matches when the deterministic check resolver's tier equals this result's declared tier.
        // All four tier results of a stance carry the same id/axis/difficulty, so exactly one matches
        // per click; the resolver is pure and seeded, so re-evaluating per candidate result (and
        // re-opening the screen inside a time bucket) cannot change the outcome.
        McaHandles.registerCondition("conversations_check",
                (json, name) -> SafeParse.orNull("conversations_check", json,
                        () -> CheckDefinition.fromJson(json.getAsJsonObject())),
                check -> (villager, stack, player) -> {
                    try {
                        if (check == null) {
                            return 0.0f;
                        }
                        return CheckContextFactory.assemble(villager, player, check)
                                .map(inputs -> {
                                    CheckTier tier = CheckResolver.resolve(inputs);
                                    // Every tier result of one check resolves the same tier, so
                                    // recording it from whichever is scored first is exact.
                                    dev.otectus.mcaconversations.conversation.ConversationOutcomes
                                            .recordCheckTier(tier);
                                    if (tier == check.tier()
                                            && McaConversationsConfig.COMMON.debugRpg.get()) {
                                        McaConversations.LOGGER.info("[rpg] check {} -> {} inputs={}",
                                                check.id(), tier.key(), inputs);
                                    }
                                    return tier == check.tier() ? 1.0f : 0.0f;
                                })
                                .orElse(0.0f);
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_check failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        // Where a relationship stands in an authored arc, or whether a one-shot milestone or an
        // exclusive promise has been recorded. Reads the progress ledger, which is deliberately
        // independent of the disposition vector so narrative state survives with that feature off.
        McaHandles.registerCondition("conversations_progress",
                (json, name) -> SafeParse.orNull("conversations_progress", json,
                        () -> ProgressQuery.fromJson(json.getAsJsonObject())),
                query -> (villager, stack, player) -> {
                    try {
                        return query != null && Progress.matches(villager, player, query) ? 1.0f : 0.0f;
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_progress failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        // --- Quest-aware conditions (MCA: Quests integration; return 0 when that mod is absent) ---
        // These keys are always registered so dialogue JSON referencing them stays a known key and
        // scores 0 (never a crash) on an MCA-only install. The lambdas touch a Quests class only through
        // the pure QuestsBridge SPI, so no mcaquests class loads unless MCA: Quests is present.

        McaHandles.registerCondition("conversations_quest_available",
                (json, name) -> SafeParse.orNull("conversations_quest_available", json,
                        () -> QuestConditionQuery.fromJson(json.getAsJsonObject())),
                query -> (villager, stack, player) -> questScore(query, player, villager, QuestKind.AVAILABLE));

        McaHandles.registerCondition("conversations_quest_active",
                (json, name) -> SafeParse.orNull("conversations_quest_active", json,
                        () -> QuestConditionQuery.fromJson(json.getAsJsonObject())),
                query -> (villager, stack, player) -> questScore(query, player, villager, QuestKind.ACTIVE));

        McaHandles.registerCondition("conversations_quest_ready",
                (json, name) -> SafeParse.orNull("conversations_quest_ready", json,
                        () -> QuestConditionQuery.fromJson(json.getAsJsonObject())),
                query -> (villager, stack, player) -> questScore(query, player, villager, QuestKind.READY));

        McaHandles.registerCondition("conversations_quest_completed",
                (json, name) -> SafeParse.orNull("conversations_quest_completed", json,
                        () -> QuestConditionQuery.fromJson(json.getAsJsonObject())),
                query -> (villager, stack, player) -> questScore(query, player, villager, QuestKind.COMPLETED));

        // --- Reputation-aware conditions (MCA: Reputation integration; 0 when that mod is absent) ---
        // Registered unconditionally for the same reason the quest conditions are: dialogue JSON that
        // names an unregistered key is an error, so a pack written for the full suite must still load
        // on an install without Reputation. Scoring 0 there lets the pack's own fallback branch fire
        // (spec 30.2). Both lambdas reach Reputation only through the pure ReputationBridge SPI.

        McaHandles.registerCondition("conversations_reputation",
                (json, name) -> SafeParse.orNull("conversations_reputation", json,
                        () -> dev.otectus.mcaconversations.compat.ReputationQueryJson
                                .standing(json.getAsJsonObject())),
                query -> (villager, stack, player) -> standingScore(query, player, villager));

        McaHandles.registerCondition("conversations_reputation_incident",
                (json, name) -> SafeParse.orNull("conversations_reputation_incident", json,
                        () -> dev.otectus.mcaconversations.compat.ReputationQueryJson
                                .incident(json.getAsJsonObject())),
                query -> (villager, stack, player) -> incidentScore(query, player, villager));

        // The public-profile condition (0.6.0): what the village, or this villager, knows the player
        // for. Registered on the same unconditional terms as its two siblings.
        McaHandles.registerCondition("conversations_reputation_profile",
                (json, name) -> SafeParse.orNull("conversations_reputation_profile", json,
                        () -> dev.otectus.mcaconversations.compat.ReputationQueryJson
                                .profile(json.getAsJsonObject())),
                query -> (villager, stack, player) -> profileScore(query, player, villager));

        // --- Crime-aware conditions (MCA: Crime integration; 0 when that mod is absent) (1.8.0) ---
        // Registered unconditionally for the same reason as the quest and reputation conditions: a
        // pack written for the full suite must still load on an install without Crime, and scoring 0
        // there lets its fallback branch fire. The lambdas reach Crime only through the pure
        // CrimeBridge SPI, so no mcacrime class loads unless MCA: Crime is present.

        McaHandles.registerCondition("conversations_crime_wanted",
                (json, name) -> SafeParse.orNull("conversations_crime_wanted", json,
                        () -> dev.otectus.mcaconversations.compat.crime.CrimeConditionQuery
                                .flag(json.getAsJsonObject(), "wanted")),
                query -> (villager, stack, player) -> crimeScore(query, player, CrimeKind.WANTED));

        McaHandles.registerCondition("conversations_crime_band",
                (json, name) -> SafeParse.orNull("conversations_crime_band", json,
                        () -> dev.otectus.mcaconversations.compat.crime.CrimeConditionQuery
                                .band(json.getAsJsonObject())),
                query -> (villager, stack, player) -> crimeScore(query, player, CrimeKind.BAND));

        McaHandles.registerCondition("conversations_crime_jailed",
                (json, name) -> SafeParse.orNull("conversations_crime_jailed", json,
                        () -> dev.otectus.mcaconversations.compat.crime.CrimeConditionQuery
                                .flag(json.getAsJsonObject(), "jailed")),
                query -> (villager, stack, player) -> crimeScore(query, player, CrimeKind.JAILED));

        McaHandles.registerCondition("conversations_crime_heat",
                (json, name) -> SafeParse.orNull("conversations_crime_heat", json,
                        () -> dev.otectus.mcaconversations.compat.crime.CrimeConditionQuery
                                .heat(json.getAsJsonObject())),
                query -> (villager, stack, player) -> crimeScore(query, player, CrimeKind.HEAT));

        // --- MCA: Mob Compatibility condition ---
        McaHandles.registerCondition("conversations_mobcompat",
                (json, name) -> SafeParse.orNull("conversations_mobcompat", json,
                        () -> dev.otectus.mcaconversations.compat.mobcompat.MobCompatQuery.fromJson(json)),
                query -> (villager, stack, player) -> {
                    if (query == null) {
                        return 0.0f;
                    }
                    try {
                        return query.matches(
                                dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver.profileOf(villager),
                                java.util.Optional.ofNullable(player).map(net.minecraft.world.entity.player.Player::getUUID))
                                ? 1.0f : 0.0f;
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_mobcompat failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        // --- Vampirism & Werewolves conditions ---
        McaHandles.registerCondition("conversations_vampirism",
                (json, name) -> SafeParse.orNull("conversations_vampirism", json,
                        () -> dev.otectus.mcaconversations.compat.vampirism.VampirismQuery.fromJson(json)),
                query -> (villager, stack, player) -> {
                    if (query == null) {
                        return 0.0f;
                    }
                    try {
                        return query.matches(
                                dev.otectus.mcaconversations.compat.vampirism.VampirismCompat.snapshot(villager, player))
                                ? 1.0f : 0.0f;
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_vampirism failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        McaHandles.registerCondition("conversations_werewolves",
                (json, name) -> SafeParse.orNull("conversations_werewolves", json,
                        () -> dev.otectus.mcaconversations.compat.werewolves.WerewolvesQuery.fromJson(json)),
                query -> (villager, stack, player) -> {
                    if (query == null) {
                        return 0.0f;
                    }
                    try {
                        return query.matches(
                                dev.otectus.mcaconversations.compat.werewolves.WerewolvesCompat.snapshot(villager, player))
                                ? 1.0f : 0.0f;
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_werewolves failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        // --- MCA: Romantic Expansion condition (0 when absent or disabled) ---
        McaHandles.registerCondition(dev.otectus.mcaconversations.compat.RomanticExpansionConditions.CONDITION_ID,
                (json, name) -> SafeParse.orNull(
                        dev.otectus.mcaconversations.compat.RomanticExpansionConditions.CONDITION_ID, json,
                        () -> dev.otectus.mcaconversations.compat.RomanticExpansionConditions.parse(json)),
                query -> (villager, stack, player) -> {
                    try {
                        return dev.otectus.mcaconversations.compat.RomanticExpansionConditions
                                .score(query, villager, player);
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_romantic_state failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        // --- MCA Social Expansion condition (0 when absent or disabled) ---
        McaHandles.registerCondition(dev.otectus.mcaconversations.compat.SocialExpansionConditions.CONDITION_ID,
                (json, name) -> SafeParse.orNull(
                        dev.otectus.mcaconversations.compat.SocialExpansionConditions.CONDITION_ID, json,
                        () -> dev.otectus.mcaconversations.compat.SocialExpansionConditions.parse(json)),
                query -> (villager, stack, player) -> {
                    try {
                        return dev.otectus.mcaconversations.compat.SocialExpansionConditions
                                .score(query, villager, player);
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_social_expansion failed; defaulting 0", t);
                        return 0.0f;
                    }
                });

        // --- Actions ---

        McaHandles.registerAction("conversations_record",
                (json, name) -> json,
                json -> (villager, player) -> {
                    try {
                        // Accepts one {id, var?, time?} object or an array of them (a result may
                        // need several memory writes and JSON keys can't repeat).
                        if (json.isJsonArray()) {
                            for (var element : json.getAsJsonArray()) {
                                recordOne(element.getAsJsonObject(), villager, player);
                            }
                        } else {
                            recordOne(json.getAsJsonObject(), villager, player);
                        }
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_record failed; ignoring", t);
                    }
                });

        McaHandles.registerAction("conversations_say",
                (json, name) -> SafeParse.orNull("conversations_say", json,
                        () -> SayDirective.fromJson(json.getAsJsonObject())),
                directive -> (villager, player) -> {
                    try {
                        if (directive != null) {
                            ConversationsSay.trigger(directive, villager, player);
                        }
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_say failed; ignoring", t);
                    }
                });

        McaHandles.registerAction("conversations_gossip_say",
                (json, name) -> SafeParse.orNull("conversations_gossip_say", json,
                        () -> GossipSayDirective.fromJson(json.getAsJsonObject())),
                directive -> (villager, player) -> {
                    try {
                        if (directive != null) {
                            GossipConditionLogic.tellNextGossip(directive, villager, player);
                        }
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_gossip_say failed; ignoring", t);
                    }
                });

        // Executes MobCompat 0.4.0's atomic in-dialogue redemption for a calmly surrendered character.
        McaHandles.registerAction("conversations_mobcompat_redeem",
                (json, name) -> Boolean.TRUE,
                ignored -> (villager, player) -> {
                    try {
                        if (villager == null || player == null
                                || !McaConversationsConfig.mobCompatSurrenderDialogueEnabled()) {
                            McaCompat.sayInDialogue(villager, player, "conversations.mobcompat.redeem.unavailable");
                            return;
                        }
                        var result = dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge
                                .redeemFromDialogue(player, villager);
                        if (result.succeeded()) {
                            McaCompat.stopInteractingIfOwned(villager, player.getUUID());
                            if (!dev.otectus.mcaconversations.compat.mobcompat.MobCompatEventObserver.isActive()) {
                                dev.otectus.mcaconversations.chat.ChatDelivery.villagerSays(
                                        villager, player,
                                        net.minecraft.network.chat.Component.translatable(
                                                "dialogue.conversations.mobcompat.redeemed.grateful.default/1"));
                            }
                            return;
                        }
                        String msgKey = result.messageKey();
                        if ("message.mcamobcompat.redeem.wrong_item".equals(msgKey)
                                || "mcamobcompat.redemption.need_item".equals(msgKey)) {
                            net.minecraft.network.chat.Component itemName =
                                    dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge
                                            .redemptionItemDisplayName()
                                            .orElseGet(() -> net.minecraft.network.chat.Component.translatable(
                                                    "mcaconversations.fallback.mobcompat_redemption_item"));
                            McaCompat.sayInDialogue(villager, player,
                                    "conversations.mobcompat.redeem.missing_item", itemName);
                        } else if ("message.mcamobcompat.redeem.retaliating".equals(msgKey)
                                || "mcamobcompat.redemption.retaliating".equals(msgKey)) {
                            McaCompat.sayInDialogue(villager, player,
                                    "conversations.mobcompat.redeem.retaliating");
                        } else {
                            McaCompat.sayInDialogue(villager, player,
                                    "conversations.mobcompat.redeem.unavailable");
                        }
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_mobcompat_redeem failed; ignoring", t);
                    }
                });

        // Moves disposition axes through the farming guards (per-day cap, same-day repeat
        // diminishing). No-op when the vector subsystem is off; Attraction deltas are dropped for
        // romance-ineligible targets inside Dispositions.apply.
        McaHandles.registerAction("conversations_disposition_apply",
                (json, name) -> SafeParse.orNull("conversations_disposition_apply", json,
                        () -> DispositionApply.fromJson(json.getAsJsonObject())),
                directive -> (villager, player) -> {
                    try {
                        if (directive != null) {
                            Dispositions.apply(villager, player, directive);
                        }
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_disposition_apply failed; ignoring", t);
                    }
                });

        // --- Branching layer (1.1.0): session, guarded affection, narrative progress ---

        // Starts, branches, or ends a topic on the shared conversation session. Carries no reward of
        // its own — an opener is not kindness (plan §3.2) — it only frames what follows.
        McaHandles.registerAction("conversations_session",
                (json, name) -> SafeParse.orNull("conversations_session", json,
                        () -> SessionDirective.fromJson(json.getAsJsonObject())),
                directive -> (villager, player) -> {
                    try {
                        if (directive != null) {
                            applySession(directive, villager, player);
                        }
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_session failed; ignoring", t);
                    }
                });

        // A heart-neutral Townstead reaction for this reply (Townstead spec §12.3). Queued, never fired
        // from here: the reply settles once, after every action has run, and plays at most one. Accepts
        // a shipped semantic ("warm") or {"semantic": "warm"} / {"reaction": "pack:id", "semantic": ...}.
        McaHandles.registerAction("conversations_townstead_react",
                (json, name) -> SafeParse.orNull("conversations_townstead_react", json,
                        () -> reactionRequest(json)),
                request -> (villager, player) -> {
                    try {
                        dev.otectus.mcaconversations.conversation.ConversationOutcomes
                                .requestReaction(villager, player, request);
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_townstead_react failed; ignoring", t);
                    }
                });

        // A native expression for this reply (1.8.3, handoff §4.1): a profile id ("mcaconversations:grateful")
        // or a semantic the expression rules map ("grateful"), bare or as {"profile": ...} / {"semantic": ...}.
        // Recorded only; the reply settles once, and the gesture plays when its line is delivered.
        McaHandles.registerAction("conversations_expression",
                (json, name) -> SafeParse.orNull("conversations_expression", json, () -> expressionRequest(json)),
                request -> (villager, player) -> {
                    try {
                        dev.otectus.mcaconversations.conversation.ConversationOutcomes.requestExpression(request);
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_expression failed; ignoring", t);
                    }
                });

        // --- Heartstead (2.0.3): server-validated, anti-farming dialogue actions ---
        McaHandles.registerAction("conversations_heartstead_action",
                (json, name) -> SafeParse.orNull("conversations_heartstead_action", json,
                        () -> dev.otectus.mcaconversations.compat.HeartsteadActions.parseSocialAction(json)),
                spec -> (villager, player) -> safeHeartsteadAction(spec, villager, player));
        McaHandles.registerAction("conversations_heartstead_moodlet",
                (json, name) -> SafeParse.orNull("conversations_heartstead_moodlet", json,
                        () -> dev.otectus.mcaconversations.compat.HeartsteadActions.parseMoodlet(json)),
                spec -> (villager, player) -> safeHeartsteadAction(spec, villager, player));
        McaHandles.registerAction("conversations_heartstead_order",
                (json, name) -> SafeParse.orNull("conversations_heartstead_order", json,
                        () -> dev.otectus.mcaconversations.compat.HeartsteadActions.parseOrder(json)),
                spec -> (villager, player) -> safeHeartsteadAction(spec, villager, player));
        McaHandles.registerAction("conversations_heartstead_react",
                (json, name) -> SafeParse.orNull("conversations_heartstead_react", json,
                        () -> dev.otectus.mcaconversations.compat.HeartsteadActions.parseReact(json)),
                spec -> (villager, player) -> safeHeartsteadAction(spec, villager, player));
        McaHandles.registerAction("conversations_heartstead_reconcile",
                (json, name) -> SafeParse.orNull("conversations_heartstead_reconcile", json,
                        () -> dev.otectus.mcaconversations.compat.HeartsteadActions.parseReconcile(json)),
                spec -> (villager, player) -> safeHeartsteadAction(spec, villager, player));

        // --- MCA: Romantic Expansion validated disclosure action ---
        McaHandles.registerAction(dev.otectus.mcaconversations.compat.RomanticExpansionActions.ACTION_ID,
                (json, name) -> SafeParse.orNull(
                        dev.otectus.mcaconversations.compat.RomanticExpansionActions.ACTION_ID, json,
                        () -> dev.otectus.mcaconversations.compat.RomanticExpansionActions.parse(json)),
                spec -> (villager, player) -> {
                    try {
                        dev.otectus.mcaconversations.compat.RomanticExpansionActions.execute(spec, villager, player);
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_romantic_record failed; ignoring", t);
                    }
                });

        // --- MCA Social Expansion validated continuity/conflict/route action ---
        McaHandles.registerAction(dev.otectus.mcaconversations.compat.SocialExpansionActions.ACTION_ID,
                (json, name) -> SafeParse.orNull(
                        dev.otectus.mcaconversations.compat.SocialExpansionActions.ACTION_ID, json,
                        () -> dev.otectus.mcaconversations.compat.SocialExpansionActions.parse(json)),
                spec -> (villager, player) -> {
                    try {
                        dev.otectus.mcaconversations.compat.SocialExpansionActions.execute(spec, villager, player);
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_social_expansion_action failed; ignoring", t);
                    }
                });

        // The one guarded route from authored content to a visible heart change. Runs the full chain:
        // duplicate-transaction refusal, replay policy, per-conversation budget, per-day budget, then
        // MCA's own rewardHearts. Content must never use native positive/negative inside a branch.
        McaHandles.registerAction("conversations_affection_apply",
                (json, name) -> SafeParse.orNull("conversations_affection_apply", json,
                        () -> AffectionApply.fromJson(json.getAsJsonObject())),
                directive -> (villager, player) -> {
                    try {
                        if (directive != null) {
                            Affection.apply(villager, player, directive);
                        }
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_affection_apply failed; ignoring", t);
                    }
                });

        // Moves durable narrative state: an arc stage (one step at a time, clamped to the catalog
        // bound), a one-shot milestone, or one side of a mutually exclusive choice. Accepts one object
        // or an array of them, because a result may need several and JSON keys cannot repeat.
        McaHandles.registerAction("conversations_progress_apply",
                (json, name) -> json,
                json -> (villager, player) -> {
                    try {
                        if (json.isJsonArray()) {
                            for (var element : json.getAsJsonArray()) {
                                applyProgress(element.getAsJsonObject(), villager, player);
                            }
                        } else {
                            applyProgress(json.getAsJsonObject(), villager, player);
                        }
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_progress_apply failed; ignoring", t);
                    }
                });

        // Opens (or directly accepts from) the MCA: Quests menu for this villager. No-op when Quests absent.
        McaHandles.registerAction("conversations_quest_open",
                (json, name) -> SafeParse.orNull("conversations_quest_open", json,
                        () -> QuestOpenDirective.fromJson(json.getAsJsonObject())),
                directive -> (villager, player) -> {
                    try {
                        QuestsBridge.QuestQueries q = QuestsBridge.queries();
                        if (directive == null || q == null) {
                            return;
                        }
                        if (directive.mode() == QuestOpenDirective.Mode.ACCEPT && directive.quest().isPresent()) {
                            q.accept(player, villager, directive.quest().get());
                        } else {
                            q.openMenu(player, villager);
                        }
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_quest_open failed; ignoring", t);
                    }
                });

        // 1.8.3: the hub's "Something on your mind?" entry. Re-validates this player's current attention
        // signal for this villager and drives that topic's real entry, exactly as its own button would;
        // a stale signal gets one brief ordinary line and opens nothing (handoff §5.7).
        McaHandles.registerAction("conversations_open_attention",
                (json, name) -> Boolean.TRUE,
                ignored -> (villager, player) -> {
                    try {
                        var entry = dev.otectus.mcaconversations.attention.AttentionService
                                .resolveForOpening(villager, player);
                        if (entry.isEmpty()) {
                            McaCompat.sayInDialogue(villager, player, "conversations.attention.stale");
                            return;
                        }
                        dev.otectus.mcaconversations.scene.ConversationPlanner.onAnswerSubmitted(villager, player,
                                entry.get().entryQuestion(), entry.get().entryAnswer());
                        McaCompat.selectAnswer(villager, player, entry.get().entryQuestion(),
                                entry.get().entryAnswer());
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_open_attention failed; ignoring", t);
                    }
                });

        // Revalidates against Kingdoms' server-owned policy with the actual requester and speaker.
        // The provider owns any destination message; this adapter returns only its requester-scoped
        // reason and never serializes the hidden settlement from CivicActionResult.
        McaHandles.registerAction("conversations_civic",
                (json, name) -> SafeParse.orNull("conversations_civic", json,
                        () -> CivicBridge.Action.parse(json.getAsString())),
                action -> (villager, player) -> {
                    try {
                        if (action == null) return;
                        CivicBridge.Reply reply = CivicBridge.request(action, player, villager);
                        player.sendSystemMessage(Component.translatable(reply.reason()));
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_civic failed closed", t);
                    }
                });

        /*
         * conversations_reputation_signal — records an authored conversation outcome as a public deed
         * (spec 30.6).
         *
         * <pre>{@code
         * { "incident": "mcareputation:public_apology", "decision": "standing.apology.public",
         *   "visibility": "witnessed", "policy": "once_per_incident" }
         * }</pre>
         *
         * The action names an INCIDENT DEFINITION; it never accepts a raw score delta. That is what
         * stops a datapack — or a player clicking the same apology repeatedly — from farming standing:
         * how much an apology is worth is decided by the incident's own definition, and the delivery's
         * operation identity makes the second click a no-op. Generic small talk, navigation, and
         * asking the opener cannot reach this action at all, because nothing authors it on them.
         *
         * <p>Since 1.7.2 that identity no longer names the villager, so repeating an apology to a
         * different resident is the same deed; {@code "binds": "known_incident"} ties it to the exact
         * grievance this villager knows about, so one apology per incident stays payable once while a
         * second, unrelated incident remains addressable; and {@code "supersedes"} names an earlier
         * decision whose deed this one replaces rather than stacks. See
         * {@code ReputationQueryJson#signal} for the whole shape.
         */
        // Petitions, audiences, favours and realm jobs through MCA: Kingdoms' political conversation contract (1.8.4).
        McaHandles.registerAction("conversations_realm",
                (json, name) -> SafeParse.orNull("conversations_realm", json,
                        () -> dev.otectus.mcaconversations.compat.RealmDialogue.action(json)),
                action -> (villager, player) -> {
                    try {
                        if (action != null) dev.otectus.mcaconversations.compat.RealmDialogue.perform(action, villager, player);
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_realm failed closed", t);
                    }
                });

        McaHandles.registerAction("conversations_reputation_signal",
                (json, name) -> SafeParse.orNull("conversations_reputation_signal", json,
                        () -> dev.otectus.mcaconversations.compat.ReputationQueryJson
                                .signal(json.getAsJsonObject())),
                signal -> (villager, player) -> {
                    try {
                        if (signal == null) {
                            return; // a malformed signal records nothing rather than guessing
                        }
                        // No Reputation, or none that accepted the deed: the conversation carries on.
                        // The parse happened at load time, so a pack error is reported once, there.
                        dev.otectus.mcaconversations.compat.ReputationBridge
                                .recordSignal(player, villager, signal);
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_reputation_signal failed; ignoring", t);
                    }
                });

        // Public SPI bridge: custom server-executed dialogue actions registered by external mods.
        McaHandles.registerAction("conversations_custom_action",
                (json, name) -> SafeParse.orNull("conversations_custom_action", json,
                        () -> parseSpiInvocation(json, "id")),
                spec -> (villager, player) -> {
                    try {
                        if (spec == null || villager == null || player == null
                                || !(villager.level() instanceof net.minecraft.server.level.ServerLevel level)) {
                            return;
                        }
                        dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry.instance()
                                .customDialogueAction(spec.id())
                                .ifPresent(provider -> provider.execute(level, villager.getUUID(), player, spec.params()));
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_custom_action failed; ignoring", t);
                    }
                });

        // Public SPI bridge: server-validated external dialogue consequences.
        McaHandles.registerAction("conversations_consequence",
                (json, name) -> SafeParse.orNull("conversations_consequence", json,
                        () -> parseSpiInvocation(json, "id")),
                spec -> (villager, player) -> {
                    try {
                        if (spec == null || villager == null || player == null
                                || !(villager.level() instanceof net.minecraft.server.level.ServerLevel level)) {
                            return;
                        }
                        dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry.instance()
                                .consequenceHandler(spec.id())
                                .ifPresent(handler -> handler.apply(level, villager.getUUID(), player, spec.params()));
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_consequence failed; ignoring", t);
                    }
                });

        // Opens a declarative Social 2.0 multi-turn dialogue from data/<ns>/social_dialogues/*.json.
        McaHandles.registerAction("conversations_social_dialogue",
                (json, name) -> SafeParse.orNull("conversations_social_dialogue", json,
                        () -> parseSocialDialogueTopic(json)),
                topicOpt -> (villager, player) -> {
                    try {
                        if (villager == null || player == null) {
                            return;
                        }
                        dev.otectus.mcaconversations.social.dialogue.SocialDialogueRunner
                                .tryOpen(villager, player, topicOpt == null ? java.util.Optional.empty() : topicOpt);
                    } catch (Throwable t) {
                        McaConversations.LOGGER.debug("conversations_social_dialogue failed; ignoring", t);
                    }
                });

        McaConversations.LOGGER.info("Registered dialogue conditions conversations_enabled/conversations_disabled/conversations_gossip"
                + "/conversations_weather/conversations_season/conversations_holiday/conversations_personality/conversations_disposition"
                + "/conversations_check/conversations_progress/conversations_kingdom/conversations_townstead*/conversations_quest_* and actions conversations_record/conversations_say"
                + "/conversations_gossip_say/conversations_disposition_apply/conversations_session"
                + "/conversations_affection_apply/conversations_progress_apply/conversations_quest_open"
                + "/conversations_civic/conversations_realm"
                + "; reputation conditions conversations_reputation/conversations_reputation_incident"
                + "/conversations_reputation_profile and action conversations_reputation_signal");
    }

    /**
     * Applies one {@code conversations_session} op. The depth class comes from the catalog unless the
     * result overrides it, so a topic's depth is declared in exactly one place.
     */
    private static void applySession(SessionDirective directive,
                                     net.minecraft.world.entity.Entity villager,
                                     net.minecraft.server.level.ServerPlayer player) {
        long now = villager.level().getGameTime();
        switch (directive.op()) {
            case BEGIN -> {
                String topic = directive.topic().orElseThrow();
                DepthClass budget = directive.budget()
                        .or(() -> ConversationCatalogLoader.topic(topic).map(TopicEntry::depth))
                        .orElse(DepthClass.QUICK);
                ConversationSessions.beginTopic(player.getUUID(), villager.getUUID(), topic, budget, now);
                if (McaConversationsConfig.COMMON.debugBranching.get()) {
                    McaConversations.LOGGER.info("[branch] session begin topic={} budget={} villager={} player={}",
                            topic, budget.key(), villager.getUUID(), player.getName().getString());
                }
            }
            case BRANCH -> ConversationSessions.get(player.getUUID(), now)
                    .setBranch(directive.branch().orElse(null));
            case TURN -> { /* handled below, alongside the beat that may ride on begin/branch */ }
            case END -> ConversationSessions.endTopic(player.getUUID(), now,
                    dev.otectus.mcaconversations.conversation.CloseReason.COMPLETED);
        }
        if (directive.op() != SessionDirective.Op.END) {
            directive.beat().ifPresent(beatId -> {
                enterBeat(beatId, player, now);
                // A plan that lost its scoring contest inside MCA was never seen, so recency is
                // stamped here — when the beat actually plays — rather than when the plan was made.
                dev.otectus.mcaconversations.scene.ConversationPlanner
                        .onScenePlayed(villager, player, beatId);
                // The beat just set the outcome and the subject; the stance was read off the button
                // before MCA started scoring. This is the one instant all three are true together,
                // which is why the decision is written here and not at either end of the turn.
                recordExchange(villager, player, now);
            });
        }
    }

    /**
     * Moves the session onto a declared beat. Bookkeeping only: it records what is being said and the
     * facts the line establishes, and never speaks or grants anything (spec §6.4).
     *
     * <p>An unknown beat id is logged and ignored rather than thrown. A third-party pack that names a
     * beat it forgot to ship should lose its semantic breadcrumbs, not the player's conversation.
     */
    private static void enterBeat(String beatId,
                                  net.minecraft.server.level.ServerPlayer player,
                                  long now) {
        BeatContract beat = BeatContractLoader.active().beat(beatId).orElse(null);
        if (beat == null) {
            McaConversations.LOGGER.warn("conversations_session named beat '{}', which no datapack declares", beatId);
            return;
        }
        ConversationSessions.get(player.getUUID(), now).enterBeat(beat);
        dev.otectus.mcaconversations.conversation.ConversationOutcomes.recordBeat(beat);
        if (McaConversationsConfig.COMMON.debugBranching.get()) {
            McaConversations.LOGGER.info("[branch] beat={} subject={} act={} openness={} outcome={}",
                    beat.id(), beat.subject(), beat.npcAct().key(), beat.openness().key(),
                    beat.outcome().map(OutcomeFamily::key).orElse("-"));
        }
    }

    /**
     * Remembers how this subject was left, so a later line can name the actual decision.
     *
     * <p>Reads the session rather than the JSON on purpose. What the player meant is whatever the
     * button they pressed was contracted to mean, and how it landed is whatever beat the villager
     * actually moved to — neither is something a result gets to assert about itself.
     */
    private static void recordExchange(net.minecraft.world.entity.Entity villager,
                                       net.minecraft.server.level.ServerPlayer player, long now) {
        try {
            ConversationSession session = ConversationSessions.get(player.getUUID(), now);
            String subject = session.currentSubject().orElse("");
            if (subject.isBlank()) {
                return;
            }
            long today = dev.otectus.mcaconversations.util.WorldClock.gameDay(villager.level());
            dev.otectus.mcaconversations.history.History.recordExchange(villager, player,
                    new dev.otectus.mcaconversations.history.StanceEchoRecord(
                            session.lastPlayerStance().orElse(null),
                            session.lastOutcome().orElse(null), subject, today),
                    today);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("exchange bookkeeping failed; ignoring", t);
        }
    }

    /** Parses and applies one {@code conversations_progress_apply} entry, containing parse failures. */
    private static void applyProgress(com.google.gson.JsonObject json,
                                      net.minecraft.world.entity.Entity villager,
                                      net.minecraft.server.level.ServerPlayer player) {
        ProgressApply directive = SafeParse.orNull("conversations_progress_apply", json,
                () -> ProgressApply.fromJson(json));
        if (directive != null) {
            Progress.apply(villager, player, directive);
        }
    }

    /** Scores a {@code conversations_quest_*} condition through the {@link QuestsBridge} SPI; 0 when Quests absent. */
    private enum CrimeKind { WANTED, BAND, JAILED, HEAT }

    /** 1 when MCA: Crime is present, the integration is on and the player's legal state matches; else 0. */
    private static float crimeScore(dev.otectus.mcaconversations.compat.crime.CrimeConditionQuery query,
                                    net.minecraft.server.level.ServerPlayer player, CrimeKind kind) {
        if (query == null || player == null || !McaConversationsConfig.COMMON.enableCrime.get()) {
            return 0.0f;
        }
        try {
            dev.otectus.mcaconversations.compat.CrimeBridge.CrimeQueries q =
                    dev.otectus.mcaconversations.compat.CrimeBridge.queries();
            if (q == null) {
                return 0.0f;
            }
            boolean match = switch (kind) {
                case WANTED -> q.isWanted(player) == query.flag().orElse(true);
                case BAND -> query.band().isPresent() && query.band().equals(q.band(player));
                case JAILED -> q.isJailed(player) == query.flag().orElse(true);
                case HEAT -> q.heat(player) >= query.min();
            };
            return match ? 1.0f : 0.0f;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("crime condition failed; defaulting 0", t);
            return 0.0f;
        }
    }

    private static float questScore(QuestConditionQuery query,
                                    net.minecraft.server.level.ServerPlayer player,
                                    net.minecraft.world.entity.Entity villager, QuestKind kind) {
        if (query == null) {
            return 0.0f;
        }
        // CONFIG.md has always said the quest-aware conditions score 0 with the integration
        // switched off. They did not: the flag gated the voice lines and the gossip seeding but
        // never this, so quest branches kept matching for a player who had turned Quests off.
        if (!McaConversationsConfig.COMMON.enableQuests.get()) {
            return 0.0f;
        }
        try {
            QuestsBridge.QuestQueries q = QuestsBridge.queries();
            if (q == null) {
                return 0.0f;
            }
            boolean thisOnly = query.thisVillagerOnly();
            boolean match = switch (kind) {
                // AVAILABLE is inherently about the villager in front of you — the SPI has no
                // "anywhere" form to call, because MCA: Quests offers are held by a giver. So
                // scope is not silently ignored here, it is not applicable; ContentLintTest
                // rejects scope:"any" on this condition rather than letting a pack believe it works.
                case AVAILABLE -> q.hasEligibleOffer(player, villager);
                case ACTIVE -> q.hasActive(player, villager, thisOnly, query.min());
                case READY -> q.hasReadyTurnIn(player, villager, thisOnly);
                case COMPLETED -> query.quest().isPresent()
                        ? q.completedCountForQuest(player, villager, query.quest().get(), thisOnly) >= query.min()
                        : q.completedCount(player, villager, thisOnly) >= query.min();
            };
            return match ? 1.0f : 0.0f;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("conversations quest condition ({}) failed; defaulting 0", kind, t);
            return 0.0f;
        }
    }

    private enum QuestKind { AVAILABLE, ACTIVE, READY, COMPLETED }

    /**
     * Scores {@code conversations_reputation} through the {@link dev.otectus.mcaconversations.compat.ReputationBridge}
     * SPI; {@code 0} when MCA: Reputation is absent, which is what lets an authored disabled-context
     * fallback fire (spec 30.2).
     */
    private static float standingScore(dev.otectus.mcaconversations.compat.ReputationBridge.StandingQuery query,
                                       net.minecraft.server.level.ServerPlayer player,
                                       net.minecraft.world.entity.Entity villager) {
        if (query == null) {
            return 0.0f;
        }
        try {
            var queries = dev.otectus.mcaconversations.compat.ReputationBridge.queries();
            if (queries == null || !dev.otectus.mcaconversations.compat.ReputationBridge.isAvailable()) {
                return 0.0f;
            }
            return queries.matchesStanding(player, villager, query) ? 1.0f : 0.0f;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("conversations_reputation failed; defaulting 0", t);
            return 0.0f;
        }
    }

    /**
     * Scores {@code conversations_reputation_profile} (0.6.0).
     *
     * <p>Three answers collapse to two here, and the collapse is deliberate: a condition can only
     * score, so "no match" and "nobody could say" both score {@code 0} and the pack's authored
     * fallback branch is what runs. What must never happen is the third possibility — answering a
     * speaker's question from the village's profile — and that is refused one layer down, in the
     * bridge and in Reputation itself.
     */
    private static float profileScore(dev.otectus.mcaconversations.compat.ReputationBridge.ProfileQuerySpec query,
                                      net.minecraft.server.level.ServerPlayer player,
                                      net.minecraft.world.entity.Entity villager) {
        if (query == null) {
            return 0.0f;
        }
        try {
            return dev.otectus.mcaconversations.compat.ReputationBridge
                    .matchesProfile(player, villager, query).matched() ? 1.0f : 0.0f;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("conversations_reputation_profile failed; defaulting 0", t);
            return 0.0f;
        }
    }

    /** Scores {@code conversations_reputation_incident}; {@code 0} when MCA: Reputation is absent. */
    private record SpiInvocation(net.minecraft.resources.ResourceLocation id,
                                 java.util.Map<String, String> params) {
    }

    private static SpiInvocation parseSpiInvocation(com.google.gson.JsonElement json, String idField) {
        if (json == null || json.isJsonNull()) {
            throw new IllegalArgumentException("SPI invocation requires a namespaced id or object");
        }
        String rawId;
        java.util.Map<String, String> params = new java.util.LinkedHashMap<>();
        if (json.isJsonPrimitive()) {
            rawId = json.getAsString().trim();
        } else if (json.isJsonObject()) {
            var obj = json.getAsJsonObject();
            if (!obj.has(idField) || !obj.get(idField).isJsonPrimitive()) {
                throw new IllegalArgumentException("SPI invocation object requires string field '" + idField + "'");
            }
            rawId = obj.get(idField).getAsString().trim();
            if (obj.has("params") && obj.get("params").isJsonObject()) {
                for (var entry : obj.getAsJsonObject("params").entrySet()) {
                    if (entry.getValue().isJsonPrimitive() && params.size() < 32) {
                        params.put(entry.getKey(), entry.getValue().getAsString());
                    }
                }
            }
        } else {
            throw new IllegalArgumentException("SPI invocation expects a string or object");
        }
        net.minecraft.resources.ResourceLocation id = net.minecraft.resources.ResourceLocation.tryParse(rawId);
        if (id == null || !rawId.contains(":")) {
            throw new IllegalArgumentException("SPI invocation id must be namespaced: " + rawId);
        }
        return new SpiInvocation(id, java.util.Map.copyOf(params));
    }

    private static java.util.Optional<String> parseSocialDialogueTopic(com.google.gson.JsonElement json) {
        if (json == null || json.isJsonNull()) {
            return java.util.Optional.empty();
        }
        if (json.isJsonPrimitive()) {
            var prim = json.getAsJsonPrimitive();
            if (prim.isBoolean()) {
                return java.util.Optional.empty();
            }
            String s = prim.getAsString().trim();
            return s.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(s);
        }
        if (json.isJsonObject()) {
            var obj = json.getAsJsonObject();
            if (obj.has("topic") && obj.get("topic").isJsonPrimitive()) {
                String s = obj.get("topic").getAsString().trim();
                return s.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(s);
            }
            return java.util.Optional.empty();
        }
        throw new IllegalArgumentException("conversations_social_dialogue expects true, topic string, or {topic}");
    }

    private static float incidentScore(dev.otectus.mcaconversations.compat.ReputationBridge.IncidentQuery query,
                                       net.minecraft.server.level.ServerPlayer player,
                                       net.minecraft.world.entity.Entity villager) {
        if (query == null) {
            return 0.0f;
        }
        try {
            var queries = dev.otectus.mcaconversations.compat.ReputationBridge.queries();
            if (queries == null || !dev.otectus.mcaconversations.compat.ReputationBridge.isAvailable()) {
                return 0.0f;
            }
            return queries.matchesIncident(player, villager, query) ? 1.0f : 0.0f;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("conversations_reputation_incident failed; defaulting 0", t);
            return 0.0f;
        }
    }
}
