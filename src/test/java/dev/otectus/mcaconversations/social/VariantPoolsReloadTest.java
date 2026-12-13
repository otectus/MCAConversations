package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.locale.VariantPools;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VariantPoolsReloadTest {

    @AfterEach
    void restorePools() {
        VariantPools.resetForTesting();
    }

    @Test
    void reloadMergesActiveResourceManagerPoolsAlongsideBundledDefaults() {
        String customLang = """
                {
                  "dialogue.test.custom_pack_pool/1": "First line",
                  "dialogue.test.custom_pack_pool/2": "Second longer line here",
                  "dialogue.test.custom_pack_pool/3": "Third"
                }""";
        ResourceLocation target = ResourceLocation.tryBuild("mcaconversations", "lang/en_us.json");
        Resource customResource = new Resource(
                null,
                (IoSupplier<InputStream>) () -> new ByteArrayInputStream(customLang.getBytes(StandardCharsets.UTF_8)));

        ResourceManager fakeManager = new ResourceManager() {
            @Override
            public Set<String> getNamespaces() {
                return Set.of("mcaconversations");
            }

            @Override
            public List<Resource> getResourceStack(ResourceLocation id) {
                return target.equals(id) ? List.of(customResource) : List.of();
            }

            @Override
            public Optional<Resource> getResource(ResourceLocation id) {
                return target.equals(id) ? Optional.of(customResource) : Optional.empty();
            }

            @Override
            public Map<ResourceLocation, Resource> listResources(String path, Predicate<ResourceLocation> filter) {
                return Map.of();
            }

            @Override
            public Map<ResourceLocation, List<Resource>> listResourceStacks(String path, Predicate<ResourceLocation> filter) {
                return Map.of();
            }

            @Override
            public Stream<net.minecraft.server.packs.PackResources> listPacks() {
                return Stream.empty();
            }
        };

        VariantPools.reload(fakeManager);
        assertEquals(3, VariantPools.poolSize("dialogue.test.custom_pack_pool"));
        assertTrue(VariantPools.variantLength("dialogue.test.custom_pack_pool", 2) > 10);
        assertTrue(VariantPools.poolSize("dialogue.conversations.work_offer.ask_terms") >= 2,
                "Bundled classpath pools must remain available after pack merge");
    }
}
