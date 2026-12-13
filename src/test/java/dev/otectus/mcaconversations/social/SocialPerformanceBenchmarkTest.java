package dev.otectus.mcaconversations.social;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.api.v1.model.MemoryTier;
import dev.otectus.mcaconversations.conversation.ResourceOrigin;
import dev.otectus.mcaconversations.social.budget.SocialBudgets;
import dev.otectus.mcaconversations.social.dialogue.SocialDialogueCatalog;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
import dev.otectus.mcaconversations.social.memory.SocialMemoryRecord;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import dev.otectus.mcaconversations.social.network.SocialNetworkSavedData;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import dev.otectus.mcaconversations.support.TestPaths;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Representative 500-villager scalability &amp; performance benchmark measuring dialogue selection,
 * bounded social event bus drain throughput, and persistent NBT serialization footprint.
 */
class SocialPerformanceBenchmarkTest {

    @AfterEach
    void cleanup() {
        SocialEventBus.reset();
        SocialBudgets.resetCounters();
    }

    @Test
    void measures500VillagerDialogueSelectionEventThroughputAndPersistenceOverhead() throws Exception {
        Path dialoguesDir = TestPaths.of("src/main/resources/data/mcaconversations/social_dialogues");
        Map<ResourceOrigin, JsonObject> docs = new LinkedHashMap<>();
        try (Stream<Path> s = Files.list(dialoguesDir)) {
            for (Path p : s.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                docs.put(new ResourceOrigin(
                                ResourceLocation.tryBuild("mcaconversations", p.getFileName().toString()),
                                "builtin", p.getFileName().toString()),
                        JsonParser.parseString(Files.readString(p, StandardCharsets.UTF_8)).getAsJsonObject());
            }
        }
        SocialDialogueCatalog catalog = SocialDialogueCatalog.parseAndValidate(docs).catalog();

        SocialDialogueCatalog.EvaluationContext evalCtx = new SocialDialogueCatalog.EvaluationContext(
                0.5F, 0.05F, 0.6F, 0.5F, "contentment",
                Set.of("friend", "neighbor"), Set.of("fishing"), Set.of("carpentry"),
                "minecraft:blacksmith", "adult", "", Set.of(), Map.of(), Set.of());

        long tSelectStart = System.nanoTime();
        int matched = 0;
        for (int i = 0; i < 500; i++) {
            if (catalog.selectBest(evalCtx, i).isPresent()) {
                matched++;
            }
        }
        double selectMs = (System.nanoTime() - tSelectStart) / 1_000_000.0D;
        assertTrue(matched == 500);
        assertTrue(selectMs < 250.0D, "500 dialogue selections too slow: " + selectMs + "ms");

        SocialEventBus.reset();
        long tBusStart = System.nanoTime();
        ResourceLocation src = ResourceLocation.tryBuild("mcaconversations", "bench");
        for (int i = 0; i < SocialBudgets.MAX_EVENT_QUEUE_CAPACITY; i++) {
            SocialEventBus.emit(SocialEventType.MEANINGFUL_TOPIC_DISCUSSED, src,
                    Optional.empty(), Optional.empty(), Set.of(), Optional.empty(),
                    10L, i, SocialEventVisibility.PUBLIC, Map.of("i", Integer.toString(i)));
        }
        int drained = 0;
        while (SocialEventBus.pendingCount() > 0) {
            drained += SocialEventBus.drain(null);
        }
        double busMs = (System.nanoTime() - tBusStart) / 1_000_000.0D;
        assertTrue(drained == SocialBudgets.MAX_EVENT_QUEUE_CAPACITY);
        assertTrue(busMs < 250.0D, "512-event bus throughput too slow: " + busMs + "ms");

        SocialNetworkSavedData network = SocialNetworkSavedData.load(new CompoundTag());
        RelationshipSavedData relationships = RelationshipSavedData.load(new CompoundTag());
        SocialMemorySavedData memories = SocialMemorySavedData.load(new CompoundTag());
        List<UUID> npcs = new ArrayList<>(500);
        UUID player = UUID.randomUUID();
        for (int i = 0; i < 500; i++) {
            UUID id = new UUID(0x5000L, i + 1L);
            npcs.add(id);
            relationships.getOrCreate(id, player).add(RelationshipDimension.FAMILIARITY, 0.35F);
            memories.putOrConsolidate(new SocialMemoryRecord(
                    UUID.randomUUID(), id, Optional.of(player), Optional.empty(), Optional.empty(),
                    5L, MemoryCategory.MEANINGFUL_CONVERSATION, MemoryTier.RECURRING, 0.6F, 0.6F,
                    "bench", src, "trade", 1, false, Optional.empty()));
        }
        for (int i = 0; i < 500; i++) {
            for (int k = 1; k <= 6; k++) {
                network.recordInteraction(npcs.get(i), npcs.get((i + k) % 500), "neighbor",
                        0.3F, 0.2F, 0.2F, 0.0F, 0.1F, 10L);
            }
        }

        long tNbtStart = System.nanoTime();
        CompoundTag netTag = network.save(new CompoundTag());
        CompoundTag relTag = relationships.save(new CompoundTag());
        CompoundTag memTag = memories.save(new CompoundTag());
        double nbtSaveMs = (System.nanoTime() - tNbtStart) / 1_000_000.0D;

        assertTrue(netTag.sizeInBytes() > 0 && relTag.sizeInBytes() > 0 && memTag.sizeInBytes() > 0);
        assertTrue(nbtSaveMs < 1000.0D, "500-villager NBT save exceeded 1s: " + nbtSaveMs + "ms");

        System.out.printf("[BENCHMARK 500-NPC] select500=%.3f ms (avg %.4f ms/npc) | bus512=%.3f ms | nbtSave=%.3f ms | bytes(net=%d, rel=%d, mem=%d)%n",
                selectMs, selectMs / 500.0D, busMs, nbtSaveMs,
                netTag.sizeInBytes(), relTag.sizeInBytes(), memTag.sizeInBytes());
    }
}
