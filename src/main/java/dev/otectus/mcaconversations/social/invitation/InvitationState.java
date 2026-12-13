package dev.otectus.mcaconversations.social.invitation;

/**
 * Lifecycle state of an invitation or social appointment.
 */
public enum InvitationState {
    PENDING,
    ACCEPTED,
    POSTPONED,
    DECLINED,
    CANCELLED,
    EXPIRED,
    COMPLETED,
    MISSED_STRICT;

    public boolean isOpen() {
        return this == PENDING || this == ACCEPTED || this == POSTPONED;
    }

    public boolean isTerminal() {
        return !isOpen();
    }
}
