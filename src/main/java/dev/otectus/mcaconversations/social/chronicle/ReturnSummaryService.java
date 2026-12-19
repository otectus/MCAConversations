package dev.otectus.mcaconversations.social.chronicle;

import dev.otectus.mcaconversations.api.v1.model.MemoryArchetype;
import dev.otectus.mcaconversations.social.correspondence.LetterRecord;
import dev.otectus.mcaconversations.social.institution.SiteInstitutionSavedData;
import dev.otectus.mcaconversations.social.institution.SiteInstitutionSocialRecord;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemoryRecord;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Builds bounded, non-nagging "while you were away" summary cards grounded strictly in persisted
 * letters, verified turning points, and institutional site transitions, with per-player dismissal
 * state (CONV-207).
 */
public final class ReturnSummaryService {

    public static final int MAX_CARDS_PER_SUMMARY = 5;

    public record ReturnSummaryCard(
            String cardId,
            String proseLine,
            String sourceKind,
            long recordedDay,
            boolean dismissible) {
    }

    private ReturnSummaryService() {
    }

    public static List<ReturnSummaryCard> buildSummaryCards(
            SocialLifeSavedData life,
            SocialMemorySavedData memories,
            SiteInstitutionSavedData sites,
            UUID playerId,
            PerspectiveVoiceRenderer.Voice voice,
            long currentBusinessDay) {
        return buildSummaryCards(life, memories, sites, playerId, voice, currentBusinessDay, letter -> Optional.of(letter.senderName()));
    }

    /**
     * As above, with each unread letter's sender chosen by {@code sender}: empty leaves the letter out
     * of the summary (its sender is not someone Conversations may name), present is the label to use.
     */
    public static List<ReturnSummaryCard> buildSummaryCards(
            SocialLifeSavedData life,
            SocialMemorySavedData memories,
            SiteInstitutionSavedData sites,
            UUID playerId,
            PerspectiveVoiceRenderer.Voice voice,
            long currentBusinessDay,
            java.util.function.Function<LetterRecord, Optional<String>> sender) {
        return buildLetterCards(life, memories, sites, playerId, voice, currentBusinessDay,
                letter -> sender.apply(letter).map(label -> new LetterCardText(label,
                        letter.settlementName().orElse(""), letter.subjectKey())));
    }

    /** What one letter's card may say: sender label, settlement (blank for none) and subject. */
    public record LetterCardText(String sender, String settlement, String subject) {
    }

    /**
     * As above, with each unread letter's whole card text chosen by {@code text}: empty leaves the
     * letter out of the summary.
     */
    public static List<ReturnSummaryCard> buildLetterCards(
            SocialLifeSavedData life,
            SocialMemorySavedData memories,
            SiteInstitutionSavedData sites,
            UUID playerId,
            PerspectiveVoiceRenderer.Voice voice,
            long currentBusinessDay,
            java.util.function.Function<LetterRecord, Optional<LetterCardText>> text) {
        if (life == null || playerId == null) {
            return List.of();
        }
        List<ReturnSummaryCard> cards = new ArrayList<>();

        for (LetterRecord letter : life.lettersForPlayer(playerId)) {
            if (cards.size() >= MAX_CARDS_PER_SUMMARY) {
                break;
            }
            Optional<LetterCardText> card = letter.read() ? Optional.empty() : text.apply(letter);
            if (card.isPresent()) {
                String cardId = "letter:" + letter.letterId();
                if (!life.isReturnCardDismissed(playerId, cardId)) {
                    String line = PerspectiveVoiceRenderer.renderLine(
                            voice,
                            card.get().sender(),
                            card.get().settlement().isBlank() ? "outlying road" : card.get().settlement(),
                            letter.latePivotKey().orElse(card.get().subject()),
                            false);
                    cards.add(new ReturnSummaryCard(cardId, line, "correspondence", letter.sentGameDay(), true));
                }
            }
        }

        if (sites != null) {
            for (SiteInstitutionSocialRecord site : sites.allSites()) {
                if (cards.size() >= MAX_CARDS_PER_SUMMARY) {
                    break;
                }
                if (!site.formerProprietors().isEmpty() && site.recordedRegulars().contains(playerId)) {
                    String cardId = "site:" + site.siteId() + ":" + site.activeProprietorUuid().map(UUID::toString).orElse("none");
                    if (!life.isReturnCardDismissed(playerId, cardId)) {
                        String line = PerspectiveVoiceRenderer.renderLine(
                                voice,
                                "Stewardship at " + site.siteId(),
                                site.settlementId().orElse("local hearth"),
                                "stewardship changed hands; house specialty is " + site.signatureMenuVariant(),
                                false);
                        cards.add(new ReturnSummaryCard(cardId, line, "institution", currentBusinessDay, true));
                    }
                }
            }
        }

        if (memories != null) {
            for (UUID villagerId : memories.villagerIds()) {
                if (cards.size() >= MAX_CARDS_PER_SUMMARY) {
                    break;
                }
                Optional<SocialMemoryRecord> tp = memories.rawMemories(villagerId).stream()
                        .filter(m -> m.archetype() == MemoryArchetype.TURNING_POINT
                                && !m.privateToParticipants()
                                && m.otherParticipantId().map(playerId::equals).orElse(false))
                        .findFirst();
                if (tp.isPresent()) {
                    SocialMemoryRecord rec = tp.get();
                    String cardId = "memory:" + rec.memoryId();
                    if (!life.isReturnCardDismissed(playerId, cardId)) {
                        String line = PerspectiveVoiceRenderer.renderLine(
                                voice,
                                "An acquaintance",
                                "town",
                                rec.topicOrTag(),
                                false);
                        cards.add(new ReturnSummaryCard(cardId, line, "turning_point", rec.recordedGameDay(), true));
                    }
                }
            }
        }
        return List.copyOf(cards);
    }

    public static boolean dismissCard(SocialLifeSavedData life, UUID playerId, String cardId) {
        if (life == null || playerId == null || cardId == null || cardId.isBlank()) {
            return false;
        }
        return life.dismissReturnCard(playerId, cardId);
    }
}
