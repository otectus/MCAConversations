package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.api.v1.model.MemoryTier;
import dev.otectus.mcaconversations.social.budget.SocialBudgets;
import dev.otectus.mcaconversations.social.memory.SocialMemoryRecord;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemoryService;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SocialMemoryServiceTest {

    private static final ResourceLocation MOD = ResourceLocation.tryBuild("mcaconversations", "test");

    @Test
    void enforcesAntiFabricationConsolidationCapsAndLongTermRetention() {
        UUID villager = UUID.randomUUID();
        UUID player = UUID.randomUUID();

        SocialMemoryRecord fabricated = new SocialMemoryRecord(
                UUID.randomUUID(), villager, Optional.of(player), Optional.empty(), Optional.empty(),
                10L, MemoryCategory.SHARED_ACTIVITY, MemoryTier.LONG_TERM, 0.9F, 0.9F,
                "   ", MOD, "fishing", 1, true, Optional.empty());
        assertFalse(SocialMemoryService.isValidProvenance(fabricated), "Blank provenance must fail validation");

        SocialMemoryRecord phantomActivity = new SocialMemoryRecord(
                UUID.randomUUID(), villager, Optional.empty(), Optional.empty(), Optional.empty(),
                10L, MemoryCategory.SHARED_ACTIVITY, MemoryTier.RECURRING, 0.7F, 0.7F,
                "activity:fishing", MOD, "fishing", 1, true, Optional.empty());
        assertFalse(SocialMemoryService.isValidProvenance(phantomActivity),
                "Shared activity without other participant cannot be recorded");

        SocialMemorySavedData data = SocialMemorySavedData.load(new CompoundTag());
        for (int i = 0; i < 4; i++) {
            data.putOrConsolidate(new SocialMemoryRecord(
                    UUID.randomUUID(), villager, Optional.of(player), Optional.empty(), Optional.empty(),
                    5L + i, MemoryCategory.MEANINGFUL_CONVERSATION, MemoryTier.SHORT_TERM, 0.3F, 0.3F,
                    "dialogue:morning_talk", MOD, "morning_talk", 1, false, Optional.empty()));
        }
        assertEquals(1, data.rawMemories(villager).size(), "Repeated minor talks must consolidate");
        assertEquals(4, data.rawMemories(villager).get(0).recurrenceCount());
        assertEquals(MemoryTier.RECURRING, data.rawMemories(villager).get(0).tier());

        // Add high-significance long-term memory
        data.putOrConsolidate(new SocialMemoryRecord(
                UUID.randomUUID(), villager, Optional.of(player), Optional.empty(), Optional.empty(),
                6L, MemoryCategory.ASSISTANCE, MemoryTier.LONG_TERM, 0.85F, 0.9F,
                "storm_repair", MOD, "workshop_repair", 1, false, Optional.empty()));

        // Advance time by 400 days (more than an in-game year): RECURRING decays at >60d, LONG_TERM remains
        data.pruneExpired(406L);
        assertEquals(1, data.rawMemories(villager).size());
        assertEquals(MemoryTier.LONG_TERM, data.rawMemories(villager).get(0).tier());

        // Archive deceased memorial keeps significant memory
        data.archiveMemorialAndRemoveVillager(villager);
        assertTrue(data.rawMemories(villager).isEmpty());
        assertEquals(1, data.memorialsFor(villager).size());

        // Enforce per-villager LONG_TERM hard cap (64)
        UUID prolific = UUID.randomUUID();
        for (int i = 0; i < 80; i++) {
            data.putOrConsolidate(new SocialMemoryRecord(
                    UUID.randomUUID(), prolific, Optional.of(player), Optional.empty(), Optional.empty(),
                    i, MemoryCategory.PERSONAL_ACHIEVEMENT, MemoryTier.LONG_TERM, 0.75F, 0.5F,
                    "milestone_" + i, MOD, "m_" + i, 1, false, Optional.empty()));
        }
        assertEquals(SocialBudgets.MAX_LONG_TERM_MEMORIES_PER_VILLAGER, data.rawMemories(prolific).size());
    }
}
