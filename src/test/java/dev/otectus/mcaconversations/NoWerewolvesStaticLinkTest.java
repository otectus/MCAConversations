package dev.otectus.mcaconversations;

import dev.otectus.mcaconversations.support.TestPaths;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Ensures zero compiled main class references {@code de/teamlapen/werewolves/} directly.
 */
class NoWerewolvesStaticLinkTest {

    private static final byte[] NEEDLE = "de/teamlapen/werewolves/".getBytes(StandardCharsets.UTF_8);

    @Test
    void noCompiledMainClassStaticallyLinksWerewolves() throws IOException {
        Path classes = TestPaths.of("build/classes/java/main");
        assertTrue(Files.isDirectory(classes), "Run compileJava before static-link scan");
        List<String> offenders = new ArrayList<>();
        try (Stream<Path> paths = Files.walk(classes)) {
            for (Path p : paths.filter(f -> f.toString().endsWith(".class")).toList()) {
                byte[] bytes = Files.readAllBytes(p);
                if (contains(bytes, NEEDLE)) {
                    offenders.add(classes.relativize(p).toString().replace('\\', '/'));
                }
            }
        }
        assertTrue(offenders.isEmpty(),
                () -> "Static Werewolves references found in main classes: " + offenders);
    }

    private static boolean contains(byte[] haystack, byte[] needle) {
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
