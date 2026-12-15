package dev.otectus.mcaconversations.client.dialogue.emotion;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.McaConversationsConfig.MotionMode;
import dev.otectus.mcaconversations.client.ClientUiResourceGeneration;

/**
 * Single client-side snapshot of emotion rendering preferences and motion accessibility rules.
 */
public final class EmotionClientSettings {

    private EmotionClientSettings() {
    }

    public static boolean formattingEnabled() {
        return McaConversationsConfig.emotionalDialogueEnabled();
    }

    public static boolean chatFormattingEnabled() {
        return formattingEnabled() && McaConversationsConfig.emotionChatFormatting();
    }

    public static boolean animationsActive(MotionMode motion) {
        return motion != null && motion != MotionMode.OFF
                && McaConversationsConfig.emotionAnimationsEnabled()
                && effectiveIntensity(motion) > 0.001F;
    }

    public static float effectiveIntensity(MotionMode motion) {
        if (motion == null || motion == MotionMode.OFF || !McaConversationsConfig.emotionAnimationsEnabled()) {
            return 0.0F;
        }
        double raw = McaConversationsConfig.emotionAnimationIntensity();
        float clamped = Double.isFinite(raw) ? (float) Math.max(0.0D, Math.min(1.5D, raw)) : 1.0F;
        return motion == MotionMode.REDUCED ? clamped * 0.40F : clamped;
    }

    public static float effectiveMaxDurationSeconds(MotionMode motion) {
        if (motion == null || motion == MotionMode.OFF) {
            return 0.0F;
        }
        double raw = McaConversationsConfig.emotionAnimationDurationSeconds();
        float cfg = Double.isFinite(raw) ? (float) Math.max(0.0D, Math.min(60.0D, raw)) : 6.0F;
        if (motion == MotionMode.REDUCED) {
            return cfg <= 0.0F ? 2.5F : Math.min(cfg, 2.5F);
        }
        return cfg;
    }

    public static boolean typewriterPacingEnabled() {
        return McaConversationsConfig.emotionTypewriterPacing();
    }

    /** Cache stamp changing whenever any emotion setting, resource pack, or font generation changes. */
    public static int cacheStamp() {
        int h = Boolean.hashCode(formattingEnabled());
        h = 31 * h + Boolean.hashCode(McaConversationsConfig.emotionAnimationsEnabled());
        h = 31 * h + Boolean.hashCode(McaConversationsConfig.emotionChatFormatting());
        h = 31 * h + Boolean.hashCode(typewriterPacingEnabled());
        h = 31 * h + Double.hashCode(McaConversationsConfig.emotionAnimationIntensity());
        h = 31 * h + Double.hashCode(McaConversationsConfig.emotionAnimationDurationSeconds());
        h = 31 * h + Double.hashCode(McaConversationsConfig.textSpeedMultiplier());
        h = 31 * h + McaConversationsConfig.motionMode().hashCode();
        h = 31 * h + dev.otectus.mcaconversations.client.dialogue.ClientChoiceController.questionRevealMode().hashCode();
        h = 31 * h + EmotionProfileRegistry.generation();
        h = 31 * h + ClientUiResourceGeneration.current();
        return h;
    }
}
