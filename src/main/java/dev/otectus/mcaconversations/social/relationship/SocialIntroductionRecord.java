package dev.otectus.mcaconversations.social.relationship;

import dev.otectus.mcaconversations.api.v1.model.SocialIntroductionView;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.Optional;
import java.util.UUID;

/**
 * Persistent verifiable social introduction enabling sponsor-backed entry past STRANGER gating.
 */
public record SocialIntroductionRecord(
        UUID introId,
        UUID sponsorNpcUuid,
        String targetNpcOrRole,
        Optional<String> targetSettlementId,
        String reasonKey,
        long issuedDay,
        boolean redeemed) {

    public SocialIntroductionRecord {
        targetNpcOrRole = targetNpcOrRole == null ? "" : targetNpcOrRole.trim();
        targetSettlementId = targetSettlementId == null ? Optional.empty() : targetSettlementId;
        reasonKey = reasonKey == null ? "" : reasonKey.trim();
    }

    public SocialIntroductionView toApiView() {
        return new SocialIntroductionView(
                introId, sponsorNpcUuid, targetNpcOrRole, targetSettlementId, reasonKey, issuedDay, redeemed);
    }

    public SocialIntroductionRecord markRedeemed() {
        return redeemed ? this
                : new SocialIntroductionRecord(
                        introId, sponsorNpcUuid, targetNpcOrRole, targetSettlementId, reasonKey, issuedDay, true);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", introId);
        tag.putUUID("sponsor", sponsorNpcUuid);
        tag.putString("target", targetNpcOrRole);
        targetSettlementId.ifPresent(s -> tag.putString("settlement", s));
        tag.putString("reason", reasonKey);
        tag.putLong("day", issuedDay);
        tag.putBoolean("redeemed", redeemed);
        return tag;
    }

    public static SocialIntroductionRecord load(CompoundTag tag) {
        if (tag == null || !tag.hasUUID("id") || !tag.hasUUID("sponsor")) {
            return null;
        }
        return new SocialIntroductionRecord(
                tag.getUUID("id"),
                tag.getUUID("sponsor"),
                tag.getString("target"),
                tag.contains("settlement", Tag.TAG_STRING)
                        ? Optional.of(tag.getString("settlement")) : Optional.empty(),
                tag.getString("reason"),
                tag.getLong("day"),
                tag.getBoolean("redeemed"));
    }
}
