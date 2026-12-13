package dev.otectus.mcaconversations.api.v1.spi;

import dev.otectus.mcaconversations.api.v1.event.SocialEventView;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

/**
 * SPI listener invoked during budgeted server-tick event drains.
 */
public interface SocialEventListener {
    ResourceLocation id();

    void onSocialEvent(MinecraftServer server, SocialEventView event);
}
