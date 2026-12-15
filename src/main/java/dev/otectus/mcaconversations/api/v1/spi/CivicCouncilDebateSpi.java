package dev.otectus.mcaconversations.api.v1.spi;

import dev.otectus.mcaconversations.api.v1.model.CouncilDebateView;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.Optional;

/**
 * SPI exposing active settlement or realm council debates for civic social dialogue.
 */
public interface CivicCouncilDebateSpi {

    ResourceLocation id();

    List<CouncilDebateView> activeDebates(ServerLevel level, Optional<String> settlementId);
}
