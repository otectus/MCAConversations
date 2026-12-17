package dev.otectus.mcaconversations.social.heartstead;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.api.v1.model.EmotionalStateView;
import dev.otectus.mcaconversations.compat.Heartstead;
import dev.otectus.mcaconversations.compat.HeartsteadNeedsView;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.identity.Identity;
import dev.otectus.mcaconversations.social.emotion.EmotionEngine;
import dev.otectus.mcaconversations.social.emotion.EmotionalState;
import dev.otectus.mcaconversations.social.personality.PersonalityDimension;
import dev.otectus.mcaconversations.social.personality.PersonalityVector;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * Coordinates Heartstead's immediate mood/moodlet simulation ({@code Animo}) with Conversations'
 * cause-backed emotional disposition without overwriting trauma/grief or allowing infinite relief.
 */
public final class HeartsteadEmotionSync {

    public enum SupportiveApproach {
        COMFORT,
        CHEER,
        ENCOURAGE,
        JOKE,
        APOLOGIZE
    }

    private static final ResourceLocation CAUSE_SOURCE =
            ResourceLocation.tryBuild(McaConversations.MOD_ID, "heartstead_mood");

    private HeartsteadEmotionSync() {
    }

    /**
     * Pulls Heartstead's active mood/crisis state into {@link EmotionEngine} at most once per
     * moodlet cooldown interval and never overrides active panic or bereavement.
     */
    public static boolean syncFromHeartstead(
            MinecraftServer server,
            Entity villager,
            HeartsteadNeedsView needs,
            HeartsteadBridgeSavedData watermarks,
            long nowTick) {
        if (server == null || villager == null || needs == null || !needs.known()
                || !McaConversationsConfig.heartsteadNeedsSync()) {
            return false;
        }
        int cooldown = Math.max(200, McaConversationsConfig.heartsteadMoodletCooldownTicks());
        if (!watermarks.maySyncMood(villager.getUUID(), nowTick, cooldown)) {
            return false;
        }
        if (McaCompat.isPanicking(villager) || McaCompat.isGrieving(villager)) {
            return false;
        }
        EmotionalStateView current = EmotionEngine.evaluate(server, villager);
        if (EmotionalState.GRIEF.key().equals(current.dominantEmotion())
                || EmotionalState.FEAR.key().equals(current.dominantEmotion())) {
            return false;
        }

        EmotionalState target = mapEmotion(needs);
        if (target == null || target == EmotionalState.CONTENTMENT) {
            return false;
        }
        float intensity = needs.hasCrisis() ? 0.55F : (needs.emotionPositive() ? 0.35F : 0.40F);
        String cause = needs.moodlets().isEmpty()
                ? needs.emotion() : needs.moodlets().get(0).id();
        if (cause.isBlank()) {
            cause = target.key();
        }
        boolean recorded = EmotionEngine.recordCause(
                server, villager, null, target, intensity, CAUSE_SOURCE, "heartstead:" + cause);
        if (recorded) {
            watermarks.markMoodSynced(villager.getUUID(), nowTick);
        }
        return recorded;
    }

    /**
     * Personality-aware reciprocal moodlet response when a player comforts, cheers, jokes with,
     * encourages, or apologizes to a villager. Enforces {@link Heartstead#tryApplyBoundedMoodlet}.
     */
    public static boolean applySupportiveResponse(
            Entity villager,
            @Nullable ServerPlayer player,
            SupportiveApproach approach) {
        if (villager == null || approach == null || !Heartstead.active()
                || !McaConversationsConfig.heartsteadMoodWriteback()) {
            return false;
        }
        PersonalityVector vec = Identity.personalityVector(villager);
        return switch (approach) {
            case COMFORT -> {
                if (vec.get(PersonalityDimension.SUSPICION) > 0.65F) {
                    yield false;
                }
                yield Heartstead.tryApplyBoundedMoodlet(
                        villager, "mcaconversations_comfort", 1, 2.5F, "pink_tulip", "Felt heard");
            }
            case CHEER -> {
                int val = vec.get(PersonalityDimension.RESERVEDNESS) > 0.70F ? 0 : 1;
                if (val == 0) {
                    yield false;
                }
                yield Heartstead.tryApplyBoundedMoodlet(
                        villager, "mcaconversations_cheer", val, 2.0F, "sunflower", "Lifted spirits");
            }
            case ENCOURAGE -> Heartstead.tryApplyBoundedMoodlet(
                    villager, "mcaconversations_encourage", 1, 2.5F, "golden_apple", "Encouraged");
            case JOKE -> {
                if (vec.humorReceptivity() < 0.30F) {
                    yield false;
                }
                yield Heartstead.tryApplyBoundedMoodlet(
                        villager, "mcaconversations_laugh", 1, 1.5F, "slime_ball", "Shared a laugh");
            }
            case APOLOGIZE -> Heartstead.tryApplyBoundedMoodlet(
                    villager, "mcaconversations_apology", 1, 2.0F, "paper", "Appreciated an apology");
        };
    }

    @Nullable
    public static EmotionalState mapEmotion(HeartsteadNeedsView needs) {
        if (needs == null || !needs.known()) {
            return null;
        }
        if (needs.hasCrisis()) {
            return switch (needs.lowestNeed()) {
                case "hunger", "energy", "comfort" -> EmotionalState.FATIGUE;
                case "social" -> EmotionalState.LONELINESS;
                default -> EmotionalState.CONCERN;
            };
        }
        return switch (needs.emotion().toLowerCase(Locale.ROOT)) {
            case "happy", "joy", "excited", "love" -> EmotionalState.HAPPINESS;
            case "proud" -> EmotionalState.PRIDE;
            case "sad", "cry" -> EmotionalState.LONELINESS;
            case "angry", "disgust" -> EmotionalState.FRUSTRATION;
            case "scared", "worried" -> EmotionalState.STRESS;
            case "tired" -> EmotionalState.FATIGUE;
            case "bored" -> EmotionalState.CONTENTMENT;
            default -> EmotionalState.CONTENTMENT;
        };
    }
}
