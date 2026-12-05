package dev.otectus.mcaconversations.gift;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.chat.ChatModeScheduler;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.Townstead;
import dev.otectus.mcaconversations.compat.TownsteadCapability;
import dev.otectus.mcaconversations.compat.TownsteadNeedsView;
import dev.otectus.mcaconversations.conversation.ConversationOutcomes;
import dev.otectus.mcaconversations.conversation.ConversationSession;
import dev.otectus.mcaconversations.conversation.ReactionSemantic;
import dev.otectus.mcaconversations.state.MemoryIds;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.lang.ref.WeakReference;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Whether an accepted gift actually helped, judged by Townstead rather than guessed (Townstead spec §14).
 *
 * <p>MCA owns acceptance and hearts, and Townstead owns whether food or drink changes a need and by
 * how much. Conversations never fills a need. It reads the needs as the gift is accepted, reads them
 * again a tick later, and only when Townstead's own value improved does it leave a short memory a
 * gratitude line may consult — and play a heart-neutral grateful reaction. A gift that changed nothing
 * claims nothing, and no heart is ever added for it.
 */
public final class GiftNeedObservation {

    /** What an accepted gift was seen to relieve. */
    public enum Relief {
        HUNGER("relieved_hunger"),
        THIRST("relieved_thirst"),
        RECOVERY("helped_recovery");

        private final String key;

        Relief(String key) {
            this.key = key;
        }

        /** The player-scoped villager memory, {@code mcaconversations.gift.<key>}. */
        public String memoryId() {
            return MemoryIds.PREFIX + "gift." + key;
        }
    }

    /** How long "you brought me food when I was starving" stays fresh: a quarter of a day. */
    static final long MEMORY_TICKS = 6000L;

    /** Villager and player with an observation already queued, so a doubled hook observes once. */
    private static final Map<String, Long> PENDING = new ConcurrentHashMap<>();

    /**
     * How long an accepted gift may wait for Townstead to report the villager eating or drinking it.
     * A refuel later than this, or of another item, is not this gift's doing.
     */
    static final long ATTRIBUTION_TICKS = 200L;

    /** Accepted gifts awaiting Townstead's refuel event, by villager. */
    private static final Map<UUID, java.util.List<Given>> AWAITING = new ConcurrentHashMap<>();

    /** One accepted gift: who gave what, and when. */
    record Given(UUID player, String item, long at) {
    }

    private GiftNeedObservation() {
    }

    /** Called as MCA accepts a gift. */
    public static void onAccepted(Entity villager, ServerPlayer player) {
        onAccepted(villager, player, "");
    }

    /**
     * Called as MCA accepts a gift. With Townstead's event feed live the authoritative before and after
     * readings arrive with its refuel event, which {@link #onRefueled} correlates; otherwise the second
     * read is queued for the next tick, as before 1.8.2.
     */
    public static void onAccepted(Entity villager, ServerPlayer player, String item) {
        if (villager == null || player == null || !Townstead.giftNeedObservationEnabled()
                || !Townstead.has(TownsteadCapability.READ_NEEDS)) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        long now = server.overworld().getGameTime();
        if (Townstead.eventsLive() && item != null && !item.isEmpty()) {
            AWAITING.compute(villager.getUUID(), (id, list) -> {
                java.util.List<Given> next = new java.util.ArrayList<>(list == null ? java.util.List.of() : list);
                next.removeIf(given -> now - given.at() > ATTRIBUTION_TICKS);
                next.add(new Given(player.getUUID(), item, now));
                return next.size() > 8 ? next.subList(next.size() - 8, next.size()) : next;
            });
            return;
        }
        String key = villager.getUUID() + "|" + player.getUUID();
        Long pending = PENDING.get(key);
        if (pending != null && pending >= now) {
            return;
        }
        TownsteadNeedsView before;
        try {
            before = Townstead.bridge().needs(villager);
        } catch (Throwable t) {
            return;
        }
        PENDING.put(key, now + 1);
        WeakReference<Entity> villagerRef = new WeakReference<>(villager);
        WeakReference<ServerPlayer> playerRef = new WeakReference<>(player);
        ChatModeScheduler.schedule(now + 1, () -> {
            PENDING.remove(key, now + 1);
            observe(villagerRef.get(), playerRef.get(), before);
        });
    }

    private static void observe(Entity villager, ServerPlayer player, TownsteadNeedsView before) {
        // Unloaded, dead, or a player gone in the tick between: nothing is claimed.
        if (villager == null || player == null || villager.isRemoved() || !villager.isAlive()
                || player.hasDisconnected()) {
            return;
        }
        try {
            Set<Relief> relieved = compare(before, Townstead.bridge().needs(villager));
            for (Relief relief : relieved) {
                McaCompat.remember(villager, MemoryIds.playerScoped(relief.memoryId(), player.getUUID()), MEMORY_TICKS);
            }
            if (!relieved.isEmpty()) {
                dev.otectus.mcaconversations.expression.ExpressionDirector.stateTransition(villager, player, ReactionSemantic.GRATEFUL);
            }
            if (Townstead.debug()) {
                McaConversations.LOGGER.info("[townstead] gift to {} relieved {}", villager.getUUID(), relieved);
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Townstead gift observation failed; nothing claimed", t);
        }
    }

    /**
     * What improved between the two reads, by Townstead's own numbers. Thirst counts only where
     * Townstead is simulating it; recovery is waking from a collapse or a real drop in fatigue.
     */
    public static Set<Relief> compare(TownsteadNeedsView before, TownsteadNeedsView after) {
        Set<Relief> relieved = EnumSet.noneOf(Relief.class);
        if (before == null || after == null || !before.known() || !after.known()) {
            return relieved;
        }
        if (after.needEnabled(dev.otectus.mcaconversations.compat.TownsteadNeedLevel.HUNGER)
                && after.hunger() > before.hunger()) {
            relieved.add(Relief.HUNGER);
        }
        if (after.thirstActive() && before.thirstActive() && after.thirst() > before.thirst()) {
            relieved.add(Relief.THIRST);
        }
        if (after.needEnabled(dev.otectus.mcaconversations.compat.TownsteadNeedLevel.ENERGY)
                && (before.collapsed() && !after.collapsed() || after.fatigue() < before.fatigue())) {
            relieved.add(Relief.RECOVERY);
        }
        return relieved;
    }

    /**
     * Townstead says the villager ate or drank. Credited to a gift only when attribution is reliable:
     * exactly one gift of that very item is awaiting, from one player, inside the window. Natural meals,
     * another player's identical gift, or an item nobody gave claim nothing. The readings are
     * Townstead's own before and after (energy is energy), so recovery is a real rise in energy.
     */
    public static void onRefueled(MinecraftServer server, dev.otectus.mcaconversations.compat.TownsteadSignal signal) {
        if (server == null || signal == null
                || signal.kind() != dev.otectus.mcaconversations.compat.TownsteadSignal.Kind.REFUELED
                || !Townstead.giftNeedObservationEnabled()) {
            return;
        }
        java.util.List<Given> waiting = AWAITING.get(signal.subject());
        if (waiting == null || waiting.isEmpty()) {
            return;
        }
        long now = server.overworld().getGameTime();
        String item = signal.get("item");
        java.util.List<Given> matching = waiting.stream()
                .filter(given -> now - given.at() <= ATTRIBUTION_TICKS && given.item().equals(item))
                .toList();
        if (matching.isEmpty()) {
            return;
        }
        // One gift consumed: forget the oldest matching one either way, so it is never credited twice.
        AWAITING.computeIfPresent(signal.subject(), (id, list) -> {
            java.util.List<Given> next = new java.util.ArrayList<>(list);
            next.remove(matching.get(0));
            return next.isEmpty() ? null : next;
        });
        if (matching.stream().map(Given::player).distinct().count() != 1) {
            return; // two players gave the same thing: nobody may be thanked for it specifically
        }
        Set<Relief> relieved = refuelRelief(signal);
        if (relieved.isEmpty()) {
            return;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(matching.get(0).player());
        Entity villager = null;
        for (net.minecraft.server.level.ServerLevel level : server.getAllLevels()) {
            villager = level.getEntity(signal.subject());
            if (villager != null) {
                break;
            }
        }
        if (player == null || villager == null || !villager.isAlive()) {
            return;
        }
        for (Relief relief : relieved) {
            McaCompat.remember(villager, MemoryIds.playerScoped(relief.memoryId(), player.getUUID()), MEMORY_TICKS);
        }
        dev.otectus.mcaconversations.expression.ExpressionDirector.stateTransition(villager, player, ReactionSemantic.GRATEFUL);
    }

    /** What a refuel relieved, by its own before and after readings. Pure. */
    static Set<Relief> refuelRelief(dev.otectus.mcaconversations.compat.TownsteadSignal signal) {
        Set<Relief> relieved = EnumSet.noneOf(Relief.class);
        if (signal.getInt("hunger_after", 0) > signal.getInt("hunger_before", 0)) {
            relieved.add(Relief.HUNGER);
        }
        if (signal.getInt("thirst_after", 0) > signal.getInt("thirst_before", 0)) {
            relieved.add(Relief.THIRST);
        }
        if (signal.getInt("energy_after", 0) > signal.getInt("energy_before", 0)) {
            relieved.add(Relief.RECOVERY);
        }
        return relieved;
    }

    /** Server stop. */
    public static void reset() {
        PENDING.clear();
        AWAITING.clear();
    }

    /** Test seam: the gifts awaiting a refuel for this villager. */
    static int awaiting(UUID villager) {
        java.util.List<Given> list = AWAITING.get(villager);
        return list == null ? 0 : list.size();
    }

    /** Test seam. */
    static boolean pending(UUID villager, UUID player) {
        return PENDING.containsKey(villager + "|" + player);
    }
}
