package dev.otectus.mcaconversations.social.conflict;

import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.identity.Identity;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.social.emotion.EmotionEngine;
import dev.otectus.mcaconversations.social.emotion.EmotionalState;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
import dev.otectus.mcaconversations.social.memory.SocialMemoryService;
import dev.otectus.mcaconversations.social.personality.PersonalityVector;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipRecord;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import dev.otectus.mcaconversations.social.relationship.RelationshipService;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Manages real cause-backed interpersonal conflicts, boundary setting, apologies, and reconciliation.
 * Never generates arbitrary passive hostility decay.
 */
public final class ConflictService {

    private static final ResourceLocation SOURCE_CONFLICT = ResourceLocation.tryBuild("mcaconversations", "conflict");

    public enum ApologyOutcome {
        RECONCILED,
        ACKNOWLEDGED_STILL_HURT,
        REFUSED
    }

    private ConflictService() {
    }

    public static void recordConflict(
            Entity villager,
            ServerPlayer player,
            ConflictSeverity severity,
            String causeKey) {
        if (villager == null || player == null || severity == null || villager.getServer() == null) {
            return;
        }
        MinecraftServer server = villager.getServer();
        long today = WorldClock.gameDay(server);
        long nowTick = WorldClock.gameTime(server);

        RelationshipSavedData data = RelationshipSavedData.get(server);
        RelationshipRecord record = data.getOrCreate(villager.getUUID(), player.getUUID());
        record.add(RelationshipDimension.RESENTMENT, severity.resentmentDelta());
        record.add(RelationshipDimension.TRUST, severity.trustDelta());
        if (severity.reliabilityDelta() != 0.0F) {
            record.add(RelationshipDimension.RELIABILITY, severity.reliabilityDelta());
        }
        RelationshipService.syncAuthoritativeRoles(record, McaCompat.getHearts(player, villager),
                McaCompat.isMarriedToPlayer(villager, player.getUUID()),
                McaCompat.isEngagedWith(villager, player.getUUID()),
                McaCompat.isPromisedTo(villager, player.getUUID()),
                McaCompat.isRelative(player.serverLevel(), villager.getUUID(), player.getUUID()));
        data.markModified();

        String safeCause = (causeKey == null || causeKey.isBlank()) ? severity.name().toLowerCase(java.util.Locale.ROOT) : causeKey;
        EmotionEngine.recordCause(server, villager, player,
                severity == ConflictSeverity.MINOR_DISAGREEMENT ? EmotionalState.FRUSTRATION : EmotionalState.STRESS,
                severity == ConflictSeverity.MINOR_DISAGREEMENT ? 0.45F : 0.70F,
                SOURCE_CONFLICT, safeCause);

        SocialMemoryService.recordVerified(
                player.serverLevel(),
                villager.getUUID(),
                Optional.of(player.getUUID()),
                Optional.of(villager.blockPosition()),
                severity == ConflictSeverity.BETRAYAL || severity == ConflictSeverity.CRIMINAL_OFFENSE
                        ? MemoryCategory.BETRAYAL : MemoryCategory.DISAGREEMENT,
                severity == ConflictSeverity.MINOR_DISAGREEMENT ? 0.40F : 0.80F,
                0.75F,
                "conflict:" + safeCause,
                SOURCE_CONFLICT,
                safeCause,
                true,
                Optional.empty());

        SocialEventBus.emit(SocialEventType.SOCIAL_CONFLICT_OCCURRED, SOURCE_CONFLICT,
                Optional.of(villager.getUUID()), Optional.of(player.getUUID()),
                Set.of(villager.getUUID(), player.getUUID()), Optional.empty(),
                today, nowTick, SocialEventVisibility.PARTICIPANTS_ONLY,
                Map.of("severity", severity.name(), "cause", safeCause));
    }

    /** Evaluates an apology purely so boundaries and recovery rules are unit-testable. */
    public static ApologyOutcome evaluateApologyPure(
            PersonalityVector personality,
            RelationshipRecord relationship,
            ConflictSeverity maxSeverityFaced,
            boolean withRestitution) {
        if (relationship == null) {
            return ApologyOutcome.RECONCILED;
        }
        float resentment = relationship.get(RelationshipDimension.RESENTMENT);
        if (resentment < 0.08F) {
            return ApologyOutcome.RECONCILED;
        }
        float deescalation = personality == null ? 0.5F : personality.conflictDeescalation();
        float readiness = deescalation + (withRestitution ? 0.25F : 0.0F) + Math.max(0.0F, relationship.get(RelationshipDimension.AFFECTION) * 0.2F);

        if ((maxSeverityFaced == ConflictSeverity.CRIMINAL_OFFENSE || maxSeverityFaced == ConflictSeverity.BETRAYAL)
                && resentment >= 0.70F && !withRestitution && readiness < 0.80F) {
            return ApologyOutcome.REFUSED;
        }
        if (resentment >= 0.50F && readiness < 0.55F) {
            return ApologyOutcome.ACKNOWLEDGED_STILL_HURT;
        }
        return ApologyOutcome.RECONCILED;
    }

    public static ApologyOutcome offerApology(
            Entity villager,
            ServerPlayer player,
            ConflictSeverity severityHint,
            boolean withRestitution) {
        if (villager == null || player == null || villager.getServer() == null) {
            return ApologyOutcome.REFUSED;
        }
        MinecraftServer server = villager.getServer();
        long today = WorldClock.gameDay(server);
        long nowTick = WorldClock.gameTime(server);

        RelationshipSavedData data = RelationshipSavedData.get(server);
        RelationshipRecord record = data.getOrCreate(villager.getUUID(), player.getUUID());
        float resentment = record.get(RelationshipDimension.RESENTMENT);
        if (resentment <= 0 || ("apology".equals(record.lastCategoryTag()) && record.lastInteractionDay() == today)) {
            return ApologyOutcome.REFUSED;
        }
        PersonalityVector vec = Identity.personalityVector(villager);

        ApologyOutcome outcome = evaluateApologyPure(vec, record, severityHint, withRestitution);
        if (outcome == ApologyOutcome.REFUSED) {
            return outcome;
        }
        float reliefScale = outcome == ApologyOutcome.RECONCILED ? 0.45F : 0.20F;
        record.add(RelationshipDimension.RESENTMENT, -reliefScale);
        // Relief may only restore a fraction of the trust lost to a disagreement.
        record.add(RelationshipDimension.TRUST, Math.min(resentment, reliefScale) * 0.25F);
        record.recordInteractionMetadata("apology", today, nowTick, true);
        RelationshipService.syncAuthoritativeRoles(record, McaCompat.getHearts(player, villager),
                McaCompat.isMarriedToPlayer(villager, player.getUUID()),
                McaCompat.isEngagedWith(villager, player.getUUID()),
                McaCompat.isPromisedTo(villager, player.getUUID()),
                McaCompat.isRelative(player.serverLevel(), villager.getUUID(), player.getUUID()));
        data.markModified();

        SocialMemoryService.recordVerified(
                player.serverLevel(), villager.getUUID(), Optional.of(player.getUUID()),
                Optional.of(villager.blockPosition()), MemoryCategory.APOLOGY,
                0.60F, 0.70F, "apology:" + outcome.name().toLowerCase(java.util.Locale.ROOT),
                SOURCE_CONFLICT, outcome.name(), true, Optional.empty());

        SocialEventBus.emit(SocialEventType.APOLOGY_ACCEPTED, SOURCE_CONFLICT,
                Optional.of(villager.getUUID()), Optional.of(player.getUUID()),
                Set.of(villager.getUUID(), player.getUUID()), Optional.empty(),
                today, nowTick, SocialEventVisibility.PARTICIPANTS_ONLY,
                Map.of("outcome", outcome.name()));
        if (outcome == ApologyOutcome.RECONCILED) {
            EmotionEngine.recordCause(server, villager, player, EmotionalState.RELIEF, 0.45F,
                    SOURCE_CONFLICT, "reconciliation");
            SocialEventBus.emit(SocialEventType.RELATIONSHIP_RECONCILED, SOURCE_CONFLICT,
                    Optional.of(villager.getUUID()), Optional.of(player.getUUID()),
                    Set.of(villager.getUUID(), player.getUUID()), Optional.empty(),
                    today, nowTick, SocialEventVisibility.PARTICIPANTS_ONLY, Map.of());
        }
        return outcome;
    }
}
