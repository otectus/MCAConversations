package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.compat.vampirism.VampirismCapability;
import dev.otectus.mcaconversations.compat.vampirism.VampirismCompat;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies every Vampirism API and entity handle binds cleanly against a real Vampirism jar.
 */
class VampirismProbeTest {

    private static final String VAMPIRISM_JAR_PROP = "mcaconversations.vampirism.probe.jar";

    @Test
    void bindsAllDeclaredCapabilitiesAgainstRealVampirismJar() throws Exception {
        String raw = System.getProperty(VAMPIRISM_JAR_PROP, "").trim();
        Assumptions.assumeFalse(raw.isEmpty(), "Supply -PvampirismJar=/path/Vampirism.jar");
        Path jar = Path.of(raw);
        assertTrue(Files.isRegularFile(jar), "Missing Vampirism probe jar: " + jar);

        try (URLClassLoader loader = new URLClassLoader(
                new URL[]{jar.toUri().toURL()}, VampirismProbeTest.class.getClassLoader())) {
            Set<VampirismCapability> caps = VampirismCompat.probeAgainst(loader);
            assertEquals(EnumSet.allOf(VampirismCapability.class), caps,
                    "Expected all Vampirism capabilities to bind against " + jar.getFileName() + ", got " + caps);
            System.out.println("[probe] Vampirism bound: " + jar.getFileName() + " -> " + caps);
        }
    }

    @Test
    void absentVampirismJarYieldsEmptyCapabilitiesWithoutThrowing() throws Exception {
        try (URLClassLoader empty = new URLClassLoader(new URL[0], null)) {
            assertTrue(VampirismCompat.probeAgainst(empty).isEmpty());
        }
    }
}
