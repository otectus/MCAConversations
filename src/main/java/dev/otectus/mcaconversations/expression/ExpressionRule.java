package dev.otectus.mcaconversations.expression;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.otectus.mcaconversations.conversation.ReactionSemantic;
import dev.otectus.mcaconversations.personality.Personalities;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * One data-driven mapping from a delivered occurrence to the profiles that may express it
 * (handoff §7.2), read from {@code data/<namespace>/conversation_expressions/<path>.json}.
 *
 * <p>A rule can narrow but never widen. Its {@code chance} never weakens a hard gate, its audience
 * may make an event more private but never public, and nothing it says reaches the conversation: a
 * rule picks a gesture, and a gesture is presentation. Matching is against facts the server already
 * settled — a semantic, whether the reply succeeded, the relationship band — never against the text
 * of a line, so translations, pooled variants and negation cannot change what a villager does.
 *
 * @param id       {@code namespace:path}, from the file
 * @param priority higher wins among the rules that match one event; ties fall to the id
 */
public record ExpressionRule(String id, ExpressionTrigger trigger, When when, int priority, boolean participantOnly,
                             double chance, ExpressionTrigger.Group cooldownGroup, int cooldownTicks,
                             List<Choice> choices) {

    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_CHOICES = 8;
    public static final int MAX_COOLDOWN_TICKS = 24_000;
    public static final int MAX_WEIGHT = 100;

    /** One weighted profile a rule may pick. */
    public record Choice(String profile, int weight) {
    }

    /**
     * The conditions, all optional and all conjunctive. An empty set means "any".
     *
     * @param semantics    the settled semantic keys this rule answers ({@link ReactionSemantic})
     * @param succeeded    whether the submission must have succeeded
     * @param bands        relationship band keys ({@code stranger}, {@code friend}, ...)
     * @param romantic     when present, whether the event must (true) or must not (false) be in an
     *                     eligible romantic context — adult, partner, no rupture
     * @param expressive   when present, the server's intensity policy this rule belongs to
     * @param personalities canonical personality ids, any of which matches
     * @param notPersonalities canonical personality ids, none of which may match
     * @param playerEmotes the Emotecraft emote UUIDs a {@code player_emote_observed} rule answers; required
     *                     (and only allowed) for that trigger, so a response is always an explicit mapping
     *                     of one known emote and never "anything a player did"
     */
    public record When(Set<String> semantics, Optional<Boolean> succeeded, Set<String> bands,
                       Optional<Boolean> romantic, Optional<Boolean> expressive, Set<String> personalities,
                       Set<String> notPersonalities, Set<UUID> playerEmotes) {

        public When {
            semantics = Set.copyOf(semantics);
            bands = Set.copyOf(bands);
            personalities = Set.copyOf(personalities);
            notPersonalities = Set.copyOf(notPersonalities);
            playerEmotes = Set.copyOf(playerEmotes);
        }

        /** Conditions for every trigger but {@code player_emote_observed}. */
        public When(Set<String> semantics, Optional<Boolean> succeeded, Set<String> bands, Optional<Boolean> romantic,
                    Optional<Boolean> expressive, Set<String> personalities, Set<String> notPersonalities) {
            this(semantics, succeeded, bands, romantic, expressive, personalities, notPersonalities, Set.of());
        }

        public boolean matches(ExpressionContext context) {
            if (!semantics.isEmpty() && (context.semantic().isEmpty() || !semantics.contains(context.semantic().get()))) {
                return false;
            }
            if (!playerEmotes.isEmpty()
                    && (context.observedEmote().isEmpty() || !playerEmotes.contains(context.observedEmote().get()))) {
                return false;
            }
            if (succeeded.isPresent() && succeeded.get() != context.succeeded()) {
                return false;
            }
            if (!bands.isEmpty() && !bands.contains(context.band())) {
                return false;
            }
            if (romantic.isPresent() && romantic.get() != context.romanticEligible()) {
                return false;
            }
            if (expressive.isPresent() && expressive.get() != context.expressivePolicy()) {
                return false;
            }
            if (!personalities.isEmpty() && !personalities.contains(context.personality())) {
                return false;
            }
            return !notPersonalities.contains(context.personality());
        }
    }

    public ExpressionRule {
        choices = List.copyOf(choices);
    }

    /** Whether this rule can name a profile for {@code context}; the trigger is checked by the caller's index. */
    public boolean matches(ExpressionContext context) {
        return when.matches(context);
    }

    public static ExpressionRule fromJson(String id, JsonObject json) {
        ExpressionJson.requireSchema(json, SCHEMA_VERSION);
        ExpressionJson.requireMatchingId(json, id);
        ExpressionJson.allowOnly(json, "schema_version", "id", "enabled", "trigger", "when", "priority",
                "audience", "chance", "cooldown_group", "cooldown_ticks", "choices", "comment");
        String triggerKey = json.has("trigger") ? json.get("trigger").getAsString() : "";
        ExpressionTrigger trigger = ExpressionTrigger.byKey(triggerKey)
                .orElseThrow(() -> new IllegalArgumentException("unknown trigger '" + triggerKey + "'"));
        When when = json.has("when") ? when(json.get("when")) : new When(Set.of(), Optional.empty(), Set.of(),
                Optional.empty(), Optional.empty(), Set.of(), Set.of());
        if (trigger == ExpressionTrigger.PLAYER_EMOTE_OBSERVED && when.playerEmotes().isEmpty()) {
            throw new IllegalArgumentException("a player_emote_observed rule must name the emotes it answers in"
                    + " when.player_emote, by UUID; a response to any emote at all is not an explicit mapping");
        }
        if (trigger != ExpressionTrigger.PLAYER_EMOTE_OBSERVED && !when.playerEmotes().isEmpty()) {
            throw new IllegalArgumentException("when.player_emote belongs to the player_emote_observed trigger only");
        }
        if (trigger == ExpressionTrigger.PLAYER_EMOTE_OBSERVED && !when.semantics().isEmpty()) {
            throw new IllegalArgumentException("a player_emote_observed rule matches emotes, not reply semantics");
        }
        int priority = json.has("priority") ? ExpressionJson.requireInt(json, "priority", 0, 100) : 50;
        boolean participantOnly = false;
        if (json.has("audience")) {
            String audience = json.get("audience").getAsString();
            switch (audience) {
                case "inherit_utterance" -> participantOnly = false;
                case "participant_only" -> participantOnly = true;
                default -> throw new IllegalArgumentException("audience must be inherit_utterance or participant_only;"
                        + " a rule may narrow who sees a gesture but never make a private one public");
            }
        }
        double chance = json.has("chance") ? ExpressionJson.requireDouble(json, "chance", 0.0D, 1.0D) : 1.0D;
        ExpressionTrigger.Group group = trigger.defaultGroup();
        if (json.has("cooldown_group")) {
            String raw = json.get("cooldown_group").getAsString();
            group = ExpressionTrigger.Group.byKey(raw)
                    .orElseThrow(() -> new IllegalArgumentException("unknown cooldown_group '" + raw + "'"));
        }
        int cooldown = json.has("cooldown_ticks")
                ? ExpressionJson.requireInt(json, "cooldown_ticks", 0, MAX_COOLDOWN_TICKS) : -1;
        JsonArray array = ExpressionJson.requireArray(json, "choices", 1, MAX_CHOICES);
        List<Choice> choices = new ArrayList<>(array.size());
        for (JsonElement element : array) {
            if (!element.isJsonObject()) {
                throw new IllegalArgumentException("every choice must be an object");
            }
            JsonObject choice = element.getAsJsonObject();
            ExpressionJson.allowOnly(choice, "profile", "weight");
            String profile = ExpressionJson.requireId(choice, "profile");
            int weight = choice.has("weight") ? ExpressionJson.requireInt(choice, "weight", 1, MAX_WEIGHT) : 1;
            choices.add(new Choice(profile, weight));
        }
        return new ExpressionRule(id, trigger, when, priority, participantOnly, chance, group, cooldown, choices);
    }

    private static When when(JsonElement element) {
        if (!element.isJsonObject()) {
            throw new IllegalArgumentException("when must be an object");
        }
        JsonObject json = element.getAsJsonObject();
        ExpressionJson.allowOnly(json, "semantic", "submission_succeeded", "utterance_kind", "band", "romantic",
                "intensity", "personality", "personality_not", "player_emote");
        Set<String> semantics = strings(json, "semantic");
        for (String semantic : semantics) {
            if (ReactionSemantic.byKey(semantic).isEmpty()) {
                throw new IllegalArgumentException("unknown semantic '" + semantic + "'");
            }
        }
        if (json.has("utterance_kind") && !"npc_line".equals(json.get("utterance_kind").getAsString())) {
            throw new IllegalArgumentException("utterance_kind must be npc_line: only a villager's own line is expressed");
        }
        Set<String> bands = strings(json, "band");
        for (String band : bands) {
            if (!BANDS.contains(band)) {
                throw new IllegalArgumentException("unknown band '" + band + "'");
            }
        }
        Optional<Boolean> expressive = Optional.empty();
        if (json.has("intensity")) {
            String intensity = json.get("intensity").getAsString();
            expressive = Optional.of(switch (intensity) {
                case "expressive" -> true;
                case "restrained" -> false;
                default -> throw new IllegalArgumentException("intensity must be restrained or expressive");
            });
        }
        Set<UUID> emotes = new LinkedHashSet<>();
        for (String raw : strings(json, "player_emote")) {
            try {
                emotes.add(UUID.fromString(raw));
            } catch (IllegalArgumentException malformed) {
                throw new IllegalArgumentException("player_emote '" + raw + "' is not a UUID; an emote is named by"
                        + " its Emotecraft UUID, never by its name");
            }
        }
        return new When(semantics,
                json.has("submission_succeeded") ? Optional.of(json.get("submission_succeeded").getAsBoolean())
                        : Optional.empty(),
                bands,
                json.has("romantic") ? Optional.of(json.get("romantic").getAsBoolean()) : Optional.empty(),
                expressive,
                canonical(strings(json, "personality")),
                canonical(strings(json, "personality_not")),
                emotes);
    }

    /** The relationship bands of {@code conversation.RelationshipBand}, by key. */
    static final Set<String> BANDS = Set.of("stranger", "acquaintance", "friend", "confidant", "partner", "family",
            "tense", "hostile");

    private static Set<String> strings(JsonObject json, String field) {
        if (!json.has(field)) {
            return Set.of();
        }
        Set<String> out = new LinkedHashSet<>();
        JsonElement element = json.get(field);
        if (element.isJsonArray()) {
            if (element.getAsJsonArray().size() > 32) {
                throw new IllegalArgumentException(field + " holds more than 32 entries");
            }
            for (JsonElement item : element.getAsJsonArray()) {
                out.add(item.getAsString().trim().toLowerCase(Locale.ROOT));
            }
        } else {
            out.add(element.getAsString().trim().toLowerCase(Locale.ROOT));
        }
        return out;
    }

    private static Set<String> canonical(Set<String> raw) {
        Set<String> out = new LinkedHashSet<>();
        for (String value : raw) {
            String canonical = Personalities.canonical(value);
            if (canonical.isEmpty()) {
                throw new IllegalArgumentException("unknown personality '" + value + "'");
            }
            out.add(canonical);
        }
        return out;
    }
}
