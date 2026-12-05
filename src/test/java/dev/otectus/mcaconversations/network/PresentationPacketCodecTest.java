package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.expression.ExpressionBackend;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The protocol-6 presentation packets round-trip and refuse anything out of bounds before allocating. */
class PresentationPacketCodecTest {

    private static final UUID ACTOR = UUID.randomUUID();

    @Test
    void expressionStartAndStopRoundTrip() {
        ExpressionStartS2C start = new ExpressionStartS2C(3L, ACTOR, 41, 7L, 99L, "mcaconversations:grateful",
                List.of("mcaconversations:acknowledge"), 0b101, 12345L, 35);
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        ExpressionStartS2C.encode(start, buffer);
        assertEquals(start, ExpressionStartS2C.decode(buffer));
        ExpressionStopS2C stop = new ExpressionStopS2C(3L, ACTOR, 41, 7L, 99L, ExpressionBackend.StopReason.DANGER);
        FriendlyByteBuf stopBuffer = new FriendlyByteBuf(Unpooled.buffer());
        ExpressionStopS2C.encode(stop, stopBuffer);
        assertEquals(stop, ExpressionStopS2C.decode(stopBuffer));
    }

    @Test
    void anOversizedOrMalformedStartIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new ExpressionStartS2C(1L, ACTOR, 1, 1L, 1L,
                "mcaconversations:x", List.of(), 1, 0L, 121), "duration beyond the hard cap");
        assertThrows(IllegalArgumentException.class, () -> new ExpressionStartS2C(1L, ACTOR, 1, 1L, 1L,
                "not an id", List.of(), 1, 0L, 20));
        assertThrows(IllegalArgumentException.class, () -> new ExpressionStartS2C(1L, ACTOR, 1, 1L, 1L,
                "mcaconversations:x", List.of(), 1 << 12, 0L, 20), "an unknown bone bit");
        FriendlyByteBuf hostile = new FriendlyByteBuf(Unpooled.buffer());
        hostile.writeVarLong(1L);
        hostile.writeUUID(ACTOR);
        hostile.writeVarInt(1);
        hostile.writeVarLong(1L);
        hostile.writeVarLong(1L);
        hostile.writeUtf("mcaconversations:x");
        hostile.writeVarInt(1_000_000);
        assertThrows(DecoderException.class, () -> ExpressionStartS2C.decode(hostile));
    }

    @Test
    void attentionSnapshotsAndDeltasRoundTripAndAreBounded() {
        AttentionEntry entry = new AttentionEntry(ACTOR, 5, 777L, "romance", 2, "gui.mcaconversations.signal.romance", 3,
                4000L, true);
        AttentionSnapshotS2C snapshot = new AttentionSnapshotS2C(2L, 1L, List.of(entry));
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        AttentionSnapshotS2C.encode(snapshot, buffer);
        assertEquals(snapshot, AttentionSnapshotS2C.decode(buffer));
        AttentionDeltaS2C delta = new AttentionDeltaS2C(2L, 2L, List.of(entry), List.of(UUID.randomUUID()));
        FriendlyByteBuf deltaBuffer = new FriendlyByteBuf(Unpooled.buffer());
        AttentionDeltaS2C.encode(delta, deltaBuffer);
        assertEquals(delta, AttentionDeltaS2C.decode(deltaBuffer));
        FriendlyByteBuf hostile = new FriendlyByteBuf(Unpooled.buffer());
        hostile.writeVarLong(2L);
        hostile.writeVarLong(1L);
        hostile.writeVarInt(AttentionSnapshotS2C.MAX_ENTRIES + 1);
        assertThrows(DecoderException.class, () -> AttentionSnapshotS2C.decode(hostile));
    }

    @Test
    void anEntryCarriesOnlyABoundedCategoryAndLabel() {
        assertThrows(IllegalArgumentException.class, () -> new AttentionEntry(ACTOR, 1, 1L, "Romance!", 1,
                "gui.mcaconversations.signal.romance", 1, 1L, true));
        assertThrows(IllegalArgumentException.class, () -> new AttentionEntry(ACTOR, 1, 1L, "romance", 9,
                "gui.mcaconversations.signal.romance", 1, 1L, true));
        assertThrows(IllegalArgumentException.class, () -> new AttentionEntry(ACTOR, 1, 1L, "romance", 1,
                "a label with spaces", 1, 1L, true));
    }

    @Test
    void theClientRequestsRoundTrip() {
        AttentionSnoozeC2S snooze = new AttentionSnoozeC2S(55L, AttentionSnoozeC2S.Mode.MUTE_VILLAGER);
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        AttentionSnoozeC2S.encode(snooze, buffer);
        assertEquals(snooze, AttentionSnoozeC2S.decode(buffer));
        PresentationCapabilitiesC2S capabilities = new PresentationCapabilitiesC2S(1, 99L, false, true);
        FriendlyByteBuf capsBuffer = new FriendlyByteBuf(Unpooled.buffer());
        PresentationCapabilitiesC2S.encode(capabilities, capsBuffer);
        assertEquals(capabilities, PresentationCapabilitiesC2S.decode(capsBuffer));
    }
}
