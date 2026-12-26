package dev.otectus.mcaconversations.interactioncheck;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Live packaged-client regression & before/after capture scenario for the Kingdom Affairs overlay
 * inside MCA's {@code InteractScreen}.
 *
 * <p>Activated only with {@code -Dinteraction.kingdomAffairs=true}. Supports {@code -Dinteraction.captureOnly=true}
 * for reproducing and diagnosing the pre-fix baseline jar without failing on expected pre-fix bugs.
 * Identical across Forge 1.20.1 and NeoForge 1.21.1.
 */
final class KingdomAffairsScenario {

    private KingdomAffairsScenario() {
    }

    static void script(InteractionScenario s, InteractionScenario.Loaded loaded) {
        boolean captureOnly = Boolean.getBoolean("interaction.captureOnly");
        String prefix = captureOnly ? "BEFORE" : "AFTER";
        List<String> diagnostics = new ArrayList<>();
        diagnostics.add("mode=" + prefix
                + " kingdoms=" + loaded.test("mcakingdoms")
                + " reputation=" + loaded.test("mcareputation")
                + " quests=" + loaded.test("mcaquests")
                + " townstead=" + loaded.test("townstead")
                + " immediatelyfast=" + loaded.test("immediatelyfast"));

        s.add("prepare flat world & Dawn Inlet settlement", () -> {
            s.command("gamerule doDaylightCycle false");
            s.command("gamerule doMobSpawning false");
            s.command("time set 1000");
            s.command("kingdoms village create 64 Dawn Inlet");
        }, () -> true, 20);

        s.add("assign Dawn Inlet to Serenum and bootstrap charter government", () -> {
            s.command("kingdoms village setkingdom \"Dawn Inlet\" mcakingdoms:serenum");
            s.command("kingdoms politics bootstrap mcakingdoms:serenum \"Dawn Inlet\" mcakingdoms:serenum_charter");
            s.command("kingdoms residence register");
        }, () -> true, 25);

        s.add("summon adult MCA villagers in Dawn Inlet", () -> {
            if (s.nearbyVillagers().size() < 2) {
                s.command("summon mca:male_villager ~1.5 ~ ~ {PersistenceRequired:1b,Age:0}");
                s.command("summon mca:female_villager ~-1.5 ~ ~ {PersistenceRequired:1b,Age:0}");
            }
        }, () -> s.nearbyVillagers().size() >= 2, 30);

        s.add("record adult villager ids and ensure adult age", () -> {
            List<UUID> ids = s.nearbyVillagers();
            s.setVillagerId(0, ids.get(0));
            s.setVillagerId(1, ids.get(1));
            s.onServer(() -> {
                for (var level : s.mc().getSingleplayerServer().getAllLevels()) {
                    for (int i = 0; i < 2; i++) {
                        var entity = level.getEntity(ids.get(i));
                        if (entity instanceof net.minecraft.world.entity.AgeableMob mob && mob.getAge() < 0) {
                            mob.setAge(0);
                        }
                        if (entity != null) {
                            forceMcaAdult(entity);
                            invalidateKingdomsAdulthoodCache(ids.get(i));
                        }
                    }
                }
                return null;
            });
        }, () -> s.villagerId(0) != null, 15);

        if (captureOnly) {
            scriptBaselineCapture(s, diagnostics);
        } else {
            scriptFullVerification(s, loaded, diagnostics);
        }

        s.add("write diagnostics report", () -> {
            try {
                Files.writeString(s.output().resolve(prefix + "_DIAGNOSTICS.txt"),
                        String.join("\n", diagnostics) + "\n");
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        }, () -> true, 2);
    }

    // ---------------------------------------------------------------- BEFORE baseline reproduction

    private static void scriptBaselineCapture(InteractionScenario s, List<String> diagnostics) {
        s.add("BEFORE: select MINIMAL style", () -> InteractionScenario.selectStyle("MINIMAL"), () -> true, 5);
        s.open("MINIMAL", 0);
        s.press("MINIMAL", "main", "talk");
        s.add("BEFORE: wait for DialogueChoiceRenderer card and Kingdom Affairs trigger", () -> {
        }, () -> s.interactScreen() != null
                && rendererHasCard(s.interactScreen())
                && triggerRect(s.interactScreen()) != null, 15, 200);
        s.screenshot("BEFORE-minimal-talk");

        s.add("BEFORE: open Kingdom Affairs overlay", () -> {
            Screen screen = s.interactScreen();
            int[] trig = triggerRect(screen);
            if (trig == null) {
                throw new AssertionError("No Kingdom Affairs trigger rect on baseline");
            }
            clickAt(screen, trig[0] + trig[2] / 2.0, trig[1] + trig[3] / 2.0, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        }, () -> isOverlayOpen(s.interactScreen()) && currentPage(s.villagerId(0)).isPresent(), 15, 160);

        s.screenshot("BEFORE-minimal-kingdom-affairs");

        s.add("BEFORE: probe scroll & shortcut leakage on baseline", () -> {
            Screen screen = s.interactScreen();
            int pageBefore = rendererPage(screen);
            String utilBefore = rendererUtilityMode(screen);
            boolean scrollHandled = scrollScreen(screen, screen.width / 2.0, screen.height / 2.0, -1.0);
            int pageAfterScroll = rendererPage(screen);
            dispatchKey(s.mc(), GLFW.GLFW_KEY_H, 0);
            String utilAfterH = rendererUtilityMode(screen);
            dispatchKey(s.mc(), GLFW.GLFW_KEY_P, 0);
            String utilAfterP = rendererUtilityMode(screen);
            boolean charHandled = Boolean.TRUE.equals(
                    InteractionScenario.invoke(screen, "mcaconversations$onCharTyped", 'z', 0));
            diagnostics.add("BEFORE_MINIMAL_SCROLL_HANDLED=" + scrollHandled
                    + " pageBefore=" + pageBefore + " pageAfterScroll=" + pageAfterScroll);
            diagnostics.add("BEFORE_MINIMAL_UTIL_BEFORE=" + utilBefore
                    + " afterH=" + utilAfterH + " afterP=" + utilAfterP);
            diagnostics.add("BEFORE_MINIMAL_CHAR_HANDLED_WHEN_NO_INPUT=" + charHandled);
            diagnostics.add("BEFORE_CATEGORIES=" + categoryTitles(s.villagerId(0)));
        }, () -> true, 5);

        s.screenshot("BEFORE-minimal-after-leak-probes");
        s.close("MINIMAL");

        s.add("BEFORE: check MCA_ORIGINAL trigger visibility", () -> InteractionScenario.selectStyle("MCA_ORIGINAL"),
                () -> true, 5);
        s.open("MCA_ORIGINAL", 0);
        s.press("MCA_ORIGINAL", "main", "talk");
        s.settle("BEFORE: let MCA_ORIGINAL render", 20);
        s.add("BEFORE: record MCA_ORIGINAL trigger rect", () -> {
            int[] trig = triggerRect(s.interactScreen());
            diagnostics.add("BEFORE_MCA_ORIGINAL_TRIGGER_PRESENT=" + (trig != null));
        }, () -> true, 2);
        s.close("MCA_ORIGINAL");
    }

    // ---------------------------------------------------------------- AFTER full verification

    private static void scriptFullVerification(InteractionScenario s, InteractionScenario.Loaded loaded,
                                               List<String> diagnostics) {
        AtomicInteger initialWidgetCount = new AtomicInteger(-1);
        AtomicReference<Screen> savedHostScreen = new AtomicReference<>();
        AtomicLong savedRevision = new AtomicLong(-1L);

        // 1. MINIMAL mode: primary reported bug, exclusive render, full input isolation, live nav, resize, restore
        s.add("AFTER: select MINIMAL style", () -> InteractionScenario.selectStyle("MINIMAL"), () -> true, 5);
        s.open("MINIMAL", 0);
        s.press("MINIMAL", "main", "talk");
        s.add("AFTER: wait for DialogueChoiceRenderer card and non-overlapping trigger", () -> {
        }, () -> s.interactScreen() != null
                && rendererHasCard(s.interactScreen())
                && triggerRect(s.interactScreen()) != null, 15, 200);

        s.add("AFTER: verify trigger avoids all visible InteractScreen widgets", () -> {
            Screen screen = s.interactScreen();
            savedHostScreen.set(screen);
            initialWidgetCount.set(screen.children().size());
            int[] trig = triggerRect(screen);
            assertNoWidgetOverlap("MINIMAL trigger", screen, trig);
            diagnostics.add("MINIMAL_TRIGGER_RECT=" + rectString(trig)
                    + " initialWidgets=" + initialWidgetCount.get());
        }, () -> true, 2);
        s.screenshot("AFTER-minimal-talk");

        s.add("AFTER: click Kingdom Affairs trigger in MINIMAL mode", () -> {
            Screen screen = s.interactScreen();
            int[] trig = triggerRect(screen);
            clickAt(screen, trig[0] + trig[2] / 2.0, trig[1] + trig[3] / 2.0, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        }, () -> isOverlayOpen(s.interactScreen()) && currentPage(s.villagerId(0)).isPresent(), 15, 160);

        s.add("AFTER: verify Dawn Inlet categories and panel bounds", () -> {
            Screen screen = s.interactScreen();
            List<String> cats = categoryTitles(s.villagerId(0));
            diagnostics.add("AFTER_CATEGORIES=" + cats);
            if (cats.size() < 2) {
                throw new AssertionError("Expected multiple Kingdom Affairs categories, got: " + cats);
            }
            assertPanelFitsScreen("MINIMAL scale2", screen);
        }, () -> true, 2);
        s.screenshot("AFTER-minimal-kingdom-affairs-local");

        // Exhaustive input isolation checks while Kingdom Affairs is open over active DialogueChoiceRenderer
        s.add("AFTER: verify scroll, clicks, shortcuts, and charTyped are exclusively consumed", () -> {
            Screen screen = s.interactScreen();
            int pageBefore = rendererPage(screen);
            String utilBefore = rendererUtilityMode(screen);
            String layoutBefore = s.layout();
            int widgetsBefore = screen.children().size();

            // Mouse wheel scrolls (inside panel and on outer scrim) must be consumed without scrolling underlying dialogue
            boolean scrollDown = scrollScreen(screen, screen.width / 2.0, screen.height / 2.0, -1.0);
            boolean scrollUp = scrollScreen(screen, 8.0, 8.0, 1.0);
            if (!scrollDown || !scrollUp) {
                throw new AssertionError("mouseScrolled was not consumed: down=" + scrollDown + " up=" + scrollUp);
            }
            if (rendererPage(screen) != pageBefore) {
                throw new AssertionError("Underlying DialogueChoiceRenderer page leaked on scroll: "
                        + pageBefore + " -> " + rendererPage(screen));
            }

            // Right click, middle click, and left click on dimmed scrim must all be consumed with no click-through
            boolean rightHandled = screen.mouseClicked(screen.width / 2.0, screen.height / 2.0, GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            boolean middleHandled = screen.mouseClicked(screen.width / 2.0, screen.height / 2.0, GLFW.GLFW_MOUSE_BUTTON_MIDDLE);
            boolean scrimHandled = screen.mouseClicked(6.0, 6.0, GLFW.GLFW_MOUSE_BUTTON_LEFT);
            if (!rightHandled || !middleHandled || !scrimHandled) {
                throw new AssertionError("Mouse clicks were not exclusively consumed: right=" + rightHandled
                        + " middle=" + middleHandled + " scrim=" + scrimHandled);
            }
            if (s.mc().screen != screen || !isOverlayOpen(screen)) {
                throw new AssertionError("Non-action clicks closed overlay or screen");
            }

            // Keyboard shortcuts (H, P, Space, 9, charTyped) must never leak into underlying DialogueChoiceRenderer
            dispatchKey(s.mc(), GLFW.GLFW_KEY_H, 0);
            dispatchKey(s.mc(), GLFW.GLFW_KEY_P, 0);
            dispatchKey(s.mc(), GLFW.GLFW_KEY_SPACE, 0);
            dispatchKey(s.mc(), GLFW.GLFW_KEY_9, 0);
            dispatchChar(s.mc(), 'q', 0);
            boolean charConsumed = Boolean.TRUE.equals(
                    InteractionScenario.invoke(screen, "mcaconversations$onCharTyped", 'q', 0));
            if (!charConsumed) {
                throw new AssertionError("charTyped was not consumed while Kingdom Affairs modal is open");
            }
            if (!utilBefore.equals(rendererUtilityMode(screen))) {
                throw new AssertionError("Underlying utility drawer leaked open: "
                        + utilBefore + " -> " + rendererUtilityMode(screen));
            }
            if (!layoutBefore.equals(s.layout())) {
                throw new AssertionError("Underlying MCA layout mutated: " + layoutBefore + " -> " + s.layout());
            }
            if (screen.children().size() != widgetsBefore) {
                throw new AssertionError("Widget count drifted while open: " + widgetsBefore + " -> " + screen.children().size());
            }
            diagnostics.add("INPUT_ISOLATION=PASS");
        }, () -> true, 5);

        // Live Tab / Shift+Tab switching + keyboard option selection + server roundtrip
        s.add("AFTER: press Tab to switch to next category", () -> {
            dispatchKey(s.mc(), GLFW.GLFW_KEY_TAB, 0);
        }, () -> {
            String cat = activeCategoryId(s.villagerId(0));
            return !cat.isEmpty() && !cat.endsWith("local_affairs");
        }, 10, 120);
        s.screenshot("AFTER-minimal-kingdom-affairs-politics");

        s.add("AFTER: press Shift+Tab to return to Local Affairs", () -> {
            dispatchKey(s.mc(), GLFW.GLFW_KEY_TAB, GLFW.GLFW_MOD_SHIFT);
        }, () -> activeCategoryId(s.villagerId(0)).endsWith("local_affairs"), 10, 120);

        s.add("AFTER: press key 1 to execute option 1 via server roundtrip", () -> {
            savedRevision.set(pageRevision(s.villagerId(0)));
            dispatchKey(s.mc(), GLFW.GLFW_KEY_1, 0);
        }, () -> pageRevision(s.villagerId(0)) != savedRevision.get(), 12, 120);
        s.screenshot("AFTER-minimal-kingdom-affairs-reply");

        // Test Back navigation if offered on the reply page
        s.add("AFTER: test Backspace navigation if Back is available", () -> {
            if (pageCanBack(s.villagerId(0))) {
                savedRevision.set(pageRevision(s.villagerId(0)));
                dispatchKey(s.mc(), GLFW.GLFW_KEY_BACKSPACE, 0);
            }
        }, () -> !pageCanBack(s.villagerId(0)) || pageRevision(s.villagerId(0)) != savedRevision.get(), 10, 120);

        // Test inline text input prompt if an option leads to acceptsInput() (e.g. "Ask about another kingdom matter...")
        s.add("AFTER: probe inline input prompt if offered on current page", () -> {
            Optional<?> pageOpt = currentPage(s.villagerId(0));
            if (pageOpt.isEmpty()) {
                return;
            }
            List<?> opts = activeCategoryOptions(pageOpt.get());
            int idx = -1;
            for (int i = 0; i < opts.size(); i++) {
                String label = String.valueOf(InteractionScenario.invoke(opts.get(i), "label")).toLowerCase();
                if (label.contains("another") || label.contains("search") || label.contains("ask about")) {
                    idx = i;
                    break;
                }
            }
            if (idx >= 0 && idx < 9) {
                savedRevision.set(pageRevision(s.villagerId(0)));
                dispatchKey(s.mc(), GLFW.GLFW_KEY_1 + idx, 0);
            }
        }, () -> true, 18);

        s.add("AFTER: verify inline typing isolation if page accepts input", () -> {
            Screen screen = s.interactScreen();
            if (!pageAcceptsInput(s.villagerId(0))) {
                diagnostics.add("INLINE_INPUT_PROMPT_LIVE=NOT_EXPOSED_ON_ROOT");
                return;
            }
            String utilBefore = rendererUtilityMode(screen);
            int pageBefore = rendererPage(screen);
            for (char c : new char[]{'1', 'h', 'p', ' ', 'a'}) {
                int keyCode = c == ' ' ? GLFW.GLFW_KEY_SPACE
                        : (c >= '0' && c <= '9') ? (GLFW.GLFW_KEY_0 + (c - '0'))
                        : (GLFW.GLFW_KEY_A + (Character.toUpperCase(c) - 'A'));
                dispatchKey(s.mc(), keyCode, 0);
                dispatchChar(s.mc(), c, 0);
            }
            String buf = inputBuffer();
            if (!buf.contains("1hp a")) {
                throw new AssertionError("Inline input buffer missed typed characters: '" + buf + "'");
            }
            if (!utilBefore.equals(rendererUtilityMode(screen)) || pageBefore != rendererPage(screen)) {
                throw new AssertionError("Inline typing leaked into underlying DialogueChoiceRenderer");
            }
            diagnostics.add("INLINE_INPUT_PROMPT_LIVE=PASS buf='" + buf + "'");
        }, () -> true, 6);
        s.screenshot("AFTER-minimal-kingdom-affairs-post-input");

        // Close with Escape BEFORE window resize -> must close ONLY Kingdom Affairs, preserving InteractScreen & exact widget count
        s.add("AFTER: close Kingdom Affairs via Escape", () -> {
            dispatchKey(s.mc(), GLFW.GLFW_KEY_ESCAPE, 0);
        }, () -> !isOverlayOpen(s.interactScreen()), 10, 100);

        s.add("AFTER: verify clean restoration after Escape", () -> {
            Screen screen = s.interactScreen();
            if (screen == null || screen != savedHostScreen.get()) {
                throw new AssertionError("Escape closed InteractScreen instead of only Kingdom Affairs: " + s.mc().screen);
            }
            if (screen.children().size() != initialWidgetCount.get()) {
                throw new AssertionError("Widget count changed after Escape: "
                        + initialWidgetCount.get() + " -> " + screen.children().size());
            }
            if (!rendererHasCard(screen)) {
                throw new AssertionError("Underlying DialogueChoiceRenderer state lost after closing Kingdom Affairs");
            }
            diagnostics.add("ESCAPE_RESTORE=PASS widgets=" + screen.children().size());
        }, () -> true, 5);
        s.screenshot("AFTER-minimal-restored");

        // Reopen and close via X button
        s.add("AFTER: reopen Kingdom Affairs to test X close button", () -> {
            Screen screen = s.interactScreen();
            int[] trig = triggerRect(screen);
            clickAt(screen, trig[0] + trig[2] / 2.0, trig[1] + trig[3] / 2.0, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        }, () -> isOverlayOpen(s.interactScreen()), 10, 120);

        s.add("AFTER: click X close button", () -> {
            Screen screen = s.interactScreen();
            int[] close = closeRect(screen);
            if (close == null) {
                throw new AssertionError("No close button rect in CompactKingdomsOverlay");
            }
            clickAt(screen, close[0] + close[2] / 2.0, close[1] + close[3] / 2.0, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        }, () -> !isOverlayOpen(s.interactScreen()), 10, 100);

        s.add("AFTER: verify clean restoration after X close button", () -> {
            Screen screen = s.interactScreen();
            if (screen != savedHostScreen.get() || screen.children().size() != initialWidgetCount.get()) {
                throw new AssertionError("X button corrupted InteractScreen restoration");
            }
            diagnostics.add("X_BUTTON_RESTORE=PASS");
        }, () -> true, 4);

        // Rapid repeated open/close stress test (5 cycles)
        for (int cycle = 1; cycle <= 5; cycle++) {
            final int c = cycle;
            s.add("AFTER: rapid cycle " + c + " open", () -> {
                Screen screen = s.interactScreen();
                int[] trig = triggerRect(screen);
                clickAt(screen, trig[0] + trig[2] / 2.0, trig[1] + trig[3] / 2.0, GLFW.GLFW_MOUSE_BUTTON_LEFT);
            }, () -> isOverlayOpen(s.interactScreen()), 3, 100);
            s.add("AFTER: rapid cycle " + c + " escape", () -> {
                dispatchKey(s.mc(), GLFW.GLFW_KEY_ESCAPE, 0);
            }, () -> !isOverlayOpen(s.interactScreen()) && s.interactScreen() == savedHostScreen.get(), 3, 100);
        }
        s.add("AFTER: verify zero widget duplication after 5 rapid cycles", () -> {
            Screen screen = s.interactScreen();
            if (screen.children().size() != initialWidgetCount.get()) {
                throw new AssertionError("Widget duplication after rapid cycles: "
                        + initialWidgetCount.get() + " -> " + screen.children().size());
            }
            diagnostics.add("RAPID_CYCLES_5X=PASS widgets=" + screen.children().size());
        }, () -> true, 3);

        // GUI scale responsiveness tests while modal is open
        s.add("AFTER: reopen Kingdom Affairs for GUI scale resize tests", () -> {
            Screen screen = s.interactScreen();
            int[] trig = triggerRect(screen);
            clickAt(screen, trig[0] + trig[2] / 2.0, trig[1] + trig[3] / 2.0, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        }, () -> isOverlayOpen(s.interactScreen()), 8, 120);
        s.add("AFTER: resize to GUI scale 3 while open", () -> s.resize(3), () -> true, 12);
        s.add("AFTER: verify layout bounds at GUI scale 3", () -> {
            assertPanelFitsScreen("MINIMAL scale3", s.interactScreen());
        }, () -> true, 2);
        s.screenshot("AFTER-minimal-scale3");

        s.add("AFTER: resize to GUI scale 1 while open", () -> s.resize(1), () -> true, 12);
        s.add("AFTER: verify layout bounds at GUI scale 1", () -> {
            assertPanelFitsScreen("MINIMAL scale1", s.interactScreen());
        }, () -> true, 2);
        s.screenshot("AFTER-minimal-scale1");

        s.add("AFTER: restore GUI scale 2", () -> s.resize(2), () -> true, 12);
        s.add("AFTER: close after resize and verify no duplication across reopen", () -> {
            dispatchKey(s.mc(), GLFW.GLFW_KEY_ESCAPE, 0);
        }, () -> !isOverlayOpen(s.interactScreen()), 8, 100);
        s.add("AFTER: record post-resize widget count and verify trigger avoids rebuilt widgets", () -> {
            Screen screen = s.interactScreen();
            initialWidgetCount.set(screen.children().size());
            int[] trig = triggerRect(screen);
            assertNoWidgetOverlap("MINIMAL post-resize trigger", screen, trig);
            diagnostics.add("GUI_SCALE_RESIZE=PASS postResizeWidgets=" + initialWidgetCount.get());
        }, () -> true, 3);

        // Specialist handoff lifecycle test: opening KingdomActionsScreen / WarRoom from Kingdom Affairs
        // must NOT tear down the parent InteractScreen session on ScreenEvent.Closing / onClose.
        s.add("AFTER: reopen Kingdom Affairs for specialist handoff return test", () -> {
            Screen screen = s.interactScreen();
            int[] trig = triggerRect(screen);
            clickAt(screen, trig[0] + trig[2] / 2.0, trig[1] + trig[3] / 2.0, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        }, () -> isOverlayOpen(s.interactScreen()), 8, 120);

        s.add("AFTER: open Kingdoms specialist child screen", () -> {
            boolean opened = openSpecialistScreen(s.villagerId(0));
            if (!opened) {
                diagnostics.add("SPECIALIST_HANDOFF=UNAVAILABLE");
            }
        }, () -> s.mc().screen != savedHostScreen.get() || diagnostics.contains("SPECIALIST_HANDOFF=UNAVAILABLE"), 12, 120);

        s.add("AFTER: press Escape in specialist child to return to parent InteractScreen", () -> {
            if (s.mc().screen != savedHostScreen.get() && s.mc().screen != null) {
                diagnostics.add("SPECIALIST_CHILD_CLASS=" + s.mc().screen.getClass().getSimpleName());
                dispatchKey(s.mc(), GLFW.GLFW_KEY_ESCAPE, 0);
            }
        }, () -> s.mc().screen == savedHostScreen.get(), 12, 120);

        s.add("AFTER: verify parent InteractScreen and audience session survived specialist roundtrip", () -> {
            if (s.mc().screen != savedHostScreen.get()) {
                throw new AssertionError("Did not return to parent InteractScreen: " + s.mc().screen);
            }
            if (!hasActivePageFor(s.villagerId(0))) {
                throw new AssertionError("Audience session was prematurely torn down during specialist handoff");
            }
            diagnostics.add("SPECIALIST_HANDOFF_RETURN=PASS");
            if (isOverlayOpen(s.interactScreen())) {
                dispatchKey(s.mc(), GLFW.GLFW_KEY_ESCAPE, 0);
            }
        }, () -> !isOverlayOpen(s.interactScreen()), 8, 100);

        s.close("MINIMAL");

        // 2. RESPONSIVE style verification
        s.add("AFTER: select RESPONSIVE style", () -> InteractionScenario.selectStyle("RESPONSIVE"), () -> true, 5);
        s.open("RESPONSIVE", 0);
        s.press("RESPONSIVE", "main", "talk");
        s.add("AFTER: wait for RESPONSIVE card and trigger", () -> {
        }, () -> s.interactScreen() != null
                && rendererHasCard(s.interactScreen())
                && triggerRect(s.interactScreen()) != null, 15, 200);
        s.add("AFTER: open Kingdom Affairs in RESPONSIVE mode", () -> {
            Screen screen = s.interactScreen();
            int[] trig = triggerRect(screen);
            assertNoWidgetOverlap("RESPONSIVE trigger", screen, trig);
            clickAt(screen, trig[0] + trig[2] / 2.0, trig[1] + trig[3] / 2.0, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        }, () -> isOverlayOpen(s.interactScreen()) && currentPage(s.villagerId(0)).isPresent(), 15, 160);
        s.screenshot("AFTER-responsive-kingdom-affairs");
        s.add("AFTER: close Kingdom Affairs in RESPONSIVE via Escape", () -> {
            dispatchKey(s.mc(), GLFW.GLFW_KEY_ESCAPE, 0);
        }, () -> !isOverlayOpen(s.interactScreen()) && s.interactScreen() != null, 8, 100);
        s.close("RESPONSIVE");
        diagnostics.add("RESPONSIVE_STYLE=PASS");

        // 3. MCA_ORIGINAL style verification (previously broken by conversationsDialogueEnabled() gate)
        s.add("AFTER: select MCA_ORIGINAL style", () -> InteractionScenario.selectStyle("MCA_ORIGINAL"), () -> true, 5);
        s.open("MCA_ORIGINAL", 0);
        s.press("MCA_ORIGINAL", "main", "talk");
        s.add("AFTER: wait for Kingdom Affairs trigger in MCA_ORIGINAL mode", () -> {
        }, () -> s.interactScreen() != null && triggerRect(s.interactScreen()) != null, 15, 200);
        s.add("AFTER: verify MCA_ORIGINAL trigger avoids native MCA widgets", () -> {
            Screen screen = s.interactScreen();
            int[] trig = triggerRect(screen);
            assertNoWidgetOverlap("MCA_ORIGINAL trigger", screen, trig);
            diagnostics.add("MCA_ORIGINAL_TRIGGER_RECT=" + rectString(trig));
        }, () -> true, 2);
        s.screenshot("AFTER-mca-original-trigger");
        s.add("AFTER: open Kingdom Affairs in MCA_ORIGINAL mode", () -> {
            Screen screen = s.interactScreen();
            int[] trig = triggerRect(screen);
            clickAt(screen, trig[0] + trig[2] / 2.0, trig[1] + trig[3] / 2.0, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        }, () -> isOverlayOpen(s.interactScreen()) && currentPage(s.villagerId(0)).isPresent(), 15, 160);
        s.screenshot("AFTER-mca-original-kingdom-affairs");
        s.add("AFTER: close Kingdom Affairs in MCA_ORIGINAL via Escape", () -> {
            dispatchKey(s.mc(), GLFW.GLFW_KEY_ESCAPE, 0);
        }, () -> !isOverlayOpen(s.interactScreen()) && s.interactScreen() != null, 8, 100);
        s.close("MCA_ORIGINAL");
        diagnostics.add("MCA_ORIGINAL_STYLE=PASS");

        // 4. CINEMATIC style verification (compact overlay must yield cleanly to CinematicDialogueGui)
        s.add("AFTER: select CINEMATIC style", () -> InteractionScenario.selectStyle("CINEMATIC"), () -> true, 5);
        s.open("CINEMATIC", 0);
        s.settle("AFTER: let CINEMATIC render with Kingdoms categories", 25);
        s.add("AFTER: verify compact overlay yields in CINEMATIC mode", () -> {
            Screen screen = s.interactScreen();
            if (isOverlayOpen(screen) || triggerRect(screen) != null) {
                throw new AssertionError("CompactKingdomsOverlay should yield in CINEMATIC mode");
            }
            diagnostics.add("CINEMATIC_YIELD=PASS");
        }, () -> true, 2);
        s.screenshot("AFTER-cinematic-kingdom-affairs");
        s.close("CINEMATIC");
    }

    // ---------------------------------------------------------------- reflective helpers (mod classes + arity-safe MC)

    private static Object overlay(Screen screen) {
        if (screen == null) {
            return null;
        }
        try {
            return InteractionScenario.field(screen, "mcaconversations$kingdomsCompact");
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static boolean isOverlayOpen(Screen screen) {
        Object ov = overlay(screen);
        return ov != null && Boolean.TRUE.equals(InteractionScenario.invoke(ov, "isOpen"));
    }

    private static int[] triggerRect(Screen screen) {
        Object ov = overlay(screen);
        if (ov == null) {
            return null;
        }
        try {
            Object rect = InteractionScenario.field(ov, "triggerRect");
            if (rect == null) {
                return null;
            }
            return readLayoutRect(rect);
        } catch (ReflectiveOperationException ignored) {
            // Pre-fix baseline jar used btnX / btnY / btnW / btnH ints.
            try {
                int x = (int) InteractionScenario.field(ov, "btnX");
                int y = (int) InteractionScenario.field(ov, "btnY");
                int w = (int) InteractionScenario.field(ov, "btnW");
                int h = (int) InteractionScenario.field(ov, "btnH");
                return w > 0 && h > 0 ? new int[]{x, y, w, h} : null;
            } catch (ReflectiveOperationException e) {
                return null;
            }
        }
    }

    private static int[] closeRect(Screen screen) {
        Object ov = overlay(screen);
        if (ov == null) {
            return null;
        }
        try {
            Object layout = InteractionScenario.field(ov, "lastLayout");
            if (layout != null) {
                Object rect = InteractionScenario.invoke(layout, "closeButton");
                if (rect != null) {
                    return readLayoutRect(rect);
                }
            }
        } catch (ReflectiveOperationException ignored) {
            try {
                return (int[]) InteractionScenario.field(ov, "closeRect");
            } catch (ReflectiveOperationException e) {
                return null;
            }
        }
        return null;
    }

    private static int[] panelRect(Screen screen) {
        Object ov = overlay(screen);
        if (ov == null) {
            return null;
        }
        try {
            Object layout = InteractionScenario.field(ov, "lastLayout");
            if (layout == null) {
                return null;
            }
            return readLayoutRect(InteractionScenario.invoke(layout, "panel"));
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static int[] readLayoutRect(Object rect) {
        int x = (int) InteractionScenario.invoke(rect, "x");
        int y = (int) InteractionScenario.invoke(rect, "y");
        int w = (int) InteractionScenario.invoke(rect, "width");
        int h = (int) InteractionScenario.invoke(rect, "height");
        return w > 0 && h > 0 ? new int[]{x, y, w, h} : null;
    }

    private static void assertPanelFitsScreen(String label, Screen screen) {
        int[] panel = panelRect(screen);
        if (panel == null) {
            throw new AssertionError(label + ": missing CompactKingdomsLayout panel");
        }
        if (panel[0] < 0 || panel[1] < 0
                || panel[0] + panel[2] > screen.width
                || panel[1] + panel[3] > screen.height) {
            throw new AssertionError(label + ": panel " + rectString(panel)
                    + " overflows viewport " + screen.width + "x" + screen.height);
        }
    }

    private static void assertNoWidgetOverlap(String label, Screen screen, int[] rect) {
        if (rect == null) {
            throw new AssertionError(label + ": null trigger rect");
        }
        for (GuiEventListener child : screen.children()) {
            if (child instanceof AbstractWidget w && w.visible && w.getWidth() > 0 && w.getHeight() > 0) {
                boolean overlaps = rect[0] < w.getX() + w.getWidth()
                        && rect[0] + rect[2] > w.getX()
                        && rect[1] < w.getY() + w.getHeight()
                        && rect[1] + rect[3] > w.getY();
                if (overlaps) {
                    throw new AssertionError(label + " " + rectString(rect) + " overlaps visible widget "
                            + w.getClass().getSimpleName() + " ('" + w.getMessage().getString() + "') at ["
                            + w.getX() + "," + w.getY() + "," + w.getWidth() + "x" + w.getHeight() + "]");
                }
            }
        }
    }

    private static String rectString(int[] r) {
        return r == null ? "null" : "[" + r[0] + "," + r[1] + "," + r[2] + "x" + r[3] + "]";
    }

    private static Object renderer(Screen screen) {
        try {
            return InteractionScenario.field(screen, "mcaconversations$renderer");
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static boolean rendererHasCard(Screen screen) {
        Object r = renderer(screen);
        if (r == null) {
            return false;
        }
        try {
            return InteractionScenario.field(r, "card") != null;
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    private static int rendererPage(Screen screen) {
        Object r = renderer(screen);
        if (r == null) {
            return -1;
        }
        try {
            return (int) InteractionScenario.field(r, "renderedPage");
        } catch (ReflectiveOperationException e) {
            return -1;
        }
    }

    private static String rendererUtilityMode(Screen screen) {
        Object r = renderer(screen);
        if (r == null) {
            return "NONE";
        }
        try {
            Object utility = InteractionScenario.field(r, "utility");
            for (Field f : utility.getClass().getDeclaredFields()) {
                f.setAccessible(true);
                Object v = f.get(utility);
                if (v instanceof Enum<?>) {
                    return v.toString();
                }
            }
            return "NONE";
        } catch (ReflectiveOperationException e) {
            return "ERR:" + e.getMessage();
        }
    }

    private static Optional<?> currentPage(UUID villagerId) {
        if (villagerId == null) {
            return Optional.empty();
        }
        try {
            Class<?> cls = Class.forName("dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState");
            Method m = cls.getMethod("pageFor", UUID.class);
            return (Optional<?>) m.invoke(null, villagerId);
        } catch (ReflectiveOperationException e) {
            return Optional.empty();
        }
    }

    private static boolean hasActivePageFor(UUID villagerId) {
        try {
            Class<?> cls = Class.forName("dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState");
            Method m = cls.getMethod("hasActivePageFor", UUID.class);
            return Boolean.TRUE.equals(m.invoke(null, villagerId));
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    private static String inputBuffer() {
        try {
            Class<?> cls = Class.forName("dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState");
            return String.valueOf(cls.getMethod("inputBuffer").invoke(null));
        } catch (ReflectiveOperationException e) {
            return "";
        }
    }

    private static boolean openSpecialistScreen(UUID villagerId) {
        try {
            Class<?> cls = Class.forName("dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState");
            Method open = cls.getMethod("openKingdomsSpecialist", String.class, String.class, Map.class, UUID.class);
            if (Boolean.TRUE.equals(open.invoke(null, "war_room", "", Map.of(), villagerId))) {
                return true;
            }
            return Boolean.TRUE.equals(open.invoke(null, "kingdom_tasks", "", Map.of(), villagerId));
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    private static String activeCategoryId(UUID villagerId) {
        return currentPage(villagerId)
                .map(p -> String.valueOf(InteractionScenario.invoke(p, "activeCategoryId")))
                .orElse("");
    }

    private static long pageRevision(UUID villagerId) {
        return currentPage(villagerId)
                .map(p -> (long) InteractionScenario.invoke(p, "pageRevision"))
                .orElse(-1L);
    }

    private static boolean pageCanBack(UUID villagerId) {
        return currentPage(villagerId)
                .map(p -> Boolean.TRUE.equals(InteractionScenario.invoke(p, "canBack")))
                .orElse(false);
    }

    private static boolean pageAcceptsInput(UUID villagerId) {
        return currentPage(villagerId)
                .map(p -> Boolean.TRUE.equals(InteractionScenario.invoke(p, "acceptsInput")))
                .orElse(false);
    }

    private static List<String> categoryTitles(UUID villagerId) {
        Optional<?> page = currentPage(villagerId);
        if (page.isEmpty()) {
            return List.of();
        }
        List<?> cats = (List<?>) InteractionScenario.invoke(page.get(), "categories");
        List<String> out = new ArrayList<>();
        for (Object c : cats) {
            out.add(String.valueOf(InteractionScenario.invoke(c, "id")));
        }
        return out;
    }

    private static void clickAt(Screen screen, double x, double y, int button) {
        screen.mouseClicked(x, y, button);
        if (Minecraft.getInstance().screen == screen) {
            screen.mouseReleased(x, y, button);
        }
    }

    private static void dispatchKey(Minecraft mc, int key, int mods) {
        long window = mc.getWindow().getWindow();
        mc.keyboardHandler.keyPress(window, key, 0, GLFW.GLFW_PRESS, mods);
        mc.keyboardHandler.keyPress(window, key, 0, GLFW.GLFW_RELEASE, mods);
    }

    private static void dispatchChar(Minecraft mc, int codePoint, int mods) {
        long window = mc.getWindow().getWindow();
        for (Method m : mc.keyboardHandler.getClass().getDeclaredMethods()) {
            Class<?>[] params = m.getParameterTypes();
            if (m.getReturnType() == void.class && params.length == 3
                    && params[0] == long.class && params[1] == int.class && params[2] == int.class) {
                try {
                    m.setAccessible(true);
                    m.invoke(mc.keyboardHandler, window, codePoint, mods);
                    return;
                } catch (ReflectiveOperationException e) {
                    throw new AssertionError(e);
                }
            }
        }
        if (mc.screen != null) {
            mc.screen.charTyped((char) codePoint, mods);
        }
    }

    private static List<?> activeCategoryOptions(Object page) {
        String activeId = String.valueOf(InteractionScenario.invoke(page, "activeCategoryId"));
        List<?> cats = (List<?>) InteractionScenario.invoke(page, "categories");
        for (Object c : cats) {
            if (activeId.equals(String.valueOf(InteractionScenario.invoke(c, "id")))) {
                return (List<?>) InteractionScenario.invoke(c, "options");
            }
        }
        return cats.isEmpty() ? List.of() : (List<?>) InteractionScenario.invoke(cats.get(0), "options");
    }

    private static void invalidateKingdomsAdulthoodCache(UUID villagerId) {
        try {
            Class<?> cls = Class.forName("dev.otectus.mcakingdoms.citizen.NpcAdulthood");
            cls.getMethod("invalidate", UUID.class).invoke(null, villagerId);
        } catch (ReflectiveOperationException ignored) {
        }
    }

    /** Sets MCA's tracked AgeState enum to ADULT across both Forge (forge.net.conczin.mca.*) and NeoForge (net.conczin.mca.*). */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void forceMcaAdult(Object entity) {
        try {
            Method getAgeState = entity.getClass().getMethod("getAgeState");
            Class<?> ageStateType = getAgeState.getReturnType();
            if (ageStateType.isEnum()) {
                Object adult = Enum.valueOf((Class<? extends Enum>) ageStateType, "ADULT");
                Method setAgeState = entity.getClass().getMethod("setAgeState", ageStateType);
                setAgeState.invoke(entity, adult);
            }
        } catch (ReflectiveOperationException ignored) {
        }
    }

    /** Calls Screen.mouseScrolled across both MC 1.20.1 (3 doubles) and MC 1.21.1 (4 doubles) without SRG name lookups. */
    private static boolean scrollScreen(Screen screen, double x, double y, double deltaY) {
        for (Class<?> type = screen.getClass(); type != null; type = type.getSuperclass()) {
            for (Method m : type.getDeclaredMethods()) {
                if (m.getReturnType() != boolean.class) {
                    continue;
                }
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 4 && p[0] == double.class && p[1] == double.class
                        && p[2] == double.class && p[3] == double.class) {
                    try {
                        m.setAccessible(true);
                        return (boolean) m.invoke(screen, x, y, 0.0, deltaY);
                    } catch (ReflectiveOperationException e) {
                        throw new AssertionError(e);
                    }
                }
                if (p.length == 3 && p[0] == double.class && p[1] == double.class && p[2] == double.class) {
                    try {
                        m.setAccessible(true);
                        return (boolean) m.invoke(screen, x, y, deltaY);
                    } catch (ReflectiveOperationException e) {
                        throw new AssertionError(e);
                    }
                }
            }
        }
        throw new AssertionError("No mouseScrolled method found on " + screen.getClass().getName());
    }
}
