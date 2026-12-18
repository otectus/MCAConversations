package dev.otectus.mcaconversations.client.townstead;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.client.dialogue.PresentationSettings;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DialogueMenuResolverTest {

    @AfterEach
    void resetNotice() {
        DialogueMenuResolver.resetNoticeForTest();
    }

    @Test
    void conversationsSelectedActivatesConversationsEvenWhenTownsteadIsReady() {
        DialogueMenuResolver.Resolution res = DialogueMenuResolver.resolve(true, true, true, true);
        assertEquals(DialogueMenuResolver.Choice.CONVERSATIONS, res.configured());
        assertEquals(DialogueMenuResolver.Choice.CONVERSATIONS, res.active());
        assertEquals(DialogueMenuResolver.FallbackReason.NONE, res.fallbackReason());
        assertFalse(res.isFallback());
        assertFalse(res.isTownsteadActive());
    }

    @Test
    void townsteadSelectedActivatesTownsteadWhenPresentSupportedAndEnabled() {
        DialogueMenuResolver.Resolution res = DialogueMenuResolver.resolve(false, true, true, true);
        assertEquals(DialogueMenuResolver.Choice.TOWNSTEAD_RPG, res.configured());
        assertEquals(DialogueMenuResolver.Choice.TOWNSTEAD_RPG, res.active());
        assertEquals(DialogueMenuResolver.FallbackReason.NONE, res.fallbackReason());
        assertFalse(res.isFallback());
        assertTrue(res.isTownsteadActive());
    }

    @Test
    void townsteadSelectedFallsBackCleanlyAcrossAllUnavailableStatesWhilePreservingPreference() {
        DialogueMenuResolver.Resolution absent = DialogueMenuResolver.resolve(false, false, false, false);
        assertEquals(DialogueMenuResolver.Choice.TOWNSTEAD_RPG, absent.configured());
        assertEquals(DialogueMenuResolver.Choice.CONVERSATIONS, absent.active());
        assertEquals(DialogueMenuResolver.FallbackReason.TOWNSTEAD_ABSENT, absent.fallbackReason());
        assertTrue(absent.isFallback());

        DialogueMenuResolver.Resolution unsupported = DialogueMenuResolver.resolve(false, true, false, false);
        assertEquals(DialogueMenuResolver.Choice.TOWNSTEAD_RPG, unsupported.configured());
        assertEquals(DialogueMenuResolver.Choice.CONVERSATIONS, unsupported.active());
        assertEquals(DialogueMenuResolver.FallbackReason.UNSUPPORTED_TOWNSTEAD, unsupported.fallbackReason());

        DialogueMenuResolver.Resolution disabled = DialogueMenuResolver.resolve(false, true, true, false);
        assertEquals(DialogueMenuResolver.Choice.TOWNSTEAD_RPG, disabled.configured());
        assertEquals(DialogueMenuResolver.Choice.CONVERSATIONS, disabled.active());
        assertEquals(DialogueMenuResolver.FallbackReason.TOWNSTEAD_RPG_DISABLED, disabled.fallbackReason());
        assertEquals("gui.mcaconversations.settings.dialogue_menu.reason.rpg_disabled",
                key(DialogueMenuResolver.fallbackReasonText(disabled.fallbackReason())));
    }

    @Test
    void oneShotFallbackNoticeFiresOncePerFallbackAndResetsWhenResolvedOrSwitched() {
        DialogueMenuResolver.Resolution disabled = DialogueMenuResolver.resolve(false, true, true, false);
        assertTrue(DialogueMenuResolver.consumeOneShotFallbackNotice(disabled).isPresent());
        assertTrue(DialogueMenuResolver.consumeOneShotFallbackNotice(disabled).isEmpty(),
                "Repeated openings in the same fallback state must not spam warnings");

        DialogueMenuResolver.Resolution active = DialogueMenuResolver.resolve(false, true, true, true);
        assertTrue(DialogueMenuResolver.consumeOneShotFallbackNotice(active).isEmpty());

        assertTrue(DialogueMenuResolver.consumeOneShotFallbackNotice(disabled).isPresent(),
                "Notice re-arms after returning from a non-fallback state");
    }

    @Test
    void togglingDialogueMenuPreservesStyleAndMotionAndResetLeavesDialogueMenuIntact() {
        MockStore store = new MockStore(true, false);
        store.style(McaConversationsConfig.DialogueMenuStyle.RESPONSIVE);
        store.motion(McaConversationsConfig.MotionMode.REDUCED);

        PresentationSettings settings = new PresentationSettings(store);
        int menuIdx = indexOf(settings, "dialogue_menu");
        assertTrue(menuIdx >= 0);
        assertNotNull(settings.rows().get(menuIdx).tooltip(),
                "Dialogue menu row must carry the presentation-only tooltip");

        assertTrue(settings.cycle(menuIdx, 1));
        assertTrue(store.overrideTownsteadDialogueGui());
        assertEquals(McaConversationsConfig.DialogueMenuStyle.RESPONSIVE, store.style());
        assertEquals(McaConversationsConfig.MotionMode.REDUCED, store.motion());
        assertEquals("gui.mcaconversations.settings.townstead_overridden", key(settings.townsteadNote()));

        assertTrue(settings.cycle(menuIdx, 1));
        assertFalse(store.overrideTownsteadDialogueGui());
        assertEquals("gui.mcaconversations.settings.townstead", key(settings.townsteadNote()));

        assertFalse(settings.recommendedChanges().isEmpty());
        assertTrue(settings.applyRecommended());
        assertFalse(store.overrideTownsteadDialogueGui(),
                "Reset to recommended must leave saved Townstead RPG preference unchanged");

        MockStore coldNoTownstead = new MockStore(false, true);
        assertNull(new PresentationSettings(coldNoTownstead).townsteadNote());
    }

    private static int indexOf(PresentationSettings settings, String id) {
        var rows = settings.rows();
        for (int i = 0; i < rows.size(); i++) {
            if (id.equals(rows.get(i).id())) {
                return i;
            }
        }
        return -1;
    }

    private static String key(Component c) {
        return c != null && c.getContents() instanceof TranslatableContents tc ? tc.getKey() : "";
    }

    private static final class MockStore implements PresentationSettings.Store {
        private final boolean townsteadLoaded;
        private boolean override;
        private McaConversationsConfig.DialogueMenuStyle style = McaConversationsConfig.DialogueMenuStyle.CINEMATIC;
        private McaConversationsConfig.MotionMode motion = McaConversationsConfig.MotionMode.FULL;
        private McaConversationsConfig.QuestionReveal reveal = McaConversationsConfig.QuestionReveal.NORMAL;
        private double volume = 0.7D;
        private boolean hints = true;

        private MockStore(boolean townsteadLoaded, boolean override) {
            this.townsteadLoaded = townsteadLoaded;
            this.override = override;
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
        @Override public boolean legacyOverride() { return true; }
        @Override public boolean townsteadPresent() { return townsteadLoaded && !override; }
        @Override public boolean townsteadLoaded() { return townsteadLoaded; }
        @Override public boolean overrideTownsteadDialogueGui() { return override; }
        @Override public void overrideTownsteadDialogueGui(boolean value) { this.override = value; }
        @Override public void save() {}
    }
}
