package dev.otectus.mcaconversations.compat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/**
 * {@code conversations_realm} (1.8.4): the dialogue condition and action over MCA: Kingdoms' political conversation
 * contract ({@link RealmBridge}).
 *
 * <p>Condition, one of: {@code {"action": "petition:relief"}} (Kingdoms offers this action to this viewer with this
 * speaker now), {@code {"court": true}} (the speaker serves a realm and the viewer is no outlaw there),
 * {@code {"role": "ruler" | "official" | "resident"}}, {@code {"favour": true}} (the realm owes the viewer a favour).
 * Scores 0 without the contract.
 *
 * <p>Action: {@code "petition:relief"} or {@code {"action": "accept_job"}}. The operation id is derived from the player,
 * the speaker, the action and the day, so a double click, a resent packet or a reopened menu asks Kingdoms once a day.
 * The reply's reason is said to the player; a returned commitment (a petition the court will decide, a job the player
 * promised to do) is remembered as a {@code kingdoms_commitment} promise between the two of them.
 */
public final class RealmDialogue {
    private RealmDialogue() {
    }

    public record Query(String action, Boolean court, String role, Boolean favour) { }

    public static Query condition(JsonElement json) {
        if (json == null || !json.isJsonObject()) throw new IllegalArgumentException("conversations_realm condition must be an object");
        JsonObject o = json.getAsJsonObject();
        Query q = new Query(o.has("action") ? o.get("action").getAsString() : null, o.has("court") ? o.get("court").getAsBoolean() : null,
                o.has("role") ? o.get("role").getAsString() : null, o.has("favour") ? o.get("favour").getAsBoolean() : null);
        if (q.action() == null && q.court() == null && q.role() == null && q.favour() == null)
            throw new IllegalArgumentException("conversations_realm condition needs action, court, role or favour");
        if (q.role() != null && !List.of("ruler", "official", "resident").contains(q.role()))
            throw new IllegalArgumentException("conversations_realm role must be ruler, official or resident");
        return q;
    }

    public static boolean test(Query q, ServerPlayer player, Entity speaker) {
        var context = RealmBridge.context(player, speaker).orElse(null);
        if (context == null) return false;
        boolean outlaw = Boolean.TRUE.equals(context.get("outlaw"));
        if (q.action() != null && !(context.get("actions") instanceof List<?> list && list.contains(q.action()))) return false;
        if (q.court() != null && q.court() == outlaw) return false;
        if (q.role() != null) {
            String role = RealmBridge.str(context.get("speakerRole"), "");
            boolean matches = switch (q.role()) {
                case "ruler" -> role.equals("ruler") || role.equals("regent");
                case "official" -> role.startsWith("official:") || role.equals("ruler") || role.equals("regent");
                default -> role.equals("resident");
            };
            if (!matches) return false;
        }
        if (q.favour() != null && q.favour() != (context.get("favours") instanceof Number n && n.intValue() > 0)) return false;
        return true;
    }

    public static String action(JsonElement json) {
        String action = json != null && json.isJsonPrimitive() ? json.getAsString()
                : json != null && json.isJsonObject() && json.getAsJsonObject().has("action") ? json.getAsJsonObject().get("action").getAsString() : null;
        if (action == null || !action.matches("audience|accept_job|(petition|redeem_favor):[a-z_]+"))
            throw new IllegalArgumentException("conversations_realm action must be audience, accept_job, petition:<kind> or redeem_favor:<kind>");
        return action;
    }

    public static void perform(String action, Entity villager, ServerPlayer player) {
        long day = (player.getServer() != null && player.getServer().overworld() != null
                ? player.getServer().overworld().getDayTime() : player.level().getDayTime()) / 24000L;
        UUID operation = UUID.nameUUIDFromBytes(("mcaconversations:realm|" + player.getUUID() + "|" + villager.getUUID() + "|" + action + "|" + day)
                .getBytes(StandardCharsets.UTF_8));
        RealmBridge.Reply reply = RealmBridge.act(player, villager, action, operation);
        if (!reply.duplicate() && !reply.reason().isBlank()) player.sendSystemMessage(Component.translatable(reply.reason()));
        String commitment = reply.commitment();
        int colon = commitment.indexOf(':');
        if (!reply.committed() || colon <= 0) return;
        try {
            String kind = commitment.substring(0, colon);
            UUID id = UUID.fromString(commitment.substring(colon + 1));
            dev.otectus.mcaconversations.history.History.promiseRealm(villager, player, kind, id, day, kind.equals("job") ? 3 : 2);
        } catch (IllegalArgumentException malformed) {
            // A reference Kingdoms did not form as promised is not remembered as a promise.
        }
    }
}
