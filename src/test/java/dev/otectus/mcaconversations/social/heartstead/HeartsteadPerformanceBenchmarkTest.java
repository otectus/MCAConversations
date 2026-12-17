package dev.otectus.mcaconversations.social.heartstead;

import dev.otectus.mcaconversations.compat.HeartsteadNeedsView;
import dev.otectus.mcaconversations.compat.HeartsteadSnapshot;
import dev.otectus.mcaconversations.compat.HeartsteadSocialView;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeartsteadPerformanceBenchmarkTest {

    @Test
    void watermarkIngestionAndBoundedEvictionStayFastForLargeSettlements() {
        HeartsteadBridgeSavedData data = HeartsteadBridgeSavedData.createEmptyForTest();
        long startNs = System.nanoTime();
        for (int i = 0; i < 200; i++) {
            UUID vid = new UUID(0L, i + 1L);
            for (int m = 0; m < 40; m++) {
                data.markMemoryIfNew(vid, m);
            }
            data.updateRankIfChanged(vid, "pueblo");
            data.markMoodSynced(vid, 1000L + i);
            HeartsteadNeedsView needs = new HeartsteadNeedsView(
                    70.0F, 70.0F, 70.0F, 70.0F, 70.0F, 5, "happy", true, "none", 70.0F,
                    List.of(), false, true);
            HeartsteadEmotionSync.mapEmotion(needs);
            HeartsteadPersonalityBridge.additiveFacetsFromSnapshot(new HeartsteadSnapshot(
                    vid, "V" + i, needs, null, null, HeartsteadSocialView.EMPTY,
                    null, null, null, null, null, true));
        }
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
        assertEquals(200, data.size());
        assertTrue(elapsedMs < 2000L, "Expected 200-villager ingest pass < 2000ms, took " + elapsedMs + "ms");
    }
}
