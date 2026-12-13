package dev.otectus.mcaconversations.api;

import dev.otectus.mcaconversations.api.v1.McaConversationsApi;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.support.TestPaths;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Bytecode boundary verification ensuring {@code dev.otectus.mcaconversations.api.*} never leaks
 * internal core packages, client/mixin classes, MCA packages, or companion-mod classes.
 */
class ApiBoundaryIsolationTest {

    private static final List<String> FORBIDDEN_PREFIXES = List.of(
            "forge/net/mca/",
            "net/conczin/mca/",
            "net/mca/",
            "net/minecraft/client/",
            "dev/otectus/mcaquests/",
            "dev/otectus/mcakingdoms/",
            "dev/otectus/mcareputation/",
            "dev/otectus/mcacrime/");

    private static final Pattern INTERNAL_PKG =
            Pattern.compile("dev/otectus/mcaconversations/([a-z0-9_]+)/");

    @Test
    void compiledApiClassesContainZeroInternalOrExternalLeaks() throws IOException {
        Path apiClasses = TestPaths.of("build/classes/java/main/dev/otectus/mcaconversations/api");
        assertTrue(Files.isDirectory(apiClasses), "Compiled API directory missing: " + apiClasses);

        List<String> violations = new ArrayList<>();
        try (Stream<Path> paths = Files.walk(apiClasses)) {
            for (Path file : paths.filter(p -> p.toString().endsWith(".class")).toList()) {
                String rel = apiClasses.relativize(file).toString().replace('\\', '/');
                String latin = new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1);
                for (String forbidden : FORBIDDEN_PREFIXES) {
                    if (latin.contains(forbidden)) {
                        violations.add(rel + " references " + forbidden);
                    }
                }
                Matcher matcher = INTERNAL_PKG.matcher(latin);
                while (matcher.find()) {
                    if (!"api".equals(matcher.group(1))) {
                        violations.add(rel + " references internal package '" + matcher.group(1) + "'");
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(), "API boundary leaks found: " + violations);
        assertEquals(1, McaConversationsApi.apiVersion());
        assertTrue(SocialExtensionRegistry.instance().eventListeners() != null);
    }
}
