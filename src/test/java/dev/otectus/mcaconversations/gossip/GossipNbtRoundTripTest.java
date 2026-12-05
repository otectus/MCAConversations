package dev.otectus.mcaconversations.gossip;

import dev.otectus.mcaconversations.state.LastGift;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GossipNbtRoundTripTest {

    @Test
    void gossipEventRoundTripsWithAndWithoutSecondSubject() {
        GossipEvent married = new GossipEvent(UUID.randomUUID(), GossipEventType.MARRIAGE, 3, 12345L,
                UUID.randomUUID(), "Ann", Optional.of(UUID.randomUUID()), "Bob");
        assertEquals(married, GossipEvent.fromNbt(married.toNbt()).orElseThrow());

        GossipEvent death = new GossipEvent(UUID.randomUUID(), GossipEventType.DEATH, 7, 99L,
                UUID.randomUUID(), "Carl", Optional.empty(), "");
        assertEquals(death, GossipEvent.fromNbt(death.toNbt()).orElseThrow());

        // QUEST events (MCA: Quests integration) round-trip like any single-subject event.
        GossipEvent quest = new GossipEvent(UUID.randomUUID(), GossipEventType.QUEST, 4, 500L,
                UUID.randomUUID(), "Dana", Optional.empty(), "");
        assertEquals(quest, GossipEvent.fromNbt(quest.toNbt()).orElseThrow());
        assertEquals(GossipEventType.QUEST, GossipEventType.byJsonName("quest").orElseThrow());
    }

    @Test
    void theCapitalsTypesRoundTripLikeAnyOther() {
        // Court news carries the capital as its subject and the rendered chronicle line as bName, so
        // the round trip has to survive a whole sentence in a name field.
        for (GossipEventType type : new GossipEventType[] {GossipEventType.CORONATION,
                GossipEventType.ROYAL_MARRIAGE, GossipEventType.ROYAL_BIRTH,
                GossipEventType.ROYAL_DEATH, GossipEventType.APPOINTMENT, GossipEventType.DISGRACE,
                GossipEventType.WAR, GossipEventType.PEACE, GossipEventType.ALLIANCE,
                GossipEventType.CAPITAL_FOUNDED, GossipEventType.COURT_NEWS}) {
            GossipEvent news = new GossipEvent(UUID.randomUUID(), type, 9, 4321L,
                    UUID.randomUUID(), "Highhold", Optional.of(UUID.randomUUID()),
                    "The herald read it out at the well.");
            assertEquals(news, GossipEvent.fromNbt(news.toNbt()).orElseThrow(), type.toString());
            assertEquals(type, GossipEventType.byJsonName(type.jsonName()).orElseThrow());
        }
    }

    @Test
    void malformedEventTagIsSkippedNotFatal() {
        CompoundTag bad = new CompoundTag();
        bad.putString("type", "not_a_type");
        assertTrue(GossipEvent.fromNbt(bad).isEmpty());
    }

    @Test
    void snapshotRoundTrips() {
        RelationshipSnapshot married = new RelationshipSnapshot(Optional.of(UUID.randomUUID()), "Ann", false, 42L);
        assertEquals(married, RelationshipSnapshot.fromNbt(married.toNbt()));

        RelationshipSnapshot single = new RelationshipSnapshot(Optional.empty(), "Bob", true, 7L);
        assertEquals(single, RelationshipSnapshot.fromNbt(single.toNbt()));
    }

    @Test
    void lastGiftRoundTrips() {
        LastGift gift = new LastGift("minecraft:poppy", 3, 1234567L);
        assertEquals(gift, LastGift.fromNbt(gift.toNbt()));
    }

    @Test
    void savedDataRoundTripsDimensionResidencyAndPendingDeathPrunesAndMigratesLegacy() {
        UUID overworldResident = UUID.randomUUID();
        UUID netherResident = UUID.randomUUID();

        CompoundTag legacyTag = new CompoundTag();
        CompoundTag legacyResidency = new CompoundTag();
        ListTag legacyMembers = new ListTag();
        legacyMembers.add(StringTag.valueOf(overworldResident.toString()));
        legacyResidency.put("3", legacyMembers);
        legacyTag.put("residency", legacyResidency);

        GossipSavedData loaded = GossipSavedData.load(legacyTag);
        assertEquals(Set.of(overworldResident), loaded.getResidency("minecraft:overworld", 3));
        assertNull(loaded.getResidency("minecraft:the_nether", 3));
        assertTrue(loaded.dueDeathPrunes(1_000_000L, GossipSavedData.DEATH_PRUNE_GRACE_TICKS).isEmpty());

        loaded.putResidency("minecraft:the_nether", 3, Set.of(netherResident));
        loaded.scheduleDeathPrune(overworldResident, 1_000L);

        GossipSavedData reloaded = GossipSavedData.load(loaded.save(new CompoundTag(), null));
        assertEquals(Set.of(overworldResident), reloaded.getResidency("minecraft:overworld", 3));
        assertEquals(Set.of(netherResident), reloaded.getResidency("minecraft:the_nether", 3));
        assertTrue(reloaded.hasPendingDeathPrune(overworldResident));
        assertTrue(reloaded.dueDeathPrunes(
                1_000L + GossipSavedData.DEATH_PRUNE_GRACE_TICKS - 1L,
                GossipSavedData.DEATH_PRUNE_GRACE_TICKS).isEmpty());
        assertEquals(java.util.List.of(overworldResident), reloaded.dueDeathPrunes(
                1_000L + GossipSavedData.DEATH_PRUNE_GRACE_TICKS,
                GossipSavedData.DEATH_PRUNE_GRACE_TICKS));
        assertTrue(reloaded.cancelDeathPrune(overworldResident));
        assertFalse(reloaded.hasPendingDeathPrune(overworldResident));
    }
}
