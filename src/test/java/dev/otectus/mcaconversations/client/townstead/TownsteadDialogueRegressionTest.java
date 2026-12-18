package dev.otectus.mcaconversations.client.townstead;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.client.dialogue.PresentationSettings;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pre-fix failing regression checks covering reported 2.0.2/0.8.2 defects. */
class TownsteadDialogueRegressionTest {

    @Test
    void presentationSettingsExposesDialogueMenuSelectorWhenTownsteadIsPresent() {
        PresentationSettings settings = new PresentationSettings(new StubStore(true, true));
        boolean hasDialogueMenuRow = settings.rows().stream()
                .anyMatch(row -> "dialogue_menu".equals(row.id()));
        assertTrue(hasDialogueMenuRow,
                "PresentationSettings must expose a Dialogue menu selector when Townstead is loaded");
    }

    private static final class StubStore implements PresentationSettings.Store {
        private final boolean townsteadPresent;
        private boolean legacyOverride;
        private McaConversationsConfig.DialogueMenuStyle style = McaConversationsConfig.DialogueMenuStyle.CINEMATIC;
        private McaConversationsConfig.MotionMode motion = McaConversationsConfig.MotionMode.FULL;
        private McaConversationsConfig.QuestionReveal reveal = McaConversationsConfig.QuestionReveal.NORMAL;
        private double volume = 0.7;
        private boolean hints = true;

        private StubStore(boolean townsteadPresent, boolean legacyOverride) {
            this.townsteadPresent = townsteadPresent;
            this.legacyOverride = legacyOverride;
        }

        @Override public McaConversationsConfig.DialogueMenuStyle style() { return style; }
        @Override public void style(McaConversationsConfig.DialogueMenuStyle style) { this.style = style; }
        @Override public McaConversationsConfig.MotionMode motion() { return motion; }
        @Override public void motion(McaConversationsConfig.MotionMode motion) { this.motion = motion; }
        @Override public McaConversationsConfig.QuestionReveal reveal() { return reveal; }
        @Override public void reveal(McaConversationsConfig.QuestionReveal reveal) { this.reveal = reveal; }
        @Override public double volume() { return volume; }
        @Override public void volume(double volume) { this.volume = volume; }
        @Override public boolean hints() { return hints; }
        @Override public void hints(boolean hints) { this.hints = hints; }
        @Override public boolean legacyOverride() { return legacyOverride; }
        @Override public boolean townsteadPresent() { return townsteadPresent; }
        @Override public void save() {}
    }
}
