package dev.otectus.mcaconversations.social.invitation;


import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.api.v1.model.InvitationView;
import dev.otectus.mcaconversations.api.v1.spi.InvitationTypeProvider;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.policy.CorrespondencePolicy;
import dev.otectus.mcaconversations.social.correspondence.CorrespondenceManager;
import dev.otectus.mcaconversations.social.correspondence.LetterKind;
import dev.otectus.mcaconversations.social.correspondence.LetterRecord;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipRecord;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Coordinates social invitations and commitments with non-punitive declining/postponement and
 * proportional handling of strict commitments.
 */
public final class InvitationManager {

    public static final long POSTPONE_EXTRA_DAYS = 2L;
    public static final long POSTPONE_EXTRA_TICKS = 48_000L;
    private static final ResourceLocation SOURCE = ResourceLocation.tryBuild("mcaconversations", "invitations");

    public record EvaluatedIssueResult(
            Optional<InvitationRecord> invitation,
            Optional<LetterRecord> distantLetter,
            InvitationCandidateScorer.RouteDecision routeDecision,
            float score) {
    }

    private InvitationManager() {
    }

    public static Optional<InvitationView> issue(
            ServerLevel level,
            Entity issuerVillager,
            ServerPlayer targetPlayer,
            InvitationKind kind,
            ResourceLocation topicOrActivityId,
            Optional<BlockPos> proposedLocation,
            Optional<String> settlementName,
            Optional<Long> windowStartTick,
            Optional<Long> windowEndTick,
            boolean strictCommitment,
            Optional<String> noteKey,
            long expiresInDays) {
        if (level == null || level.getServer() == null || issuerVillager == null || targetPlayer == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(issueById(
                level.getServer(),
                issuerVillager.getUUID(),
                Set.of(targetPlayer.getUUID()),
                kind,
                topicOrActivityId,
                proposedLocation,
                settlementName,
                windowStartTick,
                windowEndTick,
                strictCommitment,
                noteKey,
                expiresInDays));
        } catch (IllegalStateException refused) {
            return Optional.empty();
        }
    }

    public static InvitationView issueById(
            MinecraftServer server,
            UUID issuerVillagerId,
            Set<UUID> participantIds,
            InvitationKind kind,
            ResourceLocation topicOrActivityId,
            Optional<BlockPos> proposedLocation,
            Optional<String> settlementName,
            Optional<Long> windowStartTick,
            Optional<Long> windowEndTick,
            boolean strictCommitment,
            Optional<String> noteKey,
            long expiresInDays) {
        // A villager Townstead owns, or one whose standing with a participant cannot be established
        // yet, issues no generic invitation, whichever route asked for one. Asked per participant.
        if (participantIds == null || participantIds.isEmpty()) {
            throw new IllegalStateException("invitation has no participants");
        }
        CorrespondencePolicy.Gate gate = CorrespondencePolicy.gate(server);
        for (UUID participant : participantIds) {
            if (!gate.check(issuerVillagerId, participant).allowed()) {
                throw new IllegalStateException("invitation issuer is not available for generic invitations");
            }
        }
        long today = WorldClock.gameDay(server);
        long nowTick = WorldClock.gameTime(server);
        SocialLifeSavedData data = SocialLifeSavedData.get(server);
        InvitationRecord record = issuePure(
                data, issuerVillagerId, participantIds, kind, topicOrActivityId,
                proposedLocation, settlementName, windowStartTick, windowEndTick,
                strictCommitment, noteKey, today, expiresInDays);
        SocialEventBus.emit(
                SocialEventType.INVITATION_ISSUED,
                SOURCE,
                Optional.ofNullable(issuerVillagerId),
                participantIds.stream().findFirst(),
                participantIds,
                Optional.empty(),
                today,
                nowTick,
                SocialEventVisibility.PARTICIPANTS_ONLY,
                Map.of("invitation_id", record.invitationId().toString(),
                        "kind", record.kind().key(),
                        "strict", Boolean.toString(strictCommitment)));
        return record.toApiView();
    }

    public static InvitationRecord issuePure(
            SocialLifeSavedData data,
            UUID issuerVillagerId,
            Set<UUID> participantIds,
            InvitationKind kind,
            ResourceLocation topicOrActivityId,
            Optional<BlockPos> proposedLocation,
            Optional<String> settlementName,
            Optional<Long> windowStartTick,
            Optional<Long> windowEndTick,
            boolean strictCommitment,
            Optional<String> noteKey,
            long today,
            long expiresInDays) {
        InvitationRecord rec = new InvitationRecord(
                UUID.randomUUID(),
                issuerVillagerId,
                participantIds,
                kind == null ? InvitationKind.DINNER : kind,
                InvitationState.PENDING,
                topicOrActivityId == null ? ResourceLocation.tryBuild("mcaconversations", "social") : topicOrActivityId,
                proposedLocation,
                settlementName,
                today,
                windowStartTick,
                windowEndTick,
                strictCommitment,
                noteKey,
                today + Math.max(1L, expiresInDays));
        data.putInvitation(rec);
        data.recordInvitationSent(issuerVillagerId, today);
        return rec;
    }

    /**
     * Evaluates an invitation opportunity using anti-monopoly exposure damping, player quiet
     * controls, and unloaded/distant letter fallback without forcing chunks (CONV-204).
     */
    public static EvaluatedIssueResult issueIfPermittedPure(
            SocialLifeSavedData data,
            RelationshipRecord rel,
            UUID issuerVillagerId,
            String issuerName,
            UUID targetPlayerId,
            InvitationKind kind,
            ResourceLocation activityId,
            Optional<String> settlementId,
            boolean villagerLoaded,
            double distanceBlocks,
            boolean inNightQuietHours,
            int maxOpenPerPlayer,
            long today,
            long nowTick) {
        return issueIfPermittedPure(data, rel, issuerVillagerId, issuerName, targetPlayerId, kind, activityId,
                settlementId, villagerLoaded, distanceBlocks, inNightQuietHours, maxOpenPerPlayer, today, nowTick,
                CorrespondencePolicy.gate(null));
    }

    /**
     * As above, asking {@code gate} for the actual target before anything is scored, stored or
     * counted: anything but an allow issues nothing, writes no letter and spends no exposure.
     */
    public static EvaluatedIssueResult issueIfPermittedPure(
            SocialLifeSavedData data,
            RelationshipRecord rel,
            UUID issuerVillagerId,
            String issuerName,
            UUID targetPlayerId,
            InvitationKind kind,
            ResourceLocation activityId,
            Optional<String> settlementId,
            boolean villagerLoaded,
            double distanceBlocks,
            boolean inNightQuietHours,
            int maxOpenPerPlayer,
            long today,
            long nowTick,
            CorrespondencePolicy.Gate gate) {
        if (data == null || issuerVillagerId == null || targetPlayerId == null || gate == null
                || !gate.check(issuerVillagerId, targetPlayerId).allowed()) {
            return new EvaluatedIssueResult(
                    Optional.empty(), Optional.empty(),
                    InvitationCandidateScorer.RouteDecision.SUPPRESSED_CAP, 0.0F);
        }
        long openCount = data.allInvitations().stream()
                .filter(i -> i.state().isOpen() && i.participantIds().contains(targetPlayerId))
                .count();
        PlayerQuietPreferences.Entry quiet = data.quietPreferences().get(targetPlayerId);
        var scored = InvitationCandidateScorer.scoreCandidate(
                rel,
                villagerLoaded,
                distanceBlocks,
                data.recentLoadedHours(issuerVillagerId),
                data.invitationsSent14d(issuerVillagerId, today),
                quiet,
                issuerVillagerId,
                settlementId,
                inNightQuietHours,
                openCount >= Math.max(1, maxOpenPerPlayer));

        if (scored.decision() == InvitationCandidateScorer.RouteDecision.SUPPRESSED_CAP
                || scored.decision() == InvitationCandidateScorer.RouteDecision.SUPPRESSED_QUIET) {
            return new EvaluatedIssueResult(Optional.empty(), Optional.empty(), scored.decision(), scored.score());
        }
        if (scored.decision() == InvitationCandidateScorer.RouteDecision.DISTANT_LETTER) {
            Optional<LetterRecord> letter = CorrespondenceManager.composeWithAttachmentsPure(
                    data,
                    issuerVillagerId,
                    issuerName,
                    targetPlayerId,
                    LetterKind.FRIENDLY_LETTER,
                    "mcaconversations.letter.subject.invitation_distant",
                    "mcaconversations.letter.body.invitation_distant",
                    Map.of("activity", activityId == null ? "visit" : activityId.getPath()),
                    settlementId,
                    Optional.empty(),
                    today,
                    nowTick,
                    CorrespondenceManager.computeRouteDelayTicks(Optional.empty(), Optional.empty(), !villagerLoaded),
                    Optional.empty(),
                    List.of(),
                    gate);
            if (letter.isPresent()) {
                data.recordInvitationSent(issuerVillagerId, today);
            }
            return new EvaluatedIssueResult(Optional.empty(), letter, scored.decision(), scored.score());
        }
        long graceDays = 3L;
        try {
            graceDays = Math.max(1L, dev.otectus.mcaconversations.McaConversationsConfig.personalGraceDays());
        } catch (Throwable ignored) {
        }
        InvitationRecord rec = issuePure(
                data, issuerVillagerId, Set.of(targetPlayerId), kind, activityId,
                Optional.empty(), settlementId, Optional.empty(), Optional.empty(),
                false, Optional.empty(), today, graceDays);
        return new EvaluatedIssueResult(Optional.of(rec), Optional.empty(), scored.decision(), scored.score());
    }

    /** Idempotency-protected invitation response blocking duplicate C2S retries. */
    public static Optional<InvitationRecord> respondPureIdempotent(
            SocialLifeSavedData data,
            UUID actorPlayerId,
            UUID invitationId,
            InvitationState decision,
            RelationshipSavedData relData,
            String actionNonce,
            long today,
            long nowTick) {
        if (data == null || actorPlayerId == null || invitationId == null || decision == null) {
            return Optional.empty();
        }
        String key = "inv:" + invitationId + ":" + decision.name()
                + (actionNonce == null || actionNonce.isBlank() ? "" : ":" + actionNonce.trim());
        if (data.markActionProcessedOrDuplicate(actorPlayerId, key)) {
            return Optional.empty();
        }
        return respondPure(data, actorPlayerId, invitationId, decision, relData, today, nowTick);
    }

    public static boolean respond(ServerPlayer player, UUID invitationId, InvitationState decision) {
        if (player == null || player.getServer() == null || invitationId == null || decision == null) {
            return false;
        }
        MinecraftServer server = player.getServer();
        SocialLifeSavedData data = SocialLifeSavedData.get(server);
        Optional<InvitationRecord> currentOpt = data.invitation(invitationId);
        if (currentOpt.isEmpty()) {
            return false;
        }
        InvitationRecord current = currentOpt.get();
        if (decision == InvitationState.ACCEPTED) {
            // Acceptance commits the player to the issuer: only for an issuer this player may still
            // deal with generically. Undecided refuses without consuming anything; ask again later.
            if (!CorrespondencePolicy.contact(server, current.issuerVillagerId(), player.getUUID()).allowed()) {
                return false;
            }
            if (isRomanticActivityId(current.topicOrActivityId())) {
                Entity host = player.serverLevel().getEntity(current.issuerVillagerId());
                if (host != null && !McaCompat.isRomanceEligible(host, player)) {
                    return false;
                }
                if (host == null) {
                    McaCompat.PlayerPartnerView pv = McaCompat.playerPartner(player);
                    boolean hasOtherPartner = (pv.marriedToPlayer() || pv.marriedToVillager()
                            || pv.engagedWithPlayer() || pv.engagedWithVillager())
                            && pv.partnerUuid().map(id -> !id.equals(current.issuerVillagerId())).orElse(true);
                    if (hasOtherPartner) {
                        return false;
                    }
                }
            }
            Optional<InvitationTypeProvider> ext = SocialExtensionRegistry.instance()
                    .invitationType(current.topicOrActivityId());
            if (ext.isPresent() && !ext.get().canAccept(player, current.toApiView())) {
                return false;
            }
        }
        long today = WorldClock.gameDay(server);
        long nowTick = WorldClock.gameTime(server);
        Optional<InvitationRecord> updated = respondPure(
                data,
                player.getUUID(),
                invitationId,
                decision,
                RelationshipSavedData.get(server),
                today,
                nowTick);
        if (updated.isEmpty()) {
            return false;
        }
        InvitationRecord rec = updated.get();
        if (decision == InvitationState.ACCEPTED || decision == InvitationState.DECLINED) {
            SocialEventBus.emit(
                    decision == InvitationState.ACCEPTED
                            ? SocialEventType.INVITATION_ACCEPTED
                            : SocialEventType.INVITATION_DECLINED,
                    SOURCE,
                    Optional.of(rec.issuerVillagerId()),
                    Optional.of(player.getUUID()),
                    rec.participantIds(),
                    Optional.empty(),
                    today,
                    nowTick,
                    SocialEventVisibility.PARTICIPANTS_ONLY,
                    Map.of("invitation_id", invitationId.toString(), "kind", rec.kind().key()));
        }
        return true;
    }

    /**
     * Pure response handler: declining or postponing never inflicts a penalty. Late cancellation of an
     * accepted strict commitment applies only a gentle reliability nudge (-0.02F).
     */
    public static Optional<InvitationRecord> respondPure(
            SocialLifeSavedData data,
            UUID actorPlayerId,
            UUID invitationId,
            InvitationState decision,
            RelationshipSavedData relData,
            long today,
            long nowTick) {
        if (data == null || actorPlayerId == null || invitationId == null || decision == null) {
            return Optional.empty();
        }
        Optional<InvitationRecord> currentOpt = data.invitation(invitationId);
        if (currentOpt.isEmpty()) {
            return Optional.empty();
        }
        InvitationRecord current = currentOpt.get();
        if (!current.state().isOpen() || !current.participantIds().contains(actorPlayerId)) {
            return Optional.empty();
        }
        InvitationRecord updated;
        switch (decision) {
            case ACCEPTED -> {
                if (current.state() == InvitationState.ACCEPTED) {
                    return Optional.empty();
                }
                updated = current.withState(InvitationState.ACCEPTED);
            }
            case DECLINED -> updated = current.withState(InvitationState.DECLINED);
            case POSTPONED -> {
                if (current.state() != InvitationState.PENDING) {
                    return Optional.empty();
                }
                updated = current.postponed(POSTPONE_EXTRA_DAYS, POSTPONE_EXTRA_TICKS);
            }
            case CANCELLED -> {
                updated = current.withState(InvitationState.CANCELLED);
                if (current.strictCommitment() && current.state() == InvitationState.ACCEPTED && relData != null) {
                    boolean insideWindow = current.windowStartTick().map(s -> nowTick >= s).orElse(false);
                    if (insideWindow) {
                        RelationshipRecord rel = relData.getOrCreate(current.issuerVillagerId(), actorPlayerId);
                        rel.add(RelationshipDimension.RELIABILITY, -0.02F);
                        relData.markModified();
                    }
                }
            }
            default -> {
                return Optional.empty();
            }
        }
        data.putInvitation(updated);
        return Optional.of(updated);
    }

    public static boolean complete(ServerLevel level, UUID invitationId, UUID actorPlayerId) {
        if (level == null || level.getServer() == null || invitationId == null || actorPlayerId == null) {
            return false;
        }
        MinecraftServer server = level.getServer();
        long today = WorldClock.gameDay(server);
        long nowTick = WorldClock.gameTime(server);
        Optional<InvitationRecord> completed = completePure(SocialLifeSavedData.get(server),
                RelationshipSavedData.get(server), invitationId, actorPlayerId, CorrespondencePolicy.gate(server));
        if (completed.isEmpty()) {
            return false;
        }
        InvitationRecord current = completed.get();
        SocialEventBus.emit(
                SocialEventType.COMMITMENT_FULFILLED,
                SOURCE,
                Optional.of(current.issuerVillagerId()),
                Optional.of(actorPlayerId),
                current.participantIds(),
                Optional.empty(),
                today,
                nowTick,
                SocialEventVisibility.PARTICIPANTS_ONLY,
                Map.of("invitation_id", invitationId.toString(), "kind", current.kind().key()));
        return true;
    }

    /** Completes an accepted invitation once: a second call finds it closed and changes nothing. */
    public static Optional<InvitationRecord> completePure(
            SocialLifeSavedData data,
            RelationshipSavedData relData,
            UUID invitationId,
            UUID actorPlayerId,
            CorrespondencePolicy.Gate gate) {
        InvitationRecord current = data.invitation(invitationId).orElse(null);
        if (current == null || current.state() != InvitationState.ACCEPTED
                || !current.participantIds().contains(actorPlayerId)
                || !gate.check(current.issuerVillagerId(), actorPlayerId).allowed()) {
            return Optional.empty();
        }
        InvitationRecord completed = current.withState(InvitationState.COMPLETED);
        data.putInvitation(completed);
        RelationshipRecord rel = relData.getOrCreate(current.issuerVillagerId(), actorPlayerId);
        rel.add(RelationshipDimension.RELIABILITY, current.strictCommitment() ? 0.08F : 0.04F);
        rel.add(RelationshipDimension.TRUST, 0.04F);
        rel.add(RelationshipDimension.FAMILIARITY, 0.05F);
        relData.markModified();
        return Optional.of(completed);
    }

    public static int tickExpiry(MinecraftServer server) {
        if (server == null) {
            return 0;
        }
        long today = WorldClock.gameDay(server);
        long nowTick = WorldClock.gameTime(server);
        return tickExpiryPure(SocialLifeSavedData.get(server), RelationshipSavedData.get(server), today, nowTick,
                CorrespondencePolicy.gate(server));
    }

    public static int tickExpiryPure(
            SocialLifeSavedData data,
            RelationshipSavedData relData,
            long today,
            long nowTick) {
        return tickExpiryPure(data, relData, today, nowTick, (sender, recipient) ->
                new CorrespondencePolicy.Decision(CorrespondencePolicy.Verdict.ALLOW,
                        CorrespondencePolicy.Reason.BASELINE));
    }

    /**
     * Expires overdue invitations. Casual or unaccepted invitations never punish the player when they
     * expire; only explicitly accepted strict commitments apply a minor reliability nudge (-0.04F).
     */
    public static int tickExpiryPure(
            SocialLifeSavedData data,
            RelationshipSavedData relData,
            long today,
            long nowTick,
            CorrespondencePolicy.Gate gate) {
        if (data == null) {
            return 0;
        }
        int transitioned = 0;
        for (InvitationRecord rec : new ArrayList<>(data.allInvitations())) {
            if (!rec.state().isOpen()) {
                continue;
            }
            boolean pastWindow = rec.windowEndTick().isPresent() && nowTick > rec.windowEndTick().get();
            boolean pastDay = today > rec.expiryDay();
            if (!pastWindow && !pastDay) {
                continue;
            }
            if (rec.strictCommitment() && rec.state() == InvitationState.ACCEPTED) {
                // The nudge lands only on a participant the issuer may still deal with generically: a
                // protected or undecided issuer costs nobody anything, and that alone is a neutral expiry.
                List<UUID> penalised = new ArrayList<>();
                for (UUID participant : rec.participantIds()) {
                    if (gate == null || gate.check(rec.issuerVillagerId(), participant).allowed()) {
                        penalised.add(participant);
                    }
                }
                data.putInvitation(rec.withState(penalised.isEmpty()
                        ? InvitationState.EXPIRED : InvitationState.MISSED_STRICT));
                if (relData != null) {
                    for (UUID participant : penalised) {
                        RelationshipRecord rel = relData.getOrCreate(rec.issuerVillagerId(), participant);
                        rel.add(RelationshipDimension.RELIABILITY, -0.04F);
                        relData.markModified();
                    }
                }
            } else {
                data.putInvitation(rec.withState(InvitationState.EXPIRED));
            }
            transitioned++;
        }
        return transitioned;
    }

    public static List<InvitationView> invitationsForPlayer(ServerLevel level, UUID playerId) {
        if (level == null || level.getServer() == null || playerId == null) {
            return List.of();
        }
        return invitationsForPlayerPure(SocialLifeSavedData.get(level.getServer()), playerId);
    }

    public static List<InvitationView> invitationsForPlayerPure(SocialLifeSavedData data, UUID playerId) {
        if (data == null || playerId == null) {
            return List.of();
        }
        List<InvitationView> out = new ArrayList<>();
        for (InvitationRecord rec : data.allInvitations()) {
            if (rec.participantIds().contains(playerId)) {
                out.add(rec.toApiView());
            }
        }
        return List.copyOf(out);
    }

    /**
     * Cancels open romantic/wedding/engagement invitations for {@code playerId} without applying
     * a reliability penalty when a partnership separates or changes externally.
     */
    public static int cancelRomanticInvitationsForPlayer(MinecraftServer server, UUID playerId, String reason) {
        if (server == null || playerId == null) {
            return 0;
        }
        return cancelRomanticInvitationsPure(SocialLifeSavedData.get(server), playerId, reason);
    }

    public static int cancelRomanticInvitationsPure(SocialLifeSavedData data, UUID playerId, String reason) {
        if (data == null || playerId == null) {
            return 0;
        }
        int cancelled = 0;
        for (InvitationRecord rec : new ArrayList<>(data.allInvitations())) {
            if (!rec.state().isOpen() || !rec.participantIds().contains(playerId)) {
                continue;
            }
            boolean romantic = rec.kind() == InvitationKind.WEDDING
                    || isRomanticActivityId(rec.topicOrActivityId())
                    || rec.noteKey().map(k -> k.contains("romantic") || k.contains("wedding") || k.contains("engagement"))
                            .orElse(false);
            if (!romantic) {
                continue;
            }
            data.putInvitation(rec.withState(InvitationState.CANCELLED));
            cancelled++;
        }
        return cancelled;
    }

    public static boolean isRomanticActivityId(ResourceLocation id) {
        if (id == null) {
            return false;
        }
        String path = id.getPath().toLowerCase(java.util.Locale.ROOT);
        return path.contains("romantic") || path.endsWith("_date") || path.equals("date");
    }
}
