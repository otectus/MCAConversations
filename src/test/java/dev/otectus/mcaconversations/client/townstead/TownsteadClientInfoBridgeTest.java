package dev.otectus.mcaconversations.client.townstead;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class TownsteadClientInfoBridgeTest {

    @Test
    void snapshotAndHeritageDegradeGracefullyWhenEntityNullOrTownsteadAbsent() {
        TownsteadClientInfoBridge.TownsteadCharacterSnapshot empty = TownsteadClientInfoBridge.snapshot(null);
        assertNotNull(empty);
        assertFalse(empty.modPresent());
        assertFalse(empty.anyNeedShown());
        assertFalse(empty.temperatureShown());
        assertFalse(empty.heritageAvailable());
        assertEquals(TownsteadClientInfoBridge.TownsteadCharacterSnapshot.EMPTY, empty);

        assertFalse(TownsteadClientInfoBridge.isHeritageAvailable());
        assertFalse(TownsteadClientInfoBridge.openHeritage(UUID.randomUUID(), null));
    }
}
