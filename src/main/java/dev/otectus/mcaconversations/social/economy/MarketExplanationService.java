package dev.otectus.mcaconversations.social.economy;

import dev.otectus.mcaconversations.api.v1.model.MarketPriceState;
import dev.otectus.mcaconversations.api.v1.model.MarketQuantitySnapshot;
import dev.otectus.mcaconversations.api.v1.spi.MarketExplanationSpi;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import net.minecraft.server.level.ServerLevel;

import java.util.Locale;
import java.util.Optional;

/**
 * Resolves market price causes and supply snapshots through {@link MarketExplanationSpi} without
 * ever fabricating commodity prices or fake market telemetry when no provider is installed.
 */
public final class MarketExplanationService {

    public record MarketExplanationView(
            MarketPriceState priceState,
            Optional<MarketQuantitySnapshot> supplySnapshot,
            String causeTranslationKey) {
    }

    private MarketExplanationService() {
    }

    public static Optional<MarketExplanationView> explainCommodity(
            ServerLevel level,
            String itemOrCommodityId,
            Optional<String> settlementId) {
        if (itemOrCommodityId == null || itemOrCommodityId.isBlank()) {
            return Optional.empty();
        }
        Optional<MarketPriceState> price = Optional.empty();
        Optional<MarketQuantitySnapshot> supply = Optional.empty();
        for (MarketExplanationSpi spi : SocialExtensionRegistry.instance().marketExplanationProviders()) {
            try {
                if (price.isEmpty()) {
                    price = spi.explainPrice(level, itemOrCommodityId, settlementId);
                }
                if (supply.isEmpty()) {
                    supply = spi.inspectSupply(level, itemOrCommodityId, settlementId);
                }
                if (price.isPresent() && supply.isPresent()) {
                    break;
                }
            } catch (Throwable ignored) {
            }
        }
        return formatPure(price, supply);
    }

    public static Optional<MarketExplanationView> formatPure(
            Optional<MarketPriceState> priceOpt,
            Optional<MarketQuantitySnapshot> supplyOpt) {
        if (priceOpt == null || priceOpt.isEmpty()) {
            return Optional.empty();
        }
        MarketPriceState price = priceOpt.get();
        String key = switch (price.causeCode().trim().toLowerCase(Locale.ROOT)) {
            case "shortage" -> "mcaconversations.market.cause.shortage";
            case "harvest_surplus" -> "mcaconversations.market.cause.harvest_surplus";
            case "road_disruption" -> "mcaconversations.market.cause.road_disruption";
            case "toll_change" -> "mcaconversations.market.cause.toll_change";
            default -> "mcaconversations.market.cause.steady";
        };
        return Optional.of(new MarketExplanationView(
                price,
                supplyOpt == null ? Optional.empty() : supplyOpt,
                key));
    }
}
