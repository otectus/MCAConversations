package dev.otectus.mcaconversations.client.townstead;

import dev.otectus.mcaconversations.compat.policy.InteractionPolicy;
import dev.otectus.mcaconversations.network.TownsteadSpecialActionsS2C;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression suite for C02 (scoped route grants, same-UUID fresh-open invalidation, rapid
 * A->B->A switching, slow-link bounded retry ring, and unsolicited revocation revision floor).
 */
class TownsteadSpecialActionsClientTest {

    private static final ResourceLocation OVERWORLD = ResourceLocation.tryParse("minecraft:overworld");
    private static final ResourceLocation NETHER = ResourceLocation.tryParse("minecraft:the_nether");
    private static final int GENERIC_FLAGS =
            TownsteadSpecialActionsS2C.FLAG_GENERIC_PROFILE | TownsteadSpecialActionsS2C.FLAG_NUMERIC_OVERLAY;

    @AfterEach
    void tearDown() {
        TownsteadSpecialActionsClient.resetForTest();
        TalkOwnershipCoordinator.resetForTest();
    }

    @Test
    void freshOpenInvalidatesPriorGrantEvenForSameUuidOnSameTick() {
        TownsteadSpecialActionsClient.configureForTest(Boolean.TRUE, true, 100L);
        Object conn = new Object();
        UUID villager = UUID.randomUUID();
        long epoch = 777L;

        long req1 = TownsteadSpecialActionsClient.queryInternal(conn, OVERWORLD, 1L, villager, 10, true, false);
        assertTrue(TownsteadSpecialActionsClient.acceptInternal(
                new TownsteadSpecialActionsS2C(epoch, OVERWORLD, villager, 10, req1, 1L, 1L, 30,
                        InteractionPolicy.Route.GENERIC, GENERIC_FLAGS, null),
                conn, OVERWORLD, null));
        assertTrue(TownsteadSpecialActionsClient.genericGranted(villager));

        // Same villager reopened on the exact same tick -> prior grant MUST be invalidated immediately!
        long req2 = TownsteadSpecialActionsClient.queryInternal(conn, OVERWORLD, 2L, villager, 10, true, false);
        assertFalse(TownsteadSpecialActionsClient.genericGranted(villager),
                "Fresh open must invalidate prior grant even for the same UUID");
        assertNull(TownsteadSpecialActionsClient.grantFor(villager));

        // Stale reply for openToken 1 / req1 must be rejected.
        assertFalse(TownsteadSpecialActionsClient.acceptInternal(
                new TownsteadSpecialActionsS2C(epoch, OVERWORLD, villager, 10, req1, 2L, 1L, 30,
                        InteractionPolicy.Route.GENERIC, GENERIC_FLAGS, null),
                conn, OVERWORLD, null));
        assertFalse(TownsteadSpecialActionsClient.genericGranted(villager));

        // Reply for openToken 2 / req2 succeeds.
        assertTrue(TownsteadSpecialActionsClient.acceptInternal(
                new TownsteadSpecialActionsS2C(epoch, OVERWORLD, villager, 10, req2, 3L, 1L, 30,
                        InteractionPolicy.Route.GENERIC, GENERIC_FLAGS, null),
                conn, OVERWORLD, null));
        assertTrue(TownsteadSpecialActionsClient.genericGranted(villager));
    }

    @Test
    void unsolicitedRevocationRev12PermanentlyBlocksDelayedGenericReplyRev11() {
        TownsteadSpecialActionsClient.configureForTest(Boolean.TRUE, true, 200L);
        Object conn = new Object();
        UUID villager = UUID.randomUUID();
        long epoch = 999L;

        // Query sent (reply rev 11 will be delayed on the wire).
        long req1 = TownsteadSpecialActionsClient.queryInternal(conn, OVERWORLD, 5L, villager, 21, true, false);
        assertTrue(TownsteadSpecialActionsClient.isQueryPending(villager));

        // Unsolicited revocation rev 12 arrives BEFORE delayed reply rev 11.
        assertTrue(TownsteadSpecialActionsClient.acceptInternal(
                new TownsteadSpecialActionsS2C(epoch, OVERWORLD, villager, 21, 0L, 12L, 2L, 30,
                        InteractionPolicy.Route.NATIVE, 0, null),
                conn, OVERWORLD, null));
        assertEquals(12L, TownsteadSpecialActionsClient.highWaterRevision());
        assertFalse(TownsteadSpecialActionsClient.genericGranted(villager));

        // Delayed generic reply rev 11 arrives late -> MUST be permanently rejected!
        assertFalse(TownsteadSpecialActionsClient.acceptInternal(
                new TownsteadSpecialActionsS2C(epoch, OVERWORLD, villager, 21, req1, 11L, 1L, 30,
                        InteractionPolicy.Route.GENERIC, GENERIC_FLAGS, null),
                conn, OVERWORLD, null));
        assertFalse(TownsteadSpecialActionsClient.genericGranted(villager));
    }

    @Test
    void unsolicitedPacketCanNeverGrantAndRejectsWrongWorldRuntimeOrSession() {
        TownsteadSpecialActionsClient.configureForTest(Boolean.TRUE, true, 50L);
        Object conn = new Object();
        UUID villager = UUID.randomUUID();
        UUID sessionA = UUID.randomUUID();
        UUID sessionB = UUID.randomUUID();
        long epoch = 55L;

        // Unsolicited generic packet MUST NEVER grant.
        assertFalse(TownsteadSpecialActionsClient.acceptInternal(
                new TownsteadSpecialActionsS2C(epoch, OVERWORLD, villager, 15, 0L, 5L, 1L, 30,
                        InteractionPolicy.Route.GENERIC, GENERIC_FLAGS, sessionA),
                conn, OVERWORLD, sessionA));
        assertFalse(TownsteadSpecialActionsClient.genericGranted(villager));

        // Establish valid grant for sessionA / runtimeId 15.
        long req = TownsteadSpecialActionsClient.queryInternal(conn, OVERWORLD, 1L, villager, 15, true, false);
        assertTrue(TownsteadSpecialActionsClient.acceptInternal(
                new TownsteadSpecialActionsS2C(epoch, OVERWORLD, villager, 15, req, 6L, 1L, 30,
                        InteractionPolicy.Route.GENERIC, GENERIC_FLAGS, sessionA),
                conn, OVERWORLD, sessionA));
        assertNotNull(TownsteadSpecialActionsClient.grantFor(villager));

        // Wrong dimension, wrong runtimeId, wrong session, and stale revision revocations are ignored.
        assertFalse(TownsteadSpecialActionsClient.acceptInternal(
                new TownsteadSpecialActionsS2C(epoch, NETHER, villager, 15, 0L, 7L, 1L, 30,
                        InteractionPolicy.Route.NATIVE, 0, sessionA),
                conn, OVERWORLD, sessionA));
        assertFalse(TownsteadSpecialActionsClient.acceptInternal(
                new TownsteadSpecialActionsS2C(epoch, OVERWORLD, villager, 99, 0L, 7L, 1L, 30,
                        InteractionPolicy.Route.NATIVE, 0, sessionA),
                conn, OVERWORLD, sessionA));
        assertFalse(TownsteadSpecialActionsClient.acceptInternal(
                new TownsteadSpecialActionsS2C(epoch, OVERWORLD, villager, 15, 0L, 7L, 1L, 30,
                        InteractionPolicy.Route.NATIVE, 0, sessionB),
                conn, OVERWORLD, sessionA));
        assertFalse(TownsteadSpecialActionsClient.acceptInternal(
                new TownsteadSpecialActionsS2C(epoch, OVERWORLD, villager, 15, 0L, 6L, 1L, 30,
                        InteractionPolicy.Route.NATIVE, 0, sessionA),
                conn, OVERWORLD, sessionA));
        assertTrue(TownsteadSpecialActionsClient.genericGranted(villager),
                "Mismatched/stale revocations must not clear the live grant");

        // Exact matching newer revocation clears cleanly.
        assertTrue(TownsteadSpecialActionsClient.acceptInternal(
                new TownsteadSpecialActionsS2C(epoch, OVERWORLD, villager, 15, 0L, 8L, 2L, 30,
                        InteractionPolicy.Route.NATIVE, 0, sessionA),
                conn, OVERWORLD, sessionA));
        assertFalse(TownsteadSpecialActionsClient.genericGranted(villager));
    }

    @Test
    void rapidSwitchAndSlowLinkRenewalAndConnectionChangeWorkDeterministically() {
        TownsteadSpecialActionsClient.configureForTest(Boolean.TRUE, true, 10L);
        Object conn1 = new Object();
        Object conn2 = new Object();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        long epoch = 300L;

        // Open A -> open B -> reopen A: only latest A openToken accepts.
        long reqA1 = TownsteadSpecialActionsClient.queryInternal(conn1, OVERWORLD, 1L, a, 1, true, false);
        long reqB1 = TownsteadSpecialActionsClient.queryInternal(conn1, OVERWORLD, 2L, b, 2, true, false);
        long reqA2 = TownsteadSpecialActionsClient.queryInternal(conn1, OVERWORLD, 3L, a, 1, true, false);

        assertFalse(TownsteadSpecialActionsClient.acceptInternal(
                new TownsteadSpecialActionsS2C(epoch, OVERWORLD, a, 1, reqA1, 1L, 1L, 30,
                        InteractionPolicy.Route.GENERIC, GENERIC_FLAGS, null),
                conn1, OVERWORLD, null));
        assertFalse(TownsteadSpecialActionsClient.acceptInternal(
                new TownsteadSpecialActionsS2C(epoch, OVERWORLD, b, 2, reqB1, 2L, 1L, 30,
                        InteractionPolicy.Route.GENERIC, GENERIC_FLAGS, null),
                conn1, OVERWORLD, null));

        // Slow link: renewal retry queued while first reqA2 is still in flight; first delayed reply still resolves.
        TownsteadSpecialActionsClient.advanceTickForTest(25L);
        long reqA2Retry = TownsteadSpecialActionsClient.queryInternal(conn1, OVERWORLD, 3L, a, 1, false, false);
        assertEquals(2, TownsteadSpecialActionsClient.pendingCountForTest());
        assertTrue(TownsteadSpecialActionsClient.acceptInternal(
                new TownsteadSpecialActionsS2C(epoch, OVERWORLD, a, 1, reqA2, 3L, 1L, 30,
                        InteractionPolicy.Route.GENERIC, GENERIC_FLAGS, null),
                conn1, OVERWORLD, null));
        assertTrue(TownsteadSpecialActionsClient.genericGranted(a));
        assertEquals(1, TownsteadSpecialActionsClient.pendingCountForTest(),
                "Newer retry stays matchable until its own reply or pruning");

        // Newer retry reply updates revision cleanly.
        assertTrue(TownsteadSpecialActionsClient.acceptInternal(
                new TownsteadSpecialActionsS2C(epoch, OVERWORLD, a, 1, reqA2Retry, 4L, 1L, 30,
                        InteractionPolicy.Route.GENERIC, GENERIC_FLAGS, null),
                conn1, OVERWORLD, null));
        assertEquals(4L, TownsteadSpecialActionsClient.grantFor(a).revision());

        // Switching connection wipes prior grant and epoch completely.
        TownsteadSpecialActionsClient.queryInternal(conn2, OVERWORLD, 4L, a, 1, true, false);
        assertNull(TownsteadSpecialActionsClient.grantFor(a));
        assertEquals(0L, TownsteadSpecialActionsClient.highWaterRevision());
    }
}
