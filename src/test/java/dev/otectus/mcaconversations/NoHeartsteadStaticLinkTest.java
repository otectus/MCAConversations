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
 * Standing static-link isolation gate for Heartstead ({@code com.delirium.pueblovivo}):
 * zero compiled classes under {@code build/classes/java/main} may contain a slash-form
 * reference to Heartstead types, and nothing outside {@code compat/heartstead/} (or
 * {@code client/heartstead/}) may reference those guarded packages directly.
 */
class NoHeartsteadStaticLinkTest {

    private static final String EXEMPT_COMPAT = "dev/otectus/mcaconversations/compat/heartstead/";
    private static final String EXEMPT_CLIENT = "dev/otectus/mcaconversations/client/heartstead/";

    private static final byte[] HEARTSTEAD_NEEDLE =
            "com/delirium/pueblovivo".getBytes(StandardCharsets.UTF_8);
    private static final byte[] GUARDED_COMPAT_NEEDLE =
            EXEMPT_COMPAT.getBytes(StandardCharsets.UTF_8);
    private static final byte[] GUARDED_CLIENT_NEEDLE =
            EXEMPT_CLIENT.getBytes(StandardCharsets.UTF_8);

    @Test
    void noCompiledClassReferencesAHeartsteadType() throws IOException {
        List<String> violations = scan(HEARTSTEAD_NEEDLE, false);
        assertTrue(violations.isEmpty(),
                "Class(es) statically reference com.delirium.pueblovivo. Offenders: " + violations);
    }

    @Test
    void noAlwaysLoadedClassReferencesGuardedHeartsteadCompatPackage() throws IOException {
        List<String> violations = scan(GUARDED_COMPAT_NEEDLE, true);
        assertTrue(violations.isEmpty(),
                "Class(es) outside " + EXEMPT_COMPAT + " reference it directly. Offenders: " + violations);
    }

    @Test
    void serverPackagesNeverReferenceClientHeartsteadPackage() throws IOException {
        Path classesDir = TestPaths.of("build/classes/java/main");
        assertTrue(Files.isDirectory(classesDir), "build/classes/java/main missing; run compileJava first.");
        List<String> violations = new ArrayList<>();
        try (Stream<Path> paths = Files.walk(classesDir)) {
            paths.filter(p -> p.toString().endsWith(".class")).forEach(p -> {
                String relative = classesDir.relativize(p).toString().replace('\\', '/');
                if (relative.startsWith("dev/otectus/mcaconversations/client/")
                        || relative.startsWith("dev/otectus/mcaconversations/mixin/client/")) {
                    return;
                }
                try {
                    if (containsNeedle(Files.readAllBytes(p), GUARDED_CLIENT_NEEDLE)) {
                        violations.add(relative);
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }
        assertTrue(violations.isEmpty(),
                "Server/common classes reference client/heartstead/: " + violations);
    }

    private static List<String> scan(byte[] needle, boolean exemptGuarded) throws IOException {
        Path classesDir = TestPaths.of("build/classes/java/main");
        assertTrue(Files.isDirectory(classesDir), "build/classes/java/main missing; run compileJava first.");
        List<String> violations = new ArrayList<>();
        try (Stream<Path> paths = Files.walk(classesDir)) {
            paths.filter(p -> p.toString().endsWith(".class")).forEach(p -> {
                String relative = classesDir.relativize(p).toString().replace('\\', '/');
                if (exemptGuarded && (relative.startsWith(EXEMPT_COMPAT) || relative.startsWith(EXEMPT_CLIENT))) {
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
