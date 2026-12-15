package dev.otectus.mcaconversations.compat.mobcompat;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MobCompatQueryTest {

    private static final Optional<MobCompatProfile> KOBOLD_PIRATE = Optional.of(new MobCompatProfile(
            MobCompatSpecies.KOBOLD, MobCompatSubRole.KOBOLD_PIRATE,
            "mcamobcompat:kobolds", "kobolds:kobold_pirate",
            "neutral", "active", false, false, false));

    private static final Optional<MobCompatProfile> WANDERING_TRADER = Optional.of(new MobCompatProfile(
            MobCompatSpecies.WANDERING_TRADER, MobCompatSubRole.WANDERING_TRADER,
            "mcamobcompat:wandering_traders", "minecraft:wandering_trader",
            "friendly", "active", false, true, false));

    @Test
    void evaluatesBooleanStringAndCompoundQueries() {
        MobCompatQuery anyPresent = MobCompatQuery.fromJson(JsonParser.parseString("true"));
        assertTrue(anyPresent.matches(KOBOLD_PIRATE));
        assertFalse(anyPresent.matches(Optional.empty()));

        MobCompatQuery notPresent = MobCompatQuery.fromJson(JsonParser.parseString("false"));
        assertTrue(notPresent.matches(Optional.empty()));
        assertFalse(notPresent.matches(KOBOLD_PIRATE));

        MobCompatQuery speciesString = MobCompatQuery.fromJson(JsonParser.parseString("\"kobold\""));
        assertTrue(speciesString.matches(KOBOLD_PIRATE));
        assertFalse(speciesString.matches(WANDERING_TRADER));

        MobCompatQuery compound = MobCompatQuery.fromJson(JsonParser.parseString("""
                {"species":["kobold","dwarf"],"subrole":"kobold_pirate","subterranean":true,"standing":"neutral"}
                """));
        assertTrue(compound.matches(KOBOLD_PIRATE));
        assertFalse(compound.matches(WANDERING_TRADER));

        MobCompatQuery traderQuery = MobCompatQuery.fromJson(JsonParser.parseString("""
                {"native_trader":true,"hostile_role":false,"aquatic":false}
                """));
        assertTrue(traderQuery.matches(WANDERING_TRADER));
        assertFalse(traderQuery.matches(KOBOLD_PIRATE));

        MobCompatQuery negated = MobCompatQuery.fromJson(JsonParser.parseString("""
                {"species":"kobold","not":true}
                """));
        assertFalse(negated.matches(KOBOLD_PIRATE));
        assertTrue(negated.matches(WANDERING_TRADER));
        assertTrue(negated.matches(Optional.empty()));
    }

    @Test
    void rejectsUnknownSpeciesOrSubRoleTokens() {
        assertThrows(IllegalArgumentException.class,
                () -> MobCompatQuery.fromJson(JsonParser.parseString("\"dragon\"")));
        assertThrows(IllegalArgumentException.class,
                () -> MobCompatQuery.fromJson(JsonParser.parseString("{\"subrole\":\"invalid_role\"}")));
    }

    @Test
    void evaluatesSurrenderStageCauseBetrayalsAndRedemptionQueries() {
        MobCompatProfile pillagerSurrendered = new MobCompatProfile(
                MobCompatSpecies.ILLAGER, MobCompatSubRole.PILLAGER,
                "mcamobcompat:illagers", "minecraft:pillager",
                "hostile", "active", true, false, false,
                "surrendered", "melee_disarm", "melee_disarm", 1, false,
                "", "", Optional.empty(), Optional.empty(), Optional.empty());
        MobCompatProfile pillagerRedeemed = new MobCompatProfile(
                MobCompatSpecies.ILLAGER, MobCompatSubRole.PILLAGER,
                "mcamobcompat:illagers", "minecraft:pillager",
                "resident", "released", false, false, false,
                "none", "", "melee_disarm", 0, true,
                "mcamobcompat:illagers", "minecraft:pillager",
                Optional.empty(), Optional.empty(), Optional.empty());

        MobCompatQuery qSurrendered = MobCompatQuery.fromJson(JsonParser.parseString("""
                {"surrender_stage":"surrendered","surrender_cause":"melee_disarm","min_betrayals":1,"redeemed":false}
                """));
        assertTrue(qSurrendered.matches(Optional.of(pillagerSurrendered)));
        assertFalse(qSurrendered.matches(Optional.of(pillagerRedeemed)));

        MobCompatQuery qRedeemed = MobCompatQuery.fromJson(JsonParser.parseString("""
                {"redeemed":true,"ever_surrendered":true,"max_betrayals":0}
                """));
        assertTrue(qRedeemed.matches(Optional.of(pillagerRedeemed)));
        assertFalse(qRedeemed.matches(Optional.of(pillagerSurrendered)));
    }
}
