package dev.otectus.mcaconversations.compat;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Exact optional-member probe for the narrow Townstead number-badge and digit adapter. */
class TownsteadUiMixinProbeTest {

    private static final String TOWNSTEAD_JARS = "mcaconversations.townstead.probe.jars";
    private static final String MCA_JARS = "mcaconversations.probe.jars";

    @Test
    void supportedTownsteadJarStillExposesTheDecoratedChoiceSurface() throws Exception {
        List<Path> townstead = paths(TOWNSTEAD_JARS);
        Assumptions.assumeFalse(townstead.isEmpty(), "No Townstead jar supplied to the optional probe");
        List<URL> urls = new ArrayList<>();
        for (Path path : townstead) urls.add(path.toUri().toURL());
        for (Path path : paths(MCA_JARS)) urls.add(path.toUri().toURL());

        List<String> problems = new ArrayList<>();
        // The parent hides MCA so the pinned copy the test runtime carries for FML cannot answer
        // for the MCA types in Townstead's signatures; the probe jars still supply their own.
        try (URLClassLoader loader = new URLClassLoader(urls.toArray(URL[]::new),
                new McaHidingClassLoader(getClass().getClassLoader()))) {
            Class<?> screen = Class.forName(
                    "com.aetherianartificer.townstead.client.gui.dialogue.RpgDialogueScreen", false, loader);
            // Both generations keep the one input shim on the screen's key handler plus lifecycle hooks.
            // 1.21.1 is mojmap (`init`, `tick`, `keyPressed`, `onClose`, `removed`); legacy 1.20.1 uses SRG names.
            if (!declaresMethod(screen, "init") && !declaresMethod(screen, "m_7856_")) {
                problems.add("RpgDialogueScreen method init (or m_7856_) is missing");
            }
            if (!declaresMethod(screen, "tick") && !declaresMethod(screen, "m_86600_")) {
                problems.add("RpgDialogueScreen method tick (or m_86600_) is missing");
            }
            if (!declaresMethod(screen, "keyPressed") && !declaresMethod(screen, "m_7933_")) {
                problems.add("RpgDialogueScreen method keyPressed (or m_7933_) is missing");
            }
            if (!declaresMethod(screen, "onClose") && !declaresMethod(screen, "m_7379_")) {
                problems.add("RpgDialogueScreen method onClose (or m_7379_) is missing");
            }
            if (!declaresMethod(screen, "removed") && !declaresMethod(screen, "m_7861_")) {
                problems.add("RpgDialogueScreen method removed (or m_7861_) is missing");
            }
            if (!declaresMethod(screen, "closeByUser")) {
                problems.add("RpgDialogueScreen method closeByUser is missing");
            }
            if (!declaresField(screen, "villagerUUID")) {
                problems.add("RpgDialogueScreen field villagerUUID is missing");
            }
            if (!declaresField(screen, "userInitiatedClose")) {
                problems.add("RpgDialogueScreen field userInitiatedClose is missing");
            }
            if (screen.getDeclaredConstructors().length != 1
                    || screen.getDeclaredConstructors()[0].getParameterCount() != 1) {
                problems.add("RpgDialogueScreen unexpected constructor signature");
            }
            boolean clientApi;
            try {
                Class.forName("com.aetherianartificer.townstead.api.v1.client.TownsteadClientApiV1", false, loader);
                clientApi = true;
            } catch (ClassNotFoundException absent) {
                clientApi = false;
            }
            if (clientApi) {
                // Townstead 0.8.0+: the panel decoration is never applied (MixinTargetPlugin), selection goes
                // through the public API (TownsteadApiV1ProbeTest pins it), and no private layout is needed.
                System.out.println("[probe] Townstead client API v1 present: legacy panel shadows not required");
                Class<?> config = Class.forName(
                        "com.aetherianartificer.townstead.TownsteadConfig", false, loader);
                boolean hasRpgGate = java.util.Arrays.stream(config.getDeclaredMethods())
                        .anyMatch(m -> m.getName().equals("isRpgDialogueEnabled")
                                && java.lang.reflect.Modifier.isStatic(m.getModifiers())
                                && m.getParameterCount() == 0
                                && m.getReturnType() == boolean.class);
                if (!hasRpgGate) {
                    problems.add("TownsteadConfig.isRpgDialogueEnabled() is missing");
                }
            } else {
                Class<?> panel = Class.forName(
                        "com.aetherianartificer.townstead.client.gui.dialogue.ChoicePanel", false, loader);
                for (String field : List.of("displayEntries", "visible", "hoveredIndex", "selectedIndex",
                        "scrollOffset", "entryHeights", "x", "y", "width", "height")) {
                    if (!declaresField(panel, field)) problems.add("ChoicePanel field " + field + " is missing");
                }
                for (String method : List.of("render", "select", "isVisible", "setVisible", "tick")) {
                    if (!declaresMethod(panel, method)) problems.add("ChoicePanel method " + method + " is missing");
                }
                if (!declaresField(screen, "choicePanel")) problems.add("RpgDialogueScreen.choicePanel is missing");
                if (!declaresMethod(screen, "handleChoiceSelection")) {
                    problems.add("RpgDialogueScreen method handleChoiceSelection is missing");
                }
            }
        }
        assertTrue(problems.isEmpty(), String.join(System.lineSeparator(), problems));
    }

    private static boolean declaresField(Class<?> type, String name) {
        return java.util.Arrays.stream(type.getDeclaredFields()).anyMatch(field -> field.getName().equals(name));
    }

    private static boolean declaresMethod(Class<?> type, String name) {
        return java.util.Arrays.stream(type.getDeclaredMethods()).anyMatch(method -> method.getName().equals(name));
    }

    private static List<Path> paths(String property) {
        List<Path> paths = new ArrayList<>();
        for (String value : System.getProperty(property, "").split(File.pathSeparator)) {
            if (!value.isBlank()) {
                Path path = Path.of(value.trim());
                if (Files.isRegularFile(path)) paths.add(path);
            }
        }
        return paths;
    }
}
