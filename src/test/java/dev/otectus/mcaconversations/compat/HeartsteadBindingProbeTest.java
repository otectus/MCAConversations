package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.compat.heartstead.HeartsteadBinding;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies {@link HeartsteadBinding#MANIFEST} against a real Heartstead ({@code pueblovivo}) jar
 * in an isolated classloader with MCA riding along for parameter/descriptor resolution.
 */
class HeartsteadBindingProbeTest {

    private static final String HEARTSTEAD_JAR_PROP = "mcaconversations.heartstead.probe.jar";
    private static final String MCA_JARS_PROP = "mcaconversations.probe.jars";

    @Test
    void manifestResolvesAgainstRealHeartsteadJar() throws Exception {
        Path jar = requireJar();
        List<Path> all = withMca(jar);
        String jarName = jar.getFileName().toString();
        boolean is1270 = jarName.contains("1.27.0");

        try (URLClassLoader loader = loaderFor(all)) {
            HeartsteadBinding.Resolution res = HeartsteadBinding.resolveAgainst(loader);

            if (is1270) {
                assertEquals(HeartsteadStatus.PARTIAL, res.status(),
                        "Heartstead 1.27.0 lacks Ajustes and should bind PARTIAL with only READ_SETTINGS absent. Unresolved: "
                                + res.unresolved());
                for (HeartsteadCapability cap : HeartsteadBinding.DECLARED_CAPABILITIES) {
                    if (cap == HeartsteadCapability.READ_SETTINGS) {
                        assertTrue(!res.has(cap), "READ_SETTINGS should be absent on 1.27.0");
                    } else {
                        assertTrue(res.has(cap), "Expected capability " + cap + " to bind on 1.27.0; unresolved=" + res.unresolved());
                    }
                }
            } else {
                assertEquals(List.of(), res.unresolved(),
                        "Heartstead is missing member(s) the manifest asks for: " + res.unresolved());
                assertEquals(HeartsteadStatus.FULL, res.status(),
                        "Expected FULL Heartstead binding; got " + res.status() + " unresolved=" + res.unresolved());
                assertEquals(HeartsteadBinding.DECLARED_CAPABILITIES, res.capabilities());
            }
            assertNotNull(res.variant(), "Expected MCA package variant string to be detected");
            System.out.println("[probe] Heartstead " + jarName + " bound: status=" + res.status()
                    + ", variant=" + res.variant()
                    + ", caps=" + res.capabilities().size() + "/" + HeartsteadBinding.DECLARED_CAPABILITIES.size());
        }
    }

    @Test
    void resolutionWithoutHeartsteadIsAbsentAndDoesNotThrow() throws Exception {
        try (URLClassLoader empty = new URLClassLoader(new URL[0], null)) {
            HeartsteadBinding.Resolution res = HeartsteadBinding.resolveAgainst(empty);
            assertEquals(HeartsteadStatus.ABSENT, res.status());
            assertTrue(res.capabilities().isEmpty());
            assertTrue(res.unresolved().isEmpty());
            assertNotNull(res.handle(HeartsteadBinding.API_EMOTION));
        }
    }

    private static Path requireJar() {
        String raw = System.getProperty(HEARTSTEAD_JAR_PROP, "").trim();
        Assumptions.assumeFalse(raw.isEmpty(), "No Heartstead jar supplied via -PheartsteadJar=...");
        Path path = Path.of(raw);
        assertTrue(Files.isRegularFile(path), "Missing Heartstead probe jar: " + path);
        return path;
    }

    private static List<Path> withMca(Path heartsteadJar) {
        List<Path> out = new ArrayList<>();
        out.add(heartsteadJar);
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
        return new URLClassLoader(urls, HeartsteadBindingProbeTest.class.getClassLoader());
    }
}
