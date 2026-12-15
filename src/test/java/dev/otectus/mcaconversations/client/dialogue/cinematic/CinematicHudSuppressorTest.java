package dev.otectus.mcaconversations.client.dialogue.cinematic;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CinematicHudSuppressorTest {

    @Test
    void suppressesClutterOverlaysOnlyWhenCinematicAndConfigured() {
        assertTrue(CinematicHudSuppressor.shouldSuppressOverlay("crosshair", true, true, false));
        assertTrue(CinematicHudSuppressor.shouldSuppressOverlay("hotbar", true, true, false));
        assertTrue(CinematicHudSuppressor.shouldSuppressOverlay("player_health", true, true, false));
        assertTrue(CinematicHudSuppressor.shouldSuppressOverlay("experience_bar", true, true, false));
        assertTrue(CinematicHudSuppressor.shouldSuppressOverlay("chat_panel", true, true, false));
        assertTrue(CinematicHudSuppressor.shouldSuppressOverlay("chat", true, true, false));

        assertFalse(CinematicHudSuppressor.shouldSuppressOverlay("crosshair", false, true, false));
        assertFalse(CinematicHudSuppressor.shouldSuppressOverlay("crosshair", true, false, false));
    }

    @Test
    void giftModeKeepsHotbarAndItemNameWhileHidingCrosshairAndChatPanel() {
        assertFalse(CinematicHudSuppressor.shouldSuppressOverlay("hotbar", true, true, true));
        assertFalse(CinematicHudSuppressor.shouldSuppressOverlay("item_name", true, true, true));
        assertFalse(CinematicHudSuppressor.shouldSuppressOverlay("selected_item_name", true, true, true));
        assertTrue(CinematicHudSuppressor.shouldSuppressOverlay("crosshair", true, true, true));
        assertTrue(CinematicHudSuppressor.shouldSuppressOverlay("chat_panel", true, true, true));
        assertTrue(CinematicHudSuppressor.shouldSuppressOverlay("chat", true, true, true));
    }

    @Test
    void essentialOverlaysSuchAsSubtitlesAndDebugStayVisible() {
        assertFalse(CinematicHudSuppressor.shouldSuppressOverlay("subtitles", true, true, false));
        assertFalse(CinematicHudSuppressor.shouldSuppressOverlay("debug_text", true, true, false));
        assertFalse(CinematicHudSuppressor.shouldSuppressOverlay("fps_graph", true, true, false));
    }

    @Test
    void suppressesActiveSpeakerAndGroupNametagsOutsideGiftMode() {
        UUID speaker = UUID.randomUUID();
        UUID companion = UUID.randomUUID();
        UUID bystander = UUID.randomUUID();

        assertTrue(CinematicHudSuppressor.shouldSuppressNameTag(
                speaker, speaker, List.of(speaker, companion), true, true, false));
        assertTrue(CinematicHudSuppressor.shouldSuppressNameTag(
                companion, speaker, List.of(speaker, companion), true, true, false));
        assertFalse(CinematicHudSuppressor.shouldSuppressNameTag(
                bystander, speaker, List.of(speaker, companion), true, true, false));
        assertFalse(CinematicHudSuppressor.shouldSuppressNameTag(
                speaker, speaker, List.of(speaker), true, true, true));
        assertFalse(CinematicHudSuppressor.shouldSuppressNameTag(
                speaker, speaker, List.of(speaker), false, true, false));
        assertFalse(CinematicHudSuppressor.shouldSuppressNameTag(
                speaker, speaker, List.of(speaker), true, false, false));
    }
}
