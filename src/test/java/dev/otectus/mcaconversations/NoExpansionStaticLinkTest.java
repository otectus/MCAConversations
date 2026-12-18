package dev.otectus.mcaconversations;

import dev.otectus.mcaconversations.support.TestPaths;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Standing static-link isolation gate for MCA: Romantic Expansion
 * ({@code com.xiaoshi2022.mcaromanticexpansion}) and MCA Social Expansion ({@code com.joelj.mcasocial}):
 * zero compiled classes under {@code build/classes/java/main} may statically link third-party types,
 * nothing outside their compat packages may reference those compat helpers directly, and server/common
 * packages may never reference client compat packages.
 */
class NoExpansionStaticLinkTest {

    private static final String ROMANTIC_COMPAT = "dev/otectus/mcaconversations/compat/romantic/";
    private static final String ROMANTIC_CLIENT = "dev/otectus/mcaconversations/client/romantic/";
    private static final String SOCIAL_COMPAT = "dev/otectus/mcaconversations/compat/socialexpansion/";
    private static final String SOCIAL_CLIENT = "dev/otectus/mcaconversations/client/socialexpansion/";

    private static final byte[] ROMANTIC_NEEDLE =
            "com/xiaoshi2022/mcaromanticexpansion".getBytes(StandardCharsets.UTF_8);
    private static final byte[] SOCIAL_NEEDLE =
            "com/joelj/mcasocial".getBytes(StandardCharsets.UTF_8);

    @Test
    void noCompiledClassReferencesThirdPartyExpansionTypes() throws IOException {
        List<String> romanticViolations = scan(ROMANTIC_NEEDLE, null, null);
        assertTrue(romanticViolations.isEmpty(),
                "Class(es) statically reference com.xiaoshi2022.mcaromanticexpansion: " + romanticViolations);

        List<String> socialViolations = scan(SOCIAL_NEEDLE, null, null);
        assertTrue(socialViolations.isEmpty(),
                "Class(es) statically reference com.joelj.mcasocial: " + socialViolations);
    }

    @Test
    void noAlwaysLoadedClassReferencesGuardedExpansionCompatPackages() throws IOException {
        List<String> romanticCompat = scan(
                ROMANTIC_COMPAT.getBytes(StandardCharsets.UTF_8), ROMANTIC_COMPAT, ROMANTIC_CLIENT);
        assertTrue(romanticCompat.isEmpty(),
                "Class(es) outside " + ROMANTIC_COMPAT + " reference it directly: " + romanticCompat);

        List<String> socialCompat = scan(
                SOCIAL_COMPAT.getBytes(StandardCharsets.UTF_8), SOCIAL_COMPAT, SOCIAL_CLIENT);
        assertTrue(socialCompat.isEmpty(),
                "Class(es) outside " + SOCIAL_COMPAT + " reference it directly: " + socialCompat);
    }

    @Test
    void serverPackagesNeverReferenceClientExpansionPackages() throws IOException {
        Path classesDir = TestPaths.of("build/classes/java/main");
        assertTrue(Files.isDirectory(classesDir), "build/classes/java/main missing; run compileJava first.");
        byte[] romanticNeedle = ROMANTIC_CLIENT.getBytes(StandardCharsets.UTF_8);
        byte[] socialNeedle = SOCIAL_CLIENT.getBytes(StandardCharsets.UTF_8);
        List<String> violations = new ArrayList<>();
        try (Stream<Path> paths = Files.walk(classesDir)) {
            paths.filter(p -> p.toString().endsWith(".class")).forEach(p -> {
                String relative = classesDir.relativize(p).toString().replace('\\', '/');
                if (relative.startsWith("dev/otectus/mcaconversations/client/")
                        || relative.startsWith("dev/otectus/mcaconversations/mixin/client/")) {
                    return;
                }
                try {
                    byte[] bytes = Files.readAllBytes(p);
                    if (containsNeedle(bytes, romanticNeedle) || containsNeedle(bytes, socialNeedle)) {
                        violations.add(relative);
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }
        assertTrue(violations.isEmpty(),
                "Server/common classes reference client romantic/socialexpansion packages: " + violations);
    }

    private static List<String> scan(byte[] needle, String exemptCompat, String exemptClient) throws IOException {
        Path classesDir = TestPaths.of("build/classes/java/main");
        assertTrue(Files.isDirectory(classesDir), "build/classes/java/main missing; run compileJava first.");
        List<String> violations = new ArrayList<>();
        try (Stream<Path> paths = Files.walk(classesDir)) {
            paths.filter(p -> p.toString().endsWith(".class")).forEach(p -> {
                String relative = classesDir.relativize(p).toString().replace('\\', '/');
                if ((exemptCompat != null && relative.startsWith(exemptCompat))
                        || (exemptClient != null && relative.startsWith(exemptClient))) {
                    return;
                }
                try {
                    if (containsNeedle(Files.readAllBytes(p), needle)) {
                        violations.add(relative);
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }
        return violations;
    }

    private static boolean containsNeedle(byte[] haystack, byte[] needle) {
        outer:
        for (int i = 0; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }
}
