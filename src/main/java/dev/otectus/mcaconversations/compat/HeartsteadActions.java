package dev.otectus.mcaconversations.compat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.conversation.ConversationDistancePolicy;
import dev.otectus.mcaconversations.social.conflict.ConflictService;
import dev.otectus.mcaconversations.social.conflict.ConflictSeverity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * Validated, anti-farming dialogue action executor for Heartstead ({@code pueblovivo}).
 *
 * <p>All actions run strictly server-side after distance, dimension, session/liveness, and
 * configured cooldown validation.
 */
public final class HeartsteadActions {

    public static final String ACTION = "conversations_heartstead_action";
    public static final String MOODLET = "conversations_heartstead_moodlet";
    public static final String ORDER = "conversations_heartstead_order";
    public static final String REACT = "conversations_heartstead_react";
    public static final String RECONCILE = "conversations_heartstead_reconcile";

    public static final List<String> TYPES = List.of(ACTION, MOODLET, ORDER, REACT, RECONCILE);

    public sealed interface ActionSpec permits SocialActionSpec, MoodletSpec, OrderSpec,
            ReactSpec, ReconcileSpec {
    }

    public static ActionSpec validateJson(String type, JsonElement json) {
        if (type == null) {
            throw new IllegalArgumentException("Heartstead action type must not be null");
        }
        return switch (type) {
            case ACTION -> parseSocialAction(json);
            case MOODLET -> parseMoodlet(json);
            case ORDER -> parseOrder(json);
            case REACT -> parseReact(json);
            case RECONCILE -> parseReconcile(json);
            default -> throw new IllegalArgumentException("Unknown Heartstead action: " + type);
        };
    }

    public record SocialActionSpec(String action) implements ActionSpec {
    }

    public record MoodletSpec(String id, String label, int delta, int durationTicks,
                              String icon) implements ActionSpec {
    }

    public record OrderSpec(String order) implements ActionSpec {
    }

    public record ReactSpec(String emotion, String gesture, int durationTicks) implements ActionSpec {
    }

    public record ReconcileSpec(ConflictSeverity severity, String noteKey) implements ActionSpec {
    }

    private HeartsteadActions() {
    }

    public static ActionSpec parseSocialAction(JsonElement json) {
        JsonObject obj = requireObject(json, "conversations_heartstead_action");
        String action = str(obj, "action", "");
        if (action.isEmpty()) {
            throw new IllegalArgumentException("conversations_heartstead_action requires \"action\"");
        }
        return new SocialActionSpec(action);
    }

    public static ActionSpec parseMoodlet(JsonElement json) {
        JsonObject obj = requireObject(json, "conversations_heartstead_moodlet");
        String id = str(obj, "id", "mcaconversations_talk");
        String label = obj.has("label") ? obj.get("label").getAsString() : "Meaningful talk";
        int delta = obj.has("delta") ? Math.max(-2, Math.min(2, obj.get("delta").getAsInt())) : 1;
        int ticks = obj.has("duration_ticks")
                ? Math.max(1200, Math.min(72000, obj.get("duration_ticks").getAsInt())) : 4800;
        String icon = obj.has("icon") ? obj.get("icon").getAsString() : "sunflower";
        return new MoodletSpec(id, label, delta, ticks, icon);
    }

    public static ActionSpec parseOrder(JsonElement json) {
        JsonObject obj = requireObject(json, "conversations_heartstead_order");
        String order = str(obj, "order", "");
        if (order.isEmpty()) {
            throw new IllegalArgumentException("conversations_heartstead_order requires \"order\"");
        }
        return new OrderSpec(order);
    }

    public static ActionSpec parseReact(JsonElement json) {
        JsonObject obj = requireObject(json, "conversations_heartstead_react");
        String emotion = str(obj, "emotion", "happy");
        String gesture = str(obj, "gesture", "talk");
        int ticks = obj.has("duration_ticks")
                ? Math.max(20, Math.min(200, obj.get("duration_ticks").getAsInt())) : 60;
        return new ReactSpec(emotion, gesture, ticks);
    }

    public static ActionSpec parseReconcile(JsonElement json) {
        JsonObject obj = requireObject(json, "conversations_heartstead_reconcile");
        String sevRaw = str(obj, "severity", "minor_disagreement").toUpperCase(Locale.ROOT);
        ConflictSeverity sev;
        try {
            sev = ConflictSeverity.valueOf(sevRaw);
        } catch (IllegalArgumentException ignored) {
            sev = ConflictSeverity.MINOR_DISAGREEMENT;
        }
        String noteKey = obj.has("note") ? obj.get("note").getAsString() : "apology_heartstead";
        return new ReconcileSpec(sev, noteKey);
    }

    public static boolean execute(@Nullable ActionSpec spec, @Nullable Entity villager,
                                  @Nullable ServerPlayer player) {
        if (spec == null || !validateTarget(villager, player) || !Heartstead.active()) {
            return false;
        }
        if (spec instanceof SocialActionSpec social) {
            return Heartstead.tryRunSocialAction(player, villager, social.action());
        }
        if (spec instanceof MoodletSpec m) {
            float hours = Math.max(0.5F, Math.min(6.0F, m.durationTicks() / 1000.0F));
            return Heartstead.tryApplyBoundedMoodlet(
                    villager, m.id(), m.delta(), hours, m.icon(), m.label());
        }
        if (spec instanceof OrderSpec order) {
            HeartsteadRpgView rpg = Heartstead.rpg(villager);
            if (rpg.hasOrder() && (rpg.order().contains("atac") || rpg.order().contains("defend"))) {
                return false;
            }
            if (Heartstead.needs(villager).hasCrisis()) {
                return false;
            }
            return switch (order.order()) {
                case "eat", "dine", "restaurant" -> Heartstead.bridge().startDineOutActivity(villager, player);
                case "fish" -> Heartstead.bridge().startFishingActivity(villager);
                case "walk", "stroll" -> Heartstead.bridge().startStrollActivity(villager);
                case "zoo" -> Heartstead.bridge().startZooVisitActivity(villager);
                case "pet", "pets" -> Heartstead.bridge().startPetCareOrPlayActivity(villager);
                case "pause" -> Heartstead.bridge().pauseForActivity(villager, true);
                default -> false;
            };
        }
        if (spec instanceof ReactSpec react) {
            return Heartstead.bridge().triggerEmoteAndGesture(
                    villager,
                    react.emotion().toUpperCase(Locale.ROOT),
                    react.durationTicks(),
                    react.gesture().toUpperCase(Locale.ROOT),
                    player);
        }
        if (spec instanceof ReconcileSpec rec) {
            boolean applied = Heartstead.tryApplyBoundedMoodlet(
                    villager, "mcaconversations_apology", 1, 2.0F, "pink_tulip", "Talked things through");
            if (applied && McaConversationsConfig.heartsteadRelationshipSync()) {
                ConflictService.ApologyOutcome outcome =
                        ConflictService.offerApology(villager, player, rec.severity(), false);
                if (outcome == ConflictService.ApologyOutcome.RECONCILED) {
                    Heartstead.bridge().triggerPairGesture(villager, player, "NOD", 30);
                }
            }
            return applied;
        }
        return false;
    }

    public static boolean validateTarget(@Nullable Entity villager, @Nullable ServerPlayer player) {
        if (villager == null || player == null || !villager.isAlive() || villager.isRemoved()
                || player.isSpectator()) {
            return false;
        }
        if (!villager.level().equals(player.serverLevel())) {
            return false;
        }
        if (!McaCompat.isMcaVillager(villager) || !Heartstead.bridge().isTalkableVillager(villager)) {
            return false;
        }
        return ConversationDistancePolicy.configured().allowsEffects(villager.distanceToSqr(player));
    }

    private static JsonObject requireObject(JsonElement json, String name) {
        if (json == null || !json.isJsonObject()) {
            throw new IllegalArgumentException(name + " requires a JSON object");
        }
        return json.getAsJsonObject();
    }

    private static String str(JsonObject obj, String key, String def) {
        return obj.has(key) && obj.get(key).isJsonPrimitive()
                ? obj.get(key).getAsString().trim().toLowerCase(Locale.ROOT) : def;
    }
}
