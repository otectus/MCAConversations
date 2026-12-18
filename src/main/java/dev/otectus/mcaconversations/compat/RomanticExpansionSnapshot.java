package dev.otectus.mcaconversations.compat;

import java.util.Optional;
import java.util.UUID;

/**
 * Immutable, epoch-stamped snapshot of a player's Romantic Expansion + MCA player-partnership
 * state. Keeps directed affection ({@code toPartner} vs {@code fromPartner}) distinct and uses
 * {@code -1} to represent unavailable/undiscovered rather than {@code 0}.
 */
public record RomanticExpansionSnapshot(
        long epoch,
        UUID playerUuid,
        boolean known,
        Optional<UUID> partnerUuid,
        Optional<String> partnerName,
        boolean partnerIsPlayer,
        boolean engagedToPlayer,
        boolean marriedToPlayer,
        boolean marriedToVillager,
        boolean engagedToVillager,
        int affectionToPartner,
        int affectionFromPartner,
        boolean inSharedUmbrella,
        Optional<UUID> sharedUmbrellaPartner,
        int sharedUmbrellaTicks,
        boolean carryingOrCarried,
        boolean pregnant,
        boolean pregnancyRequiresMarriage,
        boolean sameGenderAllowed) {

    public static final RomanticExpansionSnapshot EMPTY = new RomanticExpansionSnapshot(
            0L, null, false, Optional.empty(), Optional.empty(),
            false, false, false, false, false,
            -1, -1, false, Optional.empty(), 0,
            false, false, true, false);
}
