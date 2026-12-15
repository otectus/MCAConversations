package dev.otectus.mcaconversations.client.dialogue.emotion;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class EmotionProfileAndContrastTest {

    private static final int BUBBLE_INTERIOR_RGB = 0xF2EFE6;
    private static final Set<String> REQUIRED_EMOTIONS = Set.of(
            "normal", "happy", "angry", "sad", "scared", "whisper", "yell", "frozen",
            "burning", "nervous", "flirty", "mysterious", "drunk", "sleepy", "excited"
    );

    @AfterEach
    void resetRegistry() {
        EmotionProfileRegistry.resetToDefaults();
    }

    @Test
    void defaultsJsonParsesCleanlyAndCoversEveryEmotionWithAccessibleContrast() throws Exception {
        JsonObject defaultsJson;
        try (InputStream in = getClass().getResourceAsStream("/assets/mcaconversations/emotion_profiles/defaults.json")) {
            assertNotNull(in, "defaults.json must be present on test classpath");
            defaultsJson = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        EmotionProfileRegistry.Snapshot snap = EmotionProfileRegistry.parseOverlay(
                EmotionProfileRegistry.Snapshot.defaults(1), List.of(defaultsJson), 2);

        for (String id : REQUIRED_EMOTIONS) {
            EmotionProfile profile = snap.profiles().get(id);
            assertNotNull(profile, "missing built-in emotion profile: " + id);
            if (!profile.isNormal()) {
                double darkRatio = EmotionProfile.contrastRatio(
                        profile.colorFor(EmotionProfile.SurfaceTone.DARK), EmotionProfile.DARK_SURFACE_RGB);
                double lightRatio = EmotionProfile.contrastRatio(
                        profile.colorFor(EmotionProfile.SurfaceTone.LIGHT), EmotionProfile.LIGHT_SURFACE_RGB);
                double bubbleRatio = EmotionProfile.contrastRatio(
                        profile.colorFor(EmotionProfile.SurfaceTone.LIGHT), BUBBLE_INTERIOR_RGB);
                assertTrue(darkRatio >= 4.5D, id + " dark contrast too low: " + darkRatio);
                assertTrue(lightRatio >= 4.5D, id + " light parchment contrast too low: " + lightRatio);
                assertTrue(bubbleRatio >= 4.5D, id + " spoken-line bubble contrast too low: " + bubbleRatio);
            }
        }
    }

    @Test
    void resourcePackOverlaySupportsCustomEmotionsAliasesAndAutoAdaptedSingleColor() {
        JsonObject packLayer = JsonParser.parseString("""
                {
                  "profiles": {
                    "happy": {
                      "speed": 7.5
                    },
                    "reverent": {
                      "color": "#553388",
                      "italic": true,
                      "animation": "sway",
                      "amplitude_y": 0.45,
                      "aliases": ["solemn"]
                    }
                  },
                  "aliases": {
                    "furious": "angry"
                  }
                }
                """).getAsJsonObject();

        EmotionProfileRegistry.Snapshot merged = EmotionProfileRegistry.parseOverlay(
                EmotionProfileRegistry.Snapshot.defaults(1), List.of(packLayer), 3);
        EmotionProfileRegistry.installForTest(merged);

        assertEquals(7.5F, EmotionProfileRegistry.get("happy").speed(), 0.001F);
        assertEquals(EmotionProfile.AnimationKind.WAVE, EmotionProfileRegistry.get("happy").animation(),
                "partial override must preserve existing animation mode");

        assertEquals("angry", EmotionProfileRegistry.resolveId("furious").orElseThrow());
        assertEquals("reverent", EmotionProfileRegistry.resolveId("solemn").orElseThrow());
        EmotionProfile reverent = EmotionProfileRegistry.get("solemn");
        assertEquals(EmotionProfile.AnimationKind.SWAY, reverent.animation());
        assertTrue(EmotionProfile.contrastRatio(
                reverent.colorFor(EmotionProfile.SurfaceTone.DARK), EmotionProfile.DARK_SURFACE_RGB) >= 4.5D);
        assertTrue(EmotionProfile.contrastRatio(
                reverent.colorFor(EmotionProfile.SurfaceTone.LIGHT), EmotionProfile.LIGHT_SURFACE_RGB) >= 4.5D);

        EmotionMarkupParser.ParsedDialogue parsed = EmotionMarkupParser.parse("Stephan: <solemn>Remember the bells.</solemn>");
        assertTrue(parsed.hadRecognizedEmotions());
        assertEquals("reverent", parsed.spans().get(1).emotionId());
        assertEquals("Stephan: Remember the bells.", parsed.plainText());
    }

    @Test
    void existingEmotionSidecarCorpusParsesAllLocalesWithoutMarkupLeakage() throws Exception {
        for (String locale : List.of("en_us", "pt_br", "pt_pt")) {
            String path = "/assets/mcaconversations/townstead_emotions/" + locale + ".json";
            try (InputStream in = getClass().getResourceAsStream(path)) {
                assertNotNull(in, "missing sidecar " + path);
                JsonObject obj = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                        .getAsJsonObject();
                assertTrue(obj.size() > 0, "sidecar must not be empty: " + locale);
                for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
                    if (entry.getKey().startsWith("_") || !entry.getValue().isJsonPrimitive()) {
                        continue;
                    }
                    String raw = entry.getValue().getAsString();
                    EmotionMarkupParser.ParsedDialogue parsed = EmotionMarkupParser.parse(raw);
                    assertFalse(parsed.plainText().isBlank(), "blank text for " + locale + ":" + entry.getKey());
                    String staticOut = parsed.toStaticStyledComponent(EmotionProfile.SurfaceTone.DARK, true).getString();
                    String disabledOut = parsed.toStaticStyledComponent(EmotionProfile.SurfaceTone.DARK, false).getString();
                    assertFalse(staticOut.contains("<") && staticOut.contains(">"),
                            "leaked markup in static component for " + locale + ":" + entry.getKey() + " -> " + staticOut);
                    assertFalse(disabledOut.contains("<") && disabledOut.contains(">"),
                            "leaked markup when formatting disabled for " + locale + ":" + entry.getKey() + " -> " + disabledOut);
                }
            }
        }
    }
}
