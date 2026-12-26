package dev.otectus.mcaconversations.social.flow;

import dev.otectus.mcaconversations.api.v1.model.DialoguePriorityTier;
import dev.otectus.mcaconversations.api.v1.model.RelationshipView;
import dev.otectus.mcaconversations.social.information.FactMentionTracker;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Deterministic 6-tier dialogue arbitrator with Warm Greeting Preservation and per-speaker fact
 * cooldown filtering (Runecraft Ch. 06 / CONV-201).
 */
public final class DialoguePriorityArbitrator {

    private static final Set<String> WARM_ROLES = Set.of(
            "friend", "close_friend", "confidant", "romantic_partner", "family_member");

    private DialoguePriorityArbitrator() {
    }

    public record DialogueCandidate(
            String candidateId,
            DialoguePriorityTier tier,
            String lineKey,
            Optional<String> factId,
            int factRevision,
            int weight,
            boolean operationalHook,
            boolean preserveWarmGreeting) {

        public DialogueCandidate {
            candidateId = candidateId == null ? "" : candidateId;
            tier = tier == null ? DialoguePriorityTier.ORDINARY_CONVERSATION : tier;
            lineKey = lineKey == null ? "" : lineKey;
            factId = factId == null ? Optional.empty() : factId;
        }
    }

    public record WarmGreetingHeader(String salutationKey, String relationshipBandTag) {
    }

    public record ArbitratedOpening(
            Optional<WarmGreetingHeader> greetingClause,
            DialogueCandidate leadClause,
            boolean warmGreetingPreserved) {
    }

    public static Optional<ArbitratedOpening> arbitrate(
            List<DialogueCandidate> candidates,
            RelationshipView relationship,
            boolean hasActiveArgumentTension,
            FactMentionTracker tracker,
            UUID speakerId,
            UUID playerId,
            long monotonicBusinessDay,
            boolean explicitInquiry) {
        return arbitrate(
                candidates,
                relationship,
                hasActiveArgumentTension,
                tracker,
                speakerId,
                playerId,
                monotonicBusinessDay,
                FactMentionTracker.DEFAULT_COOLDOWN_DAYS,
                explicitInquiry);
    }

    public static Optional<ArbitratedOpening> arbitrate(
            List<DialogueCandidate> candidates,
            RelationshipView relationship,
            boolean hasActiveArgumentTension,
            FactMentionTracker tracker,
            UUID speakerId,
            UUID playerId,
            long monotonicBusinessDay,
            long factCooldownDays,
            boolean explicitInquiry) {
        return arbitrate(
                candidates,
                relationship,
                hasActiveArgumentTension,
                tracker,
                speakerId,
                playerId,
                monotonicBusinessDay,
                factCooldownDays,
                explicitInquiry,
                true);
    }

    public static Optional<ArbitratedOpening> arbitrate(
            List<DialogueCandidate> candidates,
            RelationshipView relationship,
            boolean hasActiveArgumentTension,
            FactMentionTracker tracker,
            UUID speakerId,
            UUID playerId,
            long monotonicBusinessDay,
            long factCooldownDays,
            boolean explicitInquiry,
            boolean recordOnSelect) {
        if (candidates == null || candidates.isEmpty()) {
            return Optional.empty();
        }
        List<DialogueCandidate> eligible = new ArrayList<>();
        for (DialogueCandidate candidate : candidates) {
            if (candidate == null) {
                continue;
            }
            if (tracker != null && candidate.factId().isPresent()
                    && tracker.shouldSuppress(
                            speakerId,
                            playerId,
                            candidate.factId().get(),
                            candidate.factRevision(),
                            monotonicBusinessDay,
                            factCooldownDays,
                            explicitInquiry)) {
                continue;
            }
            eligible.add(candidate);
        }
        if (eligible.isEmpty()) {
            return Optional.empty();
        }
        eligible.sort(Comparator
                .comparingInt((DialogueCandidate c) -> c.tier().ordinal())
                .thenComparing(Comparator.comparingInt(DialogueCandidate::weight).reversed())
                .thenComparing(DialogueCandidate::candidateId));

        DialogueCandidate lead = eligible.get(0);
        Optional<WarmGreetingHeader> warmHeader = buildWarmGreetingHeader(relationship, hasActiveArgumentTension, lead);
        if (recordOnSelect && tracker != null && lead.factId().isPresent()) {
            tracker.recordMention(speakerId, playerId, lead.factId().get(), monotonicBusinessDay, lead.factRevision());
        }
        return Optional.of(new ArbitratedOpening(warmHeader, lead, warmHeader.isPresent()));
    }

    public static Optional<WarmGreetingHeader> buildWarmGreetingHeader(
            RelationshipView relationship,
            boolean hasActiveArgumentTension,
            DialogueCandidate lead) {
        if (relationship == null || lead == null || !lead.preserveWarmGreeting()) {
            return Optional.empty();
        }
        if (hasActiveArgumentTension || relationship.resentment() >= 0.35F) {
            return Optional.empty();
        }
        String bandTag = resolveWarmBand(relationship);
        if (bandTag == null) {
            return Optional.empty();
        }
        return Optional.of(new WarmGreetingHeader("chatmode.hail." + bandTag, bandTag));
    }

    private static String resolveWarmBand(RelationshipView relationship) {
        Set<String> roles = relationship.activeRoles();
        if (roles != null) {
            if (roles.contains("romantic_partner")) {
                return "partner";
            }
            if (roles.contains("family_member")) {
                return "family";
            }
            if (roles.contains("confidant")) {
                return "confidant";
            }
            if (roles.contains("friend") || roles.contains("close_friend")) {
                return "friend";
            }
            for (String role : roles) {
                if (WARM_ROLES.contains(role)) {
                    return "friend";
                }
            }
        }
        if (relationship.affection() >= 0.45F && relationship.familiarity() >= 0.35F) {
            return "friend";
        }
        return null;
    }
}
