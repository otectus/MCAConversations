package dev.otectus.mcaconversations.client.attention;

import dev.otectus.mcaconversations.network.AttentionEntry;
import dev.otectus.mcaconversations.network.AttentionSnapshotS2C;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SignalGlyphsTest {

    @AfterEach
    void clearState() {
        ClientAttentionState.clear();
    }

    @Test
    void staleEntryDoesNotIncludeNewMarker() {
        UUID freshActor = UUID.randomUUID();
        UUID staleActor = UUID.randomUUID();
        ClientAttentionState.snapshot(new AttentionSnapshotS2C(1L, 1L, List.of(
                new AttentionEntry(freshActor, 1, 10L, "news", 1, "gui.mcaconversations.signal.news", 1, 1000L, true),
                new AttentionEntry(staleActor, 2, 11L, "news", 1, "gui.mcaconversations.signal.news", 1, 1000L, false)
        )));

        Component freshLabel = SignalGlyphs.entryLabel(freshActor).orElseThrow();
        TranslatableContents freshRow = freshLabel.getSiblings().stream()
                .map(Component::getContents)
                .filter(TranslatableContents.class::isInstance)
                .map(TranslatableContents.class::cast)
                .findFirst().orElseThrow();
        assertEquals("gui.mcaconversations.signal.row", freshRow.getKey());

        Component staleLabel = SignalGlyphs.entryLabel(staleActor).orElseThrow();
        List<String> keys = staleLabel.getSiblings().stream()
                .map(Component::getContents)
                .filter(TranslatableContents.class::isInstance)
                .map(TranslatableContents.class::cast)
                .map(TranslatableContents::getKey)
                .toList();
        assertEquals(List.of("gui.mcaconversations.signal.news"), keys,
                "already-heard signals omit the (new) wrapper");
        assertTrue(keys.stream().noneMatch("gui.mcaconversations.signal.new"::equals));
    }
}
