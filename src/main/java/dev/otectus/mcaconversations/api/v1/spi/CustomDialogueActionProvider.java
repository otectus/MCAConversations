package dev.otectus.mcaconversations.api.v1.spi;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.UUID;

/**
 * SPI for custom server-executed dialogue actions invoked from datapack dialogue results.
 */
public interface CustomDialogueActionProvider {
    ResourceLocation actionId();

    boolean execute(
            ServerLevel level,
            UUID villagerId,
            ServerPlayer player,
            Map<String, String> parameters);
}
