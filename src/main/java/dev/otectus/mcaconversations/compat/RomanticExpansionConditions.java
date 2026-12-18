package dev.otectus.mcaconversations.compat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.social.romantic.RomanticExpansionReconciler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Set;

/**
 * Unconditionally registered MCA dialogue condition {@code conversations_romantic_state}.
 * Returns {@code 0.0f} when Romantic Expansion is absent, disabled, or when the check fails
 * privacy/confirmation gates.
 */
public final class RomanticExpansionConditions {

    public static final String CONDITION_ID = "conversations_romantic_state";

    private static final Set<String> VALID_STATES = Set.of(
            "available",
            "engaged_to_player",
            "married_to_player",
            "recently_separated",
            "had_bouquet",
            "had_shared_umbrella",
            "had_romantic_event",
            "pregnant",
            "confidant_knows_engagement",
            "confidant_prefers_listen",
            "confidant_prefers_advice",
            "confidant_can_follow_up_wedding",
            "confidant_knows_umbrella",
            "confidant_umbrella_fond",
            "confidant_umbrella_mishap",
            "confidant_can_recall_rainy_umbrella",
            "uninformed_villager"
    );

    public record Query(String state, boolean expected) {
    }

    private RomanticExpansionConditions() {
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
        if (query == null || player == null || !RomanticExpansion.active()
                || !McaConversationsConfig.romanticExpansionDialogueTopics()) {
            return 0.0f;
        }
        if (query.state().startsWith("confidant_") && !McaConversationsConfig.romanticExpansionConfidantMemory()) {
            return 0.0f;
        }
        boolean actual = RomanticExpansionReconciler.evaluateCondition(query.state(), villager, player);
        return actual == query.expected() ? 1.0f : 0.0f;
    }
}
