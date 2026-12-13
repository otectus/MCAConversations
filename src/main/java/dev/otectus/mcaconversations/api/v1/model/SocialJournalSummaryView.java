package dev.otectus.mcaconversations.api.v1.model;

import java.util.UUID;

/**
 * Immutable summary of what has been voluntarily disclosed to a player's social journal.
 */
public record SocialJournalSummaryView(
        UUID playerId,
        int knownIndividuals,
        int friendsCount,
        int familyCount,
        int professionalContactsCount,
        int pendingInvitationsCount,
        int unreadLettersCount,
        int disclosedMemoriesCount,
        int personalMilestonesCount,
        long lastUpdatedDay) {
}
