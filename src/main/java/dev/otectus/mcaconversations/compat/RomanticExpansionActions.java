package dev.otectus.mcaconversations.compat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.conversation.ConversationDistancePolicy;
import dev.otectus.mcaconversations.social.romantic.RomanticExpansionReconciler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Set;

/**
 * Unconditionally registered MCA dialogue action {@code conversations_romantic_record}.
 * Server-validates player proximity, liveness, config toggle, and genuine confirmed milestones.
 */
public final class RomanticExpansionActions {

    public static final String ACTION_ID = "conversations_romantic_record";

    private static final Set<String> VALID_ACTIONS = Set.of(
            "confide_engagement",
            "prefer_listen",
            "prefer_advice",
            "share_wedding_news",
            "mark_wedding_followup",
            "share_umbrella_fond",
            "share_umbrella_mishap",
            "mark_umbrella_rain_recall",
            "confide_bouquet",
            "confide_separation",
            "share_family_news"
    );

    public record Spec(String action) {
    }

    private RomanticExpansionActions() {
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
        if (spec == null || villager == null || player == null || !villager.isAlive() || !player.isAlive()) {
            return;
        }
        if (!RomanticExpansion.active() || !McaConversationsConfig.romanticExpansionConfidantMemory()) {
            return;
        }
        if (!villager.level().dimension().equals(player.level().dimension())
                || villager.distanceToSqr(player) > ConversationDistancePolicy.configured().continueDistanceSqr()) {
            return;
        }
        RomanticExpansionReconciler.recordDialogueDisclosure(spec.action(), villager, player);
    }
}
