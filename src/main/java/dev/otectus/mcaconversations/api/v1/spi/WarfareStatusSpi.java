package dev.otectus.mcaconversations.api.v1.spi;

import dev.otectus.mcaconversations.api.v1.model.WarfareStatusView;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.Optional;

/**
 * SPI exposing settlement-scoped route threats and warfare alerts without static realm dependencies.
 */
public interface WarfareStatusSpi {

    ResourceLocation id();

    Optional<WarfareStatusView> inspectWarfareStatus(ServerLevel level, Optional<String> settlementId);
}
