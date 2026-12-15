package dev.otectus.mcaconversations.social.progression;

import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemoryService;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipRecord;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;
import java.util.UUID;

/**
 * Coordinates voluntary bedside care visits and post-illness recovery follow-ups without coercive
 * urgency timers (CONV-206).
 */
public final class MedicineCareVisitService {

    private static final ResourceLocation SOURCE = ResourceLocation.tryBuild("mcaconversations", "medicine");

    public record CareVisitResult(
            boolean recorded,
            String followUpTopicKey,
            float gratitudeAdded) {
    }

    private MedicineCareVisitService() {
    }

    public static CareVisitResult recordCareVisitPure(
            RelationshipSavedData relationships,
            SocialMemorySavedData memories,
            UUID patientNpcId,
            UUID caregiverPlayerId,
            String remedyTag,
            long businessDay) {
        if (relationships == null || memories == null || patientNpcId == null || caregiverPlayerId == null
                || remedyTag == null || remedyTag.isBlank()) {
            return new CareVisitResult(false, "", 0.0F);
        }
        RelationshipRecord rel = relationships.getOrCreate(patientNpcId, caregiverPlayerId);
        rel.add(RelationshipDimension.GRATITUDE, 0.08F);
        rel.add(RelationshipDimension.TRUST, 0.05F);
        rel.recordInteractionMetadata("care_visit:" + remedyTag.trim(), businessDay, businessDay * 24_000L, true);
        relationships.markModified();

        SocialMemoryService.recordTurningPoint(
                memories, patientNpcId, caregiverPlayerId, Optional.empty(), Optional.empty(),
                businessDay, MemoryCategory.ASSISTANCE,
                "care_visit:" + remedyTag.trim(),
                "care_visit_" + remedyTag.trim(),
                SOURCE, 0.72F, false);

        return new CareVisitResult(true, "mcaconversations.care.recovery_followup", 0.08F);
    }
}
