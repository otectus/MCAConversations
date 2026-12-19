package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.compat.policy.InteractionPolicy.Route;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InteractionRouteCodecTest {

    private static final ResourceLocation OVERWORLD = ResourceLocation.withDefaultNamespace("overworld");
    private static final UUID SUBJECT = new UUID(1L, 2L);

    private static TownsteadSpecialActionsS2C roundTrip(TownsteadSpecialActionsS2C message) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        TownsteadSpecialActionsS2C.encode(message, buffer);
        TownsteadSpecialActionsS2C decoded = TownsteadSpecialActionsS2C.decode(buffer);
        assertEquals(0, buffer.readableBytes(), "trailing bytes");
        return decoded;
    }

    private static TownsteadSpecialActionsS2C route(Route route, int ttl, int flags, UUID session) {
        return new TownsteadSpecialActionsS2C(5L, OVERWORLD, SUBJECT, 42, 9L, 3L, 1L, ttl, route, flags, session);
    }

    @Test
    void aGenericGrantRoundTripsExactly() {
        int flags = TownsteadSpecialActionsS2C.FLAG_GENERIC_PROFILE | TownsteadSpecialActionsS2C.FLAG_CAREER_LINK;
        TownsteadSpecialActionsS2C grant = route(Route.GENERIC, 40, flags, new UUID(3L, 4L));
        assertEquals(grant, roundTrip(grant));
        assertTrue(grant.has(TownsteadSpecialActionsS2C.FLAG_CAREER_LINK));
        assertFalse(grant.has(TownsteadSpecialActionsS2C.FLAG_NUMERIC_OVERLAY));
    }

    @Test
    void aRevocationCarriesNoFlagsEvenIfAskedTo() {
        TownsteadSpecialActionsS2C revoke = route(Route.NATIVE, 0, TownsteadSpecialActionsS2C.KNOWN_FLAGS, null);
        TownsteadSpecialActionsS2C decoded = roundTrip(revoke);
        assertEquals(Route.NATIVE, decoded.route());
        assertEquals(0, decoded.flags());
        assertFalse(decoded.generic());
        assertFalse(decoded.has(TownsteadSpecialActionsS2C.FLAG_GENERIC_PROFILE));
    }

    /** Writes a payload by hand so bounds the encoder never produces can be tested. */
    private static TownsteadSpecialActionsS2C decodeRaw(String dimension, int runtimeId, long request, int ttl,
                                                        int route, int flags) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        buffer.writeLong(1L);
        buffer.writeUtf(dimension, TownsteadSpecialActionsS2C.MAX_DIMENSION_BYTES);
        buffer.writeUUID(SUBJECT);
        buffer.writeVarInt(runtimeId);
        buffer.writeLong(request);
        buffer.writeLong(1L);
        buffer.writeLong(1L);
        buffer.writeVarInt(ttl);
        buffer.writeByte(route);
        buffer.writeByte(flags);
        buffer.writeBoolean(false);
        return TownsteadSpecialActionsS2C.decode(buffer);
    }

    @Test
    void everyBrokenBoundDecodesAsMalformedAndNeverGrants() {
        assertFalse(decodeRaw("minecraft:overworld", 1, 1L, 10, 1, 1).malformed());
        TownsteadSpecialActionsS2C[] broken = {
                decodeRaw("minecraft:overworld", 1, 1L, 41, 1, 1),        // ttl past the cap
                decodeRaw("minecraft:overworld", 1, 1L, -1, 1, 1),        // negative ttl
                decodeRaw("minecraft:overworld", 1, 1L, 10, 9, 0),        // unknown route code
                decodeRaw("minecraft:overworld", 1, 1L, 10, 1, 1 << 5),   // unknown flag bit
                decodeRaw("minecraft:overworld", 1, 1L, 10, 2, 1),        // flags outside generic
                decodeRaw("minecraft:overworld", -1, 1L, 10, 1, 1),       // negative runtime id
                decodeRaw("minecraft:overworld", 1, -1L, 10, 1, 1),       // negative request
                decodeRaw("Not A Dimension!", 1, 1L, 10, 1, 1),           // unparsable dimension
        };
        for (TownsteadSpecialActionsS2C message : broken) {
            assertTrue(message.malformed(), message.toString());
            assertFalse(message.generic());
            assertFalse(message.has(TownsteadSpecialActionsS2C.FLAG_GENERIC_PROFILE));
        }
    }

    @Test
    void theRouteQueryRoundTrips() {
        InteractionRouteQueryC2S query = new InteractionRouteQueryC2S(OVERWORLD, SUBJECT, 42, 17L);
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        InteractionRouteQueryC2S.encode(query, buffer);
        assertEquals(query, InteractionRouteQueryC2S.decode(buffer));
        assertEquals(0, buffer.readableBytes());
    }
}
