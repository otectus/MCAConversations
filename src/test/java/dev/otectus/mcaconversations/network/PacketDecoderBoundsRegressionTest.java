package dev.otectus.mcaconversations.network;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Verifies S2C packet decoders reject negative and oversized VarInt list lengths with
 * {@link DecoderException} instead of triggering negative-capacity allocations or OOM amplification.
 */
class PacketDecoderBoundsRegressionTest {

    @Test
    void nativeNpcDialogueOpenRejectsNegativeAndOversizedChoiceCounts() {
        assertNativeOpenRejected(-1);
        assertNativeOpenRejected(33);
    }

    private static void assertNativeOpenRejected(int count) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buf.writeUUID(UUID.randomUUID());
            buf.writeVarInt(42);
            buf.writeUUID(UUID.randomUUID());
            buf.writeUtf("Ada", 128);
            buf.writeUtf("badge", 128);
            buf.writeUtf("root", 64);
            buf.writeVarInt(1);
            buf.writeUtf("prompt", 128);
            buf.writeUtf("", 128);
            buf.writeBoolean(false);
            buf.writeVarInt(count);
            assertThrows(DecoderException.class, () -> NativeNpcDialogueOpenS2C.decode(buf),
                    "NativeNpcDialogueOpenS2C must reject choice count " + count);
        } finally {
            buf.release();
        }
    }

    @Test
    void dynamicAudiencePageRejectsNegativeAndOversizedCategoryCounts() {
        assertDynamicPageRejected(-1);
        assertDynamicPageRejected(DynamicAudiencePageS2C.MAX_CATEGORIES + 1);
    }

    private static void assertDynamicPageRejected(int categoryCount) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ConversationRef.write(buf, ConversationRef.NONE);
            buf.writeVarLong(1L);
            buf.writeUtf("overview", 64);
            buf.writeUtf("", 64);
            buf.writeUtf("line", 512);
            buf.writeUtf("", 256);
            buf.writeBoolean(false);
            ConversationRef.writeOptionalUuid(buf, null);
            buf.writeBoolean(false);
            buf.writeUtf("", 128);
            buf.writeVarInt(categoryCount);
            assertThrows(DecoderException.class, () -> DynamicAudiencePageS2C.decode(buf),
                    "DynamicAudiencePageS2C must reject category count " + categoryCount);
        } finally {
            buf.release();
        }
    }

    @Test
    void socialRunecraftSyncRejectsNegativeAndOversizedStandingCounts() {
        assertRunecraftSyncRejected(-1);
        assertRunecraftSyncRejected(SocialRunecraftSyncS2CPacket.MAX_LIST_ITEMS + 1);
    }

    private static void assertRunecraftSyncRejected(int standingCount) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buf.writeVarInt(standingCount);
            assertThrows(DecoderException.class, () -> SocialRunecraftSyncS2CPacket.STREAM_CODEC.decode(buf),
                    "SocialRunecraftSyncS2CPacket must reject standing count " + standingCount);
        } finally {
            buf.release();
        }
    }
}
