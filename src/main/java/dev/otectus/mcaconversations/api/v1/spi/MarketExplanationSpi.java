package dev.otectus.mcaconversations.api.v1.spi;

import dev.otectus.mcaconversations.api.v1.model.MarketPriceState;
import dev.otectus.mcaconversations.api.v1.model.MarketQuantitySnapshot;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.Optional;

/**
 * SPI exposing grounded settlement market prices, stock levels, and causal explanations.
 */
public interface MarketExplanationSpi {

    ResourceLocation id();

    Optional<MarketPriceState> explainPrice(ServerLevel level, String itemOrCommodityId, Optional<String> settlementId);

    Optional<MarketQuantitySnapshot> inspectSupply(ServerLevel level, String itemOrCommodityId, Optional<String> settlementId);
}
