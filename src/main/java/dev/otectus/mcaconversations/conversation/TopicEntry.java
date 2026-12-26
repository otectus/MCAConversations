package dev.otectus.mcaconversations.conversation;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * One row of the conversation catalog: the machine-readable claim that a topic exists, where it is
 * entered, how deep it is allowed to be, and which durable state it is allowed to write.
 *
 * <p>The catalog is not a second dialogue engine — MCA's JSON stays authoritative for what actually
 * happens. The catalog exists so that "every shipped topic is a real conversation" is a statement
 * lint can check, and so arc ids, milestone ids and exclusive-choice groups are declared in one place
 * a typo cannot slip past (plan §4.5, §6.2).
 *
 * <p>Parse failures throw; the loader contains them per entry so one bad topic never takes down a
 * datapack reload.
 */
public record TopicEntry(String id,
                         String entryQuestion,
                         String entryAnswer,
                         DepthClass depth,
                         String returnQuestion,
                         Set<AgeGroup> ages,
                         Set<StanceFamily> requiredStanceFamilies,
                         boolean chatRequired,
                         Optional<Arc> arc,
                         Set<String> milestones,
                         Map<String, Set<String>> exclusiveGroups,
                         Optional<KingdomGateSpec> kingdomGate,
                         boolean civicContact,
                         boolean townstead,
                         boolean repeatable,
                         Optional<PlayerRole> playerRole,
                         Optional<FamilyRequirement> family,
                         boolean realmContact,
                         Set<String> mobcompatSpecies,
                         Set<String> mobcompatSurrenderStates,
                         boolean heartstead,
                         boolean vampirism,
                         boolean werewolves,
                         boolean romanticExpansion,
                         boolean socialExpansion,
                         Set<String> mobcompatSubRoles,
                         Set<String> mobcompatAdapters,
                         boolean kingdomAudience,
                         Optional<dev.otectus.mcaconversations.hub.HubDomain> hubDomain,
                         Optional<String> subGate) {

    /** Preserves 28-argument callers without explicit hub_domain or sub_gate metadata. */
    public TopicEntry(String id, String entryQuestion, String entryAnswer, DepthClass depth, String returnQuestion,
                      Set<AgeGroup> ages, Set<StanceFamily> requiredStanceFamilies, boolean chatRequired,
                      Optional<Arc> arc, Set<String> milestones, Map<String, Set<String>> exclusiveGroups,
                      Optional<KingdomGateSpec> kingdomGate, boolean civicContact, boolean townstead,
                      boolean repeatable, Optional<PlayerRole> playerRole, Optional<FamilyRequirement> family,
                      boolean realmContact, Set<String> mobcompatSpecies, Set<String> mobcompatSurrenderStates,
                      boolean heartstead, boolean vampirism, boolean werewolves,
                      boolean romanticExpansion, boolean socialExpansion,
                      Set<String> mobcompatSubRoles, Set<String> mobcompatAdapters, boolean kingdomAudience) {
        this(id, entryQuestion, entryAnswer, depth, returnQuestion, ages, requiredStanceFamilies, chatRequired,
                arc, milestones, exclusiveGroups, kingdomGate, civicContact, townstead, repeatable, playerRole, family,
                realmContact, mobcompatSpecies, mobcompatSurrenderStates,
                heartstead, vampirism, werewolves, romanticExpansion, socialExpansion,
                mobcompatSubRoles, mobcompatAdapters, kingdomAudience, Optional.empty(), Optional.empty());
    }

    /** Preserves 27-argument callers without kingdomAudience gating. */
    public TopicEntry(String id, String entryQuestion, String entryAnswer, DepthClass depth, String returnQuestion,
                      Set<AgeGroup> ages, Set<StanceFamily> requiredStanceFamilies, boolean chatRequired,
                      Optional<Arc> arc, Set<String> milestones, Map<String, Set<String>> exclusiveGroups,
                      Optional<KingdomGateSpec> kingdomGate, boolean civicContact, boolean townstead,
                      boolean repeatable, Optional<PlayerRole> playerRole, Optional<FamilyRequirement> family,
                      boolean realmContact, Set<String> mobcompatSpecies, Set<String> mobcompatSurrenderStates,
                      boolean heartstead, boolean vampirism, boolean werewolves,
                      boolean romanticExpansion, boolean socialExpansion,
                      Set<String> mobcompatSubRoles, Set<String> mobcompatAdapters) {
        this(id, entryQuestion, entryAnswer, depth, returnQuestion, ages, requiredStanceFamilies, chatRequired,
                arc, milestones, exclusiveGroups, kingdomGate, civicContact, townstead, repeatable, playerRole, family,
                realmContact, mobcompatSpecies, mobcompatSurrenderStates,
                heartstead, vampirism, werewolves, romanticExpansion, socialExpansion,
                mobcompatSubRoles, mobcompatAdapters, false);
    }

    /** Preserves 25-argument callers without subrole/adapter gating. */
    public TopicEntry(String id, String entryQuestion, String entryAnswer, DepthClass depth, String returnQuestion,
                      Set<AgeGroup> ages, Set<StanceFamily> requiredStanceFamilies, boolean chatRequired,
                      Optional<Arc> arc, Set<String> milestones, Map<String, Set<String>> exclusiveGroups,
                      Optional<KingdomGateSpec> kingdomGate, boolean civicContact, boolean townstead,
                      boolean repeatable, Optional<PlayerRole> playerRole, Optional<FamilyRequirement> family,
                      boolean realmContact, Set<String> mobcompatSpecies, Set<String> mobcompatSurrenderStates,
                      boolean heartstead, boolean vampirism, boolean werewolves,
                      boolean romanticExpansion, boolean socialExpansion) {
        this(id, entryQuestion, entryAnswer, depth, returnQuestion, ages, requiredStanceFamilies, chatRequired,
                arc, milestones, exclusiveGroups, kingdomGate, civicContact, townstead, repeatable, playerRole, family,
                realmContact, mobcompatSpecies, mobcompatSurrenderStates,
                heartstead, vampirism, werewolves, romanticExpansion, socialExpansion, Set.of(), Set.of());
    }

    /** A topic preserving 24-argument callers without Social Expansion gating. */
    public TopicEntry(String id, String entryQuestion, String entryAnswer, DepthClass depth, String returnQuestion,
                      Set<AgeGroup> ages, Set<StanceFamily> requiredStanceFamilies, boolean chatRequired,
                      Optional<Arc> arc, Set<String> milestones, Map<String, Set<String>> exclusiveGroups,
                      Optional<KingdomGateSpec> kingdomGate, boolean civicContact, boolean townstead,
                      boolean repeatable, Optional<PlayerRole> playerRole, Optional<FamilyRequirement> family,
                      boolean realmContact, Set<String> mobcompatSpecies, Set<String> mobcompatSurrenderStates,
                      boolean heartstead, boolean vampirism, boolean werewolves, boolean romanticExpansion) {
        this(id, entryQuestion, entryAnswer, depth, returnQuestion, ages, requiredStanceFamilies, chatRequired,
                arc, milestones, exclusiveGroups, kingdomGate, civicContact, townstead, repeatable, playerRole, family,
                realmContact, mobcompatSpecies, mobcompatSurrenderStates,
                heartstead, vampirism, werewolves, romanticExpansion, false);
    }

    /** A topic preserving older 23-argument callers without Romantic Expansion gating. */
    public TopicEntry(String id, String entryQuestion, String entryAnswer, DepthClass depth, String returnQuestion,
                      Set<AgeGroup> ages, Set<StanceFamily> requiredStanceFamilies, boolean chatRequired,
                      Optional<Arc> arc, Set<String> milestones, Map<String, Set<String>> exclusiveGroups,
                      Optional<KingdomGateSpec> kingdomGate, boolean civicContact, boolean townstead,
                      boolean repeatable, Optional<PlayerRole> playerRole, Optional<FamilyRequirement> family,
                      boolean realmContact, Set<String> mobcompatSpecies, Set<String> mobcompatSurrenderStates,
                      boolean heartstead, boolean vampirism, boolean werewolves) {
        this(id, entryQuestion, entryAnswer, depth, returnQuestion, ages, requiredStanceFamilies, chatRequired,
                arc, milestones, exclusiveGroups, kingdomGate, civicContact, townstead, repeatable, playerRole, family,
                realmContact, mobcompatSpecies, mobcompatSurrenderStates,
                heartstead, vampirism, werewolves, false, false);
    }

    /** A topic with no Heartstead, Vampirism, or Werewolves requirement, preserving older callers. */
    public TopicEntry(String id, String entryQuestion, String entryAnswer, DepthClass depth, String returnQuestion,
                      Set<AgeGroup> ages, Set<StanceFamily> requiredStanceFamilies, boolean chatRequired,
                      Optional<Arc> arc, Set<String> milestones, Map<String, Set<String>> exclusiveGroups,
                      Optional<KingdomGateSpec> kingdomGate, boolean civicContact, boolean townstead,
                      boolean repeatable, Optional<PlayerRole> playerRole, Optional<FamilyRequirement> family,
                      boolean realmContact, Set<String> mobcompatSpecies, Set<String> mobcompatSurrenderStates,
                      boolean heartstead) {
        this(id, entryQuestion, entryAnswer, depth, returnQuestion, ages, requiredStanceFamilies, chatRequired,
                arc, milestones, exclusiveGroups, kingdomGate, civicContact, townstead, repeatable, playerRole, family,
                realmContact, mobcompatSpecies, mobcompatSurrenderStates,
                heartstead, false, false, false, false);
    }

    /** A topic with no Heartstead requirement, preserving all pre-2.0.3 callers. */
    public TopicEntry(String id, String entryQuestion, String entryAnswer, DepthClass depth, String returnQuestion,
                      Set<AgeGroup> ages, Set<StanceFamily> requiredStanceFamilies, boolean chatRequired,
                      Optional<Arc> arc, Set<String> milestones, Map<String, Set<String>> exclusiveGroups,
                      Optional<KingdomGateSpec> kingdomGate, boolean civicContact, boolean townstead,
                      boolean repeatable, Optional<PlayerRole> playerRole, Optional<FamilyRequirement> family,
                      boolean realmContact, Set<String> mobcompatSpecies, Set<String> mobcompatSurrenderStates) {
        this(id, entryQuestion, entryAnswer, depth, returnQuestion, ages, requiredStanceFamilies, chatRequired,
                arc, milestones, exclusiveGroups, kingdomGate, civicContact, townstead, repeatable, playerRole, family,
                realmContact, mobcompatSpecies, mobcompatSurrenderStates,
                false, false, false, false, false);
    }

    /** A topic with no MobCompat surrender-state restriction. */
    public TopicEntry(String id, String entryQuestion, String entryAnswer, DepthClass depth, String returnQuestion,
                      Set<AgeGroup> ages, Set<StanceFamily> requiredStanceFamilies, boolean chatRequired,
                      Optional<Arc> arc, Set<String> milestones, Map<String, Set<String>> exclusiveGroups,
                      Optional<KingdomGateSpec> kingdomGate, boolean civicContact, boolean townstead,
                      boolean repeatable, Optional<PlayerRole> playerRole, Optional<FamilyRequirement> family,
                      boolean realmContact, Set<String> mobcompatSpecies) {
        this(id, entryQuestion, entryAnswer, depth, returnQuestion, ages, requiredStanceFamilies, chatRequired,
                arc, milestones, exclusiveGroups, kingdomGate, civicContact, townstead, repeatable, playerRole, family,
                realmContact, mobcompatSpecies, Set.of());
    }

    /** A topic with no MobCompat species restriction. */
    public TopicEntry(String id, String entryQuestion, String entryAnswer, DepthClass depth, String returnQuestion,
                      Set<AgeGroup> ages, Set<StanceFamily> requiredStanceFamilies, boolean chatRequired,
                      Optional<Arc> arc, Set<String> milestones, Map<String, Set<String>> exclusiveGroups,
                      Optional<KingdomGateSpec> kingdomGate, boolean civicContact, boolean townstead,
                      boolean repeatable, Optional<PlayerRole> playerRole, Optional<FamilyRequirement> family,
                      boolean realmContact) {
        this(id, entryQuestion, entryAnswer, depth, returnQuestion, ages, requiredStanceFamilies, chatRequired,
                arc, milestones, exclusiveGroups, kingdomGate, civicContact, townstead, repeatable, playerRole, family,
                realmContact, Set.of());
    }

    /** A topic with no MCA: Kingdoms realm requirement, as every topic before 1.8.4 was. */
    public TopicEntry(String id, String entryQuestion, String entryAnswer, DepthClass depth, String returnQuestion,
                      Set<AgeGroup> ages, Set<StanceFamily> requiredStanceFamilies, boolean chatRequired,
                      Optional<Arc> arc, Set<String> milestones, Map<String, Set<String>> exclusiveGroups,
                      Optional<KingdomGateSpec> kingdomGate, boolean civicContact, boolean townstead,
                      boolean repeatable, Optional<PlayerRole> playerRole, Optional<FamilyRequirement> family) {
        this(id, entryQuestion, entryAnswer, depth, returnQuestion, ages, requiredStanceFamilies, chatRequired,
                arc, milestones, exclusiveGroups, kingdomGate, civicContact, townstead, repeatable, playerRole, family, false);
    }

    /** A topic written from no particular family perspective, as every topic before 1.8.0 was. */
    public TopicEntry(String id, String entryQuestion, String entryAnswer, DepthClass depth, String returnQuestion,
                      Set<AgeGroup> ages, Set<StanceFamily> requiredStanceFamilies, boolean chatRequired,
                      Optional<Arc> arc, Set<String> milestones, Map<String, Set<String>> exclusiveGroups,
                      Optional<KingdomGateSpec> kingdomGate, boolean civicContact, boolean townstead,
                      boolean repeatable) {
        this(id, entryQuestion, entryAnswer, depth, returnQuestion, ages, requiredStanceFamilies, chatRequired,
                arc, milestones, exclusiveGroups, kingdomGate, civicContact, townstead, repeatable,
                Optional.empty(), Optional.empty());
    }

    /** A topic that is hidden once discussed to the end, as every topic before the flag existed. */
    public TopicEntry(String id, String entryQuestion, String entryAnswer, DepthClass depth, String returnQuestion,
                      Set<AgeGroup> ages, Set<StanceFamily> requiredStanceFamilies, boolean chatRequired,
                      Optional<Arc> arc, Set<String> milestones, Map<String, Set<String>> exclusiveGroups,
                      Optional<KingdomGateSpec> kingdomGate, boolean civicContact, boolean townstead) {
        this(id, entryQuestion, entryAnswer, depth, returnQuestion, ages, requiredStanceFamilies, chatRequired,
                arc, milestones, exclusiveGroups, kingdomGate, civicContact, townstead, false);
    }

    /** A topic with no Townstead requirement, as every topic before 1.8.0 was. */
    public TopicEntry(String id, String entryQuestion, String entryAnswer, DepthClass depth, String returnQuestion,
                      Set<AgeGroup> ages, Set<StanceFamily> requiredStanceFamilies, boolean chatRequired,
                      Optional<Arc> arc, Set<String> milestones, Map<String, Set<String>> exclusiveGroups,
                      Optional<KingdomGateSpec> kingdomGate, boolean civicContact) {
        this(id, entryQuestion, entryAnswer, depth, returnQuestion, ages, requiredStanceFamilies, chatRequired,
                arc, milestones, exclusiveGroups, kingdomGate, civicContact, false);
    }

    /** MCA's age vocabulary, minus {@code baby} — babies babble and are never catalog topics. */
    public static final Set<AgeGroup> AGE_GROUPS =
            Set.of(AgeGroup.TODDLER, AgeGroup.CHILD, AgeGroup.TEEN, AgeGroup.ADULT);

    /** Bare, dot-separated lowercase ids — the shape every arc, milestone and exclusive id must take. */
    public static final Pattern ID = Pattern.compile("[a-z0-9_]+(\\.[a-z0-9_]+)*");

    /** Highest arc stage any topic may declare; keeps ordered progressions bounded and lintable. */
    public static final int MAX_ARC_STAGE = 8;

    /**
     * An ordered, bounded progression that advances across separate conversations. Stage 0 means
     * "never started"; {@code maxStage} is the final stage and the clamp the store enforces.
     */
    public record Arc(String id, int maxStage) {
    }

    public static TopicEntry fromJson(String id, JsonObject json) {
        requireId(id, "topic id");
        if (!json.has("entry") || !json.get("entry").isJsonObject()) {
            throw new IllegalArgumentException("topic '" + id + "' requires an \"entry\" object");
        }
        JsonObject entry = json.getAsJsonObject("entry");
        String entryQuestion = requireString(entry, "question", id);
        String entryAnswer = requireString(entry, "answer", id);

        DepthClass depth = DepthClass.byKey(requireString(json, "depth", id))
                .orElseThrow(() -> new IllegalArgumentException(
                        "topic '" + id + "' has an unknown depth class"));
        String returnQuestion = requireString(json, "return_question", id);

        Set<AgeGroup> ages = new LinkedHashSet<>();
        for (JsonElement element : requireArray(json, "ages", id)) {
            String age = element.getAsString();
            ages.add(AgeGroup.parse(age).orElseThrow(() -> new IllegalArgumentException(
                    "topic '" + id + "' lists unknown age group '" + age + "'")));
        }
        if (ages.isEmpty()) {
            throw new IllegalArgumentException("topic '" + id + "' must list at least one age group");
        }

        Set<StanceFamily> families = new LinkedHashSet<>();
        for (JsonElement element : requireArray(json, "required_stance_families", id)) {
            String family = element.getAsString();
            families.add(StanceFamily.byKey(family).orElseThrow(() -> new IllegalArgumentException(
                    "topic '" + id + "' lists unknown stance family '" + family + "'")));
        }
        if (!families.contains(StanceFamily.EXIT)) {
            // Every node needs a graceful exit (plan §3.5); requiring it in the catalog means lint can
            // fail a topic that forgot one rather than discovering it as a dead end in play.
            throw new IllegalArgumentException("topic '" + id + "' must require the 'exit' stance family");
        }

        boolean chatRequired = !json.has("chat_required") || json.get("chat_required").getAsBoolean();

        Optional<Arc> arc = Optional.empty();
        if (json.has("arc") && json.get("arc").isJsonObject()) {
            JsonObject arcJson = json.getAsJsonObject("arc");
            String arcId = requireId(requireString(arcJson, "id", id), "arc id of topic '" + id + "'");
            int maxStage = arcJson.has("max_stage") ? arcJson.get("max_stage").getAsInt() : 0;
            if (maxStage < 1 || maxStage > MAX_ARC_STAGE) {
                throw new IllegalArgumentException(
                        "topic '" + id + "' declares arc max_stage " + maxStage + " outside 1.." + MAX_ARC_STAGE);
            }
            arc = Optional.of(new Arc(arcId, maxStage));
        }

        Set<String> milestones = new LinkedHashSet<>();
        if (json.has("milestones")) {
            for (JsonElement element : json.getAsJsonArray("milestones")) {
                milestones.add(requireId(element.getAsString(), "milestone id of topic '" + id + "'"));
            }
        }

        Map<String, Set<String>> exclusiveGroups = new LinkedHashMap<>();
        if (json.has("exclusive_groups") && json.get("exclusive_groups").isJsonObject()) {
            JsonObject groups = json.getAsJsonObject("exclusive_groups");
            for (String group : groups.keySet()) {
                requireId(group, "exclusive group of topic '" + id + "'");
                Set<String> members = new LinkedHashSet<>();
                for (JsonElement element : groups.getAsJsonArray(group)) {
                    members.add(requireId(element.getAsString(),
                            "member of exclusive group '" + group + "' in topic '" + id + "'"));
                }
                if (members.size() < 2) {
                    throw new IllegalArgumentException("exclusive group '" + group + "' in topic '" + id
                            + "' needs at least two mutually exclusive members");
                }
                exclusiveGroups.put(group, Set.copyOf(members));
            }
        }

        Optional<KingdomGateSpec> kingdomGate = json.has("kingdom_gate")
                ? Optional.of(KingdomGateSpec.fromJson(json.get("kingdom_gate")))
                : Optional.empty();
        // A strict boolean: getAsBoolean() reads 1, "yes" or any typo as false, which would silently
        // turn a civic-only topic into one offered to everybody.
        boolean civicContact = false;
        if (json.has("civic_contact")) {
            JsonElement flag = json.get("civic_contact");
            if (!flag.isJsonPrimitive() || !flag.getAsJsonPrimitive().isBoolean()) {
                throw new IllegalArgumentException("topic '" + id + "' has a non-boolean \"civic_contact\"");
            }
            civicContact = flag.getAsBoolean();
        }
        // Offered only while Townstead's content is live (1.8.0). Strict for the same reason.
        boolean townstead = false;
        if (json.has("townstead")) {
            JsonElement flag = json.get("townstead");
            if (!flag.isJsonPrimitive() || !flag.getAsJsonPrimitive().isBoolean()) {
                throw new IllegalArgumentException("topic '" + id + "' has a non-boolean \"townstead\"");
            }
            townstead = flag.getAsBoolean();
        }
        // Never hidden by hideExhaustedTopics: its lines come from what is happening now, not from a
        // story that can be told once. Strict for the same reason as the flags above.
        boolean repeatable = false;
        if (json.has("repeatable")) {
            JsonElement flag = json.get("repeatable");
            if (!flag.isJsonPrimitive() || !flag.getAsJsonPrimitive().isBoolean()) {
                throw new IllegalArgumentException("topic '" + id + "' has a non-boolean \"repeatable\"");
            }
            repeatable = flag.getAsBoolean();
        }

        // What the player is to the speaker (1.8.0, feedback remediation §2.3): the perspective the
        // topic is written from, enforced by TopicGate against MCA's family tree. Strict, because a
        // typo here would silently offer a child's lines to a parent.
        Optional<PlayerRole> playerRole = Optional.empty();
        if (json.has("player_role")) {
            JsonElement role = json.get("player_role");
            if (!role.isJsonPrimitive() || !role.getAsJsonPrimitive().isString()) {
                throw new IllegalArgumentException("topic '" + id + "' has a non-string \"player_role\"");
            }
            playerRole = Optional.of(PlayerRole.byKey(role.getAsString()).orElseThrow(() ->
                    new IllegalArgumentException("topic '" + id + "' player_role must be one of parent, child, "
                            + "sibling, spouse (got '" + role.getAsString() + "')")));
        }
        // Who the speaker's own family must include, e.g. {"has": "children"} (1.8.0).
        Optional<FamilyRequirement> family = json.has("family")
                ? Optional.of(FamilyRequirement.fromJson(json.get("family")))
                : Optional.empty();

        // Offered only to a viewer an MCA: Kingdoms realm's people will hear (1.8.4). Strict for the same reason.
        boolean realmContact = false;
        if (json.has("realm_contact")) {
            JsonElement flag = json.get("realm_contact");
            if (!flag.isJsonPrimitive() || !flag.getAsJsonPrimitive().isBoolean()) {
                throw new IllegalArgumentException("topic '" + id + "' has a non-boolean \"realm_contact\"");
            }
            realmContact = flag.getAsBoolean();
        }
        boolean kingdomAudience = false;
        if (json.has("kingdom_audience")) {
            JsonElement flag = json.get("kingdom_audience");
            if (!flag.isJsonPrimitive() || !flag.getAsJsonPrimitive().isBoolean()) {
                throw new IllegalArgumentException("topic '" + id + "' has a non-boolean \"kingdom_audience\"");
            }
            kingdomAudience = flag.getAsBoolean();
        }

        // Offered only for specific MCA: Mob Compatibility species.
        Set<String> mobcompatSpecies = new LinkedHashSet<>();
        if (json.has("mobcompat_species")) {
            for (JsonElement element : requireArray(json, "mobcompat_species", id)) {
                if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
                    throw new IllegalArgumentException("topic '" + id + "' mobcompat_species entries must be strings");
                }
                String sp = element.getAsString().trim().toLowerCase(java.util.Locale.ROOT);
                if (dev.otectus.mcaconversations.compat.mobcompat.MobCompatSpecies.byId(sp).isEmpty()) {
                    throw new IllegalArgumentException(
                            "topic '" + id + "' lists unknown mobcompat_species '" + sp + "'");
                }
                mobcompatSpecies.add(sp);
            }
        }

        // Offered only when MobCompat 0.4.0 surrender/redemption state matches (e.g. calmly_surrendered, redeemed).
        Set<String> mobcompatSurrenderStates = new LinkedHashSet<>();
        if (json.has("mobcompat_surrender_state")) {
            for (JsonElement element : requireArray(json, "mobcompat_surrender_state", id)) {
                if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
                    throw new IllegalArgumentException(
                            "topic '" + id + "' mobcompat_surrender_state entries must be strings");
                }
                String token = element.getAsString().trim().toLowerCase(java.util.Locale.ROOT);
                if (!ALLOWED_SURRENDER_STATES.contains(token)) {
                    throw new IllegalArgumentException(
                            "topic '" + id + "' lists unknown mobcompat_surrender_state '" + token + "'");
                }
                mobcompatSurrenderStates.add(token);
            }
        }

        boolean heartstead = false;
        if (json.has("heartstead")) {
            JsonElement flag = json.get("heartstead");
            if (!flag.isJsonPrimitive() || !flag.getAsJsonPrimitive().isBoolean()) {
                throw new IllegalArgumentException("topic '" + id + "' has a non-boolean \"heartstead\"");
            }
            heartstead = flag.getAsBoolean();
        }
        boolean vampirism = false;
        if (json.has("vampirism")) {
            JsonElement flag = json.get("vampirism");
            if (!flag.isJsonPrimitive() || !flag.getAsJsonPrimitive().isBoolean()) {
                throw new IllegalArgumentException("topic '" + id + "' has a non-boolean \"vampirism\"");
            }
            vampirism = flag.getAsBoolean();
        }
        boolean werewolves = false;
        if (json.has("werewolves")) {
            JsonElement flag = json.get("werewolves");
            if (!flag.isJsonPrimitive() || !flag.getAsJsonPrimitive().isBoolean()) {
                throw new IllegalArgumentException("topic '" + id + "' has a non-boolean \"werewolves\"");
            }
            werewolves = flag.getAsBoolean();
        }

        boolean romanticExpansion = false;
        if (json.has("romantic_expansion")) {
            JsonElement flag = json.get("romantic_expansion");
            if (!flag.isJsonPrimitive() || !flag.getAsJsonPrimitive().isBoolean()) {
                throw new IllegalArgumentException("topic '" + id + "' has a non-boolean \"romantic_expansion\"");
            }
            romanticExpansion = flag.getAsBoolean();
        }
        boolean socialExpansion = false;
        if (json.has("social_expansion")) {
            JsonElement flag = json.get("social_expansion");
            if (!flag.isJsonPrimitive() || !flag.getAsJsonPrimitive().isBoolean()) {
                throw new IllegalArgumentException("topic '" + id + "' has a non-boolean \"social_expansion\"");
            }
            socialExpansion = flag.getAsBoolean();
        }

        // Offered only for specific MCA: Mob Compatibility sub-roles or adapters (independent of species).
        Set<String> mobcompatSubRoles = new LinkedHashSet<>();
        if (json.has("mobcompat_subrole")) {
            for (JsonElement element : requireArray(json, "mobcompat_subrole", id)) {
                if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
                    throw new IllegalArgumentException("topic '" + id + "' mobcompat_subrole entries must be strings");
                }
                String sr = element.getAsString().trim().toLowerCase(java.util.Locale.ROOT);
                if (dev.otectus.mcaconversations.compat.mobcompat.MobCompatSubRole.byId(sr).isEmpty()) {
                    throw new IllegalArgumentException(
                            "topic '" + id + "' lists unknown mobcompat_subrole '" + sr + "'");
                }
                mobcompatSubRoles.add(sr);
            }
        }
        Set<String> mobcompatAdapters = new LinkedHashSet<>();
        if (json.has("mobcompat_adapter")) {
            for (JsonElement element : requireArray(json, "mobcompat_adapter", id)) {
                if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
                    throw new IllegalArgumentException("topic '" + id + "' mobcompat_adapter entries must be strings");
                }
                String ad = element.getAsString().trim().toLowerCase(java.util.Locale.ROOT);
                if (!ad.isEmpty()) {
                    mobcompatAdapters.add(ad);
                }
            }
        }

        Optional<dev.otectus.mcaconversations.hub.HubDomain> hubDomain = Optional.empty();
        if (json.has("hub_domain")) {
            JsonElement domainEl = json.get("hub_domain");
            if (!domainEl.isJsonPrimitive() || !domainEl.getAsJsonPrimitive().isString()) {
                throw new IllegalArgumentException("topic '" + id + "' has a non-string \"hub_domain\"");
            }
            String rawDomain = domainEl.getAsString();
            hubDomain = Optional.of(dev.otectus.mcaconversations.hub.HubDomain.byKey(rawDomain)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "topic '" + id + "' has unknown hub_domain '" + rawDomain + "'")));
        }

        Optional<String> subGate = Optional.empty();
        if (json.has("sub_gate")) {
            JsonElement gateEl = json.get("sub_gate");
            if (!gateEl.isJsonPrimitive() || !gateEl.getAsJsonPrimitive().isString()) {
                throw new IllegalArgumentException("topic '" + id + "' has a non-string \"sub_gate\"");
            }
            String normalizedGate = gateEl.getAsString().trim().toLowerCase(java.util.Locale.ROOT);
            if (!normalizedGate.isEmpty()) {
                subGate = Optional.of(normalizedGate);
            }
        }

        return new TopicEntry(id, entryQuestion, entryAnswer, depth, returnQuestion,
                Set.copyOf(ages), Set.copyOf(families), chatRequired, arc,
                Set.copyOf(milestones), Map.copyOf(exclusiveGroups), kingdomGate, civicContact, townstead,
                repeatable, playerRole, family, realmContact,
                Set.copyOf(mobcompatSpecies), Set.copyOf(mobcompatSurrenderStates),
                heartstead, vampirism, werewolves, romanticExpansion, socialExpansion,
                Set.copyOf(mobcompatSubRoles), Set.copyOf(mobcompatAdapters), kingdomAudience,
                hubDomain, subGate);
    }

    private static final Set<String> ALLOWED_SURRENDER_STATES = Set.of(
            "calmly_surrendered", "surrendered", "retaliating", "redeemed",
            "ever_surrendered", "betrayed", "triggered_by_player", "none");

    /** True when the topic is restricted to MCA: Mob Compatibility species, subrole, adapter, or surrender state. */
    public boolean mobcompatGated() {
        return !mobcompatSpecies.isEmpty() || !mobcompatSurrenderStates.isEmpty()
                || !mobcompatSubRoles.isEmpty() || !mobcompatAdapters.isEmpty();
    }

    /** True when the topic says what the player must be to the speaker, or what the speaker must have. */
    public boolean familyGated() {
        return playerRole.isPresent() || family.isPresent();
    }

    /**
     * True when this topic may be entered by a villager of the given age group. An
     * {@link AgeGroup#UNKNOWN} age passes no allow-list: an age we could not read is not an age we
     * may assume is old enough.
     */
    public boolean allowsAge(AgeGroup ageGroup) {
        return ageGroup != null && ageGroup != AgeGroup.UNKNOWN && ages.contains(ageGroup);
    }

    private static String requireString(JsonObject json, String field, String topicId) {
        if (!json.has(field) || json.get(field).getAsString().isBlank()) {
            throw new IllegalArgumentException("topic '" + topicId + "' requires a non-blank \"" + field + "\"");
        }
        return json.get(field).getAsString();
    }

    private static JsonArray requireArray(JsonObject json, String field, String topicId) {
        if (!json.has(field) || !json.get(field).isJsonArray()) {
            throw new IllegalArgumentException("topic '" + topicId + "' requires a \"" + field + "\" array");
        }
        return json.getAsJsonArray(field);
    }

    private static String requireId(String value, String what) {
        if (value == null || !ID.matcher(value).matches()) {
            throw new IllegalArgumentException(what + " must match " + ID.pattern() + " (got '" + value + "')");
        }
        return value;
    }
}
