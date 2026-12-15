package dev.otectus.mcaconversations.api.v1.model;

import net.minecraft.resources.ResourceLocation;

/**
 * Grounded market price state with explicit causal classification (shortage, harvest surplus,
 * road disruption, toll shift, steady).
 */
public record MarketPriceState(
        ResourceLocation marketId,
        String itemOrCommodityId,
        int currentUnitPriceCopper,
        int baselineUnitPriceCopper,
        String causeCode,
        boolean volatileShift) {

    public MarketPriceState {
        itemOrCommodityId = itemOrCommodityId == null ? "" : itemOrCommodityId.trim();
        currentUnitPriceCopper = Math.max(0, currentUnitPriceCopper);
        baselineUnitPriceCopper = Math.max(0, baselineUnitPriceCopper);
        causeCode = causeCode == null || causeCode.isBlank() ? "steady" : causeCode.trim();
    }
}
