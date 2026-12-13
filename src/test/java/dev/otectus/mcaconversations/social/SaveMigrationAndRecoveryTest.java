package dev.otectus.mcaconversations.social;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.api.v1.model.MemoryTier;
import dev.otectus.mcaconversations.conversation.ResourceOrigin;
import dev.otectus.mcaconversations.identity.VillagerIdentityRecord;
import dev.otectus.mcaconversations.support.TestPaths;
import dev.otectus.mcaconversations.social.correspondence.CorrespondenceManager;
import dev.otectus.mcaconversations.social.correspondence.LetterKind;
import dev.otectus.mcaconversations.social.dialogue.SocialDialogueCatalog;
import dev.otectus.mcaconversations.social.invitation.InvitationKind;
import dev.otectus.mcaconversations.social.invitation.InvitationManager;
import dev.otectus.mcaconversations.social.invitation.InvitationState;
import dev.otectus.mcaconversations.social.journal.SocialJournalService;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemoryRecord;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import dev.otectus.mcaconversations.social.migration.SocialMigrationManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Milestone VII persistence, migration, deceased NPC memorial recovery, bundled schema/content
 * validation, sample datapack validation, and locale key parity checks.
 */
class SaveMigrationAndRecoveryTest {

    @Test
    void v1IdentityMigratesSafelyAndDeceasedNpcPreservesMemorialWhileCancellingOpenInvites() {
        CompoundTag v1 = new CompoundTag();
        v1.putInt("v", 1);
        v1.putLong("seed", 442211L);
        ListTag interests = new ListTag();
        interests.add(StringTag.valueOf("carpentry"));
        v1.put("interests", interests);
        ListTag values = new ListTag();
        values.add(StringTag.valueOf("honesty"));
        v1.put("values", values);
        v1.putString("comfort", "hearthfire");
        v1.putString("aversion", "rumors");
        v1.putString("work", "careful");
        v1.putString("social", "steady");
        v1.putString("disclosure", "gradual");
        v1.putString("origin", "village_born");

        assertTrue(SocialMigrationManager.migrateIdentityTagV1ToV2(v1));
        assertFalse(SocialMigrationManager.migrateIdentityTagV1ToV2(v1));
        VillagerIdentityRecord migrated = VillagerIdentityRecord.load(v1);
        assertEquals(442211L, migrated.profileSeed());
        assertEquals(VillagerIdentityRecord.SCHEMA_VERSION, migrated.schemaVersion());

        UUID deadNpc = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        SocialLifeSavedData life = SocialLifeSavedData.createEmptyForTest();
        var inv = InvitationManager.issuePure(life, deadNpc, Set.of(player), InvitationKind.DINNER,
                ResourceLocation.tryBuild("mcaconversations", "share_meal"),
                Optional.empty(), Optional.of("Oakvale"), Optional.empty(), Optional.empty(),
                false, Optional.empty(), 10L, 2L);
        SocialJournalService.recordDisclosurePure(life, player, deadNpc, "Bram", "carpenter",
                Optional.of("Oakvale"), Optional.of("woodcraft"), Optional.empty(),
                Optional.empty(), Optional.of("repaired_roof"), Optional.empty(), "friend", 10L);
        CorrespondenceManager.composePure(life, deadNpc, "Bram", player, LetterKind.FRIENDLY_LETTER,
                "subj", "body", Map.of(), Optional.of("Oakvale"), Optional.empty(),
                10L, 100L, 400L, Optional.empty());

        SocialMemorySavedData memData = SocialMemorySavedData.load(new CompoundTag());
        memData.putOrConsolidate(new SocialMemoryRecord(
                UUID.randomUUID(), deadNpc, Optional.of(player), Optional.empty(), Optional.empty(),
                10L, MemoryCategory.ASSISTANCE, MemoryTier.LONG_TERM, 0.92F, 0.85F,
                "storm_roof_repair", ResourceLocation.tryBuild("mcaconversations", "core"),
                "storm_roof_repair", 1, false, Optional.empty()));

        life.onVillagerRemoved(deadNpc);
        memData.archiveMemorialAndRemoveVillager(deadNpc);

        SocialLifeSavedData reloadedLife = SocialLifeSavedData.load(life.save(new CompoundTag()));
        assertEquals(InvitationState.CANCELLED, reloadedLife.invitation(inv.invitationId()).orElseThrow().state());
        assertTrue(reloadedLife.note(player, deadNpc).orElseThrow().deceased());

        SocialMemorySavedData reloadedMem = SocialMemorySavedData.load(memData.save(new CompoundTag()));
        assertTrue(reloadedMem.rawMemories(deadNpc).isEmpty());
        assertEquals(1, reloadedMem.memorialsFor(deadNpc).size());
    }

    @Test
    void bundledSchemasDialoguesSamplesAndTranslationsValidateWithZeroErrors() throws IOException {
        Path schemasDir = TestPaths.of("src/main/resources/data/mcaconversations/schemas");
        List<Path> schemaFiles;
        try (Stream<Path> s = Files.list(schemasDir)) {
            schemaFiles = s.filter(p -> p.toString().endsWith(".schema.json")).sorted().toList();
        }
        assertEquals(6, schemaFiles.size());
        for (Path schema : schemaFiles) {
            JsonObject obj = JsonParser.parseString(Files.readString(schema, StandardCharsets.UTF_8)).getAsJsonObject();
            assertEquals("https://json-schema.org/draft/2020-12/schema", obj.get("$schema").getAsString(),
                    schema.getFileName().toString());
        }

        Path langDir = TestPaths.of("src/main/resources/assets/mcaconversations/lang");
        Map<String, JsonObject> langMaps = new LinkedHashMap<>();
        for (String loc : List.of("en_us", "pt_br", "pt_pt")) {
            langMaps.put(loc, JsonParser.parseString(
                    Files.readString(langDir.resolve(loc + ".json"), StandardCharsets.UTF_8)).getAsJsonObject());
        }
        assertEquals(langMaps.get("en_us").keySet(), langMaps.get("pt_br").keySet());
        assertEquals(langMaps.get("en_us").keySet(), langMaps.get("pt_pt").keySet());

        Path dialoguesDir = TestPaths.of("src/main/resources/data/mcaconversations/social_dialogues");
        Map<ResourceOrigin, JsonObject> docs = new LinkedHashMap<>();
        try (Stream<Path> s = Files.list(dialoguesDir)) {
            for (Path p : s.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                docs.put(new ResourceOrigin(
                                ResourceLocation.tryBuild("mcaconversations", "social_dialogues/" + p.getFileName()),
                                "builtin", p.getFileName().toString()),
                        JsonParser.parseString(Files.readString(p, StandardCharsets.UTF_8)).getAsJsonObject());
            }
        }
        var outcome = SocialDialogueCatalog.parseAndValidate(docs);
        assertTrue(outcome.problems().isEmpty(), "Bundled social_dialogues had validation issues: " + outcome.problems());
        assertTrue(outcome.catalog().size() >= 26, "Expected >= 26 built-in themes, got " + outcome.catalog().size());

        for (SocialDialogueCatalog.TopicEntry topic : outcome.catalog().all()) {
            for (SocialDialogueCatalog.NodeSpec node : topic.nodes().values()) {
                assertTrue(langMaps.get("en_us").has(node.phraseKey()), "Missing phrase key in en_us: " + node.phraseKey());
                for (SocialDialogueCatalog.ResponseSpec resp : node.responses()) {
                    assertTrue(langMaps.get("en_us").has(resp.labelKey()), "Missing label key in en_us: " + resp.labelKey());
                }
            }
        }

        for (String sampleDir : List.of(
                "12-social-everyday-life",
                "13-branching-relationship-arc",
                "14-shared-activity-and-invitations",
                "15-ecosystem-integration-hooks")) {
            Path sampleRoot = TestPaths.of("datapack_samples").resolve(sampleDir);
            Path dataPackMcmeta = sampleRoot.resolve("datapack/pack.mcmeta");
            Path resourcePackMcmeta = sampleRoot.resolve("resourcepack/pack.mcmeta");
            assertTrue(Files.exists(dataPackMcmeta), "Missing split datapack pack.mcmeta for " + sampleDir);
            assertTrue(Files.exists(resourcePackMcmeta), "Missing split resourcepack pack.mcmeta for " + sampleDir);
            JsonObject dpMeta = JsonParser.parseString(Files.readString(dataPackMcmeta, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject rpMeta = JsonParser.parseString(Files.readString(resourcePackMcmeta, StandardCharsets.UTF_8)).getAsJsonObject();
            assertEquals(48, dpMeta.getAsJsonObject("pack").get("pack_format").getAsInt(), sampleDir + " datapack pack_format");
            assertEquals(34, rpMeta.getAsJsonObject("pack").get("pack_format").getAsInt(), sampleDir + " resourcepack pack_format");
            Map<ResourceOrigin, JsonObject> sampleDocs = new LinkedHashMap<>();
            try (Stream<Path> walk = Files.walk(sampleRoot.resolve("datapack/data"))) {
                for (Path p : walk.filter(f -> f.toString().endsWith(".json")).toList()) {
                    sampleDocs.put(new ResourceOrigin(
                                    ResourceLocation.tryBuild("sample", p.getFileName().toString()),
                                    sampleDir, p.getFileName().toString()),
                            JsonParser.parseString(Files.readString(p, StandardCharsets.UTF_8)).getAsJsonObject());
                }
            }
            var sampleOutcome = SocialDialogueCatalog.parseAndValidate(sampleDocs);
            assertTrue(sampleOutcome.problems().isEmpty(),
                    sampleDir + " validation problems: " + sampleOutcome.problems());
            assertFalse(sampleOutcome.catalog().isEmpty());
        }
    }
}
