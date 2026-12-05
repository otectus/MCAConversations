package dev.otectus.mcaconversations.authoring;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The gesture compiler refuses anything a shipped clip must not be, before it reaches a jar. */
class ExpressionPackCompilerTest {

    private static final String GOOD = """
            {"profile": "probe", "name": "Probe", "description": "A probe.", "target_seconds": [0.6, 1.2],
             "blend_out": 5, "keys": [{"t": 4, "head": [0, 0, 0]}, {"t": 10, "head": [10, 0, 0]}]}""";

    private static ExpressionPackCompiler compile(Path root, String... sources) throws IOException {
        Path directory = Files.createDirectories(root.resolve("expressions"));
        for (String source : sources) {
            String id = source.replaceAll("(?s).*\"profile\"\\s*:\\s*\"([a-z0-9_]+)\".*", "$1");
            Files.writeString(directory.resolve(id + ".json"), source);
        }
        ExpressionPackCompiler compiler = new ExpressionPackCompiler(root);
        compiler.compile();
        return compiler;
    }

    @Test
    void aGoodSourceProducesAClipAndAMatchingDescriptor(@TempDir Path root) throws IOException {
        ExpressionPackCompiler compiler = compile(root, GOOD);
        assertEquals(1, compiler.profileCount());
        assertEquals(15, compiler.profiles().get("probe").get("max_duration_ticks").getAsInt(), "last key 10 + release 5");
        assertEquals(4, compiler.clips().get("probe_v1").getAsJsonObject("emote").get("beginTick").getAsInt());
        compiler.write(root.resolve("out"));
        assertTrue(Files.isRegularFile(root.resolve("out/assets/mcaconversations/expressions/clips/probe_v1.json")));
        assertTrue(Files.isRegularFile(root.resolve("out/assets/mcaconversations/expressions/manifest.json")));
    }

    @Test
    void masksPartsThisReleaseCannotMove(@TempDir Path root) {
        assertThrows(IllegalStateException.class, () -> compile(root, GOOD.replace("\"head\"", "\"torso\"")));
    }

    @Test
    void refusesAnUnanchoredBoneAnUnknownEasingAndAnOffTargetLength(@TempDir Path root) {
        String unanchored = """
                {"profile": "probe", "name": "P", "description": "D", "target_seconds": [0.6, 1.2],
                 "keys": [{"t": 4, "head": [0, 0, 0]}, {"t": 10, "head": [1, 0, 0], "right_arm": [-20, 0, 0]}]}""";
        assertThrows(IllegalStateException.class, () -> compile(root.resolve("a"), unanchored));
        assertThrows(IllegalStateException.class, () -> compile(root.resolve("b"),
                GOOD.replace("\"blend_out\": 5,", "\"blend_out\": 5, \"ease\": \"wobbly\",")));
        assertThrows(IllegalStateException.class, () -> compile(root.resolve("c"),
                GOOD.replace("[0.6, 1.2]", "[2.0, 3.0]")));
    }

    @Test
    void refusesAFallbackLoop(@TempDir Path root) {
        String a = GOOD.replace("\"probe\"", "\"loop_a\"").replace("\"blend_out\": 5,", "\"blend_out\": 5, \"fallback\": \"loop_b\",");
        String b = GOOD.replace("\"probe\"", "\"loop_b\"").replace("\"blend_out\": 5,", "\"blend_out\": 5, \"fallback\": \"loop_a\",");
        assertThrows(IllegalStateException.class, () -> compile(root, a, b));
    }
}
