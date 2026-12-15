package dev.otectus.mcaconversations.social.standing;

import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipRecord;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;

import java.util.Optional;
import java.util.UUID;

/**
 * Lets a trusted NPC act as a guild, civic, or loan guarantor using either deep personal
 * {@link RelationshipDimension#TRUST} or earned {@code FavorLedger} reciprocity, enforcing real
 * accountability when a vouched obligation defaults (Runecraft Ch. 06 / CONV-205).
 */
public final class GuarantorVouchInteraction {

    public static final float TRUST_VOUCH_THRESHOLD = 0.45F;

    public record VouchOutcome(
            boolean approved,
            boolean redeemedFavor,
            Optional<String> voucherId,
            String reasonKey) {
    }

    private GuarantorVouchInteraction() {
    }

    public static VouchOutcome requestGuarantorVouch(
            RelationshipSavedData relationships,
            UUID guarantorNpcId,
            UUID playerId,
            String obligationKey,
            long businessDay) {
        if (relationships == null || guarantorNpcId == null || playerId == null
                || obligationKey == null || obligationKey.isBlank()) {
            return new VouchOutcome(false, false, Optional.empty(), "mcaconversations.vouch.declined.invalid");
        }
        RelationshipRecord rel = relationships.peek(guarantorNpcId, playerId).orElse(null);
        if (rel == null) {
            return new VouchOutcome(false, false, Optional.empty(), "mcaconversations.vouch.declined.stranger");
        }
        if (rel.get(RelationshipDimension.RESENTMENT) >= 0.45F) {
            return new VouchOutcome(false, false, Optional.empty(), "mcaconversations.vouch.declined.resentment");
        }
        boolean favorAvailable = rel.favorLedger().canRedeemForGuarantorOrService();
        if (!favorAvailable && rel.get(RelationshipDimension.TRUST) < TRUST_VOUCH_THRESHOLD) {
            return new VouchOutcome(false, false, Optional.empty(), "mcaconversations.vouch.declined.insufficient_trust");
        }
        boolean usedFavor = false;
        if (favorAvailable) {
            usedFavor = rel.favorLedger().redeemOrReciprocate("guarantor:" + obligationKey.trim(), 1, businessDay);
        }
        rel.recordInteractionMetadata("guarantor_vouch", businessDay, businessDay * 24_000L, true);
        relationships.markModified();
        String voucherId = "vouch:" + guarantorNpcId + ":" + obligationKey.trim();
        return new VouchOutcome(true, usedFavor, Optional.of(voucherId), "mcaconversations.vouch.approved");
    }

    public static boolean recordDefaultOnVouch(
            RelationshipSavedData relationships,
            UUID guarantorNpcId,
            UUID playerId,
            long businessDay) {
        if (relationships == null || guarantorNpcId == null || playerId == null) {
            return false;
        }
        RelationshipRecord rel = relationships.getOrCreate(guarantorNpcId, playerId);
        rel.add(RelationshipDimension.TRUST, -0.20F);
        rel.add(RelationshipDimension.RELIABILITY, -0.25F);
        rel.add(RelationshipDimension.RESENTMENT, 0.15F);
        rel.recordInteractionMetadata("guarantor_defaulted", businessDay, businessDay * 24_000L, false);
        relationships.markModified();
        return true;
    }
}
