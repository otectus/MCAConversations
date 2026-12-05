package dev.otectus.mcaconversations.expression;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * One playable expression as the server knows it: a semantic playback contract, not art (handoff §7.3).
 *
 * <p>The server never reads a clip. It knows how long a profile may run, which parts it may move,
 * whether it needs a free hand and what to fall back to, and it writes those facts into the start
 * packet, where they bind the client: a resource pack may swap the clip a profile plays, but it
 * cannot make an event last longer than the server said or move a part the profile does not own.
 * The bundled descriptors are generated from the same authoring source as the bundled clips
 * ({@code src/content/expressions}), so the two cannot disagree in a release.
 *
 * @param id               the profile's id, {@code namespace:path}, derived from its file
 * @param clip             the logical clip a client plays for it (resolved through the client manifest)
 * @param fallback         the profile to play instead when this one cannot be (occupied hands, a
 *                         missing clip); empty when there is none and the answer is no expression
 * @param bones            the parts this profile may move
 * @param allowMovement    whether it may play on a villager that is walking (legs are masked then)
 * @param maxDurationTicks the whole event including its release, never above {@link #HARD_MAX_TICKS}
 * @param blendInTicks     authored entry, for diagnostics and validation
 * @param blendOutTicks    authored release, for diagnostics and validation
 * @param freeHands        the hands that must be empty for this profile to play
 * @param expressive       true for the stronger variant of a gesture; restrained is the default
 * @param romantic         plays only in an eligible romantic context (adult, partner, no rupture), however
 *                         it was chosen — a rule, beat metadata or a directive; otherwise its fallback plays
 */
public record ExpressionProfile(String id, String clip, Optional<String> fallback, Set<ExpressionBone> bones,
                                boolean allowMovement, int maxDurationTicks, int blendInTicks,
                                int blendOutTicks, Set<Hand> freeHands, boolean expressive, boolean romantic) {

    public static final int SCHEMA_VERSION = 1;
    /** No ordinary clip may outlast this, whatever a pack says (handoff §4.4). */
    public static final int HARD_MAX_TICKS = 120;
    public static final int MAX_BLEND_TICKS = 20;
    public static final String RIG = "mca_humanoid";

    public enum Hand {
        RIGHT, LEFT
    }

    public ExpressionProfile {
        fallback = fallback == null ? Optional.empty() : fallback;
        bones = bones == null || bones.isEmpty() ? EnumSet.noneOf(ExpressionBone.class) : EnumSet.copyOf(bones);
        freeHands = freeHands == null || freeHands.isEmpty() ? EnumSet.noneOf(Hand.class) : EnumSet.copyOf(freeHands);
    }

    public int boneMask() {
        return ExpressionBone.mask(bones);
    }

    /**
     * Parses one descriptor. Throws {@link IllegalArgumentException} naming the first problem, which
     * the staging records against the file and skips: a broken cosmetic entry never refuses dialogue.
     */
    public static ExpressionProfile fromJson(String id, JsonObject json) {
        ExpressionJson.requireSchema(json, SCHEMA_VERSION);
        ExpressionJson.requireMatchingId(json, id);
        ExpressionJson.allowOnly(json, "schema_version", "id", "clip", "fallback_profile", "rig", "bones",
                "root_motion", "allow_movement", "max_duration_ticks", "blend_in_ticks", "blend_out_ticks",
                "requires_free_hands", "repeat", "intensity", "requires_romantic_context", "comment");
        String clip = ExpressionJson.requireId(json, "clip");
        Optional<String> fallback = json.has("fallback_profile")
                ? Optional.of(ExpressionJson.requireId(json, "fallback_profile")) : Optional.empty();
        if (fallback.isPresent() && fallback.get().equals(id)) {
            throw new IllegalArgumentException("fallback_profile names the profile itself");
        }
        String rig = json.has("rig") ? json.get("rig").getAsString() : RIG;
        if (!RIG.equals(rig)) {
            throw new IllegalArgumentException("rig '" + rig + "' is not supported; only " + RIG + " is");
        }
        if (json.has("root_motion") && json.get("root_motion").getAsBoolean()) {
            throw new IllegalArgumentException("root_motion is not supported: a conversational expression "
                    + "never moves the villager's root");
        }
        if (json.has("repeat") && !"once".equals(json.get("repeat").getAsString())) {
            throw new IllegalArgumentException("repeat must be \"once\"; looping expressions are not supported");
        }
        Set<ExpressionBone> bones = EnumSet.noneOf(ExpressionBone.class);
        JsonArray boneArray = ExpressionJson.requireArray(json, "bones", 1, ExpressionBone.values().length);
        for (JsonElement element : boneArray) {
            String name = element.getAsString();
            bones.add(ExpressionBone.byName(name).orElseThrow(() ->
                    new IllegalArgumentException("unknown bone '" + name + "' (the root is never a bone)")));
        }
        int max = ExpressionJson.requireInt(json, "max_duration_ticks", 1, HARD_MAX_TICKS);
        int in = json.has("blend_in_ticks") ? ExpressionJson.requireInt(json, "blend_in_ticks", 0, MAX_BLEND_TICKS) : 4;
        int out = json.has("blend_out_ticks") ? ExpressionJson.requireInt(json, "blend_out_ticks", 0, MAX_BLEND_TICKS) : 5;
        if (in + out > max) {
            throw new IllegalArgumentException("blend_in_ticks + blend_out_ticks exceeds max_duration_ticks");
        }
        Set<Hand> hands = EnumSet.noneOf(Hand.class);
        if (json.has("requires_free_hands")) {
            for (JsonElement element : ExpressionJson.requireArray(json, "requires_free_hands", 0, 2)) {
                String hand = element.getAsString().trim().toLowerCase(Locale.ROOT);
                switch (hand) {
                    case "right" -> hands.add(Hand.RIGHT);
                    case "left" -> hands.add(Hand.LEFT);
                    case "both" -> {
                        hands.add(Hand.RIGHT);
                        hands.add(Hand.LEFT);
                    }
                    default -> throw new IllegalArgumentException("unknown hand '" + hand + "'");
                }
            }
        }
        boolean expressive = json.has("intensity") && switch (json.get("intensity").getAsString()) {
            case "expressive" -> true;
            case "restrained" -> false;
            default -> throw new IllegalArgumentException("intensity must be restrained or expressive");
        };
        boolean allowMovement = !json.has("allow_movement") || json.get("allow_movement").getAsBoolean();
        boolean romantic = json.has("requires_romantic_context") && json.get("requires_romantic_context").getAsBoolean();
        return new ExpressionProfile(id, clip, fallback, bones, allowMovement, max, in, out, hands, expressive, romantic);
    }
}
