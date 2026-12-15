package dev.otectus.mcaconversations.client.speech;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Pure speaker matching for untagged system-chat lines: maps a parsed speaker string to a live
 * tracked MCA {@code VillagerLike} entity while never hijacking online player chat.
 */
public final class VillagerSpeakerMatcher {

    /** Maximum squared distance (32 blocks) for secondary surname/title matching. */
    static final double FUZZY_MAX_DISTANCE_SQR = 32.0D * 32.0D;

    public record Candidate(UUID uuid, int entityId, List<String> names, double distanceSqr, boolean lookedAt) {
        public Candidate {
            names = names == null ? List.of() : List.copyOf(names);
        }
    }

    private static final Comparator<Candidate> CANDIDATE_ORDER = Comparator
            .<Candidate>comparingInt(c -> c.lookedAt() ? 0 : 1)
            .thenComparingDouble(Candidate::distanceSqr)
            .thenComparing(Candidate::uuid);

    private VillagerSpeakerMatcher() {
    }

    /** Normalizes a speaker or entity name for comparison (strips {@code §} codes, emotion tags, collapses spaces). */
    public static String normalizeName(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String stripped = VillagerChatParser.stripLegacyAndMarkup(raw);
        if (stripped.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(stripped.length());
        boolean prevSpace = false;
        for (int i = 0; i < stripped.length(); i++) {
            char ch = stripped.charAt(i);
            if (Character.isWhitespace(ch)) {
                if (!prevSpace && out.length() > 0) {
                    out.append(' ');
                    prevSpace = true;
                }
            } else {
                out.append(Character.toLowerCase(ch));
                prevSpace = false;
            }
        }
        if (out.length() > 0 && out.charAt(out.length() - 1) == ' ') {
            out.setLength(out.length() - 1);
        }
        return out.toString();
    }

    /**
     * Matches {@code extractedSpeaker} against tracked MCA villagers, returning empty when the speaker
     * matches any known player name or no tracked villager matches.
     */
    public static Optional<Candidate> match(
            @Nullable String extractedSpeaker,
            @Nullable Collection<String> playerNames,
            @Nullable List<Candidate> villagers) {
        String target = normalizeName(extractedSpeaker);
        if (target.isEmpty() || villagers == null || villagers.isEmpty()) {
            return Optional.empty();
        }
        if (matchesPlayer(target, playerNames)) {
            return Optional.empty();
        }

        Candidate exactBest = null;
        for (Candidate candidate : villagers) {
            if (candidate == null || candidate.uuid() == null || candidate.entityId() < 0) {
                continue;
            }
            if (hasExactName(candidate, target)
                    && (exactBest == null || CANDIDATE_ORDER.compare(candidate, exactBest) < 0)) {
                exactBest = candidate;
            }
        }
        if (exactBest != null) {
            return Optional.of(exactBest);
        }

        if (tokenCount(target) > 3) {
            return Optional.empty();
        }
        String baseWithoutRole = stripTrailingParenSuffix(target);
        Candidate fuzzyBest = null;
        for (Candidate candidate : villagers) {
            if (candidate == null || candidate.uuid() == null || candidate.entityId() < 0
                    || candidate.distanceSqr() > FUZZY_MAX_DISTANCE_SQR) {
                continue;
            }
            if (matchesTitleOrSurname(candidate, target, baseWithoutRole)
                    && (fuzzyBest == null || CANDIDATE_ORDER.compare(candidate, fuzzyBest) < 0)) {
                fuzzyBest = candidate;
            }
        }
        return Optional.ofNullable(fuzzyBest);
    }

    private static boolean matchesPlayer(String normalizedSpeaker, @Nullable Collection<String> playerNames) {
        if (playerNames == null || playerNames.isEmpty()) {
            return false;
        }
        Set<String> normalized = new HashSet<>();
        for (String name : playerNames) {
            String norm = normalizeName(name);
            if (!norm.isEmpty()) {
                normalized.add(norm);
            }
        }
        return normalized.contains(normalizedSpeaker);
    }

    private static boolean hasExactName(Candidate candidate, String target) {
        for (String rawName : candidate.names()) {
            String cand = normalizeName(rawName);
            if (!cand.isEmpty() && cand.equals(target)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesTitleOrSurname(Candidate candidate, String target, String baseWithoutRole) {
        for (String rawName : candidate.names()) {
            String cand = normalizeName(rawName);
            if (cand.isEmpty()) {
                continue;
            }
            if (!baseWithoutRole.isEmpty() && cand.equals(baseWithoutRole)) {
                return true;
            }
            if (cand.length() >= 2 && (target.startsWith(cand + " ") || target.endsWith(" " + cand))) {
                return true;
            }
        }
        return false;
    }

    private static String stripTrailingParenSuffix(String target) {
        if (!target.endsWith(")")) {
            return "";
        }
        int open = target.lastIndexOf('(');
        if (open <= 0) {
            return "";
        }
        return target.substring(0, open).trim();
    }

    private static int tokenCount(String text) {
        int count = 1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == ' ') {
                count++;
            }
        }
        return count;
    }
}
