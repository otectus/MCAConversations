package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.compat.romantic.RomanticExpansionBinding;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies {@link RomanticExpansionBinding#probeAgainst(ClassLoader)} and client screen class names
 * against a real {@code mcaromanticexpansion} JAR in an isolated classloader.
 */
class RomanticExpansionProbeTest {

    private static final String JAR_PROP = "mcaconversations.romantic.probe.jar";
    private static final String MCA_JARS_PROP = "mcaconversations.probe.jars";

    @Test
    void manifestAndClientScreensResolveAgainstRealJar() throws Exception {
        Path jar = requireJar();
        try (URLClassLoader loader = loaderFor(withMca(jar))) {
            RomanticExpansionBinding.Bound bound = RomanticExpansionBinding.probeAgainst(loader);
            assertEquals(List.of(), bound.unresolved(),
                    "Romantic Expansion missing reflected members: " + bound.unresolved());
            assertEquals(RomanticExpansionStatus.BOUND, bound.status(),
                    "Expected BOUND status, got " + bound.status() + " (" + bound.reason() + ")");
            assertEquals(EnumSet.allOf(RomanticExpansionCapability.class), bound.capabilities());

            for (String clientCls : RomanticExpansionBinding.CLIENT_SCREEN_CLASSES) {
                Class<?> resolved = assertDoesNotThrow(
                        () -> Class.forName(clientCls, false, loader),
                        "Missing Romantic Expansion client screen/state class: " + clientCls);
                assertNotNull(resolved);
            }
            for (String eventCls : List.of(
                    RomanticExpansionBinding.C_EVT_PROPOSAL_SENT,
                    RomanticExpansionBinding.C_EVT_PROPOSAL_RESP,
                    RomanticExpansionBinding.C_EVT_MARRIAGE_CHANGED,
                    RomanticExpansionBinding.C_EVT_AFFECTION_CHANGED,
                    RomanticExpansionBinding.C_EVT_ROMANTIC_EVENT,
                    RomanticExpansionBinding.C_EVT_UMBRELLA_REQ,
                    RomanticExpansionBinding.C_EVT_UMBRELLA_EST)) {
                Class<?> resolved = Class.forName(eventCls, false, loader);
                assertNotNull(resolved, "Missing Romantic Expansion event class: " + eventCls);
            }
            System.out.println("[probe] Romantic Expansion " + jar.getFileName() + " -> BOUND ("
                    + bound.capabilities().size() + "/" + RomanticExpansionCapability.values().length
                    + " caps, " + RomanticExpansionBinding.CLIENT_SCREEN_CLASSES.size() + " client classes)");
        }
    }

    @Test
    void absentClassloaderAndNoopBridgeDegradeCleanly() throws Exception {
        try (URLClassLoader empty = new URLClassLoader(new URL[0], null)) {
            RomanticExpansionBinding.Bound bound = RomanticExpansionBinding.probeAgainst(empty);
            assertEquals(RomanticExpansionStatus.INCOMPATIBLE, bound.status());
            assertTrue(bound.capabilities().isEmpty());
        }
        NoopRomanticExpansionBridge noop = NoopRomanticExpansionBridge.INSTANCE;
        assertEquals(RomanticExpansionStatus.ABSENT, noop.status());
        assertFalse(noop.isAvailable());
        assertTrue(noop.capabilities().isEmpty());
    }

    private static Path requireJar() {
        String raw = System.getProperty(JAR_PROP, "").trim();
        Assumptions.assumeFalse(raw.isEmpty(), "No Romantic Expansion jar supplied via -PromanticExpansionJar=...");
        Path path = Path.of(raw);
        assertTrue(Files.isRegularFile(path), "Missing Romantic Expansion probe jar: " + path);
        return path;
    }

    private static List<Path> withMca(Path expansionJar) {
        List<Path> out = new ArrayList<>();
        out.add(expansionJar);
        for (String entry : System.getProperty(MCA_JARS_PROP, "").split(File.pathSeparator)) {
            if (!entry.isBlank()) {
                Path p = Path.of(entry.trim());
                if (Files.isRegularFile(p)) {
                    out.add(p);
                }
            }
        }
        return out;
    }

    private static URLClassLoader loaderFor(List<Path> jars) throws Exception {
        URL[] urls = new URL[jars.size()];
        for (int i = 0; i < jars.size(); i++) {
            urls[i] = jars.get(i).toUri().toURL();
        }
        return new URLClassLoader(urls, RomanticExpansionProbeTest.class.getClassLoader());
    }
}
