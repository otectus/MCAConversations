package dev.otectus.mcaconversations;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Structural guarantees of 1.8.3, checked in the compiled bytecode rather than the imports
 * (handoff §12.1 "Optional mods"): a dedicated server loads the expression, attention and network
 * classes, so none of them may name a client type even fully qualified; and the embedded animation core
 * is reached through exactly one facade, so its relocated types never spread through the mod.
 */
class PresentationIsolationTest {

    private static final Path CLASSES = Paths.get("build", "classes", "java", "main", "dev", "otectus", "mcaconversations");
    private static final byte[][] CLIENT_NEEDLES = {
            "net/minecraft/client/".getBytes(StandardCharsets.UTF_8),
            "dev/otectus/mcaconversations/client/".getBytes(StandardCharsets.UTF_8)};
    private static final byte[] CORE_NEEDLE = "dev/otectus/mcaconversations/lib/animcore/".getBytes(StandardCharsets.UTF_8);

    @Test
    void serverLoadedPresentationClassesNameNoClientType() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (String pkg : List.of("expression", "attention", "network", "compat/emotecraft")) {
            for (Path file : classes(CLASSES.resolve(pkg))) {
                byte[] bytes = Files.readAllBytes(file);
                for (byte[] needle : CLIENT_NEEDLES) {
                    if (contains(bytes, needle)) {
                        offenders.add(CLASSES.relativize(file).toString());
                    }
                }
            }
        }
        assertTrue(offenders.isEmpty(), "server-loaded classes reference the client: " + offenders);
    }

    @Test
    void theEmbeddedCoreIsReachedThroughOneFacadeOnly() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : classes(CLASSES)) {
            String relative = CLASSES.relativize(file).toString().replace('\\', '/');
            if (relative.startsWith("client/expression/ClipCodec")) {
                continue;
            }
            if (contains(Files.readAllBytes(file), CORE_NEEDLE)) {
                offenders.add(relative);
            }
        }
        assertTrue(offenders.isEmpty(), "only ClipCodec may name the relocated anim-core: " + offenders);
    }

    /**
     * The player-emote observer reaches Emotecraft by name only: no Emotecraft or Player Animator type
     * appears in any class file of the mod, so a server without Emotecraft never resolves one (handoff
     * §9.4, §12.1 "Optional mods: absent classes"). Dotted class-name strings are fine; a type reference
     * is written with slashes.
     */
    @Test
    void emotecraftIsNamedOnlyAsStrings() throws IOException {
        byte[][] needles = {"io/github/kosmx/".getBytes(StandardCharsets.UTF_8),
                "dev/kosmx/".getBytes(StandardCharsets.UTF_8)};
        List<String> offenders = new ArrayList<>();
        for (Path file : classes(CLASSES)) {
            byte[] bytes = Files.readAllBytes(file);
            for (byte[] needle : needles) {
                if (contains(bytes, needle)) {
                    offenders.add(CLASSES.relativize(file).toString());
                }
            }
        }
        assertTrue(offenders.isEmpty(), "classes link an Emotecraft or Player Animator type: " + offenders);
        assertFalse(classes(CLASSES.resolve("compat/emotecraft")).isEmpty(), "the observer was compiled");
    }

    private static List<Path> classes(Path root) throws IOException {
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(path -> path.toString().endsWith(".class")).toList();
        }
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
