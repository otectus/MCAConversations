package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.compat.socialexpansion.SocialExpansionBinding;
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
 * Verifies {@link SocialExpansionBinding#probeAgainst(ClassLoader)} and all client screen classes
 * against a real {@code mcasocial} JAR in an isolated classloader.
 */
class SocialExpansionProbeTest {

    private static final String JAR_PROP = "mcaconversations.social_expansion.probe.jar";
    private static final String MCA_JARS_PROP = "mcaconversations.probe.jars";

    @Test
    void manifestAndClientScreensResolveAgainstRealJar() throws Exception {
        Path jar = requireJar();
        try (URLClassLoader loader = loaderFor(withMca(jar))) {
            SocialExpansionBinding.Bound bound = SocialExpansionBinding.probeAgainst(loader);
            assertEquals(List.of(), bound.unresolved(),
                    "Social Expansion missing reflected members: " + bound.unresolved());
            assertEquals(SocialExpansionStatus.BOUND, bound.status(),
                    "Expected BOUND status, got " + bound.status() + " (" + bound.reason() + ")");
            assertEquals(EnumSet.allOf(SocialExpansionCapability.class), bound.capabilities());

            for (String clientCls : SocialExpansionBinding.CLIENT_SCREEN_CLASSES) {
                Class<?> resolved = assertDoesNotThrow(
                        () -> Class.forName(clientCls, false, loader),
                        "Missing Social Expansion client screen class: " + clientCls);
                assertNotNull(resolved);
            }
            System.out.println("[probe] Social Expansion " + jar.getFileName() + " -> BOUND ("
                    + bound.capabilities().size() + "/" + SocialExpansionCapability.values().length
                    + " caps, " + SocialExpansionBinding.CLIENT_SCREEN_CLASSES.size() + " client classes)");
        }
    }

    @Test
    void absentClassloaderAndNoopBridgeDegradeCleanly() throws Exception {
        try (URLClassLoader empty = new URLClassLoader(new URL[0], null)) {
            SocialExpansionBinding.Bound bound = SocialExpansionBinding.probeAgainst(empty);
            assertEquals(SocialExpansionStatus.INCOMPATIBLE, bound.status());
            assertTrue(bound.capabilities().isEmpty());
        }
        NoopSocialExpansionBridge noop = NoopSocialExpansionBridge.INSTANCE;
        assertEquals(SocialExpansionStatus.ABSENT, noop.status());
        assertFalse(noop.isAvailable());
        assertTrue(noop.capabilities().isEmpty());
    }

    private static Path requireJar() {
        String raw = System.getProperty(JAR_PROP, "").trim();
        Assumptions.assumeFalse(raw.isEmpty(), "No Social Expansion jar supplied via -PsocialExpansionJar=...");
        Path path = Path.of(raw);
        assertTrue(Files.isRegularFile(path), "Missing Social Expansion probe jar: " + path);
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
        return new URLClassLoader(urls, SocialExpansionProbeTest.class.getClassLoader());
    }
}
