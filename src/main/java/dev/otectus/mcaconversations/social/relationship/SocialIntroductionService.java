package dev.otectus.mcaconversations.social.relationship;

import dev.otectus.mcaconversations.api.v1.model.NpcBondBaseline;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.network.NpcRelationEdge;
import dev.otectus.mcaconversations.social.network.SocialNetworkSavedData;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Issues and redeems verifiable {@link SocialIntroductionRecord} introductions that bypass
 * {@code STRANGER} gating on specialist topics and confer sponsor-weighted opening trust
 * (Runecraft Ch. 06).
 */
public final class SocialIntroductionService {

    public record RedemptionResult(
            boolean redeemed,
            boolean bypassesStrangerGate,
            float openingTrustBonus,
            Optional<UUID> sponsorNpcUuid,
            String citationKey) {
    }

    private SocialIntroductionService() {
    }

    public static Optional<SocialIntroductionRecord> issueIntroduction(
            SocialLifeSavedData life,
            UUID playerId,
            UUID sponsorNpcUuid,
            String targetNpcOrRole,
            Optional<String> targetSettlementId,
            String reasonKey,
            long businessDay) {
        if (life == null || playerId == null || sponsorNpcUuid == null
                || targetNpcOrRole == null || targetNpcOrRole.isBlank()) {
            return Optional.empty();
        }
        SocialIntroductionRecord rec = new SocialIntroductionRecord(
                UUID.randomUUID(),
                sponsorNpcUuid,
                targetNpcOrRole,
                targetSettlementId,
                reasonKey,
                businessDay,
                false);
        life.putIntroduction(playerId, rec);
        return Optional.of(rec);
    }

    public static RedemptionResult redeemIntroduction(
            SocialLifeSavedData life,
            SocialNetworkSavedData network,
            RelationshipSavedData relationships,
            UUID playerId,
            UUID targetNpcUuid,
            String targetRole,
            Optional<String> targetSettlementId,
            long businessDay) {
        if (life == null || playerId == null || targetNpcUuid == null) {
            return new RedemptionResult(false, false, 0.0F, Optional.empty(), "");
        }
        String normRole = targetRole == null ? "" : targetRole.trim().toLowerCase(Locale.ROOT);
        String targetUuidStr = targetNpcUuid.toString().toLowerCase(Locale.ROOT);
        SocialIntroductionRecord match = null;
        for (SocialIntroductionRecord candidate : life.introductionsForPlayer(playerId)) {
            if (candidate.redeemed()) {
                continue;
            }
            String t = candidate.targetNpcOrRole().toLowerCase(Locale.ROOT);
            boolean targetMatches = t.equals(targetUuidStr) || (!normRole.isEmpty() && t.equals(normRole));
            boolean settlementMatches = candidate.targetSettlementId().isEmpty()
                    || targetSettlementId == null
                    || targetSettlementId.isEmpty()
                    || candidate.targetSettlementId().get().equalsIgnoreCase(targetSettlementId.get());
            if (targetMatches && settlementMatches) {
                match = candidate;
                break;
            }
        }
        if (match == null) {
            return new RedemptionResult(false, false, 0.0F, Optional.empty(), "");
        }
        life.putIntroduction(playerId, match.markRedeemed());

        float trustBoost = 0.12F;
        if (network != null) {
            Optional<NpcRelationEdge> edgeOpt = network.peek(match.sponsorNpcUuid(), targetNpcUuid);
            if (edgeOpt.isPresent()) {
                NpcRelationEdge edge = edgeOpt.get();
                float baselineWeight = switch (edge.baselineTone()) {
                    case FAMILIAL_LOVE, WARM_FRIEND -> 0.18F;
                    case COLLEGIAL -> 0.12F;
                    case POLITE_NEUTRAL -> 0.06F;
                    case TENSE_RIVAL -> 0.02F;
                };
                float epistemicFactor = (edge.epistemicTrust() / 100.0F) * 0.10F;
                trustBoost = Math.max(0.02F, Math.min(0.35F, baselineWeight + epistemicFactor));
            }
        }
        if (relationships != null) {
            RelationshipRecord rel = relationships.getOrCreate(targetNpcUuid, playerId);
            rel.add(RelationshipDimension.TRUST, trustBoost);
            rel.add(RelationshipDimension.FAMILIARITY, 0.10F);
            rel.addRole(RelationshipRole.ACQUAINTANCE);
            rel.recordInteractionMetadata("introduction", businessDay, businessDay * 24_000L, true);
            relationships.markModified();
        }
        return new RedemptionResult(
                true,
                true,
                trustBoost,
                Optional.of(match.sponsorNpcUuid()),
                match.reasonKey());
    }
}
