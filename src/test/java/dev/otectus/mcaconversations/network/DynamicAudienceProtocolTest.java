package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies protocol 11 codecs, hard 16 KiB wire ceiling, input clamping, and client monotonic revision guards.
 */
class DynamicAudienceProtocolTest {

    @AfterEach
    void cleanup() {
        ClientDynamicAudienceState.clear();
    }

    @Test
    void networkProtocolIsCurrent() {
        assertEquals("13", NetworkProtocol.version());
    }

    @Test
    void allFourProtocolElevenPacketsRoundTripCleanly() {
        UUID session = UUID.randomUUID();
        UUID villager = UUID.randomUUID();
        UUID choice = UUID.randomUUID();
        UUID back = UUID.randomUUID();
        UUID op = UUID.randomUUID();
        ConversationRef ref = new ConversationRef(session, villager);

        var opt = new DynamicAudiencePageS2C.OptionPayload(
                choice, "Confirm appointment", "Registrar of Oakford", "", "CONFIRM",
                true, true, true, false, "task", "politics.appoint", Map.of("kingdom", "mcakingdoms:serenum"));
        var cat = new DynamicAudiencePageS2C.CategoryPayload(
                "mcakingdoms:politics", "mcakingdoms.audience.tab.politics", "1", 82, List.of(opt));
        var page = new DynamicAudiencePageS2C(
                ref, 7L, "mcakingdoms:politics", "staffing_review",
                "I can take on Registrar for Oakford.", "Review before confirming.",
                true, back, true, "Optional note", List.of(cat),
                "PENDING", op, "", "", Map.of());

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            DynamicAudiencePageS2C.encode(page, buf);
            assertTrue(buf.writerIndex() <= DynamicAudiencePageS2C.MAX_ENCODED_BYTES);
            DynamicAudiencePageS2C decoded = DynamicAudiencePageS2C.decode(buf);
            assertEquals(page, decoded);
        } finally {
            buf.release();
        }

        var select = new DynamicAudienceSelectC2S(ref, 7L, choice, "x".repeat(400));
        assertEquals(256, select.optionalInput().length(), "Input must clamp to 256 chars");
        FriendlyByteBuf buf2 = new FriendlyByteBuf(Unpooled.buffer());
        try {
            DynamicAudienceSelectC2S.encode(select, buf2);
            assertEquals(select, DynamicAudienceSelectC2S.decode(buf2));
        } finally {
            buf2.release();
        }

        var action = new DynamicAudienceActionC2S(ref, DynamicAudienceActionC2S.Action.CHECK, op.toString());
        FriendlyByteBuf buf3 = new FriendlyByteBuf(Unpooled.buffer());
        try {
            DynamicAudienceActionC2S.encode(action, buf3);
            assertEquals(action, DynamicAudienceActionC2S.decode(buf3));
        } finally {
            buf3.release();
        }

        var clear = new DynamicAudienceClearS2C(ref, 7L, "closed");
        FriendlyByteBuf buf4 = new FriendlyByteBuf(Unpooled.buffer());
        try {
            DynamicAudienceClearS2C.encode(clear, buf4);
            assertEquals(clear, DynamicAudienceClearS2C.decode(buf4));
        } finally {
            buf4.release();
        }
    }

    @Test
    void oversizedPageIsTrimmedUnderSixteenKiBWireBudget() {
        ConversationRef ref = new ConversationRef(UUID.randomUUID(), UUID.randomUUID());
        List<DynamicAudiencePageS2C.CategoryPayload> cats = new ArrayList<>();
        for (int c = 0; c < 8; c++) {
            List<DynamicAudiencePageS2C.OptionPayload> opts = new ArrayList<>();
            for (int o = 0; o < 8; o++) {
                opts.add(new DynamicAudiencePageS2C.OptionPayload(
                        UUID.randomUUID(), "L".repeat(160), "S".repeat(192), "D".repeat(192),
                        "B".repeat(32), true, false, false, false, "task", "politics.appoint",
                        Map.of("k1", "v".repeat(150), "k2", "v".repeat(150))));
            }
            cats.add(new DynamicAudiencePageS2C.CategoryPayload("mcakingdoms:cat" + c, "title." + c, "9", 80 + c, opts));
        }
        var huge = new DynamicAudiencePageS2C(ref, 1L, "mcakingdoms:cat0", "root",
                "P".repeat(512), "T".repeat(256), false, null, false, "", cats, "", null, "", "", Map.of());
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            DynamicAudiencePageS2C.encode(huge, buf);
            assertTrue(buf.writerIndex() <= DynamicAudiencePageS2C.MAX_ENCODED_BYTES,
                    "Encoded page exceeded 16 KiB budget: " + buf.writerIndex());
            DynamicAudiencePageS2C decoded = DynamicAudiencePageS2C.decode(buf);
            assertEquals(8, decoded.categories().size());
        } finally {
            buf.release();
        }
    }

    @Test
    void clientStateRejectsStaleRevisionAndClearsOnClose() {
        UUID session = UUID.randomUUID();
        UUID villager = UUID.randomUUID();
        ConversationRef ref = new ConversationRef(session, villager);
        var opt = new DynamicAudiencePageS2C.OptionPayload(
                UUID.randomUUID(), "Ask to serve", "", "", "", true, false, false, false, "", "", Map.of());
        var cat = new DynamicAudiencePageS2C.CategoryPayload("mcakingdoms:politics", "t", "", 82, List.of(opt));

        var p5 = new DynamicAudiencePageS2C(ref, 5L, "mcakingdoms:politics", "root", "Line 5", "",
                false, null, true, "Note", List.of(cat), "", null, "", "", Map.of());
        var p4 = new DynamicAudiencePageS2C(ref, 4L, "mcakingdoms:politics", "root", "Stale 4", "",
                false, null, false, "", List.of(cat), "", null, "", "", Map.of());

        ClientDynamicAudienceState.INSTANCE.onPage(p5);
        assertEquals(5L, ClientDynamicAudienceState.pageFor(villager).orElseThrow().pageRevision());

        // Out-of-order older revision MUST be dropped
        ClientDynamicAudienceState.INSTANCE.onPage(p4);
        assertEquals(5L, ClientDynamicAudienceState.pageFor(villager).orElseThrow().pageRevision());

        // Clear matching session removes state cleanly
        ClientDynamicAudienceState.INSTANCE.onClear(new DynamicAudienceClearS2C(ref, 5L, "closed"));
        assertTrue(ClientDynamicAudienceState.pageFor(villager).isEmpty());
    }

    @Test
    void theInstallGuideNamesThisVersionAndProtocol() throws java.io.IOException {
        var version = java.util.regex.Pattern.compile("(?m)^mod_version\\s*=\\s*(\\S+)")
                .matcher(java.nio.file.Files.readString(dev.otectus.mcaconversations.support.TestPaths.of("gradle.properties")));
        assertTrue(version.find());
        String current = "| `" + version.group(1) + "` | `" + NetworkProtocol.version() + "` |";
        long rows = java.nio.file.Files.readString(dev.otectus.mcaconversations.support.TestPaths.of("docs/GETTING_STARTED.md")).lines()
                .filter(line -> line.contains(current)).count();
        assertEquals(2, rows, "docs/GETTING_STARTED.md must list " + current + " for Forge and NeoForge");
    }
}
