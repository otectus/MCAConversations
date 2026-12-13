package dev.otectus.mcaconversations.api.v1.spi;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.UUID;

/**
 * SPI for external mods to supply key-value conversational context tokens without static coupling.
 */
public interface SocialContextProvider {
    ResourceLocation id();

    Map<String, String> collectContext(ServerLevel level, UUID villagerId, ServerPlayer player);
}
