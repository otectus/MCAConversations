package dev.otectus.mcaconversations.api.v1.model;

import java.util.Optional;
import java.util.UUID;

/**
 * Authoritative economic delivery/settlement receipt provided by commerce or quest mods so
 * villagers narrate grounded fulfillment facts with separated maker/courier/installer voices.
 */
public record DeliverySettledReceipt(
        String contractId,
        String receiptId,
        Optional<String> originEventId,
        Optional<UUID> makerId,
        Optional<UUID> courierId,
        Optional<UUID> installerId,
        int quantitySettled,
        int uncoveredRemaining,
        String serviceStateKey,
        long settledBusinessDay) {

    public DeliverySettledReceipt {
        contractId = contractId == null ? "" : contractId.trim();
        receiptId = receiptId == null ? "" : receiptId.trim();
        originEventId = originEventId == null ? Optional.empty() : originEventId;
        makerId = makerId == null ? Optional.empty() : makerId;
        courierId = courierId == null ? Optional.empty() : courierId;
        installerId = installerId == null ? Optional.empty() : installerId;
        quantitySettled = Math.max(0, quantitySettled);
        uncoveredRemaining = Math.max(0, uncoveredRemaining);
        serviceStateKey = serviceStateKey == null ? "" : serviceStateKey.trim();
        settledBusinessDay = Math.max(0L, settledBusinessDay);
    }
}
