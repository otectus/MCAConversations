package dev.otectus.mcaconversations.gossip;

import dev.otectus.mcaconversations.compat.TownsteadSignal;
import dev.otectus.mcaconversations.gossip.TownsteadObservations.Resident;
import dev.otectus.mcaconversations.gossip.TownsteadObservations.Village;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Townstead events and the reconciliation sweep share one record of what was seen, so one transition
 * is one piece of news whichever of them sees it first, and a restart never replays it.
 */
class TownsteadEventIngestTest {

    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";
    private static final TownsteadEventIngest.Switches ON = new TownsteadEventIngest.Switches(true, true, 2, 2);

    private final UUID villager = UUID.randomUUID();
    private final List<String> told = new ArrayList<>();

    private final TownsteadEventIngest.Sink sink = new TownsteadEventIngest.Sink() {
        @Override
        public void resident(TownsteadSignal signal, GossipEventType type, String origin, Map<String, String> attributes) {
            told.add(type.name() + "@" + origin);
        }

        @Override
        public void village(TownsteadSignal signal, GossipEventType type, String origin, UUID subject, String name,
                            Map<String, String> attributes) {
            told.add(type.name() + "@" + origin);
        }
    };

    private static TownsteadSignal signal(TownsteadSignal.Kind kind, UUID subject, Map<String, String> data) {
        return new TownsteadSignal(kind, subject, null, OVERWORLD, -1, -1L, 0L, data);
    }

    private static TownsteadSignal village(TownsteadSignal.Kind kind, String dimension, int id, Map<String, String> data) {
        return new TownsteadSignal(kind, null, null, dimension, id, -1L, 0L, data);
    }

    private static Resident resident(String profession, int tier, Set<String> skills, String stage) {
        return new Resident(false, false, false, TownsteadGossipDiff.NEVER, profession, tier, skills, stage, 30, 0, 0L);
    }

    @Test
    void anEventBeforeTheFirstSweepIsSilent() {
        TownsteadObservations obs = new TownsteadObservations();
        TownsteadEventIngest.apply(obs, signal(TownsteadSignal.Kind.TIER_CHANGED, villager,
                Map.of("profession", "minecraft:farmer", "after", "3")), 100L, 100L / 24_000L, ON, sink);
        assertEquals(List.of(), told, "first sight only seeds; an event alone never broadcasts a backlog");
    }

    @Test
    void onePromotionIsOneHeadlineWhicheverPathSeesItFirst() {
        TownsteadObservations obs = new TownsteadObservations();
        obs.putResident(villager, resident("minecraft:farmer", 2, Set.of(), "adult"));
        TownsteadSignal tier = signal(TownsteadSignal.Kind.TIER_CHANGED, villager,
                Map.of("profession", "farmer", "after", "3"));
        TownsteadEventIngest.apply(obs, tier, 100L, 100L / 24_000L, ON, sink);
        TownsteadEventIngest.apply(obs, tier, 101L, 101L / 24_000L, ON, sink); // the same event twice
        assertEquals(1, told.size());
        assertEquals(3, obs.resident(villager).tier(), "the stored observation moved with the event");

        // The sweep now reads tier 3 and finds no transition left to report.
        TownsteadGossipDiff.ResidentStep sweep = TownsteadGossipDiff.resident(new TownsteadGossipDiff.ResidentNow(
                villager, "Ana", false, false, true, "minecraft:farmer", 3, Set.of(), "adult", 30, 0),
                obs.resident(villager), 1L, 200L, 2);
        assertEquals(List.of(), sweep.events());

        // A work completion that crossed the same tier is not news on its own.
        assertFalse(TownsteadEventIngest.apply(obs, signal(TownsteadSignal.Kind.WORK_COMPLETED, villager,
                Map.of("tier_before", "2", "tier_after", "3")), 300L, 300L / 24_000L, ON, sink));
        assertEquals(1, told.size());
    }

    @Test
    void aSweepThatReportedFirstLeavesTheEventNothingToAdd() {
        TownsteadObservations obs = new TownsteadObservations();
        Resident prior = resident("minecraft:farmer", 2, Set.of(), "adult");
        TownsteadGossipDiff.ResidentStep sweep = TownsteadGossipDiff.resident(new TownsteadGossipDiff.ResidentNow(
                villager, "Ana", false, false, true, "minecraft:farmer", 3, Set.of(), "adult", 30, 0),
                prior, 1L, 200L, 2);
        assertEquals(1, sweep.events().size());
        obs.putResident(villager, sweep.next());
        TownsteadEventIngest.apply(obs, signal(TownsteadSignal.Kind.TIER_CHANGED, villager,
                Map.of("profession", "minecraft:farmer", "after", "3")), 201L, 201L / 24_000L, ON, sink);
        assertEquals(List.of(), told);
    }

    @Test
    void careersSwitchedOffProduceNoCareerNews() {
        TownsteadObservations obs = new TownsteadObservations();
        obs.putResident(villager, resident("minecraft:farmer", 2, Set.of(), "adult"));
        TownsteadEventIngest.apply(obs, signal(TownsteadSignal.Kind.TIER_CHANGED, villager,
                Map.of("profession", "minecraft:farmer", "after", "3")), 100L, 100L / 24_000L,
                new TownsteadEventIngest.Switches(false, true, 2, 2), sink);
        TownsteadEventIngest.apply(obs, signal(TownsteadSignal.Kind.SKILL_LEARNED, villager,
                Map.of("skill", "townstead:baking")), 100L, 100L / 24_000L, new TownsteadEventIngest.Switches(false, true, 2, 2), sink);
        assertEquals(List.of(), told);
    }

    @Test
    void aCuredCrisisIsNeverAnEmergencyAndRecoveryFromCollapseIsNotRecoveryFromEverything() {
        TownsteadObservations obs = new TownsteadObservations();
        obs.putResident(villager, resident("", 0, Set.of(), "adult"));
        TownsteadEventIngest.apply(obs, signal(TownsteadSignal.Kind.CRISIS, villager,
                Map.of("kind", "townstead:cured")), 100L, 100L / 24_000L, ON, sink);
        assertEquals(List.of(), told);

        TownsteadEventIngest.apply(obs, signal(TownsteadSignal.Kind.COLLAPSED, villager, Map.of("energy", "0")),
                100L, 100L / 24_000L, ON, sink);
        assertEquals(1, told.size());
        assertTrue(obs.resident(villager).collapsed());
        TownsteadEventIngest.apply(obs, signal(TownsteadSignal.Kind.RECOVERED, villager, Map.of("energy", "6")),
                200L, 200L / 24_000L, ON, sink);
        assertFalse(obs.resident(villager).collapsed());
        assertTrue(obs.resident(villager).crisis(), "standing again is not every need being comfortable");
        assertEquals(1, told.size(), "the sweep tells the recovery once every need is comfortable, not the event");
    }

    @Test
    void aFreezingCrisisIsToldOnceAndRespectsTheCooldown() {
        TownsteadObservations obs = new TownsteadObservations();
        obs.putResident(villager, resident("", 0, Set.of(), "adult"));
        TownsteadEventIngest.apply(obs, signal(TownsteadSignal.Kind.CRISIS, villager,
                Map.of("kind", "townstead:freezing")), 24000L * 5, (24000L * 5) / 24_000L, ON, sink);
        TownsteadEventIngest.apply(obs, signal(TownsteadSignal.Kind.CRISIS, villager,
                Map.of("kind", "townstead:sweltering")), 24000L * 5 + 10, (24000L * 5 + 10) / 24_000L, ON, sink);
        assertEquals(1, told.size(), "already in crisis: a second kind is not a second emergency");
    }

    @Test
    void originsSurviveARestartSoNothingIsReplayed() {
        TownsteadObservations obs = new TownsteadObservations();
        obs.putResident(villager, resident("minecraft:farmer", 2, Set.of(), "adult"));
        TownsteadSignal skill = signal(TownsteadSignal.Kind.SKILL_LEARNED, villager, Map.of("skill", "townstead:baking"));
        TownsteadEventIngest.apply(obs, skill, 100L, 100L / 24_000L, ON, sink);
        assertEquals(1, told.size());

        TownsteadObservations reloaded = TownsteadObservations.fromNbt(obs.toNbt());
        // Even with the skill forgotten and relearned, the same origin is never told twice.
        reloaded.putResident(villager, resident("minecraft:farmer", 2, Set.of(), "adult"));
        TownsteadEventIngest.apply(reloaded, skill, 500L, 500L / 24_000L, ON, sink);
        assertEquals(1, told.size());
        assertTrue(reloaded.knowsOrigin("skill:" + villager + ":townstead:baking"));
    }

    @Test
    void buildingsAreKeptPerDimensionAndAnUpgradeIsNeverRemovalPlusArrival() {
        TownsteadObservations obs = new TownsteadObservations();
        obs.putVillage(OVERWORLD, 3, new Village(Map.of(1, "inn"), Map.of(), 0, "", "", "", 0L));
        obs.putVillage(NETHER, 3, new Village(Map.of(), Map.of(), 0, "", "", "", 0L));

        TownsteadEventIngest.apply(obs, village(TownsteadSignal.Kind.BUILDING_ESTABLISHED, NETHER, 3,
                Map.of("building", "1", "type", "forge_l1", "family", "forge", "tier", "1")), 100L, 100L / 24_000L, ON, sink);
        assertEquals(1, told.size(), "the Nether's building 1 is not the overworld's inn");
        assertEquals("inn", obs.village(OVERWORLD, 3).buildings().get(1));
        assertEquals("forge_l1", obs.village(NETHER, 3).buildings().get(1));

        TownsteadEventIngest.apply(obs, village(TownsteadSignal.Kind.BUILDING_UPGRADED, OVERWORLD, 3,
                Map.of("building", "1", "type_after", "inn_l2")), 110L, 110L / 24_000L, ON, sink);
        assertEquals("inn_l2", obs.village(OVERWORLD, 3).buildings().get(1));
        assertEquals(1, told.size());

        TownsteadEventIngest.apply(obs, village(TownsteadSignal.Kind.BUILDING_REMOVED, OVERWORLD, 3,
                Map.of("building", "1", "type", "inn_l2")), 120L, 120L / 24_000L, ON, sink);
        assertEquals(2, told.size(), "a removal event is authoritative: no confirmation sweeps needed");
        assertTrue(obs.village(OVERWORLD, 3).buildings().isEmpty());
    }

    @Test
    void savedVillageObservationsAreDimensionKeyedAndOldBareIdsReseed() {
        TownsteadObservations obs = new TownsteadObservations();
        obs.putVillage(NETHER, 7, new Village(Map.of(1, "pen"), Map.of(), 2, "single", "industrious", "", 96000L));
        TownsteadObservations back = TownsteadObservations.fromNbt(obs.toNbt());
        assertEquals(obs.village(NETHER, 7), back.village(NETHER, 7));
        assertEquals(null, back.village(OVERWORLD, 7));

        CompoundTag old = new CompoundTag();
        old.putInt("format", TownsteadObservations.FORMAT);
        CompoundTag villages = new CompoundTag();
        villages.put("7", new CompoundTag());
        old.put("villages", villages);
        assertEquals(null, TownsteadObservations.fromNbt(old).village(OVERWORLD, 7),
                "a pre-1.8.2 bare id has no dimension; it re-seeds silently instead of being guessed");
    }

    @Test
    void gossipInOneDimensionIsNotToldInAnother() {
        GossipLog log = new GossipLog();
        UUID subject = UUID.randomUUID();
        GossipEvent overworld = new GossipEvent(UUID.randomUUID(), GossipEventType.BUILDING_REGISTERED, 3, 10L, subject,
                "inn", Optional.empty(), "").inDimension(OVERWORLD);
        GossipEvent nether = new GossipEvent(UUID.randomUUID(), GossipEventType.BUILDING_REGISTERED, 3, 11L, subject,
                "forge", Optional.empty(), "").inDimension(NETHER);
        assertTrue(log.add(overworld, 10));
        assertTrue(log.add(nether, 10), "the same village id in another dimension is another village");
        UUID teller = UUID.randomUUID();
        assertEquals(overworld.id(), log.query(3, OVERWORLD, Set.of(), 20L, 100L, teller, e -> false).orElseThrow().id());
        assertEquals(nether.id(), log.query(3, NETHER, Set.of(), 20L, 100L, teller, e -> false).orElseThrow().id());

        GossipEvent legacy = new GossipEvent(UUID.randomUUID(), GossipEventType.MARRIAGE, 4, 12L, UUID.randomUUID(),
                "Bo", Optional.empty(), "");
        assertTrue(log.add(legacy, 10));
        assertTrue(log.query(4, NETHER, Set.of(), 20L, 100L, teller, e -> false).isPresent(),
                "an event saved before dimensions were kept still matches its village id anywhere");
    }

    @Test
    void anOriginIsRecordedOnceInTheLog() {
        GossipLog log = new GossipLog();
        Map<String, String> attrs = Map.of(GossipEvent.ATTR_ORIGIN, "tier:x:farmer:3");
        assertTrue(log.add(new GossipEvent(UUID.randomUUID(), GossipEventType.PROFESSION_TIER_UP, 3, 10L,
                UUID.randomUUID(), "Ana", Optional.empty(), "", attrs), 10));
        assertTrue(log.hasOrigin("tier:x:farmer:3"));
        assertFalse(log.add(new GossipEvent(UUID.randomUUID(), GossipEventType.PROFESSION_TIER_UP, 3, 11L,
                UUID.randomUUID(), "Other", Optional.empty(), "", attrs), 10));
    }
}
