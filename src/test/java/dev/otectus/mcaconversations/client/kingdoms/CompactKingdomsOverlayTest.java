package dev.otectus.mcaconversations.client.kingdoms;

import dev.otectus.mcaconversations.network.ConversationRef;
import dev.otectus.mcaconversations.network.DynamicAudiencePageS2C;
import dev.otectus.mcaconversations.support.TestPaths;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Behavioral regressions for the compact "Kingdom Affairs" modal overlay:
 * exclusive rendering and input ownership, responsive layout across GUI scales/viewports/locales,
 * scroll/shortcut isolation, specialist handoff lifecycle, and CHECK status updates.
 */
class CompactKingdomsOverlayTest {

    @AfterEach
    void cleanup() {
        ClientDynamicAudienceState.resetForTest();
    }

    private static DynamicAudiencePageS2C seedPage(UUID villager, boolean acceptsInput, int optionCount) {
        UUID session = UUID.randomUUID();
        ConversationRef ref = new ConversationRef(session, villager);
        List<DynamicAudiencePageS2C.OptionPayload> opts = new ArrayList<>();
        for (int i = 0; i < optionCount; i++) {
            opts.add(new DynamicAudiencePageS2C.OptionPayload(
                    UUID.randomUUID(),
                    "Option " + (i + 1),
                    "Subtitle " + (i + 1),
                    i == optionCount - 1 ? "Requires council authority" : "",
                    i == 0 ? "CONFIRM" : "",
                    i != optionCount - 1,
                    i == 0,
                    i == 0,
                    acceptsInput && i == 0,
                    "",
                    "",
                    Map.of()));
        }
        var cat1 = new DynamicAudiencePageS2C.CategoryPayload(
                "mcakingdoms:local_affairs", "gui.mcaconversations.cinematic.cat.kingdoms.local_affairs", "", 81, opts);
        var cat2 = new DynamicAudiencePageS2C.CategoryPayload(
                "mcakingdoms:politics", "gui.mcaconversations.cinematic.cat.kingdoms.politics", "1", 82, opts);
        var cat3 = new DynamicAudiencePageS2C.CategoryPayload(
                "mcakingdoms:diplomacy", "gui.mcaconversations.cinematic.cat.kingdoms.diplomacy", "", 83, opts);
        var cat4 = new DynamicAudiencePageS2C.CategoryPayload(
                "mcakingdoms:defence", "gui.mcaconversations.cinematic.cat.kingdoms.defence", "", 86, opts);
        var cat5 = new DynamicAudiencePageS2C.CategoryPayload(
                "mcakingdoms:espionage", "gui.mcaconversations.cinematic.cat.kingdoms.espionage", "", 87, opts);
        DynamicAudiencePageS2C page = new DynamicAudiencePageS2C(
                ref, 1L, "mcakingdoms:local_affairs", "root",
                "Dawn Inlet's ledger is current, with one matter needing attention: Food stores are running short here.",
                "", false, null, acceptsInput, acceptsInput ? "Enter decree title" : "",
                List.of(cat1, cat2, cat3, cat4, cat5), "READ", UUID.randomUUID(), "", "",
                Map.of("_scope", "Dawn Inlet"));
        ClientDynamicAudienceState.onPageForTest(new Object(), ref, true, false, 1_000L, page, null);
        return page;
    }

    @Test
    void mouseScrollIsAlwaysConsumedWhileOpenEvenWhenRowsFit() {
        UUID villager = UUID.randomUUID();
        seedPage(villager, false, 3);
        CompactKingdomsOverlay overlay = new CompactKingdomsOverlay();
        overlay.open();

        assertTrue(overlay.mouseScrolled(-1.0D),
                "Scrolling while Kingdom Affairs is open must never fall through to underlying MCA dialogue");
        assertTrue(overlay.mouseScrolled(1.0D),
                "Scrolling up while Kingdom Affairs is open must also be consumed");

        overlay.close();
        assertFalse(overlay.mouseScrolled(-1.0D),
                "Scrolling after Kingdom Affairs closes must hand control back to MCA dialogue");
    }

    @Test
    void nonLeftClicksAndDragReleaseAreConsumedWhileOpenAndHandedBackOnClose() {
        UUID villager = UUID.randomUUID();
        seedPage(villager, false, 4);
        CompactKingdomsOverlay overlay = new CompactKingdomsOverlay();
        overlay.open();

        assertTrue(overlay.mouseClicked(5, 5, GLFW.GLFW_MOUSE_BUTTON_RIGHT, villager),
                "Right-click while open must be consumed so MCA never activates underneath");
        assertTrue(overlay.mouseClicked(5, 5, GLFW.GLFW_MOUSE_BUTTON_MIDDLE, villager),
                "Middle-click while open must be consumed");
        assertTrue(overlay.mouseDragged(10, 10, GLFW.GLFW_MOUSE_BUTTON_LEFT, 1.0D, 1.0D),
                "Mouse drag while open must be consumed");
        assertTrue(overlay.mouseReleased(10, 10, GLFW.GLFW_MOUSE_BUTTON_LEFT),
                "Mouse release while open must be consumed");

        overlay.close();
        assertFalse(overlay.mouseDragged(10, 10, GLFW.GLFW_MOUSE_BUTTON_LEFT, 1.0D, 1.0D));
        assertFalse(overlay.mouseReleased(10, 10, GLFW.GLFW_MOUSE_BUTTON_LEFT));
    }

    @Test
    void typingIntoInputPromptConsumesAllKeysWithoutLeakingToUnderlyingDialogue() {
        UUID villager = UUID.randomUUID();
        seedPage(villager, true, 4);
        CompactKingdomsOverlay overlay = new CompactKingdomsOverlay();
        overlay.open();

        assertTrue(overlay.keyPressed(GLFW.GLFW_KEY_1, villager),
                "Digit key during acceptsInput must be consumed so underlying MCA option 1 cannot fire");
        assertTrue(overlay.keyPressed(GLFW.GLFW_KEY_KP_2, villager),
                "Numpad digit during acceptsInput must be consumed");
        assertTrue(overlay.keyPressed(GLFW.GLFW_KEY_SPACE, villager),
                "Space key during acceptsInput must be consumed so underlying MCA choice cannot fire");
        assertTrue(overlay.keyPressed(GLFW.GLFW_KEY_H, villager),
                "H key during acceptsInput must be consumed so underlying history drawer cannot open");
        assertTrue(overlay.keyPressed(GLFW.GLFW_KEY_P, villager),
                "P key during acceptsInput must be consumed so underlying settings drawer cannot open");
        assertTrue(overlay.keyPressed(GLFW.GLFW_KEY_A, villager),
                "Letter key during acceptsInput must be consumed from keyPressed while GLFW still delivers charTyped");

        assertTrue(overlay.charTyped('A', villager));
        assertTrue(overlay.charTyped('1', villager));
        assertEquals("A1", ClientDynamicAudienceState.inputBuffer());

        // Ctrl+Backspace clears input; Escape closes and clears cleanly.
        assertTrue(overlay.keyPressed(GLFW.GLFW_KEY_BACKSPACE, 0, GLFW.GLFW_MOD_CONTROL, villager));
        assertEquals("", ClientDynamicAudienceState.inputBuffer());

        ClientDynamicAudienceState.pasteInput("Line1\nLine2\tOK");
        assertEquals("Line1Line2OK", ClientDynamicAudienceState.inputBuffer(),
                "Paste must strip control/newline characters cleanly");

        assertTrue(overlay.keyPressed(GLFW.GLFW_KEY_ESCAPE, villager));
        assertFalse(overlay.isOpen(), "Escape must close Kingdom Affairs");
        assertEquals("", ClientDynamicAudienceState.inputBuffer(),
                "Closing Kingdom Affairs must clear transient input buffer");
        assertFalse(overlay.keyPressed(GLFW.GLFW_KEY_1, villager),
                "After close, keyPressed must yield cleanly back to underlying MCA dialogue");
    }

    @Test
    void charTypedIsConsumedWhileOpenEvenWhenPageDoesNotAcceptTextInput() {
        UUID villager = UUID.randomUUID();
        seedPage(villager, false, 4);
        CompactKingdomsOverlay overlay = new CompactKingdomsOverlay();
        overlay.open();

        assertTrue(overlay.charTyped('x', villager),
                "Typed characters must not leak to underlying screen widgets while Kingdom Affairs is open");
        assertEquals("", ClientDynamicAudienceState.inputBuffer());
    }

    @Test
    void keyboardNavigationCyclesTabsAndOptionsWithoutLeakingOrSkippingBounds() {
        UUID villager = UUID.randomUUID();
        seedPage(villager, false, 6);
        CompactKingdomsOverlay overlay = new CompactKingdomsOverlay();
        overlay.open();

        assertEquals(0, overlay.selectedCategoryIdxForTest());
        assertTrue(overlay.keyPressed(GLFW.GLFW_KEY_RIGHT, villager));
        assertEquals(1, overlay.selectedCategoryIdxForTest());
        assertTrue(overlay.keyPressed(GLFW.GLFW_KEY_TAB, 0, GLFW.GLFW_MOD_SHIFT, villager));
        assertEquals(0, overlay.selectedCategoryIdxForTest());
        assertTrue(overlay.keyPressed(GLFW.GLFW_KEY_LEFT, villager));
        assertEquals(4, overlay.selectedCategoryIdxForTest(), "Left from first tab must wrap cleanly to last tab");

        assertTrue(overlay.keyPressed(GLFW.GLFW_KEY_DOWN, villager));
        assertEquals(1, overlay.focusedOptionIdxForTest());
        assertTrue(overlay.keyPressed(GLFW.GLFW_KEY_END, villager));
        assertEquals(5, overlay.focusedOptionIdxForTest());
        assertTrue(overlay.keyPressed(GLFW.GLFW_KEY_HOME, villager));
        assertEquals(0, overlay.focusedOptionIdxForTest());
        assertTrue(overlay.keyPressed(GLFW.GLFW_KEY_KP_3, 0, 0, villager));
        assertEquals(2, overlay.focusedOptionIdxForTest(), "Numpad 3 must focus/select option index 2");
        assertTrue(overlay.keyReleased(GLFW.GLFW_KEY_KP_3, 0, 0));
    }

    @Test
    void equalRevisionInfoCheckUpdatesStatusWithoutClearingInputBuffer() {
        Object conn = new Object();
        UUID session = UUID.randomUUID();
        UUID villager = UUID.randomUUID();
        ConversationRef ref = new ConversationRef(session, villager);
        UUID opId = UUID.randomUUID();
        var cat = new DynamicAudiencePageS2C.CategoryPayload("mcakingdoms:politics", "t", "", 82, List.of());
        var initial = new DynamicAudiencePageS2C(
                ref, 5L, "mcakingdoms:politics", "root", "Council awaits.", "Pending vote.",
                false, null, true, "Note", List.of(cat), "PENDING", opId, "", "", Map.of());
        assertTrue(ClientDynamicAudienceState.onPageForTest(conn, ref, true, false, 1_000L, initial, null));
        ClientDynamicAudienceState.appendInputChar('O');
        ClientDynamicAudienceState.appendInputChar('K');

        var checkReply = new DynamicAudiencePageS2C(
                ref, 5L, "mcakingdoms:politics", "root", "Council awaits.", "Verified: decree enacted.",
                false, null, true, "Note", List.of(cat), "INFO", opId, "", "", Map.of());
        assertTrue(ClientDynamicAudienceState.onPageForTest(conn, ref, true, false, 2_000L, checkReply, null),
                "CHECK status update carrying a new statusLine must be applied even at the same pageRevision");
        assertEquals("Verified: decree enacted.", ClientDynamicAudienceState.currentPageForTest().statusLine());
        assertEquals("OK", ClientDynamicAudienceState.inputBuffer(),
                "CHECK status refresh must preserve the player's typed inputBuffer");
    }

    @Test
    void responsiveLayoutMaintainsNonOverlappingInvariantsAcrossViewportsScalesAndLocales() {
        int[][] viewports = {
                {320, 180}, // 1280x720 @ GUI Scale 4
                {320, 240}, // 640x480 @ GUI Scale 2
                {427, 240}, // 1280x720 @ GUI Scale 3
                {640, 360}, // 1280x720 @ GUI Scale 2
                {960, 540}, // 1920x1080 @ GUI Scale 2
                {1920, 1080} // 1920x1080 @ GUI Scale 1
        };
        // Long Portuguese-style tab labels (Assuntos Locais, Politica, Diplomacia, Tesouro, Justica, Defesa, Espionagem)
        List<Integer> longLocaleTabs = List.of(92, 54, 68, 56, 52, 48, 72);

        for (int[] vp : viewports) {
            int w = vp[0];
            int h = vp[1];
            for (boolean acceptsInput : new boolean[]{false, true}) {
                for (boolean canBack : new boolean[]{false, true}) {
                    for (int selectedTab = 0; selectedTab < longLocaleTabs.size(); selectedTab++) {
                        CompactKingdomsLayout.Layout layout = CompactKingdomsLayout.compute(
                                w, h, 9, longLocaleTabs, selectedTab, 0,
                                10, 0, acceptsInput, canBack, 42, 8, 0, true, 78);

                        CompactKingdomsLayout.Rect panel = layout.panel();
                        assertTrue(panel.x() >= 0 && panel.y() >= 0 && panel.right() <= w && panel.bottom() <= h,
                                "Panel out of bounds at " + w + "x" + h + ": " + panel);
                        assertTrue(layout.headerBar().bottom() <= layout.tabBar().y(),
                                "Header overlaps tab bar at " + w + "x" + h);
                        assertTrue(layout.tabBar().bottom() <= layout.speakerBox().y(),
                                "Tab bar overlaps speaker box at " + w + "x" + h);
                        if (layout.inputBox() != null) {
                            assertTrue(layout.speakerBox().bottom() <= layout.inputBox().y(),
                                    "Speaker box overlaps input box at " + w + "x" + h);
                            assertTrue(layout.inputBox().bottom() <= layout.optionsViewport().y(),
                                    "Input box overlaps options viewport at " + w + "x" + h);
                        }
                        if (layout.backButton() != null) {
                            assertTrue(layout.backButton().bottom() <= layout.optionsViewport().y(),
                                    "Back button overlaps options viewport at " + w + "x" + h);
                        }
                        assertTrue(layout.optionsViewport().bottom() <= layout.footerBar().y(),
                                "Options viewport overlaps footer at " + w + "x" + h);
                        assertTrue(layout.footerBar().bottom() <= panel.bottom(),
                                "Footer overflows panel at " + w + "x" + h);

                        // Active tab must ALWAYS be visible in the tab strip after auto-scroll.
                        final int wantedTab = selectedTab;
                        assertTrue(layout.tabs().stream().anyMatch(t -> t.index() == wantedTab),
                                "Selected tab " + wantedTab + " must remain visible at " + w + "x" + h);
                        for (CompactKingdomsLayout.TabPlacement tp : layout.tabs()) {
                            assertTrue(tp.rect().x() >= layout.tabBar().x()
                                            && tp.rect().right() <= layout.tabBar().right(),
                                    "Tab rect escaped tab bar at " + w + "x" + h);
                            if (layout.tabPrevButton() != null) {
                                assertFalse(tp.rect().intersects(layout.tabPrevButton()),
                                        "Tab overlaps prev arrow at " + w + "x" + h);
                            }
                            if (layout.tabNextButton() != null) {
                                assertFalse(tp.rect().intersects(layout.tabNextButton()),
                                        "Tab overlaps next arrow at " + w + "x" + h);
                            }
                        }

                        // Long 10-line speaker text must expose scrollable overflow instead of silent truncation.
                        if (layout.speakerVisibleLines() > 0 && layout.speakerVisibleLines() < 10) {
                            assertTrue(layout.speakerOverflows(),
                                    "10-line speaker response must flag overflow at " + w + "x" + h);
                            assertTrue(layout.speakerMaxScroll() > 0);
                            assertNotNull(layout.speakerScrollbar());
                        }

                        // Footer buttons must never overlap each other.
                        if (layout.checkButton() != null && layout.rowPrevButton() != null) {
                            assertFalse(layout.checkButton().intersects(layout.rowPrevButton()),
                                    "Check button overlaps row prev button at " + w + "x" + h);
                        }
                    }
                }
            }
        }
    }

    @Test
    void closedTriggerButtonAvoidsExistingTopRightWidgets() {
        var standingButton = new CompactKingdomsLayout.Rect(540, 4, 96, 20);
        var placement = CompactKingdomsLayout.computeTrigger(640, 360, 92, List.of(standingButton));
        assertFalse(placement.rect().intersects(standingButton),
                "Kingdom Affairs closed trigger must avoid overlapping existing InteractScreen widgets");
        assertTrue(placement.rect().x() >= 4 && placement.rect().right() <= 636
                && placement.rect().y() >= 4 && placement.rect().bottom() <= 356);
    }

    @Test
    void interactScreenGivesKingdomAffairsExclusiveRenderAndInputOwnership() throws Exception {
        String mixinSrc = Files.readString(
                TestPaths.of("src/main/java/dev/otectus/mcaconversations/mixin/client/InteractScreenChoiceMixin.java"),
                StandardCharsets.UTF_8);
        String eventsSrc = Files.readString(
                TestPaths.of("src/main/java/dev/otectus/mcaconversations/client/dialogue/InteractScreenChoiceEvents.java"),
                StandardCharsets.UTF_8);
        String cinematicSrc = Files.readString(
                TestPaths.of("src/main/java/dev/otectus/mcaconversations/client/dialogue/cinematic/CinematicDialogueGui.java"),
                StandardCharsets.UTF_8);

        assertTrue(mixinSrc.contains("mcaconversations$kingdomsCompactExclusive()"),
                "InteractScreenChoiceMixin must gate render HEAD and input on exclusive Kingdom Affairs ownership");
        assertTrue(mixinSrc.contains("ClientDynamicAudienceState")
                        && mixinSrc.contains("isSuspendingParentRelease(this)"),
                "InteractScreenChoiceMixin must suspend release during Kingdoms specialist handoffs");
        assertTrue(eventsSrc.contains("MouseButtonPressed.Pre") && eventsSrc.contains("KeyPressed.Pre")
                        && eventsSrc.contains("MouseScrolled.Pre"),
                "InteractScreenChoiceEvents must intercept mouse press, scroll, and key press while Kingdom Affairs is open");
        assertFalse(cinematicSrc.contains(
                        "if (keyCode != GLFW.GLFW_KEY_TAB && keyCode != GLFW.GLFW_KEY_LEFT && keyCode != GLFW.GLFW_KEY_RIGHT\n"
                                + "                        && keyCode != GLFW.GLFW_KEY_PAGE_UP && keyCode != GLFW.GLFW_KEY_PAGE_DOWN) {\n"
                                + "                    return false;"),
                "CinematicDialogueGui must consume printable keys during acceptsInput instead of returning false");
    }
}
