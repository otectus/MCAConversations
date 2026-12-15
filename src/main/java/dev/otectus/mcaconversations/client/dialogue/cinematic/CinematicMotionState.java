package dev.otectus.mcaconversations.client.dialogue.cinematic;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.client.dialogue.ConversationMotionSpec;

/**
 * Client-clocked transition and typewriter state for the CINEMATIC RPG dialogue UI.
 */
public final class CinematicMotionState {

    private long tick;
    private boolean opened;
    private float openedAt;
    private String activeCategory = "";
    private float categoryChangedAt;
    private String activeSpeakerKey = "";
    private float speakerChangedAt;
    private long questionKey = -1L;
    private float questionArrivedAt;
    private boolean revealCompleted;
    private String focusedOptionId = "";
    private float focusChangedAt;
    private String activeNotificationId = "";
    private float notificationStartedAt;

    public void tick() {
        tick++;
    }

    public float now(float partialTick) {
        return tick + Math.max(0.0F, Math.min(1.0F, partialTick));
    }

    public void observe(
            String categoryId,
            String speakerNameKey,
            long currentQuestionKey,
            String focusedId,
            String notificationId,
            float partialTick) {
        float t = now(partialTick);
        if (!opened) {
            opened = true;
            openedAt = t;
            categoryChangedAt = t;
            speakerChangedAt = t;
            questionArrivedAt = t;
            focusChangedAt = t;
        }
        String cat = categoryId == null ? "" : categoryId;
        if (!cat.equals(activeCategory)) {
            activeCategory = cat;
            categoryChangedAt = t;
        }
        String spk = speakerNameKey == null ? "" : speakerNameKey;
        if (!spk.equals(activeSpeakerKey)) {
            activeSpeakerKey = spk;
            speakerChangedAt = t;
        }
        if (currentQuestionKey != questionKey) {
            questionKey = currentQuestionKey;
            questionArrivedAt = t;
            revealCompleted = false;
        }
        String foc = focusedId == null ? "" : focusedId;
        if (!foc.equals(focusedOptionId)) {
            focusedOptionId = foc;
            focusChangedAt = t;
        }
        String notif = notificationId == null ? "" : notificationId;
        if (!notif.equals(activeNotificationId)) {
            activeNotificationId = notif;
            notificationStartedAt = t;
        }
    }

    public float openAlpha(float partialTick, ConversationMotionSpec motion) {
        if (motion.mode() == McaConversationsConfig.MotionMode.OFF || motion.enterTicks() <= 0.0F) {
            return 1.0F;
        }
        return ConversationMotionSpec.easeOutCubic((now(partialTick) - openedAt) / motion.enterTicks());
    }

    public int openOffsetY(float partialTick, ConversationMotionSpec motion) {
        if (motion.mode() != McaConversationsConfig.MotionMode.FULL || motion.enterDistance() <= 0) {
            return 0;
        }
        float p = openAlpha(partialTick, motion);
        return Math.round((1.0F - p) * motion.enterDistance());
    }

    public float categoryAlpha(float partialTick, ConversationMotionSpec motion) {
        if (motion.mode() == McaConversationsConfig.MotionMode.OFF) {
            return 1.0F;
        }
        float dur = motion.mode() == McaConversationsConfig.MotionMode.REDUCED ? 2.0F : 3.0F;
        return ConversationMotionSpec.easeOutCubic((now(partialTick) - categoryChangedAt) / dur);
    }

    public float speakerAlpha(float partialTick, ConversationMotionSpec motion) {
        if (motion.mode() == McaConversationsConfig.MotionMode.OFF) {
            return 1.0F;
        }
        float dur = motion.mode() == McaConversationsConfig.MotionMode.REDUCED ? 2.0F : 3.0F;
        return ConversationMotionSpec.easeOutCubic((now(partialTick) - speakerChangedAt) / dur);
    }

    public float revealProgress(float partialTick, float totalRevealTicks) {
        if (revealCompleted || totalRevealTicks <= 0.0F) {
            revealCompleted = true;
            return 1.0F;
        }
        float p = ConversationMotionSpec.clamp01((now(partialTick) - questionArrivedAt) / totalRevealTicks);
        if (p >= 1.0F) {
            revealCompleted = true;
        }
        return p;
    }

    public float questionElapsedTicks(float partialTick) {
        return Math.max(0.0F, now(partialTick) - questionArrivedAt);
    }

    public boolean isRevealComplete() {
        return revealCompleted;
    }

    public void completeReveal() {
        revealCompleted = true;
    }

    public float notificationElapsed(float partialTick) {
        return Math.max(0.0F, now(partialTick) - notificationStartedAt);
    }

    public void reset() {
        opened = false;
        activeCategory = "";
        activeSpeakerKey = "";
        questionKey = -1L;
        revealCompleted = false;
        focusedOptionId = "";
        activeNotificationId = "";
    }
}
