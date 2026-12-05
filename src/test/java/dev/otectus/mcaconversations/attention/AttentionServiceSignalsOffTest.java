package dev.otectus.mcaconversations.attention;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the {@code attentionBubbles=false} contract: offers evaluated on demand for the GUI
 * entry or Chat Mode remain available without emitting overhead bubble packets.
 */
class AttentionServiceSignalsOffTest {

    private static AttentionService.Offer offer(UUID villagerId, long expiry) {
        AttentionCandidate candidate = new AttentionCandidate(
                AttentionRule.Provider.CONTINUATION,
                "",
                "thread:test",
                1L,
                true,
                "day",
                PreviewDisclosure.CATEGORY,
                0L,
                50);
        AttentionRule rule = new AttentionRule(
                "mcaconversations:test_rule",
                AttentionRule.Provider.CONTINUATION,
                Optional.empty(),
                AttentionCategory.NEWS,
                1,
                PreviewDisclosure.CATEGORY,
                false,
                false,
                24000,
                Optional.empty(),
                1);
        return new AttentionService.Offer(
                villagerId, 42, 99L, 1, candidate, rule,
                AttentionCategory.NEWS, "gui.mcaconversations.signal.news",
                true, 100L, expiry);
    }

    @Test
    void onDemandOfferSurvivesRefreshWhenSignalsAreOffWithoutQueuingBubblePackets() {
        AttentionService.Viewer viewer = new AttentionService.Viewer();
        UUID villagerId = UUID.randomUUID();
        AttentionService.Offer fresh = offer(villagerId, 1000L);

        AttentionService.recordOffer(viewer, villagerId, fresh, false);
        assertEquals(fresh, viewer.offers.get(villagerId));
        assertTrue(viewer.upserts.isEmpty(), "must not queue overhead bubble packets when signals are off");

        AttentionService.pruneWhenSignalsOff(viewer, 500L);
        assertEquals(fresh, viewer.offers.get(villagerId),
                "unexpired on-demand offers remain cached for GUI/Chat while bubbles are off");
        assertTrue(viewer.removals.isEmpty());

        AttentionService.pruneWhenSignalsOff(viewer, 1000L);
        assertFalse(viewer.offers.containsKey(villagerId), "expired on-demand offers are still evicted");
    }

    @Test
    void togglingSignalsOffClearsPreviouslySentClientBubblesOnce() {
        AttentionService.Viewer viewer = new AttentionService.Viewer();
        UUID villagerId = UUID.randomUUID();
        AttentionService.Offer shown = offer(villagerId, 1000L);
        viewer.offers.put(villagerId, shown);
        viewer.sentToClient = true;

        AttentionService.pruneWhenSignalsOff(viewer, 500L);
        assertTrue(viewer.removals.contains(villagerId),
                "disabling signals must clear bubbles that were previously sent to the client");
        assertFalse(viewer.sentToClient);
    }
}
