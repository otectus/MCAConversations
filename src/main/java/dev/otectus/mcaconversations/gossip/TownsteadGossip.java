package dev.otectus.mcaconversations.gossip;

import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.Townstead;
import dev.otectus.mcaconversations.compat.TownsteadNeedsView;
import dev.otectus.mcaconversations.compat.TownsteadSnapshot;
import dev.otectus.mcaconversations.compat.TownsteadSpiritView;
import dev.otectus.mcaconversations.compat.TownsteadSystems;
import dev.otectus.mcaconversations.compat.TownsteadVillagerView;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.util.List;
import java.util.function.Consumer;

/**
 * The Townstead half of the gossip sweep (Townstead spec §15): reads each loaded resident and the
 * village, diffs against {@link TownsteadObservations}, and hands the resulting events back. Runs only
 * while Townstead is live and its gossip is switched on; absent, nothing is read and the saved
 * section is left exactly as it was, so re-adding Townstead picks up where it left off.
 */
public final class TownsteadGossip {

    private TownsteadGossip() {
    }

    public static void scan(GossipSavedData data, ServerLevel level, int villageId, long now,
                            List<Entity> residents, Consumer<TownsteadGossipDiff.Derived> emit) {
        if (!Townstead.gossipEnabled()) {
            return;
        }
        TownsteadObservations observations = data.townstead();
        long today = WorldClock.gameDay(level);
        int cooldown = Townstead.needCrisisCooldownDays();
        boolean careers = Townstead.system(TownsteadSystems.CAREERS);
        boolean dirty = false;
        for (Entity resident : residents) {
            if (!McaCompat.isMcaVillager(resident)
                    || !dev.otectus.mcaconversations.compat.policy.AudienceNames.recordable(resident)) {
                continue; // a protected resident's transitions are not village news
            }
            TownsteadSnapshot snapshot = Townstead.snapshot(resident);
            TownsteadVillagerView view = snapshot.villager();
            if (!snapshot.live() || view.isEmpty()) {
                continue; // unknown, not a transition
            }
            TownsteadObservations.Resident prior = observations.resident(resident.getUUID());
            TownsteadGossipDiff.ResidentStep step = TownsteadGossipDiff.resident(
                    now(resident, snapshot, prior, careers), prior, today, now, cooldown);
            if (!step.events().isEmpty()) {
                step.events().forEach(emit);
                dirty = true;
            }
            TownsteadObservations.Resident next = step.next();
            if (residentChanged(prior, next)) {
                dirty = true;
            }
            observations.putResident(resident.getUUID(), next);
        }

        String dimension = level.dimension().location().toString();
        TownsteadSpiritView spirit = Townstead.spirit(level, villageId);
        TownsteadObservations.Village priorVillage = observations.village(dimension, villageId);
        TownsteadGossipDiff.VillageStep step = TownsteadGossipDiff.village(villageId, new TownsteadGossipDiff.VillageNow(
                        McaCompat.villageBuildings(level, villageId).orElse(null), !spirit.isEmpty(), spirit.tier(),
                        spirit.classification(), spirit.primaryId(), spirit.secondaryId()),
                priorVillage, Townstead.buildingRemovalConfirmScans(), now);
        if (!step.events().isEmpty()) {
            step.events().forEach(emit);
            dirty = true;
        }
        TownsteadObservations.Village nextVillage = step.next();
        if (villageChanged(priorVillage, nextVillage)) {
            dirty = true;
        }
        observations.putVillage(dimension, villageId, nextVillage);
        if (dirty) {
            data.townsteadChanged();
        }
    }

    private static boolean residentChanged(TownsteadObservations.Resident a, TownsteadObservations.Resident b) {
        if (a == null) {
            return b != null;
        }
        if (b == null) {
            return true;
        }
        return a.crisis() != b.crisis()
                || a.collapsed() != b.collapsed()
                || a.crisisTold() != b.crisisTold()
                || a.lastCrisisDay() != b.lastCrisisDay()
                || !a.profession().equals(b.profession())
                || a.tier() != b.tier()
                || !a.skills().equals(b.skills())
                || !a.stage().equals(b.stage())
                || a.age() != b.age()
                || a.birthdayYear() != b.birthdayYear()
                || b.observed() - a.observed() >= 24_000L;
    }

    private static boolean villageChanged(TownsteadObservations.Village a, TownsteadObservations.Village b) {
        if (a == null) {
            return b != null;
        }
        if (b == null) {
            return true;
        }
        return !a.buildings().equals(b.buildings())
                || !a.missing().equals(b.missing())
                || a.spiritTier() != b.spiritTier()
                || !a.classification().equals(b.classification())
                || !a.primary().equals(b.primary())
                || !a.secondary().equals(b.secondary())
                || b.observed() - a.observed() >= 24_000L;
    }

    /**
     * What the sweep sees of one resident now. A part Townstead could not read, or a system the world
     * switched off, repeats the prior observation instead of reading as a change: unreadable needs are
     * not a recovery, and switched-off careers are not a lost trade.
     */
    static TownsteadGossipDiff.ResidentNow now(Entity resident, TownsteadSnapshot snapshot,
                                               TownsteadObservations.Resident prior, boolean careers) {
        TownsteadVillagerView view = snapshot.villager();
        TownsteadNeedsView needs = view.needs();
        boolean needsKnown = needs.known();
        boolean crisis = needsKnown ? needs.inCrisis() : prior != null && prior.crisis();
        boolean collapsed = needsKnown ? needs.collapsed() : prior != null && prior.collapsed();
        boolean stable = needsKnown && needs.stable();
        boolean keepTrade = !careers && prior != null;
        return new TownsteadGossipDiff.ResidentNow(
                resident.getUUID(), McaCompat.getVillagerName(resident).orElse(view.name()),
                crisis, collapsed, stable,
                keepTrade ? prior.profession() : view.profession().professionId(),
                keepTrade ? prior.tier() : view.profession().level(),
                keepTrade ? prior.skills() : view.profession().skills(),
                view.life().lifeStage(), view.life().apparentAgeYears(),
                snapshot.calendar().isEmpty() ? 0 : snapshot.calendar().year());
    }
}
