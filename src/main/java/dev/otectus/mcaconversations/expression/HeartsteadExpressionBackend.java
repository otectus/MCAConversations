package dev.otectus.mcaconversations.expression;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.Heartstead;
import dev.otectus.mcaconversations.compat.HeartsteadCapability;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.scene.BusyState;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;
import java.util.Locale;

/**
 * Optional Heartstead presentation backend that translates Conversations' high-level expression
 * events into Heartstead facial emotions and gestures without allowing animations to override
 * critical combat, sleeping, or emergency states.
 */
public final class HeartsteadExpressionBackend implements ExpressionBackend {

    public static final HeartsteadExpressionBackend INSTANCE = new HeartsteadExpressionBackend();

    private HeartsteadExpressionBackend() {
    }

    @Override
    public String id() {
        return "heartstead";
    }

    @Override
    public Outcome start(ExpressionEvent event, Entity actor, List<ServerPlayer> recipients) {
        if (event == null || actor == null || !Heartstead.active()
                || !Heartstead.has(HeartsteadCapability.WRITE_MOOD_AND_REACTIONS)) {
            return Outcome.UNAVAILABLE;
        }
        if (McaCompat.isPanicking(actor)
                || (actor instanceof LivingEntity living && (living.isSleeping() || living.isDeadOrDying()))) {
            return Outcome.SUPPRESSED;
        }
        BusyState busy = BusyState.of(actor, event.participant());
        if (busy.isHard()) {
            return Outcome.SUPPRESSED;
        }
        if (!event.publicEvent() && !McaConversationsConfig.heartsteadSyncFacialExpressions()) {
            return Outcome.SUPPRESSED;
        }
        String emotion = mapEmotion(event.profile());
        String gesture = mapGesture(event.profile(), event.trigger());
        int duration = Math.max(25, Math.min(120, event.duration()));
        Entity target = !recipients.isEmpty() ? recipients.get(0) : null;
        boolean played = Heartstead.bridge().triggerEmoteAndGesture(actor, emotion, duration, gesture, target);
        return played ? Outcome.STARTED : Outcome.SUPPRESSED;
    }

    @Override
    public void stop(ExpressionEvent event, List<ServerPlayer> recipients, StopReason reason) {
        // Heartstead client state expires automatically by tick deadline; no forced snap needed.
    }

    public Outcome mirrorFromDirector(ExpressionEvent event, Entity actor) {
        if (!Heartstead.active()) {
            return Outcome.UNAVAILABLE;
        }
        if (McaConversationsConfig.heartsteadAnimationOwner()
                == McaConversationsConfig.HeartsteadAnimationOwner.CONVERSATIONS_PRIORITY
                && !McaConversationsConfig.heartsteadSyncFacialExpressions()) {
            return Outcome.SUPPRESSED;
        }
        return start(event, actor, List.of());
    }

    static String mapEmotion(String profileId) {
        if (profileId == null || profileId.isBlank()) {
            return "NEUTRAL";
        }
        String p = profileId.toLowerCase(Locale.ROOT);
        if (p.contains("laugh") || p.contains("joy") || p.contains("cheer")) {
            return "JOY";
        }
        if (p.contains("warm") || p.contains("happy") || p.contains("grateful") || p.contains("welcome")) {
            return "HAPPY";
        }
        if (p.contains("fond") || p.contains("affection") || p.contains("romance") || p.contains("smitten")) {
            return "LOVE";
        }
        if (p.contains("proud")) {
            return "PROUD";
        }
        if (p.contains("shy") || p.contains("bashful") || p.contains("embarrass")) {
            return "SHY";
        }
        if (p.contains("sad") || p.contains("grief") || p.contains("cry")) {
            return "SAD";
        }
        if (p.contains("annoy") || p.contains("anger") || p.contains("stern")) {
            return "ANGRY";
        }
        if (p.contains("worry") || p.contains("concern") || p.contains("nervous")) {
            return "WORRIED";
        }
        if (p.contains("surprise") || p.contains("shock")) {
            return "SURPRISED";
        }
        if (p.contains("tired") || p.contains("yawn")) {
            return "TIRED";
        }
        return "HAPPY";
    }

    static String mapGesture(String profileId, ExpressionTrigger trigger) {
        if (profileId != null) {
            String p = profileId.toLowerCase(Locale.ROOT);
            if (p.contains("wave") || p.contains("greet") || p.contains("farewell")) {
                return "WAVE";
            }
            if (p.contains("nod") || p.contains("agree")) {
                return "NOD";
            }
            if (p.contains("shake") || p.contains("disagree") || p.contains("refuse")) {
                return "SHAKE_HEAD";
            }
            if (p.contains("laugh")) {
                return "LAUGH";
            }
            if (p.contains("clap") || p.contains("cheer") || p.contains("celebrate")) {
                return "CLAP";
            }
            if (p.contains("cry") || p.contains("grief")) {
                return "CRY";
            }
            if (p.contains("shy") || p.contains("flirt")) {
                return "BASHFUL";
            }
            if (p.contains("think") || p.contains("curious")) {
                return "THINK";
            }
        }
        if (trigger == ExpressionTrigger.GREETING_DELIVERED || trigger == ExpressionTrigger.FAREWELL_DELIVERED) {
            return "WAVE";
        }
        return "TALK";
    }
}
