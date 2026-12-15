package dev.otectus.mcaconversations.compat.mobcompat;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MobCompatMannerismsTest {

    private static final MobCompatProfile RIBBIT = new MobCompatProfile(
            MobCompatSpecies.RIBBIT, MobCompatSubRole.RIBBIT_GARDENER,
            "mcamobcompat:ribbits", "ribbits:ribbit",
            "friendly", "active", false, false, false);

    private static final MobCompatProfile SEA_DWELLER = new MobCompatProfile(
            MobCompatSpecies.SEA_DWELLER, MobCompatSubRole.MERMORPH_CORAL,
            "mcamobcompat:sea_dwellers", "seadwellers:mermorph_coral_orange",
            "friendly", "active", false, false, false);

    private static final Function<String, Integer> FIXED_POOLS = key -> 4;

    private static long findTriggeringSeed(MobCompatProfile profile, boolean solemn) {
        Component line = Component.translatable("dialogue.conversations.day.good/1");
        for (long s = 1; s < 1000; s++) {
            Component res = MobCompatMannerisms.apply(line, profile, "conversations.day.good",
                    solemn, s, FIXED_POOLS);
            if (res != line) {
                return s;
            }
        }
        throw new AssertionError("No triggering seed found");
    }

    @Test
    void selectsCasualOrGuardedRegisterRespectingSolemnDefault() {
        Component base = Component.translatable("dialogue.conversations.day.good/1");

        long casualSeed = findTriggeringSeed(RIBBIT, false);
        Component wrappedCasual = MobCompatMannerisms.apply(
                base, RIBBIT, "conversations.day.good", false, casualSeed, FIXED_POOLS);
        TranslatableContents casualTc = (TranslatableContents) wrappedCasual.getContents();
        assertTrue(casualTc.getKey().startsWith("mcaconversations.mannerism.ribbit.casual/"),
                "Got: " + casualTc.getKey());
        assertSame(base, casualTc.getArgs()[0]);

        long guardedSeed = findTriggeringSeed(RIBBIT, true);
        Component wrappedGuarded = MobCompatMannerisms.apply(
                base, RIBBIT, "conversations.day.good", true, guardedSeed, FIXED_POOLS);
        TranslatableContents guardedTc = (TranslatableContents) wrappedGuarded.getContents();
        assertTrue(guardedTc.getKey().startsWith("mcaconversations.mannerism.ribbit.guarded/"));

        long seaSeed = findTriggeringSeed(SEA_DWELLER, false);
        Component wrappedSea = MobCompatMannerisms.apply(
                base, SEA_DWELLER, "conversations.day.good", false, seaSeed, FIXED_POOLS);
        TranslatableContents seaTc = (TranslatableContents) wrappedSea.getContents();
        assertTrue(seaTc.getKey().startsWith("mcaconversations.mannerism.sea_dweller.guarded/"),
                "Solemn species should default to guarded register");
    }

    @Test
    void skipsSpeciesVoicedToddlerBabbleAndLiteralLines() {
        long seed = findTriggeringSeed(RIBBIT, false);
        Component speciesLine = Component.translatable("dialogue.chatmode.mobcompat.ribbit.hail.stranger/1");
        assertSame(speciesLine, MobCompatMannerisms.apply(
                speciesLine, RIBBIT, "chatmode.mobcompat.ribbit.hail.stranger", false, seed, FIXED_POOLS));

        Component toddlerLine = Component.translatable("dialogue.chatmode.attentive.toddler/1");
        assertSame(toddlerLine, MobCompatMannerisms.apply(
                toddlerLine, RIBBIT, "chatmode.attentive.toddler", false, seed, FIXED_POOLS));

        Component babble = Component.translatable("dialogue.chatmode.babble/1");
        assertSame(babble, MobCompatMannerisms.apply(
                babble, RIBBIT, "chatmode.babble", false, seed, FIXED_POOLS));

        Component literal = Component.literal("Plain text");
        assertSame(literal, MobCompatMannerisms.apply(
                literal, RIBBIT, "custom", false, seed, FIXED_POOLS));

        Component zeroPool = MobCompatMannerisms.apply(
                Component.translatable("dialogue.conversations.day.good/1"),
                RIBBIT, "conversations.day.good", false, seed, k -> 0);
        assertEquals("dialogue.conversations.day.good/1",
                ((TranslatableContents) zeroPool.getContents()).getKey());
    }
}
