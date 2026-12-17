package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.McaConversationsConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeartsteadProviderPolicyTest {

    @Test
    void autoPolicyGivesTownsteadPhysiologicalNeedsAndHeartsteadSocialNeedsWhenBothPresent() {
        HeartsteadProviderPolicy.NeedsAuthority needs = HeartsteadProviderPolicy.resolveNeedsAuthority(
                McaConversationsConfig.HeartsteadTownsteadPolicy.AUTO,
                true, true, true);
        assertEquals(HeartsteadProviderPolicy.NeedsAuthority.TOWNSTEAD_PRIMARY_HEARTSTEAD_SOCIAL, needs);
        assertTrue(HeartsteadProviderPolicy.heartsteadOwnsSocialFunComfort(needs));
        assertFalse(HeartsteadProviderPolicy.heartsteadOwnsHungerAndEnergy(needs));

        HeartsteadProviderPolicy.ScheduleAuthority sched = HeartsteadProviderPolicy.resolveScheduleAuthority(
                McaConversationsConfig.HeartsteadTownsteadPolicy.AUTO, true, true);
        assertEquals(HeartsteadProviderPolicy.ScheduleAuthority.TOWNSTEAD_SLOT_HEARTSTEAD_ACTIVITY, sched);
    }

    @Test
    void prefersSingleOrSeparateProvidersAccordingToConfig() {
        HeartsteadProviderPolicy.NeedsAuthority heartsteadOnly = HeartsteadProviderPolicy.resolveNeedsAuthority(
                McaConversationsConfig.HeartsteadTownsteadPolicy.AUTO, false, true, false);
        assertEquals(HeartsteadProviderPolicy.NeedsAuthority.HEARTSTEAD_ONLY, heartsteadOnly);
        assertTrue(HeartsteadProviderPolicy.heartsteadOwnsHungerAndEnergy(heartsteadOnly));

        HeartsteadProviderPolicy.NeedsAuthority townsteadOnly = HeartsteadProviderPolicy.resolveNeedsAuthority(
                McaConversationsConfig.HeartsteadTownsteadPolicy.PREFER_TOWNSTEAD, true, true, true);
        assertEquals(HeartsteadProviderPolicy.NeedsAuthority.TOWNSTEAD_ONLY, townsteadOnly);
        assertFalse(HeartsteadProviderPolicy.heartsteadOwnsSocialFunComfort(townsteadOnly));

        HeartsteadProviderPolicy.NeedsAuthority separate = HeartsteadProviderPolicy.resolveNeedsAuthority(
                McaConversationsConfig.HeartsteadTownsteadPolicy.SEPARATE, true, true, true);
        assertEquals(HeartsteadProviderPolicy.NeedsAuthority.SEPARATE, separate);
        assertTrue(HeartsteadProviderPolicy.heartsteadOwnsHungerAndEnergy(separate));
        assertTrue(HeartsteadProviderPolicy.heartsteadOwnsSocialFunComfort(separate));
    }
}
