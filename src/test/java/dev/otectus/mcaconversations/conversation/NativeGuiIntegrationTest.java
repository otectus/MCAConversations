package dev.otectus.mcaconversations.conversation;

import dev.otectus.mcaconversations.client.dialogue.UtteranceAgreement;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NativeGuiIntegrationTest {

    @Test
    void normalizeCommandStripsPrefixTrimsAndLowercases() {
        assertEquals("", NativeGuiIntegration.normalizeCommand(null));
        assertEquals("", NativeGuiIntegration.normalizeCommand("   "));
        assertEquals("trade", NativeGuiIntegration.normalizeCommand("  gui.button.TRADE  "));
        assertEquals("follow", NativeGuiIntegration.normalizeCommand("gui.button.follow"));
        assertEquals("armor", NativeGuiIntegration.normalizeCommand("Armor"));
    }

    @Test
    void screenExitingCommandsAllowCloseWhileInGuiActionsStayOpen() {
        assertFalse(NativeGuiIntegration.shouldStayOpenForCommand(null));
        assertFalse(NativeGuiIntegration.shouldStayOpenForCommand("  "));
        assertFalse(NativeGuiIntegration.shouldStayOpenForCommand("trade"));
        assertFalse(NativeGuiIntegration.shouldStayOpenForCommand("gui.button.trade"));
        assertFalse(NativeGuiIntegration.shouldStayOpenForCommand("inventory"));
        assertFalse(NativeGuiIntegration.shouldStayOpenForCommand("gui.button.inventory"));
        assertFalse(NativeGuiIntegration.shouldStayOpenForCommand("pick_up"));
        assertFalse(NativeGuiIntegration.shouldStayOpenForCommand("gui.button.pick_up"));
        assertFalse(NativeGuiIntegration.shouldStayOpenForCommand("mcamobcompat_other"));
        assertFalse(NativeGuiIntegration.shouldStayOpenForCommand("gui.button.mcamobcompat_other"));

        assertTrue(NativeGuiIntegration.shouldStayOpenForCommand("follow"));
        assertTrue(NativeGuiIntegration.shouldStayOpenForCommand("stay"));
        assertTrue(NativeGuiIntegration.shouldStayOpenForCommand("gui.button.armor"));
        assertTrue(NativeGuiIntegration.shouldStayOpenForCommand("hire"));
        assertTrue(NativeGuiIntegration.shouldStayOpenForCommand("adopt"));
        assertTrue(NativeGuiIntegration.shouldStayOpenForCommand("divorce"));
        assertTrue(NativeGuiIntegration.shouldStayOpenForCommand("procreate"));
        assertTrue(NativeGuiIntegration.shouldStayOpenForCommand("chores"));
    }

    /**
     * MCA holds a villager in place for as long as somebody is interacting with them, so "go home"
     * said into a window that stays open is an order that never happens.
     */
    @Test
    void goHomeEndsTheConversationSoTheVillagerCanLeave() {
        assertTrue(NativeGuiIntegration.isDepartingCommand("gohome"));
        assertTrue(NativeGuiIntegration.isDepartingCommand("gui.button.goHome"));
        assertFalse(NativeGuiIntegration.shouldStayOpenForCommand("gui.button.gohome"));

        assertFalse(NativeGuiIntegration.isDepartingCommand(null));
        assertFalse(NativeGuiIntegration.isDepartingCommand("sethome"));
        assertTrue(NativeGuiIntegration.shouldStayOpenForCommand("sethome"));
        assertTrue(NativeGuiIntegration.shouldStayOpenForCommand("setworkplace"));
    }

    @Test
    void stayScopeSuppressesMatchingPairRestoresNestedScopeAndCleansUpOnException() {
        UUID playerA = UUID.randomUUID();
        UUID villagerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        UUID villagerB = UUID.randomUUID();

        assertFalse(NativeGuiIntegration.trySuppress(playerA, villagerA));
        assertFalse(NativeGuiIntegration.GuiStayScope.NOOP.suppressedClose());
        NativeGuiIntegration.GuiStayScope.NOOP.close();
        assertFalse(NativeGuiIntegration.trySuppress(playerA, villagerA));

        try (NativeGuiIntegration.GuiStayScope outer = NativeGuiIntegration.openScope(playerA, villagerA, true)) {
            assertFalse(outer.suppressedClose());
            assertTrue(outer.returnToMainOnClose());
            assertFalse(NativeGuiIntegration.trySuppress(playerB, villagerA));
            assertFalse(NativeGuiIntegration.trySuppress(playerA, villagerB));

            try (NativeGuiIntegration.GuiStayScope inner = NativeGuiIntegration.openScope(playerA, villagerA, false)) {
                assertFalse(inner.returnToMainOnClose());
                assertTrue(NativeGuiIntegration.trySuppress(playerA, villagerA));
                assertTrue(inner.suppressedClose());
                assertFalse(outer.suppressedClose());
            }

            // Outer scope remains active after inner closes
            assertTrue(NativeGuiIntegration.trySuppress(playerA, villagerA));
            assertTrue(outer.suppressedClose());

            assertThrows(IllegalStateException.class, () -> {
                try (NativeGuiIntegration.GuiStayScope failing = NativeGuiIntegration.openScope(playerB, villagerB, false)) {
                    assertTrue(NativeGuiIntegration.trySuppress(playerB, villagerB));
                    assertTrue(failing.suppressedClose());
                    throw new IllegalStateException("boom");
                }
            });
            assertFalse(NativeGuiIntegration.trySuppress(playerB, villagerB));
        }

        assertFalse(NativeGuiIntegration.trySuppress(playerA, villagerA));
    }

    @Test
    void sideReplyScopeTracksNestedDepthAndUnwindsSafely() throws Exception {
        assertFalse(NativeGuiIntegration.isSendingSideReply());

        try (AutoCloseable outer = NativeGuiIntegration.openSideReplyScope()) {
            assertTrue(NativeGuiIntegration.isSendingSideReply());
            assertThrows(IllegalStateException.class, () -> {
                try (AutoCloseable inner = NativeGuiIntegration.openSideReplyScope()) {
                    assertTrue(NativeGuiIntegration.isSendingSideReply());
                    throw new IllegalStateException("boom");
                }
            });
            assertTrue(NativeGuiIntegration.isSendingSideReply());
        }

        assertFalse(NativeGuiIntegration.isSendingSideReply());
    }

    @Test
    void untaggedSideReplyNeverWedgesActiveOfferIntoSuperseded() {
        UUID discussion = UUID.randomUUID();
        UtteranceAgreement.Displayed taggedOffer = new UtteranceAgreement.Displayed(discussion, 3L, true);
        assertEquals(
                UtteranceAgreement.Verdict.ACTIONABLE,
                UtteranceAgreement.decide(3L, discussion, taggedOffer, 0L, UtteranceAgreement.GRACE_TICKS)
        );
        assertEquals(
                UtteranceAgreement.Verdict.ACTIONABLE,
                UtteranceAgreement.decide(3L, discussion, UtteranceAgreement.Displayed.untagged(), 0L,
                        UtteranceAgreement.GRACE_TICKS)
        );
    }

    @Test
    void c06FailureBeforeDispatchFallsThroughWhilePostEntryAndPostProcessingNeverReplayEffects() {
        UUID playerId = UUID.randomUUID();
        UUID villagerId = UUID.randomUUID();

        // 1. Pre-dispatch unavailability -> NOT_DISPATCHED (caller may fall through), no effects, scopes closed.
        int[] creditCalls = {0};
        int[] recoveryCalls = {0};
        var preFail = NativeGuiIntegration.executeGuardedNativeSubmission(
                playerId, villagerId,
                () -> dev.otectus.mcaconversations.compat.mca.McaHandles.DispatchResult.NOT_DISPATCHED,
                () -> creditCalls[0]++,
                () -> {},
                () -> recoveryCalls[0]++,
                "main", "chat");
        assertEquals(dev.otectus.mcaconversations.compat.mca.McaHandles.DispatchResult.NOT_DISPATCHED, preFail);
        assertFalse(preFail.enteredMca());
        assertEquals(0, creditCalls[0]);
        assertEquals(0, recoveryCalls[0]);
        assertFalse(NativeGuiIntegration.hasActiveStayScopeForTest());

        // 2. Failure after counted MCA effect -> FAILED_AFTER_ENTRY (caller MUST cancel; never replay!), scopes closed.
        int[] effectCount = {0};
        var postEntryFail = NativeGuiIntegration.executeGuardedNativeSubmission(
                playerId, villagerId,
                () -> {
                    effectCount[0]++;
                    throw new IllegalStateException("MCA threw mid-action after granting hearts");
                },
                () -> creditCalls[0]++,
                () -> {},
                () -> recoveryCalls[0]++,
                "main", "joke");
        assertEquals(dev.otectus.mcaconversations.compat.mca.McaHandles.DispatchResult.FAILED_AFTER_ENTRY, postEntryFail);
        assertTrue(postEntryFail.enteredMca(), "Caller MUST cancel native fallthrough after post-entry failure");
        assertEquals(1, effectCount[0]);
        assertEquals(0, creditCalls[0], "Post-credit must not run on FAILED_AFTER_ENTRY");
        assertEquals(1, recoveryCalls[0], "Post-entry failure recovery must run once");
        assertFalse(NativeGuiIntegration.hasActiveStayScopeForTest());

        // 3. Failure in post-processing (credit + reopenMain) -> COMPLETED (caller cancels; effect runs once!), scopes closed.
        int[] postReopenCalls = {0};
        var postProcFail = NativeGuiIntegration.executeGuardedNativeSubmission(
                playerId, villagerId,
                () -> {
                    effectCount[0]++;
                    NativeGuiIntegration.trySuppress(playerId, villagerId);
                    return dev.otectus.mcaconversations.compat.mca.McaHandles.DispatchResult.COMPLETED;
                },
                () -> {
                    creditCalls[0]++;
                    throw new RuntimeException("credit boom");
                },
                () -> {
                    postReopenCalls[0]++;
                    throw new RuntimeException("reopen boom");
                },
                () -> recoveryCalls[0]++,
                "main", "greet");
        assertEquals(dev.otectus.mcaconversations.compat.mca.McaHandles.DispatchResult.COMPLETED, postProcFail);
        assertTrue(postProcFail.enteredMca());
        assertEquals(2, effectCount[0]);
        assertEquals(1, creditCalls[0]);
        assertEquals(1, postReopenCalls[0]);
        assertFalse(NativeGuiIntegration.hasActiveStayScopeForTest());

        // 4. Dialogue init pipeline distinguishes NOT_DISPATCHED vs FAILED_AFTER_ENTRY cleanly.
        assertEquals(dev.otectus.mcaconversations.compat.mca.McaHandles.DispatchResult.NOT_DISPATCHED,
                NativeGuiIntegration.executeGuardedDialogueInit(
                        playerId, villagerId,
                        () -> dev.otectus.mcaconversations.compat.mca.McaHandles.DispatchResult.NOT_DISPATCHED));
        var initBoom = NativeGuiIntegration.executeGuardedDialogueInit(
                playerId, villagerId,
                () -> { throw new RuntimeException("init boom after entry"); });
        assertEquals(dev.otectus.mcaconversations.compat.mca.McaHandles.DispatchResult.FAILED_AFTER_ENTRY, initBoom);
        assertTrue(initBoom.enteredMca());
        assertFalse(NativeGuiIntegration.hasActiveStayScopeForTest());
    }
}
