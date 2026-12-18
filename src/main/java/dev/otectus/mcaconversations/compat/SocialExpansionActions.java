package dev.otectus.mcaconversations.compat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.otectus.mcaconversations.conversation.ConversationDistancePolicy;
import dev.otectus.mcaconversations.social.socialexpansion.SocialExpansionEventIngest;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Set;

/**
 * Unconditionally registered MCA dialogue action {@code conversations_social_expansion_action}.
 * Server-validates proximity, liveness, active contact state, and routes conflict steps or device
 * screens through Social Expansion's own validated handlers.
 */
public final class SocialExpansionActions {

    public static final String ACTION_ID = "conversations_social_expansion_action";

    private static final Set<String> VALID_ACTIONS = Set.of(
            "mark_exchange_continued",
            "attempt_apology",
            "attempt_reconcile",
            "mark_reconciled_checkin_done",
            "open_contact_device"
    );

    public record Spec(String action) {
    }

    private SocialExpansionActions() {
    }

    public static Spec parse(JsonElement json) {
        if (json == null || !json.isJsonObject()) {
            throw new IllegalArgumentException(ACTION_ID + " requires a JSON object");
        }
        JsonObject obj = json.getAsJsonObject();
        if (!obj.has("action") || !obj.get("action").isJsonPrimitive()) {
            throw new IllegalArgumentException(ACTION_ID + " requires string \"action\"");
        }
        String action = obj.get("action").getAsString().trim().toLowerCase(Locale.ROOT);
        if (!VALID_ACTIONS.contains(action)) {
            throw new IllegalArgumentException(ACTION_ID + " unknown action '" + action + "'");
        }
        return new Spec(action);
    }

    public static void execute(@Nullable Spec spec, @Nullable Entity villager, @Nullable ServerPlayer player) {
        if (spec == null || villager == null || player == null || !villager.isAlive() || !player.isAlive()
                || !SocialExpansion.active()) {
            return;
        }
        if (!villager.level().dimension().equals(player.level().dimension())
                || villager.distanceToSqr(player) > ConversationDistancePolicy.configured().continueDistanceSqr()) {
            return;
        }
        SocialExpansionEventIngest.executeDialogueAction(spec.action(), villager, player);
    }
}
