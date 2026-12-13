package dev.otectus.mcaconversations.api.v1.spi;

import dev.otectus.mcaconversations.api.v1.event.SocialEventView;
import dev.otectus.mcaconversations.api.v1.model.MemoryView;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import java.util.List;

/**
 * Future integration contract for historical chronicle mods (e.g. Runic Chronicles).
 */
public interface WorldChronicleBridge {
    ResourceLocation id();

    void recordHistoricSocialEvent(MinecraftServer server, SocialEventView event, MemoryView memory);

    default List<String> recentWorldChronicles(MinecraftServer server, int limit) {
        return List.of();
    }
}
