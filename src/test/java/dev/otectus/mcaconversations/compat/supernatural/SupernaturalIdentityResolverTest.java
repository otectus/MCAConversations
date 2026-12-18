package dev.otectus.mcaconversations.compat.supernatural;

import dev.otectus.mcaconversations.compat.vampirism.VampirismSnapshot;
import dev.otectus.mcaconversations.compat.werewolves.WerewolvesSnapshot;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SupernaturalIdentityResolverTest {

    private static final VampirismSnapshot HUNTER_OK = new VampirismSnapshot(
            true, "hunter", "hunter", "basic_hunter",
            false, true, false, false, false,
            "none", "none", 0, 0, false,
            "none", "none", false);

    private static final VampirismSnapshot HUNTER_HOSTILE = new VampirismSnapshot(
            true, "hunter", "hunter", "basic_hunter",
            false, true, false, false, true,
            "vampire", "vampire", 3, 0, false,
            "none", "none", false);

    private static final VampirismSnapshot VAMPIRE_OK = new VampirismSnapshot(
            true, "vampire", "vampire", "basic_vampire",
            true, false, false, false, false,
            "vampire", "vampire", 2, 0, false,
            "vampire", "none", false);

    private static final VampirismSnapshot SERVICE_TRAINER = new VampirismSnapshot(
            true, "hunter", "hunter", "hunter_trainer",
            false, true, true, false, false,
            "hunter", "hunter", 2, 0, false,
            "none", "none", false);

    private static final WerewolvesSnapshot WOLF_HUMAN = new WerewolvesSnapshot(
            true, true, WerewolvesSnapshot.FORM_HUMAN, true, false, true,
            false, false, false, false, WerewolvesSnapshot.FORM_NONE, false, false);

    private static final WerewolvesSnapshot WOLF_BEAST = new WerewolvesSnapshot(
            true, true, WerewolvesSnapshot.FORM_BEAST, false, true, false,
            false, false, false, false, WerewolvesSnapshot.FORM_NONE, false, true);

    @Test
    void strictPrecedenceRespectsMcaMobCompatAndTownsteadCostumesFirst() {
        var mca = SupernaturalIdentityResolver.resolvePure(
                true, false, true, true, true, true, null,
                true, true, VAMPIRE_OK, WerewolvesSnapshot.ABSENT);
        assertEquals(SupernaturalIdentityResolver.Kind.MCA_VILLAGER, mca.kind());
        assertFalse(mca.canOpenNativeDialogue());
        assertTrue(mca.canUseChatMode());

        var mobCompat = SupernaturalIdentityResolver.resolvePure(
                true, false, true, false, true, true, null,
                true, true, HUNTER_OK, WerewolvesSnapshot.ABSENT);
        assertEquals(SupernaturalIdentityResolver.Kind.MOB_COMPAT_BACKED, mobCompat.kind());
        assertFalse(mobCompat.canOpenNativeDialogue());
        assertFalse(mobCompat.canUseChatMode());

        var costume = SupernaturalIdentityResolver.resolvePure(
                true, false, true, false, false, true, null,
                true, true, HUNTER_OK, WerewolvesSnapshot.ABSENT);
        assertEquals(SupernaturalIdentityResolver.Kind.TOWNSTEAD_WILD_COSTUME, costume.kind());
        assertFalse(costume.canOpenNativeDialogue());
        assertFalse(costume.canUseChatMode());
    }

    @Test
    void nativeServicesAndHostileMobsAndTransformedWerewolvesAreExcluded() {
        var trainer = SupernaturalIdentityResolver.resolvePure(
                true, false, true, false, false, false, null,
                true, true, SERVICE_TRAINER, WerewolvesSnapshot.ABSENT);
        assertEquals(SupernaturalIdentityResolver.Kind.NATIVE_SERVICE_NPC, trainer.kind());
        assertFalse(trainer.canOpenNativeDialogue());

        var hostileHunter = SupernaturalIdentityResolver.resolvePure(
                true, false, true, false, false, false, null,
                true, true, HUNTER_HOSTILE, WerewolvesSnapshot.ABSENT);
        assertEquals(SupernaturalIdentityResolver.Kind.HOSTILE_OR_INELIGIBLE, hostileHunter.kind());
        assertFalse(hostileHunter.canOpenNativeDialogue());

        var beastWolf = SupernaturalIdentityResolver.resolvePure(
                true, false, false, false, false, false, null,
                true, true, VampirismSnapshot.ABSENT, WOLF_BEAST);
        assertEquals(SupernaturalIdentityResolver.Kind.HOSTILE_OR_INELIGIBLE, beastWolf.kind());
        assertFalse(beastWolf.canOpenNativeDialogue());
        assertFalse(beastWolf.canUseChatMode());
    }

    @Test
    void eligibleNativeNpcsOpenOnlyWhenConfigPermits() {
        var hunter = SupernaturalIdentityResolver.resolvePure(
                true, false, true, false, false, false, null,
                true, true, HUNTER_OK, WerewolvesSnapshot.ABSENT);
        assertEquals(SupernaturalIdentityResolver.Kind.NATIVE_VAMPIRISM_HUNTER, hunter.kind());
        assertTrue(hunter.canOpenNativeDialogue());

        var vampire = SupernaturalIdentityResolver.resolvePure(
                true, false, true, false, false, false, null,
                true, true, VAMPIRE_OK, WerewolvesSnapshot.ABSENT);
        assertEquals(SupernaturalIdentityResolver.Kind.NATIVE_VAMPIRISM_VAMPIRE, vampire.kind());
        assertTrue(vampire.canOpenNativeDialogue());

        var humanWolf = SupernaturalIdentityResolver.resolvePure(
                true, false, true, false, false, false, null,
                true, true, VampirismSnapshot.ABSENT, WOLF_HUMAN);
        assertEquals(SupernaturalIdentityResolver.Kind.NATIVE_WEREWOLF_HUMAN, humanWolf.kind());
        assertTrue(humanWolf.canOpenNativeDialogue());

        var disabledWolf = SupernaturalIdentityResolver.resolvePure(
                true, false, true, false, false, false, null,
                true, false, VampirismSnapshot.ABSENT, WOLF_HUMAN);
        assertEquals(SupernaturalIdentityResolver.Kind.HOSTILE_OR_INELIGIBLE, disabledWolf.kind());
        assertFalse(disabledWolf.canOpenNativeDialogue());
    }
}
