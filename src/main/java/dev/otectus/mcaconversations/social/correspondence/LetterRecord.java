package dev.otectus.mcaconversations.social.correspondence;

import dev.otectus.mcaconversations.api.v1.model.LetterLifecycleState;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Persistent correspondence record grounded in real NPC identity, memory, relationship, or settlement
 * context. Supports abstract delivery for unloaded villagers, physical attachments, route delay,
 * graceful {@link LetterLifecycleState#LATE_PIVOTED_FOLLOWUP} pivots, and carrier hand-off via SPI.
 */
public record LetterRecord(
        UUID letterId,
        UUID senderVillagerId,
        String senderName,
        UUID recipientPlayerId,
        LetterKind kind,
        String subjectKey,
        String bodyKey,
        Map<String, String> tokens,
        Optional<String> settlementName,
        Optional<BlockPos> originPos,
        long sentGameDay,
        long deliverAtTick,
        boolean delivered,
        boolean read,
        Optional<String> playerReplyKey,
        Optional<String> trackingId,
        LetterLifecycleState lifecycleState,
        List<LetterAttachment> attachments,
        boolean attachmentsClaimed,
        long routeDelayTicks,
        Optional<String> latePivotKey) {

    public LetterRecord {
        senderName = senderName == null ? "" : senderName;
        subjectKey = subjectKey == null ? "" : subjectKey;
        bodyKey = bodyKey == null ? "" : bodyKey;
        tokens = tokens == null ? Map.of() : Map.copyOf(tokens);
        settlementName = settlementName == null ? Optional.empty() : settlementName;
        originPos = originPos == null ? Optional.empty() : originPos;
        playerReplyKey = playerReplyKey == null ? Optional.empty() : playerReplyKey;
        trackingId = trackingId == null ? Optional.empty() : trackingId;
        attachments = attachments == null ? List.of() : List.copyOf(attachments);
        routeDelayTicks = Math.max(0L, routeDelayTicks);
        latePivotKey = latePivotKey == null ? Optional.empty() : latePivotKey;
        if (lifecycleState == null) {
            if (playerReplyKey.isPresent()) {
                lifecycleState = LetterLifecycleState.REPLIED;
            } else if (read) {
                lifecycleState = LetterLifecycleState.READ;
            } else if (delivered) {
                lifecycleState = LetterLifecycleState.DELIVERED;
            } else {
                lifecycleState = LetterLifecycleState.IN_TRANSIT;
            }
        }
    }

    /** Backwards-compatible 16-arg constructor for 1.8.x/pre-2.0.4 callers. */
    public LetterRecord(
            UUID letterId,
            UUID senderVillagerId,
            String senderName,
            UUID recipientPlayerId,
            LetterKind kind,
            String subjectKey,
            String bodyKey,
            Map<String, String> tokens,
            Optional<String> settlementName,
            Optional<BlockPos> originPos,
            long sentGameDay,
            long deliverAtTick,
            boolean delivered,
            boolean read,
            Optional<String> playerReplyKey,
            Optional<String> trackingId) {
        this(letterId, senderVillagerId, senderName, recipientPlayerId, kind, subjectKey, bodyKey,
                tokens, settlementName, originPos, sentGameDay, deliverAtTick, delivered, read,
                playerReplyKey, trackingId, null, List.of(), false, 0L, Optional.empty());
    }

    public LetterRecord markDelivered() {
        LetterLifecycleState next = lifecycleState == LetterLifecycleState.IN_TRANSIT
                ? LetterLifecycleState.DELIVERED : lifecycleState;
        return (delivered && next == lifecycleState) ? this : new LetterRecord(
                letterId, senderVillagerId, senderName, recipientPlayerId, kind,
                subjectKey, bodyKey, tokens, settlementName, originPos,
                sentGameDay, deliverAtTick, true, read, playerReplyKey, trackingId,
                next, attachments, attachmentsClaimed, routeDelayTicks, latePivotKey);
    }

    public LetterRecord markRead() {
        LetterLifecycleState next = (lifecycleState == LetterLifecycleState.IN_TRANSIT
                || lifecycleState == LetterLifecycleState.DELIVERED)
                ? LetterLifecycleState.READ : lifecycleState;
        return (read && next == lifecycleState) ? this : new LetterRecord(
                letterId, senderVillagerId, senderName, recipientPlayerId, kind,
                subjectKey, bodyKey, tokens, settlementName, originPos,
                sentGameDay, deliverAtTick, true, true, playerReplyKey, trackingId,
                next, attachments, attachmentsClaimed, routeDelayTicks, latePivotKey);
    }

    public LetterRecord withReply(String replyKey) {
        return new LetterRecord(
                letterId, senderVillagerId, senderName, recipientPlayerId, kind,
                subjectKey, bodyKey, tokens, settlementName, originPos,
                sentGameDay, deliverAtTick, true, true, Optional.ofNullable(replyKey), trackingId,
                LetterLifecycleState.REPLIED, attachments, attachmentsClaimed, routeDelayTicks, latePivotKey);
    }

    public LetterRecord claimAttachments() {
        if (attachmentsClaimed || attachments.isEmpty()) {
            return this;
        }
        return new LetterRecord(
                letterId, senderVillagerId, senderName, recipientPlayerId, kind,
                subjectKey, bodyKey, tokens, settlementName, originPos,
                sentGameDay, deliverAtTick, delivered, read, playerReplyKey, trackingId,
                lifecycleState, attachments, true, routeDelayTicks, latePivotKey);
    }

    public LetterRecord pivotForLateReturn(String pivotKey) {
        return new LetterRecord(
                letterId, senderVillagerId, senderName, recipientPlayerId, kind,
                subjectKey, bodyKey, tokens, settlementName, originPos,
                sentGameDay, deliverAtTick, true, read, playerReplyKey, trackingId,
                LetterLifecycleState.LATE_PIVOTED_FOLLOWUP, attachments, attachmentsClaimed,
                routeDelayTicks, Optional.ofNullable(pivotKey));
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", letterId);
        tag.putUUID("sender", senderVillagerId);
        tag.putString("sender_name", senderName);
        tag.putUUID("recipient", recipientPlayerId);
        tag.putString("kind", kind.key());
        tag.putString("subject", subjectKey);
        tag.putString("body", bodyKey);
        CompoundTag tok = new CompoundTag();
        for (Map.Entry<String, String> e : new TreeMap<>(tokens).entrySet()) {
            tok.putString(e.getKey(), e.getValue());
        }
        tag.put("tokens", tok);
        settlementName.ifPresent(s -> tag.putString("settlement", s));
        originPos.ifPresent(p -> tag.putLong("origin_pos", p.asLong()));
        tag.putLong("sent_day", sentGameDay);
        tag.putLong("deliver_tick", deliverAtTick);
        tag.putBoolean("delivered", delivered);
        tag.putBoolean("read", read);
        playerReplyKey.ifPresent(r -> tag.putString("reply", r));
        trackingId.ifPresent(t -> tag.putString("tracking", t));
        tag.putString("lifecycle", lifecycleState.key());
        if (!attachments.isEmpty()) {
            ListTag attList = new ListTag();
            for (LetterAttachment att : attachments) {
                attList.add(att.save());
            }
            tag.put("attachments", attList);
        }
        if (attachmentsClaimed) {
            tag.putBoolean("att_claimed", true);
        }
        if (routeDelayTicks > 0L) {
            tag.putLong("route_delay", routeDelayTicks);
        }
        latePivotKey.ifPresent(p -> tag.putString("late_pivot", p));
        return tag;
    }

    public static LetterRecord load(CompoundTag tag) {
        if (tag == null || !tag.hasUUID("id") || !tag.hasUUID("sender") || !tag.hasUUID("recipient")) {
            return null;
        }
        LetterKind kind = LetterKind.byKey(tag.getString("kind")).orElse(LetterKind.FRIENDLY_LETTER);
        Map<String, String> tokens = new LinkedHashMap<>();
        if (tag.contains("tokens", Tag.TAG_COMPOUND)) {
            CompoundTag tok = tag.getCompound("tokens");
            for (String k : tok.getAllKeys()) {
                tokens.put(k, tok.getString(k));
            }
        }
        boolean delivered = tag.getBoolean("delivered");
        boolean read = tag.getBoolean("read");
        Optional<String> reply = tag.contains("reply", Tag.TAG_STRING)
                ? Optional.of(tag.getString("reply")) : Optional.empty();
        LetterLifecycleState lifecycle = LetterLifecycleState.byKey(tag.getString("lifecycle")).orElse(null);

        List<LetterAttachment> atts = new ArrayList<>();
        if (tag.contains("attachments", Tag.TAG_LIST)) {
            ListTag list = tag.getList("attachments", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                LetterAttachment att = LetterAttachment.load(list.getCompound(i));
                if (att != null) {
                    atts.add(att);
                }
            }
        }

        return new LetterRecord(
                tag.getUUID("id"),
                tag.getUUID("sender"),
                tag.getString("sender_name"),
                tag.getUUID("recipient"),
                kind,
                tag.getString("subject"),
                tag.getString("body"),
                tokens,
                tag.contains("settlement", Tag.TAG_STRING) ? Optional.of(tag.getString("settlement")) : Optional.empty(),
                tag.contains("origin_pos", Tag.TAG_LONG) ? Optional.of(BlockPos.of(tag.getLong("origin_pos"))) : Optional.empty(),
                tag.getLong("sent_day"),
                tag.getLong("deliver_tick"),
                delivered,
                read,
                reply,
                tag.contains("tracking", Tag.TAG_STRING) ? Optional.of(tag.getString("tracking")) : Optional.empty(),
                lifecycle,
                atts,
                tag.getBoolean("att_claimed"),
                tag.getLong("route_delay"),
                tag.contains("late_pivot", Tag.TAG_STRING) ? Optional.of(tag.getString("late_pivot")) : Optional.empty());
    }
}
