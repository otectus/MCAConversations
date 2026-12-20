package dev.otectus.mcaconversations.chat;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.chat.VillagerFinder.VillagerCandidate;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatPersons;
import dev.otectus.mcaconversations.conversation.DeliveryIntent;
import dev.otectus.mcaconversations.personality.Personalities;
import dev.otectus.mcaconversations.scene.InitiativeGate;
import dev.otectus.mcaconversations.scene.InitiativePlanner;
import dev.otectus.mcaconversations.scene.ScenePurpose;
import dev.otectus.mcaconversations.state.MemoryIds;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Coordinated crowd-aware proximity greeting and initiative scan ({@code chatModeGreetOnApproach}).
 *
 * <p>Applies ONE shared per-recipient cooldown ({@code ambientPlayerCooldownTicks}) and ONE
 * per-recipient pending reservation across both full initiatives and ordinary approach greetings,
 * chooses at most one best eligible speaker with fair rotation and UUID tie-breaking, and commits
 * cooldowns and greeting memory atomically on actual delivery rather than at dispatch.
 */
public final class GreetOnApproach {

    /** Daily proactive-hail budget, per villager->player (distinct from the checkin greet.today). */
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

    /** Kept in sync with {@link InitiativeGate} shared per-recipient cooldown. */
    private static final Map<UUID, Long> LAST_AMBIENT_GREET = new ConcurrentHashMap<>();

    private GreetOnApproach() {
    }

    public static void scan(MinecraftServer server) {
        scan(server, player -> true);
    }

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
        UUID playerId = player.getUUID();
        List<VillagerCandidate> candidates = VillagerFinder.candidates(player, radius);
        Set<UUID> current = new HashSet<>(candidates.size());
        for (VillagerCandidate c : candidates) {
            current.add(c.entity().getUUID());
        }
        Set<UUID> entered = newlyEntered(INSIDE_LAST_SCAN.get(playerId), current);
        INSIDE_LAST_SCAN.put(playerId, current);
        if (entered.isEmpty()) {
            return;
        }

        // Single shared gate before inspecting any crowd candidate: if this player already has an
        // unsolicited line in flight or heard one inside ambientPlayerCooldownTicks, stay quiet.
        if (!McaConversationsConfig.enableSocialInitiative()) {
            InitiativeGate.recordTrace(playerId, now, "approach", "all", false, "enableSocialInitiative=false");
            return;
        }
        if (InitiativePlanner.hasPlayerPendingReservation(playerId, now)
                || InitiativeGate.isPlayerOnSharedCooldown(playerId, now)) {
            InitiativeGate.recordTrace(playerId, now, "approach", "all", false, "shared_player_cooldown_or_pending");
            return;
        }
        Long lastGreet = LAST_AMBIENT_GREET.get(playerId);
        if (lastGreet != null && now >= lastGreet && now - lastGreet < McaConversationsConfig.ambientPlayerCooldownTicks()) {
            InitiativeGate.recordTrace(playerId, now, "approach", "all", false, "ambient_player_cooldown");
            return;
        }

        List<VillagerCandidate> eligible = new ArrayList<>();
        for (VillagerCandidate c : candidates) {
            if (!entered.contains(c.entity().getUUID())) {
                continue;
            }
            if (!dev.otectus.mcaconversations.compat.Townstead.canTalk(c.entity())) {
                continue;
            }
            if (MobCompatPersons.isNonSocialPerson(c.entity())) {
                continue;
            }
            Optional<Boolean> maySocialize = MobCompatBridge.maySocialize(c.entity(), player);
            if (maySocialize.isPresent() && !maySocialize.get()) {
                continue;
            }
            double mobCompatGreet = dev.otectus.mcaconversations.compat.mobcompat.MobCompatTendencies
                    .greetMultiplier(c.entity());
            if (mobCompatGreet <= 0.0D) {
                continue;
            }
            eligible.add(c);
        }
        if (eligible.isEmpty()) {
            return;
        }

        // Fair rotation + stable tie-break: prefer speakers other than the last one who spoke,
        // then nearest distance, then UUID order.
        UUID lastSpeaker = InitiativeGate.lastSpeakerFor(playerId).orElse(null);
        eligible.sort(Comparator
                .comparing((VillagerCandidate c) -> c.entity().getUUID().equals(lastSpeaker))
                .thenComparingDouble(c -> c.entity().distanceToSqr(player))
                .thenComparing(c -> c.entity().getUUID()));

        long gameDay = WorldClock.gameDay(player.level());

        // Pass 1: choose the single highest-priority initiative across all eligible newly-entered
        // candidates (never draining a backlog one NPC per scan without shared cooldown).
        VillagerCandidate bestInitCandidate = null;
        ScenePurpose bestPurpose = null;
        for (VillagerCandidate c : eligible) {
            Optional<InitiativePlanner.Opening> opening = InitiativePlanner.find(c.entity(), player, gameDay);
            if (opening.isEmpty()) {
                continue;
            }
            ScenePurpose purpose = opening.get().purpose();
            if (InitiativeGate.decide(c.entity(), player, purpose, false,
                    InitiativeGate.Weight.FULL, gameDay, now).refused()) {
                continue;
            }
            if (bestPurpose == null || purpose.interruptionCost() < bestPurpose.interruptionCost()) {
                bestPurpose = purpose;
                bestInitCandidate = c;
            }
        }
        if (bestInitCandidate != null
                && InitiativePlanner.tryRaise(bestInitCandidate.entity(), player, gameDay, now)) {
            return;
        }

        // Pass 2: ordinary approach greeting (at most one speaker, atomic reservation on delivery).
        if (!McaConversationsConfig.COMMON.chatModeGreetOnApproach.get()) {
            return;
        }
        double baseChance = McaConversationsConfig.chatModeGreetChance();
        for (VillagerCandidate c : eligible) {
            String memoryId = MemoryIds.playerScoped(GREET_MEMORY, playerId);
            if (McaCompat.hasMemory(c.entity(), memoryId)) {
                continue;
            }
            double mobCompatGreet = dev.otectus.mcaconversations.compat.mobcompat.MobCompatTendencies
                    .greetMultiplier(c.entity());
            dev.otectus.mcaconversations.conversation.SocialFacts facts =
                    dev.otectus.mcaconversations.conversation.Relationships.facts(c.entity(), player);
            double weight = personalityWeight(McaCompat.getPersonality(c.entity()).orElse(""))
                    * mobCompatGreet
                    * GreetingPolicy.frequency(
                            dev.otectus.mcaconversations.conversation.SocialPolicy.band(facts,
                                    McaConversationsConfig.socialThresholds(),
                                    McaConversationsConfig.relationshipAwareDialogue()),
                            dev.otectus.mcaconversations.conversation.SocialPolicy.contact(facts));
            if (!rollGreet(c.entity().getUUID(), playerId, gameDay, baseChance * weight)) {
                continue;
            }
            TownsteadChatPolicy.Greeting greeting =
                    TownsteadChatPolicy.greeting(TownsteadChatPolicy.Facts.of(c.entity(), player));
            if (greeting == TownsteadChatPolicy.Greeting.SUPPRESS) {
                continue;
            }
            InitiativeGate.Decision gateDecision = InitiativeGate.decide(c.entity(), player, ScenePurpose.GREETING,
                    false, InitiativeGate.Weight.BARK, gameDay, now);
            if (gateDecision.refused()) {
                InitiativeGate.recordTrace(playerId, now, "greeting", "greeting", false, gateDecision.reason());
                continue;
            }

            // Reserve atomically before enqueueing; commit memory & cooldown ONLY on actual delivery.
            String pairKey = c.entity().getUUID() + "|" + playerId;
            long token = InitiativePlanner.reserve(pairKey, playerId, now);
            Runnable onDelivered = () -> {
                if (!InitiativePlanner.consumeReservation(pairKey, playerId, token)) {
                    return;
                }
                long deliveredAt = player.getServer() == null ? now
                        : player.getServer().overworld().getGameTime();
                long deliveredDay = player.getServer() == null ? gameDay
                        : WorldClock.gameDay(player.getServer());
                LAST_AMBIENT_GREET.put(playerId, deliveredAt);
                InitiativeGate.record(c.entity(), player, ScenePurpose.GREETING,
                        InitiativeGate.Weight.BARK, deliveredDay, deliveredAt);
                McaCompat.remember(c.entity(), memoryId, GREET_MEMORY_TICKS);
                InitiativeGate.recordTrace(playerId, deliveredAt, "greeting", "greeting", true, "delivered");
            };
            Runnable onDropped = () -> {
                InitiativePlanner.releaseReservation(pairKey, playerId, token);
                InitiativeGate.recordTrace(playerId, now, "greeting", "greeting", false, "dropped_before_delivery");
            };
            ChatModeDispatcher.proactiveGreet(c, player, now, greeting == TownsteadChatPolicy.Greeting.BRIEF,
                    onDelivered, onDropped);
            return;
        }
    }

    /** Pure deterministic crowd selector testable without a running server. */
    public static Optional<UUID> chooseBestSpeaker(List<UUID> orderedByDistance, UUID lastSpeaker) {
        if (orderedByDistance == null || orderedByDistance.isEmpty()) {
            return Optional.empty();
        }
        return orderedByDistance.stream()
                .filter(id -> id != null)
                .min(Comparator
                        .comparing((UUID id) -> id.equals(lastSpeaker))
                        .thenComparingInt(orderedByDistance::indexOf)
                        .thenComparing(Comparator.naturalOrder()));
    }

    /** Multiplier on the greet chance for this personality (1.0 for unknown/neutral ones). */
    static double personalityWeight(String personality) {
        String canonical = Personalities.canonical(personality);
        if (canonical.isEmpty()) {
            return 1.0;
        }
        return PERSONALITY_WEIGHT.getOrDefault(canonical, 1.0);
    }

    /** Pure, deterministic per-(villager, player, day) greet roll. */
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
        double unit = (h >>> 11) * 0x1.0p-53;
        return unit < effectiveChance;
    }

    /** Pure edge detection: ids in {@code current} not present in {@code previous}. */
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

    public static void reset() {
        INSIDE_LAST_SCAN.clear();
        LAST_AMBIENT_GREET.clear();
    }

    public static void clear(UUID playerId) {
        INSIDE_LAST_SCAN.remove(playerId);
        LAST_AMBIENT_GREET.remove(playerId);
    }
}
