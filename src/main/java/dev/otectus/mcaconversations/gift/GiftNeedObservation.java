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
                || !Townstead.has(TownsteadCapability.READ_NEEDS) || !donorReliefProvable()) {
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
        if (!donorReliefProvable()) {
            return; // a later improvement, even one tick later, does not say who helped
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
        // Each need is compared only between two usable readings from the same source and scale: a
        // disabled, unreadable or re-sourced need never reads as relief.
        if (rose(before, after, dev.otectus.mcaconversations.compat.TownsteadNeedLevel.HUNGER)) {
            relieved.add(Relief.HUNGER);
        }
        if (rose(before, after, dev.otectus.mcaconversations.compat.TownsteadNeedLevel.THIRST)) {
            relieved.add(Relief.THIRST);
        }
        String energy = dev.otectus.mcaconversations.compat.TownsteadNeedLevel.ENERGY;
        if (after.needEnabled(energy) && before.needEnabled(energy)
                && (before.collapsed() && !after.collapsed() || rose(before, after, energy))) {
            relieved.add(Relief.RECOVERY);
        }
        return relieved;
    }

    private static boolean rose(TownsteadNeedsView before, TownsteadNeedsView after, String needId) {
        dev.otectus.mcaconversations.compat.NeedSample a = dev.otectus.mcaconversations.compat.NeedSample.of(before, needId, 0L, 0L);
        dev.otectus.mcaconversations.compat.NeedSample b = dev.otectus.mcaconversations.compat.NeedSample.of(after, needId, 0L, 0L);
        return b.comparableTo(a) && b.value() > a.value();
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
        long now = server.overworld().getGameTime();
        Attribution attribution = attribute(AWAITING, signal, now, donorReliefProvable());
        if (attribution.donor().isEmpty()) {
            return;
        }
        Set<Relief> relieved = attribution.relief();
        ServerPlayer player = server.getPlayerList().getPlayer(attribution.donor().get());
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

    /**
     * Who, if anyone, a refuel may be credited to. {@code donor} is present only when relief is
     * provable on this build at all, exactly one player's gift of that very item is awaiting on the
     * villager that ate (never another one, such as a child fed from the recipient's inventory), inside
     * the window, and the readings show a real rise. The oldest matching gift is consumed whatever the
     * outcome, so one gift is never weighed twice. Pure apart from {@code awaiting}.
     */
    record Attribution(java.util.Optional<UUID> donor, Set<Relief> relief, boolean consumed) {
        static final Attribution NONE = new Attribution(java.util.Optional.empty(), Set.of(), false);
    }

    static Attribution attribute(Map<UUID, java.util.List<Given>> awaiting,
                                 dev.otectus.mcaconversations.compat.TownsteadSignal signal, long now,
                                 boolean provable) {
        if (awaiting == null || signal == null || signal.subject() == null) {
            return Attribution.NONE;
        }
        java.util.List<Given> waiting = awaiting.get(signal.subject());
        if (waiting == null || waiting.isEmpty()) {
            return Attribution.NONE;
        }
        String item = signal.get("item");
        java.util.List<Given> matching = waiting.stream()
                .filter(given -> now - given.at() <= ATTRIBUTION_TICKS && given.item().equals(item))
                .toList();
        if (matching.isEmpty()) {
            return Attribution.NONE;
        }
        awaiting.computeIfPresent(signal.subject(), (id, list) -> {
            java.util.List<Given> next = new java.util.ArrayList<>(list);
            next.remove(matching.get(0));
            return next.isEmpty() ? null : next;
        });
        if (!provable || matching.stream().map(Given::player).distinct().count() != 1) {
            return new Attribution(java.util.Optional.empty(), Set.of(), true);
        }
        Set<Relief> relieved = refuelRelief(signal);
        return relieved.isEmpty() ? new Attribution(java.util.Optional.empty(), Set.of(), true)
                : new Attribution(java.util.Optional.of(matching.get(0).player()), relieved, true);
    }

    /** What a refuel relieved, by its own before and after readings. Pure. */
    static Set<Relief> refuelRelief(dev.otectus.mcaconversations.compat.TownsteadSignal signal) {
        Set<Relief> relieved = EnumSet.noneOf(Relief.class);
        // A pair that is not both present is unknown, never zero.
        if (rose(signal, "hunger")) {
            relieved.add(Relief.HUNGER);
        }
        if (rose(signal, "thirst")) {
            relieved.add(Relief.THIRST);
        }
        if (rose(signal, "energy")) {
            relieved.add(Relief.RECOVERY);
        }
        return relieved;
    }

    private static boolean rose(dev.otectus.mcaconversations.compat.TownsteadSignal signal, String need) {
        String before = signal.get(need + "_before");
        String after = signal.get(need + "_after");
        if (before == null || after == null || before.isBlank() || after.isBlank()) {
            return false;
        }
        try {
            return Integer.parseInt(after.trim()) > Integer.parseInt(before.trim());
        } catch (NumberFormatException malformed) {
            return false;
        }
    }

    /**
     * Whether any bound Townstead build can prove that a need changed because of <em>this</em> player's
     * accepted stack. None of the inspected builds can: the refuel event names the villager and the
     * item but no donor and no acceptance transaction, so a scheduled meal of the same item, a second
     * identical gift or passive recovery is indistinguishable from the gift itself, and a one-tick
     * reread establishes no cause either. Until an authoritative relief proof exists, no donor-specific
     * relief memory or grateful reaction is claimed; MCA's own thanks for the gift are unaffected.
     */
    static boolean donorReliefProvable() {
        return false;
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
