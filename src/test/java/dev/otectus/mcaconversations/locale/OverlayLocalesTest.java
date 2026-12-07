package dev.otectus.mcaconversations.locale;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.otectus.mcaconversations.support.TestPaths;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies {@link OverlayLocales}'s key-scoping contract so personality overlay widening only ever
 * applies to dialogue keys this mod ships overlays for, never leaking MCA's English-only native
 * personality packs into {@code pt_br} dialogue.
 */
class OverlayLocalesTest {

    private static final Gson GSON = new Gson();
    private static final Path ASSETS = TestPaths.of("src/main/resources/assets");

    @Test
    @DisplayName("every shipped personality overlay key matches shipsOverlayForKey, raw or marker-prefixed")
    void everyShippedOverlayKeyIsRecognized() throws IOException {
        List<String> misses = new ArrayList<>();
        try (Stream<Path> dirs = Files.list(ASSETS)) {
            List<Path> overlayDirs = dirs.filter(d -> d.getFileName().toString().startsWith("mca_dialogue_"))
                    .sorted().toList();
            assertEquals(21, overlayDirs.size());
            for (Path dir : overlayDirs) {
                String personality = dir.getFileName().toString().substring("mca_dialogue_".length());
                Map<String, String> lines = GSON.fromJson(
                        Files.readString(dir.resolve("lang/pt_br.json")),
                        TypeToken.getParameterized(Map.class, String.class, String.class).getType());
                for (String prefixedKey : lines.keySet()) {
                    String baseKey = prefixedKey.substring(personality.length() + 1);
                    if (!OverlayLocales.shipsOverlayForKey(baseKey)) {
                        misses.add(prefixedKey + " -> " + baseKey);
                    }
                    String mcaMarked = "#Tadult.#E" + personality + ".#Pfarmer.#Gfemale." + baseKey;
                    if (!OverlayLocales.shipsOverlayForKey(mcaMarked)) {
                        misses.add("marked " + mcaMarked);
                    }
                }
            }
        }
        assertTrue(misses.isEmpty(), "Shipped overlay key(s) excluded by shipsOverlayForKey: " + misses);
    }

    @Test
    @DisplayName("native MCA dialogue keys never widen the personality-overlay gate")
    void nativeMcaKeysAreExcluded() {
        for (String nativeKey : List.of(
                "dialogue.main",
                "dialogue.main/1",
                "#Tadult.#Eodd.#Pfarmer.#Gfemale.dialogue.main/1",
                "#Tadult.#Eodd.#Pfarmer.#Gfemale.dialogue.greet/2",
                "#Tadult.#Eodd.#Pfarmer.#Gfemale.dialogue.chat.success/1",
                "#Tadult.#Eodd.#Pfarmer.#Gfemale.dialogue.chat.fail/3",
                "#Tadult.#Eodd.#Pfarmer.#Gfemale.dialogue.chat.desert/1",
                "dialogue.joke.creative/1",
                "dialogue.flirt.success/1",
                "dialogue.story/1",
                "gui.mcaconversations.responses.close",
                "#badmarker",
                "")) {
            assertFalse(OverlayLocales.shipsOverlayForKey(nativeKey),
                    () -> "Expected native/unowned key not to match overlay scope: " + nativeKey);
        }
        assertFalse(OverlayLocales.shipsOverlayForKey(null));
    }

    @Test
    @DisplayName("fallback scope tracks active key cleanly on entry and exit")
    void fallbackScopeLifecycle() {
        assertNull(OverlayLocales.activeFallbackKey());
        assertFalse(OverlayLocales.activeKeyHasOverlay());

        OverlayLocales.enterFallbackKey("#Tadult.#Eodd.#Pfarmer.#Gfemale.dialogue.main/1");
        assertFalse(OverlayLocales.activeKeyHasOverlay());
        OverlayLocales.enterFallbackKey("#Tadult.#Eodd.#Pfarmer.#Gfemale.dialogue.conversations.topic.day.ordinary/1");
        assertTrue(OverlayLocales.activeKeyHasOverlay());
        OverlayLocales.exitFallbackKey();
        assertFalse(OverlayLocales.activeKeyHasOverlay());
        OverlayLocales.exitFallbackKey();

        assertNull(OverlayLocales.activeFallbackKey());
        assertFalse(OverlayLocales.activeKeyHasOverlay());
    }

    @Test
    @DisplayName("base shipped locale predicate recognizes en_us, pt_br, and pt_pt case-insensitively")
    void baseShippedLocalesRecognized() {
        assertTrue(OverlayLocales.shipsBaseLocale("en_us"));
        assertTrue(OverlayLocales.shipsBaseLocale("pt_br"));
        assertTrue(OverlayLocales.shipsBaseLocale("PT_PT"));
        assertFalse(OverlayLocales.shipsBaseLocale("es_es"));
        assertFalse(OverlayLocales.shipsBaseLocale(null));

        assertTrue(OverlayLocales.shipsPersonalityOverlays("pt_br"));
        assertFalse(OverlayLocales.shipsPersonalityOverlays("pt_pt"));
    }
}
