package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * Tells Townstead when a typed-chat conversation opens and closes (Townstead spec §12.5), so its
 * {@code in_dialogue_with_player} and {@code dialogue_just_ended} tags are true for chat as well as
 * for its own dialogue screen — with one owner per villager (plan "Assign one owner to each
 * interaction").
 *
 * <h2>Ownership</h2>
 *
 * <p>Townstead's dialogue tracker is keyed by villager: opening again overwrites the player and the
 * starting heart measurement, and its close does not check that the closing player owns the open
 * dialogue. So ownership is kept here, before either call:
 *
 * <ul>
 *   <li>a villager already in Townstead's own RPG dialogue (seen through its {@code DialogueOpenedEvent}
 *       on API v1) is not opened again by chat;</li>
 *   <li>a villager another player is chatting with is not opened for a second player;</li>
 *   <li>a close is sent only for the dialogue this player opened, and a close that names a villager
 *       closes only if that villager is still the player's current one, so a late or superseded close
 *       can never end a newer conversation.</li>
 * </ul>
 *
 * <p>Townstead's own open and close events are observed for bookkeeping and never echoed back into
 * another open call. Every open carries a token, so a stale close can be recognised. Entities are
 * held weakly: a villager or player that unloads is not kept alive by a conversation nobody closed.
 */
public final class TownsteadDialogueTracking {

    private record Open(UUID villagerId, long token, WeakReference<Entity> villager, WeakReference<ServerPlayer> player) {
    }

    /** Player to the chat dialogue this mod opened for them. */
    private static final Map<UUID, Open> OPEN = new ConcurrentHashMap<>();
    /** Villager to the player whose chat dialogue this mod opened with it. */
    private static final Map<UUID, UUID> OWNER = new ConcurrentHashMap<>();
    /** Villagers in Townstead's own dialogue screen, to the player there, as Townstead reported. */
    private static final Map<UUID, UUID> NATIVE = new ConcurrentHashMap<>();
    private static final AtomicLong TOKENS = new AtomicLong();

    private TownsteadDialogueTracking() {
    }

    /** This player is now talking to this villager in chat. */
    public static void open(ServerPlayer player, Entity villager) {
        if (player == null || villager == null || !Townstead.dialogueTrackingEnabled()
                || !Townstead.has(TownsteadCapability.TRACK_DIALOGUE)) {
            return;
        }
        UUID playerId = player.getUUID();
        UUID villagerId = villager.getUUID();
        Open current = OPEN.get(playerId);
        if (current != null && current.villagerId().equals(villagerId)) {
            return;
        }
        if (current != null) {
            close(playerId);
        }
        if (!mayOpen(villagerId, playerId)) {
            return; // Townstead's own screen, or another player's chat, owns this villager
        }
        Open opened = new Open(villagerId, TOKENS.incrementAndGet(), new WeakReference<>(villager),
                new WeakReference<>(player));
        OPEN.put(playerId, opened);
        OWNER.put(villagerId, playerId);
        try {
            Townstead.bridge().dialogueOpen(villager, player, villager.level().getGameTime());
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Townstead dialogueOpen failed", t);
        }
    }

    /**
     * Whether chat may tell Townstead it opened a dialogue for this pair: not while Townstead's own
     * screen holds the villager, and not over another player's chat. Pure over the two ownership maps.
     */
    static boolean mayOpen(UUID villagerId, UUID playerId) {
        if (NATIVE.containsKey(villagerId)) {
            return false;
        }
        UUID owner = OWNER.get(villagerId);
        return owner == null || owner.equals(playerId);
    }

    /** This player's chat conversation, if any, has ended. */
    public static void close(UUID playerId) {
        Open open = playerId == null ? null : OPEN.remove(playerId);
        if (open == null) {
            return;
        }
        OWNER.remove(open.villagerId(), playerId);
        Entity villager = open.villager().get();
        ServerPlayer player = open.player().get();
        if (villager == null || player == null) {
            return;
        }
        try {
            Townstead.bridge().dialogueClose(villager, player, villager.level().getGameTime());
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Townstead dialogueClose failed", t);
        }
    }

    /**
     * Closes this player's chat dialogue only if it is still with {@code villagerId}: a close that
     * arrives after the player moved on to someone else is stale and does nothing.
     */
    public static void close(UUID playerId, UUID villagerId) {
        Open open = playerId == null ? null : OPEN.get(playerId);
        if (open != null && open.villagerId().equals(villagerId)) {
            close(playerId);
        }
    }

    /** The villager is gone (died, unloaded): close whichever chat dialogue holds it. */
    public static void villagerGone(UUID villagerId) {
        if (villagerId == null) {
            return;
        }
        NATIVE.remove(villagerId);
        UUID owner = OWNER.get(villagerId);
        if (owner != null) {
            close(owner, villagerId);
        }
    }

    /**
     * Closes every conversation the predicate says has lapsed — a sticky window that ran out without a
     * farewell, for one. Called on a slow cadence; the predicate gets the player and villager ids.
     */
    public static void sweep(BiPredicate<UUID, UUID> lapsed) {
        sweep(player -> true, lapsed);
    }

    /** As above for the players {@code due} selects: the tick handler spreads players across ticks. */
    public static void sweep(Predicate<UUID> due, BiPredicate<UUID, UUID> lapsed) {
        if (OPEN.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, Open> entry : OPEN.entrySet()) {
            if (!due.test(entry.getKey())) {
                continue;
            }
            Open open = entry.getValue();
            Entity villager = open.villager().get();
            ServerPlayer player = open.player().get();
            if (villager == null || player == null || !villager.isAlive() || player.hasDisconnected()
                    || villager.level() != player.level()
                    || lapsed.test(entry.getKey(), open.villagerId())) {
                close(entry.getKey());
            }
        }
    }

    /**
     * Townstead reported a dialogue opening or closing. An open this mod caused (the chat owner) is its
     * own echo and is ignored; any other open is Townstead's RPG screen taking the villager, which
     * chat then leaves alone until Townstead reports it closed.
     */
    public static void observe(MinecraftServer server, TownsteadSignal signal) {
        if (signal == null || !signal.hasSubject()) {
            return;
        }
        UUID villager = signal.subject();
        UUID player = signal.player();
        switch (signal.kind()) {
            case DIALOGUE_OPENED -> {
                if (!player.equals(OWNER.get(villager))) {
                    NATIVE.put(villager, player);
                }
            }
            case DIALOGUE_CLOSED -> NATIVE.remove(villager, player);
            case DIED -> villagerGone(villager);
            default -> {
            }
        }
    }

    /** The villager this player is tracked as talking to, for diagnostics and tests. */
    public static Optional<UUID> openWith(UUID playerId) {
        return Optional.ofNullable(OPEN.get(playerId)).map(Open::villagerId);
    }

    /** Whether Townstead's own dialogue screen holds this villager, as last reported. */
    public static boolean nativelyOpen(UUID villagerId) {
        return villagerId != null && NATIVE.containsKey(villagerId);
    }

    /** Counts for the status command: chat dialogues open, and villagers in Townstead's screen. */
    public static int[] counts() {
        return new int[] {OPEN.size(), NATIVE.size()};
    }

    /** Server stop: forget everything without calling out, since Townstead is stopping too. */
    public static void reset() {
        OPEN.clear();
        OWNER.clear();
        NATIVE.clear();
    }

    /** Test seam: Townstead reports its own screen opening. */
    static void nativeOpenForTest(UUID villager, UUID player) {
        NATIVE.put(villager, player);
    }

    /** Test seam: record a chat ownership without a bridge call. */
    static void ownForTest(UUID villager, UUID player) {
        OWNER.put(villager, player);
    }
}
