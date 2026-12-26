package dev.otectus.mcaconversations.gossip;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.Townstead;
import dev.otectus.mcaconversations.compat.TownsteadSignal;
import dev.otectus.mcaconversations.compat.TownsteadSystems;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Turns Townstead's event feed into gossip the moment a transition happens, instead of hoping the
 * periodic sweep catches it (plan "Replace missed transitions with a controlled event stream").
 *
 * <h2>One owner per kind of news</h2>
 *
 * <table>
 *   <caption>Event-family ownership</caption>
 *   <tr><th>News</th><th>Owner</th><th>Also seen, never told again</th></tr>
 *   <tr><td>Promotion</td><td>{@code VillagerTierChangedEvent}</td><td>work completion, a Chronicle record</td></tr>
 *   <tr><td>New skill</td><td>{@code VillagerSkillLearnedEvent}</td><td>the sweep's skill diff</td></tr>
 *   <tr><td>Life stage</td><td>{@code VillagerLifeStageChangedEvent}</td><td>the sweep's stage diff</td></tr>
 *   <tr><td>Need crisis, collapse</td><td>{@code VillagerCrisisEvent}, {@code VillagerCollapsedEvent}</td>
 *       <td>the sweep; {@code townstead:cured} is never a crisis</td></tr>
 *   <tr><td>Recovery</td><td>the sweep, once every need is comfortable</td>
 *       <td>{@code VillagerRecoveredEvent} (recovery from collapse only)</td></tr>
 *   <tr><td>Building added or gone</td><td>{@code Building*Event}</td><td>the sweep's building diff</td></tr>
 *   <tr><td>Village spirit</td><td>{@code VillageSpiritChangedEvent}</td><td>the sweep's spirit diff</td></tr>
 *   <tr><td>Birth, marriage, death, arrival</td><td>MCA's own detection</td>
 *       <td>Townstead's born, married and died events</td></tr>
 *   <tr><td>Crime and reputation incidents</td><td>MCA: Crime and MCA: Reputation</td>
 *       <td>Townstead's imported Chronicle records of them</td></tr>
 * </table>
 *
 * <p>Ownership is enforced through the same {@link TownsteadObservations} the sweep reads: an event
 * updates the stored observation as it reports, so the sweep finds no transition left to report, and
 * a sweep that reported first leaves the event nothing to add. Each piece of news also carries an
 * origin key, kept in the observations, so a restart never replays it. A first observation still only
 * seeds, and a work completion is never news on its own.
 */
public final class TownsteadEventIngest {

    private TownsteadEventIngest() {
    }

    /**
     * Where news goes. {@link #resident} is news about a villager, told in their home village if they
     * can be found there; {@link #village} is news about a village itself. The origin has already been
     * recorded when either is called.
     */
    interface Sink {
        void resident(TownsteadSignal signal, GossipEventType type, String origin, Map<String, String> attributes);

        void village(TownsteadSignal signal, GossipEventType type, String origin, UUID subject, String name,
                     Map<String, String> attributes);
    }

    /** Which Townstead systems run, for the pure half. */
    record Switches(boolean careers, boolean spirit, int crisisCooldownDays, int removalConfirmScans) {
        static Switches current() {
            return new Switches(Townstead.system(TownsteadSystems.CAREERS), Townstead.system(TownsteadSystems.SPIRIT),
                    Townstead.needCrisisCooldownDays(), Townstead.buildingRemovalConfirmScans());
        }
    }

    public static void accept(MinecraftServer server, TownsteadSignal signal) {
        if (server == null || signal == null || !Townstead.gossipEnabled()) {
            return;
        }
        try {
            GossipSavedData data = GossipSavedData.get(server);
            long now = server.overworld().getGameTime();
            long today = dev.otectus.mcaconversations.util.WorldClock.gameDay(server);
            if (apply(data.townstead(), signal, now, today, Switches.current(), new Sink() {
                @Override
                public void resident(TownsteadSignal s, GossipEventType type, String origin,
                                     Map<String, String> attributes) {
                    tell(server, data, s, type, now, origin, attributes);
                }

                @Override
                public void village(TownsteadSignal s, GossipEventType type, String origin, UUID subject,
                                    String name, Map<String, String> attributes) {
                    record(data, s, type, now, origin, subject, name, attributes);
                }
            })) {
                data.townsteadChanged();
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Townstead event {} could not be turned into gossip", signal.kind(), t);
        }
    }

    /**
     * The pure half: updates the observations for one signal and hands any news to {@code sink}, each
     * piece once per origin. Returns whether the observations changed.
     */
    /** {@code now} is game time; {@code today} is the world calendar day crisis cooldowns are kept in. */
    static boolean apply(TownsteadObservations observations, TownsteadSignal signal, long now, long today, Switches switches,
                         Sink sink) {
        return switch (signal.kind()) {
            case TIER_CHANGED -> tier(observations, signal, now, switches, sink);
            case SKILL_LEARNED -> skill(observations, signal, now, switches, sink);
            case SKILL_FORGOTTEN -> forgot(observations, signal);
            case LIFE_STAGE_CHANGED -> stage(observations, signal, now, sink);
            case CRISIS -> crisis(observations, signal, now, today, switches, sink);
            case COLLAPSED -> collapsed(observations, signal, now, today, sink);
            case RECOVERED -> recovered(observations, signal);
            case BUILDING_ESTABLISHED -> building(observations, signal, now, true, sink);
            case BUILDING_REMOVED -> building(observations, signal, now, false, sink);
            case BUILDING_UPGRADED -> upgraded(observations, signal);
            case SPIRIT_CHANGED -> spirit(observations, signal, now, switches, sink);
            default -> false;
        };
    }

    /** Records the origin and hands resident news to the sink; nothing when the origin was seen. */
    private static void news(TownsteadObservations observations, TownsteadSignal signal, GossipEventType type,
                             long now, String origin, Map<String, String> attributes, Sink sink) {
        if (observations.recordOrigin(origin, now)) {
            sink.resident(signal, type, origin, attributes);
        }
    }

    private static void villageNews(TownsteadObservations observations, TownsteadSignal signal, GossipEventType type,
                                    long now, String origin, UUID subject, String name, Map<String, String> attributes,
                                    Sink sink) {
        if (observations.recordOrigin(origin, now)) {
            sink.village(signal, type, origin, subject, name, attributes);
        }
    }

    // --- residents ------------------------------------------------------------------------------

    private static boolean tier(TownsteadObservations observations, TownsteadSignal signal, long now,
                                Switches switches, Sink sink) {
        if (!switches.careers()) {
            return false;
        }
        TownsteadObservations.Resident prior = observations.resident(signal.subject());
        int after = signal.getInt("after", 0);
        String profession = signal.get("profession");
        if (prior == null) {
            return false; // the sweep seeds first sight; an event alone never broadcasts a backlog
        }
        boolean sameTrade = !profession.isEmpty() && sameId(profession, prior.profession());
        if (sameTrade && prior.tier() > 0 && after > prior.tier()) {
            news(observations, signal, GossipEventType.PROFESSION_TIER_UP, now,
                    "tier:" + signal.subject() + ":" + profession + ":" + after,
                    Map.of("profession", prior.profession(), "tier", Integer.toString(after)), sink);
        }
        if (sameTrade && after != prior.tier()) {
            observations.putResident(signal.subject(), with(prior, prior.profession(), after, prior.skills(),
                    prior.stage(), now));
            return true;
        }
        return false;
    }

    private static boolean skill(TownsteadObservations observations, TownsteadSignal signal, long now,
                                 Switches switches, Sink sink) {
        if (!switches.careers()) {
            return false;
        }
        TownsteadObservations.Resident prior = observations.resident(signal.subject());
        String skill = signal.get("skill");
        if (prior == null || skill.isEmpty() || prior.skills().contains(skill)) {
            return false;
        }
        news(observations, signal, GossipEventType.SKILL_LEARNED, now, "skill:" + signal.subject() + ":" + skill,
                Map.of("skill", skill), sink);
        Set<String> skills = new TreeSet<>(prior.skills());
        skills.add(skill);
        observations.putResident(signal.subject(), with(prior, prior.profession(), prior.tier(), skills,
                prior.stage(), now));
        return true;
    }

    private static boolean forgot(TownsteadObservations observations, TownsteadSignal signal) {
        TownsteadObservations.Resident prior = observations.resident(signal.subject());
        String skill = signal.get("skill");
        if (prior == null || !prior.skills().contains(skill)) {
            return false;
        }
        Set<String> skills = new TreeSet<>(prior.skills());
        skills.remove(skill);
        observations.putResident(signal.subject(), with(prior, prior.profession(), prior.tier(), skills,
                prior.stage(), prior.observed()));
        return true;
    }

    private static boolean stage(TownsteadObservations observations, TownsteadSignal signal, long now, Sink sink) {
        TownsteadObservations.Resident prior = observations.resident(signal.subject());
        String after = signal.get("after");
        if (prior == null || after.isEmpty() || after.equals(prior.stage())) {
            return false;
        }
        if (!prior.stage().isEmpty()) {
            news(observations, signal, GossipEventType.LIFE_STAGE_CHANGED, now,
                    "stage:" + signal.subject() + ":" + after, Map.of("stage", after, "from", prior.stage()), sink);
        }
        observations.putResident(signal.subject(), with(prior, prior.profession(), prior.tier(), prior.skills(),
                after, now));
        return true;
    }

    /**
     * A survival crisis, read from the payload: {@code townstead:cured} is an all-clear, never news of
     * an emergency. Entering uses the sweep's own hysteresis and cooldown.
     */
    private static boolean crisis(TownsteadObservations observations, TownsteadSignal signal, long now, long today,
                                  Switches switches, Sink sink) {
        String kind = signal.get("kind");
        if (kind.isEmpty() || kind.endsWith(":cured")) {
            return false;
        }
        TownsteadObservations.Resident prior = observations.resident(signal.subject());
        if (prior == null || prior.crisis()) {
            return false;
        }
        int cooldown = switches.crisisCooldownDays();
        boolean cooled = prior.lastCrisisDay() == TownsteadGossipDiff.NEVER || today - prior.lastCrisisDay() >= cooldown;
        boolean told = prior.crisisTold();
        long lastDay = prior.lastCrisisDay();
        if (cooled && !prior.collapsed()) {
            news(observations, signal, GossipEventType.NEED_CRISIS, now, "crisis:" + signal.subject() + ":" + today,
                    Map.of("need", kind.substring(kind.indexOf(':') + 1)), sink);
            told = true;
            lastDay = today;
        }
        observations.putResident(signal.subject(), new TownsteadObservations.Resident(true, prior.collapsed(),
                told, lastDay, prior.profession(), prior.tier(), prior.skills(), prior.stage(), prior.age(),
                prior.birthdayYear(), now));
        return true;
    }

    private static boolean collapsed(TownsteadObservations observations, TownsteadSignal signal, long now, long today,
                                     Sink sink) {
        TownsteadObservations.Resident prior = observations.resident(signal.subject());
        if (prior == null || prior.collapsed()) {
            return false;
        }
        news(observations, signal, GossipEventType.COLLAPSE, now,
                "collapse:" + signal.subject() + ":" + today, Map.of(), sink);
        observations.putResident(signal.subject(), new TownsteadObservations.Resident(true, true, true,
                prior.lastCrisisDay(), prior.profession(), prior.tier(), prior.skills(), prior.stage(), prior.age(),
                prior.birthdayYear(), now));
        return true;
    }

    /**
     * Recovery from collapse only: the villager is standing again, but may still be in a crisis, so the
     * crisis flag stays and the sweep tells the recovery once every need is comfortable.
     */
    private static boolean recovered(TownsteadObservations observations, TownsteadSignal signal) {
        TownsteadObservations.Resident prior = observations.resident(signal.subject());
        if (prior == null || !prior.collapsed()) {
            return false;
        }
        observations.putResident(signal.subject(), new TownsteadObservations.Resident(true, false,
                prior.crisisTold(), prior.lastCrisisDay(), prior.profession(), prior.tier(), prior.skills(),
                prior.stage(), prior.age(), prior.birthdayYear(), prior.observed()));
        return true;
    }

    // --- villages -------------------------------------------------------------------------------

    private static boolean building(TownsteadObservations observations, TownsteadSignal signal, long now,
                                    boolean added, Sink sink) {
        if (signal.villageId() < 0 || signal.dimension().isEmpty()) {
            return false;
        }
        TownsteadObservations.Village prior = observations.village(signal.dimension(), signal.villageId());
        if (prior == null) {
            return false; // first sight is the sweep's to seed
        }
        int building = signal.getInt("building", -1);
        String type = signal.get("type");
        if (building < 0 || type.isEmpty()) {
            return false;
        }
        Map<Integer, String> buildings = new HashMap<>(prior.buildings());
        Map<Integer, Integer> missing = new HashMap<>(prior.missing());
        missing.remove(building);
        GossipEventType news;
        if (added) {
            if (buildings.put(building, type) != null) {
                return false;
            }
            news = GossipEventType.BUILDING_REGISTERED;
        } else {
            if (buildings.remove(building) == null) {
                return false;
            }
            news = GossipEventType.BUILDING_REMOVED;
        }
        String family = TownsteadGossipDiff.familyOf(type);
        villageNews(observations, signal, news, now, "building:" + signal.dimension() + "/" + signal.villageId() + ":"
                        + building + (added ? ":added" : ":removed"),
                TownsteadGossipDiff.synthetic("building:" + signal.villageId() + ":" + building),
                TownsteadGossipDiff.humanize(family), Map.of("building", type, "a_key", "buildingType." + type), sink);
        observations.putVillage(signal.dimension(), signal.villageId(), new TownsteadObservations.Village(buildings,
                missing, prior.spiritTier(), prior.classification(), prior.primary(), prior.secondary(), now));
        return true;
    }

    /** An upgrade keeps the building's id: recorded so the sweep never reads it as gone and new. */
    private static boolean upgraded(TownsteadObservations observations, TownsteadSignal signal) {
        TownsteadObservations.Village prior = signal.villageId() < 0 ? null
                : observations.village(signal.dimension(), signal.villageId());
        int building = signal.getInt("building", -1);
        String type = signal.get("type_after");
        if (prior == null || building < 0 || type.isEmpty()) {
            return false;
        }
        Map<Integer, String> buildings = new HashMap<>(prior.buildings());
        buildings.put(building, type);
        observations.putVillage(signal.dimension(), signal.villageId(), new TownsteadObservations.Village(buildings,
                prior.missing(), prior.spiritTier(), prior.classification(), prior.primary(), prior.secondary(),
                prior.observed()));
        return true;
    }

    private static boolean spirit(TownsteadObservations observations, TownsteadSignal signal, long now,
                                  Switches switches, Sink sink) {
        if (!switches.spirit() || signal.villageId() < 0) {
            return false;
        }
        TownsteadObservations.Village prior = observations.village(signal.dimension(), signal.villageId());
        if (prior == null) {
            return false;
        }
        TownsteadGossipDiff.VillageNow current = new TownsteadGossipDiff.VillageNow(null, true,
                signal.getInt("tier", 0), signal.get("classification"), signal.get("primary"), signal.get("secondary"));
        TownsteadGossipDiff.VillageStep step = TownsteadGossipDiff.village(signal.villageId(), current, prior,
                switches.removalConfirmScans(), now);
        for (TownsteadGossipDiff.Derived derived : step.events()) {
            villageNews(observations, signal, derived.type(), now, "spirit:" + signal.dimension() + "/"
                    + signal.villageId() + ":" + current.primary() + ":" + current.spiritTier(), derived.aUuid(),
                    derived.aName(), derived.attributes(), sink);
        }
        observations.putVillage(signal.dimension(), signal.villageId(), step.next());
        return true;
    }

    // --- recording ------------------------------------------------------------------------------

    /** News about a villager: told in their home village, if they are loaded and still alive. */
    private static void tell(MinecraftServer server, GossipSavedData data, TownsteadSignal signal, GossipEventType type,
                             long now, String origin, Map<String, String> attributes) {
        Entity subject = entity(server, signal);
        if (subject == null || !subject.isAlive() || !McaCompat.isMcaVillager(subject)
                || !dev.otectus.mcaconversations.compat.policy.AudienceNames.recordable(subject)) {
            // Unattributable, or a protected subject (a Persona, a story actor, not yet known): the
            // origin is still recorded, so it is never told later either.
            return;
        }
        OptionalInt village = McaCompat.getHomeVillageId(subject);
        if (village.isEmpty()) {
            return;
        }
        String name = McaCompat.getVillagerName(subject).orElse("");
        TownsteadSignal located = new TownsteadSignal(signal.kind(), signal.subject(), signal.player(),
                subject.level().dimension().location().toString(), village.getAsInt(), signal.chronicleId(),
                signal.gameTime(), signal.data());
        record(data, located, type, now, origin, signal.subject(), name, attributes);
    }

    private static void record(GossipSavedData data, TownsteadSignal signal, GossipEventType type, long now,
                               String origin, UUID subject, String name, Map<String, String> attributes) {
        if (data.log().hasOrigin(origin)) {
            return;
        }
        // The durable claim outlives the gossip log's own pruning, so a replayed callback after a
        // restart, or after the log trimmed this event, is never told twice.
        if (!dev.otectus.mcaconversations.compat.state.TownsteadIntegrationLedger.claim(origin, now)) {
            return;
        }
        Map<String, String> attrs = new HashMap<>(attributes);
        attrs.put(GossipEvent.ATTR_ORIGIN, origin);
        GossipEvent event = new GossipEvent(UUID.randomUUID(), type, signal.villageId(), now, subject, name,
                Optional.empty(), "", attrs).inDimension(signal.dimension());
        if (data.addEvent(event, McaConversationsConfig.COMMON.maxEventsPerVillage.get())
                && McaConversationsConfig.COMMON.debugLogging.get()) {
            McaConversations.LOGGER.info("Gossip (Townstead event): {} in village {} ({}): {} {}", type,
                    signal.villageId(), signal.dimension(), name, attributes);
        }
    }

    @Nullable
    private static Entity entity(MinecraftServer server, TownsteadSignal signal) {
        if (!signal.hasSubject() || signal.dimension().isEmpty()) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(signal.dimension());
        ServerLevel level = id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
        return level == null ? null : level.getEntity(signal.subject());
    }

    private static TownsteadObservations.Resident with(TownsteadObservations.Resident prior, String profession, int tier,
                                                       Set<String> skills, String stage, long observed) {
        return new TownsteadObservations.Resident(prior.crisis(), prior.collapsed(), prior.crisisTold(),
                prior.lastCrisisDay(), profession, tier, skills, stage, prior.age(), prior.birthdayYear(), observed);
    }

    /** {@code minecraft:farmer} and {@code farmer} name the same profession. */
    static boolean sameId(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        String left = a.contains(":") ? a : "minecraft:" + a;
        String right = b.contains(":") ? b : "minecraft:" + b;
        return left.equals(right);
    }
}
