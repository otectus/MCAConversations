package dev.otectus.mcaconversations.api.v1.model;

import net.minecraft.resources.ResourceLocation;

/**
 * Grounded supply snapshot reported by commerce/storage providers for market explanations.
 */
public record MarketQuantitySnapshot(
        ResourceLocation marketId,
        String itemOrCommodityId,
        int availableUnits,
        int targetBufferUnits,
        long observedBusinessDay,
        boolean trustedSurvey) {

    public MarketQuantitySnapshot {
        itemOrCommodityId = itemOrCommodityId == null ? "" : itemOrCommodityId.trim();
        availableUnits = Math.max(0, availableUnits);
        targetBufferUnits = Math.max(0, targetBufferUnits);
        observedBusinessDay = Math.max(0L, observedBusinessDay);
    }
}
