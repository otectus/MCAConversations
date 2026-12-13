package dev.otectus.mcaconversations.api.v1.spi;

import dev.otectus.mcaconversations.api.v1.model.InformationView;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * SPI for external mods to inject provenance-tracked local or world news with epistemic levels.
 */
public interface InformationSourceProvider {
    ResourceLocation id();

    List<InformationView> collectInformation(
            ServerLevel level,
            Optional<Integer> settlementId,
            UUID listenerVillagerId);
}
