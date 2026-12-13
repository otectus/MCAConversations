package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.social.initiative.SocialInitiativeEngine;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
}
