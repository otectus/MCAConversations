package dev.otectus.mcaconversations.social.heartstead;

import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeartsteadEventIngestTest {

    @Test
    void watermarksDeduplicateAndPersistDeterministicallyAcrossSaveReload() {
        HeartsteadBridgeSavedData data = HeartsteadBridgeSavedData.createEmptyForTest();
        UUID villagerId = UUID.randomUUID();
        UUID otherId = UUID.randomUUID();

        assertTrue(data.markMemoryIfNew(villagerId, 12345));
        assertFalse(data.markMemoryIfNew(villagerId, 12345));

        assertTrue(data.recordTieDigestIfChanged(villagerId, otherId, 99));
        assertFalse(data.recordTieDigestIfChanged(villagerId, otherId, 99));
        assertTrue(data.recordTieDigestIfChanged(villagerId, otherId, 100));

        assertFalse(data.updateRankIfChanged(villagerId, "aldea"));
        assertTrue(data.updateRankIfChanged(villagerId, "pueblo"));

        assertEquals(0, data.checkAndSetRpgLevel(villagerId, 2));
        assertEquals(2, data.checkAndSetRpgLevel(villagerId, 3));

        CompoundTag saved = data.save(new CompoundTag());
        HeartsteadBridgeSavedData reloaded = HeartsteadBridgeSavedData.load(saved);

        assertEquals(HeartsteadBridgeSavedData.SCHEMA_VERSION, reloaded.schemaVersion());
        assertEquals(1, reloaded.size());
        assertFalse(reloaded.markMemoryIfNew(villagerId, 12345));
        assertFalse(reloaded.recordTieDigestIfChanged(villagerId, otherId, 100));
        assertFalse(reloaded.updateRankIfChanged(villagerId, "pueblo"));
    }

    @Test
    void memoryClassificationCoversMajorLifeEventsCleanly() {
        assertEquals(MemoryCategory.DISAGREEMENT, HeartsteadEventIngest.classifyMemory("pelea con marcus"));
        assertEquals(MemoryCategory.CELEBRATION, HeartsteadEventIngest.classifyMemory("celebrated wedding fest"));
        assertEquals(MemoryCategory.SHARED_ACTIVITY, HeartsteadEventIngest.classifyMemory("visited restaurante with friend"));
        assertEquals(MemoryCategory.ASSISTANCE, HeartsteadEventIngest.classifyMemory("helped complete favor quest"));
        assertEquals(MemoryCategory.DANGER, HeartsteadEventIngest.classifyMemory("monster attack near gate"));
        assertEquals(MemoryCategory.MEANINGFUL_CONVERSATION, HeartsteadEventIngest.classifyMemory("chatted near fountain"));
    }
}
