package dev.otectus.mcaconversations.social.heartstead;

import dev.otectus.mcaconversations.compat.HeartsteadBusinessView;
import dev.otectus.mcaconversations.compat.HeartsteadPetZooView;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeartsteadActivityCoexistenceTest {

    @Test
    void registersAllSixHeartsteadOutingAdapters() {
        HeartsteadActivityAdapters.register();
        assertEquals(6, HeartsteadActivityAdapters.allActivityIds().size());
    }

    @Test
    void outingEligibilityRespectsMcaActivitiesOwnershipAndRomanceRules() {
        HeartsteadBusinessView biz = new HeartsteadBusinessView(
                false, "", "", 0, false, true, "bakery", "bakery", 3, true,
                0, 64, 0, 0, 1, List.of(), true);
        HeartsteadPetZooView pet = new HeartsteadPetZooView(
                true, "Milo", "wolf", "loyal", 70, "sit", 1,
                false, 0, 0, 0, 0, 0, 0, true);

        // External mcaactivities owns session -> yield
        assertFalse(HeartsteadActivityAdapters.isOutingEligible(
                HeartsteadActivityAdapters.OutingKind.DINE_OUT,
                true, true, true, true, false, false, biz, pet));

        // Non-romantic player blocked from romantic date
        assertFalse(HeartsteadActivityAdapters.isOutingEligible(
                HeartsteadActivityAdapters.OutingKind.ROMANTIC_DATE,
                true, true, false, true, false, false, biz, pet));

        // Minors blocked from all adult outings
        assertFalse(HeartsteadActivityAdapters.isOutingEligible(
                HeartsteadActivityAdapters.OutingKind.STROLL,
                true, true, false, false, false, false, biz, pet));

        // Active combat / uninterruptible state blocks outing
        assertFalse(HeartsteadActivityAdapters.isOutingEligible(
                HeartsteadActivityAdapters.OutingKind.PETS_ZOO,
                true, true, false, true, false, true, biz, pet));

        // Valid dine-out and romantic date
        assertTrue(HeartsteadActivityAdapters.isOutingEligible(
                HeartsteadActivityAdapters.OutingKind.DINE_OUT,
                true, true, false, true, false, false, biz, pet));
        assertTrue(HeartsteadActivityAdapters.isOutingEligible(
                HeartsteadActivityAdapters.OutingKind.ROMANTIC_DATE,
                true, true, false, true, true, false, biz, pet));
    }
}
