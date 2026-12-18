package dev.otectus.mcaconversations.compat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.otectus.mcaconversations.social.socialexpansion.SocialExpansionEventIngest;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Set;

/**
 * Unconditionally registered MCA dialogue condition {@code conversations_social_expansion}.
 * Evaluates strictly against read-only {@code (player, villager)} Social Expansion snapshots and
 * returns {@code 0.0f} when disabled, absent, deceased, or forgotten.
 */
public final class SocialExpansionConditions {

    public static final String CONDITION_ID = "conversations_social_expansion";

    private static final Set<String> VALID_STATES = Set.of(
            "available",
            "is_contact",
            "has_completed_exchange",
            "exchange_channel_phone",
            "exchange_channel_letter",
            "exchange_channel_crystal",
            "exchange_channel_mirror",
            "exchange_channel_grimoire",
            "has_tension",
            "can_apologize",
            "can_reconcile",
            "apology_accepted",
            "reconciled_checkin_ready",
            "has_discovered_favorite",
            "is_favorite_contact",
            "has_reunion_moment",
            "not_locked_out"
    );

    public record Query(String state, boolean expected) {
    }

    private SocialExpansionConditions() {
    }

    public static Query parse(JsonElement json) {
        if (json == null || !json.isJsonObject()) {
            throw new IllegalArgumentException(CONDITION_ID + " requires a JSON object");
        }
        JsonObject obj = json.getAsJsonObject();
        if (!obj.has("state") || !obj.get("state").isJsonPrimitive()) {
            throw new IllegalArgumentException(CONDITION_ID + " requires string \"state\"");
        }
        String state = obj.get("state").getAsString().trim().toLowerCase(Locale.ROOT);
        if (!VALID_STATES.contains(state)) {
            throw new IllegalArgumentException(CONDITION_ID + " unknown state '" + state + "'");
        }
        boolean expected = !obj.has("expected") || obj.get("expected").getAsBoolean();
        return new Query(state, expected);
    }

    public static float score(@Nullable Query query, @Nullable Entity villager, @Nullable ServerPlayer player) {
        if (query == null || player == null || !SocialExpansion.active()) {
            return 0.0f;
        }
        boolean actual = SocialExpansionEventIngest.evaluateCondition(query.state(), villager, player);
        return actual == query.expected() ? 1.0f : 0.0f;
    }
}
