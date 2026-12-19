package dev.otectus.mcaconversations.compat.policy;

import dev.otectus.mcaconversations.compat.TownsteadCompat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AudienceNamesTest {

    @AfterEach
    void reset() {
        TownsteadCompat.resetForTest();
        PersonaAccess.clear();
    }

    @Test
    void withoutPersonasTextPassesUnchanged() {
        TownsteadCompat.setInstallationForTest(TownsteadCompat.Installation.LEGACY);
        assertEquals(Optional.of("Ada Smith"), AudienceNames.forViewer(null, "Ada Smith"));
        assertEquals(Optional.of("Ada Smith"), AudienceNames.forAnyone(null, "Ada Smith"));
        assertEquals(CorrespondencePolicy.Verdict.ALLOW,
                CorrespondencePolicy.contact(null, UUID.randomUUID(), UUID.randomUUID()).verdict());
        assertTrue(CorrespondencePolicy.nameVisible(null, UUID.randomUUID()));
    }

    @Test
    void aModernInstallThatCannotMaskWithholdsTheTextInsteadOfLeakingIt() {
        TownsteadCompat.setInstallationForTest(TownsteadCompat.Installation.MODERN);
        assertEquals(Optional.empty(), AudienceNames.forAnyone(null, "Ada Smith"));
        assertEquals(Optional.empty(), AudienceNames.forViewer(null, "Ada Smith"));
    }

    @Test
    void aBrokenModernInstallIsTreatedAsHavingPersonas() {
        TownsteadCompat.setInstallationForTest(TownsteadCompat.Installation.BROKEN);
        assertTrue(PersonaAccess.modern());
        assertEquals(Optional.empty(), AudienceNames.forAnyone(null, "Ada Smith"));
        // Never the legacy answer: an unreadable modern install defers correspondence and hides names.
        assertEquals(CorrespondencePolicy.Verdict.DEFER,
                CorrespondencePolicy.contact(null, UUID.randomUUID(), UUID.randomUUID()).verdict());
        assertFalse(CorrespondencePolicy.nameVisible(null, UUID.randomUUID()));
    }

    @Test
    void anUnloadedSenderWithNoEvidenceDefersInsteadOfPassing() {
        TownsteadCompat.setInstallationForTest(TownsteadCompat.Installation.MODERN);
        // No registry read is possible without a server: unknown waits, it does not pass.
        assertEquals(CorrespondencePolicy.Verdict.DEFER,
                CorrespondencePolicy.gate(null).check(UUID.randomUUID(), UUID.randomUUID()).verdict());
        assertFalse(CorrespondencePolicy.nameVisible(null, UUID.randomUUID()));
    }
}
