package dev.otectus.mcaconversations.history;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommitmentSuspensionsTest {

    private static CommitmentRecord promise(CommitmentResolver resolver, OptionalLong due, CommitmentRecord.State state) {
        return new CommitmentRecord("bring_iron", resolver, NarrativeValue.EMPTY, CommitmentRecord.Party.PLAYER, state,
                10L, due, OptionalLong.empty(), Optional.empty());
    }

    @Test
    void onlyARunningJudgeablePromiseWithADeadlineIsPaused() {
        assertEquals(OptionalLong.of(4L), CommitmentSuspensions.remainingDays(
                promise(CommitmentResolver.GIFT_TAG_RECEIVED, OptionalLong.of(16L), CommitmentRecord.State.PENDING), 12L));
        assertEquals(OptionalLong.of(0L), CommitmentSuspensions.remainingDays(
                promise(CommitmentResolver.GIFT_TAG_RECEIVED, OptionalLong.of(16L), CommitmentRecord.State.OVERDUE), 20L));
        assertTrue(CommitmentSuspensions.remainingDays(
                promise(CommitmentResolver.GIFT_TAG_RECEIVED, OptionalLong.empty(), CommitmentRecord.State.PENDING), 12L)
                .isEmpty());
        assertTrue(CommitmentSuspensions.remainingDays(
                promise(CommitmentResolver.MANUAL_NEUTRAL, OptionalLong.of(16L), CommitmentRecord.State.PENDING), 12L)
                .isEmpty());
        assertTrue(CommitmentSuspensions.remainingDays(
                promise(CommitmentResolver.GIFT_TAG_RECEIVED, OptionalLong.of(16L), CommitmentRecord.State.KEPT), 12L)
                .isEmpty());
    }

    @Test
    void anObligationKeepsOneIdentityPerPromise() {
        UUID villager = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        CommitmentRecord p = promise(CommitmentResolver.GIFT_TAG_RECEIVED, OptionalLong.of(16L), CommitmentRecord.State.PENDING);
        assertEquals(CommitmentSuspensions.obligationId(villager, player, p),
                CommitmentSuspensions.obligationId(villager, player, p));
        assertNotEquals(CommitmentSuspensions.obligationId(villager, player, p),
                CommitmentSuspensions.obligationId(villager, UUID.randomUUID(), p));
    }
}
