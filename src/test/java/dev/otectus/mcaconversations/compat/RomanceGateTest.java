package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.conversation.AgeGroup;
import org.junit.jupiter.api.Test;
import java.util.Optional;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class RomanceGateTest {
    @Test void missingOrConflictingEvidenceFailsClosed() {
        assertEquals(AgeGroup.ADULT, McaCompat.resolveAge("unassigned", 0));
        assertEquals(AgeGroup.UNKNOWN, McaCompat.resolveAge("unassigned", -1));
        assertEquals(AgeGroup.UNKNOWN, McaCompat.resolveAge("adult", -20000));
        assertEquals(AgeGroup.UNKNOWN, McaCompat.resolveAge(null, 0));
        assertEquals(AgeGroup.TEEN, McaCompat.resolveAge("teen", 0));
        UUID target = UUID.randomUUID();
        assertFalse(McaCompat.availablePartner(Optional.empty(), Optional.empty(), target));
        for (String commitment : java.util.List.of("married_to_player", "married_to_villager", "engaged", "promised")) {
            assertFalse(McaCompat.availablePartner(Optional.of(commitment), Optional.empty(), target));
            assertFalse(McaCompat.availablePartner(Optional.of(commitment), Optional.of(UUID.randomUUID()), target));
            assertTrue(McaCompat.availablePartner(Optional.of(commitment), Optional.of(target), target));
        }
        assertFalse(McaCompat.isRomanceEligiblePure(true, true, false, false, true));
        assertFalse(McaCompat.isRomanceEligiblePure(true, true, false, true, false));
    }
}
