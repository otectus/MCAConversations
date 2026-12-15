package dev.otectus.mcaconversations.api.v1.model;

import java.util.Optional;

/**
 * Prose-first standing summary for a single {@link StandingAudience}, strictly decoupled from
 * confidential personal interpersonal trust.
 */
public record AudienceStandingView(
        StandingAudience audience,
        String standingBandKey,
        int numericScore,
        boolean confidentialPersonalTrustSeparated,
        Optional<String> primaryReasonKey) {

    public AudienceStandingView {
        audience = audience == null ? StandingAudience.SETTLEMENT_COMMONS : audience;
        standingBandKey = standingBandKey == null || standingBandKey.isBlank() ? "neutral" : standingBandKey.trim();
        numericScore = Math.max(-100, Math.min(100, numericScore));
        primaryReasonKey = primaryReasonKey == null ? Optional.empty() : primaryReasonKey;
    }
}
