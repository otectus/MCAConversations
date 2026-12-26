package dev.otectus.mcaconversations.social.ambition;

import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventView;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.identity.Identity;
import dev.otectus.mcaconversations.social.clock.SocialClockGovernor;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
import dev.otectus.mcaconversations.social.personality.PersonalityDimension;
import dev.otectus.mcaconversations.social.personality.PersonalityVector;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Event-driven manager for personal life aspirations and commitment-conflict refusals
 * (Runecraft Ch. 01 &amp; Ch. 06). Advances only on concrete world/household/calendar conditions,
 * never on artificial crisis timers.
 */
public final class AmbitionManager {

    private static final ResourceLocation SOURCE_AMBITION = ResourceLocation.tryBuild("mcaconversations", "ambition");

    public record CommitmentConflictResult(
            boolean refused,
            Optional<String> conflictingCommitment,
            String politeDeclineKey) {
    }

    private AmbitionManager() {
    }

    /** Subscribed to {@link SocialEventBus} to advance resident ambitions strictly on concrete events. */
    public static void onSocialEvent(MinecraftServer server, SocialEventView event) {
        if (server == null || event == null || event.primaryActorId().isEmpty()) {
            return;
        }
        if (event.type() == SocialEventType.SHARED_ACTIVITY_COMPLETED && event.payload().containsKey("invitation_id")) {
            return; // The invitation it fulfilled already counted, as COMMITMENT_FULFILLED.
        }
        UUID actorId = event.primaryActorId().get();
        if (event.type() == SocialEventType.COMMITMENT_FULFILLED
                || event.type() == SocialEventType.SHARED_ACTIVITY_COMPLETED) {
            String condition = event.payload().getOrDefault("ambition_condition", event.type().name().toLowerCase(Locale.ROOT));
            advanceOnCondition(server, actorId, condition, AmbitionRecord.Stage.PURSUING,
                    null, "autonomous_followup:" + condition, null);
        }
    }

    /** Lazily computes or fetches a villager's active aspiration. Never pretends unconfirmed completion. */
    public static Optional<AmbitionRecord> getOrAssign(MinecraftServer server, Entity villager) {
        if (server == null || villager == null) {
            return Optional.empty();
        }
        AmbitionSavedData data = AmbitionSavedData.get(server);
        Optional<AmbitionRecord> existing = data.peek(villager.getUUID());
        if (existing.isPresent()) {
            return existing;
        }
        long today = SocialClockGovernor.businessDay(server);
        AmbitionKind chosen = deriveInitialAmbition(villager);
        AmbitionRecord created = new AmbitionRecord(chosen, AmbitionRecord.Stage.ASPIRING, today, today, Optional.empty());
        data.put(villager.getUUID(), created);
        return Optional.of(created);
    }

    public static Optional<AmbitionRecord> advanceOnCondition(
            MinecraftServer server,
            UUID villagerId,
            String conditionKey,
            AmbitionRecord.Stage nextStage,
            String nextObstacle,
            String autonomousStep,
            String contactTopic) {
        if (server == null || villagerId == null || conditionKey == null || conditionKey.isBlank()) {
            return Optional.empty();
        }
        long today = SocialClockGovernor.businessDay(server);
        return advancePure(
                AmbitionSavedData.get(server), villagerId, conditionKey,
                nextStage, nextObstacle, autonomousStep, contactTopic, today);
    }

    public static Optional<AmbitionRecord> advancePure(
            AmbitionSavedData data,
            UUID villagerId,
            String conditionKey,
            AmbitionRecord.Stage nextStage,
            String nextObstacle,
            String autonomousStep,
            String contactTopic,
            long businessDay) {
        if (data == null || villagerId == null || conditionKey == null || conditionKey.isBlank()) {
            return Optional.empty();
        }
        Optional<AmbitionRecord> existing = data.peek(villagerId);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        AmbitionRecord current = existing.get();
        if (current.stage() == AmbitionRecord.Stage.WORLD_CONFIRMED_REALIZED) {
            return Optional.of(current);
        }
        AmbitionRecord.Stage targetStage = nextStage == AmbitionRecord.Stage.WORLD_CONFIRMED_REALIZED
                ? AmbitionRecord.Stage.PURSUING
                : (nextStage == null ? AmbitionRecord.Stage.PURSUING : nextStage);
        AmbitionRecord updated = current.withProgress(targetStage, nextObstacle, autonomousStep, contactTopic, businessDay);
        data.put(villagerId, updated);
        return Optional.of(updated);
    }

    /**
     * Evaluates an autonomous progression step when a concrete condition is met (e.g. Oren hiring an
     * unemployed youth onto his empty second bench, or Mara commissioning a guide/postponing charts).
     */
    public static Optional<AmbitionRecord> evaluateAutonomousStep(
            AmbitionSavedData data,
            UUID villagerId,
            boolean concreteConditionMet,
            String autonomousStepKey,
            long businessDay) {
        if (!concreteConditionMet || data == null || villagerId == null
                || autonomousStepKey == null || autonomousStepKey.isBlank()) {
            return Optional.empty();
        }
        return advancePure(
                data, villagerId, autonomousStepKey,
                AmbitionRecord.Stage.PURSUING, null, autonomousStepKey, null, businessDay);
    }

    /**
     * Commitment-Conflict Refusal (Runecraft Ch. 06): allows an NPC to politely decline an
     * invitation, apprenticeship, or job inheritance when it conflicts with an active commitment.
     * Never assumes a child or relative automatically accepts a parent's profession.
     */
    public static CommitmentConflictResult checkCommitmentConflict(
            AmbitionRecord record,
            String proposedCommitmentKey) {
        if (record == null || proposedCommitmentKey == null || proposedCommitmentKey.isBlank()) {
            return new CommitmentConflictResult(false, Optional.empty(), "");
        }
        String normProposed = proposedCommitmentKey.trim().toLowerCase(Locale.ROOT);
        for (String existing : record.activeCommitments()) {
            String normExisting = existing.toLowerCase(Locale.ROOT);
            if (conflictsWith(normExisting, normProposed)) {
                return new CommitmentConflictResult(
                        true,
                        Optional.of(existing),
                        "mcaconversations.ambition.decline_conflict");
            }
        }
        return new CommitmentConflictResult(false, Optional.empty(), "");
    }

    private static boolean conflictsWith(String existing, String proposed) {
        if (existing.equals(proposed)) {
            return false;
        }
        if ((existing.contains("carrier") || existing.contains("travel"))
                && (proposed.contains("inn_lease") || proposed.contains("inherit_inn") || proposed.contains("fulltime_bench"))) {
            return true;
        }
        if ((existing.contains("apprenticeship") || existing.contains("second_bench"))
                && (proposed.contains("carrier") || proposed.contains("inherit_parent_job"))) {
            return true;
        }
        return existing.startsWith("exclusive:") && proposed.startsWith("exclusive:");
    }

    public static AmbitionKind deriveInitialAmbition(Entity villager) {
        String age = McaCompat.ageGroup(villager).id();
        if ("unknown".equals(age) || "baby".equals(age) || "toddler".equals(age) || "child".equals(age)) {
            return AmbitionKind.FORM_FRIENDSHIPS;
        }
        if ("teen".equals(age)) {
            return AmbitionKind.LEARN_PROFESSION;
        }
        String prof = McaCompat.getProfessionId(villager).orElse("");
        PersonalityVector vec = Identity.personalityVector(villager);
        if (prof.contains("cleric")) {
            return AmbitionKind.PURSUE_RELIGION;
        }
        if (vec.get(PersonalityDimension.AMBITION) >= 0.35F) {
            return prof.isEmpty() || prof.endsWith("none") ? AmbitionKind.ESTABLISH_BUSINESS : AmbitionKind.IMPROVE_WORKSHOP;
        }
        if (vec.get(PersonalityDimension.CURIOSITY) >= 0.35F) {
            return AmbitionKind.TRAVEL_SETTLEMENT;
        }
        if (vec.get(PersonalityDimension.EMPATHY) >= 0.35F) {
            return AmbitionKind.RAISE_FAMILY;
        }
        int pick = Math.floorMod(villager.getUUID().hashCode(), 4);
        return switch (pick) {
            case 0 -> AmbitionKind.SAVE_FOR_HOME;
            case 1 -> AmbitionKind.FORM_FRIENDSHIPS;
            case 2 -> AmbitionKind.IMPROVE_WORKSHOP;
            default -> AmbitionKind.SEEK_APPRENTICE;
        };
    }

    /**
     * Marks an ambition realized ONLY when an authoritative simulation or world check provides
     * non-blank verified proof (e.g. "mca:building:bakery_id_3"). Returns false otherwise.
     */
    public static boolean markWorldConfirmedRealized(
            MinecraftServer server,
            UUID villagerId,
            AmbitionKind kind,
            ResourceLocation confirmingMod,
            String proofKey) {
        if (server == null || villagerId == null || kind == null
                || confirmingMod == null || proofKey == null || proofKey.isBlank()) {
            return false;
        }
        long today = SocialClockGovernor.businessDay(server);
        long nowTick = WorldClock.gameTime(server);
        AmbitionSavedData data = AmbitionSavedData.get(server);
        AmbitionRecord current = data.peek(villagerId)
                .orElse(new AmbitionRecord(kind, AmbitionRecord.Stage.PURSUING, today, today, Optional.empty()));
        if (current.kind() != kind) {
            return false;
        }
        String qualifiedEvidence = confirmingMod + "|" + proofKey.trim();
        AmbitionRecord realized = new AmbitionRecord(
                kind, AmbitionRecord.Stage.WORLD_CONFIRMED_REALIZED,
                current.startedDay(), today, Optional.of(qualifiedEvidence),
                current.practicalObstacle(), current.autonomousStep(),
                current.playerContactTopic(), current.activeCommitments());
        data.put(villagerId, realized);

        SocialEventBus.emit(SocialEventType.PERSONAL_MILESTONE_ACHIEVED, confirmingMod,
                Optional.of(villagerId), Optional.empty(), Set.of(villagerId), Optional.empty(),
                today, nowTick, SocialEventVisibility.LOCAL_SETTLEMENT,
                Map.of("ambition", kind.key(), "evidence", qualifiedEvidence));
        return true;
    }
}
