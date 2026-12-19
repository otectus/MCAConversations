package dev.otectus.mcaconversations.compat.policy;

import dev.otectus.mcaconversations.compat.TownsteadCompat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;

class EffectGuardTest {

    @AfterEach
    void reset() {
        TownsteadCompat.resetForTest();
    }

    @Test
    void withoutPersonasNoEffectIsEverWithheld() {
        TownsteadCompat.setInstallationForTest(TownsteadCompat.Installation.LEGACY);
        assertFalse(EffectGuard.withheld(null, null));
        TownsteadCompat.setInstallationForTest(TownsteadCompat.Installation.ABSENT);
        assertFalse(EffectGuard.withheld(null, null));
    }
}
