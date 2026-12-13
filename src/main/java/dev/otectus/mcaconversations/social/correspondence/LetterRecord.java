package dev.otectus.mcaconversations.social.correspondence;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Persistent correspondence record grounded in real NPC identity, memory, relationship, or settlement
 * context. Supports abstract delivery for unloaded villagers and physical carrier hand-off via SPI.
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
        Optional<String> trackingId) {

    public LetterRecord {
        senderName = senderName == null ? "" : senderName;
        subjectKey = subjectKey == null ? "" : subjectKey;
        bodyKey = bodyKey == null ? "" : bodyKey;
        tokens = tokens == null ? Map.of() : Map.copyOf(tokens);
        settlementName = settlementName == null ? Optional.empty() : settlementName;
        originPos = originPos == null ? Optional.empty() : originPos;
        playerReplyKey = playerReplyKey == null ? Optional.empty() : playerReplyKey;
        trackingId = trackingId == null ? Optional.empty() : trackingId;
    }

    public LetterRecord markDelivered() {
        return delivered ? this : new LetterRecord(
                letterId, senderVillagerId, senderName, recipientPlayerId, kind,
                subjectKey, bodyKey, tokens, settlementName, originPos,
                sentGameDay, deliverAtTick, true, read, playerReplyKey, trackingId);
    }

    public LetterRecord markRead() {
        return read ? this : new LetterRecord(
                letterId, senderVillagerId, senderName, recipientPlayerId, kind,
                subjectKey, bodyKey, tokens, settlementName, originPos,
                sentGameDay, deliverAtTick, true, true, playerReplyKey, trackingId);
    }

    public LetterRecord withReply(String replyKey) {
        return new LetterRecord(
                letterId, senderVillagerId, senderName, recipientPlayerId, kind,
                subjectKey, bodyKey, tokens, settlementName, originPos,
                sentGameDay, deliverAtTick, true, true, Optional.ofNullable(replyKey), trackingId);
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
                tag.getBoolean("delivered"),
                tag.getBoolean("read"),
                tag.contains("reply", Tag.TAG_STRING) ? Optional.of(tag.getString("reply")) : Optional.empty(),
                tag.contains("tracking", Tag.TAG_STRING) ? Optional.of(tag.getString("tracking")) : Optional.empty());
    }
}
