package dev.otectus.mcaconversations.client.dialogue;

import dev.otectus.mcaconversations.McaConversationsConfig.DialogueMenuStyle;
import dev.otectus.mcaconversations.McaConversationsConfig.MotionMode;
import dev.otectus.mcaconversations.McaConversationsConfig.QuestionReveal;
import dev.otectus.mcaconversations.client.kingdoms.CompactKingdomsLayout;
import dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exhaustive style-recovery matrix tests across all 4 configured styles, legacy
 * {@code numberedResponses=false} override values, both menu hosts, Townstead availability states,
 * save failure rollback, collision-avoiding native trigger layout, and text-input screen guards.
 */
class StyleRecoveryTest {

    private static final class MatrixStore implements PresentationSettings.Store {
        DialogueMenuStyle style = DialogueMenuStyle.CINEMATIC;
        MotionMode motion = MotionMode.REDUCED;
        QuestionReveal reveal = QuestionReveal.OFF;
        double volume = 0.65D;
        boolean hints = true;
        boolean legacyOverride;
        boolean overrideTownsteadGui = true;
        boolean townsteadLoaded;
        boolean townsteadSupported = true;
        boolean townsteadRpgEnabled = true;
        boolean failNextSave;
        int saveAttempts;

        @Override public DialogueMenuStyle style() { return style; }
        @Override public void style(DialogueMenuStyle value) { style = value; }
        @Override public MotionMode motion() { return motion; }
        @Override public void motion(MotionMode value) { motion = value; }
        @Override public QuestionReveal reveal() { return reveal; }
        @Override public void reveal(QuestionReveal value) { reveal = value; }
        @Override public double volume() { return volume; }
        @Override public void volume(double value) { volume = value; }
        @Override public boolean hints() { return hints; }
        @Override public void hints(boolean value) { hints = value; }
        @Override public boolean legacyOverride() { return legacyOverride; }
        @Override public void clearLegacyOverride() { legacyOverride = false; }
        @Override public void legacyOverride(boolean active) { legacyOverride = active; }
        @Override public boolean townsteadPresent() {
            return DialogueMenuResolver.resolve(overrideTownsteadGui, townsteadLoaded,
                    townsteadSupported, townsteadRpgEnabled).isTownsteadActive();
        }
        @Override public boolean townsteadLoaded() { return townsteadLoaded; }
        @Override public boolean townsteadSupported() { return townsteadSupported; }
        @Override public boolean townsteadRpgEnabled() { return townsteadRpgEnabled; }
        @Override public boolean overrideTownsteadDialogueGui() { return overrideTownsteadGui; }
        @Override public void overrideTownsteadDialogueGui(boolean value) { overrideTownsteadGui = value; }
        @Override public void save() { saveAttempts++; }
        @Override
        public boolean trySave() {
            saveAttempts++;
            return !failNextSave;
        }
    }

    @Test
    void everyStyleLegacyAndTownsteadCombinationRecoversToCinematicWithoutEditingToml() {
        for (DialogueMenuStyle initialStyle : DialogueMenuStyle.values()) {
            for (boolean initialLegacy : new boolean[]{false, true}) {
                for (boolean initialOverrideTownstead : new boolean[]{true, false}) {
                    for (int tsState = 0; tsState < 4; tsState++) {
                        MatrixStore store = new MatrixStore();
                        store.style = initialStyle;
                        store.legacyOverride = initialLegacy;
                        store.overrideTownsteadGui = initialOverrideTownstead;
                        store.townsteadLoaded = tsState > 0;
                        store.townsteadSupported = tsState != 2;
                        store.townsteadRpgEnabled = tsState != 3;
                        store.volume = 0.35D;

                        PresentationSettings settings = new PresentationSettings(store);

                        // Passive read on launch must NEVER silently overwrite a user's legacy flag.
                        if (initialLegacy) {
                            assertEquals(DialogueMenuStyle.MCA_ORIGINAL, settings.effectiveStyle(),
                                    "passive migration must preserve legacy numberedResponses=false override");
                        } else {
                            assertEquals(initialStyle, settings.effectiveStyle());
                        }

                        // Explicit single-purpose Restore Cinematic recovers style while preserving
                        // unrelated volume and menu host preferences.
                        PresentationSettings.UpdateResult restored = settings.restoreDefaultStyle();
                        assertTrue(restored.saved());
                        assertEquals(DialogueMenuStyle.CINEMATIC, settings.effectiveStyle());
                        assertEquals(DialogueMenuStyle.CINEMATIC, settings.configuredStyle());
                        assertFalse(settings.hasLegacyOverride(),
                                "restoring Cinematic must clear conflicting legacy override");
                        assertEquals(0.35D, store.volume, 1.0E-9D,
                                "single-purpose style recovery must preserve unrelated preferences");
                        assertEquals(initialOverrideTownstead, store.overrideTownsteadGui,
                                "single-purpose style recovery must preserve menu host preference");

                        // If Townstead RPG was selected, switching host back to Conversations also succeeds.
                        if (!initialOverrideTownstead) {
                            PresentationSettings.UpdateResult hostRes = settings.selectMenuHost(
                                    DialogueMenuResolver.Choice.CONVERSATIONS, true);
                            assertTrue(hostRes.saved());
                            assertEquals(DialogueMenuResolver.Choice.CONVERSATIONS,
                                    hostRes.menuResolution().active());
                        }
                    }
                }
            }
        }
    }

    @Test
    void selectingOriginalMcaDoesNotInventPermanentLegacyTrapAndSaveFailureRollsBack() {
        MatrixStore store = new MatrixStore();
        PresentationSettings settings = new PresentationSettings(store);

        PresentationSettings.UpdateResult toOriginal = settings.selectStyle(DialogueMenuStyle.MCA_ORIGINAL);
        assertTrue(toOriginal.changed());
        assertTrue(toOriginal.saved());
        assertEquals(DialogueMenuStyle.MCA_ORIGINAL, settings.effectiveStyle());
        assertFalse(store.legacyOverride,
                "switching to MCA_ORIGINAL must use explicit enum without setting legacy trap");

        // Failed save maintains last valid setting and reports save_failed.
        store.failNextSave = true;
        PresentationSettings.UpdateResult failed = settings.selectStyle(DialogueMenuStyle.MINIMAL);
        assertFalse(failed.saved());
        assertFalse(failed.changed());
        assertEquals(DialogueMenuStyle.MCA_ORIGINAL, settings.effectiveStyle(),
                "failed save must maintain previous valid style");
        assertInstanceOf(TranslatableContents.class, failed.statusMessage().getContents());
        assertEquals("gui.mcaconversations.settings.save_failed",
                ((TranslatableContents) failed.statusMessage().getContents()).getKey());

        // Subsequent save succeeds cleanly.
        store.failNextSave = false;
        PresentationSettings.UpdateResult toMinimal = settings.selectStyle(DialogueMenuStyle.MINIMAL);
        assertTrue(toMinimal.saved());
        assertEquals(DialogueMenuStyle.MINIMAL, settings.effectiveStyle());
    }

    @Test
    void nativeSettingsTriggerAvoidsCollisionsAndStaysOnScreenAtSmallGuiScales() {
        List<CompactKingdomsLayout.Rect> occupied = List.of(
                new CompactKingdomsLayout.Rect(240, 214, 72, 18),
                new CompactKingdomsLayout.Rect(240, 192, 72, 18));
        CompactKingdomsLayout.Rect trigger = NativeSettingsOverlay.computeTriggerRect(320, 240, 56, occupied);
        assertTrue(trigger.x() >= 4 && trigger.right() <= 316, "trigger X out of bounds: " + trigger);
        assertTrue(trigger.y() >= 4 && trigger.bottom() <= 236, "trigger Y out of bounds: " + trigger);
        for (CompactKingdomsLayout.Rect existing : occupied) {
            assertFalse(trigger.intersects(existing), "trigger collided with existing widget: " + trigger);
        }
    }

    @Test
    void settingsKeybindEvaluatesActualScreenHierarchyAndTextEntryGuards() {
        class StubHostScreen extends net.minecraft.client.gui.screens.Screen implements InteractScreenChoiceHost {
            boolean typing;
            StubHostScreen() { super(net.minecraft.network.chat.Component.empty()); }
            @Override public boolean mcaconversations$isKingdomsOverlayOpen() { return false; }
            @Override public boolean mcaconversations$onKingdomsMouseClicked(double x, double y, int b) { return false; }
            @Override public boolean mcaconversations$onKingdomsMouseScrolled(double x, double y, double d) { return false; }
            @Override public boolean mcaconversations$onKingdomsKeyPressed(int k, int s, int m) { return false; }
            @Override public boolean mcaconversations$isNativeSettingsOpen() { return false; }
            @Override public boolean mcaconversations$onNativeSettingsMouseClicked(double x, double y, int b) { return false; }
            @Override public boolean mcaconversations$onNativeSettingsMouseScrolled(double x, double y, double d) { return false; }
            @Override public boolean mcaconversations$onNativeSettingsKeyPressed(int k, int s, int m) { return false; }
            @Override public boolean mcaconversations$toggleSettingsUi() { return true; }
            @Override public boolean mcaconversations$isTextEntryActive() { return typing; }
            @Override public boolean mcaconversations$onCharTyped(char c, int m) { return false; }
            @Override public boolean mcaconversations$onKeyReleased(int k, int s, int m) { return false; }
            @Override public boolean mcaconversations$onMouseReleased(double x, double y, int b) { return false; }
            @Override public boolean mcaconversations$onMouseDragged(double x, double y, int b, double dx, double dy) { return false; }
            @Override public void mcaconversations$onScreenClosing() { }
        }
        StubHostScreen host = new StubHostScreen();
        assertTrue(ConversationSettingsKeybind.canTriggerFromScreen(false, host, false));
        assertFalse(ConversationSettingsKeybind.canTriggerFromScreen(true, host, false),
                "unbound key must not trigger");

        host.typing = true;
        assertFalse(ConversationSettingsKeybind.canTriggerFromScreen(false, host, false),
                "active inline governance input must block settings hotkey");

        host.typing = false;
        net.minecraft.client.gui.components.EditBox editBox =
                new net.minecraft.client.gui.components.EditBox(null, 0, 0, 80, 20,
                        net.minecraft.network.chat.Component.empty());
        host.setFocused(editBox);
        assertFalse(ConversationSettingsKeybind.canTriggerFromScreen(false, host, false),
                "focused EditBox must block settings hotkey");

        net.minecraft.client.gui.screens.ChatScreen chatScreen = new net.minecraft.client.gui.screens.ChatScreen("");
        assertFalse(ConversationSettingsKeybind.canTriggerFromScreen(false, chatScreen, false),
                "ChatScreen must block settings hotkey");

        net.minecraft.client.gui.screens.Screen thirdPartyScreen =
                new net.minecraft.client.gui.screens.Screen(net.minecraft.network.chat.Component.empty()) { };
        assertFalse(ConversationSettingsKeybind.canTriggerFromScreen(false, thirdPartyScreen, false),
                "unrelated third-party screen must not be hijacked");
    }
}
