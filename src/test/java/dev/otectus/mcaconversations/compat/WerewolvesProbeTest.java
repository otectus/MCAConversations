package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.compat.werewolves.WerewolvesCapability;
import dev.otectus.mcaconversations.compat.werewolves.WerewolvesCompat;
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
 * Verifies every Werewolves API and entity handle binds cleanly against real Werewolves + Vampirism jars.
 */
class WerewolvesProbeTest {

    private static final String WEREWOLVES_JAR_PROP = "mcaconversations.werewolves.probe.jar";
    private static final String VAMPIRISM_JAR_PROP = "mcaconversations.vampirism.probe.jar";

    @Test
    void bindsAllDeclaredCapabilitiesAgainstRealWerewolvesAndVampirismJars() throws Exception {
        String rawWere = System.getProperty(WEREWOLVES_JAR_PROP, "").trim();
        String rawVamp = System.getProperty(VAMPIRISM_JAR_PROP, "").trim();
        Assumptions.assumeFalse(rawWere.isEmpty(), "Supply -PwerewolvesJar=/path/Werewolves.jar");
        Assumptions.assumeFalse(rawVamp.isEmpty(), "Supply -PvampirismJar=/path/Vampirism.jar");
        Path wereJar = Path.of(rawWere);
        Path vampJar = Path.of(rawVamp);
        assertTrue(Files.isRegularFile(wereJar), "Missing Werewolves probe jar: " + wereJar);
        assertTrue(Files.isRegularFile(vampJar), "Missing Vampirism probe jar: " + vampJar);

        try (URLClassLoader loader = new URLClassLoader(
                new URL[]{wereJar.toUri().toURL(), vampJar.toUri().toURL()},
                WerewolvesProbeTest.class.getClassLoader())) {
            Set<WerewolvesCapability> caps = WerewolvesCompat.probeAgainst(loader);
            assertEquals(EnumSet.allOf(WerewolvesCapability.class), caps,
                    "Expected all Werewolves capabilities to bind against " + wereJar.getFileName() + ", got " + caps);
            System.out.println("[probe] Werewolves bound: " + wereJar.getFileName() + " -> " + caps);
        }
    }

    @Test
    void absentWerewolvesJarYieldsEmptyCapabilitiesWithoutThrowing() throws Exception {
        try (URLClassLoader empty = new URLClassLoader(new URL[0], null)) {
            assertTrue(WerewolvesCompat.probeAgainst(empty).isEmpty());
        }
    }
}
