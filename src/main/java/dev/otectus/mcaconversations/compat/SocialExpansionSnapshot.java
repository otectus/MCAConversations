package dev.otectus.mcaconversations.compat;

import java.util.Optional;
import java.util.UUID;

/**
 * Immutable, epoch-stamped snapshot of a single {@code (player, villager)} Social Expansion pair.
 * Built strictly via read-only {@code getContact(uuid)} lookups; {@code hasContact == false} for
 * unknown, forgotten, or archived villagers. Undiscovered gift preferences stay empty.
 */
public record SocialExpansionSnapshot(
        long epoch,
        UUID playerUuid,
        UUID villagerUuid,
        boolean known,
        boolean hasContact,
        boolean deceased,
        int preferredInterfaceId,
        int selectedInterfaceId,
        String channelName,
        int affinity,
        int trust,
        int romance,
        int reputation,
        int knowledgeLevel,
        int spamCount,
        boolean lockedOut,
        int tension,
        boolean apologyAccepted,
        boolean canApologizeNow,
        boolean canReconcileNow,
        long lastConflictTime,
        long lastApologyTime,
        long lastReconciliationAttempt,
        String discoveredFavoriteCategory,
        String discoveredLikedCategory,
        String discoveredDislikedCategory,
        boolean hasCompletedExchange,
        Optional<UUID> lastCompletedMessageId,
        String lastCompletedChannel,
        boolean hasUnrepliedDeliveredMessage,
        boolean hasReconciliationMoment,
        long lastReconciliationMomentTime,
        boolean hasReunionMoment,
        boolean hasFavoriteGiftMoment,
        boolean hasMilestone,
        boolean favoriteContact) {

    public static final SocialExpansionSnapshot EMPTY = new SocialExpansionSnapshot(
            0L, null, null, false, false, false,
            0, 0, "", 0, 0, 0, 0, 0, 0, false,
            0, false, false, false, 0L, 0L, 0L,
            "", "", "", false, Optional.empty(), "", false,
            false, 0L, false, false, false, false);

    public static String interfaceName(int ifaceId) {
        return switch (ifaceId) {
            case 0 -> "phone";
            case 1 -> "letter";
            case 2 -> "crystal";
            case 3 -> "magic_mirror";
            case 4 -> "grimoire";
            default -> "";
        };
    }
}
