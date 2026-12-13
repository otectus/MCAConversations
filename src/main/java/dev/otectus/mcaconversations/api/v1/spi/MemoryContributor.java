package dev.otectus.mcaconversations.api.v1.spi;

import dev.otectus.mcaconversations.api.v1.model.MemoryView;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.UUID;

/**
 * SPI allowing external mods to contribute provenance-verified memories for a villager-player pair.
 */
public interface MemoryContributor {
    ResourceLocation id();

    List<MemoryView> contributeMemories(ServerLevel level, UUID villagerId, UUID targetPlayerId);
}
