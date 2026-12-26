package dev.otectus.mcaconversations.history;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.api.v1.event.SocialEventView;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * The half of a promise that was missing: somebody actually watching.
 *
 * <p>Until 1.5.0 a promise could be made and recorded and then nothing in the running game ever looked
 * at it again. {@link CommitmentResolver} declared six ways a promise could be observed,
 * {@link History#promise} refused to create one whose resolver was unavailable, and
 * {@link History#settle} existed — but the only caller was the {@code conversations_commitment}
 * dialogue action, which means a promise was only ever settled by the player walking back and pressing
 * the button that said they had done it. "I can bring you wool" was, in practice, an honour system.
 *
 * <p>This class closes that. It is deliberately not a scheduled job over every stored promise:
 *
 * <ul>
 *   <li><b>A gift is an event</b>, so it is observed as one, on the existing accepted-gift path.</li>
 *   <li><b>Everything else is observed when the two of them next meet.</b> That is cheaper — no sweep
 *       over a save file, and the common case is a map lookup that finds nothing — but it is also the
 *       more truthful model. A villager does not form a view about a promise at midnight on the day it
 *       came due; they form it when they see you again. It also means a promise cannot be marked
 *       broken behind a player's back while they are logged out.</li>
 * </ul>
 *
 * <p>Nothing here ever judges a promise nothing watched. A {@code MANUAL_NEUTRAL} promise is settled as
 * {@link CommitmentRecord.State#NOTED} by the record itself whatever is asked, and a resolver this
 * install cannot observe is left outstanding rather than guessed at.
 */
public final class CommitmentObserver {

    /**
     * Days past due before an unmet promise is read as broken.
     *
     * <p>Not zero. A promise that came due while the player was asleep, or an hour into a mining trip,
     * has not been broken — it has been slightly late, which is a thing people forgive and villagers
     * should too. Three days is long enough that only genuine neglect reaches it.
     */
    public static final long BROKEN_AFTER_GRACE_DAYS = 3L;

    private static final ResourceLocation EMERALD_ID = ResourceLocation.fromNamespaceAndPath("minecraft", "emerald");
    private static final Set<ResourceLocation> COIN_TAG_IDS = Set.of(
            ResourceLocation.fromNamespaceAndPath("runecraft", "coins"),
            ResourceLocation.fromNamespaceAndPath("numismaticoverhaul", "coins"),
            ResourceLocation.fromNamespaceAndPath("forge", "coins"),
            ResourceLocation.fromNamespaceAndPath("c", "coins"));
    private static final Set<ResourceLocation> COIN_ITEM_IDS = Set.of(
            ResourceLocation.fromNamespaceAndPath("numismaticoverhaul", "bronze_coin"),
            ResourceLocation.fromNamespaceAndPath("numismaticoverhaul", "silver_coin"),
            ResourceLocation.fromNamespaceAndPath("numismaticoverhaul", "gold_coin"));

    private CommitmentObserver() {
    }

    /**
     * Intercepts an MCA {@code giveGift} gesture when the player is holding an item they explicitly
     * promised to bring this specific villager.
     *
     * <p>MCA's gift registry excludes common supply items such as feathers, sticks, planks, paper,
     * torches, string, glass, quartz, and lanterns, so relying solely on {@code acceptGift} left
     * most profession supply promises unfinishable. Running after MCA: Quests' command hook and
     * before MCA's {@code GiftType} rejection ensures quest deliveries stay owned by Quests,
     * promised supplies are accepted once by the matching villager (never double-credited), and
     * ordinary gifts to other villagers pass through to MCA unchanged.
     */
    public static boolean tryFulfillPromisedGift(Entity villager, ServerPlayer player, ItemStack heldStack) {
        if (villager == null || player == null || heldStack == null || heldStack.isEmpty()
                || !History.enabled()
                || dev.otectus.mcaconversations.gift.PrivateItemGuard.shouldSkipGiftTracking(heldStack)
                || dev.otectus.mcaconversations.compat.policy.EffectGuard.withheld(player, villager)
                || !dev.otectus.mcaconversations.compat.policy.InteractionPolicy.generic(player, villager,
                        dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Surface.SOCIAL)) {
            return false;
        }
        try {
            CommitmentRecord matched = null;
            for (CommitmentRecord commitment : outstanding(villager, player)) {
                if (commitment.madeBy() == CommitmentRecord.Party.PLAYER
                        && commitment.resolver() == CommitmentResolver.GIFT_TAG_RECEIVED
                        && satisfies(commitment.target(), heldStack)) {
                    matched = commitment;
                    break;
                }
            }
            if (matched == null) {
                return false;
            }
            if (dev.otectus.mcaconversations.compat.HeartsteadChatCoordination
                    .wasRecentlyHandledByHeartsteadGift(villager, player)) {
                return false;
            }
            long today = WorldClock.gameDay(player.serverLevel());
            ItemStack delivered = heldStack.copyWithCount(1);
            var settled = History.settle(villager, player, matched.id(), CommitmentRecord.State.KEPT, today);
            if (settled.isEmpty() || settled.get().state() != CommitmentRecord.State.KEPT) {
                return false;
            }
            if (!player.getAbilities().instabuild) {
                heldStack.shrink(1);
            }
            dev.otectus.mcaconversations.gift.GiftTracker.recordPromisedGiftFulfilled(villager, player, delivered);
            double heartMult = dev.otectus.mcaconversations.McaConversationsConfig.conversationHeartMultiplier();
            int scaledHearts = heartMult <= 0.0D ? 0 : Math.max(1, (int) Math.round(4.0D * heartMult));
            if (scaledHearts > 0) {
                int measured = dev.otectus.mcaconversations.compat.McaCompat.rewardHearts(villager, player, scaledHearts);
                if (measured != 0) {
                    dev.otectus.mcaconversations.conversation.ConversationOutcomes.markHeartChangeNow(villager, measured);
                }
            }
            net.minecraft.network.chat.Component itemName = delivered.getHoverName();
            int variant = Math.floorMod(villager.getUUID().hashCode() ^ (int) today, 4);
            net.minecraft.network.chat.Component ack = net.minecraft.network.chat.Component.translatable(
                    "mcaconversations.commitment.gift_delivered." + variant, itemName);
            if (!dev.otectus.mcaconversations.compat.mca.McaHandles.sendDialogueLine(player, ack)) {
                dev.otectus.mcaconversations.chat.ChatDelivery.villagerSays(villager, player, ack, 0,
                        dev.otectus.mcaconversations.chat.UtteranceAudience.participantOnly("commitment delivery"),
                        dev.otectus.mcaconversations.conversation.DeliveryIntent.NONE);
            }
            return true;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("promised-gift interception failed; falling back to MCA gift", t);
            return false;
        }
    }

    /**
     * Settles any promise this gift satisfies.
     *
     * <p>Called from the accepted-gift path, which already runs for every gift MCA accepts, so a
     * promised delivery is recognised at the moment it happens rather than the next time the subject
     * comes up.
     */
    public static List<CommitmentRecord> onGiftAccepted(Entity villager, ServerPlayer player,
                                                        ItemStack stack, long today) {
        if (villager == null || player == null || stack == null || stack.isEmpty()
                || dev.otectus.mcaconversations.compat.policy.EffectGuard.withheld(player, villager)) {
            return List.of();
        }
        try {
            List<CommitmentRecord> settled = new ArrayList<>();
            for (CommitmentRecord commitment : outstanding(villager, player)) {
                if (commitment.madeBy() == CommitmentRecord.Party.PLAYER
                        && commitment.resolver() == CommitmentResolver.GIFT_TAG_RECEIVED
                        && satisfies(commitment.target(), stack)) {
                    History.settle(villager, player, commitment.id(),
                                    CommitmentRecord.State.KEPT, today)
                            .ifPresent(settled::add);
                    if (!settled.isEmpty()) {
                        break;
                    }
                }
            }
            return List.copyOf(settled);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("gift commitment observation failed; nothing settled", t);
            return List.of();
        }
    }

    /**
     * Settles what meeting again settles, and forms the judgement that being met again allows.
     *
     * <p>Called when this player and this villager actually speak. Two things can happen:
     *
     * <ul>
     *   <li>a {@code visit_after_day} promise is kept by this very visit, if the day has come;</li>
     *   <li>a judgeable promise long past its day, that this visit has not kept, is read as broken.</li>
     * </ul>
     *
     * <p>Order matters between those two: the visit is credited before the deadline is judged, so
     * arriving on the last possible day keeps the promise instead of breaking it.
     *
     * @return every promise whose state changed, so a caller can speak to it
     */
    public static List<CommitmentRecord> onMet(Entity villager, ServerPlayer player, long today) {
        if (villager == null || player == null) {
            return List.of();
        }
        if (dev.otectus.mcaconversations.compat.policy.EffectGuard.withheld(player, villager)) {
            // Met, but not generically: the promise clocks stop instead of running down.
            CommitmentSuspensions.pause(player, villager);
            return List.of();
        }
        // Back to generic: paused promises resume with their remaining days before anything is judged.
        CommitmentSuspensions.resume(player, villager);
        try {
            List<CommitmentRecord> changed = new ArrayList<>();
            for (CommitmentRecord commitment : outstanding(villager, player)) {
                CommitmentRecord.State outcome = commitment.resolver() == CommitmentResolver.KINGDOMS_COMMITMENT
                        ? outcomeOnRealm(commitment, dev.otectus.mcaconversations.compat.RealmBridge.commitment(
                                villager.getServer(), realmReference(commitment)), today)
                        : outcomeOnMeeting(commitment, today);
                if (outcome != null) {
                    History.settle(villager, player, commitment.id(), outcome, today)
                            .ifPresent(changed::add);
                }
            }
            return List.copyOf(changed);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("commitment observation on meeting failed; nothing settled", t);
            return List.of();
        }
    }

    /**
     * What meeting today does to one outstanding promise, or null when it does nothing.
     *
     * <p>Pure, so the rule can be read and tested without a world.
     */
    static CommitmentRecord.State outcomeOnMeeting(CommitmentRecord commitment, long today) {
        if (commitment == null || !commitment.isOutstanding()
                || commitment.madeBy() != CommitmentRecord.Party.PLAYER || today < commitment.createdDay()) {
            return null;
        }
        if (!commitment.resolver().isAvailable()) {
            // The install lost the mod that could watch this. Leaving it outstanding is the only
            // honest option: it was neither kept nor broken, it stopped being observable.
            return null;
        }
        if (commitment.resolver() == CommitmentResolver.VISIT_AFTER_DAY && commitment.isDue(today)) {
            return CommitmentRecord.State.KEPT;
        }
        if (!commitment.resolver().isJudgeable() || commitment.dueDay().isEmpty()) {
            return null;
        }
        return today > commitment.dueDay().getAsLong() + BROKEN_AFTER_GRACE_DAYS
                ? CommitmentRecord.State.BROKEN
                : null;
    }

    /**
     * A realm commitment (1.8.4), for either party: Kingdoms' answer decides it. {@code KEPT} and {@code BROKEN} settle it,
     * {@code VOID} (withdrawn on the realm's side) settles it as {@code UNOBSERVABLE}, and anything else, including an
     * unavailable contract, leaves it outstanding.
     */
    static CommitmentRecord.State outcomeOnRealm(CommitmentRecord commitment, String realmState, long today) {
        if (commitment == null || !commitment.isOutstanding() || today < commitment.createdDay()) return null;
        return switch (realmState == null ? "" : realmState) {
            case "KEPT" -> CommitmentRecord.State.KEPT;
            case "BROKEN" -> CommitmentRecord.State.BROKEN;
            case "VOID" -> CommitmentRecord.State.UNOBSERVABLE;
            default -> null;
        };
    }

    /** {@code kingdoms.petition.<uuid>} with a uuid target -> {@code petition:<uuid>}. */
    public static String realmReference(CommitmentRecord commitment) {
        String[] parts = commitment.id().split("\\.");
        if (parts.length < 2 || commitment.target().kind() != NarrativeValue.Kind.UUID_REF) return "";
        return parts[1] + ":" + commitment.target().raw();
    }

    /**
     * Observes {@link CommitmentResolver#EVENT_OBSERVED} commitments when {@code SocialEventBus}
     * dispatches an event involving both a player and one of their loaded villager partners.
     */
    public static void onSocialEvent(MinecraftServer server, SocialEventView event) {
        if (server == null || event == null || event.type() == null) {
            return;
        }
        try {
            long today = WorldClock.gameDay(server);
            List<ServerPlayer> involvedPlayers = new ArrayList<>();
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                UUID pid = player.getUUID();
                if (event.participants().contains(pid)
                        || event.primaryActorId().filter(pid::equals).isPresent()
                        || event.secondaryActorId().filter(pid::equals).isPresent()) {
                    involvedPlayers.add(player);
                }
            }
            if (involvedPlayers.isEmpty()) {
                return;
            }
            Set<UUID> actorCandidates = new java.util.HashSet<>(event.participants());
            event.primaryActorId().ifPresent(actorCandidates::add);
            event.secondaryActorId().ifPresent(actorCandidates::add);
            for (UUID actorId : actorCandidates) {
                Entity villager = findLoadedEntity(server, actorId);
                if (villager == null) {
                    continue;
                }
                for (ServerPlayer player : involvedPlayers) {
                    if (player.getUUID().equals(actorId)) {
                        continue;
                    }
                    for (CommitmentRecord commitment : outstanding(villager, player)) {
                        CommitmentRecord.State outcome = outcomeOnEvent(commitment, event, today);
                        if (outcome != null) {
                            History.settle(villager, player, commitment.id(), outcome, today);
                        }
                    }
                }
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("event commitment observation failed; nothing settled", t);
        }
    }

    /** Pure evaluation for {@link CommitmentResolver#EVENT_OBSERVED}. */
    static CommitmentRecord.State outcomeOnEvent(CommitmentRecord commitment, SocialEventView event, long today) {
        if (commitment == null || event == null || event.type() == null
                || !commitment.isOutstanding()
                || commitment.madeBy() != CommitmentRecord.Party.PLAYER
                || commitment.resolver() != CommitmentResolver.EVENT_OBSERVED
                || today < commitment.createdDay()) {
            return null;
        }
        NarrativeValue target = commitment.target();
        if (target == null || target.isEmpty()) {
            return null;
        }
        String raw = target.raw().trim();
        if (target.kind() == NarrativeValue.Kind.UUID_REF) {
            try {
                UUID targetUuid = UUID.fromString(raw);
                if (event.participants().contains(targetUuid)
                        || event.primaryActorId().filter(targetUuid::equals).isPresent()
                        || event.secondaryActorId().filter(targetUuid::equals).isPresent()) {
                    return CommitmentRecord.State.KEPT;
                }
            } catch (IllegalArgumentException ignored) {
                return null;
            }
            return null;
        }
        String wanted = raw.toLowerCase(Locale.ROOT);
        String typeKey = event.type().name().toLowerCase(Locale.ROOT);
        String qualifiedTypeKey = "mcaconversations:" + typeKey;
        String payloadTarget = normalizePayload(event.payload().get("target"));
        String payloadActivity = normalizePayload(event.payload().get("activity_id"));
        String payloadEventKey = normalizePayload(event.payload().get("event_key"));
        if (wanted.equals(payloadTarget)
                || wanted.equals(payloadActivity)
                || wanted.equals(payloadEventKey)
                || wanted.equals(typeKey)
                || wanted.equals(qualifiedTypeKey)) {
            return CommitmentRecord.State.KEPT;
        }
        return null;
    }

    private static String normalizePayload(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static Entity findLoadedEntity(MinecraftServer server, UUID uuid) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(uuid);
            if (entity != null) {
                return entity;
            }
        }
        return null;
    }

    /** Observes the exact quest named by a player's promise, at the quest lifecycle event. */
    public static void onQuestOutcome(Entity villager, ServerPlayer player, ResourceLocation questId,
                                      boolean completed, long today) {
        if (villager == null || player == null || questId == null || dev.otectus.mcaconversations.compat.policy.EffectGuard.withheld(player, villager)) {
            return;
        }
        for (CommitmentRecord commitment : outstanding(villager, player)) {
            CommitmentRecord.State outcome = outcomeOnQuest(commitment, questId.toString(), completed, today);
            if (outcome != null) {
                History.settle(villager, player, commitment.id(), outcome, today);
            }
        }
    }

    static CommitmentRecord.State outcomeOnQuest(CommitmentRecord commitment, String questId,
                                                  boolean completed, long today) {
        if (commitment == null || !commitment.isOutstanding()
                || commitment.madeBy() != CommitmentRecord.Party.PLAYER
                || commitment.resolver() != CommitmentResolver.QUEST_STATE
                || today < commitment.createdDay()
                || commitment.target().kind() != NarrativeValue.Kind.REGISTRY_ID
                || !commitment.target().raw().equals(questId)) {
            return null;
        }
        return completed ? CommitmentRecord.State.KEPT : CommitmentRecord.State.BROKEN;
    }

    /**
     * Whether this stack is the thing that was promised.
     *
     * <p>The resolver is named for tags and the shipped corpus all names concrete items, so both are
     * accepted: an exact item id first, then the same id read as an item tag. A datapack promising
     * {@code registry_id:forge:ingots/iron} therefore works without a second resolver.
     */
    static boolean satisfies(NarrativeValue target, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        ResourceLocation wanted = promisedId(target);
        if (wanted == null) {
            return false;
        }
        ResourceLocation itemKey = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (wanted.equals(itemKey) || isCoinEquivalent(wanted, itemKey)) {
            return true;
        }
        if (isCoinCommitment(wanted)) {
            for (ResourceLocation coinTag : COIN_TAG_IDS) {
                try {
                    if (stack.is(TagKey.create(Registries.ITEM, coinTag))) {
                        return true;
                    }
                } catch (Throwable ignored) {
                    // Tag absent or unreadable in this pack — continue to remaining coin tags/target check.
                }
            }
        }
        try {
            return stack.is(TagKey.create(Registries.ITEM, wanted));
        } catch (Throwable t) {
            // An id that is not a live tag is simply not a match; a promise is never settled by
            // guessing, and a malformed target must not take the gift path down with it.
            McaConversations.LOGGER.debug("commitment target '{}' is neither an item nor a tag",
                    target.raw(), t);
            return false;
        }
    }

    /** Coin-economy packs satisfy legacy {@code minecraft:emerald} commitments with coin items too. */
    static boolean isCoinEquivalent(ResourceLocation wanted, ResourceLocation itemKey) {
        return EMERALD_ID.equals(wanted) && itemKey != null && COIN_ITEM_IDS.contains(itemKey);
    }

    /** True when the commitment target is the shipped currency placeholder ({@code minecraft:emerald}). */
    static boolean isCoinCommitment(ResourceLocation wanted) {
        return EMERALD_ID.equals(wanted);
    }

    static Set<ResourceLocation> coinTagIds() {
        return COIN_TAG_IDS;
    }

    /**
     * The item id a promise names, or null when it does not name one.
     *
     * <p>Pure, and separated out because it is the half of {@link #satisfies} that decides whether a
     * promise is even about an item — a token, a day, an empty value or a malformed id all mean "this
     * gift cannot settle this promise", and that is worth being able to check without a live registry.
     */
    static ResourceLocation promisedId(NarrativeValue target) {
        if (target == null || target.isEmpty() || target.kind() != NarrativeValue.Kind.REGISTRY_ID) {
            return null;
        }
        return ResourceLocation.tryParse(target.raw());
    }

    /** Outstanding promises on this pair, or nothing at all when history is off or unreadable. */
    private static List<CommitmentRecord> outstanding(Entity villager, ServerPlayer player) {
        return History.pair(villager, player)
                .map(PairHistory::commitments)
                .orElse(List.of())
                .stream()
                .filter(CommitmentRecord::isOutstanding)
                .toList();
    }
}
