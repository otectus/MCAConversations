package dev.otectus.mcaconversations.social.invitation;

import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipRecord;

import java.util.Optional;
import java.util.UUID;

/**
 * Anti-monopoly invitation scorer applying loaded-chunk exposure damping so nearby loaded villagers
 * cannot crowd out trusted distant/unloaded friends, plus automatic distant-letter fallback without
 * loading distant chunks (CONV-204).
 */
public final class InvitationCandidateScorer {

    public static final double IN_PERSON_RANGE_BLOCKS = 96.0D;

    public enum RouteDecision {
        IN_PERSON_APPROACH,
        DISTANT_LETTER,
        SUPPRESSED_QUIET,
        SUPPRESSED_CAP
    }

    public record ScoreResult(
            RouteDecision decision,
            float score,
            boolean distantLetterOnly) {
    }

    private InvitationCandidateScorer() {
    }

    public static ScoreResult scoreCandidate(
            RelationshipRecord rel,
            boolean villagerLoaded,
            double distanceBlocks,
            long recentLoadedHours,
            int invitationsSent14d,
            PlayerQuietPreferences.Entry quietPrefs,
            UUID villagerId,
            Optional<String> settlementId,
            boolean inNightQuietHours,
            boolean overDailyOrActiveCap) {
        if (overDailyOrActiveCap) {
            return new ScoreResult(RouteDecision.SUPPRESSED_CAP, 0.0F, false);
        }
        if (quietPrefs != null && quietPrefs.isSuppressedFor(villagerId, settlementId, inNightQuietHours)) {
            return new ScoreResult(RouteDecision.SUPPRESSED_QUIET, 0.0F, false);
        }

        float baseAffection = rel == null ? 0.10F
                : 0.25F
                + 0.35F * rel.get(RelationshipDimension.FAMILIARITY)
                + 0.25F * Math.max(0.0F, rel.get(RelationshipDimension.TRUST))
                + 0.20F * Math.max(0.0F, rel.get(RelationshipDimension.AFFECTION))
                - 0.40F * Math.max(0.0F, rel.get(RelationshipDimension.RESENTMENT));
        float clippedBase = Math.max(0.01F, baseAffection);

        // Loaded exposure damping prevents chunk-loaded villagers from monopolizing invitations
        long safeHours = Math.max(0L, recentLoadedHours);
        int safeRecent = Math.max(0, invitationsSent14d);
        float damping = 1.0F / (1.0F + 0.15F * safeHours + 0.35F * safeRecent);
        float finalScore = clippedBase * damping;

        boolean farOrUnloaded = !villagerLoaded || distanceBlocks > IN_PERSON_RANGE_BLOCKS;
        return farOrUnloaded
                ? new ScoreResult(RouteDecision.DISTANT_LETTER, finalScore, true)
                : new ScoreResult(RouteDecision.IN_PERSON_APPROACH, finalScore, false);
    }
}
