package dev.otectus.mcaconversations.social.correspondence;

import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.api.v1.model.MemoryView;
import dev.otectus.mcaconversations.api.v1.spi.CorrespondenceDeliveryAdapter;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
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

        long delayTicks = DEFAULT_DELIVERY_TICKS;
        Optional<String> trackingId = Optional.empty();
        for (CorrespondenceDeliveryAdapter adapter : SocialExtensionRegistry.instance().correspondenceAdapters()) {
            try {
                CorrespondenceDeliveryAdapter.DeliveryReceipt receipt = adapter.dispatchLetter(
                        level,
                        senderVillagerId,
                        recipientPlayerId,
                        (kind == null ? LetterKind.FRIENDLY_LETTER : kind).key(),
                        Component.translatable(subjectKey == null ? "mcaconversations.letter.subject.friendly" : subjectKey),
                        originPos);
                if (receipt != null && receipt.handledPhysically()) {
                    delayTicks = Math.max(0L, receipt.estimatedDeliveryTicks());
                    trackingId = receipt.trackingId();
                    break;
                }
            } catch (Throwable ignored) {
            }
        }

        Optional<LetterRecord> created = composePure(
                data, senderVillagerId, senderName, recipientPlayerId, kind, subjectKey, bodyKey,
                tokens, settlementName, originPos, today, nowTick, delayTicks, trackingId);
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
        if (data == null || senderVillagerId == null || recipientPlayerId == null) {
            return Optional.empty();
        }
        if (data.lettersSentToPlayerOnDay(recipientPlayerId, today) >= SocialBudgets.CORRESPONDENCE_PER_PLAYER_DAY_CAP) {
            return Optional.empty();
        }
        LetterKind safeKind = kind == null ? LetterKind.FRIENDLY_LETTER : kind;
        long deliverAt = nowTick + Math.max(0L, deliveryDelayTicks);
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
                deliveryDelayTicks <= 0L,
                false,
                Optional.empty(),
                trackingId);
        data.putLetter(record);
        return Optional.of(record);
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
        SocialLifeSavedData data = SocialLifeSavedData.get(server);
        long nowTick = WorldClock.gameTime(server);
        long today = WorldClock.gameDay(server);
        int delivered = 0;
        for (LetterRecord rec : data.allLetters()) {
            if (!rec.delivered() && nowTick >= rec.deliverAtTick()) {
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
        if (!player.getUUID().equals(rec.recipientPlayerId()) || !rec.delivered()) {
            return false;
        }
        data.putLetter(rec.markRead());
        return true;
    }

    public static boolean replyToLetter(ServerPlayer player, UUID letterId, String replyTag) {
        if (player == null || player.getServer() == null || letterId == null
                || replyTag == null || replyTag.isBlank()) {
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
        data.putLetter(rec.withReply(sanitized));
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
