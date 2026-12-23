package dev.otectus.mcaconversations.attention;

import com.google.gson.JsonObject;
import dev.otectus.mcaconversations.expression.ExpressionJson;

import java.util.Locale;
import java.util.Optional;

/**
 * One binding from a built-in candidate provider to a bubble (handoff §7.4), read from
 * {@code data/<namespace>/conversation_attention/<path>.json}.
 *
 * <p>A rule never fabricates an opportunity. The provider returns the source instance, its semantic
 * revision, the route and the most it may disclose; the rule chooses which of those it wants
 * ({@link #opportunity}), how to draw it, how it ranks and how long a snooze lasts — and can only
 * narrow disclosure, never widen it. For the built-in romance category the adult-speaker and romantic
 * eligibility requirements hold even if a rule omits them.
 *
 * @param opportunity provider-specific filter: an arc id for {@code arc_followup}, a need kind for
 *                    {@code townstead_need}, a hub domain for {@code known_situation}; empty means any
 * @param urgency     0–3, carried to the client to order its cull
 */
public record AttentionRule(String id, Provider provider, Optional<String> opportunity, AttentionCategory category,
                            int priority, PreviewDisclosure disclosure, boolean adultSpeaker, boolean romantic,
                            int snoozeTicks, Optional<String> invitationProfile, int urgency) {

    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_SNOOZE_TICKS = 72_000;

    /** The candidate providers this build has. A rule naming any other is skipped. */
    public enum Provider {
        /** A ready shared thread with an authored way back. */
        CONTINUATION("continuation"),
        /** A promise that has come due, on a thread with an authored route. */
        PROMISE_DUE("promise_due"),
        /** A live situation this player has not been told about. Always generic. */
        UNDISCLOSED_SITUATION("undisclosed_situation"),
        /** A situation this player knows about whose state has moved on since they last heard. */
        KNOWN_SITUATION("known_situation"),
        /** A topic arc whose next authored stage this pair has reached and not yet heard. */
        ARC_FOLLOWUP("arc_followup"),
        /** A Townstead need in crisis or deficit, with the state-aware care topic to discuss it. */
        TOWNSTEAD_NEED("townstead_need"),
        /** An actionable MCA: Kingdoms offer, covert brief, job payout, petition, or briefing. */
        KINGDOMS_AUDIENCE("kingdoms_audience");

        private final String key;

        Provider(String key) {
            this.key = key;
        }

        public String key() {
            return key;
        }

        public String id() {
            return AttentionCategory.NAMESPACE + ":" + key;
        }

        public static Optional<Provider> byId(String raw) {
            if (raw == null) {
                return Optional.empty();
            }
            for (Provider provider : values()) {
                if (provider.id().equals(raw.trim())) {
                    return Optional.of(provider);
                }
            }
            return Optional.empty();
        }
    }

    public AttentionRule {
        opportunity = opportunity == null ? Optional.empty() : opportunity;
        invitationProfile = invitationProfile == null ? Optional.empty() : invitationProfile;
        if (category == AttentionCategory.ROMANCE) {
            adultSpeaker = true;
            romantic = true;
        }
    }

    /** Whether this rule wants a candidate the provider produced for {@code opportunity}. */
    public boolean wants(String candidateOpportunity) {
        return opportunity.isEmpty() || opportunity.get().equals(candidateOpportunity);
    }

    public static AttentionRule fromJson(String id, JsonObject json) {
        ExpressionJson.requireSchema(json, SCHEMA_VERSION);
        ExpressionJson.requireMatchingId(json, id);
        ExpressionJson.allowOnly(json, "schema_version", "id", "enabled", "provider", "opportunity", "category",
                "priority", "preview_disclosure", "audience", "requirements", "novelty", "consume_on", "snooze_ticks",
                "invitation_profile", "urgency", "comment");
        String providerId = ExpressionJson.requireId(json, "provider");
        Provider provider = Provider.byId(providerId)
                .orElseThrow(() -> new IllegalArgumentException("unknown provider '" + providerId + "'"));
        String categoryId = ExpressionJson.requireId(json, "category");
        AttentionCategory category = AttentionCategory.byId(categoryId)
                .orElseThrow(() -> new IllegalArgumentException("unknown category '" + categoryId + "'"));
        Optional<String> opportunity = Optional.empty();
        if (json.has("opportunity")) {
            String raw = json.get("opportunity").getAsString().trim().toLowerCase(Locale.ROOT);
            int colon = raw.indexOf(':');
            String bare = colon >= 0 ? raw.substring(colon + 1) : raw;
            if (!bare.matches("[a-z0-9_.]{1,64}")) {
                throw new IllegalArgumentException("opportunity '" + raw + "' is not a simple id");
            }
            opportunity = Optional.of(bare);
        }
        int priority = json.has("priority") ? ExpressionJson.requireInt(json, "priority", 0, 100) : 50;
        PreviewDisclosure disclosure = PreviewDisclosure.GENERIC;
        if (json.has("preview_disclosure")) {
            String raw = json.get("preview_disclosure").getAsString();
            disclosure = PreviewDisclosure.byKey(raw)
                    .orElseThrow(() -> new IllegalArgumentException("unknown preview_disclosure '" + raw + "'"));
        }
        if (json.has("audience") && !"eligible_player".equals(json.get("audience").getAsString())) {
            throw new IllegalArgumentException("audience must be eligible_player: a signal is evaluated per player");
        }
        if (json.has("novelty") && !"source_semantic_revision".equals(json.get("novelty").getAsString())) {
            throw new IllegalArgumentException("novelty must be source_semantic_revision");
        }
        if (json.has("consume_on") && !"matching_line_delivered".equals(json.get("consume_on").getAsString())) {
            throw new IllegalArgumentException("consume_on must be matching_line_delivered");
        }
        boolean adult = false;
        boolean romantic = false;
        if (json.has("requirements")) {
            if (!json.get("requirements").isJsonObject()) {
                throw new IllegalArgumentException("requirements must be an object");
            }
            JsonObject requirements = json.getAsJsonObject("requirements");
            ExpressionJson.allowOnly(requirements, "adult_speaker", "romantic_eligibility", "available_route");
            adult = requirements.has("adult_speaker") && requirements.get("adult_speaker").getAsBoolean();
            romantic = requirements.has("romantic_eligibility") && requirements.get("romantic_eligibility").getAsBoolean();
            if (requirements.has("available_route") && !requirements.get("available_route").getAsBoolean()) {
                throw new IllegalArgumentException("available_route cannot be false: every signal needs a route");
            }
        }
        int snooze = json.has("snooze_ticks") ? ExpressionJson.requireInt(json, "snooze_ticks", 0, MAX_SNOOZE_TICKS) : -1;
        Optional<String> invitation = json.has("invitation_profile")
                ? Optional.of(ExpressionJson.requireId(json, "invitation_profile")) : Optional.empty();
        int urgency = json.has("urgency") ? ExpressionJson.requireInt(json, "urgency", 0, 3) : 1;
        return new AttentionRule(id, provider, opportunity, category, priority, disclosure, adult, romantic, snooze,
                invitation, urgency);
    }
}
