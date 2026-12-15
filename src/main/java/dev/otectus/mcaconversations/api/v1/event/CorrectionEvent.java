package dev.otectus.mcaconversations.api.v1.event;

import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Propagating epistemic amendment clearing or revising an earlier report identified by
 * {@code targetOriginEventId} (Runecraft Ch. 08 Proof Scene &amp; T05).
 */
public record CorrectionEvent(
        UUID correctionId,
        String targetOriginEventId,
        ResourceLocation issuingDomain,
        Optional<Integer> issuingSettlementId,
        long issuedBusinessDay,
        String amendmentReasonKey,
        Map<String, String> amendedFields,
        Optional<String> receiptId) {

    public CorrectionEvent {
        targetOriginEventId = targetOriginEventId == null ? "" : targetOriginEventId.trim();
        issuingSettlementId = issuingSettlementId == null ? Optional.empty() : issuingSettlementId;
        amendmentReasonKey = amendmentReasonKey == null ? "" : amendmentReasonKey.trim();
        amendedFields = amendedFields == null ? Map.of() : Map.copyOf(amendedFields);
        receiptId = receiptId == null ? Optional.empty() : receiptId;
    }
}
