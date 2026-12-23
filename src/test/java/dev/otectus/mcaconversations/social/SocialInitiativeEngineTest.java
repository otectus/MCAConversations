package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.social.initiative.SocialInitiativeEngine;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SocialInitiativeEngineTest {

    @BeforeEach
    @AfterEach
    void clean() {
        SocialInitiativeEngine.reset();
    }

    @Test
    void blocksCombatPanicResentmentAndRespectsNoPenaltyDeclineCooldown() {
        UUID villager = UUID.randomUUID();
        UUID player = UUID.randomUUID();

        // Combat / busy player -> suppressed
        assertTrue(SocialInitiativeEngine.evaluatePure(
                villager, player, 0.8F, "contentment", false, false, 0.0F, 3L,
                false, 1000L, 1L).isEmpty());

        // Panicking or grieving -> suppressed
        assertTrue(SocialInitiativeEngine.evaluatePure(
                villager, player, 0.8F, "fear", true, false, 0.0F, 3L,
                true, 1000L, 1L).isEmpty());
        assertTrue(SocialInitiativeEngine.evaluatePure(
                villager, player, 0.8F, "grief", false, true, 0.0F, 3L,
                true, 1000L, 1L).isEmpty());

        // Long absence triggers welcome back opportunity when calm and safe
        Optional<SocialInitiativeEngine.InitiativeOpportunity> welcome = SocialInitiativeEngine.evaluatePure(
                villager, player, 0.6F, "contentment", false, false, 0.0F, 20L,
                true, 1000L, 1L);
        assertTrue(welcome.isPresent());
        assertEquals(SocialInitiativeEngine.InitiativeReason.WELCOME_BACK_ABSENCE, welcome.get().reason());

        // Declining puts a polite cooldown on subsequent attempts without throwing or mutating hostility
        SocialInitiativeEngine.recordDecision(villager, player,
                SocialInitiativeEngine.PlayerDecision.DECLINE, 1000L, 1L);
        assertTrue(SocialInitiativeEngine.evaluatePure(
                villager, player, 0.8F, "contentment", false, false, 0.0F, 20L,
                true, 2000L, 1L).isEmpty());
    }

    @Test
    void consumePendingOfferRequiresLiveServerOfferAndPreventsReplay() {
        UUID villager = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        UUID forgedVillager = UUID.randomUUID();

        // Forged client response without a server-issued offer is rejected without mutating cooldowns.
        assertFalse(SocialInitiativeEngine.consumePendingOfferAndRecordDecision(
                forgedVillager, player, SocialInitiativeEngine.PlayerDecision.DECLINE, 1000L, 1L));
        assertTrue(SocialInitiativeEngine.evaluatePure(
                villager, player, 0.8F, "contentment", false, false, 0.0F, 20L,
                true, 1000L, 1L).isPresent());

        // Live server offer is consumed exactly once; immediate replay fails.
        assertTrue(SocialInitiativeEngine.consumePendingOfferAndRecordDecision(
                villager, player, SocialInitiativeEngine.PlayerDecision.DECLINE, 1010L, 1L));
        assertFalse(SocialInitiativeEngine.consumePendingOfferAndRecordDecision(
                villager, player, SocialInitiativeEngine.PlayerDecision.ACCEPT, 1011L, 1L));

        // Expired pending offers are rejected.
        UUID secondVillager = UUID.randomUUID();
        SocialInitiativeEngine.registerPendingOffer(secondVillager, player, 1000L);
        assertFalse(SocialInitiativeEngine.consumePendingOfferAndRecordDecision(
                secondVillager, player, SocialInitiativeEngine.PlayerDecision.ACCEPT,
                1000L + SocialInitiativeEngine.PENDING_OFFER_TTL_TICKS + 1L, 1L));
    }

    @Test
    void perPlayerStateIsolationPreventsCrossPlayerEviction() {
        UUID victimPlayer = UUID.randomUUID();
        UUID victimVillager = UUID.randomUUID();
        UUID spammerPlayer = UUID.randomUUID();

        // Victim declines villager -> blocked until tick 7000.
        SocialInitiativeEngine.recordDecision(victimVillager, victimPlayer,
                SocialInitiativeEngine.PlayerDecision.DECLINE, 1000L, 1L);

        // Spammer records hundreds of villager decisions -> bounded strictly to spammer's own bucket.
        for (int i = 0; i < 300; i++) {
            SocialInitiativeEngine.recordDecision(UUID.randomUUID(), spammerPlayer,
                    SocialInitiativeEngine.PlayerDecision.DECLINE, 1000L + i, 1L);
        }

        // Victim's cooldown must remain intact!
        assertTrue(SocialInitiativeEngine.evaluatePure(
                victimVillager, victimPlayer, 0.9F, "contentment", false, false, 0.0F, 20L,
                true, 2000L, 1L).isEmpty(),
                "Another player's decisions must never evict victimPlayer's initiative cooldown");
    }
}
