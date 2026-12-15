package dev.otectus.mcaconversations.expression;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.emotecraft.EmotecraftEmoteObserver;
import dev.otectus.mcaconversations.conversation.ContentOperation;
import dev.otectus.mcaconversations.conversation.ConversationPresence;
import dev.otectus.mcaconversations.conversation.RelationshipBand;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Villagers answering a player's own emote (handoff §9.4): a wave gets a nod or a wave back, a clap gets a
 * clap. An optional extension, off unless {@code [expressions] playerEmoteResponses} is on, and only as
 * reliable as its source — Emotecraft's server-side emote event, read by
 * {@link EmotecraftEmoteObserver}. Server thread only.
 *
 * <h2>What has to be true</h2>
 *
 * <ul>
 *   <li>The emote came from a connected player, as Emotecraft's server identified the connection; it
 *       was not forced on them by another mod; and the player is visible: alive, not a spectator, not
 *       invisible, not asleep, and not in a conversation already.</li>
 *   <li>A rule names that emote's UUID ({@code player_emote_observed}, {@code when.player_emote}). An
 *       emote nothing maps is ignored before any villager is looked at; a name is never evidence.</li>
 *   <li>One villager answers, at most: the one the player is looking at first, then the nearest, within
 *       {@code playerEmoteRadius} blocks. It must know the player ({@link #FAMILIAR} bands — never a
 *       stranger, never a quarrel), be free (in nobody's conversation, and past every gate a gesture
 *       has: alive, adult or child but not a baby, not busy, panicking, fighting or asleep, no Townstead
 *       reaction lock), and see the player (one line-of-sight test, made last).</li>
 *   <li>It is an ambient gesture: the villager's ambient cooldown and the player's ambient budget are
 *       the ones greetings use, spent only when it plays, so neither emote spam nor a crowd of
 *       villagers can turn a square into a wave-off. A player's emotes are answered at most once per
 *       {@code playerEmoteCooldownTicks}, whatever the outcome.</li>
 * </ul>
 *
 * <p>The answer is this mod's own gesture, never an Emotecraft emote, so it can never be observed and
 * answered in turn: propagation stops at one. It changes no hearts, quest, reputation or need.
 */
public final class PlayerEmoteResponses {

    /** Observations handed to the director per server tick, at most. */
    static final int MAX_PER_TICK = 16;
    /** Villagers considered for one observation, at most. */
    static final int MAX_CANDIDATES = 8;
    /** A villager this player knows: acquaintances and closer. Strangers and quarrels never answer. */
    static final Set<String> FAMILIAR = Set.of(RelationshipBand.ACQUAINTANCE.key(), RelationshipBand.FRIEND.key(),
            RelationshipBand.CONFIDANT.key(), RelationshipBand.PARTNER.key(), RelationshipBand.FAMILY.key());
    /** Wider than the attention cone: an emote is aimed at someone, not stared at them. */
    static final double FACING_DOT = 0.9D;
    private static final int MAX_TRACKED_PLAYERS = 1024;

    private static final Map<UUID, Long> LAST_ANSWERED = new HashMap<>();

    private PlayerEmoteResponses() {
    }

    /** Whether {@code band} is one whose villager may answer a player's emote. */
    public static boolean familiar(String band) {
        return band != null && FAMILIAR.contains(band);
    }

    /** Every tick, from the director: what Emotecraft reported since the last tick, a bounded number. */
    static void drain(MinecraftServer server, long now) {
        List<EmotecraftEmoteObserver.Observation> observed = EmotecraftEmoteObserver.drain(MAX_PER_TICK);
        if (observed.isEmpty()) {
            return;
        }
        for (EmotecraftEmoteObserver.Observation observation : observed) {
            try {
                observe(server, observation, now);
            } catch (Throwable t) {
                ExpressionDirector.STATS.count("emote_failed");
            }
        }
    }

    private static void observe(MinecraftServer server, EmotecraftEmoteObserver.Observation observation, long now) {
        ExpressionDirector.STATS.count("emote_observed");
        if (!McaConversationsConfig.playerEmoteResponses() || !McaConversationsConfig.expressionsEnabled()
                || !McaConversationsConfig.ambientExpressionsEnabled()
                || McaConversationsConfig.expressionBackend() != ExpressionPolicy.Backend.NATIVE) {
            ExpressionDirector.STATS.count("emote_responses_off");
            return;
        }
        ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(observation.player());
        if (player == null) {
            // Not a connected player: an emote Emotecraft played on something else, or a stale id.
            ExpressionDirector.STATS.count("emote_not_a_player");
            return;
        }
        if (EmotecraftEmoteObserver.forced(player.getUUID())) {
            ExpressionDirector.STATS.count("emote_forced");
            return;
        }
        if (!player.isAlive() || player.isSpectator() || player.isInvisible() || player.isSleeping()) {
            ExpressionDirector.STATS.count("emote_player_unseen");
            return;
        }
        if (!coolDown(player.getUUID(), now, McaConversationsConfig.playerEmoteCooldownTicks())) {
            ExpressionDirector.STATS.count("emote_player_cooldown");
            return;
        }
        if (!mapped(ContentOperation.bundle().expressions(), observation.emote())) {
            ExpressionDirector.STATS.count("emote_unmapped");
            return;
        }
        if (ConversationPresence.ofPlayer(player.getUUID()).isPresent()) {
            ExpressionDirector.STATS.count("emote_player_in_conversation");
            return;
        }
        for (Entity villager : candidates(player, McaConversationsConfig.playerEmoteRadius())) {
            if (ExpressionDirector.respondToEmote(villager, player, observation.emote())) {
                ExpressionDirector.STATS.count("emote_answered");
                return;
            }
        }
        ExpressionDirector.STATS.count("emote_no_responder");
    }

    /**
     * Records an answered observation for this player unless the last one is too recent. Spent before any
     * villager is looked at, so a player spamming one emote costs the server one scan per cooldown.
     */
    static boolean coolDown(UUID player, long now, int cooldownTicks) {
        Long last = LAST_ANSWERED.get(player);
        if (last != null && now - last < cooldownTicks && now >= last) {
            return false;
        }
        if (LAST_ANSWERED.size() >= MAX_TRACKED_PLAYERS && !LAST_ANSWERED.containsKey(player)) {
            LAST_ANSWERED.clear();
        }
        LAST_ANSWERED.put(player, now);
        return true;
    }

    /** Whether any enabled rule answers this emote. */
    static boolean mapped(ExpressionCatalog catalog, UUID emote) {
        if (emote == null) {
            return false;
        }
        for (ExpressionRule rule : catalog.rules(ExpressionTrigger.PLAYER_EMOTE_OBSERVED)) {
            if (rule.when().playerEmotes().contains(emote)) {
                return true;
            }
        }
        return false;
    }

    /**
     * MCA villagers within {@code radius}: the one being faced first, then by distance, then by uuid. Never a raider's
     * hidden person (MCA: Mob Compatibility), who does not answer a player's emote.
     */
    private static List<Entity> candidates(ServerPlayer player, double radius) {
        ServerLevel level = player.serverLevel();
        double r2 = radius * radius;
        List<Entity> nearby = new ArrayList<>(level.getEntities((Entity) null, player.getBoundingBox().inflate(radius),
                entity -> entity.isAlive() && McaCompat.isMcaVillager(entity)
                        && !dev.otectus.mcaconversations.compat.mobcompat.MobCompatPersons.isNonSocialPerson(entity)
                        && entity.distanceToSqr(player) <= r2));
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);
        nearby.sort(Comparator.<Entity>comparingInt(entity -> facing(eye, look, entity.getEyePosition()) ? 0 : 1)
                .thenComparingDouble(entity -> entity.distanceToSqr(player))
                .thenComparing(Entity::getUUID));
        return nearby.size() > MAX_CANDIDATES ? nearby.subList(0, MAX_CANDIDATES) : nearby;
    }

    /** Within the wide cone in front of the player. */
    static boolean facing(Vec3 eye, Vec3 look, Vec3 target) {
        Vec3 to = target.subtract(eye);
        double length = to.length();
        return length > 1.0E-4 && look.dot(to.scale(1.0D / length)) > FACING_DOT;
    }

    static void forget(UUID player) {
        if (player != null) {
            LAST_ANSWERED.remove(player);
        }
    }

    static void reset() {
        LAST_ANSWERED.clear();
    }

    /**
     * {@code /conversations expressions status}: whether answers are on, and — either way, so a server can
     * be checked before the switch is flipped — whether Emotecraft's server emote event is bound.
     */
    public static String status() {
        String observer = switch (EmotecraftEmoteObserver.state()) {
            case ACTIVE -> EmotecraftEmoteObserver.detail() + " (" + EmotecraftEmoteObserver.counters() + ")";
            case ABSENT -> "unavailable: " + EmotecraftEmoteObserver.detail() + ", so no player emote is observed";
            case UNAVAILABLE -> "unavailable: " + EmotecraftEmoteObserver.detail();
            case NOT_INSTALLED -> "not installed yet";
        };
        return (McaConversationsConfig.playerEmoteResponses() ? "on" : "off ([expressions] playerEmoteResponses)")
                + "; observer " + observer;
    }
}
