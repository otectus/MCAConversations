package dev.otectus.mcaconversations.api.v1.model;

import java.util.Optional;
import java.util.UUID;

/**
 * Immutable social presentation view of an open contract or commission offer card.
 */
public record ContractOfferCard(
        String contractId,
        Optional<String> shareId,
        String titleKey,
        String itemOrServiceKey,
        int targetQuantity,
        Optional<UUID> posterId,
        Optional<UUID> preferredMakerId,
        Optional<String> settlementId,
        long expiresBusinessDay) {

    public ContractOfferCard {
        contractId = contractId == null ? "" : contractId.trim();
        shareId = shareId == null ? Optional.empty() : shareId;
        titleKey = titleKey == null ? "" : titleKey.trim();
        itemOrServiceKey = itemOrServiceKey == null ? "" : itemOrServiceKey.trim();
        targetQuantity = Math.max(1, targetQuantity);
        posterId = posterId == null ? Optional.empty() : posterId;
        preferredMakerId = preferredMakerId == null ? Optional.empty() : preferredMakerId;
        settlementId = settlementId == null ? Optional.empty() : settlementId;
        expiresBusinessDay = Math.max(0L, expiresBusinessDay);
    }
}
