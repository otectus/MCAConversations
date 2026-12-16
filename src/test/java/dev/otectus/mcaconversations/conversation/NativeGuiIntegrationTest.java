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
}
