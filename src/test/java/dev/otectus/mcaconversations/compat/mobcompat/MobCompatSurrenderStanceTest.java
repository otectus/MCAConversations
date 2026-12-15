package dev.otectus.mcaconversations.compat.mobcompat;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MobCompatSurrenderStanceTest {

    private static MobCompatProfile profile(MobCompatSpecies species, MobCompatSubRole role) {
        return new MobCompatProfile(
                species, role, "mcamobcompat:" + species.id(), "minecraft:pillager",
                "hostile", "active", true, false, false,
                "surrendered", "low_health", "low_health", 0, false,
                "", "", Optional.empty(), Optional.empty(), Optional.empty());
    }

    @Test
    void postureReflectsPersonalityCauseHeartsAndPriorBetrayals() {
        MobCompatProfile pillager = profile(MobCompatSpecies.ILLAGER, MobCompatSubRole.PILLAGER);
        MobCompatProfile heavy = profile(MobCompatSpecies.ILLAGER, MobCompatSubRole.ILLAGER_HEAVY);
        MobCompatProfile witch = profile(MobCompatSpecies.WITCH, MobCompatSubRole.WITCH_SWAMP);

        assertEquals(MobCompatSurrenderStance.Posture.PLEADING,
                MobCompatSurrenderStance.choosePosture(pillager, "timid", "low_health", 0, 0));
        assertEquals(MobCompatSurrenderStance.Posture.DEFIANT,
                MobCompatSurrenderStance.choosePosture(heavy, "strong", "low_health", -5, 0));
        assertEquals(MobCompatSurrenderStance.Posture.BARGAINING,
                MobCompatSurrenderStance.choosePosture(witch, "odd", "melee_disarm", 0, 0));
        assertEquals(MobCompatSurrenderStance.Posture.REMORSEFUL,
                MobCompatSurrenderStance.choosePosture(pillager, "peaceful", "spawn_unarmed", 12, 0));
        assertEquals(MobCompatSurrenderStance.Posture.DEFIANT,
                MobCompatSurrenderStance.choosePosture(pillager, "strong", "melee_disarm", 10, 1),
                "prior betrayal overrides warm/disarm softness into defiance");
        assertEquals(MobCompatSurrenderStance.Posture.BARGAINING,
                MobCompatSurrenderStance.choosePosture(pillager, "timid", "retaliation_ended", 0, 1));
    }

    @Test
    void betrayalEscalatesFromShockedToFuriousOrColdResigned() {
        MobCompatProfile pillager = profile(MobCompatSpecies.ILLAGER, MobCompatSubRole.PILLAGER);
        MobCompatProfile witch = profile(MobCompatSpecies.WITCH, MobCompatSubRole.WITCH_SWAMP);

        assertEquals(MobCompatSurrenderStance.BetrayalReaction.SHOCKED,
                MobCompatSurrenderStance.chooseBetrayalReaction(pillager, "timid", 1, 15));
        assertEquals(MobCompatSurrenderStance.BetrayalReaction.FURIOUS,
                MobCompatSurrenderStance.chooseBetrayalReaction(pillager, "strong", 1, 0));
        assertEquals(MobCompatSurrenderStance.BetrayalReaction.COLD_RESIGNED,
                MobCompatSurrenderStance.chooseBetrayalReaction(witch, "odd", 2, 0));
    }

    @Test
    void redemptionToneReflectsPriorBetrayalsAndPersonality() {
        MobCompatProfile pillager = profile(MobCompatSpecies.ILLAGER, MobCompatSubRole.PILLAGER);

        assertEquals(MobCompatSurrenderStance.RedemptionTone.GRATEFUL,
                MobCompatSurrenderStance.chooseRedemptionTone(pillager, "friendly", "melee_disarm", 0, 10, true));
        assertEquals(MobCompatSurrenderStance.RedemptionTone.HUMBLE,
                MobCompatSurrenderStance.chooseRedemptionTone(pillager, "timid", "spawn_unarmed", 0, 8, false));
        assertEquals(MobCompatSurrenderStance.RedemptionTone.CAUTIOUS,
                MobCompatSurrenderStance.chooseRedemptionTone(pillager, "friendly", "melee_disarm", 1, 10, true));
        assertEquals(MobCompatSurrenderStance.RedemptionTone.GRUDGING,
                MobCompatSurrenderStance.chooseRedemptionTone(pillager, "friendly", "melee_disarm", 2, 20, true));
    }

    @Test
    void witnessStanceRespondsToEventKindAndPersonality() {
        MobCompatProfile pillager = profile(MobCompatSpecies.ILLAGER, MobCompatSubRole.PILLAGER);

        assertEquals(MobCompatSurrenderStance.WitnessStance.WELCOMING,
                MobCompatSurrenderStance.chooseWitnessStance("redeemed", "peaceful", pillager));
        assertEquals(MobCompatSurrenderStance.WitnessStance.SKEPTICAL,
                MobCompatSurrenderStance.chooseWitnessStance("redeemed", "cranky", pillager));
        assertEquals(MobCompatSurrenderStance.WitnessStance.ALARMED,
                MobCompatSurrenderStance.chooseWitnessStance("betrayal", "timid", pillager));
        assertEquals(MobCompatSurrenderStance.WitnessStance.DISAPPROVING,
                MobCompatSurrenderStance.chooseWitnessStance("betrayal", "strong", pillager));
    }

    @Test
    void phraseKeysUseDistinctSpeciesBuckets() {
        MobCompatProfile witch = new MobCompatProfile(
                MobCompatSpecies.WITCH, MobCompatSubRole.WITCH_SWAMP,
                "mcamobcompat:witch", "minecraft:witch",
                "hostile", "active", true, false, false,
                "surrendered", "low_health", "low_health", 0, false,
                "", "", Optional.of(UUID.randomUUID()), Optional.empty(), Optional.empty());
        assertTrue(MobCompatSurrenderStance.surrenderPhraseKey(
                MobCompatSurrenderStance.Posture.BARGAINING, witch)
                .endsWith(".surrender.bargaining.witch"));
        assertTrue(MobCompatSurrenderStance.redemptionPhraseKey(
                MobCompatSurrenderStance.RedemptionTone.GRATEFUL, witch)
                .endsWith(".redeemed.grateful.witch"));
    }
}
