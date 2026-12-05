package dev.otectus.mcaconversations.expression;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Limits are read freely and spent only by a dispatched expression. */
class ExpressionCooldownsTest {

    private static final ExpressionCooldowns.Limits LIMITS = new ExpressionCooldowns.Limits(40, 120, 600, 2, 1200);

    @Test
    void askingSpendsNothing() {
        ExpressionCooldowns cooldowns = new ExpressionCooldowns();
        UUID actor = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        for (int i = 0; i < 10; i++) {
            assertNull(cooldowns.refusal(actor, player, ExpressionTrigger.Group.AMBIENT, 100L, LIMITS));
        }
    }

    @Test
    void aDirectedGestureHoldsTheActorAndBlocksAnAmbientOneOnTop() {
        ExpressionCooldowns cooldowns = new ExpressionCooldowns();
        UUID actor = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        cooldowns.record(actor, player, ExpressionTrigger.Group.DIRECTED, -1, "mcaconversations:warm", 100L, LIMITS);
        assertNotNull(cooldowns.refusal(actor, player, ExpressionTrigger.Group.DIRECTED, 139L, LIMITS));
        assertNull(cooldowns.refusal(actor, player, ExpressionTrigger.Group.DIRECTED, 140L, LIMITS));
        assertNotNull(cooldowns.refusal(actor, player, ExpressionTrigger.Group.AMBIENT, 120L, LIMITS));
    }

    @Test
    void thePerPlayerAmbientBudgetIsSharedAcrossVillagers() {
        ExpressionCooldowns cooldowns = new ExpressionCooldowns();
        UUID player = UUID.randomUUID();
        cooldowns.record(UUID.randomUUID(), player, ExpressionTrigger.Group.AMBIENT, -1, null, 10L, LIMITS);
        cooldowns.record(UUID.randomUUID(), player, ExpressionTrigger.Group.AMBIENT, -1, null, 20L, LIMITS);
        assertEquals("player ambient budget",
                cooldowns.refusal(UUID.randomUUID(), player, ExpressionTrigger.Group.AMBIENT, 30L, LIMITS));
        assertNull(cooldowns.refusal(UUID.randomUUID(), player, ExpressionTrigger.Group.AMBIENT, 1300L, LIMITS));
    }

    @Test
    void anInvitationTowardTheSamePlayerWaitsItsInterval() {
        ExpressionCooldowns cooldowns = new ExpressionCooldowns();
        UUID actor = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        cooldowns.record(actor, player, ExpressionTrigger.Group.INVITATION, -1, null, 0L, LIMITS);
        assertNotNull(cooldowns.refusal(actor, player, ExpressionTrigger.Group.INVITATION, 599L,
                new ExpressionCooldowns.Limits(40, 120, 600, 99, 1200)));
    }

    @Test
    void onlyTheLastTwoProfilesAreRemembered() {
        ExpressionCooldowns cooldowns = new ExpressionCooldowns();
        UUID actor = UUID.randomUUID();
        for (String profile : List.of("a:1", "a:2", "a:3")) {
            cooldowns.record(actor, null, ExpressionTrigger.Group.DIRECTED, 0, profile, 0L, LIMITS);
        }
        assertEquals(List.of("a:2", "a:3"), cooldowns.recentProfiles(actor));
    }
}
