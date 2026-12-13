package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.identity.IdentityFamily;
import dev.otectus.mcaconversations.identity.VillagerIdentityRecord;
import dev.otectus.mcaconversations.social.migration.SocialMigrationManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VillagerIdentityV2MigrationTest {

    @Test
    void v1NbtLoadsWithoutDataLossAndMigratesCleanlyToV2() {
        CompoundTag v1 = new CompoundTag();
        v1.putInt("v", 1);
        v1.putLong("seed", 777123L);
        ListTag interests = new ListTag();
        interests.add(StringTag.valueOf("animals"));
        interests.add(StringTag.valueOf("stories"));
        v1.put("interests", interests);
        ListTag values = new ListTag();
        values.add(StringTag.valueOf("fairness"));
        values.add(StringTag.valueOf("mercy"));
        v1.put("values", values);
        v1.putString("comfort", "rain_on_roof");
        v1.putString("aversion", "boasting");
        v1.putString("work", "methodical");
        v1.putString("social", "listener");
        v1.putString("disclosure", "gradual");
        v1.putString("origin", "village_born");

        VillagerIdentityRecord loaded = VillagerIdentityRecord.load(v1);
        assertEquals(777123L, loaded.profileSeed());
        assertEquals(Set.of("animals", "stories"), loaded.interests());
        assertTrue(loaded.hobbies().isEmpty());
        assertTrue(loaded.culturalBackground().isEmpty());
        assertTrue(loaded.institutionalAttitudes().isEmpty());

        assertTrue(SocialMigrationManager.migrateIdentityTagV1ToV2(v1));
        assertFalse(SocialMigrationManager.migrateIdentityTagV1ToV2(v1), "Migration must be idempotent");
        assertEquals(VillagerIdentityRecord.SCHEMA_VERSION, v1.getInt("v"));
    }

    @Test
    void v2RecordRoundTripsAllExtendedFieldsAndSupportsHobbyFamily() {
        VillagerIdentityRecord record = new VillagerIdentityRecord(
                VillagerIdentityRecord.SCHEMA_VERSION, 888L,
                Set.of("gardening", "cooking"), Set.of("hospitality", "duty"),
                "crowded_table", "lateness", "collaborative", "host", "reciprocal", "joined_family",
                Optional.of("harvest_feast"), Optional.of("minecraft:farmer"), 15L,
                Set.of("fishing", "baking"), Optional.of("riverlands"), Optional.of("dawn_vigil"),
                Map.of("guild", 35, "tax_office", -10), Set.of("smithy", "north_bridge"),
                Map.of("patience", 0.25F));

        assertTrue(record.has(IdentityFamily.HOBBY, "fishing"));
        assertTrue(record.qualifiedTokens().contains("hobby:fishing"));

        VillagerIdentityRecord reloaded = VillagerIdentityRecord.load(record.save());
        assertEquals(record.hobbies(), reloaded.hobbies());
        assertEquals(Optional.of("riverlands"), reloaded.culturalBackground());
        assertEquals(Optional.of("dawn_vigil"), reloaded.religiousInterest());
        assertEquals(Map.of("guild", 35, "tax_office", -10), reloaded.institutionalAttitudes());
        assertEquals(Set.of("smithy", "north_bridge"), reloaded.familiarLocations());
        assertEquals(0.25F, reloaded.personalityOverrides().get("patience"));
    }
}
