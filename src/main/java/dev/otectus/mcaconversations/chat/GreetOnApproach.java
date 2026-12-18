package dev.otectus.mcaconversations.chat;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.chat.VillagerFinder.VillagerCandidate;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.personality.Personalities;
import dev.otectus.mcaconversations.scene.InitiativeGate;
import dev.otectus.mcaconversations.scene.InitiativePlanner;
import dev.otectus.mcaconversations.scene.ScenePurpose;
import dev.otectus.mcaconversations.state.MemoryIds;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Proactive greeting (spec §15 Phase 4, {@code chatModeGreetOnApproach}): a villager <em>may</em>
 * greet an opted-in player on the scan tick the player <em>enters</em> its hearing radius — never
 * merely for being inside it (edge detection, so standing in the square doesn't re-trigger).
 *
 * <p>Whether a villager greets is a per-(villager, player, day) coin flip: {@code chatModeGreetChance}
 * scaled by personality (the peppy farmer usually says hi; the shy librarian rarely does), hashed
 * deterministically so leaving and re-entering the radius can never re-roll — but tomorrow's roll is a
 * fresh one. The hail itself is a genuine hello (the pool {@link GreetingPolicy} chooses for the pair's
 * relationship), tracked by its own {@code chatgreet.today} memory so it never consumes the GUI's
 * ask-how-you've-been budget.
 * At most one villager (the nearest eligible) greets per scan per player. Server thread only; scan
 * cadence is owned by the tick handler.
 *
 * <p><b>Since 1.5.0 this scan carries two things.</b> Before the greeting roll, each newly-entered
 * villager is asked whether it has something real to raise — a promise come due, an unacknowledged
 * rupture, a thread left open, a situation of its own that has changed (see
 * {@link InitiativePlanner}). If it has, that is what it says <em>instead</em> of hello: the same one
 * line, carrying something rather than nothing. The two halves keep separate switches and separate
 * budgets, so turning greetings off does not silence a due promise and vice versa.
 */
public final class GreetOnApproach {

    /** Daily proactive-hail budget, per villager→player (distinct from the checkin greet.today). */
    private static final String GREET_MEMORY = "mcaconversations.chatgreet.today";

    /** Half a Minecraft day, matching the checkin cooldown convention in {@code greet.json}. */
    private static final long GREET_MEMORY_TICKS = 12000L;

    /** Outgoing personalities greet more, reserved ones less (multiplier on {@code chatModeGreetChance}). */
    private static final Map<String, Double> PERSONALITY_WEIGHT = Map.ofEntries(
            Map.entry("friendly", 1.5),
            Map.entry("peppy", 1.5),
            Map.entry("flirty", 1.5),
            Map.entry("confident", 1.5),
            Map.entry("athletic", 1.5),
            Map.entry("extroverted", 1.5),
            Map.entry("shy", 0.5),
            Map.entry("introverted", 0.5),
            Map.entry("gloomy", 0.5),
            Map.entry("grumpy", 0.5),
            Map.entry("crabby", 0.5),
            Map.entry("lazy", 0.5),
            Map.entry("relaxed", 0.5),
            Map.entry("odd", 0.5),
            Map.entry("anxious", 0.5));

    /** Villagers each player was already near at the previous scan (edge-detection baseline). */
    private static final Map<UUID, Set<UUID>> INSIDE_LAST_SCAN = new ConcurrentHashMap<>();

    /**
     * When any villager last greeted each player (Stability spec §10.1). Crossing a busy square should
     * get a greeting, not one from every villager the scan passes; each villager's own once-a-day
     * limit still applies on top of this.
     */
    private static final Map<UUID, Long> LAST_AMBIENT_GREET = new ConcurrentHashMap<>();

    private GreetOnApproach() {
    }

    /** One scan over all online players. Caller gates on the config flags and the tick cadence. */
    public static void scan(MinecraftServer server) {
        scan(server, player -> true);
    }

    /**
     * One scan over the online players {@code due} selects. The tick handler passes the players whose
     * turn it is this tick, so each player is still scanned once per 40 ticks but the server never
     * scans all of them on the same tick (feedback remediation WP-D2).
     */
    public static void scan(MinecraftServer server, java.util.function.Predicate<UUID> due) {
        double radius = McaConversationsConfig.chatModeRadius();
        long now = server.overworld().getGameTime();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!due.test(player.getUUID())) {
                continue;
            }
            if (player.hasDisconnected() || !player.isAlive() || player.isSpectator()) {
                continue;
            }
            if (!ChatModeDispatcher.isOptedIn(player)) {
                INSIDE_LAST_SCAN.remove(player.getUUID());
                continue;
            }
            scanPlayer(player, radius, now);
        }
    }

    private static void scanPlayer(ServerPlayer player, double radius, long now) {
        List<VillagerCandidate> candidates = VillagerFinder.candidates(player, radius);
        Set<UUID> current = new HashSet<>(candidates.size());
        for (VillagerCandidate c : candidates) {
            current.add(c.entity().getUUID());
        }
        Set<UUID> entered = newlyEntered(INSIDE_LAST_SCAN.get(player.getUUID()), current);
        INSIDE_LAST_SCAN.put(player.getUUID(), current);
        if (entered.isEmpty()) {
            return;
        }

        double baseChance = McaConversationsConfig.chatModeGreetChance();
        boolean greetingsOn = McaConversationsConfig.COMMON.chatModeGreetOnApproach.get();
        long gameDay = WorldClock.gameDay(player.level());

        // Nearest newly-entered villager that has something to say; at most one speaker per scan
        // per player, whichever of the two things they end up saying.
        for (VillagerCandidate c : candidates) { // already nearest-first
            if (!entered.contains(c.entity().getUUID())
                    || !dev.otectus.mcaconversations.compat.Townstead.canTalk(c.entity())) {
                continue;
            }
            double mobCompatGreet = dev.otectus.mcaconversations.compat.mobcompat.MobCompatTendencies
                    .greetMultiplier(c.entity());
            if (mobCompatGreet <= 0.0D) {
                continue;
            }
            // Something real outranks a hello. It is the same single line either way, so a villager
            // who is owed torches leads with the torches rather than spending the moment on "morning"
            // and leaving the promise for the player to remember. Its own budget, gate and cooldown
            // live in InitiativeGate, so this cannot make the world any more talkative than it was.
            if (InitiativePlanner.tryRaise(c.entity(), player, gameDay, now)) {
                return;
            }
            if (!greetingsOn) {
                continue;
            }
            String memoryId = MemoryIds.playerScoped(GREET_MEMORY, player.getUUID());
            if (McaCompat.hasMemory(c.entity(), memoryId)) {
                continue; // already hailed this player today
            }
            Long lastGreet = LAST_AMBIENT_GREET.get(player.getUUID());
            if (lastGreet != null && now - lastGreet < McaConversationsConfig.ambientPlayerCooldownTicks()) {
                continue; // another villager greeted this player moments ago
            }
            dev.otectus.mcaconversations.conversation.SocialFacts facts =
                    dev.otectus.mcaconversations.conversation.Relationships.facts(c.entity(), player);
            double weight = personalityWeight(McaCompat.getPersonality(c.entity()).orElse(""))
                    * mobCompatGreet
                    * GreetingPolicy.frequency(
                            dev.otectus.mcaconversations.conversation.SocialPolicy.band(facts,
                                    McaConversationsConfig.socialThresholds(),
                                    McaConversationsConfig.relationshipAwareDialogue()),
                            dev.otectus.mcaconversations.conversation.SocialPolicy.contact(facts));
            if (!rollGreet(c.entity().getUUID(), player.getUUID(), gameDay, baseChance * weight)) {
                continue; // not the greeting type today — no memory spent, tomorrow re-rolls
            }
            // What the villager is doing right now decides whether the hello plays at all, after the
            // roll and before the day's memory is spent: a suppressed greeting keeps its chance.
            TownsteadChatPolicy.Greeting greeting =
                    TownsteadChatPolicy.greeting(TownsteadChatPolicy.Facts.of(c.entity(), player));
            if (greeting == TownsteadChatPolicy.Greeting.SUPPRESS) {
                continue;
            }
            // Mute, what the villager is in the middle of, and the short real-time cooldown are
            // all one policy and live in one place. A hail is a bark rather than a full initiative,
            // so it does not spend the day's one chance to raise something that needs an answer.
            if (InitiativeGate.decide(c.entity(), player, ScenePurpose.GREETING, false,
                    InitiativeGate.Weight.BARK, gameDay, now).refused()) {
                continue;
            }
            ChatModeDispatcher.proactiveGreet(c, player, now, greeting == TownsteadChatPolicy.Greeting.BRIEF);
            LAST_AMBIENT_GREET.put(player.getUUID(), now);
            InitiativeGate.record(c.entity(), player, ScenePurpose.GREETING,
                    InitiativeGate.Weight.BARK, gameDay, now);
            McaCompat.remember(c.entity(), memoryId, GREET_MEMORY_TICKS);
            return;
        }
    }

    /** Multiplier on the greet chance for this personality (1.0 for unknown/neutral ones). */
    static double personalityWeight(String personality) {
        String canonical = Personalities.canonical(personality);
        if (canonical.isEmpty()) {
            return 1.0;
        }
        return PERSONALITY_WEIGHT.getOrDefault(canonical, 1.0);
    }

    /**
     * Pure, deterministic per-(villager, player, day) greet roll: a splitmix64-style hash mapped to
     * [0,1) and compared to {@code effectiveChance}. Same inputs → same answer all day (leaving and
     * re-entering the radius cannot re-roll); a new day is a fresh flip.
     */
    static boolean rollGreet(UUID villager, UUID player, long gameDay, double effectiveChance) {
        if (effectiveChance >= 1.0) {
            return true;
        }
        if (effectiveChance <= 0.0) {
            return false;
        }
        long h = villager.getMostSignificantBits()
                ^ Long.rotateLeft(villager.getLeastSignificantBits(), 17)
                ^ Long.rotateLeft(player.getMostSignificantBits(), 31)
                ^ player.getLeastSignificantBits()
                ^ (gameDay * 0x9E3779B97F4A7C15L);
        h += 0x9E3779B97F4A7C15L;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h ^= (h >>> 31);
        double unit = (h >>> 11) * 0x1.0p-53; // uniform [0,1)
        return unit < effectiveChance;
    }

    /**
     * Pure edge detection: the ids in {@code current} that were not in {@code previous} (null previous
     * = first scan for this player: everyone present counts as newly entered, so a fresh login near a
     * villager still gets one greeting attempt).
     */
    static Set<UUID> newlyEntered(Set<UUID> previous, Set<UUID> current) {
        if (current.isEmpty()) {
            return Set.of();
        }
        if (previous == null || previous.isEmpty()) {
            return current;
        }
        Set<UUID> entered = new HashSet<>();
        for (UUID id : current) {
            if (!previous.contains(id)) {
                entered.add(id);
            }
        }
        return entered;
    }

    /** Forgets proximity edges when the server stops. */
    public static void reset() {
        INSIDE_LAST_SCAN.clear();
        LAST_AMBIENT_GREET.clear();
    }

    /** Drops a player's tracking on logout (mirrors {@code ChatModeSession.clear}). */
    public static void clear(UUID playerId) {
        INSIDE_LAST_SCAN.remove(playerId);
        LAST_AMBIENT_GREET.remove(playerId);
    }
}
