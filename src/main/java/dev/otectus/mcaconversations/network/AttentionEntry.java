package dev.otectus.mcaconversations.network;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * One attention signal as a client is allowed to know it (handoff §8.2): which villager, an opaque
 * token the server can recognise if the player snoozes it, the category whose icon to draw, the label
 * key the category may say, a revision and a lease.
 *
 * <p>What is deliberately absent: the topic, the episode, the hearts, the condition that made it
 * eligible, and anything about any other player. A heart icon arrives only at a player the server
 * already decided may see one; nothing is sent so that a client can be asked to hide it.
 *
 * @param actor    the villager's uuid, checked against {@code entityId} before anything is attached
 * @param entityId the villager's network id when the entry was built
 * @param token    opaque to the client; names this offer in a snooze request
 * @param category the category key ({@code [a-z0-9_]}, 32 characters at most)
 * @param urgency  0 (quiet) to 3 (urgent); orders the client's cull
 * @param labelKey the lang key of the label the category permits
 * @param revision changes when the offer changes, so a client can tell a new offer from a refresh
 * @param expiry   server game time after which the client drops it unless refreshed
 * @param fresh    true while it is new to this player; false for an optional quiet reminder
 */
public record AttentionEntry(UUID actor, int entityId, long token, String category, int urgency, String labelKey,
                             int revision, long expiry, boolean fresh) {

    public static final int MAX_CATEGORY_LENGTH = 32;
    public static final int MAX_LABEL_LENGTH = 128;
    private static final Pattern CATEGORY = Pattern.compile("[a-z0-9_]{1,32}");
    private static final Pattern LABEL = Pattern.compile("[a-z0-9_.]{1,128}");

    public AttentionEntry {
        if (actor == null || category == null || !CATEGORY.matcher(category).matches() || labelKey == null
                || !LABEL.matcher(labelKey).matches() || urgency < 0 || urgency > 3 || revision < 0) {
            throw new IllegalArgumentException("malformed attention entry");
        }
    }

    void write(FriendlyByteBuf buffer) {
        buffer.writeUUID(actor);
        buffer.writeVarInt(entityId);
        buffer.writeLong(token);
        buffer.writeUtf(category, MAX_CATEGORY_LENGTH);
        buffer.writeByte(urgency);
        buffer.writeUtf(labelKey, MAX_LABEL_LENGTH);
        buffer.writeVarInt(revision);
        buffer.writeVarLong(expiry);
        buffer.writeBoolean(fresh);
    }

    static AttentionEntry read(FriendlyByteBuf buffer) {
        UUID actor = buffer.readUUID();
        int entityId = buffer.readVarInt();
        long token = buffer.readLong();
        String category = buffer.readUtf(MAX_CATEGORY_LENGTH);
        int urgency = buffer.readByte();
        String label = buffer.readUtf(MAX_LABEL_LENGTH);
        int revision = buffer.readVarInt();
        long expiry = buffer.readVarLong();
        boolean fresh = buffer.readBoolean();
        try {
            return new AttentionEntry(actor, entityId, token, category, urgency, label, revision, expiry, fresh);
        } catch (IllegalArgumentException malformed) {
            throw new DecoderException(malformed.getMessage());
        }
    }
}
