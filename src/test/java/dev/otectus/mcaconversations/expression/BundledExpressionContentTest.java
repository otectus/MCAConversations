package dev.otectus.mcaconversations.expression;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.attention.AttentionCatalog;
import dev.otectus.mcaconversations.attention.AttentionCategory;
import dev.otectus.mcaconversations.attention.AttentionRule;
import dev.otectus.mcaconversations.client.attention.SignalGlyphs;
import dev.otectus.mcaconversations.client.expression.ClipCodec;
import dev.otectus.mcaconversations.conversation.ContentProblem;
import dev.otectus.mcaconversations.conversation.ContentSeverity;
import dev.otectus.mcaconversations.conversation.ContentStaging;
import dev.otectus.mcaconversations.conversation.ReactionSemantic;
import dev.otectus.mcaconversations.conversation.ResourceOrigin;
import dev.otectus.mcaconversations.conversation.StagedResource;
import dev.otectus.mcaconversations.conversation.StagingResult;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Everything 1.8.3 ships for gestures and signals resolves (handoff §12.1, "Content"): every rule names
 * a profile, every profile has a clip the embedded core parses, the manifest's hashes are the clips'
 * hashes, durations and bones agree between client and server, every category has its icon and its
 * labels in both locales, and the font glyph order is the one the code assumes.
 */
class BundledExpressionContentTest {

    private static final Path RESOURCES = dev.otectus.mcaconversations.support.TestPaths.of("src/main/resources");
    private static final Path DATA = RESOURCES.resolve("data/mcaconversations");
    private static final Path ASSETS = RESOURCES.resolve("assets/mcaconversations");

    static List<StagedResource> docs(Path directory) throws IOException {
        List<StagedResource> out = new ArrayList<>();
        if (!Files.isDirectory(directory)) {
            return out;
        }
        try (Stream<Path> files = Files.list(directory)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                String name = file.getFileName().toString();
                out.add(new StagedResource(new ResourceOrigin(ResourceLocation.fromNamespaceAndPath("mcaconversations",
                        name.substring(0, name.length() - 5)), "mcaconversations", file.toString()),
                        JsonParser.parseString(Files.readString(file))));
            }
        }
        return out;
    }

    static ExpressionCatalog shippedExpressions() throws IOException {
        StagingResult<ExpressionCatalog> staged = ContentStaging.expressions(docs(DATA.resolve("conversation_expressions")),
                docs(DATA.resolve("conversation_expression_profiles")));
        List<ContentProblem> skipped = staged.problems().stream()
                .filter(p -> p.severity() != ContentSeverity.INFO).toList();
        assertTrue(skipped.isEmpty(), "shipped expression content has problems: " + skipped);
        return staged.value();
    }

    @Test
    void everySemanticGreetingAndFarewellHasARule() throws IOException {
        ExpressionCatalog catalog = shippedExpressions();
        for (ReactionSemantic semantic : ReactionSemantic.values()) {
            ExpressionContext context = new ExpressionContext(ExpressionTrigger.DIALOGUE_DELIVERED,
                    java.util.Optional.of(semantic.key()), java.util.Optional.empty(), true, "stranger", false, false, "");
            assertTrue(ExpressionSelector.select(catalog, context, 1L, List.of(), java.util.EnumSet.noneOf(
                    ExpressionProfile.Hand.class), false).selection().isPresent(), "no shipped rule for " + semantic);
        }
        for (ExpressionTrigger trigger : List.of(ExpressionTrigger.GREETING_DELIVERED, ExpressionTrigger.FAREWELL_DELIVERED)) {
            for (String band : List.of("stranger", "friend")) {
                ExpressionContext context = new ExpressionContext(trigger, java.util.Optional.empty(),
                        java.util.Optional.empty(), true, band, false, false, "");
                assertTrue(ExpressionSelector.select(catalog, context, 1L, List.of(), java.util.EnumSet.noneOf(
                        ExpressionProfile.Hand.class), false).selection().isPresent(), trigger + " " + band);
            }
        }
        ExpressionContext stranger = new ExpressionContext(ExpressionTrigger.GREETING_DELIVERED, java.util.Optional.empty(),
                java.util.Optional.empty(), true, "stranger", false, false, "");
        assertEquals("mcaconversations:greet_nod", ExpressionSelector.select(catalog, stranger, 1L, List.of(),
                java.util.EnumSet.noneOf(ExpressionProfile.Hand.class), false).selection().orElseThrow().profile().id(),
                "a stranger is greeted with a nod, not a wave");
    }

    @Test
    void everyProfileHasAParsingClipWhoseHashBonesAndLengthAgree() throws Exception {
        ExpressionCatalog catalog = shippedExpressions();
        JsonObject manifest = JsonParser.parseString(Files.readString(ASSETS.resolve("expressions/manifest.json")))
                .getAsJsonObject().getAsJsonObject("profiles");
        assertEquals(catalog.profiles().keySet(), manifest.keySet(), "server profiles and client manifest must agree");
        assertTrue(catalog.profiles().size() >= 27, "the full shipped library is present");
        for (ExpressionProfile profile : catalog.profiles().values()) {
            JsonObject entry = manifest.getAsJsonObject(profile.id());
            assertEquals(profile.clip(), entry.get("clip").getAsString());
            Path clipFile = ASSETS.resolve("expressions/clips/" + profile.clip().substring(profile.clip().indexOf(':') + 1)
                    + ".json");
            byte[] bytes = Files.readAllBytes(clipFile);
            assertEquals(entry.get("sha256").getAsString(),
                    HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)), profile.id());
            ClipCodec.Clip clip = ClipCodec.parse(new StringReader(new String(bytes, StandardCharsets.UTF_8)));
            assertTrue(clip.ignoredTracks().isEmpty(), profile.id() + " ships ignored tracks " + clip.ignoredTracks());
            assertEquals(profile.bones(), clip.keyedBones(), profile.id() + ": descriptor bones and clip bones");
            assertEquals(profile.maxDurationTicks(), clip.lengthTicks(), profile.id() + ": descriptor and clip length");
            assertFalse(clip.looping(), profile.id());
            assertTrue(profile.bones().stream().noneMatch(bone -> bone == ExpressionBone.TORSO || bone.isLeg()),
                    profile.id() + " moves a part this release masks");
            for (String field : List.of("source", "author", "license", "references", "attribution")) {
                assertTrue(entry.has(field), profile.id() + " provenance lacks " + field);
            }
        }
    }

    @Test
    void attentionRulesCategoriesIconsAndLabelsAllResolve() throws Exception {
        StagingResult<AttentionCatalog> staged = ContentStaging.attention(docs(DATA.resolve("conversation_attention")),
                shippedExpressions());
        assertTrue(staged.problems().stream().allMatch(p -> p.severity() == ContentSeverity.INFO), staged.problems().toString());
        AttentionCatalog catalog = staged.value();
        for (AttentionRule.Provider provider : AttentionRule.Provider.values()) {
            assertFalse(catalog.rules(provider).isEmpty(), "no shipped rule for provider " + provider);
        }
        AttentionRule romance = catalog.ruleFor(AttentionRule.Provider.ARC_FOLLOWUP, "us").orElseThrow();
        assertEquals(AttentionCategory.ROMANCE, romance.category());
        assertTrue(romance.adultSpeaker() && romance.romantic());
        Map<?, ?> en = new com.google.gson.Gson().fromJson(Files.readString(ASSETS.resolve("lang/en_us.json")), Map.class);
        Map<?, ?> ptBr = new com.google.gson.Gson().fromJson(Files.readString(ASSETS.resolve("lang/pt_br.json")), Map.class);
        Map<?, ?> ptPt = new com.google.gson.Gson().fromJson(Files.readString(ASSETS.resolve("lang/pt_pt.json")), Map.class);
        for (AttentionCategory category : AttentionCategory.values()) {
            assertTrue(Files.isRegularFile(ASSETS.resolve(category.iconPath())), "icon for " + category);
            assertTrue(en.containsKey(category.labelKey())
                    && ptBr.containsKey(category.labelKey())
                    && ptPt.containsKey(category.labelKey()), "label for " + category);
        }
        for (String key : List.of(AttentionCategory.genericLabelKey(), "gui.mcaconversations.signal.new",
                "gui.mcaconversations.signal.temperature.hot", "gui.mcaconversations.signal.temperature.cold")) {
            assertTrue(en.containsKey(key) && ptBr.containsKey(key) && ptPt.containsKey(key), key);
        }
        for (String frame : List.of("frame.png", "frame_contrast.png", "pixel.png")) {
            assertTrue(Files.isRegularFile(ASSETS.resolve("textures/gui/conversation_signals/" + frame)), frame);
        }
    }

    @Test
    void theSignalFontMapsTheGlyphOrderTheCodeAssumes() throws IOException {
        JsonObject font = JsonParser.parseString(Files.readString(ASSETS.resolve("font/signals.json"))).getAsJsonObject();
        var providers = font.getAsJsonArray("providers");
        assertEquals(SignalGlyphs.ORDER.size(), providers.size());
        assertEquals(Set.of(AttentionCategory.values()), Set.copyOf(SignalGlyphs.ORDER));
        for (int i = 0; i < providers.size(); i++) {
            JsonObject provider = providers.get(i).getAsJsonObject();
            assertEquals("mcaconversations:gui/conversation_signals/" + SignalGlyphs.ORDER.get(i).key() + ".png",
                    provider.get("file").getAsString());
            assertEquals(String.valueOf((char) (SignalGlyphs.FIRST_CODEPOINT + i)),
                    provider.getAsJsonArray("chars").get(0).getAsString());
        }
    }

    @Test
    void theBundledTownsteadReactionsStayHeartNeutralAndUnmirrored() throws IOException {
        for (StagedResource reaction : docs(DATA.resolve("townstead/reactions"))) {
            JsonObject json = reaction.json().getAsJsonObject();
            assertEquals(0, json.get("hearts").getAsInt(), reaction.origin().path());
            assertEquals(0, json.get("mirror_radius").getAsInt(), reaction.origin().path());
            assertEquals(0, json.get("mirror_chance").getAsInt(), reaction.origin().path());
        }
        String warm = Files.readString(DATA.resolve("townstead/reactions/conversation_warm.json"));
        assertFalse(warm.contains("\"clap\""), "warmth is retuned away from clapping, which means congratulations");
    }
}
