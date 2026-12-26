package dev.otectus.mcaconversations.social.dialogue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.otectus.mcaconversations.api.v1.model.DialoguePriorityTier;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.conversation.ContentOperation;
import dev.otectus.mcaconversations.conversation.ContentProblem;
import dev.otectus.mcaconversations.conversation.ContentSection;
import dev.otectus.mcaconversations.conversation.ContentSeverity;
import dev.otectus.mcaconversations.conversation.ResourceOrigin;
import dev.otectus.mcaconversations.social.emotion.EmotionalState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Declarative 2.0.0 multi-turn social dialogue catalog ({@code data/<ns>/social_dialogues/*.json})
 * with predicate matching, schema validation, cyclic-reference detection, repetition suppression,
 * and deterministic selection for testing/debugging.
 */
public final class SocialDialogueCatalog {

    public static final SocialDialogueCatalog EMPTY = new SocialDialogueCatalog(List.of());
    public static final int MAX_NODES_PER_TOPIC = 32;
    public static final int MAX_RESPONSES_PER_NODE = 8;

    public record ResponseSpec(
            String id,
            String labelKey,
            String attitude,
            String nextNodeId,
            Map<String, Float> dimensionDeltas,
            Optional<String> emotionShift,
            Optional<String> memoryCategory,
            boolean endsConversation) {
    }

    public record NodeSpec(
            String id,
            String phraseKey,
            List<ResponseSpec> responses,
            List<String> contextVars) {
    }

    public record PredicateSpec(
            float minTrust,
            float maxResentment,
            float minFamiliarity,
            float minRespect,
            Set<String> emotions,
            Set<String> roles,
            Set<String> hobbies,
            Set<String> interests,
            Set<String> professions,
            Set<String> ages,
            Set<String> cultures,
            Set<String> requiredIntegrations,
            Map<String, Float> minPersonality,
            Optional<String> epistemicRequirement,
            Optional<String> audienceStandingCheck,
            Optional<String> skillVerbGate,
            Optional<Boolean> itemProvenanceCheck,
            Set<String> culturalClueOrRoot) {

        public static final PredicateSpec ALWAYS = new PredicateSpec(
                -1.0F, 1.0F, -1.0F, -1.0F,
                Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Map.of());

        /** Backwards-compatible 13-arg constructor defaulting Runecraft v2 conditions. */
        public PredicateSpec(
                float minTrust,
                float maxResentment,
                float minFamiliarity,
                float minRespect,
                Set<String> emotions,
                Set<String> roles,
                Set<String> hobbies,
                Set<String> interests,
                Set<String> professions,
                Set<String> ages,
                Set<String> cultures,
                Set<String> requiredIntegrations,
                Map<String, Float> minPersonality) {
            this(minTrust, maxResentment, minFamiliarity, minRespect,
                    emotions, roles, hobbies, interests, professions, ages, cultures,
                    requiredIntegrations, minPersonality,
                    Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Set.of());
        }
    }

    public record TopicEntry(
            String id,
            String domain,
            int schemaVersion,
            int weight,
            int cooldownDays,
            PredicateSpec predicate,
            String entryNodeId,
            Map<String, NodeSpec> nodes,
            DialoguePriorityTier priorityTier,
            boolean preserveWarmGreeting) {

        public TopicEntry(
                String id,
                String domain,
                int schemaVersion,
                int weight,
                int cooldownDays,
                PredicateSpec predicate,
                String entryNodeId,
                Map<String, NodeSpec> nodes) {
            this(id, domain, schemaVersion, weight, cooldownDays, predicate, entryNodeId, nodes,
                    DialoguePriorityTier.ORDINARY_CONVERSATION, false);
        }

        public Optional<NodeSpec> entryNode() {
            return Optional.ofNullable(nodes.get(entryNodeId));
        }

        public Optional<NodeSpec> node(String nodeId) {
            return nodeId == null ? Optional.empty() : Optional.ofNullable(nodes.get(nodeId));
        }
    }

    public record Permissions(boolean romance, Set<String> lanternTopics) {
        public static final Permissions NONE = new Permissions(false, Set.of());

        public boolean allows(TopicEntry topic) {
            if (topic.id().startsWith("social20_lantern_") && !lanternTopics.contains(topic.id())) return false;
            if (romance) return true;
            return !topic.domain().equals("romance") && !topic.id().equals("social20_romantic_courtship")
                    && topic.nodes().values().stream().flatMap(n -> n.responses().stream()).noneMatch(r ->
                    r.dimensionDeltas().containsKey("romantic_interest") || "romantic".equals(r.attitude()) || "flirt".equals(r.attitude()));
        }
    }

    public record EvaluationContext(
            float trust,
            float resentment,
            float familiarity,
            float respect,
            String emotion,
            Set<String> roles,
            Set<String> hobbies,
            Set<String> interests,
            String professionId,
            String ageGroup,
            String culturalBackground,
            Set<String> activeIntegrations,
            Map<String, Float> personality,
            Set<String> recentTopicIds,
            Optional<String> epistemicLevel,
            Map<String, String> audienceStandings,
            Map<String, Integer> skillDisciplines,
            boolean hasAuthenticCraftProvenance,
            Set<String> unlockedCulturalClues,
            Permissions permissions) {

        public EvaluationContext(
            float trust,
            float resentment,
            float familiarity,
            float respect,
            String emotion,
            Set<String> roles,
            Set<String> hobbies,
            Set<String> interests,
            String professionId,
            String ageGroup,
            String culturalBackground,
            Set<String> activeIntegrations,
            Map<String, Float> personality,
            Set<String> recentTopicIds,
            Optional<String> epistemicLevel,
            Map<String, String> audienceStandings,
            Map<String, Integer> skillDisciplines,
            boolean hasAuthenticCraftProvenance,
            Set<String> unlockedCulturalClues) {
            this(trust, resentment, familiarity, respect, emotion, roles, hobbies, interests,
                    professionId, ageGroup, culturalBackground, activeIntegrations, personality,
                    recentTopicIds, epistemicLevel, audienceStandings, skillDisciplines, hasAuthenticCraftProvenance,
                    unlockedCulturalClues, Permissions.NONE);
        }

        /** Backwards-compatible 14-arg constructor for pre-Runecraft-v2 callers. */
        public EvaluationContext(
                float trust,
                float resentment,
                float familiarity,
                float respect,
                String emotion,
                Set<String> roles,
                Set<String> hobbies,
                Set<String> interests,
                String professionId,
                String ageGroup,
                String culturalBackground,
                Set<String> activeIntegrations,
                Map<String, Float> personality,
                Set<String> recentTopicIds) {
            this(trust, resentment, familiarity, respect, emotion, roles, hobbies, interests,
                    professionId, ageGroup, culturalBackground, activeIntegrations, personality,
                    recentTopicIds, Optional.empty(), Map.of(), Map.of(), false, Set.of());
        }
    }

    public record ParseOutcome(SocialDialogueCatalog catalog, List<ContentProblem> problems) {
    }

    private final Map<String, TopicEntry> byId;

    private SocialDialogueCatalog(List<TopicEntry> entries) {
        Map<String, TopicEntry> map = new LinkedHashMap<>();
        for (TopicEntry entry : entries) {
            map.put(entry.id(), entry);
        }
        this.byId = Collections.unmodifiableMap(map);
    }

    public static SocialDialogueCatalog active() {
        SocialDialogueCatalog loaded = ContentOperation.bundle().socialDialogues();
        return loaded == null ? EMPTY : loaded;
    }

    public boolean isEmpty() {
        return byId.isEmpty();
    }

    public int size() {
        return byId.size();
    }

    public Optional<TopicEntry> topic(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(byId.get(id.trim().toLowerCase(Locale.ROOT)));
    }

    public List<TopicEntry> all() {
        return List.copyOf(byId.values());
    }

    public List<TopicEntry> inDomain(String domain) {
        if (domain == null || domain.isBlank()) {
            return List.of();
        }
        String norm = domain.trim().toLowerCase(Locale.ROOT);
        List<TopicEntry> out = new ArrayList<>();
        for (TopicEntry entry : byId.values()) {
            if (entry.domain().equals(norm)) {
                out.add(entry);
            }
        }
        return List.copyOf(out);
    }

    /** Deterministically selects an eligible topic using weighted scoring and repetition avoidance. */
    public Optional<TopicEntry> selectBest(EvaluationContext ctx, long seed) {
        if (ctx == null || byId.isEmpty()) {
            return Optional.empty();
        }
        List<TopicEntry> eligible = new ArrayList<>();
        List<TopicEntry> fallbackRepeats = new ArrayList<>();
        for (TopicEntry entry : byId.values()) {
            if (rejectionReason(entry, ctx).isEmpty()) {
                if (ctx.recentTopicIds() != null && ctx.recentTopicIds().contains(entry.id())) {
                    fallbackRepeats.add(entry);
                } else {
                    eligible.add(entry);
                }
            }
        }
        List<TopicEntry> pool = eligible.isEmpty() ? fallbackRepeats : eligible;
        if (pool.isEmpty()) {
            return Optional.empty();
        }
        long totalWeight = 0L;
        for (TopicEntry t : pool) {
            totalWeight += Math.max(1, t.weight());
        }
        long z = mix64(seed ^ (pool.size() * 0x9E3779B97F4A7C15L));
        long target = Math.floorMod(z, totalWeight);
        for (TopicEntry t : pool) {
            target -= Math.max(1, t.weight());
            if (target < 0L) {
                return Optional.of(t);
            }
        }
        return Optional.of(pool.get(pool.size() - 1));
    }

    /** Explains why a topic is rejected for diagnostics and {@code /conversations2 explain}. */
    public Optional<String> rejectionReason(TopicEntry entry, EvaluationContext ctx) {
        if (entry == null || ctx == null) {
            return Optional.of("missing_context");
        }
        if (!ctx.permissions().allows(entry)) return Optional.of("ineligible_speaker_or_relationship");
        PredicateSpec p = entry.predicate();
        if (ctx.trust() < p.minTrust()) {
            return Optional.of("trust_below_min:" + p.minTrust());
        }
        if (ctx.resentment() > p.maxResentment()) {
            return Optional.of("resentment_above_max:" + p.maxResentment());
        }
        if (ctx.familiarity() < p.minFamiliarity()) {
            return Optional.of("familiarity_below_min:" + p.minFamiliarity());
        }
        if (ctx.respect() < p.minRespect()) {
            return Optional.of("respect_below_min:" + p.minRespect());
        }
        if (!p.emotions().isEmpty() && !p.emotions().contains(norm(ctx.emotion()))) {
            return Optional.of("emotion_mismatch:" + ctx.emotion());
        }
        if (!p.roles().isEmpty() && disjoint(p.roles(), ctx.roles())) {
            return Optional.of("role_missing");
        }
        if (!p.hobbies().isEmpty() && disjoint(p.hobbies(), ctx.hobbies())) {
            return Optional.of("hobby_missing");
        }
        if (!p.interests().isEmpty() && disjoint(p.interests(), ctx.interests())) {
            return Optional.of("interest_missing");
        }
        if (!p.professions().isEmpty() && !p.professions().contains(norm(ctx.professionId()))) {
            return Optional.of("profession_mismatch:" + ctx.professionId());
        }
        if (!p.ages().isEmpty() && !p.ages().contains(norm(ctx.ageGroup()))) {
            return Optional.of("age_mismatch:" + ctx.ageGroup());
        }
        if (!p.cultures().isEmpty() && !p.cultures().contains(norm(ctx.culturalBackground()))) {
            return Optional.of("culture_mismatch:" + ctx.culturalBackground());
        }
        if (!p.requiredIntegrations().isEmpty()
                && (ctx.activeIntegrations() == null || !ctx.activeIntegrations().containsAll(p.requiredIntegrations()))) {
            return Optional.of("integration_missing");
        }
        for (Map.Entry<String, Float> req : p.minPersonality().entrySet()) {
            float actual = ctx.personality() == null ? 0.0F : ctx.personality().getOrDefault(req.getKey(), 0.0F);
            if (actual < req.getValue()) {
                return Optional.of("personality_below:" + req.getKey());
            }
        }
        if (p.epistemicRequirement().isPresent()) {
            String req = p.epistemicRequirement().get();
            String actual = ctx.epistemicLevel() == null ? "" : ctx.epistemicLevel().orElse("");
            if (!req.equalsIgnoreCase(actual)
                    && !("firsthand".equalsIgnoreCase(req) && "personally_witnessed".equalsIgnoreCase(actual))) {
                return Optional.of("epistemic_mismatch:" + req);
            }
        }
        if (p.audienceStandingCheck().isPresent()) {
            String spec = p.audienceStandingCheck().get();
            String[] parts = spec.split(":", 2);
            if (parts.length == 2) {
                String band = ctx.audienceStandings() == null ? "" : ctx.audienceStandings().getOrDefault(parts[0], "");
                if (!parts[1].equalsIgnoreCase(band)) {
                    return Optional.of("audience_standing_mismatch:" + spec);
                }
            }
        }
        if (p.skillVerbGate().isPresent()) {
            String gate = p.skillVerbGate().get();
            String[] parts = gate.split(":", 2);
            String disc = parts[0];
            int minLevel = 1;
            if (parts.length == 2) {
                minLevel = Integer.parseInt(parts[1]);
            }
            int actualLevel = ctx.skillDisciplines() == null ? 0 : ctx.skillDisciplines().getOrDefault(disc, 0);
            if (actualLevel < minLevel) {
                return Optional.of("skill_verb_below:" + gate);
            }
        }
        if (p.itemProvenanceCheck().isPresent() && p.itemProvenanceCheck().get() && !ctx.hasAuthenticCraftProvenance()) {
            return Optional.of("authentic_craft_provenance_required");
        }
        if (!p.culturalClueOrRoot().isEmpty()
                && disjoint(p.culturalClueOrRoot(), ctx.unlockedCulturalClues())
                && !p.culturalClueOrRoot().contains(norm(ctx.culturalBackground()))) {
            return Optional.of("cultural_clue_missing");
        }
        return Optional.empty();
    }

    /** Hides topics automatically on reload when required integration providers or tags are absent. */
    public static boolean isAvailableForProviders(TopicEntry entry, Set<String> activeProviders) {
        if (entry == null) {
            return false;
        }
        Set<String> reqs = entry.predicate().requiredIntegrations();
        if (reqs.isEmpty()) {
            return true;
        }
        return activeProviders != null && activeProviders.containsAll(reqs);
    }

    public List<TopicEntry> visibleTopics(Set<String> activeProviders) {
        List<TopicEntry> out = new ArrayList<>();
        for (TopicEntry entry : byId.values()) {
            if (isAvailableForProviders(entry, activeProviders)) {
                out.add(entry);
            }
        }
        return List.copyOf(out);
    }

    public static ParseOutcome parseAndValidate(Map<ResourceOrigin, JsonObject> documents) {
        List<TopicEntry> parsed = new ArrayList<>();
        List<ContentProblem> problems = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();

        for (Map.Entry<ResourceOrigin, JsonObject> doc : documents.entrySet()) {
            ResourceOrigin origin = doc.getKey();
            JsonObject root = doc.getValue();
            try {
                SocialDialogueSchema.root(root);
            } catch (IllegalArgumentException ex) {
                problems.add(ContentProblem.of(ContentSection.SOCIAL_DIALOGUES, origin, "", "topics",
                        ContentSeverity.REFUSED, root != null && root.has("topics") && !root.get("topics").isJsonObject()
                                ? "section_wrong_shape" : "invalid_root", ex.getMessage()));
                continue;
            }
            for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("topics").entrySet()) {
                if (!entry.getValue().isJsonObject()) {
                    problems.add(ContentProblem.of(ContentSection.SOCIAL_DIALOGUES, origin, entry.getKey(),
                            "topics." + entry.getKey(), ContentSeverity.REFUSED, "entry_not_an_object",
                            "Topic entry '" + entry.getKey() + "' must be a JSON object"));
                    continue;
                }
                String topicId = norm(entry.getKey());
                if (topicId.isEmpty()) {
                    problems.add(ContentProblem.of(ContentSection.SOCIAL_DIALOGUES, origin, entry.getKey(), "",
                            ContentSeverity.REFUSED, "blank_topic_id", "Topic id must not be blank"));
                    continue;
                }
                if (!seenIds.add(topicId)) {
                    problems.add(ContentProblem.of(ContentSection.SOCIAL_DIALOGUES, origin, topicId, "",
                            ContentSeverity.REFUSED, "duplicate_topic_id", "Duplicate social dialogue topic " + topicId));
                    continue;
                }
                try {
                    SocialDialogueSchema.topic(entry.getKey(), entry.getValue().getAsJsonObject());
                    parseTopic(origin, topicId, entry.getValue().getAsJsonObject(), parsed, problems);
                } catch (IllegalArgumentException ex) {
                    problems.add(ContentProblem.of(ContentSection.SOCIAL_DIALOGUES, origin, topicId,
                            "topics." + topicId, ContentSeverity.REFUSED, "invalid_topic", ex.getMessage()));
                }
            }
        }
        return new ParseOutcome(new SocialDialogueCatalog(parsed), List.copyOf(problems));
    }

    private static void parseTopic(
            ResourceOrigin origin,
            String topicId,
            JsonObject obj,
            List<TopicEntry> parsed,
            List<ContentProblem> problems) {
        String domain = obj.has("domain") ? norm(obj.get("domain").getAsString()) : "everyday";
        if (domain.isEmpty()) {
            domain = "everyday";
        }
        int schemaVersion = obj.has("schema_version") ? obj.get("schema_version").getAsInt() : 1;
        int weight = obj.has("weight") ? Math.max(1, obj.get("weight").getAsInt()) : 10;
        int cooldownDays = obj.has("cooldown_days") ? Math.max(0, obj.get("cooldown_days").getAsInt()) : 1;
        String entryNode = obj.has("entry_node") ? norm(obj.get("entry_node").getAsString()) : "start";

        PredicateSpec predicate = obj.has("conditions") && obj.get("conditions").isJsonObject()
                ? parsePredicate(obj.getAsJsonObject("conditions"))
                : PredicateSpec.ALWAYS;

        if (!obj.has("nodes") || !obj.get("nodes").isJsonObject()) {
            problems.add(ContentProblem.of(ContentSection.SOCIAL_DIALOGUES, origin, topicId, "nodes",
                    ContentSeverity.REFUSED, "missing_nodes", "Social dialogue topic requires a 'nodes' object"));
            return;
        }
        JsonObject nodesObj = obj.getAsJsonObject("nodes");
        if (nodesObj.size() > MAX_NODES_PER_TOPIC || nodesObj.size() == 0) {
            problems.add(ContentProblem.of(ContentSection.SOCIAL_DIALOGUES, origin, topicId, "nodes",
                    ContentSeverity.REFUSED, "invalid_node_count",
                    "Nodes must be between 1 and " + MAX_NODES_PER_TOPIC));
            return;
        }
        Map<String, NodeSpec> nodes = new LinkedHashMap<>();
        boolean validNodes = true;
        for (Map.Entry<String, JsonElement> nodeEntry : nodesObj.entrySet()) {
            String nodeId = norm(nodeEntry.getKey());
            if (!nodeEntry.getValue().isJsonObject()) {
                validNodes = false;
                problems.add(ContentProblem.of(ContentSection.SOCIAL_DIALOGUES, origin, topicId, "nodes." + nodeId,
                        ContentSeverity.REFUSED, "invalid_node", "Node must be a JSON object"));
                continue;
            }
            NodeSpec parsedNode = parseNode(origin, topicId, nodeId, nodeEntry.getValue().getAsJsonObject(), problems);
            if (parsedNode == null) {
                validNodes = false;
            } else {
                nodes.put(nodeId, parsedNode);
            }
        }
        if (!validNodes) {
            return;
        }
        if (!nodes.containsKey(entryNode)) {
            problems.add(ContentProblem.of(ContentSection.SOCIAL_DIALOGUES, origin, topicId, "entry_node",
                    ContentSeverity.REFUSED, "missing_entry_node",
                    "Entry node '" + entryNode + "' is not defined in nodes"));
            return;
        }
        // Validate missing node references and acyclic branching paths.
        for (NodeSpec node : nodes.values()) {
            for (ResponseSpec resp : node.responses()) {
                if (!resp.endsConversation() && !resp.nextNodeId().isEmpty() && !nodes.containsKey(resp.nextNodeId())) {
                    problems.add(ContentProblem.of(ContentSection.SOCIAL_DIALOGUES, origin, topicId,
                            "nodes." + node.id() + ".responses." + resp.id(),
                            ContentSeverity.REFUSED, "missing_node_reference",
                            "Next node '" + resp.nextNodeId() + "' does not exist"));
                    return;
                }
            }
        }
        if (nodes.keySet().stream().anyMatch(id -> hasCycle(nodes, id))) {
            problems.add(ContentProblem.of(ContentSection.SOCIAL_DIALOGUES, origin, topicId, "nodes",
                    ContentSeverity.REFUSED, "cyclic_node_reference",
                    "Detected cycle in topic with entry_node '" + entryNode + "'"));
            return;
        }
        DialoguePriorityTier priorityTier = obj.has("priority_tier")
                ? parsePriorityTier(obj.get("priority_tier").getAsString())
                : DialoguePriorityTier.ORDINARY_CONVERSATION;
        boolean preserveWarmGreeting = obj.has("preserve_warm_greeting") && obj.get("preserve_warm_greeting").getAsBoolean();
        parsed.add(new TopicEntry(topicId, domain, schemaVersion, weight, cooldownDays, predicate, entryNode,
                Collections.unmodifiableMap(nodes), priorityTier, preserveWarmGreeting));
    }

    private static DialoguePriorityTier parsePriorityTier(String raw) {
        if (raw == null || raw.isBlank()) {
            return DialoguePriorityTier.ORDINARY_CONVERSATION;
        }
        for (DialoguePriorityTier tier : DialoguePriorityTier.values()) {
            if (tier.name().equalsIgnoreCase(raw.trim())) {
                return tier;
            }
        }
        return DialoguePriorityTier.ORDINARY_CONVERSATION;
    }

    private static NodeSpec parseNode(
            ResourceOrigin origin,
            String topicId,
            String nodeId,
            JsonObject obj,
            List<ContentProblem> problems) {
        String phrase = obj.has("phrase") ? obj.get("phrase").getAsString().trim() : "";
        if (phrase.isEmpty()) {
            problems.add(ContentProblem.of(ContentSection.SOCIAL_DIALOGUES, origin, topicId,
                    "nodes." + nodeId + ".phrase", ContentSeverity.REFUSED, "missing_phrase",
                    "Node requires a non-blank 'phrase' translation key"));
            return null;
        }
        List<String> contextVars = readStringList(obj, "context_vars", 16);
        List<ResponseSpec> responses = new ArrayList<>();
        if (obj.has("responses") && obj.get("responses").isJsonArray()) {
            JsonArray arr = obj.getAsJsonArray("responses");
            if (arr.size() > MAX_RESPONSES_PER_NODE) {
                problems.add(ContentProblem.of(ContentSection.SOCIAL_DIALOGUES, origin, topicId,
                        "nodes." + nodeId + ".responses", ContentSeverity.REFUSED, "too_many_responses",
                        "Exceeded max responses per node (" + MAX_RESPONSES_PER_NODE + ")"));
                return null;
            }
            for (int i = 0; i < arr.size(); i++) {
                JsonElement el = arr.get(i);
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject rObj = el.getAsJsonObject();
                String rId = rObj.has("id") ? norm(rObj.get("id").getAsString()) : "choice_" + i;
                String labelKey = rObj.has("label") ? rObj.get("label").getAsString().trim() : "";
                if (labelKey.isEmpty()) {
                    problems.add(ContentProblem.of(ContentSection.SOCIAL_DIALOGUES, origin, topicId,
                            "nodes." + nodeId + ".responses." + rId, ContentSeverity.REFUSED,
                            "missing_response_label", "Response requires a non-blank 'label' translation key"));
                    return null;
                }
                String attitude = rObj.has("attitude") ? norm(rObj.get("attitude").getAsString()) : "friendly";
                String nextNode = rObj.has("next") ? norm(rObj.get("next").getAsString()) : "";
                boolean ends = rObj.has("end") && rObj.get("end").getAsBoolean();
                Map<String, Float> deltas = new HashMap<>();
                if (rObj.has("deltas") && rObj.get("deltas").isJsonObject()) {
                    rObj.getAsJsonObject("deltas").entrySet().forEach(d -> {
                        if (d.getValue().isJsonPrimitive()) {
                            deltas.put(norm(d.getKey()), d.getValue().getAsFloat());
                        }
                    });
                }
                Optional<String> emotionShift = rObj.has("emotion")
                        ? Optional.of(norm(rObj.get("emotion").getAsString())).filter(s -> !s.isEmpty())
                        : Optional.empty();
                if (emotionShift.isPresent() && EmotionalState.byKey(emotionShift.get()).isEmpty()) {
                    problems.add(ContentProblem.of(ContentSection.SOCIAL_DIALOGUES, origin, topicId,
                            "nodes." + nodeId + ".responses." + rId + ".emotion",
                            ContentSeverity.REFUSED, "unknown_emotion",
                            "Unknown emotional state '" + emotionShift.get() + "'"));
                    return null;
                }
                Optional<String> memoryCategory = rObj.has("memory")
                        ? Optional.of(norm(rObj.get("memory").getAsString())).filter(s -> !s.isEmpty())
                        : Optional.empty();
                if (memoryCategory.isPresent() && !isValidMemoryCategory(memoryCategory.get())) {
                    problems.add(ContentProblem.of(ContentSection.SOCIAL_DIALOGUES, origin, topicId,
                            "nodes." + nodeId + ".responses." + rId + ".memory",
                            ContentSeverity.REFUSED, "unknown_memory_category",
                            "Unknown memory category '" + memoryCategory.get() + "'"));
                    return null;
                }
                responses.add(new ResponseSpec(rId, labelKey, attitude, nextNode,
                        Collections.unmodifiableMap(deltas), emotionShift, memoryCategory, ends || nextNode.isEmpty()));
            }
        }
        return new NodeSpec(nodeId, phrase, List.copyOf(responses), List.copyOf(contextVars));
    }

    private static PredicateSpec parsePredicate(JsonObject c) {
        Map<String, Float> minPersonality = new HashMap<>();
        if (c.has("min_personality") && c.get("min_personality").isJsonObject()) {
            c.getAsJsonObject("min_personality").entrySet().forEach(e -> {
                if (e.getValue().isJsonPrimitive()) {
                    minPersonality.put(norm(e.getKey()), e.getValue().getAsFloat());
                }
            });
        }
        return new PredicateSpec(
                c.has("min_trust") ? c.get("min_trust").getAsFloat() : -1.0F,
                c.has("max_resentment") ? c.get("max_resentment").getAsFloat() : 1.0F,
                c.has("min_familiarity") ? c.get("min_familiarity").getAsFloat() : -1.0F,
                c.has("min_respect") ? c.get("min_respect").getAsFloat() : -1.0F,
                readStringSet(c, "emotions"),
                readStringSet(c, "roles"),
                readStringSet(c, "hobbies"),
                readStringSet(c, "interests"),
                readStringSet(c, "professions"),
                readStringSet(c, "ages"),
                readStringSet(c, "cultures"),
                readStringSet(c, "required_integrations"),
                Collections.unmodifiableMap(minPersonality),
                c.has("epistemic_requirement") ? Optional.of(norm(c.get("epistemic_requirement").getAsString())).filter(s -> !s.isEmpty()) : Optional.empty(),
                c.has("audience_standing_check") ? Optional.of(norm(c.get("audience_standing_check").getAsString())).filter(s -> !s.isEmpty()) : Optional.empty(),
                c.has("skill_verb_gate") ? Optional.of(norm(c.get("skill_verb_gate").getAsString())).filter(s -> !s.isEmpty()) : Optional.empty(),
                c.has("item_provenance_check") && c.get("item_provenance_check").isJsonPrimitive()
                        ? Optional.of(c.get("item_provenance_check").getAsBoolean()) : Optional.empty(),
                readStringSet(c, "cultural_clue_or_root"));
    }

    private static boolean hasCycle(Map<String, NodeSpec> nodes, String start) {
        Map<String, Integer> color = new HashMap<>(); // 0=unvisited, 1=visiting, 2=done
        return dfsCycle(nodes, start, color);
    }

    private static boolean dfsCycle(Map<String, NodeSpec> nodes, String current, Map<String, Integer> color) {
        int state = color.getOrDefault(current, 0);
        if (state == 1) {
            return true;
        }
        if (state == 2) {
            return false;
        }
        color.put(current, 1);
        NodeSpec node = nodes.get(current);
        if (node != null) {
            for (ResponseSpec resp : node.responses()) {
                if (!resp.endsConversation() && !resp.nextNodeId().isEmpty()) {
                    if (dfsCycle(nodes, resp.nextNodeId(), color)) {
                        return true;
                    }
                }
            }
        }
        color.put(current, 2);
        return false;
    }

    private static boolean isValidMemoryCategory(String raw) {
        try {
            MemoryCategory.valueOf(raw.toUpperCase(Locale.ROOT));
            return true;
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    private static boolean disjoint(Set<String> required, Set<String> actual) {
        if (actual == null || actual.isEmpty()) {
            return true;
        }
        for (String req : required) {
            if (actual.contains(req)) {
                return false;
            }
        }
        return true;
    }

    private static Set<String> readStringSet(JsonObject obj, String key) {
        return Set.copyOf(new LinkedHashSet<>(readStringList(obj, key, 64)));
    }

    private static List<String> readStringList(JsonObject obj, String key, int max) {
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonArray()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (JsonElement e : obj.getAsJsonArray(key)) {
            if (e.isJsonPrimitive()) {
                String val = norm(e.getAsString());
                if (!val.isEmpty() && out.size() < max) {
                    out.add(val);
                }
            }
        }
        return out;
    }

    private static String norm(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
