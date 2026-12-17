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
 * Bytecode static-link isolation gate covering all Runic, Immersive Crafting, Effective
 * Instruments, and future companion contracts across the entire mod, plus strict zero-link
 * verification inside {@code compat/ecosystem/}.
 */
class NoOptionalEcosystemStaticLinkTest {

    private static final String[] GLOBAL_OPTIONAL_SLASH_NEEDLES = {
            "com/otectus/runicskills/",
            "dev/otectus/runicskills/",
            "com/otectus/runicclasses/",
            "dev/otectus/runicclasses/",
            "com/otectus/runic_races/",
            "com/otectus/runicraces/",
            "dev/otectus/runicraces/",
            "com/otectus/runic_gods/",
            "com/otectus/runicgods/",
            "dev/otectus/runicgods/",
            "com/rpglore/",
            "com/otectus/rpglore/",
            "dev/otectus/rpglore/",
            "com/otectus/immersivesmithing/",
            "dev/otectus/immersivesmithing/",
            "com/otectus/immersivetanning/",
            "com/otectus/immersivejewelry/",
            "com/otectus/immersiveenchanting/",
            "com/otectus/immersivebrewing/",
            "com/otectus/immersivewoodworking/",
            "dev/otectus/immersivewoodworking/",
            "com/otectus/immersivealchemy/",
            "dev/otectus/immersivealchemy/",
            "com/otectus/immersiveleatherworking/",
            "dev/otectus/immersiveleatherworking/",
            "com/otectus/immersivecooking/",
            "dev/otectus/immersivecooking/",
            "com/otectus/immersivewool/",
            "dev/otectus/immersivewool/",
            "com/crims/effectiveinstruments/",
            "com/otectus/effectiveinstruments/",
            "dev/otectus/effectiveinstruments/",
            "dev/otectus/mcaactivities/",
            "dev/otectus/mcacommerce/",
            "dev/otectus/mcaguilds/",
            "dev/otectus/mcatraditions/",
            "dev/otectus/runicchronicles/",
            "com/runecraftcore/",
            "dev/otectus/runecraft/"
    };

    private static final String[] ECOSYSTEM_PKG_FORBIDDEN = {
            "dev/otectus/mcaquests/",
            "dev/otectus/mcareputation/",
            "dev/otectus/mcacrime/",
            "dev/otectus/mcakingdoms/",
            "com/aetherianartificer/townstead/",
            "com/delirium/pueblovivo/",
            "com/majesttyx/mcacapitals/",
            "forge/net/mca/",
            "net/conczin/mca/"
    };

    @Test
    void noCompiledClassStaticallyLinksOptionalRunicCraftingOrFutureMods() throws IOException {
        Path classes = TestPaths.of("build/classes/java/main");
        assertTrue(Files.isDirectory(classes), "Run compileJava before static-link scan");
        List<String> violations = new ArrayList<>();
        try (Stream<Path> paths = Files.walk(classes)) {
            for (Path p : paths.filter(f -> f.toString().endsWith(".class")).toList()) {
                byte[] bytes = Files.readAllBytes(p);
                String rel = classes.relativize(p).toString().replace('\\', '/');
                for (String needle : GLOBAL_OPTIONAL_SLASH_NEEDLES) {
                    if (contains(bytes, needle.getBytes(StandardCharsets.UTF_8))) {
                        violations.add(rel + " -> " + needle);
                    }
                }
                if (rel.startsWith("dev/otectus/mcaconversations/compat/ecosystem/")) {
                    for (String needle : ECOSYSTEM_PKG_FORBIDDEN) {
                        if (contains(bytes, needle.getBytes(StandardCharsets.UTF_8))) {
                            violations.add(rel + " -> " + needle);
                        }
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "Optional ecosystem bridges must remain 100% reflection/SPI-only without static bytecode links: " + violations);
    }

    private static boolean contains(byte[] haystack, byte[] needle) {
        outer:
        for (int i = 0; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) continue outer;
            }
            return true;
        }
        return false;
    }
}
