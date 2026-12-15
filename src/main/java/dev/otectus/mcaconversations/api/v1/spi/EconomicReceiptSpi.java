package dev.otectus.mcaconversations.api.v1.spi;

import dev.otectus.mcaconversations.api.v1.model.ContractFailureKind;
import dev.otectus.mcaconversations.api.v1.model.ContractOfferCard;
import dev.otectus.mcaconversations.api.v1.model.DeliverySettledReceipt;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.Optional;

/**
 * SPI for authoritative delivery receipts, open contract offers, and contract failure
 * classification provided by companion commerce or quest systems.
 */
public interface EconomicReceiptSpi {

    ResourceLocation id();

    Optional<DeliverySettledReceipt> lookupReceipt(ServerLevel level, String receiptOrContractId);

    default List<ContractOfferCard> activeContractOffers(ServerLevel level, Optional<String> settlementId) {
        return List.of();
    }

    default Optional<ContractFailureKind> classifyContractFailure(ServerLevel level, String contractId) {
        return Optional.empty();
    }
}
