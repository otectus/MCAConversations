package dev.otectus.mcaconversations.compat;

import java.util.List;
import java.util.Locale;

/**
 * Normalised Heartstead business/restaurant state (`Locales`) around or assigned to a villager.
 */
public record HeartsteadBusinessView(
        boolean isChef,
        String chefVenueName,
        String chefVenueType,
        int chefVenueStars,
        boolean chefVenueOpen,
        boolean hasNearbyVenue,
        String nearestVenueName,
        String nearestVenueType,
        int nearestVenueStars,
        boolean nearestVenueOpen,
        int nearestVenueX,
        int nearestVenueY,
        int nearestVenueZ,
        int nearestVenueRatingGiven,
        int totalVenuesInDimension,
        List<String> nearestRecentReviews,
        boolean known) {

    public static final HeartsteadBusinessView EMPTY = new HeartsteadBusinessView(
            false, "", "", 0, false,
            false, "", "", 0, false, 0, 0, 0, 0, 0,
            List.of(), false);

    public HeartsteadBusinessView {
        chefVenueName = chefVenueName == null ? "" : chefVenueName;
        chefVenueType = chefVenueType == null ? "" : chefVenueType.toLowerCase(Locale.ROOT);
        nearestVenueName = nearestVenueName == null ? "" : nearestVenueName;
        nearestVenueType = nearestVenueType == null ? "" : nearestVenueType.toLowerCase(Locale.ROOT);
        nearestRecentReviews = nearestRecentReviews == null ? List.of() : List.copyOf(nearestRecentReviews);
    }
}
