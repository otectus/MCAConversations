package dev.otectus.mcaconversations.social.correspondence;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.api.v1.model.LetterLifecycleState;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.api.v1.model.MemoryView;
import dev.otectus.mcaconversations.api.v1.spi.CorrespondenceDeliveryAdapter;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.compat.policy.CorrespondencePolicy;
import dev.otectus.mcaconversations.debug.PerfCounters;
import dev.otectus.mcaconversations.identity.VillagerIdentityRecord;
import dev.otectus.mcaconversations.identity.VillagerIdentitySavedData;
import dev.otectus.mcaconversations.social.budget.SocialBudgets;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemoryService;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipRecord;
import dev.otectus.mcaconversations.social.relationship.RelationshipRole;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Coordinates correspondence without spam, supports distant/unloaded friends using persistent social
 * state, and delegates physical delivery to external carrier mods when present.
 */
public final class CorrespondenceManager {

    public static final long DEFAULT_DELIVERY_TICKS = 1200L;
    public static final long MAX_ROUTE_DELAY_TICKS = 7200L;
    public static final long RECONNECT_ABSENCE_DAYS = 5L;
    private static final ResourceLocation SOURCE = ResourceLocation.tryBuild("mcaconversations", "correspondence");

    private CorrespondenceManager() {
    }

    public static Optional<LetterRecord> composeAndQueue(
            ServerLevel level,
            UUID senderVillagerId,
            String senderName,
            UUID recipientPlayerId,
            LetterKind kind,
            String subjectKey,
            String bodyKey,
            Map<String, String> tokens,
            Optional<String> settlementName,
            Optional<BlockPos> originPos) {
        if (level == null || level.getServer() == null || senderVillagerId == null || recipientPlayerId == null) {
            return Optional.empty();
        }
        MinecraftServer server = level.getServer();
        long today = WorldClock.gameDay(server);
        long nowTick = WorldClock.gameTime(server);
        SocialLifeSavedData data = SocialLifeSavedData.get(server);
        Optional<LetterRecord> created = queuePure(data, CorrespondencePolicy.gate(server),
                SocialExtensionRegistry.instance().correspondenceAdapters(), level, senderVillagerId, senderName,
                recipientPlayerId, kind, subjectKey, bodyKey, tokens, settlementName, originPos, today, nowTick);
        created.ifPresent(letter -> SocialEventBus.emit(
                SocialEventType.CORRESPONDENCE_SENT,
                SOURCE,
                Optional.of(senderVillagerId),
                Optional.of(recipientPlayerId),
                Set.of(senderVillagerId, recipientPlayerId),
                Optional.empty(),
                today,
                nowTick,
                SocialEventVisibility.PARTICIPANTS_ONLY,
                Map.of("letter_id", letter.letterId().toString(), "kind", letter.kind().key())));
        return created;
    }

    /**
     * The order {@link #composeAndQueue} follows, over given collaborators: the daily cap, then
     * {@code gate} for this sender and the actual recipient, immediately before any physical carrier is
     * handed the letter, then the record. A letter that is refused or deferred reaches no carrier, is
     * not stored and spends no daily slot; a later attempt asks again.
     */
    public static Optional<LetterRecord> queuePure(
            SocialLifeSavedData data,
            CorrespondencePolicy.Gate gate,
            java.util.Collection<CorrespondenceDeliveryAdapter> adapters,
            @javax.annotation.Nullable ServerLevel level,
            UUID senderVillagerId,
            String senderName,
            UUID recipientPlayerId,
            LetterKind kind,
            String subjectKey,
            String bodyKey,
            Map<String, String> tokens,
            Optional<String> settlementName,
            Optional<BlockPos> originPos,
            long today,
            long nowTick) {
        if (data == null || gate == null || senderVillagerId == null || recipientPlayerId == null) {
            return Optional.empty();
        }
        // The cap first, so a letter that will not be recorded is never handed to a carrier either.
        if (data.lettersSentToPlayerOnDay(recipientPlayerId, today)
                >= Math.max(0, McaConversationsConfig.correspondenceDailyCap())) {
            return Optional.empty();
        }
        CorrespondencePolicy.Decision decision = gate.check(senderVillagerId, recipientPlayerId);
        if (!decision.allowed()) {
            return Optional.empty();
        }
        long delayTicks = DEFAULT_DELIVERY_TICKS;
        Optional<String> trackingId = Optional.empty();
        for (CorrespondenceDeliveryAdapter adapter : adapters == null
                ? List.<CorrespondenceDeliveryAdapter>of() : adapters) {
            try {
                CorrespondenceDeliveryAdapter.DeliveryReceipt receipt = adapter.dispatchLetter(
                        level,
                        senderVillagerId,
                        recipientPlayerId,
                        (kind == null ? LetterKind.FRIENDLY_LETTER : kind).key(),
                        // A key this mod owns, never a name: what a carrier is told carries no identity.
                        Component.translatable(subjectKey == null || !subjectKey.startsWith("mcaconversations.letter.")
                                ? LetterSenders.WITHHELD_SUBJECT : subjectKey),
                        originPos);
                if (receipt != null && receipt.handledPhysically()) {
                    delayTicks = Math.max(0L, receipt.estimatedDeliveryTicks());
                    trackingId = receipt.trackingId();
                    break;
                }
            } catch (Throwable ignored) {
            }
        }
        return composeWithAttachmentsPure(
                data, senderVillagerId, senderName, recipientPlayerId, kind, subjectKey, bodyKey,
                tokens, settlementName, originPos, today, nowTick, delayTicks, trackingId, List.of(),
                (sender, recipient) -> decision);
    }

    public static long computeRouteDelayTicks(
            Optional<BlockPos> origin, Optional<BlockPos> destination, boolean crossDimension) {
        if (crossDimension) {
            return MAX_ROUTE_DELAY_TICKS;
        }
        if (origin != null && origin.isPresent() && destination != null && destination.isPresent()) {
            double dist = Math.sqrt(origin.get().distSqr(destination.get()));
            long scaled = 600L + Math.round(dist * 4.0D);
            return Math.max(600L, Math.min(MAX_ROUTE_DELAY_TICKS, scaled));
        }
        return DEFAULT_DELIVERY_TICKS;
    }

    public static Optional<LetterRecord> composePure(
            SocialLifeSavedData data,
            UUID senderVillagerId,
            String senderName,
            UUID recipientPlayerId,
            LetterKind kind,
            String subjectKey,
            String bodyKey,
            Map<String, String> tokens,
            Optional<String> settlementName,
            Optional<BlockPos> originPos,
            long today,
            long nowTick,
            long deliveryDelayTicks,
            Optional<String> trackingId) {
        return composeWithAttachmentsPure(
                data, senderVillagerId, senderName, recipientPlayerId, kind, subjectKey, bodyKey,
                tokens, settlementName, originPos, today, nowTick, deliveryDelayTicks, trackingId, List.of());
    }

    public static Optional<LetterRecord> composeWithAttachmentsPure(
            SocialLifeSavedData data,
            UUID senderVillagerId,
            String senderName,
            UUID recipientPlayerId,
            LetterKind kind,
            String subjectKey,
            String bodyKey,
            Map<String, String> tokens,
            Optional<String> settlementName,
            Optional<BlockPos> originPos,
            long today,
            long nowTick,
            long deliveryDelayTicks,
            Optional<String> trackingId,
            List<LetterAttachment> attachments) {
        // Pure, so it cannot reach the server: with Personas possible this refuses, as an unknown must.
        return composeWithAttachmentsPure(
                data, senderVillagerId, senderName, recipientPlayerId, kind, subjectKey, bodyKey,
                tokens, settlementName, originPos, today, nowTick, deliveryDelayTicks, trackingId, attachments,
                CorrespondencePolicy.gate(null));
    }

    public static Optional<LetterRecord> composeWithAttachmentsPure(
            SocialLifeSavedData data,
            UUID senderVillagerId,
            String senderName,
            UUID recipientPlayerId,
            LetterKind kind,
            String subjectKey,
            String bodyKey,
            Map<String, String> tokens,
            Optional<String> settlementName,
            Optional<BlockPos> originPos,
            long today,
            long nowTick,
            long deliveryDelayTicks,
            Optional<String> trackingId,
            List<LetterAttachment> attachments,
            CorrespondencePolicy.Gate gate) {
        if (data == null || senderVillagerId == null || recipientPlayerId == null || gate == null) {
            return Optional.empty();
        }
        int cap = Math.max(0, McaConversationsConfig.correspondenceDailyCap());
        if (data.lettersSentToPlayerOnDay(recipientPlayerId, today) >= cap) {
            return Optional.empty();
        }
        // After the cap, so a refusal reads nothing it does not need; before the record, so a refused
        // or deferred letter spends no daily slot and leaves nothing to deduplicate.
        if (!gate.check(senderVillagerId, recipientPlayerId).allowed()) {
            return Optional.empty();
        }
        LetterKind safeKind = kind == null ? LetterKind.FRIENDLY_LETTER : kind;
        long delay = Math.max(0L, deliveryDelayTicks);
        long deliverAt = nowTick + delay;
        List<LetterAttachment> safeAtts = attachments == null ? List.of() : List.copyOf(attachments);
        LetterLifecycleState state = delay <= 0L ? LetterLifecycleState.DELIVERED : LetterLifecycleState.IN_TRANSIT;
        LetterRecord record = new LetterRecord(
                UUID.randomUUID(),
                senderVillagerId,
                senderName == null || senderName.isBlank() ? "Villager" : senderName,
                recipientPlayerId,
                safeKind,
                subjectKey == null || subjectKey.isBlank()
                        ? "mcaconversations.letter.subject." + safeKind.key() : subjectKey,
                bodyKey == null || bodyKey.isBlank()
                        ? "mcaconversations.letter.body." + safeKind.key() : bodyKey,
                tokens,
                settlementName,
                originPos,
                today,
                deliverAt,
                delay <= 0L,
                false,
                Optional.empty(),
                trackingId,
                state,
                safeAtts,
                false,
                delay,
                Optional.empty());
        data.putLetter(record);
        return Optional.of(record);
    }

    /** Idempotent single-claim enclosure extraction blocking duplicate claim attempts. */
    public static Optional<List<LetterAttachment>> claimAttachments(
            ServerPlayer player, UUID letterId, String actionNonce) {
        if (player == null || player.getServer() == null) {
            return Optional.empty();
        }
        return claimAttachmentsPure(
                SocialLifeSavedData.get(player.getServer()), player.getUUID(), letterId, actionNonce);
    }

    public static Optional<List<LetterAttachment>> claimAttachmentsPure(
            SocialLifeSavedData data, UUID playerId, UUID letterId, String actionNonce) {
        if (data == null || playerId == null || letterId == null) {
            return Optional.empty();
        }
        String nonceKey = "claim_att:" + letterId + (actionNonce == null || actionNonce.isBlank() ? "" : ":" + actionNonce.trim());
        Optional<LetterRecord> opt = data.letter(letterId);
        if (opt.isEmpty()) {
            return Optional.empty();
        }
        LetterRecord rec = opt.get();
        if (!playerId.equals(rec.recipientPlayerId()) || !rec.delivered() || rec.attachments().isEmpty()) {
            return Optional.empty();
        }
        if (rec.attachmentsClaimed() || data.markActionProcessedOrDuplicate(playerId, "claim_att:" + letterId)) {
            PerfCounters.SERVER.count(PerfCounters.Count.DUPLICATE_SETTLEMENT_BLOCKED, 1L);
            return Optional.empty();
        }
        // Record optional extra nonce cleanly too if present
        if (actionNonce != null && !actionNonce.isBlank()) {
            data.markActionProcessedOrDuplicate(playerId, nonceKey);
        }
        data.putLetter(rec.claimAttachments());
        return Optional.of(rec.attachments());
    }

    /** Transitions overdue unread letters beyond personal grace into {@link LetterLifecycleState#LATE_PIVOTED_FOLLOWUP}. */
    public static int pivotLateUnreadLettersPure(
            SocialLifeSavedData data, long currentBusinessDay, int personalGraceDays) {
        if (data == null) {
            return 0;
        }
        int grace = Math.max(1, personalGraceDays);
        int pivoted = 0;
        for (LetterRecord rec : List.copyOf(data.allLetters())) {
            if (rec.delivered() && !rec.read() && rec.playerReplyKey().isEmpty()
                    && rec.lifecycleState() != LetterLifecycleState.LATE_PIVOTED_FOLLOWUP
                    && (currentBusinessDay - rec.sentGameDay()) >= grace) {
                data.putLetter(rec.pivotForLateReturn("mcaconversations.letter.late_pivot.still_welcome"));
                pivoted++;
            }
        }
        return pivoted;
    }

    /** Handles graceful player follow-up on a late-pivoted letter without penalty. */
    public static boolean respondToLateLetterPure(
            SocialLifeSavedData data,
            RelationshipSavedData relData,
            UUID playerId,
            UUID letterId,
            String pivotAction,
            long businessDay,
            long nowTick) {
        return respondToLateLetterPure(data, relData, playerId, letterId, pivotAction, businessDay, nowTick,
                CorrespondencePolicy.gate(null));
    }

    /**
     * As above, asking {@code gate} before anything changes: a sender this player may contact is
     * credited; one that may not keeps the reply uncredited; an undecided one changes nothing, so the
     * player can answer again later.
     */
    public static boolean respondToLateLetterPure(
            SocialLifeSavedData data,
            RelationshipSavedData relData,
            UUID playerId,
            UUID letterId,
            String pivotAction,
            long businessDay,
            long nowTick,
            CorrespondencePolicy.Gate gate) {
        if (gate == null || data == null || playerId == null || letterId == null || pivotAction == null || pivotAction.isBlank()) {
            return false;
        }
        Optional<LetterRecord> opt = data.letter(letterId);
        if (opt.isEmpty()) {
            return false;
        }
        LetterRecord rec = opt.get();
        if (!playerId.equals(rec.recipientPlayerId()) || rec.playerReplyKey().isPresent()) {
            return false;
        }
        String normAction = pivotAction.trim().toLowerCase(java.util.Locale.ROOT);
        if (normAction.startsWith("mcaconversations.journal.letter.reply.")) {
            normAction = normAction.substring("mcaconversations.journal.letter.reply.".length());
        }
        if (!"apologize_delay".equals(normAction)
                && !"reschedule".equals(normAction)
                && !"acknowledge_warmly".equals(normAction)) {
            return false;
        }
        CorrespondencePolicy.Decision decision = gate.check(rec.senderVillagerId(), playerId);
        if (decision.verdict() == CorrespondencePolicy.Verdict.DEFER) {
            return false;
        }
        if (data.markActionProcessedOrDuplicate(playerId, "late_pivot:" + letterId)) {
            return false;
        }
        data.putLetter(rec.withReply(normAction));
        if (relData != null && decision.allowed()) {
            RelationshipRecord rel = relData.getOrCreate(rec.senderVillagerId(), playerId);
            rel.add(RelationshipDimension.FAMILIARITY, 0.03F);
            rel.add(RelationshipDimension.AFFECTION, 0.03F);
            rel.recordInteractionMetadata("late_letter_pivot", businessDay, nowTick, true);
            relData.markModified();
        }
        return true;
    }

    /**
     * Composes a letter from a distant or unloaded villager using persisted identity, relationship,
     * and memory records without forcing chunks or fabricating unrecorded events.
     */
    public static Optional<LetterRecord> composeForUnloadedFriend(
            ServerLevel level,
            UUID villagerId,
            UUID recipientPlayerId,
            long currentDay) {
        if (level == null || level.getServer() == null || villagerId == null || recipientPlayerId == null) {
            return Optional.empty();
        }
        MinecraftServer server = level.getServer();
        Optional<VillagerIdentityRecord> idOpt = VillagerIdentitySavedData.get(server).peek(villagerId);
        Optional<RelationshipRecord> relOpt = RelationshipSavedData.get(server).peek(villagerId, recipientPlayerId);
        if (idOpt.isEmpty() || relOpt.isEmpty()) {
            return Optional.empty();
        }
        RelationshipRecord rel = relOpt.get();
        boolean eligibleBond = rel.hasRole(RelationshipRole.FRIEND)
                || rel.hasRole(RelationshipRole.FAMILY_MEMBER)
                || rel.hasRole(RelationshipRole.CLOSE_FRIEND)
                || rel.get(RelationshipDimension.FAMILIARITY) >= 0.35F;
        if (!eligibleBond) {
            return Optional.empty();
        }
        long absenceDays = currentDay - rel.lastInteractionDay();
        if (absenceDays < RECONNECT_ABSENCE_DAYS) {
            return Optional.empty();
        }
        List<MemoryView> memories = SocialMemoryService.query(server, villagerId, Optional.of(recipientPlayerId), 1);
        LetterKind kind = rel.hasRole(RelationshipRole.FAMILY_MEMBER)
                ? LetterKind.FAMILY_UPDATE
                : (absenceDays >= 10L ? LetterKind.RECONNECT_REQUEST : LetterKind.FRIENDLY_LETTER);
        Map<String, String> tokens = memories.isEmpty()
                ? Map.of("absence_days", Long.toString(absenceDays))
                : Map.of("absence_days", Long.toString(absenceDays), "memory_topic", memories.get(0).topicOrTag());
        String senderName = idOpt.get().formerProfession().filter(p -> !p.isBlank())
                .map(p -> "Friend (" + p + ")").orElse("A distant friend");
        return composeAndQueue(
                level,
                villagerId,
                senderName,
                recipientPlayerId,
                kind,
                "mcaconversations.letter.subject." + kind.key(),
                "mcaconversations.letter.body." + kind.key(),
                tokens,
                idOpt.get().familiarLocations().stream().findFirst(),
                Optional.empty());
    }

    public static int tickDeliveries(MinecraftServer server) {
        if (server == null) {
            return 0;
        }
        return tickDeliveriesPure(SocialLifeSavedData.get(server), WorldClock.gameTime(server),
                WorldClock.gameDay(server), CorrespondencePolicy.gate(server));
    }

    /**
     * Delivers every due letter {@code gate} allows. A letter it blocks or defers stays in transit,
     * unchanged, and is asked about again on the next pass (this runs once a second): nothing is
     * spent, duplicated or announced, and it is delivered once the evidence allows it, for instance
     * after its recipient logs in. The gate is built per pass, so one recipient's story read is shared
     * only within it.
     */
    public static int tickDeliveriesPure(SocialLifeSavedData data, long nowTick, long today,
                                         CorrespondencePolicy.Gate gate) {
        int delivered = 0;
        for (LetterRecord rec : List.copyOf(data.allLetters())) {
            if (!rec.delivered() && nowTick >= rec.deliverAtTick()
                    && gate.check(rec.senderVillagerId(), rec.recipientPlayerId()).allowed()) {
                LetterRecord next = rec.markDelivered();
                data.putLetter(next);
                delivered++;
                SocialEventBus.emit(
                        SocialEventType.NEWS_COMMUNICATED,
                        SOURCE,
                        Optional.of(rec.senderVillagerId()),
                        Optional.of(rec.recipientPlayerId()),
                        Set.of(rec.senderVillagerId(), rec.recipientPlayerId()),
                        Optional.empty(),
                        today,
                        nowTick,
                        SocialEventVisibility.PARTICIPANTS_ONLY,
                        Map.of("letter_id", rec.letterId().toString(), "kind", rec.kind().key()));
            }
        }
        return delivered;
    }

    public static boolean markRead(ServerPlayer player, UUID letterId) {
        if (player == null || player.getServer() == null || letterId == null) {
            return false;
        }
        SocialLifeSavedData data = SocialLifeSavedData.get(player.getServer());
        Optional<LetterRecord> opt = data.letter(letterId);
        if (opt.isEmpty()) {
            return false;
        }
        LetterRecord rec = opt.get();
        if (!player.getUUID().equals(rec.recipientPlayerId()) || !rec.delivered() || rec.read()) {
            return false;
        }
        data.putLetter(rec.markRead());
        return true;
    }

    public static boolean isAllowedReplyTag(String replyTag) {
        if (replyTag == null || replyTag.isBlank()) {
            return false;
        }
        String s = replyTag.trim();
        if (s.length() > 96) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '_' || c == '.' || c == '-';
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    public static boolean replyToLetter(ServerPlayer player, UUID letterId, String replyTag) {
        if (player == null || player.getServer() == null || letterId == null
                || !isAllowedReplyTag(replyTag)) {
            return false;
        }
        MinecraftServer server = player.getServer();
        SocialLifeSavedData data = SocialLifeSavedData.get(server);
        Optional<LetterRecord> opt = data.letter(letterId);
        if (opt.isEmpty()) {
            return false;
        }
        LetterRecord rec = opt.get();
        if (!player.getUUID().equals(rec.recipientPlayerId()) || !rec.delivered() || rec.playerReplyKey().isPresent()) {
            return false;
        }
        String sanitized = replyTag.trim();
        CorrespondencePolicy.Decision decision = CorrespondencePolicy.contact(server, rec.senderVillagerId(),
                player.getUUID());
        if (decision.verdict() == CorrespondencePolicy.Verdict.DEFER) {
            // Not established yet: nothing is stored, so answering later still earns its credit.
            return false;
        }
        data.putLetter(rec.withReply(sanitized));
        if (!decision.allowed()) {
            // The reply is kept on the letter; nothing is credited to a sender Townstead owns.
            return true;
        }
        RelationshipSavedData relData = RelationshipSavedData.get(server);
        RelationshipRecord rel = relData.getOrCreate(rec.senderVillagerId(), player.getUUID());
        rel.add(RelationshipDimension.FAMILIARITY, 0.04F);
        rel.add(RelationshipDimension.AFFECTION, 0.03F);
        rel.recordInteractionMetadata("correspondence", WorldClock.gameDay(server), WorldClock.gameTime(server), true);
        relData.markModified();

        SocialMemoryService.recordVerified(
                player.serverLevel(),
                rec.senderVillagerId(),
                Optional.of(player.getUUID()),
                Optional.empty(),
                MemoryCategory.MEANINGFUL_CONVERSATION,
                0.45F,
                0.40F,
                "correspondence_reply:" + letterId,
                SOURCE,
                sanitized,
                true,
                Optional.empty());
        return true;
    }
}
