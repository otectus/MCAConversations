package dev.otectus.mcaconversations.social.chronicle;

import dev.otectus.mcaconversations.api.v1.model.MemoryArchetype;
import dev.otectus.mcaconversations.social.correspondence.LetterRecord;
import dev.otectus.mcaconversations.social.institution.SiteInstitutionSavedData;
import dev.otectus.mcaconversations.social.institution.SiteInstitutionSocialRecord;
import dev.otectus.mcaconversations.social.invitation.InvitationRecord;
import dev.otectus.mcaconversations.social.journal.DisclosedNpcNote;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemoryRecord;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Builds bounded, non-nagging "while you were away" summary cards grounded strictly in persisted
 * letters, open invitations, verified turning points, and institutional site transitions, carrying
 * localized template keys resolved client-side rather than hardcoded English prose (CONV-207).
 */
public final class ReturnSummaryService {

    public static final int MAX_CARDS_PER_SUMMARY = 5;

    public record ReturnSummaryCard(
            String cardId,
            String proseLine,
            String sourceKind,
            long recordedDay,
            boolean dismissible,
            String templateKey,
            String actorLabel,
            String settlementLabel,
            String detailKey) {

        /** Backwards-compatible 5-arg constructor. */
        public ReturnSummaryCard(
                String cardId,
                String proseLine,
                String sourceKind,
                long recordedDay,
                boolean dismissible) {
            this(cardId, proseLine, sourceKind, recordedDay, dismissible, "", "", "", "");
        }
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
        return buildSummaryCards(life, memories, sites, playerId, voice, currentBusinessDay,
                letter -> Optional.of(letter.senderName()));
    }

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

    public static List<ReturnSummaryCard> buildLetterCards(
            SocialLifeSavedData life,
            SocialMemorySavedData memories,
            SiteInstitutionSavedData sites,
            UUID playerId,
            PerspectiveVoiceRenderer.Voice voice,
            long currentBusinessDay,
            java.util.function.Function<LetterRecord, Optional<LetterCardText>> text) {
        return buildLetterCards(life, memories, sites, playerId, voice, currentBusinessDay, text,
                inv -> Optional.of(new InviteCardText(
                        resolveNoteName(life, playerId, inv.issuerVillagerId()),
                        inv.settlementName().orElse(""),
                        "mcaconversations.invitation." + inv.kind().key())));
    }

    public record InviteCardText(String issuer, String settlement, String kindKey) {
    }

    public static List<ReturnSummaryCard> buildLetterCards(
            SocialLifeSavedData life,
            SocialMemorySavedData memories,
            SiteInstitutionSavedData sites,
            UUID playerId,
            PerspectiveVoiceRenderer.Voice voice,
            long currentBusinessDay,
            java.util.function.Function<LetterRecord, Optional<LetterCardText>> text,
            java.util.function.Function<InvitationRecord, Optional<InviteCardText>> inviteText) {
        if (life == null || playerId == null) {
            return List.of();
        }
        List<ReturnSummaryCard> cards = new ArrayList<>();

        // 1. Unread delivered letters
        for (LetterRecord letter : life.lettersForPlayer(playerId)) {
            if (cards.size() >= MAX_CARDS_PER_SUMMARY) {
                break;
            }
            Optional<LetterCardText> card = (!letter.delivered() || letter.read())
                    ? Optional.empty() : text.apply(letter);
            if (card.isPresent()) {
                String cardId = "letter:" + letter.letterId();
                if (!life.isReturnCardDismissed(playerId, cardId)) {
                    String detailKey = letter.latePivotKey().orElse(card.get().subject());
                    String settlement = card.get().settlement();
                    String fallbackLine = PerspectiveVoiceRenderer.renderLine(
                            voice, card.get().sender(),
                            settlement.isBlank() ? "around town" : settlement,
                            detailKey, false);
                    cards.add(new ReturnSummaryCard(
                            cardId, fallbackLine, "correspondence", letter.sentGameDay(), true,
                            settlement.isBlank()
                                    ? "mcaconversations.journal.summary.card.letter"
                                    : "mcaconversations.journal.summary.card.letter_settlement",
                            card.get().sender(), settlement, detailKey));
                }
            }
        }

        // 2. Open pending invitations awaiting response
        if (inviteText != null) {
            for (InvitationRecord inv : life.allInvitations()) {
                if (cards.size() >= MAX_CARDS_PER_SUMMARY) {
                    break;
                }
                if (!inv.state().isOpen() || !inv.participantIds().contains(playerId)) {
                    continue;
                }
                String cardId = "invite:" + inv.invitationId();
                if (life.isReturnCardDismissed(playerId, cardId)) {
                    continue;
                }
                Optional<InviteCardText> shown = inviteText.apply(inv);
                if (shown.isEmpty()) {
                    continue;
                }
                String settlement = shown.get().settlement();
                String fallbackLine = PerspectiveVoiceRenderer.renderLine(
                        voice, shown.get().issuer(),
                        settlement.isBlank() ? "town" : settlement,
                        shown.get().kindKey(), false);
                cards.add(new ReturnSummaryCard(
                        cardId, fallbackLine, "invitation", inv.issuedGameDay(), true,
                        settlement.isBlank()
                                ? "mcaconversations.journal.summary.card.invitation"
                                : "mcaconversations.journal.summary.card.invitation_settlement",
                        shown.get().issuer(), settlement, shown.get().kindKey()));
            }
        }

        // 3. Institutional handovers
        if (sites != null) {
            for (SiteInstitutionSocialRecord site : sites.allSites()) {
                if (cards.size() >= MAX_CARDS_PER_SUMMARY) {
                    break;
                }
                if (!site.formerProprietors().isEmpty() && site.recordedRegulars().contains(playerId)) {
                    String cardId = "site:" + site.siteId() + ":" + site.activeProprietorUuid().map(UUID::toString).orElse("none");
                    if (!life.isReturnCardDismissed(playerId, cardId)) {
                        String settlement = site.settlementId().orElse("");
                        String fallbackLine = PerspectiveVoiceRenderer.renderLine(
                                voice, site.siteId(),
                                settlement.isBlank() ? "town" : settlement,
                                site.signatureMenuVariant(), false);
                        cards.add(new ReturnSummaryCard(
                                cardId, fallbackLine, "institution", currentBusinessDay, true,
                                "mcaconversations.journal.summary.card.institution",
                                site.siteId(), settlement, site.signatureMenuVariant()));
                    }
                }
            }
        }

        // 4. Verified public turning-point memories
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
                        String actor = resolveNoteName(life, playerId, villagerId);
                        String fallbackLine = PerspectiveVoiceRenderer.renderLine(
                                voice, actor, "town", rec.topicOrTag(), false);
                        cards.add(new ReturnSummaryCard(
                                cardId, fallbackLine, "turning_point", rec.recordedGameDay(), true,
                                "mcaconversations.journal.summary.card.turning_point",
                                actor, "", rec.topicOrTag()));
                    }
                }
            }
        }

        // 5. Recent milestone / bereavement summary from known contacts
        for (DisclosedNpcNote note : life.journalForPlayer(playerId).values()) {
            if (cards.size() >= MAX_CARDS_PER_SUMMARY) {
                break;
            }
            if (note.deceased()) {
                String cardId = "deceased:" + note.villagerId();
                if (!life.isReturnCardDismissed(playerId, cardId)) {
                    String settlement = note.lastKnownSettlement().orElse("");
                    String fallbackLine = PerspectiveVoiceRenderer.renderLine(
                            voice, note.displayName(),
                            settlement.isBlank() ? "town" : settlement,
                            "mcaconversations.journal.summary.detail.passed_away", false);
                    cards.add(new ReturnSummaryCard(
                            cardId, fallbackLine, "milestone", currentBusinessDay, true,
                            "mcaconversations.journal.summary.card.deceased",
                            note.displayName(), settlement, "mcaconversations.journal.summary.detail.passed_away"));
                }
            } else if (!note.milestoneKeys().isEmpty()) {
                String latestMilestone = note.milestoneKeys().get(note.milestoneKeys().size() - 1);
                String cardId = "milestone:" + note.villagerId() + ":" + latestMilestone;
                if (!life.isReturnCardDismissed(playerId, cardId)) {
                    String settlement = note.lastKnownSettlement().orElse("");
                    String fallbackLine = PerspectiveVoiceRenderer.renderLine(
                            voice, note.displayName(),
                            settlement.isBlank() ? "town" : settlement,
                            latestMilestone, false);
                    cards.add(new ReturnSummaryCard(
                            cardId, fallbackLine, "milestone", Math.max(0L, note.lastSpokenDay()), true,
                            "mcaconversations.journal.summary.card.milestone",
                            note.displayName(), settlement, latestMilestone));
                }
            }
        }
        return List.copyOf(cards);
    }

    private static String resolveNoteName(SocialLifeSavedData life, UUID playerId, UUID villagerId) {
        return life.note(playerId, villagerId)
                .map(DisclosedNpcNote::displayName)
                .filter(s -> !s.isBlank())
                .orElse("mcaconversations.townstead.someone");
    }

    public static boolean isValidCardIdFormat(String cardId) {
        if (cardId == null || cardId.isBlank()) {
            return false;
        }
        String trimmed = cardId.trim();
        if (trimmed.length() > 128) {
            return false;
        }
        return trimmed.startsWith("letter:")
                || trimmed.startsWith("invite:")
                || trimmed.startsWith("site:")
                || trimmed.startsWith("memory:")
                || trimmed.startsWith("deceased:")
                || trimmed.startsWith("milestone:");
    }

    /** Verifies {@code cardId} corresponds to a real return summary record belonging to {@code playerId}. */
    public static boolean isDismissibleForPlayer(
            SocialLifeSavedData life,
            SocialMemorySavedData memories,
            SiteInstitutionSavedData sites,
            UUID playerId,
            String cardId) {
        if (life == null || playerId == null || !isValidCardIdFormat(cardId)) {
            return false;
        }
        String trimmed = cardId.trim();
        if (life.isReturnCardDismissed(playerId, trimmed)) {
            return false;
        }
        if (trimmed.startsWith("letter:")) {
            try {
                UUID id = UUID.fromString(trimmed.substring("letter:".length()));
                return life.letter(id)
                        .filter(l -> playerId.equals(l.recipientPlayerId()) && l.delivered())
                        .isPresent();
            } catch (IllegalArgumentException ignored) {
                return false;
            }
        }
        if (trimmed.startsWith("invite:")) {
            try {
                UUID id = UUID.fromString(trimmed.substring("invite:".length()));
                return life.invitation(id)
                        .filter(inv -> inv.participantIds().contains(playerId))
                        .isPresent();
            } catch (IllegalArgumentException ignored) {
                return false;
            }
        }
        if (trimmed.startsWith("site:")) {
            if (sites == null) return false;
            for (SiteInstitutionSocialRecord site : sites.allSites()) {
                if (!site.formerProprietors().isEmpty() && site.recordedRegulars().contains(playerId)) {
                    String expected = "site:" + site.siteId() + ":"
                            + site.activeProprietorUuid().map(UUID::toString).orElse("none");
                    if (expected.equals(trimmed)) {
                        return true;
                    }
                }
            }
            return false;
        }
        if (trimmed.startsWith("memory:")) {
            if (memories == null) return false;
            try {
                UUID memId = UUID.fromString(trimmed.substring("memory:".length()));
                for (UUID villagerId : memories.villagerIds()) {
                    for (SocialMemoryRecord rec : memories.rawMemories(villagerId)) {
                        if (memId.equals(rec.memoryId())
                                && rec.archetype() == MemoryArchetype.TURNING_POINT
                                && !rec.privateToParticipants()
                                && rec.otherParticipantId().map(playerId::equals).orElse(false)) {
                            return true;
                        }
                    }
                }
            } catch (IllegalArgumentException ignored) {
                return false;
            }
            return false;
        }
        if (trimmed.startsWith("deceased:")) {
            try {
                UUID villagerId = UUID.fromString(trimmed.substring("deceased:".length()));
                return life.note(playerId, villagerId).filter(DisclosedNpcNote::deceased).isPresent();
            } catch (IllegalArgumentException ignored) {
                return false;
            }
        }
        if (trimmed.startsWith("milestone:")) {
            String rest = trimmed.substring("milestone:".length());
            int sep = rest.indexOf(':');
            if (sep <= 0 || sep + 1 >= rest.length()) {
                return false;
            }
            try {
                UUID villagerId = UUID.fromString(rest.substring(0, sep));
                String milestone = rest.substring(sep + 1);
                return life.note(playerId, villagerId)
                        .filter(n -> !n.deceased() && n.milestoneKeys().contains(milestone))
                        .isPresent();
            } catch (IllegalArgumentException ignored) {
                return false;
            }
        }
        return false;
    }

    public static boolean dismissCard(SocialLifeSavedData life, UUID playerId, String cardId) {
        if (life == null || playerId == null || !isValidCardIdFormat(cardId)) {
            return false;
        }
        return life.dismissReturnCard(playerId, cardId);
    }
}
