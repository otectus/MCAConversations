package dev.otectus.mcaconversations.compat.supernatural.native_dialogue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.otectus.mcaconversations.network.DialogueLimits;
import dev.otectus.mcaconversations.compat.supernatural.SupernaturalIdentityResolver;
import dev.otectus.mcaconversations.compat.vampirism.VampirismSnapshot;
import dev.otectus.mcaconversations.compat.werewolves.WerewolvesSnapshot;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Data-driven dialogue definition for an eligible non-MCA supernatural NPC type
 * ({@code hunter}, {@code vampire}, or {@code werewolf_human}).
 */
public record NativeNpcDialoguePack(
        String npcType,
        String roleBadgeKey,
        Map<String, Node> nodes) {

    public record Conditions(
            Set<String> viewerPublicFactions,
            Optional<Boolean> viewerDisguised,
            Optional<Integer> viewerMinRank,
            Set<String> villageFactions,
            Optional<Boolean> villageContested,
            Optional<Boolean> fullMoon,
            Set<String> hasMemories,
            Set<String> missingMemories) {

        public static final Conditions ALWAYS = new Conditions(
                Set.of(), Optional.empty(), Optional.empty(),
                Set.of(), Optional.empty(), Optional.empty(),
                Set.of(), Set.of());

        public boolean matches(
                VampirismSnapshot vamp,
                WerewolvesSnapshot were,
                NativeNpcMemorySavedData.PairMemory memory) {
            VampirismSnapshot v = vamp == null ? VampirismSnapshot.ABSENT : vamp;
            WerewolvesSnapshot w = were == null ? WerewolvesSnapshot.ABSENT : were;

            if (!viewerPublicFactions.isEmpty()) {
                String vf = v.loaded() ? v.viewerPublicFaction()
                        : (w.viewerPublicWerewolf() ? VampirismSnapshot.FACTION_WEREWOLF : VampirismSnapshot.FACTION_NONE);
                if (!viewerPublicFactions.contains(vf.toLowerCase(Locale.ROOT))) {
                    return false;
                }
            }
            if (viewerDisguised.isPresent() && v.viewerDisguised() != viewerDisguised.get()) {
                return false;
            }
            if (viewerMinRank.isPresent() && v.viewerRank() < viewerMinRank.get()) {
                return false;
            }
            if (!villageFactions.isEmpty()
                    && !villageFactions.contains(v.villageControllingFaction().toLowerCase(Locale.ROOT))) {
                return false;
            }
            if (villageContested.isPresent() && v.villageContested() != villageContested.get()) {
                return false;
            }
            if (fullMoon.isPresent() && w.fullMoon() != fullMoon.get()) {
                return false;
            }
            if (!hasMemories.isEmpty()) {
                if (memory == null) {
                    return false;
                }
                for (String req : hasMemories) {
                    if (!memory.hasMemory(req)) {
                        return false;
                    }
                }
            }
            if (!missingMemories.isEmpty() && memory != null) {
                for (String forbid : missingMemories) {
                    if (memory.hasMemory(forbid)) {
                        return false;
                    }
                }
            }
            return true;
        }
    }

    public record PromptVariant(Conditions conditions, String promptKey) {
    }

    public record ReplyVariant(Conditions conditions, String replyKey) {
    }

    public record Choice(
            String id,
            String labelKey,
            Conditions conditions,
            long cooldownTicks,
            String memoryKey,
            List<ReplyVariant> replyVariants,
            String nextNode,
            boolean closeOnSelect) {

        public String resolveReplyKey(
                VampirismSnapshot vamp,
                WerewolvesSnapshot were,
                NativeNpcMemorySavedData.PairMemory memory) {
            for (ReplyVariant variant : replyVariants) {
                if (variant.conditions().matches(vamp, were, memory)) {
                    return variant.replyKey();
                }
            }
            return replyVariants.isEmpty() ? "" : replyVariants.get(replyVariants.size() - 1).replyKey();
        }
    }

    public record Node(
            String id,
            boolean allowBack,
            List<PromptVariant> prompts,
            List<Choice> choices) {

        public String resolvePromptKey(
                VampirismSnapshot vamp,
                WerewolvesSnapshot were,
                NativeNpcMemorySavedData.PairMemory memory) {
            for (PromptVariant variant : prompts) {
                if (variant.conditions().matches(vamp, were, memory)) {
                    return variant.promptKey();
                }
            }
            return prompts.isEmpty() ? "" : prompts.get(prompts.size() - 1).promptKey();
        }
    }

    public static Optional<String> npcTypeForKind(SupernaturalIdentityResolver.Kind kind) {
        if (kind == null) {
            return Optional.empty();
        }
        return switch (kind) {
            case NATIVE_VAMPIRISM_HUNTER -> Optional.of("hunter");
            case NATIVE_VAMPIRISM_VAMPIRE -> Optional.of("vampire");
            case NATIVE_WEREWOLF_HUMAN -> Optional.of("werewolf_human");
            default -> Optional.empty();
        };
    }

    public static NativeNpcDialoguePack fromJson(JsonObject root) {
        for (String field : root.keySet()) {
            if (!Set.of("npc_type", "role_badge", "nodes").contains(field))
                throw new IllegalArgumentException("Unexpected root field " + field);
        }
        String npcType = requireString(root, "npc_type");
        String roleBadgeKey = requireString(root, "role_badge");
        JsonObject nodesObj = root.getAsJsonObject("nodes");
        if (nodesObj == null || nodesObj.size() == 0) {
            throw new IllegalArgumentException("supernatural dialogue pack '" + npcType + "' defines no nodes");
        }
        if (!nodesObj.has("root")) throw new IllegalArgumentException("Missing root node in " + npcType);
        Map<String, Node> nodes = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : nodesObj.entrySet()) {
            String nodeId = entry.getKey();
            DialogueLimits.check("node " + nodeId, nodeId, DialogueLimits.ID);
            if (nodeId.isBlank()) throw new IllegalArgumentException("Blank node in " + npcType);
            Set<String> ids = new LinkedHashSet<>();
            JsonObject nObj = entry.getValue().getAsJsonObject();
            boolean allowBack = nObj.has("allow_back") && nObj.get("allow_back").getAsBoolean();
            List<PromptVariant> prompts = new ArrayList<>();
            if (nObj.has("prompts") && nObj.get("prompts").isJsonArray()) {
                for (JsonElement el : nObj.getAsJsonArray("prompts")) {
                    JsonObject po = el.getAsJsonObject();
                    Conditions cond = po.has("conditions")
                            ? parseConditions(po.getAsJsonObject("conditions"))
                            : Conditions.ALWAYS;
                    prompts.add(new PromptVariant(cond, requireString(po, "prompt")));
                }
            }
            if (prompts.isEmpty()) throw new IllegalArgumentException(nodeId + " requires prompts");
            if (nObj.has("choices") && (!nObj.get("choices").isJsonArray()
                    || nObj.getAsJsonArray("choices").size() > DialogueLimits.CHOICES))
                throw new IllegalArgumentException(nodeId + ".choices expected an array of at most " + DialogueLimits.CHOICES);
            List<Choice> choices = new ArrayList<>();
            if (nObj.has("choices") && nObj.get("choices").isJsonArray()) {
                for (JsonElement el : nObj.getAsJsonArray("choices")) {
                    JsonObject co = el.getAsJsonObject();
                    String id = requireString(co, "id");
                    if (id.equals("__back__") || !ids.add(id))
                        throw new IllegalArgumentException(nodeId + " reserved or duplicate choice " + id);
                    String label = requireString(co, "label");
                    Conditions cond = co.has("conditions")
                            ? parseConditions(co.getAsJsonObject("conditions"))
                            : Conditions.ALWAYS;
                    long cooldown = co.has("cooldown_ticks") ? co.get("cooldown_ticks").getAsLong() : 0L;
                    String memoryKey = co.has("memory") ? co.get("memory").getAsString() : "";
                    String nextNode = co.has("next_node") ? co.get("next_node").getAsString() : "";
                    boolean closeOnSelect = co.has("close_on_select") && co.get("close_on_select").getAsBoolean();
                    List<ReplyVariant> replies = new ArrayList<>();
                    if (co.has("replies") && co.get("replies").isJsonArray()) {
                        for (JsonElement rel : co.getAsJsonArray("replies")) {
                            JsonObject ro = rel.getAsJsonObject();
                            Conditions rCond = ro.has("conditions")
                                    ? parseConditions(ro.getAsJsonObject("conditions"))
                                    : Conditions.ALWAYS;
                            replies.add(new ReplyVariant(rCond, requireString(ro, "reply")));
                        }
                    }
                    if (!nextNode.isEmpty() && !nodesObj.has(nextNode))
                        throw new IllegalArgumentException(nodeId + "." + id + " unknown next node " + nextNode);
                    if (cooldown < 0 || cooldown > Integer.MAX_VALUE)
                        throw new IllegalArgumentException(nodeId + "." + id + " invalid cooldown_ticks");
                    DialogueLimits.check(nodeId + "." + id + ".memory", memoryKey, DialogueLimits.KEY);
                    choices.add(new Choice(id, label, cond, cooldown, memoryKey, List.copyOf(replies), nextNode, closeOnSelect));
                }
            }
            nodes.put(nodeId, new Node(nodeId, allowBack, List.copyOf(prompts), List.copyOf(choices)));
        }
        return new NativeNpcDialoguePack(npcType, roleBadgeKey, Map.copyOf(nodes));
    }

    private static Conditions parseConditions(JsonObject obj) {
        if (obj == null) {
            return Conditions.ALWAYS;
        }
        return new Conditions(
                readStringSet(obj, "viewer_public_faction"),
                optionalBool(obj, "viewer_disguised"),
                optionalInt(obj, "viewer_min_rank"),
                readStringSet(obj, "village_faction"),
                optionalBool(obj, "village_contested"),
                optionalBool(obj, "full_moon"),
                readStringSet(obj, "has_memory"),
                readStringSet(obj, "missing_memory"));
    }

    private static String requireString(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            throw new IllegalArgumentException("missing string '" + key + "'");
        }
        String value = obj.get(key).getAsString();
        if (!obj.getAsJsonPrimitive(key).isString() || !value.matches("[A-Za-z0-9_./:-]+"))
            throw new IllegalArgumentException("Invalid " + key + " " + value);
        DialogueLimits.check(key, value, key.equals("id") ? DialogueLimits.ID : DialogueLimits.KEY);
        return value;
    }

    private static Optional<Boolean> optionalBool(JsonObject obj, String key) {
        return obj.has(key) && !obj.get(key).isJsonNull()
                ? Optional.of(obj.get(key).getAsBoolean())
                : Optional.empty();
    }

    private static Optional<Integer> optionalInt(JsonObject obj, String key) {
        return obj.has(key) && !obj.get(key).isJsonNull()
                ? Optional.of(obj.get(key).getAsInt())
                : Optional.empty();
    }

    private static Set<String> readStringSet(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) {
            return Set.of();
        }
        JsonElement el = obj.get(key);
        Set<String> out = new LinkedHashSet<>();
        if (el.isJsonPrimitive()) {
            out.add(el.getAsString().trim().toLowerCase(Locale.ROOT));
        } else if (el.isJsonArray()) {
            JsonArray arr = el.getAsJsonArray();
            for (JsonElement item : arr) {
                out.add(item.getAsString().trim().toLowerCase(Locale.ROOT));
            }
        }
        return Set.copyOf(out);
    }
}
