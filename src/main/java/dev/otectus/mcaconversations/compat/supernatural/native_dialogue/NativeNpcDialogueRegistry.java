package dev.otectus.mcaconversations.compat.supernatural.native_dialogue;

import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Reloadable registry of {@code data/mcaconversations/supernatural_dialogues/*.json} packs.
 */
public final class NativeNpcDialogueRegistry {

    private static volatile Map<String, NativeNpcDialoguePack> packs = Map.of();

    private NativeNpcDialogueRegistry() {
    }

    public static Optional<NativeNpcDialoguePack> get(String npcType) {
        if (npcType == null || npcType.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(packs.get(npcType));
    }

    public static Map<String, NativeNpcDialoguePack> all() {
        return packs;
    }

    public static void replaceForTest(Map<String, NativeNpcDialoguePack> testPacks) {
        packs = testPacks == null ? Map.of() : Map.copyOf(testPacks);
    }

    public static PreparableReloadListener reloadListener() {
        return new PreparableReloadListener() {
            @Override
            public CompletableFuture<Void> reload(
                    PreparationBarrier barrier,
                    ResourceManager resourceManager,
                    ProfilerFiller preparationsProfiler,
                    ProfilerFiller applyProfiler,
                    Executor backgroundExecutor,
                    Executor gameExecutor) {
                return CompletableFuture.supplyAsync(() -> stage(resourceManager), backgroundExecutor)
                        .thenCompose(barrier::wait)
                        .thenAcceptAsync(staged -> packs = staged, gameExecutor);
            }
        };
    }

    private static Map<String, NativeNpcDialoguePack> stage(ResourceManager resourceManager) {
        Map<String, NativeNpcDialoguePack> loaded = new LinkedHashMap<>();
        try {
            Map<ResourceLocation, Resource> found = resourceManager.listResources(
                    "supernatural_dialogues",
                    loc -> loc.getNamespace().equals(McaConversations.MOD_ID) && loc.getPath().endsWith(".json"));
            for (Map.Entry<ResourceLocation, Resource> entry : found.entrySet()) {
                try (Reader reader = new InputStreamReader(entry.getValue().open(), StandardCharsets.UTF_8)) {
                    var json = JsonParser.parseReader(reader).getAsJsonObject();
                    NativeNpcDialoguePack pack = NativeNpcDialoguePack.fromJson(json);
                    loaded.put(pack.npcType(), pack);
                } catch (Throwable t) {
                    McaConversations.LOGGER.warn("Failed loading supernatural dialogue pack {}: {}",
                            entry.getKey(), t.toString());
                }
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.warn("Failed enumerating supernatural dialogue packs: {}", t.toString());
        }
        return Map.copyOf(loaded);
    }
}
