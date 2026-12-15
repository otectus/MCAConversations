package dev.otectus.mcaconversations.client.dialogue.emotion;

import dev.otectus.mcaconversations.client.dialogue.ClientDialogueHistory;
import dev.otectus.mcaconversations.client.dialogue.DialogueChoiceNarrator;
import dev.otectus.mcaconversations.client.dialogue.PresentationSettings;
import dev.otectus.mcaconversations.conversation.UtteranceTag;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class EmotionFrontendIntegrationTest {

    @Test
    void formatForChatPreservesUtteranceTagAndStripsOrStylesCarrier() {
        UUID conv = UUID.randomUUID();
        UUID villager = UUID.randomUUID();
        UtteranceTag.Id npcId = new UtteranceTag.Id(conv, 1L, UtteranceTag.Kind.NPC_LINE, villager);
        UtteranceTag.Id feedbackId = new UtteranceTag.Id(conv, 2L, UtteranceTag.Kind.FEEDBACK, null);

        Component taggedLine = UtteranceTag.apply(
                Component.literal("<happy>Great to see you!</happy>"), npcId);
        Component fullMessage = Component.literal("Stephan: ")
                .append(taggedLine)
                .append(UtteranceTag.apply(Component.literal(" (+2 ♥)"), feedbackId));

        Component styled = EmotionSourceResolver.formatForChat(
                fullMessage, true, EmotionProfile.SurfaceTone.DARK);
        assertEquals("Stephan: Great to see you! (+2 ♥)", styled.getString());
        assertEquals(npcId, UtteranceTag.read(styled).orElseThrow(),
                "chat formatting must preserve NPC_LINE UtteranceTag");

        Component unstyled = EmotionSourceResolver.formatForChat(
                fullMessage, false, EmotionProfile.SurfaceTone.DARK);
        assertEquals("Stephan: Great to see you! (+2 ♥)", unstyled.getString());
        assertEquals(npcId, UtteranceTag.read(unstyled).orElseThrow());
    }

    @Test
    void sanitizeForSpeechPreservesTranslatablesAndCleansLiterals() {
        Component translatable = Component.translatable("adult.dialogue.greeting.1");
        assertSame(translatable, EmotionSourceResolver.sanitizeForSpeech(translatable),
                "TranslatableContents identity must remain intact for MCA voice pack matching");

        Component literal = Component.literal("<nervous>Um, did you hear that?</nervous>");
        Component cleaned = EmotionSourceResolver.sanitizeForSpeech(literal);
        assertEquals("Um, did you hear that?", cleaned.getString());
    }

    @Test
    void historyAndNarratorNeverLeakRawEmotionMarkup() {
        ClientDialogueHistory.clear();
        ClientDialogueHistory.spoken("test:1", Component.literal("Elena"),
                Component.literal("<sad>It rained all morning.</sad>"));
        assertFalse(ClientDialogueHistory.get().entries().isEmpty());
        assertEquals("It rained all morning.",
                ClientDialogueHistory.get().entries().get(0).text().getString());
        ClientDialogueHistory.clear();

        List<Component> narrated = new ArrayList<>();
        DialogueChoiceNarrator narrator = new DialogueChoiceNarrator(narrated::add);
        narrator.offer(10L, 1);
        narrator.focus(10L, 0, 1, Component.literal("<excited>Tell me everything!</excited>"));
        narrator.locked(10L, 0, Component.literal("<happy>Sounds good!</happy>"));
        assertEquals(3, narrated.size());
        for (Component item : narrated) {
            assertFalse(item.getString().contains("<excited>"));
            assertFalse(item.getString().contains("<happy>"));
        }
        assertEquals("Tell me everything!",
                ((Component) ((net.minecraft.network.chat.contents.TranslatableContents) narrated.get(1).getContents())
                        .getArgs()[2]).getString());
    }

    @Test
    void presentationSettingsExposeAndCycleEmotionControls() {
        final boolean[] formatting = {true};
        final boolean[] anims = {true};
        final double[] intensity = {1.0D};
        final double[] duration = {6.0D};
        final boolean[] pacing = {true};
        PresentationSettings settings = new PresentationSettings(new PresentationSettings.Store() {
            @Override public dev.otectus.mcaconversations.McaConversationsConfig.DialogueMenuStyle style() {
                return dev.otectus.mcaconversations.McaConversationsConfig.DialogueMenuStyle.CINEMATIC;
            }
            @Override public void style(dev.otectus.mcaconversations.McaConversationsConfig.DialogueMenuStyle v) {}
            @Override public dev.otectus.mcaconversations.McaConversationsConfig.MotionMode motion() {
                return dev.otectus.mcaconversations.McaConversationsConfig.MotionMode.FULL;
            }
            @Override public void motion(dev.otectus.mcaconversations.McaConversationsConfig.MotionMode v) {}
            @Override public dev.otectus.mcaconversations.McaConversationsConfig.QuestionReveal reveal() {
                return dev.otectus.mcaconversations.McaConversationsConfig.QuestionReveal.NORMAL;
            }
            @Override public void reveal(dev.otectus.mcaconversations.McaConversationsConfig.QuestionReveal v) {}
            @Override public double volume() { return 0.65D; }
            @Override public void volume(double v) {}
            @Override public boolean hints() { return true; }
            @Override public void hints(boolean v) {}
            @Override public boolean legacyOverride() { return false; }
            @Override public boolean townsteadPresent() { return false; }
            @Override public boolean emotionalDialogue() { return formatting[0]; }
            @Override public void emotionalDialogue(boolean v) { formatting[0] = v; }
            @Override public boolean emotionAnimations() { return anims[0]; }
            @Override public void emotionAnimations(boolean v) { anims[0] = v; }
            @Override public double emotionIntensity() { return intensity[0]; }
            @Override public void emotionIntensity(double v) { intensity[0] = v; }
            @Override public double emotionDurationSeconds() { return duration[0]; }
            @Override public void emotionDurationSeconds(double v) { duration[0] = v; }
            @Override public boolean emotionPacing() { return pacing[0]; }
            @Override public void emotionPacing(boolean v) { pacing[0] = v; }
            @Override public void save() {}
        });

        List<String> ids = settings.rows().stream().map(PresentationSettings.Row::id).toList();
        assertTrue(ids.containsAll(List.of(
                "emotion_formatting", "emotion_animations", "emotion_intensity", "emotion_duration", "emotion_pacing")));

        int durIdx = ids.indexOf("emotion_duration");
        assertTrue(settings.cycle(durIdx, 1));
        assertEquals(10.0D, duration[0], 0.001D);

        int intIdx = ids.indexOf("emotion_intensity");
        assertTrue(settings.cycle(intIdx, 1));
        assertEquals(1.25D, intensity[0], 0.001D);

        assertFalse(settings.recommendedChanges().isEmpty());
        assertTrue(settings.applyRecommended());
        assertEquals(1.0D, intensity[0], 0.001D);
        assertEquals(6.0D, duration[0], 0.001D);
    }
}
