package dev.otectus.mcaconversations.api.v1.model;

import java.util.Optional;
import java.util.UUID;

/**
 * Verifiable social introduction issued by a friendly sponsor NPC (Runecraft Ch. 06).
 */
public record SocialIntroductionView(
        UUID introId,
        UUID sponsorNpcUuid,
        String targetNpcOrRole,
        Optional<String> targetSettlementId,
        String reasonKey,
        long issuedDay,
        boolean redeemed) {

    public SocialIntroductionView {
        targetNpcOrRole = targetNpcOrRole == null ? "" : targetNpcOrRole.trim();
        targetSettlementId = targetSettlementId == null ? Optional.empty() : targetSettlementId;
        reasonKey = reasonKey == null ? "" : reasonKey.trim();
    }
}
