package dev.otectus.mcaconversations.network;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class DialogueWireTest {
    @Test void exactLimitsRoundTripAndInvalidOffersNeverReachTheEncoder() {
        String id = "x".repeat(64), key = "y".repeat(128);
        UUID session = UUID.randomUUID();
        var choices = java.util.stream.IntStream.range(0, 32)
                .mapToObj(i -> new NativeNpcDialogueOpenS2C.ChoiceView(Integer.toString(i), key, true, false)).toList();
        var packet = new NativeNpcDialogueOpenS2C(session, 1, session, "名".repeat(128), key, id, 1, key, key, true, choices);
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            NativeNpcDialogueOpenS2C.encode(buf, packet);
            assertEquals(packet, NativeNpcDialogueOpenS2C.decode(buf));
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }
        assertThrows(IllegalArgumentException.class, () -> new NativeNpcDialogueOpenS2C.ChoiceView(id + "x", key, true, false));
        assertThrows(IllegalArgumentException.class, () -> new NativeNpcDialogueSelectC2S(session, 1, id + "x", false));
        assertThrows(IllegalArgumentException.class, () -> new NativeNpcDialogueOpenS2C(session, 1, session, "", key,
                id, 1, key + "x", key, true, choices));
        assertThrows(IllegalArgumentException.class, () -> new NativeNpcDialogueOpenS2C(session, 1, session, "", key,
                id, 1, key, key, true, List.of(choices.get(0), choices.get(0))));
        assertThrows(IllegalArgumentException.class, () -> new SocialActivityHudS2CPacket(session, key + "z", "active", 0, 1));
    }
}
