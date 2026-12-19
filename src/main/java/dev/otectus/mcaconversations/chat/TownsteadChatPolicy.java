package dev.otectus.mcaconversations.chat;

import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.Townstead;
import dev.otectus.mcaconversations.compat.TownsteadCapability;
import dev.otectus.mcaconversations.compat.TownsteadNeedsView;
import dev.otectus.mcaconversations.compat.TownsteadSnapshot;
import dev.otectus.mcaconversations.conversation.DepthClass;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.schedule.Activity;

import java.util.Optional;
import java.util.UUID;

/**
 * What a villager's Townstead day lets chat mode do (Townstead spec §13): whether a passing greeting
 * plays, whether an addressed topic is deferred, whether an ambient reply may come from them, and how
 * firmly their attention is held.
 *
 * <p>The decisions are pure functions of {@link Facts}. With Townstead absent, or
 * {@code scheduleRespectEnabled} off, the Townstead half of every fact is false and each answer is
 * exactly the pre-1.8.0 one.
 */
public final class TownsteadChatPolicy {

    /** A passing greeting (spec §13.2). */
    public enum Greeting {
        /** Asleep, collapsed, in an emergency, in danger, or in another player's conversation. */
        SUPPRESS,
        /** On shift: the greeting plays, but nothing about it may interrupt the work. */
        BRIEF,
        NORMAL
    }

    /** Most responders an ambient message may draw from villagers who are at work. */
    public static final int MAX_WORKING_RESPONDERS = 1;
    /** How much an at-work villager's ambient reply score is discounted. */
    public static final double WORKING_AMBIENT_WEIGHT = 0.5;

    /**
     * Everything the policy reads, as booleans.
     *
     * @param sleeping              the villager is asleep
     * @param panicking             the villager's brain is in PANIC
     * @param otherPlayersDialogue  another player has the villager in a dialogue screen
     * @param collapsed             Townstead: collapsed from exhaustion
     * @param crisis                Townstead: a need at emergency level
     * @param working               Townstead: on shift right now
     * @param tired                 Townstead: drowsy or exhausted, read only where energy is simulated
     * @param reactionLocked        Townstead: playing a reaction
     * @param visiting              Townstead API v1: on the way to, or at, a hangout venue
     */
    public record Facts(boolean sleeping, boolean panicking, boolean otherPlayersDialogue, boolean collapsed,
                        boolean crisis, boolean working, boolean tired, boolean reactionLocked, boolean visiting) {

        public static final Facts NONE = new Facts(false, false, false, false, false, false, false, false, false);

        /** The pre-1.8.2 shape: no hangout. */
        public Facts(boolean sleeping, boolean panicking, boolean otherPlayersDialogue, boolean collapsed,
                     boolean crisis, boolean working, boolean tired, boolean reactionLocked) {
            this(sleeping, panicking, otherPlayersDialogue, collapsed, crisis, working, tired, reactionLocked, false);
        }

        /** Held villagers whose hold facts are cached at once; cleared, not evicted, past this. */
        private static final int MAX_HELD = 256;
        private static final java.util.Map<UUID, HeldFacts> HELD = new java.util.concurrent.ConcurrentHashMap<>();

        /**
         * Only the Townstead half, for callers that already know the generic state — the attention
         * tick, which must not add a dialogue-screen read per held villager per tick.
         */
        public static Facts townstead(Entity villager) {
            return villager == null ? NONE : readTownstead(villager, false, false, false);
        }

        /**
         * The Townstead half for judging a <em>held</em> villager, read at most once per
         * {@code townstead.contextCacheTicks} instead of once per tick (feedback remediation WP-D3).
         *
         * <p>The hold is renewed every tick for every live discussion, and each renewal used to make a
         * reflective reaction-lock read. Reused for the cache window, the facts are refreshed early
         * when this mod plays a reaction on the villager ({@link #invalidateHold}) or when any other
         * caller's fresh snapshot shows the villager collapsing or recovering. Danger — hurt, PANIC —
         * is vanilla state and is still read live by the caller every tick.
         */
        public static Facts townsteadForHold(Entity villager) {
            if (villager == null || villager.level() == null) {
                return NONE;
            }
            long now = villager.level().getGameTime();
            HeldFacts held = HELD.get(villager.getUUID());
            if (held != null && holdFactsFresh(now, held.at(), Townstead.contextCacheTicks(),
                    collapseChanged(villager, held))) {
                dev.otectus.mcaconversations.debug.PerfCounters.SERVER.count(
                        dev.otectus.mcaconversations.debug.PerfCounters.Count.TOWNSTEAD_HOLD_CACHED, 1);
                return held.facts();
            }
            Facts fresh = townstead(villager);
            dev.otectus.mcaconversations.debug.PerfCounters.SERVER.count(
                    dev.otectus.mcaconversations.debug.PerfCounters.Count.TOWNSTEAD_HOLD_READS, 1);
            if (HELD.size() >= MAX_HELD) {
                HELD.clear();
            }
            HELD.put(villager.getUUID(), new HeldFacts(now, fresh));
            return fresh;
        }

        /**
         * Pure: whether hold facts read at {@code at} may still be used at {@code now}. Within the
         * window, unless somebody else's fresher read shows the villager collapsing or recovering.
         */
        static boolean holdFactsFresh(long now, long at, int ttlTicks, boolean collapseChanged) {
            return !collapseChanged && now >= at && now - at < Math.max(1, ttlTicks);
        }

        /** Drops a villager's cached hold facts: a reaction was just played on it. */
        public static void invalidateHold(Entity villager) {
            if (villager != null) {
                HELD.remove(villager.getUUID());
            }
        }

        /** Drops every cached hold fact (server stop, tests). */
        public static void resetHolds() {
            HELD.clear();
        }

        private static boolean collapseChanged(Entity villager, HeldFacts held) {
            TownsteadSnapshot newer = Townstead.cachedNewerThan(villager, held.at());
            return newer != null && newer.live() && !newer.villager().isEmpty()
                    && newer.villager().needs().collapsed() != held.facts().collapsed();
        }

        /**
         * Reads the live villager. Survival facts (collapse, crisis) are always read; the courtesy
         * facts are false unless schedule respect is on.
         */
        public static Facts of(Entity villager, ServerPlayer player) {
            if (villager == null) {
                return NONE;
            }
            if (!Townstead.canTalk(villager)) {
                // Transformed creature (e.g. Townstead werewolf in beast form): suppress greetings and ambient chat.
                return new Facts(false, false, false, true, true, false, false, true, false);
            }
            boolean sleeping = villager instanceof Mob mob && mob.isSleeping();
            boolean panicking = false;
            try {
                panicking = villager instanceof Mob mob && mob.getBrain().isActive(Activity.PANIC);
            } catch (Throwable ignored) {
                // A brain that cannot be read is not a panicking one.
            }
            Optional<UUID> interacting = McaCompat.isInteractingWith(villager);
            boolean other = player != null && interacting.isPresent() && !interacting.get().equals(player.getUUID());
            // Townstead's own dialogue screen holding the villager for someone else is another
            // player's dialogue too, whether or not MCA's interaction flag says so.
            other |= player != null && dev.otectus.mcaconversations.compat.TownsteadDialogueTracking
                    .nativelyOpen(villager.getUUID()) && !player.getUUID().equals(interacting.orElse(null));
            return readTownstead(villager, sleeping, panicking, other);
        }

        /**
         * The Townstead half, in the plan's priority order: danger and collapse, then an enabled
         * survival crisis (heat and cold included), then a shift or a hangout. Needs come from the
         * cheaper needs-only read; a need Townstead reports switched off never counts. The shift and
         * the hangout are read only while the world runs Townstead's {@code shifts} and
         * {@code hangouts} systems.
         */
        private static Facts readTownstead(Entity villager, boolean sleeping, boolean panicking, boolean other) {
            int ttl = Townstead.contextCacheTicks();
            // Survival is never a courtesy: a collapsed or desperate villager is spared small talk
            // whether or not the world asks villagers' schedules to be respected. Only the courtesy
            // facts (shift, hangout, tiredness, a playing reaction) follow that switch.
            TownsteadNeedsView needs = Townstead.needs(villager, ttl);
            boolean collapsed = needs.known() && needs.collapsed();
            boolean crisis = needs.known() && needs.inCrisis();
            if (!Townstead.attentionRespectEnabled()) {
                return new Facts(sleeping, panicking, other, collapsed, crisis, false, false, false, false);
            }
            boolean working = false;
            if (Townstead.scheduleRespectEnabled()) {
                TownsteadSnapshot snapshot = Townstead.snapshot(villager, ttl);
                working = snapshot.live() && !snapshot.villager().isEmpty() && snapshot.villager().schedule().working();
            }
            boolean visiting = false;
            if (Townstead.system(dev.otectus.mcaconversations.compat.TownsteadSystems.HANGOUTS)) {
                String hangout = Townstead.hangout(villager).state();
                visiting = "traveling".equals(hangout) || "present".equals(hangout);
            }
            boolean locked = false;
            try {
                locked = Townstead.has(TownsteadCapability.REACTION_LOCK)
                        && Townstead.bridge().isReactionLocked(villager, villager.level().getGameTime());
            } catch (Throwable ignored) {
                // Unknown is unlocked.
            }
            return new Facts(sleeping, panicking, other, collapsed, crisis,
                    working, needs.worn(), locked, visiting);
        }
    }

    private TownsteadChatPolicy() {
    }

    public static Greeting greeting(Facts f) {
        if (f.sleeping() || f.panicking() || f.otherPlayersDialogue() || f.collapsed() || f.crisis()) {
            return Greeting.SUPPRESS;
        }
        return f.working() || f.visiting() ? Greeting.BRIEF : Greeting.NORMAL;
    }

    /**
     * True when an addressed chat topic of this depth should be deferred with a line rather than
     * opened (spec §13.3). A collapsed or desperate villager opens nothing beyond small talk; one at
     * work or worn out puts off the long and personal conversations and still answers quick ones.
     */
    public static boolean defersTopic(Facts f, DepthClass depth) {
        if (depth == null || depth == DepthClass.QUICK || depth == DepthClass.SERVICE) {
            return false;
        }
        if (f.collapsed() || f.crisis()) {
            return true;
        }
        return (f.working() || f.tired() || f.visiting())
                && (depth == DepthClass.DEEP || depth == DepthClass.RELATIONSHIP);
    }

    /**
     * False for a villager who should not answer a message shouted to the crowd (spec §13.4). A
     * villager in a survival crisis is not drawn into chatter either: ambient talk must never keep
     * them from relief.
     */
    public static boolean ambientEligible(Facts f) {
        return !(f.sleeping() || f.panicking() || f.collapsed() || f.crisis() || f.reactionLocked());
    }

    /** Multiplier on an ambient reply's score: an at-work or out-visiting villager is a less likely responder. */
    public static double ambientWeight(Facts f) {
        return f.working() || f.visiting() ? WORKING_AMBIENT_WEIGHT : 1.0D;
    }

    /**
     * True when attention may face the villager but must not stop them: a crisis needs relief, and a
     * hangout visit must keep its walk target and its seat. Chat-side work shifts keep their own rule.
     */
    public static boolean lookOnly(Facts f) {
        return f.crisis() || f.visiting();
    }

    /** One held villager's Townstead facts and the game tick they were read. */
    private record HeldFacts(long at, Facts facts) {
    }
}
