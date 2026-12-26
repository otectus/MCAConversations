package dev.otectus.mcaconversations.social.dialogue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.otectus.mcaconversations.api.v1.model.DialoguePriorityTier;
import dev.otectus.mcaconversations.network.DialogueLimits;
import dev.otectus.mcaconversations.social.emotion.EmotionalState;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Structural checks run before Gson conversions, which would otherwise coerce invalid values. */
final class SocialDialogueSchema {
    private SocialDialogueSchema() {}

    static void root(JsonObject root) {
        require(root != null, "Expected object containing topics");
        fields(root, "$", "schema_version topics");
        require(object(root.get("topics"), "topics").size() > 0, "topics must not be empty");
    }

    static void topic(String id, JsonObject topic) {
        identifier("topic", id);
        fields(topic, id, "schema_version weight cooldown_days domain entry_node conditions nodes priority_tier preserve_warm_greeting");
        if (topic.has("priority_tier")) {
            DialoguePriorityTier.valueOf(topic.get("priority_tier").getAsString().toUpperCase(Locale.ROOT));
        }
        if (topic.has("conditions")) fields(topic.getAsJsonObject("conditions"), "conditions",
                "min_trust max_resentment min_familiarity min_respect emotions roles hobbies interests professions ages "
                + "cultures required_integrations min_personality epistemic_requirement audience_standing_check "
                + "skill_verb_gate item_provenance_check cultural_clue_or_root");
        if (!topic.has("nodes")) return;
        for (var node : topic.getAsJsonObject("nodes").entrySet()) {
            String path = "nodes." + node.getKey();
            identifier(path, node.getKey());
            JsonObject n = object(node.getValue(), path);
            fields(n, path, "phrase responses context_vars");
            if (!n.has("responses")) continue;
            Set<String> ids = new HashSet<>();
            int index = 0;
            for (var el : n.getAsJsonArray("responses")) {
                String at = path + ".responses[" + index + "]";
                JsonObject response = object(el, at);
                fields(response, at, "id label attitude next end deltas emotion memory");
                String choice = response.has("id") ? response.get("id").getAsString() : "choice_" + index;
                require(!choice.equals(SocialDialogueRunner.BACK_CHOICE_ID) && ids.add(choice),
                        at + " duplicate or reserved choice " + choice);
                require(!response.has("next") || !response.has("end") || !response.get("end").getAsBoolean(),
                        at + " cannot specify both end and next");
                if (response.has("deltas") && response.getAsJsonObject("deltas").has("romantic_interest")) {
                    require(response.has("attitude") && Set.of("romantic", "flirt").contains(response.get("attitude").getAsString()),
                            at + " romantic_interest requires a romantic or flirt attitude");
                }
                index++;
            }
        }
    }

    private static void fields(JsonObject obj, String path, String allowed) {
        Set<String> names = Set.of(allowed.split(" "));
        for (var field : obj.entrySet()) {
            String k = field.getKey();
            String at = path + "." + k;
            JsonElement v = field.getValue();
            require(names.contains(k), "Unexpected field " + at);
            switch (k) {
                case "topics", "conditions", "nodes" -> object(v, at);
                case "schema_version", "weight", "cooldown_days" -> {
                    double n = number(v, at);
                    require(n == Math.rint(n) && n >= ("cooldown_days".equals(k) ? 0 : 1)
                            && n <= ("schema_version".equals(k) ? 2 : Integer.MAX_VALUE), at + " invalid integer " + n);
                }
                case "min_trust", "max_resentment", "min_familiarity", "min_respect" -> {
                    double value = number(v, at);
                    require(value >= (k.equals("max_resentment") ? 0 : -1) && value <= 1, at + " outside relationship range");
                }
                case "audience_standing_check" -> require(string(v, at).matches("[a-z0-9_.-]+:[a-z0-9_.-]+"),
                        at + " expected audience:band");
                case "skill_verb_gate" -> {
                    String gate = string(v, at);
                    require(gate.matches("[a-z0-9_.-]+(:[0-9]{1,9})?"), at + " expected discipline or discipline:level");
                }
                case "attitude" -> require(Set.of("friendly", "reserved", "humorous", "sympathetic", "formal",
                        "curious", "confrontational", "playful", "warm", "supportive", "respectful", "romantic", "flirt")
                        .contains(string(v, at)), at + " unknown attitude " + v);
                case "item_provenance_check", "preserve_warm_greeting", "end" ->
                        require(v.isJsonPrimitive() && v.getAsJsonPrimitive().isBoolean(), at + " expected boolean");
                case "min_personality", "deltas" -> {
                    for (var delta : object(v, at).entrySet()) {
                        String key = delta.getKey();
                        identifier(at, key);
                        require(!k.equals("deltas") || RelationshipDimension.byKey(key).isPresent(), at + " unknown dimension " + key);
                        require(Math.abs(number(delta.getValue(), at + "." + key)) <= 1,
                                at + "." + key + " must be in [-1, 1]");
                    }
                }
                case "responses" -> require(v.isJsonArray(), at + " expected array");
                case "emotions", "roles", "hobbies", "interests", "professions", "ages", "cultures",
                        "required_integrations", "cultural_clue_or_root", "context_vars" -> {
                    int max = k.equals("context_vars") ? 16 : 64;
                    require(v.isJsonArray() && v.getAsJsonArray().size() <= max, at + " expected array of at most " + max);
                    for (var item : v.getAsJsonArray()) {
                        String value = string(item, at);
                        require(!k.equals("ages") || dev.otectus.mcaconversations.conversation.AgeGroup.parse(value).isPresent(),
                                at + " unknown age " + value);
                        require(!k.equals("roles") || dev.otectus.mcaconversations.social.relationship.RelationshipRole.byKey(value).isPresent(),
                                at + " unknown role " + value);
                        require(!k.equals("emotions") || EmotionalState.byKey(value).isPresent(), at + " unknown emotion " + value);
                    }
                }
                case "phrase", "label" -> require(string(v, at).matches("[A-Za-z0-9_./:-]+"), at + " invalid translation key");
                case "id", "next", "entry_node", "domain" -> identifier(at, string(v, at));
                default -> string(v, at);
            }
        }
    }

    private static String string(JsonElement e, String at) {
        require(e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() && !e.getAsString().isBlank(), at + " expected nonblank string");
        DialogueLimits.check(at, e.getAsString(), DialogueLimits.KEY);
        return e.getAsString();
    }

    private static double number(JsonElement e, String at) {
        require(e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber()
                && Float.isFinite(e.getAsFloat()), at + " expected finite number");
        return e.getAsDouble();
    }

    private static JsonObject object(JsonElement e, String at) {
        require(e != null && e.isJsonObject(), at + " expected object");
        return e.getAsJsonObject();
    }

    private static void identifier(String at, String value) {
        DialogueLimits.check(at, value, DialogueLimits.ID);
        require(value.matches("[a-z0-9_./-]+"), at + " invalid identifier " + value);
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalArgumentException(message);
    }
}
